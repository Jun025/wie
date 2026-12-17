/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 열까 넘길까 (G50), the person and six bots. Everyone builds a sum of ten cells out of a pile of twenty cards of
 * its own, and the biggest value wins. A pile is the numbers 0 ~ 9 and ten signs (three plus, two minus, three
 * times, two divided-by); before it is shuffled its owner swaps four of its cards for one of three packs, and the
 * four cards put in have a dot on their backs, so where they lie in the pile shows:
 *   큰 수 묶음    0 1 2 3 out, 7 8 9 9 in
 *   곱하기 묶음  two minus and two divided-by out, two times and two plus in
 *   안전 묶음    0, two divided-by and a minus out, 1 5 and two plus in
 * (The packs are ours: the plan of the game, 세부기획 문서의 G50 절, names three and leaves what is in them open.)
 *
 * The pile is shuffled by the seed and laid out backs up; its owner may have it shuffled again, three times at the
 * most. Then, from the top, one card at a time and without seeing its face: open it (it goes into the sum) or pass
 * (it is thrown away face up). The cells fill from the equals sign leftwards, so the first card opened is the
 * rightmost. Ten passes is all there are: once the cards left are as many as the cells left, every card is opened.
 *
 * The reading is Formula's: of numbers side by side, or signs side by side, only the leftmost counts; a sign at
 * the end is dropped; a sign at the start gets a 0 before it; times and divided-by go first, exactly (5 ÷ 2 is five
 * halves). A sum that divides by zero or comes out below zero is worth 0.
 *
 * What is hidden is the order of a pile: the face of its top card until that card is opened or thrown away. A bot
 * reads of its top card the back only (opens(): the counts of what is left in its pile by kind and back, and the
 * kind of its leftmost cell), and nothing at all of another seat's pile or sum: those are shown when everyone is
 * done, seat by seat. 쉬움 passes at random. 보통 opens when the kind the next cell wants (a number first and
 * after a sign, a sign after a number) is at least as likely under that back as not, and takes 큰 수 묶음.
 * 어려움 does the same, keeps the last cell for a number (a sign at the far left gets a 0 before it), has its pile
 * shuffled again while the put-in cards lie badly (side by side, or a sign on top), and takes 곱하기 묶음, the pack
 * that did best over the bots' rounds (../../test/OpenOrPassCheck prints the numbers). Which ten of the twenty
 * cards to open is all there is to decide, and blind: the best that can be done by the backs gets about seven of
 * the ten cells to count, so the levels differ more by their packs than by how they pass.
 */

import javax.microedition.lcdui.Graphics;

