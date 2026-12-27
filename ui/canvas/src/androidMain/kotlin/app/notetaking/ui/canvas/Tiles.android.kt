package app.notetaking.ui.canvas

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Copying a tile to the graphics chip while scrolling would cost frames, so it happens before. */
actual fun ImageBitmap.forScreen(): ImageBitmap = asAndroidBitmap().copy(Bitmap.Config.HARDWARE, false)?.asImageBitmap() ?: this
