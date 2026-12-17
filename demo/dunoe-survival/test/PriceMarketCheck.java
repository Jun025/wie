/*
 * 값 내리기 장터 (G40): the rules the plan lists, checked on the game itself in both of its modes, what a seat
 * can and cannot know, what a promise has a bot do, and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class PriceMarketCheck {
    static int bad;
    static final int P = PriceMarket.P, BASIC = PriceMarket.BASIC, STOCK = PriceMarket.STOCK, TOP = PriceMarket.TOP, ROUNDS = PriceMarket.ROUNDS;
    static final int PICK = PriceMarket.P_PICK, SHOW = PriceMarket.P_SHOW, LIST = PriceMarket.P_LIST, STOCKING = PriceMarket.P_STOCK;
    static final String[] GOODS = PriceMarket.GOODS;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A table of bots alone, in {@code mode}. */
    static PriceMarket bots(long seed, int me, int others, int mode) {
        PriceMarket g = new PriceMarket();
        g.preset = mode;
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** The person and eight bots: the mode is picked with the keys of the first screen, and the game runs on to the person's first turn. */
    static PriceMarket person(long seed, int others, int mode) {
        PriceMarket g = new PriceMarket();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? -1 : others;
        g.start(seed, b);
        if (mode == STOCK) PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        to(g, mode == STOCK ? STOCKING : PICK);
        return g;
    }

    static void to(PriceMarket g, int phase) {
        while (!g.over && (g.busy || g.phase != phase)) PlayCheck.turn(g);
    }

    /** On to the next time the game stands at {@code phase}. */
    static void next(PriceMarket g, int phase) {
        do PlayCheck.turn(g); while (!g.over && (g.busy || g.phase != phase));
    }

    /** No offer up, no bot hiding anything: what follows is the check's own round. */
    static void quiet(PriceMarket g) {
        if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
        for (int s = 1; s < P; s++) g.veil[s] = -1;
    }

    /** The other sellers of good k write these prices, in the order of their seats. */
    static void others(PriceMarket g, int k, int... prices) {
        int i = 0;
        for (int s = 1; s < P; s++) if (g.slot(s, k) >= 0) g.plan[s][g.slot(s, k)] = prices[Math.min(i++, prices.length - 1)];
    }

    /** A good the person does not sell, with no promise about it standing or asked, in a round in which no bot hides anything: -1 if there is none. */
    static int apart(PriceMarket a) {
        for (int s = 1; s < P; s++) if (a.veil[s] >= 0) return -1;
        for (int x = 0; x < PriceMarket.NG; x++) {
            boolean free = a.slot(0, x) < 0 && a.sellers(x) == 3;
            for (int p = 0; p < a.pact.np; p++) free &= a.pact.state[p] > Pact.LIVE || Pact.a(a.pact.offer[p]) != x;
            if (free) return x;
        }
        return -1;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(PriceMarket g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int count(String in, String what) {
        int n = 0;
        for (int at = in.indexOf(what); at >= 0; at = in.indexOf(what, at + 1)) n++;
        return n;
    }

    static String plans(PriceMarket g) {
        String s = "";
        for (int i = 1; i < P; i++) s += g.item[i][0] + ":" + g.plan[i][0] + " " + g.item[i][1] + ":" + g.plan[i][1] + " v" + g.veil[i] + " w" + g.want[i] + "x" + g.wantN[i] + ",";
        return s;
    }

    static String tenth(int sum, int per) {
        return sum / per + "." + sum % per * 10 / per;
    }

    static String series(int me, int others, int mode) {
        int first = 0, places = 0, money = 0, all = 0, made = 0, broken = 0, hidden = 0, special = 0, ones = 0, fives = 0, more = 0, pieces = 0, sales = 0, price = 0;
        for (int seed = 1; seed <= 100; seed++) {
            PriceMarket g = bots(seed, me, others, mode);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            money += g.total[0];
            if (g.round >= ROUNDS) more++;
            for (int s = 0; s < P; s++) {
                all += g.total[s];
                if (g.used[s]) special++;
            }
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) made++;
                if (g.pact.state[p] == Pact.BROKEN) broken++;
            }
            for (int r = 0; r <= g.round; r++) {
                for (int k = 0; k < g.goods(); k++) {
                    if (g.hid[r][k]) hidden++;
                    if (g.heads[r][k] == 0) continue;
                    sales++;
                    price += g.sold[r][k];
                    pieces += g.pot[r][k];
                    if (g.sold[r][k] == 1) ones++;
                    if (g.sold[r][k] == TOP) fives++;
                }
            }
        }
        String head = PriceMarket.MODES[mode] + ", " + Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여덟 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 내 돈 평균 "
            + tenth(money, 100) + "냥 (자리 평균 " + tenth(all, 900) + "냥), 팔린 값 평균 " + price * 100 / sales / 100 + "." + price * 100 / sales % 100 / 10 + price * 100 / sales % 10 + ", 1 에 팔린 것 " + ones + "번, 5 에 팔린 것 " + fives + "번";
        return mode == BASIC ? head + ", 약속 " + made + "건 가운데 깨진 것 " + broken + "건, 가려진 물건 " + hidden + "번, 특수를 쓴 자리 " + special + ", 연장 " + more + "판"
            : head + ", 약속 " + made + "건 가운데 깨진 것 " + broken + "건, 한 물건에 나온 개수 평균 " + tenth(pieces, sales) + "개";
    }

    public static void main(String[] args) {
        // ---- (1) the lowest price takes it all, (2) several share ----
        ok(PriceMarket.payout(3, 2, 1) == 6 && PriceMarket.payout(3, 3, 2) == 4 && PriceMarket.payout(3, 5, 3) == 5 && PriceMarket.payout(3, 1, 2) == 1 && PriceMarket.payout(4, 1, 1) == 4,
            "(1)(2) 셈: 셋이 파는 물건을 혼자 2 에 팔면 6냥, 둘이 3 에 팔면 4냥씩(나머지 1냥은 버린다), 셋이 5 에 팔면 5냥씩, 둘이 1 에 팔면 1냥씩");
        PriceMarket g = person(1, Game.EASY, BASIC);
        int k = g.item[0][0], k2 = g.item[0][1];
        boolean dealt = true;
        for (int h = 0; h < PriceMarket.NG; h++) dealt &= g.sellers(h) == 3;
        for (int s = 0; s < P; s++) dealt &= g.item[s][0] != g.item[s][1] && g.item[s][0] >= 0 && g.item[s][1] >= 0;
        quiet(g);
        others(g, k, 4, 5);
        others(g, k2, 1, 1);
        g.cp[0] = 2;
        g.cp[1] = 5;
        g.open();
        to(g, SHOW);
        ok(dealt && g.sold[0][k] == 2 && g.wins[0][k] == 1 && g.each[0][k] == 6 && g.total[0] == 6 && g.got[0] == 6 && g.sold[0][k2] == 1 && g.each[0][k2] == 1
            && (g.wins[0][k2] & 1) == 0, "(1) 판에서: 물건마다 셋이 팔고 한 자리가 두 가지를 판다. 「" + GOODS[k] + "」에 2 를 쓰고 다른 둘이 4 와 5 를 쓰면 내가 3 x 2 = 6냥을 번다 (「" + GOODS[k2]
            + "」 쪽은 1 을 쓴 둘이 1냥씩 나누고 5 를 쓴 나는 못 번다)");
        next(g, PICK);
        quiet(g);
        others(g, k, 3, 5);
        others(g, k2, 1, 1);
        g.cp[0] = 3;
        g.open();
        to(g, SHOW);
        int mate = -1;
        for (int s = 1; s < P && mate < 0; s++) if (g.slot(s, k) >= 0) mate = s;
        ok(g.sold[1][k] == 3 && g.wins[1][k] == (1 | 1 << mate) && g.each[1][k] == 4 && g.total[0] == 10 && g.got[mate] >= 4, "(2) 가장 싼 값이 둘이면 나눈다: 나와 " + g.seat(mate)
            + " 둘이 3 을 쓰면 9냥을 4냥씩 나누고 나머지는 버린다 (내 돈 6 + 4 = 10냥)");

        // ---- (3) hiding: once, and that good only ----
        g = person(2, Game.EASY, BASIC);
        k = g.item[0][0];
        k2 = g.item[0][1];
        quiet(g);
        g.cg = 0;
        PlayCheck.key(g, '7', 0);
        boolean marked = g.veil[0] == k && !g.used[0];
        others(g, k, 1, 5);
        others(g, k2, 5, 5);
        g.cp[0] = 3;
        g.cp[1] = 2;
        g.open();
        to(g, SHOW);
        int seller = -1;
        for (int s = 1; s < P && seller < 0; s++) if ((g.wins[0][k] >> s & 1) != 0) seller = s;
        boolean only = g.used[0] && g.hid[0][k];
        for (int h = 0; h < PriceMarket.NG; h++) only &= h == k || !g.hid[0][h];
        String scr = painted(g);
        boolean shownOther = g.sold[0][k2] == 2 && g.each[0][k2] == 6 && !g.hid[0][k2] && g.wins[0][k2] == 1;
        boolean kept = g.total[seller] - g.seen[seller] == 3 && g.table.said(seller).equals(g.seen[seller] + "냥") && g.total[0] == 6 && g.seen[0] == 6;
        next(g, PICK);
        String after = painted(g);
        g.cg = 0;
        PlayCheck.key(g, '7', 0);
        boolean again = g.veil[0] < 0;
        PlayCheck.key(g, '9', 0);
        again &= !g.swapping;
        ok(marked && only && kept && again && shownOther && count(scr, "가렸어요") == 1 && count(scr, "값 2  +6냥") >= 1 && count(after, "지난 값 가림") == 1, "(3) 가리기는 한 번, 그 물건만: 7 로 「" + GOODS[k]
            + "」 값을 가리면 그 판의 그 줄만 「가렸어요」이고, 그것을 1 에 판 " + g.seat(seller) + " 자리의 3냥은 돈에 들어가되 점수판과 자리 띠에는 안 보인다. 「" + GOODS[k2]
            + "」 줄은 「값 2  +6냥」 그대로 뜬다. 다음 판에는 7 도 9 도 듣지 않는다");

        // ---- (4) trading a good: told at once, and for good ----
        g = person(3, Game.EASY, BASIC);
        quiet(g);
        g.cg = 1;
        int old = g.item[0][1], heard = g.table.rumours();
        PlayCheck.key(g, '9', 0);
        boolean asked = g.swapping && g.slot(0, g.swapTo) < 0;
        int to = g.swapTo;
        PlayCheck.key(g, '5', Game.FIRE);
        boolean told = g.item[0][1] == to && g.used[0] && !g.swapping && g.table.rumours() == heard + 1
            && g.table.rumour(heard).equals("내가 " + GOODS[old] + " 대신 " + GOODS[to] + " 팔아요") && g.phase == PICK && g.sellers(to) == 4 && g.sellers(old) == 2;
        String said = g.table.rumour(heard);
        PlayCheck.key(g, '9', 0);
        PlayCheck.key(g, '7', 0);
        boolean once = !g.swapping && g.veil[0] < 0;
        others(g, to, 5, 5, 5);
        g.cp[1] = 1;
        g.open();
        to(g, SHOW);
        boolean four = g.each[0][to] == 4 && g.heads[0][to] == 4 && g.heads[0][old] == 2;
        while (!g.over) PlayCheck.turn(g);
        ok(asked && told && once && four && g.item[0][1] == to, "(4) 바꾸기는 바로 알려지고 끝까지 간다: 9 와 5 로 「" + GOODS[old] + "」 대신 「" + GOODS[to] + "」 쪽을 고르면 값을 내기 전에 소문에 「" + said
            + "」가 뜨고, 그 물건은 넷이 팔게 되어 혼자 1 에 팔면 4냥이다. 판이 끝날 때까지 그 물건을 팔고, 가리기도 바꾸기도 다시 못 한다");

        // ---- (5) all level: one more round ----
        g = bots(5, Game.EASY, Game.EASY, BASIC);
        while (g.round < ROUNDS - 1 || g.phase != SHOW) PlayCheck.turn(g);
        for (int s = 0; s < P; s++) g.total[s] = 7;
        while (g.phase == SHOW) PlayCheck.turn(g);
        boolean more = !g.over && g.round == ROUNDS && g.round().equals("연장 1");
        to(g, SHOW);
        for (int s = 0; s < P; s++) g.total[s] = s == 4 ? 9 : 7;
        while (!g.over && g.phase == SHOW) PlayCheck.turn(g);
        boolean ends = g.over && g.round == ROUNDS && g.place(4) == 1 && g.place(0) == 2 && g.round().equals("연장 1");
        PriceMarket e = bots(6, Game.EASY, Game.EASY, BASIC);
        int rounds = 0;
        while (!e.over) {
            PlayCheck.turn(e);
            if (e.phase == SHOW && e.wait == 1) {
                rounds++;
                for (int s = 0; s < P; s++) e.total[s] = 7;
            }
        }
        PriceMarket plain = bots(7, Game.EASY, Game.EASY, BASIC);
        while (!plain.over) PlayCheck.turn(plain);
        ok(more && ends && rounds == PriceMarket.ALL && e.place(0) == 1 && e.place(8) == 1 && plain.round == ROUNDS - 1 && plain.round().equals("4/4"),
            "(5) 네 판 뒤 아홉이 모두 같으면 한 판을 더 한다 (머리의 판 수 「연장 1」). 그 판 뒤 한 자리라도 다르면 끝난다. 계속 같아도 더 하는 판은 셋까지다 (모두 " + rounds
                + "판, 모두 1등). 여느 판은 「4/4」에서 끝난다");

        // ---- what a seat cannot know: a price that did not sell ----
        boolean found = false, samePick = false, sameShow = false, blind = false, bites = false;
        int looked = 0;
        for (int seed = 1; seed <= 80 && !found; seed++) {
            PriceMarket a = person(seed, Game.HARD, BASIC), b = person(seed, Game.HARD, BASIC), c = person(seed, Game.HARD, BASIC);
            int h = apart(a);
            if (h < 0) continue;
            found = true;
            others(a, h, 2, 4, 5);
            others(b, h, 2, 5, 5); // a price that is not the lowest either way: nothing public moves
            others(c, h, 1, 4, 5); // the lowest price itself, one lower: that is public
            samePick = painted(a).equals(painted(b));
            a.open();
            b.open();
            c.open();
            boolean differed = !java.util.Arrays.deepEquals(a.price, b.price);
            sameShow = true;
            while (a.phase != PICK && !a.over) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                PlayCheck.turn(c);
                if (!a.busy && a.phase != PriceMarket.P_DEAL) {
                    looked++;
                    sameShow &= painted(a).equals(painted(b));
                    if (a.phase == SHOW) bites |= !painted(a).equals(painted(c));
                }
            }
            blind = differed && plans(a).equals(plans(b)) && painted(a).equals(painted(b));
        }
        ok(found && samePick && sameShow && blind && bites, "    남이 몰래 쓴 값은 숨은 값이다: 가장 싼 값이 아닌 한 봇의 값만 4 와 5 로 다른 두 판이 값 쓰는 화면부터 다음 판의 값 쓰는 화면까지 " + looked
            + "번 모두 글자와 칠까지 같고, 다음 판에 모든 봇(어려움)이 쓰려는 값과 가릴 물건이 같다. 가장 싼 값을 1 낮춘 판은 화면이 달라진다 (봇은 팔린 값과 판 사람과 제 약속만 읽는다)");

        // ---- what a seat cannot know: a good that was hidden ----
        found = false;
        boolean hidShow = false, hidBlind = false, hidEnd = false;
        looked = 0;
        for (int seed = 1; seed <= 80 && !found; seed++) {
            PriceMarket a = person(seed, Game.HARD, BASIC), b = person(seed, Game.HARD, BASIC);
            int h = apart(a);
            if (h < 0) continue;
            found = true;
            int hider = -1;
            for (int s = 1; s < P && hider < 0; s++) if (a.slot(s, h) >= 0) hider = s;
            a.veil[hider] = b.veil[hider] = h;
            others(a, h, 2, 4, 5);
            others(b, h, 1, 4, 5); // another price, other money: all of it under the veil
            a.open();
            b.open();
            hidShow = true;
            while (a.phase != PICK && !a.over) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                if (!a.busy && a.phase != PriceMarket.P_DEAL) {
                    looked++;
                    hidShow &= painted(a).equals(painted(b));
                }
            }
            hidBlind = plans(a).equals(plans(b)) && a.hid[0][h] && a.each[0][h] == 6 && b.each[0][h] == 3 && a.total[hider] == b.total[hider] + 3 && a.seen[hider] == b.seen[hider]
                && count(painted(a), "지난 값 가림") == 1;
            while (!a.over) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            hidEnd = !a.note(hider).equals(b.note(hider)) && !painted(a).equals(painted(b)) && a.table.said(hider).equals(a.total[hider] + "냥");
        }
        ok(found && hidShow && hidBlind && hidEnd, "    가린 물건의 값과 번 돈은 숨은 값이다: 가린 물건이 2 에 팔린 판(6냥)과 1 에 팔린 판(3냥)의 화면이 여는 동안과 다음 판까지 " + looked
            + "번 모두 글자와 칠까지 같고, 다음 판에 모든 봇이 쓰려는 값이 같다. 판이 끝나면 그 돈이 열려 자리 띠와 결과 줄이 달라진다");

        // ---- what a seat cannot know: what another seat has written this round ----
        found = false;
        boolean now = false;
        for (int seed = 1; seed <= 40 && !found; seed++) {
            PriceMarket a = person(seed, Game.HARD, BASIC), b = person(seed, Game.HARD, BASIC);
            quiet(a);
            quiet(b);
            k = a.item[0][0];
            int t = -1, q = -1;
            for (int s = 1; s < P; s++) {
                if (a.slot(s, k) < 0) continue;
                if (t < 0) t = s;
                else q = s;
            }
            if (a.bound(t, k) != PriceMarket.FREE) continue;
            found = true;
            a.plan[q][a.slot(q, k)] = TOP; // the two other sellers of the good, the person among them, write 5 here and 1 there
            b.plan[q][b.slot(q, k)] = 1;
            a.cp[0] = TOP;
            b.cp[0] = 1;
            a.decide(t);
            b.decide(t);
            now = a.plan[t][0] == b.plan[t][0] && a.plan[t][1] == b.plan[t][1] && a.veil[t] == b.veil[t];
        }
        ok(found && now, "    이번 판에 남이 써 둔 값도 숨은 값이다: 같은 물건을 파는 다른 둘(나와 봇 하나)이 5 를 써 둔 판과 1 을 써 둔 판에서 어려움 봇이 다시 정한 값이 같다");

        // ---- promises: what a bot does with one ----
        boolean keeps = false, breaks = false, hides = false, seesKept = false, seesBroken = false;
        for (int seed = 1; seed <= 40 && !(keeps && breaks && hides); seed++) {
            for (int way = 0; way < 3; way++) {
                g = person(seed, Game.NORMAL, BASIC);
                quiet(g);
                k = g.item[0][0];
                mate = -1;
                for (int s = 1; s < P && mate < 0; s++) if (g.slot(s, k) >= 0) mate = s;
                boolean clean = true;
                for (int p = 0; p < g.pact.np; p++) clean &= g.pact.state[p] != Pact.LIVE || g.pact.from[p] != mate && g.pact.to[p] != mate;
                if (!clean) continue;
                g.pact.temper[mate] = way == 0 ? Pact.LOYAL : Pact.FICKLE;
                if (g.pact.ask(0, mate, Pact.offer(Pact.TOGETHER, k, TOP)) != Pact.YES) continue;
                int p = g.pact.last;
                g.pact.roll[p] = way == 0 ? 99 : 0; // 변덕형 with this number goes back on its word
                if (way == 2) g.used[mate] = true; // it has nothing left to hide with
                g.decide(mate);
                int wrote = g.plan[mate][g.slot(mate, k)];
                g.cp[0] = TOP;
                g.open();
                to(g, SHOW);
                if (way == 0) {
                    keeps = wrote == TOP && g.veil[mate] < 0;
                    seesKept = g.pact.state[p] == Pact.KEPT && g.pact.trust[0][mate] == 1 && g.pact.trust[mate][0] == 1 && g.table.said(mate).equals(GOODS[k] + "5");
                } else if (way == 1) {
                    hides = wrote < TOP && g.veil[mate] == k && g.hid[0][k] && g.pact.state[p] == Pact.OFF && g.pact.trust[0][mate] == 0 && g.table.said(mate).endsWith("냥");
                } else {
                    breaks = wrote < TOP && g.veil[mate] < 0 && !g.hid[0][k];
                    seesBroken = g.pact.state[p] == Pact.BROKEN && g.pact.trust[0][mate] == -2 && g.pact.trust[mate][0] == 1 && g.table.said(mate).equals(GOODS[k] + wrote);
                }
            }
        }
        ok(keeps && breaks && seesKept && seesBroken, "    약속 「같이 5 써요」: 지키기로 한 봇(의리형)은 그 물건에 5 를 쓰고, 깨기로 한 봇(변덕형)은 5 보다 싸게 쓴다. 약속한 둘만 서로 쓴 값을 자리 띠에서 보고"
            + "(「" + "물건 + 값" + "」), 지킨 봇을 보는 내 믿음은 +1, 깬 봇은 -2 가 된다");
        ok(hides, "    깨기로 한 봇(보통)은 가리기가 남아 있으면 그 물건을 가린다: 그러면 약속은 지켰는지 깼는지 가려지지 않고(믿음 그대로) 자리 띠에 값도 안 뜬다");
        g = person(9, Game.NORMAL, BASIC);
        quiet(g);
        k = g.item[0][0];
        mate = -1;
        for (int s = 1; s < P && mate < 0; s++) if (g.slot(s, k) >= 0) mate = s;
        int[] buf = new int[Pact.LINES];
        int stranger = -1;
        for (int s = 1; s < P && stranger < 0; s++) if (g.slot(s, g.item[0][0]) < 0 && g.slot(s, g.item[0][1]) < 0) stranger = s;
        g.pact.temper[mate] = Pact.LOYAL;
        boolean yields = g.offers(0, stranger, buf) == 0 && g.offers(0, mate, buf) >= 2 && g.pact.ask(0, mate, Pact.offer(Pact.SPARE, k, 0)) == Pact.YES && g.bound(mate, k) == PriceMarket.UNDER;
        g.decide(mate);
        yields &= g.plan[mate][g.slot(mate, k)] < TOP;
        g.cp[0] = 2; // the person said it would yield, and does not
        g.open();
        to(g, SHOW);
        ok(yields && g.pact.trust[mate][0] == -2 && g.pact.grudge[mate][0], "    「양보할게요」: 같은 물건을 파는 자리에만 말을 걸 수 있다. 양보받은 봇은 5 보다 싸게 쓰고, 양보한다던 내가 5 를 안 쓰면 그 봇의 믿음이 -2 가 된다");

        // ---- out of time ----
        g = new PriceMarket();
        int[] seats = new int[P];
        for (int i = 0; i < P; i++) seats[i] = i == 0 ? -1 : Game.EASY;
        g.start(11, seats);
        int ticks = 0;
        while (g.phase == PriceMarket.P_MODE) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean plainMode = ticks == PriceMarket.MODE_T && g.mode == BASIC;
        to(g, PICK);
        quiet(g);
        ticks = 0;
        while (g.phase == PICK) {
            PlayCheck.turn(g);
            ticks++;
        }
        ok(plainMode && ticks == PriceMarket.PICK_T && g.price[0][0] == 3 && g.price[0][1] == 3, "    시간 초과: 장터 고르기는 " + PriceMarket.MODE_T + "틱 뒤 기본 장터가 되고, 값 쓰기는 " + PriceMarket.PICK_T
            + "틱 뒤 보이는 값(처음에는 3 과 3) 그대로 낸다");

        // ---- 물량 장터 ----
        g = person(12, Game.EASY, STOCK);
        PriceMarket g2 = person(12, Game.EASY, STOCK);
        for (int s = 1; s < P; s++) {
            g.want[s] = s <= 2 ? 0 : -1;
            g.wantN[s] = s == 1 ? 2 : s == 2 ? 1 : 0;
            g2.want[s] = 2;
            g2.wantN[s] = 3;
        }
        boolean unseen = painted(g).equals(painted(g2)) && g.mode == STOCK && g.goods() == 3 && g.rights[0] == PriceMarket.RIGHTS && g.su == 2;
        g.sg = 0;
        g.su = 3;
        PlayCheck.key(g, '5', Game.FIRE);
        boolean listing = g.phase == LIST && g.rights[0] == 3 && g.rights[1] == 4 && g.rights[2] == 5 && g.rights[3] == 6;
        PlayCheck.turn(g);
        PlayCheck.turn(g);
        String one = painted(g);
        PlayCheck.turn(g);
        PlayCheck.turn(g);
        listing &= !one.equals(painted(g)); // the seats are shown one after another
        to(g, PICK);
        listing &= g.table.said(1).equals("양초2") && g.table.said(2).equals("양초1") && g.table.said(3).equals("쉬어요") && g.table.said(0).equals("양초3") && g.mult(0) == 6 && g.sellers(0) == 3;
        quiet(g);
        g.plan[1][0] = 4;
        g.plan[2][0] = 5;
        g.cp[0] = 2;
        g.open();
        to(g, SHOW);
        ok(unseen && listing && g.sold[0][0] == 2 && g.pot[0][0] == 6 && g.each[0][0] == 12 && g.total[0] == 12 && g.heads[0][1] == 0 && g.each[0][1] == 0,
            "    물량 장터: 물건은 셋이고 팔 권리는 여섯 장이다. 내기 전에는 남이 무엇을 몇 개 팔지가 화면에 없고(봇들이 낸 것이 다른 두 판의 화면이 같다), 낸 뒤 자리마다 차례로 뜬다"
                + "(양초2, 양초1, 쉬어요). 양초가 모두 6개 나온 판에 2 를 써서 가장 싸면 6 x 2 = 12냥이고, 낸 만큼 권리가 줄어든다 (6 → 3)");
        next(g, STOCKING);
        for (int s = 1; s < P; s++) {
            g.want[s] = 1;
            g.wantN[s] = 1;
        }
        g.su = 0;
        PlayCheck.key(g, '5', Game.FIRE);
        while (!g.over && g.phase != SHOW) PlayCheck.turn(g);
        boolean rest = g.qty[0] == 0 && g.got[0] == 0 && g.rights[0] == 3 && g.table.said(0).equals("12냥") && g.heads[1][1] == 8;
        boolean split = g.each[1][1] == PriceMarket.payout(8, g.sold[1][1], Integer.bitCount(g.wins[1][1]));
        g = person(13, Game.EASY, STOCK);
        ticks = 0;
        while (g.phase == STOCKING) {
            PlayCheck.turn(g);
            ticks++;
        }
        PriceMarket all = bots(14, Game.NORMAL, Game.EASY, STOCK);
        boolean spent = true;
        int[] sum = new int[P];
        while (!all.over) {
            PlayCheck.turn(all);
            for (int s = 0; s < P; s++) spent &= all.rights[s] >= 0;
            if (all.phase == SHOW && all.wait == 1) for (int s = 0; s < P; s++) sum[s] += all.qty[s];
        }
        for (int s = 0; s < P; s++) spent &= all.rights[s] == 0 && sum[s] == PriceMarket.RIGHTS;
        ok(rest && split && ticks == PriceMarket.STOCK_T && g.qty[0] == 2 && g.item[0][0] == 0 && spent, "    물량 장터: 0개를 내면 그 판을 쉰다 (값을 쓰지 않고 권리도 그대로). 여럿이 가장 싸면 나눈다. 시간 초과(" + PriceMarket.STOCK_T
            + "틱)면 보이는 대로(양초 2개) 낸다. 봇은 마지막 판에 남은 권리를 다 내서 네 판에 꼭 여섯 장을 쓴다");

        // ---- the bots ----
        String line = series(Game.HARD, Game.EASY, BASIC), stock = series(Game.HARD, Game.EASY, STOCK);
        ok(line.equals(series(Game.HARD, Game.EASY, BASIC)) && stock.equals(series(Game.HARD, Game.EASY, STOCK)), "    같은 시드로 다시 돌려도 같은 결과 (두 장터 모두)");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        ok(stock.equals(PINNED_STOCK), "    봇 100판이 빌드마다 같다: " + stock);
        for (int mode = 0; mode < 2; mode++) {
            System.out.println("     " + series(Game.NORMAL, Game.EASY, mode));
            System.out.println("     " + series(Game.EASY, Game.EASY, mode));
            System.out.println("     " + series(Game.NORMAL, Game.NORMAL, mode));
            System.out.println("     " + series(Game.HARD, Game.NORMAL, mode));
            System.out.println("     " + series(Game.HARD, Game.HARD, mode));
        }
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "기본 장터, 어려움 하나와 쉬움 여덟 100판: 1등 38번, 평균 2.59등, 내 돈 평균 21.0냥 (자리 평균 14.1냥), 팔린 값 평균 1.81, 1 에 팔린 것 1200번, 5 에 팔린 것 64번, 약속 566건 가운데 깨진 것 314건, 가려진 물건 18번, 특수를 쓴 자리 82, 연장 0판";
    static final String PINNED_STOCK = "물량 장터, 어려움 하나와 쉬움 여덟 100판: 1등 18번, 평균 3.58등, 내 돈 평균 16.4냥 (자리 평균 12.0냥), 팔린 값 평균 2.28, 1 에 팔린 것 409번, 5 에 팔린 것 108번, 약속 224건 가운데 깨진 것 156건, 한 물건에 나온 개수 평균 4.8개";
}
