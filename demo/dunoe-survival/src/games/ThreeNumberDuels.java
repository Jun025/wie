/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 세 숫자 맞대결 (G61), the person and eight bots. Everyone holds nine cards: three each of 1, 2 and 3. That
 * is eighty-one cards, an odd number, and a duel always takes two: when all is played somebody is left with
 * a card. Twelve times round the table, the seat whose turn it is challenges another; the two each put one
 * card face down, the higher number is a win, the same number is nothing, and both cards are gone. Most wins
 * at the end is first, but a seat that still holds even one card has no wins at all.
 *
 * What the plan's G61 section leaves to us: seats take turns (no walking about), and a challenged seat may
 * turn a challenge down once a turn: the challenger then picks someone else, who has to take it. A turn has
 * no pass. The cards a seat has played are open to all, so what it still holds can be counted (the strip
 * says how many cards, the board what it was seen to play); a card that was given is not seen.
 *
 * Promises (Pact.java), one time of speaking on each of the person's turns:
 *   「다음 차례에 나를 골라 줘요」  the asked seat picks the asker on its next turn, and the asker takes it;
 *   「한 번씩 져 줘요」            the asker plays a 1 the next time the two meet, the asked seat the time after;
 *   「n 카드 한 장 줄게요」         a card changes hands at once (the giver is one card nearer to none).
 * A bot keeps the 1s it has promised out of its other duels, and offers no more 져 주기 than it has 1s for.
 * A promise shows in what is played, which everyone sees, so nothing more is opened to tell kept from broken.
 * A bot that keeps a 져 주기 plays its 1; one that goes back on it plays its highest card instead, and one
 * that goes back on 「나를 골라 줘요」 picks anyone but the asker.
 *
 * The bots read what is public (the cards each seat was seen to play, how many it holds, whose turn it is)
 * and their own hand and promises: est(), worth(), gain() and the pick never look into another seat's hand,
 * and a bot's card is down before the person's. 쉬움 picks and plays at random and turns down one challenge
 * in seven. 보통 picks the seat its best card does best against, by what that seat has left to play, and
 * plays that card (a card kept is worth what it would win later: nothing for a 1, more for a 3). 어려움 does
 * the same until five seats or fewer hold cards; then it tries each seat it could pick, plays the rest of
 * the round out a few times with everyone picking at random, and picks where it was left with a card least
 * often. Every bot takes a challenge when it has no turn to spare.
 */

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

final class ThreeNumberDuels extends Game implements Pact.Host {
    static final int P = 9, ROUNDS = 12, EACH = 3, TALKS = 1;
    /** The promises, as the frame's kinds: to pick the asker, to lose in turn, to hand a card over. */
    static final int K_PLAY = Pact.TOGETHER, K_TURNS = Pact.SPARE, K_GIVE = Pact.SWAP;
    static final int P_DEAL = 0, P_PICK = 1, P_ANSWER = 2, P_CARD = 3, P_SEALED = 4, P_SHOW = 5, P_END = 6;
    static final int J_NONE = 0, J_DEAL = 1, J_PICK = 2, J_ANSWER = 3, J_CARD = 4;
    /** Ticks: the person's clocks, a bot's pause before it picks, the cards face down and open (longer when the person is one of the two). */
    static final int PICK_T = 100, ANSWER_T = 60, CARD_T = 100, BOT_T = 4, SEAL_T = 5, SHOW_T = 13, SEAL_ME_T = 15, SHOW_ME_T = 25;
    /** 쉬움 turns down this many challenges in a hundred; 어려움 tries its picks out from this many holders down, this many times each. */
    static final int EASY_REFUSES = 15, ENDGAME = 5, ROLLS = 6;
    /** The guard on a turn's length: after this many refusals in one turn a challenge is taken, whatever the seat would say. The rule itself allows one. */
    static final int MOST_REFUSALS = P;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** Per seat: the cards held by number (1 ~ 3), the cards it was seen to play, how many it holds, its wins, its line on the score board. */
    final int[][] hand = new int[P][4], seen = new int[P][4];
    final int[] left = new int[P], wins = new int[P], tally = new int[P];
    /** A 져 주기 promise: 0 until the asker has played its 1, then 1. */
    final int[] stage = new int[Pact.MAX];
    /** For the checks: a muted seat makes and takes no offers. Not a round's state: begin() leaves it. */
    final boolean[] mute = new boolean[P];
    /**
     * The turn: its place in the round, whose it is, who is challenged, who turned it down, the promise the pick answers,
     * the two cards down (0 = not yet), who won the last duel (-1 = nobody, -2 = none yet), and the person's cursor.
     */
    int phase, job, round, first, ti, cur, opp, refused, honour, cardCur, cardOpp, won, wait, cs;
    /** Counted for the checks: duels, challenges turned down, and the most turned down in one turn. */
    int duels, refusals, mostRefused, refusedNow;
    String msg;
    /** 어려움's pick: the seats it could challenge, how often each try left it with a card, the table a try plays on. */
    final int[] cand = new int[P], stuck = new int[P], sim = new int[P];
    int ncand, ci, ri;

