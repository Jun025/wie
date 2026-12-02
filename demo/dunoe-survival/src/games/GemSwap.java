/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 보석 바꿔치기 (G14), the person and eight bots. Thirteen cards: 다이아 5 6, 금 4 5, 은 2 3 4,
 * 동 1 1 2 2 and two bombs worth -6 and -4. Each of three rounds everyone gets one card face
 * down (a seat sees its own), three more lie as the guests' cards and one as the discard. The
 * turn goes clockwise from the lead once round the table and then back the other way, so the
 * lead moves first and last: 18 turns. On its turn a seat must swap its card with another
 * seat's, a guest card or the discard, and sees what it got; a seat whose card was swapped away
 * learns its new card only on its own next turn. Once in the whole game a seat may, before
 * swapping, look at a guest card or the discard. A bomb is only ever swapped with a person, and
 * a seat whose bomb someone else takes gets 3 points when the round is counted.
 *
 * A round's score: a gem counts its number times how many of the three guest cards are of its
 * kind (none: 0), a bomb counts -6 or -4. Whoever ends with the -6 leads the next round. After
 * three rounds each seat's sum is multiplied by the sum of the seat it is secretly linked to
 * (the links make one ring through all nine); the person is told only whose sum multiplies
 * theirs. A turn is 15 seconds; when it runs out the card under the cursor is swapped (the
 * discard to begin with, the next seat when holding a bomb).
 *
 * Everyone sees who swaps with what, so a card once seen can be followed from spot to spot:
 * know[seat][spot] is what a seat knows lies where, and it is never wrong. The person is shown
 * their own row of it (seen cards stay face up for them); the bots play on theirs. 쉬움 swaps
 * with any spot at random. 보통 looks at a guest card on its first turn and then takes the spot
 * worth most to it, an unseen card counting as the average one. 어려움 counts an unseen card
 * over the cards it has not placed, and weighs a swap by its own sum times its linked seat's, so
 * it does not hand that seat a bomb. (The numbers: ../../test/GemSwapCheck.)
 *
 * Not as the plan has it: the bombs are dealt to seats, never to the guests or the discard
 * (they may only be swapped with a person, so one lying there could never move); the person's
 * seen cards are followed for them on screen; # swaps like 5.
 */

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

final class GemSwap extends Game {
    static final int P = 9, GUEST = 9, DISCARD = 12, SPOTS = 13, CARDS = 13, GEMS = 11, ROUNDS = 3, TURNS = 2 * P, BONUS = 3;
    static final int DIA = 0, GOLD = 1, SILVER = 2, COPPER = 3, BOMB = 4;
    /** The cards: 0~10 the gems, 11 and 12 the bombs. */
    static final int[] KIND = {DIA, DIA, GOLD, GOLD, SILVER, SILVER, SILVER, COPPER, COPPER, COPPER, COPPER, BOMB, BOMB};
    static final int[] VAL = {5, 6, 4, 5, 2, 3, 4, 1, 1, 2, 2, -6, -4};
    static final String[] KIND_NAME = {"다이아", "금", "은", "동", "폭탄"};
    static final int[] KIND_RGB = {0x35B8D6, 0xE0A91B, 0x8E99A8, 0xB9703F, 0x2B303A};
    static final String[] WITH = {"손님 1과", "손님 2와", "손님 3과", "버림 카드와"};
    static final int P_TURN = 0, P_SHOW = 1, P_OPEN = 2, P_OPEN2 = 3, P_SCORE = 4, P_LINK = 5, P_END = 6;
    static final int TURN_T = 150, BOT_T = 6, SHOW_T = 5, OPEN_T = 20, OPEN2_T = 25, SCORE_T = 35, LINK_T = 60, LOOK_T = 25;
    /**
     * 보통, in thousandths of a point: the chance that an unseen guest card is of each gem kind,
     * and what an unseen card is worth at a seat (it may be a bomb) or in the middle.
     */
    static final int[] PRIOR = {100, 100, 200, 300};
    static final int UNSEEN_SEAT = 520, UNSEEN_MIDDLE = 1530;
    /** 어려움: what a round still to come is taken to bring a seat, in thousandths. */
    static final int REST = 1000;
    /** Where a spot is drawn: the seats round the table clockwise from the person, then the guests and the discard. */
    static final int[] SX = {120, 34, 34, 34, 92, 148, 206, 206, 206, 88, 120, 152, 120};
    static final int[] SY = {198, 170, 116, 62, 18, 18, 62, 116, 170, 86, 86, 86, 136};

