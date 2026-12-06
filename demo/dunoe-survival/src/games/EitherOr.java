/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 둘 중 하나 (G20), the person and fifteen bots. Everyone starts on 10 points. Ten times all
 * sixteen pick one of two things in secret (15 seconds; when time runs out, the side the
 * cursor is on), the picks open together, and what a pick is worth hangs on how many took
 * each side. Four kinds of choice (RULE holds the numbers, TEXT the words, all written here):
 *   함께 모으기: if enough go left, everyone gets points; whoever went right gets some on top.
 *   적은 쪽 / 많은 쪽: the side with fewer (or more) people gets the points; an even split pays all a little.
 *   모험: left is a small sure gain; right pays well if few enough went right and costs points if not.
 * After every second choice but the last, a small game: 블록 세기, 합 네모 찾기 (one problem
 * each), 잔디 조각 깔기 (one round) and 기억 족보 (one deal).
 * Those are the collection's own games, played inside this one (sub) by the first seats of
 * the table, the person's group: four, or eight for 잔디 조각 깔기. The group's places pay
 * 6, 4, 2 and 0, and seats that are level share (miniGain): so answering first is 6 and 2 for
 * the three who did not. The other groups play out of sight; their points are drawn from the seed.
 * The end is a strict order 1~16: points, then the points from the small games, then a lot
 * drawn at the start. 1~6 are safe, 7~14 go to the prison match, 15 and 16 are out (zone).
 *
 * The bots. 쉬움 flips a coin. 보통 goes right a fixed share of the time by the kind of
 * choice (lean). 어려움 guesses the share of the table that goes right from the choices of
 * that kind opened so far (starting from lean, and off by up to ten in a hundred, its own
 * each time, so sixteen of them do not all land on one side), works out the chance of every
 * split of the other fifteen, and takes the side worth more (edge). Nobody sees a pick
 * before all are open: the bots pick after the person has handed in, from the past only.
 *
 * Decided here (the plan gives one line): the ten choices and their numbers, the 10 points
 * to start on (so a total never goes under zero), the small games' points, the tie-break,
 * * as a second 5 (a key list hands in with it: it does nothing on the result card).
 */

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

final class EitherOr extends Game {
    static final int P = 16, STEPS = 14, START = 10;
    static final int SAFE = 0, JAIL = 1, OUT = 2;
    static final int PUBLIC = 0, FEWER = 1, MORE = 2, RISK = 3;
    /** The round, step by step: 0 a choice, else the id of the game played small. */
    static final int[] ORDER = {0, 0, 13, 0, 0, 4, 0, 0, 17, 0, 0, 3, 0, 0};
    /**
     * Per choice, its kind and numbers. PUBLIC: how many must go left, what everyone gets then,
     * what right gets on top. FEWER and MORE: what the winning side gets, what all get on an even
     * split. RISK: what left gets, how many may go right, what right gets then, what it loses if more did.
     */
    static final int[][] RULE = {
        {PUBLIC, 8, 6, 1}, {FEWER, 4, 1}, {RISK, 2, 5, 5, 2}, {MORE, 3, 1}, {PUBLIC, 10, 7, 1},
        {RISK, 1, 3, 7, 3}, {FEWER, 5, 1}, {MORE, 4, 2}, {PUBLIC, 12, 8, 1}, {RISK, 2, 8, 4, 4},
    };
    /** Per choice: its name, a line of story, the left thing, the right thing. */
    static final String[][] TEXT = {
        {"모닥불", "밤이 추워요", "장작 넣기", "불만 쬐기"},
        {"두 갈래 길", "붐비는 길은 늦어요", "숲길", "강길"},
        {"흔들다리", "여럿이 타면 다리가 흔들려요", "돌아가기", "다리 건너기"},
        {"저녁 메뉴", "많이 고른 것만 끓여요", "국수", "볶음밥"},
        {"우물 파기", "물이 나오면 모두 마셔요", "같이 파기", "구경하기"},
        {"보물 동굴", "깊은 곳은 좁아요", "입구 지키기", "깊이 들어가기"},
        {"비 오는 장터", "적게 나온 물건이 잘 팔려요", "우산 팔기", "장화 팔기"},
        {"줄다리기", "사람이 많은 줄이 이겨요", "왼쪽 줄", "오른쪽 줄"},
        {"다리 놓기", "다리가 놓이면 모두 건너요", "돌 나르기", "쉬기"},
        {"마지막 내기", "거는 사람이 많으면 판이 깨져요", "지키기", "걸기"},
    };
    static final String[] KIND = {"함께 모으기", "적은 쪽", "많은 쪽", "모험"};
    static final int ASK_T = 150, SHUT_T = 10, OPEN_T = 35, CARD_T = 25, OUT_T = 35, RANK_T = 50;
    static final int P_ASK = 0, P_BOTS = 1, P_SHUT = 2, P_OPEN = 3, P_MINI_IN = 4, P_MINI = 5, P_MINI_OUT = 6, P_RANK = 7, P_END = 8;
    static final int[] SIDE = {0x3182F6, 0xF2994B}, SIDE_PALE = {0xD6E6FD, 0xFCE6D2}, ZONE = {0xD9F2E4, 0xFBEFC8, 0xF9D5D0};

