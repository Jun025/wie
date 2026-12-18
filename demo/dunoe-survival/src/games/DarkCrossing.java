/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 불 꺼진 사이 (G77), five against five: the person and four bots on one side, five bots on the other. A line
 * runs between them. The round is two halves of five rounds: in a half one side tries to cross the line and the
 * other guards it, then they change over. In each round one seat of the guarding side is the guard (each of the
 * five once). While the light is off every seat of the crossing side that is still in picks, unseen, 「넘는다」
 * or 「안 넘는다」; then the guard lights a lamp: red (someone crossed) or green (nobody did).
 *   red, and someone crossed   those who crossed are out of what is left of this half
 *   red, and nobody crossed    one seat of the crossing side, picked by that side, counts as having crossed
 *   green, and someone crossed those who crossed score
 *   green, and nobody crossed  nothing happens
 * A side has four reds for its five rounds of guarding. A seat's nth success is worth n points; the side with
 * the bigger sum wins, and places go to the winning side by points, then to the other side by points.
 *
 * It sits on the shared table of many (Table.java): the upper row of the seat strip is the person's side, the
 * lower row the other, and the board draws the line with five faces on each side of it; when the lamp is lit
 * the faces that crossed walk over the line. It uses promises (Pact.java), one time of speaking a round and only
 * between seats of the crossing side that are still in: 「이번엔 다 같이 넘어요」 and 「이번엔 쉬어요」, kept or
 * broken by what the two picked. The other side never hears of them (rumour() drops what is not the person's side's).
 *
 * Hidden until the lamp is lit: what each seat picked (pick[]), and so how many really crossed. At 쉬움 only,
 * the guard gets a hint of that number (hint: the number with -1, 0 or +1 mixed in from the seed); it is the
 * guard's alone, shown to the person only when the person guards.
 *
 * What a bot reads: the open record (the lamps so far, who crossed in each round, who is out, the successes,
 * the reds left), its own promises and trust, and as a guard at 쉬움 the hint. Never pick[]: the rules alone read
 * it (startGuard, shine). A guard: 쉬움 by the hint, 보통 by the reds left and how many crossed last time
 * (redGuess), 어려움 by how often each seat still in has crossed and what a red or a green would then cost
 * (deepGuess). A crossing seat: 쉬움 at a fixed chance, 보통 at half of what redGuess leaves, more in the last round
 * (being out costs nothing then), 어려움 by weighing a success against the rounds it would lose (lean), with the
 * red reckoned from both kinds of guard, each believed as far as it has told this side's lamps so far (redFear).
 * With no red left every crossing bot crosses.
 *
 * Decided here, where the plan's G77 section leaves it open: which side crosses first and which seat guards
 * first are the seed's, then the guards go in seat order. The person picks before the bots do (10 s, then what is
 * lit: 「안 넘는다」 unless moved), guards in 8 s (then what is lit: green unless moved) and names who gets the
 * point of a red on nobody in 6 s (then the seat the cursor is on: the one with the most successes). A bot side
 * gives that point to its seat with the most successes. A half whose crossing side is all out ends there: no
 * round left in it could change anything. Level sums: nobody wins, and all ten are placed by points.
 */

import javax.microedition.lcdui.Graphics;

