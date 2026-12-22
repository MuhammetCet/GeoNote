package com.example.geonote.ui.common

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.PopupMenu
import androidx.annotation.MenuRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.ui.NavigationUI
import com.example.geonote.R
import java.lang.ref.WeakReference
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * "Magic" alt menü: seçili öğenin ikonu üstte yüzen turkuaz bir dairenin içine yükselir, çubuğun üst
 * kenarındaki çentik daireyle birlikte yaylanarak kayar. Her şey onDraw'da çizilir; dokunma ve
 * erişilebilirlik için öğe başına şeffaf bir View vardır. Üst yarısı çubuğun dışına taştığı için
 * üst katmanın clipChildren'i kapalı olmalıdır.
 */
class MagicBottomBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : ViewGroup(context, attrs, defStyleAttr) {

    private class Item(val id: Int, val title: CharSequence, val icon: Drawable?, val hit: View)

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val barHeight = dp(72f)
    private val circleRadius = dp(28f)
    private val notchRadius = circleRadius + dp(8f)
    private val notchSmoothing = dp(14f)
    private val cornerRadius = dp(24f)
    private val iconHalf = dp(12f)
    private val labelCenterY = dp(47f)

    private val colorSelected = ResourcesCompat.getColor(resources, R.color.okyanus, null)
    private val colorFill = ResourcesCompat.getColor(resources, R.color.okyanus_dolgu, null)
    private val colorIdle = ResourcesCompat.getColor(resources, R.color.soluk, null)
    private val colorSurface = ResourcesCompat.getColor(resources, R.color.yuzey, null)
    private val colorLine = ResourcesCompat.getColor(resources, R.color.cizgi, null)

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorSurface
        setShadowLayer(dp(10f), 0f, -dp(2f), 0x26000000)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = colorLine
    }
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorFill
        setShadowLayer(dp(8f), 0f, dp(3f), 0x400E7490)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorSelected
        textSize = 12f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
        typeface = ResourcesCompat.getFont(context, R.font.nunito_bold) ?: Typeface.DEFAULT_BOLD
    }
    private val path = Path()

    private val menu: Menu = PopupMenu(context, this).menu
    private val items = ArrayList<Item>()

    private var selectedIndex = 0
    private var indicatorX = 0f
    private var circleScale = 1f
    private var bounceIndex = -1
    private var bounceT = 0f
    private var progress = FloatArray(0)

    private var animator: ValueAnimator? = null
    private var selectedListener: ((Int) -> Boolean)? = null
    private var reselectedListener: ((Int) -> Unit)? = null

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    val selectedItemId: Int get() = items.getOrNull(selectedIndex)?.id ?: View.NO_ID

    val itemIds: List<Int> get() = items.map { it.id }

    fun menuItem(id: Int): MenuItem? = menu.findItem(id)

    fun inflateMenu(@MenuRes menuRes: Int) {
        animator?.cancel()
        removeAllViews()
        items.clear()
        menu.clear()
        android.view.MenuInflater(context).inflate(menuRes, menu)
        for (i in 0 until menu.size()) {
            val mi = menu.getItem(i)
            if (!mi.isVisible) continue
            val index = items.size
            val hit = View(context).apply {
                isFocusable = true
                isClickable = true
                contentDescription = mi.title
                setOnClickListener { onItemClicked(index) }
            }
            addView(hit)
            items += Item(mi.itemId, mi.title ?: "", mi.icon?.constantState?.newDrawable()?.mutate(), hit)
        }
        progress = FloatArray(items.size)
        selectedIndex = 0
        applySelectedSemantics()
        snap()
    }

    fun setOnItemSelectedListener(listener: ((Int) -> Boolean)?) {
        selectedListener = listener
    }

    fun setOnItemReselectedListener(listener: ((Int) -> Unit)?) {
        reselectedListener = listener
    }

    /** Programatik seçim: dinleyiciyi çağırmaz (gezinme tekrar tetiklenmesin). */
    fun setSelectedItemId(id: Int, animate: Boolean = true) {
        val index = items.indexOfFirst { it.id == id }
        if (index >= 0) select(index, animate)
    }

    private fun onItemClicked(index: Int) {
        val id = items[index].id
        if (index == selectedIndex) {
            reselectedListener?.invoke(id)
            return
        }
        if (selectedListener?.invoke(id) != false) select(index, true)
    }

    private fun select(index: Int, animate: Boolean) {
        if (index == selectedIndex && animator == null) {
            applySelectedSemantics()
            return
        }
        selectedIndex = index
        applySelectedSemantics()
        if (animate && shouldAnimate()) animateTo(index) else snap()
    }

    private fun shouldAnimate(): Boolean {
        val enabled = Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()
        return enabled && isLaidOut && isShown && width > 0
    }

    private fun applySelectedSemantics() {
        items.forEachIndexed { i, item ->
            item.hit.isSelected = i == selectedIndex
            ViewCompat.setStateDescription(item.hit, if (i == selectedIndex) "Seçili" else null)
        }
    }

    private fun targetX(index: Int): Float = clampX(MagicBarGeometry.itemCenterX(index, items.size, width.toFloat()))

    // Çentik kenara taşmasın: daire ve çentik çubuğun içinde kalır (yaylanma payı dahil)
    private fun clampX(x: Float): Float {
        val pad = notchRadius + notchSmoothing
        return if (width <= 2 * pad) width / 2f else x.coerceIn(pad, width - pad)
    }

    private fun snap() {
        animator?.cancel()
        animator = null
        bounceIndex = -1
        circleScale = 1f
        for (i in progress.indices) progress[i] = if (i == selectedIndex) 1f else 0f
        if (items.isNotEmpty() && width > 0) indicatorX = targetX(selectedIndex)
        invalidate()
    }

    private fun animateTo(index: Int) {
        animator?.cancel()
        val fromX = indicatorX
        val toX = targetX(index)
        val startP = progress.copyOf()
        val overshoot = OvershootInterpolator(1.2f)
        val decel = DecelerateInterpolator(1.5f)
        bounceIndex = index
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedFraction
                val pos = overshoot.getInterpolation(t)
                indicatorX = fromX + (toX - fromX) * pos
                val e = decel.getInterpolation(t)
                for (i in progress.indices) {
                    val target = if (i == index) 1f else 0f
                    progress[i] = startP[i] + (target - startP[i]) * e
                }
                circleScale = 0.9f + 0.1f * e
                bounceT = t
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(a: android.animation.Animator) { cancelled = true }
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (cancelled) return
                    animator = null
                    bounceIndex = -1
                    circleScale = 1f
                    snap()
                }
            })
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = (barHeight + paddingBottom).toInt()
        setMeasuredDimension(w, h)
        val itemW = if (items.isEmpty()) 0 else w / items.size
        for (item in items) {
            item.hit.measure(
                MeasureSpec.makeMeasureSpec(itemW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val itemW = if (items.isEmpty()) 0 else w / items.size
        items.forEachIndexed { i, item -> item.hit.layout(i * itemW, 0, (i + 1) * itemW, b - t) }
        if (animator == null) snap()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (animator == null) snap()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || items.isEmpty()) return

        // Çubuk: üst kenarda çentik, üst köşeler yuvarlak
        val n = MagicBarGeometry.notch(indicatorX, notchRadius, notchSmoothing)
        val cr = min(cornerRadius, n.startX).coerceAtLeast(0f)
        val cr2 = min(cornerRadius, w - n.endX).coerceAtLeast(0f)
        path.rewind()
        path.moveTo(0f, h)
        path.lineTo(0f, cr)
        path.quadTo(0f, 0f, cr, 0f)
        path.lineTo(n.startX, 0f)
        path.cubicTo(n.c1x, n.c1y, n.c2x, n.c2y, n.bottomX, n.depth)
        path.cubicTo(n.c3x, n.c3y, n.c4x, n.c4y, n.endX, 0f)
        path.lineTo(w - cr2, 0f)
        path.quadTo(w, 0f, w, cr2)
        path.lineTo(w, h)
        path.close()
        canvas.drawPath(path, barPaint)
        canvas.drawPath(path, linePaint)

        // Yüzen daire: merkezi çubuğun üst kenarında
        canvas.save()
        canvas.scale(circleScale, circleScale, indicatorX, 0f)
        canvas.drawCircle(indicatorX, 0f, circleRadius, circlePaint)
        canvas.restore()

        items.forEachIndexed { i, item ->
            val p = progress.getOrElse(i) { 0f }.coerceIn(0f, 1f)
            val cx = MagicBarGeometry.itemCenterX(i, items.size, w)
            // İkon: boşta çubuğun ortasında, seçilince dairenin içine yükselir
            val iy = barHeight / 2f * (1f - p)
            val scale = if (i == bounceIndex) 1f + 0.15f * sin(PI.toFloat() * bounceT) else 1f
            item.icon?.let { d ->
                d.setState(if (p > 0.5f) CHECKED else EMPTY)
                d.setTint(ColorUtils.blendARGB(colorIdle, Color.WHITE, p))
                d.setBounds(-iconHalf.toInt(), -iconHalf.toInt(), iconHalf.toInt(), iconHalf.toInt())
                canvas.save()
                canvas.translate(cx, iy)
                canvas.scale(scale, scale)
                d.draw(canvas)
                canvas.restore()
            }
            // Etiket: seçilince altta belirir
            if (p > 0.02f) {
                labelPaint.alpha = (255 * p).toInt()
                val baseline = labelCenterY + dp(6f) * (1f - p) - (labelPaint.ascent() + labelPaint.descent()) / 2f
                canvas.drawText(item.title.toString(), cx, baseline, labelPaint)
            }
        }
    }

    private companion object {
        val CHECKED = intArrayOf(android.R.attr.state_checked)
        val EMPTY = intArrayOf()
    }
}

/** NavigationUI davranışını yansıtır: dokunuş hedefe gider, hedef değişince (geri dahil) sekme seçilir. */
fun MagicBottomBar.setupWithNavController(navController: NavController) {
    setOnItemSelectedListener { id ->
        val item = menuItem(id)
        item != null && NavigationUI.onNavDestinationSelected(item, navController)
    }
    val ref = WeakReference(this)
    navController.addOnDestinationChangedListener(object : NavController.OnDestinationChangedListener {
        override fun onDestinationChanged(
            controller: NavController, destination: NavDestination, arguments: android.os.Bundle?
        ) {
            val bar = ref.get()
            if (bar == null) {
                controller.removeOnDestinationChangedListener(this)
                return
            }
            val match = bar.itemIds.firstOrNull { id -> destination.hierarchy.any { it.id == id } }
            if (match != null) bar.setSelectedItemId(match, animate = true)
        }
    })
}
