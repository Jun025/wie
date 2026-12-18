/*
 * 고르는 윷놀이 (G59): the rules the plan lists, checked on the game itself, what a bot can and cannot know of
 * the sticks, what a promise does, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a
 * FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class PickYutCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** By seat (나, 맞수, 내 짝, 맞수 짝): a bot's level, or -1 for the person (seat 0 only). */
    static PickYut game(long seed, int me, int rival, int mine, int theirs) {
        PickYut g = new PickYut();
        g.start(seed, new int[] {me, rival, mine, theirs});
        return g;
    }

    /** Piece {@code i} of seat {@code s} has come by these stations (none = it waits). */
    static void put(PickYut g, int s, int i, int... stations) {
        System.arraycopy(stations, 0, g.way[s][i], 0, stations.length);
        g.len[s][i] = stations.length;
    }

    static void to(PickYut g, int phase) {
        while (!g.over && (g.busy || g.phase != phase)) PlayCheck.turn(g);
    }

    /** The person's turn to put a stick down: the other three are made to show {@code flat} flat sides between the four, and the person's stick goes down. */
    static void cast(PickYut g, int flat) {
        to(g, PickYut.P_THROW);
        g.cur = flat > 3 ? 1 : 0;
        for (int s = 1; s < 4; s++) g.pick[s] = s <= flat - g.cur ? 1 : 0;
        PlayCheck.key(g, '5', Game.FIRE);
        while (g.busy || g.phase == PickYut.P_SHOW) PlayCheck.turn(g);
    }

    static String painted(PickYut g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int[] tally(int[] lv, boolean mute0, boolean mute1) {
        return tally(lv, mute0, mute1, 100);
    }

    static int[] tally(int[] lv, boolean mute0, boolean mute1, int rounds) {
        int[] t = new int[8]; // wins of the person's side, draws, turns, rounds that ran to the cap, promises that stood, throws seen, steps back among them, throws nobody could use
        for (int seed = 1; seed <= rounds; seed++) {
            PickYut g = new PickYut();
            g.mute[0] = mute0;
            g.mute[1] = mute1;
            g.start(seed, (int[]) lv.clone());
            int seen = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase != PickYut.P_REST || g.turn == seen) continue;
                seen = g.turn;
                t[5]++;
                if (g.steps == 0) t[6]++;
                if ("움직일 말이 없어요".equals(g.news)) t[7]++;
            }
            if (g.winner == 0) t[0]++;
            if (g.winner < 0) t[1]++;
            t[2] += g.turn + 1;
            if (g.home(0) < 2 && g.home(1) < 2) t[3]++;
            for (int p = 0; p < g.pact.np; p++) if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) t[4]++;
        }
        return t;
    }

    static String series(int[] lv, boolean mute0, boolean mute1) {
        int[] t = tally(lv, mute0, mute1);
        return t[0] + "승 " + t[1] + "무 " + (100 - t[0] - t[1]) + "패, 차례 평균 " + t[2] / 100 + ", 백 차례를 채운 판 " + t[3] + ", 선 약속 " + t[4] + "번, 뒷도 " + t[6] * 100 / Math.max(1, t[5]) + "% (못 쓴 것 " + t[7] + "번)";
    }

    static String lv(int[] l) {
        return Hub.LEVELS[l[0]] + "(짝 " + Hub.LEVELS[l[2]] + ") 대 " + Hub.LEVELS[l[1]] + "(짝 " + Hub.LEVELS[l[3]] + ")";
    }

    public static void main(String[] args) {
        // ---- (1) flat sides to throws ----
        int[] steps = new int[5], stand = new int[5];
        String none = null;
        for (int flat = 0; flat <= 4; flat++) {
            PickYut g = game(1, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
            cast(g, flat);
            steps[flat] = g.steps;
            stand[flat] = g.at(0, 0);
            if (flat == 1) none = g.news;
        }
        ok(PickYut.STEPS[0] == 5 && PickYut.STEPS[1] == 0 && PickYut.STEPS[2] == 2 && PickYut.STEPS[3] == 3 && PickYut.STEPS[4] == 4 && steps[0] == 5 && steps[2] == 2 && steps[3] == 3 && steps[4] == 4
            && stand[0] == 5 && stand[2] == 2 && stand[3] == 3 && stand[4] == 4, "(1) 배의 수와 결과: 배 둘은 개(2칸), 셋은 걸(3칸), 넷은 윷(4칸), 없으면 모(5칸). 판에서 기다리던 내 말이 그만큼 가서 선다 (" + stand[2] + " " + stand[3] + " "
                + stand[4] + " " + stand[0] + ")");

        // ---- (2) one flat side: a step back ----
        PickYut g = game(2, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        put(g, 0, 0, 1, 2, 3);
        cast(g, 1);
        boolean back = g.steps == 0 && g.at(0, 0) == 2 && g.at(0, 1) == Yut.WAIT;
        g = game(2, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        put(g, 0, 0, 1);
        cast(g, 1);
        boolean lap = g.at(0, 0) == Yut.START;
        to(g, PickYut.P_THROW);
        g.mover = 0;
        cast(g, 2); // 개: the piece on 20 goes home, or the one that waits comes on; the cursor is on the better
        boolean choose = g.phase == PickYut.P_MOVE && g.nopt == 2 && g.optPiece[g.sel] == 0;
        PlayCheck.key(g, '5', Game.FIRE);
        ok(steps[1] == 0 && stand[1] == Yut.WAIT && "움직일 말이 없어요".equals(none) && back && lap && choose && g.at(0, 0) == Yut.OUT && g.home(0) == 1,
            "(2) 배 하나는 뒷도, 뒤로 한 칸: 3 에 선 말이 2 로 가고, 판에 말이 없으면 못 쓴다. 첫 자리에서 뒷도면 20 에 서고 한 바퀴를 돈 것이라 다음 개로 집에 든다");

        // ---- (3) the ways across ----
        g = game(3, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        put(g, 0, 0, 1, 2, 3, 4, 5);
        cast(g, 3);
        boolean three = g.phase == PickYut.P_MOVE && g.nopt == 3 && g.optPiece[g.sel] == 0 && g.optTurn[g.sel] && g.landing(0, 0, 3, true) == Yut.CENTRE && g.landing(0, 0, 3, false) == 8;
        PlayCheck.key(g, '4', Game.LEFT); // the same piece, the other way: round the ring
        boolean ring = g.optPiece[g.sel] == 0 && !g.optTurn[g.sel];
        PlayCheck.key(g, '8', Game.DOWN); // the other piece
        boolean other = g.optPiece[g.sel] == 1;
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean across = g.at(0, 0) == Yut.CENTRE && g.len[0][0] == 8;
        g = game(3, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        put(g, 0, 0, 1, 2, 3, 4);
        cast(g, 3);
        boolean pass = g.phase == PickYut.P_MOVE && g.nopt == 2;
        ok(three && ring && other && across && pass, "(3) 지름길 갈림: 모퉁이 5 에 선 말에게 걸이 나오면 갈 길이 둘이다 (지름길로 가운데 23, 바깥으로 8). 4 6 으로 길을, 2 8 로 말을 바꾸고 지름길로 가면 23 에 선다. 4 에 선 말은 5 를 지나칠 뿐 길이 하나다");

        // ---- (4) catching, and going on together ----
        g = game(4, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        put(g, 1, 0, 1, 2, 3);
        put(g, 3, 1, 1, 2, 3);
        put(g, 2, 0, 1, 2, 3);
        cast(g, 3);
        boolean caught = g.at(0, 0) == 3 && g.at(1, 0) == Yut.WAIT && g.at(3, 1) == Yut.WAIT && g.at(2, 0) == 3 && g.news.endsWith("말을 잡았어요");
        g = game(4, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        put(g, 0, 0, 1, 2, 3);
        cast(g, 3);
        boolean prefers = g.phase == PickYut.P_MOVE && g.nopt == 2 && g.optPiece[g.sel] == 1; // the cursor is on the piece that waits: it comes on to 3, where the other stands
        PlayCheck.key(g, '8', Game.DOWN);
        prefers &= g.optPiece[g.sel] == 0;
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean met = prefers && g.stacked(0) && g.at(0, 1) == 3;
        to(g, PickYut.P_THROW);
        g.mover = 0;
        cast(g, 2);
        boolean together = g.phase == PickYut.P_REST && g.at(0, 0) == 5 && g.at(0, 1) == 5 && g.len[0][0] == g.len[0][1] && g.options(0, 2) == 2;
        to(g, PickYut.P_THROW);
        put(g, 1, 0, 1, 2, 3);
        g.mover = 1;
        cast(g, 2); // the rival's 개: its piece on 3 lands on the two
        ok(caught && met && together && g.at(1, 0) == 5 && g.at(0, 0) == Yut.WAIT && g.at(0, 1) == Yut.WAIT,
            "(4) 잡기와 업기: 상대 편 말이 있는 자리에 서면 그 자리의 상대 말(맞수와 맞수 짝)이 모두 처음으로 돌아가고 우리 편 말은 그대로다. 내 말끼리 만나면 업고 함께 가고(3 에서 5 로), 업은 말이 잡히면 둘 다 돌아간다");

        // ---- (5) only the two who play for the win decide it ----
        g = game(5, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        put(g, 2, 0, Yut.OUT);
        put(g, 2, 1, Yut.OUT);
        put(g, 3, 0, Yut.OUT);
        put(g, 3, 1, Yut.OUT);
        put(g, 0, 0, Yut.OUT);
        put(g, 0, 1, 19, 20);
        cast(g, 1); // a step back: nothing ends
        to(g, PickYut.P_THROW);
        boolean on = !g.over && g.turn == 1 && g.at(0, 1) == 19;
        g.mover = 0;
        cast(g, 2);
        while (!g.over) PlayCheck.turn(g);
        ok(on && g.winner == 0 && g.home(0) == 2 && g.place(0) == 1 && g.place(2) == 1 && g.place(1) == 2 && g.place(3) == 2,
            "(5) 겨루는 둘의 말만 승패를 가른다: 두 짝이 말을 모두 집에 들여도 판은 이어지고, 내 말 둘이 다 들어온 차례에 끝나 우리 편이 1등, 맞수 편이 2등이다");

        // ---- the clocks, and the cap ----
        g = game(6, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        put(g, 0, 0, 1, 2, 3, 4, 5);
        for (int s = 1; s < 4; s++) g.pick[s] = s < 3 ? 1 : 0;
        int t = 0;
        while (g.phase == PickYut.P_THROW) {
            PlayCheck.turn(g);
            t++;
        }
        boolean flat = t == PickYut.THROW_T && g.pick[0] == PickYut.FLAT;
        to(g, PickYut.P_MOVE);
        t = 0;
        while (g.phase == PickYut.P_MOVE) {
            PlayCheck.turn(g);
            t++;
        }
        ok(flat && t == PickYut.MOVE_T && g.at(0, 0) == Yut.CENTRE, "    시간 초과: 가락은 " + PickYut.THROW_T + "틱 뒤 커서에 있던 것(처음에는 배)을 내고, 말은 " + PickYut.MOVE_T + "틱 뒤 봇이 고를 수(지름길로 23)를 둔다");
        g = game(6, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        g.turn = PickYut.CAP - 1;
        put(g, 0, 0, 1, 2, 3);
        put(g, 1, 0, 1, 2, 3, 4);
        cast(g, 1);
        while (!g.over) PlayCheck.turn(g);
        boolean less = g.winner == 1 && g.place(0) == 2 && g.place(3) == 1;
        g = game(6, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        g.turn = PickYut.CAP - 1;
        put(g, 1, 0, Yut.OUT);
        put(g, 0, 0, 1, 2, 3, 4, 5, 21, 22, 23, 28, 29, 20);
        put(g, 0, 1, 1, 2, 3, 4, 5, 21, 22, 23, 28, 29, 20);
        cast(g, 1);
        while (!g.over) PlayCheck.turn(g);
        boolean homeFirst = g.winner == 1;
        g = game(6, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        g.turn = PickYut.CAP - 1;
        cast(g, 1);
        while (!g.over) PlayCheck.turn(g);
        ok(less && homeFirst && g.winner < 0 && g.place(0) == 1 && g.place(1) == 1, "    " + PickYut.CAP + "차례를 채우면 끝난다: 집에 든 말이 많은 쪽, 같으면 남은 길이 짧은 쪽이 이기고(두 걸음 앞선 맞수), 그것도 같으면 비긴다");

        // ---- promises ----
        g = game(7, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_THROW);
        int was = g.pick[2];
        boolean yes = g.pact.ask(0, 2, Pact.offer(Pact.TOGETHER, 1 - was, 0)) == Pact.YES && g.pick[2] == 1 - was && g.offers(0, 2, new int[6]) == 0;
        int p = g.pact.last;
        PlayCheck.key(g, '5', Game.FIRE);
        yes &= g.pact.state[p] == Pact.KEPT && g.pact.kept[2] == 1 && g.pact.trust[0][2] == 1;
        to(g, PickYut.P_THROW);
        ok(yes && g.offers(0, 2, new int[6]) == 2 && g.pact.talks == 1 && g.pact.temper[2] == Pact.LOYAL && g.pact.temper[3] == Pact.LOYAL,
            "    부탁: 짝은 의리형이다. 「" + g.say(Pact.offer(Pact.TOGETHER, 1 - was, 0), -1) + "」 하면 제가 고른 것과 달라도 그 가락을 낸다 (지킨 약속 1번, 믿음 +1). 한 차례에 한 번이고 다음 차례에 다시 할 수 있다");
        // the rival's turn; its piece stands three behind my partner's: a 걸 catches it, and my partner's flat side makes 걸 likelier
        PickYut[] two = new PickYut[2];
        for (int k = 0; k < 2; k++) {
            g = two[k] = game(7, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
            to(g, PickYut.P_THROW);
            put(g, 1, 0, 1);
            put(g, 2, 0, 1, 2, 3, 4);
            cast(g, 1);
            to(g, PickYut.P_THROW);
        }
        ok(two[0].mover == 1 && two[0].risk[0][PickYut.FLAT] == 4 && two[0].risk[0][PickYut.ROUND] == 1 && two[0].pact.ask(0, 2, Pact.offer(Pact.TOGETHER, PickYut.FLAT, 0)) == Pact.NO
            && two[1].pact.ask(0, 2, Pact.offer(Pact.TOGETHER, PickYut.ROUND, 0)) == Pact.YES && two[1].pick[2] == PickYut.ROUND,
            "    거절: 맞수 차례에 내 짝의 말이 맞수 말 세 칸 앞에 있으면, 배를 낼 때 잡힐 길(걸로 그 말이, 윷으로 새 말이 와서 잡는다)이 여덟 가운데 4, 등을 낼 때 1 이다. 짝은 「배 내 줘요」를 거절하고 「등 내 줘요」는 들어준다");
        int kept = 0, broke = 0, opposite = 0, same = 0, lost = 0;
        for (int seed = 1; seed <= 60; seed++) { // a partner that is not 의리형: the frame decides whether it keeps its word, and the game does what the frame says
            g = game(seed, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
            to(g, PickYut.P_THROW);
            g.pact.temper[2] = Pact.FICKLE;
            if (g.pact.ask(0, 2, Pact.offer(Pact.TOGETHER, PickYut.FLAT, 0)) != Pact.YES) continue;
            p = g.pact.last;
            boolean keeps = g.pact.keeps(p, 2);
            if (keeps) kept++;
            else broke++;
            if (keeps && g.pick[2] == PickYut.FLAT) same++;
            if (!keeps && g.pick[2] == PickYut.ROUND) opposite++;
            PlayCheck.key(g, '5', Game.FIRE);
            if (!keeps && g.pact.state[p] == Pact.BROKEN && g.pact.trust[0][2] == -2 && g.pact.broke[2] == 1) lost++;
        }
        ok(kept > 5 && broke > 5 && same == kept && opposite == broke && lost == broke, "    깨기로 한 약속이면 부탁과 반대 가락을 낸다: 짝을 변덕형으로 바꾼 판에서 지킨 " + kept + "번은 부탁한 배를, 깬 " + broke
            + "번은 등을 냈고, 가락이 열리자 깬 약속으로 남아 짝을 보는 내 믿음이 -2 가 됐다");
        String a = talked(21), b = talked(21);
        ok(a.equals(b) && a.indexOf("K") >= 0, "    같은 시드와 같은 키면 약속의 결과가 같다: 차례마다 짝에게 말을 건 스무 차례의 답과 가락과 말의 자리 " + a.substring(0, a.indexOf(' ')));

        // ---- what a bot knows of the sticks ----
        int turns = 0, sameSticks = 0, sameScreen = 0, apart = 0;
        for (int seed = 1; seed <= 30; seed++) {
            PickYut x = game(seed, -1, Game.HARD, Game.HARD, Game.HARD), y = game(seed, -1, Game.HARD, Game.HARD, Game.HARD);
            for (int k = 0; k < 12 && !x.over; k++) {
                plan(x, false);
                plan(y, true); // the rival's stick of this turn is the other one, from before the partners put theirs down
                turns++;
                if (x.pick[2] == y.pick[2] && x.pick[3] == y.pick[3]) sameSticks++;
                if (painted(x).equals(painted(y))) sameScreen++;
                y.pick[1] = x.pick[1];
                PlayCheck.key(x, '5', Game.FIRE);
                PlayCheck.key(y, '5', Game.FIRE);
                while (x.phase == PickYut.P_SHOW && !x.busy) {
                    PlayCheck.turn(x);
                    PlayCheck.turn(y);
                }
                y.pick[1] = 1 - y.pick[1];
                if (!painted(x).equals(painted(y))) apart++;
                y.pick[1] = x.pick[1];
                step(x);
                step(y);
            }
        }
        ok(turns > 300 && sameSticks == turns && sameScreen == turns && apart == turns, "    가락은 열릴 때까지 숨은 값이다: 맞수가 낸 가락을 몰래 뒤집어도 " + turns + "차례 모두 두 짝이 내는 가락이 같고 화면도 글자와 칠까지 같다. 가락이 열린 화면에서는 "
            + apart + "차례 모두 다르다");
        g = game(9, Game.NORMAL, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        to(g, PickYut.P_REST);
        g.mover = 0;
        for (int k = 0; k < 5; k++) g.worth[k] = new int[] {40, -8, 8, 12, 16}[k];
        // r / 800 % 6 is what a 보통 seat draws to look a step further: 800 is a turn it does not, 0 and 1 are turns it does
        String sticks = "" + g.sideSum(0, 800) + g.sideSum(1, 800) + g.stickOf(2, 800) + g.stickOf(3, 800);
        String further = "" + g.sideSum(0, 0) + g.sideSum(1, 0) + g.stickOf(2, 0) + g.stickOf(3, 0) + g.stickOf(3, 1);
        int plainly = 0, beyond = 0;
        for (int r = 0; r < 100800; r++) {
            if (g.sideSum(0, r) == 2 && g.sideSum(1, r) == 0) plainly++;
            if (g.sideSum(0, r) == 0 && g.sideSum(1, r) == 1) beyond++;
        }
        ok(sticks.equals("2010") && plainly == 84000, "    보통의 가락 (모 40, 뒷도 -8, 개 8, 걸 12, 윷 16 인 내 차례)은 여섯 번에 다섯 번 읽힌다 (뽑은 수 100800 가운데 " + plainly
            + "): 차례인 편은 상대 둘을 반반으로 보아 배 둘을 맞추고(뒷도가 없다), 맞수 편은 그럴 줄 알고 배 없이 개로 묶는다. 부탁 없이 혼자 내는 짝도 제 편의 수에서 제 몫을 낸다 (내 짝 배, 맞수 짝 등):" + sticks);
        g.worth[1] = 44; // a piece on the first station: a step back is a round made, the best throw there is
        String round = "" + g.sideSum(1, 800) + g.sideSum(1, 0);
        ok(further.equals("01001") && beyond == 16800 && round.equals("22"), "    보통은 여섯 번에 한 번 한 수 더 본다 (" + beyond + "): 차례인 편은 맞수 편이 배 없이 받아칠 줄 알고 저도 배 없이 모를 노리고, 맞수 편은 배 하나를 노려 그 모를 뒷도로 바꾼다. "
            + "혼자 내는 짝은 저 혼자 뽑아서 그 수에서 제 몫을 낸다 (내 짝 등, 맞수 짝은 배와 등 가운데 하나):" + further + ". 뒷도가 차례인 편에 좋은 수면(44) 맞수 편은 배 하나를 노리지 않고 하던 대로 낸다:" + round);
        g = game(9, Game.HARD, Game.HARD, Game.HARD, Game.HARD);
        int[][] drawn = new int[2][3];
        int flatAlone = 0, lowest = 99, turnsSeen = 0;
        for (int k = 0; k < 40 && !g.over; k++) {
            while (!g.over && !(g.phase == PickYut.P_REST && g.turn == k)) PlayCheck.turn(g);
            lowest = Math.min(lowest, Math.min(g.mix[0][0] + g.mix[0][1] + g.mix[0][2], g.mix[1][0] + g.mix[1][1] + g.mix[1][2]));
            turnsSeen++;
        }
        g = game(9, Game.HARD, Game.HARD, Game.HARD, Game.HARD);
        to(g, PickYut.P_REST);
        g.mover = 0;
        for (int k = 0; k < 5; k++) g.worth[k] = new int[] {40, -8, 8, 12, 16}[k];
        for (int k = 0; k < 3; k++) g.settle(k == 0);
        for (int r = 0; r < 12600; r++) {
            drawn[0][g.sideSum(0, r)]++;
            drawn[1][g.sideSum(1, r)]++;
            flatAlone += g.stickOf(2, r);
        }
        String mixed = g.mix[0][0] + " " + g.mix[0][1] + " " + g.mix[0][2] + " 대 " + g.mix[1][0] + " " + g.mix[1][1] + " " + g.mix[1][2];
        boolean follows = true;
        for (int side = 0; side < 2; side++)
            for (int k = 0; k < 3; k++) follows &= drawn[side][k] == 200 * g.mix[side][k];
        ok(lowest == 63 && turnsSeen == 40 && follows && g.mix[0][1] == 1 && g.mix[0][0] > 5 && g.mix[0][2] > 5 && g.mix[1][0] > 5 && g.mix[1][1] > 5 && g.mix[1][2] == 1
            && flatAlone == 100 * (g.mix[0][1] + 2 * g.mix[0][2]),
            "    어려움의 가락은 읽히지 않는다: 같은 값에서 두 편이 서로의 수를 예순 번 받아친 비율(배 없음, 하나, 둘이 " + mixed + ", 합 63)대로 뽑는다. 차례인 편은 뒷도가 나올 수 있는 배 하나를 버리고 둘과 없음을 섞고, 맞수 편은 없음과 하나를 섞는다. "
                + "혼자 내는 짝은 그 비율에서 제 몫만큼 배를 낸다");
        g.seen[1] = 4;
        g.trace[1] = 15;
        boolean reads = g.readable(1) && !g.readable(0) && g.sideSum(0, 5) == 0 && g.sideSum(0, 60) == 0 && g.stickOf(2, 125) == PickYut.ROUND;
        g.trace[1] = 3;
        ok(reads && !g.readable(1) && g.sideSum(0, 60) == 2, "    어려움은 읽는다: 맞수 편이 지난 네 차례를 모두 보통처럼 냈으면 이번에도 배 없이 받아칠 것으로 보고 배 없이 모를 만든다. 네 차례 가운데 둘뿐이면 읽지 않고 섞어서 뽑는다");

        // ---- the series ----
        int[] hard = {Game.HARD, Game.EASY, Game.HARD, Game.EASY};
        String line = lv(hard) + " 100판: " + series(hard, false, false);
        ok(line.equals(lv(hard) + " 100판: " + series(hard, false, false)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        int[][] more = {{1, 0, 1, 0}, {0, 0, 0, 0}, {1, 1, 1, 1}, {2, 2, 2, 2}, {2, 1, 2, 1}, {1, 2, 1, 2}};
        for (int[] l : more) System.out.println("     " + lv(l) + " 100판: " + series(l, false, false));
        // who moves first: the same level on every seat
        String firsts = "";
        int worst = 0;
        for (int l = 0; l < 3; l++) {
            int[] t2 = tally(new int[] {l, l, l, l}, false, false, 300);
            firsts += (l > 0 ? ", " : "") + Hub.LEVELS[l] + " " + t2[0] + " 대 " + (300 - t2[0] - t2[1]);
            worst = Math.max(worst, Math.abs(2 * t2[0] + t2[1] - 300));
        }
        ok(worst <= 45, "    차례 순서와 대응표가 한쪽 편에 기울지 않는다: 네 자리가 같은 수준일 때 먼저 하는 편 대 나중 편의 승수가 " + firsts + " (300판씩, 차이가 판 수의 15% 안)");
        // what the promises are worth: the same level everywhere, one side never asks
        for (int l = 1; l < 3; l++) {
            int[] lvl = {l, l, l, l};
            int[] both = tally(lvl, false, false), mine = tally(lvl, false, true), theirs = tally(lvl, true, false), neither = tally(lvl, true, true);
            ok(mine[0] - neither[0] > 0 && neither[0] - theirs[0] > 0, "    약속의 값 (" + Hub.LEVELS[l] + " 넷, 100판씩, 먼저 하는 편의 승수): 둘 다 부탁하면 " + both[0] + ", 먼저 하는 편만 부탁하면 " + mine[0] + ", 나중 편만 부탁하면 " + theirs[0] + ", 아무도 안 하면 "
                + neither[0] + " — 부탁하는 쪽이 안 하는 쪽을 상대로 " + (mine[0] - neither[0]) + "판, " + (neither[0] - theirs[0]) + "판을 더 이긴다 (선 약속 " + mine[4] + "번, " + theirs[4] + "번)");
        }
        // how often 어려움 reads 보통: of the turns of 100 games, those on which the 보통 side had shown what plain() says in three of its last four or more
        int[] read = new int[2];
        for (int seed = 1; seed <= 100; seed++) {
            g = game(seed, Game.HARD, Game.NORMAL, Game.HARD, Game.NORMAL);
            for (int seen = -1; !g.over;) {
                PlayCheck.turn(g);
                if (g.phase != PickYut.P_SHOW || g.turn == seen) continue;
                seen = g.turn;
                read[1]++;
                if (g.readable(1)) read[0]++;
            }
        }
        ok(4 * read[0] > 2 * read[1] && 4 * read[0] < 3 * read[1] + read[1] / 2, "    어려움은 보통을 여전히 읽지만 늘 읽지는 못한다: 어려움 편 대 보통 편 100판의 " + read[1] + "차례 가운데 " + read[0] + "차례에서 보통 편이 읽혔다 (절반보다 많고 여덟에 일곱보다 적다)");
        if (bad > 0) System.exit(1);
    }

    /** The bots' sticks of a new turn, with the rival's turned over between its own choice and the partners' if {@code flip}. */
    static void plan(PickYut g, boolean flip) {
        while (g.jobAt < PickYut.J_PARTNERS) PlayCheck.think(g);
        if (flip) g.pick[1] = 1 - g.pick[1];
        while (!PlayCheck.think(g)) {}
        g.busy = false;
    }

    /** From the open sticks to the next turn's first slice of work (not yet done). */
    static void step(PickYut g) {
        while (!g.over && !(g.phase == PickYut.P_PLAN && g.busy)) {
            if (g.phase == PickYut.P_MOVE) PlayCheck.key(g, '5', Game.FIRE);
            else PlayCheck.turn(g);
        }
    }

    /** Twenty turns in which the person asks its partner for a stick by keys (*, 5, then 5 or 8 5) and throws: the answers, the sticks and where the pieces stand. */
    static String talked(long seed) {
        PickYut g = game(seed, -1, Game.NORMAL, Game.NORMAL, Game.NORMAL);
        StringBuffer s = new StringBuffer(), board = new StringBuffer();
        for (int k = 0; k < 20 && !g.over; k++) {
            to(g, PickYut.P_THROW);
            PlayCheck.key(g, '*', 0);
            PlayCheck.key(g, '5', Game.FIRE);
            if (k % 3 == 1) PlayCheck.key(g, '8', Game.DOWN);
            PlayCheck.key(g, '5', Game.FIRE);
            int p = g.pact.np - 1;
            PlayCheck.turn(g);
            PlayCheck.key(g, '#', 0);
            s.append(g.pact.state[p] == Pact.KEPT ? "K" : g.pact.state[p] == Pact.OFF ? "x" : "?").append(g.pick[2]);
            while (!g.over && g.phase != PickYut.P_REST) {
                if (g.phase == PickYut.P_MOVE) PlayCheck.key(g, '#', 0);
                else PlayCheck.turn(g);
            }
        }
        for (int q = 0; q < 4; q++) board.append(' ').append(g.at(q, 0)).append('/').append(g.at(q, 1));
        return s + " " + board;
    }

    static final String PINNED = "어려움(짝 어려움) 대 쉬움(짝 쉬움) 100판: 92승 0무 8패, 차례 평균 57, 백 차례를 채운 판 6, 선 약속 5209번, 뒷도 26% (못 쓴 것 612번)";
}
