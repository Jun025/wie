/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 꼬마 장기 (G29), one against one on a board 3 wide and 4 deep. The row nearest a side is its land.
 * Each side starts with four pieces, and a piece steps one square the ways its dots show:
 * 임금 any of the eight ways (middle of the land), 곧은 말 forward, back and sideways (to its right),
 * 빗긴 말 the four diagonals (to its left), 앞 말 forward only (in front of the 임금).
 * An 앞 말 that steps into the other side's land turns over into a 큰 말: every way but the two
 * diagonals backward.
 *
 * A turn is one step of one piece, or laying down one piece taken earlier. Stepping onto a piece of
 * the other side takes it; from the next turn on it may be laid down as one's own, on an empty square
 * that is not in the other side's land. A 큰 말 that is taken is an 앞 말 again.
 * A round is won by taking the other 임금, or by one's own 임금 standing in the other side's land when
 * one's turn comes round again. A turn is 30 s for the person, and running out of it loses the round.
 * The same position (board, pieces in hand, side to move) for the third time draws the round, and so
 * do 100 moves in a row that take nothing. A side with no move at all has lost the round. Three rounds
 * at most, the first to win two; who moves first changes every round.
 *
 * The bots read ahead, everything being in the open: 쉬움 takes the 임금 if it can, else takes any
 * piece it can, else moves at random. 보통 and 어려움 search their own move, the answer and so on with
 * alpha-beta, one position a step of the job. At the last position the side to move wins if it can
 * take the 임금 (or if its own already stands in the other land), and loses if the other 임금 stands
 * in its land and cannot be taken; otherwise pieces are counted (one in hand a little more than one
 * on the board) and how far they have come. Moves that come out equal are taken in a different order
 * every time. The plan's depths (1, 3, 5) stand: in the emulator a position took about 0.03 ms, and
 * a move of 어려움 looked at 2,000 positions on average and 31,000 at most over the seeded matches,
 * about a second. A move that has looked at 40,000 positions plays the best it has found (BUDGET).
 *
 * What differs from the plan (세부기획 문서의 G29 절): # plays a move at once, so a round can be played
 * on one key; a side that cannot move at all loses the round (the plan does not say); and the board's
 * squares are 60 px as planned, which leaves the pieces in hand a column beside the board, not rows
 * above and below it.
 */

import javax.microedition.lcdui.Graphics;

final class TinyJanggi extends Game {
    static final int W = 3, H = 4, N = W * H, SETS = 3, QUIET = 100;
    static final int KING = 0, STRAIGHT = 1, DIAG = 2, PAWN = 3, BIG = 4;
    static final String[] PIECE = {"임금", "곧은 말", "빗긴 말", "앞 말", "큰 말"}, LETTER = {"임", "곧", "빗", "앞", "큰"};
    /** Per piece: its steps as dx, dy pairs for the side at the bottom (forward is up, dy = -1). The side on top has dy the other way. */
    static final int[][] STEP = {
        {0, -1, 1, -1, 1, 0, 1, 1, 0, 1, -1, 1, -1, 0, -1, -1},
        {0, -1, 1, 0, 0, 1, -1, 0},
        {1, -1, 1, 1, -1, 1, -1, -1},
        {0, -1},
        {0, -1, 1, -1, 1, 0, 0, 1, -1, 0, -1, -1},
    };
    /** Where side 0 (the person, at the bottom) starts, per piece; side 1 starts on the square opposite through the middle (11 - it). */
    static final int[] HOME = {10, 11, 9, 7};
    static final int P_START = 0, P_TURN = 1, P_MOVED = 2, P_ROUND = 3, P_END = 4;
    static final int START_T = 12, TURN_T = 300, MOVED_T = 6, ROUND_T = 30;
    /** How a round ended: the 임금 was taken, an 임금 stood a turn in the other land, time ran out, no move was left; the two draws. */
    static final int W_TAKE = 1, W_STAY = 2, W_TIME = 3, W_STUCK = 4, D_SAME = 5, D_QUIET = 6;
    static final int INF = 1000000, WIN = 100000;
    /** What a piece is worth on the board and in hand (a piece in hand goes wherever it is needed). */
    static final int[] VAL = {0, 30, 25, 10, 40}, HELD = {0, 33, 28, 12};
    /**
     * Per level: how many moves ahead the search reads, and how many positions one move may look at before it plays the best found
     * so far. Measured in the emulator: 0.03 ms a position, so the most a move has looked at (31,000) is about a second.
     */
    static final int[] DEPTH = {1, 3, 5}, BUDGET = {0, 40000, 40000};
    /** Positions per think() call. The engine's JVM is slow; the hub repeats the call for 50 ms of a loop turn. */
    static final int STEPS = 1;

