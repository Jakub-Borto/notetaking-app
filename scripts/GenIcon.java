import java.awt.*; import java.awt.geom.*; import java.awt.image.BufferedImage; import java.io.*; import java.util.*; import java.util.List; import javax.imageio.ImageIO;

/** Draws the icon of the tablet app for Windows. Usage: java scripts/GenIcon.java app/desktop/icon.ico app/desktop/src/main/resources/icon.png */
class GenIcon {
    static BufferedImage draw(int size) {
        var i = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB); var g = i.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.scale(size / 72.0, size / 72.0); g.translate(-18, -18);
        g.setColor(new Color(0x181B23)); g.fill(new RoundRectangle2D.Double(18, 18, 72, 72, 18, 18));
        g.setColor(Color.WHITE); g.fill(new RoundRectangle2D.Double(30, 28, 42, 52, 12, 12));
        if (size >= 48) { g.setColor(new Color(0xDCE4EE)); g.setStroke(new BasicStroke(1.4f)); for (int y : new int[]{40, 51, 62}) g.draw(new Line2D.Double(30, y, 72, y)); for (int x : new int[]{41, 52, 63}) g.draw(new Line2D.Double(x, 28, x, 80)); }
        var p = new Path2D.Double(); p.moveTo(38, 64); p.curveTo(43, 48, 47, 44, 49, 52); p.curveTo(51, 60, 47, 65, 52, 59); p.curveTo(57, 53, 58, 47, 61, 52); p.curveTo(64, 57, 63, 61, 69, 54);
        g.setColor(new Color(0x2456D6)); g.setStroke(new BasicStroke(size < 32 ? 6f : 4.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.draw(p);
        var q = new Path2D.Double(); q.moveTo(83, 41); q.lineTo(88, 46); q.lineTo(69, 67); q.lineTo(62, 69); q.lineTo(64, 62); q.closePath(); g.setColor(new Color(0x8FB0FF)); g.fill(q); g.dispose(); return i;
    }
    public static void main(String[] a) throws Exception {
        int[] sizes = {16, 20, 24, 32, 40, 48, 64, 128, 256}; List<byte[]> pics = new ArrayList<>();
        for (int s : sizes) { var o = new ByteArrayOutputStream(); ImageIO.write(draw(s), "png", o); pics.add(o.toByteArray()); }
        try (var o = new DataOutputStream(new FileOutputStream(a[0]))) {
            le(o, 0, 2); le(o, 1, 2); le(o, sizes.length, 2); int at = 6 + 16 * sizes.length;
            for (int i = 0; i < sizes.length; i++) { o.write(sizes[i] == 256 ? 0 : sizes[i]); o.write(sizes[i] == 256 ? 0 : sizes[i]); o.write(0); o.write(0); le(o, 1, 2); le(o, 32, 2); le(o, pics.get(i).length, 4); le(o, at, 4); at += pics.get(i).length; }
            for (var p : pics) o.write(p);
        }
        new File(a[1]).getParentFile().mkdirs(); ImageIO.write(draw(256), "png", new File(a[1]));
    }
    static void le(DataOutputStream o, int v, int n) throws IOException { for (int i = 0; i < n; i++) o.write(v >> (8 * i)); }
}
