/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 수식 쌓기 (G15), the person and two bots. Six blocks with two faces: one face is a plain
 * number, the other an operator with a number, and both are known (the face turned away is
 * drawn small). They stand in three towers, two blocks each to begin with. A round asks for a
 * number and a height (2~4 floors): one tower must be exactly that high and read, from the top
 * down, to that number, the top block on its plain face and every block under it on its
 * operator face. Times and divided-by go before plus and minus; the reading is exact (7 ÷ 2 × 2
 * is 7), and only a whole number is a reading.
 *
 * One move lifts the top few blocks of a tower onto another tower in the same order, or turns
 * one block over where it stands. Nobody moves at once: anyone may declare «N수», the others
 * then have 15 seconds to call a smaller N once each, and the lowest caller must have the tower
 * standing after exactly N moves (a move to spare is spent turning over a block that is not in
 * it). The first to declare gets +1 or −1, one who called lower +2 or −2. The towers stay as a
 * try leaves them. Seven points ends the game, and so do three rounds running without a
 * declaration, or the tenth round.
 *
 * A problem is searched from the towers as they stand, a slice per think(). Turning a block
 * over and lifting do not get in each other's way, so the fewest moves to a tower is the
 * fewest lifts that stack it plus the faces then wrong: only lifts are searched (LIFTS deep,
 * every arrangement once whichever tower stands where). Every count it keeps (LIFTS + 1 at
 * most) is then the fewest there is, and nothing within LIFTS moves is missed. That is 2 lifts
 * and problems of up to 3 moves on 쉬움, 3 lifts and up to 4 moves on 보통 and 어려움 (어려움 asks
 * the longer ones more often).
 *
 * The bots know the fewest moves, less surely by level: each draws what it believes (right,
 * one too many, one too few, or nothing) and when it speaks. A bot calls lower when it believes
 * in fewer than was declared; 어려움 then counts again and is right, 쉬움 only does so half the
 * time. A bot's try plays the way out a move every 0.7 s: cut short when it called too low
 * (and so fails), padded with turns of an outside block when it called too high.
 *
 * Not as planned: a problem takes 4 moves at most (the plan: 5) for the engine's speed, as a
 * fourth lift makes the search four times as long (LIFTS is the knob). A cap of ten rounds
 * bounds the game. `0` in the calling window says «not lower», so the window need not run
 * out, and `#` does what 5 does.
 */

import javax.microedition.lcdui.Graphics;

final class FormulaTower extends Game {
    static final int P = 3, BLOCKS = 6, GOAL = 7, IDLE = 3, ROUNDS = 10, TARGETS = 100;
    static final int PLUS = 0, MINUS = 1, TIMES = 2, OVER = 3, NONE = Integer.MIN_VALUE;
    static final int P_MAKE = 0, P_ASK = 1, P_CUT = 2, P_TRY = 3, P_REST = 4, P_END = 5;
    static final int ASK_T = 400, CUT_T = 150, MOVE_T = 200, STEP_T = 7, REST_T = 25;
    /** Per level: how many lifts deep a problem is searched (problems take up to one move more: a turn). */
    static final int[] LIFTS = {2, 3, 3};
    /** Per level: how likely a problem of 1, 2, .. 5 moves is, when there is one. */
    static final int[][] WEIGHT = {{0, 3, 4, 1, 0, 0}, {0, 1, 3, 3, 1, 0}, {0, 0, 1, 3, 4, 0}};
    /** Per level, in a hundred: a bot believes the right count, one too many, one too few (the rest: it sees none). */
    static final int[] SURE = {55, 75, 92}, MORE = {15, 12, 5}, LESS = {15, 8, 2};
    /** Per level: a bot speaks at a tick drawn from [from, from + span), later by 10 for each move it believes in. */
    static final int[] FROM = {80, 40, 20}, SPAN = {120, 70, 40};
    static final int[] DEAL = {PLUS, PLUS, MINUS, TIMES, TIMES, OVER};
    static final int MAXN = 2048, HASH = 4096;
    private static final short[] ZERO = new short[HASH];
    private static final int[] MASK = {0, 0xF, 0xFF, 0xFFF, 0xFFFF, 0xFFFFF, 0xFFFFFF};
    static final int BW = 72, BH = 26;

