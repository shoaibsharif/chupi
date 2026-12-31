package sh.shoaib.chupi

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.*
import kotlinx.coroutines.launch

private val light = lightColorScheme(
    primary = Color(0xFF00694E), onPrimary = Color.White,
    primaryContainer = Color(0xFFD7F6E8), onPrimaryContainer = Color(0xFF064833),
    secondaryContainer = Color(0xFFE0F4EC), onSecondaryContainer = Color(0xFF00523D),
    background = Color.White, surface = Color.White, surfaceContainer = Color(0xFFF4F7F6),
    surfaceContainerLow = Color(0xFFF5F8F7), surfaceContainerHigh = Color(0xFFEAF0ED),
    onSurface = Color(0xFF152720), onBackground = Color(0xFF152720),
    onSurfaceVariant = Color(0xFF52665D), outlineVariant = Color(0xFFDEE6E1), outline = Color(0xFF718078))
private val dark = darkColorScheme(
    primary = Color(0xFF8CE6BF), onPrimary = Color(0xFF003925),
    primaryContainer = Color(0xFF164939), onPrimaryContainer = Color(0xFFCEFAE6),
    secondaryContainer = Color(0xFF194535), onSecondaryContainer = Color(0xFFA8EECF),
    background = Color(0xFF101513), surface = Color(0xFF101513), surfaceContainer = Color(0xFF1B2520),
    surfaceContainerHigh = Color(0xFF25332D), surfaceContainerLow = Color(0xFF1A231F),
    onSurface = Color(0xFFEDF5F1), onBackground = Color(0xFFEDF5F1), onSurfaceVariant = Color(0xFFB1BFB8),
    outlineVariant = Color(0xFF32413A))

val colors: ColorScheme @Composable get() = MaterialTheme.colorScheme
val app: Chupi @Composable get() = LocalContext.current.chupi
val config: Config @Composable get() = app.prefs.collectAsStateWithLifecycle().value

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val cfg = config
            val isDark = cfg.theme == "Dark" || (cfg.theme == "System" && isSystemInDarkTheme())
            SideEffect {
                val bar = if (isDark) SystemBarStyle.dark(0) else SystemBarStyle.light(0,0)
                enableEdgeToEdge(bar,bar)
            }
            MaterialTheme(colorScheme = if (isDark) dark else light) {
                Surface(Modifier.fillMaxSize()) { Shell() }
            }
        }
    }
}

@Composable
private fun Shell() {
    val a = app
    val ready by a.ready.collectAsStateWithLifecycle()
    val problem by a.problem.collectAsStateWithLifecycle()
    val cfg = config
    var page by rememberSaveable { mutableIntStateOf(0) }
    val status by a.session.status.collectAsStateWithLifecycle()
    val window = requireNotNull(androidx.activity.compose.LocalActivity.current).window
    SideEffect {
        if (page == 1 || (page == 0 && status.result != null))
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    val snackbar = remember { SnackbarHostState() }
    if (!ready) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(30.dp), Alignment.Center) {
            if (problem.isEmpty()) CircularProgressIndicator() else Text(problem)
        }
        return
    }
    LaunchedEffect(problem) {
        if (problem.isNotEmpty()) {
            snackbar.showSnackbar(problem)
            a.problem.value = ""
        }
    }
    BackHandler(enabled = page != 0) { page = 0 }
    Scaffold(snackbarHost = { SnackbarHost(snackbar) },bottomBar = {
        if (cfg.onboarded) Column {
            HorizontalDivider(color = colors.outlineVariant)
            NavigationBar(containerColor = colors.surface, tonalElevation = 0.dp) {
                val icons = listOf(Icons.Outlined.MicNone,Icons.Outlined.History,Icons.Outlined.Tune,Icons.Outlined.Memory)
                listOf("Home","History","Modes","Models").forEachIndexed { i, label ->
                    NavigationBarItem(selected = page == i, onClick = { page = i },
                        icon = { Icon(icons[i],null) },label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(selectedTextColor = colors.primary))
                }
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (!cfg.onboarded) Welcome()
            else when (page) {
                0 -> Home { page = it }
                1 -> HistoryPage { page = 0 }
                2 -> Modes()
                3 -> ModelPage()
                4 -> SettingsPage { page = 0 }
            }
        }
    }
}

@Composable
fun Page(block: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = block)
}

