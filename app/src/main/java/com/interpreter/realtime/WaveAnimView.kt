package com.interpreter.realtime

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import kotlin.math.*

class WaveAnimView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private var amplitude = 0f
    private var phase = 0f
    private var isAnimating = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#00D4FF")
    }
    private val paintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val runnable = object : Runnable {
        override fun run() {
            if (isAnimating) {
                phase += 0.12f
                if (amplitude > 0) amplitude -= 0.3f
                amplitude = amplitude.coerceAtLeast(0f)
                invalidate()
                postDelayed(this, 16)
            }
        }
    }

    fun startAnimation() {
        isAnimating = true
        post(runnable)
    }

    fun stopAnimation() {
        isAnimating = false
        amplitude = 0f
        invalidate()
    }

    fun setAmplitude(rms: Float) {
        val normalized = (rms + 2f) / 12f
        amplitude = normalized.coerceIn(0f, 1f) * height * 0.4f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val mid = h / 2f

        // Background bars
        val barCount = 24
        val barW = w / (barCount * 2f)
        val gradient = LinearGradient(0f, 0f, w, 0f,
            Color.parseColor("#0066FF"), Color.parseColor("#00D4FF"), Shader.TileMode.CLAMP)
        paintFill.shader = gradient

        for (i in 0 until barCount) {
            val x = i * (w / barCount) + barW / 2
            val amp = if (isAnimating) {
                val wave = sin(i * 0.5f + phase).toFloat()
                amplitude * wave.absoluteValue.coerceAtLeast(0.05f)
            } else h * 0.02f
            val rect = RectF(x - barW / 2, mid - amp, x + barW / 2, mid + amp)
            val r = barW / 2
            canvas.drawRoundRect(rect, r, r, paintFill)
        }
    }
}
