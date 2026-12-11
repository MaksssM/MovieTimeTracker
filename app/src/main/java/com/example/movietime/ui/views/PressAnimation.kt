package com.example.movietime.ui.views

import android.view.MotionEvent
import android.view.View

/**
 * Subtle press feedback: the card scales down while touched and springs
 * back on release. Returns false from the touch listener so clicks and
 * RecyclerView scrolling keep working untouched.
 */
fun View.applyPressScale(scale: Float = 0.96f) {
    setOnTouchListener { v, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN ->
                v.animate().scaleX(scale).scaleY(scale).setDuration(90).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        }
        false
    }
}
