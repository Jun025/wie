/*
 * 한계 카드 (G06): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class LimitCardsCheck {
    static int bad;
    static final int P = LimitCards.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static LimitCards game(long seed, int me, int others) {
        LimitCards g = new LimitCards();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** Ticks through the pauses, until a seat has to decide or the pot is paid. */
    static void on(LimitCards g) {
        while (g.phase == LimitCards.P_DEAL || g.phase == LimitCards.P_WAIT || g.phase == LimitCards.P_OPEN) PlayCheck.turn(g);
    }

    static void hand(LimitCards g, int s, int[] c) {
        System.arraycopy(c, 0, g.cards[s], 0, c.length);
        g.n[s] = c.length;
    }

    /** Five persons, the limit and the hands given: everyone checks, stops, checks, and the hands open. */
    static LimitCards open(long seed, int limit, int[][] hands) {
        LimitCards g = game(seed, -1, -1);
        on(g);
        g.limit = limit;
        for (int s = 0; s < P; s++) hand(g, s, hands[s]);
        while (g.phase == LimitCards.P_BET) {
            g.bet(LimitCards.B_CHECK, 0);
            on(g);
        }
        while (g.phase == LimitCards.P_HIT) {
            g.hit(false);
            on(g);
        }
        while (g.phase == LimitCards.P_BET) {
            g.bet(LimitCards.B_CHECK, 0);
            on(g);
        }
        return g;
    }

    static String won(LimitCards g) {
        String s = "";
        for (int i = 0; i < P; i++) s += g.won[i];
        return s;
    }

    static int total(LimitCards g) {
        int t = g.pot;
        for (int s = 0; s < P; s++) t += g.chips[s];
        return t;
    }

    static boolean kept = true, antes = true;
    static int longest;

    static String series(int me, int others) {
        int first = 0, places = 0, rounds = 0;
        for (int seed = 1; seed <= 100; seed++) {
            LimitCards g = game(seed, me, others);
            int seen = 0;
            while (!g.over) {
                PlayCheck.turn(g);
                kept &= total(g) == P * LimitCards.CHIPS;
                for (int s = 0; s < P; s++) kept &= g.chips[s] >= 0;
                if (g.phase != LimitCards.P_DEAL || g.round == seen) continue;
                seen = g.round;
                for (int s = 0; s < P; s++) antes &= !g.in[s] || g.bet[s] == LimitCards.ante(g.round) || g.chips[s] == 0 && g.bet[s] < LimitCards.ante(g.round);
            }
            if (g.place(0) == 1) first++;
            places += g.place(0);
            rounds += g.round;
            longest = Math.max(longest, g.round);
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 넷 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10
            + "등, 한 판에 평균 " + rounds / 100 + "." + rounds % 100 / 10 + rounds % 10 + "라운드";
    }

    public static void main(String[] args) {
        int[] minus = {4, 5, -1};
        ok(LimitCards.sum(minus, 3) == 8 && LimitCards.value(8, 3, 9) > LimitCards.value(7, 3, 9) && LimitCards.value(10, 3, 9) < LimitCards.value(-3, 3, 9),
            "(1) 빼기 1 카드: 4, 5, 빼기 1 의 합은 8. 한계 9 에서 8 이 7 보다 세고, 넘은 10 은 합이 0 아래인 패보다도 약하다");
        // A hand over the limit comes back under it with the card that takes 1 away.
        LimitCards g = open(1, 9, new int[][] {{4, 5, 1, -1}, {2, 2, 4}, {7, 3, 1}, {1, 1, 1}, {6, 6, 1}});
        ok(won(g).equals("50000"), "(1) 4 5 1 로 10 이 된 패가 빼기 1 을 받아 9 가 되면 한계 9 에서 이긴다: 받은 칩 " + won(g));

        g = open(1, 9, new int[][] {{4, 5, -1}, {2, 2, 4}, {3, 3, -1, 3}, {7, 7, 1}, {1, 1, 1}});
        ok(won(g).equals("00500"), "(2) 동점 1단, 합이 같으면 카드 많은 쪽: 합 8 이 셋인데 넉 장인 2번 자리가 팟 5 를 다 가져간다 (받은 칩 " + won(g) + ")");
        g = open(1, 9, new int[][] {{4, 5, -1}, {2, 2, 4}, {1, 1, 1}, {7, 7, 1}, {1, 1, 2}});
        int near = (1 - g.lead + P) % P < (0 - g.lead + P) % P ? 1 : 0;
        ok(g.won[near] == 3 && g.won[1 - near] == 2 && g.won[2] + g.won[3] + g.won[4] == 0,
            "(2) 동점 2단, 장수도 같으면 나눔: 팟 5 를 둘이 2 씩, 남은 1 은 선(" + g.lead + "번 자리)에 가까운 " + near + "번 자리에 (받은 칩 " + won(g) + ")");
        g = open(1, 5, new int[][] {{4, 5, 1}, {2, 2, 4}, {3, 3, 3}, {7, 7, 1}, {6, 1, 2}});
        ok(won(g).equals("11111"), "(2) 전원 초과면 나눔: 다섯이 모두 한계 5 를 넘어 1 씩 (받은 칩 " + won(g) + ")");

        // (3) Stacks of 29, 54, 4, 29, 29 after the ante: the cap is the 4.
        g = game(2, -1, -1);
        g.chips[1] += 25;
        g.chips[2] -= 25;
        on(g);
        int first = g.actor;
        boolean cap = g.cap == 4 && !g.bet(LimitCards.B_RAISE, 5) && g.bet(LimitCards.B_RAISE, 4);
        on(g);
        boolean once = true;
        while (g.phase == LimitCards.P_BET) {
            once &= g.actor != first && !g.bet(LimitCards.B_RAISE, 5);
            g.bet(LimitCards.B_CHECK, 0);
            on(g);
        }
        boolean none = true;
        for (int s = 0; s < P; s++) none &= g.chips[s] >= 0;
        ok(cap && once && none && g.chips[2] == 0 && g.pot == 25 && g.phase == LimitCards.P_HIT,
            "(3) 베팅 상한 = 최소 칩: 칩이 29 54 4 29 29 일 때 상한은 " + g.cap + ". 5 는 못 걸고 4 는 걸린다. 모두 콜해도 0 아래로 가는 자리가 없고 팟은 25");
        while (g.phase == LimitCards.P_HIT) {
            g.hit(false);
            on(g);
        }
        ok(g.phase == LimitCards.P_PAY && g.opened, "    칩이 0 인 자리가 남아 있으면 상한이 0 이라 두 번째 베팅 없이 패를 연다");

        ok(LimitCards.ante(1) == 1 && LimitCards.ante(3) == 1 && LimitCards.ante(4) == 2 && LimitCards.ante(12) == 4 && LimitCards.ante(13) == 5 && LimitCards.ante(15) == 5,
            "(5) 참가비 증가 일정: 1~3판 1, 4판부터 2, 세 판마다 1 씩 올라 13~15판 5");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        ok(kept, "(4) 칩 총량 보존: 위 600판의 모든 틱에서 다섯 자리의 칩과 팟의 합이 150 이고 0 아래인 자리가 없다");
        ok(antes, "(5) 위 600판의 모든 라운드에서 남은 자리가 낸 참가비가 일정대로다 (모자라면 가진 것 전부). 가장 긴 판은 " + longest + "라운드");
        ok(longest == LimitCards.ROUNDS, "    열다섯 판에서 끝난다");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 넷 100판: 1등 71번, 평균 1.73등, 한 판에 평균 14.07라운드";
}
