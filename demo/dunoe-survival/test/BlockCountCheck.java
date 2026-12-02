/*
 * 블록 세기 (G13): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;

public class BlockCountCheck {
    static int bad;
    static final int P = BlockCount.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static BlockCount game(long seed, int me, int others) {
        BlockCount g = new BlockCount();
        g.start(seed, new int[] {me, others, others, others});
        return g;
    }

    static void type(BlockCount g, int answer) {
        g.key('#', 0);
        if (answer > 9) g.key('0' + answer / 10, 0);
        g.key('0' + answer % 10, 0);
        g.key(0, Game.SOFT);
    }

    /**
     * Which tops show, found the long way: every block is painted far to near onto a sheet of
     * half tiles (a block covers its top tile, the tile under it, and the near halves of the
     * two tiles beside that one), and a pillar's top shows if a half of its tile is still its
     * own at the end. Tile (a, b) is where the floor cell (a, b) is drawn; a block at (x, y)
     * on level z has its top on tile (x - z - 1, y - z - 1).
     */
    static boolean[] showsTheLongWay(int[] h, int n) {
        int o = BlockCount.TALL + 1, m = n + o + 1;
        int[][] own = new int[m * m][2];
        for (int i = 0; i < m * m; i++) own[i][0] = own[i][1] = -1;
        for (int i = 0; i < n * n; i++) own[(i / n + o) * m + i % n + o][0] = own[(i / n + o) * m + i % n + o][1] = i;
        for (int d = 0; d <= 2 * n - 2 + BlockCount.TALL; d++) {
            for (int i = 0; i < n * n; i++) {
                int x = i % n, y = i / n, z = d - x - y;
                if (z < 0 || z >= h[i]) continue;
                int a = x - z - 1 + o, b = y - z - 1 + o, mark = z == h[i] - 1 ? i : -2;
                own[b * m + a][0] = own[b * m + a][1] = mark;
                own[(b + 1) * m + a + 1][0] = own[(b + 1) * m + a + 1][1] = -2;
                own[(b + 1) * m + a][1] = -2; // the right half of the tile to the lower left
                own[b * m + a + 1][0] = -2; // the left half of the tile to the lower right
            }
        }
        boolean[] shows = new boolean[n * n];
        for (int i = 0; i < n * n; i++) {
            int t = (i / n - h[i] + o) * m + i % n - h[i] + o;
            shows[i] = own[t][0] == i || own[t][1] == i;
        }
        return shows;
    }

    static String series(int me, int others) {
        int first = 0, points = 0, nobody = 0, ticks = 0, problems = 0;
        for (int seed = 1; seed <= 100; seed++) {
            BlockCount g = game(seed, me, others);
            while (!g.over) {
                boolean solving = g.phase == BlockCount.P_SOLVE;
                g.turn();
                if (solving) ticks++;
                if (solving && g.phase == BlockCount.P_REST) {
                    problems++;
                    if (g.solver < 0) nobody++;
                }
            }
            if (g.place(0) == 1) first++;
            points += g.points[0];
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 셋 100판: 1등 " + first + "번, 평균 " + points / 100 + "." + points % 100 / 10 + points % 10
            + "문제, 문제마다 평균 " + ticks / problems / 10 + "초, 아무도 못 맞힌 문제 " + nobody + "/" + problems;
    }

    public static void main(String[] args) {
        // (1) The centre's side is never lower, by hand.
        ok(BlockCount.hill(new int[] {1, 2, 1, 2, 4, 2, 1, 2, 1}, 3) && BlockCount.hill(new int[] {0, 1, 1, 0, 1, 3, 2, 0, 1, 2, 2, 1, 0, 0, 1, 0}, 4),
            "(1) 중심 단조: 1 2 1 / 2 4 2 / 1 2 1 은 맞고, 가운데 넷이 서로 다른 4x4 도 맞다");
        ok(!BlockCount.hill(new int[] {1, 2, 1, 2, 1, 2, 1, 2, 1}, 3) && !BlockCount.hill(new int[] {2, 1, 1, 1, 3, 1, 1, 1, 1}, 3),
            "(1) 중심 단조: 가운데가 옆보다 낮은 더미와 모서리가 변보다 높은 더미는 아니다");
        int[] h = {1, 2, 1, 2, 4, 2, 1, 2, 1};
        ok(BlockCount.loose(h, 3, 4) && !BlockCount.loose(new int[] {1, 2, 1, 2, 2, 2, 1, 2, 1}, 3, 4) && BlockCount.loose(h, 3, 0) && !BlockCount.loose(new int[] {0, 0, 0, 0, 1, 0, 0, 0, 0}, 3, 0),
            "(1) 맨 위 블록 덜기: 옆 기둥이 같은 높이면 못 덜고, 빈칸에서도 못 던다");

        // (3) What shows, by hand: a ridge hides the low cell behind it in both pictures.
        int[] ridge = {0, 1, 0, 0, 1, 0, 0, 1, 0}, peak = {1, 1, 1, 1, 3, 1, 1, 1, 1};
        ok(!BlockCount.shows(peak, 3, 0, 0) && BlockCount.shows(peak, 3, 2, 2) && BlockCount.shows(peak, 3, 0, 1) && BlockCount.seen(peak, 3),
            "(3) 가운데가 셋인 더미: 뒤 모서리는 첫 그림에서 가려지고 돌린 그림에서 보인다");
        ok(!BlockCount.shows(ridge, 3, 0, 1) && !BlockCount.seen(ridge, 3) && BlockCount.seen(new int[] {1, 1, 0, 1, 1, 0, 0, 1, 0}, 3),
            "(3) 가운데 줄만 선 더미: 그 뒤 빈칸은 두 그림 모두에서 가려져 문제로 못 낸다, 뒤를 채우면 낸다");
        ok(BlockCount.shows(new int[] {1, 0, 2, 0}, 2, 0, 0) && BlockCount.shows(new int[] {1, 2, 0, 0}, 2, 0, 0) && !BlockCount.shows(new int[] {1, 2, 2, 0}, 2, 0, 0),
            "(3) 윗면의 반: 왼쪽 반이나 오른쪽 반만 가려지면 보이고, 둘 다 가려지면 안 보인다");
        // The rule against painting every block: random heaps of any shape, hills or not.
        Random r = new Random(13);
        int cells = 0, differ = 0, hidden = 0;
        int[] any = new int[25], back = new int[25], again = new int[25];
        boolean turns = true;
        for (int i = 0; i < 3000; i++) {
            int n = 2 + r.nextInt(4);
            for (int c = 0; c < n * n; c++) any[c] = r.nextInt(BlockCount.TALL + 1);
            boolean[] s = showsTheLongWay(any, n);
            for (int c = 0; c < n * n; c++) {
                cells++;
                if (!s[c]) hidden++;
                if (s[c] != BlockCount.shows(any, n, c % n, c / n)) differ++;
            }
            System.arraycopy(any, 0, again, 0, n * n);
            for (int k = 0; k < 4; k++) {
                BlockCount.turn(again, n, back);
                System.arraycopy(back, 0, again, 0, n * n);
                turns &= BlockCount.count(again, n) == BlockCount.count(any, n);
            }
            for (int c = 0; c < n * n; c++) turns &= again[c] == any[c];
        }
        ok(differ == 0 && hidden > cells / 10, "(3) 보임 판정 = 블록을 하나씩 칠해 본 결과: 아무 더미 3000개의 " + cells + "칸 모두 같다 (가려진 칸 " + hidden + ")");
        int[] q = new int[4];
        BlockCount.turn(new int[] {1, 2, 3, 4}, 2, q);
        ok(turns && q[0] == 3 && q[1] == 1 && q[2] == 4 && q[3] == 2, "    돌린 그림: 1 2 / 3 4 는 3 1 / 4 2 가 되고, 네 번 돌리면 처음과 같다");

        // (1) (2) (3) on every heap the game asks.
        boolean hills = true, sums = true, seen = true, sized = true;
        int heaps = 0, tries = 0, most = 0, least = 100, biggest = 0, needTurn = 0;
        for (int level = 0; level < 3; level++) {
            for (int seed = 1; seed <= 40; seed++) {
                BlockCount g = game(seed * 31 + level, level, level);
                int at = -1;
                while (!g.over) {
                    g.turn();
                    if (g.phase != BlockCount.P_SOLVE || g.prob == at) continue;
                    at = g.prob;
                    heaps++;
                    tries += g.tries;
                    most = Math.max(most, g.tries);
                    int n = g.n, cubes = 0;
                    for (int z = 0; z < BlockCount.TALL; z++) for (int c = 0; c < n * n; c++) if (g.tall[c] > z) cubes++;
                    boolean[] s = showsTheLongWay(g.tall, n);
                    BlockCount.turn(g.tall, n, back);
                    boolean[] t = showsTheLongWay(back, n);
                    boolean all = true, firstOnly = true;
                    for (int c = 0; c < n * n; c++) {
                        all &= s[c] || t[(c % n) * n + n - 1 - c / n];
                        firstOnly &= s[c];
                        sized &= g.tall[c] >= 0 && g.tall[c] <= BlockCount.TALL;
                        sums &= g.turned[(c % n) * n + n - 1 - c / n] == g.tall[c];
                    }
                    if (!firstOnly) needTurn++;
                    hills &= BlockCount.hill(g.tall, n);
                    sums &= g.answer == cubes && g.answer == BlockCount.count(g.tall, n);
                    seen &= all && BlockCount.seen(g.tall, n);
                    sized &= n == BlockCount.SIZE[level];
                    least = Math.min(least, g.answer);
                    biggest = Math.max(biggest, g.answer);
                }
            }
        }
        ok(hills, "(1) 생성 조건(중심 단조): 낸 더미 " + heaps + "개 모두 가운데 쪽 기둥이 더 높거나 같다");
        ok(sums && sized, "(2) 정답 = 기둥 높이 합: " + heaps + "개 모두 블록을 층마다 센 수와 같다 (가장 적은 답 " + least + ", 가장 많은 답 " + biggest + ", 기둥은 4층까지)");
        ok(seen, "(3) 숨은 기둥 없음: " + heaps + "개 모두 모든 칸의 윗면이 두 그림 중 하나에 보인다 (돌려야 다 보이는 더미 " + needTurn + "개), 더미 하나에 평균 "
            + tries * 10 / heaps / 10 + "." + tries * 10 / heaps % 10 + "번 (가장 많이 " + most + "번) 만에 나온다");
        ok(BlockCount.count(BlockCount.EXAMPLE, 3) == 16 && BlockCount.hill(BlockCount.EXAMPLE, 3) && BlockCount.seen(BlockCount.EXAMPLE, 3), "    도움말 그림의 답: 16개");

        // Why the two pictures together: of the hills the maker tries, how many show every top in the first picture alone.
        r = new Random(7);
        int made = 0, both = 0, one = 0, stair = 0;
        for (int i = 0; i < 6000; i++) {
            int n = 3 + i % 3;
            BlockCount.heap(r, n, any);
            if (BlockCount.count(any, n) < 2 * n) continue;
            made++;
            if (BlockCount.seen(any, n)) both++;
            boolean first = true;
            for (int c = 0; c < n * n; c++) first &= BlockCount.shows(any, n, c % n, c / n);
            if (!first) continue;
            one++;
            if (any[0] == any[(n - 1) / 2 * n + (n - 1) / 2]) stair++;
        }
        System.out.println("     가운데가 높은 더미 " + made + "개 가운데 두 그림으로 다 보이는 것 " + both + "개, 첫 그림만으로 다 보이는 것 " + one + "개 (그중 뒤 모서리가 가운데와 같은 높이인 것 "
            + stair + "개)");

        // A wrong answer locks answering for 20 seconds.
        BlockCount g = game(9, -1, Game.EASY);
        while (g.phase != BlockCount.P_SOLVE) g.turn();
        for (int s = 1; s < P; s++) g.botAt[s] = 100000; // the bots stay out of this one
        type(g, g.answer + 1);
        ok(g.lock == 200 && g.points[0] == 0, "    오답이면 20초(200틱) 잠긴다: " + g.lock + "틱");
        for (int i = 0; i < 199; i++) g.turn();
        type(g, g.answer);
        ok(g.points[0] == 0 && g.phase == BlockCount.P_SOLVE && !g.typing, "    잠긴 199틱째에는 답을 쓸 수 없다");
        g.turn();
        g.key(0, Game.FIRE);
        type(g, g.answer);
        ok(g.points[0] == 1 && g.solver == 0 && g.phase == BlockCount.P_REST && g.view == 1, "    20초(200틱) 뒤에는 정답이 받아들여진다, 5 는 그림을 돌린다");

        String line = series(Game.NORMAL, Game.NORMAL);
        ok(line.equals(series(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.HARD, Game.EASY));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "보통 하나와 보통 셋 100판: 1등 20번, 평균 1.26문제, 문제마다 평균 47초, 아무도 못 맞힌 문제 1/500";
}
