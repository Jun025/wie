/*
 * 네 색 네 수 (G39): the rules the plan lists, checked on the game itself, what the rival and the screen can and
 * cannot know, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

public class FourColorsCheck {
    static int bad;
    static final int RED = 0, BLUE = 6, YELLOW = 12, GREEN = 18, ZERO = FourColors.ZERO;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A card: its colour's first card and its number. */
    static int c(int colour, int n) {
        return colour + n - 1;
    }

    /** {@code me}, {@code rival}: a bot's level, or -1 for a seat the check plays by hand. */
    static FourColors game(long seed, int me, int rival) {
        FourColors g = new FourColors();
        g.start(seed, new int[] {me, rival});
        return g;
    }

    /** One step: a seat played by hand keeps its hand, opens its first unopened card, and lets its turn go when it may (else the first swap it may make). */
    static void step(FourColors g) {
        if (g.busy || g.over) {
            PlayCheck.turn(g);
        } else if (g.phase == FourColors.P_REDEAL && g.bot[g.turn] < 0) {
            g.keep(g.turn);
        } else if (g.phase == FourColors.P_OPEN && (g.bot[0] < 0 && g.pick[0] < 0 || g.bot[1] < 0 && g.pick[1] < 0)) {
            for (int d = 0; d < 2; d++) if (g.phase == FourColors.P_OPEN && g.bot[d] < 0 && g.pick[d] < 0) g.choose(d, g.hidden(d));
        } else if (g.phase == FourColors.P_SWAP && g.hold == 0 && g.bot[g.turn] < 0) {
            if (!g.pass(g.turn)) g.swap(g.turn, g.hidden(g.turn), g.unused(g.turn, 0, 1));
        } else {
            PlayCheck.turn(g);
        }
    }

    /** On until seat d (played by hand) is to swap or let go. */
    static void toTurn(FourColors g, int d) {
        while (!g.over && !(g.phase == FourColors.P_SWAP && g.turn == d && g.hold == 0 && !g.busy)) step(g);
    }

    /** On until the rival (a bot at seat 1) is about to decide its {@code nth} swap turn. */
    static boolean toRival(FourColors g, int nth) {
        for (int seen = 0; !g.over; step(g)) if (g.busy && g.job == FourColors.J_SWAP && g.jobAt == 0 && g.turn == 1 && ++seen == nth) return true;
        return false;
    }

    static String painted(FourColors g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String series(int me, int rival) {
        int win = 0, draw = 0, done0 = 0, done1 = 0, sum0 = 0, sum1 = 0, zero = 0, ticks = 0;
        boolean six = true;
        for (int seed = 1; seed <= 100; seed++) {
            FourColors g = game(seed, me, rival);
            while (!g.over) {
                PlayCheck.turn(g);
                ticks++;
            }
            if (g.place(0) == 1 && g.place(1) == 2) win++;
            if (g.place(0) == 1 && g.place(1) == 1) draw++;
            if (FourColors.complete(g.hand[0])) done0++;
            if (FourColors.complete(g.hand[1])) done1++;
            sum0 += FourColors.sum(g.hand[0]);
            sum1 += FourColors.sum(g.hand[1]);
            for (int i = 0; i < 4; i++) if (g.hand[0][i] >= ZERO) zero++;
            six &= g.owed(0) == 0 && g.owed(1) == 0 && g.opened == 4;
        }
        return Hub.LEVELS[me] + " 대 " + Hub.LEVELS[rival] + " 100판: " + win + "승 " + draw + "무 " + (100 - win - draw) + "패, 완성 " + done0 + " 대 " + done1 + ", 합 평균 " + sum0 / 100 + "." + sum0 % 100 / 10
            + sum0 % 10 + " 대 " + sum1 / 100 + "." + sum1 % 100 / 10 + sum1 % 10 + ", 내 손에 남은 0 카드 " + zero + "장, 한 판 평균 " + ticks / 100 + "틱" + (six ? "" : " — 여섯 번을 못 채운 판이 있다");
    }

    public static void main(String[] args) {
        // ---- (1) what one of the six gives: four steps ----
        int[] none = new int[4], red3 = {c(RED, 3), 0, 0, 0}, yellow6 = {c(YELLOW, 6), 0, 0, 0};
        boolean zero = FourColors.gives(new int[] {c(RED, 6), ZERO, c(BLUE, 6)}, none, 0) == 1 && FourColors.gives(new int[] {c(GREEN, 5), c(BLUE, 6), ZERO + 1}, red3, 1) == 2;
        boolean fits = FourColors.gives(new int[] {c(RED, 6), c(BLUE, 3), c(YELLOW, 2)}, red3, 1) == 2 && FourColors.gives(new int[] {c(BLUE, 2), c(GREEN, 5), c(RED, 6)}, red3, 1) == 1;
        boolean high = FourColors.gives(new int[] {c(RED, 5), c(RED, 6), c(BLUE, 3)}, red3, 1) == 1;
        boolean order = FourColors.gives(new int[] {c(BLUE, 6), c(GREEN, 6), c(RED, 6)}, none, 0) == 2 && FourColors.gives(new int[] {c(GREEN, 6), c(BLUE, 6), c(YELLOW, 1)}, yellow6, 1) == 1
            && FourColors.gives(new int[] {c(GREEN, 4), c(YELLOW, 4), c(BLUE, 1)}, red3, 1) == 1;
        ok(zero && fits && high && order, "(1) 주는 카드 네 단: 0 카드가 있으면 0 카드 → 받는 쪽 공개 카드(빨강 3)와 색도 수도 안 겹치는 가장 큰 카드(빨강 6, 파랑 3, 노랑 2 에서 노랑 2) → 그런 카드가 없으면 가장 큰 수(빨강 6) → 수가 같으면 빨강 파랑 노랑 초록 순");

        // ---- (2) a complete hand, 0 cards included ----
        boolean four = FourColors.complete(new int[] {c(RED, 6), c(BLUE, 5), c(YELLOW, 4), c(GREEN, 3)});
        boolean sameNumber = !FourColors.complete(new int[] {c(RED, 6), c(BLUE, 6), c(YELLOW, 4), c(GREEN, 3)}), sameColour = !FourColors.complete(new int[] {c(RED, 6), c(RED, 5), c(YELLOW, 4), c(GREEN, 3)});
        boolean oneZero = FourColors.complete(new int[] {ZERO, c(RED, 6), c(BLUE, 5), c(YELLOW, 4)}), twoZeros = !FourColors.complete(new int[] {ZERO, ZERO + 1, c(RED, 6), c(BLUE, 5)});
        ok(four && sameNumber && sameColour && oneZero && twoZeros, "(2) 완성 판정: 네 색 네 수면 완성, 수가 겹치거나 색이 겹치면 아니다. 0 카드 한 장은 다른 색 다른 수로 쳐서 완성이고, 0 카드 두 장은 수가 겹쳐 아니다");

        // ---- (3) six swaps owed, and an opened card stays ----
        FourColors g = game(3, -1, -1);
        toTurn(g, g.lead);
        int d = g.lead, shown = -1;
        for (int i = 0; i < 4; i++) if (g.open[d][i]) shown = i;
        int before = g.hand[d][shown], h = g.hidden(d), mine = g.hand[d][h];
        boolean openRefused = g.opened == 1 && !g.swap(d, shown, 0) && g.hand[d][shown] == before;
        boolean notHis = !g.swap(1 - d, g.hidden(1 - d), 0);
        int[] oc = {before};
        int slot = FourColors.gives(g.held[0], oc, 1), theirs = g.held[0][slot];
        boolean swapped = g.swap(d, h, 0) && g.hand[d][h] == theirs && g.held[0][slot] == mine && g.used[d][0] && g.knows[0][0][slot] && g.knows[1][0][slot];
        toTurn(g, d);
        boolean once = !g.swap(d, g.hidden(d), 0) && g.owed(d) == 5;
        ok(openRefused && notHis && swapped && once, "(3) 공개한 카드는 못 바꾸고 제 차례가 아니면 못 바꾼다. 숨긴 카드를 주면 그 친구가 규칙대로 고른 카드가 오고 준 카드는 둘 다 안다. 같은 친구와 두 번은 거부된다");
        while (!g.over && g.opened < 3) step(g);
        toTurn(g, d);
        boolean held = g.opened == 3 && g.owed(d) == 5 && !g.pass(d) && g.phase == FourColors.P_SWAP && g.turn == d;
        int waited = 0, was = g.owed(d);
        while (g.owed(d) == was) {
            PlayCheck.turn(g);
            waited++;
        }
        boolean clock = waited == FourColors.SWAP_T && g.owed(d) == 4;
        while (!g.over) step(g);
        ok(held && clock && g.owed(0) == 0 && g.owed(1) == 0 && g.opened == 4, "(3) 여섯 번 의무: 세 장을 공개한 뒤에는 바꿀 친구가 남은 동안 넘기기가 거부되고, " + FourColors.SWAP_T + "틱 뒤 첫 카드가 남은 첫 친구와 바뀐다. 판은 둘 다 여섯 친구와 다 바꾼 뒤에야 끝난다");

        // ---- (4) the result ----
        int[] a = {c(RED, 6), c(RED, 5), c(YELLOW, 4), c(GREEN, 3)}, b = {c(BLUE, 6), c(BLUE, 5), c(BLUE, 4), c(GREEN, 2)};
        int[] low = {c(RED, 1), c(BLUE, 2), c(YELLOW, 3), ZERO}, six = {c(RED, 6), c(BLUE, 3), c(YELLOW, 2), c(GREEN, 1)}, five = {c(RED, 5), c(BLUE, 4), c(YELLOW, 2), c(GREEN, 1)};
        ok(FourColors.beats(a, b) > 0 && FourColors.beats(b, a) < 0 && FourColors.beats(low, a) > 0 && FourColors.beats(six, five) > 0 && FourColors.beats(six, low) > 0 && FourColors.beats(a, a) == 0,
            "(4) 둘 다 미완성이면 넉 장 합이 큰 쪽이 이긴다 (18 대 17). 완성은 합이 작아도(6) 미완성(18)을 이기고, 둘 다 완성이면 합, 합도 같으면(12 대 12) 가장 큰 카드다");
        g = game(4, -1, -1);
        while (!g.over) step(g);
        System.arraycopy(a, 0, g.hand[0], 0, 4);
        System.arraycopy(b, 0, g.hand[1], 0, 4);
        ok(g.place(0) == 1 && g.place(1) == 2 && g.note(0).equals("미완성 합 18") && g.note(1).equals("미완성 합 17") && g.score() == 18 && g.scoreText(118).equals("완성 합 18"),
            "(4) 판에서: 둘 다 미완성인 18 대 17 은 18 이 1등이다 (" + g.note(0) + ", " + g.note(1) + ")");

        // ---- (5) a new hand, twice at the most ----
        g = game(5, -1, -1);
        d = g.lead;
        int[] old = (int[]) g.hand[d].clone(), other = (int[]) g.hand[1 - d].clone();
        boolean first = g.redeal(d), fresh = true, notYet = !g.redeal(1 - d);
        for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) fresh &= g.hand[d][i] != old[j];
        boolean second = g.redeal(d), third = !g.redeal(d) && g.redeals[d] == 2;
        g.keep(d);
        g.keep(1 - d);
        boolean[] in = new boolean[FourColors.CARDS];
        int cards = 0;
        for (int p = 0; p < 2; p++) for (int i = 0; i < 4; i++) if (!in[g.hand[p][i]]) in[g.hand[p][i]] = ++cards > 0;
        for (int p = 0; p < FourColors.PARTNERS; p++) for (int s = 0; s < FourColors.HELD; s++) if (!in[g.held[p][s]]) in[g.held[p][s]] = ++cards > 0;
        boolean untouched = true;
        for (int i = 0; i < 4; i++) untouched &= g.hand[1 - d][i] == other[i];
        ok(first && fresh && notYet && second && third && cards == FourColors.CARDS && untouched && g.phase == FourColors.P_OPEN,
            "(5) 다시 받기는 두 번까지다 (세 번째는 거부). 새 넉 장은 앞의 넉 장과 한 장도 안 겹치고, 상대 손패는 그대로이며, 나눠 준 뒤 26장이 한 장씩 다 있다");

        // ---- what the rival knows, and what the screen shows ----
        int tried = 0, sameChoice = 0, sameScreen = 0, shifted = 0, blind = 0, blindSame = 0;
        for (int seed = 1; seed <= 90; seed++) {
            int level = seed % 3 == 0 ? Game.NORMAL : Game.HARD, nth = 1 + seed % 4;
            FourColors x = game(seed, -1, level), y = game(seed, -1, level), z = game(seed, -1, level);
            if (!toRival(x, nth) || !toRival(y, nth) || !toRival(z, nth)) continue;
            // two cards neither player knows the place of change places: one of the six's with another's, or with one the person hides
            int p1 = -1, s1 = -1, p2 = -1, s2 = -1;
            for (int p = 0; p < FourColors.PARTNERS; p++) {
                for (int s = 0; s < FourColors.HELD; s++) {
                    if (x.knows[0][p][s] || x.knows[1][p][s]) continue;
                    if (p1 < 0) {
                        p1 = p;
                        s1 = s;
                    } else if (p2 < 0 && p != p1) {
                        p2 = p;
                        s2 = s;
                    }
                }
            }
            if (p2 < 0) continue;
            tried++;
            int t = y.held[p1][s1];
            y.held[p1][s1] = y.held[p2][s2];
            y.held[p2][s2] = t;
            int mineH = z.hidden(0);
            t = z.held[p1][s1];
            z.held[p1][s1] = z.hand[0][mineH];
            z.hand[0][mineH] = t;
            if (painted(x).equals(painted(y))) sameScreen++;
            PlayCheck.turn(x);
            PlayCheck.turn(y);
            PlayCheck.turn(z);
            if (x.lastPass == y.lastPass && x.lastBy == 1 && y.lastBy == 1 && (x.lastPass || x.lastTo == y.lastTo && x.lastSlot == y.lastSlot && x.lastGave == y.lastGave)
                && x.lastPass == z.lastPass && z.lastBy == 1 && (x.lastPass || x.lastTo == z.lastTo && x.lastSlot == z.lastSlot && x.lastGave == z.lastGave)) sameChoice++;
            if (!x.lastPass && x.hand[1][x.lastSlot] != y.hand[1][y.lastSlot]) shifted++; // the same choice, and another card came of it
            // the rival's own hidden card for one of the six's unknown ones: the person's screen is the same
            FourColors u = game(seed, -1, level), v = game(seed, -1, level);
            toRival(u, nth);
            toRival(v, nth);
            int hid = v.hidden(1);
            t = v.held[p1][s1];
            v.held[p1][s1] = v.hand[1][hid];
            v.hand[1][hid] = t;
            blind++;
            if (painted(u).equals(painted(v))) blindSame++;
        }
        ok(tried > 40 && sameChoice == tried && sameScreen == tried && shifted > 0 && blindSame == blind, "    맞수는 못 본 카드를 모른다: 두 사람 다 모르는 카드 두 장(친구 둘의 카드, 또는 친구의 카드와 내가 숨긴 카드)을 맞바꾼 " + tried
            + "판에서 맞수가 고른 카드와 친구(또는 넘기기)가 같고(받은 카드는 " + shifted + "판에서 달라졌다), 화면도 글자와 칠까지 같다. 맞수가 숨긴 카드를 바꿔도 내 화면은 같다 — 봇의 판단 입력과 그리기 상태에 숨은 값이 없다");

        // ---- the bots ----
        int widest = 0;
        Font f = Font.getDefaultFont();
        for (String[] page : g.help()) for (String line : page) widest = Math.max(widest, f.stringWidth(line));
        ok(widest <= 228, "    도움말 줄은 가장 넓은 것이 " + widest + "px 다");
        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 76승 3무 21패, 완성 66 대 36, 합 평균 15.71 대 13.48, 내 손에 남은 0 카드 45장, 한 판 평균 335틱";
}
