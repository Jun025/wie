/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 둥근 자리 줄 세우기 (G76), the person and nine bots. Ten sit in a ring, each with a number only it knows: 1 to 9
 * and one X. All anyone is shown is how many sit in the longest line: neighbours whose numbers go up by one from
 * seat to seat, either way round the ring (1 comes after 9, the X is in no line). Then comes the time to change
 * places: every seat in turn may ask one other to swap with it, the other has to say yes, and a seat swaps once a
 * round. The length is shown again, and with the next round every number goes up by one: the 9 becomes the X and
 * the X becomes 1.
 *
 * The round is over the moment a showing finds a line of exactly five (six in a row is not five). The one in the
 * middle of the five, the third, is first; the other four are second; whoever is the X then is last, and everyone
 * else stands between. After twelve rounds without a five, those in the longest line are first and the X is last.
 *
 * It uses promises (Pact.java) and, of the shared table of many (Table.java), the record of swaps on # and the
 * rumours on 0: the seat strip would show the ten in seat order, and what matters here is who sits next to whom,
 * so the ring has the whole board. What is promised is a word and an agreement:
 *   「번호 알려 줘요」 the seat says a number, and the whole table hears it. It is the truth if the seat keeps its
 *     word; the X always makes one up. What was said stays at the seat's face with a question mark and goes up
 *     with the rounds as the numbers do. A seat says its number once.
 *   「다음에 자리 바꿔요」 next round, whichever of the two has its turn first asks the other, and the other takes
 *     it. Asking someone else, letting the turn go by, taking another's swap first or saying no breaks it.
 * The person may also say a number of its own to the table, true or made up. The ask and the answer of a turn
 * are the turn's own deed, not a promise (up to a hundred and twenty a round); trust, a grudge and the
 * temperament weigh in the answer (takes()).
 *
 * What is hidden: every number, so who the X is. What is public: the length shown, the seating, who swapped
 * with whom, and what each seat said. A bot reads its own number and those public things, nothing else
 * (../../test/RingLineupCheck hands the other numbers round behind a bot's back):
 *   bel(s, t)    the number s takes t to have: what t said, unless s has come to doubt t, holds that number
 *                itself, or another seat said the same.
 *   doubt[s][t]  s no longer takes t's word. A line s reckons longer than the length shown has a lie in it:
 *                보통 then doubts everyone in such a line of its own, 어려움 whoever came to any such line last.
 *   delta()      what a swap is worth to a seat: how long a line it would sit in by its reckoning, the middle of
 *                five most of all, six and more less. The X reckons with next round's numbers, when it is 1.
 * 쉬움 asks anyone and takes one ask in two. 보통 and 어려움 ask for the swap worth most to them and take one
 * that loses them nothing; 어려움 also leaves out a seat that would lose by it, and shuns a five it is not in.
 *
 * Decided here, where the plan's G76 section is silent or the table of ten made it so: ten seats, 1 to 9 and X
 * (the plan's twelve do not fit a table); a line may go up either way round; the five is looked for at both
 * showings of a round; the first seating has no line longer than two; a said number is heard by all and said
 * once; turns go round the ring from a place that moves on a round; a seat that said no is not asked again that
 * round; 1 lets the turn go by and says no; bots put nothing to the person and do not ask its number (the person
 * says it, or does not). A turn is ten seconds, an answer five.
 */

import javax.microedition.lcdui.Graphics;

final class RingLineup extends Game implements Pact.Host {
    static final int P = 10, N = 9, X = 0, UNK = -1, FIVE = 5, ROUNDS = 12;
    static final int P_TALK = 0, P_LOOK = 1, P_SHOW = 2, P_THINK = 3, P_OFFER = 4, P_MINE = 5, P_ASKME = 6, P_DONE = 7, P_OPEN = 8, P_END = 9;
    /** How an ask went: not yet, taken, turned down, the turn was let go by. */
    static final int R_NONE = 0, R_YES = 1, R_NO = 2, R_PASS = 3;
    static final int SHOW_T = 20, OFFER_T = 4, DONE_T = 6, DONE_ME_T = 12, PASS_T = 3, MINE_T = 100, ASK_T = 50, TALKS = 2;
    /** The end: a number opens every OPEN_EACH ticks, the temperaments from TEMPER_AT on, the result card after OPEN_T. */
    static final int OPEN_EACH = 3, TEMPER_AT = 60, OPEN_T = 90;
    /** Bots agree on this many swaps a round at the most; in a hundred, how often 쉬움 takes an ask. */
    static final int BOT_ROUND = 2, EASY_TAKES = 50;
    /** worth(): what 어려움 takes off for a five it is not in, and what the X takes off for any five (it would be last). */
    static final int AWAY = 60, LAST = 300;
    static final int TELL = Pact.TELL, SWAP = Pact.SWAP, CLAIM = 9, WEIGH = -2;
    static final int END_FIVE = 1, END_ROUNDS = 2;
    /** The ring on screen: place i is RX * SIN, RY * COS thousandths from the middle, clockwise from the top. */
    static final int RX = 96, RY = 62;
    private static final int[] SIN = {0, 588, 951, 951, 588, 0, -588, -951, -951, -588}, COS = {1000, 809, 309, -309, -809, -1000, -809, -309, 309, 809};

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat says no number, is asked none, and makes and takes no promise. Never reset. */
    final boolean[] mute = new boolean[P];
    /**
     * Three values the table of ten was tuned by (the check plays the values it started from beside these). The first
     * seating is dealt again while its longest line is longer than startMost; a bot asks its neighbour's number asks
     * times in a hundred; a swap that neither gains nor loses a bot anything is taken when trust and leaning come to
     * indifferent or more. They started at 2, 60 and 0: one round in four was then over by the second round.
     */
    int startMost = 1, asks = 35, indifferent = 1;
    /** Hidden to the end: each seat's number (X = 0). */
    final int[] num = new int[P];
    /** Public: who sits where. ring[i] is the seat at place i, clockwise; at[s] is seat s's place. */
    final int[] ring = new int[P], at = new int[P];
    /** Public: the number each seat said it has, moved on with the rounds (UNK = it has said none). */
    final int[] claim = new int[P];
    /** Public: how often each seat has swapped, and how many showings there had been when it last did. */
    final int[] moves = new int[P], since = new int[P];
    /** Public, this round: the seat has swapped; the seat has said no to an ask. */
    final boolean[] done = new boolean[P], declined = new boolean[P];
    /** doubt[s][t]: s no longer takes t's word for its number. */
    final boolean[][] doubt = new boolean[P][P];
    /** By promise: the round a 「다음에 자리 바꿔요」 falls due in. */
    final int[] due = new int[Pact.MAX];
    /** Public: every length shown so far, and the last of them. */
    final int[] seen = new int[2 * ROUNDS];
    int nseen, shown;
    int phase, round, first, turnNo, cur, wait, job, botAsks;
    /** The showing being made is the round's second, after the swaps. */
    boolean second;
    /** The ask on the table: who asks whom, how it went, and a bot's answer before it is shown. */
    int oFrom, oTo, oRes;
    boolean oAns;
    /** A bot's turn being thought out: the number drawn for it, and the best seat so far with what it is worth. */
    int pr, pTo, pTop;
    /** The end: how it came (END_), the five found at a showing (place * 2, + 1 if it goes up anticlockwise; -1 none), its third seat, the X, the longest line, and who sits in the line that counts. */
    int end, fiveAt, mid, xSeat, best;
    final boolean[] lined = new boolean[P];
    /** The person's: the seat chosen. */
    int cWhom;
    /** For the checks: how the asks of the round went (by R_), and the swaps. */
    final int[] tally = new int[4];
    int swaps;
    private final int[] bl = new int[P], tmp = new int[P];

    int id() {
        return 76;
    }

    int tags() {
        return tags(PACT, 0, BUNDLE2);
    }

    String name() {
        return "둥근 자리 줄 세우기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int i = 0; i < P; i++) { // the ring, five of it in a line, the third lit
            g.setColor(i == 3 ? Ui.ACCENT : i >= 1 && i <= 5 ? tint() : Ui.LINE);
            g.fillArc(cx + 8 * SIN[i] / 1000 - 2, cy - 8 * COS[i] / 1000 - 2, 5, 5, 0, 360);
        }
    }

    int lvl(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) {
            ring[s] = at[s] = s;
            claim[s] = UNK;
            moves[s] = since[s] = bl[s] = tmp[s] = 0;
            done[s] = declined[s] = lined[s] = false;
            for (int t = 0; t < P; t++) doubt[s][t] = false;
        }
        do { // the numbers, X among them, a seat each: dealt again while a line stands already
            for (int s = 0; s < P; s++) num[s] = s;
            for (int i = P - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = num[i];
                num[i] = num[j];
                num[j] = t;
            }
        } while (longest() > startMost);
        first = rnd.nextInt(P);
        for (int p = 0; p < due.length; p++) due[p] = 0;
        for (int i = 0; i < seen.length; i++) seen[i] = 0;
        for (int i = 0; i < tally.length; i++) tally[i] = 0;
        nseen = shown = turnNo = cur = wait = job = botAsks = end = best = swaps = 0;
        oFrom = oTo = pTo = fiveAt = mid = xSeat = -1;
        pr = pTop = 0;
        oRes = R_NONE;
        oAns = second = false;
        cWhom = 1;
        round = 1;
        startRound();
    }

    // ---- the rules ----
    /** A number a round later: 1 to 8 go up one, the 9 becomes the X, the X becomes 1. */
    static int next(int v) {
        return (v + 1) % (N + 1);
    }

    /** Whether number b comes straight after number a: one more, and 1 after 9. Nothing follows the X or an unknown number, and neither follows anything. */
    static boolean follows(int a, int b) {
        return a >= 1 && b == a % N + 1;
    }

    static int wrap(int i) {
        return (i % P + P) % P;
    }

    /**
     * The line that begins at place i of seating r and goes on in direction d (1 clockwise, -1 the other way), each
     * number (b, by seat) straight after the one before: how many sit in it. 0 if the X sits at i, or if the seat
     * before i belongs to the line too (it begins earlier).
     */
    static int line(int[] r, int[] b, int i, int d) {
        if (b[r[i]] < 1 || follows(b[r[wrap(i - d)]], b[r[i]])) return 0;
        int n = 1;
        while (n < P && follows(b[r[wrap(i + (n - 1) * d)]], b[r[wrap(i + n * d)]])) n++;
        return n;
    }

    static int longest(int[] r, int[] b) {
        int most = 0;
        for (int i = 0; i < P; i++) for (int d = -1; d <= 1; d += 2) most = Math.max(most, line(r, b, i, d));
        return most;
    }

    /** The line of exactly five in seating r: its first place * 2, + 1 if it goes up anticlockwise; -1 if there is none. A line of six or more is not one. */
    static int five(int[] r, int[] b) {
        for (int i = 0; i < P; i++) for (int d = -1; d <= 1; d += 2) if (line(r, b, i, d) == FIVE) return i * 2 + (d < 0 ? 1 : 0);
        return -1;
    }

    /** How many sit in the longest line now. This is all a showing tells. */
    int longest() {
        return longest(ring, num);
    }

    int five() {
        return five(ring, num);
    }

    /** Whether seats a and b may swap now: a seat swaps once a round. */
    boolean may(int a, int b) {
        return a >= 0 && b >= 0 && a != b && !done[a] && !done[b];
    }

    /** A new round's numbers: every one goes up, and what each seat said goes up with it. */
    void rotate() {
        for (int s = 0; s < P; s++) {
            num[s] = next(num[s]);
            if (claim[s] >= 0) claim[s] = next(claim[s]);
        }
    }

    // ---- a round ----
    /** A round begins: a new stretch of talk, and the bots deal among themselves and ask numbers first. */
    private void startRound() {
        for (int s = 0; s < P; s++) done[s] = declined[s] = false;
        for (int p = 0; p < pact.np; p++) if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == SWAP && due[p] < round) pact.state[p] = Pact.OFF;
        botAsks = turnNo = 0;
        second = false;
        pact.phase(TALKS);
        phase = P_TALK;
        job = 0;
        busy = true;
    }

    /** The length is taken, to be shown once the bots have looked at it. */
    private void measure() {
        shown = longest();
        seen[nseen++] = shown;
        phase = P_LOOK;
        job = 0;
        busy = true;
    }

    /** The turn of the next seat round the ring that has not swapped and has someone left to ask; after the last, the second showing. */
    private void enter() {
        for (; turnNo < P; turnNo++) {
            cur = ring[(first + round - 1 + turnNo) % P];
            boolean any = false;
            for (int t = 0; t < P; t++) any |= may(cur, t);
            if (any) break;
        }
        oFrom = oTo = -1;
        oRes = R_NONE;
        if (turnNo == P) {
            second = true;
            measure();
            return;
        }
        if (bot[cur] >= 0) {
            phase = P_THINK;
            job = 0;
            busy = true;
            return;
        }
        phase = P_MINE;
        table.scores = table.all = false; // the person has something to do: a board that is up comes down
        clock(MINE_T);
        sound(Sound.TOGGLE);
    }

    /** Whether the bots may put one more thing into the round's promises: the person's own always fit. */
    private boolean room() {
        return pact.np + TALKS * (ROUNDS - round + 1) < Pact.MAX;
    }

    /** Bot s asks the seat on its clockwise side its number, if that seat has said none: {@link #asks} times in a hundred. */
    private void hear(int s) {
        int r = rnd.nextInt(100), t = ring[(at[s] + 1) % P];
        if (bot[s] < 0 || lvl(s) == EASY || mute[s] || mute[t] || pact.person(t) || claim[t] >= 0 || r >= asks || !room()) return;
        pact.ask(s, t, Pact.offer(TELL, 0, 0));
    }

    /**
     * The bots' jobs, a seat a call. As a round begins: their agreements, then the numbers they ask. Before a showing:
     * what each makes of the length. On a bot's turn: whom it asks (one seat weighed a call), then the answer of the
     * bot it asked.
     */
    boolean think() {
        if (phase == P_TALK) {
            if (job == 0) {
                int was = pact.np;
                if (pact.think()) job = 1;
                botAsks += pact.np - was;
            } else if (job <= P) {
                hear(job++ - 1);
            } else {
                measure();
            }
            return false;
        }
        if (phase == P_LOOK) {
            if (job < P) {
                look(job++);
                return false;
            }
            fiveAt = five();
            phase = P_SHOW;
            wait = SHOW_T;
            sound(Sound.MOVE);
            return true;
        }
        if (phase != P_THINK) return true;
        if (job == 0) { // pick(), a seat a call: a slow phone weighs one swap at a time
            oFrom = cur;
            pr = rnd.nextInt(1000);
            pTo = quick(cur, pr);
            pTop = 0;
            job = pTo == WEIGH ? 1 : P;
            if (pTo == WEIGH) pTo = -1;
            return false;
        }
        if (job < P) {
            int t = (cur + 1 + (pr + job - 1) % (P - 1)) % P, w = rate(cur, t);
            if (w > pTop) {
                pTop = w;
                pTo = t;
            }
            job++;
            return false;
        }
        if (job == P) {
            oTo = pTo;
            if (oTo < 0) {
                conclude(R_PASS);
                return true;
            }
            job++;
            return false;
        }
        oAns = bot[oTo] >= 0 && takes(oTo, oFrom, rnd.nextInt(100));
        phase = P_OFFER;
        wait = OFFER_T;
        return true;
    }

    // ---- the bots: each reads its own number, what was said and what is shown ----
    /** The number seat s takes seat t to have: what t said, unless s has come to doubt t, holds that number itself, or another seat said the same. */
    int bel(int s, int t) {
        if (t == s) return num[s];
        int c = claim[t];
        if (c < 0 || pact.trust[s][t] < 0 || doubt[s][t] || c == num[s]) return UNK;
        for (int u = 0; u < P; u++) if (u != t && u != s && claim[u] == c) return UNK;
        return c;
    }

    /** Into bl: the number seat s takes every seat to have, {@code ahead}: as it will be next round. */
    private void believe(int s, boolean ahead) {
        for (int t = 0; t < P; t++) {
            int v = bel(s, t);
            bl[t] = ahead && v >= 0 ? next(v) : v;
        }
    }

    /**
     * What seating r is worth to seat s with the numbers b: ten for every seat of the line it sits in, a little for
     * standing towards its middle, much for a line of five and more for the third seat of it; a line past five is
     * worth less the longer it is. 어려움 takes AWAY off for a five it is not in.
     */
    int worth(int s, int[] r, int[] b) {
        int i = 0, most = 0;
        while (r[i] != s) i++;
        for (int d = -1; d <= 1; d += 2) {
            int up = 0, down = 0;
            while (up + down < P - 1 && follows(b[r[wrap(i + up * d)]], b[r[wrap(i + (up + 1) * d)]])) up++;
            while (up + down < P - 1 && follows(b[r[wrap(i - (down + 1) * d)]], b[r[wrap(i - down * d)]])) down++;
            int len = up + down + 1;
            most = Math.max(most, len > FIVE ? 10 * (P - len) : 10 * len + 2 * Math.min(up, down) + (len == FIVE ? 100 + (up == down ? 50 : 0) : 0));
        }
        return lvl(s) == HARD && most < 100 && five(r, b) >= 0 ? most - AWAY : most;
    }

    /**
     * What seat x reckons it gains if seats a and b change places. The X reckons with next round's numbers, when it
     * is 1, and an X at 어려움 takes LAST off for a five now. Leaves x's reckoning in bl and the new seating in tmp.
     */
    int delta(int x, int a, int b) {
        boolean isX = num[x] == X;
        int d = 0;
        System.arraycopy(ring, 0, tmp, 0, P);
        tmp[at[a]] = b;
        tmp[at[b]] = a;
        if (isX && lvl(x) == HARD) {
            believe(x, false);
            d = (five(ring, bl) >= 0 ? LAST : 0) - (five(tmp, bl) >= 0 ? LAST : 0);
        }
        believe(x, isX);
        return d + worth(x, tmp, bl) - worth(x, ring, bl);
    }

    /** The standing 「다음에 자리 바꿔요」 between seat s and seat t (t < 0: and anyone) that falls due this round, -1 if none. */
    int bond(int s, int t) {
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != SWAP || due[p] != round) continue;
            if (pact.from[p] == s && (t < 0 || pact.to[p] == t) || pact.to[p] == s && (t < 0 || pact.from[p] == t)) return p;
        }
        return -1;
    }

    /** Whether seat s has agreed to a swap in a round still to come: a seat has one such agreement at a time. */
    boolean pending(int s) {
        for (int p = 0; p < pact.np; p++)
            if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == SWAP && due[p] > round && (pact.from[p] == s || pact.to[p] == s)) return true;
        return false;
    }

    /**
     * Whom bot s asks without weighing anyone, {@code r} from the seed: 쉬움 anyone it may (one turn in four nobody, -1),
     * and a bot that keeps its promise the seat it agreed with. WEIGH = it weighs the seats (rate()).
     */
    int quick(int s, int r) {
        if (lvl(s) == EASY) {
            int n = 0;
            for (int t = 0; t < P; t++) if (may(s, t) && !declined[t]) n++;
            if (n == 0 || r % 4 == 0) return -1;
            int k = r / 4 % n;
            for (int t = 0; t < P; t++) if (may(s, t) && !declined[t] && k-- == 0) return t;
        }
        int p = bond(s, -1);
        return p < 0 || !pact.keeps(p, s) ? WEIGH : pact.from[p] == s ? pact.to[p] : pact.from[p];
    }

    /**
     * What asking seat t to swap is worth to bot s; 0 = it does not ask t. It asks no seat that has swapped or said no
     * this round, none it bears a grudge, and, going back on a promise, not the seat it agreed with. 어려움 leaves
     * out a seat that would lose by the swap as far as s can tell.
     */
    int rate(int s, int t) {
        int p = bond(s, -1);
        if (!may(s, t) || declined[t] || pact.grudge[s][t] || p >= 0 && (pact.from[p] == t || pact.to[p] == t)) return 0;
        int w = delta(s, s, t);
        if (w <= 0 || lvl(s) == HARD && worth(t, tmp, bl) < worth(t, ring, bl)) return 0;
        return 2 * w + pact.trust[s][t];
    }

    /** Whom bot s asks to swap, {@code r} (0 ~ 999) from the seed; -1 = it lets the turn go by. */
    int pick(int s, int r) {
        int to = quick(s, r), top = 0;
        if (to != WEIGH) return to;
        to = -1;
        for (int i = 0; i < P - 1; i++) { // from a seat the seed picks, so that seats worth the same take turns
            int t = (s + 1 + (r + i) % (P - 1)) % P, w = rate(s, t);
            if (w > top) {
                top = w;
                to = t;
            }
        }
        return to;
    }

    /** Whether bot t takes the swap seat f asks for, {@code r} (0 ~ 99) from the seed. */
    boolean takes(int t, int f, int r) {
        int p = bond(t, f);
        if (p >= 0) return pact.keeps(p, t); // its promise is to take this: kept or broken
        if (lvl(t) == EASY) return r < EASY_TAKES;
        if (pact.grudge[t][f]) return false;
        p = bond(t, -1);
        if (p >= 0 && pact.keeps(p, t)) return false; // it is keeping itself for the seat it agreed with
        int d = delta(t, f, t);
        return d > 0 || d == 0 && Pact.TRUST_W * pact.trust[t][f] + pact.leaning(t, f, r) >= indifferent;
    }

    /**
     * What bot s makes of the length just taken. A line it reckons longer than that has a lie in it: 보통 doubts
     * everyone in such a line of its own, 어려움 whoever came last to any such line.
     */
    private void look(int s) {
        if (bot[s] < 0 || lvl(s) == EASY) return;
        boolean hard = lvl(s) == HARD;
        believe(s, false);
        for (int i = 0; i < P; i++) for (int d = -1; d <= 1; d += 2) {
            int n = line(ring, bl, i, d), late = -1;
            if (n <= shown) continue;
            boolean mine = false;
            for (int k = 0; k < n; k++) {
                int t = ring[wrap(i + k * d)];
                if (t == s) mine = true;
                else late = Math.max(late, since[t]);
            }
            if (!hard && !mine) continue;
            for (int k = 0; k < n; k++) {
                int t = ring[wrap(i + k * d)];
                if (t != s && (!hard || since[t] == late)) doubt[s][t] = true;
            }
        }
    }

    /** A number seat s can pass off as its own: from one the seed picks ({@code r}), the first that is not its own and that nobody else has said. */
    int fake(int s, int r) {
        for (int k = 0; k < N; k++) {
            int v = (r + k) % N + 1;
            boolean free = v != num[s];
            for (int u = 0; u < P && free; u++) free = u == s || claim[u] != v;
            if (free) return v;
        }
        return num[s] % N + 1;
    }

    /** Whether another seat has said the number seat s said. */
    boolean twice(int s) {
        for (int u = 0; u < P; u++) if (u != s && claim[s] >= 0 && claim[u] == claim[s]) return true;
        return false;
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to] || phase >= P_OPEN) return 0;
        int n = 0;
        boolean free = round < ROUNDS && !pending(from) && !pending(to);
        if (pact.person(from)) {
            if (claim[to] < 0) out[n++] = Pact.offer(TELL, 0, 0);
            if (free) out[n++] = Pact.offer(SWAP, 0, 0);
            if (claim[0] < 0 && !pact.grudge[to][0]) { // its own number to the table: the truth (the X has none) or one made up
                if (num[0] != X) out[n++] = Pact.offer(CLAIM, num[0], 0);
                out[n++] = Pact.offer(CLAIM, fake(0, 0), 1);
            }
            return n;
        }
        if (pact.person(to) || lvl(from) == EASY || botAsks >= BOT_ROUND || !free || !room()) return 0;
        out[n++] = Pact.offer(SWAP, 0, 0);
        return n;
    }

    /**
     * A number asked: asking is worth something; telling the truth is worth the table's trust, and a lie is worth
     * more to the X. A number the person says is heard out. An agreement to swap is worth keeping while the swap
     * is worth having as the seats stand (delta()).
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        int k = Pact.kind(offer);
        if (k == CLAIM) return keep ? 9 : 0;
        if (k == TELL) return asker ? (keep ? 1 : 0) : num[seat] == X ? (keep ? 0 : 2) : keep ? 1 : 0;
        int w = delta(seat, seat, other);
        if (keep) return w > 0 ? 1 : w == 0 ? 0 : -2;
        return w > 0 ? 0 : 1;
    }

    public void apply(int p) {
        int k = Pact.kind(pact.offer[p]), f = pact.from[p];
        if (k == SWAP) {
            due[p] = round + 1;
            if (round >= ROUNDS) pact.state[p] = Pact.OFF; // there is no next round
            return;
        }
        int teller = k == CLAIM ? f : pact.to[p], n = k == CLAIM ? Pact.a(pact.offer[p]) : pact.told[p];
        if (k == CLAIM) { // a word to the table, not a promise: what the seat answers is 「그렇군요」
            pact.told[p] = 1;
            pact.state[p] = Pact.OFF;
        }
        if (n < 0 || claim[teller] >= 0) return; // a seat says its number once (tell() says the same again)
        claim[teller] = n;
        table.rumour(seat(teller) + ": 나는 " + n + "번이에요");
        for (int s = 0; s < P; s++) { // whoever holds that number knows better
            if (s == teller || num[s] != n) continue;
            if (k == TELL && s == f) pact.check(p, UNK);
            else pact.trust[s][teller] = Math.max(-Pact.TRUST_MAX, pact.trust[s][teller] - 2);
        }
    }

    public String say(int offer, int told) {
        int k = Pact.kind(offer);
        if (k == SWAP) return "다음에 자리 바꿔요";
        if (k == TELL) return told < 0 ? "번호 알려 줘요" : told == X ? "나는 X예요" : "나는 " + told + "번이에요";
        return told < 0 ? "내 번호는 " + Pact.a(offer) + "번이에요 (" + (Pact.b(offer) == 0 ? "참" : "거짓") + ")" : "그렇군요";
    }

    /** What the seat said before, if it has said a number. Else the truth is its number, and a lie one nobody has said; the X has no number to tell and always makes one up. */
    public int tell(int seat, int offer, boolean truth, int r) {
        if (claim[seat] >= 0) return claim[seat];
        return truth && num[seat] != X ? num[seat] : fake(seat, r);
    }

    /** Who asked whom its number is left out: the number said is what gets round (apply()). */
    public void rumour(String text) {
        if (!text.endsWith("물었어요")) table.rumour(text);
    }

    // ---- an ask and what comes of it ----
    private void propose() {
        if (!may(0, cWhom)) return;
        oFrom = 0;
        oTo = cWhom;
        conclude(takes(oTo, 0, rnd.nextInt(100)) ? R_YES : R_NO);
    }

    /**
     * The ask on the table is answered, or the turn was let go by. Only a yes changes the seating. An agreement due
     * this round comes to its end here: the two swapped as agreed; the one asked said no; the one whose turn it was
     * went elsewhere or let it go by; or the one asked took another's swap first.
     */
    void conclude(int res) {
        int f = oFrom, t = oTo;
        time = full = 0;
        if (res == R_YES && !may(f, t)) res = R_NO;
        oRes = res;
        tally[res]++;
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != SWAP || due[p] != round) continue;
            int a = pact.from[p], b = pact.to[p];
            if (a == f && b == t || a == t && b == f) pact.settle(p, res == R_YES || a == f, res == R_YES || b == f);
            else if (a == f || b == f) pact.settle(p, a != f, b != f);
            else if (res == R_YES && (a == t || b == t)) pact.settle(p, a != t, b != t);
        }
        if (res == R_NO) declined[t] = true;
        if (res == R_YES) swap(f, t);
        boolean me = bot[0] < 0 && (f == 0 || t == 0);
        phase = P_DONE;
        wait = res == R_PASS ? PASS_T : me ? DONE_ME_T : DONE_T;
        sound(!me ? Sound.MOVE : res == R_YES ? Sound.GOOD : Sound.BAD);
    }

    /** Seats a and b change places, numbers and all. Everyone sees it; neither swaps again this round. */
    private void swap(int a, int b) {
        int pa = at[a], pb = at[b];
        ring[pa] = b;
        ring[pb] = a;
        at[a] = pb;
        at[b] = pa;
        done[a] = done[b] = true;
        moves[a]++;
        moves[b]++;
        since[a] = since[b] = nseen;
        swaps++;
        table.rumour(who(a) + " " + pact.with(b) + " 바꿨어요");
    }

    /** The round is over: who sits in the line that counts, every number said is held against the number, and the numbers are opened. */
    void finish(int how) {
        end = how;
        fiveAt = how == END_FIVE ? five() : -1;
        best = longest();
        mid = fiveAt < 0 ? -1 : ring[wrap(fiveAt / 2 + 2 * (fiveAt % 2 == 0 ? 1 : -1))];
        for (int s = 0; s < P; s++) {
            lined[s] = false;
            if (num[s] == X) xSeat = s;
        }
        int want = how == END_FIVE ? FIVE : best;
        for (int i = 0; i < P; i++) for (int d = -1; d <= 1; d += 2) {
            if (line(ring, num, i, d) != want) continue;
            for (int k = 0; k < want; k++) lined[ring[wrap(i + k * d)]] = true;
        }
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            int t = pact.to[p];
            if (Pact.kind(pact.offer[p]) == TELL) pact.check(p, claim[t] == num[t] ? pact.told[p] : UNK);
            else pact.state[p] = Pact.OFF;
        }
        pact.ui = Pact.U_NONE;
        table.scores = table.all = false;
        time = full = 0;
        busy = false;
        phase = P_OPEN;
        wait = OPEN_T;
        sound(Sound.BIG);
    }

    /** How many numbers are open: they open round the ring from the place after the X's, the X last. */
    int opened() {
        return phase < P_OPEN ? 0 : Math.min(P, (OPEN_T - wait) / OPEN_EACH + 1);
    }

    boolean isOpen(int s) {
        return (at[s] - at[xSeat] - 1 + P) % P < opened();
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_OPEN) return;
        if (table.scores || table.all) {
            table.key(code);
            return;
        }
        if (code == '*' && !pact.talking()) pact.uSeat = cWhom; // the talk opens on the seat chosen
        if (pact.key(code, act) || table.key(code)) return;
        if (act == LEFT || act == RIGHT) { // round the ring, past the person's own place
            int i = at[cWhom];
            do i = wrap(i + (act == LEFT ? -1 : 1));
            while (ring[i] == 0);
            cWhom = ring[i];
            sound(Sound.MOVE);
        } else if (phase == P_ASKME) {
            if (act == FIRE) conclude(R_YES);
            else if (code == '1') conclude(R_NO);
        } else if (phase == P_MINE) {
            if (code == '1') {
                oFrom = 0;
                oTo = -1;
                conclude(R_PASS);
            } else if (act == FIRE) {
                propose();
            }
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_SHOW) {
            if (--wait > 0) return;
            if (fiveAt >= 0) {
                finish(END_FIVE);
            } else if (!second) {
                turnNo = 0;
                enter();
            } else if (round == ROUNDS) {
                finish(END_ROUNDS);
            } else {
                round++;
                rotate();
                startRound();
            }
        } else if (phase == P_MINE) {
            if (timeUp()) { // out of time: the turn goes by
                oFrom = 0;
                oTo = -1;
                conclude(R_PASS);
            }
        } else if (phase == P_OFFER) {
            if (--wait > 0) return;
            if (bot[oTo] >= 0) {
                conclude(oAns ? R_YES : R_NO);
            } else {
                phase = P_ASKME;
                table.scores = table.all = false;
                clock(ASK_T);
                sound(Sound.TOGGLE);
            }
        } else if (phase == P_ASKME) {
            if (timeUp()) conclude(R_NO); // out of time: turned down
        } else if (phase == P_DONE) {
            if (--wait > 0) return;
            turnNo++;
            enter();
        } else if (phase == P_OPEN) {
            if (--wait <= 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    String round() {
        return round + "/" + ROUNDS;
    }

    // ---- the ranking ----
    /** The X is last. A five: its third seat first, the other four second. Twelve rounds: everyone in the longest line first. Then everyone else, behind all of the line. */
    int place(int seat) {
        if (num[seat] == X) return P;
        if (end == END_FIVE && seat == mid) return 1;
        if (lined[seat]) return end == END_FIVE ? 2 : 1;
        int n = 1;
        for (int s = 0; s < P; s++) if (lined[s]) n++;
        return n;
    }

    String note(int seat) {
        String s = num[seat] == X ? "X" : num[seat] + "번" + (end == END_FIVE && seat == mid ? " 셋째" : lined[seat] ? " 줄" : "");
        return bot[seat] < 0 ? s : s + " " + Pact.TEMPERS[pact.temper[seat]];
    }

    int score() {
        return P + 1 - place(0);
    }

    String scoreText(int v) {
        return (P + 1 - v) + "등";
    }

    // ---- painting ----
    private static int px(int i, int cx) {
        return cx + RX * SIN[i] / 1000;
    }

    private static int py(int i, int cy) {
        return cy - RY * COS[i] / 1000;
    }

    /** A number at a face, its top middle at (x, y): INK on {@code fill}. */
    private static void tag(Graphics g, int x, int y, String s, int fill) {
        int w = s.charAt(0) > 0x7F ? 27 : 21;
        Ui.pill(g, x - w / 2, y, w, 14, fill);
        g.setColor(Ui.INK);
        g.drawString(s, x, y + 1, TC);
    }

    private static String numeral(int v) {
        return v == X ? "X" : "" + v;
    }

    /** The middle of the ring: what is going on, in two lines, and the latest two rumours under them. */
    private void paintMiddle(Graphics g, int cx, int cy, boolean me) {
        String title, s = null;
        int color = Ui.SUB;
        if (phase <= P_SHOW) {
            title = round + "라운드";
            if (phase == P_SHOW && fiveAt >= 0) {
                s = "딱 다섯이 나란히 앉았어요";
                color = GOOD;
            } else if (phase == P_SHOW) {
                s = second ? "긴 줄이 " + seen[nseen - 2] + "명에서 " + shown + "명" : round == 1 ? "긴 줄이 딱 다섯이면 끝나요" : "번호가 모두 하나씩 커졌어요";
                color = Ui.TEXT;
            } else {
                s = round == 1 ? "누가 몇 번일까요" : "번호가 모두 하나씩 커졌어요";
            }
        } else if (phase == P_ASKME && me) {
            title = who(oFrom) + " 바꾸재요";
            s = "5 좋아요  1 싫어요";
            color = Ui.ACCENT;
        } else {
            title = me && cur == 0 ? "내 차례예요" : seat(cur) + " 차례예요";
            if (phase == P_MINE) {
                s = may(0, cWhom) ? pact.with(cWhom) + " 바꿀까요" : who(cWhom) + " 이미 바꿨어요";
                color = may(0, cWhom) ? Ui.TEXT : WARN;
            } else if (phase == P_OFFER || phase == P_ASKME) {
                s = seat(oTo) + "에게 바꾸자고 해요";
            } else if (phase == P_DONE) {
                s = oRes == R_PASS ? "넘겼어요" : oRes == R_YES ? pact.with(oTo) + " 바꿨어요" : me && oTo == 0 ? "내가 싫다고 했어요" : who(oTo) + " 싫대요";
                color = oRes == R_PASS ? Ui.SUB : oRes == R_YES ? GOOD : BAD;
            } else {
                s = "누구와 바꿀지 생각해요";
            }
        }
        g.setColor(Ui.TEXT);
        Arcade.bold(g, title, cx, cy - 22, TC);
        g.setColor(color);
        g.drawString(s, cx, cy - 9, TC);
        for (int i = Math.max(0, table.rumours() - 2), y = cy + 5; i < table.rumours(); i++, y += lineH + 1) {
            g.setColor(i == table.rumours() - 1 ? Ui.TEXT : Ui.SUB);
            g.drawString(table.rumour(i), cx, y, TC);
        }
    }

    private void paintOpen(Graphics g, int cx, int cy) {
        boolean all = opened() == P;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, end == END_FIVE ? "딱 다섯이 이어 앉았어요" : "열두 라운드가 끝났어요", cx, cy - 22, TC);
        if (!all) {
            g.setColor(Ui.SUB);
            g.drawString("번호를 하나씩 열어요", cx, cy - 9, TC);
            return;
        }
        g.setColor(end == END_FIVE ? Ui.ACCENT : GOOD);
        g.drawString(end == END_FIVE ? who(mid) + " 가운데예요" : "가장 긴 줄은 " + best + "명이에요", cx, cy - 9, TC);
        g.setColor(BAD);
        g.drawString(who(xSeat) + " X예요", cx, cy + 4, TC);
        if (OPEN_T - wait >= TEMPER_AT) {
            g.setColor(Ui.SUB);
            g.drawString("성향도 함께 밝혀요", cx, cy + 17, TC);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, open = phase >= P_OPEN, turn = phase >= P_THINK && phase <= P_DONE, asked = turn && phase != P_THINK && phase != P_MINE && oTo >= 0;
        int my = Table.mineTop(bottom), cx = w / 2, cy = top + 110;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "지금 가장 긴 줄 " + shown + "명", cx, top + 1, TC);
        Ui.panel(g, 4, top + 16, w - 8, my - top - 17);
        if (asked) { // a line from the one who asks to the one asked
            g.setColor(oRes == R_NO ? Ui.LINE : Ui.ACCENT);
            g.drawLine(px(at[oFrom], cx), py(at[oFrom], cy), px(at[oTo], cx), py(at[oTo], cy));
        }
        for (int i = 0; i < P; i++) { // the ring: a face a place, whose turn it is raised, a bar at the side of one that has swapped this round
            int s = ring[i], x = px(i, cx), y = py(i, cy);
            if (turn && (s == cur || asked && s == oTo)) Ui.pill(g, x - 14, y - 16, 29, 43, Ui.RAISED);
            face(g, s, x, y, 9);
            if (done[s] && !open) {
                g.setColor(GOOD);
                g.fillRect(x - 14, y - 3, 4, 7);
            }
            if (me && !open && s == cWhom) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 15, y - 17, 31, 45, 2);
            }
        }
        boolean tempers = open && OPEN_T - wait >= TEMPER_AT;
        for (int i = 0; i < P; i++) { // under each face: the number it said, with a question mark; the person's own; at the end the number itself
            int s = ring[i], x = px(i, cx), y = py(i, cy) + 11;
            if (open && isOpen(s)) tag(g, x, y, tempers && bot[s] >= 0 ? Pact.TEMPERS[pact.temper[s]].substring(0, 2) : numeral(num[s]), num[s] == X ? BAD : s == mid ? Ui.ACCENT : lined[s] ? GOOD : Ui.PAPER);
            else if (s == 0 && me) tag(g, x, y, numeral(num[0]), Ui.ACCENT);
            else if (claim[s] >= 0) tag(g, x, y, numeral(claim[s]) + "?", me && claim[s] == num[0] ? BAD : twice(s) ? WARN : Ui.PAPER_DIM);
        }
        if (open) paintOpen(g, cx, cy);
        else paintMiddle(g, cx, cy, me);
        // what is the person's: its number, what it said, what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        tag(g, 20, my + 5, numeral(num[0]), Ui.ACCENT);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, num[0] == X ? "나는 X예요  다음엔 1번" : "내 번호는 " + num[0] + "번이에요", 36, my + 6, TL);
        if (me && !open) {
            g.setColor(Ui.SUB);
            g.drawString("말 " + pact.talks + "번", w - 10, my + 6, TR);
        }
        String info, keys;
        boolean mine = me && phase == P_MINE, ask = me && phase == P_ASKME;
        if (open) {
            info = opened() < P ? "누가 몇 번이었을까요" : num[0] == X ? "X라서 꼴찌예요" : end == END_FIVE && mid == 0 ? "다섯의 가운데라서 1등이에요" : place(0) + "등이에요";
            keys = tempers ? "두 글자는 친구들의 성향이에요" : "빨간 표가 X예요";
        } else if (mine) {
            info = "4 6 누구  5 바꾸자  1 넘기기";
            keys = "* 말 걸기  # 횟수  0 소문";
        } else if (ask) {
            info = "5 좋아요  1 싫어요";
            keys = "* 말 걸기  # 횟수  0 소문";
        } else {
            info = claim[0] < 0 ? "아직 내 번호를 말하지 않았어요" : "모두에게 " + numeral(claim[0]) + (claim[0] == X ? "라고" : "번이라고") + " 말해 뒀어요";
            keys = "4 6 자리  * 말 걸기  # 횟수  0 소문";
        }
        g.setColor(mine || ask ? Ui.ACCENT : Ui.TEXT);
        g.drawString(info, w / 2, my + 23, TC);
        g.setColor(Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        // an answer (a pill) goes to the middle of the ring: there it hides no face
        if (!table.paintOver(g, this, top, bottom, moves, "번")) pact.paint(g, top, pact.ui == Pact.U_SAY ? cy + 37 : bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "열 명이 둥글게 앉아요", "번호는 1 부터 9 와 X 하나", "내 번호는 나만 알아요", "이어진 번호 딱 다섯이", "나란히 앉으면 판이 끝나요", "그 가운데 사람이 1등이에요"},
            {"이어진 줄", "옆으로 번호가 하나씩 커져요", "어느 쪽으로 커져도 돼요", "9 다음은 1 이에요", "X 는 어느 줄에도 못 들어요", "여섯 넘게 이어지면 안 쳐요", "가장 긴 줄의 길이만 보여요"},
            {"자리를 바꿔요", "라운드마다 한 번만 바꿔요", "4 6 으로 친구를 고르고", "5 로 바꾸자고 해요", "친구가 좋다고 해야 바뀌어요", "1 은 넘기기와 싫어요예요", "다 바꾸면 길이가 다시 떠요"},
            {"번호가 돌아요", "새 라운드마다 하나씩 커져요", "9 는 X 가 되고", "X 는 1 이 돼요", "들은 번호도 따라 커져요", "판이 끝날 때 X 인 사람이", "꼴찌예요"},
            {"말 걸기", "* 로 번호를 물어봐요", "대답은 모두가 함께 들어요", "거짓말일 수도 있어서", "들은 번호에는 물음표가 붙어요", "둘이 같은 번호를 말하면", "한 사람은 거짓말이에요"},
            {"키와 시간", "내 차례는 10초, 대답은 5초", "시간이 다 되면 넘어가요", "# 은 바꾼 횟수, 0 은 소문", "열두 라운드까지 안 끝나면", "가장 긴 줄에 앉은 사람이", "1등이에요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        for (int k = 0; k < FIVE; k++) tag(g, cx - 48 + k * 24, y, "" + (k + 3), k == 2 ? Ui.ACCENT : GOOD);
        return 18;
    }
}
