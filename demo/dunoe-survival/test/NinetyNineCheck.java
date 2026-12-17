/*
 * 아흔아홉 점 (G24): the rules the plan lists, checked on the game itself, what the other side's numbers do not
 * reach (the screen before the end, a bot's move), and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class NinetyNineCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code other}: a bot's level, or -1 for a seat the check plays by hand. {@code lead}: who leads the first round when both are played by hand (-1 = as dealt). */
    static NinetyNine game(long seed, int me, int other, int lead) {
        NinetyNine g = new NinetyNine();
        g.start(seed, new int[] {me, other});
        if (lead >= 0) g.lead = lead;
        return g;
    }

    /** On until a seat played by hand has to move, or the game is over. */
    static void toMove(NinetyNine g) {
        while (!g.over && (g.busy || g.phase != NinetyNine.P_LEAD && g.phase != NinetyNine.P_REPLY)) PlayCheck.turn(g);
    }

    /** One round by hand: what the leader spends, then the other, then on to the next move. */
    static void round(NinetyNine g, int leaders, int others) {
        int l = g.lead;
        g.submit(l, leaders);
        g.submit(1 - l, others);
        toMove(g);
    }

    /** The person's keys, as the hub hands them over: a digit comes with its direction, # and * bare. */
    static void type(NinetyNine g, String keys) {
        for (int i = 0; i < keys.length(); i++) {
            char c = keys.charAt(i);
            PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
        }
    }

    static String painted(NinetyNine g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String series(int a, int b) {
        int win = 0, lose = 0, extra = 0, five = 0, left = 0;
        for (int seed = 1; seed <= 100; seed++) {
            NinetyNine g = game(seed, a, b, -1);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(1) == 2) win++;
            else if (g.place(0) == 2) lose++;
            if (g.extra) extra++;
            if (g.wins[0] == NinetyNine.WINS || g.wins[1] == NinetyNine.WINS) five++;
            left += g.pts[0];
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 다섯 판을 먼저 이겨 끝난 판 " + five + ", 세 판을 더 한 판 " + extra
            + ", 내게 남은 점수 평균 " + left / 100 + "." + left % 100 / 10 + left % 10 + "점";
    }

    public static void main(String[] args) {
        // ---- (1) one digit is dark, two are light ---- (2) the lamps
        ok(!NinetyNine.light(0) && !NinetyNine.light(9) && NinetyNine.light(10) && NinetyNine.light(99), "(1) 쓴 점수 9 는 검정(한 자리), 10 은 흰색(두 자리)이다. 0 도 검정이다");
        String lamps = "";
        int[] at = {99, 80, 79, 60, 59, 40, 39, 20, 19, 0};
        for (int i = 0; i < at.length; i++) lamps += " " + at[i] + ":" + NinetyNine.lamps(at[i]);
        ok(lamps.equals(" 99:5 80:5 79:4 60:4 59:3 40:3 39:2 20:2 19:1 0:1"), "(2) 등의 경계: 남은 점수와 켜진 등" + lamps + " (80 은 다섯, 79 는 넷)");
        NinetyNine g = game(1, -1, -1, 0);
        g.submit(0, 19);
        boolean seen = g.pts[0] == 80 && NinetyNine.lamps(g.pts[0]) == 5 && NinetyNine.light(g.spend[0]);
        g.submit(1, 20);
        toMove(g);
        ok(seen && g.pts[1] == 79 && g.histL[1][0] == 4 && g.histL[0][0] == 5 && g.wins[1] == 1 && g.lead == 1,
            "    판에서: 19 를 쓰면 80 이 남아 등이 다섯, 20 을 쓰면 79 가 남아 등이 넷이다. 더 쓴 쪽이 이기고 다음에 먼저 정한다. 쓴 점수는 진 쪽도 사라진다");
        round(g, 4, 4);
        ok(g.wins[0] == 0 && g.wins[1] == 1 && g.lead == 1 && g.histWin[1] == -1 && g.pts[0] == 76 && g.pts[1] == 75, "    같은 점수(4 대 4)면 아무도 못 이기고 순서가 그대로다");

        // ---- (3) five rounds won: over at once ----
        g = game(2, -1, -1, 0);
        for (int r = 0; r < 4; r++) round(g, 1, 0);
        boolean four = !g.over && g.wins[0] == 4 && g.turn == 4;
        round(g, 1, 0);
        ok(four && g.over && g.wins[0] == 5 && g.turn == 5 && g.round().equals("5/9") && g.place(0) == 1 && g.place(1) == 2,
            "(3) 다섯 판을 먼저 이기면 바로 끝난다: 5 대 0 에서 남은 네 판을 하지 않는다 (네 판째까지는 이어 간다. 머리의 판 수 " + g.round() + ")");

        // ---- (4) level after nine: 33 points each for three rounds more ----
        g = game(3, -1, -1, 0);
        for (int r = 0; r < NinetyNine.ROUNDS; r++) round(g, 2, 2);
        boolean level = !g.over && g.extra && g.pts[0] == 33 && g.pts[1] == 33 && g.turn == 9 && g.round().equals("더 1/3");
        round(g, 5, 4);
        boolean one = !g.over && g.more[0] == 1;
        round(g, 5, 4);
        ok(level && one && g.over && g.more[0] == 2 && g.turn == 11 && g.place(0) == 1 && g.place(1) == 2,
            "(4) 아홉 판 뒤 이긴 판 수가 같으면 남은 점수(81점씩)를 버리고 33점씩 받아 세 판을 더 한다 (두 판을 먼저 이기면 셋째 판은 하지 않는다)");
        g = game(3, -1, -1, 0);
        for (int r = 0; r < NinetyNine.ALL; r++) round(g, 1, 1);
        ok(g.over && g.turn == 12 && g.place(0) == 1 && g.place(1) == 1 && g.round().equals("더 3/3"), "    세 판을 더 하고도 같으면 비긴다 (머리의 판 수 " + g.round() + ")");
        g = game(3, -1, -1, 0);
        round(g, 1, 0);
        for (int r = 1; r < NinetyNine.ROUNDS; r++) round(g, 0, 0);
        ok(g.over && !g.extra && g.wins[0] == 1 && g.turn == 9 && g.place(0) == 1, "    아홉 판 뒤 이긴 판이 많은 쪽이 이긴다 (1 대 0, 나머지는 같은 점수)");

        // ---- (5) more than is left is refused ----
        g = game(4, -1, -1, 0);
        type(g, "50#");
        boolean spent = g.spend[0] == 50 && g.pts[0] == 49;
        g.submit(1, 60);
        toMove(g); // seat 1 won and leads
        g.submit(1, 0);
        type(g, "50#");
        boolean refused = g.spend[0] < 0 && g.why == 1 && g.pts[0] == 49 && g.phase == NinetyNine.P_REPLY;
        type(g, "**49");
        boolean typed = g.entry == 49 && g.why == 0;
        type(g, "7"); // a third digit is not taken
        typed &= g.entry == 49;
        PlayCheck.key(g, 0, Game.SOFT);
        ok(spent && refused && typed && g.spend[0] == 49 && g.pts[0] == 0 && !g.submit(1, 40), "(5) 남은 점수보다 많이는 못 쓴다: 49점이 남았을 때 50 은 거절되고(판 그대로) 지우고 넣은 49 는 받는다. 숫자는 두 자리까지다");

        // ---- out of time ----
        g = game(5, -1, -1, 0);
        int t = 0;
        while (g.phase == NinetyNine.P_LEAD) {
            PlayCheck.turn(g);
            t++;
        }
        ok(t == NinetyNine.MOVE_T && g.spend[0] == 0 && g.pts[0] == 99, "    시간 초과: " + NinetyNine.MOVE_T + "틱 뒤 0 점을 쓴다");

        // ---- the other side's numbers are not on the screen before the end ----
        NinetyNine x = game(6, -1, -1, 1), y = game(6, -1, -1, 1);
        // The same colours, lamps and winners, other numbers on the other side: 3 12 0 against 5 13 1.
        int[] mine = {10, 11, 5}, theirsX = {3, 12, 0}, theirsY = {5, 13, 1};
        int same = 0, looked = 0;
        for (int r = 0; r < 3; r++) {
            int l = x.lead;
            for (int step = 0; step < 2; step++) {
                int s = step == 0 ? l : 1 - l;
                x.submit(s, s == 0 ? mine[r] : theirsX[r]);
                y.submit(s, s == 0 ? mine[r] : theirsY[r]);
                looked++;
                if (painted(x).equals(painted(y))) same++;
            }
            while (x.phase != NinetyNine.P_SHOW) {
                PlayCheck.turn(x);
                PlayCheck.turn(y);
            }
            looked++;
            if (painted(x).equals(painted(y))) same++;
            toMove(x);
            toMove(y);
            looked++;
            if (painted(x).equals(painted(y))) same++;
        }
        boolean hid = same == looked && x.wins[0] == 2 && y.wins[0] == 2 && x.wins[1] == 1 && y.wins[1] == 1 && x.pts[1] != y.pts[1] && NinetyNine.lamps(x.pts[1]) == NinetyNine.lamps(y.pts[1]);
        while (!x.over) round(x, 0, 0);
        while (!y.over) round(y, 0, 0);
        ok(hid && !painted(x).equals(painted(y)), "    판이 끝나기 전에는 상대가 쓴 점수가 화면에 없다: 상대가 3 12 0 을 쓴 판과 5 13 1 을 쓴 판(색과 등과 승패가 같다)의 화면이 " + looked
            + "번 가운데 " + same + "번 글자와 칠까지 같고, 판이 끝나면 숫자가 열려 달라진다");

        // ---- what a bot reads of the other side: colours, lamps and winners, never a number ----
        int rounds = 0, other = 0, moved = 0;
        for (int lvl = Game.NORMAL; lvl <= Game.HARD; lvl++) {
            for (int seed = 1; seed <= 60; seed++) {
                NinetyNine a = game(seed, -1, lvl, -1), b = game(seed, -1, lvl, -1);
                Random pick = new Random(seed * 31 + lvl);
                toMove(a);
                toMove(b);
                while (!a.over && !b.over) {
                    // a: what the person spends. b: another number of that colour, with the same lamps after it, that wins or loses as a's does.
                    int va = pick.nextInt(Math.min(a.pts[0], 30) + 1), lampA = NinetyNine.lamps(a.pts[0] - va);
                    a.submit(0, va);
                    while (a.busy) PlayCheck.turn(a); // the bot's answer, if the person led
                    int botSpent = a.spend[1], vb = -1;
                    toMove(a);
                    for (int v = 0; v <= b.pts[0]; v++) {
                        if (NinetyNine.light(v) != NinetyNine.light(va) || NinetyNine.lamps(b.pts[0] - v) != lampA
                            || Integer.signum(v - botSpent) != Integer.signum(va - botSpent)) continue;
                        if (vb < 0 || vb == va) vb = v;
                    }
                    if (vb < 0) break; // the person in b has no such number: this seed ends here
                    b.submit(0, vb);
                    while (b.busy) PlayCheck.turn(b);
                    boolean answered = b.spend[1] == botSpent;
                    toMove(b);
                    rounds++;
                    if (vb != va) other++;
                    if (answered && b.spend[1] == a.spend[1] && b.lead == a.lead && b.wins[1] == a.wins[1] && b.more[1] == a.more[1] && b.over == a.over && b.extra == a.extra && b.pts[1] == a.pts[1]) moved++;
                    if (a.extra || b.extra) break; // the three rounds more start level again: the seed ends here
                }
            }
        }
        ok(rounds > 300 && other > 150 && moved == rounds, "    봇은 상대가 쓴 점수를 읽지 않는다: 내 점수를 색과 등과 승패가 같은 다른 수로 바꾼 " + other + "번을 포함해 " + rounds
            + "번의 판에서 보통과 어려움 봇이 쓴 점수가 모두 같다 (" + moved + "번)");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 100승 0패 0무, 다섯 판을 먼저 이겨 끝난 판 99, 세 판을 더 한 판 1, 내게 남은 점수 평균 4.19점";
}
