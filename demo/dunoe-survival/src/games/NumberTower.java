/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 숫자 탑과 방해꾼 (G70), the person and eight bots: six builders and three spoilers, and only the spoilers know
 * who is which. The tower is two rows of fifteen cells. On its turn a seat is dealt four digits that nobody else
 * sees, makes a number of one to four of them (each digit once, no leading 0) and puts it in the lowest empty
 * cell of a row, for all to see. The number must be bigger than the cell before it in that row, and may be at
 * most one digit longer than it (a row's first cell is a one-digit number). When everyone who is not locked up
 * has had a turn the lap is over: every seat votes for a king, and the king locks two seats up. The two sit the
 * next lap out: no turn, and no votes for them at its end. Thirty cells filled: the builders win. A number over
 * 1000 (1000 itself is not over) is the spoilers' win, unless the last king, voted for there and then, locks up
 * two seats that are both spoilers: then the builders win after all.
 *
 * It sits on the shared table of many (Table.java). The plan's G70 section has no promises, so Pact.java is not
 * used and * is free: it takes a digit back.
 *
 * What is hidden: who is a spoiler, and everyone else's four digits (only the number put is public). A bot reads
 * the tower, its own digits, and two tallies that are kept from public moves alone: rise (what share of its band
 * of ten, a hundred or a thousand each of a seat's numbers went up) and heat (how far each rise was over the
 * least rise the tower allowed on average, worked out from a fixed sample of digits, never from the digits the
 * seat really held). 쉬움 and 보통 suspect by rise, 어려움 by both; heat is what the seat strip and # show. On top
 * of that each bot keeps what it went through itself (know[][]: a builder locked up by a king thinks less of
 * that king). A spoiler knows its two fellows, as the rules say; nothing else reads spoiler[] before the end.
 * choose(), ballot() and lockPick() take nothing but these (../../test/NumberTowerCheck moves the spoilers and
 * swaps the digits behind the bots' backs).
 *
 * The bots. A builder puts the smallest rise it can (쉬움 on a row picked blind, 보통 and 어려움 the smaller of the
 * two rows). A spoiler puts the biggest number that still looks like bad digits: 쉬움 any number no longer than
 * it has to be on a row picked blind, 보통 up to three times the expected rise, 어려움 only as much as keeps it
 * less suspected (by both tallies) than the most suspected builder, and it goes over 1000 by choice only when
 * the two most suspected seats would not both be spoilers. Votes: a builder for the seat it suspects least, a
 * spoiler for its coolest fellow. A builder king locks up the two it suspects most, a spoiler king the two
 * hottest builders.
 *
 * Decided here, where the plan's G70 section leaves it open: a seat must put a number when its digits allow any
 * (even one that goes over 1000: that is the «bad digits» a spoiler hides behind) and passes only when they
 * allow none; an empty row counts as no digits, so its first cell is one digit; 0 is a one-digit number; the
 * digits are 0 ~ 9, each of the four drawn on its own; everyone votes, also the two locked up, nobody for itself;
 * a king may not lock up a seat that has just sat a lap out, but the last king may lock up anyone; the first seat
 * of a lap is drawn once from the seed; the keys are in steps (1 ~ 4 pick digits, * takes one back, 5 fixes the
 * number, 4 6 the row, 5 puts it) and 7 does what 5 does, so that a key list can play on without a key the result
 * card hears; a turn is 25 s (then the smallest rise goes in), a vote and each of a king's two picks 8 s (then
 * the seat the cursor is on: the coolest seat for king, the hottest to lock up).
 */

import javax.microedition.lcdui.Graphics;

final class NumberTower extends Game {
    static final int P = 9, SPOILERS = 3, ROWS = 2, CELLS = 15, TOP = 1000;
    static final int P_DEAL = 0, P_MINE = 1, P_SHOW = 2, P_VOTE = 3, P_OPEN = 4, P_CROWN = 5, P_LOCK = 6, P_LOCKED = 7, P_REVEAL = 8, P_END = 9;
    static final int J_EXPECT = 0, J_MOVE = 1, J_VOTES = 2, J_LOCK = 3;
    static final int TURN_T = 250, VOTE_T = 80, LOCK_T = 80, SHOW_T = 10, CROWN_T = 15, LOCKED_T = 20, REVEAL_T = 80, REVEAL_EACH = 6;
    /** The expected rise is the mean over this many sample hands, a few a think() call. */
    static final int SAMPLES = 24, PER_THINK = 2;
    /** Heat a move adds, in tenths of the expected rise over it: from COOL to HOT. What a 보통 spoiler lets itself show, the most one number adds to a seat's rise, and what being locked up by a king costs that king. */
    static final int COOL = -10, HOT = 40, PUSH = 20, RISE_CAP = 30, GRUDGE = 15;
    /** Who won, and how the round ended: the tower full, a row over 1000, or over 1000 and turned round by the last king. */
    static final int BUILDERS = 1, FOES = 2, E_FULL = 1, E_OVER = 2, E_FLIP = 3;
    static final String[] ROW = {"첫째", "둘째"}, LEN = {"한", "두", "세", "네"};
    static final int[][] SAMPLE = samples();

    final Table table = new Table(P);
    /** For the checks: a plain seat plays, votes and locks up as a builder whatever it is. Never reset. */
    final boolean[] plain = new boolean[P];
    /** Hidden to the end: who is a spoiler. Hidden but for one's own: the four digits each seat was dealt last. */
    final boolean[] spoiler = new boolean[P];
    final int[][] hand = new int[P][4];
    /** The tower: the numbers, who put each, how many cells of each row are filled. */
    final int[][] cell = new int[ROWS][CELLS], by = new int[ROWS][CELLS];
    final int[] fill = new int[ROWS];
    /** Who sits this lap out, how many times each seat has been locked up; the two public tallies; the votes and their count. */
    final boolean[] locked = new boolean[P];
    final int[] locks = new int[P], heat = new int[P], rise = new int[P], vote = new int[P], votes = new int[P];
    /** What each bot went through itself: know[b][c] is added to what b suspects of c. */
    final int[][] know = new int[P][P];
    final int[] pick = new int[2];
    int first, lap, turnAt, now, phase, wait, job, jobAt, expSum, expN, exp10, king, npick, winner, ended, overRow, passes;
    /** The vote is the last one: a row is over 1000. */
    boolean last;
    /** The person's number in the making: its value, how many digits, which of the four are used and in what order; the step (0 the number, 1 the row), the row, and the seat the cursor is on in a vote. */
    int built, nbuilt, used, step, row, cur;
    final int[] seq = new int[4];
    /** The board's line of what just happened, and what the person was told about its last key. */
    String msg, warn;
    private final int[] tmp = new int[64];

    int id() {
        return 70;
    }

    int tags() {
        return tags(ROLE, 0, BUNDLE2);
    }

    String name() {
        return "숫자 탑과 방해꾼";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int r = 0; r < 2; r++) for (int i = 0; i < 4 - r; i++) {
            g.setColor(i == 3 ? Ui.BAD : Ui.KIND_LIP[ROLE - 1]);
            g.fillRect(cx - 10 + r * 11, cy + 5 - i * 5, 9, 4);
            g.setColor(i == 3 ? Ui.BAD : tint());
            g.fillRect(cx - 10 + r * 11, cy + 5 - i * 5, 9, 3);
        }
    }

    // ---- the digits ----
    /** The digit a draw of 0 ~ 99 stands for: the seats' hands and the sample hands come through here alike. */
    static int digitOf(int r) {
        return r % 10;
    }

    /** The sample hands the expected rise is worked out from: fixed, so that the heat of a move is the same whoever reckons it. */
    private static int[][] samples() {
        int[][] q = new int[SAMPLES][4];
        int z = 2026;
        for (int i = 0; i < SAMPLES; i++) for (int k = 0; k < 4; k++) {
            z = z * 1103515245 + 12345;
            q[i][k] = digitOf((z >>> 16) % 100);
        }
        return q;
    }

    /** Every number four digits make (one to four of them, each once, no leading 0 but 0 itself) into {@code out}: how many, 64 at the most, repeats and all. */
    static int numbers(int[] d, int[] out) {
        int n = 0;
        for (int a = 0; a < 4; a++) {
            out[n++] = d[a];
            if (d[a] == 0) continue;
            for (int b = 0; b < 4; b++) {
                if (b == a) continue;
                out[n++] = d[a] * 10 + d[b];
                for (int c = 0; c < 4; c++) {
                    if (c == a || c == b) continue;
                    out[n++] = d[a] * 100 + d[b] * 10 + d[c];
                    out[n++] = d[a] * 1000 + d[b] * 100 + d[c] * 10 + d[6 - a - b - c];
                }
            }
        }
        return n;
    }

    // ---- the rules ----
    static int len(int x) {
        return x < 10 ? 1 : x < 100 ? 2 : x < 1000 ? 3 : 4;
    }

    /** (1) After {@code last} (-1 = the row is empty) comes a bigger number, at most one digit longer. */
    static boolean fits(int last, int x) {
        return x > last && len(x) <= (last < 0 ? 0 : len(last)) + 1;
    }

    /** (2) Over the top: 1000 itself is not. */
    static boolean over(int x) {
        return x > TOP;
    }

    /** (5) Whether the four digits make {@code x}. */
    static boolean makes(int[] d, int x) {
        int[] all = new int[64];
        for (int i = numbers(d, all) - 1; i >= 0; i--) if (all[i] == x) return true;
        return false;
    }

    /** The number in the row's top cell, -1 if it is empty. */
    int last(int r) {
        return fill[r] == 0 ? -1 : cell[r][fill[r] - 1];
    }

    boolean open(int r, int x) {
        return fill[r] < CELLS && fits(last(r), x);
    }

    /** The smallest number of exactly {@code n} of the four digits that is bigger than {@code last}, -1 if none: two dozen tries at the most. */
    static int bigger(int[] d, int n, int last) {
        int best = -1;
        for (int a = 0; a < 4; a++) {
            if (n > 1 && d[a] == 0) continue;
            for (int b = 0; b < 4; b++) {
                if (n > 1 && b == a) continue;
                for (int c = 0; c < 4; c++) {
                    if (n > 2 && (c == a || c == b)) continue;
                    int v = n == 1 ? d[a] : n == 2 ? d[a] * 10 + d[b] : d[a] * 100 + d[b] * 10 + d[c];
                    if (n == 4) v = v * 10 + d[6 - a - b - c];
                    if (v > last && (best < 0 || v < best)) best = v;
                    if (n < 3) break;
                }
                if (n < 2) break;
            }
        }
        return best;
    }

    /** The smallest number the digits make that the row takes, -1 if none: one as long as the cell before it if there is a bigger one, else the smallest that is a digit longer. */
    int smallest(int[] d, int r) {
        if (fill[r] >= CELLS) return -1;
        int last = last(r), n = last < 0 ? 0 : len(last), best = n == 0 ? -1 : bigger(d, n, last);
        return best >= 0 || n == 4 ? best : bigger(d, n + 1, last);
    }

    /** The smallest rise the digits allow, as row * 10000 + number, -1 if they allow none: a number that stays under the top before one that does not, and of two the same the row with fewer cells. */
    int least(int[] d) {
        int best = -1, bestInc = 0;
        for (int r = 0; r < ROWS; r++) {
            int x = smallest(d, r);
            if (x < 0) continue;
            int inc = x - last(r) + (over(x) ? 100000 : 0);
            if (best < 0 || inc < bestInc || inc == bestInc && fill[r] < fill[best / 10000]) {
                best = r * 10000 + x;
                bestInc = inc;
            }
        }
        return best;
    }

    /** What a rise of {@code inc} adds to a seat's heat when {@code exp10} tenths was to be expected: tenths of the expected rise over it, COOL ~ HOT. */
    static int warmth(int inc, int exp10) {
        return Math.max(COOL, Math.min(HOT, (inc * 10 - exp10) * 10 / exp10));
    }

    /** What a rise of {@code inc} to {@code x} adds to a seat's rise: hundredths of x's band of ten, a hundred or a thousand, RISE_CAP at the most. */
    static int band(int inc, int x) {
        return Math.min(RISE_CAP, inc * 100 / (x < 10 ? 10 : x < 100 ? 100 : 1000));
    }

    /** (3) Whether the seat has a turn this lap and can be voted king at its end. */
    boolean free(int s) {
        return !locked[s];
    }

    /** (4) Who wins once a row is over the top and the last king has locked up two: the builders if both are spoilers. */
    int verdict() {
        return spoiler[pick[0]] && spoiler[pick[1]] ? BUILDERS : FOES;
    }

    boolean won(int s) {
        return spoiler[s] == (winner == FOES);
    }

    /** The winning side first, and within a side whoever was locked up fewer times. */
    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (won(s) && !won(seat) || won(s) == won(seat) && locks[s] < locks[seat]) p++;
        return p;
    }

    String note(int seat) {
        return (spoiler[seat] ? "방해꾼" : "쌓는 쪽") + " 갇힘" + locks[seat] + "번"; // the result card has 89 px for this beside a three-syllable name
    }

    int score() {
        return (won(0) ? 100 : 0) + 9 - Math.min(9, locks[0]);
    }

    String scoreText(int v) {
        return (v >= 100 ? "이김" : "짐") + ", 갇힘 " + (9 - v % 100) + "번";
    }

    String round() {
        return (fill[0] + fill[1]) + "/" + ROWS * CELLS;
    }

    void begin() {
        table.clear();
        int[] seats = new int[P];
        for (int s = 0; s < P; s++) seats[s] = s;
        for (int i = P - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = seats[i];
            seats[i] = seats[j];
            seats[j] = t;
        }
        for (int s = 0; s < P; s++) {
            spoiler[s] = locked[s] = false;
            locks[s] = heat[s] = rise[s] = votes[s] = 0;
            vote[s] = -1;
            for (int o = 0; o < P; o++) know[s][o] = 0;
            for (int i = 0; i < 4; i++) hand[s][i] = 0;
        }
        for (int i = 0; i < SPOILERS; i++) spoiler[seats[i]] = true;
        first = rnd.nextInt(P);
        for (int r = 0; r < ROWS; r++) {
            fill[r] = 0;
            for (int c = 0; c < CELLS; c++) cell[r][c] = by[r][c] = 0;
        }
        for (int i = 0; i < 4; i++) seq[i] = 0;
        for (int i = 0; i < tmp.length; i++) tmp[i] = 0;
        pick[0] = pick[1] = king = -1;
        lap = turnAt = now = wait = jobAt = expSum = expN = npick = winner = ended = overRow = passes = built = nbuilt = used = step = row = cur = 0;
        exp10 = 10;
        last = false;
        msg = "두 줄에 서른 칸을 쌓아요";
        warn = null;
        strip();
        startTurn();
    }

    /** The seat strip: how hot each seat is, or that it sits this lap out. */
    private void strip() {
        for (int s = 0; s < P; s++) table.say(s, locked[s] ? "갇힘" : "의심" + Math.min(999, heat[s]));
    }

    /** Whether seat b plays the spoiler: it is one, and the checks have not made it plain. */
    boolean foe(int b) {
        return spoiler[b] && !plain[b];
    }

    // ---- a turn ----
    private void startTurn() {
        while (turnAt < P && !free((first + turnAt) % P)) turnAt++;
        if (turnAt == P) {
            callVote(false);
            return;
        }
        now = (first + turnAt) % P;
        for (int i = 0; i < 4; i++) hand[now][i] = digitOf(rnd.nextInt(100));
        table.lit(now);
        phase = P_DEAL;
        job = J_EXPECT;
        jobAt = expSum = expN = 0;
        busy = true;
    }

    /**
     * The bots' work. A turn: the rise to be expected of the tower as it stands (a few sample hands a call), then the
     * seat's number. A vote: one bot's ballot a call. A bot king: its two picks.
     */
    boolean think() {
        if (job == J_EXPECT) {
            for (int k = 0; k < PER_THINK && jobAt < SAMPLES; k++, jobAt++) {
                int c = least(SAMPLE[jobAt]);
                if (c < 0) continue;
                expSum += c % 10000 - last(c / 10000);
                expN++;
            }
            if (jobAt < SAMPLES) return false;
            exp10 = expN == 0 ? 10 : Math.max(5, expSum * 10 / expN);
            if (least(hand[now]) < 0) { // no number at all: the turn goes by
                passes++;
                msg = who(now) + " 넣을 수가 없어 넘겼어요";
                table.rumour(msg);
                phase = P_SHOW;
                wait = SHOW_T;
                return true;
            }
            if (bot[now] < 0) {
                built = nbuilt = used = step = row = 0;
                warn = null;
                table.scores = table.all = false;
                phase = P_MINE;
                clock(TURN_T);
                return true;
            }
            job = J_MOVE;
            return false;
        }
        if (job == J_MOVE) {
            int c = choose(now);
            put(now, c / 10000, c % 10000);
            return true;
        }
        if (job == J_VOTES) {
            while (jobAt < P && bot[jobAt] < 0) jobAt++; // the person votes with a key
            if (jobAt < P) {
                vote[jobAt] = ballot(jobAt);
                table.seal(jobAt, true);
                jobAt++;
                return false;
            }
            if (bot[0] < 0) {
                cur = coolest();
                table.lit(cur);
                table.scores = table.all = false;
                clock(VOTE_T);
            } else {
                openVotes();
            }
            return true;
        }
        lockPick(king);
        lockUp();
        return true;
    }

    /** Seat s puts x on the row: false, and nothing happens, unless the rules let it ((1) and (5)). */
    boolean put(int s, int r, int x) {
        if (r < 0 || r >= ROWS || !open(r, x) || !makes(hand[s], x)) return false;
        int inc = x - last(r);
        heat[s] = Math.max(0, heat[s] + warmth(inc, exp10));
        rise[s] += band(inc, x);
        cell[r][fill[r]] = x;
        by[r][fill[r]++] = s;
        table.say(s, "의심" + Math.min(999, heat[s]));
        table.rumour(who(s) + " " + ROW[r] + " 줄에 " + x);
        msg = who(s) + " " + ROW[r] + " 줄에 " + x + " 넣었어요";
        time = full = 0;
        phase = P_SHOW;
        wait = SHOW_T;
        if (over(x)) {
            ended = E_OVER;
            overRow = r;
            msg = ROW[r] + " 줄이 1000을 넘었어요";
            table.rumour(msg);
        }
        sound(over(x) ? Sound.BAD : Sound.MOVE);
        return true;
    }

    private void afterShow() {
        if (ended == E_OVER) {
            callVote(true);
        } else if (fill[0] + fill[1] == ROWS * CELLS) {
            ended = E_FULL;
            winner = BUILDERS;
            reveal();
        } else {
            turnAt++;
            startTurn();
        }
    }

    // ---- the bots ----
    /** How far bot b suspects seat c: the public tallies (rise, and at 어려움 heat as well), and what b went through itself. */
    int suspects(int b, int c) {
        return (bot[b] == HARD ? heat[c] : 0) + rise[c] + know[b][c];
    }

    /** What bot s puts where, as row * 10000 + number. It reads the tower, its own four digits, the public tallies and its own side. */
    int choose(int s) {
        int[] d = hand[s];
        int honest = least(d), lvl = bot[s];
        boolean foe = foe(s);
        if (lvl == EASY) {
            int r = rnd.nextInt(ROWS);
            if (smallest(d, r) < 0) r = 1 - r;
            int low = smallest(d, r);
            if (!foe) return r * 10000 + low;
            int n = numbers(d, tmp), k = 0;
            for (int i = 0; i < n; i++) if (fits(last(r), tmp[i]) && len(tmp[i]) == len(low)) tmp[k++] = tmp[i]; // any number no longer than it has to be
            return r * 10000 + tmp[rnd.nextInt(k)];
        }
        if (!foe) return honest;
        int builders = 0, fellows = 0; // 어려움 looks at the table as an 어려움 builder does: both tallies
        for (int c = 0; c < P; c++) {
            if (c == s) continue;
            if (spoiler[c]) fellows = Math.max(fellows, heat[c] + rise[c]);
            else builders = Math.max(builders, heat[c] + rise[c]);
        }
        boolean dare = lvl == HARD && builders > fellows; // over the top by choice: the two most suspected would not both be spoilers
        int best = honest, bestInc = -1, n = numbers(d, tmp);
        for (int r = 0; r < ROWS; r++) {
            if (fill[r] >= CELLS) continue;
            for (int i = 0; i < n; i++) {
                int x = tmp[i], inc = x - last(r), w = warmth(inc, exp10);
                if (!fits(last(r), x)) continue;
                boolean looks = lvl == NORMAL ? w <= PUSH : Math.max(0, heat[s] + w) + rise[s] + band(inc, x) < builders; // 어려움: still less suspected than the most suspected builder
                if (over(x) ? !dare && (lvl == HARD || !looks) : !looks) continue;
                if (over(x) && dare) inc += 100000;
                if (inc <= bestInc) continue;
                best = r * 10000 + x;
                bestInc = inc;
            }
        }
        return best;
    }

    /** Whom bot b votes king: a seat that is free, not itself. A builder the seat it suspects least, a spoiler its coolest fellow. */
    int ballot(int b) {
        int best = -1, bestN = 0, ties = 0;
        boolean foe = foe(b);
        for (int c = 0; c < P; c++) {
            if (c == b || !free(c)) continue;
            int v = foe && spoiler[c] ? heat[c] - 10000 : suspects(b, c);
            if (best < 0 || v < bestN) {
                best = c;
                bestN = v;
                ties = 1;
            } else if (v == bestN && rnd.nextInt(++ties) == 0) {
                best = c;
            }
        }
        return best;
    }

    /** Whether king k may lock seat c up as its {@code i}th pick: not itself, not twice, and not a seat that has just sat a lap out (the last king may). */
    boolean lockable(int k, int c, int i) {
        return c != k && (i == 0 || c != pick[0]) && (last || !locked[c]);
    }

    /** Bot king k's two picks, into pick[]: a builder the two it suspects most, a spoiler the two hottest builders. */
    void lockPick(int k) {
        boolean foe = foe(k);
        for (int i = 0; i < 2; i++) {
            int best = -1, bestN = 0, ties = 0;
            for (int c = 0; c < P; c++) {
                if (!lockable(k, c, i)) continue;
                int v = foe ? (spoiler[c] ? -10000 : heat[c]) : suspects(k, c);
                if (best < 0 || v > bestN) {
                    best = c;
                    bestN = v;
                    ties = 1;
                } else if (v == bestN && rnd.nextInt(++ties) == 0) {
                    best = c;
                }
            }
            pick[i] = best;
        }
    }

    // ---- the vote, the king, the two locked up ----
    private void callVote(boolean fin) {
        last = fin;
        for (int s = 0; s < P; s++) {
            vote[s] = -1;
            votes[s] = 0;
        }
        pick[0] = pick[1] = king = -1;
        npick = 0;
        table.lit(-1);
        phase = P_VOTE;
        job = J_VOTES;
        jobAt = 0;
        busy = true;
    }

    /** The free seat, not the person, with the least heat: where the person's vote starts. */
    private int coolest() {
        int best = -1;
        for (int c = 1; c < P; c++) if (free(c) && (best < 0 || heat[c] < heat[best])) best = c;
        return best;
    }

    /** The seat the person as king may lock up with the most heat: where each pick starts. */
    private int hottest() {
        int best = -1;
        for (int c = 1; c < P; c++) if (lockable(0, c, npick) && (best < 0 || heat[c] > heat[best])) best = c;
        return best;
    }

    private void cast() {
        vote[0] = cur;
        table.seal(0, true);
        openVotes();
    }

    private void openVotes() {
        time = full = 0;
        table.lit(-1);
        table.open();
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    /** Every vote is open: the free seat with the most is king, the seed picking among level ones. */
    private void crown() {
        table.shut();
        for (int s = 0; s < P; s++) votes[vote[s]]++;
        int ties = 0;
        king = -1;
        for (int c = 0; c < P; c++) {
            if (!free(c)) continue;
            if (king < 0 || votes[c] > votes[king]) {
                king = c;
                ties = 1;
            } else if (votes[c] == votes[king] && rnd.nextInt(++ties) == 0) {
                king = c;
            }
        }
        msg = "임금은 " + seat(king) + " (" + votes[king] + "표)";
        table.rumour(msg);
        table.lit(king);
        phase = P_CROWN;
        wait = CROWN_T;
        sound(Sound.GOOD);
    }

    private void lockIn() {
        pick[npick++] = cur;
        if (npick == 2) {
            lockUp();
        } else {
            cur = hottest();
            table.lit(cur);
            clock(LOCK_T);
        }
    }

    /** The king's two are locked up: whoever sat the last lap out is free again, and a builder locked up remembers the king. */
    private void lockUp() {
        time = full = 0;
        for (int s = 0; s < P; s++) locked[s] = false;
        for (int i = 0; i < 2; i++) {
            locked[pick[i]] = true;
            locks[pick[i]]++;
            if (!foe(pick[i])) know[pick[i]][king] += GRUDGE;
        }
        strip();
        table.lit(-1);
        msg = "임금 " + seat(king) + ": " + seat(pick[0]) + ", " + seat(pick[1]) + " 가둠";
        table.rumour(msg);
        phase = P_LOCKED;
        wait = LOCKED_T;
        sound(Sound.MOVE);
    }

    private void afterLock() {
        if (last) {
            winner = verdict();
            if (winner == BUILDERS) ended = E_FLIP;
            reveal();
        } else {
            lap++;
            turnAt = 0;
            startTurn();
        }
    }

    private void reveal() {
        table.lit(-1);
        phase = P_REVEAL;
        wait = REVEAL_T;
        sound(Sound.BIG);
    }

    /** How many seats' sides are open so far. */
    int shown() {
        return phase == P_END ? P : phase < P_REVEAL || wait == REVEAL_T ? 0 : Math.min(P, (REVEAL_T - wait - 1) / REVEAL_EACH + 1);
    }

    // ---- the person ----
    private void take(int i) {
        if ((used >> i & 1) != 0) return;
        if (nbuilt == 1 && built == 0) {
            warn = "0 뒤에는 숫자를 못 붙여요";
            return;
        }
        built = built * 10 + hand[0][i];
        seq[nbuilt++] = i;
        used |= 1 << i;
        sound(Sound.MOVE);
    }

    /** The next seat from {@code from} going {@code step} that the person may vote for (a king pick: lock up). */
    private int next(int from, int step, boolean lock) {
        for (int k = 1; k < P; k++) {
            int c = ((from + step * k) % P + P) % P;
            if (c != 0 && (lock ? lockable(0, c, npick) : free(c))) return c;
        }
        return from;
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || busy || phase >= P_REVEAL) return;
        if (table.key(code)) return;
        if (code == '7') act = FIRE; // 7 is 5: the result card does not hear it
        if (phase == P_MINE) {
            warn = null;
            if (step == 0) {
                if (code >= '1' && code <= '4') {
                    take(code - '1');
                } else if (code == '*') {
                    if (nbuilt > 0) {
                        used &= ~(1 << seq[--nbuilt]);
                        built /= 10;
                    }
                } else if (act == FIRE && nbuilt > 0) {
                    boolean a = open(0, built), b = open(1, built);
                    if (!a && !b) {
                        warn = "그 수는 어느 줄에도 못 넣어요";
                    } else {
                        step = 1;
                        row = a && (!b || last(0) >= last(1)) ? 0 : 1; // the smaller rise
                    }
                }
            } else if (code == '*') {
                step = 0;
            } else if (act == LEFT || act == RIGHT) {
                if (open(1 - row, built)) row = 1 - row;
                else warn = ROW[1 - row] + " 줄에는 못 넣어요";
            } else if (act == FIRE) {
                put(0, row, built);
            }
        } else if (phase == P_VOTE || phase == P_LOCK) {
            if (act == LEFT || act == RIGHT) {
                cur = next(cur, act == LEFT ? -1 : 1, phase == P_LOCK);
                table.lit(cur);
            } else if (act == FIRE) {
                if (phase == P_VOTE) cast();
                else lockIn();
            }
        }
    }

    void tick() {
        if (phase == P_MINE) {
            if (timeUp()) { // out of time: the smallest rise goes in
                int c = least(hand[0]);
                put(0, c / 10000, c % 10000);
            }
        } else if (phase == P_SHOW) {
            if (--wait <= 0) afterShow();
        } else if (phase == P_VOTE) {
            if (timeUp()) cast(); // out of time: the seat the cursor is on
        } else if (phase == P_OPEN) {
            if (table.opening()) crown();
        } else if (phase == P_CROWN) {
            if (--wait > 0) return;
            if (bot[king] < 0) {
                npick = 0;
                cur = hottest();
                table.lit(cur);
                table.scores = table.all = false;
                phase = P_LOCK;
                clock(LOCK_T);
            } else {
                job = J_LOCK;
                busy = true;
            }
        } else if (phase == P_LOCK) {
            if (timeUp()) lockIn(); // out of time: the seat the cursor is on
        } else if (phase == P_LOCKED) {
            if (--wait <= 0) afterLock();
        } else if (phase == P_REVEAL) {
            int at = REVEAL_T - wait;
            if (at % REVEAL_EACH == 0 && at / REVEAL_EACH < P) table.say(at / REVEAL_EACH, spoiler[at / REVEAL_EACH] ? "방해꾼" : "쌓기");
            if (--wait <= 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    // ---- painting ----
    private void paintTower(Graphics g, int y, int w, boolean me) {
        boolean mine = me && phase == P_MINE && step == 1;
        for (int r = 0; r < ROWS; r++) {
            int ry = y + r * 56, l = last(r);
            g.setColor(mine && row == r ? Ui.ACCENT : Ui.TEXT);
            Arcade.bold(g, ROW[r] + " 줄", 6, ry, TL);
            g.setColor(Ui.SUB);
            g.drawString(fill[r] + "/" + CELLS, 62, ry, TL);
            g.drawString(fill[r] == CELLS ? "다 찼어요" : l < 0 ? "한 자리 수부터" : l + " 넘게, " + LEN[Math.min(3, len(l))] + " 자리까지", w - 6, ry, TR);
            for (int c = 0; c < CELLS; c++) { // the lowest cell is bottom left
                int x = 2 + c % 5 * 47, cy = ry + 13 + (2 - c / 5) * 14;
                boolean ghost = mine && row == r && c == fill[r];
                Ui.pill(g, x, cy, 46, 13, c < fill[r] || ghost ? Ui.RAISED : Ui.CARD);
                if (c < fill[r]) {
                    face(g, by[r][c], x + 8, cy + 6, 5);
                    g.setColor(over(cell[r][c]) ? BAD : Ui.TEXT);
                    g.drawString("" + cell[r][c], x + 17, cy + 1, TL);
                } else if (ghost) {
                    g.setColor(Ui.ACCENT);
                    g.drawString("" + built, x + 17, cy + 1, TL);
                    frame(g, x, cy, 46, 13, 1);
                }
            }
        }
        g.setColor(ended == E_OVER ? BAD : Ui.SUB);
        g.drawString(msg, w / 2, y + 113, TC);
    }

    private void paintBallots(Graphics g, int y, int w, boolean me) {
        g.setColor(Ui.TEXT);
        Arcade.bold(g, last ? "마지막 임금을 뽑아요" : "임금을 뽑아요", w / 2, y, TC);
        for (int s = 0; s < P; s++) {
            int x = 2 + s % 3 * 79, cy = y + 16 + s / 3 * 20;
            Ui.pill(g, x, cy, 77, 18, s == king ? Ui.RAISED : Ui.CARD);
            face(g, s, x + 9, cy + 9, 6);
            if (vote[s] < 0) continue;
            g.setColor(Ui.SUB);
            g.fillTriangle(x + 19, cy + 5, x + 19, cy + 13, x + 24, cy + 9);
            if (phase > P_OPEN || phase == P_OPEN && table.opened() > s || s == 0 && me) {
                face(g, vote[s], x + 33, cy + 9, 6);
                g.setColor(Ui.TEXT);
                g.drawString(seat(vote[s]), x + 43, cy + 3, TL);
            } else {
                g.setColor(Ui.SUB);
                g.drawString("?", x + 30, cy + 3, TL);
            }
        }
        String a, b;
        if (phase <= P_OPEN) {
            a = phase == P_OPEN ? "표를 하나씩 열어요" : busy ? "모두 표를 정하고 있어요" : "누구를 임금으로 뽑을까요";
            b = last ? ROW[overRow] + " 줄이 1000을 넘었어요" : "갇힌 자리는 임금이 못 돼요";
        } else {
            a = "임금은 " + seat(king) + " (" + votes[king] + "표)";
            b = phase == P_LOCKED ? "가둔 자리: " + seat(pick[0]) + ", " + seat(pick[1]) : "임금이 가둘 둘을 골라요";
        }
        g.setColor(phase > P_OPEN ? Ui.ACCENT : Ui.TEXT);
        g.drawString(a, w / 2, y + 78, TC);
        g.setColor(phase == P_LOCKED ? Ui.TEXT : Ui.SUB);
        g.drawString(b, w / 2, y + 92, TC);
        g.setColor(last ? WARN : Ui.SUB);
        g.drawString(last ? "둘 다 방해꾼이면 쌓는 사람들이 이겨요" : "갇힌 둘은 다음 바퀴를 쉬어요", w / 2, y + 106, TC);
    }

    private void paintReveal(Graphics g, int y, int w) {
        int open = shown(), k = 0;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "누가 방해꾼인지 밝혀요", w / 2, y, TC);
        g.setColor(Ui.SUB);
        g.drawString(ended == E_FULL ? "서른 칸을 다 채웠어요" : ROW[overRow] + " 줄이 1000을 넘었어요", w / 2, y + 15, TC);
        if (ended != E_FULL) g.drawString("마지막 임금 " + seat(king) + ": " + seat(pick[0]) + ", " + seat(pick[1]) + " 가둠", w / 2, y + 28, TC);
        for (int s = 0; s < P; s++) {
            if (!spoiler[s]) continue;
            int x = 12 + k++ * 74;
            Ui.pill(g, x, y + 43, 68, 38, s < open ? Ui.BAD_BG : Ui.CARD);
            if (s < open) {
                face(g, s, x + 34, y + 55, 8);
                g.setColor(Ui.TEXT);
                g.drawString(seat(s), x + 34, y + 66, TC);
            } else {
                g.setColor(Ui.SUB);
                g.drawString("?", x + 34, y + 56, TC);
            }
        }
        if (open < P) return;
        g.setColor(won(0) ? GOOD : BAD);
        Arcade.bold(g, winner == BUILDERS ? "쌓는 사람들이 이겼어요" : "방해꾼들이 이겼어요", w / 2, y + 87, TC);
        g.setColor(Ui.SUB);
        g.drawString(ended == E_FULL ? "탑이 1000을 넘지 않았어요" : ended == E_FLIP ? "가둔 둘이 모두 방해꾼이라 뒤집혔어요" : "가둔 둘에 쌓는 사람이 있었어요", w / 2, y + 102, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, picking = me && !busy && (phase == P_VOTE || phase == P_LOCK);
        table.paint(g, top);
        for (int s = 0; s < P; s++) { // on the strip: bars over a seat locked up, a crown by the king, a mark on a spoiler person's fellows
            int[] c = table.cell(s, top);
            int cx = c[0] + c[2] / 2;
            if (locked[s] && phase < P_REVEAL) {
                g.setColor(Ui.FAINT);
                for (int i = 0; i < 4; i++) g.fillRect(cx - 8 + i * 5, c[1] + 3, 2, 19);
            }
            if (s == king && phase >= P_CROWN && phase < P_REVEAL) {
                g.setColor(Ui.ACCENT);
                g.fillRect(cx - 20, c[1] + 10, 9, 4);
                for (int i = 0; i < 3; i++) g.fillTriangle(cx - 20 + i * 3, c[1] + 10, cx - 17 + i * 3, c[1] + 10, cx - 19 + i * 3, c[1] + 5);
            }
            if (me && spoiler[0] && spoiler[s] && s != 0 && phase < P_REVEAL) {
                g.setColor(BAD);
                g.fillRect(c[0] + c[2] - 9, c[1] + 4, 5, 5);
            }
            if (picking && s == cur) {
                g.setColor(Ui.ACCENT);
                frame(g, c[0], c[1], c[2], c[3], 2);
            }
        }
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        if (phase >= P_REVEAL) paintReveal(g, y, w);
        else if (phase >= P_VOTE) paintBallots(g, y, w, me);
        else paintTower(g, y, w, me);
        // what is the person's: the four digits, the number in the making, its side, what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        boolean dealt = me && now == 0 && phase <= P_SHOW;
        for (int i = 0; i < 4; i++) {
            boolean spent = (used >> i & 1) != 0 && phase == P_MINE;
            Ui.pill(g, 32 + i * 21, my + 4, 18, 15, !dealt ? Ui.RAISED : spent ? Ui.PAPER_DIM : Ui.PAPER);
            if (dealt && !spent) {
                g.setColor(Ui.INK);
                g.drawString("" + hand[0][i], 41 + i * 21, my + 6, TC);
            }
        }
        if (me && phase == P_MINE && nbuilt > 0) {
            g.setColor(Ui.ACCENT);
            Arcade.bold(g, "" + built, 122, my + 6, TL);
        }
        if (me) {
            g.setColor(spoiler[0] ? BAD : GOOD);
            g.drawString(spoiler[0] ? "나는 방해꾼" : "나는 쌓는 사람", w - 10, my + 6, TR);
        }
        String info, keys;
        boolean act = false;
        if (phase >= P_REVEAL) {
            info = "갇힌 횟수 " + locks[0] + "번";
            keys = phase == P_END ? place(0) + "등이에요" : "한 자리씩 밝혀요";
        } else if (me && phase == P_MINE) {
            act = true;
            info = warn != null ? warn : step == 1 ? "수 " + built + ", " + ROW[row] + " 줄에 넣어요" : nbuilt == 0 ? "숫자를 골라 수를 만들어요" : "수 " + built + ", 5 로 정해요";
            keys = step == 1 ? "4 6 줄 바꾸기  5 넣기  * 다시" : "1 2 3 4 고르기  * 지우기  5 정하기";
        } else if (picking) {
            act = true;
            info = phase == P_VOTE ? "임금으로 뽑을 자리: " + seat(cur) : "가둘 자리 " + (npick + 1) + "번째: " + seat(cur);
            keys = phase == P_VOTE ? "4 6 고르기  5 뽑기" : "4 6 고르기  5 가두기";
        } else {
            info = me && spoiler[0] ? "방해꾼 한편: " + fellows() : me && locked[0] ? "갇혀서 이번 바퀴는 쉬어요" : (lap + 1) + "바퀴째, " + (fill[0] + fill[1]) + "칸 쌓았어요";
            keys = "# 점수판  0 소문";
        }
        g.setColor(warn != null && act ? WARN : Ui.TEXT);
        g.drawString(info, w / 2, my + 23, TC);
        g.setColor(act ? Ui.ACCENT : Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        table.paintOver(g, this, top, bottom, heat, "점 의심"); // the table's board ranks by the number: here the first is the most suspected, so the unit says what it counts
    }

    private String fellows() {
        String s = "";
        for (int c = 1; c < P; c++) if (spoiler[c]) s += (s.length() > 0 ? ", " : "") + seat(c);
        return s;
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "아홉 가운데 셋은 방해꾼이에요", "나머지 여섯은 쌓는 사람이에요", "누가 방해꾼인지는", "방해꾼끼리만 알아요", "두 줄에 열다섯 칸씩", "서른 칸을 다 채우면 쌓는 쪽 승"},
            {"수 넣기", "차례에 나만 보는 숫자 넷을 받아요", "그 숫자로 한 자리에서 네 자리", "수를 만들어 한 줄에 넣어요", "같은 줄 앞 칸보다 커야 하고", "자릿수는 한 번에 하나만 늘어요", "줄의 첫 칸은 한 자리 수예요"},
            {"1000 과 마지막 임금", "한 줄이 1000 을 넘으면", "방해꾼 쪽이 이겨요", "딱 1000 은 넘은 것이 아니에요", "그때 마지막 임금을 뽑아요", "임금이 가둔 둘이 모두 방해꾼이면", "쌓는 사람들이 뒤집어 이겨요"},
            {"임금과 가두기", "한 바퀴가 끝나면 표로", "임금을 뽑아요", "임금은 둘을 가둬요", "갇힌 둘은 다음 바퀴에 못 넣고", "임금으로도 못 뽑혀요", "표가 같으면 추첨이에요"},
            {"의심 점수", "넣을 수 있었을 가장 작은 수보다", "크게 올릴수록 의심이 쌓여요", "자리마다 의심 점수가 보여요", "넣을 수 있는 수가 있으면 꼭 넣어요", "1000 을 넘는 수뿐이어도 넣어요", "순위는 이긴 쪽, 덜 갇힌 순이에요"},
            {"키와 시간", "1 2 3 4 로 숫자를 골라요", "* 지우기, 5 로 수를 정해요", "4 6 으로 줄을 골라 5 로 넣어요", "표와 가두기도 4 6 과 5 예요", "7 은 5 와 같아요. # 점수판, 0 소문","차례 25초, 표와 가두기 8초"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        String[] n = {"3", "8", "12", "47", "150"};
        for (int i = 0; i < 5; i++) {
            Ui.pill(g, cx - 85 + i * 35, y + 2, 31, 16, i == 4 ? Ui.ACCENT : Ui.PAPER);
            g.setColor(Ui.INK);
            g.drawString(n[i], cx - 70 + i * 35, y + 4, TC);
        }
        return 22;
    }
}
