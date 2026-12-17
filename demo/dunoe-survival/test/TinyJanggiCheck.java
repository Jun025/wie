/*
 * 꼬마 장기 (G29): the rules the plan lists, checked on the game itself, and 100 seeded matches of
 * bot against bot whose outcome is pinned. Run by the build; a FAIL fails it.
 * Squares are numbered y * 3 + x from the top left (the person's land is the bottom row, 9 10 11).
 */
public class TinyJanggiCheck {
    static int bad;
    static final int K = TinyJanggi.KING, S = TinyJanggi.STRAIGHT, D = TinyJanggi.DIAG, P = TinyJanggi.PAWN, B = TinyJanggi.BIG;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static TinyJanggi game(long seed, int me, int other) {
        TinyJanggi g = new TinyJanggi();
        g.start(seed, new int[] {me, other});
        return g;
    }

    /** The squares side u's moves from `from` (a square, or 12 + a piece in hand) go to, on board b with h in hand. */
    static String goes(int[] b, int[][] h, int u, int from) {
        int[] out = new int[64];
        int n = TinyJanggi.gen(b, h, u, out);
        boolean[] hit = new boolean[TinyJanggi.N];
        for (int i = 0; i < n; i++) if ((out[i] & 15) == from) hit[out[i] >> 4] = true;
        String s = "";
        for (int i = 0; i < TinyJanggi.N; i++) if (hit[i]) s += (s.length() > 0 ? " " : "") + i;
        return s;
    }

    /** Where a lone piece of side u on sq steps, with its own pieces on own and the other side's on foe. */
    static void moves(String what, int u, int piece, int sq, int[] own, int[] foe, String want) {
        int[] b = new int[TinyJanggi.N];
        b[sq] = 1 + u * 5 + piece;
        for (int i = 0; i < own.length; i++) b[own[i]] = 1 + u * 5 + S;
        for (int i = 0; i < foe.length; i++) b[foe[i]] = 1 + (1 - u) * 5 + S;
        String got = goes(b, new int[2][4], u, sq);
        ok(got.equals(want), "(1) " + what + ": " + (got.length() == 0 ? "갈 곳 없음" : got));
    }

    /**
     * A round under way with only these pieces on the board (each {side, piece, square}) and these in hand
     * ({side, piece} each, or null), side `to` to move.
     */
    static TinyJanggi at(int me, int other, int to, int[][] pieces, int[][] held) {
        TinyJanggi g = game(7, me, other);
        for (int i = 0; i < TinyJanggi.N; i++) g.board[i] = 0;
        for (int i = 0; i < pieces.length; i++) g.board[pieces[i][2]] = 1 + pieces[i][0] * 5 + pieces[i][1];
        for (int i = 0; held != null && i < held.length; i++) g.hand[held[i][0]][held[i][1]]++;
        g.turn = to;
        g.startTurn();
        return g;
    }

    static void go(TinyJanggi g, int turns) {
        for (int i = 0; i < turns; i++) PlayCheck.turn(g);
    }

    /** The person picks up what is on `from` and puts it on `to`, with the keys. */
    static void move(TinyJanggi g, int from, int to) {
        g.cur = from;
        PlayCheck.key(g, '5', Game.FIRE);
        g.cur = to;
        PlayCheck.key(g, '5', Game.FIRE);
    }

    /** Side s plays from -> to, and the move is shown to its end: the next turn has begun, or the round is over. */
    static void play(TinyJanggi g, int s, int from, int to) {
        g.play(s, from | to << 4);
        go(g, TinyJanggi.MOVED_T);
    }

    static int sets, firstWins, secondWins, movesAll, maxNodes, botMoves;
    static long nodesAll;
    static final int[] how = new int[7];
    static boolean shape;

