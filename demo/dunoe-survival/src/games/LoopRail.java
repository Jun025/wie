/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 한 바퀴 철길 (G32), the person against one bot, on a board 6 wide and 7 deep. Two 역 tiles lie side by
 * side from the start, a straight piece of track through both. The two sides share sixteen 철길 tiles, each
 * straight on one face and bent on the other, and lay them in turn: one to three a turn, either face, turned
 * any way. Several tiles of one turn lie in one line, side by side, and one of them beside a tile already
 * down; the track need not join up at that moment. The loop is complete when every tile on the board lies
 * on one track that leaves the 역 and comes back to it. Whoever lays the tile that completes it wins.
 *
 * At the start of a turn the mover may say 불가능 instead: then the other side has to complete the loop
 * with the tiles left, as many as it takes. It does = it wins; it cannot = the caller wins. When all sixteen
 * are down and there is no loop, whoever laid last loses. A turn is 60 s; when it runs out one tile, as held,
 * goes on the first empty square beside a tile (or the turn just ends, if a tile was laid).
 *
 * The bots ask one question of the board: can it still be closed with the tiles left, and with how few
 * (ask, answer). The search walks the track out of the 역: over tiles that are down it just follows, on an
 * empty square it tries a tile each of the three ways on, and it deepens one tile at a time, so the first
 * loop it finds is a shortest one. Steps are counted, never the clock: within the level's budget the answer
 * is 닫힌다 (with the tiles), 못 닫는다 (every way tried, so certain) or 모른다. A shortest loop is kept while
 * the tiles laid stay on it. Every bot closes the loop when three tiles in a line do it, and says 불가능 when
 * it is certain. Otherwise 쉬움 lays one tile somewhere beside the track, turned at random (of six tries the
 * first that agrees with its neighbours). 보통 lays tiles of its shortest loop, a run after which no three
 * tiles in a line close it. 어려움 reads on: over the tiles its loop still needs it works out, for every set
 * of them left, whether the side to move wins (ten tiles or fewer; beyond that it leaves a multiple of four),
 * and lays a run that leaves the other side a losing set. On 모른다 a bot lays as 쉬움 does.
 *
 * Unlike the plan: the board's size, the round with no loop and the turn clock are the plan's own choices,
 * kept. Added here: the first tile of a turn is the one beside a tile down and each further one extends the
 * line (any legal set can be laid in such an order); 불가능 takes two presses of 0; while proving, 5 on a
 * tile laid in the proof takes it back, 0 twice gives up and the clock is 120 s; 쉬움's random tile is not
 * laid against its neighbours when one of six tries fits; 어려움's reading is over one shortest loop; and when
 * no run of their loop will do (every one lets the other side close, or 어려움 reads a loss), 보통 and 어려움 try
 * up to four single tiles off the loop and lay the first that leaves the board closable with more than three
 * tiles to go. Without that, 어려움 against 어려움 was the same six tiles every round and the side laying first
 * won all 100 (now 81, ../../test/LoopRailCheck).
 */

import javax.microedition.lcdui.Graphics;

final class LoopRail extends Game {
    static final int W = 6, H = 7, N = W * H, TILES = 16, MOST = 3, DPMAX = 10;
    static final int TURN_T = 600, PROVE_T = 1200, LAY_T = 6, CALL_T = 25, DONE_T = 45, ARM_T = 50, MSG_T = 25;
    /** One think() does at most this much: search steps, or sets of the reading (a set counts as SET steps). */
    static final int SLICE = 24, SET = 4;
    /**
     * Per level: the search steps one question may take before the answer is 모른다. Measured on the emulator: about a
     * hundred steps a millisecond, so 어려움's whole question is a little over a tenth of a second of thinking. The budgets
     * are that small for a host twenty times slower, where it is still a few seconds.
     */
    static final int[] BUDGET = {1500, 5000, 12000};
    /** When no run of the loop will do, 보통 and 어려움 try this many single tiles off it, each with a question of BUDGET / ASIDE steps. */
    static final int ASIDE = 4;
    /** A tile is the ways out of it, a bit each: up 1, right 2, down 4, left 8. Straight is 5 or 10, bent is one of BENT. */
    static final int[] BIT = {1, 2, 4, 8}, BENT = {3, 6, 12, 9}, DIR = {-1, 0, 1, -1, 2, -1, -1, -1, 3}, TRY = {0, 1, 3};
    /** The square next to a square, up, right, down, left; -1 off the board. */
    static final int[][] NB = new int[N][4];
    static {
        for (int i = 0; i < N; i++) {
            NB[i][0] = i >= W ? i - W : -1;
            NB[i][1] = i % W + 1 < W ? i + 1 : -1;
            NB[i][2] = i + W < N ? i + W : -1;
            NB[i][3] = i % W > 0 ? i - 1 : -1;
        }
    }
    static final int P_TURN = 0, P_LAY = 1, P_CALL = 2, P_PROVE = 3, P_DONE = 4, P_END = 5;
    static final int W_LOOP = 0, W_PROVED = 1, W_FAILED = 2, W_OUT = 3;
    /** What is known of the board: nothing (or the search is running), it closes, it cannot, the budget ran out. */
    static final int STALE = 0, YES = 1, NO = 2, UNKNOWN = 3;
    static final int M_TAKEN = 1, M_APART = 2, M_LINE = 3, M_LATE = 4, M_NONE = 5;
    static final String[] MSG = {null, "빈칸에만 놓을 수 있어요", "놓인 타일 옆에 놓아야 해요", "한 줄로 나란히 놓아야 해요", "불가능은 놓기 전에만 말해요", "남은 타일이 없어요"};
    private static final int FAIL = 0, HEAD = 1, REACHED = 2;
    private static final int J_TURN = 0, J_PROVE = 1;
    private static final int S_START = 0, S_ASSESS = 1, S_DECIDE = 2, S_CLOSE = 3, S_READ = 4, S_EVAL = 5, S_SAFE = 6, S_ASIDE = 7;

