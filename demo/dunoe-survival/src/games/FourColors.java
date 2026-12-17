/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 네 색 네 수 (G39): the person against one rival, and six more who only swap cards. 26 cards: four colours
 * with 1 ~ 6, and two 0 cards. The two get four each (a whole new hand from the stock, twice at the most), the
 * six get three each. The aim is four cards of four colours and four numbers (a 0 card is its own colour and its
 * own number), with the highest sum.
 *
 * The two open one card each, at the same time. Then, from the one who goes first and in turn, each swaps one
 * unopened card with one of the six or lets the turn go; when both let it go one after the other the next card
 * is opened. The card given is shown to all, the card received only to who gets it. An opened card cannot be
 * swapped, and each of the six swaps with a player once. Before the fourth card is opened a player must have
 * swapped with all six: once three cards are open a turn cannot be let go while a swap is owed (and the clock
 * swaps the first unopened card with the first of the six left). Then all is opened.
 *
 * What one of the six gives is fixed (gives()): a 0 card if it has one; else its best card for the taker's hand,
 * the highest that shares no colour and no number with the taker's open cards; else its highest; level, red
 * before blue before yellow before green. Both hands complete: the higher sum, then the highest card. One
 * complete: that one. Neither: the higher sum.
 *
 * The rival knows its own hand, the open cards, and of the six's cards only those it saw go to them and that
 * cannot have left since (knows). 쉬움 swaps or lets go at random. 보통 gives away the card that fits its hand
 * least and finishes its six swaps while two cards are still unopened. 어려움 does the same and picks whom to
 * swap with: for each of the six left it counts what that one would hand over out of the cards it cannot see, by
 * the fixed rule and by how likely each card is to be there (think(), six cards a slice). While more swaps are
 * owed it goes to the one it expects least of, a 0 card it holds going first; for its last swap it weighs both
 * unopened cards and takes what leaves the best hand.
 *
 * Away from 세부기획 문서의 G39 절: a new hand is drawn from the eighteen cards not yet dealt to the six (the old
 * four go back among them), which the plan leaves open; and how the six swaps are enforced, above.
 */

import javax.microedition.lcdui.Graphics;

final class FourColors extends Game {
    static final int CARDS = 26, HAND = 4, PARTNERS = 6, HELD = 3, REDEALS = 2, ZERO = 24, STOCK = 2 * HAND;
    static final int P_REDEAL = 0, P_OPEN = 1, P_FLIP = 2, P_SWAP = 3, P_SHOW = 4, P_END = 5;
    static final int REDEAL_T = 150, OPEN_T = 150, SWAP_T = 200, FLIP_T = 15, HOLD_T = 15, PASS_T = 6, SHOW_T = 40;
    static final int J_REDEAL = 0, J_OPEN = 1, J_SWAP = 2;
    static final String[] COLOUR = {"빨강", "파랑", "노랑", "초록"};
    /** The four colours, each with a form of its own (a disc, a square, a triangle, a diamond), so no card is told by colour alone. */
    static final int[] HUES = {Ui.HUE[0], Ui.HUE[1], Ui.HUE[3], Ui.HUE[2]};

    /** All 26 as dealt: the two hands, then the stock that becomes the six's cards. A card is colour * 6 + number - 1, or one of the two 0 cards (24, 25). */
    final int[] deck = new int[CARDS];
    final int[][] hand = new int[2][HAND], held = new int[PARTNERS][HELD];
    final boolean[][] open = new boolean[2][HAND], used = new boolean[2][PARTNERS];
    /** By player: which cards of each of the six it knows. A card given is seen by both; when one of the six swaps, the other player no longer knows what it kept. */
    final boolean[][][] knows = new boolean[2][PARTNERS][HELD];
    /** By player: new hands taken, the card picked to open (-1 = not yet), the card just received (-1 = none). */
    final int[] redeals = new int[2], pick = new int[2], fresh = new int[2];
    int phase, lead, turn, opened, passes, hold, wait, cc, cp, refT;
    /** The last thing done in a swap turn: by whom (-1 = nothing yet), whether the turn was let go, and else which card of the hand went to which of the six. */
    int lastBy, lastTo, lastGave, lastSlot;
    boolean lastPass;
    // ---- a bot's turn: the job, and for 어려움 the cards it cannot see in the order one of the six would give them ----
    int job, jobAt;
    private final int[] oc = new int[HAND], tmp = new int[HAND], pool = new int[CARDS], prank = new int[CARDS];
    private int no, np, pair, at, unknown, knownRank, knownCard, bestH, bestP, only;
    private long acc, rest, total, best;

