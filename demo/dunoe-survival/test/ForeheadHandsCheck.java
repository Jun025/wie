/*
 * 이마 족보 (G26): the rules the plan lists, checked on the game itself, that a side's own card reaches neither
 * its bot nor its screen before the hand is open, and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class ForeheadHandsCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code other}: a bot's level, or -1 for a seat the check plays by hand. */
    static ForeheadHands game(long seed, int me, int other) {
        ForeheadHands g = new ForeheadHands();
        g.start(seed, new int[] {me, other});
        return g;
    }

    /** A game of two seats played by hand, on its first hand with these cards (the two open ones, mine, theirs) and this seat leading. */
    static ForeheadHands hand(long seed, int lead, int a, int b, int mine, int theirs) {
        ForeheadHands g = game(seed, -1, -1);
        g.lead = g.mover = lead;
        g.open[0] = a;
        g.open[1] = b;
        g.card[0] = mine;
        g.card[1] = theirs;
        return g;
    }

    /** The hand is bet level (one chip more each) and opened. */
    static void show(ForeheadHands g) {
        g.raise(g.mover, 1);
        g.call(g.mover);
        while (g.phase == BetDuel.P_OPEN) PlayCheck.turn(g);
    }

    static String painted(ForeheadHands g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int kept = 0, moved = 0, dealt = 0, legal = 0;

    static String series(int a, int b) {
        int win = 0, lose = 0, hands = 0, broke = 0, folds = 0, fines = 0;
        int[] kinds = new int[4];
        for (int seed = 1; seed <= 100; seed++) {
            ForeheadHands g = game(seed, a, b);
            int was = 0;
            while (!g.over) {
                PlayCheck.turn(g);
                moved++;
                if (g.chips[0] + g.chips[1] + g.pot == 40) kept++;
                if (g.phase == BetDuel.P_REST && g.hand != was) {
                    was = g.hand;
                    if (g.folded >= 0) folds++;
                    if (g.fine > 0) fines++;
                    kinds[ForeheadHands.kind(g.open[0], g.open[1], g.card[0])]++;
                    dealt++;
                    int[] n = new int[ForeheadHands.TOP + 1];
                    for (int i = 0; i < ForeheadHands.DECK; i++) n[g.deck[i]]++;
                    boolean four = true;
                    for (int v = 1; v <= ForeheadHands.TOP; v++) four &= n[v] == 4;
                    if (four) legal++;
                }
            }
            if (g.chips[0] > g.chips[1]) win++;
            else if (g.chips[0] < g.chips[1]) lose++;
            hands += g.hand;
            if (g.chips[0] == 0 || g.chips[1] == 0) broke++;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 " + hands / 100 + "." + hands % 100 / 10 + hands % 10
            + "번 겨루고, 칩이 바닥나 끝난 판 " + broke + ", 접은 것 " + folds + "번, 벌칙 " + fines + "번, 내 족보는 없음 " + kinds[0] + " 둘 같음 " + kinds[1] + " 이어짐 " + kinds[2] + " 셋 같음 " + kinds[3];
    }

    public static void main(String[] args) {
        // ---- (1) the hands ----
        int[][] runs = {{9, 10, 1}, {10, 1, 2}, {1, 2, 3}, {8, 9, 10}, {4, 2, 3}, {1, 9, 10}, {2, 10, 1}};
        boolean run = true;
        for (int i = 0; i < runs.length; i++) run &= ForeheadHands.kind(runs[i][0], runs[i][1], runs[i][2]) == ForeheadHands.RUN;
        boolean not = ForeheadHands.kind(8, 9, 1) == ForeheadHands.NONE && ForeheadHands.kind(1, 2, 4) == ForeheadHands.NONE && ForeheadHands.kind(10, 2, 3) == ForeheadHands.NONE;
        ok(run && not, "(1) 이어짐: 9 10 1, 10 1 2, 1 2 3, 8 9 10 은 순서와 상관없이 이어짐이다 (10 과 1 은 이어진다). 8 9 1, 1 2 4, 10 2 3 은 아니다");
        boolean pair = ForeheadHands.kind(5, 5, 7) == ForeheadHands.NONE && ForeheadHands.kind(5, 7, 7) == ForeheadHands.PAIR && ForeheadHands.kind(7, 5, 7) == ForeheadHands.PAIR
            && ForeheadHands.kind(5, 5, 5) == ForeheadHands.TRIPLE && ForeheadHands.kind(5, 5, 6) == ForeheadHands.NONE;
        ok(pair, "    깔린 두 장끼리만 같으면(5 5 에 내 7) 둘 같음이 아니다. 내 카드가 깔린 한 장과 같아야 둘 같음이고(5 7 에 내 7), 셋이 같으면 셋 같음이다");
        boolean order = ForeheadHands.strength(4, 4, 4) > ForeheadHands.strength(9, 10, 1) && ForeheadHands.strength(9, 10, 1) > ForeheadHands.strength(3, 10, 10)
            && ForeheadHands.strength(3, 10, 3) > ForeheadHands.strength(4, 9, 10) && ForeheadHands.strength(1, 2, 3) > ForeheadHands.strength(10, 10, 9);
        ok(order, "    족보의 순서: 셋 같음(4 4 4) > 이어짐(9 10 1) > 둘 같음(3 10 에 10) > 없음, 둘 같음은 3 이어도 없음의 10 보다 높다");

        // ---- (3) the same kind: the bigger own card; all the same: the pot stays ----
        ForeheadHands g = hand(1, 0, 2, 6, 7, 5);
        show(g);
        boolean high = g.winner == 0 && g.chips[0] == 22;
        g = hand(1, 0, 3, 8, 3, 8);
        show(g);
        boolean pairs = g.winner == 1;
        g = hand(1, 0, 5, 6, 4, 7);
        show(g);
        boolean runs2 = g.winner == 1;
        g = hand(1, 0, 3, 8, 3, 9);
        show(g);
        boolean beats = g.winner == 0;
        g = hand(1, 0, 2, 9, 6, 6);
        show(g);
        ok(high && pairs && runs2 && beats && g.winner == -1 && g.pot == 4 && g.chips[0] == 18 && g.chips[1] == 18,
            "(3) 족보가 같으면 내 카드가 큰 쪽이 이긴다: 없음끼리 7 대 5, 둘 같음끼리 3 대 8, 이어짐끼리 4 대 7. 둘 같음(3)은 없음(9)을 이긴다. 족보도 카드도 같으면 판돈 4개가 넘어간다");

        // ---- (2) folding on 이어짐 or 셋 같음 ----
        g = hand(2, 0, 9, 10, 1, 4);
        g.fold(0);
        boolean runFine = g.fine == 10 && g.chips[0] == 9 && g.chips[1] == 31;
        g = hand(2, 0, 6, 6, 6, 4);
        g.fold(0);
        boolean tripleFine = g.fine == 10;
        g = hand(2, 0, 6, 3, 6, 4);
        g.fold(0);
        boolean pairFree = g.fine == 0 && g.chips[0] == 19 && g.chips[1] == 21;
        g = hand(2, 1, 2, 5, 9, 9);
        g.fold(1);
        ok(runFine && tripleFine && pairFree && g.fine == 0, "(2) 이어짐이나 셋 같음을 들고 접으면 상대에게 칩 10개를 준다 (9개 대 31개). 둘 같음이나 없음을 들고 접으면 벌칙이 없다");

        // ---- a bot is not handed its own card ----
        int looked = 0, same = 0, hands = 0;
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) {
            for (int seed = 1; seed <= 60; seed++) {
                ForeheadHands a = game(seed, -1, lvl), b = game(seed, -1, lvl);
                b.card[1] = a.card[1] % ForeheadHands.TOP + 1; // another card on the bot's own brow
                Random keys = new Random(seed * 13 + lvl);
                hands++;
                while (a.hand == 1 && b.hand == 1 && a.phase != BetDuel.P_REST && b.phase != BetDuel.P_REST) {
                    while (a.busy) PlayCheck.turn(a);
                    while (b.busy) PlayCheck.turn(b);
                    looked++;
                    if (a.said == b.said && a.saidN == b.saidN && a.saidBy == b.saidBy && a.bet[1] == b.bet[1] && a.phase == b.phase && a.mover == b.mover) same++;
                    if (a.phase != BetDuel.P_BET || b.phase != BetDuel.P_BET) break;
                    int k = keys.nextInt(6), n = 1 + keys.nextInt(4); // the person: the same in both
                    if (k < 3 && a.raise(0, n)) b.raise(0, n);
                    else if (a.call(0)) b.call(0);
                    else if (a.raise(0, 1)) b.raise(0, 1);
                    else {
                        a.fold(0);
                        b.fold(0);
                    }
                }
            }
        }
        ok(looked > 250 && same == looked, "    봇의 판단에 제 카드가 없다: 봇의 카드만 다른 수로 바꾼 " + hands + "판에서 봇이 한 일(더 걸기와 그 수, 맞추기, 접기)이 " + looked + "번 모두 같다 (" + same + "번)");
        ForeheadHands e = hand(7, 0, 2, 6, 5, 8);
        ok(e.judge(1, Game.EASY, 2, 6, 8, 0) == BetDuel.FOLD && e.judge(1, Game.EASY, 2, 6, 6, 0) == BetDuel.FOLD && e.judge(1, Game.EASY, 2, 6, 7, 0) == BetDuel.CALL,
            "    쉬움은 보이는 패가 둘 같음 이상이거나 카드가 8 이상이면 접고 아니면 맞춘다");

        // ---- my own card is not on my screen before the hand is open ----
        ForeheadHands x = hand(8, 1, 3, 7, 2, 6), y = hand(8, 1, 3, 7, 9, 6);
        int shots = 0, alike = 0;
        for (int step = 0; step < 4; step++) {
            shots++;
            if (painted(x).equals(painted(y))) alike++;
            if (step == 0) {
                x.raise(1, 2);
                y.raise(1, 2);
            } else if (step == 1) {
                x.raise(0, 1);
                y.raise(0, 1);
            } else if (step == 2) {
                x.call(1);
                y.call(1);
            }
        }
        while (x.phase == BetDuel.P_OPEN) {
            PlayCheck.turn(x);
            PlayCheck.turn(y);
        }
        ok(alike == shots && !painted(x).equals(painted(y)) && x.winner == 1 && y.winner == 0, "    내 카드는 열리기 전에 내 화면에 없다: 내 카드가 2 인 판과 9 인 판의 화면이 걸기 내내 " + shots + "번 모두 글자와 칠까지 같고, 열리면 달라진다");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        ok(kept == moved, "(4) 칩은 늘 40개다: 위 봇 판들의 " + moved + "틱 모두에서 두 사람의 칩과 판돈의 합이 40");
        ok(dealt > 5000 && legal == dealt, "    카드는 1 ~ 10 네 벌 마흔 장이다: 위 " + dealt + "번의 판을 섞은 뒤에도 숫자마다 꼭 넉 장이다");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 78승 21패 1무, 한 판에 평균 24.46번 겨루고, 칩이 바닥나 끝난 판 43, 접은 것 1311번, 벌칙 74번, 내 족보는 없음 1910 둘 같음 389 이어짐 141 셋 같음 6";
}
