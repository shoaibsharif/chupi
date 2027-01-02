package sh.shoaib.chupi

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ModelChoice(
    title: String,
    selection: String,
    catalog: CloudCatalog,
    local: List<String>,
    inherit: Boolean = false,
    choose: (String) -> Unit
) {
    val cfg = config
    val current = catalog[selection]?.id ?: selection
    var show by remember { mutableStateOf(false) }
    Item(title, catalog.label(selection).ifBlank { "Off" }) { show = true }
    if (!show) return
    val groups = catalog.available(cfg)
    val select: (String) -> Unit = { id ->
        show = false
        if (id != current) choose(id)
    }
    AlertDialog(
        onDismissRequest = { show = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                if (inherit) ModelOption(DEFAULT, current == DEFAULT) { select(DEFAULT) }
                if (local.isEmpty()) ModelOption("Off", current.isEmpty()) { select("") }
                if (catalog == textCloud && local.isNotEmpty()) {
                    ModelOption(RAW, current == RAW) { select(RAW) }
                    ModelOption(DICTIONARY_ONLY, current == DICTIONARY_ONLY) { select(DICTIONARY_ONLY) }
                }
                if (local.isNotEmpty()) {
                    ModelGroup("On this device")
                    local.forEach { name -> ModelOption(name, current == name) { select(name) } }
                }
                groups.forEach { (provider, models) ->
                    ModelGroup(provider)
                    models.forEach { model ->
                        ModelOption(model.name, current == model.id, model.legacy) { select(model.id) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Muted(when {
                    cfg.offline -> "Offline only is on. Turn it off in Settings to choose cloud models."
                    groups.isEmpty() -> "Add a compatible API key on the Models screen to see cloud models."
                    else -> "Model access and charges depend on your provider account."
                })
            }
        },
        confirmButton = { TextButton({ show = false }) { Text("Cancel") } }
    )
}

@Composable
private fun ModelGroup(name: String) {
    Text(name, color = colors.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@Composable
private fun ModelOption(name: String, selected: Boolean, legacy: Boolean = false, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .selectable(selected, role = Role.RadioButton, onClick = choose).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RadioButton(selected, onClick = null)
        Text(name, Modifier.weight(1f), fontSize = 16.sp)
        if (legacy) Text("Legacy", color = colors.onSurfaceVariant, fontSize = 12.sp)
    }
}