    /** MOV[side][piece][square]: the squares it steps to. ATT: the same as a bit per square. */
    static int[][][][] MOV;
    static int[][][] ATT;

    /** 0, or 1 + side * 5 + piece. */
    final int[] board = new int[N];
    /** Per side: how many of each piece it holds to lay down (곧은 말, 빗긴 말, 앞 말). */
    final int[][] hand = new int[2][4];
    final int[] wins = new int[2];
    int phase, turn, first, set, moves, quiet, wait, roundWin, why, lastFrom, lastTo;
    boolean took, kingTaken, grew;
    /** The round's positions so far, for «the same position three times». */
    long[] hist = new long[128];
    int nhist;

    // The side to move: its moves (from | to << 4; from 12 + piece lays one down), and the person's cursor, what is picked up and where it may go.
    final int[] lm = new int[64];
    int nlm, cur, sel, targets;

    // The running bot job: a search on a copy of the board, one position a step.
    private int depth, ply, rootSide, bestMove;
    /** How many positions the last bot move looked at. */
    int nodes;
    private final int[] sb = new int[N];
    private final int[][] sh = new int[2][4], mv = new int[6][64];
    private final int[] nmv = new int[6], at = new int[6], best = new int[6], alpha = new int[6], beta = new int[6], und = new int[6];

    int id() {
        return 29;
    }

    int tags() {
        return tags(SPACE, 0, BUNDLE2);
    }

