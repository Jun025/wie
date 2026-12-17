/*
 * 일곱 상자 (G01): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bot against bot whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class SevenBoxesCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static SevenBoxes game(long seed, int me, int other) {
        SevenBoxes g = new SevenBoxes();
        g.start(seed, new int[] {me, other});
        return g;
    }

    static void set(int[] to, int... v) {
        System.arraycopy(v, 0, to, 0, v.length);
    }

    /** 100 rounds, seat 0 at level a against seat 1 at level b: the line the build prints. */
    static String series(int a, int b) {
        int win = 0, lose = 0, sets = 0, most = 0;
        for (int seed = 1; seed <= 100; seed++) {
            SevenBoxes g = game(seed, a, b);
            while (!g.over) PlayCheck.turn(g);
            if (g.score[0] > g.score[1]) win++;
            else if (g.score[0] < g.score[1]) lose++;
            sets += g.set;
            most = Math.max(most, g.score[0] + g.score[1]);
        }
        if (most > 7) ok(false, "(4) 7라운드 뒤 두 점수의 합이 7 을 넘었다: " + most);
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 "
            + sets / 100 + "." + sets % 100 / 10 + sets % 10 + "세트";
    }

    public static void main(String[] args) {
        SevenBoxes g = game(1, -1, Game.EASY);
        set(g.val[0], 1, 2, 3, 4, 6, 7, 8);
        PlayCheck.key(g, 0, Game.FIRE);
        ok(!g.placed[0] && g.why == 2, "(1) 합 31 배치 거부: 1 2 3 4 6 7 8 은 확정되지 않고 「" + SevenBoxes.WHY[g.why] + "」");
        set(g.val[0], 1, 2, 3, 4, 5, 7, 8);
        PlayCheck.key(g, 0, Game.FIRE);
        ok(g.placed[0], "    합 30 배치는 확정: 1 2 3 4 5 7 8");

        g = game(1, -1, Game.EASY);
        set(g.val[0], 0, 1, 3, 2, 4, 5, 6);
        PlayCheck.key(g, 0, Game.FIRE);
        ok(!g.placed[0] && g.why == 1, "(2) 내림 배치 거부: 0 1 3 2 4 5 6 은 확정되지 않고 「" + SevenBoxes.WHY[g.why] + "」");
        ok(SevenBoxes.validate(new int[] {0, 2, 2, 2, 4, 5, 6}) == 3, "    같은 숫자 셋 거부: 0 2 2 2 4 5 6");

        // (3) Both sides hold the same number everywhere, so whatever goes out ties.
        g = game(3, -1, Game.EASY);
        PlayCheck.key(g, 0, Game.FIRE);
        while (g.busy) PlayCheck.turn(g); // the bot places (and, if it leads, puts a box out)
        ok(SevenBoxes.NW == 2123, "    규칙에 맞는 배치는 모두 " + SevenBoxes.NW + "가지");
        set(g.val[0], 5, 5, 5, 5, 5, 5, 5);
        set(g.val[1], 5, 5, 5, 5, 5, 5, 5);
        int lead = g.lead;
        while (g.turn == 0) {
            if (!g.busy && g.out[0] < 0 && g.phase == (lead == 0 ? SevenBoxes.P_LEAD : SevenBoxes.P_REPLY)) PlayCheck.key(g, 0, Game.FIRE);
            PlayCheck.turn(g);
        }
        ok(g.score[0] == 0 && g.score[1] == 0 && g.lead == lead && g.histWin[0] == -1,
            "(3) 같은 수 무득점, 선 유지: 5 대 5 뒤 점수 " + g.score[0] + " 대 " + g.score[1] + ", 선 " + (g.lead == lead ? "그대로" : "바뀜"));

        String line = series(Game.HARD, Game.EASY);
        ok(true, "(4) 7라운드 뒤 두 점수의 합이 7 이하: 아래 400판 모두");
        ok(line.equals(series(Game.HARD, Game.EASY)), "(5) 같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "(5) 봇 대 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 89승 11패 0무, 한 판에 평균 1.12세트";
}
