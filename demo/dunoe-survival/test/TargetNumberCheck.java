/*
 * 목표 수 만들기 (G36): the rules the plan lists, checked on the game itself, what the bot can and cannot know
 * of the board, when the bots press, and 100 seeded rounds of bots whose outcome is pinned. Run by the build;
 * a FAIL fails it.
 */
import java.util.Arrays;
import javax.microedition.lcdui.Graphics;

public class TargetNumberCheck {
    static int bad;
    static final int PLUS = TargetNumber.PLUS, MINUS = TargetNumber.MINUS, TIMES = TargetNumber.TIMES, DIVIDE = TargetNumber.DIVIDE;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code rival}: a bot's level, or -1 for a seat the check plays by hand. */
    static TargetNumber game(long seed, int me, int rival) {
        TargetNumber g = new TargetNumber();
        g.start(seed, new int[] {me, rival});
        return g;
    }

    /** On to the next race (a target is up and nobody has pressed), or the end. */
    static void toRace(TargetNumber g) {
        while (!g.over && (g.busy || g.phase != TargetNumber.P_RACE)) PlayCheck.turn(g);
    }

    /** On until the three picked have been turned over and judged. */
    static void toVerdict(TargetNumber g) {
        while (g.phase == TargetNumber.P_FLIP) PlayCheck.turn(g);
        while (g.busy) PlayCheck.turn(g);
    }

    static int where(TargetNumber g, int v) {
        for (int c = 0; c < TargetNumber.CELLS; c++) if (g.cell[c] == v) return c;
        return -1;
    }

    /** The cells of one way to make the target: number, sign, number. */
    static int[] answer(TargetNumber g) {
        for (int a = 1; a <= 12; a++) for (int op = PLUS; op <= DIVIDE; op++) for (int b = 1; b <= 12; b++)
            if (a != b && TargetNumber.value(a, op, b) == g.target) return new int[] {where(g, a), where(g, op), where(g, b)};
        return null;
    }

    static void pick(TargetNumber g, int s, int a, int b, int c) {
        g.pick(s, a);
        g.pick(s, b);
        g.pick(s, c);
    }

    static String painted(TargetNumber g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int median(int[] v, int n) {
        int[] s = Arrays.copyOf(v, n);
        Arrays.sort(s);
        return n == 0 ? 0 : s[n / 2];
    }

    /** Set by series(): the median tick a bot's press was drawn at (both seats, every target), and the median tick of the first press. */
    static int drawn, firstPress;

    static String series(int me, int rival) {
        int win = 0, draw = 0, points = 0, targets = 0, capped = 0, answers = 0, rights = 0, nobody = 0, guessed = 0, ticks = 0, longest = 0, nd = 0, nf = 0;
        int[] d = new int[100 * 2 * TargetNumber.TARGETS], f = new int[100 * TargetNumber.TARGETS];
        for (int seed = 1; seed <= 100; seed++) {
            TargetNumber g = game(seed, me, rival);
            int t = 0;
            while (!g.over) {
                int before = g.phase, flipped = g.flipped;
                PlayCheck.turn(g);
                t++;
                if (before == TargetNumber.P_PLAN && g.phase == TargetNumber.P_RACE) {
                    for (int s = 0; s < 2; s++) {
                        d[nd++] = g.botPress[s];
                        if (!g.sure[s]) guessed++;
                    }
                }
                if (before == TargetNumber.P_RACE && g.phase == TargetNumber.P_PICK) f[nf++] = g.firstAt;
                if (g.phase == TargetNumber.P_FLIP && flipped == 2 && g.flipped == 3) {
                    answers++;
                    if (g.right) rights++;
                }
                if (g.phase == TargetNumber.P_REST && before != TargetNumber.P_REST && !g.right) nobody++;
            }
            if (g.place(0) == 1 && g.place(1) == 2) win++;
            if (g.place(0) == 1 && g.place(1) == 1) draw++;
            points += g.points[0];
            targets += g.targets;
            if (g.points[0] < TargetNumber.WIN && g.points[1] < TargetNumber.WIN) capped++;
            ticks += t;
            longest = Math.max(longest, t);
        }
        drawn = median(d, nd);
        firstPress = median(f, nf);
        return Hub.LEVELS[me] + " 대 " + Hub.LEVELS[rival] + " 100판: " + win + "승 " + draw + "무 " + (100 - win - draw) + "패, 평균 " + points / 100 + "." + points % 100 / 10 + points % 10 + "점, 목표 평균 "
            + targets / 100 + "." + targets % 100 / 10 + "개 (아무도 못 맞힌 목표 " + nobody + "/" + targets + ", 스무 목표를 다 쓴 판 " + capped + "), 답 " + answers + "번 가운데 정답 " + rights * 100 / answers
            + "%, 답을 모르고 누른 비율 " + guessed * 100 / nd + "%, 누르는 틱 중앙값 " + drawn + " (먼저 누른 틱 중앙값 " + firstPress + "), 평균 " + ticks / 1000 + "초 (가장 긴 판 " + longest / 10 + "초)";
    }

    public static void main(String[] args) {
        // ---- (1) the targets are the numbers the board makes, every pair and sign counted ----
        boolean[] mine = new boolean[TargetNumber.MOST + 2];
        int n = 0;
        for (int a = 1; a <= 12; a++) {
            for (int b = 1; b <= 12; b++) {
                if (a == b) continue;
                int[] v = {a + b, a - b >= 1 ? a - b : 0, a * b, a % b == 0 ? a / b : 0};
                for (int i = 0; i < 4; i++) {
                    if (v[i] > 0 && !mine[v[i]]) n++;
                    if (v[i] > 0) mine[v[i]] = true;
                }
            }
        }
        TargetNumber g = game(1, -1, -1);
        toRace(g);
        boolean set = g.ncan == n;
        String out = "";
        for (int v = 0; v <= TargetNumber.MOST; v++) {
            set &= g.can[v] == mine[v];
            if (v <= 30 && !g.can[v]) out += " " + v;
        }
        ok(set && g.can[1] && g.can[23] && g.can[132] && !g.can[0] && !g.can[29] && !g.can[131], "(1) 목표 수 집합 = 전수 계산: 수 둘과 기호 하나(12 x 11 x 4 = 528가지)로 만들 수 있는 자연수 " + n
            + "개와 같다 (1 과 132 는 되고 0, 29, 131 은 안 된다. 30 까지에서 안 되는 수:" + out + ")");
        ok(TargetNumber.value(12, DIVIDE, 4) == 3 && TargetNumber.value(7, DIVIDE, 2) == 0 && TargetNumber.value(5, MINUS, 4) == 1 && TargetNumber.value(3, MINUS, 5) == 0
            && TargetNumber.value(3, PLUS, 4) == 7 && TargetNumber.value(11, TIMES, 12) == 132, "(1) 나눗셈은 나누어떨어질 때만(12 ÷ 4 = 3, 7 ÷ 2 는 없음), 뺄셈은 1 이상 남을 때만(5 - 4 = 1, 3 - 5 는 없음) 값이 된다");

        // ---- (2) number, sign, number: in that order ----
        int[] a = answer(g);
        g.press(0);
        pick(g, 0, a[1], a[0], a[2]);
        boolean signFirst = g.phase == TargetNumber.P_FLIP && g.value == 0 && !g.right;
        toVerdict(g);
        signFirst &= g.points[0] == 0 && g.presser == 1 && g.chance;
        TargetNumber g2 = game(1, -1, -1);
        toRace(g2);
        g2.press(0);
        pick(g2, 0, a[0], a[2], a[1]);
        boolean signLast = g2.value == 0 && !g2.right;
        g2 = game(1, -1, -1);
        toRace(g2);
        g2.press(0);
        pick(g2, 0, a[0], a[1], a[2]);
        boolean inOrder = g2.value == g2.target && g2.right;
        toVerdict(g2);
        ok(signFirst && signLast && inOrder && g2.points[0] == 1 && g2.phase == TargetNumber.P_REST, "(2) 순서는 수, 기호, 수다: 목표 " + g.target + " 을 만드는 세 칸을 기호부터 고르거나 기호를 맨 뒤에 고르면 틀리고(값 없음), 수, 기호, 수 순서로 고르면 1점이다");

        // ---- (3) the same cell twice ----
        g2 = game(2, -1, -1);
        toRace(g2);
        a = answer(g2);
        boolean early = !g2.pick(0, a[0]); // nobody has pressed
        g2.press(0);
        boolean once = g2.pick(0, a[0]), twice = g2.pick(0, a[0]), other = g2.pick(1, a[1]);
        g2.press(1);
        ok(early && once && !twice && !other && g2.nsel == 1 && g2.presser == 0, "(3) 같은 칸을 두 번 고르면 거부된다 (고른 칸 수 그대로 1). 누르기 전에는 못 고르고, 먼저 누른 쪽만 고른다");

        // ---- (4) wrong, late, given up: the other side's chance, twenty seconds; after that the next target ----
        g2.pick(0, a[2]);
        g2.pick(0, a[1]);
        toVerdict(g2);
        boolean wrong = !g2.right && g2.presser == 1 && g2.chance && g2.phase == TargetNumber.P_PICK && g2.time == TargetNumber.CHANCE_T && g2.nsel == 0;
        pick(g2, 1, a[0], a[1], a[2]);
        toVerdict(g2);
        wrong &= g2.points[1] == 1 && g2.points[0] == 0 && g2.phase == TargetNumber.P_REST;
        toRace(g2);
        int was = g2.target, t = 0;
        g2.press(1);
        while (g2.phase == TargetNumber.P_PICK && g2.presser == 1) {
            PlayCheck.turn(g2);
            t++;
        }
        boolean late = t == TargetNumber.PICK_T && g2.presser == 0 && g2.chance && g2.time == TargetNumber.CHANCE_T;
        PlayCheck.key(g2, '*', 0);
        boolean gaveUp = g2.phase == TargetNumber.P_REST && g2.points[0] == 0 && g2.points[1] == 1;
        toRace(g2);
        ok(wrong && late && gaveUp && g2.target != was && g2.targets == 3, "(4) 틀리면 상대에게 기회가 간다(20초 = " + TargetNumber.CHANCE_T + "틱, 맞히면 그쪽 1점). 5초(" + TargetNumber.PICK_T
            + "틱) 안에 셋을 못 골라도 그렇다. 기회를 받은 쪽까지 틀리거나 * 로 그만두면 점수 없이 다음 목표로 간다");
        g2 = game(3, -1, -1);
        toRace(g2);
        t = 0;
        while (g2.phase == TargetNumber.P_RACE) {
            PlayCheck.turn(g2);
            t++;
        }
        ok(t == TargetNumber.RACE_T && g2.phase == TargetNumber.P_REST && g2.first < 0, "    아무도 안 누르면 20초(" + TargetNumber.RACE_T + "틱) 뒤에 그 목표는 넘어간다");

        // ---- (5) no target twice; first to seven; twenty targets at the most ----
        boolean fresh = true, made = true, ends = true;
        int rounds = 0, all = 0;
        for (int level = 0; level < 3; level++) {
            for (int seed = 1; seed <= 100; seed++) {
                g = game(seed * 7 + level, level, level);
                boolean[] seen = new boolean[TargetNumber.MOST + 1];
                int at = 0;
                while (!g.over) {
                    PlayCheck.turn(g);
                    if (g.targets == at) continue;
                    at = g.targets;
                    fresh &= !seen[g.target];
                    made &= g.can[g.target];
                    seen[g.target] = true;
                    all++;
                }
                rounds++;
                int top = Math.max(g.points[0], g.points[1]);
                ends &= top <= TargetNumber.WIN && (top == TargetNumber.WIN || g.targets == TargetNumber.TARGETS) && g.targets <= TargetNumber.TARGETS;
            }
        }
        ok(fresh && made && ends, "(5) 같은 목표는 한 판에 다시 안 나온다: 봇끼리 " + rounds + "판의 목표 " + all + "개가 판마다 서로 다르고 모두 만들 수 있는 수다. 판은 한쪽이 7점이 되거나 목표 스무 개를 다 쓰면 끝난다");

        // ---- the showing: five seconds, and nothing is heard ----
        g = game(4, -1, Game.NORMAL);
        while (g.busy) PlayCheck.turn(g);
        boolean showing = g.phase == TargetNumber.P_SHOW && g.time == TargetNumber.SHOW_T;
        PlayCheck.key(g, '5', Game.FIRE);
        g.press(0);
        t = 0;
        while (g.phase == TargetNumber.P_SHOW) {
            PlayCheck.turn(g);
            t++;
        }
        ok(showing && t == TargetNumber.SHOW_T && g.presser < 0, "    처음 5초(" + TargetNumber.SHOW_T + "틱) 동안 열여섯 칸을 모두 보여 주고, 그동안에는 누를 수 없다");

        // ---- the bot's memory: a cell turned over for an answer is learnt ----
        g = game(5, -1, Game.EASY);
        toRace(g);
        for (int v = 1; v <= DIVIDE; v++) g.at[1][v] = -1; // it has forgotten everything
        g.botPress[1] = 100000;
        g.press(0);
        pick(g, 0, 3, 7, 11);
        while (g.phase == TargetNumber.P_FLIP) PlayCheck.turn(g);
        boolean learnt = g.at[1][g.cell[3]] == 3 && g.at[1][g.cell[7]] == 7 && g.at[1][g.cell[11]] == 11;
        int knows = 0;
        for (int v = 1; v <= DIVIDE; v++) if (g.at[1][v] >= 0) knows++;
        int[] kept = new int[3];
        for (int level = 0; level < 3; level++) {
            for (int seed = 1; seed <= 50; seed++) {
                TargetNumber x = game(seed, -1, level);
                for (int v = 1; v <= DIVIDE; v++) if (x.at[1][v] >= 0 && x.cell[x.at[1][v]] == v) kept[level]++;
            }
        }
        ok(learnt && knows == 3 && Math.abs(kept[0] - 400) < 40 && Math.abs(kept[1] - 600) < 40 && kept[2] > 740, "    봇의 기억: 처음 본 칸을 수준별 0.5, 0.75, 0.95 로 기억하고(800칸 가운데 " + kept[0] + ", " + kept[1] + ", "
            + kept[2] + "칸), 답으로 뒤집힌 세 칸은 다 잊은 봇도 다시 기억한다");

        // ---- what the bot knows: nothing of a cell it does not remember ----
        int blind = 0, same = 0, moved = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TargetNumber x = game(seed, -1, Game.NORMAL), y = game(seed, -1, Game.NORMAL);
            // two cells the bot does not remember change places under the second game's covers
            int p = -1, q = -1;
            for (int c = 0; c < TargetNumber.CELLS; c++) {
                if (x.at[1][x.cell[c]] >= 0) continue;
                if (p < 0) p = c;
                else q = c;
            }
            if (q < 0) continue;
            int v = y.cell[p];
            y.cell[p] = y.cell[q];
            y.cell[q] = v;
            blind++;
            toRace(x);
            toRace(y);
            boolean alike = painted(x).equals(painted(y)) && x.target == y.target && x.botPress[1] == y.botPress[1];
            while (x.phase != TargetNumber.P_FLIP) PlayCheck.turn(x);
            while (y.phase != TargetNumber.P_FLIP) PlayCheck.turn(y);
            alike &= x.firstAt == y.firstAt && x.sel[0] == y.sel[0] && x.sel[1] == y.sel[1] && x.sel[2] == y.sel[2];
            if (alike) same++;
            for (int i = 0; i < 3; i++) if (x.sel[i] == p || x.sel[i] == q) moved++;
        }
        ok(blind > 50 && same == blind && moved > 0, "    정보 구조: 봇의 판단 입력과 그리기 상태에 숨은 값이 없다. 봇이 기억 못 하는 두 칸을 덮인 채 맞바꿔도 " + blind + "판 모두 봇이 누르는 틱과 고르는 세 칸이 같고 화면도 글자와 칠까지 같다 (바꾼 칸을 고른 것이 "
            + moved + "번). 봇은 제 기억(at)만 읽는다");

        String line = series(Game.NORMAL, Game.NORMAL);
        ok(line.equals(series(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        String easy = series(Game.EASY, Game.EASY);
        int de = drawn, fe = firstPress;
        String normal = series(Game.NORMAL, Game.NORMAL);
        int dn = drawn, fn = firstPress;
        String hard = series(Game.HARD, Game.HARD);
        int dh = drawn, fh = firstPress;
        ok(de > dn && dn > dh && dh >= TargetNumber.PRESS[Game.HARD][0], "    먼저 누르기: 봇이 누르는 틱은 수준별 분포에서 뽑는다 (쉬움 " + range(0) + ", 보통 " + range(1) + ", 어려움 " + range(2) + ", 답을 모르면 "
            + TargetNumber.GUESS_T + "틱 늦게). 봇 대 봇 100판의 중앙값은 쉬움 " + de + ", 보통 " + dn + ", 어려움 " + dh + "틱이고 둘 가운데 먼저 누른 틱의 중앙값은 " + fe + ", " + fn + ", " + fh + "틱이다");
        System.out.println("     " + easy);
        System.out.println("     " + hard);
        System.out.println("     " + series(Game.HARD, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        if (bad > 0) System.exit(1);
    }

    static String range(int level) {
        return TargetNumber.PRESS[level][0] + " ~ " + (TargetNumber.PRESS[level][1] - 1);
    }

    static final String PINNED = "보통 대 보통 100판: 52승 0무 48패, 평균 5.54점, 목표 평균 11.1개 (아무도 못 맞힌 목표 15/1118, 스무 목표를 다 쓴 판 0), 답 1165번 가운데 정답 94%, 답을 모르고 누른 비율 16%, 누르는 틱 중앙값 49 (먼저 누른 틱 중앙값 40), 평균 132초 (가장 긴 판 188초)";
}
