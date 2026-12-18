/*
 * 입찰 오목 (G11): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bot against bot whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class BidOmokCheck {
    static int bad;
    static final int N = BidOmok.N;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A game whose first round is ready to be named (the opening job has run). A seat at -1 is a person: the check bids for it. */
    static BidOmok game(long seed, int me, int other) {
        BidOmok g = new BidOmok();
        g.start(seed, new int[] {me, other});
        while (g.busy && !g.over) PlayCheck.turn(g);
        return g;
    }

    static int at(int x, int y) {
        return y * N + x;
    }

    /** Stones of seat s on (x0..x1, y). */
    static void row(BidOmok g, int s, int x0, int x1, int y) {
        for (int x = x0; x <= x1; x++) g.cell[at(x, y)] = (byte) (1 + s);
    }

    /** One round between two people: the picker names a, b, c, both bid, and the stones are shown. */
    static void round(BidOmok g, int a, int b, int c, int[] picker, int[] other) {
        int p = g.picker;
        boolean named = g.choose(p, a, b, c);
        boolean in = g.bidIn(p, picker[0], picker[1], picker[2]) & g.bidIn(1 - p, other[0], other[1], other[2]);
        if (!named || !in) ok(false, "시험 준비: 세 점 " + a + " " + b + " " + c + " 이나 입찰이 받아들여지지 않았다");
        shown(g);
    }

    /** Up to the moment the stones are shown. Bounded, so a broken rule fails a check instead of hanging the build. */
    static void shown(BidOmok g) {
        for (int n = 0; n < 1000 && g.phase != BidOmok.P_SHOW && !g.over; n++) PlayCheck.turn(g);
    }

    /** Past the shown stones: into the next round (or the end). */
    static void on(BidOmok g) {
        while (g.phase == BidOmok.P_SHOW || g.busy && !g.over) PlayCheck.turn(g);
    }

    static int rounds, draws;

    /** 100 games, seat 0 at level a against seat 1 at level b: the line the build prints. */
    static String series(int a, int b) {
        int win = 0, lose = 0, sum = 0, most = 0;
        boolean inside = true, held = true;
        for (int seed = 1; seed <= 100; seed++) {
            BidOmok g = new BidOmok();
            g.start(seed, new int[] {a, b});
            for (int n = 0; !g.over && n < 100000; n++) {
                PlayCheck.turn(g);
                // what each side works out of the other's points must hold the truth, and nobody holds under 10 or over 16
                for (int s = 0; s < 2; s++) {
                    inside &= g.olo[s] <= g.pts[1 - s] && g.pts[1 - s] <= g.ohi[s];
                    held &= g.pts[s] >= 10 && g.pts[s] <= 16;
                }
            }
            if (g.winner == 0) win++;
            else if (g.winner == 1) lose++;
            sum += g.round;
            most = Math.max(most, g.round);
        }
        if (!inside) ok(false, "    상대 점수 범위 추정이 실제 점수를 벗어났다");
        if (!held) ok(false, "    가진 점수가 10~16 을 벗어났다");
        rounds = sum;
        draws = 100 - win - lose;
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + draws + "무, 한 판에 평균 "
            + sum / 100 + "." + sum % 100 / 10 + sum % 10 + "라운드 (가장 긴 판 " + most + "라운드)";
    }

    public static void main(String[] args) {
        int[] one = {1, 1, 1};

        // (4) three points: free, on one line, next to each other
        BidOmok g = game(1, -1, -1);
        int p = g.picker, o = 1 - p;
        ok(!g.choose(p, at(0, 0), at(1, 0), at(3, 0)), "(4) 한 칸 띈 세 점 거부: (0,0) (1,0) (3,0)");
        ok(!g.choose(p, at(11, 0), at(12, 0), at(0, 1)), "(4) 줄 끝을 넘어가는 세 점 거부: (11,0) (12,0) (0,1)");
        ok(!g.choose(p, at(0, 0), at(1, 1), at(1, 2)), "(4) 꺾인 세 점 거부: (0,0) (1,1) (1,2)");
        ok(!g.choose(p, at(0, 0), at(0, 0), at(0, 0)), "(4) 같은 점 셋 거부");
        g.cell[at(1, 0)] = 1;
        ok(!g.choose(p, at(0, 0), at(1, 0), at(2, 0)), "(4) 돌이 놓인 점이 낀 세 점 거부");
        g.cell[at(1, 0)] = 0;
        ok(!g.choose(o, at(0, 0), at(1, 0), at(2, 0)) && g.phase == BidOmok.P_PICK, "(4) 고를 차례가 아닌 쪽은 못 고른다");
        ok(g.triple(at(0, 0), at(1, 0), at(2, 0)) && g.triple(at(0, 0), at(0, 1), at(0, 2)) && g.triple(at(0, 0), at(1, 1), at(2, 2))
            && g.triple(at(0, 2), at(1, 1), at(2, 0)), "(4) 가로, 세로, 두 대각의 붙은 빈 세 점은 받는다");

        // (2) level bids go to the side that did not name the points; (3) half of what was not bid, rounded down
        ok(!g.bidIn(p, 1, 1, 1), "    세 점을 고르기 전에는 입찰을 받지 않는다");
        g.choose(p, at(0, 0), at(1, 0), at(2, 0));
        ok(!g.bidIn(p, 0, 1, 1) && !g.bidIn(p, 8, 1, 2), "    0점 입찰과 가진 점수(10)를 넘는 입찰(8 1 2) 거부");
        g.bidIn(p, 2, 2, 1);
        g.bidIn(o, 2, 1, 2);
        shown(g);
        ok(g.cell[0] == 1 + o && g.cell[1] == 1 + p && g.cell[2] == 1 + o,
            "(2) 동점 입찰은 고르지 않은 쪽: 고른 쪽 2 2 1 대 2 1 2 에서 첫 점(2 대 2)과 셋째 점은 상대 돌, 둘째 점만 고른 쪽 돌");
        ok(g.pts[p] == 12 && g.pts[o] == 12, "(3) 이월 = 남은 점수 / 2 내림: 10점에서 5점 쓰면 5점 남아 2점 이월, 다음 라운드 " + g.pts[p] + "점");
        on(g);
        round(g, at(0, 2), at(1, 2), at(2, 2), one, new int[] {2, 1, 1});
        ok(g.pts[1 - g.picker] == 14 && g.pts[g.picker] == 14 && g.left[g.picker] == 9,
            "(3) 12점에서 3점 쓰면 9점 남아 4점 이월(14점), 4점 쓰면 8점 남아 4점 이월(14점)");
        for (int i = 0; i < 6; i++) {
            on(g);
            round(g, at(4 + i, 12), at(4 + i, 11), at(4 + i, 10), one, one);
        }
        ok(g.pts[0] == 16 && g.pts[1] == 16, "(3) 계속 1점씩만 걸어도 가진 점수는 16점에서 멈춘다: " + g.pts[0] + "점");

        // (1) six in a row is nothing, exactly five wins
        g = game(2, -1, -1);
        p = g.picker;
        o = 1 - p;
        row(g, p, 0, 2, 5);
        row(g, p, 4, 5, 5);
        round(g, at(3, 4), at(3, 5), at(3, 6), new int[] {1, 5, 1}, one);
        ok(g.cell[at(3, 5)] == 1 + p && g.winner < 0 && g.fives[p] == 0, "(1) 6목 무효: 돌 셋과 둘 사이를 메워 여섯이 이어져도 5목 0줄, 판이 계속된다");
        on(g);
        ok(!g.over && g.round == 2, "    다음 라운드로 넘어간다: " + g.round + "라운드");
        p = g.picker;
        o = 1 - p;
        row(g, p, 0, 3, 8);
        round(g, at(4, 7), at(4, 8), at(4, 9), new int[] {1, 5, 1}, one);
        on(g);
        ok(g.over && g.winner == p && g.fives[p] == 1 && g.place(p) == 1 && g.place(o) == 2, "(1) 딱 다섯은 승리: 5목 " + g.fives[p] + "줄, 판이 끝난다");

        // both make five in the same round
        g = game(3, -1, -1);
        p = g.picker;
        o = 1 - p;
        row(g, p, 0, 3, 2);
        row(g, o, 0, 3, 4);
        round(g, at(4, 2), at(4, 3), at(4, 4), new int[] {5, 1, 1}, new int[] {1, 1, 5});
        on(g);
        ok(g.over && g.fives[p] == 1 && g.fives[o] == 1 && g.winner == o, "(5) 둘 다 5목 한 줄씩이면 고르지 않은 쪽 승리");
        g = game(3, -1, -1);
        p = g.picker;
        o = 1 - p;
        row(g, p, 0, 3, 2);
        row(g, p, 0, 3, 3);
        row(g, o, 0, 3, 4);
        round(g, at(4, 2), at(4, 3), at(4, 4), new int[] {3, 3, 1}, new int[] {1, 1, 5});
        on(g);
        ok(g.over && g.fives[p] == 2 && g.fives[o] == 1 && g.winner == p, "(5) 둘 다 5목이면 줄이 많은 쪽 승리: 고른 쪽 2줄 대 1줄");

        // out of time: the first three free points from the top left, and 1 point each
        long seed = 1;
        do g = game(seed++, -1, Game.EASY); while (g.picker != 0);
        for (int i = 0; i < BidOmok.PICK_T; i++) PlayCheck.turn(g);
        ok(g.phase == BidOmok.P_BID && g.tri[0] == 0 && g.tri[1] == 1 && g.tri[2] == 2, "    고르기 30초를 넘기면 왼쪽 위부터 첫 빈 세 점: 빈 판에서 (0,0) (1,0) (2,0)");
        ok(g.bid[0][0] == 3 && g.bid[0][1] == 3 && g.bid[0][2] == 3, "    입찰은 가진 점수를 셋으로 나눈 값에서 고친다: 10점이면 3 3 3");
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '8', Game.DOWN);
        ok(g.bid[0][0] == 1, "    8 로 내려도 1점 아래로는 안 내려간다");
        for (int i = 0; i < 9; i++) PlayCheck.key(g, '2', Game.UP);
        ok(g.bid[0][0] == 4, "    2 로 올려도 세 점의 합이 가진 점수를 못 넘는다: 4 3 3");
        for (int i = 0; i < BidOmok.BID_T; i++) PlayCheck.turn(g);
        while (g.busy) PlayCheck.turn(g);
        ok(g.phase == BidOmok.P_HIDE && g.bid[0][0] == 1 && g.bid[0][1] == 1 && g.bid[0][2] == 1, "    입찰 30초를 넘기면 점마다 1점");
        // two rounds on (the bot names the second), nothing pressed: again the first three free points, whatever is on the board by then
        for (int n = 0; n < 5000 && !g.over && !(g.round == 3 && g.phase == BidOmok.P_PICK && !g.busy); n++) PlayCheck.turn(g);
        int want = -1;
        for (int a = 0; a < N * N && want < 0; a++) if (a % N < N - 2 && g.triple(a, a + 1, a + 2)) want = a;
        for (int i = 0; i < BidOmok.PICK_T; i++) PlayCheck.turn(g);
        ok(g.over || g.tri[0] == want && g.tri[1] == want + 1 && g.cell[0] != 0, "    돌이 놓인 뒤에도 왼쪽 위부터 첫 빈 세 점: (" + want % N + "," + want / N + ") 부터 가로로");

        // no three free points in a row left: drawn
        g = game(4, -1, -1);
        g.choose(g.picker, at(0, 0), at(1, 0), at(2, 0));
        g.bidIn(0, 1, 1, 1);
        g.bidIn(1, 1, 1, 1);
        for (int i = 3; i < N * N; i++) g.cell[i] = (byte) (1 + (i % N / 2 + i / N) % 2);
        g.cell[at(12, 12)] = g.cell[at(10, 12)] = g.cell[at(11, 10)] = 0;
        for (int n = 0; n < 1000 && !g.over && (g.round == 1 || g.busy); n++) PlayCheck.turn(g);
        ok(g.over && g.winner == 2 && g.place(0) == 1 && g.place(1) == 1, "    한 줄로 붙은 빈 점 셋이 없으면 무승부: 빈 점 3개가 떨어져 있다");

        // someone who only ever presses #: the round still ends (keys/g11-bid-omok.keys plays this way)
        int longest = 0;
        for (seed = 1; seed <= 100; seed++) {
            g = new BidOmok();
            g.start(seed, new int[] {-1, Game.NORMAL});
            for (int t = 0; !g.over && t < 100000; t++) {
                if (!g.busy && t % 4 == 0) PlayCheck.key(g, '#', 0);
                PlayCheck.turn(g);
            }
            if (!g.over) g.round = 999;
            longest = Math.max(longest, g.round);
        }
        ok(longest <= 56, "    # 만 누르는 사람 대 보통 100판이 모두 끝난다: 가장 긴 판 " + longest + "라운드");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "(6) 같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "(6) 봇 대 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 99승 1패 0무, 한 판에 평균 5.43라운드 (가장 긴 판 10라운드)";
}
