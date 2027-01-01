package com.fariq.dualcam.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.OvalShape
import android.util.TypedValue
import android.view.View
import android.widget.Button

private const val ICON_SIZE_DP = 22
private const val BADGE_TEXT_SP = 11f
private const val SHADOW_DP = 3
private val SHADOW_COLOR = Color.argb(0x99, 0, 0, 0)
private val PRESSED_COLOR = ColorStateList.valueOf(Color.argb(0x55, 255, 255, 255))

private fun View.makeButton() {
    isClickable = true
    isFocusable = true
    foreground = RippleDrawable(PRESSED_COLOR, null, ShapeDrawable(OvalShape()))
}

/** Tombol bulat 48 dp berikon; [badge] tulisan kecil di pojoknya. */
class RoundButton(context: Context, iconRes: Int) : View(context) {
    private var icon = loadIcon(iconRes)
    private val circle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CONTROL_COLOR }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, BADGE_TEXT_SP, resources.displayMetrics)
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        color = ACCENT_COLOR
    }
    var isActive = false
        set(value) {
            field = value
            invalidate()
        }
    var badge = ""
        set(value) {
            field = value
            invalidate()
        }

    init {
        makeButton()
    }

    fun showIcon(iconRes: Int) {
        icon = loadIcon(iconRes)
        invalidate()
    }

    private fun loadIcon(iconRes: Int) = checkNotNull(context.getDrawable(iconRes)).mutate()

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onDraw(canvas: Canvas) {
        val centerX = width / 2f
        val centerY = height / 2f
        canvas.drawCircle(centerX, centerY, minOf(centerX, centerY), circle)
        val half = dp(ICON_SIZE_DP) / 2
        icon.setBounds(width / 2 - half, height / 2 - half, width / 2 + half, height / 2 + half)
        icon.setTint(if (isActive) ACCENT_COLOR else Color.WHITE)
        icon.draw(canvas)
        canvas.drawText(badge, width * 0.76f, height * 0.84f, badgePaint)
    }
}

/** Rekam: bulatan merah yang jadi kotak saat merekam. Foto: bulatan putih. */
class ShutterButton(context: Context, private val isRecord: Boolean) : View(context) {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = dp(if (isRecord) 4 else 3).toFloat()
        // Cincin putih harus tetap terlihat di atas preview yang terang
        setShadowLayer(dp(SHADOW_DP).toFloat(), 0f, 0f, SHADOW_COLOR)
    }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (isRecord) RECORD_COLOR else Color.WHITE }
    var isRecording = false
        set(value) {
            field = value
            invalidate()
        }
    var onReleased: () -> Unit = {}

    init {
        makeButton()
    }

    // Satu tempat untuk jari diangkat, digeser keluar, sentuhan dibatalkan, dan tombol dimatikan
    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        if (!pressed) onReleased()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else DISABLED_ALPHA
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onDraw(canvas: Canvas) {
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = minOf(centerX, centerY) - ring.strokeWidth / 2 - dp(SHADOW_DP)
        canvas.drawCircle(centerX, centerY, radius, ring)
        if (isRecording) {
            val half = radius * 0.42f
            val corner = half * 0.35f
            val square = RectF(centerX - half, centerY - half, centerX + half, centerY + half)
            canvas.drawRoundRect(square, corner, corner, disc)
        } else {
            canvas.drawCircle(centerX, centerY, radius * 0.8f, disc)
        }
    }
}
