/*
 * 수식 쌓기 (G15): the rules the plan lists, checked on the game itself, and 100 seeded
 * games of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 *
 * The search is checked against one written here that knows nothing of the game's: every
 * arrangement that lifts and turns reach, counted move by move (reach()).
 */
import java.util.ArrayList;
import java.util.HashSet;

public class FormulaTowerCheck {
    static int bad;
    static final int P = FormulaTower.P, T = FormulaTower.TARGETS;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static FormulaTower game(long seed, int a, int b, int c) {
        FormulaTower g = new FormulaTower();
        g.start(seed, new int[] {a, b, c});
        return g;
    }

    /** A tower from the bottom up; a block is its number, + 8 with the operator face showing. */
    static int code(int... blocks) {
        int c = 0;
        for (int i = 0; i < blocks.length; i++) c |= blocks[i] << 4 * i;
        return c;
    }

    // The blocks of the hand-made examples: plain face / other face.
    //   0: 2 / + 5    1: 9 / + 3    2: 7 / x 4    3: 1 / ÷ 2    4: 6 / - 6    5: 3 / x 2
    static final int[] PLAIN = {2, 9, 7, 1, 6, 3}, NUM = {5, 3, 4, 2, 6, 2};
    static final int[] OP = {FormulaTower.PLUS, FormulaTower.PLUS, FormulaTower.TIMES, FormulaTower.OVER, FormulaTower.MINUS, FormulaTower.TIMES};

    /** A game with those blocks standing as the three towers given, searched (the person against two 보통 bots). */
    static FormulaTower made(int[] t0, int[] t1, int[] t2) {
        FormulaTower g = game(1, -1, Game.NORMAL, Game.NORMAL);
        System.arraycopy(PLAIN, 0, g.plain, 0, 6);
        System.arraycopy(OP, 0, g.op, 0, 6);
        System.arraycopy(NUM, 0, g.num, 0, 6);
        int[][] t = {t0, t1, t2};
        for (int i = 0; i < 3; i++) {
            g.tw[i] = code(t[i]);
            g.ht[i] = t[i].length;
        }
        PlayCheck.turn(g); // the search runs from the towers as they stand now
        return g;
    }

    /** The example: 2 + 3 x 4 standing, 6 on a 3 that shows the wrong face, and ÷ 2 alone. */
    static FormulaTower example() {
        return made(new int[] {2 | 8, 1 | 8, 0}, new int[] {5, 4}, new int[] {3 | 8});
    }

    // ---- the search written again, the long way ----
    static int pack(int[] c, int[] h) {
        return c[0] | c[1] << 4 * h[0] | c[2] << 4 * (h[0] + h[1]) | h[0] << 24 | h[1] << 27;
    }

    /**
     * The fewest moves (lifts and turns alike, at most {@code deep}) to each (floors, number)
     * from the game's towers: [(floors - 2) * 100 + number], -1 = not within that many.
     */
    static int[] reach(FormulaTower g, int deep) {
        int[] best = new int[3 * T];
        java.util.Arrays.fill(best, -1);
        HashSet<Integer> seen = new HashSet<Integer>();
        ArrayList<Integer> layer = new ArrayList<Integer>();
        layer.add(pack(g.tw, g.ht));
        seen.add(layer.get(0));
        int[] c = new int[3], h = new int[3], c2 = new int[3], h2 = new int[3];
        for (int d = 0; d <= deep; d++) {
            ArrayList<Integer> next = new ArrayList<Integer>();
            for (int k : layer) {
                h[0] = k >> 24 & 7;
                h[1] = k >> 27 & 7;
                h[2] = 6 - h[0] - h[1];
                c[0] = k & (1 << 4 * h[0]) - 1;
                c[1] = k >> 4 * h[0] & (1 << 4 * h[1]) - 1;
                c[2] = k >> 4 * (h[0] + h[1]) & (1 << 4 * h[2]) - 1;
                for (int t = 0; t < 3; t++) {
                    if (h[t] < 2 || h[t] > 4 || FormulaTower.flips(c[t], h[t]) != 0) continue;
                    int v = g.value(c[t], h[t]), i = (h[t] - 2) * T + v;
                    if (v >= 1 && v < T && best[i] < 0) best[i] = d;
                }
                if (d == deep) continue;
                for (int m = 0; m < 42; m++) {
                    System.arraycopy(c, 0, c2, 0, 3);
                    System.arraycopy(h, 0, h2, 0, 3);
                    if (m < 6) { // turn over the m-th block, counted through the towers
                        int t = 0, i = m;
                        while (i >= h2[t]) i -= h2[t++];
                        c2[t] ^= 8 << 4 * i;
                    } else { // lift n from a onto b
                        int a = (m - 6) / 12, b = (a + 1 + (m - 6) / 6 % 2) % 3, n = (m - 6) % 6 + 1, rest = h2[a] - n;
                        if (rest < 0) continue;
                        c2[b] |= c2[a] >> 4 * rest << 4 * h2[b];
                        c2[a] &= (1 << 4 * rest) - 1;
                        h2[a] = rest;
                        h2[b] += n;
                    }
                    int k2 = pack(c2, h2);
                    if (seen.add(k2)) next.add(k2);
                }
            }
            layer = next;
        }
        return best;
    }

