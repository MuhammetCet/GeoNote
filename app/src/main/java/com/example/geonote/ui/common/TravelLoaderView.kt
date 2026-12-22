package com.example.geonote.ui.common

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import com.example.geonote.R

// Seyahat temalı yükleme göstergesi: noktalı kavisli rota, rota boyunca uçan kâğıt uçak
// ve varış noktasında atan konum iğnesi. Görünmez/ayrılmışken animasyon durur.
class TravelLoaderView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val okyanus = ContextCompat.getColor(context, R.color.okyanus)
    private val gunbatimi = ContextCompat.getColor(context, R.color.gunbatimi)

    private val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
        color = okyanus
        alpha = 150
    }
    private val planePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gunbatimi }
    private val planeShade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000 }
    private val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = okyanus }
    private val pinHole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = okyanus
    }

    private val route = Path()
    private val measure = PathMeasure()
    private val planePath = Path()
    private val pos = FloatArray(2)
    private val tan = FloatArray(2)
    private var routeLength = 0f
    private var pinX = 0f
    private var pinY = 0f

    private var progress = 0f   // 0..1 uçağın rotadaki yeri
    private var dashPhase = 0f
    private var pulse = 0f      // 0..1 iğne halkası

    private var animator: ValueAnimator? = null
    private val ease = PathInterpolator(0.4f, 0f, 0.2f, 1f)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = resolveSize((160 * density).toInt(), widthMeasureSpec)
        val h = resolveSize((90 * density).toInt(), heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val padX = 18f * density
        val startX = padX
        val startY = h * 0.78f
        pinX = w - padX
        pinY = h * 0.72f
        route.reset()
        route.moveTo(startX, startY)
        route.cubicTo(w * 0.28f, h * 0.02f, w * 0.62f, h * 0.98f, pinX, pinY)
        measure.setPath(route, false)
        routeLength = measure.length
        routePaint.pathEffect = DashPathEffect(floatArrayOf(2f * density, 7f * density), dashPhase)
    }

    override fun onDraw(canvas: Canvas) {
        if (routeLength <= 0f) return
        val dash = 9f * density
        routePaint.pathEffect = DashPathEffect(floatArrayOf(2f * density, 7f * density), -dashPhase * dash)
        canvas.drawPath(route, routePaint)

        // Varış iğnesi: nabız halkası + damla
        val ringR = (6f + 10f * pulse) * density
        ringPaint.alpha = ((1f - pulse) * 160).toInt()
        canvas.drawCircle(pinX, pinY, ringR, ringPaint)
        val r = 6f * density
        canvas.drawCircle(pinX, pinY - r * 1.2f, r, pinPaint)
        planePath.reset()
        planePath.moveTo(pinX - r * 0.8f, pinY - r * 0.7f)
        planePath.lineTo(pinX, pinY + r * 0.6f)
        planePath.lineTo(pinX + r * 0.8f, pinY - r * 0.7f)
        planePath.close()
        canvas.drawPath(planePath, pinPaint)
        canvas.drawCircle(pinX, pinY - r * 1.2f, r * 0.4f, pinHole)

        // Kâğıt uçak: yol üzerinde, teğete göre döner
        measure.getPosTan(progress * routeLength, pos, tan)
        val angle = Math.toDegrees(Math.atan2(tan[1].toDouble(), tan[0].toDouble())).toFloat()
        val s = 9f * density
        canvas.save()
        canvas.translate(pos[0], pos[1] - 2f * density)
        canvas.rotate(angle)
        planePath.reset()
        planePath.moveTo(s * 1.3f, 0f)
        planePath.lineTo(-s, -s * 0.8f)
        planePath.lineTo(-s * 0.45f, 0f)
        planePath.lineTo(-s, s * 0.8f)
        planePath.close()
        canvas.drawPath(planePath, planePaint)
        planePath.reset()
        planePath.moveTo(s * 1.3f, 0f)
        planePath.lineTo(-s * 0.45f, 0f)
        planePath.lineTo(-s, s * 0.8f)
        planePath.close()
        canvas.drawPath(planePath, planeShade)
        canvas.restore()
    }

    private fun start() {
        if (animator != null) return
        if (!ValueAnimator.areAnimatorsEnabled()) {
            // Animasyon kapalıysa sabit kare
            progress = 0.55f
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                progress = ease.getInterpolation(t)
                dashPhase = t
                pulse = t
                invalidate()
            }
            start()
        }
    }

    private fun stop() {
        animator?.let {
            it.removeAllUpdateListeners()
            it.cancel()
        }
        animator = null
    }

    private fun sync() {
        if (isAttachedToWindow && visibility == VISIBLE && windowVisibility == VISIBLE) start() else stop()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        sync()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        sync()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        sync()
    }
}
