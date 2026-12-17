/*
 * 보석 바꿔치기 (G14): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class GemSwapCheck {
    static int bad;
    static final int P = GemSwap.P, GUEST = GemSwap.GUEST, DISCARD = GemSwap.DISCARD;
    /** Cards by name: 다이아 5 6, 금 4 5, 은 2 3 4, 동 1 1 2 2, the bombs. */
    static final int D5 = 0, D6 = 1, G4 = 2, G5 = 3, S2 = 4, S3 = 5, S4 = 6, C1 = 7, C1B = 8, C2 = 9, C2B = 10, B6 = 11, B4 = 12;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static GemSwap game(long seed, int me, int others) {
        GemSwap g = new GemSwap();
        int[] b = new int[P];
        for (int s = 0; s < P; s++) b[s] = s == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** A game with the person at seat 0, played on to the person's first turn. */
    static GemSwap myTurn(long seed) {
        GemSwap g = game(seed, -1, Game.EASY);
        while (g.phase != GemSwap.P_TURN || g.actor != 0) PlayCheck.turn(g);
        return g;
    }

    /** Moves card c to spot x by exchanging it with whatever lies there; the seats concerned look at their cards again. */
    static void put(GemSwap g, int c, int x) {
        int from = 0;
        while (g.at[from] != c) from++;
        g.at[from] = g.at[x];
        g.at[x] = c;
        for (int s = 0; s < P; s++) for (int i = 0; i < GemSwap.SPOTS; i++) g.know[s][i] = i == s ? g.at[i] : -1;
    }

    static String cards(GemSwap g) {
        String s = "";
        for (int x = 0; x < GemSwap.SPOTS; x++) s += (x > 0 ? " " : "") + g.at[x];
        return s;
    }

    static int[] layout(int g1, int g2, int g3) {
        int[] at = new int[GemSwap.SPOTS];
        at[GUEST] = g1;
        at[GUEST + 1] = g2;
        at[GUEST + 2] = g3;
        return at;
    }

    static String series(int me, int others) {
        int first = 0, places = 0, points = 0, ticks = 0, longest = 0;
        for (int seed = 1; seed <= 100; seed++) {
            GemSwap g = game(seed, me, others);
            int t = 0;
            for (; !g.over; t++) PlayCheck.turn(g);
            ticks += t;
            longest = Math.max(longest, t);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            points += g.score();
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여덟 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10
            + "등, 평균 " + GemSwap.say(points / 100) + "점 (한 판에 " + ticks / 100 + "틱, 가장 길게 " + longest + "틱)";
    }

    public static void main(String[] args) {
        // (1) A gem counts its number times the guest cards of its kind.
        ok(GemSwap.worth(S4, layout(S2, S3, C1)) == 8 && GemSwap.worth(C2, layout(C1, C1B, C2B)) == 6 && GemSwap.worth(G5, layout(G4, S2, C1)) == 5,
            "(1) 손님 동종 개수 곱: 손님이 은 2, 은 3, 동 1 이면 은 4 는 8점, 손님이 동 셋이면 동 2 는 6점, 금 하나면 금 5 는 5점");
        ok(GemSwap.worth(D6, layout(S2, S3, C1)) == 0 && GemSwap.worth(D6, layout(D5, S3, C1)) == 6,
            "(1) 같은 종류가 없으면 0점: 다이아 6 은 손님에 다이아가 없으면 0점, 다이아 5 가 있으면 6점");
        ok(GemSwap.worth(B6, layout(S2, S3, C1)) == -6 && GemSwap.worth(B4, layout(D5, D6, G4)) == -4, "(1) 폭탄은 손님과 상관없이 빼기 6, 빼기 4");

        // (2) A bomb is only swapped with a person.
        GemSwap g = myTurn(3);
        put(g, B6, 0);
        String before = cards(g);
        g.swap(0, GUEST + 1);
        g.swap(0, DISCARD);
        ok(g.phase == GemSwap.P_TURN && g.actor == 0 && cards(g).equals(before), "(2) 폭탄 교환 제한: 폭탄을 쥐고 손님 카드, 버림 카드와 바꾸려 하면 아무 일도 없다");
        boolean seatsOnly = true;
        for (int i = 0; i < 30; i++) {
            PlayCheck.key(g, '6', Game.RIGHT);
            seatsOnly &= g.cur >= 1 && g.cur < P;
        }
        ok(seatsOnly, "(2) 폭탄을 쥐면 커서가 사람 자리 여덟 곳만 돈다");
        g.swap(0, 5);
        ok(g.phase == GemSwap.P_SHOW && g.at[5] == B6 && g.at[0] != B6, "(2) 폭탄을 쥐고 사람과는 바꿀 수 있다: 5번 자리로 폭탄이 간다");
        g = myTurn(3);
        put(g, B4, 0);
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '8', Game.DOWN); // looking at a guest card, the cursor is in the middle when the clock runs out
        for (int i = 0; i < GemSwap.TURN_T; i++) PlayCheck.turn(g);
        ok(g.phase != GemSwap.P_TURN && g.lastA == 0 && g.lastX == 1 && g.at[1] == B4, "(2) 폭탄을 쥐고 시간이 다 되면 옆 사람(1번 자리)과 바꾼다");
        g = myTurn(3);
        put(g, S4, 0);
        g.swap(0, GUEST + 1);
        ok(g.phase == GemSwap.P_SHOW && g.at[GUEST + 1] == S4, "(2) 보석은 손님 카드와 바꿀 수 있다");
        boolean bombsSeated = true;
        for (int seed = 1; seed <= 300; seed++) {
            GemSwap d = game(seed, Game.EASY, Game.EASY);
            for (int x = GUEST; x <= DISCARD; x++) bombsSeated &= d.at[x] < GemSwap.GEMS;
        }
        ok(bombsSeated, "(2) 처음 나눌 때 폭탄은 사람에게만 간다: 300판의 손님 카드와 버림 카드에 폭탄이 없다");

        // (3) A seat whose bomb someone else takes gets 3 points.
        g = myTurn(5);
        put(g, S4, 0);
        put(g, B6, 4);
        g.swap(0, 4);
        boolean taken = g.bonus[4] == 3 && g.bonus[0] == 0 && g.at[0] == B6;
        while (g.phase != GemSwap.P_OPEN2) PlayCheck.turn(g);
        boolean counted = true;
        for (int s = 0; s < P; s++) counted &= g.gain[s] == GemSwap.worth(g.at[s], g.at) + g.bonus[s] && g.total[s] == g.gain[s];
        ok(taken && counted && g.bonus[4] >= 3, "(3) +3 보너스: 내가 4번 자리의 폭탄을 가져오면 4번 자리가 3점을 받고(나는 0), 판 끝 점수에 더해진다 (4번 자리 이번 판 "
            + g.gain[4] + "점, 그중 덤 " + g.bonus[4] + ")");
        g = myTurn(5);
        put(g, B6, 0);
        g.swap(0, 4);
        boolean none = g.at[4] == B6;
        for (int s = 0; s < P; s++) none &= g.bonus[s] == 0;
        ok(none, "(3) 내 폭탄을 내가 넘기면 아무도 덤을 받지 않는다");

        // (4) Clockwise from the lead once, then back: the lead is first and last.
        String order = "";
        for (int t = 0; t < GemSwap.TURNS; t++) order += GemSwap.seatAt(2, t);
        ok(order.equals("234567801108765432"), "(4) 두 바퀴 순서: 선이 2번이면 " + order);
        g = game(7, Game.EASY, Game.EASY);
        int lead = g.lead, n = 0;
        boolean inOrder = true;
        String seen = "";
        while (g.phase != GemSwap.P_OPEN) {
            boolean turn = g.phase == GemSwap.P_TURN;
            int actor = g.actor;
            PlayCheck.turn(g);
            if (turn && g.phase == GemSwap.P_SHOW) {
                inOrder &= actor == GemSwap.seatAt(lead, n++) && g.lastA == actor;
                seen += actor;
            }
        }
        ok(inOrder && n == 18 && seen.charAt(0) == '0' + lead && seen.charAt(17) == '0' + lead, "(4) 봇 아홉의 한 판: 18번 바꾸고 선(" + lead + "번)이 처음과 끝이다 " + seen);
        int[] at = layout(S2, S3, C1);
        at[3] = B4;
        at[6] = B6;
        boolean nextLead = GemSwap.nextLead(at, 1) == 6;
        at[6] = D5;
        nextLead &= GemSwap.nextLead(at, 1) == 3;
        at[3] = D6;
        ok(nextLead && GemSwap.nextLead(at, 1) == 1, "    다음 선: 빼기 6 을 쥔 자리, 없으면 빼기 4 를 쥔 자리, 그것도 없으면 그대로");

        // (5) A seat's final score is its sum times the linked seat's.
        int[] total = {3, -2, 4, -5, 0, 7, 1, 2, 6}, link = {2, 3, 5, 1, 0, 4, 7, 8, 6};
        ok(GemSwap.product(total, link, 0) == 12 && GemSwap.product(total, link, 1) == 10 && GemSwap.product(total, link, 3) == 10
            && GemSwap.product(total, link, 2) == 28 && GemSwap.product(total, link, 5) == 0,
            "(5) 고리 연결 곱: 3 x 4 = 12, 빼기 2 x 빼기 5 = 10 (둘 다 0 보다 작으면 곱은 0 보다 크다), 7 x 0 = 0");
        total[3] = 5;
        ok(GemSwap.product(total, link, 1) == -10, "(5) 한쪽만 0 보다 작으면 곱도 0 보다 작다: 빼기 2 x 5 = 빼기 10");
        boolean ring = true, places = true, truth = true;
        for (int seed = 1; seed <= 100; seed++) {
            g = game(seed, Game.NORMAL, Game.NORMAL);
            int s = 0, len = 0;
            do {
                s = g.link[s];
                len++;
            } while (s != 0 && len < 20);
            ring &= len == P;
            while (!g.over) {
                PlayCheck.turn(g);
                // What a seat knows of a spot is never wrong.
                for (int o = 0; o < P; o++) for (int x = 0; x < GemSwap.SPOTS; x++) truth &= g.know[o][x] < 0 || g.know[o][x] == g.at[x];
            }
            for (int a = 0; a < P; a++) {
                int above = 1, mine = g.total[a] * g.total[g.link[a]];
                for (int b = 0; b < P; b++) {
                    int v = g.total[b] * g.total[g.link[b]];
                    if (v > mine || v == mine && g.total[b] > g.total[a]) above++;
                }
                places &= g.place(a) == above;
                places &= g.note(a).equals(GemSwap.say(g.total[a] * g.total[g.link[a]]) + "점");
            }
        }
        ok(ring, "(5) 짝은 아홉 자리를 모두 도는 고리 하나다: 100판");
        ok(places, "(5) 순위와 결과 줄은 곱한 점수로 정한다: 100판");
        ok(truth, "    자리가 아는 카드는 늘 맞다: 보통 봇 아홉 100판의 모든 틱");

        // A seat whose card was swapped away does not know its new card until its turn.
        g = myTurn(11);
        put(g, S4, 0);
        int theirs = g.at[4];
        g.swap(0, 4);
        boolean dark = g.know[4][4] < 0 && g.know[4][0] == theirs && g.know[0][0] == theirs && g.know[0][4] == S4;
        while (g.phase != GemSwap.P_TURN || g.actor != 4) PlayCheck.turn(g);
        ok(dark && g.know[4][4] == g.at[4], "    남이 바꿔 간 자리는 제 차례가 올 때까지 새 카드를 모른다 (제 옛 카드가 어디로 갔는지는 안다)");
        g = myTurn(11);
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean looked = g.peeked[0] && g.know[0][GUEST] == g.at[GUEST] && g.phase == GemSwap.P_TURN;
        PlayCheck.key(g, '*', 0);
        ok(looked && !g.peeking, "    엿보기는 한 판에 한 번: 손님 카드 한 장을 보고 나면 다시 엿볼 수 없다");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 여덟 100판: 1등 15번, 평균 4.40등, 평균 19점 (한 판에 948틱, 가장 길게 948틱)";
}
