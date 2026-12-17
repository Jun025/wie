/*
 * 열까 넘길까 (G50): the rules the plan lists, checked on the game itself, what a seat can and cannot know of a
 * pile, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class OpenOrPassCheck {
    static int bad;
    static final int P = OpenOrPass.P, N = OpenOrPass.N, CELLS = OpenOrPass.CELLS, PUT = OpenOrPass.PUT;
    static final int ADD = Formula.ADD, SUB = Formula.SUB, MUL = Formula.MUL, DIV = Formula.DIV;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static OpenOrPass game(long seed, int me, int others, int preset) {
        OpenOrPass g = new OpenOrPass();
        g.preset = preset;
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** The person takes pack p and starts without shuffling again: on to its first card. */
    static OpenOrPass playing(long seed, int others, int p) {
        OpenOrPass g = game(seed, -1, others, -1);
        g.cur = p;
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '5', Game.FIRE);
        return g;
    }

    /** Seat s's cells are {@code row}, left to right, and its sum is read as the game reads it. */
    static OpenOrPass read(int... row) {
        OpenOrPass g = game(1, Game.EASY, Game.EASY, -1);
        g.nc[0] = row.length;
        for (int i = 0; i < row.length; i++) g.cell[0][row.length - 1 - i] = row[i];
        g.reckon(0);
        return g;
    }

    static boolean is(OpenOrPass g, long n, long d, int why) {
        return g.vn[0] == n && g.vd[0] == d && g.why[0] == why;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(OpenOrPass g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int count(int[] c, int tile) {
        int k = 0;
        for (int i = 0; i < c.length; i++) if (c[i] == tile) k++;
        return k;
    }

    /** A card deeper in seat s's pile with the top card's back and the other kind of face; -1 if there is none. */
    static int twin(OpenOrPass g, int s) {
        int t = g.pile[s][g.top[s]];
        for (int j = g.top[s] + 1; j < N; j++) if (g.pile[s][j] >> 4 == t >> 4 && Formula.sign(g.pile[s][j] & 15) != Formula.sign(t & 15)) return j;
        return -1;
    }

    static void swap(OpenOrPass g, int s, int j) {
        int t = g.pile[s][g.top[s]];
        g.pile[s][g.top[s]] = g.pile[s][j];
        g.pile[s][j] = t;
    }

    static String two(long hundredths) {
        return hundredths / 100 + "." + hundredths % 100 / 10 + hundredths % 10;
    }

    static String series(int me, int others, int preset) {
        int first = 0, places = 0, zero = 0, shuffled = 0;
        long mine = 0, all = 0;
        for (int seed = 1; seed <= 100; seed++) {
            OpenOrPass g = game(seed, me, others, preset);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            mine += g.whole(0);
            if (g.why[0] != 0) zero++;
            shuffled += g.again[0];
            for (int s = 1; s < P; s++) all += g.whole(s);
        }
        return Hub.LEVELS[me] + " 하나" + (preset < 0 ? "" : "(" + OpenOrPass.PACK[preset] + ")") + "와 " + Hub.LEVELS[others] + " 여섯 100판: 1등 " + first + "번, 평균 " + two(places) + "등, 값 평균 "
            + two(mine) + " (다른 자리 평균 " + two(all / 6) + "), 0 으로 나누거나 0 보다 작아 0점이 된 판 " + zero + ", 다시 섞은 횟수 " + shuffled;
    }

    public static void main(String[] args) {
        // ---- the piles ----
        int[] big = new int[N], times = new int[N], safe = new int[N];
        OpenOrPass.cards(OpenOrPass.BIG, big);
        OpenOrPass.cards(OpenOrPass.TIMES, times);
        OpenOrPass.cards(OpenOrPass.SAFE, safe);
        int base = 0, put = 0;
        for (int t = 0; t <= DIV; t++) base += count(OpenOrPass.BASE, t);
        for (int i = 0; i < N; i++) put += (big[i] >> 4) + (times[i] >> 4) + (safe[i] >> 4);
        ok(base == N && count(OpenOrPass.BASE, ADD) == 3 && count(OpenOrPass.BASE, SUB) == 2 && count(OpenOrPass.BASE, MUL) == 3 && count(OpenOrPass.BASE, DIV) == 2 && put == 12
            && count(big, 0) + count(big, 1) + count(big, 2) + count(big, 3) == 0 && count(big, 7 | PUT) == 1 && count(big, 8 | PUT) == 1 && count(big, 9 | PUT) == 2 && count(big, 9) == 1
            && count(times, SUB) + count(times, DIV) == 0 && count(times, MUL | PUT) == 2 && count(times, ADD | PUT) == 2 && count(times, MUL) == 3
            && count(safe, 0) + count(safe, DIV) == 0 && count(safe, SUB) == 1 && count(safe, 1 | PUT) == 1 && count(safe, 5 | PUT) == 1 && count(safe, ADD | PUT) == 2,
            "    카드 스무 장은 숫자 0 ~ 9 와 기호 열 장(더하기 3, 빼기 2, 곱하기 3, 나누기 2)이고, 묶음마다 넉 장이 바뀐다 (큰 수: 0 1 2 3 대신 7 8 9 9, 곱하기: 빼기 둘 나누기 둘 대신 곱하기 둘 더하기 둘, 안전: 0 나누기 둘 빼기 하나 대신 1 5 더하기 둘)");

        // ---- (1) (2) (4) the reading ----
        ok(is(read(3, 7, ADD, MUL, 2), 5, 1, 0) && is(read(7, 3, MUL, ADD, 2), 14, 1, 0) && is(read(1, 2, 3, 4), 1, 1, 0),
            "(1) 숫자끼리나 기호끼리 이어지면 맨 왼쪽 것만 친다: 3 7 + x 2 는 3 + 2 = 5, 7 3 x + 2 는 7 x 2 = 14, 1 2 3 4 는 1");
        ok(is(read(4, ADD, 5, MUL), 9, 1, 0) && is(read(ADD, 4, MUL, 5), 20, 1, 0) && is(read(MUL, 4, ADD, 5), 5, 1, 0) && is(read(MUL, ADD), 0, 1, 0),
            "(2) 끝이 기호면 버리고 맨 앞이 기호면 앞에 0 을 둔다: 4 + 5 x 는 9, + 4 x 5 는 0 + 20 = 20, x 4 + 5 는 0 x 4 + 5 = 5, 기호뿐이면 0");
        ok(is(read(8, DIV, 0, ADD, 5), 0, 1, OpenOrPass.ZERO_DIV) && is(read(2, SUB, 9), 0, 1, OpenOrPass.BELOW) && is(read(SUB, 3), 0, 1, OpenOrPass.BELOW) && is(read(0, DIV, 5, ADD, 1), 1, 1, 0),
            "(4) 0 으로 나누면 0점이다 (8 ÷ 0 + 5), 값이 0 보다 작아도 0점이다 (2 - 9, 맨 앞의 - 3). 0 ÷ 5 + 1 은 1 이다");
        ok(is(read(9, MUL, 8, SUB, 6, DIV, 3, ADD, 4, 7), 74, 1, 0) && is(read(ADD, 7, DIV, 2, MUL, 4, SUB, 1, 5, ADD), 13, 1, 0) && is(read(5, DIV, 2, ADD, 3, DIV, 4, MUL, MUL, 1), 13, 4, 0),
            "(5) 손으로 셈한 열 칸 셋과 같다: 9 x 8 - 6 ÷ 3 + 4 7 은 72 - 2 + 4 = 74, + 7 ÷ 2 x 4 - 1 5 + 는 0 + 14 - 1 = 13, 5 ÷ 2 + 3 ÷ 4 x x 1 은 5/2 + 3/4 = 13/4");

        // ---- the cells fill from the right ----
        OpenOrPass g = playing(7, Game.EASY, OpenOrPass.BIG);
        int c0 = g.pile[0][0] & 15, c1 = g.pile[0][1] & 15, c2 = g.pile[0][2] & 15;
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '#', 0);
        PlayCheck.key(g, '5', Game.FIRE);
        int[] row = new int[CELLS];
        ok(g.row(0, row) == 2 && row[0] == c2 && row[1] == c0 && g.thrown[0] == c1 && g.np[0] == 1 && g.top[0] == 3,
            "    연 카드는 등호 바로 왼쪽부터 채운다: 먼저 연 카드가 오른쪽, 나중에 연 카드가 그 왼쪽이고, 넘긴 카드는 앞면이 보이게 버려진다");

        // ---- (3) ten passes ----
        g = playing(8, Game.EASY, OpenOrPass.SAFE);
        for (int i = 0; i < 10; i++) PlayCheck.key(g, '#', 0);
        boolean ten = g.np[0] == 10 && g.top[0] == 10 && g.nc[0] == 0 && g.must(0);
        PlayCheck.key(g, '#', 0);
        ten &= g.np[0] == 10 && g.top[0] == 10;
        int ticks = 0;
        while (g.nc[0] < CELLS && ticks < 200) {
            PlayCheck.turn(g);
            ticks++;
        }
        ok(ten && g.nc[0] == CELLS && g.top[0] == N && g.np[0] == 10 && ticks == CELLS * OpenOrPass.BEAT,
            "(3) 넘기기는 열 번까지다: 열한 번째 # 은 아무 일도 하지 않고, 남은 열 장은 저절로 열려 열 칸이 찬다 (" + ticks + "틱)");

        g = playing(8, Game.EASY, OpenOrPass.SAFE);
        PlayCheck.key(g, '*', 0);
        boolean up = g.table.scores;
        PlayCheck.key(g, '5', Game.FIRE); // nothing else is heard while the board is up
        up &= g.nc[0] == 0;
        PlayCheck.key(g, '#', 0);
        ok(up && !g.table.scores && g.np[0] == 0 && g.top[0] == 0, "    점수판은 * 로 열고 * 나 # 으로 닫는다. 떠 있는 동안에는 다른 키를 듣지 않고, 닫는 # 은 넘기기가 아니다");

        // ---- shuffling again, and running out of time ----
        g = game(9, -1, Game.EASY, -1);
        g.cur = OpenOrPass.TIMES;
        PlayCheck.key(g, '5', Game.FIRE);
        String orders = "";
        int changed = 0;
        for (int i = 0; i < 4; i++) {
            int[] before = (int[]) g.pile[0].clone();
            PlayCheck.key(g, '*', 0);
            boolean same = true;
            for (int k = 0; k < N; k++) same &= before[k] == g.pile[0][k];
            if (!same) changed++;
            orders += g.again[0];
        }
        ok(changed == 3 && orders.equals("1233") && g.phase == OpenOrPass.P_SHUFFLE, "    다시 섞기는 세 번까지다: 네 번째 * 는 순서를 바꾸지 않는다 (다시 섞은 횟수 " + orders + ")");
        g = game(10, -1, Game.EASY, -1);
        for (ticks = 0; g.phase == OpenOrPass.P_PACK; ticks++) PlayCheck.turn(g);
        boolean timed = ticks == OpenOrPass.PACK_T && g.pack[0] == OpenOrPass.SAFE;
        for (ticks = 0; g.phase == OpenOrPass.P_SHUFFLE; ticks++) PlayCheck.turn(g);
        timed &= ticks == OpenOrPass.SHUFFLE_T && g.nc[0] == 0;
        for (ticks = 0; g.nc[0] == 0; ticks++) PlayCheck.turn(g);
        ok(timed && ticks == OpenOrPass.CARD_T && g.np[0] == 0, "    시간 초과: 묶음은 " + OpenOrPass.PACK_T + "틱 뒤 안전 묶음, 섞기 화면은 " + OpenOrPass.SHUFFLE_T + "틱 뒤 시작, 카드는 "
            + OpenOrPass.CARD_T + "틱 뒤 열린다");

        // ---- what is hidden: the top card's face ----
        int mine = 0, minePaint = 0, seen = 0, theirs = 0, sameChoice = 0;
        for (int seed = 1; seed <= 60; seed++) {
            OpenOrPass a = playing(seed, Game.HARD, seed % 3), b = playing(seed, Game.HARD, seed % 3);
            int j = twin(b, 0);
            if (j >= 0) {
                mine++;
                swap(b, 0, j); // another card with the same back is on top: a number where a sign was, or the other way
                if (painted(a).equals(painted(b))) minePaint++;
            }
            int k = twin(b, 1);
            if (k >= 0) {
                theirs++;
                swap(b, 1, k);
                for (int t = 0; t < OpenOrPass.BOT_T; t++) {
                    PlayCheck.turn(a);
                    PlayCheck.turn(b);
                }
                if (a.top[1] == 1 && a.nc[1] == b.nc[1] && a.np[1] == b.np[1] && (j < 0 || painted(a).equals(painted(b)))) sameChoice++;
            }
            if (j >= 0) {
                PlayCheck.key(a, '5', Game.FIRE);
                PlayCheck.key(b, '5', Game.FIRE);
                if (!painted(a).equals(painted(b))) seen++; // once opened, the face is there to see
            }
        }
        ok(mine >= 30 && minePaint == mine && seen == mine && theirs >= 30 && sameChoice == theirs,
            "    맨 위 카드의 앞면은 숨은 값이다: 뒷면이 같은 다른 종류의 카드와 바꿔 놓아도 내 화면이 글자와 칠까지 같고(" + minePaint + "/" + mine + "판, 열고 나면 " + seen
            + "판 모두 달라진다), 어려움 봇이 그 카드를 열지 넘길지도 같다(" + sameChoice + "/" + theirs + "판). 봇은 제 덱의 뒷면과 남은 장 수만 읽는다");

        // ---- the open: nothing of another seat's sum before it ----
        g = game(11, Game.HARD, Game.HARD, -1);
        while (g.phase == OpenOrPass.P_PLAY) PlayCheck.turn(g);
        boolean closed = g.phase == OpenOrPass.P_OPEN;
        for (int s = 0; s < P; s++) closed &= g.shown[s] == 0 && g.table.said(s).equals("10칸") && g.table.sealed(s);
        int opened = 0;
        while (g.table.opened() < 3) {
            PlayCheck.turn(g);
            opened++;
        }
        boolean half = g.table.said(2).equals("" + g.whole(2)) && g.table.said(3).equals("10칸") && g.shown[3] == 0;
        while (!g.over) PlayCheck.turn(g);
        boolean places = true;
        for (int s = 0; s < P; s++) {
            int p = 1;
            for (int o = 0; o < P; o++) if (g.vn[o] * g.vd[s] > g.vn[s] * g.vd[o]) p++;
            places &= g.place(s) == p && g.shown[s] == g.whole(s);
        }
        ok(closed && half && places, "    모두 열 칸을 채우면 값이 자리마다 차례로 열린다 (세 자리가 열리는 데 " + opened + "틱, 그 전에는 자리 띠에 칸 수뿐). 값이 큰 순이고 같으면 같은 등수다");

        // ---- the bots ----
        boolean fine = true;
        for (int seed = 1; seed <= 100; seed++) {
            OpenOrPass h = game(seed, Game.HARD, Game.HARD, -1);
            for (int s = 0; s < P; s++) fine &= h.again[s] == OpenOrPass.SHUFFLES || !h.badly(s);
        }
        ok(fine, "    어려움 봇은 바꿔 넣은 카드가 나쁘게 놓였으면(둘이 붙었거나, 기호인데 맨 위) 세 번까지 다시 섞는다");
        String line = series(Game.HARD, Game.EASY, -1);
        ok(line.equals(series(Game.HARD, Game.EASY, -1)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY, -1));
        System.out.println("     " + series(Game.EASY, Game.EASY, -1));
        System.out.println("     " + series(Game.HARD, Game.NORMAL, -1));
        System.out.println("     " + series(Game.HARD, Game.HARD, -1));
        for (int p = 0; p < 3; p++) System.out.println("     " + series(Game.HARD, Game.EASY, p));
        for (int p = 0; p < 3; p++) System.out.println("     " + series(Game.NORMAL, Game.EASY, p));
        for (int p = 0; p < 3; p++) System.out.println("     " + series(Game.HARD, Game.HARD, p));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 여섯 100판: 1등 25번, 평균 2.97등, 값 평균 65.98 (다른 자리 평균 31.02), 0 으로 나누거나 0 보다 작아 0점이 된 판 0, 다시 섞은 횟수 127";
}
