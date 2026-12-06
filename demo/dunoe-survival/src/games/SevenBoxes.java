/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 일곱 상자 (G01), one against one. Each side hides a number 0~9 in seven boxes: never
 * smaller than the box to its left, a number at most twice, 30 in all at most. The boxes'
 * shades mirror (black, silver, grey, white, grey, silver, black), so a shade says "one of
 * these two places". Seven times: the leader puts a box out face down, the other sees only its
 * shade and answers with a box, both open, the bigger takes a point and leads next (a tie
 * scores nothing and the lead stays). A level score after seven is played again with new
 * numbers, three sets at most.
 *
 * The bots reason over every arrangement the rules allow (W, 2,123 of them): the ones that
 * still fit the boxes the other side has shown are the worlds it may be in. 쉬움 plays at
 * random; 보통 answers with its smallest box above the middle of what the shade could hide;
 * 어려움 scores each of its boxes over a sample of those worlds: this round's point plus what
 * the boxes left on both sides could still win. A bot never reads the other side's numbers.
 */

import javax.microedition.lcdui.Graphics;

final class SevenBoxes extends Game {
    static final int N = 7, CAP = 30;
    /** A box's shade by where it stands. */
    static final int[] SHADE = {0, 1, 2, 3, 2, 1, 0};
    static final String[] SHADES = {"검정", "은색", "회색", "흰색"};
    static final int[] RGB = {Ui.BLACK, Ui.PAPER_DIM, Ui.FAINT, Ui.PAPER}, INK = {Ui.TEXT, Ui.INK, Ui.INK, Ui.INK};
    /** What a side that runs out of time has placed, and what the person starts editing from (it spends all 30). */
    static final int[] DEFAULT = {0, 0, 1, 1, 2, 2, 3}, START = {1, 2, 3, 4, 5, 7, 8};
    static final int P_SETUP = 0, P_LEAD = 1, P_REPLY = 2, P_DOWN = 3, P_SHOW = 4, P_END = 5;
    static final int SETUP_T = 600, MOVE_T = 200, DOWN_T = 6, SHOW_T = 14, SETS = 3;
    /**
     * The engine's JVM is slow (a few hundred thousand bytecodes a second on a busy host), so a
     * think() call is kept to a few thousand: arrangements built per call, arrangements checked
     * against what was shown per call, and how many of the fitting ones 어려움 scores a move (one
     * per call).
     */
    static final int GEN = 15, SLICE = 30, SAMPLE = 32;
    static final String[] WHY = {null, "왼쪽 상자보다 작으면 안 돼요", "다 더해서 30 을 넘었어요", "같은 숫자는 두 번까지예요"};

    /** Every arrangement the rules allow, seven bytes each, in dictionary order; built once (genSlice). */
    static byte[] W;
    static int NW;
    private static int[] genAt;
    private static boolean genDone;

    final int[][] val = new int[2][N];
    final boolean[][] used = new boolean[2][N];
    final boolean[] placed = new boolean[2];
    /** The box each side has out this round (-1 = none yet). */
    final int[] out = new int[2];
    final int[] score = new int[2];
    /** What each side has shown so far: per shade up to two numbers, and per round the number and shade. */
    final int[][] seen = new int[2][8], nseen = new int[2][4], histV = new int[2][N], histS = new int[2][N];
    final int[] histWin = new int[N];
    int phase, lead, turn, set, wait, cur, why;

    // The running bot job.
    private static final int J_GEN = 0, J_PLACE = 1, J_MOVE = 2;
    private int job, jobSeat, jw, pass, cnt, lo, hi;
    /** Per bot seat: the arrangements (indices into W) the other side may still hold; -1 of them = all. */
    private final short[][] fit = new short[2][];
    private final int[] nfit = new int[2];
    private final int[] tot = new int[N], rb = new int[N], rs = new int[N], ta = new int[N], tb = new int[N];

    int id() {
        return 1;
    }

    int tags() {
        return tags(MIND, 0, BUNDLE1);
    }

