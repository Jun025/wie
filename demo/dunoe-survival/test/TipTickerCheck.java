/*
 * 귀띔 시세판 (G65): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a swapped tip is worth by who gave it, and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class TipTickerCheck {
    static int bad;
    static final int P = TipTicker.P, SHOPS = TipTicker.SHOPS, TIPS = TipTicker.TIPS, TIMES = TipTicker.TIMES;
    /** No loop here runs longer than this many turns: a round by its clocks alone is about 3,200. */
    static final int CAP = 20000;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static TipTicker game(long seed, int me, int others) {
        TipTicker g = new TipTicker();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** On to the person's next turn to trade (or the end); a bot's offer that is up is turned down. False if that never came. */
    static boolean toTrade(TipTicker g) {
        for (int n = 0; n < CAP; n++) {
            if (g.over) return true;
            if (!g.busy && g.phase == TipTicker.P_TRADE) {
                if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
                return true;
            }
            PlayCheck.turn(g);
        }
        return false;
    }

    /** The person passes (3) until its first turn after the time {@code t} of round {@code r} has had its move (or the end). */
    static boolean past(TipTicker g, int r, int t) {
        for (int n = 0; n < 2 * TIMES + 2; n++) {
            if (!toTrade(g)) return false;
            if (g.over || g.round > r || g.round == r && g.when > t) return true;
            PlayCheck.key(g, '3', 0);
        }
        return false;
    }

    static boolean toEnd(TipTicker g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(TipTicker g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** What every seat has: the money, the shares, the market. */
    static String books(TipTicker g) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < P; i++) {
            s.append(g.money[i]).append(':');
            for (int k = 0; k < SHOPS; k++) s.append(g.own[i][k]).append(',');
        }
        for (int k = 0; k < SHOPS; k++) s.append(g.market[k]).append('/');
        return s.toString();
    }

    /** Every promise of the round and what came of it. */
    static String promises(TipTicker g) {
        StringBuffer s = new StringBuffer();
        Pact p = g.pact;
        for (int i = 0; i < p.np; i++)
            s.append(p.from[i]).append('>').append(p.to[i]).append(' ').append(p.offer[i]).append(' ').append(p.state[i]).append(' ').append(p.roll[i]).append(' ').append(g.half[i][0]).append(' ')
                .append(g.half[i][1]).append(';');
        for (int a = 0; a < P; a++) for (int b = 0; b < P; b++) s.append(p.trust[a][b]).append(g.caught[a][b] ? '!' : ',');
        return s.toString();
    }

    static boolean toldUp(int h) {
        return (h >> 5 & 1) != 0;
    }

    static int lies, caughtAll, lastPlaces;

    static String series(int me, int others, boolean muted) {
        int first = 0, places = 0, made = 0, broken = 0;
        long mine = 0, all = 0;
        lies = caughtAll = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TipTicker g = new TipTicker();
            g.mute[0] = muted;
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
            g.start(seed, b);
            if (!toEnd(g)) return "안 끝난 판: 시드 " + seed;
            if (g.place(0) == 1) first++;
            places += g.place(0);
            mine += g.worth(0);
            for (int s = 0; s < P; s++) all += g.worth(s);
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) made++;
                if (g.pact.state[p] == Pact.BROKEN) broken++;
                for (int side = 0; side < 2; side++) if (TipTicker.lie(g.half[p][side])) lies++;
            }
            for (int a = 0; a < P; a++) for (int c = 0; c < P; c++) if (g.caught[a][c]) caughtAll++;
        }
        lastPlaces = places;
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 일곱 100판" + (muted ? " (약속 없이)" : "") + ": 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 재산 평균 "
            + mine / 100 + "냥 (자리 평균 " + all / 800 + "냥), 맞바꾸기 " + made + "건 가운데 깨진 것 " + broken + "건, 거짓 귀띔 " + lies + "개";
    }

    public static void main(String[] args) {
        int[] buf = new int[Pact.LINES];

        // ---- (1) the tips ----
        int wrongDeal = 0, wrongTip = 0, told = 0, floorSat = 0, lowest = TipTicker.START;
        for (int seed = 1; seed <= 40; seed++) {
            TipTicker g = game(seed, seed % 3, (seed + 1) % 3);
            for (int r = 0; r < TipTicker.ROUNDS; r++) {
                boolean[] cell = new boolean[TIMES * SHOPS];
                for (int i = 0; i < TIPS; i++) {
                    int c = g.tipT[r][i] * SHOPS + g.tipK[r][i];
                    if (c < 0 || c >= cell.length || cell[c]) wrongDeal++;
                    else cell[c] = true;
                }
            }
            for (int s = 0; s < P; s++) {
                int has = 0;
                for (int i = 0; i < TIPS; i++) if (TipTicker.holds(s, i)) has++;
                boolean[] six = new boolean[TIPS];
                for (int j = 0; j < 6; j++) {
                    int i = TipTicker.mine(s, j);
                    if (six[i] || !TipTicker.holds(s, i)) wrongDeal++;
                    six[i] = true;
                }
                if (has != 6) wrongDeal++;
                for (int o = 0; o < P; o++) {
                    int both = 0;
                    for (int i = 0; i < TIPS; i++) if (TipTicker.holds(s, i) && TipTicker.holds(o, i)) both++;
                    boolean near = (s + 1) % P == o || (o + 1) % P == s;
                    if (o != s && both != (near ? 3 : 0)) wrongDeal++;
                }
            }
            for (int n = 0; n < CAP && !g.over; n++) { // every tip against what its time brings, in the round as played
                PlayCheck.turn(g);
                if (g.phase != TipTicker.P_MOVE || g.wait != TipTicker.MOVE_T) continue;
                for (int i = 0; i < TIPS; i++) {
                    if (g.tipT[g.round][i] != g.when) continue;
                    int d = g.price[g.tipK[g.round][i]] - g.was[g.tipK[g.round][i]];
                    told++;
                    if (d == 0 || d > 0 != g.up(g.round, i)) wrongTip++;
                }
                for (int k = 0; k < SHOPS; k++) {
                    lowest = Math.min(lowest, g.price[k]);
                    if (g.was[k] == TipTicker.FLOOR && g.price[k] == TipTicker.FLOOR) floorSat++;
                }
            }
            if (!g.over) wrongTip++;
        }
        ok(wrongDeal == 0, "(1) 귀띔 나누기: 라운드마다 스물네 개가 서로 다른 때와 가게이고, 한 자리가 여섯 개를 알고, 이웃한 두 자리가 꼭 셋씩 함께 알고, 이웃이 아닌 자리와는 0개다 (40판, 어긋난 곳 " + wrongDeal + ")");
        ok(wrongTip == 0 && told == 40 * 2 * TIPS, "(1) 받은 귀띔은 모두 참이다: 40판에서 그 때가 왔을 때 값이 귀띔과 같은 쪽으로 움직였다 (" + told + "개 가운데 틀린 것 " + wrongTip + ")");

        // ---- (2) seven shares a seat, fifteen on the market ----
        TipTicker g = game(2, -1, Game.NORMAL);
        boolean there = toTrade(g) && g.first == 0 && g.market[0] == TipTicker.SHARES;
        g.money[0] = 100000;
        for (int i = 0; i < 9; i++) PlayCheck.key(g, '6', Game.RIGHT);
        boolean seven = g.cq == TipTicker.CAP;
        PlayCheck.key(g, '5', Game.FIRE);
        seven &= g.own[0][0] == 7 && g.market[0] == 8 && g.money[0] == 100000 - 7 * TipTicker.START;
        PlayCheck.key(g, '5', Game.FIRE);
        seven &= g.own[0][0] == 7 && g.market[0] == 8 && "살 수 없어요".equals(g.notice);
        ok(there && seven, "(2) 한 가게 주식은 7주까지다: 수량은 7 에서 멈추고, 7주를 산 뒤 5 를 또 눌러도 7주 그대로이고 시장에 8주가 남는다");
        g.money[1] = g.money[2] = g.money[3] = 100000;
        int b1 = g.buy(1, 0, 7), b2 = g.buy(2, 0, 7), b3 = g.buy(3, 0, 1);
        boolean dry = b1 == 7 && b2 == 1 && b3 == 0 && g.market[0] == 0;
        PlayCheck.key(g, '#', 0);
        ok(dry && g.own[0][0] == 0 && g.market[0] == 7 && g.money[0] == 100000, "(2) 가게마다 15주다: 7주, 7주가 팔린 뒤 다음 자리는 1주만 사고 그다음 자리는 못 산다. 내가 7주를 팔면 시장에 7주가 돌아오고 돈도 돌아온다");
        g = game(2, -1, Game.NORMAL);
        toTrade(g);
        g.money[0] = 3 * TipTicker.START + 500;
        for (int i = 0; i < 9; i++) PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        ok(g.own[0][0] == 3 && g.money[0] == 500, "(2) 돈이 모자라면 살 수 있는 만큼만 산다: 6500냥으로 2000냥짜리 7주를 누르면 3주");

        // ---- (3) the floor ----
        g = game(3, Game.EASY, Game.EASY);
        g.price[0] = 300;
        g.move[0][0][0] = -800;
        g.price[1] = TipTicker.FLOOR;
        g.move[0][0][1] = -500;
        g.price[2] = TipTicker.FLOOR;
        g.move[0][0][2] = 300;
        PlayCheck.turn(g);
        ok(g.phase == TipTicker.P_MOVE && g.price[0] == 100 && g.price[1] == 100 && g.price[2] == 400 && g.was[0] == 300,
            "(3) 값 바닥 100냥: 300냥에서 800 내리면 100냥, 100냥에서 더 내리면 100냥 그대로, 100냥에서 300 오르면 400냥 (실제 값 " + g.price[0] + " " + g.price[1] + " " + g.price[2] + ")");
        ok(lowest >= TipTicker.FLOOR, "(3) 판에서: 40판 동안 가장 낮았던 값 " + lowest + "냥, 바닥에서 더 못 내려간 때 " + floorSat + "번");

        // ---- (4) money and shares are kept ----
        int leaks = 0, steps = 0, over7 = 0;
        for (int seed = 1; seed <= 30; seed++) {
            g = game(seed, seed % 3, (seed / 3) % 3);
            int[] want = new int[P];
            int[][] seen = new int[P][SHOPS];
            int at = -1;
            for (int s = 0; s < P; s++) want[s] = TipTicker.MONEY;
            for (int n = 0; n < CAP && !g.over; n++) {
                PlayCheck.turn(g);
                boolean rest = g.phase == TipTicker.P_BREAK; // between the rounds the last time's trades are still on the table
                if (!rest && at != g.round * TIMES + g.when) { // a new time: nobody has traded yet
                    at = g.round * TIMES + g.when;
                    seen = new int[P][SHOPS];
                }
                for (int k = 0; k < SHOPS; k++) {
                    int paid = g.phase == TipTicker.P_MOVE ? g.was[k] : g.price[k], sum = g.market[k];
                    for (int s = 0; s < P; s++) {
                        if (!rest) {
                            want[s] -= (g.did[s][k] - seen[s][k]) * paid;
                            seen[s][k] = g.did[s][k];
                        }
                        sum += g.own[s][k];
                        if (g.own[s][k] < 0 || g.own[s][k] > TipTicker.CAP) over7++;
                    }
                    if (sum != TipTicker.SHARES || g.market[k] < 0) leaks++;
                }
                for (int s = 0; s < P; s++) if (g.money[s] != want[s] || g.money[s] < 0) leaks++;
                steps++;
            }
            if (!g.over) leaks++;
        }
        ok(leaks == 0 && over7 == 0, "(4) 돈과 주식 보존: 30판의 모든 틱(" + steps + ")에서 가게마다 자리들의 주식과 시장의 주식을 더하면 15주이고, 자리마다 돈이 거래한 주식 수 x 그때 값만큼만 움직였고, 돈이 0 아래로 간 적이 없다 (어긋난 곳 "
            + leaks + ", 7주를 넘긴 곳 " + over7 + ")");

        // ---- (5) the ranking ----
        g = game(4, Game.EASY, Game.EASY);
        boolean ended = toEnd(g);
        int[] money = {5000, 4000, 5000, 0, 9000, 1000, 1000, 2000};
        for (int s = 0; s < P; s++) {
            g.money[s] = money[s];
            for (int k = 0; k < SHOPS; k++) g.own[s][k] = 0;
        }
        for (int k = 0; k < SHOPS; k++) g.price[k] = 1000;
        g.own[1][0] = 1;
        g.own[3][2] = 7;
        String places = "";
        for (int s = 0; s < P; s++) places += g.place(s);
        ok(ended && places.equals("33321776") && g.worth(3) == 7000 && g.score() == 5000, "(5) 재산 순위: 돈에 주식 수 x 마지막 값을 더해 많은 순이고 같으면 같은 등수다: " + places);

        // ---- the order of trading, the clock, the keys ----
        g = game(5, -1, Game.NORMAL);
        boolean order = true;
        for (int n = 0; n < 10; n++) {
            order &= toTrade(g) && g.first == (g.round * TIMES + g.when) % P;
            for (int a = 0; a < P; a++) {
                int s = (g.first + a) % P;
                order &= s == 0 || g.table.said(s) != null == a < g.turnAt;
            }
            order &= (g.first + g.turnAt) % P == 0;
            PlayCheck.key(g, '3', 0);
        }
        ok(order, "    차례: 먼저 거래하는 자리가 때마다 한 자리씩 밀리고, 내 차례에는 나보다 먼저 한 자리의 거래만 자리 띠에 있다 (열 때)");
        g = game(6, -1, Game.NORMAL);
        int turns = 0, longest = 0, shortest = CAP, mine = 0;
        for (; turns < CAP && !g.over; turns++) {
            if (!g.busy && g.phase == TipTicker.P_TRADE) mine++;
            else if (mine > 0) {
                longest = Math.max(longest, mine);
                shortest = Math.min(shortest, mine);
                mine = 0;
            }
            PlayCheck.turn(g);
        }
        ok(g.over && longest == TipTicker.TRADE_T && shortest == TipTicker.TRADE_T && g.money[0] == TipTicker.MONEY && g.worth(0) == TipTicker.MONEY,
            "    시간 초과: 내 거래는 " + TipTicker.TRADE_T + "틱 뒤에 거래 없이 넘어가고, 아무것도 안 눌러도 판이 " + turns + "번의 루프(틱과 봇 계산)로 끝난다 (돈 " + g.money[0] + "냥 그대로)");
        g = game(7, -1, Game.NORMAL);
        toTrade(g);
        PlayCheck.key(g, '9', 0);
        boolean keys = g.table.scores;
        PlayCheck.key(g, '5', Game.FIRE);
        keys &= g.own[0][0] == 0;
        PlayCheck.key(g, '#', 0);
        keys &= !g.table.scores;
        PlayCheck.key(g, '9', 0);
        PlayCheck.key(g, '9', 0);
        keys &= !g.table.scores;
        PlayCheck.key(g, '7', 0);
        keys &= g.table.all;
        PlayCheck.key(g, '0', 0);
        keys &= !g.table.all && !g.tipsUp;
        PlayCheck.key(g, '0', 0);
        keys &= g.tipsUp && painted(g).indexOf("내 귀띔@") >= 0;
        PlayCheck.key(g, '5', Game.FIRE);
        keys &= g.own[0][0] == 0;
        PlayCheck.key(g, '0', 0);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '5', Game.FIRE);
        keys &= !g.tipsUp && g.own[0][1] == 1 && g.own[0][0] == 0;
        PlayCheck.key(g, '3', 0);
        ok(keys && g.phase != TipTicker.P_TRADE, "    키: 9 는 점수판(9 나 # 로 닫는다), 7 은 소문(7 이나 0 으로 닫는다), 0 은 내 귀띔. 무엇이 떠 있는 동안에는 5 가 사지 않는다. 3 은 다음 때");

        // ---- information: the moves to come and other seats' tips ----
        boolean found = false, same = true, differed = false;
        int shots = 0;
        for (int seed = 1; seed <= 20 && !found; seed++) {
            TipTicker a = game(seed, -1, Game.HARD), b = game(seed, -1, Game.HARD);
            int t = 4, k = -1;
            for (int c = 0; c < SHOPS && k < 0; c++) {
                boolean tipped = false;
                for (int i = 0; i < TIPS; i++) tipped |= a.tipT[0][i] == t && a.tipK[0][i] == c;
                if (!tipped && a.price[c] + a.move[0][t][c] > TipTicker.FLOOR) k = c;
            }
            if (k < 0) continue;
            found = true;
            b.move[0][t][k] = -b.move[0][t][k]; // a move nobody has a tip about goes the other way
            for (int n = 0; n < CAP && !(a.phase == TipTicker.P_MOVE && a.when == t); n++) {
                if (a.when == t - 1 && a.phase == TipTicker.P_TRADE && a.time == 60) { // my tips, opened for a while
                    PlayCheck.key(a, '0', 0);
                    PlayCheck.key(b, '0', 0);
                }
                same &= painted(a).equals(painted(b)) && books(a).equals(books(b)) && promises(a).equals(promises(b));
                shots++;
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            same &= books(a).equals(books(b)) && a.when == t && b.when == t; // every seat has traded at that time, and the same
            differed = a.price[k] != b.price[k];
        }
        ok(found && same && differed && shots > 400, "    정보 구조: 앞으로 올 값은 숨은 값이다. 아무도 귀띔을 못 받은 움직임 하나를 몰래 뒤집어도 그 때의 거래가 끝날 때까지 모든 자리의 거래와 약속, 화면(글자와 칠, " + shots
            + "장, 내 귀띔 창 포함)이 같고 그 뒤 값만 다르다 (어려움 봇)");
        found = false;
        boolean blind = true, sees = false, sameBooks = true;
        for (int seed = 1; seed <= 20 && !found; seed++) {
            TipTicker a = new TipTicker(), b = new TipTicker();
            for (int s = 0; s < P; s++) a.mute[s] = b.mute[s] = true;
            int[] lv = new int[P];
            for (int s = 0; s < P; s++) lv[s] = Game.NORMAL;
            a.start(seed, lv);
            b.start(seed, (int[]) lv.clone());
            int i = 4 * TipTicker.PAIR, t = a.tipT[0][i], k = a.tipK[0][i]; // a tip of seats 4 and 5 only
            if (t < 3) continue;
            found = true;
            b.move[0][t][k] = -b.move[0][t][k];
            int[] x = new int[SHOPS], y = new int[SHOPS];
            for (int s = 0; s < P; s++) {
                for (int at = 0; at < TIMES; at++) {
                    a.signal(s, at, Game.NORMAL, true, x);
                    b.signal(s, at, Game.NORMAL, true, y);
                    boolean eq = true;
                    for (int c = 0; c < SHOPS; c++) eq &= x[c] == y[c];
                    if (s == 4 || s == 5) sees |= !eq && at == t;
                    else blind &= eq;
                }
            }
            for (int n = 0; n < CAP && a.when < t - 1; n++) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                sameBooks &= books(a).equals(books(b));
            }
        }
        ok(found && blind && sees && sameBooks, "    정보 구조: 남의 귀띔도 숨은 값이다. 4번과 5번 자리만 아는 귀띔을 뒤집으면 그 둘이 보는 것만 달라지고 나머지 여섯 자리가 때마다 읽는 것은 그대로이며, 그 앞 때까지 모든 자리의 거래가 같다");

        // ---- promises ----
        g = game(8, -1, Game.NORMAL);
        Pact p = g.pact;
        boolean ready = toTrade(g) && g.when == 0;
        p.temper[3] = Pact.LOYAL;
        boolean yes = p.ask(0, 3, Pact.offer(Pact.SWAP, TipTicker.TRUE, 0)) == Pact.YES;
        int honest = p.last, h0 = g.half[honest][0], h1 = g.half[honest][1];
        yes &= h0 >= 0 && h1 >= 0 && TipTicker.holds(0, h0 & 31) && !TipTicker.holds(3, h0 & 31) && TipTicker.holds(3, h1 & 31) && !TipTicker.holds(0, h1 & 31);
        yes &= toldUp(h0) == g.up(0, h0 & 31) && toldUp(h1) == g.up(0, h1 & 31) && g.heardN[0] == 1 && g.heard[0][0] == honest * 2 + 1 && g.giver(g.heard[0][0]) == 3;
        ok(ready && yes, "    약속의 뜻: 「참 귀띔과 맞바꿔요」를 받은 의리형 자리는 내가 모르는 제 귀띔 하나를 참으로 주고, 나도 그 자리가 모르는 내 귀띔 하나를 참으로 준다");
        p.temper[3] = Pact.CALC;
        boolean early = p.keeps(honest, 3);
        int r0 = g.round, w0 = g.when;
        g.round = TipTicker.ROUNDS - 1;
        g.when = TipTicker.LATE - 1;
        early &= p.keeps(honest, 3);
        g.when = TipTicker.LATE;
        boolean late = !p.keeps(honest, 3);
        g.round = r0;
        g.when = w0;
        p.temper[3] = Pact.LOYAL;
        ok(early && late, "    약속의 뜻: 계산형은 다시 맞바꿀 때가 남아 있으면 참을 주고, 마지막 라운드 " + (TipTicker.LATE + 1) + "때부터는 거짓을 준다");
        p.temper[5] = Pact.FICKLE;
        p.temper[6] = Pact.FICKLE;
        boolean asked = p.ask(5, 0, Pact.offer(Pact.SWAP, TipTicker.BOT, 0)) == Pact.LATER && p.ui == Pact.U_IN;
        int liar = p.last;
        p.roll[liar] = 0; // its number has it break its word: (0 x 37 + 11) % 100 = 11 < 40
        PlayCheck.key(g, '5', Game.FIRE);
        asked &= p.ask(6, 0, Pact.offer(Pact.SWAP, TipTicker.BOT, 0)) == Pact.LATER;
        int keeper = p.last;
        p.roll[keeper] = 1; // and this one keep it: 48
        PlayCheck.key(g, '5', Game.FIRE);
        int f5 = g.half[liar][0], f6 = g.half[keeper][0];
        boolean words = asked && f5 >= 0 && f6 >= 0 && TipTicker.holds(5, f5 & 31) && toldUp(f5) != g.up(0, f5 & 31) && toldUp(f6) == g.up(0, f6 & 31)
            && toldUp(g.half[liar][1]) == g.up(0, g.half[liar][1] & 31);
        ok(words, "    약속의 뜻: 말을 안 지키는 자리가 준 귀띔은 같은 때 같은 가게의 반대 방향이고, 말을 지키는 자리가 준 귀띔은 참이다 (내가 받아 준 귀띔은 참으로 간다)");
        p.temper[2] = Pact.LOYAL;
        boolean lied = p.ask(0, 2, Pact.offer(Pact.SWAP, TipTicker.LIE, 0)) == Pact.YES;
        int mineLie = p.last, m0 = g.half[mineLie][0];
        lied &= m0 >= 0 && toldUp(m0) != g.up(0, m0 & 31);
        int t5 = g.tipT[0][f5 & 31], t2 = g.tipT[0][m0 & 31];
        boolean before = !g.caught[0][5] && !g.caught[2][0] && g.offers(0, 5, buf) + g.offers(0, 2, buf) == 4;
        boolean went = (t5 == 0 || past(g, 0, t5 - 1)) && !g.over && g.when == t5 && !g.caught[0][5]; // my turn at that time: its move is still to come
        went &= past(g, 0, t5) && !g.over && g.caught[0][5] && !g.caught[5][0] && !g.caught[0][6] && TipTicker.lie(g.half[liar][0]);
        boolean shut = g.offers(0, 5, buf) == 0 && g.offers(5, 0, buf) == 0; // my turn again: the two have nothing to say to each other
        g.caught[0][5] = false;
        boolean could = g.offers(0, 5, buf) == 2; // and that is the lie's doing: without it they still had tips to swap
        g.caught[0][5] = true;
        ok(lied && before && went && shut && could, "    약속의 뜻: 거짓 귀띔은 그 때(" + (t5 + 1) + "때)의 값이 움직이면 들킨다. 그 전에는 모르고, 들킨 뒤로는 그 자리와 서로 맞바꾸자고 할 수 없다");
        boolean round1 = past(g, 0, TIMES - 1);
        ok(round1 && p.state[liar] == Pact.BROKEN && p.trust[0][5] == -2 && p.trust[5][0] == 1 && p.state[honest] == Pact.KEPT && p.trust[0][3] == 1 && p.trust[3][0] == 1
            && p.state[keeper] == Pact.KEPT && p.state[mineLie] == Pact.BROKEN && p.trust[2][0] == -2 && p.grudge[2][0] && g.caught[2][0] && t2 >= 0,
            "    약속의 뜻: 맞바꾼 두 귀띔의 때가 다 지나면 약속이 지켜졌는지 정해진다. 거짓을 준 자리를 보는 믿음은 -2, 참을 준 자리는 +1 이고, 내가 거짓을 준 의리형 자리는 나를 -2 로 보고 판 끝까지 거절한다");

        String once = scripted(11), again = scripted(11);
        ok(once.equals(again) && once.indexOf(';') > 0 && !once.equals(scripted(12)), "    같은 시드와 같은 키면 약속과 그 결과(누가 누구에게 무엇을 참으로, 거짓으로 줬는지, 믿음, 들킨 자리, 돈과 주식)가 같다 (약속 " + count(once, ';') + "건)");

        // ---- the bots ----
        int bought = 0, missed = 0, blindBuys = 0;
        for (int seed = 1; seed <= 40; seed++) { // the first time of a round nobody talks in: a seat has its own tips and nothing else
            TipTicker q = new TipTicker();
            int[] lv = new int[P];
            for (int s = 0; s < P; s++) {
                q.mute[s] = true;
                lv[s] = Game.NORMAL;
            }
            q.start(seed, lv);
            PlayCheck.turn(q);
            for (int s = 0; s < P; s++) {
                boolean knows = false;
                for (int j = 0; j < 6; j++) {
                    int i = TipTicker.mine(s, j), k = q.tipK[0][i];
                    if (q.tipT[0][i] != 0) continue;
                    knows = true;
                    if (q.up(0, i) ? q.did[s][k] > 0 : q.did[s][k] == 0) bought++;
                    else if (q.money[s] >= q.was[k]) missed++; // it had the money and did not do what the tip says
                }
                for (int k = 0; !knows && k < SHOPS; k++) if (q.did[s][k] != 0) blindBuys++;
            }
        }
        ok(bought > 40 && missed == 0 && blindBuys == 0, "    봇은 아는 귀띔대로 사고판다: 말을 안 거는 보통 봇 여덟의 첫 때 40판에서, 제 귀띔이 오른다는 가게는 사고 내린다는 가게는 안 산 것이 " + bought + "번 모두이고, 그 때의 귀띔이 없는 자리는 아무것도 안 샀다");
        g = game(9, Game.NORMAL, Game.NORMAL);
        p = g.pact;
        p.temper[6] = Pact.LOYAL;
        boolean swapped = p.ask(2, 6, Pact.offer(Pact.SWAP, TipTicker.BOT, 0)) == Pact.YES;
        int hh = g.half[p.last][0], tt = g.tipT[0][hh & 31], kk = g.tipK[0][hh & 31], sign = toldUp(hh) ? 1 : -1;
        int[] sig = new int[SHOPS];
        g.signal(6, tt, Game.NORMAL, false, sig);
        boolean weighed = swapped && sig[kk] == sign * TipTicker.TOLD_W;
        p.trust[6][2] = 3;
        g.signal(6, tt, Game.NORMAL, false, sig);
        weighed &= sig[kk] == sign * (TipTicker.TOLD_W + 3);
        p.trust[6][2] = -3;
        g.signal(6, tt, Game.NORMAL, false, sig);
        weighed &= sig[kk] == 0;
        g.signal(6, tt, Game.EASY, false, sig);
        weighed &= sig[kk] == sign * TipTicker.EASY_W;
        p.trust[6][2] = 0;
        g.caught[6][2] = true;
        g.signal(6, tt, Game.HARD, false, sig);
        weighed &= sig[kk] == 0;
        ok(weighed, "    봇은 들은 귀띔을 믿음으로 단다: 보통과 어려움은 믿음 0 이면 " + TipTicker.TOLD_W + ", 믿음 +3 이면 " + (TipTicker.TOLD_W + 3) + ", 믿음 -3 이거나 거짓말을 들킨 자리의 말이면 0 (제 귀띔은 " + TipTicker.OWN_W
            + "). 쉬움은 누구 말이든 " + TipTicker.EASY_W);

        String line = series(Game.HARD, Game.EASY, false);
        ok(line.equals(series(Game.HARD, Game.EASY, false)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY, false));
        System.out.println("     " + series(Game.EASY, Game.EASY, false));
        System.out.println("     " + series(Game.HARD, Game.NORMAL, false));
        System.out.println("     " + series(Game.HARD, Game.HARD, false));
        String with = series(Game.NORMAL, Game.NORMAL, false);
        int p1 = lastPlaces;
        String without = series(Game.NORMAL, Game.NORMAL, true);
        int p2 = lastPlaces;
        System.out.println("     " + with);
        System.out.println("     " + without);
        int w1 = number(with, "재산 평균 "), w2 = number(without, "재산 평균 "), f1 = number(with, "1등 "), f2 = number(without, "1등 ");
        System.out.println("     약속 있음 대 없음 (보통 여덟, 0번 자리만 약속을 끈다, 같은 시드 100판): 1등 " + f1 + "번 대 " + f2 + "번, 평균 " + p1 / 100 + "." + p1 % 100 / 10 + p1 % 10 + "등 대 " + p2 / 100 + "." + p2 % 100 / 10
            + p2 % 10 + "등, 재산 평균 " + w1 + "냥 대 " + w2 + "냥 (약속을 쓰면 " + (w1 - w2) + "냥 많다)");
        if (bad > 0) System.exit(1);
    }

    /** A round played by a fixed list of keys: a buy, 말 걸기 at every turn (a true tip first, then false ones), a bot's offer taken. */
    static String scripted(long seed) {
        TipTicker g = game(seed, -1, Game.NORMAL);
        for (int n = 0; n < 2 * TIMES && !g.over; n++) {
            for (int c = 0; c < CAP && !g.over && (g.busy || g.phase != TipTicker.P_TRADE); c++) PlayCheck.turn(g);
            if (g.over) break;
            if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '5', Game.FIRE);
            PlayCheck.key(g, '*', 0);
            for (int i = 0; i < n % 4; i++) PlayCheck.key(g, '6', Game.RIGHT);
            PlayCheck.key(g, '5', Game.FIRE);
            if (n % 2 == 1) PlayCheck.key(g, '8', Game.DOWN);
            PlayCheck.key(g, '5', Game.FIRE);
            if (g.pact.talking()) PlayCheck.key(g, '*', 0);
            for (int i = 0; i < 12; i++) PlayCheck.turn(g);
            PlayCheck.key(g, '3', 0);
        }
        return promises(g) + books(g);
    }

    static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    /** The whole number after {@code key} in {@code line}. */
    static int number(String line, String key) {
        int i = line.indexOf(key) + key.length(), v = 0;
        while (i < line.length() && Character.isDigit(line.charAt(i))) v = v * 10 + line.charAt(i++) - '0';
        return v;
    }

    static final String PINNED = "어려움 하나와 쉬움 일곱 100판: 1등 25번, 평균 3.06등, 재산 평균 26339냥 (자리 평균 21337냥), 맞바꾸기 1864건 가운데 깨진 것 407건, 거짓 귀띔 457개";
}