    int id() {
        return 39;
    }

    int tags() {
        return tags(DEDUCE, 0, BUNDLE2);
    }

    String name() {
        return "네 색 네 수";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int c = 0; c < 4; c++) {
            g.setColor(HUES[c]);
            g.fillRect(cx - 9 + c % 2 * 10, cy - 9 + c / 2 * 10, 8, 8);
        }
    }

    // ---- the cards ----
    static int num(int c) {
        return c >= ZERO ? 0 : c % 6 + 1;
    }

    /** 0 ~ 3, or -1 for a 0 card: a colour of its own. */
    static int col(int c) {
        return c >= ZERO ? -1 : c / 6;
    }

    /** Whether two cards cannot stand in one finished hand: the same number, or the same colour. */
    static boolean clash(int a, int b) {
        return num(a) == num(b) || col(a) >= 0 && col(a) == col(b);
    }

    /** To a bot a card it can keep is worth KEPT and SUM for each of its number, and a finished hand DONE more: a card more comes before a higher sum. */
    static final int KEPT = 100, SUM = 10, DONE = 200;

    /** The best set among four cards that could stand in a finished hand: what it is worth * 16 + which cards. */
    static int bestSet(int[] h) {
        int best = 0;
        for (int m = 1; m < 16; m++) {
            int v = 0;
            boolean ok = true;
            for (int i = 0; i < HAND && ok; i++) {
                if ((m >> i & 1) == 0) continue;
                v += KEPT + SUM * num(h[i]);
                for (int j = 0; j < i; j++) if ((m >> j & 1) != 0 && clash(h[i], h[j])) ok = false;
            }
            if (ok && m == 15) v += DONE;
            if (ok && v * 16 + m > best) best = v * 16 + m;
        }
        return best;
    }

    /** What four cards are worth to a bot. */
    static int eval(int[] h) {
        return bestSet(h) / 16;
    }

    /** How many of four cards could stand together in a finished hand. */
    static int fit(int[] h) {
        int m = bestSet(h) % 16;
        return (m & 1) + (m >> 1 & 1) + (m >> 2 & 1) + (m >> 3);
    }

    /** Four colours and four numbers. */
    static boolean complete(int[] h) {
        return bestSet(h) % 16 == 15;
    }

    static int sum(int[] h) {
        return num(h[0]) + num(h[1]) + num(h[2]) + num(h[3]);
    }

    static int top(int[] h) {
        return Math.max(Math.max(num(h[0]), num(h[1])), Math.max(num(h[2]), num(h[3])));
    }

    /** Over 0 when hand a wins, under 0 when b does: complete before not; then the sum; between two complete hands then the highest card. */
    static int beats(int[] a, int[] b) {
        boolean ca = complete(a), cb = complete(b);
        if (ca != cb) return ca ? 1 : -1;
        if (sum(a) != sum(b) || !ca) return sum(a) - sum(b);
        return top(a) - top(b);
    }

    /**
     * How soon one of the six gives card c to a taker whose open cards are oc[0..n): a 0 card first, then the cards that
     * share no colour and no number with those, then the rest; within each the higher number, and red blue yellow green.
     */
    static int rank(int c, int[] oc, int n) {
        if (c >= ZERO) return 1000 + c;
        boolean fits = true;
        for (int i = 0; i < n; i++) if (clash(c, oc[i])) fits = false;
        return (fits ? 500 : 0) + num(c) * 10 + 3 - col(c);
    }

    /** Which of its three cards one of the six gives. */
    static int gives(int[] cards, int[] oc, int n) {
        int g = 0;
        for (int s = 1; s < HELD; s++) if (rank(cards[s], oc, n) > rank(cards[g], oc, n)) g = s;
        return g;
    }

    /** x choose k for k up to 3. */
    static long ways(int x, int k) {
        return k < 0 || x < k ? 0 : k == 0 ? 1 : k == 1 ? x : k == 2 ? (long) x * (x - 1) / 2 : (long) x * (x - 1) * (x - 2) / 6;
    }

    static String cardName(int c) {
        return c >= ZERO ? "0" : COLOUR[col(c)] + " " + num(c);
    }

    // ---- a round ----
    void begin() {
        for (int i = 0; i < CARDS; i++) deck[i] = i;
        for (int i = CARDS - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
        }
        for (int d = 0; d < 2; d++) {
            for (int i = 0; i < HAND; i++) {
                hand[d][i] = deck[d * HAND + i];
                open[d][i] = false;
            }
            for (int p = 0; p < PARTNERS; p++) {
                used[d][p] = false;
                for (int s = 0; s < HELD; s++) knows[d][p][s] = false;
            }
            redeals[d] = 0;
            pick[d] = fresh[d] = -1;
        }
        for (int p = 0; p < PARTNERS; p++) for (int s = 0; s < HELD; s++) held[p][s] = -1;
        lead = rnd.nextInt(2);
        opened = passes = hold = wait = cc = cp = refT = 0;
        lastBy = -1;
        lastPass = false;
        phase = P_REDEAL;
        askRedeal(lead);
    }

    private void job(int j) {
        job = j;
        jobAt = 0;
        busy = true;
    }

    private void askRedeal(int d) {
        turn = d;
        if (bot[d] >= 0) job(J_REDEAL);
        else clock(REDEAL_T);
    }

    /** Player d hands its four back to the stock and draws four others. Twice at the most. */
    boolean redeal(int d) {
        if (phase != P_REDEAL || d != turn || redeals[d] >= REDEALS) return false;
        for (int i = 0; i < HAND; i++) {
            int j = STOCK + i + rnd.nextInt(CARDS - STOCK - i), t = deck[j];
            deck[j] = deck[STOCK + i];
            deck[STOCK + i] = deck[d * HAND + i];
            hand[d][i] = deck[d * HAND + i] = t;
        }
        redeals[d]++;
        sound(Sound.MOVE);
        return true;
    }

    /** Player d keeps the hand: the other's turn to look, and after both the six get their cards and the first card is opened. */
    void keep(int d) {
        if (phase != P_REDEAL || d != turn) return;
        time = full = 0;
        if (d == lead) {
            askRedeal(1 - lead);
            return;
        }
        for (int p = 0; p < PARTNERS; p++) for (int s = 0; s < HELD; s++) held[p][s] = deck[STOCK + p * HELD + s];
        toOpen();
    }

    int hidden(int d) {
        return first(d, 0, 1);
    }

    /** The unopened card of d at or after i, going by dir. */
    private int first(int d, int i, int dir) {
        for (int k = 0; k < HAND; k++, i = (i + dir + HAND) % HAND) if (!open[d][i]) return i;
        return 0;
    }

    /** The first of the six that d has not swapped with, at or after p going by dir (-1 = none). */
    int unused(int d, int p, int dir) {
        for (int k = 0; k < PARTNERS; k++, p = (p + dir + PARTNERS) % PARTNERS) if (!used[d][p]) return p;
        return -1;
    }

    /** How many of the six d has still to swap with. */
    int owed(int d) {
        int n = 0;
        for (int p = 0; p < PARTNERS; p++) if (!used[d][p]) n++;
        return n;
    }

    private void toOpen() {
        time = full = 0;
        if (opened == HAND - 1) { // the last card opens itself
            pick[0] = hidden(0);
            pick[1] = hidden(1);
            flip();
            return;
        }
        phase = P_OPEN;
        pick[0] = pick[1] = -1;
        if (bot[0] >= 0 || bot[1] >= 0) {
            job(J_OPEN);
        } else {
            cc = hidden(0);
            clock(OPEN_T);
        }
    }

    /** Player d picks card i to open. Both picked: both are opened at once. */
    boolean choose(int d, int i) {
        if (phase != P_OPEN || pick[d] >= 0 || open[d][i]) return false;
        pick[d] = i;
        if (pick[1 - d] >= 0) flip();
        return true;
    }

    private void flip() {
        open[0][pick[0]] = open[1][pick[1]] = true;
        opened++;
        fresh[0] = fresh[1] = -1;
        phase = P_FLIP;
        wait = FLIP_T;
        time = full = 0;
        sound(Sound.TOGGLE);
    }

    private void startTurn(int d) {
        turn = d;
        if (owed(d) == 0) { // nothing left to swap: the turn goes by itself
            passes++;
            advance();
        } else if (bot[d] >= 0) {
            job(J_SWAP);
        } else {
            cc = first(d, cc, 1);
            cp = unused(d, cp, 1);
            clock(SWAP_T);
        }
    }

    private void advance() {
        if (passes >= 2) toOpen();
        else startTurn(1 - turn);
    }

    /** Player d gives its card i to p of the six and gets what p gives by the rule. */
    boolean swap(int d, int i, int p) {
        if (phase != P_SWAP || d != turn || hold > 0 || open[d][i] || used[d][p]) return false;
        no = 0;
        for (int k = 0; k < HAND; k++) if (open[d][k]) oc[no++] = hand[d][k];
        int s = gives(held[p], oc, no), got = held[p][s];
        lastGave = held[p][s] = hand[d][i];
        hand[d][i] = got;
        used[d][p] = true;
        for (int k = 0; k < HELD; k++) knows[1 - d][p][k] = false; // the other cannot tell which card left
        knows[0][p][s] = knows[1][p][s] = true; // the card given is seen by both
        lastBy = d;
        lastTo = p;
        lastSlot = fresh[d] = i;
        lastPass = false;
        passes = 0;
        hold = HOLD_T;
        time = full = 0;
        sound(d == 0 ? Sound.GOOD : Sound.MOVE);
        return true;
    }

    /** Player d lets the turn go. Refused once three cards are open and a swap is still owed. */
    boolean pass(int d) {
        if (phase != P_SWAP || d != turn || hold > 0 || opened == HAND - 1 && owed(d) > 0) return false;
        passes++;
        lastBy = d;
        lastPass = true;
        fresh[d] = -1;
        hold = PASS_T;
        time = full = 0;
        return true;
    }

    // ---- the bots ----
    boolean think() {
        busy = false; // whatever this slice keeps going or opens says so again
        if (job == J_REDEAL) {
            int d = turn;
            boolean again = redeals[d] < REDEALS && (bot[d] == EASY ? rnd.nextInt(100) < 30 : fit(hand[d]) < 3);
            if (again) {
                redeal(d);
                busy = true;
            } else {
                keep(d);
            }
        } else if (job == J_OPEN) {
            for (int d = 0; d < 2; d++) if (bot[d] >= 0) pick[d] = toShow(d);
            if (pick[0] >= 0 && pick[1] >= 0) {
                flip();
            } else {
                cc = hidden(0);
                clock(OPEN_T);
            }
        } else {
            decide();
        }
        return !busy;
    }

    /** The card bot d opens: 쉬움 any, the others the highest card of the set they mean to keep. */
    private int toShow(int d) {
        int set = bestSet(hand[d]) % 16, pickI = -1, r = rnd.nextInt(HAND);
        for (int k = 0; k < HAND; k++) {
            int i = (r + k) % HAND;
            if (open[d][i]) continue;
            if (pickI < 0 || bot[d] != EASY && worth(d, i, set) > worth(d, pickI, set)) pickI = i;
        }
        return pickI;
    }

    private int worth(int d, int i, int set) {
        if (bot[d] == HARD && hand[d][i] >= ZERO) return -1; // 어려움 never means to keep a 0 card while it can still give it away
        return ((set >> i & 1) != 0 ? 100 : 0) + num(hand[d][i]);
    }

    private void decide() {
        int d = turn, lvl = bot[d];
        boolean may = opened < HAND - 1;
        if (lvl == EASY) {
            if (may && rnd.nextInt(2) == 0) pass(d);
            else swap(d, first(d, rnd.nextInt(HAND), 1), unused(d, rnd.nextInt(PARTNERS), 1));
            return;
        }
        if (jobAt == 0) { // the card it would give: the unopened one its hand needs least. With one card open it only gives a card it does not mean to keep
            int set = bestSet(hand[d]) % 16, h = -1;
            for (int i = 0; i < HAND; i++) if (!open[d][i] && (h < 0 || worth(d, i, set) < worth(d, h, set))) h = i;
            if (may && opened == 1 && (set >> h & 1) != 0) {
                pass(d);
                return;
            }
            only = owed(d) > 1 ? h : -1; // 어려움 weighs both unopened cards for its last swap
            if (lvl == NORMAL) {
                int p = unused(d, rnd.nextInt(PARTNERS), 1), q = p; // not one it knows to hold a 0 card, if another is left
                for (int k = 0; k < PARTNERS && zeroAt(d, q); k++) q = unused(d, (q + 1) % PARTNERS, 1);
                swap(d, h, zeroAt(d, q) ? p : q);
                return;
            }
            // the cards it cannot see, in the order one of the six would give them to it
            boolean[] seen = new boolean[CARDS];
            no = 0;
            for (int i = 0; i < HAND; i++) {
                seen[hand[d][i]] = true;
                if (open[d][i]) oc[no++] = hand[d][i];
                if (open[1 - d][i]) seen[hand[1 - d][i]] = true;
            }
            for (int p = 0; p < PARTNERS; p++) for (int s = 0; s < HELD; s++) if (knows[d][p][s]) seen[held[p][s]] = true;
            np = 0;
            for (int c = 0; c < CARDS; c++) {
                if (seen[c]) continue;
                int r = rank(c, oc, no), i = np++;
                for (; i > 0 && prank[i - 1] < r; i--) {
                    prank[i] = prank[i - 1];
                    pool[i] = pool[i - 1];
                }
                prank[i] = r;
                pool[i] = c;
            }
            best = -1;
            pair = 0;
            at = -1;
            jobAt = 1;
            busy = true;
            return;
        }
        while (pair < HAND * PARTNERS && (open[d][pair / PARTNERS] || used[d][pair % PARTNERS] || only >= 0 && pair / PARTNERS != only)) pair++;
        if (pair == HAND * PARTNERS) {
            swap(d, bestH, bestP);
            return;
        }
        int h = pair / PARTNERS, p = pair % PARTNERS;
        if (at < 0) { // this card to this one of the six: what it knows to be there, and how many cards it does not
            unknown = 0;
            knownRank = knownCard = -1;
            for (int s = 0; s < HELD; s++) {
                if (!knows[d][p][s]) {
                    unknown++;
                } else if (rank(held[p][s], oc, no) > knownRank) {
                    knownRank = rank(held[p][s], oc, no);
                    knownCard = held[p][s];
                }
            }
            acc = 0;
            rest = total = ways(np, unknown);
            at = 0;
        }
        // The card given is the first of the order that is there: card i of the order, when none of the i before it is among the unknown ones and it is.
        int end = Math.min(np, at + 6);
        boolean done = unknown == 0;
        for (; !done && at < end; at++) {
            if (prank[at] < knownRank) {
                done = true;
                break;
            }
            long n = ways(np - 1 - at, unknown - 1);
            acc += n * with(d, h, pool[at]);
            rest -= n;
        }
        busy = true;
        if (!done && at < np) return;
        if (rest > 0 && knownCard >= 0) acc += rest * with(d, h, knownCard); // else it is the card it knows of
        long score = acc * 1000 / total;
        if (only >= 0) score = 1000000000L - score; // a swap that will not last: the poorest of the six first, the best kept for the end
        if (score > best) {
            best = score;
            bestH = h;
            bestP = p;
        }
        at = -1;
        pair++;
    }

    private boolean zeroAt(int d, int p) {
        for (int s = 0; s < HELD; s++) if (knows[d][p][s] && held[p][s] >= ZERO) return true;
        return false;
    }

    /** What d's hand is worth with card h swapped for c. */
    private int with(int d, int h, int c) {
        System.arraycopy(hand[d], 0, tmp, 0, HAND);
        tmp[h] = c;
        return eval(tmp);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_REDEAL && turn == 0) {
            if (code == '*') {
                if (redeal(0)) {
                    clock(REDEAL_T);
                } else {
                    refT = 20;
                    sound(Sound.BAD);
                }
            } else if (act == FIRE || code == '#') {
                keep(0);
            }
        } else if (phase == P_OPEN && pick[0] < 0) {
            if (act == LEFT || act == RIGHT) cc = first(0, (cc + (act == LEFT ? HAND - 1 : 1)) % HAND, act == LEFT ? -1 : 1);
            else if (act == FIRE) choose(0, cc);
        } else if (phase == P_SWAP && turn == 0 && hold == 0) {
            if (act == LEFT || act == RIGHT) {
                cc = first(0, (cc + (act == LEFT ? HAND - 1 : 1)) % HAND, act == LEFT ? -1 : 1);
            } else if (act == UP || act == DOWN) {
                cp = unused(0, (cp + (act == UP ? PARTNERS - 1 : 1)) % PARTNERS, act == UP ? -1 : 1);
            } else if (act == FIRE) {
                swap(0, cc, cp);
            } else if (code == '#' && !pass(0)) {
                refT = 20;
                sound(Sound.BAD);
            }
        }
    }

    void tick() {
        if (refT > 0) refT--;
        if (phase == P_REDEAL) {
            if (timeUp()) keep(turn);
        } else if (phase == P_OPEN) {
            if (!timeUp()) return;
            for (int d = 0; d < 2; d++) if (phase == P_OPEN && pick[d] < 0) choose(d, hidden(d));
        } else if (phase == P_FLIP) {
            if (--wait > 0) return;
            if (opened == HAND) {
                phase = P_SHOW;
                wait = SHOW_T;
            } else {
                phase = P_SWAP;
                passes = 0;
                startTurn(lead);
            }
        } else if (phase == P_SWAP) {
            if (hold > 0) {
                if (--hold == 0) advance();
            } else if (timeUp() && !pass(turn)) {
                swap(turn, hidden(turn), unused(turn, 0, 1)); // out of time with a swap owed: the first card, the first of the six left
            }
        } else if (phase == P_SHOW && --wait == 0) {
            phase = P_END;
            over = true;
        }
    }

    // ---- result ----
    String round() {
        return "공개 " + opened + "/" + HAND;
    }

    int place(int seat) {
        return beats(hand[1 - seat], hand[seat]) > 0 ? 2 : 1;
    }

    String note(int seat) {
        return (complete(hand[seat]) ? "완성 합 " : "미완성 합 ") + sum(hand[seat]);
    }

    /** A complete hand is its sum and a hundred: any complete hand is a better record than any that is not. */
    int score() {
        return (complete(hand[0]) ? 100 : 0) + sum(hand[0]);
    }

    String scoreText(int v) {
        return (v >= 100 ? "완성 합 " : "미완성 합 ") + v % 100;
    }

    // ---- painting ----
    /** A colour's form within r of (cx, cy). */
    private static void form(Graphics g, int c, int cx, int cy, int r) {
        g.setColor(HUES[c]);
        if (c == 0) {
            g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        } else if (c == 1) {
            g.fillRect(cx - r + 1, cy - r + 1, 2 * r - 1, 2 * r - 1);
        } else {
            g.fillTriangle(cx - r, cy + (c == 2 ? r : 0), cx + r, cy + (c == 2 ? r : 0), cx, cy - r);
            if (c == 3) g.fillTriangle(cx - r, cy, cx + r, cy, cx, cy + r);
        }
    }

    /** A card with its face up, or its back (c under 0). */
    private void card(Graphics g, int x, int y, int w, int h, int c) {
        if (c < 0) {
            g.setColor(Ui.RAISED);
            g.fillRoundRect(x, y, w, h, 6, 6);
            g.setColor(Ui.LINE);
            g.fillRect(x + 4, y + 4, w - 8, h - 8);
            return;
        }
        g.setColor(c >= ZERO ? Ui.PAPER_DIM : Ui.PAPER);
        g.fillRoundRect(x, y, w, h, 6, 6);
        int r = w >= 40 ? 9 : w >= 24 ? 5 : 3;
        if (c < ZERO) form(g, col(c), x + w / 2, y + h - r - 3, r);
        g.setColor(Ui.INK);
        Arcade.bold(g, "" + num(c), x + w / 2, y + (w >= 40 ? 8 : 1), TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, end = phase >= P_SHOW, mine = me && phase == P_SWAP && turn == 0 && hold == 0;
        Ui.panel(g, 4, top + 2, w - 8, 40);
        face(g, 1, 20, top + 16, 8);
        g.drawString(seat(1), 34, top + 6, TL);
        g.setColor(lead == 1 ? Ui.ACCENT : Ui.SUB);
        g.drawString(lead == 1 ? "먼저" : "나중", 34, top + 22, TL);
        for (int i = 0; i < HAND; i++) card(g, 100 + i * 33, top + 5, 28, 34, open[1][i] || end ? hand[1][i] : -1);
        // the six: who has swapped with each (under the face, the person's mark to the left and the rival's to the right), and the cards the person knows to be there
        int y = top + 46;
        for (int p = 0; p < PARTNERS; p++) {
            int cx = 20 + p * 40;
            if (mine && cp == p) Ui.pill(g, cx - 19, y, 39, 54, Ui.RAISED);
            face(g, 2 + p, cx, y + 13, 8);
            if (used[0][p]) {
                g.setColor(Ui.ACCENT);
                g.fillRect(cx - 10, y + 23, 9, 3);
            }
            if (used[1][p]) {
                g.setColor(Ui.SUB);
                g.fillRect(cx + 1, y + 23, 9, 3);
            }
            for (int s = 0, k = 0; s < HELD; s++) if (held[p][s] >= 0 && (knows[0][p][s] || end)) card(g, cx - 19 + k++ * 13, y + 28, 12, 24, held[p][s]);
        }
        y = top + 104;
        g.setColor(Ui.TEXT);
        if (phase == P_REDEAL || lastBy < 0) g.drawString("새 손패 " + seat(0) + " " + redeals[0] + "번  " + seat(1) + " " + redeals[1] + "번", w / 2, y, TC);
        else if (lastPass) g.drawString(who(lastBy) + " 넘겼어요", w / 2, y, TC);
        else g.drawString(who(lastBy) + " " + seat(2 + lastTo) + "에게 " + cardName(lastGave) + " 카드를 줬어요", w / 2, y, TC);
        if (me && !end && fresh[0] >= 0 && lastBy == 0 && !lastPass) {
            g.setColor(GOOD);
            g.drawString(cardName(hand[0][fresh[0]]) + " 카드를 받았어요", w / 2, y + lineH + 1, TC);
        }
        // the person's four
        y = top + 134;
        boolean picking = me && (phase == P_OPEN && pick[0] < 0 || mine);
        for (int i = 0; i < HAND; i++) {
            int x = 23 + i * 50;
            if (picking && cc == i) {
                g.setColor(Ui.ACCENT);
                g.fillRoundRect(x - 3, y - 3, 50, 60, 8, 8);
            } else if (fresh[0] == i && !end) {
                g.setColor(GOOD);
                g.fillRoundRect(x - 3, y - 3, 50, 60, 8, 8);
            }
            card(g, x, y, 44, 54, hand[0][i]);
            if (open[0][i]) {
                g.setColor(Ui.SUB);
                g.drawString("공개", x + 22, y + 59, TC);
            }
        }
        g.setColor(Ui.SUB);
        g.drawString(end ? note(0) : "남은 친구  " + seat(0) + " " + owed(0) + "명  " + seat(1) + " " + owed(1) + "명", w / 2, y + 74, TC);
        String s;
        int color = Ui.SUB;
        if (end) {
            int b = beats(hand[0], hand[1]);
            boolean c0 = complete(hand[0]), c1 = complete(hand[1]);
            s = c0 != c1 ? (c0 ? seat(0) : seat(1)) + "만 완성했어요" : (c0 ? "둘 다 완성이에요. 합 " : "둘 다 미완성이에요. 합 ") + sum(hand[0]) + " 대 " + sum(hand[1]);
            color = b > 0 ? GOOD : b < 0 ? BAD : Ui.TEXT;
        } else if (phase == P_REDEAL) {
            s = !me || turn != 0 ? who(turn) + " 손패를 보고 있어요" : refT > 0 ? "더는 다시 받을 수 없어요" : "* 다시 받기 " + (REDEALS - redeals[0]) + "번  5 이대로 해요";
            color = me && turn == 0 ? refT > 0 ? BAD : Ui.ACCENT : Ui.SUB;
        } else if (phase == P_OPEN) {
            s = me && pick[0] < 0 ? "4 6 고르고 5 로 공개해요" : "공개할 카드를 고르고 있어요";
            color = me && pick[0] < 0 ? Ui.ACCENT : Ui.SUB;
        } else if (phase == P_FLIP) {
            s = "카드를 한 장씩 공개했어요";
        } else if (mine) {
            s = refT > 0 ? "여섯 친구와 다 바꿔야 넘겨요" : opened == HAND - 1 ? "4 6 카드  2 8 친구  5 바꾸기" : "4 6 카드 2 8 친구 5 바꾸기 # 넘기기";
            color = refT > 0 ? BAD : Ui.ACCENT;
        } else {
            s = hold > 0 ? null : who(turn) + " 고르고 있어요";
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드는 네 색에 1 부터 6 까지와", "0 카드 두 장이에요", "색도 수도 모두 다른 넉 장을", "만들면 완성이에요", "완성한 쪽 가운데 합이 큰 쪽이 이겨요"},
            {"공개와 맞바꾸기", "둘이 카드를 한 장씩 공개해요", "그다음 번갈아 친구 한 명과", "숨긴 카드 한 장을 맞바꿔요", "내가 주는 카드는 모두가 보고", "받는 카드는 나만 봐요", "둘 다 넘기면 다음 장을 공개해요"},
            {"여섯 친구", "친구 여섯과 한 번씩 꼭 바꿔야 해요", "공개한 카드는 못 바꿔요", "세 장을 공개한 뒤에는", "다 바꿀 때까지 넘길 수 없어요", "얼굴 밑 노란 줄은 내가 바꾼 친구,", "회색 줄은 맞수가 바꾼 친구예요"},
            {"친구가 주는 카드", "0 카드가 있으면 0 카드를 줘요", "없으면 내 공개 카드와", "색도 수도 안 겹치는 가장 큰 카드를 줘요", "그런 카드가 없으면 가장 큰 수를 줘요", "수가 같으면 빨강 파랑 노랑 초록 순이에요"},
            {"승패", "둘 다 완성이면 합이 큰 쪽이 이기고", "합이 같으면 가장 큰 카드로 가려요", "한쪽만 완성이면 그쪽이 이겨요", "둘 다 못 만들면 넉 장 합으로 가려요", "0 카드는 어느 색과도 안 겹쳐요"},
            {"키와 시간", "처음에 * 로 손패를 통째로 다시 받아요", "두 번까지 돼요", "4 6 카드, 2 8 친구, 5 바꾸기, # 넘기기", "고를 때마다 20초예요", "시간이 다 되면 넘기거나", "첫 카드를 남은 첫 친구와 바꿔요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        int[] show = {5, 10, 15, 20}; // red 6, blue 5, yellow 4, green 3
        for (int i = 0; i < HAND; i++) card(g, cx - 64 + i * 33, y + 2, 28, 34, show[i]);
        return 40;
    }
}