    int id() {
        return 61;
    }

    int tags() {
        return tags(PACT, 0, BUNDLE2);
    }

    String name() {
        return "세 숫자 맞대결";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int v = 1; v <= 3; v++) {
            int x = cx - 18 + v * 7;
            g.setColor(v == 3 ? Ui.KIND[PACT - 1] : Ui.PAPER);
            g.fillRoundRect(x, cy - 8 + (v == 2 ? -2 : 0), 8, 15, 3, 3);
            g.setColor(Ui.INK);
            for (int i = 0; i < v; i++) g.fillRect(x + 3, cy - 5 + (v == 2 ? -2 : 0) + i * 4, 2, 2);
        }
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) {
            for (int v = 0; v <= 3; v++) {
                hand[s][v] = v == 0 ? 0 : EACH;
                seen[s][v] = 0;
            }
            left[s] = 3 * EACH;
            wins[s] = cand[s] = stuck[s] = sim[s] = 0;
        }
        for (int p = 0; p < Pact.MAX; p++) stage[p] = 0;
        first = rnd.nextInt(1000) % P;
        round = duels = refusals = mostRefused = refusedNow = wait = cs = ci = ri = 0;
        cur = opp = refused = honour = ncand = -1;
        cardCur = cardOpp = 0;
        won = -2;
        msg = null;
        refresh();
        startRound();
    }

    /** A time round the table begins: a stretch of talk, the bots' dealings as a job, then the first turn. */
    private void startRound() {
        pact.phase(TALKS);
        phase = P_DEAL;
        ti = -1;
        cur = opp = -1;
        work(J_DEAL);
    }

    private void work(int j) {
        job = j;
        busy = true;
    }

    int holders() {
        int n = 0;
        for (int s = 0; s < P; s++) if (left[s] > 0) n++;
        return n;
    }

    /** The turns of its own seat {@code s} still has: this round's if it has not come yet, and one in each round after. */
    int turnsLeft(int s) {
        return ROUNDS - 1 - round + ((s - first + P) % P > ti ? 1 : 0);
    }

    /** Whether seat {@code s} may challenge seat {@code o} now. */
    boolean can(int s, int o) {
        return o >= 0 && o < P && o != s && left[o] > 0 && o != refused;
    }

    /** A seat's line on the strip: wins and cards. The widest it may be is the frame's, so a seat rich in both drops the last word. */
    private void refresh() {
        for (int s = 0; s < P; s++) {
            String line = phase == P_END && left[s] > 0 ? "남김0승" : wins[s] + "승" + left[s] + "장";
            if (Font.getDefaultFont().stringWidth(line) > Table.widest()) line = wins[s] + "승" + left[s];
            table.say(s, line);
            tally[s] = phase == P_END ? result(s) : wins[s];
        }
    }

    /** What a seat ends with: its wins, or none at all with a card still in hand. */
    int result(int s) {
        return left[s] > 0 ? 0 : wins[s];
    }

    // ---- the turns ----
    private void nextTurn() {
        while (true) {
            if (holders() < 2) {
                end();
                return;
            }
            if (++ti >= P) {
                if (++round >= ROUNDS) {
                    end();
                    return;
                }
                startRound();
                return;
            }
            int s = (first + ti) % P;
            if (left[s] == 0) continue;
            cur = s;
            opp = refused = honour = ncand = -1;
            refusedNow = 0;
            cardCur = cardOpp = 0;
            msg = null;
            phase = P_PICK;
            if (bot[s] < 0) {
                cs = defaultPick(s);
                table.lit(cs);
                clock(PICK_T);
                mine();
            } else {
                table.lit(s);
                wait = BOT_T;
            }
            return;
        }
    }

    /** Whom the person challenges when the clock runs out, and where its cursor starts: who it promised, who it has a 져 주기 with, else whoever holds most. */
    int defaultPick(int s) {
        int best = -1;
        for (int p = 0; p < pact.np && refused < 0; p++)
            if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == K_PLAY && pact.to[p] == s && can(s, pact.from[p])) return pact.from[p];
        int with = partner(s);
        if (with >= 0) return with;
        for (int i = 1; i < P; i++) {
            int o = (s + i) % P;
            if (can(s, o) && (best < 0 || left[o] > left[best])) best = o;
        }
        return best;
    }

    /** The seat {@code s} has a standing 져 주기 with and may challenge now, -1 if none. */
    private int partner(int s) {
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != K_TURNS || pact.from[p] != s && pact.to[p] != s) continue;
            int o = pact.from[p] == s ? pact.to[p] : pact.from[p];
            if (can(s, o)) return o;
        }
        return -1;
    }

    /** The standing 져 주기 between the two, -1 if none. */
    int turnsWith(int a, int b) {
        for (int p = 0; p < pact.np; p++)
            if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == K_TURNS && (pact.from[p] == a && pact.to[p] == b || pact.from[p] == b && pact.to[p] == a)) return p;
        return -1;
    }

    /** How many 1s seat {@code s} still has to play by its standing 져 주기 promises. */
    int owes(int s) {
        int n = 0;
        for (int p = 0; p < pact.np; p++)
            if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == K_TURNS && (pact.to[p] == s || pact.from[p] == s && stage[p] == 0)) n++;
        return n;
    }

    /** The person has something to do: the score board and the rumours come down, so that it sees what. */
    private void mine() {
        table.scores = table.all = false;
    }

    private void closeTalk() {
        if (pact.ui == Pact.U_SEAT || pact.ui == Pact.U_OFFER) pact.ui = Pact.U_NONE;
    }

    /** The seat whose turn it is challenges {@code o}. Its first pick of the turn is held against what it promised. */
    void pick(int o) {
        if (phase != P_PICK || !can(cur, o)) return;
        time = full = 0;
        closeTalk();
        msg = null;
        boolean must = refused >= 0; // a challenge was turned down this turn: this one has to be taken
        if (!must) {
            int due = -1;
            for (int p = 0; p < pact.np; p++) { // 「나를 골라 줘요」: the pick answers one such promise, or goes back on the earliest
                if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != K_PLAY || pact.to[p] != cur) continue;
                if (pact.from[p] == o) {
                    honour = p;
                    break;
                }
                if (due < 0) due = p;
            }
            if (honour < 0 && due >= 0) pact.settle(due, true, false);
            must = true; // nobody else to turn to: it has to be taken as well
            for (int j = 0; j < P; j++) if (j != o && can(cur, j)) must = false;
        }
        opp = o;
        sound(Sound.MOVE);
        if (must) {
            if (honour >= 0) pact.settle(honour, true, true);
            honour = -1;
            accepted();
            return;
        }
        phase = P_ANSWER;
        if (bot[o] < 0) {
            clock(ANSWER_T);
            mine();
        } else {
            work(J_ANSWER);
        }
    }

    /** The challenged seat takes the duel, or turns it down: once a turn. */
    void answer(boolean yes) {
        if (phase != P_ANSWER) return;
        time = full = 0;
        // A turn ends whatever else goes wrong: the rule is one refusal a turn (pick() lets nobody refuse after it), and
        // should that rule ever fail, a turn in which every seat has refused takes the next challenge unasked. Without
        // this a table of bots that all refuse by reckoning, not by a draw, would hand the challenge round for ever.
        if (!yes && refusedNow >= MOST_REFUSALS) yes = true;
        if (honour >= 0) pact.settle(honour, yes, true); // the asker of 「나를 골라 줘요」 was picked: turning that down is going back on it
        honour = -1;
        if (yes) {
            accepted();
            return;
        }
        refusals++;
        mostRefused = Math.max(mostRefused, ++refusedNow);
        refused = opp;
        msg = who(opp) + " 거절했어요";
        opp = -1;
        phase = P_PICK;
        if (bot[cur] < 0) {
            cs = defaultPick(cur);
            table.lit(cs);
            clock(PICK_T);
            mine();
        } else {
            ncand = -1;
            work(J_PICK);
        }
    }

    private void accepted() {
        phase = P_CARD;
        cardCur = cardOpp = 0;
        work(J_CARD); // the bots put their cards down first: before the person's
    }

    /** The person's card. */
    void play(int v) {
        if (phase != P_CARD || busy || v < 1 || v > 3 || hand[0][v] == 0 || cur != 0 && opp != 0) return;
        if (cur == 0) cardCur = v;
        else cardOpp = v;
        seal();
    }

    private void seal() {
        boolean mine = bot[cur] < 0 || bot[opp] < 0;
        time = full = 0;
        phase = P_SEALED;
        wait = mine ? SEAL_ME_T : SEAL_T;
        table.seal(cur, true);
        table.seal(opp, true);
        sound(Sound.MOVE);
    }

    /** The two cards are turned: the higher number wins, both are gone, and a 져 주기 between the two is held against what was played. */
    private void reveal() {
        int a = cardCur, b = cardOpp;
        hand[cur][a]--;
        hand[opp][b]--;
        left[cur]--;
        left[opp]--;
        seen[cur][a]++;
        seen[opp][b]++;
        won = a > b ? cur : b > a ? opp : -1;
        if (won >= 0) wins[won]++;
        duels++;
        int p = turnsWith(cur, opp);
        if (p >= 0) {
            int thrower = stage[p] == 0 ? pact.from[p] : pact.to[p];
            boolean threw = (thrower == cur ? a : b) == 1;
            if (stage[p] == 0 && threw) stage[p] = 1;
            else if (stage[p] == 0) pact.settle(p, false, true);
            else pact.settle(p, true, threw);
        }
        lapse();
        table.seal(cur, false);
        table.seal(opp, false);
        refresh();
        boolean mine = bot[cur] < 0 || bot[opp] < 0;
        phase = P_SHOW;
        wait = mine ? SHOW_ME_T : SHOW_T;
        if (mine) sound(won == 0 ? Sound.GOOD : won < 0 ? Sound.MOVE : Sound.BAD);
    }

    /** A promise one of whose seats has no card left is over: a 져 주기 whose second seat ran out before its turn to lose was gone back on. */
    private void lapse() {
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || left[pact.from[p]] > 0 && left[pact.to[p]] > 0) continue;
            if (Pact.kind(pact.offer[p]) == K_TURNS && stage[p] == 1 && left[pact.to[p]] == 0) pact.settle(p, true, false);
            else pact.state[p] = Pact.OFF;
        }
    }

    private void end() {
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            if (Pact.kind(pact.offer[p]) == K_TURNS && stage[p] == 1) pact.settle(p, true, false); // it never lost its turn
            else pact.state[p] = Pact.OFF;
        }
        closeTalk();
        time = full = 0;
        phase = P_END;
        cur = opp = -1;
        table.lit(-1);
        refresh();
        over = true;
    }

    // ---- the bots ----
    /** What a seat reckons seat {@code o} still holds of number {@code v}: three less what it was seen to play. A card given or taken is not seen. */
    int est(int o, int v) {
        return Math.max(0, EACH - seen[o][v]);
    }

    /**
     * How good card {@code v} is against seat {@code o}, by what o was seen to play: three for every card of o's it
     * beats, less what the card is worth kept (v - 1 for every card o has), over o's cards. 0 = as good as keeping it.
     */
    int worth(int o, int v) {
        int e1 = est(o, 1), e2 = est(o, 2), e3 = est(o, 3), e = e1 + e2 + e3;
        if (e == 0) {
            e1 = e2 = e3 = 1;
            e = 3;
        }
        return (3 * (v == 1 ? 0 : v == 2 ? e1 : e1 + e2) - e * (v - 1)) * 12 / e;
    }

    /** The best any card seat {@code s} holds does against seat {@code o}. */
    int bestWorth(int s, int o) {
        int best = -99;
        for (int v = 1; v <= 3; v++) if (hand[s][v] > 0) best = Math.max(best, worth(o, v));
        return best;
    }

    private int lowest(int s) {
        return hand[s][1] > 0 ? 1 : hand[s][2] > 0 ? 2 : 3;
    }

    private int highest(int s) {
        return hand[s][3] > 0 ? 3 : hand[s][2] > 0 ? 2 : 1;
    }

    /**
     * The card bot {@code s} puts down against seat {@code o}. It reads its own hand and promises and what o was seen
     * to play: nothing of o's hand, and not o's card of this duel.
     */
    int card(int s, int o) {
        int r = rnd.nextInt(1000), lvl = bot[s] < 0 ? level() : bot[s];
        int[] h = hand[s];
        int p = turnsWith(s, o);
        if (p >= 0) {
            if ((stage[p] == 0 ? pact.from[p] : pact.to[p]) == s) return pact.keeps(p, s) ? lowest(s) : highest(s); // its turn to lose: the 1, or going back on it, its best
            if (pact.trust[s][o] >= 0) return h[2] > 0 ? 2 : h[3] > 0 ? 3 : 1; // the other's turn to lose: the least that beats a 1
        }
        int ones = Math.max(0, h[1] - owes(s)); // the 1s it has promised stay in its hand
        if (ones + h[2] + h[3] == 0) ones = h[1];
        if (lvl == EASY) {
            int k = r % (ones + h[2] + h[3]);
            return k < ones ? 1 : k < ones + h[2] ? 2 : 3;
        }
        int best = -99, ties = 0;
        for (int v = 1; v <= 3; v++) {
            if ((v == 1 ? ones : h[v]) == 0) continue;
            int w = worth(o, v);
            if (w > best) {
                best = w;
                ties = 0;
            }
            if (w == best) ties++;
        }
        int k = r % ties;
        for (int v = 1; v <= 3; v++) if ((v == 1 ? ones : h[v]) > 0 && worth(o, v) == best && k-- == 0) return v;
        return lowest(s);
    }

    /** What picking seat {@code o} is worth to bot {@code s}: its best card against it, then the seat that holds more. */
    int value(int s, int o) {
        return bestWorth(s, o) * 16 + Math.min(left[o], 15);
    }

    /**
     * Bot {@code s} makes up its mind whom to challenge: the seat, or -1 when it has to try its picks out first
     * (어려움 late in the round: tryOut()). A promise comes first: the seat it said it would pick (or, going back on
     * that, anyone else), then the seat it has a 져 주기 with.
     */
    private int prepare(int s) {
        int r = rnd.nextInt(1000);
        ncand = 0;
        for (int o = 0; o < P; o++) if (can(s, o)) cand[ncand++] = o;
        if (ncand == 0) { // nobody but the seat that turned it down: that seat after all
            cand[ncand++] = refused;
            refused = -1;
        }
        for (int p = 0; p < pact.np && refused < 0; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != K_PLAY || pact.to[p] != s || !can(s, pact.from[p])) continue;
            if (pact.keeps(p, s)) return pact.from[p];
            for (int i = 0; i < ncand && ncand > 1; i++) { // going back on it: anyone but that seat
                if (cand[i] != pact.from[p]) continue;
                cand[i] = cand[--ncand];
                break;
            }
            break;
        }
        int with = partner(s);
        for (int i = 0; i < ncand; i++) if (cand[i] == with) return with;
        if (bot[s] == EASY || ncand == 1) return cand[r % ncand];
        if (bot[s] == HARD && holders() <= ENDGAME) {
            ci = ri = 0;
            for (int i = 0; i < ncand; i++) stuck[i] = 0;
            return -1;
        }
        int best = -1, ties = 0;
        for (int i = 0; i < ncand; i++) {
            if (best < 0 || value(s, cand[i]) > value(s, cand[best])) {
                best = i;
                ties = 0;
            }
            if (value(s, cand[i]) == value(s, cand[best])) ties++;
        }
        int k = r % ties, top = value(s, cand[best]);
        for (int i = 0; i < ncand; i++) if (value(s, cand[i]) == top && k-- == 0) return cand[i];
        return cand[best];
    }

    /**
     * One try of 어려움's: it challenges cand[ci], and the rest of the round is played out with every seat picking at
     * random among those that hold cards (the counts only: no hand is read). Returns its pick once every seat was
     * tried ROLLS times: the one that left it holding a card least often, then the one worth most.
     */
    private int tryOut(int s) {
        int n = 0;
        for (int j = 0; j < P; j++) {
            sim[j] = left[j];
            if (sim[j] > 0) n++;
        }
        if (--sim[s] == 0) n--;
        if (--sim[cand[ci]] == 0) n--;
        for (int r = round, t = ti; n > 1;) {
            if (++t >= P) {
                t = 0;
                if (++r >= ROUNDS) break;
            }
            int a = (first + t) % P;
            if (sim[a] == 0) continue;
            int k = rnd.nextInt(n - 1), b = 0;
            for (; b < P; b++) if (b != a && sim[b] > 0 && k-- == 0) break;
            if (--sim[a] == 0) n--;
            if (--sim[b] == 0) n--;
        }
        if (sim[s] > 0) stuck[ci]++;
        if (++ri < ROLLS) return -1;
        ri = 0;
        if (++ci < ncand) return -1;
        int best = 0;
        for (int i = 1; i < ncand; i++)
            if (stuck[i] < stuck[best] || stuck[i] == stuck[best] && value(s, cand[i]) > value(s, cand[best])) best = i;
        return cand[best];
    }

    /** Whether bot {@code o} takes the challenge of seat {@code s}. It may turn one down a turn: never when it has no turn to spare. */
    boolean takes(int o, int s) {
        int r = rnd.nextInt(100);
        if (honour >= 0) return pact.keeps(honour, o); // it asked to be picked
        if (turnsWith(o, s) >= 0 || left[o] >= turnsLeft(o)) return true;
        if (bot[o] == EASY) return r >= EASY_REFUSES;
        if (bot[o] == HARD && holders() <= ENDGAME) return true;
        return bestWorth(o, s) >= 0; // nothing but good cards to waste on it: not now
    }

    /** The bots' work: their dealings as a round begins, a pick, an answer, their cards. One small step a call. */
    boolean think() {
        if (job == J_DEAL) {
            if (pact.think()) {
                job = J_NONE;
                lapse();
                refresh();
                nextTurn();
            }
        } else if (job == J_PICK) {
            int o = ncand < 0 ? prepare(cur) : tryOut(cur);
            if (o >= 0) {
                ncand = -1;
                job = J_NONE;
                pick(o);
            }
        } else if (job == J_ANSWER) {
            job = J_NONE;
            answer(takes(opp, cur));
        } else if (job == J_CARD) {
            job = J_NONE;
            if (bot[cur] >= 0) cardCur = card(cur, opp);
            if (bot[opp] >= 0) cardOpp = card(opp, cur);
            if (bot[cur] < 0 || bot[opp] < 0) {
                clock(CARD_T);
                mine();
            } else {
                seal();
            }
        }
        return job == J_NONE;
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to] || left[from] == 0 || left[to] == 0) return 0;
        boolean me = pact.person(from);
        // the person speaks on its own turn, before it picks; the bots deal as a round begins, and leave the last promises the frame can hold to the person
        if (me ? phase != P_PICK || cur != 0 || busy : phase != P_DEAL || pact.np > Pact.MAX - 12) return 0;
        boolean turns = hand[from][1] > (me ? 0 : owes(from)), play = true; // a bot offers a 1 it has not promised yet
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            int k = Pact.kind(pact.offer[p]), f = pact.from[p], t = pact.to[p];
            if (k == K_TURNS && (f == from && t == to || f == to && t == from)) turns = false;
            if (k == K_PLAY && f == from && t == to) play = false;
        }
        int n = 0;
        if (me) {
            if (play) out[n++] = Pact.offer(K_PLAY, 0, 0);
            if (turns) out[n++] = Pact.offer(K_TURNS, 0, 0);
            for (int v = 1; v <= 3; v++) if (hand[from][v] > 0) out[n++] = Pact.offer(K_GIVE, v, 0);
            return n;
        }
        boolean flip = (from + round) % 2 == 1; // which a bot thinks of first, by its seat and the round
        if (turns && !flip) out[n++] = Pact.offer(K_TURNS, 0, 0);
        if (play) out[n++] = Pact.offer(K_PLAY, 0, 0);
        if (turns && flip) out[n++] = Pact.offer(K_TURNS, 0, 0);
        if (risky(from)) out[n++] = Pact.offer(K_GIVE, lowest(from), 0);
        return n;
    }

    /** Whether seat {@code s} looks like the one who will be left with a card: few seats hold any and it holds as many as anyone, or it has more cards than turns. */
    private boolean risky(int s) {
        int most = 0;
        for (int j = 0; j < P; j++) if (j != s) most = Math.max(most, left[j]);
        return holders() <= 3 && left[s] >= most || left[s] > turnsLeft(s) + 1;
    }

    /**
     * In halves of a win or so, by the seat's own hand and what is public. 나를 골라 줘요: one more card played for the
     * asker; for the asked, whether its cards do well against the asker. 져 주기: a sure win with a 2 for each; going
     * back on it is a second win with a 3 over the other's 2, less what the other's trust is still worth: a whole
     * win while the seat holds six cards or more (there are deals to come), half of one down to three, nothing
     * after. So a 계산형 seat pays back early in a round and stops paying back late. A card given: its number less
     * one to whoever takes it, unless it could not be played any more.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        int k = Pact.kind(offer);
        int[] h = hand[seat];
        int trust = left[seat] >= 6 ? 2 : left[seat] >= 3 ? 1 : 0;
        if (k == K_PLAY) {
            int fav = bestWorth(seat, other);
            if (asker) return keep ? 1 + (fav > 0 ? 1 : 0) : 0;
            return keep ? (fav > 0 ? 1 : fav < 0 ? -1 : 0) : -trust;
        }
        if (k == K_TURNS) {
            int win = h[2] + h[3] > 0 ? 2 : 0, back = h[3] > 0 ? 2 : 0;
            int ones = turnsWith(seat, other) >= 0 ? h[1] : h[1] - owes(seat); // standing: a 1 to play now. Offered: a 1 not promised elsewhere
            if (keep) return win - (ones > 0 ? 0 : 9); // no 1 to lose with: not a promise it can keep
            return (asker ? back : win + back) - trust;
        }
        int v = Pact.a(offer);
        if (asker) return risky(seat) ? 3 : -v;
        int others = 0;
        for (int j = 0; j < P; j++) if (j != seat && left[j] - (j == other ? 1 : 0) > 0) others++;
        boolean tight = holders() <= 3 || left[seat] + 1 > turnsLeft(seat);
        return v - 1 - (others == 0 ? 9 : tight ? 3 : 0);
    }

    public void apply(int p) {
        int k = Pact.kind(pact.offer[p]), f = pact.from[p], t = pact.to[p], v = Pact.a(pact.offer[p]);
        if (k != K_GIVE) {
            stage[p] = 0;
            if (phase == P_PICK && cur == 0 && bot[0] < 0 && (t == 0 || f == 0 && k == K_TURNS) && can(0, f + t)) { // made on the person's turn: its cursor goes to that seat
                cs = f + t;
                table.lit(cs);
            }
        } else {
            if (hand[f][v] == 0) { // answered late, and the card is gone meanwhile
                pact.state[p] = Pact.OFF;
                return;
            }
            hand[f][v]--;
            hand[t][v]++;
            left[f]--;
            left[t]++;
            pact.settle(p, true, true);
            table.rumour(who(f) + " " + seat(t) + "에게 카드를 줬어요");
            lapse();
            refresh();
        }
    }

    public String say(int offer, int told) {
        int k = Pact.kind(offer);
        if (k == K_PLAY) return "다음 차례에 나를 골라 줘요";
        if (k == K_TURNS) return "한 번씩 져 줘요 (이번엔 내가 1)";
        return Pact.a(offer) + " 카드 한 장 줄게요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0; // nothing is asked in this game
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- keys and ticks ----
    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (pact.ui == Pact.U_IN) { // an offer to the person: over everything, and answered first
            pact.key(code, act);
            return;
        }
        if (table.scores || table.all) {
            table.key(code);
            return;
        }
        if (pact.key(code, act)) return;
        if (phase == P_ANSWER && opp == 0) { // a challenge to the person: 5 takes it, # turns it down
            if (act == FIRE) answer(true);
            else if (code == '#') answer(false);
            else table.key(code);
            return;
        }
        if (table.key(code)) return;
        if (phase == P_PICK && cur == 0) {
            if (!can(0, cs)) cs = defaultPick(0);
            if (act == LEFT || act == RIGHT) {
                for (int i = 1; i < P; i++) {
                    int o = (cs + (act == LEFT ? P - i : i)) % P;
                    if (!can(0, o)) continue;
                    cs = o;
                    break;
                }
                table.lit(cs);
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                pick(cs);
            }
        } else if (phase == P_CARD && code >= '1' && code <= '3') {
            play(code - '0');
        }
    }

    void tick() {
        pact.tick();
        if (pact.ui == Pact.U_IN) return; // an offer to the person is up: the table waits for the answer
        if (phase == P_PICK) {
            if (left[cur] == 0 || holders() < 2) { // the person gave its last card away on its turn
                closeTalk();
                time = full = 0;
                nextTurn();
            } else if (bot[cur] < 0) {
                if (!can(cur, cs)) cs = defaultPick(cur);
                if (cs < 0) { // nobody but the seat that turned it down: that seat after all
                    refused = -1;
                    cs = defaultPick(cur);
                }
                if (timeUp()) pick(cs);
            } else if (--wait <= 0) {
                ncand = -1;
                work(J_PICK);
            }
        } else if (phase == P_ANSWER) {
            if (timeUp()) answer(true); // out of time: the challenge is taken
        } else if (phase == P_CARD) {
            if (timeUp()) play(defaultCard());
        } else if (phase == P_SEALED) {
            if (--wait <= 0) reveal();
        } else if (phase == P_SHOW && --wait <= 0) {
            nextTurn();
        }
    }

    /** The person's card when the clock runs out: the 1 it owes, else the number it holds most of (the lower of two). */
    int defaultCard() {
        int o = cur == 0 ? opp : cur, p = turnsWith(0, o), best = 0;
        if (p >= 0 && (stage[p] == 0 ? pact.from[p] : pact.to[p]) == 0 && hand[0][1] > 0) return 1;
        for (int v = 1; v <= 3; v++) if (hand[0][v] > (best == 0 ? 0 : hand[0][best])) best = v;
        return best;
    }

    String round() {
        return Math.min(round + 1, ROUNDS) + "/" + ROUNDS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (result(s) > result(seat)) p++;
        return p;
    }

    String note(int seat) {
        return (left[seat] > 0 ? "남김 0승" : wins[seat] + "승") + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return result(0);
    }

    String scoreText(int v) {
        return v + "승";
    }

    // ---- painting ----
    /** What the person is reminded of about seat {@code x}: a promise standing between the two, null if none. */
    private String promise(int x) {
        if (x < 0) return null;
        int p = turnsWith(0, x);
        if (p >= 0) return (stage[p] == 0 ? pact.from[p] : pact.to[p]) == 0 ? "약속: 이번엔 내가 1 을 내요" : "약속: 이번엔 " + who(x) + " 1 을 내요";
        for (p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != K_PLAY) continue;
            if (pact.to[p] == 0 && pact.from[p] == x) return "약속: " + pact.with(x) + " 겨루기로 했어요";
            if (pact.from[p] == 0 && pact.to[p] == x) return "약속: " + who(x) + " 나를 고르기로 했어요";
        }
        return null;
    }

    private void slot(Graphics g, int x, int y, int v, boolean down, boolean open) {
        if (open) Pieces.face(g, x, y, 26, 36, "" + v, null);
        else if (down) Pieces.back(g, x, y, 26, 36, PACT);
        else Pieces.hole(g, x, y, 26, 36, null);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, myPick = me && phase == P_PICK && cur == 0, mine = me && (cur == 0 || opp == 0);
        table.paint(g, top);
        int y = Table.boardTop(top), my = Table.mineTop(bottom), py = y + 17;
        // what is going on, in a line
        String head;
        int color = Ui.TEXT;
        if (phase == P_DEAL) head = "모두 이야기를 나누고 있어요";
        else if (phase == P_END) head = "판이 끝났어요";
        else if (phase == P_PICK) head = myPick ? "내 차례예요. 겨룰 친구를 골라요" : who(cur) + " 상대를 골라요";
        else if (phase == P_ANSWER) head = who(cur) + " 겨루자고 해요";
        else if (phase == P_CARD) head = mine ? "낼 카드를 골라요" : "카드를 고르고 있어요";
        else if (phase == P_SEALED) head = "카드를 엎어 냈어요";
        else {
            head = won < 0 ? "비겼어요" : who(won) + " 이겼어요";
            if (mine && won >= 0) color = won == 0 ? GOOD : BAD;
        }
        g.setColor(color);
        Arcade.bold(g, head, w / 2, y + 2, TC);
        // the duel: who challenges, who is challenged, the two cards
        Ui.panel(g, 6, py, w - 12, 58);
        int a = cur, b = myPick ? cs : opp;
        if (a < 0) {
            g.setColor(Ui.SUB);
            g.drawString(phase == P_END ? "카드를 남긴 자리는 0승이에요" : "새 바퀴가 시작돼요", w / 2, py + 23, TC);
        } else {
            face(g, a, 30, py + 22, 10);
            g.drawString(seat(a), 30, py + 38, TC);
            if (b >= 0) {
                face(g, b, w - 30, py + 22, 10);
                g.drawString(seat(b), w - 30, py + 38, TC);
            }
            boolean open = phase == P_SHOW, down = phase == P_SEALED;
            slot(g, w / 2 - 34, py + 11, cardCur, down || phase == P_CARD && cardCur > 0, open);
            slot(g, w / 2 + 8, py + 11, cardOpp, down || phase == P_CARD && cardOpp > 0, open);
            g.setColor(Ui.SUB);
            g.drawString("대", w / 2, py + 23, TC);
            if (open && won >= 0) {
                g.setColor(GOOD);
                g.fillRect(won == cur ? w / 2 - 34 : w / 2 + 8, py + 50, 26, 3);
            }
        }
        // what the other seat was seen to play, the promise with it, the latest rumour
        int x = !me || phase == P_DEAL || phase == P_END ? -1 : myPick ? cs : mine ? (cur == 0 ? opp : cur) : -1, ly = y + 79;
        if (x >= 0) {
            g.setColor(Ui.SUB);
            g.drawString(who(x) + " 낸 카드", 10, ly + 1, TL);
            for (int v = 1; v <= 3; v++) {
                int tx = 104 + (v - 1) * 44;
                Pieces.tile(g, tx, ly, 14, 14, false, "" + v);
                g.setColor(Ui.TEXT);
                g.drawString(seen[x][v] + "장", tx + 18, ly + 1, TL);
            }
        }
        String line = msg != null && phase == P_PICK ? msg : promise(x);
        if (line != null) {
            g.setColor(Ui.ACCENT);
            g.drawString(line, w / 2, y + 97, TC);
        }
        if (table.rumours() > 0) {
            g.setColor(Ui.SUB);
            g.drawString(table.rumour(table.rumours() - 1), w / 2, y + 113, TC);
        }
        // what is the person's: its three heaps, its wins, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 14, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 카드", 30, my + 8, TL);
        for (int v = 1; v <= 3; v++) {
            int tx = 80 + (v - 1) * 42;
            if (hand[0][v] > 0) Pieces.face(g, tx, my + 5, 16, 20, "" + v, null);
            else Pieces.hole(g, tx, my + 5, 16, 20, null);
            g.setColor(hand[0][v] > 0 ? Ui.TEXT : Ui.SUB);
            g.drawString(hand[0][v] + "장", tx + 20, my + 9, TL);
        }
        g.setColor(Ui.TEXT);
        Arcade.bold(g, wins[0] + "승", w - 12, my + 8, TR);
        String s;
        color = Ui.SUB;
        if (myPick) {
            s = "4 6 친구  5 겨루기  * 말 걸기 " + pact.talks + "번";
            color = Ui.ACCENT;
        } else if (me && phase == P_ANSWER && opp == 0) {
            s = "5 받기  # 거절";
            color = Ui.ACCENT;
        } else if (mine && phase == P_CARD) {
            s = "1 2 3 낼 카드를 눌러요";
            color = Ui.ACCENT;
        } else if (phase == P_END) {
            s = left[0] > 0 ? "카드를 남겨서 0승이에요" : "카드를 모두 냈어요";
            color = left[0] > 0 ? BAD : GOOD;
        } else {
            s = "# 점수판  0 소문";
        }
        g.setColor(color);
        g.drawString(s, w / 2, my + 37, TC);
        // an offer to the person goes over the score board; the talk stays under the seats it is with
        if (pact.ui == Pact.U_IN || !table.paintOver(g, this, top, bottom, tally, "승")) pact.paint(g, Table.boardTop(top), bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "1 2 3 카드를 석 장씩", "모두 아홉 장을 받아요", "둘이 한 장씩 엎어 내서", "큰 수를 낸 쪽이 1승이에요", "같은 수면 비겨요", "낸 카드는 사라져요"},
            {"남기면 0승", "열두 바퀴가 끝났을 때", "카드가 한 장이라도 남으면", "이긴 수가 모두 사라져요", "카드는 모두 여든한 장이라", "누군가는 꼭 한 장이 남아요"},
            {"차례와 거절", "차례가 오면 상대를 골라요", "고른 친구는 한 번 거절할 수", "있어요. 그러면 다른 친구를", "고르고 그 친구는 꼭 받아요", "친구가 나를 고르면", "5 로 받고 # 으로 거절해요"},
            {"말 걸기", "내 차례마다 한 번 말을 걸어요", "나를 골라 달라고 하면", "그 친구 차례에 나와 겨뤄요", "한 번씩 져 주기는 이번에", "내가 1 을 내고 다음에는", "그 친구가 1 을 내요"},
            {"카드 주기와 믿음", "카드를 한 장 줄 수도 있어요", "받은 친구는 나를 더 믿어요", "약속을 깨면 믿음이 떨어지고", "소문이 날 수도 있어요", "친구마다 성향이 달라요", "성향은 판이 끝나면 보여요"},
            {"키와 시간", "4 6 친구 고르기, 5 정하기", "1 2 3 낼 카드", "* 말 걸기, # 점수판, 0 소문", "고르는 시간은 10초예요", "시간이 다 되면 카드가 가장", "많은 친구와 겨뤄요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        Ui.panel(g, cx - 104, y, 100, 40);
        Pieces.face(g, cx - 92, y + 4, 22, 30, "2", null);
        Pieces.face(g, cx - 38, y + 4, 22, 30, "3", null);
        g.setColor(GOOD);
        g.fillRect(cx - 38, y + 36, 22, 3);
        g.setColor(Ui.SUB);
        g.drawString("대", cx - 54, y + 13, TC);
        Ui.panel(g, cx + 4, y, 100, 40);
        Pieces.face(g, cx + 12, y + 4, 22, 30, "1", null);
        g.setColor(BAD);
        g.drawString("남기면 0승", cx + 68, y + 13, TC);
        return 44;
    }
}
