/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 울타리 땅따먹기 (G10), one against one or three at a table, on a 7x7 board. With two, a seat
 * has two squares and two circles; with three, one of each. The circles start on fixed cells,
 * the squares are put down in turn (first, second, second, first with two seats). A turn moves
 * one piece and then builds a fence on one open side of the cell it stopped on. A square goes
 * one or two cells straight; a circle goes one cell, or one cell and then one to the side. No
 * piece passes a fence or a piece, and none stays where it is. The board's rim never takes a
 * fence. With three seats each may, once, walk through a fence and so remove it.
 *
 * The round ends when no fenced-off region holds pieces of two seats. A seat scores the cells
 * of the regions its pieces stand in; level scores go to the bigger single region, then shared.
 * A seat that cannot move sits the turn out. The plan does not say what happens when the
 * pieces that still share a region can none of them move: by its words the round would go on,
 * and the seat that can still move elsewhere would have to fence its own land to crumbs. So
 * that ends the round too, and the shared land is nobody's.
 *
 * (The plan's "no stopping on a cell without an open side" needs no code: a piece enters a cell
 * through a side, and that side is open.)
 *
 * The board is four bit masks (open[side]: the cells a piece may leave by that side), so a
 * region is a handful of shifts. The bots value a board by who reaches each cell first (walls
 * only): 쉬움 moves at random, 보통 takes the move with the best board after it, 어려움 looks at
 * its K best moves once more, each against the next seat's worst answer for it. A search to
 * depth 2 and 3 over every move, as the plan words it, is thousands of boards a move, which
 * the engine's JVM cannot do in a turn.
 */

import javax.microedition.lcdui.Graphics;

final class FenceLand extends Game {
    static final int N = 7, CELLS = N * N, S = 30;
    static final long ALL = (1L << CELLS) - 1;
    static final int SQUARE = 0, CIRCLE = 1;
    /** Sides in the order up, right, down, left: the step to the cell across, and d ^ 2 is the side facing back. */
    static final int[] STEP = {-N, 1, N, -1};
    /** Per side, the cells that have a neighbour across it. The rim's outer sides are in none, so no piece leaves the board and no fence stands there. */
    static final long[] IN = new long[4];
    /** Where the circles start: seat by seat in turn. */
    static final int[] START2 = {8, 12, 40, 36}, START3 = {8, 19, 37};
    static final int P_MODE = 0, P_PLACE = 1, P_PICK = 2, P_DEST = 3, P_WALL = 4, P_THINK = 5, P_SHOW = 6, P_END = 7;
    static final int MODE_T = 150, PLACE_T = 200, TURN_T = 400, SHOW_T = 6, END_T = 20;
    /** A think() call values EV boards (about two thousand bytecodes each). The bots look further into their K best moves, 어려움 past R answers to each. */
    static final int EV = 2, K = 6, R = 4;
    static final int[] COL = {Arcade.ACCENT, 0xE8685A, 0x2E9E66}, TINT = {0xD6E6FD, 0xFBDDD9, 0xD2EEDD};
    private static final int TAKEN = Integer.MIN_VALUE;

    static {
        for (int c = 0; c < CELLS; c++) {
            if (c >= N) IN[0] |= 1L << c;
            if (c % N < N - 1) IN[1] |= 1L << c;
            if (c < CELLS - N) IN[2] |= 1L << c;
            if (c % N > 0) IN[3] |= 1L << c;
        }
    }

    /** Seats in this round: two until the person asks for three. */
    int n = 2;
    final long[] open = new long[4];
    /** The cells with a piece on them. */
    long occ;
    int np;
    final int[] pos = new int[8], own = new int[8], kind = new int[8];
    /** Three seats: who has used up the one walk through a fence. */
    final boolean[] broke = new boolean[3];
    /** Per seat: the cells that are its for good, how many, and its biggest region. */
    final long[] land = new long[3];
    final int[] score = new int[3], big = new int[3];
    int phase, turn, first, placed, moves, idle, wait;
    boolean ended, stuck, passed;
    /** The moves the seat to move has: piece | cell << 3 | fence side << 9 | broken fence << 11 (0 = none, else 1 + (cell << 2 | side)). */
    final int[] mv = new int[160];
    int nmv;
    /** One piece's stops: the cell, the fence its path breaks, and the sides a fence may then go on (a bit each). */
    final int[] dst = new int[16], dbrk = new int[16], dsides = new int[16];
    int nd;
    /** The person's choosing: mode, placing cursor, piece, stop, fence side, and why a key was refused. */
    int sel, cur, selP, selD, selW, why;
    /** The move just made, for showing: the piece, where it came from, its fence (cell << 2 | side), whether it broke one. */
    int lastP, lastFrom, lastWall;
    boolean lastBroke;

