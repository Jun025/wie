/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 단서 경주 (G66), the person and eight bots. Eight numbered runners go down a track of twenty squares, each
 * 0 ~ 3 squares a round. The whole race is fixed before it starts (a generator, from the round's seed): it ends
 * in the round the second runner comes home, which is the twelfth at the latest. After every round but the last
 * everyone stakes chips in secret: three a round at the most, twenty in all, and none on a runner within three
 * squares of home. Only the chips on each runner are public, never who put them there. At the end a chip on the
 * first runner pays that runner's multiple and a chip on the second half of it (the product rounded down); the
 * multiple is 12 less one for every nine chips on the runner, 2 at the least. Chips not staked are lost. Most
 * chips wins.
 *
 * What a seat has to go on is clues. Everyone is dealt one at the start and one more after rounds 3, 6 and 9
 * (36 in all, every one of them true, and all of them together leave one first and one second). A clue is one
 * of: 「a번이 b번보다 앞서요」, 「1등은 홀수 번호예요」 (or 짝수, and the same of 2등), 「c번은 3등 안에 못 들어요」,
 * 「c번은 3등 안에 들어요」. Places are as the race ends: first and second as they came home (two home in one
 * round: whoever ran further), the rest by the square they stand on.
 *
 * Promises (Pact.java), two times of speaking each staking: 「단서 맞바꿔요」 (each hands the other a clue),
 * the same handing over a false one, and 「단서 그냥 알려 줘요」. A seat hands over a clue it was dealt, or, if it
 * does not keep its word, that clue turned round (the other order, the other parity, in for out): it knows its
 * own clue is true, so it needs nothing hidden to lie. Handing something over is the promise kept as far as
 * anyone can tell, so trust goes up as the next staking begins; a seat that finds a clue it was told against
 * what it was dealt has caught a lie (trust -2, and a loyal seat takes nothing from that seat again).
 *
 * The bots read the race so far, the chips on each runner, their own clues and what they were told: never the
 * rounds to come or the fixed result (../../test/ClueRaceCheck changes those behind their backs). Each keeps the
 * first, second and third that can still be (336 at the start), drops a told clue the moment it cannot be true
 * with what it was dealt (a lie caught) or with what it already believes (set aside), and stakes two chips a
 * round for three rounds, then three. 쉬움 stakes at random within the rules. 보통 counts what can still be and
 * takes the open runner that is first or second in most of it (level, the one further on). 어려움 weighs what
 * can still be by how the runners stand (a square behind counts for more the nearer home the leaders are) and
 * takes the runner whose chances times its multiple is most, reckoning that a runner that wins will have drawn
 * at least a quarter of all the chips by the end: early on the multiples as they stand overrate the runners
 * nobody has staked on yet (the check prints the bot that takes them as they stand, too).
 *
 * Decided here, the plan's G66 section leaving it open or measured otherwise:
 *   - the multiple falls by one for every nine chips (one from each seat), not every three as the plan first had
 *     it: with nine seats and 180 chips every three puts the winner's multiple on the floor of 2 in nearly every
 *     round, so that the rule never bites and a bot that multiplies by it loses to one that does not (the check
 *     prints both formulas side by side);
 *   - the race ends when the second runner is home; two home in one round are placed by how far they ran, and
 *     the generator makes no race where first, second or third is shared;
 *   - a staking with nothing handed in by its clock stakes what was set out;
 *   - the bots deal among themselves in the stakings of the first six rounds (after that most of their chips are
 *     out and a clue is worth nothing to them), the person may speak in every one. A bot asks once in two or
 *     three stakings (Pact.PROPOSES), and at that rate a promise changes little for it; a seat that speaks twice
 *     every staking, as the person may, does better (the check prints both);
 *   - the plan's key 0 is the clue list here, so every rumour is on 7.
 */

import javax.microedition.lcdui.Graphics;

final class ClueRace extends Game implements Pact.Host {
    static final int P = 9, R = 8, TRACK = 20, ROUNDS = 12, CHIPS = 20, PER_ROUND = 3, CLOSED = 3, TALKS = 2, TRADE_TO = 6, OWN = 4, HEARD = 12, DECK = 36;
    /** A clue is its kind, a runner and (the order of two) another: clue(). WON is never dealt or told: it is what everyone sees once a runner is home. */
    static final int K_AHEAD = 0, K_FIRST = 1, K_SECOND = 2, K_OUT3 = 3, K_IN3 = 4, K_WON = 5;
    static final int P_GEN = 0, P_MOVE = 1, P_DEAL = 2, P_STAKE = 3, P_OPEN = 4, P_SHOW = 5, P_FINISH = 6, P_END = 7;
    static final int STAKE_T = 200, IDLE_T = 30, MOVE_T = 25, SLIDE_T = 15, SHOW_T = 12, FINISH_T = 60, MSG_T = 20;
    static final int J_NONE = 0, J_GEN = 1, J_WARM = 2, J_TALK = 3, J_BOTS = 4, J_REDO = 5;
    /** A told clue is believed (0), set aside because it cannot be true with what is already believed, or caught: it cannot be true with what the seat was dealt. */
    static final int ASIDE = 1, CAUGHT = 2;
    /** How a seat stakes, for the check: by its level, every chip on the one runner it first picked, or (어려움) multiplying by each runner's multiple just as it stands. */
    static final int BY_LEVEL = 0, STUBBORN = 1, NAIVE = 2;
    /** The chips 어려움 reckons a runner that wins will have on it at the least: a quarter of all there are. */
    static final int CROWD = P * CHIPS / 4;
    static final int LANE = 13, X0 = 14, SQ = 8;

    /** Every first, second and third there can be: [first] has bit second * 8 + third. A clue's mask is the same, less what the clue rules out. */
    static final long[] ALL = new long[R];
    /** The masks worked out so far, by clue: they depend on nothing but the clue, so they are kept from round to round. */
    static final long[][] MASK = new long[6 << 6][];

    static {
        for (int f = 0; f < R; f++) for (int s = 0; s < R; s++) for (int t = 0; t < R; t++) if (f != s && f != t && s != t) ALL[f] |= 1L << (s * 8 + t);
    }

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the check: a muted seat makes and takes no offers; how a seat stakes; how many more exchanges a seat asks for each staking; the multiple's three numbers. */
    final boolean[] mute = new boolean[P];
    final int[] style = new int[P], eager = new int[P];
    int multTop = 12, multDiv = 9, multFloor = 2;
    /** The race, fixed before it starts: the squares each runner goes each round, and what comes of it (hidden until the end). */
    final int[][] steps = new int[ROUNDS][R];
    final int[] rank = new int[R];
    int first, second, third, ends;
    /** What everyone sees: where each runner stands and stood a round ago, and who is home first and second (-1 = nobody yet). */
    final int[] pos = new int[R], was = new int[R];
    int home1, home2;
    /** The clues in the order they are dealt, and per seat: those it was dealt, those it was told (by whom, in which promise, how it takes them), which of its own it handed to whom. */
    final int[] deck = new int[DECK];
    final int[][] own = new int[P][OWN], heard = new int[P][HEARD], hfrom = new int[P][HEARD], hprom = new int[P][HEARD], hdrop = new int[P][HEARD], handed = new int[P][P];
    final int[] nown = new int[P], nheard = new int[P];
    /** Per bot: the first, second and third that can still be, as it sees them, and whether that leaves one first and one second. */
    final long[][] cand = new long[P][R];
    final boolean[] pinned = new boolean[P];
    /** Per promise: the clue each side handed over (-1 = none), and which side was caught lying (1 the one who asked, 2 the one asked). */
    final int[] gaveF = new int[Pact.MAX], gaveT = new int[Pact.MAX], pbad = new int[Pact.MAX];
    /** Chips: per seat on each runner for good and set out this round, left, won; per runner all of them, and those that came this round. */
    final int[][] staked = new int[P][R], now = new int[P][R];
    final int[] left = new int[P], won = new int[P], on = new int[R], added = new int[R], lies = new int[P], pileOn = new int[P];
    final boolean[] redo = new boolean[P];
    /** The bots' job: what it is at, and what it adds up (the share of what can still be that has each runner first, second). */
    int job, jobSeat, jobStep, tries, dealAt;
    final long[] w1 = new long[R], w2 = new long[R];
    final int[] str = new int[R];
    boolean trading;
    int phase, round, wait, cur, lastHeard, msgT;
    String msg;
    /** The clue list is up (0). */
    boolean clues;

    int id() {
        return 66;
    }

    int tags() {
        return tags(DEDUCE, 0, BUNDLE2);
    }

    String name() {
        return "단서 경주";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int i = 0; i < 3; i++) {
            g.setColor(Ui.LINE);
            g.fillRect(cx - 10, cy - 7 + i * 7, 18, 3);
            g.setColor(i == 0 ? Ui.KIND[DEDUCE - 1] : Ui.SUB);
            g.fillArc(cx + (i == 0 ? 1 : i == 1 ? -4 : -9), cy - 9 + i * 7, 7, 7, 0, 360);
        }
        g.setColor(Ui.PAPER);
        g.fillRect(cx + 8, cy - 10, 2, 21);
    }

    // ---- clues ----
    static int clue(int kind, int a, int b) {
        return kind << 6 | a << 3 | b;
    }

    static int kind(int c) {
        return c >> 6;
    }

    static int a(int c) {
        return c >> 3 & 7;
    }

    static int b(int c) {
        return c & 7;
    }

    /** The clue turned round: what a seat that does not keep its word hands over. Never true when the clue is. */
    static int negate(int c) {
        int k = kind(c);
        return k == K_AHEAD ? clue(K_AHEAD, b(c), a(c)) : k == K_OUT3 ? clue(K_IN3, a(c), 0) : k == K_IN3 ? clue(K_OUT3, a(c), 0) : clue(k, a(c) ^ 1, 0);
    }

    /** Whether clue {@code c} can be true of a race whose first three are f, s, t. Of two runners outside the three the order is not known, so that is let stand. */
    static boolean fits(int c, int f, int s, int t) {
        int a = a(c), b = b(c);
        switch (kind(c)) {
            case K_AHEAD: {
                int ia = a == f ? 0 : a == s ? 1 : a == t ? 2 : 3, ib = b == f ? 0 : b == s ? 1 : b == t ? 2 : 3;
                return ia < ib || ia == 3 && ib == 3;
            }
            case K_FIRST:
                return (f & 1) == a; // runner 1 is index 0: an odd number is an even index
            case K_SECOND:
                return (s & 1) == a;
            case K_OUT3:
                return a != f && a != s && a != t;
            case K_IN3:
                return a == f || a == s || a == t;
            default:
                return f == a;
        }
    }

    /** The clue's mask: 336 firsts, seconds and thirds tried once, then kept. */
    static long[] mask(int c) {
        long[] m = MASK[c];
        if (m != null) return m;
        m = new long[R];
        for (int f = 0; f < R; f++) {
            long all = ALL[f], keep = 0;
            for (int s = 0; s < R; s++) for (int t = 0; t < R; t++) if ((all >> (s * 8 + t) & 1) != 0 && fits(c, f, s, t)) keep |= 1L << (s * 8 + t);
            m[f] = keep;
        }
        return MASK[c] = m;
    }

    private static boolean meets(long[] c, long[] m) {
        for (int f = 0; f < R; f++) if ((c[f] & m[f]) != 0) return true;
        return false;
    }

    /** Whether the clue is true of the race as it was fixed. The referee's: read when a clue is made and when the race is over, never by a bot. */
    boolean holds(int c) {
        return kind(c) == K_AHEAD ? rank[a(c)] < rank[b(c)] : fits(c, first, second, third);
    }

    static String text(int c) {
        int k = kind(c), a = a(c) + 1;
        if (k == K_AHEAD) return a + "번이 " + (b(c) + 1) + "번보다 앞서요";
        if (k == K_FIRST || k == K_SECOND) return (k == K_FIRST ? "1등은 " : "2등은 ") + (a(c) == 0 ? "홀수" : "짝수") + " 번호예요";
        return a + (k == K_OUT3 ? "번은 3등 안에 못 들어요" : "번은 3등 안에 들어요");
    }

    // ---- the race, fixed before it starts ----
    /**
     * What comes of {@link #steps}: the round the second runner comes home in, every runner's place as the race ends
     * there, and the first three. False if it is not a race the game runs: fewer than two home in twelve rounds, or a
     * first, second or third place that is shared.
     */
    boolean judge() {
        int[] sum = new int[R], good = new int[R];
        int home = 0;
        ends = 0;
        for (int k = 0; k < R; k++) good[k] = -1;
        for (int r = 0; r < ROUNDS && home < 2; r++) {
            for (int k = 0; k < R; k++) {
                if (good[k] >= 0) continue;
                sum[k] += steps[r][k];
                if (sum[k] >= TRACK) { // home: the earlier the round the better, and within a round whoever ran further
                    good[k] = (ROUNDS - r) * 100 + sum[k];
                    home++;
                }
            }
            ends = r + 1;
        }
        if (home < 2) return false;
        first = second = third = -1;
        int[] at = new int[R + 2];
        for (int k = 0; k < R; k++) {
            if (good[k] < 0) good[k] = sum[k];
        }
        for (int k = 0; k < R; k++) {
            rank[k] = 1;
            for (int j = 0; j < R; j++) if (good[j] > good[k]) rank[k]++;
            at[rank[k]]++;
            if (rank[k] == 1) first = k;
            else if (rank[k] == 2) second = k;
            else if (rank[k] == 3) third = k;
        }
        return at[1] == 1 && at[2] == 1 && at[3] == 1;
    }

    /** The 36 clues: every true thing a clue can say, shuffled, the five that settle the first three first among them, then shuffled again into the order they are dealt. */
    private void makeDeck() {
        int[] pool = new int[R * R + R + 2], core = {clue(K_IN3, first, 0), clue(K_IN3, second, 0), clue(K_IN3, third, 0), clue(K_AHEAD, first, second), clue(K_AHEAD, second, third)};
        int n = 0, d = 0;
        for (int a = 0; a < R; a++) for (int b = 0; b < R; b++) if (rank[a] < rank[b]) pool[n++] = clue(K_AHEAD, a, b);
        pool[n++] = clue(K_FIRST, first & 1, 0);
        pool[n++] = clue(K_SECOND, second & 1, 0);
        for (int c = 0; c < R; c++) pool[n++] = clue(rank[c] <= 3 ? K_IN3 : K_OUT3, c, 0);
        for (int i = n - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = pool[i];
            pool[i] = pool[j];
            pool[j] = t;
        }
        for (int i = 0; i < core.length; i++) deck[d++] = core[i];
        for (int i = 0; d < DECK; i++) { // the pool once without the five, then round again if it is short of 36
            int c = pool[i % n];
            boolean in = false;
            for (int j = 0; j < core.length; j++) in |= c == core[j];
            if (i >= n || !in) deck[d++] = c;
        }
        for (int i = DECK - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
        }
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) {
            left[s] = CHIPS;
            won[s] = lies[s] = nown[s] = nheard[s] = 0;
            pileOn[s] = -1;
            pinned[s] = redo[s] = false;
            for (int k = 0; k < R; k++) {
                staked[s][k] = now[s][k] = 0;
                cand[s][k] = ALL[k];
            }
            for (int i = 0; i < OWN; i++) own[s][i] = 0;
            for (int i = 0; i < HEARD; i++) heard[s][i] = hfrom[s][i] = hprom[s][i] = hdrop[s][i] = 0;
            for (int o = 0; o < P; o++) handed[s][o] = 0;
            table.say(s, CHIPS + "개");
        }
        for (int k = 0; k < R; k++) {
            pos[k] = was[k] = on[k] = added[k] = rank[k] = str[k] = 0;
            w1[k] = w2[k] = 0;
        }
        for (int r = 0; r < ROUNDS; r++) for (int k = 0; k < R; k++) steps[r][k] = 0;
        for (int i = 0; i < DECK; i++) deck[i] = 0;
        for (int p = 0; p < Pact.MAX; p++) {
            gaveF[p] = gaveT[p] = -1;
            pbad[p] = 0;
        }
        first = second = third = home1 = home2 = lastHeard = -1;
        ends = round = wait = cur = msgT = tries = dealAt = jobSeat = jobStep = 0;
        msg = null;
        clues = trading = false;
        phase = P_GEN;
        job = J_GEN;
        busy = true;
    }

    // ---- the bots' job ----
    boolean think() {
        switch (job) {
            case J_GEN: // one try at a race a slice, then its clues
                if (jobStep == 0) {
                    tries++;
                    for (int r = 0; r < ROUNDS; r++) for (int k = 0; k < R; k++) steps[r][k] = rnd.nextInt(4);
                    if (judge()) jobStep = 1;
                    return false;
                }
                makeDeck();
                job = J_WARM;
                jobSeat = dealAt = 0;
                return false;
            case J_WARM: // the masks of the nine clues about to be dealt, one a slice; then they are dealt
                if (jobSeat < P) {
                    mask(deck[dealAt + jobSeat++]);
                    return false;
                }
                for (int s = 0; s < P; s++) own[s][nown[s]++] = deck[dealAt + s];
                if (round == 0) { // the first deal: the race begins
                    round = 1;
                    job = J_NONE;
                    startMove();
                    return true;
                }
                openTalk();
                return false;
            case J_TALK: // the bots' dealings among themselves, one seat a slice
                if (trading && !pact.think()) return false;
                for (int s = 0; s < P; s++) { // for the check: a seat that speaks as often as the person may
                    for (int i = 0; i < eager[s]; i++) {
                        int t = (s + 1 + rnd.nextInt(P - 1)) % P;
                        if (offers(s, t, new int[Pact.LINES]) > 0 && gain(s, t, true, Pact.offer(Pact.SWAP, 0, 0), true) > 0) pact.ask(s, t, Pact.offer(Pact.SWAP, 0, 0));
                    }
                }
                job = J_BOTS;
                jobSeat = jobStep = 0;
                return false;
            case J_BOTS: // every bot makes up its mind before the person does
                while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
                if (jobSeat < P) {
                    if (decide(jobSeat)) {
                        table.seal(jobSeat, true);
                        jobSeat++;
                    }
                    return false;
                }
                job = J_NONE;
                phase = P_STAKE;
                if (bot[0] < 0) clock(left[0] > 0 ? STAKE_T : IDLE_T);
                else handIn();
                return true;
            default: // J_REDO: a bot was told something while the person stakes, and thinks again
                while (jobSeat < P && !redo[jobSeat]) jobSeat++;
                if (jobSeat < P) {
                    if (decide(jobSeat)) redo[jobSeat++] = false;
                    return false;
                }
                job = J_NONE;
                return true;
        }
    }

    private int lvl(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    /** A new staking: the promises of the last one are taken as kept unless a lie was caught, the person may speak again, and through round TRADE_TO the bots deal among themselves. */
    private void openTalk() {
        lastHeard = -1;
        for (int p = 0; p < pact.np; p++) if (pact.state[p] == Pact.LIVE) close(p);
        pact.phase(TALKS);
        trading = round <= TRADE_TO;
        job = J_TALK;
    }

    /** One slice of bot {@code s} making up its mind; true when it has. It reads the race so far, the chips on the runners, its own clues and what it was told. */
    private boolean decide(int s) {
        boolean hard = lvl(s) == HARD;
        if (jobStep == 0) {
            for (int k = 0; k < R; k++) now[s][k] = 0;
            filter(s);
            if (lvl(s) == EASY && style[s] == BY_LEVEL) { // within the rules, at random
                int n = rnd.nextInt(PER_ROUND + 1);
                for (int i = 0; i < n; i++) add(s, rnd.nextInt(R));
                return true;
            }
            int lead = 0;
            for (int k = 0; k < R; k++) {
                w1[k] = w2[k] = 0;
                if (pos[k] < TRACK) lead = Math.max(lead, pos[k]);
            }
            int base = 2 + (TRACK - lead) / 2; // the nearer home the leaders are, the more a square behind counts
            for (int k = 0; k < R; k++) str[k] = !hard ? 1 : pos[k] >= TRACK ? base : Math.max(1, base - (lead - pos[k]));
            jobStep = 1;
            return false;
        }
        if (jobStep <= R) { // what can still be with runner f first, weighed
            int f = jobStep - 1;
            long m = cand[s][f];
            if (m != 0) {
                long sf = (long) str[f] * str[f];
                for (int sec = 0; sec < R; sec++) {
                    if ((m >> (sec * 8) & 255) == 0) continue;
                    long w = sf * str[sec] * str[sec];
                    for (int t = 0; t < R; t++) {
                        if ((m >> (sec * 8 + t) & 1) == 0) continue;
                        w1[f] += w;
                        w2[sec] += w;
                    }
                }
            }
            jobStep++;
            return false;
        }
        jobStep = 0;
        stake(s);
        return true;
    }

    /** What bot {@code s} believes can still be: everything, less what everyone sees, less what its own clues rule out, less what the clues it was told and still believes rule out. */
    void filter(int s) {
        long[] c = cand[s];
        for (int f = 0; f < R; f++) c[f] = ALL[f];
        if (home1 >= 0) and(c, mask(clue(K_WON, home1, 0)));
        for (int i = 0; i < nown[s]; i++) and(c, mask(own[s][i]));
        for (int i = 0; i < nheard[s]; i++) { // against what it was dealt: a lie, caught
            if (hdrop[s][i] != 0) continue;
            boolean lie = !meets(c, mask(heard[s][i]));
            for (int j = 0; j < nown[s]; j++) lie |= heard[s][i] == negate(own[s][j]);
            if (lie) {
                hdrop[s][i] = CAUGHT;
                caught(s, hfrom[s][i], hprom[s][i]);
            }
        }
        for (int i = 0; i < nheard[s]; i++) { // against what it already believes: set aside, nobody blamed
            if (hdrop[s][i] != 0) continue;
            boolean off = !meets(c, mask(heard[s][i]));
            for (int j = 0; j < i; j++) off |= hdrop[s][j] == 0 && heard[s][i] == negate(heard[s][j]);
            if (off) hdrop[s][i] = ASIDE;
            else and(c, mask(heard[s][i]));
        }
    }

    private static void and(long[] c, long[] m) {
        for (int f = 0; f < R; f++) c[f] &= m[f];
    }

    /** Seat {@code s} has caught {@code liar} in promise {@code p}. A promise still standing is closed as broken; one already taken as kept costs the liar the trust a lie found out costs. */
    private void caught(int s, int liar, int p) {
        if (pact.state[p] == Pact.LIVE) {
            pbad[p] |= pact.from[p] == liar ? 1 : 2;
            close(p);
            return;
        }
        pact.trust[s][liar] = Math.max(-Pact.TRUST_MAX, pact.trust[s][liar] - 2);
        if (pact.temper[s] == Pact.LOYAL) pact.grudge[s][liar] = true;
    }

    /** Promise {@code p} is over: each side kept it unless it was caught. */
    private void close(int p) {
        if (Pact.kind(pact.offer[p]) == Pact.TELL) pact.check(p, (pbad[p] & 2) == 0 ? pact.told[p] : -2);
        else pact.settle(p, (pbad[p] & 1) == 0, (pbad[p] & 2) == 0);
    }

    /** What a chip pays on a runner with {@code chips} on it. */
    int multiple(int chips) {
        return Math.max(multFloor, multTop - chips / multDiv);
    }

    /** What a seat gets: its chips on the first runner at that runner's multiple, and half of the same on the second. */
    int pays(int onFirst, int mineFirst, int onSecond, int mineSecond) {
        return mineFirst * multiple(onFirst) + mineSecond * multiple(onSecond) / 2;
    }

    private boolean open(int k) {
        return pos[k] < TRACK - CLOSED;
    }

    /** One more chip of seat {@code s} on runner {@code k} this round; false if the rules refuse it. */
    boolean add(int s, int k) {
        int sum = 0;
        for (int j = 0; j < R; j++) sum += now[s][j];
        if (phase != P_STAKE && phase != P_DEAL || !open(k) || sum >= PER_ROUND || sum >= left[s]) return false;
        now[s][k]++;
        return true;
    }

    /** The open runner that is first or second in most of what can still be; level, the one further on. -1 if none can be either. */
    private int best() {
        int k = -1;
        for (int i = 0; i < R; i++) {
            if (!open(i) || 2 * w1[i] + w2[i] == 0) continue;
            if (k < 0 || 2 * w1[i] + w2[i] > 2 * w1[k] + w2[k] || 2 * w1[i] + w2[i] == 2 * w1[k] + w2[k] && pos[i] > pos[k]) k = i;
        }
        return k;
    }

    private void stake(int s) {
        int budget = Math.min(PER_ROUND, left[s]), n1 = 0, n2 = 0;
        for (int k = 0; k < R; k++) {
            if (w1[k] > 0) n1++;
            if (w2[k] > 0) n2++;
        }
        pinned[s] = n1 == 1 && n2 == 1;
        if (style[s] == STUBBORN) {
            if (pileOn[s] < 0) pileOn[s] = best();
            for (int i = 0; i < budget && pileOn[s] >= 0; i++) add(s, pileOn[s]);
            return;
        }
        int k = best();
        if (k < 0) return;
        if (lvl(s) == HARD) { // 어려움: its chances times what a chip on the runner should pay: a runner that wins will have drawn a crowd
            long top = 0;
            for (int j = 0; j < R; j++) {
                long v = open(j) ? (2 * w1[j] + w2[j]) * multiple(style[s] == NAIVE ? on[j] : Math.max(on[j], CROWD)) : 0;
                if (v > top || v == top && v > 0 && pos[j] > pos[k]) {
                    top = v;
                    k = j;
                }
            }
        }
        int chips = Math.min(budget, round <= 3 ? 2 : 3); // two chips a round for three rounds, then three
        for (int i = 0; i < chips; i++) add(s, k);
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (phase != P_DEAL && phase != P_STAKE || from == to || mute[from] || mute[to]) return 0;
        if (nheard[from] >= HEARD || nown[from] == 0) return 0;
        boolean both = nheard[to] < HEARD;
        int k = 0;
        if (from != 0 || bot[0] >= 0) { // a bot only ever offers to exchange
            if (both) out[k++] = Pact.offer(Pact.SWAP, 0, 0);
            return k;
        }
        if (both) {
            out[k++] = Pact.offer(Pact.SWAP, 0, 0);
            out[k++] = Pact.offer(Pact.SWAP, 1, 0);
        }
        out[k++] = Pact.offer(Pact.TELL, 0, from);
        return k;
    }

    /** A clue is worth something to a seat that has chips left and does not know the first two yet; handing a true one over costs a little, and a lie costs as much while the bots still deal. */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        boolean more = round < TRADE_TO;
        int worth = left[seat] > 0 && !pinned[seat] ? 2 : 0;
        if (Pact.kind(offer) == Pact.TELL) return asker ? worth : keep || more ? -1 : 0;
        return worth - (keep || more ? 1 : 0);
    }

    /** The clue seat {@code s} hands to {@code other}: one it was dealt and has not handed it before if there is one, turned round if it does not keep its word. */
    private int give(int s, int other, boolean truth, int r) {
        int n = nown[s], pick = -1;
        if (pact.person(s)) { // the person's latest
            for (int i = n - 1; i >= 0 && pick < 0; i--) if ((handed[s][other] >> i & 1) == 0) pick = i;
            if (pick < 0) pick = n - 1;
        } else {
            for (int i = 0; i < n && pick < 0; i++) if ((handed[s][other] >> (r + i) % n & 1) == 0) pick = (r + i) % n;
            if (pick < 0) pick = r % n;
        }
        handed[s][other] |= 1 << pick;
        if (!truth) lies[s]++;
        return truth ? own[s][pick] : negate(own[s][pick]);
    }

    /** Seat {@code s} is told clue {@code c} by {@code src} in promise {@code p}. A bot told while the person stakes thinks again. */
    private void learn(int s, int c, int src, int p) {
        if (nheard[s] == HEARD) return;
        mask(c);
        int i = nheard[s]++;
        heard[s][i] = c;
        hfrom[s][i] = src;
        hprom[s][i] = p;
        hdrop[s][i] = 0;
        if (pact.person(s)) {
            lastHeard = i;
        } else if (phase == P_STAKE && lvl(s) != EASY) {
            redo[s] = true;
            job = J_REDO;
            jobSeat = jobStep = 0;
            busy = true;
        }
    }

    public void apply(int p) {
        int f = pact.from[p], t = pact.to[p], o = pact.offer[p], r = pact.roll[p];
        gaveF[p] = -1;
        pbad[p] = 0;
        if (Pact.kind(o) == Pact.TELL) {
            gaveT[p] = pact.told[p] >= 0 ? pact.told[p] : give(t, f, true, r);
            learn(f, gaveT[p], t, p);
            return;
        }
        gaveF[p] = give(f, t, pact.person(f) ? Pact.a(o) == 0 : pact.keeps(p, f), r);
        gaveT[p] = give(t, f, pact.person(t) || pact.keeps(p, t), r / 7);
        learn(t, gaveF[p], f, p);
        learn(f, gaveT[p], t, p);
    }

    public String say(int offer, int told) {
        if (told >= 0) return text(told);
        if (Pact.kind(offer) == Pact.TELL) return "단서 그냥 알려 줘요";
        return Pact.a(offer) == 0 ? "단서 맞바꿔요" : "거짓 단서로 맞바꿔요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return give(seat, Pact.b(offer), truth, r);
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- a round ----
    private void startMove() {
        for (int k = 0; k < R; k++) {
            was[k] = pos[k];
            if (pos[k] < TRACK) pos[k] = Math.min(TRACK, pos[k] + steps[round - 1][k]);
        }
        phase = P_MOVE;
        wait = MOVE_T;
        sound(Sound.MOVE);
    }

    /** The runners have gone: whoever is home is seen, and the race is over with the second of them. */
    private void arrived() {
        if (home1 < 0 && pos[first] >= TRACK) {
            home1 = first;
            table.rumour((first + 1) + "번 말이 1등으로 들어왔어요");
            sound(Sound.GOOD);
        }
        if (home1 >= 0 && pos[second] >= TRACK || round == ROUNDS) {
            home2 = second;
            finish();
            return;
        }
        phase = P_DEAL;
        busy = true;
        if (round % 3 == 0 && round <= 9) { // a deal of clues
            job = J_WARM;
            jobSeat = 0;
            dealAt = round / 3 * P;
        } else {
            openTalk();
        }
    }

    /** Everyone is in: what was set out is staked, and counted out runner by runner. */
    void handIn() {
        if (phase != P_STAKE) return;
        if (pact.ui == Pact.U_SEAT || pact.ui == Pact.U_OFFER) pact.key('*', 0); // the clock ran out in the middle of 말 걸기: it is shut
        for (int k = 0; k < R; k++) added[k] = 0;
        for (int s = 0; s < P; s++) {
            for (int k = 0; k < R; k++) {
                int c = now[s][k];
                staked[s][k] += c;
                left[s] -= c;
                on[k] += c;
                added[k] += c;
                now[s][k] = 0;
            }
            table.seal(s, true);
        }
        time = full = 0;
        table.open();
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    /** The race is over: what everyone was told is held against it, and the chips on the first two runners are paid. */
    private void finish() {
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            if (gaveF[p] >= 0 && !holds(gaveF[p])) pbad[p] |= 1;
            if (gaveT[p] >= 0 && !holds(gaveT[p])) pbad[p] |= 2;
            close(p);
        }
        for (int s = 0; s < P; s++) {
            won[s] = pays(on[home1], staked[s][home1], on[home2], staked[s][home2]);
            table.say(s, won[s] + "개");
            table.seal(s, false);
        }
        time = full = 0;
        phase = P_FINISH;
        wait = FINISH_T;
        sound(won[0] > 0 ? Sound.GOOD : Sound.BAD);
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase == P_GEN) return;
        if (clues) {
            if (code == '0') clues = false;
            return;
        }
        if (table.scores || table.all) { // 7 puts every rumour up here (0 is the clue list); either of them takes it down
            table.key(code == '7' ? '0' : code);
            return;
        }
        if ((phase == P_STAKE || pact.ui == Pact.U_IN) && pact.key(code, act)) return;
        if (code == '0') {
            clues = true;
        } else if (code == '7') {
            table.key('0');
        } else if (code == '#') {
            table.key('#');
        } else if (phase != P_STAKE) {
            return;
        } else if (act == UP || act == DOWN) {
            cur = (cur + (act == UP ? R - 1 : 1)) % R;
            sound(Sound.MOVE);
        } else if (act == RIGHT) {
            if (add(0, cur)) {
                sound(Sound.MOVE);
            } else {
                int out = 0;
                for (int k = 0; k < R; k++) out += now[0][k];
                msg = !open(cur) ? "결승 가까운 말에는 못 걸어요" : out >= left[0] ? "남은 칩이 없어요" : "한 번에 세 개까지 걸어요";
                msgT = MSG_T;
                sound(Sound.BAD);
            }
        } else if (act == LEFT) {
            if (now[0][cur] > 0) now[0][cur]--;
        } else if (act == FIRE) {
            handIn();
        }
    }

    void tick() {
        pact.tick();
        if (msgT > 0) msgT--;
        if (phase == P_MOVE) {
            if (--wait == 0) arrived();
        } else if (phase == P_STAKE) {
            if (timeUp()) handIn(); // out of time: what was set out is staked
        } else if (phase == P_OPEN) {
            if (table.opening()) {
                table.shut();
                for (int s = 0; s < P; s++) table.say(s, left[s] + "개");
                phase = P_SHOW;
                wait = SHOW_T;
            }
        } else if (phase == P_SHOW) {
            if (--wait == 0) {
                round++;
                startMove();
            }
        } else if (phase == P_FINISH && --wait == 0) {
            phase = P_END;
            over = true;
        }
    }

    String round() {
        return Math.min(Math.max(round, 1), ROUNDS) + "/" + ROUNDS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (won[s] > won[seat]) p++;
        return p;
    }

    String note(int seat) {
        return won[seat] + "개" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return won[0];
    }

    String scoreText(int v) {
        return "칩 " + v + "개";
    }

    // ---- painting ----
    /** The chips runner k shows: while a staking is counted out they go up by the seats opened, the same whoever staked what. */
    private int shown(int k) {
        return phase == P_OPEN ? on[k] - added[k] + added[k] * Math.max(0, table.opened()) / P : on[k];
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean staking = bot[0] < 0 && phase == P_STAKE, done = phase >= P_FINISH;
        table.paint(g, top);
        int y0 = Table.boardTop(top) + 1, my = Table.mineTop(bottom);
        int slid = phase == P_MOVE && moving() ? Math.min(SLIDE_T, MOVE_T - wait) : SLIDE_T;
        for (int k = 0; k < R; k++) {
            int y = y0 + k * LANE;
            boolean lit = staking && k == cur && !pact.talking(), placed = done && (k == home1 || k == home2);
            g.setColor(lit || placed ? Ui.ACCENT : Ui.SUB);
            g.drawString("" + (k + 1), 3, y, TL);
            g.setColor(lit ? Ui.ACCENT_BG : Ui.CARD);
            g.fillRect(X0, y, TRACK * SQ, LANE - 1);
            g.setColor(Ui.RAISED); // the closed stretch
            g.fillRect(X0 + (TRACK - CLOSED) * SQ, y, CLOSED * SQ, LANE - 1);
            g.setColor(Ui.PAPER_DIM);
            g.fillRect(X0 + TRACK * SQ, y, 2, LANE - 1);
            int at = was[k] * SQ + (pos[k] - was[k]) * SQ * slid / SLIDE_T, x = pos[k] >= TRACK && slid == SLIDE_T ? X0 + TRACK * SQ + 7 : X0 + 4 + at;
            g.setColor(Ui.HUE[k]);
            g.fillArc(x - 4, y + 1, 10, 10, 0, 360);
            g.setColor(placed ? Ui.ACCENT : Ui.SUB);
            g.drawString(shown(k) + "개 " + multiple(shown(k)) + "배", w - 2, y, TR);
        }
        int y = y0 + R * LANE + 3;
        if (msgT > 0) {
            g.setColor(WARN);
            g.drawString(msg, w / 2, y, TC);
        } else if (done) {
            g.setColor(Ui.ACCENT);
            g.drawString("1등 " + (home1 + 1) + "번 말, 2등 " + (home2 + 1) + "번 말", w / 2, y, TC);
        } else if (staking && lastHeard >= 0) {
            g.setColor(Ui.ACCENT);
            g.drawString(seat(hfrom[0][lastHeard]) + ": " + text(heard[0][lastHeard]), w / 2, y, TC);
        } else if (table.rumours() > 0) {
            g.setColor(Ui.SUB);
            g.drawString(table.rumour(table.rumours() - 1), w / 2, y, TC);
        }
        // what is the person's: the chips left, its chips on each runner, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        int out = 0;
        for (int k = 0; k < R; k++) out += now[0][k];
        g.setColor(Ui.TEXT);
        Arcade.bold(g, done ? "받은 칩 " + won[0] + "개" : "내 칩 " + (left[0] - out) + "개", 30, my + 6, TL);
        if (staking) {
            g.setColor(Ui.SUB);
            g.drawString("말 걸기 " + pact.talks + "번", w - 12, my + 6, TR);
        }
        for (int k = 0; k < R; k++) {
            int x = 9 + k * 28, n = staked[0][k] + now[0][k];
            Ui.pill(g, x, my + 21, 26, 16, done && (k == home1 || k == home2) ? Ui.GOOD_BG : now[0][k] > 0 ? Ui.ACCENT_BG : Ui.RAISED);
            g.setColor(n > 0 ? Ui.TEXT : Ui.SUB);
            g.drawString((k + 1) + ":" + n, x + 13, my + 23, TC);
        }
        String s;
        int color = Ui.SUB;
        if (staking) {
            s = "2 8 말  4 6 칩  5 걸기  0 단서";
            color = Ui.ACCENT;
        } else if (done) {
            s = won[0] > 0 ? "칩 " + won[0] + "개를 받았어요" : "받은 칩이 없어요";
            color = won[0] > 0 ? GOOD : BAD;
        } else if (phase == P_GEN) {
            s = "경주를 준비하고 있어요";
        } else if (phase == P_MOVE) {
            s = "말들이 달려요";
        } else if (phase == P_OPEN || phase == P_SHOW) {
            s = "건 칩을 세어요";
        } else {
            s = "모두 걸 곳을 정하고 있어요";
        }
        g.setColor(color);
        g.drawString(s, w / 2, my + 41, TC);
        if (clues) paintClues(g, top, bottom, done);
        else if (!table.paintOver(g, this, top, bottom, done ? won : left, "개")) pact.paint(g, Table.boardTop(top), bottom);
    }

    /** The clue list: what the person was dealt, then what it was told and by whom. Once the race is over each told clue says whether it was true. */
    private void paintClues(Graphics g, int top, int bottom, boolean done) {
        int x = 8, w = Table.WIDTH - 16, y = top + 2, h = bottom - top - 8;
        Ui.pill(g, x - 2, y - 2, w + 4, h + 7, Ui.LINE);
        Ui.card(g, x, y, w, h);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "단서", Table.WIDTH / 2, y + 6, TC);
        int ry = y + lineH + 12, rh = lineH + 1;
        for (int i = 0; i < nown[0]; i++, ry += rh) {
            face(g, 0, x + 14, ry + lineH / 2, 5);
            g.setColor(Ui.TEXT);
            g.drawString(text(own[0][i]), x + 26, ry, TL);
        }
        for (int i = 0; i < nheard[0]; i++, ry += rh) {
            face(g, hfrom[0][i], x + 14, ry + lineH / 2, 5);
            g.setColor(Ui.SUB);
            g.drawString(text(heard[0][i]), x + 26, ry, TL);
            if (done) {
                g.setColor(holds(heard[0][i]) ? GOOD : BAD);
                g.drawString(holds(heard[0][i]) ? "참" : "거짓", x + w - 10, ry, TR);
            }
        }
        if (nheard[0] == 0) {
            g.setColor(Ui.SUB);
            g.drawString("친구에게 들은 단서는 아직 없어요", Table.WIDTH / 2, ry + 4, TC);
        }
        g.setColor(Ui.SUB);
        g.drawString("0 을 누르면 닫혀요", Table.WIDTH / 2, y + h - lineH - 6, TC);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "번호가 붙은 말 여덟이", "스무 칸을 달려요", "경주 결과는 처음부터 정해져 있어요", "1등과 2등 말에 건 칩만 돌려받아요", "받은 칩이 가장 많으면 이겨요", "같이 들어오면 더 달린 말이 앞서요"},
            {"칩 걸기", "말들이 한 번 달릴 때마다", "칩을 세 개까지 걸어요", "칩은 모두 스무 개예요", "결승까지 세 칸 안에 든 말에는", "더 걸 수 없어요", "안 건 칩은 사라져요"},
            {"배수", "1등 말에 건 칩은 배수만큼 받아요", "2등 말은 그 절반이에요", "배수는 12 에서 시작해서", "그 말에 칩이 아홉 개 걸릴 때마다", "1 씩 줄어요", "2 보다 작아지지는 않아요"},
            {"단서", "저마다 단서를 하나씩 받아요", "3 6 9번째 달리기 뒤에", "하나씩 더 받아요", "받은 단서는 모두 참이에요", "모두의 단서를 모으면", "1등과 2등을 알 수 있어요"},
            {"말 걸기", "걸 때마다 두 번 말을 걸어요", "단서를 맞바꾸자고 하거나", "그냥 알려 달라고 해요", "친구가 준 단서는", "거짓일 수도 있어요", "나도 거짓 단서를 줄 수 있어요"},
            {"키와 시간", "2 8 말 고르기, 4 6 칩 수", "5 걸기, * 말 걸기", "0 단서 목록, # 남은 칩", "7 은 들은 소문을 모두 보여요", "거는 시간은 20초예요", "시간이 다 되면 올려 둔 칩만 걸려요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 2) return 0;
        String[] t = {"칩 0개 12배", "칩 27개 9배", "칩 90개 2배"};
        for (int i = 0; i < 3; i++) {
            int x = cx - 108 + i * 73;
            Ui.panel(g, x, y, 70, 20);
            g.setColor(Ui.TEXT);
            g.drawString(t[i], x + 35, y + 4, TC);
        }
        return 24;
    }
}
