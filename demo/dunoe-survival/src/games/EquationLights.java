/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 수식 신호등 (G12), one against one. Each side writes a secret equation in nine cells out
 * of 0~9 + - x / = ^: it has to be true, with one "=", a digit at both ends, no two signs
 * side by side, no number starting with 0 unless it is 0, powers before x and /, those
 * before + and -, fractions exact (1/3x3 is 1) and nothing divided by 0. Then both guess the
 * other's equation at once, twelve times at most (a guess need not be true). Every cell of a
 * guess lights up: green the character stands there, yellow it stands elsewhere, red it is
 * not there, or not that many times (greens are counted first, then yellows from the left).
 * Whoever writes the other's equation first wins, both in the same turn is a tie, and after
 * twelve turns the side that lit more greens in all wins.
 *
 * The bots keep, per cell, which characters may still stand there, and per character how
 * few and how many there may be. That is exactly what the lamps so far say: an equation that
 * fits it would have lit every earlier guess the way the secret did. A bot looks for one by
 * trial: a shape (where the signs go) the cells allow, signs and digits the cells allow, and
 * one number that stands alone between + and - is left open and solved for, so that a try
 * is a true equation as often as can be. 쉬움 goes by the cells only (a green stays, a
 * character is not put again where it was not green); 보통 also leaves out the characters
 * a guess showed to be absent; 어려움 goes by all of it, looks a little longer, and of the
 * equations that fit takes the one with the most different characters. A search that runs
 * out of tries hands in the nearest miss. With a person at the table the bot tries once a
 * tick while the person writes, so its guess is usually there when the person's is.
 * A bot never reads the other side's secret.
 */

import javax.microedition.lcdui.Graphics;

final class EquationLights extends Game {
    static final int N = 9, TURNS = 12;
    static final int ADD = 10, SUB = 11, MUL = 12, DIV = 13, EQ = 14, POW = 15, BLANK = -1;
    static final int RED = 0, YELLOW = 1, GREEN = 2;
    static final int P_SECRET = 0, P_GUESS = 1, P_HIDE = 2, P_SHOW = 3, P_OPEN = 4;
    static final int SECRET_T = 900, GUESS_T = 300, HIDE_T = 8, SHOW_T = 16, OPEN_T = 30;
    static final String[] WHY = {null, "빈칸이 있어요", "같다 기호는 하나만 써요", "양 끝은 숫자여야 해요", "기호를 이어 쓸 수 없어요",
        "수가 0 으로 시작하면 안 돼요", "0 으로 나눌 수 없어요", "수가 너무 커요", "양쪽 값이 달라요", "0 의 0 제곱은 안 돼요"};
    /** No value on the way may pass this: then every product of two still fits a long. */
    static final long LIMIT = 1000000000L;
    /** attempt(): not a true equation. */
    static final int FALSE = 99;
    /** Tries a search may take, by level and for a secret; how many fitting equations 어려움 compares, and for how many tries after the first. */
    static final int[] CAP = {60, 200, 300};
    static final int CAP_SECRET = 400, KEEP = 4, EXTRA = 40;
    /** What a side is given if no secret came out of the search (it has not happened; the search must end). */
    static final int[] SPARE = {1, 2, 3, ADD, 4, EQ, 1, 2, 7};

    /**
     * Every way to set signs into nine cells (digits at both ends, no two signs side by side, one
     * of them the "="): bits 0~8 the cells with a sign, from bit 9 the cell of the "=". WEIGHT says
     * how often a shape is tried: 4 it gives a true equation often, 1 seldom, 0 never (measured
     * over random fillings, ../../test/EquationLightsCheck.java holds the table to it). The one
     * shape without a sum, 1234=1234, is always true and weighs 1 all the same: no bot's secret.
     */
    static final int[] SHAPE = new int[71];
    static final String WEIGHT = "00041101010440444444000404444410444444044004441410444444144444444144444";
    static {
        int n = 0;
        for (int m = 2; m < 256; m += 2) {
            if ((m & m << 1) != 0) continue;
            for (int e = 1; e < 8; e++) if ((m >> e & 1) != 0) SHAPE[n++] = m | e << 9;
        }
    }

    // eval() and signal() work in these; one thread runs a game.
    private static final long[] VN = new long[5], VD = new long[5];
    private static final int[] VO = new int[5], CNT = new int[16], NEED = new int[16];
    private static int pen;

