/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 목표 수 만들기 (G36), the person against one bot. Sixteen cells in a 4x4 hide the numbers 1 ~ 12 and the
 * four signs (plus, minus, times, divide). All sixteen are shown for five seconds and then covered. A target
 * comes up: a natural number two of the numbers and a sign make. Whoever presses first has five seconds to
 * pick three cells in the order number, sign, number; the three are then turned over one after the other
 * and covered again. If they make the target that is a point. Wrong, late, or not number sign number: the
 * other side gets its chance, twenty seconds for three cells. First to seven points wins.
 *
 * Dividing counts only when it leaves nothing over, taking away only when one or more is left: that is
 * what value() says, and the targets are exactly the numbers value() can give (think() counts them, every
 * pair and sign). No target comes twice in a round.
 *
 * The bot never reads the board. It has a memory of its own (at): at the showing it remembers each cell
 * with a chance by level (RECALL), and every cell turned over for an answer it learns for good. For a
 * target it looks for a way to make it whose three cells it remembers; with one, it presses at a tick drawn
 * from its level's range (PRESS). Without one it presses GUESS_T later and guesses: the way it knows most
 * cells of, and for the rest cells it remembers nothing under.
 *
 * Where the plan (세부기획 문서의 G36 절) said nothing: a target nobody presses on is dropped after twenty
 * seconds; a round is twenty targets at the most (more points then wins, level is a draw), so that a round
 * between two who remember little still ends; the one answering may give the answer up with * instead of
 * waiting out the clock; # does what 5 does. A cell is 46 px, not 52: the target, the three picked and the
 * line of words have to fit above and under the board.
 */

import javax.microedition.lcdui.Graphics;

final class TargetNumber extends Game {
    static final int CELLS = 16, NUMS = 12, PLUS = 13, MINUS = 14, TIMES = 15, DIVIDE = 16, MOST = 132;
    static final int WIN = 7, TARGETS = 20;
    static final int SHOW_T = 50, RACE_T = 200, PICK_T = 50, CHANCE_T = 200, FLIP_T = 6, VERDICT_T = 14, REST_T = 15;
    /** Per level: the chance in a hundred that a bot remembers a cell from the showing. */
    static final int[] RECALL = {50, 75, 95};
    /** Per level: a bot that knows an answer presses at a tick drawn from [from, to). One that does not presses GUESS_T later. */
    static final int[][] PRESS = {{40, 90}, {28, 64}, {16, 40}};
    static final int GUESS_T = 50;
    /** A bot's picks: ticks to its first cell after pressing, between cells, and to its first cell when it is given the chance. */
    static final int BOT_FIRST_T = 8, BOT_NEXT_T = 6, BOT_CHANCE_T = 15;
    static final int P_MAKE = 0, P_SHOW = 1, P_PLAN = 2, P_RACE = 3, P_PICK = 4, P_FLIP = 5, P_REST = 6, P_END = 7;

    /** What is under each cell: 1 ~ 12, or a sign (PLUS ~ DIVIDE). */
    final int[] cell = new int[CELLS];
    /** The numbers this board can make, and the ones that have been a target this round. */
    final boolean[] can = new boolean[MOST + 1], used = new boolean[MOST + 1];
    int ncan, nused;
    /** Per seat: the cell a bot remembers each number and sign under, -1 where it remembers none. All a bot knows of the board. */
    final int[][] at = new int[2][DIVIDE + 1];
    /** Per seat: the three cells a bot will pick for this target, whether it remembers all three, and the tick it presses at. */
    final int[][] plan = new int[2][3];
    final boolean[] sure = new boolean[2];
    final int[] botPress = new int[2];
    final int[] points = new int[2], sel = new int[3];
    /**
     * The one answering (-1 = nobody yet) and whether this is the second side's chance; who pressed first and at
     * which tick of the race; how many cells are picked and how many of them are turned over; what they make
     * (0 = nothing: not number sign number, or a division or a taking away that does not count).
     */
    int phase, target, targets, elapsed, presser, first, firstAt, nsel, flipped, wait, cur, botPick, value;
    boolean chance, right;
    private int step, jobSeat;

    int id() {
        return 36;
    }

    int tags() {
        return tags(MEMORY, 0, BUNDLE2);
    }

