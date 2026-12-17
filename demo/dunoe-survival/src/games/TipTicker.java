/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 귀띔 시세판 (G65), the person and seven bots. Five shops have fifteen shares each, at 2,000 a share to begin
 * with, and everyone has 10,000. There are two rounds of twelve times. At each time everyone trades once, one
 * seat after another, and then every price moves by 100 to 800, up or down (never under 100). How the prices
 * will move is settled before the game begins, and nobody is shown it. What a seat has is tips: a tip says of
 * one time and one shop whether its price goes up or down then, never the size of the move. Each round twenty-four tips
 * are dealt, three to every two seats next to each other, so a seat knows six: three with the seat before it,
 * three with the seat after it. A seat holds seven shares of a shop at the most. Whoever is worth most (money
 * and shares at the last prices) wins.
 *
 * It sits on the shared table of many (Table.java) and uses promises (Pact.java), three times of speaking a
 * round: 「귀띔 맞바꿔요」. The two of a swap each give the other one tip they hold and the other does not, the
 * soonest one, and either may give it false (the same time and shop, the other way). A false tip is found out
 * when its time comes: from then on the two never swap again in this game, and when both tips of the swap have
 * had their time the promise is settled as kept or broken (Pact.settle: trust, and a loyal seat's grudge).
 *
 * What is hidden: the moves to come and the tips of other seats. What is public: the prices, the shares left on
 * the market, and what each seat traded at this time (its biggest trade is on the seat strip). A bot's trade
 * (trade()) reads the prices, its own money and shares, the tips it holds (signal() reads the schedule at those
 * cells and nowhere else), what it was told, and what the seats before it did at this time. 쉬움 believes all it
 * is told and now and then buys at random. 보통 weighs what it was told by how far it trusts the teller and
 * goes back to money when it knows nothing. 어려움 also reads the seats that traded before it: a seat that
 * buys a lot knows something.
 *
 * Unlike the plan's G65 section: a time is the trade first and then the move (so that a tip about the first
 * time can be used); the seats trade in turn, the first seat moving one on every time, and a trade is done at
 * once at the price shown; the times are numbered within a round; # and 0 are the game's keys here (sell, my
 * tips), so the score board is on 9 and the rumours on 7.
 */

import javax.microedition.lcdui.Graphics;

final class TipTicker extends Game implements Pact.Host {
    static final int P = 8, SHOPS = 5, ROUNDS = 2, TIMES = 12, SHARES = 15, CAP = 7, START = 2000, FLOOR = 100, MONEY = 10000;
    /** Tips a round, how many two neighbours share, the times of speaking a round, how many told tips a seat keeps a round. */
    static final int TIPS = 24, PAIR = 3, TALKS = 3, HEARD = 16;
    static final String[] SHOP = {"꿀집", "찻집", "솜집", "귤집", "밤집"}, MARK = {"꿀", "차", "솜", "귤", "밤"};
    static final int P_DEAL = 0, P_TRADE = 1, P_MOVE = 2, P_BREAK = 3, P_END = 4;
    /** Ticks: the person's trade, the prices moving (one shop every STEP_T, then a rest), the pause between the rounds. */
    static final int TRADE_T = 100, MOVE_T = 32, STEP_T = 4, BREAK_T = 30;
    /** A swap's first argument: who gives what. A bot's word is its temperament's; the person says which. */
    static final int BOT = 0, TRUE = 1, LIE = 2;
    /** Bots offer swaps at every third time, and leave this many promises of Pact.MAX for the person. */
    static final int BOT_EVERY = 3, ROOM = 10;
    /** From this time of the last round on there is no dealing again to lose: a reckoning seat lies. */
    static final int LATE = 8;
    /** A bot's reckoning: its own tip, a told one (plus trust), when it buys, when it buys all it can, a buy that says something. */
    static final int OWN_W = 8, TOLD_W = 2, EASY_W = 4, BUY_AT = 2, STRONG = 6, BIG = 4;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** Hidden: how every price moves, round by round, time by time. */
    final int[][][] move = new int[ROUNDS][TIMES][SHOPS];
    /** The tips of each round: the time and the shop. Tip i is held by seat i / PAIR and the seat after it. */
    final int[][] tipT = new int[ROUNDS][TIPS], tipK = new int[ROUNDS][TIPS];
    /** The prices, what they were before the last move, the shares left on the market. */
    final int[] price = new int[SHOPS], was = new int[SHOPS], market = new int[SHOPS];
    final int[] money = new int[P];
    /** Per seat: its shares, and what it traded at this time (bought more than sold = positive). */
    final int[][] own = new int[P][SHOPS], did = new int[P][SHOPS];
    /** caught[r][g]: seat r has found seat g to have given it a false tip. The two never swap again. */
    final boolean[][] caught = new boolean[P][P];
    /**
     * What a swap handed over: half[p][0] is what the asker gave, half[p][1] what the asked gave. -1 = nothing; else the
     * tip's number, bit 5 = it was told as going up, bits 6 ~ 7 = 1 found true, 2 found false. halfRound: the round it is of.
     */
    final int[][] half = new int[Pact.MAX][2];
    final int[] halfRound = new int[Pact.MAX];
    /** What each seat was told this round: promise x 2 + side. given[g][r]: the tips g has given r this round, a bit each. */
    final int[][] heard = new int[P][HEARD];
    final int[] heardN = new int[P];
    final int[][] given = new int[P][P];
    /** For the checks only: a muted seat makes and takes no offers. Not reset by begin(). */
    final boolean[] mute = new boolean[P];
    /** The round and the time within it (0 ~ 11), the seat that trades first at this time and how many have traded, ticks to wait, shops whose move is shown. */
    int phase, round, when, first, turnAt, wait, shown;
    /** The person's cursor: the shop and how many shares. Its tip list is up. A line for the person, and how it is coloured. */
    int ck, cq, noticeTone;
    boolean dealt, tipsUp;
    String notice;

