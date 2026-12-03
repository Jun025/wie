/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 블록 세기 (G13), the person against the clock of three bots. A heap of blocks stands on an
 * n by n floor (3x3 쉬움, 4x4 보통, 5x5 어려움): every pillar is solid down to the floor and
 * at most four high. The question: how many blocks are there? Five problems, 90 seconds each.
 * Whoever answers right first takes the problem; a wrong answer locks answering for 20 seconds.
 * Most problems wins; level, the less time spent on the solved ones.
 *
 * The heap turns, slowly and without end, about the upright line through the middle of its
 * floor, and is seen from 35 degrees above the floor so that the tops show. 4 and 6 turn it
 * fast that way for as long as they are held, 5 stops it and starts it again. So there is no
 * far side, and a heap is only asked when the top of every pillar, and every bare floor cell,
 * shows at least by half from one of LOOKS angles round the turn (seen): what no angle shows,
 * a low cell walled in on every side, is never asked.
 *
 * The angle is a whole number (TURN to the full turn) and only tick() moves it, so the same
 * seed and keys give the same angle at the same tick. Painting goes part of the way from the
 * tick before to this one (Game.between), which is what keeps the turning smooth between
 * ticks. The blocks coming down level by level when a problem opens, and the count going up
 * level by level when the answer is shown, are painting too: they read the same tick counts.
 *
 * The bots do not count: each draws the moment it answers from a range by level (BOT_T), and
 * past 90 seconds means it does not answer.
 *
 * Unlike the plan: the plan had one picture from a corner, a second one turned a quarter, and
 * «a pillar is never higher than its neighbour on the centre's side» so that the faces of one
 * picture would do. With the heap turning that rule has nothing left to do (every heap it let
 * through passes `seen`), so the pillars are any height now and `seen` is what is held; the
 * numbers are in ../../test/BlockCountCheck.
 */

import javax.microedition.lcdui.Graphics;

final class BlockCount extends Game {
    static final int P = 4, PROBLEMS = 5, LIMIT_T = 900, LOCK_T = 200, REST_T = 30, TALL = 4;
    static final int[] SIZE = {3, 4, 5};
    /** Per level: a bot answers at a tick drawn from [from, to). */
    static final int[][] BOT_T = {{500, 1200}, {350, 1000}, {300, 850}};
    static final int P_MAKE = 0, P_SOLVE = 1, P_REST = 2, P_END = 3;
    /**
     * Every colour of the heap, here and nowhere else: a block's top, its wall in full light and
     * in none (a wall is somewhere between the two, by how it faces the light), the edges, the
     * floor, and what a level being counted is tinted with.
     */
    static final int LIGHT = 0xF6D98B, MID = 0xE0A84E, DARK = 0xB5762E, EDGE = 0x6B4A1F, FLOOR = 0xDDE3EA, COUNTED = GOOD;
    /** The heap on the help page: 3x3, sixteen blocks. The one on the list: 2x2. */
    static final int[] EXAMPLE = {1, 2, 1, 2, 4, 2, 1, 2, 1}, ICON = {1, 2, 0, 1};

    // ---- the turning ----
    /** The full turn, in angle units. */
    static final int TURN = 1 << 16;
    /** Angle units a tick: once round in 14 seconds by itself, in 2.8 with 4 or 6 held. */
    static final int SPIN = TURN / 140, FAST = 5 * SPIN;
    /** sin of k / 256 of a turn for k = 0 ~ 64 (a quarter), times 1 << 14. */
    static final short[] SIN = {0, 402, 804, 1205, 1606, 2006, 2404, 2801, 3196, 3590, 3981, 4370, 4756, 5139, 5520, 5897, 6270, 6639, 7005, 7366, 7723,
        8076, 8423, 8765, 9102, 9434, 9760, 10080, 10394, 10702, 11003, 11297, 11585, 11866, 12140, 12406, 12665, 12916, 13160, 13395, 13623, 13842,
        14053, 14256, 14449, 14635, 14811, 14978, 15137, 15286, 15426, 15557, 15679, 15791, 15893, 15986, 16069, 16143, 16207, 16261, 16305, 16340,
        16364, 16379, 16384};
    /** The eye is 35 degrees above the floor: sin and cos of that, times 1 << 14. A step towards the eye shows DEEP of its length, a step up HIGH. */
    static final int DEEP = 9397, HIGH = 13421;
    /**
     * How many angles round the turn a heap is looked at from when it is made, and how many of a top's sixteen points must show
     * from one of them: ten, so that it is half the top however finely it is measured (../../test/BlockCountCheck measures 64 points).
     */
    static final int LOOKS = 24, HALF = 10;
    /** Painting, in ms: a level comes down in FALL of the RISE it has as a problem opens, or of the COUNT it has as the answer is counted. */
    static final int FALL = 300, RISE = 400, COUNT = 600;

