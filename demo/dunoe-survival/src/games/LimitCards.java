/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 한계 카드 (G06), the person and four bots, 30 chips each. The deck has 35 cards: seven 1s,
 * six 2s, five 3s, four 4s, three 5s, two 6s, one 7, and seven cards that take 1 away. A round:
 *   1. everyone still in pays the ante (1, and one more every three rounds; a seat that has
 *      less pays what it has);
 *   2. a die sets the limit, 5 to 12, and everyone gets three cards: two only they see, one open;
 *   3. betting: check, bet, call, raise or fold. Nobody can bet past the smallest stack among
 *      the seats still in the hand, so everybody can always call and there are no side pots.
 *      A seat raises once per betting;
 *   4. in turn, again and again, each seat takes one more card face down (히트) or stops for
 *      good (스테이), until all have stopped or the deck is out;
 *   5. betting again, and the hands open. The sum nearest the limit without passing it wins
 *      the pot; level, the hand with more cards; still level, they share it (what does not
 *      divide goes to the winner nearest the lead). If every hand is over, they all share.
 * A seat with no chips is out. It ends after fifteen rounds, or sooner when one seat has
 * everything or the person is out; the seats still in are placed by their chips.
 *
 * The plan played until one seat has everything, with the ante up one every ten rounds. Bots
 * played that way took 61 rounds on average and up to 118 (보통 against 보통; twelve minutes
 * before the person's own time): a seat down to one chip pays that as its ante, wins the whole
 * pot because there are no side pots, and is back. So the round count is fixed and the ante
 * climbs faster (../../test/LimitCardsCheck prints the numbers).
 *
 * The bots count the cards they can see (their own and every open one) to know what is left.
 * 쉬움 takes a card while it is more than 3 under the limit, and calls small bets. 보통 takes a
 * card while the chance of going over is under 35 in a hundred, bets a hand it likes and folds
 * to a bet the pot does not pay for. 어려움 weighs every card it could draw by how good the new
 * sum would be, bets more on what it likes, pushes a strong hand as far as the cap goes, calls
 * closer to what the pot pays, and now and then bets with nothing. (Thinking less of a hand
 * the more seats are in was tried and cost it one first place in five against 쉬움.)
 */

import javax.microedition.lcdui.Graphics;

final class LimitCards extends Game {
    static final int P = 5, CHIPS = 30, DECK = 35, HAND = 10, ROUNDS = 15;
    static final int B_CHECK = 0, B_RAISE = 1, B_FOLD = 2;
    static final int P_DEAL = 0, P_BET = 1, P_HIT = 2, P_WAIT = 3, P_OPEN = 4, P_PAY = 5, P_END = 6;
    static final int BET_T = 150, HIT_T = 100, STEP_T = 5, DEAL_T = 12, OPEN_T = 10, PAY_T = 35;
    /** How good a sum is by how far under the limit it is, 0 to 7 and more: what a bot's hand is worth out of 100. */
    static final int[] WORTH = {85, 62, 44, 30, 20, 12, 8, 5};
    static final int RED = 0xD9483B, BACK = 0x5B7DB1;

    final int[] deck = new int[DECK];
    final int[] chips = new int[P], bet = new int[P], n = new int[P], outRound = new int[P], won = new int[P];
    final int[][] cards = new int[P][HAND];
    /** Per seat: in this hand (not out, not folded), stopped taking cards, has acted since the last raise, has raised in this betting. */
    final boolean[] in = new boolean[P], stayed = new boolean[P], acted = new boolean[P], raised = new boolean[P];
    int round, lead, limit, ante, pot, top, phase, wait, actor, betNo, high, cap;
    /** After P_WAIT: the next seat to bet (true) or to take a card (false). */
    boolean betting, opened;
    int cur, amt;
    final String[] log = new String[3];

    int id() {
        return 6;
    }

    String name() {
        return "한계 카드";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        card(g, cx - 10, cy - 8, 11, 15, 4, true);
        card(g, cx - 1, cy - 6, 11, 15, -1, true);
    }

    void begin() {
        int k = 0;
        for (int v = 1; v <= 7; v++) for (int i = v; i <= 7; i++) deck[k++] = v;
        while (k < DECK) deck[k++] = -1;
        for (int s = 0; s < P; s++) {
            chips[s] = CHIPS;
            outRound[s] = 0;
        }
        for (int i = 0; i < log.length; i++) log[i] = null;
        round = 0;
        lead = rnd.nextInt(P);
        startRound();
    }

    /** The ante of a round (the first is 1): one more every three rounds. */
    static int ante(int round) {
        return 1 + (round - 1) / 3;
    }

    static int sum(int[] c, int n) {
        int sum = 0;
        for (int i = 0; i < n; i++) sum += c[i];
        return sum;
    }

    /** A hand as one number to compare: -1 over the limit; else the nearer the limit the more, then the more cards the more. */
    static int value(int sum, int n, int limit) {
        return sum > limit ? -1 : (sum + 16) * 16 + n;
    }

    private void say(String s) {
        for (int i = log.length - 1; i > 0; i--) log[i] = log[i - 1];
        log[0] = s;
    }

    private void pay(int s, int d) {
        chips[s] -= d;
        bet[s] += d;
        pot += d;
    }

    private void startRound() {
        round++;
        ante = ante(round);
        limit = 5 + rnd.nextInt(8);
        for (int i = DECK - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = deck[i];
            deck[i] = deck[j];
            deck[j] = t;
        }
        top = pot = 0;
        opened = false;
        for (int s = 0; s < P; s++) {
            in[s] = outRound[s] == 0;
            stayed[s] = !in[s];
            n[s] = won[s] = bet[s] = 0;
            if (!in[s]) continue;
            pay(s, Math.min(ante, chips[s]));
            for (int i = 0; i < 3; i++) cards[s][n[s]++] = deck[top++];
        }
        say("한계는 " + limit + ", 참가비는 " + ante + "예요");
        phase = P_DEAL;
        wait = DEAL_T;
        time = full = 0;
    }

    private int inHand() {
        int k = 0;
        for (int s = 0; s < P; s++) if (in[s]) k++;
        return k;
    }

    private void startBet(int no) {
        betNo = no;
        high = 0;
        // Nobody bets past the smallest stack still in the hand: everybody can call, so there are no side pots.
        cap = Integer.MAX_VALUE;
        for (int s = 0; s < P; s++) {
            bet[s] = 0;
            acted[s] = raised[s] = false;
            if (in[s]) cap = Math.min(cap, chips[s]);
        }
        if (cap == 0) afterBet();
        else seekBettor(lead);
    }

    /** Seat s is to decide: a bot as a job, the person on the clock. */
    private void ask(int s, int ph, int ticks) {
        actor = s;
        phase = ph;
        if (bot[s] >= 0) {
            busy = true;
        } else {
            clock(ticks);
            cur = 0;
            amt = high + 1;
        }
    }

    /** The first seat from {@code from}, clockwise, that still has to act or to match the bet; none: the betting is over. */
    private void seekBettor(int from) {
        for (int i = 0; i < P; i++) {
            int s = (from + i) % P;
            if (in[s] && (!acted[s] || bet[s] < high)) {
                ask(s, P_BET, BET_T);
                return;
            }
        }
        afterBet();
    }

    private void afterBet() {
        for (int s = 0; s < P; s++) bet[s] = 0;
        if (betNo == 1) seekHitter(lead);
        else {
            phase = P_OPEN;
            wait = OPEN_T;
            say("패를 열어요");
        }
    }

    /** The seat whose turn it is checks or calls, raises the bet to {@code to} in all, or folds. False if it may not. */
    boolean bet(int kind, int to) {
        int s = actor;
        if (phase != P_BET) return false;
        if (kind == B_RAISE) {
            if (raised[s] || to <= high || to > cap) return false;
            say(who(s) + (high == 0 ? " " + to + " 을 걸었어요" : " " + to + " 으로 올렸어요"));
            pay(s, to - bet[s]);
            high = to;
            raised[s] = true;
            for (int i = 0; i < P; i++) acted[i] = false;
            sound(Sound.GOOD);
        } else if (kind == B_FOLD) {
            in[s] = false;
            stayed[s] = true;
            say(who(s) + " 폴드했어요");
            sound(Sound.TOGGLE);
        } else {
            say(who(s) + (high == bet[s] ? " 체크했어요" : " 콜했어요"));
            pay(s, high - bet[s]);
            sound(Sound.MOVE);
        }
        acted[s] = true;
        betting = true;
        phase = P_WAIT;
        wait = STEP_T;
        time = full = 0;
        return true;
    }

    /** The first seat from {@code from} that has not stopped; none, or no card left: on to the second betting. */
    private void seekHitter(int from) {
        for (int i = 0; i < P && top < DECK; i++) {
            int s = (from + i) % P;
            if (!stayed[s]) {
                ask(s, P_HIT, HIT_T);
                return;
            }
        }
        startBet(2);
    }

    /** The seat whose turn it is takes one more card, or stops for good. */
    boolean hit(boolean more) {
        int s = actor;
        if (phase != P_HIT) return false;
        if (more) {
            cards[s][n[s]++] = deck[top++];
            if (n[s] == HAND) stayed[s] = true;
            say(who(s) + " 한 장 받았어요");
            sound(Sound.MOVE);
        } else {
            stayed[s] = true;
            say(who(s) + " 스테이했어요");
            sound(Sound.TOGGLE);
        }
        betting = false;
        phase = P_WAIT;
        wait = STEP_T;
        time = full = 0;
        return true;
    }

    /** The pot goes to the best hand still in; equal hands share it, and what does not divide goes to the one nearest the lead. */
    private void settle() {
        int best = -1, k = 0, name = -1;
        for (int s = 0; s < P; s++) if (in[s]) best = Math.max(best, value(sum(cards[s], n[s]), n[s], limit));
        for (int s = 0; s < P; s++) if (in[s] && value(sum(cards[s], n[s]), n[s], limit) == best) k++;
        int share = pot / k, rest = pot % k;
        for (int i = 0; i < P; i++) {
            int s = (lead + i) % P;
            if (!in[s] || value(sum(cards[s], n[s]), n[s], limit) != best) continue;
            won[s] = share + rest;
            chips[s] += won[s];
            rest = 0;
            name = s;
        }
        say(k == 1 ? who(name) + " 팟 " + pot + " 을 가져가요" : best < 0 ? "모두 넘어서 팟을 나눠요" : k + "명이 팟을 나눠요");
        pot = 0;
        sound(won[0] > 0 ? Sound.BIG : Sound.GOOD);
        phase = P_PAY;
        wait = PAY_T;
    }

    private void endRound() {
        int alive = 0;
        for (int s = 0; s < P; s++) {
            if (outRound[s] == 0 && chips[s] == 0) outRound[s] = round;
            if (outRound[s] == 0) alive++;
        }
        if (alive == 1 || round == ROUNDS || bot[0] < 0 && outRound[0] != 0) {
            phase = P_END;
            over = true;
            return;
        }
        do lead = (lead + 1) % P; while (outRound[lead] != 0);
        startRound();
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || actor != 0) return;
        if (phase == P_BET) {
            boolean canRaise = !raised[0] && high < cap;
            if (act == UP || act == DOWN) {
                do cur = (cur + (act == UP ? 2 : 1)) % 3; while (cur == 1 && !canRaise);
            } else if ((act == LEFT || act == RIGHT) && canRaise) {
                amt = Math.max(high + 1, Math.min(cap, amt + (act == LEFT ? -1 : 1)));
                cur = 1;
            } else if (act == FIRE) {
                bet(cur, amt);
            } else if (code == '*') {
                bet(B_FOLD, 0);
            }
        } else if (phase == P_HIT) {
            if (act == FIRE) hit(true);
            else if (code == '#') hit(false);
        }
    }

    void tick() {
        if (phase == P_BET) {
            if (timeUp()) bet(high == bet[0] ? B_CHECK : B_FOLD, 0);
        } else if (phase == P_HIT) {
            if (timeUp()) hit(false);
        } else if (--wait > 0) {
            return;
        } else if (phase == P_DEAL) {
            startBet(1);
        } else if (phase == P_WAIT) {
            if (!betting) {
                seekHitter((actor + 1) % P);
            } else if (inHand() > 1) {
                seekBettor((actor + 1) % P);
            } else {
                // Everyone else folded: the pot is the last seat's, and its cards stay shut.
                int s = 0;
                while (!in[s]) s++;
                won[s] = pot;
                chips[s] += pot;
                say(who(s) + " 팟 " + pot + " 을 가져가요");
                pot = 0;
                for (int i = 0; i < P; i++) bet[i] = 0;
                sound(s == 0 ? Sound.BIG : Sound.GOOD);
                phase = P_PAY;
                wait = PAY_T / 2;
            }
        } else if (phase == P_OPEN) {
            opened = true;
            settle();
        } else if (phase == P_PAY) {
            endRound();
        }
    }

    // ---- the bots ----
    /** The cards seat s cannot see, by value (index 0 is the card that takes 1 away): the deck less its own cards and every open one. */
    private void unseen(int s, int[] left) {
        left[0] = 7;
        for (int v = 1; v <= 7; v++) left[v] = 8 - v;
        for (int i = 0; i < n[s]; i++) left[Math.max(0, cards[s][i])]--;
        for (int o = 0; o < P; o++) if (o != s && n[o] > 0) left[Math.max(0, cards[o][2])]--;
    }

    /** What bot s makes of its hand, out of 100. Before the cards are taken, a hand with room under the limit counts for what it may become. */
    private int worth(int s) {
        int gap = limit - sum(cards[s], n[s]);
        if (gap < 0) return gap == -1 && betNo == 1 ? 15 : 4;
        int w = WORTH[Math.min(gap, 7)] + 3 * (n[s] - 3);
        return betNo == 1 && gap >= 2 ? Math.max(w, 40) : w;
    }

    boolean think() {
        int s = actor, lvl = bot[s], sum = sum(cards[s], n[s]);
        if (phase == P_HIT) {
            boolean more;
            if (lvl == EASY) {
                more = sum < limit - 3;
            } else {
                int[] left = new int[8];
                unseen(s, left);
                int all = 0, over = 0, gain = 0;
                for (int v = 0; v <= 7; v++) {
                    int to = sum + (v == 0 ? -1 : v);
                    all += left[v];
                    if (to > limit) over += left[v];
                    else gain += left[v] * WORTH[Math.min(limit - to, 7)];
                }
                // 보통: under the limit, and going over less likely than 35 in a hundred. 어려움: the cards it could draw, weighed.
                if (lvl == NORMAL) more = sum < limit && over * 100 < 35 * all;
                else more = gain > all * (sum > limit ? 0 : WORTH[Math.min(limit - sum, 7)]);
            }
            hit(more);
            return true;
        }
        int toCall = high - bet[s];
        boolean canRaise = !raised[s] && high < cap;
        if (lvl == EASY) {
            if (toCall == 0) bet(canRaise && rnd.nextInt(10) == 0 ? B_RAISE : B_CHECK, high + 1);
            else bet(toCall <= 2 || rnd.nextInt(2) == 0 ? B_CHECK : B_FOLD, 0);
            return true;
        }
        int st = worth(s), room = cap - high;
        if (lvl == HARD) {
            if (canRaise && toCall == 0 && st < 60 && rnd.nextInt(8) == 0) st = 70; // a bet with nothing, now and then
        }
        if (canRaise && st >= (toCall == 0 ? 60 : 78)) {
            int up = lvl == HARD && st >= 85 ? room : Math.max(1, room * (st - 45) / (lvl == HARD ? 60 : 110));
            bet(B_RAISE, high + Math.min(room, up));
        } else if (toCall == 0 || st * (pot + toCall) >= (lvl == HARD ? 110 : 140) * toCall) {
            bet(B_CHECK, 0);
        } else {
            bet(B_FOLD, 0);
        }
        return true;
    }

    // ---- result ----
    String round() {
        return round + "판";
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) {
            if (outRound[seat] == 0 ? outRound[s] == 0 && chips[s] > chips[seat] : outRound[s] == 0 || outRound[s] > outRound[seat]) p++;
        }
        return p;
    }

    String note(int seat) {
        return outRound[seat] == 0 ? "칩 " + chips[seat] : outRound[seat] + "판에 탈락";
    }

    int score() {
        return chips[0];
    }

    String scoreText(int v) {
        return "칩 " + v;
    }

    // ---- painting ----
    /** A card: its back, or its number. The card that takes 1 away is a red 1 under a bar. */
    private void card(Graphics g, int x, int y, int w, int h, int v, boolean up) {
        g.setColor(Arcade.SUB);
        g.fillRoundRect(x - 1, y - 1, w + 2, h + 2, 5, 5);
        g.setColor(up ? Arcade.WHITE : BACK);
        g.fillRoundRect(x, y, w, h, 4, 4);
        if (!up) return;
        g.setColor(v < 0 ? RED : Arcade.TEXT);
        g.drawString("" + Math.abs(v), x + w / 2 + (v < 0 ? 2 : 0), y + (h - lineH) / 2, TC);
        if (v < 0) g.fillRect(x + 1, y + h / 2 - 1, w / 2 - 3, 2);
    }

    /** A sum for the screen: one under zero is put in words (three of the red cards make «빼기 3»). */
    private static String words(int sum) {
        return sum < 0 ? "빼기 " + -sum : "" + sum;
    }

    private void tile(Graphics g, int x, int y, int w, String label, String value, int color) {
        Arcade.card(g, x, y, w, 2 * lineH + 4, 10);
        g.setColor(Arcade.SUB);
        g.drawString(label, x + w / 2, y + 1, TC);
        g.setColor(color);
        Arcade.bold(g, value, x + w / 2, y + lineH + 2, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && actor == 0 && (phase == P_BET || phase == P_HIT);
        boolean turns = phase == P_BET || phase == P_HIT || phase == P_WAIT;
        int ph = 4 * lineH + 9;
        for (int s = 1; s < P; s++) {
            int x = 3 + (s - 1) * 59, y = top + 1;
            if (turns && actor == s) {
                g.setColor(Arcade.ACCENT);
                g.fillRoundRect(x - 2, y - 2, 60, ph + 4, 12, 12);
            }
            Arcade.card(g, x, y, 56, ph, 10);
            face(g, s, x + 9, y + 9, 5);
            g.setColor(Arcade.TEXT);
            g.drawString(seat(s), x + 17, y + 2, TL);
            if (outRound[s] != 0) {
                g.setColor(0xC9CED6);
                g.drawString("탈락", x + 28, y + lineH + 6, TC);
                continue;
            }
            g.setColor(Arcade.SUB);
            g.drawString("칩 " + chips[s], x + 5, y + lineH + 3, TL);
            if (s == lead) {
                g.setColor(Arcade.ACCENT);
                Arcade.play(g, x + 48, y + lineH + 10, 3);
            }
            int cy = y + 2 * lineH + 5, show = in[s] && opened ? n[s] : 1, step = n[s] <= 4 ? 12 : 44 / (n[s] - 1);
            for (int i = 0; i < n[s]; i++) {
                int c = i == 0 ? 2 : i <= 2 ? i - 1 : i; // the open card first
                card(g, x + 4 + i * step, cy, 10, lineH, cards[s][c], i < show);
            }
            String t = null;
            int color = Arcade.SUB;
            if (!in[s]) {
                t = "폴드";
                color = 0xC9CED6;
            } else if (opened) {
                int sum = sum(cards[s], n[s]);
                t = sum > limit ? "넘음 " + sum : "합 " + words(sum);
                color = won[s] > 0 ? GOOD : sum > limit ? BAD : Arcade.TEXT;
            } else if (bet[s] > 0 && phase != P_DEAL) {
                t = "걸기 " + bet[s];
                color = Arcade.TEXT;
            } else if (stayed[s] && (phase == P_HIT || phase == P_WAIT && !betting)) {
                t = "스테이";
            }
            if (t != null) {
                g.setColor(color);
                g.drawString(t, x + 28, y + 3 * lineH + 7, TC);
            }
        }
        int y = top + ph + 8;
        tile(g, 6, y, 72, "한계", "" + limit, Arcade.ACCENT);
        tile(g, 84, y, 72, "팟", "" + pot, Arcade.TEXT);
        tile(g, 162, y, 72, "참가비", "" + ante, Arcade.TEXT);
        y += 2 * lineH + 10;
        if (outRound[0] == 0) {
            int step = n[0] <= 9 ? 26 : 208 / (n[0] - 1);
            for (int i = 0; i < n[0]; i++) card(g, 8 + i * step, y, 22, 28, cards[0][i], me || opened);
            if (n[0] > 0) {
                // The open card: a mark under it, so the person knows which one the others see.
                g.setColor(Arcade.ACCENT);
                g.fillRect(8 + 2 * step + 4, y + 30, 14, 2);
            }
            int sum = sum(cards[0], n[0]);
            g.setColor(!in[0] ? 0xC9CED6 : sum > limit ? BAD : Arcade.TEXT);
            Arcade.bold(g, !in[0] ? "폴드" : sum > limit ? "넘음 " + sum : "합 " + words(sum), 8, y + 35, TL);
            g.setColor(Arcade.SUB);
            g.drawString("칩 " + chips[0] + (bet[0] > 0 ? ", 걸기 " + bet[0] : ""), w - 8, y + 35, TR);
        }
        y += 40 + lineH;
        if (mine && phase == P_BET) {
            boolean canRaise = !raised[0] && high < cap;
            String[] row = {high == bet[0] ? "체크" : "콜 " + (high - bet[0]), (high == 0 ? "베팅 " : "레이즈 ") + amt, "폴드"};
            for (int i = 0; i < 3; i++, y += lineH + 3) {
                if (i == cur) {
                    g.setColor(Arcade.TEXT);
                    g.fillRoundRect(12, y - 1, w - 24, lineH + 2, 10, 10);
                }
                g.setColor(i == cur ? Arcade.WHITE : i == 1 && !canRaise ? 0xC9CED6 : Arcade.TEXT);
                g.drawString(row[i], 22, y, TL);
                if (i == 1 && canRaise) g.drawString("4 6 으로 " + (high + 1) + " 부터 " + cap + " 까지", w - 22, y, TR);
            }
        } else {
            for (int i = log.length - 1; i >= 0; i--) {
                if (log[i] == null) continue;
                g.setColor(i == 0 ? Arcade.TEXT : Arcade.SUB);
                g.drawString(log[i], w / 2, y, TC);
                y += lineH + 3;
            }
        }
        String s = null;
        if (mine) s = phase == P_BET ? "2 8 고르기, 5 정하기, * 폴드" : "5 히트, # 스테이";
        else if (phase == P_PAY && won[0] > 0 && me) s = "칩 " + won[0] + " 을 받았어요";
        status(g, s, w, bottom, mine ? Arcade.ACCENT : GOOD);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드 숫자를 더한 값이", "한계를 넘지 않으면서", "한계에 가장 가까우면 이겨요", "이긴 사람이 팟을 가져가요", "열다섯 판 뒤에 칩이 많아야 이겨요", "칩을 모두 잃으면 탈락이에요"},
            {"카드와 한계", "1 은 일곱 장, 2 는 여섯 장", "이렇게 줄어서 7 은 한 장이에요", "빨간 카드 일곱 장은 1 을 빼요", "한계는 판마다 주사위가 정해요", "5 에서 12 사이예요"},
            {"한 판의 순서", "참가비를 내고 세 장을 받아요", "두 장은 나만 보고", "한 장은 모두가 봐요", "베팅하고, 카드를 더 받고", "다시 베팅한 뒤 패를 열어요"},
            {"베팅", "체크, 베팅, 콜, 레이즈, 폴드", "가운데 하나를 골라요", "남은 사람 가운데 칩이", "가장 적은 사람의 칩까지만", "걸 수 있어요", "레이즈는 한 번씩이에요"},
            {"히트와 스테이", "히트는 한 장 더 받기예요", "스테이는 그만 받기예요", "스테이는 되돌릴 수 없어요", "합이 같으면 카드가 많은 쪽이", "이기고, 그래도 같으면 나눠요", "모두 넘으면 팟을 나눠요"},
            {"키와 시간", "2 8 고르기, 4 6 금액, 5 정하기", "* 는 바로 폴드예요", "5 히트, # 스테이", "베팅 15초, 히트 10초예요", "넘기면 체크나 폴드, 스테이예요", "참가비는 세 판마다 올라요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        int[] eg = {4, 5, -1};
        for (int i = 0; i < 3; i++) card(g, cx - 78 + i * 26, y + 3, 22, 28, eg[i], true);
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, "합 8", cx + 6, y + 10, TL);
        tile(g, cx + 44, y, 44, "한계", "9", Arcade.ACCENT);
        return 36;
    }
}
