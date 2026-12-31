package sh.shoaib.chupi

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.*
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.text.InputType
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.abs
import kotlin.math.roundToInt

fun eligible(type: Int): Boolean {
    val variation = type and InputType.TYPE_MASK_VARIATION
    return when (type and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT -> variation !in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        InputType.TYPE_CLASS_NUMBER -> variation != InputType.TYPE_NUMBER_VARIATION_PASSWORD
        InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> true
        else -> false
    }
}

fun Context.copyText(text: String) {
    val clip = ClipData.newPlainText(getString(R.string.app_name), text)
    clip.description.extras = android.os.PersistableBundle().apply {
        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

class DockService : AccessibilityService() {
    private data class Frame(
        val left: Int,
        val top: Int,
        val fitTop: Int,
        val width: Int,
        val fullHeight: Int,
        val usableHeight: Int
    )
    private data class SnapTarget(val left: Boolean, val fraction: Float)

    private val scope = MainScope()
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val session get() = chupi.session
    private val dock by lazy { FloatingBar(this) }
    private var editor: EditorInfo? = null
    private var shown = false
    private var screen = ""
    private var modeIndex = 0
    private var processed: Dictation? = null
    private var reset: Job? = null
    private var live = false
    private var dragAnchorCenterX = 0f
    private var dragAnchorCenterY = 0f
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var floatCenterX = 0f
    private var floatCenterY = 0f
    private var snapAnimator: ValueAnimator? = null
    private var pendingSnap: SnapTarget? = null
    private val locked get() = getSystemService(KeyguardManager::class.java).isDeviceLocked
    private val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.RIGHT or Gravity.TOP
        setFitInsetsTypes(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
    }
    private val lockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                if (session.status.value.overlay) session.cancel()
                dismiss()
            } else refresh()
        }
    }
    private val dragListener = object : DockDragListener {
        override fun isSnapping() = snapAnimator != null

        override fun onDragStart(rawX: Float, rawY: Float) {
            if (!shown || screen != "dock") return
            cancelSnap(commitPending = false)
            val f = safeFrame()
            val loc = IntArray(2)
            dock.getLocationOnScreen(loc)
            val currentCx: Float
            val currentCy: Float
            if (dock.isFloating) {
                currentCx = (loc[0] - f.left) + dock.width / 2f + dock.floatingOffsetPx
                currentCy = (loc[1] - f.top) + dock.height / 2f
            } else {
                val left = chupi.prefs.value.dockLeft
                currentCx = (loc[0] - f.left) + dock.dp(if (left) 18 else 30).toFloat()
                currentCy = (loc[1] - f.top) + dock.dp(46).toFloat()
            }
            dragAnchorCenterX = currentCx
            dragAnchorCenterY = currentCy
            dragStartRawX = rawX
            dragStartRawY = rawY
            dock.setFloating(true, chupi.prefs.value.dockLeft)
            placeFloating(currentCx, currentCy, f)
        }

        override fun onDragMove(rawX: Float, rawY: Float) {
            if (!shown || screen != "dock" || !dock.isFloating) return
            val targetCx = dragAnchorCenterX + (rawX - dragStartRawX)
            val targetCy = dragAnchorCenterY + (rawY - dragStartRawY)
            placeFloating(targetCx, targetCy, safeFrame())
        }

        override fun onDragEnd(velocityX: Float, velocityY: Float) {
            if (!shown || screen != "dock" || !dock.isFloating) return
            val f = safeFrame()
            val targetLeft = snapToLeft(floatCenterX, velocityX, f.width.toFloat())
            val targetCx = if (targetLeft) dock.dp(18).toFloat() else (f.width - dock.dp(18)).toFloat()
            val minDockCy = dock.dp(46).toFloat()
            val maxDockCy = (f.usableHeight - dock.dp(54)).toFloat().coerceAtLeast(minDockCy)
            val rawTargetCy = floatCenterY.coerceIn(minDockCy, maxDockCy)
            val fraction = ((rawTargetCy + f.fitTop) / f.fullHeight).coerceIn(DOCK_MIN, DOCK_MAX)
            val settledCy = (fraction * f.fullHeight - f.fitTop).coerceIn(minDockCy, maxDockCy)
            pendingSnap = SnapTarget(targetLeft, fraction)
            if (!ValueAnimator.areAnimatorsEnabled()) {
                finishSnap(targetLeft, fraction)
                return
            }
            val startCx = floatCenterX
            val startCy = floatCenterY
            snapAnimator = ValueAnimator.ofFloat(0f, 0.42f).apply {
                duration = 420L
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    if (snapAnimator !== anim) return@addUpdateListener
                    if (!shown || screen != "dock") {
                        cancelSnap(commitPending = true)
                        return@addUpdateListener
                    }
                    val t = anim.animatedValue as Float
                    val cx = springStep(startCx, targetCx, velocityX, t)
                    val cy = springStep(startCy, settledCy, velocityY * 0.25f, t)
                    placeFloating(cx, cy, safeFrame())
                    if (t > 0.04f && abs(cx - targetCx) < 0.75f && abs(cy - settledCy) < 0.75f) {
                        finishSnap(targetLeft, fraction)
                    }
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (snapAnimator === animation) finishSnap(targetLeft, fraction)
                    }
                })
                start()
            }
        }
    }

    override fun onCreateInputMethod() = object : InputMethod(this) {
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
            super.onStartInput(attribute, restarting)
            editor = attribute
            refresh()
        }
        override fun onFinishInput() {
            editor = null
            refresh()
            super.onFinishInput()
        }
    }
    override fun onServiceConnected() {
        super.onServiceConnected()
        if (live) return
        // Android attaches the service context after construction.
        params.title = getString(R.string.app_name)
        live = true
        chupi.connected.value = true
        registerReceiver(lockReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT) },
            RECEIVER_NOT_EXPORTED)
        scope.launch {
            combine(session.status, chupi.ready, chupi.prefs) { status, _, _ -> status }.collect { s ->
                if (!s.overlay || !s.busy) {
                    if (s.overlay && s.phase == Phase.Finished && s.result != null && processed !== s.result) {
                        processed = s.result
                        deliver(s.result)
                    } else if (s.overlay && s.phase == Phase.Error) {
                        Toast.makeText(this@DockService,s.error,Toast.LENGTH_LONG).show()
                        session.cancel()
                    } else refresh()
                } else {
                    val phase = when (s.phase) {
                        Phase.Listening, Phase.Starting -> "listening"
                        Phase.Cloud -> "cloud"
                        Phase.Polishing -> "polishing"
                        else -> "transcribing"
                    }
                    show(phase)
                    dock.level(s.level)
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!shown) return
        if (dock.isFloating) {
            val target = pendingSnap ?: SnapTarget(chupi.prefs.value.dockLeft, chupi.prefs.value.dock)
            finishSnap(target.left, target.fraction)
        } else {
            position()
            wm.updateViewLayout(dock, params)
        }
    }

    private fun safeFrame(): Frame {
        val metrics = wm.currentWindowMetrics
        val bounds = metrics.bounds
        val fit = metrics.windowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val ime = metrics.windowInsets.getInsets(WindowInsets.Type.ime())
        val width = (bounds.width() - fit.left - fit.right).coerceAtLeast(1)
        val bottomInset = maxOf(fit.bottom, ime.bottom)
        val usableHeight = (bounds.height() - fit.top - bottomInset).coerceAtLeast(1)
        return Frame(
            left = bounds.left + fit.left,
            top = bounds.top + fit.top,
            fitTop = fit.top,
            width = width,
            fullHeight = bounds.height().coerceAtLeast(1),
            usableHeight = usableHeight
        )
    }

    private fun placeFloating(centerX: Float, centerY: Float, f: Frame) {
        val puckSize = dock.dp(56)
        val half = puckSize / 2f
        val minCx = dock.dp(18).toFloat()
        val maxCx = (f.width - dock.dp(18)).toFloat().coerceAtLeast(minCx)
        val clampedCx = centerX.coerceIn(minCx, maxCx)
        val maxY = (f.usableHeight - puckSize - dock.dp(8)).coerceAtLeast(0)
        val minCy = half
        val maxCy = (maxY + half).coerceAtLeast(minCy)
        val clampedCy = centerY.coerceIn(minCy, maxCy)

        val maxWinX = (f.width - puckSize).coerceAtLeast(0)
        val winX = (clampedCx - half).roundToInt().coerceIn(0, maxWinX)
        val winY = (clampedCy - half).roundToInt().coerceIn(0, maxY)
        val offsetPx = clampedCx - (winX + half)

        floatCenterX = clampedCx
        floatCenterY = clampedCy

        params.gravity = Gravity.LEFT or Gravity.TOP
        params.width = puckSize
        params.height = puckSize
        params.x = winX
        params.y = winY
        dock.setFloatingOffset(offsetPx)
        if (shown) wm.updateViewLayout(dock, params)
    }

    private fun cancelSnap(commitPending: Boolean) {
        val anim = snapAnimator
        snapAnimator = null
        anim?.cancel()
        val target = pendingSnap
        pendingSnap = null
        if (commitPending && target != null) {
            chupi.update { it.copy(dock = target.fraction, dockLeft = target.left) }
        }
    }

    private fun finishSnap(left: Boolean, fraction: Float) {
        val anim = snapAnimator
        snapAnimator = null
        anim?.cancel()
        pendingSnap = null
        chupi.update { it.copy(dock = fraction, dockLeft = left) }
        if (shown && screen == "dock") {
            dock.setFloating(false, left)
            params.gravity = (if (left) Gravity.LEFT else Gravity.RIGHT) or Gravity.TOP
            params.width = dock.barWidth
            params.height = dock.dp(92)
            params.x = 0
            position(fraction)
            wm.updateViewLayout(dock, params)
        }
    }

    private fun valid(info: EditorInfo?) = info != null && !locked && info.packageName != packageName &&
        info.packageName != null && eligible(info.inputType)

    private fun deliver(result: Dictation) {
        val method = inputMethod
        val current = method?.currentInputEditorInfo
        val connection = method?.currentInputConnection
        val inserted = if (valid(current) && method?.currentInputStarted == true && connection != null) {
            runCatching { connection.commitText(result.text, 1, null) }.isSuccess
        } else false
        if (inserted) {
            show("inserted")
            after(850)
        } else if (!locked) {
            show("copy")
            after(30_000)
        } else session.cancel()
    }

    private fun after(ms: Long) {
        reset?.cancel()
        reset = scope.launch {
            delay(ms)
            if (session.status.value.overlay && !session.busy) session.cancel()
            dismiss()
            refresh()
        }
    }
    private fun refresh() {
        if (!live || !chupi.ready.value) return
        if (locked) return dismiss()
        val s = session.status.value
        if (s.overlay && (s.busy || s.phase == Phase.Finished)) return
        if (!s.busy && valid(editor)) {
            if (screen != "mode") show("dock")
        } else dismiss()
    }

    private fun dismiss() {
        cancelSnap(commitPending = true)
        if (shown) wm.removeViewImmediate(dock)
        shown = false
        screen = ""
        reset?.cancel()
    }
    private fun show(state: String, force: Boolean = false) {
        if (!live || locked) return
        if (screen == state && shown && !force) return
        cancelSnap(commitPending = true)
        reset?.cancel()
        screen = state
        val cfg = chupi.prefs.value
        val modes = cfg.allModes
        val mode = modes.getOrNull(modeIndex) ?: modes.first()
        dock.drawState(state, mode.name, cfg.dockLeft, ::action, dragListener)
        params.gravity = (if (cfg.dockLeft) Gravity.LEFT else Gravity.RIGHT) or Gravity.TOP
        params.width = dock.barWidth
        params.height = dock.dp(if (state == "dock") 92 else 68)
        params.x = if (state == "dock") 0 else dock.dp(6)
        position(cfg.dock)
        if (shown) wm.updateViewLayout(dock,params) else wm.addView(dock,params)
        shown = true
    }

    private fun position(fraction: Float = chupi.prefs.value.dock) {
        val f = safeFrame()
        val maximum = (f.usableHeight - params.height - dock.dp(8)).coerceAtLeast(0)
        params.y = ((fraction * f.fullHeight).toInt() - params.height / 2 - f.fitTop)
            .coerceIn(0, maximum)
    }

    private fun action(key: String) {
        val config = chupi.prefs.value
        when (key) {
            "start" -> if (valid(editor)) session.start(true)
            "cancel" -> { session.cancel(); dismiss(); refresh() }
            "stop" -> session.finish()
            "raw" -> session.useRaw()
            "copy" -> {
                if (!locked) session.status.value.result?.let { copyText(it.text) }
                session.cancel(); dismiss(); refresh()
            }
            "mode", "next", "previous" -> {
                modeIndex = when (key) {
                    "mode" -> config.allModes.indexOf(config.current)
                    "next" -> modeIndex + 1
                    else -> modeIndex - 1
                }.mod(config.allModes.size)
                show("mode",true)
                after(12_000)
            }
            "confirm" -> {
                config.allModes.getOrNull(modeIndex)?.let { mode -> chupi.update { it.copy(mode = mode.name) } }
                show("dock")
            }
        }
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() { if (session.status.value.overlay) session.cancel() }
    override fun onDestroy() {
        cancelSnap(commitPending = true)
        if (live) unregisterReceiver(lockReceiver)
        live = false
        chupi.connected.value = false
        onInterrupt()
        dismiss()
        scope.cancel()
        super.onDestroy()
    }
}
