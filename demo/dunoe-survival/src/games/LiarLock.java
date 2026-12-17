/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 거짓말 자물쇠 (G58), one against one. Each side hides a code of four digits, 0 ~ 9, a digit as often as it
 * likes. They take turns, thirty in all. A turn is one question about the other's code out of six kinds (the
 * digit in a place, how many of a digit, the sum of the four, how many odd ones, the largest digit, the sum of
 * two places), or a guess of all four digits. The one asked must lie: it picks its answer from the values the
 * question can still have, and the value it names is the one thing the asker learns the code is not. Naming the
 * true value is being caught: the asker then knows that value is the true one, and is told a digit that is
 * nowhere in the code. A right guess wins at once; a wrong one only uses the turn.
 *
 * What each side can still take the other's code to be follows from what was said aloud and nothing else, so the
 * game keeps it for both (cands, with a count of every question's values, hist): it is what the answers on offer
 * are made from, what the person is shown instead of having to take notes (the digits still open in each place),
 * and all a bot knows. A bot never reads the other's code (../../test/LiarLockCheck holds that). Cutting the
 * ten thousand down by an answer is a job (think(), UNITS of work a call), never a tick's work.
 *
 * Bots. The question that parts a bot's candidates most evenly is the one whose rarest value is commonest among
 * them (a careful liar names the rarest). 쉬움 asks any question that can still tell it something, lies with any
 * false value and SLIP times in a hundred blurts the truth. 보통 asks the most even question FOCUS times in a
 * hundred and any other the rest, and lies with any false value. 어려움 always asks the most even question and lies
 * with the false value fewest of the other's candidates have. All three guess once one code is left; 어려움 also
 * guesses on its last turn when a question could not bring it level.
 *
 * Where this departs from the plan (세부기획 문서의 G58 절), and why:
 * - The answers on offer are the values the question can still have for the asker, not every value it could ever
 *   have: with all of them on offer a liar repeats a lie already told and gives nothing away (the check prints
 *   how little all twenty-three questions then take off). A question the asker already knows cannot be asked.
 * - Thirty turns without a right guess is not a draw: whoever is left with fewer candidates for the other's code
 *   wins, level is a draw. One answer takes off one value, so thirty turns cannot pin a code down; with a draw
 *   every round between careful liars ended level.
 * - No turn is passed: with one code left there is nothing to ask, and asking (or running out of time) guesses it.
 * - Being caught also tells the asker that the answer was true (the catch is seen by both).
 * - The plan has no promises in this game, so it holds no Pact.
 * - Set by us: who asks first is drawn from the seed; the digit a caught side gives away is drawn among the
 *   digits not in its code that the asker still thought possible; the person's code is typed (20 s, places left
 *   open take the digits the seed drew); # ends typing, since 5 is a digit there; the true value is underlined
 *   among the answers, so nobody is caught by miscounting.
 */

import javax.microedition.lcdui.Graphics;

final class LiarLock extends Game {
    static final int TURNS = 30, CODES = 10000, QN = 23, KINDS_N = 6, MOST = 37;
    /** A question is a number 0 ~ 22: its kind's first number plus which place, digit or pair. By kind: the first number, how many there are, how many values one can have. */
    static final int[] BASE = {0, 4, 14, 15, 16, 17}, ARGS = {4, 10, 1, 1, 1, 6}, RANGE = {10, 5, 37, 5, 10, 19};
    static final int[] PAIR_A = {0, 0, 0, 1, 1, 2}, PAIR_B = {1, 2, 3, 2, 3, 3}, POW = {1000, 100, 10, 1};
    static final String[] ORD = {"첫째", "둘째", "셋째", "넷째"};
    static final int P_SET = 0, P_ASK = 1, P_GUESS = 2, P_ANSWER = 3, P_SHOW = 4, P_END = 5;
    static final int SET_T = 200, ASK_T = 200, ANSWER_T = 150, SHOW_T = 20, THINK_T = 8;
    /** What the last turn was: a lie told, a truth caught, a wrong guess, a right one. */
    static final int E_NONE = 0, E_LIE = 1, E_CAUGHT = 2, E_MISS = 3, E_HIT = 4;
    /** In a hundred: how often 쉬움 blurts the truth. A think() call does UNITS of work: a candidate looked at is 1, one taken off DROP more. */
    static final int SLIP = 10, UNITS = 100, DROP = 6;
    /** In a hundred, by level: how often a bot asks the question that parts its candidates most evenly; else it asks any that can be asked. */
    static final int[] FOCUS = {0, 80, 100};
    private static final int J_NONE = 0, J_ASK = 1, J_ANSWER = 2, J_CUT = 3;
    private static final int C_NOT = 0, C_IS = 1, C_CODE = 2;

