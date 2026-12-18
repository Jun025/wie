/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * A table of many: what a game of six to ten seats shares with every other one. The screen of such a game is
 * three bands. On top the seat strip: every seat's face and one short line about it, always in two rows. In the
 * middle the board, the game's own. At the bottom what is the person's (MINE_H). Over them, when asked for,
 * the score board (#) and everything that was rumoured (0). A game holds one Table, tells it what each seat's
 * line is, and paints its board between boardTop() and mineTop(). The games that came before this file paint
 * their own tables and are not touched by it.
 *
 * Whether the strip can be read is numbers, not a look at it (../test/TableCheck.java holds them):
 *   - a row has five seats at the most, and the upper row has the bigger half: a seat is 240 / that many wide;
 *   - a seat's line is in the default font, whole: never a smaller face, never cut short. The widest line a seat
 *     may carry is WIDEST (three digits and two syllables), and say() refuses anything wider instead of trimming;
 *   - WIDEST must fit a seat with two pixels to spare. With the engine's font that holds up to ten seats (48 px a
 *     seat, the line 40) and fails from eleven on (40 px a seat), so a table has six to ten seats: limit() works
 *     that out from the font it really has, and never answers more than ten.
 *
 * Everything here that changes is changed by the game's key() and tick() only, so a round that is played back
 * from its seed and keys (Game.java, rule 1) brings its table back with it.
 */

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

final class Table {
    static final int MIN = 6, MAX = 10, PER_ROW = 5;
    /** The screen's width, a seat row's height, the strip's (two rows), the band at the bottom that is the person's. */
    static final int WIDTH = 240, ROW_H = 40, STRIP_H = 2 * ROW_H, MINE_H = 60;
    /** A seat narrower than this is not a seat; the widest line a seat may carry, and the air it keeps to its sides. */
    static final int SEAT_MIN = 34, SPARE = 2;
    static final String WIDEST = "123가나";
    /** How many rumours are kept, and how many the board shows without being asked. */
    static final int KEPT = 12, LATEST = 3;
    /** How many ticks apart two seats open when what was handed in is shown. */
    static final int OPEN_T = 2;

    final int n;
    private final String[] line;
    private final boolean[] sealed, out;
    private int lit = -1;
    /** The score board is up (#); every rumour is up (0). */
    boolean scores, all;
    /** Showing what was handed in: how many seats are open so far, -1 when nothing is being shown. */
    private int opened = -1, wait;
    private final String[] heard = new String[KEPT];
    private int nheard;

    /** A table of {@code seats}, the person included: six to limit(). */
    Table(int seats) {
        if (seats < MIN || seats > limit()) throw new IllegalArgumentException("a table has " + MIN + " to " + limit() + " seats, not " + seats);
        n = seats;
        line = new String[n];
        sealed = new boolean[n];
        out = new boolean[n];
    }

    /** How many of {@code seats} sit in the upper row: the bigger half. */
    static int upper(int seats) {
        return (seats + 1) / 2;
    }

    /** A seat's width at a table of {@code seats}. */
    static int seatW(int seats) {
        return WIDTH / upper(seats);
    }

    /** The width of the widest line a seat may carry, in the font the strip is drawn in. */
    static int widest() {
        return Font.getDefaultFont().stringWidth(WIDEST);
    }

    /** Whether a table of {@code seats} can be read: two rows of five at the most, a seat wide enough, the widest line whole with air to spare. */
    static boolean reads(int seats) {
        return upper(seats) <= PER_ROW && seatW(seats) >= SEAT_MIN && widest() <= seatW(seats) - SPARE;
    }

    /** The most seats a table may have: the largest count that reads, and never more than MAX. */
    static int limit() {
        int most = MIN - 1;
        for (int s = MIN; s <= MAX; s++) if (reads(s)) most = s;
        return most;
    }

