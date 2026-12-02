/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 합 네모 찾기 (G04), the person against the clock of three bots. A board (5x5 쉬움, 6x6
 * 보통, 7x7 어려움) holds 1~9 in some cells; an empty cell counts 0. The question: how many
 * rectangles of whole cells (one cell and squares included; a different place is a different
 * rectangle) add up to exactly the target? Five problems, 90 seconds each. Whoever answers
 * right first takes the problem; a wrong answer locks answering for 20 seconds. Most problems
 * wins; level, the less time spent on the solved ones.
 *
 * A problem is made from the seed with an answer of 0~12 (more cannot be counted in the
 * time); the answer is counted the long way, every rectangle. The bots do not count:
 * each draws the moment it answers from a range by level (BOT_T), and past 90 seconds means
 * it does not answer.
 */

import javax.microedition.lcdui.Graphics;

final class SumRects extends Game {
    static final int P = 4, PROBLEMS = 5, LIMIT_T = 900, LOCK_T = 200, REST_T = 25, MOST = 12, MARKS = 24;
    static final int[] SIZE = {5, 6, 7};
    /** Per level: a bot answers at a tick drawn from [from, to). */
    static final int[][] BOT_T = {{600, 1200}, {400, 1000}, {250, 800}};
    static final int P_MAKE = 0, P_SOLVE = 1, P_REST = 2, P_END = 3;
    /** Making a board: the share of empty cells in a hundred, and the targets a problem may ask for. */
    static final int BLANK = 40, T_LO = 5, T_HI = 15;
    /** The board on the help page, and what it asks. */
    static final int[] EXAMPLE = {3, 4, 9, 1, 7, 2, 5, 0, 8};
    static final int EXAMPLE_TARGET = 7, EXAMPLE_ANSWER = 3;

    int n, target, answer, prob, phase, elapsed, lock, solver, wait, tries;
    final int[] cell = new int[49], points = new int[P], spent = new int[P], botAt = new int[P];
    /** The person's cursor, the corner a rectangle is being drawn from (-1 = none), and the ones marked. */
    int cx, cy, anchor, nmark, said, saidT;
    final int[] mark = new int[MARKS];
    /** Answer entry: on or off, and the number so far (-1 = nothing typed). */
    boolean typing;
    int typed;

    int id() {
        return 4;
    }

    String name() {
        return "합 네모 찾기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Arcade.SUB);
        for (int i = 0; i < 4; i++) g.drawRect(cx - 9 + (i % 2) * 9, cy - 9 + (i / 2) * 9, 9, 9);
        g.setColor(GOOD);
        frame(g, cx - 10, cy - 10, 20, 11, 2);
    }

    void begin() {
        for (int s = 0; s < P; s++) points[s] = spent[s] = 0;
        prob = 0;
        n = SIZE[level()];
        make();
    }

    private void make() {
        phase = P_MAKE;
        tries = target = 0;
        busy = true;
    }

