/*
 * 덤 카드 내기 (G48): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class BonusCardsCheck {
    static int bad;
    static final int P = BonusCards.P, TOP = BonusCards.TOP, ALL = P * BonusCards.CHIPS;
    static final int FIGHT = BonusCards.S_FIGHT, DROP = BonusCards.S_DROP, OUT = BonusCards.S_OUT;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static BonusCards game(long seed, int[] bots) {
        BonusCards g = new BonusCards();
        g.start(seed, (int[]) bots.clone());
        return g;
    }

    static BonusCards game(long seed, int me, int others) {
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        return game(seed, b);
    }

    /** Whether it is the person's say in {@code phase}. */
    static boolean mine(BonusCards g, int phase) {
        return !g.busy && g.phase == phase && g.turn < P && g.seatAt(g.turn) == 0;
    }

    /** On to the person's say in {@code phase}; false if the game ended first. */
    static boolean toMine(BonusCards g, int phase) {
        while (!g.over && !mine(g, phase)) PlayCheck.turn(g);
        return !g.over;
    }

    static int sum(BonusCards g) {
        int s = g.pot;
        for (int i = 0; i < P; i++) s += g.chips[i];
        return s;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(BonusCards g) {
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
        int first = 0, places = 0, chips = 0, fights = 0, won = 0, none = 0, opened = 0;
        for (int seed = 1; seed <= 100; seed++) {
            BonusCards g = game(seed, me, others);
            int before = g.phase;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase == BonusCards.P_SHOW && before != BonusCards.P_SHOW) { // a round is settled
                    if (g.state[0] == FIGHT) fights++;
                    if (g.state[0] == FIGHT && g.winner == 0) won++;
                    if (g.winner < 0) none++;
                    if (g.norder >= 2) opened++;
                }
                before = g.phase;
            }
            if (g.place(0) == 1) first++;
            places += g.place(0);
            chips += g.chips[0];
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여섯 100판: 1등 " + first + "번, 평균 " + two(places) + "등, 칩 평균 " + two(chips) + "개, 겨룬 판 " + fights
            + "번 가운데 딴 판 " + won + "번, 카드를 연 판 " + opened + "번, 아무도 안 겨룬 판 " + none + "번";
    }

    public static void main(String[] args) {
        // ---- (1) only the three largest 덤 cards stay ----
        int[] b = {12, 9, 4, 0}, c = {12, 9, 4, 0}, d = {8, 0, 0, 0};
        ok(BonusCards.grow(b, 3, 10) == 4 && b[0] == 12 && b[1] == 10 && b[2] == 9 && BonusCards.grow(c, 3, 2) == 2 && c[0] == 12 && c[1] == 9 && c[2] == 4
            && BonusCards.grow(d, 1, 11) == 0 && d[0] == 11 && d[1] == 8,
            "(1) 덤 카드 12 9 4 에 10 을 펴면 4 가 버려지고 12 10 9 가 남는다. 2 를 펴면 2 가 버려진다. 석 장이 안 되면 버리지 않는다");
        BonusCards g = game(1, -1, Game.EASY);
        toMine(g, BonusCards.P_ACT);
        g.bonus[0] = 15;
        g.bonus[1] = 9;
        g.bonus[2] = 4;
        g.nb = 3;
        int next = g.deck[g.at], tossed = g.ntoss, off = Math.min(next, 4);
        PlayCheck.key(g, '#', 0);
        int[] want = {15, 9, 4, next};
        java.util.Arrays.sort(want);
        ok(g.nb == 3 && g.bonus[0] == want[3] && g.bonus[1] == want[2] && g.bonus[2] == want[1] && g.ntoss == tossed + 1 && g.toss[tossed] == off && off == want[0]
            && "덤 폄".equals(g.table.said(0)), "(1) 판에서: 덤 카드가 15 9 4 일 때 " + next + " 을 펴자 " + off + " 이 버린 카드로 가고 " + g.bonus[0] + " " + g.bonus[1] + " " + g.bonus[2] + " 이 남았다");

        // ---- (2) the smallest card takes the largest 덤 card, (3) equal sums go to the seat nearer the dealer ----
        int[] card = {5, 2, 9, 14, 0, 7, 11}, state = {FIGHT, FIGHT, FIGHT, FIGHT, OUT, DROP, FIGHT}, bonus = {13, 10, 6, 0}, got = new int[P], order = new int[P];
        int w3 = BonusCards.settle(card, state, bonus, 3, 3, got, order);
        ok(order[0] == 1 && order[1] == 0 && order[2] == 2 && order[3] == 6 && order[4] == 3 && got[1] == 13 && got[0] == 10 && got[2] == 6 && got[6] == 0 && got[3] == 0
            && got[4] == 0 && got[5] == 0, "(2) 겨루는 카드 2 5 9 11 14 와 덤 카드 13 10 6: 2 가 13 을, 5 가 10 을, 9 가 6 을 받고 11 과 14 는 못 받는다 (빠진 자리와 쉬는 자리도 못 받는다)");
        int w1 = BonusCards.settle(card, state, bonus, 3, 1, got, order), w2 = BonusCards.settle(card, state, bonus, 3, 2, got, order);
        int[] two = {13, 10, 0, 0};
        int w4 = BonusCards.settle(card, state, two, 2, 0, got, order);
        ok(w3 == 0 && w1 == 1 && w2 == 2 && w4 == 0 && got[2] == 0, "(3) 합이 15 로 같은 세 자리(0 1 2번) 가운데 선에서 가까운 쪽이 이긴다: 선이 3번이면 0번, 1번이면 1번, 2번이면 2번. 덤이 두 장이면 작은 둘만 받는다");
        int rounds = 0, ties = 0, wrong = 0, alone = 0, unseen = 0;
        for (int seed = 1; seed <= 60; seed++) {
            g = game(seed, seed % 3, (seed + 1) % 3);
            int before = g.phase, pot = 0;
            int[] had = new int[P];
            while (!g.over) {
                if (g.phase != BonusCards.P_SHOW) {
                    pot = g.pot;
                    System.arraycopy(g.chips, 0, had, 0, P);
                }
                PlayCheck.turn(g);
                if (g.phase == BonusCards.P_SHOW && before != BonusCards.P_SHOW) {
                    if (g.norder >= 2) { // worked out again here, without the game's own comparison
                        rounds++;
                        int best = -1, top = 0, same = 0;
                        int[] total = new int[P];
                        for (int s = 0; s < P; s++) {
                            if (g.state[s] != FIGHT) continue;
                            int smaller = 0;
                            for (int o = 0; o < P; o++) if (g.state[o] == FIGHT && g.card[o] < g.card[s]) smaller++;
                            int add = smaller < g.nb ? g.bonus[smaller] : 0;
                            if (g.got[s] != add || !g.shown[s] || !g.table.said(s).equals(add > 0 ? g.card[s] + "+" + add : "" + g.card[s])) wrong++;
                            total[s] = g.card[s] + add;
                            top = Math.max(top, total[s]);
                        }
                        for (int k = P - 1; k >= 0; k--) { // from the far end of the turn order: the last one kept is the nearest the dealer
                            int s = (g.dealer + k) % P;
                            if (g.state[s] != FIGHT || total[s] != top) continue;
                            best = s;
                            same++;
                        }
                        if (same > 1) ties++;
                        if (best != g.winner || g.chips[best] != had[best] + pot || g.pot != 0) wrong++;
                    } else if (g.winner >= 0) {
                        alone++;
                        if (g.shown[g.winner] || g.chips[g.winner] != had[g.winner] + pot) wrong++;
                    }
                    for (int s = 0; s < P; s++) if (g.state[s] == DROP && g.shown[s]) unseen++;
                }
                before = g.phase;
            }
        }
        ok(rounds > 100 && ties > 0 && alone > 0 && wrong == 0 && unseen == 0, "(2)(3) 판에서: 카드를 연 " + rounds + "판 모두 작은 카드부터 큰 덤 카드를 받았고 합이 가장 큰 자리가 판돈을 가져갔다 (합이 같았던 "
            + ties + "판은 선에서 가까운 쪽). 혼자 겨룬 " + alone + "판은 카드를 열지 않고 가져갔고, 빠진 자리의 카드는 한 번도 열리지 않았다");

        // ---- (4) the chips are conserved ----
        boolean kept = true;
        int ticks = 0, left = 0;
        for (int seed = 1; seed <= 100; seed++) {
            g = seed % 4 == 0 ? game(seed, -1, seed % 3) : game(seed, seed % 3, (seed / 3) % 3);
            for (; !g.over; ticks++) {
                PlayCheck.turn(g);
                kept &= sum(g) == ALL;
                for (int s = 0; s < P; s++) kept &= g.chips[s] >= 0;
            }
            left += g.pot;
        }
        ok(kept, "(4) 칩 보존: 100판의 " + ticks + "틱마다 자리의 칩과 판돈의 합이 " + ALL + "개다 (끝까지 아무도 못 가져간 판돈 " + left + "개 포함, 칩이 0 아래로 내려간 자리 없음)");

        // ---- (5) seven seats, seven moves, the seven cards left ----
        boolean exact = true;
        int draws = 0, grows = 0;
        for (int seed = 1; seed <= 100; seed++) {
            g = game(seed, seed % 3, (seed / 3) % 3);
            boolean seven = g.at == P + 1 && g.nb == 1;
            while (g.phase == BonusCards.P_ACT) PlayCheck.turn(g);
            int[] times = new int[TOP + 1];
            for (int s = 0; s < P; s++) times[g.card[s]]++;
            for (int i = 0; i < g.nb; i++) times[g.bonus[i]]++;
            for (int i = 0; i < g.ntoss; i++) times[g.toss[i]]++;
            boolean once = times[0] == 0;
            for (int v = 1; v <= TOP; v++) once &= times[v] == 1;
            exact &= seven && once && g.at == TOP && g.phase == BonusCards.P_BET;
            for (int s = 0; s < P; s++) {
                if ("덤 폄".equals(g.table.said(s))) grows++;
                else draws++;
            }
        }
        ok(exact && draws + grows == 700 && draws > 0 && grows > 0, "(5) 일곱이 앉은 첫 판 100번: 일곱 장을 나누고 한 장을 편 뒤 남은 일곱 장이 일곱 행동(카드 받기 " + draws + "번, 덤 펴기 " + grows
            + "번)에 딱 맞게 쓰였다. 열다섯 장이 손과 덤과 버린 카드에 한 번씩 있다");

        // ---- what a seat cannot know: the other seats' cards and the pile's order ----
        int[] levels = {-1, Game.NORMAL, Game.HARD, Game.NORMAL, Game.HARD, Game.NORMAL, Game.HARD};
        boolean samePaint = true, blind = true;
        int looks = 0, minds = 0, own = 0, piled = 0;
        for (int seed = 1; seed <= 40; seed++) {
            for (int ph = BonusCards.P_ACT; ph <= BonusCards.P_BET; ph += 2) {
                BonusCards x = game(seed, levels), y = game(seed, levels);
                if (!toMine(x, ph) || !toMine(y, ph)) continue;
                // Two other seats hold other cards and the pile is turned over. Before the chips go in each of the two changes its
                // card for one of the pile (so the other seats together hold other cards than before); once the pile is used up
                // the two change cards with each other.
                int i = 1 + seed % 3, j = 4 + seed % 3, t = y.card[i];
                if (ph == BonusCards.P_ACT) {
                    y.card[i] = y.deck[TOP - 1];
                    y.deck[TOP - 1] = t;
                    t = y.card[j];
                    y.card[j] = y.deck[y.at];
                    y.deck[y.at] = t;
                    piled++;
                } else {
                    y.card[i] = y.card[j];
                    y.card[j] = t;
                }
                for (int lo = y.at, hi = TOP - 1; lo < hi; lo++, hi--) {
                    t = y.deck[lo];
                    y.deck[lo] = y.deck[hi];
                    y.deck[hi] = t;
                }
                samePaint &= painted(x).equals(painted(y));
                looks++;
                for (int s = 1; s < P; s++) {
                    if (s == i || s == j) continue;
                    int other = x.card[s] % TOP + 1;
                    blind &= x.wantAct(s) == y.wantAct(s) && x.wantBet(s) == y.wantBet(s) && x.wantKeep(s, x.card[s], other) == y.wantKeep(s, y.card[s], other);
                    minds++;
                    t = y.card[s]; // and its own card does move it
                    y.card[s] = y.card[i];
                    if (x.wantAct(s) != y.wantAct(s) || x.wantBet(s) != y.wantBet(s)) own++;
                    y.card[s] = t;
                }
            }
        }
        ok(looks > 40 && piled > 20 && samePaint && blind && own > 0, "    남의 카드와 더미 순서는 숨은 값이다: 다른 두 자리의 카드를 더미의 카드와 맞바꾸고(더미를 다 쓴 뒤에는 둘이 서로 맞바꾸고) 더미를 뒤집어도 내 차례의 화면 "
            + looks + "장이 글자와 칠까지 같고, 그 둘이 아닌 봇의 판단 " + minds + "번(행동, 남길 카드, 겨루기)이 모두 같다. 제 카드를 바꾸면 " + own + "번 달라진다");

        // ---- out of time ----
        g = game(7, -1, Game.EASY);
        toMine(g, BonusCards.P_ACT);
        int t1 = 0, nb = g.nb, nt = g.ntoss, mine = g.card[0];
        for (; mine(g, BonusCards.P_ACT); t1++) PlayCheck.turn(g);
        boolean grew = t1 == BonusCards.ACT_T && g.nb + g.ntoss == nb + nt + 1 && g.card[0] == mine && "덤 폄".equals(g.table.said(0));
        toMine(g, BonusCards.P_BET);
        int t2 = 0, had = g.chips[0];
        for (; mine(g, BonusCards.P_BET); t2++) PlayCheck.turn(g);
        boolean dropped = t2 == BonusCards.BET_T && g.state[0] == DROP && g.chips[0] == had;
        toMine(g, BonusCards.P_ACT);
        mine = g.card[0];
        PlayCheck.key(g, '5', Game.FIRE); // one more card
        int drawn = g.drawn, t3 = 0;
        boolean asked = g.phase == BonusCards.P_KEEP && drawn > 0 && drawn != mine;
        for (; g.phase == BonusCards.P_KEEP; t3++) PlayCheck.turn(g);
        ok(grew && dropped && asked && t3 == BonusCards.KEEP_T && g.card[0] == Math.max(mine, drawn) && g.toss[g.ntoss - 1] == Math.min(mine, drawn),
            "    시간 초과: 행동은 " + BonusCards.ACT_T + "틱 뒤 덤 카드를 펴고, 겨루기는 " + BonusCards.BET_T + "틱 뒤 빠지고, 남길 카드는 " + BonusCards.KEEP_T + "틱 뒤 큰 쪽("
                + mine + " 과 " + drawn + " 가운데 " + g.card[0] + ")을 남긴다");

        // ---- the stake ----
        for (int seed = 1; seed <= 60; seed++) { // a round in which the person is the first asked who may contend
            g = game(seed, -1, Game.EASY);
            toMine(g, BonusCards.P_BET);
            if (g.stake == 0) break;
        }
        had = g.chips[0];
        int pot = g.pot;
        for (int i = 0; i < 9; i++) PlayCheck.key(g, '6', Game.RIGHT);
        boolean five = g.want == BonusCards.MAX_STAKE;
        PlayCheck.key(g, '4', Game.LEFT);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean named = five && g.stake == 4 && g.chips[0] == had - 4 && g.pot == pot + 4 && g.state[0] == FIGHT;
        g = game(9, Game.NORMAL, Game.NORMAL);
        g.chips[2] = 2; // one seat short of the stake, and one without chips
        g.chips[3] = 0;
        g.chips[4] += 13 + 15;
        g.startRound();
        boolean sits = g.state[3] == OUT && g.card[3] == 0 && g.table.isOut(3) && g.at == P;
        while (g.phase == BonusCards.P_ACT) PlayCheck.turn(g);
        sits &= g.at == 2 * (P - 1) + 1 && g.chips[2] == 1 && g.chips[3] == 0;
        g.stake = 5;
        g.bet(2, 1);
        ok(named && sits && g.chips[2] == 0 && g.state[2] == FIGHT && sum(g) == ALL, "    판 크기: 처음 겨루는 사람이 1 ~ 5개로 정한다 (4 6 으로 5개까지, 4개를 내자 판돈이 4개 늘었다). 칩이 모자란 자리는 가진 것만 내고 겨룬다. "
            + "칩이 0개인 자리는 카드도 차례도 없이 쉰다 (여섯이 여섯 장을 쓰고 두 장이 남는다)");

        // ---- the bots ----
        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.NORMAL, Game.HARD));
        System.out.println("     " + series(Game.EASY, Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 여섯 100판: 1등 25번, 평균 3.39등, 칩 평균 19.41개, 겨룬 판 582번 가운데 딴 판 162번, 카드를 연 판 685번, 아무도 안 겨룬 판 1번";
}