    /**
     * How many (floors, number) the game's search has wrong: a count it keeps must be the fewest
     * there is, and it must have found everything within its lifts (one move further it may
     * miss what takes that many lifts and no turn: such a number is simply never asked).
     */
    static int differ(FormulaTower g) {
        int[] best = reach(g, g.lifts + 1);
        int n = 0;
        for (int f = 2; f <= 4; f++) {
            for (int v = 1; v < T; v++) {
                int mine = g.shortest(f, v), b = best[(f - 2) * T + v];
                if (mine >= 0 ? mine != b : b >= 0 && b <= g.lifts) n++;
            }
        }
        return n;
    }

    // ---- playing ----
    /** Loop turns until the game is in that phase (or over). */
    static void until(FormulaTower g, int phase) {
        for (int i = 0; i < 100000 && !g.over && g.phase != phase; i++) PlayCheck.turn(g);
    }

    /** A new problem that takes at least {@code least} moves, with both bots silent unless told otherwise. */
    static FormulaTower problem(int least) {
        for (long seed = 1;; seed++) {
            FormulaTower g = game(seed, -1, Game.NORMAL, Game.NORMAL);
            until(g, FormulaTower.P_ASK);
            if (g.need < least) continue;
            g.bel[1] = g.bel[2] = 0;
            return g;
        }
    }

    static void type(FormulaTower g, int n) {
        PlayCheck.key(g, '0' + n, n == 5 ? Game.FIRE : 0);
        PlayCheck.key(g, '#', 0);
    }

    /** The person plays the way the search found, n moves of it. */
    static void solve(FormulaTower g, int n) {
        g.plan(n);
        int[] way = (int[]) g.route.clone();
        for (int i = 0; i < n; i++) g.move(way[i]);
    }

    /** The person turns one block over n times: with two or more moves needed that never stands. */
    static void fumble(FormulaTower g, int n) {
        int t = g.ht[0] > 0 ? 0 : 1;
        for (int i = 0; i < n; i++) g.move(128 | t | 1 << 2);
    }

    static int wrongTries;

    static String series(int me, int others) {
        int first = 0, points = 0, rounds = 0, cuts = 0, sevens = 0, tries = 0, wins = 0, min = 1 << 30, max = 0, ticks = 0;
        for (int seed = 1; seed <= 100; seed++) {
            FormulaTower g = game(seed, me, others, others);
            int t = 0;
            while (!g.over) {
                int before = g.phase;
                if (!g.busy) t++;
                PlayCheck.turn(g);
                if (before != FormulaTower.P_TRY || g.phase != FormulaTower.P_REST) continue;
                tries++;
                if (g.won) wins++;
                if (g.tryer != g.first) cuts++;
                if (g.won != (g.tryN >= g.need)) wrongTries++; // a bot's way works exactly when it called enough moves
            }
            if (g.place(0) == 1) first++;
            points += g.points[0];
            rounds += g.rounds;
            if (g.points[0] >= 7 || g.points[1] >= 7 || g.points[2] >= 7) sevens++;
            min = Math.min(min, t);
            max = Math.max(max, t);
            ticks += t;
        }
        lengths = "가장 짧은 판 " + min + "틱, 평균 " + ticks / 100 + "틱, 가장 긴 판 " + max + "틱";
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 둘 100판: 1등 " + first + "번, 평균 " + (points < 0 ? "빼기 " : "") + Math.abs(points) / 100 + "."
            + Math.abs(points) % 100 / 10 + Math.abs(points) % 10 + "점, 한 판에 평균 " + rounds / 100 + "." + rounds % 100 / 10 + "문제, 시도 " + tries + "번에 성공 " + wins
            + "번, 낮춰 부른 시도 " + cuts + "번, 7점으로 끝난 판 " + sevens;
    }