    /** The card on each spot: seats 0~8, guests 9~11, the discard 12. */
    final int[] at = new int[SPOTS];
    /** Per seat: the card it knows to lie on each spot, or -1. */
    final int[][] know = new int[P][SPOTS];
    final int[] total = new int[P], gain = new int[P], bonus = new int[P], link = new int[P];
    final boolean[] peeked = new boolean[P];
    int phase, round, turn, lead, actor, wait, lastA, lastX;
    /** The person: the spot under the cursor, choosing what to look at, and how long the looked-at card is still named. */
    int cur, lookT;
    boolean peeking;
    String said;

    /** The bot's job: the spot being weighed (-1 = not begun), the best so far, and how many are level with it. */
    private int opt, best, ties, poolGems;
    private long bestScore;
    private boolean peekNow;
    private final boolean[] placed = new boolean[CARDS];
    private final int[] poolKind = new int[5], guests = new int[4];

    int id() {
        return 14;
    }

    String name() {
        return "보석 바꿔치기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(KIND_RGB[DIA]);
        g.fillTriangle(cx - 9, cy - 2, cx + 5, cy - 2, cx - 2, cy + 8);
        g.fillTriangle(cx - 9, cy - 2, cx + 5, cy - 2, cx - 2, cy - 8);
        g.setColor(KIND_RGB[BOMB]);
        g.fillArc(cx + 1, cy + 1, 9, 9, 0, 360);
        g.setColor(BAD);
        g.fillRect(cx + 8, cy - 1, 2, 3);
    }

    private void shuffle(int[] a) {
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
    }

    void begin() {
        int[] ring = new int[P];
        for (int s = 0; s < P; s++) {
            total[s] = 0;
            peeked[s] = false;
            ring[s] = s;
        }
        // The links: one ring through all nine, in a shuffled order.
        shuffle(ring);
        for (int i = 0; i < P; i++) link[ring[i]] = ring[(i + 1) % P];
        lead = rnd.nextInt(P);
        round = wait = cur = lookT = opt = best = ties = poolGems = 0;
        bestScore = 0;
        said = null;
        deal();
    }

    /** A new round: the bombs to two seats, the gems to everything else. */
    private void deal() {
        int[] gems = new int[GEMS];
        for (int i = 0; i < GEMS; i++) gems[i] = i;
        shuffle(gems);
        int b6 = rnd.nextInt(P), b4 = rnd.nextInt(P - 1);
        if (b4 >= b6) b4++;
        for (int x = 0, n = 0; x < SPOTS; x++) at[x] = x == b6 ? 11 : x == b4 ? 12 : gems[n++];
        for (int s = 0; s < P; s++) {
            bonus[s] = gain[s] = 0;
            for (int x = 0; x < SPOTS; x++) know[s][x] = x == s ? at[x] : -1;
        }
        turn = 0;
        lastA = lastX = -1;
        said = null;
        startTurn();
    }

    /** Whose turn number {@code turn} (0~17) is: clockwise from the lead, then back, so the lead is first and last. */
    static int seatAt(int lead, int turn) {
        return (lead + (turn < P ? turn : TURNS - 1 - turn)) % P;
    }

    /** What a card brings at the end of a round: a gem its number times the guest cards of its kind, a bomb its own minus. */
    static int worth(int card, int[] at) {
        if (KIND[card] == BOMB) return VAL[card];
        int n = 0;
        for (int g = GUEST; g < DISCARD; g++) if (KIND[at[g]] == KIND[card]) n++;
        return VAL[card] * n;
    }

    /** Who leads the next round: whoever holds the -6, else whoever holds the -4, else the same seat. */
    static int nextLead(int[] at, int lead) {
        for (int c = GEMS; c < CARDS; c++) for (int s = 0; s < P; s++) if (at[s] == c) return s;
        return lead;
    }

    /** A seat's final score: its sum times the sum of the seat it is linked to. */
    static int product(int[] total, int[] link, int s) {
        return total[s] * total[link[s]];
    }

    /** Whether seat s may swap with spot x: any other spot, but a bomb only goes to a person. */
    boolean legal(int s, int x) {
        return x >= 0 && x < SPOTS && x != s && (x < P || KIND[at[s]] != BOMB);
    }

