/*
 * 빛줄기 거울 (G31): the rules the plan lists, checked on the game itself, and 100 seeded rounds of bot
 * against bot whose outcome is pinned. Run by the build; a FAIL fails it.
 * Squares are numbered y * 8 + x from the top left (the person's side is the bottom). The ways a beam
 * runs and a face looks are 0 up, 1 right, 2 down, 3 left.
 */
public class BeamMirrorsCheck {
    static int bad;
    static final int E = BeamMirrors.EMIT, K = BeamMirrors.KING, SP = BeamMirrors.SPLIT, T = BeamMirrors.TRI, SQ = BeamMirrors.SQUARE;
    static final int[] hit = new int[16], path = new int[256], list = new int[100];

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static BeamMirrors game(long seed, int me, int other) {
        BeamMirrors g = new BeamMirrors();
        g.start(seed, new int[] {me, other});
        return g;
    }

    /** A board with these pieces only, each {x, y, kind, side, facing}. */
    static int[] board(int[][] pieces) {
        int[] b = new int[BeamMirrors.N];
        for (int i = 0; i < pieces.length; i++) b[pieces[i][1] * 8 + pieces[i][0]] = BeamMirrors.cell(pieces[i][2], pieces[i][3], pieces[i][4]);
        return b;
    }

    /** A round under way on that board, the person (side 0) to move. */
    static BeamMirrors at(int other, int[][] pieces) {
        BeamMirrors g = game(7, -1, other);
        System.arraycopy(board(pieces), 0, g.board, 0, BeamMirrors.N);
        for (int i = 0; i < pieces.length; i++) if (pieces[i][2] == E) g.emit[pieces[i][3]] = pieces[i][1] * 8 + pieces[i][0];
        g.turn = 0;
        g.csq = -1;
        g.startTurn();
        return g;
    }

    /** The squares the last fire() wrote to path, in the order the beam ran. */
    static String ran() {
        String s = "";
        for (int i = 0; i < BeamMirrors.np; i++) s += (i > 0 ? " " : "") + (path[i] & 63);
        return s;
    }

    /** A beam running the way d into a piece on (3, 3): the way it leaves, or X when the piece is struck. */
    static char meets(int kind, int facing, int d) {
        int ex = 3 - 2 * BeamMirrors.DX[d], ey = 3 - 2 * BeamMirrors.DY[d];
        int n = BeamMirrors.fire(board(new int[][] {{ex, ey, E, 0, d}, {3, 3, kind, 1, facing}}), ey * 8 + ex, hit, path, -1);
        for (int i = 0; i < BeamMirrors.np; i++) {
            if ((path[i] & 63) != 27) continue;
            int out = path[i] >> 8 & 15;
            return n == 1 && hit[0] == 27 && out == 0 ? 'X' : n == 0 && Integer.bitCount(out) == 1 ? (char) ('0' + Integer.numberOfTrailingZeros(out)) : '?';
        }
        return '?';
    }

    static String table(int kind) {
        String s = "";
        for (int o = 0; o < 4; o++) {
            s += o > 0 ? " " : "";
            for (int d = 0; d < 4; d++) s += meets(kind, o, d);
        }
        return s;
    }

    static void until(BeamMirrors g, int phase) {
        for (int i = 0; i < 3000 && g.phase != phase && !g.over; i++) PlayCheck.turn(g);
    }

    /** Runs to the end of the shot under way: the person to move again, the bot's job open, or the round decided. */
    static void shot(BeamMirrors g) {
        for (int i = 0; i < 3000 && (g.phase == BeamMirrors.P_BEAM || g.phase == BeamMirrors.P_HIT); i++) PlayCheck.turn(g);
    }

    /** Whether side u has a move on b whose shot strikes the other side's king (and not its own). */
    static boolean canWin(int[] b, int u, int from) {
        int n = BeamMirrors.gen(b, u, list);
        boolean can = false;
        for (int i = 0; i < n; i++) {
            BeamMirrors.make(b, list[i]);
            int h = BeamMirrors.fire(b, from, hit, null, -1);
            boolean own = false, other = false;
            for (int k = 0; k < h; k++) {
                if ((b[hit[k]] & 7) - 1 != K) continue;
                if ((b[hit[k]] >> 3 & 1) == u) own = true;
                else other = true;
            }
            can |= other && !own;
            BeamMirrors.unmake(b, list[i]);
        }
        return can;
    }

