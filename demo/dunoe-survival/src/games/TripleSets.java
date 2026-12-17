/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 셋 묶음 찾기 (G34), the person against one bot, or alone against the clock. There are 27 cards, all different:
 * one of three shapes, in one of three colours, on one of three grounds. Nine are laid out, numbered 1 ~ 9. Three
 * cards are a set when, in each of the three traits, they are all alike or all different; two alike and one apart
 * in any trait and they are not.
 *
 * 둘이서: turns of ten seconds, one call a turn. Three number keys call a set: right +1, wrong or one already
 * called -1. 0 says 「더 없다」: +3 and the board is done if no set is left, -1 if one is. A turn nobody uses
 * passes without points, and six such turns in a row end the board. Five boards (or ten), most points wins; level
 * after the last, one more board, three times at the most.
 *
 * 혼자 하기: one board, 100 seconds, every set and then 「더 없다」. One wrong call ends it. The record is the time.
 *
 * A board is nine cards drawn from the seed that hold 0 ~ 6 sets (find() counts every three of them; a board
 * with more is drawn again). A board with none is dealt too: 「더 없다」 is then the first right call. Both ends
 * are rare: of nine cards drawn from the 27, about 1 board in 2,200 has no set and 1 in 700 has more than six
 * (then it has eight or twelve); three or four sets is the usual board.
 *
 * Bots do not search. At the start of its turn a bot draws how long finding a set takes it (FIND_T by level;
 * past the turn's ten seconds it found none and the turn passes), whether the call is a slip (SLIP: three cards
 * that are no set), and with nothing left whether it is sure enough to say 「더 없다」 this turn (SURE). A bot
 * never says 「더 없다」 with a set left. Everything on the table is open to both seats, so there is nothing a
 * bot could peek at.
 *
 * What differs from 세부기획 문서의 G34 절, and why:
 * - Five boards, ten boards or alone is asked on the round's first screen: the collection has no settings page
 *   for a game.
 * - Alone, the bot plays the same board apart (its whole run is drawn when the board is dealt) and the result
 *   card ranks the two: finished beats stopped, then the shorter time, then the more sets. Without it the level
 *   chosen before the round would mean nothing alone, and the hub's result card ranks seats.
 * - Erasing is *, not CLR: CLR is the hub's pause.
 * - The tie-break board is played at most three times, then the round is level.
 */

import javax.microedition.lcdui.Graphics;

final class TripleSets extends Game {
    static final int N = 9, MOST = 6, TURN_T = 100, FLASH_T = 20, REST_T = 30, MODE_T = 150, SOLO_T = 1000, IDLE = 6, EXTRA = 3;
    static final int DUEL5 = 0, DUEL10 = 1, SOLO = 2;
    static final int[] BOARDS = {5, 10, 1};
    /** Per level: finding a set takes a bot a number of ticks drawn from [from, to); a turn is TURN_T. */
    static final int[][] FIND_T = {{60, 200}, {40, 150}, {20, 110}};
    /** Per level, in a hundred: a bot's call is a slip; with no set left it says so this turn. Being sure takes SURE_LO ~ SURE_HI ticks. */
    static final int[] SLIP = {15, 8, 2}, SURE = {40, 65, 90};
    static final int SURE_LO = 50, SURE_HI = 100;
    static final int P_MODE = 0, P_MAKE = 1, P_TURN = 2, P_REST = 3, P_END = 4;
    /** What the last call was: a set, no set, a set already called, 「더 없다」 right and wrong, a turn nobody used. */
    static final int K_SET = 1, K_WRONG = 2, K_AGAIN = 3, K_NONE = 4, K_LEFT = 5, K_PASS = 6;
    /** A solo record is kept above every score of points: SOLO_SCORE + the ticks left on the clock. */
    static final int SOLO_SCORE = 10000;
    /** The help page's three cards: a set whose shapes, colours and grounds all differ. */
    static final int[] EXAMPLE = {0, 13, 26};