final class DarkCrossing extends Game implements Pact.Host {
    static final int P = 10, SIDE = 5, HALVES = 2, ROUNDS = 5, REDS = 4, LOG = HALVES * ROUNDS;
    static final int RED = 1, GREEN = 2;
    static final int P_INTRO = 0, P_PICK = 1, P_GUARD = 2, P_SHOW = 3, P_GIVE = 4, P_RESULT = 5, P_SWAP = 6, P_REVEAL = 7, P_END = 8;
    static final int J_TALK = 0, J_PICK = 1, J_GUARD = 2;
    /** Ticks. HOLD_T: how long an open talk window may hold a round back. In P_SHOW the lamp is lit for LAMP_T, then the faces take MOVE_T to cross. */
    static final int ROUND_T = 25, HOLD_T = 100, PICK_T = 100, GUARD_T = 80, SHOW_T = 30, LAMP_T = 8, MOVE_T = 10, GIVE_T = 60, RESULT_T = 25, SWAP_T = 30;
    /** The last screen: the two sums count up for COUNT_T, the winner is named, and from TEMPER_AT the seat strip tells what each bot is like. */
    static final int REVEAL_T = 84, COUNT_T = 30, TEMPER_AT = 45;
    static final int ALL = Pact.TOGETHER, REST = Pact.APART;
    /** In a hundred. A guard of the usual kind lights red by how many crossed last time (none yet, nobody, one, more), scaled by the reds left over the rounds left. */
    static final int FIRST_RED = 60, CALM_RED = 30, ONE_RED = 60, MANY_RED = 85;
    /** 쉬움: a guard lights red by the hint (0, 1, 2 or more); a crossing seat crosses this often. 보통 crosses this much more in a half's last round. */
    static final int[] HINT_RED = {15, 50, 85};
    static final int EASY_CROSS = 35, LAST_PUSH = 25, PAIR_CARE = 10;
    /**
     * 어려움, in hundredths of a point for each point a seat's next success is worth: what a round still to come is worth
     * to a crossing seat (FUTURE) and what a guard takes from a seat by catching it (TAKES); how sharply the two lean by
     * what they reckon (SHARP, EDGE); the most a seat leans to crossing before a half's last round (MOST: five seats that
     * reckon alike would else all go at once); how many rounds the usual seat counts for in how often a seat crosses (PRIOR_W).
     */
    static final int FUTURE = 45, TAKES = 20, SHARP = 40, MOST = 60, PRIOR_W = 1, EDGE = 40;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat makes and takes no promise. */
    final boolean[] mute = new boolean[P];
    /** Hidden until the lamp is lit: what each seat picked this round (-1 nothing, 0 stays, 1 crosses). The guard's hint of how many crossed. */
    final int[] pick = new int[P];
    int hint;
    /** Open: each seat's successes and points, who is out of this half, and by round the lamp, who crossed (a bit a seat) and who was given the point of a red on nobody (-1 nobody). */
    final int[] wins = new int[P], pts = new int[P];
    final boolean[] gone = new boolean[P];
    final int[] logCall = new int[LOG], logCross = new int[LOG], logGiven = new int[LOG], firstGuard = new int[HALVES];
    /** Open as well, kept by round for 어려움: how likely red was by redGuess and by deepGuess as that round's lamp was lit. */
    final int[] logUsual = new int[LOG], logDeep = new int[LOG];
    /** The side that crosses first, where the round is, the reds the guarding side has left, the guard, the lamp (0 not lit), who was given a point. */
    int first, half, round, reds, guard, call, given, phase, wait, hold, job, jobSeat;
    /** The person's cursor (a seat) and choice (0 the first of two, 1 the second); the side that won (-1 level). */
    int cur, choice, winner;
    boolean judging;

    int id() {
        return 77;
    }

    int tags() {
        return tags(MIND, 0, BUNDLE2);
    }

