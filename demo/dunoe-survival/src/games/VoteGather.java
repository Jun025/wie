/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 표 모으기 (G73), the person and nine bots. Two or three bots step forward as runners and the person chooses
 * whether to; everyone else is a voter. A runner has twenty chips. There are three stretches: in each a runner
 * hands chips to whoever is not running (which seat, how many), all of a stretch's chips arriving together as it
 * closes, and then the approvals come up: how many of the ten would vote for each runner if the vote were now.
 * While three or more runners stand, one may step back and is then neither first nor last. After the third
 * approvals everyone votes in secret, the runners too. Most votes is first; of the runners still standing the
 * fewest is last; level votes go by the last approvals (then the ones before, then the order the runners are
 * listed in). Between first and last everyone stands by how many of the winner's chips they hold: a voter's
 * chips of anyone else are worth nothing, and a runner holds none (one who stepped back, what it was handed
 * after that).
 *
 * It sits on the shared table of many (Table.java) and uses promises (Pact.java), one time of speaking a
 * stretch and one kind of word: a runner's 「나를 찍어 줘요」 to a voter, which a voter may offer on its own as
 * 「찍어 줄게요」. The vote is secret, so whether the word was kept only shows when the votes are opened.
 *
 * How a voter bot votes (leans): a word it keeps comes first, and the runner of a word it has decided to break
 * is the one it does not vote for. Else it weighs each runner (want): a chip is CHIP_W, and its temperament
 * goes on top. 의리형 adds LOYAL_W for the runner whose chips reached it first (the bigger gift, if two came in
 * the same stretch). 계산형 adds nothing: whoever gave the most. 눈치형 adds WIND_W for whoever leads the
 * last approvals. 변덕형 adds a number up to FICKLE_W that changes every time it is asked. Trust and a grudge
 * weigh in as well, and two runners weighed alike are told apart by the voter's own taste[][].
 *
 * What is hidden to the end: every temperament and taste, who handed whom how many chips (the giver and the
 * receiver know their own), what a runner has left, each seat's leaning and each vote. What is public: who
 * runs, who stepped back, the approvals, and what gets round of promises. A bot reads the public record, its
 * own chips (a runner its row of got[][], what it gave; a voter its column, what it holds) and its own
 * promises, nothing else (../../test/VoteGatherCheck changes the rest behind a bot's back).
 *   쉬움  hands out a third of its chips a stretch, each to a seat picked anyhow. Never steps back.
 *   보통  sets out to win FOCUS seats: two chips each to them and one to every other seat in the first
 *         stretch, nothing in the second, and everything it has left on those seats in the last, when nobody
 *         can answer it.
 *   어려움 opens with three chips on its FOCUS seats, so that its gift is the bigger first one, and reads the
 *         approvals against the seats that hold its chips: if fewer are with it than hold them, some of those
 *         seats go by chips (계산형, 변덕형), and it adds one each in the second stretch; if all came, it keeps
 *         its chips. The rest goes on those seats in the last stretch.
 * 보통 and 어려움 put the seats that have given them their word first, both when they open and when they pile
 * (a word counts as SWORN chips there), and step back as the last stretch closes if they trail every other
 * runner by STEP_BACK.
 *
 * Decided here, where the plan's G73 section leaves it open or the table of ten forces it: ten seats instead of
 * twelve, the two taken away being voters (the plan's own cut, kept as measured: VoteGatherCheck prints it); a
 * stretch's chips arrive together; the approvals count all ten, runners included, and are shown in tenths; the
 * last two runners standing cannot step back, so there is always a first and a last; a bot steps back only as
 * the last stretch closes; stepping back is two presses of 0, so the rumours are on 7; the person has 8 s to
 * choose to run (then what is lit, which starts on not running), 30 s a stretch as a runner (chips not handed
 * out go on to the next stretch, and are lost after the third) and 10 s to vote (then the runner the cursor is
 * on, which starts on whoever gave the person the most). The plan's 보통 bot piles its chips on the 계산형
 * seats in the last stretch; a bot cannot see who is 계산형, so it piles on the seats it opened on.
 */

import javax.microedition.lcdui.Graphics;

final class VoteGather extends Game implements Pact.Host {
    static final int P = 10, CHIPS = 20, STRETCHES = 3;
    static final int VOTER = 0, RUN = 1, GONE = 2;
    static final int P_ENTER = 0, P_GIVE = 1, P_POLL = 2, P_VOTE = 3, P_REVEAL = 4, P_END = 5;
    static final int J_TALK = 0, J_GIVE = 1, J_POLL = 2, J_VOTE = 3;
    /** Ticks. WATCH_T: a stretch the person only watches. HOLD_T: how long an open talk window may hold such a stretch back. */
    static final int ENTER_T = 80, GIVE_T = 300, WATCH_T = 60, HOLD_T = 100, POLL_T = 50, VOTE_T = 100;
    /** The last screen: a seat's vote every OPEN_EACH ticks, then (from TEMPERS_AT) the temperaments. */
    static final int REVEAL_T = 100, OPEN_EACH = 4, TEMPERS_AT = 60;
    static final int VOTE = Pact.VOTE;
    /** What a voter weighs: a chip, the first giver (의리형), the leader of the approvals (눈치형), the most a 변덕형 adds, a step of trust, a grudge. */
    static final int CHIP_W = 1, LOYAL_W = 4, WIND_W = 4, FICKLE_W = 6, TRUST_STEP = 2, GRUDGE = 20;
    /** The runner bots: how many seats 보통 and 어려움 set out to win, the chips such a seat gets in the first stretch (by level), how far behind everyone a bot steps back, what a seat's word counts for when the last chips are piled. */
    static final int FOCUS = 4, STEP_BACK = 3, SWORN = 2;
    static final int[] OPENING = {0, 2, 3};

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat makes and takes no promise. Never reset. */
    final boolean[] mute = new boolean[P];
    /** For the checks: whether a bot at seat 0 runs: -1 the seed says, 0 never, 1 always. Never reset. */
    int enter = -1;
    /** Public: what each seat is, the approvals after each stretch (a count of seats), how many are out, the order runners are listed in (and the last word on a tie). */
    final int[] role = new int[P], order = new int[P], rank = new int[P];
    final int[][] poll = new int[STRETCHES][P];
    int polls;
    /**
     * Hidden to the end, [runner][seat]: chips handed over, chips of the stretch that is open, the stretch a
     * runner's chips first reached a seat (from 1) and how many came then. What a runner has left; each seat's
     * leaning at the last approvals; each seat's vote; the votes counted.
     */
    final int[][] got = new int[P][P], now = new int[P][P], since = new int[P][P], opening = new int[P][P];
    final int[] left = new int[P], lean = new int[P], vote = new int[P], votes = new int[P];
    /** Hidden, [voter][runner]: which of two runners a voter takes when it weighs them alike. Only that voter reads its row. */
    final int[][] taste = new int[P][P];
    int stretch, phase, wait, hold, job, jobSeat, elected, last, quits;
    /** The person's: the seat chips go to, how many at a press, the runner in mind, the choice on the first screen. */
    int cur, amt, pick, choice;
    boolean touched, armed, judging, split;

    int id() {
        return 73;
    }

    int tags() {
        return tags(PACT, 0, BUNDLE2);
    }

    String name() {
        return "표 모으기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.RAISED);
        g.fillRect(cx - 11, cy + 8, 22, 3);
        g.setColor(Ui.KIND[PACT - 1]);
        g.fillRect(cx - 10, cy - 2, 5, 10);
        g.fillRect(cx - 3, cy - 10, 5, 18);
        g.fillRect(cx + 4, cy + 2, 5, 6);
        g.setColor(Ui.ACCENT); // a chip on the tallest bar
        g.fillArc(cx + 3, cy - 11, 8, 8, 0, 360);
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) order[s] = s;
        for (int i = P - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        int bots = 2 + rnd.nextInt(2);
        boolean wish = rnd.nextInt(2) == 0;
        for (int s = 0; s < P; s++) {
            role[s] = VOTER;
            left[s] = lean[s] = vote[s] = votes[s] = 0;
            for (int o = 0; o < P; o++) {
                got[s][o] = now[s][o] = since[s][o] = opening[s][o] = 0;
                taste[s][o] = rnd.nextInt(1000);
            }
        }
        for (int i = 0, k = 0; i < P && k < bots; i++) if (order[i] != 0) {
            role[order[i]] = RUN;
            k++;
        }
        for (int i = P - 1; i > 0; i--) { // the order runners are listed in is drawn apart from who runs
            int j = rnd.nextInt(i + 1), t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        for (int s = 0; s < P; s++) rank[order[s]] = s;
        for (int k = 0; k < STRETCHES; k++) for (int s = 0; s < P; s++) poll[k][s] = 0;
        polls = stretch = wait = hold = job = jobSeat = quits = cur = choice = 0;
        amt = 1;
        elected = last = pick = -1;
        touched = armed = judging = split = false;
        if (bot[0] >= 0) {
            decide(enter < 0 ? wish : enter == 1);
        } else {
            phase = P_ENTER;
            label();
            clock(ENTER_T);
        }
    }

    // ---- what is counted ----
    int standing() {
        int n = 0;
        for (int s = 0; s < P; s++) if (role[s] == RUN) n++;
        return n;
    }

    /** Whether runner a is ahead of runner b in what everyone has seen: the last approvals, then the ones before, then the order they are listed in. */
    boolean ahead(int a, int b) {
        for (int k = polls - 1; k >= 0; k--) if (poll[k][a] != poll[k][b]) return poll[k][a] > poll[k][b];
        return rank[a] < rank[b];
    }

    /** The runner who leads the approvals, -1 before the first. */
    int lead() {
        int best = -1;
        for (int x = 0; x < P && polls > 0; x++) if (role[x] == RUN && (best < 0 || ahead(x, best))) best = x;
        return best;
    }

    /** Of the runners standing, the one whose chips reached seat v first: the bigger gift if two came in the same stretch. -1 = none has. */
    int first(int v) {
        int best = -1;
        for (int x = 0; x < P; x++) {
            if (role[x] != RUN || since[x][v] == 0) continue;
            if (best < 0 || since[x][v] < since[best][v] || since[x][v] == since[best][v] && (opening[x][v] > opening[best][v] || opening[x][v] == opening[best][v] && taste[v][x] > taste[v][best])) best = x;
        }
        return best;
    }

    /** Of the runners standing, the one seat v holds the most chips of. */
    int most(int v) {
        int best = -1;
        for (int x = 0; x < P; x++) if (role[x] == RUN && x != v && (best < 0 || got[x][v] > got[best][v] || got[x][v] == got[best][v] && ahead(x, best))) best = x;
        return best;
    }

    /** The votes are counted: most is first, of the runners standing the fewest is last, level votes go by the approvals. Words to vote are kept or broken by it. */
    void count() {
        time = full = 0;
        closeTalk();
        for (int s = 0; s < P; s++) votes[s] = 0;
        for (int s = 0; s < P; s++) votes[vote[s]]++;
        elected = last = -1;
        split = false;
        for (int x = 0; x < P; x++) if (role[x] == RUN && (elected < 0 || votes[x] > votes[elected] || votes[x] == votes[elected] && ahead(x, elected))) elected = x;
        for (int x = 0; x < P; x++) {
            if (role[x] != RUN || x == elected) continue;
            if (votes[x] == votes[elected]) split = true;
            if (last < 0 || votes[x] < votes[last] || votes[x] == votes[last] && ahead(last, x)) last = x;
        }
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            boolean kept = vote[voterOf(p)] == runnerOf(p);
            pact.settle(p, pact.from[p] == runnerOf(p) || kept, pact.to[p] == runnerOf(p) || kept);
        }
        table.scores = table.all = false; // no key is heard from here on: a board left up would hide the last screen
        table.lit(elected);
        phase = P_REVEAL;
        wait = REVEAL_T;
        sound(Sound.BIG);
    }

    private int worth(int s) {
        return s == elected ? 1000 : s == last ? -1 : elected < 0 ? 0 : got[elected][s];
    }

    /** The winner first and the last runner last; everyone between by the chips of the winner they hold. */
    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (worth(s) > worth(seat)) p++;
        return p;
    }

    String note(int seat) {
        String t = role[seat] == GONE ? "물러남" : role[seat] == RUN ? "표 " + votes[seat] : "칩 " + (elected < 0 ? 0 : got[elected][seat]);
        return bot[seat] < 0 ? t : t + " " + Pact.TEMPERS[pact.temper[seat]];
    }

    int score() {
        return P + 1 - place(0);
    }

    String scoreText(int v) {
        return (P + 1 - v) + "등";
    }

    String round() {
        return phase == P_ENTER ? null : (stretch + 1) + "/" + STRETCHES;
    }

    String soft() {
        return giving() && time > 0 && !pact.talking() && !table.scores && !table.all ? "구간 끝" : null;
    }

    // ---- a stretch ----
    /** The strip: a runner's approval (나섬 before the first), who stepped back, and on the others what the person has handed them. */
    private void label() {
        boolean mine = bot[0] < 0 && role[0] == RUN;
        for (int s = 0; s < P; s++) {
            int n = got[0][s] + now[0][s];
            table.say(s, role[s] == GONE ? "물러남" : role[s] == RUN ? (polls > 0 ? poll[polls - 1][s] * 10 + "%" : "나섬") : mine && n > 0 ? n + "개" : null);
        }
    }

    private void decide(boolean run) {
        if (run) role[0] = RUN;
        for (int s = 0; s < P; s++) left[s] = role[s] == RUN ? CHIPS : 0;
        startStretch();
    }

    private boolean giving() {
        return bot[0] < 0 && role[0] == RUN && phase == P_GIVE;
    }

    private void startStretch() {
        armed = false;
        if (role[cur] == RUN) cur = step(cur, 1, false);
        amt = Math.max(1, Math.min(amt, left[0]));
        label();
        time = full = 0;
        phase = P_GIVE;
        wait = WATCH_T;
        hold = HOLD_T;
        pact.phase(1);
        job = J_TALK;
        busy = true;
    }

    private void closeTalk() {
        if (pact.ui == Pact.U_IN) pact.state[pact.uP] = Pact.OFF; // an offer nobody answered
        if (pact.ui != Pact.U_SAY) pact.ui = Pact.U_NONE;
    }

    /** The stretch closes: the runner bots hand out their chips or step back (a job), then everyone's leaning is asked. */
    private void close() {
        closeTalk();
        armed = false;
        time = full = 0;
        job = J_GIVE;
        jobSeat = 0;
        busy = true;
    }

    /** Runner r steps back: neither first nor last from here on. A word about its votes falls away. */
    void quit(int r) {
        role[r] = GONE;
        quits++;
        for (int p = 0; p < pact.np; p++) {
            int st = pact.state[p];
            if (runnerOf(p) != r || st != Pact.LIVE && st != Pact.WAITING && st != Pact.ASKED) continue;
            if (pact.ui == Pact.U_IN && pact.uP == p) pact.ui = Pact.U_NONE;
            pact.state[p] = Pact.OFF;
        }
        table.rumour(who(r) + " 물러났어요");
        label();
        sound(Sound.BAD);
    }

    /** The chips of the stretch arrive, all at once. */
    void deliver() {
        for (int x = 0; x < P; x++) for (int v = 0; v < P; v++) {
            if (now[x][v] == 0) continue;
            if (since[x][v] == 0) {
                since[x][v] = stretch + 1;
                opening[x][v] = now[x][v];
            }
            got[x][v] += now[x][v];
            now[x][v] = 0;
        }
    }

    /** The approvals of the stretch come up: only how many lean to each runner. */
    void publish() {
        for (int s = 0; s < P; s++) poll[stretch][s] = 0;
        for (int s = 0; s < P; s++) poll[stretch][lean[s]]++;
        polls = stretch + 1;
        label();
        phase = P_POLL;
        wait = POLL_T;
        sound(Sound.TOGGLE);
    }

    private void startVote() {
        closeTalk();
        phase = P_VOTE;
        job = J_VOTE;
        jobSeat = 0;
        busy = true;
    }

    private int opened() {
        return phase == P_END ? P : Math.min(P, (REVEAL_T - wait + OPEN_EACH - 1) / OPEN_EACH);
    }

    private boolean tempersOut() {
        return phase == P_END || REVEAL_T - wait > TEMPERS_AT;
    }

    // ---- a voter ----
    int runnerOf(int p) {
        return Pact.a(pact.offer[p]) == 0 ? pact.from[p] : pact.to[p];
    }

    int voterOf(int p) {
        return Pact.a(pact.offer[p]) == 0 ? pact.to[p] : pact.from[p];
    }

    /** What runner x is worth to voter v: the chips v holds of it, and v's temperament on top. {@code r} is 0 ~ 99 from the seed, for 변덕형. */
    int want(int v, int x, int r) {
        int w = CHIP_W * got[x][v] + TRUST_STEP * pact.trust[v][x] - (pact.grudge[v][x] ? GRUDGE : 0), t = pact.temper[v];
        if (t == Pact.LOYAL && first(v) == x) w += LOYAL_W;
        else if (t == Pact.WIND && lead() == x) w += WIND_W;
        else if (t == Pact.FICKLE) w += (r + 37 * x) % FICKLE_W;
        return w;
    }

    /** The runner voter v goes to with no word given, the runners of {@code barred} (a bit a seat) left out. */
    int bare(int v, int r, int barred) {
        int best = -1, top = 0;
        for (int x = 0; x < P; x++) {
            if (role[x] != RUN || x == v || (barred >> x & 1) != 0) continue;
            int w = want(v, x, r);
            if (best < 0 || w > top || w == top && taste[v][x] > taste[v][best]) {
                best = x;
                top = w;
            }
        }
        return best < 0 && barred != 0 ? bare(v, r, 0) : best;
    }

    private boolean keepsWord(int p, int s) {
        judging = true;
        boolean k = pact.keeps(p, s);
        judging = false;
        return k;
    }

    /** The runner voter v votes for now. A word it keeps binds it; the runner of a word it breaks is the one it does not vote for. */
    int leans(int v, int r) {
        int barred = 0;
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || voterOf(p) != v || role[runnerOf(p)] != RUN) continue;
            if (keepsWord(p, v)) return runnerOf(p);
            barred |= 1 << runnerOf(p);
        }
        return bare(v, r, barred);
    }

    /** The person's leaning: the runner marked with 4 6, else whoever gave the person the most. */
    private int mind() {
        if (touched && pick >= 0 && role[pick] == RUN) return pick;
        touched = false;
        return pick = most(0);
    }

    // ---- the runner bots: each reads the approvals, who runs, its own row of got[][] and what it has left ----
    /** Whether seat v has given runner r its word and the word stands. */
    boolean sworn(int r, int v) {
        for (int p = 0; p < pact.np; p++) if (pact.state[p] == Pact.LIVE && runnerOf(p) == r && voterOf(p) == v) return true;
        return false;
    }

    /** Whether runner r steps back as the last stretch closes: when it trails every other runner by STEP_BACK. Never one of the last two standing, never 쉬움. */
    boolean quits(int r) {
        if (bot[r] == EASY || polls == 0 || stretch < STRETCHES - 1 || standing() < 3) return false;
        for (int x = 0; x < P; x++) if (role[x] == RUN && x != r && !ahead(x, r)) return false; // not behind everyone
        return poll[polls - 1][lead()] - poll[polls - 1][r] >= STEP_BACK;
    }

    /**
     * The chips runner r hands out as the stretch closes, into {@code out} a seat. {@code rn} is 0 ~ 999 from the
     * seed: the seat it starts from.
     */
    void share(int r, int rn, int[] out) {
        int[] to = new int[P];
        int n = 0, have = left[r];
        for (int pass = 0; pass < 2; pass++) for (int k = 0; k < P; k++) { // the seats that gave it their word come first
            int v = (k + rn) % P;
            out[v] = 0;
            if (role[v] != RUN && sworn(r, v) == (pass == 0)) to[n++] = v;
        }
        if (bot[r] == EASY) { // evenly: a third of them a stretch, each to a seat picked anyhow
            int give = stretch == STRETCHES - 1 ? have : have / (STRETCHES - stretch);
            for (int i = 0, x = rn; i < give; i++, x = x * 31 + 7 & 0xFFFF) out[to[x % n]]++;
            return;
        }
        if (stretch == 0) { // the seats it sets out to win get the bigger gift first; 보통 leaves a chip with the others
            for (int i = 0; i < n; i++) out[to[i]] = i < FOCUS ? OPENING[bot[r]] : bot[r] == NORMAL ? 1 : 0;
            return;
        }
        if (stretch < STRETCHES - 1) { // 어려움: fewer are with it than hold its chips, so some of them go by chips: one more each
            int held = 0;
            for (int i = 0; i < n; i++) if (got[r][to[i]] > 0) held++;
            for (int i = 0; i < n && bot[r] == HARD && poll[polls - 1][r] - 1 < held; i++) if (got[r][to[i]] > 0 && have-- > 0) out[to[i]] = 1;
            return;
        }
        int seats = Math.min(n, FOCUS); // the last stretch, when nobody can answer: everything on the seats that hold the most of its chips, a word given counting as SWORN chips
        int[] w = new int[P];
        for (int i = 0; i < n; i++) w[to[i]] = got[r][to[i]] + (sworn(r, to[i]) ? SWORN : 0);
        for (int k = 0; k < seats; k++) {
            int best = -1;
            for (int i = 0; i < n; i++) if (out[to[i]] == 0 && (best < 0 || w[to[i]] > w[best])) best = to[i];
            out[best] = (have + seats - 1 - k) / seats;
        }
    }

    /** The bots' work, one seat a call: their promises as a stretch opens, each runner's chips as it closes, each leaning, each vote. */
    boolean think() {
        if (job == J_TALK) {
            if (!pact.think()) return false;
            if (giving()) clock(GIVE_T);
            return true;
        }
        if (job == J_GIVE) {
            while (jobSeat < P && (role[jobSeat] != RUN || bot[jobSeat] < 0)) jobSeat++;
            if (jobSeat < P) {
                int r = jobSeat++, rn = rnd.nextInt(1000);
                if (quits(r)) {
                    quit(r);
                } else {
                    int[] out = new int[P];
                    share(r, rn, out);
                    for (int v = 0; v < P; v++) {
                        now[r][v] += out[v];
                        left[r] -= out[v];
                    }
                }
                return false;
            }
            deliver();
            job = J_POLL;
            jobSeat = 0;
            return false;
        }
        if (job == J_POLL) {
            while (jobSeat < P) {
                int s = jobSeat++;
                if (role[s] == RUN) {
                    lean[s] = s;
                } else if (bot[s] < 0) {
                    lean[s] = mind();
                } else {
                    lean[s] = leans(s, rnd.nextInt(100));
                    return false;
                }
            }
            publish();
            return true;
        }
        while (jobSeat < P) {
            int s = jobSeat++;
            if (bot[s] < 0 && role[s] != RUN) continue; // the person votes with a key
            vote[s] = role[s] == RUN ? s : leans(s, rnd.nextInt(100));
            table.seal(s, true);
            if (role[s] != RUN) return false;
        }
        if (bot[0] < 0 && role[0] != RUN) {
            pick = mind();
            clock(VOTE_T);
        } else {
            count();
        }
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

    /** While the stretches run: a runner asks a seat that is not running for its vote, such a seat offers a runner its vote. */
    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to] || phase != P_GIVE && phase != P_POLL || (role[from] == RUN) == (role[to] == RUN) || tied(from, to)) return 0;
        out[0] = Pact.offer(VOTE, role[from] == RUN ? 0 : 1, 0);
        return 1;
    }

    /**
     * When the game asks whether a voter keeps its word (judging): keeping gains where it would have voted so
     * anyway. When a word is asked for or offered: a runner is glad of any vote; a voter gives its word to the
     * runner it holds the most chips of, thinks about one it holds fewer of, and not twice.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (judging) return (bare(seat, 50, 0) == other) == keep ? 1 : 0;
        if (!keep) return 0;
        if ((Pact.a(offer) == 1) != asker) return 1; // the runner of the two
        int mine = got[other][seat], best = 0;
        for (int x = 0; x < P; x++) if (role[x] == RUN && x != other) best = Math.max(best, got[x][seat]);
        int g = mine > best ? 2 : mine == best ? (mine > 0 ? 1 : -1) : mine > 0 ? 0 : -2;
        for (int p = 0; p < pact.np; p++) if (pact.state[p] == Pact.LIVE && voterOf(p) == seat && runnerOf(p) != other) g -= 3;
        return g;
    }

    public void apply(int p) {}

    public String say(int offer, int told) {
        return Pact.a(offer) == 0 ? "나를 찍어 줘요" : "찍어 줄게요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- the person ----
    /** The next seat from {@code s} going {@code by}: a runner standing, or a seat chips may go to. */
    private int step(int s, int by, boolean runner) {
        for (int k = 1; k <= P; k++) {
            int t = ((s + by * k) % P + P) % P;
            if ((role[t] == RUN) == runner && (t != 0 || !runner)) return t;
        }
        return s;
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_REVEAL) return;
        if (table.scores) {
            if (code == '#') table.scores = false;
            return;
        }
        if (table.all) { // the rumours are on 7 here: 0 steps back. Up, either key shuts them
            if (code == '7' || code == '0') table.all = false;
            return;
        }
        if (pact.key(code, act)) return;
        boolean again = armed;
        armed = false;
        if (code == '#') {
            table.scores = true;
        } else if (code == '7') {
            table.all = true;
        } else if (phase == P_ENTER) {
            if (act == LEFT || act == RIGHT) choice = act == LEFT ? 0 : 1;
            else if (act == FIRE) decide(choice == 1);
        } else if (giving() && time > 0) {
            if (code == '0') {
                if (standing() < 3) return; // the last two standing stay
                if (again) {
                    quit(0);
                    close();
                } else {
                    armed = true;
                }
            } else if (act == SOFT) {
                close();
            } else if (act == LEFT || act == RIGHT) {
                cur = step(cur, act == LEFT ? -1 : 1, false);
            } else if (act == UP || act == DOWN) {
                amt = Math.max(1, Math.min(left[0], amt + (act == UP ? 1 : -1)));
            } else if (act == FIRE && left[0] > 0) {
                int n = Math.min(amt, left[0]);
                now[0][cur] += n;
                left[0] -= n; // a person's hand cannot give what it does not hold
                amt = Math.max(1, Math.min(amt, left[0]));
                label();
                sound(Sound.MOVE);
            }
        } else if (role[0] != RUN && (act == LEFT || act == RIGHT) && (phase != P_VOTE || time > 0)) {
            pick = step(pick < 0 ? 0 : pick, act == LEFT ? -1 : 1, true);
            touched = true;
        } else if (phase == P_VOTE && time > 0 && act == FIRE) {
            cast();
        }
    }

    private void cast() {
        vote[0] = pick;
        table.seal(0, true);
        count();
    }

    void tick() {
        pact.tick();
        if (phase == P_ENTER) {
            if (timeUp()) decide(choice == 1); // out of time: what is lit
        } else if (phase == P_GIVE) {
            if (giving()) {
                if (timeUp()) close(); // out of time: the chips not handed out stay with the person
            } else if (pact.talking() && hold > 0) {
                hold--; // the talk is heard out first, for a while
            } else if (--wait <= 0) {
                close();
            }
        } else if (phase == P_POLL) {
            if (--wait > 0) return;
            if (stretch == STRETCHES - 1) {
                startVote();
            } else {
                stretch++;
                startStretch();
            }
        } else if (phase == P_VOTE) {
            if (timeUp()) cast(); // out of time: the runner the cursor is on
        } else if (phase == P_REVEAL) {
            wait--;
            boolean tempers = tempersOut();
            for (int s = 0; s < opened(); s++) {
                table.seal(s, false);
                table.say(s, tempers && bot[s] >= 0 ? Pact.TEMPERS[pact.temper[s]] : seat(vote[s]));
            }
            if (wait <= 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    // ---- painting ----
    /** "곰이에요" / "토끼예요" / "나예요". */
    private String is(int s) {
        String n = seat(s);
        return n + ((n.charAt(n.length() - 1) - 0xAC00) % 28 != 0 ? "이에요" : "예요");
    }

    private void options(Graphics g, int y, int w, String a, String b) {
        for (int i = 0; i < 2; i++) {
            boolean on = choice == i;
            Ui.pill(g, w / 2 - 82 + i * 84, y - 2, 80, lineH + 3, on ? Ui.ACCENT : Ui.RAISED);
            g.setColor(on ? Ui.INK : Ui.TEXT);
            g.drawString(i == 0 ? a : b, w / 2 - 42 + i * 84, y, TC);
        }
    }

    private void paintBoard(Graphics g, int y, int w, boolean me) {
        boolean holds = me && role[0] != RUN && phase != P_ENTER;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, phase == P_ENTER ? "누가 나서나요" : phase == P_VOTE ? "마지막 표" : (stretch + 1) + "구간", 8, y, TL);
        g.setColor(Ui.ACCENT);
        Arcade.bold(g, "나선 사람 " + standing() + "명", w - 8, y, TR);
        StringBuffer names = new StringBuffer();
        int named = 0;
        for (int i = 0, row = 0; i < P; i++) { // the runners, in the order they are listed: the approval as a bar, and the chips the person holds of each
            int x = order[i];
            if (role[x] == VOTER) continue;
            int ry = y + 15 + row++ * 15;
            if (holds && x == pick && role[x] == RUN) Ui.pill(g, 4, ry - 1, w - 8, 14, Ui.RAISED);
            face(g, x, 14, ry + 6, 6);
            if (role[x] == GONE) {
                g.setColor(Ui.FAINT);
                g.drawString(seat(x), 26, ry, TL);
                g.drawString("물러났어요", 64, ry, TL);
                continue;
            }
            if (x != 0) {
                names.append(names.length() > 0 ? ", " : "").append(seat(x));
                named = x;
            }
            g.setColor(x == 0 ? Ui.ACCENT : Ui.TEXT);
            g.drawString(seat(x), 26, ry, TL);
            if (polls > 0) {
                Ui.bar(g, 64, ry + 3, 86, poll[polls - 1][x], P, x == 0 ? Ui.ACCENT : tint());
                g.setColor(Ui.TEXT);
                g.drawString(poll[polls - 1][x] * 10 + "%", 182, ry, TR);
            }
            if (holds) {
                g.setColor(Ui.SUB);
                g.drawString("내 칩 " + got[x][0], w - 8, ry, TR);
            }
        }
        String a, b;
        int color = Ui.TEXT;
        if (phase == P_ENTER) {
            a = names.toString().substring(0, names.length() - seat(named).length()) + who(named) + " 나서요";
            b = "나서면 칩 스무 개로 표를 모아요";
        } else if (phase == P_GIVE) {
            a = me && role[0] == RUN ? "뽑는 사람에게 칩을 나눠 줘요" : "나선 사람들이 칩을 나눠 줘요";
            b = me && role[0] == RUN ? (stretch == STRETCHES - 1 ? "마지막 구간이라 남기면 못 써요" : "남긴 칩은 다음 구간에 써요") : me && pact.talks > 0 ? "* 로 말을 걸 수 있어요" : "준 칩은 받은 사람만 알아요";
        } else if (phase == P_POLL) {
            a = (stretch + 1) + "구간 지지율이 나왔어요";
            b = "지금 표를 하면 찍겠다는 사람 수예요";
            color = Ui.ACCENT;
        } else {
            a = "모두 몰래 표를 내요";
            b = "뽑힌 사람의 칩만 점수가 돼요";
        }
        g.setColor(color);
        g.drawString(a, w / 2, y + 78, TC);
        g.setColor(Ui.SUB);
        g.drawString(b, w / 2, y + 91, TC);
        if (table.rumours() > 0) g.drawString(table.rumour(table.rumours() - 1), w / 2, y + 104, TC);
    }

    private void paintReveal(Graphics g, int y, int w) {
        int open = opened(), n = standing(), cw = (w - 8) / n, per = (cw - 5) / 13;
        boolean done = open >= P;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "표를 열어요", w / 2, y, TC);
        for (int i = 0, col = 0; i < P; i++) { // a column a runner: its votes so far, and the faces of who cast them
            int x = order[i];
            if (role[x] != RUN) continue;
            int cx = 4 + col++ * cw, cnt = 0;
            boolean won = done && x == elected;
            Ui.pill(g, cx + 1, y + 15, cw - 2, 74, won ? Ui.RAISED : Ui.CARD);
            face(g, x, cx + 14, y + 28, 8);
            for (int s = 0; s < open; s++) if (vote[s] == x) {
                face(g, s, cx + 9 + cnt % per * 13, y + 48 + cnt / per * 13, 5);
                cnt++;
            }
            g.setColor(won ? Ui.ACCENT : done && x == last ? Ui.BAD : Ui.TEXT);
            g.drawString(cnt + "표", cx + cw - 6, y + 21, TR);
        }
        g.setColor(done ? Ui.TEXT : Ui.SUB);
        g.drawString(done ? who(elected) + " 뽑혔어요" + (split ? ", 지지율로 갈랐어요" : "") : "누가 누구를 찍었는지 열어요", w / 2, y + 92, TC);
        g.setColor(Ui.SUB);
        g.drawString(done ? "꼴찌는 " + is(last) : "성향도 곧 밝혀요", w / 2, y + 105, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && !pact.talking();
        table.paint(g, top);
        if (mine && giving() && time > 0) {
            int[] c = table.cell(cur, top);
            g.setColor(Ui.ACCENT);
            frame(g, c[0], c[1], c[2], c[3], 2);
        }
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        if (phase >= P_REVEAL) paintReveal(g, y, w);
        else paintBoard(g, y, w, me);
        // what is the person's: what it is, its chips, what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, phase == P_ENTER ? "나설지 골라요" : role[0] == RUN ? "나는 나선 사람이에요" : role[0] == GONE ? "나는 물러났어요" : "나는 뽑는 사람이에요", 30, my + 6, TL);
        if (me && (phase == P_GIVE || phase == P_POLL)) {
            g.setColor(Ui.SUB);
            g.drawString("말 " + pact.talks + "번", w - 10, my + 6, TR);
        }
        String info = null, keys;
        boolean lit = me && phase < P_REVEAL && time > 0;
        if (phase >= P_REVEAL) {
            boolean done = opened() >= P;
            info = !done ? "표를 하나씩 열어요" : role[0] == RUN ? "내가 받은 표는 " + votes[0] + "표예요" : "뽑힌 사람의 칩이 " + got[elected][0] + "개예요";
            keys = done ? place(0) + "등이에요" : "뽑힌 사람의 칩만 점수예요";
        } else if (me && phase == P_ENTER) {
            options(g, my + 23, w, "4 안 나서요", "6 나서요");
            keys = "4 6 고르기  5 정하기";
        } else if (me && giving() && time > 0) {
            info = left[0] == 0 ? "칩을 다 나눠 줬어요" : seat(cur) + "에게 " + amt + "개, 남은 칩 " + left[0] + "개";
            keys = armed ? "0 을 한 번 더 누르면 물러나요" : standing() < 3 ? "4 6 자리  2 8 수  5 주기" : "4 6 자리  2 8 수  5 주기  0 물러남";
        } else if (me && phase == P_VOTE && time > 0) {
            info = "찍을 사람: " + seat(pick) + " (내 칩 " + got[pick][0] + "개)";
            keys = "4 6 고르기  5 찍기";
        } else if (role[0] == RUN) {
            info = "남은 칩 " + left[0] + "개";
            keys = "# 지지율  7 소문  * 말 걸기";
        } else {
            StringBuffer sb = new StringBuffer();
            for (int i = 0; i < P; i++) if (role[order[i]] == RUN && got[order[i]][0] > 0) sb.append(' ').append(seat(order[i])).append(' ').append(got[order[i]][0]);
            info = sb.length() == 0 ? "받은 칩이 아직 없어요" : "받은 칩:" + sb;
            keys = "4 6 마음  # 지지율  7 소문  * 말";
        }
        g.setColor(Ui.TEXT);
        if (info != null) g.drawString(info, w / 2, my + 23, TC);
        g.setColor(armed ? WARN : lit ? Ui.ACCENT : Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        int[] shown = new int[P];
        for (int s = 0; s < P && polls > 0; s++) if (role[s] == RUN) shown[s] = poll[polls - 1][s] * 10;
        // an answer (a pill) is kept above the person's band: that band holds the choices
        if (!table.paintOver(g, this, top, bottom, shown, "%")) pact.paint(g, Table.boardTop(top), pact.ui == Pact.U_SAY ? Table.mineTop(bottom) : bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "열 명 가운데 몇이 나서요", "나선 사람은 칩 스무 개를", "뽑는 사람들에게 나눠 줘요", "세 구간 뒤에 모두 표를 내요", "표를 가장 많이 받으면 1등", "나선 사람 중 가장 적으면 꼴찌예요"},
            {"나설까 말까", "봇 둘이나 셋이 먼저 나서요", "나는 나설지 골라요", "나서면 1등을 노릴 수 있지만", "꼴찌가 될 수도 있어요", "안 나서면 칩을 받는 쪽이에요", "뽑힌 사람의 칩 수가 내 점수예요"},
            {"구간과 지지율", "구간이 끝나면 칩이 건너가요", "받은 사람만 그 수를 알아요", "그리고 지지율이 떠요", "지금 찍겠다는 사람의 수예요", "누구 마음인지는 안 보여요", "표가 같으면 지지율 순이에요"},
            {"뽑는 친구들", "의리형은 처음 준 사람 편이에요", "계산형은 많이 준 쪽으로 가요", "눈치형은 지지율 1등을 따라요", "변덕형은 그때그때 달라요", "성향은 끝에 밝혀져요", "지지율이 움직이는 걸 보세요"},
            {"물러나기와 약속", "나선 사람이 셋 이상 남았으면", "0 을 두 번 눌러 물러나요", "1등도 꼴찌도 아니게 돼요", "* 로 나를 찍어 달라고 하거나", "찍어 주겠다고 약속해요", "표는 몰래라 깨는 친구도 있어요"},
            {"키와 시간", "4 6 자리, 2 8 칩 수, 5 주기", "왼쪽 키는 구간 끝이에요", "# 지지율, 7 소문, * 말 걸기", "구간은 30초, 마지막 표는 10초", "남긴 칩은 다음 구간으로 가고", "표는 칩을 많이 준 사람에게 가요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 2) return 0;
        int[] part = {5, 3, 2};
        for (int i = 0; i < 3; i++) {
            face(g, i + 1, cx - 62, y + 7 + i * 14, 5);
            Ui.bar(g, cx - 50, y + 4 + i * 14, 80, part[i], P, i == 0 ? Ui.ACCENT : tint());
            g.setColor(Ui.TEXT);
            g.drawString(part[i] * 10 + "%", cx + 62, y + i * 14, TR);
        }
        return 44;
    }
}
