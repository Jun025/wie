/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 입찰 오목 (G11), one against one on 13 x 13 points. Nobody simply places a stone: each
 * round one side (black first, then in turn) names three free points next to each other on a
 * line, both sides secretly bid points on each of the three, and a point gets the stone of
 * whoever bid more on it (a level bid: the side that did not name the points). Only the
 * stones are shown, never the bids or what a side has left. Each round brings 10 points and
 * half of what was not bid (rounded down) is carried over, so a side holds 10 to 16. A bid is
 * spent whether it takes the point or not, and is at least 1 a point.
 * A row of exactly five wins (six or more is nothing). If both make five in the same round
 * the side with more rows wins, and with as many rows each the side that did not name the
 * points. With no three free points in a row left the game is drawn.
 *
 * The bots value a free point by the rows a stone there would make, for itself and for the
 * other side. 쉬움 names points at random near its stones and bids at random. 보통 names the
 * three points worth most to it, bids in proportion to what each point is worth to either
 * side, and spends everything once a row of four or five is at stake. 어려움 also counts what
 * a point does together with the round's other two, keeps points back in quiet rounds, and
 * works out from its own bids and the stones shown how many points the other side can hold at
 * least and at most: it never bids more than surely takes a point, and names its own fifth
 * point only when the other side may be unable to outbid it. A bot never reads the other
 * side's bids or points.
 */

import javax.microedition.lcdui.Graphics;

final class BidOmok extends Game {
    static final int N = 13, NN = N * N, GRANT = 10, WIN = 1000;
    /** The four lines through a point: across, down, and the two diagonals. */
    static final int[] DX = {1, 0, 1, 1}, DY = {0, 1, 1, -1};
    /** What a row of 1, 2, 3, 4 is worth per open end. */
    static final int[] LINE = {0, 1, 3, 12, 40};
    static final int P_PICK = 0, P_BID = 1, P_HIDE = 2, P_SHOW = 3, P_END = 4;
    static final int PICK_T = 300, BID_T = 300, HIDE_T = 10, SHOW_T = 20;
    /** Points valued per think() call (the engine's JVM is slow: a call stays at a few thousand bytecodes). */
    static final int SLICE = 6;
    /** The board is the game's kind's colour in shade, so a black stone and a white one both stand on it. */
    static final int STEP = 17, BOARD = Ui.KIND_LIP[SPACE - 1], GRID = Ui.GOOD_BG, DARK = Ui.INK;

    /** 0 = free, else 1 + the seat whose stone it is. */
    final byte[] cell = new byte[NN];
    /** Per seat: points in hand this round, points not bid last round, rows of five, stones on the board. */
    final int[] pts = new int[2], left = new int[2], fives = new int[2], stones = new int[2];
    final int[][] bid = new int[2][3];
    final boolean[] in = new boolean[2];
    /** The round's three points, and whose stone each got. */
    final int[] tri = new int[3], took = new int[3];
    /** The rows of five made this round: first point * 4 + line. */
    final int[] fiveAt = new int[12];
    int nfive;
    /** Per seat: the least and the most points the other side can hold, as far as that seat can tell. */
    final int[] olo = new int[2], ohi = new int[2];
    /** winner: -1 not yet, 0 or 1, 2 = drawn. (cx, cy) and cd: the middle and the line of the three points the person is naming. */
    int phase, round, black, picker, winner, wait, cx, cy, cd, cur, why;

    // The running job: J_PICK looks at every three points in a row (and for a bot values every point first).
    private static final int J_PICK = 0, J_BID = 1;
    private int job, jat, nleg, first, best, bestV;
    private final int[][] val = new int[2][NN];
    private final int[] wv = new int[3];

    int id() {
        return 11;
    }

    int tags() {
        return tags(SPACE, AUCTION, BUNDLE1);
    }

    String name() {
        return "입찰 오목";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(BOARD);
        g.fillRect(cx - 10, cy - 1, 21, 2);
        g.fillRect(cx - 1, cy - 10, 2, 21);
        disc(g, cx - 5, cy - 5, 4, Ui.ACCENT);
        disc(g, cx + 5, cy + 5, 4, Ui.ACCENT);
        disc(g, cx + 5, cy - 5, 4, Ui.PAPER);
    }

