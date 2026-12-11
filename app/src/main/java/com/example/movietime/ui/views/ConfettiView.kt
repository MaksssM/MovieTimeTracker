package com.example.movietime.ui.views

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.random.Random

/**
 * Lightweight confetti burst overlay (no assets): spawn falling paper
 * rectangles in monochrome + amber/green accents and fade them out.
 * Non-clickable; call [burst] when a season/series completes.
 */
class ConfettiView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Particle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var rotation: Float,
        var rotationSpeed: Float,
        var size: Float,
        val color: Int,
        var alpha: Float = 1f
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particles = mutableListOf<Particle>()
    private var animator: ValueAnimator? = null
    private var lastFrameTime = 0L
    private val density = resources.displayMetrics.density

    private val colors = intArrayOf(
        Color.parseColor("#FAFAFA"),
        Color.parseColor("#FBBF24"),
        Color.parseColor("#34D399"),
        Color.parseColor("#A1A1AA"),
        Color.parseColor("#E4E4E7")
    )

    init {
        isClickable = false
        isFocusable = false
    }

    fun burst(count: Int = 70) {
        val w = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        particles.clear()
        repeat(count) {
            particles += Particle(
                x = Random.nextFloat() * w,
                y = -20f * density - Random.nextFloat() * 80f * density,
                vx = (Random.nextFloat() - 0.5f) * 260f * density,
                vy = (120f + Random.nextFloat() * 260f) * density,
                rotation = Random.nextFloat() * 360f,
                rotationSpeed = (Random.nextFloat() - 0.5f) * 720f,
                size = (6f + Random.nextFloat() * 9f) * density,
                color = colors.random()
            )
        }
        animator?.cancel()
        lastFrameTime = 0L
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = BURST_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { onFrame(it.animatedFraction) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    particles.clear()
                    lastFrameTime = 0L
                    invalidate()
                }
            })
            start()
        }
        invalidate()
    }

    private fun onFrame(fraction: Float) {
        val now = System.currentTimeMillis()
        val dt = if (lastFrameTime == 0L) 0.016f else (now - lastFrameTime) / 1000f
        lastFrameTime = now
        val fade = (1f - fraction).coerceIn(0f, 1f)
        for (p in particles) {
            p.vy += 900f * density * dt
            p.vx *= (1f - 0.6f * dt).coerceAtLeast(0f)
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.rotation += p.rotationSpeed * dt
            p.alpha = fade
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.style = Paint.Style.FILL
        for (p in particles) {
            paint.color = p.color
            paint.alpha = (p.alpha.coerceIn(0f, 1f) * 255).toInt()
            canvas.save()
            canvas.translate(p.x, p.y)
            canvas.rotate(p.rotation)
            val hw = p.size / 2
            val hh = p.size / 4
            canvas.drawRect(-hw, -hh, hw, hh, paint)
            canvas.restore()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        particles.clear()
        lastFrameTime = 0L
        super.onDetachedFromWindow()
    }

    private companion object {
        const val BURST_DURATION_MS = 1600L
    }
}