    static int rounds, ownKing, quietDraw, movesAll, jobs, nodesAll, nodesMax;

    /** 100 rounds, seat 0 at level a against seat 1 at level b: the line the build prints. */
    static String series(int a, int b) {
        int win = 0, lose = 0;
        rounds = ownKing = quietDraw = movesAll = jobs = nodesAll = nodesMax = 0;
        for (int seed = 1; seed <= 100; seed++) {
            BeamMirrors g = game(seed, a, b);
            for (int t = 0; !g.over && t < 200000; t++) {
                boolean was = g.busy;
                int seat = g.turn;
                PlayCheck.turn(g);
                if (!was || g.busy || g.bot[seat] != Game.HARD) continue;
                jobs++;
                nodesAll += g.lastNodes;
                nodesMax = Math.max(nodesMax, g.lastNodes);
            }
            rounds++;
            movesAll += g.moves;
            if (g.why == 1) ownKing++;
            if (g.why == 2) quietDraw++;
            if (g.winner == 0) win++;
            else if (g.winner == 1) lose++;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 " + movesAll / rounds + "." + movesAll * 10 / rounds % 10
            + "차례, 제 임금을 맞혀 끝난 판 " + ownKing + ", 서른 차례 비김 " + quietDraw;
    }

    public static void main(String[] args) {
        // (1) The beam's way, on the rule itself.
        String tri = table(T), sq = table(SQ);
        ok(tri.equals("XX10 1XX2 32XX X03X"), "(1) 세모 거울은 열린 두 면에서 빛을 직각으로 꺾는다 (면 방향 0 ~ 3 마다, 위 오른쪽 아래 왼쪽으로 달려온 빛이 나가는 쪽. X 는 맞음): " + tri);
        ok(sq.equals("XX0X XXX1 2XXX X3XX"), "(1) 네모 거울은 거울 면 하나에서만 빛을 온 길로 되돌린다: " + sq);
        int n = BeamMirrors.fire(board(new int[][] {{3, 7, E, 0, 0}, {3, 4, SQ, 1, 2}}), 59, hit, path, -1);
        ok(n == 0 && ran().equals("51 43 35 43 51 59"), "(1) 되돌아온 빛은 온 길을 거슬러 빛 쏘개에서 멈춘다: " + ran());
        n = BeamMirrors.fire(board(new int[][] {{7, 7, E, 0, 0}, {7, 4, T, 0, 2}}), 63, hit, path, -1);
        ok(n == 0 && ran().equals("55 47 39 38 37 36 35 34 33 32"), "(1) 직각 꺾임: 위로 쏜 빛이 세모 거울에서 왼쪽으로 꺾여 판 끝까지 간다: " + ran());
        n = BeamMirrors.fire(board(new int[][] {{3, 7, E, 0, 0}, {3, 4, SP, 1, 0}}), 59, hit, path, -1);
        String down = ran();
        int m = BeamMirrors.fire(board(new int[][] {{3, 7, E, 0, 0}, {3, 4, SP, 1, 1}}), 59, hit, path, -1);
        ok(n == 0 && m == 0 && down.equals("51 43 35 27 19 11 3 34 33 32") && ran().equals("51 43 35 27 19 11 3 36 37 38 39"),
            "(1) 가름 두 줄기: 곧게 가는 줄기와 옆으로 꺾인 줄기가 함께 간다 (기운 쪽에 따라 왼쪽 " + down + " / 오른쪽 " + ran() + ")");
        // A ring of three 세모 거울 that leads back into the 가름 거울: the beam must stop when it comes round.
        n = BeamMirrors.fire(board(new int[][] {{2, 7, E, 0, 0}, {2, 5, SP, 0, 0}, {2, 2, T, 0, 1}, {5, 2, T, 0, 2}, {5, 5, T, 0, 3}}), 58, hit, path, -1);
        boolean once = true;
        for (int i = 0; i < BeamMirrors.np; i++) for (int j = 0; j < i; j++) once &= (path[i] & 255) != (path[j] & 255);
        ok(n == 0 && once && BeamMirrors.np == 16, "(1) 고리를 돌아 같은 칸에 같은 방향으로 다시 온 빛은 거기서 멈춘다 (지나간 칸 " + BeamMirrors.np + "개, 겹친 것 없음)");

        // (2) Struck on a face that is no mirror: off the board, whoever it belongs to, and only after the beam has run.
        int[][] two = {{0, 3, SQ, 0, 0}, {7, 7, E, 0, 0}, {7, 4, T, 0, 2}, {1, 7, K, 0, 0}, {4, 4, T, 1, 2}, {0, 0, E, 1, 1}, {5, 1, K, 1, 0}};
        BeamMirrors g = at(Game.EASY, two);
        PlayCheck.key(g, '5', Game.FIRE); // the first piece (the 네모 거울 on 24), a quarter turn right offered
        boolean offered = g.picked && g.pend == (24 | BeamMirrors.TURN_R << 6) && g.preTheirs == 1 && g.preMine == 0 && g.preKing == 0;
        PlayCheck.key(g, '5', Game.FIRE);
        until(g, BeamMirrors.P_HIT);
        boolean still = g.phase == BeamMirrors.P_HIT && g.board[36] != 0 && g.nhit == 1 && g.hit[0] == 36;
        shot(g);
        ok(offered && still && g.board[36] == 0 && g.board[39] == BeamMirrors.cell(T, 0, 2) && g.quiet == 0 && g.turn == 1,
            "(2) 거울이 아닌 면에 맞은 상대 세모 거울(36번 칸)은 빛이 다 간 뒤에 빠지고, 빗면으로 빛을 꺾은 내 세모 거울(39번 칸)은 그대로다. 정하기 전 미리 보기도 「상대 말 1개」였다");
        g = at(Game.EASY, new int[][] {{0, 3, SQ, 0, 0}, {7, 7, E, 0, 0}, {7, 4, T, 0, 2}, {1, 7, K, 0, 0}, {3, 4, T, 0, 2}, {0, 0, E, 1, 1}, {5, 1, K, 1, 0}});
        g.play(0, 24 | BeamMirrors.TURN_R << 6);
        shot(g);
        ok(g.board[35] == 0 && g.left(0) == 4, "(2) 누구 것이든 빠진다: 내 빛이 내 세모 거울의 뒷면(35번 칸)에 닿아 내 말이 빠졌다 (내 말 " + g.left(0) + "개)");

        // (3) A 빛 쏘개 and a 가름 거울 are never taken.
        g = at(Game.EASY, new int[][] {{0, 3, SQ, 0, 0}, {7, 7, E, 0, 0}, {7, 4, T, 0, 2}, {1, 7, K, 0, 0}, {5, 4, SP, 1, 0}, {5, 0, E, 1, 2}, {0, 0, K, 1, 0}});
        g.play(0, 24 | BeamMirrors.TURN_R << 6);
        boolean reached = false, through = false;
        for (int i = 0; i < g.npath; i++) {
            reached |= (g.path[i] & 63) == 5 && (g.path[i] >> 8 & 15) == 0 && (g.path[i] >> 12 & 1) == 0;
            through |= (g.path[i] & 63) == 37 && Integer.bitCount(g.path[i] >> 8 & 15) == 2;
        }
        shot(g);
        ok(reached && through && g.nhit == 0 && g.board[5] == BeamMirrors.cell(E, 1, 2) && g.board[37] == BeamMirrors.cell(SP, 1, 0) && g.quiet == 1,
            "(3) 빛이 상대 가름 거울(37번 칸)을 지나 두 줄기가 되고 한 줄기가 상대 빛 쏘개(5번 칸)에 닿았지만 둘 다 안 빠진다 (맞은 말 0)");

        // (4) The mover's own king struck loses; the other king struck wins; both at once loses.
        int[][] own = {{0, 3, SQ, 0, 0}, {7, 7, E, 0, 0}, {7, 4, T, 0, 2}, {3, 4, K, 0, 0}, {0, 0, E, 1, 1}, {5, 1, K, 1, 0}};
        g = at(Game.EASY, own);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean warned = (g.preKing & 2) != 0;
        PlayCheck.key(g, '0', 0);
        until(g, BeamMirrors.P_END);
        boolean ended = g.phase == BeamMirrors.P_END && g.winner == 1 && g.why == 1;
        until(g, -1);
        ok(warned && ended && g.over && g.place(0) == 2 && g.place(1) == 1 && g.score() == 0, "(4) 내 빛이 내 임금을 맞히면 진다 (미리 보기가 알려 줬고, 정하자 2등으로 끝났다)");
        g = at(Game.EASY, new int[][] {{0, 3, SQ, 0, 0}, {7, 7, E, 0, 0}, {7, 4, T, 0, 2}, {1, 7, K, 0, 0}, {0, 0, E, 1, 1}, {3, 4, K, 1, 0}});
        g.play(0, 24 | BeamMirrors.TURN_R << 6);
        until(g, -1);
        ok(g.over && g.winner == 0 && g.why == 0 && g.place(0) == 1 && g.place(1) == 2 && g.score() == 499, "(4) 상대 임금을 맞히면 이긴다 (1등, 1차례 만에)");
        g = at(Game.EASY, new int[][] {{0, 3, SQ, 0, 0}, {7, 7, E, 0, 0}, {7, 4, T, 0, 2}, {5, 4, SP, 0, 0}, {5, 2, K, 0, 0}, {0, 0, E, 1, 1}, {3, 4, K, 1, 0}});
        g.play(0, 24 | BeamMirrors.TURN_R << 6);
        until(g, -1);
        ok(g.over && g.nhit == 2 && g.winner == 1 && g.why == 1, "(4) 가름 거울로 갈린 빛이 두 임금을 함께 맞히면 쏜 쪽이 진다");

        // (5) The three layouts: side 1's is side 0's turned half round.
        boolean[] seen = new boolean[BeamMirrors.LAYOUT.length];
        boolean sym = true, counts = true, calm = true, safe = true;
        String firstMoves = "";
        int firstTakes = 0;
        for (int seed = 1; seed <= 40; seed++) {
            g = game(seed, Game.EASY, Game.EASY);
            if (seen[g.layout]) continue;
            seen[g.layout] = true;
            int[] have = new int[10];
            for (int s = 0; s < BeamMirrors.N; s++) {
                int c = g.board[s], d = g.board[63 - s];
                if (c == 0) {
                    sym &= d == 0;
                    continue;
                }
                have[(c >> 3 & 1) * 5 + (c & 7) - 1]++;
                sym &= (d & 7) == (c & 7) && (d >> 3 & 1) != (c >> 3 & 1) && (d >> 4 & 3) == ((c >> 4 & 3) + 2 & 3);
            }
            for (int u = 0; u < 2; u++) {
                counts &= have[u * 5 + E] == 1 && have[u * 5 + K] == 1 && have[u * 5 + SP] == 1 && have[u * 5 + T] == 5 && have[u * 5 + SQ] == 2;
                calm &= BeamMirrors.fire(g.board, g.emit[u], hit, null, -1) == 0;
                safe &= !canWin(g.board, u, g.emit[u]);
                int moves = BeamMirrors.gen(g.board, u, list);
                if (u == 0) firstMoves += " " + moves;
                for (int i = 0; i < moves; i++) {
                    BeamMirrors.make(g.board, list[i]);
                    int h = BeamMirrors.fire(g.board, g.emit[u], hit, null, -1);
                    for (int k = 0; k < h; k++) if ((g.board[hit[k]] >> 3 & 1) != u) firstTakes++;
                    BeamMirrors.unmake(g.board, list[i]);
                }
            }
        }
        ok(seen[0] && seen[1] && seen[2] && sym, "(5) 처음 배치 셋 모두 점대칭이다: 칸 s 의 말과 칸 63 - s 의 말이 같은 종류, 다른 편, 반 바퀴 돌린 방향이다");
        ok(counts && calm && safe && firstTakes == 0,
            "    배치마다 편마다 빛 쏘개 1 임금 1 가름 거울 1 세모 거울 5 네모 거울 2 이고, 첫 빛은 아무 말도 못 맞히고, 첫 수로 임금이나 상대 말을 맞히는 수는 없다 (첫 수의 가짓수" + firstMoves + ")");

        // Moves: one square in eight directions onto an empty square, or a quarter turn; a 빛 쏘개 does not step, an 임금 does not turn.
        int[] b = board(new int[][] {{3, 3, T, 0, 0}, {4, 3, T, 0, 0}, {3, 2, T, 1, 0}, {0, 0, E, 0, 0}, {7, 7, K, 0, 0}});
        String steps = "";
        for (int k = 0; k < 8; k++) if (BeamMirrors.legal(b, 0, 27 | k << 6)) steps += " " + (27 + BeamMirrors.SX[k] + 8 * BeamMirrors.SY[k]);
        boolean turns = BeamMirrors.legal(b, 0, 27 | BeamMirrors.TURN_L << 6) && BeamMirrors.legal(b, 0, 27 | BeamMirrors.TURN_R << 6);
        boolean fixed = true, crown = !BeamMirrors.legal(b, 0, 63 | BeamMirrors.TURN_L << 6) && !BeamMirrors.legal(b, 0, 63 | BeamMirrors.TURN_R << 6);
        for (int k = 0; k < 8; k++) fixed &= !BeamMirrors.legal(b, 0, k << 6);
        ok(steps.equals(" 35 26 20 36 34 18") && turns && fixed && crown && !BeamMirrors.legal(b, 1, 27 | BeamMirrors.TURN_R << 6),
            "    옮기기는 여덟 방향 한 칸, 빈칸으로만 (27번 칸의 말이 갈 수 있는 칸:" + steps + " — 내 말이 있는 28번, 상대 말이 있는 19번은 못 간다). 빛 쏘개는 못 옮기고 임금은 못 돌리고 남의 말은 못 움직인다");
        BeamMirrors.make(b, 27 | BeamMirrors.TURN_R << 6);
        boolean right = b[27] == BeamMirrors.cell(T, 0, 1);
        BeamMirrors.make(b, 27 | BeamMirrors.TURN_L << 6);
        BeamMirrors.make(b, 27 | BeamMirrors.TURN_L << 6);
        ok(right && b[27] == BeamMirrors.cell(T, 0, 3), "    돌리기는 직각으로: 오른쪽으로 한 번이면 면 방향 0 이 1 로, 거기서 왼쪽으로 두 번이면 3 으로");

        // 30 turns with nothing taken: the 29th goes on, the 30th draws.
        int[][] calmBoard = {{0, 3, SQ, 0, 0}, {7, 7, E, 0, 0}, {1, 7, K, 0, 0}, {0, 0, E, 1, 1}, {5, 1, K, 1, 0}};
        g = at(Game.EASY, calmBoard);
        g.quiet = 28;
        g.play(0, 24 | BeamMirrors.TURN_R << 6);
        shot(g);
        boolean on = g.quiet == 29 && g.phase == BeamMirrors.P_MOVE && g.winner < 0;
        g = at(Game.EASY, calmBoard);
        g.quiet = 29;
        g.play(0, 24 | BeamMirrors.TURN_R << 6);
        until(g, -1);
        ok(on && g.over && g.winner == 2 && g.why == 2 && g.place(0) == 1 && g.place(1) == 1, "    서른 차례 비김: 빠진 말 없이 29차례째에는 이어지고 30차례째에 비긴다 (둘 다 1등)");

        // The turn clock: 30 s, then the move chosen unless it strikes the person's own king, else a move that spares it.
        g = at(Game.EASY, own);
        PlayCheck.key(g, '5', Game.FIRE); // the offered turn would strike the person's own king
        for (int i = 0; i < BeamMirrors.MOVE_T - 1; i++) PlayCheck.turn(g);
        boolean waiting = g.moves == 0 && g.phase == BeamMirrors.P_MOVE;
        PlayCheck.turn(g);
        PlayCheck.turn(g);
        shot(g);
        ok(waiting && g.moves >= 1 && g.winner < 0 && g.board[24] == BeamMirrors.cell(SQ, 0, 0), "    시간 초과: 300틱 뒤에, 고른 수가 내 임금을 맞히는 수라 그 수 대신 임금이 안 맞는 수를 둔다");

        // The keys: 0 alone must be able to finish a round, and the cursor and the steps go where the keys say.
        g = at(Game.EASY, calmBoard);
        PlayCheck.key(g, '8', Game.DOWN); // from the 네모 거울 on 24 down to the 임금 on 57
        boolean cursor = g.csq == 57;
        PlayCheck.key(g, '5', Game.FIRE);
        boolean kingStep = g.picked && g.pend == 57; // an 임금 is offered its first free step: up
        PlayCheck.key(g, '3', 0);
        boolean slant = g.pend == (57 | 4 << 6);
        PlayCheck.key(g, '#', 0);
        boolean refused = g.pend == (57 | 4 << 6);
        PlayCheck.key(g, 0, Game.SOFT);
        boolean back = !g.picked && g.soft() == null;
        ok(cursor && kingStep && slant && refused && back, "    키: 8 로 아래 말로 커서가 가고, 5 로 집으면 임금에게는 첫 빈칸이 권해지고, 3 은 오른쪽 위 칸, 임금에게 # 은 안 듣고, 왼쪽 소프트키로 다시 고른다");
        int longest = 0;
        boolean all = true;
        for (int seed = 1; seed <= 400; seed++) {
            g = game(seed, -1, Game.NORMAL);
            int t = 0;
            for (; t < 40000 && !g.over; t++) {
                if (!g.busy && t % 5 == 0) PlayCheck.key(g, '0', 0);
                PlayCheck.turn(g);
            }
            all &= g.over;
            longest = Math.max(longest, t);
        }
        ok(all, "    0 만 눌러도 판이 끝난다: 1초에 두 번 누르며 보통 상대 400판 모두, 가장 긴 판 " + longest + "틱");

        // The bots. 보통 takes what one shot takes; 어려움 first looks at what the answer would take.
        int[][] trap = {{4, 2, SQ, 0, 0}, {7, 4, T, 0, 1}, {6, 7, K, 0, 0}, {7, 7, E, 0, 0}, {0, 0, E, 1, 2}, {0, 2, T, 1, 3}, {2, 4, K, 1, 0}};
        g = at(Game.NORMAL, trap);
        g.play(0, 62 | 3 << 6); // the person's 임금 steps aside: a quiet move, the threat stands
        shot(g);
        boolean threat = canWin(g.board, 0, 63);
        PlayCheck.turn(g); // 보통's job
        boolean greedy = g.lastFrom == 16 && g.board[16] == BeamMirrors.cell(T, 1, 0);
        shot(g);
        greedy &= g.board[20] == 0;
        BeamMirrors h = at(Game.HARD, trap);
        h.play(0, 62 | 3 << 6);
        shot(h);
        PlayCheck.turn(h);
        shot(h);
        ok(threat && greedy && canWin(g.board, 0, 63) && !canWin(h.board, 0, 63) && h.winner < 0,
            "    봇: 내가 다음 수에 임금을 맞힐 수 있는 판에서 보통은 내 말을 잡는 수를 두고(그 뒤에도 임금이 맞는다), 어려움은 임금이 안 맞는 수를 둔다 (따라가 본 빛 " + h.lastNodes + "번)");
        g = at(Game.NORMAL, new int[][] {{6, 6, K, 0, 0}, {7, 7, E, 0, 0}, {0, 0, E, 1, 2}, {0, 6, T, 1, 3}, {2, 0, K, 1, 0}});
        g.play(0, 63 | BeamMirrors.TURN_R << 6);
        until(g, -1);
        ok(g.over && g.winner == 1 && g.why == 0, "    봇: 한 수로 내 임금을 맞힐 수 있으면 보통은 그 수를 둔다");
        // One shot is followed per think() call, and 어려움 stops at its cap.
        g = game(5, Game.HARD, Game.HARD);
        until(g, BeamMirrors.P_MOVE);
        int most = 0, calls = 0;
        while (g.busy) {
            int before = g.nodes;
            if (PlayCheck.think(g)) g.busy = false;
            most = Math.max(most, g.nodes - before);
            calls++;
        }
        ok(most == 1 && calls > g.lastNodes, "    봇의 일은 think() 한 번에 빛 한 번이다 (첫 수: think() " + calls + "번에 빛 " + g.lastNodes + "번)");

        String line = series(Game.HARD, Game.EASY);
        int cap = 89 + BeamMirrors.CAP + 89;
        boolean capped = nodesMax <= cap;
        String cost = "수마다 평균 " + nodesAll / jobs + "번, 가장 많이 " + nodesMax + "번";
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(capped, "    어려움이 한 수에 따라가 본 빛은 상한(" + cap + "번 = 제 수 89 + " + BeamMirrors.CAP + " + 마지막 수의 답 89) 안이다: " + cost);
        ok(line.equals(PINNED), "    봇 대 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD) + " (어려움의 빛 " + "수마다 평균 " + nodesAll / jobs + "번, 가장 많이 " + nodesMax + "번)");
        System.out.println("     " + series(Game.EASY, Game.EASY));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 91승 0패 9무, 한 판에 평균 22.7차례, 제 임금을 맞혀 끝난 판 0, 서른 차례 비김 9";
}