    final int[][] secret = new int[2][N];
    /** Per seat: its secret is in (P_SECRET), or its guess of this turn (P_GUESS). */
    final boolean[] ready = new boolean[2];
    final int[][][] guess = new int[2][TURNS][N], lamp = new int[2][TURNS][N];
    /** Greens lit over all turns, and the turn a seat wrote the other's equation (0 = not). */
    final int[] greens = new int[2], solved = new int[2];
    /** What the person is writing. */
    final int[] entry = new int[N];
    int phase, turn, wait, cur, why, tap, tapAt, scroll;

    // What a bot knows of the other side's equation: the characters a cell may hold (bits), and how few and how many of each there are.
    final int[][] mask = new int[2][N], lo = new int[2][16], hi = new int[2][16];
    // The running searches. A seat's best equation so far, how much it breaks (0 = fits), and whether the search ran out with a miss.
    final boolean[] searching = new boolean[2], fell = new boolean[2];
    final int[][] best = new int[2][N];
    final int[] bestV = new int[2], bestKinds = new int[2], tries = new int[2], found = new int[2], firstAt = new int[2];
    // One search's preparation (prep): per cell the digits and signs it may hold, and the shapes that fit, each as often as it weighs.
    int prepped, nsl, kinds;
    final int[] cand = new int[N], em = new int[N], nd = new int[N], no = new int[N], dl = new int[N * 10], ol = new int[N * 5];
    final int[] sl = new int[71 * 4];

    int id() {
        return 12;
    }

    String name() {
        return "수식 신호등";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(GOOD);
        g.fillRect(cx - 11, cy - 4, 7, 8);
        g.setColor(WARN);
        g.fillArc(cx - 3, cy - 4, 8, 8, 0, 360);
        g.setColor(BAD);
        g.fillRect(cx + 6, cy + 2, 6, 2);
        g.setColor(Arcade.TEXT);
        g.drawRect(cx - 11, cy + 7, 22, 1);
    }

    void begin() {
        phase = P_SECRET;
        turn = wait = cur = why = tap = tapAt = scroll = nsl = kinds = 0;
        prepped = -1;
        for (int s = 0; s < 2; s++) {
            ready[s] = searching[s] = fell[s] = false;
            greens[s] = solved[s] = tries[s] = found[s] = firstAt[s] = bestV[s] = bestKinds[s] = 0;
            for (int i = 0; i < N; i++) {
                secret[s][i] = best[s][i] = 0;
                mask[s][i] = 0xFFFF;
            }
            for (int c = 0; c < 16; c++) {
                lo[s][c] = 0;
                hi[s][c] = N;
            }
            for (int t = 0; t < TURNS; t++) {
                for (int i = 0; i < N; i++) {
                    guess[s][t][i] = BLANK;
                    lamp[s][t][i] = RED;
                }
            }
            if (bot[s] >= 0) search(s);
        }
        for (int i = 0; i < N; i++) {
            entry[i] = BLANK;
            cand[i] = 0;
        }
        if (bot[0] >= 0) busy = true;
        else clock(SECRET_T);
    }

    // ---- the rules ----
    /**
     * The value of cells from..to-1 (digits and signs in turn) into VN[0] / VD[0], in lowest terms.
     * Returns 0, or what went wrong as an index into WHY.
     */
    static int eval(int[] e, int from, int to) {
        int m = 0;
        long v = 0;
        for (int i = from; i < to; i++) {
            if (e[i] < ADD) {
                v = v * 10 + e[i];
            } else {
                VN[m] = v;
                VD[m] = 1;
                VO[m++] = e[i];
                v = 0;
            }
        }
        VN[m] = v;
        VD[m++] = 1;
        // Powers first, from the right: 2^3^2 is 2^9.
        for (int i = m - 2; i >= 0; i--) {
            if (VO[i] != POW) continue;
            long b = VN[i], x = VN[i + 1], r = 1;
            if (b == 0 && x == 0) return 9;
            if (b < 2) r = x == 0 ? 1 : b;
            else for (; x > 0; x--) if ((r *= b) > LIMIT) return 7;
            VN[i] = r;
            cut(i + 1, m--);
        }
        for (int i = 0; i < m - 1;) {
            if (VO[i] != MUL && VO[i] != DIV) {
                i++;
                continue;
            }
            if (VO[i] == DIV && VN[i + 1] == 0) return 6;
            boolean mul = VO[i] == MUL;
            if (!lowest(i, VN[i] * (mul ? VN[i + 1] : VD[i + 1]), VD[i] * (mul ? VD[i + 1] : VN[i + 1]))) return 7;
            cut(i + 1, m--);
        }
        while (m > 1) {
            long b = VN[1] * VD[0];
            if (!lowest(0, VN[0] * VD[1] + (VO[0] == ADD ? b : -b), VD[0] * VD[1])) return 7;
            cut(1, m--);
        }
        return 0;
    }

