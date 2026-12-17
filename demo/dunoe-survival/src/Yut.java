/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * The 윷놀이 board the two 윷놀이 games share (고르는 윷놀이, 못 믿을 윷놀이): where a piece goes, and how the
 * board is drawn. Nothing here knows how a throw comes about, whose piece is whose, or who wins.
 *
 * Twenty-nine stations. The ring is 1 ~ 20, walked from 1 up; 20 is where a piece comes on and goes home
 * (a piece waits beside it before its first move and leaves the board by walking on past it). Two ways across
 * save steps: from the first corner (5) through 21 22, the centre (23), 24 25 to the third corner (15); and
 * from the second corner (10) through 26 27, the centre, 28 29 to 20. A piece turns in only when its move
 * begins on the corner (or on the centre: towards 28), and only if it wants to; passing over, it walks on.
 * The ring alone is twenty-one steps to go home, by either corner seventeen, by the first corner and then the
 * centre twelve.
 *
 * A piece is the way it has come: the stations it has stood on or passed, oldest first. That is what one step
 * back needs (the station it came from, whichever way led there), so the games keep the way and not the place.
 */

import javax.microedition.lcdui.Graphics;

final class Yut {
    private Yut() {}

    /** A place: WAIT before a piece comes on, a station 1 ~ LAST, OUT once it is home. */
    static final int WAIT = 0, LAST = 29, OUT = 30, START = 20, CENTRE = 23;
    /** The longest a way can be: the whole ring and OUT, with room to spare. */
    static final int WAY = 24;
    /** A throw by how many steps it is worth; 0 is the step back. */
    static final String[] NAME = {"뒷도", "도", "개", "걸", "윷", "모"};
    /** sin of 18 degrees times k, in thousandths: the ring's stations stand 18 degrees apart. */
    private static final int[] SIN = {0, 309, 588, 809, 951, 1000, 951, 809, 588, 309, 0, -309, -588, -809, -951, -1000, -951, -809, -588, -309};

    /**
     * The station one step on from {@code at}. {@code prev} is the station the piece was on just before within this
     * move, 0 when the move begins at {@code at}; {@code turn}: it takes the way across where one begins.
     */
    static int step(int at, int prev, boolean turn) {
        if (at == WAIT) return 1;
        if (at == START || at >= OUT) return OUT;
        if (at == 5 && prev == 0 && turn) return 21;
        if (at == 10 && prev == 0 && turn) return 26;
        if (at == CENTRE) return prev == 27 || prev == 0 && turn ? 28 : 24;
        if (at == 25) return 15;
        if (at == 27) return CENTRE;
        if (at == LAST) return START;
        return at + 1;
    }

    static int where(int[] way, int len) {
        return len == 0 ? WAIT : way[len - 1];
    }

    /**
     * Moves the piece whose way so far is {@code way[0..len)} {@code steps} steps on, or one step back when
     * {@code steps} is 0, and returns how long its way is now. Home is OUT at the end of the way. One step back from
     * the first station is 20 with the round made: any step on from there is home. A piece that waits cannot step back.
     */
    static int move(int[] way, int len, int steps, boolean turn) {
        if (steps == 0) {
            if (len > 1) return len - 1;
            if (len == 1) way[0] = back(way, 1);
            return len;
        }
        int at = where(way, len), prev = 0;
        for (int i = 0; i < steps && at != OUT; i++) {
            int to = step(at, prev, turn);
            prev = at;
            at = to;
            way[len++] = at;
        }
        return len;
    }

    /** The station one step back for the piece whose way so far is {@code way[0..len)}: where it came from; WAIT for a piece that waits. */
    static int back(int[] way, int len) {
        if (len > 1) return way[len - 2];
        if (len == 0) return WAIT;
        return way[0] == 1 ? START : way[0] == START ? 19 : way[0] - 1;
    }

    /** Where a piece at {@code at} lands after {@code steps} steps on (a way of its own is not needed for that). */
    static int land(int at, int steps, boolean turn) {
        int prev = 0;
        for (int i = 0; i < steps && at != OUT; i++) {
            int to = step(at, prev, turn);
            prev = at;
            at = to;
        }
        return at;
    }

    /** Whether a move that begins at {@code at} has a way across to choose. */
    static boolean forks(int at) {
        return at == 5 || at == 10 || at == CENTRE;
    }

    // ---- drawing: a round board of radius r about (cx, cy), 20 at the bottom, walked anticlockwise ----
    static int x(int s, int cx, int r) {
        if (s <= START) return cx + r * SIN[s % 20] / 1000;
        return s == 21 ? cx + 2 * r / 3 : s == 22 ? cx + r / 3 : s == 24 ? cx - r / 3 : s == 25 ? cx - 2 * r / 3 : cx;
    }

    static int y(int s, int cy, int r) {
        if (s <= START) return cy + r * SIN[(s + 5) % 20] / 1000;
        return s == 26 ? cy - 2 * r / 3 : s == 27 ? cy - r / 3 : s == 28 ? cy + r / 3 : s == LAST ? cy + 2 * r / 3 : cy;
    }

    /** The board: its ways as lines, a dot a station, the four corners and the centre larger. */
    static void board(Graphics g, int cx, int cy, int r) {
        g.setColor(Ui.LINE);
        for (int s = 1; s <= START; s++) g.drawLine(x(s - 1, cx, r), y(s - 1, cy, r), x(s, cx, r), y(s, cy, r));
        g.drawLine(cx - r, cy, cx + r, cy);
        g.drawLine(cx, cy - r, cx, cy + r);
        for (int s = 1; s <= LAST; s++) {
            boolean big = s % 5 == 0 && s <= START || s == CENTRE;
            int d = big ? 5 : 2;
            g.setColor(big ? Ui.PAPER_DIM : Ui.FAINT);
            g.fillArc(x(s, cx, r) - d, y(s, cy, r) - d, 2 * d + 1, 2 * d + 1, 0, 360);
        }
        g.setColor(Ui.INK); // 20, where pieces come on and go home, is marked
        g.fillRect(cx - 2, cy + r - 2, 5, 5);
    }

    /** A piece within 6 px of (x, y) in {@code color} (a bright one); {@code n} of them stacked show their number. */
    static void piece(Graphics g, int x, int y, int color, int n) {
        g.setColor(Ui.INK);
        g.fillArc(x - 7, y - 7, 15, 15, 0, 360);
        g.setColor(color);
        g.fillArc(x - 6, y - 6, 13, 13, 0, 360);
        if (n > 1) {
            g.setColor(Ui.INK);
            g.drawString("" + n, x, y - 6, Graphics.TOP | Graphics.HCENTER);
        }
    }
}
