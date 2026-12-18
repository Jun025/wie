/*
 * 모르는 기호 (G37): the rules the plan lists, checked on the game itself, what a bot can and cannot know, how fast
 * the bots press, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Arrays;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

public class UnknownSymbolCheck {
    static int bad;
    static final int R = UnknownSymbol.RULES, N = UnknownSymbol.MAXN;
    /** Per shape, with its number at 2: a in front, b behind, and the value worked out by hand. */
    static final int[][] BY_HAND = {
        {7, 3, 23}, {7, 3, 35}, {7, 3, 27}, {7, 3, 7}, {7, 3, 15}, {7, 3, 17}, {7, 3, 16}, {7, 3, 18}, {7, 3, 2}, {7, 3, 12},
        {7, 3, 18}, {7, 3, 30}, {7, 3, 55}, {7, 3, 23}, {7, 3, 60}, {7, 3, 144}, {7, 3, 24}, {7, 3, 43}, {7, 3, 23}, {14, 9, 16},
        {7, 12, 714}, {7, 12, 125}, {7, 3, 72}, {7, 3, 12}, {7, 3, 6}, {7, 3, 45}, {7, 3, 63}, {7, 3, 55}, {7, 3, 1}, {7, 3, 41},
        {7, 3, 102}, {7, 3, 32}, {7, 3, 27}, {7, 3, 76}, {7, 3, 44}, {7, 3, 42}, {14, 9, 47}, {7, 3, 5}, {7, 3, 29}, {7, 3, 18},
    };

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code rival}: a bot's level, or -1 for a seat the check plays by hand. */
    static UnknownSymbol game(long seed, int me, int rival) {
        UnknownSymbol g = new UnknownSymbol();
        g.start(seed, new int[] {me, rival});
        return g;
    }

    /** A number the seat whose turn it is may give. */
    static int any(UnknownSymbol g, int from) {
        int n = from;
        while (!g.allowed(g.giver, n)) n = n % N + 1;
        return n;
    }

    /** On until hint number {@code hint} is up and the race is on, the seats played by hand giving 3, 4, 5 ... as they come. */
    static void toRace(UnknownSymbol g, int hint) {
        while (!g.over && !(g.phase == UnknownSymbol.P_RACE && g.hints == hint)) {
            if (!g.busy && g.phase == UnknownSymbol.P_GIVE && g.bot[g.giver] < 0) g.give(g.giver, any(g, 3 + g.hints));
            else PlayCheck.turn(g);
        }
    }

    static String painted(UnknownSymbol g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** Bot against bot, 100 seeds; fills {@code press} (if given) with the tick of every first press. */
    static String series(int me, int rival, int[] press) {
        int win = 0, draw = 0, pts = 0, problems = 0, hints = 0, nobody = 0, wrong = 0, presses = 0, more = 0;
        for (int seed = 1; seed <= 100; seed++) {
            UnknownSymbol g = game(seed, me, rival);
            while (!g.over) {
                int before = g.phase;
                PlayCheck.turn(g);
                if (before == UnknownSymbol.P_RACE && g.phase == UnknownSymbol.P_TYPE && press != null) press[presses++] = g.elapsed;
                if (before != UnknownSymbol.P_REST && g.phase == UnknownSymbol.P_REST) {
                    problems++;
                    hints += g.hints;
                    wrong += g.nwrong;
                    if (g.solver < 0) nobody++;
                }
            }
            if (g.place(0) == 1 && g.place(1) == 2) win++;
            if (g.place(0) == 1 && g.place(1) == 1) draw++;
            if (g.prob > UnknownSymbol.PROBLEMS) more++;
            pts += g.pts[0];
        }
        if (press != null) press[press.length - 1] = presses;
        return Hub.LEVELS[me] + " 대 " + Hub.LEVELS[rival] + " 100판: " + win + "승 " + draw + "무 " + (100 - win - draw) + "패, 점수 평균 " + (pts < 0 ? "-" : "") + Math.abs(pts) / 100 + "."
            + Math.abs(pts) % 100 / 10 + Math.abs(pts) % 10 + "점, 문제 " + problems + "개에 힌트 평균 " + hints * 10 / problems / 10 + "." + hints * 10 / problems % 10 + "개, 틀린 답 " + wrong
            + "번, 아무도 못 맞힌 문제 " + nobody + ", 한 문제 더 간 판 " + more;
    }

    static String median(int level) {
        int[] press = new int[4000];
        series(level, level, press);
        int n = press[press.length - 1];
        int[] p = Arrays.copyOf(press, n);
        Arrays.sort(p);
        return Hub.LEVELS[level] + " " + UnknownSymbol.PRESS[level][0] + "~" + (UnknownSymbol.PRESS[level][1] - 1) + "틱에서 뽑고 누른 " + n + "번의 중앙값 " + p[n / 2] + "틱";
    }

    public static void main(String[] args) {
        // ---- (1) the rules, one worked by hand for each shape ----
        String off = "";
        for (int t = 0; t < UnknownSymbol.SHAPES; t++) if (UnknownSymbol.apply(t * 3 + 1, BY_HAND[t][0], BY_HAND[t][1]) != BY_HAND[t][2]) off += " " + t;
        ok(BY_HAND.length == UnknownSymbol.SHAPES && off.length() == 0, "(1) 규칙 평가기: 틀 " + UnknownSymbol.SHAPES + "가지마다 손으로 계산한 예 하나와 같다 (7 과 3 에 「곱하고 2 만큼 더해요」는 23, 14 와 9 의 자릿수 합에 2 는 16)"
            + (off.length() == 0 ? "" : " — 다른 틀:" + off));
        boolean apart = true, inSpan = true;
        int[][] table = new int[R][N * N];
        for (int r = 0; r < R; r++) {
            for (int i = 0; i < N * N; i++) {
                table[r][i] = UnknownSymbol.apply(r, i / N + 1, i % N + 1);
                inSpan &= table[r][i] >= UnknownSymbol.LOW && table[r][i] < UnknownSymbol.LOW + UnknownSymbol.SPAN;
            }
            for (int q = 0; q < r; q++) apart &= !Arrays.equals(table[q], table[r]);
        }
        int widest = 0;
        Font f = Font.getDefaultFont();
        for (int r = 0; r < R; r++) widest = Math.max(widest, f.stringWidth(UnknownSymbol.words(r)));
        ok(apart && inSpan && widest <= 228, "(1) 규칙 " + R + "가지는 서로 다른 규칙이고(1 ~ 20 의 두 수 400쌍 가운데 어디선가 값이 다르다) 값은 모두 " + UnknownSymbol.LOW + " 이상 "
            + (UnknownSymbol.LOW + UnknownSymbol.SPAN) + " 미만이다. 규칙을 말로 적은 줄은 가장 넓은 것이 " + widest + "px 다");
        ok(UnknownSymbol.words(4).equals("두 수의 곱에 앞 수의 2배를 더해요") && UnknownSymbol.words(3).equals("두 수의 곱에 앞 수를 더해요") && UnknownSymbol.words(18).equals("앞 수에 뒤 수의 2배를 더해요"),
            "    규칙을 말로: 「" + UnknownSymbol.words(4) + "」, 1배는 「" + UnknownSymbol.words(3) + "」");

        // ---- (2) the problem's own two numbers ----
        UnknownSymbol g = game(5, -1, -1);
        toRace(g, 1);
        while (g.phase != UnknownSymbol.P_GIVE) PlayCheck.turn(g); // nobody presses: numbers again
        int lead = g.lead;
        boolean range = !g.give(lead, 0) && !g.give(lead, 21);
        boolean front = g.give(lead, g.pa), refused = !g.give(1 - lead, g.pb) && g.phase == UnknownSymbol.P_GIVE && g.hints == 1;
        int other = g.pb % N + 1;
        boolean taken = g.give(1 - lead, other);
        while (g.busy) PlayCheck.turn(g);
        ok(range && front && refused && taken && g.hints == 2 && g.ha[1] == g.pa && g.hb[1] == other && g.hv[1] == UnknownSymbol.apply(g.rule, g.pa, other),
            "(2) 문제의 두 수(" + g.pa + ", " + g.pb + ")를 앞뒤 그대로 함께 내면 거부된다. 뒤 수를 " + other + " 로 바꾸면 받아들여지고 힌트가 그 규칙의 값 " + g.hv[1] + " 이다 (0 과 21 도 거부)");

        // ---- (3) a wrong answer: −1, and the other's chance ----
        int right = UnknownSymbol.apply(g.rule, g.pa, g.pb);
        g.press(0);
        g.answer(1, right); // not the one who pressed
        boolean onlyPresser = g.phase == UnknownSymbol.P_TYPE && g.pts[1] == 0;
        g.answer(0, right + 1);
        boolean minus = g.pts[0] == -1 && g.phase == UnknownSymbol.P_SHOW;
        while (g.phase == UnknownSymbol.P_SHOW || g.busy) PlayCheck.turn(g);
        boolean moved = g.phase == UnknownSymbol.P_TYPE && g.turn == 1 && g.chance;
        g.answer(1, right);
        ok(onlyPresser && minus && moved && g.pts[1] == 1 && g.nwrong == 1 && g.wrong[0] == right + 1, "(3) 먼저 누른 쪽만 답한다. 오답이면 1점을 잃고(" + g.pts[0] + "점) 상대에게 기회가 가며, 상대가 맞히면 1점이다");
        while (g.phase == UnknownSymbol.P_SHOW) PlayCheck.turn(g);
        boolean solved = g.phase == UnknownSymbol.P_REST && g.solver == 1;
        g = game(6, -1, -1);
        toRace(g, 1);
        g.press(1);
        g.answer(1, -5);
        while (g.phase == UnknownSymbol.P_SHOW || g.busy) PlayCheck.turn(g);
        g.skip(0);
        while (g.phase == UnknownSymbol.P_SHOW || g.busy) PlayCheck.turn(g);
        ok(solved && g.pts[0] == 0 && g.pts[1] == -1 && g.phase == UnknownSymbol.P_GIVE && g.hints == 1, "(3) 맞히면 그 문제가 끝난다. 기회를 받은 쪽이 넘기면 점수는 그대로이고 수를 다시 낸다");
        g = game(7, -1, -1);
        toRace(g, 1);
        g.press(0);
        int waited = 0;
        while (g.phase == UnknownSymbol.P_TYPE && !g.chance) {
            PlayCheck.turn(g);
            waited++;
        }
        boolean late = waited == UnknownSymbol.TYPE_T && g.pts[0] == -1;
        while (g.phase == UnknownSymbol.P_SHOW || g.busy) PlayCheck.turn(g);
        waited = 0;
        while (g.phase == UnknownSymbol.P_TYPE) {
            PlayCheck.turn(g);
            waited++;
        }
        ok(late && waited == UnknownSymbol.TYPE_T && g.pts[1] == 0, "    시간 초과: 누르고 " + UnknownSymbol.TYPE_T + "틱 안에 답을 안 쓰면 1점을 잃고, 기회를 받은 쪽은 " + UnknownSymbol.TYPE_T + "틱 뒤 그냥 넘어간다");
        g = game(8, -1, Game.NORMAL);
        while (g.phase != UnknownSymbol.P_GIVE || g.giver != 0) PlayCheck.turn(g);
        waited = 0;
        while (g.phase == UnknownSymbol.P_GIVE && g.giver == 0 && !g.busy) {
            PlayCheck.turn(g);
            waited++;
        }
        ok(waited == UnknownSymbol.GIVE_T && (g.hints == 1 || g.given[0] >= 1), "    시간 초과: 수를 " + UnknownSymbol.GIVE_T + "틱 안에 안 내면 낼 수 있는 수 하나가 대신 나간다");

        // ---- (4) eight hints, then the next problem ----
        g = game(9, -1, -1);
        while (g.phase != UnknownSymbol.P_REST) {
            if (g.phase == UnknownSymbol.P_GIVE && !g.busy) g.give(g.giver, any(g, 1 + g.hints));
            else PlayCheck.turn(g);
        }
        boolean eight = g.hints == UnknownSymbol.HINTS && g.solver < 0 && g.pts[0] == 0 && g.pts[1] == 0 && g.prob == 0;
        while (g.phase == UnknownSymbol.P_REST || g.busy) PlayCheck.turn(g);
        ok(eight && g.prob == 1 && g.hints == 0 && g.phase == UnknownSymbol.P_GIVE, "(4) 힌트 " + UnknownSymbol.HINTS + "개까지 아무도 안 누르면 점수 없이 문제가 끝나고 다음 문제가 힌트 0개로 시작한다");

        // ---- (5) every problem made has a natural answer of six digits at the most ----
        int made = 0, low = Integer.MAX_VALUE, high = 0;
        boolean[] drawn = new boolean[R];
        for (int seed = 1; seed <= 200; seed++) {
            g = game(seed, Game.HARD, Game.HARD);
            int seen = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.prob == seen || g.phase == UnknownSymbol.P_MAKE) continue;
                seen = g.prob;
                made++;
                drawn[g.rule] = true;
                int a = UnknownSymbol.apply(g.rule, g.pa, g.pb);
                low = Math.min(low, a);
                high = Math.max(high, a);
            }
        }
        int rules = 0;
        for (int r = 0; r < R; r++) if (drawn[r]) rules++;
        ok(low >= 1 && high <= 999999 && rules > R * 9 / 10, "(5) 만든 문제 " + made + "개의 답은 모두 자연수이고 여섯 자리 이하다 (가장 작은 답 " + low + ", 가장 큰 답 " + high + ", 나온 규칙 " + rules + "/" + R + "가지)");

        // ---- what a bot knows: the hints, never the rule ----
        int swapped = 0, twins = 0, same = 0, pressed = 0, picked = 0;
        for (int seed = 1; seed <= 400; seed++) {
            int level = seed % 3, hint = 1 + seed % 4;
            UnknownSymbol x = game(seed, -1, level), y = game(seed, -1, level);
            toRace(x, hint);
            toRace(y, hint);
            int twin = -1; // another rule that says the same as the hidden one on every hint so far
            for (int r = 0; r < R && twin < 0; r++) {
                boolean agrees = r != x.rule;
                for (int h = 0; h < x.hints && agrees; h++) agrees = UnknownSymbol.apply(r, x.ha[h], x.hb[h]) == x.hv[h];
                if (agrees) twin = r;
            }
            if (x.over) continue;
            swapped++;
            if (twin >= 0) twins++;
            y.rule = twin >= 0 ? twin : (x.rule + 7) % R; // no such rule: any other
            boolean eq = true;
            while (eq && x.phase != UnknownSymbol.P_SHOW && x.hints == hint) { // to the bot's answer, or to the numbers for the next hint
                eq = x.phase == y.phase && painted(x).equals(painted(y));
                if (!x.busy && x.phase == UnknownSymbol.P_GIVE && x.giver == 0) {
                    x.give(0, any(x, 5));
                    y.give(0, any(y, 5));
                } else {
                    PlayCheck.turn(x);
                    PlayCheck.turn(y);
                }
            }
            if (x.phase == UnknownSymbol.P_SHOW) {
                pressed++;
                eq &= y.phase == UnknownSymbol.P_SHOW && x.said == y.said && x.saidBy == y.saidBy && x.elapsed == y.elapsed;
            } else {
                picked++;
                eq &= y.hints == x.hints && x.ha[hint] == y.ha[hint] && x.hb[hint] == y.hb[hint];
            }
            if (eq) same++;
            else System.out.println("     다른 판: seed " + seed + " x " + x.phase + " y " + y.phase + " hints " + x.hints + "/" + y.hints);
        }
        ok(swapped > 300 && twins > 30 && same == swapped && pressed > 30 && picked > 30, "    봇은 규칙을 모른다: 힌트가 뜬 뒤 숨은 규칙을 다른 규칙으로 바꿔치기한 " + swapped + "판(그 가운데 " + twins
            + "판은 지금까지의 힌트와 모두 맞는 규칙으로)에서 봇이 누르는 틱과 쓰는 답(" + pressed + "판), 다음에 내는 수(" + picked + "판)가 같고 그동안의 화면도 글자와 칠까지 같다 — 봇의 판단 입력과 그리기 상태에 숨은 규칙이 없다");

        // And nothing but the hints, from the first moment of a problem: a rule a bot no longer holds is one that a hint
        // shown, or a wrong answer heard, speaks against. (The swap above is made once a hint is up, so it would not see
        // a bot that had the rule from the start.)
        int looked = 0, fitting = 0, fewest = R, fresh = 0;
        boolean kept = true;
        for (int seed = 1; seed <= 90; seed++) {
            UnknownSymbol b = game(seed, -1, seed % 3); // the check gives the person's numbers and never presses: the bot's jobs stop for it, a problem's first moment included
            int last = -1;
            while (!b.over) {
                int now = b.prob * 10000 + b.hints * 100 + b.nwrong;
                if (!b.busy && now != last && b.phase != UnknownSymbol.P_MAKE) {
                    last = now;
                    int left = 0;
                    for (int r = 0; r < R; r++) {
                        boolean fits = true;
                        for (int h = 0; h < b.hints && fits; h++) fits = UnknownSymbol.apply(r, b.ha[h], b.hb[h]) == b.hv[h];
                        for (int w = 0; w < b.nwrong && fits; w++) fits = b.ans[r] != b.wrong[w];
                        if (fits) {
                            fitting++;
                            kept &= b.alive[1][r];
                        }
                        if (b.alive[1][r]) left++;
                    }
                    if (b.hints == 0 && left == R) fresh++;
                    fewest = Math.min(fewest, left);
                    looked++;
                }
                if (!b.busy && b.phase == UnknownSymbol.P_GIVE && b.giver == 0) b.give(0, any(b, 5));
                else PlayCheck.turn(b);
            }
        }
        ok(kept && looked > 500 && fresh > 100 && fewest >= 1, "    봇이 지운 규칙은 뜬 힌트나 들은 오답과 어긋난 규칙뿐이다: 90판의 " + looked + "번(문제가 막 나온 " + fresh
            + "번은 " + R + "가지를 다 들고 있다)에서 힌트와 오답에 모두 맞는 규칙 " + fitting + "개가 하나도 지워지지 않았다 — 문제가 나온 순간에도 봇은 규칙을 모른다");

        // ---- the bots ----
        int widest2 = 0;
        g = game(1, 0, 0);
        for (String[] page : g.help()) for (String line : page) widest2 = Math.max(widest2, f.stringWidth(line));
        ok(widest2 <= 228 && UnknownSymbol.apply(UnknownSymbol.EXAMPLE, 4, 3) == 11 && UnknownSymbol.apply(UnknownSymbol.EXAMPLE, 6, 2) == 14, "    도움말 줄은 가장 넓은 것이 " + widest2 + "px 이고, 그림의 기호는 「앞 수의 2배에 뒤 수를 더해요」다 (4 와 3 은 11)");
        String line = series(Game.HARD, Game.EASY, null);
        ok(line.equals(series(Game.HARD, Game.EASY, null)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY, null));
        System.out.println("     " + series(Game.HARD, Game.NORMAL, null));
        System.out.println("     " + series(Game.EASY, Game.EASY, null));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL, null));
        System.out.println("     " + series(Game.HARD, Game.HARD, null));
        System.out.println("     먼저 누르기 (힌트가 뜬 뒤 봇이 누르는 틱, 같은 수준끼리 100판): " + median(Game.EASY) + ", " + median(Game.NORMAL) + ", " + median(Game.HARD));
        UnknownSymbol.GATE[Game.NORMAL] = 2; // the plan's 1 2 3: a bot presses with that many answers left
        UnknownSymbol.GATE[Game.HARD] = 3;
        System.out.println("     세부기획의 문턱 1 2 3 으로 재면: " + series(Game.HARD, Game.EASY, null));
        System.out.println("     세부기획의 문턱 1 2 3 으로 재면: " + series(Game.NORMAL, Game.EASY, null));
        UnknownSymbol.GATE[Game.NORMAL] = UnknownSymbol.GATE[Game.HARD] = 1;
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 94승 0무 6패, 점수 평균 3.88점, 문제 500개에 힌트 평균 2.5개, 틀린 답 0번, 아무도 못 맞힌 문제 13, 한 문제 더 간 판 0";
}
