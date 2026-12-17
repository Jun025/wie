/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 열 만들기 경매 (G47), the person and four bots. Everyone has ten value cubes, 1 ~ 10. Twenty-four lots come up one
 * after another, each one or two tiles (a number 1 ~ 9 or + - x ÷), and the whole list is on show before the first.
 * A lot is bid for in turn from its lead seat: put down a cube larger than the largest so far, or let it go by. When
 * the turn comes back round to the seat whose cube is the largest, the lot is that seat's. A cube that was put down
 * is gone whether it won or not. Putting down the SAME number as the largest is a clash: the lot and both cubes are
 * gone. A lot nobody bids for is thrown away.
 *
 * A seat's tiles are one row and all of them count: numbers and signs in turn, never two numbers side by side,
 * times and divided-by first (Formula.java). The first row that reads exactly 10 wins on the spot. After the last
 * lot the rows rank by how near 10 they are, and a row that is not a sum is last.
 *
 * Decided here, where 세부기획 문서의 G47 절 leaves it open: a seat holds seven tiles at the most and cannot bid for a
 * lot that would not fit (it can still clash); passing does not shut a seat out of the lot; the lead moves one seat
 * a lot; the person lays its own row out after winning a lot (20 s) and wins if it reads 10 when that ends, while a
 * bot's row is always its best one. The list is made from the seed with two sums of 10 planted in it (three tiles
 * in two lots, five tiles in three), so there are always at least two ways to 10.
 *
 * Nothing is hidden in this game: tiles, cubes and the list are all public, and that is all a bot reads. Its sums
 * are a job (think()): for every seat the best row of its tiles with the lot, one order of the numbers a slice.
 * 쉬움 bids its smallest cube that is enough one time in four. 보통 bids by the step towards 10 the lot is for it,
 * a small cube at a time. 어려움 also counts a lot that makes 10 with one of the next three, opens with a cube
 * that is worth the lot instead of creeping up, and stops a seat about to make 10: with a larger cube, or with
 * the same one.
 */

import javax.microedition.lcdui.Graphics;

final class TenAuction extends Game {
    static final int P = 5, LOTS = 24, CUBES = 10, HOLD = 7;
    static final int ADD = Formula.ADD, SUB = Formula.SUB, MUL = Formula.MUL, DIV = Formula.DIV;
    static final int P_LIST = 0, P_DEAL = 1, P_BID = 2, P_SOLD = 3, P_FORM = 4, P_END = 5;
    static final int LIST_T = 80, BID_T = 150, BOT_T = 6, SOLD_T = 15, FORM_T = 200;
    /** How a lot ended. */
    static final int OPEN = 0, WON = 1, CLASH = 2, DROPPED = 3;
    static final int STRIP = 50, MINE = 64;
    private static final int[] FACT = {1, 1, 2, 6, 24};
    private static final int[][] SHORT = {{1, ADD, 9}, {2, ADD, 8}, {3, ADD, 7}, {4, ADD, 6}, {5, ADD, 5}, {2, MUL, 5}, {5, MUL, 2}, {6, ADD, 4}, {7, ADD, 3}};

    /** The list: a lot is one tile or two (the second -1). */
    final int[][] lot = new int[LOTS][2];
    /** Per seat: its row of tiles as it lies and how many; the cubes it still has; what the row reads (vn / vd when valid). */
    final int[][] row = new int[P][HOLD];
    final int[] nt = new int[P];
    final boolean[][] cube = new boolean[P][CUBES + 1];
    final boolean[] valid = new boolean[P];
    final long[] vn = new long[P], vd = new long[P];
    /** Per seat, for the lot that is up: whether it fits, the best row with it (wantOk: it is a sum) and what that reads, whether one of the next three lots then makes 10. */
    final boolean[] fits = new boolean[P], wantOk = new boolean[P], reach = new boolean[P];
    final int[][] wantRow = new int[P][HOLD];
    final long[] wantN = new long[P], wantD = new long[P];
    int phase, at, first, turn, high, highSeat, passes, wait, end, ten;
    /** How many lots ended each way (WON, CLASH, DROPPED), for the checks. */
    final int[] ended = new int[4];
    /** The person's cursors: on its cubes, on its row, the tile picked up (-1 = none). What is up over the board: 1 the seats, 2 the list. */
    int cc, tc, held, look;
    String said;
    // ---- the search that is open: the tiles, split into numbers and signs, where it is, the best so far ----
    private final int[] sNum = new int[HOLD], sOp = new int[HOLD], sRow = new int[HOLD], pn = new int[4], po = new int[3], e = new int[HOLD];
    private int sK, sM, sAt, sEnd, jobSeat, jobPart;
    private boolean sOk, jobOpen;
    private long sBn, sBd;

