/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * The look, in one place: ../DESIGN.md is this file in words. Every colour the hub and the games paint is a
 * name here, and ../test/LookCheck.java paints every screen on the build JDK and fails the build on a colour
 * that is not one of these, or on text that does not stand out from what is under it (4.5 : 1).
 *
 * The idea is a stage at night: a dark floor, text in light, and colour only where it says something. What is
 * chosen is lit (ACCENT); a game carries the colour of its kind (KIND); a card is a keycap, a block with a lip
 * under it, never a thin outline.
 */

import javax.microedition.lcdui.Graphics;

final class Ui {
    private Ui() {}

    // ---- floors: the screen, a card on it, what is raised on a card (a chosen row, a track, my seat), a card's lip, a hairline ----
    static final int BG = 0x14161F, CARD = 0x222636, RAISED = 0x2F3550, LIP = 0x1A1D2A, LINE = 0x3A4160;
    // ---- text: on the floors. FAINT (off, spent, not yet) is for BG and CARD only; on RAISED it is SUB. INK is text on anything bright. ----
    static final int TEXT = 0xF4F5FA, SUB = 0xA9B0C4, FAINT = 0x8C94AE, INK = 0x14161F;
    /** What is chosen, and the person. Its lip. */
    static final int ACCENT = 0xFFD23F, ACCENT_LIP = 0xB8900F;
    // ---- what happened: as text or a mark, and as the floor of a row that says it ----
    static final int GOOD = 0x3DDC97, WARN = 0xFFB547, BAD = 0xFF7B7B;
    static final int GOOD_BG = 0x173B2E, WARN_BG = 0x3D3117, BAD_BG = 0x40212A;
    /** A game's colour is its kind's: 계산 기억 심리 베팅 경매 공간 추리 정체 눈치 연합 (Game.KINDS). Bright enough for INK on it and for text on any floor. */
    static final int[] KIND = {0x4CC9F0, 0xB79CFF, 0xF08CE0, 0xFF6F91, 0xFF9255, 0x4ADE9B, 0x7C9BFF, 0xC3C9D9, 0xB8E35A, 0x45D6C8};
    /** The same ten, deep: a kind's colour in shade (the side of a block, a lip under a tile of that colour). */
    static final int[] KIND_LIP = {0x2A7FA0, 0x6F58B8, 0xA0509A, 0xB04060, 0xB05E2C, 0x26946A, 0x4A62B8, 0x7C8296, 0x7A9A30, 0x248F86};

    // ---- things: what a game's pieces are made of. A light thing (a card's face, a white stone) is PAPER with INK on it. ----
    static final int PAPER = 0xF4F5FA, PAPER_DIM = 0xC9CEDA;
    /** The lesser text on a light thing, as SUB is on a floor. */
    static final int FACE_SUB = 0x4A5168;
    /**
     * 블록 세기's blocks, in its kind's colour: the top, the walls from the one in shade to the one in the light (a wall
     * steps along these as the heap turns), and the same while a level is being counted, tinted with GOOD.
     */
    static final int BLOCK_TOP = 0x9BE4FB, BLOCK_TOP_COUNTED = 0x6CE0C9;
    static final int[] BLOCK_WALL = {0x2A7FA0, 0x2E89AB, 0x3394B6, 0x389EC2, 0x3DA9CD, 0x42B3D8, 0x47BEE4, 0x4CC9F0};
    static final int[] BLOCK_WALL_COUNTED = {0x33AD9B, 0x35B2A1, 0x38B8A6, 0x3ABDAC, 0x3DC2B2, 0x3FC7B7, 0x42CDBD, 0x44D2C3};
    /** The ten kinds once more, as floors: a kind's colour sunk into the dark, for a row or a patch of ground that belongs to it. TEXT and SUB read on these. */
    static final int[] KIND_BG = {0x15323F, 0x2A2545, 0x3A2238, 0x40202B, 0x40281A, 0x173B2E, 0x1F2A4A, 0x2C303B, 0x2C3818, 0x143632};
    /** The floor under what is the person's, and a move's trail on a board: where it left and where it came to. */
    static final int ACCENT_BG = 0x3B3413, TRAIL = 0x3A4160, TRAIL_END = 0x4E598A;
    /** A playing card's red suit, to be read on PAPER. The black of a box that is black: it sits on a floor behind a rim. */
    static final int SUIT_RED = 0xC62F2F, BLACK = 0x07080C;
    /** A tree's trunk. */
    static final int WOOD = 0xC98A5A;
    /** Fourteen colours that stay apart on the dark, for a game that tells its pieces by colour (짝 잇기 pairs each with a number as well). */
    static final int[] HUE = {0xFF6B6B, 0x5B9DFF, 0x3DDC97, 0xFFD23F, 0xB79CFF, 0xFF9255, 0x45D6C8, 0xF08CE0, 0xC98A5A, 0xC3C9D9, 0xB8E35A, 0x5560D8, 0xB03A63, 0xF4F5FA};
    /** The animals' fur, by seat (Game.ANIMALS): who they are, so these stay what they were, the penguin a shade lighter to show on the dark. */
    static final int[] FUR = {0xB98A5E, 0xDDD6EE, 0x8B9BB9, 0xE89A52, 0x56659A, 0x8BC98B, 0xA58E76, 0xC9825B, 0xD9D9D9, 0xC89B6A, 0xF0A030, 0x7F8794,
        0xF2D24B, 0x5FA06A, 0x7A6A5A};

