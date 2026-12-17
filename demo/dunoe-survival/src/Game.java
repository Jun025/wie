/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * What one game of the collection is. The hub (Hub.java) knows nothing else about a game:
 * it lists it, starts it with a seed and a level, hands it keys and loop turns, paints it
 * between the header and the soft-key bar, and reads the ranking when it says it is over.
 * How to add a game: ../README.md.
 *
 * Two rules every game keeps, because saving and the checks under ../test rest on them:
 *
 * 1. One seed, no clock. Everything random comes from {@link #rnd}, and every length of time
 *    is a number of tick() calls (a loop turn is 100 ms), never milliseconds. So the same
 *    seed and the same keys at the same ticks give the same round. That is how 이어하기 works:
 *    the hub keeps the seed and the keys, not the board, and plays them back (Hub.replay).
 *    A game therefore has nothing to save, and must not look at the clock or at Hub state
 *    to decide anything (painting may).
 *
 * 2. A bot never computes inside tick(). A bot's move that is more than a handful of
 *    operations is a job: set {@link #busy}, and the hub calls {@link #think()} again and
 *    again, at most 50 ms of it per loop turn, until it returns true. No tick() and no key()
 *    happens in between (keys wait), so how many loop turns the job took cannot change the
 *    round. Keep one think() call small: a few hundred simple steps.
 */

import java.util.Random;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

abstract class Game {
    static final int EASY = 0, NORMAL = 1, HARD = 2;
    /**
     * key(): {@code act} is a Canvas game action (2 4 6 8 5 arrive folded in), or SOFT for the left soft key.
     * RELEASE only reaches a game that is {@link #live()}: a key was let go (code 0, whichever key it was).
     */
    static final int UP = Canvas.UP, DOWN = Canvas.DOWN, LEFT = Canvas.LEFT, RIGHT = Canvas.RIGHT, FIRE = Canvas.FIRE, SOFT = 100, RELEASE = 101;
    /** Seat 0 is the person; seats 1.. are these, in order. The last seven only sit at 둘 중 하나's table of sixteen. */
    static final String[] ANIMALS = {"곰", "토끼", "고양이", "여우", "펭귄", "개구리", "부엉이", "다람쥐", "판다", "사슴", "호랑이", "늑대", "오리", "악어", "너구리"};
    /** The colours are Ui's (../DESIGN.md); these three keep their short names because every game says them. */
    static final int GOOD = Ui.GOOD, BAD = Ui.BAD, WARN = Ui.WARN;
    /**
     * The kinds the list files games under, in the order of the keypad (1 ~ 9, then 0): that order is on the keys and
     * in what the list keeps, so a kind is never renumbered. KINDS is how each reads on screen.
     */
    static final int CALC = 1, MEMORY = 2, MIND = 3, BET = 4, AUCTION = 5, SPACE = 6, DEDUCE = 7, ROLE = 8, SENSE = 9, PACT = 10;
    static final String[] KINDS = {"계산", "기억", "심리", "베팅", "경매", "공간", "추리", "정체", "눈치", "연합"};
    /** The bundles games came in, from 1. On screen a bundle is only ever its number in words. */
    static final int BUNDLE1 = 1, BUNDLE2 = 2;
    static final String[] BUNDLES = {"첫째 묶음", "둘째 묶음"};
    static final int TL = Graphics.TOP | Graphics.LEFT, TC = Graphics.TOP | Graphics.HCENTER, TR = Graphics.TOP | Graphics.RIGHT;

    /** Null under ../test: then nothing sounds and nothing moves. */
    Hub hub;
    Random rnd;
    /** Per seat: the bot level playing it, or -1 for the person. A check seats a bot at 0 too. */
    int[] bot;
    boolean over;
    /** A bot job is running: the hub calls think() instead of tick() and holds the keys back. */
    boolean busy;
    /** The header's time bar, in ticks: what is left of how much (full 0 = no bar). */
    int time, full;
    final int lineH = Font.getDefaultFont().getHeight();

    // ---- what a game supplies ----
    /** The code in the plan's table (G01 = 1): what its record is kept under, so never reuse one. */
    abstract int id();

    /**
     * Where the list files the game, in one line: {@code tags(kind, also, bundle)}: its kind, one more kind it is
     * also found under (0 = none), and the bundle it came in. The kind gives the game its colour ({@link #tint()}).
     */
    abstract int tags();

    static int tags(int kind, int also, int bundle) {
        return kind | also << 4 | bundle << 8;
    }

    final int kind() {
        return tags() & 15;
    }

    final int also() {
        return tags() >> 4 & 15;
    }

    final int bundle() {
        return tags() >> 8;
    }

    /** The game's colour: its kind's. */
    final int tint() {
        return Ui.KIND[kind() - 1];
    }

    abstract String name();

    /** How many play, the person included. */
    abstract int seats();

    /** The game's mark on the list, centred on (cx, cy), within 22 px. */
    abstract void icon(Graphics g, int cx, int cy);

    /** A new round: {@link #rnd} and {@link #bot} are set. */
    abstract void begin();

    /** {@code code} is the key as pressed when it is 0~9, * or #, else 0; {@code act} as on {@link #UP}. */
    abstract void key(int code, int act);

    abstract void tick();

    /** One slice of the running bot job; true when the job is finished. */
    boolean think() {
        return true;
    }

    abstract void paint(Graphics g, int top, int w, int bottom);

    /**
     * Whether the game is showing something that keeps moving (블록 세기's turning heap). The hub then paints it three
     * times a loop turn instead of once ({@link #between()} says how far between two ticks a painting falls), and tells
     * it when a key is let go: key(0, RELEASE), kept with the round's keys like any other.
     */
    boolean live() {
        return false;
    }

    /** What the left soft key does now, as its label; null = it opens the menu like the right one. */
    String soft() {
        return null;
    }

    /** The header's right side, such as "3/7". */
    String round() {
        return null;
    }

    /** 1 for first; seats that tie share a place. Read once the game is over. */
    abstract int place(int seat);

    /** A seat's line on the result card, such as "4점". */
    abstract String note(int seat);

    /** The person's score for the record (more is better), and how the record screen words one. */
    abstract int score();

    abstract String scoreText(int score);

    /** Help pages: each is its title, then its lines. Three to six pages, one of them with a picture. */
    abstract String[][] help();

    /** A help page's picture, centred on cx with its top at y; returns its height (0 = no picture). */
    int helpArt(Graphics g, int page, int cx, int y) {
        return 0;
    }

    // ---- what a game gets ----
    final void start(long seed, int level) {
        int[] b = new int[seats()];
        for (int i = 0; i < b.length; i++) b[i] = i == 0 ? -1 : level;
        start(seed, b);
    }

    /** For the checks: any seat may be a bot, each at its own level. */
    final void start(long seed, int[] bots) {
        rnd = new Random(seed);
        bot = bots;
        over = busy = false;
        time = full = 0;
        begin();
    }

    /** One loop turn without a hub: the bot job to its end, or one tick. The checks drive a game with this. */
    final void turn() {
        if (busy) {
            while (!think()) {}
            busy = false;
        } else {
            tick();
        }
    }

    /** The table's level: the strongest bot's, 보통 with no bot seated. */
    final int level() {
        int l = -1;
        for (int i = 0; i < bot.length; i++) l = Math.max(l, bot[i]);
        return l < 0 ? NORMAL : l;
    }

    /** Starts the header clock at {@code ticks}. */
    final void clock(int ticks) {
        time = full = ticks;
    }

    /** Counts the clock down one tick; true on the tick it runs out. */
    final boolean timeUp() {
        return time > 0 && --time == 0;
    }

    final String seat(int i) {
        return i == 0 ? "나" : ANIMALS[i - 1];
    }

    /** "곰이" / "토끼가" / "내가": the seat as a subject. */
    final String who(int i) {
        if (i == 0) return "내가";
        String n = ANIMALS[i - 1];
        return n + ((n.charAt(n.length() - 1) - 0xAC00) % 28 != 0 ? "이" : "가");
    }

    final void sound(int clip) {
        if (hub != null && !hub.replaying) hub.sound.play(clip);
    }

    final void buzz(int ms) {
        if (hub != null && !hub.replaying) hub.buzz(ms);
    }

    /** Painting only: whether to show movement (설정 「움직임」 켬). */
    final boolean moving() {
        return hub != null && hub.motion == 0;
    }

    /**
     * Painting only: how far the clock is from the last tick towards the next, 0 ~ 100. Always 100 with movement off, under
     * ../test, and while the round stands still (the pause menu, a question, the result card: no tick is on its way).
     */
    final int between() {
        return moving() && hub.state == Hub.PLAY ? (int) Math.max(0, Math.min(100, System.currentTimeMillis() - hub.turnAt)) : 100;
    }

    /** Painting only: a counter that goes up every loop turn, for blinking. */
    final int frame() {
        return hub == null ? 0 : hub.frame;
    }

    // ---- drawing, shared ----
    /** A seat's face in a disc of radius r: the person is a plain disc of the lit colour, an animal has its fur and one of eight ear shapes. */
    static void face(Graphics g, int seat, int cx, int cy, int r) {
        if (seat == 0) {
            g.setColor(Ui.ACCENT);
            g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
            g.setColor(Ui.INK);
            g.fillRect(cx - r / 2, cy - 1, 2, 2);
            g.fillRect(cx + r / 2 - 1, cy - 1, 2, 2);
            g.drawLine(cx - 2, cy + r / 2, cx + 2, cy + r / 2);
            g.setColor(Ui.TEXT); // what comes after a face is text
            return;
        }
        int fur = (seat - 1) % ANIMALS.length, k = fur % 8, e = r / 2 + 1;
        g.setColor(Ui.FUR[fur]);
        if (k == 0 || k == 7) { // round ears
            g.fillArc(cx - r, cy - r - 1, e + 2, e + 2, 0, 360);
            g.fillArc(cx + r - e - 1, cy - r - 1, e + 2, e + 2, 0, 360);
        } else if (k == 1) { // long ears
            g.fillRoundRect(cx - r + 1, cy - r - e - 1, e, r + 2, e, e);
            g.fillRoundRect(cx + r - e, cy - r - e - 1, e, r + 2, e, e);
        } else if (k == 2 || k == 3 || k == 6) { // pointed ears
            for (int i = 0; i <= e; i++) {
                g.drawLine(cx - r + i, cy - r - 2 + i, cx - r + i, cy - r / 2);
                g.drawLine(cx + r - i, cy - r - 2 + i, cx + r - i, cy - r / 2);
            }
        } else if (k == 5) { // eye bumps
            g.fillArc(cx - r + 1, cy - r - 2, e + 2, e + 2, 0, 360);
            g.fillArc(cx + r - e - 2, cy - r - 2, e + 2, e + 2, 0, 360);
        }
        g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        if (k == 3 || k == 4 || k == 6) { // a pale lower face
            g.setColor(Ui.PAPER);
            g.fillArc(cx - r / 2 - 1, cy - 1, r + 3, r, 0, 360);
        }
        g.setColor(fur == 4 ? Ui.PAPER : Ui.INK);
        g.fillRect(cx - r / 2, cy - 2, 2, 2);
        g.fillRect(cx + r / 2 - 1, cy - 2, 2, 2);
        g.setColor(Ui.INK);
        g.fillRect(cx - 1, cy + 1, 2, 2);
        g.setColor(Ui.TEXT);
    }

    /** A hollow rectangle {@code t} pixels thick. */
    static void frame(Graphics g, int x, int y, int w, int h, int t) {
        for (int i = 0; i < t; i++) g.drawRect(x + i, y + i, w - 1 - 2 * i, h - 1 - 2 * i);
    }

    /** One line of status text across the bottom of the board. */
    final void status(Graphics g, String s, int w, int bottom, int color) {
        if (s == null) return;
        g.setColor(color);
        g.drawString(s, w / 2, bottom - lineH - 3, TC);
    }
}
