/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 모양 경매 빙고 (G07), the person and seven bots. Everyone has a 3x3 board of three stars,
 * three circles and three triangles (each laid out differently, all open) and ten coins:
 * 1 1 1 2 2 2 3 3 5 10. Seven rounds:
 *   1. everyone names a shape, all at once and in the open;
 *   2. everyone bids one or more coins for the shape they named, in secret. Coins bid are gone,
 *      won or lost;
 *   3. per shape the highest bid wins as many of that shape as seats named it. Equal highest
 *      bids share them evenly; what does not divide is thrown away.
 * Who won is not told: only the winning bid of each shape, and not the round's highest one.
 * A seat that starts a round without a coin is out (the earlier, the lower). At the end the
 * shapes won go on cells of their own shape, placed for the most lines (rows, columns,
 * diagonals); then the most cells filled, then the most coin value left.
 *
 * The bots name the shape that would add most to their board. 쉬움 names and bids at random
 * (a coin or two). 보통 keeps a coin for every round to come and bids a share of the rest for
 * each shape it still needs; alone on a shape it pays the smallest coin, and in the last round
 * everything. 어려움 does the same, but sizes the bid by what the win is worth (more for one
 * that completes a line, far less for one that fills a cell or two) and breaks a tie between
 * shapes towards the one fewer seats named last round. (Going just over the prices seen, or
 * staying out of crowded shapes, was tried: four such bots lost to four 보통. The numbers:
 * ../../test/ShapeAuctionCheck.)
 */

import javax.microedition.lcdui.Graphics;

final class ShapeAuction extends Game {
    static final int P = 8, ROUNDS = 7, CELLS = 9;
    static final int[] COIN = {1, 1, 1, 2, 2, 2, 3, 3, 5, 10};
    static final int[][] LINES = {{0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}};
    static final String[] SHAPE = {"별", "동그라미", "세모"};
    static final int[] RGB = {0xF2B84B, 0x4A90E2, 0x4CC38A};
    static final int P_NAME = 0, P_NAMED = 1, P_BID = 2, P_OPEN = 3, P_FINAL = 4, P_END = 5;
    static final int NAME_T = 100, BID_T = 150, NAMED_T = 16, OPEN_T = 8, REST_T = 25, FINAL_T = 45;

    /** Per seat: the shape on each cell, the shapes won, the coins left (a bit per coin of COIN), the round it went out in (0 = in). */
    final int[][] board = new int[P][CELLS], have = new int[P][3];
    final int[] coins = new int[P], out = new int[P];
    /** This round, per seat: the shape named (-1 = not yet), the coins bid (0 = not yet), the shapes it won. */
    final int[] name = new int[P], bid = new int[P], gain = new int[P];
    /** Per round and shape: how many named it and the winning bid; per round the shapes whose price is kept back (bits). */
    final int[][] named = new int[ROUNDS][3], price = new int[ROUNDS][3];
    final int[] hidden = new int[ROUNDS];
    /** At the end, per seat: lines made, cells filled, and which cells (bits). */
    final int[] lines = new int[P], filled = new int[P], cells = new int[P];
    int round, phase, wait, shown;
    /** The person's cursors (shape, coin), the coins picked, and whose board is on screen. */
    int cur, cc, pick, view;
    private int jobSeat;
    private String hint;

    int id() {
        return 7;
    }

    String name() {
        return "모양 경매 빙고";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        shape(g, 0, cx - 5, cy - 4, 5);
        shape(g, 1, cx + 5, cy - 3, 4);
        shape(g, 2, cx, cy + 5, 5);
    }

    void begin() {
        for (int s = 0; s < P; s++) {
            for (int i = 0; i < CELLS; i++) board[s][i] = i / 3;
            for (int i = CELLS - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = board[s][i];
                board[s][i] = board[s][j];
                board[s][j] = t;
            }
            have[s][0] = have[s][1] = have[s][2] = 0;
            coins[s] = (1 << COIN.length) - 1;
            out[s] = lines[s] = filled[s] = cells[s] = 0;
        }
        for (int r = 0; r < ROUNDS; r++) hidden[r] = named[r][0] = named[r][1] = named[r][2] = price[r][0] = price[r][1] = price[r][2] = 0;
        round = view = 0;
        startRound();
    }

