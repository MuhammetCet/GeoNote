package com.example.geonote.ui.common

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Outline
import android.view.View
import android.view.ViewAnimationUtils
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import com.example.geonote.R
import com.example.geonote.data.repository.MapType
import com.google.android.gms.maps.GoogleMap
import kotlin.math.hypot

// Google Maps tarzı harita türü düğmesi: DİĞER modun küçük önizlemesini gösterir.
// Dokununca düğme çevrilir, harita eski/yeni anlık görüntüler arasında düğmeden yayılan
// dairesel bir açılışla değişir. Animasyon sürerken dokunuşlar yok sayılır.
class MapTypeSwitcher(
    private val button: View,
    private val preview: ImageView,
    private val label: TextView,
    private val overlayHost: ViewGroup,
    private val mapView: View,
    private val getMap: () -> GoogleMap?,
    private val requestToggle: () -> Unit
) {
    private var isHybrid = false
    private var busy = false
    private var waitingForType = false
    private var oldOverlay: ImageView? = null
    private var newOverlay: ImageView? = null
    private var revealAnimator: Animator? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var snapStageDone = false
    private var minDelayPassed = false
    private var mapLoaded = false
    private val safety = Runnable { finish() }
    private val minDelay = Runnable { minDelayPassed = true; if (mapLoaded) snapNew() }
    private val timeout = Runnable { snapNew() }

    init {
        val radius = 12f * button.resources.displayMetrics.density
        preview.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) =
                outline.setRoundRect(0, 0, v.width, v.height, radius)
        }
        preview.clipToOutline = true
        button.cameraDistance = 8000f * button.resources.displayMetrics.density
        button.setOnClickListener { onTap() }
    }

    // Kayıtlı/kalıcı tür değiştiğinde çağrılır (ilk değer dahil)
    fun onTypeChanged(type: MapType) {
        isHybrid = type == MapType.HYBRID
        if (waitingForType) {
            waitingForType = false
            afterTypeApplied()
        } else if (!busy) {
            showThumb(isHybrid)
        }
    }

    private fun showThumb(hybrid: Boolean) {
        // Önizleme DİĞER modu gösterir
        preview.setImageResource(if (hybrid) R.drawable.ic_preview_map else R.drawable.ic_preview_satellite)
        label.text = if (hybrid) "Harita" else "Uydu"
    }

    private fun onTap() {
        if (busy) return
        val map = getMap()
        if (map == null || !ValueAnimator.areAnimatorsEnabled()) {
            requestToggle()
            return
        }
        busy = true
        handler.postDelayed(safety, 4000)
        flipThumb(!isHybrid)
        map.snapshot { bmp ->
            if (!busy) return@snapshot
            if (bmp != null) oldOverlay = addOverlay(bmp, visible = true)
            waitingForType = true
            requestToggle()
        }
    }

    private fun flipThumb(newHybrid: Boolean) {
        button.animate().rotationY(90f).setDuration(150).setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction {
                showThumb(newHybrid)
                button.rotationY = -90f
                button.animate().rotationY(0f).setDuration(150)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }.start()
    }

    private fun afterTypeApplied() {
        val map = getMap() ?: return finish()
        snapStageDone = false
        minDelayPassed = false
        mapLoaded = false
        map.setOnMapLoadedCallback { mapLoaded = true; if (minDelayPassed) snapNew() }
        handler.postDelayed(minDelay, 400)
        handler.postDelayed(timeout, 1500)
    }

    private fun snapNew() {
        if (snapStageDone || !busy) return
        snapStageDone = true
        handler.removeCallbacks(minDelay)
        handler.removeCallbacks(timeout)
        val map = getMap() ?: return finish()
        map.snapshot { bmp ->
            if (!busy) return@snapshot
            if (bmp == null || oldOverlay == null) return@snapshot finish()
            reveal(bmp)
        }
    }

    private fun reveal(bmp: Bitmap) {
        val over = addOverlay(bmp, visible = false)
        newOverlay = over
        over.post {
            if (!busy || over.parent == null) return@post finish()
            val btnLoc = IntArray(2); val ovLoc = IntArray(2)
            button.getLocationInWindow(btnLoc); over.getLocationInWindow(ovLoc)
            val cx = btnLoc[0] - ovLoc[0] + button.width / 2
            val cy = btnLoc[1] - ovLoc[1] + button.height / 2
            val end = hypot(over.width.toFloat(), over.height.toFloat())
            val anim = ViewAnimationUtils.createCircularReveal(over, cx, cy, 0f, end).apply {
                duration = 550
                interpolator = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(a: Animator) = finish()
                })
            }
            revealAnimator = anim
            over.visibility = View.VISIBLE
            anim.start()
        }
    }

    private fun addOverlay(bmp: Bitmap, visible: Boolean): ImageView {
        val iv = ImageView(overlayHost.context).apply {
            setImageBitmap(bmp)
            scaleType = ImageView.ScaleType.FIT_XY
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            isClickable = true // dokunuşlar animasyon boyunca haritaya gitmesin
            visibility = if (visible) View.VISIBLE else View.INVISIBLE
        }
        val index = overlayHost.indexOfChild(mapView).let { if (it < 0) 0 else it + 1 }
        overlayHost.addView(iv, index, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return iv
    }

    private fun finish() {
        handler.removeCallbacks(safety)
        handler.removeCallbacks(minDelay)
        handler.removeCallbacks(timeout)
        waitingForType = false
        revealAnimator?.removeAllListeners()
        revealAnimator?.cancel()
        revealAnimator = null
        oldOverlay?.let { overlayHost.removeView(it) }
        newOverlay?.let { overlayHost.removeView(it) }
        oldOverlay = null
        newOverlay = null
        busy = false
        showThumb(isHybrid)
    }

    // Görünüm yok edilirken çağır
    fun release() {
        getMap()?.setOnMapLoadedCallback(null)
        button.animate().cancel()
        finish()
    }
}