    String name() {
        return "일곱 상자";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int i = 0; i < 3; i++) {
            g.setColor(RGB[i]);
            g.fillRect(cx - 10 + i * 7, cy - 4 - (i == 1 ? 3 : 0), 6, 9);
        }
        g.setColor(Ui.TEXT);
        g.drawRect(cx - 11, cy + 6, 21, 1);
    }

    void begin() {
        set = 1;
        lead = rnd.nextInt(2);
        newSet();
    }

    private void newSet() {
        turn = 0;
        score[0] = score[1] = 0;
        for (int s = 0; s < 2; s++) {
            placed[s] = false;
            for (int i = 0; i < N; i++) used[s][i] = false;
            for (int i = 0; i < 4; i++) nseen[s][i] = 0;
            System.arraycopy(START, 0, val[s], 0, N);
        }
        out[0] = out[1] = -1;
        phase = P_SETUP;
        cur = why = 0;
        if (bot[0] < 0) {
            clock(SETUP_T); // the bots place once the person has (placeBots)
        } else {
            placeBots();
        }
    }

    /** The bots' turn to place: a job, which first finishes the table if the person was quicker than it. */
    private void placeBots() {
        job = genDone ? J_PLACE : J_GEN;
        busy = true;
    }

    /** Builds the next GEN arrangements of W. The table is the same whenever it is built, so the person's hiding time is used for it. */
    private static void genSlice() {
        if (W == null) {
            W = new byte[2123 * N];
            genAt = new int[N];
            System.arraycopy(DEFAULT, 0, genAt, 0, N); // the smallest arrangement there is
            NW = 0;
        }
        for (int n = 0; n < GEN && !genDone; n++) {
            for (int i = 0; i < N; i++) W[NW * N + i] = (byte) genAt[i];
            NW++;
            genDone = !next(genAt);
        }
    }

    /** 0 if the seven numbers may be placed, else which rule they break (an index into WHY). */
    static int validate(int[] a) {
        int sum = 0;
        for (int i = 0; i < N; i++) {
            sum += a[i];
            if (i > 0 && a[i] < a[i - 1]) return 1;
            if (i > 1 && a[i] == a[i - 2]) return 3;
        }
        return sum > CAP ? 2 : 0;
    }

    /** The next arrangement after a[] in dictionary order, in place; false if a[] was the last. */
    static boolean next(int[] a) {
        for (int p = N - 1; p >= 0; p--) {
            if (a[p] == 9) continue;
            // One more at p, then the smallest the rules allow to its right. If that is over 30, so is anything bigger at p.
            int sum = 0;
            a[p]++;
            for (int q = p + 1; q < N; q++) a[q] = a[q - 1] + (q > 1 && a[q - 2] == a[q - 1] ? 1 : 0);
            for (int q = 0; q < N; q++) sum += a[q];
            if (a[N - 1] <= 9 && sum <= CAP) return true;
        }
        return false;
    }

    /** The person's seven are in: now the bot places, then the first round starts. */
    private void ready(int s) {
        placed[s] = true;
        placeBots();
    }

    private void startRound() {
        out[0] = out[1] = -1;
        phase = P_LEAD;
        ask(lead);
    }

    /** It is seat s's move: a job for a bot, the clock for the person. */
    private void ask(int s) {
        if (bot[s] >= 0) {
            job = J_MOVE;
            jobSeat = s;
            jw = pass = cnt = 0;
            lo = 9;
            hi = 0;
            for (int i = 0; i < N; i++) tot[i] = 0;
            busy = true;
        } else {
            clock(MOVE_T);
            cur = first(s);
        }
    }

    private int first(int s) {
        for (int i = 0; i < N; i++) if (!used[s][i]) return i;
        return 0;
    }

    /** Seat s puts box p out. The leader's goes out face down, the answer starts the opening. */
    void play(int s, int p) {
        if (used[s][p] || out[s] >= 0 || phase != (s == lead ? P_LEAD : P_REPLY)) return;
        out[s] = p;
        used[s][p] = true;
        time = full = 0;
        sound(Sound.MOVE);
        if (phase == P_LEAD) {
            phase = P_REPLY;
            ask(1 - s);
        } else {
            phase = P_DOWN;
            wait = DOWN_T;
        }
    }

    private void open() {
        int a = val[0][out[0]], b = val[1][out[1]];
        int win = a > b ? 0 : b > a ? 1 : -1;
        if (win >= 0) {
            score[win]++;
            lead = win;
        }
        for (int s = 0; s < 2; s++) {
            int c = SHADE[out[s]];
            seen[s][c * 2 + nseen[s][c]++] = val[s][out[s]];
            histV[s][turn] = val[s][out[s]];
            histS[s][turn] = c;
        }
        histWin[turn] = win;
        phase = P_SHOW;
        wait = SHOW_T;
        sound(win == 0 ? Sound.GOOD : win == 1 ? Sound.BAD : Sound.TOGGLE);
        if (win == 0) buzz(40);
    }

    private void next() {
        if (++turn < N) {
            startRound();
        } else if (score[0] != score[1] || set == SETS) {
            phase = P_END;
            over = true;
        } else {
            set++;
            newSet();
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_SETUP && !placed[0]) {
            if (act == LEFT || act == RIGHT) cur = (cur + (act == LEFT ? N - 1 : 1)) % N;
            else if (act == UP && val[0][cur] < 9) val[0][cur]++;
            else if (act == DOWN && val[0][cur] > 0) val[0][cur]--;
            else if (act == FIRE) {
                why = validate(val[0]);
                if (why == 0) {
                    time = full = 0;
                    sound(Sound.GOOD);
                    ready(0);
                } else {
                    sound(Sound.BAD);
                }
                return;
            }
            why = 0;
        } else if ((phase == P_LEAD || phase == P_REPLY) && out[0] < 0 && (phase == P_LEAD) == (lead == 0)) {
            if (act == LEFT || act == RIGHT) {
                do cur = (cur + (act == LEFT ? N - 1 : 1)) % N; while (used[0][cur]);
            } else if (act == FIRE) {
                play(0, cur);
            }
        }
    }

    void tick() {
        if (phase == P_SETUP) {
            if (!genDone) genSlice();
            if (!placed[0] && timeUp()) {
                System.arraycopy(DEFAULT, 0, val[0], 0, N);
                ready(0);
            }
        } else if (phase == P_LEAD || phase == P_REPLY) {
            if (timeUp()) play(0, first(0));
        } else if (phase == P_DOWN) {
            if (--wait == 0) open();
        } else if (phase == P_SHOW) {
            if (--wait == 0) next();
        }
    }

    // ---- the bots ----
    boolean think() {
        if (job == J_GEN) {
            genSlice();
            if (genDone) job = J_PLACE;
            return false;
        }
        if (job == J_PLACE) {
            for (int s = 0; s < 2; s++) {
                if (bot[s] < 0 || placed[s]) continue;
                // 쉬움: any arrangement. The others: one that spends (nearly) all 30.
                int w = rnd.nextInt(NW);
                for (int tries = 0; bot[s] > EASY && tries < 200 && sum(w) < CAP - 2; tries++) w = rnd.nextInt(NW);
                for (int i = 0; i < N; i++) val[s][i] = W[w * N + i];
                placed[s] = true;
                if (fit[s] == null) fit[s] = new short[NW];
                nfit[s] = -1;
            }
            startRound();
            return job != J_MOVE; // the leader is a bot: its move is the next job
        }
        int s = jobSeat, o = 1 - s, lvl = bot[s], shade = phase == P_LEAD ? -1 : SHADE[out[o]];
        if (lvl == EASY || lvl == NORMAL && shade < 0) {
            int k = rnd.nextInt(N - turn), p = 0;
            for (; used[s][p] || k-- > 0; p++) {}
            return moved(s, p);
        }
        boolean all = nfit[s] < 0; // nothing shown yet: every arrangement fits, and no list is kept
        int total = all ? NW : nfit[s];
        if (pass == 0 && all && turn == 0 && lvl == HARD) pass = 1;
        if (pass == 0) {
            // Drop the arrangements the other side's shown boxes rule out. 보통 answering also notes the least and most the shade out can hide.
            for (int end = Math.min(total, jw + (turn == 0 ? 2 * SLICE : SLICE)); jw < end; jw++) {
                int w = all ? jw : fit[s][jw];
                if (turn > 0 && !fits(w, o)) continue;
                if (turn > 0) fit[s][cnt++] = (short) w;
                if (lvl != NORMAL) continue;
                int a = W[w * N + shade], b = W[w * N + 6 - shade], r = seen[o][shade * 2];
                if (nseen[o][shade] == 1) a = b = a == r ? b : a;
                lo = Math.min(lo, a);
                hi = Math.max(hi, b);
            }
            if (jw < total) return false;
            if (turn > 0) total = nfit[s] = cnt;
            if (lvl == NORMAL) {
                // the smallest box above the middle of what that shade can hide, else the smallest box
                int best = -1;
                for (int p = 0; p < N && best < 0; p++) if (!used[s][p] && val[s][p] > (lo + hi) / 2) best = p;
                return moved(s, best < 0 ? first(s) : best);
            }
            pass = 1;
            jw = 0;
            return false;
        }
        // 어려움: one of SAMPLE evenly spaced fitting arrangements a call.
        weigh(s, rest(nfit[s] < 0 ? jw : fit[s][jw], o), shade);
        if ((jw += Math.max(1, total / SAMPLE)) < total) return false;
        int best = -1;
        for (int p = 0; p < N; p++) if (!used[s][p] && (best < 0 || tot[p] > tot[best])) best = p;
        return moved(s, best);
    }

    /** The bot's box goes out; true if that ended the job (the next move may be a bot's too). */
    private boolean moved(int s, int p) {
        busy = false;
        play(s, p);
        return !busy;
    }

    private static int sum(int w) {
        int t = 0;
        for (int i = 0; i < N; i++) t += W[w * N + i];
        return t;
    }

    /** Whether arrangement w could be seat o's, going by the boxes o has shown (shade and number only). */
    private boolean fits(int w, int o) {
        for (int c = 0; c < 4; c++) {
            int n = nseen[o][c];
            if (n == 0) continue;
            int a = W[w * N + c], b = W[w * N + 6 - c], r1 = seen[o][c * 2], r2 = seen[o][c * 2 + 1];
            if (n == 1 ? a != r1 && b != r1 : !(a == r1 && b == r2 || a == r2 && b == r1)) return false;
        }
        return true;
    }

    /** In world w: the numbers seat o has not shown (rb, ascending) and their shades (rs); returns how many. */
    private int rest(int w, int o) {
        int n = 0;
        for (int p = 0; p < N; p++) {
            int c = SHADE[p], v = W[w * N + p], k = nseen[o][c];
            // One number of this shade shown: it stands for the left box if that holds it, else for the right.
            boolean gone = k == 2 || k == 1 && (c == 3 || (p < 3 ? v == seen[o][c * 2] : W[w * N + 6 - p] != seen[o][c * 2]));
            if (gone) continue;
            rb[n] = v;
            rs[n++] = c;
        }
        return n;
    }

    /**
     * Adds world w to each of seat s's boxes' totals: twice this round's point, plus the most
     * rounds its other boxes could still win minus the most the other side's could.
     * shade >= 0: s answers a box of that shade (each box of it the world has left is a case).
     * shade < 0: s leads, and the other side is taken to answer with its smallest box that wins.
     */
    private void weigh(int s, int n, int shade) {
        for (int e = 0; e < n; e++) {
            if (shade >= 0 && rs[e] != shade) continue;
            for (int p = 0; p < N; p++) {
                if (used[s][p]) continue;
                int v = val[s][p], x = e;
                if (shade < 0) {
                    for (x = 0; x < n && rb[x] <= v; x++) {}
                    if (x == n) x = 0;
                }
                int na = 0, nb = 0;
                for (int i = 0; i < N; i++) if (!used[s][i] && i != p) ta[na++] = val[s][i];
                for (int i = 0; i < n; i++) if (i != x) tb[nb++] = rb[i];
                tot[p] += 2 * (v > rb[x] ? 1 : v < rb[x] ? -1 : 0) + wins(ta, na, tb, nb) - wins(tb, nb, ta, na);
            }
            if (shade < 0) return;
        }
    }

    /** The most pairs a beats b in, each box used once; both ascending. */
    private static int wins(int[] a, int na, int[] b, int nb) {
        int j = 0;
        for (int i = 0; i < na && j < nb; i++) if (a[i] > b[j]) j++;
        return j;
    }

    // ---- result ----
    String round() {
        return phase == P_SETUP ? (set > 1 ? set + "번째 판" : null) : Math.min(turn + 1, N) + "/" + N;
    }

    int place(int seat) {
        return score[seat] >= score[1 - seat] ? 1 : 2;
    }

    String note(int seat) {
        return score[seat] + "점";
    }

    int score() {
        return score[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    private void box(Graphics g, int x, int y, int w, int h, int shade, String text) {
        g.setColor(Ui.SUB);
        g.fillRoundRect(x - 1, y - 1, w + 2, h + 2, 8, 8);
        g.setColor(RGB[shade]);
        g.fillRoundRect(x, y, w, h, 6, 6);
        if (text != null) {
            g.setColor(INK[shade]);
            Arcade.bold(g, text, x + w / 2, y + (h - lineH) / 2, TC);
        }
    }

    private void hole(Graphics g, int x, int y, int w, int h) {
        g.setColor(Ui.RAISED);
        g.fillRoundRect(x, y, w, h, 6, 6);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int me = 0, op = 1, y = top + 4;
        face(g, op, 18, y + 8, 8);
        g.setColor(Ui.TEXT);
        g.drawString(seat(op), 32, y, TL);
        Arcade.bold(g, score[op] + "점", w - 12, y, TR);
        // The other side's boxes by shade, not by place: which of a pair went out stays unknown.
        y += lineH + 6;
        for (int k = 0; k < N; k++) {
            int c = k < 6 ? k / 2 : 3, left = (c == 3 ? 1 : 2) - nseen[op][c] - (out[op] >= 0 && phase != P_SHOW && SHADE[out[op]] == c ? 1 : 0);
            if (phase == P_SETUP || (k < 6 ? k % 2 : 0) < left) box(g, 12 + k * 31, y, 27, 20, c, null);
            else hole(g, 12 + k * 31, y, 27, 20);
        }
        y += 30;
        if (phase == P_SETUP) {
            int sum = 0;
            for (int i = 0; i < N; i++) sum += val[me][i];
            g.setColor(Ui.TEXT);
            Arcade.bold(g, placed[me] ? "상대를 기다려요" : "상자에 숫자를 숨겨요", w / 2, y + 6, TC);
            g.setColor(Ui.SUB);
            g.drawString("오른쪽으로 같거나 크게", w / 2, y + lineH + 12, TC);
            g.setColor(sum > CAP ? BAD : Ui.ACCENT);
            Arcade.bold(g, "합 " + sum + " / " + CAP, w / 2, y + 2 * lineH + 18, TC);
        } else {
            // The two boxes out: face down they show their shade, open they show their number.
            for (int s = 0; s < 2; s++) {
                int x = s == op ? w / 2 - 62 : w / 2 + 14, lift = phase == P_SHOW && moving() && wait > SHOW_T - 2 ? 3 : 0;
                if (out[s] < 0) hole(g, x, y + 2, 48, 48);
                else box(g, x, y + 2 - lift, 48, 48, SHADE[out[s]], phase >= P_SHOW || s == me ? "" + val[s][out[s]] : "?");
                if (phase == P_SHOW && histWin[turn] == s) {
                    g.setColor(GOOD);
                    frame(g, x - 4, y - 2, 56, 56, 3);
                }
                g.setColor(Ui.SUB);
                g.drawString(seat(s), x + 24, y + 54, TC);
            }
            g.setColor(Ui.SUB);
            // between the two boxes, which leave 28 px: 「같아요」 is wider and goes on the line of the names
            if (phase != P_SHOW) g.drawString("대", w / 2, y + 20, TC);
            else if (histWin[turn] < 0) g.drawString("같아요", w / 2, y + 54, TC);
        }
        // Rounds so far: the other side's number over the person's, the winner's ringed.
        y += 76;
        for (int t = 0; t < N; t++) {
            int x = 12 + t * 31;
            boolean done = t < turn || t == turn && phase == P_SHOW;
            for (int s = 1; s >= 0; s--) {
                int cy = y + (1 - s) * 18;
                if (!done) {
                    hole(g, x, cy, 27, 16);
                    continue;
                }
                box(g, x, cy, 27, 16, histS[s][t], "" + histV[s][t]);
                if (histWin[t] == s) {
                    g.setColor(GOOD);
                    frame(g, x - 2, cy - 2, 31, 20, 2);
                }
            }
        }
        y += 42;
        face(g, me, 18, y + 8, 8);
        g.setColor(Ui.TEXT);
        g.drawString(seat(me), 32, y, TL);
        Arcade.bold(g, score[me] + "점", w - 12, y, TR);
        y += lineH + 8;
        boolean mine = bot[me] < 0 && (phase == P_SETUP && !placed[me] || (phase == P_LEAD || phase == P_REPLY) && out[me] < 0
            && (phase == P_LEAD) == (lead == me));
        for (int p = 0; p < N; p++) {
            int x = 12 + p * 31;
            if (used[me][p]) hole(g, x, y, 27, 30);
            else box(g, x, y, 27, 30, SHADE[p], "" + val[me][p]);
            if (mine && p == cur) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 3, y - 3, 33, 36, 2);
                for (int i = 0; i < 4; i++) g.drawLine(x + 13 - i, y - 5 - i, x + 13 + i, y - 5 - i);
            }
        }
        String s = null;
        int color = Ui.SUB;
        if (phase == P_SETUP) {
            s = placed[me] ? null : why > 0 ? WHY[why] : "4 6 칸, 2 8 숫자, 5 확정";
            if (why > 0) color = BAD;
        } else if (phase == P_LEAD) {
            s = lead == me ? "먼저 낼 상자를 골라요" : who(op) + " 고르고 있어요";
        } else if (phase == P_REPLY) {
            s = lead == me ? who(op) + " 받을 상자를 골라요" : SHADES[SHADE[out[op]]] + " 상자예요. 받을 상자는요?";
        } else if (phase == P_SHOW) {
            s = histWin[turn] < 0 ? "같은 숫자라 점수가 없어요" : who(histWin[turn]) + " 1점 얻었어요";
            color = histWin[turn] == me ? GOOD : Ui.TEXT;
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "상자 일곱에 숫자를 숨기고", "하나씩 내서 겨뤄요", "숫자가 큰 쪽이 1점을 얻고", "일곱 번 겨룬 뒤", "점수가 많은 쪽이 이겨요"},
            {"숫자 숨기기", "0 부터 9 까지 놓을 수 있어요", "왼쪽보다 작으면 안 돼요", "같은 숫자는 두 번까지예요", "다 더해서 30 까지예요"},
            {"겨루기", "먼저 낸 상자는 색만 보여요", "색이 같은 상자는 둘씩이라", "어느 쪽인지 짐작해야 해요", "이길 만한 상자로 받아요", "받으면 둘 다 열어요"},
            {"점수", "큰 쪽이 1점을 얻고", "다음에 먼저 내요", "같으면 점수가 없어요", "끝나고 점수가 같으면", "새로 숨기고 다시 해요"},
            {"키와 시간", "4 6 으로 상자를 골라요", "숨길 때 2 8 로 숫자를 바꿔요", "5 로 정하고 5 로 내요", "숨기기 60초, 내기 20초예요", "시간이 다 되면", "맨 왼쪽 상자가 나가요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        int[] eg = {1, 2, 3, 5, 5, 6, 8};
        for (int p = 0; p < N; p++) box(g, cx - 107 + p * 31, y + 2, 27, 30, SHADE[p], "" + eg[p]);
        return 36;
    }
}
