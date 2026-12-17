/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 숫자 병정 (G30), one against one on a board 6 wide and 9 deep. Each side has fourteen pieces, face down to the
 * other: the numbers 1 ~ 10, three 덫 and one 깃발. Between some squares lies a 빼기 선, eighteen in all, laid by
 * the round's seed the same left and right and the same seen from either side.
 *
 * Setting up (90 s): the fourteen stand somewhere on a side's own three rows. The person's are dealt at random and
 * rearranged by picking one square and then another (the two change places); * deals again.
 *
 * A turn moves one piece to an empty square: one sideways, one diagonally forward, or one or two straight forward
 * (never over a piece, never backward; a 덫 never moves). The piece then meets every piece of the other side
 * that stands beside it (up, down, left, right), all at once and each for itself:
 *   two numbers: the same number, both leave. Across a 빼기 선 the smaller stays. Otherwise the larger stays when
 *   the two add up to 10 or more, the smaller when to less.
 *   a 덫: it and the piece that met it both leave.
 *   a 깃발: it leaves (two 깃발 side by side: nothing happens).
 * Whatever has met stays face up for the rest of the round. A piece that reaches the other side's last row leaves
 * the board face up, and one of the side's pieces that have left (that one too) comes back, face up, on an empty
 * square of the side's own last row, where it meets what stands beside it like any piece that arrives.
 *
 * A side wins when the other 깃발 leaves, when the other side has nothing but its 깃발, when its own 깃발 reaches
 * the other side's last row (at once, before it meets anything), or when the other side cannot move. 60 moves in a
 * row without a piece leaving is a draw, and so is a meeting that leaves both sides with a 깃발 alone. A turn is
 * 30 s; out of time, some move is played.
 *
 * The bots never read a piece that is face down to them. They keep, for the other side's hidden pieces, what each
 * may be: the fourteen less what has been seen, and a piece that has moved is no 덫. 쉬움 moves at random, three
 * times in four forward. 보통 takes the move with the best expected result of the meeting it leads to (what it
 * takes less what it loses, over what the hidden pieces may be) plus a little for going forward. 어려움 adds the
 * move after: what the other side can bring next to the moved piece and next to its own 깃발, and it holds an
 * unmoved piece on the other side's last row three times as likely to be the 깃발. 보통 and 어려움 set their 깃발
 * on their last row, 어려움 with a 덫 in front of it.
 *
 * What differs from the plan (세부기획 문서의 G30 절): the squares are 27 px, not 28 (the line under the board
 * needs the room). Setting up starts from a dealt layout and swaps squares, in place of choosing each piece with
 * 2 and 8 (2 and 8 are also up and down). The 빼기 선 are also the same from either side, so neither has the
 * better ground. The plan leaves open: what a 깃발 does to a 덫 (both leave), whether a piece that comes back
 * meets its neighbours (it does), whether the piece that reached the last row may be the one to come back (it
 * may), a 깃발 on the last row beside a number (the 깃발 has won), both sides down to a 깃발 at once (a draw),
 * and what the turn clock does (a random move).
 */

import javax.microedition.lcdui.Graphics;

final class NumberTroops extends Game {
    static final int W = 6, H = 9, N = W * H, HOME = 3 * W, PIECES = 14, LINES = 18, QUIET = 60;
    static final int TRAP = 11, FLAG = 12;
    /** How many of each a side has, by kind: [1] ~ [10] the numbers, then the 덫 and the 깃발. */
    static final int[] COUNT = {0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 3, 1};
    static final String[] NAME = {"", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "덫", "깃"};
    static final int P_SETUP = 0, P_READY = 1, P_MOVE = 2, P_MOVED = 3, P_FIGHT = 4, P_FALL = 5, P_REVIVE = 6, P_BACK = 7, P_DONE = 8, P_END = 9;
    static final int SETUP_T = 900, MOVE_T = 300, REVIVE_T = 150, READY_T = 12, MOVED_T = 4, FIGHT_T = 12, FALL_T = 10, BACK_T = 8, DONE_T = 20;
    /** Why the round ended: the 깃발 left, a 깃발 alone, the 깃발 on the last row, no move, 60 quiet moves, both a 깃발 alone. */
    static final int BY_FLAG = 0, BY_LONE = 1, BY_REACH = 2, BY_STUCK = 3, BY_QUIET = 4, BY_BARE = 5;
    static final int[] DX = {0, 0, -1, 1}, DY = {-1, 1, 0, 0};
    /** To a bot: what a piece is worth (a number by how many numbers it beats), and what a 깃발 seen, and its own, are. */
    static final int[] VAL = {0, 90, 70, 50, 30, 20, 40, 60, 80, 100, 110, 40, 400};
    static final int WIN = 5000, LOSE = 1500, ADV = 3, INF = 1000000;

