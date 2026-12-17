/*
 * 못 믿을 윷놀이 (G60): the rules the plan lists, checked on the game itself, what a betting bot can and cannot
 * know, how the four lie by their temperament, and 100 seeded rounds of bots whose outcome is pinned. Run by the
 * build; a FAIL fails it.
 */
import java.util.Arrays;
import javax.microedition.lcdui.Graphics;

public class BluffYutCheck {
    static int bad;
    static final int B = BluffYut.BETTORS, P = BluffYut.PLAYERS, N = BluffYut.PIECES;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** The three who bet: a bot's level each, or -1 for a seat the check plays by hand (it then never doubts or stakes unless told to). */
    static BluffYut game(long seed, int a, int b, int c) {
        BluffYut g = new BluffYut();
        g.start(seed, new int[] {a, b, c});
        return g;
    }

    /** A game the check bets in by hand, past the first stakes: {@code n} beads on player {@code p} to win. */
    static BluffYut hand(long seed, int p, int n) {
        BluffYut g = game(seed, -1, -1, -1);
        while (g.busy) PlayCheck.turn(g);
        g.pick(p, n);
        return g;
    }

    /** On to the next call that can be doubted (a hand-played seat stakes nothing on the way); false if the board is done first. */
    static boolean toCall(BluffYut g) {
        boolean left = g.phase != BluffYut.P_CALL;
        while (!g.over && (g.busy || g.phase != BluffYut.P_CALL || !left)) {
            if (g.phase == BluffYut.P_BET && !g.busy && g.bot[0] < 0) g.bet(0, 0);
            else PlayCheck.turn(g);
            left |= g.phase != BluffYut.P_CALL;
        }
        return !g.over;
    }

    /** The window runs out with nobody pressing; how many ticks that took. */
    static int pass(BluffYut g) {
        int t = 0;
        while (g.phase == BluffYut.P_CALL) {
            PlayCheck.turn(g);
            t++;
        }
        return t;
    }

    static int count(BluffYut g, int p, int place) {
        int n = 0;
        for (int i = 0; i < N; i++) if (g.pos[p][i] == place) n++;
        return n;
    }

    /** Every bead there is: with the three, on the table, staked, and with the bank (what it took less what it paid). */
    static int all(BluffYut g) {
        int n = g.table + g.bank;
        for (int d = 0; d < B; d++) n += g.beads[d] + g.winN[d] + g.nextN[d];
        return n;
    }

    static String painted(BluffYut g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** What a round of bots came to. */
    static int firsts, mine, theirs, doubts, rights, liesAll, liesCaught, capped, medianThrows, maxThrows, medianTicks, maxTicks;

    /** 100 seeded rounds: seat 0 at {@code me}, the two rivals at {@code rival}; {@code meek}: bit d set = bettor d never doubts. */
    static String series(int me, int rival, int meek) {
        int[] len = new int[100], ticks = new int[100];
        firsts = mine = theirs = doubts = rights = liesAll = liesCaught = capped = 0;
        for (int seed = 1; seed <= 100; seed++) {
            BluffYut g = new BluffYut();
            for (int d = 0; d < B; d++) g.meek[d] = (meek >> d & 1) != 0;
            g.start(seed, new int[] {me, rival, rival});
            int last = 0, shown = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                ticks[seed - 1]++;
                if (g.throwsN != last) {
                    last = g.throwsN;
                    if (g.thrown != g.called) liesAll++;
                }
                if (g.phase == BluffYut.P_SHOW && g.throwsN != shown) {
                    shown = g.throwsN;
                    if (g.show == BluffYut.S_LIE) liesCaught++;
                    if (g.doubter == 0 && (g.show == BluffYut.S_LIE || g.show == BluffYut.S_TRUE)) {
                        doubts++;
                        if (g.show == BluffYut.S_LIE) rights++;
                    }
                }
            }
            len[seed - 1] = g.throwsN;
            boolean two = false;
            for (int p = 0; p < P; p++) two |= g.home[p] >= BluffYut.GOAL;
            if (!two) capped++;
            if (g.place(0) == 1) firsts++;
            mine += g.beads[0];
            theirs += g.beads[1] + g.beads[2];
        }
        Arrays.sort(len);
        Arrays.sort(ticks);
        medianThrows = len[50];
        maxThrows = len[99];
        medianTicks = ticks[50];
        maxTicks = ticks[99];
        return "1등 " + firsts + "번, 구슬 평균 " + mine / 100 + "." + mine % 100 / 10 + mine % 10 + "개 (맞수 평균 " + theirs / 200 + "." + theirs % 200 / 20 + "개), 내 의심 " + doubts + "번 가운데 맞은 것 " + rights
            + "번, 거짓말 " + liesAll + "번 가운데 들킨 것 " + liesCaught + "번, 던지기 중앙값 " + medianThrows + "번 최대 " + maxThrows + "번, " + BluffYut.CAP + "번을 다 던진 판 " + capped;
    }

