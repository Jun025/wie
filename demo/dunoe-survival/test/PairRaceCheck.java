/*
 * 그림 짝 달리기 (G35): the rules the plan lists, checked on the game itself, what the bot can and cannot
 * know of the board, 100 seeded rounds of bots whose outcome is pinned, and that the side that begins is not the
 * one that loses. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class PairRaceCheck {
    static int bad;
    static final int T = PairRace.SHOW_T;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code rival}: a bot's level, or -1 for a seat the check plays by hand. {@code first}: who begins (-1 = as the seed says). */
    static PairRace game(long seed, int me, int rival, int first) {
        PairRace g = new PairRace();
        g.start(seed, new int[] {me, rival});
        if (first >= 0) g.turn = g.first = first;
        return g;
    }

    /** A cell that hides the picture the seat is looking for, or one that does not. */
    static int cell(PairRace g, int seat, boolean right) {
        for (int c = 0; c < PairRace.CELLS; c++) if ((g.board[c] == g.ahead(seat)) == right) return c;
        return -1;
    }

    /** Seat opens a right or a wrong cell, and the second it stays open passes. */
    static void go(PairRace g, int seat, boolean right) {
        g.pick(seat, cell(g, seat, right));
        for (int i = 0; i < T; i++) PlayCheck.turn(g);
    }

    static String painted(PairRace g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The last series: the rounds the side that began won, and the rounds drawn. */
    static int opener, drawn;

    /** Alternate misses from the side that begins, but the picks numbered in {@code hits} (from 1) are right; the picks it took to end. */
    static int misses(PairRace g, String hits) {
        int n = 0;
        while (!g.over && n < 100) {
            n++;
            go(g, g.turn, hits.indexOf(" " + n + " ") >= 0);
        }
        return n;
    }

    static String series(int me, int rival) {
        int win = 0, lose = 0, fell = 0, picks = 0, hits = 0, ticks = 0, longest = 0;
        opener = drawn = 0;
        for (int seed = 1; seed <= 100; seed++) {
            PairRace g = game(seed, me, rival, -1);
            int t = 0, began = g.turn;
            while (!g.over) {
                int before = g.phase;
                PlayCheck.turn(g);
                t++;
                if (before == PairRace.P_PICK && g.phase == PairRace.P_SHOW) {
                    picks++;
                    if (g.hit) hits++;
                }
            }
            if (g.winner == 0) win++;
            else if (g.winner == 1) lose++;
            else drawn++;
            if (g.winner == began) opener++;
            if (g.slack[0] == 0 && g.slack[1] == 0) fell++;
            ticks += t;
            longest = Math.max(longest, t);
        }
        return Hub.LEVELS[me] + " 대 " + Hub.LEVELS[rival] + " 100판: " + win + "승 " + lose + "패 " + drawn + "무 (먼저 고른 쪽이 이긴 판 " + opener + "), 둘 다 여유를 다 써서 끝난 판 " + fell + ", 한 판에 평균 " + picks / 100 + "번 열어 "
            + hits * 100 / picks + "% 맞힘, 평균 " + ticks / 1000 + "초 (가장 긴 판 " + longest / 10 + "초)";
    }

    public static void main(String[] args) {
        // ---- (1) right: a step on, and the same side goes again ----
        PairRace g = game(1, -1, -1, 0);
        int was = g.ahead(0);
        g.pick(0, cell(g, 0, true));
        boolean on = g.hit && g.steps[0] == PairRace.START - 1 && g.slack[0] == PairRace.SLACK && g.pos[0] == 1 && g.open >= 0 && g.board[g.open] == was;
        for (int i = 0; i < T - 1; i++) PlayCheck.turn(g);
        boolean shown = g.phase == PairRace.P_SHOW && g.open >= 0;
        PlayCheck.turn(g);
        ok(on && shown && g.phase == PairRace.P_PICK && g.turn == 0 && g.open < 0,
            "(1) 맞히면 한 칸 나아가고(결승까지 10 → 9칸, 여유 그대로) 연 칸이 1초(" + T + "틱) 보였다 덮인 뒤 같은 쪽이 이어서 고른다");

        // ---- (2) wrong: the finish one further, the slack one less, the turn passes ---- (5) the picture stays
        int want = g.ahead(0);
        g.pick(0, cell(g, 0, false));
        boolean slid = !g.hit && g.steps[0] == PairRace.START && g.slack[0] == PairRace.SLACK - 1 && g.pos[0] == 1;
        for (int i = 0; i < T; i++) PlayCheck.turn(g);
        ok(slid && g.phase == PairRace.P_PICK && g.turn == 1, "(2) 틀리면 결승이 한 칸 멀어지고(9 → 10칸) 여유가 한 칸 줄고(8 → 7칸) 차례가 넘어간다");
        boolean kept = g.ahead(0) == want;
        go(g, 1, false);
        ok(kept && g.turn == 0 && g.ahead(0) == want && g.lane[0][g.pos[0]] == want, "(5) 틀린 그림은 그대로 남는다: 상대 차례가 지나고 돌아온 내 차례에도 찾는 그림이 같다");
        g.pick(1, cell(g, 1, true));
        ok(g.phase == PairRace.P_PICK && g.steps[1] == PairRace.START + 1, "    제 차례가 아닌 쪽이 고르면 아무 일도 없다");

        // ---- (3) the slack is judged where a lap ends ---- and ten steps: that side wins
        g = game(2, -1, -1, 0);
        int turns = 0;
        boolean on15 = false;
        while (!g.over && turns < 100) {
            go(g, g.turn, false);
            if (++turns == 2 * PairRace.SLACK - 1) on15 = !g.over && g.phase == PairRace.P_PICK && g.turn == 1 && g.slack[0] == 0 && g.slack[1] == 1 && painted(g).indexOf("마지막 차례예요") >= 0;
        }
        ok(on15 && g.over && turns == 2 * PairRace.SLACK && g.slack[0] == 0 && g.slack[1] == 0 && g.steps[0] == g.steps[1] && g.place(0) == 1 && g.place(1) == 1 && g.winner == PairRace.DRAW
            && g.note(0).equals("결승까지 18칸") && painted(g).indexOf("남은 칸이 같아 비겼어요") >= 0,
            "(3) 여유는 한 바퀴 끝에 따진다: 둘이 번갈아 틀리기만 하면 먼저 고른 쪽이 여유 여덟 칸을 다 쓴 15번째 고르기에도 판이 이어져 나중 쪽이 제 차례를 마저 하고, " + turns
            + "번째 고르기에 둘 다 0 이 되어 판이 끝난다. 결승까지 남은 칸이 같으면(18칸) 비긴다");
        String closer = "";
        for (int first = 0; first < 2; first++) {
            g = game(2, -1, -1, first);
            int n = misses(g, " 1 "); // the side that begins is right once: one step nearer when both have run out
            closer += " " + n + (g.over && g.winner == first && g.place(first) == 1 && g.place(1 - first) == 2 && g.steps[first] == 17 && g.steps[1 - first] == 18 && g.slack[0] + g.slack[1] == 0 ? "선" : "?");
            g = game(2, -1, -1, first);
            n = misses(g, " 2 "); // the other side is right once
            closer += " " + n + (g.over && g.winner == 1 - first && g.steps[1 - first] == 17 && g.steps[first] == 18 && g.slack[0] + g.slack[1] == 0 && painted(g).indexOf("결승에 더 가까워요") >= 0 ? "후" : "?");
        }
        ok(closer.equals(" 17선 17후 17선 17후"), "(3) 둘 다 여유가 0 이면 결승까지 남은 칸이 적은 쪽이 이긴다 (17칸 대 18칸): 한 번 맞힌 쪽이 먼저 고른 쪽이든 나중 쪽이든, 내가 먼저든 상대가 먼저든 (고르기 수와 이긴 쪽:" + closer + ")");
        g = game(2, -1, -1, 0);
        for (int i = 0; i < 2 * PairRace.SLACK - 1; i++) go(g, g.turn, false);
        g.steps[1] = 1; // the side that began has no slack left, and the other stands one step from the finish
        go(g, 1, true);
        boolean last = g.over && g.winner == 1 && g.steps[1] == 0 && g.slack[0] == 0 && g.slack[1] == 1 && g.note(0).equals("여유 0칸") && g.note(1).equals("결승 도착");
        g = game(2, -1, -1, 0);
        g.slack[1] = 1; // a place the check makes: only one side out of slack when a lap ends
        go(g, 0, false);
        go(g, 1, false);
        boolean lone = g.over && g.winner == 0 && g.slack[0] == PairRace.SLACK - 1 && g.slack[1] == 0 && painted(g).indexOf("여유를 다 썼어요") >= 0;
        g = game(2, -1, -1, 0);
        g.slack[0] = 1;
        go(g, 0, false);
        boolean held = !g.over && g.slack[0] == 0 && g.turn == 1;
        go(g, 1, false);
        ok(last && lone && held && g.over && g.winner == 1 && g.slack[1] == PairRace.SLACK - 1,
            "(3) 먼저 고른 쪽이 여유를 다 쓴 뒤에도 나중 쪽이 제 차례에 결승에 닿으면 그쪽이 이긴다. 한 바퀴 끝에 한쪽만 여유가 0 이면(시험이 여유를 고쳐 만든 자리) 그쪽이 진다");
        g = game(2, -1, -1, 1);
        turns = 0;
        while (!g.over && turns < 100) {
            go(g, g.turn, true);
            turns++;
        }
        ok(g.over && turns == PairRace.START && g.steps[1] == 0 && g.place(1) == 1 && g.place(0) == 2 && g.steps[0] == PairRace.START,
            "    결승까지 열 칸을 내리 맞히면 상대에게 차례가 가지 않고 이긴다 (" + turns + "번 고르기)");

        // ---- (4) a lane is the sixteen pictures three times over; the board is the sixteen once ----
        boolean lanes = true;
        for (int seed = 1; seed <= 100; seed++) {
            g = game(seed, Game.NORMAL, Game.NORMAL, -1);
            int[] onBoard = new int[PairRace.CELLS];
            for (int c = 0; c < PairRace.CELLS; c++) onBoard[g.board[c]]++;
            for (int s = 0; s < 2; s++) {
                int[] n = new int[PairRace.CELLS];
                for (int i = 0; i < g.lane[s].length; i++) n[g.lane[s][i]]++;
                for (int p = 0; p < PairRace.CELLS; p++) lanes &= n[p] == PairRace.COPIES && onBoard[p] == 1;
                lanes &= g.lane[s].length == PairRace.CELLS * PairRace.COPIES;
            }
        }
        g = game(1, -1, -1, 0);
        PairRace g2 = game(2, -1, -1, 0);
        boolean differ = false;
        for (int i = 0; i < 12; i++) differ |= g.lane[0][i] != g.lane[1][i] || g.lane[0][i] != g2.lane[0][i];
        ok(lanes && differ, "(4) 길은 그림 열여섯 가지 세 벌(48장)을 섞은 것이고 판에는 열여섯 가지가 한 장씩 있다 (시드 100개, 두 길 모두). 길은 사람마다, 판마다 다르다");

        // ---- out of time ----
        g = game(3, -1, Game.NORMAL, 0);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '8', Game.DOWN);
        int t = 0;
        while (g.phase == PairRace.P_PICK) {
            PlayCheck.turn(g);
            t++;
        }
        ok(t == PairRace.TURN_T && g.open == 10 && g.cur == 10, "    시간 초과: 고르는 데 10초(" + PairRace.TURN_T + "틱)이고, 다 되면 커서가 있는 칸이 열린다");

        // ---- the bot's memory ----
        g = game(4, -1, Game.HARD, 1);
        int target = cell(g, 1, true);
        boolean fresh = true;
        for (int c = 0; c < 12; c++) g.seen[c] = true; // twelve cells opened and forgotten: it goes for the four nobody has opened
        for (int i = 0; i < 200; i++) fresh &= g.choose(1) >= 12;
        g.mem[1][target] = g.board[target];
        boolean recalls = g.choose(1) == target;
        for (int c = 12; c < PairRace.CELLS; c++) g.seen[c] = true;
        for (int c = 0; c < PairRace.CELLS; c++) g.mem[1][c] = c < 8 ? (g.board[c] == g.ahead(1) ? -1 : g.board[c]) : -1;
        boolean lost = true;
        for (int i = 0; i < 200; i++) {
            int c = g.choose(1);
            lost &= c >= 8 || g.board[c] == g.ahead(1);
        }
        ok(fresh && recalls && lost, "    봇은 찾는 그림을 기억하면 그 칸을 열고, 모르면 아무도 안 열어 본 칸부터, 그런 칸이 없으면 잊어버린 칸을 연다 (기억하는 다른 그림의 칸은 안 연다)");
        int[] kept2 = new int[3];
        for (int level = 0; level < 3; level++) {
            for (int seed = 1; seed <= 200; seed++) {
                g = game(seed, -1, level, 0);
                g.pick(0, 0);
                if (g.mem[1][0] == g.board[0]) kept2[level]++;
            }
        }
        ok(Math.abs(kept2[0] - 100) < 25 && Math.abs(kept2[1] - 150) < 25 && kept2[2] > 180, "    봇이 열린 칸을 기억할 확률은 수준별 0.5, 0.75, 0.95 다: 200번 가운데 " + kept2[0] + ", " + kept2[1] + ", " + kept2[2] + "번");

        // ---- what the bot knows: nothing of a cell it has not seen opened ----
        int blind = 0, same = 0, moved = 0;
        for (int seed = 1; seed <= 100; seed++) {
            PairRace x = game(seed, -1, Game.NORMAL, 0), y = game(seed, -1, Game.NORMAL, 0);
            int w = cell(x, 0, false);
            x.pick(0, w); // the person opens a wrong cell, and it is the bot's turn
            y.pick(0, w);
            for (int i = 0; i < T; i++) {
                PlayCheck.turn(x);
                PlayCheck.turn(y);
            }
            // two cells the bot has not seen change places under the second game's covers
            int a = -1, b = -1;
            for (int c = 0; c < PairRace.CELLS; c++) {
                if (c == w || x.mem[1][c] >= 0) continue;
                if (a < 0) a = c;
                else b = c;
            }
            int p = y.board[a];
            y.board[a] = y.board[b];
            y.board[b] = p;
            blind++;
            boolean alike = painted(x).equals(painted(y));
            while (x.phase == PairRace.P_PICK) PlayCheck.turn(x);
            while (y.phase == PairRace.P_PICK) PlayCheck.turn(y);
            if (alike && x.open == y.open && x.turn == 1 && y.turn == 1) same++;
            if (x.open == a || x.open == b) moved++;
        }
        ok(blind == 100 && same == blind && moved > 0, "    정보 구조: 봇의 판단 입력과 그리기 상태에 숨은 값이 없다. 봇이 못 본 두 칸의 그림을 덮인 채 맞바꿔도 " + blind + "판 모두 봇이 여는 칸이 같고 화면도 글자와 칠까지 같다 (그 가운데 "
            + moved + "판은 바꾼 칸을 열었다). 봇은 열린 것을 본 칸의 기억(mem)만 읽는다");

        String line = series(Game.NORMAL, Game.NORMAL);
        ok(line.equals(series(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        // ---- who begins does not decide the round ----
        String[] alike = new String[3];
        String openers = "";
        boolean even = true;
        for (int level = 0; level < 3; level++) {
            alike[level] = series(level, level);
            int decided = 100 - drawn;
            even &= opener * 100 >= 35 * decided && opener * 100 <= 65 * decided && drawn <= DRAWS[level];
            openers += (level > 0 ? ", " : "") + Hub.LEVELS[level] + " " + opener + "승 " + (decided - opener) + "패 " + drawn + "무 " + opener * 100 / Math.max(1, decided) + "%";
        }
        ok(even, "    먼저 고른 쪽이 불리하지 않다: 같은 수준 봇끼리 100판에서 승패가 난 판 가운데 먼저 고른 쪽이 이긴 비율이 세 수준 모두 35 ~ 65% 이고, 비긴 판은 쉬움 " + DRAWS[0] + " · 보통 " + DRAWS[1] + " · 어려움 " + DRAWS[2]
            + "판을 넘지 않는다 (먼저 고른 쪽의 " + openers + ")");
        System.out.println("     " + alike[Game.EASY]);
        System.out.println("     " + alike[Game.HARD]);
        System.out.println("     " + series(Game.HARD, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    /**
     * The most rounds of 100 a level may draw in the line above. The share of the side that began is taken over
     * the rounds that were decided, so a rule that draws most rounds would keep that share and go unseen. Measured
     * 18, 10 and 1 (쉬움, 보통, 어려움); the room on top is two standard deviations of that many draws in 100
     * rounds (8, 6, 2), and no less than 5.
     */
    static final int[] DRAWS = {26, 16, 6};

    static final String PINNED = "보통 대 보통 100판: 47승 43패 10무 (먼저 고른 쪽이 이긴 판 34), 둘 다 여유를 다 써서 끝난 판 52, 한 판에 평균 28번 열어 48% 맞힘, 평균 67초 (가장 긴 판 109초)";
}
