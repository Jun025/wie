/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * The betting three games share (이마 카드, 이마 족보, 앞뒤 카드): two sides, chips, and hand after hand of the same
 * shape. Both put one chip in, the cards are dealt, and from the one who leads they take turns: 더 걸기 (raise the
 * stake above the other's), 맞추기 (match it, and the cards are opened) or 접기 (give the hand up). The one who
 * leads has to bet at least one or fold. Nobody may stake more than the poorer side could match. The better
 * cards take what was put in; level, it stays for the next hand. The lead changes every hand. The game is over
 * when a side has no chips, or after thirty hands.
 *
 * A game that extends this says what a hand's cards are and who wins them (deal, showdown), what folding or
 * losing costs beyond the stake (foldFine, winFine), how its bots judge (judge), and paints the cards; the turns,
 * the chips, the person's keys and the rest of the screen are here, once. A game may have each side settle
 * something in secret before it bets (picks: 앞뒤 카드's face), and a side may then stake double (BOTH).
 *
 * This is a Game, not a part a game holds: everything a hand is made of is a field of the game itself, so
 * 이어하기 brings it back and ../test/HubCheck compares it like any other game's.
 */

import javax.microedition.lcdui.Graphics;

abstract class BetDuel extends Game {
    static final int P_PICK = 0, P_BET = 1, P_OPEN = 2, P_REST = 3, P_END = 4;
    /** What a side does on its turn. A bot's judge() answers one of these, a raise with its size: RAISE + 4 * n. */
    static final int RAISE = 0, CALL = 1, FOLD = 2;
    static final String[] ACTS = {"더 걸기", "맞추기", "접기"};
    /** A pick that is not one of picks(): both, at double the stake. */
    static final int BOTH = 2;
    static final int TURN_T = 200, PICK_T = 150, OPEN_T = 20, REST_T = 34, HANDS = 30, RAISES = 4;

    /** By side: chips held, units staked this hand, chips a unit costs it (2 for BOTH), chips put in this hand, what it settled in secret (-1 = not yet). */
    final int[] chips = new int[2], bet = new int[2], weight = new int[2], paid = new int[2], pick = new int[2];
    /** What lies in the middle: this hand's chips and what earlier level hands left. */
    int pot;
    int phase, lead, mover, hand, wait, raises;
    /** How the hand ended: who folded (-1 = nobody), who won (-1 = level or not yet), what the winner took, the fine on top. */
    int folded, winner, took, fine;
    /** The last thing done at the table, for the line under the pot: who, which of ACTS (-1 = nothing yet), how many. */
    int saidBy, said, saidN;
    /** The person's choice being made: which of ACTS, how many chips more, which pick. */
    int sel, amt, pcur, why;

    // ---- what a game of this kind supplies ----
    /** Chips each side starts with. */
    abstract int stake();

    /** A new hand's cards. */
    abstract void deal();

    /** Who has the better cards: 0, 1, or -1 for level. */
    abstract int showdown();

    /** Every card of the hand is now open to both (a fold opens them too): a game that counts cards counts here. */
    void shown() {}

    /** What seat d owes the other for folding, beyond what it put in. */
    int foldFine(int d) {
        return 0;
    }

    /** What the loser owes seat w for winning at the showdown, beyond the pot. */
    int winFine(int w) {
        return 0;
    }

    /** In how many of a hundred weak hands 어려움 bets big on nothing. */
    int bluffs() {
        return 12;
    }

    /** What each side settles in secret before it bets, as the words to choose from; null = nothing. */
    String[] picks() {
        return null;
    }

    /** A bot's pick: an index into picks(), or BOTH. */
    int choose(int d, int r) {
        return 0;
    }

    /** A bot's turn: FOLD, CALL, or RAISE + 4 * n. It may read what seat d sees, and nothing else. */
    abstract int judge(int d, int r);

    /** Paints the cards: the other side's zone from theirY (66 high), the person's from myY (52 high). */
    abstract void cards(Graphics g, int theirY, int myY, int w);

    /** What the result line says of a showdown beyond who took the pot (null = nothing). */
    String told() {
        return null;
    }

    // ---- the hand ----
    void begin() {
        chips[0] = chips[1] = stake();
        pot = hand = 0;
        lead = 1 - (rnd.nextInt(1000) & 1); // not nextInt(2): that is the seed's top bit, the same for seeds that lie close
        startHand();
    }

    private void startHand() {
        hand++;
        lead = 1 - lead;
        folded = winner = said = -1;
        took = fine = raises = saidBy = saidN = 0;
        for (int d = 0; d < 2; d++) {
            bet[d] = 0;
            weight[d] = 1;
            pick[d] = -1;
            paid[d] = Math.min(1, chips[d]); // the chip both put in
            chips[d] -= paid[d];
            pot += paid[d];
        }
        deal();
        mover = lead;
        ask();
    }

    /** The most units a side may have staked: what the poorer side can still match. */
    int cap() {
        return Math.min((chips[0] + weight[0] * bet[0]) / weight[0], (chips[1] + weight[1] * bet[1]) / weight[1]);
    }

    /** The mover's turn: its pick first if the game has one, then its bet; with nothing left to bet, the cards. */
    private void ask() {
        int d = mover;
        if (picks() != null && pick[d] < 0) {
            phase = P_PICK;
        } else if (bet[0] == bet[1] && cap() <= bet[d]) { // level, and nobody can stake more
            if (picks() != null && pick[1 - d] < 0) {
                mover = 1 - d;
                ask();
            } else {
                toOpen();
            }
            return;
        } else {
            phase = P_BET;
        }
        if (bot[d] >= 0) {
            busy = true;
            return;
        }
        clock(phase == P_PICK ? PICK_T : TURN_T);
        sel = bet[1 - d] > bet[d] ? CALL : RAISE;
        amt = 1;
        pcur = why = 0;
    }

    /** Seat d settles its pick; false if it may not (not its turn to, already settled, or BOTH beyond its chips). */
    boolean pick(int d, int what) {
        String[] p = picks();
        if (phase != P_PICK || mover != d || pick[d] >= 0 || p == null || what < 0 || what > BOTH || what < BOTH && what >= p.length) return false;
        if (what == BOTH && chips[d] < 2 * Math.max(1, bet[1 - d])) return false;
        pick[d] = what;
        if (what == BOTH) {
            weight[d] = 2;
            say(d, 3, 0);
        }
        time = full = 0;
        sound(Sound.TOGGLE);
        ask();
        return true;
    }

    private void pay(int d, int units) {
        int c = weight[d] * units;
        chips[d] -= c;
        pot += c;
        paid[d] += c;
        bet[d] += units;
    }

    private void say(int d, int what, int n) {
        saidBy = d;
        said = what;
        saidN = n;
    }

    /** Seat d stakes n units more than the other has; false if it may not. */
    boolean raise(int d, int n) {
        int o = 1 - d;
        if (phase != P_BET || mover != d || n < 1 || bet[o] + n > cap()) return false;
        pay(d, bet[o] + n - bet[d]);
        raises++;
        say(d, RAISE, n);
        time = full = 0;
        sound(Sound.MOVE);
        mover = o;
        ask();
        return true;
    }

    /** Seat d matches the other's stake and the cards are opened; false if there is nothing to match. */
    boolean call(int d) {
        int o = 1 - d;
        if (phase != P_BET || mover != d || bet[o] <= bet[d]) return false;
        pay(d, bet[o] - bet[d]);
        say(d, CALL, 0);
        sound(Sound.MOVE);
        if (picks() != null && pick[o] < 0) { // never so: the one who bet first has picked
            mover = o;
            ask();
        } else {
            toOpen();
        }
        return true;
    }

    /** Seat d gives the hand up. */
    boolean fold(int d) {
        if (phase != P_BET || mover != d) return false;
        folded = d;
        say(d, FOLD, 0);
        settle(1 - d);
        return true;
    }

    private void toOpen() {
        phase = P_OPEN;
        wait = OPEN_T;
        time = full = 0;
    }

    /** The hand is seat w's (-1 = level: the pot stays). */
    private void settle(int w) {
        winner = w;
        took = fine = 0;
        if (w >= 0) {
            int l = 1 - w;
            took = pot;
            chips[w] += pot;
            pot = 0;
            fine = Math.min(chips[l], folded == l ? foldFine(l) : winFine(w));
            chips[l] -= fine;
            chips[w] += fine;
        }
        shown();
        phase = P_REST;
        wait = REST_T;
        time = full = 0;
        sound(w == 0 ? Sound.GOOD : w == 1 ? Sound.BAD : Sound.TOGGLE);
        if (w == 1 && fine > 0) buzz(100);
    }

    private void nextHand() {
        if (hand == HANDS || pot == 0 && (chips[0] == 0 || chips[1] == 0)) {
            phase = P_END;
            over = true;
        } else {
            startHand();
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || mover != 0 || phase != P_PICK && phase != P_BET) return;
        boolean go = act == FIRE || code == '0';
        if (phase == P_PICK) {
            if (code == '#') {
                why = pick(0, BOTH) ? 0 : 1;
                if (why > 0) sound(Sound.BAD);
            } else if (act == LEFT || act == RIGHT) {
                pcur = (pcur + 1) % picks().length;
                why = 0;
            } else if (go) {
                pick(0, pcur);
            }
            return;
        }
        boolean canRaise = bet[1] + 1 <= cap(), canCall = bet[1] > bet[0];
        if (act == UP || act == DOWN) {
            do sel = (sel + (act == UP ? 2 : 1)) % 3; while (sel == RAISE && !canRaise || sel == CALL && !canCall);
        } else if (act == LEFT || act == RIGHT) {
            if (sel == RAISE && canRaise) amt = Math.max(1, Math.min(cap() - bet[1], amt + (act == LEFT ? -1 : 1)));
        } else if (go) {
            if (sel == RAISE) raise(0, amt);
            else if (sel == CALL) call(0);
            else fold(0);
        }
    }

    void tick() {
        if (phase == P_PICK) {
            if (timeUp()) pick(0, 0); // out of time: the first of the picks
        } else if (phase == P_BET) {
            if (timeUp() && !call(0) && !raise(0, 1)) fold(0); // out of time: match, or bet the least
        } else if (phase == P_OPEN) {
            if (--wait == 0) settle(showdown());
        } else if (phase == P_REST && --wait == 0) {
            nextHand();
        }
    }

    boolean think() {
        int d = mover, o = 1 - d, r = rnd.nextInt(1000);
        busy = false;
        if (phase == P_PICK) {
            if (!pick(d, choose(d, r))) pick(d, 0);
            return !busy;
        }
        int a = judge(d, r), kind = a & 3, room = cap() - bet[o];
        if (kind == RAISE && (room < 1 || raises >= RAISES && bet[o] > bet[d])) kind = CALL; // nothing to raise with, or enough of it
        if (kind == CALL && bet[o] <= bet[d]) kind = room >= 1 ? 3 : FOLD; // nothing to match: the least bet
        if (kind == RAISE) raise(d, Math.max(1, Math.min(a >> 2, room)));
        else if (kind == 3) raise(d, 1);
        else if (kind == CALL) call(d);
        else fold(d);
        return !busy;
    }

    /**
     * A bot's bet from how its cards may stand: it wins in {@code win} and loses in {@code lose} of {@code of} cases
     * (the rest are level), and {@code fineOf} is what folding costs it beyond its stake, in chips times {@code of}.
     * 보통 bets by that. 어려움 also reads the other's stake (two units or more: it has seen something that makes it
     * sure, so a third of the cases, from three units half of them, are no longer counted as wins), and bets on
     * nothing now and then.
     */
    int byOdds(int d, int lvl, int win, int lose, int of, int fineOf, int r) {
        int o = 1 - d, toCall = weight[d] * (bet[o] - bet[d]), room = cap() - bet[o];
        if (lvl == HARD && bet[o] >= 2) {
            int cut = Math.min(win, of / (bet[o] >= 3 ? 2 : 3));
            win -= cut;
            of -= cut;
        }
        int p = win * 1000 / Math.max(1, of);
        if (p >= 700 && room >= 1) return RAISE + 4 * (1 + (p - 700) * Math.min(room, 5) / 300);
        if (lvl == HARD && p < 350 && room >= 2 && raises < 2 && r % 100 < bluffs()) return RAISE + 4 * (2 + r / 100 % 3);
        if (toCall > 0) return (long) win * pot - (long) lose * toCall + fineOf >= 0 ? CALL : FOLD;
        return (long) win * (pot + weight[d]) - (long) lose * weight[d] + fineOf >= 0 ? RAISE + 4 : FOLD;
    }

    /** The help pages the games of this kind share: how a hand is bet, and the keys. */
    static final String[] HELP_BET = {"걸기", "둘 다 먼저 칩 1개를 내요", "더 걸기는 상대보다 더 거는 거예요", "맞추기는 같게 걸고 카드를 열어요", "접기는 그 판을 내주는 거예요", "접어도 두 카드는 열어요", "먼저 거는 쪽은 걸거나 접어야 해요", "먼저 거는 쪽은 판마다 바뀌어요"};
    static final String[] HELP_END = {"판의 끝", "한쪽 칩이 다 떨어지면 끝나요", "서른 판을 하면", "칩이 많은 쪽이 이겨요", "칩이 적은 쪽이 낼 수 있는 만큼만", "걸 수 있어요"};
    static final String[] HELP_KEYS = {"키와 시간", "2 8 로 할 일을 골라요", "4 6 으로 더 걸 칩 수를 바꿔요", "5 로 정해요", "한 번에 20초예요", "시간이 다 되면 맞추거나", "칩 1개를 걸어요"};

    // ---- result ----
    String round() {
        return hand + "/" + HANDS;
    }

    int place(int seat) {
        return chips[seat] >= chips[1 - seat] ? 1 : 2;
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
    /** Whether the hand's cards are open to both. */
    final boolean open() {
        return phase == P_REST || phase == P_END;
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int me = 0, op = 1, y = top + 2;
        boolean mine = bot[me] < 0 && mover == me && (phase == P_PICK || phase == P_BET);
        face(g, op, 16, y + 9, 8);
        g.setColor(Ui.TEXT);
        g.drawString(seat(op) + (lead == op ? "  먼저" : ""), 30, y + 3, TL);
        Arcade.bold(g, "칩 " + chips[op] + "개", w - 10, y + 3, TR);
        cards(g, top + 22, top + 126, w);
        // the middle: what each put in, the pot, and the last thing done
        y = top + 92;
        Ui.panel(g, 8, y, w - 16, 31);
        g.setColor(Ui.SUB);
        g.drawString(seat(op) + " " + paid[op] + "개", 16, y + 3, TL);
        g.drawString(seat(me) + " " + paid[me] + "개", w - 16, y + 3, TR);
        Pieces.chip(g, w / 2 - 34, y + 9, 5, Ui.ACCENT);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "판돈 " + (phase == P_REST && winner >= 0 ? took : pot) + "개", w / 2 + 4, y + 3, TC); // a hand just won: what it was
        if (said >= 0) {
            g.setColor(Ui.SUB);
            g.drawString(seat(saidBy) + ": " + (said == 3 ? "양쪽 걸기" : ACTS[said] + (said == RAISE ? " " + saidN + "개" : "")), w / 2, y + 17, TC);
        }
        // the person's choice
        y = top + 182;
        if (mine && phase == P_PICK) {
            String[] p = picks();
            for (int i = 0; i < p.length; i++) {
                Ui.pill(g, w / 2 - 74 + i * 76, y + 6, 72, lineH + 8, i == pcur ? Ui.ACCENT : Ui.RAISED);
                g.setColor(i == pcur ? Ui.INK : Ui.TEXT);
                Arcade.bold(g, p[i], w / 2 - 38 + i * 76, y + 10, TC);
            }
            g.setColor(Ui.SUB);
            g.drawString("# 양쪽 걸기", w / 2, y + 32, TC);
        } else if (mine) {
            boolean canRaise = bet[op] + 1 <= cap(), canCall = bet[op] > bet[me];
            for (int a = 0, ry = y + (canRaise && canCall ? 0 : 8); a < 3; a++) { // the rows there are, one under the other
                boolean can = a == RAISE ? canRaise : a == CALL ? canCall : true;
                if (!can) continue;
                Ui.pill(g, 44, ry, w - 88, lineH + 4, a == sel ? Ui.ACCENT : Ui.RAISED);
                g.setColor(a == sel ? Ui.INK : Ui.TEXT);
                String s = a == RAISE ? ACTS[a] + " " + amt + "개" : a == CALL ? ACTS[a] + " " + weight[me] * (bet[op] - bet[me]) + "개" : ACTS[a];
                if (a == sel) Arcade.bold(g, s, w / 2, ry + 2, TC);
                else g.drawString(s, w / 2, ry + 2, TC);
                ry += 17;
            }
        }
        y = top + 236;
        face(g, me, 16, y + 9, 8);
        g.setColor(Ui.TEXT);
        g.drawString(seat(me) + (lead == me ? "  먼저" : ""), 30, y + 3, TL);
        Arcade.bold(g, "칩 " + chips[me] + "개", w - 10, y + 3, TR);
        String s;
        int color = Ui.SUB;
        if (mine && phase == P_PICK) {
            s = why > 0 ? "양쪽에 걸 칩이 모자라요" : "4 6 으로 고르고 5 로 정해요";
            if (why > 0) color = BAD;
        } else if (mine) {
            s = sel == RAISE ? "2 8 고르기, 4 6 칩 수, 5 정하기" : "2 8 고르기, 5 정하기";
        } else if (phase == P_PICK || phase == P_BET) {
            s = who(op) + " 정하고 있어요";
        } else if (phase == P_OPEN) {
            s = "카드를 열어요";
        } else if (phase == P_END) {
            s = "칩을 다 세었어요";
        } else if (winner < 0) {
            s = "같아서 판돈이 다음 판으로 넘어가요";
            color = Ui.TEXT;
        } else {
            String extra = told();
            s = folded >= 0 ? who(folded) + " 접었어요" + (fine > 0 ? ". 벌칙 " + fine + "개" : "") : extra != null ? extra : who(winner) + " 판돈 " + took + "개를 얻었어요";
            color = winner == me ? GOOD : Ui.TEXT;
        }
        status(g, s, w, bottom, color);
    }
}
