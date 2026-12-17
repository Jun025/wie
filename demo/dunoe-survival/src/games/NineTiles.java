/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 아홉 타일 (G23), one against one. Each side holds the number tiles 0 ~ 8, each to be used once: the five even
 * ones are dark, the four odd ones light. Nine times: the one who leads puts a tile face down, the other sees
 * only whether it is dark or light and answers with a tile, and the bigger number takes a point. The numbers stay
 * face down until the game is over: all that is said is who won. The winner leads next; the same number scores
 * nothing and the lead stays. The game stops as soon as the one behind can no longer catch up. Level after nine,
 * a new set is played, three at most.
 *
 * What a bot knows of the other side is what everyone saw: the colour of each tile it played and who won that
 * round, with the bot's own tile of that round (belief(): for each set of tiles the other may have used up, in
 * how many ways). 쉬움 plays at random. 보통 answers with its smallest tile above the middle of what the tile
 * out could be, and leads at random. 어려움 scores each of its tiles over a sample of the sets that still fit:
 * this round's point, plus what the tiles left on both sides are worth if they meet at random.
 */

import javax.microedition.lcdui.Graphics;

final class NineTiles extends Game {
    static final int N = 9, SETS = 3;
    static final int P_LEAD = 0, P_REPLY = 1, P_DOWN = 2, P_SHOW = 3, P_END = 4;
    static final int MOVE_T = 200, DOWN_T = 6, SHOW_T = 16;
    /** The engine's JVM is slow: a think() call looks at this many sets of tiles, or weighs one. */
    static final int SLICE = 64, SAMPLE = 16;

    /** By side: the tiles used (by number), the tile out this round (-1 = none yet), the points. */
    final boolean[][] used = new boolean[2][N];
    final int[] out = new int[2], score = new int[2];
    /** By side and round: the number played (its owner's to know), and what both saw of it: 0 dark, 1 light. */
    final int[][] histV = new int[2][N], histC = new int[2][N];
    /** By round: who won it, -1 for the same number. */
    final int[] histWin = new int[N];
    int phase, lead, turn, set, wait, cur;

    // The running bot job.
    private int jobSeat, pass, jr, jm, stride, hits;
    private long num, den;
    /** By the set of tiles the other side has used (a bit a tile): in how many ways the rounds so far allow it. */
    private final int[] ways = new int[1 << N], next = new int[1 << N];
    private final int[] tot = new int[N], mine = new int[N], theirs = new int[N], row = new int[N], col = new int[N];

    int id() {
        return 23;
    }

    int tags() {
        return tags(MIND, 0, BUNDLE2);
    }

    String name() {
        return "아홉 타일";
    }

    int seats() {
        return 2;
    }

    /** Even numbers are dark. */
    static boolean dark(int v) {
        return v % 2 == 0;
    }

    void icon(Graphics g, int cx, int cy) {
        Pieces.tile(g, cx - 10, cy - 8, 9, 14, true, null);
        Pieces.tile(g, cx + 1, cy - 5, 9, 14, false, null);
        g.setColor(Ui.KIND[MIND - 1]);
        g.fillRect(cx - 10, cy + 9, 20, 2);
    }

    void begin() {
        set = 1;
        lead = rnd.nextInt(1000) & 1; // not nextInt(2): that is the seed's top bit, the same for seeds that lie close
        newSet();
    }

    private void newSet() {
        turn = 0;
        score[0] = score[1] = 0;
        for (int s = 0; s < 2; s++) {
            for (int i = 0; i < N; i++) {
                used[s][i] = false;
                histV[s][i] = histC[s][i] = 0;
            }
        }
        for (int i = 0; i < N; i++) histWin[i] = -1;
        startRound();
    }

    private void startRound() {
        out[0] = out[1] = -1;
        phase = P_LEAD;
        ask(lead);
    }

    /** It is seat s's move: a job for a bot, the clock for the person. */
    private void ask(int s) {
        if (bot[s] >= 0) {
            jobSeat = s;
            pass = jr = 0;
            busy = true;
        } else {
            clock(MOVE_T);
            cur = first(s);
        }
    }

    /** The smallest tile seat s still has. */
    int first(int s) {
        for (int i = 0; i < N; i++) if (!used[s][i]) return i;
        return 0;
    }