    /** The blocks: the plain face's number, and the other face's operator and number. */
    final int[] plain = new int[BLOCKS], op = new int[BLOCKS], num = new int[BLOCKS];
    /** The towers, a block in four bits from the bottom up: its number, and 8 when the operator face shows. */
    final int[] tw = new int[3], ht = new int[3];
    final int[] points = new int[P];
    int phase, rounds, idle, target, floors, need, goal, lifts, wait, elapsed;
    /** The towers moved since the last search. */
    boolean dirty, won;
    /** Per bot: the count it believes in (0 = none), when it declares, when it answers a declaration, and a coin for 쉬움. */
    final int[] bel = new int[P], at = new int[P], cutAt = new int[P], coin = new int[P];
    /** The declaration: who was first, who is lowest with what, and who has had a say in the window. */
    int first, low, lowN, cutT;
    final boolean[] cut = new boolean[P];
    /** The try: whose, of how many moves, how many made; a bot's way and where it is on it. */
    int tryer, tryN, moves, rlen, rpos, hot;
    final int[] route = new int[16];
    /** The person: the count typed, the tower and how many blocks from its top, and the tower blocks are lifted from (-1 = none). */
    int typed, ct, ck, hold, holdK;
    private String said;

    // The search: arrangements by lifts alone, breadth first. dist is the fewest moves to a (floors, number), plus one.
    private final int[] nkey = new int[MAXN], sc = new int[3], sh = new int[3], count = new int[BLOCKS + 2];
    private final short[] npar = new short[MAXN], slot = new short[HASH], via = new short[3 * TARGETS];
    private final byte[] ndep = new byte[MAXN], dist = new byte[3 * TARGETS];
    int nn, head, step;
    /** The bot job that is open: a problem to make, or a bot's way to lay out before its try. */
    private boolean planning;

    int id() {
        return 15;
    }

    int tags() {
        return tags(CALC, 0, BUNDLE1);
    }

