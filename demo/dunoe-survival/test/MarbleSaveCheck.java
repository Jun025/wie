/*
 * 구슬 아끼기 (G45): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a promise has a bot do, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL
 * fails it.
 */
import javax.microedition.lcdui.Graphics;

public class MarbleSaveCheck {
    static int bad;
    static final int P = MarbleSave.P, PICK = MarbleSave.P_PICK, SHOW = MarbleSave.P_SHOW, ROUNDS = MarbleSave.ROUNDS, START = MarbleSave.START;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static MarbleSave game(long seed, int... bots) {
        MarbleSave g = new MarbleSave();
        g.start(seed, bots);
        return g;
    }

    /** The person with two bots against three, on to the person's first turn. */
    static MarbleSave person(long seed, int others) {
        MarbleSave g = game(seed, -1, others, others, others, others, others);
        to(g, PICK);
        return g;
    }

    static void to(MarbleSave g, int phase) {
        while (!g.over && (g.busy || g.phase != phase)) PlayCheck.turn(g);
    }

    static void next(MarbleSave g, int phase) {
        do PlayCheck.turn(g); while (!g.over && (g.busy || g.phase != phase));
    }

    /** No offer up: what follows is the check's own round. */
    static void quiet(MarbleSave g) {
        if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
    }

    /** One round with these marbles put in, seat by seat, on to its showing. */
    static void round(MarbleSave g, int... puts) {
        if (g.phase != PICK || g.busy) next(g, PICK);
        quiet(g);
        for (int s = 1; s < P; s++) g.plan[s] = puts[s];
        g.open(puts[0]);
        to(g, SHOW);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(MarbleSave g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String places(MarbleSave g, int[] won, int[] left) {
        System.arraycopy(won, 0, g.won, 0, 2);
        System.arraycopy(left, 0, g.left, 0, P);
        String s = "";
        for (int i = 0; i < P; i++) s += g.place(i);
        return s;
    }

    static String hundredth(int sum, int per) {
        int v = sum * 100 / per;
        return v / 100 + "." + v % 100 / 10 + v % 10;
    }

    static String series(String who, int... bots) {
        int mine = 0, theirs = 0, level = 0, first = 0, places = 0, left = 0, all = 0, rounds = 0, voids = 0, early = 0, made = 0, broken = 0;
        for (int seed = 1; seed <= 100; seed++) {
            MarbleSave g = game(seed, (int[]) bots.clone());
            while (!g.over) PlayCheck.turn(g);
            int w = g.winSide();
            if (w == 0) mine++;
            else if (w == 1) theirs++;
            else level++;
            if (g.place(0) == 1) first++;
            places += g.place(0);
            left += g.left[0];
            for (int s = 0; s < P; s++) all += g.left[s];
            rounds += g.round + 1;
            if (g.won[0] == MarbleSave.NEED || g.won[1] == MarbleSave.NEED) early++;
            for (int r = 0; r <= g.round; r++) if (g.winner[r] == MarbleSave.VOID) voids++;
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) made++;
                if (g.pact.state[p] == Pact.BROKEN) broken++;
            }
        }
        return who + " 100판: 우리 편 " + mine + "승 " + theirs + "패 " + level + "무, 내가 1등 " + first + "번, 평균 " + hundredth(places, 100) + "등, 내게 남은 구슬 평균 " + hundredth(left, 100) + "개 (자리 평균 "
            + hundredth(all, 600) + "개), 한 판에 평균 " + hundredth(rounds, 100) + "라운드, 세 번 먼저 이겨 끝난 판 " + early + ", 없던 일이 된 라운드 " + voids + ", 약속 " + made + "건 가운데 깨진 것 " + broken + "건";
    }

