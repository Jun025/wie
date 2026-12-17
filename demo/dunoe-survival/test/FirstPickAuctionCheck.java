/*
 * 먼저 고르기 경매 (G63): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a promise does, the value a coin left over should have, and 100 seeded rounds of bots whose outcome is
 * pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

public class FirstPickAuctionCheck {
    static int bad;
    static final int P = FirstPickAuction.P, ADD = FirstPickAuction.ADD, SUB = FirstPickAuction.SUB, MUL = FirstPickAuction.MUL, DIV = FirstPickAuction.DIV;
    static final int P_BID = FirstPickAuction.P_BID, P_PICK = FirstPickAuction.P_PICK, P_SWAP = FirstPickAuction.P_SWAP, P_FORM = FirstPickAuction.P_FORM,
        P_GUESS = FirstPickAuction.P_GUESS, P_OPEN = FirstPickAuction.P_OPEN;
    /** No round is longer than this many loop turns; a loop that gets here says so instead of hanging. */
    static final int CAP = 20000;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static FirstPickAuction game(long seed, int me, int others) {
        FirstPickAuction g = new FirstPickAuction();
        start(g, seed, me, others);
        return g;
    }

    static void start(FirstPickAuction g, long seed, int me, int others) {
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
    }

    static boolean myCall(FirstPickAuction g) {
        return !g.busy && g.phase == P_BID && g.bot[g.turn] < 0;
    }

    static boolean myPick(FirstPickAuction g) {
        return !g.busy && g.phase == P_PICK && g.bot[g.picker()] < 0 && g.picks < P - 1;
    }

    /** One step of a person who does as little as can be done: drops out, takes the tile under the cursor, turns offers down, moves on. */
    static void step(FirstPickAuction g) {
        if (g.busy) PlayCheck.turn(g);
        else if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
        else if (myCall(g)) PlayCheck.key(g, '#', 0);
        else if (myPick(g) || g.phase == P_SWAP || g.phase == P_FORM || g.phase == P_GUESS) PlayCheck.key(g, '5', Game.FIRE);
        else PlayCheck.turn(g);
    }

    /** On to the moment the person may act in {@code phase} of round {@code round} (0 ~ 3). False if the round never gets there. */
    static boolean to(FirstPickAuction g, int phase, int round) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == phase && g.round == round && (phase != P_BID || myCall(g)) && (phase != P_PICK || myPick(g)) && g.pact.ui != Pact.U_IN) return true;
            step(g);
        }
        return false;
    }

    static boolean finish(FirstPickAuction g, boolean passive) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (passive) step(g);
            else PlayCheck.turn(g);
        }
        return g.over;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(FirstPickAuction g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** What the bots have done and settled so far, as text: the calls, the picks, the coins, the promises, the guesses of every seat but {@code but}. */
    static String moves(FirstPickAuction g, int but) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.round).append('/').append(g.turn).append('/').append(g.high).append('/').append(g.winner).append('/').append(g.picks).append(' ');
        for (int i = 0; i < P; i++) {
            s.append(g.coins[i]).append(',').append(g.call[i]).append(',').append(g.in[i] ? 1 : 0).append(',');
            for (int r = 0; r < FirstPickAuction.ROUNDS; r++) s.append(g.hand[i][r]).append(',');
            if (i != but) for (int t = 0; t < P; t++) s.append(g.guess[i][t]).append(',');
        }
        Pact p = g.pact;
        for (int i = 0; i < p.np; i++) s.append(p.from[i]).append('>').append(p.to[i]).append(':').append(p.offer[i]).append('=').append(p.state[i]).append(' ');
        return s.toString();
    }

    static String tenth(int sum, int n) {
        int v = sum * 100 / n;
        return (v < 0 ? "-" : "") + Math.abs(v) / 100 + "." + Math.abs(v) % 100 / 10 + Math.abs(v) % 10;
    }

    /** 100 seeded rounds, seat 0 a bot of level {@code me} among five of {@code others}: {1등, 등수 합, 점수 합, 모든 자리 점수 합, 낸 동전 합(모두), 맞바꾸기, 맞힌 번호, 끝난 약속, 깨진 약속, 0번이 낸 동전}. */
    static int[] run(int me, int others, int worth, boolean hoard, boolean mute) {
        int[] out = new int[10];
        FirstPickAuction g = new FirstPickAuction();
        g.coinWorth = worth;
        g.hoard[0] = hoard;
        g.mute[0] = mute;
        for (int seed = 1; seed <= 100; seed++) {
            start(g, seed, me, others);
            if (!finish(g, false)) return null;
            if (g.place(0) == 1) out[0]++;
            out[1] += g.place(0);
            out[2] += g.total[0];
            out[9] += g.paid[0];
            for (int s = 0; s < P; s++) {
                out[3] += g.total[s];
                out[4] += g.paid[s];
                out[6] += g.hits[s];
            }
            for (int p = 0; p < g.pact.np; p++) {
                boolean swap = Pact.kind(g.pact.offer[p]) == Pact.SWAP, done = g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN;
                if (swap && done) out[5]++;
                if (!swap && done) out[7]++;
                if (!swap && g.pact.state[p] == Pact.BROKEN) out[8]++;
            }
        }
        return out;
    }

    static String series(int me, int others) {
        int[] r = run(me, others, 1, false, false);
        if (r == null) return "끝나지 않은 판이 있다";
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 다섯 100판: 1등 " + r[0] + "번, 평균 " + tenth(r[1], 100) + "등, 점수 평균 " + tenth(r[2], 100) + "점 (자리 평균 " + tenth(r[3], 600)
            + "점), 먼저 고르는 값으로 한 판에 나간 동전 " + tenth(r[4], 100) + "개, 맞바꾸기 " + r[5] + "건, 맞힌 번호 " + r[6] + "개, 안 맞히기 약속 " + r[7] + "건 가운데 깨진 것 " + r[8] + "건";
    }

    public static void main(String[] args) {
        // ---- (1) the score table, at its edges ----
        int[] at = {10, 9, 11, 8, 12, 7, 13, 6, 14, 5, 15, 4, 16, 0, -3, 40}, want = {20, 15, 15, 11, 11, 8, 8, 6, 6, 5, 5, 0, 0, 0, 0, 0};
        String table = "";
        boolean edges = true;
        for (int i = 0; i < at.length; i++) {
            edges &= FirstPickAuction.points(at[i]) == want[i];
            table += " " + at[i] + "=" + FirstPickAuction.points(at[i]);
        }
        ok(edges, "(1) 점수표 경계: 10 은 20점, 9 와 11 은 15, 8 과 12 는 11, 7 과 13 은 8, 6 과 14 는 6, 5 와 15 는 5, 4 와 16 부터는 0점:" + table);
        FirstPickAuction g = game(11, -1, Game.NORMAL);
        boolean there = to(g, P_FORM, 3);
        if (there) { // my number 4, the numbers 3 and 2, the signs + and x: put there by hand
            g.num[0] = 4;
            g.offer[1][g.hand[0][1]] = 3;
            g.offer[3][g.hand[0][3]] = 2;
            g.offer[0][g.hand[0][0]] = ADD;
            g.offer[2][g.hand[0][2]] = MUL;
        }
        int v0 = there ? g.valueOf(0) : -99;
        if (there) PlayCheck.key(g, '2', Game.UP); // the signs the other way round: 4 x 3 + 2
        int v1 = there ? g.valueOf(0) : -99;
        if (there) PlayCheck.key(g, '6', Game.RIGHT); // the next order of the numbers: 4 x 2 + 3
        int v2 = there ? g.valueOf(0) : -99;
        String screen = there ? painted(g) : "";
        if (there) PlayCheck.key(g, '5', Game.FIRE);
        boolean guessing = g.phase == P_GUESS;
        boolean done = there && finish(g, true);
        ok(there && done && guessing && v0 == 10 && v1 == 14 && v2 == 11 && screen.indexOf("값 11, 15점@") >= 0 && g.value[0] == 11 && g.pts[0] == 15
            && g.total[0] == 15 + FirstPickAuction.HIT * (g.hits[0] - g.hitBy[0]) + g.coins[0] * g.coinWorth,
            "(1) 판에서: 내 번호 4, 숫자 3 과 2, 더하기와 곱하기로 4 + 3 x 2 = " + v0 + ", 기호를 바꾸면(2) 4 x 3 + 2 = " + v1 + ", 숫자 자리를 넘기면(6) 4 x 2 + 3 = " + v2
                + " 이고 화면에 「값 11, 15점」. 정하면 수식 점수 " + g.pts[0] + "점이 합(" + g.total[0] + "점 = 수식 + 맞힌 번호 3점씩 - 들킨 번호 3점씩 + 남은 동전)에 든다");

        // ---- (2) the order of the signs, and where the fraction goes ----
        int[][] sums = {{2, ADD, 3, MUL, 4, 14}, {2, MUL, 3, ADD, 4, 10}, {10, SUB, 2, MUL, 3, 4}, {7, DIV, 2, MUL, 4, 14}, {9, DIV, 2, ADD, 6, 10}, {1, ADD, 12, DIV, 5, 3},
            {5, SUB, 1, DIV, 2, 4}, {1, SUB, 7, DIV, 2, -2}, {8, DIV, 3, DIV, 2, 1}, {12, DIV, 5, SUB, 1, 1}, {3, SUB, 5, SUB, 9, -11}, {6, MUL, 5, DIV, 4, 7}};
        String[] sign = {"+", "-", "x", "/"};
        String worked = "";
        boolean right = true;
        for (int[] s : sums) {
            int v = FirstPickAuction.calc(s[0], s[1], s[2], s[3], s[4]);
            right &= v == s[5];
            worked += " " + s[0] + sign[s[1]] + s[2] + sign[s[3]] + s[4] + "=" + v;
        }
        ok(right, "(2) 곱하기와 나누기 먼저, 끝까지 셈한 뒤 소수점 아래를 버린다 (7/2x4 는 14 이지 3x4 가 아니다, 5-1/2 는 4, 1-7/2 는 0 쪽으로 버려 -2):" + worked);
        boolean cells = true;
        String off = "";
        for (int m = 1; m <= 12; m++) for (int t = 0; t < 4; t++) {
            long sum = 0;
            for (int u = 0; u < 4; u++) for (int x = 1; x <= 12; x++) for (int y = x + 1; y <= 12; y++) sum += FirstPickAuction.WEIGHT[u] * FirstPickAuction.best(m, x, y, t, u);
            long cell = Math.round(sum * 10.0 / (6 * 66));
            if (cell != FirstPickAuction.FIRST[m - 1][t] && off.length() == 0) off = " (번호 " + m + " 의 " + FirstPickAuction.SIGN[t] + ": 표 " + FirstPickAuction.FIRST[m - 1][t] + ", 셈 " + cell + ")";
            cells &= cell == FirstPickAuction.FIRST[m - 1][t];
        }
        ok(cells && FirstPickAuction.best(4, 3, 2, ADD, MUL) == 20 && FirstPickAuction.best(12, 11, 9, MUL, MUL) == 0,
            "(2) 다섯 타일로 낼 수 있는 가장 큰 점수는 열두 가지 늘어놓기에서 찾고, 첫 판 기호 값어치 표 48칸이 그 전수 계산(칸마다 수식 3,168개)과 같다" + off);

        // ---- (3) naming a number: +3 and -3 ----
        FirstPickAuction none = game(21, -1, Game.NORMAL), hit = game(21, -1, Game.NORMAL), miss = game(21, -1, Game.NORMAL);
        there = to(none, P_GUESS, 3) && to(hit, P_GUESS, 3) && to(miss, P_GUESS, 3);
        int target = 2, wrong = 0;
        if (there) {
            PlayCheck.key(hit, '6', Game.RIGHT);
            PlayCheck.key(miss, '6', Game.RIGHT);
            for (int n = 0; n < 13 && hit.guess[0][target] != hit.num[target]; n++) PlayCheck.key(hit, '2', Game.UP);
            for (int n = 0; n < 13 && (miss.guess[0][target] == 0 || miss.guess[0][target] == miss.num[target]); n++) PlayCheck.key(miss, '8', Game.DOWN);
            wrong = miss.guess[0][target];
        }
        boolean named = there && hit.gSeat == target && hit.guess[0][target] == hit.num[target] && wrong != 0 && wrong != miss.num[target] && wrong != miss.num[0];
        done = there && finish(none, true) && finish(hit, true) && finish(miss, true);
        boolean others = true;
        for (int s = 1; s < P; s++) others &= s == target || hit.total[s] == none.total[s];
        for (int s = 0; s < P; s++) others &= miss.total[s] == none.total[s];
        ok(named && done && others && hit.total[0] == none.total[0] + 3 && hit.total[target] == none.total[target] - 3 && hit.hits[0] == none.hits[0] + 1 && hit.hitBy[target] == none.hitBy[target] + 1,
            "(3) 같은 판을 세 번: 고양이의 번호(" + hit.num[target] + ")를 맞히면 나는 +3 (" + none.total[0] + " → " + hit.total[0] + "점), 고양이는 -3 (" + none.total[target] + " → " + hit.total[target]
                + "점), 다른 자리는 그대로. 틀린 번호(" + wrong + ")를 대면 아무 점수도 안 바뀐다");

        // ---- (4) only the winner pays ----
        int lost = 0, won = 0, unfair = 0;
        String wrongPay = "";
        for (int seed = 1; seed <= 60; seed++) {
            g = game(seed, -1, seed % 2 == 0 ? Game.HARD : Game.EASY);
            int n = 0;
            while (n++ < CAP && g.busy) PlayCheck.turn(g);
            int mine = 0;
            boolean called = false;
            for (n = 0; n < CAP && g.phase == P_BID; n++) {
                if (!myCall(g)) {
                    PlayCheck.turn(g);
                } else if (!called) { // my first turn: three coins over the last call
                    PlayCheck.key(g, '2', Game.UP);
                    PlayCheck.key(g, '2', Game.UP);
                    mine = g.myBid;
                    PlayCheck.key(g, '5', Game.FIRE);
                    called = g.call[0] == mine;
                } else {
                    PlayCheck.key(g, '#', 0);
                }
            }
            if (g.phase != P_PICK || !called) continue;
            int callers = 0;
            boolean fair = g.coins[g.winner] == FirstPickAuction.COINS - g.call[g.winner] && g.paid[g.winner] == g.call[g.winner] && g.call[g.winner] == g.high;
            for (int s = 0; s < P; s++) {
                if (g.call[s] > 0) callers++;
                if (s != g.winner) fair &= g.coins[s] == FirstPickAuction.COINS && g.paid[s] == 0;
            }
            if (!fair && wrongPay.length() == 0) wrongPay = " — 시드 " + seed + ": 이긴 자리 " + g.winner + " 가 부른 값 " + g.call[g.winner] + ", 동전 " + g.coins[0] + " " + g.coins[1] + " " + g.coins[2] + " " + g.coins[3] + " " + g.coins[4] + " " + g.coins[5];
            if (!fair) unfair++;
            if (g.winner == 0) won++;
            else if (callers >= 2) lost++;
        }
        g = game(5, Game.NORMAL, Game.NORMAL);
        for (int s = 0; s < P; s++) g.hoard[s] = true;
        start(g, 5, Game.NORMAL, Game.NORMAL);
        int n = 0;
        while (n++ < CAP && (g.busy || g.phase < P_PICK)) PlayCheck.turn(g);
        boolean last = g.phase == P_PICK && g.high == 0 && g.winner == ((g.lead + P - 1) % P);
        for (int s = 0; s < P; s++) last &= g.coins[s] == FirstPickAuction.COINS;
        ok(unfair == 0 && lost >= 3 && won >= 3 && last, "(4) 이긴 사람만 낸다: 내가 3개를 더 불렀다가 진 판 " + lost + "개에서 내 동전은 20개 그대로이고 이긴 자리만 제가 부른 값을 냈다. 내가 이긴 판 " + won
            + "개에서는 나만 내가 부른 값을 냈다. 아무도 안 부르면 마지막까지 남은 자리(선의 앞자리)가 0개로 먼저 고른다" + wrongPay);

        // ---- (5) the picks go against the order of the seats, from the winner ----
        boolean order = true;
        String orders = "";
        for (int seed = 1; seed <= 25; seed++) {
            g = game(seed, Game.HARD, Game.NORMAL);
            for (int r = 0; r < FirstPickAuction.ROUNDS; r++) {
                String seq = "";
                int pick = 0, guard = 0;
                while (guard++ < CAP && !g.over && !(g.round == r && g.phase == P_PICK && !g.busy)) PlayCheck.turn(g);
                int winner = g.winner;
                while (guard++ < CAP && g.round == r && g.phase == P_PICK) {
                    int who = g.picker(), had = g.picks;
                    PlayCheck.turn(g);
                    if (g.picks == had && g.phase == P_PICK) continue;
                    order &= who == ((winner - pick) % P + P) % P && g.hand[who][r] >= 0 && Integer.bitCount(g.avail[who][r]) == P - pick;
                    seq += who;
                    pick++;
                }
                order &= pick == P;
                if (seed == 1) orders += " " + seq;
            }
            order &= finish(g, false);
            int[] signs = new int[4];
            boolean[] seen = new boolean[13], own = new boolean[13];
            for (int s = 0; s < P; s++) {
                order &= !own[g.num[s]] && g.num[s] >= 1 && g.num[s] <= 12;
                own[g.num[s]] = true;
                signs[g.tile(s, 0)]++;
                signs[g.tile(s, 2)]++;
                order &= !seen[g.tile(s, 1)] && !seen[g.tile(s, 3)];
                seen[g.tile(s, 1)] = seen[g.tile(s, 3)] = true;
            }
            order &= signs[ADD] == 4 && signs[SUB] == 4 && signs[MUL] == 2 && signs[DIV] == 2;
        }
        ok(order, "(5) 고르는 순서: 이긴 자리부터 자리 번호를 거꾸로 돌며 하나씩 (25판 x 4판, 첫 판의 순서:" + orders
            + "). 끝나면 여섯 자리가 기호 둘과 숫자 둘씩을 들고 있고, 기호는 판마다 더하기 둘 빼기 둘 곱하기 하나 나누기 하나, 숫자는 1 ~ 12 가 한 번씩이다");

        // ---- out of time ----
        g = game(8, -1, Game.NORMAL);
        n = 0;
        while (n++ < CAP && !myCall(g) && !g.over) PlayCheck.turn(g);
        int waited = 0, first = -1, picked = 0;
        while (waited < CAP && myCall(g)) {
            PlayCheck.turn(g);
            waited++;
        }
        boolean dropped = waited == FirstPickAuction.BID_T && !g.in[0] && g.coins[0] == FirstPickAuction.COINS;
        boolean leftmost = true;
        for (n = 0; n < CAP && !g.over; n++) {
            if (myPick(g)) {
                first = 0;
                while (g.holder[g.round][first] >= 0) first++;
                int r = g.round, t = 0;
                while (t < CAP && g.hand[0][r] < 0) {
                    PlayCheck.turn(g);
                    t++;
                }
                leftmost &= t == FirstPickAuction.PICK_T && g.hand[0][r] == first;
                picked++;
            } else {
                PlayCheck.turn(g);
            }
        }
        boolean silent = true;
        for (int t = 1; t < P; t++) silent &= g.guess[0][t] == 0;
        ok(dropped && leftmost && picked >= 1 && g.over && g.arr[0] == 0 && silent, "    시간 초과: 부를 차례에 " + FirstPickAuction.BID_T + "틱이 지나면 빠지고(동전 그대로), 고를 차례에 " + FirstPickAuction.PICK_T
            + "틱이 지나면 맨 왼쪽 남은 타일을 갖는다(" + picked + "번). 키를 하나도 안 눌러도 판이 끝나고, 수식은 처음 늘어놓은 그대로, 댄 번호는 없다");

        // ---- what a seat knows ----
        informed();
        // ---- promises ----
        swaps();
        spares();
        sameKeys();
        // ---- the coin left over ----
        coins();
        // ---- the bots ----
        String line = series(Game.HARD, Game.NORMAL);
        ok(line.equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        int[] with = run(Game.NORMAL, Game.NORMAL, 1, false, false), without = run(Game.NORMAL, Game.NORMAL, 1, false, true);
        int[] withH = run(Game.HARD, Game.HARD, 1, false, false), withoutH = run(Game.HARD, Game.HARD, 1, false, true);
        System.out.println("     약속 있음 대 없음 (같은 100 시드, 0번 자리): 보통 여섯에서 약속을 쓰면 1등 " + with[0] + "번 평균 " + tenth(with[1], 100) + "등, 안 쓰면 1등 " + without[0] + "번 평균 "
            + tenth(without[1], 100) + "등 (차 " + (with[0] - without[0]) + "번, " + tenth(with[1] - without[1], 100) + "등). 어려움 여섯에서 쓰면 1등 " + withH[0] + "번 평균 " + tenth(withH[1], 100)
            + "등, 안 쓰면 1등 " + withoutH[0] + "번 평균 " + tenth(withoutH[1], 100) + "등 (차 " + (withH[0] - withoutH[0]) + "번, " + tenth(withH[1] - withoutH[1], 100) + "등)");
        if (bad > 0) System.exit(1);
    }

    /** The numbers every seat but {@code but} names, and where the round stands. */
    static String named(FirstPickAuction g, int but) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.opened).append(' ');
        for (int i = 0; i < P; i++) if (i != but) for (int t = 0; t < P; t++) s.append(g.guess[i][t]).append(',');
        return s.toString();
    }

    /** A number no seat has. */
    static int spareNumber(FirstPickAuction g) {
        for (int c = 1; c <= 12; c++) {
            boolean used = false;
            for (int s = 0; s < P; s++) used |= g.num[s] == c;
            if (!used) return c;
        }
        return 0;
    }

    /** The hidden value is a seat's number: another seat's is changed behind everyone's back, and nothing the others do or the screen shows may change until it is opened. */
    static void informed() {
        // During a round: 토끼(2번 자리)'s number is changed after the round's reckoning. Its own reckoning of this round stands
        // (it was made with the number it had), so every difference from here on would be another seat, or the screen, reading it.
        int rounds = 0, ticks = 0;
        String first = "";
        for (int seed = 1; seed <= 6; seed++) for (int r = 1; r <= 3; r += 2) {
            FirstPickAuction a = game(seed, -1, Game.HARD), b = game(seed, -1, Game.HARD);
            int guard = 0;
            while (guard++ < CAP && !a.over && !(a.round == r && a.phase == P_BID)) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            if (a.over) continue;
            b.num[2] = spareNumber(b);
            rounds++;
            while (guard++ < CAP && a.round == r && a.phase <= P_SWAP && !(a.phase == P_FORM)) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                ticks++;
                if (first.length() == 0 && (!moves(a, -1).equals(moves(b, -1)) || !painted(a).equals(painted(b)))) first = " — 시드 " + seed + " " + (r + 1) + "판째에 달라졌다";
            }
        }
        ok(rounds == 12 && first.length() == 0, "(정보) 남의 번호는 숨은 값이다: 토끼의 번호를 몰래 다른 번호로 바꿔도 그 판의 부르기, 고르기, 맞바꾸기와 화면(글자와 칠)이 " + ticks
            + "틱 내내 같다 (" + rounds + "판, 어려움 봇, 봇은 제 번호와 탁자 위 타일과 부른 값만 읽는다)" + first);
        // At the end: the number is changed before the others weigh it. Their guesses and the screen stay as they were until the seat opens.
        int games = 0, opened = 0;
        boolean same = true, shows = true;
        for (int seed = 1; seed <= 8; seed++) {
            FirstPickAuction a = game(seed, -1, seed % 2 == 0 ? Game.HARD : Game.NORMAL), b = game(seed, -1, seed % 2 == 0 ? Game.HARD : Game.NORMAL);
            int guard = 0;
            while (guard++ < CAP && !a.over && !(a.phase == P_FORM && a.busy)) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            if (a.over) continue;
            int was = b.num[2];
            b.num[2] = spareNumber(b);
            games++;
            while (guard++ < CAP && !a.over && !(a.phase == P_OPEN && a.opened >= 2)) { // up to 나 and 곰 open, 토끼 not yet
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                same &= named(a, 2).equals(named(b, 2)) && painted(a).equals(painted(b));
            }
            while (guard++ < CAP && !a.over && a.phase == P_OPEN && a.opened < 3) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            if (a.phase == P_OPEN && a.opened == 3) { // 토끼 is open now: its number is on the screen
                opened++;
                shows &= !painted(a).equals(painted(b)) && was != b.num[2];
            }
        }
        ok(games == 8 && same && opened == games && shows, "(정보) 끝에서도: 번호를 따지기 전에 토끼의 번호를 바꿔도 다른 봇이 대는 번호와, 수식을 만들고 번호를 대는 동안의 화면이 같다 (" + games
            + "판). 토끼 자리가 열리는 순간 비로소 화면이 달라진다 (" + opened + "판)");
    }

    /** A swap is done on the spot: tiles and coins change hands, both keep two signs and two numbers, and both trust each other a little more. */
    static void swaps() {
        FirstPickAuction g = null;
        int t = -1, u = -1;
        for (int seed = 1; seed <= 30 && u < 0; seed++) { // a round where two bots hold a sign other than mine
            g = game(seed, -1, Game.NORMAL);
            if (!to(g, P_SWAP, 0)) continue;
            t = u = -1;
            for (int s = 1; s < P; s++) {
                if (g.tile(s, 0) == g.tile(0, 0) || g.spare(0, s) >= 0) continue;
                if (t < 0) t = s;
                else if (u < 0 && g.tile(s, 0) != g.tile(t, 0)) u = s;
            }
        }
        if (u < 0) {
            ok(false, "(약속) 맞바꾸기: 바꿀 자리를 못 찾았다");
            return;
        }
        Pact p = g.pact;
        int[] lines = new int[Pact.LINES];
        int k = g.offers(0, t, lines), widest = 0;
        Font f = Font.getDefaultFont();
        p.uSeat = t;
        for (int i = 0; i < k; i++) widest = Math.max(widest, f.stringWidth(g.say(lines[i], -1)));
        for (int s = 1; s < P; s++) p.temper[s] = Pact.CALC; // no leaning either way: what decides is the reckoning
        int mine = g.hand[0][0], theirs = g.hand[t][0], mySign = g.tile(0, 0), theirSign = g.tile(t, 0);
        g.val10[t][mine] = 100; // 봇 t reckons my tile ten points, its own none: it gains by the swap
        g.val10[t][theirs] = 0;
        boolean yes = p.ask(0, t, FirstPickAuction.swap(0, 0)) == Pact.YES;
        boolean moved = g.hand[0][0] == theirs && g.hand[t][0] == mine && g.holder[0][mine] == t && g.holder[0][theirs] == 0 && g.tile(0, 0) == theirSign && g.tile(t, 0) == mySign
            && g.coins[0] == FirstPickAuction.COINS - g.paid[0] && p.state[p.last] == Pact.KEPT && p.trust[t][0] == 1 && p.trust[0][t] == 1;
        // 봇 u would lose two points by the swap: no alone, yes with two coins on top (a coin is a point), and the coins move.
        int had = g.coins[0], hadU = g.coins[u], uTile = g.hand[u][0];
        mine = g.hand[0][0];
        g.val10[u][mine] = 30;
        g.val10[u][uTile] = 50;
        boolean no = p.ask(0, u, FirstPickAuction.swap(0, 0)) == Pact.NO && g.hand[u][0] == uTile && g.hand[0][0] == mine;
        boolean paidFor = p.ask(0, u, FirstPickAuction.swap(2, 0)) == Pact.YES && g.hand[u][0] == mine && g.hand[0][0] == uTile && g.coins[0] == had - 2 && g.coins[u] == hadU + 2;
        boolean stale = g.gain(u, 0, false, FirstPickAuction.swap(0, 1), true) == -99 && g.gain(u, 0, false, FirstPickAuction.swap(30, 0), true) == -99;
        int tiles = 0;
        for (int s = 0; s < P; s++) if (g.hand[s][0] >= 0 && g.holder[0][g.hand[s][0]] == s) tiles++;
        // A bot's own offer to the person: the window is up, 5 takes it.
        int w = t, give = 3, mineNow = g.hand[0][0], wTile = g.hand[w][0];
        boolean window = g.tile(0, 0) != g.tile(w, 0) && p.ask(w, 0, FirstPickAuction.swap(give, 0)) == Pact.LATER && p.ui == Pact.U_IN;
        String words = window ? g.say(p.offer[p.uP], -1) : "";
        widest = Math.max(widest, f.stringWidth(words));
        int hadW = g.coins[w];
        had = g.coins[0];
        if (window) PlayCheck.key(g, '5', Game.FIRE);
        boolean taken = window && g.phase == P_SWAP && g.hand[0][0] == wTile && g.hand[w][0] == mineNow && g.coins[0] == had + give && g.coins[w] == hadW - give;
        ok(k >= 2 && k <= 5 && yes && moved && no && paidFor && stale && tiles == P && taken && widest <= 208,
            "(약속) 맞바꾸기는 그 자리에서 이뤄진다: 받아들이면 이번 판 타일이 서로 바뀌고(둘 다 타일 수 그대로) 믿음이 1씩 오른다. 2점 손해인 봇은 그냥은 싫다 하고 동전 2개를 얹으면 받는다(동전이 옮겨 간다). "
                + "지난 판의 제안과 없는 동전은 받지 않는다. 봇이 건 제안 「" + words + "」은 5 로 받는다. 내 제안은 " + k + "줄, 가장 넓은 줄 " + widest + "px");
    }

    /**
     * 「서로 번호 안 맞히기로 해요」 with four seats whose temperaments are set by hand. A seat that keeps its word names no
     * number for me; one that goes back on it does the opposite of what it promised: it names one.
     */
    static void spares() {
        int broke = 0, kept = 0, rounds = 0;
        String wrong = "";
        for (int seed = 1; seed <= 40; seed++) {
            FirstPickAuction g = game(seed, -1, Game.NORMAL);
            if (!to(g, P_SWAP, 0)) continue;
            Pact p = g.pact;
            int[] temper = {0, Pact.LOYAL, Pact.CALC, Pact.FICKLE, Pact.FICKLE, Pact.LOYAL};
            int[] made = new int[P];
            boolean all = true;
            for (int s = 1; s <= 4; s++) {
                p.temper[s] = temper[s];
                all &= p.ask(0, s, Pact.offer(Pact.SPARE, 0, 0)) == Pact.YES;
                made[s] = p.last;
            }
            if (!all) {
                wrong = " — 시드 " + seed + ": 약속이 서지 않았다";
                break;
            }
            p.roll[made[3]] = 4; // below 40: this one breaks its word
            p.roll[made[4]] = 80; // this one keeps it
            if (!finish(g, true)) {
                wrong = " — 시드 " + seed + ": 판이 끝나지 않았다";
                break;
            }
            rounds++;
            boolean narrow = g.ties[2][0] == 1; // 고양이 (계산형) has my number down to one: breaking pays
            if (narrow) broke++;
            else kept++;
            boolean fine = g.guess[1][0] == 0 && p.state[made[1]] == Pact.KEPT && p.trust[0][1] == 1
                && g.guess[3][0] != 0 && p.state[made[3]] == Pact.BROKEN && p.trust[0][3] == -2 && p.broke[3] >= 1
                && g.guess[4][0] == 0 && p.state[made[4]] == Pact.KEPT
                && (g.guess[2][0] != 0) == narrow && p.state[made[2]] == (narrow ? Pact.BROKEN : Pact.KEPT) && p.trust[0][2] == (narrow ? -2 : 1)
                && g.guess[5][0] != 0; // 펭귄 promised nothing and names a number as any bot does
            if (!fine && wrong.length() == 0)
                wrong = " — 시드 " + seed + ": 댄 번호 " + g.guess[1][0] + " " + g.guess[2][0] + " " + g.guess[3][0] + " " + g.guess[4][0] + " " + g.guess[5][0] + ", 고양이의 후보 " + g.ties[2][0];
        }
        ok(rounds == 40 && wrong.length() == 0 && broke >= 3 && kept >= 3, "(약속) 서로 번호 안 맞히기: 의리형 곰은 내 번호를 대지 않고, 깨기로 정해진 변덕형 여우(뽑힌 수 4)는 약속과 반대로 번호를 대서 "
            + "약속이 깨진 것으로 남고 내 믿음이 -2 가 된다. 지키는 변덕형 펭귄(80)은 대지 않는다. 계산형 고양이는 내 번호 후보가 하나로 좁혀진 판(" + broke + "판)에서는 깨고 둘 이상인 판(" + kept
            + "판)에서는 지킨다. 약속하지 않은 자리는 늘 번호를 댄다 (40판)" + wrong);
    }

    /** The same seed and the same keys: the same promises with the same outcomes. */
    static void sameKeys() {
        int[] keys = {'*', '4', '6', '5', '5', '2', '8', '#', '0', '9', '5', '*', '6'}, acts = {0, Game.LEFT, Game.RIGHT, Game.FIRE, Game.FIRE, Game.UP, Game.DOWN, 0, 0, 0, Game.FIRE, 0, Game.RIGHT};
        int made = 0, asked = 0;
        boolean same = true, over = true;
        for (int seed = 1; seed <= 10; seed++) {
            FirstPickAuction a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            java.util.Random ra = new java.util.Random(seed * 31), rb = new java.util.Random(seed * 31);
            for (int n = 0; n < CAP && !a.over; n++) {
                for (int side = 0; side < 2; side++) {
                    FirstPickAuction g = side == 0 ? a : b;
                    java.util.Random r = side == 0 ? ra : rb;
                    int pick = r.nextInt(3 * keys.length);
                    if (!g.busy && pick < keys.length) PlayCheck.key(g, keys[pick], acts[pick]);
                    if (!g.over) PlayCheck.turn(g);
                }
            }
            over &= a.over && b.over;
            Pact p = a.pact, q = b.pact;
            same &= p.np == q.np && moves(a, -1).equals(moves(b, -1));
            for (int i = 0; i < p.np && i < q.np; i++) {
                same &= p.roll[i] == q.roll[i] && p.told[i] == q.told[i];
                if (p.from[i] == 0) asked++;
                if (p.state[i] == Pact.KEPT || p.state[i] == Pact.BROKEN) made++;
            }
            for (int s = 0; s < P; s++) {
                same &= a.total[s] == b.total[s] && p.kept[s] == q.kept[s] && p.broke[s] == q.broke[s];
                for (int t = 0; t < P; t++) same &= p.trust[s][t] == q.trust[s][t];
            }
        }
        ok(over && same && asked >= 5 && made >= 10, "(약속) 같은 시드와 같은 키면 약속의 결과가 같다: 키를 섞어 누른 열 판을 두 번씩 (내가 건 말 " + asked + "번, 끝난 약속 " + made
            + "건: 누가 누구에게 무엇을, 받았는지, 지켰는지, 믿음, 점수까지 같다)");
    }

    /**
     * The plan leaves the points of a coin left over open, 1 or 2. Seat 0 keeps every coin (never calls) or calls as
     * the others do, over the same 100 seeds, at both values.
     */
    static void coins() {
        boolean ran = true;
        int[] worse = new int[3];
        for (int worth = 1; worth <= 2; worth++) for (int level = Game.NORMAL; level <= Game.HARD; level++) {
            int[] keep = run(level, level, worth, true, false), call = run(level, level, worth, false, false);
            if (keep == null || call == null) {
                ran = false;
                continue;
            }
            if (keep[1] > call[1]) worse[worth]++;
            System.out.println("     남은 동전 1개 " + worth + "점, " + Hub.LEVELS[level] + " 여섯 100판: 동전을 안 쓰는 자리는 1등 " + keep[0] + "번 평균 " + tenth(keep[1], 100) + "등 " + tenth(keep[2], 100)
                + "점, 같은 시드에서 평소대로 부르면 1등 " + call[0] + "번 평균 " + tenth(call[1], 100) + "등 " + tenth(call[2], 100) + "점 (낸 동전 " + tenth(call[9], 100) + "개). 한 판에 모두가 낸 동전 "
                + tenth(call[4], 100) + "개");
        }
        ok(ran && new FirstPickAuction().coinWorth == 1 && worse[1] == 2, "    남은 동전은 1개 1점으로 둔다: 1점일 때 동전을 안 쓰는 자리가 보통 여섯에서도 어려움 여섯에서도 평소대로 부르는 자리보다 평균 등수가 나쁘다 "
            + "(안 쓰는 것이 늘 이득이 아니다). 2점이면 한 판에 나가는 동전이 절반 아래로 줄어 경매가 얇아진다 (위 네 줄)");
    }

    static final String PINNED = "어려움 하나와 보통 다섯 100판: 1등 22번, 평균 2.99등, 점수 평균 35.70점 (자리 평균 34.26점), 먼저 고르는 값으로 한 판에 나간 동전 9.68개, 맞바꾸기 34건, 맞힌 번호 803개, 안 맞히기 약속 315건 가운데 깨진 것 140건";
}