    public static void main(String[] args) {
        // ---- (1) the die ---- and, over 100 rounds of bots, what holds on every tick and at every throw
        int[] faces = new int[6];
        for (int f = 0; f < BluffYut.DIE.length; f++) faces[BluffYut.DIE[f]]++;
        ok(BluffYut.DIE.length == 10 && Arrays.equals(faces, new int[] {2, 2, 2, 2, 1, 1}), "(1) 주사위는 열 면이다: 도 2, 개 2, 걸 2, 윷 1, 모 1, 꽝 2");
        int[] thrown = new int[6], liesBy = new int[4], callsBy = new int[4];
        int throwsAll = 0, ticksAll = 0, kept = 0, duds = 0, dudsOk = 0, dud0 = 0, falseDud = 0, hidden = 0, hiddenFree = 0, ends = 0, endsOk = 0, bare = 0, right = 0, rightOk = 0, wrong = 0, wrongOk = 0, homes = 0;
        for (int seed = 1; seed <= 100; seed++) {
            BluffYut g = game(seed, seed % 3, (seed + 1) % 3, (seed + 2) % 3);
            int last = 0, table = 0, homeSum = 0;
            int[][] pos = new int[P][N];
            int[] beads, nextOn, nextN;
            while (!g.over) {
                boolean calling = g.phase == BluffYut.P_CALL;
                for (int p = 0; p < P; p++) pos[p] = (int[]) g.pos[p].clone();
                beads = (int[]) g.beads.clone();
                nextOn = (int[]) g.nextOn.clone();
                nextN = (int[]) g.nextN.clone();
                table = g.table;
                PlayCheck.turn(g);
                ticksAll++;
                if (all(g) == B * BluffYut.BEADS + BluffYut.TABLE) kept++;
                int p = g.who, gone = count(g, p, BluffYut.GONE), was = 0;
                for (int i = 0; i < N; i++) if (pos[p][i] == BluffYut.GONE) was++;
                if (g.throwsN != last) { // a throw was made in this step
                    last = g.throwsN;
                    throwsAll++;
                    thrown[g.thrown]++;
                    int temper = g.pact.temper[B + p];
                    callsBy[temper]++;
                    if (g.thrown != g.called) liesBy[temper]++;
                    if (g.called == 0 && g.thrown != 0) falseDud++;
                    if (g.called == 0) {
                        int far = -1;
                        for (int i = 0; i < N; i++) if (BluffYut.on(pos[p][i]) && (far < 0 || BluffYut.DIST[pos[p][i]] > BluffYut.DIST[pos[p][far]])) far = i;
                        if (far < 0) dud0++;
                        else duds++;
                        if (far < 0 ? g.show == BluffYut.S_DUD0 && Arrays.equals(pos[p], g.pos[p]) : g.show == BluffYut.S_DUD && gone == was + 1 && g.pos[p][far] == BluffYut.GONE) dudsOk++;
                    }
                }
                if (calling && g.phase != BluffYut.P_CALL) { // the window closed in this step
                    int d = g.doubter;
                    if (g.thrown == 0 && g.show == BluffYut.S_MOVE) {
                        hidden++;
                        if (gone == was) hiddenFree++;
                    }
                    if (g.show == BluffYut.S_LIE) {
                        right++;
                        boolean still = true; // the move was not made: nobody else's piece went anywhere, and one of the mover's left
                        for (int q = 0; q < P; q++) if (q != p) still &= Arrays.equals(pos[q], g.pos[q]);
                        if (still && gone == was + 1 && g.table == Math.max(0, table - 1) && g.beads[d] == beads[d] + table - g.table) rightOk++;
                    } else if (g.show == BluffYut.S_TRUE) {
                        wrong++;
                        int paid = g.mvTo == Yut.OUT && nextOn[d] == p ? 2 * nextN[d] : 0; // the move it doubted may be the piece it staked on coming home
                        if (gone == was && g.table == table + 1 && g.beads[d] == beads[d] - 1 + paid && count(g, p, g.mvTo) > 0) wrongOk++;
                    }
                }
                int sum = 0;
                for (int q = 0; q < P; q++) sum += g.home[q];
                if (sum > homeSum) homes++;
                homeSum = sum;
            }
            ends++;
            boolean two = false;
            for (int p = 0; p < P; p++) two |= g.home[p] >= BluffYut.GOAL;
            boolean none = true; // nobody at two pieces home: every throw was made, or no piece is left to move
            for (int p = 0; p < P; p++) none &= g.nearest(p) == 99;
            if (!two && none && g.throwsN < BluffYut.CAP) bare++;
            if (two ? g.home[g.winner] >= BluffYut.GOAL && g.throwsN <= BluffYut.CAP : none || g.throwsN == BluffYut.CAP) endsOk++;
        }
        boolean fair = true;
        String shares = "";
        for (int c = 0; c < 6; c++) {
            int tenths = thrown[c] * 1000 / throwsAll, want = c == 4 || c == 5 ? 100 : 200;
            fair &= Math.abs(tenths - want) <= 20;
            shares += " " + (c == 0 ? "꽝" : Yut.NAME[c]) + " " + tenths / 10 + "." + tenths % 10;
        }
        ok(fair, "(1) 판에서: 봇 100판의 던지기 " + throwsAll + "번에서 나온 몫(%)이" + shares + " 로 면 수와 맞는다 (어긋남 2 아래)");

        // ---- (2) a doubt, both ways ----
        BluffYut g = hand(7, 1, 3);
        toCall(g);
        int p = g.who, from = g.mvFrom, to = g.mvTo, waits = g.waiting(p);
        g.thrown = g.called; // the truth
        g.doubt(0);
        g.doubt(1); // too late: one doubt a call
        boolean truth = g.doubter == 0 && g.show == BluffYut.S_TRUE && g.beads[0] == 6 && g.table == 5 && g.beads[1] == 10 && count(g, p, to) == 1 && g.waiting(p) == waits - 1 && g.truths[p] == 1
            && count(g, p, BluffYut.GONE) == 0 && from == Yut.WAIT;
        ok(truth, "(2) 참말을 의심하면: 내 구슬 하나가 탁자로 가고(7개에서 6개, 탁자 4개에서 5개) 말은 댄 대로 간다. 먼저 누른 한 사람만 의심한다 (뒤에 누른 자리는 그대로 10개)");
        toCall(g);
        p = g.who;
        from = g.mvFrom;
        to = g.mvTo;
        int[][] before = new int[P][];
        for (int q = 0; q < P; q++) before[q] = (int[]) g.pos[q].clone();
        g.thrown = g.called % 5 + 1; // a lie
        g.doubt(0);
        boolean still = true;
        for (int q = 0; q < P; q++) if (q != p) still &= Arrays.equals(before[q], g.pos[q]);
        boolean lie = g.show == BluffYut.S_LIE && g.beads[0] == 7 && g.table == 4 && count(g, p, BluffYut.GONE) == 1 && still && g.lies[p] == 1 && g.wary[p] && all(g) == 34;
        String real = painted(g);
        ok(lie && real.indexOf("진짜 윷은 「" + Yut.NAME[g.thrown] + "」") >= 0, "(2) 거짓말을 의심하면: 탁자 구슬 하나를 얻고(6개에서 7개, 탁자 5개에서 4개) 옮기려던 말 하나가 판에서 빠지고 그 수는 두지 않는다. 진짜 윷이 화면에 뜬다");
        toCall(g);
        g.thrown = g.called;
        g.doubt(0);
        boolean cowed = !g.wary[p] && g.beads[0] == 6 && g.table == 5;
        toCall(g);
        g.table = 0;
        p = g.who;
        int goneWas = count(g, p, BluffYut.GONE);
        g.thrown = g.called % 5 + 1;
        g.doubt(0);
        boolean empty = g.show == BluffYut.S_LIE && g.beads[0] == 6 && g.table == 0 && count(g, p, BluffYut.GONE) == goneWas + 1;
        toCall(g);
        g.beads[0] = 0;
        g.doubt(0);
        ok(cowed && empty && g.doubter < 0 && g.phase == BluffYut.P_CALL, "(2) 탁자에 구슬이 없으면 거짓말을 맞혀도 얻는 것이 없고 말만 빠진다. 구슬이 없는 사람은 의심하지 못한다");
        ok(right > 50 && rightOk == right && wrong > 50 && wrongOk == wrong, "(2) 판에서: 봇 100판에서 맞은 의심 " + right + "번은 모두 탁자에서 한 개(있으면)를 얻고 말 하나가 빠지고 다른 말은 그대로다. 틀린 의심 " + wrong + "번은 모두 한 개를 탁자에 내고 말이 갔다");
        int firstOk = 0, firstSeen = 0, meFirst = 0, tried = 0;
        for (int seed = 1; seed <= 60 && firstSeen < 12; seed++) {
            BluffYut x = game(seed, Game.NORMAL, Game.NORMAL, Game.NORMAL), y = game(seed, -1, Game.NORMAL, Game.NORMAL);
            while (toCall(x)) {
                int early = -1;
                for (int d = B - 1; d >= 0; d--) if (x.pressAt[d] >= 0 && (early < 0 || x.pressAt[d] <= x.pressAt[early])) early = d;
                int pressing = 0;
                for (int d = 0; d < B; d++) if (x.pressAt[d] >= 0) pressing++;
                if (pressing < 2) continue;
                firstSeen++;
                int t = pass(x);
                if (x.doubter == early && t == x.pressAt[early]) firstOk++;
                break;
            }
            tried++;
            while (y.busy) PlayCheck.turn(y);
            y.pick(0, 1);
            if (toCall(y)) {
                PlayCheck.turn(y);
                PlayCheck.key(y, '5', Game.FIRE);
                if (y.doubter == 0) meFirst++;
            }
        }
        ok(firstSeen == 12 && firstOk == 12 && meFirst == tried, "(2) 먼저 누른 한 사람: 봇 여럿이 의심하려던 " + firstSeen + "번 모두 누르는 틱이 가장 이른 봇이 의심했다 (봇은 수준에 따라 3 ~ 14틱째에 누른다). 내가 첫 틱에 5 를 누르면 내가 먼저다");

        // ---- (3) 꽝 ----
        g = hand(8, 0, 1);
        toCall(g);
        p = g.who;
        g.pos[p][0] = 3;
        g.pos[p][1] = 22;
        g.pos[p][2] = 22;
        g.dud(p);
        boolean far = g.pos[p][0] == BluffYut.GONE && g.pos[p][1] == 22 && g.pos[p][2] == 22 && g.show == BluffYut.S_DUD;
        g.dud(p);
        far &= count(g, p, 22) == 1 && count(g, p, BluffYut.GONE) == 2;
        g.pos[p][2] = Yut.WAIT;
        g.dud(p);
        ok(far && g.show == BluffYut.S_DUD0 && count(g, p, BluffYut.GONE) == 2, "(3) 꽝을 대면 판 위의 제 말 하나가 빠진다: 집에서 가장 먼 말부터이고, 함께 선 말은 하나만 빠진다. 판 위에 말이 없으면 아무 일도 없다");
        ok(duds > 50 && dud0 > 20 && dudsOk == duds + dud0 && falseDud == 0, "(3) 판에서: 봇 100판에서 꽝을 댄 " + (duds + dud0) + "번 가운데 판 위에 말이 있던 " + duds + "번은 가장 먼 말 하나가 빠졌고 없던 " + dud0 + "번은 그대로다. 꽝이 아닌데 꽝이라 댄 적은 없다");
        ok(hidden > 100 && hiddenFree == hidden, "(3) 숨긴 꽝: 꽝을 다른 수로 대고 의심받지 않은 " + hidden + "번은 모두 말을 잃지 않고 댄 만큼 갔다");

        // ---- (4) twice and three times ---- (5) two pieces home
        g = hand(9, 0, 4); // four beads on the first to throw
        toCall(g);
        p = g.who;
        g.pos[p][0] = Yut.START;
        g.mvFrom = Yut.START;
        g.mvTo = Yut.OUT; // its piece on 20 goes home by this call
        pass(g);
        while (g.phase != BluffYut.P_BET || g.busy) PlayCheck.turn(g);
        boolean window = p == 0 && g.home[0] == 1 && !g.over && g.lastHome == 0;
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '8', Game.DOWN);
        for (int i = 0; i < 9; i++) PlayCheck.key(g, '6', Game.RIGHT); // no more than five
        PlayCheck.key(g, '#', 0);
        window &= g.nextOn[0] == 0 && g.nextN[0] == 5 && g.beads[0] == 1 && all(g) == 34;
        do toCall(g); while (!g.over && g.who != 0);
        int other = count(g, 1, Yut.OUT) + count(g, 2, Yut.OUT) + count(g, 3, Yut.OUT);
        for (int i = 0; i < N; i++) if (g.pos[0][i] == Yut.WAIT) {
            g.pos[0][i] = Yut.START;
            break;
        }
        g.mvFrom = Yut.START;
        g.mvTo = Yut.OUT;
        pass(g);
        boolean twice = g.beads[0] == 11 && g.winner == 0 && g.home[0] == 2;
        while (!g.over) PlayCheck.turn(g);
        ok(window && other == 0 && twice && g.beads[0] == 23 && g.bank == -13 && all(g) == 34 && g.place(0) == 1,
            "(4) 두 배와 세 배: 4개를 건 동물의 말이 들어오자 다음 말에 5개(4 6 으로 다섯까지)를 걸었고, 그 동물의 말이 또 들어와 10개를 받고(1개에서 11개) 그 동물이 이겨 12개를 받는다 (23개)");
        ok(g.over && g.phase == BluffYut.P_END && g.throwsN < BluffYut.CAP, "(5) 말 둘이 집에 들어오면 끝난다: " + g.throwsN + "번째 던지기에서 첫 동물의 둘째 말이 들어오자 판이 끝났다");
        g = hand(10, 2, 3);
        g.nextOn[0] = 1;
        g.nextN[0] = 2;
        g.beads[0] -= 2; // 5 left, 3 on player 2 to win, 2 on player 1's piece next
        g.settleNext(3);
        boolean lost = g.beads[0] == 5 && g.nextN[0] == 0 && g.bank == 2;
        g.winner = 1;
        g.end();
        ok(lost && g.beads[0] == 5 && g.bank == 5 && all(g) == 34, "(4) 틀리면 건 구슬을 잃는다: 다른 동물의 말이 들어오면 2개가, 다른 동물이 이기면 3개가 돌아오지 않는다");
        g = hand(11, 0, 1);
        toCall(g);
        p = g.who;
        g.pos[p][0] = g.pos[p][1] = Yut.START;
        g.mvFrom = Yut.START;
        g.mvTo = Yut.OUT;
        pass(g);
        while (g.phase == BluffYut.P_SHOW) PlayCheck.turn(g);
        ok(g.over && g.home[p] == 2 && g.winner == p && ends == 100 && endsOk == 100, "(5) 함께 가던 말 둘이 한 번에 들어와도 끝난다. 봇 100판은 모두 한 동물의 말 둘이 들어오거나, " + BluffYut.CAP + "번을 다 던지거나, 움직일 말이 하나도 안 남아서(" + bare + "판) 끝났다");

