/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 몽땅 모으기 (G62), the person and seven bots. Sixty-four cards: eight kinds of thing (three kinds have eight
 * cards, five have seven) and five 꽝. Everyone is dealt eight. In turn, a seat holds out «n of my this for n of
 * your that» to one other seat, the same number both ways, and the cards change hands if that seat takes it.
 * Whoever holds every card of one kind has 「몽땅 모았어요」 and is first at once; then whoever holds the most 꽝
 * is last. All five 꽝 in one hand is first too, and then whoever holds the most kinds is last. If nobody has
 * done it after fifteen times round the table, the seats rank by their biggest pile of one kind (level: fewer 꽝).
 *
 * It is on the shared table of many (Table.java) and uses promises (Pact.java). The swap is the turn's own deed,
 * not a promise: a promise stands for a round, a swap is over as it happens, and a round has up to 120 of them.
 * What is promised is the answer to 「뭘 모아요」, asked on one's own turn, twice a lap: the truth if the seat
 * keeps its word, something else if it does not. An answer is held against what the seat does: the next time it
 * asks the one it told for cards, it asks for what it really collects, and the word is then kept or found out
 * (Pact.check: trust up one, or down two). Trust weighs in whether a swap is taken.
 *
 * What is public is who swapped with whom and how many cards. Which cards is known to the two of the swap only,
 * and a hand is never shown before the end. A bot reads its own hand, its own dealings (what a seat asked it for,
 * what it handed over, who said no and who had none), what it was told, and the public counts: offerOf(), answer()
 * and pickGoal() take nothing else (../../test/CollectAllCheck hands every other hand round behind a bot's back).
 * 쉬움 holds out any card it does not collect to anyone. 보통 asks a seat it knows nothing of what it collects
 * before it deals with it, gives a seat what it believes that seat collects, keeps away from a seat after its own
 * kind or with none to give, and passes when nobody is left. 어려움 also leaves a kind another seat is after when
 * its own count is no better, takes up 꽝 with three in hand, and stops feeding a seat a card sooner than 보통.
 *
 * Decided here, where the plan's G62 section is silent: the kinds are 연 공 종 북 탈 붓 실 초 (the first three
 * have eight cards); a seat makes one offer a turn; a seat that has fewer cards than it is asked for says so;
 * bots do not ask the person what it collects (the person would need a screen to pick a lie on); the seats
 * between the first and the last rank by their biggest pile; # shows how many cards each seat has swapped;
 * 1 is «not this time» both ways (it lets the person's turn go by and turns a bot's offer down), so that # and 0
 * only ever put a board up or down; a turn is thirty seconds, an answer seven.
 */

import javax.microedition.lcdui.Graphics;

final class CollectAll extends Game implements Pact.Host {
    static final int P = 8, KINDS = 8, BLANK = 8, TYPES = 9, HAND = 8, LAPS = 15, TURNS = LAPS * P;
    /** How many cards there are of each kind, and of 꽝. */
    static final int[] SIZE = {8, 8, 8, 7, 7, 7, 7, 7, 5};
    static final String[] NAME = {"연", "공", "종", "북", "탈", "붓", "실", "초", "꽝"};
    static final int P_DEAL = 0, P_THINK = 1, P_MINE = 2, P_OFFER = 3, P_ASKME = 4, P_SHOW = 5, P_END = 6;
    static final int S_GIVE = 0, S_WHOM = 1, S_GET = 2;
    /** How an offer went: not yet, taken, turned down, the seat had too few, the turn was passed. */
    static final int R_NONE = 0, R_YES = 1, R_NO = 2, R_LACK = 3, R_PASS = 4;
    static final int E_NONE = 0, E_ALL = 1, E_LAPS = 2;
    static final int MINE_T = 300, ASK_T = 70, OFFER_T = 5, SHOW_T = 7, PASS_T = 4, END_T = 20, TALKS = 2;
    /** Bots stop asking each other at this many promises, so the person's own always fit (Pact.MAX). */
    static final int BOT_ASKS = Pact.MAX - LAPS * TALKS;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat neither asks nor is asked 「뭘 모아요」. Never reset. */
    final boolean[] mute = new boolean[P];
    /** The hands: have[seat][kind]. Hidden but for the person's own. */
    final int[][] have = new int[P][TYPES];
    /** What each bot collects: its own mind, hidden. */
    final int[] goal = new int[P];
    /**
     * What a seat learned in its own dealings: wants[s][t] is the kind t last asked s for (-1 = never),
     * has[s][t][k] how many of k s knows t to hold at the least, lack[s][t][k] that t had too few of k for s,
     * sour[s][t] how many times running t has said no to s, said[s][t] what t told s it collects (-1 = nothing, or
     * found out to be a lie).
     */
    final int[][] wants = new int[P][P], sour = new int[P][P], said = new int[P][P];
    final int[][][] has = new int[P][P][TYPES];
    final boolean[][][] lack = new boolean[P][P][TYPES];
    /** How many cards t had swapped in all (public) when it told s it had too few of k. */
    final int[][][] lackAt = new int[P][P][TYPES];
    /** Public: how many cards each seat has swapped so far; each seat's biggest pile once the round is over. */
    final int[] pub = new int[P], piles = new int[P];
    final boolean[] done = new boolean[P];
    /** What each seat told the person it collects (-1 = nothing), and whether that was found out to be a lie. */
    final int[] heard = new int[P];
    final boolean[] lied = new boolean[P];
    /** The offer on the table: who holds out how many of what to whom for what, how it went, and a bot's answer before it is shown. */
    int oFrom, oTo, oGive, oGet, oN, oRes, oAns;
    /** The person's offer in the making: the step, and the kind, count, seat and kind chosen. */
    int step, cGive, cN, cWhom, cGet;
    int phase, turnNo, first, cur, wait, job, swaps, ended;
    private final int[] ask = new int[Pact.LINES];
    /** For the checks: how the offers of the round went (taken, turned down, too few, passed). */
    final int[] tally = new int[5];