    int id() {
        return 47;
    }

    int tags() {
        return tags(AUCTION, 0, BUNDLE2);
    }

    String name() {
        return "열 만들기 경매";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        box(g, 1, cx - 10, cy - 9, 9, 12);
        box(g, ADD, cx, cy - 9, 9, 12);
        g.setColor(tint());
        g.fillRoundRect(cx - 7, cy + 4, 14, 7, 4, 4);
        g.setColor(Ui.PAPER);
        g.fillRect(cx - 3, cy + 6, 2, 2);
        g.fillRect(cx + 1, cy + 6, 2, 2);
    }

    void begin() {
        for (int s = 0; s < P; s++) {
            nt[s] = 0;
            valid[s] = fits[s] = wantOk[s] = reach[s] = false;
            vn[s] = wantN[s] = 0;
            vd[s] = wantD[s] = 1;
            for (int c = 0; c <= CUBES; c++) cube[s][c] = c > 0;
            for (int i = 0; i < HOLD; i++) row[s][i] = wantRow[s][i] = 0;
        }
        for (int i = 0; i < 4; i++) ended[i] = 0;
        at = turn = high = passes = wait = end = cc = tc = look = sK = sM = sAt = sEnd = jobSeat = jobPart = 0;
        highSeat = ten = held = -1;
        sOk = jobOpen = false;
        sBn = sBd = 0;
        said = null;
        first = rnd.nextInt(1000) % P;
        deal();
        if (bot[0] < 0) {
            phase = P_LIST;
            wait = LIST_T;
        } else {
            startLot();
        }
    }

    // ---- the list ----
    private int tile() {
        int r = rnd.nextInt(100);
        return r < 55 ? 1 + rnd.nextInt(9) : r < 69 ? ADD : r < 80 ? SUB : r < 91 ? MUL : DIV;
    }

    private void put(int i, int a, int b) {
        lot[i][0] = a;
        lot[i][1] = b;
    }