    /** Each side's code, as a number 0 ~ 9999. */
    final int[] code = new int[2];
    /**
     * By side, what it can still take the other's code to be: the codes (cands[s][0..left[s]), or every code while
     * whole[s]), and for every question how many of them have each value.
     */
    final short[][] cands = new short[2][CODES];
    final int[] left = new int[2];
    final boolean[] whole = new boolean[2];
    final int[][][] hist = new int[2][QN][MOST];
    /** By side, the answers it was given, in order: the question, the value named, whether that was the truth. */
    final int[][] heardQ = new int[2][TURNS], heardA = new int[2][TURNS];
    final boolean[][] heardT = new boolean[2][TURNS];
    final int[] heard = new int[2];
    /** The turn (from 0), who has it, who had the first, the question on the table, who guessed right (-1 = nobody). */
    int phase, turn, asker, first, q, winner, wait;
    /** The last turn: what it was, whose it was, its question, the value named or the code guessed, the digit given away. */
    int ev, evWho, evQ, evA, evDigit;
    /** The answers on offer for the question on the table. */
    final int[] choice = new int[MOST];
    int nch;
    /** The person's cursors: the kind of question, each kind's place or digit, the answer; and the digits being typed. */
    int ck, ca, ntyped;
    final int[] carg = new int[KINDS_N], typed = new int[4];
    /** The running job, and its cut: whose candidates, how, by which question and value (or code), the digit that goes too, how far it is and how many it kept. */
    int job, cSide, cMode, cQ, cA, cDigit, cAt, cKeep;
    private final int[] seen = new int[10];

    int id() {
        return 58;
    }

    int tags() {
        return tags(DEDUCE, 0, BUNDLE2);
    }

    String name() {
        return "거짓말 자물쇠";
    }

    int seats() {
        return 2;
    }

