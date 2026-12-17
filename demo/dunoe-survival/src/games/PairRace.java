/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 그림 짝 달리기 (G35), the person against one bot. Sixteen different pictures lie face down in a 4x4. Each
 * side has a lane of its own: the sixteen pictures three times over, shuffled, laid from the front. A side
 * stands ten steps from the finish with eight steps of slack behind it. On its turn it opens the cell it
 * thinks hides the picture just ahead of it (both see what is opened; it covers again after a second).
 * Right: one step on, and it goes again. Wrong: its lane slides back one step (the finish is one further,
 * the slack one less, the picture ahead stays the one it was looking for) and the turn passes. Whoever
 * reaches the finish first wins.
 *
 * The slack is judged where a lap ends (a lap is a turn each: the side that began, then the other). The side
 * that began may use up its slack and the other still has its turn. At the end of that lap a side with no slack
 * left loses to one that has some; when neither has any, the side with fewer steps left to the finish wins, and
 * with as many steps left it is a draw. (Every turn ends on a miss, so in a round as played both run out on the
 * same lap: the rule is the second case. Judged on the spot instead, the side that began lost its eighth miss
 * one turn before the other could: of 100 rounds between 쉬움 bots it won one.)
 *
 * The bot keeps a memory of its own (mem): every cell that is opened, by either side, it remembers with a
 * chance by level (RECALL). Looking for a picture it does not remember, it opens a cell nobody has opened
 * yet, and only when there is none left one it has forgotten. It never reads the board.
 *
 * Where the plan (세부기획 문서의 G35 절) said nothing: who goes first is drawn from the seed, a pick has
 * ten seconds, and when they run out the cell under the cursor is opened (the least a turn can do: a turn
 * that could be sat out would let a side wait for the other to open the board for it). # opens as 5 does.
 */

import javax.microedition.lcdui.Graphics;

final class PairRace extends Game {
    static final int CELLS = 16, COPIES = 3, START = 10, SLACK = 8;
    static final int TURN_T = 100, SHOW_T = 10;
    /** Per level: the chance in a hundred that a bot remembers a cell it saw opened. */
    static final int[] RECALL = {50, 75, 95};
    /** Per level: a bot opens a cell after from + [0, spread) ticks. */
    static final int[][] BOT_T = {{12, 10}, {10, 8}, {8, 6}};
    static final int P_PICK = 0, P_SHOW = 1, P_END = 2;
    /** winner when both ran out of slack with as many steps left. */
    static final int DRAW = 2;

    /** The picture under each cell: the sixteen, once each. */
    final int[] board = new int[CELLS];
    /** Per seat: its lane from the front, how far along it is, the steps left to the finish and the slack left. */
    final int[][] lane = new int[2][CELLS * COPIES];
    final int[] pos = new int[2], steps = new int[2], slack = new int[2];
    /** Per seat: the picture a bot remembers under each cell, -1 where it remembers none. All a bot knows of the board. */
    final int[][] mem = new int[2][CELLS];
    /** Cells that have been opened at least once: everyone saw that. */
    final boolean[] seen = new boolean[CELLS];
    /** Who began the round, the cell that is open now (-1 = none), whether it was the right one, and who has won (-1 = nobody yet, DRAW = both). */
    int first, turn, phase, open, wait, cur, botAt, winner;
    boolean hit;

    int id() {
        return 35;
    }

    int tags() {
        return tags(MEMORY, 0, BUNDLE2);
    }

