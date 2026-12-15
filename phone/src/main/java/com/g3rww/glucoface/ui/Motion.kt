package com.g3rww.glucoface.ui

import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView

/** Small UI animations for the phone app. All of them respect "Remove animations". */
object Motion {

    private val enabled get() = ValueAnimator.areAnimatorsEnabled()

    /** Children fade and slide up one after another when the screen opens. */
    fun staggerIn(group: ViewGroup, stepMs: Long = 35L) {
        if (!enabled) return
        val shift = 28f * group.resources.displayMetrics.density
        for (i in 0 until group.childCount) {
            val v = group.getChildAt(i)
            if (v.visibility != View.VISIBLE) continue
            v.alpha = 0f
            v.translationY = shift
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(i * stepMs).setDuration(420L)
                .setInterpolator(DecelerateInterpolator(1.6f))
                .start()
        }
    }

    /** Ends [staggerIn] at once: every child in place and fully shown. */
    fun settle(group: ViewGroup) {
        for (i in 0 until group.childCount) {
            val v = group.getChildAt(i)
            v.animate().cancel()
            v.alpha = 1f
            v.translationY = 0f
        }
    }

    /** Buttons shrink slightly while pressed and spring back. */
    fun pressable(vararg views: View) {
        for (v in views) {
            v.setOnTouchListener { view, e ->
                if (enabled) when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90L).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        view.animate().scaleX(1f).scaleY(1f).setDuration(220L).setInterpolator(OvershootInterpolator(3f)).start()
                }
                false // let the click through
            }
        }
    }

    /** Replaces text with a quick cross-fade (skipped when the text is unchanged). */
    fun setTextFading(view: TextView, text: CharSequence) {
        if (view.text.toString() == text.toString()) return
        if (!enabled || view.text.isNullOrEmpty()) {
            view.text = text
            return
        }
        view.animate().alpha(0f).setDuration(120L).withEndAction {
            view.text = text
            view.animate().alpha(1f).setDuration(200L).start()
        }.start()
    }

    /** Gentle endless float for the fox logo; stops with the view. */
    fun float(view: View) {
        if (!enabled) return
        val amp = 3f * view.resources.displayMetrics.density
        ValueAnimator.ofFloat(0f, (2 * Math.PI).toFloat()).apply {
            duration = 4_000L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val a = it.animatedValue as Float
                view.translationY = kotlin.math.sin(a) * amp
                view.rotation = kotlin.math.sin(a * 0.5f) * 3f
            }
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) = cancel()
            })
            start()
        }
    }

    /** One spin of the view, e.g. on Sync. */
    fun spin(view: View) {
        if (!enabled) return
        view.animate().rotationBy(360f).setDuration(600L).setInterpolator(DecelerateInterpolator()).start()
    }
}
