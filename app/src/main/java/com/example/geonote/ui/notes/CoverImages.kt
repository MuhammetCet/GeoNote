package com.example.geonote.ui.notes

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import android.view.View
import android.widget.ImageView
import com.example.geonote.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Listelerdeki küçük kapaklar: arka planda çözülür, önbelleğe alınır. Geri dönüştürülen satıra
// eski görsel düşmesin diye görünümün etiketi istenen metinle karşılaştırılır.
object CoverImages {
    private val cache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val scope by lazy { MainScope() }

    fun decodeThumb(thumb: String): Bitmap? = try {
        val bytes = Base64.decode(thumb, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (e: IllegalArgumentException) {
        null // bozuk metin
    }

    fun bindThumb(view: ImageView, thumb: String) {
        view.clipToOutline = true
        view.setTag(R.id.tag_thumb, thumb)
        view.setImageDrawable(null)
        view.visibility = if (thumb.isEmpty()) View.GONE else View.VISIBLE
        if (thumb.isEmpty()) return
        cache.get(thumb)?.let { view.setImageBitmap(it); return }
        scope.launch {
            val bitmap = withContext(Dispatchers.Default) { decodeThumb(thumb) } ?: return@launch
            cache.put(thumb, bitmap)
            if (view.getTag(R.id.tag_thumb) == thumb) view.setImageBitmap(bitmap)
        }
    }
}