    String name() {
        return "그림 짝 달리기";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.SUB);
        g.fillRect(cx - 10, cy - 9, 9, 12);
        g.fillRect(cx + 1, cy - 9, 9, 12);
        g.setColor(Ui.INK);
        g.fillTriangle(cx - 6, cy - 6, cx - 9, cy, cx - 3, cy);
        g.fillTriangle(cx + 5, cy - 6, cx + 2, cy, cx + 8, cy);
        g.setColor(tint());
        g.fillRect(cx - 10, cy + 6, 14, 3);
        g.fillTriangle(cx + 4, cy + 3, cx + 4, cy + 11, cx + 10, cy + 7);
    }

    private void shuffle(int[] a) {
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
    }

    void begin() {
        for (int c = 0; c < CELLS; c++) {
            board[c] = c;
            seen[c] = false;
        }
        shuffle(board);
        for (int s = 0; s < 2; s++) {
            for (int i = 0; i < lane[s].length; i++) lane[s][i] = i % CELLS;
            shuffle(lane[s]);
            pos[s] = 0;
            steps[s] = START;
            slack[s] = SLACK;
            for (int c = 0; c < CELLS; c++) mem[s][c] = -1;
        }
        turn = first = rnd.nextInt(2);
        open = winner = -1;
        hit = false;
        cur = 5;
        startTurn();
    }

    private void startTurn() {
        phase = P_PICK;
        clock(TURN_T);
        if (bot[turn] >= 0) botAt = BOT_T[bot[turn]][0] + rnd.nextInt(BOT_T[bot[turn]][1]);
    }

    /** The picture just ahead of a seat: the one it is looking for. */
    int ahead(int seat) {
        return lane[seat][pos[seat]];
    }

    /**
     * What a bot opens, from what it remembers alone: the cell it remembers the picture under, else a cell nobody
     * has opened, else one it has forgotten.
     */
    int choose(int seat) {
        int want = ahead(seat), fresh = 0, lost = 0;
        for (int c = 0; c < CELLS; c++) {
            if (mem[seat][c] == want) return c;
            if (!seen[c]) fresh++;
            else if (mem[seat][c] < 0) lost++;
        }
        if (fresh + lost == 0) return rnd.nextInt(CELLS); // it remembers every cell and none is the one: cannot happen
        int k = rnd.nextInt(fresh > 0 ? fresh : lost);
        for (int c = 0; c < CELLS; c++) if ((fresh > 0 ? !seen[c] : mem[seat][c] < 0) && k-- == 0) return c;
        return 0;
    }

    /**
     * Seat opens a cell: right is a step on and another go, wrong slides its lane back a step and passes the turn.
     * A miss of the side that began second ends a lap, and there the slack is judged.
     */
    void pick(int seat, int cell) {
        if (phase != P_PICK || seat != turn || cell < 0 || cell >= CELLS) return;
        open = cell;
        seen[cell] = true;
        for (int s = 0; s < 2; s++) if (bot[s] >= 0 && rnd.nextInt(100) < RECALL[bot[s]]) mem[s][cell] = board[cell];
        hit = board[cell] == ahead(seat);
        if (hit) {
            pos[seat]++;
            if (--steps[seat] == 0) winner = seat;
        } else {
            steps[seat]++;
            slack[seat]--;
            if (seat != first && (slack[0] == 0 || slack[1] == 0)) {
                if (slack[0] != slack[1]) winner = slack[0] > 0 ? 0 : 1;
                else winner = steps[0] == steps[1] ? DRAW : steps[0] < steps[1] ? 0 : 1;
            }
        }
        phase = P_SHOW;
        wait = SHOW_T;
        time = full = 0;
        sound(hit ? Sound.GOOD : Sound.BAD);
        if (!hit && seat == 0) buzz(60);
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase != P_PICK || turn != 0) return;
        if (act == FIRE || code == '#') {
            pick(0, cur);
        } else if (act == LEFT || act == RIGHT) {
            cur = cur / 4 * 4 + (cur % 4 + (act == LEFT ? 3 : 1)) % 4;
            sound(Sound.MOVE);
        } else if (act == UP || act == DOWN) {
            cur = (cur + (act == UP ? 12 : 4)) % CELLS;
            sound(Sound.MOVE);
        }
    }

    void tick() {
        if (phase == P_PICK) {
            boolean up = timeUp();
            if (bot[turn] >= 0) {
                if (--botAt <= 0) pick(turn, choose(turn));
            } else if (up) {
                pick(turn, cur);
            }
        } else if (phase == P_SHOW) {
            if (--wait > 0) return;
            open = -1;
            if (winner >= 0) {
                phase = P_END;
                over = true;
                return;
            }
            if (!hit) turn = 1 - turn;
            startTurn();
        }
    }

    // ---- result ----
    int place(int seat) {
        return seat == winner || winner == DRAW ? 1 : 2;
    }

    String note(int seat) {
        return steps[seat] == 0 ? "결승 도착" : slack[seat] == 0 && slack[1 - seat] > 0 ? "여유 0칸" : "결승까지 " + steps[seat] + "칸";
    }

    int score() {
        return winner == 0 ? slack[0] : 0;
    }

    String scoreText(int v) {
        return "여유 " + v + "칸";
    }

    // ---- painting ----
    /**
     * One of the sixteen pictures, within r of (cx, cy), on a floor of colour {@code floor}. Each has an outline
     * of its own: the colour only helps.
     */
    static void pic(Graphics g, int p, int cx, int cy, int r, int floor) {
        int h = r / 2, t = Math.max(2, r / 3), d = 2 * r + 1;
        g.setColor(Ui.HUE[p % Ui.HUE.length]);
        switch (p) {
            case 0: // disc
                g.fillArc(cx - r, cy - r, d, d, 0, 360);
                break;
            case 1: // square
                g.fillRect(cx - r + 1, cy - r + 1, d - 2, d - 2);
                break;
            case 2: // triangle
                g.fillTriangle(cx, cy - r, cx - r, cy + r, cx + r, cy + r);
                break;
            case 3: // triangle, point down
                g.fillTriangle(cx - r, cy - r, cx + r, cy - r, cx, cy + r);
                break;
            case 4: // diamond
                g.fillTriangle(cx - r, cy, cx + r, cy, cx, cy - r);
                g.fillTriangle(cx - r, cy, cx + r, cy, cx, cy + r);
                break;
            case 5: // cross
                g.fillRect(cx - t, cy - r, 2 * t + 1, d);
                g.fillRect(cx - r, cy - t, d, 2 * t + 1);
                break;
            case 6: // ring
                g.fillArc(cx - r, cy - r, d, d, 0, 360);
                g.setColor(floor);
                g.fillArc(cx - h, cy - h, 2 * h + 1, 2 * h + 1, 0, 360);
                break;
            case 7: // three bars
                for (int i = -1; i <= 1; i++) g.fillRect(cx - r, cy + i * (r - t / 2) - t / 2, d, t);
                break;
            case 8: // six-pointed star
                g.fillTriangle(cx, cy - r, cx - r, cy + h, cx + r, cy + h);
                g.fillTriangle(cx, cy + r, cx - r, cy - h, cx + r, cy - h);
                break;
            case 9: // heart
                g.fillArc(cx - r, cy - r, r + 1, r + 1, 0, 360);
                g.fillArc(cx, cy - r, r + 1, r + 1, 0, 360);
                g.fillTriangle(cx - r, cy - h + 1, cx + r, cy - h + 1, cx, cy + r);
                break;
            case 10: // arrow
                g.fillRect(cx - r, cy - t, r, 2 * t + 1);
                g.fillTriangle(cx, cy - r, cx, cy + r, cx + r, cy);
                break;
            case 11: // house
                g.fillTriangle(cx, cy - r, cx - r, cy, cx + r, cy);
                g.fillRect(cx - r + t, cy, d - 2 * t, r);
                break;
            case 12: // hammer
                g.fillRect(cx - r, cy - r, d, 2 * t);
                g.fillRect(cx - t, cy - r, 2 * t + 1, d);
                break;
            case 13: // hourglass
                g.fillTriangle(cx - r, cy - r, cx + r, cy - r, cx, cy);
                g.fillTriangle(cx - r, cy + r, cx + r, cy + r, cx, cy);
                break;
            case 14: // four dots
                for (int i = 0; i < 4; i++) g.fillArc(cx - r + (i % 2) * (r + 1), cy - r + (i / 2) * (r + 1), r, r, 0, 360);
                break;
            default: // stairs
                for (int i = 0; i < 3; i++) g.fillRect(cx - r + i * (d / 3), cy + r - (i + 1) * (d / 3), d / 3, (i + 1) * (d / 3));
                break;
        }
    }

    /** A seat's lane: its face, the three pictures ahead (the first is the one it is looking for), and how far it has to go. */
    private void strip(Graphics g, int seat, int y, int w) {
        boolean mine = phase != P_END && turn == seat;
        Ui.pill(g, 4, y, w - 8, 40, mine ? Ui.RAISED : Ui.CARD);
        face(g, seat, 20, y + 20, 9);
        for (int i = 0; i < 3 && i < steps[seat]; i++) {
            int x = 38 + i * 30;
            if (i == 0) Ui.pill(g, x - 2, y + 4, 30, 32, mine ? Ui.ACCENT : Ui.LINE);
            Ui.pill(g, x, y + 6, 26, 28, Ui.BG);
            pic(g, lane[seat][pos[seat] + i], x + 13, y + 20, 8, Ui.BG);
        }
        g.setColor(Ui.TEXT);
        if (steps[seat] == 0) Arcade.bold(g, "결승 도착", w - 10, y + 7, TR);
        else g.drawString("결승까지 " + steps[seat] + "칸", w - 10, y + 7, TR);
        g.setColor(slack[seat] <= 2 ? BAD : Ui.SUB);
        g.drawString("여유 " + slack[seat] + "칸", w - 10, y + 9 + lineH, TR);
    }

    private void cell(Graphics g, int x, int y, int cs, int picture, int rim) {
        if (picture < 0) {
            Ui.block(g, x, y, cs - 4, cs - 7, Ui.RAISED, Ui.LIP);
            return;
        }
        Ui.pill(g, x - 1, y - 1, cs - 2, cs - 2, rim);
        Ui.pill(g, x + 2, y + 2, cs - 8, cs - 8, Ui.BG);
        pic(g, picture, x + cs / 2 - 2, y + cs / 2 - 2, cs / 2 - 8, Ui.BG);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int cs = 38, x0 = (w - 4 * cs) / 2 + 2, y0 = top + 47;
        boolean me = bot[0] < 0, picking = me && phase == P_PICK && turn == 0;
        strip(g, 1, top + 2, w);
        for (int c = 0; c < CELLS; c++) {
            int x = x0 + c % 4 * cs, y = y0 + c / 4 * cs;
            cell(g, x, y, cs, c == open ? board[c] : -1, hit ? GOOD : BAD);
            if (picking && c == cur) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 2, y - 2, cs, cs, 2);
            }
        }
        strip(g, 0, top + 202, w);
        String s;
        int color = Ui.SUB;
        if (phase == P_END) {
            if (winner == DRAW) s = "남은 칸이 같아 비겼어요";
            else if (steps[winner] == 0) s = who(winner) + " 결승에 닿았어요";
            else s = slack[winner] > 0 ? who(1 - winner) + " 여유를 다 썼어요" : who(winner) + " 결승에 더 가까워요";
            color = winner == 0 ? GOOD : Ui.TEXT;
        } else if (phase == P_SHOW) {
            boolean mine = me && turn == 0;
            s = hit ? (mine ? "맞아요. 한 칸 나아가요" : who(turn) + " 맞혔어요") : (mine ? "틀렸어요. 길이 한 칸 밀려요" : who(turn) + " 틀렸어요");
            color = !mine ? Ui.TEXT : hit ? GOOD : BAD;
        } else if (picking) {
            s = slack[1] == 0 ? "마지막 차례예요. 5 로 열어요" : "2 4 6 8 옮기고 5 로 열어요";
            color = Ui.ACCENT;
        } else {
            s = slack[1 - turn] == 0 ? "상대의 마지막 차례예요" : "상대가 고르고 있어요";
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "그림 열여섯 장이 엎어져 있어요", "내 길 맨 앞 그림과 같은 그림을", "판에서 찾아 열어요", "맞으면 한 칸 나아가고", "이어서 또 열어요"},
            {"틀리면", "길이 한 칸 뒤로 밀려요", "결승이 한 칸 멀어지고", "여유가 한 칸 줄어요", "찾던 그림은 그대로 남고", "차례가 넘어가요"},
            {"이기는 법", "결승까지 열 칸이에요", "먼저 닿으면 이겨요", "여유는 여덟 칸이에요", "한 바퀴 끝에 여유가 0 이면 져요"},
            {"여유를 다 쓰면", "먼저 한 쪽이 여유를 다 써도", "나중 쪽이 제 차례를 마저 해요", "둘 다 0 이면", "결승까지 남은 칸이 적은 쪽이 이겨요", "남은 칸도 같으면 비겨요"},
            {"기억하기", "연 그림은 둘 다 봐요", "1초 뒤에 다시 덮여요", "상대가 연 그림도 외워 둬요", "길에는 그림 열여섯 가지가", "세 번씩 섞여 있어요"},
            {"키와 시간", "2 4 6 8 로 칸을 옮겨요", "5 나 # 으로 열어요", "한 번 고르는 데 10초예요", "시간이 다 되면", "커서가 있는 칸이 열려요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        // The picture ahead on the lane, and the board with that one found.
        Ui.pill(g, cx - 92, y + 5, 30, 32, Ui.ACCENT);
        Ui.pill(g, cx - 90, y + 7, 26, 28, Ui.BG);
        pic(g, 8, cx - 77, y + 21, 8, Ui.BG);
        g.setColor(Ui.SUB);
        g.fillTriangle(cx - 52, y + 15, cx - 52, y + 27, cx - 44, y + 21);
        for (int i = 0; i < 3; i++) cell(g, cx - 30 + i * 40, y + 3, 38, i == 1 ? 8 : -1, GOOD);
        return 40;
    }
}
