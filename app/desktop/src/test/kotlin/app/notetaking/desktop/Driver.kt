package app.notetaking.desktop

import java.awt.Component
import java.awt.Window
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import javax.accessibility.Accessible
import javax.accessibility.AccessibleContext
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import kotlin.math.sin

/**
 * Starts the real app and uses its window like a person would, without the real mouse and keyboard.
 * `gradlew :app:desktop:drive`, then `scripts/laptop.py` sends commands, one per line. Coordinates are in the window's own units.
 */
object Driver {
    @JvmStatic fun main(args: Array<String>) {
        thread(isDaemon = true) {
            // After an update that did not work, the old version may still hold the port for a moment.
            var server: ServerSocket? = null; while (server == null) try { server = ServerSocket(args[0].toInt(), 5, InetAddress.getLoopbackAddress()) } catch (e: java.net.BindException) { Thread.sleep(200) }
            while (true) try { server.accept().use { s -> val r = s.getInputStream().bufferedReader(); val w = s.getOutputStream().bufferedWriter(); while (true) { val l = r.readLine() ?: break; w.write(try { run(l) } catch (e: Exception) { "error $e" }); w.newLine(); w.write("."); w.newLine(); w.flush() } } } catch (e: java.io.IOException) { println("The script went away: $e") }
        }
        app.notetaking.desktop.main()
    }

    private val window get() = Window.getWindows().last { it.isShowing }
    private fun <T> ui(block: () -> T): T { var r: Result<T>? = null; SwingUtilities.invokeAndWait { r = runCatching(block) }; return r!!.getOrThrow() }