    /** Number i becomes n / d in lowest terms; false if that is too big to go on with. */
    private static boolean lowest(int i, long n, long d) {
        long a = Math.abs(n), b = d, t;
        while (b != 0) {
            t = a % b;
            a = b;
            b = t;
        }
        VN[i] = n / a;
        VD[i] = d / a;
        return Math.abs(VN[i]) <= LIMIT && VD[i] <= LIMIT;
    }

    /** Drops number i of m and the sign before it. */
    private static void cut(int i, int m) {
        for (int j = i; j < m - 1; j++) {
            VN[j] = VN[j + 1];
            VD[j] = VD[j + 1];
            VO[j - 1] = VO[j];
        }
    }

    /** 0 if the nine cells are an equation the rules allow, else which rule they break (an index into WHY). */
    static int check(int[] e) {
        int eq = -1, n = 0;
        for (int i = 0; i < N; i++) {
            if (e[i] < 0) return 1;
            if (e[i] == EQ) {
                eq = i;
                n++;
            }
        }
        if (n != 1) return 2;
        if (e[0] >= ADD || e[N - 1] >= ADD) return 3;
        for (int i = 1; i < N; i++) if (e[i] >= ADD && e[i - 1] >= ADD) return 4;
        for (int i = 0; i < N - 1; i++) if (e[i] == 0 && e[i + 1] < ADD && (i == 0 || e[i - 1] >= ADD)) return 5;
        int bad = eval(e, 0, eq);
        if (bad != 0) return bad;
        long ln = VN[0], ld = VD[0];
        bad = eval(e, eq + 1, N);
        if (bad != 0) return bad;
        return ln == VN[0] && ld == VD[0] ? 0 : 8;
    }

    /**
     * The lamps guess g lights against secret s. Greens first; then, from the left, a character
     * that stands elsewhere is yellow as often as the secret still has it, and red after that.
     */
    static void signal(int[] s, int[] g, int[] out) {
        for (int c = 0; c < 16; c++) CNT[c] = 0;
        for (int i = 0; i < N; i++) {
            if (g[i] == s[i]) {
                out[i] = GREEN;
            } else {
                out[i] = RED;
                CNT[s[i]]++;
            }
        }
        for (int i = 0; i < N; i++) if (out[i] != GREEN && g[i] >= 0 && CNT[g[i]]-- > 0) out[i] = YELLOW;
    }

    // ---- the round ----
    /** Every entry of this phase is in, or a search still has to end first. */
    private void settle() {
        if (searching[0] || searching[1]) busy = true;
        else advance();
    }

    private void advance() {
        if (phase == P_SECRET) startTurn();
        else reveal();
    }

    private void startTurn() {
        turn++;
        phase = P_GUESS;
        for (int s = 0; s < 2; s++) {
            ready[s] = false;
            if (bot[s] >= 0) search(s);
        }
        if (bot[0] >= 0) {
            busy = true;
            return;
        }
        // The person goes on from the last guess: what stays need not be written again.
        for (int i = 0; i < N; i++) entry[i] = turn > 1 ? guess[0][turn - 2][i] : BLANK;
        cur = why = tap = scroll = 0;
        clock(GUESS_T);
    }

    /** The person's guess goes in as written; a cell left empty will be red. */
    private void lock() {
        System.arraycopy(entry, 0, guess[0][turn - 1], 0, N);
        ready[0] = true;
        time = full = 0;
        sound(Sound.MOVE);
        settle();
    }

    /** Both guesses are in: they are shown, the lamps still dark. */
    private void reveal() {
        for (int s = 0; s < 2; s++) signal(secret[1 - s], guess[s][turn - 1], lamp[s][turn - 1]);
        phase = P_HIDE;
        wait = HIDE_T;
        time = full = 0;
    }

