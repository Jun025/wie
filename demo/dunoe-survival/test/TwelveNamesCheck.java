/*
 * 열두 이름 외우기 (G38): the rules the plan lists, checked on the game itself, what a bot that has not
 * memorised a card can know of it, and 100 seeded rounds of bots whose outcome is pinned. Run by the build;
 * a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class TwelveNamesCheck {
    static int bad;
    static final int P = TwelveNames.P, N = TwelveNames.N;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}: a bot's level, or -1 for the person's seat played by the check. On until the names are to be given. */
    static TwelveNames game(long seed, int me, int others) {
        TwelveNames g = new TwelveNames();
        g.start(seed, new int[] {me, others, others, others});
        while (g.busy || g.phase < TwelveNames.P_ANSWER) PlayCheck.turn(g);
        return g;
    }

    /** The same, with the three bots kept from answering: the person's run alone. */
    static TwelveNames alone(long seed) {
        return quiet(game(seed, -1, Game.NORMAL), 1);
    }

    /** Seats {@code from} and up never answer. */
    static TwelveNames quiet(TwelveNames g, int from) {
        for (int s = from; s < P; s++) g.nextAt[s] = 1000000;
        return g;
    }

    static int slotOf(TwelveNames g, int card) {
        for (int j = 0; j < N; j++) if (g.slot[j] == card) return j;
        return -1;
    }

    /** The person's keys to choice j: across to its column, down to it, 5. */
    static void pick(TwelveNames g, int j) {
        if (g.cur / 6 != j / 6) PlayCheck.key(g, '6', Game.RIGHT);
        while (g.cur != j) PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '5', Game.FIRE);
    }

    static boolean perm(int[] a) {
        int seen = 0;
        for (int i = 0; i < a.length; i++) seen |= 1 << a[i];
        return a.length == N && seen == (1 << N) - 1;
    }

    static String painted(TwelveNames g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String series(int me, int others) {
        int first = 0, right = 0, all = 0, ticks = 0, most = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TwelveNames g = game(seed, me, others);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1) first++;
            right += g.right[0];
            if (g.right[0] == N) all++;
            ticks += g.endAt[0];
            for (int s = 0; s < P; s++) most = Math.max(most, g.endAt[s]);
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 셋 100판: 1등 " + first + "번, 맞힌 수 평균 " + right / 100 + "." + right % 100 / 10 + right % 10 + "개, 열두 장을 다 맞힌 판 " + all
            + ", 답하는 데 평균 " + ticks / 100 / 10 + "초 (가장 오래 답한 자리 " + most / 10 + "초)";
    }

    public static void main(String[] args) {
        boolean distinct = TwelveNames.WORDS.length == 60;
        for (int i = 0; i < TwelveNames.WORDS.length; i++) for (int j = 0; j < i; j++) distinct &= !TwelveNames.WORDS[i].equals(TwelveNames.WORDS[j]);
        ok(distinct, "    낱말은 60개이고 서로 다르다");

        // ---- (1) the shuffles are permutations ----
        boolean perms = true, words = true;
        int moved = 0, apart = 0;
        for (int seed = 1; seed <= 300; seed++) {
            TwelveNames g = game(seed, seed % 3, seed % 3);
            perms &= perm(g.order) && perm(g.slot);
            for (int c = 0; c < N; c++) {
                words &= g.word[c] >= 0 && g.word[c] < 60;
                for (int d = 0; d < c; d++) words &= g.word[c] != g.word[d];
            }
            boolean inOrder = true, sameAsCards = true;
            for (int i = 0; i < N; i++) {
                inOrder &= g.order[i] == i;
                sameAsCards &= g.slot[i] == g.order[i];
            }
            if (!inOrder) moved++;
            if (!sameAsCards) apart++;
        }
        ok(perms && words && moved == 300 && apart == 300, "(1) 섞기가 순열이다: 300판 모두 깔린 순서와 보기 순서에 열두 장이 빠짐도 겹침도 없이 한 번씩 있고, 이름 열둘이 서로 다르다 (번호 순 그대로인 판 " + (300 - moved)
            + ", 보기 순서가 깔린 순서와 같은 판 " + (300 - apart) + ")");

        // ---- (2) the first wrong name ends the run ----
        TwelveNames g = alone(4);
        for (int i = 0; i < 3; i++) pick(g, slotOf(g, g.card(0)));
        boolean three = g.right[0] == 3 && !g.ended[0] && g.time == TwelveNames.ANSWER_T;
        int used = slotOf(g, g.order[0]);
        g.answer(0, used);
        boolean again = g.right[0] == 3 && !g.ended[0];
        for (int i = 0; i < 31; i++) PlayCheck.turn(g);
        int wrong = slotOf(g, g.order[5]);
        pick(g, wrong);
        boolean stopped = g.ended[0] && g.right[0] == 3 && g.endAt[0] == 31 && g.last[0] == wrong;
        PlayCheck.key(g, '5', Game.FIRE);
        g.answer(0, slotOf(g, g.card(0)));
        ok(three && again && stopped && g.right[0] == 3 && g.note(0).equals("3개 3초"), "(2) 맞히면 다음 카드로 가고, 첫 오답에서 끝난다: 셋을 맞히고 넷째에서 틀리면 3개이고 그 뒤의 키는 듣지 않는다. 맞힌 이름은 다시 고를 수 없다");
        String shown = painted(g);
        String truth = TwelveNames.WORDS[g.word[g.card(0)]];
        ok(shown.indexOf((g.card(0) + 1) + "번은 " + truth) >= 0, "    끝난 자리의 카드 이름이 바로 나온다: 「" + (g.card(0) + 1) + "번은 " + truth + "…」");

        // ---- out of time ----
        g = alone(5);
        pick(g, slotOf(g, g.card(0)));
        int t = 0;
        while (!g.ended[0]) {
            PlayCheck.turn(g);
            t++;
        }
        ok(t == TwelveNames.ANSWER_T && g.right[0] == 1 && g.last[0] == -1, "    카드 한 장에 15초(" + t + "틱)이고, 넘기면 거기서 끝난다");

        // ---- (3) all twelve ----
        g = alone(6);
        for (int i = 0; i < 7; i++) PlayCheck.turn(g);
        for (int i = 0; i < N; i++) pick(g, slotOf(g, g.card(0)));
        boolean done = g.ended[0] && g.right[0] == N && g.endAt[0] == 7 && g.note(0).equals("12개 성공 0초") && painted(g).indexOf("열두 장을 다 맞혔어요") >= 0;
        for (int s = 1; s < P; s++) g.nextAt[s] = g.elapsed + 1;
        while (!g.over) PlayCheck.turn(g);
        ok(done && g.place(0) == 1 && g.score() == 12 && g.scoreText(12).equals("12개"), "(3) 열두 장을 전부 맞히면 성공 표시가 뜬다: " + g.note(0) + ", 1등");

        // ---- (4) how long the cards are shown ----
        String shows = "";
        for (int level = 0; level < 3; level++) {
            TwelveNames s = new TwelveNames();
            s.start(7, level);
            while (s.busy || s.phase < TwelveNames.P_SHOW) PlayCheck.turn(s);
            int n = 0;
            for (; s.phase == TwelveNames.P_SHOW; n++) PlayCheck.turn(s);
            shows += " " + n;
        }
        ok(shows.equals(" 600 450 300"), "(4) 보여 주는 틱 수가 난이도별이다 (쉬움 보통 어려움):" + shows);

        // ---- ranking ----
        g = game(8, Game.NORMAL, Game.NORMAL);
        while (!g.over) PlayCheck.turn(g);
        g.right[0] = 5;
        g.right[1] = 7;
        g.right[2] = 5;
        g.right[3] = 2;
        g.endAt[0] = 90;
        g.endAt[2] = 80;
        ok(g.place(1) == 1 && g.place(2) == 2 && g.place(0) == 3 && g.place(3) == 4, "    순위: 맞힌 수가 많은 쪽이 앞서고, 같으면 걸린 틱이 적은 쪽이다");

        // ---- what a bot can know of a card it has not by heart ----
        int tried = 0, same = 0, split = 0, hit = 0;
        for (int seed = 1; seed <= 300; seed++) {
            TwelveNames x = quiet(game(seed, -1, Game.NORMAL), 2), y = quiet(game(seed, -1, Game.NORMAL), 2); // the bot at seat 1 answers as dealt
            int i = 0, a, b = -1;
            while (i < N && x.known[1][x.order[i]]) i++;
            if (i == N) continue;
            a = x.order[i];
            for (int k = i + 1; k < N; k++) if (!x.known[1][x.order[k]]) b = x.order[k];
            if (b < 0 || (i + 1) * TwelveNames.BOT_T[Game.NORMAL][1] >= TwelveNames.ANSWER_T) continue; // the person's own run must still be going when the bot gets there
            // the names of cards a and b change places, and so do their choices: the list of names reads as before
            int ja = slotOf(y, a), jb = slotOf(y, b), w = y.word[a];
            y.word[a] = y.word[b];
            y.word[b] = w;
            y.slot[ja] = b;
            y.slot[jb] = a;
            boolean look = true;
            while (x.right[1] == y.right[1] && x.right[1] <= i && !x.ended[1] && !y.ended[1]) {
                look &= painted(x).equals(painted(y));
                PlayCheck.turn(x);
                PlayCheck.turn(y);
            }
            tried++;
            if (look && x.last[1] == y.last[1] && x.last[1] >= 0) same++;
            if (x.right[1] != y.right[1]) split++;
            if (x.right[1] > i || y.right[1] > i) hit++;
        }
        ok(tried > 50 && same == tried && split > 0 && split == hit, "    정보 구조: 봇이 못 외운 카드의 이름을 다른 못 외운 카드와 바꿔도(" + tried + "판) 봇이 고르는 보기가 같고 그때까지 화면도 글자와 칠까지 같다. 어쩌다 맞은 "
            + hit + "판은 바꾼 쪽에서는 틀렸다 (봇은 이름을 읽지 않고 뽑는다)");
        g = alone(9);
        for (int c = 0; c < N; c++) g.known[2][c] = true;
        g.nextAt[2] = 1;
        while (!g.ended[2]) PlayCheck.turn(g);
        ok(g.right[2] == N, "    외운 카드는 맞힌다: 열두 장을 다 외운 봇은 12개다");

        String line = series(Game.NORMAL, Game.NORMAL);
        ok(line.equals(series(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.HARD, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "보통 하나와 보통 셋 100판: 1등 24번, 맞힌 수 평균 4.23개, 열두 장을 다 맞힌 판 12, 답하는 데 평균 16초 (가장 오래 답한 자리 43초)";
}
