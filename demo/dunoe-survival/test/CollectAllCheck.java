/*
 * 몽땅 모으기 (G62): the rules the plan lists, checked on the game itself, what a seat can and cannot know, what a
 * word given is worth, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class CollectAllCheck {
    static int bad;
    static final int P = CollectAll.P, TYPES = CollectAll.TYPES, BLANK = CollectAll.BLANK, CAP = 200000;
    // Hands laid by hand, a row a seat, a digit a kind (연 공 종 북 탈 붓 실 초 꽝). Each is a whole deck: sound() holds them to it.
    /** The person is one 북 short of all seven; the bear has it and collects 연. */
    static final String[] ONE_SHORT = {"200600000", "320100101", "332000000", "033020000", "003032000", "000023300", "000002231", "000000143"};
    /** The person has six of the eight 연. */
    static final String[] EIGHT_KIND = {"600200000", "120300101", "132200000", "033020000", "003032000", "000023300", "000002231", "000000143"};
    /** The person has four of the five 꽝; the bear has the fifth. */
    static final String[] BLANKS = {"220000004", "302200001", "332000000", "033200000", "001331000", "000044000", "000002330", "000000440"};
    /** The person has one of every kind. */
    static final String[] ONE_EACH = {"111111110", "420000002", "332000000", "024200000", "001430000", "000034001", "000002420", "000000242"};

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static CollectAll game(long seed, int me, int others, boolean muted) {
        CollectAll g = new CollectAll();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.mute[0] = muted;
        g.start(seed, b);
        return g;
    }

    static CollectAll game(long seed, int me, int others) {
        return game(seed, me, others, false);
    }

    /** On to the person's next turn (or the end). False if it never came. */
    static boolean toMine(CollectAll g) {
        int n = 0;
        do PlayCheck.turn(g); while (!g.over && (g.busy || g.phase != CollectAll.P_MINE) && n++ < CAP);
        return n < CAP;
    }

    static boolean toEnd(CollectAll g) {
        int n = 0;
        while (!g.over && n++ < CAP) PlayCheck.turn(g);
        return g.over;
    }

    /** The hands as laid, every bot's mind made up afresh from them, and nothing learned yet. */
    static void lay(CollectAll g, String[] rows) {
        for (int s = 0; s < P; s++) {
            for (int k = 0; k < TYPES; k++) g.have[s][k] = rows[s].charAt(k) - '0';
            for (int t = 0; t < P; t++) {
                g.wants[s][t] = g.said[s][t] = -1;
                g.sour[s][t] = 0;
                for (int k = 0; k < TYPES; k++) {
                    g.has[s][t][k] = g.lackAt[s][t][k] = 0;
                    g.lack[s][t][k] = false;
                }
            }
        }
        for (int s = 1; s < P; s++) {
            g.goal[s] = -1;
            g.goal[s] = g.pickGoal(s);
        }
        g.cGive = 0; // the person's cursor: on the first pile of the new hand
        while (g.have[0][g.cGive] == 0) g.cGive++;
        g.cN = 1;
    }

    /** Every seat holds eight cards and every kind is all there: 64 cards. */
    static boolean sound(CollectAll g) {
        boolean all = true;
        for (int s = 0; s < P; s++) {
            int n = 0;
            for (int k = 0; k < TYPES; k++) {
                n += g.have[s][k];
                all &= g.have[s][k] >= 0;
            }
            all &= n == CollectAll.HAND;
        }
        for (int k = 0; k < TYPES; k++) {
            int n = 0;
            for (int s = 0; s < P; s++) n += g.have[s][k];
            all &= n == CollectAll.SIZE[k];
        }
        return all;
    }

    static String hands(CollectAll g) {
        StringBuffer b = new StringBuffer();
        for (int s = 0; s < P; s++) {
            for (int k = 0; k < TYPES; k++) b.append(g.have[s][k]);
            b.append(' ');
        }
        return b.toString().trim();
    }

    static String places(CollectAll g) {
        String s = "";
        for (int i = 0; i < P; i++) s += g.place(i);
        return s;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(CollectAll g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The person's offer by keys: the {@code down}th pile it holds after the first, {@code n} cards, the seat {@code right} after the bear, the kind {@code up} before the one first shown. */
    static void offer(CollectAll g, int down, int n, int right, int up) {
        for (int i = 0; i < down; i++) PlayCheck.key(g, '8', Game.DOWN);
        for (int i = 1; i < n; i++) PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        for (int i = 0; i < right; i++) PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        for (int i = 0; i < up; i++) PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '5', Game.FIRE);
    }

    /** The hands of every seat but {@code keep} (and but the person's, with {@code mine} false) handed round one seat: what each holds is another's. */
    static void shuffleOthers(CollectAll g, int keep, boolean mine) {
        int[] seats = new int[P];
        int n = 0;
        for (int s = mine ? 0 : 1; s < P; s++) if (s != keep) seats[n++] = s;
        int[] first = g.have[seats[0]].clone();
        for (int i = 0; i + 1 < n; i++) System.arraycopy(g.have[seats[i + 1]], 0, g.have[seats[i]], 0, TYPES);
        System.arraycopy(first, 0, g.have[seats[n - 1]], 0, TYPES);
    }

    /** A round of 보통 in which the person passes every turn, stopped on the person's turn after {@code laps} times round. */
    static CollectAll passing(long seed, int laps) {
        CollectAll g = game(seed, -1, Game.NORMAL);
        while (toMine(g) && !g.over && g.turnNo / P < laps) PlayCheck.key(g, '1', 0);
        return g;
    }

    static int[] tally = new int[8];

    static String series(int me, int others, boolean muted) {
        int first = 0, places = 0, all = 0, blanks = 0, laps = 0, swaps = 0, offers = 0, told = 0, lies = 0;
        boolean whole = true, ends = true;
        for (int seed = 1; seed <= 100; seed++) {
            CollectAll g = game(seed, me, others, muted);
            int n = 0;
            while (!g.over && n++ < CAP) {
                PlayCheck.turn(g);
                if (seed <= 10) whole &= sound(g);
            }
            whole &= sound(g);
            boolean someone = false, blank = false;
            for (int s = 0; s < P; s++) {
                someone |= g.done[s];
                blank |= g.done[s] && g.have[s][BLANK] == CollectAll.SIZE[BLANK];
            }
            ends &= g.over && (g.ended == CollectAll.E_ALL ? someone && g.turnNo < CollectAll.TURNS : g.ended == CollectAll.E_LAPS && !someone && g.turnNo == CollectAll.TURNS);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            if (someone) all++;
            if (blank) blanks++;
            laps += Math.min(g.turnNo / P + 1, CollectAll.LAPS);
            swaps += g.swaps;
            for (int i = 1; i < 4; i++) offers += g.tally[i];
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.told[p] >= 0) told++;
                if (g.pact.told[p] >= 0 && g.pact.state[p] == Pact.BROKEN) lies++;
            }
        }
        tally[0] = first;
        tally[1] = places;
        tally[2] = whole ? 1 : 0;
        tally[3] = ends ? 1 : 0;
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 일곱 100판" + (muted ? " (말 없이)" : "") + ": 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 몽땅 모아 끝난 판 "
            + all + " (꽝으로 " + blanks + "), 평균 " + laps / 100 + "." + laps % 100 / 10 + "바퀴, 내민 것 " + offers + "번 가운데 바꾼 것 " + swaps + "번, 들은 말 " + told + "마디 가운데 거짓으로 드러난 것 " + lies;
    }

    /** A whole round with the person's keys on every turn: a word asked for, then an offer. Everything the promises came to, and the hands. */
    static String scripted(long seed) {
        CollectAll g = game(seed, -1, Game.NORMAL);
        int turns = 0;
        while (toMine(g) && !g.over && turns++ < 20) {
            PlayCheck.key(g, '*', 0);
            for (int i = 0; i < turns % 7; i++) PlayCheck.key(g, '6', Game.RIGHT);
            PlayCheck.key(g, '5', Game.FIRE);
            PlayCheck.key(g, '5', Game.FIRE);
            offer(g, turns % 3, 1, turns % 7, turns % 5);
        }
        toEnd(g);
        Pact p = g.pact;
        StringBuffer b = new StringBuffer(g.over ? "" : "안 끝남 ");
        b.append(p.np).append(':');
        for (int i = 0; i < p.np; i++) b.append(p.from[i]).append('>').append(p.to[i]).append(' ').append(p.state[i]).append(' ').append(p.told[i]).append(' ').append(p.roll[i]).append(',');
        for (int s = 0; s < P; s++) for (int t = 0; t < P; t++) b.append(p.trust[s][t]);
        for (int s = 0; s < P; s++) b.append(' ').append(p.kept[s]).append('/').append(p.broke[s]);
        return b.append(' ').append(hands(g)).append(' ').append(g.turnNo).toString();
    }

    public static void main(String[] args) {
        // ---- (1) the same number both ways, (2) all of a kind ends the round at once ----
        CollectAll g = game(7, -1, Game.EASY);
        boolean came = toMine(g);
        lay(g, ONE_SHORT);
        boolean laid = sound(g);
        for (int i = 0; i < 12; i++) PlayCheck.key(g, '6', Game.RIGHT); // more than it holds cannot be held out: the count goes round within the pile
        boolean within = g.cN >= 1 && g.cN <= g.have[0][g.cGive];
        while (g.cN != 1) PlayCheck.key(g, '6', Game.RIGHT);
        int turn = g.turnNo, swapped = g.pub[0] + g.pub[1];
        offer(g, 0, 1, 0, 6); // one 연 to the bear for one 북
        ok(came && laid && within && g.oRes == CollectAll.R_YES && hands(g).equals("100700000 420000101 332000000 033020000 003032000 000023300 000002231 000000143") && g.pub[0] + g.pub[1] == swapped + 2 && sound(g),
            "(1) 같은 장수만: 가진 것보다 많이는 못 내밀고, 연 한 장을 주고 북 한 장을 받으면 두 사람의 그 두 가지만 한 장씩 바뀐다: " + hands(g));
        boolean atOnce = g.done[0] && !g.over && g.phase == CollectAll.P_SHOW;
        int ticks = 0;
        while (!g.over && ticks++ < 100) PlayCheck.turn(g);
        ok(atOnce && g.over && ticks == CollectAll.END_T && g.turnNo == turn && g.ended == CollectAll.E_ALL && g.place(0) == 1 && g.table.said(0).equals("북7장"),
            "(2) 다 모으면 바로 끝: 일곱 장짜리 북을 일곱 장째 받는 순간 몽땅 모은 것이고, 다음 차례 없이 " + ticks + "틱 뒤 판이 끝나 내가 1등이다");
        ok(places(g).equals("12333378"), "(3) 한 가지를 모아 끝나면 꽝이 가장 많은 자리(꽝 석 장)가 꼴찌다. 사이는 한 가지를 많이 가진 순, 같으면 꽝이 적은 쪽: " + places(g));

        g = game(7, -1, Game.EASY);
        toMine(g);
        lay(g, EIGHT_KIND);
        turn = g.turnNo;
        offer(g, 1, 1, 0, 0); // one 북 to the bear for one 연: seven of the eight
        boolean seven = sound(g) && g.oRes == CollectAll.R_YES && g.have[0][0] == 7 && !g.done[0];
        for (int i = 0; i < 40 && !g.over; i++) PlayCheck.turn(g);
        ok(seven && !g.over && g.turnNo > turn, "(2) 여덟 장짜리 연은 일곱 장으로는 다 모은 것이 아니다: 판이 이어진다");

        g = game(7, -1, Game.EASY);
        toMine(g);
        lay(g, BLANKS);
        offer(g, 0, 1, 0, 1); // one 연 to the bear for its 꽝: all five
        boolean five = sound(g) && g.oRes == CollectAll.R_YES && g.have[0][BLANK] == 5 && g.done[0];
        ticks = 0;
        while (!g.over && ticks++ < 100) PlayCheck.turn(g);
        ok(five && g.over && g.place(0) == 1 && places(g).equals("12558252"),
            "(2)(3) 꽝 다섯 장을 몽땅 모아도 1등으로 끝나고, 그때는 가진 가짓수가 가장 많은 자리(네 가지)가 꼴찌다: " + places(g));

        g = game(7, -1, Game.EASY);
        toMine(g);
        lay(g, ONE_SHORT);
        String before = hands(g);
        offer(g, 0, 1, 1, 6); // the rabbit has no 북
        ok(g.oRes == CollectAll.R_LACK && hands(g).equals(before) && g.lack[0][2][3] && g.pub[0] == 0, "(1) 달라는 장수만큼 없는 자리는 「그만큼 없어요」라고 하고 카드는 그대로다");

        // ---- (4) 64 cards, (5) fifteen times round ----
        String pinned = series(Game.HARD, Game.NORMAL, false);
        ok(tally[2] == 1, "(4) 카드 64장 보존: 봇 100판 내내 자리마다 여덟 장이고 가지마다 제 장수다 (열 판은 틱마다, 나머지는 끝에서)");
        ok(tally[3] == 1, "(5) 봇 100판: 누가 몽땅 모아 끝난 판은 120차례 전에 끝났고, 아무도 못 모은 판은 딱 열다섯 바퀴(120차례)에 끝났다");
        CollectAll laps = null;
        for (int seed = 1; seed <= 60 && laps == null; seed++) {
            CollectAll t = game(seed, Game.EASY, Game.EASY);
            if (toEnd(t) && t.ended == CollectAll.E_LAPS) laps = t;
        }
        boolean ran = laps != null && laps.turnNo == CollectAll.TURNS;
        if (ran) lay(laps, ONE_SHORT);
        ok(ran && places(laps).equals("17333372"), "(5) 열다섯 바퀴 뒤에는 한 가지를 가장 많이 가진 순이고(꽝은 가지가 아니다), 같으면 꽝이 적은 쪽이 앞이다. 이때는 꽝이 가장 많아도 꼴찌가 아니다: "
            + (ran ? places(laps) : "끝까지 간 판 없음"));

        // ---- out of time ----
        g = game(5, -1, Game.NORMAL);
        toMine(g);
        before = hands(g);
        turn = g.turnNo;
        ticks = 0;
        while (g.phase == CollectAll.P_MINE && ticks < 1000) {
            PlayCheck.turn(g);
            ticks++;
        }
        ok(ticks == CollectAll.MINE_T && g.oRes == CollectAll.R_PASS && hands(g).equals(before) && g.turnNo == turn, "    시간 초과: 내 차례 " + CollectAll.MINE_T + "틱이 지나면 아무것도 안 내밀고 넘어간다");

        // ---- what is hidden ----
        int compared = 0, moved = 0;
        boolean blind = true;
        for (int seed = 1; seed <= 6; seed++) {
            CollectAll a = passing(seed, 3);
            for (int s = 1; s < P && !a.over; s++) {
                CollectAll b = passing(seed, 3);
                shuffleOthers(b, s, true);
                for (int t = 0; t < P; t++) if (t != s && !java.util.Arrays.equals(a.have[t], b.have[t])) moved++;
                blind &= a.pickGoal(s) == b.pickGoal(s);
                for (int r = 0; r < 1000; r += 37, compared++) blind &= a.offerOf(s, r) == b.offerOf(s, r);
                for (int f = 0; f < P; f++)
                    for (int x = 0; f != s && x < TYPES; x++)
                        for (int y = 0; y < TYPES; y++)
                            for (int n = 1; x != y && n <= 2; n++, compared++) blind &= a.answer(s, f, x, y, n, 50) == b.answer(s, f, x, y, n, 50);
            }
        }
        ok(blind && moved > 200, "    정보 구조: 남의 손은 숨은 값이다. 한 봇만 빼고 모든 자리의 손을 옆 자리 것으로 돌려도(바뀐 손 " + moved + "개) 그 봇이 모으는 것, 내미는 것, 받을지 말지가 같다 (견준 판단 "
            + compared + "개). 봇은 제 손, 제가 겪은 거래와 들은 말, 바꾼 장수만 읽는다");
        boolean samePaint = true;
        int screens = 0;
        for (int seed = 1; seed <= 6; seed++) {
            CollectAll a = passing(seed, 2), b = passing(seed, 2);
            if (a.over) continue;
            shuffleOthers(b, -1, false);
            samePaint &= painted(a).equals(painted(b)); // my turn: my own hand and nothing of anyone else's
            screens++;
            PlayCheck.key(a, '1', 0);
            b = passing(seed, 2);
            PlayCheck.key(b, '1', 0);
            for (int seen = 0, n = 0; seen < 4 && !a.over && n < 400; n++) { // the next offers between two others: held out, then answered
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                if (a.busy || a.oFrom <= 0 || a.oTo <= 0 || a.phase != CollectAll.P_OFFER && a.phase != CollectAll.P_SHOW || a.wait != 2) continue;
                int give = b.oGive, get = b.oGet;
                b.oGive = (give + 3) % TYPES; // other cards altogether
                b.oGet = (get + 5) % TYPES;
                samePaint &= painted(a).equals(painted(b)) && painted(a).indexOf(a.oN + "장씩") >= 0;
                b.oGive = give;
                b.oGet = get;
                seen++;
                screens++;
            }
        }
        ok(samePaint && screens >= 20, "    정보 구조: 내 화면에 남의 카드가 없다. 봇들의 손을 돌려도 내 차례 화면이 같고, 남들끼리 내밀고 바꾸는 화면은 무슨 카드였든 글자와 칠까지 같다 (누가 누구와 몇 장인지만, 화면 "
            + screens + "장)");

        // ---- what a word is worth ----
        g = game(11, -1, Game.NORMAL);
        toMine(g);
        lay(g, ONE_EACH);
        Pact p = g.pact;
        for (int s = 0; s < P; s++) for (int t = 0; t < P; t++) p.trust[s][t] = 0;
        p.temper[3] = Pact.LOYAL;
        p.temper[4] = Pact.CALC;
        p.temper[5] = Pact.CALC;
        g.wants[4][0] = g.goal[4]; // the fox believes the person is after what it collects
        boolean yes = p.ask(0, 3, Pact.offer(Pact.TELL, 0, 0)) == Pact.YES;
        int p3 = p.last;
        yes &= p.ask(0, 4, Pact.offer(Pact.TELL, 0, 0)) == Pact.YES;
        int p4 = p.last;
        yes &= p.ask(0, 5, Pact.offer(Pact.TELL, 0, 0)) == Pact.YES;
        int p5 = p.last, said4 = p.told[p4];
        ok(yes && g.goal[3] == 2 && g.goal[4] == 3 && p.told[p3] == 2 && g.heard[3] == 2 && said4 != 3 && said4 >= 0 && said4 < CollectAll.KINDS && g.heard[4] == said4 && p.told[p5] == g.goal[5],
            "    약속의 뜻: 말을 지키는 자리(의리형 고양이, 나를 맞수로 안 보는 계산형 펭귄)는 「뭘 모아요」에 제가 모으는 것을 말하고, 지키지 않기로 한 자리(나를 같은 것을 모으는 맞수로 보는 계산형 여우)는 다른 것을 말한다: 고양이 "
                + CollectAll.NAME[p.told[p3]] + ", 여우 " + CollectAll.NAME[said4] + " (정말은 " + CollectAll.NAME[g.goal[4]] + ")");
        g.wants[4][0] = -1;
        for (int s = 3; s <= 4; s++) { // the two will come to the person for their kind: everyone else has told them they have none
            for (int k = 0; k < TYPES; k++) {
                g.has[s][0][k] = 1;
                for (int t = 1; t < P; t++) g.lack[s][t][k] = true;
            }
        }
        PlayCheck.key(g, '1', 0);
        int asked3 = -1, asked4 = -1, waited = -1;
        for (int n = 0; n < 4000 && !g.over && (p.state[p3] == Pact.LIVE || p.state[p4] == Pact.LIVE || g.phase != CollectAll.P_SHOW); n++) {
            if (g.phase == CollectAll.P_MINE) PlayCheck.key(g, '1', 0);
            if (g.phase == CollectAll.P_ASKME) {
                if (g.oFrom == 3) asked3 = g.oGet;
                if (g.oFrom == 4) asked4 = g.oGet;
                if (waited < 0) { // the first is left to run out of time, the others are turned down by key
                    waited = 0;
                    while (g.phase == CollectAll.P_ASKME && waited < 1000) {
                        PlayCheck.turn(g);
                        waited++;
                    }
                    if (g.oRes != CollectAll.R_NO) waited = -2;
                    continue;
                }
                PlayCheck.key(g, '1', 0);
            }
            PlayCheck.turn(g);
        }
        ok(asked3 == 2 && p.state[p3] == Pact.KEPT && p.trust[0][3] == 1 && !g.lied[3] && asked4 == 3 && p.state[p4] == Pact.BROKEN && p.trust[0][4] == -2 && g.lied[4] && sound(g),
            "    약속의 뜻: 그 자리가 나한테 카드를 달라고 내밀 때 말이 가려진다. 고양이는 말한 종을 달라고 해서 지킨 약속(내 믿음 +1), 여우는 말한 것과 다른 북을 달라고 해서 들킨 거짓말(내 믿음 -2, 화면에 거짓말 표시)");
        ok(waited == CollectAll.ASK_T, "    시간 초과: 봇이 내게 내민 것은 " + CollectAll.ASK_T + "틱 안에 답하지 않으면 거절이다");
        g = game(11, -1, Game.NORMAL);
        toMine(g);
        lay(g, ONE_SHORT);
        p = g.pact;
        p.temper[1] = Pact.CALC;
        p.grudge[1][0] = false;
        p.trust[1][0] = 0;
        int trusted = g.answer(1, 0, 0, 3, 1, 50);
        p.trust[1][0] = -2;
        int doubted = g.answer(1, 0, 0, 3, 1, 50);
        p.trust[1][0] = 0;
        p.grudge[1][0] = true;
        ok(trusted == CollectAll.R_YES && doubted == CollectAll.R_NO && g.answer(1, 0, 0, 3, 1, 50) == CollectAll.R_NO && g.answer(1, 0, 3, 0, 1, 50) == CollectAll.R_NO,
            "    믿음이 거래를 가른다: 제가 모으는 것을 주겠다는 제안도 믿음이 -2 인 자리나 원한을 산 자리의 것이면 받지 않는다 (믿음 0 이면 받는다). 제가 모으는 것은 누구에게도 내주지 않는다");
        String once = scripted(21);
        ok(once.equals(scripted(21)) && !once.startsWith("안 끝남") && once.indexOf("0>") >= 0, "    같은 시드 같은 키면 약속의 결과가 같다 (물은 말, 들은 답, 믿음, 지킨 수와 깬 수, 끝난 손까지)");

        // ---- the bots ----
        ok(pinned.equals(series(Game.HARD, Game.NORMAL, false)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(pinned.equals(PINNED), "    봇 100판이 빌드마다 같다: " + pinned);
        String with = series(Game.NORMAL, Game.NORMAL, false);
        int first = tally[0], place = tally[1];
        String without = series(Game.NORMAL, Game.NORMAL, true);
        int d = place - tally[1];
        System.out.println("     " + with);
        System.out.println("     " + without);
        System.out.println("     약속 있음 대 없음 (보통 하나와 보통 일곱, 같은 시드 100판): 1등 " + first + "번 대 " + tally[0] + "번 (차 " + (first - tally[0]) + "), 평균 등수 " + place / 100 + "." + place % 100 / 10 + place % 10 + " 대 "
            + tally[1] / 100 + "." + tally[1] % 100 / 10 + tally[1] % 10 + " (차 " + (d < 0 ? "-" : "+") + Math.abs(d) / 100 + "." + Math.abs(d) % 100 / 10 + Math.abs(d) % 10 + ")");
        System.out.println("     " + series(Game.EASY, Game.EASY, false));
        System.out.println("     " + series(Game.NORMAL, Game.EASY, false));
        System.out.println("     " + series(Game.HARD, Game.EASY, false));
        System.out.println("     " + series(Game.EASY, Game.NORMAL, false));
        System.out.println("     " + series(Game.HARD, Game.HARD, false));
        System.out.println("     " + series(Game.HARD, Game.HARD, true));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 보통 일곱 100판: 1등 24번, 평균 3.44등, 몽땅 모아 끝난 판 76 (꽝으로 1), 평균 9.6바퀴, 내민 것 7314번 가운데 바꾼 것 1370번, 들은 말 2862마디 가운데 거짓으로 드러난 것 575";
}
