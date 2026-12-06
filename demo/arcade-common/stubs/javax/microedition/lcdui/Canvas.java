package javax.microedition.lcdui;

public abstract class Canvas extends Displayable {
    public static final int UP = 1, DOWN = 6, LEFT = 2, RIGHT = 5, FIRE = 8;
    public static final int KEY_NUM0 = 48, KEY_NUM1 = 49, KEY_NUM2 = 50, KEY_NUM3 = 51, KEY_NUM4 = 52,
        KEY_NUM5 = 53, KEY_NUM6 = 54, KEY_NUM7 = 55, KEY_NUM8 = 56, KEY_NUM9 = 57, KEY_STAR = 42, KEY_POUND = 35;
    protected Canvas() {}
    protected abstract void paint(Graphics g);
    public final void repaint() {}
    public final void serviceRepaints() {}
    // The standard codes the engine sends for the arrow keys and OK: -1 up, -2 down, -3 left, -4 right, -5 fire.
    private static final int[] ARROWS = {0, UP, DOWN, LEFT, RIGHT, FIRE};
    public int getGameAction(int keyCode) { return keyCode <= -1 && keyCode >= -5 ? ARROWS[-keyCode] : 0; }
    public int getKeyCode(int gameAction) {
        for (int k = 1; k <= 5; k++) if (ARROWS[k] == gameAction) return -k;
        return 0;
    }
    protected void keyPressed(int keyCode) {}
    protected void keyReleased(int keyCode) {}
    public void setFullScreenMode(boolean mode) {}
}
