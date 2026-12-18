/*
 * 합 네모 찾기 (G04): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class SumRectsCheck {
    static int bad;
    static final int P = SumRects.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static SumRects game(long seed, int me, int others) {
        SumRects g = new SumRects();
        g.start(seed, new int[] {me, others, others, others});
        return g;
    }

    static void type(SumRects g, int answer) {
        PlayCheck.key(g, '#', 0);
        if (answer > 9) PlayCheck.key(g, '0' + answer / 10, 0);
        PlayCheck.key(g, '0' + answer % 10, 0);
        PlayCheck.key(g, 0, Game.SOFT);
    }

    static String series(int me, int others) {
        int first = 0, points = 0, nobody = 0, ticks = 0, problems = 0;
        for (int seed = 1; seed <= 100; seed++) {
            SumRects g = game(seed, me, others);
            while (!g.over) {
                int before = g.prob;
                boolean solving = g.phase == SumRects.P_SOLVE;
                PlayCheck.turn(g);
                if (solving) ticks++;
                if (solving && g.phase == SumRects.P_REST) {
                    problems++;
                    if (g.solver < 0) nobody++;
                }
            }
            if (g.place(0) == 1) first++;
            points += g.points[0];
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 셋 100판: 1등 " + first + "번, 평균 " + points / 100 + "." + points % 100 / 10 + points % 10
            + "문제, 문제마다 평균 " + ticks / problems / 10 + "초, 아무도 못 맞힌 문제 " + nobody + "/" + problems;
    }

    public static void main(String[] args) {
        // (1) Three boards counted by hand.
        // 1 2 / 3 4, target 3: [1 2] and [3].
        ok(SumRects.count(new int[] {1, 2, 3, 4}, 2, 3) == 2, "(1) 손 계산 예 1: 1 2 / 3 4 에서 합 3 은 2개 (1+2, 3)");
        // 1 2 / 3 4, target 10: the whole board only; target 4: [1 3] and [4].
        ok(SumRects.count(new int[] {1, 2, 3, 4}, 2, 10) == 1 && SumRects.count(new int[] {1, 2, 3, 4}, 2, 4) == 2 && SumRects.count(new int[] {1, 2, 3, 4}, 2, 8) == 0,
            "(1) 손 계산 예 2: 같은 판에서 합 10 은 1개 (전체), 합 4 는 2개 (1+3, 4), 합 8 은 0개");
        // 2 2 2 / 2 2 2 / 2 2 2, target 4: every 1x2 (6) and 2x1 (6).
        ok(SumRects.count(new int[] {2, 2, 2, 2, 2, 2, 2, 2, 2}, 3, 4) == 12, "(1) 손 계산 예 3: 2 로 찬 3x3 에서 합 4 는 12개 (가로 둘 6, 세로 둘 6)");
        // (4) 5 . / . 5, target 5: [5], [5 .], [5 / .] for each 5 = 6; the whole board is 10.
        ok(SumRects.count(new int[] {5, 0, 0, 5}, 2, 5) == 6 && SumRects.count(new int[] {5, 0, 0, 5}, 2, 10) == 1,
            "(4) 빈칸 0 처리: 5 . / . 5 에서 합 5 는 6개 (5 하나에 한 칸, 가로 둘, 세로 둘), 합 10 은 1개");
        ok(SumRects.count(SumRects.EXAMPLE, 3, SumRects.EXAMPLE_TARGET) == SumRects.EXAMPLE_ANSWER, "    도움말 그림의 답: " + SumRects.EXAMPLE_ANSWER + "개");

        // (2) Every generated board's answer is one that can be counted.
        boolean inRange = true, recount = true;
        int boards = 0, tries = 0, most = 0, zero = 0;
        int[] spread = new int[SumRects.MOST + 1];
        for (int level = 0; level < 3; level++) {
            for (int seed = 1; seed <= 40; seed++) {
                SumRects g = game(seed * 31 + level, level, level);
                int seen = -1;
                while (!g.over) {
                    PlayCheck.turn(g);
                    if (g.phase != SumRects.P_SOLVE || g.prob == seen) continue;
                    seen = g.prob;
                    boards++;
                    tries += g.tries;
                    most = Math.max(most, g.tries);
                    inRange &= g.answer >= 0 && g.answer <= SumRects.MOST && g.n == SumRects.SIZE[level];
                    recount &= g.answer == SumRects.count(g.cell, g.n, g.target);
                    spread[g.answer]++;
                }
            }
        }
        String dist = "";
        for (int i = 0; i <= SumRects.MOST; i++) dist += (i > 0 ? " " : "") + spread[i];
        ok(inRange && recount, "(2) 생성 판의 정답 범위 0~12: " + boards + "판 모두, 판 하나에 평균 " + tries * 10 / boards / 10 + "." + tries * 10 / boards % 10 + "번 (가장 많이 "
            + most + "번) 만에 나온다");
        System.out.println("     정답 0~12 의 분포: " + dist);

        // (3) A wrong answer locks answering for 20 seconds.
        SumRects g = game(9, -1, Game.EASY);
        while (g.phase != SumRects.P_SOLVE) PlayCheck.turn(g);
        for (int s = 1; s < P; s++) g.botAt[s] = 100000; // the bots stay out of this one
        type(g, g.answer == 0 ? 1 : 0);
        ok(g.lock == 200 && g.points[0] == 0, "(3) 오답이면 20초(200틱) 잠긴다: " + g.lock + "틱");
        for (int i = 0; i < 199; i++) PlayCheck.turn(g);
        type(g, g.answer);
        ok(g.points[0] == 0 && g.phase == SumRects.P_SOLVE && !g.typing, "(3) 잠긴 199틱째에는 답을 쓸 수 없다");
        PlayCheck.turn(g);
        type(g, g.answer);
        ok(g.points[0] == 1 && g.solver == 0 && g.phase == SumRects.P_REST, "(3) 20초(200틱) 뒤에는 정답이 받아들여진다");

        String line = series(Game.NORMAL, Game.NORMAL);
        ok(line.equals(series(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.HARD, Game.EASY));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "보통 하나와 보통 셋 100판: 1등 17번, 평균 1.20문제, 문제마다 평균 52초, 아무도 못 맞힌 문제 0/500";
}
