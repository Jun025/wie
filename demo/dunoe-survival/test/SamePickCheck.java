/*
 * 같은 것 몇 명 (G41): the rules the plan lists, checked on the game itself at the ten seats the table holds,
 * what a seat can and cannot know, what a promise does to a bot's pick, and 100 seeded rounds of bots whose
 * outcome is pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class SamePickCheck {
    static int bad;
    static final int P = SamePick.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static SamePick game(long seed, int me, int others) {
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        return game(seed, b);
    }

    static SamePick game(long seed, int[] bots) {
        SamePick g = new SamePick();
        g.start(seed, bots);
        return g;
    }

    /** On until the game stands in {@code phase} with no job running (or is over). */
    static void to(SamePick g, int phase) {
        while (!g.over && (g.busy || g.phase != phase)) PlayCheck.turn(g);
    }

    /** On to the person's pick of the next round. */
    static void toPick(SamePick g) {
        do PlayCheck.turn(g); while (!g.over && (g.busy || g.phase != SamePick.P_PICK));
        if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0); // a bot's offer is up: turned down
    }

    /** The person hands in the first picture and the middle band and leaves the band as it is: on to the next round's pick. */
    static void playRound(SamePick g) {
        g.lock(0, 2);
        to(g, SamePick.P_FIX);
        PlayCheck.key(g, '5', Game.FIRE);
        toPick(g);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(SamePick g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String two(int hundredths) {
        return hundredths / 100 + "." + hundredths % 100 / 10 + hundredths % 10;
    }

    static String series(int me, int others) {
        int first = 0, places = 0, mine = 0, all = 0, made = 0, broken = 0, ten = 0, again = 0, moved = 0, better = 0;
        int[] came = new int[SamePick.BANDS], hit = new int[SamePick.BANDS];
        for (int seed = 1; seed <= 100; seed++) {
            SamePick g = game(seed, me, others);
            boolean allTen = false;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase != SamePick.P_SHOW || g.wait != SamePick.SHOW_T) continue;
                for (int s = 0; s < P; s++) { // a round has just been opened
                    int b = SamePick.band(g.counts[g.round][g.choice[s]]);
                    came[b]++;
                    if (g.gave[s] > 0) hit[b]++;
                    allTen |= b == 4;
                    if (g.guess[s] != g.first[s]) {
                        moved++;
                        better += g.gave[s] - SamePick.points(g.counts[g.round][g.choice[s]], g.first[s]);
                    }
                }
            }
            if (g.place(0) == 1) first++;
            places += g.place(0);
            mine += g.total[0];
            for (int s = 0; s < P; s++) all += g.total[s];
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) made++;
                if (g.pact.state[p] == Pact.BROKEN) broken++;
            }
            if (allTen) ten++;
            if (g.set > 0) again++;
        }
        String bands = "";
        for (int b = 0; b < SamePick.BANDS; b++) bands += (b == 0 ? " " : ", ") + SamePick.BAND[b] + " " + came[b] + "번에 " + hit[b] + "번";
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 아홉 100판: 1등 " + first + "번, 평균 " + two(places) + "등, 내 점수 평균 " + two(mine) + "점 (자리 평균 " + two(all / P)
            + "점), 칸마다 나온 횟수와 맞힌 횟수" + bands + ", 열 명이 모두 같았던 판 " + ten + ", 약속 " + made + "건 가운데 깨진 것 " + broken + "건, 봇이 고친 칸 " + moved + "번(고쳐서 달라진 점수 합 " + better + "점), 처음부터 다시 한 판 " + again;
    }

    public static void main(String[] args) {
        // ---- (1) the bands, at their edges, for ten seats ----
        ok(SamePick.points(1, 0) == 5 && SamePick.points(2, 1) == 3 && SamePick.points(3, 1) == 3 && SamePick.points(4, 2) == 2 && SamePick.points(6, 2) == 2
            && SamePick.points(7, 3) == 1 && SamePick.points(9, 3) == 1 && SamePick.points(10, 4) == 4 && SamePick.band(3) == 1 && SamePick.band(4) == 2
            && SamePick.band(9) == 3 && SamePick.band(10) == 4,
            "(1) 칸 경계(열 자리): 혼자 5점, 2명과 3명은 3점, 4명과 6명은 2점, 7명과 9명은 1점, 10명은 4점 (3명은 둘째 칸, 4명은 셋째 칸, 9명은 넷째 칸, 10명은 다섯째 칸)");
        SamePick g = game(1, -1, Game.EASY);
        toPick(g);
        int[] picks = {0, 0, 0, 1, 1, 1, 1, 2, 2, 2}, bands = {1, 1, 2, 2, 1, 2, 3, 1, 0, 2};
        for (int s = 1; s < P; s++) {
            g.plan[s] = picks[s];
            g.guess[s] = bands[s];
        }
        g.lock(0, 1);
        to(g, SamePick.P_FIX);
        PlayCheck.key(g, '5', Game.FIRE);
        to(g, SamePick.P_SHOW);
        String gave = "";
        for (int s = 0; s < P; s++) gave += g.gave[s];
        boolean three = g.counts[0][0] == 3 && g.counts[0][1] == 4 && g.counts[0][2] == 3 && gave.equals("3302020300");
        ok(three, "(1) 판에서: 동그라미 3명, 세모 4명, 네모 3명이면 둘째 칸에 건 3명짜리는 3점, 셋째 칸에 건 4명짜리는 2점이다 (자리별 얻은 점수 " + gave + ")");
        boolean wrong = g.gave[2] == 0 && g.gave[4] == 0;
        toPick(g);
        for (int s = 1; s < P; s++) {
            g.plan[s] = 0;
            g.guess[s] = s == 1 ? 3 : 4;
        }
        g.lock(0, 4);
        to(g, SamePick.P_FIX);
        PlayCheck.key(g, '5', Game.FIRE);
        to(g, SamePick.P_SHOW);
        ok(g.counts[1][0] == 10 && g.gave[0] == 4 && g.gave[2] == 4 && g.gave[1] == 0 && g.total[0] == 7,
            "    열 명이 모두 같은 그림이면 다섯째 칸(10명)에 건 자리가 4점을 얻고, 넷째 칸(7~9명)에 건 자리는 0점이다");

        // ---- (2) a wrong band scores nothing ----
        ok(SamePick.points(3, 2) == 0 && SamePick.points(4, 1) == 0 && SamePick.points(1, 1) == 0 && SamePick.points(10, 3) == 0 && SamePick.points(7, 2) == 0
            && three && wrong, "(2) 틀리면 0점: 3명인데 셋째 칸, 4명인데 둘째 칸, 혼자인데 둘째 칸, 10명인데 넷째 칸, 7명인데 셋째 칸은 모두 0점 (판에서도 그렇다)");

        // ---- (3) the picture stays once it is handed in ----
        g = game(2, -1, Game.EASY);
        toPick(g);
        boolean moved = g.choose(1) && g.cv == 1;
        PlayCheck.key(g, '6', Game.RIGHT);
        moved &= g.cv == 2;
        PlayCheck.key(g, '5', Game.FIRE);
        to(g, SamePick.P_FIX);
        int band = g.guess[0];
        boolean refused = !g.choose(0) && g.cv == 2;
        PlayCheck.key(g, '4', Game.LEFT);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '6', Game.RIGHT);
        refused &= g.cv == 2 && g.choice[0] == 2 && g.phase == SamePick.P_FIX;
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '5', Game.FIRE);
        ok(moved && refused && g.choice[0] == 2 && g.guess[0] == (band + 1) % SamePick.BANDS && g.first[0] == band && g.phase == SamePick.P_OPEN,
            "(3) 고치기 단계에서 고른 것 변경 거부: 고르는 동안에는 4 6 으로 그림이 바뀌고, 낸 뒤에는 4 6 을 눌러도 그림(네모)이 그대로다. 칸은 2 8 로 한 번 고쳐진다");

        // ---- (4) all level: again ----
        g = game(7, Game.EASY, Game.EASY);
        String heads = "";
        boolean again = true;
        for (int set = 0; set < SamePick.SETS; set++) {
            while (!g.over && !(g.set == set && g.round == SamePick.ROUNDS - 1 && g.phase == SamePick.P_SHOW)) PlayCheck.turn(g);
            for (int s = 0; s < P; s++) g.total[s] = 6;
            heads += " " + g.round();
            while (!g.over && g.phase == SamePick.P_SHOW) PlayCheck.turn(g);
            if (set < SamePick.SETS - 1) {
                again &= !g.over && g.set == set + 1 && g.round == 0;
                for (int s = 0; s < P; s++) again &= g.total[s] == 0 && g.table.said(s).equals("0점");
                heads += " " + g.round();
            }
        }
        String places = "";
        for (int s = 0; s < P; s++) places += g.place(s);
        again &= g.over && g.set == SamePick.SETS - 1 && places.equals("1111111111");
        SamePick h = game(7, Game.EASY, Game.EASY);
        while (!h.over) PlayCheck.turn(h);
        boolean differ = false;
        for (int s = 1; s < P; s++) differ |= h.total[s] != h.total[0];
        ok(again && differ && h.set == 0 && h.round().equals("4/4"), "(4) 모두 같으면 다시: 네 판 뒤 열 명의 점수가 같으면 0점에서 다시 하고, 세 번을 하고도 같으면 비긴다 (머리의 판 수:" + heads
            + "). 점수가 갈리면 네 판으로 끝난다 (" + h.round() + ")");

        // ---- what a seat cannot know: another seat's picture ----
        int tried = 0, same = 0, opened = 0;
        for (int seed = 1; seed <= 40; seed++) {
            int[] bots = new int[P];
            for (int s = 0; s < P; s++) bots[s] = s == 0 ? -1 : s % 2 == 0 ? Game.HARD : Game.NORMAL;
            SamePick a = game(seed, bots), b = game(seed, bots);
            toPick(a);
            toPick(b);
            playRound(a); // on to the second round, so that the bots have a round to look back on
            playRound(b);
            boolean[] bound = new boolean[P];
            for (int p = 0; p < a.pact.np; p++)
                if (a.pact.state[p] == Pact.LIVE || a.pact.state[p] == Pact.ASKED || a.pact.state[p] == Pact.WAITING) bound[a.pact.from[p]] = bound[a.pact.to[p]] = true;
            int i = -1, j = -1;
            for (int s = 1; s < P; s++) {
                if (bound[s]) continue;
                if (i < 0) i = s;
                else if (j < 0 && a.plan[s] != a.plan[i]) j = s;
            }
            if (j < 0) continue;
            tried++;
            b.plan[i] = a.plan[j]; // the two swap pictures: the counts stay, who picked what does not
            b.plan[j] = a.plan[i];
            boolean eq = painted(a).equals(painted(b));
            a.lock(0, 2);
            b.lock(0, 2);
            to(a, SamePick.P_FIX);
            to(b, SamePick.P_FIX);
            eq &= painted(a).equals(painted(b));
            for (int s = 1; s < P; s++) eq &= a.guess[s] == b.guess[s]; // second thoughts: from the markers alone
            PlayCheck.key(a, '5', Game.FIRE);
            PlayCheck.key(b, '5', Game.FIRE);
            while (a.phase == SamePick.P_OPEN && a.table.opened() < Math.min(i, j)) { // the seats before the two are opened
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                if (a.table.opened() <= Math.min(i, j)) eq &= painted(a).equals(painted(b));
            }
            to(a, SamePick.P_SHOW);
            to(b, SamePick.P_SHOW);
            if (!painted(a).equals(painted(b)) && a.choice[i] != b.choice[i]) opened++;
            for (int k = 0; k < SamePick.ITEMS; k++) eq &= a.counts[a.round][k] == b.counts[b.round][k];
            toPick(a);
            toPick(b);
            for (int s = 1; s < P; s++) eq &= a.plan[s] == b.plan[s] && a.guess[s] == b.guess[s];
            if (eq) same++;
        }
        ok(tried >= 20 && same == tried && opened == tried, "    남이 고른 그림은 숨은 값이다: 약속이 없는 두 봇이 그림을 몰래 맞바꾼 " + tried + "판(그림별 사람 수는 같다)에서 고르는 화면, 칸 분포 화면, 그 둘이 열리기 전까지의 화면이"
            + " 글자와 칠까지 같고, 보통과 어려움 봇이 고친 칸과 다음 판에 정한 그림과 칸이 모두 같다 (" + same + "판). 그림이 열리면 화면이 달라진다 (" + opened + "판)");

        // ---- what a promise does ----
        boolean kept = false, broke = false, found = false;
        int trustKept = 0, trustBroken = 0;
        for (int seed = 1; seed <= 40 && !found; seed++) {
            g = game(seed, -1, Game.NORMAL);
            toPick(g);
            boolean[] bound = new boolean[P];
            for (int p = 0; p < g.pact.np; p++) bound[g.pact.from[p]] = bound[g.pact.to[p]] = true;
            int x = -1, y = -1;
            for (int s = 1; s < P; s++) {
                if (bound[s]) continue;
                if (x < 0) x = s;
                else if (y < 0) y = s;
            }
            if (y < 0) continue;
            found = true;
            g.pact.temper[x] = Pact.LOYAL;
            g.pact.temper[y] = Pact.FICKLE;
            kept = g.pact.ask(0, x, Pact.offer(Pact.TOGETHER, 1, 1)) == Pact.YES && g.plan[x] == 1;
            g.pact.trust[y][0] = 1; // so that the fickle one takes the offer whatever it drew
            boolean yes = g.pact.ask(0, y, Pact.offer(Pact.TOGETHER, 1, 1)) == Pact.YES;
            int p = g.pact.last;
            g.pact.roll[p] = 99; // the number drawn for the promise: this high, a fickle seat keeps it
            boolean keeps = g.pact.keeps(p, y);
            g.plan[y] = g.decide(y);
            kept &= yes && keeps && g.plan[y] == 1;
            g.pact.roll[p] = 0; // and this low, it goes back on it
            broke = !g.pact.keeps(p, y);
            g.plan[y] = g.decide(y);
            broke &= g.plan[y] != 1;
            g.choose(1);
            g.lock(1, 2); // the person keeps both
            to(g, SamePick.P_SHOW);
            trustKept = g.pact.trust[0][x];
            trustBroken = g.pact.trust[0][y];
            broke &= g.choice[x] == 1 && g.choice[y] != 1 && g.pact.state[p] == Pact.BROKEN && g.pact.broke[y] == 1 && g.pact.kept[x] == 1;
        }
        ok(found && kept && broke && trustKept == 1 && trustBroken == -2, "    약속의 뜻: 같이 고르기로 한 봇이 지키기로 하면 약속한 그림(세모)을 고르고, 깨기로 하면(변덕형, 뽑힌 수 0) 다른 그림을 고른다."
            + " 그림이 열리면 지킨 봇을 보는 내 믿음은 +1, 깬 봇을 보는 내 믿음은 -2");
        g = game(3, -1, Game.NORMAL);
        toPick(g);
        g.pact.temper[3] = Pact.LOYAL;
        boolean told = g.pact.ask(0, 3, Pact.offer(Pact.TELL, 0, 0)) == Pact.YES && g.toldBy == 3 && g.toldWhat == g.plan[3];
        boolean lie = true;
        for (int r = 0; r < 100; r++) lie &= g.tell(3, 0, false, r) != g.plan[3] && g.tell(3, 0, true, r) == g.plan[3];
        int promised = (g.plan[3] + 1) % SamePick.ITEMS;
        g.pact.trust[3][0] = 0;
        boolean took = g.pact.ask(0, 3, Pact.offer(Pact.TOGETHER, promised, promised)) == Pact.YES && g.plan[3] == promised;
        g.lock((promised + 1) % SamePick.ITEMS, 2); // the person goes back on it
        to(g, SamePick.P_SHOW);
        boolean grudge = took && g.pact.trust[3][0] == -2 && g.pact.grudge[3][0] && g.pact.broke[3] == 0;
        toPick(g);
        ok(told && lie && grudge && g.pact.ask(0, 3, Pact.offer(Pact.TOGETHER, 0, 0)) == Pact.NO,
            "    물으면 의리형은 고른 그림을 그대로 말하고, 거짓말은 늘 다른 그림이다. 내가 약속을 깨면 의리형의 믿음은 -2 가 되고 그 뒤로 내 제안을 받지 않는다");

        // ---- out of time ----
        g = game(5, -1, Game.EASY);
        do PlayCheck.turn(g); while (g.busy || g.phase != SamePick.P_PICK);
        int ticks = 0;
        while (g.phase == SamePick.P_PICK) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean pickT = ticks == SamePick.PICK_T && g.choice[0] == 0 && g.first[0] == 2;
        to(g, SamePick.P_FIX);
        ticks = 0;
        while (g.phase == SamePick.P_FIX) {
            PlayCheck.turn(g);
            ticks++;
        }
        ok(pickT && ticks == SamePick.FIX_T && g.guess[0] == 2 && g.phase == SamePick.P_OPEN, "    시간 초과: 고르기는 " + SamePick.PICK_T + "틱 뒤 가리키던 그림(동그라미)과 칸(4~6명)으로 내고, 고치기는 "
            + SamePick.FIX_T + "틱 뒤 처음 건 칸 그대로 연다");

        // ---- the bots ----
        int[] seats = new int[P];
        for (int s = 0; s < P; s++) seats[s] = s == 0 ? -1 : s == 1 ? Game.HARD : Game.EASY;
        boolean back = false, stays = false;
        for (int seed = 1; seed <= 40 && !back; seed++) {
            g = game(seed, seats);
            h = game(seed, seats);
            toPick(g);
            toPick(h);
            boolean free = true;
            for (int p = 0; p < g.pact.np; p++) free &= g.pact.from[p] != 1 && g.pact.to[p] != 1;
            if (!free) continue; // a hard bot with no promise: it knows of nobody who is with it
            for (int s = 1; s < P; s++) g.guess[s] = s >= 2 && s <= 4 ? 1 : 2; // three say 2 ~ 3, six (the person among them) say 4 ~ 6
            g.lock(0, 2);
            to(g, SamePick.P_FIX);
            back = g.first[1] == 2 && g.guess[1] == 1;
            for (int s = 1; s < P; s++) h.guess[s] = 2;
            h.lock(0, 2);
            to(h, SamePick.P_FIX);
            stays = h.first[1] == 2 && h.guess[1] == 2;
        }
        ok(back && stays, "    어려움 봇의 거꾸로 짐작: 다른 아홉 가운데 셋이 2~3명 칸에, 여섯이 4~6명 칸에 걸면 4~6명에 걸었던 칸을 2~3명으로 고친다 (여섯이 한 그림이면 남은 넷에서 내 무리는 많아야 셋이다)."
            + " 아홉이 모두 4~6명에 걸면 그대로 둔다");
        ok(SamePick.VALUE[0] == 116 && SamePick.VALUE[1] == 143 && SamePick.VALUE[2] == 153 && SamePick.VALUE[9] == 400,
            "    어려움 봇의 셈: 아는 짝이 없으면 가장 나은 칸의 기대 점수가 " + two(SamePick.VALUE[0]) + "점, 하나면 " + two(SamePick.VALUE[1]) + "점, 둘이면 " + two(SamePick.VALUE[2])
                + "점, 아홉이면(모두 같은 그림) " + two(SamePick.VALUE[9]) + "점");
        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 아홉 100판: 1등 52번, 평균 2.00등, 내 점수 평균 4.84점 (자리 평균 2.14점), 칸마다 나온 횟수와 맞힌 횟수 혼자 124번에 23번, 2~3명 1257번에 255번, 4~6명 2299번에 606번, 7~9명 320번에 55번, 10명 0번에 0번, 열 명이 모두 같았던 판 0, 약속 1178건 가운데 깨진 것 298건, 봇이 고친 칸 111번(고쳐서 달라진 점수 합 6점), 처음부터 다시 한 판 0";
}
