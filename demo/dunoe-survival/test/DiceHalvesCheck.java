/*
 * 주사위 짜 맞추기 (G55): the rules the plan lists, checked on the game itself, what a promise to swap means, what a
 * seat can and cannot know, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 * Halves by kind: 0 = 1 2 3, 1 = 4 5 6, 2 = 1 3 5, 3 = 7 9 11, 4 = 2 4 6, 5 = 8 10 12.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class DiceHalvesCheck {
    static int bad;
    static final int P = DiceHalves.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static DiceHalves game(long seed, int me, int others) {
        DiceHalves g = new DiceHalves();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    static void until(DiceHalves g, int phase) {
        for (int i = 0; i < 20000 && !g.over && (g.busy || g.phase != phase); i++) PlayCheck.turn(g);
    }

    /** To the person's talk, any offer a bot has put to it turned down. */
    static DiceHalves trading(long seed, int others) {
        DiceHalves g = game(seed, -1, others);
        until(g, DiceHalves.P_TRADE);
        if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
        return g;
    }

    static String painted(DiceHalves g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** A spread from sum {@code from} to sum {@code to}, as text. */
    static String spread(int[] h, int way, int from, int to) {
        int[] n = DiceHalves.spread(h, way);
        String s = "";
        for (int i = from; i <= to; i++) s += (i > from ? " " : "") + n[i];
        return s;
    }

    static String halves(DiceHalves g) {
        String s = "";
        for (int i = 0; i < P; i++) s += (i > 0 ? " " : "") + g.hold[i][0] + g.hold[i][1] + g.hold[i][2] + g.hold[i][3];
        return s;
    }

    /** How many halves of each kind lie on the table, as text; -1 kinds if a seat does not hold four. */
    static String census(DiceHalves g) {
        int[] n = new int[6];
        for (int s = 0; s < P; s++) for (int i = 0; i < 4; i++) n[g.hold[s][i]]++;
        return n[0] + " " + n[1] + " " + n[2] + " " + n[3] + " " + n[4] + " " + n[5];
    }

    static int kept, broken, took, lost;

    static String series(int me, int others) {
        int first = 0, places = 0, mine = 0, all = 0;
        kept = broken = took = lost = 0;
        for (int seed = 1; seed <= 100; seed++) {
            DiceHalves g = game(seed, me, others);
            String before = census(g);
            for (int i = 0; i < 20000 && !g.over; i++) PlayCheck.turn(g);
            if (!g.over || !before.equals(census(g))) ok(false, "(4) 시드 " + seed + ": 판이 안 끝났거나 반쪽 수가 달라졌다");
            if (g.place(0) == 1) first++;
            places += g.place(0);
            mine += g.fin[0];
            for (int s = 0; s < P; s++) {
                all += g.fin[s];
                if (g.extra[s] >= 0) took++;
                if (g.fin[s] < g.pts[s]) lost++;
            }
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT) kept++;
                if (g.pact.state[p] == Pact.BROKEN) broken++;
            }
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여섯 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 평균 "
            + mine / 100 + "." + mine % 100 / 10 + mine % 10 + "점 (자리 평균 " + all / 700 + "." + all % 700 * 100 / 700 / 10 + all % 700 * 100 / 700 % 10 + "점), 맞바꾼 약속 " + (kept + broken) + "건 가운데 깨진 것 "
            + broken + "건, 덤 주사위 " + took + "번 가운데 2점을 잃은 것 " + lost + "번";
    }

    /** Every throw of a round of bots: seat and faces. */
    static String throwsOf(long seed, int[] perSeat, boolean[] fair) {
        DiceHalves g = game(seed, Game.NORMAL, Game.NORMAL);
        StringBuffer s = new StringBuffer();
        int seen = 0;
        int[] a = new int[6], b = new int[6];
        for (int i = 0; i < 20000 && !g.over; i++) {
            PlayCheck.turn(g);
            if (g.thrown == seen) continue;
            seen = g.thrown;
            s.append(g.shown).append(':').append(g.d1).append('+').append(g.d2).append('+').append(g.d3).append(' ');
            perSeat[g.shown]++;
            DiceHalves.dice(g.hold[g.shown], g.way[g.shown], a, b);
            boolean in1 = false, in2 = false, in3 = g.d3 == 0 && g.extra[g.shown] < 0;
            for (int k = 0; k < 6; k++) {
                in1 |= a[k] == g.d1;
                in2 |= b[k] == g.d2;
                in3 |= g.extra[g.shown] >= 0 && DiceHalves.EXTRA[g.extra[g.shown]][k] == g.d3;
            }
            fair[0] &= in1 && in2 && in3;
        }
        return s.toString();
    }

    /** A round with the person, played by these keys once the talk is open; the same keys give the same round. */
    static String played(long seed, int first) {
        DiceHalves g = trading(seed, Game.NORMAL);
        int[][] keys = {{first, first == '6' ? Game.RIGHT : Game.LEFT}, {'*', 0}, {'5', Game.FIRE}, {'5', Game.FIRE}};
        for (int[] k : keys) {
            PlayCheck.key(g, k[0], k[1]);
            PlayCheck.turn(g);
        }
        for (int i = 0; i < 30; i++) PlayCheck.turn(g);
        PlayCheck.key(g, '5', Game.FIRE);
        until(g, DiceHalves.P_JOIN);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '*', 0);
        for (int i = 0; i < 20000 && !g.over; i++) PlayCheck.turn(g);
        String s = halves(g) + " /";
        for (int p = 0; p < g.pact.np; p++) s += " " + g.pact.from[p] + ">" + g.pact.to[p] + ":" + g.pact.offer[p] + ":" + g.pact.state[p];
        for (int i = 0; i < P; i++) s += " " + g.fin[i] + "," + g.pact.trust[i][0] + "," + g.pact.trust[0][i];
        return s;
    }

    public static void main(String[] args) {
        // ---- (1) joined any way, a die has six faces: the faces of its two halves ----
        Random r = new Random(7);
        boolean six = true;
        int[] a = new int[6], b = new int[6];
        for (int t = 0; t < 300; t++) {
            int[] h = {r.nextInt(6), r.nextInt(6), r.nextInt(6), r.nextInt(6)};
            for (int w = 0; w < 3; w++) {
                DiceHalves.dice(h, w, a, b);
                for (int i = 0; i < 6; i++) {
                    six &= a[i] == DiceHalves.FACES[h[DiceHalves.WAYS[w][i / 3]]][i % 3] && b[i] == DiceHalves.FACES[h[DiceHalves.WAYS[w][2 + i / 3]]][i % 3];
                }
                int total = 0;
                for (int s = 0; s <= DiceHalves.SUMS; s++) total += DiceHalves.spread(h, w)[s];
                six &= total == 36;
            }
        }
        boolean ways = true; // the three ways are the three splits of four slots into two and two
        for (int w = 0; w < 3; w++) {
            int seen = 0;
            for (int i = 0; i < 4; i++) seen |= 1 << DiceHalves.WAYS[w][i];
            ways &= seen == 15;
        }
        ok(six && ways, "(1) 조립 뒤에도 주사위마다 여섯 면: 아무 반쪽 넷 300가지를 세 가지로 짜도 주사위는 제 반쪽 둘의 눈 여섯이고, 두 주사위의 던지기는 늘 36가지다");

        // ---- (2) the spread of sums, against the count by hand ----
        int[] dealt = {0, 1, 2, 3}, twins = {0, 0, 1, 1}, top = new int[3];
        String s1 = spread(dealt, 0, 2, 17), s2 = spread(dealt, 1, 5, 16), s3 = spread(twins, 0, 5, 9);
        int w1 = DiceHalves.likeliest(DiceHalves.spread(dealt, 0), top);
        String t1 = top[0] + " " + top[1] + " " + top[2];
        int w2 = DiceHalves.likeliest(DiceHalves.spread(dealt, 1), top);
        String t2 = top[0] + " " + top[1] + " " + top[2];
        ok(s1.equals("1 1 2 2 3 3 3 3 3 3 3 3 2 2 1 1") && s2.equals("2 3 5 5 4 5 2 5 1 3 0 1") && s3.equals("4 8 12 8 4") && w1 == 6 && w2 == 10 && t1.equals("6 7 8") && t2.equals("7 8 10")
            && DiceHalves.worth(twins, 0) == 20 && DiceHalves.bestWay(dealt) == 1 && DiceHalves.bestWay(twins) == 0,
            "(2) 합 분포 전수 = 손 계산: 받은 그대로(1 ~ 6 과 홀수)는 합 2 ~ 17 이 " + s1 + ", 1 2 3 + 1 3 5 와 4 5 6 + 7 9 11 로 짜면 합 5 ~ 16 이 " + s2
                + ", 1 2 3 둘과 4 5 6 둘이면 합 5 ~ 9 가 " + s3 + " (가장 잘 나오는 두 합은 36 가운데 " + w1 + ", " + w2 + ", 20번)");
        ok(DiceHalves.scores(3, 4, 0, 7, 9) && !DiceHalves.scores(3, 5, 0, 7, 9) && DiceHalves.scores(3, 5, 4, 7, 9) && DiceHalves.scores(5, 5, 4, 7, 9) && !DiceHalves.scores(5, 5, 3, 7, 9),
            "    점수: 두 눈의 합이 표식 수(7, 9)면 맞고(3 + 4), 아니면 빗나간다(3 + 5). 덤 주사위가 있으면 세 눈 중 어느 둘의 합이든 된다(3 5 4 는 3 + 4, 5 5 4 는 5 + 4, 5 5 3 은 빗나감)");
        // the second face with the extra one, alone: 1 4 5 makes 9 only as 4 + 5 (1 + 4 and 1 + 5 make neither mark)
        ok(DiceHalves.scores(1, 4, 5, 9, 2) && DiceHalves.scores(1, 4, 5, 2, 9) && !DiceHalves.scores(1, 4, 5, 7, 2) && !DiceHalves.scores(1, 4, 0, 9, 2),
            "    점수: 덤 주사위는 둘째 눈과의 합으로도 맞는다 (1 4 5 에 표식 9 와 2 면 4 + 5 로만 맞고, 표식이 7 과 2 면 빗나간다. 덤 주사위가 없으면 1 4 는 9 가 아니다)");

        // ---- (3) the ten throws come from the seed ----
        int[] per = new int[P], per2 = new int[P];
        boolean[] fair = {true};
        String x = throwsOf(5, per, fair), y = throwsOf(5, per2, fair), z = throwsOf(6, per2, fair);
        boolean ten = true;
        for (int s = 0; s < P; s++) ten &= per[s] == DiceHalves.THROWS;
        ok(x.equals(y) && !x.equals(z) && ten && fair[0], "(3) 열 번 던지기가 시드에서: 같은 시드면 던진 눈 70번이 모두 같고 시드가 다르면 다르다. 자리마다 딱 열 번 던지고, 나온 눈은 모두 그 자리 주사위(와 덤 주사위)의 눈이다");

        // ---- (4) swapping keeps every seat at four halves; what a promise means ----
        DiceHalves g = null;
        int t = -1;
        for (int seed = 1; seed <= 40 && t < 0; seed++) { // a seat that still has its 1 2 3 free, for the person's 4 5 6
            g = trading(seed, Game.NORMAL);
            for (int s = 1; s < P && t < 0; s++) if (g.free(s, 0) >= 1 && g.free(0, 1) >= 1) t = s;
        }
        String before = census(g);
        g.pact.temper[t] = Pact.LOYAL;
        String asDealt = halves(g);
        boolean yes = g.pact.ask(0, t, Pact.offer(Pact.SWAP, 1, 0)) == Pact.YES;
        int p = g.pact.last;
        boolean held = asDealt.equals(halves(g)) && g.free(0, 1) == 0; // promised, not yet handed over
        g.cur = 1;
        int[] buf = new int[Pact.LINES];
        boolean spoken = g.offers(0, t == 1 ? 2 : 1, buf) == 0; // the half is promised: it cannot be offered again
        PlayCheck.key(g, '5', Game.FIRE);
        boolean swapped = g.phase == DiceHalves.P_SWAPPED && g.hold[0][1] == 0 && g.hold[t][0] == 1 && g.pact.state[p] == Pact.KEPT && g.pact.trust[t][0] == 1 && g.pact.trust[0][t] == 1
            && g.nnews > 0 && g.news[g.nnews - 1].endsWith("받았어요");
        ok(yes && held && spoken && swapped && before.equals(census(g)), "(4) 맞바꾼 뒤 반쪽 수 보존: " + g.seat(t) + "에게 4 5 6 을 주고 1 2 3 을 받기로 하면 말이 끝날 때 한꺼번에 바뀐다 (그 전에는 그대로이고 약속한 반쪽은 또 내놓지 못한다). "
            + "바뀐 뒤에도 자리마다 넷, 판 전체의 종류별 수는 " + census(g) + " 그대로이고 서로의 믿음이 +1");
        DiceHalves h = null;
        t = -1;
        for (int seed = 1; seed <= 40 && t < 0; seed++) {
            h = trading(seed, Game.NORMAL);
            for (int s = 1; s < P && t < 0; s++) if (h.free(s, 0) >= 1 && h.free(0, 1) >= 1) t = s;
        }
        before = halves(h);
        h.pact.temper[t] = Pact.LOYAL;
        yes = h.pact.ask(0, t, Pact.offer(Pact.SWAP, 1, 0)) == Pact.YES;
        p = h.pact.last;
        h.pact.temper[t] = Pact.FICKLE; // it now means to go back on its word: the number drawn for the promise is under FICKLE_BREAKS
        h.pact.roll[p] = 0;
        boolean means = !h.pact.keeps(p, t);
        int others = 0;
        for (int q = 0; q < h.pact.np; q++) if (q != p && h.pact.state[q] == Pact.LIVE) others++;
        PlayCheck.key(h, '5', Game.FIRE);
        boolean same = others > 0 || before.equals(halves(h));
        ok(yes && means && h.hold[0][1] == 1 && h.hold[t][0] == 0 && same && h.pact.state[p] == Pact.BROKEN && h.pact.trust[0][t] == -2 && h.pact.trust[t][0] == 1 && h.pact.broke[t] >= 1
            && h.news[h.nnews - 1].endsWith("약속을 깼어요"), "    약속의 뜻: 깨기로 한 봇은 약속한 반쪽을 건네지 않는다. 그러면 맞바꾸기가 통째로 없던 일이 되어 내 4 5 6 도 그대로이고(가져가기만 하는 일은 없다), "
            + "그 친구를 보는 내 믿음은 -2, 약속을 지킨 나를 보는 믿음은 +1 이다");
        String once = played(11, '6');
        ok(once.equals(played(11, '6')) && !once.equals(played(11, '4')), "    같은 시드와 같은 키면 약속의 결과가 같다 (맞바꾼 반쪽, 약속마다의 끝, 믿음, 점수까지). 처음에 고른 반쪽 하나를 바꾸면 달라진다");

        // ---- the extra die ----
        ok(DiceHalves.settle(5, true, 6) == 3 && DiceHalves.settle(6, true, 6) == 6 && DiceHalves.settle(5, false, 6) == 5 && DiceHalves.settle(6, true, 6) == DiceHalves.settle(6, false, 6),
            "    덤 주사위의 판돈: 뽑고 1등을 못 하면 2점을 잃고(5점이 3점), 1등이면(공동 1등도) 그대로다. 안 뽑았으면 잃을 것이 없다");
        g = game(21, -1, Game.EASY);
        until(g, DiceHalves.P_THROW);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean refused = g.extra[0] < 0 && g.why == 2;
        while (g.thrown < 2 * P) PlayCheck.turn(g);
        g.pts[0] = g.fin[0] = 2;
        PlayCheck.key(g, '5', Game.FIRE);
        boolean taken = g.extra[0] >= 0 && g.table.said(0).endsWith("덤");
        int mine = 0, third = 0, twice = 0;
        while (!g.over) {
            int had = g.pts[0], n = g.thrown;
            PlayCheck.turn(g);
            if (g.thrown > n && g.shown == 0) {
                mine++;
                if (g.d3 > 0) third++;
                if (g.pts[0] - had > 1) twice++;
            }
        }
        int most = 0;
        for (int s = 0; s < P; s++) most = Math.max(most, g.pts[s]);
        ok(refused && taken && mine > 0 && third == mine && twice == 0 && g.fin[0] == DiceHalves.settle(g.pts[0], true, most),
            "    판에서: 2점이 없으면 뽑지 못하고, 2점이 되어 5 를 누르면 그 뒤 내 던지기 " + third + "번에 모두 셋째 눈이 붙는다. 한 번 던져 얻는 점수는 많아야 1점이고, 끝난 점수는 " + g.pts[0] + "점에서 " + g.fin[0] + "점 (1등은 " + most + "점)");
        g = game(3, Game.HARD, Game.NORMAL);
        until(g, DiceHalves.P_THROW);
        int[] pts = {0, 5, 2, 3, 1, 6, 5};
        System.arraycopy(pts, 0, g.pts, 0, P);
        g.bot[2] = Game.EASY;
        g.bot[6] = Game.HARD;
        String bots = "";
        for (int s = 0; s < P; s++) bots += g.stakes(s, 5) ? "뽑" : "안";
        boolean rest = !g.stakes(1, 4) && g.stakes(6, 2) && !g.stakes(6, 1);
        g.pts[6] = 8;
        ok(bots.equals("안뽑안안안뽑뽑") && rest && !g.stakes(6, 5), "    봇과 덤 주사위 (점수 0 5 2 3 1 6 5): 2점이 없는 자리와 쉬움은 안 뽑고, 보통은 다섯 번을 던진 뒤 선두와 1점 안이면, 어려움은 셋째 던지기부터 선두와 1점 안이면 뽑는다: " + bots
            + ". 2점을 앞선 어려움은 안 뽑는다");

        // ---- what a seat knows ----
        boolean found = false, samePaint = true, sameBots = true, differs = false;
        for (int seed = 1; seed <= 12; seed++) {
            DiceHalves m = trading(seed, Game.HARD), n = trading(seed, Game.HARD);
            PlayCheck.key(m, '5', Game.FIRE);
            PlayCheck.key(n, '5', Game.FIRE);
            until(m, DiceHalves.P_JOIN);
            until(n, DiceHalves.P_JOIN);
            for (int s = 1; s < P; s++) { // every other seat joins its halves another way and marks other sums: nothing of that is open
                n.way[s] = (n.way[s] + 1) % 3;
                n.mark[s][0] = 2 + (n.mark[s][0] + 3) % 20;
                n.mark[s][1] = 2 + (n.mark[s][1] + 9) % 20;
                differs |= n.mark[s][0] != m.mark[s][0];
            }
            samePaint &= painted(m).equals(painted(n));
            PlayCheck.key(m, '5', Game.FIRE);
            PlayCheck.key(n, '5', Game.FIRE);
            samePaint &= m.phase == DiceHalves.P_MARK && painted(m).equals(painted(n));
            PlayCheck.key(m, '*', 0);
            PlayCheck.key(n, '*', 0);
            samePaint &= m.phase == DiceHalves.P_THROW && painted(m).equals(painted(n));
            for (int round = 0; round < DiceHalves.THROWS; round++) { // the same open scores: every bot decides the same about the extra die
                for (int s = 0; s < P; s++) m.pts[s] = n.pts[s] = (seed * 7 + s * 3 + round * 5) % 7;
                for (int s = 1; s < P; s++) sameBots &= m.stakes(s, round) == n.stakes(s, round);
            }
            for (int s = 1; s < P; s++) { // and what a swap is worth to a bot is the same whatever the other seat has built and marked
                for (int o = 0; o < P; o++) {
                    if (o == s) continue;
                    for (int give = 0; give < 6; give++) for (int get = 0; get < 6; get++)
                        if (give != get && m.free(s, give) > 0) sameBots &= m.gain(s, o, true, Pact.offer(Pact.SWAP, give, get), true) == n.gain(s, o, true, Pact.offer(Pact.SWAP, give, get), true);
                }
            }
            found = true;
        }
        ok(found && differs && samePaint && sameBots, "    봇의 판단 입력과 그리기 상태에 숨은 값이 없다: 다른 여섯 자리가 짠 방법과 표식을 모두 바꿔도 짜는 화면, 표식 화면, 던지기 직전 화면이 글자와 칠까지 같고, "
            + "봇이 덤 주사위를 뽑을지(공개된 점수만 읽는다)와 맞바꾸기의 값(제 반쪽만 읽는다)이 같다 (시드 12개)");

        // ---- the clocks ----
        g = game(8, -1, Game.NORMAL);
        int ticks = 0;
        boolean stayed = true;
        while (!g.over && ticks < 20000) {
            PlayCheck.turn(g);
            ticks++;
            if (g.phase == DiceHalves.P_MARK) stayed &= g.way[0] == 0;
        }
        DiceHalves.likeliest(DiceHalves.spread(g.hold[0], 0), top);
        ok(g.over && stayed && g.mark[0][0] == top[0] && g.mark[0][1] == top[1], "    시간 초과: 아무 키도 안 눌러도 판이 끝난다 (" + ticks + "틱). 맞바꾸기 30초, 짜기 20초, 표식 20초가 지나면 주사위는 받은 그대로이고 표식은 가장 잘 나오는 두 합("
            + top[0] + ", " + top[1] + ")에 놓인다");
        g = game(9, -1, Game.NORMAL);
        until(g, DiceHalves.P_TRADE);
        if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
        PlayCheck.key(g, '5', Game.FIRE);
        until(g, DiceHalves.P_JOIN);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '5', Game.FIRE); // square 7
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '5', Game.FIRE); // square 13
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE); // a third: refused
        boolean third3 = g.why == 1 && g.mark[0][0] == 7 && g.mark[0][1] == 13;
        PlayCheck.key(g, '4', Game.LEFT);
        PlayCheck.key(g, '5', Game.FIRE); // 13 again: taken off
        boolean off = g.mark[0][1] == 0;
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '5', Game.FIRE); // square 1, the row above the first is the last row: 19 + 0 ... the board runs round
        int put = g.mark[0][1];
        PlayCheck.key(g, '*', 0);
        ok(third3 && off && put == 1 && g.way[0] == 1 && g.phase == DiceHalves.P_THROW, "    키: 6 으로 다시 짜고 5 로 정한 뒤, 판에서 5 로 표식 둘(7, 13)을 놓는다. 셋째는 안 놓이고, 놓인 칸에서 5 는 표식을 뗀다. 2 4 6 8 은 판 끝에서 이어지고 * 로 정하면 던지기가 시작된다");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.EASY, Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 여섯 100판: 1등 69번, 평균 1.89등, 평균 4.68점 (자리 평균 2.68점), 맞바꾼 약속 227건 가운데 깨진 것 49건, 덤 주사위 79번 가운데 2점을 잃은 것 11번";
}
