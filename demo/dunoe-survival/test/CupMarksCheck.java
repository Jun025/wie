/*
 * 컵 속 무늬 (G22): the rules the plan lists, checked on the game itself, what the rival can and cannot know,
 * and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class CupMarksCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code rival}: a bot's level, or -1 for a seat the check plays by hand. {@code lead}: who bets first in the first round. */
    static CupMarks game(long seed, int me, int rival, int lead) {
        CupMarks g = new CupMarks();
        g.start(seed, new int[] {me, rival});
        if (lead >= 0) g.lead = lead;
        return g;
    }

    /** On until someone the check plays by hand has to bet, or the round is over. */
    static void toBet(CupMarks g) {
        while (!g.over && (g.busy || g.phase != CupMarks.P_LEAD && g.phase != CupMarks.P_FOLLOW)) PlayCheck.turn(g);
    }

    static void toRest(CupMarks g) {
        while (!g.over && g.phase != CupMarks.P_REST) PlayCheck.turn(g);
    }

    static String painted(CupMarks g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String series(int me, int rival) {
        int win = 0, draw = 0, chips = 0, broke = 0, more = 0, lies = 0, told = 0;
        for (int seed = 1; seed <= 100; seed++) {
            CupMarks g = game(seed, me, rival, -1);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1 && g.place(1) == 2) win++;
            if (g.place(0) == 1 && g.place(1) == 1) draw++;
            chips += g.chips[0];
            if (g.chips[0] == 0 || g.chips[1] == 0) broke++;
            if (g.round > CupMarks.CUPS) more++;
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.told[p] < 0) continue;
                told++;
                if (g.pact.state[p] == Pact.BROKEN) lies++;
            }
        }
        return Hub.LEVELS[me] + " 대 " + Hub.LEVELS[rival] + " 100판: " + win + "승 " + draw + "무 " + (100 - win - draw) + "패, 칩 평균 " + chips / 100 + "." + chips % 100 / 10 + chips % 10
            + "개, 칩이 바닥난 판 " + broke + ", 한 판 더 간 판 " + more + ", 들은 말 " + told + "번 가운데 들킨 거짓말 " + lies + "번";
    }

    public static void main(String[] args) {
        // ---- (1) the lead's bet ----
        ok(CupMarks.cap(4, 5) == 2 && CupMarks.cap(4, 4) == 2 && CupMarks.cap(9, 1) == 0 && CupMarks.cap(1, 9) == 1, "(1) 먼저 거는 쪽의 상한은 상대 칩의 절반 내림이다 (상대 5개면 2개, 상대 1개면 0개) 그리고 가진 칩을 넘지 않는다");
        CupMarks g = game(1, -1, -1, 0);
        toBet(g);
        g.chips[1] = 5;
        g.lead(1, 9);
        ok(g.phase == CupMarks.P_FOLLOW && g.on[0] == 1 && g.bet[0] == 2, "(1) 판에서: 상대가 5개일 때 9개를 걸려 해도 2개가 걸린다");

        // ---- (2) the follower's bet ----
        ok(CupMarks.twice(2, 9) == 4 && CupMarks.twice(2, 3) == 3 && CupMarks.twice(0, 5) == 0, "(2) 나중에 거는 쪽은 먼저 건 수의 2배, 모자라면 가진 것 전부, 먼저가 0 이면 0 이다");
        g.chips[1] = 3;
        g.mark[g.cup()] = 1;
        g.follow(2);
        boolean all = g.bet[1] == 3 && g.on[1] == 2 && g.phase == CupMarks.P_LIFT;

        // ---- (3) the cup is lifted ---- (4) no chips, at once
        ok(CupMarks.settle(4, 2, true) == 8 && CupMarks.settle(4, 2, false) == 2 && CupMarks.settle(4, 0, true) == 4, "(3) 맞히면 건 칩의 3배를 받고(4개에서 2개를 걸어 맞히면 8개) 틀리면 건 칩을 잃는다");
        toRest(g);
        boolean paid = g.chips[0] == 8 && g.chips[1] == 0 && g.right[0] && !g.right[1] && g.lifted[0];
        while (!g.over && g.phase == CupMarks.P_REST) PlayCheck.turn(g);
        ok(all && paid && g.over && g.round == 1 && g.place(0) == 1 && g.place(1) == 2, "(2)(3)(4) 판에서: 3개뿐인 쪽은 4개 대신 3개를 다 걸고, 틀려서 0개가 되자 첫 판에서 바로 진다 (맞힌 쪽은 4 + 4 = 8개)");
        String first = g.round(); // the header of a game that ended with its first cup

        // ---- the lead changes, level after eight goes on, three times at the most ----
        g = game(2, -1, -1, 1);
        String leads = "", rounds = "";
        int again = -1, hidden = 0;
        while (!g.over) {
            toBet(g);
            if (g.over) break;
            leads += g.lead;
            if (g.round == CupMarks.CUPS) {
                again = g.cup();
                hidden = g.lifted[again] ? 0 : 1;
            }
            rounds = g.round();
            g.lead(0, 0);
            g.follow(1);
            toRest(g);
            while (!g.over && g.phase == CupMarks.P_REST) PlayCheck.turn(g);
        }
        ok(leads.equals("10101010101") && again >= 0 && hidden == 1 && rounds.equals("한 판 더") && g.place(0) == 1 && g.place(1) == 1 && g.chips[0] == 4,
            "    선은 판마다 바뀌고(" + leads + "), 여덟 판 뒤에 칩이 같으면 한 친구가 새 무늬를 숨겨 한 판 더 한다. 세 번을 더 하고도 같으면 비긴다");

        // ---- the header's round once the game is over: the last one that was played ----
        String eighth = "(여덟 판으로 끝난 판이 없다)"; // of a bot game that ends with the eighth cup, neither side out of chips
        for (int seed = 1; seed <= 100; seed++) {
            CupMarks e = game(seed, Game.NORMAL, Game.NORMAL, -1);
            while (!e.over) PlayCheck.turn(e);
            if (e.round != CupMarks.CUPS || e.chips[0] == 0 || e.chips[1] == 0) continue;
            eighth = e.round();
            break;
        }
        ok(first.equals("1/8") && eighth.equals("8/8") && g.round().equals("한 판 더"),
            "    끝난 판의 머리글 판 수는 마지막으로 한 판이다: 첫 판에서 끝나면 " + first + ", 여덟 판으로 끝나면 " + eighth + ", 세 번을 더 하고 끝나면 " + g.round());

        // ---- out of time ----
        g = game(3, -1, Game.NORMAL, 0);
        toBet(g);
        int t = 0;
        while (g.phase == CupMarks.P_LEAD) {
            PlayCheck.turn(g);
            t++;
        }
        boolean nothing = t == CupMarks.LEAD_T && g.bet[0] == 0;
        g = game(3, -1, -1, 1);
        toBet(g);
        g.lead(2, 1);
        t = 0;
        while (g.phase == CupMarks.P_FOLLOW) {
            PlayCheck.turn(g);
            t++;
        }
        ok(nothing && t == CupMarks.FOLLOW_T && g.on[0] == 2 && g.bet[0] == 2, "    시간 초과: 먼저 거는 차례면 " + CupMarks.LEAD_T + "틱 뒤 0개를 걸고, 나중 차례면 " + CupMarks.FOLLOW_T + "틱 뒤 상대와 같은 무늬에 건다");

        // ---- (5) the same seed and the same trust: the same answers ----
        String a = answers(11, false), b = answers(11, false), c = answers(11, true);
        ok(a.equals(b), "(5) 같은 시드와 같은 믿음이면 여덟 친구의 답이 같다: " + a);
        g = game(12, -1, Game.NORMAL, 0);
        toBet(g);
        int h = 2 + g.cup();
        g.pact.temper[h] = Pact.CALC;
        g.pact.trust[h][0] = 0;
        g.pact.trust[h][1] = 1; // it likes the rival more
        g.pact.ask(0, h, Pact.offer(Pact.TELL, 0, 0));
        boolean lied = g.heard[0][g.cup()] >= 0 && g.heard[0][g.cup()] != g.mark[g.cup()];
        CupMarks g2 = game(12, -1, Game.NORMAL, 0);
        toBet(g2);
        g2.pact.temper[h] = Pact.CALC;
        g2.pact.trust[h][0] = 0;
        g2.pact.trust[h][1] = 1;
        g2.pact.ask(0, h, Pact.offer(Pact.GIFT, 0, 0)); // 잘 부탁해요: now it likes both as much
        g2.pact.ask(0, h, Pact.offer(Pact.TELL, 0, 0));
        ok(lied && g2.pact.trust[h][0] == 1 && g2.heard[0][g2.cup()] == g2.mark[g2.cup()] && !a.equals(c),
            "(5) 믿음이 다르면 답이 달라진다: 맞수를 더 믿는 계산형 친구는 내게 거짓말을 하고, 「잘 부탁해요」로 믿음을 맞추면 참말을 한다");
        g.lead(g.heard[0][g.cup()], 1);
        toRest(g);
        ok(g.pact.trust[0][h] == -2 && !g.right[0], "    거짓말은 컵이 열릴 때 들킨다: 그 친구를 보는 내 믿음이 -2 가 된다");

        // ---- what the rival knows ----
        int blind = 0, same = 0, asked = 0, went = 0, fooled = 0;
        for (int seed = 1; seed <= 80; seed++) {
            CupMarks x = game(seed, -1, Game.NORMAL, 1), y = game(seed, -1, Game.NORMAL, 1);
            y.mark[0] = (y.mark[0] + 1) % CupMarks.MARKS; // another mark under the first cup
            toBet(x);
            toBet(y);
            if (x.heard[1][0] < 0 && y.heard[1][0] < 0) { // the rival was told nothing about it
                blind++;
                if (x.on[1] == y.on[1] && x.bet[1] == y.bet[1] && painted(x).equals(painted(y))) same++;
            } else if (x.heard[1][0] >= 0) {
                asked++;
                if (x.on[1] == x.heard[1][0]) went++;
                if (x.heard[1][0] != x.mark[0] && x.on[1] != x.mark[0]) fooled++;
            }
        }
        ok(blind > 10 && same == blind && asked > 10 && went == asked && fooled > 0, "    맞수는 컵 속을 모른다: 들은 말이 없는 " + blind + "판에서 컵 속 무늬를 바꿔도 맞수가 건 무늬와 칩이 같고 화면도 글자와 칠까지 같다. 들은 말이 있는 "
            + asked + "판에서는 들은 대로 걸고, 그 가운데 " + fooled + "판은 거짓말에 속았다");
        String told = "";
        CupMarks z = new CupMarks();
        z.start(1, Game.HARD);
        for (int lvl = 0; lvl < 3; lvl++) told += " " + z.bet(1, lvl, 2, true, 2, 500) % 16 + z.bet(1, lvl, -1, false, 2, 500) % 16 + z.call(1, lvl, 1, true, 2, 2, 501) + z.call(1, lvl, 1, true, 2, 0, 501);
        ok(told.equals(" 0000 2111 2020"), "    맞수 3단계 (믿는 말이 있을 때 거는 칩, 없을 때 거는 칩, 큰 판을 따라갈 때 무늬, 0 을 따라갈 때 무늬):" + told
            + " — 쉬움은 가장 적게, 보통은 믿는 말에 크게, 어려움은 내가 크게 걸면 내 무늬를 따라 건다");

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

    /** What the eight say when the person asks each in turn, greeting the first two beforehand if {@code greet}. */
    static String answers(long seed, boolean greet) {
        CupMarks g = game(seed, -1, Game.NORMAL, 0);
        toBet(g);
        for (int c = 0; c < CupMarks.CUPS; c++) { // the same temperaments whatever the seed dealt: 계산형, who weigh whom they trust
            g.pact.temper[2 + c] = Pact.CALC;
            g.pact.trust[2 + c][1] = c % 2;
        }
        if (greet) for (int c = 0; c < 4; c++) g.pact.ask(0, 2 + c, Pact.offer(Pact.GIFT, 0, 0));
        String s = "";
        for (int c = 0; c < CupMarks.CUPS; c++) {
            int answer = g.pact.ask(0, 2 + c, Pact.offer(Pact.TELL, 0, 0));
            s += answer != Pact.YES ? "x" : g.pact.told[g.pact.last] == g.mark[c] ? "참" : "거";
        }
        return s;
    }

    static final String PINNED = "어려움 대 쉬움 100판: 94승 1무 5패, 칩 평균 13.28개, 칩이 바닥난 판 79, 한 판 더 간 판 1, 들은 말 462번 가운데 들킨 거짓말 68번";
}
