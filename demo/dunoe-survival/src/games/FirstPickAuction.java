/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 먼저 고르기 경매 (G63), the person and five bots. Everyone has a number of its own, 1 ~ 12, that nobody else
 * sees, and twenty coins. Four rounds bring six tiles each: signs in the first and third (two +, two -, one x,
 * one /), numbers in the second and fourth (1 ~ 12, half and half). What is sold is the right to pick first:
 * from the round's lead on, each seat in turn calls more coins than the last call or drops out, and the last
 * seat left pays what it called (the others pay nothing). It picks first, then the seats pick one tile each
 * against the order of the seats (winner, the seat before it, and so on). After the picks comes a time to
 * swap: the tiles of this round only, one for one, with coins on top if the two agree.
 *
 * At the end each seat lines up its number, its two number tiles and its two signs, all five: x and / before
 * + and -, the value worked out whole and only then the part after the point dropped (towards 0). 10 is worth
 * 20 points, 9 and 11 are 15, 8 and 12 are 11, 7 and 13 are 8, 6 and 14 are 6, 5 and 15 are 5, anything else 0.
 * Then everyone may name the number of every other seat: a right one is +3 for the one who named it and -3 for
 * the one named, a wrong one costs nothing. A coin left is worth coinWorth points. Most points wins; level, the
 * better formula.
 *
 * Promises (Pact.java), two times of speaking in each swap time: the swap itself (done at once when taken, so
 * it is always kept) and 「서로 번호 안 맞히기로 해요」, which stands to the end: a seat keeps it by naming no
 * number for the other, and breaks it by naming one. A reckoning bot breaks it when it is sure of the other's
 * number.
 *
 * What a bot reads: its own number, the tiles on the table and who holds which, the calls, and its own
 * promises. Never another seat's number: value() of a tile is the points the bot can expect with it, over the
 * signs and numbers still to come (the fourth round's numbers are the six the second did not show, so they are
 * public from the second round on), and a guess is worked back from the tiles a seat ended with (어려움 also
 * from what it left on the table at its last pick). 쉬움 calls up to a few coins and picks at random; 보통
 * calls up to seven tenths of what the best tile is worth to it over the others; 어려움 reckons what it would be
 * left with from where it sits behind the seat now winning.
 *
 * Apart from the plan's G63 section: trading is one tile for one of the same round with coins on top, never a
 * tile for coins alone (every seat must end with two signs and two numbers to use them all); the formula keys
 * are this game's own (4 6 the order of the numbers, 2 8 the order of the signs); a guess is set with 2 8, not
 * typed; # is 빠지기 in the auction, so the score board is on 9 here. Outside the auction 7 does what 5 does
 * (the result card hears neither # nor 7, so a key list of those two ends a round safely).
 */

import javax.microedition.lcdui.Graphics;

final class FirstPickAuction extends Game implements Pact.Host {
    static final int P = 6, ROUNDS = 4, TILES = 6, COINS = 20, TARGET = 10, HIT = 3, ARRS = 12;
    static final int ADD = 0, SUB = 1, MUL = 2, DIV = 3;
    static final String[] SIGN = {"더하기", "빼기", "곱하기", "나누기"};
    /** The six signs of a sign round, and how many of each: the chance of each as the sign still to come. */
    static final int[] SIGNS = {ADD, ADD, SUB, SUB, MUL, DIV}, WEIGHT = {2, 2, 1, 1};
    /** Points by how far the value is from 10. */
    static final int[] LADDER = {20, 15, 11, 8, 6, 5};
    /** The six orders of the three numbers (0 = the seat's own, 1 and 2 its number tiles); an arrangement is one of these and one of the two orders of the signs. */
    static final int[][] PERM = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
    static final int P_DEAL = 0, P_BID = 1, P_PICK = 2, P_SWAP = 3, P_FORM = 4, P_GUESS = 5, P_OPEN = 6, P_SUMS = 7, P_END = 8;
    /** Ticks: the person's call, pick, swap time, formula and guesses; a bot's call and pick; a seat opening; the sums staying up. */
    static final int BID_T = 100, PICK_T = 100, SWAP_T = 150, FORM_T = 300, GUESS_T = 300, BOT_BID_T = 5, BOT_PICK_T = 6, OPEN_T = 10, SUMS_T = 50;
    /** How often the person may speak in a swap time; the most coins a bot puts on top of a swap. */
    static final int TALKS = 2, SWEETEN = 6;
    static final int J_VALUE = 0, J_PACT = 1, J_END = 2;
    /**
     * What a sign is worth to a number in the first round, in tenths of a point: the best formula's points averaged
     * over the other sign (by WEIGHT) and every pair of number tiles. A table because it is 3,168 formulas a cell;
     * ../../test/FirstPickAuctionCheck works every cell out again from best().
     */
    static final int[][] FIRST = {
        {84, 64, 49, 88}, {82, 71, 55, 92}, {81, 69, 46, 94}, {80, 69, 40, 98}, {79, 69, 36, 100}, {78, 70, 33, 104},
        {77, 69, 30, 106}, {73, 67, 26, 110}, {69, 64, 23, 117}, {62, 59, 20, 130}, {61, 72, 19, 131}, {61, 74, 21, 122},
    };

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** Per seat: its hidden number, its coins, what it has paid for first picks. */
    final int[] num = new int[P], coins = new int[P], paid = new int[P];
    /** Per round: the six tiles (a sign 0 ~ 3 or a number 1 ~ 12) and who holds each (-1 = on the table). */
    final int[][] offer = new int[ROUNDS][TILES], holder = new int[ROUNDS][TILES];
    /** Per seat and round: the tile it holds (its place among the six, -1 = none yet), the one it picked, and which were on the table when it picked (bits). */
    final int[][] hand = new int[P][ROUNDS], took = new int[P][ROUNDS], avail = new int[P][ROUNDS];
    /** A bot's reckoning of this round's six tiles, in tenths of a point, and the same from the best down. */
    final int[][] val10 = new int[P][TILES], sorted = new int[P][TILES];
    /** The auction: how far 쉬움 goes this round, each seat's last call, who is still in. */
    final int[] cap = new int[P], call = new int[P];
    final boolean[] in = new boolean[P];
    int lead, turn, high, highSeat, winner, picks, myBid, cursor;
    /** The end: each seat's arrangement, its value and points, the numbers it named right, how often its own was named, its total. */
    final int[] arr = new int[P], value = new int[P], pts = new int[P], hits = new int[P], hitBy = new int[P], total = new int[P];
    /** guess[s][t]: the number seat s names for seat t (0 = none). ties[s][t]: how many numbers s still holds possible for t. */
    final int[][] guess = new int[P][P], ties = new int[P][P];
    int phase, round, wait, job, jobSeat, jobTile, jobU, jobB, jobT, jobC, acc, opened, gSeat;
    private final int[] sc = new int[13];
    private final boolean[] cons = new boolean[13];
    /** A rumour the frame sent that the game has yet to pass on or replace (see rumour()). */
    String pending;
    /** For the checks: a muted seat makes and takes no offers; a hoarding seat never calls; a coin left is worth this many points. */
    boolean[] mute = new boolean[P], hoard = new boolean[P];
    int coinWorth = 1;

    int id() {
        return 63;
    }

    int tags() {
        return tags(AUCTION, 0, BUNDLE2);
    }

    String name() {
        return "먼저 고르기 경매";
    }

    int seats() {
        return P;
    }

    // ---- the formula ----
    /**
     * x o1 y o2 z. x and / come before + and -; the value is worked out whole, as a fraction, and only then is the
     * part after the point dropped, towards 0: 7 / 2 x 4 is 14 (not 3 x 4), 5 - 1 / 2 is 4, 1 - 7 / 2 is -2.
     */
    static int calc(int x, int o1, int y, int o2, int z) {
        int n, d = 1;
        if (o1 >= MUL) { // (x o1 y) o2 z
            n = o1 == MUL ? x * y : x;
            if (o1 == DIV) d = y;
            if (o2 == MUL) n *= z;
            else if (o2 == DIV) d *= z;
            else n += (o2 == ADD ? z : -z) * d;
        } else if (o2 >= MUL) { // x o1 (y o2 z)
            n = o2 == MUL ? y * z : y;
            if (o2 == DIV) d = z;
            n = x * d + (o1 == ADD ? n : -n);
        } else {
            n = x + (o1 == ADD ? y : -y) + (o2 == ADD ? z : -z);
        }
        return n / d;
    }

    static int points(int v) {
        int far = Math.abs(v - TARGET);
        return far < LADDER.length ? LADDER[far] : 0;
    }

    private static int of(int k, int m, int a, int b) {
        return k == 0 ? m : k == 1 ? a : b;
    }

    /** The value of arrangement {@code arr} (0 ~ 11) of the number m, the number tiles a and b and the signs s1 and s2. */
    static int value(int arr, int m, int a, int b, int s1, int s2) {
        int[] p = PERM[arr >> 1];
        boolean flip = (arr & 1) != 0;
        return calc(of(p[0], m, a, b), flip ? s2 : s1, of(p[1], m, a, b), flip ? s1 : s2, of(p[2], m, a, b));
    }

    /** The arrangement worth the most points (the first of them). */
    static int bestArr(int m, int a, int b, int s1, int s2) {
        int best = 0, top = -1;
        for (int k = 0; k < ARRS && top < LADDER[0]; k++) {
            int pt = points(value(k, m, a, b, s1, s2));
            if (pt > top) {
                top = pt;
                best = k;
            }
        }
        return best;
    }

    /** The most points the five can make. */
    static int best(int m, int a, int b, int s1, int s2) {
        return points(value(bestArr(m, a, b, s1, s2), m, a, b, s1, s2));
    }

    /** The tile seat s holds from round r: a sign or a number, -1 if none yet. */
    int tile(int s, int r) {
        return hand[s][r] < 0 ? -1 : offer[r][hand[s][r]];
    }

    /** Seat s's formula as it has arranged it. */
    int valueOf(int s) {
        return value(arr[s], num[s], tile(s, 1), tile(s, 3), tile(s, 0), tile(s, 2));
    }

    private int lvl(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    // ---- a round ----
    void begin() {
        table.clear();
        pact.begin();
        int[] d = new int[12];
        for (int k = 0; k < 2; k++) { // the seats' numbers, then the number tiles: each 1 ~ 12 shuffled
            for (int i = 0; i < 12; i++) d[i] = i + 1;
            for (int i = 11; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = d[i];
                d[i] = d[j];
                d[j] = t;
            }
            if (k == 0) {
                for (int s = 0; s < P; s++) num[s] = d[s];
            } else {
                for (int h = 0; h < 2; h++) { // each half in rising order on the table
                    for (int i = 0; i < TILES; i++) offer[1 + 2 * h][i] = d[6 * h + i];
                    int[] o = offer[1 + 2 * h];
                    for (int i = 1; i < TILES; i++) for (int j = i; j > 0 && o[j - 1] > o[j]; j--) {
                        int t = o[j];
                        o[j] = o[j - 1];
                        o[j - 1] = t;
                    }
                }
            }
        }
        for (int i = 0; i < TILES; i++) offer[0][i] = offer[2][i] = SIGNS[i];
        lead = rnd.nextInt(P);
        for (int s = 0; s < P; s++) {
            coins[s] = COINS;
            paid[s] = cap[s] = call[s] = arr[s] = value[s] = pts[s] = hits[s] = hitBy[s] = total[s] = 0;
            in[s] = false;
            for (int r = 0; r < ROUNDS; r++) {
                hand[s][r] = took[s][r] = -1;
                avail[s][r] = 0;
            }
            for (int t = 0; t < P; t++) guess[s][t] = ties[s][t] = 0;
            for (int i = 0; i < TILES; i++) val10[s][i] = sorted[s][i] = 0;
            table.say(s, COINS + "개");
        }
        for (int r = 0; r < ROUNDS; r++) for (int i = 0; i < TILES; i++) holder[r][i] = -1;
        turn = high = winner = picks = myBid = cursor = wait = opened = 0;
        highSeat = -1;
        gSeat = 1;
        pending = null;
        round = 0;
        startRound();
    }

    private void startRound() {
        phase = P_DEAL;
        job = J_VALUE;
        jobSeat = jobTile = jobU = jobB = acc = 0;
        table.lit(-1);
        busy = true;
    }

    boolean think() {
        if (job == J_VALUE) return thinkValue();
        if (job == J_PACT) {
            if (!pact.think()) return false;
            if (bot[0] < 0) {
                clock(SWAP_T);
                return true;
            }
            endSwap(); // opens the next job (the next round's reckoning, or the end): not done yet
            return false;
        }
        return thinkEnd();
    }

    /**
     * One slice of the bots' reckoning of the round's tiles: one best() (twelve formulas). A seat reads its own number
     * and tiles, the tiles on the table and, from the second round on, the numbers of the fourth.
     */
    private boolean thinkValue() {
        while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
        if (jobSeat >= P) {
            for (int s = 0; s < P; s++) {
                int[] o = sorted[s];
                System.arraycopy(val10[s], 0, o, 0, TILES);
                for (int i = 1; i < TILES; i++) for (int j = i; j > 0 && o[j - 1] < o[j]; j--) {
                    int t = o[j];
                    o[j] = o[j - 1];
                    o[j - 1] = t;
                }
                cap[s] = rnd.nextInt(4);
            }
            startBid();
            return true;
        }
        int s = jobSeat, m = num[s], i = jobTile, v = offer[round][i];
        boolean done = true;
        if (round == 0) {
            val10[s][i] = FIRST[m - 1][v];
        } else if (round == 2 && i > 0 && offer[2][i - 1] == v) {
            val10[s][i] = val10[s][i - 1]; // the same sign as the tile beside it
        } else if (round == 1) { // a number: over the sign still to come and the fourth round's six
            acc += WEIGHT[jobU] * best(m, v, offer[3][jobB], tile(s, 0), jobU);
            if (++jobB == TILES) {
                jobB = 0;
                jobU++;
            }
            done = jobU == 4;
            if (done) val10[s][i] = acc * 10 / (6 * TILES);
        } else if (round == 2) { // the second sign: over the fourth round's six
            acc += best(m, tile(s, 1), offer[3][jobB], tile(s, 0), v);
            done = ++jobB == TILES;
            if (done) val10[s][i] = acc * 10 / TILES;
        } else {
            val10[s][i] = 10 * best(m, tile(s, 1), v, tile(s, 0), tile(s, 2));
        }
        if (done) {
            jobU = jobB = acc = 0;
            if (++jobTile == TILES) {
                jobTile = 0;
                jobSeat++;
            }
        }
        return false;
    }

    // ---- the auction ----
    private void startBid() {
        for (int s = 0; s < P; s++) {
            in[s] = true;
            call[s] = 0;
            table.say(s, coins[s] + "개");
        }
        high = 0;
        highSeat = -1;
        turn = (lead + round) % P;
        phase = P_BID;
        setTurn();
    }

    /** The seat at {@code turn} is to call or drop; with one seat left the auction is over. */
    private void setTurn() {
        int n = 0;
        for (int s = 0; s < P; s++) if (in[s]) n++;
        if (n == 1) {
            endBid();
            return;
        }
        table.lit(turn);
        if (bot[turn] >= 0) {
            wait = BOT_BID_T;
        } else if (coins[turn] <= high) {
            act(-1); // nothing left to call with
        } else {
            myBid = high + 1;
            clock(BID_T);
        }
    }

    /** The seat at {@code turn} calls {@code amount} coins, or drops out (below 0). */
    void act(int amount) {
        if (phase != P_BID) return;
        int s = turn;
        time = full = 0;
        if (amount <= high || amount > coins[s]) {
            in[s] = false;
            table.say(s, "빠짐");
        } else {
            high = amount;
            highSeat = s;
            call[s] = amount;
            table.say(s, amount + " 부름");
            sound(Sound.MOVE);
        }
        do turn = (turn + 1) % P; while (!in[turn]);
        setTurn();
    }

    /**
     * What a bot is left with, in sixtieths, when k seats pick before it and their likings have nothing to do with its
     * own: the chance that its best, second best, ... is the best still on the table (k of the six gone at random).
     */
    static final int[][] REST = {{60, 0, 0, 0, 0, 0}, {50, 10, 0, 0, 0, 0}, {40, 16, 4, 0, 0, 0}, {30, 18, 9, 3, 0, 0}, {20, 16, 12, 8, 4, 0}, {10, 10, 10, 10, 10, 10}};

    /**
     * What bot s reckons it would be left with (tenths of a point) picking k places after the winner. Number tiles are
     * liked differently by every seat, so the ones before it take at random (REST). The first round's signs are liked
     * alike by all, so they take its best k. The third round's signs lie between the two.
     */
    int left(int s, int k) {
        int[] o = sorted[s];
        int apart = 0;
        for (int j = 0; j < TILES; j++) apart += REST[k][j] * o[j];
        apart /= 60;
        return round % 2 == 1 ? apart : round == 0 ? o[k] : (apart + o[k]) / 2;
    }

    /**
     * What bot s calls now, -1 to drop: by its own reckoning of the tiles and the calls so far. 쉬움 goes up to a few
     * coins drawn for the round. 보통 goes up to half of what its best tile is worth to it over its next two. 어려움
     * goes up to eight tenths of what the first pick is worth over what it would be left with from where it sits
     * behind the seat now winning (any place, while nobody has called).
     */
    int callOf(int s) {
        if (hoard[s] || coins[s] <= high) return -1;
        int l = lvl(s), limit;
        int[] o = sorted[s];
        if (l == EASY) {
            limit = cap[s];
        } else if (l == NORMAL) {
            limit = (o[0] - (o[1] + o[2]) / 2) * 5 / (100 * coinWorth);
        } else {
            int rest = 0;
            if (highSeat >= 0) rest = left(s, (highSeat - s + P) % P);
            else for (int k = 1; k < P; k++) rest += left(s, k);
            if (highSeat < 0) rest /= P - 1;
            limit = (o[0] - rest) * 8 / (100 * coinWorth);
        }
        return high + 1 <= limit ? high + 1 : -1;
    }

    /** One seat is left: it pays its call, nobody else pays anything, and the picking begins with it. */
    private void endBid() {
        winner = 0;
        while (!in[winner]) winner++;
        int price = highSeat == winner ? high : 0;
        coins[winner] -= price;
        paid[winner] += price;
        for (int s = 0; s < P; s++) table.say(s, coins[s] + "개");
        table.rumour(price > 0 ? who(winner) + " 동전 " + price + "개를 내고 먼저 골라요" : who(winner) + " 그냥 먼저 골라요");
        picks = 0;
        phase = P_PICK;
        setPick();
    }

    // ---- the picks ----
    /** Who picks now: the winner, then against the order of the seats. */
    int picker() {
        return ((winner - picks) % P + P) % P;
    }

    private int free(int from, int step) {
        for (int k = 0; k < TILES; k++) {
            int i = ((from + step * k) % TILES + TILES) % TILES;
            if (holder[round][i] < 0) return i;
        }
        return -1;
    }

    private void setPick() {
        if (picks == P) {
            startSwap();
            return;
        }
        int s = picker(), mask = 0;
        for (int i = 0; i < TILES; i++) if (holder[round][i] < 0) mask |= 1 << i;
        avail[s][round] = mask;
        table.lit(s);
        if (bot[s] < 0 && picks < P - 1) {
            cursor = free(0, 1);
            clock(PICK_T);
        } else {
            wait = BOT_PICK_T;
        }
    }

    /** The tile bot s takes: the one worth most to it (쉬움: any). */
    int choose(int s) {
        int n = 0, best = -1;
        for (int i = 0; i < TILES; i++) {
            if (holder[round][i] >= 0) continue;
            n++;
            if (best < 0 || val10[s][i] > val10[s][best]) best = i;
        }
        if (lvl(s) != EASY) return best;
        int k = rnd.nextInt(n);
        for (int i = 0; i < TILES; i++) if (holder[round][i] < 0 && k-- == 0) return i;
        return best;
    }

    /** The seat whose pick it is takes tile i. */
    void take(int i) {
        if (phase != P_PICK || holder[round][i] >= 0) return;
        int s = picker();
        holder[round][i] = s;
        hand[s][round] = took[s][round] = i;
        time = full = 0;
        picks++;
        sound(Sound.MOVE);
        setPick();
    }

    // ---- the swap time, and the promises (Pact.Host) ----
    private void startSwap() {
        table.lit(-1);
        table.scores = table.all = false; // an offer to the person must be seen
        pact.phase(TALKS);
        phase = P_SWAP;
        job = J_PACT;
        busy = true;
    }

    void endSwap() {
        if (phase != P_SWAP) return;
        if (pact.ui == Pact.U_IN) pact.key('#', 0);
        if (pact.ui == Pact.U_SEAT || pact.ui == Pact.U_OFFER) pact.ui = Pact.U_NONE;
        time = full = 0;
        if (++round == ROUNDS) {
            round = ROUNDS - 1;
            phase = P_FORM;
            job = J_END;
            jobSeat = jobC = 0;
            jobT = -1;
            busy = true;
        } else {
            startRound();
        }
    }

    /** The standing promise between a and b to leave each other's number alone, -1 if there is none. */
    int spare(int a, int b) {
        for (int p = 0; p < pact.np; p++)
            if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == Pact.SPARE && (pact.from[p] == a && pact.to[p] == b || pact.from[p] == b && pact.to[p] == a)) return p;
        return -1;
    }

    /** A swap offer: the tiles are the two seats' tiles of round {@code round}; the one who asks adds {@code give} coins (below 0: asks for them). */
    static int swap(int give, int round) {
        return Pact.offer(Pact.SWAP, COINS + give, round);
    }

    private boolean swappable(int a, int b) {
        return phase == P_SWAP && hand[a][round] >= 0 && hand[b][round] >= 0 && tile(a, round) != tile(b, round);
    }

    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to] || phase != P_SWAP) return 0;
        int k = 0;
        if (from == 0 && bot[0] < 0) {
            if (swappable(from, to)) {
                out[k++] = swap(0, round);
                if (coins[0] >= 2) out[k++] = swap(2, round);
                if (coins[0] >= 4) out[k++] = swap(4, round);
                if (coins[to] >= 2) out[k++] = swap(-2, round);
            }
            if (spare(from, to) < 0) out[k++] = Pact.offer(Pact.SPARE, 0, 0);
            return k;
        }
        if (swappable(from, to)) { // a bot: the swap if it gains a point or more by it, with what it gains beyond that point in coins on top
            int g = val10[from][hand[to][round]] - val10[from][hand[from][round]];
            if (g >= 10) out[k++] = swap(Math.min(Math.min(coins[from], SWEETEN), (g - 10) / (10 * coinWorth)), round);
        }
        if (round >= 2 && spare(from, to) < 0) out[k++] = Pact.offer(Pact.SPARE, 0, 0);
        return k;
    }

    /**
     * A swap: the points the seat reckons the other's tile is worth to it over its own, and the coins that come with
     * it; -99 once the offer no longer means anything (another round, coins that are not there). It is done at once,
     * so there is no going back on it. Leaving each other's number alone: being left alone is worth a point, and
     * going back on it is worth the 3 points of a right guess more only once the seat is sure of the other's number
     * (one number left that makes the most of the other's tiles), which it cannot be until the tiles are all out.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (Pact.kind(offer) == Pact.SPARE) return keep || ties[seat][other] != 1 ? 1 : 1 + HIT;
        int give = Pact.a(offer) - COINS, from = asker ? seat : other, to = asker ? other : seat;
        if (Pact.b(offer) != round || !swappable(from, to) || give > coins[from] || -give > coins[to]) return -99;
        int d = val10[seat][hand[other][round]] - val10[seat][hand[seat][round]];
        return (d + (d >= 0 ? 5 : -5)) / 10 + (asker ? -give : give) * coinWorth;
    }

    public void apply(int p) {
        if (Pact.kind(pact.offer[p]) == Pact.SPARE) { // stands to the end: settled when the numbers are named
            if (pending != null) table.rumour(pending);
            pending = null;
            return;
        }
        pending = null;
        int f = pact.from[p], t = pact.to[p], give = Pact.a(pact.offer[p]) - COINS;
        if (Pact.b(pact.offer[p]) != round || !swappable(f, t) || give > coins[f] || -give > coins[t]) {
            pact.state[p] = Pact.OFF; // it came to stand too late to mean anything
            return;
        }
        int i = hand[f][round], j = hand[t][round];
        hand[f][round] = j;
        hand[t][round] = i;
        holder[round][i] = t;
        holder[round][j] = f;
        coins[f] -= give;
        coins[t] += give;
        table.say(f, coins[f] + "개");
        table.say(t, coins[t] + "개");
        table.rumour(who(f) + " " + pact.with(t) + " 타일을 바꿨어요");
        pact.settle(p, true, true);
        sound(Sound.TOGGLE);
    }

    private String named(int s) {
        int v = tile(s, round);
        return round % 2 == 0 ? SIGN[v] : "숫자 " + v;
    }

    public String say(int offer, int told) {
        if (Pact.kind(offer) == Pact.SPARE) return "서로 번호 안 맞히기로 해요";
        int give = Pact.a(offer) - COINS;
        if (pact.ui == Pact.U_IN) { // a bot's offer to the person, in the bot's words
            int f = pact.from[pact.uP];
            return named(0) + " 주면 " + named(f) + (give > 0 ? ", 동전 " + give + "개 줄게요" : " 줄게요");
        }
        if (give == 0) return named(0) + " 주고 " + named(pact.uSeat) + " 받을게요";
        return "바꾸면서 동전 " + Math.abs(give) + (give > 0 ? "개 줄게요" : "개 받을게요");
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0; // nothing is asked in this game
    }

    /**
     * The frame says 「약속했어요」 just before apply(): held back until then, since a swap says what it was itself
     * (the tiles are on the table for all to see) and only the other promise goes round as the frame words it.
     */
    public void rumour(String text) {
        if (text.endsWith("약속했어요")) pending = text;
        else table.rumour(text);
    }

    // ---- the end: formulas, guesses, the opening ----
    /** Whether number c fits the pick seat t made in the last round: the tile it took was worth no less to c than any it left. */
    private boolean fits(int t, int c) {
        int a = tile(t, 1), s1 = tile(t, 0), s2 = tile(t, 2), mine = best(c, a, offer[3][took[t][3]], s1, s2);
        for (int i = 0; i < TILES; i++) if ((avail[t][3] >> i & 1) != 0 && best(c, a, offer[3][i], s1, s2) > mine) return false;
        return true;
    }

    /**
     * One slice of the bots' end: a seat's formula, or one number weighed as another seat's (what its tiles would make
     * with it), or the guess once all are weighed. Reads the seat's own number and everybody's tiles.
     */
    private boolean thinkEnd() {
        while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
        if (jobSeat >= P) {
            if (bot[0] < 0) {
                arr[0] = 0;
                clock(FORM_T);
            } else {
                reveal();
            }
            return true;
        }
        int s = jobSeat, l = lvl(s);
        if (jobT < 0) { // its formula: the best there is; 쉬움 the best of three it tries
            int m = num[s], a = tile(s, 1), b = tile(s, 3), s1 = tile(s, 0), s2 = tile(s, 2);
            int k = bestArr(m, a, b, s1, s2);
            for (int i = 0; i < 3; i++) {
                int r = rnd.nextInt(ARRS);
                if (l == EASY && (i == 0 || points(value(r, m, a, b, s1, s2)) > points(value(k, m, a, b, s1, s2)))) k = r;
            }
            arr[s] = k;
            jobT = 0;
            jobC = 1;
            return false;
        }
        int t = jobT;
        if (t != s && l != EASY && jobC <= 12) {
            int c = jobC++;
            sc[c] = c == num[s] ? -1 : best(c, tile(t, 1), tile(t, 3), tile(t, 0), tile(t, 2));
            cons[c] = l == HARD && c != num[s] && fits(t, c);
            return false;
        }
        if (t != s) decide(s, t);
        jobC = 1;
        if (++jobT == P) {
            jobT = -1;
            jobSeat++;
        }
        return false;
    }

    /** Bot s names a number for seat t, or none if it keeps a promise to leave it alone. */
    private void decide(int s, int t) {
        int r = rnd.nextInt(1000), l = lvl(s);
        if (l == EASY) {
            int c = 1 + r % 11;
            guess[s][t] = c >= num[s] ? c + 1 : c;
            ties[s][t] = 11;
        } else {
            int top = -1, n = 0, fit = 0;
            for (int c = 1; c <= 12; c++) top = Math.max(top, sc[c]);
            for (int c = 1; c <= 12; c++) {
                if (sc[c] != top) continue;
                n++;
                if (cons[c]) fit++;
            }
            boolean narrow = fit > 0; // 어려움: of the numbers that make the most of its tiles, those its last pick fits
            if (narrow) n = fit;
            int k = r % n;
            for (int c = 1; c <= 12; c++) if (sc[c] == top && (!narrow || cons[c]) && k-- == 0) guess[s][t] = c;
            ties[s][t] = n;
        }
        int p = spare(s, t);
        if (p >= 0 && pact.keeps(p, s)) guess[s][t] = 0;
    }

    /** The person's guess for seat gSeat goes one number up or down, past its own number; 0 = no guess. */
    private void turnGuess(int step) {
        int c = guess[0][gSeat];
        do c = (c + step + 13) % 13; while (c == num[0]);
        guess[0][gSeat] = c;
    }

    /** Everything is in: the promises are settled, the formulas valued, the guesses held against the numbers. */
    void reveal() {
        if (phase != P_FORM && phase != P_GUESS) return;
        time = full = 0;
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != Pact.SPARE) continue;
            int f = pact.from[p], t = pact.to[p];
            pact.settle(p, guess[f][t] == 0, guess[t][f] == 0);
        }
        for (int s = 0; s < P; s++) {
            value[s] = valueOf(s);
            pts[s] = points(value[s]);
            hits[s] = hitBy[s] = 0;
        }
        for (int s = 0; s < P; s++) for (int t = 0; t < P; t++) {
            if (s == t || guess[s][t] == 0 || guess[s][t] != num[t]) continue;
            hits[s]++;
            hitBy[t]++;
        }
        for (int s = 0; s < P; s++) total[s] = pts[s] + HIT * hits[s] - HIT * hitBy[s] + coins[s] * coinWorth;
        table.scores = table.all = false;
        phase = P_OPEN;
        opened = 0;
        wait = OPEN_T;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (table.scores) { // the score board is on 9 in this game (# is 빠지기); either key takes it down
            if (code == '9' || code == '#') table.key('#');
            return;
        }
        if (table.all) {
            table.key(code);
            return;
        }
        if (phase == P_SWAP && pact.key(code, act)) return;
        if (code == '9' || code == '0') {
            if (phase < P_OPEN || phase >= P_SUMS) table.key(code == '9' ? '#' : '0'); // not while the seats are opening: the board would give the totals away
            return;
        }
        if (code == '7' && phase != P_BID) act = FIRE; // 7 settles what 5 settles outside the auction: a key the result card does not hear, for a key list
        if (phase == P_BID && bot[turn] < 0) {
            if (act == UP && myBid < coins[0]) myBid++;
            else if (act == DOWN && myBid > high + 1) myBid--;
            else if (act == FIRE) act(myBid);
            else if (code == '#') act(-1);
        } else if (phase == P_PICK && bot[picker()] < 0 && picks < P - 1) {
            if (act == LEFT || act == RIGHT) {
                cursor = free(cursor + (act == LEFT ? -1 : 1), act == LEFT ? -1 : 1);
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                take(cursor);
            }
        } else if (phase == P_SWAP) {
            if (act == FIRE) endSwap();
        } else if (phase == P_FORM) {
            if (act == LEFT || act == RIGHT) arr[0] = (arr[0] + (act == LEFT ? ARRS - 2 : 2)) % ARRS;
            else if (act == UP || act == DOWN) arr[0] ^= 1;
            else if (act == FIRE) startGuess();
        } else if (phase == P_GUESS) {
            if (act == LEFT || act == RIGHT) gSeat = (gSeat - 1 + (act == LEFT ? P - 2 : 1)) % (P - 1) + 1;
            else if (act == UP) turnGuess(1);
            else if (act == DOWN) turnGuess(-1);
            else if (act == FIRE) reveal();
        }
    }

    private void startGuess() {
        time = full = 0;
        phase = P_GUESS;
        gSeat = 1;
        clock(GUESS_T);
    }

    void tick() {
        pact.tick();
        if (phase == P_BID) {
            if (bot[turn] < 0) {
                if (timeUp()) act(-1); // out of time: out of the auction
            } else if (--wait <= 0) {
                act(callOf(turn));
            }
        } else if (phase == P_PICK) {
            int s = picker();
            if (bot[s] < 0 && picks < P - 1) {
                if (timeUp()) take(free(0, 1)); // out of time: the first tile left
            } else if (--wait <= 0) {
                take(bot[s] < 0 ? free(0, 1) : choose(s));
            }
        } else if (phase == P_SWAP) {
            if (timeUp()) endSwap();
        } else if (phase == P_FORM) {
            if (timeUp()) startGuess(); // out of time: the formula as it stands
        } else if (phase == P_GUESS) {
            if (timeUp()) reveal();
        } else if (phase == P_OPEN) {
            if (--wait > 0) return;
            wait = OPEN_T;
            sound(Sound.MOVE);
            if (++opened < P) return;
            for (int s = 0; s < P; s++) {
                table.say(s, total[s] + "점");
                for (int t = 0; t < P; t++) if (s != t && guess[s][t] != 0 && guess[s][t] == num[t]) table.rumour(who(s) + " " + seat(t) + "의 번호를 맞혔어요");
            }
            phase = P_SUMS;
            wait = SUMS_T;
            sound(hits[0] > hitBy[0] || pts[0] >= LADDER[1] ? Sound.GOOD : Sound.BAD);
        } else if (phase == P_SUMS && --wait <= 0) {
            phase = P_END;
            over = true;
        }
    }

    String round() {
        return (round + 1) + "/" + ROUNDS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (total[s] > total[seat] || total[s] == total[seat] && pts[s] > pts[seat]) p++;
        return p;
    }

    String note(int seat) {
        return total[seat] + "점" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return total[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    /** A sign, drawn (the host font may not have them all), in the colour set, centred on (cx, cy) with arms of {@code r}. */
    static void glyph(Graphics g, int sign, int cx, int cy, int r) {
        if (sign == MUL) {
            for (int i = 0; i < 2; i++) {
                g.drawLine(cx - r + i, cy - r, cx + r + i, cy + r);
                g.drawLine(cx - r + i, cy + r, cx + r + i, cy - r);
            }
            return;
        }
        g.fillRect(cx - r, cy - 1, 2 * r + 1, 2);
        if (sign == ADD) g.fillRect(cx - 1, cy - r, 2, 2 * r + 1);
        if (sign == DIV) {
            g.fillRect(cx - 1, cy - r, 2, 2);
            g.fillRect(cx - 1, cy + r - 1, 2, 2);
        }
    }

    /** A tile: a sign in the game's colour, a number on paper, a seat's own number lit. */
    private void piece(Graphics g, int x, int y, int w, int h, boolean isSign, int v, boolean own) {
        g.setColor(isSign ? Ui.KIND_LIP[AUCTION - 1] : own ? Ui.ACCENT_LIP : Ui.PAPER_DIM);
        g.fillRoundRect(x, y + 2, w, h, 6, 6);
        g.setColor(isSign ? tint() : own ? Ui.ACCENT : Ui.PAPER);
        g.fillRoundRect(x, y, w, h, 6, 6);
        g.setColor(Ui.INK);
        if (isSign) glyph(g, v, x + w / 2, y + h / 2, w >= 24 ? 5 : 3);
        else g.drawString("" + v, x + w / 2, y + (h - lineH) / 2, TC);
    }

    void icon(Graphics g, int cx, int cy) {
        piece(g, cx - 10, cy - 9, 12, 12, true, ADD, false);
        g.setColor(Ui.PAPER_DIM);
        g.fillRoundRect(cx - 1, cy - 2, 12, 12, 6, 6);
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx - 1, cy - 4, 12, 12, 6, 6);
        Pieces.chip(g, cx - 5, cy + 7, 3, Ui.ACCENT);
    }

    /** The tiles seat s holds, beside its face on the strip: its signs on the left, its numbers on the right. */
    private void seatTiles(Graphics g, int s, int top) {
        int[] c = table.cell(s, top);
        for (int r = 0; r < ROUNDS; r++) {
            if (hand[s][r] < 0) continue;
            int x = c[0] + (r % 2 == 0 ? 3 + 7 * r : 50 + 7 * (r - 1));
            piece(g, x, c[1] + 4, 13, 14, r % 2 == 0, tile(s, r), false);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0;
        table.paint(g, top);
        for (int s = 0; s < P; s++) seatTiles(g, s, top);
        int y = Table.boardTop(top), my = Table.mineTop(bottom);
        if (phase >= P_SUMS) paintSums(g, y, w);
        else if (phase == P_OPEN) paintOpen(g, y, w);
        else if (phase == P_GUESS) paintGuess(g, y, w);
        else if (phase == P_FORM && !busy) paintForm(g, y, w);
        else paintRound(g, y, w, me);
        paintMine(g, my, w, me);
        boolean sums = phase >= P_SUMS;
        if (!table.paintOver(g, this, top, bottom, sums ? total : coins, sums ? "점" : "개")) pact.paint(g, Table.boardTop(top), bottom);
    }

    /** The six tiles of the round, and what is going on with them. */
    private void paintRound(Graphics g, int y, int w, boolean me) {
        boolean picking = me && phase == P_PICK && picker() == 0 && picks < P - 1;
        for (int i = 0; i < TILES; i++) {
            int x = 11 + i * 37, h = holder[round][i];
            if (h < 0) {
                piece(g, x, y + 3, 32, 26, round % 2 == 0, offer[round][i], false);
                if (picking && i == cursor) {
                    g.setColor(Ui.ACCENT);
                    frame(g, x - 2, y + 1, 36, 32, 2);
                }
            } else {
                Pieces.hole(g, x, y + 3, 32, 28, null);
                face(g, h, x + 16, y + 17, 7);
            }
        }
        String a, b;
        int color = Ui.SUB;
        if (phase == P_BID) {
            a = high > 0 ? "지금 값 " + high + "개 (" + seat(highSeat) + ")" : "아직 아무도 안 불렀어요";
            b = bot[turn] < 0 ? "내 차례예요" : who(turn) + " 정하고 있어요";
            if (bot[turn] < 0) color = Ui.ACCENT;
        } else if (phase == P_PICK) {
            a = "먼저 고르는 자리는 " + seat(winner);
            b = picking ? "내가 고를 차례예요" : who(picker()) + " 고르고 있어요";
            if (picking) color = Ui.ACCENT;
        } else if (phase == P_SWAP) {
            a = "맞바꾸는 시간이에요";
            b = busy ? "서로 말을 걸고 있어요" : "이번 판 타일을 바꿀 수 있어요";
        } else if (phase == P_FORM) {
            a = "수식을 만들 시간이에요";
            b = "모두 수식을 생각하고 있어요";
        } else {
            a = round % 2 == 0 ? "기호 타일 여섯 개가 나왔어요" : "숫자 타일 여섯 개가 나왔어요";
            b = "모두 값을 따져 보고 있어요";
        }
        g.setColor(Ui.TEXT);
        Arcade.bold(g, a, w / 2, y + 36, TC);
        g.setColor(color);
        g.drawString(b, w / 2, y + 36 + lineH + 1, TC);
        table.paintRumours(g, y + 40 + 2 * lineH, lineH);
    }

    /** The person's formula as it stands, and what it comes to. */
    private void paintForm(Graphics g, int y, int w) {
        int[] p = PERM[arr[0] >> 1];
        boolean flip = (arr[0] & 1) != 0;
        for (int i = 0; i < 5; i++) {
            int x = 14 + i * 44;
            if (i % 2 == 0) piece(g, x, y + 10, 36, 30, false, of(p[i / 2], num[0], tile(0, 1), tile(0, 3)), p[i / 2] == 0);
            else piece(g, x, y + 10, 36, 30, true, tile(0, (i == 1) != flip ? 0 : 2), false);
        }
        int v = valueOf(0), pt = points(v);
        g.setColor(pt == LADDER[0] ? GOOD : pt > 0 ? Ui.TEXT : BAD);
        Arcade.bold(g, "값 " + v + ", " + pt + "점", w / 2, y + 52, TC);
        g.setColor(Ui.SUB);
        g.drawString("곱하기와 나누기를 먼저 셈해요", w / 2, y + 72, TC);
        g.drawString("끝에 소수점 아래는 버려요", w / 2, y + 73 + lineH, TC);
        g.drawString("값이 10 에 가까울수록 좋아요", w / 2, y + 74 + 2 * lineH, TC);
    }

    /** The five others, and the number the person names for each. */
    private void paintGuess(Graphics g, int y, int w) {
        boolean any = false;
        for (int t = 1; t < P; t++) {
            int cx = 24 + (t - 1) * 48;
            boolean on = t == gSeat, kept = spare(0, t) >= 0;
            face(g, t, cx, y + 14, 9);
            g.setColor(on ? Ui.TEXT : Ui.SUB);
            g.drawString(seat(t), cx, y + 27, TC);
            Ui.pill(g, cx - 17, y + 43, 34, lineH + 8, on ? Ui.ACCENT : Ui.RAISED);
            g.setColor(on ? Ui.INK : Ui.TEXT);
            g.drawString(guess[0][t] == 0 ? "?" : "" + guess[0][t], cx, y + 47, TC);
            if (kept) {
                g.setColor(GOOD);
                g.drawString("약속", cx, y + 67, TC);
                any = true;
            }
        }
        g.setColor(Ui.SUB);
        g.drawString("맞히면 3점, 틀려도 잃지 않아요", w / 2, y + 84, TC);
        if (any) g.drawString("약속한 자리를 맞히면 약속을 깨요", w / 2, y + 85 + lineH, TC);
    }

    /** The seats open one after another: the number, the formula, what it is worth. */
    private void paintOpen(Graphics g, int y, int w) {
        for (int s = 0; s < P; s++) {
            int ry = y + 4 + s * 20;
            if (s == 0) Ui.pill(g, 4, ry - 2, w - 8, 20, Ui.RAISED);
            face(g, s, 15, ry + 8, 7);
            if (s >= opened) {
                Pieces.hole(g, 27, ry, 20, 16, null);
                continue;
            }
            piece(g, 27, ry, 20, 15, false, num[s], true);
            int[] p = PERM[arr[s] >> 1];
            boolean flip = (arr[s] & 1) != 0;
            for (int i = 0; i < 5; i++) {
                int x = 54 + i * 19;
                if (i % 2 == 0) piece(g, x, ry, 17, 15, false, of(p[i / 2], num[s], tile(s, 1), tile(s, 3)), p[i / 2] == 0);
                else piece(g, x, ry, 17, 15, true, tile(s, (i == 1) != flip ? 0 : 2), false);
            }
            g.setColor(Ui.TEXT);
            g.drawString("= " + value[s], 152, ry + 2, TL);
            g.setColor(pts[s] == LADDER[0] ? GOOD : pts[s] > 0 ? Ui.TEXT : Ui.SUB);
            g.drawString(pts[s] + "점", w - 8, ry + 2, TR);
        }
    }

    /** The sums: the formula, the numbers named right, the times named, the coins, and the total. */
    private void paintSums(Graphics g, int y, int w) {
        String[] head = {"수식", "맞힘", "들킴", "동전", "합"};
        int[] col = {98, 130, 162, 194, 234};
        g.setColor(Ui.SUB);
        for (int i = 0; i < 5; i++) g.drawString(head[i], col[i], y + 2, TR);
        for (int s = 0; s < P; s++) {
            int ry = y + 18 + s * 18;
            if (s == 0) Ui.pill(g, 4, ry - 2, w - 8, 17, Ui.RAISED);
            face(g, s, 14, ry + 6, 6);
            g.setColor(Ui.TEXT);
            g.drawString(seat(s), 25, ry, TL);
            g.drawString("" + pts[s], col[0], ry, TR);
            g.setColor(hits[s] > 0 ? GOOD : Ui.SUB);
            g.drawString("" + HIT * hits[s], col[1], ry, TR);
            g.setColor(hitBy[s] > 0 ? BAD : Ui.SUB);
            g.drawString("" + HIT * hitBy[s], col[2], ry, TR);
            g.setColor(Ui.TEXT);
            g.drawString("" + coins[s] * coinWorth, col[3], ry, TR);
            Arcade.bold(g, total[s] + "점", col[4], ry, TR);
        }
    }

    /** What is the person's: its number, its tiles, its coins, and what the keys do now. */
    private void paintMine(Graphics g, int my, int w, boolean me) {
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 번호", 30, my + 6, TL);
        if (me || phase >= P_OPEN) piece(g, 76, my + 4, 22, 15, false, num[0], true);
        for (int r = 0; r < ROUNDS; r++) {
            if (hand[0][r] < 0) Pieces.hole(g, 106 + r * 21, my + 4, 19, 16, null);
            else piece(g, 106 + r * 21, my + 4, 19, 15, r % 2 == 0, tile(0, r), false);
        }
        Pieces.chip(g, 199, my + 12, 5, Ui.ACCENT);
        g.setColor(Ui.TEXT);
        g.drawString(coins[0] + "개", w - 10, my + 6, TR);
        String a = null, keys = "9 점수판  0 소문";
        boolean mine = false;
        if (phase == P_BID && me && turn == 0) {
            a = myBid + "개를 부를까요 (가진 동전 " + coins[0] + "개)";
            keys = "2 8 값  5 부르기  # 빠지기";
            mine = true;
        } else if (phase == P_BID) {
            a = in[0] ? "더 부르거나 빠질 차례를 기다려요" : "이번 경매에서 빠졌어요";
        } else if (phase == P_PICK && me && picker() == 0 && picks < P - 1) {
            a = "남은 타일에서 하나를 골라요";
            keys = "4 6 타일  5 고르기";
            mine = true;
        } else if (phase == P_PICK) {
            a = hand[0][round] < 0 ? "내 차례를 기다려요" : "타일을 골랐어요";
        } else if (phase == P_SWAP && me && !busy) {
            a = "말 걸기 " + pact.talks + "번 남았어요";
            keys = "* 말 걸기  5 넘어가기  9 점수판";
            mine = true;
        } else if (phase == P_FORM && me && !busy) {
            a = "타일 다섯 개를 모두 써요";
            keys = "4 6 숫자 자리  2 8 기호 자리  5 정하기";
            mine = true;
        } else if (phase == P_GUESS) {
            a = "남의 번호를 짐작해 보세요";
            keys = "4 6 누구  2 8 번호  5 다 정했어요";
            mine = true;
        } else if (phase == P_OPEN) {
            a = "번호와 수식을 열어요";
        } else if (phase >= P_SUMS) {
            a = "내 점수는 " + total[0] + "점이에요";
        }
        if (a != null) {
            g.setColor(Ui.TEXT);
            g.drawString(a, w / 2, my + 24, TC);
        }
        g.setColor(mine ? Ui.ACCENT : Ui.SUB);
        g.drawString(keys, w / 2, my + 41, TC);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "저마다 1 부터 12 가운데", "나만 아는 번호가 하나 있어요", "네 판 동안 기호 둘과 숫자 둘을", "얻어서 내 번호와 함께", "값이 10 인 수식을 만들어요"},
            {"먼저 고를 권리", "판마다 타일 여섯 개가 나와요", "차례로 동전을 더 많이 부르거나", "빠져요. 끝까지 남은 사람만", "부른 동전을 내고 먼저 골라요", "그다음은 자리 순서를 거꾸로", "돌며 하나씩 골라요"},
            {"수식과 점수", "숫자 셋과 기호 둘을 다 써요", "곱하기와 나누기를 먼저 셈하고", "끝에 소수점 아래는 버려요", "값이 10 이면 20점이고", "멀어질수록 점수가 줄어요"},
            {"맞바꾸기와 약속", "고른 뒤에 두 번 말을 걸어요", "이번 판 타일을 서로 바꾸거나", "동전을 얹어 바꾸자고 해요", "서로 번호를 안 맞히기로", "약속할 수도 있어요", "약속을 깨는 친구도 있어요"},
            {"번호 맞히기", "수식을 정한 뒤에", "남의 번호를 짐작해 적어요", "맞히면 한 명에 3점을 얻고", "들킨 사람은 3점을 잃어요", "남은 동전은 하나에 " + coinWorth + "점이에요"},
            {"키와 시간", "경매는 2 8 값, 5 부르기, # 빠지기", "고를 때는 4 6 타일, 5 고르기", "수식은 4 6 숫자, 2 8 기호, 5", "* 말 걸기, 9 점수판, 0 소문", "시간이 다 되면 경매에서 빠지고", "맨 왼쪽 타일을 골라요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 2) return 0;
        String[] at = {"10", "9 11", "8 12", "7 13", "6 14", "5 15"};
        for (int i = 0; i < LADDER.length; i++) {
            int x = cx - 111 + i * 37;
            Ui.panel(g, x, y, 35, 36);
            g.setColor(Ui.TEXT);
            g.drawString(at[i], x + 17, y + 4, TC);
            g.setColor(Ui.ACCENT);
            g.drawString(LADDER[i] + "점", x + 17, y + 19, TC);
        }
        return 40;
    }
}