    static String lengths;

    public static void main(String[] args) {
        FormulaTower g = example();

        // (1) Reading a tower: times and divided-by first, exactly.
        ok(g.value(code(2 | 8, 1 | 8, 0), 3) == 14, "(1) 수식 평가, 곱하기 먼저: 2 + 3 x 4 = 14 (왼쪽부터 하면 20): " + g.value(code(2 | 8, 1 | 8, 0), 3));
        ok(g.value(code(3 | 8, 4 | 8, 1), 3) == 6, "(1) 수식 평가, 나누기 먼저: 9 빼기 6 ÷ 2 = 6: " + g.value(code(3 | 8, 4 | 8, 1), 3));
        ok(g.value(code(4 | 8, 2 | 8, 0 | 8, 3), 4) == 15, "(1) 수식 평가, 네 층: 1 + 5 x 4 빼기 6 = 15 (왼쪽부터 하면 18): " + g.value(code(4 | 8, 2 | 8, 0 | 8, 3), 4));
        ok(g.value(code(5 | 8, 3 | 8, 2), 3) == 7 && g.value(code(3 | 8, 2), 2) == FormulaTower.NONE,
            "(1) 나눗셈은 정확히: 7 ÷ 2 x 2 = 7, 7 ÷ 2 는 정수가 아니라 값이 없다");
        ok(g.value(code(4 | 8, 5), 2) == -3, "(1) 3 빼기 6 = 빼기 3 (화면에는 「" + FormulaTower.word(-3) + "」)");
        ok(FormulaTower.flips(code(2 | 8, 1 | 8, 0), 3) == 0 && FormulaTower.flips(code(2, 1 | 8, 0 | 8), 3) == 2 && FormulaTower.flips(code(5, 4), 2) == 1,
            "(1) 면: 맨 위는 숫자 면, 아래는 기호 면이어야 읽힌다 (어긋난 면 0, 2, 1개)");
        g.floors = 3;
        g.target = 14;
        boolean stands = g.standing();
        g.floors = 2;
        ok(stands && !g.standing(), "(1) 층수가 맞아야 선다: 3층 14 는 서 있고 2층 14 는 아니다");

        // (2) What a move is.
        int[] before = {g.tw[0], g.tw[1], g.tw[2]};
        boolean lifted = g.lift(0, 2, 2);
        ok(lifted && g.tw[0] == code(2 | 8) && g.ht[0] == 1 && g.tw[2] == code(3 | 8, 1 | 8, 0) && g.ht[2] == 3 && g.tw[1] == before[1],
            "(2) 이동: 위에서 두 개를 들면 같은 순서로 다른 탑 위에 놓인다");
        int[] kept = {g.tw[0], g.tw[1], g.tw[2], g.ht[0], g.ht[1], g.ht[2]};
        boolean refused = !g.lift(0, 0, 1) && !g.lift(0, 1, 0) && !g.lift(0, 1, 2) && !g.flip(1, 3) && !g.flip(1, 0);
        ok(refused && g.tw[0] == kept[0] && g.tw[1] == kept[1] && g.tw[2] == kept[2] && g.ht[0] == kept[3] && g.ht[1] == kept[4] && g.ht[2] == kept[5],
            "(2) 이동 거부: 같은 탑으로, 0개, 있는 것보다 많이, 없는 블록 뒤집기는 안 되고 탑이 그대로다");
        boolean turned = g.flip(1, 2) && g.tw[1] == code(5 | 8, 4);
        ok(turned && g.flip(1, 2) && g.tw[1] == before[1], "(2) 뒤집기: 위에서 둘째 블록 하나만 면이 바뀌고, 다시 뒤집으면 돌아온다");

        // (3) The fewest moves, on the example and against the long way.
        g = example();
        ok(g.shortest(3, 14) == 0, "(3) 최단 0수: 이미 서 있는 3층 14");
        ok(g.shortest(2, 12) == 1, "(3) 최단 1수, 뒤집기: 6 아래 블록을 뒤집으면 6 x 2 = 12: " + g.shortest(2, 12));
        ok(g.shortest(2, 3) == 1, "(3) 최단 1수, 옮기기: 6 을 ÷ 2 위에 놓으면 3: " + g.shortest(2, 3));
        ok(g.shortest(2, 36) == 2, "(3) 최단 2수, 옮기고 뒤집기: 2 를 치우고 9 블록을 뒤집으면 9 x 4 = 36: " + g.shortest(2, 36));
        ok(g.shortest(2, 24) == 2, "(3) 최단 2수, 두 번 옮기기: 위의 둘을 치우고 6 을 x 4 위에 놓으면 24: " + g.shortest(2, 24));
        ok(g.shortest(2, 99) == -1 && g.shortest(2, 9) == -1 && reach(g, 4)[9] == 4,
            "(3) 못 만드는 수 (2층 99) 와 네 번 들어야 하는 수 (2층 9) 는 없다고 답한다: 그런 수는 문제로 나오지 않는다");
        ok(differ(g) == 0, "(3) 예의 (층수, 목표) 297가지: 찾은 수는 전수 탐색의 최단과 같고 3수 안의 것은 빠짐없이 찾았다");
        ok(g.need >= 1 && g.shortest(g.floors, g.target) == g.need, "(3) 이미 선 탑은 문제로 내지 않는다: 낸 문제는 " + g.floors + "층 " + g.target + ", " + g.need + "수");

        // Every problem of real games: the count kept is the fewest there is, and the search stays inside its table.
        int problems = 0, wrong = 0, nodes = 0, slices = 0, none = 0;
        int[] spread = new int[6];
        for (int level = 0; level < 3; level++) {
            for (int seed = 1; seed <= 20; seed++) {
                FormulaTower p = game(seed * 31 + level, level, level, level);
                while (!p.over) {
                    boolean job = p.busy;
                    int calls = 0;
                    if (job) {
                        while (!PlayCheck.think(p)) calls++;
                        p.busy = false;
                    } else {
                        PlayCheck.tick(p);
                    }
                    if (!job || p.over) continue;
                    problems++;
                    slices = Math.max(slices, calls);
                    nodes = Math.max(nodes, p.nn);
                    spread[p.need]++;
                    if (p.need < 1 || p.need > p.lifts + 1 || p.need != reach(p, p.lifts + 1)[(p.floors - 2) * T + p.target]) wrong++;
                }
                if (p.rounds < FormulaTower.ROUNDS && p.idle < 3 && p.points[0] < 7 && p.points[1] < 7 && p.points[2] < 7) none++;
            }
        }
        ok(wrong == 0 && none == 0 && nodes < FormulaTower.MAXN, "(3) 낸 문제 " + problems + "개의 최단 수가 전수 탐색과 같다 (1~5수: " + spread[1] + " " + spread[2] + " " + spread[3]
            + " " + spread[4] + " " + spread[5] + "), 탐색은 많아야 배치 " + nodes + "개, think() " + slices + "번");

        // (4) Declaring: +1 / -1 for the first, +2 / -2 for one who called lower.
        g = problem(1);
        type(g, g.need);
        boolean opened = g.phase == FormulaTower.P_CUT && g.first == 0 && g.lowN == g.need;
        until(g, FormulaTower.P_TRY);
        solve(g, g.need);
        ok(opened && g.phase == FormulaTower.P_REST && g.won && g.points[0] == 1, "(4) 처음 부르고 해내면 +1: " + g.need + "수, 점수 " + g.points[0]);

        g = problem(2);
        type(g, g.need);
        until(g, FormulaTower.P_TRY);
        int t = g.ht[0] > 0 ? 0 : 1, was = g.tw[t];
        fumble(g, g.need);
        ok(!g.won && g.points[0] == -1 && g.tw[t] == (was ^ (g.need % 2) * 8 << 4 * (g.ht[t] - 1)), "(4) 처음 부르고 못 하면 빼기 1, 탑은 움직인 그대로 남는다: 점수 " + FormulaTower.word(g.points[0]));

        g = problem(1);
        g.bel[1] = g.need + 1;
        g.at[1] = g.elapsed + 1;
        PlayCheck.turn(g);
        boolean bot = g.phase == FormulaTower.P_CUT && g.first == 1 && g.lowN == g.need + 1;
        PlayCheck.key(g, '0' + g.need + 1, 0);
        boolean same = g.typed == 0 && g.low == 1; // not lower: refused
        type(g, g.need);
        boolean lower = g.low == 0 && g.lowN == g.need;
        until(g, FormulaTower.P_TRY);
        solve(g, g.need);
        ok(bot && same && lower && g.tryer == 0 && g.won && g.points[0] == 2 && g.points[1] == 0,
            "(4) 낮춰 부르고 해내면 +2, 처음 부른 쪽은 0: 점수 " + g.points[0] + " " + g.points[1] + " (같은 수로는 못 낮춘다)");

        g = problem(3);
        g.bel[1] = g.need;
        g.at[1] = g.elapsed + 1;
        PlayCheck.turn(g);
        type(g, g.need - 1);
        until(g, FormulaTower.P_TRY);
        fumble(g, g.need - 1);
        ok(g.tryer == 0 && !g.won && g.points[0] == -2 && g.points[1] == 0, "(4) 낮춰 부르고 못 하면 빼기 2: 점수 " + FormulaTower.word(g.points[0]) + " " + g.points[1]);

        g = problem(1);
        type(g, g.need + 1);
        until(g, FormulaTower.P_TRY);
        solve(g, g.need); // the tower stands, with a move still owed
        boolean early = g.phase == FormulaTower.P_TRY && g.standing();
        until(g, FormulaTower.P_REST);
        ok(early && !g.won && g.points[0] == -1, "(4) 딱 부른 수만큼: " + (g.need + 1) + "수를 부르고 " + g.need + "수에 세운 채 시간이 다 되면 못 한 것이다");

        g = problem(1);
        type(g, g.need + 1);
        until(g, FormulaTower.P_TRY);
        solve(g, g.need + 1); // the move to spare turns a block outside the tower
        ok(g.won && g.points[0] == 1, "(4) 남는 수는 탑 밖의 블록을 뒤집어 채운다: " + (g.need + 1) + "수로 성공");

        g = problem(2);
        g.bel[1] = g.need - 1;
        g.at[1] = g.elapsed + 1;
        until(g, FormulaTower.P_REST);
        boolean low = g.tryer == 1 && !g.won && g.points[1] == -1;
        g = problem(1);
        g.bel[2] = g.need;
        g.at[2] = g.elapsed + 1;
        until(g, FormulaTower.P_REST);
        ok(low && g.tryer == 2 && g.won && g.points[2] == 1, "(4) 봇도 같다: 한 수 모자라게 부르면 빼기 1, 맞게 부르면 +1");

        // How a game ends.
        g = problem(1);
        g.points[1] = 6;
        g.bel[1] = g.need;
        g.at[1] = g.elapsed + 1;
        until(g, FormulaTower.P_END);
        ok(g.over && g.points[1] == 7 && g.place(1) == 1 && g.place(0) == 2 && g.rounds == 1, "    7점이 되면 끝난다: 점수 " + g.points[0] + " " + g.points[1] + " " + g.points[2]);
        g = game(5, Game.EASY, Game.EASY, Game.EASY);
        while (!g.over) {
            if (g.phase == FormulaTower.P_ASK) g.bel[0] = g.bel[1] = g.bel[2] = 0;
            PlayCheck.turn(g);
        }
        ok(g.rounds == 3 && g.idle == 3, "    세 번 내리 아무도 부르지 않으면 끝난다: " + g.rounds + "문제");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + lengths);
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + lengths);
        System.out.println("     " + series(Game.EASY, Game.HARD));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + lengths);
        ok(wrongTries == 0, "    봇의 시도는 부른 수가 최단 수 이상이면 성공하고 모자라면 실패한다 (위 판 전부)");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 둘 100판: 1등 100번, 평균 6.78점, 한 판에 평균 8.3문제, 시도 839번에 성공 709번, 낮춰 부른 시도 138번, 7점으로 끝난 판 88";
}