    /** The collection's games played small inside this one, and the one being played (or just played). */
    final BlockCount blocks = new BlockCount();
    final SumRects sums = new SumRects();
    final TurfTiles turf = new TurfTiles();
    final MemoryHands cards = new MemoryHands();
    Game sub;
    /** step: where in ORDER. choice, minis: how many of each have begun, less one. left, right: the last opened split. */
    int phase, step, choice, minis, wait, cur, left, right;
    /** Per seat: points, the part of them from the small games, the lot that breaks a tie, this choice's pick (-1 not yet), the last gain. */
    final int[] total = new int[P], small = new int[P], lot = new int[P], pick = new int[P], gained = new int[P];
    /** Per kind of choice: the share (in a hundred) that went right, summed over the ones opened, and how many those are. */
    final int[] seen = new int[4], nseen = new int[4];
    /** The standings over the board (#): only a view. */
    boolean board;
    private int jobSeat;

    {
        blocks.problems = sums.problems = turf.rounds = cards.deals = 1;
        cards.extra = 0;
    }

    int id() {
        return 20;
    }

    String name() {
        return "둘 중 하나";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int i = 0; i < 2; i++) {
            g.setColor(SIDE[i]);
            g.fillRoundRect(cx - 10 + i * 11, cy - 8 + i * 3, 9, 13, 4, 4);
        }
        g.setColor(Arcade.WHITE);
        g.fillRect(cx - 7, cy - 3, 3, 3);
        g.fillRect(cx + 4, cy, 3, 3);
    }

    void begin() {
        for (int s = 0; s < P; s++) {
            total[s] = START;
            small[s] = gained[s] = 0;
            pick[s] = -1;
            lot[s] = s;
        }
        for (int i = P - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = lot[i];
            lot[i] = lot[j];
            lot[j] = t;
        }
        for (int k = 0; k < 4; k++) seen[k] = nseen[k] = 0;
        step = choice = minis = -1;
        left = right = 0;
        sub = null;
        board = false;
        next();
    }

    // ---- the rules ----
    /** What a seat gets from choice c for going to side (0 left, 1 right) when a went left and b right, itself counted. */
    static int gain(int c, int side, int a, int b) {
        int[] r = RULE[c];
        switch (r[0]) {
            case PUBLIC:
                return (a >= r[1] ? r[2] : 0) + side * r[3];
            case FEWER:
                return a == b ? r[2] : (side == 0 ? a < b : b < a) ? r[1] : 0;
            case MORE:
                return a == b ? r[2] : (side == 0 ? a > b : b > a) ? r[1] : 0;
            default:
                return side == 0 ? r[1] : b <= r[2] ? r[3] : -r[4];
        }
    }

    /**
     * What a small game pays a seat of a group of {@code seats} with {@code above} seats ahead of it and
     * {@code tied} level with it, itself counted. The places pay 6 4 2 0 among four (6 4 4 2 2 0 0 0
     * among eight), and seats that are level share what their places pay.
     */
    static int miniGain(int above, int tied, int seats) {
        int sum = 0;
        for (int i = above; i < above + tied; i++) sum += 2 * ((seats - 1 - i) * 3 / (seats - 1));
        return sum / tied;
    }

    /** Where a final place leads: 1~6 safe, 7~14 the prison match, 15 and 16 out. */
    static int zone(int place) {
        return place <= 6 ? SAFE : place <= 14 ? JAIL : OUT;
    }

    private boolean ahead(int a, int b) {
        return total[a] != total[b] ? total[a] > total[b] : small[a] != small[b] ? small[a] > small[b] : lot[a] < lot[b];
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (s != seat && ahead(s, seat)) p++;
        return p;
    }

    /** What the screen may show of a seat's pick: nothing (-1) until all are open, except one's own. */
    int shown(int seat) {
        return phase == P_OPEN || seat == 0 && bot[0] < 0 ? pick[seat] : -1;
    }

    // ---- the bots ----
    /** The share in a hundred of the times a 보통 bot goes right in choice c; 어려움 starts its guess of the table from it. */
    static int lean(int c) {
        int[] r = RULE[c];
        return r[0] == PUBLIC ? 35 : r[0] == RISK ? r[2] * 100 / P : 50;
    }

    /**
     * How much more right is worth than left to one seat in choice c, if each of the other
     * fifteen goes right p times in a hundred: every split of the fifteen, weighed by its
     * chance. Scaled; the sign is what counts.
     */
    static int edge(int c, int p) {
        int[] odds = new int[P]; // odds[j]: j of the fifteen go right, in parts of 2^20
        odds[0] = 1 << 20;
        for (int n = 1; n < P; n++)
            for (int j = n; j >= 0; j--) odds[j] = odds[j] / 100 * (100 - p) + (j > 0 ? odds[j - 1] / 100 * p : 0);
        int d = 0;
        for (int j = 0; j < P; j++) d += (odds[j] >> 6) * (gain(c, 1, P - 1 - j, j + 1) - gain(c, 0, P - j, j));
        return d;
    }

    private int decide(int s) {
        int c = choice, kind = RULE[c][0];
        if (bot[s] == EASY) return rnd.nextInt(2);
        if (bot[s] == NORMAL) return rnd.nextInt(100) < lean(c) ? 1 : 0;
        int p = (lean(c) + seen[kind]) / (1 + nseen[kind]) + rnd.nextInt(21) - 10;
        int d = edge(c, Math.max(5, Math.min(95, p)));
        return d > 0 ? 1 : d < 0 ? 0 : rnd.nextInt(2);
    }

    // ---- the flow ----
    private void next() {
        time = full = 0;
        if (++step == STEPS) {
            phase = P_RANK;
            wait = RANK_T;
        } else if (ORDER[step] != 0) {
            minis++;
            phase = P_MINI_IN;
            wait = CARD_T;
        } else {
            choice++;
            for (int s = 0; s < P; s++) {
                pick[s] = -1;
                gained[s] = 0;
            }
            cur = 0;
            if (bot[0] >= 0) {
                bots(0);
            } else {
                phase = P_ASK;
                clock(ASK_T);
            }
        }
    }

    /** The bots pick, a seat per think() call, from seat {@code from} on. */
    private void bots(int from) {
        phase = P_BOTS;
        jobSeat = from;
        busy = true;
        time = full = 0;
    }

    private void open() {
        left = right = 0;
        for (int s = 0; s < P; s++) {
            if (pick[s] == 0) left++;
            else right++;
        }
        for (int s = 0; s < P; s++) total[s] += gained[s] = gain(choice, pick[s], left, right);
        seen[RULE[choice][0]] += right * 100 / P;
        nseen[RULE[choice][0]]++;
        phase = P_OPEN;
        wait = OPEN_T;
        sound(gained[0] > 0 ? Sound.GOOD : gained[0] < 0 ? Sound.BAD : Sound.TOGGLE);
        if (gained[0] < 0) buzz(80);
    }

    /** The game that ORDER names at this step. */
    private Game small() {
        int id = ORDER[step];
        return id == 13 ? (Game) blocks : id == 4 ? (Game) sums : id == 17 ? (Game) turf : cards;
    }

    private void startMini() {
        sub = small();
        sub.hub = hub;
        int[] b = new int[sub.seats()];
        System.arraycopy(bot, 0, b, 0, b.length);
        sub.start(rnd.nextLong(), b);
        phase = P_MINI;
        mirror();
    }

    /** After every call into the small game: its job and its clock are this game's, and its end is the end of the step. */
    private void mirror() {
        busy = sub.busy;
        time = sub.time;
        full = sub.full;
        if (sub.over) endMini();
    }

    /** How well seat s of the person's group did in the small game. 기억 족보 is one deal: the hand itself, not who took the point. */
    private int did(int s) {
        return sub == cards ? cards.hand[s] : -sub.place(s);
    }

    private void endMini() {
        int n = sub.seats();
        for (int s = 0; s < n; s++) {
            int above = 0, tied = 0;
            for (int t = 0; t < n; t++) {
                if (did(t) > did(s)) above++;
                else if (did(t) == did(s)) tied++;
            }
            gained[s] = miniGain(above, tied, n);
        }
        // The other groups, out of sight: one of them answers first and the rest are level, or an order is drawn.
        for (int g0 = n; g0 < P; g0 += n) {
            if (sub == blocks || sub == sums) {
                for (int i = 0; i < n; i++) gained[g0 + i] = miniGain(1, n - 1, n);
                gained[g0 + rnd.nextInt(n)] = miniGain(0, 1, n);
                continue;
            }
            for (int i = 0; i < n; i++) {
                int j = rnd.nextInt(i + 1);
                gained[g0 + i] = gained[g0 + j];
                gained[g0 + j] = miniGain(i, 1, n);
            }
        }
        for (int s = 0; s < P; s++) {
            total[s] += gained[s];
            small[s] += gained[s];
        }
        phase = P_MINI_OUT;
        wait = OUT_T;
        busy = false;
        time = full = 0;
        sound(gained[0] > 0 ? Sound.GOOD : Sound.TOGGLE);
    }

    boolean live() {
        return phase == P_MINI && sub.live();
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_MINI) {
            sub.key(code, act);
            mirror();
        } else if (code == '#') {
            board = !board;
        } else if (phase != P_ASK) {
            return;
        } else if (act == LEFT || act == RIGHT) {
            cur = act == LEFT ? 0 : 1;
            sound(Sound.MOVE);
        } else if (act == FIRE || act == SOFT || code == '*') {
            pick[0] = cur;
            sound(Sound.GOOD);
            bots(1);
        }
    }

    void tick() {
        if (phase == P_MINI) {
            sub.tick();
            mirror();
        } else if (phase == P_ASK) {
            if (timeUp()) {
                pick[0] = cur;
                bots(1);
            }
        } else if (phase != P_END && --wait == 0) {
            if (phase == P_SHUT) {
                open();
            } else if (phase == P_MINI_IN) {
                startMini();
            } else if (phase == P_RANK) {
                phase = P_END;
                over = true;
            } else {
                next();
            }
        }
    }

    boolean think() {
        if (phase == P_MINI) {
            if (!sub.think()) return false;
            sub.busy = false;
            mirror();
            return true;
        }
        pick[jobSeat] = decide(jobSeat);
        if (++jobSeat < P) return false;
        phase = P_SHUT;
        wait = SHUT_T;
        sound(Sound.TOGGLE);
        return true;
    }

    // ---- result ----
    String soft() {
        return phase == P_MINI ? sub.soft() : phase == P_ASK ? "내기" : null;
    }

    String round() {
        return phase >= P_RANK ? null : phase >= P_MINI_IN ? "미니 " + (minis + 1) + "/4" : choice + 1 + "/" + RULE.length;
    }

    String note(int seat) {
        return total[seat] + "점";
    }

    int score() {
        return total[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    /** "장작 넣기가" / "숲길이", "쉬기는" / "숲길은": a thing with its particle. */
    private static String with(String word, String closed, String open) {
        return word + ((word.charAt(word.length() - 1) - 0xAC00) % 28 != 0 ? closed : open);
    }

    /** Choice c's rule in two or three lines, from RULE's numbers. */
    static String[] lines(int c) {
        int[] r = RULE[c];
        String a = TEXT[c][2], b = TEXT[c][3];
        if (r[0] == PUBLIC) return new String[] {with(a, "이", "가") + " " + r[1] + "명 이상이면", "모두 " + r[2] + "점을 받아요", with(b, "은", "는") + " " + r[3] + "점을 더 받아요"};
        if (r[0] == RISK)
            return new String[] {with(a, "은", "는") + " 그냥 " + r[1] + "점", with(b, "은", "는") + " " + r[2] + "명 이하면 " + r[3] + "점", r[2] + "명을 넘으면 빼기 " + r[4] + "점"};
        return new String[] {"사람이 " + (r[0] == FEWER ? "적은" : "많은") + " 쪽이 " + r[1] + "점", "똑같이 갈리면 모두 " + r[2] + "점"};
    }

    /** A gain, its right end at x: green with a plus, grey nought, or red behind a drawn bar (no dash in the text). */
    private void gain(Graphics g, int v, int x, int y) {
        String s = v > 0 ? "+" + v : "" + Math.abs(v);
        g.setColor(v > 0 ? GOOD : v < 0 ? BAD : Arcade.SUB);
        if (v < 0) g.fillRect(x - Font.getDefaultFont().stringWidth(s) - 6, y + lineH / 2, 4, 2);
        g.drawString(s, x, y, TR);
    }

    /** The table's standings in two columns of eight, each row tinted by where that place leads. */
    private void paintBoard(Graphics g, int top, int w, int bottom) {
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, phase >= P_RANK ? "마지막 순위" : "지금 순위", w / 2, top + 2, TC);
        int rh = lineH + 6, y0 = top + lineH + 8;
        for (int s = 0; s < P; s++) {
            int p = place(s) - 1, x = 4 + p / 8 * 118, y = y0 + p % 8 * rh;
            g.setColor(ZONE[zone(p + 1)]);
            g.fillRoundRect(x, y, 114, rh - 2, 8, 8);
            g.setColor(Arcade.SUB);
            g.drawString("" + (p + 1), x + 4, y + 2, TL);
            face(g, s, x + 30, y + rh / 2 - 1, 7);
            g.setColor(Arcade.TEXT);
            if (s == 0) Arcade.bold(g, seat(s), x + 42, y + 2, TL);
            else g.drawString(seat(s), x + 42, y + 2, TL);
            g.drawString("" + total[s], x + 110, y + 2, TR);
        }
        g.setColor(Arcade.SUB);
        g.drawString("초록 안전, 노랑 감옥, 빨강 탈락", w / 2, y0 + 8 * rh + 2, TC);
        if (phase < P_RANK) status(g, "# 닫기", w, bottom, Arcade.SUB);
    }

    /** Before a small game: its name and who plays it with the person. After: what each of the group got. */
    private void paintMini(Graphics g, int top, int w, int bottom) {
        Game m = small();
        int n = m.seats(), y = top + 8;
        g.setColor(Arcade.SUB);
        g.drawString("미니게임 " + (minis + 1) + "/4", w / 2, y, TC);
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, m.name(), w / 2, y + lineH + 4, TC);
        y += 2 * lineH + 16;
        if (phase == P_MINI_IN) {
            g.setColor(Arcade.SUB);
            g.drawString("같은 조", w / 2, y, TC);
            for (int s = 0; s < n; s++) face(g, s, w / 2 - n * 11 + 11 + s * 22, y + lineH + 14, 8);
            y += lineH + 34;
            g.setColor(Arcade.TEXT);
            g.drawString(m == blocks || m == sums ? "먼저 맞히면 6점, 나머지 2점" : n == 4 ? "족보 순서로 6, 4, 2, 0점이에요" : "점수 순서로 6점부터 0점까지예요", w / 2, y, TC);
            g.setColor(Arcade.SUB);
            g.drawString("다른 조는 따로 겨뤄요", w / 2, y + lineH + 4, TC);
            return;
        }
        for (int s = 0; s < n; s++) {
            int x = n == 4 ? 60 : 14 + s / 4 * 112, ry = y + (n == 4 ? s : s % 4) * (lineH + 8);
            face(g, s, x + 8, ry + lineH / 2, 7);
            g.setColor(Arcade.TEXT);
            if (s == 0) Arcade.bold(g, seat(s), x + 22, ry, TL);
            else g.drawString(seat(s), x + 22, ry, TL);
            gain(g, gained[s], x + (n == 4 ? 120 : 100), ry);
        }
        status(g, "다른 조의 점수도 더했어요", w, bottom, Arcade.SUB);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        if (phase == P_MINI) {
            sub.paint(g, top, w, bottom);
            return;
        }
        if (board || phase >= P_RANK) {
            paintBoard(g, top, w, bottom);
            return;
        }
        if (phase >= P_MINI_IN) {
            paintMini(g, top, w, bottom);
            return;
        }
        int c = choice, y = top + 2, row = lineH + 3, mine = shown(0);
        boolean open = phase == P_OPEN;
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, TEXT[c][0], 8, y, TL);
        g.setColor(Arcade.ACCENT);
        g.drawString(KIND[RULE[c][0]], w - 8, y, TR);
        g.setColor(Arcade.SUB);
        g.drawString(TEXT[c][1], 8, y + row, TL);
        String[] l = lines(c);
        g.setColor(Arcade.TEXT);
        for (int i = 0; i < l.length; i++) g.drawString(l[i], 8, y + (i + 2) * row + 4, TL);
        // the two things: the cursor's has a dark edge, the one handed in is filled
        int oy = y + 5 * row + 12, oh = 2 * lineH + 12;
        for (int side = 0; side < 2; side++) {
            int x = 6 + side * 116;
            if (phase == P_ASK && cur == side || phase != P_ASK && mine == side) {
                g.setColor(Arcade.TEXT);
                g.fillRoundRect(x - 2, oy - 2, 116, oh + 4, 14, 14);
            }
            g.setColor(open || mine == side ? SIDE_PALE[side] : Arcade.WHITE);
            g.fillRoundRect(x, oy, 112, oh, 12, 12);
            g.setColor(SIDE[side]);
            g.fillRoundRect(x + 5, oy + 5, 6, oh - 10, 4, 4);
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, TEXT[c][2 + side], x + 16, oy + 4, TL);
            g.setColor(Arcade.SUB);
            if (open) g.drawString((side == 0 ? left : right) + "명", x + 16, oy + lineH + 7, TL);
            else g.drawString(side == 0 ? "4" : "6", x + 16, oy + lineH + 7, TL);
            if (open) gain(g, gain(c, side, left, right), x + 106, oy + lineH + 7);
        }
        // the table: a face, under it a tile (shut once handed in, the side's colour once open), then the gain
        int gy = oy + oh + 8, rh = Math.min(lineH + 28, (bottom - lineH - 6 - gy) / 2);
        for (int s = 0; s < P; s++) {
            int x = 15 + s % 8 * 30, ry = gy + s / 8 * rh, v = shown(s);
            face(g, s, x, ry + 8, 7);
            if (v >= 0) g.setColor(SIDE[v]);
            else g.setColor(pick[s] >= 0 ? Arcade.SUB : 0xD8DCE2);
            g.fillRoundRect(x - 10, ry + 18, 20, 8, 4, 4);
            if (open) gain(g, gained[s], x + 10, ry + 26);
        }
        String s;
        int color = Arcade.SUB;
        if (phase == P_ASK) {
            s = "4 6 고르고 5 로 내요";
        } else if (phase == P_BOTS) {
            s = "모두 고르고 있어요";
        } else if (phase == P_SHUT) {
            s = "모두 냈어요. 한꺼번에 열어요";
        } else {
            s = gained[0] > 0 ? gained[0] + "점을 받아 " + total[0] + "점이에요" : gained[0] < 0 ? -gained[0] + "점을 잃어 " + total[0] + "점이에요" : "이번에는 점수가 없어요";
            color = gained[0] > 0 ? GOOD : gained[0] < 0 ? BAD : Arcade.TEXT;
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "열여섯이 열 번 고르고", "미니게임을 네 번 해요", "모두 10점으로 시작해서", "점수 순서로 등수가 정해져요"},
            {"몰래 고르기", "두 가지 중 하나를 몰래 골라요", "모두 내면 한꺼번에 열어요", "어느 쪽에 몇 명이 갔는지로", "점수가 정해져요", "15초가 지나면", "표시된 쪽으로 내요"},
            {"선택의 종류", "함께 모으기는 왼쪽이 모여야", "모두가 점수를 받아요", "적은 쪽, 많은 쪽은 사람 수로", "이긴 쪽이 점수를 받아요", "모험은 오른쪽에 몰리면", "오른쪽이 점수를 잃어요"},
            {"미니게임", "두 번 고를 때마다 한 번 해요", "블록 세기와 합 네모 찾기는", "먼저 맞히면 6점, 나머지는 2점", "잔디 조각 깔기는 여덟이서 해요", "기억 족보는 좋은 족보부터", "6, 4, 2, 0점이고 비기면 나눠요"},
            {"등수와 키", "1등부터 6등은 안전해요", "7등부터 14등은 감옥 매치로 가요", "15등과 16등은 탈락이에요", "4 6 으로 고르고 5 로 내요", "# 은 지금 순위예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        for (int side = 0; side < 2; side++) {
            g.setColor(SIDE_PALE[side]);
            g.fillRoundRect(cx - 74 + side * 78, y, 70, 30, 12, 12);
            g.setColor(SIDE[side]);
            g.fillRoundRect(cx - 69 + side * 78, y + 5, 6, 20, 4, 4);
        }
        for (int s = 0; s < 8; s++) {
            face(g, s, cx - 77 + s * 22, y + 46, 7);
            g.setColor(s < 3 ? SIDE[s % 2] : Arcade.SUB);
            g.fillRoundRect(cx - 87 + s * 22, y + 56, 20, 8, 4, 4);
        }
        return 68;
    }
}