    /** A padlock about (cx, cy), its body in the colour set. */
    static void lock(Graphics g, int cx, int cy) {
        int body = g.getColor();
        g.setColor(Ui.PAPER_DIM);
        g.fillArc(cx - 6, cy - 11, 13, 14, 0, 360);
        g.setColor(body);
        g.fillRoundRect(cx - 8, cy - 3, 17, 13, 4, 4);
        g.setColor(Ui.INK);
        g.fillRect(cx - 1, cy + 1, 3, 5);
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[DEDUCE - 1]);
        lock(g, cx, cy);
    }

    // ---- the questions ----
    static int kindOf(int qi) {
        return qi < 4 ? 0 : qi < 14 ? 1 : qi < 17 ? qi - 12 : 5;
    }

    static int digit(int c, int place) {
        return c / POW[place] % 10;
    }

    /** What question {@code qi} is of code {@code c}. */
    static int value(int qi, int c) {
        int k = kindOf(qi), a = qi - BASE[k];
        if (k == 0) return digit(c, a);
        if (k == 5) return digit(c, PAIR_A[a]) + digit(c, PAIR_B[a]);
        int d0 = c / 1000, d1 = c / 100 % 10, d2 = c / 10 % 10, d3 = c % 10;
        if (k == 1) return (d0 == a ? 1 : 0) + (d1 == a ? 1 : 0) + (d2 == a ? 1 : 0) + (d3 == a ? 1 : 0);
        if (k == 2) return d0 + d1 + d2 + d3;
        if (k == 3) return (d0 & 1) + (d1 & 1) + (d2 & 1) + (d3 & 1);
        return Math.max(Math.max(d0, d1), Math.max(d2, d3));
    }

    static boolean has(int c, int d) {
        return c / 1000 == d || c / 100 % 10 == d || c / 10 % 10 == d || c % 10 == d;
    }

    static String text(int qi) {
        int k = kindOf(qi), a = qi - BASE[k];
        return k == 0 ? ORD[a] + " 자리 숫자" : k == 1 ? "숫자 " + a + " 은 몇 개" : k == 2 ? "네 자리의 합" : k == 3 ? "홀수는 몇 개" : k == 4 ? "가장 큰 숫자"
            : ORD[PAIR_A[a]] + "와 " + ORD[PAIR_B[a]] + "의 합";
    }

    static String digits(int c) {
        return "" + c / 1000 + c / 100 % 10 + c / 10 % 10 + c % 10;
    }

    /** How many values question {@code qi} can still have for side {@code s}: with one, it knows the answer. */
    int open(int s, int qi) {
        int n = 0, most = RANGE[kindOf(qi)];
        for (int v = 0; v < most; v++) if (hist[s][qi][v] > 0) n++;
        return n;
    }

    /** Code {@code c} is no longer one of side {@code s}'s candidates: every question counts one fewer of its value. */
    private void drop(int s, int c) {
        int[][] h = hist[s];
        int d0 = c / 1000, d1 = c / 100 % 10, d2 = c / 10 % 10, d3 = c % 10;
        h[0][d0]--;
        h[1][d1]--;
        h[2][d2]--;
        h[3][d3]--;
        seen[d0]++;
        seen[d1]++;
        seen[d2]++;
        seen[d3]++;
        for (int d = 0; d < 10; d++) {
            h[4 + d][seen[d]]--;
            seen[d] = 0;
        }
        h[14][d0 + d1 + d2 + d3]--;
        h[15][(d0 & 1) + (d1 & 1) + (d2 & 1) + (d3 & 1)]--;
        h[16][Math.max(Math.max(d0, d1), Math.max(d2, d3))]--;
        h[17][d0 + d1]--;
        h[18][d0 + d2]--;
        h[19][d0 + d3]--;
        h[20][d1 + d2]--;
        h[21][d1 + d3]--;
        h[22][d2 + d3]--;
    }

    void begin() {
        code[0] = rnd.nextInt(CODES);
        code[1] = rnd.nextInt(CODES);
        first = rnd.nextInt(1000) & 1;
        int[] two = new int[19], four = new int[MOST];
        for (int v = 0; v < 19; v++) two[v] = v < 10 ? v + 1 : 19 - v;
        for (int a = 0; a < 19; a++) for (int b = 0; b < 19; b++) four[a + b] += two[a] * two[b];
        for (int s = 0; s < 2; s++) { // every code is possible: the counts are those of all ten thousand
            left[s] = CODES;
            whole[s] = true;
            heard[s] = 0;
            for (int qi = 0; qi < QN; qi++) {
                int k = kindOf(qi);
                for (int v = 0; v < MOST; v++) {
                    hist[s][qi][v] = v >= RANGE[k] ? 0 : k == 0 ? 1000 : k == 1 ? (v == 0 ? 6561 : v == 1 ? 2916 : v == 2 ? 486 : v == 3 ? 36 : 1) : k == 2 ? four[v]
                        : k == 3 ? (v == 2 ? 3750 : v == 1 || v == 3 ? 2500 : 625) : k == 4 ? (v + 1) * (v + 1) * (v + 1) * (v + 1) - v * v * v * v : 100 * two[v];
                }
            }
        }
        turn = asker = q = wait = nch = ck = ca = ntyped = 0;
        winner = -1;
        ev = E_NONE;
        evWho = evQ = evA = evDigit = 0;
        job = J_NONE;
        cSide = cMode = cQ = cA = cDigit = cAt = cKeep = 0;
        for (int i = 0; i < KINDS_N; i++) carg[i] = 0;
        if (bot[0] < 0) {
            phase = P_SET;
            clock(SET_T);
        } else {
            startTurn();
        }
    }

    // ---- a turn ----
    private void startTurn() {
        if (turn >= TURNS) {
            phase = P_END;
            over = true;
            return;
        }
        phase = P_ASK;
        asker = first + turn & 1;
        time = full = 0;
        if (bot[asker] >= 0) wait = THINK_T;
        else clock(ASK_T);
    }

    /** The person's code is set: the digits typed, and in the places left open the ones the seed drew. */
    void setCode() {
        if (phase != P_SET) return;
        for (int i = 0; i < ntyped; i++) code[0] += (typed[i] - digit(code[0], i)) * POW[i];
        ntyped = 0;
        sound(Sound.MOVE);
        startTurn();
    }

    /** The asker asks question {@code qi}: the answers on offer are the values it can still have. */
    void ask(int qi) {
        if (phase != P_ASK && phase != P_GUESS || open(asker, qi) < 2) return;
        q = qi;
        nch = 0;
        for (int v = 0; v < RANGE[kindOf(qi)]; v++) if (hist[asker][qi][v] > 0) choice[nch++] = v;
        phase = P_ANSWER;
        time = full = 0;
        sound(Sound.MOVE);
        if (bot[1 - asker] >= 0) {
            job = J_ANSWER;
            busy = true;
        } else {
            ca = choice[0] == value(qi, code[1 - asker]) ? 1 : 0;
            clock(ANSWER_T);
        }
    }

    /** The question under the person's cursor if it can be asked, else the first that can; with none (one code is left), that code is guessed. */
    void askDefault() {
        int qi = BASE[ck] + carg[ck];
        for (int i = 0; i < QN && open(asker, qi) < 2; i++) qi = i;
        if (open(asker, qi) > 1) ask(qi);
        else guess(cands[asker][0]); // nothing can be asked: one code is left
    }

    private void event(int what, int qi, int a) {
        ev = what;
        evWho = asker;
        evQ = qi;
        evA = a;
    }

    private void show() {
        phase = P_SHOW;
        wait = SHOW_T;
        time = full = 0;
    }

    /** The one asked names value {@code v}. A lie takes that value off the asker's candidates; the truth leaves only that value, and a digit not in the code goes too. */
    void answer(int v) {
        if (phase != P_ANSWER) return;
        int b = 1 - asker, n = heard[asker]++;
        boolean truth = v == value(q, code[b]);
        heardQ[asker][n] = q;
        heardA[asker][n] = v;
        heardT[asker][n] = truth;
        event(truth ? E_CAUGHT : E_LIE, q, v);
        evDigit = -1;
        if (truth) { // a digit that is not in the code: one the asker still thought possible, if there is one
            int r = rnd.nextInt(1000), n1 = 0, n2 = 0;
            for (int d = 0; d < 10; d++) {
                if (has(code[b], d)) continue;
                n1++;
                if (hist[asker][4 + d][0] < left[asker]) n2++;
            }
            int k = r % (n2 > 0 ? n2 : n1);
            for (int d = 0; d < 10 && evDigit < 0; d++) {
                if (has(code[b], d) || n2 > 0 && hist[asker][4 + d][0] == left[asker]) continue;
                if (k-- == 0) evDigit = d;
            }
        }
        cut(truth ? C_IS : C_NOT, q, v, evDigit);
        show();
        sound(truth ? (asker == 0 ? Sound.GOOD : Sound.BAD) : Sound.TOGGLE);
        if (truth && asker != 0) buzz(100);
    }

    /** The asker names code {@code c}: right wins at once, wrong takes that code off its candidates and the turn is gone. */
    void guess(int c) {
        if (phase != P_ASK && phase != P_GUESS) return;
        time = full = 0;
        if (c == code[1 - asker]) {
            event(E_HIT, 0, c);
            winner = asker;
            phase = P_END;
            over = true;
            return;
        }
        event(E_MISS, 0, c);
        cut(C_CODE, 0, c, -1);
        show();
        sound(Sound.BAD);
    }

    private void cut(int mode, int qi, int a, int d) {
        cSide = asker;
        cMode = mode;
        cQ = qi;
        cA = a;
        cDigit = d;
        cAt = cKeep = 0;
        job = J_CUT;
        busy = true;
    }

    // ---- the bots, and the cut ----
    boolean think() {
        if (job == J_CUT) { // UNITS of work: the candidates in order, those that stay moved up
            int s = cSide, n = left[s], units = UNITS;
            short[] list = cands[s];
            while (cAt < n && units > 0) {
                int c = whole[s] ? cAt : list[cAt];
                cAt++;
                units--;
                boolean stay = cMode == C_CODE ? c != cA : cMode == C_NOT ? (cQ < 4 ? c / POW[cQ] % 10 : value(cQ, c)) != cA : value(cQ, c) == cA && !has(c, cDigit);
                if (stay) {
                    list[cKeep++] = (short) c;
                } else {
                    drop(s, c);
                    units -= DROP;
                }
            }
            if (cAt < n) return false;
            left[s] = cKeep;
            whole[s] = false;
            job = J_NONE;
            return true;
        }
        if (job == J_ASK) {
            job = J_NONE;
            botAsk(asker, bot[asker]);
        } else if (job == J_ANSWER) {
            job = J_NONE;
            answer(lie(bot[1 - asker], code[1 - asker], asker, rnd.nextInt(100000)));
        }
        return job == J_NONE;
    }

    /**
     * Bot {@code a} has the turn. It reads its own candidates and both counts: nothing of the other's code. One code
     * left is guessed. 어려움, on its last turn and too far behind for a question to bring it level, guesses too.
     */
    private void botAsk(int a, int lvl) {
        int r = rnd.nextInt(CODES), bestMin = 0, ties = 0, can = 0, best = -1;
        int[] rarest = new int[QN]; // by question: how many candidates have its rarest value, 0 = it has one value only
        for (int qi = 0; qi < QN; qi++) {
            int min = 0, cells = 0, most = RANGE[kindOf(qi)];
            for (int v = 0; v < most; v++) {
                int h = hist[a][qi][v];
                if (h == 0) continue;
                cells++;
                if (min == 0 || h < min) min = h;
            }
            if (cells < 2) continue;
            rarest[qi] = min;
            can++;
            if (min > bestMin) {
                bestMin = min;
                ties = 0;
            }
            if (min == bestMin) ties++;
        }
        boolean any = r / 100 >= FOCUS[lvl]; // r / 100 is 0 ~ 99
        int k = can == 0 ? 0 : r % (any ? can : ties);
        for (int qi = 0; qi < QN && best < 0; qi++) if (rarest[qi] > 0 && (any || rarest[qi] == bestMin) && k-- == 0) best = qi;
        boolean last = turn >= TURNS - 2;
        if (best < 0 || lvl == HARD && last && left[a] - bestMin > left[1 - a]) guess(whole[a] ? r : cands[a][r % left[a]]);
        else ask(best);
    }

    /**
     * The answer of a bot whose code is {@code own} to the question on the table: handed its level, its code, and the
     * asker (whose candidates' counts everyone can work out). {@code r}: 0 ~ 99999 from the seed.
     */
    int lie(int lvl, int own, int a, int r) {
        int truth = value(q, own), pick = -1;
        if (lvl == EASY && r % 100 < SLIP) return truth;
        if (lvl == HARD) {
            for (int i = 0; i < nch; i++) if (choice[i] != truth && (pick < 0 || hist[a][q][choice[i]] < hist[a][q][pick])) pick = choice[i];
            return pick;
        }
        int k = r / 100 % (nch - 1);
        for (int i = 0; i < nch; i++) if (choice[i] != truth && k-- == 0) pick = choice[i];
        return pick;
    }

    private int typedCode() {
        return typed[0] * 1000 + typed[1] * 100 + typed[2] * 10 + typed[3];
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        boolean digit = code >= '0' && code <= '9', done = code == '#' || !digit && (act == FIRE || act == SOFT);
        if (phase == P_SET || phase == P_GUESS) {
            if (digit) {
                if (ntyped < 4) typed[ntyped++] = code - '0';
                sound(Sound.MOVE);
            } else if (code == '*') {
                if (ntyped > 0) ntyped--;
                else if (phase == P_GUESS) phase = P_ASK;
            } else if (done) {
                if (phase == P_SET) setCode();
                else if (ntyped == 4) guess(typedCode());
                else phase = P_ASK;
            }
        } else if (phase == P_ASK && asker == 0) {
            if (code == '#') {
                phase = P_GUESS;
                ntyped = 0;
            } else if (act == UP || act == DOWN) {
                ck = (ck + (act == UP ? KINDS_N - 1 : 1)) % KINDS_N;
            } else if (act == LEFT || act == RIGHT) {
                carg[ck] = (carg[ck] + (act == LEFT ? ARGS[ck] - 1 : 1)) % ARGS[ck];
            } else if (act == FIRE || act == SOFT || code == '0') {
                askDefault();
            }
        } else if (phase == P_ANSWER && asker == 1) {
            if (act == LEFT || act == RIGHT || nch <= 10 && (act == UP || act == DOWN)) {
                ca = (ca + (act == LEFT || act == UP ? nch - 1 : 1)) % nch;
            } else if (act == UP || act == DOWN) { // more than a row of answers: up and down by a row
                int to = ca + (act == UP ? -10 : 10);
                if (to >= 0 && to < nch) ca = to;
            } else if (act == FIRE || act == SOFT || code == '0') {
                answer(choice[ca]);
            }
        }
    }

    void tick() {
        if (phase == P_SET) {
            if (timeUp()) setCode();
        } else if (phase == P_ASK || phase == P_GUESS) {
            if (bot[asker] >= 0) {
                if (--wait <= 0) {
                    job = J_ASK;
                    busy = true;
                }
            } else if (timeUp()) { // out of time: a guess fully typed is made, else the question under the cursor is asked
                if (phase == P_GUESS && ntyped == 4) guess(typedCode());
                else askDefault();
            }
        } else if (phase == P_ANSWER) {
            if (timeUp()) answer(choice[rnd.nextInt(nch)]); // out of time: any answer, the truth too
        } else if (phase == P_SHOW && --wait <= 0) {
            turn++;
            startTurn();
        }
    }

    String soft() {
        return bot[0] >= 0 ? null : phase == P_SET ? "정하기" : phase == P_GUESS ? "맞히기" : null;
    }

    String round() {
        return Math.min(turn + 1, TURNS) + "/" + TURNS;
    }

    // ---- result ----
    int place(int seat) {
        if (winner >= 0) return seat == winner ? 1 : 2;
        return left[seat] > left[1 - seat] ? 2 : 1;
    }

    String note(int seat) {
        return seat == winner ? "번호를 맞혔어요" : "후보 " + left[seat] + "개";
    }

    int score() {
        return winner == 0 ? CODES : CODES - left[0];
    }

    String scoreText(int v) {
        return v >= CODES ? "번호를 맞힘" : "후보 " + (CODES - v) + "개";
    }

    // ---- painting ----
    private void boxes(Graphics g, int w, int y, boolean mine) {
        for (int i = 0; i < 4; i++) {
            int x = w / 2 - 62 + i * 32;
            Ui.pill(g, x, y, 28, 26, Ui.RAISED);
            if (i < ntyped) {
                g.setColor(Ui.TEXT);
                Arcade.bold(g, "" + typed[i], x + 14, y + 7, TC);
            } else if (mine) {
                g.setColor(Ui.SUB);
                g.drawString("" + digit(code[0], i), x + 14, y + 7, TC);
            }
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, asking = me && phase == P_ASK && asker == 0 && !busy, answering = me && phase == P_ANSWER && asker == 1 && !busy;
        int tint = tint();
        // the other's code as far as the answers tell: the digits still open in each place
        face(g, 1, 13, top + 8, 6);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, seat(1) + "의 번호", 26, top + 2, TL);
        g.setColor(Ui.SUB);
        g.drawString("후보 " + left[0] + "개", w - 6, top + 2, TR);
        Ui.panel(g, 4, top + 16, w - 8, 56);
        for (int p = 0; p < 4; p++) {
            int y = top + 19 + p * 13;
            boolean known = open(0, p) == 1;
            g.setColor(Ui.SUB);
            g.drawString(ORD[p], 10, y, TL);
            for (int d = 0; d < 10; d++) {
                int x = 50 + d * 19;
                if (over && digit(code[1], p) == d) {
                    Ui.pill(g, x - 8, y - 1, 17, 14, tint);
                    g.setColor(Ui.INK);
                    g.drawString("" + d, x, y, TC);
                } else if (hist[0][p][d] > 0) {
                    g.setColor(known ? GOOD : Ui.TEXT);
                    g.drawString("" + d, x, y, TC);
                } else {
                    g.setColor(Ui.LINE);
                    g.fillRect(x - 1, y + 5, 3, 3);
                }
            }
        }
        // under it the last answers I was given; while I answer, what answering is
        int y = top + 75;
        if (answering) {
            g.setColor(Ui.TEXT);
            g.drawString("꼭 거짓말로 답해요", w / 2, y, TC);
            g.setColor(WARN);
            g.drawString("밑줄 친 값이 참말이에요. 고르면 걸려요", w / 2, y + 13, TC);
        } else if (heard[0] == 0) {
            g.setColor(Ui.SUB);
            g.drawString("물어서 번호를 좁혀요", w / 2, y + 13, TC);
        } else {
            for (int i = Math.max(0, heard[0] - 3); i < heard[0]; i++, y += 13) {
                g.setColor(heardT[0][i] ? GOOD : i == heard[0] - 1 ? Ui.TEXT : Ui.SUB);
                g.drawString(text(heardQ[0][i]) + ": " + heardA[0][i] + (heardT[0][i] ? " 맞아요" : " 아니에요"), w / 2, y, TC);
            }
        }
        // the middle: what is being done now
        int cy = top + 116;
        Ui.panel(g, 4, cy, w - 8, 84);
        if (phase == P_SET && me) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "내 번호를 정해요", w / 2, cy + 6, TC);
            boxes(g, w, cy + 26, true);
            g.setColor(Ui.SUB);
            g.drawString("안 쓴 자리는 흐린 숫자가 돼요", w / 2, cy + 62, TC);
        } else if (phase == P_GUESS && me) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, seat(1) + "의 번호를 대요", w / 2, cy + 6, TC);
            boxes(g, w, cy + 26, false);
            g.setColor(Ui.SUB);
            g.drawString("틀리면 차례만 넘어가요", w / 2, cy + 62, TC);
        } else if (asking) {
            for (int i = 0; i < KINDS_N; i++) {
                int qi = BASE[i] + carg[i], ry = cy + 3 + i * 13;
                boolean on = i == ck, can = open(0, qi) > 1;
                if (on) {
                    Ui.pill(g, 8, ry - 1, w - 16, 14, Ui.RAISED);
                    if (ARGS[i] > 1) {
                        g.setColor(Ui.ACCENT);
                        g.fillTriangle(14, ry + 6, 20, ry + 1, 20, ry + 11);
                        g.fillTriangle(w - 14, ry + 6, w - 20, ry + 1, w - 20, ry + 11);
                    }
                }
                g.setColor(on && can ? Ui.TEXT : Ui.SUB);
                g.drawString(text(qi) + (can ? "" : " (알아요)"), w / 2, ry, TC);
            }
        } else if (answering) {
            g.setColor(Ui.TEXT);
            g.drawString(who(1) + " 물어요: " + text(q), w / 2, cy + 4, TC);
            int truth = value(q, code[0]);
            for (int i = 0; i < nch; i++) {
                int x = 10 + i % 10 * 22, ry = cy + 21 + i / 10 * 15;
                if (i == ca) Ui.pill(g, x, ry - 1, 21, 14, choice[i] == truth ? WARN : Ui.ACCENT);
                g.setColor(i == ca ? Ui.INK : choice[i] == truth ? WARN : Ui.TEXT);
                g.drawString("" + choice[i], x + 10, ry, TC);
                if (choice[i] == truth && i != ca) g.fillRect(x + 3, ry + 12, 15, 1);
            }
        } else if (phase == P_END) {
            g.setColor(Ui.TEXT);
            g.drawString(seat(1) + "의 번호는 " + digits(code[1]) + " 이었어요", w / 2, cy + 24, TC);
            int mine = place(0), its = place(1);
            g.setColor(mine < its ? GOOD : mine > its ? BAD : Ui.SUB);
            g.drawString(winner == 0 ? "번호를 맞혀서 이겼어요" : winner == 1 ? who(1) + " 내 번호를 맞혔어요" : mine < its ? "후보를 더 적게 남겨 이겼어요"
                : mine > its ? who(1) + " 후보를 더 적게 남겼어요" : "남은 후보가 같아 비겼어요", w / 2, cy + 42, TC);
        } else if (phase == P_SHOW && ev != E_NONE) {
            boolean i = evWho == 0;
            String a, b;
            int color = Ui.TEXT;
            if (ev == E_MISS || ev == E_HIT) {
                a = who(evWho) + " " + digits(evA) + " 을 댔어요";
                b = "틀렸어요";
                color = Ui.SUB;
            } else {
                a = who(evWho) + " 물었어요: " + text(evQ);
                if (ev == E_LIE) {
                    b = i ? seat(1) + "의 답은 " + evA + ". 그 값은 아니에요" : "내 답은 " + evA + ". 거짓말이에요";
                } else {
                    b = i ? who(1) + " 참말을 했어요. 번호에 " + evDigit + " 은 없어요" : "참말이라 걸렸어요. " + evDigit + " 이 없다고 알렸어요";
                    color = i ? GOOD : BAD;
                }
            }
            g.setColor(Ui.SUB);
            g.drawString(a, w / 2, cy + 24, TC);
            g.setColor(color);
            g.drawString(b, w / 2, cy + 42, TC);
        } else {
            g.setColor(Ui.SUB);
            g.drawString(phase == P_ANSWER ? who(1 - asker) + " 답을 골라요" : who(asker) + " 생각하고 있어요", w / 2, cy + 34, TC);
        }
        // my code, and how far the other has got with it
        Ui.panel(g, 4, top + 204, w - 8, 30);
        g.setColor(Ui.SUB);
        g.drawString("내 번호", 10, top + 207, TL);
        g.drawString(who(1) + " 좁힌 내 번호 후보 " + left[1] + "개", 10, top + 220, TL);
        g.setColor(Ui.TEXT);
        if (phase == P_SET && me) g.drawString("정하는 중", 58, top + 207, TL);
        else Arcade.bold(g, digits(code[0]), 58, top + 207, TL);
        String s = null;
        if (phase == P_SET && me) s = "숫자키 번호  * 지우기  # 정하기";
        else if (phase == P_GUESS && me) s = "숫자키 번호  * 지우기  # 맞히기";
        else if (asking) s = "2 8 질문  4 6 바꾸기  5 묻기  # 맞히기";
        else if (answering) s = "4 6 고르기  5 답하기";
        status(g, s, w, bottom, Ui.ACCENT);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "서로 네 자리 번호를 숨겨요", "숫자는 0 부터 9 까지예요", "같은 숫자를 또 써도 돼요", "번갈아 하나씩 물어서", "상대 번호를 먼저 맞히면 이겨요"},
            {"질문", "자리 하나의 숫자", "어떤 숫자가 몇 개인지", "네 자리의 합", "홀수가 몇 개인지", "가장 큰 숫자", "두 자리의 합"},
            {"거짓말", "답은 꼭 거짓말이어야 해요", "아직 있을 수 있는 값만 보기예요", "거짓 답은 그 값 하나만 지워요", "참말을 하면 걸려요", "걸리면 내 번호에 없는 숫자", "하나를 알려 줘요"},
            {"맞히기와 끝", "내 차례에 묻는 대신", "네 자리를 댈 수 있어요", "틀리면 차례만 넘어가요", "서른 차례 안에 못 맞히면", "후보를 더 적게 남긴 쪽이 이겨요", "같으면 비겨요"},
            {"키와 시간", "2 8 질문, 4 6 자리나 숫자", "5 묻기, # 맞히기", "답할 때 4 6 고르기, 5 답하기", "번호는 숫자키, * 지우기, # 정하기", "묻기 20초, 답하기 15초예요", "답 시간이 다 되면 아무 답이나 해요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        for (int i = 0; i < 4; i++) {
            Ui.pill(g, cx - 70 + i * 26, y + 2, 22, 22, Ui.RAISED);
            g.setColor(Ui.TEXT);
            g.drawString(i == 1 ? "7" : "?", cx - 59 + i * 26, y + 7, TC);
        }
        g.setColor(tint());
        lock(g, cx + 56, y + 14);
        return 28;
    }
}
