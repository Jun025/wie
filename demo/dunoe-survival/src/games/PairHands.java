/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 짝꿍 족보 (G79), eight seats in four pairs on the table of many (../Table.java): a pair is the two seats one
 * above the other on the strip, the person and the seat under it the first. A pair has twenty marbles. Ten
 * rounds, and in each a pair has one seat at the 족보 자리 and the other at the 문제 자리.
 *
 * The 족보 자리: the four there get a card each in secret out of 1 ~ 10 and every pair puts a marble in. Two
 * more cards are laid for all four, one at a time, and after each the four speak once in turn: the first to bet
 * names one to three marbles, the others match it or fold. Whoever is left shows, and the best hand takes what
 * was put in. A hand is the own card with the two laid, as in 이마 족보: 셋 같음, 이어짐 (10 and 1 are
 * neighbours), 둘 같음 (the own card the same as a laid one), 없음; the same kind, the bigger own card. The laid
 * cards are not dealt: the 문제 자리 picks them, so both may be the number of an own card.
 *
 * The 문제 자리: twice a round the four there race at a balance. Each of its eight places has a number, the
 * weight of a weight put there; so many weights are to be put that both arms weigh the same. The first to hand
 * in a right answer picks the card that is laid, any of 1 ~ 10. A wrong answer is out of that problem. The four
 * there see the four cards and all the marbles, so the card is picked for the partner. The 족보 자리 is not told
 * who picked it.
 *
 * The person sits at the 족보 자리 in rounds one to three, at the 문제 자리 in four to six, and picks from seven.
 * The game is over when a pair has no marbles left (it is last) or after ten rounds; more marbles is better.
 *
 * What 세부기획 문서의 G79 절 left open and is settled here:
 * - The betting is one stake a card: the first to bet names it, nobody raises. A pair with fewer marbles than
 *   the stake puts in what it has and still plays for all of it. A pair without marbles left neither bets nor
 *   folds. If everyone but one folds that pair takes it unseen (and the second card is not laid).
 * - The game ends with the round in which a pair loses its last marble; the cards are all different, so a
 *   showdown is never level.
 * - A problem has 35 s. If nobody solves it the card is drawn. The one who solved it has 8 s to pick; out of
 *   time, the partner's own number.
 * - A balance has four places an arm with weights 1 ~ 9, three or four weights to put, and one to five answers
 *   (count()). The person's answer is refused, not wrong, while the number of weights put is not the number asked.
 *   4 6 walk the places, 5 puts a weight on or takes it off (2 only puts, 8 only takes), the left soft key or # answers.
 * - A race no person is in runs three times as fast (QUICK): the same order, less waiting at the 족보 자리.
 * - Out of time on a bet: 넘기기 if nothing is staked, else 맞추기. # does the same.
 *
 * What is hidden: a seat at the 족보 자리 sees its own card only, and never who picked a laid card (laidBy) or how
 * the race went. A bot there is handed its card, the laid cards, the stake and its pair's marbles and nothing
 * else (judge()). When a bot at the 문제 자리 will answer and whether it will be right is drawn when the problem
 * opens (solveAt, wrong) and is nobody's to see. 쉬움 bets on a coin and lays any card half the time; 보통 bets
 * on its hand's kind and lays its partner's number; 어려움 reads a laid card that is its own number as its
 * partner's doing and the other laid card as someone else's, and at the 문제 자리 tries all ten cards for the one
 * that makes its partner's hand the best (or, if none does, the poorest pair's).
 */

import javax.microedition.lcdui.Graphics;

final class PairHands extends Game {
    static final int P = 8, PAIRS = 4, TOP = 10, MARBLES = 20, ROUNDS = 10, MAX_BET = 3, SLOTS = 8, ARM = SLOTS / 2;
    static final int NONE = 0, PAIR = 1, RUN = 2, TRIPLE = 3;
    static final String[] KINDS_OF = {"없음", "둘 같음", "이어짐", "셋 같음"};
    static final int P_SIT = 0, P_DEAL = 1, P_PUZ = 2, P_LAY = 3, P_LAID = 4, P_BET = 5, P_OPEN = 6, P_SHOW = 7, P_END = 8;
    /** A pair in a hand: in, or folded. */
    static final int S_IN = 0, S_FOLD = 1;
    /** What a seat at the 족보 자리 says: judge() answers one of these, a bet with its size as STAKE + 4 * n. */
    static final int PASS = 0, CALL = 1, FOLD = 2, STAKE = 3;
    static final int SIT_T = 100, DEAL_T = 10, PUZ_T = 350, LAY_T = 80, LAID_T = 15, BET_T = 150, BOT_T = 8, OPEN_T = 6, SHOW_T = 30;
    /** By level: the ticks a bot takes over a problem (from, to) and how often out of a hundred its answer is wrong. */
    static final int[] SOLVE_LO = {120, 70, 40}, SOLVE_HI = {300, 180, 110}, ERR = {20, 8, 2};
    /** A race no person is in runs this many times faster: the same order, less waiting at the 족보 자리. */
    static final int QUICK = 3;
    private static final int J_MAKE = 0, J_LAY = 1, J_BET = 2;