    /** The board: 0 = empty, else the tile's ways out. The two 역 squares (left, right), tiles in hand, per seat the tiles it laid. */
    final int[] mask = new int[N], laid = new int[2];
    int stA, stB, left, turn, first, phase, wait, winner, why, caller, foul;
    /** This turn's tiles and the turn before's; the tiles laid while proving; the finished loop, from the 역 around. */
    final int[] now = new int[MOST], prev = new int[MOST], loop = new int[TILES + 2];
    final boolean[] proof = new boolean[N];
    int nnow, nprev, nloop;
    boolean proving;

    // The person: the cursor, the tile in hand (face 0 straight, 1 bent, and how it is turned), 불가능 armed, a message.
    int cur, face, rot, arm, msg, msgT;

    // What is known: the answer, whose level's search gave it, and a shortest loop (the tiles still to lay, in the order of the walk).
    int verdict, certBy, solM, solN;
    final int[] solMask = new int[N], solAt = new int[TILES];

    // The search, on a copy of the board: per depth the empty square at the head of the walk, the way the walk came, the next way to try.
    final int[] sm = new int[N], cnt = new int[N], vl = new int[N], hc = new int[TILES + 2], hd = new int[TILES + 2], ho = new int[TILES + 2], vtop = new int[TILES + 2];
    final boolean[] vis = new boolean[N];
    int sr, sk, nv, need, forced, spent, budget, work, lim;
    boolean found, legalOnly, asking;

    // The bot's job: what it is for, where it stands, the tiles it is about to lay.
    private int job, stage;
    final int[] plan = new int[TILES], planMask = new int[TILES];
    int pn, pi;
    // The runs of one to three tiles of the shortest loop, the ones that may be laid now, and the reading over the sets left.
    final int[] ix = new int[N], sc = new int[TILES], rBits = new int[5 * TILES], rAdj = new int[5 * TILES], rAt = new int[5 * TILES], rDir = new int[5 * TILES],
        rLen = new int[5 * TILES], cand = new int[5 * TILES];
    final boolean[] rTouch = new boolean[5 * TILES];
    final byte[] win = new byte[1 << DPMAX];
    int nr, nc, ci, rem, best, bestScore, tries, npn;
    final int[] keep = new int[MOST], keepMask = new int[MOST];

    int id() {
        return 32;
    }

    int tags() {
        return tags(SPACE, 0, BUNDLE2);
    }