    /** The lamps come on, and each bot notes what its own say. */
    private void light() {
        for (int s = 0; s < 2; s++) {
            int[] g = guess[s][turn - 1], l = lamp[s][turn - 1];
            int n = 0, reds = 0;
            for (int i = 0; i < N; i++) if (l[i] == GREEN) n++;
            greens[s] += n;
            if (n == N) solved[s] = turn;
            if (bot[s] < 0) continue;
            for (int c = 0; c < 16; c++) CNT[c] = 0;
            for (int i = 0; i < N; i++) {
                if (l[i] == RED) reds |= 1 << g[i];
                else CNT[g[i]]++;
                if (l[i] == GREEN) mask[s][i] = 1 << g[i];
                else mask[s][i] &= ~(1 << g[i]);
            }
            for (int c = 0; c < 16; c++) {
                if (CNT[c] > lo[s][c]) lo[s][c] = CNT[c];
                if ((reds >> c & 1) != 0) hi[s][c] = CNT[c];
            }
        }
        phase = P_SHOW;
        wait = SHOW_T;
        sound(solved[0] > 0 ? Sound.GOOD : solved[1] > 0 ? Sound.BAD : Sound.TOGGLE);
        if (solved[0] > 0) buzz(40);
    }

    private void put(int v) {
        entry[cur] = v;
        if (cur < N - 1) cur++;
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || ready[0] || searching[0] || phase != P_SECRET && phase != P_GUESS) return;
        if (code >= '0' && code <= '9') {
            put(code - '0');
            tap = 0;
        } else if (code == '*' || code == '#') {
            // Pressed again, the key changes the sign it has just written: + - x / for *, = ^ for #.
            if (tap == code) {
                entry[tapAt] = code == '*' ? ADD + (entry[tapAt] - ADD + 1) % 4 : EQ + POW - entry[tapAt];
            } else {
                tapAt = cur;
                put(code == '*' ? ADD : EQ);
                tap = code;
            }
        } else if (act == LEFT || act == RIGHT) {
            cur = (cur + (act == LEFT ? N - 1 : 1)) % N;
            tap = 0;
        } else if (act == UP || act == DOWN) {
            // the guesses that have scrolled off
            scroll = Math.max(0, Math.min(scroll + (act == UP ? 1 : -1), turn - 1 - ROWS));
            return;
        } else if (act == FIRE || act == SOFT) {
            tap = 0;
            why = phase == P_SECRET ? check(entry) : 0; // a guess need not be true, only full
            for (int i = 0; i < N; i++) if (entry[i] < 0) why = 1;
            if (why != 0) {
                sound(Sound.BAD);
            } else if (phase == P_GUESS) {
                lock();
            } else {
                System.arraycopy(entry, 0, secret[0], 0, N);
                ready[0] = true;
                time = full = 0;
                sound(Sound.GOOD);
                settle();
            }
            return;
        }
        why = 0;
    }

    String soft() {
        return bot[0] < 0 && !ready[0] && !searching[0] && (phase == P_SECRET || phase == P_GUESS) ? "제출" : null;
    }

    void tick() {
        if (phase == P_SECRET || phase == P_GUESS) {
            // One try a tick: the bot uses the person's writing time, and a person out of time is given a secret the same way.
            if (searching[0]) step(0);
            else if (searching[1]) step(1);
            if (phase == P_SECRET && ready[0] && ready[1]) {
                startTurn();
            } else if (!ready[0] && !searching[0] && timeUp()) {
                if (phase == P_GUESS) lock();
                else search(0);
            }
        } else if (phase == P_HIDE) {
            if (--wait == 0) light();
        } else if (phase == P_SHOW) {
            if (--wait > 0) return;
            if (solved[0] > 0 || solved[1] > 0 || turn == TURNS) {
                phase = P_OPEN; // both secrets are shown before the result card
                wait = OPEN_T;
            } else {
                startTurn();
            }
        } else if (--wait == 0) {
            over = true;
        }
    }

    // ---- the bots ----
    /** Seat s starts looking for an equation: its secret, or a guess that fits what it knows. */
    private void search(int s) {
        searching[s] = true;
        fell[s] = false;
        tries[s] = found[s] = firstAt[s] = bestKinds[s] = 0;
        bestV[s] = FALSE + 1;
        prepped = -1;
    }

    boolean think() {
        for (int s = 0; s < 2; s++) {
            if (!searching[s]) continue;
            step(s);
            return false;
        }
        busy = false;
        advance();
        return !busy;
    }

    /** One slice of seat s's search: the preparation, or one try. The search ends with ready[s]. */
    private void step(int s) {
        boolean open = phase == P_SECRET, hard = !open && bot[s] == HARD;
        if (prepped != s) {
            prep(s, open);
            prepped = s;
            return;
        }
        int v = attempt(s, !open && bot[s] == HARD);
        tries[s]++;
        if (v < bestV[s] || hard && v == 0 && kinds > bestKinds[s]) {
            System.arraycopy(cand, 0, best[s], 0, N);
            bestV[s] = v;
            bestKinds[s] = kinds;
        }
        if (v == 0 && found[s]++ == 0) firstAt[s] = tries[s];
        boolean has = found[s] > 0 && (!hard || found[s] >= KEEP || tries[s] >= firstAt[s] + EXTRA);
        if (!has && tries[s] < (open ? CAP_SECRET : CAP[bot[s]])) return;
        // Nothing fits: the nearest miss goes in (a guess need not even be true). A secret has to be true: the spare one.
        if (open && found[s] == 0) System.arraycopy(SPARE, 0, best[s], 0, N);
        fell[s] = found[s] == 0;
        System.arraycopy(best[s], 0, open ? secret[s] : guess[s][turn - 1], 0, N);
        searching[s] = false;
        ready[s] = true;
    }

    /** What each cell may hold for seat s's search (anything for a secret), and the shapes that leaves. */
    void prep(int s, boolean open) {
        int dead = 0, canD = 0, canO = 0, canE = 0;
        boolean full = !open && bot[s] == HARD;
        // A character known to be absent is struck from every cell (쉬움 does not even keep that).
        if (!open && bot[s] != EASY) for (int c = 0; c < 16; c++) if (hi[s][c] == 0) dead |= 1 << c;
        for (int i = 0; i < N; i++) {
            int m = open ? 0xFFFF : mask[s][i] & ~dead;
            em[i] = m;
            nd[i] = no[i] = 0;
            for (int d = 0; d < ADD; d++) if ((m >> d & 1) != 0) dl[i * 10 + nd[i]++] = d;
            for (int c = ADD; c <= POW; c++) if (c != EQ && (m >> c & 1) != 0) ol[i * 5 + no[i]++] = c;
            if (nd[i] > 0) canD |= 1 << i;
            if (no[i] > 0) canO |= 1 << i;
            if ((m >> EQ & 1) != 0) canE |= 1 << i;
        }
        // How many signs (the "=" apart) the equation has at least and at most, going by the counts.
        int least = 0, most = 0;
        for (int c = ADD; c <= POW; c++) {
            if (c == EQ) continue;
            least += full ? lo[s][c] : 0;
            most += full ? hi[s][c] : N;
        }
        nsl = 0;
        // The shapes worth trying; if the cells allow none of those, any shape they allow. A secret takes only the common ones.
        for (int from = open ? 4 : 1; nsl == 0 && from >= 0; from -= open ? 4 : 1) {
            for (int k = 0; k < SHAPE.length; k++) {
                int sh = SHAPE[k], signs = sh & 0x1FF, e = sh >> 9, w = WEIGHT.charAt(k) - '0', n = -1;
                if (w < from || (~signs & 0x1FF & ~canD) != 0 || (canE >> e & 1) == 0 || (signs & ~(1 << e) & ~canO) != 0) continue;
                for (int m = signs; m != 0; m &= m - 1) n++;
                if (n < least || n > most) continue;
                for (int j = Math.max(w, 1); j > 0; j--) sl[nsl++] = sh;
            }
        }
    }

    /**
     * One of the n characters from list[off]: more often than not one the equation is known to
     * have and the filling does not have yet.
     */
    private int pick(int[] list, int off, int n) {
        int k = 0, at = off;
        if (n > 1) {
            for (int j = off; j < off + n; j++) if (NEED[list[j]] > 0) k++;
            if (k > 0 && k < n && rnd.nextInt(3) > 0) {
                k = rnd.nextInt(k);
                while (NEED[list[at]] <= 0 || k-- > 0) at++;
            } else {
                at += rnd.nextInt(n);
            }
        }
        NEED[list[at]]--;
        return list[at];
    }

    private static boolean plain(int sign) {
        return sign == ADD || sign == SUB || sign == EQ;
    }

    /**
     * One try at an equation for the prepared search, left in cand: 0 it is true and fits what
     * seat s knows, n it is true and breaks n things, FALSE it is no equation. kinds = how many
     * different characters it has.
     */
    int attempt(int s, boolean counts) {
        if (nsl == 0) return FALSE;
        int sh = sl[rnd.nextInt(nsl)], eq = sh >> 9, slot = 0, slotEnd = 0, alone = 0, b, most = -1, openAt = 0;
        int[] c = cand;
        for (int ch = 0; ch < 16; ch++) NEED[ch] = counts ? lo[s][ch] : 0;
        for (int i = 1; i < N - 1; i++) if ((sh >> i & 1) != 0) c[i] = i == eq ? EQ : pick(ol, i * 5, no[i]);
        // A number between + and - (or a side's end) can be solved for: one of those is left open, the others are filled.
        for (int a = 0; a < N; a = b + 1) {
            for (b = a; b < N && (sh >> b & 1) == 0; b++) {}
            if ((a == 0 || plain(c[a - 1])) && (b == N || plain(c[b]))) {
                int free = 0;
                for (int i = a; i < b; i++) if (nd[i] != 1) free++;
                if (free > most || free == most && rnd.nextInt(2) == 0) { most = free; openAt = alone; }
                alone++;
            }
        }
        int open = alone == 0 ? -1 : openAt;
        for (int a = 0; a < N; a = b + 1) {
            for (b = a; b < N && (sh >> b & 1) == 0; b++) {}
            if ((a == 0 || plain(c[a - 1])) && (b == N || plain(c[b])) && open-- == 0) {
                slot = a;
                slotEnd = b;
                for (int i = a; i < b; i++) c[i] = 0;
                continue;
            }
            for (int i = a; i < b; i++) {
                int z = i == a && b - a > 1 && dl[i * 10] == 0 ? 1 : 0, n = nd[i] - z; // no 0 in front of a longer number
                if (n <= 0) return FALSE;
                c[i] = pick(dl, i * 10 + z, n);
            }
        }
        if (eval(c, 0, eq) != 0) return FALSE;
        long ln = VN[0], ld = VD[0];
        if (eval(c, eq + 1, N) != 0) return FALSE;
        if (slotEnd == 0) {
            if (ln != VN[0] || ld != VD[0]) return FALSE;
        } else {
            // With 0 in the open number its side is worth v, with x there v + x (or v - x): x is what the other side has more.
            long n = VN[0] * ld - ln * VD[0], d = VD[0] * ld;
            if ((slot > eq) != (slot > 0 && c[slot - 1] == SUB)) n = -n;
            if (n < 0 || n % d != 0) return FALSE;
            long x = n / d;
            for (int i = slotEnd - 1; i >= slot; i--) {
                c[i] = (int) (x % 10);
                x /= 10;
            }
            if (x != 0 || slotEnd - slot > 1 && c[slot] == 0) return FALSE;
        }
        int v = 0;
        for (int i = slot; i < slotEnd; i++) if ((em[i] >> c[i] & 1) == 0) v++;
        for (int ch = 0; ch < 16; ch++) CNT[ch] = 0;
        for (int i = 0; i < N; i++) CNT[c[i]]++;
        kinds = 0;
        for (int ch = 0; ch < 16; ch++) {
            int n = CNT[ch];
            if (n > 0) kinds++;
            if (counts) v += n < lo[s][ch] ? lo[s][ch] - n : n > hi[s][ch] ? n - hi[s][ch] : 0;
        }
        return v;
    }

    // ---- result ----
    String round() {
        return phase == P_SECRET ? null : turn + "/" + TURNS;
    }

    int place(int seat) {
        int o = 1 - seat;
        if (solved[seat] > 0 || solved[o] > 0) return solved[seat] > 0 ? 1 : 2;
        return greens[seat] >= greens[o] ? 1 : 2;
    }

    String note(int seat) {
        return solved[seat] > 0 ? solved[seat] + "차례에 맞혔어요" : "초록 " + greens[seat] + "개";
    }

    int score() {
        return solved[0] > 0 ? TURNS + 1 - solved[0] : 0;
    }

    String scoreText(int v) {
        return v > 0 ? (TURNS + 1 - v) + "차례에 맞혔어요" : "아직 못 맞혔어요";
    }

    // ---- painting ----
    static final int ROWS = 6, X0 = 54, PITCH = 20, CELL = 19;
    private static final String[] NUM = {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12"};
    private static final int[] EXAMPLE = {1, 2, ADD, 3, MUL, 4, EQ, 2, 4}, ART = {7, ADD, 1, ADD, 7, SUB, 9, EQ, 6},
        ART_LAMPS = {RED, RED, RED, GREEN, GREEN, GREEN, YELLOW, GREEN, YELLOW};

    /** setColor only when the colour changes: a frame is mostly calls into the host. */
    private static void ink(Graphics g, int color) {
        if (pen != color) g.setColor(pen = color);
    }

    /** One character in the cell at x. The six signs are drawn: the host font may not have them all. */
    private void glyph(Graphics g, int ch, int x, int y) {
        int cx = x + CELL / 2, cy = y + lineH / 2;
        if (ch < 0) {
            g.fillRect(x + 4, y + lineH - 2, 11, 1);
        } else if (ch < ADD) {
            g.drawString(NUM[ch], cx, y, TC);
        } else if (ch == MUL) {
            for (int i = 0; i < 2; i++) {
                g.drawLine(cx - 3 + i, cy - 3, cx + 3 + i, cy + 3);
                g.drawLine(cx - 3 + i, cy + 3, cx + 3 + i, cy - 3);
            }
        } else if (ch == POW) {
            for (int i = 0; i < 2; i++) {
                g.drawLine(cx - 4, cy + i, cx, cy - 4 + i);
                g.drawLine(cx, cy - 4 + i, cx + 4, cy + i);
            }
        } else if (ch == EQ) {
            g.fillRect(cx - 4, cy - 3, 9, 2);
            g.fillRect(cx - 4, cy + 1, 9, 2);
        } else {
            g.fillRect(cx - 4, cy - 1, 9, 2);
            if (ch == ADD) g.fillRect(cx - 1, cy - 4, 2, 9);
            if (ch == DIV) {
                g.fillRect(cx - 1, cy - 5, 2, 2);
                g.fillRect(cx - 1, cy + 3, 2, 2);
            }
        }
    }

    /**
     * Nine cells at y. Without lamps the characters stand plain in {@code color}. With lamps: a green
     * square, a yellow disc, or the character itself in red (three shapes, not only three colours);
     * covered = the lamps are still dark, every cell a grey square.
     */
    private void row(Graphics g, int[] c, int[] lamps, boolean covered, int x0, int y, int color) {
        int h = lineH + 4;
        for (int i = 0; i < N; i++) {
            int x = x0 + i * PITCH, l = lamps == null ? -1 : covered ? 3 : lamps[i];
            if (l == 3) {
                ink(g, 0xC9CED6);
                g.fillRect(x, y, CELL, h);
                ink(g, Arcade.TEXT);
            } else if (l == GREEN) {
                ink(g, GOOD);
                g.fillRect(x, y, CELL, h);
                ink(g, Arcade.WHITE);
            } else if (l == YELLOW) {
                ink(g, WARN);
                g.fillArc(x, y, CELL, h, 0, 360);
                ink(g, Arcade.TEXT);
            } else {
                ink(g, l == RED ? BAD : color);
            }
            glyph(g, c[i], x, y + 2);
        }
    }

    private void label(Graphics g, String s, int y) {
        ink(g, Arcade.SUB);
        g.drawString(s, 4, y + 2, TL);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        pen = -1;
        int me = 0, op = 1, rh = lineH + 6, y = top + 2, ey = bottom - 2 * lineH - 20;
        boolean writing = phase == P_SECRET || phase == P_GUESS;
        if (phase == P_SECRET) {
            ink(g, Arcade.TEXT);
            Arcade.bold(g, ready[me] ? "상대를 기다려요" : "비밀 수식을 만들어요", w / 2, y + 14, TC);
            ink(g, Arcade.SUB);
            g.drawString("아홉 칸을 다 채운 참인 식이에요", w / 2, y + lineH + 22, TC);
            label(g, "보기", y + 2 * lineH + 36);
            row(g, EXAMPLE, null, false, X0, y + 2 * lineH + 36, Arcade.SUB);
        } else {
            // How many turns have their guesses on the table: this one's only once both are in.
            int shown = phase == P_GUESS ? turn - 1 : turn, last = shown - 1 - (phase == P_GUESS ? scroll : 0);
            label(g, "내 수식", y);
            row(g, secret[me], null, false, X0, y, Arcade.SUB);
            y += rh;
            label(g, seat(op), y);
            if (shown > 0) row(g, guess[op][shown - 1], lamp[op][shown - 1], phase == P_HIDE, X0, y, Arcade.TEXT);
            y += rh + 6;
            ink(g, Arcade.SURFACE2);
            g.fillRect(4, y - 4, w - 8, 1);
            for (int t = Math.max(0, last - ROWS + 1); t <= last; t++, y += rh) {
                label(g, NUM[t + 1], y);
                row(g, guess[me][t], lamp[me][t], phase == P_HIDE && t == turn - 1, X0, y, Arcade.TEXT);
            }
        }
        if (writing && bot[me] < 0 || phase == P_OPEN) {
            ink(g, Arcade.WHITE);
            g.fillRoundRect(X0 - 4, ey - 4, N * PITCH + 7, lineH + 12, 8, 8);
            label(g, phase == P_OPEN ? seat(op) : phase == P_SECRET ? "내 수식" : "추측", ey);
            row(g, phase == P_OPEN ? secret[op] : !ready[me] ? entry : phase == P_SECRET ? secret[me] : guess[me][turn - 1], null, false, X0, ey,
                Arcade.TEXT);
            if (writing && !ready[me] && !searching[me]) {
                ink(g, Arcade.ACCENT);
                frame(g, X0 + cur * PITCH - 2, ey - 2, CELL + 4, lineH + 8, 2);
            }
        }
        String s = null;
        int color = Arcade.SUB;
        if (searching[me]) {
            s = "시간이 다 돼서 대신 만들어요";
        } else if (writing && !ready[me]) {
            s = why > 0 ? WHY[why] : phase == P_SECRET ? "* 셈 기호, # 같다와 제곱" : scroll > 0 ? "지난 추측을 보고 있어요" : "숫자키로 쓰고 왼쪽 키로 내요";
            if (why > 0) color = BAD;
        } else if (phase == P_GUESS) {
            s = who(op) + " 쓰고 있어요";
        } else if (phase == P_HIDE) {
            s = "신호등이 켜져요";
        } else if (phase == P_SHOW) {
            int a = 0, b = 0;
            for (int i = 0; i < N; i++) {
                if (lamp[me][turn - 1][i] == GREEN) a++;
                if (lamp[op][turn - 1][i] == GREEN) b++;
            }
            s = "초록 나 " + a + "개, " + seat(op) + " " + b + "개";
            color = Arcade.TEXT;
        } else if (phase == P_OPEN) {
            s = solved[me] > 0 ? (solved[op] > 0 ? "둘 다 맞혔어요" : "내가 맞혔어요") : solved[op] > 0 ? who(op) + " 맞혔어요" : "열두 차례가 끝났어요";
            color = solved[me] > 0 ? GOOD : Arcade.TEXT;
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "서로 비밀 수식을 만들고", "상대 수식을 먼저 맞히면 이겨요", "추측을 내면 칸마다", "신호등이 켜져요", "열두 차례 안에 맞혀요"},
            {"신호등", "초록 네모는 자리까지 맞아요", "노랑 동그라미는", "다른 자리에 있어요", "빨강 글자는 수식에 없어요", "같은 글자는 있는 만큼만 켜져요"},
            {"수식 만들기", "아홉 칸을 다 채워요", "양쪽 값이 같아야 해요", "같다 기호는 하나만 써요", "양 끝은 숫자예요", "기호를 이어 쓸 수 없어요", "수는 0 으로 시작할 수 없어요"},
            {"셈하는 순서", "제곱을 먼저 해요", "다음에 곱하기와 나누기,", "마지막에 더하기와 빼기예요", "나눠서 분수가 돼도 괜찮아요", "0 으로는 나눌 수 없어요"},
            {"승패", "먼저 맞힌 쪽이 이겨요", "같은 차례에 맞히면 비겨요", "열두 차례가 지나면", "초록을 더 많이 켠 쪽이 이겨요", "추측은 참이 아니어도 돼요"},
            {"키와 시간", "숫자키로 숫자를 써요", "* 은 더하기 빼기 곱하기 나누기", "# 은 같다와 제곱이에요", "방향키 좌우로 칸을 옮기고", "위아래로 지난 추측을 봐요", "왼쪽 키나 확인 키로 내요", "수식 90초, 추측 30초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        pen = -1;
        row(g, ART, ART_LAMPS, false, cx - (N * PITCH - 1) / 2, y + 2, Arcade.TEXT);
        return lineH + 8;
    }
}
