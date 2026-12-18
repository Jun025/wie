/*
 * 짝 잇기 (G18): the rules the plan lists, checked on the game itself, and 100 seeded rounds
 * of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class LinkPairsCheck {
    static int bad;
    static final int YES = LinkPairs.YES, NO = LinkPairs.NO, UNKNOWN = LinkPairs.UNKNOWN;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A board of the level's size: '.' is empty, a letter a piece of that colour (a = 1). Seat 0 is `me`, seat 1 a bot of the level. */
    static LinkPairs board(int level, int me, String... rows) {
        LinkPairs g = new LinkPairs();
        g.start(1, new int[] {me, level});
        for (int i = 0; i < g.n * g.n; i++) {
            char ch = rows[i / g.n].charAt(i % g.n);
            if (ch == '.') continue;
            g.placed = g.firstColor = 0;
            g.put(i, ch - 'a' + 1);
        }
        g.placed = g.firstColor = 0;
        g.moves = 1;
        return g;
    }

    /** The same board with the person about to draw (the bot called). */
    static LinkPairs drawing(String... rows) {
        LinkPairs g = board(Game.EASY, -1, rows);
        g.phase = LinkPairs.P_PROVE;
        g.prover = g.last = 0;
        g.caller = 1;
        g.showing = 2;
        g.clock(LinkPairs.PROVE_T);
        return g;
    }

    /** Keys: R D L U move, 5 is 5, * is *. */
    static void press(LinkPairs g, String keys) {
        for (int i = 0; i < keys.length(); i++) {
            char k = keys.charAt(i);
            if (k == '*') PlayCheck.key(g, '*', 0);
            else PlayCheck.key(g, 0, k == 'R' ? Game.RIGHT : k == 'D' ? Game.DOWN : k == 'L' ? Game.LEFT : k == 'U' ? Game.UP : Game.FIRE);
        }
    }

    /**
     * What is wrong with the certificate as a set of paths for the board, or null: every colour
     * on the board has a path from its first piece, six cells or more, each step to the next
     * cell over, through empty cells only, to its twin (a pair) or to an empty cell (a single
     * piece), and no cell is on two paths.
     */
    static String flaw(LinkPairs g) {
        boolean[] used = new boolean[g.n * g.n];
        for (int c = 1; c <= g.colors; c++) {
            if (g.at[2 * c] < 0) continue;
            int len = g.clen[c];
            int[] p = g.cpath[c];
            boolean pair = g.left[c] == 0;
            if (len < LinkPairs.MIN) return "colour " + c + " has " + len + " cells";
            if (p[0] != g.at[2 * c] || pair && p[len - 1] != g.at[2 * c + 1]) return "colour " + c + " does not run piece to piece";
            for (int i = 0; i < len; i++) {
                if (used[p[i]]) return "cell " + p[i] + " is on two paths";
                used[p[i]] = true;
                if (i > 0 && g.md(p[i - 1], p[i]) != 1) return "colour " + c + " jumps";
                boolean end = i == 0 || pair && i == len - 1;
                if (end ? g.cell[p[i]] != c : g.cell[p[i]] != 0) return "colour " + c + " runs through a piece";
                if (g.own[p[i]] != c) return "own does not match the path";
            }
        }
        return null;
    }

    static int work;

    static int solve(LinkPairs g, int limit) {
        int before = g.spent;
        int v = g.solve(limit);
        work = g.spent - before;
        return v;
    }

    /** One game of bots to its end, one think() at a time; returns the most work a single think() did. */
    static int play(LinkPairs g, int[] tally) {
        int most = 0, lastPhase = g.phase;
        while (!g.over) {
            if (g.busy) {
                int job = g.spent;
                for (boolean done = false; !done; ) {
                    int before = g.spent;
                    done = PlayCheck.think(g);
                    most = Math.max(most, g.spent - before);
                }
                g.busy = false;
                tally[6] = Math.max(tally[6], g.spent - job);
                // Whenever a bot holds a certificate it must be a true one.
                if (g.verdict == YES && flaw(g) != null) tally[5]++;
            } else {
                PlayCheck.tick(g);
                tally[7]++;
            }
            if (g.phase != lastPhase && g.phase == LinkPairs.P_REST) {
                tally[0]++;
                for (int i = 0; i < g.n * g.n; i++) if (g.cell[i] != 0) tally[1]++;
                if (g.called) tally[2]++;
                if (g.called && g.winner == g.caller) tally[3]++;
                if (g.why == LinkPairs.W_DRAWN) tally[4]++;
            }
            lastPhase = g.phase;
        }
        return most;
    }

    /**
     * Rounds won out of 100 by a person who lays every piece on a random empty cell, never
     * calls and gives up every drawing: what a bot that only called what it is sure of would
     * lose to, by laying last on a board nobody can join.
     */
    static int blind(int level) {
        int won = 0;
        for (int seed = 1; seed <= 100; seed++) {
            LinkPairs g = new LinkPairs();
            g.start(seed, new int[] {-1, level});
            java.util.Random r = new java.util.Random(seed * 31);
            while (!g.over) {
                if (!g.busy && g.phase == LinkPairs.P_PLACE && g.turn == 0) {
                    do g.cur = r.nextInt(g.n * g.n);
                    while (g.cell[g.cur] != 0);
                    PlayCheck.key(g, 0, Game.FIRE);
                } else if (!g.busy && g.phase == LinkPairs.P_PROVE) {
                    PlayCheck.key(g, 0, Game.SOFT);
                    PlayCheck.key(g, 0, Game.SOFT);
                } else {
                    PlayCheck.turn(g);
                }
            }
            if (g.pts[0] > g.pts[1]) won++;
        }
        return won;
    }

    static int slice, flaws;

    static String series(int a, int b) {
        int[] t = new int[8];
        int won = 0;
        for (int seed = 1; seed <= 100; seed++) {
            LinkPairs g = new LinkPairs();
            g.start(seed, new int[] {a, b});
            slice = Math.max(slice, play(g, t));
            if (g.pts[0] > g.pts[1]) won++;
        }
        flaws += t[5];
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: 앞자리 " + won + "승, 판 " + t[0] + "개에 말 평균 " + t[1] / t[0] + "개, 불가능 " + t[2] + "번 (맞음 " + t[3]
            + "번), 길을 다 그린 판 " + t[4] + "개, 한 번의 봇 계산은 많아야 " + t[6] + "걸음, 한 게임 " + t[7] / 100 + "틱";
    }

    public static void main(String[] args) {
        // (1) A path shorter than six cells is refused.
        LinkPairs g = drawing("a.a...", "......", "......", "...b..", "......", "......");
        g.cur = 0;
        press(g, "5DRRU");
        ok(!g.fin[1] && g.mlen[1] == 4 && g.msg == LinkPairs.M_SHORT && g.drawing == 1, "(1) 6칸 미만 경로 거부: 짝에 다섯 칸으로 닿으면 안 이어지고 길은 네 칸 그대로다");
        press(g, "RUL");
        ok(g.fin[1] && g.mlen[1] == 7 && g.drawing == 0 && g.phase == LinkPairs.P_PROVE, "(1) 돌아서 일곱 칸으로 닿으면 이어진다");
        g.cur = 21;
        press(g, "5DDLL5");
        ok(!g.fin[2] && g.mlen[2] == 5 && g.msg == LinkPairs.M_SHORT, "(1) 짝 없는 말의 길도 다섯 칸에서는 못 끝낸다");
        press(g, "L5");
        ok(g.fin[2] && g.phase == LinkPairs.P_REST && g.winner == 0 && g.why == LinkPairs.W_DRAWN && g.pts[0] == 1,
            "(1) 여섯 칸에서 5 로 끝내면 이어지고, 판 위의 색을 다 이으면 그린 쪽이 1점");
        g = drawing("aa....", "......", "......", "......", "......", "......");
        g.cur = 0;
        press(g, "5R");
        boolean two = !g.fin[1] && g.mlen[1] == 1;
        press(g, "DDRUU");
        ok(two && g.fin[1] && g.mlen[1] == 6, "(1) 붙어 있는 짝: 바로 닿는 두 칸은 거부, 돌아서 딱 여섯 칸은 이어진다");

        // (2) No two paths on one cell, and no path through a piece.
        g = drawing("a....a", "b....b", "......", "......", "......", "......");
        g.cur = 0;
        press(g, "5RRRRR");
        boolean first = g.fin[1] && g.mlen[1] == 6;
        g.cur = 6;
        press(g, "5U");
        boolean piece = g.mlen[2] == 1 && g.msg == LinkPairs.M_BLOCKED;
        press(g, "RU");
        ok(first && g.mlen[2] == 2 && g.msg == LinkPairs.M_BLOCKED && g.mine[1] == 1, "(2) 교차 거부: 다른 색의 길이 놓인 칸으로는 못 간다 (길은 두 칸 그대로)");
        ok(piece, "(2) 말 통과 불가: 다른 색 말이 있는 칸으로는 못 간다");
        press(g, "DRULL");
        ok(g.mlen[2] == 5 && g.mine[13] == 2 && g.msg == LinkPairs.M_BLOCKED, "(2) 제 길이 지나간 칸으로도 못 간다 (제 길과의 교차)");
        press(g, "*");
        ok(g.mlen[2] == 4 && g.mine[8] == 0, "    * 는 한 칸 되돌린다");
        press(g, "***");
        press(g, "RRRRR");
        ok(g.fin[2] && g.mlen[2] == 6 && g.phase == LinkPairs.P_REST && g.pts[0] == 1, "(2) 겹치지 않게 다시 그리면 이어진다");
        g = drawing("a....a", "b....b", "......", "......", "......", "......");
        g.cur = 0;
        press(g, "5RRRRR");
        g.cur = 3;
        press(g, "5");
        ok(!g.fin[1] && g.mlen[1] == 0 && g.mine[3] == 0 && g.mine[0] == 0, "    그린 길 위에서 5 를 누르면 그 길이 지워진다");

        // (3) The search on boards that can be joined and boards that cannot.
        g = board(Game.NORMAL, Game.NORMAL, "b.....a.", "e.......", "...d.b..", "c..h.ea.", "..d..g..", ".....f..", "........", "..c...f.");
        int v = solve(g, LinkPairs.FULL[Game.NORMAL]);
        ok(v == YES && flaw(g) == null, "(3) 해가 있는 판 1 (8x8, 짝 여섯과 말 둘): 이어진다, " + work + "걸음, 찾은 길이 규칙에 맞다" + (flaw(g) == null ? "" : " — " + flaw(g)));
        g = board(Game.HARD, Game.HARD, "..n..b....", "......a.mm", ".nb...e..e", "l.ia......", "...h..g..g", ".i.h...d..", "l....d...c", "j.......k.", "..j..f....",
            ".f...k.c..");
        v = solve(g, LinkPairs.FULL[Game.HARD]);
        ok(v == YES && flaw(g) == null, "(3) 해가 있는 판 2 (10x10, 짝 열넷): 이어진다, " + work + "걸음, 찾은 길이 규칙에 맞다" + (flaw(g) == null ? "" : " — " + flaw(g)));
        g = board(Game.EASY, Game.EASY, "ab....", "b.....", "......", "......", "......", "......");
        v = solve(g, LinkPairs.FULL[Game.EASY]);
        ok(v == NO && work < 20, "(3) 해가 없는 판 1 (구석 말이 두 말에 막혔다): 못 잇는다, " + work + "걸음");
        g = board(Game.EASY, Game.EASY, "a..b..", "..db..", "ccd...", "......", "......", "......");
        v = solve(g, LinkPairs.FULL[Game.EASY]);
        ok(v == NO && work < 20, "(3) 해가 없는 판 2 (말이 든 주머니에 빈칸이 넷뿐이다): 못 잇는다, " + work + "걸음");
        g = board(Game.NORMAL, Game.NORMAL, "e...b...", "...fb...", "ccdd....", "........", "........", "........", "........", "........");
        v = solve(g, LinkPairs.FULL[Game.NORMAL]);
        ok(v == NO, "(3) 해가 없는 판 3 (빈칸 여섯인 주머니에 짝 없는 말 둘, 하나씩은 되지만 둘은 안 된다): 못 잇는다, " + work + "걸음");
        g = board(Game.NORMAL, Game.NORMAL, "e...b...", "....b...", "ccdd....", "........", "........", "........", "........", "........");
        v = solve(g, LinkPairs.FULL[Game.NORMAL]);
        ok(v == YES && flaw(g) == null, "(3) 그 주머니에 말이 하나면 이어진다, " + work + "걸음");

        // (4) Past the budget the search stops with 모름; it never runs on.
        String[] tight = {"......n...", "...m..f...", ".l..fa....", "....e...a.", "..........", "dd.lk.e..b", ".jh...k...", ".j.g..h.bi", ".....cc...", "g......i.."};
        g = board(Game.HARD, Game.HARD, tight);
        v = solve(g, 3000);
        boolean stopped = v == UNKNOWN && work <= 3000 + 20 && !g.certOk;
        int spent = work;
        boolean bare = true;
        for (int i = 0; i < g.n * g.n; i++) bare &= g.own[i] == 0;
        v = solve(g, LinkPairs.FULL[Game.HARD]);
        ok(stopped && bare && v == YES && flaw(g) == null, "(4) 예산 초과 시 멈춤 없음: 3000걸음 예산에서는 " + spent + "걸음 만에 모름으로 끝나고 판에 길이 남지 않는다, 예산 40000 에서는 "
            + work + "걸음에 이어진다");

        // The certificate through a round: a call against a bot that holds one is answered by drawing it.
        g = new LinkPairs();
        g.start(5, new int[] {-1, Game.NORMAL});
        while (!(g.phase == LinkPairs.P_PLACE && g.turn == 0 && !g.busy && g.canCall())) {
            if (g.phase == LinkPairs.P_PLACE && g.turn == 0 && !g.busy) PlayCheck.key(g, 0, Game.FIRE);
            PlayCheck.turn(g);
        }
        PlayCheck.key(g, '0', 0);
        boolean armed = g.phase == LinkPairs.P_PLACE && g.arm > 0;
        PlayCheck.key(g, '0', 0);
        boolean showing = g.phase == LinkPairs.P_SHOW && g.prover == 1 && flaw(g) == null;
        while (g.phase == LinkPairs.P_SHOW) PlayCheck.turn(g);
        ok(armed && showing && g.pts[1] == 1 && g.why == LinkPairs.W_DRAWN, "    0 은 두 번 눌러야 불가능이다. 길을 아는 봇은 그 길을 그려 보이고 1점을 얻는다");
        g = new LinkPairs();
        g.start(5, new int[] {-1, Game.NORMAL});
        PlayCheck.key(g, '0', 0);
        PlayCheck.key(g, '0', 0);
        ok(g.phase == LinkPairs.P_PLACE && !g.called, "    판의 첫 차례에는 불가능을 말할 수 없다");
        g = board(Game.EASY, -1, "ab....", "b.....", "......", "......", "......", "......");
        g.turn = 1;
        g.last = 0;
        PlayCheck.turn(g);
        PlayCheck.turn(g);
        ok(g.called && g.caller == 1 && g.phase == LinkPairs.P_PROVE, "    못 잇는 판을 받은 쉬움 봇은 불가능을 말하고 사람이 그릴 차례가 된다");
        for (int i = 0; i < LinkPairs.PROVE_T; i++) PlayCheck.turn(g);
        ok(g.phase == LinkPairs.P_REST && g.winner == 1 && g.why == LinkPairs.W_TIME, "    3분(1800틱) 안에 못 그리면 말한 쪽이 1점");
        g = new LinkPairs();
        g.start(5, new int[] {-1, Game.NORMAL});
        while (!(g.phase == LinkPairs.P_PLACE && g.turn == 0 && !g.busy)) PlayCheck.turn(g);
        int down = -g.need;
        for (int i = 0; i < g.n * g.n; i++) if (g.cell[i] != 0) down--;
        for (int i = 0; i < LinkPairs.TURN_T; i++) PlayCheck.turn(g);
        for (int i = 0; i < g.n * g.n; i++) if (g.cell[i] != 0) down++;
        ok(down == 0 && g.turn == 1, "    차례 40초(400틱)가 지나면 남은 말이 아무 데나 놓이고 차례가 넘어간다");

        int lucky = blind(Game.NORMAL), luckier = blind(Game.HARD);
        ok(lucky <= 5 && luckier <= 5, "    아무 데나 놓기만 하고 선언도 증명도 안 하는 사람은 100판 중 보통에게 " + lucky + "판, 어려움에게 " + luckier + "판 이긴다 (쉬움에게는 " + blind(Game.EASY) + "판)");

        String line = series(Game.NORMAL, Game.NORMAL);
        ok(line.equals(series(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        ok(slice <= LinkPairs.SLICE + 13, "(4) 위 500판에서 think() 한 번은 많아야 " + slice + "걸음이다 (한 번에 " + LinkPairs.SLICE + "걸음, 마지막 걸음의 번짐 칸 세기까지)");
        ok(flaws == 0, "    위 500판에서 봇이 「이어진다」고 본 판의 길은 모두 규칙에 맞다");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "보통 대 보통 100판: 앞자리 53승, 판 492개에 말 평균 15개, 불가능 169번 (맞음 169번), 길을 다 그린 판 323개, 한 번의 봇 계산은 많아야 24603걸음, 한 게임 451틱";
}