    private int home() {
        return KIND[at[0]] == BOMB ? 1 : DISCARD;
    }

    private void startTurn() {
        actor = seatAt(lead, turn);
        know[actor][actor] = at[actor]; // it looks at its card
        phase = P_TURN;
        peeking = peekNow = false;
        if (bot[actor] >= 0) {
            wait = BOT_T;
        } else {
            cur = home();
            lookT = 0;
            clock(TURN_T);
        }
    }

    /** The seat whose turn it is looks at guest card or discard x: once in the game, before it swaps. */
    void peek(int s, int x) {
        if (phase != P_TURN || s != actor || peeked[s] || x < GUEST || x >= SPOTS) return;
        peeked[s] = peekNow = true;
        know[s][x] = at[x];
        if (bot[s] >= 0) return;
        peeking = false;
        if (!legal(s, cur)) cur = home();
        said = "살짝 봤어요. " + KIND_NAME[KIND[at[x]]] + " " + VAL[at[x]];
        lookT = LOOK_T;
        sound(Sound.TOGGLE);
    }

    /** The seat whose turn it is swaps its card with the one on spot x. */
    void swap(int s, int x) {
        if (phase != P_TURN || s != actor || !legal(s, x)) return;
        if (x < P && KIND[at[x]] == BOMB) bonus[x] += BONUS; // someone takes that seat's bomb
        int c = at[s];
        at[s] = at[x];
        at[x] = c;
        // Everyone saw which two spots: what a seat knew of either card goes with the card.
        for (int o = 0; o < P; o++) {
            int t = know[o][s];
            know[o][s] = know[o][x];
            know[o][x] = t;
        }
        know[s][s] = at[s]; // and it sees what it got
        String n = seat(x % P), with = x >= GUEST ? WITH[x - GUEST] : n + ((n.charAt(n.length() - 1) - 0xAC00) % 28 != 0 ? "과" : "와");
        said = who(s) + (peekNow ? " 엿보고 " : " ") + with + " 바꿨어요";
        lastA = s;
        lastX = x;
        phase = P_SHOW;
        wait = SHOW_T;
        time = full = 0;
        sound(s == 0 ? Sound.GOOD : Sound.MOVE);
        if (x == 0) buzz(60);
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase != P_TURN || actor != 0) return;
        if (code == '*') {
            if (peeked[0]) {
                sound(Sound.BAD);
                return;
            }
            peeking = !peeking;
            cur = peeking ? GUEST : home();
        } else if (code == '#' || act == FIRE) {
            if (peeking) peek(0, cur);
            else swap(0, cur);
        } else if (act == LEFT || act == UP || act == RIGHT || act == DOWN) {
            int d = act == LEFT || act == UP ? SPOTS - 1 : 1;
            do cur = (cur + d) % SPOTS; while (peeking ? cur < GUEST : !legal(0, cur));
        }
    }

    void tick() {
        if (phase == P_END) return;
        if (phase == P_TURN) {
            if (bot[actor] >= 0) {
                if (--wait <= 0) {
                    opt = -1;
                    busy = true;
                }
            } else {
                if (lookT > 0) lookT--;
                if (timeUp()) swap(actor, legal(actor, cur) ? cur : 1);
            }
            return;
        }
        if (--wait > 0) return;
        if (phase == P_SHOW) {
            if (++turn < TURNS) {
                startTurn();
                return;
            }
            phase = P_OPEN;
            wait = OPEN_T;
        } else if (phase == P_OPEN) {
            for (int s = 0; s < P; s++) {
                gain[s] = worth(at[s], at) + bonus[s];
                total[s] += gain[s];
            }
            phase = P_OPEN2;
            wait = OPEN2_T;
            sound(gain[0] > 0 ? Sound.GOOD : Sound.BAD);
        } else if (phase == P_OPEN2) {
            phase = P_SCORE;
            wait = SCORE_T;
        } else if (phase == P_SCORE) {
            lead = nextLead(at, lead);
            if (++round < ROUNDS) {
                deal();
                return;
            }
            phase = P_LINK;
            wait = LINK_T;
        } else {
            phase = P_END;
            over = true;
        }
    }

    // ---- the bots ----
    /** What card d (-1 = unseen) on a seat or in the middle is worth to a bot, in thousandths, with guests[] the guest cards per kind. */
    private int guess(int d, boolean seat, int lvl) {
        if (d >= 0) return KIND[d] == BOMB ? VAL[d] * 1000 : VAL[d] * guests[KIND[d]];
        if (lvl != HARD) return seat ? UNSEEN_SEAT : UNSEEN_MIDDLE;
        // 어려움: the average over the cards it has not placed (a bomb is never in the middle).
        int sum = 0, n = 0;
        for (int i = 0; i < CARDS; i++) {
            if (placed[i] || !seat && KIND[i] == BOMB) continue;
            sum += KIND[i] == BOMB ? VAL[i] * 1000 : VAL[i] * guests[KIND[i]];
            n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    /** How good swapping with spot x is for bot s. 어려움: its sum times its linked seat's, as they would stand. */
    private long rate(int s, int x, int lvl) {
        int c = at[s];
        for (int k = 0; k < 4; k++) guests[k] = 0;
        for (int g = GUEST; g < DISCARD; g++) {
            int d = g == x ? c : know[s][g];
            if (d >= 0) guests[KIND[d]] += 1000;
            else for (int k = 0; k < 4; k++) guests[k] += lvl != HARD ? PRIOR[k] : poolGems > 0 ? poolKind[k] * 1000 / poolGems : 0;
        }
        int mine = guess(know[s][x], x < P, lvl);
        if (lvl != HARD) return mine;
        int p = link[s], theirs = guess(x == p ? c : know[s][p], true, lvl), left = (ROUNDS - 1 - round) * REST;
        if (x == p && know[s][p] >= 0 && KIND[know[s][p]] == BOMB) theirs += BONUS * 1000;
        return (long) (total[s] * 1000 + mine + left) * (total[p] * 1000 + theirs + left);
    }

    boolean think() {
        int s = actor, lvl = bot[s];
        if (lvl == EASY) {
            int n = 0;
            for (int x = 0; x < SPOTS; x++) if (legal(s, x)) n++;
            int k = rnd.nextInt(n), x = 0;
            for (; !legal(s, x) || k-- > 0; x++) {}
            swap(s, x);
            return true;
        }
        if (opt < 0) {
            // Its one look, on its first turn: a guest card it does not know.
            int n = 0;
            for (int g = GUEST; g < DISCARD; g++) if (know[s][g] < 0) n++;
            if (!peeked[s] && n > 0) {
                int k = rnd.nextInt(n), g = GUEST;
                for (; know[s][g] >= 0 || k-- > 0; g++) {}
                peek(s, g);
            }
            for (int i = 0; i < CARDS; i++) placed[i] = false;
            for (int x = 0; x < SPOTS; x++) if (know[s][x] >= 0) placed[know[s][x]] = true;
            for (int k = 0; k < 5; k++) poolKind[k] = 0;
            for (int i = 0; i < CARDS; i++) if (!placed[i]) poolKind[KIND[i]]++;
            poolGems = poolKind[DIA] + poolKind[GOLD] + poolKind[SILVER] + poolKind[COPPER];
            best = -1;
            opt = ties = 0;
            return false;
        }
        if (opt < SPOTS) {
            if (legal(s, opt)) {
                long v = rate(s, opt, lvl);
                if (best < 0 || v > bestScore) {
                    best = opt;
                    bestScore = v;
                    ties = 1;
                } else if (v == bestScore && rnd.nextInt(++ties) == 0) {
                    best = opt;
                }
            }
            opt++;
            return false;
        }
        swap(s, best);
        return true;
    }

    // ---- result ----
    String round() {
        return Math.min(round + 1, ROUNDS) + "/" + ROUNDS;
    }

    int place(int seat) {
        int p = 1, mine = product(total, link, seat);
        for (int s = 0; s < P; s++) {
            int v = product(total, link, s);
            if (v > mine || v == mine && total[s] > total[seat]) p++;
        }
        return p;
    }

    /** A number for a sentence: one under zero is put in words. */
    static String say(int v) {
        return (v < 0 ? "빼기 " : "") + Math.abs(v);
    }

    String note(int seat) {
        return say(product(total, link, seat)) + "점";
    }

    int score() {
        return product(total, link, 0);
    }

    String scoreText(int v) {
        return say(v) + "점";
    }

    // ---- painting ----
    /** A number with its right end at x: one under zero is red with a drawn bar before it. */
    private void num(Graphics g, int v, int x, int y) {
        String t = "" + Math.abs(v);
        g.setColor(v < 0 ? BAD : Arcade.TEXT);
        g.drawString(t, x, y, TR);
        if (v < 0) g.fillRect(x - Font.getDefaultFont().stringWidth(t) - 7, y + lineH / 2, 5, 2);
    }

    /** Card c face up (each kind has its own shape and colour), or face down for c < 0. */
    private void card(Graphics g, int x, int y, int w, int h, int c) {
        if (c < 0) {
            g.setColor(0x4A5568);
            g.fillRoundRect(x, y, w, h, 6, 6);
            g.setColor(0x66728A);
            g.fillRect(x + 3, y + 3, w - 6, h - 6);
            return;
        }
        int k = KIND[c], mx = x + w / 2, my = y + 8;
        g.setColor(KIND_RGB[k]);
        g.fillRoundRect(x, y, w, h, 6, 6);
        g.setColor(Arcade.WHITE);
        g.fillRect(x + 2, y + 2, w - 4, h - 4);
        g.setColor(KIND_RGB[k]);
        if (k == DIA) {
            g.fillTriangle(mx - 6, my, mx + 6, my, mx, my - 5);
            g.fillTriangle(mx - 6, my, mx + 6, my, mx, my + 5);
        } else if (k == SILVER) {
            g.fillRect(mx - 4, my - 4, 9, 9);
        } else if (k == COPPER) {
            g.fillTriangle(mx - 5, my + 4, mx + 5, my + 4, mx, my - 5);
        } else {
            g.fillArc(mx - 5, my - 5, 11, 11, 0, 360);
        }
        g.setColor(k == BOMB ? BAD : Arcade.TEXT);
        g.drawString("" + Math.abs(VAL[c]), mx, y + h - lineH - 1, TC);
    }

    /** The sums between rounds, or at the end each sum times its linked seat's. */
    private void table(Graphics g, int top, int w, boolean end) {
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, end ? "짝의 합을 곱해요" : (round + 1) + "판 점수", 8, top, TL);
        if (!end) {
            g.setColor(Arcade.SUB);
            g.drawString("이번 판", 160, top, TR);
            g.drawString("합", w - 10, top, TR);
        }
        for (int s = 0; s < P; s++) {
            int y = top + lineH + 8 + s * 23;
            if (s == 0) {
                g.setColor(Arcade.SURFACE2);
                g.fillRoundRect(2, y - 3, w - 4, 22, 8, 8);
            }
            face(g, s, 14, y + 8, 7);
            g.setColor(Arcade.TEXT);
            g.drawString(seat(s), 26, y, TL);
            if (!end) {
                num(g, gain[s], 160, y);
                num(g, total[s], w - 10, y);
                continue;
            }
            num(g, total[s], 98, y);
            g.setColor(Arcade.SUB);
            g.drawString("x", 104, y, TL);
            g.drawString("=", 186, y, TL);
            g.setColor(Arcade.TEXT);
            g.drawString(seat(link[s]), 116, y, TL);
            num(g, total[link[s]], 182, y);
            num(g, product(total, link, s), w - 8, y);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        if (phase >= P_SCORE) {
            table(g, top, w, phase != P_SCORE);
            return;
        }
        boolean me = bot[0] < 0, mine = me && phase == P_TURN && actor == 0;
        g.setColor(Arcade.SUB);
        g.drawString("손님", w / 2, top + SY[GUEST] - 17 - lineH, TC);
        g.drawString("버림", w / 2 - 17, top + SY[DISCARD] - lineH / 2, TR);
        if (me) {
            g.drawString("곱할 짝", 6, top, TL);
            g.drawString("내 합", w - 6, top, TR);
            face(g, link[0], 13, top + lineH + 9, 7);
            g.setColor(Arcade.TEXT);
            g.drawString(seat(link[0]), 24, top + lineH + 1, TL);
            num(g, total[0], w - 6, top + lineH + 1);
        }
        for (int x = 0; x < SPOTS; x++) {
            boolean seat = x < P;
            int cx = SX[x], cy = top + SY[x], cw = seat ? 22 : 24, ch = seat ? 28 : 32, x0 = seat ? cx - 2 : cx - 12, y0 = cy - ch / 2;
            if (seat && phase == P_TURN && x == actor) {
                g.setColor(Arcade.SURFACE2);
                g.fillRoundRect(cx - 24, y0 - 3, 48, ch + 6, 10, 10);
            }
            // Open: everything once the round is counted, the middle a step before, and what the person knows.
            card(g, x0, y0, cw, ch, phase == P_OPEN2 || phase == P_OPEN && !seat || me && know[0][x] >= 0 ? at[x] : -1);
            if (phase == P_SHOW && (x == lastA || x == lastX)) {
                g.setColor(WARN);
                frame(g, x0 - 2, y0 - 2, cw + 4, ch + 4, 2);
            } else if (mine && x == cur) {
                g.setColor(peeking ? GOOD : Arcade.ACCENT);
                frame(g, x0 - 3, y0 - 3, cw + 6, ch + 6, 2);
            }
            if (!seat) continue;
            face(g, x, cx - 13, cy, 7);
            if (x == lead) {
                g.setColor(Arcade.ACCENT);
                Arcade.play(g, cx - 22, cy - 12, 3);
            }
            if (phase == P_OPEN2) {
                g.setColor(gain[x] > 0 ? GOOD : gain[x] < 0 ? BAD : Arcade.SUB);
                g.drawString(gain[x] > 0 ? "+" + gain[x] : say(gain[x]), cx, cy + 15, TC);
            } else {
                g.setColor(Arcade.TEXT);
                if (x == 0) Arcade.bold(g, seat(x), cx, cy + 15, TC);
                else g.drawString(seat(x), cx, cy + 15, TC);
            }
        }
        String s = said;
        int color = Arcade.TEXT;
        if (phase == P_OPEN) {
            s = "손님 카드를 열어요";
        } else if (phase == P_OPEN2) {
            s = "모두 열고 점수를 세요";
        } else if (mine && peeking) {
            s = "볼 카드를 고르고 5 를 눌러요";
            color = GOOD;
        } else if (mine && lookT == 0) {
            s = "4 6 고르기, 5 바꾸기" + (peeked[0] ? "" : ", * 엿보기");
            color = Arcade.ACCENT;
        } else if (s == null) {
            s = who(actor) + " 고르고 있어요";
            color = Arcade.SUB;
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "보석 카드를 바꿔 가며", "값진 카드를 쥐어요", "손님 카드 석 장 가운데", "내 보석과 같은 종류가", "있어야 점수가 돼요"},
            {"카드", "다이아 5 6, 금 4 5", "은 2 3 4, 동 1 1 2 2", "폭탄은 빼기 6 과 빼기 4", "아홉 명이 한 장씩 받고", "손님 석 장, 버림 한 장이", "뒤집힌 채 놓여요", "한 번 본 카드는 계속 보여요"},
            {"차례", "선부터 한 바퀴 돌고", "거꾸로 한 바퀴 더 돌아요", "차례가 오면 내 카드를", "다른 카드와 꼭 바꿔야 해요", "가져온 카드는 내가 봐요", "남이 바꿔 가면 다음 차례에", "새 카드를 보게 돼요"},
            {"점수", "보석 숫자에 손님 카드 중", "같은 종류의 장수를 곱해요", "같은 종류가 없으면 0점이에요", "폭탄은 사람하고만 바꿔요", "남이 내 폭탄을 가져가면", "3점을 더 받아요", "빼기 6 을 쥐면 다음 선이에요"},
            {"짝과 곱하기", "세 판을 해요", "저마다 몰래 짝이 있어요", "세 판 점수의 합에", "짝의 합을 곱한 것이", "마지막 점수예요", "둘 다 0 보다 작으면", "곱해서 0 보다 커져요"},
            {"키와 시간", "4 6 으로 바꿀 카드를 골라요", "5 로 바꿔요", "* 을 누르면 손님이나 버림", "카드 한 장을 엿봐요", "엿보기는 한 번뿐이에요", "차례는 15초예요", "넘기면 고른 카드와 바꿔요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        // Guests 은 2, 은 3 and 동 1; holding 은 4 brings 4 x 2.
        int[] eg = {4, 5, 7};
        g.setColor(Arcade.SUB);
        g.drawString("손님", cx - 62, y, TC);
        g.drawString("나", cx + 9, y, TC);
        for (int i = 0; i < 3; i++) card(g, cx - 100 + i * 26, y + lineH + 2, 22, 28, eg[i]);
        card(g, cx - 2, y + lineH + 2, 22, 28, 6);
        g.setColor(GOOD);
        frame(g, cx - 102, y + lineH, 52, 32, 2);
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, "4 x 2 = 8점", cx + 30, y + lineH + 8, TL);
        return lineH + 34;
    }
}