    /** How many rectangles of the n by n board add up to target. Every one is tried; an empty cell is 0. */
    static int count(int[] cell, int n, int target) {
        int[] sum = new int[(n + 1) * (n + 1)]; // sum[y][x]: everything above and left of (x, y)
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++)
                sum[(y + 1) * (n + 1) + x + 1] = cell[y * n + x] + sum[y * (n + 1) + x + 1] + sum[(y + 1) * (n + 1) + x] - sum[y * (n + 1) + x];
        int found = 0;
        for (int y0 = 0; y0 < n; y0++)
            for (int y1 = y0; y1 < n; y1++)
                for (int x0 = 0; x0 < n; x0++)
                    for (int x1 = x0; x1 < n; x1++)
                        if (sum[(y1 + 1) * (n + 1) + x1 + 1] - sum[y0 * (n + 1) + x1 + 1] - sum[(y1 + 1) * (n + 1) + x0] + sum[y0 * (n + 1) + x0] == target)
                            found++;
        return found;
    }

    /**
     * One try at a problem per call: a board, then a target drawn from the sums (T_LO~T_HI) that
     * at most 12 of its rectangles make. The call after that counts the answer with count(),
     * the same way the checks count it.
     */
    boolean think() {
        if (target > 0) { // the second call: the board and target are set, count the answer
            answer = count(cell, n, target);
            for (int s = 0; s < P; s++) botAt[s] = bot[s] < 0 ? 0 : BOT_T[bot[s]][0] + rnd.nextInt(BOT_T[bot[s]][1] - BOT_T[bot[s]][0]);
            phase = P_SOLVE;
            elapsed = lock = nmark = saidT = 0;
            anchor = solver = -1;
            typing = false;
            cx = cy = n / 2;
            clock(LIMIT_T);
            return true;
        }
        tries++;
        for (int i = 0; i < n * n; i++) cell[i] = rnd.nextInt(100) < BLANK ? 0 : 1 + rnd.nextInt(9);
        int[] made = new int[T_HI + 1];
        for (int y0 = 0; y0 < n; y0++) {
            int[] col = new int[n]; // column sums of rows y0..y1
            for (int y1 = y0; y1 < n; y1++) {
                for (int x0 = 0; x0 < n; x0++) {
                    col[x0] += cell[y1 * n + x0];
                }
                for (int x0 = 0; x0 < n; x0++) {
                    for (int x1 = x0, t = 0; x1 < n && (t += col[x1]) <= T_HI; x1++) made[t]++;
                }
            }
        }
        // A sum few rectangles make is the likelier target (weight 13 - how many); the first sum none makes weighs 3.
        int all = 0;
        boolean none = false;
        for (int t = T_LO; t <= T_HI; t++) {
            int w = made[t] > MOST ? 0 : made[t] > 0 ? MOST + 1 - made[t] : none ? 0 : 3;
            none |= made[t] == 0;
            made[t] = w;
            all += w;
        }
        if (all == 0) return false;
        int k = rnd.nextInt(all);
        for (target = T_LO; k >= made[target]; target++) k -= made[target];
        return false;
    }

    /** Seat s answers v: right takes the problem, wrong locks the person out for LOCK_T. */
    void guess(int s, int v) {
        if (phase != P_SOLVE || s == 0 && lock > 0) return;
        if (v != answer) {
            lock = LOCK_T;
            sound(Sound.BAD);
            buzz(80);
            return;
        }
        points[s]++;
        spent[s] += elapsed;
        solver = s;
        rest();
        sound(s == 0 ? Sound.GOOD : Sound.TOGGLE);
    }

    private void rest() {
        phase = P_REST;
        wait = REST_T;
        typing = false;
        anchor = -1;
        time = full = 0;
    }

    private int sumOf(int a, int b) {
        int x0 = Math.min(a % n, b % n), x1 = Math.max(a % n, b % n), y0 = Math.min(a / n, b / n), y1 = Math.max(a / n, b / n), t = 0;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) t += cell[y * n + x];
        return t;
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase != P_SOLVE) return;
        if (typing) {
            if (code >= '0' && code <= '9') {
                if (typed < 10) typed = (typed < 0 ? 0 : typed * 10) + code - '0';
            } else if (code == '*') {
                if (typed < 0) typing = false;
                else typed = typed < 10 ? -1 : typed / 10;
            } else if ((code == '#' || act == SOFT) && typed >= 0) {
                typing = false;
                guess(0, typed);
            }
            return;
        }
        if (code == '#') {
            if (lock > 0) {
                sound(Sound.BAD);
            } else {
                typing = true;
                typed = -1;
            }
        } else if (act == LEFT || act == RIGHT) {
            cx = (cx + (act == LEFT ? n - 1 : 1)) % n;
        } else if (act == UP || act == DOWN) {
            cy = (cy + (act == UP ? n - 1 : 1)) % n;
        } else if (act == FIRE) {
            int here = cy * n + cx;
            if (anchor < 0) {
                anchor = here;
                return;
            }
            // The second corner: a rectangle with the right sum stays marked (again takes the mark off), any other only says its sum.
            int a = Math.min(anchor % n, cx) + n * Math.min(anchor / n, cy), b = Math.max(anchor % n, cx) + n * Math.max(anchor / n, cy);
            said = sumOf(a, b);
            saidT = 20;
            anchor = -1;
            if (said != target) {
                sound(Sound.MOVE);
                return;
            }
            sound(Sound.GOOD);
            for (int i = 0; i < nmark; i++) {
                if (mark[i] != a * 64 + b) continue;
                mark[i] = mark[--nmark];
                return;
            }
            if (nmark < MARKS) mark[nmark++] = a * 64 + b;
        }
    }

    void tick() {
        if (phase == P_SOLVE) {
            elapsed++;
            if (lock > 0) lock--;
            if (saidT > 0) saidT--;
            for (int s = 0; s < P && phase == P_SOLVE; s++) if (bot[s] >= 0 && botAt[s] == elapsed) guess(s, answer);
            if (phase == P_SOLVE && timeUp()) rest();
        } else if (phase == P_REST) {
            if (--wait > 0) return;
            if (++prob == PROBLEMS) {
                phase = P_END;
                over = true;
            } else {
                make();
            }
        }
    }

    // ---- result ----
    String soft() {
        return typing ? "제출" : null;
    }

    String round() {
        return Math.min(prob + 1, PROBLEMS) + "/" + PROBLEMS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++)
            if (points[s] > points[seat] || points[s] == points[seat] && spent[s] < spent[seat]) p++;
        return p;
    }

    String note(int seat) {
        return points[seat] + "문제 " + spent[seat] / 10 + "초";
    }

    int score() {
        return points[0];
    }

    String scoreText(int v) {
        return v + "문제";
    }

    // ---- painting ----
    private void grid(Graphics g, int x0, int y0, int cs, int[] cell, int n) {
        for (int i = 0; i < n * n; i++) {
            int x = x0 + i % n * cs, y = y0 + i / n * cs;
            g.setColor(Arcade.SURFACE2);
            g.fillRect(x, y, cs - 1, cs - 1);
            if (cell[i] == 0) continue;
            g.setColor(Arcade.WHITE);
            g.fillRect(x + 1, y + 1, cs - 3, cs - 3);
            g.setColor(Arcade.TEXT);
            g.drawString("" + cell[i], x + cs / 2, y + (cs - lineH) / 2, TC);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int cs = 196 / n, x0 = (w - n * cs) / 2, y0 = top + lineH + 10;
        g.setColor(Arcade.TEXT);
        if (phase == P_MAKE) {
            g.drawString("문제를 만들고 있어요", w / 2, top + 100, TC);
            return;
        }
        Arcade.bold(g, "합이 " + target + " 인 네모는?", 8, top + 3, TL);
        if (phase >= P_REST) {
            g.setColor(GOOD);
            Arcade.bold(g, answer + "개", w - 8, top + 3, TR);
        } else if (typing) {
            g.setColor(Arcade.ACCENT);
            g.fillRoundRect(w - 62, top, 56, lineH + 6, 10, 10);
            g.setColor(Arcade.WHITE);
            Arcade.bold(g, "답 " + (typed < 0 ? "" : "" + typed) + (frame() % 4 < 2 ? "_" : ""), w - 56, top + 3, TL);
        } else if (lock > 0) {
            g.setColor(BAD);
            g.drawString("잠김 " + (lock + 9) / 10, w - 8, top + 3, TR);
        }
        grid(g, x0, y0, cs, cell, n);
        for (int i = 0; i < nmark; i++) {
            int a = mark[i] / 64, b = mark[i] % 64;
            g.setColor(GOOD);
            frame(g, x0 + a % n * cs + 1, y0 + a / n * cs + 1, (b % n - a % n + 1) * cs - 3, (b / n - a / n + 1) * cs - 3, 2);
        }
        if (bot[0] < 0 && phase == P_SOLVE) {
            int here = cy * n + cx;
            if (anchor >= 0) {
                int a = Math.min(anchor % n, cx) + n * Math.min(anchor / n, cy), b = Math.max(anchor % n, cx) + n * Math.max(anchor / n, cy);
                g.setColor(WARN);
                frame(g, x0 + a % n * cs - 1, y0 + a / n * cs - 1, (b % n - a % n + 1) * cs + 1, (b / n - a / n + 1) * cs + 1, 2);
            }
            g.setColor(Arcade.ACCENT);
            frame(g, x0 + here % n * cs, y0 + here / n * cs, cs - 1, cs - 1, 3);
        }
        int y = y0 + n * cs + 5;
        for (int s = 0; s < P; s++) {
            int x = 10 + s * 58;
            if (phase == P_REST && s == solver) {
                g.setColor(0xD9F2E4);
                g.fillRoundRect(x - 6, y - 1, 56, 18, 8, 8);
            }
            face(g, s, x + 4, y + 8, 7);
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, "" + points[s], x + 18, y, TL);
        }
        String s;
        int color = Arcade.SUB;
        if (phase >= P_REST) {
            s = solver < 0 ? "아무도 못 맞혔어요" : who(solver) + " 맞혔어요";
            color = solver == 0 ? GOOD : Arcade.TEXT;
        } else if (typing) {
            s = "숫자로 쓰고 왼쪽 키로 내요";
        } else if (saidT > 0) {
            s = said == target ? "맞아요. 합이 " + said + " 이에요" : "이 네모의 합은 " + said + " 이에요";
            color = said == target ? GOOD : Arcade.TEXT;
        } else if (lock > 0) {
            s = "틀렸어요. 잠깐 답을 못 내요";
            color = BAD;
        } else {
            s = anchor < 0 ? "5 표시, # 답 쓰기" : "반대쪽 끝에서 5 를 눌러요";
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "숫자판에서 네모를 찾아요", "네모 안 숫자를 다 더해서", "목표와 같은 네모가", "모두 몇 개인지 세어요", "한 칸짜리도 네모예요"},
            {"세는 법", "자리가 다르면 다른 네모예요", "빈칸은 0 으로 쳐요", "하나도 없으면 답은 0 이에요", "답은 12 를 넘지 않아요"},
            {"겨루기", "문제는 다섯 개예요", "먼저 맞힌 쪽이 그 문제를 얻어요", "틀리면 20초 동안 답을 못 내요", "많이 맞힌 쪽이 이기고", "같으면 빨리 푼 쪽이 이겨요"},
            {"표시하기", "5 로 네모의 한쪽 끝을 찍고", "반대쪽 끝에서 다시 5 를 눌러요", "합이 맞으면 초록 테두리가 남아요", "세는 데 쓰는 표시일 뿐이에요"},
            {"키와 시간", "2 4 6 8 로 칸을 옮겨요", "# 을 누르고 숫자로 답을 써요", "* 로 지우고 왼쪽 키로 내요", "문제마다 90초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        // The three that make 7: 3 + 4, the 7, and the 7 with the empty cell under it.
        grid(g, cx - 96, y, 28, EXAMPLE, 3);
        g.setColor(GOOD);
        frame(g, cx - 95, y + 1, 53, 25, 2);
        frame(g, cx - 67, y + 29, 25, 25, 2);
        g.setColor(WARN);
        frame(g, cx - 69, y + 27, 29, 57, 2);
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, "합이 " + EXAMPLE_TARGET + " 인 네모", cx + 4, y + 24, TL);
        g.drawString("모두 " + EXAMPLE_ANSWER + "개예요", cx + 4, y + 28 + lineH, TL);
        return 86;
    }
}