    /** Seat s puts tile v out; false if it may not (not its move, or the tile is used). The leader's lies face down, the answer starts the opening. */
    boolean play(int s, int v) {
        if (v < 0 || v >= N || used[s][v] || out[s] >= 0 || phase != (s == lead ? P_LEAD : P_REPLY)) return false;
        out[s] = v;
        used[s][v] = true;
        time = full = 0;
        sound(Sound.MOVE);
        if (phase == P_LEAD) {
            phase = P_REPLY;
            ask(1 - s);
        } else {
            phase = P_DOWN;
            wait = DOWN_T;
        }
        return true;
    }

    private void open() {
        int win = out[0] > out[1] ? 0 : out[1] > out[0] ? 1 : -1;
        if (win >= 0) {
            score[win]++;
            lead = win;
        }
        for (int s = 0; s < 2; s++) {
            histV[s][turn] = out[s];
            histC[s][turn] = out[s] & 1;
        }
        histWin[turn] = win;
        phase = P_SHOW;
        wait = SHOW_T;
        sound(win == 0 ? Sound.GOOD : win == 1 ? Sound.BAD : Sound.TOGGLE);
        if (win == 0) buzz(40);
    }

    private void next() {
        turn++;
        int gap = Math.abs(score[0] - score[1]);
        if (turn < N && gap <= N - turn) {
            startRound();
        } else if (gap > 0 || set == SETS) {
            phase = P_END;
            over = true;
        } else {
            set++;
            newSet();
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || out[0] >= 0 || phase != (lead == 0 ? P_LEAD : P_REPLY)) return;
        if (act == LEFT || act == RIGHT) {
            do cur = (cur + (act == LEFT ? N - 1 : 1)) % N; while (used[0][cur]);
        } else if (act == FIRE || code == '#') {
            play(0, cur);
        }
    }

    void tick() {
        if (phase == P_LEAD || phase == P_REPLY) {
            if (timeUp()) play(0, first(0)); // out of time: the smallest tile
        } else if (phase == P_DOWN) {
            if (--wait == 0) open();
        } else if (phase == P_SHOW && --wait == 0) {
            next();
        }
    }

    // ---- the bots ----
    /**
     * One round of what the other side showed, folded into the belief: {@code from} and {@code to} are by the set of
     * tiles it has used. It played a tile of {@code colour} (0 dark, 1 light) that was bigger than ({@code rel} 1),
     * smaller than (-1) or the same as (0) the bot's own {@code mine}. Nothing else of that tile is read.
     */
    static void narrow(int[] from, int[] to, int colour, int rel, int mine) {
        for (int m = 0; m < to.length; m++) to[m] = 0;
        for (int m = 0; m < from.length; m++) {
            if (from[m] == 0) continue;
            for (int x = 0; x < N; x++) {
                if ((m >> x & 1) != 0 || (x & 1) != colour) continue;
                if (rel > 0 ? x <= mine : rel < 0 ? x >= mine : x != mine) continue;
                to[m | 1 << x] += from[m];
            }
        }
    }

    boolean think() {
        int s = jobSeat, o = 1 - s, lvl = bot[s];
        boolean reply = phase == P_REPLY;
        if (lvl == EASY || lvl == NORMAL && !reply) {
            int k = rnd.nextInt(N - turn), v = 0;
            for (; used[s][v] || k-- > 0; v++) {}
            return moved(s, v);
        }
        if (pass == 0) { // the belief, a round a call
            if (jr == 0) {
                for (int m = 0; m < ways.length; m++) ways[m] = 0;
                ways[0] = 1;
            }
            if (jr < turn) {
                narrow(ways, next, histC[o][jr], histWin[jr] < 0 ? 0 : histWin[jr] == o ? 1 : -1, histV[s][jr]);
                System.arraycopy(next, 0, ways, 0, ways.length);
                jr++;
                return false;
            }
            hits = 0;
            for (int m = 0; m < ways.length; m++) if (ways[m] > 0) hits++;
            stride = Math.max(1, hits / SAMPLE);
            for (int i = 0; i < N; i++) tot[i] = 0;
            num = den = 0;
            hits = jm = 0;
            pass = 1;
            return false;
        }
        int colour = reply ? out[o] & 1 : -1; // of the tile lying face down: its colour is all that is seen
        if (lvl == NORMAL) {
            // the mean of what the tile out could be, over every set that fits
            for (int end = Math.min(ways.length, jm + SLICE); jm < end; jm++) {
                if (ways[jm] == 0) continue;
                for (int x = 0; x < N; x++) {
                    if ((jm >> x & 1) != 0 || (x & 1) != colour) continue;
                    num += (long) ways[jm] * x;
                    den += ways[jm];
                }
            }
            if (jm < ways.length) return false;
            int best = -1;
            for (int v = 0; v < N && best < 0; v++) if (!used[s][v] && v * den > num) best = v;
            return moved(s, best < 0 ? first(s) : best);
        }
        // 어려움: one fitting set a call, SAMPLE of them evenly spaced
        for (; jm < ways.length; jm++) {
            if (ways[jm] == 0 || hits++ % stride != 0) continue;
            weigh(s, jm, ways[jm], colour);
            jm++;
            return false;
        }
        // near the best total the choice is the seed's, so that the same position is not always the same tile
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, best = -1;
        for (int v = 0; v < N; v++) {
            if (used[s][v]) continue;
            lo = Math.min(lo, tot[v]);
            hi = Math.max(hi, tot[v]);
        }
        for (int v = 0; v < N; v++) {
            if (used[s][v]) continue;
            tot[v] += rnd.nextInt((hi - lo) / 8 + 1);
            if (best < 0 || tot[v] > tot[best]) best = v;
        }
        return moved(s, best);
    }

