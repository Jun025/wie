/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 값 눈치 보기 (G80): the person and two rivals, and five guests who are not ranked. The guests have each put a
 * price on ten things (our list: five sorts, two things of each). A guest's liking for a sort is one of three
 * (관심 없어요, 그저 그래요, 아주 좋아해요) and decides the band its price lies in; where in the band is the guest's
 * own open hand and a little of the thing. Each guest's ten prices added up are on screen from the start, the
 * prices never. Ten rounds, the thing the guests value least first. A round: every guest says its liking, one
 * look-up is made for everyone (the seed picks it) and each seat makes one more alone (how high one guest's price
 * ranks among the five, or the price itself), then the three write a value in secret. The values open with the
 * highest guest price: whoever wrote the most without going over it scores. Values that are the same strike
 * each other out and the next one down scores. Rounds one to seven are a point, eight and nine two, the tenth
 * four, and the tenth has no look-ups. A seat has 2,000 for all ten rounds. Most points wins; level, whoever
 * took the tenth round.
 *
 * What 세부기획 문서의 G80 절 left open and is settled here:
 * - Everyone over the highest price: nobody scores. A value is paid whether it scores or not.
 * - A seat keeps 1 for every round still to come, so the ten values never add up to more than 2,000 and there is
 *   always a value it may write (the plan's «out of money: only 1» without a sum that runs over).
 * - The value is typed (up to three digits), so 5 is a digit: # puts it in, * rubs a digit out. Out of time, what is
 *   typed goes in if it may, else 1. The look-up is 2 8 a guest, 4 6 which of the two, 5 (or #).
 * - Prices are whole tens; a value is any number from 1.
 * - The left soft key shows the rounds so far: the highest price and the three values of each.
 *
 * The bots write their values in a job before the person is asked anything (plan()), so nothing the person does
 * can reach them, and a value is taken from a seat's money only when it opens. A bot reads the likings said so
 * far, the sums, the look-ups it may see (knowP, knowR), what it has learnt of where a guest prices within a band
 * (posSum, posN: from prices it saw, and from an opened highest price when one guest alone liked the thing most),
 * and the money left: never the price table (../../test/PriceGuessCheck swaps every price a seat has not been
 * shown and its look-up and value stay). 쉬움 writes about a tenth of the largest sum. 보통 looks at the price of a
 * guest who likes the thing most and writes a little under what it reckons the highest price is. 어려움 picks the
 * guest it reckons highest, writes right under a price it is sure of, and keeps money back for the last three
 * rounds.
 */

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

final class PriceGuess extends Game {
    static final int P = 3, GUESTS = 5, ITEMS = 10, SORTS = 5, ROUNDS = 10, BUDGET = 2000, MOST = 999;
    /** The ten things, two of each sort, and the sorts. Written for this game. */
    static final String[] ITEM = {"꿀떡", "군밤", "털모자", "목도리", "그림책", "이야기책", "팽이", "방패연", "화분", "꽃다발"};
    static final String[] SORT = {"먹을거리", "입을 거리", "읽을거리", "놀 거리", "꾸밀 거리"};
    /** A guest's liking for a sort, as it says it. */
    static final String[] SAY = {"관심 없어요", "그저 그래요", "아주 좋아해요"};
    /** The band a liking prices in: from LO, SPAN wide. The bands do not meet, so a guest who likes a thing more always prices it higher. */
    static final int[] LO = {10, 100, 240}, SPAN = {80, 120, 160};
    /** How often each liking is dealt, out of ten. */
    private static final int[] BAG = {0, 0, 0, 1, 1, 1, 1, 2, 2, 2};
    /** What a look-up asks of a guest. */
    static final int RANK = 0, PRICE = 1;
    static final String[] ASK = {"몇째로 높은지", "부른 값"};
    static final int P_PLAN = 0, P_SAY = 1, P_PUB = 2, P_LOOK = 3, P_BID = 4, P_OPEN = 5, P_END = 6;
    static final int SAY_T = 15, PUB_T = 15, LOOK_T = 100, BID_T = 200, STEP_T = 8, SHOW_T = 25;
    /** What 어려움 keeps back in each round for the rounds after it: the last three are worth eight of the fifteen points. */
    static final int[] KEEP = {990, 990, 990, 990, 990, 990, 990, 660, 330, 0};
    /** The order the values open in: the rivals, then the person. Then the highest price (step FOUR). */
    private static final int[] OPENS = {1, 2, 0};
    static final int FOUR = 4;

    /** Hidden: a guest's liking for each sort (said out loud when a thing of that sort comes up), how open its hand is, a little of each thing, and the prices those make. */
    final int[][] taste = new int[GUESTS][SORTS], quirk = new int[GUESTS][ITEMS], price = new int[GUESTS][ITEMS];
    final int[] purse = new int[GUESTS];
    /** Public from the start: each guest's ten prices added up, and the things in the order they come up. */
    final int[] sum = new int[GUESTS], order = new int[ITEMS];
    /** By seat: money left, points, the value written this round (0 = not yet; hidden until it opens). */
    final int[] left = new int[P], pts = new int[P], bid = new int[P];
    /** What a seat has been shown of this round's thing, by guest: its price (-1 = not), its rank (0 = not). */
    final int[][] knowP = new int[P][GUESTS], knowR = new int[P][GUESTS];
    /** What a seat has learnt of where a guest prices within a band (0 ~ 90): the places added up, and how many. */
    final int[][] posSum = new int[P][GUESTS], posN = new int[P][GUESTS];
    /** The look-up a seat made alone this round (-1 = none), and the one made for everyone. */
    final int[] lookJ = new int[P], lookK = new int[P];
    int pubJ, pubK;
    /** The rounds played: the highest price, the three values, who scored (-1 = nobody). */
    final int[] topWas = new int[ROUNDS], won = new int[ROUNDS];
    final int[][] bidWas = new int[ROUNDS][P];
    /** winner: who scored this round. none: why nobody did (1 everyone over, 2 the same values). took10: who took the last round. */
    int round, phase, wait, step, winner, none, took10;
    /** The person's choice: the guest and what to ask; the digits typed; why a value was refused. The rounds so far are up. */
    int cg, ck, typed, ndig, why;
    boolean log;
    private int jobSeat;

    int id() {
        return 80;
    }

    int tags() {
        return tags(AUCTION, 0, BUNDLE2);
    }

    String name() {
        return "값 눈치 보기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(tint());
        g.fillRoundRect(cx - 10, cy - 7, 20, 14, 4, 4);
        g.setColor(Ui.INK);
        g.fillRect(cx - 7, cy - 1, 3, 3);
        g.fillRect(cx - 1, cy - 4, 8, 2);
        g.fillRect(cx - 1, cy, 8, 2);
        g.fillRect(cx - 1, cy + 4, 5, 2);
    }

    // ---- the rules ----
    /** A guest's price for a thing: its liking's band, and within it by how open its hand is and a little by the thing. Whole tens. */
    static int price(int liking, int purse, int quirk) {
        return (LO[liking] + SPAN[liking] * (purse * 7 + quirk * 3) / 90) / 10 * 10;
    }

    /** What a round is worth: rounds one to seven a point, eight and nine two, the tenth four. {@code round} counts from 0. */
    static int points(int round) {
        return round < 7 ? 1 : round < ROUNDS - 1 ? 2 : 4;
    }

    /**
     * Who scores: of the values that are not over {@code top}, the highest; values that are the same strike each
     * other out and the next one down is looked at. -1 when nobody is left.
     */
    static int winner(int[] bid, int top) {
        for (int under = top; under >= 1;) {
            int best = 0, n = 0, who = -1;
            for (int s = 0; s < bid.length; s++) if (bid[s] <= under && bid[s] > best) best = bid[s];
            if (best == 0) return -1;
            for (int s = 0; s < bid.length; s++) {
                if (bid[s] != best) continue;
                n++;
                who = s;
            }
            if (n == 1) return who;
            under = best - 1;
        }
        return -1;
    }

    /** The points of this round and every round after it. */
    static int toCome(int round) {
        int n = 0;
        for (int r = round; r < ROUNDS; r++) n += points(r);
        return n;
    }

    int item() {
        return order[Math.min(round, ROUNDS - 1)];
    }

    /** The highest price the guests put on a thing. */
    int top(int item) {
        int t = 0;
        for (int j = 0; j < GUESTS; j++) t = Math.max(t, price[j][item]);
        return t;
    }

    /** How high guest j's price for a thing ranks among the five: 1 = the highest, the same price the same rank. */
    int rank(int j, int item) {
        int r = 1;
        for (int k = 0; k < GUESTS; k++) if (price[k][item] > price[j][item]) r++;
        return r;
    }

    /** The most seat s may write this round: its money, less 1 for every round still to come. */
    int room(int s) {
        return Math.min(MOST, left[s] - (ROUNDS - 1 - round));
    }

    /** Seat s writes a value. False, and nothing is written, when it is none (below 1, or more than room()) or one is in already. */
    boolean submit(int s, int v) {
        if (bid[s] > 0 || v < 1 || v > room(s)) return false;
        bid[s] = v;
        return true;
    }

    /** Seat s is shown one thing about guest j's price for this round's thing. */
    void look(int s, int j, int what) {
        if (what == PRICE) {
            if (knowP[s][j] < 0) learn(s, j, price[j][item()]);
            knowP[s][j] = price[j][item()];
        } else {
            knowR[s][j] = rank(j, item());
        }
    }

    /** Seat s has worked out guest j's price for this round's thing: where in its band that lies is kept for the rounds to come. */
    private void learn(int s, int j, int value) {
        int l = taste[j][item() / 2];
        posSum[s][j] += Math.max(0, Math.min(90, (value - LO[l]) * 90 / SPAN[l]));
        posN[s][j]++;
    }

    // ---- the table ----
    private void deal() {
        for (int j = 0; j < GUESTS; j++) {
            purse[j] = rnd.nextInt(10);
            for (int c = 0; c < SORTS; c++) taste[j][c] = BAG[rnd.nextInt(BAG.length)];
        }
        for (int c = 0; c < SORTS; c++) { // every sort has a guest who cares for it
            boolean cared = false;
            for (int j = 0; j < GUESTS; j++) cared |= taste[j][c] > 0;
            if (!cared) taste[rnd.nextInt(GUESTS)][c] = 1 + rnd.nextInt(10) % 2;
        }
        int[] total = new int[ITEMS];
        for (int j = 0; j < GUESTS; j++) {
            sum[j] = 0;
            for (int i = 0; i < ITEMS; i++) {
                quirk[j][i] = rnd.nextInt(10);
                price[j][i] = price(taste[j][i / 2], purse[j], quirk[j][i]);
                sum[j] += price[j][i];
                total[i] += price[j][i];
            }
        }
        for (int i = 0; i < ITEMS; i++) { // the thing valued least comes first; level, the one that stands first on the list
            int at = i;
            for (; at > 0 && total[order[at - 1]] > total[i]; at--) order[at] = order[at - 1];
            order[at] = i;
        }
    }

    void begin() {
        deal();
        for (int s = 0; s < P; s++) {
            left[s] = BUDGET;
            pts[s] = 0;
            for (int j = 0; j < GUESTS; j++) posSum[s][j] = posN[s][j] = 0;
        }
        for (int r = 0; r < ROUNDS; r++) {
            topWas[r] = 0;
            won[r] = -1;
            for (int s = 0; s < P; s++) bidWas[r][s] = 0;
        }
        round = cg = 0;
        ck = PRICE;
        took10 = -1;
        log = false;
        startRound();
    }

    private void startRound() {
        for (int s = 0; s < P; s++) {
            bid[s] = 0;
            lookJ[s] = lookK[s] = -1;
            for (int j = 0; j < GUESTS; j++) {
                knowP[s][j] = -1;
                knowR[s][j] = 0;
            }
        }
        winner = pubJ = pubK = -1;
        step = none = typed = ndig = why = 0;
        if (round < ROUNDS - 1) { // the look-up everyone sees
            pubJ = rnd.nextInt(GUESTS);
            pubK = rnd.nextInt(1000) < 500 ? RANK : PRICE;
            for (int s = 0; s < P; s++) look(s, pubJ, pubK);
        }
        time = full = 0;
        phase = P_PLAN;
        jobSeat = 0;
        busy = true;
    }

    // ---- the bots ----
    /** What seat s reckons guest j's price for this round's thing is: the price if it was shown, else its band at the place the seat has learnt (the middle if it has learnt none). */
    int est(int s, int j) {
        if (knowP[s][j] >= 0) return knowP[s][j];
        int l = taste[j][item() / 2], pos = posN[s][j] > 0 ? posSum[s][j] / posN[s][j] : 45;
        return (LO[l] + SPAN[l] * pos / 90) / 10 * 10;
    }

    /** The look-up seat s would make alone: guest * 2 + what. 보통 the price of a guest who likes the thing most, 어려움 of the one it reckons highest. */
    int wish(int s, int r) {
        int lvl = bot[s] < 0 ? NORMAL : bot[s];
        if (lvl == EASY) return r % (2 * GUESTS);
        int best = -1, bestV = -1;
        for (int n = 0; n < GUESTS; n++) {
            int j = (r + n) % GUESTS;
            if (knowP[s][j] >= 0 || knowR[s][j] > 1) continue; // shown already, or known not to be the highest
            int v = lvl == HARD ? est(s, j) : taste[j][item() / 2];
            if (v > bestV) {
                bestV = v;
                best = j;
            }
        }
        return best < 0 ? r % GUESTS * 2 + RANK : best * 2 + PRICE;
    }

    /** The value seat s would write, from what it has been shown and has learnt. */
    int want(int s, int r) {
        int lvl = bot[s] < 0 ? NORMAL : bot[s], room = room(s);
        if (lvl == EASY) { // about a tenth of the largest sum
            int most = 0;
            for (int j = 0; j < GUESTS; j++) most = Math.max(most, sum[j]);
            return Math.max(1, Math.min(room, most / 10 * (80 + r % 60) / 100));
        }
        int best = -1, bestV = -1, floor = 0, ceil = 0;
        for (int j = 0; j < GUESTS; j++) {
            if (knowR[s][j] > 1) continue; // not the highest: it does not count
            int v = est(s, j);
            if (knowR[s][j] == 1) { // the highest, for certain
                best = j;
                bestV = v;
                floor = ceil = 0;
                break;
            }
            if (v > bestV) {
                bestV = v;
                best = j;
            }
            if (knowP[s][j] >= 0) floor = Math.max(floor, v);
        }
        if (best < 0) return 1;
        for (int j = 0; j < GUESTS && knowR[s][best] != 1; j++) { // how high a price it has not been shown could be
            if (j == best || knowR[s][j] > 1) continue;
            int l = taste[j][item() / 2];
            ceil = Math.max(ceil, knowP[s][j] >= 0 ? knowP[s][j] : LO[l] + SPAN[l]);
        }
        boolean sure = knowP[s][best] >= 0 && ceil <= bestV;
        // How far under it writes: two seats that know the same price must not write the same value, so each steps down by its own draw.
        int under = lvl == HARD ? r % 10 : 1 + r % 12, v;
        if (sure) v = bestV - under;
        else v = Math.max(floor - under, bestV * (100 - (lvl == HARD ? (posN[s][best] > 0 ? 4 : 7) : 7) - r / 16 % 6) / 100);
        // Money: 보통 never writes more than about one and a half times this round's share of what it has left, a share being the round's points
        // out of the points still to be had (by how far over the share is its own draw, so two of them do not stop at the same
        // value). A round whose share is under seven tenths of what it would write it lets go for next to nothing: a value that far
        // under is paid and wins nothing, and that money is what it writes with in the last three rounds.
        // 어려움 keeps KEEP back, and a round it lets go costs it next to nothing.
        if (lvl == NORMAL) {
            int share = left[s] * points(round) / toCome(round) * (120 + r / 7 % 61) / 100;
            v = share * 10 < v * 7 ? 1 + r / 8 % 9 : Math.min(v, share);
        } else if (v > left[s] - KEEP[round]) v = points(round) == 1 ? 1 + r / 8 % 9 : left[s] - KEEP[round];
        return Math.max(1, Math.min(room, v));
    }

    /** A bot's round, before the person is asked anything: its look-up, then its value. */
    private void plan(int s) {
        int r = rnd.nextInt(3000);
        if (round < ROUNDS - 1) {
            int w = wish(s, r);
            lookJ[s] = w / 2;
            lookK[s] = w % 2;
            look(s, lookJ[s], lookK[s]);
        }
        submit(s, want(s, r));
    }

    boolean think() {
        if (bot[jobSeat] >= 0) plan(jobSeat);
        if (++jobSeat < P) return false;
        phase = P_SAY;
        wait = SAY_T;
        return true;
    }

    // ---- the round ----
    private void toLook() {
        if (bot[0] >= 0) {
            toOpen();
            return;
        }
        phase = P_LOOK;
        clock(LOOK_T);
    }

    private void toBid() {
        if (bot[0] >= 0) {
            toOpen();
            return;
        }
        phase = P_BID;
        typed = ndig = why = 0;
        clock(BID_T);
    }

    private void myLook() {
        lookJ[0] = cg;
        lookK[0] = ck;
        look(0, cg, ck);
        sound(Sound.TOGGLE);
        toBid();
    }

    /** The person's value goes in: what is typed, or when the time is up and that may not go in, 1. */
    private void myBid(boolean late) {
        if (submit(0, ndig == 0 ? 0 : typed)) {
            sound(Sound.MOVE);
            toOpen();
        } else if (late) {
            submit(0, 1);
            toOpen();
        } else {
            why = ndig == 0 || typed < 1 ? 2 : 1;
            sound(Sound.BAD);
        }
    }

    private void toOpen() {
        phase = P_OPEN;
        step = 0;
        wait = STEP_T;
        time = full = 0;
        log = false;
    }

    /** The values open one after another, then the highest price and who scores, then the next round. */
    private void openStep() {
        if (++step < FOUR) {
            wait = STEP_T;
            sound(Sound.MOVE);
        } else if (step == FOUR) {
            settle();
            wait = SHOW_T;
            if (bot[0] < 0) sound(winner == 0 ? Sound.GOOD : winner < 0 ? Sound.TOGGLE : Sound.BAD);
        } else if (++round == ROUNDS) {
            round = ROUNDS - 1;
            phase = P_END;
            over = true;
        } else {
            startRound();
        }
    }

    /** The round is decided: the values are paid, the point goes to whoever scores, and what the opened price tells is learnt. */
    private void settle() {
        int it = item(), top = top(it), most = 0, n = 0, only = -1, under = 0;
        winner = winner(bid, top);
        for (int s = 0; s < P; s++) {
            left[s] -= bid[s];
            bidWas[round][s] = bid[s];
            if (bid[s] <= top) under++;
        }
        none = winner >= 0 ? 0 : under == 0 ? 1 : 2;
        topWas[round] = top;
        won[round] = winner;
        if (winner >= 0) {
            pts[winner] += points(round);
            if (round == ROUNDS - 1) took10 = winner;
        }
        // What everyone can work out: a guest who alone likes the thing most named the highest price. So can a seat that was shown who ranks first.
        for (int j = 0; j < GUESTS; j++) most = Math.max(most, taste[j][it / 2]);
        for (int j = 0; j < GUESTS; j++) {
            if (taste[j][it / 2] != most) continue;
            n++;
            only = j;
        }
        for (int s = 0; s < P; s++) {
            int j = n == 1 ? only : -1;
            for (int k = 0; k < GUESTS && j < 0; k++) if (knowR[s][k] == 1) j = k;
            if (j >= 0 && knowP[s][j] < 0) learn(s, j, top);
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || over) return;
        if (act == SOFT) {
            if (phase != P_OPEN) log = !log;
            return;
        }
        if (log) {
            log = false;
            return;
        }
        if (phase == P_LOOK) {
            if (act == UP || act == DOWN) cg = (cg + (act == UP ? GUESTS - 1 : 1)) % GUESTS;
            else if (act == LEFT || act == RIGHT) ck = 1 - ck;
            else if (act == FIRE || code == '#') myLook();
        } else if (phase == P_BID) {
            if (code >= '0' && code <= '9') {
                if (ndig < 3 && (ndig > 0 || code != '0')) {
                    typed = typed * 10 + code - '0';
                    ndig++;
                }
                why = 0;
            } else if (code == '*') {
                typed /= 10;
                if (ndig > 0) ndig--;
                why = 0;
            } else if (code == '#') {
                myBid(false);
            }
        }
    }

    void tick() {
        if (phase == P_SAY) {
            if (--wait > 0) return;
            if (round == ROUNDS - 1) {
                toBid();
            } else {
                phase = P_PUB;
                wait = PUB_T;
            }
        } else if (phase == P_PUB) {
            if (--wait <= 0) toLook();
        } else if (phase == P_LOOK) {
            if (timeUp()) myLook(); // out of time: the look-up under the cursor
        } else if (phase == P_BID) {
            if (timeUp()) myBid(true);
        } else if (phase == P_OPEN && --wait <= 0) {
            openStep();
        }
    }

    // ---- result ----
    String soft() {
        return bot[0] < 0 && !over ? "기록" : null;
    }

    String round() {
        return round + 1 + "/" + ROUNDS;
    }

    /** By points; level, whoever took the last round is ahead; else the same place. */
    int place(int seat) {
        int n = 1;
        for (int t = 0; t < P; t++) if (pts[t] > pts[seat] || pts[t] == pts[seat] && t != seat && took10 == t) n++;
        return n;
    }

    String note(int seat) {
        return pts[seat] + "점 남은 돈 " + left[seat];
    }

    int score() {
        return pts[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    /** How many of the three values are open. */
    private int opened() {
        return phase == P_OPEN ? Math.min(P, step) : phase == P_END ? P : 0;
    }

    /** The rounds so far: the highest price and the three values, the one that scored lit, the ones over the price marked. */
    private void history(Graphics g, int top, int w) {
        int done = round + (phase == P_END || phase == P_OPEN && step >= FOUR ? 1 : 0);
        Ui.panel(g, 4, top + 2, w - 8, 206);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "지난 판", 12, top + 8, TL);
        g.setColor(Ui.SUB);
        g.drawString("최고", 118, top + 8, TR);
        for (int s = 0; s < P; s++) g.drawString(seat(s), 154 + s * 36, top + 8, TR);
        if (done == 0) g.drawString("아직 끝난 판이 없어요", w / 2, top + 60, TC);
        for (int r = 0; r < done; r++) {
            int y = top + 28 + r * 17;
            g.setColor(Ui.SUB);
            g.drawString(r + 1 + "", 12, y, TL);
            g.setColor(Ui.TEXT);
            g.drawString(ITEM[order[r]], 28, y, TL);
            g.drawString("" + topWas[r], 118, y, TR);
            for (int s = 0; s < P; s++) {
                g.setColor(won[r] == s ? GOOD : bidWas[r][s] > topWas[r] ? BAD : Ui.SUB);
                g.drawString("" + bidWas[r][s], 154 + s * 36, y, TR);
            }
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, shown = phase == P_END || phase == P_OPEN && step >= FOUR;
        if (log) {
            history(g, top, w);
            status(g, "아무 키나 누르면 닫혀요", w, bottom, Ui.ACCENT);
            return;
        }
        int it = item(), sort = it / 2, y = top + 2;
        // the five guests: sum, what each says of this thing, and what the person has been shown
        for (int j = 0; j < GUESTS; j++, y += 15) {
            if (me && phase == P_LOOK && j == cg) Ui.pill(g, 2, y - 1, w - 4, 15, Ui.RAISED);
            face(g, P + j, 11, y + 6, 5);
            g.drawString(seat(P + j), 20, y, TL);
            g.setColor(Ui.SUB);
            g.drawString("합 " + sum[j], 60, y, TL);
            if (phase != P_PLAN) {
                int l = taste[j][sort];
                g.setColor(l == 2 ? GOOD : l == 1 ? Ui.TEXT : Ui.SUB);
                g.drawString(SAY[l], 108, y, TL);
            }
            String k = knowP[0][j] >= 0 ? "" + knowP[0][j] : knowR[0][j] > 0 ? knowR[0][j] + "째" : null;
            if (k != null && phase >= P_PUB) {
                g.setColor(j == lookJ[0] ? Ui.ACCENT : Ui.TEXT);
                g.drawString(k, w - 6, y, TR);
            }
        }
        // the thing, what the round is worth, and the look-up everyone saw
        y = top + 80;
        Ui.panel(g, 4, y, w - 8, 34);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, ITEM[it], 12, y + 4, TL);
        g.setColor(Ui.SUB);
        g.drawString(SORT[sort], 20 + Font.getDefaultFont().stringWidth(ITEM[it]), y + 4, TL);
        g.setColor(tint());
        g.drawString(points(round) + "점짜리", w - 12, y + 4, TR);
        String told;
        if (shown) told = "손님 최고가 " + topWas[round];
        else if (round == ROUNDS - 1) told = "마지막 판은 알아보기가 없어요";
        else if (phase < P_PUB) told = "손님들이 한마디씩 해요";
        else told = "모두 봄: " + seat(P + pubJ) + (pubK == PRICE ? " 값 " + knowP[0][pubJ] : " " + knowR[0][pubJ] + "째로 높아요");
        g.setColor(shown ? Ui.ACCENT : Ui.TEXT);
        g.drawString(told, 12, y + 19, TL);
        // the three who play: points and money, and under each its value once it is open
        y = top + 118;
        for (int s = 0, x = 4; s < P; s++, x += 78) {
            Ui.pill(g, x, y, 76, 17, shown && s == winner ? Ui.GOOD_BG : Ui.CARD);
            face(g, s, x + 9, y + 8, 6);
            g.setColor(s == 0 ? Ui.TEXT : Ui.SUB);
            g.drawString(pts[s] + "점 " + left[s], x + 19, y + 2, TL);
            boolean open = false;
            for (int k = 0; k < opened(); k++) open |= OPENS[k] == s;
            if (open) {
                boolean past = shown && bid[s] > topWas[round];
                g.setColor(past ? BAD : shown && s == winner ? GOOD : Ui.TEXT);
                Arcade.bold(g, bid[s] + (past ? " 넘음" : ""), x + 38, y + 20, TC);
            } else if (phase >= P_SAY && phase <= P_OPEN && (s > 0 || bid[0] > 0)) {
                g.setColor(Ui.SUB);
                g.drawString("적어 냈어요", x + 38, y + 20, TC);
            }
        }
        // what the person is doing
        y = top + 158;
        String keys = null;
        if (me && phase == P_LOOK) {
            g.setColor(Ui.TEXT);
            g.drawString(seat(P + cg) + "에게 하나만 알아봐요", w / 2, y, TC);
            for (int k = 0, x = 30; k < 2; k++) {
                int pw = k == RANK ? 84 : 56;
                Ui.pill(g, x, y + 16, pw, 16, k == ck ? Ui.ACCENT : Ui.RAISED);
                g.setColor(k == ck ? Ui.INK : Ui.TEXT);
                g.drawString(ASK[k], x + pw / 2, y + 18, TC);
                x += pw + 40;
            }
            keys = "2 8 손님  4 6 물을 것  5 묻기";
        } else if (me && phase == P_BID) {
            g.setColor(Ui.SUB);
            g.drawString("내 값", 70, y + 6, TR);
            Ui.pill(g, 78, y, 84, 24, Ui.RAISED);
            g.setColor(Ui.ACCENT);
            Arcade.large(g, ndig == 0 ? "?" : "" + typed, 120, y + 4, TC);
            g.setColor(why > 0 ? BAD : Ui.SUB);
            g.drawString(why == 1 ? "돈이 모자라요. " + room(0) + "까지 낼 수 있어요" : why == 2 ? "값을 먼저 눌러요" : "이번 판에는 " + room(0) + "까지 낼 수 있어요", w / 2, y + 30, TC);
            keys = "숫자 값  * 지우기  # 내기";
        } else if (phase == P_OPEN || phase == P_END) {
            String s = !shown ? "값을 하나씩 열어요" : winner >= 0 ? who(winner) + " " + points(round) + "점을 얻었어요" : none == 1 ? "모두 최고가를 넘겼어요" : "같은 값끼리 지워졌어요";
            g.setColor(shown && winner == 0 ? GOOD : Ui.TEXT);
            g.drawString(s, w / 2, y + 6, TC);
            if (shown && winner < 0) {
                g.setColor(Ui.SUB);
                g.drawString("아무도 점수를 못 얻어요", w / 2, y + 22, TC);
            }
        } else if (phase == P_SAY || phase == P_PUB) {
            g.setColor(Ui.SUB);
            g.drawString(phase == P_SAY ? "좋아할수록 값을 높게 불러요" : "모두 함께 하나를 알아봤어요", w / 2, y + 6, TC);
        }
        status(g, me ? keys : null, w, bottom, Ui.ACCENT);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "손님 다섯이 물건 열 가지에", "저마다 값을 매겨 두었어요", "물건마다 값을 몰래 적어 내요", "손님 최고가를 넘지 않으면서", "가장 높게 낸 사람이 점수를 얻어요", "두 맞수와 열 판을 겨뤄요"},
            {"한마디와 알아보기", "손님은 물건마다 한마디를 해요", "아주 좋아해요, 그저 그래요,", "관심 없어요 가운데 하나예요", "좋아할수록 값을 높게 불러요", "모두 함께 하나를 알아보고", "나만 하나를 더 알아봐요", "몇째로 높은지나 부른 값이에요"},
            {"점수", "최고가를 넘기면 빠져요", "같은 값을 낸 사람끼리는 지워지고", "그다음으로 높은 사람이 얻어요", "모두 넘기면 아무도 못 얻어요", "일곱째 판까지는 1점", "여덟째와 아홉째 판은 2점", "마지막 판은 4점이에요"},
            {"돈", "돈은 모두 2000 이에요", "낸 값은 점수를 못 얻어도 빠져요", "남은 판마다 1 은 남겨야 해요", "값의 합이 낮은 물건부터 나와요", "마지막 판은 알아보기가 없어요", "점수가 같으면", "마지막 판을 딴 쪽이 이겨요"},
            {"키와 시간", "알아보기 2 8 손님, 4 6 물을 것", "5 로 물어요 (10초)", "값은 숫자키로 눌러요", "* 지우기, # 내기 (20초)", "시간이 다 되면 누른 값이 나가요", "누른 값이 없으면 1 을 내요", "왼쪽 키는 지난 판 기록이에요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 2) return 0;
        int[] v = {250, 250, 180};
        for (int i = 0; i < 3; i++) Pieces.tile(g, cx - 96 + i * 46, y + 2, 40, 18, i < 2, "" + v[i]);
        g.setColor(Ui.SUB);
        g.drawString("최고가 300", cx + 96, y + 5, TR);
        g.setColor(GOOD);
        frame(g, cx - 96 + 92 - 3, y - 1, 46, 24, 2);
        return 28;
    }
}
