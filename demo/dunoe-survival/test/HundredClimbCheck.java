/*
 * 백 칸 오르기 (G53): the rules the plan lists, checked on the game itself, the board generator over seeds, that
 * nothing a seat pressed reaches a bot or the screen, and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it. Seats 0 ~ 2 are the person's side, 3 ~ 5 the other; squares are 1 ~ 100.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class HundredClimbCheck {
    static int bad;
    static final int E = Game.EASY, N = Game.NORMAL, H = Game.HARD;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A round with seat 0 at level me (-1 = the person) and the other five at level rest. */
    static HundredClimb game(long seed, int me, int rest) {
        HundredClimb g = new HundredClimb();
        g.start(seed, new int[] {me, rest, rest, rest, rest, rest});
        return g;
    }

    static void until(HundredClimb g, int phase) {
        for (int i = 0; i < 200000 && g.phase != phase && !g.over; i++) PlayCheck.turn(g);
    }

    /** The person about to press, on a board with no way and no mark, the two pieces on a and b. */
    static HundredClimb bare(int a, int b) {
        HundredClimb g = game(5, -1, E);
        until(g, HundredClimb.P_PICK);
        for (int sq = 0; sq <= HundredClimb.GOAL; sq++) {
            g.rideTo[sq] = g.markValue[sq] = 0;
            g.markOwner[sq] = -1;
        }
        g.pos[0] = a;
        g.pos[1] = b;
        return g;
    }

    /** One turn: the person presses mine, the two partners the bits of side (2 and 1), the other three the bits of other; stops when the points are given. */
    static void play(HundredClimb g, int mine, int side, int other) {
        if (g.phase != HundredClimb.P_PICK) until(g, HundredClimb.P_PICK);
        g.pressed[1] = side >> 1 & 1;
        g.pressed[2] = side & 1;
        for (int s = 3; s < 6; s++) g.pressed[s] = other >> (s - 3) & 1;
        PlayCheck.key(g, mine == 1 ? '6' : '4', mine == 1 ? Game.RIGHT : Game.LEFT);
        PlayCheck.key(g, '5', Game.FIRE);
        until(g, HundredClimb.P_SCORE);
    }

    static void mark(HundredClimb g, int sq, int owner, int value) {
        g.markOwner[sq] = owner;
        g.markValue[sq] = value;
    }

    static String painted(HundredClimb g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int turnsAll, ours, theirs, capped, pointsMe, pointsSide;

    /** 100 rounds, seat 0 at level a among five at level b: the line the build prints. */
    static String series(int a, int b) {
        int first = 0, places = 0;
        turnsAll = ours = theirs = capped = pointsMe = pointsSide = 0;
        for (int seed = 1; seed <= 100; seed++) {
            HundredClimb g = game(seed, a, b);
            for (int i = 0; i < 100000 && !g.over; i++) PlayCheck.turn(g);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            turnsAll += g.turns;
            if (g.pos[0] >= HundredClimb.GOAL) ours++;
            if (g.pos[1] >= HundredClimb.GOAL) theirs++;
            if (g.pos[0] < HundredClimb.GOAL && g.pos[1] < HundredClimb.GOAL) capped++;
            pointsMe += g.score[0];
            pointsSide += g.score[0] + g.score[1] + g.score[2];
        }
        return Hub.LEVELS[a] + " 하나와 " + Hub.LEVELS[b] + " 다섯 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 점수 평균 "
            + pointsMe / 100 + "." + pointsMe % 100 / 10 + pointsMe % 10 + "점 (우리 편 자리 평균 " + pointsSide / 300 + "." + pointsSide % 300 * 100 / 300 / 10 + pointsSide % 300 * 100 / 300 % 10
            + "점), 한 판에 평균 " + turnsAll / 100 + "." + turnsAll % 100 / 10 + "차례, 우리 말이 닿은 판 " + ours + ", 상대 말이 닿은 판 " + theirs + ", " + HundredClimb.MAX_TURNS + "차례로 끝난 판 " + capped;
    }

    public static void main(String[] args) {
        final int GOAL = HundredClimb.GOAL, WAYS = HundredClimb.WAYS;

        // The generator, over seeds: ten ways, 100 within reach, no ride into another ride.
        boolean shape = true, reach = true, loop = true, pass = true, viaGame = true;
        int shortest = 99, longest = 0;
        java.util.HashSet<String> boards = new java.util.HashSet<String>();
        for (int seed = 1; seed <= 500; seed++) {
            int[] from = new int[WAYS], to = new int[WAYS], ride = new int[GOAL + 1];
            HundredClimb.ways(new Random(seed), from, to);
            int up = 0;
            String key = "";
            for (int i = 0; i < WAYS; i++) {
                shape &= from[i] >= 2 && from[i] < GOAL && to[i] >= 2 && to[i] < GOAL && ride[from[i]] == 0;
                ride[from[i]] = to[i];
                if (to[i] > from[i]) up++;
                shortest = Math.min(shortest, Math.abs(to[i] - from[i]));
                longest = Math.max(longest, Math.abs(to[i] - from[i]));
                key += from[i] + ">" + to[i] + " ";
                for (int j = 0; j < i; j++) shape &= Math.abs(from[i] - from[j]) > 1 && to[i] != to[j];
            }
            boards.add(key);
            shape &= up == WAYS / 2;
            reach &= HundredClimb.reachable(ride);
            loop &= HundredClimb.loopFree(from, to);
            for (int p = 1; p + 2 < GOAL; p++) pass &= ride[p + 1] == 0 || ride[p + 2] == 0;
            if (seed <= 50) {
                HundredClimb g = game(seed, E, E);
                for (int i = 0; i < WAYS; i++) viaGame &= g.rideTo[g.wayFrom[i]] == g.wayTo[i] && g.wayFrom[i] == from[i] && g.wayTo[i] == to[i];
            }
        }
        ok(shape && reach && loop && pass && viaGame, "    생성 판 500개: 통로는 늘 열 쌍(오르는 것 다섯, 내려가는 것 다섯, 길이 " + shortest + " ~ " + longest
            + "칸)이고, 1 에서 100 까지 닿을 수 있고, 내린 칸에서 다시 통로를 타는 되돌이 고리가 없다 (타는 칸끼리 이웃하지 않아 어느 칸에서든 한두 칸 앞에 통로 없는 칸이 있다. 서로 다른 판 "
            + boards.size() + "가지, 게임이 까는 판도 같다)");
        int[] trap = new int[GOAL + 1];
        trap[2] = trap[3] = trap[4] = 1; // every square within reach of 1 leads back to it
        int[] f2 = {10, 20, 3, 4, 5, 6, 7, 8, 9, 11}, t2 = {20, 10, 33, 34, 35, 36, 37, 38, 39, 41};
        ok(!HundredClimb.reachable(trap) && !HundredClimb.loopFree(f2, t2), "    판정 자체: 앞 세 칸이 모두 1 번 칸으로 돌아오는 판은 닿을 수 없다고 하고, 10 에서 20, 20 에서 10 으로 도는 통로는 되돌이 고리라고 한다");

        // (1) A side's piece advances by as many squares as its three pressed 가기.
        String moved = "";
        boolean adv = true;
        for (int k = 0; k <= 3; k++) {
            HundredClimb g = bare(20, 40);
            int side = k >= 3 ? 3 : k >= 2 ? 1 : 0, mine = k >= 1 ? 1 : 0, other = (1 << (3 - k)) - 1;
            play(g, mine, side, other);
            adv &= g.pos[0] == 20 + k && g.pos[1] == 40 + 3 - k && g.count[0] == k && g.count[1] == 3 - k;
            moved += " " + (g.pos[0] - 20) + "/" + (g.pos[1] - 40);
        }
        ok(adv, "(1) 나아가는 칸 = 가기를 누른 수: 우리 편이 0, 1, 2, 3명 누르고 상대 편이 3, 2, 1, 0명 누르면 두 말이 나아간 칸은" + moved);

        // (2) A way carries the piece, and only the square it ends on gives points, to the mark's owner, whichever side's piece it is.
        HundredClimb g = bare(8, 40);
        g.rideTo[10] = 30;
        mark(g, 10, 2, 2); // a mark forced onto the boarding square: it must give nothing
        mark(g, 30, 1, 2);
        mark(g, 43, 0, 1);
        play(g, 1, 2, 7);
        boolean rode = g.pos[0] == 30 && g.via[0] == 10 && g.score[1] == 2 && g.score[2] == 0 && g.pos[1] == 43 && g.score[0] == 1;
        g.pos[1] = 40;
        play(g, 0, 0, 7); // the other side's piece comes to the person's mark again; the person's side stays on the partner's mark
        boolean again = g.pos[0] == 30 && g.score[1] == 2 && g.pos[1] == 43 && g.score[0] == 2;
        ok(rode && again, "(2) 통로 이동과 내린 칸 점수: 8 번 칸에서 두 칸 가 10 번 칸의 통로를 타고 30 번 칸에 내려 그 칸의 표식 주인(곰)이 2점을 얻고, 타는 칸에 억지로 둔 표식은 0점이다. "
            + "상대 말이 내 표식(43 번 칸)에 멈춰도 내가 1점을 얻고, 다시 멈추면 또 1점이다 (내 점수 " + g.score[0] + "). 안 움직인 차례에는 표식 위에 서 있어도 점수가 없다 (곰 " + g.score[1] + "점 그대로)");

        // (3) No mark where a way is boarded; one where it ends is fine.
        g = game(9, -1, N);
        for (int i = 0; i < 100000 && !(g.phase == HundredClimb.P_LAY && g.laySeat() == 0 && g.wait == 0 && !g.busy); i++) PlayCheck.turn(g);
        int way = 0, taken = -1;
        while (way < WAYS - 1 && !g.legal(g.wayTo[way])) way++; // a way whose end is still free
        int board = g.wayFrom[way], land = g.wayTo[way];
        for (int sq = 2; sq < GOAL && taken < 0; sq++) if (g.markOwner[sq] > 0) taken = sq;
        g.cur = board;
        PlayCheck.key(g, '5', Game.FIRE);
        boolean refused = g.laid[0] == 0 && g.markOwner[board] < 0 && g.why == 1;
        g.cur = 1;
        PlayCheck.key(g, '5', Game.FIRE);
        refused &= g.laid[0] == 0 && g.why == 3;
        g.cur = GOAL;
        PlayCheck.key(g, '5', Game.FIRE);
        refused &= g.laid[0] == 0 && g.why == 3;
        if (taken > 0) {
            g.cur = taken;
            PlayCheck.key(g, '5', Game.FIRE);
            refused &= g.laid[0] == 0 && g.why == 2 && g.markOwner[taken] > 0;
        }
        g.cur = land;
        PlayCheck.key(g, '5', Game.FIRE);
        ok(refused && g.laid[0] == 1 && g.markOwner[land] == 0 && g.markValue[land] == 2, "(3) 타는 칸 표식 거부: 통로를 타는 " + board + " 번 칸, 첫 칸과 끝 칸"
            + (taken > 0 ? ", 남의 표식이 있는 " + taken + " 번 칸" : "") + "에는 5 를 눌러도 안 놓이고, 그 통로에서 내리는 " + land + " 번 칸에는 놓인다 (첫 표식은 2점)");
        for (int i = 0; i < 100000 && !(g.phase == HundredClimb.P_LAY && g.laySeat() == 0 && g.wait == 0 && !g.busy); i++) PlayCheck.turn(g);
        int bestFree = g.best(0), waited = 0;
        for (; waited < 1000 && g.laid[0] == 1; waited++) PlayCheck.turn(g);
        boolean byClock = waited == HundredClimb.LAY_T + 1 && g.markOwner[bestFree] == 0 && g.markValue[bestFree] == 2;
        until(g, HundredClimb.P_PRESS);
        int[] twos = new int[3], ones = new int[3];
        boolean legalAll = true;
        for (int sq = 1; sq <= GOAL; sq++) {
            if (g.markOwner[sq] < 0) continue;
            legalAll &= sq >= 2 && sq < GOAL && g.rideTo[sq] == 0;
            if (g.markValue[sq] == 2) twos[g.markOwner[sq]]++;
            else ones[g.markOwner[sq]]++;
        }
        ok(legalAll && twos[0] == 2 && twos[1] == 2 && twos[2] == 2 && ones[0] == 8 && ones[1] == 8 && ones[2] == 8 && byClock,
            "    준비: 셋이 돌아가며 열 개씩(2점 둘, 1점 여덟) 놓고, 표식 서른 개 가운데 타는 칸이나 첫 칸, 끝 칸에 놓인 것은 없다. 내 시간(200틱)이 다 되면 가장 좋은 빈 자리(" + bestFree + " 번 칸)에 놓인다");

        // (4) Reaching or passing 100 ends the round; 99 does not.
        g = bare(98, 50);
        play(g, 1, 3, 0);
        until(g, HundredClimb.P_END);
        boolean over = g.over && g.pos[0] == GOAL;
        g = bare(97, 50);
        play(g, 1, 3, 0);
        until(g, HundredClimb.P_END);
        over &= g.over && g.pos[0] == GOAL;
        g = bare(50, 99);
        play(g, 0, 0, 1);
        until(g, HundredClimb.P_END);
        over &= g.over && g.pos[1] == GOAL && g.pos[0] == 50;
        g = bare(96, 50);
        play(g, 1, 3, 0);
        for (int i = 0; i < 10; i++) PlayCheck.turn(g);
        ok(over && !g.over && g.pos[0] == 99, "(4) 100 을 넘으면 끝: 98 번 칸에서 세 칸(넘음), 97 번 칸에서 세 칸(딱 닿음), 상대 말이 99 번 칸에서 한 칸 가면 그 차례에 판이 끝나고, 96 번 칸에서 세 칸 가 99 번 칸에 서면 이어진다");

        // (5) Places are among the person's own three.
        g = bare(98, 50);
        g.score[0] = 3;
        g.score[1] = 5;
        g.score[2] = 5;
        play(g, 1, 3, 7);
        until(g, HundredClimb.P_END);
        ok(g.over && g.place(0) == 3 && g.place(1) == 1 && g.place(2) == 1 && g.place(3) == 4 && g.place(4) == 4 && g.place(5) == 4 && g.score[3] + g.score[4] + g.score[5] == 0,
            "(5) 순위는 같은 편 셋: 점수가 3, 5, 5 이면 내가 3등이고 곰과 토끼가 함께 1등이다. 상대 편 셋은 점수가 없고 모두 그 뒤(4등)다 (말이 먼저 닿은 편이 어디든 같다)");

        // The clocks, and a round on one key.
        g = game(3, -1, N);
        until(g, HundredClimb.P_PICK);
        PlayCheck.key(g, '4', Game.LEFT);
        int t = 0;
        for (; t < 1000 && g.phase == HundredClimb.P_PICK; t++) PlayCheck.turn(g);
        ok(t == HundredClimb.PICK_T && g.pressed[0] == 0 && g.laid[0] == 10, "    시간 초과: 고르는 시간 100틱이 다 되면 마지막으로 고른 키(쉬기)가 눌린다");
        int longestRound = 0;
        boolean ended = true;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, N);
            int n = 0;
            for (; n < 60000 && !g.over; n++) {
                if (!g.busy && n % 4 == 0) PlayCheck.key(g, '*', 0);
                PlayCheck.turn(g);
            }
            ended &= g.over;
            longestRound = Math.max(longestRound, n);
        }
        ok(ended, "    * 만 눌러도 판이 끝난다: 보통 상대 20판 모두, 가장 긴 판 " + longestRound + "틱");

        // The bots: what they press, and what they lay by.
        g = bare(20, 40);
        g.bot[1] = g.bot[2] = N;
        mark(g, 22, 1, 1);
        int near = g.wish(1);
        mark(g, 22, -1, 0);
        mark(g, 21, 1, 1);
        int close = g.wish(1), none = g.wish(2);
        ok(near == 2 && close == 0 && none == 1, "    보통 봇(우리 편): 제 표식이 두 칸 앞이면 가기, 한 칸 앞이면 쉬기를 바라고, 닿을 표식이 없으면 아무래도 좋다 (둘이 반반으로 누른다고 볼 때 제 표식에 멈출 길이 많은 쪽)");
        g = bare(20, 40);
        for (int s = 0; s < 6; s++) g.bot[s] = N;
        g.rideTo[41] = 70;
        String fast = "" + g.decide(3, 0) + g.decide(4, 0) + g.decide(5, 0);
        g.rideTo[41] = 0;
        mark(g, 43, 0, 2);
        String plain = "" + g.decide(3, 0) + g.decide(4, 0) + g.decide(5, 0);
        for (int s = 3; s < 6; s++) g.bot[s] = H;
        String shy = "" + g.decide(3, 0) + g.decide(4, 0) + g.decide(5, 0);
        ok(fast.equals("100") && plain.equals("111") && shy.equals("110"), "    상대 편 봇은 한 몸처럼 누른다: 한 칸 앞에 오르는 통로가 있으면 한 명만(" + fast + "), 없으면 셋 다(" + plain
            + "), 어려움은 세 칸 앞에 우리 표식이 있으면 두 명만 누른다(" + shy + ")");
        g = game(4, H, E);
        until(g, HundredClimb.P_PRESS);
        int topMine = 0, topTheirs = 0;
        for (int sq = 2; sq < GOAL; sq++) {
            if (g.markOwner[sq] == 0) topMine += g.traffic[sq];
            else if (g.markOwner[sq] == 1) topTheirs += g.traffic[sq];
        }
        HundredClimb h = game(4, E, E);
        int calls = 0;
        while (h.phase == HundredClimb.P_BOARD) {
            PlayCheck.think(h);
            calls++;
        }
        ok(topMine > topTheirs && calls == HundredClimb.DP_STEPS + 1, "    추천 자리: 판을 깔 때 말이 멈추는 횟수를 think() " + HundredClimb.DP_STEPS + "번에 나눠 세고, 어려움은 가장 자주 멈추는 빈칸에 놓는다 (표식 열 개의 합 "
            + topMine + " 대 쉬움 " + topTheirs + ")");

        // Nothing a seat pressed reaches a bot or the screen.
        int swapped = 0, same = 0, decided = 0, alike = 0;
        for (int seed = 1; seed <= 12; seed++) {
            HundredClimb a = game(seed, -1, seed % 2 == 0 ? N : H), b = game(seed, -1, seed % 2 == 0 ? N : H);
            for (int turn = 0; turn < 30 && !a.over; turn++) {
                until(a, HundredClimb.P_PICK);
                until(b, HundredClimb.P_PICK);
                if (a.over) break;
                for (int s = 1; s < 6; s++) { // what a bot presses does not hang on what the others have pressed
                    int[] keep = (int[]) a.pressed.clone();
                    int was = a.decide(s, 500 + s);
                    for (int o = 0; o < 6; o++) if (o != s) a.pressed[o] = 1 - Math.max(0, a.pressed[o]);
                    decided++;
                    if (a.decide(s, 500 + s) == was) alike++;
                    System.arraycopy(keep, 0, a.pressed, 0, 6);
                }
                int x = -1; // two of one side who pressed differently change keys in b: the counts stay
                if (b.pressed[1] != b.pressed[2]) x = 1;
                else if (b.pressed[3] != b.pressed[4]) x = 3;
                else if (b.pressed[4] != b.pressed[5]) x = 4;
                if (x > 0) {
                    int v = b.pressed[x];
                    b.pressed[x] = b.pressed[x + 1];
                    b.pressed[x + 1] = v;
                    swapped++;
                }
                boolean eq = true;
                PlayCheck.key(a, '5', Game.FIRE);
                PlayCheck.key(b, '5', Game.FIRE);
                for (int i = 0; i < 40 && a.phase != HundredClimb.P_PICK && !a.over; i++) {
                    eq &= painted(a).equals(painted(b));
                    PlayCheck.turn(a);
                    PlayCheck.turn(b);
                }
                eq &= painted(a).equals(painted(b)) && a.pos[0] == b.pos[0] && a.pos[1] == b.pos[1] && a.score[1] == b.score[1];
                for (int s = 1; s < 6 && !a.over; s++) eq &= a.pressed[s] == b.pressed[s];
                if (x > 0 && eq) same++;
            }
        }
        ok(swapped > 100 && same == swapped && alike == decided, "    봇의 판단 입력과 그리기 상태에 숨은 값이 없다: 한 편 안의 두 사람이 누른 키를 맞바꾼 " + swapped + "차례 가운데 " + same
            + "차례에서 화면이 글자와 칠까지 같고 다음 차례에 봇들이 누른 키도 같다. 남들이 누른 키를 모두 뒤집어도 봇이 누를 키는 그대로다 (" + alike + "/" + decided + "번)");

        String line = series(H, E);
        ok(line.equals(series(H, E)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(N, E));
        System.out.println("     " + series(H, N));
        System.out.println("     " + series(E, E));
        System.out.println("     " + series(N, N));
        System.out.println("     " + series(H, H));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 다섯 100판: 1등 93번, 평균 1.07등, 점수 평균 39.73점 (우리 편 자리 평균 21.17점), 한 판에 평균 54.0차례, 우리 말이 닿은 판 44, 상대 말이 닿은 판 57, 150차례로 끝난 판 0";
}