    void begin() {
        for (int p = 0; p < NN; p++) cell[p] = 0;
        for (int p = 0; p < NN; p++) val[0][p] = val[1][p] = 0;
        for (int s = 0; s < 2; s++) {
            pts[s] = olo[s] = ohi[s] = GRANT;
            left[s] = fives[s] = stones[s] = 0;
            in[s] = false;
        }
        for (int i = 0; i < 3; i++) tri[i] = took[i] = wv[i] = 0;
        for (int i = 0; i < 3; i++) bid[0][i] = bid[1][i] = 1;
        for (int i = 0; i < fiveAt.length; i++) fiveAt[i] = 0;
        nfive = wait = cd = cur = 0;
        cx = cy = N / 2;
        round = 1;
        black = picker = rnd.nextInt(2);
        winner = -1;
        startRound();
    }

    /** A round starts with a job: is there anything left to name, and where (the bot's choice, or where the person's marker goes). */
    private void startRound() {
        phase = P_PICK;
        time = full = why = 0;
        job = J_PICK;
        jat = bot[picker] >= 0 ? 0 : NN; // a bot values every point first
        nleg = bestV = 0;
        first = best = -1;
        busy = true;
    }

    private int at(int x, int y) {
        return x < 0 || y < 0 || x >= N || y >= N ? -1 : cell[y * N + x];
    }

    /** How many stones of {@code me} follow (x, y) along (dx, dy) without a gap. */
    private int run(int x, int y, int dx, int dy, int me) {
        int n = 0;
        while (at(x += dx, y += dy) == me) n++;
        return n;
    }

    /** Whether a, b, c are three free points next to each other on one line, in that order. */
    boolean triple(int a, int b, int c) {
        if (a < 0 || a >= NN || b < 0 || b >= NN || c < 0 || c >= NN || cell[a] != 0 || cell[b] != 0 || cell[c] != 0) return false;
        int dx = b % N - a % N, dy = b / N - a / N;
        return (dx != 0 || dy != 0) && Math.abs(dx) <= 1 && Math.abs(dy) <= 1 && c % N - b % N == dx && c / N - b / N == dy;
    }

    /** The first point of the row of exactly five through the stone at p along line d, or -1: six or more in a row is no five. */
    int five(int p, int d) {
        int x = p % N, y = p / N, me = cell[p];
        int a = run(x, y, DX[d], DY[d], me), b = run(x, y, -DX[d], -DY[d], me);
        return a + b + 1 == 5 ? p - b * (DX[d] + DY[d] * N) : -1;
    }

    /** Seat s names the round's three points. False, and nothing changes, unless it is s's pick and they are three free points in a row. */
    boolean choose(int s, int a, int b, int c) {
        if (phase != P_PICK || busy || s != picker || !triple(a, b, c)) return false;
        tri[0] = a;
        tri[1] = b;
        tri[2] = c;
        phase = P_BID;
        cur = 0;
        boolean person = false;
        for (int t = 0; t < 2; t++) {
            in[t] = false;
            // A person starts from an even split of the points in hand (fewer keys than up from 1); a bot sets its own.
            bid[t][0] = bid[t][1] = bid[t][2] = bot[t] < 0 ? pts[t] / 3 : 1;
            person |= bot[t] < 0;
        }
        sound(Sound.MOVE);
        if (person) clock(BID_T); // the bots bid once the person has
        else botsBid();
        return true;
    }

    private void botsBid() {
        time = full = 0;
        job = J_BID;
        jat = 0;
        busy = true;
    }

    /** Seat s hands in its three bids. False unless each is 1 or more and together they are within its points. */
    boolean bidIn(int s, int b0, int b1, int b2) {
        if (phase != P_BID || busy || in[s] || b0 < 1 || b1 < 1 || b2 < 1 || b0 + b1 + b2 > pts[s]) return false;
        bid[s][0] = b0;
        bid[s][1] = b1;
        bid[s][2] = b2;
        in[s] = true;
        sound(Sound.TOGGLE);
        for (int t = 0; t < 2; t++) if (bot[t] < 0 && !in[t]) return true; // the other person is still bidding
        if (bot[0] >= 0 || bot[1] >= 0) botsBid();
        else hide();
        return true;
    }

    /** Both are in: the three points stay covered for a moment. */
    private void hide() {
        phase = P_HIDE;
        wait = HIDE_T;
        time = full = 0;
    }

