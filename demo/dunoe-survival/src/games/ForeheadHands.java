/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 이마 족보 (G26), one against one, bet as ../BetDuel.java has it. Forty cards, 1 ~ 10 four times, shuffled for
 * every hand; twenty chips each. A hand lays two cards open for both and deals one to each side, which sees the
 * other's card and never its own. A side's hand is its card with the two open ones, from the best: 셋 같음 (all
 * three the same number), 이어짐 (three numbers in a row, 10 and 1 being neighbours), 둘 같음 (its own card the
 * same as one of the open two: the open two alike on their own are nothing), 없음. The same kind: the bigger own
 * card. Level in both, the pot stays. Whoever folds while holding 이어짐 or 셋 같음 pays the other ten chips.
 *
 * A bot is handed the two open cards and the card it sees: never its own (judge()). It tries each of the 37 cards
 * its own could be against the hand it sees. 쉬움 folds when that hand is 둘 같음 or better or its card 8 or
 * more, and matches otherwise; 보통 and 어려움 bet by how often they would win (BetDuel.byOdds()).
 */

import javax.microedition.lcdui.Graphics;

final class ForeheadHands extends BetDuel {
    static final int TOP = 10, COPIES = 4, DECK = TOP * COPIES, FINE = 10;
    static final int NONE = 0, PAIR = 1, RUN = 2, TRIPLE = 3;
    static final String[] KINDS_OF = {"없음", "둘 같음", "이어짐", "셋 같음"};

    final int[] deck = new int[DECK], card = new int[2], open = new int[2];

    int id() {
        return 26;
    }

    int tags() {
        return tags(BET, 0, BUNDLE2);
    }

    String name() {
        return "이마 족보";
    }

    int seats() {
        return 2;
    }

    int stake() {
        return 20;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx - 10, cy - 9, 9, 12, 3, 3);
        g.fillRoundRect(cx + 1, cy - 9, 9, 12, 3, 3);
        Pieces.back(g, cx - 4, cy - 1, 9, 12, BET);
    }

    /** What the two open cards make with an own card: NONE, PAIR, RUN or TRIPLE. */
    static int kind(int a, int b, int own) {
        if (a == b && b == own) return TRIPLE;
        if (a != b && a != own && b != own) {
            for (int s = 1; s <= TOP; s++) { // three in a row from s, 10 going on to 1
                int t = s % TOP + 1, u = t % TOP + 1;
                if ((a == s || b == s || own == s) && (a == t || b == t || own == t) && (a == u || b == u || own == u)) return RUN;
            }
        }
        return own == a || own == b ? PAIR : NONE;
    }

    /** A hand as one number: the kind first, then the own card. */
    static int strength(int a, int b, int own) {
        return kind(a, b, own) * 16 + own;
    }

    void begin() {
        for (int i = 0; i < DECK; i++) deck[i] = i % TOP + 1;
        super.begin();
    }

    void deal() {
        for (int i = 0; i < 4; i++) { // the four cards of the hand, out of all forty
            int j = i + rnd.nextInt(DECK - i), t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
        }
        open[0] = deck[0];
        open[1] = deck[1];
        card[0] = deck[2];
        card[1] = deck[3];
    }

    int showdown() {
        int a = strength(open[0], open[1], card[0]), b = strength(open[0], open[1], card[1]);
        return a > b ? 0 : b > a ? 1 : -1;
    }

    int foldFine(int d) {
        return kind(open[0], open[1], card[d]) >= RUN ? FINE : 0;
    }

    int judge(int d, int r) {
        return judge(d, bot[d], open[0], open[1], card[1 - d], r);
    }

    /** Seat d's turn from what it sees: the two open cards and the other's card. Its own card is not handed in. */
    int judge(int d, int lvl, int a, int b, int theirs, int r) {
        int them = strength(a, b, theirs);
        if (lvl == EASY) return them >= PAIR * 16 || theirs >= 8 ? FOLD : CALL;
        int of = 0, win = 0, lose = 0, fines = 0;
        for (int v = 1; v <= TOP; v++) { // each number its own card could be, as often as it is still out there
            int left = COPIES - (v == a ? 1 : 0) - (v == b ? 1 : 0) - (v == theirs ? 1 : 0), me = strength(a, b, v);
            of += left;
            if (me > them) win += left;
            else if (me < them) lose += left;
            if (me >= RUN * 16) fines += left;
        }
        return byOdds(d, lvl, win, lose, of, fines * FINE, r);
    }

    void cards(Graphics g, int theirY, int myY, int w) {
        int me = 0, op = 1;
        Pieces.face(g, 26, theirY, 48, 64, "" + card[op], KINDS_OF[kind(open[0], open[1], card[op])]);
        if (open() && winner == op) {
            g.setColor(GOOD);
            frame(g, 22, theirY - 4, 56, 72, 3);
        }
        g.setColor(Ui.SUB);
        g.drawString("모두의 카드", 168, theirY, TC);
        for (int i = 0; i < 2; i++) Pieces.face(g, 124 + i * 48, theirY + 15, 40, 49, "" + open[i], null);
        if (open()) Pieces.face(g, 30, myY + 2, 36, 48, "" + card[me], null); // my own card: its back until the hand is open
        else Pieces.back(g, 30, myY + 2, 36, 48, kind());
        if (open() && winner == me) {
            g.setColor(GOOD);
            frame(g, 26, myY - 2, 44, 56, 3);
        }
        g.setColor(open() ? Ui.TEXT : Ui.SUB);
        g.drawString(open() ? "내 족보는 " + KINDS_OF[kind(open[0], open[1], card[me])] : "내 카드는 나만 못 봐요", 80, myY + 20, TL);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드는 1 부터 10 까지 네 벌이에요", "모두가 보는 카드 두 장을 깔고", "한 장씩 받는데", "내 카드는 나만 못 봐요", "석 장으로 족보를 겨뤄요"},
            {"족보", "셋 같음이 가장 높아요", "그다음은 이어짐이에요", "10 과 1 은 이어져요", "그다음은 둘 같음이에요", "내 카드가 깔린 카드와 같아야 해요", "족보가 같으면 내 카드가 큰 쪽"},
            HELP_BET,
            {"벌칙과 비김", "이어짐이나 셋 같음을 들고 접으면", "상대에게 칩 10개를 줘요", "족보도 카드도 같으면", "판돈이 다음 판으로 넘어가요", "판마다 카드를 새로 섞어요"},
            HELP_END,
            HELP_KEYS,
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        String[] run = {"9", "10", "1"};
        for (int i = 0; i < 3; i++) Pieces.face(g, cx - 50 + i * 34, y + 2, 28, 34, run[i], null);
        return 40;
    }
}
