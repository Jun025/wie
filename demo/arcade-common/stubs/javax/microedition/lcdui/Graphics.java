package javax.microedition.lcdui;

// Compile-time stub, never packaged. It draws nothing, but it keeps what it was asked to draw, so a game's
// test/ check can paint a screen on the build JDK and read back which colour went where:
// `fills` is every filled shape in order, `texts` every string with how many fills came before it.
public class Graphics {
    public static final int HCENTER = 1, VCENTER = 2, LEFT = 4, RIGHT = 8, TOP = 16, BOTTOM = 32, BASELINE = 64;
    /** {shape, rgb, then the shape's numbers}: 0 a box x y w h (rounded corners count as square), 1 an oval in the box x y w h, 2 a triangle x1 y1 x2 y2 x3 y3. */
    public final java.util.ArrayList<int[]> fills = new java.util.ArrayList<int[]>();
    /** {the string, its box as int[] {x, y, w, h}, its rgb, how many of `fills` were under it}. */
    public final java.util.ArrayList<Object[]> texts = new java.util.ArrayList<Object[]>();
    private int rgb, tx, ty;
    private Font font = Font.getDefaultFont();

    public void setColor(int rgb) { this.rgb = rgb & 0xFFFFFF; }
    public int getColor() { return rgb; }
    public void setFont(Font f) { font = f == null ? Font.getDefaultFont() : f; }
    public void translate(int x, int y) { tx += x; ty += y; }
    public void setClip(int x, int y, int w, int h) {}
    public void fillRect(int x, int y, int w, int h) { fills.add(new int[] {0, rgb, x + tx, y + ty, w, h}); }
    public void drawRect(int x, int y, int w, int h) {}
    public void fillRoundRect(int x, int y, int w, int h, int aw, int ah) { fillRect(x, y, w, h); }
    public void fillArc(int x, int y, int w, int h, int s, int a) { fills.add(new int[] {1, rgb, x + tx, y + ty, w, h}); }
    public void drawArc(int x, int y, int w, int h, int s, int a) {}
    public void drawRoundRect(int x, int y, int w, int h, int aw, int ah) {}
    public void drawLine(int x1, int y1, int x2, int y2) {}
    public void fillTriangle(int x1, int y1, int x2, int y2, int x3, int y3) {
        fills.add(new int[] {2, rgb, x1 + tx, y1 + ty, x2 + tx, y2 + ty, x3 + tx, y3 + ty});
    }
    public void drawString(String s, int x, int y, int anchor) {
        int w = font.stringWidth(s), h = font.getHeight();
        int left = x + tx - ((anchor & HCENTER) != 0 ? w / 2 : (anchor & RIGHT) != 0 ? w : 0);
        texts.add(new Object[] {s, new int[] {left, y + ty, w, h}, Integer.valueOf(rgb), Integer.valueOf(fills.size())});
    }
    public void drawImage(Image img, int x, int y, int anchor) {}
}