    /** The stones go down, a row of five ends the game, and what was not bid is halved into the next round. */
    private void open() {
        int o = 1 - picker;
        left[0] = pts[0];
        left[1] = pts[1];
        for (int i = 0; i < 3; i++) {
            took[i] = bid[picker][i] > bid[o][i] ? picker : o; // a level bid goes to the side that did not name the points
            cell[tri[i]] = (byte) (1 + took[i]);
            stones[took[i]]++;
            left[0] -= bid[0][i];
            left[1] -= bid[1][i];
        }
        // Rows of five can only run through the new stones; one row through two of them counts once.
        nfive = fives[0] = fives[1] = 0;
        for (int i = 0; i < 3; i++) {
            for (int d = 0; d < 4; d++) {
                int f = five(tri[i], d);
                if (f < 0) continue;
                boolean dup = false;
                for (int k = 0; k < nfive; k++) dup |= fiveAt[k] == f * 4 + d;
                if (dup) continue;
                fiveAt[nfive++] = f * 4 + d;
                fives[took[i]]++;
            }
        }
        if (nfive > 0) winner = fives[0] > fives[1] ? 0 : fives[1] > fives[0] ? 1 : o;
        learn(0);
        learn(1);
        pts[0] = GRANT + left[0] / 2;
        pts[1] = GRANT + left[1] / 2;
        phase = P_SHOW;
        wait = SHOW_T;
        int mine = 0;
        for (int i = 0; i < 3; i++) if (took[i] == 0) mine++;
        sound(winner == 0 || winner < 0 && mine >= 2 ? Sound.GOOD : winner == 1 ? Sound.BAD : Sound.TOGGLE);
        if (mine >= 2) buzz(40);
    }

    /**
     * What seat s can tell of the other side's points from its own bids and the stones: a point
     * the other side took cost it at least s's bid (one more if it named the points), a point it
     * lost cost it less than that.
     */
    private void learn(int s) {
        int o = 1 - s, lo = 0, hi = 0;
        for (int i = 0; i < 3; i++) {
            int edge = bid[s][i] + (o == picker ? 1 : 0);
            if (took[i] == o) {
                lo += edge;
                hi += ohi[s];
            } else {
                lo += 1;
                hi += edge - 1;
            }
        }
        hi = Math.min(hi, ohi[s]);
        int most = GRANT + (ohi[s] - lo) / 2;
        olo[s] = GRANT + Math.max(0, olo[s] - hi) / 2;
        ohi[s] = most;
    }

    private void next() {
        if (winner >= 0) {
            end();
            return;
        }
        round++;
        picker = 1 - picker;
        startRound();
    }

    private void end() {
        phase = P_END;
        time = full = 0;
        over = true;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        boolean fire = code == '#' || code != '*' && act == FIRE;
        if (phase == P_PICK && picker == 0) {
            int st = DX[cd] + DY[cd] * N, mid = cy * N + cx;
            if (fire) {
                if (choose(0, mid - st, mid, mid + st)) return;
                why = 1;
                sound(Sound.BAD);
                return;
            }
            if (code == '*') cd = (cd + 1) % 4;
            else if (act == LEFT) cx--;
            else if (act == RIGHT) cx++;
            else if (act == UP) cy--;
            else if (act == DOWN) cy++;
            // the three points stay on the board
            cx = Math.max(DX[cd], Math.min(N - 1 - DX[cd], cx));
            cy = Math.max(DY[cd] == 0 ? 0 : 1, Math.min(N - 1 - (DY[cd] == 0 ? 0 : 1), cy));
            why = 0;
        } else if (phase == P_BID && !in[0]) {
            if (fire) bidIn(0, bid[0][0], bid[0][1], bid[0][2]);
            else if (code == '*') return;
            else if (act == LEFT || act == RIGHT) cur = (cur + (act == LEFT ? 2 : 1)) % 3;
            else if (act == UP && bid[0][0] + bid[0][1] + bid[0][2] < pts[0]) bid[0][cur]++;
            else if (act == DOWN && bid[0][cur] > 1) bid[0][cur]--;
        }
    }

    void tick() {
        if (phase == P_PICK) {
            // out of time: the first three free points from the top left
            if (timeUp()) choose(picker, first / 4, first / 4 + step(first % 4), first / 4 + 2 * step(first % 4));
        } else if (phase == P_BID) {
            if (timeUp()) for (int s = 0; s < 2; s++) if (bot[s] < 0 && !in[s]) bidIn(s, 1, 1, 1);
        } else if (phase == P_HIDE) {
            if (--wait == 0) open();
        } else if (phase == P_SHOW) {
            if (--wait == 0) next();
        }
    }

