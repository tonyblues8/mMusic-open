package cn.mmusic.app.ui.settings

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/** R-449：选择图片后按槽位自动裁切/缩放/编码；不改变包格式的校验上限。 */
internal data class ProcessedSkinImage(
    val bytes: ByteArray,
    val ext: String,
    val width: Int,
    val height: Int,
    val note: String,
)

internal fun processSkinImage(slot: AssetSlot, ext: String, bytes: ByteArray): ProcessedSkinImage? {
    if (slot.isFont) return ProcessedSkinImage(bytes, ext, 0, 0, "字体不处理")
    // 开屏 GIF 保留动画；不自动缩放（上限仍在包校验里）
    if (ext == "gif" && slot.preserveAnimation) {
        return ProcessedSkinImage(bytes, "gif", 0, 0, "GIF 保留动画")
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val target = slot.targetPx.coerceAtLeast(0)
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (target > 0 && longest / sample > target * 2) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull() ?: return null
    val out: Bitmap
    if (target <= 0) {
        out = decoded
    } else if (slot.cropSquare) {
        val side = minOf(decoded.width, decoded.height)
        val cropped = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
        out = Bitmap.createScaledBitmap(cropped, target, target, true)
        if (cropped !== decoded) cropped.recycle()
    } else {
        val scale = target.toFloat() / longest
        if (scale < 1f) {
            val w = (decoded.width * scale).toInt().coerceAtLeast(1)
            val h = (decoded.height * scale).toInt().coerceAtLeast(1)
            out = Bitmap.createScaledBitmap(decoded, w, h, true)
        } else {
            out = decoded
        }
    }
    val outExt = when {
        slot.base.startsWith("icons/") -> "png"
        slot.base == "logo" || slot.base == "logo-dark" -> "png"
        out.hasAlpha() -> "png"
        else -> "jpg"
    }
    val baos = ByteArrayOutputStream()
    val ok = if (outExt == "png") out.compress(Bitmap.CompressFormat.PNG, 100, baos)
             else out.compress(Bitmap.CompressFormat.JPEG, 90, baos)
    val result = if (ok) ProcessedSkinImage(
        bytes = baos.toByteArray(), ext = outExt, width = out.width, height = out.height,
        note = "已自动处理为 ${out.width}×${out.height} ${outExt.uppercase()}",
    ) else null
    if (out !== decoded) out.recycle()
    decoded.recycle()
    return result
}