        // ---- catching, going together, the way across ----
        g = hand(12, 0, 1);
        toCall(g);
        p = g.who;
        int q = (p + 1) % P;
        g.pos[p][0] = g.pos[p][1] = 7;
        g.pos[q][0] = g.pos[q][1] = 9;
        g.mvFrom = 7;
        g.mvTo = 9;
        int wq = g.waiting(q);
        g.move(p);
        boolean together = g.pos[p][0] == 9 && g.pos[p][1] == 9 && g.waiting(q) == wq + 2;
        g.mvFrom = Yut.WAIT;
        g.mvTo = 2;
        int w = g.waiting(p);
        g.move(p);
        together &= g.waiting(p) == w - 1 && count(g, p, 2) == 1;
        for (int i = 0; i < N; i++) g.pos[p][i] = BluffYut.GONE;
        g.risks(p);
        g.pos[p][0] = 5;
        g.plan(p, 3);
        boolean across = g.mvFrom == 5 && g.mvTurn && g.mvTo == Yut.CENTRE;
        g.pos[p][0] = Yut.CENTRE;
        g.plan(p, 1);
        across &= g.mvTo == 28;
        g.pos[p][0] = 4;
        g.plan(p, 3);
        ok(together && across && g.mvTo == 7, "    잡기와 업기: 남의 말 둘이 선 자리에 서면 둘 다 주인에게 돌아가고, 함께 선 제 말 둘은 함께 간다. 기다리는 말은 하나씩 나온다. 모퉁이와 가운데에서 시작하면 지름길로 간다 (5 에서 걸은 가운데, 4 에서 걸은 7)");

