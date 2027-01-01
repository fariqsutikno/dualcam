package com.fariq.dualcam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.SeekBar
import kotlin.math.roundToInt

private const val STEP_SPACING_DP = 12
private const val TICKS_PER_LONG_TICK = 3
private const val SHORT_TICK_DP = 8
private const val LONG_TICK_DP = 14

/** Penggaris berlangkah: geser untuk mengubah, ketuk dua kali untuk kembali ke langkah bawaan. */
class StepRuler(context: Context) : View(context) {
    var onStepChanged: (index: Int) -> Unit = {}
    private var stepCount = 1
    private var index = 0
    private var defaultIndex = 0
    private var describeStep: (Int) -> String = { "" }
    // Posisi geser dalam langkah, belum dibulatkan
    private var dragPosition = 0f

    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = dp(1).toFloat() * 1.5f
        strokeCap = Paint.Cap.ROUND
    }
    private val centerLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ACCENT_COLOR
        strokeWidth = dp(3).toFloat()
        strokeCap = Paint.Cap.ROUND
    }
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            dragPosition = index.toFloat()
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            dragPosition = (dragPosition + distanceX / dp(STEP_SPACING_DP))
                .coerceIn(0f, (stepCount - 1).toFloat())
            changeTo(dragPosition.roundToInt())
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            changeTo(defaultIndex)
            return true
        }
    })

    init {
        isFocusable = true
    }

    /** [describe] memberi teks untuk pembaca layar di tiap langkah. */
    fun show(stepCount: Int, index: Int, defaultIndex: Int, describe: (Int) -> String) {
        this.stepCount = stepCount
        this.defaultIndex = defaultIndex
        describeStep = describe
        showStep(index.coerceIn(0, stepCount - 1))
    }

    private fun showStep(newIndex: Int) {
        index = newIndex
        contentDescription = describeStep(index)
        invalidate()
    }

    private fun changeTo(newIndex: Int) {
        val clamped = newIndex.coerceIn(0, stepCount - 1)
        if (clamped == index) return
        showStep(clamped)
        onStepChanged(clamped)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        gestures.onTouchEvent(event)
        return true
    }

    override fun getAccessibilityClassName(): CharSequence = SeekBar::class.java.name

    // Tanpa ini pembaca layar tidak bisa menggeser penggaris
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: android.os.Bundle?): Boolean {
        when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> changeTo(index + 1)
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> changeTo(index - 1)
            else -> return super.performAccessibilityAction(action, arguments)
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val centerX = width / 2f
        val centerY = height / 2f
        for (step in 0 until stepCount) {
            val x = centerX + (step - index) * dp(STEP_SPACING_DP)
            if (x < 0 || x > width) continue
            val isLong = (step - defaultIndex) % TICKS_PER_LONG_TICK == 0
            val half = dp(if (isLong) LONG_TICK_DP else SHORT_TICK_DP) / 2f
            tick.alpha = if (isLong) 0xCC else 0x59
            canvas.drawLine(x, centerY - half, x, centerY + half, tick)
        }
        canvas.drawLine(centerX, centerY - dp(LONG_TICK_DP), centerX, centerY + dp(LONG_TICK_DP), centerLine)
    }
}