    String name() {
        return "꼬마 장기";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.LINE);
        g.fillRect(cx - 8, cy - 10, 16, 21);
        g.setColor(Ui.PAPER);
        g.fillRect(cx - 2, cy - 8, 5, 5);
        g.setColor(Ui.ACCENT);
        g.fillRect(cx - 2, cy + 4, 5, 5);
        g.fillRect(cx + 3, cy - 2, 4, 4);
        g.setColor(tint());
        g.fillRect(cx - 7, cy - 2, 4, 4);
    }

    // ---- the rules ----
    static void tables() {
        MOV = new int[2][5][N][];
        ATT = new int[2][5][N];
        int[] tmp = new int[8];
        for (int u = 0; u < 2; u++) {
            for (int t = 0; t < 5; t++) {
                for (int sq = 0; sq < N; sq++) {
                    int n = 0;
                    for (int k = 0; k < STEP[t].length; k += 2) {
                        int x = sq % W + STEP[t][k], y = sq / W + (u == 0 ? STEP[t][k + 1] : -STEP[t][k + 1]);
                        if (x < 0 || x >= W || y < 0 || y >= H) continue;
                        tmp[n++] = y * W + x;
                        ATT[u][t][sq] |= 1 << y * W + x;
                    }
                    MOV[u][t][sq] = new int[n];
                    System.arraycopy(tmp, 0, MOV[u][t][sq], 0, n);
                }
            }
        }
    }

    /** The row that is the other side's land, seen from side u. */
    static int far(int u) {
        return u == 0 ? 0 : H - 1;
    }

    /** Side u's moves on board b with h in hand, into out: steps (the ones that take a piece first), then pieces laid down. Returns how many. */
    static int gen(int[] b, int[][] h, int u, int[] out) {
        int n = 0, caps = 0;
        for (int i = 0; i < N; i++) {
            int c = b[i];
            if (c == 0 || (c - 1) / 5 != u) continue;
            int[] l = MOV[u][(c - 1) % 5][i];
            for (int k = 0; k < l.length; k++) {
                int o = b[l[k]];
                if (o == 0) {
                    out[n++] = i | l[k] << 4;
                } else if ((o - 1) / 5 != u) {
                    out[n++] = out[caps];
                    out[caps++] = i | l[k] << 4;
                }
            }
        }
        // A piece in hand goes on any empty square outside the other side's land.
        for (int t = STRAIGHT; t <= PAWN; t++) {
            if (h[u][t] == 0) continue;
            for (int i = 0; i < N; i++) if (b[i] == 0 && i / W != far(u)) out[n++] = 12 + t | i << 4;
        }
        return n;
    }

    /** Plays m for side u. Returns what stood on the square it lands on, + 16 if the piece turned over on arriving. */
    static int make(int[] b, int[][] h, int u, int m) {
        int f = m & 15, t = m >> 4;
        if (f >= 12) {
            h[u][f - 12]--;
            b[t] = 1 + u * 5 + f - 12;
            return 0;
        }
        int c = b[t], p = b[f];
        // An 앞 말 that steps into the other side's land turns over.
        boolean grow = (p - 1) % 5 == PAWN && t / W == far(u);
        b[f] = 0;
        b[t] = grow ? p + 1 : p;
        if (c != 0) {
            int ct = (c - 1) % 5;
            // A piece taken is held as what it was before it turned over. The 임금 is not held: the round is over.
            if (ct != KING) h[u][ct == BIG ? PAWN : ct]++;
        }
        return c | (grow ? 16 : 0);
    }

    static void unmake(int[] b, int[][] h, int u, int m, int und) {
        int f = m & 15, t = m >> 4;
        if (f >= 12) {
            h[u][f - 12]++;
            b[t] = 0;
            return;
        }
        int c = und & 15;
        b[f] = (und & 16) != 0 ? b[t] - 1 : b[t];
        b[t] = c;
        if (c != 0) {
            int ct = (c - 1) % 5;
            if (ct != KING) h[u][ct == BIG ? PAWN : ct]--;
        }
    }

    /** Where side u's 임금 stands, -1 if it was taken. */
    static int king(int[] b, int u) {
        for (int i = 0; i < N; i++) if (b[i] == 1 + u * 5) return i;
        return -1;
    }

    /** The position as one number: side to move, every square, the pieces in hand. */
    static long code(int[] b, int[][] h, int u) {
        long k = u;
        for (int i = 0; i < N; i++) k = k << 4 | b[i];
        for (int s = 0; s < 2; s++) for (int t = STRAIGHT; t <= PAWN; t++) k = k << 2 | h[s][t];
        return k;
    }

    // ---- the flow ----
    void begin() {
        if (MOV == null) tables();
        set = 1;
        wins[0] = wins[1] = 0;
        first = rnd.nextInt(1000) & 1; // not nextInt(2): that is the seed's top bit, the same for seeds that lie close
        newRound();
    }

    private void newRound() {
        for (int i = 0; i < N; i++) board[i] = 0;
        for (int s = 0; s < 2; s++) {
            for (int t = 0; t < 4; t++) {
                board[s == 0 ? HOME[t] : N - 1 - HOME[t]] = 1 + s * 5 + t;
                hand[s][t] = 0;
            }
        }
        turn = first;
        moves = quiet = nhist = nlm = why = targets = 0;
        lastFrom = lastTo = roundWin = sel = -1;
        took = kingTaken = grew = false;
        cur = HOME[PAWN];
        ply = -1;
        time = full = 0;
        phase = P_START;
        wait = START_T;
    }

    /** The side to move begins its turn: the round may be decided before it moves at all. */
    void startTurn() {
        int s = turn, k = king(board, s);
        sel = -1;
        targets = 0;
        // Its 임금 went into the other side's land a turn ago and is still there.
        if (k >= 0 && k / W == far(s)) {
            endRound(s, W_STAY);
            return;
        }
        long pos = code(board, hand, s);
        int seen = 1;
        for (int i = 0; i < nhist; i++) if (hist[i] == pos) seen++;
        if (nhist == hist.length) {
            long[] more = new long[2 * nhist];
            System.arraycopy(hist, 0, more, 0, nhist);
            hist = more;
        }
        hist[nhist++] = pos;
        if (seen >= 3 || quiet >= QUIET) {
            endRound(-1, seen >= 3 ? D_SAME : D_QUIET);
            return;
        }
        nlm = gen(board, hand, s, lm);
        if (nlm == 0) {
            endRound(1 - s, W_STUCK);
            return;
        }
        phase = P_TURN;
        if (bot[s] >= 0) {
            ply = -1;
            busy = true;
        } else {
            clock(TURN_T);
        }
    }

    /** Side s plays move m (from | to << 4). */
    void play(int s, int m) {
        int u = make(board, hand, s, m), c = u & 15;
        took = c != 0;
        kingTaken = took && (c - 1) % 5 == KING;
        grew = (u & 16) != 0;
        lastFrom = m & 15;
        lastTo = m >> 4;
        moves++;
        quiet = took ? 0 : quiet + 1;
        sel = -1;
        targets = 0;
        time = full = 0;
        phase = P_MOVED;
        wait = MOVED_T;
        sound(!took ? Sound.MOVE : s == 0 ? Sound.GOOD : Sound.BAD);
        if (took) buzz(40);
    }

    private void endRound(int winner, int how) {
        roundWin = winner;
        why = how;
        if (winner >= 0) wins[winner]++;
        time = full = 0;
        phase = P_ROUND;
        wait = ROUND_T;
        sound(winner == 0 ? Sound.BIG : Sound.OVER);
    }

    private void nextRound() {
        if (wins[0] == 2 || wins[1] == 2 || set == SETS) {
            phase = P_END;
            over = true;
        } else {
            set++;
            first = 1 - first;
            newRound();
        }
    }

    /** The person picks up the piece on square f, or the piece 12 + its kind from the hand: false if it has nowhere to go. */
    private boolean pick(int f) {
        int where = 0;
        for (int k = 0; k < nlm; k++) if ((lm[k] & 15) == f) where |= 1 << (lm[k] >> 4);
        if (where == 0) return false;
        sel = f;
        targets = where;
        sound(Sound.TOGGLE);
        return true;
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase != P_TURN || turn != 0) return;
        if (code == '*') {
            // The pieces in hand in turn, then none.
            int t = sel >= 12 ? sel - 12 : 0;
            sel = -1;
            targets = 0;
            for (t++; t <= PAWN; t++) if (hand[0][t] > 0 && pick(12 + t)) break;
        } else if (code == '#') {
            // One key plays: it picks up the first piece that can move, and then puts it on the first square it can go to.
            if (sel < 0) {
                pick(lm[0] & 15);
                if (sel < 12) cur = sel;
            } else {
                for (int k = 0; k < nlm; k++) {
                    if ((lm[k] & 15) != sel) continue;
                    play(0, lm[k]);
                    break;
                }
            }
        } else if (act == FIRE) {
            if (sel >= 0 && (targets >> cur & 1) != 0) {
                play(0, sel | cur << 4);
            } else if (cur == sel || board[cur] == 0 || board[cur] > 5 || !pick(cur)) {
                sel = -1;
                targets = 0;
            }
        } else if (act == LEFT || act == RIGHT) {
            cur = cur / W * W + Math.max(0, Math.min(W - 1, cur % W + (act == LEFT ? -1 : 1)));
        } else if (act == UP || act == DOWN) {
            cur = Math.max(0, Math.min(H - 1, cur / W + (act == UP ? -1 : 1))) * W + cur % W;
        }
    }

    void tick() {
        if (phase == P_START) {
            if (--wait == 0) startTurn();
        } else if (phase == P_TURN) {
            if (timeUp()) endRound(1 - turn, W_TIME);
        } else if (phase == P_MOVED) {
            if (--wait > 0) return;
            if (kingTaken) {
                endRound(turn, W_TAKE);
            } else {
                turn = 1 - turn;
                startTurn();
            }
        } else if (phase == P_ROUND) {
            if (--wait == 0) nextRound();
        }
    }

    // ---- the bots ----
    boolean think() {
        int s = turn;
        if (bot[s] == EASY) {
            // The moves that take a piece come first in lm: one that takes the 임금, else any that takes, else any.
            int win = -1, ncap = 0;
            for (int k = 0; k < nlm; k++) {
                int c = (lm[k] & 15) < 12 ? board[lm[k] >> 4] : 0;
                if (c != 0) ncap++;
                if (c != 0 && (c - 1) % 5 == KING) win = lm[k];
            }
            play(s, win >= 0 ? win : lm[rnd.nextInt(ncap > 0 ? ncap : nlm)]);
            return true;
        }
        if (ply < 0) {
            System.arraycopy(board, 0, sb, 0, N);
            for (int i = 0; i < 2; i++) System.arraycopy(hand[i], 0, sh[i], 0, 4);
            depth = DEPTH[bot[s]];
            rootSide = s;
            nodes = ply = 0;
            open(0, -INF, INF);
            // Equal moves are taken in a different order every time.
            for (int i = nmv[0] - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = mv[0][i];
                mv[0][i] = mv[0][j];
                mv[0][j] = t;
            }
            bestMove = mv[0][0];
            return false;
        }
        for (int i = 0; i < STEPS; i++) {
            if (!step() && ++nodes < BUDGET[bot[s]]) continue;
            ply = -1;
            play(s, bestMove);
            return true;
        }
        return false;
    }

    private void open(int p, int a, int b) {
        nmv[p] = gen(sb, sh, (rootSide + p) & 1, mv[p]);
        at[p] = 0;
        best[p] = nmv[p] == 0 ? p - WIN : -INF; // no move at all: the side to move has lost
        alpha[p] = a;
        beta[p] = b;
    }

    /** One position of the search (a move tried, or a position finished); true when the root is finished: bestMove. */
    private boolean step() {
        int p = ply, u = (rootSide + p) & 1, v;
        if (at[p] < nmv[p]) {
            int m = mv[p][at[p]++];
            und[p] = make(sb, sh, u, m);
            int c = und[p] & 15;
            if (c != 0 && (c - 1) % 5 == KING) {
                v = WIN - p;
            } else if (p + 1 == depth) {
                v = -leaf(1 - u, p + 1);
            } else if (king(sb, 1 - u) / W == far(1 - u)) {
                v = p + 1 - WIN; // the other 임금 has stood a turn in this side's land
            } else {
                ply = p + 1;
                open(ply, -beta[p], -alpha[p]);
                return false;
            }
        } else if (p == 0) {
            return true;
        } else {
            v = -best[p];
            ply = --p;
            u = 1 - u;
        }
        int m = mv[p][at[p] - 1];
        unmake(sb, sh, u, m, und[p]);
        if (v > best[p]) {
            best[p] = v;
            if (p == 0) bestMove = m;
        }
        if (v > alpha[p]) alpha[p] = v;
        if (alpha[p] >= beta[p]) at[p] = nmv[p];
        return false;
    }

    /** What the search board is worth to side u, who is to move, p moves below the root. */
    private int leaf(int u, int p) {
        int v = 0, mine = -1, theirs = -1, reach = 0;
        for (int i = 0; i < N; i++) {
            int c = sb[i];
            if (c == 0) continue;
            int s = (c - 1) / 5, t = (c - 1) % 5, come = s == 0 ? H - 1 - i / W : i / W, w = t == KING ? 2 * come : VAL[t] + come;
            if (s == u) {
                v += w;
                reach |= ATT[u][t][i];
                if (t == KING) mine = i;
            } else {
                v -= w;
                if (t == KING) theirs = i;
            }
        }
        if (mine / W == far(u) || (reach >> theirs & 1) != 0) return WIN - p;
        if (theirs / W == far(1 - u)) return p + 1 - WIN;
        for (int t = STRAIGHT; t <= PAWN; t++) v += HELD[t] * (sh[u][t] - sh[1 - u][t]);
        return v;
    }

    // ---- result ----
    String round() {
        // while a bot thinks the hub writes 생각 중 to the left of this, so the longer form would run into it
        return busy ? moves + "수" : set + "판 " + moves + "수";
    }

    int place(int seat) {
        return wins[seat] >= wins[1 - seat] ? 1 : 2;
    }

    String note(int seat) {
        return wins[seat] + "승";
    }

    int score() {
        return wins[0];
    }

    String scoreText(int v) {
        return v + "승";
    }

    // ---- painting ----
    private static final int C = 60, BX = 4, CX = 188, CW = 48;

    /** A piece as a tile centred on (cx, cy), half as wide as r: its side's colour, a dot each way it steps, its letter. The 임금 has a rim. */
    private void piece(Graphics g, int cx, int cy, int side, int type, int r) {
        if (type == KING) {
            g.setColor(WARN);
            g.fillRoundRect(cx - r - 3, cy - r - 3, 2 * r + 7, 2 * r + 7, 10, 10);
        }
        g.setColor(side == 0 ? Ui.ACCENT : Ui.PAPER);
        g.fillRoundRect(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 8, 8);
        g.setColor(Ui.INK);
        for (int k = 0; k < STEP[type].length; k += 2) {
            g.fillRect(cx + STEP[type][k] * (r - 5) - 2, cy + (side == 0 ? STEP[type][k + 1] : -STEP[type][k + 1]) * (r - 5) - 2, 5, 5);
        }
        Arcade.bold(g, LETTER[type], cx, cy - 6, TC);
    }

    /** A side's pieces in hand from y down, one row a kind. The row the person has picked up is lit. */
    private void held(Graphics g, int s, int y) {
        g.setColor(Ui.SUB);
        g.drawString("잡은 말", CX + CW / 2, y, TC);
        y += lineH + 3;
        for (int t = STRAIGHT; t <= PAWN; t++, y += 18) {
            boolean on = hand[s][t] > 0, lit = s == 0 && sel == 12 + t;
            g.setColor(lit ? Ui.ACCENT : on ? Ui.RAISED : Ui.CARD);
            g.fillRoundRect(CX, y, CW, 16, 6, 6);
            g.setColor(lit ? Ui.INK : on ? Ui.TEXT : Ui.FAINT);
            g.drawString(LETTER[t] + " " + hand[s][t], CX + CW / 2, y + 2, TC);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int by = top + 2, op = 1;
        boolean myMove = phase == P_TURN && turn == 0 && bot[0] < 0;
        g.setColor(Ui.LINE);
        g.fillRect(BX, by, W * C + 1, H * C + 1);
        for (int i = 0; i < N; i++) {
            // Each side's land is its own colour; the squares of the last move are marked.
            g.setColor(i == lastTo ? Ui.TRAIL_END : i == lastFrom ? Ui.TRAIL : i / W == H - 1 ? Ui.ACCENT_BG : i / W == 0 ? Ui.KIND_BG[2] : Ui.CARD);
            g.fillRect(BX + i % W * C + 1, by + i / W * C + 1, C - 1, C - 1);
        }
        for (int i = 0; i < N; i++) {
            int c = board[i], x = BX + i % W * C, y = by + i / W * C;
            if (c != 0) piece(g, x + C / 2, y + C / 2 - (myMove && i == sel ? 3 : 0), (c - 1) / 5, (c - 1) % 5, 21);
            if (myMove && (targets >> i & 1) != 0) {
                g.setColor(GOOD);
                frame(g, x + 3, y + 3, C - 5, C - 5, 3);
                if (c == 0) g.fillRect(x + C / 2 - 3, y + C / 2 - 3, 7, 7);
            }
        }
        if (myMove) {
            g.setColor(Ui.ACCENT);
            frame(g, BX + cur % W * C + 1, by + cur / W * C + 1, C - 1, C - 1, 2);
        }

        // The column: the other side on top, the person below, each with its rounds won and the pieces it holds.
        face(g, op, CX + 8, by + 8, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, wins[op] + "승", CX + CW - 1, by + 2, TR);
        held(g, op, by + 22);
        held(g, 0, by + 148);
        face(g, 0, CX + 8, by + 230, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, wins[0] + "승", CX + CW - 1, by + 224, TR);

        String s = null;
        int color = Ui.SUB;
        if (phase == P_START) {
            s = who(first) + " 먼저 둬요";
            color = Ui.TEXT;
        } else if (myMove) {
            s = sel >= 12 ? "놓을 칸을 고르고 5" : sel >= 0 ? "갈 칸을 고르고 5" : "말을 고르고 5, 잡은 말은 *";
        } else if (phase == P_TURN) {
            s = who(turn) + " 생각하고 있어요";
        } else if (phase == P_MOVED) {
            s = kingTaken ? who(turn) + " 임금을 잡았어요" : took ? who(turn) + " 말을 잡았어요" : grew ? "앞 말이 큰 말이 됐어요" : lastFrom >= 12 ? who(turn) + " 말을 내려놓았어요" : null;
            color = turn == 0 ? GOOD : Ui.TEXT;
        } else if (phase >= P_ROUND) {
            s = why == W_TAKE ? who(roundWin) + " 임금을 잡았어요" : why == W_STAY ? (roundWin == 0 ? "내" : seat(roundWin) + "의") + " 임금이 한 차례 버텼어요"
                : why == W_TIME ? who(1 - roundWin) + " 시간을 넘겼어요" : why == W_STUCK ? who(1 - roundWin) + " 둘 수가 없어요"
                : why == D_SAME ? "같은 모양이 세 번 나와 비겼어요" : "100수 동안 잡지 못해 비겼어요";
            color = roundWin == 0 ? GOOD : Ui.TEXT;
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "가로 셋 세로 넷의 작은 판에서", "말 넷으로 두는 장기예요", "상대 임금을 잡으면 이겨요", "내 임금이 상대 땅에 들어가", "한 차례 버텨도 이겨요"},
            {"말 다섯 가지", "점이 찍힌 쪽으로 한 칸 가요", "임금은 여덟 방향 어디로나", "곧은 말은 앞뒤와 양옆으로", "빗긴 말은 대각선으로", "앞 말은 앞으로만 가요"},
            {"잡기와 내려놓기", "상대 말이 있는 칸에 가면 잡아요", "잡은 말은 다음 차례부터", "빈칸에 내 말로 내려놓아요", "내려놓는 것도 한 차례예요", "상대 땅에는 못 놓아요"},
            {"큰 말", "앞 말이 상대 땅에 들어가면", "뒤집혀서 큰 말이 돼요", "큰 말은 뒤 대각선만 못 가요", "큰 말이 잡히면", "앞 말로 돌아가요"},
            {"승부", "세 판 중 두 판을 먼저 이겨요", "먼저 두는 쪽은 판마다 바뀌어요", "같은 모양이 세 번 나오거나", "100수 동안 잡기가 없으면 비겨요", "차례는 30초예요", "넘기면 그 판을 져요"},
            {"키", "2 4 6 8 로 칸을 골라요", "5 로 말을 집고 갈 칸에 놓아요", "* 로 잡아 둔 말을 골라요", "# 은 둘 수 있는 수를 바로 둬요"},
        };
    }

    /** The five pieces side by side, each with its dots, its name under it. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        for (int t = 0; t < 5; t++) {
            int x = cx - 108 + t * 44 + 20;
            piece(g, x, y + 22, 0, t, 17);
            g.setColor(Ui.TEXT);
            g.drawString(t == KING ? PIECE[t] : LETTER[t], x, y + 46, TC);
        }
        return 48 + lineH;
    }
}
