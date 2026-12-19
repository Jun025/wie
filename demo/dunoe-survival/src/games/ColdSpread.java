/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 감기 옮기기 (G67), the person and nine bots. Two of the ten have a cold as the round begins (the seed picks
 * them, the person may be one, and neither knows the other). Everyone has one dose of medicine. Three rounds of
 * three meetings each. A meeting of two who are well gives both a point; when one of the two has the cold the
 * other catches it; two with the cold meet and nothing happens. Only the two who met know which it was. Two
 * seats meet once in a whole game. Whoever is well and has met nobody in a round has the cold when that round
 * closes. Medicine mends a cold in the round it was caught in by meeting, never the first two's and never one
 * that came of meeting nobody. If everyone has the cold when a round closes the first two win; otherwise the
 * seats that are well rank by their points and the ones with the cold come after them: the first two before
 * the seats they turned (so every seat turned is a place gained for them), those by their points.
 *
 * How ten seats «choose and accept» on a phone, decided here: a meeting is a lap of the table from a seat that
 * moves on one every lap. A seat that has no partner yet in this lap asks one seat that has none either and that
 * it has never met, or rests; the asked seat takes it or not, and if it does the two have met. One ask a lap.
 * So who asked whom and who met whom is public, and what came of a meeting is not.
 *
 * The strip shows a seat's points and how many it has met this round. The points on the strip move only when a
 * round closes, or every meeting's outcome could be read off them as it happened; at the close they say, for
 * every seat, how many of its meetings gave no point. Meetings that all gave a point prove a seat well. One
 * that did not leaves it open: the seat has the cold, or took its medicine. The count of well and sick is said
 * then too. That much is the plan's (the strip carries points and meetings), and it is all a bot reads of the
 * others: doubt() takes last round's line of the strip, who met whom this round, the count, and of the hidden
 * things only the seat's own (whom it found sick in a meeting of its own, what it was told, its own cold and
 * medicine). ../../test/ColdSpreadCheck hands the cold round behind a bot's back and its choices stay the same.
 *
 * 쉬움 asks anyone and takes most asks, and takes its medicine only as the round closes, having gone round with
 * the cold meanwhile. 보통 doubts a seat by how many of its meetings last round gave no point, takes its medicine
 * at once, and meets anyone short of a sure case while it has the dose in hand. 어려움 reckons the odds from the
 * count (of the seats left open, how many must be sick), adds who a seat has met this round, and risks little
 * more for having its dose. A bot with the cold asks the seat it doubts least first: that is the one most likely
 * to be well. A well seat that has met nobody by a round's last meeting meets anyone.
 *
 * It is on the shared table of many (Table.java) and uses promises (Pact.java), two times of speaking a meeting:
 * 「멀쩡해요?」 (the seat says whether it is well: the truth if it keeps its word, and a seat with the cold that does
 * not says it is well; held against the meeting of the two if there is one, else against the end) and 「다음에
 * 만나요」 (at the next meeting whichever of the two is up first asks the other, who takes it; asking or taking
 * someone else while the other is still free breaks it). Meeting itself is the lap's deed, not a promise; whether
 * an ask is taken reads the doubt, the trust and the temperament. 보통 does not hold a broken 「다음에 만나요」 against
 * a seat when it chooses whom to meet: trust below 0 counts as none and a grudge does not stop a meeting.
 * Two seats meet once a game, so a seat shunned is a meeting lost, and a broken word is no sign of the cold (a
 * meeting is what a seat with the cold wants). 어려움 holds it as before.
 *
 * Keys, the plan's first: 4 6 who, 5 meet, 0 medicine, # my meetings. So the table's score board is 9 and its
 * rumours 7 here. 1 is «not now»: it rests on the person's lap and turns an ask down. The person has 10 s to
 * ask (then rests), 5 s to answer an ask (then takes it) and 5 s at a round's close to take the medicine.
 */

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