    /** Per square: the piece (0 = none, 1 ~ 10, TRAP, FLAG), whose it is, whether the other side has seen it, whether it has moved. */
    final int[] type = new int[N], side = new int[N];
    final boolean[] shown = new boolean[N], moved = new boolean[N];
    /** A 빼기 선 between a square and the one to its right / the one below it. */
    final boolean[] right = new boolean[N], below = new boolean[N];
    /** Per side: the pieces that have left (all were seen), how many, how many still stand, whether the 깃발 does. */
    final int[][] gone = new int[2][PIECES];
    final int[] ngone = new int[2], left = new int[2];
    final boolean[] flag = new boolean[2];
    int phase, turn, first, wait, quiet, moves, winner, how, at, lastFrom, lastTo;
    /** The meeting on screen: the squares beside {@link #at}, what fight() said of each, and whether the piece on at leaves. */
    final int[] fs = new int[4], fo = new int[4];
    int nf;
    boolean meOut;

    // The side to move: every move (from | to << 6). The person's hand on the keys: the pieces that can move, where the picked one can go,
    // the empty squares a piece can come back to.
    final int[] lm = new int[PIECES * 6], ps = new int[PIECES], ts = new int[6], es = new int[W];
    int nlm, nps, nts, nes, cur, tsel, hold, rsel, rsq;
    boolean held;

    // The running bot job: what the other side's hidden pieces may be, then one move weighed a step.
    private static final int J_MOVE = 0, J_REVIVE = 1;
    private int job, jstep, bi, best, bestN, bestM, flagRisk, flagSq;
    /** Per kind of hidden piece (0 not moved, 1 moved, 2 not moved on its last row), my piece and line or no line: what my piece takes, and out of 1024 how often it leaves (lose), how often when the other came to it (hit). */
    private final int[][][] take = new int[3][13][2], lose = new int[3][13][2], hit = new int[3][13][2];
    private final int[] cnt = new int[13];

    int id() {
        return 30;
    }

    int tags() {
        return tags(SPACE, 0, BUNDLE2);
    }