    /** How many problems a game is: fewer when it is played small inside 둘 중 하나. */
    int problems = PROBLEMS;
    int n, answer, prob, phase, elapsed, lock, solver, wait, tries;
    /** The heap as pillar heights, row by row (cell = y * n + x). */
    final int[] tall = new int[25];
    final int[] points = new int[P], spent = new int[P], botAt = new int[P];
    /** Making a heap: the cells no angle has shown yet, a bit each (0 = time for another heap), the angles tried, and the cell to look at next. */
    int unseen, looks, cell;
    /** The angle now and a tick ago, the units it moves a tick, which way it goes by itself (1 or -1), and the key held (-1 for 4, 1 for 6). */
    int ang, was, vel, dir, hold;
    /** 5 stopped the turning. Answer entry: on or off, and the number so far (-1 = nothing typed). */
    boolean stopped, typing;
    int typed;
    /** Painting only, set by draw(): where the floor's corners fall on the screen, the cells far to near, and what the walls need. */
    private final int[] px = new int[36], py = new int[36], seq = new int[25];
    private int row, rise, wallX, wallY, shadeX, shadeY;

    int id() {
        return 13;
    }

    String name() {
        return "블록 세기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        draw(g, ICON, 2, TURN / 8, cx, cy + 5, 8, TALL, 0, false);
    }

    boolean live() {
        return true;
    }

    void begin() {
        for (int s = 0; s < P; s++) points[s] = spent[s] = 0;
        prob = 0;
        n = SIZE[level()];
        ang = was = TURN / 8;
        vel = SPIN;
        dir = 1;
        make();
    }

    private void make() {
        phase = P_MAKE;
        tries = unseen = 0;
        busy = true;
    }

    // ---- the angle ----
    static int sin(int a) {
        int q = a >> 14 & 3, r = a & 16383;
        if ((q & 1) != 0) r = 16384 - r;
        int v = SIN[r >> 8] + (r >> 8 < 64 ? (SIN[(r >> 8) + 1] - SIN[r >> 8]) * (r & 255) + 128 >> 8 : 0);
        return q < 2 ? v : -v;
    }

    static int cos(int a) {
        return sin(a + TURN / 4);
    }

    /** The k-th angle a heap is looked at from: round the turn, never along a row, a column or a diagonal. */
    static int look(int k) {
        return (2 * k + 1) * TURN / (2 * LOOKS);
    }

    // ---- the heap ----
    /**
     * Whether nothing stands between the eye and the point (x + ox / 8, y + oy / 8) on top of
     * pillar (x, y), seen from angle a. The line from the point to the eye goes along the
     * floor by (-sin a, cos a) and rises DEEP for every HIGH it goes: it is followed cell by
     * cell, and a pillar hides the point if it stands higher than the line where the line comes
     * over its cell. All in whole numbers, so the same everywhere. (Through a corner the line
     * steps both ways at once: it touches the two cells beside it and is not hidden by them.)
     */
    static boolean clear(int[] h, int n, int x, int y, int ox, int oy, int a) {
        int vx = -sin(a), vy = cos(a), ax = Math.abs(vx), ay = Math.abs(vy), t = h[y * n + x];
        // Eighths of a cell to the next line across x and across y: the line gets there after dx / ax and dy / ay.
        int dx = vx > 0 ? 8 - ox : ox, dy = vy > 0 ? 8 - oy : oy;
        while (true) {
            long cx = (long) dx * ay, cy = (long) dy * ax;
            long far = cx <= cy ? dx : dy, by = cx <= cy ? ax : ay;
            if (cx <= cy) {
                x += vx > 0 ? 1 : -1;
                dx += 8;
            }
            if (cy <= cx) {
                y += vy > 0 ? 1 : -1;
                dy += 8;
            }
            if (x < 0 || y < 0 || x >= n || y >= n) return true;
            // The line is far / (8 by / 16384) cells out and (that * DEEP / HIGH) up.
            if ((h[y * n + x] - t) * 8 * by * HIGH > (far << 14) * DEEP) return false;
        }
    }

