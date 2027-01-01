package sh.shoaib.chupi

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import kotlin.math.hypot
import kotlin.math.roundToInt

interface DockDragListener {
    fun isSnapping(): Boolean
    fun onDragStart(rawX: Float, rawY: Float)
    fun onDragMove(rawX: Float, rawY: Float)
    fun onDragEnd(velocityX: Float, velocityY: Float)
}

@SuppressLint("ViewConstructor","ClickableViewAccessibility")
class FloatingBar(context: Context) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val rim = 0xff353535.toInt()
    private val light = 0xffdddddd.toInt()
    private val disc = 0xff232323.toInt()
    private var state = ""
    private var name = ""
    private var dockedLeft = false
    private var floating = false
    private var floatingOffset = 0f
    private var puckScale = 1f
    private var scaleAnim: ValueAnimator? = null
    private var tracker: VelocityTracker? = null
    private var widthDp = 0
    private val samples = FloatArray(7)

    val barWidth get() = dp(widthDp)
    val isFloating get() = floating
    val floatingOffsetPx get() = floatingOffset
    fun dp(x: Int) = (x * density).roundToInt()

    init { setWillNotDraw(false); layoutDirection = LAYOUT_DIRECTION_LTR }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        // Exclude the small overlay bounds from Android's edge Back gesture so users can drag inward from either side.
        systemGestureExclusionRects = listOf(Rect(0, 0, right - left, bottom - top))
    }

    override fun onDetachedFromWindow() {
        clearTracking()
        scaleAnim?.cancel()
        scaleAnim = null
        super.onDetachedFromWindow()
    }

    private fun clearTracking() {
        tracker?.recycle()
        tracker = null
    }

    private fun trackScreenEvent(event: MotionEvent) {
        val t = tracker ?: return
        val copy = MotionEvent.obtain(event)
        copy.setLocation(event.rawX, event.rawY)
        t.addMovement(copy)
        copy.recycle()
    }

    fun setFloating(active: Boolean, left: Boolean = dockedLeft) {
        val changed = floating != active || dockedLeft != left
        floating = active
        dockedLeft = left
        if (!active) {
            floatingOffset = 0f
            scaleAnim?.cancel()
            scaleAnim = null
            puckScale = 1f
        } else if (changed) {
            scaleAnim?.cancel()
            if (ValueAnimator.areAnimatorsEnabled()) {
                scaleAnim = ValueAnimator.ofFloat(0.92f, 1f).apply {
                    duration = 110L
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        puckScale = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            } else {
                puckScale = 1f
            }
        }
        if (changed) invalidate()
    }

    fun setFloatingOffset(offsetPx: Float) {
        if (floatingOffset != offsetPx) {
            floatingOffset = offsetPx
            invalidate()
        }
    }

    fun level(value: Float) {
        if (state != "listening") return
        samples.copyInto(samples,0,1)
        samples[6] = value
        invalidate()
    }

    fun drawState(
        screen: String,
        mode: String,
        left: Boolean,
        onTap: (String) -> Unit,
        drag: DockDragListener
    ) {
        state = screen
        name = mode
        dockedLeft = left
        floating = false
        floatingOffset = 0f
        puckScale = 1f
        scaleAnim?.cancel()
        scaleAnim = null
        clearTracking()
        removeAllViews()
        fun target(cx: Int, action: String, description: String, size: Int = 48): View {
            val v = Button(context).apply {
                contentDescription = description
                setOnClickListener { onTap(action) }
                background = RippleDrawable(ColorStateList.valueOf(0x22ffffff),
                    null, GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) })
            }
            addView(v,LayoutParams(dp(size),dp(48),Gravity.CENTER_VERTICAL or Gravity.LEFT).apply {
                leftMargin = dp(cx-size/2)
            })
            return v
        }
        widthDp = when (screen) {
            "dock" -> {
                val start = Button(context).apply {
                    contentDescription = "Start dictation. Hold for writing modes. Drag to move to either edge."
                    setOnClickListener { onTap("start") }
                    background = RippleDrawable(ColorStateList.valueOf(0x22ffffff),
                        null, GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) })
                }
                addView(start, LayoutParams(LayoutParams.MATCH_PARENT, dp(56), Gravity.CENTER))
                var downX = 0f
                var downY = 0f
                var moving = false
                var longPressed = false
                val slop = ViewConfiguration.get(context).scaledTouchSlop.coerceAtLeast(dp(6))
                start.setOnLongClickListener {
                    if (!moving) {
                        longPressed = true
                        onTap("mode")
                    }
                    true
                }
                start.setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            longPressed = false
                            downX = event.rawX
                            downY = event.rawY
                            clearTracking()
                            tracker = VelocityTracker.obtain()
                            trackScreenEvent(event)
                            if (drag.isSnapping()) {
                                moving = true
                                v.cancelLongPress()
                                v.isPressed = false
                                drag.onDragStart(downX, downY)
                            } else {
                                moving = false
                            }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            trackScreenEvent(event)
                            if (!longPressed) {
                                val dx = event.rawX - downX
                                val dy = event.rawY - downY
                                if (!moving && hypot(dx.toDouble(), dy.toDouble()) > slop) {
                                    moving = true
                                    v.cancelLongPress()
                                    v.isPressed = false
                                    drag.onDragStart(downX, downY)
                                }
                                if (moving) drag.onDragMove(event.rawX, event.rawY)
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            val wasMoving = moving
                            moving = false
                            val vx: Float
                            val vy: Float
                            val t = tracker
                            tracker = null
                            if (t != null) {
                                if (event.actionMasked == MotionEvent.ACTION_UP) {
                                    val copy = MotionEvent.obtain(event)
                                    copy.setLocation(event.rawX, event.rawY)
                                    t.addMovement(copy)
                                    copy.recycle()
                                }
                                t.computeCurrentVelocity(1000)
                                vx = t.xVelocity
                                vy = t.yVelocity
                                t.recycle()
                            } else {
                                vx = 0f
                                vy = 0f
                            }
                            if (wasMoving) {
                                drag.onDragEnd(vx, vy)
                                return@setOnTouchListener true
                            }
                        }
                    }
                    moving
                }
                48
            }
            "listening" -> {
                samples.fill(0f)
                if (left) {
                    target(34,"stop","Stop and insert")
                    target(200,"cancel","Discard recording")
                } else {
                    target(24,"cancel","Discard recording")
                    target(190,"stop","Stop and insert")
                }
                224
            }
            "mode" -> {
                if (left) {
                    target(24,"confirm","Use $mode")
                    target(81,"previous","Previous mode")
                    target(175,"next","Next mode")
                } else {
                    target(34,"previous","Previous mode")
                    target(128,"next","Next mode")
                    target(185,"confirm","Use $mode")
                }
                209
            }
            "copy" -> { target(76,"copy","Copy text",152); 152 }
            "inserted" -> 140
            "transcribing" -> { target(152,"cancel","Discard dictation"); 184 }
            else -> { target(152,"raw","Skip cleanup and use the transcript"); 184 }
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) = with(canvas) {
        super.onDraw(canvas)
        save()
        scale(this@FloatingBar.density,this@FloatingBar.density)
        fun rounded(x: Float,y: Float,w: Float,h: Float,r: Float,c: Int) {
            paint.color = c
            paint.style = Paint.Style.FILL
            drawRoundRect(x,y,x+w,y+h,r,r,paint)
        }
        fun dot(x: Float,y: Float,r: Float,c: Int) = rounded(x-r,y-r,r*2,r*2,r,c)
        fun line(x: Int,y: Int,u: Int,v: Int,c: Int = light,pen: Float = 2.2f) {
            paint.color = c
            paint.strokeWidth = pen
            drawLine(x.toFloat(),y.toFloat(),u.toFloat(),v.toFloat(),paint)
        }
        fun bars(x: Float,y: Float,hs: List<Float>,step: Float,ink: Int) {
            hs.forEachIndexed { i,h -> rounded(x+(i-hs.size/2)*step-1.6f,y-h/2,3.2f,h,1.6f,ink) }
        }
        fun mark(x: Float,y: Float) = bars(x,y,listOf(7f,15f,23f,13f,7f),5f,light)
        fun label(x: Int, txt: String, max: Int = 106, size: Float = 15f) {
            paint.style = Paint.Style.FILL
            paint.textSize = size
            paint.color = light
            paint.typeface = Typeface.create("sans-serif-medium",Typeface.NORMAL)
            paint.textAlign = Paint.Align.CENTER
            val t = if (paint.measureText(txt) <= max) txt else txt.take(paint.breakText(txt,true,max-14f,null))+"…"
            drawText(t,x.toFloat(),34f-(paint.descent()+paint.ascent())/2,paint)
        }
        fun pill(x: Float,w: Float) {
            rounded(x,0f,w,68f,34f,rim)
            rounded(x+6.5f,6.5f,w-13f,55f,27.5f,Color.BLACK)
        }
        fun tick(x: Int) { line(x-7,34,x-2,39); line(x-2,39,x+7,29) }
        fun cross(x: Int) { line(x-5,29,x+5,39); line(x+5,29,x-5,39) }
        when (state) {
            "dock" -> {
                if (floating) {
                    val offsetDp = floatingOffset / this@FloatingBar.density
                    val cx = 28f + offsetDp
                    val cy = 28f
                    val shadowAlpha = ((1f - kotlin.math.abs(offsetDp) / 10f).coerceIn(0f, 1f) * 0x2a).roundToInt()
                    save()
                    scale(puckScale, puckScale, cx, cy)
                    if (shadowAlpha > 0) dot(cx, cy + 1.5f, 26f, shadowAlpha shl 24)
                    dot(cx, cy, 26f, rim)
                    dot(cx, cy, 21.4f, Color.BLACK)
                    mark(cx, cy)
                    restore()
                } else {
                    fun tab(outer: Boolean) {
                        paint.color = if (outer) rim else Color.BLACK
                        paint.style = Paint.Style.FILL
                        val p = Path()
                        if (outer) {
                            p.moveTo(44f,0f); p.quadTo(43f,17f,25f,20f); p.cubicTo(11f,21f,0f,31f,0f,46f)
                            p.cubicTo(0f,61f,11f,71f,25f,72f); p.quadTo(43f,75f,44f,92f)
                        } else {
                            p.moveTo(44f,12f); p.quadTo(40f,22f,27f,24f); p.cubicTo(15f,25f,4.6f,33f,4.6f,46f)
                            p.cubicTo(4.6f,59f,15f,67f,27f,68f); p.quadTo(40f,70f,44f,80f)
                        }
                        p.close()
                        drawPath(p,paint)
                    }
                    save()
                    if (dockedLeft) {
                        translate(48f, 0f)
                        scale(-1f, 1f)
                    }
                    translate(4f, 0f)
                    tab(true); tab(false)
                    restore()
                    mark(if (dockedLeft) 18f else 30f, 46f)
                }
            }
            "listening" -> {
                if (dockedLeft) {
                    pill(0f,179f)
                    dot(34f,34f,22f,0xff66160d.toInt())
                    rounded(23f,23f,22f,22f,4.5f,0xfff34734.toInt())
                    bars(90f,34f,samples.map { 3.2f+it*21f },6.2f,Color.WHITE)
                    dot(145f,34f,22f,0xff18181a.toInt()); mark(145f,34f)
                    dot(200f,34f,13.2f,disc); cross(200)
                } else {
                    dot(24f,34f,13.2f,disc); cross(24); pill(45f,179f)
                    dot(79f,34f,22f,0xff18181a.toInt()); mark(79f,34f)
                    bars(134f,34f,samples.map { 3.2f+it*21f },6.2f,Color.WHITE)
                    dot(190f,34f,22f,0xff66160d.toInt())
                    rounded(179f,23f,22f,22f,4.5f,0xfff34734.toInt())
                }
            }
            "mode" -> {
                val pillX = if (dockedLeft) 47f else 0f
                val centerX = if (dockedLeft) 128 else 81
                val confirmX = if (dockedLeft) 24 else 185
                pill(pillX,162f)
                for (dir in listOf(-1,1)) {
                    val edge = centerX + dir*50
                    line(edge,34,edge-dir*6,28,0xff98989f.toInt(),3f)
                    line(edge,34,edge-dir*6,40,0xff98989f.toInt(),3f)
                }
                label(centerX,name,67,13f)
                dot(confirmX.toFloat(),34f,15.5f,disc); tick(confirmX)
            }
            "inserted" -> { pill(0f,140f); tick(33); label(84,"Inserted") }
            "copy" -> {
                pill(0f,152f)
                rounded(24f,25f,13f,14f,2f,light)
                rounded(26f,27f,9f,10f,1f,Color.BLACK)
                rounded(29f,30f,13f,14f,2f,light)
                rounded(31f,32f,9f,10f,1f,Color.BLACK)
                label(90,"Copy text")
            }
            else -> {
                pill(0f,184f)
                dot(152f,34f,20f,disc)
                if (state == "transcribing") { label(70,"Transcribing"); cross(152) }
                else {
                    label(71, if (state == "cloud") "Cloud cleanup" else "Polishing")
                    line(145,30,159,30); line(145,34,155,34); line(145,38,158,38)
                }
            }
        }
        restore()
    }
}
