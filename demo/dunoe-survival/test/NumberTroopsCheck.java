/*
 * 숫자 병정 (G30): the rules the plan lists, checked on the game itself, what a bot and the screen can and cannot
 * know of the pieces that are face down, and 100 seeded rounds of bot against bot whose outcome is pinned.
 * Run by the build; a FAIL fails it. Squares are numbered y * 6 + x from the top left (the person's side is the bottom).
 */
import javax.microedition.lcdui.Graphics;

public class NumberTroopsCheck {
    static final int T = NumberTroops.TRAP, F = NumberTroops.FLAG, N = NumberTroops.N, W = NumberTroops.W, H = NumberTroops.H;
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static NumberTroops game(long seed, int me, int other) {
        NumberTroops g = new NumberTroops();
        g.start(seed, new int[] {me, other});
        return g;
    }

    /** A round under way, both sides moved by the check, with an empty board and no 빼기 선. */
    static NumberTroops bare() {
        NumberTroops g = game(7, -1, -1);
        PlayCheck.key(g, '#', 0);
        for (int i = 0; i < NumberTroops.READY_T; i++) PlayCheck.turn(g);
        for (int i = 0; i < N; i++) {
            g.type[i] = 0;
            g.shown[i] = g.moved[i] = g.right[i] = g.below[i] = false;
        }
        g.left[0] = g.left[1] = 0;
        g.flag[0] = g.flag[1] = false;
        return g;
    }

    static void put(NumberTroops g, int sq, int s, int t) {
        g.type[sq] = t;
        g.side[sq] = s;
        g.left[s]++;
        if (t == F) g.flag[s] = true;
    }

    /** bare() with each side's 깃발 and one more piece in the corners of its last row, out of the way. */
    static NumberTroops base() {
        NumberTroops g = bare();
        put(g, 53, 0, F);
        put(g, 48, 0, 7);
        put(g, 5, 1, F);
        put(g, 4, 1, 7);
        return g;
    }

    /** On until someone has to choose (a move, a piece to bring back) or the round is decided. */
    static void rest(NumberTroops g) {
        for (int i = 0; i < 400 && !g.over && g.phase != NumberTroops.P_MOVE && g.phase != NumberTroops.P_REVIVE && g.phase != NumberTroops.P_DONE; i++) PlayCheck.turn(g);
    }

    static void move(NumberTroops g, int s, int f, int t) {
        g.turn = s;
        g.play(s, f, t);
        rest(g);
    }

    /** My piece on 31 steps to 25, beside the other side's piece on 19; what stands on the two squares afterwards, as "mine/theirs". */
    static String meet(int mine, int theirs, boolean line) {
        NumberTroops g = base();
        put(g, 31, 0, mine);
        put(g, 19, 1, theirs);
        g.below[19] = line;
        move(g, 0, 31, 25);
        return g.type[25] + "/" + g.type[19] + (g.type[25] != 0 && !g.shown[25] || g.type[19] != 0 && !g.shown[19] ? " 숨음" : "");
    }

    static String reach(NumberTroops g, int s, int sq) {
        int[] out = new int[6];
        int n = NumberTroops.targets(g.type, s, sq, out);
        java.util.Arrays.sort(out, 0, n);
        String r = "";
        for (int i = 0; i < n; i++) r += (i > 0 ? " " : "") + out[i];
        return r;
    }

