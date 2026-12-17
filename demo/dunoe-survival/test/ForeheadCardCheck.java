/*
 * 이마 카드 (G25): the rules the plan lists, checked on the game itself, that a side's own card reaches neither
 * its bot nor its screen before the hand is open, and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class ForeheadCardCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code other}: a bot's level, or -1 for a seat the check plays by hand. */
    static ForeheadCard game(long seed, int me, int other) {
        ForeheadCard g = new ForeheadCard();
        g.start(seed, new int[] {me, other});
        return g;
    }

    /** A game of two seats played by hand, on its first hand with these cards and this seat leading. */
    static ForeheadCard hand(long seed, int lead, int mine, int theirs) {
        ForeheadCard g = game(seed, -1, -1);
        g.lead = g.mover = lead;
        g.card[0] = mine;
        g.card[1] = theirs;
        return g;
    }

    /** On until a seat played by hand has to act, or the game is over. */
    static void toTurn(ForeheadCard g) {
        while (!g.over && (g.busy || g.phase != BetDuel.P_BET)) PlayCheck.turn(g);
    }

    static String painted(ForeheadCard g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int kept = 0, moved = 0;

    static String series(int a, int b) {
        int win = 0, lose = 0, hands = 0, broke = 0, folds = 0, fines = 0;
        for (int seed = 1; seed <= 100; seed++) {
            ForeheadCard g = game(seed, a, b);
            int was = 0;
            while (!g.over) {
                PlayCheck.turn(g);
                moved++;
                if (g.chips[0] + g.chips[1] + g.pot == 60) kept++;
                if (g.phase == BetDuel.P_REST && g.hand != was) {
                    was = g.hand;
                    if (g.folded >= 0) folds++;
                    if (g.fine > 0) fines++;
                }
            }
            if (g.chips[0] > g.chips[1]) win++;
            else if (g.chips[0] < g.chips[1]) lose++;
            hands += g.hand;
            if (g.chips[0] == 0 || g.chips[1] == 0) broke++;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 " + hands / 100 + "." + hands % 100 / 10 + hands % 10
            + "번 겨루고, 칩이 바닥나 끝난 판 " + broke + ", 접은 것 " + folds + "번, 10 을 들고 접은 것 " + fines + "번";
    }

    public static void main(String[] args) {
        // ---- how a hand is bet ----
        ForeheadCard g = hand(1, 0, 3, 7);
        boolean start = g.chips[0] == 29 && g.chips[1] == 29 && g.pot == 2 && g.phase == BetDuel.P_BET && g.mover == 0;
        boolean noCall = !g.call(0), tooMuch = !g.raise(0, 30), notYours = !g.raise(1, 1);
        boolean bet = g.raise(0, 2) && g.chips[0] == 27 && g.pot == 4 && g.mover == 1;
        boolean more = g.raise(1, 3) && g.chips[1] == 24 && g.pot == 9 && g.bet[1] == 5 && g.mover == 0;
        boolean called = g.call(0) && g.chips[0] == 24 && g.pot == 12 && g.phase == BetDuel.P_OPEN;
        while (g.phase == BetDuel.P_OPEN) PlayCheck.turn(g);
        ok(start && noCall && tooMuch && notYours && bet && more && called && g.winner == 1 && g.chips[1] == 36 && g.chips[0] == 24 && g.pot == 0,
            "    걸기: 둘 다 1개를 내고, 먼저 거는 쪽은 맞추기가 없고(걸거나 접는다), 2개를 걸고 3개를 더 걸고 맞추면 카드가 열려 큰 수(3 대 7)가 판돈 12개를 가진다");
        g = hand(1, 0, 3, 7);
        g.chips[1] = 4; // the poorer side has 4 left: nobody may stake more than 4
        boolean capped = g.cap() == 4 && !g.raise(0, 5) && g.raise(0, 4) && !g.raise(1, 1) && g.call(1) && g.chips[1] == 0;
        ok(capped, "    더 걸 수 있는 한도는 둘 가운데 적은 쪽의 칩이다: 상대 칩이 4개면 5개는 못 걸고 4개까지 건다");

        // ---- (1) folding on a 10 ----
        g = hand(2, 0, 10, 4);
        g.fold(0);
        boolean ten = g.fine == 10 && g.chips[0] == 19 && g.chips[1] == 41 && g.winner == 1 && g.folded == 0;
        g = hand(2, 0, 9, 4);
        g.fold(0);
        boolean nine = g.fine == 0 && g.chips[0] == 29 && g.chips[1] == 31;
        g = hand(2, 1, 4, 10);
        g.chips[1] = 6;
        g.raise(1, 1);
        g.raise(0, 2);
        g.fold(1);
        ok(ten && nine && g.fine == 5 && g.chips[1] == 0 && g.chips[0] == 37, "(1) 10 을 들고 접으면 상대에게 칩 10개를 준다 (19개 대 41개). 9 를 들고 접으면 벌칙이 없고, 칩이 모자라면 가진 만큼(5개)만 준다");

        // ---- (2) the same number: the pot stays ----
        g = hand(3, 0, 6, 6);
        g.raise(0, 2);
        g.call(1);
        while (g.phase == BetDuel.P_OPEN) PlayCheck.turn(g);
        boolean stays = g.winner == -1 && g.pot == 6 && g.chips[0] == 27 && g.chips[1] == 27;
        while (g.phase == BetDuel.P_REST) PlayCheck.turn(g);
        boolean next = g.hand == 2 && g.pot == 8 && g.lead == 1 && g.chips[0] == 26;
        g.card[0] = 9;
        g.card[1] = 2;
        g.raise(1, 1);
        g.call(0);
        while (g.phase == BetDuel.P_OPEN) PlayCheck.turn(g);
        ok(stays && next && g.winner == 0 && g.took == 10 && g.chips[0] == 35 && g.chips[1] == 25, "(2) 같은 수(6 대 6)면 판돈 6개가 다음 판으로 넘어가고, 다음 판을 이긴 쪽이 그것까지 10개를 가진다 (먼저 거는 쪽은 판마다 바뀐다)");

        // ---- (4) twenty cards, then a new shuffle ----
        g = game(4, -1, -1);
        int[] count = new int[ForeheadCard.TOP + 1];
        boolean ten2 = true;
        for (int h = 1; h <= 10; h++) {
            count[g.card[0]]++;
            count[g.card[1]]++;
            g.raise(g.mover, 1);
            g.fold(g.mover); // the hand ends on a fold: the cards are shown all the same
            ten2 &= g.seen[g.card[0]] >= 1 && g.at == 2 * h;
            if (h < 10) while (g.hand == h) PlayCheck.turn(g);
        }
        boolean twice = true;
        int out = 0;
        for (int v = 1; v <= ForeheadCard.TOP; v++) {
            twice &= count[v] == 2 && g.seen[v] == 2;
            out += g.seen[v];
        }
        while (g.hand == 10 && !g.over) PlayCheck.turn(g);
        int fresh = 0;
        for (int v = 1; v <= ForeheadCard.TOP; v++) fresh += g.seen[v];
        ok(ten2 && twice && out == 20 && !g.over && g.hand == 11 && g.at == 2 && fresh == 0, "(4) 카드는 1 ~ 10 두 벌 스무 장이다: 열 판에 숫자마다 꼭 두 장씩 나오고, 열한째 판에 다시 섞는다 (나온 카드 기록도 비운다)");

        // ---- the end: no chips, or thirty hands ----
        g = hand(5, 0, 2, 9);
        g.chips[0] = 3;
        g.raise(0, 3);
        g.call(1);
        while (!g.over && g.hand == 1) PlayCheck.turn(g);
        boolean broke = g.over && g.chips[0] == 0 && g.hand == 1 && g.place(1) == 1 && g.place(0) == 2;
        g = game(5, -1, -1);
        while (!g.over) {
            g.card[0] = g.card[1] = 5; // every hand level, a chip each: nobody runs out
            if (g.phase == BetDuel.P_BET) {
                if (!g.call(g.mover)) g.raise(g.mover, 1);
            } else {
                PlayCheck.turn(g);
            }
        }
        ok(broke && g.hand == 30 && g.round().equals("30/30") && g.chips[0] + g.chips[1] + g.pot == 60 && g.place(0) == 1 && g.place(1) == 1,
            "    한쪽 칩이 0 이 되면 끝나고, 서른 판을 하면 칩이 많은 쪽이 이긴다 (서른 판 내내 같은 수면 비긴다. 머리의 판 수 " + g.round() + ")");

        // ---- out of time ----
        g = hand(6, 0, 2, 9);
        int t = 0;
        while (g.mover == 0 && g.phase == BetDuel.P_BET) {
            PlayCheck.turn(g);
            t++;
        }
        boolean least = t == BetDuel.TURN_T && g.bet[0] == 1 && g.mover == 1;
        g.raise(1, 2);
        t = 0;
        while (g.phase == BetDuel.P_BET) {
            PlayCheck.turn(g);
            t++;
        }
        ok(least && t == BetDuel.TURN_T && g.phase == BetDuel.P_OPEN && g.bet[0] == 3, "    시간 초과: " + BetDuel.TURN_T + "틱 뒤 먼저 거는 차례면 1개를 걸고, 받는 차례면 맞춘다");

        // ---- (5) a bot is not handed its own card ----
        int looked = 0, same = 0, hands = 0;
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) {
            for (int seed = 1; seed <= 60; seed++) {
                ForeheadCard a = game(seed, -1, lvl), b = game(seed, -1, lvl);
                b.card[1] = a.card[1] % ForeheadCard.TOP + 1; // another card on the bot's own brow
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
        ok(looked > 250 && same == looked, "(5) 봇의 판단에 제 카드가 없다: 봇의 카드만 다른 수로 바꾼 " + hands + "판에서 봇이 한 일(더 걸기와 그 수, 맞추기, 접기)이 " + looked + "번 모두 같다 (" + same + "번)");
        ForeheadCard e = hand(7, 0, 5, 8);
        int folds = e.judge(1, Game.EASY, 8, e.seen, 0), calls = e.judge(1, Game.EASY, 7, e.seen, 0);
        ok(folds == BetDuel.FOLD && calls == BetDuel.CALL, "    쉬움은 보이는 카드가 8 이상이면 접고 아니면 맞춘다");

        // ---- my own card is not on my screen before the hand is open ----
        ForeheadCard x = hand(8, 1, 2, 6), y = hand(8, 1, 9, 6);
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
        ok(kept == moved, "(3) 칩은 늘 60개다: 위 봇 판들의 " + moved + "틱 모두에서 두 사람의 칩과 판돈의 합이 60");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 82승 17패 1무, 한 판에 평균 26.65번 겨루고, 칩이 바닥나 끝난 판 33, 접은 것 1156번, 10 을 들고 접은 것 56번";
}
