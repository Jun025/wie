/*
 * 앞뒤 카드 (G27): the rules the plan lists, checked on the game itself, that the other side's back and chosen
 * face reach neither a bot nor the screen before the hand is open, and 100 seeded rounds of bots whose outcome
 * is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class TwoFaceCardsCheck {
    static int bad;
    static final int FRONT = 0, BACK = 1, BOTH = BetDuel.BOTH;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code other}: a bot's level, or -1 for a seat the check plays by hand. */
    static TwoFaceCards game(long seed, int me, int other) {
        TwoFaceCards g = new TwoFaceCards();
        g.start(seed, new int[] {me, other});
        return g;
    }

    /** A game of two seats played by hand, on its first hand with these cards (front and back, mine then theirs) and this seat leading. */
    static TwoFaceCards hand(long seed, int lead, int myFront, int myBack, int theirFront, int theirBack) {
        TwoFaceCards g = game(seed, -1, -1);
        g.lead = g.mover = lead;
        g.front[0] = myFront;
        g.back[0] = myBack;
        g.front[1] = theirFront;
        g.back[1] = theirBack;
        return g;
    }

    /** Seat 0 leads with pick a and one unit, seat 1 picks b and matches, and the cards are opened. */
    static TwoFaceCards shown(int myFront, int myBack, int a, int theirFront, int theirBack, int b) {
        TwoFaceCards g = hand(1, 0, myFront, myBack, theirFront, theirBack);
        g.pick(0, a);
        g.raise(0, 1);
        g.pick(1, b);
        g.call(1);
        while (g.phase == BetDuel.P_OPEN) PlayCheck.turn(g);
        return g;
    }

    static String painted(TwoFaceCards g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int kept = 0, moved = 0;

    static String series(int a, int b) {
        int win = 0, lose = 0, hands = 0, broke = 0, folds = 0, boths = 0, bothWon = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TwoFaceCards g = game(seed, a, b);
            int was = 0;
            while (!g.over) {
                PlayCheck.turn(g);
                moved++;
                if (g.chips[0] + g.chips[1] + g.pot == 60) kept++;
                if (g.phase == BetDuel.P_REST && g.hand != was) {
                    was = g.hand;
                    if (g.folded >= 0) folds++;
                    for (int d = 0; d < 2; d++) {
                        if (g.pick[d] != BOTH) continue;
                        boths++;
                        if (g.winner == d) bothWon++;
                    }
                }
            }
            if (g.chips[0] > g.chips[1]) win++;
            else if (g.chips[0] < g.chips[1]) lose++;
            hands += g.hand;
            if (g.chips[0] == 0 || g.chips[1] == 0) broke++;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 " + hands / 100 + "." + hands % 100 / 10 + hands % 10
            + "번 겨루고, 칩이 바닥나 끝난 판 " + broke + ", 접은 것 " + folds + "번, 양쪽 걸기 " + boths + "번 가운데 이긴 것 " + bothWon + "번";
    }

    public static void main(String[] args) {
        // ---- (1) the fifty cards ----
        boolean[] seen = new boolean[11 * 16];
        boolean cards = true;
        int oddFront = 0;
        for (int i = 0; i < TwoFaceCards.CARDS; i++) {
            int c = TwoFaceCards.card(i), f = c >> 4, b = c & 15;
            cards &= !seen[c] && f >= 1 && f <= 10 && b >= 1 && b <= 10 && f % 2 != b % 2;
            seen[c] = true;
            if (f % 2 == 1) oddFront++;
        }
        TwoFaceCards g = game(1, -1, -1);
        boolean[] dealt = new boolean[11 * 16];
        boolean once = true;
        for (int h = 1; h <= 25; h++) {
            for (int d = 0; d < 2; d++) {
                int c = g.front[d] * 16 + g.back[d];
                once &= seen[c] && !dealt[c];
                dealt[c] = true;
            }
            g.pick(g.mover, FRONT);
            g.raise(g.mover, 1);
            g.pick(g.mover, FRONT);
            g.fold(g.mover);
            while (g.hand == h && !g.over) PlayCheck.turn(g);
        }
        ok(cards && oddFront == 25 && once && g.hand == 26 && g.at == 2, "(1) 카드 50장은 서로 다르고 앞뒤가 홀수와 짝수다 (홀수 다섯 x 짝수 다섯 x 앞뒤 두 가지, 수는 1 ~ 10). 스물다섯 판에 50장이 한 번씩 나오고 그다음 판에 다시 섞는다");

        // ---- the faces chosen are compared ----
        g = shown(3, 8, BACK, 9, 4, FRONT);
        boolean single = g.winner == 1 && g.chips[1] == 32 && g.fine == 0;
        g = shown(3, 8, BACK, 5, 8, BACK);
        boolean level = g.winner == -1 && g.pot == 4;
        g = shown(3, 8, FRONT, 5, 2, BACK);
        ok(single && level && g.winner == 0, "    고른 면끼리 견준다: 뒷면 8 대 앞면 9 는 9 가 이기고, 8 대 8 은 판돈이 넘어가고, 앞면 3 대 뒷면 2 는 3 이 이긴다 (안 고른 면은 세지 않는다)");

        // ---- (4) a face once chosen stays ----
        g = hand(2, 0, 3, 8, 9, 4);
        boolean picked = g.pick(0, FRONT), again = g.pick(0, BACK), both = g.pick(0, BOTH), early = g.pick(1, BACK);
        g.raise(0, 1);
        boolean theirs = g.pick(1, BACK), theirsAgain = g.pick(1, FRONT);
        ok(picked && !again && !both && !early && theirs && !theirsAgain && g.pick[0] == FRONT && g.pick[1] == BACK, "(4) 면은 정한 뒤 못 바꾼다: 앞면을 정한 뒤 뒷면도 양쪽 걸기도 거절된다 (제 차례가 아닌 쪽의 정하기도 거절)");

        // ---- (2) (3) staking on both ----
        g = hand(3, 0, 7, 10, 6, 3);
        g.pick(0, BOTH);
        boolean twice = g.weight[0] == 2 && g.raise(0, 2) && g.chips[0] == 25 && g.pot == 6 && g.paid[0] == 5;
        g.pick(1, FRONT);
        g.call(1);
        while (g.phase == BetDuel.P_OPEN) PlayCheck.turn(g);
        boolean won = g.winner == 0 && g.took == 8 && g.fine == 10 && g.chips[0] == 43 && g.chips[1] == 17;
        g = shown(7, 10, BOTH, 6, 7, BACK);
        boolean same = g.winner == 1 && g.fine == 0 && g.chips[0] == 27 && g.chips[1] == 33;
        g = shown(7, 10, BOTH, 6, 9, BACK);
        boolean smaller = g.winner == 1 && g.fine == 0;
        ok(twice && won, "(3) 양쪽 걸기는 칩이 두 배로 들고(2개를 걸면 4개), 두 면(7 과 10)이 상대가 고른 면(6)보다 다 크면 판돈에 더해 칩 10개를 받는다 (43개 대 17개)");
        ok(same && smaller, "(2) 양쪽 걸기는 한 면이라도 같거나(7 대 7) 작으면(7 대 9) 진다. 더 무는 것은 없다 (판돈만 넘어가 27개 대 33개)");
        g = hand(3, 0, 7, 10, 6, 3);
        g.pick(0, BOTH);
        g.raise(0, 1);
        g.pick(1, FRONT);
        g.fold(1);
        boolean foldPays = g.fine == 10 && g.chips[0] == 27 + 4 + 10 && g.chips[1] == 19;
        g = hand(3, 0, 7, 10, 6, 3);
        g.pick(0, FRONT);
        g.raise(0, 1);
        g.pick(1, FRONT);
        g.fold(1);
        boolean plain = g.fine == 0 && g.chips[1] == 29;
        g = hand(3, 0, 7, 10, 6, 3);
        g.pick(0, FRONT);
        g.raise(0, 5);
        g.chips[1] = 9; // five units at double is ten chips
        boolean poor = !g.pick(1, BOTH) && g.pick[1] < 0;
        g.chips[1] = 10;
        ok(foldPays && plain && poor && g.pick(1, BOTH) && g.call(1) && g.chips[1] == 0,
            "    양쪽 걸기에 상대가 접어도 칩 10개를 받는다 (41개 대 19개. 한 면에 걸었을 때는 접어도 벌칙이 없다). 양쪽에 걸 칩이 모자라면 양쪽 걸기는 거절된다");

        // ---- out of time ----
        g = hand(4, 0, 3, 8, 9, 4);
        int t = 0;
        while (g.phase == BetDuel.P_PICK) {
            PlayCheck.turn(g);
            t++;
        }
        ok(t == BetDuel.PICK_T && g.pick[0] == FRONT && g.phase == BetDuel.P_BET, "    시간 초과: 면 고르기는 " + BetDuel.PICK_T + "틱 뒤 앞면이 된다");

        // ---- a bot is not handed the other's back or the face it chose ----
        int looked = 0, alike = 0, hands = 0;
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) {
            for (int seed = 1; seed <= 60; seed++) {
                TwoFaceCards a = game(seed, -1, lvl), b = game(seed, -1, lvl);
                b.back[0] = (a.back[0] + 1) % 10 + 1; // another back on the person's card, odd or even as before
                Random keys = new Random(seed * 13 + lvl);
                hands++;
                while (a.hand == 1 && b.hand == 1 && a.phase != BetDuel.P_REST && b.phase != BetDuel.P_REST) {
                    while (a.busy) PlayCheck.turn(a);
                    while (b.busy) PlayCheck.turn(b);
                    looked++;
                    if (a.said == b.said && a.saidN == b.saidN && a.saidBy == b.saidBy && a.bet[1] == b.bet[1] && a.pick[1] == b.pick[1] && a.phase == b.phase && a.mover == b.mover) alike++;
                    if (a.phase == BetDuel.P_PICK && b.phase == BetDuel.P_PICK) { // the person: one face in a, the other in b
                        a.pick(0, FRONT);
                        b.pick(0, BACK);
                        continue;
                    }
                    if (a.phase != BetDuel.P_BET || b.phase != BetDuel.P_BET) break;
                    int k = keys.nextInt(6), n = 1 + keys.nextInt(4); // the person's bets: the same in both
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
        ok(looked > 300 && alike == looked, "    봇의 판단에 상대 뒷면과 상대가 고른 면이 없다: 내 뒷면을 다른 수로 바꾸고 내가 고른 면도 달리한 " + hands + "판에서 봇이 한 일(면, 더 걸기와 그 수, 맞추기, 접기)이 "
            + looked + "번 모두 같다 (" + alike + "번)");
        TwoFaceCards e = hand(5, 0, 3, 8, 9, 4);
        ok(e.choose(1, Game.NORMAL, 9, 4, 3, 0) == FRONT && e.choose(1, Game.NORMAL, 3, 8, 9, 0) == BACK && e.choose(1, Game.HARD, 9, 10, 3, 0) == BOTH && e.choose(1, Game.HARD, 9, 8, 3, 0) == FRONT
            && TwoFaceCards.bothWins(9, 10, 3) == 4 && TwoFaceCards.bothWins(9, 8, 3) == 3,
            "    보통은 큰 면을 고르고, 어려움은 숨은 뒷면 다섯 가운데 넷에서 두 면이 다 이기면 양쪽에 건다 (9 와 10 으로 앞면 3 을 보면 넷, 9 와 8 이면 셋이라 큰 면만)");

        // ---- the other's back is not on my screen before the hand is open ----
        TwoFaceCards x = hand(6, 1, 5, 2, 7, 4), y = hand(6, 1, 5, 2, 7, 10);
        int shots = 0, sameShots = 0;
        for (int step = 0; step < 6; step++) {
            shots++;
            if (painted(x).equals(painted(y))) sameShots++;
            if (step == 0) {
                x.pick(1, FRONT);
                y.pick(1, BACK);
            } else if (step == 1) {
                x.raise(1, 2);
                y.raise(1, 2);
            } else if (step == 2) {
                x.pick(0, FRONT);
                y.pick(0, FRONT);
            } else if (step == 3) {
                x.raise(0, 1);
                y.raise(0, 1);
            } else if (step == 4) {
                x.call(1);
                y.call(1);
            }
        }
        while (x.phase == BetDuel.P_OPEN) {
            PlayCheck.turn(x);
            PlayCheck.turn(y);
        }
        ok(sameShots == shots && !painted(x).equals(painted(y)) && x.winner == 1 && y.winner == 1, "    상대 뒷면과 상대가 고른 면은 열리기 전에 내 화면에 없다: 상대 뒷면이 4 인 판(앞면을 고름)과 10 인 판(뒷면을 고름)의 화면이 걸기 내내 "
            + shots + "번 모두 글자와 칠까지 같고, 열리면 달라진다");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        ok(kept == moved, "    칩은 늘 60개다: 위 봇 판들의 " + moved + "틱 모두에서 두 사람의 칩과 판돈의 합이 60");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 99승 1패 0무, 한 판에 평균 25.95번 겨루고, 칩이 바닥나 끝난 판 54, 접은 것 1598번, 양쪽 걸기 57번 가운데 이긴 것 57번";
}
