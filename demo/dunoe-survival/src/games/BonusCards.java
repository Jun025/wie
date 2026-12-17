/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 덤 카드 내기 (G48), the person and six bots on the table of many (../Table.java). Cards 1 ~ 15, fifteen chips
 * each, seven rounds; the dealer moves one seat a round. A round: one card each in secret, and the top of the
 * eight left is turned up as the first 덤 card. From the dealer, each seat once either takes one more card (it
 * keeps one of the two, the other is thrown away face up) or turns up one more 덤 card (only the three largest
 * stay). Then everyone puts a chip in, and from the dealer each seat contends or drops out. The first to contend
 * names the stake (1 ~ 5); the others who contend put in the same. The contenders' cards open, and from the
 * smallest card up each takes the largest 덤 card left and adds it. The largest sum takes the pot; the same sum,
 * the seat nearer the dealer. Most chips after seven rounds wins.
 *
 * What 세부기획 문서의 G48 절 left open and is settled here: a seat with fewer chips than the stake puts in all it
 * has and still plays for the whole pot (one pot, no side pots); a seat that contends alone takes the pot and
 * keeps its card shut; if nobody contends the pot stays for the next round (after the seventh it is nobody's);
 * a seat without chips sits out (it gets no card and has no turn), which here is for good.
 *
 * A seat's card is hidden from the others until it opens, a card that dropped out never opens, and nobody knows
 * the pile's order. A bot's mind (wantAct, wantKeep, wantBet) reads its own card, the 덤 cards, the cards thrown
 * away, who is still in, who contends and the stake: nothing another seat hides. 쉬움 tosses a coin and stakes
 * one. 보통 grows the 덤 cards with a card of 5 or less and changes cards otherwise, and contends on fixed sums.
 * 어려움 counts the cards it cannot see to reckon how many of the others hold a smaller one, so which 덤 card
 * would be its own; it asks for more against a stake and against seats already in, and stakes more when strong.
 */

import javax.microedition.lcdui.Graphics;

final class BonusCards extends Game {
    static final int P = 7, TOP = 15, CHIPS = 15, ROUNDS = 7, MAX_STAKE = 5, KEPT = 3;
    static final int P_ACT = 0, P_KEEP = 1, P_BET = 2, P_OPEN = 3, P_SHOW = 4, P_END = 5;
    /** A seat in a round: in (and, while the seats contend, not asked yet), contending, dropped out, sitting out without chips. */
    static final int S_IN = 0, S_FIGHT = 1, S_DROP = 2, S_OUT = 3;
    static final int DRAW = 0, GROW = 1;
    static final int ACT_T = 150, KEEP_T = 100, BET_T = 150, BOT_T = 6, STEP_T = 6, SHOW_T = 30;

    final Table table = new Table(P);
    /** The round's cards as shuffled, and the next of the pile. */
    final int[] deck = new int[TOP];
    int at;
    /** Per seat: its card (0 = none), its chips, where it stands in the round, the 덤 card it was handed. */
    final int[] card = new int[P], chips = new int[P], state = new int[P], got = new int[P];
    final boolean[] shown = new boolean[P];
    /** The 덤 cards, the largest first (the fourth place is only room to sort in), and the cards thrown away face up. */
    final int[] bonus = new int[KEPT + 1], toss = new int[TOP];
    int nb, ntoss;
    /** The contenders from the smallest card up. */
    final int[] order = new int[P];
    int norder;
    /** turn: how many seats from the dealer have had their say in this phase. drawn: the person's second card. */
    int pot, stake, dealer, round, turn, phase, wait, drawn, cur, want, step, handed, winner;
    String says;

    int id() {
        return 48;
    }

    int tags() {
        return tags(BET, 0, BUNDLE2);
    }

    String name() {
        return "덤 카드 내기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx - 10, cy - 8, 11, 16, 4, 4);
        g.setColor(Ui.KIND[BET - 1]);
        g.fillRoundRect(cx + 2, cy - 5, 9, 13, 4, 4);
        g.setColor(Ui.INK);
        g.fillRect(cx - 6, cy - 2, 3, 5);
        g.fillRect(cx + 4, cy + 1, 5, 1);
        g.fillRect(cx + 6, cy - 1, 1, 5);
    }

    void begin() {
        table.clear();
        for (int s = 0; s < P; s++) chips[s] = CHIPS;
        pot = round = 0;
        dealer = rnd.nextInt(1000) % P;
        startRound();
    }

    int seatAt(int k) {
        return (dealer + k) % P;
    }

    void startRound() {
        for (int i = 0; i < TOP; i++) deck[i] = i + 1;
        for (int i = TOP - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
        }
        at = nb = ntoss = stake = drawn = step = handed = norder = 0;
        winner = -1;
        says = null;
        for (int k = 0; k < P; k++) {
            int s = seatAt(k);
            got[s] = 0;
            shown[s] = false;
            if (chips[s] == 0) { // no chips: no card and no turn
                state[s] = S_OUT;
                card[s] = 0;
                table.out(s);
            } else {
                state[s] = S_IN;
                card[s] = deck[at++];
            }
            table.seal(s, card[s] > 0);
            table.say(s, chips[s] + "개");
        }
        bonus[nb++] = deck[at++];
        phase = P_ACT;
        turn = -1;
        next();
    }

    /** The next seat that has a say in this phase, or the phase's end. */
    private void next() {
        do turn++; while (turn < P && state[seatAt(turn)] != S_IN);
        time = full = 0;
        if (turn == P) {
            table.lit(-1);
            if (phase == P_ACT) ante();
            else compare();
            return;
        }
        int s = seatAt(turn);
        table.lit(s);
        if (bot[s] >= 0) {
            wait = BOT_T;
        } else {
            clock(phase == P_ACT ? ACT_T : BET_T);
            cur = 0;
            want = 1;
        }
    }

    // ---- the rules ----
    /** One more 덤 card among n (kept the largest first, room for one more): returns the card that falls off, 0 if none does. */
    static int grow(int[] b, int n, int c) {
        int i = n;
        for (; i > 0 && b[i - 1] < c; i--) b[i] = b[i - 1];
        b[i] = c;
        return n + 1 > KEPT ? b[KEPT] : 0;
    }

    /**
     * The comparison: the contenders into {@code order} from the smallest card up, the 덤 cards handed out in that order
     * from the largest ({@code got}), and the seat with the largest sum: of equal sums the one nearer the dealer.
     */
    static int settle(int[] card, int[] state, int[] bonus, int nb, int dealer, int[] got, int[] order) {
        int n = 0, seats = card.length, best = -1;
        for (int s = 0; s < seats; s++) {
            got[s] = 0;
            if (state[s] != S_FIGHT) continue;
            int i = n++;
            for (; i > 0 && card[order[i - 1]] > card[s]; i--) order[i] = order[i - 1];
            order[i] = s;
        }
        for (int j = 0; j < n && j < nb; j++) got[order[j]] = bonus[j];
        for (int k = 0; k < seats; k++) {
            int s = (dealer + k) % seats;
            if (state[s] == S_FIGHT && (best < 0 || card[s] + got[s] > card[best] + got[best])) best = s;
        }
        return best;
    }

    /** The most a seat that contends first may name. */
    int maxStake(int s) {
        return Math.max(1, Math.min(MAX_STAKE, chips[s]));
    }

    private void throwAway(int c) {
        toss[ntoss++] = c;
    }

    /** Seat s's one move before the chips go in. */
    void act(int s, int what) {
        int c = deck[at++];
        if (what == GROW) {
            int off = grow(bonus, nb, c);
            if (off > 0) throwAway(off);
            else nb++;
            table.say(s, "덤 폄");
            table.rumour(who(s) + " 덤 카드 " + c + "번을 폈어요");
        } else if (bot[s] < 0) { // the person looks at both
            drawn = c;
            phase = P_KEEP;
            cur = c > card[s] ? 1 : 0;
            clock(KEEP_T);
            return;
        } else {
            keep(s, wantKeep(s, card[s], c), c);
            return;
        }
        sound(Sound.MOVE);
        next();
    }

    /** Seat s keeps {@code kept} of its card and the one it took ({@code c}); the other is thrown away face up. */
    void keep(int s, int kept, int c) {
        int off = kept == c ? card[s] : c;
        card[s] = kept;
        drawn = 0;
        throwAway(off);
        table.say(s, "버림 " + off);
        table.rumour(who(s) + " " + off + "번 카드를 버렸어요");
        phase = P_ACT;
        sound(Sound.MOVE);
        next();
    }

    private void ante() {
        for (int s = 0; s < P; s++) {
            if (state[s] != S_IN) continue;
            chips[s]--;
            pot++;
        }
        phase = P_BET;
        turn = -1;
        next();
    }

    /** Seat s contends (wish = the stake it would name, used if it is the first) or drops out (0). */
    void bet(int s, int wish) {
        if (wish == 0) {
            state[s] = S_DROP;
            table.seal(s, false);
            table.say(s, "빠짐");
            table.rumour(who(s) + " 빠졌어요");
        } else {
            if (stake == 0) stake = Math.max(1, Math.min(wish, maxStake(s)));
            int pay = Math.min(stake, chips[s]);
            chips[s] -= pay;
            pot += pay;
            state[s] = S_FIGHT;
            table.say(s, "겨루기");
            table.rumour(who(s) + " 칩 " + pay + "개로 겨뤄요");
        }
        sound(Sound.MOVE);
        next();
    }

    /** Everyone has said: nobody (the pot stays), one seat (it takes the pot unseen), or the cards open. */
    private void compare() {
        int n = 0, only = -1;
        for (int s = 0; s < P; s++) {
            if (state[s] != S_FIGHT) continue;
            n++;
            only = s;
        }
        if (n < 2) {
            winner = only;
            if (only < 0) {
                says = "판돈이 다음 판으로 넘어가요";
                table.rumour("아무도 겨루지 않았어요");
                hold();
            } else {
                pay();
            }
            return;
        }
        winner = settle(card, state, bonus, nb, dealer, got, order);
        norder = n;
        step = handed = 0;
        phase = P_OPEN;
        wait = STEP_T;
        says = "겨루는 카드를 열어요";
    }

    private void pay() {
        says = who(winner) + " 판돈 " + pot + "개를 가져갔어요";
        table.rumour(says);
        chips[winner] += pot;
        pot = 0;
        table.lit(winner);
        if (bot[0] < 0 && state[0] != S_OUT) sound(winner == 0 ? Sound.GOOD : Sound.BAD);
        hold();
    }

    private void hold() {
        phase = P_SHOW;
        wait = SHOW_T;
    }

    /** One step of the showing: a contender's card (in turn order), then a 덤 card to the smallest card left, then the pot. */
    private void openStep() {
        wait = STEP_T;
        if (step < norder) {
            int k = step, s = -1;
            for (int i = 0; i < P && k >= 0; i++) {
                s = seatAt(i);
                if (state[s] == S_FIGHT) k--;
            }
            shown[s] = true;
            table.seal(s, false);
            table.say(s, "" + card[s]);
            table.lit(s);
            if (step == norder - 1) says = "작은 카드부터 큰 덤 카드를 받아요";
        } else if (handed < norder && handed < nb) {
            int s = order[handed++];
            table.say(s, card[s] + "+" + got[s]);
            table.lit(s);
        } else {
            pay();
            return;
        }
        step++;
        sound(Sound.MOVE);
    }

    // ---- the bots ----
    /** Whether seat s has seen card v: its own (and {@code also}, a second one in its hand), a 덤 card, a card thrown away. */
    private boolean seen(int s, int v, int also) {
        if (v == card[s] || v == also) return true;
        for (int i = 0; i < nb; i++) if (bonus[i] == v) return true;
        for (int i = 0; i < ntoss; i++) if (toss[i] == v) return true;
        return false;
    }

    /**
     * What seat s reckons card c is worth with the 덤 card it would get. 보통 by the card alone (a small one gets the
     * largest, a middling one half the second). 어려움 from the cards it cannot see: how many of the other seats still in
     * are likely to hold a smaller one, and so which 덤 card would be its own.
     */
    int est(int s, int c, int also) {
        if (bot[s] != HARD) return c <= 4 ? c + bonus[0] : c <= 7 && nb >= 2 ? c + bonus[1] / 2 : c;
        int others = -1, below = 0, unseen = 0;
        for (int o = 0; o < P; o++) if (state[o] == S_IN || state[o] == S_FIGHT) others++;
        for (int v = 1; v <= TOP; v++) {
            if (seen(s, v, also)) continue;
            unseen++;
            if (v < c) below++;
        }
        int smaller = unseen == 0 ? 0 : others * below * 100 / unseen; // the others with a smaller card, in hundredths of a seat
        int mine = (smaller + 50) / 100;
        return c + (mine < nb ? bonus[mine] : 0);
    }

    /** Before the chips go in: DRAW or GROW. */
    int wantAct(int s) {
        if (bot[s] == EASY) return rnd.nextInt(100) < 50 ? DRAW : GROW;
        if (bot[s] == NORMAL) return card[s] <= 5 ? GROW : DRAW;
        return est(s, card[s], 0) > card[s] && card[s] <= 8 ? GROW : DRAW; // a 덤 card is likely to be mine: make them larger
    }

    /** Which of its two cards seat s keeps. */
    int wantKeep(int s, int a, int b) {
        if (bot[s] == EASY) return rnd.nextInt(100) < 50 ? a : b;
        int ea = est(s, a, b), eb = est(s, b, a);
        return ea > eb || ea == eb && a > b ? a : b;
    }

    /** 0 to drop out, or the stake seat s would name if it is the first to contend. */
    int wantBet(int s) {
        if (bot[s] == EASY) return rnd.nextInt(100) < 50 ? 1 : 0;
        int in = 0, left = 0;
        for (int o = 0; o < P; o++) {
            if (state[o] == S_FIGHT) in++;
            if (state[o] == S_IN && o != s) left++;
        }
        if (in == 0 && left == 0) return 1; // everyone else dropped out: the pot is there for the taking
        int e = est(s, card[s], 0);
        if (bot[s] == NORMAL) return e < (stake >= 3 ? 16 : 12) ? 0 : e >= 20 ? 3 : e >= 17 ? 2 : 1;
        int cost = stake > 0 ? Math.min(stake, chips[s]) : 1; // what the pot pays for a chip put in: the more, the less it takes to contend
        int need = 19 - Math.min(9, pot / Math.max(1, cost)) + in / 2;
        return e < need ? 0 : e >= 20 ? MAX_STAKE : e >= 17 ? 3 : 1;
    }

    /** A bot's say: its reckoning runs here, off the tick. */
    boolean think() {
        int s = seatAt(turn);
        if (phase == P_ACT) act(s, wantAct(s));
        else if (phase == P_BET) bet(s, wantBet(s));
        return true;
    }

    // ---- keys and time ----
    private boolean myTurn() {
        return bot[0] < 0 && (phase == P_ACT || phase == P_KEEP || phase == P_BET) && turn < P && seatAt(turn) == 0;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (code == '#' && table.scores) code = '*'; // the board says # shuts it: so it does, and that # is not the game's
        if (code == '*' && !table.all) {
            table.scores = !table.scores;
            return;
        }
        if (code != '#' && table.key(code) || table.scores || table.all || !myTurn()) return;
        boolean hash = code == '#'; // the choice that costs nothing: a 덤 card, the larger card, out
        if (phase == P_ACT) {
            if (act == UP || act == DOWN) cur = 1 - cur;
            else if (hash || act == FIRE) act(0, hash ? GROW : cur);
        } else if (phase == P_KEEP) {
            if (act == LEFT || act == RIGHT) cur = 1 - cur;
            else if (hash) keep(0, Math.max(card[0], drawn), drawn);
            else if (act == FIRE) keep(0, cur == 0 ? card[0] : drawn, drawn);
        } else {
            if (act == UP || act == DOWN) cur = 1 - cur;
            else if (act == LEFT && want > 1) want--;
            else if (act == RIGHT && stake == 0 && want < maxStake(0)) want++;
            else if (hash || act == FIRE) bet(0, hash || cur == 1 ? 0 : want);
        }
    }

    void tick() {
        if (phase == P_ACT || phase == P_BET) {
            int s = seatAt(turn);
            if (bot[s] >= 0) {
                if (--wait <= 0) busy = true;
            } else if (timeUp()) { // out of time: a 덤 card, or out
                if (phase == P_ACT) act(s, GROW);
                else bet(s, 0);
            }
        } else if (phase == P_KEEP) {
            if (timeUp()) keep(0, Math.max(card[0], drawn), drawn);
        } else if (phase == P_OPEN) {
            if (--wait <= 0) openStep();
        } else if (phase == P_SHOW && --wait <= 0) {
            table.lit(-1);
            for (int s = 0; s < P; s++) {
                table.seal(s, false);
                table.say(s, chips[s] + "개");
            }
            if (++round == ROUNDS) {
                phase = P_END;
                over = true;
            } else {
                dealer = (dealer + 1) % P;
                startRound();
            }
        }
    }

    String round() {
        return Math.min(round + 1, ROUNDS) + "/" + ROUNDS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (chips[s] > chips[seat]) p++;
        return p;
    }

    String note(int seat) {
        return "칩 " + chips[seat] + "개";
    }

    int score() {
        return chips[0];
    }

    String scoreText(int v) {
        return "칩 " + v + "개";
    }

    // ---- painting ----
    private void choice(Graphics g, int x, int y, String text, boolean on) {
        Ui.pill(g, x, y, 92, 16, on ? Ui.ACCENT : Ui.RAISED);
        g.setColor(on ? Ui.INK : Ui.TEXT);
        g.drawString(text, x + 46, y + 2, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean mine = myTurn();
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        Ui.panel(g, 4, y, w - 8, 58);
        g.setColor(Ui.SUB);
        g.drawString("덤 카드", 10, y + 3, TL);
        if (stake > 0) g.drawString("판 크기 " + stake, w / 2 + 10, y + 3, TC);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "판돈 " + pot + "개", w - 10, y + 3, TR);
        for (int i = 0; i < nb; i++) {
            if (i < handed) Pieces.hole(g, 10 + i * 34, y + 18, 30, 36, "" + bonus[i]); // handed to a seat: its sum is on the strip
            else Pieces.face(g, 10 + i * 34, y + 18, 30, 36, "" + bonus[i], null);
        }
        g.setColor(Ui.SUB);
        g.drawString(ntoss == 0 ? "버린 카드 없음" : "버린 카드", 116, y + 18, TL);
        for (int i = 0; i < ntoss; i++) Pieces.tile(g, 116 + i * 17, y + 34, 15, 18, false, "" + toss[i]);
        table.paintRumours(g, y + 62, lineH);
        if (!mine && phase != P_END) {
            String s = says != null && phase >= P_OPEN ? says : turn < P ? who(seatAt(turn)) + " 정하고 있어요" : null;
            status(g, s, w, my, phase == P_SHOW && winner == 0 ? GOOD : Ui.SUB);
        }
        // what is the person's: the card, the chips, the choices
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        if (card[0] > 0) Pieces.face(g, 10, my + 7, 28, 40, "" + card[0], null);
        else Pieces.hole(g, 10, my + 7, 28, 40, "쉼");
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 칩 " + chips[0] + "개", 46, my + 5, TL);
        g.setColor(Ui.SUB);
        String hint = state[0] == S_OUT ? "칩이 없어서 쉬어요" : state[0] == S_FIGHT ? "겨루는 중이에요" : state[0] == S_DROP ? "이번 판은 빠졌어요" : "* 점수판  0 소문";
        if (mine && phase == P_ACT) {
            choice(g, 46, my + 21, "카드 더 받기", cur == DRAW);
            choice(g, 142, my + 21, "덤 카드 펴기", cur == GROW);
            hint = "2 8 고르기  5 정하기";
        } else if (mine && phase == P_KEEP) {
            g.drawString("남길 카드", 46, my + 23, TL);
            for (int i = 0; i < 2; i++) {
                int x = 110 + i * 44;
                if (cur == i) Ui.pill(g, x - 3, my + 19, 36, 22, Ui.ACCENT);
                Pieces.tile(g, x, my + 22, 30, 16, false, "" + (i == 0 ? card[0] : drawn));
            }
            hint = "4 6 고르기  5 정하기";
        } else if (mine) {
            choice(g, 46, my + 21, stake > 0 ? "겨루기 " + Math.min(stake, chips[0]) + "개" : "겨루기 " + want + "개", cur == 0);
            choice(g, 142, my + 21, "빠지기", cur == 1);
            hint = stake > 0 ? "2 8 고르기  5 정하기" : "2 8 고르기  4 6 칩  5 정하기";
        }
        g.setColor(mine ? Ui.ACCENT : Ui.SUB);
        g.drawString(hint, 46, my + 41, TL);
        table.paintOver(g, this, top, bottom, chips, "개");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드는 1부터 15까지 한 장씩", "칩은 열다섯 개씩 가져요", "판마다 카드 한 장을 몰래 받고", "칩을 걸어 겨뤄요", "일곱 판 뒤에 칩이", "가장 많으면 이겨요"},
            {"덤 카드", "남은 카드 한 장을 펴 두어요", "이것이 첫 덤 카드예요", "선부터 한 번씩 골라요", "카드를 한 장 더 받아 하나만 남기거나", "덤 카드를 한 장 더 펴요", "덤 카드는 큰 것 석 장만 남아요"},
            {"겨루기", "모두 칩을 한 개씩 내요", "선부터 겨룰지 빠질지 정해요", "처음 겨루는 사람이", "판 크기를 한 개에서 다섯 개로 정하고", "뒤에 겨루는 사람은 같은 수를 내요", "칩이 모자라면 가진 만큼만 내요"},
            {"덤 나누기", "겨루는 카드를 모두 열어요", "카드가 가장 작은 사람부터", "큰 덤 카드를 받아 더해요", "합이 가장 큰 사람이 판돈을 가져요", "합이 같으면 선에 가까운 쪽이에요"},
            {"혼자 겨루면", "혼자 겨루면 카드를 열지 않고", "판돈을 가져가요", "아무도 안 겨루면 판돈은", "다음 판으로 넘어가요", "칩이 없으면 남은 판을 쉬어요"},
            {"키와 시간", "2 8 고르기, 4 6 칩 수, 5 정하기", "# 은 덤 카드 펴기와 빠지기예요", "* 점수판, 0 소문", "고르는 시간은 15초예요", "시간이 다 되면 덤 카드를 펴고", "겨룰 때는 빠져요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 3) return 0;
        int[] hand = {2, 14}, add = {12, 0};
        for (int i = 0; i < 2; i++) {
            int x = cx - 100 + i * 104;
            Ui.panel(g, x, y, 96, 40);
            Pieces.tile(g, x + 6, y + 6, 22, 18, false, "" + hand[i]);
            if (add[i] > 0) Pieces.tile(g, x + 36, y + 6, 22, 18, false, "" + add[i]);
            else Pieces.hole(g, x + 36, y + 6, 22, 18, null);
            g.setColor(i == 0 ? Ui.TEXT : Ui.SUB);
            Arcade.bold(g, "" + (hand[i] + add[i]), x + 78, y + 9, TC);
            g.drawString(i == 0 ? "작은 카드와 덤" : "큰 카드만", x + 48, y + 26, TC);
        }
        return 44;
    }
}
