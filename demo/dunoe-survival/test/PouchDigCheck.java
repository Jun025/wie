/*
 * 주머니 캐기 (G49): the rules the plan lists, checked on the game itself, what a digger can and cannot know,
 * and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Arrays;
import javax.microedition.lcdui.Graphics;

public class PouchDigCheck {
    static int bad;
    static final int P = PouchDig.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static PouchDig game(long seed, int me, int others) {
        PouchDig g = new PouchDig();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** On until the game stands in {@code phase} with no bot job open (or is over). */
    static void to(PouchDig g, int phase) {
        while (!g.over && (g.busy || g.phase != phase)) PlayCheck.turn(g);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(PouchDig g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The bag holds only these: the rest counts as already out. */
    static void bag(PouchDig g, int gold, int silver, int bronze, int dud, int glow) {
        int[] in = {gold, silver, bronze, dud, glow};
        System.arraycopy(in, 0, g.left, 0, 5);
        g.nout = PouchDig.POUCHES - gold - silver - bronze - dud - glow;
    }

    /** The six of seats 3 ~ 8 wrote these (the person's team digs). */
    static void wrote(PouchDig g, int a, int b, int c, int d, int e, int f) {
        int[] w = {0, 0, 0, a, b, c, d, e, f};
        System.arraycopy(w, 0, g.want, 0, P);
    }

    /** The person, whose turn it is, draws {@code n} at once, and the dig is played on to its reckoning. */
    static void drawAll(PouchDig g, int n) {
        for (int i = 1; i < n; i++) PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '5', Game.FIRE);
        to(g, PouchDig.P_SHOW);
    }

    static int[] settle(int dug, boolean failed, int[] want, int team) {
        int[] gain = new int[P];
        PouchDig.settle(dug, failed, want, team, gain);
        return gain;
    }

    static boolean is(int[] got, int... want) {
        return Arrays.equals(got, want);
    }

    static boolean whole(PouchDig g) {
        return Arrays.equals(g.left, PouchDig.COUNT);
    }

    static String series(int me, int others) {
        int first = 0, places = 0, mine = 0, all = 0, failed = 0, paid = 0;
        for (int seed = 1; seed <= 100; seed++) {
            PouchDig g = game(seed, me, others);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            mine += g.total[0];
            for (int s = 0; s < P; s++) all += g.total[s];
            for (int d = 0; d < PouchDig.DIGS; d++) {
                if (g.hFailed[d]) failed++;
                else if (g.hDug[d] >= g.hSum[d]) paid++;
            }
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여덟 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 내 점수 합 " + mine
            + "점 (아홉 자리 평균 " + all / 9 + "점), 캐기 900번 가운데 실패 " + failed + "번, 요구를 채운 것 " + paid + "번";
    }

    public static void main(String[] args) {
        int[] w = {0, 0, 0, 4, 5, 6, 7, 8, 9};
        // ---- (1) three duds ----
        ok(is(settle(30, true, w, 0), 0, 0, 0, 13, 5, 6, 7, 8, 0),
            "(1) 꽝 셋: 캔 조는 30점을 캤어도 0점이고 여섯은 쓴 만큼 받는다 (4 5 6 7 8 9 를 쓰면 가장 크게 쓴 9 는 0점, 가장 작게 쓴 4 는 13점)");
        PouchDig g = game(1, -1, Game.EASY);
        to(g, PouchDig.P_DIG);
        boolean mine = g.seat == 0 && g.dig == 0 && g.left() == 49 && whole(g);
        wrote(g, 4, 5, 6, 7, 8, 9);
        bag(g, 0, 0, 0, 3, 0);
        drawAll(g, 3);
        ok(mine && g.hFailed[0] && g.duds == 3 && is(g.gain, 0, 0, 0, 13, 5, 6, 7, 8, 0) && is(g.total, 0, 0, 0, 13, 5, 6, 7, 8, 0) && g.table.said(3).equals("+13점") && whole(g),
            "(1) 판에서: 내가 꽝 세 개를 뽑으면 캐기가 실패로 끝나고 우리 조 셋은 0점, 여섯은 쓴 만큼 받는다");

        // ---- (2) what was dug against the sum of the six ----
        w = new int[] {0, 0, 0, 3, 4, 4, 5, 2, 3}; // 21 in all
        ok(is(settle(21, false, w, 0), 0, 0, 0, 3, 4, 4, 0, 7, 3) && is(settle(23, false, w, 0), 0, 0, 0, 3, 4, 4, 0, 7, 3) && is(settle(29, false, w, 0), 2, 2, 2, 3, 4, 4, 0, 7, 3),
            "(2) 캔 점수가 요구 합 21 이상이면 여섯은 쓴 만큼 받고 남은 점수를 셋이 나눈다 (21점과 23점은 0점씩, 29점은 8점을 나눠 2점씩이고 나머지 2점은 버린다)");
        ok(is(settle(20, false, w, 0), 6, 6, 6, 0, 0, 0, -5, 5, 0),
            "(2) 캔 점수 20 이 요구 합 21 에 모자라면 여섯은 0점이고 셋이 20점을 나눠 6점씩 갖는다 (나머지 2점은 버린다). 가장 크게 쓴 5 는 그래도 5점을 잃는다");
        g = game(2, -1, Game.EASY);
        to(g, PouchDig.P_DIG);
        wrote(g, 1, 2, 1, 3, 2, 1);
        bag(g, 4, 0, 0, 0, 0);
        drawAll(g, 4);
        boolean reached = g.hDug[0] == 12 && g.hSum[0] == 10 && !g.hFailed[0] && is(g.gain, 0, 0, 0, 2, 2, 2, 0, 2, 2) && whole(g);
        g = game(3, -1, Game.EASY);
        to(g, PouchDig.P_DIG);
        wrote(g, 4, 4, 4, 5, 4, 3);
        bag(g, 3, 1, 0, 0, 0);
        drawAll(g, 4);
        ok(reached && g.hDug[0] == 11 && g.hSum[0] == 24 && is(g.gain, 3, 3, 3, 0, 0, 0, -5, 0, 5) && g.total[6] == -5 && g.table.said(6).equals("-5점") && whole(g),
            "(2) 판에서: 금 넷(12점)으로 요구 합 10 을 채우면 남은 2점은 셋이 못 나눠 0점씩이고, 11점으로 요구 합 24 에 못 미치면 셋이 3점씩 갖고 여섯은 0점이다");

        // ---- (3) the most written is docked, to the least written ----
        w = new int[] {0, 0, 0, 7, 7, 2, 2, 5, 2};
        boolean several = is(settle(100, false, w, 0), 25, 25, 25, 0, 0, 6, 6, 5, 6) && is(settle(3, false, w, 0), 1, 1, 1, -7, -7, 4, 4, 0, 4);
        boolean same = is(settle(30, false, new int[] {0, 0, 0, 4, 4, 4, 4, 4, 4}, 0), 2, 2, 2, 4, 4, 4, 4, 4, 4);
        boolean other = is(settle(30, false, new int[] {9, 1, 1, 0, 0, 0, 9, 5, 5}, 1), 0, 10, 10, 0, 0, 0, 0, 5, 5);
        ok(several && same && other, "(3) 가장 크게 쓴 사람은 쓴 만큼 깎이고 그 점수는 가장 작게 쓴 사람에게 간다: 7 을 쓴 둘이 7점씩 깎이고 2 를 쓴 셋이 14점을 4점씩 나눈다 (나머지 2점은 버린다). "
            + "요구에 못 미친 캐기에서도 깎여서 -7점이 된다. 여섯이 모두 같은 수를 쓰면 아무것도 옮기지 않는다");

        // ---- (4) the glow stones ----
        g = game(4, -1, Game.EASY);
        to(g, PouchDig.P_DIG);
        g.metal = 7;
        boolean plain = g.dug() == 7;
        g.glows = 1;
        boolean twice = g.dug() == 14;
        g.glows = 2;
        ok(plain && twice && g.dug() == 28, "(4) 빛돌이 하나면 캔 점수가 두 배, 둘이면 네 배다 (7점이 14점, 28점)");
        g.metal = g.glows = 0;
        wrote(g, 1, 1, 1, 1, 1, 1);
        bag(g, 0, 1, 0, 0, 1);
        drawAll(g, 2);
        boolean one = g.hDug[0] == 4 && g.glows == 1 && is(g.gain, 1, 1, 1, 0, 0, 0, 0, 0, 0);
        g = game(4, -1, Game.EASY);
        to(g, PouchDig.P_DIG);
        wrote(g, 1, 1, 1, 1, 1, 1);
        bag(g, 1, 0, 0, 0, 2);
        drawAll(g, 3);
        ok(one && g.hDug[0] == 12 && g.glows == 2 && is(g.gain, 2, 2, 2, 1, 1, 1, 1, 1, 1),
            "(4) 판에서: 은 하나와 빛돌 하나는 4점이라 요구 합 6 에 모자라 셋이 1점씩 갖고, 금 하나와 빛돌 둘은 12점이라 요구 6 을 주고 남은 6점을 셋이 2점씩 나눈다");

        // ---- (5) the pouches go back ----
        int digs = 0, pulls = 0;
        boolean back = true;
        for (int seed = 1; seed <= 10 && back; seed++) {
            g = game(seed, Game.NORMAL, Game.NORMAL);
            int at = -1;
            while (!g.over && back) {
                PlayCheck.turn(g);
                int in = 0;
                for (int k = 0; k < 5; k++) in += g.left[k];
                boolean digging = g.phase == PouchDig.P_DIG || g.phase == PouchDig.P_OUT || g.phase == PouchDig.P_OPEN;
                back = digging ? in + g.nout == 49 : whole(g);
                if (g.phase == PouchDig.P_SHOW && at != g.dig) {
                    at = g.dig;
                    digs++;
                    pulls += g.nout;
                }
            }
        }
        ok(back && digs == 90 && pulls > 0, "(5) 셈이 끝나면 주머니는 다시 49개다 (금 14, 은 14, 동 14, 꽝 5, 빛돌 2): 열 판의 캐기 " + digs + "번에서 주머니 " + pulls
            + "개가 나왔고, 캐는 동안에는 남은 것과 나온 것의 합이 늘 49개다");

        // ---- what the six wrote is hidden until it is opened ----
        int steps = 0, seen = 0;
        boolean blind = true, real = false;
        for (int seed = 1; seed <= 20; seed++) {
            PouchDig a = game(seed, -1, Game.HARD), b = game(seed, -1, Game.HARD);
            PouchDig[] two = {a, b};
            for (int i = 0; i < 2; i++) {
                to(two[i], PouchDig.P_DIG);
                PlayCheck.key(two[i], '#', 0); // the first dig is the person's team's: 그만 at once
                to(two[i], PouchDig.P_WRITE);
                PlayCheck.key(two[i], '3', 0);
                PlayCheck.key(two[i], '#', 0); // the second team digs, the person wrote 3
            }
            for (int s = 0; s < P; s++) if (s / 3 != b.team && s != 0) b.want[s] += 9; // the other five wrote something else
            while (a.phase != PouchDig.P_OPEN || b.phase != PouchDig.P_OPEN) {
                blind &= a.phase == b.phase && a.seat == b.seat && a.nout == b.nout && Arrays.equals(a.out, b.out) && painted(a).equals(painted(b));
                if (!blind) break;
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                steps++;
            }
            if (!blind) break;
            seen += a.nout;
            to(a, PouchDig.P_SHOW);
            to(b, PouchDig.P_SHOW);
            real |= !Arrays.equals(a.gain, b.gain) && !painted(a).equals(painted(b));
        }
        ok(blind && real && steps > 0 && seen > 0, "    여섯의 요구는 열릴 때까지 숨은 값이다: 나를 뺀 다섯의 요구를 9씩 올려도 캐는 어려움 봇 셋의 차례, 뽑는 수, 그만이 같고 화면도 글자와 칠까지 같다 (스무 판 "
            + steps + "걸음, 주머니 " + seen + "개). 요구를 열고 나면 셈이 달라진다");

        // ---- out of time, and the keys ----
        g = game(5, -1, Game.EASY);
        to(g, PouchDig.P_DIG);
        int ticks = 0;
        while (g.phase == PouchDig.P_DIG) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean quit = ticks == PouchDig.DIG_T && g.phase == PouchDig.P_OPEN && g.nout == 0 && g.table.rumour(g.table.rumours() - 1).equals("내가 그만을 외쳤어요");
        to(g, PouchDig.P_WRITE);
        ticks = 0;
        while (g.phase == PouchDig.P_WRITE) {
            PlayCheck.turn(g);
            ticks++;
        }
        ok(quit && ticks == PouchDig.WRITE_T && g.want[0] == 1 && g.table.sealed(0), "    시간 초과: 캐는 차례는 " + PouchDig.DIG_T + "틱 뒤 그만을 외치고, 요구는 " + PouchDig.WRITE_T
            + "틱 뒤 쓴 것이 없으면 1 을 낸다");
        to(g, PouchDig.P_WRITE);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean five = g.typed == 5 && g.phase == PouchDig.P_WRITE;
        PlayCheck.key(g, '0', 0);
        boolean fifty = g.typed == 50;
        PlayCheck.key(g, '7', 0);
        boolean seven = g.typed == 7;
        PlayCheck.key(g, '9', 0);
        boolean top = g.typed == 50; // 79 is over the top
        PlayCheck.key(g, '*', 0);
        boolean none = g.typed == 0 && g.soft() != null;
        PlayCheck.key(g, '1', 0);
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '#', 0);
        boolean handed = g.want[0] == 12 && g.phase != PouchDig.P_WRITE && g.soft() == null;
        PouchDig h = game(6, -1, Game.EASY);
        to(h, PouchDig.P_DIG);
        PlayCheck.key(h, '8', Game.DOWN);
        PlayCheck.key(h, '2', Game.UP);
        PlayCheck.key(h, '2', Game.UP);
        boolean three = h.count == 3;
        for (int i = 0; i < 9; i++) PlayCheck.key(h, '2', Game.UP);
        three &= h.count == PouchDig.MOST;
        PlayCheck.key(h, '#', 0);
        to(h, PouchDig.P_WRITE);
        PlayCheck.key(h, '#', 0);
        ok(five && fifty && seven && top && none && handed && three && h.want[0] == 1 && h.phase != PouchDig.P_WRITE,
            "    키: 쓸 때 5 는 숫자다 (5, 50, 다음 숫자는 새로 7, 50 을 넘으면 50, * 로 지움, 12 를 쓰고 # 으로 냄). 아무것도 안 쓰고 # 을 누르면 1 을 낸다. 캘 때는 한 번에 다섯 개까지다");

        // ---- the bots ----
        g = game(7, Game.HARD, Game.HARD);
        to(g, PouchDig.P_DIG);
        boolean first = g.guess() == PouchDig.GUESS && g.asked() == 12; // every 어려움 writes 2 for the first dig
        g.duds = 2;
        g.nout = 10;
        g.metal = 30;
        int more = g.digBot(0); // the three would split 12: 36 of 39 pouches add about 2
        g.metal = 60;
        int enough = g.digBot(0); // they would split 42
        g.duds = 0;
        g.metal = 16;
        int under = g.digBot(0); // 16 of an expected 18 written: the next draws would cross it
        g.metal = 5;
        int far = g.digBot(0);
        g.nout = PouchDig.TIRED;
        ok(first && more == 1 && enough == 0 && under == 0 && far == 3 && g.digBot(0) == 0, "    어려움 봇이 캘 때: 꽝 둘에서 셋이 나눌 것이 12점이면 한 개 더 뽑고 42점이면 그만한다. 요구 합을 18 로 볼 때 16점에서는 넘지 않게 그만하고 5점에서는 세 개를 뽑는다. "
            + "주머니가 " + PouchDig.TIRED + "개 나오면 어느 봇이든 그만한다");
        g = game(8, Game.HARD, Game.HARD);
        to(g, PouchDig.P_DIG);
        g.dig = 1;
        g.hLeast[0] = 1;
        int low = g.write(4);
        g.hLeast[0] = 5;
        g.hMost[0] = 9;
        g.hDug[0] = 40;
        int two = g.write(4);
        g.bot[4] = Game.NORMAL;
        int mid = g.write(4);
        ok(low == 1 && two == 2 && mid >= 6 && mid <= 7, "    쓸 때: 어려움은 지난 캐기의 가장 작은 요구보다 작게 쓴다 (1 이면 1, 5 면 2). 보통은 지난 캐기의 가장 큰 요구 9 와 캔 점수 40 을 보고 " + mid + " 을 쓴다");
        if (bad > 0) System.exit(1);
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

    static final String PINNED = "어려움 하나와 쉬움 여덟 100판: 1등 95번, 평균 1.07등, 내 점수 합 7369점 (아홉 자리 평균 2023점), 캐기 900번 가운데 실패 76번, 요구를 채운 것 150번";
}
