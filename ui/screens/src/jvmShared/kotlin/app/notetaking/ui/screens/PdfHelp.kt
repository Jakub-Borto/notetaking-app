package app.notetaking.ui.screens

import app.notetaking.ui.canvas.decodePicture
import app.notetaking.ui.canvas.toPng
import app.notetaking.ui.design.res.Res
import kotlinx.coroutines.runBlocking

/** The app's own font for the PDF export. Called on background threads. */
fun fontFile(bold: Boolean, italic: Boolean): ByteArray = runBlocking { Res.readBytes("font/figtree_${if (bold && italic) "bold_italic" else if (bold) "bold" else if (italic) "italic" else "regular"}.ttf") }

/** Any picture that the app can show, upright, in a format that PDFs know. */
fun asPng(path: String): ByteArray = (decodePicture(path, 3000) ?: throw java.io.IOException("A picture cannot be read")).toPng()