    int id() {
        return 62;
    }

    int tags() {
        return tags(AUCTION, 0, BUNDLE2);
    }

    String name() {
        return "몽땅 모으기";
    }

    int seats() {
        return P;
    }

    /** A card of kind k, 22 x 16, its name on its colour. {@code on} false: a pile with none in it. */
    static void tile(Graphics g, int x, int y, int k, boolean on) {
        Ui.pill(g, x, y, 22, 16, !on ? Ui.RAISED : k == BLANK ? Ui.PAPER_DIM : Ui.HUE[k]);
        g.setColor(on ? Ui.INK : Ui.SUB);
        g.drawString(NAME[k], x + 11, y + 2, TC);
    }

    /** A card face down, 10 x 14. */
    static void back(Graphics g, int x, int y) {
        g.setColor(Ui.PAPER_DIM);
        g.fillRoundRect(x, y, 10, 14, 3, 3);
        g.setColor(Ui.LINE);
        g.fillRect(x + 3, y + 4, 4, 6);
    }

    void icon(Graphics g, int cx, int cy) {
        for (int i = 0; i < 3; i++) {
            g.setColor(Ui.KIND_LIP[AUCTION - 1]);
            g.fillRoundRect(cx - 10 + i * 5, cy - 8 + i * 2, 11, 14, 3, 3);
            g.setColor(Ui.KIND[AUCTION - 1]);
            g.fillRoundRect(cx - 10 + i * 5, cy - 8 + i * 2, 10, 13, 3, 3);
        }
        g.setColor(Ui.INK);
        g.fillRect(cx + 3, cy - 1, 4, 4);
    }

    static String obj(int k) {
        return NAME[k] + (k == 7 ? "를" : "을");
    }

