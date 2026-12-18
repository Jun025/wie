/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 숨은 편 재판 (G69), the person and nine bots: seven citizens and three culprits, and nobody's side is on the table.
 * Each side has one chief. Up to five trials are held. For each the judge (the seats in turn) names a panel of
 * 4, 4, 5, 5, 6 seats; everyone says yes or no to it, all at once and for all to see, and it sits only if more
 * than half say yes (five against five is a no, and the next seat is judge). The fourth panel named in a row
 * sits unasked. The panel then hands in 「있다」 or 「없다」 face down and only the two counts are shown: the
 * accused is guilty if every hand says 「있다」 (in the fourth trial one 「없다」 is let pass). Three guilty
 * verdicts and the citizens are ahead, three not guilty and the culprits are. Then the chief of the side that
 * is behind points at one seat: if it is the other side's chief, the round is turned over.
 *
 * Who knows what: a culprit knows the two others (not which of them is the chief). A citizen knows nobody.
 * The citizens' chief alone knows two culprits: all but their chief. A citizen can only hand in 「있다」.
 *
 * It sits on the shared table of many (Table.java) and uses promises (Pact.java), one time of speaking a round:
 * 「나를 뽑아 줘요」 to the judge (kept if the panel it names has the asker on it) and, from the judge,
 * 「찬성해 줘요」 (kept if that seat says yes to the panel). The panel and the yes and no are public, so
 * whoever went back on a word is seen to.
 *
 * What a bot reads: the public record (who was judge, each panel, each yes and no, the two counts of each
 * trial), its own row of know[][] (its side, and whom the rules let it know), its own trust and promises.
 * Never side[], chief[] or who handed in what: those are read by the rules alone (lay, reveal) and by the last
 * screen. From the record a seat keeps a doubt of every other: 보통 adds and takes away by the counts (pub[]),
 * 어려움 weighs every way the three culprits could sit that the counts allow (deep[], a job cut into slices)
 * and reads the votes (lean[]: who said no to a panel that then had a 「없다」 on it, who to one that had none).
 * A culprit reckons as the table does, so that it names and votes as a citizen would while it lies low.
 * 쉬움 names, votes and hands in at random.
 *
 * Decided here, where the plan's G69 section leaves it open or the table of ten forces it: ten seats instead of
 * twelve, seven citizens and three culprits. The plan's own cut to ten was six and four with the panel sizes
 * kept; measured, the culprits were then ahead after the trials in 96 of 100 rounds of 보통 bots (a panel of six
 * needs every citizen there is), so both seats taken away are culprits' and the sizes stay
 * (HiddenSideTrialCheck prints both splits). The yes and no are open; the judge may sit on its own panel; the
 * first judge is a seat the seed picks; the person has 15 s to name a panel (then the least doubted seats fill
 * it), 6 s to vote (then yes), 5 s to hand in (then what is lit: 「있다」 for a citizen, 「없다」 for a culprit)
 * and 10 s to point (then the seat the cursor is on). Places: the side that won first, in it the chief, then by
 * how often a seat sat on a panel.
 */

import javax.microedition.lcdui.Graphics;

final class HiddenSideTrial extends Game implements Pact.Host {
    static final int P = 10, ROUNDS = 5, NEED = 3, TRIES = 4, LOG = ROUNDS * TRIES;
    static final int CITIZEN = 0, CULPRIT = 1, CULPRITS = 3;
    /** How many sit on the panel, by trial, and how many 「없다」 a guilty verdict lets pass. */
    static final int[] SIZE = {4, 4, 5, 5, 6}, SPARE = {0, 0, 0, 1, 0};
    static final String[] SIDE = {"시민", "범인"};
    static final int GUILTY = 1, CLEARED = 2;
    static final int P_INTRO = 0, P_PICK = 1, P_VOTE = 2, P_OPEN = 3, P_TALLY = 4, P_CAST = 5, P_COUNT = 6, P_VERDICT = 7, P_NAME = 8, P_REVEAL = 9, P_END = 10;
    static final int J_TALK = 0, J_PICK = 1, J_VOTE = 2, J_CAST = 3, J_RECKON = 4, J_NAME = 5;
    /** Ticks. HOLD_T: how long an open talk window may hold a judge's turn back. */
    static final int ROUND_T = 30, NEXT_T = 15, HOLD_T = 100, PICK_T = 150, VOTE_T = 60, TALLY_T = 20, CAST_T = 50, COUNT_T = 12, VERDICT_T = 30, NAME_T = 100, NAME_SHOW = 20;
    /** The last screen: a seat's side every OPEN_EACH ticks, then (from CHIEFS_AT) the chiefs, who was pointed at and how it ends. */
    static final int REVEAL_T = 84, OPEN_EACH = 3, CHIEFS_AT = 36;
    static final int PICK = Pact.TOGETHER, VOTE = Pact.VOTE;
    /** A doubt runs 0 ~ 100 and starts at START. A seat doubted LIMIT or more is not one to promise a place to. */
    static final int START = 40, LIMIT = 50, NO_STEP = 60, CLEAN_STEP = 15, TRUST_STEP = 8, GRUDGE = 30, UNKNOWN_SAT = 40;
    /** 어려움 reads the votes: a no to a panel that then had a 「없다」 on it speaks for a seat, a no to one that had none against it. */
    static final int NO_RIGHT = 10, NO_WRONG = 8;
    /** A panel is fine by a seat while it is no more than MARGIN worse than the best that seat could name (LAST_STEP more on the third try: the fourth sits unasked). */
    static final int MARGIN = 45, LAST_STEP = 15, FORCE = 100000, CHUNK = 24;
    /** In a hundred: 쉬움 says yes, a culprit hands in 「없다」 in the first trial (by level), 어려움's chief goes along with a panel in the first trial. */
    static final int EASY_YES = 65, CHIEF_HIDES = 50;
    static final int[] EARLY_NO = {50, 50, 35}, STEP = {1, 3, 7, 9};

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat makes and takes no promise. */
    final boolean[] mute = new boolean[P];
    /** For the checks: how many culprits sit, so that the split the plan started from (four) can be measured beside this one. */
    int culprits = CULPRITS;
    /** Hidden to the end: each seat's side, each side's chief, and by trial who handed in 「없다」 (a bit a seat). */
    final int[] side = new int[P], chief = new int[2], castNo = new int[ROUNDS];
    /** What seat v knows of seat s: -1 nothing, else its side. deep[v]: 어려움's doubts, from every way the culprits could sit. */
    final int[][] know = new int[P][P], deep = new int[P][P];
    /** Public: the table's doubt of each seat by the counts, what its votes add to that for 어려움, how often each sat on a panel, every panel named (its judge, its seats, who said yes, -1 = it sat unasked), every trial (its panel, how many 「없다」, the verdict). */
    final int[] pub = new int[P], lean = new int[P], times = new int[P];
    final int[] logJudge = new int[LOG], logPanel = new int[LOG], logYes = new int[LOG], logRound = new int[LOG];
    final int[] trialPanel = new int[ROUNDS], trialNo = new int[ROUNDS], verdict = new int[ROUNDS];
    int nlog, first, round, tries, turnNo, judge, panel, yes, guilty, cleared, phase, wait, hold, job, jobSeat, jobSet, jobAll;
    /** The person's cursor (a seat) and choice (0 the first of two, 1 the second); who points at the end, at whom, and which side has won. */
    int cur, choice, namer, named, winner;
    boolean fixed, passed, flipped, judging;
    private final int[] acc = new int[P];

