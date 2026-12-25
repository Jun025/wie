/*
 * 가운데 등수 달리기 (G52): every ability on the game's own rule path (a round laid bare, one turn worked off at
 * once), the order a chain goes off in, the rules around them, what a bot may read, and 100 seeded rounds of
 * bots in each mode whose outcome is pinned. Run by the build; a FAIL fails it.
 * In the bare rounds seat i holds ability i + 1 (seat 0 끌기 … seat 9 입막음) unless a line says otherwise.
 */
import javax.microedition.lcdui.Graphics;

public class MidRankRunCheck {
    static int bad;
    static final int P = MidRankRun.P, CARD = MidRankRun.CARD, NONE = 15;
    static final int[] STD = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10}, STD2 = {1, 2, 3, 4, 5, 6, MidRankRun.HAND, 8, MidRankRun.COPY, 10};

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static int enc(int card, int target, int dir, int opt) {
        return MidRankRun.enc(card, target, dir, opt);
    }

    static MidRankRun game(long seed, int mode, int me, int others) {
        MidRankRun g = new MidRankRun();
        g.want = mode;
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** A round laid bare: the abilities as given, every piece at the start, every hand dealt, nothing shown and nothing drawn. */
    static MidRankRun bare(int mode, int[] ab, int... script) {
        MidRankRun g = game(1, mode, Game.NORMAL, Game.NORMAL);
        g.fake = true;
        System.arraycopy(ab, 0, g.abil, 0, P);
        g.script = script;
        g.si = 0;
        g.lay();
        return g;
    }

    /** Seat h's whole turn with card choice ch; what its abilities and the others' choose comes from script. */
    static void turn(MidRankRun g, int h, int ch, int... script) {
        g.script = script;
        g.si = 0;
        g.whole(h, ch, false);
    }

    /**
     * turn(), and whether its script ran to the end. A chain that fires in the wrong order hands the script's answers to
     * abilities they were not written for, and one of those may name a seat that is not there: that is a FAIL of the
     * line that asked, with its name, not a stack trace.
     */
    static boolean runs(MidRankRun g, int h, int ch, int... script) {
        try {
            turn(g, h, ch, script);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static String at(MidRankRun g) {
        String s = "";
        for (int i = 0; i < P; i++) s += (i > 0 ? " " : "") + g.pos[i];
        return s;
    }

    static String hand(MidRankRun g, int s) {
        String t = "";
        for (int v = 0; v < 9; v++) for (int c = 0; c < g.cards[s][v]; c++) t += v;
        return t;
    }

    static String seq(MidRankRun g) {
        String s = "";
        for (int i = 0; i < g.nseq; i++) s += (i > 0 ? " " : "") + g.seq[i];
        return s;
    }

    static void put(MidRankRun g, int... seatAndSquare) {
        for (int i = 0; i < seatAndSquare.length; i += 2) g.pos[seatAndSquare[i]] = seatAndSquare[i + 1];
    }

    static void abilities() {
        // 1 끌기
        MidRankRun g = bare(0, STD);
        put(g, 0, 5, 6, 9, 5, 12);
        turn(g, 0, enc(3, 6, 0, 1));
        boolean front = g.pos[0] == 5 && g.pos[6] == 6 && hand(g, 0).equals("124");
        turn(g, 0, enc(1, 5, 1, 1));
        ok(front && g.pos[5] == 4 && g.pos[0] == 5 && hand(g, 0).equals("24"), "(1) 1 끌기: 카드 3 을 버리고 쉬면 9칸의 말이 내 앞 칸(6)으로 오고, 다음 차례에 1 을 버리면 12칸의 말이 내 뒤 칸(4)으로 온다. 나는 5칸 그대로이고 손은 "
            + hand(g, 0));
        // 2 되감기
        g = bare(0, STD);
        put(g, 1, 10);
        g.cards[4][1] = g.cards[4][3] = g.cards[4][4] = 0;
        turn(g, 1, enc(2, NONE, 1, 0), enc(0, 4, 0, 0));
        boolean back = g.pos[1] == 8 && hand(g, 4).equals("1234");
        g.cards[5][1] = 0;
        turn(g, 1, enc(3, NONE, 0, 0));
        ok(back && g.pos[1] == 11 && hand(g, 5).equals("234"), "(1) 2 되감기: 카드 2 를 뒤로 내서 10칸에서 8칸으로 가자 한 장뿐이던 자리의 손이 " + hand(g, 4) + " 로 다시 찼다. 앞으로 갈 때는 아무 손도 안 찬다");
        // 3 밀기
        g = bare(0, STD);
        put(g, 2, 4, 9, 7);
        turn(g, 2, enc(3, NONE, 0, 0), enc(0, 9, 0, 0));
        boolean mine = g.pos[2] == 7 && g.pos[9] == 8;
        put(g, 4, 5);
        turn(g, 4, enc(2, NONE, 0, 0), enc(0, 4, 1, 0));
        ok(mine && g.pos[4] == 6 && g.pos[2] == 7, "(1) 3 밀기: 제 카드로 남의 칸(7)에 서면 그 말을 앞으로 한 칸(8) 밀고, 남이 제 칸에 와도 그 말을 민다 (7칸에 온 말이 뒤로 6칸)");
        // 4 지우기
        g = bare(0, STD);
        put(g, 2, 6, 3, 8);
        turn(g, 2, enc(2, NONE, 0, 0), enc(0, 3, 0, 0), enc(4, 5, 0, 0));
        boolean erased = g.pos[3] == 9 && hand(g, 5).equals("4");
        turn(g, 3, enc(1, NONE, 0, 0));
        ok(erased && hand(g, 5).equals("4") && g.pos[3] == 10, "(1) 4 지우기: 밀려서 움직이자 고른 자리의 손이 한 장(" + hand(g, 5) + ")만 남았다. 제 카드로 움직일 때는 아무 일도 없다");
        // 5 함께
        g = bare(0, STD);
        put(g, 4, 3, 9, 1);
        turn(g, 4, enc(2, NONE, 0, 0));
        boolean notYet = g.pos[9] == 1;
        g.cards[4][1] = g.cards[4][4] = 0;
        turn(g, 4, enc(3, NONE, 0, 0), enc(0, 9, 0, 0));
        ok(notYet && g.pos[4] == 8 && g.pos[9] == 4 && hand(g, 4).equals("1234"), "(1) 5 함께: 손의 마지막 한 장(3)을 쓸 때 고른 말이 같은 세 칸을 간다 (1칸에서 4칸). 마지막 장이 아니면 혼자 간다");
        // 6 모으기
        g = bare(0, STD);
        put(g, 5, 5, 8, 8, 9, 8, 0, 9, 1, 7);
        turn(g, 5, enc(2, NONE, 0, 0));
        ok(at(g).equals("9 7 0 0 0 7 0 0 7 7"), "(1) 6 모으기: 카드 2 로 7칸에 서자 한 칸 앞(8칸)의 두 말이 모두 7칸으로 왔다. 9칸의 말과 같은 칸의 말은 그대로다: " + at(g));
        // 7 하나
        g = bare(0, STD);
        put(g, 6, 5);
        turn(g, 9, enc(1, NONE, 0, 0), enc(0, 0, 0, 0), enc(0, NONE, 1, 0));
        boolean stepped = g.pos[6] == 4;
        turn(g, 5, enc(2, NONE, 0, 0));
        turn(g, 6, enc(1, NONE, 0, 0));
        ok(stepped && g.pos[6] == 5, "(1) 7 하나: 남이 1 을 쓰자 한 칸 뒤로 갔다 (5칸에서 4칸). 남이 2 를 쓸 때와 제가 1 을 쓸 때는 안 터진다");
        // 8 거울
        g = bare(0, STD);
        put(g, 2, 6, 7, 8, 9, 12);
        turn(g, 2, enc(2, NONE, 0, 0), enc(0, 7, 0, 0), enc(0, 9, 0, 0));
        ok(g.pos[7] == 9 && g.pos[9] == 11, "(1) 8 거울: 밀려서 앞으로 한 칸 가자 고른 말이 반대로 한 칸 갔다 (12칸에서 11칸)");
        // 9 건너뛰기
        g = bare(0, STD);
        put(g, 0, 1, 1, 3);
        boolean five = hand(g, 8).equals("01234");
        turn(g, 8, enc(2, NONE, 0, 0));
        boolean skipped = g.pos[8] == 4;
        turn(g, 8, enc(0, NONE, 0, 0));
        ok(five && skipped && g.pos[8] == 4 && hand(g, 8).equals("134"), "(1) 9 건너뛰기: 카드는 0 1 2 3 4 다섯 장이고, 1칸과 3칸에 말이 있으면 카드 2 로 4칸에 선다 (빈칸만 센다). 카드 0 은 제자리다");
        // 10 입막음
        g = bare(0, STD);
        put(g, 6, 5);
        turn(g, 9, enc(1, NONE, 0, 0), enc(0, 6, 0, 0));
        boolean shut = g.gagBy[6] == 9 && g.pos[6] == 5;
        turn(g, 5, enc(1, NONE, 0, 0));
        boolean still = g.pos[6] == 5;
        turn(g, 9, enc(2, NONE, 0, 0), enc(0, 0, 0, 0));
        turn(g, 4, enc(1, NONE, 0, 0), enc(0, NONE, 0, 0));
        ok(shut && still && g.gagBy[6] < 0 && g.gagBy[0] == 9 && g.pos[6] == 6, "(1) 10 입막음: 카드 앞에 고른 자리(하나)의 능력이 막혀 남이 1 을 써도 안 움직인다. 제 다음 차례가 오면 풀려서 다시 터진다");
        // 11 두 배
        g = bare(0, new int[] {11, 2, 3, 4, 5, 6, 7, 8, 9, 10});
        boolean twice = hand(g, 0).equals("2468");
        turn(g, 0, enc(8, NONE, 0, 0));
        turn(g, 0, enc(6, NONE, 0, 0));
        boolean two = g.pos[0] == 14 && !g.fwdOk(0) && (g.heur(CARD, 0, 0) >> 8 & 1) == 1;
        turn(g, 0, enc(2, NONE, 1, 0));
        turn(g, 0, enc(4, NONE, 1, 0));
        ok(twice && two && g.pos[0] == 8 && g.fwdOk(0) && hand(g, 0).equals("2468"), "(1) 11 두 배: 카드는 2 4 6 8 이고, 두 장(8 과 6)을 앞으로 쓰면 남은 두 장은 뒤로만 간다 (14칸에서 8칸). 새 손을 받으면 다시 두 장까지 앞으로 간다");
        // 건네기, 따라 하기 (다섯째 여섯째)
        g = bare(1, STD2, enc(4, 3, 0, 0), enc(0, 2, 0, 0));
        boolean gave = hand(g, 6).equals("123") && hand(g, 3).equals("12344"), took = g.act[8] == MidRankRun.PUSH && g.abil[8] == MidRankRun.COPY;
        put(g, 8, 2, 9, 5);
        turn(g, 8, enc(3, NONE, 0, 0), enc(0, 9, 1, 0));
        ok(gave && took && g.pos[8] == 5 && g.pos[9] == 4, "(1) 건네기와 따라 하기: 손을 받자 건네기가 카드 4 를 남에게 줬고 (" + hand(g, 6) + " 과 " + hand(g, 3) + "), 따라 하기는 밀기를 베껴 같은 칸의 말을 밀었다. 둘은 7번과 9번에 움직인다 ("
            + g.num(6) + ", " + g.num(8) + ")");
        g = bare(1, STD2, enc(4, 3, 0, 0), enc(0, 2, 0, 0));
        put(g, 5, 5, 0, 8, 1, 8);
        turn(g, 5, enc(2, NONE, 0, 0));
        boolean left = g.pos[0] == 8;
        put(g, 5, 6);
        turn(g, 5, enc(1, NONE, 0, 1));
        ok(left && g.pos[5] == 7 && g.pos[0] == 7 && g.pos[1] == 7, "(1) 모으기는 다섯째 여섯째에서 쓸지 말지 고른다: 안 쓰면 앞 칸의 말이 그대로이고, 쓰면 불러 모은다");
    }

    static void rules() {
        // (2) the order of a chain
        MidRankRun g = bare(0, STD);
        put(g, 7, 6, 2, 7, 9, 12, 6, 3);
        boolean ran = runs(g, 7, enc(1, NONE, 0, 0), enc(0, 7, 0, 0), enc(0, 9, 0, 0), enc(0, NONE, 0, 0));
        ok(ran && seq(g).equals("3 8 7") && at(g).equals("0 0 7 0 0 0 4 8 0 11"),
            "(2) 잇달아 터질 때: 거울(8번)이 1 을 내서 밀기(3번)의 칸에 서면 밀기와 하나(7번)가 함께 불리고 번호 순으로 밀기가 먼저다. 밀기가 불러낸 거울은 기다리던 하나보다 먼저 터진다: " + seq(g)
                + (ran ? "" : " (터지는 순서가 달라 대본이 끝까지 못 갔다)"));
        g = bare(0, STD);
        put(g, 5, 5, 2, 8, 3, 8, 7, 8, 9, 20);
        ran = runs(g, 5, enc(2, NONE, 0, 0), enc(0, 3, 0, 0), enc(0, 9, 0, 0), enc(0, 9, 0, 0));
        ok(ran && seq(g).equals("6 3 4 8"), "(2) 한 번에 여럿이 불리면 번호 순이다: 모으기(6번)가 밀기, 지우기, 거울을 한 칸으로 부르자 3번, 4번, 8번 순으로 터졌다: " + seq(g)
            + (ran ? "" : " (터지는 순서가 달라 대본이 끝까지 못 갔다)"));
        g = bare(0, STD);
        put(g, 2, 6, 7, 8, 9, 7);
        ran = runs(g, 2, enc(2, NONE, 0, 0), enc(0, 7, 0, 0), enc(0, 2, 0, 0));
        ok(ran && seq(g).equals("3 8") && g.pos[2] == 7, "    능력 하나는 카드 한 장에 한 번만 터진다: 거울에 밀려 다른 말의 칸에 선 밀기는 다시 밀지 않는다 (" + seq(g) + ")"
            + (ran ? "" : " (터지는 순서가 달라 대본이 끝까지 못 갔다)"));

        // (3) the same seat is not named twice running
        g = bare(0, STD);
        put(g, 6, 5, 0, 9);
        turn(g, 9, enc(2, NONE, 0, 0), enc(0, 6, 0, 0));
        int[] out = new int[P];
        int n = g.list(MidRankRun.GAG, 9, out);
        boolean listed = false;
        for (int i = 0; i < n; i++) listed |= out[i] == 6;
        turn(g, 9, enc(3, NONE, 0, 0), enc(0, 6, 0, 0));
        boolean refused = g.gagBy[6] < 0 && g.nseq == 0 && g.last[9] == 6;
        turn(g, 9, enc(4, NONE, 0, 0));
        boolean other = g.last[9] != 6 && g.gagBy[g.last[9]] == 9;
        turn(g, 9, enc(1, NONE, 0, 0), enc(0, 6, 0, 0));
        ok(!listed && n == 8 && refused && other && g.gagBy[6] == 9, "(3) 같은 사람 연속 지목 거부: 방금 막은 자리는 고를 수 있는 자리(" + n + "명)에 없고, 그래도 고르면 능력이 안 터진다. 다른 자리를 한 번 고른 뒤에는 다시 고를 수 있다");
        g = bare(0, STD);
        put(g, 0, 5, 6, 9);
        turn(g, 0, enc(1, 6, 0, 1));
        turn(g, 0, enc(2, 6, 1, 1));
        ok(g.pos[6] == 6 && g.pos[0] == 7 && hand(g, 0).equals("34"), "    끌기도 같다: 방금 끌어온 말을 또 고르면 쉬지 못하고 그 카드(2)로 간다");

        // (4) a piece that is in has no ability
        g = bare(0, STD);
        put(g, 6, 28, 0, 29, 9, 10, 2, 13);
        turn(g, 6, enc(3, NONE, 0, 0));
        boolean in = g.fin[6] == 1 && g.pos[6] == MidRankRun.TRACK && !g.has(6, MidRankRun.ONE);
        turn(g, 4, enc(1, NONE, 0, 0));
        n = g.list(MidRankRun.GAG, 9, out);
        listed = false;
        for (int i = 0; i < n; i++) listed |= out[i] == 6;
        turn(g, 0, enc(4, NONE, 0, 0));
        ok(in && g.nseq == 0 && !listed && g.fin[0] == 2 && g.nin == 2, "(4) 들어온 뒤 능력 사라짐: 28칸에서 3 으로 결승을 넘은 하나(1번째)는 남이 1 을 써도 안 움직이고 지목도 안 된다. 29칸에서 4 를 써도 들어온다 (넘기면 된다)");
        g = bare(0, STD);
        put(g, 2, 2, 7, 3, 9, 1);
        boolean floor = runs(g, 2, enc(1, NONE, 0, 0), enc(0, 7, 0, 0), enc(0, 9, 0, 0), enc(0, NONE, 0, 0)) && g.pos[7] == 4 && g.pos[9] == 0;
        put(g, 1, 1);
        turn(g, 1, enc(3, NONE, 1, 0));
        ok(floor && g.pos[1] == 0, "    출발선 뒤로는 안 밀린다: 거울이 1칸의 말을 반대로 한 칸 보내면 출발선(0칸)에 서고, 1칸에서 카드 3 을 뒤로 내도 출발선에 선다");

        // (5) the cards come again
        g = bare(0, STD);
        String hands = "";
        for (int v = 1; v <= 4; v++) {
            turn(g, 4, enc(v, NONE, 0, 0), enc(0, 9, 0, 0));
            hands += hand(g, 4) + " ";
        }
        g.cards[3][1] = g.cards[3][2] = g.cards[3][4] = 0;
        turn(g, 3, enc(3, NONE, 0, 0));
        ok(hands.equals("234 34 4 1234 ") && hand(g, 3).equals("1234") && g.pos[4] == 10, "(5) 카드 다시 받기: 넉 장을 다 쓴 차례가 끝나면 다시 넉 장이다 (" + hands.trim() + "). 한 장만 남았던 손도 그 장을 쓰면 다시 찬다");

        // 입막음 ends with its holder: a seat that is in has no next turn to free the seat it silenced
        g = bare(0, STD);
        put(g, 9, 28, 6, 5);
        turn(g, 9, enc(3, NONE, 0, 0), enc(0, 6, 0, 0));
        boolean freed = g.fin[9] == 1 && g.gagBy[6] < 0;
        turn(g, 4, enc(1, NONE, 0, 0), enc(0, NONE, 1, 0));
        ok(freed && g.pos[6] == 4, "    입막음을 쥔 자리가 들어가면 막힌 자리가 풀린다: 28칸에서 하나를 막고 3 으로 들어가자(" + g.fin[9] + "번째) 하나의 막힘이 풀려, 남이 1 을 쓰자 한 칸 뒤로 갔다 (5칸에서 " + g.pos[6]
            + "칸)");

        // 따라 하기 takes on an ability with every new hand, also when the one it had went off on the hand's last card (함께 always does)
        g = bare(1, STD2, enc(4, 3, 0, 0), enc(0, 4, 0, 0));
        boolean together = g.act[8] == MidRankRun.TOGETHER;
        g.cards[8][1] = g.cards[8][2] = g.cards[8][4] = 0;
        turn(g, 8, enc(3, NONE, 0, 0), enc(0, 9, 0, 0), enc(0, 2, 0, 0));
        ok(together && g.pos[9] == 3 && hand(g, 8).equals("1234") && g.act[8] == MidRankRun.PUSH,
            "    따라 하기는 새 손을 받을 때마다 베낀다: 함께를 베낀 자리가 마지막 카드로 한 명을 데려간 차례에도, 새 손을 받으며 고른 자리의 능력(" + MidRankRun.NAME[g.act[8]] + ")으로 바뀐다");
    }

    static void places() {
        String a = "", b = "";
        for (int r = 1; r <= P; r++) {
            a += MidRankRun.placeOf(0, r) + " ";
            b += MidRankRun.placeOf(1, r) + " ";
        }
        ok(a.equals("9 1 3 4 5 6 7 8 1 9 ") && b.equals("9 7 5 3 1 1 3 5 7 9 "),
            "    등수: 가운데 등수는 들어온 순서 1 ~ 10 번째가 " + a.trim() + " 등 (1번째와 꼴찌가 지고 2번째와 9번째가 1등), 다섯째 여섯째는 " + b.trim() + " 등");
        boolean ends = true, perm = true;
        int most = 0, capped = 0;
        boolean[] rested = new boolean[12];
        int firstPick = 0;
        for (int seed = 1; seed <= 100; seed++) {
            for (int mode = 0; mode < 2; mode++) {
                MidRankRun g = game(seed, mode, Game.NORMAL, Game.NORMAL);
                if (mode == 0) rested[g.rest] = true;
                if (g.pickOrder[0] == 0) firstPick++;
                int t = 0;
                for (; t < 30000 && !g.over; t++) PlayCheck.turn(g);
                ends &= g.over && (g.rounds >= MidRankRun.CAP || g.nin >= (mode == 0 ? P - 1 : 6));
                if (g.rounds >= MidRankRun.CAP) capped++;
                most = Math.max(most, g.rounds + 1);
                int seen = 0, firsts = 0;
                for (int s = 0; s < P; s++) {
                    seen |= 1 << g.rank[s];
                    if (g.place(s) == 1) firsts++;
                }
                perm &= seen == 0x7FE && firsts == 2;
            }
        }
        int kinds = 0;
        for (int i = 1; i <= 11; i++) if (rested[i]) kinds++;
        ok(ends && perm, "    끝: 가운데 등수는 아홉이 들어오면, 다섯째 여섯째는 여섯이 들어오면 끝난다 (보통끼리 200판 모두, 가장 긴 판 " + most + "바퀴, 40바퀴에 걸려 끝난 판 " + capped
            + "). 등수는 1 ~ 10 이 한 번씩이고 1등은 늘 둘이다");
        ok(kinds == 11 && firstPick > 5 && firstPick < 40, "    열 자리: 가운데 등수는 판마다 능력 열하나 가운데 하나가 쉰다 (시드 100개에서 쉰 능력 " + kinds + "가지). 고르는 순번도 시드가 뽑는다 (내가 맨 먼저 고른 판 " + firstPick
            + " / 200)");
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(MidRankRun g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The hands of every seat but one are turned into other hands of as many cards: the highest card becomes one more of the lowest the seat can hold (a hand of only those: one of them becomes the highest). */
    static void reshuffle(MidRankRun g, int but) {
        for (int s = 0; s < P; s++) {
            if (s == but) continue;
            int[] c = g.cards[s];
            int lo = g.abil[s] == MidRankRun.DOUBLE ? 2 : g.abil[s] == MidRankRun.SKIP ? 0 : 1, top = g.abil[s] == MidRankRun.DOUBLE ? 8 : 4, hi = 8;
            while (hi > lo && c[hi] == 0) hi--;
            if (c[hi] == 0) continue;
            c[hi]--;
            c[hi == lo ? top : lo]++;
        }
    }

    static void hidden() {
        int same = 0, all = 0, moved = 0, screens = 0, sameScreens = 0, mineDiffer = 0;
        for (int seed = 1; seed <= 12; seed++) {
            for (int mode = 0; mode < 2; mode++) {
                MidRankRun a = game(seed, mode, seed % 2 == 0 ? Game.HARD : Game.NORMAL, seed % 3 == 0 ? Game.HARD : Game.NORMAL), b = game(seed, mode, a.bot[0], a.bot[1]);
                for (int t = 0; t < 4000 && !a.over; t++) {
                    if (a.busy && t % 7 == 0) { // a bot is about to weigh its plays: the other nine hands are changed in one of the two rounds
                        int h = a.qh[0];
                        int[][] keep = new int[P][];
                        for (int s = 0; s < P; s++) keep[s] = (int[]) b.cards[s].clone();
                        reshuffle(b, h);
                        boolean changed = false;
                        for (int s = 0; s < P; s++) for (int v = 0; v < 9; v++) changed |= keep[s][v] != b.cards[s][v];
                        String before = at(a);
                        PlayCheck.turn(a);
                        PlayCheck.turn(b);
                        all++;
                        if (changed) moved++;
                        if (at(a).equals(at(b)) && hand(a, h).equals(hand(b, h))) same++;
                        for (int s = 0; s < P; s++) System.arraycopy(a.cards[s], 0, b.cards[s], 0, 9); // on from the same hands
                        continue;
                    }
                    PlayCheck.turn(a);
                    PlayCheck.turn(b);
                }
            }
        }
        // The screen: a person watching, seat 0, sees no other seat's cards.
        for (int seed = 1; seed <= 6; seed++) {
            MidRankRun a = game(seed, seed % 2, -1, Game.NORMAL), b = game(seed, seed % 2, -1, Game.NORMAL);
            for (int t = 0; t < 1500 && !a.over; t++) {
                if (!a.busy && t % 3 == 0) {
                    PlayCheck.key(a, '*', 0);
                    PlayCheck.key(b, '*', 0);
                }
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                if (t % 25 != 0 || a.phase != MidRankRun.P_RUN || a.asking && a.qk[0] == MidRankRun.ERASE) continue;
                int[][] keep = new int[P][];
                for (int s = 0; s < P; s++) keep[s] = (int[]) b.cards[s].clone();
                reshuffle(b, 0);
                screens++;
                if (painted(a).equals(painted(b))) sameScreens++;
                reshuffle(b, -1);
                if (!painted(a).equals(painted(b)) || a.cnt(0) == 0) mineDiffer++;
                for (int s = 0; s < P; s++) System.arraycopy(keep[s], 0, b.cards[s], 0, 9);
            }
        }
        ok(all >= 60 && same == all && moved == all && screens >= 60 && sameScreens == screens && mineDiffer == screens,
            "    봇의 판단 입력과 그리기 상태에 숨은 값이 없다: 보통과 어려움 봇이 카드를 고르는 " + all + "곳에서 남의 손을 모두 같은 장수의 다른 카드로 바꿔도 낸 카드와 그 뒤의 칸이 같고, 내가 보는 화면 " + screens
                + "장도 글자와 칠까지 같다 (내 손을 바꾼 화면은 " + mineDiffer + "장 모두 다르다)");
    }

    static void person() {
        // The keys: the mode, the ability, and then * alone.
        MidRankRun g = game(3, -1, -1, Game.NORMAL);
        boolean asks = g.phase == MidRankRun.P_MODE;
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean second = g.mode == 1 && g.phase == MidRankRun.P_PICK;
        while (g.pickOrder[g.pickAt] != 0) PlayCheck.turn(g);
        PlayCheck.key(g, '8', Game.DOWN);
        int picked = g.pc;
        PlayCheck.key(g, '5', Game.FIRE);
        ok(asks && second && g.abil[0] == picked && picked > 0, "    키: 첫 화면에서 6 과 5 로 다섯째 여섯째를 고르고, 내 순번에 8 과 5 로 능력(" + MidRankRun.NAME[picked] + ")을 고른다");
        boolean ended = true;
        int longest = 0, won = 0;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, -1, Game.NORMAL);
            int t = 0;
            for (; t < 30000 && !g.over; t++) {
                if (t == 0 && seed % 2 == 0) PlayCheck.key(g, '6', Game.RIGHT);
                if (!g.busy && t % 5 == 0) PlayCheck.key(g, '*', 0);
                PlayCheck.turn(g);
            }
            ended &= g.over;
            longest = Math.max(longest, t);
            if (g.place(0) == 1) won++;
        }
        ok(ended, "    * 만 눌러도 판이 끝난다: 보통 상대 20판 모두 (두 방식 열 판씩), 가장 긴 판 " + longest + "틱, 그렇게 해서 1등인 판 " + won);
        g = game(5, 0, -1, Game.NORMAL);
        int ticks = 0;
        for (; ticks < 60000 && !g.over; ticks++) PlayCheck.turn(g);
        ok(g.over, "    시간 초과: 아무 키도 안 눌러도 능력은 15초, 카드는 20초, 물음은 10초 뒤에 정해져 판이 끝난다 (" + ticks + "틱)");
        // The person's answer is asked for with the seats it may name, and a seat it named last is not among them.
        g = game(1, 0, -1, Game.NORMAL);
        g.fake = true;
        System.arraycopy(new int[] {10, 2, 3, 4, 5, 6, 7, 8, 9, 1}, 0, g.abil, 0, P);
        g.script = null;
        g.lay();
        g.fake = false;
        g.pump();
        for (int i = 0; i < 400 && !(g.asking && g.qk[0] == MidRankRun.GAG); i++) PlayCheck.turn(g);
        int first = g.tl[g.fti], many = g.ntl;
        PlayCheck.key(g, '*', 0);
        for (int i = 0; i < 200 && !(g.asking && g.qk[0] == CARD); i++) PlayCheck.turn(g);
        boolean card = g.asking && g.gagBy[first] == 0;
        PlayCheck.key(g, '*', 0);
        for (int i = 0; i < 3000 && !(g.asking && g.qk[0] == MidRankRun.GAG) && !g.over; i++) PlayCheck.turn(g);
        boolean gone = true;
        for (int i = 0; i < g.ntl; i++) gone &= g.tl[i] != first;
        ok(many == 9 && card && gone && g.ntl == 8, "    물음: 입막음을 든 내 차례에 먼저 누구를 막을지(아홉 명 가운데) 묻고 그다음에 카드를 묻는다. 다음 차례의 물음에는 방금 막은 자리가 없다 (여덟 명)");
        // The mode screen runs out of time with the cursor on the second mode: that mode is played.
        g = game(3, -1, -1, Game.NORMAL);
        PlayCheck.key(g, '6', Game.RIGHT);
        for (int i = 0; i < 400 && g.phase == MidRankRun.P_MODE; i++) PlayCheck.turn(g);
        ok(g.phase == MidRankRun.P_PICK && g.mode == 1 && g.rest == 0, "    방식 화면의 시간 초과: 6 으로 다섯째 여섯째에 커서를 두고 15초가 지나면 그 방식(" + MidRankRun.MODES[g.mode] + ")으로 시작한다");
        // 모으기 names nobody, so the person is not asked about it. Two pieces are left (the person and one other): 4 6 on every question, four rounds.
        g = game(1, 0, -1, Game.NORMAL);
        g.fake = true;
        System.arraycopy(new int[] {6, 2, 3, 4, 5, 1, 7, 8, 9, 10}, 0, g.abil, 0, P);
        g.script = null;
        g.lay();
        for (int s = 2; s < P; s++) {
            g.pos[s] = MidRankRun.TRACK;
            g.fin[s] = ++g.nin;
        }
        g.fake = false;
        g.pump();
        int cardAsks = 0, gatherAsks = 0, gathered = 0;
        String threw = null, shown = null;
        for (int i = 0; i < 4000 && !g.over && g.rounds < 4 && threw == null; i++) {
            if (g.asking) {
                if (g.qk[0] == CARD) cardAsks++;
                else gatherAsks++;
                try {
                    PlayCheck.key(g, '4', Game.LEFT);
                    PlayCheck.key(g, '6', Game.RIGHT);
                    PlayCheck.key(g, '*', 0);
                } catch (ArithmeticException e) {
                    threw = MidRankRun.NAME[g.qk[0]] + " 물음에서 " + e;
                }
            } else {
                PlayCheck.turn(g);
            }
            if (g.msg != shown && g.msg != null && g.msgSeat == 0 && g.msg.indexOf("불러 모았어요") >= 0) gathered++;
            shown = g.msg;
        }
        ok(threw == null && gatherAsks == 0 && cardAsks == 4 && gathered == 4, "    모으기는 묻지 않고 바로 터진다: 둘만 남은 판에서 물음마다 4 6 을 누르며 네 바퀴를 돌아도 물음은 카드 " + cardAsks + "번뿐이고(모으기 물음 " + gatherAsks
            + "번) 카드마다 불러 모았다(" + gathered + "번)" + (threw == null ? "" : " — 예외: " + threw));
        // A question with a seat to name and nobody who can be named (none is asked now): 4 6 leave it as it is.
        for (int i = 0; i < 400 && !g.asking && !g.over; i++) PlayCheck.turn(g);
        g.fl[0] = MidRankRun.F_TARGET;
        g.nfl = 1;
        g.fa = g.ntl = 0;
        try {
            PlayCheck.key(g, '6', Game.RIGHT);
        } catch (ArithmeticException e) {
            threw = "" + e;
        }
        ok(g.asking && threw == null && g.fti == 0, "    고를 자리가 없는 대상 칸에서 4 6 은 아무것도 바꾸지 않는다 (0 으로 나누지 않는다)" + (threw == null ? "" : " — 예외: " + threw));
    }

    static int maxSlices;

    /** 100 rounds, seat 0 at level me among nine at level others: the line the build prints. */
    static String series(int mode, int me, int others) {
        int first = 0, lost = 0, places = 0, laps = 0, capped = 0;
        for (int seed = 1; seed <= 100; seed++) {
            MidRankRun g = game(seed, mode, me, others);
            while (!g.over) {
                if (g.busy) {
                    int n = 0;
                    while (!PlayCheck.think(g)) n++;
                    g.busy = false;
                    maxSlices = Math.max(maxSlices, n);
                } else {
                    PlayCheck.tick(g);
                }
            }
            if (g.place(0) == 1) first++;
            if (g.place(0) == 9) lost++;
            places += g.place(0);
            laps += g.rounds + 1;
            if (g.rounds >= MidRankRun.CAP) capped++;
        }
        return MidRankRun.MODES[mode] + ", " + Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 아홉 100판: 1등 " + first + "번, 9등 " + lost + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10
            + "등, 한 판에 평균 " + laps / 100 + "." + laps % 100 / 10 + "바퀴, 40바퀴에 걸린 판 " + capped;
    }

    public static void main(String[] args) {
        abilities();
        rules();
        places();
        hidden();
        person();
        String line = series(0, Game.HARD, Game.EASY) + " / " + series(1, Game.HARD, Game.EASY);
        ok(line.equals(series(0, Game.HARD, Game.EASY) + " / " + series(1, Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 대 봇 100판이 빌드마다 같다: " + line);
        for (int mode = 0; mode < 2; mode++) {
            System.out.println("     " + series(mode, Game.NORMAL, Game.EASY));
            System.out.println("     " + series(mode, Game.HARD, Game.NORMAL));
            System.out.println("     " + series(mode, Game.NORMAL, Game.NORMAL));
            System.out.println("     " + series(mode, Game.EASY, Game.EASY));
            System.out.println("     " + series(mode, Game.EASY, Game.HARD));
        }
        ok(maxSlices <= 48, "    봇의 일은 think() 한 번에 낼 수 하나를 따져 보는 것이다: 한 차례에 가장 많이 " + maxSlices + "번 (낼 수의 상한 48)");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "가운데 등수, 어려움 하나와 쉬움 아홉 100판: 1등 35번, 9등 3번, 평균 3.37등, 한 판에 평균 18.9바퀴, 40바퀴에 걸린 판 1 / 다섯째 여섯째, 어려움 하나와 쉬움 아홉 100판: 1등 36번, 9등 3번, 평균 3.16등, 한 판에 평균 12.6바퀴, 40바퀴에 걸린 판 0";
}
