package javax.microedition.lcdui;

public class Font {
    public static final int FACE_SYSTEM = 0, STYLE_PLAIN = 0, STYLE_BOLD = 1, SIZE_SMALL = 8, SIZE_MEDIUM = 0, SIZE_LARGE = 16;
    public static Font getFont(int face, int style, int size) { return null; }
    public static Font getDefaultFont() { return new Font(); } // non-null: a game's test/ checks run on these stubs
    // The engine's numbers at the render scale the demo games ask for (line 12 · a Korean syllable 11 · anything else 6), so a check that paints lays text out as the game does.
    public int getHeight() { return 12; }
    public int stringWidth(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) w += s.charAt(i) < 0x80 ? 6 : 11;
        return w;
    }
}
