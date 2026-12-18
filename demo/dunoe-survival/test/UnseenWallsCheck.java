/*
 * 안 보이는 벽 (G33): the rules the plan lists, checked on the game itself, what a bot and the screen can and
 * cannot know of the walls, and 100 seeded rounds of bot against bot whose outcome is pinned.
 * Run by the build; a FAIL fails it. Squares are numbered y * 7 + x from the top left: the person leaves
 * square 42 (bottom left) for square 6 (top right), the other side leaves 48 for 0.
 */
import java.util.Arrays;
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class UnseenWallsCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A round with its board laid. {@code me}, {@code other}: a bot's level, or -1 for the seat the check plays by keys. */
    static UnseenWalls game(long seed, int me, int other) {
        UnseenWalls g = new UnseenWalls();
        g.start(seed, new int[] {me, other});
        return g;
    }

    /** A round the person plays, at its start, with only these walls on the board and the person to move. */
    static UnseenWalls mine(long seed, int level, int[] walls) {
        UnseenWalls g = game(seed, -1, level);
        while (g.busy) PlayCheck.turn(g);
        for (int e = 0; e < UnseenWalls.E; e++) g.wall[e] = g.seen[e] = g.passed[e] = g.know[1][e] = false;
        for (int i = 0; i < walls.length; i++) g.wall[walls[i]] = true;
        for (int s = 0; s < 2; s++) {
            g.pos[s] = UnseenWalls.START[s];
            g.bumps[s] = g.turns[s] = 0;
            g.left[s] = UnseenWalls.TWICE;
        }
        g.bumpEdge = -1;
        myTurn(g);
        return g;
    }

    static void myTurn(UnseenWalls g) {
        g.turn = 0;
        g.busy = false;
        g.startTurn();
    }

    /** Keys as the hub hands them over: 2 4 6 8 5 with their actions, * # 0 as themselves. */
    static void keys(UnseenWalls g, String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
        }
    }

    static int ticks(UnseenWalls g, int phase) {
        int t = 0;
        for (; t < 5000 && g.phase == phase && !g.over; t++) PlayCheck.turn(g);
        return t;
    }

    static String painted(UnseenWalls g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** Moves every wall nobody has run into to another place nobody has run into. Returns how many walls stand elsewhere now. */
    static int scramble(UnseenWalls g, Random r) {
        boolean[] before = (boolean[]) g.wall.clone();
        int n = 0, moved = 0;
        for (int e = 0; e < UnseenWalls.E; e++) {
            if (g.wall[e] && !g.seen[e]) {
                g.wall[e] = false;
                n++;
            }
        }
        while (n > 0) {
            int e = r.nextInt(UnseenWalls.E);
            if (g.wall[e] || g.seen[e]) continue;
            g.wall[e] = true;
            n--;
        }
        for (int e = 0; e < UnseenWalls.E; e++) if (g.wall[e] && !before[e]) moved++;
        return moved;
    }

    static int again, twice, firstWins, turnsAll, bumpsAll, decided;

    /** 100 rounds, seat 0 at level a against seat 1 at level b: the line the build prints. */
    static String series(int a, int b) {
        int win = 0, lose = 0;
        again = twice = firstWins = turnsAll = bumpsAll = decided = 0;
        for (int seed = 1; seed <= 100; seed++) {
            UnseenWalls g = game(seed, a, b);
            while (!g.over) {
                int before = g.phase;
                PlayCheck.turn(g);
                if (g.phase != UnseenWalls.P_BUMP || before == UnseenWalls.P_BUMP) continue;
                if (wasSeen[g.bumpEdge]) again++; // a wall that had been run into before: only a bot that forgot it does that
                wasSeen[g.bumpEdge] = true;
            }
            Arrays.fill(wasSeen, false);
            if (g.turns[0] > UnseenWalls.LIMIT || g.turns[1] > UnseenWalls.LIMIT) ok(false, "차례가 60번을 넘었다");
            twice += 2 * UnseenWalls.TWICE - g.left[0] - g.left[1];
            bumpsAll += g.bumps[0] + g.bumps[1];
            if (g.winner < 0) continue;
            decided++;
            turnsAll += g.turns[g.winner];
            if (g.winner == 0) win++;
            else lose++;
            if (g.winner == g.first) firstWins++;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 이긴 쪽이 평균 " + turnsAll / Math.max(1, decided) + "."
            + turnsAll * 10 / Math.max(1, decided) % 10 + "차례에 도착, 부딪힘 한 판에 " + bumpsAll / 100 + "." + bumpsAll % 100 / 10 + bumpsAll % 10 + "번 (본 벽에 또 " + again + "번), 두 배 " + twice
            + "번, 먼저 걸은 쪽 " + firstWins + "승";
    }

    static final boolean[] wasSeen = new boolean[UnseenWalls.E];

    public static void main(String[] args) {
        final int E = UnseenWalls.E, HE = UnseenWalls.HE;

        // ---- (1) into a wall: back to the corner at once ----
        int up2 = UnseenWalls.edge(35, 28); // between the second and the third square up from the person's corner
        UnseenWalls g = mine(1, Game.NORMAL, new int[] {up2});
        keys(g, "2225");
        boolean walking = g.phase == UnseenWalls.P_WALK && g.npath == 3;
        ticks(g, UnseenWalls.P_WALK);
        boolean stopped = g.phase == UnseenWalls.P_BUMP && g.pos[0] == 35 && g.bumpEdge == up2 && g.seen[up2] && g.bumps[0] == 1;
        ticks(g, UnseenWalls.P_BUMP);
        boolean home = g.pos[0] == UnseenWalls.START[0] && g.turns[0] == 1 && g.turn == 1 && !g.passed[UnseenWalls.edge(28, 21)] && g.bumpEdge < 0;
        while (!g.over && !(g.phase == UnseenWalls.P_PLOT && g.turn == 0)) PlayCheck.turn(g);
        ok(walking && stopped && home && g.pos[0] == 42 && g.npath == 0,
            "(1) 벽을 넘으면 바로 모서리로: 위로 세 칸을 찍었는데 둘째 걸음에 벽이 있어 첫 칸(35번)에서 멈추고, 떠난 모서리(42번)로 돌아가 차례가 넘어갔다. 셋째 걸음은 걷지 않았고 다음 내 차례는 모서리에서 시작한다");

        // ---- (2) fewer than three is refused; more than three cannot be laid ----
        g = mine(2, Game.NORMAL, new int[0]);
        keys(g, "225");
        boolean refused = g.phase == UnseenWalls.P_PLOT && g.why && g.npath == 2;
        keys(g, "5#");
        refused &= g.phase == UnseenWalls.P_PLOT;
        keys(g, "0");
        boolean undone = g.npath == 1 && !g.why;
        keys(g, "4"); // off the board to the left: not a step
        undone &= g.npath == 1;
        keys(g, "666");
        boolean three = g.npath == 3 && g.path[2] == 37;
        keys(g, "#");
        ticks(g, UnseenWalls.P_WALK);
        ok(refused && undone && three && g.pos[0] == 37 && g.turns[0] == 1,
            "(2) 세 칸 미만 거부: 두 칸만 찍고 5 나 # 을 눌러도 걷지 않는다. 0 은 한 칸을 지우고, 판 밖으로는 못 찍고, 넷째 칸은 안 찍힌다. 세 칸을 채우면 # 으로 걸어 37번 칸에 선다");

        // ---- (3) 두 배: twice a round, exactly six ----
        g = mine(3, Game.NORMAL, new int[0]);
        keys(g, "*22222");
        boolean six = g.dbl && g.need() == 6 && g.npath == 5;
        keys(g, "5");
        six &= g.phase == UnseenWalls.P_PLOT && g.why;
        keys(g, "25");
        six &= g.phase == UnseenWalls.P_WALK && g.left[0] == 1;
        ticks(g, UnseenWalls.P_WALK);
        six &= g.pos[0] == 0 && g.turns[0] == 1;
        myTurn(g);
        keys(g, "*888*");
        boolean off = !g.dbl && g.npath == 3 && g.left[0] == 1; // switched off before walking: not spent
        keys(g, "*8885");
        boolean cut = g.phase == UnseenWalls.P_WALK && g.npath == 6 && g.left[0] == 0;
        ticks(g, UnseenWalls.P_WALK);
        myTurn(g);
        keys(g, "*");
        boolean none = !g.dbl && g.need() == 3 && g.left[0] == 0 && g.pos[0] == 42;
        ok(six && off && cut && none, "(3) 두 배 두 번, 여섯 칸: * 를 켜면 다섯 칸으로는 못 걷고 딱 여섯 칸을 걸어 0번 칸에 선다 (남은 두 배 1번). 걷기 전에 끄면 쓰지 않은 것이고, 두 번째로 여섯 칸을 걸은 뒤에는 * 가 듣지 않는다");
        g = mine(3, Game.NORMAL, new int[0]);
        keys(g, "*22266*");
        ok(!g.dbl && g.npath == 3 && g.path[2] == 21, "    두 배를 켜고 다섯 칸을 찍은 뒤 끄면 길이 세 칸으로 줄어든다");

        // ---- arriving in the middle of a walk; the clock ----
        g = mine(4, Game.NORMAL, new int[0]);
        g.pos[0] = 20; // two squares under the person's far corner
        keys(g, "225");
        boolean early = g.phase == UnseenWalls.P_WALK && g.npath == 2;
        ticks(g, UnseenWalls.P_WALK);
        boolean won = g.phase == UnseenWalls.P_WIN && g.winner == 0 && g.pos[0] == UnseenWalls.GOAL[0];
        ticks(g, UnseenWalls.P_WIN);
        ok(early && won && g.over && g.place(0) == 1 && g.place(1) == 2 && g.score() == UnseenWalls.LIMIT,
            "    걷는 도중에 닿아도 이긴다: 깃발까지 두 칸이면 두 칸만 찍고 걸을 수 있고, 닿는 순간 판이 끝난다 (1등과 2등)");
        g = mine(5, Game.NORMAL, new int[0]);
        keys(g, "22");
        int t = ticks(g, UnseenWalls.P_PLOT);
        boolean rest = t == UnseenWalls.TURN_T && g.pos[0] == 42 && g.turns[0] == 1 && g.turn == 1 && g.rested;
        g = mine(5, Game.NORMAL, new int[0]);
        keys(g, "226");
        t = ticks(g, UnseenWalls.P_PLOT);
        ticks(g, UnseenWalls.P_WALK);
        ok(rest && t == UnseenWalls.TURN_T && g.pos[0] == 29, "    시간 초과(" + UnseenWalls.TURN_T + "틱): 길을 덜 찍었으면 그 차례를 쉬고(제자리), 다 찍었으면 찍은 길을 걷는다");
        g = mine(6, Game.NORMAL, new int[0]);
        g.turns[0] = g.turns[1] = UnseenWalls.LIMIT - 1;
        keys(g, "2225");
        while (!g.over) PlayCheck.turn(g);
        ok(g.winner < 0 && g.turns[0] == UnseenWalls.LIMIT && g.turns[1] == UnseenWalls.LIMIT && g.place(0) == 1 && g.place(1) == 1 && g.score() == 0,
            "    60차례씩 걷고도 아무도 못 닿으면 비긴다 (둘 다 1등)");

        // ---- (4) the generator: 32 walls, both can arrive, both shortest ways as long ----
        int[] d = new int[UnseenWalls.N], q = new int[UnseenWalls.N];
        int least = 99, most = 0, sum = 0, tries = 0, worst = 0, firsts = 0;
        boolean fair = true;
        for (int seed = 1; seed <= 200; seed++) {
            g = game(seed, Game.EASY, Game.EASY);
            PlayCheck.turn(g); // the board is the round's first job
            int walls = 0;
            for (int e = 0; e < E; e++) if (g.wall[e]) walls++;
            UnseenWalls.field(g.wall, UnseenWalls.GOAL[0], d, q);
            int a = d[UnseenWalls.START[0]];
            UnseenWalls.field(g.wall, UnseenWalls.GOAL[1], d, q);
            int b = d[UnseenWalls.START[1]];
            fair &= walls == UnseenWalls.WALLS && a > 0 && a == b && a == g.len;
            least = Math.min(least, a);
            most = Math.max(most, a);
            sum += a;
            tries += g.tries;
            worst = Math.max(worst, g.tries);
            firsts += g.first;
        }
        ok(fair, "(4) 생성 판 200개: 벽은 늘 32개이고 두 쪽 모두 닿을 수 있으며 가장 짧은 길이 서로 같다 (길이 " + least + " ~ " + most + "칸, 평균 " + sum / 200 + "." + sum * 10 / 200 % 10
            + "칸. 판 하나에 평균 " + tries / 200 + "." + tries * 10 / 200 % 10 + "번, 많아야 " + worst + "번 다시 놓았다. 먼저 걷는 쪽은 시드가 정한다: 상대 먼저 " + firsts + "판)");
        boolean[] two = new boolean[E];
        two[UnseenWalls.edge(42, 43)] = two[UnseenWalls.edge(42, 35)] = true; // the person's corner shut in
        UnseenWalls.field(two, UnseenWalls.GOAL[0], d, q);
        int shut = d[42];
        UnseenWalls.field(new boolean[E], UnseenWalls.GOAL[0], d, q);
        ok(shut < 0 && d[42] == 12 && UnseenWalls.edge(42, 43) == 36 && UnseenWalls.edge(35, 42) == HE + 35, "    길 찾기: 모서리가 벽 둘로 막히면 길이 없고(-1), 벽이 없으면 맞은편 모서리까지 12칸이다");

        // ---- (5) nothing of the walls in what is painted, unless the level keeps what was run into ----
        g = mine(7, Game.NORMAL, new int[] {up2, 3, 40, 50, 70});
        String clean = painted(g);
        keys(g, "2225");
        ticks(g, UnseenWalls.P_WALK);
        String flash = painted(g);
        ticks(g, UnseenWalls.P_BUMP);
        myTurn(g);
        String after = painted(g);
        for (int e = 0; e < E; e++) g.wall[e] = !g.wall[e];
        g.seen[up2] = false;
        String other = painted(g);
        UnseenWalls easy = mine(7, Game.EASY, new int[] {up2, 3, 40, 50, 70});
        keys(easy, "2225");
        ticks(easy, UnseenWalls.P_WALK);
        ticks(easy, UnseenWalls.P_BUMP);
        myTurn(easy);
        String kept = painted(easy);
        for (int e = 0; e < E; e++) if (e != up2) easy.wall[e] = !easy.wall[e];
        String keptOther = painted(easy);
        easy.seen[up2] = false;
        ok(!flash.equals(clean) && after.equals(other) && !kept.equals(painted(easy)) && kept.equals(keptOther),
            "(5) 기록 도움이 꺼진 판(보통, 어려움)은 그리기 상태에 벽이 없다: 부딪힌 벽은 번쩍이는 동안만 보이고, 그 뒤에는 벽을 모두 뒤집고 부딪힌 기록을 지워도 화면이 글자와 칠까지 같다. 쉬움은 부딪힌 벽 하나만 남고 안 부딪힌 벽은 뒤집어도 화면이 같다");

        // ---- hidden information: a bot's way and the screen do not change with the walls nobody has run into ----
        int spots = 0, same = 0, moved = 0, blind = 0;
        for (int seed = 1; seed <= 60; seed++) {
            UnseenWalls a = game(seed, seed % 3, (seed + 1) % 3), b = game(seed, seed % 3, (seed + 1) % 3);
            int stop = 1 + seed % 9, met = 0;
            while (!a.over) {
                if (a.phase == UnseenWalls.P_THINK && a.busy && ++met == stop) break;
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            if (a.over) continue;
            spots++;
            moved += scramble(b, new Random(seed * 31));
            PlayCheck.turn(a);
            PlayCheck.turn(b);
            int s = a.turn, at = a.pos[s];
            for (int i = 0; i < a.npath; at = a.path[i++]) {
                if (!a.wall[UnseenWalls.edge(at, a.path[i])]) continue;
                blind++;
                break;
            }
            if (a.phase == UnseenWalls.P_WALK && a.npath == b.npath && a.dbl == b.dbl && Arrays.equals(a.path, b.path) && painted(a).equals(painted(b))) same++;
        }
        ok(spots >= 40 && same == spots && moved > 10 * spots, "    봇의 판단 입력과 그리기 상태에 숨은 값이 없다: 봇이 길을 고르는 " + spots + "곳에서 아무도 안 부딪힌 벽을 모두 다른 자리로 옮겨도(곳마다 평균 "
            + moved / Math.max(1, spots) + "개) 고른 길과 두 배 여부가 같고 화면도 글자와 칠까지 같다. 그 가운데 " + blind + "곳은 모르는 벽으로 걸어 들어가는 길이다");

        // ---- the key list's keys alone end a round: up, up, right, # every half second ----
        int longest = 0, mine = 0;
        boolean ended = true;
        for (int seed = 1; seed <= 200; seed++) {
            g = game(seed, -1, Game.NORMAL);
            int n = 0;
            for (; n < 20000 && !g.over; n++) {
                int k = n / 5 % 4;
                if (n % 5 == 0 && !g.busy) PlayCheck.key(g, k == 3 ? '#' : 0, k == 3 ? 0 : k == 2 ? Game.RIGHT : Game.UP);
                PlayCheck.turn(g);
            }
            ended &= g.over;
            longest = Math.max(longest, n);
            if (g.winner == 0) mine++;
        }
        ok(ended, "    위 위 오른쪽 # 만 되풀이해도 판이 끝난다: 보통 상대 200판 모두, 가장 긴 판 " + longest + "틱 (그렇게 걸어서 이긴 판 " + mine + ")");

        // ---- the bots ----
        String hh = series(Game.HARD, Game.HARD);
        int hardAgain = again;
        String ee = series(Game.EASY, Game.EASY);
        ok(hardAgain == 0 && again > 0, "    봇이 외운 벽: 어려움은 누가 부딪혔든 본 벽에 다시 부딪히지 않고(0번), 쉬움은 본 벽의 절반을 잊어 다시 부딪힌다(" + again + "번)");
        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 대 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + hh);
        System.out.println("     " + ee);
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 80승 20패 0무, 이긴 쪽이 평균 15.7차례에 도착, 부딪힘 한 판에 13.41번 (본 벽에 또 372번), 두 배 342번, 먼저 걸은 쪽 54승";
}
