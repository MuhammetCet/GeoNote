package com.example.geonote.ui.discover

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.geonote.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// Kartı ekran dışında çizer, cache/share'e yazar ve sistem paylaşım penceresini açar
suspend fun shareMemory(context: Context, request: ShareRequest) {
    try {
        val app = context.applicationContext
        val file = withContext(Dispatchers.IO) {
            val dir = File(app.cacheDir, "share")
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() } // eski kartlar birikmesin
            val out = File(dir, "geonote-${System.currentTimeMillis()}.jpg")
            val card = drawCard(app, request)
            out.outputStream().use { card.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            out
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/jpeg")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, shareText(request.title, request.place))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, "Paylaş"))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("ShareCard", "Paylaşılamadı: ${e.message}")
        val message = if (e is ActivityNotFoundException) "Paylaşacak uygulama bulunamadı."
        else "Paylaşım hazırlanamadı."
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}

private const val W = 1080
private const val H = 1350
private const val PHOTO_H = 760
private const val PAD = 72f

// Kart her zaman açık görünümlüdür (karanlık temadan etkilenmez), bu yüzden renkler sabit
private const val PAPER = 0xFFF7F3EC.toInt()
private const val INK = 0xFF13293D.toInt()
private const val MUTED = 0xFF64748B.toInt()
private const val OCEAN = 0xFF0E7490.toInt()
private const val OCEAN_DARK = 0xFF0B4F63.toInt()
private const val SUNSET = 0xFFF4845F.toInt()

private fun drawCard(context: Context, request: ShareRequest): Bitmap {
    val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(PAPER)

    val photo = request.photo?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    if (photo != null) {
        // Ortadan kırparak alanı doldur
        val target = W.toFloat() / PHOTO_H
        val source = if (photo.width.toFloat() / photo.height > target) {
            val w = (photo.height * target).toInt()
            Rect((photo.width - w) / 2, 0, (photo.width + w) / 2, photo.height)
        } else {
            val h = (photo.width / target).toInt()
            Rect(0, (photo.height - h) / 2, photo.width, (photo.height + h) / 2)
        }
        canvas.drawBitmap(photo, source, Rect(0, 0, W, PHOTO_H), Paint(Paint.FILTER_BITMAP_FLAG))
    } else {
        drawSky(canvas)
    }

    val bold = font(context, R.font.nunito_extrabold)
    var y = PHOTO_H + 48f
    fun block(text: String, size: Float, color: Int, face: Typeface, lines: Int, gap: Float) {
        if (text.isBlank()) return
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = size
        paint.color = color
        paint.typeface = face
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, (W - 2 * PAD).toInt())
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        canvas.save()
        canvas.translate(PAD, y)
        layout.draw(canvas)
        canvas.restore()
        y += layout.height + gap
    }
    block(request.title.trim().ifEmpty { "Bir anı" }, 58f, INK, bold, 2, 14f)
    block(request.place?.let { "📍 $it" }.orEmpty(), 34f, OCEAN, bold, 1, 22f)
    block(shareSnippet(request.description), 36f, MUTED, Typeface.DEFAULT, 3, 0f)

    // Alt satır: yazar solda, küçük GeoNote imzası sağda
    val footer = TextPaint(Paint.ANTI_ALIAS_FLAG)
    footer.textSize = 34f
    footer.typeface = bold
    footer.color = INK
    val author = TextUtils.ellipsize(request.author, footer, W * 0.6f, TextUtils.TruncateAt.END)
    canvas.drawText(author.toString(), PAD, H - 56f, footer)
    footer.color = OCEAN
    footer.textAlign = Paint.Align.RIGHT
    canvas.drawText("GeoNote", W - PAD, H - 56f, footer)
    return bitmap
}

// Fotoğraf yoksa: seyahat gradyanı ve kâğıt uçak
private fun drawSky(canvas: Canvas) {
    val sky = Paint()
    sky.shader = LinearGradient(0f, 0f, 0f, PHOTO_H.toFloat(), OCEAN_DARK, SUNSET, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, W.toFloat(), PHOTO_H.toFloat(), sky)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = 0x99FFFFFF.toInt()
    for (i in 1..14) {
        canvas.drawCircle(440f - i * 30f, 390f + i * i * 0.9f, 6f, paint)
    }
    canvas.save()
    canvas.translate(580f, 360f)
    canvas.rotate(-14f)
    canvas.scale(150f, 150f)
    paint.color = 0xFFFFFFFF.toInt()
    canvas.drawPath(Path().apply { moveTo(1f, 0f); lineTo(-1f, -0.75f); lineTo(-0.35f, 0f); close() }, paint)
    paint.color = 0xFFD6E4EA.toInt()
    canvas.drawPath(Path().apply { moveTo(1f, 0f); lineTo(-0.35f, 0f); lineTo(-0.8f, 0.6f); close() }, paint)
    canvas.restore()
}

private fun font(context: Context, id: Int): Typeface =
    runCatching { ResourcesCompat.getFont(context, id) }.getOrNull() ?: Typeface.DEFAULT_BOLD
