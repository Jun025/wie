/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 앞뒤 카드 (G27), one against one, bet as ../BetDuel.java has it. Fifty cards, each with a number 1 ~ 10 on its
 * front and another on its back, one of them odd and the other even: every odd with every even, either way
 * round. Thirty chips each. A hand deals one card to each side: its front lies open to both, its back is only its
 * owner's to see. Before a side bets it settles in secret which face it will show, and that cannot be changed.
 * When the stakes are level the two chosen faces are compared: the bigger takes the pot, the same leaves it.
 *
 * 양쪽 걸기: instead of one face a side may stake on both, at twice the chips for every unit. It then wins only
 * if both its faces are bigger than what the other shows, and takes ten chips on top of the pot; the other folding
 * pays it those ten as well. One face the same or smaller and it loses, with nothing more to pay.
 *
 * A bot is handed its own two faces, the other's front and whether the other staked on both: never the other's
 * back or which face it chose (judge(), choose()). It tries the five numbers the back it cannot see may be, taking
 * the other to show its bigger face. 쉬움 picks a face at random, folds when the front it sees is 8 or more and
 * matches otherwise. 보통 shows its bigger face and bets by how often that wins. 어려움 also stakes on both when
 * four of the five backs would let it, and reads the other's stake (BetDuel.byOdds()).
 */

import javax.microedition.lcdui.Graphics;

final class TwoFaceCards extends BetDuel {
    static final int CARDS = 50, BONUS = 10;
    static final String[] FACES = {"앞면", "뒷면"};

    /** A card is its front * 16 + its back. */
    final int[] deck = new int[CARDS], front = new int[2], back = new int[2];
    int at;

    int id() {
        return 27;
    }

    int tags() {
        return tags(BET, 0, BUNDLE2);
    }

    String name() {
        return "앞뒤 카드";
    }

    int seats() {
        return 2;
    }

    int stake() {
        return 30;
    }