    private static int step(int d) {
        return DX[d] + DY[d] * N;
    }

    // ---- the bots ----
    boolean think() {
        if (job == J_BID) {
            for (; jat < 2; jat++) {
                if (bot[jat] < 0 || in[jat]) continue;
                botBid(jat);
                in[jat++] = true;
                return false;
            }
            hide();
            return true;
        }
        if (jat < NN) {
            for (int end = Math.min(NN, jat + SLICE); jat < end; jat++)
                for (int s = 0; s < 2; s++) val[s][jat] = cell[jat] == 0 ? value(s, jat) : 0;
            return false;
        }
        // One row of first points a call: every three free points in a row from there, along the four lines.
        int y = jat++ - NN, s = picker, lvl = bot[s];
        for (int x = 0; x < N; x++) {
            for (int d = 0; d < 4; d++) {
                int a = y * N + x, st = step(d), ey = y + 2 * DY[d];
                if (x + 2 * DX[d] >= N || ey < 0 || ey >= N || cell[a] != 0 || cell[a + st] != 0 || cell[a + 2 * st] != 0) continue;
                nleg++;
                if (first < 0) first = a * 4 + d;
                // A person's marker goes to the three points nearest where it was; a bot takes the best rated.
                int v = lvl < 0 ? -2 * (Math.abs(x + DX[d] - cx) + Math.abs(y + DY[d] - cy)) - (d == cd ? 0 : 1) : rate(s, lvl, a, st);
                if (best < 0 || v > bestV) {
                    best = a * 4 + d;
                    bestV = v;
                }
            }
        }
        if (y < N - 1) return false;
        if (nleg == 0) {
            winner = 2;
            end();
            return true;
        }
        int a = best / 4, d = best % 4;
        if (lvl < 0) {
            cx = a % N + DX[d];
            cy = a / N + DY[d];
            cd = d;
            clock(PICK_T);
            return true;
        }
        busy = false;
        choose(s, a, a + step(d), a + 2 * step(d));
        return !busy; // bots on both sides: their bids are the next job
    }

    /** How much seat s (a bot at lvl) would like to name the three points from a along st. */
    private int rate(int s, int lvl, int a, int st) {
        int v = rnd.nextInt(lvl == EASY ? 40 : 4);
        for (int i = 0; i < 3; i++) {
            int mine = val[s][a + i * st], theirs = val[1 - s][a + i * st];
            if (lvl == EASY) {
                v += Math.min(mine, 20);
                continue;
            }
            // Never offer the other side its fifth stone. Its own fifth: 어려움 only when the other side may be unable to outbid it.
            if (theirs >= WIN) v -= 100000;
            else v -= theirs / 2;
            if (mine >= WIN) v += lvl == NORMAL || pts[s] > ohi[s] ? 50000 : pts[s] > olo[s] ? 2000 : -5000;
            else v += mine;
        }
        return v;
    }

    /** What a stone of seat s on the free point p is worth: per line through p the row it makes, 1000 for a row of five. */
    int value(int s, int p) {
        int x = p % N, y = p / N, me = s + 1, v = 1 + (6 - Math.max(Math.abs(x - 6), Math.abs(y - 6))) / 2;
        for (int d = 0; d < 4; d++) {
            int a = run(x, y, DX[d], DY[d], me), b = run(x, y, -DX[d], -DY[d], me);
            if (a + b + 1 == 5) return WIN;
            if (a + b + 1 > 5) continue;
            int open = (at(x + (a + 1) * DX[d], y + (a + 1) * DY[d]) == 0 ? 1 : 0) + (at(x - (b + 1) * DX[d], y - (b + 1) * DY[d]) == 0 ? 1 : 0);
            v += LINE[a + b + 1] * open;
        }
        return v;
    }

    /** What the round's point i is worth to seat s; 어려움 adds half of what it is worth with the other two points too. */
    private int worth(int s, int i, int lvl) {
        int v = value(s, tri[i]);
        if (lvl < HARD || v >= WIN) return v;
        int j = tri[(i + 1) % 3], k = tri[(i + 2) % 3];
        cell[j] = cell[k] = (byte) (1 + s);
        int u = value(s, tri[i]);
        cell[j] = cell[k] = 0;
        return v + Math.min(u, 4 * LINE[4]) / 2;
    }

