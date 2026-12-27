package app.notetaking.ui.canvas

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

actual fun ImageBitmap.toPng(): ByteArray = Image.makeFromBitmap(asSkiaBitmap()).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes
actual fun pictureOf(bytes: ByteArray): ImageBitmap? = try { Image.makeFromEncoded(bytes).toComposeImageBitmap() } catch (e: IllegalArgumentException) { null }

/** An unchangeable copy: the graphics chip keeps it, instead of receiving it again with every frame. */
actual fun ImageBitmap.forScreen(): ImageBitmap = Image.makeFromBitmap(asSkiaBitmap()).toComposeImageBitmap()