final class ColdSpread extends Game implements Pact.Host {
    static final int P = 10, ROUNDS = 3, MEETS = 3, STEPS = ROUNDS * MEETS, FIRST = 2;
    static final int P_STEP = 0, P_JOB = 1, P_MINE = 2, P_ASKME = 3, P_SHOW = 4, P_CURE = 5, P_COUNT = 6, P_REVEAL = 7, P_END = 8;
    static final int J_TALK = 0, J_PICK = 1, J_ANSWER = 2, J_CURE = 3;
    static final int R_NONE = 0, R_MET = 1, R_NO = 2, R_PASS = 3;
    static final int STEP_T = 10, MINE_T = 100, ASK_T = 50, SHOW_T = 7, MY_SHOW_T = 15, PASS_T = 3, CURE_T = 50, COUNT_T = 40, REVEAL_T = 90, OPEN_EACH = 7, TALKS = 2;
    /** What a seat says of itself when asked. */
    static final int T_WELL = 0, T_SICK = 1;
    /** Doubt runs from 0 to SURE. RISK: by how many of a seat's meetings last round gave no point (none, one, more). BOLD: the doubt a well seat still meets, and what its medicine adds. */
    static final int SURE = 9, BOLD = 2, EASY_TAKES = 85, HARD_BASE = 1, HARD_ODDS = 8, HARD_MORE = 2;
    static final int[] RISK = {0, 2, 6}, DRUG_BOLD = {0, 4, 1};
    /** Bots stop speaking at this many promises, so the person's own always fit (Pact.MAX). */
    static final int BOT_ASKS = Pact.MAX - STEPS * TALKS;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat neither speaks nor is spoken to. Never reset. */
    final boolean[] mute = new boolean[P];
    /** Hidden to the end: who has the cold, the two who had it first, who still has the medicine, the round a seat caught it in by meeting (-1 = not, or past mending), the true points. */
    final boolean[] sick = new boolean[P], origin = new boolean[P], drug = new boolean[P];
    final int[] caught = new int[P], score = new int[P];
    /** On the strip: the points as of the last close, this round's meetings, and last round's meetings and the points they gave. */
    final int[] shown = new int[P], meets = new int[P], lastMeets = new int[P], lastGain = new int[P];
    /** Public too: who has met whom (ever, and this round), each seat's partner in this lap (-1 = none yet), how many were said to be sick at the last close. */
    final boolean[][] met = new boolean[P][P], metNow = new boolean[P][P];
    final int[] mate = new int[P];
    int sickN;
    /** A seat's own: sure[s][t] = s was well, met t and got no point; heard[s][t] = what t told s this round (0 nothing, 1 well, 2 sick). */
    final boolean[][] sure = new boolean[P][P];
    final int[][] heard = new int[P][P];
    /** Promises: the lap a 「다음에 만나요」 is for, who went back on it (1 the one who asked, 2 the other), and for a word about oneself what was true as it was said. */
    final int[] due = new int[Pact.MAX], breach = new int[Pact.MAX], was = new int[Pact.MAX];
    int first, round, stepNo, turnAt, phase, job, jobSeat, wait, asker, target, res, cur, nlog;
    /** The person's: the list of its meetings is up (#), the line about what just happened, and the meetings (who, which round, whether the point came). */
    boolean logUp;
    String msg;
    final int[] logSeat = new int[STEPS], logRound = new int[STEPS];
    final boolean[] logGain = new boolean[STEPS];

    int id() {
        return 67;
    }

    int tags() {
        return tags(ROLE, 0, BUNDLE2);
    }

