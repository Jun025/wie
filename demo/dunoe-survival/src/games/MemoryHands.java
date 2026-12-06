/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 기억 족보 (G03), the person and three bots. Sixteen cards of a 52-card deck lie face up in
 * a 4x4 for a few seconds (15 쉬움, 10 보통, 6 어려움) and turn over. Three shared cards
 * open, and everyone picks two of the sixteen in secret (20 seconds; two players may pick the
 * same card). Picks open, and the best five-card poker hand out of the two picked and the
 * three shared takes the deal's point. Aces are high, A-2-3-4-5 is a straight, suits never
 * break a tie. Five deals, then more (five at most) while first place is shared.
 *
 * Seats that tie for the best hand each take the point. The plan gave a shared best nothing,
 * which is the one-against-one rule; with four at the table and any two free to pick the same
 * cards, the best hand is shared most of the time (../../test/MemoryHandsCheck prints how
 * often), so nearly every deal scored nothing.
 *
 * A bot's memory is a coin per card: it remembers each of the sixteen with a chance by level
 * (RECALL), and picks the best two of the cards it remembers.
 */

import javax.microedition.lcdui.Graphics;

final class MemoryHands extends Game {
    static final int P = 4, CELLS = 16, DEALS = 5, EXTRA = 5;
    static final int[] SHOW_T = {150, 100, 60};
    /** Per level: the chance in a hundred that a bot remembers a card. */
    static final int[] RECALL = {40, 70, 95};
    static final int PICK_T = 200, OPEN_T = 8, REST_T = 30;
    /** Hands a bot weighs per think() call. */
    static final int PAIRS = 5;
    static final int P_SHOW = 0, P_PICK = 1, P_OPEN = 2, P_REST = 3, P_END = 4;
    static final String[] RANK = {"2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K", "A"};
    static final String[] HAND = {"탑", "원 페어", "투 페어", "트리플", "스트레이트", "플러시", "풀하우스", "포카드", "스트레이트 플러시"};
    static final int RED = Ui.SUIT_RED, BACK = Ui.KIND_LIP[6];

    /** How many deals a game is, and how many more while first place is shared: fewer when it is played small inside 둘 중 하나. */
    int deals = DEALS, extra = EXTRA;
    /** A card is rank + 13 * suit: rank 0 is the two, 12 the ace; suits are spade, heart, diamond, club. */
    final int[] deck = new int[52], board = new int[CELLS], common = new int[3];
    /** Per seat: the two cells picked (the first is -1 if it ran out of time), and whether it is in. */
    final int[][] pick = new int[P][2];
    final boolean[] in = new boolean[P];
    final boolean[][] known = new boolean[P][CELLS];
    final int[] hand = new int[P], points = new int[P];
    /** After a deal opens: the best hand, how many seats hold it, and one of them. */
    int top, winners, winner;
    int phase, deal, wait, opened, cur, nsel;
    final int[] sel = new int[2];
    private int jobSeat, ji, jj, bestV, bestI, bestJ;

    int id() {
        return 3;
    }

    int tags() {
        return tags(MEMORY, 0, BUNDLE1);
    }