final class OpenOrPass extends Game {
    static final int P = 7, N = 20, CELLS = 10, SHUFFLES = 3;
    static final int ADD = Formula.ADD, SUB = Formula.SUB, MUL = Formula.MUL, DIV = Formula.DIV;
    static final int BIG = 0, TIMES = 1, SAFE = 2;
    static final String[] PACK = {"큰 수 묶음", "곱하기 묶음", "안전 묶음"};
    static final int[] BASE = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, ADD, ADD, ADD, SUB, SUB, MUL, MUL, MUL, DIV, DIV};
    static final int[][] OUT = {{0, 1, 2, 3}, {SUB, SUB, DIV, DIV}, {0, DIV, DIV, SUB}}, IN = {{7, 8, 9, 9}, {MUL, MUL, ADD, ADD}, {1, 5, ADD, ADD}};
    /** A card is its tile, and this bit if it was put in with a pack (its back has a dot). */
    static final int PUT = 16;
    /** The pack a bot takes by level (쉬움 takes any). */
    static final int[] BOT_PACK = {-1, BIG, TIMES};
    static final int P_PACK = 0, P_SHUFFLE = 1, P_PLAY = 2, P_OPEN = 3, P_SHOW = 4, P_END = 5;
    static final int PACK_T = 150, SHUFFLE_T = 150, CARD_T = 80, BEAT = 5, BOT_T = 4, SHOW_T = 30;
    static final int ZERO_DIV = 1, BELOW = 2;
    private static final int[] ROW = new int[CELLS], READ = new int[CELLS + 1];

    final Table table = new Table(P);
    /** Per seat: its pack (-1 = not chosen), how far down its pile it is, its cells and passes so far, the times it shuffled again. */
    final int[] pack = new int[P], top = new int[P], nc = new int[P], np = new int[P], again = new int[P];
    /** Per seat: its pile from the top, the tiles it opened in the order it opened them, the last tile it threw away (-1 = none). */
    final int[][] pile = new int[P][N], cell = new int[P][CELLS];
    final int[] thrown = new int[P];
    /** Per seat: what is left in its pile, by kind and back: numbers, numbers put in, signs, signs put in. */
    final int[][] left = new int[P][4];
    /** Per seat: the value of its sum (lowest terms) and why it is 0 if a rule made it so; what the score board shows (0 until opened). */
    final long[] vn = new long[P], vd = new long[P];
    final int[] why = new int[P], shown = new int[P];
    int phase, cur, beat, step, wait;
    /** For the checks: the pack seat 0 takes when a bot sits there (-1 = its level's). begin() leaves it alone. */
    int preset = -1;

    int id() {
        return 50;
    }

    int tags() {
        return tags(CALC, 0, BUNDLE2);
    }

    String name() {
        return "열까 넘길까";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        back(g, cx - 10, cy - 8, 9, 15, false);
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx + 1, cy - 8, 10, 15, 4, 4);
        g.setColor(Ui.INK);
        Formula.tile(g, ADD, cx + 6, cy, lineH);
    }

    // ---- the pile ----
    /** The twenty cards of a pile with {@code p} swapped in, unshuffled. */
    static void cards(int p, int[] to) {
        System.arraycopy(BASE, 0, to, 0, N);
        for (int k = 0; k < 4; k++) {
            for (int i = 0; i < N; i++) {
                if (to[i] != OUT[p][k]) continue;
                to[i] = IN[p][k] | PUT;
                break;
            }
        }
    }

    private static int kind(int card) {
        return (Formula.sign(card & 15) ? 2 : 0) + (card >> 4);
    }

    private void shuffle(int s) {
        int[] c = pile[s];
        for (int i = N - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = c[i];
            c[i] = c[j];
            c[j] = t;
        }
    }

    /** Seat s takes pack p: its pile is made and shuffled. */
    private void deal(int s, int p) {
        pack[s] = p;
        cards(p, pile[s]);
        for (int k = 0; k < 4; k++) left[s][k] = 0;
        for (int i = 0; i < N; i++) left[s][kind(pile[s][i])]++;
        shuffle(s);
    }

    /** Whether the put-in cards of seat s's pile lie badly: they are all of one kind, and two lie side by side or, being signs, one is on top. */
    boolean badly(int s) {
        if (pack[s] == SAFE) return false;
        int[] c = pile[s];
        if (pack[s] == TIMES && c[0] >= PUT) return true;
        for (int i = 1; i < N; i++) if (c[i] >= PUT && c[i - 1] >= PUT) return true;
        return false;
    }

    void begin() {
        table.clear();
        for (int s = 0; s < P; s++) {
            pack[s] = thrown[s] = -1;
            top[s] = nc[s] = np[s] = again[s] = why[s] = shown[s] = 0;
            vn[s] = 0;
            vd[s] = 1;
            for (int i = 0; i < N; i++) pile[s][i] = 0;
            for (int i = 0; i < CELLS; i++) cell[s][i] = 0;
            for (int k = 0; k < 4; k++) left[s][k] = 0;
            table.say(s, "0칸");
        }
        cur = SAFE;
        beat = step = wait = 0;
        for (int s = 0; s < P; s++) { // the bots: a pack, the shuffle, and 어려움 again while the put-in cards lie badly
            if (bot[s] < 0) continue;
            deal(s, s == 0 && preset >= 0 ? preset : bot[s] == EASY ? rnd.nextInt(1000) % 3 : BOT_PACK[bot[s]]);
            while (bot[s] == HARD && again[s] < SHUFFLES && badly(s)) {
                again[s]++;
                shuffle(s);
            }
        }
        if (bot[0] < 0) {
            phase = P_PACK;
            clock(PACK_T);
        } else {
            phase = P_PLAY;
        }
    }

    // ---- a card ----
    /** Whether seat s has no pass left: the cards left are as many as the cells left. */
    boolean must(int s) {
        return N - top[s] <= CELLS - nc[s];
    }

    /**
     * Whether bot s opens its top card. Of that card it reads the back alone; the rest is its own pile's counts
     * and the kind of its leftmost cell.
     */
    boolean opens(int s) {
        if (must(s)) return true;
        if (bot[s] == EASY) return rnd.nextInt(1000) < 500;
        int back = pile[s][top[s]] >> 4;
        boolean sign = nc[s] > 0 && !Formula.sign(cell[s][nc[s] - 1]); // after a number a sign, else a number
        if (bot[s] == HARD && nc[s] == CELLS - 1) sign = false; // the last cell is the far left: a sign there gets a 0 before it
        int good = left[s][(sign ? 2 : 0) + back], all = left[s][back] + left[s][2 + back];
        return 2 * good >= all;
    }

    /** Seat s's top card: into its sum, or thrown away. */
    void take(int s, boolean open) {
        if (phase != P_PLAY || nc[s] == CELLS || !open && must(s)) return;
        int card = pile[s][top[s]++];
        left[s][kind(card)]--;
        if (open) {
            cell[s][nc[s]++] = card & 15;
            table.say(s, nc[s] + "칸");
            if (bot[s] < 0 || nc[s] == CELLS) reckon(s);
            if (nc[s] == CELLS) table.rumour(who(s) + " 열 칸을 다 채웠어요");
        } else {
            np[s]++;
            thrown[s] = card & 15;
        }
        if (bot[s] >= 0) return;
        sound(open ? Sound.MOVE : Sound.TOGGLE);
        time = full = 0;
        if (nc[s] < CELLS) arm();
    }

    /** The person's next card: the clock, or a beat before a card that has to be opened opens. */
    private void arm() {
        if (must(0)) beat = BEAT;
        else clock(CARD_T);
    }

    /** Seat s's cells as they stand, left to right, into {@code to}: the card opened last is the leftmost. */
    int row(int s, int[] to) {
        for (int i = 0; i < nc[s]; i++) to[i] = cell[s][nc[s] - 1 - i];
        return nc[s];
    }

    /** The value of seat s's sum so far. Dividing by zero, or a value below zero, is 0. */
    void reckon(int s) {
        int m = Formula.squeeze(ROW, row(s, ROW), READ);
        why[s] = !Formula.value(READ, m) ? ZERO_DIV : Formula.num < 0 ? BELOW : 0;
        vn[s] = why[s] == 0 ? Formula.num : 0;
        vd[s] = why[s] == 0 ? Formula.den : 1;
    }

    int whole(int s) {
        return (int) (vn[s] / vd[s]);
    }

    private void choose(int p) {
        deal(0, p);
        phase = P_SHUFFLE;
        clock(SHUFFLE_T);
        sound(Sound.MOVE);
    }

    private void play() {
        phase = P_PLAY;
        time = full = 0;
        arm();
        sound(Sound.START);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (code == '#' && table.scores) code = '*'; // the board says # shuts it: so it does, and that # is not a pass
        if (code == '*' && !table.all && (table.scores || phase != P_SHUFFLE)) {
            table.scores = !table.scores;
            return;
        }
        if (code != '#' && code != '*' && table.key(code)) return;
        if (table.scores || table.all) return;
        if (phase == P_PACK) {
            if (act == UP || act == DOWN) {
                cur = (cur + (act == UP ? 2 : 1)) % 3;
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                choose(cur);
            }
        } else if (phase == P_SHUFFLE) {
            if (code == '*' && again[0] < SHUFFLES) {
                again[0]++;
                shuffle(0);
                sound(Sound.TOGGLE);
            } else if (act == FIRE) {
                play();
            }
        } else if (phase == P_PLAY) {
            if (act == FIRE) take(0, true);
            else if (code == '#') take(0, false);
        }
    }

    void tick() {
        if (phase == P_PACK) {
            if (timeUp()) choose(SAFE);
        } else if (phase == P_SHUFFLE) {
            if (timeUp()) play();
        } else if (phase == P_PLAY) {
            if (bot[0] < 0 && nc[0] < CELLS && (must(0) ? --beat <= 0 : timeUp())) take(0, true); // out of time, or no pass left: it is opened
            if (++step >= BOT_T) {
                step = 0;
                for (int s = 0; s < P; s++) if (bot[s] >= 0 && nc[s] < CELLS) take(s, opens(s));
            }
            boolean done = true;
            for (int s = 0; s < P; s++) done &= nc[s] == CELLS;
            if (!done) return;
            for (int s = 0; s < P; s++) table.seal(s, true);
            table.open();
            time = full = wait = 0;
            phase = P_OPEN;
        } else if (phase == P_OPEN) {
            if ((wait++ & 1) != 0) return; // a seat every four ticks
            int was = table.opened();
            boolean last = table.opening();
            for (int s = was; s < table.opened(); s++) {
                shown[s] = whole(s);
                table.say(s, "" + shown[s]);
                if (s == 0) sound(place(0) == 1 ? Sound.GOOD : Sound.MOVE);
            }
            if (last) {
                table.shut();
                phase = P_SHOW;
                wait = SHOW_T;
            }
        } else if (phase == P_SHOW && --wait == 0) {
            phase = P_END;
            over = true;
        }
    }

    String round() {
        return nc[0] + "/" + CELLS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (Formula.compare(vn[s], vd[s], vn[seat], vd[seat]) > 0) p++;
        return p;
    }

    private String value(int s) {
        return why[s] == ZERO_DIV ? "0 으로 나눠서 0" : why[s] == BELOW ? "0 보다 작아서 0" : "값 " + Formula.text(vn[s], vd[s]);
    }

    String note(int seat) {
        return value(seat);
    }

    int score() {
        return whole(0);
    }

    String scoreText(int v) {
        return "값 " + v;
    }

    // ---- painting ----
    /** A card from its back: one that was put in with a pack is light and has a dot, the others are the game's colour. */
    private static void back(Graphics g, int x, int y, int w, int h, boolean put) {
        g.setColor(put ? Ui.PAPER_DIM : Ui.KIND_LIP[CALC - 1]);
        g.fillRoundRect(x - 1, y - 1, w + 2, h + 2, 4, 4);
        g.setColor(put ? Ui.PAPER : Ui.KIND[CALC - 1]);
        g.fillRoundRect(x, y, w, h, 4, 4);
        if (!put) return;
        g.setColor(Ui.INK);
        g.fillRect(x + w / 2 - 1, y + h / 2 - 1, 3, 3);
    }

    /** A card from its face; one the reading passes over is dimmer. */
    private void face(Graphics g, int x, int y, int w, int h, int tile, boolean counts) {
        g.setColor(Ui.SUB);
        g.fillRoundRect(x - 1, y - 1, w + 2, h + 2, 4, 4);
        g.setColor(counts ? Ui.PAPER : Ui.PAPER_DIM);
        g.fillRoundRect(x, y, w, h, 4, 4);
        g.setColor(Ui.INK);
        Formula.tile(g, tile, x + w / 2, y + h / 2, lineH);
    }

    /** A pack as tiles: the four that go out, then the four that come in. */
    private void swap(Graphics g, int p, int x, int y) {
        for (int k = 0; k < 4; k++) face(g, x + k * 16, y, 13, 14, OUT[p][k], false);
        g.setColor(Ui.SUB);
        g.drawString("대신", x + 80, y + 1, TC);
        for (int k = 0; k < 4; k++) face(g, x + 98 + k * 16, y, 13, 14, IN[p][k], true);
    }

    private void pileRow(Graphics g, int y) {
        for (int i = top[0]; i < N; i++) {
            boolean next = i == top[0] && phase == P_PLAY;
            if (next) {
                g.setColor(Ui.ACCENT);
                g.fillRoundRect(8 + i * 11, y - 4, 13, 18, 4, 4);
            }
            back(g, 10 + i * 11, next ? y - 2 : y, 9, 14, pile[0][i] >= PUT);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && phase == P_PLAY && nc[0] < CELLS;
        table.paint(g, top);
        int y = Table.boardTop(top), my = Table.mineTop(bottom);
        if (phase == P_PACK) {
            g.setColor(Ui.TEXT);
            g.drawString("바꿔 넣을 묶음을 골라요", w / 2, y + 3, TC);
            for (int p = 0; p < 3; p++) {
                int ry = y + 18 + p * 36;
                Ui.pill(g, 6, ry, w - 12, 33, p == cur ? Ui.RAISED : Ui.CARD);
                g.setColor(p == cur ? Ui.ACCENT : Ui.TEXT);
                Arcade.bold(g, PACK[p], 14, ry + 3, TL);
                swap(g, p, 70, ry + 16);
            }
        } else if (phase == P_SHUFFLE) {
            g.setColor(Ui.TEXT);
            g.drawString("카드 스무 장을 섞었어요", w / 2, y + 8, TC);
            pileRow(g, y + 34);
            g.setColor(Ui.SUB);
            g.drawString("점이 있는 카드가 바꿔 넣은 카드예요", w / 2, y + 60, TC);
            g.drawString("맨 왼쪽 카드부터 나와요", w / 2, y + 74, TC);
            g.setColor(again[0] < SHUFFLES ? Ui.TEXT : Ui.SUB);
            g.drawString("다시 섞기 " + (SHUFFLES - again[0]) + "번 남았어요", w / 2, y + 96, TC);
        } else {
            g.setColor(Ui.SUB);
            g.drawString("남은 숫자 " + (left[0][0] + left[0][1]) + "장 기호 " + (left[0][2] + left[0][3]) + "장", 8, y + 3, TL);
            g.drawString("넘기기 " + np[0] + "/" + (N - CELLS), w - 8, y + 3, TR);
            pileRow(g, y + 20);
            int n = row(0, ROW);
            for (int i = 0; i < CELLS; i++) { // the cells: the reading counts the leftmost of each run, and not a sign at the end
                int x = 8 + i * 21, k = i - (CELLS - n);
                if (k < 0) {
                    Pieces.hole(g, x, y + 40, 19, 24, null);
                    continue;
                }
                boolean counts = (k == 0 || Formula.sign(ROW[k]) != Formula.sign(ROW[k - 1])) && !(Formula.sign(ROW[k]) && lastRun(k, n));
                face(g, x, y + 40, 19, 24, ROW[k], counts);
            }
            g.setColor(Ui.TEXT);
            g.fillRect(222, y + 49, 9, 2);
            g.fillRect(222, y + 53, 9, 2);
            if (mine) {
                back(g, 12, y + 72, 20, 26, pile[0][this.top[0]] >= PUT);
                g.setColor(Ui.TEXT);
                g.drawString("맨 위 카드", 40, y + 72, TL);
                g.setColor(Ui.SUB);
                g.drawString(pile[0][this.top[0]] >= PUT ? "바꿔 넣은 카드" : "처음부터 있던 카드", 40, y + 86, TL);
            }
            if (thrown[0] >= 0) {
                face(g, w - 32, y + 72, 20, 26, thrown[0], true);
                g.setColor(Ui.SUB);
                g.drawString("버린", w - 38, y + 72, TR);
                g.drawString("카드", w - 38, y + 86, TR);
            }
            String s = mine ? (must(0) ? "더 넘길 수 없어서 카드를 열어요" : null) : phase == P_PLAY ? "친구들이 다 채우기를 기다려요"
                : phase == P_OPEN ? "모두의 값을 하나씩 열어요" : "값이 가장 큰 사람이 이겨요";
            status(g, s, w, my - 1, Ui.SUB);
        }
        // what is the person's: the value so far, the pack, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, phase <= P_SHUFFLE ? "내 수식" : "내 " + value(0), 30, my + 6, TL);
        g.setColor(Ui.SUB);
        if (pack[0] >= 0) g.drawString(PACK[pack[0]], w - 12, my + 6, TR);
        g.drawString(phase <= P_SHUFFLE ? "카드를 보지 않고 열지 넘길지 정해요" : "칸 " + nc[0] + "/" + CELLS + ", 넘기기 " + (N - CELLS - np[0]) + "번 남았어요", 12, my + 23, TL);
        String s;
        int color = Ui.ACCENT;
        if (!me) s = "봇끼리 하는 판이에요";
        else if (phase == P_PACK) s = "2 8 묶음  5 정하기  * 점수";
        else if (phase == P_SHUFFLE) s = "* 다시 섞기  5 시작";
        else if (mine && !must(0)) s = "5 열기  # 넘기기  * 점수";
        else if (phase < P_SHOW) s = "* 점수  0 기록";
        else {
            s = "내 값은 " + place(0) + "등이에요";
            color = place(0) == 1 ? GOOD : Ui.TEXT;
        }
        g.setColor(color);
        g.drawString(s, w / 2, my + 41, TC);
        table.paintOver(g, this, top, bottom, shown, "");
    }

    /** Whether ROW[k], a sign that leads its run, has nothing after that run: the run is the row's last, so the sign is dropped. */
    private static boolean lastRun(int k, int n) {
        for (int i = k + 1; i < n; i++) if (!Formula.sign(ROW[i])) return false;
        return true;
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "저마다 카드 스무 장으로", "열 칸짜리 수식을 만들어요", "숫자 열 장과 기호 열 장이에요", "맨 위 카드를 보지 않고", "열지 넘길지 정해요", "값이 가장 큰 사람이 이겨요"},
            {"열기와 넘기기", "연 카드는 수식에 들어가요", "칸은 오른쪽부터 채워져요", "넘긴 카드는 버려져요", "넘기기는 열 번까지예요", "남은 카드와 남은 칸이 같으면", "남은 카드를 모두 열어요"},
            {"값 읽기", "숫자끼리나 기호끼리 붙으면", "맨 왼쪽 것만 쳐요", "끝이 기호면 그 기호는 버려요", "맨 앞이 기호면 앞에 0 을 둬요", "곱하기와 나누기를 먼저 해요"},
            {"0점이 되는 때", "0 으로 나누면 0점이에요", "값이 0 보다 작아도 0점이에요", "빼기와 나누기를 조심해요", "0 을 곱하면 그 곱은 0 이에요"},
            {"바꿔 넣기 묶음", "시작할 때 묶음 하나를 골라요", "큰 수 묶음은 작은 수 넉 장을", "큰 수로 바꿔요", "곱하기 묶음은 빼기와 나누기를", "곱하기와 더하기로 바꿔요", "안전 묶음은 0 과 나누기를 빼요"},
            {"키와 시간", "5 열기, # 넘기기", "* 점수판, 0 기록", "바꿔 넣은 카드는 뒷면에 점이 있어요", "섞인 순서가 싫으면 * 로", "세 번까지 다시 섞어요", "카드마다 8초, 넘으면 열어요"},
        };
    }

    private static final int[] ART = {3, 7, ADD, MUL, 2};

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 2) return 0;
        for (int i = 0; i < ART.length; i++) face(g, cx - 92 + i * 21, y + 2, 19, 24, ART[i], i != 1 && i != 3);
        g.setColor(Ui.TEXT);
        g.drawString("3 + 2 = 5", cx + 60, y + 8, TC);
        return 32;
    }
}
