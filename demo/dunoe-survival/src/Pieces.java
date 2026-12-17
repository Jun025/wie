/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * The things more than one game of the second bundle puts on its board: a number tile that is dark or light, a
 * playing card seen from its face or from its back, a chip. Drawn with Ui's colours only (../DESIGN.md): a light
 * thing is PAPER with INK on it, a dark tile is BLACK behind a rim with TEXT on it.
 */

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

final class Pieces {
    private Pieces() {}

    private static final int LINE_H = Font.getDefaultFont().getHeight();
    private static final int TC = Graphics.TOP | Graphics.HCENTER;

    /** A number tile: dark or light, with {@code text} on it (null = nothing, as when it lies face down). */
    static void tile(Graphics g, int x, int y, int w, int h, boolean dark, String text) {
        g.setColor(Ui.SUB);
        g.fillRoundRect(x - 1, y - 1, w + 2, h + 2, 8, 8);
        g.setColor(dark ? Ui.BLACK : Ui.PAPER);
        g.fillRoundRect(x, y, w, h, 6, 6);
        if (text != null) {
            g.setColor(dark ? Ui.TEXT : Ui.INK);
            Arcade.bold(g, text, x + w / 2, y + (h - LINE_H) / 2, TC);
        }
    }

    /** Where a tile or a card was, or will be. {@code text} (may be null) is what is left to say of it. */
    static void hole(Graphics g, int x, int y, int w, int h, String text) {
        g.setColor(Ui.RAISED);
        g.fillRoundRect(x, y, w, h, 6, 6);
        if (text != null) {
            g.setColor(Ui.SUB);
            g.drawString(text, x + w / 2, y + (h - LINE_H) / 2, TC);
        }
    }

    /** A card from its face: {@code text} large in the middle, {@code small} (may be null) under it. */
    static void face(Graphics g, int x, int y, int w, int h, String text, String small) {
        g.setColor(Ui.PAPER_DIM);
        g.fillRoundRect(x - 1, y - 1, w + 2, h + 2, 8, 8);
        g.setColor(Ui.PAPER);
        g.fillRoundRect(x, y, w, h, 6, 6);
        g.setColor(Ui.INK);
        int ty = y + (h - LINE_H) / 2 - (small == null ? 0 : LINE_H / 2);
        if (w >= 40) Arcade.large(g, text, x + w / 2, ty, TC);
        else Arcade.bold(g, text, x + w / 2, ty, TC);
        if (small != null) {
            g.setColor(Ui.FACE_SUB);
            g.drawString(small, x + w / 2, ty + LINE_H + 3, TC);
        }
    }

    /** A card from its back, in the game's colour. */
    static void back(Graphics g, int x, int y, int w, int h, int kind) {
        g.setColor(Ui.KIND_LIP[kind - 1]);
        g.fillRoundRect(x - 1, y - 1, w + 2, h + 2, 8, 8);
        g.setColor(Ui.KIND[kind - 1]);
        g.fillRoundRect(x, y, w, h, 6, 6);
        g.setColor(Ui.KIND_LIP[kind - 1]);
        g.fillRoundRect(x + 4, y + 4, w - 8, h - 8, 4, 4);
        g.setColor(Ui.KIND[kind - 1]);
        g.fillRect(x + w / 2 - 3, y + h / 2 - 3, 7, 7);
    }

    /** A chip, within {@code r} of (cx, cy). */
    static void chip(Graphics g, int cx, int cy, int r, int color) {
        g.setColor(color);
        g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        g.setColor(Ui.INK);
        g.fillRect(cx - 1, cy - 1, 3, 3);
    }
}
