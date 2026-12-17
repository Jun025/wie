/*
 * 울타리 땅따먹기 (G10): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bot against bot whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class FenceLandCheck {
    static int bad;
    static final int U = 0, R = 1, D = 2, L = 3, N = FenceLand.N;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static int at(int x, int y) {
        return y * N + x;
    }

    /** A board with no piece and no fence, seated as given; the checks put their own pieces on it. */
    static FenceLand bare(int... bots) {
        FenceLand g = new FenceLand();
        g.start(1, bots);
        g.busy = false;
        g.np = 0;
        g.occ = 0;
        g.n = bots.length;
        g.bot = bots;
        System.arraycopy(FenceLand.IN, 0, g.open, 0, 4);
        return g;
    }

    /** The stops of the piece on cell c, as "x,y" in reading order. */
    static String stops(FenceLand g, int c) {
        int p = 0;
        while (g.pos[p] != c) p++;
        g.dests(p);
        String s = "";
        for (int cell = 0; cell < FenceLand.CELLS; cell++)
            for (int i = 0; i < g.nd; i++) if (g.dst[i] == cell) s += (s.length() > 0 ? " " : "") + cell % N + "," + cell / N;
        return s;
    }

    /** Seat s's move of the piece on cell from to cell to with a fence on side d, as gen() lists it; -1 if it is not a move. */
    static int move(FenceLand g, int s, int from, int to, int d) {
        int n = g.gen(s, g.mv);
        for (int i = 0; i < n; i++) {
            int m = g.mv[i];
            if (g.pos[m & 7] == from && (m >> 3 & 63) == to && (m >> 9 & 3) == d) return m;
        }
        return -1;
    }

    /** Whether any fence stands on the rim's outer sides, or the two masks of a fence disagree. */
    static boolean rimClean(FenceLand g) {
        for (int d = 0; d < 4; d++) {
            if ((g.open[d] & ~FenceLand.IN[d]) != 0) return false;
            for (int c = 0; c < FenceLand.CELLS; c++)
                if ((FenceLand.IN[d] >> c & 1) != 0 && (g.open[d] >> c & 1) != (g.open[d ^ 2] >> c + FenceLand.STEP[d] & 1)) return false;
        }
        return true;
    }

    static int fences(FenceLand g) {
        return FenceLand.bits(FenceLand.IN[R] & ~g.open[R]) + FenceLand.bits(FenceLand.IN[D] & ~g.open[D]);
    }

    /** 100 rounds, seat 0 at level a against the others at level b: the line the build prints. */
    static String series(int a, int b, int seats) {
        int win = 0, lose = 0, turns = 0, mine = 0, theirs = 0, broken = 0;
        boolean clean = true;
        for (int seed = 1; seed <= 100; seed++) {
            FenceLand g = new FenceLand();
            g.start(seed, seats == 2 ? new int[] {a, b} : new int[] {a, b, b});
            int guard = 0;
            while (!g.over && guard++ < 3000) PlayCheck.turn(g);
            int sum = 0, most = 0;
            for (int s = 0; s < seats; s++) {
                sum += g.score[s];
                if (s > 0) most = Math.max(most, g.score[s]);
                if (g.broke[s]) broken++;
            }
            // (3)(4) on every round: it ended because the land is parted, fences stand on inner sides only,
            // one fence a move (less the broken ones), and the scores are cells of the board.
            clean &= g.over && g.ended && rimClean(g) && sum <= FenceLand.CELLS && g.score[0] == FenceLand.bits(g.land[0]);
            if (seats == 2) clean &= fences(g) == g.moves;
            if (g.place(0) == 1 && g.place(1) > 1 && (seats == 2 || g.place(2) > 1)) win++;
            else if (g.place(0) > 1) lose++;
            turns += g.moves;
            mine += g.score[0];
            theirs += most;
        }
        if (!clean) ok(false, "봇 100판 가운데 끝 판정, 테두리, 점수가 어긋난 판이 있다");
        return (seats == 2 ? Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] : Hub.LEVELS[a] + " 하나와 " + Hub.LEVELS[b] + " 둘") + " 100판: " + win + "승 "
            + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 " + turns / 100 + "수, 땅 평균 " + mine / 100 + "." + mine % 100 / 10 + " 대 "
            + theirs / 100 + "." + theirs % 100 / 10 + (seats == 3 ? ", 울타리를 부순 자리 " + broken + "/300" : "");
    }

    public static void main(String[] args) {
        // (1) The circle's stops: one cell, or one cell and one to the side; never two straight.
        FenceLand g = bare(0, 0);
        g.put(0, FenceLand.CIRCLE, at(3, 3));
        String s = stops(g, at(3, 3));
        ok(s.equals("2,2 3,2 4,2 2,3 4,3 2,4 3,4 4,4"), "(1) 동그라미 이동 집합, 빈 판 가운데: 둘레 여덟 칸뿐이고 곧게 두 칸은 없다 (" + s + ")");
        g.wall(at(3, 3), R, true);
        g.wall(at(3, 3), D, true);
        g.wall(at(3, 3), L, true);
        s = stops(g, at(3, 3));
        ok(s.equals("2,2 3,2 4,2"), "(1) 동그라미 이동 집합, 세 변이 막힘: 위로 한 칸과 거기서 옆으로 한 칸 (" + s + ")");
        g.put(1, FenceLand.SQUARE, at(3, 2));
        s = stops(g, at(3, 3));
        ok(s.equals(""), "(1) 동그라미 이동 집합, 남은 길에 말이 있음: 갈 칸이 없다 (" + s + ")");
        g = bare(0, 0);
        g.put(0, FenceLand.CIRCLE, at(0, 0));
        g.wall(at(1, 0), D, true);
        s = stops(g, at(0, 0));
        ok(s.equals("1,0 0,1 1,1"), "(1) 동그라미 이동 집합, 모서리: 판 밖으로 나가지 않고 대각 칸은 열린 길로만 (" + s + ")");
        g.wall(at(0, 1), R, true);
        s = stops(g, at(0, 0));
        ok(s.equals("1,0 0,1"), "(1) 동그라미 이동 집합, 대각 칸의 두 길이 다 막힘: 대각 칸에 못 간다 (" + s + ")");

        g = bare(0, 0);
        g.put(0, FenceLand.SQUARE, at(3, 3));
        g.put(1, FenceLand.SQUARE, at(3, 1));
        g.wall(at(4, 3), R, true);
        s = stops(g, at(3, 3));
        ok(s.equals("3,2 1,3 2,3 4,3 3,4 3,5"), "    네모 이동 집합: 곧게 한두 칸, 말 앞과 울타리 앞에서 멈춘다 (" + s + ")");

        // (2) No fence on the rim: by the rule itself, by the moves offered, and by the person's keys.
        g = bare(-1, 0);
        g.put(0, FenceLand.SQUARE, at(0, 3));
        g.put(1, FenceLand.SQUARE, at(6, 6));
        ok(!g.mayWall(at(0, 0), U) && !g.mayWall(at(0, 0), L) && g.mayWall(at(0, 0), R) && g.mayWall(at(0, 0), D) && g.sides(at(6, 6), 0) == 9
            && !g.mayWall(at(3, 6), D) && !g.mayWall(at(6, 3), R), "(2) 테두리 벽 금지: 모서리 칸에는 안쪽 두 변에만, 가장자리 칸의 바깥 변에는 못 세운다");
        int n = g.gen(0, g.mv), rim = 0;
        for (int i = 0; i < n; i++) if ((FenceLand.IN[g.mv[i] >> 9 & 3] >> (g.mv[i] >> 3 & 63) & 1) == 0) rim++;
        ok(n == 20 && rim == 0, "(2) 테두리 벽 금지: 가장자리 네모의 수 " + n + "가지 가운데 테두리에 세우는 수 " + rim + "가지");
        g.turn = 0;
        g.startTurn();
        PlayCheck.key(g, '5', Game.FIRE); // the piece
        PlayCheck.key(g, '5', Game.FIRE); // its first stop: one cell up, still on the left rim
        PlayCheck.key(g, '4', Game.LEFT); // the fence towards the rim
        boolean refused = g.phase == FenceLand.P_WALL && g.why == 1 && g.selW != L;
        PlayCheck.key(g, '#', 0);
        ok(refused && g.phase == FenceLand.P_SHOW && rimClean(g) && fences(g) == 1 && g.pos[0] == at(0, 2),
            "(2) 테두리 벽 금지: 왼쪽 가장자리에서 4 를 누르면 「그쪽에는 세울 수 없어요」, 확정한 울타리는 안쪽 변에 선다");

        // (3) The end: a line of fences from top to bottom, less its last one, then the move that closes it.
        g = bare(0, 0);
        g.put(0, FenceLand.SQUARE, at(0, 0));
        g.put(0, FenceLand.CIRCLE, at(2, 5));
        g.put(1, FenceLand.SQUARE, at(5, 5));
        g.put(1, FenceLand.CIRCLE, at(6, 0));
        for (int y = 0; y < 6; y++) g.wall(at(2, y), R, true);
        g.survey();
        ok(!g.ended && g.score[0] == 0 && g.score[1] == 0, "(3) 종료 판정: 울타리 줄에 한 칸 틈이 있으면 한 땅이라 끝나지 않고 점수도 없다");
        g.turn = 0;
        g.commit(move(g, 0, at(2, 5), at(2, 6), R));
        ok(g.ended && !g.over, "(3) 종료 판정: 틈을 막는 수로 두 땅이 갈리면 끝난다");
        for (int i = 0; i < FenceLand.END_T; i++) PlayCheck.turn(g);
        ok(g.over, "(3) 종료 판정: 나뉜 땅을 2초 보여 준 뒤 판이 끝난다");
        // (4) The score is the cells of the regions a seat's pieces stand in.
        ok(g.score[0] == 21 && g.score[1] == 28 && g.place(1) == 1 && g.place(0) == 2,
            "(4) 점수 = 구역 칸 수: 세 줄 땅 " + g.score[0] + "칸 대 네 줄 땅 " + g.score[1] + "칸, " + g.note(1) + " 쪽이 1등");
        g.wall(at(6, 6), U, true);
        g.wall(at(6, 6), L, true);
        g.survey();
        ok(g.ended && g.score[1] == 27, "(4) 점수 = 구역 칸 수: 말이 없는 한 칸 땅은 누구 것도 아니다 (" + g.score[1] + "칸)");
        g.wall(at(0, 0), R, true);
        g.wall(at(0, 0), D, true);
        g.survey();
        ok(g.score[0] == 21 && g.big[0] == 20, "(4) 점수 = 구역 칸 수: 내 말이 선 두 땅을 더한다 (1 + 20 = " + g.score[0] + "칸, 가장 큰 땅 " + g.big[0] + "칸)");
        g = bare(0, 0);
        g.put(0, FenceLand.SQUARE, at(0, 0));
        g.put(0, FenceLand.CIRCLE, at(0, 6));
        g.put(1, FenceLand.SQUARE, at(6, 0));
        for (int x = 0; x < N; x++) g.wall(at(x, 3), D, true);
        for (int y = 0; y < 4; y++) g.wall(at(2, y), R, true);
        for (int y = 4; y < N; y++) g.wall(at(1, y), R, true);
        g.survey();
        ok(g.ended && g.score[0] == 18 && g.score[1] == 16 && g.big[0] == 12, "    땅 12 + 6 대 16: 칸 수가 많은 쪽이 이긴다");
        g.wall(at(0, 0), R, true);
        g.wall(at(0, 0), D, true);
        g.survey();
        ok(g.score[0] == 7 && g.score[1] == 16, "    울타리로 내 땅을 쪼개면 말이 없는 쪽은 잃는다 (" + g.score[0] + "칸)");

        // Three seats: each may walk through one fence, once, and the fence is gone.
        g = bare(0, 0, 0);
        g.put(0, FenceLand.SQUARE, at(0, 0));
        g.put(1, FenceLand.SQUARE, at(6, 6));
        g.put(2, FenceLand.CIRCLE, at(6, 0));
        g.wall(at(0, 0), R, true);
        g.wall(at(1, 0), R, true);
        s = stops(g, at(0, 0));
        ok(s.equals("1,0 0,1 0,2"), "    셋이서: 네모가 울타리 하나를 밟고 한 칸 간다, 둘은 못 넘는다 (" + s + ")");
        g.turn = 0;
        int m = move(g, 0, at(0, 0), at(1, 0), D);
        g.commit(m);
        ok(m >> 11 != 0 && g.broke[0] && g.mayWall(at(0, 0), R) && fences(g) == 2, "    셋이서: 밟은 울타리는 없어지고 그 자리의 기회는 끝난다");
        s = stops(g, at(1, 0));
        ok(s.equals("0,0"), "    셋이서: 기회를 쓴 자리는 다음 울타리를 못 넘는다 (" + s + ")");
        g = bare(0, 0);
        g.put(0, FenceLand.SQUARE, at(0, 0));
        g.wall(at(0, 0), R, true);
        s = stops(g, at(0, 0));
        ok(s.equals("0,1 0,2"), "    둘이서: 울타리를 밟고 갈 수 없다 (" + s + ")");

        // The squares go down first, second, second, first with two seats and in turn with three; the first seat then moves first.
        g = new FenceLand();
        g.start(3, new int[] {0, 0});
        while (g.placed < 4) PlayCheck.turn(g);
        int f = g.first;
        ok(g.np == 8 && g.own[4] == f && g.own[5] == 1 - f && g.own[6] == 1 - f && g.own[7] == f && g.turn == f && g.kind[3] == FenceLand.CIRCLE && g.kind[4] == FenceLand.SQUARE,
            "    둘이서 네모 놓는 순서: 선, 후, 후, 선 그리고 선이 먼저 둔다 (동그라미 넷은 정해진 칸)");
        g = new FenceLand();
        g.start(3, new int[] {0, 0, 0});
        while (g.placed < 3) PlayCheck.turn(g);
        f = g.first;
        ok(g.np == 6 && g.own[3] == f && g.own[4] == (f + 1) % 3 && g.own[5] == (f + 2) % 3 && g.turn == f, "    셋이서 네모 놓는 순서: 차례대로 하나씩");

        // No key at all: two seats after 15 s, the square where the cursor stands after 20 s, a move after 40 s.
        g = new FenceLand();
        g.start(7, new int[] {-1, Game.NORMAL});
        int t = 0, c = 0, firstPlace = -1, firstMove = -1;
        for (; g.phase == FenceLand.P_MODE && t < 1000; t++) PlayCheck.turn(g);
        for (int guard = 0; guard < 20000 && firstMove < 0; guard++) {
            boolean placing = !g.busy && g.phase == FenceLand.P_PLACE, picking = !g.busy && g.phase == FenceLand.P_PICK;
            int placed = g.placed, moves = g.moves;
            PlayCheck.turn(g);
            if (placing || picking) c++;
            if (placing && g.placed > placed) {
                if (firstPlace < 0) firstPlace = c;
                c = 0;
            } else if (picking && g.moves > moves) {
                firstMove = c;
            }
        }
        ok(t == FenceLand.MODE_T && g.n == 2 && firstPlace == FenceLand.PLACE_T && firstMove == FenceLand.TURN_T && rimClean(g) && fences(g) == g.moves,
            "    시간 초과: 15초 뒤 둘이서, 20초 뒤 커서 칸에 네모, 40초 뒤 고른 말의 첫 수 (" + t + ", " + firstPlace + ", " + firstMove + "틱)");

        // A seat with no move sits the turn out; the round goes on while a piece that shares a region can move.
        g = bare(0, 0);
        g.put(0, FenceLand.SQUARE, at(0, 0));
        g.put(0, FenceLand.CIRCLE, at(6, 6));
        g.put(1, FenceLand.SQUARE, at(5, 6));
        g.put(1, FenceLand.CIRCLE, at(6, 5));
        g.wall(at(0, 0), R, true);
        g.wall(at(0, 0), D, true);
        g.survey();
        g.turn = 0;
        g.startTurn();
        boolean sat = g.passed && !g.ended && g.phase == FenceLand.P_SHOW && g.moves == 0;
        for (int i = 0; i < FenceLand.SHOW_T; i++) PlayCheck.turn(g);
        ok(sat && g.turn == 1 && g.phase == FenceLand.P_THINK, "    둘 수가 없는 자리는 차례를 쉬고 다음 자리로 넘어간다");

        // Stuck: the only pieces that share a region cannot move, so the round ends and that land is nobody's.
        g = bare(0, 0);
        g.put(0, FenceLand.CIRCLE, at(0, 0));
        g.put(1, FenceLand.CIRCLE, at(1, 0));
        g.put(0, FenceLand.SQUARE, at(0, 3));
        g.put(1, FenceLand.SQUARE, at(5, 3));
        for (int x = 0; x < N; x++) g.wall(at(x, 0), D, true);
        for (int y = 1; y < N; y++) g.wall(at(2, y), R, true);
        g.survey();
        boolean open = !g.ended && !g.stuck;
        g.wall(at(1, 0), R, true);
        g.survey();
        ok(open && g.ended && g.stuck && g.score[0] == 18 && g.score[1] == 24,
            "(3) 종료 판정: 섞여 있는 말이 모두 못 움직이면 끝나고 그 땅은 누구 것도 아니다 (" + g.score[0] + "칸 대 " + g.score[1] + "칸)");

        // Level scores: the bigger single region first, then shared.
        g = bare(0, 0);
        g.put(0, FenceLand.SQUARE, at(0, 1));
        g.put(0, FenceLand.CIRCLE, at(3, 1));
        g.put(1, FenceLand.SQUARE, at(1, 0));
        g.put(1, FenceLand.CIRCLE, at(4, 0));
        for (int x = 0; x < N; x++) {
            g.wall(at(x, 0), D, true);
            g.wall(at(x, 1), D, true);
        }
        g.wall(at(0, 0), R, true);
        g.wall(at(2, 1), R, true);
        g.wall(at(5, 1), R, true);
        g.survey();
        ok(g.ended && g.score[0] == 6 && g.score[1] == 6 && g.big[0] == 3 && g.big[1] == 6 && g.place(1) == 1 && g.place(0) == 2,
            "    점수가 같으면 가장 큰 땅: 3 + 3 대 6 에서 6칸 땅 쪽이 1등");
        g.wall(at(3, 0), R, true);
        g.survey();
        ok(g.score[1] == 6 && g.big[1] == 3 && g.place(0) == 1 && g.place(1) == 1, "    가장 큰 땅도 같으면 공동 1등");

        if (bad > 0) {
            // bots on broken rules say nothing, and a round whose rules are broken may never end
            System.out.println("     위 줄이 빨강이라 봇끼리 하는 판은 돌리지 않았다");
            System.exit(1);
        }
        // A used object's next round is the round a new object plays.
        FenceLand used = new FenceLand(), fresh = new FenceLand();
        used.start(1, new int[] {1, 2, 0});
        while (!used.over) PlayCheck.turn(used);
        used.start(9, new int[] {2, 1});
        fresh.start(9, new int[] {2, 1});
        while (!used.over) PlayCheck.turn(used);
        while (!fresh.over) PlayCheck.turn(fresh);
        ok(used.moves == fresh.moves && used.score[0] == fresh.score[0] && used.score[1] == fresh.score[1] && used.seats() == 2
            && used.rnd.nextLong() == fresh.rnd.nextLong(), "    셋이서 한 판을 치른 객체로 연 둘이서 판이 새 객체의 판과 같다 (" + used.moves + "수)");

        String line = series(Game.HARD, Game.EASY, 2);
        ok(line.equals(series(Game.HARD, Game.EASY, 2)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 대 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY, 2));
        System.out.println("     " + series(Game.HARD, Game.NORMAL, 2));
        System.out.println("     " + series(Game.NORMAL, Game.HARD, 2));
        line = series(Game.HARD, Game.EASY, 3);
        ok(line.equals(PINNED3), "    셋이서 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL, 3));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 90승 10패 0무, 한 판에 평균 42수, 땅 평균 34.2 대 5.4";
    static final String PINNED3 = "어려움 하나와 쉬움 둘 100판: 98승 2패 0무, 한 판에 평균 41수, 땅 평균 32.6 대 6.2, 울타리를 부순 자리 292/300";
}
