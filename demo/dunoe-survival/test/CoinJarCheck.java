/*
 * 동전 항아리 (G08): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class CoinJarCheck {
    static int bad;
    static final int P = CoinJar.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static CoinJar game(long seed, int me, int others) {
        CoinJar g = new CoinJar();
        g.start(seed, new int[] {me, others, others, others});
        return g;
    }

    /** Ticks through the pauses (the put shown, the jar opening, the rest between turns), until a seat has to decide. */
    static void on(CoinJar g) {
        while (!g.over && (g.phase == CoinJar.P_SHOW || g.phase == CoinJar.P_OPEN || g.phase == CoinJar.P_REST)) PlayCheck.turn(g);
    }

    /** A turn of four persons up to the number said: b and w go in, the next seat gets the jar and says {@code off} more than is true. */
    static void say(CoinJar g, int b, int w, int off) {
        on(g);
        g.put(b, w, (g.turn + 1) % P);
        on(g);
        g.answer(g.jar[g.ask] + off);
    }

    static String scores(CoinJar g) {
        return g.score[0] + " " + g.score[1] + " " + g.score[2] + " " + g.score[3];
    }

    static String series(int me, int others) {
        int first = 0, places = 0, turns = 0, capped = 0, jars = 0;
        for (int seed = 1; seed <= 100; seed++) {
            CoinJar g = game(seed, me, others);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            turns += g.turns;
            jars += g.jarNo;
            boolean goal = false;
            for (int s = 0; s < P; s++) goal |= g.score[s] >= CoinJar.GOAL;
            if (!goal) capped++;
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 셋 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10
            + "등, 한 판에 평균 " + turns / 100 + "." + turns % 100 / 10 + turns % 10 + "차례에 항아리 " + jars / 100 + "." + jars % 100 / 10 + jars % 10 + "개, 서른 차례를 채운 판 " + capped;
    }

    public static void main(String[] args) {
        // Four persons: the check puts, answers and doubts for every seat.
        CoinJar g = game(1, -1, -1);
        String asked = "";
        boolean kept = true;
        for (int i = 0; i < 6; i++) {
            on(g);
            int holder = (g.turn + 1) % P, jarNo = g.jarNo;
            g.put(1, 2, holder);
            on(g);
            asked += CoinJar.COLOR[g.ask].charAt(0);
            g.answer(g.jar[g.ask]);
            g.doubt(-1);
            on(g);
            kept &= g.turn == holder && g.jarNo == jarNo;
        }
        ok(asked.equals("검흰검흰검흰") && kept && scores(g).equals("0 0 0 0") && g.jar[0] == 7 && g.jar[1] == 13,
            "(1) 색 번갈아: 여섯 번 물은 색이 " + asked + ". 의심이 없으면 점수 그대로, 같은 항아리(검정 7, 흰색 13)로 답한 사람이 다음 차례");

        // (2) The three ways a doubt or a silence ends, each on a fresh game.
        g = game(2, -1, -1);
        say(g, 2, 1, 1);
        int holder = g.to, doubter = (holder + 1) % P;
        boolean self = !g.doubt(holder);
        g.doubt(doubter);
        on(g);
        ok(self && g.score[doubter] == 1 && g.score[holder] == -1 && g.turn == holder && g.jarNo == 2 && g.jar[0] == 1 && g.jar[1] == 1 && g.ask == 1,
            "(2) 말이 틀림: 의심한 자리가 1점 얻고 답한 자리가 1점 잃는다 (점수 " + scores(g) + "). 연 항아리는 버리고 잃은 자리가 새 항아리로 다음 차례. 다음에 물을 색은 흰색");
        g = game(2, -1, -1);
        say(g, 2, 1, 0);
        holder = g.to;
        doubter = (holder + 2) % P;
        g.doubt(doubter);
        on(g);
        ok(g.score[doubter] == -1 && g.score[holder] == 0 && g.turn == doubter && g.jarNo == 2, "(2) 말이 맞음: 의심한 자리만 1점 잃는다 (점수 " + scores(g) + "), 그 자리가 새 항아리로 다음 차례");
        g = game(2, -1, -1);
        on(g);
        g.put(5, 0, (g.turn + 2) % P);
        boolean six = !g.put(1, 0, 0);
        on(g);
        holder = g.to;
        g.answer(-1);
        on(g);
        ok(six && g.score[holder] == -1 && g.turn == holder && g.jarNo == 2 && g.jar[0] == 1,
            "(2) 시간 안에 답 못함: 답할 자리가 1점 잃는다 (점수 " + scores(g) + "), 항아리가 열리고 그 자리가 새 항아리로 다음 차례");
        g = game(2, -1, -1);
        on(g);
        ok(!g.put(0, 0, (g.turn + 1) % P) && !g.put(3, 3, (g.turn + 1) % P) && !g.put(1, 0, g.turn) && g.put(2, 3, (g.turn + 1) % P),
            "    동전은 1개에서 5개까지만, 나 말고 다른 자리에게만 건넨다");

        // (3) Two presses change nothing; with the third the seat that did not press names both counts.
        g = game(3, -1, -1);
        on(g);
        int quiet = (g.turn + 1) % P;
        for (int s = 0, n = 0; s < P && n < 2; s++) {
            if (s == quiet) continue;
            g.vote(s);
            n++;
        }
        say(g, 3, 2, 0);
        g.doubt(-1);
        on(g);
        boolean two = g.phase == CoinJar.P_PUT && g.jarNo == 1;
        for (int s = 0; s < P; s++) if (s != quiet) g.vote(s);
        say(g, 0, 4, 0);
        g.doubt(-1);
        on(g);
        int turn = g.turn;
        boolean three = g.phase == CoinJar.P_RESET && g.challenger == quiet;
        g.guess(4, 7); // 1 + 3 black, 1 + 2 + 4 white
        on(g);
        boolean plus = g.score[quiet] == 3 && g.jarNo == 2 && g.turn == turn && !g.reset[0] && !g.reset[1] && !g.reset[2] && !g.reset[3] && g.phase == CoinJar.P_PUT;
        for (int s = 0; s < P; s++) if (s != quiet) g.vote(s);
        say(g, 1, 1, 0);
        g.doubt(-1);
        on(g);
        g.guess(2, 3); // white is 2
        on(g);
        ok(two && three && plus && g.score[quiet] == 1 && g.jarNo == 3,
            "(3) 리셋 3명, 전체 맞히기: 둘이 누르면 그대로, 셋째가 누르면 다음 차례 시작에 안 누른 자리가 도전한다. 검정 4 흰색 7 을 맞혀 3점 얻고, 다음 항아리는 흰색을 틀려 2점 잃는다 (점수 "
                + g.score[quiet] + "), 표는 지워지고 차례는 그대로");

        // (4) A seat on 4 points wins a doubt: it ends there, no turn after it.
        g = game(4, -1, -1);
        say(g, 1, 1, 1);
        doubter = (g.to + 1) % P;
        g.score[doubter] = 4;
        g.doubt(doubter);
        int turns = g.turns;
        while (g.phase == CoinJar.P_OPEN) PlayCheck.turn(g);
        ok(g.over && g.score[doubter] == 5 && g.place(doubter) == 1 && g.turns == turns + 1 && !g.put(1, 0, (g.turn + 1) % P),
            "(4) 5점 즉시 종료: 4점인 자리가 의심에 이겨 5점이 되면 항아리를 연 그 차례로 끝난다 (다음 차례 없음)");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 셋 100판: 1등 98번, 평균 1.02등, 한 판에 평균 23.87차례에 항아리 9.85개, 서른 차례를 채운 판 36";
}