    /** The bot's tile goes out; true if that ended the job (the next move may be a bot's too). */
    private boolean moved(int s, int v) {
        busy = false;
        play(s, v);
        return !busy;
    }

    /**
     * Adds one set of tiles the other side may have used to each of seat s's tiles' totals: this round's point, and
     * what the tiles left on both sides are worth to s if they meet at random (pairs s wins less pairs it loses), on
     * one scale. colour >= 0: s answers a tile of that colour (each tile of it the set leaves is a case).
     * colour < 0: s leads, and the other side is taken to answer as 보통 does: with its smallest tile above the
     * middle of s's tiles of the colour it sees, else with its smallest.
     */
    private void weigh(int s, int usedSet, int weight, int colour) {
        int n = 0, k = 0, full = 0;
        for (int x = 0; x < N; x++) if ((usedSet >> x & 1) == 0) theirs[n++] = x;
        for (int v = 0; v < N; v++) if (!used[s][v]) mine[k++] = v;
        for (int e = 0; e < n; e++) col[e] = 0;
        int[] sum = {0, 0}, cnt = {0, 0};
        for (int p = 0; p < k; p++) {
            row[p] = 0;
            for (int e = 0; e < n; e++) {
                int sg = mine[p] > theirs[e] ? 1 : mine[p] < theirs[e] ? -1 : 0;
                row[p] += sg;
                col[e] += sg;
            }
            full += row[p];
            sum[mine[p] & 1] += mine[p];
            cnt[mine[p] & 1]++;
        }
        for (int p = 0; p < k; p++) {
            int v = mine[p], lead = 0;
            if (colour < 0) for (lead = 0; lead < n && theirs[lead] * cnt[v & 1] <= sum[v & 1]; lead++) {}
            if (lead == n) lead = 0;
            for (int e = colour < 0 ? lead : 0; e < n; e++) {
                if (colour >= 0 && (theirs[e] & 1) != colour) continue;
                int sg = v > theirs[e] ? 1 : v < theirs[e] ? -1 : 0;
                tot[v] += weight * ((k - 1) * sg + full - row[p] - col[e] + sg);
                if (colour < 0) break;
            }
        }
    }

