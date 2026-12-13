package com.example.movietime.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Extracts a representative (dominant/muted) color from artwork and turns it
 * into ambient UI tints: poster scrims, glows, card backgrounds. The home
 * hero predates this helper and keeps its own copy; everything else shares
 * this so the treatment stays consistent.
 */
object PaletteTint {

    fun dominantFromPalette(palette: Palette): Int? =
        palette.getDominantColor(Color.TRANSPARENT).takeIf { it != Color.TRANSPARENT }
            ?: palette.getMutedColor(Color.TRANSPARENT).takeIf { it != Color.TRANSPARENT }
            ?: palette.getVibrantColor(Color.TRANSPARENT).takeIf { it != Color.TRANSPARENT }

    fun dominantFromBitmap(bitmap: Bitmap): Int? =
        dominantFromPalette(Palette.from(bitmap).maximumColorCount(12).generate())

    /** Fetches a small copy of [url] through Coil (memory-cache friendly) and extracts its dominant color. */
    suspend fun dominantFromUrl(context: Context, url: String): Int? = try {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(160, 160)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(request)
        val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return null
        withContext(Dispatchers.Default) { dominantFromBitmap(bitmap) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Darkens [color] toward black — scrims/tints stay readable under white text. */
    fun darkened(color: Int, blackFactor: Float = 0.62f): Int =
        ColorUtils.blendARGB(color, Color.BLACK, blackFactor)

    /** Boosts saturation/brightness so muted poster colors read as vivid tints. */
    fun vivid(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[1] = (hsv[1] * 1.6f).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] * 1.15f).coerceIn(0f, 1f)
        return Color.HSVToColor(hsv)
    }

    /** Vivid + moderately darkened — the strong-but-readable scrim color. */
    fun saturatedDarkened(color: Int, blackFactor: Float = 0.38f): Int =
        darkened(vivid(color), blackFactor)

    /** Vertical transparent → [color] gradient used as a poster scrim/glow. */
    fun verticalScrim(color: Int, endAlpha: Int = 235): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, ColorUtils.setAlphaComponent(color, endAlpha))
        )

    /** [base] shifted [fraction] of the way toward [tint] (0 = base, 1 = tint). */
    fun blendOn(base: Int, tint: Int, fraction: Float): Int =
        ColorUtils.blendARGB(base, tint, fraction.coerceIn(0f, 1f))
}