    static int worth(int mask) {
        int v = 0;
        for (int i = 0; i < COIN.length; i++) if ((mask >> i & 1) != 0) v += COIN[i];
        return v;
    }

    private static int count(int mask) {
        int n = 0;
        for (; mask != 0; mask &= mask - 1) n++;
        return n;
    }

    /**
     * The best a board can do with {@code have} shapes: lines * 16 + cells filled. A shape only
     * goes on a cell of its own, so with one or two of a shape there are three ways to place
     * them, and at most 27 ways in all. {@code fill}, if given, gets the cells of the best way.
     */
    static int best(int[] board, int[] have, int[] fill) {
        int[][] at = new int[3][3];
        int[] k = new int[3];
        for (int i = 0; i < CELLS; i++) at[board[i]][k[board[i]]++] = i;
        int best = -1;
        int[] o = new int[3], ways = new int[3];
        for (int x = 0; x < 3; x++) ways[x] = have[x] == 1 || have[x] == 2 ? 3 : 1;
        for (o[0] = 0; o[0] < ways[0]; o[0]++) {
            for (o[1] = 0; o[1] < ways[1]; o[1]++) {
                for (o[2] = 0; o[2] < ways[2]; o[2]++) {
                    int mask = 0;
                    for (int x = 0; x < 3; x++) {
                        int n = Math.min(have[x], 3);
                        // one: the cell o[x]; two: all but it; none or three: every way is the same
                        for (int i = 0; i < 3; i++) if (n == 3 || n == 1 && i == o[x] || n == 2 && i != o[x]) mask |= 1 << at[x][i];
                    }
                    int v = count(mask);
                    for (int l = 0; l < LINES.length; l++)
                        if ((mask >> LINES[l][0] & mask >> LINES[l][1] & mask >> LINES[l][2] & 1) != 0) v += 16;
                    if (v > best) {
                        best = v;
                        if (fill != null) fill[0] = mask;
                    }
                }
            }
        }
        return best;
    }

    /** What {@code add} more of shape x would add to seat s's board, in best()'s units. */
    private int gainOf(int s, int x, int add) {
        int[] h = {have[s][0], have[s][1], have[s][2]};
        int before = best(board[s], h, null);
        h[x] += add;
        return best(board[s], h, null) - before;
    }

    private boolean playing(int s) {
        return out[s] == 0;
    }

    private void startRound() {
        for (int s = 0; s < P; s++) {
            name[s] = -1;
            bid[s] = gain[s] = 0;
            if (out[s] == 0 && coins[s] == 0) out[s] = round + 1; // no coin to start the round with
        }
        phase = P_NAME;
        hint = null;
        jobSeat = 0;
        busy = true;
        if (bot[0] < 0 && playing(0)) clock(NAME_T);
    }

    /** Seat s names a shape; when the last seat has, they all show. */
    boolean name(int s, int x) {
        if (phase != P_NAME || !playing(s) || name[s] >= 0 || x < 0 || x > 2) return false;
        name[s] = x;
        for (int i = 0; i < P; i++) if (playing(i) && name[i] < 0) return true;
        for (int i = 0; i < P; i++) if (playing(i)) named[round][name[i]]++;
        phase = P_NAMED;
        wait = NAMED_T;
        time = full = 0;
        sound(Sound.TOGGLE);
        return true;
    }

    private void startBid() {
        phase = P_BID;
        jobSeat = 0;
        busy = true;
        if (bot[0] < 0 && playing(0)) {
            clock(BID_T);
            pick = 0;
            for (cc = 0; (coins[0] >> cc & 1) == 0; cc++) {}
        }
    }

