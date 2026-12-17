/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 색 맞춰 나누기 (G64), the person and seven bots: four pairs of two, and nobody knows who its partner is until
 * the round is over. There are five colours and every seat holds two of them, for all to see. Three rounds, and
 * in each every seat is the host once: twenty-four deals. A deal draws a condition of three to five colours. The
 * host takes one of them (one it holds) and, for each of the others, lets one seat that holds that colour join
 * (a seat joins for one colour only). The pot is the round's base (5, 5, then 10) times the number of colours.
 * The host says how the pot is shared; if everyone who joined takes the plan it is paid out as said, and if
 * anyone refuses the deal is off and the host alone gets the base. At the end the pairs are shown and a pair's
 * two scores are added: the bigger sum is ahead, and of two level pairs the one with the higher single score.
 *
 * A plan is one favoured seat and what it gets; the rest of the pot is shared evenly among the others (the odd
 * points to the host first, then in the order of the colours). The person builds one from three starts, 고르게
 * (everyone the base), 내가 반 (half to the host) and 몰아주기 (half to one who joined), and moves the favoured
 * seat's share five points at a time.
 *
 * It sits on the shared table of many (Table.java) and uses promises (Pact.java), three times of speaking a
 * round: 「서로 몰아주기로 해요」 (whichever of the two hosts gives the other half the pot or more, and the other
 * takes the plan), 「서로 고르게 나눠요」 (the other gets the base or more) and 「내 안을 받아 줘요」 (the seat takes
 * the asker's plan if it gives it a point or more). A promise is held against the first deal in which one of
 * the two hosts and the other has joined, if it stood before that deal's plan was fixed: the plan and the
 * answers are public, so whoever went back on it is seen to. Besides promises a seat's trust in a host goes up
 * when it is paid more than the base and down when it is offered less than half of it.
 *
 * What a bot reads: the colours, the scores, every plan and answer so far (all public), and of the hidden
 * things only its own temperament, its own trust and its own promises. Never who is whose partner: a bot only
 * guesses, as the one who has been most generous to it (보통 and 어려움), takes anything from that seat and, at
 * 어려움, gives it half the pot. 쉬움 shares and answers at random. 보통 asks five points over the base for
 * itself where that leaves the others six tenths of it. 어려움 keeps, for every seat, the smallest share it has been seen to take and asks as much as those
 * who joined should still take. A bot that joined takes its share when it is at least a part of the base that
 * goes by its temperament, less with trust and more without (least()); a promise it means to keep binds it, and
 * a host that means to break one takes half the pot instead.
 *
 * Decided here, where the plan's G64 section leaves it open: the colours are dealt so that every colour is held
 * by three seats or four (then the seats that are needed can always be found); the condition always has one of
 * the host's colours; the host order is the seats in turn from a seat the seed picks; a plan is put once (no
 * second try); the answer to it is 5 or # within 8 s and the host has 20 s. The score board is 9 here, because
 * # refuses a plan (while the board is up 9 or # shuts it).
 */

import javax.microedition.lcdui.Graphics;

final class ColorShares extends Game implements Pact.Host {
    static final int P = 8, COLORS = 5, ROUNDS = 3, DEALS = ROUNDS * P;
    static final int[] BASE = {5, 5, 10};
    static final String[] COLOR = {"빨강", "파랑", "초록", "노랑", "보라"};
    static final int P_ROUND = 0, P_JOB = 1, P_HOST = 2, P_PLAN = 3, P_ANSWER = 4, P_OPEN = 5, P_SHOW = 6, P_PAIRS = 7, P_END = 8;
    static final int J_TALK = 0, J_SEATS = 1, J_PLAN = 2, J_ANSWERS = 3;
    static final int HOST_T = 200, ANSWER_T = 80, PLAN_T = 12, SHOW_T = 22, ROUND_T = 20, PAIRS_T = 70, PAIR_EACH = 12, TALKS = 3;
    static final int TAKE = 1, REFUSE = 2;
    /** The three starts of a plan; from ALL on, half the pot to the seat that joined at slot tmpl - ALL + 1. */
    static final int EVEN = 0, HALF = 1, ALL = 2;
    /** The least share a seat takes, in hundredths of the base, by temperament (Pact.LOYAL ..), and what moves it. */
    static final int[] LEAST = {60, 40, 80, 20};
    static final int TRUST_STEP = 15, CROWD_STEP = 20, LEADER_STEP = 20, FLOOR0 = 60, EASY_TAKES = 85, HARD_MOST = 50;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat uses none of this. It shares evenly as host, takes a share of the base or more, and makes and takes no promise. */
    final boolean[] mute = new boolean[P];
    /** For the checks: a quiet seat makes and takes no promise, and plays as its level otherwise. */
    final boolean[] quiet = new boolean[P];
    /** Each seat's two colours (public), its partner (hidden to the end) and its own score. */
    final int[][] hue = new int[P][2];
    final int[] mate = new int[P], score = new int[P];
    /** What is public and the bots keep: the points over the base that host h has offered seat x in all, the smallest part of the base x has been seen to take, and whom x takes for its partner (-1 = nobody). */
    final int[][] gave = new int[P][P];
    final int[] floor = new int[P], guess = new int[P];
    /** The first deal a promise is held against. */
    final int[] born = new int[Pact.MAX];
    int first, round, turn, phase, wait, job, jobSlot, brokenDeals;
    /** The deal: its host, the condition (nc colours), the pot; slot by slot (0 = the host) the colour, the seat, the share and the answer. */
    int host, nc, pot;
    final int[] cond = new int[COLORS], colOf = new int[COLORS], seatOf = new int[COLORS], share = new int[COLORS], ans = new int[COLORS];
    /** The plan: the favoured slot and what it gets. The person's start for it and where its cursor is (nc = on the plan). */
    int fav, amt, tmpl, cur;
    boolean fixed, done, judging;
    private final int[] pref = new int[P];
    /** The pairs in finishing order, each by its lower seat: for the last screen. */
    final int[] pairs = new int[P / 2];

