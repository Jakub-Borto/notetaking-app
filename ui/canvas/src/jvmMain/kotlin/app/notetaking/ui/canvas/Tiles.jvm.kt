package app.notetaking.ui.canvas

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

actual fun ImageBitmap.toPng(): ByteArray = Image.makeFromBitmap(asSkiaBitmap()).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes
actual fun pictureOf(bytes: ByteArray): ImageBitmap? = try { Image.makeFromEncoded(bytes).toComposeImageBitmap() } catch (e: IllegalArgumentException) { null }

actual fun pictureOf(pixels: app.notetaking.application.Pixels): ImageBitmap {
    val b = java.nio.ByteBuffer.allocate(pixels.argb.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).also { it.asIntBuffer().put(pixels.argb) }.array()
    return Image.makeRaster(org.jetbrains.skia.ImageInfo(pixels.width, pixels.height, org.jetbrains.skia.ColorType.BGRA_8888, org.jetbrains.skia.ColorAlphaType.OPAQUE), b, pixels.width * 4).toComposeImageBitmap()
}

/** An unchangeable copy: the graphics chip keeps it, instead of receiving it again with every frame. */
actual fun ImageBitmap.forScreen(): ImageBitmap = Image.makeFromBitmap(asSkiaBitmap()).toComposeImageBitmap()

private fun open(path: String): Image? = try { Image.makeFromEncoded(java.io.File(path).readBytes()) } catch (e: IllegalArgumentException) { null }

actual fun decodePicture(path: String, maxSide: Int): ImageBitmap? {
    val full = open(path) ?: return null; val side = maxOf(full.width, full.height)
    if (side <= maxSide) return full.toComposeImageBitmap()
    val w = maxOf(1, full.width * maxSide / side); val h = maxOf(1, full.height * maxSide / side)
    val b = org.jetbrains.skia.Bitmap().apply { allocN32Pixels(w, h) }
    full.scalePixels(b.peekPixels()!!, org.jetbrains.skia.FilterMipmap(org.jetbrains.skia.FilterMode.LINEAR, org.jetbrains.skia.MipmapMode.LINEAR), false); full.close()
    return Image.makeFromBitmap(b.setImmutable()).toComposeImageBitmap()
}

actual fun pictureSize(path: String): androidx.compose.ui.unit.IntSize? = open(path)?.let { i -> androidx.compose.ui.unit.IntSize(i.width, i.height).also { i.close() } }

actual fun pixelsOf(image: ImageBitmap) = app.notetaking.application.Pixels(image.width, image.height, IntArray(image.width * image.height).also { image.readPixels(it) })