    /** The mode a table of bots plays (a check sets it); the person picks on the first screen. */
    int preset = DUEL5;
    int mode, sel, phase, round, boards, extra, turn, idle, wait, elapsed, tries, flash;
    final int[] card = new int[N], sets = new int[MOST], called = new int[MOST], by = new int[MOST], points = new int[2];
    int nset, ncalled, npick, lastKind, lastMask, lastBy;
    final int[] pick = new int[3];
    /** The bot's turn, drawn as it opens: the tick it acts at and what it does (0 nothing, else a K_). */
    int botAt, botDo, botMask;
    /** Alone: when a seat's run ended, how many sets it had, whether it finished, and (a bot) when it called each. */
    final int[] soloEnd = new int[2], soloFound = new int[2];
    final boolean[] soloOk = new boolean[2];
    final int[][] soloAt = new int[2][MOST];
    private int step;
    private final int[] deck = new int[27];

    int id() {
        return 34;
    }

    int tags() {
        return tags(CALC, 0, BUNDLE2);
    }

    String name() {
        return "셋 묶음 찾기";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.SUB);
        g.fillArc(cx - 10, cy - 9, 9, 9, 0, 360);
        g.setColor(tint());
        g.fillTriangle(cx + 5, cy - 10, cx, cy - 1, cx + 10, cy - 1);
        g.setColor(Ui.ACCENT);
        g.fillRect(cx - 4, cy + 2, 8, 8);
    }

    /** Whether three cards are a set. A card is shape + 3 x colour + 9 x ground, each 0 ~ 2; all alike or all different is a sum that 3 divides. */
    static boolean set(int a, int b, int c) {
        for (int k = 0; k < 3; k++, a /= 3, b /= 3, c /= 3) if ((a % 3 + b % 3 + c % 3) % 3 != 0) return false;
        return true;
    }

    static int mask(int i, int j, int k) {
        return 1 << i | 1 << j | 1 << k;
    }

    /** The sets whose first card is at place i, added to out from n on (as masks of places); returns the new count, which may pass out.length. */
    static int from(int[] card, int i, int[] out, int n) {
        for (int j = i + 1; j < N; j++) {
            for (int k = j + 1; k < N; k++) {
                if (!set(card[i], card[j], card[k])) continue;
                if (n < out.length) out[n] = mask(i, j, k);
                n++;
            }
        }
        return n;
    }

    /** Every set among nine cards: all 84 threes are tried. */
    static int find(int[] card, int[] out) {
        int n = 0;
        for (int i = 0; i < N - 2; i++) n = from(card, i, out, n);
        return n;
    }

    void begin() {
        mode = sel = round = extra = turn = idle = wait = elapsed = tries = flash = step = 0;
        nset = ncalled = npick = lastKind = lastMask = lastBy = botAt = botDo = botMask = 0;
        for (int i = 0; i < N; i++) card[i] = 0;
        for (int i = 0; i < MOST; i++) sets[i] = called[i] = by[i] = 0;
        for (int s = 0; s < 2; s++) {
            points[s] = soloEnd[s] = soloFound[s] = 0;
            soloOk[s] = false;
            for (int i = 0; i < MOST; i++) soloAt[s][i] = 0;
        }
        pick[0] = pick[1] = pick[2] = 0;
        boards = BOARDS[DUEL5];
        if (bot[0] < 0) {
            phase = P_MODE;
            clock(MODE_T);
        } else {
            choose(preset);
        }
    }

    private void choose(int m) {
        mode = m;
        boards = BOARDS[m];
        make();
    }

    private void make() {
        phase = P_MAKE;
        step = tries = 0;
        time = full = 0;
        busy = true;
    }

    /** A board, a slice per call: nine cards off the deck, then the sets by their first card. More than six sets and it is drawn again. */
    boolean think() {
        if (step == 0) {
            tries++;
            for (int i = 0; i < 27; i++) deck[i] = i;
            for (int i = 0; i < N; i++) {
                int j = i + rnd.nextInt(27 - i), t = deck[i];
                deck[i] = deck[j];
                deck[j] = t;
                card[i] = deck[i];
            }
            nset = 0;
        } else {
            nset = from(card, step - 1, sets, nset);
        }
        if (step++ < N - 2) return false;
        step = 0;
        if (nset > MOST) return false;
        ncalled = npick = idle = elapsed = flash = lastKind = 0;
        phase = P_TURN;
        if (mode == SOLO) {
            turn = 0;
            clock(SOLO_T);
            for (int s = 0; s < 2; s++) if (bot[s] >= 0) plan(s);
        } else {
            open(round % 2);
        }
        return true;
    }

    private int findT(int lv) {
        return FIND_T[lv][0] + rnd.nextInt(FIND_T[lv][1] - FIND_T[lv][0]);
    }

    /** A bot's run alone, drawn whole: a set every findT ticks until one is a slip, the clock runs out, or all are called and it says so. */
    private void plan(int s) {
        int lv = bot[s], t = 0, n = 0;
        boolean ok = false;
        for (;;) {
            t += n < nset ? findT(lv) : SURE_LO + rnd.nextInt(SURE_HI - SURE_LO);
            if (t >= SOLO_T) {
                t = SOLO_T;
                break;
            }
            if (n == nset) {
                ok = true;
                break;
            }
            if (rnd.nextInt(100) < SLIP[lv]) break;
            soloAt[s][n++] = t;
        }
        soloEnd[s] = t;
        soloFound[s] = n;
        soloOk[s] = ok;
    }

    /** Seat s's turn begins. A bot draws now what it will do and when. */
    private void open(int s) {
        turn = s;
        npick = elapsed = botAt = botDo = botMask = 0;
        clock(TURN_T);
        if (bot[s] < 0) return;
        int lv = bot[s], left = nset - ncalled;
        if (left > 0) {
            int t = findT(lv);
            if (t >= TURN_T) return;
            boolean slip = rnd.nextInt(100) < SLIP[lv];
            botAt = t;
            botDo = slip ? K_WRONG : K_SET;
            botMask = slip ? stray() : unfound(rnd.nextInt(left));
        } else if (rnd.nextInt(100) < SURE[lv]) {
            botAt = SURE_LO + rnd.nextInt(SURE_HI - SURE_LO);
            botDo = K_NONE;
        }
    }

    /** Three cards that are no set. */
    private int stray() {
        for (;;) {
            int i = rnd.nextInt(N), j = rnd.nextInt(N), k = rnd.nextInt(N);
            if (i != j && j != k && i != k && !set(card[i], card[j], card[k])) return mask(i, j, k);
        }
    }

    /** The k-th set nobody has called. */
    private int unfound(int k) {
        for (int i = 0; i < nset; i++) if (!was(sets[i]) && k-- == 0) return sets[i];
        return 0;
    }

    private boolean was(int m) {
        for (int i = 0; i < ncalled; i++) if (called[i] == m) return true;
        return false;
    }

    /** Seat s calls the three cards of mask m. */
    void call(int s, int m) {
        if (phase != P_TURN || s != turn) return;
        boolean is = false, again = was(m);
        for (int i = 0; i < nset; i++) is |= sets[i] == m;
        if (is && !again) {
            called[ncalled] = m;
            by[ncalled++] = s;
        }
        said(again ? K_AGAIN : is ? K_SET : K_WRONG, m, s);
    }

    /** Seat s says 「더 없다」. */
    void none(int s) {
        if (phase != P_TURN || s != turn) return;
        said(ncalled == nset ? K_NONE : K_LEFT, 0, s);
    }

    private void said(int kind, int m, int s) {
        lastKind = kind;
        lastMask = m;
        lastBy = s;
        flash = FLASH_T;
        npick = 0;
        sound(kind == K_SET || kind == K_NONE ? s == 0 ? Sound.GOOD : Sound.TOGGLE : Sound.BAD);
        if (mode == SOLO) {
            if (kind == K_SET) {
                soloAt[0][soloFound[0]++] = elapsed;
            } else {
                soloOk[0] = kind == K_NONE;
                soloEnd[0] = elapsed;
                rest();
            }
            return;
        }
        points[s] += kind == K_SET ? 1 : kind == K_NONE ? 3 : -1;
        idle = 0;
        if (kind == K_NONE) rest();
        else open(1 - s);
    }

    private void rest() {
        phase = P_REST;
        wait = REST_T;
        time = full = 0;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_MODE) {
            if (act == FIRE || code == '#') {
                sound(Sound.GOOD);
                choose(sel);
            } else if (act == LEFT || act == UP || act == RIGHT || act == DOWN) {
                sel = (sel + (act == LEFT || act == UP ? 2 : 1)) % 3;
                sound(Sound.MOVE);
            }
            return;
        }
        if (phase != P_TURN || turn != 0) return;
        if (code == '0') {
            none(0);
        } else if (code == '*') {
            if (npick > 0) npick--;
        } else if (code >= '1' && code <= '9') {
            int i = code - '1';
            for (int k = 0; k < npick; k++) if (pick[k] == i) return;
            pick[npick++] = i;
            sound(Sound.MOVE);
            if (npick == 3) call(0, mask(pick[0], pick[1], pick[2]));
        }
    }

    void tick() {
        if (flash > 0) flash--;
        if (phase == P_MODE) {
            if (timeUp()) choose(DUEL5);
        } else if (phase == P_TURN) {
            elapsed++;
            if (mode == SOLO) {
                if (bot[0] >= 0) {
                    timeUp();
                    if (elapsed >= soloEnd[0]) rest();
                } else if (timeUp()) {
                    soloEnd[0] = SOLO_T;
                    lastKind = K_PASS;
                    rest();
                }
            } else if (bot[turn] >= 0 && botDo != 0 && elapsed == botAt) {
                if (botDo == K_NONE) none(turn);
                else call(turn, botMask);
            } else if (timeUp()) {
                lastKind = K_PASS;
                lastBy = turn;
                lastMask = 0;
                flash = FLASH_T;
                if (++idle >= IDLE) rest();
                else open(1 - turn);
            }
        } else if (phase == P_REST) {
            if (--wait > 0) return;
            if (mode == SOLO || ++round >= boards && (points[0] != points[1] || extra == EXTRA)) {
                phase = P_END;
                over = true;
            } else {
                if (round >= boards) extra++;
                make();
            }
        }
    }

    // ---- result ----
    String round() {
        if (phase == P_MODE || mode == SOLO) return null;
        int r = phase == P_END ? round - 1 : round;
        return r < boards ? r + 1 + "/" + boards : "한 판 더";
    }

    int place(int seat) {
        int o = 1 - seat;
        if (mode != SOLO) return points[o] > points[seat] ? 2 : 1;
        if (soloOk[o] != soloOk[seat]) return soloOk[o] ? 2 : 1;
        return (soloOk[seat] ? soloEnd[o] < soloEnd[seat] : soloFound[o] > soloFound[seat]) ? 2 : 1;
    }

    private static String secs(int t) {
        return t / 10 + "." + t % 10 + "초";
    }

    String note(int seat) {
        if (mode != SOLO) return points[seat] + "점";
        return soloOk[seat] ? "성공 " + secs(soloEnd[seat]) : "묶음 " + soloFound[seat] + "개";
    }

    /** Points with a rival (never under 0 here); alone and finished, SOLO_SCORE + the ticks left, so that a faster run is a better record and any finished run alone is above any points. */
    int score() {
        if (mode != SOLO) return Math.max(0, points[0]);
        return soloOk[0] ? SOLO_SCORE + SOLO_T - soloEnd[0] : 0;
    }

    String scoreText(int v) {
        return v >= SOLO_SCORE ? "혼자 " + secs(SOLO_T - (v - SOLO_SCORE)) : v + "점";
    }

    // ---- painting ----
    private static final int[] GROUND = {Ui.BLACK, Ui.FACE_SUB, Ui.PAPER}, COLOUR = {Ui.HUE[0], Ui.HUE[1], Ui.HUE[3]};

    private static void shape(Graphics g, int k, int cx, int cy, int r, int color) {
        g.setColor(color);
        if (k == 0) g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        else if (k == 1) g.fillTriangle(cx, cy - r, cx - r, cy + r * 3 / 4, cx + r, cy + r * 3 / 4);
        else g.fillRect(cx - r * 7 / 8, cy - r * 7 / 8, r * 7 / 4 + 1, r * 7 / 4 + 1);
    }

    /**
     * A card in a square of side s. The ground is light, middle or dark. The shape has a dark rim, so it stands on any
     * ground, and its colour is told by its middle as well: the first is whole, the second has a hole, the third a dot.
     */
    private void card(Graphics g, int c, int x, int y, int s, int label) {
        int k = c % 3, col = c / 3 % 3, ground = GROUND[c / 9], cx = x + s / 2, cy = y + s / 2 + (label > 0 ? 3 : 0), r = s * 5 / 16;
        g.setColor(ground);
        g.fillRoundRect(x, y, s, s, 8, 8);
        shape(g, k, cx, cy + (k == 1 ? r / 8 : 0), r + 2, Ui.INK);
        shape(g, k, cx, cy + (k == 1 ? r / 8 : 0), r, COLOUR[col]);
        if (col == 1) shape(g, k, cx, cy + (k == 1 ? r / 4 : 0), r * 2 / 5, ground);
        else if (col == 2) shape(g, 0, cx, cy + (k == 1 ? r / 4 : 0), r / 4, Ui.INK);
        if (label == 0) return;
        Ui.pill(g, x + 2, y + 2, 13, lineH + 2, Ui.CARD);
        g.setColor(Ui.TEXT);
        g.drawString("" + label, x + 8, y + 3, TC);
    }

    private static String places(int m) {
        String s = "";
        for (int i = 0; i < N; i++) if ((m >> i & 1) != 0) s += i + 1;
        return s;
    }

    /** How many sets the bot playing alone has called by now. */
    private int seen(int s) {
        int n = 0;
        while (n < soloFound[s] && soloAt[s][n] <= elapsed) n++;
        return n;
    }

    private void paintMode(Graphics g, int top, int w, int bottom) {
        String[] title = {"둘이서 다섯 판", "둘이서 열 판", "혼자 하기"};
        String[] what = {"곰과 번갈아 묶음을 대요", "곰과 번갈아 묶음을 대요", "100초 안에 묶음을 다 찾아요"};
        int y = top + 14;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "어떻게 할까요?", w / 2, y, TC);
        y += lineH + 12;
        for (int i = 0; i < 3; i++, y += 2 * lineH + 22) {
            Ui.block(g, 30, y, w - 60, 2 * lineH + 12, i == sel ? Ui.ACCENT : Ui.CARD, i == sel ? Ui.ACCENT_LIP : Ui.LIP);
            g.setColor(i == sel ? Ui.INK : Ui.TEXT);
            Arcade.bold(g, title[i], w / 2, y + 5, TC);
            g.setColor(i == sel ? Ui.INK : Ui.SUB);
            g.drawString(what[i], w / 2, y + lineH + 7, TC);
        }
        status(g, "2 8 로 고르고 5 로 정해요", w, bottom, Ui.SUB);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        if (phase == P_MODE) {
            paintMode(g, top, w, bottom);
            return;
        }
        if (phase == P_MAKE) {
            g.setColor(Ui.TEXT);
            g.drawString("카드를 펴고 있어요", w / 2, top + 100, TC);
            return;
        }
        boolean solo = mode == SOLO, mine = bot[0] < 0 && phase == P_TURN && turn == 0;
        // the two seats: face, name, and points (alone: the sets called so far, and how the bot's own run stands)
        for (int d = 0; d < 2; d++) {
            int x = 6 + d * 116;
            Ui.pill(g, x, top, 112, 19, !solo && phase == P_TURN && turn == d ? Ui.RAISED : Ui.CARD);
            face(g, d, x + 12, top + 9, 7);
            g.setColor(Ui.TEXT);
            if (d == 0) Arcade.bold(g, seat(d), x + 24, top + 3, TL);
            else g.drawString(seat(d), x + 24, top + 3, TL);
            String s = points[d] + "점";
            if (solo) {
                boolean live = d == 0 && bot[0] < 0;
                int found = live ? soloFound[0] : seen(d);
                boolean ended = phase != P_TURN || !live && elapsed >= soloEnd[d];
                s = !ended ? found + "개" : soloOk[d] ? "성공" : found + "개 끝";
            }
            Arcade.bold(g, s, x + 106, top + 3, TR);
        }
        int x0 = (w - 192) / 2, y0 = top + 22;
        for (int i = 0; i < N; i++) card(g, card[i], x0 + i % 3 * 64, y0 + i / 3 * 64, 62, i + 1);
        boolean good = lastKind == K_SET || lastKind == K_NONE;
        if ((flash > 0 || phase >= P_REST) && lastMask != 0) {
            g.setColor(good ? GOOD : BAD);
            for (int i = 0; i < N; i++) if ((lastMask >> i & 1) != 0) frame(g, x0 + i % 3 * 64 - 1, y0 + i / 3 * 64 - 1, 64, 64, 3);
        }
        if (mine) {
            g.setColor(Ui.ACCENT);
            for (int k = 0; k < npick; k++) frame(g, x0 + pick[k] % 3 * 64 - 1, y0 + pick[k] / 3 * 64 - 1, 64, 64, 3);
        }
        // the sets called, in the order they came: the person's in the lit colour and heavy, the bot's plain
        int y = y0 + 194, x = 8;
        g.setColor(Ui.SUB);
        g.drawString("나온 묶음", x, y, TL);
        x += 56;
        for (int i = 0; i < ncalled; i++, x += 29) {
            g.setColor(by[i] == 0 ? Ui.ACCENT : Ui.TEXT);
            if (by[i] == 0) Arcade.bold(g, places(called[i]), x, y, TL);
            else g.drawString(places(called[i]), x, y, TL);
        }
        if (ncalled == 0) {
            g.setColor(Ui.FAINT);
            g.drawString("아직 없어요", x, y, TL);
        }
        String said = null;
        if (phase >= P_REST && lastKind == K_PASS) {
            said = solo ? "시간이 다 됐어요" : "여섯 번 넘겨서 판이 끝났어요";
        } else if (flash > 0 || phase >= P_REST) {
            String who = who(lastBy);
            said = lastKind == K_SET ? who + " 묶음을 찾았어요" : lastKind == K_WRONG ? who + " 댄 석 장은 묶음이 아니에요" : lastKind == K_AGAIN ? "이미 나온 묶음이에요"
                : lastKind == K_NONE ? who + " 더 없다를 맞혔어요" : lastKind == K_LEFT ? "묶음이 아직 남아 있어요" : lastKind == K_PASS ? who + " 넘겼어요" : null;
            if (solo && bot[0] >= 0) said = null;
        }
        if (said != null) {
            g.setColor(lastKind == K_PASS ? Ui.SUB : good ? GOOD : BAD);
            g.drawString(said, w / 2, y + lineH + 3, TC);
        }
        String s;
        if (mine) s = "숫자 셋 묶음  0 더 없다  * 지우기";
        else if (phase == P_REST || phase == P_END) s = solo ? (soloOk[0] ? "다 찾았어요" : "여기까지예요") : "판이 끝났어요";
        else s = solo ? "묶음을 찾고 있어요" : who(turn) + " 찾고 있어요";
        status(g, s, w, bottom, mine ? Ui.ACCENT : Ui.SUB);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드 아홉 장에서", "묶음이 되는 석 장을 찾아요", "카드는 모양, 모양 색, 바탕색이", "저마다 세 가지예요"},
            {"묶음", "모양도 색도 바탕도 저마다", "셋이 다 같거나 다 달라야 해요", "한 가지라도 둘만 같으면", "묶음이 아니에요", "색은 가운데로도 알 수 있어요", "꽉 찬 것, 뚫린 것, 점 찍힌 것"},
            {"둘이서", "곰과 번갈아 묶음을 대요", "맞으면 1점을 얻고", "틀리거나 이미 나온 묶음이면", "1점을 잃어요", "다섯 판이나 열 판을 하고", "점수가 같으면 한 판 더 해요"},
            {"더 없다", "묶음이 더 없으면 0 을 눌러요", "정말 없으면 3점을 얻고", "그 판이 끝나요", "남아 있으면 1점을 잃어요", "아무도 대지 않고", "여섯 번 넘겨도 판이 끝나요"},
            {"혼자 하기", "100초 안에 묶음을 다 대고", "0 으로 더 없다고 말해요", "한 번 틀리면 거기서 끝나요", "걸린 시간이 기록이에요", "곰도 같은 판을 따로 풀어요"},
            {"키와 시간", "숫자 1 부터 9 까지 셋을 누르면", "그 석 장을 대요", "* 로 하나씩 지워요", "0 은 더 없다예요", "둘이서는 차례마다 10초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        for (int i = 0; i < 3; i++) card(g, EXAMPLE[i], cx - 70 + i * 48, y, 44, 0);
        return 44;
    }
}
