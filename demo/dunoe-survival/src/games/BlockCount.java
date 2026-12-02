/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 블록 세기 (G13), the person against the clock of three bots. A heap of blocks stands on an
 * n by n floor (3x3 쉬움, 4x4 보통, 5x5 어려움): every pillar is solid down to the floor and
 * at most four high, and a pillar is never higher than the one next to it on the centre's
 * side, in its row and in its column. The question: how many blocks are there? Five problems,
 * 90 seconds each. Whoever answers right first takes the problem; a wrong answer locks
 * answering for 20 seconds. Most problems wins; level, the less time spent on the solved ones.
 *
 * The heap is drawn from a corner, three shades for the three faces, and there is no turning
 * it: the one other picture is the heap turned a quarter (4 6 or 5). A heap is only asked when
 * the top of every pillar, and every bare floor cell, shows in one of the two pictures at
 * least by half (seen): then nothing has to be guessed.
 *
 * The bots do not count: each draws the moment it answers from a range by level (BOT_T), and
 * past 90 seconds means it does not answer.
 *
 * Unlike the plan: «every top shows on the screen» is read over the two pictures together.
 * Held to the first picture alone, the rule that the centre is highest leaves only heaps
 * whose far corner is as high as the centre (a stair into one corner); the numbers are in
 * ../../test/BlockCountCheck.
 */

import javax.microedition.lcdui.Graphics;

final class BlockCount extends Game {
    static final int P = 4, PROBLEMS = 5, LIMIT_T = 900, LOCK_T = 200, REST_T = 30, TALL = 4;
    static final int[] SIZE = {3, 4, 5};
    /** Per level: a bot answers at a tick drawn from [from, to). */
    static final int[][] BOT_T = {{500, 1200}, {350, 1000}, {300, 850}};
    static final int P_MAKE = 0, P_SOLVE = 1, P_REST = 2, P_END = 3;
    /** Top, left and right face, and the edges. */
    static final int LIGHT = 0xF6D98B, MID = 0xE0A84E, DARK = 0xB5762E, EDGE = 0x6B4A1F, FLOOR = 0xDDE3EA;
    /** The heap on the help page: 3x3, sixteen blocks. */
    static final int[] EXAMPLE = {1, 2, 1, 2, 4, 2, 1, 2, 1};