    /** Whether the top of pillar (x, y), or the floor of a bare cell, shows from angle a: HALF of its sixteen points or more do. */
    static boolean shows(int[] h, int n, int x, int y, int a) {
        int open = 0;
        for (int i = 0; i < 16 && open + 16 - i >= HALF; i++) if (clear(h, n, x, y, 2 * (i % 4) + 1, 2 * (i / 4) + 1, a) && ++open == HALF) return true;
        return false;
    }

    /** Whether every cell shows from one of the LOOKS angles. think() asks the same a cell at a time. */
    static boolean seen(int[] h, int n) {
        for (int c = 0; c < n * n; c++) {
            int k = 0;
            while (k < LOOKS && !shows(h, n, c % n, c / n, look(k))) k++;
            if (k == LOOKS) return false;
        }
        return true;
    }

    static int count(int[] h, int n) {
        int t = 0;
        for (int i = 0; i < n * n; i++) t += h[i];
        return t;
    }

    /**
     * One try at a heap: a highest level for this heap (two to four), then every pillar a
     * height of its own up to that, the lower heights likelier and bare the likeliest. Returns
     * whether it is worth looking at from all sides: neither nearly empty nor flat, and an
     * answer of two figures at most (that is all the answer box takes).
     */
    static boolean heap(java.util.Random rnd, int n, int[] h) {
        int peak = 2 + rnd.nextInt(TALL - 1), total = 0, top = 0;
        for (int i = 0; i < n * n; i++) {
            h[i] = Math.max(0, rnd.nextInt(peak + 2) - 1);
            total += h[i];
            top = Math.max(top, h[i]);
        }
        return total >= 2 * n && top >= 2 && total < top * n * n && total < 100;
    }

    /** Making a problem: a call makes a heap, or looks at one cell of the heap made from one angle (the engine's JVM is slow). */
    boolean think() {
        if (unseen == 0) {
            tries++;
            if (!heap(rnd, n, tall)) return false;
            unseen = (1 << n * n) - 1;
            looks = cell = 0;
        }
        if (shows(tall, n, cell % n, cell / n, look(looks))) unseen &= ~(1 << cell);
        if (unseen != 0) {
            // On to the next cell that has not shown, from this angle and then from the next; a cell that none shows: another heap.
            do {
                if (++cell == n * n) {
                    cell = 0;
                    if (++looks == LOOKS) unseen = 0;
                }
            } while (unseen != 0 && (unseen >> cell & 1) == 0);
            return false;
        }
        answer = count(tall, n);
        for (int s = 0; s < P; s++) botAt[s] = bot[s] < 0 ? 0 : BOT_T[bot[s]][0] + rnd.nextInt(BOT_T[bot[s]][1] - BOT_T[bot[s]][0]);
        phase = P_SOLVE;
        elapsed = lock = hold = 0;
        solver = -1;
        stopped = typing = false;
        clock(LIMIT_T);
        return true;
    }

    /** Seat s answers v: right takes the problem, wrong locks the person out for LOCK_T. */
    void guess(int s, int v) {
        if (phase != P_SOLVE || s == 0 && lock > 0) return;
        if (v != answer) {
            lock = LOCK_T;
            sound(Sound.BAD);
            buzz(80);
            return;
        }
        points[s]++;
        spent[s] += elapsed;
        solver = s;
        rest();
        sound(s == 0 ? Sound.GOOD : Sound.TOGGLE);
    }

    private void rest() {
        phase = P_REST;
        wait = REST_T;
        typing = false;
        time = full = 0;
    }

