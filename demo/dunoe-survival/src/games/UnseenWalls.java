/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 안 보이는 벽 (G33), one against one on a board of 7 x 7 squares. Between the squares stand 32 walls that
 * nobody is shown. The two leave from the two bottom corners and each walks to the corner diagonally
 * across: the person from the bottom left to the top right, the other side from the bottom right to the
 * top left. The board is laid by a generator: 32 of the 84 places between squares, taken again until both
 * can arrive and the shortest way of each is as long as the other's.
 *
 * A turn is a walk of exactly three squares, each up, down, left or right. A step into a wall fails: the
 * walk stops there, the walker goes back to the corner it left from and starts its next turn there. The
 * wall is shown to both for a moment. Twice a round a side may call 「두 배」 and then walks exactly six.
 * Whoever stands on its far corner first wins, also in the middle of a walk. 60 turns each without an
 * arrival is a draw. When the round is over every wall is shown.
 *
 * The bots keep a list of walls: every wall anyone runs into is added to a bot's list with a chance by its
 * level (쉬움 50 in 100, 보통 80, 어려움 always), and a bot walks the shortest way that crosses none of the
 * walls on its list, taking every place it does not know for open. It never reads the board's walls.
 * 「두 배」: 쉬움 calls it one turn in four, whenever. 보통 calls it when four to six squares are left, to
 * arrive in this turn. 어려움 does the same and also calls it when the next six steps of its way are all
 * steps somebody has already walked.
 *
 * What differs from the plan (세부기획 문서의 G33 절):
 * - One step back is the key 0, not CLR (CLR pauses the round in this collection).
 * - 「기록 도움」 is not a setting: at 쉬움 the walls anyone has run into stay on the board, at 보통 and
 *   어려움 nothing stays. The hub has no such setting and a game does not read the hub's.
 * - A square is 33 px, not 34, so that two lines of text fit under the board.
 * - The plan names no time for a turn: 30 s. When it runs out a way that is laid in full is walked, and
 *   otherwise the turn is rested (nobody moves). Who walks first is drawn from the seed.
 * - A way may be shorter than three only where it ends on the far corner (arriving in the middle of a walk).
 * - 60 turns each without an arrival is a draw (the plan has no end for a round nobody finishes).
 */

import java.util.Random;
import javax.microedition.lcdui.Graphics;

final class UnseenWalls extends Game {
    static final int W = 7, N = W * W, HE = (W - 1) * W, E = 2 * HE, WALLS = 32, STEPS = 3, TWICE = 2, LIMIT = 60;
    /** Per side (0 the person): the corner it leaves from and the corner it walks to. */
    static final int[] START = {N - W, N - 1}, GOAL = {W - 1, 0};
    /** Per level: of 100 walls seen, how many a bot keeps. */
    static final int[] MEM = {50, 80, 100};
    static final int P_GEN = 0, P_PLOT = 1, P_THINK = 2, P_WALK = 3, P_BUMP = 4, P_WIN = 5, P_END = 6;
    static final int TURN_T = 300, STEP_T = 3, BUMP_T = 12, WIN_T = 30;
    /** Up, down, left, right. */
    static final int[] DX = {0, 0, -1, 1}, DY = {-1, 1, 0, 0};

    /** Per place between two squares (edge()): a wall stands there / somebody ran into it / somebody walked through it. */
    final boolean[] wall = new boolean[E], seen = new boolean[E], passed = new boolean[E];
    /** Per side: the walls a bot sitting there has kept. All a bot's choice of way reads. */
    final boolean[][] know = new boolean[2][E];
    final int[] pos = new int[2], bumps = new int[2], left = new int[2], turns = new int[2];
    /** The way being laid or walked: its squares in order, how many, and how many of them are walked. */
    final int[] path = new int[2 * STEPS];
    int phase, turn, first, wait, npath, stepAt, bumpEdge, winner, len, tries;
    boolean dbl, why, rested;
    private final int[] perm = new int[E], d = new int[N], q = new int[N];

    int id() {
        return 33;
    }

    int tags() {
        return tags(MEMORY, 0, BUNDLE2);
    }