    // The running bot job.
    private static final int J_PLACE = 0, J_MOVE = 1;
    private int job, st, ji, ci, ri, rs, rk, rb, fi, nrv, nfv, lo, hi, best, bestM;
    private final int[] val = new int[160], rv = new int[160], rval = new int[160], fv = new int[160], cand = new int[K], cnt = new int[3];

    int id() {
        return 10;
    }

    String name() {
        return "울타리 땅따먹기";
    }

    int seats() {
        return n;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(TINT[0]);
        g.fillRect(cx - 10, cy - 10, 10, 20);
        g.setColor(Arcade.SUB);
        g.drawRect(cx - 10, cy - 10, 20, 20);
        g.setColor(Arcade.TEXT);
        g.fillRect(cx - 1, cy - 10, 3, 14);
        piece(g, SQUARE, 0, cx - 5, cy + 3, 3);
        piece(g, CIRCLE, 1, cx + 6, cy - 3, 3);
    }

    void begin() {
        n = bot.length;
        phase = P_MODE;
        sel = cur = selP = selD = selW = why = nmv = nd = 0;
        turn = first = placed = moves = idle = wait = np = 0;
        job = st = ji = ci = ri = rs = rk = rb = fi = nrv = nfv = lo = hi = best = bestM = 0;
        occ = 0;
        ended = stuck = passed = lastBroke = false;
        lastP = lastFrom = lastWall = -1;
        if (bot[0] < 0) {
            n = 2; // the person says how many play (mode); a check seats its bots itself
            clock(MODE_T);
        } else {
            setup();
        }
    }

    /** The person's answer to "two or three": the table is seated again, bots at the level asked for. */
    private void mode(int seats) {
        int lv = level();
        n = seats;
        bot = new int[n];
        bot[0] = -1;
        for (int i = 1; i < n; i++) bot[i] = lv;
        time = full = 0;
        sound(Sound.GOOD);
        setup();
    }

    private void setup() {
        for (int d = 0; d < 4; d++) open[d] = IN[d];
        occ = 0;
        np = placed = moves = idle = 0;
        ended = stuck = false;
        lastWall = -1;
        for (int s = 0; s < 3; s++) {
            broke[s] = false;
            score[s] = big[s] = 0;
            land[s] = 0;
        }
        int[] at = n == 2 ? START2 : START3;
        for (int i = 0; i < at.length; i++) put(i % n, CIRCLE, at[i]);
        first = rnd.nextInt(n);
        askPlace();
    }

    /** A piece of seat s on cell c. */
    void put(int s, int k, int c) {
        own[np] = s;
        kind[np] = k;
        pos[np++] = c;
        occ |= 1L << c;
    }

    /** The next square: the seat whose it is puts it down (a job for a bot, the clock for the person); after the last, the first move. */
    private void askPlace() {
        if (placed == (n == 2 ? 4 : 3)) {
            survey();
            turn = first;
            startTurn();
            return;
        }
        turn = n == 2 ? (first + (placed == 1 || placed == 2 ? 1 : 0)) % 2 : (first + placed) % 3;
        phase = P_PLACE;
        if (bot[turn] >= 0) {
            job = J_PLACE;
            busy = true;
        } else {
            for (cur = CELLS / 2; (occ >> cur & 1) != 0; cur = (cur + 1) % CELLS) {}
            clock(PLACE_T);
        }
    }

    private void drop(int c) {
        put(turn, SQUARE, c);
        placed++;
        time = full = 0;
        sound(Sound.TOGGLE);
        askPlace();
    }

    // ---- the rules ----
    /** Whether a fence may go on side d of cell c: on an open side only, and the rim's outer sides are never open. */
    boolean mayWall(int c, int d) {
        return (open[d] >> c & 1) != 0;
    }

    /** Puts a fence on side d of cell c, or takes it away. */
    void wall(int c, int d, boolean up) {
        long a = 1L << c, b = 1L << c + STEP[d];
        if (up) {
            open[d] &= ~a;
            open[d ^ 2] &= ~b;
        } else {
            open[d] |= a;
            open[d ^ 2] |= b;
        }
    }

    /**
     * One step from cell a across side d, on a path that has broken fence brk so far (0 = none):
     * the path's broken fence after the step, or -1 if the step cannot be made.
     */
    private int step(int a, int d, int brk, boolean mayBreak) {
        if ((IN[d] >> a & 1) == 0 || (occ >> a + STEP[d] & 1) != 0) return -1;
        if ((open[d] >> a & 1) != 0) return brk;
        return mayBreak && brk == 0 ? 1 + (a << 2 | d) : -1;
    }

