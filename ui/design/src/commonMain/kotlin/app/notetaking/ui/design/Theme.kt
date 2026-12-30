package app.notetaking.ui.design

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.ui.design.res.Res
import app.notetaking.ui.design.res.figtree_bold
import app.notetaking.ui.design.res.figtree_bold_italic
import app.notetaking.ui.design.res.figtree_italic
import app.notetaking.ui.design.res.figtree_medium
import app.notetaking.ui.design.res.figtree_regular
import app.notetaking.ui.design.res.figtree_semibold
import org.jetbrains.compose.resources.Font

/** The colors of UI-2. There is only one theme: dark, with white pages (UI-1). */
object Colors {
    val Sidebar = Color(0xFF14171E)
    val SidebarSelected = Color(0xFF2B3650)
    val SidebarHover = Color(0xFF1E232E)
    val Screen = Color(0xFF181B23)
    val Card = Color(0xFF222630)
    val Toolbar = Color(0xFF272C38)
    val Desk = Color(0xFF0D0F14)
    val Line = Color(0xFF343A48)
    val LineStrong = Color(0xFF56607A)
    val Text = Color(0xFFE8EBF2)
    val Quiet = Color(0xFFA9B2C3)
    val Highlight = Color(0xFF8FB0FF)
    val HighlightHover = Color(0xFFA6C0FF)
    val OnHighlight = Color(0xFF0F1730)
    val Active = Color(0xFF3A4B78)
    val OnActive = Color(0xFFD9E4FF)
    val Hover = Color(0xFF2F3542)
    val Ok = Color(0xFF7FD3A4)
    val Bad = Color(0xFFFF9B9B)
    val Page = Color(0xFFFFFFFF)
    val Grid = Color(0xFFDCE4EE)
    val Scrim = Color(0x9E05070C)
    val Handle = Color(0xFF2456D6)
    /** Known and learned: what there was before. What was gained is [OnActive]. */
    val Before = Color(0xFF5C78B8)
}

/** The folder colors of UI-6, stored by [key]. */
enum class FolderColor(val key: String, val label: String, val color: Color) {
    Blue("blue", "Blue", Color(0xFF8FB0FF)), Green("green", "Green", Color(0xFF6FD6A0)),
    Yellow("yellow", "Yellow", Color(0xFFFFD23F)), Orange("orange", "Orange", Color(0xFFFFA45C)),
    Red("red", "Red", Color(0xFFFF8585)), Pink("pink", "Pink", Color(0xFFFF92CB)),
    Purple("purple", "Purple", Color(0xFFC3A2FF)), Grey("grey", "Grey", Color(0xFFA9B2C3));

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Grey }
}

/** No target may be smaller than this (UI-4). */
val MinTouch = 44.dp

val LocalFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

@Composable
fun figtree() = FontFamily(
    Font(Res.font.figtree_regular, FontWeight.Normal),
    Font(Res.font.figtree_medium, FontWeight.Medium),
    Font(Res.font.figtree_semibold, FontWeight.SemiBold),
    Font(Res.font.figtree_bold, FontWeight.Bold),
    Font(Res.font.figtree_italic, FontWeight.Normal, FontStyle.Italic),
    Font(Res.font.figtree_bold_italic, FontWeight.Bold, FontStyle.Italic),
)

@Composable
fun textStyle(size: TextUnit = 16.sp, weight: FontWeight = FontWeight.Normal, color: Color = Colors.Text, lineHeight: TextUnit = TextUnit.Unspecified) =
    TextStyle(color = color, fontSize = size, fontWeight = weight, fontFamily = LocalFont.current, lineHeight = lineHeight)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalFont provides figtree(),
        LocalTextSelectionColors provides TextSelectionColors(Colors.Highlight, Colors.Highlight.copy(alpha = .35f)),
        content = content,
    )
}