    String name() {
        return "기억 족보";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(BACK);
        g.fillRoundRect(cx - 9, cy - 9, 12, 16, 4, 4);
        g.setColor(Ui.SUB);
        g.fillRoundRect(cx - 4, cy - 7, 14, 18, 4, 4);
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx - 3, cy - 6, 12, 16, 4, 4);
        pip(g, 1, cx + 3, cy + 2, 3);
    }

    void begin() {
        for (int s = 0; s < P; s++) points[s] = 0;
        for (int i = 0; i < 52; i++) deck[i] = i;
        deal = 0;
        startDeal();
    }

    private void startDeal() {
        // The first nineteen of a shuffle: sixteen on the board, three shared, so none repeats.
        for (int i = 0; i < CELLS + 3; i++) {
            int j = i + rnd.nextInt(52 - i), t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
            if (i < CELLS) board[i] = deck[i];
            else common[i - CELLS] = deck[i];
        }
        for (int s = 0; s < P; s++) {
            in[s] = false;
            pick[s][0] = pick[s][1] = -1;
            for (int i = 0; i < CELLS; i++) known[s][i] = bot[s] >= 0 && rnd.nextInt(100) < RECALL[bot[s]];
        }
        phase = P_SHOW;
        nsel = winners = 0;
        top = winner = -1;
        clock(SHOW_T[level()]);
    }

    /**
     * How strong five cards are, as one number to compare: the kind of hand, then its ranks in
     * the order that breaks ties (the most repeated first, then the highest). Suits are not in
     * it, so equal ranks tie.
     */
    static int value(int[] c) {
        int[] cnt = new int[13];
        boolean flush = true;
        for (int i = 0; i < 5; i++) {
            cnt[c[i] % 13]++;
            flush &= c[i] / 13 == c[0] / 13;
        }
        int key = 0, kinds = 0, most = 0, top = -1, low = 13;
        for (int n = 4; n > 0; n--) {
            for (int r = 12; r >= 0; r--) {
                if (cnt[r] != n) continue;
                key = key << 4 | r;
                kinds++;
                most = Math.max(most, n);
                top = Math.max(top, r);
                low = Math.min(low, r);
            }
        }
        key <<= 4 * (5 - kinds);
        boolean wheel = kinds == 5 && top == 12 && cnt[0] + cnt[1] + cnt[2] + cnt[3] == 4;
        boolean straight = kinds == 5 && top - low == 4 || wheel;
        if (wheel) key = 3 << 16; // the five is its top card
        int kind = straight && flush ? 8 : most == 4 ? 7 : most == 3 && kinds == 2 ? 6 : flush ? 5 : straight ? 4
            : most == 3 ? 3 : kinds == 3 ? 2 : kinds == 4 ? 1 : 0;
        return kind << 20 | key;
    }

    /** The hand of board cells i and j with the three shared cards. */
    int value(int i, int j) {
        return value(new int[] {board[i], board[j], common[0], common[1], common[2]});
    }

    private boolean allIn() {
        return in[0] && in[1] && in[2] && in[3];
    }

    private void startOpen() {
        for (int s = 0; s < P; s++) hand[s] = pick[s][0] < 0 ? -1 : value(pick[s][0], pick[s][1]);
        phase = P_OPEN;
        opened = 0;
        wait = OPEN_T;
        time = full = 0;
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase != P_PICK || in[0]) return;
        if (act == LEFT || act == RIGHT) cur = cur / 4 * 4 + (cur % 4 + (act == LEFT ? 3 : 1)) % 4;
        else if (act == UP || act == DOWN) cur = (cur + (act == UP ? 12 : 4)) % CELLS;
        else if (act == FIRE) {
            if (nsel > 0 && sel[nsel - 1] == cur) nsel--;
            else if (nsel == 2 && sel[0] == cur) sel[0] = sel[--nsel];
            else if (nsel < 2) sel[nsel++] = cur;
            sound(Sound.MOVE);
        } else if ((act == SOFT || code == '#') && nsel == 2) {
            pick[0][0] = sel[0];
            pick[0][1] = sel[1];
            in[0] = true;
            sound(Sound.GOOD);
            if (allIn()) startOpen();
        }
    }

    void tick() {
        if (phase == P_SHOW) {
            if (timeUp()) {
                phase = P_PICK;
                if (bot[0] < 0) clock(PICK_T);
                jobSeat = ji = 0;
                jj = 1;
                bestV = -1;
                busy = true;
            }
        } else if (phase == P_PICK) {
            if (timeUp()) { // no two cards in time: this deal is lost
                in[0] = true;
                if (allIn()) startOpen();
            }
        } else if (phase == P_OPEN) {
            if (--wait > 0) return;
            wait = OPEN_T;
            sound(Sound.MOVE);
            if (++opened < P) return;
            // Everyone holding the best hand takes the point (the plan gave a shared best nothing: see the header).
            top = -1;
            winners = 0;
            for (int s = 0; s < P; s++) top = Math.max(top, hand[s]);
            for (int s = 0; s < P; s++) {
                if (top < 0 || hand[s] != top) continue;
                points[s]++;
                winners++;
                winner = s;
            }
            sound(hand[0] == top && top >= 0 ? Sound.GOOD : Sound.TOGGLE);
            phase = P_REST;
            wait = REST_T;
        } else if (phase == P_REST) {
            if (--wait > 0) return;
            deal++;
            int firsts = 0;
            for (int s = 0; s < P; s++) if (place(s) == 1) firsts++;
            if (deal >= deals && (firsts == 1 || deal == deals + extra)) {
                phase = P_END;
                over = true;
            } else {
                startDeal();
            }
        }
    }

    /** A bot's pick, PAIRS hands per call: the best two of the cards it remembers, else any two. */
    boolean think() {
        while (jobSeat < P && (bot[jobSeat] < 0 || in[jobSeat])) jobSeat++;
        if (jobSeat == P) {
            if (allIn()) startOpen();
            return true;
        }
        int s = jobSeat;
        for (int n = 0; ji < CELLS - 1 && n < PAIRS; jj++) {
            if (jj >= CELLS) {
                jj = ++ji; // the loop's step makes it ji + 1
                continue;
            }
            if (!known[s][ji] || !known[s][jj]) continue;
            n++;
            int v = value(ji, jj);
            if (v > bestV) {
                bestV = v;
                bestI = ji;
                bestJ = jj;
            }
        }
        if (ji < CELLS - 1) return false;
        if (bestV < 0) {
            bestI = rnd.nextInt(CELLS);
            bestJ = (bestI + 1 + rnd.nextInt(CELLS - 1)) % CELLS;
        }
        pick[s][0] = bestI;
        pick[s][1] = bestJ;
        in[s] = true;
        ji = 0;
        jj = 1;
        bestV = -1;
        return false;
    }

    // ---- result ----
    String soft() {
        return bot[0] < 0 && phase == P_PICK && !in[0] ? "확정" : null;
    }

    String round() {
        int d = over ? deal - 1 : deal;
        return d < deals ? d + 1 + "/" + deals : "연장 " + (d - deals + 1);
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (points[s] > points[seat]) p++;
        return p;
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
    /** A suit mark about 2r wide, centred on (cx, cy). */
    static void pip(Graphics g, int suit, int cx, int cy, int r) {
        pip(g, suit, cx, cy, r, RED, Ui.INK);
    }

    /** The same in the colours given: on a card's face the red is RED and the black INK, on a floor they are BAD and TEXT. */
    static void pip(Graphics g, int suit, int cx, int cy, int r, int red, int black) {
        g.setColor(suit == 1 || suit == 2 ? red : black);
        if (suit == 2) {
            for (int i = 0; i <= r; i++) {
                g.drawLine(cx - i, cy - r + i, cx + i, cy - r + i);
                g.drawLine(cx - i, cy + r - i, cx + i, cy + r - i);
            }
        } else if (suit == 1) {
            g.fillArc(cx - r, cy - r, r + 1, r + 1, 0, 360);
            g.fillArc(cx, cy - r, r + 1, r + 1, 0, 360);
            for (int i = 0; i <= r; i++) g.drawLine(cx - r + i, cy - r / 2 + 1 + i, cx + r - i, cy - r / 2 + 1 + i);
        } else if (suit == 0) {
            for (int i = 0; i <= r; i++) g.drawLine(cx - i, cy - r + i, cx + i, cy - r + i);
            g.fillArc(cx - r, cy - 1, r + 1, r + 1, 0, 360);
            g.fillArc(cx, cy - 1, r + 1, r + 1, 0, 360);
            g.fillRect(cx - 1, cy + r - 2, 2, 3);
        } else {
            g.fillArc(cx - r / 2 - 1, cy - r, r + 1, r + 1, 0, 360);
            g.fillArc(cx - r, cy - 1, r + 1, r + 1, 0, 360);
            g.fillArc(cx, cy - 1, r + 1, r + 1, 0, 360);
            g.fillRect(cx - 1, cy + r - 2, 2, 3);
        }
    }

    /** A card w by h: its face (rank over suit mark), or its back when c < 0. */
    private void card(Graphics g, int x, int y, int w, int h, int c) {
        g.setColor(Ui.SUB);
        g.fillRoundRect(x - 1, y - 1, w + 2, h + 2, 8, 8);
        g.setColor(c < 0 ? BACK : Ui.PAPER);
        g.fillRoundRect(x, y, w, h, 6, 6);
        if (c < 0) {
            g.setColor(Ui.KIND[6]);
            g.drawRoundRect(x + 3, y + 3, w - 7, h - 7, 4, 4);
            return;
        }
        g.setColor(c / 13 == 1 || c / 13 == 2 ? RED : Ui.INK);
        Arcade.bold(g, RANK[c % 13], x + w / 2, y + 1, TC);
        pip(g, c / 13, x + w / 2, y + h - 10, 5);
    }

    /** A card on one text line: suit mark, then rank. */
    private void small(Graphics g, int x, int y, int c) {
        pip(g, c / 13, x + 4, y + lineH / 2, 3, BAD, Ui.TEXT);
        g.drawString(RANK[c % 13], x + 10, y, TL);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, picking = me && phase == P_PICK && !in[0];
        int y0 = top + 4;
        for (int i = 0; i < CELLS; i++) {
            int x = 8 + i % 4 * 34, y = y0 + i / 4 * 41;
            boolean up = phase == P_SHOW || phase >= P_REST;
            for (int s = 0; s < opened && phase == P_OPEN; s++) up |= pick[s][0] >= 0 && (pick[s][0] == i || pick[s][1] == i);
            card(g, x, y, 30, 37, up ? board[i] : -1);
            if (!picking) continue;
            for (int k = 0; k < nsel; k++) {
                if (sel[k] != i) continue;
                g.setColor(WARN);
                frame(g, x - 2, y - 2, 34, 41, 3);
            }
            if (i == cur) {
                g.setColor(Ui.ACCENT);
                frame(g, x + 2, y + 2, 26, 33, 2);
            }
        }
        g.setColor(Ui.SUB);
        g.drawString("함께 쓰는 패", 190, y0, TC);
        for (int i = 0; i < 3; i++) card(g, 150 + i * 28, y0 + lineH + 4, 24, 37, phase == P_SHOW ? -1 : common[i]);
        for (int s = 0; s < P; s++) {
            int y = y0 + 68 + s * 19;
            face(g, s, 158, y + 8, 7);
            g.setColor(Ui.TEXT);
            g.drawString(seat(s), 170, y, TL);
            Arcade.bold(g, points[s] + "점", w - 8, y, TR);
        }
        // What each seat picked and made, opened one seat at a time.
        int y = y0 + 166;
        for (int s = 0; s < P; s++, y += 17) {
            boolean open = phase >= P_REST || phase == P_OPEN && s < opened;
            if (phase < P_OPEN) break;
            if (phase == P_REST && top >= 0 && hand[s] == top) {
                g.setColor(Ui.GOOD_BG);
                g.fillRoundRect(2, y - 1, w - 4, 17, 8, 8);
            }
            face(g, s, 12, y + 8, 7);
            g.setColor(Ui.TEXT);
            g.drawString(seat(s), 24, y, TL);
            if (!open) {
                g.setColor(Ui.SUB);
                g.drawString("?  ?", 76, y, TL);
            } else if (pick[s][0] < 0) {
                g.setColor(BAD);
                g.drawString("못 골랐어요", 76, y, TL);
            } else {
                g.setColor(Ui.TEXT);
                small(g, 74, y, board[pick[s][0]]);
                g.setColor(Ui.TEXT);
                small(g, 104, y, board[pick[s][1]]);
                g.setColor(phase == P_REST && hand[s] == top ? GOOD : Ui.SUB);
                g.drawString(HAND[hand[s] >> 20], w - 6, y, TR);
            }
        }
        String s = null;
        int color = Ui.SUB;
        if (phase == P_SHOW) {
            s = "카드를 외워요";
        } else if (phase == P_PICK) {
            s = picking ? (nsel == 2 ? "왼쪽 키나 # 으로 정해요" : "5 로 두 장을 골라요") : "모두 고를 때까지 기다려요";
        } else if (phase == P_REST) {
            s = winners == 0 ? "아무도 못 골랐어요" : winners == 1 ? who(winner) + " 1점 얻었어요" : "가장 센 " + winners + "명이 1점씩 얻어요";
            color = top >= 0 && hand[0] == top ? GOOD : Ui.TEXT;
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드 열여섯 장을 잠깐 보고", "뒤집힌 뒤에 두 장을 골라요", "고른 두 장에 함께 쓰는", "석 장을 더해 족보를 만들어요", "가장 센 쪽이 1점을 얻어요"},
            {"족보", "스트레이트 플러시", "포카드, 풀하우스", "플러시, 스트레이트", "트리플, 투 페어", "원 페어, 탑", "위에 적힌 것일수록 세요"},
            {"족보 따지기", "A 가 가장 높아요", "A 2 3 4 5 도 스트레이트예요", "무늬로는 승부를 가리지 않아요", "가장 센 패가 여럿이면", "모두 1점씩 얻어요"},
            {"판", "다섯 판을 해요", "1등이 여럿이면 더 해요", "같은 칸을 여럿이 골라도 돼요", "시간 안에 못 고르면", "그 판은 져요"},
            {"키와 시간", "2 4 6 8 로 칸을 옮겨요", "5 로 고르고 다시 5 로 풀어요", "왼쪽 키나 # 으로 정해요", "쉬움 15초, 보통 10초,", "어려움 6초 동안 보여 줘요", "고르기는 20초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        int[] eg = {11, 11 + 13, 11 + 39, 5 + 13, 5 + 26}; // K K K 7 7: a full house
        for (int i = 0; i < 5; i++) card(g, cx - 68 + i * 28, y, 24, 37, eg[i]);
        return 40;
    }
}