    /** The cells piece p may stop on, into dst[] dbrk[] dsides[]; returns how many. */
    int dests(int p) {
        int c = pos[p];
        boolean mayBreak = n == 3 && !broke[own[p]];
        nd = 0;
        for (int d = 0; d < 4; d++) {
            int b1 = step(c, d, 0, mayBreak);
            if (b1 < 0) continue;
            int a = c + STEP[d];
            stop(a, b1);
            if (kind[p] == SQUARE) {
                // straight on
                int b2 = step(a, d, b1, mayBreak);
                if (b2 >= 0) stop(a + STEP[d], b2);
            } else {
                // to either side, never straight on
                for (int e = d + 1; e <= d + 3; e += 2) {
                    int b2 = step(a, e & 3, b1, mayBreak);
                    if (b2 >= 0) stop(a + STEP[e & 3], b2);
                }
            }
        }
        return nd;
    }

    /**
     * Notes a stop. A cell two paths reach is kept once, by the path that breaks nothing if there is one.
     * ponytail: when both paths break a fence the first one found is kept, so the person cannot say which
     * fence goes. List the stop twice if that choice turns out to matter.
     */
    private void stop(int c, int brk) {
        for (int i = 0; i < nd; i++) {
            if (dst[i] != c) continue;
            if (dbrk[i] != 0 && brk == 0) {
                dbrk[i] = 0;
                dsides[i] = sides(c, 0);
            }
            return;
        }
        dst[nd] = c;
        dbrk[nd] = brk;
        dsides[nd++] = sides(c, brk);
    }

    /** The sides of cell c a fence may go on, a bit each, once the path's broken fence is gone. */
    int sides(int c, int brk) {
        int m = 0;
        for (int d = 0; d < 4; d++) if (mayWall(c, d)) m |= 1 << d;
        if (brk != 0 && (brk - 1 >> 2) + STEP[brk - 1 & 3] == c) m |= 1 << (brk - 1 & 3 ^ 2);
        return m;
    }

    /** Every move seat s has, into to[]; returns how many. */
    int gen(int s, int[] to) {
        int k = 0;
        for (int p = 0; p < np; p++) {
            if (own[p] != s) continue;
            dests(p);
            for (int i = 0; i < nd; i++)
                for (int d = 0; d < 4; d++) if ((dsides[i] >> d & 1) != 0) to[k++] = p | dst[i] << 3 | d << 9 | dbrk[i] << 11;
        }
        return k;
    }

    /** Makes move m on the board; returns the cell the piece left, which undo() wants back. */
    private int apply(int m) {
        int p = m & 7, to = m >> 3 & 63, brk = m >> 11, from = pos[p];
        if (brk != 0) wall(brk - 1 >> 2, brk - 1 & 3, false);
        occ ^= 1L << from | 1L << to;
        pos[p] = to;
        wall(to, m >> 9 & 3, true);
        return from;
    }

    private void undo(int m, int from) {
        int p = m & 7, to = m >> 3 & 63, brk = m >> 11;
        wall(to, m >> 9 & 3, false);
        occ ^= 1L << from | 1L << to;
        pos[p] = from;
        if (brk != 0) wall(brk - 1 >> 2, brk - 1 & 3, true);
    }

    static int bits(long x) {
        x -= x >>> 1 & 0x5555555555555555L;
        x = (x & 0x3333333333333333L) + (x >>> 2 & 0x3333333333333333L);
        x = x + (x >>> 4) & 0x0F0F0F0F0F0F0F0FL;
        return (int) (x * 0x0101010101010101L >>> 56);
    }

    /** The cells joined to the cells of f without crossing a fence. */
    long region(long f) {
        long oU = open[0], oR = open[1], oD = open[2], oL = open[3], g;
        do {
            g = f;
            f |= (f & oR) << 1 | (f & oL) >>> 1 | (f & oD) << N | (f & oU) >>> N;
        } while (f != g);
        return f;
    }

    /**
     * Counts the land. A region that holds one seat's pieces only is that seat's for good, and
     * its cells are the seat's score. The round has ended when every piece stands in such a
     * region, or when no piece that shares a region can move (stuck: that land stays nobody's).
     */
    void survey() {
        for (int s = 0; s < 3; s++) {
            land[s] = 0;
            big[s] = 0;
        }
        boolean parted = true;
        stuck = true;
        for (int p = 0; p < np; p++) {
            long r = region(1L << pos[p]);
            int s = own[p];
            boolean alone = true;
            for (int q = 0; q < np; q++) if (own[q] != s && (r >> pos[q] & 1) != 0) alone = false;
            if (!alone) {
                parted = false;
                if (dests(p) > 0) stuck = false;
                continue;
            }
            land[s] |= r;
            big[s] = Math.max(big[s], bits(r));
        }
        stuck &= !parted;
        ended = parted || stuck;
        for (int s = 0; s < 3; s++) score[s] = bits(land[s]);
    }