    public static void main(String[] args) {
        int E = Game.EASY, N = Game.NORMAL, H = Game.HARD;
        // ---- (1) the first side to win three rounds ends it ----
        MarbleSave g = person(1, E);
        round(g, 2, 2, 2, 0, 0, 0);
        round(g, 1, 0, 0, 0, 0, 0);
        boolean two = !g.over && g.won[0] == 2 && g.won[1] == 0 && g.round == 1;
        next(g, PICK);
        two &= !g.over && g.round == 2;
        round(g, 0, 0, 1, 0, 0, 0);
        while (!g.over && g.phase == SHOW) PlayCheck.turn(g);
        ok(two && g.over && g.won[0] == 3 && g.round == 2 && g.round().equals("3/5") && g.winSide() == 0, "(1) 세 번 먼저 이기면 끝난다: 두 번 이긴 뒤에는 이어 가고, 세 번째로 이기면 남은 두 판을 하지 않는다 (머리의 판 수 3/5)");
        g = person(2, E);
        round(g, 2, 2, 2, 1, 1, 1);
        round(g, 0, 0, 0, 1, 1, 1);
        round(g, 1, 1, 1, 0, 0, 0);
        round(g, 0, 0, 0, 1, 0, 0);
        boolean four = !g.over && g.won[0] == 2 && g.won[1] == 2;
        round(g, 0, 0, 0, 0, 0, 0);
        while (!g.over && g.phase == SHOW) PlayCheck.turn(g);
        ok(four && g.over && g.round == ROUNDS - 1 && g.round().equals("5/5") && g.won[0] == 2 && g.won[1] == 2 && g.winner[4] == MarbleSave.VOID && g.sum(0, g.left) == 21 && g.sum(1, g.left) == 23
            && g.winSide() == 1, "    많아도 다섯 판이다: 2 대 2 에서 다섯째 판이 없던 일이 되면 거기서 끝나고, 이긴 판 수가 같으면 구슬을 더 남긴 편(21개 대 23개)이 이긴다 (머리의 판 수 5/5)");

        // ---- (2) only the losing side's sum is shown, (4) what was put in is gone ----
        g = person(3, E);
        round(g, 1, 2, 0, 3, 3, 1);
        String scr = painted(g);
        for (int i = 0; i < 20; i++) PlayCheck.turn(g);
        String counted = painted(g);
        boolean gone = g.left[0] == 9 && g.left[1] == 8 && g.left[2] == 10 && g.left[3] == 7 && g.left[4] == 7 && g.left[5] == 9;
        boolean lostOnly = g.winner[0] == 1 && g.lost[0] == 3 && !scr.equals(counted) && counted.indexOf("3개@") >= 0 && counted.indexOf("7개") < 0 && counted.indexOf("졌어요") >= 0
            && counted.indexOf("이겼어요") >= 0;
        round(g, 2, 1, 1, 2, 1, 1);
        for (int i = 0; i < 20; i++) PlayCheck.turn(g);
        String level = painted(g);
        boolean voided = g.winner[1] == MarbleSave.VOID && g.lost[1] == -1 && g.won[0] == 0 && g.won[1] == 1 && g.left[0] == 7 && g.left[3] == 5 && level.indexOf("같아요") >= 0
            && level.indexOf("없던 일") >= 0 && level.indexOf("4개@") < 0;
        next(g, PICK);
        voided &= g.round == 2;
        quiet(g);
        for (int i = 0; i < 20; i++) PlayCheck.key(g, '2', Game.UP);
        boolean capped = g.cv == 7;
        for (int i = 0; i < 20; i++) PlayCheck.key(g, '8', Game.DOWN);
        capped &= g.cv == 0;
        g.plan[1] = 99; // more than it has: all it has goes in, no more
        g.open(99);
        capped &= g.put[0] == 7 && g.left[0] == 0 && g.put[1] == 7 && g.left[1] == 0;
        ok(lostOnly, "(2) 진 편이 넣은 수만 뜬다: 우리 편이 3개, 상대 편이 7개를 넣으면 우리 병에만 「3개」가 세어지며 뜨고(이어진 두 화면이 다르다) 상대 병은 「이겼어요」뿐이다. 7 은 화면 어디에도 없다");
        ok(gone && voided && capped, "(4) 넣은 구슬은 돌아오지 않는다: 이긴 편도 진 편도 넣은 만큼 줄고(9 8 10 대 7 7 9), 두 병이 같아 없던 일이 된 판에도 줄어든다. 가진 것보다 많이는 못 넣는다 (2 를 눌러도 7개까지)");

        // ---- (3) the ranking ----
        g = game(4, E, E, E, E, E, E);
        while (!g.over) PlayCheck.turn(g);
        String a = places(g, new int[] {3, 1}, new int[] {4, 7, 4, 9, 2, 9}), b = places(g, new int[] {1, 3}, new int[] {4, 7, 4, 9, 2, 9});
        String c = places(g, new int[] {2, 2}, new int[] {6, 5, 4, 6, 5, 4}), d = places(g, new int[] {2, 2}, new int[] {4, 7, 4, 9, 2, 9});
        ok(a.equals("212464") && b.equals("545131") && c.equals("135135") && d.equals("545131"), "(3) 순위는 이긴 편의 구슬 많은 순, 그다음 진 편의 구슬 많은 순이다: 우리 편이 이기면 " + a + ", 상대 편이 이기면 " + b
            + " (같은 수는 같은 등수). 이긴 판 수가 같으면 구슬을 더 남긴 편이 이긴 편이고(" + d + "), 그것도 같으면 여섯이 구슬 순이다(" + c + ")");

        // ---- what a seat cannot know: what each put in, what the winning side put in, what the others have left ----
        boolean same = true, blind = false, bites = false, opened = false;
        int looked = 0;
        MarbleSave x = person(5, H), y = person(5, H), z = person(5, H);
        quiet(x);
        quiet(y);
        quiet(z);
        for (int s = 1; s < P; s++) x.plan[s] = y.plan[s] = z.plan[s] = s == 3 ? 2 : 1;
        y.plan[4] = 8; // seven more marbles in the winning jar: nothing public moves
        z.plan[1] = 0; // one fewer in the losing jar: that is public
        x.open(1);
        y.open(1);
        z.open(1);
        while (x.phase != PICK && !x.over) {
            PlayCheck.turn(x);
            PlayCheck.turn(y);
            PlayCheck.turn(z);
            if (x.busy) continue;
            looked++;
            same &= painted(x).equals(painted(y));
            if (x.phase == SHOW) bites |= !painted(x).equals(painted(z));
        }
        blind = x.left[4] == 9 && y.left[4] == 2 && x.winner[0] == 1 && y.winner[0] == 1 && x.lost[0] == 3 && y.lost[0] == 3 && x.plan[1] == y.plan[1] && x.plan[2] == y.plan[2] && x.plan[3] == y.plan[3] && x.plan[5] == y.plan[5] && x.pact.np == y.pact.np;
        for (int r = 1; r < ROUNDS; r++) {
            round(x, 0, 0, 0, 0, 0, 0);
            round(y, 0, 0, 0, 0, 0, 0);
            same &= painted(x).equals(painted(y));
        }
        while (!x.over) {
            PlayCheck.turn(x);
            PlayCheck.turn(y);
        }
        opened = x.table.said(4).equals("9개") && y.table.said(4).equals("2개") && !painted(x).equals(painted(y)) && x.table.said(1).equals("9개");
        ok(same && blind && bites && opened, "    각자 넣은 수와 이긴 편이 넣은 수와 남의 남은 구슬은 숨은 값이다: 이긴 편의 한 봇이 1개를 넣은 판과 8개를 넣은 판(이긴 병은 4개와 11개)의 화면이 " + looked
            + "번과 그 뒤 네 판 모두 글자와 칠까지 같고, 다음 판에 다른 봇 넷(어려움)이 넣으려는 수가 같다. 진 편의 수를 1 줄인 판은 화면이 달라지고, 판이 끝나면 남은 구슬이 열린다 (9개와 2개)");
        g = person(6, H);
        g.round = 2;
        g.winner[0] = 0;
        g.lost[0] = 4;
        g.winner[1] = 1;
        g.lost[1] = 5;
        ok(g.guess(1) == 19 && g.guess(0) == 19, "    어려움 봇의 짐작은 공개된 수만 읽는다: 4개로 진 편은 30 - 4, 그 판을 이긴 편은 적어도 그보다 많으니 30 - 6 으로 잡는다 (두 판 뒤 두 편 모두 19개)");

        // ---- promises ----
        int[] buf = new int[Pact.LINES];
        g = person(7, N);
        quiet(g);
        boolean side = g.offers(0, 3, buf) == 0 && g.offers(0, 5, buf) == 0 && g.offers(0, 1, buf) == 3 && g.offers(0, 2, buf) == 3;
        g.left[0] = 3;
        side &= g.offers(0, 1, buf) == 2;
        g.left[0] = 1;
        side &= g.offers(0, 1, buf) == 1;
        g.left[0] = START;
        g.pact.temper[1] = Pact.LOYAL;
        boolean kept = g.pact.ask(0, 1, Pact.offer(Pact.SAVE, 0, 0)) == Pact.YES;
        int p = g.pact.last, wrote = g.plan[1];
        g.open(0);
        to(g, SHOW);
        kept &= wrote >= MarbleSave.MANY && g.pact.state[p] == Pact.KEPT && g.pact.trust[0][1] == 1 && g.table.said(1).equals(wrote + "개 냄") && g.table.said(2).equals("우리");
        g = person(7, N);
        quiet(g);
        g.pact.temper[1] = Pact.LOYAL;
        boolean broke = g.pact.ask(0, 1, Pact.offer(Pact.SAVE, 0, 0)) == Pact.YES;
        p = g.pact.last;
        g.pact.temper[1] = Pact.FICKLE;
        g.pact.roll[p] = 0; // 변덕형 with this number goes back on its word
        g.plan[1] = g.decide(1);
        int less = g.plan[1];
        g.open(0);
        to(g, SHOW);
        broke &= less < MarbleSave.MANY && g.pact.state[p] == Pact.BROKEN && g.pact.trust[0][1] == -2 && g.table.said(1).equals(less + "개 냄");
        ok(side && kept && broke, "    약속 「이번엔 많이 내 줘요」: 같은 편에게만 말을 걸 수 있다. 지키기로 한 봇(의리형)은 " + MarbleSave.MANY + "개 이상(" + wrote + "개)을 넣고, 깨기로 한 봇(변덕형)은 그보다 적게(" + less
            + "개) 넣는다. 약속한 둘만 서로 넣은 수를 자리 띠에서 보고(「" + wrote + "개 냄」), 지킨 봇을 보는 내 믿음은 +1, 깬 봇은 -2 가 된다");
        g = person(8, N);
        quiet(g);
        g.pact.temper[2] = Pact.LOYAL;
        boolean mine = g.pact.ask(0, 2, Pact.offer(Pact.SPARE, 4, 0)) == Pact.YES;
        g.open(3); // one short of what the person said
        to(g, SHOW);
        mine &= g.pact.trust[2][0] == -2 && g.pact.grudge[2][0];
        next(g, PICK);
        quiet(g);
        mine &= g.pact.ask(0, 2, Pact.offer(Pact.SPARE, 2, 0)) == Pact.NO;
        MarbleSave h = person(8, N);
        quiet(h);
        h.pact.temper[2] = Pact.LOYAL;
        h.pact.ask(0, 2, Pact.offer(Pact.SPARE, 4, 0));
        h.open(4);
        to(h, SHOW);
        ok(mine && h.pact.trust[2][0] == 1 && !h.pact.grudge[2][0], "    약속 「이번엔 내가 4개 낼게요」: 4개를 넣으면 그 봇의 믿음이 +1, 3개만 넣으면 -2 가 되고 의리형은 그 뒤로 내 제안을 받지 않는다");
        g = person(9, N);
        boolean calc = g.gain(1, 0, false, Pact.offer(Pact.SAVE, 0, 0), true) >= g.gain(1, 0, false, Pact.offer(Pact.SAVE, 0, 0), false);
        g.round = ROUNDS - 1;
        calc &= g.gain(1, 0, false, Pact.offer(Pact.SAVE, 0, 0), true) < g.gain(1, 0, false, Pact.offer(Pact.SAVE, 0, 0), false);
        ok(calc, "    계산형의 셈: 판이 남아 있으면 지키는 쪽이 이득이고(깨면 믿음을 잃는다), 마지막 판에는 깨는 쪽이 이득이다");

        // ---- out of time ----
        g = person(10, E);
        quiet(g);
        int ticks = 0;
        while (g.phase == PICK) {
            PlayCheck.turn(g);
            ticks++;
        }
        ok(ticks == MarbleSave.PICK_T && g.put[0] == 2 && g.left[0] == START - 2, "    시간 초과: " + MarbleSave.PICK_T + "틱 뒤 보이는 수(처음에는 2개)만큼 넣는다");

        // ---- the bots ----
        String line = series("어려움 셋 대 쉬움 셋", H, H, H, E, E, E);
        ok(line.equals(series("어려움 셋 대 쉬움 셋", H, H, H, E, E, E)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series("보통 하나와 쉬움 다섯", N, E, E, E, E, E));
        System.out.println("     " + series("쉬움 여섯", E, E, E, E, E, E));
        System.out.println("     " + series("보통 셋 대 쉬움 셋", N, N, N, E, E, E));
        System.out.println("     " + series("어려움 하나와 쉬움 다섯", H, E, E, E, E, E));
        System.out.println("     " + series("어려움 셋 대 보통 셋", H, H, H, N, N, N));
        System.out.println("     " + series("보통 여섯", N, N, N, N, N, N));
        System.out.println("     " + series("어려움 여섯", H, H, H, H, H, H));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 셋 대 쉬움 셋 100판: 우리 편 64승 30패 6무, 내가 1등 46번, 평균 2.32등, 내게 남은 구슬 평균 1.16개 (자리 평균 1.86개), 한 판에 평균 4.06라운드, 세 번 먼저 이겨 끝난 판 65, 없던 일이 된 라운드 54, 약속 288건 가운데 깨진 것 29건";
}