    String name() {
        return "수식 쌓기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int i = 0; i < 3; i++) {
            g.setColor(Ui.PAPER_DIM);
            g.fillRoundRect(cx - 9, cy - 10 + i * 7, 18, 6, 3, 3);
            g.setColor(i == 0 ? Ui.PAPER : Ui.BLOCK_TOP);
            g.fillRect(cx - 8, cy - 9 + i * 7, 16, 4);
        }
        mark(g, PLUS, cx - 4, cy - 6, Ui.INK);
    }

    void begin() {
        System.arraycopy(DEAL, 0, op, 0, BLOCKS);
        for (int i = BLOCKS - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = op[i];
            op[i] = op[j];
            op[j] = t;
        }
        for (int i = 0; i < BLOCKS; i++) {
            plain[i] = 1 + rnd.nextInt(9);
            num[i] = op[i] == TIMES ? 2 + rnd.nextInt(4) : op[i] == OVER ? 2 + rnd.nextInt(2) : 1 + rnd.nextInt(9);
        }
        // Every tower reads as a formula to begin with: an operator face under a plain one.
        for (int t = 0; t < 3; t++) {
            tw[t] = 2 * t | 8 | 2 * t + 1 << 4;
            ht[t] = 2;
        }
        for (int s = 0; s < P; s++) points[s] = bel[s] = at[s] = cutAt[s] = coin[s] = 0;
        planning = false;
        rounds = idle = typed = moves = tryN = rlen = rpos = lowN = cutT = elapsed = wait = 0;
        first = low = tryer = hot = hold = -1;
        ct = holdK = 0;
        ck = 1;
        won = false;
        lifts = LIFTS[level()];
        dirty = true;
        make();
    }

    private void make() {
        phase = P_MAKE;
        step = 0;
        planning = false;
        time = full = 0;
        said = null;
        busy = true;
    }

    // ---- the rules ----
    /**
     * What a tower of h blocks reads to from the top down: the top block's plain number, then
     * each block under it as its operator and number, times and divided-by before plus and
     * minus. NONE when that is not a whole number. Which faces show is not looked at (flips()).
     */
    int value(int code, int h) {
        int an = 0, ad = 1, sg = 1, tn = plain[code >> 4 * (h - 1) & 7], td = 1; // the sum so far an/ad, and the running product tn/td
        for (int i = h - 2; i >= 0; i--) {
            int b = code >> 4 * i & 7, o = op[b], n = num[b];
            if (o == TIMES) tn *= n;
            else if (o == OVER) td *= n;
            else { an = an * td + sg * tn * ad; ad *= td; sg = o == PLUS ? 1 : -1; tn = n; td = 1; }
        }
        an = an * td + sg * tn * ad;
        ad *= td;
        return an % ad == 0 ? an / ad : NONE;
    }

    /** How many of a tower's h blocks show the wrong face: the top one must be plain, the others operators. */
    static int flips(int code, int h) {
        int f = code >> 4 * h - 1 & 1;
        for (int i = 0; i < h - 1; i++) f += 1 - (code >> 4 * i + 3 & 1);
        return f;
    }

    /** A tower of the asked height stands with the right faces and reads to the target. */
    boolean standing() {
        for (int t = 0; t < 3; t++) if (ht[t] == floors && flips(tw[t], floors) == 0 && value(tw[t], floors) == target) return true;
        return false;
    }

    /** A move: the top k blocks of tower a go onto tower b in the same order. */
    boolean lift(int a, int b, int k) {
        if (a == b || k < 1 || k > ht[a]) return false;
        int rest = ht[a] - k;
        tw[b] |= tw[a] >> 4 * rest << 4 * ht[b];
        tw[a] &= MASK[rest];
        ht[a] = rest;
        ht[b] += k;
        return true;
    }

    /** A move: the k-th block from the top of tower t is turned over. */
    boolean flip(int t, int k) {
        if (k < 1 || k > ht[t]) return false;
        tw[t] ^= 8 << 4 * (ht[t] - k);
        return true;
    }

    /** Seat s declares n moves: the first declaration opens the window, in the window it must be lower and a seat's only one. */
    void declare(int s, int n) {
        if (phase == P_ASK && n >= 1) {
            first = s;
            for (int i = 0; i < P; i++) cut[i] = false;
            phase = P_CUT;
            cutT = idle = 0;
            clock(CUT_T);
        } else if (phase != P_CUT || cut[s] || n < 1 || n >= lowN) {
            return;
        }
        cut[s] = true;
        low = s;
        lowN = n;
        typed = 0;
        said = who(s) + " " + n + "수를 불렀어요";
        sound(s == 0 ? Sound.GOOD : Sound.TOGGLE);
    }

    private void startTry() {
        phase = P_TRY;
        tryer = low;
        tryN = lowN;
        moves = rpos = typed = 0;
        hold = hot = -1;
        ct = 0;
        ck = 1;
        time = full = 0;
        if (bot[tryer] >= 0) {
            planning = busy = true;
            wait = 2 * STEP_T;
        } else {
            clock(MOVE_T);
        }
    }

    /** The one trying makes a move, m as in route: a lift (from, onto << 2, how many << 4) or 128 with a flip (tower, which from the top << 2). */
    void move(int m) {
        if (phase != P_TRY) return;
        boolean turned = (m & 128) != 0;
        if (turned ? !flip(m & 3, m >> 2 & 7) : !lift(m & 3, m >> 2 & 3, m >> 4 & 7)) return;
        hot = turned ? m & 3 : m >> 2 & 3;
        said = who(tryer) + (turned ? " 뒤집었어요" : " 옮겼어요");
        dirty = true;
        sound(Sound.MOVE);
        if (++moves < tryN) {
            if (bot[tryer] < 0) clock(MOVE_T);
        } else if (bot[tryer] < 0) {
            judge();
        }
    }

    /** The try is over: it counts when every declared move was made and the tower stands. */
    private void judge() {
        int pts = tryer == first ? 1 : 2;
        won = moves == tryN && standing();
        points[tryer] += won ? pts : -pts;
        said = who(tryer) + (won ? " 해냈어요. " + pts + "점 얻어요" : " 못 했어요. " + pts + "점 잃어요");
        sound(won ? Sound.GOOD : Sound.BAD);
        if (!won && tryer == 0) buzz(100);
        rest();
    }

    private void rest() {
        phase = P_REST;
        wait = REST_T;
        hold = -1;
        time = full = 0;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        boolean go = act == FIRE || code == '#';
        if (phase == P_ASK || phase == P_CUT && !cut[0]) {
            if (go && typed > 0) {
                declare(0, typed);
            } else if (code == '*') {
                typed = 0;
            } else if (code == '0') {
                if (phase == P_CUT) cut[0] = true;
            } else if (code >= '1' && code <= '9') {
                if (phase == P_CUT && code - '0' >= lowN) sound(Sound.BAD);
                else typed = code - '0';
            }
        } else if (phase == P_TRY && tryer == 0) {
            if (act == LEFT || act == RIGHT) {
                ct = (ct + (act == LEFT ? 2 : 1)) % 3;
                if (hold < 0) ck = 1;
            } else if (hold >= 0) {
                if (!go) return;
                int from = hold;
                hold = -1;
                ck = 1;
                if (from != ct) move(from | ct << 2 | holdK << 4);
            } else if (act == UP || act == DOWN) {
                ck = act == UP ? Math.max(1, ck - 1) : Math.max(1, Math.min(ht[ct], ck + 1));
            } else if (code == '*') {
                move(128 | ct | ck << 2);
            } else if (go && ht[ct] > 0) {
                hold = ct;
                holdK = ck;
            }
        }
    }

    void tick() {
        if (phase == P_ASK) {
            elapsed++;
            for (int s = 0; s < P && phase == P_ASK; s++) if (bot[s] >= 0 && bel[s] > 0 && at[s] == elapsed) declare(s, bel[s]);
            if (phase == P_ASK && timeUp()) {
                idle++;
                tryer = -1;
                typed = 0;
                said = "아무도 안 불렀어요. " + need + "수면 돼요";
                rest();
            }
        } else if (phase == P_CUT) {
            cutT++;
            for (int s = 0; s < P; s++) {
                if (bot[s] < 0 || cut[s] || cutT < cutAt[s]) continue;
                // 어려움 counts again when someone else has spoken; 쉬움 lets it go half the time.
                int n = bot[s] == HARD ? need : bel[s];
                if (n > 0 && n < lowN && (bot[s] != EASY || coin[s] == 0)) declare(s, n);
                cut[s] = true;
            }
            boolean all = cut[0] && cut[1] && cut[2] || lowN == 1, up = timeUp();
            if (all || up) startTry();
        } else if (phase == P_TRY) {
            if (bot[tryer] < 0) {
                if (timeUp()) judge();
            } else if (--wait <= 0) {
                if (rpos < rlen) {
                    move(route[rpos++]);
                    wait = STEP_T;
                } else {
                    judge();
                }
            }
        } else if (phase == P_REST) {
            if (--wait > 0) return;
            rounds++;
            if (points[0] >= GOAL || points[1] >= GOAL || points[2] >= GOAL || idle >= IDLE || rounds >= ROUNDS) {
                phase = P_END;
                over = true;
            } else {
                make();
            }
        }
    }

    // ---- the search ----
    /** An arrangement of the three towers as one number, the same whichever tower stands where: the towers from the fullest, then two heights. */
    static int key(int c0, int h0, int c1, int h1, int c2, int h2) {
        int a = c0 | h0 << 24, b = c1 | h1 << 24, c = c2 | h2 << 24, t;
        if (a < b) { t = a; a = b; b = t; }
        if (b < c) { t = b; b = c; c = t; }
        if (a < b) { t = a; a = b; b = t; }
        int ha = a >> 24, hb = b >> 24;
        return a & 0xFFFFFF | (b & 0xFFFFFF) << 4 * ha | (c & 0xFFFFFF) << 4 * (ha + hb) | ha << 24 | hb << 27;
    }

    /** Keeps an arrangement reached from node par at depth dep, unless it was reached before. */
    private boolean add(int key, int par, int dep) {
        int p = key * 0x9E3779B1 >>> 20;
        for (; slot[p] != 0; p = p + 1 & HASH - 1) if (nkey[slot[p] - 1] == key) return false;
        if (nn == MAXN) return false;
        nkey[nn] = key;
        npar[nn] = (short) par;
        ndep[nn] = (byte) dep;
        slot[p] = (short) ++nn;
        return true;
    }

    /** A tower of node n, d lifts away: once its wrong faces are turned it reads to a number, in d + flips moves. */
    private void look(int n, int code, int h, int d) {
        if (h < 2 || h > 4 || (d += flips(code, h)) > lifts + 1) return;
        int v = value(code, h), i = (h - 2) * TARGETS + v;
        if (v < 1 || v >= TARGETS || dist[i] != 0 && dist[i] <= d + 1) return;
        dist[i] = (byte) (d + 1);
        via[i] = (short) n;
    }

    /** Every lift from node n; of a new arrangement only the two towers that changed are read. */
    private void expand(int n) {
        int k = nkey[n], ha = k >> 24 & 7, hb = k >> 27 & 7, d = ndep[n] + 1;
        sh[0] = ha;
        sh[1] = hb;
        sh[2] = BLOCKS - ha - hb;
        sc[0] = k & MASK[ha];
        sc[1] = k >> 4 * ha & MASK[hb];
        sc[2] = k >> 4 * (ha + hb) & MASK[sh[2]];
        for (int a = 0; a < 3; a++) {
            for (int b = 0; b < 3; b++) {
                if (a == b) continue;
                for (int m = 1, o = 3 - a - b; m <= sh[a]; m++) {
                    int rest = sh[a] - m, ca = sc[a] & MASK[rest], cb = sc[b] | sc[a] >> 4 * rest << 4 * sh[b];
                    if (!add(key(ca, rest, cb, sh[b] + m, sc[o], sh[o]), n, d)) continue;
                    look(nn - 1, ca, rest, d);
                    look(nn - 1, cb, sh[b] + m, d);
                }
            }
        }
    }

    /** The fewest moves to a tower of that many floors reading to that number; -1 when the search found none. */
    int shortest(int floors, int target) {
        return target < 1 || target >= TARGETS ? -1 : dist[(floors - 2) * TARGETS + target] - 1;
    }

    /**
     * Making a problem, a slice per call: the search from the towers as they stand (skipped when
     * they have not moved since the last one), a node a call, then the draw. The other job is
     * one call: a bot's way, laid out before its try.
     */
    boolean think() {
        if (planning) {
            plan(tryN);
            return true;
        }
        if (dirty) {
            if (step == 0) {
                System.arraycopy(ZERO, 0, slot, 0, HASH);
                for (int i = 0; i < dist.length; i++) dist[i] = 0;
                nn = head = 0;
                add(key(tw[0], ht[0], tw[1], ht[1], tw[2], ht[2]), 0, 0);
                for (int t = 0; t < 3; t++) look(0, tw[t], ht[t], 0);
                step = 1;
                return false;
            }
            if (head < nn && ndep[head] < lifts) {
                expand(head++);
                return false;
            }
            dirty = false;
        }
        pick();
        return true;
    }

    /** Draws the problem from what the search found (never one that already stands), and what each bot makes of it. */
    private void pick() {
        int lv = level(), all = 0;
        for (int d = 0; d < count.length; d++) count[d] = 0;
        for (int i = 0; i < dist.length; i++) count[dist[i]]++;
        for (int d = 1; d <= BLOCKS - 1; d++) if (count[d + 1] > 0) all += WEIGHT[lv][d];
        if (all == 0) {
            // Nothing at the depths this level asks for: any depth will do. Nothing at all does not happen (../../test/FormulaTowerCheck).
            for (int d = 1; d <= BLOCKS - 1; d++) all += count[d + 1] > 0 ? 1 : 0;
            if (all == 0) {
                phase = P_END;
                over = true;
                return;
            }
            lv = -1;
        }
        int k = rnd.nextInt(all), i = 0;
        for (need = 1; count[need + 1] == 0 || (k -= lv < 0 ? 1 : WEIGHT[lv][need]) >= 0; need++) {}
        for (k = rnd.nextInt(count[need + 1]); dist[i] != need + 1 || k-- > 0; i++) {}
        floors = i / TARGETS + 2;
        target = i % TARGETS;
        goal = via[i];
        for (int s = 0; s < P; s++) {
            if (bot[s] < 0) continue;
            int r = rnd.nextInt(100), l = bot[s];
            bel[s] = r < SURE[l] ? need : r < SURE[l] + MORE[l] ? need + 1 : r < SURE[l] + MORE[l] + LESS[l] ? Math.max(1, need - 1) : 0;
            at[s] = FROM[l] + rnd.nextInt(SPAN[l]) + 10 * bel[s];
            cutAt[s] = 10 + rnd.nextInt(20);
            coin[s] = rnd.nextInt(2);
        }
        phase = P_ASK;
        first = low = tryer = hot = -1;
        lowN = elapsed = typed = 0;
        said = null;
        clock(ASK_T);
    }

    /**
     * A bot's try of n moves into route: the lifts the search found (each is the lift that
     * leads to the next arrangement on the way), the wrong faces of the tower turned, then
     * turns of the top block of another tower for moves to spare. Cut short when n is too few.
     */
    void plan(int n) {
        int len = 0, t = -1, o = 0;
        for (int i = goal; i > 0; i = npar[i]) count[len++] = nkey[i];
        System.arraycopy(tw, 0, sc, 0, 3);
        System.arraycopy(ht, 0, sh, 0, 3);
        rlen = 0;
        while (len-- > 0) {
            for (int m = 0; m < 6 * BLOCKS; m++) {
                int a = m / (2 * BLOCKS), b = (a + 1 + m / BLOCKS % 2) % 3, k = m % BLOCKS + 1, rest = sh[a] - k;
                if (rest < 0) continue;
                int ca = sc[a] & MASK[rest], cb = sc[b] | sc[a] >> 4 * rest << 4 * sh[b];
                if (key(ca, rest, cb, sh[b] + k, sc[3 - a - b], sh[3 - a - b]) != count[len]) continue;
                sc[a] = ca;
                sc[b] = cb;
                sh[a] = rest;
                sh[b] += k;
                route[rlen++] = a | b << 2 | k << 4;
                break;
            }
        }
        for (int i = 0; i < 3; i++)
            if (sh[i] == floors && value(sc[i], floors) == target && (t < 0 || flips(sc[i], floors) < flips(sc[t], floors))) t = i;
        for (int k = 1; k <= floors; k++) if ((sc[t] >> 4 * (floors - k) + 3 & 1) != (k == 1 ? 0 : 1)) route[rlen++] = 128 | t | k << 2;
        while (o == t || sh[o] == 0) o++;
        while (rlen < n) route[rlen++] = 128 | o | 1 << 2;
        rlen = n;
    }

    // ---- result ----
    String round() {
        return Math.min(rounds + 1, ROUNDS) + "/" + ROUNDS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (points[s] > points[seat]) p++;
        return p;
    }

    String note(int seat) {
        return scoreText(points[seat]);
    }

    int score() {
        return points[0];
    }

    String scoreText(int v) {
        return word(v) + "점";
    }

    /** A number for the screen: one under zero is put in words. */
    static String word(int v) {
        return (v < 0 ? "빼기 " : "") + Math.abs(v);
    }

    // ---- painting ----
    /** An operator as a mark eight pixels across, with its top left at (x, y). */
    static void mark(Graphics g, int o, int x, int y, int color) {
        g.setColor(color);
        if (o == TIMES) {
            for (int i = 0; i < 2; i++) {
                g.drawLine(x + i, y, x + 6 + i, y + 7);
                g.drawLine(x + 6 + i, y, x + i, y + 7);
            }
            return;
        }
        g.fillRect(x, y + 3, 8, 2);
        if (o == PLUS) {
            g.fillRect(x + 3, y, 2, 8);
        } else if (o == OVER) {
            g.fillRect(x + 3, y, 2, 2);
            g.fillRect(x + 3, y + 6, 2, 2);
        }
    }

    /** A block: the face that shows big on the left, the face turned away small on the right. */
    private void block(Graphics g, int x, int y, int b, boolean opFace, boolean picked) {
        int ty = y + (BH - 1 - lineH) / 2, my = y + (BH - 9) / 2;
        g.setColor(picked ? Ui.ACCENT : Ui.PAPER_DIM);
        g.fillRoundRect(x, y, BW, BH - 1, 8, 8);
        g.setColor(opFace ? Ui.BLOCK_TOP : Ui.PAPER);
        g.fillRoundRect(x + 2, y + 2, BW - 4, BH - 5, 6, 6);
        if (opFace) mark(g, op[b], x + 8, my, Ui.INK);
        g.setColor(Ui.INK);
        Arcade.bold(g, "" + (opFace ? num[b] : plain[b]), x + (opFace ? 21 : 9), ty, TL);
        if (!opFace) mark(g, op[b], x + BW - 27, my, Ui.FACE_SUB);
        g.setColor(Ui.FACE_SUB);
        g.drawString("" + (opFace ? plain[b] : num[b]), x + BW - 7, ty, TR);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        g.setColor(Ui.TEXT);
        if (phase == P_MAKE) {
            g.drawString("문제를 만들고 있어요", w / 2, top + 100, TC);
            return;
        }
        boolean me = bot[0] < 0, mine = me && phase == P_TRY && tryer == 0, asking = me && (phase == P_ASK || phase == P_CUT && !cut[0]);
        Arcade.bold(g, floors + "층으로 " + target + " 만들기", 8, top + 3, TL);
        if (phase == P_TRY || phase == P_REST && tryer >= 0) {
            g.setColor(phase == P_REST ? won ? GOOD : BAD : Ui.ACCENT);
            Arcade.bold(g, moves + "/" + tryN + "수", w - 8, top + 3, TR);
        } else if (asking && typed > 0) {
            g.setColor(Ui.ACCENT);
            g.fillRoundRect(w - 54, top, 48, lineH + 6, 10, 10);
            g.setColor(Ui.INK);
            Arcade.bold(g, typed + "수" + (frame() % 4 < 2 ? "_" : ""), w - 48, top + 3, TL);
        } else if (phase == P_CUT) {
            g.setColor(Ui.SUB);
            g.drawString(lowN + "수", w - 8, top + 3, TR);
        }
        int base = top + lineH + 14 + BLOCKS * BH;
        for (int t = 0; t < 3; t++) {
            int x = 8 + t * (BW + 4), n = ht[t] - (hold == t ? holdK : 0);
            g.setColor(mine && t == ct ? Ui.ACCENT : phase >= P_TRY && t == hot ? WARN : Ui.SUB);
            g.fillRect(x, base, BW, 3);
            for (int i = 0; i < n; i++)
                block(g, x, base - (i + 1) * BH, tw[t] >> 4 * i & 7, (tw[t] >> 4 * i & 8) != 0, mine && hold < 0 && t == ct && i >= ht[t] - ck);
            if (hold >= 0 && t == ct) {
                // The blocks in hand hang over the tower they would go on.
                for (int j = 0, from = tw[hold] >> 4 * (ht[hold] - holdK); j < holdK; j++)
                    block(g, x, base - (n + j + 1) * BH - 6, from >> 4 * j & 7, (from >> 4 * j & 8) != 0, true);
            }
            if (ht[t] > 0 && flips(tw[t], ht[t]) == 0) {
                int v = value(tw[t], ht[t]);
                if (v != NONE) {
                    g.setColor(ht[t] == floors && v == target ? GOOD : Ui.SUB);
                    g.drawString("= " + word(v), x + BW / 2, base + 5, TC);
                }
            }
        }
        int y = base + lineH + 9;
        for (int s = 0; s < P; s++) {
            int x = 8 + s * (BW + 4);
            if (phase >= P_CUT && phase <= P_REST && s == (phase == P_CUT ? low : tryer)) {
                g.setColor(phase == P_REST ? won ? Ui.GOOD_BG : Ui.BAD_BG : Ui.RAISED);
                g.fillRoundRect(x, y - 2, BW, lineH + 4, 8, 8);
            }
            face(g, s, x + 11, y + lineH / 2, 7);
            g.setColor(points[s] < 0 ? BAD : Ui.TEXT);
            Arcade.bold(g, Math.abs(points[s]) + "점", x + 24, y, TL);
        }
        String s = said;
        int color = Ui.TEXT;
        if (phase == P_ASK) {
            s = !me ? null : typed > 0 ? "5 를 누르면 " + typed + "수로 불러요" : "몇 수에 되는지 숫자로 불러요";
            color = typed > 0 ? Ui.ACCENT : Ui.SUB;
        } else if (phase == P_CUT && asking) {
            s = typed > 0 ? "5 를 누르면 " + typed + "수로 낮춰요" : seat(low) + " " + lowN + "수. 더 적으면 숫자, 아니면 0";
            color = Ui.ACCENT;
        } else if (mine && (moves == 0 || hold >= 0 || standing())) {
            s = hold >= 0 ? "4 6 놓을 탑, 5 놓기" : moves == 0 ? "4 6 탑, 2 8 블록, 5 들기, * 뒤집기" : "섰어요. 남은 수는 밖의 블록을 뒤집어요";
            color = hold < 0 && moves > 0 ? GOOD : Ui.ACCENT;
        } else if (phase == P_REST) {
            color = tryer < 0 ? Ui.SUB : won ? GOOD : BAD;
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "블록으로 탑을 쌓아요", "탑을 위에서부터 읽은 수식이", "목표와 같으면 돼요", "곱하기와 나누기를", "더하기와 빼기보다 먼저 해요"},
            {"블록", "블록은 앞뒤가 달라요", "한쪽은 숫자만 있고", "뒤쪽은 기호와 숫자예요", "뒤쪽은 작게 보여요", "맨 위는 숫자만 있는 쪽,", "그 아래는 기호가 있는 쪽이고", "층수도 딱 맞아야 해요"},
            {"움직이기", "한 수에 하나만 해요", "탑 위에서 블록 몇 개를 들어", "다른 탑 위에 그대로 놓거나", "블록 하나를 뒤집어요"},
            {"부르기", "몇 수에 되는지 먼저 불러요", "남이 15초 안에 더 적은 수로", "한 번씩 낮춰 부를 수 있어요", "가장 적게 부른 사람이", "딱 그 수만큼 움직여요", "수가 남으면 탑 밖의 블록을", "뒤집어서 채워요"},
            {"점수", "처음 불러서 해내면 1점,", "못 하면 1점을 잃어요", "낮춰 불러 해내면 2점,", "못 하면 2점을 잃어요", "7점을 먼저 얻으면 이겨요", "세 번 내리 아무도 안 부르거나", "열 문제가 지나면 끝나요"},
            {"키와 시간", "숫자를 누르고 5 로 불러요", "0 은 낮추지 않고 넘겨요", "4 6 탑, 2 8 블록 수,", "5 로 들고 놓을 탑에서 5", "* 는 고른 맨 아래 블록 뒤집기", "부르기 40초, 한 수에 20초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        // 2, + 3, x 4 from the top down: 14, not 20.
        int[] face = {2, 3, 4}, ops = {-1, PLUS, TIMES};
        for (int i = 0; i < 3; i++) {
            int by = y + i * BH;
            g.setColor(Ui.PAPER_DIM);
            g.fillRoundRect(cx - 90, by, BW, BH - 1, 8, 8);
            g.setColor(i == 0 ? Ui.PAPER : Ui.BLOCK_TOP);
            g.fillRoundRect(cx - 88, by + 2, BW - 4, BH - 5, 6, 6);
            if (i > 0) mark(g, ops[i], cx - 82, by + (BH - 9) / 2, Ui.INK);
            g.setColor(Ui.INK);
            Arcade.bold(g, "" + face[i], cx - (i > 0 ? 69 : 81), by + (BH - 1 - lineH) / 2, TL);
        }
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "3층으로 14", cx - 6, y + 8, TL);
        g.setColor(Ui.SUB);
        g.drawString("3 곱하기 4 를 먼저", cx - 6, y + 12 + lineH, TL);
        return 3 * BH + 2;
    }
}