    /** Twenty-four lots from the seed, two sums of 10 among them for certain: a short one in two lots and a longer one in three. */
    private void deal() {
        int n = 0;
        int[] s = SHORT[rnd.nextInt(1000) % SHORT.length], f = new int[5];
        put(n++, s[0], s[1]);
        put(n++, s[2], -1);
        for (int tries = 0;; tries++) {
            for (int i = 0; i < 5; i++) f[i] = i % 2 == 0 ? 1 + rnd.nextInt(9) : ADD + rnd.nextInt(4);
            if (Formula.value(f, 5) && Formula.num == 10 && Formula.den == 1) break;
            if (tries == 200) { // none found: 2 x 3 + 4
                f = new int[] {2, MUL, 3, ADD, 4};
                break;
            }
        }
        put(n++, f[0], f[1]);
        put(n++, f[2], f[3]);
        put(n++, f[4], -1);
        while (n < LOTS) {
            int a = tile();
            put(n++, a, rnd.nextInt(100) < 40 ? tile() : -1);
        }
        for (int i = LOTS - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), a = lot[i][0], b = lot[i][1];
            put(i, lot[j][0], lot[j][1]);
            put(j, a, b);
        }
    }

    int size(int i) {
        return lot[i][1] < 0 ? 1 : 2;
    }

    // ---- a row and what it reads ----
    /** Seat s's row as it lies: a sum or not, and its value. */
    void read(int s) {
        valid[s] = Formula.whole(row[s], nt[s]) && Formula.value(row[s], nt[s]);
        vn[s] = valid[s] ? Formula.num : 0;
        vd[s] = valid[s] ? Formula.den : 1;
    }

    boolean isTen(int s) {
        return valid[s] && vn[s] == 10 * vd[s];
    }

    /** How far n / d is from 10, times six and in whole numbers, 60 at the most: what a bot weighs a row by. */
    private static int far(long n, long d) {
        return (int) Math.min(60, 6 * Math.abs(n - 10 * d) / d);
    }

    /** What a hand is worth to a bot: 100 for a row that reads 10, less the further off; a hand that is no sum by how many tiles it is out of step. */
    private int worth(boolean ok, long n, long d, int numbers, int signs) {
        return ok ? 100 - far(n, d) : Math.max(0, 30 - 10 * Math.abs(numbers - signs - 1));
    }

    private int numbers(int s, boolean withLot) {
        int k = 0;
        for (int i = 0; i < nt[s]; i++) if (!Formula.sign(row[s][i])) k++;
        for (int i = 0; withLot && i < size(at); i++) if (!Formula.sign(lot[at][i])) k++;
        return k;
    }

    /** The step towards 10 that the lot that is up is for seat s, in worth(). */
    int gain(int s) {
        int k = numbers(s, false), k2 = numbers(s, true);
        return worth(wantOk[s], wantN[s], wantD[s], k2, nt[s] + size(at) - k2) - worth(valid[s], vn[s], vd[s], k, nt[s] - k);
    }

    // ---- the bots' sums: a job ----
    /** Opens the search for the best row of seat s's tiles with the lot that is up, and with lot {@code extra} too (-1 = not). */
    private void seek(int s, int extra) {
        sK = sM = sAt = sEnd = 0;
        sOk = false;
        int n = nt[s] + size(at) + (extra < 0 ? 0 : size(extra));
        if (n > HOLD) return;
        for (int i = 0; i < nt[s]; i++) add(row[s][i]);
        for (int i = 0; i < size(at); i++) add(lot[at][i]);
        for (int i = 0; extra >= 0 && i < size(extra); i++) add(lot[extra][i]);
        if (sK == sM + 1 && sK <= 4) sEnd = FACT[sK];
    }

    private void add(int t) {
        if (Formula.sign(t)) sOp[sM++] = t;
        else sNum[sK++] = t;
    }

    /** The idx-th order of src[0..k) into out. */
    private static void order(int[] src, int k, int idx, int[] out) {
        int used = 0;
        for (int i = 0; i < k; i++) {
            int f = FACT[k - 1 - i], pick = idx / f;
            idx %= f;
            for (int j = 0; j < k; j++) {
                if ((used >> j & 1) != 0 || pick-- != 0) continue;
                out[i] = src[j];
                used |= 1 << j;
                break;
            }
        }
    }

    /** One slice: one order of the numbers with every order of the signs. */
    private void step() {
        order(sNum, sK, sAt++, pn);
        for (int j = 0; j < FACT[sM]; j++) {
            order(sOp, sM, j, po);
            for (int i = 0; i < sK; i++) {
                e[2 * i] = pn[i];
                if (i < sM) e[2 * i + 1] = po[i];
            }
            if (!Formula.value(e, sK + sM)) continue;
            long n = Math.abs(Formula.num - 10 * Formula.den), d = Formula.den;
            if (sOk && n * sBd >= Math.abs(sBn - 10 * sBd) * d) continue;
            sOk = true;
            sBn = Formula.num;
            sBd = d;
            System.arraycopy(e, 0, sRow, 0, sK + sM);
        }
    }

    boolean think() {
        if (jobOpen) {
            if (sAt < sEnd) {
                step();
                return false;
            }
            if (jobPart == 0) {
                wantOk[jobSeat] = sOk;
                wantN[jobSeat] = sOk ? sBn : 0;
                wantD[jobSeat] = sOk ? sBd : 1;
                if (sOk) System.arraycopy(sRow, 0, wantRow[jobSeat], 0, sK + sM);
            } else if (sOk && sBn == 10 * sBd) {
                reach[jobSeat] = true;
            }
            jobOpen = false;
            jobPart++;
        }
        for (; jobSeat < P; jobSeat++, jobPart = 0) {
            if (jobPart == 0) {
                fits[jobSeat] = nt[jobSeat] + size(at) <= HOLD;
                reach[jobSeat] = false;
            } else if (jobPart > 3 || bot[jobSeat] != HARD || !fits[jobSeat] || at + jobPart >= LOTS) {
                continue;
            }
            seek(jobSeat, jobPart == 0 ? -1 : at + jobPart);
            jobOpen = true;
            return false;
        }
        phase = P_BID;
        beginTurn();
        return true;
    }

    // ---- a lot ----
    /** Lot {@code at} comes up: the sums first (a job), then the bidding from the lead seat. */
    void startLot() {
        high = passes = 0;
        highSeat = -1;
        end = OPEN;
        turn = (first + at) % P;
        phase = P_DEAL;
        jobSeat = jobPart = 0;
        jobOpen = false;
        busy = true;
    }

    /** Whether seat s may put cube c down now: a larger one if the lot fits its row, or the same as another seat's largest (a clash). */
    boolean may(int s, int c) {
        if (c < 1 || c > CUBES || !cube[s][c]) return false;
        return c > high ? fits[s] : c == high && highSeat >= 0 && highSeat != s;
    }

    private void beginTurn() {
        if (bot[turn] >= 0) {
            wait = BOT_T;
            return;
        }
        cc = 0;
        for (int c = CUBES; c >= 1; c--) if (may(0, c)) cc = c; // the smallest cube that may go down, else the smallest it has
        for (int c = CUBES; cc == 0 && c >= 1; c--) if (cube[0][c]) cc = c;
        clock(BID_T);
    }

    /** Seat s puts cube c down, or lets the lot go by (c = 0). */
    void act(int s, int c) {
        if (phase != P_BID || s != turn || c != 0 && !may(s, c)) return;
        time = full = 0;
        if (c == 0) {
            passes++;
            said = who(s) + " 넘겼어요";
        } else {
            cube[s][c] = false;
            if (c == high) {
                said = who(s) + " 같은 " + c + " 을 냈어요";
                sold(CLASH);
                return;
            }
            high = c;
            highSeat = s;
            passes = 0;
            said = who(s) + " " + c + " 을 냈어요";
            sound(Sound.MOVE);
        }
        if (highSeat >= 0 ? passes == P - 1 : passes == P) {
            sold(highSeat >= 0 ? WON : DROPPED);
            return;
        }
        turn = (turn + 1) % P;
        beginTurn();
    }

    private void sold(int how) {
        end = how;
        ended[how]++;
        phase = P_SOLD;
        wait = SOLD_T;
        sound(how == WON ? (highSeat == 0 ? Sound.GOOD : Sound.TOGGLE) : Sound.BAD);
    }

    /** The lot goes where it ended: to the winner's row (a bot lays its best row at once), or nowhere. */
    private void settle() {
        if (end == WON) {
            int s = highSeat;
            if (bot[s] >= 0 && wantOk[s]) System.arraycopy(wantRow[s], 0, row[s], 0, nt[s] + size(at));
            else for (int i = 0; i < size(at); i++) row[s][nt[s] + i] = lot[at][i];
            nt[s] += size(at);
            read(s);
            if (bot[s] < 0) { // the person lays its own row out
                phase = P_FORM;
                tc = nt[0] - 1;
                held = -1;
                clock(FORM_T);
                return;
            }
            if (isTen(s)) {
                finish(s);
                return;
            }
        }
        next();
    }

    private void next() {
        if (++at == LOTS) finish(-1);
        else startLot();
    }

    private void finish(int winner) {
        ten = winner;
        at = Math.min(at, LOTS - 1);
        phase = P_END;
        over = true;
        time = full = 0;
    }

    private void formed() {
        held = -1;
        read(0);
        if (isTen(0)) finish(0);
        else next();
    }

    // ---- the bots ----
    /** The cube bot s puts down now (0 = it lets the lot go by). It reads the tiles, the cubes and the list: all of it public. */
    int decide(int s) {
        int lvl = bot[s], r = rnd.nextInt(100), up = 0, same = may(s, high) ? high : 0;
        for (int c = CUBES; c > high; c--) if (may(s, c)) up = c;
        if (lvl == EASY) return r < 25 ? up : 0;
        int g = gain(s) + (lvl == HARD && reach[s] ? 20 : 0);
        boolean makes = wantOk[s] && wantN[s] == 10 * wantD[s];
        int most = makes ? CUBES : g >= 50 ? 9 : g >= 30 ? 7 : g >= 15 ? 5 : g >= 5 ? 3 : g > 0 ? 1 : 0;
        if (lvl == HARD) {
            // a seat about to make 10 with this lot is stopped: with a larger cube if the lot is of use, else with the same one
            if (highSeat >= 0 && highSeat != s && wantOk[highSeat] && wantN[highSeat] == 10 * wantD[highSeat])
                return up > 0 && (g > 0 || same == 0) ? up : same;
            int open = 0; // one cube that is worth the lot, not a climb of small ones that are all lost
            for (int c = high + 1; c <= (2 * most + 2) / 3; c++) if (may(s, c)) open = c;
            if (open > 0) return open;
        }
        return up > 0 && up <= most ? up : 0;
    }

    // ---- keys and time ----
    private void move(int by) {
        for (int c = cc + by; c >= 1 && c <= CUBES; c += by) {
            if (!cube[0][c]) continue;
            cc = c;
            sound(Sound.MOVE);
            return;
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_LIST) {
            if (act == FIRE) startLot();
            return;
        }
        if (code == '*' && look != 2) {
            look = 1 - look;
            return;
        }
        if (code == '0' && look != 1) {
            look = 2 - look;
            return;
        }
        if (look != 0) return;
        if (phase == P_BID && turn == 0) {
            if (code == '#') act(0, 0);
            else if (act == UP || act == RIGHT) move(1);
            else if (act == DOWN || act == LEFT) move(-1);
            else if (act == FIRE) act(0, cc);
        } else if (phase == P_FORM) {
            if (act == SOFT) {
                formed();
            } else if (act == FIRE) {
                held = held < 0 ? tc : -1;
                sound(Sound.TOGGLE);
            } else if ((act == LEFT || act == RIGHT) && nt[0] > 0) {
                int to = (tc + (act == LEFT ? nt[0] - 1 : 1)) % nt[0];
                if (held >= 0) { // the tile in hand goes with the cursor
                    int t = row[0][tc];
                    row[0][tc] = row[0][to];
                    row[0][to] = t;
                    held = to;
                    read(0);
                }
                tc = to;
                sound(Sound.MOVE);
            }
        }
    }

    void tick() {
        if (phase == P_LIST) {
            if (--wait == 0) startLot();
        } else if (phase == P_BID) {
            if (bot[turn] >= 0) {
                if (--wait <= 0) act(turn, decide(turn));
            } else if (timeUp()) {
                act(0, 0);
            }
        } else if (phase == P_SOLD) {
            if (--wait == 0) settle();
        } else if (phase == P_FORM && timeUp()) {
            formed();
        }
    }

    String soft() {
        return phase == P_FORM && look == 0 ? "완성" : null;
    }

    String round() {
        return (at + 1) + "/" + LOTS;
    }

    /** Whether seat a ends above seat b: the one that made 10, then a sum before none, then the nearer to 10. */
    private boolean above(int a, int b) {
        if (a == ten || b == ten) return a == ten && b != ten;
        if (!valid[a] || !valid[b]) return valid[a] && !valid[b];
        return Math.abs(vn[a] - 10 * vd[a]) * vd[b] < Math.abs(vn[b] - 10 * vd[b]) * vd[a];
    }

    /** A row that is not a sum is last, however many such rows there are. */
    int place(int seat) {
        if (seat != ten && !valid[seat]) return P;
        int p = 1;
        for (int s = 0; s < P; s++) if (above(s, seat)) p++;
        return p;
    }

    private String reads(int s) {
        return valid[s] ? Formula.text(vn[s], vd[s]) : nt[s] == 0 ? "없음" : "미완";
    }

    String note(int seat) {
        return seat == ten ? "10 을 만들었어요" : valid[seat] ? "값 " + Formula.text(vn[seat], vd[seat]) : nt[seat] == 0 ? "타일이 없어요" : "수식이 안 돼요";
    }

    int score() {
        return ten == 0 ? 100 : valid[0] ? (int) Math.max(1, 99 - 10 * Math.abs(vn[0] - 10 * vd[0]) / vd[0]) : 0;
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    /** A tile: a number on paper, a sign on the game's colour. */
    private void box(Graphics g, int tile, int x, int y, int w, int h) {
        g.setColor(Formula.sign(tile) ? tint() : Ui.PAPER);
        g.fillRoundRect(x, y, w, h, 4, 4);
        g.setColor(Ui.INK);
        Formula.tile(g, tile, x + w / 2, y + h / 2, lineH);
    }

    /** Lot i's tiles from x on; returns the x after them. */
    private int lotAt(Graphics g, int i, int x, int y, int w, int h) {
        for (int k = 0; k < size(i); k++, x += w + 2) box(g, lot[i][k], x, y, w, h);
        return x;
    }

    private int cubes(int s) {
        int k = 0;
        for (int c = 1; c <= CUBES; c++) if (cube[s][c]) k++;
        return k;
    }

    void paint(Graphics g, int top, int w, int bottom) {
        if (phase == P_LIST || look == 2) {
            paintList(g, top, w, bottom);
            return;
        }
        if (look == 1) {
            paintSeats(g, top, w, bottom);
            return;
        }
        boolean me = bot[0] < 0, mine = me && phase == P_BID && turn == 0;
        for (int s = 0; s < P; s++) { // the seats: a face, what its row reads, how many cubes it has left
            int x = s * 48;
            boolean on = phase == P_BID && s == turn;
            Ui.pill(g, x + 1, top + 1, 46, STRIP - 2, on ? Ui.RAISED : Ui.CARD);
            face(g, s, x + 17, top + 11, 8);
            if (s == highSeat && phase <= P_SOLD) {
                Ui.pill(g, x + 29, top + 3, 16, 15, Ui.ACCENT);
                g.setColor(Ui.INK);
                g.drawString("" + high, x + 37, top + 4, TC);
            }
            g.setColor(on || s == 0 ? Ui.TEXT : Ui.SUB);
            g.drawString(s == ten ? "10" : reads(s), x + 24, top + 22, TC);
            g.setColor(Ui.SUB);
            g.drawString("큐브 " + cubes(s), x + 24, top + 35, TC);
        }
        int y = top + STRIP + 4, my = bottom - MINE;
        g.setColor(Ui.SUB);
        g.drawString("다음", 8, y + 3, TL);
        for (int j = 1, x = 36; j <= 3 && at + j < LOTS && phase != P_END; j++) x = lotAt(g, at + j, x, y, 17, 18) + 8;
        y += 24;
        Ui.panel(g, 6, y, w - 12, 60);
        if (phase == P_END) {
            g.setColor(ten >= 0 ? GOOD : Ui.TEXT);
            Arcade.bold(g, ten >= 0 ? who(ten) + " 10 을 만들었어요" : "스물네 묶음이 다 나왔어요", w / 2, y + 12, TC);
            g.setColor(Ui.SUB);
            g.drawString(ten >= 0 ? "판이 바로 끝나요" : "10 에 가까운 순서예요", w / 2, y + 32, TC);
        } else {
            int x = lotAt(g, at, 18, y + 11, 30, 36);
            if (phase == P_SOLD || phase == P_FORM) {
                g.setColor(end == WON ? (highSeat == 0 ? GOOD : Ui.TEXT) : BAD);
                Arcade.bold(g, end == WON ? who(highSeat) + " 가져가요" : end == CLASH ? "맞불이에요" : "아무도 안 냈어요", (x + w - 12) / 2, y + 14, TC);
                g.setColor(Ui.SUB);
                g.drawString(end == WON ? "큐브 " + high + " 을 썼어요" : end == CLASH ? "타일도 큐브도 사라져요" : "타일을 버려요", (x + w - 12) / 2, y + 32, TC);
            } else if (highSeat >= 0) {
                face(g, highSeat, x + 26, y + 29, 9);
                Ui.block(g, x + 46, y + 14, 30, 26, Ui.ACCENT, Ui.ACCENT_LIP);
                g.setColor(Ui.INK);
                Arcade.bold(g, "" + high, x + 61, y + 21, TC);
                g.setColor(Ui.SUB);
                g.drawString("가장 큰 큐브", x + 96, y + 21, TL);
            } else {
                g.setColor(Ui.SUB);
                g.drawString("아직 아무도 안 냈어요", (x + w - 12) / 2, y + 23, TC);
            }
        }
        y += 64;
        if (said != null && phase != P_END) {
            g.setColor(Ui.TEXT);
            g.drawString(said, w / 2, y, TC);
        }
        g.setColor(Ui.SUB);
        g.drawString(busy ? "모두 셈을 하고 있어요" : phase == P_BID && !mine ? who(turn) + " 정하고 있어요" : "", w / 2, y + lineH + 2, TC);
        // what is the person's: its row and what it reads, its cubes, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, MINE - 4);
        for (int i = 0; i < nt[0]; i++) {
            int x = 9 + i * 24, up = phase == P_FORM && i == held ? 2 : 0;
            if (phase == P_FORM && i == tc) Ui.pill(g, x - 2, my + 2 - up, 26, 24, Ui.ACCENT);
            box(g, row[0][i], x, my + 4 - up, 22, 20);
        }
        g.setColor(ten == 0 || isTen(0) ? GOOD : Ui.TEXT);
        if (nt[0] == 0) g.drawString("내 타일이 아직 없어요", 12, my + 8, TL);
        else Arcade.bold(g, valid[0] ? "= " + Formula.text(vn[0], vd[0]) : "미완", w - 10, my + 8, TR);
        for (int c = 1; c <= CUBES; c++) {
            int x = 10 + (c - 1) * 22;
            boolean on = mine && c == cc;
            Ui.pill(g, x, my + 28, 20, 16, on ? Ui.ACCENT : cube[0][c] ? Ui.RAISED : Ui.LIP);
            if (!cube[0][c]) continue;
            g.setColor(on ? Ui.INK : may(0, c) && mine ? Ui.TEXT : Ui.SUB);
            g.drawString("" + c, x + 10, my + 30, TC);
        }
        String s = "* 자리 보기  0 타일 목록";
        if (mine) s = fits[0] ? "2 8 큐브  5 내기  # 넘기기" : "자리가 없어 맞불만 돼요  # 넘기기";
        else if (phase == P_FORM && me) s = "4 6 고르기  5 집고 놓기  완성";
        g.setColor(mine || phase == P_FORM && me ? Ui.ACCENT : Ui.SUB);
        g.drawString(s, w / 2, my + 47, TC);
    }

    /** The list: every lot in the order it comes up, those gone by dimmed, the one that is up lit. */
    private void paintList(Graphics g, int top, int w, int bottom) {
        Ui.card(g, 6, top + 2, w - 12, bottom - top - 10);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "나올 타일 스물네 묶음", w / 2, top + 8, TC);
        for (int i = 0; i < LOTS; i++) {
            int x = 12 + i % 4 * 55, y = top + 30 + i / 4 * 33;
            boolean gone = phase != P_LIST && i < at, now = phase != P_LIST && i == at;
            Ui.pill(g, x, y, 52, 30, now ? Ui.RAISED : Ui.BG);
            g.setColor(now ? Ui.ACCENT : gone ? Ui.FAINT : Ui.SUB);
            g.drawString("" + (i + 1), x + 3, y + 9, TL);
            if (gone) g.drawString("끝", x + 34, y + 9, TC);
            else lotAt(g, i, x + 17, y + 6, 15, 18);
        }
        g.setColor(Ui.SUB);
        g.drawString(phase == P_LIST ? "5 를 누르면 시작해요" : "0 을 누르면 닫혀요", w / 2, bottom - lineH - 14, TC);
    }

    /** Every seat in full: its row, what it reads, the cubes it has left. */
    private void paintSeats(Graphics g, int top, int w, int bottom) {
        Ui.card(g, 6, top + 2, w - 12, bottom - top - 10);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "자리마다 가진 것", w / 2, top + 8, TC);
        for (int s = 0; s < P; s++) {
            int y = top + 28 + s * 43;
            if (s == 0) Ui.pill(g, 10, y - 2, w - 20, 42, Ui.RAISED);
            face(g, s, 24, y + 9, 8);
            for (int i = 0; i < nt[s]; i++) box(g, row[s][i], 38 + i * 19, y, 17, 18);
            g.setColor(Ui.TEXT);
            g.drawString(s == ten ? "10" : reads(s), w - 16, y + 3, TR);
            StringBuffer left = new StringBuffer("큐브");
            for (int c = 1; c <= CUBES; c++) if (cube[s][c]) left.append(' ').append(c);
            g.setColor(Ui.SUB);
            g.drawString(left.toString(), 38, y + 23, TL);
        }
        g.setColor(Ui.SUB);
        g.drawString("* 을 누르면 닫혀요", w / 2, bottom - lineH - 14, TC);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "타일을 사 모아서", "값이 10 인 수식을 만들어요", "먼저 10 을 만들면 바로 이겨요", "스물네 묶음이 다 나오면", "10 에 가까운 순서예요", "수식이 안 되면 꼴찌예요"},
            {"경매", "저마다 큐브가 1 부터 10 까지 있어요", "차례가 오면 더 큰 큐브를 내거나", "넘겨요", "내 큐브가 가장 큰 채로", "한 바퀴가 돌면 타일을 가져가요", "낸 큐브는 져도 사라져요"},
            {"맞불", "가장 큰 큐브와 같은 수를 내면", "맞불이에요", "타일도 두 큐브도 사라져요", "10 을 만들려는 친구를", "막을 때 써요", "아무도 안 내면 타일을 버려요"},
            {"수식", "가진 타일은 모두 써야 해요", "숫자와 기호를 번갈아 놓아요", "숫자끼리 붙여 놓을 수 없어요", "곱하기와 나누기를 먼저 셈해요", "타일은 일곱 개까지 가져요", "넘치는 묶음에는 못 내요"},
            {"키와 시간", "2 8 큐브 고르기, 5 내기", "# 넘기기, 차례는 15초예요", "타일을 따면 20초 동안 줄을 세워요", "4 6 고르기, 5 집고 놓기", "왼쪽 키로 완성해요", "* 자리 보기, 0 타일 목록"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 3) return 0;
        int[] sum = {2, MUL, 3, ADD, 4};
        for (int i = 0; i < 5; i++) box(g, sum[i], cx - 78 + i * 24, y + 2, 22, 20);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "= 10", cx + 64, y + 6, TC);
        return 28;
    }
}
