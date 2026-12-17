/*
 * 아홉 타일 (G23): the rules the plan lists, checked on the game itself, what the other side's numbers do not
 * reach (the screen before the end, a bot's move), and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class NineTilesCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code other}: a bot's level, or -1 for a seat the check plays by hand. {@code lead}: who leads the first round when both are played by hand (-1 = as dealt). */
    static NineTiles game(long seed, int me, int other, int lead) {
        NineTiles g = new NineTiles();
        g.start(seed, new int[] {me, other});
        if (lead >= 0) g.lead = lead;
        return g;
    }

    /** On until a seat played by hand has to move, or the game is over. */
    static void toMove(NineTiles g) {
        while (!g.over && (g.busy || g.phase != NineTiles.P_LEAD && g.phase != NineTiles.P_REPLY)) PlayCheck.turn(g);
    }

    /** One round by hand: the leader's tile, then the other's, then on to the next move. */
    static void round(NineTiles g, int leaders, int others) {
        int l = g.lead;
        g.play(l, leaders);
        g.play(1 - l, others);
        toMove(g);
    }

    static String painted(NineTiles g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String series(int a, int b) {
        int win = 0, lose = 0, sets = 0, early = 0, points = 0;
        for (int seed = 1; seed <= 100; seed++) {
            NineTiles g = game(seed, a, b, -1);
            while (!g.over) PlayCheck.turn(g);
            if (g.score[0] > g.score[1]) win++;
            else if (g.score[0] < g.score[1]) lose++;
            sets += g.set;
            points += g.score[0];
            if (g.turn < NineTiles.N) early++;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 내 점수 평균 " + points / 100 + "." + points % 100 / 10 + points % 10
            + "점, 한 판에 평균 " + sets / 100 + "." + sets % 100 / 10 + sets % 10 + "세트, 아홉 번을 다 하기 전에 끝난 판 " + early;
    }

    public static void main(String[] args) {
        // ---- (1) the tiles ----
        int dark = 0, light = 0;
        String darks = "", lights = "";
        for (int v = 0; v < NineTiles.N; v++) {
            if (NineTiles.dark(v)) {
                dark++;
                darks += " " + v;
            } else {
                light++;
                lights += " " + v;
            }
        }
        ok(dark == 5 && light == 4 && darks.equals(" 0 2 4 6 8") && lights.equals(" 1 3 5 7"), "(1) 타일은 0 ~ 8 아홉 장이고 짝수 다섯 장이 검정(" + darks.trim() + "), 홀수 넉 장이 흰색(" + lights.trim() + ")이다");

        // ---- (2) the same number ---- (3) a tile is used once
        NineTiles g = game(1, -1, -1, 0);
        round(g, 5, 5);
        ok(g.turn == 1 && g.score[0] == 0 && g.score[1] == 0 && g.lead == 0 && g.histWin[0] == -1, "(2) 같은 수(5 대 5)는 점수가 없고 먼저 내던 쪽이 그대로 먼저 낸다");
        boolean again = g.play(0, 5), stays = g.out[0] < 0 && g.phase == NineTiles.P_LEAD;
        boolean fresh = g.play(0, 6), wrongSeat = g.play(0, 7), reply = g.play(1, 5), ok1 = g.play(1, 8);
        ok(!again && stays && fresh && !wrongSeat && !reply && ok1, "(3) 쓴 타일은 다시 못 낸다: 5 를 또 내면 거절되고 판이 그대로다 (안 쓴 6 은 나간다. 상대도 쓴 5 는 거절, 8 은 나간다)");
        toMove(g);
        ok(g.score[1] == 1 && g.lead == 1 && g.histWin[1] == 1, "    큰 수(6 대 8)를 낸 쪽이 1점을 얻고 다음에 먼저 낸다");

        // ---- the end: as soon as it cannot be turned, level after nine a new set, three at most ----
        g = game(2, -1, -1, 0);
        for (int r = 0; r < 5; r++) round(g, r + 1, r);
        ok(g.over && g.turn == 5 && g.score[0] == 5 && g.round().equals("5/9") && g.place(0) == 1 && g.place(1) == 2,
            "    뒤집을 수 없으면 바로 끝난다: 5 대 0 이 되면 남은 네 번을 하지 않는다 (머리의 판 수 " + g.round() + ")");
        g = game(2, -1, -1, 0);
        for (int r = 0; r < 4; r++) round(g, r + 1, r);
        ok(!g.over && g.turn == 4 && g.score[0] == 4, "    4 대 0 에 다섯 번이 남으면 아직 뒤집을 수 있어 이어 간다");
        g = game(3, -1, -1, 0);
        int sets = 0;
        String heads = "";
        while (!g.over) {
            if (g.turn == 0) {
                sets++;
                heads += " " + g.round();
            }
            int v = g.first(0);
            round(g, v, v);
        }
        ok(sets == 3 && g.set == 3 && g.place(0) == 1 && g.place(1) == 1 && heads.equals(" 1/9 2판 1/9 3판 1/9") && g.round().equals("3판 9/9"),
            "    아홉 번 뒤 점수가 같으면 새 판을 하고, 세 판을 하고도 같으면 비긴다 (판 첫머리:" + heads + ", 끝 " + g.round() + ")");

        // ---- out of time ----
        g = game(4, -1, -1, 0);
        g.play(0, 0);
        g.play(1, 1);
        toMove(g); // seat 1 won and leads; the person answers
        g.play(1, 3);
        int t = 0;
        while (g.phase == NineTiles.P_REPLY) {
            PlayCheck.turn(g);
            t++;
        }
        ok(t == NineTiles.MOVE_T && g.out[0] == 1, "    시간 초과: " + NineTiles.MOVE_T + "틱 뒤 가장 작은 타일(남은 것 가운데 1)이 나간다");

        // ---- (4) the other side's numbers are not on the screen before the end ----
        NineTiles x = game(5, -1, -1, 1), y = game(5, -1, -1, 1);
        // The same colours and the same winners, other numbers on the other side: 6 3 4 against 8 1 0.
        int[] mine = {2, 5, 7}, theirsX = {6, 3, 4}, theirsY = {8, 1, 0};
        int same = 0, looked = 0;
        for (int r = 0; r < 3; r++) {
            int l = x.lead;
            for (int step = 0; step < 2; step++) { // the leader's tile, then the answer: looked at after each
                int s = step == 0 ? l : 1 - l;
                x.play(s, s == 0 ? mine[r] : theirsX[r]);
                y.play(s, s == 0 ? mine[r] : theirsY[r]);
                looked++;
                if (painted(x).equals(painted(y))) same++;
            }
            while (x.phase != NineTiles.P_SHOW) {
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
        boolean hid = same == looked && x.score[0] == y.score[0] && x.score[0] == 2 && x.lead == y.lead;
        while (!x.over) round(x, x.first(x.lead), x.first(1 - x.lead));
        while (!y.over) round(y, y.first(y.lead), y.first(1 - y.lead));
        boolean opened = !painted(x).equals(painted(y)) && painted(x).indexOf("6@") >= 0 && painted(y).indexOf("8@") >= 0;
        ok(hid && opened, "(4) 판이 끝나기 전에는 상대 숫자가 화면에 없다: 상대가 6 3 4 를 낸 판과 8 1 0 을 낸 판(색과 승패가 같다)의 화면이 " + looked
            + "번 가운데 " + same + "번 글자와 칠까지 같고, 판이 끝나면 숫자가 열려 달라진다");

        // ---- what a bot reads of the other side: colours and winners, never a number ----
        int rounds = 0, other = 0, moved = 0;
        for (int lvl = Game.NORMAL; lvl <= Game.HARD; lvl++) {
            for (int seed = 1; seed <= 40; seed++) {
                NineTiles a = game(seed, -1, lvl, -1), b = game(seed, -1, lvl, -1);
                Random pick = new Random(seed * 31 + lvl);
                toMove(a);
                toMove(b);
                while (!a.over && !b.over && a.set == 1 && b.set == 1) {
                    // a: any tile the person has left. b: another of that colour that wins or loses as a's does, if there is one.
                    int k = pick.nextInt(NineTiles.N - a.turn), va = 0;
                    for (; a.used[0][va] || k-- > 0; va++) {}
                    a.play(0, va);
                    while (a.busy) PlayCheck.turn(a); // the bot's answer, if the person led
                    int botTile = a.out[1], vb = -1;
                    toMove(a); // on to the person's next move: the bot's next lead is out by then
                    for (int v = 0; v < NineTiles.N; v++) {
                        if (b.used[0][v] || (v & 1) != (va & 1) || Integer.signum(v - botTile) != Integer.signum(va - botTile)) continue;
                        if (vb < 0 || vb == va) vb = v;
                    }
                    if (vb < 0) break; // the person in b has no such tile left: this seed ends here
                    b.play(0, vb);
                    while (b.busy) PlayCheck.turn(b);
                    boolean answered = b.out[1] == botTile;
                    toMove(b);
                    rounds++;
                    if (vb != va) other++;
                    if (answered && b.out[1] == a.out[1] && b.lead == a.lead && b.score[1] == a.score[1] && b.over == a.over && b.set == a.set) moved++;
                }
            }
        }
        ok(rounds > 300 && other > 100 && moved == rounds, "    봇은 상대 숫자를 읽지 않는다: 내 타일을 색과 승패가 같은 다른 숫자로 바꾼 " + other + "번을 포함해 " + rounds
            + "번의 라운드에서 보통과 어려움 봇이 낸 타일이 모두 같다 (" + moved + "번)");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 63승 35패 2무, 내 점수 평균 3.98점, 한 판에 평균 1.32세트, 아홉 번을 다 하기 전에 끝난 판 47";
}
