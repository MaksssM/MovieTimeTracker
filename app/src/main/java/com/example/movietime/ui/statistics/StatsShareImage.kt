package com.example.movietime.ui.statistics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.example.movietime.R

/**
 * Renders a shareable 1080px-wide stats card (all-time totals + top poster
 * collage) to a Bitmap. Pure canvas drawing, no assets needed.
 */
object StatsShareImage {

    private const val WIDTH = 1080
    private const val HEIGHT = 1560
    private const val MARGIN = 64f
    private const val GRID_TOP = 440f
    private const val GRID_GAP = 18f
    private const val POSTER_COUNT = 6

    fun build(
        context: Context,
        totalTimeText: String,
        movies: Int,
        tvShows: Int,
        episodes: Int,
        posterBitmaps: List<Bitmap?>
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Background: deep monochrome gradient matching the app theme.
        val bgPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, HEIGHT.toFloat(),
                Color.parseColor("#101014"), Color.parseColor("#1E1E2A"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        val bold = ResourcesCompat.getFont(context, R.font.montserrat_bold)
            ?: Typeface.DEFAULT_BOLD
        val semi = ResourcesCompat.getFont(context, R.font.montserrat_semibold)
            ?: Typeface.DEFAULT_BOLD

        fun drawText(
            text: String,
            sizePx: Float,
            color: Int,
            typeface: Typeface,
            x: Float,
            y: Float,
            align: Paint.Align = Paint.Align.LEFT,
            letterSpacing: Float = 0f
        ) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = sizePx
                this.typeface = typeface
                textAlign = align
                this.letterSpacing = letterSpacing
            }
            canvas.drawText(text, x, y, paint)
        }

        // Header
        drawText(
            "MOVIETIME", 30f, Color.parseColor("#A1A1AA"), semi,
            MARGIN, 116f, letterSpacing = 0.22f
        )
        drawText(
            context.getString(R.string.share_stats_title), 64f,
            Color.WHITE, bold, MARGIN, 196f
        )

        // Big total watch time
        drawText(totalTimeText, 118f, Color.WHITE, bold, MARGIN, 338f)
        drawText(
            context.getString(R.string.total_watch_time), 30f,
            Color.parseColor("#A1A1AA"), semi, MARGIN, 392f
        )

        // Poster collage 3x2
        val cellW = (WIDTH - MARGIN * 2 - GRID_GAP * 2) / 3
        val cellH = cellW * 1.5f
        val placeholderPaint = Paint().apply { color = Color.parseColor("#26262E") }
        for (index in 0 until POSTER_COUNT) {
            val col = index % 3
            val row = index / 3
            val left = MARGIN + col * (cellW + GRID_GAP)
            val top = GRID_TOP + row * (cellH + GRID_GAP)
            val rect = RectF(left, top, left + cellW, top + cellH)
            val clipPath = Path().apply { addRoundRect(rect, 20f, 20f, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRect(rect, placeholderPaint)
            val poster = posterBitmaps.getOrNull(index)
            if (poster != null) {
                val scale = maxOf(cellW / poster.width, cellH / poster.height)
                val scaledW = poster.width * scale
                val scaledH = poster.height * scale
                val dx = left + (cellW - scaledW) / 2
                val dy = top + (cellH - scaledH) / 2
                canvas.drawBitmap(
                    poster, null,
                    RectF(dx, dy, dx + scaledW, dy + scaledH),
                    Paint(Paint.FILTER_BITMAP_FLAG)
                )
            }
            canvas.restore()
        }

        // Bottom stats row: movies / TV shows / episodes
        val statsTop = GRID_TOP + cellH * 2 + GRID_GAP + 84f
        val centerX = floatArrayOf(WIDTH * 0.25f, WIDTH * 0.5f, WIDTH * 0.75f)
        val numbers = listOf(movies.toString(), tvShows.toString(), episodes.toString())
        val labels = listOf(
            context.getString(R.string.movies),
            context.getString(R.string.tv_shows),
            context.getString(R.string.episodes)
        )
        for (i in 0..2) {
            drawText(numbers[i], 60f, Color.WHITE, bold, centerX[i], statsTop, Paint.Align.CENTER)
            drawText(
                labels[i], 27f, Color.parseColor("#A1A1AA"), semi,
                centerX[i], statsTop + 44f, Paint.Align.CENTER
            )
        }

        return bitmap
    }
}
