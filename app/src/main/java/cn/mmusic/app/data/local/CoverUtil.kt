package cn.mmusic.app.data.local

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/** 封面统一转 JPEG（限边长），避免大图/PNG 写不进 APIC 或文件膨胀 */
object CoverUtil {
    fun compress(bytes: ByteArray, maxEdge: Int = 1200, quality: Int = 88): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        val edge = maxOf(bounds.outWidth, bounds.outHeight)
        while (edge > 0 && edge / sample > maxEdge) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return@runCatching null
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
        bmp.recycle()
        out.toByteArray().takeIf { it.isNotEmpty() }
    }.getOrNull()
}