    /** The seat's move goes on the board for good: land is counted, and the move shows for a moment. */
    void commit(int m) {
        lastP = m & 7;
        lastBroke = m >> 11 != 0;
        if (lastBroke) broke[own[lastP]] = true;
        lastFrom = apply(m);
        lastWall = (m >> 3 & 63) << 2 | m >> 9 & 3;
        moves++;
        time = full = 0;
        int mine = score[0];
        survey();
        passed = false;
        phase = P_SHOW;
        wait = ended ? END_T : SHOW_T;
        sound(score[0] > mine ? Sound.GOOD : Sound.MOVE);
        if (ended) buzz(60);
    }

    /** It is seat turn's move: a job for a bot, the clock for the person, a turn sat out for a seat with no move. */
    void startTurn() {
        nmv = gen(turn, mv);
        if (nmv == 0) {
            idle++;
            passed = true;
            phase = P_SHOW;
            wait = SHOW_T;
        } else if (bot[turn] >= 0) {
            idle = 0;
            phase = P_THINK;
            job = J_MOVE;
            st = ji = 0;
            busy = true;
        } else {
            idle = 0;
            phase = P_PICK;
            selP = mv[0] & 7;
            why = 0;
            clock(TURN_T);
        }
    }

    private boolean movable(int p) {
        for (int i = 0; i < nmv; i++) if ((mv[i] & 7) == p) return true;
        return false;
    }

    private static int low(int mask) {
        int d = 0;
        while ((mask >> d & 1) == 0) d++;
        return d;
    }

    /** The person's choice as it stands becomes the move: the piece's first stop and first side where none was chosen yet. */
    private void decide() {
        if (phase == P_PICK) {
            dests(selP);
            selD = 0;
            phase = P_DEST;
        }
        if (phase == P_DEST) selW = low(dsides[selD]);
        commit(selP | dst[selD] << 3 | selW << 9 | dbrk[selD] << 11);
    }

    void key(int code, int act) {
        boolean ok = act == FIRE || code == '#', back = code == '*' || act == SOFT;
        int d = act == UP ? 0 : act == RIGHT ? 1 : act == DOWN ? 2 : act == LEFT ? 3 : -1;
        if (ok || back) d = -1;
        if (phase == P_MODE) {
            if (ok) mode(sel == 0 ? 2 : 3);
            else if (d >= 0) sel ^= 1;
            return;
        }
        if (phase < P_PLACE || phase > P_WALL || bot[turn] >= 0) return;
        why = 0;
        if (phase == P_PLACE) {
            if (d >= 0 && (IN[d] >> cur & 1) != 0) {
                cur += STEP[d];
            } else if (ok) {
                if ((occ >> cur & 1) == 0) {
                    drop(cur);
                } else {
                    why = 2;
                    sound(Sound.BAD);
                }
            }
        } else if (phase == P_PICK) {
            if (d >= 0) {
                do selP = (selP + (d == 1 || d == 2 ? 1 : np - 1)) % np; while (own[selP] != turn || !movable(selP));
            } else if (ok) {
                dests(selP);
                selD = 0;
                phase = P_DEST;
            }
        } else if (phase == P_DEST) {
            if (d >= 0) {
                selD = (selD + (d == 1 || d == 2 ? 1 : nd - 1)) % nd;
            } else if (ok) {
                selW = low(dsides[selD]);
                phase = P_WALL;
            } else if (back) {
                phase = P_PICK;
            }
        } else {
            if (d >= 0) {
                if ((dsides[selD] >> d & 1) != 0) {
                    selW = d;
                } else {
                    why = 1;
                    sound(Sound.BAD);
                }
            } else if (ok) {
                decide();
            } else if (back) {
                phase = P_DEST;
            }
        }
    }

    void tick() {
        if (phase == P_MODE) {
            if (timeUp()) mode(2);
        } else if (phase == P_PLACE) {
            if (timeUp()) {
                while ((occ >> cur & 1) != 0) cur = (cur + 1) % CELLS;
                drop(cur);
            }
        } else if (phase >= P_PICK && phase <= P_WALL) {
            if (timeUp()) decide();
        } else if (phase == P_SHOW && --wait == 0) {
            if (ended || idle >= n) {
                phase = P_END;
                over = true;
            } else {
                turn = (turn + 1) % n;
                startTurn();
            }
        }
    }

