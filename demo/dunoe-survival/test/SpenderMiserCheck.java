/*
 * 큰손과 구두쇠 (G43): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class SpenderMiserCheck {
    static int bad;
    static final int P = SpenderMiser.P, PUT = SpenderMiser.PUT, GIVE = SpenderMiser.GIVE, NOTES = SpenderMiser.NOTES;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static SpenderMiser game(long seed, int me, int others) {
        SpenderMiser g = new SpenderMiser();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** On to the person's paying of the next round (or the end). */
    static void toPick(SpenderMiser g) {
        do PlayCheck.turn(g); while (!g.over && (g.busy || g.phase != SpenderMiser.P_PICK));
    }

    /** On to the last showing of the round: both names are up. */
    static void toShow(SpenderMiser g) {
        while (!g.over && g.phase != SpenderMiser.P_SMALL) PlayCheck.turn(g);
    }

    /** Seat {@code s} pays these amounts, in whatever notes make them. */
    static boolean pay(SpenderMiser g, int s, int put, int give) {
        int[] a = new int[NOTES], b = new int[NOTES], rest = new int[NOTES];
        if (!SpenderMiser.makes(g.held[s], give, b)) return false;
        for (int k = 0; k < NOTES; k++) rest[k] = g.held[s][k] - b[k];
        return SpenderMiser.makes(rest, put, a) && g.hand(s, a, b);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(SpenderMiser g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int money(SpenderMiser g) {
        int all = 0;
        for (int s = 0; s < P; s++) all += SpenderMiser.worth(g.held[s]);
        for (int r = 0; r < SpenderMiser.ROUNDS; r++) all += g.sums[r][PUT] + g.sums[r][GIVE];
        return all;
    }

    static boolean sound = true;

    static String series(int me, int others) {
        int first = 0, places = 0, mine = 0, tight = 0, none = 0, marks = 0, pushed = 0;
        for (int seed = 1; seed <= 100; seed++) {
            SpenderMiser g = game(seed, me, others);
            while (!g.over) {
                PlayCheck.turn(g);
                for (int s = 0; s < P; s++) for (int k = 0; k < NOTES; k++) sound &= g.held[s][k] >= 0;
                if (g.phase == SpenderMiser.P_SMALL) sound &= money(g) == 150 * P;
            }
            if (g.place(0) == 1) first++;
            places += g.place(0);
            mine += g.spender[0];
            tight += g.miser[0];
            for (int r = 0; r < SpenderMiser.ROUNDS; r++) {
                if (g.spenderOf[r] < 0) none++;
                if (g.sums[r][PUT] >= 50) pushed++;
            }
            for (int s = 0; s < P; s++) marks += g.miser[s];
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 다섯 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 내 큰손 표 평균 "
            + mine / 100 + "." + mine % 100 / 10 + mine % 10 + "장, 내 구두쇠 표 평균 " + tight / 100 + "." + tight % 100 / 10 + tight % 10 + "장, 큰손이 없던 판 " + none + "번, 구두쇠 표 모두 "
            + marks + "장, 넣기 합이 50 이상인 판 " + pushed + "번";
    }

    public static void main(String[] args) {
        // ---- (1) no change: an amount is the notes it is paid in ----
        int[] purse = SpenderMiser.PURSE, noOnes = {0, 10, 4, 1}, few = {2, 0, 1, 0};
        ok(SpenderMiser.worth(purse) == 150 && SpenderMiser.makes(purse, 150, null) && !SpenderMiser.makes(purse, 151, null) && SpenderMiser.makes(purse, 99, null)
            && !SpenderMiser.makes(noOnes, 3, null) && SpenderMiser.makes(noOnes, 5, null) && !SpenderMiser.makes(noOnes, 141, null) && SpenderMiser.makes(noOnes, 140, null)
            && SpenderMiser.makes(few, 12, null) && !SpenderMiser.makes(few, 13, null) && !SpenderMiser.makes(few, 7, null) && SpenderMiser.near(noOnes, 3, true) == 5
            && SpenderMiser.near(noOnes, 2, false) == 0 && SpenderMiser.near(noOnes, 7, true) == 5, "(1) 거스름돈이 없다: 처음 돈은 150 이고 151 은 못 만든다. 1 이 없으면 3 은 못 내고 5 는 낸다 (1 둘과 10 하나로는 12 는 되고 7 과 13 은 안 된다)");
        SpenderMiser g = game(1, -1, Game.EASY);
        toPick(g);
        boolean refused = !g.hand(0, new int[] {0, 0, 0, 2}, new int[NOTES]) && !g.hand(0, new int[] {6, 0, 0, 0}, new int[] {5, 0, 0, 0}) && !g.hand(0, new int[] {-1, 0, 0, 0}, new int[NOTES])
            && SpenderMiser.worth(g.plan[0][PUT]) == 0 && SpenderMiser.worth(g.plan[0][GIVE]) == 0 && SpenderMiser.worth(g.held[0]) == 150 && g.phase == SpenderMiser.P_PICK;
        for (int i = 0; i < 12; i++) PlayCheck.key(g, '6', Game.RIGHT); // twelve 1s asked for: ten there are
        boolean ten = g.sel[PUT][0] == 10;
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '6', Game.RIGHT); // and none is left for the other box
        ten &= g.sel[GIVE][0] == 0;
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        ok(refused && ten && g.phase == SpenderMiser.P_OPEN && SpenderMiser.worth(g.plan[0][PUT]) == 10 && SpenderMiser.worth(g.plan[0][GIVE]) == 5 && SpenderMiser.worth(g.held[0]) == 135,
            "(1) 가진 돈으로 만들 수 없는 금액은 거부된다: 50 두 장, 1 열한 장, 음수는 거절되고 판이 그대로다. 키로는 1 을 열 장까지만 넣을 수 있고 낸 돈(10 과 5)은 사라진다 (남은 돈 135)");

        // ---- (2) the most put, alone ----
        ok(SpenderMiser.topPutter(new int[] {30, 30, 20, 5, 0, 0}) == 2 && SpenderMiser.topPutter(new int[] {30, 30, 20, 20, 5, 0}) == 4 && SpenderMiser.topPutter(new int[] {7, 7, 7, 7, 7, 7}) == -1
            && SpenderMiser.topPutter(new int[] {0, 0, 0, 0, 0, 0}) == -1 && SpenderMiser.topPutter(new int[] {0, 0, 0, 0, 0, 1}) == 5 && SpenderMiser.topPutter(new int[] {30, 10, 10, 0, 0, 0}) == 0
            && SpenderMiser.topPutter(new int[] {9, 9, 0, 0, 0, 0}) == -1,
            "(2) 가장 많이 넣은 사람이 여럿이면 다음으로 많이 넣은 사람이 받는다: 30 30 20 은 20 이, 30 30 20 20 5 는 5 가 큰손. 모두 같거나 남은 사람이 0 을 넣었으면 아무도 못 받는다");
        g = game(2, -1, Game.EASY);
        toPick(g);
        int[][] round = {{30, 2}, {30, 3}, {20, 0}, {5, 3}, {0, 5}, {0, 2}}; // seat 2 puts 20 behind two 30s and gives nothing
        boolean paid = true;
        for (int s = 0; s < P; s++) paid &= pay(g, s, round[s][0], round[s][1]);
        g.open();
        toShow(g);
        ok(paid && g.spenderOf[0] == 2 && g.spender[2] == 1 && g.spender[0] == 0 && g.spender[1] == 0 && g.sums[0][PUT] == 85 && g.sums[0][GIVE] == 15,
            "(2) 판에서: 30 30 20 5 0 0 을 넣으면 20 을 넣은 자리가 큰손 표를 받고, 보이는 합은 넣기 85 와 베풀기 15 다");

        // ---- (3) the round's 큰손 is spared ----
        ok(SpenderMiser.leastGivers(new int[] {0, 3, 3, 5, 5, 5}, 0) == 6 && SpenderMiser.leastGivers(new int[] {0, 3, 3, 5, 5, 5}, -1) == 1
            && SpenderMiser.leastGivers(new int[] {2, 2, 2, 2, 2, 2}, 3) == 55 && SpenderMiser.leastGivers(new int[] {0, 0, 4, 4, 4, 4}, 5) == 3,
            "(3) 큰손은 구두쇠를 면한다: 0 3 3 5 5 5 를 베풀고 0 을 낸 자리가 큰손이면 3 을 낸 둘이 구두쇠다 (큰손이 아니면 0 을 낸 자리). 가장 적게 낸 사람이 여럿이면 모두 받고 0 도 가장 적은 것이다");
        ok(g.misersOf[0] == (1 | 1 << 5) && g.miser[2] == 0 && g.miser[0] == 1 && g.miser[5] == 1 && g.miser[1] == 0,
            "(3) 판에서: 하나도 안 베푼 큰손(2번 자리)은 구두쇠 표를 안 받고, 그다음으로 적게(2) 베푼 두 자리가 받는다");

        // ---- (4) most 구두쇠 marks is last, whatever else ----
        g = game(3, Game.EASY, Game.EASY);
        while (!g.over) PlayCheck.turn(g);
        System.arraycopy(new int[] {5, 2, 2, 1, 0, 0}, 0, g.spender, 0, P);
        System.arraycopy(new int[] {4, 1, 0, 4, 2, 3}, 0, g.miser, 0, P);
        String places = "";
        for (int s = 0; s < P; s++) places += g.place(s);
        ok(places.equals("521534"), "(4) 구두쇠 표가 가장 많으면 큰손 표가 가장 많아도(다섯 장) 1등이 못 되고 꼴찌다. 나머지는 큰손 표가 많은 순이고 같으면 구두쇠 표가 적은 쪽이 앞이다: " + places);

        // ---- (5) nobody's amounts but the person's own are on screen, and no bot reads another's ----
        int found = 0, same = 0, shots = 0, blind = 0, deals = 0, differed = 0;
        for (int lvl = Game.NORMAL; lvl <= Game.HARD; lvl++) {
            for (int seed = 1; seed <= 40; seed++) {
                SpenderMiser a = game(seed, -1, lvl), b = game(seed, -1, lvl);
                toPick(a);
                toPick(b);
                int[] put = new int[P], give = new int[P];
                for (int s = 1; s < P; s++) {
                    put[s] = SpenderMiser.worth(a.plan[s][PUT]);
                    give[s] = SpenderMiser.worth(a.plan[s][GIVE]);
                }
                give[0] = 1;
                int top = SpenderMiser.topPutter(put), least = SpenderMiser.leastGivers(give, top), i = -1, j = -1;
                for (int s = 1; s < P && j < 0; s++) {
                    if (s == top || (least >> s & 1) != 0) continue;
                    if (i < 0) i = s;
                    else if (put[s] != put[i] || give[s] != give[i]) j = s;
                }
                if (j < 0) continue;
                found++;
                boolean swapped = pay(b, i, put[j], give[j]) && pay(b, j, put[i], give[i]); // two seats that got neither mark swap what they paid: the sums and the names stay
                if (swapped && (SpenderMiser.worth(a.plan[i][PUT]) != SpenderMiser.worth(b.plan[i][PUT]) || SpenderMiser.worth(a.plan[i][GIVE]) != SpenderMiser.worth(b.plan[i][GIVE]))) differed++;
                if (painted(a).equals(painted(b))) same++;
                shots++;
                swapped &= pay(a, 0, 0, 1) && pay(b, 0, 0, 1);
                a.open();
                b.open();
                while (a.phase != SpenderMiser.P_DEAL) { // the sums counted out, the two names, to the next round
                    if (painted(a).equals(painted(b))) same++;
                    shots++;
                    PlayCheck.turn(a);
                    PlayCheck.turn(b);
                }
                toPick(a);
                toPick(b);
                if (painted(a).equals(painted(b))) same++;
                shots++;
                for (int s = 1; s < P; s++) {
                    if (s == i || s == j) continue;
                    deals++;
                    boolean eq = true;
                    for (int k = 0; k < NOTES; k++) eq &= a.plan[s][PUT][k] == b.plan[s][PUT][k] && a.plan[s][GIVE][k] == b.plan[s][GIVE][k];
                    if (eq) blind++;
                }
            }
        }
        ok(found >= 20 && differed == found && same == shots, "(5) 남의 금액이 그리기 상태에 없다: 표를 안 받은 두 봇이 낸 돈을 몰래 맞바꾼 " + found + "판(합과 두 이름은 같다)에서 내는 화면, 세는 화면, 이름이 뜨는 화면, 다음 판 화면 "
            + shots + "장이 글자와 칠까지 같다 (" + same + "장)");
        ok(found >= 20 && blind == deals, "    봇은 남의 금액을 읽지 않는다: 그 " + found + "판의 다음 판에 나머지 봇이 정한 돈 " + deals + "번이 지폐 한 장까지 같다 (" + blind + "번)");
        int levels = 0, alike = 0;
        for (int seed = 1; seed <= 20; seed++) { // the same table with other bots at it: they pay other amounts, and nothing on the paying screen may tell
            SpenderMiser a = game(seed, -1, Game.EASY), b = game(seed, -1, Game.HARD);
            toPick(a);
            toPick(b);
            boolean other = false;
            for (int s = 1; s < P; s++) other |= SpenderMiser.worth(a.plan[s][PUT]) != SpenderMiser.worth(b.plan[s][PUT]) || SpenderMiser.worth(a.plan[s][GIVE]) != SpenderMiser.worth(b.plan[s][GIVE]);
            if (!other) continue;
            levels++;
            if (painted(a).equals(painted(b))) alike++;
        }
        ok(levels >= 15 && alike == levels, "    같은 시드의 첫 판에 쉬움 봇들이 앉은 판과 어려움 봇들이 앉은 판(낸 돈이 다르다)의 내는 화면이 " + levels + "판 모두 글자와 칠까지 같다 (" + alike + "판)");
        g = game(4, -1, Game.NORMAL);
        toPick(g);
        PlayCheck.key(g, '6', Game.RIGHT);
        String mine = painted(g);
        PlayCheck.key(g, '6', Game.RIGHT);
        ok(!mine.equals(painted(g)), "    내 금액은 내 화면에 있다: 한 장을 더 넣으면 화면이 달라진다");

        // ---- out of time ----
        g = game(5, -1, Game.EASY);
        toPick(g);
        int ticks = 0;
        while (g.phase == SpenderMiser.P_PICK) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean one = ticks == SpenderMiser.PICK_T && SpenderMiser.worth(g.plan[0][PUT]) == 0 && SpenderMiser.worth(g.plan[0][GIVE]) == 1;
        toPick(g);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '6', Game.RIGHT); // one 10 into 넣기, nothing given
        while (g.phase == SpenderMiser.P_PICK) PlayCheck.turn(g);
        boolean set = SpenderMiser.worth(g.plan[0][PUT]) == 10 && SpenderMiser.worth(g.plan[0][GIVE]) == 1;
        toPick(g);
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '6', Game.RIGHT); // one 5 given
        while (g.phase == SpenderMiser.P_PICK) PlayCheck.turn(g);
        ok(one && set && SpenderMiser.worth(g.plan[0][PUT]) == 0 && SpenderMiser.worth(g.plan[0][GIVE]) == 5, "    시간 초과: " + SpenderMiser.PICK_T
            + "틱 뒤 고른 대로 낸다. 베풀기가 비어 있으면 가장 작은 돈 한 장(1)을 베풀기에 넣는다 (베풀기에 5 를 골라 뒀으면 그대로 5)");

        // ---- the end ----
        g = game(6, Game.NORMAL, Game.NORMAL);
        int rounds = 0, last = -1;
        while (!g.over) {
            PlayCheck.turn(g);
            if (g.phase == SpenderMiser.P_SMALL && g.round != last) {
                last = g.round;
                rounds++;
            }
        }
        ok(rounds == SpenderMiser.ROUNDS && g.round().equals("9/9") && g.score() == g.spender[0], "    아홉 판을 하면 끝난다 (머리의 판 수 " + g.round() + "). 기록은 내 큰손 표 수다");

        // ---- the bots ----
        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        ok(sound, "    돈은 늘 900 이다: 위 봇 판들의 모든 판에서 여섯 자리의 남은 돈과 보인 합을 더하면 900 이고, 어느 자리도 없는 지폐를 내지 않았다");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 다섯 100판: 1등 47번, 평균 1.73등, 내 큰손 표 평균 1.57장, 내 구두쇠 표 평균 1.57장, 큰손이 없던 판 223번, 구두쇠 표 모두 2310장, 넣기 합이 50 이상인 판 472번";
}
