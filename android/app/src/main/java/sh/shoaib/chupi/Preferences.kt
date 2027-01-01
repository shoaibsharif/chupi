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
fun EditText(title: String, initial: String, tip: String, secret: Boolean = false, close: () -> Unit, save: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = close,title = { Text(title) },
        properties = androidx.compose.ui.window.DialogProperties(securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn),
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Muted(tip)
                OutlinedTextField(value,{ value = it.take(if (secret) 1024 else 3000) },
                    Modifier.fillMaxWidth(),singleLine = secret,minLines = if (secret) 1 else 4,
                    keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password,autoCorrectEnabled = false) else KeyboardOptions.Default,
                    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                    placeholder = { Text(if (secret) "API key" else "Optional") })
            }
        },confirmButton = {
            TextButton({ save(value.trim()); close() },enabled = !secret || value.isNotBlank()) { Text("Save") }
        },dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
fun Confirm(title: String, body: String, label: String, close: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = close,title = { Text(title) },text = { Text(body) },
        confirmButton = { TextButton({ confirm(); close() }) { Text(label) } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
fun SettingsPage(back: () -> Unit) {
    val a = app
    val cfg = config
    var editor by remember { mutableStateOf("") }
    Page {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack,"Back") }
            Heading("Settings")
        }
        Choice("Appearance",themeNames,cfg.theme) { theme -> a.update { it.copy(theme = theme) } }
        HorizontalDivider()
        Access()
        HorizontalDivider()
        Section("Writing")
        Item("Personal dictionary","Preferred spellings for names and terms",Icons.Outlined.Book) { editor = "dictionary" }
        Item("Custom instructions","Applies to every cleanup mode",Icons.Outlined.Edit) { editor = "instructions" }
        Section("Privacy")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Offline only",fontWeight = FontWeight.Medium)
                Muted("Block cloud dictation and fallback. You can still download models.")
            }
            Switch(cfg.offline,{ enabled -> a.update { it.copy(offline = enabled) } })
        }
        val options = mapOf(0 to "Off",1 to "1 day",7 to "7 days",30 to "30 days")
        Choice("Keep history",options.values.toList(),options.getValue(cfg.days)) { choice ->
            val days = options.entries.first { it.value == choice }.key
            if (days == 0) editor = "clear" else a.update { it.copy(days = days) }
        }
        Muted("Chupi keeps recordings in memory while transcribing. Saved messages and keys are encrypted on this device.")
        Item("Open source licenses","Chupi and included components") { editor = "licenses" }
        Muted("Chupi ${BuildConfig.VERSION_NAME} · ${BuildConfig.APPLICATION_ID}")
        Spacer(Modifier.height(18.dp))
    }
    when (editor) {
        "dictionary" -> EditText("Personal dictionary",cfg.dictionary,
            "Add one name or term per line. TinyASR uses these as hints. With cleanup on, Chupi also fixes capitalization and common শ, ষ and স mix-ups in matching words on your phone.",
            close = { editor = "" }) { text -> a.update { it.copy(dictionary = text) } }
        "instructions" -> EditText("Instructions",cfg.instructions,"For example, keep my contractions. Cloud cleanup includes these instructions.",close = { editor = "" }) { text -> a.update { it.copy(instructions = text) } }
        "clear" -> Confirm("Turn off history?","This also deletes saved dictations.","Delete and turn off",{ editor = "" }) { a.update { it.copy(days = 0) } }
        "licenses" -> AlertDialog(onDismissRequest = { editor = "" },title = { Text("Licenses") },text = {
            val contents = remember { a.assets.open("notices.txt").bufferedReader().use { it.readText() } }
            Text(contents,Modifier.verticalScroll(rememberScrollState()),fontSize = 12.sp,lineHeight = 18.sp)
        }, confirmButton = { TextButton({ editor = "" }) { Text("Close") } })
    }
}

