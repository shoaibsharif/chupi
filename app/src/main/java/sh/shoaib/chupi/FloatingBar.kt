package sh.shoaib.chupi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.FrameLayout
import android.widget.Button
import kotlin.math.abs
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor","ClickableViewAccessibility")
class FloatingBar(context: Context) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val rim = 0xff353535.toInt()
    private val light = 0xffdddddd.toInt()
    private val disc = 0xff232323.toInt()
    private var state = ""
    private var name = ""
    private var widthDp = 0
    private val samples = FloatArray(7)
    val barWidth get() = dp(widthDp)
    fun dp(x: Int) = (x * density).roundToInt()
    init { setWillNotDraw(false); layoutDirection = LAYOUT_DIRECTION_LTR }

    fun level(value: Float) {
        if (state != "listening") return
        samples.copyInto(samples,0,1)
        samples[6] = value
        invalidate()
    }

    fun drawState(screen: String, mode: String, onTap: (String) -> Unit, onDrag: (Float,Boolean) -> Unit) {
        state = screen
        name = mode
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
                val start = target(24,"start","Start dictation. Hold for writing modes.")
                start.setOnLongClickListener { onTap("mode"); true }
                var lastY = 0f
                var moving = false
                start.setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> { moving = false; lastY = event.rawY }
                        MotionEvent.ACTION_MOVE -> {
                            val delta = event.rawY-lastY
                            if (moving || abs(delta) > dp(6)) {
                                moving = true
                                v.cancelLongPress()
                                v.isPressed = false
                                onDrag(delta,false)
                                lastY = event.rawY
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (moving) onDrag(0f,true)
                    }
                    moving
                }
                48
            }
            "listening" -> {
                samples.fill(0f)
                target(24,"cancel","Discard recording")
                target(190,"stop","Stop and insert")
                224
            }
            "mode" -> {
                target(34,"previous","Previous mode")
                target(128,"next","Next mode")
                target(185,"confirm","Use $mode")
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
                translate(4f,0f)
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
                tab(true); tab(false); mark(26f,46f)
            }
            "listening" -> {
                dot(24f,34f,13.2f,disc); cross(24); pill(45f,179f)
                dot(79f,34f,22f,0xff18181a.toInt()); mark(79f,34f)
                bars(134f,34f,samples.map { 3.2f+it*21f },6.2f,Color.WHITE)
                dot(190f,34f,22f,0xff66160d.toInt())
                rounded(179f,23f,22f,22f,4.5f,0xfff34734.toInt())
            }
            "mode" -> {
                pill(0f,162f)
                for (dir in listOf(-1,1)) {
                    val edge = 81+dir*50
                    line(edge,34,edge-dir*6,28,0xff98989f.toInt(),3f)
                    line(edge,34,edge-dir*6,40,0xff98989f.toInt(),3f)
                }
                label(81,name,67,13f)
                dot(185f,34f,15.5f,disc); tick(185)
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