    private void botBid(int s) {
        int lvl = bot[s], have = pts[s], sum = 0, top = 0, spend, used = 0;
        int[] b = bid[s];
        b[0] = b[1] = b[2] = 1;
        if (lvl == EASY) {
            for (int k = rnd.nextInt(have - 2); k > 0; k--) b[rnd.nextInt(3)]++;
            return;
        }
        for (int i = 0; i < 3; i++) {
            wv[i] = worth(s, i, lvl) + worth(1 - s, i, lvl); // taking a point also keeps it from the other side
            sum += wv[i];
            if (wv[i] > wv[top]) top = i;
        }
        if (lvl == NORMAL) spend = wv[top] >= LINE[4] ? have : 3 + (have - 3) * 2 / 3;
        else spend = wv[top] >= WIN ? have : wv[top] >= LINE[4] ? 3 + (have - 3) * 3 / 4 : 3 + (have - 3) / 2;
        for (int i = 0; i < 3; i++) {
            int add = (spend - 3) * wv[i] / sum;
            b[i] += add;
            used += add;
        }
        b[top] += spend - 3 - used;
        if (lvl == HARD) {
            // More than surely takes a point is wasted: the other side bids at least 1 on each of the other two.
            int sure = Math.max(1, ohi[s] - 2 + (s == picker ? 1 : 0));
            for (int i = 0; i < 3; i++) if (b[i] > sure) b[i] = sure;
        }
    }

    // ---- result ----
    String round() {
        return busy ? null : round + "라운드"; // while a bot thinks the hub writes 생각 중 there
    }

    int place(int seat) {
        return winner == 1 - seat ? 2 : 1;
    }

    String note(int seat) {
        return fives[seat] > 0 ? "5목 " + fives[seat] + "줄" : "돌 " + stones[seat] + "개";
    }

    /** The quicker the win, the better: 100 less the round it was won in, 0 without a win. */
    int score() {
        return winner == 0 ? 100 - round : 0;
    }

    String scoreText(int v) {
        return v > 0 ? (100 - v) + "라운드 만에 승리" : "아직 못 이겼어요";
    }

    // ---- painting ----
    private static void disc(Graphics g, int x, int y, int r, int color) {
        g.setColor(color);
        g.fillArc(x - r, y - r, 2 * r + 1, 2 * r + 1, 0, 360);
    }