    String name() {
        return "한 바퀴 철길";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.PAPER_DIM);
        g.fillRect(cx - 9, cy - 5, 18, 3);
        g.fillRect(cx - 9, cy + 5, 18, 3);
        g.fillRect(cx - 9, cy - 5, 3, 13);
        g.fillRect(cx + 6, cy - 5, 3, 13);
        g.setColor(Ui.ACCENT);
        g.fillRect(cx - 4, cy - 9, 8, 5);
    }

    // ---- the rules ----
    /** Whether n squares (and one more, if it is a square) lie in one line, side by side. */
    static boolean line(int[] c, int n, int more) {
        int a = more >= 0 ? more : c[0], lo = a, hi = a, k = more >= 0 ? n + 1 : n;
        boolean row = true, col = true;
        for (int i = 0; i < n; i++) {
            lo = Math.min(lo, c[i]);
            hi = Math.max(hi, c[i]);
            row &= c[i] / W == a / W;
            col &= c[i] % W == a % W;
        }
        return row && hi - lo == k - 1 || col && hi - lo == (k - 1) * W;
    }

    /** Whether every tile on board m lies on one loop through the 역 (a on the left, b on the right). */
    static boolean complete(int[] m, int a, int b) {
        int tiles = 0, c = b, d = 1, seen = 2;
        for (int i = 0; i < N; i++) if (m[i] != 0) tiles++;
        for (;;) {
            int n = NB[c][d];
            if (n < 0 || (m[n] & BIT[d ^ 2]) == 0) return false;
            if (n == a) return d == 1 && seen == tiles;
            if (n == b || ++seen > tiles) return false;
            d = DIR[m[n] & ~BIT[d ^ 2]];
            c = n;
        }
    }

    boolean touches(int c) {
        for (int d = 0; d < 4; d++) if (NB[c][d] >= 0 && mask[NB[c][d]] != 0) return true;
        return false;
    }

    /** 0 if a tile may be laid on c now, else why not: the square is taken, it is beside no tile, it is off this turn's line. */
    int cannot(int c) {
        if (mask[c] != 0) return M_TAKEN;
        if (proving || nnow == 0) return touches(c) ? 0 : M_APART;
        return line(now, nnow, c) ? 0 : M_LINE;
    }

    /** Whether tile m on c agrees with the tiles around it and the board's edge: every way out of it is met, and every way in. */
    boolean fits(int c, int m) {
        for (int s = 0; s < 4; s++) {
            int q = NB[c][s];
            boolean out = (m & BIT[s]) != 0;
            if (q < 0 ? out : mask[q] != 0 && out != ((mask[q] & BIT[s ^ 2]) != 0)) return false;
        }
        return true;
    }

    /** The tile in the person's hand, as its ways out. */
    int held() {
        return face == 0 ? (rot & 1) == 0 ? 10 : 5 : BENT[rot];
    }

    // ---- the flow ----
    void begin() {
        for (int i = 0; i < N; i++) {
            mask[i] = solMask[i] = 0;
            proof[i] = false;
        }
        int r = rnd.nextInt() >>> 4; // not nextInt(3): its first draw barely changes from one small seed to the next
        stA = (2 + r % 3) * W + 1 + r / 3 % 3;
        stB = stA + 1;
        mask[stA] = mask[stB] = 10;
        first = turn = r / 9 & 1;
        left = TILES;
        laid[0] = laid[1] = nprev = nloop = face = rot = arm = msg = msgT = foul = work = spent = why = 0;
        winner = caller = -1;
        verdict = STALE;
        proving = false;
        cur = stB + 1;
        startTurn();
    }

    /** The mover's turn begins: a job for a bot, the clock for the person. */
    void startTurn() {
        nnow = arm = 0;
        phase = P_TURN;
        time = full = 0;
        if (bot[turn] >= 0) {
            job = J_TURN;
            stage = S_START;
            busy = true;
        } else {
            clock(TURN_T);
        }
    }

    private void endTurn() {
        System.arraycopy(now, 0, prev, 0, nprev = nnow);
        turn = 1 - turn;
        startTurn();
    }

    /** Seat s lays tile m on c: the loop is complete, or the tiles are out, or the turn's three are down, or it goes on. */
    void lay(int s, int c, int m) {
        mask[c] = m;
        left--;
        laid[s]++;
        if (verdict == YES && solMask[c] == m) {
            solMask[c] = 0;
            solM--;
        } else {
            verdict = STALE;
        }
        if (proving) proof[c] = true;
        else now[nnow++] = c;
        sound(Sound.MOVE);
        if (complete(mask, stA, stB)) end(s, proving ? W_PROVED : W_LOOP);
        else if (proving) return;
        else if (left == 0) end(1 - s, W_OUT);
        else if (nnow == MOST) endTurn();
    }

    /** Seat s says 불가능: after a moment the other side has to complete the loop. */
    void call(int s) {
        caller = s;
        phase = P_CALL;
        wait = CALL_T;
        time = full = arm = 0;
        sound(Sound.TOGGLE);
    }

    void end(int w, int y) {
        winner = w;
        why = y;
        phase = P_DONE;
        wait = DONE_T;
        time = full = arm = nloop = 0;
        if (y <= W_PROVED) {
            int c = stB, d = 1;
            do {
                loop[nloop++] = c;
                c = NB[c][d];
                d = DIR[mask[c] & ~BIT[d ^ 2]];
            } while (c != stB);
        }
        sound(w == 0 ? Sound.BIG : Sound.OVER);
        if (w == 0) buzz(60);
    }

    private void say(int m) {
        msg = m;
        msgT = MSG_T;
        sound(Sound.BAD);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        boolean mine = phase == P_TURN && turn == 0, prove = phase == P_PROVE && caller == 1;
        if (!mine && !prove) return;
        // 불가능 (and giving a proof up) takes two presses of 0 in a row: the first only arms it, any other key disarms.
        boolean sure = code == '0' && arm > 0;
        arm = 0;
        if (code == '0') {
            if (mine && nnow > 0) say(M_LATE);
            else if (!sure) arm = ARM_T;
            else if (mine) call(0);
            else end(1, W_FAILED);
        } else if (code == '*') {
            face ^= 1;
            sound(Sound.TOGGLE);
        } else if (code == '#') {
            rot = rot + 1 & 3;
            sound(Sound.TOGGLE);
        } else if (act == SOFT) {
            if (mine && nnow > 0) endTurn();
        } else if (act == FIRE) {
            if (prove && proof[cur]) { // a tile of the proof comes back to the hand
                mask[cur] = 0;
                proof[cur] = false;
                left++;
                laid[0]--;
                sound(Sound.TOGGLE);
            } else if (left == 0) {
                say(M_NONE);
            } else if (cannot(cur) != 0) {
                say(cannot(cur));
            } else {
                lay(0, cur, held());
            }
        } else if (act == UP || act == DOWN || act == LEFT || act == RIGHT) {
            int to = NB[cur][act == UP ? 0 : act == RIGHT ? 1 : act == DOWN ? 2 : 3];
            if (to >= 0) cur = to;
        }
    }

    void tick() {
        if (arm > 0) arm--;
        if (msgT > 0 && --msgT == 0) msg = 0;
        if (phase == P_TURN) { // the person's: a bot's turn is a job
            if (!timeUp()) return;
            if (nnow == 0) {
                int c = 0;
                while (mask[c] != 0 || !touches(c)) c++;
                lay(0, c, held());
            }
            if (phase == P_TURN && turn == 0) endTurn();
        } else if (phase == P_LAY) {
            if (--wait > 0) return;
            if (cannot(plan[pi]) != 0) {
                foul++; // never: a bot's tiles are laid by the same rule as the person's
                pi = pn;
            } else {
                lay(proving ? 1 - caller : turn, plan[pi], planMask[pi]);
                pi++;
            }
            if (phase != P_LAY) return;
            if (pi < pn) wait = LAY_T;
            else if (proving) end(caller, W_FAILED);
            else endTurn();
        } else if (phase == P_CALL) {
            if (--wait > 0) return;
            proving = true;
            phase = P_PROVE;
            if (bot[1 - caller] >= 0) {
                job = J_PROVE;
                stage = S_START;
                busy = true;
            } else {
                clock(PROVE_T);
            }
        } else if (phase == P_PROVE) {
            if (timeUp()) end(caller, W_FAILED);
        } else if (phase == P_DONE && --wait == 0) {
            phase = P_END;
            over = true;
        }
    }

    // ---- the search: can the board be closed with the tiles left ----
    /**
     * Sets the search board: the board and n tiles more. Counts, per empty square, the ways out of tiles that point into it
     * (forced = how many empty squares are pointed into: each needs a tile), and walks out of the 역 as far as tiles lead.
     * FAIL = it can never close (a way out meets the edge or a tile's blind side, three point into one square, a track
     * closed on itself without the 역); else the walk stands before its first empty square (HEAD) or is back (REACHED).
     */
    private int prep(int[] cells, int[] masks, int n) {
        for (int i = 0; i < N; i++) {
            sm[i] = mask[i];
            cnt[i] = 0;
            vis[i] = false;
        }
        for (int i = 0; i < n; i++) sm[cells[i]] = masks[i];
        forced = need = nv = sk = 0;
        found = false;
        for (int c = 0; c < N; c++) {
            if (sm[c] == 0) continue;
            need++;
            for (int d = 0; d < 4; d++) {
                if ((sm[c] & BIT[d]) == 0) continue;
                int q = NB[c][d];
                if (q < 0 || sm[q] != 0 && (sm[q] & BIT[d ^ 2]) == 0) return FAIL;
                if (sm[q] != 0) continue;
                if (cnt[q]++ == 0) forced++;
                if (cnt[q] > 2) return FAIL;
            }
        }
        for (int c = 0; c < N; c++) { // a track closed on itself without the 역 never joins the loop
            if (sm[c] == 0 || c == stA || c == stB) continue;
            int at = c, d = DIR[sm[c] & -sm[c]];
            while (sm[NB[at][d]] != 0) {
                at = NB[at][d];
                if (at == c) return FAIL;
                if (at == stA || at == stB) break;
                d = DIR[sm[at] & ~BIT[d ^ 2]];
            }
        }
        need -= 2;
        return advance(stB, 1, 0);
    }

    /** Follows the track out of square c the way d over tiles that are down, to the empty square that becomes the head at depth k. */
    private int advance(int c, int d, int k) {
        for (;;) {
            int n = NB[c][d];
            if (n < 0) return FAIL;
            if (sm[n] == 0) {
                hc[k] = n;
                hd[k] = d;
                ho[k] = 0;
                return HEAD;
            }
            if ((sm[n] & BIT[d ^ 2]) == 0) return FAIL;
            if (n == stA) return d == 1 ? REACHED : FAIL;
            if (vis[n] || n == stB) return FAIL;
            vis[n] = true;
            vl[nv++] = n;
            d = DIR[sm[n] & ~BIT[d ^ 2]];
            c = n;
        }
    }

    /**
     * One step: the next way on for the tile at the head of the walk, or a step back. True when the search with at most
     * sr tiles is over: found says whether a loop was (its sk tiles are hc[], as sm[] has them).
     */
    private boolean step() {
        spent++;
        work++;
        int k = sk;
        if (ho[k] == 3) {
            if (k == 0) return true;
            sk = k - 1;
            unplace(k - 1);
            return false;
        }
        int n = hc[k], d = hd[k], e = d + TRY[ho[k]++] & 3, m = BIT[d ^ 2] | BIT[e], q = NB[n][e];
        if (q < 0) return false;
        for (int s = 0; s < 4; s++) { // a tile beside the head that points into it has to be met
            int p = NB[n][s];
            if (p >= 0 && sm[p] != 0 && (sm[p] & BIT[s ^ 2]) != 0 && (m & BIT[s]) == 0) return false;
        }
        sm[n] = m;
        forced--;
        if (sm[q] == 0 && cnt[q]++ == 0) forced++;
        vtop[k] = nv;
        int r = advance(n, e, k + 1);
        if (r == REACHED && forced == 0 && nv == need && (!legalOnly || line(hc, k + 1, -1))) {
            sk = k + 1;
            found = true;
            return true;
        }
        if (r != HEAD || forced > sr - k - 1) unplace(k);
        else sk = k + 1;
        return false;
    }

    private void unplace(int k) {
        int n = hc[k], q = NB[n][DIR[sm[n] & ~BIT[hd[k] ^ 2]]];
        if (sm[q] == 0 && --cnt[q] == 0) forced--;
        sm[n] = 0;
        forced++;
        while (nv > vtop[k]) vis[vl[--nv]] = false;
    }

    /** Starts the question: can the board (and the first n tiles of the plan, as if laid) be closed with the tiles left, and with how few. b steps at most. */
    void ask(int b, int n) {
        budget = b;
        spent = 0;
        legalOnly = false;
        lim = left - n;
        verdict = prep(plan, planMask, n) != HEAD || forced > lim ? NO : STALE;
        sr = forced;
    }

    /** Up to n steps of the question; true once verdict is the answer (YES: solM tiles, solAt and solMask). */
    boolean answer(int n) {
        for (int i = 0; i < n && verdict == STALE; i++) {
            if (!step()) {
                if (spent >= budget) verdict = UNKNOWN;
                continue;
            }
            if (found) {
                for (int j = 0; j < N; j++) solMask[j] = 0;
                solN = solM = sk;
                for (int j = 0; j < sk; j++) solMask[solAt[j] = hc[j]] = sm[hc[j]];
                verdict = YES;
            } else if (++sr > lim) {
                verdict = NO;
            } else {
                ho[0] = 0; // the same walk again, one tile more allowed
            }
        }
        return verdict != STALE;
    }

    // ---- the bots ----
    boolean think() {
        int s = job == J_PROVE ? 1 - caller : turn, lv = bot[s];
        if (stage == S_START) {
            if (verdict == YES && certBy == lv) {
                stage = S_DECIDE;
            } else {
                ask(BUDGET[lv], 0);
                certBy = lv;
                stage = S_ASSESS;
            }
        } else if (stage == S_ASSESS) {
            if (answer(SLICE)) stage = S_DECIDE;
        } else if (stage == S_DECIDE) {
            return decide(s, lv);
        } else if (stage == S_CLOSE) {
            for (int i = 0; i < SLICE; i++) {
                if (!step()) continue;
                if (!found) return pick(lv);
                for (pn = 0; pn < sk; pn++) planMask[pn] = sm[plan[pn] = hc[pn]];
                return go();
            }
        } else if (stage == S_READ) {
            // win[set] = whether the side to move wins when just this set of the loop's tiles is left: it lays a run
            // that is the whole set, or one that leaves a losing set. A set only hangs on smaller ones, so in order.
            int all = (1 << solM) - 1;
            for (int i = 0; i < SLICE / SET && rem <= all; i++, rem++) {
                byte w = 0;
                for (int j = 0; j < nr && w == 0; j++) {
                    int b = rBits[j];
                    if ((b & ~rem) == 0 && (rTouch[j] || (rAdj[j] & ~rem) != 0) && (b == rem || win[rem & ~b] == 0)) w = 1;
                }
                win[rem] = w;
                work += SET;
            }
            if (rem > all) stage = S_EVAL;
        } else if (stage == S_EVAL) {
            int top = lv == HARD ? 3 : 2;
            if (ci == nc || bestScore == top) {
                run(best);
                if (bestScore == top || left <= MOST + 1) return go();
                // no run of the loop will do: a tile off it may, and the run stays in reserve
                for (npn = 0; npn < pn; npn++) {
                    keep[npn] = plan[npn];
                    keepMask[npn] = planMask[npn];
                }
                tries = ASIDE;
                asking = false;
                stage = S_ASIDE;
                return false;
            }
            int j = cand[ci], more = solM - rLen[j];
            run(j);
            if (more > MOST || prep(plan, planMask, pn) != HEAD) {
                rate(j, true, lv);
            } else { // could the other side close at once: is there a loop of three tiles or fewer more, in a line
                sr = Math.min(MOST, left - pn);
                legalOnly = true;
                stage = S_SAFE;
            }
        } else if (stage == S_SAFE) {
            for (int i = 0; i < SLICE; i++) {
                if (!step()) continue;
                rate(cand[ci], !found, lv);
                stage = S_EVAL;
                break;
            }
        } else if (asking) {
            // The tile off the loop is taken when the board still closes with it and the other side cannot close at once
            // (more than three tiles to go); 어려움 also wants the count to go a multiple of four.
            // ponytail: the count, not the reading over the sets: that would be a table per try
            if (!answer(SLICE)) return false;
            asking = false;
            if (verdict == YES && solM > MOST) {
                verdict = STALE; // the loop kept is of the board with this tile on it, which lay() would not know
                pn = 1;
                return go();
            }
        } else if (tries-- == 0) {
            verdict = STALE;
            for (pn = 0; pn < npn; pn++) {
                plan[pn] = keep[pn];
                planMask[pn] = keepMask[pn];
            }
            return go();
        } else if (stray()) {
            ask(BUDGET[lv] / ASIDE, 1);
            asking = true;
        }
        return false;
    }

    /** A tile into plan[0]: a random empty square beside the tiles down, either face, turned at random. Whether it agrees with its neighbours. */
    private boolean stray() {
        int n = 0;
        for (int i = 0; i < N; i++) if (mask[i] == 0 && touches(i)) n++;
        int k = rnd.nextInt(n), c = -1, r = rnd.nextInt(6);
        while (k >= 0) if (mask[++c] == 0 && touches(c)) k--;
        plan[0] = c;
        planMask[0] = r < 4 ? BENT[r] : r == 4 ? 5 : 10;
        return fits(c, planMask[0]);
    }

    /** The answer is in: what the bot does with it. True when the job is done. */
    private boolean decide(int s, int lv) {
        if (job == J_PROVE) {
            if (verdict != YES) {
                end(caller, W_FAILED);
                return true;
            }
            gather();
            phase = P_LAY;
            pi = 0;
            wait = LAY_T;
            return true;
        }
        if (verdict == NO) {
            call(s);
            return true;
        }
        if (verdict == YES && solM <= Math.min(MOST, left)) {
            gather();
            if (line(plan, pn, -1)) return go();
            prep(null, null, 0); // these tiles are not in a line: another loop as short may be
            sr = Math.min(MOST, left);
            legalOnly = true;
            stage = S_CLOSE;
            return false;
        }
        return pick(lv);
    }

    /** The loop is not closed this turn: 쉬움 (and a bot that does not know) lays a tile at random, the others look through the runs of their loop. */
    private boolean pick(int lv) {
        if (lv == EASY || verdict != YES) {
            for (int t = 0; t < 6 && !stray(); t++) {}
            pn = 1;
            return go();
        }
        // The tiles the loop still needs, numbered, and every run of one to three of them: its tiles, the loop's tiles beside it,
        // whether it lies beside a tile that is down.
        int m = 0;
        for (int i = 0; i < N; i++) ix[i] = -1;
        for (int i = 0; i < solN; i++) if (solMask[solAt[i]] != 0) ix[sc[m] = solAt[i]] = m++;
        nr = nc = ci = 0;
        for (int i = 0; i < m; i++) {
            for (int d = 1; d <= 2; d++) {
                int c = sc[i], bits = 0, adj = 0;
                boolean touch = false;
                for (int len = 1; len <= MOST && c >= 0 && ix[c] >= 0; len++, c = NB[c][d]) {
                    bits |= 1 << ix[c];
                    for (int k = 0; k < 4; k++) {
                        int q = NB[c][k];
                        if (q >= 0 && mask[q] != 0) touch = true;
                        else if (q >= 0 && ix[q] >= 0) adj |= 1 << ix[q];
                    }
                    if (len == 1 && d == 2) continue; // the single tile is listed once
                    rBits[nr] = bits;
                    rAdj[nr] = adj & ~bits;
                    rTouch[nr] = touch;
                    rAt[nr] = sc[i];
                    rDir[nr] = d;
                    rLen[nr] = len;
                    if (touch) cand[nc++] = nr;
                    nr++;
                }
            }
        }
        for (int i = nc - 1; i > 0; i--) { // equal runs are taken in a different order every time
            int j = rnd.nextInt(i + 1), t = cand[i];
            cand[i] = cand[j];
            cand[j] = t;
        }
        best = cand[0];
        bestScore = -1;
        rem = 1;
        stage = lv == HARD && solM <= DPMAX ? S_READ : S_EVAL;
        return false;
    }

    /** Run j is safe or not (the other side cannot close at once); 어려움 also asks whether it leaves a losing set. */
    private void rate(int j, boolean safe, int lv) {
        // ponytail: past DPMAX tiles the reading is only the count left (a multiple of four); the table would be 2^tiles sets
        boolean good = lv == HARD && (solM <= DPMAX ? win[(1 << solM) - 1 & ~rBits[j]] == 0 : (solM - rLen[j]) % 4 == 0);
        int score = (safe ? 2 : 0) + (good ? 1 : 0);
        if (score > bestScore) {
            bestScore = score;
            best = j;
        }
        ci++;
    }

    /** The loop's tiles still to lay into the plan, in the order of the walk. */
    private void gather() {
        pn = 0;
        for (int i = 0; i < solN; i++) {
            if (solMask[solAt[i]] == 0) continue;
            plan[pn] = solAt[i];
            planMask[pn++] = solMask[solAt[i]];
        }
    }

    /** Run j's tiles into the plan. */
    private void run(int j) {
        int c = rAt[j];
        for (pn = 0; pn < rLen[j]; pn++, c = NB[c][rDir[j]]) planMask[pn] = solMask[plan[pn] = c];
    }

    /**
     * Lays the plan (three tiles in a line at most): the tile beside a tile that is down first, then along the line to its
     * end, then the ones before it, nearest first. True, as the job is done with this.
     */
    private boolean go() {
        for (int i = 1; i < pn; i++) {
            for (int j = i; j > 0 && plan[j] < plan[j - 1]; j--) swap(j, j - 1);
        }
        int t = 0;
        while (t < pn - 1 && !touches(plan[t])) t++;
        for (int a = 0, b = pn - 1; a < b; a++, b--) swap(a, b);
        for (int a = 0, b = pn - t - 1; a < b; a++, b--) swap(a, b);
        phase = P_LAY;
        pi = 0;
        wait = LAY_T;
        return true;
    }

    private void swap(int a, int b) {
        int c = plan[a], u = planMask[a];
        plan[a] = plan[b];
        planMask[a] = planMask[b];
        plan[b] = c;
        planMask[b] = u;
    }

    // ---- result ----
    String soft() {
        return bot[0] < 0 && phase == P_TURN && turn == 0 && nnow > 0 ? "차례 끝" : null;
    }

    String round() {
        return "남은 " + left;
    }

    int place(int seat) {
        return seat == winner ? 1 : 2;
    }

    String note(int seat) {
        return laid[seat] + "개 놓음";
    }

    int score() {
        return winner == 0 ? 1 : 0;
    }

    String scoreText(int v) {
        return v + "승";
    }

    // ---- painting ----
    private static final int C = 34, SX = 207;

    /** A tile's track in a square of side c with its corner at (x, y). */
    private static void rails(Graphics g, int x, int y, int c, int m) {
        int h = c / 2;
        if ((m & 1) != 0) g.fillRect(x + h - 3, y + 1, 6, h);
        if ((m & 2) != 0) g.fillRect(x + h, y + h - 3, c - h + 1, 6);
        if ((m & 4) != 0) g.fillRect(x + h - 3, y + h, 6, c - h + 1);
        if ((m & 8) != 0) g.fillRect(x + 1, y + h - 3, h, 6);
        g.fillRect(x + h - 3, y + h - 3, 6, 6);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && (phase == P_TURN && turn == 0 || phase == P_PROVE && caller == 1), done = phase >= P_DONE && why <= W_PROVED;
        g.setColor(Ui.LINE);
        g.fillRect(0, top, W * C + 1, H * C + 1);
        for (int i = 0; i < N; i++) {
            int x = i % W * C, y = top + i / W * C, floor = i == stA || i == stB ? Ui.KIND_BG[5] : proof[i] ? Ui.GOOD_BG : Ui.CARD;
            for (int j = 0; phase <= P_LAY && j < nprev; j++) if (prev[j] == i) floor = Ui.TRAIL;
            for (int j = 0; phase <= P_LAY && j < nnow; j++) if (now[j] == i) floor = Ui.TRAIL_END;
            g.setColor(floor);
            g.fillRect(x + 1, y + 1, C - 1, C - 1);
            if (mask[i] == 0) continue;
            g.setColor(done ? GOOD : Ui.PAPER_DIM);
            rails(g, x, y, C, mask[i]);
            if (i != stA && i != stB) continue;
            g.setColor(Ui.ACCENT); // the 역: a platform beside the track
            g.fillRect(x + 6, y + 4, C - 11, 7);
        }
        if (done && nloop > 0) { // the train goes round
            int at = loop[phase == P_DONE ? (DONE_T - wait) % nloop : 0];
            g.setColor(Ui.ACCENT);
            g.fillArc(at % W * C + C / 2 - 6, top + at / W * C + C / 2 - 6, 13, 13, 0, 360);
        }
        if (mine) {
            int x = cur % W * C, y = top + cur / W * C;
            g.setColor(Ui.ACCENT);
            if (left > 0 && cannot(cur) == 0) rails(g, x, y, C, held()); // the tile in hand shows only where it may go
            frame(g, x + 1, y + 1, C - 1, C - 1, 2);
        }

        // The column: the other side on top, the person at the bottom (the mover on a raised floor), the tiles left between them.
        int x = SX + 16;
        if (phase <= P_LAY) Ui.pill(g, SX, top + (turn == 1 ? 0 : 196), 33, 36, Ui.RAISED);
        face(g, 1, x, top + 11, 8);
        g.drawString(laid[1] + "개", x, top + 22, TC);
        face(g, 0, x, top + 207, 8);
        g.drawString(laid[0] + "개", x, top + 218, TC);
        g.setColor(Ui.SUB);
        g.drawString("남은", x, top + 62, TC);
        g.drawString("이번", x, top + 100, TC);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, left + "개", x, top + 75, TC);
        g.drawString((phase <= P_LAY ? nnow : 0) + "/3", x, top + 113, TC);
        if (mine) {
            g.setColor(Ui.CARD);
            g.fillRect(SX + 2, top + 144, 29, 29);
            g.setColor(Ui.ACCENT);
            rails(g, SX + 2, top + 144, 28, held());
        }

        String hint = null, s = null;
        int color = Ui.TEXT;
        if (phase == P_TURN && mine) {
            hint = "* 길 바꾸기  # 돌리기  5 놓기";
            s = arm > 0 ? "0 을 한 번 더 누르면 불가능이에요" : msg != 0 ? MSG[msg] : nnow > 0 ? "더 놓거나 왼쪽 키로 차례를 끝내요" : "타일을 놓거나 0 으로 불가능을 말해요";
            color = arm > 0 ? WARN : msg != 0 ? BAD : Ui.TEXT;
        } else if (phase == P_TURN) {
            s = who(turn) + " 생각하고 있어요";
        } else if (phase == P_LAY) {
            s = who(proving ? 1 - caller : turn) + (proving ? " 고리를 닫고 있어요" : " 타일을 놓고 있어요");
        } else if (phase == P_CALL) {
            hint = who(caller) + " 불가능이라고 했어요";
            s = who(1 - caller) + " 고리를 닫아 보여야 해요";
            color = WARN;
        } else if (phase == P_PROVE && mine) {
            hint = "남은 타일로 고리를 닫아요";
            s = arm > 0 ? "0 을 한 번 더 누르면 포기해요" : msg != 0 ? MSG[msg] : "5 놓기와 집기, 0 두 번은 포기예요";
            color = arm > 0 ? WARN : msg != 0 ? BAD : Ui.TEXT;
        } else if (phase == P_PROVE) {
            s = who(1 - caller) + " 닫는 길을 찾고 있어요";
        } else {
            hint = why == W_FAILED ? "고리를 닫지 못했어요" : why == W_OUT ? "타일을 다 놓고도 못 닫았어요" : null;
            s = who(winner) + (why == W_LOOP ? " 고리를 닫았어요" : why == W_PROVED ? " 고리를 닫아 보였어요" : " 이겼어요");
            color = winner == 0 ? GOOD : Ui.TEXT;
        }
        if (hint != null) {
            g.setColor(Ui.SUB);
            g.drawString(hint, w / 2, top + H * C + 3, TC);
        }
        g.setColor(color);
        g.drawString(s, w / 2, top + H * C + 16, TC);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "역에서 나와 역으로 돌아오는", "철길 고리 하나를 만들어요", "고리를 닫는 마지막 타일을", "놓은 쪽이 이겨요", "놓인 타일은 하나도 빠짐없이", "그 고리에 들어가야 해요"},
            {"타일 놓기", "한 차례에 한 개에서 세 개를 놓아요", "여러 개는 한 줄로 나란히 놓아요", "첫 타일은 놓인 타일 옆에 놓아요", "길이 바로 안 이어져도 돼요", "타일은 곧은 길이나 굽은 길로", "마음대로 돌려 놓아요"},
            {"불가능", "남은 타일로 못 닫겠다 싶으면", "차례 처음에 0 을 두 번 눌러요", "그러면 상대가 남은 타일로", "고리를 닫아 보여야 해요", "닫으면 상대가 이기고", "못 닫으면 내가 이겨요"},
            {"타일이 떨어지면", "타일은 모두 열여섯 개예요", "둘이 함께 나눠 써요", "다 놓고도 고리가 안 닫히면", "마지막에 놓은 쪽이 져요"},
            {"키와 시간", "2 4 6 8 로 칸을 골라요", "* 는 곧은 길과 굽은 길 바꾸기", "# 은 돌리기, 5 는 놓기예요", "왼쪽 키로 차례를 끝내요", "한 차례는 60초예요", "시간이 다 되면 타일 하나가", "첫 빈자리에 놓여요"},
        };
    }

    /** A small finished loop: the 역 on top, six tiles round it. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        int[] m = {6, 10, 10, 12, 3, 10, 10, 9};
        for (int i = 0; i < 8; i++) {
            int x = cx - 40 + i % 4 * 20, ty = y + i / 4 * 20;
            g.setColor(i == 1 || i == 2 ? Ui.KIND_BG[5] : Ui.CARD);
            g.fillRect(x + 1, ty + 1, 19, 19);
            g.setColor(GOOD);
            rails(g, x, ty, 20, m[i]);
            if (i != 1 && i != 2) continue;
            g.setColor(Ui.ACCENT);
            g.fillRect(x + 4, ty + 2, 13, 4);
        }
        return 44;
    }
}