    String name() {
        return "불 꺼진 사이";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.PAPER);
        g.fillRect(cx - 11, cy - 1, 22, 2);
        g.setColor(tint()); // one that stays
        g.fillArc(cx - 9, cy - 11, 8, 8, 0, 360);
        g.setColor(Ui.ACCENT); // one that is over the line
        g.fillArc(cx + 1, cy + 3, 8, 8, 0, 360);
        g.setColor(Ui.BAD); // the lamp
        g.fillArc(cx + 4, cy - 10, 6, 6, 0, 360);
    }

    void begin() {
        table.clear();
        pact.begin();
        first = rnd.nextInt(2);
        for (int h = 0; h < HALVES; h++) firstGuard[h] = rnd.nextInt(SIDE);
        for (int s = 0; s < P; s++) {
            pick[s] = -1;
            wins[s] = pts[s] = 0;
            gone[s] = false;
        }
        for (int i = 0; i < LOG; i++) {
            logCall[i] = logCross[i] = logUsual[i] = logDeep[i] = 0;
            logGiven[i] = -1;
        }
        half = round = guard = call = hint = phase = wait = hold = job = jobSeat = cur = choice = 0;
        given = winner = -1;
        reds = REDS;
        judging = false;
        startRound();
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

    /** The side that crosses in this half: 0 the person's, 1 the other. */
    int atk() {
        return half == 0 ? first : 1 - first;
    }

    /** Whether seat s picks this round: it is of the crossing side and not out of this half. */
    boolean live(int s) {
        return s / SIDE == atk() && !gone[s];
    }

    private boolean anyLive() {
        for (int s = 0; s < P; s++) if (live(s)) return true;
        return false;
    }

    /** Where this round is kept in the record. */
    int at() {
        return half * ROUNDS + round;
    }

    /** A success: a seat's nth is worth n points. */
    void win(int s) {
        pts[s] += ++wins[s];
    }

    int sum(int side) {
        int n = 0;
        for (int k = 0; k < SIDE; k++) n += pts[side * SIDE + k];
        return n;
    }

    private int rank(int s) {
        return (s / SIDE == winner ? 1000 : 0) + pts[s];
    }

    /** The winning side first, by points; then the other side, by points. */
    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (rank(s) > rank(seat)) p++;
        return p;
    }

    String note(int seat) {
        boolean won = seat / SIDE == winner;
        if (bot[seat] < 0) return (winner < 0 ? "비긴 편 " : won ? "이긴 편 " : "진 편 ") + pts[seat] + "점";
        return (winner < 0 ? "무 " : won ? "승 " : "패 ") + pts[seat] + "점 " + Pact.TEMPERS[pact.temper[seat]];
    }

    int score() {
        return (P + 1 - place(0)) * 16 + pts[0];
    }

    String scoreText(int v) {
        return (P + 1 - v / 16) + "등 " + v % 16 + "점";
    }

    String round() {
        return Math.min(LOG, at() + 1) + "/" + LOG;
    }

    // ---- a round ----
    private void labels() {
        for (int s = 0; s < P; s++) table.say(s, phase >= P_SWAP ? pts[s] + "점" : s == guard ? "지킴" : live(s) || s / SIDE != atk() ? pts[s] + "점" : "빠짐");
    }

    private void startRound() {
        guard = (1 - atk()) * SIDE + (firstGuard[half] + round) % SIDE;
        call = hint = 0;
        given = -1;
        for (int s = 0; s < P; s++) {
            pick[s] = -1;
            table.seal(s, false);
        }
        phase = P_INTRO;
        labels();
        table.lit(guard);
        time = full = 0;
        wait = ROUND_T;
        hold = HOLD_T;
        for (int p = 0; p < pact.np; p++) // a word still unanswered is about this round's pick: not if one of the two no longer picks, or no red is left
            if (pact.state[p] == Pact.WAITING && (reds == 0 || !live(pact.from[p]) || !live(pact.to[p]))) pact.state[p] = Pact.OFF;
        pact.phase(1);
        job = J_TALK;
        busy = true;
    }

    private void closeTalk() {
        if (pact.ui == Pact.U_IN) pact.state[pact.uP] = Pact.OFF; // an offer nobody answered
        if (pact.ui != Pact.U_SAY) pact.ui = Pact.U_NONE;
    }

    /** The light goes off: the person picks first (the talk stays open meanwhile), then the bots as a job. */
    private void startPick() {
        phase = P_PICK;
        if (bot[0] < 0 && live(0)) {
            choice = 1;
            clock(PICK_T);
        } else {
            botsPick();
        }
    }

    private void botsPick() {
        closeTalk();
        time = full = 0;
        job = J_PICK;
        jobSeat = 0;
        busy = true;
    }

    /** Seat s has picked, unseen. */
    void lay(int s, boolean cross) {
        pick[s] = cross ? 1 : 0;
        table.seal(s, true);
    }

    private void pickMine() {
        lay(0, choice == 0);
        sound(Sound.MOVE);
        botsPick();
    }

    /** Every pick is in. The guard gets its hint (read at 쉬움 only); a bot guard decides as a job, the person by key. With no red left there is nothing to decide. */
    private void startGuard() {
        int n = 0;
        for (int s = 0; s < P; s++) if (pick[s] == 1) n++;
        hint = Math.max(0, Math.min(SIDE, n + rnd.nextInt(3) - 1));
        phase = P_GUARD;
        if (bot[guard] >= 0) {
            job = J_GUARD;
        } else if (reds == 0) {
            shine(GREEN);
        } else {
            choice = 1;
            clock(GUARD_T);
        }
    }

    /** The lamp is lit and every pick is open. Red on those who crossed puts them out; green lets them score. A word about this round is kept or broken. */
    void shine(int c) {
        if (reds == 0) c = GREEN; // four reds a half, no more
        logUsual[at()] = redGuess();
        logDeep[at()] = deepGuess();
        int mask = 0;
        for (int s = 0; s < P; s++) if (pick[s] == 1) mask |= 1 << s;
        call = c;
        logCall[at()] = c;
        logCross[at()] = mask;
        logGiven[at()] = -1;
        if (c == RED) reds--;
        for (int s = 0; s < P; s++) {
            if (!in(mask, s)) continue;
            if (c == RED) gone[s] = true;
            else win(s);
        }
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            int f = pact.from[p], t = pact.to[p], want = Pact.kind(pact.offer[p]) == ALL ? 1 : 0;
            if (pick[f] < 0 || pick[t] < 0) pact.state[p] = Pact.OFF;
            else pact.settle(p, pick[f] == want, pick[t] == want);
        }
        for (int s = 0; s < P; s++) table.seal(s, false);
        time = full = 0;
        phase = P_SHOW;
        wait = SHOW_T;
        sound(c == RED ? Sound.BAD : Sound.GOOD);
    }

    /** The seat a bot side gives the point of a red on nobody: the one still in with the most successes (the nth is worth n). Level seats take turns by round. */
    int heir() {
        int best = -1, a = atk() * SIDE;
        for (int k = 0; k < SIDE; k++) {
            int s = a + (firstGuard[half] + round + k) % SIDE;
            if (!gone[s] && (best < 0 || wins[s] > wins[best])) best = s;
        }
        return best;
    }

    private void afterShow() {
        if (call == RED && logCross[at()] == 0 && anyLive()) {
            phase = P_GIVE;
            cur = heir();
            if (bot[0] < 0 && atk() == 0) clock(GIVE_T);
            else give(cur);
        } else {
            result();
        }
    }

    /** Red on nobody: seat s of the crossing side counts as having crossed. A seat that is out cannot be given it. */
    void give(int s) {
        if (!live(s)) s = heir();
        given = logGiven[at()] = s;
        win(s);
        time = full = 0;
        sound(Sound.GOOD);
        result();
    }

    private String told() {
        int n = bits(logCross[at()]);
        String head = (at() + 1) + "라운드 " + (call == RED ? "빨강, " : "초록, ");
        if (call == RED) return head + (n > 0 ? n + "명이 빠졌어요" : given < 0 ? "아무도 없었어요" : who(given) + " 점수를 받았어요");
        return head + (n > 0 ? n + "명이 넘었어요" : "아무도 안 넘었어요");
    }

    private void result() {
        phase = P_RESULT;
        wait = RESULT_T;
        labels();
        table.rumour(told());
    }

    private void next() {
        round++;
        if (round < ROUNDS && anyLive()) {
            startRound();
        } else if (half == HALVES - 1) {
            finish();
        } else {
            half++;
            round = 0;
            reds = REDS;
            for (int s = 0; s < P; s++) {
                gone[s] = false;
                pick[s] = -1;
            }
            phase = P_SWAP;
            wait = SWAP_T;
            table.lit(-1);
            labels();
        }
    }

    /** Both halves are over: the side with the bigger sum has won. */
    void finish() {
        int a = sum(0), b = sum(1);
        winner = a > b ? 0 : b > a ? 1 : -1;
        table.scores = table.all = false; // no key is heard from here on: a board left up would hide the last screen
        closeTalk();
        pact.ui = Pact.U_NONE;
        table.lit(-1);
        time = full = 0;
        phase = P_REVEAL;
        wait = REVEAL_T;
        labels();
        sound(Sound.BIG);
    }

    // ---- what a seat makes of the open record ----
    /** How likely a guard of the usual kind is to light red now, in a hundred, as anyone at the table can work out: by how many crossed last time, and the reds left over the rounds left. */
    int redGuess() {
        if (reds == 0) return 0;
        int left = ROUNDS - round, last = round == 0 ? -1 : bits(logCross[at() - 1]);
        return (last < 0 ? FIRST_RED : last == 0 ? CALM_RED : last == 1 ? ONE_RED : MANY_RED) * Math.min(reds, left) / left;
    }

    /** How often a crossing seat of the usual kind crosses now, in a hundred. */
    int usual() {
        if (reds == 0) return 100;
        return (100 - redGuess()) / 2 + (round == ROUNDS - 1 ? LAST_PUSH : 0);
    }

    /**
     * Seat v's leaning to crossing now, 0 ~ 100: the chance it crosses with no promise about it. 쉬움 is the same
     * every time. 어려움 weighs a success under green against the rounds a red would take from it (none in a half's
     * last round), with the red as redFear has it.
     */
    int lean(int v) {
        int lvl = bot[v] < 0 ? NORMAL : bot[v], left = ROUNDS - round;
        if (reds == 0) return 100;
        if (lvl == EASY) return EASY_CROSS;
        if (lvl == NORMAL) return usual();
        int red = redFear();
        int gain = (100 - red) * (wins[v] + 1) * 100, loss = red * (left - 1) * FUTURE * (wins[v] + 1);
        return Math.max(5, Math.min(left == 1 ? 95 : MOST, 50 + (gain - loss) / SHARP));
    }

    /** How good crossing in company looks to seat v, 0 ~ 100: what a word is weighed by. 보통 then goes by all of what redGuess leaves (less PAIR_CARE), not by half of it. */
    int fond(int v) {
        return reds > 0 && (bot[v] < 0 || bot[v] == NORMAL) ? 100 - redGuess() - PAIR_CARE : lean(v);
    }

    /**
     * How likely red is now, as 어려움 fears it: what a guard of the usual kind would do and what a guard that reckons
     * would, each weighed by how well it has told the lamps this guarding side lit so far in this half.
     */
    int redFear() {
        int u = 10000, d = 10000;
        for (int i = half * ROUNDS; i < at(); i++) {
            u = u * (logCall[i] == RED ? logUsual[i] : 100 - logUsual[i]) / 100;
            d = d * (logCall[i] == RED ? logDeep[i] : 100 - logDeep[i]) / 100;
        }
        return ((u + 1) * redGuess() + (d + 1) * deepGuess()) / (u + d + 2);
    }

    private boolean keepsWord(int p, int s) {
        judging = true;
        boolean k = pact.keeps(p, s);
        judging = false;
        return k;
    }

    // ---- the bots: the open record, their own promises, and for a guard at 쉬움 the hint ----
    /** Whether seat v crosses. A word about this round binds it, kept or broken; else by its leaning and {@code r} (0 ~ 99 from the seed). */
    boolean crosses(int v, int r) {
        for (int p = 0; p < pact.np; p++)
            if (pact.state[p] == Pact.LIVE && (pact.from[p] == v || pact.to[p] == v)) return keepsWord(p, v) == (Pact.kind(pact.offer[p]) == ALL);
        return r < lean(v);
    }

    /**
     * How often seat s, still in, crosses now, in a thousand: what it has done in this half, on top of what a seat of the
     * usual kind would (halved for every round in a row, up to now, in which nobody crossed: a side that is waiting).
     */
    int often(int s) {
        int seen = 0, calm = 0;
        for (int i = 0; i < round; i++) {
            if (in(logCross[half * ROUNDS + i], s)) seen++;
            calm = logCross[half * ROUNDS + i] == 0 ? calm + 1 : 0;
        }
        return (seen * 1000 + PRIOR_W * 10 * (usual() >> calm)) / (round + PRIOR_W);
    }

    /**
     * How likely a guard that reckons is to light red now, in a hundred, from the open record: for every seat still in,
     * how often it crosses, and from that what green gives away (their successes), what red takes (the rounds of those
     * it catches) and what red on nobody gives away (the best seat's next success).
     */
    int deepGuess() {
        if (reds == 0) return 0;
        int left = ROUNDS - round, none = 1000, green = 0, red = 0, top = 0, a = atk() * SIDE;
        for (int k = 0; k < SIDE; k++) {
            int s = a + k;
            if (gone[s]) continue;
            int f = often(s);
            none = none * (1000 - f) / 1000;
            green += f * (wins[s] + 1);
            red += f * (left - 1) * TAKES * (wins[s] + 1) / 100;
            top = Math.max(top, wins[s] + 1);
        }
        return Math.max(15, Math.min(85, 50 + (green + red - none * top) / EDGE));
    }

    /** Whether guard v lights red. 쉬움 goes by the hint, 보통 by redGuess, 어려움 by deepGuess; {@code r} is 0 ~ 99 from the seed. */
    boolean guards(int v, int r) {
        if (reds == 0) return false;
        if (level() == EASY && v == guard) return r < HINT_RED[Math.min(hint, 2)]; // the hint is the guard's
        return r < (bot[v] == HARD ? deepGuess() : redGuess());
    }

    /** The bots' work, one seat a call: their promises as a round begins, each pick, the guard's lamp. */
    boolean think() {
        if (job == J_TALK) return pact.think();
        if (job == J_PICK) {
            while (jobSeat < P && !(bot[jobSeat] >= 0 && live(jobSeat))) jobSeat++;
            if (jobSeat < P) {
                lay(jobSeat, crosses(jobSeat, rnd.nextInt(100)));
                jobSeat++;
                return false;
            }
            startGuard();
            return job != J_GUARD;
        }
        shine(guards(guard, rnd.nextInt(100)) ? RED : GREEN);
        return true;
    }

    // ---- the promises (Pact.Host) ----
    private boolean bound(int s) {
        for (int p = 0; p < pact.np; p++) {
            int st = pact.state[p];
            if ((st == Pact.LIVE || st == Pact.ASKED || st == Pact.WAITING) && (pact.from[p] == s || pact.to[p] == s)) return true;
        }
        return false;
    }

    /** Until the picks are in: a seat that picks this round may ask another that does, each one word a round. With no red left there is nothing to agree on. */
    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to] || reds == 0 || !live(from) || !live(to) || bound(from) || bound(to)) return 0;
        if (phase != P_INTRO && !(phase == P_PICK && time > 0)) return 0;
        out[0] = Pact.offer(ALL, 0, 0);
        out[1] = Pact.offer(REST, 0, 0);
        return 2;
    }

    /**
     * What the seat would then do (cross if it keeps 「다 같이 넘어요」 or breaks 「쉬어요」) against its own leaning.
     * When the game asks whether it keeps its word (judging) that is the whole of it: 계산형 goes where its own
     * points are better. When asked: a word is worth giving for what it would mostly do anyway.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        int l = fond(seat), mine = (Pact.kind(offer) == ALL) == keep ? l : 100 - l;
        if (judging) return mine;
        if (!keep) return 0;
        return mine >= 50 ? 1 : mine >= 35 ? 0 : -2;
    }

    public void apply(int p) {}

    public String say(int offer, int told) {
        return Pact.kind(offer) == ALL ? "이번엔 다 같이 넘어요" : "이번엔 쉬어요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    /** Promises are made within the crossing side only: what gets round reaches the person when that side is the person's. */
    public void rumour(String text) {
        if (atk() == 0) table.rumour(text);
    }

    // ---- the person ----
    /** The cursor to the next seat of the crossing side that is still in. */
    private void step(int by) {
        for (int k = 1; k <= SIDE; k++) {
            int s = cur / SIDE * SIDE + ((cur % SIDE + by * k) % SIDE + SIDE) % SIDE;
            if (!live(s)) continue;
            cur = s;
            return;
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_REVEAL) return;
        if ((phase == P_INTRO || phase == P_PICK && time > 0 || pact.talking()) && pact.key(code, act)) return;
        if (table.key(code)) return;
        if (phase == P_PICK && time > 0) {
            if (act == LEFT || act == RIGHT) choice = act == LEFT ? 0 : 1;
            else if (act == FIRE) pickMine();
        } else if (phase == P_GUARD && time > 0) {
            if (act == LEFT || act == RIGHT) choice = act == LEFT ? 0 : 1;
            else if (act == FIRE) shine(choice == 0 ? RED : GREEN);
        } else if (phase == P_GIVE && time > 0) {
            if (act == LEFT || act == RIGHT) step(act == LEFT ? -1 : 1);
            else if (act == FIRE) give(cur);
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_INTRO) {
            if (pact.talking() && hold > 0) hold--; // the talk is heard out first, for a while
            else if (--wait <= 0) startPick();
        } else if (phase == P_PICK) {
            if (timeUp()) pickMine(); // out of time: what is lit
        } else if (phase == P_GUARD) {
            if (timeUp()) shine(choice == 0 ? RED : GREEN); // out of time: what is lit
        } else if (phase == P_SHOW) {
            wait--;
            if (wait == SHOW_T - LAMP_T) for (int s = 0; s < P; s++) if (pick[s] >= 0) table.say(s, pick[s] == 1 ? "넘음" : "안 넘음");
            if (wait <= 0) afterShow();
        } else if (phase == P_GIVE) {
            if (timeUp()) give(cur); // out of time: the seat the cursor is on
        } else if (phase == P_RESULT) {
            if (--wait <= 0) next();
        } else if (phase == P_SWAP) {
            if (--wait <= 0) startRound();
        } else if (phase == P_REVEAL) {
            wait--;
            if (wait == REVEAL_T - TEMPER_AT) for (int s = 0; s < P; s++) if (bot[s] >= 0) table.say(s, Pact.TEMPERS[pact.temper[s]]);
            if (wait <= 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    // ---- painting ----
    private void options(Graphics g, int y, int w, String a, String b) {
        for (int i = 0; i < 2; i++) {
            boolean on = choice == i;
            Ui.pill(g, w / 2 - 80 + i * 82, y - 2, 78, lineH + 3, on ? Ui.ACCENT : Ui.RAISED);
            g.setColor(on ? Ui.INK : Ui.TEXT);
            g.drawString(i == 0 ? a : b, w / 2 - 41 + i * 82, y, TC);
        }
    }

    /** The line and the five faces on each side of it. Once the lamp is lit the line takes its colour and the faces that crossed walk over. */
    private void paintField(Graphics g, int y, int w, boolean mine) {
        boolean playing = phase <= P_RESULT, lit = playing && call != 0;
        int a = atk(), lamp = !lit ? Ui.LINE : call == RED ? Ui.BAD : Ui.GOOD, far = 0;
        if (lit) far = phase != P_SHOW ? 256 : Math.max(0, Math.min(256, ((SHOW_T - wait - LAMP_T - 1) * 100 + between()) * 256 / (MOVE_T * 100)));
        Ui.pill(g, 4, y + 13, w - 8, 35, a == 0 ? Ui.KIND_BG[MIND - 1] : Ui.CARD);
        Ui.pill(g, 4, y + 52, w - 8, 35, a == 1 ? Ui.KIND_BG[MIND - 1] : Ui.CARD);
        g.setColor(lit ? lamp : Ui.PAPER_DIM);
        g.fillRect(4, y + 49, w - 8, 2);
        for (int s = 0; s < P; s++) {
            int x = 32 + s % SIDE * 44, cy = y + (s < SIDE ? 24 : 78);
            boolean across = lit && pick[s] == 1;
            if (playing && s == guard) {
                Ui.pill(g, x - 12, cy - 12, 25, 25, Ui.RAISED);
                g.setColor(lamp);
                g.fillArc(x + 10, cy - 13, 9, 9, 0, 360);
            } else if (mine && phase == P_GIVE && time > 0 && s == cur) {
                Ui.pill(g, x - 12, cy - 12, 25, 25, Ui.ACCENT);
            }
            if (across) cy = Ui.mix(cy, y + (s < SIDE ? 61 : 41), far);
            if (s / SIDE == a && gone[s] && !across) { // out of this half: an empty place with a bar across it
                g.setColor(Ui.LINE);
                g.fillArc(x - 7, cy - 7, 15, 15, 0, 360);
                g.setColor(Ui.FAINT);
                g.fillRect(x - 5, cy - 1, 11, 2);
            } else {
                face(g, s, x, cy, 7);
            }
        }
    }

    private void paintBoard(Graphics g, int y, int w, boolean me, boolean mine) {
        int n = bits(logCross[at()]);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, (atk() == 0 ? "우리 편이 넘어요 " : "상대 편이 넘어요 ") + Math.min(ROUNDS, round + 1) + "/" + ROUNDS, 8, y, TL);
        g.setColor(reds > 0 ? Ui.BAD : Ui.SUB);
        g.drawString("빨강 " + reds + "번", w - 8, y, TR);
        paintField(g, y, w, mine);
        String a, b;
        int color = Ui.TEXT;
        if (phase == P_INTRO) {
            a = guard == 0 && me ? "이번엔 내가 지켜요" : "이번엔 " + who(guard) + " 지켜요";
            b = reds == 0 ? "빨강이 없어서 초록만 켜요" : me && live(0) && pact.talks > 0 ? "* 로 같은 편에게 말을 걸어요" : "곧 불이 꺼져요";
        } else if (phase == P_PICK) {
            a = "불이 꺼진 사이예요";
            b = me && time > 0 ? "넘을지 말지 몰래 골라요" : "넘는 편이 몰래 고르고 있어요";
            color = Ui.ACCENT;
        } else if (phase == P_GUARD) {
            a = guard == 0 && me ? "빨강이나 초록 불을 켜요" : who(guard) + " 불을 고르고 있어요";
            b = guard == 0 && me && level() == EASY ? "기척: " + hint + "명쯤 넘은 것 같아요" : "빨강은 누가 넘었다는 뜻이에요";
        } else if (phase == P_SHOW) {
            a = call == RED ? "빨강 불이 켜졌어요" : "초록 불이 켜졌어요";
            b = wait > SHOW_T - LAMP_T ? "누가 넘었는지 볼까요" : n > 0 ? n + "명이 금을 넘었어요" : "아무도 넘지 않았어요";
            color = call == RED ? BAD : GOOD;
        } else if (phase == P_GIVE) {
            a = "빨강인데 아무도 안 넘었어요";
            b = me && time > 0 ? "점수를 받을 한 명을 골라요" : "넘는 편 한 명이 점수를 받아요";
        } else if (phase == P_RESULT) {
            if (call == RED) {
                a = n > 0 ? "빨강에 " + n + "명이 걸렸어요" : given < 0 ? "빨강인데 아무도 없었어요" : who(given) + " 넘은 것으로 쳐요";
                b = n > 0 ? "이 판의 남은 라운드에서 빠져요" : given < 0 ? "아무 일도 없었어요" : wins[given] + "번째 성공이라 " + wins[given] + "점이에요";
                color = n > 0 ? BAD : Ui.TEXT;
            } else {
                a = n > 0 ? "초록에 " + n + "명이 넘었어요" : "초록이고 아무도 안 넘었어요";
                b = n > 0 ? "넘은 사람이 점수를 받아요" : "아무 일도 없었어요";
                color = n > 0 ? GOOD : Ui.TEXT;
            }
        } else {
            a = "넘는 편과 지키는 편을 바꿔요";
            b = atk() == 0 ? "이제 우리 편이 넘어요" : "이제 상대 편이 넘어요";
            color = Ui.ACCENT;
        }
        g.setColor(color);
        g.drawString(a, w / 2, y + 90, TC);
        g.setColor(Ui.SUB);
        g.drawString(b, w / 2, y + 103, TC);
    }

    private void paintEnd(Graphics g, int y, int w) {
        int t = phase == P_END ? REVEAL_T : REVEAL_T - wait;
        boolean done = t >= COUNT_T;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "편마다 점수를 더해요", w / 2, y, TC);
        for (int sd = 0; sd < 2; sd++) {
            int ry = y + 16 + sd * 32, total = sum(sd);
            boolean won = done && winner == sd;
            Ui.pill(g, 6, ry, w - 12, 29, won ? Ui.ACCENT_BG : Ui.CARD);
            g.setColor(won ? Ui.ACCENT : Ui.SUB);
            g.drawString(sd == 0 ? "우리 편" : "상대 편", 12, ry + 8, TL);
            for (int k = 0; k < SIDE; k++) face(g, sd * SIDE + k, 68 + k * 24, ry + 15, 7);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, (done ? total : total * t / COUNT_T) + "점", w - 12, ry + 8, TR);
        }
        g.setColor(done ? Ui.ACCENT : Ui.SUB);
        if (done) Arcade.bold(g, winner < 0 ? "두 편의 점수가 같아요" : winner == 0 ? "우리 편이 이겼어요" : "상대 편이 이겼어요", w / 2, y + 84, TC);
        else g.drawString("어느 편이 더 클까요", w / 2, y + 84, TC);
        g.setColor(Ui.SUB);
        g.drawString(t >= TEMPER_AT ? "자리마다 성향을 밝혀요" : "이긴 편이 먼저 등수를 받아요", w / 2, y + 99, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && !pact.talking();
        table.paint(g, top);
        if (mine && phase == P_GIVE && time > 0) {
            int[] c = table.cell(cur, top);
            g.setColor(Ui.ACCENT);
            frame(g, c[0], c[1], c[2], c[3], 2);
        }
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        if (phase >= P_REVEAL) paintEnd(g, y, w);
        else paintBoard(g, y, w, me, mine);
        // what is the person's: which side it is on now, its own pick, what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, phase >= P_REVEAL ? "내 점수" : guard == 0 && phase < P_SWAP ? "이번엔 내가 지켜요" : atk() != 0 ? "나는 지키는 편이에요" : gone[0] ? "나는 빠졌어요" : "나는 넘는 편이에요", 30, my + 6, TL);
        g.setColor(Ui.ACCENT);
        Arcade.bold(g, pts[0] + "점", w - 10, my + 6, TR);
        String info = null, keys;
        if (phase >= P_REVEAL) {
            boolean done = phase == P_END || REVEAL_T - wait >= COUNT_T;
            info = !done ? "두 편의 점수를 더하고 있어요" : winner < 0 ? "두 편이 비겼어요" : winner == 0 ? "우리 편이 이겼어요" : "우리 편이 졌어요";
            keys = done ? place(0) + "등이에요" : "성향도 곧 밝혀요";
        } else if (me && phase == P_PICK && time > 0) {
            options(g, my + 23, w, "4 넘는다", "6 안 넘는다");
            keys = "4 6 고르기  5 정하기  * 말 걸기";
        } else if (me && phase == P_GUARD && time > 0) {
            options(g, my + 23, w, "4 빨강", "6 초록");
            keys = "4 6 고르기  5 불 켜기";
        } else if (me && phase == P_GIVE && time > 0) {
            info = "받을 사람: " + seat(cur);
            keys = "4 6 고르기  5 정하기";
        } else {
            info = pick[0] >= 0 && phase <= P_GUARD ? (pick[0] == 1 ? "나는 넘기로 했어요" : "나는 안 넘기로 했어요") : "우리 편 " + sum(0) + "점  상대 편 " + sum(1) + "점";
            keys = "# 점수판  0 소문  * 말 걸기";
        }
        g.setColor(Ui.TEXT);
        if (info != null) g.drawString(info, w / 2, my + 23, TC);
        g.setColor(me && phase < P_REVEAL && time > 0 ? Ui.ACCENT : Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        // an answer (a pill) is kept above the person's band: that band holds the two choices
        if (!table.paintOver(g, this, top, bottom, pts, "점")) pact.paint(g, Table.boardTop(top), pact.ui == Pact.U_SAY ? Table.mineTop(bottom) : bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "다섯씩 두 편이 겨뤄요", "한 편은 금을 넘으려 하고", "다른 편은 한 명씩 지켜요", "다섯 라운드를 하고 나면", "편을 바꿔 다섯 라운드 더 해요", "점수 합이 큰 편이 이겨요"},
            {"불이 꺼진 사이", "넘는 편은 저마다 몰래", "넘는다 안 넘는다를 골라요", "지키는 사람은 보지 못한 채", "빨강이나 초록 불을 켜요", "빨강은 누가 넘었다는 뜻", "초록은 아무도 안 넘었다는 뜻"},
            {"불이 켜지면", "빨강에 넘은 사람은 빠져요", "그 판의 남은 라운드를 쉬어요", "빨강인데 아무도 안 넘었으면", "넘는 편 한 명이 점수를 받아요", "초록에 넘은 사람은 점수예요", "초록에 아무도 없으면 그대로예요"},
            {"점수와 빨강", "한 사람의 첫 성공은 1점", "둘째는 2점 셋째는 3점이에요", "빨강은 다섯 라운드에 네 번", "다 쓰면 초록만 켤 수 있어요", "이긴 편이 먼저 등수를 받고", "편 안에서는 점수 순이에요"},
            {"말 걸기와 기척", "넘는 편일 때 라운드마다", "같은 편에게 한 번 말해요", "다 같이 넘자거나 쉬자고 해요", "지켰는지는 불이 켜지면 보여요", "쉬움에서는 지키는 사람에게", "넘은 수의 기척이 흐릿하게 떠요"},
            {"키와 시간", "4 넘는다 6 안 넘는다 5 정하기", "지킬 때는 4 빨강 6 초록 5", "받을 사람도 4 6 과 5 로 골라요", "# 점수판 0 소문 * 말 걸기", "시간이 다 되면 켜진 쪽이에요", "처음엔 안 넘는다와 초록이에요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 2) return 0;
        Ui.pill(g, cx - 70, y, 140, 46, Ui.CARD);
        g.setColor(Ui.BAD);
        g.fillRect(cx - 64, y + 22, 128, 2);
        face(g, 1, cx - 40, y + 11, 7);
        face(g, 2, cx, y + 35, 7); // this one is over the line
        face(g, 3, cx + 40, y + 11, 7);
        return 50;
    }
}