        // ---- how the four lie, by temperament ----
        g = hand(13, 0, 1);
        toCall(g);
        p = g.who;
        g.pos[p][0] = 8;
        boolean loyal = true, calc = true, wind = true, fickle = true;
        for (int r = 0; r < 100; r += 7) {
            for (int r2 = 0; r2 < 100; r2 += 9) {
                for (int t = 0; t <= 5; t++) {
                    g.pact.temper[B + p] = Pact.LOYAL;
                    loyal &= g.call(p, t, r, r2) == t;
                    g.pact.temper[B + p] = Pact.CALC;
                    int c = g.call(p, t, r, r2);
                    calc &= t == 0 ? c >= 1 && c == g.handy : t > 2 ? c == t : c == t || c == g.handy;
                    g.pact.temper[B + p] = Pact.WIND;
                    g.wary[p] = false;
                    c = g.call(p, t, r, r2);
                    wind &= t == 0 ? c >= 1 && c <= 3 : c == t;
                    g.wary[p] = true;
                    wind &= g.call(p, t, r, r2) == t;
                    g.pact.temper[B + p] = Pact.FICKLE;
                    c = g.call(p, t, r, r2);
                    fickle &= r >= Pact.FICKLE_BREAKS || t > 3 ? c == t : c >= 4;
                }
            }
        }
        ok(loyal && calc && wind && fickle && liesBy[Pact.LOYAL] == 0 && liesBy[Pact.CALC] > 0 && liesBy[Pact.WIND] > 0 && liesBy[Pact.FICKLE] > 0,
            "    성향대로 거짓말한다: 의리형은 던진 대로 댄다. 계산형은 꽝을 가장 잘 가는 수로 숨긴다. 눈치형은 꽝을 도 개 걸로 숨기다가 들키면 참말만 한다. 변덕형은 백에 마흔 번 꽝과 도 개 걸을 윷이나 모로 댄다."
                + " 봇 100판의 거짓말은 의리형 " + liesBy[0] + "/" + callsBy[0] + " 계산형 " + liesBy[1] + "/" + callsBy[1] + " 눈치형 " + liesBy[2] + "/" + callsBy[2] + " 변덕형 " + liesBy[3] + "/" + callsBy[3]);

