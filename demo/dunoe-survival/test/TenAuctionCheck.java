/*
 * 열 만들기 경매 (G47): the rules the plan lists, checked on the game itself, the reader the two sum games share
 * (Formula.java) against sums reckoned by hand and against 수식 신호등's reader, and 100 seeded rounds of bots whose
 * outcome is pinned. Nothing is hidden in this game, so there is no line about what a seat cannot know.
 * Run by the build; a FAIL fails it.
 */
import java.lang.reflect.Field;
import java.util.Random;

public class TenAuctionCheck {
    static int bad;
    static final int P = TenAuction.P, LOTS = TenAuction.LOTS, ADD = Formula.ADD, SUB = Formula.SUB, MUL = Formula.MUL, DIV = Formula.DIV;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static TenAuction game(long seed, int me, int others) {
        TenAuction g = new TenAuction();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        while (g.busy) PlayCheck.turn(g);
        return g;
    }

    /** The lot that ended is handed over and the next one is up (or the round is over, or the person lays its row out). */
    static void on(TenAuction g) {
        while (g.phase == TenAuction.P_SOLD) PlayCheck.turn(g);
        while (g.busy) PlayCheck.turn(g);
    }

    static void passes(TenAuction g, int n) {
        for (int i = 0; i < n; i++) g.act(g.turn, 0);
    }

    static void give(TenAuction g, int s, int... tiles) {
        g.nt[s] = tiles.length;
        System.arraycopy(tiles, 0, g.row[s], 0, tiles.length);
        g.read(s);
    }

    /** Lot {@code at} becomes these tiles and comes up afresh, seat {@code lead} first. */
    static void lot(TenAuction g, int lead, int a, int b) {
        g.lot[g.at][0] = a;
        g.lot[g.at][1] = b;
        g.first = ((lead - g.at) % P + P) % P;
        g.startLot();
        while (g.busy) PlayCheck.turn(g);
    }

    static int cubes(TenAuction g, int s) {
        int k = 0;
        for (int c = 1; c <= TenAuction.CUBES; c++) if (g.cube[s][c]) k++;
        return k;
    }

    static int tiles(TenAuction g) {
        int k = 0;
        for (int s = 0; s < P; s++) k += g.nt[s];
        return k;
    }

    static boolean reads(int[] e, long n, long d) {
        return Formula.whole(e, e.length) && Formula.value(e, e.length) && Formula.num == n && Formula.den == d;
    }

    /** Whether the tiles t[0..n) can be laid as a sum of exactly 10: every order, by the check's own walk. */
    static boolean makesTen(int[] t, int n, int[] row, int at, boolean[] used) {
        if (at == n) return Formula.whole(row, n) && Formula.value(row, n) && Formula.num == 10 && Formula.den == 1;
        for (int i = 0; i < n; i++) {
            if (used[i] || Formula.sign(t[i]) != (at % 2 == 1)) continue;
            used[i] = true;
            row[at] = t[i];
            boolean yes = makesTen(t, n, row, at + 1, used);
            used[i] = false;
            if (yes) return true;
        }
        return false;
    }

    static boolean ten(TenAuction g, int a, int b, int c) {
        int[] t = new int[6];
        int n = 0;
        for (int i : new int[] {a, b, c}) for (int k = 0; i >= 0 && k < g.size(i); k++) t[n++] = g.lot[i][k];
        return n % 2 == 1 && makesTen(t, n, new int[6], 0, new boolean[6]);
    }

    /** How many sets of one to three lots can be laid as 10. */
    static int ways(TenAuction g) {
        int ways = 0;
        for (int a = 0; a < LOTS; a++) {
            if (ten(g, a, -1, -1)) ways++;
            for (int b = a + 1; b < LOTS; b++) {
                if (ten(g, a, b, -1)) ways++;
                for (int c = b + 1; c < LOTS; c++) if (ten(g, a, b, c)) ways++;
            }
        }
        return ways;
    }

    static String series(int me, int others) {
        int first = 0, places = 0, tens = 0, mine = 0, won = 0, clash = 0, dropped = 0, none = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TenAuction g = game(seed, me, others);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            if (g.ten >= 0) tens++;
            if (g.ten == 0) mine++;
            won += g.ended[TenAuction.WON];
            clash += g.ended[TenAuction.CLASH];
            dropped += g.ended[TenAuction.DROPPED];
            for (int s = 0; s < P; s++) if (!g.valid[s]) none++;
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 넷 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 10 을 만들어 끝난 판 " + tens
            + " (그 가운데 첫 자리가 " + mine + "), 낙찰 " + won + " 맞불 " + clash + " 버린 묶음 " + dropped + ", 수식이 안 된 자리 " + none;
    }

