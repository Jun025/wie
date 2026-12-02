/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 비밀 규칙 시세판 (G16), the person and seven bots. Seven made-up stocks start at 10,000;
 * everyone starts with 100,000 in cash. Twenty rounds: in a round everyone buys and sells at
 * the prices on the board (at most 99 of a stock, no debt, no selling what one does not hold),
 * and when the round closes each price moves by its own hidden rule. Most assets (cash plus
 * shares at the last prices) wins; seats level in last place are parted by whose assets were
 * ever lower.
 *
 * The rules are ours. Each stock has one of seven kinds, dealt by the seed, its numbers varied
 * by the seed (the by…() functions below are the whole of them; a price never leaves
 * FLOOR~CAP):
 *   volume     enough shares traded this round: up, else down
 *   holdings   up while few are held, a percent less for every so many shares held by all
 *   parity     up after an even round, down after an odd one
 *   follow     makes the move another stock made a round earlier (by half again for some)
 *   average    closes a share of its distance to the average of all seven
 *   streak     up every round, but after three rises in a row a crash
 *   top seller up, but down in a round in which the seat that has bought the most of it sells
 * A rule's sentence is five parts; one is open from the start and one more opens at rounds 5,
 * 10, 15 and 18 (which part opens when is the seed's). Trade volume and total holdings are on
 * the board, so a rule can be worked out before its sentence says it.
 *
 * Secret card, once a game per seat: the chosen stock is hidden from every other seat for the
 * next two rounds (price, move, volume, holdings), and they cannot trade it meanwhile.
 *
 * The bots. 쉬움 makes two small random trades a round. 보통 keeps, for every stock, a count of
 * how often each kind of rule would have called its move right (the counts are the table's:
 * all bots see the same board), holds the stocks its best kind says will rise and sells those
 * it says will fall; one stock in five it sits out. 어려움 does the same with more of its cash,
 * and reads the sentences: once the part that gives a rule's kind away is open (KEY_PART) it
 * goes by that kind, with the rule's own numbers as far as those parts are open. What is not
 * open reaches neither the screen nor the bot (shown / knownKind).
 *
 * Not as planned: a hidden stock cannot be traded by the others (buying one share would tell
 * its price); the round also ends on 9 (the left soft key restarts from the result card, so a
 * blind key list cannot use it); * walks three views (board, rules, standings) because # sells.
 * Money is int: with 99 shares at most and CAP, cash can grow by under 70 million a round.
 */

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

final class SecretTicker extends Game {
    static final int P = 8, N = 7, ROUNDS = 20, START = 10000, FLOOR = 100, CAP = 99990, CASH = 100000, MOST = 99;
    static final int VOLUME = 0, HOLDINGS = 1, PARITY = 2, FOLLOW = 3, AVERAGE = 4, STREAK = 5, TOPSELLER = 6;
    static final int P_OPEN = 0, P_TRADE = 1, P_MOVE = 2, P_END = 3;
    static final int OPEN_T = 40, TRADE_T = 200, MOVE_T = 30;
    /** A sentence's parts, the rounds at which one more of them opens, and per kind the part that gives the kind away. */
    static final int PARTS = 5;
    static final int[] OPENS = {1, 5, 10, 15, 18};
    static final int[] KEY_PART = {1, 3, 0, 2, 1, 2, 0};
    static final String[] NAME = {"달빛", "모래", "구름", "솔잎", "파도", "별똥", "이끼"};
    static final int[] QTY = {1, 2, 3, 5, 10, 20, 50, 99};
    static final int RISE = 0xE8685A, FALL = 0x4A90E2;
    /** What a bot takes a rule's numbers to be until the sentence gives them: the volume that lifts, the holdings that weigh. */
    static final int GUESS_NEED = 6, GUESS_EVEN = 20;

    /** Per stock: its rule's kind and numbers, and for each part of its sentence the stage (0~4) that opens it. */
    final int[] kind = new int[N];
    final int[][] par = new int[N][3], rank = new int[N][PARTS];
    /** Per stock: the price, the one before, the one coming; shares traded this round and last; shares held by all; rises in a row. */
    final int[] price = new int[N], was = new int[N], next = new int[N], vol = new int[N], lastVol = new int[N], held = new int[N], streak = new int[N];
    /** Per stock: the seat that had bought the most when the round began (-1 = nobody), and whether it sold this round, and last. */
    final int[] top = new int[N];
    final boolean[] topSold = new boolean[N], lastTopSold = new boolean[N];
    /** Per stock: who hid it (-1 = nobody), the first of the two rounds it is hidden in, and the last price the others saw. */
    final int[] maskBy = new int[N], maskFrom = new int[N], frozen = new int[N];
    /** Per seat: cash, the lowest its assets ever stood, and its assets when the game ended. */
    final int[] cash = new int[P], low = new int[P], fin = new int[P];
    final int[][] hold = new int[P][N], bought = new int[P][N];
    final boolean[] carded = new boolean[P];
    /** The bots' table: fit[s][k] = moves of stock s that kind k called right, less those it called wrong; fol[s][o] the same for following stock o. */
    final int[][] fit = new int[N][N], fol = new int[N][N];
    private final int[] want = new int[N];
    int round, phase, wait, avg, job;
    /** The person: the stock and quantity chosen, the view (0 board, 1 rules, 2 standings), and the line last said. */
    int cur, qi, view, saidT;
    String said;

    int id() {
        return 16;
    }

    String name() {
        return "비밀 규칙 시세판";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Arcade.SUB);
        g.drawLine(cx - 10, cy + 9, cx + 10, cy + 9);
        g.setColor(FALL);
        g.drawLine(cx - 9, cy + 4, cx - 3, cy - 2);
        g.drawLine(cx - 3, cy - 2, cx + 1, cy + 3);
        g.setColor(RISE);
        g.drawLine(cx + 1, cy + 3, cx + 7, cy - 6);
        g.drawLine(cx + 1, cy + 4, cx + 7, cy - 5);
        g.fillTriangle(cx + 10, cy - 10, cx + 3, cy - 8, cx + 8, cy - 3);
    }

    private void shuffle(int[] a) {
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
    }

    void begin() {
        for (int s = 0; s < N; s++) kind[s] = s;
        shuffle(kind);
        for (int s = 0; s < N; s++) {
            int a = rnd.nextInt(3), b = rnd.nextInt(3), c = rnd.nextInt(3), o = (s + 1 + rnd.nextInt(N - 1)) % N;
            int[] v = par[s];
            v[0] = v[1] = v[2] = 0;
            switch (kind[s]) {
                case VOLUME: // traded shares that lift it, percent up, percent down
                    v[0] = 4 + 2 * a;
                    v[1] = 6 + 2 * b;
                    v[2] = 3 + c;
                    break;
                case HOLDINGS: // percent up with none held, shares held that take a percent off
                    v[0] = 6 + 2 * a;
                    v[1] = 2 + b;
                    break;
                case PARITY: // percent up, percent down
                    v[0] = 8 + 2 * a;
                    v[1] = 5 + b;
                    break;
                case FOLLOW: // the stock it follows, and by how many halves of its move
                    v[0] = o;
                    v[1] = 2 + a % 2;
                    break;
                case AVERAGE: // the percent of the distance it closes
                    v[0] = 20 + 10 * a;
                    break;
                case STREAK: // percent up, percent of the crash
                    v[0] = 6 + 2 * a;
                    v[1] = 30 + 10 * b;
                    break;
                default: // percent up, percent down when the top buyer sells
                    v[0] = 4 + a;
                    v[1] = 15 + 5 * b;
            }
            for (int j = 0; j < PARTS; j++) rank[s][j] = j;
            shuffle(rank[s]);
            price[s] = was[s] = next[s] = frozen[s] = START;
            vol[s] = lastVol[s] = held[s] = streak[s] = maskFrom[s] = want[s] = 0;
            top[s] = maskBy[s] = -1;
            topSold[s] = lastTopSold[s] = false;
            for (int k = 0; k < N; k++) fit[s][k] = fol[s][k] = 0;
        }
        for (int i = 0; i < P; i++) {
            cash[i] = low[i] = CASH;
            fin[i] = 0;
            carded[i] = false;
            for (int s = 0; s < N; s++) hold[i][s] = bought[i][s] = 0;
        }
        round = cur = qi = view = saidT = job = 0;
        said = null;
        startRound();
    }

    // ---- the rules: each the next price from what the board shows, before fix() ----
    static int byVolume(int p, int traded, int need, int up, int down) {
        return traded >= need ? p + p * up / 100 : p - p * down / 100;
    }

    /** Up {@code up} percent with nothing held, a percent less for every {@code per} shares held by all; never worse than 15 down. */
    static int byHoldings(int p, int held, int up, int per) {
        return p + p * Math.max(-15, up - held / per) / 100;
    }

    static int byParity(int p, int round, int up, int down) {
        return round % 2 == 0 ? p + p * up / 100 : p - p * down / 100;
    }

    /** The move the other stock made a round ago (otherWas to otherNow, at most half its price either way), {@code halves} / 2 times over. */
    static int byFollow(int p, int otherWas, int otherNow, int halves) {
        int d = Math.max(-500, Math.min(500, (otherNow - otherWas) * 1000 / otherWas));
        return p + p * d / 1000 * halves / 2;
    }

    static int byAverage(int p, int avg, int pull) {
        return p + (avg - p) * pull / 100;
    }

    static int byStreak(int p, int rises, int up, int crash) {
        return rises >= 3 ? p - p * crash / 100 : p + p * up / 100;
    }

    static int byTopSeller(int p, boolean topSold, int up, int down) {
        return topSold ? p - p * down / 100 : p + p * up / 100;
    }

    /** A price as the board may hold it: never under FLOOR, never over CAP. */
    static int fix(int p) {
        return Math.max(FLOOR, Math.min(CAP, p));
    }

    /** Stock s after this round, by its own rule. */
    int rule(int s) {
        int p = price[s];
        int[] v = par[s];
        switch (kind[s]) {
            case VOLUME:
                return fix(byVolume(p, vol[s], v[0], v[1], v[2]));
            case HOLDINGS:
                return fix(byHoldings(p, held[s], v[0], v[1]));
            case PARITY:
                return fix(byParity(p, round, v[0], v[1]));
            case FOLLOW:
                return fix(byFollow(p, was[v[0]], price[v[0]], v[1]));
            case AVERAGE:
                return fix(byAverage(p, avg, v[0]));
            case STREAK:
                return fix(byStreak(p, streak[s], v[0], v[1]));
            default:
                return fix(byTopSeller(p, topSold[s], v[0], v[1]));
        }
    }

    // ---- the sentences ----
    /** Part j of stock s's rule, in words. */
    String part(int s, int j) {
        int[] v = par[s];
        switch (kind[s]) {
            case VOLUME:
                return j == 0 ? v[0] + "주 이상" : j == 1 ? "사고팔리면" : j == 2 ? v[1] + "% 오르고" : j == 3 ? "아니면" : v[2] + "% 내려요";
            case HOLDINGS:
                return j == 0 ? "아무도 안 가지면" : j == 1 ? v[0] + "% 오르고" : j == 2 ? "모두 합쳐" : j == 3 ? v[1] + "주 가질 때마다" : "1%씩 깎여요";
            case PARITY:
                return j == 0 ? "짝수 판에는" : j == 1 ? v[0] + "%" : j == 2 ? "오르고" : j == 3 ? "홀수 판에는" : v[1] + "% 내려요";
            case FOLLOW:
                return j == 0 ? NAME[v[0]] + " 종목이" : j == 1 ? "움직인 만큼" : j == 2 ? "한 판 늦게" : j == 3 ? (v[1] == 2 ? "같은 폭으로" : "1.5배로") : "따라가요";
            case AVERAGE:
                return j == 0 ? "모든 종목" : j == 1 ? "평균값 쪽으로" : j == 2 ? "판마다" : j == 3 ? "차이의 " + v[0] + "%" : "다가가요";
            case STREAK:
                return j == 0 ? "판마다" : j == 1 ? v[0] + "% 오르다가" : j == 2 ? "세 번 이어 오르면" : j == 3 ? "그다음에" : v[1] + "% 떨어져요";
            default:
                return j == 0 ? "가장 많이 산 사람이" : j == 1 ? "파는 판에는" : j == 2 ? v[1] + "% 내리고" : j == 3 ? "안 팔면" : v[0] + "% 올라요";
        }
    }

    /** How far the sentences are open in a round: 0 (one part) from the start, one more from rounds 5, 10, 15 and 18. */
    static int stage(int round) {
        int st = 0;
        while (st + 1 < PARTS && round >= OPENS[st + 1]) st++;
        return st;
    }

    boolean open(int s, int j) {
        return rank[s][j] <= stage(round);
    }

    /** What the screen gets of part j: its words once it is open, nothing before. */
    String shown(int s, int j) {
        return open(s, j) ? part(s, j) : null;
    }

    /** What a reader of the sentences knows of stock s's kind: the kind once its telling part is open, -1 before. */
    int knownKind(int s) {
        return open(s, KEY_PART[kind[s]]) ? kind[s] : -1;
    }

    // ---- trading ----
    private boolean hiddenIn(int s, int r) {
        return maskBy[s] >= 0 && r >= maskFrom[s] && r <= maskFrom[s] + 1;
    }

    /** Whether stock s is hidden from seat {@code viewer} this round. */
    boolean masked(int s, int viewer) {
        return maskBy[s] != viewer && hiddenIn(s, round);
    }

    boolean buy(int seat, int s, int q) {
        if (phase != P_TRADE || q <= 0 || masked(s, seat) || hold[seat][s] + q > MOST) return false;
        if (price[s] * q > cash[seat]) return false;
        cash[seat] -= price[s] * q;
        hold[seat][s] += q;
        bought[seat][s] += q;
        held[s] += q;
        vol[s] += q;
        return true;
    }

    boolean sell(int seat, int s, int q) {
        if (phase != P_TRADE || q <= 0 || masked(s, seat) || q > hold[seat][s]) return false;
        cash[seat] += price[s] * q;
        hold[seat][s] -= q;
        held[s] -= q;
        vol[s] += q;
        if (seat == top[s]) topSold[s] = true;
        return true;
    }

    /** The secret card: stock s is hidden from the other seats for the next two rounds. Once a game per seat. */
    boolean useCard(int seat, int s) {
        if (phase != P_TRADE || carded[seat] || maskBy[s] >= 0 && round <= maskFrom[s] + 1) return false;
        carded[seat] = true;
        maskBy[s] = seat;
        maskFrom[s] = round + 1;
        return true;
    }

    /** A seat's cash and shares: at the real prices, or as the person sees them (a hidden stock at the last price seen). */
    int worth(int seat, boolean real) {
        int v = cash[seat];
        for (int s = 0; s < N; s++) v += hold[seat][s] * (real || !masked(s, 0) ? price[s] : frozen[s]);
        return v;
    }

    private void startRound() {
        round++;
        avg = 0;
        for (int s = 0; s < N; s++) {
            vol[s] = 0;
            topSold[s] = false;
            top[s] = -1;
            for (int i = 0; i < P; i++) if (bought[i][s] > 0 && (top[s] < 0 || bought[i][s] > bought[top[s]][s])) top[s] = i;
            avg += price[s];
        }
        avg /= N;
        if (stage(round) > stage(round - 1) || round == 1) {
            phase = P_OPEN;
            wait = OPEN_T;
            sound(Sound.TOGGLE);
        } else {
            trade();
        }
    }

    private void trade() {
        phase = P_TRADE;
        if (bot[0] < 0) clock(TRADE_T);
        else close();
    }

    /** Ends the round's trading: the bots trade, then the prices move (a job). */
    void close() {
        if (phase != P_TRADE) return;
        time = full = saidT = job = 0;
        busy = true;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (code == '*') {
            view = (view + 1) % 3;
            return;
        }
        if (phase != P_TRADE) return;
        if (act == SOFT || code == '9') {
            close();
            return;
        }
        if (view != 0) {
            if (act == FIRE) view = 0;
            return;
        }
        String n = NAME[cur];
        if (code == '0') {
            if (useCard(0, cur)) say(n + " 종목을 두 판 동안 가려요", Sound.BIG);
            else say(carded[0] ? "비밀 카드는 이미 썼어요" : "이미 가려진 종목이에요", Sound.BAD);
        } else if (code == '#') {
            int q = Math.min(QTY[qi], hold[0][cur]);
            if (sell(0, cur, q)) say(n + " " + q + "주 팔았어요", Sound.MOVE);
            else say(masked(cur, 0) ? "가려진 종목은 못 팔아요" : "가진 주식이 없어요", Sound.BAD);
        } else if (act == UP || act == DOWN) {
            cur = (cur + (act == UP ? N - 1 : 1)) % N;
        } else if (act == LEFT || act == RIGHT) {
            qi = (qi + (act == LEFT ? QTY.length - 1 : 1)) % QTY.length;
        } else if (act == FIRE) {
            // As many as chosen, or as many as the cash and the 99 allow.
            int q = Math.min(QTY[qi], Math.min(cash[0] / price[cur], MOST - hold[0][cur]));
            if (buy(0, cur, q)) say(n + " " + q + "주 샀어요", Sound.GOOD);
            else say(masked(cur, 0) ? "가려진 종목은 못 사요" : hold[0][cur] == MOST ? "99주까지만 가질 수 있어요" : "돈이 모자라요", Sound.BAD);
        }
    }

    private void say(String s, int clip) {
        said = s;
        saidT = 25;
        sound(clip);
    }

    void tick() {
        if (saidT > 0) saidT--;
        if (phase == P_OPEN) {
            if (--wait == 0) trade();
        } else if (phase == P_TRADE) {
            if (timeUp()) close();
        } else if (phase == P_MOVE && --wait == 0) {
            if (round == ROUNDS) {
                phase = P_END;
                settle();
                over = true;
            } else {
                startRound();
            }
        }
    }

    // ---- the bots, and the end of a round ----
    /**
     * Which way stock s would move after this round were its rule of kind k: 1 up, -1 down, 0
     * no saying. While trading, this round's volume and the top buyer's selling are not known
     * yet, so last round's stand in; {@code after} the trading the round's own are used.
     */
    private int lean(int k, int s, boolean after, int need, int even, int other) {
        switch (k) {
            case VOLUME:
                return (after ? vol[s] : lastVol[s]) >= need ? 1 : -1;
            case HOLDINGS:
                return held[s] < even ? 1 : -1;
            case PARITY:
                return round % 2 == 0 ? 1 : -1;
            case FOLLOW:
                return price[other] > was[other] ? 1 : price[other] < was[other] ? -1 : 0;
            case AVERAGE:
                return price[s] < avg ? 1 : price[s] > avg ? -1 : 0;
            case STREAK:
                return streak[s] >= 3 ? -1 : 1;
            default:
                return (after ? topSold[s] : lastTopSold[s]) ? -1 : 1;
        }
    }

    /** The stock whose moves stock s has repeated most often a round later. */
    private int bestFollowed(int s) {
        int b = s == 0 ? 1 : 0;
        for (int o = 0; o < N; o++) if (o != s && fol[s][o] > fol[s][b]) b = o;
        return b;
    }

    /** What bot {@code seat} expects of stock s this round: 1 a rise, -1 a fall, 0 nothing. */
    private int expect(int seat, int s) {
        int lvl = bot[seat], k = lvl == HARD ? knownKind(s) : -1;
        int[] v = par[s];
        if (k >= 0) {
            // The sentence gives the kind; its numbers and the stock it follows only as far as those parts are open.
            return lean(k, s, false, k == VOLUME && open(s, 0) ? v[0] : GUESS_NEED, k == HOLDINGS && open(s, 1) && open(s, 3) ? v[0] * v[1] : GUESS_EVEN,
                k == FOLLOW && open(s, 0) ? v[0] : bestFollowed(s));
        }
        k = 0;
        for (int i = 1; i < N; i++) if (fit[s][i] > fit[s][k]) k = i;
        if (fit[s][k] < 2) return rnd.nextInt(3) == 0 ? 1 : 0; // nothing learnt yet: a try now and then
        if (lvl == NORMAL && rnd.nextInt(5) == 0) return 0;
        return lean(k, s, false, GUESS_NEED, GUESS_EVEN, bestFollowed(s));
    }

    private void botTrade(int seat) {
        int lvl = bot[seat];
        if (lvl == EASY) {
            for (int i = 0; i < 2; i++) {
                int s = rnd.nextInt(N), q = 1 + rnd.nextInt(3);
                if (rnd.nextInt(2) == 0) buy(seat, s, q);
                else sell(seat, s, Math.min(q, hold[seat][s]));
            }
            if (rnd.nextInt(30) == 0) card(seat, rnd.nextInt(N));
            return;
        }
        int ups = 0, most = 0;
        for (int s = 0; s < N; s++) {
            want[s] = masked(s, seat) ? 0 : expect(seat, s);
            if (want[s] < 0) sell(seat, s, hold[seat][s]);
            if (want[s] > 0) ups++;
            if (hold[seat][s] > hold[seat][most]) most = s;
        }
        // The cash it puts in (보통 six tenths, 어려움 nine), shared among the stocks it expects to rise.
        int each = ups == 0 ? 0 : cash[seat] / 10 * (lvl == HARD ? 9 : 6) / ups;
        for (int s = 0; s < N; s++) if (want[s] > 0) buy(seat, s, Math.min(each / price[s], MOST - hold[seat][s]));
        // Its card, some round from the third on, over the stock it holds the most of.
        if (round >= 3 && round < ROUNDS - 1 && hold[seat][most] > 0 && rnd.nextInt(12) == 0) card(seat, most);
    }

    private void card(int seat, int s) {
        if (!useCard(seat, s)) return;
        said = who(seat) + " 비밀 카드를 썼어요";
        saidT = MOVE_T;
    }

    /** The bots' table after the round's trading: which kinds called stock s's move right. A hidden stock teaches nothing. */
    private void learn(int s) {
        int d = next[s] - price[s];
        if (d == 0 || hiddenIn(s, round + 1)) return;
        for (int k = 0; k < N; k++) {
            int l = k == FOLLOW ? 0 : lean(k, s, true, GUESS_NEED, GUESS_EVEN, 0);
            if (l != 0) fit[s][k] += l > 0 == d > 0 ? 1 : -1;
        }
        for (int o = 0; o < N; o++) if (o != s && price[o] != was[o]) fol[s][o] += price[o] > was[o] == d > 0 ? 1 : -1;
        fit[s][FOLLOW] = fol[s][bestFollowed(s)];
    }

    /**
     * The end of a round, a slice per call: each bot's trades, then the price every rule makes
     * of the round, then the bots' table a stock at a time, then the new prices go on the board.
     */
    boolean think() {
        if (job < P) {
            if (bot[job] >= 0) botTrade(job);
        } else if (job == P) {
            avg = 0;
            for (int s = 0; s < N; s++) avg += price[s];
            avg /= N;
            for (int s = 0; s < N; s++) next[s] = rule(s);
        } else if (job <= P + N) {
            learn(job - P - 1);
        } else {
            for (int s = 0; s < N; s++) {
                if (maskBy[s] >= 0 && maskFrom[s] == round + 1) frozen[s] = price[s];
                streak[s] = next[s] > price[s] ? streak[s] + 1 : 0;
                was[s] = price[s];
                price[s] = next[s];
                lastVol[s] = vol[s];
                lastTopSold[s] = topSold[s];
            }
            for (int i = 0; i < P; i++) low[i] = Math.min(low[i], worth(i, true));
            phase = P_MOVE;
            wait = MOVE_T;
            sound(Sound.TOGGLE);
            return true;
        }
        job++;
        return false;
    }

    // ---- result ----
    String soft() {
        return phase == P_TRADE && bot[0] < 0 ? "판 끝" : null;
    }

    String round() {
        return Math.min(round, ROUNDS) + "/" + ROUNDS;
    }

    /** The final assets, which the ranking reads. */
    void settle() {
        for (int i = 0; i < P; i++) fin[i] = worth(i, true);
    }

    /** Most assets first. Seats level at the very bottom are parted: the one whose assets were ever lower is below. */
    int place(int seat) {
        int p = 1;
        boolean last = true;
        for (int i = 0; i < P; i++) {
            if (fin[i] > fin[seat]) p++;
            if (fin[i] < fin[seat]) last = false;
        }
        for (int i = 0; last && i < P; i++) if (fin[i] == fin[seat] && low[i] > low[seat]) p++;
        return p;
    }

    String note(int seat) {
        return comma(fin[seat]);
    }

    int score() {
        return fin[0] / 100;
    }

    String scoreText(int v) {
        return "자산 " + comma(v * 100);
    }

    static String comma(int v) {
        String s = "" + v;
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) b.append(',');
            b.append(s.charAt(i));
        }
        return b.toString();
    }

    // ---- painting ----
    /** A small arrow, up or down, centred on (cx, cy). */
    private static void arrow(Graphics g, boolean up, int cx, int cy) {
        g.setColor(up ? RISE : FALL);
        if (up) g.fillTriangle(cx - 5, cy + 4, cx + 5, cy + 4, cx, cy - 5);
        else g.fillTriangle(cx - 5, cy - 4, cx + 5, cy - 4, cx, cy + 5);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        if (phase == P_OPEN || view == 1) paintRules(g, top, w, bottom);
        else if (view == 2) paintSeats(g, top, w, bottom);
        else paintBoard(g, top, w, bottom);
    }

    private void paintBoard(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, trading = me && phase == P_TRADE && !busy;
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, "현금 " + comma(cash[0]), 8, top, TL);
        g.setColor(Arcade.SUB);
        g.drawString("자산 " + comma(worth(0, false)), w - 8, top, TR);
        int y0 = top + lineH + 5, rh = Math.min(26, (bottom - y0 - 2 * lineH - 10) / N);
        for (int s = 0; s < N; s++) {
            int y = y0 + s * rh, ty = y + (rh - lineH) / 2;
            if (s == cur && trading) {
                g.setColor(Arcade.WHITE);
                g.fillRoundRect(4, y, w - 8, rh - 1, 10, 10);
                g.setColor(Arcade.ACCENT);
                g.drawRoundRect(4, y, w - 9, rh - 2, 10, 10);
            }
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, NAME[s], 12, ty, TL);
            if (masked(s, 0)) {
                g.setColor(Arcade.SUB);
                g.drawString("가려졌어요", 58, ty, TL);
            } else {
                g.drawString(comma(price[s]), 124, ty, TR);
                int d = price[s] - was[s];
                if (d != 0) {
                    arrow(g, d > 0, 136, y + rh / 2);
                    g.drawString((Math.abs(d) * 100 + was[s] / 2) / was[s] + "%", 146, ty, TL);
                }
            }
            if (hold[0][s] > 0) {
                g.setColor(Arcade.TEXT);
                Arcade.bold(g, hold[0][s] + "주", w - 12, ty, TR);
            }
        }
        // Under the rows, what the board shows of the chosen stock: last round's volume, the shares held by all, and the seat that has bought the most.
        int dy = y0 + N * rh + 2;
        g.setColor(Arcade.SUB);
        if (masked(cur, 0)) {
            g.drawString(NAME[cur] + " 종목은 숨겨져 있어요", w / 2, dy, TC);
        } else {
            g.drawString(NAME[cur] + " 거래 " + lastVol[cur] + "주, 모두 " + held[cur] + "주 보유", w / 2 - 10, dy, TC);
            if (this.top[cur] >= 0) face(g, this.top[cur], w - 16, dy + lineH / 2, 6);
        }
        String s = saidT > 0 ? said : null;
        int color = Arcade.TEXT;
        if (s == null && phase == P_MOVE) {
            s = round == ROUNDS ? "마지막 시세예요" : "시세가 바뀌었어요";
            color = Arcade.ACCENT;
        } else if (s == null && trading) {
            s = "4 6 수량 " + QTY[qi] + ", 5 사기, # 팔기";
            color = Arcade.SUB;
        } else if (s == null) {
            s = "모두 사고파는 중이에요";
            color = Arcade.SUB;
        }
        status(g, s, w, bottom, color);
    }

    /** The seven sentences, a closed part as a grey bar. While a stage opens, its parts are blue bars first, then blue words. */
    private void paintRules(Graphics g, int top, int w, int bottom) {
        Font f = Font.getDefaultFont();
        boolean opening = phase == P_OPEN, covered = opening && wait > OPEN_T / 2;
        int step = Math.min(lineH + 1, (bottom - top - lineH - 6) / (2 * N)), st = stage(round);
        for (int s = 0; s < N; s++) {
            int y0 = top + s * 2 * step, y = y0, x = 42;
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, NAME[s], 8, y, TL);
            for (int j = 0; j < PARTS; j++) {
                boolean fresh = opening && rank[s][j] == st;
                String t = fresh && covered ? null : shown(s, j);
                int tw = t == null ? 30 : f.stringWidth(t);
                if (x + tw > w - 4 && y == y0) {
                    x = 42;
                    y += step;
                }
                if (t == null) {
                    g.setColor(fresh ? Arcade.ACCENT : 0xC9CED6);
                    g.fillRoundRect(x, y + 3, tw, Math.max(4, lineH - 6), 6, 6);
                } else if (fresh) {
                    g.setColor(Arcade.ACCENT);
                    Arcade.bold(g, t, x, y, TL);
                } else {
                    g.setColor(Arcade.TEXT);
                    g.drawString(t, x, y, TL);
                }
                x += tw + 5;
            }
        }
        if (opening) status(g, covered ? (round == 1 ? "종목마다 숨은 규칙이 있어요" : "숨은 규칙이 더 열려요") : "파란 글이 새로 열린 말이에요", w, bottom, Arcade.ACCENT);
        else status(g, "* 순위 보기, 5 시세판", w, bottom, Arcade.SUB);
    }

    /** Everyone's assets as the person can see them, highest first. */
    private void paintSeats(Graphics g, int top, int w, int bottom) {
        int[] v = new int[P];
        for (int i = 0; i < P; i++) v[i] = worth(i, false);
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, "자산 순위", 8, top, TL);
        int y0 = top + lineH + 5, rh = Math.min(lineH + 8, (bottom - y0 - lineH - 6) / P);
        for (int i = 0; i < P; i++) {
            int p = 0;
            for (int o = 0; o < P; o++) if (v[o] > v[i] || v[o] == v[i] && o < i) p++;
            int y = y0 + p * rh, ty = y + (rh - lineH) / 2;
            if (i == 0) {
                g.setColor(Arcade.SURFACE2);
                g.fillRoundRect(4, y, w - 8, rh - 1, 10, 10);
            }
            g.setColor(p == 0 ? Arcade.ACCENT : Arcade.SUB);
            g.drawString((p + 1) + "등", 10, ty, TL);
            face(g, i, 52, y + rh / 2, 7);
            g.setColor(Arcade.TEXT);
            if (i == 0) Arcade.bold(g, seat(i), 66, ty, TL);
            else g.drawString(seat(i), 66, ty, TL);
            g.drawString(comma(v[i]), w - 10, ty, TR);
            if (carded[i]) {
                g.setColor(Arcade.ACCENT);
                g.fillRect(124, y + rh / 2 - 4, 6, 8);
            }
        }
        status(g, "파란 표시는 비밀 카드를 썼어요", w, bottom, Arcade.SUB);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "종목 일곱 개를 사고팔아요", "값은 종목마다 숨은 규칙대로", "판이 끝날 때 움직여요", "규칙 글은 조금씩 열려요", "스무 판 뒤에 자산이", "가장 많으면 이겨요"},
            {"사고팔기", "현금 100,000 으로 시작해요", "값은 모두 10,000 에서 시작해요", "한 종목은 99주까지 가져요", "값은 100 아래로 안 내려가요", "빚과 없는 주식 팔기는 안 돼요", "아래 줄의 얼굴은 그 종목을", "가장 많이 산 자리예요"},
            {"숨은 규칙 하나", "많이 사고팔리면 오르는 종목", "모두가 많이 가질수록", "덜 오르는 종목", "짝수 판에 오르고", "홀수 판에 내리는 종목", "다른 종목을 한 판 늦게", "따라가는 종목"},
            {"숨은 규칙 둘", "평균값으로 다가가는 종목", "세 번 이어 오르면", "크게 떨어지는 종목", "가장 많이 산 사람이 팔면", "내리는 종목", "5판 10판 15판 18판에", "규칙 글이 더 열려요"},
            {"비밀 카드", "한 게임에 한 번만 써요", "0 을 누르면 고른 종목을", "다음 두 판 동안 가려요", "남들은 그 값을 못 보고", "사고팔지도 못해요", "봇이 쓰면 나도 못 봐요"},
            {"키와 시간", "2 8 종목, 4 6 수량", "5 사기, # 팔기", "* 규칙과 순위 보기", "왼쪽 키나 9 로 판을 끝내요", "한 판은 20초예요", "꼴찌끼리 자산이 같으면", "더 가난했던 쪽이 아래예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        // A board row, and under it a sentence with two parts still closed.
        Arcade.card(g, cx - 104, y, 208, 2 * lineH + 14, 12);
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, NAME[0], cx - 96, y + 5, TL);
        g.drawString("10,800", cx + 4, y + 5, TR);
        arrow(g, true, cx + 16, y + 5 + lineH / 2);
        g.setColor(Arcade.TEXT);
        g.drawString("8%", cx + 26, y + 5, TL);
        Arcade.bold(g, "3주", cx + 96, y + 5, TR);
        g.drawString("짝수 판에는", cx - 96, y + lineH + 9, TL);
        g.setColor(0xC9CED6);
        g.fillRoundRect(cx - 20, y + lineH + 12, 30, Math.max(4, lineH - 6), 6, 6);
        g.fillRoundRect(cx + 56, y + lineH + 12, 30, Math.max(4, lineH - 6), 6, 6);
        g.setColor(Arcade.TEXT);
        g.drawString("오르고", cx + 16, y + lineH + 9, TL);
        return 2 * lineH + 18;
    }
}