    final Table table = new Table(P);
    /** By pair: marbles (public), which of its two seats is at the 족보 자리 (0 the upper, 1 the lower), where it stands in the hand, marbles put in this hand and at this card. */
    final int[] marb = new int[PAIRS], at = new int[PAIRS], st = new int[PAIRS], paid = new int[PAIRS], put = new int[PAIRS];
    /** Hidden from the 족보 자리 but its own: the card of each pair's seat there. shown: opened at the showdown. */
    final int[] card = new int[PAIRS];
    final boolean[] shown = new boolean[PAIRS];
    /** The two cards laid (0 = not yet). Hidden from the 족보 자리: the pair that picked each (-1 = nobody solved it, it was drawn). */
    final int[] open = new int[2], laidBy = new int[2];
    /** The problem: the weight of each place (0 ~ 3 the left arm, 4 ~ 7 the right) and how many weights are to be put. */
    final int[] weigh = new int[SLOTS];
    int need;
    /** Hidden: the tick of the problem on which a pair's bot there answers (0 = a person, who answers by key), and whether that answer is wrong. */
    final int[] solveAt = new int[PAIRS];
    final boolean[] wrong = new boolean[PAIRS];
    /** Out of this problem (seen at the 문제 자리 only). */
    final boolean[] outOf = new boolean[PAIRS];
    /** which: the card being laid or bet on (0, 1). lead: the pair that speaks first. turn: how many have been asked at this card. solver: the pair picking the card (-1 = drawn). */
    int pot, stake, lead, round, phase, wait, which, turn, winner, solver, puzT, tries;
    /** The person's choice: the place on the balance and the weights put (a bit a place), the line and the marbles of a bet, the table from round seven, why a key was refused. */
    int cur, mask, sel, amt, sit, why;
    private int job;
    String says;

    int id() {
        return 79;
    }

    int tags() {
        return tags(BET, 0, BUNDLE2);
    }

