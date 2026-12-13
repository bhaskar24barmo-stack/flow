package com.whisperflow.ai.service.overlay

import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout

/** Swallows every touch so the service can run its own drag / tap / hold gesture logic. */
class TouchLayer(context: Context) : FrameLayout(context) {
    var touchCallback: ((MotionEvent) -> Boolean)? = null

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    override fun onTouchEvent(event: MotionEvent): Boolean = touchCallback?.invoke(event) ?: false

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
