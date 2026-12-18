/*
 * 비밀 규칙 시세판 (G16): the rules the plan lists, checked on the game itself, and 100 seeded
 * games of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class SecretTickerCheck {
    static int bad;
    static final int P = SecretTicker.P, N = SecretTicker.N;
    static int lowest, highest;
    static boolean kept;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A table where nobody is a bot: every seat trades only when the check says so. */
    static SecretTicker table(long seed) {
        SecretTicker g = new SecretTicker();
        g.start(seed, new int[] {-1, -1, -1, -1, -1, -1, -1, -1});
        return g;
    }

    static SecretTicker bots(long seed, int me, int others) {
        SecretTicker g = new SecretTicker();
        g.start(seed, new int[] {me, others, others, others, others, others, others, others});
        return g;
    }

    /** On to the trading of round r. */
    static void until(SecretTicker g, int r) {
        while (!g.over && !(g.round == r && g.phase == SecretTicker.P_TRADE && !g.busy)) {
            if (g.phase == SecretTicker.P_TRADE && !g.busy) g.close();
            PlayCheck.turn(g);
        }
    }

    /** Closes the round being traded and goes on to the next one's trading. */
    static void next(SecretTicker g) {
        until(g, g.round + 1);
    }

    static int stockOf(SecretTicker g, int kind) {
        for (int s = 0; s < N; s++) if (g.kind[s] == kind) return s;
        return -1;
    }

    /** A table whose stock of {@code kind} has the given numbers, at the first round's trading. */
    static SecretTicker with(int kind, int a, int b, int c) {
        SecretTicker g = table(7);
        int s = stockOf(g, kind);
        g.par[s][0] = a;
        g.par[s][1] = b;
        g.par[s][2] = c;
        until(g, 1);
        return g;
    }

    /** One step of a game, with what must hold across any step: money only changes hands for shares at the round's price. */
    static void step(SecretTicker g) {
        int[] cash = (int[]) g.cash.clone(), price = (int[]) g.price.clone();
        int[][] hold = new int[P][];
        for (int i = 0; i < P; i++) hold[i] = (int[]) g.hold[i].clone();
        PlayCheck.turn(g);
        for (int i = 0; i < P; i++) {
            int d = g.cash[i] - cash[i];
            for (int s = 0; s < N; s++) d += (g.hold[i][s] - hold[i][s]) * price[s];
            kept &= d == 0 && g.cash[i] >= 0;
        }
        for (int s = 0; s < N; s++) {
            int all = 0;
            for (int i = 0; i < P; i++) {
                all += g.hold[i][s];
                kept &= g.hold[i][s] >= 0 && g.hold[i][s] <= SecretTicker.MOST;
            }
            kept &= all == g.held[s];
            lowest = Math.min(lowest, g.price[s]);
            highest = Math.max(highest, g.price[s]);
        }
    }

    static String series(int me, int others) {
        int first = 0, places = 0, cards = 0;
        long assets = 0, table = 0;
        for (int seed = 1; seed <= 100; seed++) {
            SecretTicker g = bots(seed, me, others);
            while (!g.over) step(g);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            assets += g.worth(0, true);
            for (int i = 0; i < P; i++) {
                table += g.worth(i, true);
                if (g.carded[i]) cards++;
            }
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 일곱 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 자산 평균 "
            + SecretTicker.comma((int) (assets / 100)) + " (자리 평균 " + SecretTicker.comma((int) (table / 800)) + "), 비밀 카드 " + cards + "장";
    }

    public static void main(String[] args) {
        // (1) Each kind of rule, by hand.
        ok(SecretTicker.byVolume(10000, 6, 6, 8, 4) == 10800 && SecretTicker.byVolume(10000, 5, 6, 8, 4) == 9600,
            "(1) 거래량 규칙: 6주 이상이면 8% 오르는 종목이 6주 거래에 10000 → 10800, 5주 거래에 4% 내려 9600");
        ok(SecretTicker.byHoldings(10000, 0, 8, 3) == 10800 && SecretTicker.byHoldings(10000, 24, 8, 3) == 10000 && SecretTicker.byHoldings(10000, 30, 8, 3) == 9800
            && SecretTicker.byHoldings(10000, 300, 8, 3) == 8500, "(1) 보유량 규칙: 3주마다 1%씩 깎이는 8% 종목이 0주에 10800, 24주에 10000, 30주에 9800, 300주에도 15% 까지만 내려 8500");
        ok(SecretTicker.byParity(10000, 2, 10, 6) == 11000 && SecretTicker.byParity(10000, 3, 10, 6) == 9400, "(1) 짝홀 규칙: 2판 뒤 10% 올라 11000, 3판 뒤 6% 내려 9400");
        ok(SecretTicker.byFollow(10000, 10000, 11000, 2) == 11000 && SecretTicker.byFollow(10000, 10000, 11000, 3) == 11500 && SecretTicker.byFollow(20000, 5000, 4500, 2) == 18000
            && SecretTicker.byFollow(10000, 7000, 7000, 3) == 10000, "(1) 따라가기 규칙: 남이 10% 오르면 같은 폭 11000, 1.5배 11500, 남이 10% 내리면 20000 → 18000, 남이 그대로면 그대로");
        ok(SecretTicker.byAverage(10000, 13000, 30) == 10900 && SecretTicker.byAverage(10000, 7000, 30) == 9100, "(1) 평균 규칙: 평균 13000 과의 차이 3000 의 30% 만큼 올라 10900, 평균 7000 이면 9100");
        ok(SecretTicker.byStreak(10000, 2, 8, 40) == 10800 && SecretTicker.byStreak(10000, 3, 8, 40) == 6000, "(1) 연속 상승 규칙: 두 번 오른 뒤에는 8% 더 올라 10800, 세 번 오른 뒤에는 40% 떨어져 6000");
        ok(SecretTicker.byTopSeller(10000, false, 5, 20) == 10500 && SecretTicker.byTopSeller(10000, true, 5, 20) == 8000, "(1) 큰손 규칙: 안 팔면 5% 올라 10500, 가장 많이 산 사람이 팔면 20% 내려 8000");

        // (1) The same on the board: what a round's trading does to each stock's price.
        SecretTicker g = with(SecretTicker.VOLUME, 6, 8, 4);
        int s = stockOf(g, SecretTicker.VOLUME);
        g.buy(1, s, 4);
        g.sell(1, s, 1);
        next(g);
        int a = g.price[s];
        g.buy(2, s, 3);
        g.sell(1, s, 3);
        next(g);
        ok(a == 9600 && g.price[s] == 10368, "(1) 판 위의 거래량: 산 4주와 판 1주는 5주라 9600, 다음 판 3주씩 사고팔아 6주라 10368");

        g = with(SecretTicker.HOLDINGS, 8, 3, 0);
        s = stockOf(g, SecretTicker.HOLDINGS);
        for (int i = 0; i < 5; i++) g.buy(i, s, 6);
        next(g);
        ok(g.held[s] == 30 && g.price[s] == 9800, "(1) 판 위의 보유량: 다섯 자리가 6주씩 30주를 가지면 9800");

        g = with(SecretTicker.PARITY, 10, 6, 0);
        s = stockOf(g, SecretTicker.PARITY);
        next(g);
        a = g.price[s];
        next(g);
        ok(a == 9400 && g.price[s] == 10340, "(1) 판 위의 짝홀: 1판 뒤 9400, 2판 뒤 10340");

        g = with(SecretTicker.FOLLOW, 0, 3, 0);
        s = stockOf(g, SecretTicker.FOLLOW);
        int o = stockOf(g, SecretTicker.PARITY);
        g.par[s][0] = o;
        g.par[o][0] = 10;
        g.par[o][1] = 6;
        next(g);
        a = g.price[s];
        next(g);
        int b = g.price[s];
        next(g);
        ok(a == 10000 && b == 9100 && g.price[s] == 10465 && g.price[o] == 9720,
            "(1) 판 위의 따라가기: 짝홀 종목이 9400, 10340, 9720 으로 갈 때 1.5배로 한 판 늦게 10000, 9100, 10465");

        g = with(SecretTicker.AVERAGE, 30, 0, 0);
        s = stockOf(g, SecretTicker.AVERAGE);
        g.price[s] = 3000; // the other six stand at 10000: the average is 9000
        next(g);
        ok(g.price[s] == 3000 + (9000 - 3000) * 30 / 100, "(1) 판 위의 평균: 나머지 여섯이 10000 일 때 3000 은 평균 9000 쪽으로 30% 다가가 4800");

        g = with(SecretTicker.STREAK, 8, 40, 0);
        s = stockOf(g, SecretTicker.STREAK);
        String seen = "";
        for (int i = 0; i < 5; i++) {
            next(g);
            seen += " " + g.price[s];
        }
        ok(seen.equals(" 10800 11664 12597 7559 8163"), "(1) 판 위의 연속 상승: 세 번 오르고 네 번째에 40% 떨어진 뒤 다시 오른다:" + seen);

        g = with(SecretTicker.TOPSELLER, 5, 20, 0);
        s = stockOf(g, SecretTicker.TOPSELLER);
        g.buy(1, s, 3);
        g.buy(2, s, 1);
        next(g);
        a = g.price[s];
        g.sell(2, s, 1); // not the one who bought the most
        next(g);
        b = g.price[s];
        g.sell(1, s, 1);
        next(g);
        ok(a == 10500 && b == 11025 && g.top[s] == 1 && g.price[s] == 8820, "(1) 판 위의 큰손: 3주 산 자리가 안 판 두 판은 10500, 11025 (1주 산 자리가 팔아도), 그 자리가 판 판은 8820");

        // (2) A price never goes under 100.
        g = with(SecretTicker.STREAK, 8, 50, 0);
        s = stockOf(g, SecretTicker.STREAK);
        g.price[s] = 150;
        g.streak[s] = 3;
        next(g);
        ok(SecretTicker.fix(SecretTicker.byStreak(150, 3, 8, 50)) == 100 && SecretTicker.fix(99) == 100 && SecretTicker.fix(100) == 100 && g.price[s] == 100,
            "(2) 하한 100: 150 에서 50% 떨어지는 종목은 75 가 아니라 " + g.price[s] + " 에 선다");
        g.price[s] = SecretTicker.CAP;
        g.streak[s] = 0;
        until(g, g.round);
        next(g);
        ok(g.price[s] == SecretTicker.CAP, "    상한 " + SecretTicker.CAP + " 도 넘지 않는다");

        // (3) Cash and shares.
        g = table(3);
        until(g, 1);
        boolean bought = g.buy(0, 2, 4), afterBuy = g.cash[0] == 60000 && g.hold[0][2] == 4 && g.held[2] == 4 && g.vol[2] == 4;
        boolean sold = g.sell(0, 2, 3), afterSell = g.cash[0] == 90000 && g.hold[0][2] == 1 && g.held[2] == 1 && g.vol[2] == 7;
        ok(bought && afterBuy && sold && afterSell, "(3) 현금과 주식 보존: 10000 짜리 4주를 사면 현금 60000 에 4주, 3주를 팔면 90000 에 1주");
        ok(!g.buy(0, 3, 10) && g.buy(0, 3, 9) && !g.buy(0, 4, 1) && g.cash[0] == 0, "(3) 돈이 모자라면 못 산다: 90000 으로 10주는 거절, 9주는 되고, 0 으로는 1주도 거절");
        ok(!g.sell(0, 2, 2) && !g.sell(1, 2, 1) && g.sell(0, 2, 1) && g.hold[0][2] == 0, "(3) 없는 주식은 못 판다: 1주 가진 자리의 2주, 안 가진 자리의 1주는 거절");
        g.price[5] = 100;
        ok(g.buy(1, 5, 99) && !g.buy(1, 5, 1) && g.hold[1][5] == 99, "    한 종목은 99주까지: 100주째는 거절");

        // The secret card.
        g = table(5);
        until(g, 3);
        boolean used = g.useCard(0, 4), again = g.useCard(0, 1), taken = g.useCard(1, 4);
        boolean now = g.masked(4, 1);
        next(g);
        boolean r4 = g.masked(4, 1) && !g.masked(4, 0) && !g.buy(1, 4, 1) && g.buy(0, 4, 1);
        next(g);
        boolean r5 = g.masked(4, 1) && !g.sell(1, 4, 1);
        next(g);
        ok(used && !again && !taken && !now && r4 && r5 && !g.masked(4, 1) && g.buy(1, 4, 1),
            "    비밀 카드: 3판에 쓰면 4판과 5판에 남에게 가려지고 남은 그 종목을 못 사고판다. 6판에 풀린다. 한 자리에 한 번, 가려질 종목에는 못 쓴다");

        // (4) What is open of the sentences, and when.
        ok(SecretTicker.stage(1) == 0 && SecretTicker.stage(4) == 0 && SecretTicker.stage(5) == 1 && SecretTicker.stage(9) == 1 && SecretTicker.stage(10) == 2 && SecretTicker.stage(14) == 2
            && SecretTicker.stage(15) == 3 && SecretTicker.stage(17) == 3 && SecretTicker.stage(18) == 4 && SecretTicker.stage(20) == 4, "(4) 공개 일정: 처음 한 마디, 5판 10판 15판에 한 마디씩 더, 18판에 전부");
        boolean counts = true, hidden = true, kinds = true;
        String steps = "", opened = "";
        int knownAt1 = 0;
        for (int seed = 1; seed <= 20; seed++) {
            g = bots(seed, Game.HARD, Game.HARD);
            int at = 0;
            while (!g.over) {
                if (g.round != at) {
                    at = g.round;
                    if (seed == 1 && g.phase == SecretTicker.P_OPEN) steps += " " + at;
                    int st = SecretTicker.stage(at), all = 0;
                    for (s = 0; s < N; s++) {
                        int n = 0;
                        for (int j = 0; j < SecretTicker.PARTS; j++) {
                            String t = g.shown(s, j);
                            if (t != null) n++;
                            hidden &= t == null ? g.rank[s][j] > st : t.equals(g.part(s, j));
                        }
                        counts &= n == st + 1;
                        all += n;
                        boolean keyOpen = g.shown(s, SecretTicker.KEY_PART[g.kind[s]]) != null;
                        kinds &= g.knownKind(s) == (keyOpen ? g.kind[s] : -1);
                        if (at == 1 && keyOpen) knownAt1++;
                    }
                    if (seed == 1 && (at == 1 || st > SecretTicker.stage(at - 1))) opened += " " + all;
                }
                PlayCheck.turn(g);
            }
        }
        ok(counts && hidden && steps.equals(" 1 5 10 15 18") && opened.equals(" 7 14 21 28 35"),
            "(4) 20판 내내 종목마다 열린 마디 수가 일정대로이고 닫힌 마디는 화면에 안 넘어간다: 공개 연출" + steps + " 판, 열린 마디" + opened);
        ok(kinds && knownAt1 > 0 && knownAt1 < 20 * N, "(4) 어려움 봇은 종류를 알려 주는 마디가 열린 종목만 종류를 안다: 첫 판에 " + knownAt1 + "/" + 20 * N + " 종목");

        // Level in last place: the seat whose assets were ever lower is below. Level elsewhere: the same place.
        g = table(1);
        for (int i = 0; i < P; i++) g.cash[i] = 50000 + 1000 * i;
        g.cash[1] = g.cash[0];
        g.low[0] = 40000;
        g.low[1] = 30000;
        g.cash[6] = g.cash[7];
        g.low[6] = 1;
        g.settle();
        ok(g.place(0) == 7 && g.place(1) == 8 && g.place(6) == 1 && g.place(7) == 1, "    꼴찌끼리 같으면 판 중 최저 자산이 낮았던 쪽이 아래: 7등과 8등. 1등끼리 같으면 함께 1등");

        lowest = SecretTicker.START;
        highest = 0;
        kept = true;
        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.NORMAL));
        ok(lowest >= SecretTicker.FLOOR && highest <= SecretTicker.CAP, "(2) 위 700판에서 가장 낮았던 값 " + lowest + ", 가장 높았던 값 " + highest);
        ok(kept, "(3) 위 700판의 모든 걸음에서 현금은 그 판 값으로 주식과만 바뀌고, 현금과 주식은 0 아래로 안 가고, 종목의 보유량은 자리 보유의 합이다");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 일곱 100판: 1등 83번, 평균 1.29등, 자산 평균 202,839 (자리 평균 130,399), 비밀 카드 387장";
}
