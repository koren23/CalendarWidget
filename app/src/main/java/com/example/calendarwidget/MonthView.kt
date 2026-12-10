package com.example.calendarwidget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.google.android.material.color.MaterialColors

/**
 * A month grid. Each day cell is split into equal horizontal bands, one per
 * event on that day, top to bottom in the order the events are given.
 */
class MonthView(context: Context) : View(context) {

    class Day(val julianDay: Int, val number: Int, val bands: List<Band>)
    class Band(val title: String, val color: Int)

    var onDayClick: ((Int) -> Unit)? = null

    private var days: List<Day> = emptyList()
    private var leadingBlanks = 0
    private var today = 0
    private var selected = 0

    private val density = resources.displayMetrics.density
    private val rowHeight = 76 * density
    private val numberHeight = 18 * density

    private val textColor = MaterialColors.getColor(
        context, android.R.attr.textColorPrimary, Color.GRAY
    )
    private val accentColor = ContextCompat.getColor(context, R.color.date_text)

    private val fillPaint = Paint()
    private val gridPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = density
        color = Color.argb(70, 128, 128, 128)
    }
    private val selectionPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = accentColor
    }
    private val numberPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12 * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
    }
    private val bandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 9 * density
        color = Color.WHITE
    }

    fun show(days: List<Day>, leadingBlanks: Int, today: Int, selected: Int) {
        this.days = days
        this.leadingBlanks = leadingBlanks
        this.today = today
        this.selected = selected
        requestLayout()
        invalidate()
    }

    private fun rowCount() = (leadingBlanks + days.size + 6) / 7

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec),
            (rowCount() * rowHeight).toInt()
        )
    }

    override fun onDraw(canvas: Canvas) {
        val cellWidth = width / 7f
        days.forEachIndexed { index, day ->
            val cell = leadingBlanks + index
            val left = cell % 7 * cellWidth
            val top = cell / 7 * rowHeight

            drawBands(canvas, day.bands, left, top + numberHeight, cellWidth, rowHeight - numberHeight)

            numberPaint.color = if (day.julianDay == today) accentColor else textColor
            numberPaint.isFakeBoldText = day.julianDay == today
            canvas.drawText(
                day.number.toString(),
                left + cellWidth / 2,
                top + numberHeight - 5 * density,
                numberPaint
            )

            canvas.drawRect(left, top, left + cellWidth, top + rowHeight, gridPaint)
        }

        // Drawn last so neighbouring cells don't paint over the outline.
        val index = days.indexOfFirst { it.julianDay == selected }
        if (index >= 0) {
            val cell = leadingBlanks + index
            val left = cell % 7 * cellWidth
            val top = cell / 7 * rowHeight
            canvas.drawRect(
                left + density, top + density,
                left + cellWidth - density, top + rowHeight - density,
                selectionPaint
            )
        }
    }

    private fun drawBands(
        canvas: Canvas,
        bands: List<Band>,
        left: Float,
        top: Float,
        width: Float,
        height: Float
    ) {
        if (bands.isEmpty()) return
        val bandHeight = height / bands.size
        val padding = 2 * density

        bands.forEachIndexed { index, band ->
            val bandTop = top + index * bandHeight
            fillPaint.color = band.color
            canvas.drawRect(left, bandTop, left + width, bandTop + bandHeight, fillPaint)

            // Skip the title when a crowded day leaves no room for it.
            if (bandHeight >= bandPaint.textSize) {
                val title = TextUtils.ellipsize(
                    band.title, bandPaint, width - 2 * padding, TextUtils.TruncateAt.END
                )
                val baseline = bandTop + bandHeight / 2 -
                    (bandPaint.ascent() + bandPaint.descent()) / 2
                canvas.drawText(title, 0, title.length, left + padding, baseline, bandPaint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val column = (event.x / (width / 7f)).toInt().coerceIn(0, 6)
            val row = (event.y / rowHeight).toInt()
            days.getOrNull(row * 7 + column - leadingBlanks)?.let {
                performClick()
                onDayClick?.invoke(it.julianDay)
            }
        }
        return true
    }
}