    int lvl(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    void begin() {
        table.clear();
        pact.begin();
        int[] deck = new int[P * HAND];
        do { // a hand that is already all of one kind is dealt again (it never is)
            int n = 0;
            for (int k = 0; k < TYPES; k++) for (int i = 0; i < SIZE[k]; i++) deck[n++] = k;
            for (int i = n - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = deck[i];
                deck[i] = deck[j];
                deck[j] = t;
            }
            for (int s = 0; s < P; s++) {
                for (int k = 0; k < TYPES; k++) have[s][k] = 0;
                for (int i = 0; i < HAND; i++) have[s][deck[s * HAND + i]]++;
            }
        } while (anyDone());
        for (int s = 0; s < P; s++) {
            goal[s] = heard[s] = -1;
            pub[s] = piles[s] = 0;
            done[s] = lied[s] = false;
            for (int t = 0; t < P; t++) {
                wants[s][t] = said[s][t] = -1;
                sour[s][t] = 0;
                for (int k = 0; k < TYPES; k++) {
                    has[s][t][k] = lackAt[s][t][k] = 0;
                    lack[s][t][k] = false;
                }
            }
        }
        for (int s = 0; s < P; s++) goal[s] = pickGoal(s);
        first = rnd.nextInt(1000) % P;
        oFrom = oTo = -1;
        oGive = oGet = oN = oAns = 0;
        oRes = R_NONE;
        step = cGive = cGet = wait = job = swaps = turnNo = 0;
        cN = cWhom = 1;
        ended = E_NONE;
        for (int i = 0; i < tally.length; i++) tally[i] = 0;
        cur = first;
        startLap();
    }

    private boolean anyDone() {
        for (int s = 0; s < P; s++) for (int k = 0; k < TYPES; k++) if (have[s][k] == SIZE[k]) return true;
        return false;
    }

    /** A new time round the table: a new stretch of talk, and the bots ask each other first. */
    private void startLap() {
        pact.phase(TALKS);
        phase = P_DEAL;
        busy = true;
    }

    /** The turn of seat (first + turnNo): a bot's is a job, the person's is on the clock. */
    private void enter() {
        cur = (first + turnNo) % P;
        table.lit(cur);
        oRes = R_NONE;
        oFrom = oTo = -1;
        if (bot[cur] >= 0) {
            phase = P_THINK;
            job = 0;
            busy = true;
            return;
        }
        phase = P_MINE;
        step = S_GIVE;
        cGive = -1;
        cGive = held(0, 1);
        cN = 1;
        clock(MINE_T);
        sound(Sound.TOGGLE);
    }

    /** The bots' jobs: at the start of a lap their asking each other; on a bot's turn its offer, then the answer of the bot it is held out to. */
    boolean think() {
        if (phase == P_DEAL) {
            if (!pact.think()) return false;
            enter();
            return phase != P_THINK;
        }
        if (phase != P_THINK) return true;
        if (job == 0) {
            goal[cur] = pickGoal(cur);
            int r = rnd.nextInt(1000), o = offerOf(cur, r);
            if (o >= 0 && offers(cur, o & 15, ask) > 0) { // it knows nothing of the seat it means to hold out to: it asks first, as the person may, and thinks again
                pact.ask(cur, o & 15, ask[0]);
                o = offerOf(cur, r);
            }
            oFrom = cur;
            if (o < 0) { // a hand with nothing to hold out
                oRes = R_PASS;
                phase = P_SHOW;
                wait = PASS_T;
                return true;
            }
            oTo = o & 15;
            oGive = o >> 4 & 15;
            oGet = o >> 8 & 15;
            oN = o >> 12;
            job = 1;
            return false;
        }
        oAns = R_NONE;
        if (bot[oTo] >= 0) {
            goal[oTo] = pickGoal(oTo);
            oAns = answer(oTo, oFrom, oGive, oGet, oN, rnd.nextInt(100));
        }
        phase = P_OFFER;
        wait = OFFER_T;
        return true;
    }

    // ---- the bots: each reads its own hand, its own dealings, what it was told and the public counts ----
    /** What seat {@code s} believes seat {@code t} collects (-1 = no idea): what t asked it for, else what t told it (unless that was found out). */
    int belief(int s, int t) {
        return wants[s][t] >= 0 ? wants[s][t] : said[s][t];
    }

    /** What a pile is worth to a bot as the one to collect: 쉬움 counts cards, the others how far along the kind is, 어려움 less for a kind in {@code rivals} (a bit a kind). */
    private int worth(int s, int k, int lvl, int rivals) {
        if (lvl == EASY) return have[s][k];
        return have[s][k] * 56 / SIZE[k] - (lvl == HARD && (rivals >> k & 1) != 0 ? 5 : 0);
    }

    /** What bot {@code s} collects now: the pile worth most, the one it already collects when level. 꽝 only for 어려움 with three in hand. */
    int pickGoal(int s) {
        int lvl = lvl(s), best = goal[s], rivals = 0;
        for (int t = 0; t < P; t++) if (t != s && belief(s, t) >= 0) rivals |= 1 << belief(s, t); // the kinds it believes another seat is after
        for (int k = 0; k < TYPES; k++) {
            if (k == BLANK && (lvl < HARD || have[s][BLANK] < 3)) continue;
            if (best < 0 || worth(s, k, lvl, rivals) > worth(s, best, lvl, rivals)) best = k;
        }
        return best;
    }

    /**
     * The offer bot {@code s} makes, {@code r} (0 ~ 999) from the seed: to | give << 4 | get << 8 | n << 12, or -1 when it
     * holds nothing but what it collects or (보통 and up) knows of nobody who might have a card for it. It always asks
     * for what it collects.
     */
    int offerOf(int s, int r) {
        int g = goal[s], lvl = lvl(s), kinds = 0, spare = -1;
        for (int k = 0; k < TYPES; k++) {
            if (k == g || have[s][k] == 0) continue;
            kinds++;
            // what it lets go of when it knows nothing of the other seat: the pile it has least of, a kind before 꽝 (nobody takes 꽝 for nothing)
            if (spare < 0 || have[s][k] + (k == BLANK ? 9 : 0) < have[s][spare] + (spare == BLANK ? 9 : 0)) spare = k;
        }
        if (kinds == 0) return -1;
        int to = (s + 1 + r % (P - 1)) % P;
        if (lvl == EASY) { // anyone, any card it does not collect
            int pick = r / 8 % kinds, x = -1;
            for (int k = 0; k < TYPES && x < 0; k++) if (k != g && have[s][k] > 0 && pick-- == 0) x = k;
            return to | x << 4 | g << 8 | 1 << 12;
        }
        int give = spare, best = -99, n = 1;
        to = -1;
        for (int i = 0; i < P - 1; i++) {
            int t = (s + 1 + (r + i) % (P - 1)) % P, b = belief(s, t), sc = 0, x = spare;
            if (b == g) continue; // it is after the same kind: it will not let go of any
            if (b >= 0 && have[s][b] > 0) {
                x = b; // what that seat collects: it will take it
                sc += 4;
            }
            if (has[s][t][g] > 0) {
                sc += 3;
            } else if (lack[s][t][g]) {
                if (lackAt[s][t][g] == pub[t]) continue; // it said it had none, and it has swapped nothing since
                sc -= 2;
            }
            if (x == spare) sc -= 2 * sour[s][t]; // it has said no to a card like this before
            if (sc > best) {
                best = sc;
                to = t;
                give = x;
            }
        }
        if (to < 0) return -1; // nobody left to ask: it lets the turn go by
        if (give != spare && has[s][to][g] >= 2 && have[s][give] >= 2) n = Math.min(3, Math.min(has[s][to][g], have[s][give]));
        return to | give << 4 | g << 8 | n << 12;
    }

    /** Whether bot {@code t} will not hand {@code n} of {@code y} to seat {@code f} because f has taken many cards already and this could be the last it needs. */
    private boolean blocks(int t, int f, int y, int n, int lvl) {
        return lvl > EASY && pub[f] + n >= SIZE[y] - (lvl == HARD ? 2 : 1);
    }

    /**
     * What bot {@code t} says to «{@code n} of {@code x} for {@code n} of your {@code y}» from seat {@code f}, {@code r}
     * (0 ~ 99) from the seed. It never lets go of what it collects; it takes what adds to it, or rids it of 꽝; and
     * for the rest its trust in f and its temperament decide.
     */
    int answer(int t, int f, int x, int y, int n, int r) {
        if (have[t][y] < n) return R_LACK;
        int g = goal[t], lvl = lvl(t);
        if (y == g || pact.grudge[t][f]) return R_NO;
        boolean mine = x == g && have[t][g] + n == SIZE[g]; // it completes its own kind with this
        if (!mine && blocks(t, f, y, n, lvl)) return R_NO;
        int value = x == g ? 2 * n : 0;
        if (g != BLANK) value -= 2 * ((x == BLANK ? n : 0) - (y == BLANK ? n : 0));
        return value + Pact.TRUST_W * pact.trust[t][f] + pact.leaning(t, f, r) >= 1 ? R_YES : R_NO;
    }

    // ---- the promises (Pact.Host): 「뭘 모아요」 ----
    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to]) return 0;
        if (pact.person(from)) {
            if (phase != P_MINE) return 0;
        } else if (phase != P_DEAL && phase != P_THINK || pact.person(to) || pact.np >= BOT_ASKS || lvl(from) == EASY || belief(from, to) >= 0) {
            return 0; // a bot asks at the start of a lap or on its own turn, another bot, one it knows nothing about yet
        }
        out[0] = Pact.offer(Pact.TELL, 0, 0);
        return 1;
    }

    /**
     * Asking is worth something to one that knows nothing of the other. Telling the truth is worth the other's trust
     * while laps remain; a lie hides what one collects, and that is worth more from a seat believed to be after the same.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (asker) return keep && belief(seat, other) < 0 ? 1 : 0;
        if (keep) return turnNo / P < LAPS - 3 ? 1 : 0;
        return goal[seat] >= 0 && belief(seat, other) == goal[seat] ? 2 : 1;
    }

    public void apply(int p) {
        if (pact.told[p] < 0) return;
        said[pact.from[p]][pact.to[p]] = pact.told[p];
        if (!pact.person(pact.from[p])) return;
        heard[pact.to[p]] = pact.told[p];
        lied[pact.to[p]] = false;
    }

    public String say(int offer, int told) {
        return told < 0 ? "뭘 모아요" : obj(told) + " 모아요";
    }

    /** The truth is what the seat collects now; a lie is another of the eight kinds. */
    public int tell(int seat, int offer, boolean truth, int r) {
        int g = goal[seat];
        return truth ? g : g == BLANK ? r % KINDS : (g + 1 + r % (KINDS - 1)) % KINDS;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- an offer and what comes of it ----
    /** The first kind after {@code k} (going {@code step}) that seat {@code s} holds a card of. */
    private int held(int s, int step) {
        int k = cGive;
        for (int i = 0; i < TYPES; i++) {
            k = ((k + step) % TYPES + TYPES) % TYPES;
            if (have[s][k] > 0) return k;
        }
        return cGive;
    }

    /** The person holds out what it chose. */
    private void propose() {
        if (have[0][cGive] < cN || cGet == cGive) return; // never more than it holds
        oFrom = 0;
        oTo = cWhom;
        oGive = cGive;
        oGet = cGet;
        oN = cN;
        goal[oTo] = pickGoal(oTo);
        conclude(answer(oTo, 0, oGive, oGet, oN, rnd.nextInt(100)));
    }

    private void pass() {
        leaveMine();
        oFrom = cur;
        oRes = R_PASS;
        phase = P_SHOW;
        wait = PASS_T;
    }

    private void leaveMine() {
        time = full = 0;
        table.lit(cur);
        if (pact.talking()) pact.ui = Pact.U_NONE; // the turn is over: the talk goes with it
    }

    /**
     * The offer on the table is answered. Whatever the answer, the one asked has learned what the other is after and
     * that it holds what it held out, and a word it was given about that is now kept or found out. Taken: the cards
     * change hands, the same number both ways, and whoever now holds all of a kind is done.
     */
    void conclude(int res) {
        int f = oFrom, t = oTo;
        if (phase == P_MINE) leaveMine();
        time = full = 0;
        oRes = res;
        tally[res]++;
        wants[t][f] = oGet;
        has[t][f][oGive] = Math.max(has[t][f][oGive], oN);
        for (int p = 0; p < pact.np; p++) {
            if (pact.from[p] != t || pact.to[p] != f || pact.state[p] != Pact.LIVE || pact.told[p] < 0) continue;
            pact.check(p, oGet);
            if (pact.state[p] != Pact.BROKEN) continue;
            if (said[t][f] == pact.told[p]) said[t][f] = -1; // found out: what it said is no longer believed
            if (pact.person(t) && heard[f] == pact.told[p]) lied[f] = true;
        }
        if (res == R_LACK) {
            lack[f][t][oGet] = true;
            lackAt[f][t][oGet] = pub[t];
        }
        if (res == R_NO) { // «no», not «I have none»: it holds them, and this offer was not the way to them
            has[f][t][oGet] = Math.max(has[f][t][oGet], oN);
            sour[f][t]++;
        }
        if (res == R_YES) swap(f, t, oGive, oGet, oN);
        phase = P_SHOW;
        wait = anyDone() ? END_T : SHOW_T;
        boolean me = bot[0] < 0 && (f == 0 || t == 0);
        sound(anyDone() ? Sound.BIG : !me ? Sound.MOVE : res == R_YES ? Sound.GOOD : Sound.BAD);
    }

    /** {@code n} of {@code x} go from f to t and {@code n} of {@code y} from t to f. */
    private void swap(int f, int t, int x, int y, int n) {
        have[f][x] -= n;
        have[t][x] += n;
        have[t][y] -= n;
        have[f][y] += n;
        has[f][t][x] += n;
        has[t][f][y] += n;
        has[t][f][x] = Math.max(0, has[t][f][x] - n);
        has[f][t][y] = Math.max(0, has[f][t][y] - n);
        lack[f][t][x] = lack[t][f][y] = false;
        sour[f][t] = 0;
        pub[f] += n;
        pub[t] += n;
        swaps++;
        table.say(f, seat(t) + n);
        table.say(t, seat(f) + n);
        table.rumour(who(f) + " " + pact.with(t) + " " + n + "장 바꿨어요");
        for (int k = 0; k < TYPES; k++) {
            if (have[f][k] == SIZE[k]) done[f] = true;
            if (have[t][k] == SIZE[k]) done[t] = true;
        }
    }

    /** The kind seat {@code s} has most of (the lower one when level); 꽝 if it holds them all. */
    int top(int s) {
        if (have[s][BLANK] == SIZE[BLANK]) return BLANK;
        int best = 0;
        for (int k = 1; k < KINDS; k++) if (have[s][k] > have[s][best]) best = k;
        return best;
    }

    private void finish(int how) {
        ended = how;
        phase = P_END;
        over = true;
        table.lit(-1);
        for (int s = 0; s < P; s++) {
            piles[s] = have[s][top(s)];
            table.say(s, NAME[top(s)] + piles[s] + "장");
        }
        for (int p = 0; p < pact.np; p++) // the hands are open: every word still standing is held against them
            if (pact.state[p] == Pact.LIVE && pact.told[p] >= 0) pact.check(p, goal[pact.to[p]]);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_MINE && pact.key(code, act)) return;
        if (phase == P_ASKME) { // an offer to the person: it is shown over whatever board is up, and 5 and 1 are its keys whatever is up
            if (act == FIRE) conclude(R_YES);
            else if (code == '1') conclude(R_NO);
            else table.key(code);
            return;
        }
        if (table.key(code)) return;
        if (phase != P_MINE) return;
        if (code == '1') {
            pass();
        } else if (code == '3') {
            step = S_GIVE;
            table.lit(cur);
        } else if (step == S_GIVE) {
            if (act == UP || act == DOWN) {
                cGive = held(0, act == UP ? -1 : 1);
                cN = 1;
            } else if (act == LEFT || act == RIGHT) {
                int most = have[0][cGive];
                cN = act == LEFT ? (cN > 1 ? cN - 1 : most) : cN < most ? cN + 1 : 1;
            } else if (act == FIRE) {
                step = S_WHOM;
                table.lit(cWhom);
            } else {
                return;
            }
            sound(Sound.MOVE);
        } else if (step == S_WHOM) {
            if (act == LEFT || act == RIGHT) {
                cWhom = (cWhom - 1 + (act == LEFT ? P - 2 : 1)) % (P - 1) + 1;
                table.lit(cWhom);
            } else if (act == FIRE) {
                step = S_GET;
                if (cGet == cGive) cGet = (cGive + 1) % TYPES;
            } else {
                return;
            }
            sound(Sound.MOVE);
        } else if (act == UP || act == DOWN || act == LEFT || act == RIGHT) {
            int d = act == UP || act == LEFT ? TYPES - 1 : 1;
            cGet = (cGet + d) % TYPES;
            if (cGet == cGive) cGet = (cGet + d) % TYPES;
            sound(Sound.MOVE);
        } else if (act == FIRE) {
            propose();
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_MINE) {
            if (timeUp()) pass(); // out of time: the turn goes by
        } else if (phase == P_OFFER) {
            if (--wait > 0) return;
            if (bot[oTo] >= 0) {
                conclude(oAns);
            } else if (have[oTo][oGet] < oN) {
                conclude(R_LACK);
            } else {
                phase = P_ASKME;
                clock(ASK_T);
                sound(Sound.TOGGLE);
            }
        } else if (phase == P_ASKME) {
            if (timeUp()) conclude(R_NO); // out of time: turned down
        } else if (phase == P_SHOW && --wait <= 0) {
            if (anyDone()) {
                finish(E_ALL);
            } else if (++turnNo == TURNS) {
                finish(E_LAPS);
            } else if (turnNo % P == 0) {
                startLap();
            } else {
                enter();
            }
        }
    }

    String round() {
        return Math.min(turnNo / P + 1, LAPS) + "/" + LAPS;
    }

    // ---- the ranking ----
    private int blanks(int s) {
        return have[s][BLANK];
    }

    private int kindsOf(int s) {
        int n = 0;
        for (int k = 0; k < KINDS; k++) if (have[s][k] > 0) n++;
        return n;
    }

    /** Whether seat a stands before seat b by its piles: the bigger pile of one kind, then fewer 꽝. */
    private boolean before(int a, int b) {
        int pa = have[a][top(a)], pb = have[b][top(b)];
        return pa > pb || pa == pb && blanks(a) < blanks(b);
    }

    /**
     * Whoever collected all of something is first. Then the last: whoever holds the most 꽝, or, when it was the 꽝
     * that were collected, whoever holds the most kinds. The seats between, and every seat when nobody collected
     * anything, stand by their piles.
     */
    int place(int seat) {
        int winners = 0, worst = -1, lasts = 0;
        boolean blanksOut = false;
        for (int s = 0; s < P; s++) {
            if (!done[s]) continue;
            winners++;
            if (have[s][BLANK] == SIZE[BLANK]) blanksOut = true;
        }
        if (winners == 0) {
            int p = 1;
            for (int s = 0; s < P; s++) if (before(s, seat)) p++;
            return p;
        }
        if (done[seat]) return 1;
        for (int s = 0; s < P; s++) if (!done[s]) worst = Math.max(worst, blanksOut ? kindsOf(s) : blanks(s));
        for (int s = 0; s < P; s++) if (!done[s] && (blanksOut ? kindsOf(s) : blanks(s)) == worst) lasts++;
        if ((blanksOut ? kindsOf(seat) : blanks(seat)) == worst) return P - lasts + 1;
        int p = winners + 1;
        for (int s = 0; s < P; s++) if (!done[s] && (blanksOut ? kindsOf(s) : blanks(s)) != worst && before(s, seat)) p++;
        return p;
    }

    String note(int seat) {
        int k = top(seat);
        String s = NAME[k] + have[seat][k] + (done[seat] ? " 몽땅" : k != BLANK && blanks(seat) > 0 ? " 꽝" + blanks(seat) : "");
        return bot[seat] < 0 ? s : s + " " + Pact.TEMPERS[pact.temper[seat]];
    }

    /** Having collected it all: the sooner the better (85 ~ 99). Else the biggest pile. */
    int score() {
        return done[0] ? 100 - Math.min(turnNo / P + 1, LAPS) : have[0][top(0)];
    }

    String scoreText(int v) {
        return v >= 50 ? (100 - v) + "바퀴에 몽땅" : "한 가지 " + v + "장";
    }

    // ---- painting ----
    private void box(Graphics g, int x, int y, String title, boolean active) {
        Ui.pill(g, x, y, 66, 46, Ui.RAISED);
        if (active) {
            g.setColor(Ui.ACCENT);
            frame(g, x - 1, y - 1, 68, 48, 2);
        }
        g.setColor(Ui.SUB);
        g.drawString(title, x + 33, y + 2, TC);
    }

    private void cards(Graphics g, int x, int y, int k, int n) {
        tile(g, x + 22, y + 15, k, true);
        g.setColor(Ui.TEXT);
        g.drawString(n + "장", x + 33, y + 32, TC);
    }

    private void seatIn(Graphics g, int x, int y, int s) {
        face(g, s, x + 33, y + 23, 7);
        g.setColor(Ui.TEXT);
        g.drawString(seat(s), x + 33, y + 32, TC);
    }

    private String endText() {
        int n = 0, w = -1;
        for (int s = 0; s < P; s++) {
            if (!done[s]) continue;
            n++;
            w = s;
        }
        return n == 0 ? "열다섯 바퀴가 끝났어요" : n > 1 ? "둘이 함께 몽땅 모았어요" : who(w) + " " + obj(top(w)) + " 몽땅 모았어요";
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && phase == P_MINE, asked = me && phase == P_ASKME;
        boolean shown = (phase == P_OFFER || phase == P_SHOW || asked) && oRes != R_PASS && oFrom >= 0 && oTo >= 0;
        table.paint(g, top);
        int by = Table.boardTop(top) + 2, my = Table.mineTop(bottom), py = by + 18, x1 = 14, x2 = 87, x3 = 160;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, phase == P_END ? endText() : phase == P_DEAL ? "서로 묻고 있어요" : asked ? who(oFrom) + " 바꾸재요" : me && cur == 0 ? "내 차례예요" : seat(cur) + " 차례예요", w / 2, by, TC);
        Ui.panel(g, 8, by + 15, w - 16, 52);
        String s = null;
        int color = Ui.SUB;
        if (mine) {
            box(g, x1, py, "줄 것", step == S_GIVE && !pact.talking());
            cards(g, x1, py, cGive, cN);
            box(g, x2, py, "누구", step == S_WHOM && !pact.talking());
            if (step >= S_WHOM) seatIn(g, x2, py, cWhom);
            box(g, x3, py, "받을 것", step == S_GET && !pact.talking());
            if (step == S_GET) cards(g, x3, py, cGet, cN);
            s = step == S_GIVE ? "2 8 줄 것  4 6 장수  5 다음" : step == S_WHOM ? "4 6 누구  5 다음" : "2 8 받을 것  5 내밀기";
            color = Ui.ACCENT;
        } else if (shown && me && (oFrom == 0 || oTo == 0)) { // the person's own dealing: the cards are named
            boolean out = oFrom == 0;
            box(g, x1, py, out ? "줄 것" : "받을 것", false);
            cards(g, x1, py, oGive, oN);
            box(g, x2, py, out ? "누구" : "누가", false);
            seatIn(g, x2, py, out ? oTo : oFrom);
            box(g, x3, py, out ? "받을 것" : "줄 것", false);
            cards(g, x3, py, oGet, oN);
        } else if (shown) { // between two others: who, whom and how many, the cards face down
            box(g, x1, py, "내미는 쪽", false);
            seatIn(g, x1, py, oFrom);
            box(g, x2, py, "서로", false);
            for (int i = 0; i < oN; i++) back(g, x2 + 33 - oN * 6 + i * 12 + 1, py + 16);
            g.setColor(Ui.TEXT);
            g.drawString(oN + "장씩", x2 + 33, py + 32, TC);
            box(g, x3, py, "받는 쪽", false);
            seatIn(g, x3, py, oTo);
        } else {
            g.setColor(Ui.SUB);
            g.drawString(phase == P_END ? "모두의 카드를 열어요" : phase == P_SHOW ? "차례를 넘겼어요" : "무엇을 내밀지 생각하고 있어요", w / 2, by + 35, TC);
        }
        if (asked) {
            Ui.button(g, w / 2 - 94, by + 71, 88, lineH, "5 바꾸기", true);
            Ui.button(g, w / 2 + 6, by + 71, 88, lineH, "1 싫어요", false);
        } else {
            if (shown && phase == P_OFFER) {
                s = oN + "장씩 바꾸자고 해요";
            } else if (shown) {
                boolean toMe = me && oTo == 0;
                s = oRes == R_YES ? "바꿨어요" : oRes == R_LACK ? (toMe ? "그만큼 없어서 못 바꿨어요" : "그만큼 없대요") : toMe ? "싫다고 했어요" : "싫대요";
                color = oRes == R_YES ? GOOD : oRes == R_LACK ? WARN : BAD;
            }
            if (s != null) {
                g.setColor(color);
                g.drawString(s, w / 2, by + 70, TC);
            }
            int ry = by + 84;
            String some = "", none = "";
            for (int k = 0; k < TYPES; k++) {
                if (has[0][cWhom][k] > 0) some += " " + NAME[k];
                else if (lack[0][cWhom][k]) none += " " + NAME[k];
            }
            if (some.length() > 0) some = "있음:" + some;
            if (none.length() > 0) none = (some.length() > 0 ? some + "  " : "") + "없음:" + none;
            else none = some;
            if (mine && step == S_WHOM && (heard[cWhom] >= 0 || wants[0][cWhom] >= 0 || none.length() > 0)) { // what the person knows of the seat chosen
                if (heard[cWhom] >= 0) {
                    g.setColor(lied[cWhom] ? BAD : Ui.TEXT);
                    g.drawString(seat(cWhom) + ": " + obj(heard[cWhom]) + " 모은대요" + (lied[cWhom] ? " (거짓말이었어요)" : ""), w / 2, ry, TC);
                    ry += lineH + 1;
                }
                if (wants[0][cWhom] >= 0) {
                    g.setColor(Ui.TEXT);
                    g.drawString("나한테 " + obj(wants[0][cWhom]) + " 달라고 했어요", w / 2, ry, TC);
                    ry += lineH + 1;
                }
                if (none.length() > 0) {
                    g.setColor(Ui.SUB);
                    g.drawString(none, w / 2, ry, TC);
                }
            } else {
                table.paintRumours(g, ry, lineH);
            }
        }
        // what is the person's: the hand, a pile a kind, and what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        for (int k = 0; k < TYPES; k++) {
            int x = 9 + k * 25, n = have[0][k];
            tile(g, x, my + 4, k, n > 0);
            if (mine && step == S_GIVE && k == cGive && !pact.talking()) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 2, my + 2, 26, 20, 2);
            }
            g.setColor(n > 0 ? Ui.TEXT : Ui.FAINT);
            g.drawString(n + "/" + SIZE[k], x + 11, my + 22, TC);
        }
        g.setColor(mine || asked ? Ui.ACCENT : Ui.SUB);
        g.drawString(mine ? "1 넘기기  3 처음부터  * 말 걸기 " + pact.talks + "번" : asked ? "5 바꾸기  1 싫어요" : "# 바꾼 장수  0 소문", w / 2, my + 40, TC);
        if (asked) return; // an offer to the person is not to be missed behind a board
        if (!table.paintOver(g, this, top, bottom, phase == P_END ? piles : pub, "장")) pact.paint(g, Table.boardTop(top), bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드는 여덟 가지와 꽝이에요", "모두 여덟 장씩 받아요", "차례마다 한 친구와 카드를", "같은 장수로 맞바꿔요", "한 가지를 몽땅 모으면", "바로 1등이에요"},
            {"몽땅 모으기", "연 공 종은 여덟 장씩이고", "나머지 다섯 가지는 일곱 장씩", "꽝은 다섯 장이에요", "꽝을 몽땅 모아도 1등이에요", "내 카드 아래 숫자는", "가진 장수와 모두 몇 장인지예요"},
            {"꼴찌와 순위", "누가 한 가지를 다 모으면", "꽝이 가장 많은 사람이 꼴찌예요", "꽝을 다 모아서 끝나면", "가진 가짓수가 많으면 꼴찌예요", "열다섯 바퀴가 지나면", "한 가지를 많이 가진 순서예요"},
            {"맞바꾸기", "2 8 로 줄 카드를 고르고", "4 6 으로 장수를 정해요", "5 를 누르고 친구를 골라요", "받고 싶은 카드를 고르면", "친구가 받거나 싫다고 해요", "1 은 차례 넘기기예요"},
            {"말 걸기", "내 차례에 * 로 말을 걸어요", "뭘 모으는지 물어볼 수 있어요", "참말일 수도 있고", "거짓말일 수도 있어요", "남들이 바꾼 카드는", "몇 장인지만 보여요"},
            {"키와 시간", "내 차례는 30초예요", "시간이 다 되면 넘어가요", "친구가 바꾸자고 하면", "5 바꾸기, 1 싫어요", "# 은 바꾼 장수를 보여요", "0 은 들은 소문을 보여요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        for (int i = 0; i < 7; i++) tile(g, cx - 83 + i * 24, y, 3, true);
        return 18;
    }
}