    // ---- the bots ----
    /**
     * What the board holds for each seat, into cnt[]: the cells its pieces reach before any other
     * seat's (every seat's frontier grows a step at a time, and a cell two reach in the same step
     * is nobody's), plus the cells no other seat's pieces reach at all, which so count twice.
     * Fences only: pieces move out of the way. On a board that has ended this is twice the score.
     */
    private void spread() {
        long oU = open[0], oR = open[1], oD = open[2], oL = open[3], f0 = 0, f1 = 0, f2 = 0;
        for (int p = 0; p < np; p++) {
            long b = 1L << pos[p];
            if (own[p] == 0) f0 |= b;
            else if (own[p] == 1) f1 |= b;
            else f2 |= b;
        }
        long at0 = f0, at1 = f1, at2 = f2, t0 = f0, t1 = f1, t2 = f2, taken = f0 | f1 | f2;
        while ((f0 | f1 | f2) != 0) {
            long e0 = ((f0 & oR) << 1 | (f0 & oL) >>> 1 | (f0 & oD) << N | (f0 & oU) >>> N) & ~taken;
            long e1 = ((f1 & oR) << 1 | (f1 & oL) >>> 1 | (f1 & oD) << N | (f1 & oU) >>> N) & ~taken;
            long e2 = f2 == 0 ? 0 : ((f2 & oR) << 1 | (f2 & oL) >>> 1 | (f2 & oD) << N | (f2 & oU) >>> N) & ~taken;
            long tie = e0 & e1 | e0 & e2 | e1 & e2;
            taken |= e0 | e1 | e2;
            f0 = e0 & ~tie;
            f1 = e1 & ~tie;
            f2 = e2 & ~tie;
            t0 |= f0;
            t1 |= f1;
            t2 |= f2;
        }
        long r0 = region(at0), r1 = region(at1), r2 = at2 == 0 ? 0 : region(at2);
        cnt[0] = bits(t0) + bits(r0 & ~(r1 | r2));
        cnt[1] = bits(t1) + bits(r1 & ~(r0 | r2));
        cnt[2] = bits(t2) + bits(r2 & ~(r0 | r1));
    }

    /** What the board is worth to seat s: what it holds less what the best other seat holds. */
    private int value(int s) {
        spread();
        int o = 0;
        for (int t = 0; t < n; t++) if (t != s && cnt[t] > o) o = cnt[t];
        return cnt[s] - o;
    }

    /** A free cell as far from every piece as the board has; rnd picks among the farthest. */
    private int spot() {
        long f = occ, ring = 0;
        while (f != ALL) {
            long g = f | (f & IN[1]) << 1 | (f & IN[3]) >>> 1 | (f & IN[2]) << N | (f & IN[0]) >>> N;
            ring = g & ~f;
            f = g;
        }
        int k = rnd.nextInt(bits(ring)), c = 0;
        while ((ring >> c & 1) == 0 || k-- > 0) c++;
        return c;
    }

