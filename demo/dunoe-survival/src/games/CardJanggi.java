/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 동물 카드 장기 (G09), one against one on a board 5 wide and 6 deep. Each side has a big piece
 * (middle of its back row) and three small ones in front of it. Nothing moves by itself: each
 * side holds the same five cards and a card says how any one of its pieces may move:
 * 쥐 one square straight, 원숭이 one square any way, 기린 exactly two straight (the square
 * between must be empty), 코끼리 one or two diagonally (two only past an empty square),
 * 말 the knight's leap, over anything.
 *
 * Each side lays its five cards in a secret order. The front card of each side lies open: the
 * side to move moves a piece by its front card, then its next card opens. A card that allows no
 * move is passed over. A side that has used its cards lays all five again. (Only at the start of
 * a round the side moving second lays four, and which one it left out stays secret.)
 * Taking the other big piece wins the round, and so does standing one's own big piece on the
 * square the other one started from. 60 cards without either is a drawn round. Three rounds at
 * most, the first to win two; the side moving first changes every round.
 *
 * The bots: 쉬움 takes what it can take, else moves at random. 보통 looks two moves ahead (its
 * card, then the other side's open card). 어려움 looks three ahead (its next card too) and, for
 * the move after that, which is a card it cannot see, averages over the cards the other side
 * may still hold what each could take. When 보통 and 어려움 lay cards again they choose the
 * front card the same way (the other side's open card, then each of the five) and shuffle the
 * rest. A bot never reads the other side's hidden order.
 */

import javax.microedition.lcdui.Graphics;

final class CardJanggi extends Game {
    static final int W = 5, H = 6, N = W * H, CARDS = 5, LIMIT = 60, SETS = 3;
    static final int MOUSE = 0, MONKEY = 1, GIRAFFE = 2, ELEPHANT = 3, HORSE = 4;
    static final String[] CARD = {"쥐", "원숭이", "기린", "코끼리", "말"};
    static final String[] HINT = {"쥐는 상하좌우로 한 칸", "원숭이는 여덟 방향 한 칸", "기린은 상하좌우 꼭 두 칸", "코끼리는 대각선 한두 칸", "말은 날 일 자로 뛰어요"};
    static final int[] TINT = {0xD9DDE3, 0xF3D29B, 0xF6E2A0, 0xCFE0F7, 0xF6D0C4};
    /** Per card: the steps it allows, as dx, dy pairs. */
    static final int[][] STEP = {
        {1, 0, -1, 0, 0, 1, 0, -1},
        {1, 0, -1, 0, 0, 1, 0, -1, 1, 1, 1, -1, -1, 1, -1, -1},
        {2, 0, -2, 0, 0, 2, 0, -2},
        {1, 1, 1, -1, -1, 1, -1, -1, 2, 2, 2, -2, -2, 2, -2, -2},
        {1, 2, 1, -2, -1, 2, -1, -2, 2, 1, 2, -1, -2, 1, -2, -1},
    };
    /** Where each side's big piece starts (side 0, the person, at the bottom); the other side's big piece wins by standing there. */
    static final int[] HOME = {27, 2};
    static final int P_PLACE = 0, P_DOWN = 1, P_OPEN = 2, P_MOVE = 3, P_MOVED = 4, P_SKIP = 5, P_ROUND = 6, P_END = 7;
    static final int PLACE_T = 600, MOVE_T = 300, DOWN_T = 8, OPEN_T = 8, MOVED_T = 5, SKIP_T = 12, ROUND_T = 30;
    /** A move that is no move: the card allows none and is passed over. */
    static final int PASS = 1023, INF = 1000000, WIN = 100000;
    /** How many steps of the search one think() call takes. The engine's JVM is slow: four steps were 67 ms on a busy host. */
    static final int STEPS = 1;
    static final int[] BITS = {0, 1, 1, 2, 1, 2, 2, 3, 1, 2, 2, 3, 2, 3, 3, 4, 1, 2, 2, 3, 2, 3, 3, 4, 2, 3, 3, 4, 3, 4, 4, 5};

    /** MOV[card][square]: where a piece standing there may go: the square | (the square that must be empty + 1) << 5. */
    static int[][][] MOV;
    /** REL[from * N + to]: the cards that take a piece from one to the other (a bit each) | (the square that must be empty + 1) << 5. */
    static int[] REL;

    /** 0, or 1 + side * 4 + piece (piece 0 is the big one). */
    final int[] board = new int[N];
    /** Per side and piece: its square, -1 once taken. */
    final int[][] pos = new int[2][4];
    /** Per side: its cards in the order laid, how many it laid and how many of them are used. */
    final int[][] hand = new int[2][CARDS];
    final int[] nhand = new int[2], used = new int[2], wins = new int[2];
    /** Per side: it has to lay cards / it has just laid them (its front card is shown face down, then opens). */
    final boolean[] need = new boolean[2], fresh = new boolean[2];
    int phase, turn, first, set, cards, wait, roundWin, lastFrom, lastTo;
    boolean winNow, took;

    // The person's hand on the keys: the order being typed, the pieces that can move and where the chosen one can go.
    final int[] seq = new int[CARDS], lm = new int[33], ps = new int[4], ts = new int[8];
    int nseq, nlm, nps, nts, cur, tsel;
    boolean typing, picked, why;

    // The running bot job: a search on a copy of the board, one node a step.
    private static final int J_MOVE = 0, J_PLACE = 1;
    private int job, jobSeat, depth, ply, rootSide, bestMove, rmask, cand, candBest, candVal;
    private final int[] sb = new int[N], perm = new int[CARDS];
    private final int[][] sp = new int[2][4], mv = new int[3][33];
    private final int[] nmv = new int[3], at = new int[3], best = new int[3], alpha = new int[3], beta = new int[3], capd = new int[3], pc = new int[3];

    int id() {
        return 9;
    }

    String name() {
        return "동물 카드 장기";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Arcade.TEXT);
        g.fillRoundRect(cx - 8, cy - 10, 16, 20, 5, 5);
        g.setColor(Arcade.WHITE);
        g.fillRoundRect(cx - 7, cy - 9, 14, 18, 4, 4);
        g.setColor(Arcade.ACCENT);
        g.fillArc(cx - 2, cy - 2, 5, 5, 0, 360);
        g.setColor(GOOD);
        g.fillRect(cx - 1, cy - 7, 3, 3);
        g.fillRect(cx - 1, cy + 5, 3, 3);
        g.fillRect(cx - 6, cy - 1, 3, 3);
        g.fillRect(cx + 4, cy - 1, 3, 3);
    }

    // ---- the rules ----
    static void tables() {
        MOV = new int[CARDS][N][];
        REL = new int[N * N];
        int[] tmp = new int[8];
        for (int c = 0; c < CARDS; c++) {
            boolean jumps = c == HORSE;
            for (int sq = 0; sq < N; sq++) {
                int n = 0, x = sq % W, y = sq / W;
                for (int k = 0; k < STEP[c].length; k += 2) {
                    int dx = STEP[c][k], dy = STEP[c][k + 1], tx = x + dx, ty = y + dy;
                    if (tx < 0 || tx >= W || ty < 0 || ty >= H) continue;
                    // A step that reaches two squares passes the square halfway, which must be empty, unless the card jumps.
                    boolean far = Math.abs(dx) == 2 || Math.abs(dy) == 2;
                    int mid = far && !jumps ? sq + dx / 2 + dy / 2 * W + 1 : 0;
                    tmp[n++] = ty * W + tx | mid << 5;
                    REL[sq * N + ty * W + tx] |= 1 << c | mid << 5;
                }
                MOV[c][sq] = new int[n];
                System.arraycopy(tmp, 0, MOV[c][sq], 0, n);
            }
        }
    }

    /** Side u's moves with card c on board b (pieces p) into out, each from | to << 5, the ones that take a piece first; returns how many. */
    static int gen(int[] b, int[][] p, int u, int c, int[] out) {
        int n = 0, caps = 0;
        for (int i = 0; i < 4; i++) {
            int sq = p[u][i];
            if (sq < 0) continue;
            int[] l = MOV[c][sq];
            for (int k = 0; k < l.length; k++) {
                int to = l[k] & 31, mid = l[k] >> 5, occ = b[to];
                if (mid != 0 && b[mid - 1] != 0 || occ != 0 && (occ - 1) >> 2 == u) continue;
                if (occ != 0) {
                    out[n++] = out[caps];
                    out[caps++] = sq | to << 5;
                } else {
                    out[n++] = sq | to << 5;
                }
            }
        }
        return n;
    }

    /** Plays m for side u; returns what stood on the square it lands on (0 = nothing). */
    static int make(int[] b, int[][] p, int u, int m) {
        int f = m & 31, t = m >> 5, c = b[t];
        b[t] = b[f];
        b[f] = 0;
        p[u][(b[t] - 1) & 3] = t;
        if (c != 0) p[1 - u][(c - 1) & 3] = -1;
        return c;
    }

    static void unmake(int[] b, int[][] p, int u, int m, int c) {
        int f = m & 31, t = m >> 5;
        b[f] = b[t];
        b[t] = c;
        p[u][(b[f] - 1) & 3] = f;
        if (c != 0) p[1 - u][(c - 1) & 3] = t;
    }

    /** Whether side u, whose move just took c, has won the round: c was the big piece, or u's big piece stands where the other started. */
    static boolean won(int[][] p, int u, int c) {
        return c != 0 && ((c - 1) & 3) == 0 || p[u][0] == HOME[1 - u];
    }

    // ---- the flow ----
    void begin() {
        if (MOV == null) tables();
        set = 1;
        wins[0] = wins[1] = 0;
        first = rnd.nextInt(2);
        newRound();
    }

    private void newRound() {
        for (int i = 0; i < N; i++) board[i] = 0;
        for (int s = 0; s < 2; s++) {
            int back = HOME[s], front = back + (s == 0 ? -W : W);
            pos[s][0] = back;
            for (int i = 1; i < 4; i++) pos[s][i] = front + i - 2;
            for (int i = 0; i < 4; i++) board[pos[s][i]] = 1 + s * 4 + i;
            nhand[s] = s == first ? CARDS : CARDS - 1;
            used[s] = 0;
            need[s] = true;
            fresh[s] = false;
        }
        cards = 0;
        turn = first;
        lastFrom = lastTo = roundWin = -1;
        winNow = took = picked = false;
        nlm = nps = nts = cur = tsel = 0;
        if (bot[0] < 0) {
            askPerson(); // the bot lays its cards once the person has (placed)
        } else {
            deal(0);
            placed(0);
        }
    }

    private void askPerson() {
        phase = P_PLACE;
        clock(PLACE_T);
        for (nseq = 0; nseq < nhand[0]; nseq++) seq[nseq] = nseq;
        typing = why = false;
    }

    /** Side s lays its cards in a random order (a side laying four leaves a random one out). */
    private void deal(int s) {
        for (int i = 0; i < CARDS; i++) perm[i] = i;
        for (int i = CARDS - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = perm[i];
            perm[i] = perm[j];
            perm[j] = t;
        }
        System.arraycopy(perm, 0, hand[s], 0, nhand[s]);
    }

    /** Side s has laid its cards. At the start of a round the bot lays its own now; then the front cards open. */
    private void placed(int s) {
        for (int i = 0; i < 2; i++) {
            if (i != s && !need[i]) continue;
            if (i != s) deal(i);
            need[i] = false;
            fresh[i] = true;
            used[i] = 0;
        }
        time = full = 0;
        phase = P_DOWN;
        wait = DOWN_T;
    }

    /** Side s has used its last card and lays five again. */
    private void askPlace(int s) {
        nhand[s] = CARDS;
        need[s] = true;
        if (bot[s] < 0) {
            askPerson();
        } else if (bot[s] == EASY) {
            deal(s);
            placed(s);
        } else {
            phase = P_PLACE;
            job = J_PLACE;
            jobSeat = s;
            cand = 0;
            ply = -1;
            busy = true;
        }
    }

    /** The side to move looks at its front card: a job for a bot, the clock for the person, a pass if the card allows no move. */
    void startTurn() {
        int s = turn;
        nlm = gen(board, pos, s, hand[s][used[s]], lm);
        winNow = took = picked = false;
        cur = tsel = nps = nts = 0;
        if (nlm == 0) {
            phase = P_SKIP;
            wait = SKIP_T;
            sound(Sound.TOGGLE);
            return;
        }
        phase = P_MOVE;
        if (bot[s] >= 0) {
            job = J_MOVE;
            jobSeat = s;
            ply = -1;
            busy = true;
            return;
        }
        clock(MOVE_T);
        // The pieces that can move, the small ones first: the cursor starts on a small piece.
        for (int j = 1; j <= 4; j++) {
            int sq = pos[s][j & 3];
            boolean can = false;
            for (int k = 0; k < nlm; k++) can |= (lm[k] & 31) == sq;
            if (sq >= 0 && can) ps[nps++] = sq;
        }
    }

    /** Side s plays move m (from | to << 5) with its front card. */
    void play(int s, int m) {
        int c = make(board, pos, s, m);
        winNow = won(pos, s, c);
        took = c != 0;
        lastFrom = m & 31;
        lastTo = m >> 5;
        time = full = 0;
        phase = P_MOVED;
        wait = MOVED_T;
        sound(!took ? Sound.MOVE : s == 0 ? Sound.GOOD : Sound.BAD);
        if (took) buzz(40);
    }

    /** The front card of the side to move is used up (played or passed over): the round ends, or the other side moves. */
    private void spend() {
        int s = turn;
        used[s]++;
        cards++;
        if (winNow || cards == LIMIT) {
            roundWin = winNow ? s : -1;
            if (winNow) wins[s]++;
            phase = P_ROUND;
            wait = ROUND_T;
            sound(roundWin == 0 ? Sound.BIG : Sound.OVER);
            return;
        }
        turn = 1 - s;
        if (used[s] == nhand[s]) askPlace(s);
        else startTurn();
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

    /** Among n squares, the one from l[i] towards (dx, dy): the nearest that way, else the next (or the one before) in the list. */
    private static int toward(int[] l, int n, int i, int dx, int dy) {
        int found = -1, least = 999, x = l[i] % W, y = l[i] / W;
        for (int j = 0; j < n; j++) {
            int ax = l[j] % W - x, ay = l[j] / W - y, along = ax * dx + ay * dy, d = along + 2 * Math.abs(ax * dy - ay * dx);
            if (along > 0 && d < least) {
                least = d;
                found = j;
            }
        }
        return found >= 0 ? found : (i + (dx + dy > 0 ? 1 : n - 1)) % n;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_PLACE && need[0]) {
            int n = nhand[0];
            if (code >= '1' && code <= '5') {
                // The first number starts the order over; a card already in it is not taken twice.
                if (!typing) nseq = 0;
                typing = true;
                boolean has = false;
                for (int i = 0; i < nseq; i++) has |= seq[i] == code - '1';
                if (!has && nseq < n) {
                    seq[nseq++] = code - '1';
                    sound(Sound.MOVE);
                }
                why = false;
            } else if (code == '*') {
                typing = true;
                nseq = 0;
                why = false;
            } else if (code == '#' || act == SOFT || act == FIRE && code == 0) {
                why = nseq < n;
                sound(why ? Sound.BAD : Sound.GOOD);
                if (!why) {
                    System.arraycopy(seq, 0, hand[0], 0, n);
                    placed(0);
                }
            }
        } else if (phase == P_MOVE && turn == 0) {
            boolean mark = code == '#' || code == '*', go = code == '#' || act == FIRE && !mark;
            int dx = mark ? 0 : act == LEFT ? -1 : act == RIGHT ? 1 : 0, dy = mark ? 0 : act == UP ? -1 : act == DOWN ? 1 : 0;
            if (!picked) {
                if (go) {
                    picked = true;
                    nts = tsel = 0;
                    for (int k = 0; k < nlm; k++) if ((lm[k] & 31) == ps[cur]) ts[nts++] = lm[k] >> 5;
                    sound(Sound.TOGGLE);
                } else if (dx != 0 || dy != 0) {
                    cur = toward(ps, nps, cur, dx, dy);
                }
            } else if (go) {
                play(0, ps[cur] | ts[tsel] << 5);
            } else if (code == '*') {
                picked = false;
            } else if (dx != 0 || dy != 0) {
                tsel = toward(ts, nts, tsel, dx, dy);
            }
        }
    }

    void tick() {
        if (phase == P_PLACE) {
            if (timeUp()) {
                deal(0);
                placed(0);
            }
        } else if (phase == P_DOWN) {
            if (--wait == 0) {
                phase = P_OPEN;
                wait = OPEN_T;
                sound(Sound.TOGGLE);
            }
        } else if (phase == P_OPEN) {
            if (--wait == 0) {
                fresh[0] = fresh[1] = false;
                startTurn();
            }
        } else if (phase == P_MOVE) {
            if (timeUp()) play(turn, lm[rnd.nextInt(nlm)]);
        } else if (phase == P_MOVED || phase == P_SKIP) {
            if (--wait == 0) spend();
        } else if (phase == P_ROUND) {
            if (--wait == 0) nextRound();
        }
    }

    // ---- the bots ----
    boolean think() {
        int s = jobSeat, o = 1 - s;
        if (job == J_MOVE && bot[s] == EASY) {
            // The moves that take a piece come first in lm: one that wins, else any that takes, else any.
            int win = -1, ncap = 0;
            for (int k = 0; k < nlm; k++) {
                int occ = board[lm[k] >> 5];
                if (occ != 0) ncap++;
                if (occ != 0 && ((occ - 1) & 3) == 0 || (lm[k] & 31) == pos[s][0] && lm[k] >> 5 == HOME[o]) win = lm[k];
            }
            play(s, win >= 0 ? win : lm[rnd.nextInt(ncap > 0 ? ncap : nlm)]);
            return true;
        }
        if (ply < 0) {
            // The cards of the next moves, as far as this seat can know them, and the cards the other side may hold after its open one.
            boolean more = used[o] + 1 < nhand[o];
            rmask = 31;
            for (int i = 0; more && i <= used[o]; i++) rmask &= ~(1 << hand[o][i]);
            if (job == J_MOVE) {
                pc[0] = hand[s][used[s]];
                pc[1] = hand[o][used[o]];
                depth = 2;
                if (bot[s] == HARD && used[s] + 1 < nhand[s]) {
                    pc[2] = hand[s][used[s] + 1];
                    depth = 3;
                }
                search(s);
                // Equal moves are taken in a different order every time.
                for (int i = nmv[0] - 1; i > 0; i--) {
                    int j = rnd.nextInt(i + 1), t = mv[0][i];
                    mv[0][i] = mv[0][j];
                    mv[0][j] = t;
                }
            } else {
                if (cand == 0) deal(s); // perm: the order the five are tried in, and the order of the four not chosen
                pc[0] = hand[o][used[o]];
                pc[1] = perm[cand];
                depth = 2;
                search(o);
            }
            return false;
        }
        for (int i = 0; i < STEPS; i++) {
            if (!step()) continue;
            if (job == J_MOVE) {
                play(s, bestMove);
                return true;
            }
            // The front card to lay is the one the other side's open card does worst against.
            if (cand == 0 || best[0] < candVal) {
                candVal = best[0];
                candBest = cand;
            }
            ply = -1;
            if (++cand < CARDS) return false;
            hand[s][0] = perm[candBest];
            for (int k = 0, n = 1; k < CARDS; k++) if (k != candBest) hand[s][n++] = perm[k];
            placed(s);
            return true;
        }
        return false;
    }

    /** Starts a search of depth plies with side root to move, the plies' cards in pc. */
    private void search(int root) {
        System.arraycopy(board, 0, sb, 0, N);
        for (int s = 0; s < 2; s++) System.arraycopy(pos[s], 0, sp[s], 0, 4);
        rootSide = root;
        ply = 0;
        open(0, -INF, INF);
    }

    private void open(int p, int a, int b) {
        nmv[p] = gen(sb, sp, (rootSide + p) & 1, pc[p], mv[p]);
        if (nmv[p] == 0) mv[p][nmv[p]++] = PASS;
        at[p] = 0;
        best[p] = -INF;
        alpha[p] = a;
        beta[p] = b;
    }

    /** One node of the search (a move tried, or a position finished); true when the root is finished: bestMove, best[0]. */
    private boolean step() {
        int p = ply, u = (rootSide + p) & 1, v;
        if (at[p] < nmv[p]) {
            int m = mv[p][at[p]++];
            capd[p] = m == PASS ? 0 : make(sb, sp, u, m);
            if (m != PASS && won(sp, u, capd[p])) {
                v = WIN - p;
            } else if (p + 1 == depth) {
                v = value(u) - value(1 - u);
                if (bot[jobSeat] == HARD && u == jobSeat) v -= threat(1 - u);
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
        if (m != PASS) unmake(sb, sp, u, m, capd[p]);
        if (v > best[p]) {
            best[p] = v;
            if (p == 0) bestMove = m;
        }
        if (v > alpha[p]) alpha[p] = v;
        if (alpha[p] >= beta[p]) at[p] = nmv[p];
        return false;
    }

    /** What side u has on the search board: its small pieces, and how far its pieces have come. */
    private int value(int u) {
        int v = 0;
        for (int i = 0; i < 4; i++) {
            int sq = sp[u][i], row = u == 0 ? H - 1 - sq / W : sq / W;
            if (sq >= 0) v += i == 0 ? 5 * row : 100 + 3 * row;
        }
        return v;
    }

    /** What side u, to move with a card not known yet, takes on average: per card it may hold, the best of a win and a small piece. */
    private int threat(int u) {
        int o = 1 - u, win = 0, small = 0, goal = HOME[o], occ = sb[goal];
        for (int i = 0; i < 4; i++) {
            int sq = sp[u][i];
            if (sq < 0) continue;
            win |= reach(sq, sp[o][0]);
            for (int j = 1; j < 4; j++) if (sp[o][j] >= 0) small |= reach(sq, sp[o][j]);
        }
        if (occ == 0 || (occ - 1) >> 2 == o) win |= reach(sp[u][0], goal);
        win &= rmask;
        small &= rmask & ~win;
        return (BITS[win] * 3000 + BITS[small] * 100) / BITS[rmask];
    }

    /** The cards that take a piece from one square to the other on the search board (a bit each). */
    private int reach(int from, int to) {
        int e = REL[from * N + to], mid = e >> 5;
        return mid != 0 && sb[mid - 1] != 0 ? 0 : e & 31;
    }

    // ---- result ----
    String soft() {
        return phase == P_PLACE && need[0] && bot[0] < 0 ? "확정" : null;
    }

    String round() {
        // while a bot thinks the hub writes 생각 중 to the left of this, so the longer form would run into it
        return busy ? cards + "/" + LIMIT : set + "판 " + cards + "/" + LIMIT;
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
    private static final int C = 36, BX = 4, CX = 188, CW = 48;

    /** One card of a side's row: look 0 = an empty place, 1 = face down, 2 = open, 3 = used. */
    private void tile(Graphics g, int y, int card, int look) {
        g.setColor(look == 1 ? 0x2B2F36 : look == 2 ? TINT[card] : Arcade.SURFACE2);
        g.fillRoundRect(CX, y, CW, 16, 6, 6);
        if (look == 0) return;
        g.setColor(look == 1 ? Arcade.WHITE : look == 2 ? Arcade.TEXT : 0xA0A7B1);
        g.drawString(look == 1 ? "?" : CARD[card], CX + CW / 2, y + 2, TC);
    }

    /** A side's cards from y down, in the order laid. The person sees their own; the other side's show their backs until used, open, or the round is over. */
    private void tiles(Graphics g, int s, int y) {
        boolean mine = s == 0 && bot[0] < 0, typed = mine && phase == P_PLACE && need[0];
        for (int i = 0; i < nhand[s]; i++, y += 18) {
            if (typed || need[s]) {
                tile(g, y, typed && i < nseq ? seq[i] : 0, typed && i < nseq ? 2 : 0);
                continue;
            }
            boolean front = i == used[s], down = front && fresh[s] && phase == P_DOWN;
            tile(g, y, hand[s][i], i < used[s] ? 3 : mine || phase >= P_ROUND || front && !down ? 2 : 1);
            if (!front || phase >= P_ROUND) continue;
            g.setColor(fresh[s] ? (down ? WARN : GOOD) : turn == s ? Arcade.ACCENT : Arcade.SUB);
            frame(g, CX - 2, y - 2, CW + 4, 20, 2);
        }
    }

    private void cell(Graphics g, int sq, int by, int color) {
        g.setColor(color);
        g.fillRect(BX + sq % W * C + 1, by + sq / W * C + 1, C - 1, C - 1);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int by = top + 2, op = 1;
        boolean myMove = phase == P_MOVE && turn == 0 && bot[0] < 0;
        g.setColor(0xC9CED6);
        g.fillRect(BX, by, W * C + 1, H * C + 1);
        g.setColor(Arcade.WHITE);
        for (int x = 0; x < W; x++) g.fillRect(BX + x * C + 1, by + 1, C - 1, H * C - 1);
        g.setColor(0xC9CED6);
        for (int y = 1; y < H; y++) g.drawLine(BX, by + y * C, BX + W * C, by + y * C);
        cell(g, HOME[0], by, 0xDCE9FD);
        cell(g, HOME[1], by, 0xF1E4D6);
        if (lastFrom >= 0) {
            cell(g, lastFrom, by, 0xFFF3C4);
            cell(g, lastTo, by, 0xFFE58A);
        }
        for (int s = 0; s < 2; s++) {
            for (int i = 0; i < 4; i++) {
                int sq = pos[s][i];
                if (sq < 0) continue;
                int cx = BX + sq % W * C + C / 2, cy = by + sq / W * C + C / 2;
                if (i == 0) {
                    g.setColor(WARN);
                    g.fillArc(cx - 15, cy - 15, 31, 31, 0, 360);
                }
                face(g, s, cx, cy + (i == 0 ? 1 : 2), i == 0 ? 11 : 8);
            }
        }
        if (myMove) {
            g.setColor(Arcade.ACCENT);
            frame(g, BX + ps[cur] % W * C + 1, by + ps[cur] / W * C + 1, C - 1, C - 1, 2);
            g.setColor(GOOD);
            for (int i = 0; picked && i < nts; i++) frame(g, BX + ts[i] % W * C + 2, by + ts[i] / W * C + 2, C - 3, C - 3, i == tsel ? 4 : 1);
        }

        // The column: the other side's cards on top, the person's below, each with its rounds won.
        face(g, op, CX + 8, by + 8, 7);
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, wins[op] + "승", CX + CW - 1, by + 2, TR);
        tiles(g, op, by + 20);
        tiles(g, 0, by + 112);
        face(g, 0, CX + 8, by + 210, 7);
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, wins[0] + "승", CX + CW - 1, by + 204, TR);

        String s = null, hint = null;
        int color = Arcade.SUB;
        if (phase == P_PLACE && bot[0] < 0 && need[0]) {
            hint = "1쥐 2원숭이 3기린 4코끼리 5말";
            s = why ? "카드 " + nhand[0] + "장을 다 골라요" : nhand[0] < CARDS ? "넉 장만 순서대로, # 로 정해요" : "순서대로 누르고 # 로 정해요";
            if (why) color = BAD;
        } else if (phase == P_PLACE) {
            s = who(jobSeat) + " 카드를 놓고 있어요";
        } else if (phase == P_DOWN) {
            s = cards == 0 ? who(first) + " 먼저 둬요" : "새 카드를 엎어 놓았어요";
        } else if (phase == P_OPEN) {
            s = "맨 앞 장을 열었어요";
        } else if (myMove) {
            hint = HINT[hand[0][used[0]]];
            s = picked ? "갈 칸을 고르고 5, 취소는 *" : "2 4 6 8 로 말을 고르고 5";
        } else if (phase == P_MOVE) {
            s = who(turn) + " 생각하고 있어요";
        } else if (phase == P_MOVED) {
            s = took ? who(turn) + " 말을 잡았어요" : null;
            color = turn == 0 ? GOOD : Arcade.TEXT;
        } else if (phase == P_SKIP) {
            s = who(turn) + " 둘 곳이 없어 넘어가요";
            color = Arcade.TEXT;
        } else if (phase == P_ROUND) {
            hint = roundWin < 0 ? null : "남은 카드를 모두 열었어요";
            s = roundWin < 0 ? "60장이 지나서 비겼어요" : who(roundWin) + " 이 판을 이겼어요";
            color = roundWin == 0 ? GOOD : Arcade.TEXT;
        }
        if (hint != null) {
            g.setColor(Arcade.SUB);
            g.drawString(hint, w / 2, bottom - 2 * lineH - 6, TC);
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드에 그려진 동물처럼", "내 말 하나를 움직여요", "상대의 큰 말을 잡거나", "내 큰 말이 상대 큰 말의", "처음 자리에 가면 이겨요"},
            {"카드 다섯 장", "쥐는 상하좌우로 한 칸", "원숭이는 여덟 방향 한 칸", "기린은 상하좌우 꼭 두 칸", "코끼리는 대각선 한두 칸", "말은 날 일 자로 뛰어요"},
            {"막힘과 잡기", "기린과 코끼리는 지나는 칸이", "막혀 있으면 못 가요", "말은 뛰어넘어요", "상대 말이 있는 칸에 가면", "그 말을 잡아요"},
            {"카드 순서", "다섯 장의 순서를 몰래 정해요", "맨 앞 장만 서로 보여요", "한 장 쓰면 다음 장이 열려요", "둘 곳이 없는 장은 넘어가요", "다 쓰면 다시 순서를 정해요"},
            {"승부", "먼저 두 판을 이기면 끝나요", "많아야 세 판을 해요", "한 판에 60장이 지나면 비겨요", "먼저 두는 쪽은 판마다 바뀌어요", "첫 순서에서 나중에 두는 쪽은", "넉 장만 놓아요"},
            {"키와 시간", "순서는 1 부터 5 까지 눌러요", "# 로 정하고 * 로 다시 해요", "2 4 6 8 로 말과 칸을 골라요", "5 나 # 로 정해요", "순서 60초, 두기 30초예요", "시간이 다 되면 아무렇게나 둬요"},
        };
    }

    /** The five cards side by side: a piece in the middle of a 5 x 5 board and the squares its card reaches. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        for (int c = 0; c < CARDS; c++) {
            int x = cx - 108 + c * 44;
            g.setColor(TINT[c]);
            g.fillRoundRect(x, y, 40, 40, 6, 6);
            g.setColor(GOOD);
            for (int k = 0; k < STEP[c].length; k += 2) g.fillRect(x + 17 + STEP[c][k] * 7, y + 17 + STEP[c][k + 1] * 7, 5, 5);
            g.setColor(Arcade.TEXT);
            g.fillArc(x + 16, y + 16, 7, 7, 0, 360);
            g.drawString(CARD[c], x + 20, y + 42, TC);
        }
        return 42 + lineH;
    }
}
