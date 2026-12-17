/*
 * 그림 짝 달리기 (G35): the rules the plan lists, checked on the game itself, what the bot can and cannot
 * know of the board, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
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
        if (first >= 0) g.turn = first;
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
        for (int i = 0; i < T; i++) g.turn();
    }

    static String painted(PairRace g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String series(int me, int rival) {
        int win = 0, fell = 0, picks = 0, hits = 0, ticks = 0, longest = 0, opener = 0;
        for (int seed = 1; seed <= 100; seed++) {
            PairRace g = game(seed, me, rival, -1);
            int t = 0, began = g.turn;
            while (!g.over) {
                int before = g.phase;
                g.turn();
                t++;
                if (before == PairRace.P_PICK && g.phase == PairRace.P_SHOW) {
                    picks++;
                    if (g.hit) hits++;
                }
            }
            if (g.place(0) == 1) win++;
            if (g.place(began) == 1) opener++;
            if (g.slack[0] == 0 || g.slack[1] == 0) fell++;
            ticks += t;
            longest = Math.max(longest, t);
        }
        return Hub.LEVELS[me] + " 대 " + Hub.LEVELS[rival] + " 100판: " + win + "승 " + (100 - win) + "패 (먼저 고른 쪽이 이긴 판 " + opener + "), 여유가 바닥나 끝난 판 " + fell + ", 한 판에 평균 " + picks / 100 + "번 열어 "
            + hits * 100 / picks + "% 맞힘, 평균 " + ticks / 1000 + "초 (가장 긴 판 " + longest / 10 + "초)";
    }

    public static void main(String[] args) {
        // ---- (1) right: a step on, and the same side goes again ----
        PairRace g = game(1, -1, -1, 0);
        int was = g.ahead(0);
        g.pick(0, cell(g, 0, true));
        boolean on = g.hit && g.steps[0] == PairRace.START - 1 && g.slack[0] == PairRace.SLACK && g.pos[0] == 1 && g.open >= 0 && g.board[g.open] == was;
        for (int i = 0; i < T - 1; i++) g.turn();
        boolean shown = g.phase == PairRace.P_SHOW && g.open >= 0;
        g.turn();
        ok(on && shown && g.phase == PairRace.P_PICK && g.turn == 0 && g.open < 0,
            "(1) 맞히면 한 칸 나아가고(결승까지 10 → 9칸, 여유 그대로) 연 칸이 1초(" + T + "틱) 보였다 덮인 뒤 같은 쪽이 이어서 고른다");

        // ---- (2) wrong: the finish one further, the slack one less, the turn passes ---- (5) the picture stays
        int want = g.ahead(0);
        g.pick(0, cell(g, 0, false));
        boolean slid = !g.hit && g.steps[0] == PairRace.START && g.slack[0] == PairRace.SLACK - 1 && g.pos[0] == 1;
        for (int i = 0; i < T; i++) g.turn();
        ok(slid && g.phase == PairRace.P_PICK && g.turn == 1, "(2) 틀리면 결승이 한 칸 멀어지고(9 → 10칸) 여유가 한 칸 줄고(8 → 7칸) 차례가 넘어간다");
        boolean kept = g.ahead(0) == want;
        go(g, 1, false);
        ok(kept && g.turn == 0 && g.ahead(0) == want && g.lane[0][g.pos[0]] == want, "(5) 틀린 그림은 그대로 남는다: 상대 차례가 지나고 돌아온 내 차례에도 찾는 그림이 같다");
        g.pick(1, cell(g, 1, true));
        ok(g.phase == PairRace.P_PICK && g.steps[1] == PairRace.START + 1, "    제 차례가 아닌 쪽이 고르면 아무 일도 없다");

        // ---- (3) no slack left: that side loses ---- and ten steps: that side wins
        g = game(2, -1, -1, 0);
        int turns = 0;
        while (!g.over && turns < 100) {
            go(g, g.turn, false);
            turns++;
        }
        ok(g.over && turns == 2 * PairRace.SLACK - 1 && g.slack[0] == 0 && g.slack[1] == 1 && g.place(0) == 2 && g.place(1) == 1 && g.steps[0] == PairRace.START + PairRace.SLACK,
            "(3) 여유 여덟 칸을 다 쓰면 진다: 둘이 번갈아 틀리기만 하면 먼저 고른 쪽이 여덟 번째 틀린 순간(" + turns + "번째 고르기) 지고 상대가 1등이다");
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
        g.key('6', Game.RIGHT);
        g.key('8', Game.DOWN);
        int t = 0;
        while (g.phase == PairRace.P_PICK) {
            g.turn();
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
                x.turn();
                y.turn();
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
            while (x.phase == PairRace.P_PICK) x.turn();
            while (y.phase == PairRace.P_PICK) y.turn();
            if (alike && x.open == y.open && x.turn == 1 && y.turn == 1) same++;
            if (x.open == a || x.open == b) moved++;
        }
        ok(blind == 100 && same == blind && moved > 0, "    정보 구조: 봇의 판단 입력과 그리기 상태에 숨은 값이 없다. 봇이 못 본 두 칸의 그림을 덮인 채 맞바꿔도 " + blind + "판 모두 봇이 여는 칸이 같고 화면도 글자와 칠까지 같다 (그 가운데 "
            + moved + "판은 바꾼 칸을 열었다). 봇은 열린 것을 본 칸의 기억(mem)만 읽는다");

        String line = series(Game.NORMAL, Game.NORMAL);
        ok(line.equals(series(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.HARD, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "보통 대 보통 100판: 50승 50패 (먼저 고른 쪽이 이긴 판 19), 여유가 바닥나 끝난 판 67, 한 판에 평균 25번 열어 43% 맞힘, 평균 59초 (가장 긴 판 103초)";
}
