/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 모르는 기호 (G37): the person against one rival. A problem is two numbers with a sign nobody knows between
 * them. What the sign does is one of our own 120 rules (forty shapes, each with a number 1 ~ 3 in it: apply()),
 * drawn by the seed. The two find it out by asking: one gives a number 1 ~ 20, then the other, and the sign's
 * value for «first number, second number» goes up as a hint. Giving the problem's own two numbers in the
 * problem's order is refused. Once a hint is up, whoever presses 5 first within 30 seconds writes the answer to
 * the problem: right +1, wrong (or nothing written in 15 seconds) −1 and the other may answer or let it go.
 * Nobody right: numbers again, the one who gave first now gives second. After eight hints without an answer the
 * problem is over. Five problems; level after five, one more, three times at the most.
 *
 * The bots hold the whole table of rules and strike out what a hint contradicts, or a wrong answer (all in
 * think(), a slice of the table at a time). A bot presses only when every rule it has left gives the problem one
 * answer, and then at a tick drawn from its level's range (PRESS: 15 ~ 28 s after the hint, 9 ~ 20 s, 4 ~ 12 s).
 * How soon it gets there is its level too: a bot takes a hint in only READ times in a hundred (18, 28, 40),
 * because one hint taken in nearly always leaves one answer: a bot that read every hint answered after 1.3 hints,
 * which no person can. The number it gives is the one that splits its rules into the most different values
 * (쉬움: any number). A bot reads the hints and the wrong answers, never the rule: what it does is the same
 * whatever the hidden rule is changed to (../../test/UnknownSymbolCheck holds that).
 *
 * Away from 세부기획 문서의 G37 절, and why:
 * - The plan lets a bot press with 1 (쉬움), 2 (보통) or 3 (어려움) rules left. A press with more than one answer
 *   left is a guess at −1 that hands the other the answer: measured, it only costs the stronger bot (어려움 against
 *   쉬움 falls from 94 wins in a hundred to 84, with 55 wrong answers; the check prints that series, GATE). Here
 *   every level presses on one answer, and the levels are how many hints a bot takes in and how fast it presses.
 * - The two give their numbers one after the other, in the open, the first giver changing with every hint: the
 *   first number goes in front, and refusing the problem's own pair is then a thing the second giver sees.
 * - 15 seconds to write an answer after pressing, 10 to give a number; the other side's chance may be let go
 *   without losing a point. The rule is shown in words when the problem is over. # presses as 5 does.
 */

import javax.microedition.lcdui.Graphics;

