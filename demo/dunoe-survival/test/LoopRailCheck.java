/*
 * 한 바퀴 철길 (G32): the rules the plan lists, checked on the game itself, and 100 seeded rounds of bot
 * against bot whose outcome is pinned. Run by the build; a FAIL fails it.
 * Squares are numbered y * 6 + x from the top left. A tile is its ways out: up 1, right 2, down 4, left 8.
 * The boards here have the 역 on squares 14 and 15; the shortest loop then runs under it or over it, six tiles.
 */
public class LoopRailCheck {
    static int bad;
    /** The six tiles of the loop under the 역 at 14 and 15, in the order of the walk, and their ways out. */
    static final int[] SIX = {16, 22, 21, 20, 19, 13}, WAYS = {12, 9, 10, 10, 3, 6};

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static LoopRail game(long seed, int me, int other) {
        LoopRail g = new LoopRail();
        g.start(seed, new int[] {me, other});
        return g;
    }

    /** A round on an empty board with the 역 at 14 and 15 and sixteen tiles in hand, seat mover to move; seat 0 is the person (or a bot of level me). */
    static LoopRail at(int me, int other, int mover) {
        LoopRail g = game(7, me, other);
        for (int i = 0; i < LoopRail.N; i++) g.mask[i] = 0;
        g.stA = 14;
        g.stB = 15;
        g.mask[14] = g.mask[15] = 10;
        g.left = LoopRail.TILES;
        g.laid[0] = g.laid[1] = 0;
        g.verdict = LoopRail.STALE;
        g.busy = false;
        g.turn = mover;
        return g;
    }

    /** A tile that is simply down, as if laid in an earlier turn. */
    static void down(LoopRail g, int c, int m) {
        g.mask[c] = m;
        g.left--;
    }

    /** The person takes tile m in hand, goes to square c and presses 5. */
    static void press(LoopRail g, int c, int m) {
        g.face = m == 5 || m == 10 ? 0 : 1;
        g.rot = m == 10 ? 0 : m == 5 ? 1 : m == 3 ? 0 : m == 6 ? 1 : m == 12 ? 2 : 3;
        g.cur = c;
        PlayCheck.key(g, '5', Game.FIRE);
    }

    static void until(LoopRail g, int phase) {
        for (int i = 0; i < 20000 && g.phase != phase && !g.over; i++) PlayCheck.turn(g);
    }

    static String tiles(int[] m) {
        String s = "";
        for (int i = 0; i < LoopRail.N; i++) if (m[i] != 0 && i != 14 && i != 15) s += (s.length() > 0 ? " " : "") + i + ":" + m[i];
        return s;
    }

    /** The question asked of g's board with a budget, to its answer: "닫힌다 6장" · "못 닫는다" · "모른다", and the steps it took. */
    static String asked(LoopRail g, int budget) {
        g.ask(budget, 0);
        while (!g.answer(LoopRail.SLICE)) {}
        return (g.verdict == LoopRail.YES ? "닫힌다 " + g.solM + "장" : g.verdict == LoopRail.NO ? "못 닫는다" : "모른다") + " (" + g.spent + "걸음)";
    }

    static int most, unknown, asks, calls, right, out, closed, fouls, firstWins, laidAll, ticksAll;