    String name() {
        return "숫자 병정";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.ACCENT);
        g.fillRoundRect(cx - 10, cy - 7, 9, 14, 4, 4);
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx + 2, cy - 7, 9, 14, 4, 4);
        g.setColor(BAD);
        g.fillRect(cx - 1, cy - 5, 3, 10);
        g.setColor(Ui.INK);
        g.fillRect(cx - 7, cy - 1, 3, 3);
        g.fillRect(cx + 5, cy - 3, 3, 7);
    }

    // ---- the rules ----
    /** Piece a has come beside piece b, with or without a 빼기 선 between them: bit 0 = a leaves, bit 1 = b leaves. */
    static int fight(int a, int b, boolean line) {
        if (a == FLAG && b == FLAG) return 0;
        if (a == TRAP || b == TRAP) return 3;
        if (a == FLAG) return 1;
        if (b == FLAG) return 2;
        if (a == b) return 3;
        boolean small = line || a + b < 10;
        return (a < b) == small ? 2 : 1;
    }

    /** The square beside sq to side k (up, down, left, right), or -1 off the board. */
    static int nb(int sq, int k) {
        int x = sq % W + DX[k], y = sq / W + DY[k];
        return x < 0 || x >= W || y < 0 || y >= H ? -1 : y * W + x;
    }

    /** Where side s's piece on sq may go on the board b, into out: straight forward one and two, diagonally forward, sideways. Returns how many. */
    static int targets(int[] b, int s, int sq, int[] out) {
        if (b[sq] == TRAP) return 0;
        int n = 0, d = s == 0 ? -W : W, x = sq % W, f = sq + d;
        if (f >= 0 && f < N) {
            if (b[f] == 0) {
                out[n++] = f;
                if (f + d >= 0 && f + d < N && b[f + d] == 0) out[n++] = f + d;
            }
            if (x > 0 && b[f - 1] == 0) out[n++] = f - 1;
            if (x < W - 1 && b[f + 1] == 0) out[n++] = f + 1;
        }
        if (x > 0 && b[sq - 1] == 0) out[n++] = sq - 1;
        if (x < W - 1 && b[sq + 1] == 0) out[n++] = sq + 1;
        return n;
    }

    /** Whether sq is on the last row of the side facing s. */
    static boolean far(int sq, int s) {
        return sq / W == (s == 0 ? 0 : H - 1);
    }

    boolean line(int p, int q) {
        int a = Math.min(p, q);
        return Math.abs(p - q) == 1 ? right[a] : below[a];
    }

    // ---- the flow ----
    void begin() {
        for (int i = 0; i < N; i++) {
            type[i] = side[i] = 0;
            shown[i] = moved[i] = right[i] = below[i] = false;
        }
        lines();
        first = rnd.nextInt(1000) & 1; // not nextInt(2): that is the seed's top bit, the same for seeds that lie close
        for (int s = 1; s >= 0; s--) {
            deal(s, bot[s] < 0 ? EASY : bot[s]);
            ngone[s] = 0;
            left[s] = PIECES;
            flag[s] = true;
        }
        quiet = moves = nf = nlm = nps = nts = nes = cur = tsel = rsel = rsq = wait = turn = 0;
        winner = how = at = lastFrom = lastTo = hold = -1;
        held = meOut = false;
        job = jstep = bi = best = bestN = bestM = flagRisk = flagSq = 0;
        for (int c = 0; c < 3; c++) for (int a = 0; a <= FLAG; a++) take[c][a][0] = take[c][a][1] = lose[c][a][0] = lose[c][a][1] = hit[c][a][0] = hit[c][a][1] = cnt[a] = 0;
        if (bot[0] < 0) {
            phase = P_SETUP;
            clock(SETUP_T);
            cur = (H - 2) * W + 2;
        } else {
            ready();
        }
    }

    /**
     * The eighteen 빼기 선: the same under both mirrors of the board, so they come in fours (a line and its three
     * images) and in twos (a line on a mirror's axis): four fours and one two, or three fours and three twos.
     */
    private void lines() {
        int twos = 1 + 2 * rnd.nextInt(2), fours = (LINES - 2 * twos) / 4;
        while (fours > 0) {
            int k = rnd.nextInt(20);
            if (k < 12) { // under (x, y), x 0 ~ 2, y 0 ~ 3
                int x = k % 3, y = k / 3;
                if (below[y * W + x]) continue;
                below[y * W + x] = below[y * W + W - 1 - x] = below[(H - 2 - y) * W + x] = below[(H - 2 - y) * W + W - 1 - x] = true;
            } else { // right of (x, y), x 0 ~ 1, y 0 ~ 3
                int x = (k - 12) % 2, y = (k - 12) / 2;
                if (right[y * W + x]) continue;
                right[y * W + x] = right[y * W + W - 2 - x] = right[(H - 1 - y) * W + x] = right[(H - 1 - y) * W + W - 2 - x] = true;
            }
            fours--;
        }
        while (twos > 0) {
            int k = rnd.nextInt(6), a = k < 4 ? k * W + 2 : 4 * W + k - 4, b = k < 4 ? (H - 1 - k) * W + 2 : 4 * W + W - 2 - (k - 4);
            if (right[a]) continue;
            right[a] = right[b] = true;
            twos--;
        }
    }

    /** Side s's fourteen on its three rows, at random. 보통 and 어려움 then set the 깃발 on the last row, 어려움 with a 덫 in front of it. */
    private void deal(int s, int level) {
        int base = s == 0 ? N - HOME : 0, back = s == 0 ? H - 1 : 0;
        for (int i = 0; i < HOME; i++) {
            type[base + i] = i < 10 ? i + 1 : i < 13 ? TRAP : i < PIECES ? FLAG : 0;
            side[base + i] = s;
        }
        for (int i = HOME - 1; i > 0; i--) swap(base + i, base + rnd.nextInt(i + 1));
        if (level == EASY) return;
        int f = base;
        while (type[f] != FLAG) f++;
        if (f / W != back) {
            int to = back * W + rnd.nextInt(W);
            swap(f, to);
            f = to;
        }
        if (level < HARD) return;
        int front = f + (s == 0 ? -W : W), t = base;
        while (type[t] != TRAP) t++;
        if (type[front] != TRAP) swap(front, t);
    }

    private void swap(int a, int b) {
        int t = type[a];
        type[a] = type[b];
        type[b] = t;
    }

    private void ready() {
        phase = P_READY;
        wait = READY_T;
        time = full = 0;
        hold = -1;
    }

    /** The side to move: every move it has. None loses the round; a bot's is a job, the person's has the clock. */
    void startTurn() {
        int s = turn;
        nlm = nps = nts = cur = tsel = 0;
        held = false;
        for (int sq = 0; sq < N; sq++) {
            if (type[sq] == 0 || side[sq] != s) continue;
            int n = targets(type, s, sq, ts);
            for (int i = 0; i < n; i++) lm[nlm++] = sq | ts[i] << 6;
        }
        if (nlm == 0) {
            end(1 - s, BY_STUCK);
            return;
        }
        phase = P_MOVE;
        if (bot[s] >= 0) {
            job = J_MOVE;
            jstep = 0;
            busy = true;
            return;
        }
        clock(MOVE_T);
        // The pieces that can move, the one furthest forward first and the 깃발 last: the cursor starts on a piece worth moving.
        int flagAt = -1;
        for (int k = 0; k < nlm; k++) {
            int sq = lm[k] & 63;
            if (k > 0 && (lm[k - 1] & 63) == sq) continue;
            if (type[sq] == FLAG) flagAt = sq;
            else ps[nps++] = sq;
        }
        if (flagAt >= 0) ps[nps++] = flagAt;
    }

    /** Side s moves its piece from f to t. */
    void play(int s, int f, int t) {
        type[t] = type[f];
        side[t] = s;
        shown[t] = shown[f];
        moved[t] = true;
        type[f] = 0;
        shown[f] = moved[f] = false;
        lastFrom = f;
        lastTo = at = t;
        quiet++;
        moves++;
        held = false;
        time = full = 0;
        phase = P_MOVED;
        wait = MOVED_T;
        sound(Sound.MOVE);
    }

    /** The piece that has come to {@link #at} meets the other side's pieces beside it: they turn face up, and who leaves is settled. */
    private void arrive() {
        int s = side[at], a = type[at];
        nf = 0;
        meOut = false;
        for (int k = 0; k < 4; k++) {
            int n = nb(at, k);
            if (n < 0 || type[n] == 0 || side[n] == s) continue;
            int o = fight(a, type[n], line(at, n));
            fs[nf] = n;
            fo[nf++] = o;
            shown[n] = true;
            meOut |= (o & 1) != 0;
        }
        if (nf == 0) {
            settle();
            return;
        }
        shown[at] = true;
        phase = P_FIGHT;
        wait = FIGHT_T;
        sound(Sound.TOGGLE);
        buzz(40);
    }

    private void drop(int sq) {
        int s = side[sq];
        gone[s][ngone[s]++] = type[sq];
        if (type[sq] == FLAG) flag[s] = false;
        left[s]--;
        type[sq] = 0;
        shown[sq] = moved[sq] = false;
    }

    /** The meeting is over: the round may be, the piece may have reached the last row (it leaves, and one comes back), or the other side moves. */
    private void settle() {
        int s = turn, o = 1 - s;
        nf = 0;
        if (!flag[o] || !flag[s]) {
            end(flag[s] ? s : o, BY_FLAG);
            return;
        }
        if (type[at] != 0 && far(at, s)) {
            drop(at);
            nes = 0;
            for (int x = 0, row = s == 0 ? H - 1 : 0; x < W; x++) if (type[row * W + x] == 0) es[nes++] = row * W + x;
            if (nes > 0) {
                phase = P_REVIVE;
                rsq = 0;
                rsel = 0;
                for (int i = 1; i < ngone[s]; i++) if (VAL[gone[s][i]] > VAL[gone[s][rsel]]) rsel = i;
                if (bot[s] >= 0) {
                    job = J_REVIVE;
                    jstep = 0;
                    busy = true;
                } else {
                    clock(REVIVE_T);
                }
                return;
            }
        }
        if (left[o] == 1 || left[s] == 1) end(left[o] > 1 ? o : left[s] > 1 ? s : -1, left[o] == 1 && left[s] == 1 ? BY_BARE : BY_LONE);
        else if (quiet >= QUIET) end(-1, BY_QUIET);
        else {
            turn = o;
            startTurn();
        }
    }

    /** Side s brings back the i-th of its pieces that have left, face up, on sq of its last row. */
    void revive(int s, int i, int sq) {
        type[sq] = gone[s][i];
        side[sq] = s;
        shown[sq] = moved[sq] = true;
        gone[s][i] = gone[s][--ngone[s]];
        left[s]++;
        lastFrom = -1;
        lastTo = at = sq;
        time = full = 0;
        phase = P_BACK;
        wait = BACK_T;
        sound(Sound.GOOD);
    }

    private void end(int w, int why) {
        winner = w;
        how = why;
        time = full = 0;
        phase = P_DONE;
        wait = DONE_T;
        sound(w == 0 ? Sound.BIG : Sound.OVER);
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
        boolean mark = code == '#' || code == '*', go = code == '#' || act == FIRE && !mark;
        int dx = mark ? 0 : act == LEFT ? -1 : act == RIGHT ? 1 : 0, dy = mark ? 0 : act == UP ? -1 : act == DOWN ? 1 : 0;
        if (phase == P_SETUP) {
            if (code == '#' || act == SOFT) {
                sound(Sound.GOOD);
                ready();
            } else if (code == '*') {
                deal(0, EASY);
                hold = -1;
                sound(Sound.TOGGLE);
            } else if (go) {
                if (hold < 0) {
                    hold = cur;
                } else {
                    swap(hold, cur);
                    hold = -1;
                }
                sound(Sound.MOVE);
            } else if (dx != 0 || dy != 0) {
                cur = (N - HOME) + ((cur / W - (H - 3) + dy + 3) % 3) * W + (cur % W + dx + W) % W;
            }
        } else if (phase == P_MOVE && turn == 0) {
            if (!held) {
                if (go) {
                    held = true;
                    nts = targets(type, 0, ps[cur], ts);
                    tsel = 0;
                    sound(Sound.TOGGLE);
                } else if (dx != 0 || dy != 0) {
                    cur = toward(ps, nps, cur, dx, dy);
                }
            } else if (go) {
                play(0, ps[cur], ts[tsel]);
            } else if (code == '*') {
                held = false;
            } else if (dx != 0 || dy != 0) {
                tsel = toward(ts, nts, tsel, dx, dy);
            }
        } else if (phase == P_REVIVE && turn == 0) {
            if (go) revive(0, rsel, es[rsq]);
            else if (dx != 0) rsq = (rsq + dx + nes) % nes;
            else if (dy != 0) rsel = (rsel + dy + ngone[0]) % ngone[0];
        }
    }

    void tick() {
        if (phase == P_SETUP) {
            if (timeUp()) ready();
        } else if (phase == P_READY) {
            if (--wait == 0) {
                turn = first;
                startTurn();
            }
        } else if (phase == P_MOVE) {
            if (timeUp()) {
                int m = lm[rnd.nextInt(nlm)];
                play(turn, m & 63, m >> 6);
            }
        } else if (phase == P_MOVED) {
            if (--wait > 0) return;
            if (type[at] == FLAG && far(at, turn)) end(turn, BY_REACH);
            else arrive();
        } else if (phase == P_BACK) {
            if (--wait == 0) arrive();
        } else if (phase == P_FIGHT) {
            if (--wait == 0) {
                phase = P_FALL;
                wait = FALL_T;
                boolean any = meOut;
                for (int i = 0; i < nf; i++) any |= (fo[i] & 2) != 0;
                if (any) quiet = 0;
                sound(!any ? Sound.MOVE : (meOut ? side[at] : 1 - side[at]) == 0 ? Sound.BAD : Sound.GOOD);
            }
        } else if (phase == P_FALL) {
            if (--wait > 0) return;
            for (int i = 0; i < nf; i++) if ((fo[i] & 2) != 0) drop(fs[i]);
            if (meOut) drop(at);
            settle();
        } else if (phase == P_REVIVE) {
            if (timeUp()) revive(turn, rsel, es[rsq]);
        } else if (phase == P_DONE) {
            if (--wait == 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    // ---- the bots ----
    boolean think() {
        int s = turn, level = bot[s];
        if (level == EASY) {
            if (job == J_REVIVE) {
                revive(s, rnd.nextInt(ngone[s]), es[rnd.nextInt(nes)]);
                return true;
            }
            // The moves that go forward, three times in four when there is one.
            int fwd = 0;
            for (int k = 0; k < nlm; k++) if ((lm[k] & 63) / W != (lm[k] >> 6) / W) fwd++;
            int pick = fwd > 0 && rnd.nextInt(4) != 0 ? rnd.nextInt(fwd) : -1, m = pick < 0 ? lm[rnd.nextInt(nlm)] : 0;
            for (int k = 0; pick >= 0 && k < nlm; k++) if ((lm[k] & 63) / W != (lm[k] >> 6) / W && pick-- == 0) m = lm[k];
            play(s, m & 63, m >> 6);
            return true;
        }
        int kinds = level == HARD ? 3 : 2;
        if (jstep < kinds * 12) { // what the hidden pieces may be: one kind of hidden piece against one of my pieces a step
            if (jstep == 0) census(s);
            table(jstep / 12, jstep % 12 + 1);
            jstep++;
            return false;
        }
        if (job == J_REVIVE) {
            // The piece worth the most comes back (settle() chose it), to the square where its meeting is best.
            int a = gone[s][rsel], sq = 0, top = -INF;
            for (int i = 0; i < nes; i++) {
                int v = gain(s, a, es[i], -1);
                if (v > top) {
                    top = v;
                    sq = i;
                }
            }
            revive(s, rsel, es[sq]);
            return true;
        }
        if (jstep == kinds * 12) {
            bi = bestN = 0;
            best = -INF;
            flagRisk = 0;
            for (int sq = 0; sq < N; sq++) if (type[sq] == FLAG && side[sq] == s) flagSq = sq;
            if (level == HARD) flagRisk = risk(s, FLAG, flagSq, -1, -1);
            jstep++;
            return false;
        }
        int m = lm[bi++], v = score(s, m & 63, m >> 6);
        // Equal moves: one of them, each as likely.
        if (v > best) {
            best = v;
            bestN = 1;
            bestM = m;
        } else if (v == best && rnd.nextInt(++bestN) == 0) {
            bestM = m;
        }
        if (bi < nlm) return false;
        play(s, bestM & 63, bestM >> 6);
        return true;
    }

    /** What side me knows of the other side's hidden pieces: per kind, the fourteen less what stands face up and what has left. */
    private void census(int me) {
        int o = 1 - me;
        for (int t = 1; t <= FLAG; t++) cnt[t] = COUNT[t];
        for (int sq = 0; sq < N; sq++) if (type[sq] != 0 && side[sq] == o && shown[sq]) cnt[type[sq]]--;
        for (int i = 0; i < ngone[o]; i++) cnt[gone[o][i]]--;
    }

    /** For hidden pieces of kind c against my piece a: what it takes on average, and how often it leaves. A moved piece is no 덫; one that waits on its last row is three times as likely the 깃발. */
    private void table(int c, int a) {
        for (int ln = 0; ln < 2; ln++) {
            int sum = 0, tk = 0, ls = 0, ht = 0;
            for (int t = 1; t <= FLAG; t++) {
                int w = c == 1 && t == TRAP ? 0 : c == 2 && t == FLAG ? 3 * cnt[t] : cnt[t];
                if (w == 0) continue;
                int o = fight(a, t, ln == 1);
                sum += w;
                if ((o & 2) != 0) tk += w * VAL[t];
                if ((o & 1) != 0) {
                    ls += w;
                    if (t != TRAP) ht += w;
                }
            }
            take[c][a][ln] = sum == 0 ? 0 : tk / sum;
            lose[c][a][ln] = sum == 0 ? 0 : ls * 1024 / sum;
            hit[c][a][ln] = sum == 0 ? 0 : ht * 1024 / sum;
        }
    }

    /** The kind a hidden piece of the other side is, to side me: moved, or still on its last row (어려움 only), or neither. */
    private int kind(int me, int sq) {
        return moved[sq] ? 1 : bot[me] == HARD && far(sq, me) ? 2 : 0;
    }

    /** What side me expects of its piece a arriving on t (having left f, or -1): what it takes less what it loses. Reads only what me can see. */
    private int gain(int me, int a, int t, int f) {
        int tk = 0, live = 1024;
        for (int k = 0; k < 4; k++) {
            int n = nb(t, k);
            if (n < 0 || n == f || type[n] == 0 || side[n] == me) continue;
            int ln = line(t, n) ? 1 : 0;
            if (shown[n]) {
                int o = fight(a, type[n], ln == 1);
                if ((o & 2) != 0) tk += type[n] == FLAG ? WIN : VAL[type[n]];
                if ((o & 1) != 0) live = 0;
            } else {
                int c = kind(me, n);
                tk += take[c][a][ln];
                live = live * (1024 - lose[c][a][ln]) >> 10;
            }
        }
        return tk - ((1024 - live) * (a == FLAG ? LOSE : VAL[a]) >> 10);
    }

    /**
     * What side me stands to lose of its piece a on s, once its move f -> t is made (-1, -1: as the board is), if the
     * other side brings a piece beside it: the worst of the pieces that can come, each by what it may be.
     */
    private int risk(int me, int a, int s, int f, int t) {
        int o = 1 - me, d = o == 0 ? -W : W, worst = 0;
        for (int k = 0; k < 4; k++) {
            int n = nb(s, k);
            if (n < 0 || n == t || n != f && type[n] != 0) continue;
            int ln = line(s, n) ? 1 : 0, x = n % W;
            for (int j = 0; j < 6; j++) { // from where a piece comes to n: one or two straight, the two diagonals, the two sides
                int q = j == 0 ? n - d : j == 1 ? n - 2 * d : j == 2 || j == 4 ? (j == 2 ? n - d : n) - 1 : (j == 3 ? n - d : n) + 1;
                if (q < 0 || q >= N || (j == 2 || j == 4) && x == 0 || (j == 3 || j == 5) && x == W - 1) continue;
                if (q == t || q == f || type[q] == 0 || side[q] != o) continue;
                if (j == 1 && n - d != f && (n - d == t || type[n - d] != 0)) continue;
                int p = !shown[q] ? hit[kind(me, q)][a][ln] : type[q] != TRAP && (fight(a, type[q], ln == 1) & 1) != 0 ? 1024 : 0;
                worst = Math.max(worst, p);
            }
        }
        return worst * (a == FLAG ? LOSE : VAL[a]) >> 10;
    }

    /** A move weighed: the meeting it leads to, the rows it gains, and for 어려움 what the other side can do to the piece and to the 깃발 after it. */
    private int score(int me, int f, int t) {
        int a = type[f], rows = Math.abs(t / W - f / W), v = gain(me, a, t, f);
        if (a == FLAG) {
            if (far(t, me)) return WIN;
            v -= 6;
        } else {
            v += ADV * rows;
            // On the last row the piece leaves and the best of what has left comes back.
            for (int i = 0; far(t, me) && i < ngone[me]; i++) v = Math.max(v, VAL[gone[me][i]] - VAL[a]);
        }
        if (bot[me] < HARD) return v;
        v += (risk(me, a, f, -1, -1) - risk(me, a, t, f, t)) / 2;
        if (a != FLAG) v += flagRisk - risk(me, FLAG, flagSq, f, t);
        return v;
    }

    // ---- result ----
    String soft() {
        return phase == P_SETUP && bot[0] < 0 ? "준비 끝" : null;
    }

    String round() {
        return phase == P_SETUP ? null : quiet + "/" + QUIET;
    }

    int place(int seat) {
        return winner < 0 || winner == seat ? 1 : 2;
    }

    String note(int seat) {
        return (winner < 0 ? "비김" : winner == seat ? "이김" : "짐") + ", 남은 말 " + left[seat] + "개";
    }

    int score() {
        return (winner == 0 ? 100 : winner < 0 ? 50 : 0) + left[0];
    }

    String scoreText(int v) {
        return (v >= 100 ? "이김" : v >= 50 ? "비김" : "짐") + ", 남은 말 " + v % 50 + "개";
    }

    // ---- painting ----
    private static final int C = 27, BX = 4, CX = 172;

    /** A piece in the cell at (x, y): its back, or its face (the person's lit, the other side's on paper) with a folded corner once the other side has seen it. */
    private static void tile(Graphics g, int x, int y, int t, boolean own, boolean face, boolean seen) {
        if (!face) {
            g.setColor(Ui.FUR[0]);
            g.fillRoundRect(x + 3, y + 3, C - 5, C - 5, 6, 6);
            g.setColor(Ui.LIP);
            g.fillRect(x + 10, y + 10, C - 19, C - 19);
            return;
        }
        g.setColor(own ? Ui.ACCENT : Ui.PAPER);
        g.fillRoundRect(x + 3, y + 3, C - 5, C - 5, 6, 6);
        g.setColor(Ui.INK);
        Arcade.bold(g, NAME[t], x + C / 2 + 1, y + C / 2 - 5, TC);
        if (own && seen) g.fillTriangle(x + C - 3, y + 3, x + C - 10, y + 3, x + C - 3, y + 10);
    }

    /** A side's pieces that have left, from y down, as many to a line as fit the column. */
    private void lost(Graphics g, int s, int y) {
        String line = "";
        int wide = 0;
        g.setColor(Ui.SUB);
        for (int i = 0; i < ngone[s]; i++) {
            int t = gone[s][i], tw = t < 10 ? 6 : t == 10 ? 12 : 11;
            if (wide > 0 && wide + 6 + tw > 64) {
                g.drawString(line, CX, y, TL);
                y += lineH;
                line = "";
                wide = 0;
            }
            line = wide == 0 ? NAME[t] : line + " " + NAME[t];
            wide += (wide == 0 ? 0 : 6) + tw;
        }
        if (wide > 0) g.drawString(line, CX, y, TL);
    }

    private void mark(Graphics g, int sq, int by, int color, int thick) {
        g.setColor(color);
        frame(g, BX + sq % W * C + 1, by + sq / W * C + 1, C - 1, C - 1, thick);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int by = top + 1;
        boolean mine = bot[0] < 0, myMove = phase == P_MOVE && turn == 0 && mine, open = phase >= P_DONE;
        g.setColor(Ui.KIND_BG[5]);
        g.fillRect(BX, by, W * C + 1, 3 * C);
        g.setColor(Ui.CARD);
        g.fillRect(BX, by + 3 * C, W * C + 1, 3 * C);
        g.setColor(Ui.ACCENT_BG);
        g.fillRect(BX, by + 6 * C, W * C + 1, 3 * C + 1);
        if (lastTo >= 0 && phase != P_SETUP) {
            if (lastFrom >= 0) {
                g.setColor(Ui.TRAIL);
                g.fillRect(BX + lastFrom % W * C, by + lastFrom / W * C, C, C);
            }
            g.setColor(Ui.TRAIL_END);
            g.fillRect(BX + lastTo % W * C, by + lastTo / W * C, C, C);
        }
        g.setColor(Ui.LINE);
        for (int x = 0; x <= W; x++) g.drawLine(BX + x * C, by, BX + x * C, by + H * C);
        for (int y = 0; y <= H; y++) g.drawLine(BX, by + y * C, BX + W * C, by + y * C);
        for (int sq = 0; sq < N; sq++) {
            if (type[sq] != 0) tile(g, BX + sq % W * C, by + sq / W * C, type[sq], side[sq] == 0, side[sq] == 0 || shown[sq] || open, shown[sq]);
        }
        g.setColor(BAD);
        for (int sq = 0; sq < N; sq++) {
            int x = BX + sq % W * C, y = by + sq / W * C;
            if (right[sq]) g.fillRect(x + C - 1, y + 6, 3, C - 11);
            if (below[sq]) g.fillRect(x + 6, y + C - 1, C - 11, 3);
        }
        if (phase == P_FIGHT || phase == P_FALL) {
            boolean fall = phase == P_FALL;
            mark(g, at, by, fall && meOut ? BAD : WARN, 2);
            for (int i = 0; i < nf; i++) mark(g, fs[i], by, fall && (fo[i] & 2) != 0 ? BAD : WARN, 2);
        } else if (phase == P_SETUP && mine) {
            if (hold >= 0) mark(g, hold, by, GOOD, 3);
            mark(g, cur, by, Ui.ACCENT, 2);
        } else if (myMove) {
            mark(g, ps[cur], by, Ui.ACCENT, 2);
            for (int i = 0; held && i < nts; i++) mark(g, ts[i], by, GOOD, i == tsel ? 4 : 1);
        } else if (phase == P_REVIVE && turn == 0 && mine) {
            tile(g, BX + es[rsq] % W * C, by + es[rsq] / W * C, gone[0][rsel], true, true, true);
            mark(g, es[rsq], by, GOOD, 2);
        }

        // The column: the other side on top, the person below, each with how many still stand and what has left; the rule between.
        for (int s = 0; s < 2; s++) {
            int y = s == 1 ? by + 2 : by + H * C - 17;
            face(g, s, CX + 8, y + 8, 7);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "말 " + left[s], w - 5, y + 2, TR);
            lost(g, s, s == 1 ? by + 21 : by + H * C - 68);
        }
        g.setColor(Ui.SUB);
        g.drawString("합 10 부터", CX, by + 82, TL);
        g.drawString("큰 수 승", CX, by + 82 + lineH, TL);
        g.drawString("합 9 까지", CX, by + 84 + 2 * lineH, TL);
        g.drawString("작은 수 승", CX, by + 84 + 3 * lineH, TL);
        g.drawString("선 너머", CX + 8, by + 86 + 4 * lineH, TL);
        g.drawString("작은 수 승", CX, by + 86 + 5 * lineH, TL);
        g.setColor(BAD);
        g.fillRect(CX, by + 87 + 4 * lineH, 3, lineH - 2);

        String s = null;
        int color = Ui.SUB;
        if (phase == P_SETUP) {
            s = !mine ? null : hold >= 0 ? "바꿀 칸에서 5 를 눌러요" : "5 로 집어 바꿔요, * 섞기, # 준비 끝";
        } else if (phase == P_READY) {
            s = who(first) + " 먼저 둬요";
            color = Ui.TEXT;
        } else if (myMove) {
            s = held ? "갈 칸을 고르고 5, 취소는 *" : "2 4 6 8 로 말을 고르고 5";
        } else if (phase == P_MOVE) {
            s = who(turn) + " 생각하고 있어요";
        } else if (phase == P_FIGHT || phase == P_FALL) {
            s = met();
            color = Ui.TEXT;
        } else if (phase == P_REVIVE) {
            s = turn == 0 && mine ? "2 8 로 말, 4 6 으로 자리를 골라 5" : who(turn) + " 말을 되살려요";
        } else if (phase == P_BACK) {
            s = who(turn) + " 말을 되살렸어요";
            color = Ui.TEXT;
        } else if (phase >= P_DONE) {
            s = how == BY_QUIET ? "60수 동안 빠진 말이 없어 비겼어요" : how == BY_BARE ? "둘 다 깃발만 남아 비겼어요"
                : how == BY_FLAG ? (winner == 0 ? "상대 깃발을 뺐어요" : "내 깃발이 빠졌어요")
                : how == BY_LONE ? (winner == 0 ? "상대에게 깃발만 남았어요" : "나에게 깃발만 남았어요")
                : how == BY_REACH ? (winner == 0 ? "내 깃발이 끝 줄에 닿았어요" : "상대 깃발이 끝 줄에 닿았어요")
                : winner == 0 ? "상대가 움직일 수 없어요" : "내가 움직일 수 없어요";
            color = winner == 0 ? GOOD : Ui.TEXT;
        }
        status(g, s, w, bottom, color);
    }

    /** The meeting in words: one pair by its rule, several as one line. */
    private String met() {
        if (nf > 1) return "여럿이 맞닿아 한꺼번에 겨뤄요";
        int a = type[at], b = type[fs[0]];
        if (a == FLAG && b == FLAG) return "깃발끼리는 아무 일도 없어요";
        if (a == TRAP || b == TRAP) return "덫에 걸려 함께 빠져요";
        if (a == FLAG || b == FLAG) return "깃발은 겨루면 바로 빠져요";
        String pair = a + " 대 " + b + ", ";
        if (a == b) return pair + "같은 수라 둘 다 빠져요";
        if (line(at, fs[0])) return pair + "빼기 선이라 작은 수가 이겨요";
        return pair + "합 " + (a + b) + ", " + (a + b >= 10 ? "큰 수가 이겨요" : "작은 수가 이겨요");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "숫자 병정을 몰래 세워 두고", "번갈아 한 말씩 나아가요", "상대 말과 맞닿으면 겨뤄요", "상대 깃발을 빼면 이겨요", "말은 숫자 1 부터 10 까지와", "덫 셋, 깃발 하나예요"},
            {"겨루기", "맞닿은 두 수의 합이 10 부터면", "큰 수가 남고 작은 수가 빠져요", "합이 9 까지면 작은 수가 남아요", "빨간 빼기 선 너머로 닿으면", "늘 작은 수가 남아요", "같은 수는 둘 다 빠져요"},
            {"덫과 깃발", "덫은 움직이지 못해요", "덫에 닿은 말은 덫과 함께 빠져요", "깃발은 겨루면 바로 빠져요", "깃발끼리는 아무 일도 없어요", "한 번 겨룬 말은 끝까지 보여요"},
            {"움직이기", "옆으로 한 칸, 앞 대각선 한 칸,", "앞으로 한 칸이나 두 칸 가요", "뛰어넘거나 뒤로 가지 못해요", "말이 있는 칸에는 못 가요", "상대 끝 줄에 닿은 말은 빠지고", "빠진 내 말 하나가 되살아나요"},
            {"승부", "상대 깃발을 빼면 이겨요", "상대에게 깃발만 남아도 이겨요", "내 깃발이 상대 끝 줄에 닿거나", "상대가 움직일 수 없어도 이겨요", "60수 동안 빠진 말이 없으면", "비겨요"},
            {"키와 시간", "준비는 5 로 두 칸을 집어 바꿔요", "* 는 다시 섞기, # 은 준비 끝", "2 4 6 8 로 고르고 5 나 # 로 정해요", "고른 말은 * 로 내려놓아요", "준비 90초, 차례 30초예요", "시간이 다 되면 아무 수나 둬요"},
        };
    }

    /** Three meetings side by side: 4 and 6, 4 and 5, 9 and 2 across a 빼기 선, each with the one that stays lit. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        int[] a = {4, 4, 9}, b = {6, 5, 2};
        for (int i = 0; i < 3; i++) {
            int x = cx - 105 + i * 72;
            boolean first = (fight(a[i], b[i], i == 2) & 1) == 0;
            g.setColor(Ui.CARD);
            g.fillRoundRect(x, y, 66, 34, 6, 6);
            g.setColor(first ? Ui.ACCENT : Ui.PAPER_DIM);
            g.fillRoundRect(x + 6, y + 6, 22, 22, 6, 6);
            g.setColor(first ? Ui.PAPER_DIM : Ui.ACCENT);
            g.fillRoundRect(x + 38, y + 6, 22, 22, 6, 6);
            g.setColor(Ui.INK);
            Arcade.bold(g, NAME[a[i]], x + 17, y + 11, TC);
            Arcade.bold(g, NAME[b[i]], x + 49, y + 11, TC);
            if (i == 2) {
                g.setColor(BAD);
                g.fillRect(x + 32, y + 8, 3, 18);
            }
            g.setColor(Ui.SUB);
            g.drawString(i == 0 ? "합 10" : i == 1 ? "합 9" : "빼기 선", x + 33, y + 37, TC);
        }
        return 37 + lineH;
    }
}