    static String painted(NumberTroops g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** Two of side s's pieces that are face down, alike in having moved or not, and of different kinds: the one furthest forward and another. -1 if there are none. */
    static int[] hiddenPair(NumberTroops g, int s) {
        for (int i = 0; i < N; i++) {
            int a = s == 0 ? i : N - 1 - i;
            if (g.type[a] == 0 || g.side[a] != s || g.shown[a]) continue;
            for (int b = 0; b < N; b++) {
                if (b != a && g.type[b] != 0 && g.side[b] == s && !g.shown[b] && g.moved[b] == g.moved[a] && g.type[b] != g.type[a]
                    && (g.type[a] <= 10) != (g.type[b] <= 10 && g.type[b] > 2 && g.type[b] < 9)) return new int[] {a, b};
            }
        }
        return null;
    }

    static void swap(NumberTroops g, int[] p) {
        int t = g.type[p[0]];
        g.type[p[0]] = g.type[p[1]];
        g.type[p[1]] = t;
    }

    /** The person's seat pressing # alone, up to the moment the bot starts its jobs-th job; false if the round ended first. */
    static boolean toJob(NumberTroops g, int jobs) {
        PlayCheck.key(g, '#', 0);
        for (int n = 0, i = 0; i < 100000 && !g.over; i++) {
            if (g.busy && n++ == jobs) return true;
            if (!g.busy && i % 3 == 0) PlayCheck.key(g, '#', 0);
            PlayCheck.turn(g);
        }
        return false;
    }

    static int[] hows = new int[6];
    static int movesAll, longest;

    /** 100 rounds, seat 0 at level a against seat 1 at level b: the line the build prints. */
    static String series(int a, int b) {
        int win = 0, lose = 0;
        movesAll = longest = 0;
        hows = new int[6];
        for (int seed = 1; seed <= 100; seed++) {
            NumberTroops g = game(seed, a, b);
            for (int t = 0; t < 100000 && !g.over; t++) PlayCheck.turn(g);
            if (!g.over) ok(false, "    판이 끝나지 않는다: 시드 " + seed);
            if (g.winner == 0) win++;
            else if (g.winner == 1) lose++;
            movesAll += g.moves;
            longest = Math.max(longest, g.moves);
            hows[g.how]++;
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 " + movesAll / 100 + "." + movesAll % 100 / 10
            + "수(가장 긴 판 " + longest + "수), 깃발이 빠져 끝난 판 " + hows[0] + ", 깃발만 남아 " + hows[1] + ", 깃발이 끝 줄에 닿아 " + hows[2] + ", 못 움직여 " + hows[3] + ", 비김 "
            + (hows[4] + hows[5]);
    }

    public static void main(String[] args) {
        // ---- (1) two numbers: 10 or more, the larger; less, the smaller ----
        boolean rule = NumberTroops.fight(4, 6, false) == 1 && NumberTroops.fight(6, 4, false) == 2 && NumberTroops.fight(4, 5, false) == 2 && NumberTroops.fight(1, 9, false) == 1
            && NumberTroops.fight(1, 8, false) == 2 && NumberTroops.fight(5, 5, false) == 3;
        String m46 = meet(4, 6, false), m45 = meet(4, 5, false), m55 = meet(5, 5, false);
        ok(rule && m46.equals("0/6") && m45.equals("4/0") && m55.equals("0/0"), "(1) 합 10 경계: 4 대 6 은 합이 10 이라 6 이 남고(판에서 " + m46 + "), 4 대 5 는 합이 9 라 4 가 남는다(" + m45
            + "). 1 대 9 는 9, 1 대 8 은 1 이 남고 같은 수는 둘 다 빠진다(" + m55 + "). 남은 말은 보이는 채로 선다");

        // ---- (2) across a 빼기 선 the smaller ----
        String l92 = meet(9, 2, true), n92 = meet(9, 2, false), l101 = meet(10, 1, true);
        NumberTroops g = base();
        put(g, 31, 0, 9);
        put(g, 19, 1, 2);
        g.right[25] = g.below[25] = g.right[19] = true; // lines beside the two squares, none between them
        move(g, 0, 31, 25);
        ok(NumberTroops.fight(9, 2, true) == 1 && NumberTroops.fight(9, 2, false) == 2 && l92.equals("0/2") && n92.equals("9/0") && l101.equals("0/1") && g.type[25] == 9 && g.type[19] == 0,
            "(2) 빼기 선 너머는 작은 수: 9 대 2 는 선이 없으면 9 가 남고(" + n92 + ") 둘 사이에 선이 있으면 2 가 남는다(" + l92 + "). 10 대 1 도 선 너머면 1 이 남는다(" + l101
                + "). 둘 사이가 아닌 선은 세지 않는다");

        // ---- (3) a 덫 leaves with what met it ----
        String t10 = meet(10, T, false), t1 = meet(1, T, true);
        g = base();
        put(g, 19, 1, T);
        ok(NumberTroops.fight(10, T, false) == 3 && t10.equals("0/0") && t1.equals("0/0") && reach(g, 1, 19).length() == 0, "(3) 덫과 함께 빠짐: 10 이 덫에 닿으면 10 과 덫이 함께 빠진다("
            + t10 + "). 1 도, 빼기 선 너머여도 같다(" + t1 + "). 덫은 갈 수 있는 칸이 없다");

        // ---- (4) a 깃발 that meets leaves; two 깃발 do nothing ----
        g = bare();
        put(g, 53, 0, F);
        put(g, 48, 0, 7);
        put(g, 31, 0, 3);
        put(g, 19, 1, F);
        put(g, 4, 1, 7);
        move(g, 0, 31, 25);
        boolean took = g.phase == NumberTroops.P_DONE && g.winner == 0 && g.how == NumberTroops.BY_FLAG && g.type[19] == 0 && g.type[25] == 3;
        for (int i = 0; i < NumberTroops.DONE_T; i++) PlayCheck.turn(g);
        took &= g.over && g.place(0) == 1 && g.place(1) == 2;
        g = bare();
        put(g, 31, 0, F);
        put(g, 48, 0, 7);
        put(g, 19, 1, 3);
        put(g, 5, 1, F);
        move(g, 0, 31, 25);
        boolean lost = g.phase == NumberTroops.P_DONE && g.winner == 1 && g.how == NumberTroops.BY_FLAG && g.type[25] == 0 && g.type[19] == 3;
        g = bare();
        put(g, 31, 0, F);
        put(g, 48, 0, 7);
        put(g, 19, 1, F);
        put(g, 4, 1, 7);
        move(g, 0, 31, 25);
        boolean calm = g.phase == NumberTroops.P_MOVE && g.turn == 1 && g.type[25] == F && g.type[19] == F && g.shown[25] && g.shown[19] && g.ngone[0] + g.ngone[1] == 0;
        ok(NumberTroops.fight(F, 3, false) == 1 && NumberTroops.fight(3, F, true) == 2 && NumberTroops.fight(F, F, false) == 0 && took && lost && calm,
            "(4) 깃발 겨루면 패: 내 3 이 상대 깃발에 닿으면 깃발이 빠져 내가 이기고, 내 깃발이 상대 3 에 닿으면 내 깃발이 빠져 진다. 깃발끼리 닿으면 둘 다 그대로 서고 판이 이어진다");

        // ---- (5) the last row: the piece leaves, one comes back face up on the side's own last row ----
        g = bare();
        put(g, 53, 0, F);
        put(g, 48, 0, 7);
        put(g, 8, 0, 3);
        put(g, 5, 1, F);
        put(g, 4, 1, 7);
        put(g, 44, 1, 2); // beside square 50 of my last row
        g.gone[0][g.ngone[0]++] = 8;
        move(g, 0, 8, 2);
        boolean asked = g.phase == NumberTroops.P_REVIVE && g.type[2] == 0 && g.ngone[0] == 2 && g.gone[0][1] == 3 && g.nes == 4 && g.es[0] == 49 && g.gone[0][g.rsel] == 8;
        PlayCheck.key(g, '6', Game.RIGHT); // the second empty square
        PlayCheck.key(g, '8', Game.DOWN); // the 3 that has just left
        PlayCheck.key(g, '2', Game.UP); // and the 8 again
        PlayCheck.key(g, '5', Game.FIRE);
        boolean back = g.type[50] == 8 && g.side[50] == 0 && g.shown[50] && g.ngone[0] == 1 && g.gone[0][0] == 3 && g.left[0] == 3;
        rest(g);
        back &= g.type[50] == 8 && g.type[44] == 0 && g.gone[1][0] == 2 && g.phase == NumberTroops.P_MOVE && g.turn == 1;
        NumberTroops late = bare();
        put(late, 53, 0, F);
        put(late, 8, 0, 3);
        put(late, 5, 1, F);
        put(late, 4, 1, 7);
        late.gone[0][late.ngone[0]++] = 4;
        late.gone[0][late.ngone[0]++] = 9;
        move(late, 0, 8, 2);
        for (int i = 0; i < NumberTroops.REVIVE_T; i++) PlayCheck.turn(late);
        ok(asked && back && late.type[48] == 9 && late.shown[48], "(5) 되살리기: 상대 끝 줄에 닿은 3 은 보이는 채로 빠지고, 고른 8 이 내 끝 줄의 고른 빈 칸(50번)에 숫자가 보이게 놓인다."
            + " 놓인 8 도 옆의 상대 2 와 겨뤄 2 가 빠진다. 시간(15초)이 다 되면 빠진 말 가운데 가장 센 9 가 첫 빈 칸(48번)에 온다");

        // ---- (6) two squares forward, never over a piece ----
        g = base();
        put(g, 37, 0, 5);
        String free = reach(g, 0, 37);
        put(g, 31, 1, 4);
        String shut = reach(g, 0, 37);
        g.type[31] = 0;
        put(g, 25, 0, 4);
        String half = reach(g, 0, 37);
        g.turn = 0;
        g.startTurn();
        PlayCheck.key(g, '#', 0); // the piece under the cursor: the one furthest forward is the 4 on 25; down to the 5
        boolean keys = g.held && g.ps[g.cur] == 25;
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '#', 0);
        String offered = "";
        for (int i = 0; i < g.nts; i++) offered += (i > 0 ? " " : "") + g.ts[i];
        keys &= g.ps[g.cur] == 37 && offered.equals("31 30 32 36 38");
        put(g, 16, 1, 6);
        ok(free.equals("25 30 31 32 36 38") && shut.equals("30 32 36 38") && half.equals("30 31 32 36 38") && keys && reach(g, 1, 16).equals("15 17 21 22 23 28"),
            "(6) 두 칸 전진 뛰어넘기 거부: 37번의 말은 앞이 비면 " + free + " 로 간다(앞 한 칸 31, 두 칸 25, 앞 대각 30 32, 옆 36 38, 뒤로는 없다). 앞 칸에 말이 있으면 " + shut
                + ", 두 칸째에만 있으면 " + half + ". 키로 고를 때 나오는 칸도 같다. 위쪽 편은 아래로 간다");

        // ---- several at once ----
        g = base();
        put(g, 31, 0, 6);
        put(g, 19, 1, 3);
        put(g, 24, 1, 5);
        put(g, 26, 1, T);
        g.quiet = 9;
        g.turn = 0;
        g.play(0, 31, 25);
        while (g.phase != NumberTroops.P_FIGHT) PlayCheck.turn(g);
        boolean up = g.nf == 3 && g.shown[25] && g.shown[19] && g.shown[24] && g.shown[26] && g.type[25] == 6 && g.type[24] == 5;
        rest(g);
        ok(up && g.type[25] == 0 && g.type[19] == 3 && g.type[24] == 0 && g.type[26] == 0 && g.quiet == 0 && g.ngone[0] == 1 && g.ngone[1] == 2,
            "    여럿이 닿으면 한꺼번에: 6 이 3(합 9), 5(합 11), 덫에 함께 닿으면 먼저 넷이 모두 보이고, 6 과 5 와 덫이 빠지고 3 만 남는다");

        // ---- the ways a round ends ----
        g = bare();
        put(g, 53, 0, F);
        put(g, 31, 0, 9);
        put(g, 48, 0, 7);
        put(g, 5, 1, F);
        put(g, 19, 1, 6);
        move(g, 0, 31, 25);
        boolean lone = g.winner == 0 && g.how == NumberTroops.BY_LONE && g.left[1] == 1;
        g = bare();
        put(g, 53, 0, F);
        put(g, 31, 0, 6);
        put(g, 5, 1, F);
        put(g, 19, 1, 6);
        move(g, 0, 31, 25);
        boolean bareBoth = g.phase == NumberTroops.P_DONE && g.winner == -1 && g.how == NumberTroops.BY_BARE;
        for (int i = 0; i < NumberTroops.DONE_T; i++) PlayCheck.turn(g);
        bareBoth &= g.place(0) == 1 && g.place(1) == 1;
        g = base();
        put(g, 7, 0, F);
        g.type[53] = 0;
        g.left[0]--;
        put(g, 2, 1, 9);
        move(g, 0, 7, 1);
        boolean reached = g.winner == 0 && g.how == NumberTroops.BY_REACH && g.type[1] == F && !g.shown[2];
        g = bare();
        put(g, 53, 0, F);
        put(g, 48, 0, 7);
        put(g, 0, 1, F);
        put(g, 1, 1, T);
        put(g, 6, 1, T);
        put(g, 7, 1, T);
        move(g, 0, 48, 42);
        boolean stuck = g.winner == 0 && g.how == NumberTroops.BY_STUCK && g.left[1] == 4;
        g = base();
        g.quiet = 58;
        move(g, 0, 48, 42);
        boolean on = g.phase == NumberTroops.P_MOVE && g.quiet == 59;
        move(g, 1, 4, 10);
        ok(lone && bareBoth && reached && stuck && on && g.winner == -1 && g.how == NumberTroops.BY_QUIET && g.quiet == 60,
            "    끝나는 길: 상대에게 깃발만 남으면 승, 둘 다 깃발만 남으면 비김, 내 깃발이 상대 끝 줄에 닿으면 옆에 상대 9 가 있어도 그 자리에서 승, 상대가 움직일 말이 없으면 승(깃발이 덫 셋에 막힘)."
                + " 빠진 말 없이 59수째에는 이어지고 60수째에 비긴다");

        // ---- the board the seed lays, and setting up ----
        boolean eighteen = true, mirrored = true, fourteen = true, flagBack = true, trapFront = true;
        java.util.HashSet<String> boards = new java.util.HashSet<String>();
        for (int seed = 1; seed <= 100; seed++) {
            g = game(seed, seed % 3, seed % 3 == 0 ? 2 : seed % 3);
            int n = 0;
            String key = "";
            for (int i = 0; i < N; i++) {
                int x = i % W, y = i / W;
                if (g.right[i]) n++;
                if (g.below[i]) n++;
                key += (g.right[i] ? 1 : 0) + (g.below[i] ? 2 : 0);
                if (x < W - 1) mirrored &= g.right[i] == g.right[y * W + W - 2 - x] && g.right[i] == g.right[(H - 1 - y) * W + x];
                else mirrored &= !g.right[i];
                if (y < H - 1) mirrored &= g.below[i] == g.below[y * W + W - 1 - x] && g.below[i] == g.below[(H - 2 - y) * W + x];
                else mirrored &= !g.below[i];
            }
            boards.add(key);
            eighteen &= n == NumberTroops.LINES;
            for (int s = 0; s < 2; s++) {
                int[] c = new int[13];
                for (int i = 0; i < N; i++) {
                    if (g.type[i] == 0) continue;
                    if (g.side[i] == s) c[g.type[i]]++;
                    fourteen &= (i / W < 3 ? 1 : i / W >= H - 3 ? 0 : -1) == g.side[i];
                    if (g.type[i] != F || g.side[i] != s || g.bot[s] == Game.EASY) continue;
                    flagBack &= i / W == (s == 0 ? H - 1 : 0);
                    if (g.bot[s] == Game.HARD) trapFront &= g.type[i + (s == 0 ? -W : W)] == T;
                }
                for (int t = 1; t <= F; t++) fourteen &= c[t] == NumberTroops.COUNT[t];
            }
        }
        ok(eighteen && mirrored && boards.size() > 90, "    빼기 선: 시드 100개 모두 18개이고 좌우로도 위아래로도 맞는다 (서로 다른 판 " + boards.size() + "가지)");
        g = game(3, -1, Game.NORMAL);
        boolean setup = g.phase == NumberTroops.P_SETUP && g.time == NumberTroops.SETUP_T && g.cur == 44;
        int a44 = g.type[44], a45 = g.type[45];
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        setup &= g.type[44] == a45 && g.type[45] == a44 && g.hold < 0;
        String before = "", after = "";
        for (int i = N - NumberTroops.HOME; i < N; i++) before += g.type[i] + " ";
        PlayCheck.key(g, '*', 0);
        int[] c = new int[13];
        for (int i = N - NumberTroops.HOME; i < N; i++) {
            after += g.type[i] + " ";
            c[g.type[i]]++;
        }
        for (int t = 1; t <= F; t++) setup &= c[t] == NumberTroops.COUNT[t];
        setup &= !before.equals(after);
        for (int i = 0; i < NumberTroops.SETUP_T - 1; i++) PlayCheck.turn(g);
        boolean waits = g.phase == NumberTroops.P_SETUP;
        PlayCheck.turn(g);
        NumberTroops quick = game(3, -1, Game.NORMAL);
        PlayCheck.key(quick, '#', 0);
        ok(fourteen && flagBack && trapFront && setup && waits && g.phase == NumberTroops.P_READY && quick.phase == NumberTroops.P_READY,
            "    준비: 편마다 열넷(1 ~ 10, 덫 셋, 깃발 하나)이 제 석 줄에 선다. 5 로 두 칸을 집으면 자리가 바뀌고 * 는 다시 섞는다. # 을 누르거나 90초가 지나면 시작한다."
                + " 보통과 어려움 봇의 깃발은 끝 줄에, 어려움은 그 앞에 덫이 선다");
        g = game(5, -1, Game.EASY);
        PlayCheck.key(g, '#', 0);
        g.first = 0;
        while (g.phase != NumberTroops.P_MOVE) PlayCheck.turn(g);
        for (int i = 0; i < NumberTroops.MOVE_T - 1; i++) PlayCheck.turn(g);
        boolean still = g.phase == NumberTroops.P_MOVE && g.moves == 0;
        PlayCheck.turn(g);
        ok(still && g.moves == 1 && g.phase == NumberTroops.P_MOVED, "    시간 초과: 내 차례 30초가 다 되면 둘 수 있는 수 가운데 하나가 두어진다");

        // ---- what is face down stays unknown: to the bot, and on the screen ----
        int same = 0, tried = 0, blind = 0, screens = 0;
        for (int seed = 1; seed <= 60; seed++) {
            int level = seed % 2 == 0 ? Game.HARD : Game.NORMAL, jobs = 1 + seed % 6;
            NumberTroops a = game(seed, -1, level), b = game(seed, -1, level), d = game(seed, -1, level);
            if (seed <= 10) { // setting up: the other side's fourteen are already laid
                int[] p = hiddenPair(b, 1);
                swap(b, p);
                screens++;
                if (painted(a).equals(painted(b))) blind++;
                swap(b, p);
            }
            if (!toJob(a, jobs) || !toJob(b, jobs) || !toJob(d, jobs)) continue;
            int[] mine = hiddenPair(b, 0), theirs = hiddenPair(d, 1);
            if (mine == null || theirs == null) continue;
            tried++;
            swap(b, mine);
            swap(d, theirs);
            screens++;
            if (painted(a).equals(painted(d)) && !painted(a).equals(painted(b))) blind++;
            PlayCheck.turn(a);
            PlayCheck.turn(b);
            if (a.lastFrom == b.lastFrom && a.lastTo == b.lastTo && a.phase == b.phase && a.rnd.nextLong() == b.rnd.nextLong()) same++;
        }
        ok(tried >= 40 && same == tried && blind == screens, "    봇의 판단 입력과 그리기 상태에 숨은 값이 없다: 내 숨은 말 둘의 값을 맞바꿔도 보통과 어려움 봇이 두는 수가 같고(" + same + "/" + tried
            + "판), 봇의 숨은 말 둘을 맞바꿔도 준비 화면과 판 화면이 글자와 칠까지 같다(" + blind + "/" + screens + "장, 내 말을 맞바꾼 화면은 다르다)");

        // ---- the keys: # alone must be able to finish a round ----
        int most = 0;
        boolean ended = true;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, Game.NORMAL);
            int t = 0;
            for (; t < 30000 && !g.over; t++) {
                if (!g.busy && t % 5 == 0) PlayCheck.key(g, '#', 0);
                PlayCheck.turn(g);
            }
            ended &= g.over;
            most = Math.max(most, t);
        }
        ok(ended, "    # 만 눌러도 판이 끝난다: 보통 상대 20판 모두, 가장 긴 판 " + most + "틱");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 대 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.HARD));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 100승 0패 0무, 한 판에 평균 21.2수(가장 긴 판 52수), 깃발이 빠져 끝난 판 99, 깃발만 남아 1, 깃발이 끝 줄에 닿아 0, 못 움직여 0, 비김 0";
}
