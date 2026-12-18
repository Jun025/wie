/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 꽝 카드 돌리기 (G71), the person and nine bots. Ten cards that look alike from the back, one to a seat: five
 * 보통, four 높은 and one 꽝. Eight times round the table, the seat whose turn it is may ask one other seat to
 * swap cards, and that seat takes it or says no. Two seats swap with each other once in a round. Whoever swaps
 * sees the card it gets, and nobody else sees anything but that the two swapped.
 *
 * Points go to the one who gave (POINTS): a 높은 for a 보통 is 1, the 꽝 for a 보통 is 2, and every other swap is
 * nothing to either side. When the round is over, whoever handed the 꽝 on last gets 3 more. Whoever holds the 꽝
 * then is last; the others stand by their points, level seats sharing a place.
 *
 * It sits on the shared table of many (Table.java) and uses promises (Pact.java). The swap is the turn's own
 * deed, not a promise (up to eighty asks a round). What is promised is a word and an agreement:
 *   「무슨 카드예요」 the seat says what it holds: the truth if it keeps its word, something else if not. The word
 *     is held against the card it hands over when the two swap (Pact.check: trust up one, or down two), and
 *     falls away when the seat swaps with anyone else first, since the card it spoke of is gone.
 *   「다음에 나랑 바꿔요」 the one who asks is to come to that seat on its next turn, and that seat is to take the
 *     swap. Going elsewhere, letting the turn go by or saying no breaks it. A seat has one of these at a time.
 * Trust, a grudge and the temperament weigh in whether a swap is taken (takes()).
 *
 * What is hidden: every card and every seat's points (a point would give the card away). What is public: who
 * swapped with whom, how often, and who said no. A bot reads its own card, what it has come to know and the
 * public record, nothing else (../../test/DudCardPassCheck hands the other cards round behind a bot's back):
 *   know[s][t]  the card s knows t to hold. The two of a swap know what they handed each other, and from then on
 *               the card is followed through the swaps everyone sees: when two seats swap, what s knew of the
 *               one it now knows of the other. 어려움 follows every card so; 보통 follows the 꽝 and loses
 *               track of any other card once it moves on.
 *   said[s][t]  what t told s it holds, until t swaps again.
 *   odds(s, t)  in a thousand, how likely s reckons it that t holds the 꽝: all of it on the seat it knows to,
 *               else shared evenly among the seats it knows nothing of.
 * 쉬움 asks anyone it may and takes one ask in two. 보통 and 어려움 reckon what a swap is worth to them (worth()):
 * a 높은 wants a 보통, a 보통 wants a 높은 to hand on, the 꽝 wants out, and nobody takes a card from the seat it
 * knows to hold the 꽝. The nearer the end, the more the chance of the 꽝 weighs, and on the last lap they swap
 * with nobody who may hold it. A bot does not ask a seat again that has said no to it until that seat has
 * swapped, and a bot that has a seat's promise to take its swap goes to that seat.
 *
 * Decided here, where the plan's G71 section is silent or the table of ten made it so: ten seats and ten cards
 * (the plan's thirteen do not fit a table); only a swap done counts as «once» (a «no» does not); one ask a turn;
 * 1 lets the turn go by; the three kinds of card that the plan gives no points for stay at nothing; points are
 * shown at the end only, so the board on 9 is how often each seat has swapped (# is «no» here, so the board is
 * on 9); bots put no promise to the person (one question at a time, and the round must end by its clocks); the
 * person may put a question mark on any seat with 3, which is the person's note and nothing else. A turn is
 * twenty seconds, an answer seven.
 */

import javax.microedition.lcdui.Graphics;

final class DudCardPass extends Game implements Pact.Host {
    static final int P = 10, LAPS = 8, TURNS = LAPS * P;
    static final int UNK = -1, PLAIN = 0, HIGH = 1, DUD = 2;
    /** How many cards there are of each kind. */
    static final int[] COUNT = {5, 4, 1};
    static final String[] NAME = {"보통", "높은", "꽝"}, OBJ = {"보통을", "높은 것을", "꽝을"}, CLAIM = {"보통이래요", "높은 것이래요", "꽝이래요"};
    private static final int[] TINT = {Ui.PAPER, Ui.WARN, Ui.BAD};
    /** POINTS[gave][got]: what the one who gave gets. Only a 높은 or the 꽝 given for a 보통 is worth anything. */
    static final int[][] POINTS = {{0, 0, 0}, {1, 0, 0}, {2, 0, 0}};
    /** What whoever handed the 꽝 on last gets when the round is over. */
    static final int LAST = 3;
    static final int P_LAP = 0, P_THINK = 1, P_MINE = 2, P_OFFER = 3, P_ASKME = 4, P_SHOW = 5, P_OPEN = 6, P_END = 7;
    /** How an ask went: not yet, taken, turned down, the turn was let go by. */
    static final int R_NONE = 0, R_YES = 1, R_NO = 2, R_PASS = 3;
    static final int MINE_T = 200, ASK_T = 70, OFFER_T = 5, SHOW_T = 7, SHOW_ME_T = 20, PASS_T = 4, OPEN_EACH = 7, OPEN_T = 100, TALKS = 2;
    /** Bots make this many promises a lap at the most, so that the person's own always fit: (BOT_LAP + TALKS) * LAPS = Pact.MAX. */
    static final int BOT_LAP = Pact.MAX / LAPS - TALKS;
    /** A swap is taken at TAKE and asked for at ASK (worth(), in tenths of a point); a step of trust or leaning is STEP; 쉬움 takes EASY_TAKES in a hundred. */
    static final int TAKE = 4, ASK = 2, STEP = 3, EASY_TAKES = 50, NEVER = -100;
    /** What holding the 꽝 is reckoned to cost, in tenths of a point, by the laps still to come. */
    static final int[] RISK = {150, 50, 25, 15, 10, 10, 10, 10};
    static final int TELL = Pact.TELL, SWAP = Pact.SWAP;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat asks nothing and is asked nothing, and makes and takes no promise. Never reset. */
    final boolean[] mute = new boolean[P];
    /** Hidden to the end: the card each seat holds, and its points. */
    final int[] card = new int[P], score = new int[P];
    /** Public: how often each seat has swapped. */
    final int[] pub = new int[P];
    /** Public: the two have swapped (met), and t has said no to s since t last swapped (sour[s][t]). */
    final boolean[][] met = new boolean[P][P], sour = new boolean[P][P];
    /** What a seat has come to know: the card t holds (know[s][t]) and what t told s it holds (said[s][t]). */
    final int[][] know = new int[P][P], said = new int[P][P];
    /** The person's own swaps, by the other seat: what it gave and what it got (UNK = they have not swapped), and whether that seat's word to the person was found out. */
    final int[] iGave = new int[P], iGot = new int[P];
    final boolean[] lied = new boolean[P];
    /** The ask on the table: who asks whom, how it went, and a bot's answer before it is shown. */
    int oFrom, oTo, oRes;
    boolean oAns;
    int phase, turnNo, first, cur, wait, job, botAsks;
    /** Who handed the 꽝 on last (-1 = nobody yet), how often it has changed hands, and who holds it once the cards are opened. */
    int lastGiver, passes, holder;
    /** The person's: the seat chosen, and the seats it has put a question mark on (a bit a seat). */
    int cWhom, marks;
    /** For the checks: how the asks of the round went (by R_), the swaps, and the turns on which a seat had nobody left to swap with. */
    final int[] tally = new int[4];
    int swaps, stuck;
    private final int[] buf = new int[Pact.LINES];

    int id() {
        return 71;
    }

    int tags() {
        return tags(ROLE, 0, BUNDLE2);
    }

    String name() {
        return "꽝 카드 돌리기";
    }

    int seats() {
        return P;
    }

    /** A card face up, 30 x 16: its name on its colour. */
    static void tile(Graphics g, int x, int y, int k) {
        Ui.pill(g, x, y, 30, 16, TINT[k]);
        g.setColor(Ui.INK);
        g.drawString(NAME[k], x + 15, y + 2, TC);
    }

    void icon(Graphics g, int cx, int cy) {
        Pieces.back(g, cx - 13, cy - 8, 8, 14, ROLE);
        Pieces.back(g, cx + 5, cy - 8, 8, 14, ROLE);
        g.setColor(Ui.BAD);
        g.fillRoundRect(cx - 4, cy - 5, 8, 14, 3, 3);
        g.setColor(Ui.INK);
        g.fillRect(cx - 1, cy - 2, 2, 5);
        g.fillRect(cx - 1, cy + 5, 2, 2);
    }

    int lvl(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    void begin() {
        table.clear();
        pact.begin();
        int[] deck = new int[P];
        int n = 0;
        for (int k = 0; k < COUNT.length; k++) for (int i = 0; i < COUNT[k]; i++) deck[n++] = k;
        for (int i = P - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
        }
        for (int s = 0; s < P; s++) {
            card[s] = deck[s];
            score[s] = pub[s] = 0;
            iGave[s] = iGot[s] = UNK;
            lied[s] = false;
            for (int t = 0; t < P; t++) {
                met[s][t] = sour[s][t] = false;
                know[s][t] = said[s][t] = UNK;
            }
        }
        first = rnd.nextInt(1000) % P;
        oFrom = oTo = lastGiver = holder = -1;
        oRes = R_NONE;
        oAns = false;
        turnNo = wait = job = botAsks = passes = marks = swaps = stuck = 0;
        cWhom = 1;
        for (int i = 0; i < tally.length; i++) tally[i] = 0;
        cur = first;
        startLap();
    }

    // ---- the rules ----
    /** Whether seats a and b may swap: two seats swap with each other once in a round. */
    boolean may(int a, int b) {
        return a >= 0 && b >= 0 && a != b && !met[a][b];
    }

    /** Whole laps still to come after the one being played. */
    int lapsLeft() {
        return LAPS - 1 - Math.min(turnNo, TURNS - 1) / P;
    }

    /** A new time round the table: a new stretch of talk, and the bots make their promises first. */
    private void startLap() {
        botAsks = 0;
        pact.phase(TALKS);
        table.lit(-1);
        phase = P_LAP;
        busy = true;
    }

    /** The turn of seat (first + turnNo): a bot's is a job, the person's is on the clock. */
    private void enter() {
        cur = (first + turnNo) % P;
        table.lit(cur);
        oRes = R_NONE;
        oFrom = oTo = -1;
        boolean any = false;
        for (int t = 0; t < P; t++) any |= may(cur, t);
        if (!any) stuck++;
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

    /** The bots' jobs: as a lap begins their promises; on a bot's turn whom it asks, then the answer of the bot it asked. */
    boolean think() {
        if (phase == P_LAP) {
            int was = pact.np;
            boolean done = pact.think();
            botAsks += pact.np - was;
            if (!done) return false;
            enter();
            return phase != P_THINK;
        }
        if (phase != P_THINK) return true;
        if (job == 0) {
            oFrom = cur;
            oTo = pick(cur, rnd.nextInt(1000));
            if (oTo < 0) {
                conclude(R_PASS);
                return true;
            }
            job = 1;
            return false;
        }
        oAns = false;
        if (bot[oTo] >= 0) {
            if (offers(oTo, oFrom, buf) > 0) { // it knows nothing of the seat that asks: it asks what that seat holds first
                pact.ask(oTo, oFrom, buf[0]);
                botAsks++;
            }
            oAns = takes(oTo, oFrom, rnd.nextInt(100));
        }
        phase = P_OFFER;
        wait = OFFER_T;
        return true;
    }

    // ---- the bots: each reads its own card, what it has come to know and the public record ----
    /** In a thousand: how likely seat x reckons it that seat t holds the 꽝. All of it on the seat it knows to, else shared among the seats it knows nothing of. */
    int odds(int x, int t) {
        if (card[x] == DUD) return 0;
        int blank = 0;
        for (int u = 0; u < P; u++) {
            if (u == x) continue;
            if (know[x][u] == DUD) return u == t ? 1000 : 0;
            if (know[x][u] == UNK) blank++;
        }
        return know[x][t] != UNK || blank == 0 ? 0 : 1000 / blank;
    }

    /**
     * What a swap with seat o is worth to seat x, in tenths of a point, as x reckons it: from its own card, what it
     * knows o to hold or else what o told it (unless it has come to doubt o), and how likely o is to hold the 꽝.
     */
    int worth(int x, int o) {
        int mine = card[x], k = know[x][o], b = k != UNK ? k : pact.trust[x][o] < 0 ? UNK : said[x][o], left = lapsLeft();
        if (b == DUD) return NEVER; // it knows where the 꽝 is, or was told so
        if (mine == DUD) return b == PLAIN ? 30 : b == HIGH ? 12 : 20; // out with it: two points off a 보통
        int odds = k != UNK ? 0 : odds(x, o);
        if (odds > 0 && left == 0) return NEVER; // the end is near: nobody who may hold it
        int v = mine == HIGH ? (b == PLAIN ? 10 : b == HIGH ? -5 : 4) : left == 0 ? -5 : b == HIGH ? 8 : b == PLAIN ? -5 : 3;
        return v - odds * RISK[left] / 1000;
    }

    /** The standing 「다음에 나랑 바꿔요」 that seat f asked of seat t (t < 0: of anyone), -1 if none. */
    int bond(int f, int t) {
        for (int p = 0; p < pact.np; p++)
            if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == SWAP && pact.from[p] == f && (t < 0 || pact.to[p] == t)) return p;
        return -1;
    }

    /** Whom bot s asks to swap, {@code r} (0 ~ 999) from the seed; -1 = it lets the turn go by. It does not ask a seat that has said no to it since that seat last swapped. */
    int pick(int s, int r) {
        if (lvl(s) == EASY) { // anyone it may, one turn in four nobody
            int n = 0;
            for (int t = 0; t < P; t++) if (may(s, t) && !sour[s][t]) n++;
            if (n == 0 || r % 4 == 0) return -1;
            int k = r / 4 % n;
            for (int t = 0; t < P; t++) if (may(s, t) && !sour[s][t] && k-- == 0) return t;
        }
        int p = bond(s, -1), skip = -1, to = -1, best = ASK - 1;
        if (p >= 0) {
            if (pact.keeps(p, s)) return pact.to[p]; // its promise: the seat that said it would take the swap
            skip = pact.to[p]; // going back on it: anyone but that seat
        }
        for (int i = 0; i < P - 1; i++) { // from a seat the seed picks, so that seats worth the same take turns
            int t = (s + 1 + (r + i) % (P - 1)) % P;
            if (!may(s, t) || sour[s][t] || t == skip || pact.grudge[s][t]) continue;
            int w = worth(s, t) + Pact.TRUST_W * pact.trust[s][t];
            if (w > best) {
                best = w;
                to = t;
            }
        }
        return to;
    }

    /** Whether bot t takes the swap seat f asks for, {@code r} (0 ~ 99) from the seed. */
    boolean takes(int t, int f, int r) {
        int p = bond(f, t);
        if (p >= 0) return pact.keeps(p, t); // its promise is to take this: kept or broken
        if (lvl(t) == EASY) return r < EASY_TAKES;
        if (card[t] == DUD) return true;
        if (pact.grudge[t][f]) return false;
        return worth(t, f) + STEP * (Pact.TRUST_W * pact.trust[t][f] + pact.leaning(t, f, r)) >= TAKE;
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to] || phase >= P_OPEN) return 0;
        int n = 0;
        if (pact.person(from)) { // on its own turn; and the seat that asks it to swap may be asked what it holds
            if (phase != P_MINE && !(phase == P_ASKME && to == oFrom)) return 0;
            if (said[from][to] == UNK) out[n++] = Pact.offer(TELL, 0, 0);
            if (phase == P_MINE && may(from, to) && bond(from, -1) < 0) out[n++] = Pact.offer(SWAP, 0, 0);
            return n;
        }
        if (pact.person(to) || lvl(from) == EASY || botAsks >= BOT_LAP) return 0;
        if (phase == P_LAP && may(from, to) && bond(from, -1) < 0 && bond(to, from) < 0) out[n++] = Pact.offer(SWAP, 0, 0);
        if (phase == P_THINK && from == oTo && to == oFrom && know[from][to] == UNK && said[from][to] == UNK) out[n++] = Pact.offer(TELL, 0, 0);
        return n;
    }

    /**
     * A word: asking is worth something; telling the truth is worth the other's trust while laps remain, and a lie is
     * worth more to whoever holds the 꽝. An agreement to swap: worth keeping while the swap is worth having (worth()),
     * and not worth making with a seat known to hold the 꽝.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (Pact.kind(offer) == TELL) {
            if (asker) return keep ? 1 : 0;
            return keep ? (lapsLeft() > 0 ? 1 : 0) : card[seat] == DUD ? 2 : 0;
        }
        int w = worth(seat, other);
        if (keep) return w >= ASK ? 1 : w <= NEVER ? -9 : -1;
        return w >= ASK ? 0 : 1;
    }

    public void apply(int p) {
        if (Pact.kind(pact.offer[p]) != TELL || pact.told[p] < 0) return;
        said[pact.from[p]][pact.to[p]] = pact.told[p];
        if (pact.person(pact.from[p])) lied[pact.to[p]] = false;
    }

    public String say(int offer, int told) {
        if (Pact.kind(offer) == SWAP) return "다음에 나랑 바꿔요";
        return told < 0 ? "무슨 카드예요" : told == PLAIN ? "내 카드는 보통이에요" : told == HIGH ? "내 카드는 높은 거예요" : "내 카드는 꽝이에요";
    }

    /** The truth is the card the seat holds. A lie is the other of 보통 and 높은; the 꽝 passes for either, as the seed has it. */
    public int tell(int seat, int offer, boolean truth, int r) {
        int c = card[seat];
        return truth ? c : c == PLAIN ? HIGH : c == HIGH ? PLAIN : r % 2;
    }

    /** What is kept of the round is who swapped with whom (swap()); who asked whom what does not go into it. */
    public void rumour(String text) {}

    // ---- an ask and what comes of it ----
    private void propose() {
        if (!may(0, cWhom)) return;
        oFrom = 0;
        oTo = cWhom;
        conclude(takes(oTo, 0, rnd.nextInt(100)) ? R_YES : R_NO);
    }

    /**
     * The ask on the table is answered, or the turn was let go by. A 「다음에 나랑 바꿔요」 of the seat whose turn it was
     * comes due: gone elsewhere, it broke it; turned down by the seat that promised, that seat did.
     */
    void conclude(int res) {
        int f = oFrom, t = oTo;
        if (pact.talking()) pact.ui = Pact.U_NONE; // the turn is over: the talk goes with it
        time = full = 0;
        if (res == R_YES && !may(f, t)) res = R_NO;
        oRes = res;
        tally[res]++;
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != SWAP || pact.from[p] != f) continue;
            if (pact.to[p] != t) pact.settle(p, false, true);
            else if (res != R_YES) pact.settle(p, true, false);
        }
        if (res == R_NO) sour[f][t] = true;
        if (res == R_YES) swap(f, t);
        boolean me = bot[0] < 0 && (f == 0 || t == 0);
        phase = P_SHOW;
        wait = res == R_PASS ? PASS_T : me ? SHOW_ME_T : SHOW_T;
        table.lit(cur);
        sound(!me ? Sound.MOVE : res == R_YES ? Sound.GOOD : Sound.BAD);
    }

    /**
     * Seats a and b swap cards. Each sees what it gets, so each knows what the other now holds; everyone else knows
     * only that the two cards changed places. The points go to the one who gave (POINTS).
     */
    private void swap(int a, int b) {
        int ca = card[a], cb = card[b];
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            int f = pact.from[p], t = pact.to[p];
            if (Pact.kind(pact.offer[p]) == SWAP) {
                if (f == a && t == b || f == b && t == a) pact.settle(p, true, true); // they have swapped: done as agreed
            } else if (pact.told[p] >= 0 && (t == a || t == b)) {
                if (f != (t == a ? b : a)) {
                    pact.state[p] = Pact.OFF; // a word about a card that is gone
                    continue;
                }
                pact.check(p, t == a ? ca : cb); // the word is held against the card handed over
                if (pact.state[p] == Pact.BROKEN && pact.person(f)) lied[t] = true;
            }
        }
        for (int x = 0; x < P; x++) {
            said[x][a] = said[x][b] = UNK;
            sour[x][a] = sour[x][b] = false; // a «no» was about the card the seat held then
            if (x == a || x == b) continue;
            int ka = know[x][a], kb = know[x][b]; // what x knew of the one it now knows of the other
            boolean follows = lvl(x) == HARD || ka == DUD || kb == DUD; // 보통 keeps track of the 꽝 only
            know[x][a] = follows ? kb : UNK;
            know[x][b] = follows ? ka : UNK;
        }
        know[a][b] = ca;
        know[b][a] = cb;
        score[a] += POINTS[ca][cb];
        score[b] += POINTS[cb][ca];
        if (ca == DUD || cb == DUD) {
            lastGiver = ca == DUD ? a : b;
            passes++;
        }
        card[a] = cb;
        card[b] = ca;
        met[a][b] = met[b][a] = true;
        pub[a]++;
        pub[b]++;
        swaps++;
        if (a == 0 || b == 0) {
            int o = a + b;
            iGave[o] = a == 0 ? ca : cb;
            iGot[o] = a == 0 ? cb : ca;
        }
        table.say(a, seat(b) + pub[a]);
        table.say(b, seat(a) + pub[b]);
        table.rumour(who(a) + " " + pact.with(b) + " 바꿨어요");
    }

    /** The round is over: whoever handed the 꽝 on last gets its points, every word still standing is held against the cards, and the cards are opened one seat at a time, the 꽝 last. */
    void reveal() {
        if (lastGiver >= 0) score[lastGiver] += LAST;
        for (int s = 0; s < P; s++) {
            if (card[s] == DUD) holder = s;
            table.say(s, null);
        }
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || pact.told[p] < 0) continue;
            pact.check(p, card[pact.to[p]]);
            if (pact.state[p] == Pact.BROKEN && pact.person(pact.from[p])) lied[pact.to[p]] = true;
        }
        pact.ui = Pact.U_NONE;
        table.scores = table.all = false;
        time = full = 0;
        phase = P_OPEN;
        wait = OPEN_T;
        showOpened();
        sound(Sound.BIG);
    }

    /** How many seats' cards are open. */
    int opened() {
        return phase < P_OPEN ? 0 : Math.min(P, (OPEN_T - wait) / OPEN_EACH + 1);
    }

    /** Whether seat s's card is open: they open in seat order from the seat after the one that holds the 꽝. */
    boolean isOpen(int s) {
        return (s - holder - 1 + P) % P < opened();
    }

    private void showOpened() {
        for (int s = 0; s < P; s++) if (isOpen(s)) table.say(s, score[s] + "점");
        table.lit((holder + opened()) % P);
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_OPEN) return;
        if (table.scores) { // the board of swaps is on 9 here: # says no to a swap. Up, either shuts it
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
        } else if (code == '3') {
            marks ^= 1 << cWhom;
        } else if (act == LEFT || act == RIGHT) {
            cWhom = (cWhom - 1 + (act == LEFT ? P - 2 : 1)) % (P - 1) + 1;
            sound(Sound.MOVE);
        } else if (phase == P_ASKME) {
            if (act == FIRE) conclude(R_YES);
            else if (code == '#') conclude(R_NO);
        } else if (phase == P_MINE) {
            if (code == '1') {
                oFrom = 0;
                conclude(R_PASS);
            } else if (act == FIRE) {
                propose();
            }
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_MINE) {
            if (timeUp()) { // out of time: the turn goes by
                oFrom = 0;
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
        } else if (phase == P_SHOW) {
            if (--wait > 0) return;
            if (++turnNo == TURNS) reveal();
            else if (turnNo % P == 0) startLap();
            else enter();
        } else if (phase == P_OPEN) {
            wait--;
            showOpened();
            if (wait <= 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    String round() {
        return Math.min(turnNo / P + 1, LAPS) + "/" + LAPS;
    }

    // ---- the ranking ----
    /** Whoever holds the 꽝 is last. The others stand by their points, level seats sharing a place. */
    int place(int seat) {
        if (card[seat] == DUD) return P;
        int p = 1;
        for (int s = 0; s < P; s++) if (card[s] != DUD && score[s] > score[seat]) p++;
        return p;
    }

    String note(int seat) {
        String s = score[seat] + "점" + (card[seat] == DUD ? " 꽝" : "");
        return bot[seat] < 0 ? s : s + " " + Pact.TEMPERS[pact.temper[seat]];
    }

    /** The person's points; nothing for ending with the 꽝 in hand. */
    int score() {
        return card[0] == DUD ? 0 : score[0];
    }

    String scoreText(int v) {
        return v + "점";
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

    private void seatIn(Graphics g, int x, int y, int s) {
        face(g, s, x + 33, y + 23, 7);
        g.setColor(Ui.TEXT);
        g.drawString(seat(s), x + 33, y + 32, TC);
    }

    /** What the person has to go by about seat t, as lines from y down ({@code most} at the most). Returns how many. */
    private int about(Graphics g, int t, int w, int y, int most) {
        int n = 0;
        if (said[0][t] != UNK) {
            g.setColor(Ui.TEXT);
            g.drawString(seat(t) + ": " + CLAIM[said[0][t]], w / 2, y + n++ * (lineH + 1), TC);
        }
        if (iGot[t] != UNK) {
            g.setColor(Ui.TEXT);
            g.drawString(seat(t) + ": " + OBJ[iGave[t]] + " 주고 " + OBJ[iGot[t]] + " 받았어요", w / 2, y + n++ * (lineH + 1), TC);
        }
        if (n < most && lied[t]) {
            g.setColor(BAD);
            g.drawString("바꾸기 전에 한 말은 거짓말이었어요", w / 2, y + n++ * (lineH + 1), TC);
        }
        if (n < most && bond(0, t) >= 0) {
            g.setColor(GOOD);
            g.drawString("다음에 바꾸기로 약속했어요", w / 2, y + n++ * (lineH + 1), TC);
        }
        if (n < most && sour[0][t] && iGot[t] == UNK) {
            g.setColor(Ui.SUB);
            g.drawString("지난번에는 싫다고 했어요", w / 2, y + n++ * (lineH + 1), TC);
        }
        return n;
    }

    private void paintTurn(Graphics g, int by, int w, boolean me, boolean mine, boolean asked) {
        boolean shown = oRes != R_PASS && oFrom >= 0 && oTo >= 0 && (phase == P_OFFER || phase == P_SHOW || asked);
        int py = by + 18, x1 = 14, x2 = 87, x3 = 160;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, asked ? who(oFrom) + " 바꾸재요" : phase == P_LAP ? "새 바퀴예요" : me && cur == 0 ? "내 차례예요" : seat(cur) + " 차례예요", w / 2, by, TC);
        Ui.panel(g, 8, by + 15, w - 16, 52);
        String s = null;
        int color = Ui.SUB;
        if (mine || shown && me && (oFrom == 0 || oTo == 0)) { // the person's own dealing: its card is named, and what it got once they have swapped
            int o = mine ? cWhom : oFrom + oTo;
            boolean done = !mine && oRes == R_YES;
            box(g, x1, py, done ? "준 카드" : "내 카드", false);
            tile(g, x1 + 18, py + 20, done ? iGave[o] : card[0]);
            box(g, x2, py, mine || oFrom == 0 ? "누구" : "누가", mine && !pact.talking());
            seatIn(g, x2, py, o);
            box(g, x3, py, done ? "받은 카드" : "받을 카드", false);
            if (done) tile(g, x3 + 18, py + 20, iGot[o]);
            else if (may(0, o)) Pieces.back(g, x3 + 26, py + 17, 14, 22, ROLE);
            if (mine && !may(0, o)) {
                s = pact.with(o) + "는 이미 바꿨어요";
                color = WARN;
            } else if (done) {
                s = OBJ[iGot[o]] + " 받았어요";
                color = iGot[o] == DUD ? BAD : GOOD;
            }
        } else if (shown) { // between two others: who and whom, the cards face down
            box(g, x1, py, "청한 쪽", false);
            seatIn(g, x1, py, oFrom);
            box(g, x2, py, "한 장씩", false);
            Pieces.back(g, x2 + 16, py + 17, 14, 22, ROLE);
            Pieces.back(g, x2 + 36, py + 17, 14, 22, ROLE);
            box(g, x3, py, "받는 쪽", false);
            seatIn(g, x3, py, oTo);
        } else {
            g.setColor(Ui.SUB);
            g.drawString(phase == P_SHOW ? "차례를 넘겼어요" : "누구와 바꿀지 생각하고 있어요", w / 2, by + 35, TC);
        }
        if (asked) {
            Ui.button(g, w / 2 - 94, by + 71, 88, lineH, "5 좋아요", true);
            Ui.button(g, w / 2 + 6, by + 71, 88, lineH, "# 싫어요", false);
            about(g, oFrom, w, by + 98, 2);
            return;
        }
        if (shown && phase == P_OFFER) {
            s = "바꾸자고 해요";
        } else if (shown && s == null) {
            s = oRes == R_YES ? "바꿨어요" : me && oTo == 0 ? "싫다고 했어요" : "싫대요";
            color = oRes == R_YES ? GOOD : BAD;
        }
        if (s != null) {
            g.setColor(color);
            g.drawString(s, w / 2, by + 70, TC);
        }
        if (!mine || about(g, cWhom, w, by + 84, 3) == 0) table.paintRumours(g, by + 84, lineH);
    }

    private void paintOpen(Graphics g, int by, int w) {
        int n = opened();
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "카드를 밝혀요", w / 2, by, TC);
        for (int s = 0; s < P; s++) { // two columns of five: the seat, what it is like, the card it held
            int x = 6 + s / 5 * 116, y = by + 16 + s % 5 * 15;
            Ui.pill(g, x, y, 112, 14, s == 0 ? Ui.RAISED : Ui.CARD);
            if (!isOpen(s)) continue;
            face(g, s, x + 9, y + 7, 6);
            g.setColor(Ui.TEXT);
            g.drawString(seat(s), x + 18, y + 1, TL);
            if (bot[s] >= 0) {
                g.setColor(Ui.SUB);
                g.drawString(Pact.TEMPERS[pact.temper[s]], x + 53, y + 1, TL);
            }
            g.setColor(card[s] == DUD ? BAD : card[s] == HIGH ? WARN : Ui.TEXT);
            g.drawString(NAME[card[s]], x + 109, y + 1, TR);
        }
        if (n < P) {
            g.setColor(Ui.SUB);
            g.drawString("꽝은 누가 들었을까요", w / 2, by + 94, TC);
            return;
        }
        g.setColor(BAD);
        g.drawString(who(holder) + " 꽝을 들고 끝났어요", w / 2, by + 94, TC);
        g.setColor(lastGiver < 0 ? Ui.SUB : GOOD);
        g.drawString(lastGiver < 0 ? "꽝은 한 번도 안 넘어갔어요" : who(lastGiver) + " 마지막에 넘겨서 " + LAST + "점 받아요", w / 2, by + 107, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && phase == P_MINE, asked = me && phase == P_ASKME, open = phase >= P_OPEN;
        table.paint(g, top);
        for (int s = 0; s < P; s++) { // every seat's card at its face's shoulder, face down until it is opened; and the person's question marks
            int[] c = table.cell(s, top);
            if (open && isOpen(s)) {
                Ui.pill(g, c[0] + 2, c[1] + 4, 13, 14, TINT[card[s]]);
                g.setColor(Ui.INK);
                g.drawString(NAME[card[s]].substring(0, 1), c[0] + 8, c[1] + 5, TC);
            } else {
                Pieces.back(g, c[0] + 4, c[1] + 5, 9, 13, ROLE);
            }
            if ((marks >> s & 1) != 0) {
                Ui.pill(g, c[0] + c[2] - 14, c[1] + 4, 11, 14, Ui.ACCENT);
                g.setColor(Ui.INK);
                g.drawString("?", c[0] + c[2] - 8, c[1] + 5, TC);
            }
            if (me && !open && s == cWhom) {
                g.setColor(Ui.ACCENT);
                frame(g, c[0], c[1], c[2], c[3], 2);
            }
        }
        int by = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        if (open) paintOpen(g, by, w);
        else paintTurn(g, by, w, me, mine, asked);
        // what is the person's: its card, its points, what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        tile(g, 9, my + 4, card[0]);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 점수 " + score[0] + "점", 46, my + 6, TL);
        if (me && !open) {
            g.setColor(Ui.SUB);
            g.drawString("말 " + pact.talks + "번", w - 10, my + 6, TR);
        }
        String info, keys;
        if (open) {
            boolean all = opened() == P;
            info = all ? (card[0] == DUD ? "꽝을 들고 끝나서 꼴찌예요" : place(0) + "등이에요") : "한 자리씩 카드를 열어요";
            keys = all ? "성향도 함께 밝혀요" : "꽝을 든 자리가 맨 끝이에요";
        } else if (mine) {
            info = "4 6 누구  5 바꾸자  1 넘기기";
            keys = "3 물음표  9 횟수  0 소문  * 말 걸기";
        } else if (asked) {
            info = "5 좋아요  # 싫어요  * 물어보기";
            keys = "3 물음표  9 횟수  0 소문";
        } else {
            info = "꽝이 어디 있을지 짚어 보세요";
            keys = "4 6 자리  3 물음표  9 횟수  0 소문";
        }
        g.setColor(mine || asked ? Ui.ACCENT : Ui.TEXT);
        g.drawString(info, w / 2, my + 23, TC);
        g.setColor(Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        if (!table.paintOver(g, this, top, bottom, pub, "번")) pact.paint(g, Table.boardTop(top), bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "열 명이 카드를 한 장씩 들어요", "보통 다섯, 높은 것 넷, 꽝 하나", "겉은 모두 똑같아요", "여덟 바퀴 동안 차례마다", "한 친구와 카드를 맞바꿔요", "끝에 꽝을 든 사람이 꼴찌예요"},
            {"점수", "높은 것을 주고 보통을 받으면 1점", "꽝을 주고 보통을 받으면 2점", "다른 맞바꾸기는 0점이에요", "마지막으로 꽝을 넘긴 사람은", "판이 끝날 때 3점을 더 받아요", "꽝만 아니면 점수 순이에요"},
            {"맞바꾸기", "한 친구와는 한 번만 바꿔요", "4 6 으로 친구를 고르고", "5 로 바꾸자고 해요", "친구는 받거나 싫다고 해요", "바꾸면 받은 카드를 바로 봐요", "1 은 차례 넘기기예요"},
            {"꽝 짚기", "남들이 바꾼 카드는 안 보여요", "누가 누구와 바꿨는지만 보여요", "내가 준 카드가 어디로 갔는지", "소문을 보고 따라가 보세요", "3 을 누르면 고른 자리에", "물음표를 붙여 둘 수 있어요"},
            {"말 걸기", "내 차례에 * 로 말을 걸어요", "무슨 카드인지 물으면", "참말이나 거짓말을 해요", "다음에 바꾸자고 약속하면", "내가 청할 때 받아 주기로 해요", "약속을 깨는 친구도 있어요"},
            {"키와 시간", "내 차례는 20초예요", "시간이 다 되면 넘어가요", "친구가 바꾸자고 하면", "5 좋아요, # 싫어요, 7초예요", "9 는 바꾼 횟수, 0 은 소문", "점수와 카드는 끝에 밝혀요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        for (int k = 0; k < 3; k++) tile(g, cx - 51 + k * 36, y, k);
        return 20;
    }
}