    /** Seat {@code s}'s place on the strip whose top is {@code top}: {x, y, w, h}. The lower row is centred under the upper one. */
    int[] cell(int s, int top) {
        int up = upper(n), cw = seatW(n), row = s < up ? 0 : 1, in = row == 0 ? up : n - up;
        return new int[] {(WIDTH - in * cw) / 2 + (s - row * up) * cw, top + row * ROW_H, cw, ROW_H};
    }

    /** Where the game's board begins and ends, between the strip and the person's band. */
    static int boardTop(int top) {
        return top + STRIP_H;
    }

    static int mineTop(int bottom) {
        return bottom - MINE_H;
    }

    // ---- what the game tells the table ----
    /** A new round: every seat without a line, nobody out, nothing up. */
    void clear() {
        for (int s = 0; s < n; s++) {
            line[s] = null;
            sealed[s] = out[s] = false;
        }
        lit = opened = -1;
        scores = all = false;
        wait = nheard = 0;
    }

    /** The score board and the rumours come down: the person has something to do, or a screen is coming that they would hide. */
    void hide() {
        scores = all = false;
    }

    /** Seat {@code s}'s line (null = none). A line wider than WIDEST is the game's mistake: it is refused, not trimmed. */
    void say(int s, String text) {
        if (text != null && Font.getDefaultFont().stringWidth(text) > widest())
            throw new IllegalArgumentException("a seat's line is at most as wide as " + WIDEST + ": " + text);
        line[s] = text;
    }

    String said(int s) {
        return line[s];
    }

    /** Seat {@code s} has handed something in that is not open yet (or no longer has). */
    void seal(int s, boolean on) {
        sealed[s] = on;
    }

    boolean sealed(int s) {
        return sealed[s];
    }

    /** The seat the board is about just now (-1 = none): its place on the strip is raised. */
    void lit(int s) {
        lit = s;
    }

    /** Seat {@code s} is out of the round for good. */
    void out(int s) {
        out[s] = true;
    }

    boolean isOut(int s) {
        return out[s];
    }

    // ---- showing what was handed in ----
    /** Everything is in: the seats open one after another, OPEN_T ticks apart. */
    void open() {
        opened = 0;
        wait = OPEN_T;
    }

    /** How many seats are open so far; -1 when nothing is being shown. */
    int opened() {
        return opened;
    }

    /** One tick of the showing: true on the tick the last seat opens. */
    boolean opening() {
        if (opened < 0 || opened >= n || --wait > 0) return false;
        wait = OPEN_T;
        sealed[opened] = false;
        return ++opened == n;
    }

    /** The showing is over: the strip is as it was. */
    void shut() {
        opened = -1;
    }

    // ---- rumours ----
    /** One more line of what went round the table. The oldest of KEPT falls off. */
    void rumour(String text) {
        if (nheard == KEPT) {
            System.arraycopy(heard, 1, heard, 0, KEPT - 1);
            nheard--;
        }
        heard[nheard++] = text;
    }

    int rumours() {
        return nheard;
    }

    /** The {@code i}th rumour kept, the oldest first. */
    String rumour(int i) {
        return heard[i];
    }

    // ---- keys ----
    /** # puts the score board up or down, 0 every rumour: true if the key was the table's. While one is up nothing else is heard. */
    boolean key(int code) {
        if (code == '#' && !all) {
            scores = !scores;
            return true;
        }
        if (code == '0' && !scores) {
            all = !all;
            return true;
        }
        return scores || all;
    }

