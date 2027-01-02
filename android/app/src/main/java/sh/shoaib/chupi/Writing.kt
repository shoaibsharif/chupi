package sh.shoaib.chupi

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun Modes() {
    val a = app
    val cfg = config
    val installed by a.models.installed.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Mode?>(null) }
    var deleting by remember { mutableStateOf<Mode?>(null) }
    Page {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading("Modes",Modifier.weight(1f))
            TextButton({ editing = Mode("","") }) { Icon(Icons.Outlined.Add,null); Text("New mode") }
        }
        Muted("Choose once for every app. Hold the floating button to switch while you write.")
        when (cfg.activeCleaner(installed)) {
            DICTIONARY_ONLY -> Muted("Chupi applies your dictionary. Choose a cleanup model for translation or rewriting.")
            RAW -> Muted("Only the transcript is available. Add a cleanup model to transform your writing.")
        }
        cfg.allModes.forEach { mode ->
            val builtin = mode in presets
            HorizontalDivider(color = colors.outlineVariant)
            Column(Modifier.fillMaxWidth().clickable { a.update { it.copy(mode = mode.name) } }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = mode == cfg.current,onClick = { a.update { it.copy(mode = mode.name) } })
                    Text(mode.name,Modifier.weight(1f),fontWeight = FontWeight.SemiBold)
                    if (!builtin) {
                        IconButton({ editing = mode }) { Icon(Icons.Outlined.Edit,"Edit ${mode.name}") }
                        IconButton({ deleting = mode }) { Icon(Icons.Outlined.Delete,"Delete ${mode.name}") }
                    }
                    IconButton({ editing = mode.copy(name = "") }) { Icon(Icons.Outlined.ContentCopy,"Duplicate ${mode.name}") }
                }
                Muted(mode.prompt)
                if (!builtin) Muted("${speechCloud.label(mode.speech)}  ·  ${textCloud.label(mode.text)}")
            }
        }
    }
    deleting?.let { old ->
        Confirm("Delete ${old.name}?","Saved dictations will stay in history.","Delete",{ deleting = null }) {
            a.update { it.copy(modes = it.modes - old,mode = if (it.mode == old.name) "Natural" else it.mode) }
        }
    }
    editing?.let { old ->
        var value by remember(old) { mutableStateOf(old) }
        val exists = cfg.allModes.any { it != old && it.name.equals(value.name.trim(),true) }
        AlertDialog(onDismissRequest = { editing = null },title = { Text(if (old.name.isBlank()) "New mode" else "Edit mode") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value.name,{ value = value.copy(name = it.take(30)) },label = { Text("Name") },
                        singleLine = true,isError = exists)
                    if (exists) Muted("Choose a different name.")
                    OutlinedTextField(value.prompt,{ value = value.copy(prompt = it.take(2000)) },
                        label = { Text("Writing instructions") },minLines = 3)
                    ModelChoice("Speech", value.speech, speechCloud, cfg.localSpeech, inherit = true) {
                        value = value.copy(speech = it)
                    }
                    ModelChoice("Cleanup", value.text, textCloud, cfg.localText, inherit = true) {
                        value = value.copy(text = it)
                    }
                    speechCloud[value.speech]?.let { Muted("This mode sends audio to ${it.provider}.") }
                    textCloud[value.text]?.let { Muted("This mode sends text and instructions to ${it.provider}.") }
                }
            },
            confirmButton = {
                TextButton({
                    val mode = value.copy(name = value.name.trim(),prompt = value.prompt.trim())
                    a.update { it.copy(mode = mode.name,modes = (it.modes - old) + mode) }
                    editing = null
                },enabled = value.name.isNotBlank() && value.prompt.isNotBlank() && !exists) { Text("Save and use") }
            },dismissButton = { TextButton({ editing = null }) { Text("Cancel") } })
    }
}

@Composable
fun ResultPanel(d: Dictation, row: Entry? = null, home: () -> Unit = {}) {
    val a = app
    val cfg = config
    val state by a.session.status.collectAsStateWithLifecycle()
    var show by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf(false) }
    Panel {
        if (row != null) Muted(DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(Date(row.time)))
        Text(d.text,fontSize = 18.sp,lineHeight = 27.sp)
        Muted("${d.mode}  ·  ${d.seconds}s  ·  ${if (d.cloud) "Cloud" else "On device"}")
        Muted("${speechCloud.label(d.speech)}  ·  ${textCloud.label(d.cleanup)}  ·  ${languageNames[d.language] ?: d.language}")
        if (d.reason.isNotBlank()) Muted(d.reason)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ a.copyText(d.text) }) { Text("Copy") }
            if (row != null) {
                TextButton({ show = true },enabled = !state.busy) { Text("Reprocess") }
                Spacer(Modifier.weight(1f))
                IconButton({ a.scope.launch { a.entries.delete(row.id) } }) { Icon(Icons.Outlined.Delete,"Delete dictation") }
            }
        }
        if (row != null && d.raw != d.text) {
            TextButton({ original = !original }) { Text(if (original) "Hide transcript" else "View transcript") }
            if (original) {
                Text(d.raw)
                TextButton({ a.copyText(d.raw) }) { Text("Copy transcript") }
            }
        }
    }
    if (show) Choices("Reprocess transcript",cfg.allModes.map { it.name },d.mode,{ show = false }) { mode ->
        a.session.redo(d,mode)
        home()
    }
}

@Composable
fun HistoryPage(home: () -> Unit) {
    val a = app
    val rows by a.history.collectAsStateWithLifecycle(initialValue = emptyList())
    val days = config.days
    var clear by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(),contentPadding = PaddingValues(horizontal = 22.dp,vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Heading("History",Modifier.weight(1f))
                if (rows.isNotEmpty()) TextButton({ clear = true }) { Text("Clear all") }
            }
            Muted(when (days) {
                0 -> "Saving is off. Change it in Settings."
                1 -> "Saved on this device for one day."
                else -> "Saved on this device for $days days."
            })
        }
        if (rows.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 64.dp),horizontalAlignment = Alignment.CenterHorizontally) {
                Mark(38)
                Section("No saved dictations")
                TextButton(home) { Text("Go to Home") }
            }
        }
        items(rows,key = { it.first.id }) { (row,d) -> ResultPanel(d,row,home) }
    }
    if (clear) Confirm("Clear history?","Permanently delete all saved dictations on this phone.","Clear all",{ clear = false }) {
        a.scope.launch { a.entries.purge(Long.MAX_VALUE) }
    }
}