    String name() {
        return "목표 수 만들기";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.SUB);
        g.fillRect(cx - 11, cy - 4, 7, 9);
        g.fillRect(cx + 5, cy - 4, 7, 9);
        g.setColor(tint());
        sign(g, PLUS, cx, cy, 3);
    }

    void begin() {
        for (int c = 0; c < CELLS; c++) cell[c] = c + 1;
        for (int i = CELLS - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = cell[i];
            cell[i] = cell[j];
            cell[j] = t;
        }
        for (int v = 0; v <= MOST; v++) can[v] = used[v] = false;
        for (int s = 0; s < 2; s++) {
            points[s] = botPress[s] = 0;
            sure[s] = false;
            for (int v = 0; v <= DIVIDE; v++) at[s][v] = -1;
            for (int i = 0; i < 3; i++) plan[s][i] = 0;
            for (int c = 0; bot[s] >= 0 && c < CELLS; c++) if (rnd.nextInt(100) < RECALL[bot[s]]) at[s][cell[c]] = c;
        }
        ncan = nused = target = targets = elapsed = nsel = flipped = wait = botPick = value = step = jobSeat = firstAt = 0;
        presser = first = -1;
        chance = right = false;
        cur = 5;
        phase = P_MAKE;
        busy = true;
    }

    /** What number, sign, number make: 0 when they are not that, when dividing leaves something over, or when taking away leaves less than one. */
    static int value(int a, int op, int b) {
        if (a < 1 || a > NUMS || b < 1 || b > NUMS) return 0;
        if (op == PLUS) return a + b;
        if (op == MINUS) return a > b ? a - b : 0;
        if (op == TIMES) return a * b;
        return op == DIVIDE && a % b == 0 ? a / b : 0;
    }

    /** The number that makes {@code t} after {@code a} and the sign, or 0 when no other number of the board does. */
    static int other(int a, int op, int t) {
        int b = op == PLUS ? t - a : op == MINUS ? a - t : op == TIMES ? (t % a == 0 ? t / a : 0) : a % t == 0 ? a / t : 0;
        return b != a && value(a, op, b) == t ? b : 0;
    }

    /**
     * What seat s will pick for the target, from what it remembers alone. Every way to make the target is looked
     * at, from a start drawn from the seed; the way it remembers most cells of is the one it takes. Where it does
     * not remember a cell it takes one it remembers nothing under.
     */
    private void plan(int s) {
        int start = rnd.nextInt(NUMS * 4), best = -1;
        int[] need = new int[3];
        for (int k = 0; k < NUMS * 4 && best < 3; k++) {
            int i = (start + k) % (NUMS * 4), a = 1 + i / 4, op = PLUS + i % 4, b = other(a, op, target);
            if (b == 0) continue;
            int known = (at[s][a] >= 0 ? 1 : 0) + (at[s][op] >= 0 ? 1 : 0) + (at[s][b] >= 0 ? 1 : 0);
            if (known <= best) continue;
            best = known;
            need[0] = a;
            need[1] = op;
            need[2] = b;
        }
        sure[s] = best == 3;
        boolean[] taken = new boolean[CELLS];
        for (int v = 1; v <= DIVIDE; v++) if (at[s][v] >= 0) taken[at[s][v]] = true;
        int blank = 0;
        for (int c = 0; c < CELLS; c++) if (!taken[c]) blank++;
        for (int i = 0; i < 3; i++) {
            int c = at[s][need[i]];
            if (c < 0) {
                int k = rnd.nextInt(blank--);
                for (c = 0; taken[c] || k-- > 0; c++) {}
                taken[c] = true;
            }
            plan[s][i] = c;
        }
    }

    /**
     * Two jobs. Before the showing: the numbers the board can make, one first number a call. Before a race, and
     * before a bot's chance: what each bot will pick, one bot a call.
     */
    boolean think() {
        if (phase == P_MAKE) {
            int a = ++step;
            for (int b = 1; b <= NUMS; b++) {
                for (int op = PLUS; a != b && op <= DIVIDE; op++) {
                    int v = value(a, op, b);
                    if (v == 0 || can[v]) continue;
                    can[v] = true;
                    ncan++;
                }
            }
            if (a < NUMS) return false;
            phase = P_SHOW;
            clock(SHOW_T);
            return true;
        }
        int s = jobSeat;
        if (bot[s] >= 0) {
            plan(s);
            if (!chance) botPress[s] = PRESS[bot[s]][0] + rnd.nextInt(PRESS[bot[s]][1] - PRESS[bot[s]][0]) + (sure[s] ? 0 : GUESS_T);
        }
        if (!chance && ++jobSeat < 2) return false;
        if (chance) {
            answer(CHANCE_T, BOT_CHANCE_T);
        } else {
            phase = P_RACE;
            clock(RACE_T);
        }
        return true;
    }

    /** The next target: one the board can make that has not come up this round. */
    private void next() {
        time = full = 0;
        if (points[0] >= WIN || points[1] >= WIN || targets == TARGETS || nused == ncan) {
            phase = P_END;
            over = true;
            return;
        }
        int k = rnd.nextInt(ncan - nused);
        for (target = 1; !can[target] || used[target] || k-- > 0; target++) {}
        used[target] = true;
        nused++;
        targets++;
        presser = first = -1;
        chance = right = false;
        nsel = flipped = elapsed = value = 0;
        phase = P_PLAN;
        jobSeat = 0;
        busy = true;
    }

    private void answer(int ticks, int botTicks) {
        phase = P_PICK;
        nsel = flipped = 0;
        clock(ticks);
        botPick = botTicks;
    }

    /** Seat s presses: the first to do so answers. */
    void press(int s) {
        if (phase != P_RACE) return;
        presser = first = s;
        firstAt = elapsed;
        answer(PICK_T, BOT_FIRST_T);
        sound(s == 0 ? Sound.TOGGLE : Sound.MOVE);
    }

    /** The one answering picks a cell. A cell already picked is refused. The third pick turns the three over. */
    boolean pick(int s, int c) {
        if (phase != P_PICK || s != presser || c < 0 || c >= CELLS) return false;
        for (int i = 0; i < nsel; i++) if (sel[i] == c) return false;
        sel[nsel++] = c;
        if (nsel < 3) return true;
        value = value(cell[sel[0]], cell[sel[1]], cell[sel[2]]);
        right = value == target;
        phase = P_FLIP;
        wait = FLIP_T;
        time = full = 0;
        return true;
    }

    /** The answer was wrong, late or given up: the other side's chance, or after that the next target. */
    void fail() {
        if (chance) {
            rest();
            return;
        }
        chance = true;
        presser = 1 - presser;
        nsel = flipped = 0;
        if (bot[presser] >= 0) {
            phase = P_PLAN; // it has just seen three cells: it looks again
            jobSeat = presser;
            time = full = 0;
            busy = true;
        } else {
            answer(CHANCE_T, 0);
        }
    }

    private void rest() {
        phase = P_REST;
        wait = REST_T;
        time = full = 0;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        boolean go = act == FIRE || code == '#';
        if (act == LEFT || act == RIGHT) {
            cur = cur / 4 * 4 + (cur % 4 + (act == LEFT ? 3 : 1)) % 4;
        } else if (act == UP || act == DOWN) {
            cur = (cur + (act == UP ? 12 : 4)) % CELLS;
        } else if (phase == P_RACE && go) {
            press(0);
        } else if (phase == P_PICK && presser == 0) {
            if (go) {
                sound(pick(0, cur) ? Sound.MOVE : Sound.BAD);
            } else if (code == '*') {
                sound(Sound.BAD);
                fail();
            }
        }
    }

    void tick() {
        if (phase == P_SHOW) {
            if (timeUp()) next();
        } else if (phase == P_RACE) {
            elapsed++;
            for (int i = 0; i < 2 && phase == P_RACE; i++) { // the two take turns at being asked first, for the tick both would press on
                int s = (targets + i) % 2;
                if (bot[s] >= 0 && botPress[s] == elapsed) press(s);
            }
            if (phase == P_RACE && timeUp()) rest();
        } else if (phase == P_PICK) {
            if (bot[presser] >= 0 && --botPick <= 0) {
                pick(presser, plan[presser][nsel]);
                botPick = BOT_NEXT_T;
            }
            if (phase == P_PICK && timeUp()) fail();
        } else if (phase == P_FLIP) {
            if (--wait > 0) return;
            if (flipped == 3) {
                if (right) rest();
                else fail();
                return;
            }
            int c = sel[flipped++];
            for (int s = 0; s < 2; s++) if (bot[s] >= 0) at[s][cell[c]] = c; // everyone sees it turned over
            wait = flipped < 3 ? FLIP_T : VERDICT_T;
            if (flipped < 3) return;
            if (right) points[presser]++;
            sound(!right ? Sound.BAD : presser == 0 ? Sound.GOOD : Sound.TOGGLE);
        } else if (phase == P_REST) {
            if (--wait == 0) next();
        }
    }

    // ---- result ----
    String round() {
        return Math.max(1, targets) + "/" + TARGETS;
    }

    int place(int seat) {
        return points[1 - seat] > points[seat] ? 2 : 1;
    }

    String note(int seat) {
        return points[seat] + "점";
    }

    int score() {
        return points[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    /** A sign within r of (cx, cy), in the colour set: drawn, so that it does not hang on the font having it. */
    static void sign(Graphics g, int op, int cx, int cy, int r) {
        if (op == TIMES) {
            for (int i = -r; i <= r; i++) {
                g.fillRect(cx + i - 1, cy + i - 1, 3, 3);
                g.fillRect(cx + i - 1, cy - i - 1, 3, 3);
            }
            return;
        }
        g.fillRect(cx - r, cy - 1, 2 * r + 1, 3);
        if (op == PLUS) g.fillRect(cx - 1, cy - r, 3, 2 * r + 1);
        if (op == DIVIDE) {
            g.fillRect(cx - 1, cy - r, 3, 3);
            g.fillRect(cx - 1, cy + r - 2, 3, 3);
        }
    }

    /** A cell: face down (with the place it has among the picked, 0 = none), or face up with what is under it. */
    private void cell(Graphics g, int x, int y, int cs, int v, int order) {
        int cx = x + (cs - 4) / 2, cy = y + (cs - 7) / 2;
        if (v == 0) {
            Ui.block(g, x, y, cs - 4, cs - 7, Ui.RAISED, Ui.LIP);
            if (order == 0) return;
            Ui.pill(g, cx - 8, cy - 8, 17, 17, Ui.ACCENT);
            g.setColor(Ui.INK);
            Arcade.bold(g, "" + order, cx, cy - lineH / 2, TC);
            return;
        }
        if (v > NUMS) Ui.block(g, x, y, cs - 4, cs - 7, tint(), Ui.KIND_LIP[kind() - 1]);
        else Ui.block(g, x, y, cs - 4, cs - 7, Ui.PAPER, Ui.PAPER_DIM);
        g.setColor(Ui.INK);
        if (v > NUMS) sign(g, v, cx, cy, cs / 6);
        else Arcade.large(g, "" + v, cx, cy - lineH / 2, TC);
    }

    private void chip(Graphics g, int seat, int x, int y) {
        if (presser == seat && phase >= P_PICK && phase <= P_REST) Ui.pill(g, x, y, 58, 28, Ui.RAISED);
        face(g, seat, x + 14, y + 14, 8);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, points[seat] + "점", x + 28, y + 8, TL);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int cs = 46, x0 = (w - 4 * cs) / 2 + 2, y0 = top + 36;
        boolean me = bot[0] < 0, showing = phase <= P_SHOW;
        chip(g, 0, 4, top + 2);
        chip(g, 1, w - 62, top + 2);
        Ui.pill(g, w / 2 - 50, top + 2, 100, 28, Ui.CARD);
        if (showing) {
            g.setColor(Ui.TEXT);
            g.drawString("자리를 외워요", w / 2, top + 10, TC);
        } else {
            g.setColor(Ui.SUB);
            g.drawString("목표", w / 2 - 40, top + 10, TL);
            g.setColor(Ui.ACCENT);
            Arcade.large(g, "" + target, w / 2 + 16, top + 10, TC);
        }
        for (int c = 0; c < CELLS; c++) {
            int x = x0 + c % 4 * cs, y = y0 + c / 4 * cs, order = 0;
            boolean up = phase == P_SHOW;
            for (int i = 0; i < nsel && phase >= P_PICK && phase <= P_FLIP; i++) {
                if (sel[i] != c) continue;
                order = i + 1;
                up = phase == P_FLIP && i < flipped;
            }
            cell(g, x, y, cs, up ? cell[c] : 0, order);
            if (me && c == cur && (phase == P_RACE || phase == P_PICK && presser == 0)) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 2, y - 2, cs, cs, 2);
            }
        }
        // the three picked, in order, and what they make once all three are turned over
        int y = y0 + 4 * cs + 3;
        for (int i = 0; i < 3 && phase >= P_PICK && phase <= P_FLIP; i++) {
            int x = w / 2 - 62 + i * 30;
            Ui.pill(g, x, y, 26, 17, i < nsel ? Ui.RAISED : Ui.CARD);
            if (phase != P_FLIP || i >= flipped) continue;
            int v = cell[sel[i]];
            g.setColor(Ui.TEXT);
            if (v > NUMS) sign(g, v, x + 13, y + 8, 4);
            else g.drawString("" + v, x + 13, y + 3, TC);
        }
        if (phase == P_FLIP && flipped == 3) {
            g.setColor(right ? GOOD : BAD);
            g.fillRect(w / 2 + 31, y + 5, 9, 2);
            g.fillRect(w / 2 + 31, y + 10, 9, 2);
            Arcade.bold(g, value > 0 ? "" + value : "?", w / 2 + 46, y + 3, TL);
        }
        String s;
        int color = Ui.SUB;
        if (showing) {
            s = "5초 뒤에 모두 덮여요";
        } else if (phase == P_END) {
            s = points[0] == points[1] ? "비겼어요" : who(points[0] > points[1] ? 0 : 1) + " 이겼어요";
            color = points[0] > points[1] ? GOOD : Ui.TEXT;
        } else if (phase == P_RACE || phase == P_PLAN && !chance) {
            s = me ? "5 를 먼저 눌러요" : "누가 먼저 누를까요";
            color = me ? Ui.ACCENT : Ui.SUB;
        } else if (phase == P_PICK && presser == 0 && me) {
            s = (chance ? "내 기회예요. " : "") + STEP[nsel] + (chance ? "" : "  * 그만두기");
            color = Ui.ACCENT;
        } else if (phase == P_PICK || phase == P_PLAN) {
            s = who(presser) + (chance ? " 기회를 얻었어요" : " 먼저 눌렀어요");
            color = Ui.TEXT;
        } else if (phase == P_FLIP && flipped < 3) {
            s = "하나씩 뒤집어요";
        } else if (phase == P_FLIP) {
            boolean mine = me && presser == 0;
            s = right ? (mine ? "맞아요. 1점이에요" : who(presser) + " 맞혔어요") : value == 0 ? "수, 기호, 수 순서가 아니에요" : "목표와 달라요";
            color = right ? (mine ? GOOD : Ui.TEXT) : BAD;
        } else {
            s = first < 0 ? "아무도 안 눌렀어요" : right ? who(presser) + " 1점을 얻었어요" : "아무도 못 맞혔어요";
        }
        status(g, s, w, bottom, color);
    }

    static final String[] STEP = {"5 첫째 수 고르기", "5 기호 고르기", "5 둘째 수 고르기"};

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "칸 열여섯 개 뒤에", "수 1 부터 12 와 기호 넷이 있어요", "수, 기호, 수 세 칸을 골라", "목표 수를 만들어요", "일곱 점을 먼저 얻으면 이겨요"},
            {"외우기", "처음 5초 동안 모두 보여 줘요", "그 뒤에는 덮여 있어요", "답으로 고른 세 칸은", "차례로 뒤집혔다가 다시 덮여요", "그때 본 자리도 외워 둬요"},
            {"먼저 누르기", "목표 수가 나오면", "5 를 먼저 누른 쪽이 답해요", "누른 뒤 5초 안에 세 칸을 골라요", "맞으면 1점이에요", "틀리거나 늦으면 상대 기회예요", "상대는 20초 안에 골라요"},
            {"셈", "더하기, 빼기, 곱하기, 나누기예요", "나누기는 나누어떨어져야 해요", "빼기는 1 이상 남아야 해요", "수, 기호, 수 순서가 아니면 틀려요", "같은 목표는 다시 안 나와요"},
            {"키와 시간", "2 4 6 8 로 칸을 옮겨요", "5 나 # 으로 누르고 골라요", "* 로 답을 그만둬요", "목표는 스무 번까지 나와요", "그때까지 일곱 점이 없으면", "점수가 많은 쪽이 이겨요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        cell(g, cx - 82, y + 2, 40, 3, 0);
        cell(g, cx - 42, y + 2, 40, PLUS, 0);
        cell(g, cx - 2, y + 2, 40, 4, 0);
        g.setColor(GOOD);
        g.fillRect(cx + 42, y + 14, 9, 2);
        g.fillRect(cx + 42, y + 19, 9, 2);
        Arcade.large(g, "7", cx + 64, y + 12, TC);
        return 40;
    }
}
