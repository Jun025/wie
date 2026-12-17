/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 아흔아홉 점 (G24), one against one. Each side starts with 99 points. Nine rounds: the one who leads sets in
 * secret how many points to spend (nothing is allowed), the other then does, and the one who spent more wins the
 * round. What was spent is gone either way. Of the other side's spending only two things are seen: whether it
 * was one digit (dark) or two (light), and five lamps that tell what is left (80 and more: five, 60: four,
 * 40: three, 20: two, less: one). The winner leads next; the same number leaves the lead where it was. Five
 * rounds won end the game at once; after nine the one with more rounds wins; level, what is left is thrown
 * away and both get 33 points for three rounds more.
 *
 * What a bot knows of the other side is those two things and who won each round against what it spent itself:
 * from them it keeps the least and the most the other can still have (lo, hi). 쉬움 spends about its points
 * divided by the rounds left. 보통 leads a little above that and answers with just enough to beat the most the
 * other can have spent, when that is within its means. 어려움 splits its points over the rounds it still has to
 * win, gives a round away for nothing while it can afford to, and never pays more than a sure win costs.
 */

import javax.microedition.lcdui.Graphics;

final class NinetyNine extends Game {
    static final int START = 99, ROUNDS = 9, WINS = 5, EXTRA = 3, EXTRA_POINTS = 33, ALL = ROUNDS + EXTRA;
    static final int P_LEAD = 0, P_REPLY = 1, P_DOWN = 2, P_SHOW = 3, P_END = 4;
    static final int MOVE_T = 300, DOWN_T = 6, SHOW_T = 18;

    /** By side: points left, rounds won in the nine, rounds won in the three more, what it spends this round (-1 = not set). */
    final int[] pts = new int[2], wins = new int[2], more = new int[2], spend = new int[2];
    /** By side and round: what was spent (its owner's to know), and the lamps lit after it. By round: who won, -1 for the same. */
    final int[][] histS = new int[2][ALL], histL = new int[2][ALL];
    final int[] histWin = new int[ALL];
    /** By side: the least and the most the other side can have left, from what was seen. */
    final int[] lo = new int[2], hi = new int[2];
    int phase, lead, turn, wait, entry, typed, why, jobSeat;
    boolean extra;

    int id() {
        return 24;
    }

    int tags() {
        return tags(MIND, 0, BUNDLE2);
    }

    String name() {
        return "아흔아홉 점";
    }

    int seats() {
        return 2;
    }

    /** Two digits are light, one is dark. */
    static boolean light(int spent) {
        return spent >= 10;
    }