        // ---- what the three can know: the throw itself stays hidden until a doubt opens it ----
        int pairs = 0, blind = 0, asked = 0, shut = 0, shutSame = 0, opened = 0, openedSame = 0, told = 0;
        for (int seed = 1; seed <= 120; seed++) {
            BluffYut x = game(seed, seed % 3, (seed + 1) % 3, (seed + 2) % 3), y = game(seed, seed % 3, (seed + 1) % 3, (seed + 2) % 3);
            boolean there = true;
            for (int k = 0; k <= 4 + seed % 20 && there; k++) there = toCall(x) && toCall(y);
            if (!there) continue;
            pairs++;
            boolean deaf = true; // whatever the throw really was, a betting bot of any level answers the same: to doubt or not, and what to stake
            for (int t = 0; t <= 5; t++) {
                y.thrown = t;
                for (int d = 0; d < B; d++) {
                    for (int lvl = 0; lvl < 3; lvl++) {
                        for (int r = 0; r < 100; r += 7, asked++) deaf &= y.wants(d, lvl, y.who, y.called, r) == x.wants(d, lvl, x.who, x.called, r) && y.betNext(d, lvl, r) == x.betNext(d, lvl, r);
                    }
                }
            }
            if (deaf) blind++;
            y.thrown = x.thrown == x.called ? x.called % 5 + 1 : x.called; // a lie where the truth was told, the truth where it was a lie: what was said is the same
            boolean same = Arrays.equals(x.pressAt, y.pressAt) && painted(x).equals(painted(y));
            while (x.phase == BluffYut.P_CALL) {
                PlayCheck.turn(x);
                PlayCheck.turn(y);
                same &= x.phase != BluffYut.P_CALL || painted(x).equals(painted(y));
            }
            same &= x.doubter == y.doubter && y.phase != BluffYut.P_CALL;
            if (x.doubter >= 0) { // someone pressed, the same one at the same tick in both: only now do the two differ
                opened++;
                if (same) openedSame++;
                if (!painted(x).equals(painted(y)) && x.show != y.show) told++;
                continue;
            }
            shut++;
            for (boolean left = false; !x.over && !(left && x.phase == BluffYut.P_CALL) && same; left |= x.phase != BluffYut.P_CALL) {
                PlayCheck.turn(x);
                PlayCheck.turn(y);
                same &= painted(x).equals(painted(y)) && Arrays.equals(x.beads, y.beads) && Arrays.equals(x.nextN, y.nextN) && Arrays.equals(x.pressAt, y.pressAt);
            }
            if (same) shutSame++;
        }
        ok(pairs >= 100 && blind == pairs && shut > 50 && shutSame == shut && opened >= 10 && openedSame == opened && told == opened,
            "    던진 윷은 숨은 값이다: 댄 수는 그대로 두고 진짜 윷만 여섯 가지로 바꿔 물은 " + pairs + "쌍 " + asked + "번 모두 거는 봇의 판단(의심할지, 다음 말에 누구에게 몇 개)이 같고, 누가 몇째 틱에 누르는가와 화면도 글자와 칠까지 같다. 아무도 의심하지 않은 " + shut
                + "쌍은 다음 윷까지 구슬과 걸기와 화면이 같고, 의심한 " + opened + "쌍은 같은 봇이 같은 틱에 눌렀고 그 뒤에야 갈린다 (참말과 거짓말)");
        ok(kept == ticksAll, "    구슬 보존: 봇 100판의 " + ticksAll + "걸음 내내 세 사람의 구슬 + 탁자 + 걸어 둔 구슬 + 은행이 가져간 것 - 은행이 내준 것 = 34 (집에 들어온 말 " + homes + "번)");