    /** Seat s bids the coins of {@code mask} for the shape it named; when the last seat has, the round is settled. */
    boolean bid(int s, int mask) {
        if (phase != P_BID || !playing(s) || bid[s] != 0 || mask == 0 || (mask & ~coins[s]) != 0) return false;
        bid[s] = mask;
        for (int i = 0; i < P; i++) if (playing(i) && bid[i] == 0) return true;
        settle();
        return true;
    }

    private void settle() {
        int most = 0;
        for (int x = 0; x < 3; x++) {
            int top = 0, k = 0;
            for (int s = 0; s < P; s++) if (playing(s) && name[s] == x) top = Math.max(top, worth(bid[s]));
            for (int s = 0; s < P; s++) if (playing(s) && name[s] == x && worth(bid[s]) == top) k++;
            // The winner takes as many as seats named the shape; equal winners share, and the rest is thrown away.
            for (int s = 0; s < P; s++)
                if (playing(s) && name[s] == x && worth(bid[s]) == top) have[s][x] += gain[s] = named[round][x] / k;
            price[round][x] = top;
            most = Math.max(most, top);
        }
        for (int x = 0; x < 3; x++) if (price[round][x] == most) hidden[round] |= 1 << x;
        for (int s = 0; s < P; s++) coins[s] &= ~bid[s];
        phase = P_OPEN;
        shown = 0;
        wait = OPEN_T;
        time = full = 0;
    }

    /** A round's winning bid for a shape as the table shows it: -1 while the round's highest is kept back, 0 if nobody named the shape. */
    int seen(int r, int x) {
        return (hidden[r] >> x & 1) != 0 && phase != P_FINAL && phase != P_END ? -1 : price[r][x];
    }

    /** The end: every board is filled as well as it can be (a job, a seat a slice), and shows for a moment. */
    private void finish() {
        phase = P_FINAL;
        wait = FINAL_T;
        view = 0;
        jobSeat = 0;
        busy = true;
        sound(Sound.BIG);
    }

    void key(int code, int act) {
        boolean bidding = phase == P_BID && bot[0] < 0 && playing(0) && bid[0] == 0;
        if (code == '#' || act == SOFT && !bidding) {
            view = (view + 1) % P;
            return;
        }
        if (view != 0) {
            view = 0;
            return;
        }
        hint = null;
        if (bot[0] >= 0 || !playing(0)) return;
        if (phase == P_NAME && name[0] < 0) {
            if (act == LEFT || act == RIGHT) cur = (cur + (act == LEFT ? 2 : 1)) % 3;
            else if (act == FIRE) name(0, cur);
        } else if (bidding) {
            if (act == LEFT || act == RIGHT) {
                do cc = (cc + (act == LEFT ? COIN.length - 1 : 1)) % COIN.length; while ((coins[0] >> cc & 1) == 0);
            } else if (act == FIRE) {
                pick ^= 1 << cc;
            } else if (act == SOFT) {
                if (pick == 0) hint = "동전을 하나 이상 넣어요";
                else bid(0, pick);
            }
        }
    }

    void tick() {
        if (phase == P_NAME) {
            if (timeUp()) name(0, cur);
        } else if (phase == P_BID) {
            // Out of time: what is picked goes in; nothing picked, the smallest coin.
            if (timeUp()) bid(0, pick != 0 ? pick : coins[0] & -coins[0]);
        } else if (--wait > 0) {
            return;
        } else if (phase == P_NAMED) {
            startBid();
        } else if (phase == P_OPEN) {
            if (shown < 3) {
                wait = ++shown == 3 ? REST_T : OPEN_T;
                sound(Sound.MOVE);
            } else if (++round == ROUNDS) {
                finish();
            } else {
                startRound();
            }
        } else if (phase == P_FINAL) {
            phase = P_END;
            over = true;
        }
    }