    /** How many problems a game is: fewer when it is played small inside 둘 중 하나. */
    int problems = PROBLEMS;
    int n, answer, prob, phase, elapsed, lock, solver, wait, tries;
    /** The heap as pillar heights, row by row (cell = y * n + x), and the same heap turned a quarter. */
    final int[] tall = new int[25], turned = new int[25];
    final int[] points = new int[P], spent = new int[P], botAt = new int[P];
    /** Which picture shows (0 or 1). Answer entry: on or off, and the number so far (-1 = nothing typed). */
    int view, typed;
    boolean typing;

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
        block(g, cx - 3, cy - 7, 12, 2, 2, 1);
        block(g, cx + 3, cy + 2, 12, 1, 1, 1);
    }

    void begin() {
        for (int s = 0; s < P; s++) points[s] = spent[s] = 0;
        prob = 0;
        n = SIZE[level()];
        make();
    }

    private void make() {
        phase = P_MAKE;
        tries = 0;
        busy = true;
    }

    // ---- the heap ----
    /** The neighbour of coordinate v on the centre's side; v itself in the middle (the two middle ones when n is even). */
    static int inward(int v, int n) {
        return v < (n - 1) / 2 ? v + 1 : v > n / 2 ? v - 1 : v;
    }

    /** Whether no pillar is higher than its neighbour on the centre's side, along its row and along its column. */
    static boolean hill(int[] h, int n) {
        for (int i = 0; i < n * n; i++) {
            int x = i % n, y = i / n;
            if (h[i] > h[y * n + inward(x, n)] || h[i] > h[inward(y, n) * n + x]) return false;
        }
        return true;
    }

    /** Whether pillar c may lose its top block and the heap stay a hill: nothing on its outer sides is as high. */
    static boolean loose(int[] h, int n, int c) {
        int x = c % n, y = c / n;
        if (h[c] == 0) return false;
        for (int d = 0; d < 4; d++) {
            int ox = x + (d == 0 ? 1 : d == 1 ? -1 : 0), oy = y + (d == 2 ? 1 : d == 3 ? -1 : 0);
            if (ox < 0 || oy < 0 || ox >= n || oy >= n) continue;
            if ((inward(ox, n) == x && oy == y && ox != x || inward(oy, n) == y && ox == x && oy != y) && h[oy * n + ox] >= h[c]) return false;
        }
        return true;
    }

    private static int at(int[] h, int n, int x, int y) {
        return x < n && y < n ? h[y * n + x] : 0;
    }

    /**
     * Whether the top of pillar (x, y) shows in the picture, at least half of it. The eye is
     * off the corner beyond (n, n): a block one step nearer on both axes and one higher lands
     * on the same spot of the picture. So the whole top is covered by a pillar k steps nearer
     * on the diagonal that stands k higher or more, its left half by a pillar on the diagonal
     * that starts one step nearer in y, its right half by one that starts one step nearer in x.
     */
    static boolean shows(int[] h, int n, int x, int y) {
        int t = h[y * n + x];
        boolean left = false, right = false;
        for (int k = 0; x + k < n && y + k < n; k++) {
            if (k > 0 && at(h, n, x + k, y + k) >= t + k) return false;
            left |= at(h, n, x + k, y + k + 1) > t + k;
            right |= at(h, n, x + k + 1, y + k) > t + k;
        }
        return !(left && right);
    }

    /** The heap turned a quarter: what stood at (x, y) stands at (n - 1 - y, x). */
    static void turn(int[] h, int n, int[] out) {
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) out[x * n + n - 1 - y] = h[y * n + x];
    }

    /** Whether every cell's top (a bare floor cell too) shows in the first picture or in the turned one. */
    static boolean seen(int[] h, int n) {
        int[] t = new int[n * n];
        turn(h, n, t);
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) if (!shows(h, n, x, y) && !shows(t, n, n - 1 - y, x)) return false;
        return true;
    }

    static int count(int[] h, int n) {
        int t = 0;
        for (int i = 0; i < n * n; i++) t += h[i];
        return t;
    }

    /**
     * One try at a heap: a row profile and a column profile that fall away from the middle,
     * the pillar at their crossing as high as the lower of the two, then some loose top
     * blocks knocked off. Returns whether the heap may be asked: every top shows, and it is
     * neither flat nor nearly empty.
     */
    static boolean heap(java.util.Random rnd, int n, int[] h) {
        int[] a = new int[n], b = new int[n];
        int peak = 2 + rnd.nextInt(TALL - 1);
        for (int k = 0; k < 2; k++) {
            int[] p = k == 0 ? a : b;
            // from the middle outwards, so the neighbour on the centre's side is already set
            for (int v = (n - 1) / 2; v >= 0; v--) p[v] = inward(v, n) == v ? peak : Math.max(0, p[v + 1] - rnd.nextInt(3) / 2 - rnd.nextInt(2));
            for (int v = n / 2; v < n; v++) p[v] = inward(v, n) == v ? peak : Math.max(0, p[v - 1] - rnd.nextInt(3) / 2 - rnd.nextInt(2));
        }
        for (int i = 0; i < n * n; i++) h[i] = Math.min(a[i % n], b[i / n]);
        for (int k = n + rnd.nextInt(2 * n); k > 0; k--) {
            int c = rnd.nextInt(n * n);
            if (loose(h, n, c)) h[c]--;
        }
        int total = count(h, n), top = 0;
        for (int i = 0; i < n * n; i++) top = Math.max(top, h[i]);
        return total >= 2 * n && top >= 2 && total < top * n * n && seen(h, n);
    }

    /** Making a problem: one try at a heap per call. */
    boolean think() {
        tries++;
        if (!heap(rnd, n, tall)) return false;
        turn(tall, n, turned);
        answer = count(tall, n);
        for (int s = 0; s < P; s++) botAt[s] = bot[s] < 0 ? 0 : BOT_T[bot[s]][0] + rnd.nextInt(BOT_T[bot[s]][1] - BOT_T[bot[s]][0]);
        phase = P_SOLVE;
        elapsed = lock = view = 0;
        solver = -1;
        typing = false;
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
        } else if (act == LEFT || act == RIGHT || act == FIRE) {
            view ^= 1;
            sound(Sound.MOVE);
        }
    }

    void tick() {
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
    /**
     * One pillar's faces as far as they can show: its top, and of its two near sides the
     * levels above the pillar standing in front of that side (lo, ro), `t` high in all. The
     * top's middle is (cx, cy); a tile is w wide and w / 2 high, and so is a block's side.
     */
    private static void block(Graphics g, int cx, int cy, int w, int t, int lo, int ro) {
        int hw = w / 2, q = w / 4, up = w / 2;
        if (lo > 0) {
            g.setColor(MID);
            g.fillTriangle(cx - hw, cy, cx, cy + q, cx, cy + q + lo * up);
            g.fillTriangle(cx - hw, cy, cx - hw, cy + lo * up, cx, cy + q + lo * up);
        }
        if (ro > 0) {
            g.setColor(DARK);
            g.fillTriangle(cx + hw, cy, cx, cy + q, cx, cy + q + ro * up);
            g.fillTriangle(cx + hw, cy, cx + hw, cy + ro * up, cx, cy + q + ro * up);
        }
        g.setColor(LIGHT);
        g.fillTriangle(cx - hw, cy, cx, cy - q, cx + hw, cy);
        g.fillTriangle(cx - hw, cy, cx, cy + q, cx + hw, cy);
        g.setColor(EDGE);
        g.drawLine(cx - hw, cy, cx, cy + q);
        g.drawLine(cx, cy + q, cx + hw, cy);
        g.drawLine(cx - hw, cy, cx, cy - q);
        g.drawLine(cx, cy - q, cx + hw, cy);
        for (int k = 1; k <= lo; k++) g.drawLine(cx - hw, cy + k * up, cx, cy + q + k * up);
        for (int k = 1; k <= ro; k++) g.drawLine(cx, cy + q + k * up, cx + hw, cy + k * up);
        if (lo > 0) g.drawLine(cx - hw, cy, cx - hw, cy + lo * up);
        if (ro > 0) g.drawLine(cx + hw, cy, cx + hw, cy + ro * up);
        if (lo > 0 || ro > 0) g.drawLine(cx, cy + q, cx, cy + q + Math.max(lo, ro) * up);
    }

    /** The heap h from the corner, far pillars first; the floor's far corner is at (cx, y0). */
    private static void draw(Graphics g, int[] h, int n, int cx, int y0, int w) {
        int hw = w / 2, q = w / 4;
        g.setColor(FLOOR);
        g.fillTriangle(cx, y0, cx - n * hw, y0 + n * q, cx + n * hw, y0 + n * q);
        g.fillTriangle(cx, y0 + 2 * n * q, cx - n * hw, y0 + n * q, cx + n * hw, y0 + n * q);
        g.setColor(Arcade.WHITE);
        for (int i = 1; i < n; i++) {
            g.drawLine(cx + i * hw, y0 + i * q, cx + (i - n) * hw, y0 + (i + n) * q);
            g.drawLine(cx - i * hw, y0 + i * q, cx + (n - i) * hw, y0 + (i + n) * q);
        }
        for (int d = 0; d <= 2 * n - 2; d++) {
            for (int x = Math.max(0, d - n + 1); x <= d && x < n; x++) {
                int y = d - x, t = h[y * n + x];
                if (t > 0) block(g, cx + (x - y) * hw, y0 + (x + y + 1) * q - t * hw, w, t, t - at(h, n, x, y + 1), t - at(h, n, x + 1, y));
            }
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        g.setColor(Arcade.TEXT);
        if (phase == P_MAKE) {
            g.drawString("문제를 만들고 있어요", w / 2, top + 100, TC);
            return;
        }
        Arcade.bold(g, "블록은 모두 몇 개?", 8, top + 3, TL);
        if (phase >= P_REST) {
            g.setColor(GOOD);
            Arcade.bold(g, answer + "개", w - 8, top + 3, TR);
        } else if (typing) {
            g.setColor(Arcade.ACCENT);
            g.fillRoundRect(w - 62, top, 56, lineH + 6, 10, 10);
            g.setColor(Arcade.WHITE);
            Arcade.bold(g, "답 " + (typed < 0 ? "" : "" + typed) + (frame() % 4 < 2 ? "_" : ""), w - 56, top + 3, TL);
        } else if (lock > 0) {
            g.setColor(BAD);
            g.drawString("잠김 " + (lock + 9) / 10, w - 8, top + 3, TR);
        }
        // The tile is as wide as fits the height: n tiles of w/2 plus four blocks of w/2.
        int tile = Math.min(220 / n, 2 * 176 / (n + TALL)) & ~3, y0 = top + lineH + 10 + TALL * tile / 2;
        draw(g, view == 0 ? tall : turned, n, w / 2, y0, tile);
        g.setColor(Arcade.SUB);
        g.drawString(view == 0 ? "앞에서 본 그림" : "옆으로 돌린 그림", w - 8, top + lineH + 8, TR);
        int y = y0 + n * tile / 2 + 6;
        for (int s = 0; s < P; s++) {
            int x = 10 + s * 58;
            if (phase == P_REST && s == solver) {
                g.setColor(0xD9F2E4);
                g.fillRoundRect(x - 6, y - 1, 56, 18, 8, 8);
            }
            face(g, s, x + 4, y + 8, 7);
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, "" + points[s], x + 18, y, TL);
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
            s = "5 돌려 보기, # 답 쓰기";
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "쌓인 블록이 모두", "몇 개인지 세어요", "안 보이는 블록도 세요", "먼저 맞힌 쪽이 이겨요"},
            {"쌓인 모양", "블록은 바닥부터 빈틈없이", "쌓여 있어요", "가운데 쪽 기둥이", "바깥쪽 기둥보다 낮지 않아요", "기둥은 네 층까지예요"},
            {"돌려 보기", "그림은 두 장이에요", "5 를 누르면 옆으로", "돌린 그림이 나와요", "한 그림에서 가려진 기둥은", "다른 그림에서 보여요"},
            {"겨루기", "문제는 다섯 개예요", "먼저 맞힌 쪽이 그 문제를 얻어요", "틀리면 20초 동안 답을 못 내요", "많이 맞힌 쪽이 이기고", "같으면 빨리 푼 쪽이 이겨요"},
            {"키와 시간", "4 6 5 로 그림을 바꿔요", "# 을 누르고 숫자로 답을 써요", "* 로 지우고 왼쪽 키로 내요", "문제마다 90초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        draw(g, EXAMPLE, 3, cx - 50, y + 64, 32);
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, "모두 " + count(EXAMPLE, 3) + "개", cx + 20, y + 40, TL);
        return 116;
    }
}
