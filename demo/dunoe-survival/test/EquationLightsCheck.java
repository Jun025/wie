/*
 * 수식 신호등 (G12): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bot against bot whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;

public class EquationLightsCheck {
    static final String SIGNS = "0123456789+-*/=^", LAMPS = "빨노초";
    static int bad;
    // (3), over every series() so far and per level: guesses handed in, searches that ran out, and of the others:
    // guesses that are no equation, and guesses that contradict a lamp the bot has seen (in what its level keeps).
    static final int[] guesses = new int[3], ranOut = new int[3], untrue = new int[3], broken = new int[3];
    static int secrets, badSecrets;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** "12+3*4=24" as cells: - * / stand for the minus, times and divide signs, _ for an empty cell. */
    static int[] eq(String s) {
        int[] c = new int[s.length()];
        for (int i = 0; i < c.length; i++) c[i] = SIGNS.indexOf(s.charAt(i));
        return c;
    }

    static String str(int[] c) {
        String s = "";
        for (int i = 0; i < c.length; i++) s += c[i] < 0 ? '_' : SIGNS.charAt(c[i]);
        return s;
    }

    static int rule(String s) {
        return EquationLights.check(eq(s));
    }

    /** The lamps guess lights against secret, a letter a cell: 초 green, 노 yellow, 빨 red. */
    static String lamps(String secret, String guess) {
        int[] out = new int[9];
        EquationLights.signal(eq(secret), eq(guess), out);
        String s = "";
        for (int i = 0; i < 9; i++) s += LAMPS.charAt(out[i]);
        return s;
    }

    static EquationLights game(long seed, int me, int other) {
        EquationLights g = new EquationLights();
        g.start(seed, new int[] {me, other});
        return g;
    }

    /**
     * (3) Both guesses of the turn that has just been handed in, against every lamp their bot has seen.
     * 어려움 keeps everything: had its guess been the secret, each earlier guess would have lit exactly
     * as it did. 보통 keeps the cells (a green stays, a character is not put again where it was not
     * green) and the characters a guess showed to be absent. 쉬움 keeps the cells only.
     */
    static void inspect(EquationLights g) {
        int[] out = new int[9];
        for (int s = 0; s < 2; s++) {
            int lvl = g.bot[s];
            int[] now = g.guess[s][g.turn - 1];
            guesses[lvl]++;
            if (g.fell[s]) {
                ranOut[lvl]++;
                continue;
            }
            if (EquationLights.check(now) != 0) untrue[lvl]++;
            boolean fits = true;
            for (int t = 0; t < g.turn - 1; t++) {
                int[] was = g.guess[s][t], lamp = g.lamp[s][t];
                EquationLights.signal(now, was, out);
                for (int i = 0; i < 9; i++) {
                    if (lvl == Game.HARD) {
                        fits &= out[i] == lamp[i];
                        continue;
                    }
                    fits &= (lamp[i] == EquationLights.GREEN) == (now[i] == was[i]);
                    boolean lit = false; // 보통: a red character that lit nowhere in that guess is not in the secret
                    for (int j = 0; j < 9; j++) lit |= was[j] == was[i] && lamp[j] != EquationLights.RED;
                    if (lvl == Game.NORMAL && !lit) for (int j = 0; j < 9; j++) fits &= now[j] != was[i];
                }
            }
            if (!fits) broken[lvl]++;
        }
    }

    /** 100 rounds, seat 0 at level a against seat 1 at level b: the line the build prints. */
    static String series(int a, int b) {
        int win = 0, lose = 0, turns = 0, unsolved = 0;
        for (int seed = 1; seed <= 100; seed++) {
            EquationLights g = game(seed, a, b);
            while (!g.over) {
                int before = g.phase;
                PlayCheck.turn(g);
                if (g.phase == EquationLights.P_HIDE && before != EquationLights.P_HIDE) inspect(g);
            }
            for (int s = 0; s < 2; s++, secrets++) if (EquationLights.check(g.secret[s]) != 0) badSecrets++;
            if (g.place(0) < g.place(1)) win++;
            else if (g.place(0) > g.place(1)) lose++;
            turns += g.turn;
            if (g.solved[0] == 0 && g.solved[1] == 0) unsolved++;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 "
            + turns / 100 + "." + turns % 100 / 10 + turns % 10 + "차례, 열두 차례 안에 아무도 못 맞힌 판 " + unsolved;
    }

    public static void main(String[] args) {
        // (1) the checker, rule by rule
        ok(rule("12+3*4=24") == 0 && rule("0+12=12+0") == 0 && rule("100-0=100") == 0,
            "(1) 규칙에 맞는 참인 식은 통과: 12+3*4=24, 0+12=12+0, 100-0=100");
        ok(rule("012+3=015") == 5 && rule("12+03=015") == 5, "(1) 앞 0 거부: 012+3=015 는 「" + EquationLights.WHY[rule("012+3=015")] + "」");
        ok(rule("1+*2+3=45") == 4 && rule("12+-3=009") == 4, "(1) 기호 연속 거부: 1+*2+3=45 는 「" + EquationLights.WHY[rule("1+*2+3=45")] + "」");
        ok(rule("2^+3=1234") == 4 && rule("123=4567^") == 3, "(1) 제곱 기호 뒤는 숫자: 2^+3=1234 와 123=4567^ 거부");
        ok(rule("1+2/0=123") == 6 && rule("6/0+12=13") == 6, "(1) 0 나누기 거부: 1+2/0=123 은 「" + EquationLights.WHY[rule("1+2/0=123")] + "」");
        ok(rule("1=1=1=1=1") == 2 && rule("123456789") == 2, "(1) 같다 기호는 정확히 하나: 1=1=1=1=1 과 123456789 거부");
        ok(rule("+12345=12") == 3 && rule("12=3+4+5+") == 3, "(1) 양 끝은 숫자: +12345=12 는 「" + EquationLights.WHY[rule("+12345=12")] + "」");
        ok(rule("12+3*4=60") == 8 && rule("123+4=128") == 8, "(1) 거짓인 식 거부: 12+3*4=60 은 「" + EquationLights.WHY[rule("12+3*4=60")] + "」");
        ok(rule("12+3_4=24") == 1 && rule("1+0^0+2=4") == 9 && rule("9^99999=1") == 7, "(1) 빈칸, 0 의 0 제곱, 너무 큰 수 거부");

        // (2) the lamps: a character lights as often as the secret has it, greens first, then yellows from the left
        String l = lamps("11*11=121", "2+2+2+2=8");
        ok(l.equals("노빨빨빨빨빨빨노빨"), "(2) 반복 문자는 개수만큼만, 노랑은 왼쪽부터: 11*11=121 에 2+2+2+2=8 을 내면 " + l + " (2 는 하나뿐)");
        l = lamps("9-8+7-6=2", "7+1+7-9=6");
        ok(l.equals("빨빨빨초초초노초노"), "(2) 초록 먼저: 9-8+7-6=2 에 7+1+7-9=6 을 내면 " + l + " (앞의 7 은 뒤의 7 이 초록이라 빨강)");
        l = lamps("2*2*2+0=8", "222*2=444");
        ok(l.equals("초빨초초초노빨빨빨"), "(2) 초록이 다 쓴 문자는 빨강: 2*2*2+0=8 에 222*2=444 를 내면 " + l + " (2 셋이 초록, 넷째는 빨강)");
        l = lamps("123+4=127", "12_______");
        ok(l.equals("초초빨빨빨빨빨빨빨"), "    빈칸은 빨강: 123+4=127 에 12_______ 를 내면 " + l);

        // (4) exact fractions and the order of the signs
        ok(rule("1/3*3+0=1") == 0 && rule("7/2+7/2=7") == 0 && rule("1/2=2/4+0") == 0, "(4) 유리수 비교: 1/3*3+0=1, 7/2+7/2=7, 1/2=2/4+0 은 참");
        ok(rule("7/2+7/2=6") == 8 && rule("1/3*3+1=1") == 8, "(4) 내림으로 셈하지 않는다: 7/2+7/2=6 은 거짓");
        ok(rule("2*3^2-9=9") == 0 && rule("2^3^2=512") == 0 && rule("3^2^3=729") == 8 && rule("12+3*4=24") == 0,
            "(4) 우선순위: 제곱, 곱하기와 나누기, 더하기와 빼기 순서. 2*3^2-9=9 와 2^3^2=512 (제곱은 오른쪽부터) 는 참");
        ok(rule("20-3-4=13") == 0 && rule("20-3-4=21") == 8 && rule("8/4/2+0=1") == 0 && rule("8/4/2+0=4") == 8,
            "(4) 같은 순위는 왼쪽부터: 20-3-4=13, 8/4/2+0=1 은 참");

        // The shape table: a shape that weighs something gives equations, one that weighs nothing gives none, and all of them pass the checker.
        int made = 0, wrong = 0, mislabeled = 0;
        for (int k = 0; k < EquationLights.SHAPE.length; k++) {
            EquationLights g = new EquationLights();
            g.rnd = new Random(k + 1);
            g.bot = new int[] {Game.NORMAL, Game.NORMAL};
            g.phase = EquationLights.P_SECRET;
            g.prep(1, true);
            g.nsl = 1;
            g.sl[0] = EquationLights.SHAPE[k];
            int hit = 0;
            for (int i = 0; i < 20000; i++) {
                if (g.attempt(1, false) == EquationLights.FALSE) continue;
                hit++;
                if (EquationLights.check(g.cand) != 0) wrong++;
            }
            made += hit;
            if (hit > 0 != EquationLights.WEIGHT.charAt(k) > '0') mislabeled++;
        }
        ok(wrong == 0 && made > 0, "    생성기가 만든 수식 " + made + "개가 모두 검증기를 통과");
        ok(mislabeled == 0 && EquationLights.SHAPE[70] != 0, "    기호 자리 꼴 71가지의 표가 실측과 같다 (꼴마다 2만 번: 수식이 나오는 꼴만 무게가 있다)");

        // The hub uses one game object for every round: a second round on it is the round a new object plays.
        EquationLights used = game(7, Game.HARD, Game.NORMAL), fresh = game(5, Game.HARD, Game.NORMAL);
        while (!used.over) PlayCheck.turn(used);
        used.start(5, new int[] {Game.HARD, Game.NORMAL});
        while (!used.over) PlayCheck.turn(used);
        while (!fresh.over) PlayCheck.turn(fresh);
        boolean same = used.turn == fresh.turn && used.greens[0] == fresh.greens[0] && used.greens[1] == fresh.greens[1];
        for (int t = 0; t < fresh.turn; t++) same &= str(used.guess[0][t]).equals(str(fresh.guess[0][t])) && str(used.guess[1][t]).equals(str(fresh.guess[1][t]));
        ok(same, "    한 판을 끝낸 객체로 다시 시작해도 새 객체와 같은 판: " + fresh.turn + "차례, 마지막 추측 " + str(used.guess[0][fresh.turn - 1]));

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 대 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        String[] keeps = {"자리", "자리와 없는 글자", "지금까지의 신호 전부"};
        for (int lvl = 2; lvl >= 0; lvl--) {
            ok(broken[lvl] == 0 && untrue[lvl] == 0 && guesses[lvl] > 500, "(3) " + Hub.LEVELS[lvl] + " 봇의 추측은 참인 식이고 " + keeps[lvl] + "와 어긋나지 않는다: 추측 "
                + guesses[lvl] + "개 가운데 어긋난 것 " + broken[lvl] + "개, 거짓인 식 " + untrue[lvl] + "개 (횟수가 다 돼 가장 가까운 식을 낸 " + ranOut[lvl] + "개는 뺐다)");
        }
        ok(ranOut[2] * 10 <= guesses[2], "    어려움 봇이 횟수가 다 돼 가장 가까운 식을 낸 추측은 열에 하나 이하: " + ranOut[2] + "/" + guesses[2]);
        ok(badSecrets == 0, "    봇이 만든 비밀 수식 " + secrets + "개가 모두 검증기를 통과");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 95승 3패 2무, 한 판에 평균 4.30차례, 열두 차례 안에 아무도 못 맞힌 판 0";
}
