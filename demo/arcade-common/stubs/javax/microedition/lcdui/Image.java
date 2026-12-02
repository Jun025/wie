package javax.microedition.lcdui;

public class Image {
    public static Image createImage(String name) throws java.io.IOException { return null; }
    public static Image createImage(int w, int h) { return new Image(); }
    public static Image createRGBImage(int[] rgb, int w, int h, boolean alpha) { return new Image(); }
    public Graphics getGraphics() { return new Graphics(); }
    public void getRGB(int[] rgb, int offset, int scan, int x, int y, int w, int h) {}
    public int getWidth() { return 0; }
    public int getHeight() { return 0; }
}