        // ---- the clocks ----
        g = game(14, -1, Game.NORMAL, Game.NORMAL);
        while (g.busy) PlayCheck.turn(g);
        int t = 0;
        for (; g.phase == BluffYut.P_PICK; t++) PlayCheck.turn(g);
        boolean clocks = t == BluffYut.PICK_T && g.win[0] == 0 && g.winN[0] == 1 && g.beads[0] == 9;
        g = hand(14, 0, 1);
        toCall(g);
        p = g.who;
        g.thrown = 0; // a 꽝 behind the call
        to = g.mvTo;
        t = pass(g);
        clocks &= t == BluffYut.DOUBT_T && g.show == BluffYut.S_MOVE && count(g, p, to) == 1 && count(g, p, BluffYut.GONE) == 0;
        toCall(g);
        p = g.who;
        g.pos[p][0] = Yut.START;
        g.mvFrom = Yut.START;
        g.mvTo = Yut.OUT;
        pass(g);
        while (g.phase != BluffYut.P_BET || g.busy) PlayCheck.turn(g);
        PlayCheck.key(g, '6', Game.RIGHT);
        for (t = 0; g.phase == BluffYut.P_BET; t++) PlayCheck.turn(g);
        ok(clocks && t == BluffYut.BET_T && g.nextN[0] == 0 && g.beads[0] == 9, "    시간 초과: 이길 동물은 " + BluffYut.PICK_T + "틱 뒤 첫 동물에게 1개를 걸고, 의심은 " + BluffYut.DOUBT_T + "틱 뒤 닫혀 말이 가고, 다음 말 걸기는 "
            + BluffYut.BET_T + "틱 뒤 걸지 않는다");

