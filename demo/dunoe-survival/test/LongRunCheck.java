/*
 * 이어 이기기 (G56): the rules the plan lists, checked on the game itself, what a promise does and what a bot
 * player can and cannot know, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL
 * fails it.
 */
import javax.microedition.lcdui.Graphics;

public class LongRunCheck {
    static int bad;
    static final int N = LongRun.N, WIN = LongRun.WIN, LOSE = LongRun.LOSE, DRAW = LongRun.DRAW;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code rival}: a bot's level, or -1 for a seat the check plays by hand. */
    static LongRun game(long seed, int me, int rival) {
        return game(seed, me, rival, false, false);
    }

    static LongRun game(long seed, int me, int rival, boolean quiet0, boolean quiet1) {
        LongRun g = new LongRun();
        g.quiet[0] = quiet0;
        g.quiet[1] = quiet1;
        g.start(seed, new int[] {me, rival});
        return g;
    }

    /** On until a seat the check plays by hand has to throw, or the round is over. */
    static void toHand(LongRun g) {
        while (!g.over && (g.busy || g.phase != LongRun.P_THROW || g.bot[g.turn] >= 0)) PlayCheck.turn(g);
    }

    /** The seat whose turn it is throws {@code a} against a friend made to throw {@code b}; on to the next throw by hand. Returns the result. */
    static int play(LongRun g, int a, int b) {
        int d = g.turn;
        g.commit[d][g.order[g.step]] = b;
        g.throwHand(a);
        int r = g.result[d];
        toHand(g);
        return r;
    }

    /** One step of a round both seats play by hand: the rival's game, then the person's, each a win (W), a loss (L) or a draw and then a win (D). */
    static void step(LongRun g, char rival, char mine) {
        for (int d = 1; d >= 0; d--) {
            char c = d == 1 ? rival : mine;
            if (c == 'D') play(g, 0, 0);
            play(g, c == 'L' ? 0 : 1, c == 'L' ? 1 : 0);
        }
    }

    static String painted(LongRun g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The first friend the person meets, with the rival's game against it already played by a 쉬움 bot (which speaks to nobody). */
    static LongRun met(long seed) {
        LongRun g = game(seed, -1, Game.EASY);
        toHand(g);
        return g;
    }

    static int[] tally(int me, int rival, boolean quiet0, boolean quiet1) {
        int[] t = new int[9]; // wins, draws, best of seat 0, best of seat 1, rounds that went on, told, lies, asked to lose, lost as asked
        for (int seed = 1; seed <= 100; seed++) {
            LongRun g = game(seed, me, rival, quiet0, quiet1);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1 && g.place(1) == 2) t[0]++;
            if (g.place(0) == 1 && g.place(1) == 1) t[1]++;
            t[2] += g.best[0];
            t[3] += g.best[1];
            if (g.step > N) t[4]++;
            for (int p = 0; p < g.pact.np; p++) {
                int kind = Pact.kind(g.pact.offer[p]), state = g.pact.state[p];
                if (kind == Pact.TELL && g.pact.told[p] >= 0) {
                    t[5]++;
                    if (state == Pact.BROKEN) t[6]++;
                } else if (kind == Pact.SPARE && (state == Pact.KEPT || state == Pact.BROKEN)) {
                    t[7]++;
                    if (state == Pact.KEPT) t[8]++;
                }
            }
        }
        return t;
    }

    static String series(int me, int rival) {
        int[] t = tally(me, rival, false, false);
        return Hub.LEVELS[me] + " 대 " + Hub.LEVELS[rival] + " 100판: " + t[0] + "승 " + t[1] + "무 " + (100 - t[0] - t[1]) + "패, 최고 이어 이긴 수 평균 " + t[2] / 100 + "." + t[2] % 100 / 10 + t[2] % 10
            + " 대 " + t[3] / 100 + "." + t[3] % 100 / 10 + t[3] % 10 + ", 셋 더 간 판 " + t[4] + ", 들은 말 " + t[5] + "번 가운데 거짓말 " + t[6] + "번, 져 주기로 한 " + t[7] + "번 가운데 져 준 " + t[8] + "번";
    }

    /** Contract: what promises are worth. The same level at both seats; who speaks is switched. */
    static String worth(int lvl) {
        int[] none = tally(lvl, lvl, true, true), mine = tally(lvl, lvl, false, true), theirs = tally(lvl, lvl, true, false), both = tally(lvl, lvl, false, false);
        int lossNone = 100 - none[0] - none[1], lossTheirs = 100 - theirs[0] - theirs[1];
        return Hub.LEVELS[lvl] + "끼리 100판, 내 자리 기준 승 무 패: 둘 다 말을 안 걸면 " + none[0] + " " + none[1] + " " + lossNone + ", 나만 걸면 " + mine[0] + " " + mine[1] + " " + (100 - mine[0] - mine[1])
            + " (승 " + sign(mine[0] - none[0]) + "), 맞수만 걸면 " + theirs[0] + " " + theirs[1] + " " + lossTheirs + " (맞수 승 " + sign(lossTheirs - lossNone) + "), 둘 다 걸면 " + both[0] + " " + both[1] + " "
            + (100 - both[0] - both[1]);
    }

    static String sign(int v) {
        return (v > 0 ? "+" : "") + v;
    }

    public static void main(String[] args) {
        // ---- (1) the longest run, a loss ends a run, a draw is played again with the run as it was ----
        LongRun g = game(1, -1, -1);
        toHand(g);
        String first = g.round(), runs = "", plan = "WWLWWDWLW";
        boolean again = true;
        for (int i = 0; i < N; i++) {
            if (plan.charAt(i) == 'D') { // the draw itself: the same friend again, nothing counted
                play(g, 0, 0);
                play(g, 0, 1);
                int friend = g.order[g.step], before = g.run[0];
                play(g, 2, 2);
                again = g.turn == 0 && g.order[g.step] == friend && g.run[0] == before && g.result[0] == 0 && g.done[0] == i && g.mark[0][friend] == 0;
                play(g, 1, 0);
            } else {
                step(g, 'L', plan.charAt(i));
            }
            runs += " " + g.run[0];
        }
        ok(runs.equals(" 1 2 0 1 2 3 4 0 1") && g.best[0] == 4 && g.best[1] == 0, "(1) 가장 긴 이어 이기기: 승 승 패 승 승 (비김 뒤) 승 승 패 승이면 지금 수가" + runs + " 이고 최고는 4 다 (지면 0 부터 다시 센다)");
        ok(again, "    비기면 그 친구와 한 번 더 한다: 차례도 친구도 그대로이고 이어 이긴 수 2 도 그대로다");
        ok(g.over && g.step == N && g.place(0) == 1 && g.place(1) == 2 && first.equals("1/9") && g.round().equals("9/9"), "    아홉 판 뒤 최고가 다르면(4 대 0) 거기서 끝나고 긴 쪽이 1등이다. 머리글은 " + first + " 에서 " + g.round());

        // ---- (2) the two meet the nine in the same order, the rival first ----
        int games = 0, replays = 0;
        boolean order = true;
        for (int seed = 1; seed <= 100; seed++) {
            LongRun b = game(seed, Game.NORMAL, Game.NORMAL);
            String seq = "";
            int last = -1;
            while (!b.over) {
                PlayCheck.turn(b);
                if (b.phase != LongRun.P_SHOW || b.wait != LongRun.SHOW_T) continue; // a throw was just made
                games++;
                if (b.result[b.turn] == DRAW) {
                    replays++;
                    last = b.turn * 100 + b.order[b.step];
                    continue;
                }
                if (last >= 0) order &= last == b.turn * 100 + b.order[b.step];
                last = -1;
                seq += b.turn + "" + b.order[b.step] + " ";
            }
            order &= seq.startsWith("10 00 11 01 12 02 13 03 14 04 15 05 16 06 17 07 18 08 ") && (seq.length() == 54 || seq.length() == 72);
            for (int i = 54; i + 5 < seq.length(); i += 6) order &= seq.charAt(i) == '1' && seq.charAt(i + 3) == '0' && seq.charAt(i + 1) == seq.charAt(i + 4);
        }
        ok(order && replays > 100, "(2) 둘이 같은 순서: 봇끼리 100판의 가위바위보 " + games + "번 모두 친구마다 맞수가 먼저 하고 내가 다음에 하며, 아홉 친구를 첫째부터 차례로 만난다 (비겨서 같은 친구와 다시 한 " + replays + "번 포함)");

        // ---- (4) level after nine: three more, drawn from the nine ----
        g = game(2, -1, -1);
        toHand(g);
        for (int i = 0; i < N; i++) step(g, 'W', 'W');
        int a = g.order[N], b = g.order[N + 1], c = g.order[N + 2];
        boolean drawn = !g.over && g.step == N && g.steps() == N + 3 && a >= 0 && a < N && b >= 0 && b < N && c >= 0 && c < N && a != b && b != c && a != c && g.round().equals("더 1/3");
        step(g, 'L', 'W');
        boolean on = !g.over && g.run[0] == 10 && g.best[0] == 10 && g.best[1] == 9;
        step(g, 'W', 'L');
        step(g, 'W', 'W');
        ok(drawn && on && g.over && g.step == N + 3 && g.place(0) == 1 && g.place(1) == 2 && g.round().equals("더 3/3"),
            "(4) 같으면 셋 더: 아홉 판을 다 이겨 9 대 9 면 아홉 가운데 서로 다른 셋(" + a + " " + b + " " + c + "번 친구)과 더 한다. 이어 이긴 수는 이어져서 10 이 되고, 셋을 다 한 뒤 10 대 9 로 끝난다");
        g = game(3, -1, -1);
        toHand(g);
        for (int i = 0; i < N + 3; i++) step(g, 'W', 'W');
        ok(g.over && g.best[0] == 12 && g.best[1] == 12 && g.place(0) == 1 && g.place(1) == 1, "    셋을 더 하고도 같으면(12 대 12) 비긴다");

        // ---- (3) a promise kept or broken is decided by the seed, the temperament and the trust: nothing else ----
        String x = answers(11, false), y = answers(11, false), z = answers(11, true);
        ok(x.equals(y) && !x.equals(z), "(3) 약속 지킴 판정이 결정론: 같은 시드와 같은 키면 아홉 친구의 답이 같다 (" + x + "). 두 친구에게 먼저 인사하면 달라진다 (" + z + ")");

        // what was told: a friend that keeps its word throws the hand it told, one that breaks it throws the hand that beats the answer to it
        int kept = 0, lied = 0;
        for (int seed = 20; seed < 50; seed++) {
            g = met(seed);
            int k = g.order[g.step], h = 2 + k;
            g.pact.temper[h] = Pact.LOYAL;
            boolean yes = g.pact.ask(0, h, Pact.offer(Pact.TELL, 0, 0)) == Pact.YES;
            int told = g.heard[0][k];
            g.throwHand(LongRun.beat(told));
            if (yes && g.their[0] == told && g.result[0] == WIN && g.proved[0][k] == 1 && g.pact.trust[0][h] == 1) kept++;

            g = met(seed);
            g.pact.temper[h] = Pact.CALC;
            g.pact.trust[h][1] = 1; // it likes the rival more
            yes = g.pact.ask(0, h, Pact.offer(Pact.TELL, 0, 0)) == Pact.YES;
            told = g.heard[0][k];
            int p = g.heardIn[0][k];
            g.throwHand(LongRun.beat(told));
            if (yes && g.their[0] != told && g.their[0] == LongRun.beat(LongRun.beat(told)) && g.result[0] == LOSE && g.proved[0][k] == 2 && g.pact.trust[0][h] == -2
                && g.pact.state[p] == Pact.BROKEN) lied++;
        }
        ok(kept == 30 && lied == 30, "    알려 준 손: 의리형 친구는 30판 모두 알려 준 손을 내서 믿고 낸 내가 이긴다. 맞수를 더 믿는 계산형 친구는 30판 모두 알려 준 손과 다른 손, 그것도 내가 믿고 낸 손을 이기는 손을 낸다 (들킨 거짓말에 내 믿음은 -2)");

        // asked to lose: kept, the friend loses to whatever is thrown; broken, it just plays
        boolean gave = true;
        for (int hand = 0; hand < 3; hand++) {
            g = met(50 + hand);
            int k = g.order[g.step], h = 2 + k;
            g.pact.temper[h] = Pact.LOYAL;
            boolean yes = g.pact.ask(0, h, Pact.offer(Pact.SPARE, 0, 0)) == Pact.YES;
            int p = g.spare[0][k];
            g.throwHand(hand);
            gave &= yes && g.result[0] == WIN && g.their[0] == (hand + 2) % 3 && g.pact.state[p] == Pact.KEPT && g.pact.trust[h][0] == 1 && g.run[0] == 1;
        }
        int broke = 0, notWon = 0, habit = 0;
        boolean later = true;
        for (int seed = 60; seed < 90; seed++) {
            g = met(seed);
            int k = g.order[g.step], h = 2 + k;
            g.pact.temper[h] = Pact.CALC;
            later &= g.pact.ask(0, h, Pact.offer(Pact.SPARE, 0, 0)) == Pact.LATER && g.spare[0][k] < 0; // unasked-for, a 계산형 friend will not give a game away
            g = met(seed);
            g.pact.temper[h] = Pact.CALC;
            g.pact.ask(0, h, Pact.offer(Pact.GIFT, 0, 0));
            later &= g.pact.ask(0, h, Pact.offer(Pact.SPARE, 0, 0)) == Pact.YES && g.pact.keeps(g.spare[0][k], h);
            g.pact.trust[h][1] = 2; // and then the rival got closer to it
            int p = g.spare[0][k];
            g.throwHand(seed % 3);
            if (g.pact.state[p] == Pact.BROKEN && g.pact.trust[0][h] == -2) broke++;
            if (g.result[0] != WIN) notWon++;
            if (g.their[0] == g.habit[k]) habit++;
        }
        ok(gave && later && broke == 30 && notWon >= 10 && habit >= 10, "    져 주기: 지키는 친구는 내가 가위를 내든 바위를 내든 보를 내든 진다. 계산형 친구는 그냥 부탁하면 미루고 인사를 받은 뒤에는 들어준다. 그 뒤 맞수를 더 믿게 되면 30판 모두 약속을 깨고 제 손을 낸다 (버릇대로 "
            + habit + "판, 내가 못 이긴 판 " + notWon + ")");

        // ---- what a bot player knows: nothing a friend hides ----
        final int J = 3;
        int blind = 0, same = 0, told = 0, went = 0, fooled = 0, differed = 0, screens = 0;
        for (int seed = 1; seed <= 80; seed++) {
            LongRun u = game(seed, -1, Game.NORMAL), v = game(seed, -1, Game.NORMAL);
            v.habit[J] = (v.habit[J] + 1) % 3; // the fourth friend has another habit
            boolean alike = true;
            int turns = 0;
            while (!u.over && !(u.step == J && u.turn == 1 && u.phase == LongRun.P_SHOW)) {
                alike &= u.phase == v.phase && painted(u).equals(painted(v));
                turns++;
                if (!u.busy && u.phase == LongRun.P_THROW && u.turn == 0) {
                    u.throwHand(seed % 3);
                    v.throwHand(seed % 3);
                } else {
                    PlayCheck.turn(u);
                    PlayCheck.turn(v);
                }
            }
            if (alike) screens += turns;
            if (u.their[1] != v.their[1]) differed++;
            if (u.heard[1][J] < 0 && v.heard[1][J] < 0) { // the rival was told nothing by it
                blind++;
                if (alike && u.hand[1] == v.hand[1]) same++;
            } else {
                told++;
                if (alike && u.hand[1] == LongRun.beat(u.heard[1][J])) went++;
                if (u.proved[1][J] == 2 && u.result[1] == LOSE) fooled++;
            }
        }
        ok(blind > 10 && same == blind && told > 10 && went == told && fooled > 0 && differed > 20, "    맞수는 친구의 버릇과 낼 손을 모른다: 넷째 친구의 버릇을 바꾼 두 판 80쌍에서, 들은 말이 없는 " + blind
            + "판은 그 친구가 손을 낼 때까지 맞수의 손과 화면이 글자와 칠까지 같다 (화면 " + screens + "장, 친구의 손은 " + differed + "쌍에서 달랐다). 들은 말이 있는 " + told + "판은 화면이 같고 맞수는 들은 손을 이기는 손을 냈으며 그 가운데 " + fooled + "판은 거짓말에 졌다");
        String levels = "";
        for (int lvl = 0; lvl < 3; lvl++)
            levels += " " + LongRun.pick(lvl, 0, true, new int[] {0, 0, 3}, 2) + LongRun.pick(lvl, 0, false, new int[] {0, 0, 3}, 2) + LongRun.pick(lvl, -1, true, new int[] {0, 0, 0}, 2);
        ok(levels.equals(" 222 102 102"), "    맞수 3단계 (믿는 말 「가위」가 있을 때, 못 믿을 때 보를 세 번 본 친구에게, 본 것도 없을 때 내는 손. 0 가위 1 바위 2 보):" + levels
            + " — 쉬움은 아무 손, 보통과 어려움은 믿는 말을 이기는 바위, 아니면 가장 많이 본 손을 이기는 가위");
        g = game(4, Game.HARD, Game.HARD, false, true);
        int greets = 0;
        while (g.busy || g.phase == LongRun.P_DEAL) PlayCheck.turn(g);
        for (int p = 0; p < g.pact.np; p++) if (Pact.kind(g.pact.offer[p]) == Pact.GIFT && g.pact.from[p] == 0) greets++;
        boolean silent = true;
        while (!g.over) PlayCheck.turn(g);
        for (int p = 0; p < g.pact.np; p++) silent &= g.pact.from[p] != 1;
        ok(greets == 2 && silent && g.greets[0] == 0 && g.asks[1] == LongRun.TALKS, "    어려움은 첫 친구를 만나기 전에 두 친구에게 인사한다. 말을 안 걸게 한 자리는 판이 끝날 때까지 한 번도 안 건다");

        // ---- out of time ----
        g = met(5);
        int t = 0;
        while (g.phase == LongRun.P_THROW) {
            PlayCheck.turn(g);
            t++;
        }
        ok(t == LongRun.PICK_T && g.hand[0] >= 0 && g.hand[0] < 3, "    시간 초과: " + LongRun.PICK_T + "틱 뒤 아무 손이나 나간다");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     약속이 판에 보탬이 되는가: " + worth(Game.NORMAL));
        System.out.println("     약속이 판에 보탬이 되는가: " + worth(Game.HARD));
        if (bad > 0) System.exit(1);
    }

    /** What the nine say when the person asks each in turn what it will throw and then to lose, greeting the first two beforehand if {@code greet}. */
    static String answers(long seed, boolean greet) {
        LongRun g = met(seed);
        if (greet) for (int k = 0; k < 2; k++) g.pact.ask(0, 2 + k, Pact.offer(Pact.GIFT, 0, 0));
        String s = "";
        for (int k = 0; k < N; k++) {
            int tell = g.pact.ask(0, 2 + k, Pact.offer(Pact.TELL, 0, 0));
            s += tell != Pact.YES ? "x" : g.heard[0][k] == g.commit[0][k] ? "참" : "거";
            int lose = g.pact.ask(0, 2 + k, Pact.offer(Pact.SPARE, 0, 0));
            s += lose == Pact.YES ? (g.pact.keeps(g.spare[0][k], 2 + k) ? "o" : "v") : lose == Pact.LATER ? "." : "x";
            s += k < N - 1 ? " " : "";
        }
        return s;
    }

    static final String PINNED = "어려움 대 쉬움 100판: 77승 11무 12패, 최고 이어 이긴 수 평균 4.34 대 2.58, 셋 더 간 판 15, 들은 말 87번 가운데 거짓말 2번, 져 주기로 한 179번 가운데 져 준 171번";
}