    public static void main(String[] args) throws Exception {
        // ---- (1) a cube that was put down is gone, won or lost ----
        TenAuction g = game(11, Game.EASY, Game.EASY);
        int lead0 = g.turn, a = g.turn, size = g.size(0);
        g.act(a, 3);
        int b = g.turn;
        boolean low = !g.may(b, 2) && !g.may(a, 3) && g.may(b, 4);
        g.act(b, 5);
        passes(g, P - 2);
        boolean open = g.phase == TenAuction.P_BID && g.turn == a;
        passes(g, 1);
        boolean sold = g.end == TenAuction.WON && g.highSeat == b && !g.cube[a][3] && !g.cube[b][5];
        on(g);
        ok(low && open && sold && g.nt[b] == size && g.nt[a] == 0 && cubes(g, a) == 9 && cubes(g, b) == 9 && g.at == 1,
            "(1) 낸 큐브는 져도 사라진다: 3 을 낸 자리는 5 에 져서 타일 없이 큐브 9개, 5 를 낸 자리가 한 바퀴 뒤 타일 " + size + "개를 가져가고 큐브 9개 (더 작은 큐브와 제 큐브 위에는 못 낸다)");

        // ---- (2) the same number is a clash ----
        int lead1 = g.turn, x = g.turn, had = tiles(g);
        g.act(x, 4);
        int y = g.turn;
        boolean may = g.may(y, 4) && !g.may(x, 4);
        g.act(y, 4);
        boolean clash = g.end == TenAuction.CLASH && !g.cube[x][4] && !g.cube[y][4];
        on(g);
        ok(may && clash && tiles(g) == had && g.at == 2, "(2) 같은 수 맞불이면 폐기: 4 에 4 를 내자 타일은 아무에게도 안 가고(타일 수 " + had + " 그대로) 두 큐브가 다 사라진다");
        int lead2 = g.turn, left = 0;
        for (int s = 0; s < P; s++) left += cubes(g, s);
        passes(g, P);
        boolean dropped = g.end == TenAuction.DROPPED;
        on(g);
        int still = 0;
        for (int s = 0; s < P; s++) still += cubes(g, s);
        ok(dropped && tiles(g) == had && still == left && g.at == 3 && lead1 == (lead0 + 1) % P && lead2 == (lead0 + 2) % P,
            "    아무도 안 내면 타일을 버린다 (큐브 " + left + "개 그대로). 선은 묶음마다 한 자리씩 옮겨 간다: " + lead0 + " " + lead1 + " " + lead2);
        give(g, g.turn, 1, ADD, 2, ADD, 3, ADD);
        lot(g, g.turn, 4, 5);
        int full = g.turn;
        ok(!g.fits[full] && !g.may(full, 9) && g.fits[(full + 1) % P], "    타일은 일곱 개까지: 여섯 개를 든 자리는 두 개짜리 묶음에 못 낸다");

        // ---- (3) what a row reads ----
        boolean rows = !Formula.whole(new int[] {1, 2, ADD, 3}, 4) && !Formula.whole(new int[] {ADD, 5}, 2) && !Formula.whole(new int[] {5, ADD}, 2)
            && !Formula.whole(new int[] {5, ADD, MUL, 5}, 4) && Formula.whole(new int[] {7}, 1);
        give(g, 0, 5, ADD, 5, 3);
        boolean all = !g.valid[0];
        give(g, 0, 5, ADD, 5);
        all &= g.valid[0] && g.isTen(0);
        boolean sums = reads(new int[] {2, ADD, 3, MUL, 4}, 14, 1) && reads(new int[] {7, DIV, 2, MUL, 4}, 14, 1) && reads(new int[] {9, SUB, 8, DIV, 4}, 7, 1)
            && reads(new int[] {1, DIV, 3, ADD, 1, DIV, 6}, 1, 2) && reads(new int[] {2, SUB, 9}, -7, 1) && reads(new int[] {8, DIV, 3, DIV, 4, MUL, 9}, 6, 1);
        ok(rows && all && sums, "(3) 수식 평가: 숫자 둘이 붙으면 수식이 아니고, 가진 타일을 다 써야 하고(5 + 5 에 3 이 남으면 미완), 곱하기와 나누기가 먼저다 "
            + "(2 + 3 x 4 = 14, 7 ÷ 2 x 4 = 14, 9 - 8 ÷ 4 = 7, 1 ÷ 3 + 1 ÷ 6 = 1/2, 2 - 9 = -7, 8 ÷ 3 ÷ 4 x 9 = 6)");
        Field fn = EquationLights.class.getDeclaredField("VN"), fd = EquationLights.class.getDeclaredField("VD");
        fn.setAccessible(true);
        fd.setAccessible(true);
        Random r = new Random(47);
        int same = 0, read = 0;
        for (int i = 0; i < 2000; i++) {
            int n = 1 + 2 * r.nextInt(5);
            int[] e = new int[n];
            for (int k = 0; k < n; k++) e[k] = k % 2 == 0 ? 1 + r.nextInt(9) : ADD + r.nextInt(4);
            if (EquationLights.eval(e, 0, n) != 0) continue;
            read++;
            long vn = ((long[]) fn.get(null))[0], vd = ((long[]) fd.get(null))[0];
            if (Formula.value(e, n) && Formula.num == vn && Formula.den == vd) same++;
        }
        ok(read > 1900 && same == read, "    수식 신호등의 평가기와 같은 값: 무작위 수식 " + read + "개(타일 1 ~ 9개)가 분수까지 모두 같다");

        // ---- (4) a row that reads 10 ends the round at once ----
        g = game(12, Game.EASY, Game.EASY);
        int s = g.turn;
        give(g, s, 4, ADD);
        lot(g, s, 6, -1);
        boolean wants = g.wantOk[s] && g.wantN[s] == 10 && g.wantD[s] == 1 && !g.isTen(s);
        g.act(s, 1);
        passes(g, P - 1);
        on(g);
        String places = "";
        for (int i = 0; i < P; i++) places += g.place(i);
        ok(wants && g.over && g.ten == s && g.place(s) == 1 && g.at == 0 && places.replace("1", "").length() == P - 1,
            "(4) 10 이면 즉시 끝: 4 + 를 든 자리가 첫 묶음 6 을 가져가자 스물세 묶음을 남기고 판이 끝나고 그 자리가 1등이다 (등수 " + places + ")");
        g = game(13, -1, Game.EASY);
        PlayCheck.key(g, '5', Game.FIRE); // the list is read: the first lot
        while (g.busy) PlayCheck.turn(g);
        give(g, 0, MUL, 5);
        lot(g, 0, 2, -1);
        g.act(0, 1);
        passes(g, P - 1);
        on(g);
        boolean laying = g.phase == TenAuction.P_FORM && !g.valid[0] && g.nt[0] == 3 && g.tc == 2 && "완성".equals(g.soft());
        PlayCheck.key(g, '5', Game.FIRE); // the 2 is picked up, carried two places left and put down: 2 x 5
        PlayCheck.key(g, '4', Game.LEFT);
        PlayCheck.key(g, '4', Game.LEFT);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean laid = g.isTen(0) && !g.over && g.row[0][0] == 2 && g.row[0][1] == MUL && g.row[0][2] == 5;
        PlayCheck.key(g, 0, Game.SOFT);
        ok(laying && laid && g.over && g.ten == 0 && g.place(0) == 1 && g.score() == 100,
            "(4) 사람은 딴 타일을 손으로 줄 세운다: x 5 에 2 를 따서 맨 앞으로 옮기고 「완성」을 누르면 2 x 5 = 10 으로 바로 이긴다");
        g = game(13, -1, Game.EASY);
        PlayCheck.key(g, '5', Game.FIRE);
        while (g.busy) PlayCheck.turn(g);
        give(g, 0, MUL, 5);
        lot(g, 0, 2, -1);
        g.act(0, 1);
        passes(g, P - 1);
        on(g);
        int ticks = 0;
        while (g.phase == TenAuction.P_FORM) {
            PlayCheck.turn(g);
            ticks++;
        }
        while (g.busy) PlayCheck.turn(g);
        ok(ticks == TenAuction.FORM_T && !g.over && !g.valid[0] && g.at == 1, "    줄 세우기 시간 초과: " + ticks + "틱 뒤 놓인 그대로(x 5 2, 미완) 다음 묶음으로 간다");
        int waited = 0;
        while (g.turn != 0 || g.phase != TenAuction.P_BID) {
            if (g.phase == TenAuction.P_BID) g.act(g.turn, 0);
            on(g);
        }
        int lotNow = g.at;
        while (g.turn == 0 && g.at == lotNow && g.phase == TenAuction.P_BID) {
            PlayCheck.turn(g);
            waited++;
        }
        ok(waited == TenAuction.BID_T && g.said.equals("내가 넘겼어요"), "    차례 시간 초과: " + waited + "틱 뒤 넘긴다");

        // ---- (5) after the last lot ----
        g = null;
        int seedEnd = 0;
        for (int seed = 1; seed <= 100 && g == null; seed++) {
            TenAuction t = game(seed, Game.EASY, Game.EASY);
            while (!t.over) PlayCheck.turn(t);
            if (t.ten < 0) {
                g = t;
                seedEnd = seed;
            }
        }
        if (g == null) {
            ok(false, "(5) 쉬움 다섯의 100판 가운데 스물네 묶음까지 간 판이 없다");
            System.exit(1);
        }
        boolean ran = g.ended[TenAuction.WON] + g.ended[TenAuction.CLASH] + g.ended[TenAuction.DROPPED] == LOTS;
        boolean[] valid = {true, false, true, true, false};
        long[] vn = {9, 0, 21, 11, 0}, vd = {1, 1, 2, 1, 1};
        System.arraycopy(valid, 0, g.valid, 0, P);
        System.arraycopy(vn, 0, g.vn, 0, P);
        System.arraycopy(vd, 0, g.vd, 0, P);
        places = "";
        for (int i = 0; i < P; i++) places += g.place(i);
        g.ten = 4;
        String withTen = "";
        for (int i = 0; i < P; i++) withTen += g.place(i);
        ok(ran && places.equals("25125") && withTen.equals("35231"), "(5) 스물네 묶음 뒤(시드 " + seedEnd + "): 10 에 가까운 순이고 수식이 안 된 자리는 몇이든 꼴찌(5등)다. 값 9, 미완, 21/2, 11, 미완 = 등수 " + places
            + " (10 을 만든 자리가 있으면 그 자리가 1등: " + withTen + ")");

        // ---- the list ----
        int least = 99, count = 0;
        boolean lots = true;
        for (int seed = 1; seed <= 100; seed++) {
            TenAuction t = game(seed, Game.EASY, Game.EASY);
            int w = ways(t);
            least = Math.min(least, w);
            for (int i = 0; i < LOTS; i++) {
                for (int k = 0; k < t.size(i); k++) lots &= t.lot[i][k] >= 1 && t.lot[i][k] <= DIV;
                count += t.size(i);
            }
        }
        ok(lots && least >= 2, "    타일 목록: 시드 100개 모두 스물네 묶음이고(타일 평균 " + count / 100 + "개) 10 을 만들 수 있는 묶음 조합(셋까지)이 둘 이상이다 (가장 적은 판 " + least + "가지)");

        // ---- the bots ----
        int[] levels = {Game.EASY, Game.NORMAL, Game.HARD, Game.NORMAL, Game.HARD};
        g = new TenAuction();
        g.start(14, levels);
        while (g.busy) PlayCheck.turn(g);
        give(g, 1, 4, ADD);
        give(g, 2, 4, ADD);
        lot(g, 1, 6, -1);
        int normal = g.decide(1), hard = g.decide(2);
        give(g, 3, 9);
        give(g, 4, 9);
        lot(g, 1, 6, -1);
        g.act(1, 3);
        int lets = g.decide(3), stops = g.decide(4);
        give(g, 4);
        lot(g, 1, 6, -1);
        g.act(1, 5);
        int over = g.decide(4);
        ok(normal == 1 && hard == 7 && lets == 0 && stops == 3 && over == 6, "    봇: 10 이 되는 묶음에 보통은 가장 작은 큐브 " + normal + " 부터, 어려움은 한 번에 " + hard
            + " 을 낸다. 남이 10 을 만들려 할 때 보통은 넘기고(" + lets + "), 어려움은 그 타일이 쓸모없으면 같은 수 " + stops + " 으로 맞불을 놓고 쓸모 있으면 더 큰 " + over + " 을 낸다");
        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 넷 100판: 1등 86번, 평균 1.20등, 10 을 만들어 끝난 판 28 (그 가운데 첫 자리가 28), 낙찰 1442 맞불 6 버린 묶음 674, 수식이 안 된 자리 328";
}