        // ---- the cap ----
        g = hand(15, 3, 2);
        toCall(g);
        g.throwsN = BluffYut.CAP;
        g.home[2] = 1;
        g.pos[2][0] = Yut.OUT;
        g.nextOn[0] = 1;
        g.nextN[0] = 2;
        g.beads[0] -= 2;
        pass(g);
        while (!g.over && g.phase == BluffYut.P_SHOW) PlayCheck.turn(g);
        boolean cap = g.over && g.winner == 2 && g.beads[0] == 8 && g.bank == 2;
        g = hand(15, 3, 2);
        toCall(g);
        for (int a = 0; a < P; a++) for (int i = 0; i < N; i++) g.pos[a][i] = Yut.WAIT;
        g.pos[3][0] = 28;
        g.pos[1][0] = 9;
        g.end();
        cap &= g.winner == 3 && g.beads[0] == 14;
        String line = "어려움 하나와 쉬움 둘 100판: " + series(Game.HARD, Game.EASY, 0);
        int[][] lens = new int[3][4];
        for (int lvl = 0; lvl < 3; lvl++) {
            series(lvl, lvl, 0);
            lens[lvl] = new int[] {medianThrows, maxThrows, capped, maxTicks};
            cap &= maxThrows <= BluffYut.CAP;
        }
        ok(cap, "    " + BluffYut.CAP + "번을 다 던지면 끝난다: 집에 넣은 말이 많은 동물이 이기고, 같으면 집에 가장 가까운 말의 주인이 이긴다. 다음 말에 걸어 둔 구슬은 돌려받는다. 같은 수준 셋 100판의 던지기 중앙값과 최대는 쉬움 "
            + lens[0][0] + " " + lens[0][1] + " 보통 " + lens[1][0] + " " + lens[1][1] + " 어려움 " + lens[2][0] + " " + lens[2][1] + " (다 던진 판 " + lens[0][2] + " " + lens[1][2] + " " + lens[2][2] + ", 가장 긴 판 "
            + Math.max(lens[0][3], Math.max(lens[1][3], lens[2][3])) + "틱)");

