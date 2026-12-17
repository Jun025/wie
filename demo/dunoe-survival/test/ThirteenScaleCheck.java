/*
 * 열셋 저울 (G02): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class ThirteenScaleCheck {
    static int bad;
    static final int P = ThirteenScale.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static ThirteenScale game(long seed, int me, int others) {
        ThirteenScale g = new ThirteenScale();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** Ticks until someone has to decide, or the round is over. */
    static void toTurn(ThirteenScale g) {
        do PlayCheck.turn(g); while (g.busy || g.phase == ThirteenScale.P_REVEAL || g.phase == ThirteenScale.P_MOVE || g.phase == ThirteenScale.P_REST);
    }

    static String series(int me, int others) {
        int first = 0, places = 0, pen = 0, all = 0;
        for (int seed = 1; seed <= 100; seed++) {
            ThirteenScale g = game(seed, me, others);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            pen += g.penalty[0];
            for (int s = 0; s < P; s++) all += g.penalty[s];
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여섯 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10
            + places % 10 + "등, 벌점 평균 " + pen / 100 + "." + pen % 100 / 10 + pen % 10 + " (자리 평균 " + all / 700 + "." + all % 700 * 10 / 700 + ")";
    }

    public static void main(String[] args) {
        // Seven persons: the check hands in and places for every seat.
        ThirteenScale g = game(1, -1, -1);
        g.lead = 2;
        int[] card = {3, 6, 6, 0, 5, 6, 1}, chip = {0, 1, 2, 3, 0, 1, 2};
        for (int s = 0; s < P; s++) g.submit(s, card[s], chip[s]);
        ok(g.phase == ThirteenScale.P_REVEAL && g.cards[1] == 0x3F && g.chips[3][3] == 0, "    일곱이 다 내면 열고, 낸 카드와 칩은 손에서 빠진다");
        String order = "";
        for (int i = 0; i < P; i++) order += g.ord[i];
        ok(order.equals("3251406"), "(4) 무지개가 큰 수보다 먼저, 같은 수는 선(2번 자리)부터 시계 방향: 놓는 순서 " + order);

        // (3) Seats 3 and 2 pass, the rest place: 2 (the later pass) then goes before 3.
        toTurn(g);
        g.move(-1);
        toTurn(g);
        g.move(-1);
        for (int i = 0; i < 5; i++) {
            toTurn(g);
            ok(g.canPass, "    제 차례에는 넘길 수 있다 (자리 " + g.actor + ")");
            g.move(g.subChip[g.actor]);
        }
        toTurn(g); // seat 2's stone went on by itself (nothing to decide); seat 3's rainbow asks for a scale
        boolean forced = !g.canPass && g.actor == 3;
        g.move(-1); // refused: a passed stone must go on
        forced &= g.phase == ThirteenScale.P_TURN;
        g.move(1);
        ok(forced && g.log[5] == 2 && g.log[6] == 3 && g.putOn[3] == 1,
            "(3) 넘긴 돌은 모두 놓은 뒤 넘긴 역순: 3번, 2번 순으로 넘기면 2번, 3번 순으로 놓고 다시 못 넘긴다 (무지개 3번은 초록에)");

        // (1)(2) The boundary, on the next round's first stone.
        toTurn(g);
        ok(g.round == 1 && g.phase == ThirteenScale.P_PICK, "    일곱이 다 놓으면 다음 판");
        int[] c2 = {0, 1, 2, 3, 4, 5, 0};
        for (int s = 0; s < P; s++) g.submit(s, c2[s], s == 5 ? 0 : s == 6 ? 0 : 2);
        toTurn(g); // seat 5 first: card 5, red
        g.total[0] = 12 - 5;
        g.stones[0] = 4;
        g.move(0);
        ok(g.total[0] == 12 && g.stones[0] == 5 && g.penalty[5] == 0, "(1) 합 12 는 안 넘침: 7 에 5 를 올리면 12, 벌점 0");
        toTurn(g); // seat 4, card 4, blue
        g.move(2);
        toTurn(g);
        g.move(2);
        toTurn(g);
        g.move(2);
        toTurn(g);
        g.move(2); // seat 1, card 1
        toTurn(g); // seat 6: card 0, red: 12 + 0 stays
        boolean stays = g.actor == 6;
        g.move(0);
        stays &= g.total[0] == 12 && g.stones[0] == 6 && g.penalty[6] == 0;
        ok(stays, "(1) 12 + 0 은 안 넘침: 돌만 하나 늘어 " + g.stones[0] + "개, 벌점 0");
        toTurn(g); // seat 0: card 0 -> rigged to 1, red
        g.subCard[0] = 1;
        g.move(0);
        ok(g.penalty[0] == 6 && g.total[0] == 1 && g.stones[0] == 1, "(1) 12 + 1 은 넘침 (2) 벌점은 그 저울에 있던 돌 수: 벌점 " + g.penalty[0]
            + ", 저울에는 내 돌만 (합 " + g.total[0] + ", 돌 " + g.stones[0] + ")");
        toTurn(g);
        ok(g.lead == 0, "    마지막에 넘친 사람이 다음 선");

        // (5) Bots through round 7: new hands, the scales as they were.
        g = game(5, Game.NORMAL, Game.NORMAL);
        int[] before = new int[3];
        while (g.round < 7) {
            System.arraycopy(g.total, 0, before, 0, 3);
            PlayCheck.turn(g);
        }
        boolean fresh = true;
        for (int s = 0; s < P; s++) fresh &= g.cards[s] == 0x7F && g.chips[s][0] == 2 && g.chips[s][1] == 2 && g.chips[s][2] == 2 && g.chips[s][3] == 1;
        ok(fresh && before[0] == g.total[0] && before[1] == g.total[1] && before[2] == g.total[2] && before[0] + before[1] + before[2] > 0,
            "(5) 7라운드 뒤 손패 재지급, 저울 유지: 저울 " + g.total[0] + " " + g.total[1] + " " + g.total[2]);

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 여섯 100판: 1등 65번, 평균 1.50등, 벌점 평균 4.66 (자리 평균 12.7)";
}
