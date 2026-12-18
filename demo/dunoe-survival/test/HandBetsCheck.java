/*
 * 가위바위보 내기 (G57): the rules the plan lists, checked on the game itself, what a bot and the screen can and
 * cannot know of a hidden hand, what the promises mean, and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class HandBetsCheck {
    static int bad;
    static final int PLAY = HandBets.PLAY, BET = HandBets.BET, WIN = HandBets.WIN, LOSE = HandBets.LOSE, DRAW = HandBets.DRAW;
    static final int TELL = Pact.offer(Pact.TELL, 0, 0);

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code rival}: a bot's level, or -1 for a seat the check plays by hand. {@code lead}: who leads the first round (-1 = as the seed has it). */
    static HandBets game(long seed, int me, int rival, int lead) {
        HandBets g = new HandBets();
        g.start(seed, new int[] {me, rival});
        if (lead >= 0) g.lead = lead;
        return g;
    }

    /** On until a seat the check plays by hand has to choose, or the game is over. */
    static void toMine(HandBets g) {
        while (!g.over && (g.busy || g.phase != HandBets.P_ROLE && g.phase != HandBets.P_HAND && g.phase != HandBets.P_BET)) PlayCheck.turn(g);
    }

    static void toRest(HandBets g) {
        while (!g.over && g.phase != HandBets.P_REST) PlayCheck.turn(g);
    }

    static void endRest(HandBets g) {
        while (!g.over && g.phase == HandBets.P_REST) PlayCheck.turn(g);
    }

    /**
     * One round with both seats played by hand, up to its outcome: {@code bettor} bets {@code n} on {@code on}, and the
     * other puts down the hand that draws (0), wins (1) or loses (2) against the round's.
     */
    static void round(HandBets g, int bettor, int fares, int on, int n) {
        toMine(g);
        g.pick(g.lead == bettor ? BET : PLAY);
        g.put((g.hand[g.round] + fares) % 3);
        if (g.phase == HandBets.P_BET) g.stake(on, n);
        toRest(g);
    }

    static String painted(HandBets g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** A game whose first round's hand is kept by a keeper (not open), the person leading: the first such seed from {@code from}. */
    static long hiddenFirst(long from) {
        for (long seed = from;; seed++) if (game(seed, -1, -1, 0).keeper[0] >= 0) return seed;
    }

    static int[] ledgerBad = new int[1], noChips = new int[1], played = new int[1];
    /** What series() last counted for the person's seat: games won, drawn, lost. */
    static int[] last = new int[3];

    /** 100 seeded games of bots. The check keeps its own books beside the game's: every round's chips by its own sums. */
    static String series(int me, int rival, boolean muteMe, boolean muteRival, boolean brief) {
        int win = 0, draw = 0, chips = 0, more = 0, lies = 0, told = 0, broke = 0, bets = 0, onLose = 0;
        for (int seed = 1; seed <= 100; seed++) {
            HandBets g = game(seed, me, rival, -1);
            g.mute[0] = muteMe;
            g.mute[1] = muteRival;
            int[] before = {HandBets.CHIPS, HandBets.CHIPS};
            int was = -1;
            played[0]++;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase == HandBets.P_REST && was != HandBets.P_REST) { // a round has just been settled
                    int b = 1 - g.player, beat = (g.thrown - g.hand[g.round] + 3) % 3; // 0 draw, 1 the one who plays wins, 2 loses
                    int band = g.round < 3 ? 1 : g.round < 6 ? 2 : g.round < 9 ? 3 : 4;
                    int play = before[g.player] + (beat == 1 ? band : 0), stake = before[b];
                    if (g.bet == 0) noChips[0]++;
                    else if (beat == 0) stake += g.on == DRAW ? 2 * g.bet : 0;
                    else stake += g.on == (beat == 1 ? WIN : LOSE) ? g.bet : -g.bet;
                    boolean fits = g.bet == 0 ? before[b] == 0 && g.on < 0 : g.bet >= 1 && g.bet <= before[b] && g.on >= 0 && g.on <= 2;
                    if (!fits || g.chips[g.player] != play || g.chips[b] != stake || g.chips[0] < 0 || g.chips[1] < 0) ledgerBad[0]++;
                    if (g.bet == 0) broke++;
                    else bets++;
                    if (g.on == LOSE) onLose++;
                    before[0] = g.chips[0];
                    before[1] = g.chips[1];
                }
                was = g.phase;
            }
            if (g.place(0) == 1 && g.place(1) == 2) win++;
            if (g.place(0) == 1 && g.place(1) == 1) draw++;
            chips += g.chips[0];
            if (g.rounds > HandBets.ROUNDS) more++;
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.told[p] < 0) continue;
                told++;
                if (g.pact.state[p] == Pact.BROKEN) lies++;
            }
        }
        last = new int[] {win, draw, 100 - win - draw};
        if (brief) return win + "승 " + draw + "무 " + (100 - win - draw) + "패";
        return Hub.LEVELS[me] + " 대 " + Hub.LEVELS[rival] + " 100판: " + win + "승 " + draw + "무 " + (100 - win - draw) + "패, 칩 평균 " + chips / 100 + "." + chips % 100 / 10 + chips % 10
            + "개, 두 판 더 간 판 " + more + ", 들은 말 " + told + "번 가운데 들킨 거짓말 " + lies + "번, 건 판 " + bets + " (짐에 건 판 " + onLose + "), 걸 칩이 없던 판 " + broke;
    }

    public static void main(String[] args) {
        // ---- (1) the prize bands ---- (3) the lead changes, and the other does what the lead did not take
        String bands = "";
        for (int r = 0; r < HandBets.ROUNDS + HandBets.EXTRA; r++) bands += HandBets.prize(r);
        HandBets g = game(1, -1, -1, 0);
        String leads = "", prizes = "", lost = "";
        boolean roles = true;
        while (!g.over) {
            toMine(g);
            int lead = g.lead;
            leads += lead;
            g.pick(PLAY);
            roles &= g.player == lead;
            g.put((g.hand[g.round] + 1) % 3); // the hand that wins
            if (g.phase == HandBets.P_BET) g.stake(LOSE, 1);
            toRest(g);
            prizes += g.gain[lead];
            lost += -g.gain[1 - lead];
            endRest(g);
        }
        ok(bands.equals("1112223334444") && prizes.equals("11122233344"),
            "(1) 라운드별 상금: 1 ~ 3라운드 1개, 4 ~ 6라운드 2개, 7 ~ 9라운드 3개, 10 ~ 11라운드 4개 (더 하는 두 라운드도 4개). 판에서 열한 번을 모두 이기면 받은 칩이 " + prizes + " 이다");
        ok(leads.equals("01010101010") && roles && lost.equals("11111111111") && g.chips[0] == 10 && g.chips[1] == 7 && g.place(0) == 1 && g.place(1) == 2 && g.round().equals("11/11") && g.rounds == 11,
            "(3) 선은 라운드마다 바뀐다 (" + leads + "). 그 판은 칩 10개 대 7개로 열한 라운드에서 끝난다 (틀린 걸기는 번번이 건 1개를 잃었다)");
        g = game(1, -1, -1, 1);
        toMine(g);
        g.pick(BET);
        boolean other = g.player == 0 && g.phase == HandBets.P_HAND;
        g = game(1, -1, -1, 1);
        toMine(g);
        g.pick(PLAY);
        ok(other && g.player == 1, "(3) 선이 「걸기」를 고르면 후가 겨루고, 「겨루기」를 고르면 선이 겨룬다");

        // ---- (2) what a bet brings ----
        ok(HandBets.pay(3, WIN, WIN) == 3 && HandBets.pay(3, LOSE, LOSE) == 3 && HandBets.pay(3, DRAW, DRAW) == 6 && HandBets.pay(3, WIN, DRAW) == 0 && HandBets.pay(3, LOSE, DRAW) == 0
            && HandBets.pay(3, WIN, LOSE) == -3 && HandBets.pay(3, LOSE, WIN) == -3 && HandBets.pay(3, DRAW, WIN) == -3,
            "(2) 걸기: 3개를 걸어 이김이나 짐을 맞히면 3개를 더 받고(두 배), 비김을 맞히면 6개를 더 받고(세 배), 비겼는데 다른 데 걸었으면 그대로 돌려받고, 그 밖에는 3개를 잃는다");
        ok(HandBets.result(1, 0) == WIN && HandBets.result(2, 1) == WIN && HandBets.result(0, 2) == WIN && HandBets.result(0, 1) == LOSE && HandBets.result(1, 1) == DRAW,
            "    바위는 가위를, 보는 바위를, 가위는 보를 이긴다. 같은 손은 비긴다");
        g = game(2, -1, -1, 0);
        toMine(g);
        g.chips[1] = 5;
        round(g, 1, 0, DRAW, 2); // a draw, bet on
        boolean three = g.chips[1] == 9 && g.chips[0] == 1 && g.result == DRAW;
        endRest(g);
        round(g, 1, 0, WIN, 5); // a draw, bet elsewhere
        boolean back = g.chips[1] == 9 && g.chips[0] == 1 && g.bet == 5;
        endRest(g);
        round(g, 1, 2, LOSE, 3); // the one who plays loses, as bet
        boolean twice = g.chips[1] == 12 && g.chips[0] == 1 && g.result == LOSE;
        endRest(g);
        round(g, 1, 2, WIN, 99); // all it has, on the wrong outcome
        boolean all = g.bet == 12 && g.chips[1] == 0 && g.chips[0] == 1;
        endRest(g);
        toMine(g);
        g.pick(g.lead == 1 ? BET : PLAY);
        g.put((g.hand[g.round] + 1) % 3);
        boolean none = g.phase == HandBets.P_SHOW && g.bet == 0 && g.on < 0;
        toRest(g);
        ok(three && back && twice && all && none && g.chips[1] == 0 && g.chips[0] == 1 + HandBets.prize(4),
            "(2) 판에서: 5개에서 비김에 2개를 걸어 맞히면 9개, 비겼는데 이김에 5개를 걸었으면 9개 그대로, 짐에 3개를 걸어 맞히면 12개, 99개를 걸려 해도 가진 12개만 걸리고 틀리면 0개다. 칩이 없으면 걸지 않고 바로 손을 연다. 겨뤄서 지거나 비기면 칩이 그대로다 (1개)");

        // ---- (4) level after eleven: two more rounds, hands open ---- (5) the open hands
        g = game(3, -1, -1, 0);
        for (int r = 0; r < HandBets.ROUNDS; r++) {
            round(g, 1 - g.lead, 0, WIN, 1); // a draw every round: the bet comes back, nobody gains
            endRest(g);
        }
        toMine(g);
        boolean more = !g.over && g.rounds == 13 && g.round == 11 && g.keeper[11] < 0 && g.keeper[12] < 0 && g.round().equals("12/13") && g.chips[0] == 1 && g.chips[1] == 1;
        HandBets g2 = game(3, -1, -1, 0);
        for (int r = 0; r < HandBets.ROUNDS; r++) {
            round(g2, 1 - g2.lead, 0, WIN, 1);
            endRest(g2);
        }
        toMine(g2);
        g2.hand[11] = (g.hand[11] + 1) % 3;
        boolean open = !painted(g).equals(painted(g2));
        g2.hand[11] = g.hand[11];
        open &= painted(g).equals(painted(g2));
        int leadWas = g.lead;
        round(g, 1 - g.lead, 1, LOSE, 1); // the twelfth: the lead wins the prize of 4
        boolean four = g.gain[leadWas] == 4;
        endRest(g);
        round(g, 1 - g.lead, 0, WIN, 1);
        endRest(g);
        for (int r = 0; r < 2; r++) {
            round(g2, 1 - g2.lead, 0, WIN, 1);
            endRest(g2);
        }
        ok(more && open && four && g.over && g.place(leadWas) == 1 && g.place(1 - leadWas) == 2 && g.round().equals("13/13") && g2.over && g2.place(0) == 1 && g2.place(1) == 1,
            "(4) 열한 라운드 뒤에 칩이 같으면(1개 대 1개) 손이 보이는 두 라운드를 더 한다 (12/13, 상금 4개). 거기서 이긴 쪽이 이기고, 열세 라운드 뒤에도 같으면 비긴다");
        int two = 0, each = 0, shows = 0, hides = 0;
        java.util.HashSet<String> where = new java.util.HashSet<String>();
        for (int seed = 1; seed <= 100; seed++) {
            HandBets x = game(seed, -1, -1, 0), y = game(seed, -1, -1, 0), z = game(seed, -1, -1, 0);
            int n = 0, o = -1, h = -1, seen = 0;
            String at = "";
            for (int r = 0; r < HandBets.ROUNDS; r++) {
                if (x.keeper[r] < 0) {
                    n++;
                    o = r;
                    at += r + " ";
                } else {
                    seen |= 1 << x.keeper[r];
                    if (x.roundOf[x.keeper[r]] != r) seen = -1;
                    if (r > 0) h = r;
                }
            }
            where.add(at);
            if (n == 2) two++;
            if (seen == (1 << HandBets.KEEPERS) - 1) each++;
            toMine(x);
            toMine(y);
            toMine(z);
            y.hand[o] = (y.hand[o] + 1) % 3; // another hand in an open round: the screen shows it from the start
            z.hand[h] = (z.hand[h] + 1) % 3; // another hand under a keeper, in a round not yet played: the screen is the same
            if (!painted(x).equals(painted(y))) shows++;
            if (painted(x).equals(painted(z))) hides++;
        }
        ok(two == 100 && each == 100 && shows == 100 && hides == 100 && where.size() > 20,
            "(5) 손이 보이는 라운드: 시드 100개 모두 열한 라운드 가운데 꼭 둘이 열린 손이고(자리는 " + where.size() + "가지) 아홉 친구가 한 라운드씩 맡는다. 열린 손을 바꾸면 첫 화면이 달라지고, 친구가 숨긴 손을 바꾸면 첫 화면이 글자와 칠까지 같다");

        // ---- what a bot and the screen know of a hidden hand ----
        int blind = 0, same = 0, asked = 0, went = 0, fooled = 0;
        for (int seed = 1; seed <= 120; seed++) {
            HandBets x = game(seed, -1, Game.NORMAL, -1), y = game(seed, -1, Game.NORMAL, -1);
            if (x.keeper[0] < 0) continue;
            y.hand[0] = (y.hand[0] + 1) % 3; // another hand under the first round's keeper
            boolean eq = true;
            HandBets[] both = {x, y};
            for (int i = 0; i < 2; i++) {
                HandBets t = both[i];
                toMine(t);
                if (t.phase == HandBets.P_ROLE) t.pick(BET); // the person leads: the rival is to play
                toMine(t);
            }
            eq &= x.player == y.player && x.phase == y.phase && painted(x).equals(painted(y));
            if (x.phase == HandBets.P_BET && y.phase == HandBets.P_BET) { // the rival has put its hand down
                eq &= x.thrown == y.thrown;
                x.stake(WIN, 1);
                y.stake(WIN, 1);
            } else { // the rival bets on the person's hand
                x.put(0);
                y.put(0);
                toRest(x);
                toRest(y);
                eq &= x.on == y.on && x.bet == y.bet;
            }
            if (x.heard[1][x.keeper[0]] < 0 && y.heard[1][y.keeper[0]] < 0) { // the rival was told nothing about it
                blind++;
                if (eq) same++;
            } else if (x.heard[1][x.keeper[0]] >= 0 && x.player == 1) {
                asked++;
                if (x.thrown == (x.heard[1][x.keeper[0]] + 1) % 3) went++;
                if (x.heard[1][x.keeper[0]] != x.hand[0] && HandBets.result(x.thrown, x.hand[0]) != WIN) fooled++;
            }
        }
        ok(blind > 10 && same == blind && asked > 10 && went == asked && fooled > 0, "    맞수는 숨긴 손을 모른다: 들은 말이 없는 " + blind + "판에서 첫 라운드의 숨긴 손을 바꿔도 맞수의 고르기(겨루기와 걸기, 낸 손, 건 곳과 칩)가 같고 손을 열기 전 화면도 글자와 칠까지 같다. 들은 말이 있는 "
            + asked + "판에서는 들은 손을 이기는 손을 내고, 그 가운데 " + fooled + "판은 거짓말에 속아 못 이겼다");
        int stakes = 0, faces = 0, opened = 0, n = 0;
        for (int seed = 1; seed <= 40; seed++) {
            HandBets x = game(seed, -1, Game.HARD, 0), y = game(seed, -1, Game.HARD, 0);
            toMine(x);
            toMine(y);
            x.pick(PLAY);
            y.pick(PLAY);
            x.put(0);
            y.put(1); // another hand face down: the rival bets the same
            PlayCheck.turn(x);
            PlayCheck.turn(y);
            if (x.on == y.on && x.bet == y.bet) stakes++;
            HandBets a = game(seed, -1, Game.HARD, 0), b = game(seed, -1, Game.HARD, 0);
            toMine(a);
            toMine(b);
            a.pick(BET);
            b.pick(BET);
            toMine(a);
            toMine(b);
            b.thrown = (b.thrown + 1) % 3; // another hand under the rival's: the person's screen is the same until it is turned over
            boolean hid = a.phase == HandBets.P_BET && painted(a).equals(painted(b));
            a.stake(WIN, 1);
            b.stake(WIN, 1);
            for (int t = 0; t < HandBets.SHOW_T / 2 - 1; t++) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                hid &= painted(a).equals(painted(b));
            }
            PlayCheck.turn(a);
            PlayCheck.turn(b);
            n++;
            if (hid) faces++;
            if (!painted(a).equals(painted(b))) opened++;
        }
        ok(stakes == n && faces == n && opened == n, "    엎어 낸 손은 열릴 때까지 숨은 값이다: 내가 다른 손을 엎어 내도 맞수의 걸기가 같고(" + stakes + "판), 맞수가 엎어 낸 손을 바꿔도 걸 때와 친구의 손이 열린 동안의 화면이 같고(" + faces
            + "판), 그 손을 뒤집는 순간부터 다르다(" + opened + "판)");

        // ---- the promises ----
        long hs = hiddenFirst(12);
        g = game(hs, -1, -1, 0);
        toMine(g);
        int k = g.keeper[0], h = 2 + k;
        g.pact.temper[h] = Pact.CALC;
        g.pact.trust[h][1] = 1; // it likes the rival more
        g.pact.ask(0, h, TELL);
        boolean lied = g.heard[0][k] >= 0 && g.heard[0][k] != g.hand[0] && g.asked(0, k) && g.aware(0) && !g.aware(1);
        g2 = game(hs, -1, -1, 0);
        toMine(g2);
        g2.pact.temper[h] = Pact.LOYAL;
        g2.pact.trust[h][1] = 1;
        g2.pact.ask(0, h, TELL);
        boolean honest = g2.heard[0][k] == g2.hand[0];
        int fickle = 0, byRoll = 0;
        for (int seed = 1; seed <= 100; seed++) {
            HandBets f = game(seed, -1, -1, 0);
            toMine(f);
            f.pact.temper[2] = Pact.FICKLE;
            if (f.pact.ask(0, 2, TELL) != Pact.YES) continue;
            int p = f.pact.last;
            fickle++;
            if ((f.pact.told[p] != f.hand[f.roundOf[0]]) == (f.pact.roll[p] < Pact.FICKLE_BREAKS)) byRoll++;
        }
        ok(lied && honest && fickle > 30 && byRoll == fickle, "    약속의 뜻: 맞수를 더 믿는 계산형 친구는 낸 손과 다른 손을 말하고, 의리형 친구는 같은 자리에서 낸 손을 말한다. 변덕형 친구는 그 약속에 뽑힌 수가 " + Pact.FICKLE_BREAKS
            + " 아래일 때만 거짓말을 한다 (답한 " + fickle + "번 모두). 누가 누구에게 물었는지는 둘 다 안다");
        boolean trusted = g.known(0) == g.heard[0][k];
        round(g, 1, 0, WIN, 1);
        round(g2, 1, 0, WIN, 1);
        boolean found = g.pact.trust[0][h] == -2 && g.pact.state[g.heardIn[0][k]] == Pact.BROKEN && g2.pact.trust[0][h] == 1 && g2.pact.state[g2.heardIn[0][k]] == Pact.KEPT;
        g = game(hs, Game.HARD, Game.HARD, 0);
        g.heard[1][k] = 2;
        boolean goes = g.known(1) == 2;
        g.pact.trust[1][h] = -1;
        ok(trusted && found && goes && g.known(1) == -1, "    거짓말은 그 손이 열릴 때 들킨다: 그 친구를 보는 내 믿음이 -2 가 되고, 참말이었으면 +1 이 된다. 못 믿는 친구에게 들은 손은 봇이 쓰지 않는다");
        String a = talked(21), b = talked(21), c = talked(22);
        ok(a.equals(b) && !a.equals(c) && a.startsWith("5 "), "    같은 시드와 같은 키면 약속의 결과가 같다: 키로 한 말 걸기 한 번(* 5 5)이 여섯 번 가운데 하나를 쓰고, 아홉에게 차례로 물은 답이 다시 해도 같다: " + a);

        // ---- out of time, and the keys ----
        g = game(5, -1, -1, 0);
        toMine(g);
        int t = 0;
        while (g.phase == HandBets.P_ROLE) {
            PlayCheck.turn(g);
            t++;
        }
        boolean roleT = t == HandBets.ROLE_T && g.player == 0 && g.phase == HandBets.P_HAND;
        for (t = 0; g.phase == HandBets.P_HAND; t++) PlayCheck.turn(g);
        boolean handT = t == HandBets.HAND_T && g.thrown == 0;
        g = game(5, -1, -1, 1);
        toMine(g);
        g.chips[0] = 5;
        g.pick(PLAY);
        g.put(1);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '6', Game.RIGHT);
        boolean cursor = g.co == LOSE && g.cb == 3;
        for (t = 0; g.phase == HandBets.P_BET; t++) PlayCheck.turn(g);
        ok(roleT && handT && cursor && t == HandBets.BET_T && g.on == LOSE && g.bet == 1, "    시간 초과: 고르기는 " + HandBets.ROLE_T + "틱 뒤 커서가 있는 겨루기, 손은 " + HandBets.HAND_T + "틱 뒤 커서가 있는 가위, 걸기는 "
            + HandBets.BET_T + "틱 뒤 커서가 있는 곳(짐)에 1개만 건다 (3개까지 올려 두었어도)");
        g = game(6, -1, -1, 0);
        toMine(g);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '#', 0);
        boolean keyRole = g.player == 1 && g.phase == HandBets.P_HAND;
        g = game(6, -1, -1, 0);
        toMine(g);
        g.chips[1] = 5;
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '3', 0);
        boolean keyHand = g.ch == 2;
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '5', Game.FIRE);
        keyHand &= g.thrown == 1 && g.phase == HandBets.P_BET;
        g = game(6, -1, -1, 1);
        toMine(g);
        g.chips[0] = 5;
        g.pick(PLAY);
        g.put(0);
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '4', Game.LEFT);
        PlayCheck.key(g, '#', 0);
        ok(keyRole && keyHand && g.on == DRAW && g.bet == 3 && g.phase == HandBets.P_SHOW, "    키: 2 8 로 겨루기와 걸기를 바꾸고, 1 2 3 이 손이고(2 는 바위), 걸 때는 2 8 이 이김 짐 비김, 4 6 이 칩 수다. 5 와 # 이 정하기다");

        // ---- the three levels ----
        String lv = "";
        for (int l = 0; l < 3; l++) {
            lv += " " + HandBets.role(l, 1, true, 12, 2, 2, 501) + HandBets.role(l, -1, false, 12, 2, 2, 501) + HandBets.thrown(l, 1, false, 2, 2, 501) + HandBets.thrown(l, 1, true, 12, 2, 6)
                + "/" + HandBets.stake(l, true, 12, 2, 501) + "/" + HandBets.stake(l, true, 12, 2, 599) + "/" + HandBets.stake(l, false, 12, 2, 501);
        }
        ok(lv.equals(" 1100/24/10/24 1022/24/24/4 1020/24/25/4"), "    맞수 3단계 (둘 다 손을 알 때의 고르기, 모를 때의 고르기, 들은 손이 바위일 때 내는 손, 큰 걸기가 걸렸을 때 내는 손 / 겨루는 쪽이 손을 알 때의 걸기 두 번 / 모를 때의 걸기, 걸기는 칩 x 4 + 곳):" + lv
            + " — 쉬움은 아무렇게나, 보통은 들은 손을 이기는 손을 내고 아는 상대에게 절반을 이김에 걸고, 어려움은 큰 걸기가 걸리면 일부러 지기도 하고 짐에 걸기도 한다");
        // 보통 loses on purpose too: one time in three, and only where the bet that follows it is as much as the prize
        int[] loses = new int[5];
        for (int r = 0; r < 960; r++) {
            if (HandBets.thrown(Game.NORMAL, 1, true, 12, 2, r) == 0) loses[0]++; // half of 12 chips against a prize of 2
            if (HandBets.thrown(Game.NORMAL, 1, true, 4, 2, r) == 0) loses[1]++; // half of 4 chips is the prize
            if (HandBets.thrown(Game.NORMAL, 1, true, 3, 2, r) == 0) loses[2]++; // half of 3 chips is less than the prize
            if (HandBets.thrown(Game.NORMAL, 1, false, 12, 2, r) == 0) loses[3]++; // nobody saw it ask
            if (HandBets.thrown(Game.HARD, 1, true, 3, 2, r) == 0 || HandBets.thrown(Game.HARD, 1, true, 12, 2, r) == 0) loses[4]++;
        }
        ok(loses[0] == 321 && loses[1] == 321 && loses[2] == 0 && loses[3] == 0 && loses[4] == 480, "    보통도 일부러 진다: 손을 아는 것이 보이고 따라 걸릴 칩(상대 칩의 절반)이 상금 이상이면 뽑은 수 960 가운데 " + loses[0]
            + " 에서 지는 손을 낸다 (세 번에 한 번). 걸릴 칩이 상금보다 적거나(" + loses[2] + ") 아는 것이 안 보이면(" + loses[3] + ") 늘 이기는 손이다. 어려움은 그대로 두 번에 한 번이다 (" + loses[4] + ")");

        // ---- 100 seeded games ----
        String line = series(Game.HARD, Game.EASY, false, false, false);
        ok(line.equals(series(Game.HARD, Game.EASY, false, false, false)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY, false, false, false));
        System.out.println("     " + series(Game.EASY, Game.EASY, false, false, false));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL, false, false, false));
        System.out.println("     " + series(Game.HARD, Game.NORMAL, false, false, false));
        System.out.println("     " + series(Game.HARD, Game.HARD, false, false, false));
        ok(ledgerBad[0] == 0 && noChips[0] > 0, "    칩 장부: 위 " + played[0] + "판의 모든 라운드에서 칩이 시험이 따로 셈한 값과 같다 (겨뤄 이기면 상금만큼 늘고, 걸기는 맞히면 늘고 틀리면 건 만큼 준다. 칩은 그 밖의 길로 생기거나 없어지지 않는다). 건 칩은 1개부터 가진 칩까지이고, 칩이 0 아래로 내려간 적이 없고, 칩이 없어 못 건 라운드가 "
            + noChips[0] + "번이다");
        // ---- do the promises matter: a bot that asks against one of the same level that never does, from both seats ----
        for (int l = Game.EASY; l <= Game.HARD; l++) {
            String first = series(l, l, false, true, true);
            int ahead = last[0] - last[2];
            String second = series(l, l, true, false, true);
            String pact = "약속을 쓰는 " + Hub.LEVELS[l] + " 대 안 쓰는 " + Hub.LEVELS[l] + " 100판씩: 쓰는 쪽이 내 자리일 때 " + first + ", 맞수 자리일 때 맞수가 " + flip(second);
            // 쉬움 asks and plays at random: its line is only shown. From 보통 up whoever asks wins more than it loses, in either seat
            if (l == Game.EASY) System.out.println("     " + pact);
            else ok(ahead > 0 && last[2] - last[0] > 0, "    약속이 판에 보탬이 된다: " + pact + " (쓰는 쪽이 두 자리 모두 진 판보다 이긴 판이 많다)");
        }
        if (bad > 0) System.exit(1);
    }

    /** "a승 b무 c패" seen from the other seat. */
    static String flip(String s) {
        String[] p = s.replace("승", "").replace("무", "").replace("패", "").split(" ");
        return p[2] + "승 " + p[1] + "무 " + p[0] + "패";
    }

    /** The person speaks once by keys (* 5 5), then each of the nine is asked in turn: the times left to speak, and what each said. */
    static String talked(long seed) {
        HandBets g = game(seed, -1, -1, 0);
        toMine(g);
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '5', Game.FIRE);
        String s = g.pact.talks + " ";
        for (int k = 0; k < HandBets.KEEPERS; k++) {
            int answer = g.heard[0][k] >= 0 ? Pact.YES : g.pact.ask(0, 2 + k, TELL);
            s += answer != Pact.YES ? "x" : g.heard[0][k] == g.hand[g.roundOf[k]] ? "참" : "거";
        }
        return s;
    }

    static final String PINNED = "어려움 대 쉬움 100판: 94승 0무 6패, 칩 평균 14.87개, 두 판 더 간 판 0, 들은 말 641번 가운데 들킨 거짓말 44번, 건 판 761 (짐에 건 판 214), 걸 칩이 없던 판 339";
}