    // ---- result ----
    /** The round being played, or once the game is over the last one that was. */
    String round() {
        return (set > 1 ? set + "판 " : "") + Math.min(over ? turn : turn + 1, N) + "/" + N;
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
    void paint(Graphics g, int top, int w, int bottom) {
        int me = 0, op = 1, y = top + 4;
        face(g, op, 18, y + 8, 8);
        g.setColor(Ui.TEXT);
        g.drawString(seat(op), 32, y, TL);
        Arcade.bold(g, score[op] + "점", w - 12, y, TR);
        // The rounds so far: the other side's tile over the person's. Theirs is its colour and nothing more until the game is over.
        y += lineH + 6;
        for (int t = 0; t < N; t++) {
            int x = 9 + t * 25;
            boolean done = t < turn || t == turn && phase == P_SHOW;
            for (int s = 1; s >= 0; s--) {
                int cy = y + (1 - s) * 24;
                if (!done) {
                    Pieces.hole(g, x, cy, 22, 20, null);
                    continue;
                }
                Pieces.tile(g, x, cy, 22, 20, histC[s][t] == 0, s == me || over ? "" + histV[s][t] : null);
                if (histWin[t] == s) {
                    g.setColor(GOOD);
                    frame(g, x - 2, cy - 2, 26, 24, 2);
                }
            }
        }
        // The two tiles out: the person's shows its number to the person, the other side's its colour.
        y += 52;
        boolean shown = phase == P_SHOW;
        for (int s = 0; s < 2; s++) {
            int x = s == op ? w / 2 - 58 : w / 2 + 14;
            if (out[s] < 0 || phase == P_END) Pieces.hole(g, x, y, 44, 44, null);
            else Pieces.tile(g, x, y, 44, 44, dark(out[s]), s == me ? "" + out[s] : null);
            if (shown && histWin[turn] == s) {
                g.setColor(GOOD);
                frame(g, x - 4, y - 4, 52, 52, 3);
            }
            g.setColor(Ui.SUB);
            g.drawString(seat(s), x + 22, y + 50, TC);
        }
        g.setColor(Ui.SUB);
        if (!shown) g.drawString("대", w / 2, y + 16, TC);
        else if (histWin[turn] < 0) g.drawString("같아요", w / 2, y + 50, TC);
        y += 68;
        face(g, me, 18, y + 8, 8);
        g.setColor(Ui.TEXT);
        g.drawString(seat(me), 32, y, TL);
        Arcade.bold(g, score[me] + "점", w - 12, y, TR);
        y += lineH + 8;
        boolean myMove = bot[me] < 0 && out[me] < 0 && phase == (lead == me ? P_LEAD : P_REPLY);
        for (int v = 0; v < N; v++) {
            int x = 9 + v * 25;
            if (used[me][v]) Pieces.hole(g, x, y, 22, 30, "" + v);
            else Pieces.tile(g, x, y, 22, 30, dark(v), "" + v);
            if (myMove && v == cur) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 3, y - 3, 28, 36, 2);
                for (int i = 0; i < 4; i++) g.drawLine(x + 11 - i, y - 5 - i, x + 11 + i, y - 5 - i);
            }
        }
        String s = null;
        int color = Ui.SUB;
        if (phase == P_LEAD) {
            s = lead == me ? "먼저 낼 타일을 골라요" : who(op) + " 고르고 있어요";
        } else if (phase == P_REPLY) {
            s = lead == me ? who(op) + " 받을 타일을 골라요" : (dark(out[op]) ? "검정" : "흰색") + " 타일이에요. 받을 타일은요?";
        } else if (phase == P_DOWN) {
            s = "타일을 겨뤄요";
        } else if (phase == P_SHOW) {
            s = histWin[turn] < 0 ? "같은 숫자라 점수가 없어요" : who(histWin[turn]) + " 1점 얻었어요";
            color = histWin[turn] == me ? GOOD : Ui.TEXT;
        } else {
            s = "숫자를 모두 열었어요";
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "숫자 타일 아홉 장을 하나씩 내서", "큰 수를 낸 쪽이 1점을 얻어요", "타일은 0 부터 8 까지예요", "한 장은 한 번만 써요", "아홉 번 겨룬 뒤", "점수가 많은 쪽이 이겨요"},
            {"타일 색", "짝수 다섯 장은 검정이에요", "홀수 넉 장은 흰색이에요", "상대 타일은 색만 보여요", "숫자는 판이 끝나야 열려요", "그때까지는 누가 이겼는지만 알아요"},
            {"겨루기", "먼저 내는 쪽이 한 장을 엎어 내요", "나중 쪽은 색을 보고 한 장을 내요", "이긴 쪽이 다음에 먼저 내요", "같은 수면 점수가 없고", "먼저 내던 쪽이 또 먼저 내요"},
            {"판의 끝", "뒤집을 수 없게 벌어지면", "바로 끝나요", "아홉 번 뒤에 점수가 같으면", "새 판을 해요", "세 판까지 하고", "그래도 같으면 비겨요"},
            {"키와 시간", "4 6 으로 타일을 골라요", "5 로 내요", "한 번에 20초예요", "시간이 다 되면", "가장 작은 타일이 나가요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        for (int v = 0; v < N; v++) Pieces.tile(g, cx - 112 + v * 25, y + 2, 22, 30, dark(v), "" + v);
        return 36;
    }
}