    // ---- the bots ----
    /**
     * Coins of seat s for about {@code target}, leaving at least {@code keep} coins: from the
     * biggest down, each coin that still fits within the target. Never nothing: at least the
     * smallest coin.
     */
    private int coinsFor(int s, int target, int keep) {
        int mask = 0, sum = 0, left = count(coins[s]);
        for (int i = COIN.length - 1; i >= 0 && left - 1 >= keep; i--) {
            if ((coins[s] >> i & 1) == 0 || sum + COIN[i] > target) continue;
            mask |= 1 << i;
            sum += COIN[i];
            left--;
        }
        return mask != 0 ? mask : coins[s] & -coins[s];
    }

    boolean think() {
        if (phase == P_FINAL) {
            int[] fill = new int[1];
            int v = best(board[jobSeat], have[jobSeat], fill);
            lines[jobSeat] = v / 16;
            filled[jobSeat] = v % 16;
            cells[jobSeat] = fill[0];
            return ++jobSeat == P;
        }
        if (jobSeat == 0 && phase == P_NAME && bot[0] < 0 && playing(0)) {
            // The person's cursor starts on the shape that would add most.
            cur = 0;
            for (int x = 1; x < 3; x++) if (gainOf(0, x, 3) > gainOf(0, cur, 3)) cur = x;
            jobSeat = 1;
            return false;
        }
        while (jobSeat < P && (bot[jobSeat] < 0 || !playing(jobSeat))) jobSeat++;
        if (jobSeat == P) return true;
        int s = jobSeat++, lvl = bot[s];
        if (phase == P_NAME) {
            if (lvl == EASY) {
                name(s, rnd.nextInt(3));
                return false;
            }
            // The shape that adds most; 어려움 breaks the tie towards the shape fewer seats went for last round, the others by chance.
            int x = -1, bestGain = 0, bestTie = 0;
            for (int i = 0; i < 3; i++) {
                int g = gainOf(s, i, 3), tie = lvl == HARD && round > 0 ? P - named[round - 1][i] : rnd.nextInt(100);
                if (x < 0 || g > bestGain || g == bestGain && tie > bestTie) {
                    x = i;
                    bestGain = g;
                    bestTie = tie;
                }
            }
            name(s, x);
            return false;
        }
        int x = name[s], left = ROUNDS - 1 - round, small = coins[s] & -coins[s], all = worth(coins[s]);
        if (lvl == EASY) {
            int k = rnd.nextInt(count(coins[s])), m = coins[s];
            while (k-- > 0) m &= m - 1;
            m &= -m;
            bid(s, count(coins[s]) - 2 >= left && rnd.nextInt(3) == 0 ? m | small : m);
            return false;
        }
        int need = 0;
        for (int i = 0; i < 3; i++) if (gainOf(s, i, 3) > 0) need++;
        if (named[round][x] == 1 || gainOf(s, x, named[round][x]) == 0) {
            bid(s, small); // alone on the shape, or nothing to gain: the least it can
        } else if (left == 0) {
            bid(s, coins[s]); // the last round: a coin kept is only a tie-break
        } else {
            // A share of what it has for each shape it still needs. 어려움 sizes it by what the win is worth:
            // more for a win that completes a line, far less for one that only fills a cell or two.
            int share = all * (50 + rnd.nextInt(50)) / 100 / Math.min(need, left + 1), gain = gainOf(s, x, named[round][x]);
            if (lvl == HARD) share = share * (gain >= 16 ? 125 : gain < 3 ? 40 : 100) / 100;
            bid(s, coinsFor(s, share, left));
        }
        return false;
    }

    // ---- result ----
    String round() {
        return Math.min(round + 1, ROUNDS) + "/" + ROUNDS;
    }

    String soft() {
        return phase == P_BID && bot[0] < 0 && playing(0) && bid[0] == 0 && view == 0 ? "제출" : "남의 판";
    }

    /** Lines, then cells, then coin value left; a seat that went out is under every seat that did not, the earlier the lower. */
    private int rank(int s) {
        return out[s] != 0 ? out[s] - 100 : lines[s] * 10000 + filled[s] * 100 + worth(coins[s]);
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (rank(s) > rank(seat)) p++;
        return p;
    }

