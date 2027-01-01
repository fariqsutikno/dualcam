package com.fariq.dualcam.ui

import android.annotation.SuppressLint
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Ketuk, tahan, cubit, dan geser satu jari di preview. Titik diberikan 0..1, geseran dalam piksel
 * sejak jari menyentuh, di sumbu yang dominan saat melewati touch slop. Jari kedua membatalkan
 * ketuk, tahan, dan geser.
 */
@SuppressLint("ClickableViewAccessibility")
fun View.watchPreviewGestures(
    onTap: (x: Float, y: Float) -> Unit,
    onLongPress: (x: Float, y: Float) -> Unit,
    onPinch: (factor: Float) -> Unit,
    onDragStart: (isHorizontal: Boolean) -> Unit,
    onDrag: (distancePx: Float) -> Unit,
) {
    val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            onTap(e.x / width, e.y / height)
            return true
        }

        override fun onLongPress(e: MotionEvent) = onLongPress(e.x / width, e.y / height)
    })
    val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            onPinch(detector.scaleFactor)
            return true
        }
    }).apply { isQuickScaleEnabled = false }
    val touchSlopPx = ViewConfiguration.get(context).scaledTouchSlop
    var downX = 0f
    var downY = 0f
    var isHorizontalDrag: Boolean? = null
    var isDragCancelled = false
    fun trackDrag(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                isHorizontalDrag = null
                isDragCancelled = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> isDragCancelled = true
            MotionEvent.ACTION_MOVE -> {
                if (isDragCancelled) return
                val x = event.x - downX
                val y = event.y - downY
                // Ambang yang sama membuat GestureDetector membuang ketuk dan tahan
                if (isHorizontalDrag == null && hypot(x, y) > touchSlopPx) {
                    isHorizontalDrag = (abs(x) > abs(y)).also(onDragStart)
                }
                isHorizontalDrag?.let { onDrag(if (it) x else y) }
            }
        }
    }
    // GestureDetector sendiri sudah membuang ketuk dan tahan begitu ada jari kedua
    setOnTouchListener { _, event ->
        pinch.onTouchEvent(event)
        taps.onTouchEvent(event)
        trackDrag(event)
        true
    }
}