    boolean think() {
        int s = turn, lvl = bot[s];
        if (job == J_PLACE) {
            int c;
            if (lvl == EASY) {
                do c = rnd.nextInt(CELLS); while ((occ >> c & 1) != 0);
            } else {
                c = spot();
            }
            busy = false;
            drop(c);
            return !busy; // the next square, or the first move, may be a bot's too
        }
        if (lvl == EASY) return played(mv[rnd.nextInt(nmv)]);
        if (st == 0) {
            // Every move: the board after it, eight times its worth plus a little chance to part equals. Then the K best.
            for (int end = Math.min(nmv, ji + EV); ji < end; ji++) {
                int from = apply(mv[ji]);
                val[ji] = value(s) * 8 + rnd.nextInt(8);
                undo(mv[ji], from);
            }
            if (ji < nmv) return false;
            for (int k = 0; k < K && k < nmv; k++) {
                int b = 0;
                for (int i = 1; i < nmv; i++) if (val[i] > val[b]) b = i;
                cand[k] = b;
                val[b] = TAKEN;
            }
            st = 1;
            ci = 0;
            ri = -1;
            best = TAKEN;
            bestM = mv[cand[0]];
            return false;
        }
        // Candidate ci, a step a call. The board is put back before every return, so a paint between calls shows the real one.
        // lo is what the candidate is worth: the least the next seat's answers leave of it. A candidate is dropped as
        // soon as lo is no better than the best candidate so far.
        int m = mv[cand[ci]], from = apply(m);
        boolean done = false;
        if (ri < 0) {
            nrv = gen((s + 1) % n, rv);
            lo = nrv == 0 ? value(s) * 8 : Integer.MAX_VALUE;
            ri = rs = rk = 0;
            done = nrv == 0;
        } else if (rs == 0) {
            // The board after each answer. 보통 stops here: lo is the worst of them.
            for (int end = Math.min(nrv, ri + EV); ri < end && (lvl == HARD || lo > best); ri++) {
                int f2 = apply(rv[ri]);
                rval[ri] = value(s) * 8;
                undo(rv[ri], f2);
                if (lvl == NORMAL) lo = Math.min(lo, rval[ri]);
            }
            if (lvl == NORMAL) done = ri == nrv || lo <= best;
            else if (ri == nrv) rs = 1;
        } else if (rs == 1) {
            // 어려움 looks one move past the R answers that are worst for it: the moves of the seat after that.
            rb = 0;
            for (int i = 1; i < nrv; i++) if (rval[i] < rval[rb]) rb = i;
            int f2 = apply(rv[rb]);
            nfv = gen((s + 2) % n, fv);
            // with two seats that seat is s again and takes its best; with three it is the other rival, taken to do its worst
            hi = nfv == 0 ? rval[rb] : n == 2 ? TAKEN : Integer.MAX_VALUE;
            undo(rv[rb], f2);
            fi = 0;
            rs = 2;
        } else {
            int f2 = apply(rv[rb]);
            for (int end = Math.min(nfv, fi + EV); fi < end && (n == 2 ? hi < lo : hi > best); fi++) {
                int f3 = apply(fv[fi]);
                int v = value(s) * 8;
                hi = n == 2 ? Math.max(hi, v) : Math.min(hi, v);
                undo(fv[fi], f3);
            }
            undo(rv[rb], f2);
            if (fi == nfv || (n == 2 ? hi >= lo : hi <= best)) {
                lo = Math.min(lo, hi);
                rval[rb] = Integer.MAX_VALUE;
                done = ++rk == R || rk == nrv || lo <= best;
                rs = 1;
            }
        }
        undo(m, from);
        if (!done) return false;
        if (lo > best) {
            best = lo;
            bestM = m;
        }
        ri = -1;
        if (++ci < K && ci < nmv) return false;
        return played(bestM);
    }

    private boolean played(int m) {
        busy = false;
        commit(m);
        return true;
    }

    // ---- result ----
    String soft() {
        return phase == P_DEST || phase == P_WALL ? "뒤로" : null;
    }

    String round() {
        return phase <= P_PLACE ? null : moves + "수"; // short: the hub writes 생각 중 to its left
    }

    int place(int seat) {
        int r = 1;
        for (int t = 0; t < n; t++) if (score[t] > score[seat] || score[t] == score[seat] && big[t] > big[seat]) r++;
        return r;
    }

    String note(int seat) {
        return score[seat] + "칸";
    }

    int score() {
        return score[0];
    }

    String scoreText(int v) {
        return v + "칸";
    }

    // ---- painting ----
    private static void piece(Graphics g, int k, int seat, int cx, int cy, int r) {
        g.setColor(COL[seat]);
        if (k == SQUARE) g.fillRect(cx - r, cy - r, 2 * r + 1, 2 * r + 1);
        else g.fillArc(cx - r - 1, cy - r - 1, 2 * r + 3, 2 * r + 3, 0, 360);
    }

    /** The fence on side d of the cell whose corner is (px, py), s pixels a cell. */
    private static void fence(Graphics g, int px, int py, int d, int s) {
        if (d == 0) g.fillRect(px, py - 2, s, 4);
        else if (d == 1) g.fillRect(px + s - 2, py, 4, s);
        else if (d == 2) g.fillRect(px, py + s - 2, s, 4);
        else g.fillRect(px - 2, py, 4, s);
    }

