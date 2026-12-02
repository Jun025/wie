/*
 * 화질 시험 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * Build-time only (never packaged): draws the probe's two images with Java2D anti-aliasing.
 * /twin.png is 48x48 and ships beside /twin@2x.png, /twin@3x.png and /twin@4x.png — the same drawing
 * rasterized with 2, 3 and 4 pixels a pixel, which the engine takes instead of /twin.png when the
 * MIDlet runs at that render scale. /lone.png has no twin: the engine magnifies it.
 *
 * Run by ../../arcade-common/build-game.sh:  java ProbeArt.java <class-dir>
 */

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public class ProbeArt {
    static final int SIZE = 48;

    public static void main(String[] args) throws Exception {
        for (int k = 1; k <= 4; k++) write(args[0], "twin" + (k == 1 ? "" : "@" + k + "x") + ".png", k);
        write(args[0], "lone.png", 1);
    }

    /** A round face in a 100x100 box, at SIZE * k pixels. */
    static void write(String dir, String name, int k) throws Exception {
        BufferedImage img = new BufferedImage(SIZE * k, SIZE * k, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.scale(SIZE * k / 100.0, SIZE * k / 100.0);
        g.setColor(new Color(0x2F8F8A));
        g.fill(new Ellipse2D.Double(6, 6, 88, 88));
        g.setColor(new Color(0xF4EFE6));
        g.fill(new Ellipse2D.Double(14, 14, 72, 72));
        g.setColor(new Color(0x2B2B33));
        g.fill(new Ellipse2D.Double(32, 38, 9, 9));
        g.fill(new Ellipse2D.Double(59, 38, 9, 9));
        g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Arc2D.Double(36, 44, 28, 24, 200, 140, Arc2D.OPEN));
        g.dispose();
        ImageIO.write(img, "png", new File(dir, name));
    }
}
