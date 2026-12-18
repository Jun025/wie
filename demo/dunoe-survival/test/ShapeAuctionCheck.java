/*
 * 모양 경매 빙고 (G07): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;

public class ShapeAuctionCheck {
    static int bad;
    static final int P = ShapeAuction.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static ShapeAuction game(long seed, int me, int others) {
        ShapeAuction g = new ShapeAuction();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** Ticks through the pauses (names shown, prices opening), until seats have to name or bid again. */
    static void on(ShapeAuction g) {
        while (!g.over && (g.busy || g.phase == ShapeAuction.P_NAMED || g.phase == ShapeAuction.P_OPEN || g.phase == ShapeAuction.P_FINAL)) PlayCheck.turn(g);
    }

    /** One round of eight persons: the shapes named and the coins bid (by index into COIN; -1 = every coin the seat has). */
    static void round(ShapeAuction g, int[] names, int[] coin) {
        on(g);
        for (int s = 0; s < P; s++) g.name(s, names[s]);
        on(g);
        for (int s = 0; s < P; s++) g.bid(s, coin[s] < 0 ? g.coins[s] : 1 << coin[s]);
    }

    /** The lowest coin a seat still has, as an index. */
    static int low(ShapeAuction g, int s) {
        int i = 0;
        while (i < 9 && (g.coins[s] >> i & 1) == 0) i++;
        return i;
    }

    /** Every one of the 512 sets of cells that the shapes held can pay for: the most lines, then the most cells. */
    static int brute(int[] board, int[] have) {
        int best = -1;
        for (int mask = 0; mask < 512; mask++) {
            int[] used = new int[3];
            int cells = 0;
            for (int i = 0; i < 9; i++) {
                if ((mask >> i & 1) == 0) continue;
                used[board[i]]++;
                cells++;
            }
            if (used[0] > have[0] || used[1] > have[1] || used[2] > have[2]) continue;
            int lines = 0;
            for (int l = 0; l < 8; l++) {
                int[] c = ShapeAuction.LINES[l];
                if ((mask >> c[0] & mask >> c[1] & mask >> c[2] & 1) != 0) lines++;
            }
            best = Math.max(best, lines * 16 + cells);
        }
        return best;
    }

    static boolean sane = true;

    static String series(int me, int others) {
        int first = 0, places = 0, lines = 0, all = 0, outs = 0;
        for (int seed = 1; seed <= 100; seed++) {
            ShapeAuction g = game(seed, me, others);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            lines += g.lines[0];
            for (int s = 0; s < P; s++) {
                all += g.lines[s];
                if (g.out[s] != 0) outs++;
                sane &= g.lines[s] * 16 + g.filled[s] == brute(g.board[s], g.have[s]);
            }
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 일곱 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10
            + "등, " + lines / 100 + "." + lines % 100 / 10 + lines % 10 + "줄 (자리 평균 " + all / 800 + "." + all % 800 * 100 / 800 / 10 + all % 800 * 100 / 800 % 10 + "줄), 탈락 " + outs + "자리";
    }

    public static void main(String[] args) {
        // Eight persons. Star: seats 0 1 2, circle: 3 4, triangle: 5 6 7.
        ShapeAuction g = game(1, -1, -1);
        int[] names = {0, 0, 0, 1, 1, 2, 2, 2};
        round(g, names, new int[] {9, 0, 0, 6, 3, 8, 8, 0}); // bids 10 1 1 | 3 2 | 5 5 1
        ok(g.have[0][0] == 3 && g.have[1][0] == 0 && g.have[2][0] == 0 && g.have[3][1] == 2 && g.have[4][1] == 0,
            "(1) 지명 수만큼 지급: 셋이 지명한 별은 10 을 건 자리가 3개, 둘이 지명한 동그라미는 3 을 건 자리가 2개");
        ok(g.have[5][2] == 1 && g.have[6][2] == 1 && g.have[7][2] == 0,
            "(2) 공동 최고 나눔, 나머지 버림: 셋이 지명한 세모에 둘이 5 씩 걸어 1개씩, 남는 1개는 버린다");
        ok(ShapeAuction.worth(g.coins[1]) == 29 && ShapeAuction.worth(g.coins[0]) == 20 && ShapeAuction.worth(g.coins[4]) == 28,
            "    건 동전은 져도 없어진다: 1 을 걸고 진 자리 29, 10 을 걸고 이긴 자리 20");
        ok(g.price[0][0] == 10 && g.seen(0, 0) == -1 && g.seen(0, 1) == 3 && g.seen(0, 2) == 5,
            "(4) 최고 낙찰가 비공개: 낙찰가 10, 3, 5 가운데 표에는 3 과 5 만 나오고 10 은 가려진다");

        // (5) Seat 1 bids everything in round 2 and seat 2 in round 3: each is out as the next round starts.
        int[] star = {0, 0, 0, 0, 0, 0, 0, 0}, coin = new int[P];
        for (int r = 1; r < ShapeAuction.ROUNDS; r++) {
            on(g);
            for (int s = 0; s < P; s++) coin[s] = low(g, s);
            if (r == 1) coin[1] = -1;
            if (r == 2) coin[2] = -1;
            round(g, star, coin);
        }
        on(g);
        ok(g.over && g.out[1] == 3 && g.out[2] == 4 && g.place(1) == 8 && g.place(2) == 7 && g.have[1][0] > 0,
            "(5) 동전 0 탈락 순서: 2판에 다 건 자리는 3판 시작에, 3판에 다 건 자리는 4판 시작에 탈락. 모양을 얻었어도 8등과 7등 (먼저 떨어진 쪽이 아래)");
        ok(g.seen(0, 0) == 10, "    끝나면 가려졌던 낙찰가도 보인다");

        Random r = new Random(7);
        boolean same = true;
        int[] board = new int[9], have = new int[3];
        for (int n = 0; n < 2000; n++) {
            for (int i = 0; i < 9; i++) board[i] = i / 3;
            for (int i = 8; i > 0; i--) {
                int j = r.nextInt(i + 1), t = board[i];
                board[i] = board[j];
                board[j] = t;
            }
            for (int x = 0; x < 3; x++) have[x] = r.nextInt(6);
            same &= ShapeAuction.best(board, have, null) == brute(board, have);
        }
        int[] eg = {0, 1, 2, 1, 0, 2, 2, 1, 0}, two = {2, 0, 0}, three = {3, 0, 0}, full = {3, 3, 3};
        ok(same && ShapeAuction.best(eg, two, null) == 2 && ShapeAuction.best(eg, three, null) == 16 + 3 && ShapeAuction.best(eg, full, null) == 8 * 16 + 9,
            "(3) 최적 배치기: 판 2000개에서 9칸 전수(512가지)와 같은 답. 대각선이 별인 판은 별 둘이면 0줄 2칸, 셋이면 1줄 3칸, 다 채우면 8줄 9칸");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        ok(sane, "    위 600판의 모든 자리에서 마지막 줄 수와 칸 수가 9칸 전수와 같다");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 일곱 100판: 1등 64번, 평균 1.75등, 5.46줄 (자리 평균 2.02줄), 탈락 0자리";
}