    private void paintMode(Graphics g, int top, int w, int bottom) {
        int y = top + 24;
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, "몇 명이 할까요?", w / 2, y, TC);
        y += lineH + 16;
        for (int i = 0; i < 2; i++) {
            int x = w / 2 - 100 + i * 104;
            g.setColor(i == sel ? Arcade.TEXT : Arcade.SURFACE2);
            g.fillRoundRect(x - 2, y - 2, 100, 2 * lineH + 56, 18, 18);
            g.setColor(Arcade.WHITE);
            g.fillRoundRect(x, y, 96, 2 * lineH + 52, 16, 16);
            for (int s = 0; s < 2 + i; s++) face(g, s, x + 48 + (2 * s - 1 - i) * 13, y + 20, 9);
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, i == 0 ? "둘이서" : "셋이서", x + 48, y + 38, TC);
            g.setColor(Arcade.SUB);
            g.drawString(i == 0 ? "말 넷씩" : "말 둘씩", x + 48, y + lineH + 42, TC);
        }
        g.setColor(Arcade.SUB);
        g.drawString(sel == 0 ? "곰과 둘이서 겨뤄요" : "곰, 토끼와 셋이서 겨뤄요", w / 2, y + 2 * lineH + 68, TC);
        status(g, "4 6 으로 고르고 5 로 정해요", w, bottom, Arcade.SUB);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        if (phase == P_MODE) {
            paintMode(g, top, w, bottom);
            return;
        }
        boolean mine = bot[turn] < 0 && phase >= P_PLACE && phase <= P_WALL;
        int x0 = (w - N * S) / 2, y0 = top + lineH + 6, sw = w / n;
        // The seats: face, colour, name and land; the seat to move on a darker plate.
        for (int s = 0; s < n; s++) {
            int x = s * sw + 6, tx = x + (n == 2 ? 31 : 26), cy = top + lineH / 2 + 1;
            if (s == turn && phase != P_END) {
                g.setColor(Arcade.SURFACE2);
                g.fillRoundRect(x - 3, top, sw - 6, lineH + 3, 10, 10);
            }
            face(g, s, x + (n == 2 ? 8 : 7), cy, n == 2 ? 7 : 6);
            piece(g, SQUARE, s, tx - 8, cy, 3);
            if (n == 3 && !broke[s]) {
                // still has its walk through a fence: a red line under the seat's colour
                g.setColor(BAD);
                g.fillRect(tx - 11, cy + 5, 7, 2);
            }
            g.setColor(Arcade.TEXT);
            if (s == turn) Arcade.bold(g, seat(s) + " " + score[s], tx, top + 1, TL);
            else g.drawString(seat(s) + " " + score[s], tx, top + 1, TL);
        }
        g.setColor(Arcade.WHITE);
        g.fillRect(x0, y0, N * S, N * S);
        // Land that is a seat's for good, a row's run at a time.
        for (int s = 0; s < n; s++) {
            long m = land[s];
            if (m == 0) continue;
            g.setColor(TINT[s]);
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) {
                    if ((m >> y * N + x & 1) == 0) continue;
                    int from = x;
                    while (x + 1 < N && (m >> y * N + x + 1 & 1) != 0) x++;
                    g.fillRect(x0 + from * S, y0 + y * S, (x - from + 1) * S, S);
                }
            }
        }
        g.setColor(0xD8DCE2);
        for (int i = 1; i < N; i++) {
            g.drawLine(x0 + i * S, y0, x0 + i * S, y0 + N * S - 1);
            g.drawLine(x0, y0 + i * S, x0 + N * S - 1, y0 + i * S);
        }
        g.setColor(Arcade.SUB);
        frame(g, x0 - 2, y0 - 2, N * S + 4, N * S + 4, 2);
        // Fences: each once, from the cell on its left or above it.
        g.setColor(Arcade.TEXT);
        long wr = IN[1] & ~open[1], wd = IN[2] & ~open[2];
        for (int c = 0; c < CELLS; c++) {
            if ((wr >> c & 1) != 0) fence(g, x0 + c % N * S, y0 + c / N * S, 1, S);
            if ((wd >> c & 1) != 0) fence(g, x0 + c % N * S, y0 + c / N * S, 2, S);
        }
        if (phase == P_SHOW && !passed && lastWall >= 0) {
            // the move just made: where the piece came from, and its fence in the seat's colour
            g.setColor(COL[own[lastP]]);
            fence(g, x0 + (lastWall >> 2) % N * S, y0 + (lastWall >> 2) / N * S, lastWall & 3, S);
            g.drawRect(x0 + lastFrom % N * S + 10, y0 + lastFrom / N * S + 10, S - 20, S - 20);
        }
        for (int p = 0; p < np; p++) piece(g, kind[p], own[p], x0 + pos[p] % N * S + S / 2, y0 + pos[p] / N * S + S / 2, 9);
        String s = null;
        int color = Arcade.SUB;
        if (phase == P_PLACE) {
            s = mine ? (why == 2 ? "빈칸에만 놓을 수 있어요" : "네모를 놓을 칸을 골라요") : who(turn) + " 네모를 놓고 있어요";
            if (mine) cursor(g, x0, y0, cur, 3);
        } else if (phase == P_PICK) {
            s = "움직일 말을 골라요";
            cursor(g, x0, y0, pos[selP], 3);
        } else if (phase == P_DEST || phase == P_WALL) {
            int to = dst[selD], px = x0 + to % N * S, py = y0 + to / N * S;
            cursor(g, x0, y0, pos[selP], 1);
            if (phase == P_DEST) {
                // every stop: a dot, hollow where the way there breaks a fence
                g.setColor(Arcade.ACCENT);
                for (int i = 0; i < nd; i++) {
                    int dx = x0 + dst[i] % N * S + S / 2 - 3, dy = y0 + dst[i] / N * S + S / 2 - 3;
                    if (dbrk[i] == 0) g.fillRect(dx, dy, 7, 7);
                    else g.drawRect(dx, dy, 6, 6);
                }
                s = dbrk[selD] != 0 ? "울타리를 부수고 가는 칸이에요" : "갈 칸을 골라요";
            } else {
                g.setColor(WARN);
                for (int d = 0; d < 4; d++) if (d != selW && (dsides[selD] >> d & 1) != 0) fence(g, px, py, d, S);
                g.setColor(Arcade.ACCENT);
                fence(g, px, py, selW, S);
                s = why == 1 ? "그쪽에는 세울 수 없어요" : "울타리를 세울 쪽을 골라요";
            }
            cursor(g, x0, y0, to, 3);
        } else if (phase == P_THINK) {
            s = who(turn) + " 생각하고 있어요";
        } else if (phase == P_SHOW || phase == P_END) {
            s = stuck ? "섞인 땅의 말이 다 묶였어요" : ended ? "땅이 모두 나뉘었어요" : passed ? who(turn) + " 움직일 수 없어요" : who(turn) + (lastBroke ? " 울타리를 부쉈어요" : " 울타리를 세웠어요");
            color = ended ? GOOD : Arcade.TEXT;
        }
        if (why > 0) color = BAD;
        status(g, s, w, bottom, color);
    }

    private static void cursor(Graphics g, int x0, int y0, int c, int t) {
        g.setColor(Arcade.ACCENT);
        frame(g, x0 + c % N * S + 1, y0 + c / N * S + 1, S - 1, S - 1, t);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "말을 움직이고 울타리를 세워서", "땅을 나눠 가져요", "울타리로 막힌 땅에", "내 말만 있으면 내 땅이에요", "땅이 넓은 쪽이 이겨요"},
            {"말 움직이기", "네모는 곧게 한두 칸 가요", "동그라미는 한 칸 가거나", "한 칸 가서 옆으로 한 칸 가요", "울타리와 말은 못 넘어요"},
            {"울타리 세우기", "움직인 다음에는 꼭", "멈춘 칸의 한쪽에 세워요", "판의 바깥 테두리에는", "세울 수 없어요", "말은 제자리에 못 있어요"},
            {"끝과 점수", "땅마다 한 사람 말만 남으면", "끝나요", "내 말이 있는 땅의 칸 수가", "점수예요", "같으면 가장 큰 땅을 견줘요"},
            {"셋이서 할 때", "네모 하나, 동그라미 하나로 해요", "한 사람에 한 번씩", "울타리를 밟고 지나가서", "없앨 수 있어요", "이름 앞 빨간 줄이 그 기회예요"},
            {"키와 시간", "4 6 으로 말과 칸을 골라요", "2 4 6 8 로 울타리 쪽을 골라요", "5 나 # 으로 정해요", "* 로 한 단계 돌아가요", "한 차례는 40초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        // A square and its stops, a fence, a circle and its stops.
        int c = 18, x0 = cx - 4 * c, y0 = y + 2;
        g.setColor(Arcade.WHITE);
        g.fillRect(x0, y0, 8 * c, 3 * c);
        g.setColor(0xD8DCE2);
        for (int i = 0; i <= 8; i++) g.drawLine(x0 + i * c, y0, x0 + i * c, y0 + 3 * c);
        for (int i = 0; i <= 3; i++) g.drawLine(x0, y0 + i * c, x0 + 8 * c, y0 + i * c);
        g.setColor(Arcade.TEXT);
        fence(g, x0 + 2 * c, y0 + c, 1, c);
        piece(g, SQUARE, 0, x0 + c / 2, y0 + c + c / 2, 5);
        piece(g, CIRCLE, 1, x0 + 6 * c + c / 2, y0 + c + c / 2, 5);
        g.setColor(Arcade.ACCENT);
        for (int i = 1; i <= 2; i++) g.fillRect(x0 + i * c + c / 2 - 2, y0 + c + c / 2 - 2, 5, 5);
        g.setColor(COL[1]);
        for (int i = 0; i < 9; i++) if (i != 4) g.fillRect(x0 + (5 + i % 3) * c + c / 2 - 2, y0 + i / 3 * c + c / 2 - 2, 5, 5);
        return 3 * c + 6;
    }
}
