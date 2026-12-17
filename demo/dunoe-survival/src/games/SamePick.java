/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 같은 것 몇 명 (G41), the person and nine bots. Three pictures: a circle, a triangle, a square. Each of four
 * rounds everyone picks one in secret and says how many picked the same as itself, itself counted, by putting a
 * marker on one of five bands: alone, 2 ~ 3, 4 ~ 6, 7 ~ 9, all ten. When everyone is in, only how many markers
 * each band holds is shown, and everyone may move its marker once (the picture stays as picked). Then the
 * pictures are opened. A marker on the right band scores that band's points (5, 3, 2, 1, 4), a wrong one
 * nothing. Most points after four rounds wins; if all ten are level the game starts over (three times at the
 * most, then it stands as a draw).
 *
 * The plan's table was for eleven seats; the table of many holds ten (Table.java), so the fourth band is
 * 7 ~ 9 and the fifth is all ten, with the points as they were (the plan's seat table for ten seats).
 *
 * Promises (Pact.java), two times of speaking a round: 「같이 골라요」 for one of the pictures, and
 * 「뭘 골랐는지 알려 줘요」, to which the seat asked answers 「나는 … 골랐어요」: the truth if it keeps its word.
 * Every pick is opened at the end of the round, so a promise is seen kept or broken by everyone.
 *
 * The bots settle their promises and make up their minds before the person does. A promise a bot means to keep
 * has it pick that picture; one it means to break has it pick another. Otherwise the picture is drawn from the
 * seed: no picture is better than another, only the count matters. The band: 쉬움 puts its marker anywhere.
 * 보통 takes the band its picture's count fell in last round. 어려움 reckons every way the ten can be split
 * over the three pictures (the seats it has a promise with counted on its own), and when the markers are shown
 * it weighs each split by how well the markers would fit it, a split halving for every marker out of place:
 * two seats that say they are alone leave eight for the third picture. It reads the markers and its own
 * promises: never another seat's picture (../../test/SamePickCheck has the numbers).
 */

import javax.microedition.lcdui.Graphics;

final class SamePick extends Game implements Pact.Host {
    static final int P = 10, ROUNDS = 4, SETS = 3, ITEMS = 3, BANDS = 5;
    static final int[] SCORE = {5, 3, 2, 1, 4};
    static final String[] ITEM = {"동그라미", "세모", "네모"}, SHORT = {"동글", "세모", "네모"}, OBJECT = {"동그라미를", "세모를", "네모를"};
    static final String[] BAND = {"혼자", "2~3명", "4~6명", "7~9명", "10명"};
    static final int P_DEAL = 0, P_PICK = 1, P_TALLY = 2, P_FIX = 3, P_OPEN = 4, P_SHOW = 5, P_END = 6;
    static final int PICK_T = 200, FIX_T = 150, SHOW_T = 40, TALKS = 2;
    /** n! for the ways ten seats split, and what a seat with so many sure partners can expect at the best (hundredths of a point). */
    static final int[] FACT = {1, 1, 2, 6, 24, 120, 720, 5040, 40320, 362880, 3628800};
    static final int[] VALUE = values();

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** Per seat: the picture handed in this round (-1 = not yet), the bots' minds, the band now and as first handed in, the points so far and of the last round. */
    final int[] choice = new int[P], plan = new int[P], guess = new int[P], first = new int[P], total = new int[P], gave = new int[P];
    /** How many picked each picture, round by round; how many markers each band held when they were shown. */
    final int[][] counts = new int[ROUNDS][ITEMS];
    final int[] hist = new int[BANDS];
    /** The person's rounds: the picture, the points. */
    final int[] mine = new int[ROUNDS], got = new int[ROUNDS];
    /** A bot's reckoning in slices: the weight of each band so far, and the size of its own group the next slice takes. */
    final long[] mass = new long[BANDS];
    int jobN;
    /** Per promise that asked a seat its picture: the picture that seat meant to pick when it answered. */
    final int[] meant = new int[Pact.MAX];
    int toldBy, toldWhat;
    int phase, round, set, wait, cv, cb, jobSeat;
    boolean dealt;

    int id() {
        return 41;
    }

    int tags() {
        return tags(SENSE, 0, BUNDLE2);
    }

    String name() {
        return "같은 것 몇 명";
    }

    int seats() {
        return P;
    }

    /** One of the three pictures, within r of (cx, cy). */
    static void mark(Graphics g, int item, int cx, int cy, int r) {
        g.setColor(item == 0 ? Ui.HUE[1] : item == 1 ? Ui.HUE[3] : Ui.HUE[0]);
        if (item == 0) g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        else if (item == 1) g.fillTriangle(cx, cy - r, cx - r, cy + r, cx + r, cy + r);
        else g.fillRect(cx - r + 1, cy - r + 1, 2 * r - 1, 2 * r - 1);
    }

    void icon(Graphics g, int cx, int cy) {
        mark(g, 0, cx - 6, cy - 5, 4);
        mark(g, 1, cx + 6, cy - 5, 4);
        mark(g, 2, cx, cy + 6, 4);
    }

    void begin() {
        table.clear();
        pact.begin();
        set = round = 0;
        cv = 0;
        cb = 2;
        jobN = 0;
        for (int b = 0; b < BANDS; b++) mass[b] = hist[b] = 0;
        for (int p = 0; p < Pact.MAX; p++) meant[p] = 0;
        fresh();
        startRound();
    }

    /** The points and the rounds played, back to nothing: a new game, or the same one started over. */
    private void fresh() {
        for (int s = 0; s < P; s++) {
            total[s] = gave[s] = 0;
            choice[s] = plan[s] = guess[s] = first[s] = -1;
            table.say(s, "0점");
        }
        for (int r = 0; r < ROUNDS; r++) {
            mine[r] = got[r] = 0;
            for (int i = 0; i < ITEMS; i++) counts[r][i] = 0;
        }
    }

    private void startRound() {
        for (int s = 0; s < P; s++) {
            choice[s] = plan[s] = guess[s] = first[s] = -1;
            table.seal(s, false);
        }
        toldBy = toldWhat = -1;
        pact.phase(TALKS);
        phase = P_DEAL;
        dealt = false;
        jobSeat = 0;
        busy = true;
    }

    // ---- the rule ----
    /** The band a group of {@code size} falls in. */
    static int band(int size) {
        return size <= 1 ? 0 : size <= 3 ? 1 : size <= 6 ? 2 : size <= 9 ? 3 : 4;
    }

    /** What a marker on band {@code guess} scores when {@code size} picked the same. */
    static int points(int size, int guess) {
        return band(size) == guess ? SCORE[guess] : 0;
    }

    private int level(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    // ---- the bots ----
    /** The weight of each band for a seat with {@code known} sure partners, the other 9 - known going to each picture one time in three: times 3^(9 - known). */
    static void spread(int known, long[] out) {
        int m = P - 1 - known;
        for (int b = 0; b < BANDS; b++) out[b] = 0;
        for (int x = 0; x <= m; x++) out[band(1 + known + x)] += (long) (FACT[m] / (FACT[x] * FACT[m - x])) << (m - x);
    }

    private static int[] values() {
        int[] v = new int[P];
        long[] w = new long[BANDS];
        for (int known = 0; known < P; known++) {
            spread(known, w);
            long best = 0, all = 1;
            for (int i = known; i < P - 1; i++) all *= 3;
            for (int b = 0; b < BANDS; b++) best = Math.max(best, SCORE[b] * w[b]);
            v[known] = (int) (100 * best / all);
        }
        return v;
    }

    /** How many seats {@code s} has a standing promise with to pick picture {@code v} together (not counting {@code but}). */
    private int sure(int s, int v, int but) {
        int k = 0;
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != Pact.TOGETHER || pact.from[p] != s && pact.to[p] != s) continue;
            int other = pact.from[p] == s ? pact.to[p] : pact.from[p];
            if (other != but && Pact.a(pact.offer[p]) == v) k++;
        }
        return k;
    }

    /**
     * The picture bot {@code s} means to pick. It reads its own promises, its own mind and the seed: nothing of what
     * another seat has picked or means to pick.
     */
    int decide(int s) {
        int r = rnd.nextInt(3000);
        for (int p = pact.np - 1; p >= 0; p--) { // its latest standing promise binds it, kept or broken
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != Pact.TOGETHER || pact.from[p] != s && pact.to[p] != s) continue;
            int v = Pact.a(pact.offer[p]);
            return pact.keeps(p, s) ? v : (v + 1 + r % 2) % ITEMS;
        }
        return plan[s] >= 0 ? plan[s] : r % ITEMS; // no promise binds it: what it already has in mind, if anything
    }

    /** The first band of a bot that does not reckon: anywhere (쉬움), or where its picture's count fell last round (보통). */
    int rough(int s) {
        int r = rnd.nextInt(3000);
        if (level(s) == EASY) return r % BANDS;
        if (round == 0) return 1 + r % 2;
        return band(Math.max(1, counts[round - 1][plan[s]]));
    }

    /** 어려움's first band: the one that pays best when the seats it has a promise with are with it and the rest go anywhere. */
    int calm(int s) {
        long[] w = new long[BANDS];
        spread(Math.min(P - 1, sure(s, plan[s], -1)), w);
        int best = 0;
        for (int b = 1; b < BANDS; b++) if (SCORE[b] * w[b] > SCORE[best] * w[best]) best = b;
        return best;
    }

    /** How many markers out of place the bands as shown are for a split n0 (the seat's own group), n1, n2, the seat's own marker {@code own} left out. */
    private int misfit(int n0, int n1, int n2, int own) {
        int[] ideal = new int[BANDS];
        ideal[band(n0)] += n0 - 1;
        if (n1 > 0) ideal[band(n1)] += n1;
        if (n2 > 0) ideal[band(n2)] += n2;
        int off = 0;
        for (int b = 0; b < BANDS; b++) off += Math.abs(hist[b] - (b == own ? 1 : 0) - ideal[b]);
        return off / 2;
    }

    /**
     * One slice of 어려움's second thoughts for seat {@code s}, once the markers are shown: every split of the ten in
     * which its own group is jobN, each weighed by its ways and halved for every marker it leaves out of place. True
     * when the last slice is done and the seat's band is set.
     */
    private boolean reckon(int s) {
        int known = sure(s, plan[s], -1), free = P - 1 - known;
        if (jobN == 0) {
            for (int b = 0; b < BANDS; b++) mass[b] = 0;
            jobN = 1 + known;
        }
        int n0 = jobN;
        for (int n1 = 0; n1 <= P - n0; n1++) {
            int n2 = P - n0 - n1;
            long w = FACT[free] / ((long) FACT[n0 - 1 - known] * FACT[n1] * FACT[n2]);
            w <<= P - 1 - misfit(n0, n1, n2, first[s]);
            mass[band(n0)] += w;
        }
        if (++jobN <= P) return false;
        int best = 0;
        for (int b = 1; b < BANDS; b++) if (SCORE[b] * mass[b] > SCORE[best] * mass[best]) best = b;
        guess[s] = best;
        jobN = 0;
        return true;
    }

    /** The bots' jobs: at the start of a round their promises and then each one's mind; once the markers are shown, 어려움's second thoughts. */
    boolean think() {
        if (phase == P_DEAL) {
            if (!dealt) {
                dealt = pact.think();
                return false;
            }
            while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
            if (jobSeat < P) {
                int s = jobSeat;
                plan[s] = decide(s);
                guess[s] = level(s) == HARD ? calm(s) : rough(s);
                table.seal(s, true);
                jobSeat++;
                return false;
            }
            phase = P_PICK;
            if (bot[0] < 0) {
                clock(PICK_T);
                return true;
            }
            lock(plan[0], guess[0]);
            return false;
        }
        if (phase != P_TALLY) return true;
        while (jobSeat < P && (bot[jobSeat] < 0 || level(jobSeat) != HARD)) jobSeat++;
        if (jobSeat < P) {
            if (reckon(jobSeat)) jobSeat++;
            return false;
        }
        phase = P_FIX;
        if (bot[0] < 0) {
            cb = guess[0];
            clock(FIX_T);
        } else {
            open();
        }
        return true;
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (phase != P_DEAL && phase != P_PICK || from == to) return 0;
        int k = 0;
        if (from != 0 || bot[0] >= 0) { // a bot: one picture to pick together, by its seat and the round
            int v = (from + round) % ITEMS;
            out[k++] = Pact.offer(Pact.TOGETHER, v, v);
            return k;
        }
        out[k++] = Pact.offer(Pact.TELL, 0, 0);
        for (int v = 0; v < ITEMS; v++) out[k++] = Pact.offer(Pact.TOGETHER, v, v);
        return k;
    }

    /**
     * Knowing who is with it is what a seat gains: one sure partner more is worth what VALUE says it is over the best
     * the seat has now, and going back on a promise costs a point of trust while rounds remain.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        boolean more = round < ROUNDS - 1;
        if (Pact.kind(offer) == Pact.TELL) return keep ? (more ? 1 : 0) : 1;
        if (!keep) return more ? -1 : 0;
        int now = 0, v = Pact.a(offer);
        for (int i = 0; i < ITEMS; i++) now = Math.max(now, VALUE[Math.min(P - 1, sure(seat, i, other))]);
        int d = VALUE[Math.min(P - 1, sure(seat, v, other) + 1)] - now;
        return d >= 5 ? 1 : d <= -10 ? -1 : 0;
    }

    public void apply(int p) {
        if (Pact.kind(pact.offer[p]) == Pact.TELL) {
            meant[p] = plan[pact.to[p]]; // an answer is true or a lie by what the seat meant then, whatever a later promise has it pick
            if (pact.person(pact.from[p])) {
                toldBy = pact.to[p];
                toldWhat = pact.told[p];
            }
            return;
        }
        if (phase != P_PICK) return; // during the deal every bot makes up its mind afterwards
        for (int side = 0; side < 2; side++) { // a promise made while the person picks: the bot thinks again, at once and roughly
            int s = side == 0 ? pact.from[p] : pact.to[p];
            if (pact.person(s)) continue;
            plan[s] = decide(s);
            guess[s] = level(s) == HARD ? calm(s) : rough(s);
        }
    }

    public String say(int offer, int told) {
        if (Pact.kind(offer) == Pact.TELL) return told < 0 ? "뭘 골랐는지 알려 줘요" : "나는 " + OBJECT[told] + " 골랐어요";
        return OBJECT[Pact.a(offer)] + " 같이 골라요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        if (plan[seat] < 0) plan[seat] = r % ITEMS; // asked last round and answering only now, before the round's minds are made up: it makes its own up here
        return truth ? plan[seat] : (plan[seat] + 1 + r % 2) % ITEMS;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- a round ----
    /** The person moves to picture {@code item}: only while pictures are being picked. */
    boolean choose(int item) {
        if (phase != P_PICK || bot[0] >= 0) return false;
        cv = item;
        return true;
    }

    /** Everyone is in (the person with picture {@code item} and band {@code b}): the markers are counted and shown. */
    void lock(int item, int b) {
        if (phase != P_PICK) return;
        if (pact.ui == Pact.U_IN) pact.key('#', 0); // talk that is still up is over
        else if (pact.talking()) pact.key('*', 0);
        for (int i = 0; i < BANDS; i++) hist[i] = 0;
        for (int s = 0; s < P; s++) {
            if (bot[s] < 0) guess[s] = b;
            choice[s] = bot[s] < 0 ? item : plan[s];
            first[s] = guess[s];
            hist[guess[s]]++;
            table.seal(s, true);
        }
        time = full = 0;
        phase = P_TALLY;
        jobSeat = jobN = 0;
        busy = true;
        sound(Sound.MOVE);
    }

    /** The markers are where they stay: the pictures are opened, a seat at a time. */
    void open() {
        if (phase != P_FIX) return;
        int[] c = counts[round];
        c[0] = c[1] = c[2] = 0;
        for (int s = 0; s < P; s++) c[choice[s]]++;
        time = full = 0;
        table.open();
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    private void close() {
        for (int s = 0; s < P; s++) {
            gave[s] = points(counts[round][choice[s]], guess[s]);
            total[s] += gave[s];
            table.say(s, SHORT[choice[s]] + "+" + gave[s]);
        }
        mine[round] = choice[0];
        got[round] = gave[0];
        for (int p = 0; p < pact.np; p++) { // the promises of the round: every pick is open, so each is seen kept or broken
            if (pact.state[p] != Pact.LIVE) continue;
            int f = pact.from[p], t = pact.to[p], v = Pact.a(pact.offer[p]);
            if (Pact.kind(pact.offer[p]) == Pact.TOGETHER) pact.settle(p, choice[f] == v, choice[t] == v);
            else pact.check(p, meant[p]);
        }
        phase = P_SHOW;
        wait = SHOW_T;
        sound(gave[0] > 0 ? Sound.GOOD : Sound.BAD);
    }

    private boolean allLevel() {
        for (int s = 1; s < P; s++) if (total[s] != total[0]) return false;
        return true;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_PICK && pact.key(code, act)) return;
        if (table.key(code)) return;
        if (phase != P_PICK && phase != P_FIX) return;
        if (act == LEFT || act == RIGHT) {
            sound(choose((cv + (act == LEFT ? ITEMS - 1 : 1)) % ITEMS) ? Sound.MOVE : Sound.BAD); // the picture stays once it is handed in
        } else if (act == UP || act == DOWN) {
            cb = (cb + (act == UP ? BANDS - 1 : 1)) % BANDS;
            sound(Sound.MOVE);
        } else if (act == FIRE) {
            if (phase == P_PICK) {
                lock(cv, cb);
            } else {
                guess[0] = cb;
                open();
            }
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_PICK) {
            if (timeUp()) lock(cv, cb); // out of time: what the cursors point at
        } else if (phase == P_FIX) {
            if (timeUp()) open(); // out of time: the marker stays where it was first put
        } else if (phase == P_OPEN) {
            boolean last = table.opening();
            for (int s = 0; s < table.opened(); s++) table.say(s, SHORT[choice[s]]);
            if (last) close();
        } else if (phase == P_SHOW && --wait == 0) {
            table.shut();
            if (round + 1 < ROUNDS) {
                round++;
            } else if (allLevel() && set + 1 < SETS) { // all ten level: the game starts over
                set++;
                round = 0;
                fresh();
            } else {
                phase = P_END;
                over = true;
                for (int s = 0; s < P; s++) table.say(s, total[s] + "점");
                return;
            }
            for (int s = 0; s < P; s++) table.say(s, total[s] + "점");
            startRound();
        }
    }

    String round() {
        return (set > 0 ? (set + 1) + "판 " : "") + (round + 1) + "/" + ROUNDS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (total[s] > total[seat]) p++;
        return p;
    }

    String note(int seat) {
        return total[seat] + "점" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return total[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    /** How many of picture {@code item} are open so far. */
    private int counted(int item) {
        if (phase != P_OPEN) return counts[round][item];
        int k = 0;
        for (int s = 0; s < table.opened(); s++) if (choice[s] == item) k++;
        return k;
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, picking = me && phase == P_PICK, fixing = me && phase == P_FIX, open = phase >= P_OPEN;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        for (int i = 0; i < ITEMS; i++) {
            int x = 6 + i * 78, pw = 72, ph = 44;
            Ui.panel(g, x, y, pw, ph);
            if (me && (picking ? i == cv : phase > P_PICK && i == choice[0]) && !pact.talking()) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 1, y - 1, pw + 2, ph + 2, 2);
            }
            mark(g, i, x + pw / 2, y + 15, 10);
            g.setColor(Ui.TEXT);
            if (open) Arcade.bold(g, counted(i) + "명", x + pw / 2, y + 29, TC);
            else g.drawString(ITEM[i], x + pw / 2, y + 29, TC);
        }
        y += 48;
        int right = phase >= P_SHOW ? band(counts[round][choice[0]]) : -1;
        for (int b = 0; b < BANDS; b++) {
            int x = 2 + b * 47, pw = 46, ph = 42;
            boolean lit = (picking || fixing) && b == cb && !pact.talking();
            Ui.pill(g, x, y, pw, ph, lit ? Ui.ACCENT : b == right ? Ui.GOOD_BG : Ui.RAISED);
            if (!lit && me && phase > P_PICK && b == guess[0]) {
                g.setColor(Ui.ACCENT);
                frame(g, x, y, pw, ph, 1);
            }
            g.setColor(lit ? Ui.INK : Ui.TEXT);
            g.drawString(BAND[b], x + pw / 2, y + 2, TC);
            g.setColor(lit ? Ui.INK : Ui.SUB);
            g.drawString(SCORE[b] + "점", x + pw / 2, y + 15, TC);
            if (phase >= P_FIX) { // how many markers the band held when they were shown
                g.setColor(lit ? Ui.INK : Ui.ACCENT);
                g.drawString(hist[b] + "명", x + pw / 2, y + 28, TC);
            }
        }
        y += 46;
        int lines = 2;
        if (toldBy >= 0 && phase == P_PICK) {
            g.setColor(Ui.ACCENT);
            g.drawString(seat(toldBy) + ": " + say(Pact.offer(Pact.TELL, 0, 0), toldWhat), w / 2, y, TC);
            y += lineH + 1;
            lines = 1;
        }
        for (int i = Math.max(0, table.rumours() - lines); i < table.rumours(); i++, y += lineH + 1) { // the latest rumours, as many as there is room for
            g.setColor(i == table.rumours() - 1 ? Ui.TEXT : Ui.SUB);
            g.drawString(table.rumour(i), w / 2, y, TC);
        }
        // what is the person's: the points, the rounds so far, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 점수 " + total[0] + "점", 30, my + 6, TL);
        g.setColor(Ui.SUB);
        if (picking) g.drawString("말 걸기 " + pact.talks + "번", w - 12, my + 6, TR);
        else if (me && phase > P_PICK && phase < P_END) g.drawString(SHORT[choice[0]] + " " + BAND[guess[0]], w - 12, my + 6, TR);
        for (int r = 0; r < ROUNDS; r++) {
            int x = 10 + r * 56;
            boolean done = r < round || r == round && phase >= P_SHOW;
            Ui.pill(g, x, my + 21, 52, 16, !done ? Ui.RAISED : got[r] > 0 ? Ui.GOOD_BG : Ui.BAD_BG);
            g.setColor(done ? Ui.TEXT : Ui.SUB);
            g.drawString(done ? SHORT[mine[r]] + " +" + got[r] : (r + 1) + "판", x + 26, my + 23, TC);
        }
        String s;
        int color = Ui.SUB;
        if (picking) {
            s = "4 6 그림  2 8 칸  5 정하기  * 말 걸기";
            color = Ui.ACCENT;
        } else if (fixing) {
            s = "2 8 칸 고치기  5 정하기  # 점수";
            color = Ui.ACCENT;
        } else if (phase == P_OPEN) {
            s = "고른 그림을 열어요";
        } else if (phase == P_SHOW || phase == P_END) {
            int size = counts[round][choice[0]];
            s = (size == 1 ? "나 혼자였어요" : size + "명이 같았어요") + (gave[0] > 0 ? "  " + gave[0] + "점을 얻었어요" : "  칸이 틀렸어요");
            color = gave[0] > 0 ? GOOD : BAD;
        } else {
            s = "모두 고르고 있어요";
        }
        g.setColor(color);
        g.drawString(s, w / 2, my + 41, TC);
        if (!table.paintOver(g, this, top, bottom, total, "점")) pact.paint(g, Table.boardTop(top), bottom); // the talk stays under the seats it is with
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "그림 셋 가운데 하나를", "몰래 골라요", "나와 같은 그림을 고른 사람이", "나까지 몇 명일지 칸에 걸어요", "네 판의 점수를 더해", "가장 높으면 이겨요"},
            {"칸과 점수", "혼자 5점, 2~3명 3점", "4~6명 2점, 7~9명 1점", "열 명이 모두 같으면 4점", "칸이 틀리면 0점이에요"},
            {"고치기", "모두 고르면 칸마다", "몇 명이 걸었는지 보여요", "그걸 보고 내 칸만", "한 번 고칠 수 있어요", "고른 그림은 못 바꿔요", "그다음 그림을 모두 열어요"},
            {"말 걸기", "판마다 두 번 말을 걸어요", "같은 그림을 고르자고 하거나", "뭘 골랐는지 물어봐요", "친구는 참말을 할 수도", "거짓말을 할 수도 있어요", "성향은 판이 끝나면 보여요"},
            {"키와 시간", "4 6 그림, 2 8 칸, 5 정하기", "* 말 걸기, # 점수판", "0 은 들은 소문을 모두 보여요", "고르기 20초, 고치기 15초", "시간이 다 되면", "가리키던 대로 정해져요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        Ui.panel(g, cx - 104, y, 208, 36);
        for (int i = 0; i < 3; i++) {
            mark(g, 1, cx - 84 + i * 24, y + 12, 8);
            face(g, i, cx - 84 + i * 24, y + 28, 5);
        }
        g.setColor(Ui.TEXT);
        g.drawString("셋이 세모면", cx + 40, y + 5, TC);
        g.setColor(Ui.ACCENT);
        g.drawString("2~3명 칸이 3점", cx + 40, y + 19, TC);
        return 40;
    }
}