    void key(int code, int act) {
        if (act == RELEASE) {
            hold = 0;
            return;
        }
        if (bot[0] >= 0 || phase != P_SOLVE) return;
        if (typing) {
            if (code >= '0' && code <= '9') {
                if (typed < 10) typed = (typed < 0 ? 0 : typed * 10) + code - '0';
            } else if (code == '*') {
                if (typed < 0) typing = false;
                else typed = typed < 10 ? -1 : typed / 10;
            } else if ((code == '#' || act == SOFT) && typed >= 0) {
                typing = false;
                guess(0, typed);
            }
            return;
        }
        if (code == '#') {
            if (lock > 0) {
                sound(Sound.BAD);
            } else {
                typing = true;
                typed = -1;
            }
        } else if (act == LEFT || act == RIGHT) {
            hold = dir = act == LEFT ? -1 : 1;
            vel = hold * FAST; // at once, so that the shortest press still turns it a little
        } else if (act == FIRE) {
            stopped = !stopped;
            sound(Sound.MOVE);
        }
    }

    void tick() {
        // The turning eases to the speed it should have: half of what is missing a tick.
        was = ang;
        vel = (vel + (hold != 0 ? hold * FAST : stopped ? 0 : dir * SPIN)) / 2;
        ang += vel;
        if (phase == P_SOLVE) {
            elapsed++;
            if (lock > 0) lock--;
            for (int s = 0; s < P && phase == P_SOLVE; s++) if (bot[s] >= 0 && botAt[s] == elapsed) guess(s, answer);
            if (phase == P_SOLVE && timeUp()) rest();
        } else if (phase == P_REST) {
            if (--wait > 0) return;
            if (++prob == problems) {
                phase = P_END;
                over = true;
            } else {
                make();
            }
        }
    }

    // ---- result ----
    String soft() {
        return typing ? "제출" : null;
    }