    String name() {
        return "안 보이는 벽";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.LINE);
        g.fillRect(cx - 10, cy - 10, 20, 20);
        g.setColor(Ui.CARD);
        g.fillRect(cx - 9, cy - 9, 18, 18);
        g.setColor(tint());
        g.fillRect(cx - 7, cy + 3, 4, 4);
        g.fillRect(cx - 1, cy + 3, 4, 4);
        g.fillRect(cx - 1, cy - 3, 4, 4);
        g.setColor(BAD);
        g.fillRect(cx - 4, cy - 7, 10, 2);
        g.setColor(Ui.ACCENT);
        g.fillArc(cx + 3, cy + 2, 6, 6, 0, 360);
    }

    // ---- the rules ----
    /** The square next to c towards k (up, down, left, right), -1 off the board. */
    static int next(int c, int k) {
        int x = c % W + DX[k], y = c / W + DY[k];
        return x < 0 || x >= W || y < 0 || y >= W ? -1 : y * W + x;
    }

    /** The place between two squares side by side: 0 ~ 41 between left and right neighbours, 42 ~ 83 between upper and lower. */
    static int edge(int a, int b) {
        int lo = a < b ? a : b;
        return (a < b ? b - a : a - b) == 1 ? lo / W * (W - 1) + lo % W : HE + lo;
    }

    /** Into d: from every square, how many steps to goal past none of these walls (-1 = no way). */
    static void field(boolean[] walls, int goal, int[] d, int[] q) {
        for (int i = 0; i < N; i++) d[i] = -1;
        int head = 0, tail = 0;
        q[tail++] = goal;
        d[goal] = 0;
        while (head < tail) {
            int c = q[head++];
            for (int k = 0; k < 4; k++) {
                int nb = next(c, k);
                if (nb < 0 || d[nb] >= 0 || walls[edge(c, nb)]) continue;
                d[nb] = d[c] + 1;
                q[tail++] = nb;
            }
        }
    }

    /** One try at a board: 32 walls at random. Returns the length of both shortest ways if both exist and are equal, else 0. */
    static int lay(Random r, boolean[] walls, int[] perm, int[] d, int[] q) {
        for (int i = 0; i < E; i++) walls[i] = false;
        for (int i = 0; i < WALLS; i++) {
            int j = i + r.nextInt(E - i), t = perm[i];
            perm[i] = perm[j];
            perm[j] = t;
            walls[perm[i]] = true;
        }
        field(walls, GOAL[0], d, q);
        int a = d[START[0]];
        field(walls, GOAL[1], d, q);
        return a > 0 && a == d[START[1]] ? a : 0;
    }

    /** How many squares the side to move has to lay. */
    int need() {
        return dbl ? 2 * STEPS : STEPS;
    }

    /** Whether the way laid may be walked: all its squares, or fewer that end on the far corner. */
    boolean full() {
        return npath == need() || npath > 0 && path[npath - 1] == GOAL[turn];
    }

    // ---- the flow ----
    void begin() {
        for (int i = 0; i < E; i++) {
            wall[i] = seen[i] = passed[i] = know[0][i] = know[1][i] = false;
            perm[i] = i;
        }
        for (int s = 0; s < 2; s++) {
            pos[s] = START[s];
            bumps[s] = turns[s] = 0;
            left[s] = TWICE;
        }
        turn = first = 0; // drawn once the board is laid
        npath = stepAt = len = tries = wait = 0;
        bumpEdge = winner = -1;
        dbl = why = rested = false;
        phase = P_GEN; // the board is a bot job: one try a think()
        busy = true;
    }

    /** The side to move starts its turn: a job for a bot, the clock for the person. */
    void startTurn() {
        npath = stepAt = 0;
        dbl = why = false;
        if (bot[turn] < 0) rested = false;
        if (bot[turn] >= 0) {
            phase = P_THINK;
            busy = true;
        } else {
            phase = P_PLOT;
            clock(TURN_T);
        }
    }

    /** The way laid is walked, a step every few ticks. */
    void go() {
        time = full = 0;
        if (dbl) left[turn]--;
        stepAt = 0;
        why = false;
        phase = P_WALK;
        wait = STEP_T;
    }

    /** One step of the walk: into a wall and back to the corner, or on; onto the far corner and the round is won. */
    private void step() {
        int s = turn, a = pos[s], b = path[stepAt], e = edge(a, b);
        if (wall[e]) {
            seen[e] = true;
            bumps[s]++;
            bumpEdge = e;
            // Both saw it. A bot keeps it by its level's chance.
            for (int i = 0; i < 2; i++) if (bot[i] >= 0 && rnd.nextInt(100) < MEM[bot[i]]) know[i][e] = true;
            phase = P_BUMP;
            wait = BUMP_T;
            sound(s == 0 ? Sound.BAD : Sound.TOGGLE);
            if (s == 0) buzz(60);
            return;
        }
        passed[e] = true;
        pos[s] = b;
        stepAt++;
        sound(Sound.MOVE);
        if (b == GOAL[s]) {
            turns[s]++;
            winner = s;
            phase = P_WIN;
            wait = WIN_T;
            sound(s == 0 ? Sound.GOOD : Sound.OVER);
        } else if (stepAt == npath) {
            pass();
        } else {
            wait = STEP_T;
        }
    }

    /** The turn is over without an arrival: the other side's turn, or a draw when both have had all theirs. */
    private void pass() {
        turns[turn]++;
        if (turns[0] >= LIMIT && turns[1] >= LIMIT) {
            phase = P_WIN;
            wait = WIN_T;
            sound(Sound.OVER);
            return;
        }
        turn = 1 - turn;
        startTurn();
    }

    void key(int code, int act) {
        if (phase != P_PLOT || bot[turn] >= 0) return;
        int end = npath == 0 ? pos[turn] : path[npath - 1];
        if (code == '*') {
            if (left[turn] > 0) {
                dbl = !dbl;
                if (npath > need()) npath = need();
                sound(Sound.TOGGLE);
            }
            why = false;
        } else if (code == '0') {
            if (npath > 0) npath--;
            why = false;
        } else if (code == '#' || act == FIRE) {
            why = !full();
            if (why) sound(Sound.BAD);
            else go();
        } else {
            int k = act == UP ? 0 : act == DOWN ? 1 : act == LEFT ? 2 : act == RIGHT ? 3 : -1, nb = k < 0 ? -1 : next(end, k);
            if (nb < 0 || full()) return;
            path[npath++] = nb;
            why = false;
            sound(Sound.MOVE);
        }
    }

    void tick() {
        if (phase == P_PLOT) {
            if (!timeUp()) return;
            if (full()) {
                go();
            } else {
                rested = true;
                pass();
            }
        } else if (phase == P_WALK) {
            if (--wait == 0) step();
        } else if (phase == P_BUMP) {
            if (--wait > 0) return;
            pos[turn] = START[turn];
            bumpEdge = -1;
            pass();
        } else if (phase == P_WIN) {
            if (--wait == 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    // ---- the bots ----
    boolean think() {
        if (phase == P_GEN) {
            tries++;
            len = lay(rnd, wall, perm, d, q);
            if (len == 0) return false;
            turn = first = rnd.nextInt(2);
            startTurn();
            return bot[turn] < 0; // a bot moving first: its job is the next call
        }
        plan(turn);
        go();
        return true;
    }

    /** Side s lays its way: the shortest past the walls it has kept, three squares of it or six. */
    void plan(int s) {
        field(know[s], GOAL[s], d, q);
        int dist = d[pos[s]], cur = pos[s];
        boolean hard = bot[s] == HARD && left[s] > 0 && dist > 2 * STEPS;
        if (left[s] > 0) dbl = bot[s] == EASY ? rnd.nextInt(4) == 0 : dist > STEPS && dist <= 2 * STEPS || hard;
        npath = 0;
        for (int n = Math.min(need(), dist); npath < n; ) {
            for (int k = 0; k < 4; k++) {
                int nb = next(cur, k);
                if (nb < 0 || know[s][edge(cur, nb)] || d[nb] != d[cur] - 1) continue;
                // 어려움, far from the corner: six only over steps already walked by somebody.
                if (hard && !passed[edge(cur, nb)]) dbl = hard = false;
                path[npath++] = cur = nb;
                break;
            }
            if (!dbl && npath >= STEPS) break;
        }
        if (!dbl && npath > STEPS) npath = STEPS;
    }

    // ---- result ----
    String round() {
        return phase == P_GEN ? null : (phase >= P_WIN ? turns[turn] : turns[turn] + 1) + "/" + LIMIT;
    }

    int place(int seat) {
        return winner < 0 || winner == seat ? 1 : 2;
    }

    String note(int seat) {
        return bumps[seat] + "번 부딪힘";
    }

    int score() {
        return winner == 0 ? LIMIT + 1 - turns[0] : 0;
    }

    String scoreText(int v) {
        return v <= 0 ? "아직 못 닿음" : (LIMIT + 1 - v) + "차례 만에 도착";
    }

    // ---- painting ----
    private static final int C = 33, BX = 4;

    /** The wall at a place between two squares, as a bar 2 * t + 1 thick. */
    private static void bar(Graphics g, int e, int by, int color, int t) {
        g.setColor(color);
        if (e < HE) g.fillRect(BX + (e % (W - 1) + 1) * C - t, by + e / (W - 1) * C + 1, 2 * t + 1, C - 1);
        else g.fillRect(BX + (e - HE) % W * C + 1, by + ((e - HE) / W + 1) * C - t, C - 1, 2 * t + 1);
    }

    /** A far corner: a flag of the colour of the side that walks to it. */
    private static void flag(Graphics g, int cx, int cy, int color) {
        g.setColor(Ui.SUB);
        g.fillRect(cx - 6, cy - 10, 2, 21);
        g.setColor(color);
        g.fillTriangle(cx - 4, cy - 10, cx + 8, cy - 5, cx - 4, cy);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int by = top + 2, other = Ui.FUR[0];
        boolean mine = phase == P_PLOT && bot[turn] < 0, open = phase >= P_WIN, keep = level() == EASY;
        g.setColor(Ui.LINE);
        g.fillRect(BX, by, W * C + 1, W * C + 1);
        for (int i = 0; i < N; i++) {
            g.setColor(i == START[0] ? Ui.ACCENT_BG : i == START[1] ? Ui.KIND_BG[1] : Ui.CARD);
            g.fillRect(BX + i % W * C + 1, by + i / W * C + 1, C - 1, C - 1);
        }
        for (int s = 0; s < 2; s++) flag(g, BX + GOAL[s] % W * C + C / 2, by + GOAL[s] / W * C + C / 2, s == 0 ? Ui.ACCENT : other);
        // Walls: none while the round is on, but the ones run into where the level keeps them. All of them once it is over.
        for (int e = 0; e < E; e++) if (open ? wall[e] : keep && seen[e]) bar(g, e, by, seen[e] ? WARN : Ui.SUB, 1);
        if (bumpEdge >= 0) bar(g, bumpEdge, by, BAD, 2);
        if (mine) {
            g.setColor(Ui.ACCENT);
            for (int i = 0; i < npath; i++) {
                int cx = BX + path[i] % W * C + C / 2, cy = by + path[i] / W * C + C / 2;
                g.fillRect(cx - 3, cy - 3, 7, 7);
                if (i == npath - 1) frame(g, cx - 14, cy - 14, 29, 29, 2);
            }
        }
        for (int s = 1; s >= 0; s--) {
            boolean same = pos[0] == pos[1];
            face(g, s, BX + pos[s] % W * C + C / 2 + (same ? s == 0 ? -7 : 7 : 0), by + pos[s] / W * C + C / 2 + 1, same ? 7 : 10);
        }

        String s = null, hint = "두 배 나 " + left[0] + "번, " + seat(1) + " " + left[1] + "번";
        int color = Ui.SUB;
        if (phase == P_GEN) {
            s = "판을 만들고 있어요";
            hint = null;
        } else if (mine) {
            s = why ? (dbl ? "여섯" : "세") + " 칸을 다 찍어요" : dbl ? "두 배예요, 여섯 칸을 찍고 5" : "세 칸을 찍고 5, 지우기는 0";
            hint = "* 두 배 (나 " + left[0] + "번, " + seat(1) + " " + left[1] + "번)";
            if (why) color = BAD;
            else color = Ui.TEXT;
        } else if (phase == P_THINK) {
            s = who(turn) + " 길을 고르고 있어요";
        } else if (phase == P_WALK) {
            s = who(turn) + (dbl ? " 두 배로 여섯 칸을 걸어요" : " 세 칸을 걸어요");
            color = Ui.TEXT;
        } else if (phase == P_BUMP) {
            s = turn == 0 && bot[0] < 0 ? "벽이에요, 모서리로 돌아가요" : who(turn) + " 벽에 부딪혔어요";
            color = turn == 0 ? BAD : Ui.TEXT;
        } else if (open) {
            s = winner < 0 ? "아무도 못 닿아서 비겼어요" : who(winner) + " 먼저 닿았어요";
            hint = "숨은 벽을 모두 열었어요";
            color = winner == 0 ? GOOD : Ui.TEXT;
        }
        if (rested && !open) hint = "시간이 다 돼서 한 차례 쉬었어요";
        if (hint != null) {
            g.setColor(Ui.SUB);
            g.drawString(hint, w / 2, bottom - 2 * lineH - 6, TC);
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "벽이 안 보이는 판을 걸어서", "맞은편 모서리에 먼저 닿아요", "나는 왼쪽 아래에서 떠나", "오른쪽 위 깃발로 가요", "상대는 오른쪽 아래에서 떠나", "왼쪽 위 깃발로 가요"},
            {"걷기", "차례마다 딱 세 칸을 걸어요", "위아래와 옆으로만 가요", "길을 다 찍어야 걸을 수 있어요", "가는 길에 깃발에 닿으면", "그 자리에서 이겨요"},
            {"숨은 벽", "칸 사이에 벽 32개가 숨어 있어요", "벽을 넘으려 하면 거기서 멈추고", "떠난 모서리로 돌아가요", "다음 차례는 모서리에서 걸어요", "부딪힌 벽은 잠깐 번쩍여요", "상대가 부딪힌 벽도 보여요"},
            {"두 배", "한 판에 두 번 쓸 수 있어요", "쓰면 그 차례에 딱 여섯 칸을 걸어요", "여섯 칸 안에 벽을 만나면", "똑같이 모서리로 돌아가요"},
            {"난이도", "쉬움에서는 부딪힌 벽이", "판에 그대로 남아요", "보통과 어려움에서는", "벽 자리를 외워야 해요", "상대도 가끔 벽을 잊어요", "어려움 상대는 잊지 않아요"},
            {"키와 시간", "2 4 6 8 로 길을 한 칸씩 찍어요", "0 은 한 칸 지우기예요", "* 는 두 배 켜고 끄기예요", "5 나 # 로 걸어요", "차례는 30초예요", "다 찍은 길은 시간이 되면 걷고", "덜 찍었으면 그 차례는 쉬어요"},
        };
    }

    /** A small board: the two corners each side leaves, the two flags, a way of three squares and the wall it would meet. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        int c = 12, x0 = cx - W * c / 2;
        g.setColor(Ui.LINE);
        g.fillRect(x0, y, W * c + 1, W * c + 1);
        for (int i = 0; i < N; i++) {
            g.setColor(i == START[0] ? Ui.ACCENT_BG : i == START[1] ? Ui.KIND_BG[1] : Ui.CARD);
            g.fillRect(x0 + i % W * c + 1, y + i / W * c + 1, c - 1, c - 1);
        }
        for (int s = 0; s < 2; s++) {
            int color = s == 0 ? Ui.ACCENT : Ui.FUR[0], fx = x0 + GOAL[s] % W * c, px = x0 + START[s] % W * c;
            g.setColor(color);
            g.fillTriangle(fx + 3, y + 2, fx + 10, y + 5, fx + 3, y + 8);
            g.fillArc(px + 2, y + 6 * c + 2, 9, 9, 0, 360);
        }
        g.setColor(Ui.ACCENT);
        for (int i = 1; i <= STEPS; i++) g.fillRect(x0 + 4, y + (6 - i) * c + 4, 5, 5);
        g.setColor(BAD);
        g.fillRect(x0 + 1, y + 3 * c - 1, c - 1, 3);
        return W * c + 2;
    }
}
