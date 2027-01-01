package com.fariq.dualcam.ui

import android.annotation.SuppressLint
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/** Ketuk, tahan, dan cubit di preview. Titik diberikan 0..1. Jari kedua membatalkan ketuk dan tahan. */
@SuppressLint("ClickableViewAccessibility")
fun View.watchPreviewGestures(
    onTap: (x: Float, y: Float) -> Unit,
    onLongPress: (x: Float, y: Float) -> Unit,
    onPinch: (factor: Float) -> Unit,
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
    // GestureDetector sendiri sudah membuang ketuk dan tahan begitu ada jari kedua
    setOnTouchListener { _, event ->
        pinch.onTouchEvent(event)
        taps.onTouchEvent(event)
        true
    }
}