@Composable
fun ModelPage() {
    val a = app
    val cfg = config
    val downloaded by a.models.installed.collectAsStateWithLifecycle()
    val progress by a.models.progress.collectAsStateWithLifecycle()
    val state by a.session.status.collectAsStateWithLifecycle()
    var provider by remember { mutableStateOf("") }
    var fallback by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf("") }
    var selectSpeech by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) a.models.importModel(uri)
    }
    Page {
        Heading("Models")
        Muted("Choose a model for each step. Add an API key below to see that provider’s models.")
        Panel {
            Choice("Spoken language",languageNames.values.toList(),languageNames.getValue(cfg.language)) { name ->
                a.update { it.copy(language = languageNames.entries.first { item -> item.value == name }.key) }
            }
            ModelChoice("Speech", cfg.speech, speechCloud, cfg.localSpeech) { selected ->
                if (selected in speechCloud) selectSpeech = selected else a.update { it.copy(speech = selected) }
            }
            ModelChoice("Cleanup", cfg.text, textCloud, cfg.localText) { selected ->
                a.update { it.copy(text = selected) }
            }
        }
        if (cfg.offline) Muted("Offline only is on. Select local models to dictate.")
        if (cfg.current.speech != DEFAULT || cfg.current.text != DEFAULT)
            Muted("${cfg.mode} overrides these defaults. It uses ${speechCloud.label(cfg.recognizer)} and ${textCloud.label(cfg.cleaner)}.")
        if (!cfg.offline) textCloud[cfg.cleaner]?.let { Muted("${it.provider} receives the transcript and your instructions.") }
        Section("On this device")
        Text("TinyASR  ·  Included",fontWeight = FontWeight.Medium)
        Muted("Auto-detects Bangla and English. For other TinyASR files, Automatic uses their first language.")
        if (progress.isNotEmpty()) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton({ a.models.cancel() }) { Text("$progress  ·  Cancel") }
        }
        for (model in catalog) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(model.name,fontWeight = FontWeight.Medium)
                    Muted("${model.size / 1_000_000} MB  ·  Cleanup")
                }
                if (model.name in downloaded) TextButton({ remove = model.name },enabled = !state.busy) { Text("Remove") }
                else OutlinedButton({ a.models.download(model) },enabled = progress.isEmpty()) { Text("Download") }
            }
        }
        for ((name, path) in cfg.imports) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name)
                    Muted(if (path.endsWith(".tzf")) "Speech" else "Cleanup")
                }
                IconButton({ remove = name },enabled = !state.busy) { Icon(Icons.Outlined.Delete,"Remove $name") }
            }
        }
        OutlinedButton({ picker.launch(arrayOf("*/*")) },enabled = progress.isEmpty()) { Text("Import local model") }
        Muted("Choose a trusted .tzf, .tzf.gz or compatible .litertlm file. Select the imported model above to use it.")
        Section("Your API keys")
        Muted("Keys stay encrypted here and go directly to the provider you select. Usage may cost money. A compromised phone can expose a key.")
        providers.forEach { name ->
            val added = cfg.keys.containsKey(name)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name,fontWeight = FontWeight.Medium)
                    Muted(when (name) { OPEN -> "Speech and cleanup"; ELEVEN -> "Speech"; else -> "Cleanup" })
                }
                TextButton({ provider = name }) { Text(if (added) "Replace" else "Add key") }
                if (added) IconButton({ remove = name }) { Icon(Icons.Outlined.Delete,"Remove $name key") }
            }
        }
        if (cfg.keys.isNotEmpty()) Muted(if (cfg.offline)
            "Turn off Offline only in Settings to see cloud models."
        else "To use a saved key, choose a model under Speech or Cleanup at the top of this screen.")
        HorizontalDivider(color = colors.outlineVariant)
        ModelChoice("Cloud fallback", cfg.fallback, textCloud, emptyList()) { selected ->
            if (selected.isEmpty()) a.update { it.copy(fallback = "") } else fallback = selected
        }
        Muted("If local cleanup times out or fails, the selected provider can finish it. Without fallback you get the transcript immediately.")
        Spacer(Modifier.height(18.dp))
    }
    if (provider.isNotEmpty()) EditText("$provider key","","Paste a personal API key. Use a limited key and set a spending limit with the provider.",true,{ provider = "" }) { key ->
        a.update { it.copy(keys = it.keys + (provider to key)) }
    }
    speechCloud[selectSpeech]?.let { model ->
        Confirm("Send audio to ${model.provider}?","Recordings will go directly to ${model.provider} for transcription with ${model.name}.","Use model",{ selectSpeech = "" }) {
            a.update { it.copy(speech = model.id) }
        }
    }
    textCloud[fallback]?.let { model ->
        Confirm("Allow ${model.provider} fallback?","If local cleanup fails or times out, Chupi will send the transcript and instructions to ${model.provider} for cleanup with ${model.name}. Audio stays local with TinyASR.","Allow",{ fallback = "" }) {
            a.update { it.copy(fallback = model.id) }
        }
    }
    if (remove.isNotBlank()) Confirm("Remove $remove?",if (remove in providers) "Remove this key from Chupi and reset affected model choices." else "Delete the local file and reset affected model choices.","Remove",{ remove = "" }) {
        if (remove in providers) a.update { it.withoutKey(remove) }
        else a.models.remove(remove)
    }
}