    /** 100 matches, seat 0 at level a against seat 1 at level b: the line the build prints. */
    static String series(int a, int b) {
        int win = 0, lose = 0;
        sets = firstWins = secondWins = movesAll = maxNodes = botMoves = 0;
        nodesAll = 0;
        shape = true;
        for (int i = 0; i < how.length; i++) how[i] = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TinyJanggi g = game(seed, a, b);
            int was = g.first;
            while (!g.over) {
                int before = g.phase, m = g.moves;
                PlayCheck.turn(g);
                if (g.moves > m && g.bot[g.turn] > Game.EASY) {
                    botMoves++;
                    nodesAll += g.nodes;
                    maxNodes = Math.max(maxNodes, g.nodes);
                }
                if (g.phase != TinyJanggi.P_ROUND || before == TinyJanggi.P_ROUND) continue;
                sets++;
                movesAll += g.moves;
                how[g.why]++;
                if (g.roundWin == g.first) firstWins++;
                else if (g.roundWin >= 0) secondWins++;
                shape &= g.first == (g.set % 2 == 1 ? was : 1 - was); // who moves first changes every round
            }
            shape &= g.set <= TinyJanggi.SETS && (g.set == TinyJanggi.SETS || g.wins[0] == 2 || g.wins[1] == 2) && g.wins[0] + g.wins[1] <= g.set;
            if (g.wins[0] > g.wins[1]) win++;
            else if (g.wins[0] < g.wins[1]) lose++;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 " + sets / 100 + "." + sets % 100 / 10
            + sets % 10 + "세트, 세트마다 평균 " + movesAll / sets + "." + movesAll * 10 / sets % 10 + "수, 비긴 세트 " + (how[TinyJanggi.D_SAME] + how[TinyJanggi.D_QUIET]);
    }

    /** The last series by who moved first, by how the rounds ended, and by the positions the bots read. */
    static String sides() {
        return "선 " + firstWins + "승 후 " + secondWins + "승 (세트 " + sets + "개), 임금 잡기 " + how[TinyJanggi.W_TAKE] + " 버티기 " + how[TinyJanggi.W_STAY] + " 같은 모양 세 번 "
            + how[TinyJanggi.D_SAME] + " 100수 " + how[TinyJanggi.D_QUIET] + ", 한 수에 본 자리 평균 " + (botMoves == 0 ? 0 : nodesAll / botMoves) + " 최대 " + maxNodes;
    }