    void icon(Graphics g, int cx, int cy) {
        Pieces.back(g, cx - 9, cy - 8, 11, 15, BET);
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx - 1, cy - 6, 11, 15, 4, 4);
        g.setColor(Ui.INK);
        g.fillRect(cx + 3, cy - 2, 3, 3);
        g.fillRect(cx + 3, cy + 3, 3, 3);
    }

    /** The i-th of the fifty cards: every odd number with every even one, and each pair both ways round. */
    static int card(int i) {
        int odd = 1 + 2 * (i / 2 / 5), even = 2 + 2 * (i / 2 % 5);
        return i % 2 == 0 ? odd * 16 + even : even * 16 + odd;
    }

    String[] picks() {
        return FACES;
    }

    /** A side knows its own card here, so a big bet on nothing is seen through too often to pay. */
    int bluffs() {
        return 0;
    }

    void begin() {
        at = CARDS; // the first hand shuffles
        super.begin();
    }

    void deal() {
        if (at + 2 > CARDS) {
            for (int i = 0; i < CARDS; i++) deck[i] = card(i);
            for (int i = CARDS - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = deck[i];
                deck[i] = deck[j];
                deck[j] = t;
            }
            at = 0;
        }
        for (int d = 0; d < 2; d++, at++) {
            front[d] = deck[at] >> 4;
            back[d] = deck[at] & 15;
        }
    }

    /** The smallest and the biggest number seat d shows: its chosen face, or both. */
    private int least(int d) {
        return pick[d] == BOTH ? Math.min(front[d], back[d]) : pick[d] == 1 ? back[d] : front[d];
    }

    private int most(int d) {
        return pick[d] == BOTH ? Math.max(front[d], back[d]) : pick[d] == 1 ? back[d] : front[d];
    }

    int showdown() {
        boolean b0 = pick[0] == BOTH, b1 = pick[1] == BOTH;
        // a side that staked on both wins only if both its faces are bigger than all the other shows
        if (b0 && b1) return least(0) > most(1) ? 0 : least(1) > most(0) ? 1 : -1;
        if (b0) return least(0) > most(1) ? 0 : 1;
        if (b1) return least(1) > most(0) ? 1 : 0;
        return most(0) > most(1) ? 0 : most(1) > most(0) ? 1 : -1;
    }

    int winFine(int w) {
        return pick[w] == BOTH ? BONUS : 0;
    }

    int foldFine(int d) {
        return pick[1 - d] == BOTH ? BONUS : 0;
    }

    /** In how many of the five backs the other may hide seat d's own two faces both beat its bigger face. */
    static int bothWins(int myFront, int myBack, int theirFront) {
        int n = 0, low = Math.min(myFront, myBack);
        for (int b = 1 + theirFront % 2; b <= 10; b += 2) if (low > Math.max(theirFront, b)) n++;
        return n;
    }

    int choose(int d, int r) {
        return choose(d, bot[d], front[d], back[d], front[1 - d], r);
    }

    /** Seat d's pick from what it sees: its own two faces and the other's front. */
    int choose(int d, int lvl, int myFront, int myBack, int theirFront, int r) {
        if (lvl == EASY) return r % 2;
        if (lvl == HARD && bothWins(myFront, myBack, theirFront) >= 4 && chips[d] >= 2 * Math.max(1, bet[1 - d])) return BOTH;
        return myBack > myFront ? 1 : 0;
    }

    int judge(int d, int r) {
        return judge(d, bot[d], least(d), front[1 - d], weight[1 - d] == 2, r);
    }

    /**
     * Seat d's turn from what it sees: the least of what it shows itself, the other's front, and whether the other
     * staked on both. The other's back and the face it chose are not handed in.
     */
    int judge(int d, int lvl, int mine, int theirFront, boolean theirBoth, int r) {
        if (lvl == EASY) return theirFront >= 8 ? FOLD : CALL;
        int win = 0, lose = 0;
        boolean both = weight[d] == 2;
        for (int b = 1 + theirFront % 2; b <= 10; b += 2) { // the five numbers its back may be
            int low = Math.min(theirFront, b), high = Math.max(theirFront, b);
            if (both) { // my two faces must both beat what it shows
                if (mine > high) win++;
                else lose++;
            } else if (theirBoth) { // its two faces must both beat mine
                if (low > mine) lose++;
                else win++;
            } else if (mine > high) {
                win++;
            } else if (mine < high) {
                lose++;
            }
        }
        return byOdds(d, lvl, win, lose, 5, theirBoth ? 5 * BONUS : 0, r);
    }

    private void two(Graphics g, int seat, int x, int y, int cw, int ch, boolean seeBack) {
        for (int f = 0; f < 2; f++) {
            int cx = x + f * (cw + 20);
            if (f == 0 || seeBack) Pieces.face(g, cx, y, cw, ch, "" + (f == 0 ? front[seat] : back[seat]), FACES[f]);
            else Pieces.back(g, cx, y, cw, ch, kind());
            boolean chosen = pick[seat] == BOTH || pick[seat] == f;
            if (chosen && open()) {
                g.setColor(winner == seat ? GOOD : Ui.SUB);
                frame(g, cx - 4, y - 4, cw + 8, ch + 8, 3);
            } else if (chosen && seat == 0) { // my own choice, which only I see until the hand is open
                g.setColor(Ui.ACCENT);
                frame(g, cx - 3, y - 3, cw + 6, ch + 6, 2);
            }
        }
    }

    void cards(Graphics g, int theirY, int myY, int w) {
        two(g, 1, w / 2 - 58, theirY, 48, 62, open()); // the other's back: its back until the hand is open
        two(g, 0, w / 2 - 46, myY + 2, 36, 46, true);
    }

    String told() {
        if (pick[winner] == BOTH) return who(winner) + " 양쪽 걸기로 이겼어요. 덤 " + fine + "개";
        return pick[1 - winner] == BOTH ? who(1 - winner) + " 양쪽에 걸었다가 졌어요" : null;
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드의 앞과 뒤에 다른 수가 있어요", "한쪽이 홀수면 다른 쪽은 짝수예요", "앞면은 둘 다 보고", "뒷면은 주인만 봐요", "어느 면으로 겨룰지 몰래 정하고", "칩을 걸어요"},
            {"겨루기", "고른 면끼리 견줘서", "큰 쪽이 판돈을 가져요", "같으면 판돈이 넘어가요", "면은 한번 정하면 못 바꿔요"},
            {"양쪽 걸기", "내 두 면이 모두 이긴다 싶으면", "# 으로 양쪽에 걸어요", "칩이 두 배로 들어요", "두 면이 다 커야 이기고", "이기면 칩 10개를 더 받아요", "상대가 접어도 10개를 받아요"},
            HELP_BET,
            HELP_END,
            {"키와 시간", "4 6 으로 면을 고르고 5 로 정해요", "# 은 양쪽 걸기예요", "2 8 로 할 일을 골라요", "4 6 으로 더 걸 칩 수를 바꿔요", "면 고르기 15초, 걸기 20초예요", "시간이 다 되면 앞면으로 겨루고", "걸기는 맞추거나 칩 1개를 걸어요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        Pieces.face(g, cx - 40, y + 2, 32, 40, "7", FACES[0]);
        Pieces.face(g, cx + 8, y + 2, 32, 40, "4", FACES[1]);
        return 46;
    }
}