    String name() {
        return "짝꿍 족보";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx - 10, cy - 9, 9, 12, 3, 3);
        Pieces.back(g, cx + 1, cy - 9, 9, 12, BET);
        g.setColor(tint());
        g.fillRect(cx - 10, cy + 6, 20, 2);
        g.fillArc(cx - 8, cy + 1, 5, 5, 0, 360);
        g.fillArc(cx + 3, cy + 1, 5, 5, 0, 360);
    }

    // ---- who sits where ----
    static int pair(int seat) {
        return seat % PAIRS;
    }

    /** Pair p's seat at the 족보 자리, and at the 문제 자리. */
    int handSeat(int p) {
        return p + at[p] * PAIRS;
    }

    int puzSeat(int p) {
        return p + (1 - at[p]) * PAIRS;
    }

    /** Whether seat 0 sits at the 문제 자리 this round. */
    boolean solving() {
        return at[0] == 1;
    }

    // ---- hands ----
    /** What two laid cards make with an own card: the table of 이마 족보. */
    static int kind(int a, int b, int own) {
        if (a == b && b == own) return TRIPLE;
        if (a != b && a != own && b != own) {
            int lo = Math.min(a, Math.min(b, own)), hi = Math.max(a, Math.max(b, own)), mid = a + b + own - lo - hi;
            if (hi - lo == 2 || lo == 1 && hi == TOP && (mid == 2 || mid == TOP - 1)) return RUN; // 10 goes on to 1
        }
        return own == a || own == b ? PAIR : NONE;
    }

    /** A hand as one number: the kind first, then the own card. */
    static int strength(int a, int b, int own) {
        return kind(a, b, own) * 16 + own;
    }

    /** The pair still in whose hand is best with the laid cards a and b; -1 if none is in. */
    static int best(int[] card, int[] st, int a, int b) {
        int w = -1;
        for (int p = 0; p < PAIRS; p++) if (st[p] == S_IN && (w < 0 || strength(a, b, card[p]) > strength(a, b, card[w]))) w = p;
        return w;
    }

    // ---- the balance ----
    static int bits(int m) {
        int n = 0;
        for (; m != 0; m &= m - 1) n++;
        return n;
    }

    /** What the weights put (a bit a place) weigh on one arm: 0 the left, 1 the right. */
    static int arm(int[] w, int mask, int side) {
        int s = 0;
        for (int i = 0; i < ARM; i++) if ((mask >> (side * ARM + i) & 1) != 0) s += w[side * ARM + i];
        return s;
    }

    /** The checker: exactly n weights are put, and both arms weigh the same. */
    static boolean solves(int[] w, int n, int mask) {
        return mask > 0 && mask < 1 << SLOTS && bits(mask) == n && arm(w, mask, 0) == arm(w, mask, 1);
    }

    /** How many ways there are to put n weights so that the balance is level. */
    static int count(int[] w, int n) {
        int c = 0;
        for (int m = (1 << n) - 1; m < 1 << SLOTS;) { // every way to put n weights, the next from the last
            if (arm(w, m, 0) == arm(w, m, 1)) c++;
            int low = m & -m, up = m + low;
            m = ((up ^ m) >> 2) / low | up;
        }
        return c;
    }

    /** One try at a problem; true when it is one the game hands out (one to five answers; after many tries, one laid by hand). */
    private boolean make() {
        need = 3 + rnd.nextInt(1000) % 2;
        for (int i = 0; i < SLOTS; i++) weigh[i] = 1 + rnd.nextInt(9);
        int c = count(weigh, need);
        if (c >= 1 && c <= 5) return true;
        if (++tries < 30) return false;
        need = 3; // never seen: two against one
        weigh[0] = 2;
        weigh[1] = 3;
        weigh[ARM] = 5;
        return true;
    }

    // ---- the round ----
    void begin() {
        table.clear();
        for (int p = 0; p < PAIRS; p++) {
            marb[p] = MARBLES;
            at[p] = 0;
        }
        pot = round = 0;
        lead = rnd.nextInt(1000) % PAIRS;
        sit = cur = mask = sel = why = 0;
        amt = 1;
        says = null;
        winner = solver = -1;
        seatRound();
    }

    /** Who sits where this round: as the rounds have it, and from the seventh each pair's own pick (the person is asked). */
    private void seatRound() {
        for (int p = 0; p < PAIRS; p++) {
            if (round < 6) at[p] = round < 3 ? 0 : 1;
            else if (p > 0 || bot[0] >= 0) at[p] = rnd.nextInt(1000) < 500 ? 0 : 1;
        }
        for (int s = 0; s < P; s++) { // the strip is the new round's
            table.say(s, null);
            table.seal(s, false);
        }
        table.lit(-1);
        if (round >= 6 && bot[0] < 0) {
            phase = P_SIT;
            sit = at[0];
            clock(SIT_T);
        } else {
            deal();
        }
    }

    private void deal() {
        int[] deck = new int[TOP];
        for (int i = 0; i < TOP; i++) deck[i] = i + 1;
        for (int p = 0; p < PAIRS; p++) { // four of the ten
            int j = p + rnd.nextInt(TOP - p), t = deck[p];
            deck[p] = deck[j];
            deck[j] = t;
            card[p] = deck[p];
            shown[p] = false;
            st[p] = S_IN;
            marb[p]--; // the marble every pair puts in
            paid[p] = 1;
            put[p] = 0;
            pot++;
            table.say(handSeat(p), "족보");
            table.say(puzSeat(p), "문제");
            table.seal(handSeat(p), true);
            table.seal(puzSeat(p), false);
        }
        open[0] = open[1] = stake = 0;
        laidBy[0] = laidBy[1] = winner = solver = -1;
        which = 0;
        says = null;
        table.lit(-1);
        lead = (lead + 1) % PAIRS;
        time = full = 0;
        phase = P_DEAL;
        wait = DEAL_T;
    }

    private void startPuzzle() {
        job = J_MAKE;
        tries = 0;
        busy = true;
    }

    /** The problem is made: the bots' answers are drawn, and the race is on. */
    private void race() {
        boolean watched = bot[0] < 0 && solving(); // a person is in the race: the bots take their full time
        for (int p = 0; p < PAIRS; p++) {
            int s = puzSeat(p), lvl = bot[s];
            outOf[p] = false;
            wrong[p] = false;
            solveAt[p] = 0;
            if (lvl < 0) continue;
            solveAt[p] = (SOLVE_LO[lvl] + rnd.nextInt(SOLVE_HI[lvl] - SOLVE_LO[lvl])) / (watched ? 1 : QUICK);
            wrong[p] = rnd.nextInt(100) < ERR[lvl];
        }
        puzT = cur = mask = why = 0;
        solver = -1;
        phase = P_PUZ;
        clock(PUZ_T);
    }

    /** Pair p has handed in a right answer first: it picks the card. */
    private void solved(int p) {
        solver = p;
        phase = P_LAY;
        time = full = 0;
        if (bot[puzSeat(p)] >= 0) {
            job = J_LAY;
            busy = true;
        } else {
            clock(LAY_T);
            sound(Sound.GOOD);
        }
    }

    /** A card is laid: by pair p's pick, or (p < 0) drawn because nobody solved the problem. */
    void lay(int p, int v) {
        open[which] = v;
        laidBy[which] = p;
        table.rumour((which == 0 ? "첫째 카드로 " : "둘째 카드로 ") + v + "번이 깔렸어요");
        phase = P_LAID;
        wait = LAID_T;
        time = full = 0;
        sound(Sound.MOVE);
    }

    private void startBet() {
        stake = 0;
        for (int p = 0; p < PAIRS; p++) put[p] = 0;
        turn = -1;
        phase = P_BET;
        next();
    }

    int turnPair() {
        return (lead + turn) % PAIRS;
    }

    /** The next pair with something to say at this card, or the card's end. Once round for everyone; then those who passed before a stake was named. */
    private void next() {
        time = full = 0;
        for (turn++; turn < 2 * PAIRS; turn++) {
            int p = turnPair();
            if (st[p] == S_IN && marb[p] > 0 && (turn < PAIRS || stake > 0 && put[p] < stake)) break;
        }
        if (turn == 2 * PAIRS) {
            table.lit(-1);
            if (which == 0) {
                which = 1;
                startPuzzle();
            } else {
                phase = P_OPEN;
                turn = -1;
                wait = OPEN_T;
                says = "남은 카드를 열어요";
            }
            return;
        }
        int s = handSeat(turnPair());
        table.lit(s);
        if (bot[s] >= 0) {
            wait = BOT_T;
        } else {
            clock(BET_T);
            sel = 0;
            amt = 1;
            why = 0;
        }
    }

    private void pay(int p, int n) {
        marb[p] -= n;
        pot += n;
        paid[p] += n;
        put[p] += n;
    }

    /** Pair p's say at this card. An answer that does not fit the moment is the nearest that does: no stake yet, 넘기기; a stake, 맞추기. */
    void say(int p, int a) {
        int s = handSeat(p), act = a & 3, n = a >> 2;
        if (stake == 0 && act != STAKE) act = PASS;
        if (stake > 0 && act != FOLD) act = CALL;
        if (act == STAKE) {
            stake = Math.max(1, Math.min(n, Math.min(MAX_BET, marb[p])));
            pay(p, stake);
            table.say(s, "걸기 " + stake);
            table.rumour(who(s) + " 구슬 " + stake + "개를 걸었어요");
        } else if (act == CALL) {
            pay(p, Math.min(stake - put[p], marb[p]));
            table.say(s, "맞춤");
        } else if (act == FOLD) {
            st[p] = S_FOLD;
            table.seal(s, false);
            table.say(s, "접음");
            table.rumour(who(s) + " 접었어요");
        } else {
            table.say(s, "넘김");
        }
        sound(Sound.MOVE);
        int in = 0, only = -1;
        for (int q = 0; q < PAIRS; q++) {
            if (st[q] != S_IN) continue;
            in++;
            only = q;
        }
        if (in == 1) take(only, false);
        else next();
    }

    /** Pair p takes what was put in: at the showdown, or unseen because the others folded. */
    private void take(int p, boolean seen) {
        winner = p;
        says = who(handSeat(p)) + (seen ? " " + KINDS_OF[kind(open[0], open[1], card[p])] + "으로" : " 혼자 남아") + " 구슬 " + pot + "개를 얻었어요";
        table.rumour(who(handSeat(p)) + " 구슬 " + pot + "개를 얻었어요");
        marb[p] += pot;
        pot = 0;
        table.lit(handSeat(p));
        phase = P_SHOW;
        wait = SHOW_T;
        time = full = 0;
        if (bot[0] < 0) sound(p == 0 ? Sound.GOOD : Sound.BAD);
    }

    /** One step of the showdown: the next pair still in opens its card, from the one that speaks first; then the best hand takes it. */
    private void openStep() {
        for (turn++; turn < PAIRS && st[turnPair()] != S_IN; turn++) {}
        if (turn < PAIRS) {
            int p = turnPair();
            shown[p] = true;
            table.seal(handSeat(p), false);
            table.say(handSeat(p), card[p] + "번");
            table.lit(handSeat(p));
            wait = OPEN_T;
            sound(Sound.MOVE);
        } else {
            take(best(card, st, open[0], open[1]), true);
        }
    }

    private void endRound() {
        boolean bust = false;
        for (int p = 0; p < PAIRS; p++) bust |= marb[p] == 0;
        if (bust || ++round == ROUNDS) {
            round = Math.min(round, ROUNDS - 1);
            phase = P_END;
            over = true;
            return;
        }
        seatRound();
    }

    // ---- the bots ----
    /**
     * A seat's say at the 족보 자리, from what it sees there: its own card, the laid cards (b = 0 while one is laid),
     * the stake named at this card (0 = none yet), its pair's marbles. Nobody else's card, and not who laid what.
     */
    static int judge(int lvl, int own, int a, int b, int stake, int mine, int r) {
        if (lvl == EASY) return stake == 0 ? (r % 100 < 20 ? STAKE + 4 : PASS) : r % 100 < 35 ? CALL : FOLD;
        int strong; // 0 nothing, 1 a chance, 2 good, 3 as good as won
        if (b == 0) {
            strong = own == a ? 2 : own > a ? 1 : 0; // a higher card can still be given the better pair
        } else {
            int k = kind(a, b, own);
            if (k >= RUN) strong = 3;
            else if (k == NONE) strong = 0;
            else if (lvl == NORMAL) strong = own >= 6 ? 2 : 1;
            else strong = own > (own == a ? b : a) ? 3 : 0; // 어려움: the other laid card is someone's own number, and the bigger pair wins
        }
        if (stake == 0) {
            if (strong == 3) return STAKE + 4 * MAX_BET;
            if (strong == 2) return STAKE + 4 * (lvl == HARD ? 1 + r % 2 : b == 0 ? 1 : 2); // one marble on the first card keeps the others in
            return lvl == HARD && strong == 0 && r % 100 < 8 ? STAKE + 4 : PASS;
        }
        if (strong >= 2) return CALL;
        if (strong == 1) return stake == 1 || lvl == HARD && stake == 2 && b == 0 ? CALL : FOLD;
        return FOLD;
    }

    /** The say of pair p's seat at the 족보 자리. */
    int sayOf(int p, int r) {
        return judge(bot[handSeat(p)] < 0 ? NORMAL : bot[handSeat(p)], card[p], open[0], open[1], stake, marb[p], r);
    }

    /**
     * The card pair p's seat at the 문제 자리 lays. It sees the four cards and the marbles. 쉬움 lays its partner's number
     * or, half the time, any card. 보통 lays its partner's number. 어려움 does so for the first card, and for the second
     * tries all ten: the one that makes its partner's hand the best, else the one that gives it to the poorest pair.
     */
    int layOf(int p, int r) {
        int lvl = bot[puzSeat(p)] < 0 ? NORMAL : bot[puzSeat(p)];
        if (lvl == EASY && r % 2 == 0) return 1 + r / 2 % TOP;
        if (lvl != HARD || which == 0) return card[p];
        int pick = card[p], pickV = -1;
        for (int n = 0; n < TOP; n++) {
            int v = (card[p] - 1 + n) % TOP + 1, w = best(card, st, open[0], v);
            int worth = w == p ? 1000 + strength(open[0], v, card[p]) : w < 0 ? 0 : 100 - marb[w];
            if (worth > pickV) {
                pickV = worth;
                pick = v;
            }
        }
        return pick;
    }

    boolean think() {
        if (job == J_MAKE) {
            if (!make()) return false;
            busy = false;
            race();
            return true;
        }
        busy = false;
        if (job == J_LAY) lay(solver, layOf(solver, rnd.nextInt(1000)));
        else say(turnPair(), sayOf(turnPair(), rnd.nextInt(1000)));
        return !busy;
    }

    // ---- keys and time ----
    private boolean myBet() {
        return bot[0] < 0 && phase == P_BET && !solving() && turn < 2 * PAIRS && turnPair() == 0;
    }

    private boolean myPuzzle() {
        return bot[0] < 0 && phase == P_PUZ && solving() && !outOf[0];
    }

    private boolean myLay() {
        return bot[0] < 0 && phase == P_LAY && solver == 0 && solving();
    }

    /** The person's answer goes in: refused while the weights put are not as many as asked, else right or out. */
    private void answer() {
        if (bits(mask) != need) {
            why = 1;
            sound(Sound.BAD);
        } else if (solves(weigh, need, mask)) {
            solved(0);
        } else {
            outOf[0] = true;
            sound(Sound.BAD);
            buzz(100);
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || over) return;
        if (myLay()) { // the number keys are cards here, 0 the ten
            if (code >= '0' && code <= '9') lay(0, code == '0' ? TOP : code - '0');
            return;
        }
        if (code == '#' && table.scores) code = '*'; // the board says # shuts it: so it does
        if (code == '*' && !table.all) {
            table.scores = !table.scores;
            return;
        }
        if (code != '#' && table.key(code) || table.scores || table.all) return;
        boolean hash = code == '#';
        if (phase == P_SIT) {
            if (act == LEFT || act == RIGHT) sit = 1 - sit;
            else if (act == FIRE || hash) sat();
        } else if (myPuzzle()) {
            if (act == LEFT || act == RIGHT) cur = (cur + (act == LEFT ? SLOTS - 1 : 1)) % SLOTS;
            else if (act == FIRE || act == UP || act == DOWN) { // 5 puts a weight on or takes it off; 2 only puts, 8 only takes
                boolean on = (mask >> cur & 1) != 0;
                if (act == UP && on || act == DOWN && !on) {
                    why = 0;
                } else if (!on && bits(mask) == need) {
                    why = 2;
                } else {
                    mask ^= 1 << cur;
                    why = 0;
                }
            } else if (act == SOFT || hash) {
                answer();
            }
        } else if (myBet()) {
            if (act == UP || act == DOWN) sel = 1 - sel;
            else if (act == LEFT || act == RIGHT) {
                if (stake == 0) amt = Math.max(1, Math.min(Math.min(MAX_BET, marb[0]), amt + (act == LEFT ? -1 : 1)));
            } else if (hash) {
                say(0, stake == 0 ? PASS : CALL);
            } else if (act == FIRE) {
                say(0, stake == 0 ? (sel == 0 ? PASS : STAKE + 4 * amt) : sel == 0 ? CALL : FOLD);
            }
        }
    }

    private void sat() {
        at[0] = sit;
        time = full = 0;
        sound(Sound.TOGGLE);
        deal();
    }

    void tick() {
        if (phase == P_SIT) {
            if (timeUp()) sat();
        } else if (phase == P_DEAL) {
            if (--wait <= 0) startPuzzle();
        } else if (phase == P_PUZ) {
            puzT++;
            int left = 0;
            for (int k = 0; k < PAIRS && phase == P_PUZ; k++) {
                int p = (lead + k) % PAIRS;
                if (outOf[p]) continue;
                if (solveAt[p] == puzT) {
                    if (wrong[p]) outOf[p] = true;
                    else solved(p);
                }
                if (!outOf[p]) left++;
            }
            if (phase == P_PUZ && (left == 0 || timeUp())) lay(-1, 1 + rnd.nextInt(TOP)); // nobody solved it: the card is drawn
        } else if (phase == P_LAY) {
            if (timeUp()) lay(0, card[0]); // the person's pick, out of time: the partner's number
        } else if (phase == P_LAID) {
            if (--wait <= 0) startBet();
        } else if (phase == P_BET) {
            if (bot[handSeat(turnPair())] >= 0) {
                if (--wait <= 0) {
                    job = J_BET;
                    busy = true;
                }
            } else if (timeUp()) {
                say(0, stake == 0 ? PASS : CALL);
            }
        } else if (phase == P_OPEN) {
            if (--wait <= 0) openStep();
        } else if (phase == P_SHOW && --wait <= 0) {
            endRound();
        }
    }

    // ---- result ----
    String soft() {
        return myPuzzle() ? "다 됐다" : null;
    }

    String round() {
        return round + 1 + "/" + ROUNDS;
    }

    /** By the pair's marbles: the two of a pair share a place, and every seat of a richer pair is ahead. */
    int place(int seat) {
        int n = 1;
        for (int s = 0; s < P; s++) if (marb[pair(s)] > marb[pair(seat)]) n++;
        return n;
    }

    String note(int seat) {
        return "구슬 " + marb[pair(seat)] + "개";
    }

    int score() {
        return marb[0];
    }

    String scoreText(int v) {
        return "구슬 " + v + "개";
    }

    // ---- painting ----
    private void choice(Graphics g, int x, int y, String text, boolean on) {
        Ui.pill(g, x, y, 92, 16, on ? Ui.ACCENT : Ui.RAISED);
        g.setColor(on ? Ui.INK : Ui.TEXT);
        g.drawString(text, x + 46, y + 2, TC);
    }

    /** The balance: a place a tile with its weight, a weight put on it a disc over it. */
    private void balance(Graphics g, int y, int w, boolean mine) {
        g.setColor(Ui.TEXT);
        g.drawString("추 " + need + "개로 두 팔을 같게 해요", w / 2, y, TC);
        g.setColor(Ui.LINE);
        g.fillRect(8, y + 27, w - 16, 2);
        g.fillTriangle(w / 2 - 5, y + 37, w / 2 + 5, y + 37, w / 2, y + 29);
        for (int i = 0; i < SLOTS; i++) {
            int x = (i < ARM ? 8 : 128) + i % ARM * 26;
            if (mine && i == cur) Ui.pill(g, x - 2, y + 29, 28, 22, Ui.ACCENT);
            Pieces.tile(g, x, y + 31, 24, 18, false, "" + weigh[i]);
            if (mine && (mask >> i & 1) != 0) {
                g.setColor(tint());
                g.fillArc(x + 6, y + 14, 13, 13, 0, 360);
            }
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, solving = solving();
        table.paint(g, top);
        int y = Table.boardTop(top), my = Table.mineTop(bottom);
        // the four pairs: the card of the seat at the 족보 자리 (its face only to whom it may be shown), and the marbles
        for (int p = 0; p < PAIRS; p++) {
            int x = p * 60;
            Ui.pill(g, x + 1, y + 2, 58, 32, p == 0 ? Ui.ACCENT_BG : Ui.CARD);
            boolean dealt = phase != P_SIT, face = dealt && (shown[p] || solving || p == 0);
            if (!dealt || st[p] == S_FOLD && !face) Pieces.hole(g, x + 5, y + 5, 20, 26, null);
            else if (face) Pieces.face(g, x + 5, y + 5, 20, 26, "" + card[p], null);
            else Pieces.back(g, x + 5, y + 5, 20, 26, kind());
            g.setColor(Ui.TEXT);
            Arcade.bold(g, marb[p] + "개", x + 55, y + 5, TR);
            if (dealt) {
                g.setColor(Ui.SUB);
                g.drawString("낸 " + paid[p], x + 55, y + 19, TR);
            }
        }
        // the two laid cards and what was put in
        Ui.panel(g, 4, y + 38, w - 8, 30);
        g.setColor(Ui.SUB);
        g.drawString("깔린 카드", 10, y + 47, TL);
        for (int i = 0; i < 2; i++) {
            if (open[i] > 0) Pieces.face(g, 68 + i * 28, y + 41, 24, 24, "" + open[i], null);
            else Pieces.hole(g, 68 + i * 28, y + 41, 24, 24, null);
        }
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "판돈 " + pot + "개", w - 10, y + 41, TR);
        if (phase == P_BET && stake > 0) {
            g.setColor(Ui.SUB);
            g.drawString("이번 걸기 " + stake + "개", w - 10, y + 54, TR);
        }
        // what is going on: the balance for whoever sits at it, else what was said
        String line = null;
        int lineC = Ui.SUB;
        if (phase == P_PUZ && solving) {
            balance(g, y + 70, w, me && !outOf[0]);
        } else if (phase == P_LAY && solving) {
            line = solver == 0 ? "내가 먼저 풀었어요" : who(puzSeat(solver)) + " 먼저 풀었어요";
            lineC = solver == 0 ? GOOD : Ui.TEXT;
        } else if (phase == P_PUZ || phase == P_LAY) {
            line = (which == 0 ? "첫째" : "둘째") + " 카드를 두고 문제를 풀고 있어요";
        } else if (phase == P_SIT) {
            line = "일곱째 판부터는 자리를 골라요";
        } else if (phase == P_DEAL) {
            line = "카드를 한 장씩 돌렸어요";
        } else if (phase == P_BET && !myBet()) {
            line = turn < 2 * PAIRS ? who(handSeat(turnPair())) + " 정하고 있어요" : null; // everyone has spoken: the next problem is being made
        } else if (phase >= P_OPEN) {
            line = says;
            lineC = phase == P_SHOW && winner == 0 ? GOOD : Ui.TEXT;
        }
        if (!(phase == P_PUZ && solving)) {
            table.paintRumours(g, y + 72, lineH);
            status(g, line, w, my, lineC);
        }
        // what is the person's
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        String hint = "* 점수판  0 소문";
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "우리 구슬 " + marb[0] + "개", 46, my + 5, TL);
        if (phase == P_SIT) {
            Pieces.hole(g, 10, my + 7, 28, 40, null);
            choice(g, 46, my + 21, "족보 자리", sit == 0);
            choice(g, 142, my + 21, "문제 자리", sit == 1);
            hint = "4 6 고르기  5 정하기";
        } else if (solving) {
            Pieces.face(g, 10, my + 7, 28, 40, "" + card[0], "짝");
            g.setColor(outOf[0] && phase == P_PUZ ? BAD : why > 0 ? WARN : Ui.SUB);
            String s = phase == P_PUZ ? (outOf[0] ? "틀려서 이번 문제는 쉬어요" : why == 1 ? "추를 " + need + "개 올려야 해요" : why == 2 ? "추는 " + need + "개까지예요" : "왼쪽 " + arm(weigh, mask, 0) + "  오른쪽 " + arm(weigh, mask, 1))
                : myLay() ? "깔 카드를 숫자키로 골라요" : "짝이 이기게 카드를 깔아 줘요";
            g.drawString(s, 46, my + 23, TL);
            if (me && phase == P_PUZ && !outOf[0]) hint = "4 6 칸  5 추  왼쪽 키 다 됐다";
            else if (myLay()) hint = "1 ~ 9, 0 은 10";
        } else {
            Pieces.face(g, 10, my + 7, 28, 40, "" + card[0], null);
            if (myBet()) {
                choice(g, 46, my + 21, stake == 0 ? "넘기기" : "맞추기 " + Math.min(stake - put[0], marb[0]) + "개", sel == 0);
                choice(g, 142, my + 21, stake == 0 ? "걸기 " + amt + "개" : "접기", sel == 1);
                hint = stake == 0 ? "2 8 고르기  4 6 구슬  5 정하기" : "2 8 고르기  5 정하기";
            } else {
                g.setColor(Ui.SUB);
                g.drawString(st[0] == S_FOLD ? "이번 판은 접었어요" : open[1] > 0 ? "내 족보는 " + KINDS_OF[kind(open[0], open[1], card[0])] : open[0] > 0 ? (open[0] == card[0] ? "깔린 카드가 내 카드와 같아요" : "둘째 카드를 기다려요")
                    : "내 카드는 나만 봐요", 46, my + 23, TL);
            }
        }
        g.setColor(me && (phase == P_SIT || myBet() || myPuzzle() || myLay()) ? Ui.ACCENT : Ui.SUB);
        g.drawString(hint, 46, my + 41, TL);
        int[] score = new int[P];
        for (int s = 0; s < P; s++) score[s] = marb[pair(s)];
        table.paintOver(g, this, top, bottom, score, "개");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "둘씩 네 편이 구슬 스무 개로 겨뤄요", "한 사람은 족보 자리에서", "카드 한 장으로 구슬을 걸고", "짝은 문제 자리에서 문제를 풀어", "깔리는 카드를 골라 줘요", "열 판 뒤에 구슬이 많은 편이 이겨요"},
            {"족보", "내 카드와 깔린 두 장으로 겨뤄요", "셋 같음이 가장 높아요", "그다음은 이어짐이에요", "10 과 1 은 이어져요", "그다음은 둘 같음이에요", "족보가 같으면 내 카드가 큰 쪽"},
            {"문제 자리", "판마다 저울 문제를 두 번 풀어요", "칸에 적힌 수가 추의 무게예요", "추를 정해진 수만큼 올려", "두 팔의 무게를 같게 해요", "먼저 푼 사람이 카드를 골라 깔아요", "틀리면 그 문제는 쉬어요"},
            {"걸기", "판마다 구슬을 하나씩 먼저 내요", "카드가 깔릴 때마다 한 번씩 걸어요", "처음 거는 사람이 세 개까지 정하고", "나머지는 맞추거나 접어요", "구슬이 모자라면 가진 만큼만 내요", "혼자 남으면 카드를 안 열어요"},
            {"자리와 끝", "첫 세 판은 내가 족보 자리예요", "다음 세 판은 문제 자리예요", "일곱째 판부터는 내가 골라요", "문제 자리에서는 모든 카드가 보여요", "누가 깔았는지는 족보 자리에서 몰라요", "구슬을 다 잃은 편이 나오면 끝나요"},
            {"키와 시간", "걸기 2 8 고르기, 4 6 구슬, 5 정하기", "# 은 넘기기와 맞추기예요", "문제 4 6 칸, 5 추 올리고 내리기", "2 는 올리기, 8 은 내리기예요", "왼쪽 키 다 됐다 (35초)", "깔 카드는 숫자키예요 (0 은 10)", "* 점수판, 0 소문"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 2) return 0;
        int[] v = {3, 4, 2, 7, 5, 1};
        g.setColor(Ui.LINE);
        g.fillRect(cx - 92, y + 14, 184, 2);
        for (int i = 0; i < v.length; i++) {
            int x = cx - 90 + i * 28 + (i < 3 ? 0 : 12);
            Pieces.tile(g, x, y + 18, 24, 18, false, "" + v[i]);
            if (i > 1 && i != 3) continue;
            g.setColor(tint());
            g.fillArc(x + 6, y + 1, 13, 13, 0, 360);
        }
        return 40;
    }
}
