package com.example.geonote.ui.common

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.PathInterpolator

// Ortak hareket yardımcıları: kısa süre, vurgulu yavaşlama eğrisi, sistem animasyonları kapalıysa atla.
object Motion {
    val emphasized = PathInterpolator(0.2f, 0f, 0f, 1f)

    // Alttan hafifçe yükselerek belirir (Günlüğüm başlığı gibi)
    fun fadeInUp(view: View, delayMs: Long = 0L, durationMs: Long = 350L) {
        view.animate().cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            view.alpha = 1f
            view.translationY = 0f
            return
        }
        view.alpha = 0f
        view.translationY = 16f * view.resources.displayMetrics.density
        view.animate()
            .alpha(1f).translationY(0f)
            .setStartDelay(delayMs).setDuration(durationMs)
            .setInterpolator(emphasized)
            .start()
    }
}
