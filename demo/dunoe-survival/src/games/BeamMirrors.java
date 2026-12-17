/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 빛줄기 거울 (G31), one against one on a board 8 by 8. Each side has ten pieces: a 빛 쏘개 in its
 * corner that never leaves its square and only turns, an 임금, a 가름 거울, five 세모 거울 and two
 * 네모 거울. A turn is one piece one square in any of the eight directions onto an empty square, or
 * one piece a quarter turn where it stands; then the mover's own 빛 쏘개 fires.
 *
 * The beam runs straight until it meets a piece. A 세모 거울 bends it a quarter turn off its slanted
 * face (the two faces it is open to). A 네모 거울 sends it back the way it came off its one mirror
 * face. A 가름 거울 lets it through and also bends a second beam off its slant, so there are two.
 * A beam that meets any other face stops there, and that piece is taken off the board, whoever it
 * belongs to, once the beam has run: all of a shot's pieces go together. A 빛 쏘개 and a 가름 거울
 * are never taken. A beam that comes round to a square it already crossed the same way stops.
 *
 * The shot that hits the other 임금 wins. The shot that hits the mover's own 임금 loses, also when
 * it hits both at once. 30 turns in a row without a piece taken is a draw.
 *
 * The bots: 쉬움 plays any move that does not hit its own 임금. 보통 looks one shot ahead: every
 * move is tried and its shot followed (a king is everything, a piece 100, and of equal moves the one
 * whose beam passes nearest the other 임금). 어려움 looks two ahead: its moves in that order, and
 * for each the other side's best answering shot, until one is found that nothing answers or the
 * count of shots followed passes CAP. One shot is followed per think() call.
 *
 * What differs from the plan (세부기획 문서의 G31 절), and what it left open:
 * - The three starting layouts are ours (LAYOUT); side 1's is side 0's turned half round. In each,
 *   neither first beam hits anything and no first move hits a king (../../test/BeamMirrorsCheck.java).
 * - A square is 29 px, not 30: the board then leaves room for two lines under it (the keys, and what
 *   the chosen move's shot would do).
 * - Steps: 2 4 6 8 straight, 1 3 7 9 slanted. 0 confirms like 5 (the result card does not hear 0, so
 *   a list of keys may outlast the round). The left soft key takes the choice of piece back.
 * - A turn is 30 s; when it runs out the chosen move is played if it spares the mover's 임금, else a
 *   move as 쉬움 would pick. Who moves first is drawn from the seed.
 * - 어려움 follows the answers to its moves best move first and stops at the first move nothing answers (no
 *   later move scores higher before its answer is taken off), and CAP bounds the shots a move may follow. In the
 *   emulator a shot took about 0.1 ms (1,085 shots in 130 ~ 220 ms of wall time): CAP shots are under a second.
 */

import javax.microedition.lcdui.Graphics;

final class BeamMirrors extends Game {
    static final int N = 64, EMIT = 0, KING = 1, SPLIT = 2, TRI = 3, SQUARE = 4;
    /** The four ways a beam runs and a face looks: up, right, down, left. */
    static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
    /** The eight steps: those four, then the slanted ones (up right, down right, down left, up left). */
    static final int[] SX = {0, 1, 0, -1, 1, 1, -1, -1}, SY = {-1, 0, 1, 0, -1, 1, 1, -1};
    /** A move is its square | what << 6: 0 ~ 7 a step (SX, SY), or a quarter turn left or right. */
    static final int TURN_L = 8, TURN_R = 9;
    static final int QUIET = 30, MOVE_T = 300, READY_T = 15, HIT_T = 10, END_T = 25, PACE = 20;
    static final int P_READY = 0, P_MOVE = 1, P_BEAM = 2, P_HIT = 3, P_END = 4;
    static final int WIN = 100000, TRIED = -2 * WIN;
    /**
     * How many shots 어려움 follows on the answers to its moves before it settles for the best move looked into. Every
     * answer to every move is 89 x 89 at the most; about 50 x 50 on a board as it starts.
     */
    static final int CAP = 4000;
    /**
     * Side 0's pieces (the bottom of the board), three ways: square | kind << 6 | facing << 9. A 빛 쏘개 faces the way
     * it fires, a 세모 거울 is open to its facing and the one after it, a 네모 거울's mirror looks its facing, a 가름
     * 거울 slants one of two ways (even: down to the right).
     */
    static final int[][] LAYOUT = {
        {p(7, 7, EMIT, 0), p(7, 4, TRI, 2), p(2, 7, KING, 0), p(1, 7, SQUARE, 3), p(3, 7, SQUARE, 1), p(1, 6, TRI, 3), p(2, 6, TRI, 0), p(3, 6, TRI, 0),
            p(5, 6, SPLIT, 1), p(6, 5, TRI, 3)},
        {p(7, 7, EMIT, 3), p(5, 7, TRI, 0), p(0, 7, KING, 0), p(1, 7, SQUARE, 1), p(0, 6, SQUARE, 0), p(3, 6, SPLIT, 1), p(1, 6, TRI, 0), p(4, 6, TRI, 3),
            p(6, 5, TRI, 3), p(3, 5, TRI, 0)},
        {p(7, 7, EMIT, 0), p(7, 4, TRI, 2), p(5, 7, KING, 0), p(4, 7, SQUARE, 3), p(6, 7, SQUARE, 1), p(4, 6, TRI, 3), p(5, 6, TRI, 0), p(6, 6, TRI, 0),
            p(2, 6, SPLIT, 0), p(1, 7, TRI, 3)},
    };

    static int p(int x, int y, int kind, int facing) {
        return y * 8 + x | kind << 6 | facing << 9;
    }

    /** A square holds 0, or (kind + 1) | side << 3 | facing << 4. */
    static int cell(int kind, int side, int facing) {
        return kind + 1 | side << 3 | facing << 4;
    }

    final int[] board = new int[N];
    /** Where each side's 빛 쏘개 stands. */
    final int[] emit = new int[2];
    int layout, first, turn, phase, wait, quiet, moves, winner, why, mover;

    // The last shot: every square the beam entered (fire()), the squares struck, how far it has been shown.
    final int[] path = new int[N * 4], hit = new int[16];
    int npath, nhit, lit, pace, far, lastFrom, lastTo;

    // The person on the keys: their pieces, the one under the cursor, the move chosen and what its shot would do.
    final int[] ps = new int[10], pre = new int[N * 4], preHit = new int[16];
    int nps, cur, csq, pend, npre, preMine, preTheirs, preKing;
    boolean picked;

    // The running bot job, on a copy of the board.
    private final int[] sb = new int[N], mv = new int[100], sc = new int[100], rv = new int[100], kq = new int[2], sh = new int[16];
    private int jobSeat, jobLevel, stage, nm, at, cand, nr, rat, replyBest, bestVal, bestMove;
    /** How many shots the running job has followed, and how many the last one did. */
    int nodes, lastNodes;

    int id() {
        return 31;
    }

    int tags() {
        return tags(SPACE, 0, BUNDLE2);
    }

    String name() {
        return "빛줄기 거울";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.PAPER);
        g.fillTriangle(cx + 9, cy + 9, cx - 7, cy + 9, cx + 9, cy - 7);
        g.setColor(tint());
        g.fillTriangle(cx + 9, cy + 9, cx - 2, cy + 9, cx + 9, cy - 2);
        g.setColor(WARN);
        g.fillRect(cx - 10, cy, 11, 3);
        g.fillRect(cx - 1, cy - 10, 3, 12);
    }

    // ---- the rules ----
    private static final int[] SEEN = new int[N * 4], STK = new int[16], TB = new int[N];
    private static int stamp;
    /** fire() leaves these: how many squares it wrote to path, and the nearest the beam came to the square aimed at. */
    static int np, near;

    /**
     * Fires the 빛 쏘개 on {@code from} over board b. The squares struck on a face that is no mirror go to hit (a 빛 쏘개
     * is never struck, a 가름 거울 has no such face); returns how many. Every square the beam enters goes to path, if
     * given, in the order it runs: square | the way it ran in << 6 | the ways it leaves (a bit each) << 8 | struck << 12 |
     * how many squares from the 빛 쏘개 << 13. aim, if not negative, is a square: near is then how close the beam came.
     */
    static int fire(int[] b, int from, int[] hit, int[] path, int aim) {
        int nh = 0, sp = 0, ax = aim & 7, ay = aim >> 3;
        np = 0;
        near = 99;
        stamp++;
        STK[sp++] = from | (b[from] >> 4 & 3) << 6;
        while (sp > 0) {
            int e = STK[--sp], sq = e & 63, d = e >> 6 & 3, step = e >> 8;
            while (d >= 0) {
                int x = (sq & 7) + DX[d], y = (sq >> 3) + DY[d];
                if (x < 0 || x > 7 || y < 0 || y > 7) break;
                sq = y * 8 + x;
                if (SEEN[sq * 4 + d] == stamp) break; // round again: the beam has been here, running this way
                SEEN[sq * 4 + d] = stamp;
                step++;
                if (aim >= 0) {
                    int away = Math.abs(x - ax) + Math.abs(y - ay);
                    if (away < near) near = away;
                }
                int c = b[sq], in = d, out = 1 << d, struck = 0;
                if (c != 0) {
                    int t = (c & 7) - 1, o = c >> 4 & 3, s = (d + 2) & 3; // s: the face the beam meets
                    if (t == SPLIT) {
                        int bent = d ^ ((o & 1) == 0 ? 3 : 1);
                        STK[sp++] = sq | bent << 6 | step << 8;
                        out |= 1 << bent;
                    } else {
                        d = t == TRI ? (s == o ? (o + 1) & 3 : s == ((o + 1) & 3) ? o : -1) : t == SQUARE && s == o ? o : -1;
                        out = d < 0 ? 0 : 1 << d;
                        if (d < 0 && t != EMIT) {
                            struck = 1;
                            int k = 0;
                            while (k < nh && hit[k] != sq) k++;
                            if (k == nh) hit[nh++] = sq;
                        }
                    }
                }
                if (path != null) path[np++] = sq | in << 6 | out << 8 | struck << 12 | step << 13;
            }
        }
        return nh;
    }

    /** Whether side u may play m on b: a step onto an empty square (not for a 빛 쏘개), or a quarter turn (not for an 임금). */
    static boolean legal(int[] b, int u, int m) {
        int sq = m & 63, k = m >> 6, c = b[sq];
        if (c == 0 || (c >> 3 & 1) != u || k > TURN_R) return false;
        int t = (c & 7) - 1;
        if (k >= TURN_L) return t != KING;
        int x = (sq & 7) + SX[k], y = (sq >> 3) + SY[k];
        return t != EMIT && x >= 0 && x < 8 && y >= 0 && y < 8 && b[y * 8 + x] == 0;
    }

    /** Side u's moves on b into out; returns how many. A 가름 거울 turns one way only: the other way leaves it the same. */
    static int gen(int[] b, int u, int[] out) {
        int n = 0;
        for (int sq = 0; sq < N; sq++) {
            int c = b[sq];
            if (c == 0 || (c >> 3 & 1) != u) continue;
            int t = (c & 7) - 1;
            for (int k = 0; k < 8 && t != EMIT; k++) {
                int x = (sq & 7) + SX[k], y = (sq >> 3) + SY[k];
                if (x >= 0 && x < 8 && y >= 0 && y < 8 && b[y * 8 + x] == 0) out[n++] = sq | k << 6;
            }
            if (t != KING) out[n++] = sq | TURN_R << 6;
            if (t != KING && t != SPLIT) out[n++] = sq | TURN_L << 6;
        }
        return n;
    }

    static void make(int[] b, int m) {
        int sq = m & 63, k = m >> 6, c = b[sq];
        if (k < 8) {
            b[sq + SX[k] + 8 * SY[k]] = c;
            b[sq] = 0;
        } else {
            b[sq] = c & 15 | ((c >> 4) + (k == TURN_L ? 3 : 1) & 3) << 4;
        }
    }

    static void unmake(int[] b, int m) {
        int sq = m & 63, k = m >> 6;
        if (k < 8) {
            int to = sq + SX[k] + 8 * SY[k];
            b[sq] = b[to];
            b[to] = 0;
        } else {
            b[sq] = b[sq] & 15 | ((b[sq] >> 4) + (k == TURN_L ? 1 : 3) & 3) << 4;
        }
    }

    // ---- the flow ----
    void begin() {
        layout = rnd.nextInt(LAYOUT.length);
        first = rnd.nextInt(1000) & 1; // not nextInt(2): that is the seed's top bit, the same for seeds that lie close
        for (int i = 0; i < N; i++) board[i] = 0;
        int[] l = LAYOUT[layout];
        for (int i = 0; i < l.length; i++) {
            int sq = l[i] & 63, t = l[i] >> 6 & 7, o = l[i] >> 9;
            board[sq] = cell(t, 0, o);
            board[63 - sq] = cell(t, 1, (o + 2) & 3);
            if (t == EMIT) {
                emit[0] = sq;
                emit[1] = 63 - sq;
            }
        }
        turn = mover = first;
        quiet = moves = why = 0;
        winner = -1;
        npath = nhit = lit = far = 0;
        pace = 1;
        lastFrom = lastTo = csq = pend = -1;
        nps = cur = npre = preMine = preTheirs = preKing = 0;
        picked = false;
        jobSeat = jobLevel = nm = at = nr = rat = replyBest = bestVal = nodes = lastNodes = 0;
        stage = cand = bestMove = -1;
        phase = P_READY;
        wait = READY_T;
    }

    /** The side to move: a job for a bot, the clock and the cursor for the person. */
    void startTurn() {
        phase = P_MOVE;
        picked = false;
        pend = -1;
        npre = npath = nhit = 0;
        if (bot[turn] >= 0) {
            job(turn, bot[turn]);
            return;
        }
        clock(MOVE_T);
        nps = cur = 0;
        for (int sq = 0; sq < N; sq++) {
            if (board[sq] == 0 || (board[sq] >> 3 & 1) != turn) continue;
            if (sq == csq) cur = nps;
            ps[nps++] = sq;
        }
        csq = ps[cur];
    }

    private void job(int seat, int level) {
        jobSeat = seat;
        jobLevel = level;
        stage = -1;
        busy = true;
    }

    /** Side s plays m, and its 빛 쏘개 fires: the beam is shown square by square, then what it struck goes. */
    void play(int s, int m) {
        int sq = m & 63, k = m >> 6;
        make(board, m);
        lastFrom = sq;
        lastTo = k < 8 ? sq + SX[k] + 8 * SY[k] : sq;
        if (csq == sq) csq = lastTo; // the cursor stays on the piece
        mover = s;
        nhit = fire(board, emit[s], hit, path, -1);
        npath = np;
        far = 0;
        for (int i = 0; i < npath; i++) far = Math.max(far, path[i] >> 13);
        pace = Math.max(1, (far + PACE - 1) / PACE); // a long beam runs faster: two seconds at the most
        lit = 0;
        time = full = 0;
        picked = false;
        moves++;
        phase = P_BEAM;
        sound(Sound.MOVE);
    }

    /** The beam has run: what it struck is shown for a moment, if anything. */
    private void struck() {
        if (nhit == 0) {
            settle();
            return;
        }
        phase = P_HIT;
        wait = HIT_T;
        sound(Sound.TOGGLE);
        buzz(40);
    }

    /** The struck pieces leave the board; a king struck ends the round, and so do 30 turns with nothing taken. */
    private void settle() {
        boolean own = false, other = false;
        int gone = 0;
        for (int i = 0; i < nhit; i++) {
            int c = board[hit[i]];
            if ((c & 7) - 1 != KING) {
                board[hit[i]] = 0;
                gone++;
            } else if ((c >> 3 & 1) == mover) {
                own = true;
            } else {
                other = true;
            }
        }
        quiet = gone > 0 ? 0 : quiet + 1;
        if (own || other || quiet == QUIET) {
            winner = own ? 1 - mover : other ? mover : 2;
            why = own ? 1 : other ? 0 : 2;
            phase = P_END;
            wait = END_T;
            sound(winner == 0 ? Sound.GOOD : Sound.BAD);
            return;
        }
        turn = 1 - turn;
        startTurn();
    }

    /** What the chosen move's shot would do, for the lines under the board: the beam's way and what it would strike. */
    private void preview() {
        System.arraycopy(board, 0, TB, 0, N);
        make(TB, pend);
        int n = fire(TB, emit[0], preHit, pre, -1);
        npre = np;
        preMine = preTheirs = preKing = 0;
        for (int i = 0; i < n; i++) {
            int c = TB[preHit[i]];
            boolean mine = (c >> 3 & 1) == 0;
            if ((c & 7) - 1 == KING) preKing |= mine ? 2 : 1;
            else if (mine) preMine++;
            else preTheirs++;
        }
    }

    /** Among n squares, the one from l[i] towards (dx, dy): the nearest that way, else the next (or the one before) in the list. */
    private static int toward(int[] l, int n, int i, int dx, int dy) {
        int found = -1, least = 999, x = l[i] & 7, y = l[i] >> 3;
        for (int j = 0; j < n; j++) {
            int ax = (l[j] & 7) - x, ay = (l[j] >> 3) - y, along = ax * dx + ay * dy, d = along + 2 * Math.abs(ax * dy - ay * dx);
            if (along > 0 && d < least) {
                least = d;
                found = j;
            }
        }
        return found >= 0 ? found : (i + (dx + dy > 0 ? 1 : n - 1)) % n;
    }

    void key(int code, int act) {
        if (phase != P_MOVE || bot[turn] >= 0) return;
        boolean go = code == '0' || act == FIRE && (code == 0 || code == '5');
        // What a key is by its sign comes first: a host may read 1 3 7 9 * # as game actions of its own.
        int k = code == '1' ? 7 : code == '3' ? 4 : code == '9' ? 5 : code == '7' ? 6 : code == '*' ? TURN_L : code == '#' ? TURN_R : code == '0' || act == FIRE || act == SOFT ? -1
            : act == UP ? 0 : act == RIGHT ? 1 : act == DOWN ? 2 : act == LEFT ? 3 : -1;
        if (!picked) {
            if (go) {
                // The move offered first is a quarter turn to the right; an 임금 does not turn, so its first free step.
                pend = csq | TURN_R << 6;
                for (int i = 0; i < 8 && !legal(board, 0, pend); i++) pend = csq | i << 6;
                if (!legal(board, 0, pend)) {
                    pend = -1;
                    sound(Sound.BAD);
                    return;
                }
                picked = true;
                preview();
                sound(Sound.TOGGLE);
            } else if (k >= 0 && k < 4) {
                cur = toward(ps, nps, cur, DX[k], DY[k]);
                csq = ps[cur];
            }
        } else if (act == SOFT) {
            picked = false;
            pend = -1;
        } else if (go) {
            play(0, pend);
        } else if (k >= 0) {
            if (legal(board, 0, csq | k << 6)) {
                pend = csq | k << 6;
                preview();
                sound(Sound.MOVE);
            } else {
                sound(Sound.BAD);
            }
        }
    }

    void tick() {
        if (phase == P_READY) {
            if (--wait == 0) startTurn();
        } else if (phase == P_MOVE) {
            // Out of time: the move chosen if it spares the person's 임금, else one as 쉬움 would pick (a job, like any bot's).
            if (bot[turn] < 0 && timeUp()) {
                if (picked && (preKing & 2) == 0) play(turn, pend);
                else job(turn, EASY);
            }
        } else if (phase == P_BEAM) {
            lit += pace;
            if (lit >= far + 2) struck();
        } else if (phase == P_HIT) {
            if (--wait == 0) settle();
        } else if (phase == P_END) {
            if (--wait == 0) over = true;
        }
    }

    // ---- the bots ----
    private void smake(int m) {
        make(sb, m);
        int to = (m & 63) + (m >> 6 < 8 ? SX[m >> 6] + 8 * SY[m >> 6] : 0);
        if ((sb[to] & 7) - 1 == KING) kq[sb[to] >> 3 & 1] = to;
    }

    private void sunmake(int m) {
        unmake(sb, m);
        int sq = m & 63;
        if ((sb[sq] & 7) - 1 == KING) kq[sb[sq] >> 3 & 1] = sq;
    }

    /** Side u fires on the job's board: what the shot is worth to u. Its own 임금 struck loses whatever else is struck. */
    private int shot(int u) {
        int n = fire(sb, emit[u], sh, null, kq[1 - u]), v = 0;
        boolean own = false, other = false;
        for (int i = 0; i < n; i++) {
            int c = sb[sh[i]];
            boolean mine = (c >> 3 & 1) == u;
            if ((c & 7) - 1 != KING) v += mine ? -100 : 100;
            else if (mine) own = true;
            else other = true;
        }
        nodes++;
        return own ? -WIN : other ? WIN : v;
    }

    private void done(int m) {
        lastNodes = nodes;
        play(jobSeat, m);
    }

    /** One shot followed per call. */
    boolean think() {
        int s = jobSeat, o = 1 - s;
        if (stage < 0) {
            System.arraycopy(board, 0, sb, 0, N);
            for (int sq = 0; sq < N; sq++) if ((sb[sq] & 7) - 1 == KING) kq[sb[sq] >> 3 & 1] = sq;
            nm = gen(sb, s, mv);
            // Equal moves are taken in a different order every time.
            for (int i = nm - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = mv[i];
                mv[i] = mv[j];
                mv[j] = t;
            }
            at = nodes = stage = 0;
            cand = bestMove = -1;
            return false;
        }
        if (stage == 0) {
            int m = mv[at];
            smake(m);
            int v = shot(s), close = 14 - near;
            sunmake(m);
            if (jobLevel == EASY) {
                // The first move, in that order, that does not strike its own 임금; if every one does, the first.
                if (v == -WIN && ++at < nm) return false;
                done(v == -WIN ? mv[0] : m);
                return true;
            }
            sc[at] = v == WIN || v == -WIN ? v : v + close;
            if (++at < nm) return false;
            int b = 0;
            for (int i = 1; i < nm; i++) if (sc[i] > sc[b]) b = i;
            if (jobLevel == NORMAL || sc[b] == WIN || sc[b] == -WIN) {
                done(mv[b]);
                return true;
            }
            stage = 1;
            return false;
        }
        if (cand < 0) {
            // The best move not looked into yet, unless enough shots have been followed.
            int b = -1;
            for (int i = 0; i < nm; i++) if (sc[i] != TRIED && (b < 0 || sc[i] > sc[b])) b = i;
            if (bestMove >= 0 && (b < 0 || sc[b] == -WIN || nodes - nm >= CAP)) {
                done(bestMove);
                return true;
            }
            cand = b;
            smake(mv[b]);
            nr = gen(sb, o, rv);
            rat = 0;
            replyBest = -WIN;
            return false;
        }
        smake(rv[rat]);
        int v = shot(o);
        sunmake(rv[rat]);
        if (v > replyBest) replyBest = v;
        if (++rat < nr && replyBest < WIN) return false;
        sunmake(mv[cand]);
        int val = sc[cand] - replyBest;
        if (bestMove < 0 || val > bestVal) {
            bestVal = val;
            bestMove = mv[cand];
        }
        sc[cand] = TRIED;
        cand = -1;
        if (replyBest > 0) return false; // the other side has an answer that takes something: the next move
        done(bestMove);
        return true;
    }

    // ---- result ----
    String soft() {
        return picked && phase == P_MOVE && bot[turn] < 0 ? "취소" : null;
    }

    String round() {
        return quiet + "/" + QUIET;
    }

    int place(int seat) {
        return winner == 1 - seat ? 2 : 1;
    }

    int left(int seat) {
        int n = 0;
        for (int sq = 0; sq < N; sq++) if (board[sq] != 0 && (board[sq] >> 3 & 1) == seat) n++;
        return n;
    }

    String note(int seat) {
        return "말 " + left(seat) + "개";
    }

    int score() {
        return winner == 0 ? Math.max(1, 500 - moves) : 0;
    }

    String scoreText(int v) {
        return v > 0 ? (500 - v) + "차례 만에 승리" : "아직 못 이겼어요";
    }

    // ---- painting ----
    private static final int C = 29, BX = 4;
    /** A side's pieces: the person's are lit and whole, the other side's are another colour and hollow. */
    private static final int[] SIDE = {Ui.ACCENT, Ui.KIND[2]};

    /** A stretch of beam from (cx, cy) the way d, t thick. */
    private static void seg(Graphics g, int cx, int cy, int d, int len, int t) {
        if (d == 0) g.fillRect(cx - t / 2, cy - len, t, len + 1);
        else if (d == 1) g.fillRect(cx, cy - t / 2, len + 1, t);
        else if (d == 2) g.fillRect(cx - t / 2, cy, t, len + 1);
        else g.fillRect(cx - len, cy - t / 2, len + 1, t);
    }

    /** A piece, centred on (cx, cy), within 12 px of it. A mirror's face is the bright band. */
    static void piece(Graphics g, int c, int cx, int cy) {
        int t = (c & 7) - 1, side = c >> 3 & 1, o = c >> 4 & 3, col = SIDE[side], r = 11;
        if (t == KING) {
            g.setColor(WARN);
            g.fillArc(cx - 12, cy - 12, 25, 25, 0, 360);
            face(g, side, cx, cy + 1, 9);
        } else if (t == EMIT) {
            g.setColor(col);
            g.fillArc(cx - 9, cy - 9, 19, 19, 0, 360);
            if (side == 1) {
                g.setColor(Ui.CARD);
                g.fillArc(cx - 5, cy - 5, 11, 11, 0, 360);
            }
            g.setColor(Ui.PAPER);
            seg(g, cx, cy, o, 12, 5);
        } else if (t == TRI) {
            // The solid corner is away from the two faces the mirror is open to.
            int ax = -DX[o] - DX[(o + 1) & 3], ay = -DY[o] - DY[(o + 1) & 3];
            g.setColor(Ui.PAPER);
            g.fillTriangle(cx + r * ax, cy + r * ay, cx - r * ax, cy + r * ay, cx + r * ax, cy - r * ay);
            g.setColor(col);
            g.fillTriangle(cx + r * ax, cy + r * ay, cx - 6 * ax, cy + r * ay, cx + r * ax, cy - 6 * ay);
            if (side == 1) {
                g.setColor(Ui.CARD);
                g.fillTriangle(cx + 8 * ax, cy + 8 * ay, cx + ax, cy + 8 * ay, cx + 8 * ax, cy + ay);
            }
        } else if (t == SQUARE) {
            g.setColor(col);
            g.fillRect(cx - 10, cy - 10, 21, 21);
            if (side == 1) {
                g.setColor(Ui.CARD);
                g.fillRect(cx - 4, cy - 4, 9, 9);
            }
            g.setColor(Ui.PAPER);
            if (o == 0 || o == 2) g.fillRect(cx - 10, o == 0 ? cy - 10 : cy + 7, 21, 4);
            else g.fillRect(o == 3 ? cx - 10 : cx + 7, cy - 10, 4, 21);
        } else {
            int sx = (o & 1) == 0 ? 1 : -1;
            g.setColor(Ui.PAPER);
            g.fillTriangle(cx - 11 * sx, cy - 7, cx - 7 * sx, cy - 11, cx + 11 * sx, cy + 7);
            g.fillTriangle(cx - 11 * sx, cy - 7, cx + 11 * sx, cy + 7, cx + 7 * sx, cy + 11);
            g.setColor(col);
            g.fillArc(cx - 5, cy - 5, 11, 11, 0, 360);
            if (side == 1) {
                g.setColor(Ui.CARD);
                g.fillArc(cx - 2, cy - 2, 5, 5, 0, 360);
            }
        }
    }

    /** A beam's way as far as upTo squares from the 빛 쏘개 on {@code from}, which fires the way d. */
    private static void beam(Graphics g, int by, int[] p, int n, int upTo, int from, int d, int t) {
        seg(g, BX + (from & 7) * C + 15, by + (from >> 3) * C + 15, d, 15, t);
        for (int i = 0; i < n; i++) {
            if (p[i] >> 13 > upTo) continue;
            int cx = BX + (p[i] & 7) * C + 15, cy = by + (p[i] >> 3 & 7) * C + 15;
            seg(g, cx, cy, ((p[i] >> 6 & 3) + 2) & 3, 15, t);
            for (int k = 0; k < 4; k++) if ((p[i] >> 8 & 1 << k) != 0) seg(g, cx, cy, k, 15, t);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int by = top + 2, from = -1, to = -1, moved = 0;
        boolean mine = phase == P_MOVE && bot[turn] < 0 && !busy;
        g.setColor(Ui.LINE);
        g.fillRect(BX, by, 8 * C + 1, 8 * C + 1);
        for (int sq = 0; sq < N; sq++) {
            g.setColor(sq == lastTo ? Ui.TRAIL_END : sq == lastFrom ? Ui.TRAIL : Ui.CARD);
            g.fillRect(BX + (sq & 7) * C + 1, by + (sq >> 3) * C + 1, C - 1, C - 1);
        }
        // The move chosen is shown as it would stand: the piece on its new square, or turned.
        if (mine && picked) {
            from = pend & 63;
            int k = pend >> 6;
            to = k < 8 ? from + SX[k] + 8 * SY[k] : from;
            moved = k < 8 ? board[from] : board[from] & 15 | ((board[from] >> 4) + (k == TURN_L ? 3 : 1) & 3) << 4;
        }
        for (int sq = 0; sq < N; sq++) {
            int c = sq == to ? moved : sq == from ? 0 : board[sq];
            if (c != 0) piece(g, c, BX + (sq & 7) * C + 15, by + (sq >> 3) * C + 15);
        }
        if (mine && picked) {
            g.setColor(Ui.SUB);
            beam(g, by, pre, npre, 999, emit[0], (to == emit[0] ? moved : board[emit[0]]) >> 4 & 3, 1);
        }
        if (phase >= P_BEAM && phase <= P_END) {
            g.setColor(WARN);
            beam(g, by, path, npath, phase == P_BEAM ? lit : 999, emit[mover], board[emit[mover]] >> 4 & 3, 3);
            g.setColor(BAD);
            for (int i = 0; i < npath; i++) {
                // A struck piece is marked once the beam has reached it, and blinks before it goes.
                if ((path[i] >> 12 & 1) == 0 || phase == P_BEAM && path[i] >> 13 > lit || phase == P_HIT && frame() % 2 == 1) continue;
                frame(g, BX + (path[i] & 7) * C + 1, by + (path[i] >> 3 & 7) * C + 1, C - 1, C - 1, 2);
            }
        }
        if (mine) {
            g.setColor(Ui.ACCENT);
            frame(g, BX + (csq & 7) * C + 1, by + (csq >> 3) * C + 1, C - 1, C - 1, 2);
            if (picked) {
                g.setColor(GOOD);
                frame(g, BX + (to & 7) * C + 2, by + (to >> 3) * C + 2, C - 3, C - 3, 2);
            }
        }

        String s = null, hint = null;
        int color = Ui.TEXT;
        if (phase == P_READY) {
            s = who(first) + " 먼저 해요";
        } else if (mine && !picked) {
            hint = "2 4 6 8 로 말을 고르고 5";
            s = "내 차례예요";
        } else if (mine) {
            hint = "옮기기 1~9  돌리기 * #  정하기 5";
            if ((preKing & 2) != 0) {
                s = "쏘면 내 임금이 맞아서 져요";
                color = BAD;
            } else if (preKing != 0) {
                s = "쏘면 상대 임금이 맞아요";
                color = GOOD;
            } else if (preMine + preTheirs == 0) {
                s = "쏘면 아무 말도 안 맞아요";
            } else {
                s = "쏘면 " + (preTheirs > 0 ? "상대 말 " + preTheirs + "개 " : "") + (preMine > 0 ? "내 말 " + preMine + "개 " : "") + "빠져요";
                color = preMine == 0 ? GOOD : WARN;
            }
        } else if (phase == P_MOVE) {
            s = bot[turn] < 0 ? "시간이 다 됐어요" : who(turn) + " 생각하고 있어요";
        } else if (phase == P_BEAM) {
            s = who(mover) + " 빛을 쐈어요";
        } else if (phase == P_HIT) {
            int mineGone = 0, theirs = 0;
            for (int i = 0; i < nhit; i++) {
                if ((board[hit[i]] >> 3 & 1) == 0) mineGone++;
                else theirs++;
            }
            s = (mineGone > 0 ? "내 말 " + mineGone + "개 " : "") + (theirs > 0 ? "상대 말 " + theirs + "개 " : "") + "빛에 맞았어요";
            color = mineGone == 0 ? GOOD : theirs == 0 ? BAD : Ui.TEXT;
        } else if (phase == P_END) {
            s = why == 2 ? "서른 차례 동안 빠진 말이 없어 비겼어요" : who(mover) + (why == 0 ? " 상대 임금을 맞혀서 이겼어요" : " 제 임금을 맞혀서 졌어요");
            color = winner == 0 ? GOOD : winner == 1 ? BAD : Ui.TEXT;
        }
        if (hint != null) {
            g.setColor(Ui.SUB);
            g.drawString(hint, w / 2, bottom - 2 * lineH - 6, TC);
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "빛을 쏘아 상대 임금을 맞혀요", "차례마다 말 하나를 한 칸 옮기거나", "제자리에서 직각으로 돌려요", "그러면 내 빛 쏘개가 빛을 쏴요", "거울은 빛을 꺾어 보내요"},
            {"말 다섯 가지", "빛 쏘개는 제자리에서 돌기만 해요", "세모 거울은 빗면이 빛을 꺾어요", "네모 거울은 한 면만 빛을 되돌려요", "가름 거울은 빛을 두 줄기로 갈라요", "임금은 빛에 맞으면 안 돼요"},
            {"맞으면 빠져요", "거울이 아닌 면에 빛이 닿으면", "그 말은 누구 것이든 빠져요", "빛 쏘개와 가름 거울은", "맞아도 안 빠져요", "밝은 띠가 거울 면이에요"},
            {"승부", "상대 임금을 맞히면 이겨요", "내 빛이 내 임금을 맞히면 져요", "두 임금이 함께 맞아도 져요", "서른 차례 동안 빠진 말이 없으면", "비겨요"},
            {"키와 시간", "2 4 6 8 로 말을 고르고 5", "옮길 칸은 2 4 6 8 과 1 3 7 9", "돌리기는 * 왼쪽 # 오른쪽", "5 나 0 으로 정하면 빛을 쏴요", "정하기 전에 빛이 갈 길이 보여요", "차례는 30초, 넘기면 아무 수나 둬요"},
        };
    }

    /** The five pieces side by side, the person's. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        String[] word = {"쏘개", "세모", "네모", "가름", "임금"};
        int[] kind = {EMIT, TRI, SQUARE, SPLIT, KING};
        for (int i = 0; i < 5; i++) {
            int x = cx - 108 + i * 44;
            g.setColor(Ui.CARD);
            g.fillRoundRect(x, y, 40, 40, 6, 6);
            piece(g, cell(kind[i], 0, 0), x + 20, y + 20);
            g.setColor(Ui.TEXT);
            g.drawString(word[i], x + 20, y + 42, TC);
        }
        return 42 + lineH;
    }
}