    // ---- painting ----
    /** The seat strip, its top at {@code top}. */
    void paint(Graphics g, int top) {
        for (int s = 0; s < n; s++) {
            int[] c = cell(s, top);
            boolean on = s == lit && !out[s];
            Ui.pill(g, c[0] + 1, c[1] + 1, c[2] - 2, c[3] - 2, on ? Ui.RAISED : Ui.CARD);
            int cx = c[0] + c[2] / 2, cy = c[1] + 12;
            if (out[s]) { // out: the face is gone, an empty seat with a bar across it
                g.setColor(Ui.LINE);
                g.fillArc(cx - 8, cy - 8, 17, 17, 0, 360);
                g.setColor(Ui.FAINT);
                g.fillRect(cx - 6, cy - 1, 13, 2);
            } else {
                Game.face(g, s, cx, cy, 8);
            }
            if (sealed[s]) { // handed in: a small card, face down, at the face's shoulder
                g.setColor(Ui.PAPER_DIM);
                g.fillRoundRect(cx + 7, cy - 9, 8, 10, 3, 3);
                g.setColor(Ui.LINE);
                g.fillRect(cx + 9, cy - 6, 4, 4);
            }
            if (line[s] != null) {
                g.setColor(out[s] ? Ui.FAINT : on || s == 0 ? Ui.TEXT : Ui.SUB);
                g.drawString(line[s], cx, c[1] + 24, Game.TC);
            }
        }
    }

    /** The latest rumours, newest last, as lines from {@code y} down. Returns the y under them. */
    int paintRumours(Graphics g, int y, int lineH) {
        for (int i = Math.max(0, nheard - LATEST); i < nheard; i++, y += lineH + 1) {
            g.setColor(i == nheard - 1 ? Ui.TEXT : Ui.SUB);
            g.drawString(heard[i], WIDTH / 2, y, Game.TC);
        }
        return y;
    }

    /**
     * What is up over the board, if anything: the score board (every seat by {@code score}, the most first, each with
     * {@code unit} after its number) or every rumour kept. Returns whether something was painted: the game then
     * paints nothing over it.
     */
    boolean paintOver(Graphics g, Game game, int top, int bottom, int[] score, String unit) {
        if (!scores && !all) return false;
        int lineH = game.lineH, x = 8, w = WIDTH - 16, y = top + 2, h = bottom - top - 8;
        Ui.pill(g, x - 2, y - 2, w + 4, h + 7, Ui.LINE);
        Ui.card(g, x, y, w, h);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, scores ? "점수판" : "소문", WIDTH / 2, y + 6, Game.TC);
        int ry = y + lineH + 14, rh = Math.min(lineH + 8, (h - 2 * lineH - 24) / (scores ? n : KEPT));
        if (scores) {
            boolean[] done = new boolean[n];
            for (int k = 0; k < n; k++, ry += rh) {
                int best = -1;
                for (int s = 0; s < n; s++) if (!done[s] && (best < 0 || score[s] > score[best])) best = s;
                done[best] = true;
                int place = 1;
                for (int s = 0; s < n; s++) if (score[s] > score[best]) place++;
                if (best == 0) Ui.pill(g, x + 6, ry - 2, w - 12, rh, Ui.RAISED);
                g.setColor(place == 1 ? Ui.ACCENT : Ui.SUB);
                g.drawString(place + "등", x + 14, ry, Game.TL);
                Game.face(g, best, x + 58, ry + lineH / 2, 7);
                g.setColor(out[best] ? (best == 0 ? Ui.SUB : Ui.FAINT) : Ui.TEXT);
                if (best == 0) Arcade.bold(g, game.seat(best), x + 72, ry, Game.TL);
                else g.drawString(game.seat(best), x + 72, ry, Game.TL);
                g.drawString(score[best] + unit, x + w - 14, ry, Game.TR);
            }
        } else if (nheard == 0) {
            g.setColor(Ui.SUB);
            g.drawString("아직 들은 소문이 없어요", WIDTH / 2, ry + 20, Game.TC);
        } else {
            for (int i = 0; i < nheard; i++, ry += rh) {
                g.setColor(i == nheard - 1 ? Ui.TEXT : Ui.SUB);
                g.drawString(heard[i], WIDTH / 2, ry, Game.TC);
            }
        }
        g.setColor(Ui.SUB);
        g.drawString(scores ? "# 을 누르면 닫혀요" : "0 을 누르면 닫혀요", WIDTH / 2, y + h - lineH - 6, Game.TC);
        return true;
    }
}
