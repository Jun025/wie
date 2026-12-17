/*
 * 둘 중 하나 (G20): the rules, checked on the game itself, and 100 seeded rounds of bots whose
 * outcome is pinned. The plan gives this game one line, so the rules numbered here are the
 * ones the game's header sets: (1) what a pick is worth, (2) where a place leads, (3) the
 * order of the ten choices and the four small games, (4) what a small game pays, (5) nobody's
 * pick shows before all are open. Run by the build; a FAIL fails it.
 */
public class EitherOrCheck {
    static int bad;
    static final int P = EitherOr.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static EitherOr game(long seed, int me, int others) {
        int[] b = new int[P];
        for (int s = 0; s < P; s++) b[s] = s == 0 ? me : others;
        EitherOr g = new EitherOr();
        g.start(seed, b);
        return g;
    }

    /** Turns until the phase is {@code phase} (or the round is over). */
    static void until(EitherOr g, int phase) {
        while (!g.over && g.phase != phase) PlayCheck.turn(g);
    }

    static String gains(int c, int a, int b) {
        return EitherOr.gain(c, 0, a, b) + " " + EitherOr.gain(c, 1, a, b);
    }

    static String one(int v) {
        return v / 100 + "." + v % 100 / 10 + v % 10;
    }

    /** 100 rounds: seat 0's places and points among the rest. side: -1 seat 0 plays as the bot it is, else a person who always hands in that side and sits the small games out. */
    static String series(int me, int others, int side) {
        int place = 0, points = 0, small = 0, all = 0, ticks = 0, longest = 0;
        int[] zones = new int[3];
        for (int seed = 1; seed <= 100; seed++) {
            EitherOr g = game(seed, side < 0 ? me : -1, others);
            int t = 0;
            for (; !g.over; t++) {
                if (side >= 0 && g.phase == EitherOr.P_ASK) {
                    PlayCheck.key(g, 0, side == 0 ? Game.LEFT : Game.RIGHT);
                    PlayCheck.key(g, '*', 0);
                }
                PlayCheck.turn(g);
            }
            ticks += t;
            longest = Math.max(longest, t);
            place += g.place(0);
            zones[EitherOr.zone(g.place(0))]++;
            points += g.total[0];
            small += g.small[0];
            for (int s = 0; s < P; s++) all += g.total[s];
        }
        String who = side < 0 ? Hub.LEVELS[me] + " 하나" : side == 0 ? "늘 왼쪽만 내는 사람" : "늘 오른쪽만 내는 사람";
        return who + (side < 0 ? "와 " : "과 ") + Hub.LEVELS[others] + " 열다섯 100판: 평균 " + one(place) + "등, 안전 " + zones[0] + " 감옥 " + zones[1] + " 탈락 " + zones[2] + ", 평균 " + one(points)
            + "점 (미니게임에서 " + one(small) + "점, 자리 평균 " + one(all / P) + "점), 한 판 평균 " + ticks / 100 + "틱, 가장 길게 " + longest + "틱";
    }