    /** 100 rounds, seat 0 at level a against seat 1 at level b: the line the build prints. */
    static String series(int a, int b) {
        int win = 0;
        unknown = asks = calls = right = out = closed = fouls = firstWins = laidAll = ticksAll = 0;
        for (int seed = 1; seed <= 100; seed++) {
            LoopRail g = game(seed, a, b);
            int t = 0;
            for (; t < 100000 && !g.over; t++) {
                if (!g.busy) {
                    PlayCheck.tick(g);
                    continue;
                }
                for (boolean done = false; !done;) {
                    int w = g.work, v = g.verdict;
                    done = PlayCheck.think(g);
                    most = Math.max(most, g.work - w);
                    if (v == LoopRail.STALE && g.verdict != LoopRail.STALE) asks++;
                    if (v == LoopRail.STALE && g.verdict == LoopRail.UNKNOWN) unknown++;
                }
                g.busy = false;
            }
            if (!g.over) ok(false, "판이 안 끝난다: 시드 " + seed);
            if (g.winner == 0) win++;
            if (g.winner == g.first) firstWins++;
            if (g.caller >= 0) calls++;
            if (g.why == LoopRail.W_FAILED) right++;
            if (g.why == LoopRail.W_OUT) out++;
            if (g.why == LoopRail.W_LOOP) closed++;
            fouls += g.foul;
            laidAll += LoopRail.TILES - g.left;
            ticksAll += t;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + (100 - win) + "패, 먼저 놓는 쪽 " + firstWins + "승, 고리를 닫아 끝난 판 " + closed + ", 불가능 " + calls
            + "번 (맞음 " + right + "번), 타일이 떨어진 판 " + out + ", 놓인 타일 평균 " + laidAll / 100 + "." + laidAll % 100 / 10 + "개, 모른다 " + unknown + "번 (물음 " + asks + "번), 한 판 " + ticksAll / 100 + "틱";
    }

    public static void main(String[] args) {
        // (1) One line, side by side, the first beside a tile that is down.
        LoopRail g = at(-1, Game.EASY, 0);
        g.startTurn();
        press(g, 30, 10);
        boolean apart = g.mask[30] == 0 && g.msg == LoopRail.M_APART;
        press(g, 16, 12);
        boolean one = g.mask[16] == 12 && g.nnow == 1 && g.left == 15;
        press(g, 16, 10);
        boolean taken = g.mask[16] == 12 && g.msg == LoopRail.M_TAKEN;
        press(g, 21, 10); // beside the 역, but not beside this turn's tile
        boolean off = g.mask[21] == 0 && g.msg == LoopRail.M_LINE;
        press(g, 22, 9);
        boolean two = g.mask[22] == 9 && g.nnow == 2;
        press(g, 21, 10); // beside the second, round the corner from the first
        boolean corner = g.mask[21] == 0 && g.msg == LoopRail.M_LINE && g.turn == 0;
        press(g, 28, 5);
        ok(apart && one && taken && off && two && corner && g.mask[28] == 5 && g.turn == 1 && g.left == 13,
            "(1) 맞닿음과 한 줄: 떨어진 칸(30)과 놓인 칸은 거부, 역 옆 16번에 첫 타일, 그 타일과 안 붙은 21번은 거부, 아래 22번에 둘째, 꺾이는 21번은 거부, 같은 줄 28번에 셋째를 놓자 차례가 넘어갔다 (남은 " + g.left + "개)");
        ok(LoopRail.line(new int[] {16, 22, 28}, 3, -1) && LoopRail.line(new int[] {20, 19}, 2, 21) && !LoopRail.line(new int[] {16, 28}, 2, -1) && !LoopRail.line(new int[] {16, 22}, 2, 21)
            && !LoopRail.line(new int[] {17, 18}, 2, -1) && LoopRail.line(new int[] {5}, 1, -1),
            "    한 줄 판정: 세로 16 22 28 과 가로 19 20 21 은 한 줄, 한 칸 건너뛴 16 28 과 꺾인 16 22 21 은 아니고, 줄 끝에서 다음 줄로 넘어가는 17 18 도 아니다");

        // (2) Complete = every tile down on one loop through the 역.
        g = at(-1, Game.EASY, 0);
        for (int i = 0; i < 6; i++) g.mask[SIX[i]] = WAYS[i];
        boolean loop = LoopRail.complete(g.mask, 14, 15);
        g.mask[3] = 10;
        boolean stray = !LoopRail.complete(g.mask, 14, 15);
        g.mask[3] = 0;
        int[] ring = {30, 31, 36, 37}, ringWays = {6, 12, 3, 9};
        for (int i = 0; i < 4; i++) g.mask[ring[i]] = ringWays[i];
        boolean twoLoops = !LoopRail.complete(g.mask, 14, 15);
        for (int i = 0; i < 4; i++) g.mask[ring[i]] = 0;
        g.mask[21] = 5;
        boolean turned = !LoopRail.complete(g.mask, 14, 15);
        g.mask[21] = 0;
        ok(loop && stray && twoLoops && turned && !LoopRail.complete(g.mask, 14, 15),
            "(2) 완성 판정: 역 아래 여섯 타일의 고리는 완성이고, 고리 밖에 타일 하나가 더 있거나, 역 없는 고리가 따로 있거나, 한 타일이 돌아가 있거나 빠져 있으면 완성이 아니다");
        g = at(-1, Game.EASY, 0);
        for (int i = 0; i < 5; i++) down(g, SIX[i], WAYS[i]);
        g.startTurn();
        press(g, 13, 3);
        boolean wrong = g.phase == LoopRail.P_TURN && g.mask[13] == 3;
        g = at(-1, Game.EASY, 0);
        for (int i = 0; i < 5; i++) down(g, SIX[i], WAYS[i]);
        g.startTurn();
        press(g, 13, 6);
        boolean closedNow = g.phase == LoopRail.P_DONE && g.winner == 0 && g.why == LoopRail.W_LOOP;
        until(g, LoopRail.P_END);
        ok(wrong && closedNow && g.over && g.place(0) == 1 && g.place(1) == 2 && g.score() == 1,
            "    판에서: 마지막 칸에 잘못 돌린 타일을 놓으면 판이 이어지고, 맞게 놓으면 그 자리에서 내가 이긴다 (" + g.note(0) + ", 상대 " + g.note(1) + ")");

        // (3) 불가능: who wins after it.
        g = at(-1, Game.NORMAL, 0);
        g.startTurn();
        PlayCheck.key(g, '0', 0);
        boolean armed = g.phase == LoopRail.P_TURN && g.arm > 0;
        PlayCheck.key(g, '0', 0);
        boolean called = g.phase == LoopRail.P_CALL && g.caller == 0;
        until(g, LoopRail.P_END);
        ok(armed && called && g.winner == 1 && g.why == LoopRail.W_PROVED && LoopRail.complete(g.mask, 14, 15) && g.laid[1] == 6,
            "(3) 닫을 수 있는 판에서 내가 불가능을 말하면(0 두 번) 상대가 남은 타일 " + g.laid[1] + "개로 고리를 닫아 보이고 상대가 이긴다: " + tiles(g.mask));
        g = at(-1, Game.NORMAL, 0);
        down(g, 16, 5); // beside the 역 with its blind side to it: the 역's way out is shut for good
        g.startTurn();
        PlayCheck.key(g, '0', 0);
        PlayCheck.key(g, '0', 0);
        until(g, LoopRail.P_END);
        ok(g.caller == 0 && g.winner == 0 && g.why == LoopRail.W_FAILED && g.laid[1] == 0, "    못 닫는 판에서 내가 불가능을 말하면 상대가 닫지 못하고 내가 이긴다");
        g = at(-1, Game.NORMAL, 1);
        down(g, 16, 5);
        g.startTurn();
        until(g, LoopRail.P_PROVE);
        boolean botCalls = g.caller == 1 && g.phase == LoopRail.P_PROVE && g.full == LoopRail.PROVE_T;
        press(g, 22, 9);
        boolean proofTile = g.mask[22] == 9 && g.proof[22] && g.left == 14 && g.phase == LoopRail.P_PROVE;
        PlayCheck.key(g, '5', Game.FIRE); // 5 on a tile of the proof takes it back
        boolean tookBack = g.mask[22] == 0 && g.left == 15;
        PlayCheck.key(g, '0', 0);
        PlayCheck.key(g, '0', 0);
        boolean gaveUp = g.phase == LoopRail.P_DONE && g.winner == 1 && g.why == LoopRail.W_FAILED;
        ok(botCalls && proofTile && tookBack && gaveUp, "    못 닫는 판에서 상대가 불가능을 말하면 내가 닫아 보여야 한다: 놓은 타일은 5 로 다시 집고, 0 두 번으로 포기하면 상대가 이긴다");
        g = at(-1, Game.NORMAL, 1);
        down(g, 16, 5);
        g.startTurn();
        until(g, LoopRail.P_PROVE);
        for (int i = 0; i < LoopRail.PROVE_T - 1; i++) PlayCheck.turn(g);
        boolean still = g.phase == LoopRail.P_PROVE;
        PlayCheck.turn(g);
        ok(still && g.phase == LoopRail.P_DONE && g.winner == 1 && g.why == LoopRail.W_FAILED, "    닫아 보이는 시간 120초가 지나면 말한 쪽이 이긴다");
        g = at(-1, Game.NORMAL, 0);
        g.call(1); // as if the bot had called a board that can be closed
        until(g, LoopRail.P_PROVE);
        for (int i = 5; i >= 0; i--) press(g, SIX[i], WAYS[i]); // six tiles in one go, not in a line: a proof takes as many as it takes
        ok(g.phase == LoopRail.P_DONE && g.winner == 0 && g.why == LoopRail.W_PROVED && g.laid[0] == 6, "    닫을 수 있는 판에서 불가능을 들으면 한 번에 여섯 개를 놓아 고리를 닫아 보이고 내가 이긴다");
        g = at(-1, Game.NORMAL, 0);
        g.startTurn();
        press(g, 16, 12);
        PlayCheck.key(g, '0', 0);
        PlayCheck.key(g, '0', 0);
        ok(g.phase == LoopRail.P_TURN && g.caller < 0 && g.msg == LoopRail.M_LATE, "    타일을 놓은 차례에는 불가능을 말할 수 없다 (차례 처음에만)");
        g = at(-1, Game.NORMAL, 0);
        g.left = 1; // the fifteen others are down somewhere: only the count matters here
        g.startTurn();
        press(g, 16, 12);
        ok(g.phase == LoopRail.P_DONE && g.left == 0 && g.winner == 1 && g.why == LoopRail.W_OUT, "    열여섯째 타일을 놓고도 고리가 안 닫히면 마지막에 놓은 쪽이 진다 (내가 놓았고 상대가 이겼다)");

        // (4) Boards that can be closed and boards that cannot, two of each (and one more).
        int big = LoopRail.BUDGET[Game.HARD];
        g = at(Game.HARD, Game.HARD, 0);
        String a1 = asked(g, big);
        boolean y1 = g.verdict == LoopRail.YES && g.solM == 6;
        g = at(Game.HARD, Game.HARD, 0);
        down(g, 3, 10); // a straight tile on the top edge, two rows over the 역: the loop has to go up and through it
        String a2 = asked(g, big);
        boolean y2 = g.verdict == LoopRail.YES && g.solM > 6;
        for (int i = 0; i < g.solN; i++) g.mask[g.solAt[i]] = g.solMask[g.solAt[i]];
        y2 &= LoopRail.complete(g.mask, 14, 15);
        ok(y1 && y2, "(4) 닫을 수 있는 판 둘: 역만 있는 판은 " + a1 + ", 맨 윗줄 3번에 곧은 타일이 있는 판은 " + a2 + " 이고 찾은 타일을 다 놓으면 완성이다");
        g = at(Game.HARD, Game.HARD, 0);
        down(g, 0, 9); // in the corner, pointing off the board both ways
        String n1 = asked(g, big);
        boolean x1 = g.verdict == LoopRail.NO;
        g = at(Game.HARD, Game.HARD, 0);
        g.left = 5; // the board of the 역 alone needs six
        String n2 = asked(g, big);
        boolean x2 = g.verdict == LoopRail.NO && g.spent > 0;
        g = at(Game.HARD, Game.HARD, 0);
        for (int i = 0; i < 4; i++) down(g, ring[i], ringWays[i]);
        String n3 = asked(g, big);
        ok(x1 && x2 && g.verdict == LoopRail.NO, "    못 닫는 판 셋: 구석에서 판 밖을 보는 타일은 " + n1 + ", 타일이 다섯 개뿐인 판은 " + n2 + ", 역 없이 저 혼자 닫힌 고리가 있는 판은 " + n3);
        // every bot closes at once what two tiles in a line close
        String shut = "";
        for (int lv = 0; lv < 3; lv++) {
            g = at(-1, lv, 1);
            for (int i = 0; i < 4; i++) down(g, SIX[i], WAYS[i]);
            g.startTurn();
            until(g, LoopRail.P_END);
            shut += g.winner == 1 && g.why == LoopRail.W_LOOP && g.laid[1] == 2 ? "닫" : "X";
        }
        ok(shut.equals("닫닫닫"), "    쉬움, 보통, 어려움 모두 한 줄의 두 타일로 닫히는 판은 그 차례에 닫는다: " + shut);

        // (5) The budget: a search that runs out answers 모른다 and the round goes on; no think() does more than SLICE.
        String line = series(Game.HARD, Game.EASY);
        boolean again = line.equals(series(Game.HARD, Game.EASY));
        String ee = series(Game.EASY, Game.EASY);
        int ran = 0, spent = 0, went = 0;
        for (int seed = 1; seed <= 100 && ran == 0; seed++) {
            g = game(seed, Game.EASY, Game.EASY);
            for (int t = 0; t < 100000 && !g.over && ran == 0; t++) {
                if (!g.busy) {
                    PlayCheck.tick(g);
                    continue;
                }
                int was = g.left;
                while (!PlayCheck.think(g)) {}
                g.busy = false;
                if (g.verdict != LoopRail.UNKNOWN) continue;
                ran = seed;
                spent = g.spent;
                int mover = g.turn;
                boolean laying = g.phase == LoopRail.P_LAY && g.pn == 1;
                until(g, LoopRail.P_TURN);
                went = laying && g.left == was - 1 && g.turn == 1 - mover ? 1 : 0;
            }
        }
        ok(ran > 0 && spent == LoopRail.BUDGET[Game.EASY] && went == 1 && most <= LoopRail.SLICE,
            "(5) 예산 초과: 쉬움끼리 시드 " + ran + " 판에서 탐색이 예산 " + spent + "걸음을 다 쓰자 모른다로 답하고 타일 하나를 놓아 차례가 넘어갔다. think() 한 번의 일은 많아야 " + most + "걸음 (상한 " + LoopRail.SLICE + ")");

        // The clock, and the keys of the key list.
        g = at(-1, Game.EASY, 0);
        g.startTurn();
        for (int i = 0; i < LoopRail.TURN_T - 1; i++) PlayCheck.turn(g);
        boolean before = g.turn == 0 && g.left == 16;
        PlayCheck.turn(g);
        boolean auto = g.turn == 1 && g.left == 15 && g.mask[8] == 10; // 8 is the first empty square beside a tile (over the 역), and the tile in hand lies flat
        g = at(-1, Game.EASY, 0);
        g.startTurn();
        press(g, 16, 12);
        for (int i = 0; i < LoopRail.TURN_T; i++) PlayCheck.turn(g);
        ok(before && auto && g.turn == 1 && g.left == 15, "    차례 60초: 아무것도 안 놓았으면 든 타일 하나가 맞닿는 첫 빈칸(8번)에 놓이고, 놓은 것이 있으면 차례만 넘어간다");
        int longest = 0;
        boolean ended = true;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, Game.NORMAL);
            int t = 0;
            for (; t < 20000 && !g.over; t++) {
                if (!g.busy && t % 15 == 0) PlayCheck.key(g, '0', 0);
                PlayCheck.turn(g);
            }
            ended &= g.over;
            longest = Math.max(longest, t);
        }
        ok(ended, "    0 만 눌러도 판이 끝난다: 보통 상대 20판 모두, 가장 긴 판 " + longest + "틱");

        ok(again, "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 대 봇 100판이 빌드마다 같다: " + line);
        ok(fouls == 0, "    봇이 놓은 타일은 모두 사람과 같은 규칙을 지났다 (어긴 타일 " + fouls + "개)");
        System.out.println("     " + ee);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 99승 1패, 먼저 놓는 쪽 46승, 고리를 닫아 끝난 판 5, 불가능 95번 (맞음 95번), 타일이 떨어진 판 0, 놓인 타일 평균 6.1개, 모른다 29번 (물음 619번), 한 판 112틱";
}