    // ---- shapes ----
    /** A keycap: {@code fill} with a 3 px lip of {@code lip} under it. A card is block(CARD, LIP). */
    static void block(Graphics g, int x, int y, int w, int h, int fill, int lip) {
        g.setColor(lip);
        g.fillRoundRect(x, y + 3, w, h, 10, 10);
        g.setColor(fill);
        g.fillRoundRect(x, y, w, h, 10, 10);
    }

    static void card(Graphics g, int x, int y, int w, int h) {
        block(g, x, y, w, h, CARD, LIP);
    }

    /** A card without a lip, for a game's board: its panels stand close together. */
    static void panel(Graphics g, int x, int y, int w, int h) {
        g.setColor(CARD);
        g.fillRoundRect(x, y, w, h, 10, 10);
    }

    /** A flat pill, for what sits on a card: a chosen row, a button, a chip. */
    static void pill(Graphics g, int x, int y, int w, int h, int fill) {
        g.setColor(fill);
        g.fillRoundRect(x, y, w, h, 8, 8);
    }

    /** A bar that fills: square ends, six pixels, on a RAISED track. */
    static void bar(Graphics g, int x, int y, int w, long part, long whole, int color) {
        g.setColor(RAISED);
        g.fillRect(x, y, w, 6);
        if (whole <= 0 || part <= 0) return;
        g.setColor(color);
        g.fillRect(x, y, (int) Math.max(3, Math.min(w, w * part / whole)), 6);
    }

    /** A five-pointed star within 8 px of (cx, cy): a favourite. */
    static void star(Graphics g, int cx, int cy, int color) {
        g.setColor(color);
        g.fillTriangle(cx, cy - 7, cx - 4, cy + 5, cx + 4, cy + 5);
        g.fillTriangle(cx - 7, cy - 2, cx + 7, cy - 2, cx, cy + 3);
        g.fillTriangle(cx - 4, cy + 5, cx, cy + 1, cx - 5, cy - 1);
        g.fillTriangle(cx + 4, cy + 5, cx, cy + 1, cx + 5, cy - 1);
    }

    /** A button on a card: its key and what it does. The first of a pair is lit. */
    static void button(Graphics g, int x, int y, int w, int lineH, String label, boolean lit) {
        block(g, x, y, w, lineH + 8, lit ? ACCENT : RAISED, lit ? ACCENT_LIP : LIP);
        g.setColor(lit ? INK : TEXT);
        g.drawString(label, x + w / 2, y + 4, Graphics.TOP | Graphics.HCENTER);
    }

    // ---- movement: all of it is painting, by the clock, and none of it with 설정 「움직임」 off ----
    /** How far along a move that began at {@code since} and takes {@code ms} is, 0 ~ 256, easing out. */
    static int ease(long since, int ms) {
        long t = System.currentTimeMillis() - since;
        if (t >= ms || t < 0) return 256;
        int left = (int) (256 - 256 * t / ms);
        return 256 - left * left / 256;
    }

    static int mix(int from, int to, int at) {
        return from + (to - from) * at / 256;
    }

    /** {@code text} with its first number counted up to {@code at} / 256 of itself: 「128점」 passes 「0점」 「57점」 on the way. */
    static String count(String text, int at) {
        if (at >= 256 || text == null) return text;
        int a = 0, n = text.length();
        while (a < n && (text.charAt(a) < '0' || text.charAt(a) > '9')) a++;
        int b = a;
        long v = 0;
        while (b < n && b - a < 9 && text.charAt(b) >= '0' && text.charAt(b) <= '9') v = v * 10 + text.charAt(b++) - '0';
        return a == b ? text : text.substring(0, a) + v * at / 256 + text.substring(b);
    }
}