    int id() {
        return 65;
    }

    int tags() {
        return tags(AUCTION, 0, BUNDLE2);
    }

    String name() {
        return "귀띔 시세판";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[AUCTION - 1]);
        g.fillRect(cx - 9, cy + 3, 4, 6);
        g.fillRect(cx - 3, cy - 1, 4, 10);
        g.fillRect(cx + 3, cy - 5, 4, 14);
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx - 10, cy - 10, 10, 7, 3, 3);
        g.setColor(Ui.INK);
        g.fillRect(cx - 8, cy - 7, 6, 1);
    }

    void begin() {
        table.clear();
        pact.begin();
        int[] p = new int[SHOPS], cell = new int[TIMES * SHOPS];
        boolean[] real = new boolean[TIMES * SHOPS];
        for (int k = 0; k < SHOPS; k++) p[k] = START;
        for (int r = 0; r < ROUNDS; r++) {
            for (int t = 0; t < TIMES; t++) {
                for (int k = 0; k < SHOPS; k++) {
                    int m = (rnd.nextInt(8) + 1) * 100;
                    if ((rnd.nextInt(1000) & 1) == 0) m = -m;
                    move[r][t][k] = m;
                    int q = Math.max(FLOOR, p[k] + m);
                    real[t * SHOPS + k] = q != p[k]; // a price that sits on the floor and is to fall does not move: no tip is about that
                    p[k] = q;
                }
            }
            for (int i = 0; i < cell.length; i++) cell[i] = i;
            for (int i = cell.length - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), c = cell[i];
                cell[i] = cell[j];
                cell[j] = c;
            }
            int n = 0;
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < cell.length && n < TIPS; i++) {
                    if (real[cell[i]] != (pass == 0)) continue;
                    tipT[r][n] = cell[i] / SHOPS;
                    tipK[r][n++] = cell[i] % SHOPS;
                }
            }
        }
        for (int s = 0; s < P; s++) {
            money[s] = MONEY;
            heardN[s] = 0;
            for (int k = 0; k < SHOPS; k++) own[s][k] = did[s][k] = 0;
            for (int o = 0; o < P; o++) {
                caught[s][o] = false;
                given[s][o] = 0;
            }
            for (int i = 0; i < HEARD; i++) heard[s][i] = 0;
        }
        for (int k = 0; k < SHOPS; k++) {
            price[k] = was[k] = START;
            market[k] = SHARES;
        }
        for (int i = 0; i < Pact.MAX; i++) {
            half[i][0] = half[i][1] = -1;
            halfRound[i] = 0;
        }
        round = when = ck = wait = shown = noticeTone = 0;
        cq = 1;
        tipsUp = false;
        notice = null;
        startStep();
    }

    /** A time begins: whoever put an answer off answers, the bots deal among themselves, and the seats before the person trade. */
    private void startStep() {
        for (int s = 0; s < P; s++) {
            table.say(s, null);
            for (int k = 0; k < SHOPS; k++) did[s][k] = 0;
        }
        first = (round * TIMES + when) % P;
        turnAt = 0;
        dealt = false;
        phase = P_DEAL;
        clockOff();
        table.lit(-1);
        pact.phase(when == 0 ? TALKS : pact.talks);
        busy = true;
    }

    private void clockOff() {
        time = full = 0;
    }

    /** The bots' job: their swaps among themselves, then one seat's trade a call, in the order of this time, up to the person. */
    boolean think() {
        if (!dealt) {
            dealt = pact.think();
            return false;
        }
        if (turnAt < P) {
            int s = (first + turnAt) % P;
            if (bot[s] < 0) { // the person's turn: the job rests until it is done
                phase = P_TRADE;
                clock(TRADE_T);
                table.lit(0);
                return true;
            }
            trade(s);
            turnAt++;
            return false;
        }
        toMove();
        return true;
    }

    // ---- tips ----
    /** Whether seat {@code s} is dealt tip {@code i}: tip i is of seat i / PAIR and the seat after it. */
    static boolean holds(int s, int i) {
        return i / PAIR == s || (i / PAIR + 1) % P == s;
    }

    /** The {@code j}th of the six tips seat {@code s} is dealt: three with the seat after it, three with the seat before. */
    static int mine(int s, int j) {
        return (j < PAIR ? s : (s + P - 1) % P) * PAIR + j % PAIR;
    }

    /** What tip {@code i} of round {@code r} says: up. Only a seat that holds the tip reads this (and the game, when its time has come). */
    boolean up(int r, int i) {
        return move[r][tipT[r][i]][tipK[r][i]] > 0;
    }

    /** The tip seat {@code g} would give seat {@code r} now: its soonest one still to come that r does not hold and was not given by g; -1 = none. */
    int giveable(int g, int r) {
        int best = -1;
        for (int j = 0; j < 2 * PAIR; j++) {
            int i = mine(g, j);
            if (tipT[round][i] < when || (given[g][r] >> i & 1) != 0 || holds(r, i)) continue;
            if (best < 0 || tipT[round][i] < tipT[round][best]) best = i;
        }
        return best;
    }

    static boolean done(int h) {
        return h < 0 || h >> 6 != 0;
    }

    static boolean lie(int h) {
        return h >= 0 && h >> 6 == 2;
    }

    /** The seat that gave what {@code ref} (promise x 2 + side) points at. */
    int giver(int ref) {
        return (ref & 1) == 0 ? pact.from[ref >> 1] : pact.to[ref >> 1];
    }

    private void give(int p, int side) {
        int g = side == 0 ? pact.from[p] : pact.to[p], r = side == 0 ? pact.to[p] : pact.from[p], i = giveable(g, r);
        if (i < 0 || heardN[r] == HEARD) return;
        boolean truth = pact.person(g) ? side == 1 || Pact.a(pact.offer[p]) != LIE : pact.keeps(p, g);
        half[p][side] = i | (up(round, i) == truth ? 1 : 0) << 5;
        given[g][r] |= 1 << i;
        heard[r][heardN[r]++] = p * 2 + side;
    }

    private String words(int r, int i, boolean up) {
        return (tipT[r][i] + 1) + "때 " + SHOP[tipK[r][i]] + (up ? " 오름" : " 내림");
    }

    private void tell(String text, int tone) {
        notice = text;
        noticeTone = tone;
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (phase != P_DEAL && phase != P_TRADE || from == to || mute[from] || mute[to] || caught[from][to] || caught[to][from]) return 0;
        if (heardN[from] >= HEARD || heardN[to] >= HEARD || giveable(from, to) < 0 || giveable(to, from) < 0) return 0;
        if (pact.person(from)) {
            out[0] = Pact.offer(Pact.SWAP, TRUE, 0);
            out[1] = Pact.offer(Pact.SWAP, LIE, 0);
            return 2;
        }
        if (when % BOT_EVERY != 0 || pact.np >= Pact.MAX - ROOM) return 0;
        out[0] = Pact.offer(Pact.SWAP, BOT, 0);
        return 1;
    }

    /**
     * A true tip for a tip is worth the tip, and one more while there is time to deal with that seat again. A false one is
     * worth the tip and the other's loss. So a reckoning seat tells the truth until the last third of the last round.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        boolean more = round < ROUNDS - 1 || when < LATE;
        return keep ? 1 + (more ? 1 : 0) : 2;
    }

    public void apply(int p) {
        halfRound[p] = round;
        give(p, 0);
        give(p, 1);
        for (int side = 0; side < 2; side++) { // what the person was given goes on its band
            int r = side == 0 ? pact.to[p] : pact.from[p], h = half[p][side];
            if (pact.person(r) && h >= 0) tell(seat(giver(p * 2 + side)) + ": " + words(round, h & 31, (h >> 5 & 1) != 0), 1);
        }
    }

    public String say(int offer, int told) {
        return Pact.a(offer) == LIE ? "거짓 귀띔과 맞바꿔요" : Pact.a(offer) == TRUE ? "참 귀띔과 맞바꿔요" : "귀띔 맞바꿔요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- trading ----
    /** Seat {@code s} buys up to {@code q} shares of shop {@code k}: as many as it may hold, as the market has, as it can pay. Returns how many. */
    int buy(int s, int k, int q) {
        q = Math.min(Math.min(q, CAP - own[s][k]), Math.min(market[k], money[s] / price[k]));
        if (q <= 0) return 0;
        own[s][k] += q;
        market[k] -= q;
        money[s] -= q * price[k];
        did[s][k] += q;
        return q;
    }

    int sell(int s, int k, int q) {
        q = Math.min(q, own[s][k]);
        if (q <= 0) return 0;
        own[s][k] -= q;
        market[k] += q;
        money[s] += q * price[k];
        did[s][k] -= q;
        return q;
    }

    int worth(int s) {
        int v = money[s];
        for (int k = 0; k < SHOPS; k++) v += own[s][k] * price[k];
        return v;
    }

    /** The seat's turn is over: its biggest trade of this time goes on its seat. */
    private void shout(int s) {
        int k = -1;
        for (int i = 0; i < SHOPS; i++) if (did[s][i] != 0 && (k < 0 || Math.abs(did[s][i]) > Math.abs(did[s][k]))) k = i;
        table.say(s, k < 0 ? "쉼" : did[s][k] > 0 ? MARK[k] + "+" + did[s][k] : MARK[k] + -did[s][k] + "팖");
    }

    /**
     * What seat {@code s} makes of time {@code t}, shop by shop, into {@code out}: its own tips, what it was told (쉬움
     * believes it; the others by their trust in the teller, and nothing from a seat they caught lying) and, for 어려움
     * with {@code crowd}, what the seats before it did at this time. It reads nothing else.
     */
    void signal(int s, int t, int lvl, boolean crowd, int[] out) {
        for (int k = 0; k < SHOPS; k++) out[k] = 0;
        for (int j = 0; j < 2 * PAIR; j++) {
            int i = mine(s, j);
            if (tipT[round][i] == t) out[tipK[round][i]] += up(round, i) ? OWN_W : -OWN_W;
        }
        for (int j = 0; j < heardN[s]; j++) {
            int ref = heard[s][j], h = half[ref >> 1][ref & 1], i = h & 31, g = giver(ref);
            if (tipT[round][i] != t) continue;
            int w = lvl == EASY ? EASY_W : caught[s][g] ? 0 : Math.max(0, TOLD_W + pact.trust[s][g]);
            out[tipK[round][i]] += (h >> 5 & 1) != 0 ? w : -w;
        }
        if (!crowd || lvl != HARD) return;
        for (int a = 0; a < turnAt; a++) {
            int o = (first + a) % P;
            for (int k = 0; o != s && k < SHOPS; k++) out[k] += did[o][k] >= BIG ? 3 : did[o][k] > 0 ? 1 : did[o][k] < 0 ? -1 : 0;
        }
    }

    /** Bot {@code s} trades: it sells what it thinks will fall (and, above 쉬움, what it knows nothing about), then buys what it thinks will rise, the surest first. */
    void trade(int s) {
        int lvl = bot[s] < 0 ? level() : bot[s], r = rnd.nextInt(1000);
        int[] now = new int[SHOPS], next = new int[SHOPS];
        signal(s, when, lvl, true, now);
        if (when + 1 < TIMES) signal(s, when + 1, lvl, false, next);
        for (int k = 0; k < SHOPS; k++)
            if (own[s][k] > 0 && (now[k] <= -BUY_AT || now[k] < BUY_AT && lvl != EASY && next[k] < BUY_AT)) sell(s, k, own[s][k]);
        boolean any = false;
        for (int n = 0; n < SHOPS; n++) {
            int k = -1;
            for (int i = 0; i < SHOPS; i++) if (now[i] >= BUY_AT && (k < 0 || now[i] > now[k])) k = i;
            if (k < 0) break;
            any = true;
            buy(s, k, now[k] >= STRONG ? CAP : now[k] >= EASY_W ? 5 : 3);
            now[k] = 0;
        }
        if (!any && lvl == EASY && r < 250) buy(s, r % SHOPS, 1 + r / SHOPS % 3);
        shout(s);
    }

    /** The person's turn is over: the seats after it trade, then the prices move. */
    private void endTurn() {
        if (phase != P_TRADE) return;
        shout(0);
        notice = null;
        if (pact.ui == Pact.U_SEAT || pact.ui == Pact.U_OFFER) pact.ui = Pact.U_NONE; // the clock ran out in the middle of 말 걸기: it shuts
        turnAt++;
        phase = P_DEAL;
        clockOff();
        table.lit(-1);
        busy = true;
    }

    /** Everyone has traded: the prices move, one shop after another on screen. */
    private void toMove() {
        for (int k = 0; k < SHOPS; k++) {
            was[k] = price[k];
            price[k] = Math.max(FLOOR, price[k] + move[round][when][k]);
        }
        phase = P_MOVE;
        wait = MOVE_T;
        shown = 0;
        sound(Sound.MOVE);
    }

    /** The time is past: every tip about it that was handed over is held against what happened, and a swap whose two tips are both past is settled. */
    private void judge() {
        for (int p = 0; p < pact.np; p++) {
            if (halfRound[p] != round) continue;
            for (int side = 0; side < 2; side++) {
                int h = half[p][side];
                if (h < 0 || h >> 6 != 0 || tipT[round][h & 31] != when) continue;
                boolean truth = ((h >> 5 & 1) != 0) == up(round, h & 31);
                half[p][side] = h | (truth ? 1 : 2) << 6;
                int g = giver(p * 2 + side), r = side == 0 ? pact.to[p] : pact.from[p];
                if (!truth) caught[r][g] = true;
                if (pact.person(r)) {
                    tell(seat(g) + " 귀띔은 " + (truth ? "참" : "거짓"), truth ? 2 : 3);
                    sound(truth ? Sound.GOOD : Sound.BAD);
                }
            }
            if (pact.state[p] == Pact.LIVE && done(half[p][0]) && done(half[p][1])) pact.settle(p, !lie(half[p][0]), !lie(half[p][1]));
        }
    }

    private void next() {
        if (when < TIMES - 1) {
            when++;
            startStep();
        } else if (round < ROUNDS - 1) {
            round++;
            when = 0;
            for (int s = 0; s < P; s++) { // a new round: every tip of the last one has had its time, and so has all that was told of them
                heardN[s] = 0;
                for (int o = 0; o < P; o++) given[s][o] = 0;
            }
            phase = P_BREAK;
            wait = BREAK_T;
            tell("새 귀띔을 받았어요", 1);
        } else {
            phase = P_END;
            over = true;
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_TRADE && pact.ui == Pact.U_IN) { // a bot's offer is up: 5 takes it, # turns it down
            pact.key(code, act);
            return;
        }
        if (table.scores) {
            if (code == '9' || code == '#') table.key('#');
            return;
        }
        if (table.all) {
            if (code == '7' || code == '0') table.key('0');
            return;
        }
        if (tipsUp) {
            if (code == '0') tipsUp = false;
            return;
        }
        if (phase == P_TRADE && pact.key(code, act)) return;
        if (code == '9') {
            table.key('#');
        } else if (code == '7') {
            table.key('0');
        } else if (code == '0') {
            tipsUp = true;
        } else if (phase != P_TRADE) {
            return;
        } else if (act == SOFT || code == '3') {
            endTurn();
        } else if (act == UP || act == DOWN) {
            ck = (ck + (act == UP ? SHOPS - 1 : 1)) % SHOPS;
            sound(Sound.MOVE);
        } else if (act == LEFT || act == RIGHT) {
            cq = Math.max(1, Math.min(CAP, cq + (act == LEFT ? -1 : 1)));
            sound(Sound.MOVE);
        } else if (act == FIRE) {
            int q = buy(0, ck, cq);
            tell(q > 0 ? SHOP[ck] + " " + q + "주 샀어요" : "살 수 없어요", q > 0 ? 2 : 3);
            sound(q > 0 ? Sound.GOOD : Sound.BAD);
        } else if (code == '#') {
            int q = sell(0, ck, cq);
            tell(q > 0 ? SHOP[ck] + " " + q + "주 팔았어요" : "팔 것이 없어요", q > 0 ? 2 : 3);
            sound(q > 0 ? Sound.GOOD : Sound.BAD);
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_TRADE) {
            if (timeUp()) endTurn(); // out of time: no trade
        } else if (phase == P_MOVE) {
            wait--;
            shown = Math.min(SHOPS, (MOVE_T - wait) / STEP_T);
            if (wait == 0) {
                judge();
                next();
            }
        } else if (phase == P_BREAK && --wait == 0) {
            startStep();
        }
    }

    String soft() {
        return phase == P_TRADE && bot[0] < 0 ? "다음 때" : null;
    }

    String round() {
        return (round + 1) + "부 " + (when + 1) + "/" + TIMES;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (worth(s) > worth(seat)) p++;
        return p;
    }

    String note(int seat) {
        return worth(seat) + "냥" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return worth(0);
    }

    String scoreText(int v) {
        return "재산 " + v + "냥";
    }

    // ---- painting ----
    private static void arrow(Graphics g, int cx, int cy, boolean up) {
        g.setColor(up ? GOOD : BAD);
        if (up) g.fillTriangle(cx - 4, cy + 3, cx + 4, cy + 3, cx, cy - 4);
        else g.fillTriangle(cx - 4, cy - 3, cx + 4, cy - 3, cx, cy + 4);
    }

    /** What the person knows of shop {@code k} at this time: 0 nothing; else +-1 its own tip, +-(2 + the teller's seat) what it was told. */
    private int known(int k) {
        for (int j = 0; j < 2 * PAIR; j++) {
            int i = mine(0, j);
            if (tipT[round][i] == when && tipK[round][i] == k) return up(round, i) ? 1 : -1;
        }
        for (int j = heardN[0] - 1; j >= 0; j--) {
            int ref = heard[0][j], h = half[ref >> 1][ref & 1];
            if (tipT[round][h & 31] == when && tipK[round][h & 31] == k) return (2 + giver(ref)) * ((h >> 5 & 1) != 0 ? 1 : -1);
        }
        return 0;
    }

    private static int tone(int t) {
        return t == 1 ? Ui.ACCENT : t == 2 ? GOOD : t == 3 ? BAD : Ui.SUB;
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, trading = me && phase == P_TRADE, before = phase == P_DEAL || phase == P_TRADE;
        table.paint(g, top);
        int y = Table.boardTop(top) + 1, my = Table.mineTop(bottom);
        g.setColor(Ui.SUB);
        g.drawString("가게", 12, y, TL);
        g.drawString("값", 84, y, TR);
        g.drawString("귀띔", 140, y, TC);
        g.drawString("내 것", 196, y, TR);
        g.drawString("시장", 232, y, TR);
        for (int k = 0; k < SHOPS; k++) {
            int ry = y + 13 + k * 22, ty = ry + 4;
            boolean cur = trading && k == ck && !pact.talking(), open = phase != P_MOVE || k < shown;
            Ui.pill(g, 4, ry, w - 8, 20, cur ? Ui.RAISED : Ui.CARD);
            if (cur) {
                g.setColor(Ui.ACCENT);
                g.fillRect(4, ry + 3, 3, 14);
            }
            g.setColor(Ui.TEXT);
            Arcade.bold(g, SHOP[k], 12, ty, TL);
            int d = open ? price[k] - was[k] : 0;
            g.setColor(Ui.TEXT);
            g.drawString("" + (open ? price[k] : was[k]), 84, ty, TR);
            if (d != 0) {
                arrow(g, 92, ry + 10, d > 0);
                g.drawString("" + Math.abs(d), 98, ty, TL);
            }
            int know = me && before ? known(k) : 0;
            if (know != 0) { // what I know of this time: my own tip in bold, a told one with the teller's face
                if (Math.abs(know) > 1) face(g, Math.abs(know) - 2, 123, ry + 10, 5);
                g.setColor(know > 0 ? GOOD : BAD);
                if (Math.abs(know) > 1) g.drawString(know > 0 ? "오름" : "내림", 142, ty, TC);
                else Arcade.bold(g, know > 0 ? "오름" : "내림", 140, ty, TC);
            }
            g.setColor(own[0][k] > 0 ? Ui.TEXT : Ui.SUB);
            g.drawString(own[0][k] + "주", 196, ty, TR);
            g.setColor(Ui.SUB);
            g.drawString(market[k] + "주", 232, ty, TR);
        }
        // what is the person's: the money, the twelve times, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 16, my + 10, 6);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "돈 " + money[0] + "냥", 28, my + 4, TL);
        g.setColor(notice != null ? tone(noticeTone) : Ui.SUB);
        g.drawString(notice != null ? notice : "재산 " + worth(0) + "냥", w - 10, my + 4, TR);
        for (int t = 0; t < TIMES; t++) {
            boolean tip = false;
            for (int j = 0; me && j < 2 * PAIR; j++) tip |= tipT[round][mine(0, j)] == t;
            g.setColor(t < when || t == when && !before ? Ui.LINE : t == when ? Ui.ACCENT : tip ? tint() : Ui.RAISED);
            g.fillRect(12 + t * 18, my + 19, 16, 6);
        }
        String a, b = "0 귀띔  9 점수  7 소문";
        int color = Ui.SUB;
        if (trading) {
            a = "2 8 가게  4 6 수량 " + cq + "  5 사기  # 팔기";
            b = "* 말 걸기 " + pact.talks + "번  0 귀띔  9 점수  3 다음";
            color = Ui.ACCENT;
        } else if (phase == P_MOVE) {
            a = "값이 움직여요";
        } else if (phase == P_BREAK) {
            a = "둘째 라운드를 시작해요";
        } else if (phase == P_END) {
            a = "장이 끝났어요";
        } else {
            a = "친구들이 거래하고 있어요";
        }
        g.setColor(color);
        g.drawString(a, w / 2, my + 28, TC);
        g.setColor(Ui.SUB);
        g.drawString(b, w / 2, my + 42, TC);
        if (table.scores) {
            int[] v = new int[P];
            for (int s = 0; s < P; s++) v[s] = worth(s);
            table.paintOver(g, this, top, bottom, v, "냥");
        } else if (!table.paintOver(g, this, top, bottom, null, "")) {
            if (tipsUp) paintTips(g, top, bottom);
            pact.paint(g, Table.boardTop(top), bottom); // the talk stays under the seats it is with
        }
    }

    /** The person's tips of this round: the six it was dealt in the order of their times, then what it was told and by whom. */
    private void paintTips(Graphics g, int top, int bottom) {
        int x = 8, w = Table.WIDTH - 16, y = top + 2, h = bottom - top - 8, rh = lineH + 2, ry = y + lineH + 12;
        Ui.pill(g, x - 2, y - 2, w + 4, h + 7, Ui.LINE);
        Ui.card(g, x, y, w, h);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 귀띔", Table.WIDTH / 2, y + 6, TC);
        boolean[] used = new boolean[2 * PAIR];
        for (int n = 0; n < 2 * PAIR; n++, ry += rh) {
            int j = -1;
            for (int c = 0; c < 2 * PAIR; c++) if (!used[c] && (j < 0 || tipT[round][mine(0, c)] < tipT[round][mine(0, j)])) j = c;
            used[j] = true;
            int i = mine(0, j), t = tipT[round][i];
            boolean past = t < when || t == when && phase >= P_MOVE;
            g.setColor(past ? Ui.FAINT : t == when ? Ui.ACCENT : Ui.TEXT);
            g.drawString(words(round, i, up(round, i)), Table.WIDTH / 2, ry, TC);
        }
        g.setColor(Ui.SUB);
        g.drawString(heardN[0] == 0 ? "들은 귀띔은 아직 없어요" : "들은 귀띔", Table.WIDTH / 2, ry + 2, TC);
        ry += rh + 2;
        for (int j = Math.max(0, heardN[0] - 8); j < heardN[0]; j++, ry += rh) {
            int ref = heard[0][j], hh = half[ref >> 1][ref & 1];
            g.setColor(hh >> 6 == 1 ? GOOD : hh >> 6 == 2 ? BAD : tipT[round][hh & 31] == when ? Ui.ACCENT : Ui.TEXT);
            g.drawString(seat(giver(ref)) + ": " + words(round, hh & 31, (hh >> 5 & 1) != 0) + (hh >> 6 == 1 ? " 참" : hh >> 6 == 2 ? " 거짓" : ""), Table.WIDTH / 2, ry, TC);
        }
        g.setColor(Ui.SUB);
        g.drawString("0 을 누르면 닫혀요", Table.WIDTH / 2, y + h - lineH - 6, TC);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "가게 다섯 곳의 주식을 사고팔아요", "돈 10000냥으로 시작해요", "값은 때마다 오르거나 내려요", "두 라운드 스물네 때가 지나고", "돈과 주식 값을 더한 재산이", "가장 많으면 이겨요"},
            {"귀띔", "라운드마다 귀띔 여섯 개를 받아요", "몇째 때 어느 가게 값이", "오르는지 내리는지 알려 줘요", "셋은 앞자리 친구와 같이 알고", "셋은 뒷자리 친구와 같이 알아요", "받은 귀띔은 모두 참말이에요"},
            {"거래", "때마다 한 자리씩 차례로 거래해요", "먼저 한 친구의 거래가 보여요", "한 가게 주식은 7주까지 가져요", "가게마다 주식은 15주뿐이에요", "모두 거래하면 값이 움직여요", "값은 100냥 아래로 안 내려가요"},
            {"말 걸기", "라운드마다 세 번 말을 걸어요", "귀띔을 하나씩 맞바꿔요", "참 귀띔을 줄 수도 있고", "거짓 귀띔을 줄 수도 있어요", "거짓말은 그 때가 오면 들켜요", "들키면 그 친구와는 못 바꿔요"},
            {"키와 시간", "2 8 가게, 4 6 수량", "5 사기, # 팔기", "3 이나 왼쪽 키는 다음 때", "* 말 걸기, 0 내 귀띔", "9 점수판, 7 소문", "거래 시간은 10초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        Ui.panel(g, cx - 104, y, 208, 22);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, SHOP[0], cx - 96, y + 5, TL);
        g.setColor(Ui.TEXT);
        g.drawString("2000", cx - 30, y + 5, TR);
        arrow(g, cx - 20, y + 11, true);
        g.drawString("300", cx - 14, y + 5, TL);
        g.setColor(GOOD);
        Arcade.bold(g, "3때 오름", cx + 60, y + 5, TC);
        return 26;
    }
}