    String round() {
        return Math.min(prob + 1, problems) + "/" + problems;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++)
            if (points[s] > points[seat] || points[s] == points[seat] && spent[s] < spent[seat]) p++;
        return p;
    }

    String note(int seat) {
        return points[seat] + "문제 " + spent[seat] / 10 + "초";
    }

    int score() {
        return points[0];
    }

    String scoreText(int v) {
        return v + "문제";
    }

    // ---- painting ----
    /** The cells of an n by n floor in the order to paint their pillars from angle a: far ones first. */
    static void order(int n, int a, int[] out) {
        int s = sin(a), c = cos(a);
        for (int i = 0; i < n * n; i++) out[i] = (c >= 0 ? i / n : n - 1 - i / n) * n + (s <= 0 ? i % n : n - 1 - i % n);
    }

    /** Colour a with t / 256 of the way to colour b. */
    static int mix(int a, int b, int t) {
        int c = 0;
        for (int k = 0; k < 24; k += 8) c |= (a >> k & 255) + ((b >> k & 255) - (a >> k & 255)) * t / 256 << k;
        return c;
    }

    private static void fill(Graphics g, int x0, int y0, int x1, int y1, int x2, int y2, int x3, int y3) {
        g.fillTriangle(x0, y0, x1, y1, x2, y2);
        g.fillTriangle(x0, y0, x2, y2, x3, y3);
    }

    /** The levels z0 up to z1 of the pillar whose first floor corner is px[at]: its two walls that face the eye, and its top; `lift` px above its place. */
    private void part(Graphics g, int at, int z0, int z1, int lift, boolean counted) {
        int lo = (z0 * rise + 128 >> 8) + lift, hi = (z1 * rise + 128 >> 8) + lift;
        for (int k = 0; k < 2; k++) {
            int a = at + (k == 0 ? wallX : wallY * row), b = a + (k == 0 ? row : 1), shade = k == 0 ? shadeX : shadeY;
            g.setColor(counted ? mix(shade, COUNTED, 128) : shade);
            fill(g, px[a], py[a] - lo, px[b], py[b] - lo, px[b], py[b] - hi, px[a], py[a] - hi);
            g.setColor(EDGE);
            for (int z = z0; z <= z1; z++) {
                int up = (z * rise + 128 >> 8) + lift;
                g.drawLine(px[a], py[a] - up, px[b], py[b] - up);
            }
            g.drawLine(px[a], py[a] - lo, px[a], py[a] - hi);
            g.drawLine(px[b], py[b] - lo, px[b], py[b] - hi);
        }
        int b = at + 1, c = b + row, d = at + row;
        g.setColor(counted ? mix(LIGHT, COUNTED, 128) : LIGHT);
        fill(g, px[at], py[at] - hi, px[b], py[b] - hi, px[c], py[c] - hi, px[d], py[d] - hi);
        g.setColor(EDGE);
        g.drawLine(px[at], py[at] - hi, px[b], py[b] - hi);
        g.drawLine(px[b], py[b] - hi, px[c], py[c] - hi);
        g.drawLine(px[c], py[c] - hi, px[d], py[d] - hi);
        g.drawLine(px[d], py[d] - hi, px[at], py[at] - hi);
    }

    /**
     * The heap h from angle a, the middle of its floor at (cx, cy), a block's edge u px long.
     * Only the lowest `shown` levels are drawn, and the top one of those stands `lift` px above
     * its place and, if `counted`, in the counting colour.
     *
     * A floor point (x, y), from the middle, falls x cos a + y sin a to the right and DEEP of
     * (y cos a - x sin a) down; a level is HIGH of an edge up. A pillar is painted after every
     * pillar farther from the eye (order), and of its four walls the two that face the eye:
     * each is lit by how it faces a light that stays to the left of the eye, so a wall goes
     * from MID to DARK and back as the heap turns.
     */
    void draw(Graphics g, int[] h, int n, int a, int cx, int cy, int u, int shown, int lift, boolean counted) {
        int s = sin(a), c = cos(a), deep = u * DEEP >> 6;
        row = n + 1;
        rise = u * HIGH >> 6;
        for (int i = 0; i < row * row; i++) {
            int x = 2 * (i % row) - n, y = 2 * (i / row) - n;
            px[i] = cx + ((x * c + y * s) * u + (1 << 14) >> 15);
            py[i] = cy + ((y * c - x * s) * deep + (1 << 22) >> 23);
        }
        g.setColor(FLOOR);
        fill(g, px[0], py[0], px[n], py[n], px[row * row - 1], py[row * row - 1], px[n * row], py[n * row]);
        g.setColor(Arcade.WHITE);
        for (int i = 1; i < n; i++) {
            g.drawLine(px[i], py[i], px[n * row + i], py[n * row + i]);
            g.drawLine(px[i * row], py[i * row], px[i * row + n], py[i * row + n]);
        }
        // The wall across x that faces the eye is the one on the far side of the cell's first corner when sin a < 0; across y, when cos a > 0.
        // Its light: the wall's own direction on the screen, (right, towards the eye), against the light's (-0.6, 0.8).
        wallX = s < 0 ? 1 : 0;
        wallY = c > 0 ? 1 : 0;
        shadeX = mix(DARK, MID, Math.max(0, (s < 0 ? -154 * c : 154 * c) + 205 * Math.abs(s) >> 14));
        shadeY = mix(DARK, MID, Math.max(0, (c > 0 ? -154 * s : 154 * s) + 205 * Math.abs(c) >> 14));
        order(n, a, seq);
        for (int i = 0; i < n * n; i++) {
            int t = Math.min(h[seq[i]], shown), at = seq[i] / n * row + seq[i] % n;
            if (h[seq[i]] >= shown && (lift > 0 || counted)) { // its top block is of the level that stands apart
                if (t > 1) part(g, at, 0, t - 1, 0, false);
                part(g, at, t - 1, t, lift, counted);
            } else if (t > 0) {
                part(g, at, 0, t, 0, false);
            }
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        scene(g, top, w, bottom, moving(), between());
    }

    /** paint(), with what it reads off the hub handed in (so the checks can call it): whether movement shows, and how far past the last tick it is (0 ~ 100). */
    void scene(Graphics g, int top, int w, int bottom, boolean moves, int part) {
        g.setColor(Arcade.TEXT);
        if (phase == P_MAKE) {
            g.drawString("문제를 만들고 있어요", w / 2, top + 100, TC);
            return;
        }
        // The room the heap has, and a block's edge that fits it with one level to spare above (for the level coming down).
        int seatY = bottom - lineH - 27, roomY = top + lineH + 8, room = seatY - 4 - roomY;
        int u = Math.min((w - 16) * 181 / (256 * n), room * 1000 / (811 * n + 819 * (TALL + 1))), level = u * HIGH >> 14, high = 0;
        for (int i = 0; i < n * n; i++) high = Math.max(high, tall[i]);
        // Which levels show: all of them, but as a problem opens and as its answer is counted they come down one by one.
        int ms = (phase == P_SOLVE ? elapsed : REST_T - wait) * 100 + part, step = phase == P_SOLVE ? RISE : COUNT;
        int shown = TALL, lift = 0, sum = answer, here = 0;
        boolean coming = moves && ms < high * step, counting = coming && phase >= P_REST;
        if (coming) {
            int r = Math.min(ms % step, FALL);
            shown = ms / step + 1;
            lift = level * (FALL * FALL - r * r) / (FALL * FALL);
            sum = 0;
            for (int i = 0; i < n * n; i++) {
                sum += Math.min(tall[i], shown - 1);
                if (tall[i] >= shown) here++;
            }
            sum += here * Math.min(ms % step, RISE) / RISE; // the count runs up while the level settles
        }
        Arcade.bold(g, "블록은 모두 몇 개?", 8, top + 3, TL);
        if (phase >= P_REST) {
            g.setColor(GOOD);
            Arcade.bold(g, sum + "개", w - 8, top + 3, TR);
        } else if (typing) {
            g.setColor(Arcade.ACCENT);
            g.fillRoundRect(w - 62, top, 56, lineH + 6, 10, 10);
            g.setColor(Arcade.WHITE);
            Arcade.bold(g, "답 " + (typed < 0 ? "" : "" + typed) + (frame() % 4 < 2 ? "_" : ""), w - 56, top + 3, TL);
        } else if (lock > 0) {
            g.setColor(BAD);
            g.drawString("잠김 " + (lock + 9) / 10, w - 8, top + 3, TR);
        }
        // The heap in the middle of its room, less the level to spare: as much above the floor's middle as it is high.
        int up = high * u * HIGH >> 14;
        draw(g, tall, n, was + (ang - was) * part / 100, w / 2, roomY + level + (room - level + up) / 2, u, shown, lift, counting);
        g.setColor(Arcade.SUB);
        if (counting) g.drawString(shown + "층 " + here + "개", w - 8, top + lineH + 8, TR);
        else if (stopped && phase == P_SOLVE) g.drawString("멈춤", w - 8, top + lineH + 8, TR);
        for (int s = 0; s < P; s++) {
            int x = 10 + s * 58;
            if (phase == P_REST && s == solver) {
                g.setColor(0xD9F2E4);
                g.fillRoundRect(x - 6, seatY - 1, 56, 18, 8, 8);
            }
            face(g, s, x + 4, seatY + 8, 7);
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, "" + points[s], x + 18, seatY, TL);
        }
        String s;
        int color = Arcade.SUB;
        if (phase >= P_REST) {
            s = solver < 0 ? "아무도 못 맞혔어요" : who(solver) + " 맞혔어요";
            color = solver == 0 ? GOOD : Arcade.TEXT;
        } else if (typing) {
            s = "숫자로 쓰고 왼쪽 키로 내요";
        } else if (lock > 0) {
            s = "틀렸어요. 잠깐 답을 못 내요";
            color = BAD;
        } else {
            s = stopped ? "5 다시 돌기, 4 6 돌리기, # 답 쓰기" : "4 6 돌리기, 5 멈춤, # 답 쓰기";
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "쌓인 블록이 모두", "몇 개인지 세어요", "안 보이는 블록도 세요", "먼저 맞힌 쪽이 이겨요"},
            {"쌓인 모양", "블록은 바닥부터 빈틈없이", "쌓여 있어요", "기둥은 네 층까지예요", "한 바퀴 도는 동안", "모든 기둥의 윗면이 보여요"},
            {"돌려 보기", "더미가 천천히 돌아요", "4 나 6 을 누르고 있으면", "그쪽으로 빨리 돌아요", "5 를 누르면 멈추고", "다시 누르면 또 돌아요"},
            {"겨루기", "문제는 다섯 개예요", "먼저 맞힌 쪽이 그 문제를 얻어요", "틀리면 20초 동안 답을 못 내요", "많이 맞힌 쪽이 이기고", "같으면 빨리 푼 쪽이 이겨요"},
            {"키와 시간", "4 6 으로 더미를 돌려요", "5 로 멈추고 다시 돌려요", "# 을 누르고 숫자로 답을 써요", "* 로 지우고 왼쪽 키로 내요", "문제마다 90초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        draw(g, EXAMPLE, 3, TURN / 8, cx - 36, y + 86, 20, TALL, 0, false);
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, "모두 " + count(EXAMPLE, 3) + "개", cx + 20, y + 40, TL);
        return 116;
    }
}
