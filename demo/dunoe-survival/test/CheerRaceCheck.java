/*
 * 몰래 응원 달리기 (G51): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * and 100 seeded races of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 * Colours are numbered 0 ~ 4 (빨강 파랑 초록 노랑 보라), zones 0 ~ 2, squares 0 (the start) ~ 12 (the last).
 */
import javax.microedition.lcdui.Graphics;

public class CheerRaceCheck {
    static int bad;
    static final int P = CheerRace.P, C = CheerRace.COLORS, Z = CheerRace.ZONES;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A race of bots: seat 0 at one level, the nine others at another, on the way to play asked for. */
    static CheerRace bots(long seed, int me, int others, int mode) {
        CheerRace g = new CheerRace();
        g.want = mode;
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** The person at seat 0: the way to play is chosen with the keys, and 빨강 and 파랑 are cheered for. */
    static CheerRace person(long seed, int others, int mode) {
        CheerRace g = bots(seed, -1, others, -1);
        if (mode == 1) PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        while (g.busy) PlayCheck.turn(g);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        return g;
    }

    static boolean mine(CheerRace g) {
        return !g.busy && g.phase == CheerRace.P_TURN && g.order[g.turnAt] == 0;
    }

    /** On to the person's turn (or the end). */
    static void toMine(CheerRace g) {
        while (!g.over && !mine(g)) PlayCheck.turn(g);
    }

    /** On to the moment the last seat of the round has laid, the zones not yet moved. */
    static void toLast(CheerRace g) {
        while (!(g.phase == CheerRace.P_LAID && g.turnAt == P - 1)) {
            if (mine(g)) PlayCheck.key(g, '5', Game.FIRE); // draws, then lays coin by coin
            else PlayCheck.turn(g);
        }
    }

    /** The zones and the flags as given, then the zones are moved: on to the next round's first turn or the end of the race. */
    static void settle(CheerRace g, int[][] zone, int[] pos) {
        toLast(g);
        for (int z = 0; z < Z; z++) System.arraycopy(zone[z], 0, g.zone[z], 0, C);
        System.arraycopy(pos, 0, g.pos, 0, C);
        while (g.phase == CheerRace.P_LAID || g.phase == CheerRace.P_ZONE || g.phase == CheerRace.P_MOVE) PlayCheck.turn(g);
    }

    static String list(int[] a) {
        String s = "";
        for (int i = 0; i < a.length; i++) s += (i > 0 ? " " : "") + a[i];
        return s;
    }

    static int win(int a, int b, int c, int d, int e) {
        return CheerRace.winner(new int[] {a, b, c, d, e});
    }

    static String pts(int a, int b, int c, int d, int e) {
        int[] out = new int[C];
        CheerRace.points(new int[] {a, b, c, d, e}, new int[C], out);
        return list(out);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(CheerRace g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** Every seat but {@code keep} cheers for other colours than it did. */
    static void scramble(CheerRace g, int keep) {
        for (int t = 0; t < P; t++) {
            if (t == keep) continue;
            int a = (g.cheer[t][0] + 1) % C, b = (g.cheer[t][1] + 1) % C;
            g.cheer[t][0] = Math.min(a, b);
            g.cheer[t][1] = Math.max(a, b);
        }
    }

    /** What 어려움 at seat s thinks of laying colour a on the long zone, colour b on the short one and 초록 (its own) on the middle one. */
    static int longZone(CheerRace g, int s, int a, int b) {
        g.hand[0] = a;
        g.hand[1] = b;
        g.hand[2] = 2;
        return g.value(s, 2 + 0 * 3 + 1 * 9);
    }

    static int rounds, quits, twice, moved0;

    static String series(int me, int others, int mode) {
        int first = 0, places = 0, mineSum = 0, all = 0;
        rounds = quits = twice = moved0 = 0;
        for (int seed = 1; seed <= 100; seed++) {
            CheerRace g = bots(seed, me, others, mode);
            int r = -1, gave = 0;
            while (!g.over) {
                if (g.round != r) {
                    r = g.round;
                    gave = 0;
                }
                int before = g.gaveUp;
                PlayCheck.turn(g);
                if (g.gaveUp >= 0 && g.gaveUp != before && ++gave > 1) twice++;
                if (g.gaveUp >= 0 && g.gaveUp != before) quits++;
            }
            if (g.place(0) == 1) first++;
            places += g.place(0);
            mineSum += g.score[0];
            for (int s = 0; s < P; s++) all += g.score[s];
            rounds += g.round + (g.round < CheerRace.ROUNDS ? 1 : 0);
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 아홉, " + CheerRace.MODE[mode] + " 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10
            + places % 10 + "등, 평균 " + mineSum / 100 + "." + mineSum % 100 / 10 + mineSum % 10 + "점 (자리 평균 " + all / 1000 + "." + all % 1000 / 100 + all % 1000 / 10 % 10 + "점), 한 판에 평균 "
            + rounds / 100 + "." + rounds % 100 / 10 + "판, 차례 포기 " + quits + "번";
    }

    public static void main(String[] args) {
        // (1) The colour alone at the most goes; where the most is shared, the colour alone at the next most.
        ok(win(3, 3, 2, 0, 1) == 2 && win(4, 1, 1, 0, 0) == 0 && win(3, 3, 2, 2, 1) == 4 && win(2, 2, 1, 1, 0) == -1 && win(2, 2, 2, 2, 2) == -1 && win(0, 0, 0, 0, 0) == -1
            && win(0, 5, 0, 0, 0) == 1, "(1) 가장 많은 색이 여럿이면 다음 색: 동전이 3 3 2 0 1 이면 초록(" + win(3, 3, 2, 0, 1) + "번), 3 3 2 2 1 이면 보라(" + win(3, 3, 2, 2, 1)
            + "번)가 가고, 2 2 1 1 0 과 2 2 2 2 2 는 아무도 못 간다(" + win(2, 2, 1, 1, 0) + "). 동전이 없는 색은 못 간다");
        CheerRace g = person(11, Game.NORMAL, 0);
        settle(g, new int[][] {{3, 3, 2, 0, 1}, {2, 2, 1, 1, 0}, {0, 5, 0, 0, 0}}, new int[C]);
        ok(list(g.pos).equals("0 4 1 0 0") && g.round == 1, "(1) 판에서: 1칸 구역은 빨강과 파랑이 겹쳐 초록이 1칸, 2칸 구역은 모두 겹쳐 아무도 못 가고, 4칸 구역은 파랑이 4칸 간다: " + list(g.pos));

        // (2) A flag that comes home in the 1 zone ends the race: the other zones are not moved.
        g = person(12, Game.NORMAL, 0);
        settle(g, new int[][] {{5, 0, 0, 0, 0}, {0, 5, 0, 0, 0}, {0, 0, 5, 0, 0}}, new int[] {11, 3, 3, 0, 0});
        ok(g.phase == CheerRace.P_REVEAL && list(g.pos).equals("12 3 3 0 0") && g.went[1] == -1 && g.went[2] == -1,
            "(2) 1칸 구역에서 끝나면 나머지 생략: 빨강이 1칸 구역에서 끝 칸에 닿자 달리기가 끝나고 2칸, 4칸 구역의 파랑과 초록은 그대로다: " + list(g.pos));

        // (3) Places and points.
        ok(pts(12, 7, 5, 3, 1).equals("3 2 1 0 0") && pts(12, 7, 7, 3, 1).equals("3 1 1 0 0") && pts(12, 7, 7, 7, 1).equals("3 1 1 1 0") && pts(12, 7, 5, 5, 1).equals("3 2 0 0 0"),
            "(3) 공동 2등 점수: 12 7 5 3 1 칸이면 " + pts(12, 7, 5, 3, 1) + "점, 둘이 공동 2등(12 7 7 3 1)이면 " + pts(12, 7, 7, 3, 1) + " 로 그 색들 1점씩이고 3등은 0점, 셋이 공동 2등이면 "
                + pts(12, 7, 7, 7, 1) + ", 공동 3등은 " + pts(12, 7, 5, 5, 1));
        g = person(13, Game.NORMAL, 0);
        settle(g, new int[][] {{0, 0, 5, 0, 0}, new int[C], new int[C]}, new int[] {7, 7, 11, 3, 1});
        int same = 0;
        for (int s = 1; s < P; s++) if (g.score[s] == g.pts[g.cheer[s][0]] + g.pts[g.cheer[s][1]]) same++;
        while (!g.over) PlayCheck.turn(g);
        ok(list(g.pts).equals("1 1 3 0 0") && g.score[0] == 2 && same == P - 1 && g.note(0).equals("빨강 파랑 2점"),
            "(3) 판에서: 빨강과 파랑을 응원한 나는 공동 2등 둘로 1 + 1 = " + g.score[0] + "점이고, 다른 아홉 자리도 응원한 두 색의 점수 합이다 (내 등수 " + g.place(0) + "등)");

        // (4) The box: thirty coins, each seat's three, and none is lost or made.
        int broken = 0, looked = 0, start = 0, all;
        for (int seed = 1; seed <= 20; seed++) {
            g = bots(seed, seed % 3, (seed + 1) % 3, seed % 2);
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase < CheerRace.P_TURN) continue;
                looked++;
                for (int c = 0; c < C; c++) {
                    int n = g.box[c], fans = 0;
                    for (int z = 0; z < Z; z++) n += g.zone[z][c];
                    for (int i = g.laid; i < g.nhand; i++) if (g.hand[i] == c) n++;
                    for (int s = 0; s < P; s++) if (g.cheer[s][0] == c || g.cheer[s][1] == c) fans++;
                    if (n != P - fans) broken++;
                }
            }
            all = 0;
            for (int c = 0; c < C; c++) all += g.box[c];
            if (all == 30) start++;
        }
        ok(broken == 0 && start == 20, "(4) 상자 30개 보존: 스무 판의 걸음 " + looked + "번마다 색마다 상자와 구역과 손의 동전을 더하면 열에서 그 색을 응원하는 자리 수를 뺀 수이고(어긋남 " + broken
            + "번), 끝난 뒤 상자는 30개다");

        // (5) Giving a turn up.
        g = person(14, Game.NORMAL, 0);
        toMine(g);
        int[] was = (int[]) g.order.clone();
        int at = g.turnAt, laidBefore = 0, laidAfter = 0;
        for (int z = 0; z < Z; z++) for (int c = 0; c < C; c++) laidBefore += g.zone[z][c];
        PlayCheck.key(g, '*', 0);
        for (int z = 0; z < Z; z++) for (int c = 0; c < C; c++) laidAfter += g.zone[z][c];
        boolean gave = g.gaveUp == 0 && "포기".equals(g.table.said(0)) && laidAfter == laidBefore && g.phase == CheerRace.P_LAID;
        while (g.round == 0) PlayCheck.turn(g);
        boolean turned = g.order[P - 1] == 0 && g.order[0] == was[(at + 1) % P];
        for (int i = 0; i < P; i++) turned &= g.order[i] == was[(at + 1 + i) % P];
        ok(gave && turned, "(5) 포기 뒤 순번: " + (at + 1) + "번째 차례에 * 로 포기하면 동전을 놓지 않고, 다음 판에는 내가 맨 끝(" + (P) + "번)이고 내 다음 자리였던 " + g.seat(was[(at + 1) % P])
            + " 자리가 1번이다: " + list(was) + " 다음에 " + list(g.order));
        toMine(g);
        g.gaveUp = 3;
        PlayCheck.key(g, '*', 0);
        boolean refused = g.gaveUp == 3 && g.why && mine(g);
        PlayCheck.key(g, '5', Game.FIRE);
        ok(refused && g.nhand == 3, "    한 판에 한 명만: 이미 포기한 자리가 있으면 * 가 듣지 않고, 5 로 동전 셋을 뽑는다");
        g = person(15, Game.NORMAL, 0);
        toMine(g);
        was = (int[]) g.order.clone();
        while (g.round == 0) {
            if (mine(g)) PlayCheck.key(g, '5', Game.FIRE);
            else PlayCheck.turn(g);
        }
        ok(list(was).equals(list(g.order)), "    아무도 포기하지 않으면 다음 판의 순번은 그대로다");

        // The keys and the clocks.
        g = person(16, Game.NORMAL, 0);
        toMine(g);
        PlayCheck.key(g, '5', Game.FIRE);
        int c0 = g.hand[0], c1 = g.hand[1], c2 = g.hand[2], z1 = g.zone[1][c0], z2 = g.zone[2][c1];
        boolean drew = g.nhand == 3 && g.laid == 0;
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean two = g.zone[1][c0] == z1 + 1 && g.zone[2][c1] == z2 + 1 && g.laid == 2 && mine(g);
        int z0 = g.zone[2][c2];
        PlayCheck.key(g, '5', Game.FIRE);
        ok(drew && two && g.zone[2][c2] == z0 + 1 && g.phase == CheerRace.P_LAID && "놓음".equals(g.table.said(0)), "    키: 5 로 셋을 뽑고, 4 6 으로 구역을 골라 5 로 하나씩 놓는다. 셋째를 놓으면 차례가 끝난다");
        g = bots(17, -1, Game.NORMAL, -1);
        for (int i = 0; i < CheerRace.MODE_T; i++) PlayCheck.turn(g);
        boolean chose = g.phase == CheerRace.P_CHEER && g.mode == 0;
        while (g.busy) PlayCheck.turn(g);
        for (int i = 0; i < CheerRace.CHEER_T - 1; i++) PlayCheck.turn(g);
        boolean waiting = g.phase == CheerRace.P_CHEER;
        PlayCheck.turn(g);
        boolean cheered = g.phase >= CheerRace.P_TURN && g.cheer[0][0] >= 0 && g.cheer[0][1] > g.cheer[0][0];
        toMine(g);
        int before = 0, after = 0;
        for (int c = 0; c < C; c++) before += g.zone[0][c];
        for (int i = 0; i < CheerRace.TURN_T; i++) PlayCheck.turn(g);
        for (int c = 0; c < C; c++) after += g.zone[0][c];
        ok(chose && waiting && cheered && after == before + 3 && g.phase == CheerRace.P_LAID, "    시간 초과: 길은 10초 뒤 곧은 길, 응원할 색은 20초 뒤 시드가 둘을 고르고, 차례는 20초 뒤 동전 셋이 뽑혀 고른 구역(1칸)에 놓인다");

        // 웅덩이 길: the zones, the puddles, the piles.
        int[] p = {4, 6, 9, 10, 11}, l = new int[C];
        String stops = "";
        for (int c = 0; c < C; c++) stops += (c > 0 ? " " : "") + (p[c] + CheerRace.advance(p, l, c, c == 4 ? 1 : c == 3 ? 2 : 3, 1));
        int[] q = {4, 0, 0, 0, 0};
        CheerRace.advance(q, new int[C], 0, 4, 0);
        ok(stops.equals("6 9 11 11 12") && q[0] == 8 && CheerRace.STEP[1][2] == 3, "    웅덩이 길: 구역은 1 2 3칸이고, 여섯째와 열한째 칸은 지나가다 멈춘다 (4 6 9 10 11번 칸에서 3 3 3 2 1칸을 가면 " + stops
            + "번 칸). 곧은 길에서는 4번 칸에서 4칸을 가면 " + q[0] + "번 칸이다");
        p = new int[] {3, 5, 0, 0, 0};
        l = new int[C];
        int[] out = new int[C];
        CheerRace.advance(p, l, 0, 2, 1); // 빨강 climbs on 파랑
        boolean climbed = p[0] == 5 && l[0] == 1 && l[1] == 0;
        CheerRace.points(p, l, out);
        boolean topAhead = out[0] == 3 && out[1] == 2;
        CheerRace.advance(p, l, 1, 1, 1); // 파랑 goes and carries 빨강
        boolean carried = p[0] == 6 && p[1] == 6 && l[0] == 1 && l[1] == 0;
        CheerRace.advance(p, l, 2, 1, 1); // 초록 leaves the start alone
        boolean alone = p[2] == 1 && p[3] == 0 && p[4] == 0;
        CheerRace.advance(p, l, 0, 2, 1); // 빨강, on top, goes alone
        boolean left = p[0] == 8 && l[0] == 0 && p[1] == 6;
        p = new int[] {11, 11, 4, 0, 0};
        l = new int[] {0, 1, 0, 0, 0};
        CheerRace.advance(p, l, 0, 1, 1);
        CheerRace.points(p, l, out);
        ok(climbed && topAhead && carried && alone && left && list(out).equals("2 3 1 0 0"), "    웅덩이 길: 멈춘 칸에 깃발이 있으면 그 위에 업히고 위가 앞 등수다. 밑의 깃발이 가면 업힌 깃발도 함께 가고, 위의 깃발은 혼자 간다. "
            + "출발 칸에서는 업히지 않는다. 업힌 채 끝 칸에 닿으면 위의 깃발이 1등이다 (" + list(out) + "점)");
        g = person(18, Game.NORMAL, 1);
        settle(g, new int[][] {{0, 0, 0, 5, 0}, {5, 0, 0, 0, 0}, {0, 5, 0, 0, 0}}, new int[] {3, 4, 0, 0, 0});
        ok(g.mode == 1 && list(g.pos).equals("5 6 0 1 0"), "    웅덩이 길 판에서: 3번 칸의 빨강이 2칸 가서 5번 칸에, 4번 칸의 파랑은 3칸 구역인데 웅덩이(6번 칸)에서 멈춘다: " + list(g.pos));

        // What a seat cannot know: nobody's two colours but its own.
        int lays = 0, differ = 0, shots = 0, shown = 0;
        for (int seed = 1; seed <= 6; seed++) {
            CheerRace a = person(seed, 1 + seed % 2, seed % 2), b = person(seed, 1 + seed % 2, seed % 2);
            while (!a.over && a.phase < CheerRace.P_REVEAL) {
                int[][] kept = new int[P][];
                for (int t = 0; t < P; t++) kept[t] = (int[]) b.cheer[t].clone();
                boolean bot = a.busy && a.phase == CheerRace.P_TURN;
                scramble(b, 0); // the screen: every other seat cheers for something else
                shots++;
                if (!painted(a).equals(painted(b))) shown++;
                for (int t = 0; t < P; t++) System.arraycopy(kept[t], 0, b.cheer[t], 0, 2);
                if (bot) { // the seat about to lay: every seat but it cheers for something else
                    scramble(b, a.order[a.turnAt]);
                    lays++;
                }
                if (mine(a)) {
                    PlayCheck.key(a, '5', Game.FIRE);
                    PlayCheck.key(b, '5', Game.FIRE);
                } else {
                    PlayCheck.turn(a);
                    PlayCheck.turn(b);
                }
                if (bot && (a.gaveUp != b.gaveUp || a.lastN != b.lastN || !list(a.lastC).equals(list(b.lastC)) || !list(a.lastZ).equals(list(b.lastZ)))) differ++;
                for (int t = 0; t < P; t++) System.arraycopy(kept[t], 0, b.cheer[t], 0, 2);
            }
        }
        ok(lays > 200 && differ == 0 && shown == 0, "    봇의 판단 입력과 그리기 상태에 숨은 값이 없다: 봇이 동전을 놓는 " + lays + "번마다 다른 자리의 응원 색을 모두 바꿔도 놓은 구역과 포기 여부가 같고(다른 것 " + differ
            + "번), 내 화면 " + shots + "장도 남의 응원 색을 모두 바꾼 판과 글자와 칠까지 같다(다른 것 " + shown + "장). 응원 색은 달리기가 끝나야 열린다");
        g = person(3, Game.NORMAL, 0);
        toMine(g);
        String mineShot = painted(g);
        g.cheer[0][1] = 4;
        ok(!mineShot.equals(painted(g)), "    내 응원 색은 내 화면에 보인다 (바꾸면 화면이 달라진다)");

        // 어려움 takes a seat to like a colour only where that seat has laid it so: not by the colour's number.
        g = bots(1, Game.HARD, Game.HARD, 0);
        while (g.busy) PlayCheck.turn(g);
        PlayCheck.turn(g); // the race begins: nobody has laid a coin
        int first = g.order[0];
        g.cheer[first][0] = 2;
        g.cheer[first][1] = 3;
        int redLong = longZone(g, first, 0, 4), purpleLong = longZone(g, first, 4, 0);
        for (int t = 0; t < P; t++) if (t != first) g.lean[t][4] = 2; // every other seat has laid 보라 in the long zone, and nothing else
        int red2 = longZone(g, first, 0, 1), blue2 = longZone(g, first, 1, 0), purple2 = longZone(g, first, 4, 0), other2 = longZone(g, first, 0, 4);
        ok(g.phase == CheerRace.P_TURN && g.turnAt == 0 && redLong == purpleLong && red2 == blue2 && purple2 < other2,
            "    어려움의 색 읽기: 아무도 놓지 않은 1라운드에는 빨강을 긴 구역에 놓는 값과 보라를 놓는 값이 같다 (" + redLong + " 과 " + purpleLong + "). 남들이 보라만 긴 구역에 놓은 뒤에는 보라를 보내는 값만 낮고 ("
                + purple2 + " < " + other2 + ") 빨강과 파랑은 같다 (" + red2 + " 과 " + blue2 + ")");

        // Blind keys: * alone, and no key at all, both end a race.
        int longest = 0, idle = 0;
        boolean ended = true;
        for (int seed = 1; seed <= 100; seed++) {
            g = bots(seed, -1, Game.NORMAL, -1);
            int t = 0;
            for (; t < 30000 && !g.over; t++) {
                if (!g.busy && t % 10 == 0) PlayCheck.key(g, '*', 0);
                PlayCheck.turn(g);
            }
            ended &= g.over;
            longest = Math.max(longest, t);
            g = bots(seed, -1, Game.NORMAL, -1);
            for (t = 0; t < 30000 && !g.over; t++) PlayCheck.turn(g);
            ended &= g.over;
            idle = Math.max(idle, t);
        }
        ok(ended, "    1초마다 * 만 눌러도, 아무 키도 안 눌러도 판이 끝난다: 보통 상대 100판씩 모두, 가장 긴 판 " + longest + "틱과 " + idle + "틱");

        String line = series(Game.HARD, Game.EASY, 0);
        ok(line.equals(series(Game.HARD, Game.EASY, 0)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(twice == 0, "    한 판에 포기는 한 명까지다 (봇 100판에서 두 명이 포기한 판 " + twice + ")");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY, 0));
        System.out.println("     " + series(Game.EASY, Game.EASY, 0));
        System.out.println("     " + series(Game.HARD, Game.NORMAL, 0));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL, 0));
        System.out.println("     " + series(Game.HARD, Game.HARD, 0));
        System.out.println("     " + series(Game.HARD, Game.EASY, 1));
        System.out.println("     " + series(Game.NORMAL, Game.EASY, 1));
        System.out.println("     " + series(Game.HARD, Game.NORMAL, 1));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL, 1));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 아홉, 곧은 길 100판: 1등 30번, 평균 3.25등, 평균 2.53점 (자리 평균 1.84점), 한 판에 평균 4.9판, 차례 포기 176번";
}