    /** How many of the five lamps are lit for {@code left} points. */
    static int lamps(int left) {
        return left >= 80 ? 5 : left >= 60 ? 4 : left >= 40 ? 3 : left >= 20 ? 2 : 1;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[MIND - 1]);
        for (int i = 0; i < 3; i++) g.fillArc(cx - 10 + i * 7, cy - 9, 6, 6, 0, 360);
        Pieces.tile(g, cx - 9, cy, 8, 9, true, null);
        Pieces.tile(g, cx + 2, cy, 8, 9, false, null);
    }

    void begin() {
        lead = rnd.nextInt(1000) & 1; // not nextInt(2): that is the seed's top bit, the same for seeds that lie close
        turn = 0;
        extra = false;
        for (int s = 0; s < 2; s++) {
            pts[s] = lo[s] = hi[s] = START;
            wins[s] = more[s] = 0;
            for (int i = 0; i < ALL; i++) histS[s][i] = histL[s][i] = 0;
        }
        for (int i = 0; i < ALL; i++) histWin[i] = -1;
        startRound();
    }

    private void startRound() {
        spend[0] = spend[1] = -1;
        phase = P_LEAD;
        ask(lead);
    }

    private void ask(int s) {
        if (bot[s] >= 0) {
            jobSeat = s;
            busy = true;
        } else {
            clock(MOVE_T);
            entry = -1;
            typed = why = 0;
        }
    }

    /** Seat s sets what it spends; false if it may not (not its move, or more than it has left). */
    boolean submit(int s, int v) {
        if (spend[s] >= 0 || phase != (s == lead ? P_LEAD : P_REPLY) || v < 0 || v > pts[s]) return false;
        spend[s] = v;
        pts[s] -= v;
        time = full = 0;
        sound(Sound.MOVE);
        if (phase == P_LEAD) {
            phase = P_REPLY;
            ask(1 - s);
        } else {
            phase = P_DOWN;
            wait = DOWN_T;
        }
        return true;
    }

    /** The lowest and the highest number of points that light {@code lamp} lamps. */
    static int floor(int lamp) {
        return lamp == 1 ? 0 : lamp * 20 - 20;
    }

    static int ceil(int lamp) {
        return lamp == 5 ? START : lamp * 20 - 1;
    }

    /**
     * What the other side can have spent, as least * 100 + most: it had between {@code lo} and {@code hi} before,
     * what it spent was light or dark, and {@code lamp} lamps are lit after it. Nothing else of it is read.
     */
    static int spent(int lo, int hi, boolean light, int lamp) {
        int a = Math.max(light ? 10 : 0, lo - ceil(lamp)), b = Math.min(light ? START : 9, hi - floor(lamp));
        return a * 100 + Math.max(a, b);
    }

    private void open() {
        int win = spend[0] > spend[1] ? 0 : spend[1] > spend[0] ? 1 : -1;
        if (win >= 0) {
            if (extra) more[win]++;
            else wins[win]++;
            lead = win;
        }
        for (int s = 0; s < 2; s++) {
            histS[s][turn] = spend[s];
            histL[s][turn] = lamps(pts[s]);
            // what seat s now knows of the other: its range, cut by who won against what s spent itself
            int o = 1 - s, range = spent(lo[s], hi[s], light(spend[o]), lamps(pts[o])), a = range / 100, b = range % 100;
            if (win == o) a = Math.max(a, spend[s] + 1);
            else if (win == s) b = Math.min(b, spend[s] - 1);
            else a = b = spend[s];
            int least = Math.max(floor(lamps(pts[o])), lo[s] - Math.max(a, b)), most = Math.min(ceil(lamps(pts[o])), hi[s] - a);
            lo[s] = least;
            hi[s] = Math.max(least, most);
        }
        histWin[turn] = win;
        phase = P_SHOW;
        wait = SHOW_T;
        sound(win == 0 ? Sound.GOOD : win == 1 ? Sound.BAD : Sound.TOGGLE);
        if (win == 0) buzz(40);
    }

    private void next() {
        turn++;
        boolean end;
        if (!extra) {
            end = wins[0] >= WINS || wins[1] >= WINS || turn == ROUNDS && wins[0] != wins[1];
            if (!end && turn == ROUNDS) { // level: what is left is thrown away
                extra = true;
                for (int s = 0; s < 2; s++) pts[s] = lo[s] = hi[s] = EXTRA_POINTS;
            }
        } else {
            end = turn == ALL || Math.abs(more[0] - more[1]) > ALL - turn;
        }
        if (end) {
            phase = P_END;
            over = true;
        } else {
            startRound();
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || spend[0] >= 0 || phase != (lead == 0 ? P_LEAD : P_REPLY)) return;
        if (code >= '0' && code <= '9') {
            if (typed < 2) {
                entry = Math.max(0, entry) * 10 + code - '0';
                typed++;
            }
            why = 0;
        } else if (code == '*') {
            if (typed > 0) entry = --typed == 0 ? -1 : entry / 10;
            why = 0;
        } else if (code == '#' || act == FIRE || act == SOFT) {
            if (submit(0, Math.max(0, entry))) return;
            why = 1;
            sound(Sound.BAD);
        }
    }

    String soft() {
        return bot[0] < 0 && spend[0] < 0 && phase == (lead == 0 ? P_LEAD : P_REPLY) ? "정하기" : null;
    }

    void tick() {
        if (phase == P_LEAD || phase == P_REPLY) {
            if (timeUp()) submit(0, 0); // out of time: nothing is spent
        } else if (phase == P_DOWN) {
            if (--wait == 0) open();
        } else if (phase == P_SHOW && --wait == 0) {
            next();
        }
    }

    // ---- the bots ----
    /**
     * What a bot spends when it leads. It is handed its own points, the rounds left with this one, how many of
     * them it and the other still have to win, and the most the other side can have left: nothing else of it.
     */
    static int leading(int lvl, int pts, int left, int need, int otherNeed, int otherMost, int r) {
        int even = pts / left;
        if (lvl == EASY) return Math.min(pts, even / 2 + r % (even + 1));
        if (lvl == NORMAL) return Math.min(pts, even + r % (even / 2 + 2));
        int each = pts / Math.max(1, Math.min(need, left));
        if (left > need && otherNeed > 2 && r % 100 < 35) return 0; // a round given away: the other pays to take it
        int v = each - each / 6 + r / 100 % (each / 3 + 1);
        if (v >= 10 && v <= 12 && r / 7 % 2 == 0) v = 9; // the most that still looks small
        return Math.min(pts, Math.min(v, otherMost + 1));
    }

    /** What a bot spends when it answers: as leading(), and the least and the most the other can have spent this round. */
    static int answering(int lvl, int pts, int left, int need, int otherNeed, int a, int b, int r) {
        int even = pts / left;
        if (lvl == EASY) return Math.min(pts, even / 2 + r % (even + 1));
        if (lvl == NORMAL) {
            int means = Math.min(pts, 2 * even + 4);
            return b + 1 <= means ? b + 1 : a + 1 <= means ? Math.min(means, (a + b) / 2 + 1) : 0;
        }
        int each = pts / Math.max(1, Math.min(need, left)), sure = b + 1;
        if (sure <= each + each / 3 + 1) return Math.min(pts, sure);
        if (left > need && otherNeed > 1) return 0; // too dear: let it go
        return Math.min(pts, Math.max((a + b) / 2 + 1, Math.min(each, sure)));
    }

    boolean think() {
        int s = jobSeat, o = 1 - s, r = rnd.nextInt(10000);
        int left = (extra ? ALL : ROUNDS) - turn, need = extra ? 2 - more[s] : WINS - wins[s], otherNeed = extra ? 2 - more[o] : WINS - wins[o];
        int v;
        if (phase == P_LEAD) {
            v = leading(bot[s], pts[s], left, Math.max(1, need), Math.max(1, otherNeed), hi[s], r);
        } else {
            int range = spent(lo[s], hi[s], light(spend[o]), lamps(pts[o]));
            v = answering(bot[s], pts[s], left, Math.max(1, need), Math.max(1, otherNeed), range / 100, range % 100, r);
        }
        busy = false;
        submit(s, Math.max(0, Math.min(pts[s], v)));
        return !busy;
    }

    // ---- result ----
    /** The round being played, or once the game is over the last one that was. */
    String round() {
        int r = over ? turn : turn + 1;
        return extra ? "더 " + Math.min(r - ROUNDS, EXTRA) + "/" + EXTRA : Math.min(r, ROUNDS) + "/" + ROUNDS;
    }

    int place(int seat) {
        return wins[seat] * 10 + more[seat] >= wins[1 - seat] * 10 + more[1 - seat] ? 1 : 2;
    }

    String note(int seat) {
        return wins[seat] + more[seat] + "판 이김";
    }

    int score() {
        return wins[0] + more[0];
    }

    String scoreText(int v) {
        return v + "판 이김";
    }

    // ---- painting ----
    private void lampRow(Graphics g, int x, int y, int lit) {
        for (int i = 0; i < 5; i++) {
            g.setColor(i < lit ? tint() : Ui.LINE);
            g.fillArc(x + i * 14, y, 11, 11, 0, 360);
        }
    }

    /** A side's spending so far, a tile a round: dark or light, and its number where the person may know it. */
    private void record(Graphics g, int s, int y, boolean numbers) {
        int n = extra ? ALL : ROUNDS, step = extra ? 19 : 25, tw = extra ? 17 : 22;
        for (int t = 0; t < n; t++) {
            int x = (extra ? 7 : 9) + t * step;
            boolean done = t < turn || t == turn && phase != P_END && (phase == P_SHOW || spend[s] >= 0);
            if (!done) {
                Pieces.hole(g, x, y, tw, 16, null);
                continue;
            }
            int v = t == turn && phase != P_SHOW ? spend[s] : histS[s][t];
            Pieces.tile(g, x, y, tw, 16, !light(v), numbers ? "" + v : null);
            if (t < turn && histWin[t] == s || t == turn && phase == P_SHOW && histWin[t] == s) {
                g.setColor(GOOD);
                frame(g, x - 2, y - 2, tw + 4, 20, 2);
            }
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int me = 0, op = 1, y = top + 4;
        boolean myMove = bot[me] < 0 && spend[me] < 0 && phase == (lead == me ? P_LEAD : P_REPLY);
        face(g, op, 18, y + 8, 8);
        g.setColor(Ui.TEXT);
        g.drawString(seat(op), 32, y, TL);
        lampRow(g, 96, y, lamps(pts[op]));
        g.setColor(Ui.TEXT);
        Arcade.bold(g, wins[op] + more[op] + "승", w - 12, y, TR);
        y += lineH + 8;
        record(g, op, y, over); // the other side's numbers: only once the game is over
        y += 24;
        record(g, me, y, true);
        // this round: what each has set, the other side's as its colour only
        y += 26;
        for (int s = 0; s < 2; s++) {
            int x = s == op ? w / 2 - 58 : w / 2 + 14;
            if (spend[s] < 0 || phase == P_END) Pieces.hole(g, x, y, 44, 40, null);
            else Pieces.tile(g, x, y, 44, 40, !light(spend[s]), s == me ? "" + spend[s] : null);
            if (phase == P_SHOW && histWin[turn] == s) {
                g.setColor(GOOD);
                frame(g, x - 4, y - 4, 52, 48, 3);
            }
            g.setColor(Ui.SUB);
            g.drawString(seat(s), x + 22, y + 46, TC);
        }
        g.setColor(Ui.SUB);
        if (phase != P_SHOW) g.drawString("대", w / 2, y + 14, TC);
        else if (histWin[turn] < 0) g.drawString("같아요", w / 2, y + 46, TC);
        y += 64;
        face(g, me, 18, y + 8, 8);
        g.setColor(Ui.TEXT);
        g.drawString(seat(me), 32, y, TL);
        lampRow(g, 96, y, lamps(pts[me]));
        g.setColor(Ui.TEXT);
        Arcade.bold(g, wins[me] + more[me] + "승", w - 12, y, TR);
        y += lineH + 8;
        Ui.panel(g, 8, y, w - 16, 46);
        g.setColor(Ui.SUB);
        g.drawString("남은 점수", 18, y + 6, TL);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, pts[me] + "점", 18, y + 8 + lineH, TL);
        g.setColor(Ui.SUB);
        g.drawString("쓸 점수", w / 2 + 8, y + 6, TL);
        Ui.pill(g, w / 2 + 6, y + 6 + lineH, 60, lineH + 8, myMove ? Ui.ACCENT : Ui.RAISED);
        g.setColor(myMove ? Ui.INK : Ui.SUB);
        Arcade.bold(g, myMove ? (entry < 0 ? "_" : entry + "_") : spend[me] >= 0 && phase != P_END ? "" + spend[me] : "", w / 2 + 36, y + 10 + lineH, TC);
        String s;
        int color = Ui.SUB;
        if (myMove) {
            s = why > 0 ? "남은 점수보다 많아요" : phase == P_LEAD ? "숫자를 넣고 # 으로 정해요" : (light(spend[op]) ? "흰색" : "검정") + "이에요. 숫자 넣고 #";
            if (why > 0) color = BAD;
        } else if (phase == P_LEAD || phase == P_REPLY) {
            s = who(op) + " 정하고 있어요";
        } else if (phase == P_DOWN) {
            s = "점수를 겨뤄요";
        } else if (phase == P_SHOW) {
            s = histWin[turn] < 0 ? "같은 점수라 아무도 못 이겼어요" : who(histWin[turn]) + " 이겼어요";
            color = histWin[turn] == me ? GOOD : Ui.TEXT;
        } else {
            s = "쓴 점수를 모두 열었어요";
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "둘 다 99점으로 시작해요", "판마다 쓸 점수를 몰래 정해요", "더 많이 쓴 쪽이 그 판을 이겨요", "쓴 점수는 이기든 지든 사라져요", "먼저 다섯 판을 이기면 이겨요"},
            {"보이는 것", "상대가 쓴 점수는 색만 보여요", "한 자리 수면 검정이에요", "두 자리 수면 흰색이에요", "남은 점수는 등으로만 보여요"},
            {"등 다섯 개", "80점부터는 등이 다섯 개예요", "60점부터는 네 개예요", "40점부터는 세 개예요", "20점부터는 두 개예요", "그보다 적으면 한 개예요"},
            {"순서와 끝", "이긴 쪽이 다음에 먼저 정해요", "같은 점수면 순서가 그대로예요", "아홉 판 뒤에는 많이 이긴 쪽이 이겨요", "같으면 33점씩 받아 세 판을 더 해요", "그 세 판은 따로 세요", "두 판을 먼저 이기면 끝나요", "그래도 같으면 비겨요"},
            {"키와 시간", "숫자키로 두 자리까지 넣어요", "* 로 지우고 # 으로 정해요", "남은 점수보다 많이는 못 써요", "한 번에 30초예요", "시간이 다 되면 0 점을 써요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        Pieces.tile(g, cx - 80, y + 2, 30, 24, true, "9");
        Pieces.tile(g, cx - 44, y + 2, 30, 24, false, "10");
        lampRow(g, cx + 6, y + 8, 4);
        return 30;
    }
}
