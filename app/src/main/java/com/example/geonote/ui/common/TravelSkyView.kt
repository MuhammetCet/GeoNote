package com.example.geonote.ui.common

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.example.geonote.R
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// Seyahat sahnesi: gün batımı gradyanı, güneş parıltısı, yıldızlar, iki katmanlı bulut,
// dağ siluetleri ve yavaşça süzülen kâğıt uçak (kesikli iz bırakır). Tek bir sonsuz animatör
// sürer; görünmezken durur, sistem animasyonları kapalıysa statik çizer. onDraw'da nesne üretilmez.
class TravelSkyView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val d = resources.displayMetrics.density
    private val cTop = ContextCompat.getColor(context, R.color.okyanus_koyu)
    private val cBottom = ContextCompat.getColor(context, R.color.gunbatimi)

    private val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val cloudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val mountainFar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cTop; alpha = 90 }
    private val mountainNear = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cTop; alpha = 150 }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val planePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val planeShade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD6E4EA.toInt() }

    private val farPath = Path()
    private val nearPath = Path()
    private val planeBody = Path().apply {
        moveTo(1f, 0f); lineTo(-1f, -0.75f); lineTo(-0.35f, 0f); close()
    }
    private val planeFold = Path().apply {
        moveTo(1f, 0f); lineTo(-0.35f, 0f); lineTo(-0.8f, 0.6f); close()
    }

    // x (0..1), y (0..1 üst yarı), faz
    private val stars = floatArrayOf(
        0.10f, 0.10f, 0.0f, 0.24f, 0.22f, 0.3f, 0.38f, 0.08f, 0.6f, 0.52f, 0.18f, 0.15f,
        0.66f, 0.07f, 0.45f, 0.80f, 0.20f, 0.75f, 0.91f, 0.09f, 0.9f, 0.46f, 0.30f, 0.5f
    )
    // Bulut: x oranı, y oranı, ölçek
    private val farClouds = floatArrayOf(0.05f, 0.30f, 1.0f, 0.55f, 0.20f, 0.8f, 0.85f, 0.36f, 0.9f)
    private val nearClouds = floatArrayOf(0.20f, 0.46f, 1.3f, 0.75f, 0.40f, 1.1f)
    private val laneY = floatArrayOf(0.34f, 0.22f, 0.40f, 0.28f, 0.18f, 0.36f)

    private var u = 0.12f // 0..1, döngü başı
    private var animator: ValueAnimator? = null

    private fun loopMs() = LOOP_MS

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        skyPaint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), cTop, cBottom, Shader.TileMode.CLAMP)
        val sx = w * 0.74f
        val sy = h * 0.80f
        sunPaint.shader = RadialGradient(
            sx, sy, h * 0.75f,
            intArrayOf(0xCCFFE2B0.toInt(), 0x66FFC38A.toInt(), 0x00F4845F),
            floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP
        )
        buildMountains(w.toFloat(), h.toFloat())
    }

    private fun buildMountains(w: Float, h: Float) {
        farPath.reset()
        farPath.moveTo(0f, h)
        farPath.lineTo(0f, h * 0.70f)
        farPath.lineTo(w * 0.14f, h * 0.52f)
        farPath.lineTo(w * 0.26f, h * 0.66f)
        farPath.lineTo(w * 0.42f, h * 0.46f)
        farPath.lineTo(w * 0.58f, h * 0.68f)
        farPath.lineTo(w * 0.74f, h * 0.54f)
        farPath.lineTo(w * 0.90f, h * 0.68f)
        farPath.lineTo(w, h * 0.60f)
        farPath.lineTo(w, h)
        farPath.close()
        nearPath.reset()
        nearPath.moveTo(0f, h)
        nearPath.lineTo(0f, h * 0.80f)
        nearPath.lineTo(w * 0.18f, h * 0.66f)
        nearPath.lineTo(w * 0.34f, h * 0.80f)
        nearPath.lineTo(w * 0.52f, h * 0.72f)
        nearPath.lineTo(w * 0.70f, h * 0.84f)
        nearPath.lineTo(w * 0.86f, h * 0.72f)
        nearPath.lineTo(w, h * 0.82f)
        nearPath.lineTo(w, h)
        nearPath.close()
    }

    private fun drawCloud(c: Canvas, cx: Float, cy: Float, s: Float) {
        val r = 9f * d * s
        c.drawCircle(cx, cy, r, cloudPaint)
        c.drawCircle(cx + r * 1.1f, cy + r * 0.2f, r * 0.8f, cloudPaint)
        c.drawCircle(cx - r * 1.1f, cy + r * 0.25f, r * 0.7f, cloudPaint)
        c.drawCircle(cx + r * 0.2f, cy + r * 0.45f, r * 0.9f, cloudPaint)
    }

    private fun drawCloudLayer(c: Canvas, data: FloatArray, cycles: Int, alpha: Int) {
        val w = width.toFloat()
        val span = w + 120f * d
        cloudPaint.alpha = alpha
        var i = 0
        while (i < data.size) {
            val frac = (data[i] + u * cycles) % 1f
            val x = frac * span - 60f * d
            drawCloud(c, x, data[i + 1] * height, data[i + 2])
            i += 3
        }
    }

    // Uçağın (x, y) konumu: t 0..1 döngü ilerlemesi
    private fun planeX(t: Float) = -30f * d + t * (width + 60f * d)
    private fun planeY(t: Float, lane: Float): Float =
        lane * height + sin(t * 2f * PI.toFloat() * 1.3f) * 14f * d

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawRect(0f, 0f, w, h, skyPaint)

        // Yıldızlar: üst yarıda yumuşakça yanıp söner
        var i = 0
        while (i < stars.size) {
            val tw = 0.5f + 0.5f * sin((u * 6f + stars[i + 2]) * 2f * PI.toFloat())
            starPaint.alpha = (30 + 150 * tw).toInt()
            c.drawCircle(stars[i] * w, stars[i + 1] * h, (1f + tw) * d, starPaint)
            i += 3
        }

        c.drawRect(0f, 0f, w, h, sunPaint)
        c.drawPath(farPath, mountainFar)
        drawCloudLayer(c, farClouds, 1, 90)

        // Uçak ve izi (bulutların önünde, ön dağların arkasında)
        val loops = 6
        val lp = u * loops
        val loopIndex = lp.toInt().coerceAtMost(loops - 1)
        val t = lp - loopIndex
        val lane = laneY[loopIndex]
        val px = planeX(t)
        val py = planeY(t, lane)
        // İz: geride kalan noktalar, giderek sönen
        var k = 1
        while (k <= 12) {
            val tt = t - k * 0.012f
            if (tt >= 0f) {
                trailPaint.alpha = (170 * (1f - k / 13f)).toInt()
                if (k % 2 == 0) c.drawCircle(planeX(tt), planeY(tt, lane), 1.6f * d, trailPaint)
            }
            k++
        }
        val dydx = (planeY(t + 0.01f, lane) - planeY(t - 0.01f, lane)) / (planeX(t + 0.01f) - planeX(t - 0.01f))
        val angle = Math.toDegrees(atan2(dydx.toDouble(), 1.0)).toFloat()
        // Giriş/çıkışta yumuşak belirme
        val fade = (minOf(t, 1f - t) * 8f).coerceIn(0f, 1f)
        planePaint.alpha = (255 * fade).toInt()
        planeShade.alpha = planePaint.alpha
        c.save()
        c.translate(px, py)
        c.rotate(angle)
        c.scale(13f * d, 13f * d)
        c.drawPath(planeBody, planePaint)
        c.drawPath(planeFold, planeShade)
        c.restore()

        drawCloudLayer(c, nearClouds, 3, 150)
        c.drawPath(nearPath, mountainNear)
    }

    private fun updateRunning() {
        val shouldRun = isAttachedToWindow && isShown && windowVisibility == VISIBLE &&
            ValueAnimator.areAnimatorsEnabled()
        if (shouldRun) {
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = loopMs()
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener { u = it.animatedValue as Float; invalidate() }
                    start()
                }
            }
        } else {
            animator?.cancel()
            animator = null
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); updateRunning() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); updateRunning() }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility); updateRunning()
    }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility); updateRunning()
    }

    private companion object {
        const val LOOP_MS = 42000L // 6 uçuş × 7 sn
    }
}
