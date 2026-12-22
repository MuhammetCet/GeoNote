package com.example.geonote.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject

class AndroidPhotoEncoder @Inject constructor(
    @ApplicationContext private val context: Context
) : PhotoEncoder {

    override suspend fun encodeProfilePhoto(uri: String): String? = withContext(Dispatchers.IO) {
        try {
            val source = decode(Uri.parse(uri)) ?: return@withContext null
            val crop = centerSquare(source.width, source.height)
            val square = Bitmap.createBitmap(source, crop.x, crop.y, crop.size, crop.size)
            val scaled = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
            // Önce iyi kalite; çok büyük çıkarsa kaliteyi düşür (kural sınırı 200 000 karakter)
            for (quality in intArrayOf(82, 70, 55)) {
                val bytes = ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
                val text = Base64.encodeToString(bytes, Base64.NO_WRAP)
                if (text.length <= MAX_CHARS) return@withContext text
            }
            null
        } catch (e: Exception) {
            Log.w("PhotoEncoder", "Fotoğraf hazırlanamadı: ${e.message}")
            null
        }
    }

    // Yeniden sıkıştırma EXIF bilgisini (GPS konumu dahil) tamamen siler; yalnız pikseller kalır
    override suspend fun encodeCover(uri: String): CoverPhoto? = withContext(Dispatchers.IO) {
        try {
            val source = decodeCoverSource(Uri.parse(uri)) ?: return@withContext null
            var side = COVER_SIZE
            var full: ByteArray? = null
            while (full == null && side >= 480) {
                full = compressToFit(scaled(source, side), intArrayOf(85, 75, 65, 55), COVER_MAX_CHARS)
                side = side * 4 / 5
            }
            val thumb = compressToFit(scaled(source, THUMB_SIZE), intArrayOf(75, 60, 45), THUMB_MAX_CHARS)
            if (full == null || thumb == null) null
            else CoverPhoto(full, Base64.encodeToString(thumb, Base64.NO_WRAP))
        } catch (e: Exception) {
            Log.w("PhotoEncoder", "Fotoğraf hazırlanamadı: ${e.message}")
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    // Beyaz zemine çizer: saydam PNG, JPEG'de siyah olmasın
    private fun scaled(source: Bitmap, maxLong: Int): Bitmap {
        val (w, h) = fitWithin(source.width, source.height, maxLong)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    private fun compressToFit(bitmap: Bitmap, qualities: IntArray, maxChars: Int): ByteArray? {
        for (quality in qualities) {
            val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            if (base64Length(bytes.size) <= maxChars) return bytes
        }
        return null
    }

    // Belleğe sığacak ölçüde (uzun kenar ~1080-2160) ve EXIF yönü düzeltilmiş okur
    private fun decodeCoverSource(uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val sample = decodeSampleSize(maxOf(info.size.width, info.size.height), COVER_SIZE)
                decoder.setTargetSize(info.size.width / sample, info.size.height / sample)
            }
        }
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val long = maxOf(bounds.outWidth, bounds.outHeight)
        if (long <= 0) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = decodeSampleSize(long, COVER_SIZE) }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        // API 24-27: BitmapFactory yönü düzeltmez
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun decode(uri: Uri): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder fotoğrafın yönünü (EXIF) kendisi düzeltir
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val short = minOf(info.size.width, info.size.height)
                val sample = decodeSampleSize(short, SIZE)
                decoder.setTargetSize(info.size.width / sample, info.size.height / sample)
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val short = minOf(bounds.outWidth, bounds.outHeight)
            if (short <= 0) null else {
                val opts = BitmapFactory.Options().apply { inSampleSize = decodeSampleSize(short, SIZE) }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            }
        }

    private companion object {
        const val SIZE = 256
        const val MAX_CHARS = 200_000
        const val COVER_SIZE = 1080
        const val COVER_MAX_CHARS = 400_000
        const val THUMB_SIZE = 160
        const val THUMB_MAX_CHARS = 16_000
    }
}
