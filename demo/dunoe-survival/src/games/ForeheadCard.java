/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 이마 카드 (G25), one against one, bet as ../BetDuel.java has it. Twenty cards, 1 ~ 10 twice; thirty chips each.
 * A hand deals one card to each side, and a side sees the other's card, never its own. The bigger card takes the
 * pot; the same number leaves it for the next hand. Whoever folds while holding a 10 pays the other ten chips
 * (or all it has). When the twenty cards are used they are shuffled again.
 *
 * A bot is handed the card it sees and the cards that have come out of this deck: never its own (judge()).
 * 쉬움 folds when the card it sees is 8 or more and matches otherwise. 보통 counts what its own card can still
 * be and bets by how often that beats the card it sees. 어려움 also reads the other's stake (someone who stakes
 * two or more has seen a small card) and bets on nothing now and then: BetDuel.byOdds().
 * On 쉬움 the cards that have come out are listed for the person.
 */

import javax.microedition.lcdui.Graphics;

final class ForeheadCard extends BetDuel {
    static final int TOP = 10, COPIES = 2, DECK = TOP * COPIES, FINE = 10;

    final int[] deck = new int[DECK], card = new int[2];
    /** By number: how many of it have been shown since the deck was shuffled. */
    final int[] seen = new int[TOP + 1];
    /** The next card of the deck. */
    int at;

    int id() {
        return 25;
    }

    int tags() {
        return tags(BET, 0, BUNDLE2);
    }

    String name() {
        return "이마 카드";
    }

    int seats() {
        return 2;
    }

    int stake() {
        return 30;
    }

    void icon(Graphics g, int cx, int cy) {
        Pieces.back(g, cx - 9, cy - 9, 11, 15, BET);
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx, cy - 5, 11, 15, 4, 4);
        g.setColor(Ui.INK);
        g.fillRect(cx + 4, cy, 3, 5);
    }

    void begin() {
        at = DECK; // the first hand shuffles
        super.begin();
    }

    void deal() {
        if (at + 2 > DECK) {
            for (int i = 0; i < DECK; i++) deck[i] = i % TOP + 1;
            for (int i = DECK - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = deck[i];
                deck[i] = deck[j];
                deck[j] = t;
            }
            for (int v = 0; v <= TOP; v++) seen[v] = 0;
            at = 0;
        }
        card[0] = deck[at++];
        card[1] = deck[at++];
    }

    int showdown() {
        return card[0] > card[1] ? 0 : card[1] > card[0] ? 1 : -1;
    }

    void shown() {
        seen[card[0]]++;
        seen[card[1]]++;
    }

    int foldFine(int d) {
        return card[d] == TOP ? FINE : 0;
    }

    int judge(int d, int r) {
        return judge(d, bot[d], card[1 - d], seen, r);
    }

    /** Seat d's turn from what it sees: the other's card and the cards that have come out. Its own card is not handed in. */
    int judge(int d, int lvl, int theirs, int[] out, int r) {
        if (lvl == EASY) return theirs >= 8 ? FOLD : CALL;
        int[] left = new int[TOP + 1];
        int of = 0, win = 0, lose = 0;
        for (int v = 1; v <= TOP; v++) of += left[v] = COPIES - out[v] - (v == theirs ? 1 : 0);
        for (int v = 1; v <= TOP; v++) {
            if (v > theirs) win += left[v];
            else if (v < theirs) lose += left[v];
        }
        return byOdds(d, lvl, win, lose, of, left[TOP] * FINE, r);
    }

    void cards(Graphics g, int theirY, int myY, int w) {
        int me = 0, op = 1;
        Pieces.face(g, w / 2 - 24, theirY, 48, 64, "" + card[op], null);
        if (open() && winner == op) {
            g.setColor(GOOD);
            frame(g, w / 2 - 28, theirY - 4, 56, 72, 3);
        }
        if (open()) Pieces.face(g, 30, myY + 2, 36, 48, "" + card[me], null); // my own card: its back until the hand is open
        else Pieces.back(g, 30, myY + 2, 36, 48, kind());
        if (open() && winner == me) {
            g.setColor(GOOD);
            frame(g, 26, myY - 2, 44, 56, 3);
        }
        if (level() == EASY) {
            g.setColor(Ui.SUB);
            g.drawString("나온 카드", 80, myY, TL);
            for (int v = 1; v <= TOP; v++) {
                g.setColor(seen[v] < COPIES ? Ui.TEXT : Ui.FAINT);
                g.drawString("" + v, 87 + (v - 1) * 15, myY + 15, TC);
                g.setColor(Ui.SUB);
                g.drawString("" + seen[v], 87 + (v - 1) * 15, myY + 29, TC);
            }
        } else {
            g.setColor(Ui.SUB);
            g.drawString(open() ? "내 카드예요" : "내 카드는 나만 못 봐요", 80, myY + 20, TL);
        }
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드는 1 부터 10 까지 두 벌이에요", "한 장씩 받는데", "내 카드는 나만 못 봐요", "상대 카드를 보고 칩을 걸어요", "큰 수를 든 쪽이 판돈을 가져요"},
            HELP_BET,
            {"벌칙과 비김", "10 을 들고 접으면", "상대에게 칩 10개를 줘요", "같은 수면 판돈이", "다음 판으로 넘어가요", "스무 장을 다 쓰면 다시 섞어요"},
            HELP_END,
            HELP_KEYS,
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        Pieces.face(g, cx - 34, y + 2, 28, 38, "7", null);
        Pieces.back(g, cx + 6, y + 2, 28, 38, BET);
        return 44;
    }
}