@Composable
fun Mark(size: Int, tint: Color = colors.primary, amplitude: Float = 0f) {
    Canvas(Modifier.size(size.dp)) {
        val unit = this.size.width / 26f
        listOf(4f,12f,20f,10f,4f).forEachIndexed { i,v ->
            val h = (v + amplitude*(if (i%2 == 0) -3 else 7)) * unit / 2
            val x = center.x + (i-2)*unit*5
            drawLine(tint,Offset(x,center.y-h),Offset(x,center.y+h),3.35f*unit,StrokeCap.Round)
        }
    }
}
@Composable
fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Mark(29)
        Text(stringResource(R.string.app_name),fontSize = 30.sp,letterSpacing = (-1.25).sp,fontWeight = FontWeight.Bold)
    }
}
@Composable
fun Heading(title: String, modifier: Modifier = Modifier) {
    Text(title,modifier,fontSize = 29.sp,lineHeight = 36.sp,letterSpacing = (-.9).sp,fontWeight = FontWeight.SemiBold)
}
@Composable
fun Muted(text: String, center: Boolean = false) {
    Text(text,color = colors.onSurfaceVariant,fontSize = 14.sp,lineHeight = 21.sp,
        textAlign = if (center) TextAlign.Center else TextAlign.Start)
}
@Composable
fun Section(text: String) {
    Text(text,Modifier.padding(top = 12.dp),fontWeight = FontWeight.SemiBold,fontSize = 17.sp)
}
@Composable
fun Panel(block: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(22.dp),color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(17.dp),verticalArrangement = Arrangement.spacedBy(9.dp),content = block)
    }
}
@Composable
fun Item(title: String, desc: String, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        if (icon != null) Icon(icon,null,tint = colors.primary)
        Column(Modifier.weight(1f)) {
            Text(title,fontWeight = FontWeight.Medium)
            if (desc.isNotBlank()) Muted(desc)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,null,tint = colors.onSurfaceVariant)
    }
}
@Composable
fun Choice(title: String, options: List<String>, value: String, choose: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Item(title,value) { show = true }
    if (show) Choices(title,options,value,{ show = false },choose)
}
@Composable
fun Choices(title: String, options: List<String>, value: String, close: () -> Unit, choose: (String) -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) },confirmButton = {},
        dismissButton = { TextButton(close) { Text("Cancel") } },text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { name ->
                    Row(Modifier.fillMaxWidth().clickable { choose(name); close() }.padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(name,Modifier.weight(1f),fontSize = 16.sp)
                        if (name == value) Icon(Icons.Outlined.Check,"Selected",tint = colors.primary)
                    }
                }
            }
        })
}
@Composable
fun Access() {
    val a = app
    val context = LocalContext.current
    val active by a.connected.collectAsStateWithLifecycle()
    var disclosure by remember { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        allowed = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { }
    }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    Item("Microphone",if (allowed) "Allowed" else "Tap to allow recording",Icons.Outlined.MicNone) {
        if (!allowed) mic.launch(Manifest.permission.RECORD_AUDIO) else context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:${context.packageName}")))
    }
    Item("Floating button",if (active) "Enabled" else "Set up in Accessibility",Icons.Outlined.TouchApp) {
        disclosure = true
    }
    if (disclosure) AlertDialog(onDismissRequest = { disclosure = false },
        title = { Text("Use Chupi in other apps") },text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.disclosure))
                if (!active) {
                    Text("To use this optional feature, turn on ${stringResource(R.string.dictation_service)} in Accessibility.")
                    Text("If Android blocks access, only proceed if you trust this APK. Go to Settings → Apps → Chupi → ⋮ → Allow restricted settings, then return to Accessibility.")
                }
                Text("Tap a message field in another app. Look for the waveform on the right edge and tap it to open the recording bar.")
            }
        },confirmButton = { TextButton({ disclosure = false; context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Open settings") } },
        dismissButton = { TextButton({ disclosure = false }) { Text("Cancel") } })
}

@Composable
private fun Welcome() {
    val a = app
    val installed by a.models.installed.collectAsStateWithLifecycle()
    val progress by a.models.progress.collectAsStateWithLifecycle()
    Page {
        Brand()
        Spacer(Modifier.height(10.dp))
        Heading("Speak in Bangla\nor English.")
        Muted("Tap the button beside a text field, speak, then tap stop. Your words go wherever the cursor is.")
        Panel { Access() }
        Section("On your phone")
        Muted("TinyASR is included. Add a writing model for punctuation and cleanup, or start with the transcript.")
        if (SMALL in installed) Item("Qwen3 0.6B","Ready for cleanup",Icons.Outlined.CheckCircle) { }
        else OutlinedButton({ if (progress.isBlank()) a.models.download(catalog.first()) else a.models.cancel() },
            Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Text(progress.ifBlank { "Download Qwen3  ·  343 MB" })
        }
        Button({ a.update { it.copy(onboarded = true) } },Modifier.fillMaxWidth().height(54.dp)) {
            Text("Try dictation",fontSize = 16.sp)
        }
        Muted("History stays on this phone for seven days. You can change this in Settings.")
    }
}

@Composable
private fun Home(go: (Int) -> Unit) {
    val a = app
    val cfg = config
    val s by a.session.status.collectAsStateWithLifecycle()
    val connected by a.connected.collectAsStateWithLifecycle()
    val installed by a.models.installed.collectAsStateWithLifecycle()
    val active = s.phase == Phase.Listening || s.phase == Phase.Starting
    val reviewing = s.result != null
    var picker by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) a.session.start(false) else a.problem.value = "Enable the microphone in Settings to dictate."
    }
    val primary = if (active) Color(0xffb72f24) else colors.primary
    val tint = if (active) Color(0xfffee9e6) else colors.primaryContainer
    val level by animateFloatAsState(s.level,tween(110),label = "Voice")
    val label = when (s.phase) {
        Phase.Idle -> "Tap to speak"
        Phase.Starting -> "Starting…"
        Phase.Listening -> "Listening  ·  %d:%02d".format(s.seconds/60,s.seconds%60)
        Phase.Transcribing -> "Transcribing…"
        Phase.Polishing -> "Polishing on device…"
        Phase.Cloud -> "Cleaning up in the cloud…"
        Phase.Finished -> "Tap to speak again"
        Phase.Error -> "Tap to retry"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp,vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
            Brand()
            Spacer(Modifier.weight(1f))
            IconButton({ go(4) }) { Icon(Icons.Outlined.Settings,"Settings") }
        }
        Spacer(Modifier.height(if (reviewing) 14.dp else 52.dp))
        OutlinedButton({ picker = true },enabled = !s.busy, border = BorderStroke(1.dp,colors.outlineVariant)) {
            Icon(Icons.Outlined.Tune,null,Modifier.size(18.dp))
            Spacer(Modifier.width(9.dp))
            Text(cfg.mode)
            Icon(Icons.Outlined.KeyboardArrowDown,null,Modifier.padding(start = 6.dp).size(18.dp))
        }
        Spacer(Modifier.height(if (reviewing) 12.dp else 32.dp))
        val diameter = if (reviewing) 134 else 218
        Box(Modifier.size(diameter.dp).background(tint.copy(alpha = .32f),CircleShape),Alignment.Center) {
            Box(Modifier.fillMaxSize(.84f).background(tint.copy(alpha = .65f),CircleShape))
            Box(Modifier.fillMaxSize(.67f).background(primary,CircleShape).clickable(
                enabled = !s.busy || s.phase == Phase.Listening,role = Role.Button,
                onClickLabel = if (active) "Stop recording" else "Start dictation") {
                    if (active) a.session.finish() else request.launch(Manifest.permission.RECORD_AUDIO)
                }.semantics { contentDescription = if (active) "Stop recording" else "Start dictation" },Alignment.Center) {
                when {
                    active -> Box(Modifier.size(35.dp).background(Color.White,RoundedCornerShape(8.dp)))
                    s.busy -> CircularProgressIndicator(color = colors.onPrimary)
                    else -> Mark(if (reviewing) 36 else 58,colors.onPrimary)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(label,fontSize = 22.sp,letterSpacing = (-.45).sp,fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        if (active) Mark(30,primary,level)
        if (s.busy) {
            TextButton({ if (s.phase == Phase.Cloud || s.phase == Phase.Polishing) a.session.useRaw() else a.session.cancel() }) {
                Text(if (s.phase == Phase.Polishing || s.phase == Phase.Cloud) "Skip cleanup" else "Cancel")
            }
        } else if (s.error.isNotEmpty()) Muted(s.error,true)
        else {
            val missing = cfg.cleaner in listOf(SMALL,LARGE) && cfg.cleaner !in installed
            val engine = if (missing) cfg.cloudBackup ?: "Transcript only" else cfg.cleaner
            val speech = speechCloud[cfg.recognizer]
            val text = textCloud[engine]
            Muted("${speech?.name ?: cfg.recognizer}  ·  ${text?.name ?: engine}",true)
            if (cfg.offline && (speech != null || text != null)) Muted("Offline only blocks cloud models",true)
            else if (speech != null || text != null) Muted(listOfNotNull(
                speech?.let { "Audio goes to ${it.provider}" },
                text?.let { "Text goes to ${it.provider}" }
            ).joinToString("  ·  "),true)
        }
        Spacer(Modifier.height(if (reviewing) 18.dp else 40.dp))
        if (s.result != null) ResultPanel(s.result!!)
        else if (!s.busy) {
            HorizontalDivider(color = colors.outlineVariant)
            Item("Spoken language",languageNames.getValue(cfg.language),Icons.Outlined.Language) { go(3) }
            HorizontalDivider(color = colors.outlineVariant)
            Item("Floating button",if (connected) "Ready in other apps" else "Enable in Accessibility",Icons.Outlined.TouchApp) { go(4) }
        }
    }
    if (picker) Choices("Writing mode",cfg.allModes.map { it.name },cfg.mode,{ picker = false }) { name ->
        a.update { it.copy(mode = name) }
    }
}