    public static void main(String[] args) {
        // (1) what a pick is worth: left, right
        ok(gains(0, 8, 8).equals("6 7") && gains(0, 7, 9).equals("0 1") && gains(0, 16, 0).equals("6 7") && gains(8, 12, 4).equals("8 9") && gains(8, 11, 5).equals("0 1"),
            "(1) 함께 모으기: 왼쪽이 8명이면 왼쪽 6점 오른쪽 7점, 7명이면 0점과 1점. 다리 놓기는 12명에 8점과 9점, 11명에 0점과 1점");
        ok(gains(1, 7, 9).equals("4 0") && gains(1, 9, 7).equals("0 4") && gains(1, 8, 8).equals("1 1") && gains(1, 0, 16).equals("4 0") && gains(6, 15, 1).equals("0 5"),
            "(1) 적은 쪽: 7 대 9 면 왼쪽만 4점, 9 대 7 이면 오른쪽만 4점, 8 대 8 이면 모두 1점");
        ok(gains(3, 9, 7).equals("3 0") && gains(3, 7, 9).equals("0 3") && gains(3, 8, 8).equals("1 1") && gains(7, 1, 15).equals("0 4") && gains(7, 8, 8).equals("2 2"),
            "(1) 많은 쪽: 9 대 7 이면 왼쪽만 3점, 7 대 9 면 오른쪽만 3점, 8 대 8 이면 모두 1점");
        ok(gains(2, 11, 5).equals("2 5") && gains(2, 10, 6).equals("2 -2") && gains(5, 13, 3).equals("1 7") && gains(5, 12, 4).equals("1 -3") && gains(9, 8, 8).equals("2 4")
            && gains(9, 7, 9).equals("2 -4"), "(1) 모험: 오른쪽이 5명이면 5점, 6명이면 2점을 잃고 왼쪽은 늘 2점. 보물 동굴은 3명까지 7점, 4명이면 3점을 잃는다");
        int kinds = 0, worst = 0;
        for (int c = 0; c < EitherOr.RULE.length; c++) {
            kinds |= 1 << EitherOr.RULE[c][0];
            if (EitherOr.RULE[c][0] == EitherOr.RISK) worst += EitherOr.RULE[c][4];
        }
        ok(EitherOr.RULE.length == 10 && EitherOr.TEXT.length == 10 && kinds == 15 && worst < EitherOr.START,
            "(1) 선택은 열 개이고 네 종류가 다 있다. 모험에서 다 잃어도 " + worst + "점이라 10점으로 시작한 점수는 0 아래로 안 간다");

        // (2) where a place leads
        String z = "";
        for (int p = 1; p <= P; p++) z += EitherOr.zone(p);
        ok(z.equals("0000001111111122"), "(2) 순위 구간: 1~6등 안전, 7~14등 감옥, 15등과 16등은 탈락 (" + z + ")");

        // (1)(2)(3)(4) on the board: 100 rounds of bots, every opening and every small game
        boolean paid = true, perm = true, zones = true, order = true, group = true, others = true, floor = true;
        int opens = 0, minis = 0, least = 99, ties = 0, level = 0, least4 = 12;
        String trail = "";
        for (int seed = 1; seed <= 100; seed++) {
            EitherOr g = game(seed, seed % 3, (seed / 3) % 3);
            int[] before = new int[P];
            String steps = "";
            int was = -1;
            while (!g.over) {
                int phase = g.phase;
                for (int s = 0; s < P; s++) before[s] = g.total[s];
                PlayCheck.turn(g);
                if (g.phase == phase) continue;
                if (g.phase == EitherOr.P_OPEN) {
                    opens++;
                    steps += " 고름";
                    int a = 0;
                    for (int s = 0; s < P; s++) if (g.pick[s] == 0) a++;
                    paid &= a == g.left && P - a == g.right;
                    for (int s = 0; s < P; s++) paid &= g.total[s] - before[s] == EitherOr.gain(g.choice, g.pick[s], a, P - a) && g.gained[s] == g.total[s] - before[s];
                } else if (g.phase == EitherOr.P_MINI) {
                    steps += " " + g.sub.name();
                } else if (g.phase == EitherOr.P_MINI_OUT) {
                    minis++;
                    int n = g.sub.seats();
                    boolean race = g.sub == g.blocks || g.sub == g.sums;
                    int mine = 0;
                    for (int s = 0; s < n; s++) {
                        int above = 0, tied = 0;
                        for (int t = 0; t < n; t++) {
                            int d = g.sub == g.cards ? g.cards.hand[t] - g.cards.hand[s] : g.sub.place(s) - g.sub.place(t);
                            if (d > 0) above++;
                            else if (d == 0) tied++;
                        }
                        group &= g.total[s] - before[s] == EitherOr.miniGain(above, tied, n) && g.gained[s] == g.total[s] - before[s];
                        if (tied > 1) level++;
                        mine += g.total[s] - before[s];
                    }
                    least4 = Math.min(least4, n == 4 ? mine : 12);
                    for (int g0 = n; g0 < P; g0 += n) {
                        int sum = 0, top = 0, twos = 0;
                        for (int s = g0; s < g0 + n; s++) {
                            sum += g.total[s] - before[s];
                            top = Math.max(top, g.total[s] - before[s]);
                            if (g.total[s] - before[s] == 2) twos++;
                        }
                        others &= top == 6 && sum == (n == 4 ? 12 : 18) && (!race || twos == 3);
                    }
                }
                if (was != g.step) was = g.step;
            }
            if (seed == 1) trail = steps;
            order &= steps.equals(trail);
            int[] at = new int[P + 1], zone = new int[3];
            for (int s = 0; s < P; s++) {
                int p = g.place(s);
                if (p < 1 || p > P || at[p]++ > 0) perm = false;
                else zone[EitherOr.zone(p)]++;
                least = Math.min(least, g.total[s]);
                for (int t = 0; t < s; t++) if (g.total[s] == g.total[t] && g.small[s] == g.small[t]) ties++;
            }
            zones &= zone[0] == 6 && zone[1] == 8 && zone[2] == 2;
            floor &= least >= 0;
        }
        ok(paid, "(1) 판 위에서도: 봇 100판의 공개 " + opens + "번 모두 열여섯 자리의 점수가 그 쪽 사람 수로 계산한 값만큼 바뀐다");
        ok(perm && zones, "(2) 봇 100판 모두 등수는 1등부터 16등까지 하나씩이고 안전 6명, 감옥 8명, 탈락 2명이다 (점수와 미니게임 점수가 다 같아 제비로 가른 짝 " + ties + "쌍)");
        ok(order && trail.equals(" 고름 고름 블록 세기 고름 고름 합 네모 찾기 고름 고름 잔디 조각 깔기 고름 고름 기억 족보 고름 고름"), "(3) 순서:" + trail);
        String pays = "";
        for (int i = 0; i < 4; i++) pays += EitherOr.miniGain(i, 1, 4) + " ";
        pays += "/ ";
        for (int i = 0; i < 8; i++) pays += EitherOr.miniGain(i, 1, 8) + " ";
        ok(pays.equals("6 4 2 0 / 6 4 4 2 2 0 0 0 "), "(4) 미니게임 점수, 순위대로: 넷이서 " + pays.replace("/", "/ 여덟이서"));
        ok(EitherOr.miniGain(1, 3, 4) == 2 && EitherOr.miniGain(0, 2, 4) == 5 && EitherOr.miniGain(0, 4, 4) == 3 && EitherOr.miniGain(2, 2, 4) == 1 && EitherOr.miniGain(1, 2, 8) == 4
            && EitherOr.miniGain(2, 2, 8) == 3, "(4) 같은 순위는 그 자리들의 점수를 나눈다: 먼저 맞힌 한 명 6점과 나머지 셋 2점씩, 둘이 1등이면 5점씩, 넷이 다 같으면 3점씩");
        ok(group && minis == 400, "(4) 판 위에서도: 미니게임 " + minis + "번 모두 내 조의 점수가 품은 게임의 순위(기억 족보는 족보)대로 붙는다 (같은 순위로 나눈 자리 " + level
            + "개, 넷이 받은 합은 " + least4 + "점에서 12점)");
        ok(others, "(4) 다른 조: 먼저 맞히는 게임은 조마다 한 명이 6점이고 셋이 2점, 기억 족보는 조마다 6 4 2 0, 잔디 조각 깔기는 여덟이 6 4 4 2 2 0 0 0");
        ok(floor, "    100판에서 가장 낮았던 점수 " + least + "점 (0 아래 없음)");

        // (2) the tie-break
        EitherOr g = game(5, Game.NORMAL, Game.NORMAL);
        until(g, EitherOr.P_END);
        for (int s = 0; s < P; s++) g.total[s] = g.small[s] = 7;
        boolean lots = true;
        for (int s = 0; s < P; s++) lots &= g.place(s) == g.lot[s] + 1;
        g.small[9] = 8;
        ok(lots && g.place(9) == 1, "(2) 점수가 같으면 미니게임 점수, 그것도 같으면 처음에 뽑은 제비 순서다");

        // (5) nobody's pick shows before all are open
        g = game(11, -1, Game.HARD);
        boolean none = g.phase == EitherOr.P_ASK;
        for (int s = 1; s < P; s++) none &= g.pick[s] < 0 && g.shown(s) < 0;
        PlayCheck.key(g, 0, Game.RIGHT);
        none &= g.pick[0] < 0 && g.shown(0) < 0; // moving the cursor hands nothing in
        PlayCheck.key(g, '5', Game.FIRE);
        boolean mine = g.pick[0] == 1 && g.shown(0) == 1 && g.phase == EitherOr.P_BOTS;
        PlayCheck.turn(g);
        boolean shut = g.phase == EitherOr.P_SHUT;
        for (int s = 1; s < P; s++) shut &= g.pick[s] >= 0 && g.shown(s) < 0;
        for (int i = 0; i < EitherOr.SHUT_T - 1; i++) {
            PlayCheck.turn(g);
            for (int s = 1; s < P; s++) shut &= g.shown(s) < 0;
        }
        PlayCheck.turn(g);
        boolean open = g.phase == EitherOr.P_OPEN;
        for (int s = 0; s < P; s++) open &= g.shown(s) == g.pick[s];
        ok(none, "(5) 내가 내기 전에는 봇이 아직 고르지 않았다 (열다섯 자리 모두 빈칸)");
        ok(mine && shut, "(5) 내고 나서 열기 전 " + EitherOr.SHUT_T + "틱 동안 화면이 받는 남의 선택은 열다섯 자리 모두 가려져 있고 내 것만 보인다");
        ok(open, "(5) 열면 열여섯 자리가 한꺼번에 보인다");
        String a = "", b = "";
        for (int side = 0; side < 2; side++) {
            g = game(11, -1, Game.HARD);
            for (int c = 0; c < 2; c++) {
                until(g, EitherOr.P_ASK);
                PlayCheck.key(g, 0, side == 0 ? Game.LEFT : Game.RIGHT);
                PlayCheck.key(g, '*', 0);
                until(g, EitherOr.P_OPEN);
                for (int s = 1; s < P; s++) {
                    if (c == 0 && side == 0) a += g.pick[s];
                    else if (c == 0) b += g.pick[s];
                }
            }
        }
        ok(a.equals(b) && a.length() == 15, "(5) 봇은 내 선택을 보지 않는다: 내가 왼쪽을 내든 오른쪽을 내든 그 판 봇 열다섯의 선택이 같다 (" + a + ")");

        // keys and time
        g = game(3, -1, Game.NORMAL);
        PlayCheck.key(g, 0, Game.RIGHT);
        for (int i = 0; i < EitherOr.ASK_T - 1; i++) PlayCheck.turn(g);
        boolean waiting = g.phase == EitherOr.P_ASK && g.pick[0] < 0;
        PlayCheck.turn(g);
        ok(waiting && g.pick[0] == 1 && g.phase == EitherOr.P_BOTS, "    15초(150틱)가 지나면 표시된 쪽(오른쪽)으로 낸다");
        until(g, EitherOr.P_ASK);
        int total = g.total[0];
        PlayCheck.key(g, '#', 0);
        boolean view = g.board && g.phase == EitherOr.P_ASK && g.pick[0] < 0;
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '#', 0);
        ok(view && !g.board && g.pick[0] == 0 && g.total[0] == total, "    # 은 순위만 펴고 접는다 (펴 둔 채로도 * 는 표시된 쪽을 낸다)");
        g = game(4, -1, Game.NORMAL);
        int ticks = 0;
        for (; !g.over; ticks++) PlayCheck.turn(g);
        ok(ticks < 9000 && g.phase == EitherOr.P_END, "    아무 키도 안 눌러도 판이 끝난다: " + ticks + "틱 (" + ticks / 600 + "분 " + ticks % 600 / 10 + "초)");
        ok(EitherOr.edge(0, 50) < 0 && EitherOr.edge(0, 5) > 0 && EitherOr.edge(2, 10) > 0 && EitherOr.edge(2, 60) < 0 && EitherOr.edge(3, 20) < 0 && EitherOr.edge(1, 20) > 0,
            "    어려움 봇의 셈: 장작이 딱 모일 듯하면 넣고 넉넉하면 쬐기만 한다, 다리가 한산하면 건너고 붐비면 돌아간다, 많은 쪽과 적은 쪽을 따라간다");

        String line = series(Game.NORMAL, Game.NORMAL, -1);
        ok(line.equals(series(Game.NORMAL, Game.NORMAL, -1)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.EASY, Game.EASY, -1));
        System.out.println("     " + series(Game.HARD, Game.HARD, -1));
        System.out.println("     " + series(Game.HARD, Game.EASY, -1));
        System.out.println("     " + series(Game.HARD, Game.NORMAL, -1));
        System.out.println("     " + series(Game.EASY, Game.HARD, -1));
        for (int lv = 0; lv < 3; lv++) {
            System.out.println("     " + series(0, lv, 0));
            System.out.println("     " + series(0, lv, 1));
        }
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "보통 하나와 보통 열다섯 100판: 평균 8.62등, 안전 38 감옥 52 탈락 10, 평균 46.89점 (미니게임에서 11.00점, 자리 평균 47.25점), 한 판 평균 2248틱, 가장 길게 2616틱";
}
