/*
 * 동물 카드 장기 (G09): the rules the plan lists, checked on the game itself, and 100 seeded
 * matches of bot against bot whose outcome is pinned. Run by the build; a FAIL fails it.
 * Squares are numbered y * 5 + x from the top left (the person's side is the bottom).
 */
public class CardJanggiCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static CardJanggi game(long seed, int me, int other) {
        CardJanggi g = new CardJanggi();
        g.start(seed, new int[] {me, other});
        return g;
    }

    /** The squares a lone piece of side 0 on sq reaches with a card, with side 0's other pieces on own and side 1's on foe. */
    static String reach(int card, int sq, int[] own, int[] foe) {
        int[] b = new int[CardJanggi.N], out = new int[33];
        int[][] p = {{sq, -1, -1, -1}, {-1, -1, -1, -1}};
        b[sq] = 1;
        for (int i = 0; i < own.length; i++) b[own[i]] = 2;
        for (int i = 0; i < foe.length; i++) b[foe[i]] = 6;
        int n = CardJanggi.gen(b, p, 0, card, out);
        boolean[] hit = new boolean[CardJanggi.N];
        for (int i = 0; i < n; i++) hit[out[i] >> 5] = true;
        String s = "";
        for (int i = 0; i < CardJanggi.N; i++) if (hit[i]) s += (s.length() > 0 ? " " : "") + i;
        return s;
    }

    static void moves(String what, int card, int sq, int[] own, int[] foe, String want) {
        String got = reach(card, sq, own, foe);
        ok(got.equals(want), "(1) " + what + ": " + (got.length() == 0 ? "갈 곳 없음" : got));
    }

    /**
     * A round under way with only these pieces on the board (the first of each side is its big
     * piece) and the person, side 0, to move with the given card.
     */
    static CardJanggi at(int card, int[] mine, int[] theirs) {
        CardJanggi g = game(7, -1, Game.EASY);
        PlayCheck.key(g, '#', 0); // the order offered is laid
        for (int i = 0; i < CardJanggi.N; i++) g.board[i] = 0;
        for (int s = 0; s < 2; s++) {
            int[] at = s == 0 ? mine : theirs;
            for (int i = 0; i < 4; i++) {
                g.pos[s][i] = i < at.length ? at[i] : -1;
                if (i < at.length) g.board[at[i]] = 1 + s * 4 + i;
            }
        }
        g.turn = 0;
        g.hand[0][0] = card;
        g.used[0] = 0;
        g.startTurn();
        return g;
    }

    static void until(CardJanggi g, int phase) {
        for (int i = 0; i < 2000 && g.phase != phase && !g.over; i++) PlayCheck.turn(g);
    }

    static int sets, firstWins, secondWins, drawn, cardsAll;
    static final int[] byCard = new int[CardJanggi.CARDS];

    /** 100 matches, seat 0 at level a against seat 1 at level b: the line the build prints. */
    static String series(int a, int b) {
        int win = 0, lose = 0;
        sets = firstWins = secondWins = drawn = cardsAll = 0;
        for (int i = 0; i < CardJanggi.CARDS; i++) byCard[i] = 0;
        for (int seed = 1; seed <= 100; seed++) {
            CardJanggi g = game(seed, a, b);
            while (!g.over) {
                int before = g.phase;
                PlayCheck.turn(g);
                if (g.phase != CardJanggi.P_ROUND || before == CardJanggi.P_ROUND) continue;
                int w = g.roundWin;
                sets++;
                cardsAll += g.cards;
                if (g.cards > CardJanggi.LIMIT) ok(false, "(3) 한 판에 60장을 넘었다: " + g.cards);
                if (w < 0) drawn++;
                else if (w == g.first) firstWins++;
                else secondWins++;
                if (w >= 0) byCard[g.hand[w][g.used[w] - 1]]++;
            }
            if (g.wins[0] > g.wins[1]) win++;
            else if (g.wins[0] < g.wins[1]) lose++;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 "
            + sets / 100 + "." + sets % 100 / 10 + sets % 10 + "세트, 세트마다 평균 " + cardsAll / sets + "." + cardsAll * 10 / sets % 10 + "장, 60장 무승부 세트 " + drawn;
    }

    /** The last series by who moved first and by the card that decided the round. */
    static String sides() {
        String s = "선 " + firstWins + "승 후 " + secondWins + "승 무 " + drawn + " (세트 " + sets + "개), 승부를 낸 카드";
        for (int i = 0; i < CardJanggi.CARDS; i++) s += " " + CardJanggi.CARD[i] + " " + byCard[i];
        return s;
    }

    public static void main(String[] args) {
        int[] none = {};
        game(1, Game.EASY, Game.EASY); // builds the move tables
        moves("쥐는 상하좌우 한 칸", CardJanggi.MOUSE, 12, none, none, "7 11 13 17");
        moves("원숭이는 여덟 방향 한 칸", CardJanggi.MONKEY, 12, none, none, "6 7 8 11 13 16 17 18");
        moves("기린은 상하좌우 정확히 두 칸", CardJanggi.GIRAFFE, 12, none, none, "2 10 14 22");
        moves("기린은 중간 칸이 막히면 못 간다 (위 칸에 상대 말, 오른쪽 칸에 내 말)", CardJanggi.GIRAFFE, 12, new int[] {13}, new int[] {7}, "10 22");
        moves("코끼리는 대각선 한 칸과 두 칸", CardJanggi.ELEPHANT, 12, none, none, "0 4 6 8 16 18 20 24");
        moves("코끼리는 중간 칸이 막히면 한 칸에서 멈춘다 (상대 말은 잡고, 내 말 자리는 못 간다)", CardJanggi.ELEPHANT, 12, new int[] {8}, new int[] {6},
            "6 16 18 20 24");
        moves("말은 날 일 자", CardJanggi.HORSE, 12, none, none, "1 3 5 9 15 19 21 23");
        moves("말은 둘러싸여도 뛰어넘는다 (둘레 여덟 칸이 모두 찼다)", CardJanggi.HORSE, 12, new int[] {6, 8, 16, 18}, new int[] {7, 11, 13, 17},
            "1 3 5 9 15 19 21 23");
        moves("말은 판 밖으로 못 나간다 (왼쪽 위 구석)", CardJanggi.HORSE, 0, none, none, "7 11");
        moves("내 말이 있는 칸은 못 가고 상대 말이 있는 칸은 간다", CardJanggi.MOUSE, 12, new int[] {7}, new int[] {13}, "11 13 17");

        // (2) The person's big piece one square under the other side's start: 쥐, up, and the round is won.
        CardJanggi g = at(CardJanggi.MOUSE, new int[] {7}, new int[] {29});
        PlayCheck.key(g, '#', 0);
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '5', Game.FIRE);
        for (int i = 0; i < CardJanggi.MOVED_T; i++) PlayCheck.turn(g);
        boolean wonIt = g.phase == CardJanggi.P_ROUND && g.roundWin == 0 && g.wins[0] == 1;
        ok(g.pos[0][0] == CardJanggi.HOME[1] && wonIt && g.pos[1][0] == 29,
            "(2) 큰 말 시작 칸 도착 승: 쥐 카드로 내 큰 말이 " + g.pos[0][0] + "번 칸(상대 큰 말의 처음 자리)에 선 뒤 " + (wonIt ? "판을 이겼다" : "판이 이어진다")
                + " (상대 큰 말은 " + g.pos[1][0] + "번 칸에 그대로)");
        g = at(CardJanggi.MOUSE, new int[] {27, 7}, new int[] {29});
        g.play(0, 7 | 2 << 5);
        ok(!g.winNow, "    작은 말이 그 칸에 가는 것은 승리가 아니다");
        g = at(CardJanggi.MOUSE, new int[] {27, 8}, new int[] {7});
        g.play(0, 8 | 7 << 5);
        until(g, CardJanggi.P_ROUND);
        ok(g.roundWin == 0 && g.pos[1][0] < 0, "    상대 큰 말을 잡으면 승리");

        // (3) The 60th card without a win draws the round; the 59th does not end it.
        g = at(CardJanggi.MOUSE, new int[] {27, 22}, new int[] {2, 7});
        g.cards = 58;
        g.play(0, 22 | 21 << 5);
        for (int i = 0; i < CardJanggi.MOVED_T; i++) PlayCheck.turn(g);
        boolean on = g.cards == 59 && g.phase != CardJanggi.P_ROUND;
        until(g, CardJanggi.P_ROUND);
        ok(on && g.cards == 60 && g.roundWin == -1 && g.wins[0] == 0 && g.wins[1] == 0,
            "(3) 60장 무승부: 59장째에는 이어지고 " + g.cards + "장째에 승자 없이 판이 끝났다 (" + g.wins[0] + " 대 " + g.wins[1] + ")");
        g.set = CardJanggi.SETS;
        until(g, CardJanggi.P_END);
        ok(g.over && g.place(0) == 1 && g.place(1) == 1, "    비긴 판도 한 판이다: 세 번째 판이 비기자 0 대 0 으로 끝나고 둘 다 1등");

        // (4) 기린 in the corner with both squares it would pass taken: the card is passed over.
        g = at(CardJanggi.GIRAFFE, new int[] {0}, new int[] {29, 1, 5});
        boolean skip = g.phase == CardJanggi.P_SKIP && g.nlm == 0;
        for (int i = 0; i < CardJanggi.SKIP_T; i++) PlayCheck.turn(g);
        ok(skip && g.used[0] == 1 && g.cards == 1 && g.turn == 1 && g.pos[0][0] == 0 && g.board[1] == 6 && g.board[5] == 7,
            "(4) 둘 수 없는 장 넘김: 기린 카드가 쓰인 것으로 넘어가고 (" + g.cards + "장째) 말은 그대로, 차례는 상대");

        // Who lays how many, and the keys: # alone must be able to finish a match.
        g = game(11, Game.EASY, Game.EASY);
        ok(g.nhand[g.first] == 5 && g.nhand[1 - g.first] == 4, "    첫 순서에서 먼저 두는 쪽은 다섯 장, 나중 쪽은 넉 장");
        int longest = 0;
        boolean ended = true;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, Game.NORMAL);
            int t = 0;
            for (; t < 20000 && !g.over; t++) {
                if (!g.busy && t % 4 == 0) PlayCheck.key(g, '#', 0);
                PlayCheck.turn(g);
            }
            ended &= g.over;
            longest = Math.max(longest, t);
        }
        ok(ended, "    # 만 눌러도 판이 끝난다: 보통 상대 20판 모두, 가장 긴 판 " + longest + "틱");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 대 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     보통 대 보통의 세트: " + sides());
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 100승 0패 0무, 한 판에 평균 2.01세트, 세트마다 평균 10.3장, 60장 무승부 세트 0";
}