final class UnknownSymbol extends Game {
    static final int SHAPES = 40, RULES = SHAPES * 3, MAXN = 20, PROBLEMS = 5, EXTRA = 3, HINTS = 8, MANY = 4, WRONGS = 4;
    static final int GIVE_T = 100, RACE_T = 300, TYPE_T = 150, BOT_T = 15, SHOW_T = 25, REST_T = 45;
    /** Every value a rule gives for two numbers 1 ~ 20 is LOW or more and under LOW + SPAN. */
    static final int LOW = -64, SPAN = 2112;
    /** Per level: of a hundred hints a bot takes in this many, and it presses at a tick drawn from [from, to) after the hint. */
    static final int[] READ = {18, 28, 40};
    static final int[][] PRESS = {{150, 280}, {90, 200}, {40, 120}};
    /** Per level: a bot presses with this many different answers left, or fewer. The check sets the plan's 1 2 3 to measure them. */
    static final int[] GATE = {1, 1, 1};
    static final int P_MAKE = 0, P_GIVE = 1, P_RACE = 2, P_TYPE = 3, P_SHOW = 4, P_REST = 5, P_END = 6;
    static final int J_MAKE = 0, J_PICK = 1, J_HINT = 2, J_WRONG = 3;
    /** The rule of the help page's picture: twice the first number and the second. */
    static final int EXAMPLE = 5 * 3 + 1;
    /** A rule in words, by shape: K is its number, J one more. */
    static final String[] WORDS = {
        "두 수를 곱하고 K 만큼 더해요", "두 수의 곱에 앞 수의 K배를 더해요", "두 수의 곱에 뒤 수의 K배를 더해요", "두 수의 곱에서 앞 수의 K배를 빼요",
        "두 수의 곱에서 뒤 수의 K배를 빼요", "앞 수의 K배에 뒤 수를 더해요", "앞 수에 뒤 수의 J배를 더해요", "앞 수의 J배에서 뒤 수를 빼요",
        "뒤 수의 J배에서 앞 수를 빼요", "두 수의 차의 J배예요", "두 수의 차를 제곱하고 K 만큼 더해요", "두 수의 합의 J배예요",
        "앞 수의 제곱에 뒤 수의 K배를 더해요", "뒤 수의 제곱에 앞 수의 K배를 더해요", "두 수의 제곱을 더하고 K 만큼 더해요", "앞 수의 제곱의 J배에서 뒤 수를 빼요",
        "큰 수의 J배에 작은 수를 더해요", "큰 수의 제곱에서 작은 수의 K배를 빼요", "작은 수의 제곱에 큰 수의 K배를 더해요", "두 수의 자릿수를 다 더하고 K 만큼 더해요",
        "두 수를 이어 붙이고 K 만큼 더해요", "뒤 수와 앞 수를 이어 붙이고 K 만큼 빼요", "합에 앞 수를 곱하고 K 만큼 더해요", "두 수를 더하고 K 만큼 더해요",
        "두 수의 차에 K 만큼 더해요", "두 수에 K 만큼씩 더해서 곱해요", "두 수의 곱의 J배예요", "큰 수의 제곱에 작은 수의 K배를 더해요",
        "두 수의 곱에서 합을 K번 빼요", "두 수의 곱에 합을 K번 더해요", "두 수의 합을 제곱하고 K 만큼 더해요", "합에 뒤 수를 곱하고 K 만큼 더해요",
        "작은 수부터 큰 수까지 더하고 K 더해요", "앞 수의 10배에 뒤 수의 K배를 더해요", "뒤 수의 10배에 앞 수의 K배를 더해요", "두 수의 합과 차를 곱하고 K 만큼 더해요",
        "두 수의 자릿수 합을 곱하고 K 만큼 더해요", "곱의 자릿수를 다 더하고 K 만큼 더해요", "두 수의 곱에 차를 K번 더해요", "큰 수의 J배에서 작은 수를 빼요",
    };

    /** The problem: the hidden rule and its two numbers. Nothing a bot does reads {@code rule}. */
    int rule, pa, pb;
    int phase, prob, first, turns, lead, giver, hints, turn, wait, typed, said, saidBy, solver, elapsed, refT, nwrong;
    boolean chance, saidRight;
    /** The hints so far (first number, second number, value), the two numbers being given, and the wrong answers heard. */
    final int[] ha = new int[HINTS], hb = new int[HINTS], hv = new int[HINTS], given = new int[2], wrong = new int[2 * HINTS];
    final int[] pts = new int[2];
    /** What every rule would answer to the problem, and by seat: the rules a bot has left, how many answers they give (MANY + 1 = more), the likeliest, the tick it presses at (0 = it does not). */
    final int[] ans = new int[RULES];
    final boolean[][] alive = new boolean[2][RULES];
    final int[] kinds = new int[2], best = new int[2], pressAt = new int[2];
    /** The bot job running, how far it is and whose it is; and choosing a number: the stand-in for the other's number, where the search began, the best so far. */
    int job, jobAt, jobSeat, ruleAt, score, probe, off, bestN, bestScore;
    boolean reads;
    /** Counting different values without sorting: a value's cell holds the number of the count that last saw it. Never reset: the numbers only go up. */
    private final int[] stamp = new int[SPAN];
    private int stampNo;

    int id() {
        return 37;
    }

    int tags() {
        return tags(DEDUCE, 0, BUNDLE2);
    }

    String name() {
        return "모르는 기호";
    }

    int seats() {
        return 2;
    }