    private fun run(line: String): String {
        val a = line.split(' ')
        return when (a[0]) {
            "click" -> { click(a[1].toInt(), a[2].toInt(), if (a.getOrNull(3) == "right") MouseEvent.BUTTON3 else MouseEvent.BUTTON1); "" }
            "tap" -> { val label = line.substring(4); val r = ui { find(label) } ?: return "error not found: $label. There are: ${ui { names() }}"; click(r.x + r.width / 2, r.y + r.height / 2, MouseEvent.BUTTON1); "" }
            "names" -> ui { names().joinToString("|") }
            "drag" -> {
                val (x0, y0, x1, y1) = a.drop(1).map { it.toInt() }; mouse(MouseEvent.MOUSE_MOVED, x0, y0); mouse(MouseEvent.MOUSE_PRESSED, x0, y0, MouseEvent.BUTTON1)
                for (i in 1..30) { mouse(MouseEvent.MOUSE_DRAGGED, x0 + (x1 - x0) * i / 30, y0 + (y1 - y0) * i / 30 + (12 * sin(i / 3.0)).toInt(), MouseEvent.BUTTON1); Thread.sleep(8) }
                mouse(MouseEvent.MOUSE_RELEASED, x1, y1, MouseEvent.BUTTON1); ""
            }
            /** A straight line that is held still at its end and then goes on, still pressed: `held x0 y0 x1 y1 x2 y2`. */
            "held" -> {
                val n = a.drop(1).map { it.toInt() }; mouse(MouseEvent.MOUSE_MOVED, n[0], n[1]); mouse(MouseEvent.MOUSE_PRESSED, n[0], n[1], MouseEvent.BUTTON1)
                for (i in 1..30) { mouse(MouseEvent.MOUSE_DRAGGED, n[0] + (n[2] - n[0]) * i / 30, n[1] + (n[3] - n[1]) * i / 30, MouseEvent.BUTTON1); Thread.sleep(8) }
                Thread.sleep(900); for (i in 1..30) { mouse(MouseEvent.MOUSE_DRAGGED, n[2] + (n[4] - n[2]) * i / 30, n[3] + (n[5] - n[3]) * i / 30, MouseEvent.BUTTON1); Thread.sleep(8) }
                mouse(MouseEvent.MOUSE_RELEASED, n[4], n[5], MouseEvent.BUTTON1); ""
            }
            // files enter|move|leave|drop <x> <y> <path>|<path>: files from the Explorer, as Windows tells the app about them.
            "files" -> { ui { files(a[1], a[2].toInt(), a[3].toInt(), line.split(' ', limit = 5).getOrElse(4) { "" }.split('|').filter { it.isNotEmpty() }.map(::File)) }; Thread.sleep(150); "" }
            "wheel" -> { ui { val (c, p) = target(a[1].toInt(), a[2].toInt()); c.dispatchEvent(MouseWheelEvent(c, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), if (a.getOrNull(4) == "ctrl") InputEvent.CTRL_DOWN_MASK else 0, p.first, p.second, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, a[3].toInt())) }; "" }
            "type" -> { for (c in line.substring(5)) key(KeyEvent.VK_UNDEFINED, c, 0); "" }
            /** For example `key ctrl VK_Z`. */
            "key" -> { val code = KeyEvent::class.java.getField(a.last()).getInt(null); key(code, KeyEvent.CHAR_UNDEFINED, a.drop(1).dropLast(1).sumOf { when (it) { "ctrl" -> InputEvent.CTRL_DOWN_MASK; "shift" -> InputEvent.SHIFT_DOWN_MASK; else -> InputEvent.ALT_DOWN_MASK } }); "" }
            "wait" -> { Thread.sleep(a[1].toLong()); "" }
            "size" -> ui { window.setSize(a[1].toInt(), a[2].toInt()); "" }
            else -> "error unknown command"
        }
    }

    private fun content() = (window as javax.swing.RootPaneContainer).contentPane
    private fun target(x: Int, y: Int): Pair<Component, Pair<Int, Int>> { val root = content(); val c = SwingUtilities.getDeepestComponentAt(root, x, y) ?: root; val p = SwingUtilities.convertPoint(root, x, y, c); return c to (p.x to p.y) }
    private fun mouse(kind: Int, x: Int, y: Int, button: Int = 0) = ui {
        val (c, p) = target(x, y); val down = if (kind == MouseEvent.MOUSE_PRESSED || kind == MouseEvent.MOUSE_DRAGGED) InputEvent.getMaskForButton(button) else 0
        c.dispatchEvent(MouseEvent(c, kind, System.currentTimeMillis(), down, p.first, p.second, 1, false, if (kind == MouseEvent.MOUSE_DRAGGED) 0 else button))
    }
    private fun click(x: Int, y: Int, button: Int) { mouse(MouseEvent.MOUSE_MOVED, x, y); Thread.sleep(40); mouse(MouseEvent.MOUSE_PRESSED, x, y, button); Thread.sleep(40); mouse(MouseEvent.MOUSE_RELEASED, x, y, button); Thread.sleep(300) }
    private fun key(code: Int, char: Char, mods: Int) {
        val c = target(5, 5).first; val now = System.currentTimeMillis(); val real = if (code == KeyEvent.VK_UNDEFINED) KeyEvent.getExtendedKeyCodeForChar(char.code) else code
        ui { c.dispatchEvent(KeyEvent(c, KeyEvent.KEY_PRESSED, now, mods, real, char)) }
        if (char != KeyEvent.CHAR_UNDEFINED) ui { c.dispatchEvent(KeyEvent(c, KeyEvent.KEY_TYPED, now, mods, KeyEvent.VK_UNDEFINED, char)) }
        ui { c.dispatchEvent(KeyEvent(c, KeyEvent.KEY_RELEASED, now, mods, real, char)) }; Thread.sleep(15)
    }

    private var dragged = emptyList<File>()
    /** The part of AWT that Windows talks to. Everything from there on is the real way. */
    private fun files(what: String, x: Int, y: Int, list: List<File>) {
        if (what == "enter") dragged = list
        fun find(c: Component): Component? = if (c.dropTarget?.isActive == true) c else (c as? java.awt.Container)?.components?.firstNotNullOfOrNull(::find)
        val c = checkNotNull(find(window)) { "Nothing takes files" }; val from = content().locationOnScreen; val to = c.locationOnScreen; val at = java.awt.Point(from.x - to.x + x, from.y - to.y + y); val t = c.dropTarget; val context = t.dropTargetContext
        val data = object : java.awt.datatransfer.Transferable {
            override fun getTransferDataFlavors() = arrayOf(java.awt.datatransfer.DataFlavor.javaFileListFlavor); override fun isDataFlavorSupported(f: java.awt.datatransfer.DataFlavor) = f == java.awt.datatransfer.DataFlavor.javaFileListFlavor; override fun getTransferData(f: java.awt.datatransfer.DataFlavor): Any = dragged
        }
        val peerType = Class.forName("java.awt.dnd.peer.DropTargetContextPeer"); val copy = java.awt.dnd.DnDConstants.ACTION_COPY
        val peer = java.lang.reflect.Proxy.newProxyInstance(Driver::class.java.classLoader, arrayOf(peerType)) { _, m, _ -> when (m.name) { "getTransferable" -> data; "getTransferDataFlavors" -> data.transferDataFlavors; "getTargetActions" -> copy; "isTransferableJVMLocal" -> false; "getDropTarget" -> t; else -> null } }
        java.awt.dnd.DropTargetContext::class.java.getDeclaredMethod("setDropTargetContextPeer", peerType).apply { isAccessible = true }.invoke(context, peer)
        when (what) {
            "enter" -> t.dragEnter(java.awt.dnd.DropTargetDragEvent(context, at, copy, copy)); "move" -> t.dragOver(java.awt.dnd.DropTargetDragEvent(context, at, copy, copy))
            "leave" -> t.dragExit(java.awt.dnd.DropTargetEvent(context)); "drop" -> t.drop(java.awt.dnd.DropTargetDropEvent(context, at, copy, copy)); else -> error("unknown: $what")
        }
    }

    // Labels come from what screen readers get.
    private fun walk(c: AccessibleContext, depth: Int = 0, visit: (AccessibleContext) -> Boolean): Boolean { if (visit(c)) return true; if (depth < 60) for (i in 0 until c.accessibleChildrenCount) { val k = c.getAccessibleChild(i)?.accessibleContext ?: continue; if (walk(k, depth + 1, visit)) return true }; return false }
    private fun roots(): List<AccessibleContext> { val out = ArrayList<AccessibleContext>(); fun go(c: Component) { if (c is Accessible) c.accessibleContext?.let { out += it }; if (c is java.awt.Container) c.components.forEach(::go) }; go(content()); return out }
    private fun names(): List<String> { val out = LinkedHashSet<String>(); for (r in roots()) walk(r) { c -> c.accessibleName?.takeIf { it.isNotBlank() }?.let(out::add); false }; return out.toList() }
    private fun find(label: String): java.awt.Rectangle? {
        var found: java.awt.Rectangle? = null
        for (r in roots()) { walk(r) { c -> val b = c.accessibleComponent; /* The label that appears while hovering has the same name, but is smaller. */ if (c.accessibleName == label && b != null && b.size.width > (found?.width ?: 0)) { val at = b.locationOnScreen; val o = content().locationOnScreen; found = java.awt.Rectangle(at.x - o.x, at.y - o.y, b.size.width, b.size.height) }; false }; if (found != null) return found }
        return found
    }
}
