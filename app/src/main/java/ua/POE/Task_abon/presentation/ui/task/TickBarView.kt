package ua.POE.Task_abon.presentation.ui.task

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import ua.POE.Task_abon.presentation.model.TaskRoute

/**
 * One tick per customer in walking order (design D1): visited = tall and dark, failed = tall and
 * orange, still to do = short and lilac. The next customer's tick is drawn tall in lime.
 */
class TickBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var ticks = ByteArray(0)
    private var next = -1

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private val done = Color.parseColor("#16141D")
    private val failed = Color.parseColor("#FF8A3D")
    private val todo = Color.parseColor("#9A8DD6")
    private val nextColor = Color.parseColor("#D4F25A")

    /** [nextIndex]: 0-based position of the next customer, -1 for none. */
    fun setTicks(ticks: ByteArray, nextIndex: Int) {
        this.ticks = ticks
        this.next = nextIndex
        contentDescription = ticks.count { it != TaskRoute.TICK_TODO }.toString() + " з " + ticks.size
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val n = ticks.size
        if (n == 0) return
        val w = (width - paddingLeft - paddingRight).toFloat()
        val h = (height - paddingTop - paddingBottom).toFloat()
        // 1dp gaps, unless the ticks would get thinner than the gaps (big tasks)
        var gap = density
        var tick = (w - gap * (n - 1)) / n
        if (tick < gap * 1.5f) {
            gap = 0f
            tick = w / n
        }
        val short = h * 16f / 34f
        val radius = minOf(2 * density, tick / 2)
        for (i in 0 until n) {
            val tall = ticks[i] != TaskRoute.TICK_TODO || i == next
            paint.color = when {
                i == next -> nextColor
                ticks[i] == TaskRoute.TICK_FAILED -> failed
                tall -> done
                else -> todo
            }
            val left = paddingLeft + i * (tick + gap)
            val top = paddingTop + if (tall) 0f else h - short
            rect.set(left, top, left + tick, paddingTop + h)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }
}