    public static void main(String[] args) {
        int[] none = {};
        game(1, Game.EASY, Game.EASY); // builds the move tables
        moves("임금은 여덟 방향 한 칸", 0, K, 4, none, none, "0 1 2 3 5 6 7 8");
        moves("곧은 말은 앞뒤와 양옆 한 칸", 0, S, 4, none, none, "1 3 5 7");
        moves("빗긴 말은 대각선 한 칸", 0, D, 4, none, none, "0 2 6 8");
        moves("앞 말은 앞으로 한 칸 (아래쪽 자리의 앞은 위)", 0, P, 4, none, none, "1");
        moves("앞 말은 앞으로 한 칸 (위쪽 자리의 앞은 아래)", 1, P, 4, none, none, "7");
        moves("큰 말은 뒤 대각선 둘을 뺀 여섯 방향 (아래쪽 자리)", 0, B, 4, none, none, "0 1 2 3 5 7");
        moves("큰 말은 뒤 대각선 둘을 뺀 여섯 방향 (위쪽 자리)", 1, B, 7, none, none, "4 6 8 9 10 11");
        moves("판 밖으로 못 나간다 (왼쪽 아래 구석의 임금)", 0, K, 9, none, none, "6 7 10");
        moves("끝 줄에 선 앞 말은 갈 곳이 없다", 0, P, 1, none, none, "");
        moves("내 말이 있는 칸은 못 가고 상대 말이 있는 칸은 간다", 0, S, 4, new int[] {1}, new int[] {5}, "3 5 7");
        TinyJanggi g = game(3, Game.EASY, Game.EASY);
        String start = "";
        for (int i = 0; i < TinyJanggi.N; i++) start += g.board[i] == 0 ? "." : TinyJanggi.LETTER[(g.board[i] - 1) % 5];
        boolean mirrored = true;
        for (int i = 0; i < TinyJanggi.N; i++) mirrored &= g.board[i] == 0 ? g.board[11 - i] == 0 : g.board[11 - i] == (g.board[i] > 5 ? g.board[i] - 5 : g.board[i] + 5);
        ok(start.equals("곧임빗.앞..앞.빗임곧") && mirrored, "    처음 자리: 임금이 내 땅 가운데, 곧은 말이 오른쪽, 빗긴 말이 왼쪽, 앞 말이 임금 앞이고 두 쪽이 마주 본다: " + start);

        // (2) A piece in hand: not onto a piece, not into the other side's land.
        int[][] kings = {{0, K, 10}, {1, K, 1}};
        g = at(-1, Game.EASY, 0, kings, new int[][] {{0, P}});
        String mine = goes(g.board, g.hand, 0, 12 + P);
        g.hand[1][S]++;
        String theirs = goes(g.board, g.hand, 1, 12 + S);
        g.hand[1][S]--;
        ok(mine.equals("3 4 5 6 7 8 9 11") && theirs.equals("0 2 3 4 5 6 7 8"),
            "(2) 내려놓기 금지 칸: 말이 있는 칸과 상대 땅에는 못 놓는다 (아래쪽 자리가 놓을 수 있는 칸 " + mine + ", 위쪽 자리 " + theirs + ")");
        PlayCheck.key(g, '*', 0);
        boolean picked = g.sel == 12 + P;
        g.cur = 2;
        PlayCheck.key(g, '5', Game.FIRE); // the other side's land
        boolean land = g.phase == TinyJanggi.P_TURN && g.hand[0][P] == 1 && g.board[2] == 0;
        PlayCheck.key(g, '*', 0);
        g.cur = 1;
        PlayCheck.key(g, '5', Game.FIRE); // a square with a piece on it
        boolean taken = g.phase == TinyJanggi.P_TURN && g.hand[0][P] == 1 && g.board[1] == 6;
        PlayCheck.key(g, '*', 0);
        g.cur = 4;
        PlayCheck.key(g, '5', Game.FIRE);
        ok(picked && land && taken && g.phase == TinyJanggi.P_MOVED && g.hand[0][P] == 0 && g.board[4] == 1 + P && !g.took,
            "(2) 판에서: * 로 고른 앞 말이 상대 땅(2번 칸)과 말이 있는 칸(1번 칸)에는 안 놓이고 4번 칸에는 놓인다. 놓은 말은 앞 말 그대로다");

        // (3) The 앞 말 turns over on stepping into the other land; taken, it is held as an 앞 말.
        g = at(-1, Game.EASY, 0, new int[][] {{0, K, 9}, {0, P, 4}, {1, K, 8}, {1, S, 0}}, null);
        PlayCheck.key(g, '#', 0); // nothing can be taken, so # picks up the first piece that moves: the 앞 말 on 4
        boolean first = g.sel == 4 && g.cur == 4;
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean grew = g.board[1] == 1 + B && g.grew && g.board[4] == 0;
        go(g, TinyJanggi.MOVED_T + 1); // 쉬움 takes what it can: the 큰 말, with the 곧은 말 beside it
        ok(first && grew && g.took && g.board[1] == 6 + S && g.hand[1][P] == 1 && g.hand[1][S] == 0,
            "(3) 뒤집힘: 4번 칸의 앞 말이 상대 땅(1번 칸)에 들어가 큰 말이 됐고, 그 큰 말을 잡은 쪽은 앞 말 " + g.hand[1][P] + "개를 쥔다 (큰 말로 쥐지 않는다)");
        int[] b = new int[TinyJanggi.N];
        int[][] h = new int[2][4];
        b[7] = 1 + B;
        b[3] = 6 + P;
        int u1 = TinyJanggi.make(b, h, 0, 7 | 4 << 4), u2 = TinyJanggi.make(b, h, 1, 3 | 6 << 4);
        boolean stays = b[4] == 1 + B && b[6] == 6 + P && u1 == 0 && u2 == 0;
        int u3 = TinyJanggi.make(b, h, 1, 6 | 9 << 4);
        boolean down = b[9] == 6 + B && u3 == 16;
        TinyJanggi.unmake(b, h, 1, 6 | 9 << 4, u3);
        ok(stays && down && b[6] == 6 + P && b[9] == 0, "    큰 말은 움직여도 큰 말이고, 상대 땅 밖을 걷는 앞 말은 그대로다. 위쪽 자리의 앞 말은 맨 아랫줄에서 뒤집힌다 (무르면 앞 말로 돌아온다)");

        // (4) The 임금 in the other land: taken at once it is lost, left a turn it wins.
        g = at(-1, Game.EASY, 0, new int[][] {{0, K, 4}, {1, K, 8}, {1, S, 0}}, null);
        move(g, 4, 1);
        boolean entered = g.board[1] == 1 + K && g.phase == TinyJanggi.P_MOVED;
        go(g, 2 * TinyJanggi.MOVED_T + 1);
        boolean lost = g.phase == TinyJanggi.P_ROUND && g.roundWin == 1 && g.why == TinyJanggi.W_TAKE && g.wins[1] == 1;
        g = at(-1, Game.EASY, 0, new int[][] {{0, K, 4}, {1, K, 8}, {1, S, 11}}, null);
        move(g, 4, 1);
        go(g, TinyJanggi.MOVED_T);
        boolean waits = g.phase == TinyJanggi.P_TURN && g.turn == 1 && g.wins[0] == 0; // entering is not yet winning
        go(g, 1 + TinyJanggi.MOVED_T);
        ok(entered && lost && waits && g.phase == TinyJanggi.P_ROUND && g.roundWin == 0 && g.why == TinyJanggi.W_STAY && g.wins[0] == 1,
            "(4) 임금이 상대 땅에 들어간 직후 잡히면 그 판을 지고(곁의 곧은 말이 잡았다), 상대가 못 잡고 한 차례가 지나면 내 차례가 오는 순간 이긴다 (들어간 순간에는 아직 승패가 없다)");
        g = at(-1, Game.EASY, 0, new int[][] {{0, K, 3}, {0, S, 10}, {1, K, 11}}, null);
        move(g, 3, 6);
        go(g, TinyJanggi.MOVED_T);
        boolean theirWin = g.phase == TinyJanggi.P_ROUND && g.roundWin == 1 && g.why == TinyJanggi.W_STAY;
        g = at(-1, Game.EASY, 0, new int[][] {{0, K, 3}, {0, S, 10}, {1, K, 11}}, null);
        move(g, 10, 11);
        go(g, TinyJanggi.MOVED_T);
        ok(theirWin && g.phase == TinyJanggi.P_ROUND && g.roundWin == 0 && g.why == TinyJanggi.W_TAKE && g.hand[0][K] == 0,
            "    상대 임금도 같다: 내 땅에 들어온 임금을 내버려 두면 상대가 이기고, 잡으면 내가 이긴다");

        // (5) The same position for the third time draws the round.
        g = at(-1, -1, 0, kings, null);
        int[][] loop = {{0, 10, 9}, {1, 1, 0}, {0, 9, 10}, {1, 0, 1}};
        for (int i = 0; i < 7; i++) play(g, loop[i % 4][0], loop[i % 4][1], loop[i % 4][2]);
        boolean on = g.phase == TinyJanggi.P_TURN && g.moves == 7;
        play(g, 1, 0, 1);
        ok(on && g.phase == TinyJanggi.P_ROUND && g.roundWin == -1 && g.why == TinyJanggi.D_SAME && g.wins[0] == 0 && g.wins[1] == 0,
            "(5) 같은 모양 세 번 비김: 두 임금이 오가서 처음 모양이 두 번째로 나온 4수째와 7수째까지는 이어지고, 세 번째로 나온 " + g.moves + "수째에 승자 없이 판이 끝났다");
        g = at(-1, -1, 0, new int[][] {{0, K, 10}, {0, S, 6}, {1, K, 1}, {1, P, 3}}, null);
        g.quiet = 98;
        play(g, 0, 10, 9);
        boolean ninety = g.phase == TinyJanggi.P_TURN && g.quiet == 99;
        play(g, 1, 1, 0);
        boolean hundred = g.phase == TinyJanggi.P_ROUND && g.roundWin == -1 && g.why == TinyJanggi.D_QUIET;
        g = at(-1, -1, 0, new int[][] {{0, K, 10}, {0, S, 6}, {1, K, 1}, {1, P, 3}}, null);
        g.quiet = 99;
        play(g, 0, 6, 3);
        ok(ninety && hundred && g.phase == TinyJanggi.P_TURN && g.quiet == 0 && g.hand[0][P] == 1,
            "    100수 동안 잡기가 없으면 비긴다: 99수째에는 이어지고 100수째에 비겼다. 100수째가 잡는 수이면 세기가 0 으로 돌아가 이어진다");

        // The clock, a side with no move, and the keys: # alone must be able to finish a match.
        g = at(-1, Game.EASY, 0, kings, null);
        go(g, TinyJanggi.TURN_T - 1);
        boolean still = g.phase == TinyJanggi.P_TURN;
        go(g, 1);
        ok(still && g.phase == TinyJanggi.P_ROUND && g.roundWin == 1 && g.why == TinyJanggi.W_TIME, "    차례 30초: 299틱까지는 내 차례이고 300틱째에 시간을 넘겨 그 판을 진다");
        g = at(-1, Game.EASY, 0, new int[][] {{0, K, 9}, {0, P, 0}, {0, P, 3}, {0, P, 6}, {0, P, 1}, {0, P, 4}, {0, P, 7}, {0, P, 10}, {1, K, 2}}, null);
        ok(g.phase == TinyJanggi.P_ROUND && g.roundWin == 1 && g.why == TinyJanggi.W_STUCK && g.nlm == 0, "    둘 수 있는 수가 하나도 없는 쪽은 그 판을 진다 (임금이 제 앞 말들에 갇힌 모양)");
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

        // The bots: every level takes the 임금 when it can; the two that read ahead do not leave their own to be taken.
        String takes = "", hangs = "";
        for (int level = Game.EASY; level <= Game.HARD; level++) {
            int took = 0, hung = 0;
            for (int seed = 1; seed <= 20; seed++) {
                g = game(seed, -1, level);
                for (int i = 0; i < TinyJanggi.N; i++) g.board[i] = 0;
                g.board[4] = 1 + K;
                g.board[10] = 1 + P;
                g.board[1] = 6 + K;
                g.board[3] = 6 + D;
                g.turn = 1;
                g.startTurn();
                go(g, 1);
                if (g.kingTaken) took++;
                g = game(seed, -1, level);
                for (int i = 0; i < TinyJanggi.N; i++) g.board[i] = 0;
                g.board[10] = 1 + K;
                g.board[6] = 1 + S;
                g.board[8] = 1 + S;
                g.board[4] = 6 + K;
                g.board[1] = 6 + D;
                g.turn = 1;
                g.startTurn();
                go(g, 1);
                int[] out = new int[64];
                int n = TinyJanggi.gen(g.board, g.hand, 0, out), k = TinyJanggi.king(g.board, 1);
                for (int i = 0; i < n; i++) {
                    if (out[i] >> 4 != k) continue;
                    hung++;
                    break;
                }
            }
            takes += (level > 0 ? " " : "") + took;
            hangs += (level > 0 ? " " : "") + hung;
        }
        ok(takes.equals("20 20 20") && hangs.endsWith(" 0 0") && !hangs.startsWith("0 "),
            "    봇 3단계: 임금을 잡을 수 있으면 셋 다 잡는다 (20판 가운데 " + takes + "). 임금이 다음 수에 잡히는 자리로 간 판은 쉬움 보통 어려움이 " + hangs + " (앞수를 읽는 둘은 0)");
        g = game(5, Game.HARD, Game.HARD);
        int calls = 0, most = 0, mostCalls = 0;
        while (!g.over) {
            if (!g.busy) {
                PlayCheck.tick(g);
                continue;
            }
            calls = 0;
            do calls++; while (!PlayCheck.think(g));
            g.busy = false;
            if (g.nodes > most) {
                most = g.nodes;
                mostCalls = calls;
            }
        }
        ok(mostCalls == most + 2 && most <= TinyJanggi.BUDGET[Game.HARD] && TinyJanggi.STEPS == 1,
            "    봇의 계산은 think() 한 번에 자리 하나다: 어려움끼리 한 판에서 가장 오래 읽은 수가 자리 " + most + "개를 think() " + mostCalls + "번에 봤다 (한 수의 상한 " + TinyJanggi.BUDGET[Game.HARD] + "자리)");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(shape, "    세 판 중 두 판 먼저: 100판 모두 한쪽이 두 판을 이기거나 세 판째에 끝났고, 먼저 두는 쪽이 판마다 바뀌었다");
        ok(line.equals(PINNED), "    봇 대 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     어려움 대 쉬움의 세트: " + sides());
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     어려움 대 보통의 세트: " + sides());
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     보통 대 보통의 세트: " + sides());
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 100승 0패 0무, 한 판에 평균 2.00세트, 세트마다 평균 7.6수, 비긴 세트 0";
}
