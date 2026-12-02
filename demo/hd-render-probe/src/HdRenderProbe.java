/*
 * 화질 시험 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * One still screen with one of everything the engine's render scale touches: text at the three font
 * sizes and in bold, each in the box the font's own metrics give it; a disc, a ring and a pie; a filled
 * and an outlined round rect; lines and a triangle; an image that ships a `@<k>x` twin, one that does
 * not, and text drawn into an off-screen image first. The same classes run with and without the
 * manifest line `Otterpebble-Render-Scale` (build.sh makes both jars) — that pair is the comparison.
 * Every coordinate below is in the 240x320 the MIDlet is told, whatever the scale.
 *
 * The screen is still until a key is pressed. From the first key on a thread repaints it back to back and
 * prints, every 100 paints, how long paint() took on the guest clock ("HDPROBE paints=100 paint_ms=..."):
 * that is the cost run — the same screen, so the same work a paint.
 */
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import javax.microedition.midlet.MIDlet;

public class HdRenderProbe extends MIDlet {
    protected void startApp() {
        Display.getDisplay(this).setCurrent(new Screen());
    }

    protected void pauseApp() {}

    protected void destroyApp(boolean unconditional) {}

    static final class Screen extends Canvas {
        static final int PAPER = 0xF4EFE6, INK = 0x2B2B33, RULE = 0xC9BFAE, CORAL = 0xE8705A, TEAL = 0x2F8F8A, GOLD = 0xE2A93B;
        static final int TL = Graphics.TOP | Graphics.LEFT;
        private Image twin, lone, offscreen;
        private Thread bench;
        private int paints;
        private long paintMs;

        Screen() {
            setFullScreenMode(true);
            try {
                twin = Image.createImage("/twin.png");
                lone = Image.createImage("/lone.png");
            } catch (Exception e) {
                // a missing image shows as a gap on the last row
            }
        }

        /** A line of text inside the box its font says it takes: the text should fill the box and stay in it. */
        private int line(Graphics g, Font f, String s, int y) {
            int w = f.stringWidth(s), h = f.getHeight();
            g.setColor(RULE);
            g.drawRect(7, y - 1, w + 1, h + 1);
            g.setColor(INK);
            g.setFont(f);
            g.drawString(s, 8, y, TL);
            return y + h + 5;
        }

        protected void keyPressed(int keyCode) {
            if (bench != null) return;
            bench = new Thread() {
                public void run() {
                    while (true) {
                        repaint();
                        serviceRepaints();
                        try {
                            Thread.sleep(1);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }
            };
            bench.start();
        }

        protected void paint(Graphics g) {
            long began = System.currentTimeMillis();
            draw(g);
            if (bench == null) return;
            paintMs += System.currentTimeMillis() - began;
            if (++paints == 100) {
                System.out.println("HDPROBE paints=100 paint_ms=" + paintMs);
                paints = 0;
                paintMs = 0;
            }
        }

        private void draw(Graphics g) {
            int w = getWidth(), h = getHeight();
            g.setColor(PAPER);
            g.fillRect(0, 0, w, h);

            int y = 6;
            y = line(g, Font.getDefaultFont(), "화질 시험 Aa 0123 가나다", y);
            y = line(g, Font.getFont(Font.FACE_SYSTEM, Font.STYLE_BOLD, Font.SIZE_MEDIUM), "굵게 Bold 두뇌 서바이벌", y);
            y = line(g, Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_LARGE), "크게 Large 동물", y);
            y = line(g, Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL), "작게 small 0123456789", y);
            g.setFont(Font.getDefaultFont());

            // a disc, a ring three units thick, a pie
            g.setColor(CORAL);
            g.fillArc(12, 84, 56, 56, 0, 360);
            g.setColor(TEAL);
            for (int i = 0; i < 3; i++) g.drawArc(92 + i, 84 + i, 55 - 2 * i, 55 - 2 * i, 0, 360);
            g.setColor(GOLD);
            g.fillArc(172, 84, 56, 56, 30, 300);

            // a button with its label centred by the font's own width, and an outline
            String label = "시작하기";
            g.setColor(TEAL);
            g.fillRoundRect(12, 150, 100, 34, 16, 16);
            g.setColor(0xFFFFFF);
            Font f = Font.getDefaultFont();
            g.drawString(label, 12 + (100 - f.stringWidth(label)) / 2, 150 + (34 - f.getHeight()) / 2, TL);
            g.setColor(CORAL);
            g.drawRoundRect(128, 150, 99, 33, 16, 16);
            g.setColor(INK);
            g.drawString("테두리", 128 + 50, 150 + (34 - f.getHeight()) / 2, Graphics.TOP | Graphics.HCENTER);

            // lines fanning out, and a triangle sitting on a bar (the two must meet)
            g.setColor(INK);
            for (int i = 0; i <= 4; i++) g.drawLine(12, 196, 100, 196 + i * 10);
            g.setColor(GOLD);
            g.fillRect(128, 206, 40, 20);
            g.fillTriangle(168, 196, 168, 235, 222, 216);

            // an image with a twin at the scale, one without, and text that went through an off-screen image
            if (twin != null) g.drawImage(twin, 12, 250, TL);
            if (lone != null) g.drawImage(lone, 68, 250, TL);
            if (offscreen == null) {
                offscreen = Image.createImage(104, 48);
                Graphics o = offscreen.getGraphics();
                o.setColor(0xFFFFFF);
                o.fillRect(0, 0, 104, 48);
                o.setColor(CORAL);
                o.fillArc(4, 4, 40, 40, 0, 360);
                o.setColor(INK);
                o.drawString("버퍼 경유", 47, 18, TL);
            }
            g.drawImage(offscreen, 128, 250, TL);
        }
    }
}
