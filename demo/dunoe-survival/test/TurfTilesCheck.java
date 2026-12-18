/*
 * 잔디 조각 깔기 (G17): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Arrays;

public class TurfTilesCheck {
    static int bad;
    static final int P = TurfTiles.P, W = TurfTiles.W, H = TurfTiles.H, KINDS = TurfTiles.KINDS;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static TurfTiles game(long seed, int me, int others) {
        TurfTiles g = new TurfTiles();
        g.start(seed, new int[] {me, others, others, others, others, others, others, others});
        return g;
    }

    /** A round set up by hand: a bare park, every seat with kind k, 수비, 짝 without a partner, a manhole not yet put down. */
    static TurfTiles staged(int k) {
        TurfTiles g = game(1, Game.NORMAL, Game.NORMAL);
        for (int s = 0; s < P; s++) {
            g.kind[s] = k;
            g.duo[s] = 1;
        }
        return g;
    }

    static boolean put(TurfTiles g, int s, int t, int x, int y) {
        g.phase = TurfTiles.P_LAY;
        g.actor = s;
        return g.lay(s, t, x, y);
    }

    static void skip(TurfTiles g, int s) {
        g.phase = TurfTiles.P_LAY;
        g.actor = s;
        g.giveUp(s);
    }

    static int cells(TurfTiles g, int s) {
        int n = 0;
        for (int c = 0; c < W * H; c++) if (g.park[c] == s + 1) n++;
        return n;
    }

    /** A piece as rows of text, the way TurfTiles.SHAPE writes one. */
    static String draw(int[] c) {
        String s = "";
        for (int y = 0; y < TurfTiles.tall(c); y++) {
            if (y > 0) s += "/";
            for (int x = 0; x < TurfTiles.wide(c); x++) {
                char ch = '.';
                for (int i = 0; i < c.length; i++) if (c[i] == x + 8 * y) ch = i == 0 ? 'N' : '#';
                s += ch;
            }
        }
        return s;
    }

    static int[] mirror(int[] c) {
        int[] r = new int[c.length];
        for (int i = 0; i < c.length; i++) r[i] = TurfTiles.wide(c) - 1 - (c[i] & 7) + (c[i] & ~7);
        return r;
    }

    static String avg(int sum, int n) {
        int v = (int) Math.round(Math.abs(sum) * 100.0 / n);
        return (sum < 0 ? "빼기 " : "") + v / 100 + "." + v / 10 % 10 + v % 10;
    }

    static boolean rules = true;
    static String broke = "";

    static void rule(boolean pass, String what) {
        if (!pass && rules) broke = what;
        rules &= pass;
    }

    static String series(int me, int others) {
        int first = 0, places = 0, mine = 0, all = 0, laid = 0, rounds = 0, ticks = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TurfTiles g = game(seed, me, others);
            int was = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                ticks++;
                if (g.phase == was) continue;
                was = g.phase;
                // The three orders, read as each step begins or goes on.
                if (g.phase == TurfTiles.P_PICK && g.at > 0) {
                    int a = g.order[g.at - 1], b = g.order[g.at];
                    rule(g.total[a] < g.total[b] || g.total[a] == g.total[b] && g.rank[a] < g.rank[b], "고르는 순서");
                } else if (g.phase == TurfTiles.P_MARK && g.at > 0) {
                    int a = g.order[g.at - 1], b = g.order[g.at];
                    rule(g.wood[a] < g.wood[b] || g.wood[a] == g.wood[b] && g.rank[a] < g.rank[b], "맨홀 다음 나무");
                } else if (g.phase == TurfTiles.P_LAY && g.at > 0) {
                    int a = g.order[g.at - 1], b = g.order[g.at];
                    rule(g.kind[a] < g.kind[b] || g.kind[a] == g.kind[b] && g.rank[a] < g.rank[b], "작은 숫자부터 놓기");
                } else if (g.phase == TurfTiles.P_SCORE) {
                    rounds++;
                    int trees = 0, woods = 0;
                    for (int c = 0; c < W * H; c++) if (g.park[c] == TurfTiles.TREE) trees++;
                    for (int s = 0; s < P; s++) {
                        int n = g.kind[s] + 3, on = cells(g, s);
                        woods += g.wood[s];
                        if (g.laid[s] == 1) laid++;
                        rule(g.laid[s] == 1 ? on <= n && on >= (g.atk[s] != 0 ? n : n - TurfTiles.CUT) && g.park[g.spot[s]] == s + 1 : g.laid[s] == -1 && on == 0, "놓인 칸 수");
                        rule(g.partner[s] < 0 || g.partner[g.partner[s]] == s && g.duo[s] == 1, "짝");
                    }
                    rule(trees == woods, "나무 수");
                }
            }
            if (g.place(0) == 1) first++;
            places += g.place(0);
            mine += g.total[0];
            for (int s = 0; s < P; s++) all += g.total[s];
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 일곱 100판: 1등 " + first + "번, 평균 " + avg(places, 100) + "등, 평균 " + avg(mine, 100) + "점 (자리 평균 "
            + avg(all, 800) + "점), 판마다 놓은 사람 " + avg(laid, rounds) + "명, 한 판 " + ticks / 100 + "틱";
    }

    public static void main(String[] args) {
        int[][][] cell = TurfTiles.CELL;
        // (1) The four turns.
        boolean count = true, round = true;
        for (int k = 0; k < KINDS; k++) {
            for (int t = 0; t < 4; t++) count &= cell[k][t].length == k + 3;
            round &= Arrays.equals(TurfTiles.turned(cell[k][3]), cell[k][0]);
        }
        ok(count && round, "(1) 회전 4방향 모양: 일곱 조각 모두 돌려도 칸 수가 그대로이고 (3~9칸), 네 번 돌리면 처음 모양");
        ok(draw(cell[1][0]).equals(".N#/##.") && draw(cell[1][1]).equals("#./#N/.#") && draw(cell[1][2]).equals(".##/#N.") && draw(cell[1][3]).equals("#./N#/.#"),
            "(1) 4번 조각의 네 방향: " + draw(cell[1][0]) + "  " + draw(cell[1][1]) + "  " + draw(cell[1][2]) + "  " + draw(cell[1][3]));
        ok(draw(cell[2][0]).equals("#.../#N##") && draw(cell[2][1]).equals("##/N./#./#.") && draw(cell[2][2]).equals("##N#/...#") && draw(cell[2][3]).equals(".#/.#/.N/##"),
            "(1) 5번 조각의 네 방향: " + draw(cell[2][0]) + "  " + draw(cell[2][1]) + "  " + draw(cell[2][2]) + "  " + draw(cell[2][3]));
        ok(draw(cell[4][1]).equals(".##/#.N/###"), "(1) 구멍이 있는 7번을 한 번 돌리면: " + draw(cell[4][1]));
        boolean flip = true;
        for (int t = 0; t < 4; t++) flip &= !TurfTiles.same(cell[1][t], mirror(cell[1][0])) && !TurfTiles.same(cell[2][t], mirror(cell[2][0]));
        ok(flip, "(1) 뒤집기 불가: 4번과 5번은 어느 방향으로 돌려도 거울에 비친 모양 (" + draw(mirror(cell[1][0])) + ", " + draw(mirror(cell[2][0])) + ") 이 안 된다");
        ok(Arrays.equals(TurfTiles.TURNS, new int[] {4, 2, 4, 4, 4, 1, 1}), "    서로 다른 방향 수: 3번부터 4 2 4 4 4 1 1");
        boolean holes = true;
        for (int k = 0; k < KINDS; k++) {
            // A hole: a cell inside the box that is not the piece's, with the piece on all four sides of it.
            int n = 0;
            int[] c = cell[k][0];
            for (int at = 0; at < 32; at++) {
                boolean in = false, up = false, down = false, left = false, right = false;
                for (int i = 0; i < c.length; i++) {
                    in |= c[i] == at;
                    up |= c[i] == at - 8;
                    down |= c[i] == at + 8;
                    left |= c[i] == at - 1 && (at & 7) > 0;
                    right |= c[i] == at + 1;
                }
                if (!in && up && down && left && right) n++;
            }
            holes &= n == (k == 4 || k == 5 ? 1 : 0);
        }
        ok(holes, "    구멍이 있는 조각은 7번과 8번 둘");

        // (2) Overlap and outside.
        int[] park = new int[W * H];
        boolean inside = true, outside = true;
        for (int k = 0; k < KINDS; k++) {
            for (int t = 0; t < 4; t++) {
                int w = TurfTiles.wide(cell[k][t]), h = TurfTiles.tall(cell[k][t]);
                inside &= TurfTiles.fit(park, k, t, 0, 0, false) == 0 && TurfTiles.fit(park, k, t, W - w, H - h, false) == 0;
                outside &= TurfTiles.fit(park, k, t, -1, 0, false) < 0 && TurfTiles.fit(park, k, t, 0, -1, false) < 0
                    && TurfTiles.fit(park, k, t, W - w + 1, 0, false) < 0 && TurfTiles.fit(park, k, t, 0, H - h + 1, false) < 0;
            }
        }
        ok(inside, "(2) 빈 공원의 네 귀퉁이 안쪽에는 모든 조각이 모든 방향으로 들어간다");
        ok(outside, "(2) 바깥 판정: 왼쪽, 위, 오른쪽, 아래로 한 칸만 나가도 못 놓는다 (모든 조각, 모든 방향)");
        park[2 * W + 2] = 4; // seat 3's piece on (2, 2)
        ok(TurfTiles.fit(park, 6, 0, 0, 0, false) < 0 && TurfTiles.fit(park, 6, 0, 2, 2, false) < 0 && TurfTiles.fit(park, 6, 0, 3, 0, false) == 0,
            "(2) 겹침 판정: 남의 조각이 있는 칸에 걸치면 못 놓는다 (9번을 (0,0) 과 (2,2) 에, 옆 (3,0) 에는 놓인다)");
        park[2 * W + 2] = TurfTiles.TREE;
        ok(TurfTiles.fit(park, 6, 0, 0, 0, false) < 0 && TurfTiles.fit(park, 5, 0, 1, 1, false) == 0,
            "(2) 나무 칸에 걸치면 못 놓는다. 구멍이 있는 8번은 나무를 둘러서 놓인다");
        TurfTiles g = staged(6);
        ok(put(g, 0, 0, 0, 0) && !put(g, 1, 0, 1, 1) && cells(g, 1) == 0 && cells(g, 0) == 9 && put(g, 1, 0, 3, 0),
            "(2) 판 위에서도: 9번 위에 걸친 9번은 거절되고 공원은 그대로, 옆에는 놓인다");

        // (3) 공격 doubles and loses 4; 수비 cuts.
        g = staged(6);
        g.atk[0] = g.atk[1] = 1;
        put(g, 0, 0, 0, 0);
        skip(g, 1);
        put(g, 2, 0, 3, 0);
        skip(g, 3);
        for (int s = 4; s < P; s++) skip(g, s);
        g.settle();
        ok(g.gain[0] == 18 && g.gain[1] == -4 && g.gain[2] == 9 && g.gain[3] == 0,
            "(3) 공격 2배, 실패 빼기 4: 9번을 공격으로 놓으면 " + g.gain[0] + ", 못 놓으면 " + TurfTiles.pts(g.gain[1]) + ", 수비는 " + g.gain[2] + " 과 " + g.gain[3]);
        // 5번 at (0, 0): the number on (1, 1), the others on (0, 0) (0, 1) (2, 1) (3, 1).
        park = new int[W * H];
        park[W + 3] = TurfTiles.TREE;
        int one = TurfTiles.fit(park, 2, 0, 0, 0, true);
        park[0] = TurfTiles.TREE;
        int two = TurfTiles.fit(park, 2, 0, 0, 0, true);
        ok(one == 1 << 4 && two == (1 << 4 | 1 << 1) && TurfTiles.fit(park, 2, 0, 0, 0, false) < 0,
            "(3) 수비는 안 맞는 칸을 두 칸까지 잘라 낸다: 한 칸, 두 칸은 놓이고 공격이면 못 놓는다");
        park[W] = TurfTiles.TREE;
        ok(TurfTiles.fit(park, 2, 0, 0, 0, true) < 0, "(3) 세 칸은 못 자른다");
        // 9번's number is in the middle: without it the eight around would still hang together.
        park = new int[W * H];
        park[W + 1] = TurfTiles.TREE;
        ok(TurfTiles.fit(park, 6, 0, 0, 0, true) < 0 && TurfTiles.fit(park, 2, 0, 0, 0, true) < 0, "(3) 숫자 칸은 못 자른다 (9번의 가운데, 5번의 숫자 칸)");
        park = new int[W * H];
        park[W + 2] = TurfTiles.TREE;
        ok(TurfTiles.fit(park, 2, 0, 0, 0, true) < 0, "(3) 잘라서 조각이 둘로 나뉘면 못 놓는다");
        ok(TurfTiles.fit(new int[W * H], 2, 0, -1, 0, true) == (1 << 1 | 1 << 2) && TurfTiles.fit(new int[W * H], 2, 0, 5, 0, true) == 1 << 4,
            "(3) 공원 밖으로 나간 칸도 잘라 낼 칸이다");
        g = staged(2);
        g.park[W + 3] = TurfTiles.TREE;
        g.atk[1] = 1;
        boolean refused = !put(g, 1, 0, 0, 0);
        put(g, 0, 0, 0, 0);
        for (int s = 1; s < P; s++) skip(g, s);
        g.settle();
        ok(refused && cells(g, 0) == 4 && g.gain[0] == 5, "(3) 한 칸을 잘라 네 칸만 놓아도 5번의 점수는 " + g.gain[0] + " 이다");

        // (4) The sides partners share.
        g = staged(6);
        g.partner[0] = 1;
        g.partner[1] = 0;
        put(g, 0, 0, 0, 0);
        put(g, 1, 0, 3, 0);
        put(g, 2, 0, 0, 3);
        for (int s = 3; s < P; s++) skip(g, s);
        g.settle();
        ok(TurfTiles.edges(g.park, 0, 1) == 3 && TurfTiles.edges(g.park, 0, 2) == 3 && TurfTiles.edges(g.park, 1, 2) == 0 && g.gain[0] == 12 && g.gain[1] == 12 && g.gain[2] == 9,
            "(4) 짝 변 세기: 나란한 9번 둘은 세 변이 닿아 짝이면 9 + 3 = " + g.gain[0] + " 씩, 짝이 아닌 아래 9번은 닿아도 " + g.gain[2]);
        // 5번 on (3,3) (3,4) (4,4) (5,4) (6,4) and 4번 on (5,2) (6,2) (4,3) (5,3): (4,3) touches (3,3) and (4,4), (5,3) touches (5,4).
        g = staged(2);
        g.kind[1] = 1;
        g.partner[0] = 1;
        g.partner[1] = 0;
        put(g, 0, 0, 3, 3);
        put(g, 1, 0, 4, 2);
        for (int s = 2; s < P; s++) skip(g, s);
        g.settle();
        ok(TurfTiles.edges(g.park, 0, 1) == 3 && TurfTiles.edges(g.park, 1, 0) == 3 && g.gain[0] == 8 && g.gain[1] == 7,
            "(4) 5번과 4번이 세 변에서 맞물리면 5 + 3 = " + g.gain[0] + ", 4 + 3 = " + g.gain[1]);
        g = staged(0);
        for (int s = 0; s < P; s++) g.duo[s] = s == g.prio[1] || s == g.prio[3] || s == g.prio[4] || s == g.prio[6] || s == g.prio[7] ? 1 : 0;
        g.pairUp();
        ok(g.partner[g.prio[1]] == g.prio[3] && g.partner[g.prio[3]] == g.prio[1] && g.partner[g.prio[4]] == g.prio[6] && g.partner[g.prio[7]] < 0 && g.partner[g.prio[0]] < 0,
            "    짝은 뽑힌 순서대로 둘씩: 2째와 4째, 5째와 7째, 남은 8째는 짝이 없다");

        // 확인, at the line: five laid pays, six does not.
        String sure = "";
        boolean line = true;
        for (int n = 5; n <= 6; n++) {
            g = staged(0);
            g.duo[0] = g.duo[7] = 0;
            for (int s = 0; s < P; s++) {
                if (s < n) put(g, s, 0, s % 4 * 2, s / 4 * 2);
                else skip(g, s);
            }
            g.settle();
            line &= g.gain[0] == (n == 5 ? 8 : 3) && g.gain[7] == (n == 5 ? 5 : 0) && g.gain[1] == 3;
            sure += (n == 5 ? "" : ", ") + n + "명이 놓으면 " + g.gain[0] + " 과 " + g.gain[7];
        }
        ok(line, "    확인은 놓은 사람이 다섯 이하일 때 5점: 3번을 놓은 자리와 못 놓은 자리가 " + sure);

        // Manholes: +1 on one's own, -1 on another's, and a piece may lie on one.
        g = staged(0);
        g.hole[0] = 1;
        g.hole[2] = 1;
        boolean on = put(g, 0, 0, 0, 0) && put(g, 1, 0, 2, 0);
        for (int s = 2; s < P; s++) skip(g, s);
        g.settle();
        ok(on && g.gain[0] == 4 && g.gain[1] == 2, "    맨홀은 덮을 수 있고, 내 맨홀을 덮으면 3 + 1 = " + g.gain[0] + ", 남의 맨홀을 덮으면 3 빼기 1 = " + g.gain[1]);
        g = game(3, Game.EASY, Game.EASY);
        while (g.phase != TurfTiles.P_MARK) PlayCheck.turn(g);
        g.busy = false;
        int a = g.actor;
        g.wood[a] = 1;
        boolean first = g.mark(a, 9);
        g.phase = TurfTiles.P_MARK;
        g.actor = a;
        ok(first && !g.mark(a, 9) && g.park[9] == TurfTiles.TREE, "    나무나 맨홀이 있는 칸에는 또 못 놓는다");

        // The person: keys, and a round nobody touches.
        g = game(11, -1, Game.NORMAL);
        while (!(g.phase == TurfTiles.P_PICK && g.actor == 0)) PlayCheck.turn(g);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean picked = g.kind[0] == 2;
        while (g.phase != TurfTiles.P_CHOOSE) PlayCheck.turn(g);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '4', Game.LEFT);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean chose = g.handed[0] && g.atk[0] == 1 && g.duo[0] == 0 && g.wood[0] == 1 && g.busy;
        while (!(g.phase == TurfTiles.P_MARK && g.actor == 0)) PlayCheck.turn(g);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean marked = g.park[(H / 2) * W + W / 2] == TurfTiles.TREE;
        while (!(g.phase == TurfTiles.P_LAY && g.actor == 0)) PlayCheck.turn(g);
        for (int i = 0; i < 12; i++) PlayCheck.key(g, '4', Game.LEFT);
        for (int i = 0; i < 12; i++) PlayCheck.key(g, '2', Game.UP);
        boolean corner = g.ax == 0 && g.ay == 0;
        PlayCheck.key(g, '*', 0);
        for (int i = 0; i < 12; i++) PlayCheck.key(g, '6', Game.RIGHT);
        for (int i = 0; i < 12; i++) PlayCheck.key(g, '8', Game.DOWN);
        boolean far = g.turn == 1 && g.ax == W - 2 && g.ay == H - 4;
        ok(picked && chose && marked && corner && far, "    사람 키: 4 6 으로 5번을 고르고, 공격과 나무로 바꿔 내고, 5 로 나무를 심고, 조각은 돌려도 공원 안에서만 움직인다");
        g = game(12, -1, Game.NORMAL);
        int ticks = 0;
        while (!g.over && ticks < 100000) {
            PlayCheck.turn(g);
            ticks++;
        }
        ok(g.over && g.kind[0] == 0, "    아무 키도 누르지 않아도 시간이 대신 두어 판이 끝난다: " + ticks + "틱");

        String pinned = series(Game.HARD, Game.EASY);
        ok(pinned.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(pinned.equals(PINNED), "    봇 100판이 빌드마다 같다: " + pinned);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.EASY, Game.HARD));
        ok(rules, "    위 700판에서 고르는 순서 (점수 낮은 쪽부터), 맨홀 다음 나무, 작은 숫자부터 놓기, 놓인 칸 수가 모두 맞다" + (rules ? "" : ". 어긋난 곳: " + broke));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 일곱 100판: 1등 84번, 평균 1.41등, 평균 40.07점 (자리 평균 19.66점), 판마다 놓은 사람 6.28명, 한 판 861틱";
}