    private int ink(int seat) {
        return seat == black ? DARK : Ui.PAPER;
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int me = 0, op = 1, y = top + 2, mid = y + lineH / 2;
        int bx = (w - 12 * STEP) / 2, by = y + lineH + 12;
        boolean bidding = phase == P_BID || phase == P_HIDE;
        // Who plays which stones, and the person's points. The other side's stay hidden until the end.
        face(g, me, 14, mid, 6);
        disc(g, 29, mid, 5, Ui.SUB);
        disc(g, 29, mid, 4, ink(me));
        face(g, op, w - 15, mid, 6);
        disc(g, w - 30, mid, 5, Ui.SUB);
        disc(g, w - 30, mid, 4, ink(op));
        g.setColor(Ui.TEXT);
        g.drawString(bidding ? "나 " + (pts[me] - bid[me][0] - bid[me][1] - bid[me][2]) + "/" + pts[me] + "점" : "나 " + pts[me] + "점", 38, y, TL);
        g.drawString(seat(op) + (phase == P_END ? " " + pts[op] + "점" : " ?점"), w - 39, y, TR);

        g.setColor(BOARD);
        g.fillRoundRect(bx - 9, by - 9, 12 * STEP + 19, 12 * STEP + 19, 8, 8);
        g.setColor(GRID);
        for (int i = 0; i < N; i++) {
            g.drawLine(bx + i * STEP, by, bx + i * STEP, by + 12 * STEP);
            g.drawLine(bx, by + i * STEP, bx + 12 * STEP, by + i * STEP);
        }
        g.fillRect(bx + 6 * STEP - 1, by + 6 * STEP - 1, 3, 3);
        for (int p = 0; p < NN; p++) if (cell[p] != 0) disc(g, bx + p % N * STEP, by + p / N * STEP, 7, ink(cell[p] - 1));

        String s = null;
        int color = Ui.SUB;
        if (phase == P_PICK) {
            if (busy) {
                if (picker != me) s = who(picker) + " 세 점을 골라요";
            } else if (bot[me] < 0 && picker == me) {
                int st = step(cd), m = cy * N + cx;
                g.setColor(triple(m - st, m, m + st) ? Ui.ACCENT : BAD);
                for (int i = -1; i <= 1; i++) frame(g, bx + (cx + i * DX[cd]) * STEP - 8, by + (cy + i * DY[cd]) * STEP - 8, 17, 17, 2);
                s = why > 0 ? "빈 점 셋을 한 줄로 골라요" : "2 4 6 8 옮기고 * 돌려요, 5 확정";
                if (why > 0) color = BAD;
            }
        } else if (bidding) {
            // The three points: the person's own bids while bidding, covered once both are in.
            for (int i = 0; i < 3; i++) {
                int px = bx + tri[i] % N * STEP, py = by + tri[i] / N * STEP;
                boolean on = phase == P_BID && !in[me] && i == cur;
                disc(g, px, py, 8, on ? Ui.ACCENT : Ui.SUB);
                if (phase == P_BID) disc(g, px, py, on ? 6 : 7, Ui.PAPER);
                g.setColor(Ui.INK);
                g.drawString(phase == P_BID ? "" + bid[me][i] : "?", px, py - lineH / 2, TC);
            }
            s = phase == P_HIDE ? "둘 다 걸었어요" : in[me] ? who(op) + " 걸고 있어요" : "4 6 점 바꾸고 2 8 점수, 5 확정";
        } else if (phase == P_SHOW) {
            int mine = 0;
            g.setColor(Ui.ACCENT);
            for (int i = 0; i < 3; i++) {
                frame(g, bx + tri[i] % N * STEP - 9, by + tri[i] / N * STEP - 9, 19, 19, 2);
                if (took[i] == me) mine++;
            }
            s = mine == 3 ? "내가 셋 다 놓았어요" : mine == 0 ? who(op) + " 셋 다 놓았어요" : "내가 " + mine + "개, " + who(op) + " " + (3 - mine) + "개 놓았어요";
            color = mine >= 2 ? GOOD : Ui.TEXT;
        }
        if (winner >= 0) { // the row (or rows) of five, from the moment the stones are shown
            for (int k = 0; k < nfive; k++) {
                int p = fiveAt[k] / 4, d = fiveAt[k] % 4;
                for (int i = 0; i < 5; i++) disc(g, bx + (p % N + i * DX[d]) * STEP, by + (p / N + i * DY[d]) * STEP, 3, GOOD);
            }
            s = winner == 2 ? "놓을 자리가 없어 비겼어요" : who(winner) + " 5목을 만들었어요";
            color = winner == me ? GOOD : Ui.TEXT;
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "라운드마다 빈 점 셋을 두고", "점수를 몰래 걸어요", "더 많이 건 쪽 돌이 놓여요", "돌 다섯을 한 줄로 이으면", "이겨요"},
            {"세 점 고르기", "한 사람이 한 줄로 붙은", "빈 점 셋을 골라요", "가로, 세로, 대각선 모두 돼요", "첫 라운드는 흑이 고르고", "그다음부터 번갈아 골라요"},
            {"점수 걸기", "라운드마다 10점을 받아요", "점마다 1점부터 걸 수 있어요", "건 점수는 져도 사라져요", "같게 걸면 고르지 않은 쪽", "돌이 놓여요", "서로 건 점수는 안 보여요"},
            {"남은 점수", "걸지 않은 점수의 반은", "다음 라운드로 넘어가요", "반으로 안 나뉘면 버려요", "아껴 두면 중요한 점에", "더 많이 걸 수 있어요"},
            {"이기는 법", "딱 다섯이어야 해요", "여섯부터는 5목이 아니에요", "둘 다 다섯을 만들면", "줄이 많은 쪽이 이겨요", "줄 수도 같으면", "고르지 않은 쪽이 이겨요"},
            {"키와 시간", "2 4 6 8 로 옮기고", "* 로 방향을 돌려요", "걸 때는 4 6 으로 점을 바꾸고", "2 8 로 점수를 바꿔요", "5 나 # 으로 정해요", "30초 안에 못 고르면 왼쪽 위", "못 걸면 1점씩 걸려요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 4) return 0;
        for (int i = 0; i < 5; i++) disc(g, cx - 30 + i * 15, y + 9, 6, DARK);
        for (int i = 0; i < 6; i++) disc(g, cx - 38 + i * 15, y + 31, 6, DARK);
        g.setColor(GOOD);
        frame(g, cx - 40, y, 81, 19, 2);
        g.setColor(BAD);
        frame(g, cx - 48, y + 22, 96, 19, 2);
        return 42;
    }
}
