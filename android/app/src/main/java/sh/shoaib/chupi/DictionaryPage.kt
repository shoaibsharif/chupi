package sh.shoaib.chupi

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

@Composable
fun DictionaryPage(back: () -> Unit) {
    val a = app
    val cfg = config
    val installed by a.models.installed.collectAsStateWithLifecycle()
    val reviewer = cfg.copy(mode = "Natural").reviewModel(installed)
    val words = remember(cfg.dictionary) { cfg.dictionaryWords }
    var editing by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 22.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                Heading("Personal dictionary")
            }
        }
        item { Muted("Add the spelling you want. Tap a saved word to add other ways Chupi hears it.") }
        item { SpellingInput(cfg) { word -> a.update { it.addSpelling(word) } } }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Saved words", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                TextButton({ testing = true }, enabled = words.isNotEmpty()) { Text("Test spelling") }
            }
            if (words.isEmpty()) Muted("Your saved words will appear here.")
        }
        items(words, key = { it }) { word ->
            Column {
                HorizontalDivider(color = colors.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val variants = cfg.heardAs.filterValues { it == word }.keys
                    Row(Modifier.weight(1f).clickable(onClickLabel = "Edit mishearings") { editing = word }
                        .heightIn(min = 52.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(word, fontWeight = FontWeight.Medium)
                            if (variants.isNotEmpty()) Muted("Heard as " + variants.joinToString(", "))
                        }
                        Icon(Icons.Outlined.Edit, null, tint = colors.primary, modifier = Modifier.padding(12.dp).size(20.dp))
                    }
                    IconButton({ deleting = word }) {
                        Icon(Icons.Outlined.Delete, "Delete $word", tint = colors.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Exact matches only", fontWeight = FontWeight.Medium)
                    Muted("Keep saved spellings and Heard as rules. Skip speech hints and similar-sounding matches.")
                }
                Switch(cfg.exactDictionary, { enabled -> a.update { it.copy(exactDictionary = enabled) } },
                    Modifier.semantics { contentDescription = "Exact matches only" })
            }
        }
        if (!cfg.exactDictionary && words.isNotEmpty()) item {
            val cloud = reviewer?.let { textCloud[it] }
            Muted(when {
                cfg.text == RAW -> "Choose Dictionary only under Models → Cleanup to apply spellings without rewriting."
                cloud != null -> "Natural checks uncertain spellings with ${cloud.name} during cloud cleanup."
                reviewer == null && cfg.text in textCloud && !cfg.cloudDictionary ->
                    "Natural keeps uncertain spellings. Turn on cloud sharing below to check them with your cleanup model, or install an optional local model."
                reviewer == null -> "Automatic corrections work without a model. Natural can also check uncertain spellings with an installed Qwen3 model."
                else -> "Natural checks uncertain spellings with $reviewer on this device."
            })
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Use with cloud models", fontWeight = FontWeight.Medium)
                    Muted(if (cfg.exactDictionary) "Share the corrected transcript with cloud cleanup. Speech hints stay off."
                        else "Share saved words with OpenAI speech. Cloud cleanup can receive corrected text and suggested spellings.")
                }
                Switch(cfg.cloudDictionary, { enabled -> a.update { it.copy(cloudDictionary = enabled) } },
                    Modifier.semantics { contentDescription = "Use with cloud models" })
            }
        }
        item { Muted("With cloud sharing off, cloud cleanup gets the original transcript. Your Heard as list stays on this device.") }
    }

    editing?.let { word ->
        val variants = cfg.heardAs.filterValues { it == word }.keys
        AlertDialog(onDismissRequest = { editing = null }, title = { Text("Heard as") },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(word, fontWeight = FontWeight.SemiBold)
                    Muted("Enter a word or phrase from the transcript. Cleanup will replace it with the spelling above every time.")
                    SpellingInput(cfg, word) { heard -> a.update { it.addSpelling(heard, word) } }
                    variants.forEach { heard ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(heard, Modifier.weight(1f))
                            IconButton({ a.update { it.deleteSpelling(heard) } }) {
                                Icon(Icons.Outlined.Close, "Remove $heard")
                            }
                        }
                    }
                }
            }, confirmButton = { TextButton({ editing = null }) { Text("Done") } })
    }
    deleting?.let { word ->
        Confirm("Delete “$word”?", "This also removes its saved mishearings.", "Delete", { deleting = null }) {
            a.update { it.deleteSpelling(word) }
        }
    }
    if (testing) {
        var input by remember { mutableStateOf("") }
        val dictionary = remember(cfg) { PersonalDictionary(cfg) }
        AlertDialog(onDismissRequest = { testing = false }, title = { Text("Test spelling") },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Muted("Try text from a transcript. This preview stays on your phone and isn’t saved.")
                    OutlinedTextField(input, { input = it.take(3000) }, label = { Text("Transcript") },
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
                    if (input.isNotBlank()) {
                        val sample = input
                        val preview by produceState<VocabularyPlan?>(null, sample, dictionary) {
                            value = withContext(Dispatchers.Default) { dictionary.analyze(sample) }
                        }
                        preview?.let { plan ->
                            key(plan, reviewer) { SpellingPreview(sample, plan, reviewer) }
                        }
                    }
                }
            }, confirmButton = { TextButton({ testing = false }) { Text("Done") } })
    }
}

@Composable
private fun SpellingInput(cfg: Config, preferred: String? = null, add: (String) -> Unit) {
    var input by remember { mutableStateOf("") }
    val error = remember(cfg, input, preferred) { cfg.dictionaryError(input, preferred) }
    fun submit() {
        if (error != null) return
        add(input)
        input = ""
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), singleLine = true,
                label = { Text(if (preferred == null) "Word or name" else "Misheard word") },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }), isError = input.isNotBlank() && error != null)
            Button(::submit, Modifier.heightIn(min = 48.dp), enabled = error == null) {
                Text(if (preferred == null) "Add word" else "Add")
            }
        }
        if (input.isNotBlank() && error != null) {
            Text(error, Modifier.padding(top = 6.dp), color = colors.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SpellingPreview(sample: String, plan: VocabularyPlan, reviewer: String?) {
    val a = app
    val scope = rememberCoroutineScope()
    val review = remember(plan) { SpellingReview(plan) }
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    Muted(when {
        result != null -> "After local check"
        sample == plan.transcript -> "No automatic changes"
        else -> "Automatic corrections"
    })
    Text(result ?: plan.transcript, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    if (review.input == null) return
    Muted("Possible matches")
    review.choices.forEach { Text("${it.recognized} → ${it.preferred}") }
    if (reviewer == null) {
        Muted("These matches stay unchanged without a spelling check.")
    } else if (reviewer in textCloud) {
        Muted("Natural checks these matches with ${textCloud[reviewer]?.name} during dictation. This preview stays on your phone.")
    } else {
        OutlinedButton(onClick = {
            checking = true
            scope.launch {
                val answer = try {
                    withTimeoutOrNull(15_000) { a.models.checkSpellings(reviewer, review) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                unavailable = answer == null
                result = answer?.let { plan.render(review.approvals(it)) }
                checking = false
            }
        }, enabled = !checking) { Text(if (checking) "Checking…" else "Check with $reviewer") }
        if (unavailable) Muted("Check unavailable. Kept the automatic result.")
    }
}