    /** The sign nobody knows, within {@code r} of (cx, cy), in the colour set. */
    static void sign(Graphics g, int cx, int cy, int r) {
        g.fillTriangle(cx - r, cy, cx + r, cy, cx, cy - r);
        g.fillTriangle(cx - r, cy, cx + r, cy, cx, cy + r);
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.PAPER);
        g.fillRect(cx - 11, cy - 3, 5, 6);
        g.fillRect(cx + 6, cy - 3, 5, 6);
        g.setColor(Ui.KIND[DEDUCE - 1]);
        sign(g, cx, cy, 5);
    }

    // ---- the rules ----
    static int digits(int n) {
        int s = 0;
        for (; n > 0; n /= 10) s += n % 10;
        return s;
    }

    /** a and b written one after the other, as one number. */
    static int join(int a, int b) {
        return (b < 10 ? a * 10 : a * 100) + b;
    }

    /** What rule {@code rule} makes of a in front and b behind. */
    static int apply(int rule, int a, int b) {
        int k = rule % 3 + 1, j = k + 1, hi = Math.max(a, b), lo = Math.min(a, b);
        switch (rule / 3) {
            case 0: return a * b + k;
            case 1: return a * b + k * a;
            case 2: return a * b + k * b;
            case 3: return a * b - k * a;
            case 4: return a * b - k * b;
            case 5: return k * a + b;
            case 6: return a + j * b;
            case 7: return j * a - b;
            case 8: return j * b - a;
            case 9: return j * (hi - lo);
            case 10: return (hi - lo) * (hi - lo) + k;
            case 11: return j * (a + b);
            case 12: return a * a + k * b;
            case 13: return b * b + k * a;
            case 14: return a * a + b * b + k;
            case 15: return j * a * a - b;
            case 16: return j * hi + lo;
            case 17: return hi * hi - k * lo;
            case 18: return lo * lo + k * hi;
            case 19: return digits(a) + digits(b) + k;
            case 20: return join(a, b) + k;
            case 21: return join(b, a) - k;
            case 22: return (a + b) * a + k;
            case 23: return a + b + k;
            case 24: return hi - lo + k;
            case 25: return (a + k) * (b + k);
            case 26: return j * a * b;
            case 27: return hi * hi + k * lo;
            case 28: return a * b - k * (a + b);
            case 29: return a * b + k * (a + b);
            case 30: return (a + b) * (a + b) + k;
            case 31: return (a + b) * b + k;
            case 32: return (hi + lo) * (hi - lo + 1) / 2 + k;
            case 33: return 10 * a + k * b;
            case 34: return 10 * b + k * a;
            case 35: return (a + b) * (hi - lo) + k;
            case 36: return digits(a) * digits(b) + k;
            case 37: return digits(a * b) + k;
            case 38: return a * b + k * (hi - lo);
            default: return j * hi - lo;
        }
    }

    /** The rule as the screen says it once the problem is over. */
    static String words(int rule) {
        String w = WORDS[rule / 3];
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            if (c == 'K') s.append(rule % 3 + 1);
            else if (c == 'J') s.append(rule % 3 + 2);
            else s.append(c);
        }
        String out = s.toString();
        int once = out.indexOf("의 1배"); // 「앞 수의 1배를」 is 「앞 수를」
        return once < 0 ? out : out.substring(0, once) + out.substring(once + 4);
    }

    // ---- a round ----
    void begin() {
        pts[0] = pts[1] = 0;
        prob = turns = refT = 0;
        first = rnd.nextInt(2);
        phase = P_MAKE;
        job(J_MAKE, 0);
    }

    private void job(int j, int seat) {
        job = j;
        jobAt = ruleAt = 0;
        jobSeat = seat;
        busy = true;
    }

    boolean think() {
        busy = false; // whatever this slice keeps going or opens says so again
        if (job == J_MAKE) make();
        else if (job == J_PICK) pick();
        else if (job == J_HINT) hint();
        else struck();
        return !busy;
    }

    /** A new problem: a rule and two numbers whose answer is a natural number, then what every rule would answer, thirty rules a slice. */
    private void make() {
        if (jobAt == 0) {
            do {
                rule = rnd.nextInt(RULES);
                pa = 1 + rnd.nextInt(MAXN);
                pb = 1 + rnd.nextInt(MAXN);
            } while (apply(rule, pa, pb) < 1);
            hints = nwrong = 0;
            solver = said = -1;
            saidRight = chance = false;
        }
        int end = Math.min(RULES, jobAt + 30);
        for (int r = jobAt; r < end; r++) {
            ans[r] = apply(r, pa, pb);
            alive[0][r] = alive[1][r] = true;
        }
        jobAt = end;
        if (end < RULES) {
            busy = true;
            return;
        }
        kinds[0] = kinds[1] = MANY + 1;
        best[0] = best[1] = pressAt[0] = pressAt[1] = 0;
        toGive();
    }

    /** Numbers for the next hint: the one who gave second last time gives first. */
    private void toGive() {
        lead = (first + turns++) % 2;
        given[0] = given[1] = 0;
        phase = P_GIVE;
        await(lead);
    }

    private void await(int s) {
        giver = s;
        if (bot[s] >= 0) {
            job(J_PICK, s);
        } else {
            typed = -1;
            clock(GIVE_T);
        }
    }

    /** Whether seat s may give n now: 1 ~ 20, and not the problem's second number behind the problem's first. */
    boolean allowed(int s, int n) {
        return n >= 1 && n <= MAXN && !(s != lead && given[0] == pa && n == pb);
    }

    /** Seat s gives n: the first to give fills the front, the second the back, and the hint goes up. */
    boolean give(int s, int n) {
        if (phase != P_GIVE || s != giver || !allowed(s, n)) return false;
        time = full = 0;
        sound(Sound.MOVE);
        if (s == lead) {
            given[0] = n;
            await(1 - lead);
        } else {
            given[1] = n;
            ha[hints] = given[0];
            hb[hints] = n;
            hv[hints++] = apply(rule, given[0], n);
            job(J_HINT, 0);
        }
        return true;
    }

    /** A bot's number, forty rules of one candidate a slice: the one for which the rules it has left give the most different values. 쉬움 gives any. */
    private void pick() {
        int s = jobSeat;
        if (jobAt == 0 && ruleAt == 0) {
            if (bot[s] == EASY) {
                int n;
                do n = 1 + rnd.nextInt(MAXN); while (!allowed(s, n));
                give(s, n);
                return;
            }
            probe = 1 + rnd.nextInt(MAXN); // giving first, it cannot know the number that will follow
            off = rnd.nextInt(MAXN);
            bestN = 0;
            bestScore = -1;
        }
        int n = (off + jobAt) % MAXN + 1;
        if (allowed(s, n)) {
            if (ruleAt == 0) {
                score = 0;
                stampNo++;
            }
            int end = Math.min(RULES, ruleAt + 40);
            for (int r = ruleAt; r < end; r++) {
                if (!alive[s][r]) continue;
                int v = (s == lead ? apply(r, n, probe) : apply(r, given[0], n)) - LOW;
                if (stamp[v] != stampNo) {
                    stamp[v] = stampNo;
                    score++;
                }
            }
            ruleAt = end;
            if (end < RULES) {
                busy = true;
                return;
            }
            if (score > bestScore) {
                bestScore = score;
                bestN = n;
            }
        }
        ruleAt = 0;
        if (++jobAt < MAXN) busy = true;
        else give(s, bestN);
    }

    /** The new hint, a seat at a time: a bot that takes it in strikes out the rules that say otherwise. Then the race is on. */
    private void hint() {
        int s = jobSeat, h = hints - 1;
        if (jobAt == 0) reads = bot[s] >= 0 && rnd.nextInt(100) < READ[bot[s]];
        if (reads) {
            int end = Math.min(RULES, jobAt + 30);
            for (int r = jobAt; r < end; r++) if (alive[s][r] && apply(r, ha[h], hb[h]) != hv[h]) alive[s][r] = false;
            jobAt = end;
            if (end < RULES) {
                busy = true;
                return;
            }
            count(s);
        }
        if (s == 0) {
            job(J_HINT, 1);
            return;
        }
        for (int d = 0; d < 2; d++) pressAt[d] = bot[d] >= 0 && kinds[d] <= GATE[bot[d]] ? PRESS[bot[d]][0] + rnd.nextInt(PRESS[bot[d]][1] - PRESS[bot[d]][0]) : 0;
        phase = P_RACE;
        elapsed = 0;
        clock(RACE_T);
    }

    /** A wrong answer is a hint too: no bot keeps a rule that would have given it. */
    private void struck() {
        int s = jobSeat;
        if (bot[s] >= 0) {
            for (int r = 0; r < RULES; r++) if (ans[r] == said) alive[s][r] = false;
            count(s);
        }
        if (s == 0) job(J_WRONG, 1);
        else proceed();
    }

    /** How many different answers seat s's rules give the problem (past MANY it stops counting), and the one most of them give. */
    private void count(int s) {
        int[] v = new int[MANY], c = new int[MANY];
        int n = 0, top = 0;
        for (int r = 0; r < RULES && n <= MANY; r++) {
            if (!alive[s][r]) continue;
            int i = 0;
            while (i < n && v[i] != ans[r]) i++;
            if (i == MANY) {
                n++;
                break;
            }
            if (i == n) v[n++] = ans[r];
            if (++c[i] > c[top]) top = i;
        }
        kinds[s] = n;
        best[s] = v[top];
    }

    /** Seat s is first to press: it writes the answer. */
    void press(int s) {
        if (phase != P_RACE) return;
        chance = false;
        toType(s);
        sound(s == 0 ? Sound.TOGGLE : Sound.MOVE);
    }

    private void toType(int s) {
        turn = s;
        phase = P_TYPE;
        time = full = 0;
        if (bot[s] >= 0) {
            wait = BOT_T;
        } else {
            typed = -1;
            clock(TYPE_T);
        }
    }

    /** Seat s answers v (under 0: it wrote nothing in time): right +1 and the problem is over, wrong −1. */
    void answer(int s, int v) {
        if (phase != P_TYPE || s != turn) return;
        saidRight = v == apply(rule, pa, pb);
        pts[s] += saidRight ? 1 : -1;
        said = v;
        saidBy = s;
        if (!saidRight && v >= 0) {
            if (nwrong == wrong.length) System.arraycopy(wrong, 1, wrong, 0, --nwrong);
            wrong[nwrong++] = v;
        }
        show();
        sound(saidRight ? s == 0 ? Sound.GOOD : Sound.TOGGLE : Sound.BAD);
        if (!saidRight && s == 0) buzz(100);
    }

    /** The one given the chance lets it go: nothing is lost. */
    void skip(int s) {
        if (phase != P_TYPE || s != turn || !chance) return;
        said = -1;
        saidBy = s;
        saidRight = false;
        show();
    }

    private void show() {
        phase = P_SHOW;
        wait = SHOW_T;
        time = full = 0;
    }

    private void after() {
        if (saidRight) rest(saidBy);
        else if (said >= 0) job(J_WRONG, 0);
        else proceed();
    }

    /** After a wrong answer: the other's chance, and after that the next hint. */
    private void proceed() {
        if (chance) {
            more();
            return;
        }
        chance = true;
        toType(1 - turn);
    }

    private void more() {
        if (hints == HINTS) rest(-1);
        else toGive();
    }

    private void rest(int by) {
        solver = by;
        phase = P_REST;
        wait = REST_T;
        time = full = 0;
    }

    private void next() {
        prob++;
        if (prob >= PROBLEMS && (pts[0] != pts[1] || prob == PROBLEMS + EXTRA)) {
            phase = P_END;
            over = true;
        } else {
            job(J_MAKE, 0);
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        boolean digit = code >= '0' && code <= '9', send = code == '#' || act == SOFT;
        if (phase == P_GIVE && giver == 0) {
            if (digit) {
                int v = (typed < 0 ? 0 : typed * 10) + code - '0';
                if (v > MAXN) v = code - '0';
                typed = v < 1 ? -1 : v;
            } else if (code == '*') {
                typed = typed < 10 ? -1 : typed / 10;
            } else if (send && typed > 0 && !give(0, typed)) {
                refT = 20;
                sound(Sound.BAD);
            }
        } else if (phase == P_RACE) {
            if (act == FIRE || code == '#') press(0); // # as well: a key the result card does not hear, for the key lists
        } else if (phase == P_TYPE && turn == 0) {
            if (digit) {
                if (typed < 100000) typed = (typed < 0 ? 0 : typed * 10) + code - '0';
            } else if (code == '*') {
                typed = typed < 10 ? -1 : typed / 10;
            } else if (send) {
                if (typed >= 0) answer(0, typed);
                else skip(0);
            }
        }
    }

    void tick() {
        if (refT > 0) refT--;
        if (phase == P_GIVE) {
            if (!timeUp()) return;
            int n = typed; // out of time: what is written if it may be given, else any number that may
            while (!allowed(giver, n)) n = 1 + rnd.nextInt(MAXN);
            give(giver, n);
        } else if (phase == P_RACE) {
            elapsed++;
            for (int s = 0; s < 2 && phase == P_RACE; s++) if (pressAt[s] == elapsed) press(s);
            if (phase == P_RACE && timeUp()) more();
        } else if (phase == P_TYPE) {
            if (bot[turn] >= 0) {
                if (--wait > 0) return;
                if (chance && kinds[turn] > GATE[bot[turn]]) skip(turn);
                else answer(turn, best[turn]);
            } else if (timeUp()) {
                if (typed < 0 && chance) skip(turn);
                else answer(turn, typed);
            }
        } else if (phase == P_SHOW) {
            if (--wait == 0) after();
        } else if (phase == P_REST && --wait == 0) {
            next();
        }
    }

    // ---- result ----
    String soft() {
        return bot[0] < 0 && (phase == P_GIVE && giver == 0 || phase == P_TYPE && turn == 0) ? "내기" : null;
    }

    String round() {
        int p = over ? prob - 1 : prob; // once over, the problem last played
        return p < PROBLEMS ? p + 1 + "/" + PROBLEMS : "한 문제 더";
    }

    int place(int seat) {
        return pts[1 - seat] > pts[seat] ? 2 : 1;
    }

    String note(int seat) {
        return pts[seat] + "점";
    }

    int score() {
        return pts[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    /** 「a ◆ b = v」 with the sign at x. */
    private void row(Graphics g, int x, int y, int a, int b, String v, int color, boolean bold) {
        g.setColor(tint());
        sign(g, x, y + lineH / 2, 4);
        g.setColor(color);
        if (bold) {
            Arcade.bold(g, "" + a, x - 9, y, TR);
            Arcade.bold(g, b + " = " + v, x + 9, y, TL);
        } else {
            g.drawString("" + a, x - 9, y, TR);
            g.drawString(b + " = " + v, x + 9, y, TL);
        }
    }

    /** A number being given or written: lit while it is the person's to write. */
    private void slot(Graphics g, int cx, int y, String s, boolean mine) {
        if (mine) Ui.pill(g, cx - 34, y - 3, 68, lineH + 6, Ui.ACCENT);
        g.setColor(mine ? Ui.INK : Ui.TEXT);
        Arcade.bold(g, mine ? s + (frame() % 4 < 2 ? "_" : "") : s, cx, y, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        if (phase == P_MAKE) {
            g.setColor(Ui.TEXT);
            g.drawString("문제를 만들고 있어요", w / 2, top + 100, TC);
            return;
        }
        boolean me = bot[0] < 0, done = phase >= P_REST;
        for (int d = 0; d < 2; d++) {
            int x = 6 + d * 116;
            Ui.panel(g, x, top + 2, 112, 20);
            face(g, d, x + 12, top + 12, 7);
            if (d == 0) Arcade.bold(g, seat(d), x + 24, top + 6, TL);
            else g.drawString(seat(d), x + 24, top + 6, TL);
            Arcade.bold(g, pts[d] + "점", x + 106, top + 6, TR);
        }
        Ui.panel(g, 6, top + 26, w - 12, 24);
        row(g, w / 2 - 14, top + 32, pa, pb, done ? "" + apply(rule, pa, pb) : "?", done ? GOOD : Ui.TEXT, true);
        Ui.panel(g, 6, top + 54, w - 12, 62);
        if (hints == 0) {
            g.setColor(Ui.SUB);
            g.drawString("힌트가 아직 없어요", w / 2, top + 79, TC);
        }
        for (int i = 0; i < hints; i++) row(g, 44 + i / 4 * 116, top + 58 + i % 4 * 14, ha[i], hb[i], "" + hv[i], i == hints - 1 ? Ui.TEXT : Ui.SUB, false);
        if (nwrong > 0) {
            String s = "틀린 답";
            for (int i = Math.max(0, nwrong - WRONGS); i < nwrong; i++) s += " " + wrong[i];
            g.setColor(BAD);
            g.drawString(s, 10, top + 120, TL);
        }
        int y = top + 136;
        Ui.panel(g, 6, y, w - 12, 62);
        String s = null;
        int color = Ui.SUB;
        if (phase == P_GIVE) {
            for (int k = 0; k < 2; k++) {
                int by = k == 0 ? lead : 1 - lead, cx = 64 + k * 112;
                boolean mine = me && by == 0 && giver == 0 && given[k] == 0;
                g.setColor(Ui.SUB);
                g.drawString(seat(by) + (k == 0 ? " 앞 수" : " 뒤 수"), cx, y + 6, TC);
                slot(g, cx, y + 26, given[k] > 0 ? "" + given[k] : mine ? typed < 0 ? "" : "" + typed : "?", mine);
            }
            if (refT > 0) {
                g.setColor(BAD);
                g.drawString("문제의 두 수는 함께 못 내요", w / 2, y + 46, TC);
            }
            if (me && giver == 0) {
                s = "숫자를 쓰고 # 으로 내요  * 지우기";
                color = Ui.ACCENT;
            } else {
                s = who(giver) + " 수를 고르고 있어요";
            }
        } else if (phase == P_RACE) {
            g.setColor(Ui.SUB);
            g.drawString("새 힌트", w / 2, y + 8, TC);
            row(g, w / 2 - 14, y + 28, ha[hints - 1], hb[hints - 1], "" + hv[hints - 1], Ui.TEXT, true);
            if (me) {
                s = "답을 알면 5 를 눌러요";
                color = Ui.ACCENT;
            }
        } else if (phase == P_TYPE) {
            boolean mine = me && turn == 0;
            g.setColor(Ui.TEXT);
            g.drawString(chance ? seat(turn) + "에게 기회가 왔어요" : who(turn) + " 먼저 눌렀어요", w / 2, y + 8, TC);
            slot(g, w / 2, y + 30, mine ? "답 " + (typed < 0 ? "" : "" + typed) : "답 ?", mine);
            if (mine) {
                s = chance ? "답을 쓰거나 # 으로 넘겨요" : "답을 쓰고 # 으로 내요  * 지우기";
                color = Ui.ACCENT;
            } else {
                s = who(turn) + " 답을 쓰고 있어요";
            }
        } else if (phase == P_SHOW) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, said >= 0 ? seat(saidBy) + "의 답 " + said : chance ? who(saidBy) + " 넘겼어요" : who(saidBy) + " 답을 못 썼어요", w / 2, y + 12, TC);
            if (said >= 0 || !chance) {
                g.setColor(saidRight ? GOOD : BAD);
                g.drawString(saidRight ? "맞았어요. 1점을 얻어요" : "틀렸어요. 1점을 잃어요", w / 2, y + 34, TC);
            }
        } else {
            g.setColor(solver < 0 ? Ui.SUB : solver == 0 ? GOOD : Ui.TEXT);
            Arcade.bold(g, solver < 0 ? "아무도 못 맞혔어요" : who(solver) + " 맞혔어요", w / 2, y + 6, TC);
            g.setColor(Ui.SUB);
            g.drawString("기호가 하는 일", w / 2, y + 24, TC);
            g.setColor(Ui.TEXT);
            g.drawString(words(rule), w / 2, y + 40, TC);
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "문제는 두 수 사이에", "모르는 기호가 있는 식이에요", "기호가 하는 일은 문제마다 달라요", "힌트로 그 일을 알아내서", "문제의 답을 먼저 맞혀요"},
            {"힌트 만들기", "둘이 1 부터 20 까지에서", "수를 하나씩 내요", "먼저 낸 수가 앞, 나중 수가 뒤예요", "그 두 수로 계산한 값이 힌트예요", "문제의 두 수를 그대로", "함께 낼 수는 없어요"},
            {"답하기", "힌트가 뜨면 30초 안에", "5 를 먼저 누른 쪽이 답을 써요", "맞으면 1점을 얻어요", "틀리면 1점을 잃고", "상대에게 기회가 가요", "아무도 못 맞히면 수를 다시 내요"},
            {"기호가 하는 일", "두 수를 곱하고 얼마를 더하거나", "큰 수에서 작은 수를 빼서 제곱하거나", "두 수를 이어 붙이거나", "자릿수를 더하는 일들이에요", "문제가 끝나면 무슨 일이었는지 보여요"},
            {"겨루기", "문제는 다섯 개예요", "힌트가 여덟 개 나오도록", "답이 없으면 다음 문제로 가요", "점수가 많은 쪽이 이겨요", "같으면 한 문제 더 해요"},
            {"키와 시간", "숫자키로 쓰고 * 로 지워요", "# 이나 왼쪽 키로 내요", "먼저 누르기는 # 으로도 돼요", "수 내기는 10초, 답 쓰기는 15초예요", "기회가 왔을 때 모르면", "아무것도 안 쓰고 # 을 눌러요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        row(g, cx - 14, y + 2, 4, 3, "" + apply(EXAMPLE, 4, 3), Ui.SUB, false);
        row(g, cx - 14, y + 16, 2, 5, "" + apply(EXAMPLE, 2, 5), Ui.SUB, false);
        row(g, cx - 14, y + 32, 6, 2, "?", Ui.TEXT, true);
        return 46;
    }
}
