package sh.shoaib.chupi

import android.app.AppComponentFactory
import android.content.Intent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DockServiceTest {
    private val idleDrag = object : DockDragListener {
        override fun isSnapping() = false
        override fun onDragStart(rawX: Float, rawY: Float) = Unit
        override fun onDragMove(rawX: Float, rawY: Float) = Unit
        override fun onDragEnd(velocityX: Float, velocityY: Float) = Unit
    }

    @Test fun serviceCanBeCreatedBeforeAndroidAttachesItsContext() = runBlocking(Dispatchers.Main) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val type = DockService::class.java
        val service = AppComponentFactory().instantiateService(
            context.classLoader, type.name, Intent(context, type)
        )
        assertTrue(service is DockService)
    }

    @Test fun floatingBarMirrorsControlsOnLeftAndDetachesOnHorizontalDrag() = runBlocking(Dispatchers.Main) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bar = FloatingBar(context)

        // Check mirrored listening controls: Stop hugs the active edge, Cancel sits inward.
        bar.drawState("listening", "Natural", left = false, onTap = {}, drag = idleDrag)
        val rightCancelX = (bar.getChildAt(0).layoutParams as FrameLayout.LayoutParams).leftMargin
        val rightStopX = (bar.getChildAt(1).layoutParams as FrameLayout.LayoutParams).leftMargin
        assertTrue(rightCancelX < rightStopX)

        bar.drawState("listening", "Natural", left = true, onTap = {}, drag = idleDrag)
        val leftStopX = (bar.getChildAt(0).layoutParams as FrameLayout.LayoutParams).leftMargin
        val leftCancelX = (bar.getChildAt(1).layoutParams as FrameLayout.LayoutParams).leftMargin
        assertTrue(leftStopX < leftCancelX)

        // Check mirrored mode controls: Confirm hugs the active edge.
        bar.drawState("mode", "Natural", left = true, onTap = {}, drag = idleDrag)
        val leftConfirmX = (bar.getChildAt(0).layoutParams as FrameLayout.LayoutParams).leftMargin
        val leftPrevX = (bar.getChildAt(1).layoutParams as FrameLayout.LayoutParams).leftMargin
        val leftNextX = (bar.getChildAt(2).layoutParams as FrameLayout.LayoutParams).leftMargin
        assertTrue(leftConfirmX < leftPrevX && leftPrevX < leftNextX)

        // Check 2D horizontal drag triggers drag callbacks without firing a tap.
        var started = false
        var moved = false
        var ended = false
        var tapped = false
        val listener = object : DockDragListener {
            override fun isSnapping() = false
            override fun onDragStart(rawX: Float, rawY: Float) { started = true; bar.setFloating(true) }
            override fun onDragMove(rawX: Float, rawY: Float) { moved = true }
            override fun onDragEnd(velocityX: Float, velocityY: Float) { ended = true; bar.setFloating(false, left = true) }
        }
        bar.drawState("dock", "Natural", left = false, onTap = { tapped = true }, drag = listener)
        bar.measure(
            View.MeasureSpec.makeMeasureSpec(bar.barWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(bar.dp(92), View.MeasureSpec.EXACTLY)
        )
        bar.layout(0, 0, bar.barWidth, bar.dp(92))
        assertEquals(1, bar.systemGestureExclusionRects.size)

        val button = bar.getChildAt(0)
        val t0 = android.os.SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 20f, 20f, 0)
        val move = MotionEvent.obtain(t0, t0 + 30, MotionEvent.ACTION_MOVE, 180f, 24f, 0)
        val up = MotionEvent.obtain(t0, t0 + 60, MotionEvent.ACTION_UP, 240f, 24f, 0)
        button.dispatchTouchEvent(down)
        button.dispatchTouchEvent(move)
        assertTrue(bar.isFloating)
        button.dispatchTouchEvent(up)
        down.recycle(); move.recycle(); up.recycle()

        assertTrue(started && moved && ended)
        assertFalse(tapped)
        assertFalse(bar.isFloating)
    }
}
