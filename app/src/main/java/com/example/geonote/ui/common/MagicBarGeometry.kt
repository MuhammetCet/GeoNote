package com.example.geonote.ui.common

/** MagicBottomBar için saf geometri: öğe merkezleri ve üst kenardaki çentiğin Bézier noktaları. */
object MagicBarGeometry {

    fun itemCenterX(index: Int, count: Int, width: Float): Float =
        if (count <= 0) 0f else (index + 0.5f) * width / count

    fun indexAt(x: Float, count: Int, width: Float): Int {
        if (count <= 0 || width <= 0f) return 0
        return (x / (width / count)).toInt().coerceIn(0, count - 1)
    }

    /**
     * Çentik: (startX,0) → (bottomX,depth) → (endX,0), iki kübik Bézier.
     * Yatay teğetle başlar ve biter; dipte de yataydır. c1..c2 sol, c3..c4 sağ segmentin kontrol noktalarıdır.
     * [radius] çentik yarıçapı (daire + boşluk), [smoothing] kenara yumuşak geçiş payı.
     */
    class Notch(
        val startX: Float, val endX: Float, val bottomX: Float, val depth: Float,
        val c1x: Float, val c1y: Float, val c2x: Float, val c2y: Float,
        val c3x: Float, val c3y: Float, val c4x: Float, val c4y: Float,
    )

    fun notch(cx: Float, radius: Float, smoothing: Float): Notch = Notch(
        startX = cx - radius - smoothing,
        endX = cx + radius + smoothing,
        bottomX = cx,
        depth = radius,
        c1x = cx - radius, c1y = 0f,
        c2x = cx - radius * 0.6f, c2y = radius,
        c3x = cx + radius * 0.6f, c3y = radius,
        c4x = cx + radius, c4y = 0f,
    )
}