    String note(int seat) {
        return out[seat] != 0 ? "탈락" : lines[seat] + "줄 " + filled[seat] + "칸";
    }

    int score() {
        return out[0] != 0 ? 0 : lines[0] * 10 + filled[0];
    }

    String scoreText(int v) {
        return v / 10 + "줄 " + v % 10 + "칸";
    }

    // ---- painting ----
    /** Shape x within radius r: a six-pointed star, a disc, a triangle. */
    static void shape(Graphics g, int x, int cx, int cy, int r) {
        g.setColor(RGB[x]);
        if (x == 1) {
            g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        } else if (x == 2) {
            g.fillTriangle(cx, cy - r, cx - r, cy + r, cx + r, cy + r);
        } else {
            int half = r * 7 / 8;
            g.fillTriangle(cx, cy - r, cx - half, cy + r / 2, cx + half, cy + r / 2);
            g.fillTriangle(cx, cy + r, cx - half, cy - r / 2, cx + half, cy - r / 2);
        }
    }

    /** Seat s's board with its top left at (x, y), cells of {@code c} pixels; at the end the filled cells and the lines show. */
    private void board(Graphics g, int s, int x, int y, int c) {
        boolean end = phase >= P_FINAL;
        for (int i = 0; i < CELLS; i++) {
            int cx = x + i % 3 * (c + 2), cy = y + i / 3 * (c + 2);
            boolean on = end && (cells[s] >> i & 1) != 0;
            g.setColor(on ? Arcade.TEXT : Arcade.SURFACE2);
            g.fillRoundRect(cx - 1, cy - 1, c + 2, c + 2, 8, 8);
            g.setColor(end && !on ? Arcade.SURFACE : Arcade.WHITE);
            g.fillRoundRect(cx + (on ? 1 : 0), cy + (on ? 1 : 0), c - (on ? 2 : 0), c - (on ? 2 : 0), 6, 6);
            shape(g, board[s][i], cx + c / 2, cy + c / 2, end && !on ? c / 6 : c / 3);
        }
        if (!end) return;
        g.setColor(BAD);
        for (int l = 0; l < LINES.length; l++) {
            int a = LINES[l][0], b = LINES[l][2];
            if ((cells[s] >> a & cells[s] >> LINES[l][1] & cells[s] >> b & 1) == 0) continue;
            int x1 = x + a % 3 * (c + 2) + c / 2, y1 = y + a / 3 * (c + 2) + c / 2, x2 = x + b % 3 * (c + 2) + c / 2, y2 = y + b / 3 * (c + 2) + c / 2;
            g.drawLine(x1, y1, x2, y2);
            g.drawLine(x1 + (y1 == y2 ? 0 : 1), y1 + (y1 == y2 ? 1 : 0), x2 + (y1 == y2 ? 0 : 1), y2 + (y1 == y2 ? 1 : 0));
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, live = me && playing(0);
        if (view != 0) {
            // Another seat's board: the layout is open, what it has won is not until the end.
            face(g, view, 26, top + 16, 9);
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, seat(view), 42, top + 9, TL);
            g.setColor(Arcade.SUB);
            g.drawString(out[view] != 0 ? "탈락" : phase >= P_FINAL ? note(view) : "얻은 모양은 끝에 열려요", w - 10, top + 9, TR);
            board(g, view, 48, top + 38, 46);
            status(g, "# 다음 사람, 다른 키는 내 판", w, bottom, Arcade.SUB);
            return;
        }
        board(g, 0, 8, top + 4, 27);
        // The price table: a row a round, a column a shape.
        int tx = 112, ty = top + 2;
        for (int x = 0; x < 3; x++) shape(g, x, tx + 30 + x * 36, ty + 6, 5);
        for (int r = 0; r < ROUNDS; r++) {
            int y = ty + 14 + r * (lineH - 2);
            if (r == round && phase < P_FINAL) {
                g.setColor(Arcade.SURFACE2);
                g.fillRoundRect(tx - 6, y, w - tx + 2, lineH - 2, 8, 8);
            }
            g.setColor(Arcade.SUB);
            g.drawString("" + (r + 1), tx, y - 1, TL);
            if (r > round || r == round && phase < P_OPEN) continue;
            for (int x = 0; x < 3; x++) {
                if (r == round && phase == P_OPEN && x >= shown) continue;
                int v = seen(r, x);
                g.setColor(v < 0 ? Arcade.ACCENT : Arcade.TEXT);
                g.drawString(v < 0 ? "?" : v == 0 ? "." : "" + v, tx + 30 + x * 36, y - 1, TC);
            }
        }
        int y = top + 104;
        g.setColor(Arcade.SUB);
        g.drawString("얻은 모양", 8, y, TL);
        for (int x = 0; x < 3; x++) {
            shape(g, x, 78 + x * 36, y + 7, 5);
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, "" + have[0][x], 87 + x * 36, y, TL);
        }
        g.setColor(Arcade.SUB);
        g.drawString("동전 " + worth(coins[0]), w - 8, y, TR);
        // Everyone's name for the round: shut until all have named.
        y += lineH + 12;
        for (int s = 0; s < P; s++) {
            int x = 17 + s * 29;
            face(g, s, x, y, 7);
            if (!playing(s)) {
                g.setColor(BAD);
                g.drawLine(x - 8, y - 8, x + 8, y + 8);
                g.drawLine(x - 8, y + 8, x + 8, y - 8);
            } else if (phase >= P_FINAL) {
                g.setColor(lines[s] > 0 ? Arcade.TEXT : Arcade.SUB);
                g.drawString(lines[s] + "줄", x, y + 11, TC);
            } else if (name[s] >= 0 && (phase > P_NAME || s == 0 && me)) {
                shape(g, name[s], x, y + 18, 5);
                if (phase == P_BID && bid[s] != 0) {
                    g.setColor(Arcade.TEXT);
                    g.fillRect(x - 5, y + 27, 11, 2);
                }
            } else {
                g.setColor(name[s] >= 0 ? Arcade.TEXT : 0xC9CED6);
                g.drawString("?", x, y + 11, TC);
            }
        }
        y += 40;
        String s = hint;
        int color = BAD;
        if (phase == P_OPEN) {
            // What the round gave: per shape how many named it and what it went for.
            for (int x = 0; x < 3; x++) {
                Arcade.card(g, 6 + x * 78, y - 4, 72, 2 * lineH + 6, 10);
                shape(g, x, 20 + x * 78, y + 5, 6);
                g.setColor(Arcade.SUB);
                g.drawString(named[round][x] + "명", 70 + x * 78, y - 2, TR);
                if (phase != P_OPEN || x >= shown) continue;
                int v = seen(round, x);
                g.setColor(v < 0 ? Arcade.ACCENT : Arcade.TEXT);
                Arcade.bold(g, v < 0 ? "낙찰 ?" : v == 0 ? "없음" : "낙찰 " + v, 42 + x * 78, y + lineH, TC);
            }
        } else if (phase < P_FINAL && live) {
            for (int i = 0; i < COIN.length; i++) {
                int x = 16 + i * 23, cy = y + 10 - ((pick >> i & 1) != 0 && phase == P_BID ? 6 : 0);
                boolean has = (coins[0] >> i & 1) != 0;
                g.setColor(has ? 0xC98A1A : Arcade.SURFACE2);
                g.fillArc(x - 10, cy - 10, 21, 21, 0, 360);
                g.setColor(has ? 0xF6D271 : Arcade.SURFACE);
                g.fillArc(x - 8, cy - 8, 17, 17, 0, 360);
                g.setColor(has ? Arcade.TEXT : 0xC9CED6);
                g.drawString("" + COIN[i], x, cy - lineH / 2, TC);
                if (phase == P_BID && bid[0] == 0 && i == cc) {
                    g.setColor(Arcade.ACCENT);
                    frame(g, x - 12, y - 8, 25, 32, 2);
                }
            }
        }
        if (s == null) {
            color = Arcade.SUB;
            if (phase >= P_FINAL) {
                s = !playing(0) && me ? "동전이 떨어져서 탈락했어요" : lines[0] + "줄, " + filled[0] + "칸을 채웠어요";
                color = Arcade.TEXT;
            } else if (!live) {
                s = me ? "동전이 떨어져서 구경해요" : null;
            } else if (phase == P_NAME) {
                s = name[0] < 0 ? "지명할 모양: 4 6 " + SHAPE[cur] + ", 5 정하기" : "모두 정할 때까지 기다려요";
                color = name[0] < 0 ? Arcade.ACCENT : Arcade.SUB;
            } else if (phase == P_NAMED) {
                s = "모두 지명했어요";
            } else if (phase == P_BID) {
                boolean few = count(coins[0] & ~pick) < ROUNDS - 1 - round;
                s = bid[0] != 0 ? "모두 넣을 때까지 기다려요" : few ? "이대로면 뒤 판에 낼 동전이 모자라요" : "4 6 동전, 5 넣고 빼기, 지금 " + worth(pick);
                color = bid[0] != 0 ? Arcade.SUB : few ? BAD : Arcade.ACCENT;
            } else if (shown == 3) {
                s = gain[0] > 0 ? SHAPE[name[0]] + " " + gain[0] + "개를 얻었어요" : "이번에는 못 얻었어요";
                color = gain[0] > 0 ? GOOD : Arcade.TEXT;
            } else {
                s = "낙찰가를 열어요";
            }
        }
        if (phase == P_NAME && live && name[0] < 0) {
            // The shape the cursor is on, next to the status line.
            shape(g, cur, w / 2, bottom - 2 * lineH - 14, 8);
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "내 판에 별, 동그라미, 세모가", "세 칸씩 있어요", "경매로 모양을 얻어서", "같은 모양 칸에 놓아요", "줄을 많이 만들면 이겨요"},
            {"지명과 입찰", "일곱 판을 해요", "먼저 모두 모양 하나를 지명해요", "그 모양에 동전을 몰래 걸어요", "건 동전은 이겨도 져도 없어져요", "동전은 1 셋, 2 셋, 3 둘,", "5 하나, 10 하나예요"},
            {"낙찰", "모양마다 가장 많이 건 사람이", "그 모양을 지명한 사람 수만큼", "모양을 얻어요", "같이 가장 많이 걸었으면 나눠요", "나누고 남는 것은 버려요"},
            {"보이는 것", "누가 이겼는지는 안 보여요", "모양마다 낙찰가만 보이고", "그 판에서 가장 높은 값은", "물음표로 가려요", "남의 판 모양 배치는 볼 수 있어요"},
            {"끝", "동전 없이 새 판을 맞으면", "탈락이에요", "끝나면 얻은 모양을 가장 좋게", "알아서 놓아 줘요", "줄 수, 채운 칸, 남은 동전", "순서로 겨뤄요"},
            {"키와 시간", "4 6 모양 고르기, 5 정하기", "4 6 동전, 5 넣고 빼기", "왼쪽 키로 제출해요", "# 은 남의 판 보기예요", "지명 10초, 입찰 15초예요", "넘기면 가장 작은 동전이 나가요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        int[] eg = {0, 1, 0, 2, 0, 1, 2, 2, 1};
        for (int i = 0; i < CELLS; i++) {
            int x = cx - 34 + i % 3 * 23, cy = y + i / 3 * 23;
            Arcade.card(g, x, cy, 21, 21, 6);
            shape(g, eg[i], x + 10, cy + 10, 6);
        }
        g.setColor(BAD);
        g.drawLine(cx - 24, y + 10, cx + 22, y + 56);
        g.drawLine(cx - 24, y + 11, cx + 22, y + 57);
        return 70;
    }
}
