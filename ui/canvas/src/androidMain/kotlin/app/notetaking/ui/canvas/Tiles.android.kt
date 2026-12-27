package app.notetaking.ui.canvas

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap

actual fun ImageBitmap.toPng(): ByteArray = java.io.ByteArrayOutputStream().also { asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
actual fun pictureOf(bytes: ByteArray): ImageBitmap? = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()

actual fun pictureOf(pixels: app.notetaking.application.Pixels): ImageBitmap = Bitmap.createBitmap(pixels.argb, pixels.width, pixels.height, Bitmap.Config.ARGB_8888).asImageBitmap()

/** Copying a tile to the graphics chip while scrolling would cost frames, so it happens before. */
actual fun ImageBitmap.forScreen(): ImageBitmap = asAndroidBitmap().copy(Bitmap.Config.HARDWARE, false)?.asImageBitmap() ?: this

actual fun decodePicture(path: String, maxSide: Int): ImageBitmap? = try {
    android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.io.File(path))) { d, info, _ ->
        d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        val side = maxOf(info.size.width, info.size.height)
        if (side > maxSide) d.setTargetSize(maxOf(1, info.size.width * maxSide / side), maxOf(1, info.size.height * maxSide / side))
    }.asImageBitmap()
} catch (e: android.graphics.ImageDecoder.DecodeException) { null }

actual fun pictureSize(path: String): androidx.compose.ui.unit.IntSize? {
    var size: androidx.compose.ui.unit.IntSize? = null
    try {
        android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.io.File(path))) { d, info, _ -> size = androidx.compose.ui.unit.IntSize(info.size.width, info.size.height); d.setTargetSize(1, 1) }
    } catch (e: android.graphics.ImageDecoder.DecodeException) { return null }
    return size
}

actual fun pixelsOf(image: ImageBitmap): app.notetaking.application.Pixels {
    // Pictures for the screen live in graphics memory and cannot be read there.
    val b = image.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
    return app.notetaking.application.Pixels(b.width, b.height, IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) })
}