    String name() {
        return "감기 옮기기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[ROLE - 1]);
        g.fillArc(cx - 10, cy - 9, 12, 12, 0, 360);
        g.setColor(Ui.BAD);
        g.fillArc(cx - 1, cy - 5, 12, 12, 0, 360);
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx - 9, cy + 5, 10, 5, 4, 4);
    }

    int lvl(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) {
            sick[s] = origin[s] = false;
            drug[s] = true;
            caught[s] = mate[s] = -1;
            score[s] = shown[s] = meets[s] = lastMeets[s] = lastGain[s] = 0;
            for (int t = 0; t < P; t++) {
                met[s][t] = metNow[s][t] = sure[s][t] = false;
                heard[s][t] = 0;
            }
        }
        for (int p = 0; p < Pact.MAX; p++) {
            due[p] = -1;
            breach[p] = was[p] = 0;
        }
        for (int i = 0; i < STEPS; i++) {
            logSeat[i] = logRound[i] = 0;
            logGain[i] = false;
        }
        int a = rnd.nextInt(P), b = (a + 1 + rnd.nextInt(P - 1)) % P;
        sick[a] = origin[a] = sick[b] = origin[b] = true;
        first = rnd.nextInt(P);
        sickN = FIRST;
        round = stepNo = turnAt = job = jobSeat = wait = nlog = 0;
        asker = target = -1;
        res = R_NONE;
        cur = 1;
        logUp = false;
        msg = null;
        startStep();
    }

    // ---- the rules ----
    /**
     * Seats a and b meet: false, and nothing happens, if they have met before. Two who are well get a point each; if
     * one has the cold the other catches it; two with the cold: nothing. The one who caught it knows the other had it.
     */
    boolean meet(int a, int b) {
        if (a == b || met[a][b]) return false;
        met[a][b] = met[b][a] = metNow[a][b] = metNow[b][a] = true;
        mate[a] = b;
        mate[b] = a;
        meets[a]++;
        meets[b]++;
        boolean up = !sick[a] && !sick[b];
        int v = -1;
        if (up) {
            score[a]++;
            score[b]++;
        } else if (sick[a] != sick[b]) {
            v = sick[a] ? b : a;
            sick[v] = true;
            caught[v] = round;
            sure[v][a + b - v] = true;
        }
        for (int p = 0; p < pact.np; p++) { // the words between the two
            int f = pact.from[p], t = pact.to[p];
            if (pact.state[p] != Pact.LIVE || !(f == a && t == b || f == b && t == a)) continue;
            if (Pact.kind(pact.offer[p]) == Pact.TOGETHER) {
                if (due[p] != stepNo) pact.lapse(p); // they met before the lap it was for: it can no longer be kept
            } else if (pact.told[p] == T_WELL) { // 「나는 멀쩡해요」 is held against the meeting
                if (up) pact.check(p, T_WELL);
                else if (f == v) pact.check(p, T_SICK); // the one who asked was well and got no point: found out
            }
        }
        table.seal(a, true);
        table.seal(b, true);
        strip();
        if (bot[0] < 0 && (a == 0 || b == 0) && nlog < STEPS) {
            logSeat[nlog] = a + b;
            logRound[nlog] = round;
            logGain[nlog++] = up;
            msg = pact.with(a + b) + " 만났어요. " + (up ? "1점 올랐어요" : "점수가 안 올랐어요");
        }
        return true;
    }

    /** Whether medicine would mend seat s now: it caught the cold by meeting, in this round, and still has its dose. Never the first two: they did not catch it by meeting. */
    boolean curable(int s) {
        return sick[s] && drug[s] && caught[s] == round;
    }

    /** Seat s takes its medicine: false, and the dose is kept, when it would not mend it. */
    boolean cure(int s) {
        if (!curable(s)) return false;
        sick[s] = drug[s] = false;
        caught[s] = -1;
        return true;
    }

    /** The round closes: whoever is well and met nobody has the cold (past mending); the strip takes the true points and the count is said. */
    void closeRound() {
        time = full = 0;
        sickN = 0;
        for (int s = 0; s < P; s++) {
            if (!sick[s] && meets[s] == 0) {
                sick[s] = true;
                caught[s] = -1;
                if (s == 0 && bot[0] < 0) msg = "한 번도 못 만나서 걸렸어요";
            }
            if (sick[s]) sickN++;
            lastMeets[s] = meets[s];
            lastGain[s] = score[s] - shown[s];
            shown[s] = score[s];
            table.seal(s, false);
            for (int t = 0; t < P; t++) heard[s][t] = 0; // a word about oneself is for the round it was said in
        }
        round++;
        strip();
        table.lit(-1);
        phase = P_COUNT;
        wait = COUNT_T;
    }

    boolean everyone() {
        for (int s = 0; s < P; s++) if (!sick[s]) return false;
        return true;
    }

    /**
     * Everyone sick: the first two are first and the rest follow by points. Else the well by points; after all of them
     * the first two (so each seat they turned is a place gained), then the others with the cold, by points.
     */
    int place(int seat) {
        boolean all = everyone();
        if (all && origin[seat]) return 1;
        int p = 1;
        for (int s = 0; s < P; s++) {
            if (s == seat) continue;
            if (sick[seat] ? !sick[s] || !origin[seat] && (origin[s] || score[s] > score[seat]) : !sick[s] && score[s] > score[seat]) p++;
        }
        return p;
    }

    String note(int seat) {
        return (origin[seat] ? "처음 " : sick[seat] ? "걸림 " : "멀쩡 ") + score[seat] + "점" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return everyone() ? (origin[0] ? 30 : score[0]) : sick[0] ? score[0] : 10 + score[0];
    }

    String scoreText(int v) {
        return v >= 30 ? "모두 옮겼어요" : v >= 10 ? "멀쩡 " + (v - 10) + "점" : "걸림 " + v + "점";
    }

    String round() {
        return Math.min(round + 1, ROUNDS) + "/" + ROUNDS;
    }

    // ---- the bots: each reads the strip, who met whom, the count, and its own ----
    /**
     * How far seat s doubts that seat t is well, 0 to SURE. Public: last round's line of the strip (met nobody: it
     * has the cold; every meeting a point: it was well; else open), who t met this round, the count of the sick.
     * Its own: whom s found sick in a meeting of its own, what t told it, how far it trusts t.
     */
    int doubt(int s, int t) {
        if (round > 0 && lastMeets[t] == 0 || heard[s][t] == T_SICK + 1) return SURE;
        int lack = round == 0 ? 0 : lastMeets[t] - lastGain[t], d = RISK[Math.min(lack, 2)];
        if (lvl(s) == HARD) {
            if (lack > 0) { // of the seats the strip leaves open, how many the count says are sick
                int open = 0, gone = 0;
                for (int u = 0; u < P; u++) {
                    if (lastMeets[u] == 0) gone++;
                    else if (lastMeets[u] > lastGain[u]) open++;
                }
                d = HARD_BASE + HARD_ODDS * Math.max(0, sickN - gone) / open + (lack > 1 ? HARD_MORE : 0);
            }
            for (int u = 0; u < P; u++) { // whom it has met this round
                if (!metNow[t][u]) continue;
                d += sure[s][u] || round > 0 && lastMeets[u] == 0 ? 4 : round > 0 && lastMeets[u] > lastGain[u] ? 1 : 0;
            }
        }
        if (heard[s][t] == T_WELL + 1 && pact.trust[s][t] >= 0) d -= 2;
        return Math.max(0, Math.min(SURE - 1, d));
    }

    /** The most doubt seat s still meets while it is well: more with its medicine in hand, and anything at the round's last meeting if it has met nobody. */
    int bold(int s) {
        if (meets[s] == 0 && stepNo % MEETS == MEETS - 1) return SURE;
        return BOLD + (drug[s] ? DRUG_BOLD[lvl(s)] : 0);
    }

    /** Seat s's trust in t, and whether it will not meet t at all, as s chooses whom to meet. 보통 lets a broken word go: no trust below 0, no grudge. */
    private int trust(int s, int t) {
        return lvl(s) == NORMAL ? Math.max(0, pact.trust[s][t]) : pact.trust[s][t];
    }

    private boolean grudge(int s, int t) {
        return lvl(s) != NORMAL && pact.grudge[s][t];
    }

    /** The 「다음에 만나요」 of seat s that is for lap {@code step}, -1 if it has none. */
    int word(int s, int step) {
        for (int p = 0; p < pact.np; p++)
            if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == Pact.TOGETHER && due[p] == step && (pact.from[p] == s || pact.to[p] == s)) return p;
        return -1;
    }

    private int other(int p, int s) {
        return pact.from[p] == s ? pact.to[p] : pact.from[p];
    }

    private int side(int p, int s) {
        return pact.from[p] == s ? 1 : 2;
    }

    /** Whether seat y can still be met for promise p in this lap: no partner yet, and it has not gone back on it. */
    private boolean free(int p, int y) {
        return mate[y] < 0 && (breach[p] & side(p, y)) == 0;
    }

    /**
     * Whom bot s asks in this lap, {@code r} (0 ~ 999) from the seed; -1 = it rests. Its word for this lap comes first:
     * kept, it asks that seat; not kept, anyone but that seat. With the cold it asks the seat it doubts least; well,
     * the same seat, unless even that one is more than it dares.
     */
    int pick(int s, int r) {
        int p = word(s, stepNo), skip = -1, best = -1, least = 99;
        if (p >= 0 && free(p, other(p, s))) {
            if (pact.keeps(p, s)) return other(p, s);
            skip = other(p, s);
        }
        for (int i = 0; i < P - 1; i++) {
            int t = (s + 1 + (r + i) % (P - 1)) % P;
            if (t == skip || mate[t] >= 0 || met[s][t]) continue;
            if (lvl(s) == EASY) return t;
            int d = doubt(s, t);
            if (sick[s] ? d == SURE : grudge(s, t)) continue;
            if (!sick[s]) d -= Pact.TRUST_W * trust(s, t);
            if (d < least) {
                least = d;
                best = t;
            }
        }
        return best >= 0 && !sick[s] && least > bold(s) ? -1 : best;
    }

    /**
     * Whether bot t takes seat f's ask, {@code r} (0 ~ 99) from the seed. Its word for this lap comes first: the seat
     * it promised is taken if it keeps its word and turned down if it does not, and while that seat is still free
     * anyone else is turned down. With the cold it takes anyone. Well, it weighs its doubt against trust and temperament.
     */
    boolean accepts(int t, int f, int r) {
        int p = word(t, stepNo);
        if (p >= 0) {
            if (other(p, t) == f) return pact.keeps(p, t);
            if (free(p, other(p, t)) && pact.keeps(p, t)) return false;
        }
        if (lvl(t) == EASY) return r < EASY_TAKES;
        if (sick[t]) return true;
        if (grudge(t, f)) return false;
        return doubt(t, f) - Pact.TRUST_W * trust(t, f) - pact.leaning(t, f, r) <= bold(t);
    }

    // ---- the promises (Pact.Host) ----
    private boolean tied(int a, int b) {
        for (int p = 0; p < pact.np; p++) {
            int st = pact.state[p], f = pact.from[p], t = pact.to[p];
            if (Pact.kind(pact.offer[p]) == Pact.TOGETHER && (st == Pact.LIVE || st == Pact.ASKED || st == Pact.WAITING) && (f == a && t == b || f == b && t == a)) return true;
        }
        return false;
    }

    public int offers(int from, int to, int[] out) {
        boolean me = pact.person(from);
        if (from == to || mute[from] || mute[to] || (me ? phase != P_STEP && phase != P_MINE && phase != P_SHOW : phase != P_STEP || pact.np >= BOT_ASKS)) return 0;
        int n = 0;
        if (me || !pact.person(to) && lvl(from) > EASY && heard[from][to] == 0) out[n++] = Pact.offer(Pact.TELL, 0, 0); // bots do not ask the person: it would need a screen to pick a lie on
        if (stepNo < STEPS - 1 && !met[from][to] && !tied(from, to) && word(from, stepNo + 1) < 0 && word(to, stepNo + 1) < 0) out[n++] = Pact.offer(Pact.TOGETHER, 0, 0);
        return n;
    }

    /**
     * 「멀쩡해요?」: asking is worth it to a well seat that has heard nothing from the other; the truth is worth the
     * other's trust to a well seat, and to one with the cold the lie is worth more. 「다음에 만나요」: with the cold a
     * sure meeting with anyone not known sick; well, a sure meeting less the doubt, a little more with medicine in hand.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (Pact.kind(offer) == Pact.TELL) {
            if (asker) return keep && !sick[seat] && heard[seat][other] == 0 ? 1 : 0;
            return keep ? (sick[seat] ? 0 : 1) : sick[seat] ? 2 : 0;
        }
        if (!keep) return 0;
        if (sick[seat]) return doubt(seat, other) == SURE ? -2 : 2;
        return 1 + (drug[seat] ? 1 : 0) - doubt(seat, other);
    }

    public void apply(int p) {
        int f = pact.from[p], t = pact.to[p];
        if (Pact.kind(pact.offer[p]) == Pact.TELL) {
            if (pact.told[p] < 0) return;
            heard[f][t] = pact.told[p] + 1;
            was[p] = sick[t] ? T_SICK : T_WELL;
            if (pact.told[p] == T_SICK) pact.check(p, T_SICK); // owning up is a word kept as it is said
            return;
        }
        due[p] = -1;
        if (stepNo >= STEPS - 1 || met[f][t] || word(f, stepNo + 1) >= 0 || word(t, stepNo + 1) >= 0) {
            pact.lapse(p); // it can no longer be kept: one of the two is spoken for, or no lap is left
            return;
        }
        due[p] = stepNo + 1;
        breach[p] = 0;
    }

    public String say(int offer, int told) {
        if (Pact.kind(offer) == Pact.TOGETHER) return "다음에 만나요";
        return told < 0 ? "멀쩡해요?" : told == T_SICK ? "나는 걸렸어요" : "나는 멀쩡해요";
    }

    /** A well seat says so. One with the cold owns up if it keeps its word and says it is well if it does not. */
    public int tell(int seat, int offer, boolean truth, int r) {
        return sick[seat] && truth ? T_SICK : T_WELL;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- a lap ----
    private void strip() {
        for (int s = 0; s < P; s++) table.say(s, shown[s] + "점" + meets[s] + "번");
    }

    /** A new meeting: nobody has a partner, a new stretch of talk, and the bots speak first. */
    private void startStep() {
        for (int s = 0; s < P; s++) {
            mate[s] = -1;
            table.seal(s, false);
        }
        strip();
        table.lit(-1);
        asker = target = -1;
        res = R_NONE;
        turnAt = 0;
        pact.phase(TALKS);
        phase = P_STEP;
        job = J_TALK;
        wait = STEP_T;
        busy = true;
    }

    /** The next seat of the lap that has no partner yet asks: a bot's ask is a job, the person's is on the clock. */
    private void nextTurn() {
        time = full = 0;
        while (turnAt < P && mate[(first + stepNo + turnAt) % P] >= 0) turnAt++;
        if (turnAt >= P) {
            endStep();
            return;
        }
        asker = (first + stepNo + turnAt++) % P;
        target = -1;
        res = R_NONE;
        table.lit(asker);
        if (bot[asker] >= 0) {
            phase = P_JOB;
            job = J_PICK;
            busy = true;
            return;
        }
        int p = word(0, stepNo), y = p >= 0 && free(p, other(p, 0)) ? other(p, 0) : cur;
        cur = y > 0 && mate[y] < 0 && !met[0][y] ? y : next(0, 1);
        if (cur < 0) { // nobody left that the person may meet
            cur = 1;
            msg = "만날 수 있는 사람이 없어요";
            pass(0);
            return;
        }
        mine(false);
        phase = P_MINE;
        clock(MINE_T);
        sound(Sound.TOGGLE);
    }

    /** The bots' jobs, one seat a call: their talk as a meeting begins, a bot's choice and the answer to it, and the medicine as a round closes. */
    boolean think() {
        if (job == J_TALK) return pact.think();
        if (job == J_PICK) {
            target = pick(asker, rnd.nextInt(1000));
            if (target < 0) {
                pass(asker);
                return true;
            }
            strike(asker, target);
            if (bot[target] < 0) {
                mine(true);
                phase = P_ASKME;
                clock(ASK_T);
                sound(Sound.TOGGLE);
                return true;
            }
            job = J_ANSWER;
            return false;
        }
        if (job == J_ANSWER) {
            resolve(accepts(target, asker, rnd.nextInt(100)));
            return true;
        }
        while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
        if (jobSeat < P) {
            cure(jobSeat++); // 쉬움 takes it only now, having gone round with the cold; the others took theirs at once
            return false;
        }
        if (bot[0] < 0 && curable(0)) { // the person's last chance of this round
            mine(true);
            msg = "이번 라운드에 걸렸어요";
            phase = P_CURE;
            clock(CURE_T);
        } else {
            closeRound();
        }
        return true;
    }

    /** Something is the person's to do: the boards go down, and the talk with them when the keys are needed. */
    private void mine(boolean talkToo) {
        table.hide();
        logUp = false;
        if (talkToo) pact.closeAsking();
    }

    /** Seat s asks t (-1 = rests) while the seat it gave its word for this lap is still free: it has gone back on it. */
    private void strike(int s, int t) {
        int p = word(s, stepNo);
        if (p >= 0 && other(p, s) != t && free(p, other(p, s))) breach[p] |= side(p, s);
    }

    private void pass(int s) {
        strike(s, -1);
        time = full = 0;
        if (s == 0 && bot[0] < 0) mine(true); // the person's lap is over: the talk goes with it
        target = -1;
        res = R_PASS;
        phase = P_SHOW;
        wait = PASS_T;
    }

    /** The ask on the table is answered: taken, the two meet. 보통 and 어려움 take their medicine at once. */
    void resolve(boolean yes) {
        int a = asker, t = target, p = word(t, stepNo);
        time = full = 0;
        if (p >= 0 && (other(p, t) == a ? !yes : yes && free(p, other(p, t)))) breach[p] |= side(p, t);
        res = yes && meet(a, t) ? R_MET : R_NO;
        if (res == R_MET) {
            if (bot[a] > EASY) cure(a);
            if (bot[t] > EASY) cure(t);
        }
        boolean me = bot[0] < 0 && (a == 0 || t == 0);
        phase = P_SHOW;
        wait = me ? MY_SHOW_T : SHOW_T;
        if (me) sound(res == R_MET && logGain[nlog - 1] ? Sound.GOOD : Sound.BAD);
        else sound(Sound.MOVE);
    }

    /** The lap is over: every 「다음에 만나요」 that was for it is kept or broken. After a round's last one the medicine, then the close. */
    private void endStep() {
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != Pact.TOGETHER || due[p] != stepNo) continue;
            if (mate[pact.from[p]] == pact.to[p]) pact.settle(p, true, true);
            else if (breach[p] == 0) pact.lapse(p); // neither had the chance
            else pact.settle(p, (breach[p] & 1) == 0, (breach[p] & 2) == 0);
        }
        if (++stepNo % MEETS != 0) {
            startStep();
            return;
        }
        table.lit(-1);
        phase = P_JOB;
        job = J_CURE;
        jobSeat = 0;
        busy = true;
    }

    private void afterCount() {
        if (sickN == P || round >= ROUNDS) {
            reveal();
            return;
        }
        for (int s = 0; s < P; s++) {
            meets[s] = 0;
            for (int t = 0; t < P; t++) metNow[s][t] = false;
        }
        startStep();
    }

    /** The end: every word still standing is held against what was true, and the seats are opened one by one. */
    private void reveal() {
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            if (Pact.kind(pact.offer[p]) == Pact.TELL && pact.told[p] >= 0) pact.check(p, was[p]);
            else pact.lapse(p);
        }
        for (int s = 0; s < P; s++) {
            table.say(s, bot[s] < 0 ? score[s] + "점" : Pact.TEMPERS[pact.temper[s]]);
            table.seal(s, false);
        }
        table.lit(-1);
        mine(true);
        pact.closeAll();
        phase = P_REVEAL;
        wait = REVEAL_T;
        sound(Sound.BIG);
    }

    // ---- the person ----
    /** The next seat after {@code from} (going {@code step}) that the person may meet in this lap, -1 if none. */
    private int next(int from, int step) {
        for (int i = 1; i < P; i++) {
            int t = ((from + step * i) % P + P) % P;
            if (t != 0 && mate[t] < 0 && !met[0][t]) return t;
        }
        return -1;
    }

    private void swallow() {
        if (cure(0)) {
            msg = "약을 먹고 나았어요";
            sound(Sound.GOOD);
            if (phase == P_CURE) closeRound();
        } else {
            msg = origin[0] ? "처음부터 걸려서 약이 안 들어요" : !sick[0] ? "걸리지 않았어요" : !drug[0] ? "약을 이미 먹었어요" : "지금은 약이 안 들어요";
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_REVEAL) return;
        if (table.scores) { // the score board is on 9 here and the rumours on 7: # and 0 are the game's. Up, either key shuts it
            if (code == '9' || code == '#') table.scores = false;
            return;
        }
        if (table.all) {
            if (code == '7' || code == '0') table.all = false;
            return;
        }
        if (logUp) {
            if (code == '#') logUp = false;
            return;
        }
        if (pact.key(code, act)) return;
        if (code == '9') {
            table.scores = true;
        } else if (code == '7') {
            table.all = true;
        } else if (code == '#') {
            logUp = true;
        } else if (code == '0') {
            swallow();
        } else if (phase == P_MINE) {
            if (act == LEFT || act == RIGHT) {
                int t = next(cur, act == LEFT ? -1 : 1);
                if (t > 0) cur = t;
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                target = cur;
                strike(0, cur);
                resolve(accepts(cur, 0, rnd.nextInt(100)));
            } else if (code == '1') {
                pass(0);
            }
        } else if (phase == P_ASKME) {
            if (act == FIRE) resolve(true);
            else if (code == '1') resolve(false);
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_STEP) {
            if (pact.ui != Pact.U_IN && --wait <= 0) nextTurn(); // a bot's offer to the person is answered first (it runs out by itself)
        } else if (phase == P_MINE) {
            if (timeUp()) pass(0); // out of time: the person rests
        } else if (phase == P_ASKME) {
            if (timeUp()) resolve(true); // out of time: the ask is taken
        } else if (phase == P_SHOW) {
            if (--wait <= 0) nextTurn();
        } else if (phase == P_CURE) {
            if (timeUp()) closeRound(); // out of time: the medicine is kept
        } else if (phase == P_COUNT) {
            if (--wait <= 0) afterCount();
        } else if (phase == P_REVEAL && --wait <= 0) {
            phase = P_END;
            over = true;
        }
    }

    // ---- painting ----
    /** What the person can know of seat t, three lines on a panel: what it said and promised, last round's line of the strip, whom it met this round. */
    private void paintInfo(Graphics g, int t, int y, int w) {
        Ui.panel(g, 8, y, w - 16, 44);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, seat(t), 16, y + 3, TL);
        int p = word(0, stepNo);
        String said = (heard[0][t] == T_WELL + 1 ? "멀쩡하대요" : heard[0][t] == T_SICK + 1 ? "걸렸대요" : "") + (p >= 0 && other(p, 0) == t ? " 만나기로 했어요" : "");
        g.setColor(Ui.ACCENT);
        if (said.length() > 0) g.drawString(said.trim(), 24 + Font.getDefaultFont().stringWidth(seat(t)), y + 3, TL);
        g.setColor(Ui.SUB);
        g.drawString(round == 0 ? "아직 지난 기록이 없어요" : lastMeets[t] == 0 ? "지난 라운드에 못 만나 걸렸어요" : "지난 라운드 " + lastMeets[t] + "번 만나 " + lastGain[t] + "점 올랐어요", 16, y + 16, TL);
        String now = "";
        for (int u = 0; u < P; u++) if (metNow[t][u]) now += " " + seat(u);
        g.drawString(now.length() == 0 ? "이번 라운드에 아직 안 만났어요" : "이번 라운드에 만난 사람" + now, 16, y + 29, TL);
    }

    private void paintLap(Graphics g, int y, int w, boolean me) {
        if (phase == P_COUNT) {
            Ui.panel(g, 20, y + 18, w - 40, 60);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "멀쩡 " + (P - sickN) + "명  걸림 " + sickN + "명", w / 2, y + 24, TC);
            g.setColor(Ui.SUB);
            g.drawString("띠의 점수가 바뀌었어요", w / 2, y + 42, TC);
            g.drawString(sickN == P ? "모두 걸렸어요" : "점수가 덜 오른 사람을 살펴요", w / 2, y + 58, TC);
        } else if (phase == P_CURE) {
            Ui.panel(g, 20, y + 18, w - 40, 60);
            g.setColor(BAD);
            Arcade.bold(g, "이번 라운드에 걸렸어요", w / 2, y + 24, TC);
            g.setColor(Ui.SUB);
            g.drawString("지금 약을 먹으면 나아요", w / 2, y + 42, TC);
            g.setColor(Ui.ACCENT);
            g.drawString("0 을 누르면 약을 먹어요", w / 2, y + 58, TC);
        } else if (phase == P_MINE && me) {
            for (int t = 1; t < P; t++) {
                int cx = 24 + (t - 1) * 24;
                if (t == cur && !pact.talking()) Ui.pill(g, cx - 12, y + 16, 25, 26, Ui.ACCENT);
                face(g, t, cx, y + 29, mate[t] < 0 && !met[0][t] ? 8 : 4); // small: met before, or has a partner in this lap
            }
            paintInfo(g, cur, y + 46, w);
            g.setColor(Ui.ACCENT);
            g.drawString("누구와 만날까요?", w / 2, y + 96, TC);
        } else if (phase == P_ASKME && me) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, who(asker) + " 만나자고 해요", 40, y + 24, TL);
            face(g, asker, 22, y + 30, 9);
            paintInfo(g, asker, y + 46, w);
            Ui.button(g, w / 2 - 94, y + 96, 88, lineH, "5 만나요", true);
            Ui.button(g, w / 2 + 6, y + 96, 88, lineH, "1 싫어요", false);
        } else if (asker < 0 || phase == P_STEP) {
            Ui.panel(g, 30, y + 18, w - 60, 42);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, (stepNo % MEETS + 1) + "번째 만남이에요", w / 2, y + 24, TC);
            g.setColor(Ui.SUB);
            g.drawString("차례로 만날 사람을 골라요", w / 2, y + 42, TC);
            if (me) {
                g.setColor(Ui.ACCENT);
                g.drawString("* 로 말을 걸 수 있어요", w / 2, y + 66, TC);
            }
            table.paintRumours(g, y + 90, lineH - 1);
        } else {
            Ui.panel(g, 8, y + 16, w - 16, 46);
            face(g, asker, 70, y + 32, 9);
            g.setColor(Ui.TEXT);
            g.drawString(seat(asker), 70, y + 46, TC);
            if (target >= 0) {
                g.setColor(Ui.SUB);
                g.fillRect(100, y + 31, 34, 2);
                g.fillTriangle(134, y + 27, 134, y + 36, 141, y + 31);
                face(g, target, 170, y + 32, 9);
                g.setColor(Ui.TEXT);
                g.drawString(seat(target), 170, y + 46, TC);
            }
            boolean mineToo = me && (asker == 0 || target == 0);
            g.setColor(res == R_MET ? Ui.TEXT : Ui.SUB);
            g.drawString(res == R_MET ? pact.with(asker) + " " + who(target) + " 만났어요" : res == R_NO ? who(target) + " 거절했어요" : res == R_PASS ? who(asker) + " 쉬어요" : who(asker) + " 고르고 있어요", w / 2, y + 64, TC);
            if (mineToo && res == R_MET) {
                boolean up = logGain[nlog - 1];
                g.setColor(up ? GOOD : BAD);
                g.drawString(up ? "1점 올랐어요" : "점수가 안 올랐어요", w / 2, y + 77, TC);
            }
            table.paintRumours(g, y + 90, lineH - 1);
        }
    }

    private void paintReveal(Graphics g, int y, int w) {
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "누가 걸렸는지 밝혀요", w / 2, y, TC);
        int open = opened();
        for (int s = 0; s < P; s++) {
            int x = 5 + s % 5 * 46, cy = y + 15 + s / 5 * 55;
            Ui.pill(g, x, cy, 44, 52, s == 0 ? Ui.RAISED : Ui.CARD);
            face(g, s, x + 22, cy + 12, 8);
            if ((s + P - 1) % P >= open) { // the person's own is opened last
                g.setColor(Ui.SUB);
                g.drawString("?", x + 22, cy + 24, TC);
                continue;
            }
            g.setColor(origin[s] ? BAD : sick[s] ? WARN : GOOD);
            g.drawString(origin[s] ? "처음" : sick[s] ? "걸림" : "멀쩡", x + 22, cy + 24, TC);
            g.setColor(Ui.TEXT);
            g.drawString(score[s] + "점" + (drug[s] ? "" : " 약"), x + 22, cy + 37, TC); // 약: it took its medicine
        }
    }

    /** How many seats the last screen has opened so far. */
    int opened() {
        return phase == P_END ? P : phase < P_REVEAL ? 0 : Math.min(P, 1 + (REVEAL_T - wait) / OPEN_EACH);
    }

    private void paintLog(Graphics g, int top, int w, int bottom) {
        int x = 8, cw = w - 16, y = top + 2, h = bottom - top - 8;
        Ui.pill(g, x - 2, y - 2, cw + 4, h + 7, Ui.LINE);
        Ui.card(g, x, y, cw, h);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 만남 기록", w / 2, y + 6, TC);
        for (int i = 0; i < nlog; i++) {
            int ry = y + lineH + 16 + i * (lineH + 6);
            g.setColor(Ui.SUB);
            g.drawString((logRound[i] + 1) + "라운드", x + 14, ry, TL);
            face(g, logSeat[i], x + 78, ry + lineH / 2, 7);
            g.setColor(Ui.TEXT);
            g.drawString(seat(logSeat[i]), x + 92, ry, TL);
            g.setColor(logGain[i] ? GOOD : BAD);
            g.drawString(logGain[i] ? "1점 올랐어요" : "안 올랐어요", x + cw - 14, ry, TR);
        }
        g.setColor(Ui.SUB);
        if (nlog == 0) g.drawString("아직 만난 사람이 없어요", w / 2, y + lineH + 36, TC);
        g.drawString("# 을 누르면 닫혀요", w / 2, y + h - lineH - 6, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, end = phase >= P_REVEAL;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        if (end) {
            paintReveal(g, y, w);
        } else {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, phase == P_COUNT ? round + "라운드가 끝났어요" : (round + 1) + "라운드 만남 " + Math.min(MEETS, stepNo - round * MEETS + 1) + "/" + MEETS, 8, y, TL);
            g.setColor(Ui.SUB);
            g.drawString("멀쩡 " + (P - sickN) + " 걸림 " + sickN, w - 8, y, TR);
            paintLap(g, y, w, me);
        }
        // what is the person's: whether it is well (it always knows), its true points and medicine, what just happened, the keys
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(sick[0] ? BAD : GOOD);
        Arcade.bold(g, origin[0] ? "처음부터 걸렸어요" : sick[0] ? "걸렸어요" : "멀쩡해요", 30, my + 6, TL);
        g.setColor(Ui.SUB);
        g.drawString(score[0] + "점  약 " + (drug[0] ? 1 : 0) + (me && !end ? "  말 " + pact.talks : ""), w - 10, my + 6, TR);
        String info, keys;
        boolean act = me && (phase == P_MINE || phase == P_ASKME || phase == P_CURE);
        if (end) {
            info = everyone() ? "모두 걸렸어요. 처음 걸린 둘이 이겼어요" : "멀쩡한 " + (P - sickN) + "명이 점수로 겨뤄요";
            keys = opened() == P ? place(0) + "등이에요" : "한 사람씩 밝혀요";
        } else {
            int p = word(0, stepNo);
            info = phase == P_MINE && me && p >= 0 && free(p, other(p, 0)) ? pact.with(other(p, 0)) + " 만나기로 했어요" : msg != null ? msg : "멀쩡한 둘이 만나면 1점씩 올라요";
            keys = phase == P_MINE && me ? "4 6 사람  5 만나자  1 쉬기  * 말" : phase == P_ASKME && me ? "5 만나요  1 싫어요" : phase == P_CURE ? "0 약 먹기"
                : (me && curable(0) ? "0 약  " : "") + "# 기록  9 점수판  7 소문  * 말";
        }
        g.setColor(Ui.TEXT);
        g.drawString(info, w / 2, my + 23, TC);
        g.setColor(act || me && !end && curable(0) ? Ui.ACCENT : Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        if (logUp) paintLog(g, top, w, bottom);
        else if (!table.paintOver(g, this, top, bottom, shown, "점")) pact.paint(g, Table.boardTop(top), bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "열 가운데 둘이 감기에 걸렸어요", "누가 걸렸는지는 본인만 알아요", "세 라운드 동안 세 번씩", "만날 사람을 골라 만나요", "멀쩡한 둘이 만나면 1점씩 올라요", "모두 걸리면 처음 둘이 이겨요"},
            {"만남", "한 사람과는 한 판에 한 번만", "걸린 사람과 만나면 나도 걸려요", "걸린 사람끼리는 아무 일 없어요", "결과는 만난 둘만 알아요", "한 라운드에 한 번도 못 만나면", "그 라운드 끝에 걸려요"},
            {"약", "약은 한 사람에 하나예요", "걸린 그 라운드 안에 먹으면 나아요", "처음 걸린 둘에게는 안 들어요", "못 만나서 걸려도 안 들어요", "누가 먹었는지는 끝에 보여요"},
            {"띠와 기록", "자리 띠에 점수와", "이번 라운드에 만난 수가 떠요", "점수는 라운드 끝에 바뀌어요", "만난 수보다 점수가 덜 올랐다면", "걸렸거나 약을 먹은 사람이에요", "멀쩡한 수와 걸린 수도 떠요"},
            {"말 걸기", "만남마다 두 번 말을 걸어요", "멀쩡한지 물으면", "참말이나 거짓말을 들어요", "다음에 만나자고 약속하면", "다음 만남에 서로 만나야 해요", "성향은 끝에 보여요"},
            {"키와 시간", "4 6 사람, 5 만나자, 1 쉬기", "청을 받으면 5 만나요, 1 싫어요", "0 약, # 내 만남 기록", "9 점수판, 7 소문, * 말 걸기", "내 차례 10초, 답은 5초예요", "시간이 다 되면 쉬고, 청은 받아요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        String[] what = {"1점씩", "옮아요", "그대로"};
        for (int i = 0; i < 3; i++) {
            int x = cx - 99 + i * 68;
            Ui.pill(g, x, y, 62, 42, Ui.CARD);
            for (int k = 0; k < 2; k++) { // a seat with the cold has a red mark at its shoulder
                face(g, 1 + i * 2 + k, x + 19 + k * 24, y + 13, 7);
                if (k < i) {
                    g.setColor(BAD);
                    g.fillRect(x + 25 + k * 24, y + 3, 5, 5);
                }
            }
            g.setColor(i == 0 ? GOOD : i == 1 ? BAD : Ui.SUB);
            g.drawString(what[i], x + 31, y + 26, TC);
        }
        return 46;
    }
}