        ok(line.equals("어려움 하나와 쉬움 둘 100판: " + series(Game.HARD, Game.EASY, 0)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     보통 하나와 쉬움 둘 100판: " + series(Game.NORMAL, Game.EASY, 0));
        System.out.println("     쉬움 셋 100판: " + series(Game.EASY, Game.EASY, 0));
        System.out.println("     보통 셋 100판: " + series(Game.NORMAL, Game.NORMAL, 0));
        System.out.println("     어려움 하나와 보통 둘 100판: " + series(Game.HARD, Game.NORMAL, 0));
        System.out.println("     어려움 셋 100판: " + series(Game.HARD, Game.HARD, 0));
        // ---- does doubting pay? the same seeds with and without it (this game has no 말 걸기: the doubt is what a bettor adds to the board) ----
        for (int lvl = Game.NORMAL; lvl <= Game.HARD; lvl++) {
            String who = Hub.LEVELS[lvl];
            String with = series(lvl, lvl, 6);
            int f1 = firsts, b1 = mine;
            String without = series(lvl, lvl, 7);
            int f0 = firsts, b0 = mine;
            System.out.println("     의심을 쓰는 " + who + " 봇 대 의심을 안 쓰는 " + who + " 봇 둘 100판: " + with);
            System.out.println("     의심을 안 쓰는 " + who + " 봇 셋 100판(같은 시드): " + without);
            System.out.println("     의심의 값(" + who + "): 1등 " + (f1 - f0 >= 0 ? "+" : "") + (f1 - f0) + "번, 구슬 평균 " + (b1 - b0 >= 0 ? "+" : "-") + Math.abs(b1 - b0) / 100 + "." + Math.abs(b1 - b0) % 100 / 10 + Math.abs(b1 - b0) % 10 + "개");
        }
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 둘 100판: 1등 84번, 구슬 평균 13.06개 (맞수 평균 5.3개), 내 의심 822번 가운데 맞은 것 531번, 거짓말 1740번 가운데 들킨 것 702번, 던지기 중앙값 84번 최대 160번, 160번을 다 던진 판 3";
}
