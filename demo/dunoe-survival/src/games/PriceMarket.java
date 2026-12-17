/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 값 내리기 장터 (G40), the person and eight bots, in two modes picked on the round's first screen.
 *
 * 기본 장터: six goods, each sold by three seats, each seat selling two. Four rounds. Everyone writes a price of
 * 1 ~ 5 on each of its goods in secret. A good sells at the lowest price written on it, and whoever wrote that
 * gets (how many seats sell the good) x (the price); several at the lowest share it evenly and the remainder is
 * lost. What is then shown of a good is the price it sold at, who sold it and what each got; a price that was not
 * the lowest is never shown. Most money after four rounds wins; with all nine level, one more round is played.
 * Once a round a seat may do one of two things, and only one of them in the whole game: 가리기 hides one good's
 * price, sellers and money for that round (the money still counts, and nobody is told who hid it), 바꾸기 trades
 * one of its goods for another, told to everyone at once and for good.
 *
 * 물량 장터: three goods and six selling rights a seat. Each round everyone first hands in which one good it
 * sells and how many (rights are spent; none is a round sat out), which is then shown seat by seat, and only then
 * the prices are written. The lowest price on a good takes (all the pieces of that good on sale that round) x
 * (the price). No 가리기, no 바꾸기.
 *
 * Promises (Pact.java), two times of speaking a round, between two seats selling the same good: 「같이 5 써요」
 * (both write 5 on it) and 「양보할게요」 (the one who says it writes 5 and leaves the good to the other). A price
 * that did not sell is never public, so a promise could not be told kept from broken: here the two of a promise
 * are shown what the other wrote on that good when the round opens. A good that was hidden shows them nothing
 * either, and the promise lapses unjudged: that is what hiding is for.
 *
 * The bots make up their minds before the person does, from the public record (what each good sold at, who sold
 * it, who sells what) and their own promises only: quote() reads no price another seat has written this round,
 * and nothing of a good that was hidden. 쉬움 writes any price. 보통 goes one under what the good sold at last
 * round. 어려움 reckons what each seller of the good is likely to write (who sold it last round at that price,
 * the others one above, each as likely to go one lower as not) and writes the price with the most money to
 * expect. A promise it keeps has it write 5; one it breaks has it go under, and 보통 and 어려움 then hide that
 * good if they still can. 어려움 (and sometimes 보통) leaves a good that sold at 1 for one that sold at 3 or more.
 *
 * What the plan's section for G40 does not say and is settled here: the keys of 가리기 and 바꾸기 (7 and 9; 0 is
 * the table's rumours), every time limit, the cap of three extra rounds, and what the score board may show
 * (money everyone saw being made; the person's own line is its true money).
 */

import javax.microedition.lcdui.Graphics;

final class PriceMarket extends Game implements Pact.Host {
    static final int P = 9, ROUNDS = 4, EXTRA = 3, ALL = ROUNDS + EXTRA, NG = 6, NS = 3, TOP = 5, RIGHTS = 6;
    static final int BASIC = 0, STOCK = 1;
    static final String[] GOODS = {"양초", "비누", "모자", "우산", "장갑", "접시"}, MODES = {"기본 장터", "물량 장터"};
    static final int P_MODE = 0, P_DEAL = 1, P_STOCK = 2, P_LIST = 3, P_PICK = 4, P_OPEN = 5, P_SHOW = 6, P_END = 7;
    static final int MODE_T = 150, PICK_T = 250, STOCK_T = 150, PRICE_T = 200, LIST_T = 25, OPEN_T = 5, SHOW_T = 40, TALKS = 2;
    /** The bots' job, stage by stage: trading a good away, handing in what to sell, promises, prices. */
    static final int J_SWAP = 0, J_STOCK = 1, J_TALK = 2, J_PLAN = 3;
    /** What a promise has a bot do with a good: nothing, write TOP, stay under TOP (it was yielded to), go back on its word. */
    static final int FREE = 0, KEEP = 1, UNDER = 2, BREAK = 3;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** The mode a table of bots alone plays (a check sets it before start); the person picks one on the first screen. */
    int preset = BASIC;
    int mode;
    /** 기본: the two goods a seat sells. 물량: [0] is the good it sells this round (-1 = none), qty how many, rights what it has left. */
    final int[][] item = new int[P][2];
    final int[] qty = new int[P], rights = new int[P];
    /** 물량: what a seat has handed in and is not shown yet. */
    final int[] want = new int[P], wantN = new int[P];
    /** Per seat and good of its own: the price written this round (0 = not yet), and a bot's mind before everyone is in. */
    final int[][] price = new int[P][2], plan = new int[P][2];
    /** A seat's money, the part of it everyone saw being made, what the score board shows, what this round gave. */
    final int[] total = new int[P], seen = new int[P], shown = new int[P], got = new int[P];
    /** The seat has done its one special thing; the good it hides this round (-1 = none). */
    final boolean[] used = new boolean[P];
    final int[] veil = new int[P];
    /** The public record, round by good: the price it sold at (0 = nobody sold it), who sold (a bit a seat), what each got, the count the price was multiplied by, how many sold it. */
    final int[][] sold = new int[ALL][NG], wins = new int[ALL][NG], each = new int[ALL][NG], pot = new int[ALL][NG], heads = new int[ALL][NG];
    final boolean[][] hid = new boolean[ALL][NG];
    /** Whose price the person is shown this round (the seats it has a promise with). */
    final boolean[] sawP = new boolean[P];
    /** The person's cursor: which of its goods, the price on each, 물량's good and count, the good to trade for. */
    int cg, sg, su, swapTo, sel;
    final int[] cp = new int[2];
    boolean swapping;
    int phase, round, wait, shownG, job, jobSeat;

    int id() {
        return 40;
    }

    int tags() {
        return tags(AUCTION, 0, BUNDLE2);
    }

    String name() {
        return "값 내리기 장터";
    }

    int seats() {
        return P;
    }

    /** A price tag: a light card with a hole, and a number on it when asked. */
    private void tag(Graphics g, int x, int y, int w, int h, String text) {
        g.setColor(Ui.PAPER);
        g.fillRoundRect(x, y, w, h, 4, 4);
        g.setColor(Ui.INK);
        if (text != null) g.drawString(text, x + w / 2, y + (h - lineH) / 2, TC);
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[AUCTION - 1]);
        g.fillRoundRect(cx - 10, cy - 9, 20, 9, 4, 4);
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx - 9, cy + 1, 8, 9, 3, 3);
        g.fillRoundRect(cx + 1, cy + 1, 8, 9, 3, 3);
        g.setColor(Ui.INK);
        g.fillRect(cx - 7, cy + 5, 4, 2);
        g.fillRect(cx + 3, cy + 5, 4, 2);
        g.fillRect(cx + 3, cy + 3, 2, 2);
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) {
            total[s] = seen[s] = shown[s] = got[s] = qty[s] = wantN[s] = 0;
            want[s] = veil[s] = -1;
            used[s] = sawP[s] = false;
            rights[s] = RIGHTS;
            for (int i = 0; i < 2; i++) {
                item[s][i] = -1;
                price[s][i] = plan[s][i] = 0;
            }
        }
        for (int r = 0; r < ALL; r++) {
            for (int k = 0; k < NG; k++) {
                sold[r][k] = wins[r][k] = each[r][k] = pot[r][k] = heads[r][k] = 0;
                hid[r][k] = false;
            }
        }
        round = wait = shownG = job = jobSeat = cg = sg = su = swapTo = sel = 0;
        cp[0] = cp[1] = 3;
        swapping = false;
        mode = BASIC;
        if (bot[0] < 0) { // the person says which market; a check sets preset
            phase = P_MODE;
            clock(MODE_T);
        } else {
            setup(preset);
        }
    }

    private void setup(int m) {
        mode = m;
        time = full = 0;
        if (mode == BASIC) deal();
        for (int s = 0; s < P; s++) table.say(s, "0냥");
        startRound();
    }

    /** Eighteen cards, three of each good, two a seat: shuffled again until no seat holds a pair. */
    private void deal() {
        int[] deck = new int[2 * P];
        boolean pair = true;
        while (pair) {
            for (int i = 0; i < deck.length; i++) deck[i] = i / 3;
            for (int i = deck.length - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = deck[i];
                deck[i] = deck[j];
                deck[j] = t;
            }
            pair = false;
            for (int s = 0; s < P; s++) pair |= deck[2 * s] == deck[2 * s + 1];
        }
        for (int s = 0; s < P; s++) {
            item[s][0] = Math.min(deck[2 * s], deck[2 * s + 1]);
            item[s][1] = Math.max(deck[2 * s], deck[2 * s + 1]);
        }
    }

    private void startRound() {
        for (int s = 0; s < P; s++) {
            price[s][0] = price[s][1] = plan[s][0] = plan[s][1] = got[s] = 0;
            veil[s] = -1;
            sawP[s] = false;
            table.seal(s, false);
            if (mode == STOCK) {
                item[s][0] = want[s] = -1;
                qty[s] = wantN[s] = 0;
            }
        }
        swapping = false;
        shownG = 0;
        phase = P_DEAL;
        jobSeat = 0;
        if (mode == BASIC) {
            pact.phase(TALKS);
            job = J_SWAP;
        } else {
            job = J_STOCK;
        }
        busy = true;
    }

    // ---- who sells what ----
    int goods() {
        return mode == STOCK ? NS : NG;
    }

    /** Which of seat s's goods k is (0 or 1), -1 if it does not sell k. */
    int slot(int s, int k) {
        return item[s][0] == k ? 0 : mode == BASIC && item[s][1] == k ? 1 : -1;
    }

    int sellers(int k) {
        int n = 0;
        for (int s = 0; s < P; s++) if (slot(s, k) >= 0) n++;
        return n;
    }

    /** What the lowest price on good k is multiplied by: how many seats sell it, or in 물량 how many pieces of it are on sale. */
    int mult(int k) {
        int n = 0;
        for (int s = 0; s < P; s++) if (slot(s, k) >= 0) n += mode == STOCK ? qty[s] : 1;
        return n;
    }

    /** What each of {@code ties} seats at the lowest price gets: the whole part of an even share. */
    static int payout(int count, int price, int ties) {
        return count * price / ties;
    }

    private int lvl(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    /** Seat s trades the good in its slot i for good h: everyone is told, and it has done its one special thing. */
    void swap(int s, int i, int h) {
        int old = item[s][i];
        if (mode != BASIC || used[s] || slot(s, h) >= 0) return;
        item[s][i] = h;
        used[s] = true;
        if (veil[s] == old) veil[s] = -1;
        table.rumour(who(s) + " " + GOODS[old] + " 대신 " + GOODS[h] + " 팔아요");
    }

    // ---- the bots ----
    /** The bots' job: at the start of a round, and in 물량 once more when what everyone sells has been shown. */
    boolean think() {
        if (job == J_TALK) {
            if (pact.think()) {
                job = J_PLAN;
                jobSeat = 0;
            }
            return false;
        }
        while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
        if (jobSeat < P) {
            int s = jobSeat++;
            if (job == J_SWAP) {
                leave(s);
            } else if (job == J_STOCK) {
                declare(s);
                table.seal(s, true);
            } else {
                decide(s);
                if (mode == BASIC || qty[s] > 0) table.seal(s, true);
            }
            return false;
        }
        if (job == J_SWAP) {
            job = J_TALK;
            return false;
        }
        if (job == J_STOCK) {
            phase = P_STOCK;
            su = Math.min(rights[0], need(0));
            if (bot[0] < 0 && rights[0] > 0) clock(STOCK_T);
            else list(); // a person with no right left has nothing to pick
            return true;
        }
        phase = P_PICK;
        if (bot[0] < 0 && (mode == BASIC || qty[0] > 0)) clock(mode == BASIC ? PICK_T : PRICE_T);
        else open();
        return true;
    }

    /** A bot that sold a good at 1 last round may leave it for one that sold at 3 or more and is not crowded. It reads the public record only. */
    private void leave(int s) {
        int r = rnd.nextInt(1000), l = lvl(s);
        if (used[s] || round == 0 || l == EASY || r >= (l == HARD ? 700 : 300)) return;
        for (int i = 0; i < 2; i++) {
            int k = item[s][i], best = -1;
            if (hid[round - 1][k] || sold[round - 1][k] != 1) continue;
            for (int h = 0; h < NG; h++) {
                if (slot(s, h) >= 0 || hid[round - 1][h] || sold[round - 1][h] < 3 || sellers(h) > 3) continue;
                if (best < 0 || sold[round - 1][h] > sold[round - 1][best]) best = h;
            }
            if (best >= 0) {
                swap(s, i, best);
                return;
            }
        }
    }

    /** How many rights seat s spends a round to spend them all evenly, rounded up. */
    int need(int s) {
        int left = Math.max(1, ROUNDS - round);
        return (rights[s] + left - 1) / left;
    }

    /** 물량: what bot s hands in to sell this round. It reads the public record of the rounds before only. */
    private void declare(int s) {
        int r = rnd.nextInt(1000), l = lvl(s), k = r % NS, n = need(s);
        if (l == EASY) {
            n = r / 3 % (Math.min(3, rights[s]) + 1);
        } else if (round > 0 && r >= 250) { // the good that paid best last round: 보통 by its price, 어려움 by what a seller of it could expect
            int best = -1;
            for (int h = 0; h < NS; h++) {
                int pay = l == NORMAL ? sold[round - 1][h] : sold[round - 1][h] * pot[round - 1][h] / (heads[round - 1][h] + 1);
                if (pay > best) {
                    best = pay;
                    k = h;
                }
            }
            if (l == HARD && heads[round - 1][k] <= 2) n++;
        }
        if (round >= ROUNDS - 1) n = rights[s]; // the last round: everything it has left
        n = Math.min(n, rights[s]);
        want[s] = n > 0 ? k : -1;
        wantN[s] = n;
    }

    /** What its latest standing promise about good k has seat s do. */
    int bound(int s, int k) {
        for (int p = pact.np - 1; p >= 0; p--) {
            if (pact.state[p] != Pact.LIVE || Pact.a(pact.offer[p]) != k || pact.from[p] != s && pact.to[p] != s) continue;
            if (Pact.kind(pact.offer[p]) == Pact.SPARE && pact.to[p] == s) return UNDER;
            return pact.keeps(p, s) ? KEEP : BREAK;
        }
        return FREE;
    }

    /** What good k sold at last round as everyone saw it: 0 in the first round, when nobody sold it, or when it was hidden. */
    private int last(int k) {
        return round == 0 || hid[round - 1][k] ? 0 : sold[round - 1][k];
    }

    /**
     * 어려움's price for good k: each other seller is taken to have written what the good sold at last round if it
     * sold it then, one more if it did not (4 when nothing is known), and to go one lower this round as often as
     * not. The price with the most money to expect over all of that; of two as good, the higher.
     */
    private int best(int s, int k) {
        int[] est = new int[5];
        int m = 0, was = last(k), count = mult(k), bestX = TOP;
        for (int q = 0; q < P && m < est.length; q++) {
            if (q == s || slot(q, k) < 0) continue;
            est[m++] = was == 0 ? 4 : (wins[round - 1][k] >> q & 1) != 0 ? was : Math.min(TOP, was + 1);
        }
        long bestE = -1;
        for (int x = 1; x <= TOP; x++) {
            long e = 0;
            for (int mask = 0; mask < 1 << m; mask++) {
                int lo = TOP + 1, ties = 1;
                for (int j = 0; j < m; j++) {
                    int v = Math.max(1, est[j] - (mask >> j & 1));
                    if (v < lo) lo = v;
                    if (v == x) ties++;
                }
                if (x < lo) e += payout(count, x, 1);
                else if (x == lo) e += payout(count, x, ties);
            }
            if (e >= bestE) {
                bestE = e;
                bestX = x;
            }
        }
        return bestX;
    }

    /**
     * What bot s writes on good k, with {@code r} drawn for it (0 ~ 999). It reads the public record of the rounds
     * before, who sells what now, and its own promises: no price another seat has written this round.
     */
    int quote(int s, int k, int r) {
        int l = lvl(s), was = last(k), free;
        if (l == EASY) free = 1 + r % TOP;
        else if (l == HARD || mode == STOCK && sellers(k) == 1) free = best(s, k);
        else free = was == 0 ? 3 + r % 3 : Math.max(1, was - 1);
        int b = bound(s, k);
        return b == KEEP ? TOP : b == FREE ? free : Math.min(free, TOP - 1);
    }

    /** Bot s makes up its mind: a price on each good it sells, and (보통 and 어려움) hiding the good on which it goes back on its word. */
    void decide(int s) {
        veil[s] = -1;
        for (int i = 0; i < 2; i++) {
            int k = item[s][i], r = rnd.nextInt(1000);
            plan[s][i] = k < 0 || i == 1 && mode == STOCK ? 0 : quote(s, k, r);
            if (k >= 0 && mode == BASIC && !used[s] && lvl(s) != EASY && bound(s, k) == BREAK) veil[s] = k;
        }
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (phase != P_DEAL && phase != P_PICK || job == J_SWAP || job == J_STOCK || from == to) return 0;
        int n = 0;
        for (int i = 0; i < 2; i++) {
            int k = item[from][i];
            if (k < 0 || i == 1 && mode == STOCK || slot(to, k) < 0) continue;
            out[n++] = Pact.offer(Pact.TOGETHER, k, TOP);
            out[n++] = Pact.offer(Pact.SPARE, k, 0);
        }
        return n;
    }

    /**
     * By what the seat knows: how many sell the good. Both at 5 share (count x 5) between two; going under takes
     * (count x 4) alone but costs two for every round still to come; without a promise a good is taken to pay
     * about its count. Yielding pays the one who yields nothing now.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        int count = mult(Pact.a(offer)), more = Math.max(0, ROUNDS - 1 - round);
        if (Pact.kind(offer) == Pact.TOGETHER) return keep ? payout(count, TOP, 2) - count : count * (TOP - 1) - count - 2 * more;
        if (!asker) return count;
        return keep ? 0 : count - (more > 0 ? 2 : 0);
    }

    public void apply(int p) {
        if (phase != P_PICK) return; // during the deal every bot makes up its mind afterwards
        for (int side = 0; side < 2; side++) { // a promise made while the person writes its prices: the bot thinks again
            int s = side == 0 ? pact.from[p] : pact.to[p];
            if (!pact.person(s)) decide(s);
        }
    }

    public String say(int offer, int told) {
        String k = GOODS[Pact.a(offer)];
        return Pact.kind(offer) == Pact.TOGETHER ? k + "에 같이 5 써요" : "이번엔 " + k + " 양보할게요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- a round ----
    /** 물량: everyone has handed in what it sells (the person as its cursor stands): rights are spent and the seats are shown one after another. */
    void list() {
        if (phase != P_STOCK) return;
        if (bot[0] < 0) {
            wantN[0] = Math.min(su, rights[0]);
            want[0] = wantN[0] > 0 ? sg : -1;
        }
        for (int s = 0; s < P; s++) {
            item[s][0] = want[s];
            qty[s] = wantN[s];
            rights[s] -= qty[s];
            table.seal(s, true);
        }
        time = full = 0;
        table.open();
        phase = P_LIST;
        wait = LIST_T;
        sound(Sound.MOVE);
    }

    /** Everyone is in (the person as its cursor stands): the prices are fixed, each good is reckoned, and the goods open one after another. */
    void open() {
        if (phase != P_PICK) return;
        if (pact.ui == Pact.U_IN) pact.key('#', 0); // an offer still up when the person hands in is turned down
        else if (pact.talking()) pact.key('*', 0); // and 말 걸기 is shut
        swapping = false;
        for (int s = 0; s < P; s++) {
            for (int i = 0; i < 2; i++) price[s][i] = item[s][i] < 0 || i == 1 && mode == STOCK ? 0 : bot[s] < 0 ? cp[i] : plan[s][i];
            if (veil[s] >= 0 && mode == BASIC && !used[s] && slot(s, veil[s]) >= 0) {
                used[s] = true;
                hid[round][veil[s]] = true;
            }
            table.seal(s, mode == BASIC || qty[s] > 0);
        }
        for (int k = 0; k < goods(); k++) tally(k);
        time = full = 0;
        table.open();
        shownG = 0;
        wait = OPEN_T;
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    /** Good k of this round into the record: the lowest price on it, who wrote that, what each of them gets. */
    private void tally(int k) {
        int lo = TOP + 1, mask = 0, ties = 0, n = 0;
        for (int s = 0; s < P; s++) {
            int i = slot(s, k);
            if (i < 0) continue;
            n++;
            if (price[s][i] < lo) {
                lo = price[s][i];
                mask = 1 << s;
                ties = 1;
            } else if (price[s][i] == lo) {
                mask |= 1 << s;
                ties++;
            }
        }
        heads[round][k] = n;
        pot[round][k] = mult(k);
        sold[round][k] = n == 0 ? 0 : lo;
        wins[round][k] = mask;
        each[round][k] = n == 0 ? 0 : payout(pot[round][k], lo, ties);
    }

    private void lines() {
        for (int s = 0; s < P; s++) {
            shown[s] = over || s == 0 && bot[0] < 0 ? total[s] : seen[s];
            table.say(s, shown[s] + "냥");
        }
    }

    private void close() {
        for (int k = 0; k < goods(); k++) {
            for (int s = 0; s < P; s++) {
                if ((wins[round][k] >> s & 1) == 0) continue;
                got[s] += each[round][k];
                total[s] += each[round][k];
                if (!hid[round][k]) seen[s] += each[round][k];
            }
        }
        lines();
        for (int p = 0; p < pact.np; p++) { // the promises of the round: the two of one see what the other wrote on that good
            if (pact.state[p] != Pact.LIVE) continue;
            int k = Pact.a(pact.offer[p]), f = pact.from[p], t = pact.to[p];
            if (hid[round][k]) { // hidden: nobody saw, nobody is judged
                pact.state[p] = Pact.OFF;
                continue;
            }
            int pf = slot(f, k) < 0 ? 0 : price[f][slot(f, k)], pt = slot(t, k) < 0 ? 0 : price[t][slot(t, k)];
            if (pact.person(f)) {
                sawP[t] = true;
                table.say(t, GOODS[k] + pt);
            }
            if (pact.person(t)) {
                sawP[f] = true;
                table.say(f, GOODS[k] + pf);
            }
            pact.settle(p, pf == TOP, Pact.kind(pact.offer[p]) == Pact.SPARE || pt == TOP);
        }
        phase = P_SHOW;
        wait = SHOW_T;
        sound(got[0] > 0 ? Sound.GOOD : Sound.BAD);
    }

    private boolean level9() {
        for (int s = 1; s < P; s++) if (total[s] != total[0]) return false;
        return true;
    }

    private int other(int from, int step) {
        int h = from;
        do h = (h + step + NG) % NG; while (slot(0, h) >= 0);
        return h;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_MODE) {
            if (act == FIRE) setup(sel);
            else if (act == LEFT || act == RIGHT || act == UP || act == DOWN) sel ^= 1;
            return;
        }
        if (phase == P_PICK && !swapping && pact.key(code, act)) return;
        if (table.key(code)) return;
        if (phase == P_STOCK) {
            if (act == LEFT || act == RIGHT) sg = (sg + (act == LEFT ? NS - 1 : 1)) % NS;
            else if (act == UP) su = Math.min(rights[0], su + 1);
            else if (act == DOWN) su = Math.max(0, su - 1);
            else if (act == FIRE) list();
            if (act != FIRE) sound(Sound.MOVE);
            return;
        }
        if (phase != P_PICK) return;
        if (swapping) { // 바꾸기: 4 6 the good to sell instead, 5 does it, 9 leaves it
            if (code == '9') swapping = false;
            else if (act == LEFT || act == RIGHT) swapTo = other(swapTo, act == LEFT ? -1 : 1);
            else if (act == FIRE) {
                swap(0, cg, swapTo);
                swapping = false;
            }
            return;
        }
        if (code == '7' && mode == BASIC) {
            if (!used[0]) veil[0] = veil[0] == item[0][cg] ? -1 : item[0][cg];
        } else if (code == '9' && mode == BASIC) {
            if (!used[0]) {
                swapping = true;
                swapTo = other(item[0][cg], 1);
            }
        } else if ((act == LEFT || act == RIGHT) && mode == BASIC) {
            cg = 1 - cg;
            sound(Sound.MOVE);
        } else if (act == UP || act == DOWN) {
            int i = mode == BASIC ? cg : 0;
            cp[i] = Math.max(1, Math.min(TOP, cp[i] + (act == UP ? 1 : -1)));
            sound(Sound.MOVE);
        } else if (act == FIRE) {
            open();
        }
    }

    private String label(int s) {
        return qty[s] > 0 ? GOODS[item[s][0]] + qty[s] : "쉬어요";
    }

    void tick() {
        pact.tick();
        if (phase == P_MODE) {
            if (timeUp()) setup(BASIC); // out of time: the plain market
        } else if (phase == P_STOCK) {
            if (timeUp()) list(); // out of time: what the cursor shows
        } else if (phase == P_LIST) {
            int before = table.opened();
            if (before < P) {
                table.opening();
                for (int s = before; s < table.opened(); s++) table.say(s, label(s));
            } else if (--wait == 0) {
                table.shut();
                phase = P_DEAL;
                pact.phase(TALKS);
                job = J_TALK;
                jobSeat = 0;
                busy = true;
            }
        } else if (phase == P_PICK) {
            if (timeUp()) open(); // out of time: the prices the cursor shows
        } else if (phase == P_OPEN) {
            table.opening();
            if (--wait == 0) {
                if (hid[round][shownG]) table.rumour(GOODS[shownG] + " 값이 가려졌어요");
                wait = OPEN_T;
                if (++shownG == goods()) close();
            }
        } else if (phase == P_SHOW && --wait == 0) {
            table.shut();
            if (round + 1 >= ROUNDS && (!level9() || round + 1 >= ALL)) {
                phase = P_END;
                over = true;
                lines();
            } else {
                lines();
                round++;
                if (mode == STOCK && round >= ROUNDS) for (int s = 0; s < P; s++) rights[s]++; // one more round: one more right each
                startRound();
            }
        }
    }

    String round() {
        return round < ROUNDS ? (round + 1) + "/" + ROUNDS : "연장 " + (round - ROUNDS + 1);
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (total[s] > total[seat]) p++;
        return p;
    }

    String note(int seat) {
        return total[seat] + "냥" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return total[0];
    }

    String scoreText(int v) {
        return v + "냥";
    }

    // ---- painting ----
    private void paintMode(Graphics g, int top, int w, int bottom) {
        int y = top + 24;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "어느 장터에서 할까요?", w / 2, y, TC);
        y += lineH + 16;
        for (int i = 0; i < 2; i++) {
            int x = w / 2 - 100 + i * 104;
            g.setColor(i == sel ? Ui.ACCENT : Ui.LINE);
            g.fillRoundRect(x - 2, y - 2, 100, 2 * lineH + 56, 18, 18);
            g.setColor(Ui.CARD);
            g.fillRoundRect(x, y, 96, 2 * lineH + 52, 16, 16);
            for (int k = 0; k < (i == 0 ? 3 : 2); k++) tag(g, x + 48 + (2 * k - (i == 0 ? 2 : 1)) * 11 - 8, y + 10, 16, 18, i == 0 ? "" + (k + 2) : null);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, MODES[i], x + 48, y + 38, TC);
            g.setColor(Ui.SUB);
            g.drawString(i == 0 ? "물건 여섯" : "물건 셋", x + 48, y + lineH + 42, TC);
        }
        g.setColor(Ui.SUB);
        g.drawString(sel == 0 ? "두 물건에 값을 몰래 써요" : "몇 개 팔지 먼저 내고 값을 써요", w / 2, y + 2 * lineH + 68, TC);
        status(g, "4 6 으로 고르고 5 로 정해요", w, bottom, Ui.SUB);
    }

    /** Whether seat s is shown as a seller of what it sells: in 물량 only once its turn in the showing has come. */
    private boolean listed(int s) {
        return phase != P_LIST || s < table.opened();
    }

    /** One good's row on the board: its name, the faces of those who sell it, and what it sold at (this round once it is open, else last round). */
    private void row(Graphics g, int k, int y, int rh, int w) {
        boolean me = bot[0] < 0, mine = me && listed(0) && slot(0, k) >= 0;
        boolean open = phase == P_SHOW || phase == P_END || phase == P_OPEN && k < shownG, clear = open && !hid[round][k];
        Ui.pill(g, 4, y, w - 8, rh - 2, mine ? Ui.ACCENT_BG : Ui.CARD);
        int n = 0, i = 0, cy = mode == BASIC ? y + (rh - 2) / 2 : y + 10;
        for (int s = 0; s < P; s++) if (slot(s, k) >= 0 && listed(s)) n++;
        int step = n == 0 ? 0 : Math.min(mode == BASIC ? 16 : 18, 100 / n);
        for (int s = 0; s < P; s++) {
            if (slot(s, k) < 0 || !listed(s)) continue;
            int cx = 46 + i++ * step;
            if (clear && (wins[round][k] >> s & 1) != 0) {
                g.setColor(Ui.GOOD);
                g.fillArc(cx - 8, cy - 8, 17, 17, 0, 360);
            }
            face(g, s, cx, cy, 6);
            if (mode == STOCK) {
                g.setColor(Ui.SUB);
                g.drawString("" + qty[s], cx, y + 19, TC);
            }
        }
        g.setColor(Ui.TEXT);
        if (mine) Arcade.bold(g, GOODS[k], 10, cy - lineH / 2, TL);
        else g.drawString(GOODS[k], 10, cy - lineH / 2, TL);
        int ty = mode == BASIC ? cy - lineH / 2 : y + 17;
        if (mode == STOCK) {
            int all = 0;
            for (int s = 0; s < P; s++) if (slot(s, k) >= 0 && listed(s)) all += qty[s];
            g.setColor(Ui.SUB);
            if (all > 0) g.drawString("모두 " + all + "개", w - 10, y + 3, TR);
        }
        if (open) {
            boolean won = me && (wins[round][k] >> 0 & 1) != 0;
            g.setColor(heads[round][k] == 0 ? Ui.SUB : hid[round][k] ? WARN : won ? GOOD : Ui.TEXT);
            g.drawString(heads[round][k] == 0 ? "안 팔려요" : hid[round][k] ? "가렸어요" : "값 " + sold[round][k] + "  +" + each[round][k] + "냥", w - 10, ty, TR);
        } else if (phase == P_OPEN) {
            g.setColor(Ui.SUB);
            g.drawString("?", w - 10, ty, TR);
        } else if (round > 0 && (hid[round - 1][k] || sold[round - 1][k] > 0)) {
            g.setColor(Ui.SUB);
            g.drawString(hid[round - 1][k] ? "지난 값 가림" : "지난 값 " + sold[round - 1][k], w - 10, ty, TR);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        if (phase == P_MODE) {
            paintMode(g, top, w, bottom);
            return;
        }
        boolean me = bot[0] < 0, picking = me && phase == P_PICK, stocking = me && phase == P_STOCK, talk = pact.talking();
        table.paint(g, top);
        int y = Table.boardTop(top) + 1, my = Table.mineTop(bottom), n = goods(), rh = mode == BASIC ? 19 : 34;
        for (int k = 0; k < n; k++) row(g, k, y + k * rh, rh, w);
        y += n * rh;
        g.setColor(Ui.SUB);
        g.drawString(table.rumours() > 0 ? table.rumour(table.rumours() - 1) : mode == BASIC ? "가장 싼 값을 쓴 사람만 팔아요" : "가장 싼 값이 그 물건을 다 팔아요", w / 2, y, TC);
        // what is the person's: its money, its goods and prices, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 16, my + 10, 6);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 돈 " + total[0] + "냥", 28, my + 4, TL);
        g.setColor(Ui.SUB);
        if (mode == STOCK) g.drawString("팔 권리 " + rights[0] + "장", w - 12, my + 4, TR);
        else if (picking) g.drawString("말 걸기 " + pact.talks + "번", w - 12, my + 4, TR);
        if (mode == BASIC) {
            for (int i = 0; i < 2; i++) {
                int x = 8 + i * 114, k = item[0][i];
                Ui.pill(g, x, my + 18, 110, 14, Ui.RAISED);
                if (picking && i == cg && !talk) {
                    g.setColor(Ui.ACCENT);
                    frame(g, x - 1, my + 17, 112, 16, 1);
                }
                g.setColor(Ui.TEXT);
                g.drawString(GOODS[swapping && i == cg ? swapTo : k], x + 6, my + 19, TL);
                Arcade.bold(g, "값 " + (phase >= P_OPEN ? price[0][i] : cp[i]), x + 58, my + 19, TC);
                if (veil[0] == k) {
                    g.setColor(WARN);
                    g.drawString("가림", x + 104, my + 19, TR);
                }
            }
        } else {
            Ui.pill(g, 8, my + 18, w - 16, 14, Ui.RAISED);
            g.setColor(Ui.TEXT);
            String s = stocking ? GOODS[sg] + "  " + su + "개" : phase == P_DEAL && item[0][0] < 0 && qty[0] == 0 && job == J_STOCK ? "팔 물건을 기다려요"
                : qty[0] == 0 ? "이번에는 쉬어요" : GOODS[item[0][0]] + " " + qty[0] + "개" + (phase >= P_PICK ? "  값 " + (phase >= P_OPEN ? price[0][0] : cp[0]) : "");
            Arcade.bold(g, s, w / 2, my + 19, TC);
        }
        String a, b = "# 점수  0 소문";
        int color = Ui.SUB;
        if (swapping) {
            a = GOODS[item[0][cg]] + " 대신 " + GOODS[swapTo] + " 팔까요";
            b = "4 6 물건  5 바꾸기  9 그만";
            color = Ui.ACCENT;
        } else if (picking) {
            a = mode == BASIC ? "4 6 물건  2 8 값  5 내기  * 말 걸기" : "2 8 값  5 내기  * 말 걸기";
            if (mode == BASIC && !used[0]) b = "7 가리기  9 바꾸기  # 점수  0 소문";
            color = Ui.ACCENT;
        } else if (stocking) {
            a = "4 6 물건  2 8 개수  5 정하기";
            color = Ui.ACCENT;
        } else if (phase == P_LIST) {
            a = "누가 무엇을 파는지 봐요";
        } else if (phase == P_OPEN) {
            a = "가장 싼 값을 열어요";
        } else if (phase == P_SHOW || phase == P_END) {
            a = got[0] > 0 ? "이번에 " + got[0] + "냥 벌었어요" : "이번에는 못 팔았어요";
            color = got[0] > 0 ? GOOD : BAD;
        } else {
            a = mode == STOCK && job == J_STOCK ? "모두 팔 물건을 정하고 있어요" : "모두 값을 정하고 있어요";
        }
        g.setColor(color);
        g.drawString(a, w / 2, my + 33, TC);
        g.setColor(Ui.SUB);
        g.drawString(b, w / 2, my + 45, TC);
        if (!table.paintOver(g, this, top, bottom, shown, "냥")) pact.paint(g, Table.boardTop(top), bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "아홉이 장터에서 물건을 팔아요", "물건은 여섯 가지이고", "한 가지를 셋이 팔아요", "나는 두 가지를 팔아요", "네 판 동안 돈을", "가장 많이 벌면 이겨요"},
            {"값과 돈", "판마다 내 두 물건에", "값 1 에서 5 를 몰래 써요", "가장 싼 값을 쓴 사람만 팔아요", "버는 돈은 파는 사람 수에", "쓴 값을 곱한 만큼이에요", "값이 같으면 똑같이 나눠요"},
            {"가리기와 바꾸기", "둘 중 하나를 한 번만 써요", "가리기는 이번 판 한 물건의", "값과 판 사람을 감춰요", "바꾸기는 내 물건 하나를", "다른 물건으로 바꿔요", "바꾸면 모두에게 알려져요"},
            {"말 걸기", "같은 물건을 파는 친구에게", "판마다 두 번 말을 걸어요", "같이 5 를 쓰자고 하거나", "내가 양보한다고 해요", "약속한 친구가 쓴 값은", "판이 열릴 때 나만 봐요"},
            {"물량 장터", "물건은 셋, 팔 권리는 여섯 장", "판마다 무엇을 몇 개 팔지", "먼저 내고 모두에게 보여요", "그다음 값을 몰래 써요", "가장 싼 값을 쓴 사람이", "그 물건 개수에 값을 곱해 벌어요"},
            {"키와 시간", "4 6 물건, 2 8 값, 5 내기", "7 가리기, 9 바꾸기", "* 말 걸기, # 점수판, 0 소문", "값 쓰는 시간은 25초예요", "시간이 다 되면", "보이는 값 그대로 내요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        Ui.panel(g, cx - 100, y, 200, 40);
        for (int i = 0; i < 3; i++) {
            int x = cx - 84 + i * 34;
            if (i == 0) {
                g.setColor(Ui.GOOD);
                g.fillArc(x - 9, y + 3, 19, 19, 0, 360);
            }
            face(g, i + 1, x, y + 12, 7);
            tag(g, x - 7, y + 23, 15, 14, "" + (i == 0 ? 2 : i + 3));
        }
        g.setColor(Ui.TEXT);
        g.drawString("셋이 팔고 2 가", cx + 52, y + 6, TC);
        g.drawString("가장 싸면 6냥", cx + 52, y + 21, TC);
        return 44;
    }
}