    int id() {
        return 64;
    }

    int tags() {
        return tags(PACT, 0, BUNDLE2);
    }

    String name() {
        return "색 맞춰 나누기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int i = 0; i < 3; i++) {
            g.setColor(Ui.HUE[i]);
            g.fillRoundRect(cx - 10 + i * 7, cy - 9, 6, 8, 3, 3);
        }
        g.setColor(Ui.KIND[PACT - 1]);
        g.fillRect(cx - 10, cy + 3, 12, 6);
        g.setColor(Ui.ACCENT);
        g.fillRect(cx + 2, cy + 3, 8, 6);
    }

    void begin() {
        table.clear();
        pact.begin();
        // The colours: sixteen cards, one colour four times and the others three, two different ones to a seat.
        int[] cards = new int[2 * P];
        int big = rnd.nextInt(1000) % COLORS;
        boolean good = false;
        for (int tries = 0; tries < 400 && !good; tries++) {
            int k = 0;
            for (int c = 0; c < COLORS; c++) for (int i = 0; i < (c == big ? 4 : 3); i++) cards[k++] = c;
            shuffle(cards, cards.length);
            good = true;
            for (int s = 0; s < P; s++) good &= cards[2 * s] != cards[2 * s + 1];
        }
        for (int s = 0; s < P; s++) {
            int a = good ? cards[2 * s] : s % COLORS, b = good ? cards[2 * s + 1] : (s + 1 + s / COLORS) % COLORS;
            hue[s][0] = Math.min(a, b);
            hue[s][1] = Math.max(a, b);
        }
        int[] seats = new int[P];
        for (int s = 0; s < P; s++) seats[s] = s;
        shuffle(seats, P);
        for (int s = 0; s < P; s += 2) {
            mate[seats[s]] = seats[s + 1];
            mate[seats[s + 1]] = seats[s];
        }
        first = rnd.nextInt(1000) % P;
        for (int s = 0; s < P; s++) {
            score[s] = pref[s] = 0;
            floor[s] = FLOOR0;
            guess[s] = -1;
            for (int o = 0; o < P; o++) gave[s][o] = 0;
        }
        for (int p = 0; p < Pact.MAX; p++) born[p] = 0;
        for (int i = 0; i < COLORS; i++) {
            cond[i] = colOf[i] = share[i] = ans[i] = 0;
            seatOf[i] = -1;
        }
        for (int i = 0; i < P / 2; i++) pairs[i] = 0;
        round = turn = brokenDeals = host = nc = pot = fav = amt = tmpl = cur = jobSlot = 0;
        fixed = done = judging = false;
        startRound();
    }

    private void shuffle(int[] a, int n) {
        for (int i = n - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
    }

    // ---- what is counted ----
    /** The pot of a deal: the round's base times the number of colours in the condition. */
    static int pot(int round, int colours) {
        return BASE[round] * colours;
    }

    static int half(int pot) {
        return (pot + 1) / 2;
    }

    /**
     * A plan as shares, slot by slot: slot {@code fav} of {@code n} gets {@code amt}, and what is left of the pot is
     * shared evenly among the others, the odd points one each from the lowest slot (the host is slot 0). They add up to the pot.
     */
    static int[] shares(int pot, int n, int fav, int amt) {
        int[] out = new int[n];
        int rest = pot - amt, k = 0;
        for (int i = 0; i < n; i++) {
            if (i == fav) out[i] = amt;
            else out[i] = rest / (n - 1) + (k++ < rest % (n - 1) ? 1 : 0);
        }
        return out;
    }

    int sum(int s) {
        return score[s] + score[mate[s]];
    }

    private int top(int s) {
        return Math.max(score[s], score[mate[s]]);
    }

    /** Whether seat a's pair is ahead of seat b's: the bigger sum, and of two level sums the higher single score. */
    boolean ahead(int a, int b) {
        return sum(a) > sum(b) || sum(a) == sum(b) && top(a) > top(b);
    }

    /** The pair's place: 1 for the first pair, both of a pair the same. */
    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (s < mate[s] && ahead(s, seat)) p++;
        return p;
    }

    String note(int seat) {
        return sum(seat) + "점 짝 " + seat(mate[seat]);
    }

    int score() {
        return sum(0);
    }

    String scoreText(int v) {
        return "편 합 " + v + "점";
    }

    String round() {
        return Math.min(dealNo() + 1, DEALS) + "/" + DEALS;
    }

    int dealNo() {
        return round * P + turn;
    }

    boolean holds(int s, int c) {
        return hue[s][0] == c || hue[s][1] == c;
    }

    private boolean inCond(int c) {
        for (int i = 0; i < nc; i++) if (cond[i] == c) return true;
        return false;
    }

    /** The slot seat {@code s} has in the deal, -1 if it is not in it. */
    int slotOf(int s) {
        for (int i = 0; i < nc; i++) if (seatOf[i] == s) return i;
        return -1;
    }

    /** Whether seat x is the host of a deal still to come. Public: the host order is the seats in turn. */
    boolean hostsLater(int x) {
        return round < ROUNDS - 1 || (x - first + P) % P > turn - (phase == P_ROUND ? 1 : 0);
    }

    /** Whether seat x alone has the highest score. */
    boolean lead(int x) {
        for (int s = 0; s < P; s++) if (s != x && score[s] >= score[x]) return false;
        return true;
    }

    private int lvl(int s) {
        return bot[s] < 0 ? -1 : bot[s];
    }

    // ---- a round and a deal ----
    private void startRound() {
        for (int s = 0; s < P; s++) {
            table.say(s, score[s] + "점");
            table.seal(s, false);
        }
        table.lit(-1);
        nc = 0;
        fixed = false;
        pact.phase(TALKS);
        phase = P_ROUND;
        job = J_TALK;
        wait = ROUND_T;
        busy = true;
    }

    private void startDeal() {
        host = (first + turn) % P;
        nc = 3 + rnd.nextInt(1000) % 3;
        int[] c = new int[COLORS];
        for (int i = 0; i < COLORS; i++) c[i] = i;
        shuffle(c, COLORS);
        boolean has = false;
        for (int i = 0; i < nc; i++) has |= holds(host, c[i]);
        if (!has) c[nc - 1] = hue[host][rnd.nextInt(1000) % 2]; // the condition always has a colour the host holds
        for (int i = 0; i < nc; i++) { // in the order of the colours
            int low = i;
            for (int j = i + 1; j < nc; j++) if (c[j] < c[low]) low = j;
            cond[i] = c[low];
            c[low] = c[i];
        }
        pot = pot(round, nc);
        for (int i = 0; i < COLORS; i++) {
            seatOf[i] = -1;
            share[i] = ans[i] = 0;
        }
        fav = tmpl = cur = 0;
        amt = BASE[round];
        fixed = done = false;
        table.lit(host);
        phase = P_JOB;
        job = J_SEATS;
        busy = true;
    }

    /** The bots' work: their promises as a round begins; in a deal the seats that join, the host's plan, then each joined bot's answer, one a call. */
    boolean think() {
        if (job == J_TALK) return pact.think();
        if (job == J_SEATS) {
            chooseSeats();
            if (bot[host] < 0) { // the person hosts: the seats stand as a start, the plan is 고르게
                cur = inCond(hue[host][0]) && inCond(hue[host][1]) ? 0 : 1;
                template(EVEN);
                phase = P_HOST;
                clock(HOST_T);
                return true;
            }
            job = J_PLAN;
            return false;
        }
        if (job == J_PLAN) {
            botPlan();
            fixed = true;
            ans[0] = TAKE;
            job = J_ANSWERS;
            jobSlot = 1;
            return false;
        }
        while (jobSlot < nc && bot[seatOf[jobSlot]] < 0) jobSlot++; // the person answers with a key
        if (jobSlot < nc) {
            int r = rnd.nextInt(100);
            ans[jobSlot] = takes(jobSlot, r) ? TAKE : REFUSE;
            table.seal(seatOf[jobSlot], true);
            jobSlot++;
            return false;
        }
        int mine = slotOf(0);
        if (bot[0] < 0 && mine > 0) {
            phase = P_ANSWER;
            clock(ANSWER_T);
        } else if (bot[0] < 0 && host == 0) {
            open();
        } else {
            phase = P_PLAN;
            wait = PLAN_T;
        }
        return true;
    }

    // ---- who joins ----
    /** The seats for the colours after the host's, from slot i on: for each colour the best liked seat that holds it and is not in yet, going back when a later colour finds nobody. */
    private boolean seatFrom(int i) {
        if (i == nc) return true;
        boolean[] tried = new boolean[P];
        for (int k = 0; k < P; k++) {
            int best = -1;
            for (int s = 0; s < P; s++) {
                if (tried[s] || s == host || !holds(s, colOf[i])) continue;
                boolean in = false;
                for (int j = 1; j < i; j++) in |= seatOf[j] == s;
                if (!in && (best < 0 || pref[s] > pref[best])) best = s;
            }
            if (best < 0) return false;
            tried[best] = true;
            seatOf[i] = best;
            if (seatFrom(i + 1)) return true;
        }
        return false;
    }

    /** The deal with the host on colour {@code hc}: one seat a colour, nobody twice. Returns how well the host likes who joined, -1 if the colours cannot be filled. */
    int build(int hc) {
        colOf[0] = hc;
        seatOf[0] = host;
        int k = 1, liked = 0;
        for (int i = 0; i < nc; i++) if (cond[i] != hc) colOf[k++] = cond[i];
        if (!seatFrom(1)) return -1;
        for (int i = 1; i < nc; i++) liked += pref[seatOf[i]];
        return liked;
    }

    /** How well bot h likes having seat x in its deal: by its own promises, guess and trust, and by what is public. */
    private int liking(int h, int x) {
        return (live(h, x, false) >= 0 ? 4 : 0) + (guess[h] == x ? 3 : 0) + pact.trust[h][x] - (lead(x) ? 2 : 0) - (bot[h] == HARD ? (floor[x] - FLOOR0) / 20 : 0);
    }

    private void chooseSeats() {
        int h = host;
        boolean plain = bot[h] < 0 || mute[h];
        for (int s = 0; s < P; s++) pref[s] = plain ? 0 : bot[h] == EASY ? rnd.nextInt(100) : liking(h, s) * 8 + rnd.nextInt(8); // seats liked alike: the seed picks
        int a = hue[h][0], b = hue[h][1];
        if (inCond(a) && inCond(b) && !plain) {
            int la = build(a), lb = build(b);
            if (la >= lb) build(a);
        } else {
            build(inCond(a) ? a : b);
        }
    }

    // ---- promises, as they bear on a deal ----
    /** The latest standing promise between a and b that is held against this deal, -1 if none. {@code bound}: only one that binds b to take a's plan. */
    int live(int a, int b, boolean bound) {
        for (int p = pact.np - 1; p >= 0; p--) {
            if (pact.state[p] != Pact.LIVE || born[p] > dealNo()) continue;
            int f = pact.from[p], t = pact.to[p];
            if (!(f == a && t == b || f == b && t == a)) continue;
            if (bound && Pact.kind(pact.offer[p]) == Pact.VOTE && f != a) continue;
            return p;
        }
        return -1;
    }

    /** Whether a promise is already made or asked between the two: there is no second one meanwhile. */
    private boolean tied(int a, int b) {
        for (int p = 0; p < pact.np; p++) {
            int st = pact.state[p], f = pact.from[p], t = pact.to[p];
            if ((st == Pact.LIVE || st == Pact.ASKED || st == Pact.WAITING) && (f == a && t == b || f == b && t == a)) return true;
        }
        return false;
    }

    /** Whether the plan gives slot i what promise p says the one who joined is to get. */
    boolean conforms(int p, int i) {
        int k = Pact.kind(pact.offer[p]);
        return share[i] >= (k == Pact.TOGETHER ? half(pot) : k == Pact.APART ? BASE[round] : 1);
    }

    private boolean keeps(int p, int s) {
        judging = true;
        boolean k = pact.keeps(p, s);
        judging = false;
        return k;
    }

    // ---- the bots ----
    private void template(int t) {
        tmpl = t;
        fav = t < ALL ? 0 : t - ALL + 1;
        amt = t == EVEN ? BASE[round] : half(pot);
        setShares();
    }

    private void setShares() {
        int[] s = shares(pot, nc, fav, amt);
        for (int i = 0; i < nc; i++) share[i] = s[i];
    }

    /** The host bot's plan. It reads what is public and its own promises and guess. */
    private void botPlan() {
        int h = host, base = BASE[round], r = rnd.nextInt(100);
        fav = 0;
        amt = base;
        if (!mute[h]) {
            int bound = -1, at = 0;
            for (int i = 1; i < nc; i++) { // its latest standing promise with a seat that joined binds it, kept or broken
                int p = live(h, seatOf[i], false);
                if (p > bound && Pact.kind(pact.offer[p]) != Pact.VOTE) {
                    bound = p;
                    at = i;
                }
            }
            int g = guess[h] < 0 ? -1 : slotOf(guess[h]);
            if (bound >= 0) {
                if (!keeps(bound, h)) amt = half(pot); // going back on it: half the pot to itself
                else if (Pact.kind(pact.offer[bound]) == Pact.TOGETHER) {
                    fav = at;
                    amt = half(pot);
                }
            } else if (bot[h] == EASY) {
                if (r >= 85) fav = 1 + r % (nc - 1);
                if (r >= 60) amt = half(pot);
            } else if (bot[h] == NORMAL) { // five over the base, where that leaves the others six tenths of it
                if ((pot - base - 5) / (nc - 1) * 100 >= FLOOR0 * base) amt = base + 5;
            } else if (g > 0) { // 어려움: half the pot to the seat it takes for its partner
                fav = g;
                amt = half(pot);
            } else { // 어려움: as much as those who joined have been seen to stand for
                int need = 0;
                for (int i = 1; i < nc; i++) need = Math.max(need, floor[seatOf[i]]);
                while (amt + 5 <= pot && (pot - amt - 5) / (nc - 1) * 100 >= need * base) amt += 5;
            }
        }
        setShares();
    }

    /**
     * The least share, in hundredths of the base, that bot x takes from host h (0 = anything, even nothing). It reads
     * x's own temperament, trust and guess, the plan, and what is public. {@code r} is 0 ~ 99 from the seed.
     */
    int least(int x, int h, int r) {
        if (pact.grudge[x][h]) return 1000;
        if (guess[x] >= 0 && (guess[x] == h || guess[x] == seatOf[fav])) return 0; // the pot goes to its pair, it reckons
        int t = pact.temper[x], v = LEAST[t];
        if (t == Pact.WIND) v = Math.max(20, v - CROWD_STEP * (pact.crowd(h) - 1));
        if (t == Pact.FICKLE) v += r % 81;
        v -= TRUST_STEP * pact.trust[x][h];
        if (bot[x] == HARD) v = Math.min(v, HARD_MOST) + (lead(h) ? LEADER_STEP : 0); // 어려움 reckons a share beats none, but does not feed the seat in the lead
        return Math.max(1, v);
    }

    /** Whether the bot at slot i takes the plan. */
    boolean takes(int i, int r) {
        int x = seatOf[i], base = BASE[round];
        if (mute[x]) return share[i] >= base;
        int p = live(host, x, true);
        if (p >= 0 && conforms(p, i)) return keeps(p, x); // its promise is to take this plan: kept or broken
        if (bot[x] == EASY) return share[i] >= 1 && r < EASY_TAKES;
        int t = least(x, host, r);
        return t == 0 || share[i] >= 1 && share[i] * 100 >= t * base;
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to] || quiet[from] || quiet[to] || phase >= P_PAIRS || tied(from, to)) return 0;
        out[0] = Pact.offer(Pact.TOGETHER, 0, 0);
        if (!pact.person(from)) return phase == P_ROUND ? 1 : 0; // a bot offers the one thing, as a round begins
        out[1] = Pact.offer(Pact.APART, 0, 0);
        out[2] = Pact.offer(Pact.VOTE, 0, 0);
        return 3;
    }

    /**
     * In a deal (the game asking whether a seat keeps its word in it): the one who joined gets a share by taking the plan
     * and nothing by refusing; the host gains by keeping while the other still has a deal to host, and by breaking when
     * it has none. When asked: a promise is worth making with a seat that still hosts, more with the seat taken for the
     * partner, less with the seat in the lead.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        int k = Pact.kind(offer);
        if (judging) return k == Pact.VOTE || seat != host ? (keep ? 1 : 0) : keep == hostsLater(other) ? 1 : 0;
        if (!keep) return 0;
        int g = guess[seat] == other ? 1 : 0;
        if (k == Pact.VOTE) return asker ? 1 : g - 1;
        return (hostsLater(other) || hostsLater(seat) ? (k == Pact.TOGETHER ? 1 : 0) : -1) + g - (lead(other) ? 1 : 0);
    }

    public void apply(int p) {
        born[p] = dealNo() + (phase != P_ROUND && fixed ? 1 : 0); // made after a plan was fixed: it is for the deals after
    }

    public String say(int offer, int told) {
        int k = Pact.kind(offer);
        return k == Pact.TOGETHER ? "서로 몰아주기로 해요" : k == Pact.APART ? "서로 고르게 나눠요" : "내 안을 받아 줘요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    private void lean(int who, int whom, int by) {
        pact.trust[who][whom] = Math.max(-Pact.TRUST_MAX, Math.min(Pact.TRUST_MAX, pact.trust[who][whom] + by));
    }

    // ---- the deal is put, answered, opened ----
    private void propose() {
        fixed = true;
        ans[0] = TAKE;
        time = full = 0;
        phase = P_JOB;
        job = J_ANSWERS;
        jobSlot = 1;
        busy = true;
        sound(Sound.MOVE);
    }

    private void answer(int a) {
        ans[slotOf(0)] = a;
        table.seal(0, true);
        open();
    }

    private void open() {
        time = full = 0;
        table.open();
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    /** Every answer is open: the pot is paid as planned, or the deal is off and the host alone gets the base. Then what the deal showed is kept. */
    private void resolve() {
        int base = BASE[round], h = host;
        done = true;
        for (int i = 1; i < nc; i++) done &= ans[i] == TAKE;
        if (done) {
            for (int i = 0; i < nc; i++) score[seatOf[i]] += share[i];
        } else {
            score[h] += base;
            brokenDeals++;
        }
        for (int i = 1; i < nc; i++) {
            int x = seatOf[i], part = share[i] * 100 / base;
            gave[h][x] += share[i] - base;
            if (ans[i] != TAKE) floor[x] = Math.max(floor[x], Math.min(100, part + 20));
            else if (part >= 1 && part < floor[x]) floor[x] = part;
            if (done && share[i] > base) lean(x, h, 1); // more than the base: a gift
            else if (share[i] * 2 < base) lean(x, h, -1); // under half the base: short-changed, taken or not
        }
        for (int p = 0; p < pact.np; p++) { // the promises this deal is the first chance of
            if (pact.state[p] != Pact.LIVE || born[p] > dealNo()) continue;
            int f = pact.from[p], t = pact.to[p], x = f == h ? t : t == h ? f : -1, i = x < 0 ? -1 : slotOf(x);
            if (i <= 0 || Pact.kind(pact.offer[p]) == Pact.VOTE && f != h) continue;
            boolean hostKept = conforms(p, i), joinedKept = !hostKept || ans[i] == TAKE;
            pact.settle(p, f == h ? hostKept : joinedKept, f == h ? joinedKept : hostKept);
        }
        for (int x = 0; x < P; x++) { // whom each bot takes for its partner: the one who has offered it the most over the base
            if (lvl(x) < NORMAL || mute[x]) continue;
            int g = guess[x];
            for (int k = 1; k < P; k++) { // level seats: the one it had, else the next one round the table
                int o = (x + k) % P;
                if (gave[o][x] > (g < 0 ? 0 : gave[g][x])) g = o;
            }
            guess[x] = g >= 0 && gave[g][x] > 0 ? g : -1;
        }
        for (int s = 0; s < P; s++) table.say(s, score[s] + "점");
        phase = P_SHOW;
        wait = SHOW_T;
        int mine = slotOf(0);
        if (mine >= 0) sound(done || mine == 0 ? Sound.GOOD : Sound.BAD);
    }

    private void next() {
        table.shut();
        if (++turn == P) {
            turn = 0;
            if (++round == ROUNDS) {
                showPairs();
                return;
            }
            startRound();
        } else {
            startDeal();
        }
    }

    private void showPairs() {
        int k = 0;
        for (int s = 0; s < P; s++) if (s < mate[s]) pairs[k++] = s;
        for (int i = 1; i < P / 2; i++) for (int j = i; j > 0 && ahead(pairs[j], pairs[j - 1]); j--) {
            int t = pairs[j];
            pairs[j] = pairs[j - 1];
            pairs[j - 1] = t;
        }
        for (int s = 0; s < P; s++) table.say(s, bot[s] < 0 ? score[s] + "점" : Pact.TEMPERS[pact.temper[s]]);
        table.lit(-1);
        nc = 0;
        phase = P_PAIRS;
        wait = PAIRS_T;
        sound(Sound.BIG);
    }

    // ---- the person ----
    /** The next seat for slot i, going {@code step}: one that holds the colour and is not in the deal. */
    private void cycle(int i, int step) {
        for (int k = 1; k < P; k++) {
            int s = ((seatOf[i] + step * k) % P + P) % P;
            if (s == host || !holds(s, colOf[i]) || slotOf(s) >= 0) continue;
            seatOf[i] = s;
            return;
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_PAIRS) return;
        if (table.scores) { // the score board is on 9 here: # refuses a plan. Up, either shuts it
            if (code == '9' || code == '#') table.key('#');
            return;
        }
        if (pact.key(code, act)) return;
        if (table.all || code == '0') {
            table.key(code);
            return;
        }
        if (code == '9') {
            table.key('#');
        } else if (phase == P_ANSWER) {
            if (act == FIRE) answer(TAKE);
            else if (code == '#') answer(REFUSE);
        } else if (phase == P_HOST && cur < nc) { // who joins, colour by colour
            if (act == LEFT || act == RIGHT) {
                if (cur == 0) {
                    build(colOf[0] == hue[0][0] ? hue[0][1] : hue[0][0]);
                    template(EVEN);
                } else {
                    cycle(cur, act == LEFT ? -1 : 1);
                }
                sound(Sound.MOVE);
            } else if (act == FIRE || act == DOWN) {
                cur++;
            } else if (act == UP && cur > (inCond(hue[0][0]) && inCond(hue[0][1]) ? 0 : 1)) {
                cur--;
            }
        } else if (phase == P_HOST) { // the plan
            if (act == LEFT || act == RIGHT) {
                template((tmpl + (act == LEFT ? nc : 1)) % (nc + 1));
                sound(Sound.MOVE);
            } else if (act == UP || act == DOWN) {
                amt = Math.max(0, Math.min(pot, amt + (act == UP ? 5 : -5)));
                setShares();
            } else if (act == FIRE) {
                propose();
            }
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_ROUND) {
            if (pact.ui != Pact.U_IN && --wait <= 0) startDeal(); // an offer to the person is answered first (it runs out by itself)
        } else if (phase == P_HOST) {
            if (timeUp()) propose(); // out of time: the plan as it stands (고르게 if untouched)
        } else if (phase == P_PLAN) {
            if (--wait <= 0) open();
        } else if (phase == P_ANSWER) {
            if (timeUp()) answer(TAKE); // out of time: taken
        } else if (phase == P_OPEN) {
            if (table.opening()) resolve();
        } else if (phase == P_SHOW) {
            if (--wait <= 0) next();
        } else if (phase == P_PAIRS && --wait <= 0) {
            phase = P_END;
            over = true;
        }
    }

    // ---- painting ----
    private void chip(Graphics g, int x, int y, int c, boolean named) {
        int w = named ? 34 : 11;
        Ui.pill(g, x, y, w, 14, Ui.HUE[c]);
        g.setColor(Ui.INK);
        g.drawString(named ? (c + 1) + COLOR[c] : "" + (c + 1), x + w / 2, y + 1, TC);
    }

    private String planName() {
        return tmpl == EVEN ? "고르게" : tmpl == HALF ? "내가 반" : seat(seatOf[tmpl - ALL + 1]) + " 몰아주기";
    }

    private void paintDeal(Graphics g, int y, int w, int base, boolean me) {
        face(g, host, 14, y + 7, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, host == 0 && me ? "내가 주인이에요" : "주인 " + seat(host), 26, y + 1, TL);
        g.setColor(Ui.ACCENT);
        Arcade.bold(g, "판돈 " + pot + "점", w - 8, y + 1, TR);
        boolean planned = fixed || phase == P_HOST;
        int x0 = (w - nc * 46) / 2, refused = -1;
        for (int i = 0; i < nc; i++) {
            int cx = x0 + i * 46 + 23, s = seatOf[i];
            Ui.pill(g, cx - 22, y + 15, 44, 87, i == 0 ? Ui.RAISED : Ui.CARD);
            if (phase == P_HOST && me && (cur == i || cur == nc && fav == i) && !pact.talking()) {
                g.setColor(Ui.ACCENT);
                frame(g, cx - 23, y + 14, 46, 89, 2);
            }
            chip(g, cx - 17, y + 17, seatOf[0] < 0 ? cond[i] : colOf[i], true); // before anyone has joined: the condition as drawn
            if (s < 0) continue;
            face(g, s, cx, y + 43, 8);
            g.setColor(Ui.TEXT);
            g.drawString(seat(s), cx, y + 52, TC);
            if (planned) {
                g.setColor(Ui.TEXT);
                Arcade.bold(g, share[i] + "점", cx, y + 64, TC);
                Ui.bar(g, cx - 18, y + 78, 36, share[i], pot, tint());
            }
            boolean shown = phase == P_SHOW || phase == P_OPEN && table.opened() > s || s == 0 && me && ans[i] != 0;
            if (i == 0) {
                g.setColor(Ui.SUB);
                g.drawString("주인", cx, y + 87, TC);
            } else if (shown) {
                g.setColor(ans[i] == TAKE ? GOOD : BAD);
                g.drawString(ans[i] == TAKE ? "받기" : "싫어요", cx, y + 87, TC);
                if (ans[i] != TAKE && refused < 0) refused = s;
            } else if (ans[i] != 0) {
                g.setColor(Ui.SUB);
                g.drawString("답함", cx, y + 87, TC);
            }
        }
        String s;
        int color = Ui.SUB;
        if (phase == P_SHOW) {
            s = done ? "모두 받았어요. 몫대로 가져가요" : (refused == 0 && me ? "내가 싫다고 했어요" : who(Math.max(refused, 0)) + " 싫대요") + ". 주인만 " + base + "점";
            color = done ? GOOD : BAD;
        } else if (phase == P_ANSWER) {
            s = "내 몫은 " + share[slotOf(0)] + "점이에요. 받을까요?";
            color = Ui.ACCENT;
        } else if (phase == P_HOST) {
            s = cur < nc ? "색마다 낄 사람을 정해요" : "몫을 어떻게 나눌지 정해요";
        } else if (phase == P_OPEN) {
            s = "답을 하나씩 열어요";
        } else {
            s = fixed ? "낀 사람들이 답을 정해요" : "주인이 생각하고 있어요";
        }
        g.setColor(color);
        g.drawString(s, w / 2, y + 103, TC);
        if (table.rumours() > 0) {
            g.setColor(Ui.SUB);
            g.drawString(table.rumour(table.rumours() - 1), w / 2, y + 115, TC);
        }
    }

    private void paintRound(Graphics g, int y, int w, int base, boolean me) {
        Ui.panel(g, 30, y + 6, w - 60, 64);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, (round + 1) + "판", w / 2, y + 12, TC);
        g.setColor(Ui.SUB);
        g.drawString("기본 점수는 " + base + "점이에요", w / 2, y + 30, TC);
        g.drawString("여덟이 한 번씩 주인이 돼요", w / 2, y + 46, TC);
        if (me) {
            g.setColor(Ui.ACCENT);
            g.drawString("* 로 말을 걸 수 있어요", w / 2, y + 78, TC);
        }
        table.paintRumours(g, y + 92, lineH - 1);
    }

    private void paintPairs(Graphics g, int y, int w) {
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "짝을 밝혀요", w / 2, y, TC);
        int open = Math.min(P / 2, 1 + (PAIRS_T - wait) / PAIR_EACH);
        for (int r = 0; r < P / 2; r++) {
            if (phase == P_PAIRS && r < P / 2 - open) continue; // the last pair first
            int a = pairs[r], b = mate[a], ry = y + 16 + r * 27;
            Ui.pill(g, 6, ry, w - 12, 24, a == 0 || b == 0 ? Ui.RAISED : Ui.CARD);
            g.setColor(place(a) == 1 ? Ui.ACCENT : Ui.SUB);
            g.drawString(place(a) + "등", 12, ry + 6, TL);
            face(g, a, 44, ry + 12, 7);
            face(g, b, 62, ry + 12, 7);
            g.setColor(Ui.TEXT);
            g.drawString(seat(a) + " " + score[a] + " + " + seat(b) + " " + score[b], 74, ry + 6, TL);
            Arcade.bold(g, sum(a) + "점", w - 12, ry + 6, TR);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0;
        table.paint(g, top);
        for (int s = 0; s < P; s++) { // every seat's two colours, at its face's sides
            int[] c = table.cell(s, top);
            chip(g, c[0] + 3, c[1] + 4, hue[s][0], false);
            chip(g, c[0] + c[2] - 14, c[1] + 4, hue[s][1], false);
        }
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom), base = BASE[Math.min(round, ROUNDS - 1)];
        if (phase >= P_PAIRS) paintPairs(g, y, w);
        else if (nc == 0) paintRound(g, y, w, base, me);
        else paintDeal(g, y, w, base, me);
        // what is the person's: the score, the two colours, what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 점수 " + score[0] + "점", 30, my + 6, TL);
        chip(g, 116, my + 5, hue[0][0], true);
        chip(g, 153, my + 5, hue[0][1], true);
        if (me && phase < P_PAIRS) {
            g.setColor(Ui.SUB);
            g.drawString("말 " + pact.talks + "번", w - 10, my + 6, TR);
        }
        String info, keys;
        if (phase >= P_PAIRS) { // my pair is said here once its row is open
            boolean known = phase == P_END || place(0) > P / 2 - Math.min(P / 2, 1 + (PAIRS_T - wait) / PAIR_EACH);
            info = known ? "내 짝은 " + seat(mate[0]) + ", 편 합 " + sum(0) + "점" : "누가 내 짝일까요";
            keys = known ? place(0) + "등이에요" : "꼴찌 편부터 밝혀요";
        } else if (phase == P_HOST && me) {
            info = cur == 0 ? "내가 맡을 색: " + COLOR[colOf[0]] : cur < nc ? COLOR[colOf[cur]] + " 자리: " + seat(seatOf[cur]) : "안: " + planName() + ", 내 몫 " + share[0] + "점";
            keys = cur < nc ? "4 6 바꾸기  5 다음  * 말 걸기" : "4 6 안  2 8 다섯 점씩  5 내기";
        } else if (phase == P_ANSWER && me) {
            info = "고르게 나누면 한 사람 " + base + "점이에요";
            keys = "5 받기  # 싫어요  * 말 걸기";
        } else {
            info = (round + 1) + "판 " + (turn + 1) + "번째, 기본 " + base + "점";
            keys = "9 점수판  0 소문  * 말 걸기";
        }
        g.setColor(Ui.TEXT);
        g.drawString(info, w / 2, my + 23, TC);
        g.setColor(me && (phase == P_HOST || phase == P_ANSWER) ? Ui.ACCENT : Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        if (!table.paintOver(g, this, top, bottom, score, "점")) pact.paint(g, Table.boardTop(top), bottom); // the talk stays under the seats it is with
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "여덟이 둘씩 네 편이에요", "누가 내 짝인지는 아무도 몰라요", "색 다섯 가운데 둘씩 가져요", "스물네 번 점수를 나누고", "끝에 짝을 밝혀서", "둘의 합이 큰 편이 이겨요"},
            {"한 번 나누기", "색 조건이 셋에서 다섯 나와요", "주인이 그중 한 색을 맡고", "나머지 색마다 한 사람씩 껴요", "판돈은 기본 점수 곱하기 색 수", "기본은 5점, 셋째 판은 10점"},
            {"나누는 안", "주인이 몫을 정해요", "고르게, 내가 반, 몰아주기에서", "골라 2 8 로 다섯 점씩 고쳐요", "모두 받으면 그대로 나누고", "한 명이라도 싫다면", "주인만 기본 점수를 받아요"},
            {"말 걸기", "판마다 세 번 말을 걸어요", "서로 몰아주기로 하거나", "서로 고르게 나누기로 하거나", "내 안을 받아 달라고 해요", "약속은 둘이 처음 만나는", "나누기에서 지켰는지 드러나요"},
            {"짝과 믿음", "기본보다 많이 주면 믿음이 오르고", "깎거나 약속을 깨면 떨어져요", "친구들은 자기에게 후한 사람을", "짝이라고 짐작해요", "성향과 짝은 끝에 보여요", "합이 같으면 한 사람 점수로 가려요"},
            {"키와 시간", "주인: 4 6 바꾸기, 5 다음", "안에서 4 6 안, 2 8 몫, 5 내기", "낄 때: 5 받기, # 싫어요", "9 점수판, 0 소문, * 말 걸기", "주인은 20초, 답은 8초예요", "시간이 다 되면 그대로 내고 받아요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        for (int i = 0; i < 3; i++) {
            int x = cx - 63 + i * 46;
            Ui.pill(g, x - 3, y, 40, 40, i == 0 ? Ui.RAISED : Ui.CARD);
            chip(g, x, y + 2, i, true);
            face(g, i, x + 17, y + 28, 7);
        }
        return 44;
    }
}