    int id() {
        return 69;
    }

    int tags() {
        return tags(ROLE, 0, BUNDLE2);
    }

    String name() {
        return "숨은 편 재판";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[ROLE - 1]);
        g.fillArc(cx - 11, cy - 9, 9, 9, 0, 360);
        g.fillArc(cx + 2, cy - 9, 9, 9, 0, 360);
        g.setColor(Ui.BAD); // the one in the middle is not what it seems
        g.fillArc(cx - 5, cy - 4, 10, 10, 0, 360);
        g.setColor(Ui.PAPER);
        g.fillRect(cx - 11, cy + 8, 22, 3);
    }

    void begin() {
        table.clear();
        pact.begin();
        int[] seats = new int[P];
        for (int s = 0; s < P; s++) seats[s] = s;
        for (int i = P - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = seats[i];
            seats[i] = seats[j];
            seats[j] = t;
        }
        for (int i = 0; i < P; i++) side[seats[i]] = i < culprits ? CULPRIT : CITIZEN;
        chief[CULPRIT] = seats[rnd.nextInt(culprits)];
        chief[CITIZEN] = seats[culprits + rnd.nextInt(P - culprits)];
        first = rnd.nextInt(P);
        learn();
        for (int s = 0; s < P; s++) {
            pub[s] = START;
            times[s] = acc[s] = lean[s] = 0;
            for (int o = 0; o < P; o++) deep[s][o] = START;
        }
        for (int i = 0; i < LOG; i++) logJudge[i] = logPanel[i] = logYes[i] = logRound[i] = 0;
        for (int r = 0; r < ROUNDS; r++) castNo[r] = trialPanel[r] = trialNo[r] = verdict[r] = 0;
        nlog = round = tries = turnNo = judge = panel = yes = guilty = cleared = wait = hold = job = jobSeat = jobSet = jobAll = cur = choice = 0;
        namer = named = winner = -1;
        fixed = passed = flipped = judging = false;
        startRound();
    }

    /** What the rules let each seat know, from the sides and the chiefs as they stand. */
    void learn() {
        for (int v = 0; v < P; v++) for (int s = 0; s < P; s++)
            know[v][s] = v == s || side[v] == CULPRIT ? side[s] : v == chief[CITIZEN] && side[s] == CULPRIT && s != chief[CULPRIT] ? CULPRIT : -1;
    }

    // ---- what is counted ----
    static int bits(int x) {
        int n = 0;
        for (; x != 0; x &= x - 1) n++;
        return n;
    }

    static boolean in(int mask, int s) {
        return (mask >> s & 1) != 0;
    }

    /** A panel sits if more than half of the table said yes: level is a no. */
    static boolean passes(int yes) {
        return yes * 2 > P;
    }

    /** The verdict of trial {@code round} with {@code no} hands saying 「없다」: guilty if all said 「있다」, and in the fourth trial with one 「없다」 too. */
    static int verdict(int round, int no) {
        return no <= SPARE[round] ? GUILTY : CLEARED;
    }

    private int rank(int s) {
        return (side[s] == winner ? 1000 : 0) + (s == chief[side[s]] ? 100 : 0) + times[s];
    }

    /** The side that won first; in a side its chief, then by how often a seat sat on a panel. */
    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (rank(s) > rank(seat)) p++;
        return p;
    }

    String note(int seat) {
        boolean head = seat == chief[side[seat]];
        if (bot[seat] < 0) return SIDE[side[seat]] + (head ? " 우두머리" : " " + times[seat] + "번");
        return (head ? "우두머리" : SIDE[side[seat]] + " " + times[seat] + "번") + " " + Pact.TEMPERS[pact.temper[seat]];
    }

    int score() {
        return P + 1 - place(0);
    }

    String scoreText(int v) {
        return (P + 1 - v) + "등";
    }

    String round() {
        return (round + 1) + "/" + ROUNDS;
    }

    String soft() {
        return bot[0] < 0 && phase == P_PICK && !pact.talking() ? "정함" : null;
    }

    // ---- a round, a panel, a trial ----
    private void startRound() {
        tries = 0;
        propose();
        pact.phase(1);
        job = J_TALK;
        busy = true;
    }

    /** The next seat is judge. */
    private void propose() {
        judge = (first + turnNo) % P;
        panel = yes = 0;
        fixed = passed = false;
        for (int s = 0; s < P; s++) {
            table.say(s, s == judge ? "재판장" : null);
            table.seal(s, false);
        }
        table.lit(judge);
        time = full = 0;
        phase = P_INTRO;
        wait = tries == 0 ? ROUND_T : NEXT_T;
        hold = HOLD_T;
    }

    private void closeTalk() {
        if (pact.ui == Pact.U_IN) pact.state[pact.uP] = Pact.OFF; // an offer nobody answered
        if (pact.ui != Pact.U_SAY) pact.ui = Pact.U_NONE;
    }

    private void startPick() {
        if (bot[judge] >= 0) {
            closeTalk();
            job = J_PICK;
            busy = true;
        } else {
            phase = P_PICK;
            cur = 0;
            clock(PICK_T);
        }
    }

    /** The judge's panel stands. A word to the judge is kept or broken by it. The fourth in a row sits unasked; else the bots vote (a job). */
    void fix(int mask) {
        closeTalk();
        panel = mask;
        fixed = true;
        time = full = 0;
        for (int s = 0; s < P; s++) table.say(s, in(panel, s) ? "판정단" : s == judge ? "재판장" : null);
        logJudge[nlog] = judge;
        logPanel[nlog] = panel;
        logRound[nlog] = round;
        logYes[nlog] = -1;
        boolean unasked = tries == TRIES - 1;
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            if (Pact.kind(pact.offer[p]) == PICK && pact.to[p] == judge) pact.settle(p, true, in(panel, pact.from[p]));
            else if (Pact.kind(pact.offer[p]) == PICK || unasked) pact.state[p] = Pact.OFF; // it can no longer be kept
        }
        if (unasked) {
            nlog++;
            passed = true;
            phase = P_TALLY;
            wait = TALLY_T;
            return;
        }
        phase = P_VOTE;
        job = J_VOTE;
        jobSeat = 0;
        busy = true;
        sound(Sound.MOVE);
    }

    private void vote(boolean y) {
        if (y) yes |= 1;
        table.seal(0, true);
        openVotes();
    }

    private void openVotes() {
        time = full = 0;
        table.open();
        phase = P_OPEN;
    }

    /** Every yes and no is open: the panel sits or it does not, and a word to say yes is kept or broken. */
    void tally() {
        passed = passes(bits(yes));
        logYes[nlog++] = yes;
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            if (Pact.kind(pact.offer[p]) == VOTE && pact.from[p] == judge) pact.settle(p, true, in(yes, pact.to[p]));
            else pact.state[p] = Pact.OFF;
        }
        phase = P_TALLY;
        wait = TALLY_T;
        sound(passed ? Sound.GOOD : Sound.BAD);
    }

    private void startTrial() {
        trialPanel[round] = panel;
        castNo[round] = 0;
        for (int s = 0; s < P; s++) {
            if (in(panel, s)) times[s]++;
            table.say(s, in(panel, s) ? "판정단" : null);
            table.seal(s, false);
        }
        table.lit(-1);
        phase = P_CAST;
        job = J_CAST;
        jobSeat = 0;
        busy = true;
    }

    /** Seat {@code s} hands in. A citizen's hand can only say 「있다」: its 「없다」 is not taken. */
    void lay(int s, boolean no) {
        if (no && side[s] == CULPRIT) castNo[round] |= 1 << s;
        table.seal(s, true);
    }

    private void count() {
        time = full = 0;
        phase = P_COUNT;
        wait = COUNT_T;
    }

    /** The hands are counted: only how many said what comes out. */
    void sentence() {
        int no = trialNo[round] = bits(castNo[round]);
        verdict[round] = verdict(round, no);
        if (verdict[round] == GUILTY) guilty++;
        else cleared++;
        for (int s = 0; s < P; s++) {
            table.seal(s, false);
            if (in(panel, s)) pub[s] = Math.max(0, Math.min(100, pub[s] + (no > 0 ? NO_STEP * no / SIZE[round] : -CLEAN_STEP)));
        }
        int asked = logYes[nlog - 1]; // the yes and no to the panel that sat
        for (int s = 0; s < P && asked >= 0; s++) if (!in(asked, s)) lean[s] += no > 0 ? -NO_RIGHT : NO_WRONG;
        phase = P_VERDICT;
        wait = VERDICT_T;
        sound(Sound.BIG);
    }

    private void next() {
        if (guilty == NEED || cleared == NEED) {
            startName();
            return;
        }
        round++;
        turnNo++;
        startRound();
    }

    /** Three verdicts one way: the chief of the side that is behind points at a seat. */
    private void startName() {
        namer = chief[guilty == NEED ? CULPRIT : CITIZEN];
        for (int s = 0; s < P; s++) table.say(s, null);
        table.lit(-1);
        phase = P_NAME;
        if (bot[namer] >= 0) {
            job = J_NAME;
            busy = true;
            return;
        }
        cur = 0;
        step(1);
        clock(NAME_T);
    }

    /** The seat pointed at is shown with everything else: if it is the other side's chief, the side that was behind wins. */
    void reveal(int who) {
        named = who;
        time = full = 0;
        int behind = side[namer];
        flipped = named == chief[1 - behind];
        winner = flipped ? behind : 1 - behind;
        table.scores = table.all = false; // no key is heard from here on: a board left up would hide the last screen
        phase = P_REVEAL;
        wait = REVEAL_T;
        sound(Sound.BIG);
    }

    private int opened() {
        return phase == P_END ? P : Math.min(P, (REVEAL_T - wait + OPEN_EACH - 1) / OPEN_EACH);
    }

    private boolean chiefsOut() {
        return phase == P_END || REVEAL_T - wait > CHIEFS_AT;
    }

    // ---- what a seat makes of the record ----
    /** Seat v's doubt of seat s, 0 ~ 100. A culprit reckons as the table does; a citizen goes by what it knows, then by the record. */
    int sus(int v, int s) {
        if (know[v][v] == CULPRIT) return pub[s];
        if (know[v][s] >= 0) return know[v][s] == CULPRIT ? 100 : 0;
        return bot[v] == HARD ? Math.max(0, Math.min(100, deep[v][s] + lean[s])) : pub[s];
    }

    /** Doubt as it bears on a choice: less for a seat it trusts, more for one that let it down. */
    int doubt(int v, int s) {
        return sus(v, s) - TRUST_STEP * pact.trust[v][s] + (pact.grudge[v][s] ? GRUDGE : 0);
    }

    /**
     * How well the seats of {@code w} fit the trials so far as the culprits: 0 if a trial had more 「없다」 than
     * culprits on its panel, else halved for every culprit that would have handed in 「있다」.
     */
    int weigh(int w) {
        int slack = 0;
        for (int r = 0; r < ROUNDS; r++) {
            if (verdict[r] == 0) continue;
            int c = bits(w & trialPanel[r]);
            if (c < trialNo[r]) return 0;
            slack += c - trialNo[r];
        }
        return 64 >> Math.min(6, slack);
    }

    /** One slice of 어려움's reckoning, a citizen at a time: every way the culprits could sit, CHUNK ways a call. True when every seat is done. */
    private boolean reckon() {
        while (jobSeat < P && !(bot[jobSeat] == HARD && know[jobSeat][jobSeat] == CITIZEN)) jobSeat++;
        if (jobSeat >= P) return true;
        int v = jobSeat, must = 0, not = 0;
        for (int s = 0; s < P; s++) {
            if (know[v][s] == CULPRIT) must |= 1 << s;
            else if (know[v][s] == CITIZEN) not |= 1 << s;
        }
        if (jobSet == 0) {
            jobSet = (1 << culprits) - 1;
            jobAll = 0;
            for (int s = 0; s < P; s++) acc[s] = 0;
        }
        for (int k = 0; k < CHUNK && jobSet < 1 << P; k++) {
            int w = jobSet, low = w & -w, up = w + low;
            jobSet = ((up ^ w) >> 2) / low | up; // the next set of as many seats
            if ((w & not) != 0 || (w & must) != must) continue;
            int fit = weigh(w);
            if (fit == 0) continue;
            jobAll += fit;
            for (int s = 0; s < P; s++) if (in(w, s)) acc[s] += fit;
        }
        if (jobSet >= 1 << P) {
            for (int s = 0; s < P; s++) deep[v][s] = jobAll == 0 ? pub[s] : acc[s] * 100 / jobAll;
            jobSet = 0;
            jobSeat++;
        }
        return false;
    }

    private boolean keepsWord(int p, int s) {
        judging = true;
        boolean k = pact.keeps(p, s);
        judging = false;
        return k;
    }

    // ---- the bots: each reads its own row of know[][], the public record, its own trust and promises ----
    /**
     * The panel seat v names as judge, a bit a seat: the seats of {@code start} and the least doubted after them.
     * A bot sits on its own panel. A culprit puts on as many of its side as it takes to clear the accused, the least
     * doubted of them, and keeps the others off. A word to put a seat on is kept (the seat is on) or broken (it is
     * kept off). {@code r} is 0 ~ 999 from the seed: it orders seats doubted alike.
     */
    int pickPanel(int v, int r, int start) {
        int n = SIZE[round], mask = start;
        if (bot[v] == EASY) {
            for (int k = 0; bits(mask) < n; k++) mask |= 1 << (r + k * STEP[r % 4]) % P;
            return mask;
        }
        int[] w = new int[P];
        for (int s = 0; s < P; s++) w[s] = doubt(v, s) * 16 + (s + r) % P;
        if (bot[v] >= 0) {
            boolean lowKey = bot[v] == HARD && know[v][v] == CULPRIT && pub[v] >= LIMIT; // 어려움, doubted: another of its side sits instead
            if (!lowKey) w[v] = -FORCE;
            if (know[v][v] == CULPRIT) {
                int on = lowKey ? 0 : 1, want = 1 + SPARE[round];
                boolean[] done = new boolean[P];
                done[v] = !lowKey;
                for (int k = 0; k < culprits; k++) {
                    int best = -1;
                    for (int s = 0; s < P; s++) if (know[v][s] == CULPRIT && !done[s] && (best < 0 || w[s] < w[best])) best = s;
                    if (best < 0) break;
                    done[best] = true;
                    w[best] = on++ < want ? -FORCE : FORCE;
                }
            }
            for (int p = 0; p < pact.np; p++)
                if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == PICK && pact.to[p] == v) w[pact.from[p]] = keepsWord(p, v) ? -2 * FORCE : 2 * FORCE;
        }
        while (bits(mask) < n) {
            int best = -1;
            for (int s = 0; s < P; s++) if (!in(mask, s) && (best < 0 || w[s] < w[best])) best = s;
            mask |= 1 << best;
        }
        return mask;
    }

    /** How much worse the panel is, by seat v's doubts, than the best v could name. */
    int worse(int v) {
        int n = SIZE[round], sum = 0, best = 0, taken = 0;
        int[] d = new int[P];
        for (int s = 0; s < P; s++) {
            d[s] = Math.max(0, doubt(v, s));
            if (in(panel, s)) sum += d[s];
        }
        for (int k = 0; k < n; k++) {
            int low = -1;
            for (int s = 0; s < P; s++) if (!in(taken, s) && (low < 0 || d[s] < d[low])) low = s;
            taken |= 1 << low;
            best += d[low];
        }
        return sum - best;
    }

    /**
     * Whether seat v is for the panel, with no promise about it. A culprit is for a panel with enough of its side on
     * it to clear the accused; in the first trial (and 어려움 whenever that is not so) it votes as a citizen would.
     */
    boolean likes(int v, int r) {
        boolean knows = false;
        int own = 0;
        for (int s = 0; s < P; s++) {
            if (s != v && know[v][s] == CULPRIT) knows = true;
            if (in(panel, s) && know[v][s] == CULPRIT) own++;
        }
        if (know[v][v] == CULPRIT) {
            boolean enough = own >= 1 + SPARE[round];
            if (bot[v] == HARD ? enough || guilty == NEED - 1 : round > 0) return enough;
        } else if (knows && bot[v] == HARD && round == 0 && r < CHIEF_HIDES) {
            return true; // the citizens' chief, not to be read by its votes
        }
        return worse(v) <= MARGIN + (tries == TRIES - 2 ? LAST_STEP : 0);
    }

    /** Seat v's yes or no to the panel. A word given to the judge binds it, kept or broken. */
    boolean approves(int v, int r) {
        for (int p = 0; p < pact.np; p++)
            if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == VOTE && pact.to[p] == v && pact.from[p] == judge) return keepsWord(p, v);
        if (v == judge) return true;
        if (bot[v] == EASY) return r < EASY_YES;
        return likes(v, r);
    }

    /**
     * Whether seat v, on the panel, hands in 「없다」. Only a culprit can, and it does when enough of its side sit with
     * it for the verdict to turn; in the first trial it mostly lies low. 어려움 leaves it to as many as it takes,
     * the lowest seats of its side on the panel.
     */
    boolean casts(int v, int r) {
        if (know[v][v] != CULPRIT) return false;
        if (bot[v] == EASY) return r < EARLY_NO[EASY];
        int own = 0, ahead = 0, need = 1 + SPARE[round];
        for (int s = 0; s < P; s++) {
            if (!in(panel, s) || know[v][s] != CULPRIT) continue;
            own++;
            if (s < v) ahead++;
        }
        if (own < need) return false;
        if (round == 0) return r < EARLY_NO[bot[v]];
        return bot[v] == NORMAL || ahead < need;
    }

    /** Whether seat v may point at seat s: a culprit at a citizen, the citizens' chief at a seat it knows nothing of. */
    boolean cand(int v, int s) {
        return s != v && (know[v][v] == CULPRIT ? know[v][s] == CITIZEN : know[v][s] < 0);
    }

    /**
     * The seat the chief v points at. A culprit goes by how the citizens named panels: the one whose panels had no
     * culprit on them (어려움 reads the votes as well). The citizens' chief goes by its doubts and by the trials
     * that had more 「없다」 than culprits it knows on the panel: the one it does not know sat there. 쉬움 points at random.
     */
    int guess(int v, int r) {
        boolean culprit = know[v][v] == CULPRIT;
        int best = -1, top = 0, known = 0;
        for (int s = 0; s < P; s++) if (know[v][s] == CULPRIT) known |= 1 << s;
        for (int k = 0; k < P; k++) {
            int s = (k + r) % P, sc = 0; // seats level with each other: the seed picks
            if (!cand(v, s)) continue;
            for (int i = 0; i < nlog && culprit && bot[v] != EASY; i++) {
                boolean dirty = (logPanel[i] & known) != 0;
                if (logJudge[i] == s) sc += dirty ? -2 : 2;
                if (bot[v] == HARD && logYes[i] >= 0 && in(logYes[i], s) == dirty) sc--;
            }
            for (int t = 0; t < ROUNDS && !culprit && bot[v] != EASY; t++) {
                if (t == 0) sc = sus(v, s);
                if (verdict[t] != 0 && in(trialPanel[t], s) && trialNo[t] > bits(trialPanel[t] & known)) sc += UNKNOWN_SAT;
            }
            if (best < 0 || sc > top) {
                best = s;
                top = sc;
            }
        }
        return best;
    }

    /** The bots' work, one seat a call: their promises as a round begins, the judge's panel, each yes and no, each hand, 어려움's reckoning, the pointing. */
    boolean think() {
        if (job == J_TALK) return pact.think();
        if (job == J_PICK) {
            fix(pickPanel(judge, rnd.nextInt(1000), 0));
            return job != J_VOTE;
        }
        if (job == J_VOTE) {
            while (jobSeat < P && bot[jobSeat] < 0) jobSeat++; // the person votes with a key
            if (jobSeat < P) {
                if (approves(jobSeat, rnd.nextInt(100))) yes |= 1 << jobSeat;
                table.seal(jobSeat++, true);
                return false;
            }
            if (bot[0] < 0) {
                choice = 0;
                clock(VOTE_T);
            } else {
                openVotes();
            }
            return true;
        }
        if (job == J_CAST) {
            while (jobSeat < P && (bot[jobSeat] < 0 || !in(panel, jobSeat))) jobSeat++;
            if (jobSeat < P) {
                lay(jobSeat, casts(jobSeat, rnd.nextInt(100)));
                jobSeat++;
                return false;
            }
            if (bot[0] < 0 && in(panel, 0)) {
                choice = know[0][0] == CULPRIT ? 1 : 0;
                clock(CAST_T);
            } else {
                count();
            }
            return true;
        }
        if (job == J_RECKON) {
            if (!reckon()) return false;
            next();
            return job == J_RECKON; // a new round's talk or the pointing is a job too
        }
        named = guess(namer, rnd.nextInt(1000));
        wait = NAME_SHOW;
        return true;
    }

    // ---- the promises (Pact.Host) ----
    private boolean tied(int a, int b) {
        for (int p = 0; p < pact.np; p++) {
            int st = pact.state[p], f = pact.from[p], t = pact.to[p];
            if ((st == Pact.LIVE || st == Pact.ASKED || st == Pact.WAITING) && (f == a && t == b || f == b && t == a)) return true;
        }
        return false;
    }

    /** Until the panel is named: anyone asks the judge for a place on it, the judge asks anyone for a yes (not for the fourth panel, which sits unasked). */
    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to] || fixed || phase > P_PICK || tied(from, to)) return 0;
        if (to == judge) out[0] = Pact.offer(PICK, 0, 0);
        else if (from == judge && tries < TRIES - 1) out[0] = Pact.offer(VOTE, 0, 0);
        else return 0;
        return 1;
    }

    /**
     * When the game asks whether a seat keeps its word (judging): keeping gains where the seat would have done so
     * anyway (a place for a seat it does not doubt, a yes to a panel it is for). When asked: a word is worth
     * giving to a seat it does not doubt.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (judging) return (Pact.kind(offer) == PICK ? doubt(seat, other) < LIMIT : likes(seat, CHIEF_HIDES)) == keep ? 1 : 0;
        if (!keep) return 0;
        if (asker) return 1;
        int d = doubt(seat, other);
        return d < LIMIT ? 1 : d < LIMIT + 20 ? 0 : -2;
    }

    public void apply(int p) {}

    public String say(int offer, int told) {
        return Pact.kind(offer) == PICK ? "나를 뽑아 줘요" : "찬성해 줘요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- the person ----
    /** The cursor to the next seat the person may point at. */
    private void step(int by) {
        for (int k = 1; k <= P; k++) {
            int s = ((cur + by * k) % P + P) % P;
            if (!cand(0, s)) continue;
            cur = s;
            return;
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_REVEAL) return;
        if ((phase <= P_PICK || pact.talking()) && pact.key(code, act)) return;
        if (table.key(code)) return;
        if (phase == P_PICK) {
            if (act == SOFT) {
                fix(pickPanel(0, 0, panel)); // short of the number: the least doubted seats fill it
            } else if (act == LEFT || act == RIGHT) {
                cur = (cur + (act == LEFT ? P - 1 : 1)) % P;
            } else if (act == UP || act == DOWN) {
                cur = (cur + P / 2) % P;
            } else if (act == FIRE) {
                if (in(panel, cur)) panel &= ~(1 << cur);
                else if (bits(panel) < SIZE[round]) panel |= 1 << cur;
                table.say(cur, in(panel, cur) ? "판정단" : cur == judge ? "재판장" : null);
                sound(Sound.MOVE);
            }
        } else if (phase == P_VOTE && time > 0) {
            if (act == LEFT || act == RIGHT) choice = act == LEFT ? 0 : 1;
            else if (act == FIRE) vote(choice == 0);
        } else if (phase == P_CAST && time > 0) {
            if (act == LEFT) choice = 0;
            else if (act == RIGHT && know[0][0] == CULPRIT) choice = 1; // a citizen has only 「있다」
            else if (act == FIRE) cast();
        } else if (phase == P_NAME && time > 0) {
            if (act == LEFT || act == RIGHT) step(act == LEFT ? -1 : 1);
            else if (act == FIRE) reveal(cur);
        }
    }

    private void cast() {
        lay(0, choice == 1);
        count();
    }

    void tick() {
        pact.tick();
        if (phase == P_INTRO) {
            if (pact.talking() && hold > 0) hold--; // the talk is heard out first, for a while
            else if (--wait <= 0) startPick();
        } else if (phase == P_PICK) {
            if (timeUp()) fix(pickPanel(0, 0, panel)); // out of time: the least doubted seats fill it
        } else if (phase == P_VOTE) {
            if (timeUp()) vote(true); // out of time: yes
        } else if (phase == P_OPEN) {
            boolean done = table.opening();
            for (int s = 0; s < table.opened(); s++) table.say(s, in(yes, s) ? "찬성" : "반대");
            if (done) tally();
        } else if (phase == P_TALLY) {
            if (--wait > 0) return;
            table.shut();
            if (passed) {
                startTrial();
            } else {
                tries++;
                turnNo++;
                propose();
            }
        } else if (phase == P_CAST) {
            if (timeUp()) cast(); // out of time: what is lit
        } else if (phase == P_COUNT) {
            if (--wait <= 0) sentence();
        } else if (phase == P_VERDICT) {
            if (--wait > 0) return;
            job = J_RECKON;
            jobSeat = jobSet = 0;
            busy = true;
        } else if (phase == P_NAME) {
            if (bot[namer] < 0 ? timeUp() : --wait <= 0) reveal(bot[namer] < 0 ? cur : named);
        } else if (phase == P_REVEAL) {
            wait--;
            boolean chiefs = chiefsOut();
            for (int s = 0; s < opened(); s++) table.say(s, chiefs && bot[s] >= 0 ? Pact.TEMPERS[pact.temper[s]] : SIDE[side[s]]);
            if (wait <= 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    // ---- painting ----
    /** "토끼를" / "곰을" / "나를". */
    private String whom(int s) {
        String n = seat(s);
        return n + ((n.charAt(n.length() - 1) - 0xAC00) % 28 != 0 ? "을" : "를");
    }

    private void options(Graphics g, int y, int w, String a, String b, boolean second) {
        for (int i = 0; i < 2; i++) {
            boolean on = choice == i;
            Ui.pill(g, w / 2 - 66 + i * 68, y - 2, 64, lineH + 3, on ? Ui.ACCENT : Ui.RAISED);
            g.setColor(on ? Ui.INK : i == 0 || second ? Ui.TEXT : Ui.SUB);
            g.drawString(i == 0 ? a : b, w / 2 - 34 + i * 68, y, TC);
        }
    }

    private void paintBoard(Graphics g, int y, int w, boolean me) {
        g.setColor(Ui.TEXT);
        Arcade.bold(g, (round + 1) + "라운드 판정단 " + SIZE[round] + "명", 8, y, TL);
        g.setColor(Ui.ACCENT);
        Arcade.bold(g, "유죄 " + guilty + " 무죄 " + cleared, w - 8, y, TR);
        for (int r = 0; r < ROUNDS; r++) { // the record: a cell a trial, its panel's faces and the two counts
            int x = 5 + r * 46, cy = y + 15, k = 0;
            boolean done = verdict[r] != 0, now = !done && r == round;
            Ui.pill(g, x + 1, cy, 44, 58, now ? Ui.RAISED : Ui.CARD);
            int mask = done ? trialPanel[r] : now ? panel : 0;
            for (int s = 0; s < P; s++) if (in(mask, s)) {
                face(g, s, x + 10 + k % 3 * 13, cy + 8 + k / 3 * 13, 5);
                k++;
            }
            if (done) {
                g.setColor(Ui.TEXT);
                g.drawString(SIZE[r] - trialNo[r] + " 대 " + trialNo[r], x + 23, cy + 31, TC);
                g.setColor(verdict[r] == GUILTY ? Ui.ACCENT : tint());
                g.drawString(verdict[r] == GUILTY ? "유죄" : "무죄", x + 23, cy + 44, TC);
            } else {
                g.setColor(now ? Ui.SUB : Ui.FAINT);
                g.drawString(SIZE[r] + "명", x + 23, cy + 31, TC);
                if (now) {
                    g.setColor(Ui.TEXT);
                    g.drawString(tries + 1 + "번째", x + 23, cy + 44, TC);
                }
            }
        }
        String a, b = null;
        int color = Ui.TEXT;
        if (phase == P_INTRO) {
            a = judge == 0 && me ? "내가 재판장이에요" : "재판장 " + seat(judge) + (tries > 0 ? ", " + (tries + 1) + "번째 판정단" : "");
            b = tries == TRIES - 1 ? "세 번 밀렸어요. 고른 대로 열어요" : SPARE[round] > 0 ? "이번엔 없다 한 표까지 유죄예요" : me && pact.talks > 0 ? "* 로 말을 걸 수 있어요" : "판정단을 곧 골라요";
        } else if (phase == P_PICK) {
            a = "판정단 " + SIZE[round] + "명을 골라요";
            b = bits(panel) + "명 골랐어요";
            color = Ui.ACCENT;
        } else if (phase == P_VOTE) {
            a = who(judge) + " 판정단을 정했어요";
            b = me ? "이대로 재판을 열까요?" : "모두 찬성 반대를 내요";
        } else if (phase == P_OPEN) {
            a = "찬성 반대를 열어요";
        } else if (phase == P_TALLY) {
            int y1 = bits(yes);
            a = logYes[nlog - 1] < 0 ? "세 번 밀려서 이대로 열어요" : "찬성 " + y1 + " 반대 " + (P - y1) + (passed ? ", 재판을 열어요" : y1 * 2 == P ? ", 같아서 안 돼요" : ", 반을 못 넘었어요");
            color = passed ? GOOD : BAD;
        } else if (phase == P_CAST) {
            a = "판정단이 몰래 표를 내요";
            b = SPARE[round] > 0 ? "없다 한 표까지는 유죄예요" : "모두 있다여야 유죄예요";
        } else if (phase == P_COUNT) {
            a = "표를 세고 있어요";
        } else if (phase == P_VERDICT) {
            a = "있다 " + (SIZE[round] - trialNo[round]) + " 없다 " + trialNo[round] + (verdict[round] == GUILTY ? ", 유죄예요" : ", 무죄예요");
            b = "누가 냈는지는 안 보여요";
            color = verdict[round] == GUILTY ? Ui.ACCENT : tint();
        } else {
            a = guilty == NEED ? "유죄 세 번, 시민이 앞섰어요" : "무죄 세 번, 범인이 앞섰어요";
            b = bot[namer] < 0 ? "상대 우두머리를 짚으면 뒤집혀요" : SIDE[guilty == NEED ? CULPRIT : CITIZEN] + " 우두머리가 상대를 짚어요";
        }
        g.setColor(color);
        g.drawString(a, w / 2, y + 76, TC);
        g.setColor(Ui.SUB);
        if (b != null) g.drawString(b, w / 2, y + 89, TC);
        if (table.rumours() > 0) g.drawString(table.rumour(table.rumours() - 1), w / 2, y + 102, TC);
    }

    private void paintReveal(Graphics g, int y, int w) {
        int open = opened();
        boolean chiefs = chiefsOut();
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "편을 밝혀요", w / 2, y, TC);
        for (int t = 0; t < 2; t++) {
            int ry = y + 15 + t * 31, k = 0;
            Ui.pill(g, 6, ry, w - 12, 28, Ui.CARD);
            g.setColor(chiefs && winner == t ? Ui.ACCENT : Ui.SUB);
            g.drawString(SIDE[t], 12, ry + 8, TL);
            for (int s = 0; s < open; s++) {
                if (side[s] != t) continue;
                int cx = 58 + k++ * 26;
                face(g, s, cx, ry + 15, 8);
                if (chiefs && s == chief[t]) Ui.star(g, cx + 11, ry + 8, Ui.ACCENT);
            }
        }
        if (!chiefs) {
            g.setColor(Ui.SUB);
            g.drawString("우두머리는 별로 알려 줘요", w / 2, y + 80, TC);
            return;
        }
        g.setColor(Ui.TEXT);
        g.drawString(who(namer) + " " + whom(named) + " 짚었어요", w / 2, y + 80, TC);
        g.setColor(flipped ? Ui.ACCENT : Ui.SUB);
        g.drawString(flipped ? "우두머리를 맞혀서 뒤집혔어요" : "우두머리가 아니었어요", w / 2, y + 93, TC);
        g.setColor(Ui.ACCENT);
        Arcade.bold(g, SIDE[winner] + "이 이겼어요", w / 2, y + 106, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && !pact.talking();
        table.paint(g, top);
        for (int s = 1; s < P && phase < P_REVEAL; s++) { // the culprits seat 0 knows of: a mark at the face's side
            if (know[0][s] != CULPRIT) continue;
            int[] c = table.cell(s, top);
            Ui.pill(g, c[0] + 3, c[1] + 4, 13, 14, Ui.BAD);
            g.setColor(Ui.INK);
            g.drawString("범", c[0] + 9, c[1] + 5, TC);
        }
        if (mine && (phase == P_PICK || phase == P_NAME && time > 0)) {
            int[] c = table.cell(cur, top);
            g.setColor(Ui.ACCENT);
            frame(g, c[0], c[1], c[2], c[3], 2);
        }
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom), own = know[0][0];
        if (phase >= P_REVEAL) paintReveal(g, y, w);
        else paintBoard(g, y, w, me);
        // what is the person's: its side, whom it knows, what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "나는 " + SIDE[own] + (chief[own] == 0 ? " 우두머리예요" : "이에요"), 30, my + 6, TL);
        if (me && phase <= P_PICK) {
            g.setColor(Ui.SUB);
            g.drawString("말 " + pact.talks + "번", w - 10, my + 6, TR);
        }
        String info = null, keys;
        if (phase >= P_REVEAL) {
            info = chiefsOut() ? (winner == own ? "우리 편이 이겼어요" : "우리 편이 졌어요") : "편을 하나씩 밝혀요";
            keys = chiefsOut() ? place(0) + "등이에요" : "별은 우두머리예요";
        } else if (me && phase == P_PICK) {
            info = "지금 자리: " + seat(cur) + (in(panel, cur) ? " (판정단)" : "");
            keys = "방향키 자리  5 넣고 빼기  * 말";
        } else if (me && phase == P_VOTE && time > 0) {
            options(g, my + 23, w, "4 찬성", "6 반대", true);
            keys = "4 6 고르기  5 정하기";
        } else if (me && phase == P_CAST && time > 0) {
            options(g, my + 23, w, "4 있다", "6 없다", own == CULPRIT);
            keys = own == CULPRIT ? "4 6 고르기  5 내기" : "시민은 있다만 내요  5 내기";
        } else if (me && phase == P_NAME && time > 0) {
            info = "짚을 자리: " + seat(cur);
            keys = "4 6 고르기  5 짚기";
        } else {
            StringBuffer sb = new StringBuffer();
            for (int s = 1; s < P; s++) if (know[0][s] == CULPRIT) sb.append(' ').append(seat(s));
            info = sb.length() == 0 ? "누가 범인인지 몰라요" : (own == CULPRIT ? "같은 편:" : "내가 아는 범인:") + sb;
            keys = "# 뽑힌 횟수  0 소문  * 말 걸기";
        }
        g.setColor(Ui.TEXT);
        if (info != null) g.drawString(info, w / 2, my + 23, TC);
        g.setColor(me && phase < P_REVEAL && time > 0 ? Ui.ACCENT : Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        // an answer (a pill) is kept above the person's band: that band holds the vote buttons
        if (!table.paintOver(g, this, top, bottom, times, "번")) pact.paint(g, Table.boardTop(top), pact.ui == Pact.U_SAY ? Table.mineTop(bottom) : bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "열 명이 시민 일곱과", "범인 셋으로 나뉘어요", "누가 어느 편인지는 숨겨져요", "재판을 다섯 번까지 열어", "유죄 세 번이면 시민이 앞서고", "무죄 세 번이면 범인이 앞서요"},
            {"재판 한 번", "재판장이 판정단을 골라요", "수는 넷 넷 다섯 다섯 여섯", "모두 찬성 반대를 내서", "찬성이 반을 넘어야 열려요", "같으면 다음 재판장으로 가요", "세 번 밀리면 넷째는 그대로 열어요"},
            {"판결", "판정단이 몰래 표를 내요", "있다와 없다의 수만 보여요", "모두 있다여야 유죄예요", "넷째 재판만 없다 한 표까지", "유죄로 쳐요", "시민은 있다만 낼 수 있어요"},
            {"아는 것과 우두머리", "범인끼리는 서로 알아요", "시민은 아무도 몰라요", "시민 우두머리만 범인 둘을 알고", "범인 우두머리는 숨어 있어요", "진 편 우두머리가 상대 우두머리를", "짚어 맞히면 승패가 뒤집혀요"},
            {"말 걸기", "라운드마다 한 번 말을 걸어요", "재판장에게 나를 뽑아 달라고", "내가 재판장이면", "찬성해 달라고 해요", "지켰는지는 판정단과", "찬성 반대 표로 드러나요"},
            {"키와 시간", "재판장: 방향키로 자리", "5 넣고 빼기, 왼쪽 키 정함", "찬반과 판결: 4 6 고르고 5", "# 뽑힌 횟수, 0 소문, * 말 걸기", "시간이 다 되면 찬성하고", "판정단은 덜 의심스러운 순이에요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        for (int i = 0; i < ROUNDS; i++) {
            int x = cx - 69 + i * 28;
            Ui.pill(g, x, y, 26, 26, SPARE[i] > 0 ? Ui.RAISED : Ui.CARD);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "" + SIZE[i], x + 13, y + 7, TC);
        }
        return 30;
    }
}
