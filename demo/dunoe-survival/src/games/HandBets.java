/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 가위바위보 내기 (G57): the person against one rival, and nine more who each put a hand of 가위바위보 face down
 * before the game, one for each of nine rounds. There are eleven rounds: the hands of the other two lie open
 * from the start. The two begin with one chip. In a round the one who leads takes 「겨루기」 or 「걸기」 and the
 * other does the other. The one who plays puts a hand face down against the round's hand, and wins the round's
 * prize if it beats it: 1 chip in rounds 1 ~ 3, 2 in 4 ~ 6, 3 in 7 ~ 9, 4 in 10 ~ 11. The one who bets puts chips
 * on what the one who plays will do: win, lose or draw. Right on a win or a loss it gets as much again (twice
 * the bet, the bet included); right on a draw twice as much again (three times); if the hands draw and the bet
 * was elsewhere it gets the bet back; otherwise the bet is lost. The lead changes every round. Most chips after
 * eleven rounds wins; level, two more rounds with open hands are played, and level after those it is a draw.
 *
 * Promises (Pact.java) are how a hidden hand gets known: six times in a game the person may ask one of the nine
 * 「무슨 손 냈어요」, and it tells the truth, lies or will not say, by its temperament. The rival asks too; who
 * asked whom is seen by both (a line of news, and a dot under that one), never what was answered. What the
 * person was told stands under the one who told it until its round shows whether it was true.
 *
 * Settled here, where the plan (세부기획 문서의 G57 절) leaves it open:
 *   - The hand goes down first, then the bet: the one who bets sees only that a hand is down.
 *   - A bet is at least one chip and at most all one has. One with no chips bets nothing that round, and
 *     must win chips back by playing.
 *   - Playing and losing or drawing costs nothing (the plan's own choice), so the two extra rounds pay 4 like
 *     the last band.
 *   - The outcome to bet on is picked with 2 8 (the plan lists no key for it), the chips with 4 6.
 *   - Out of time: the choice under the cursor is taken; a bet is one chip.
 *
 * The bots know what they were told, how far they trust who told it, the chips, the open hands and who asked
 * whom: never a hidden hand (role(), thrown() and stake() are handed nothing else; ../../test/HandBetsCheck
 * holds that). 쉬움 does everything at random and asks now and then. 보통 asks most rounds, plays the hand that
 * beats what it believes, and when the one who plays is seen to know the hand bets half its chips on a win.
 * So whoever is seen to ask is followed: when the bet that follows it is as much as the round's prize or more,
 * 보통 loses on purpose one time in three, and the one who only followed loses that bet. (Without that an
 * asker's knowledge paid the one who never asked as well as itself: of 100 games between two 보통, one of them
 * asking, the asker won 50 and 52.) 어려움 keeps its questions for the last rounds, where the prizes are;
 * leading, it weighs the prize against what a bet would bring; and when both know the hand and the bet at
 * stake outweighs the prize, it loses on purpose every other time, and bets on that loss about as often as
 * makes the other side indifferent.
 */

import javax.microedition.lcdui.Graphics;

final class HandBets extends Game implements Pact.Host {
    static final int ROUNDS = 11, EXTRA = 2, KEEPERS = 9, CHIPS = 1, TALKS = 6;
    /** Seats of the frame: the person, the rival, then the nine who keep a hand. Only the first two are ranked. */
    static final int SEATS = 2 + KEEPERS;
    static final int PLAY = 0, BET = 1, WIN = 0, LOSE = 1, DRAW = 2;
    static final String[] HAND = {"가위", "바위", "보"}, ROLE = {"겨루기", "걸기"}, OUT = {"이김", "짐", "비김"}, SHORT = {"의리", "계산", "눈치", "변덕"};
    static final int P_DEAL = 0, P_ROLE = 1, P_HAND = 2, P_BET = 3, P_SHOW = 4, P_REST = 5, P_END = 6;
    static final int ROLE_T = 150, HAND_T = 150, BET_T = 150, SHOW_T = 24, REST_T = 30;
    private static final int J_ASK = 0, J_ROLE = 1, J_HAND = 2, J_BET = 3;

    final Pact pact = new Pact(this, this, SEATS);
    /** By round: the hand to beat, who keeps it (-1 = it lies open), whether the round has been played. */
    final int[] hand = new int[ROUNDS + EXTRA], keeper = new int[ROUNDS + EXTRA];
    final boolean[] shown = new boolean[ROUNDS + EXTRA];
    /** By keeper: its round, and what each of the two was told (-1 = nothing) in which promise. */
    final int[] roundOf = new int[KEEPERS];
    final int[][] heard = new int[2][KEEPERS], heardIn = new int[2][KEEPERS];
    /** By player: chips, times left to ask, what the last round did to the chips. */
    final int[] chips = new int[2], asks = new int[2], gain = new int[2];
    /** For the checks: a bot player that never asks. */
    final boolean[] mute = new boolean[2];
    /** The round: who plays (-1 = not settled yet), the hand put down, the outcome bet on and the chips (0 = none to bet), how the hands fell. */
    int phase, round, rounds, lead, player, thrown, on, bet, result, wait, job, jobAt;
    /** The person's cursors: 겨루기 or 걸기, the hand, the outcome, the chips. */
    int cr, ch, co, cb;
    /** What everyone saw happen, the latest last: who asked whom. */
    final String[] news = new String[2];
    int nnews;

    int id() {
        return 57;
    }

    int tags() {
        return tags(MIND, 0, BUNDLE2);
    }

    String name() {
        return "가위바위보 내기";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[MIND - 1]);
        Pieces.hand(g, 0, cx - 3, cy - 2, 7);
        Pieces.chip(g, cx + 7, cy + 7, 4, Ui.ACCENT);
    }

    void begin() {
        pact.begin();
        int a = rnd.nextInt(ROUNDS), b = (a + 1 + rnd.nextInt(ROUNDS - 1)) % ROUNDS; // the two rounds whose hands lie open
        for (int r = 0, k = 0; r < ROUNDS + EXTRA; r++) {
            hand[r] = r < ROUNDS ? rnd.nextInt(3) : 0;
            keeper[r] = r >= ROUNDS || r == a || r == b ? -1 : k++;
            shown[r] = false;
            if (keeper[r] >= 0) roundOf[keeper[r]] = r;
        }
        for (int k = 0; k < KEEPERS; k++) heard[0][k] = heard[1][k] = heardIn[0][k] = heardIn[1][k] = -1;
        for (int d = 0; d < 2; d++) {
            chips[d] = CHIPS;
            asks[d] = TALKS;
            gain[d] = 0;
            mute[d] = false;
        }
        lead = rnd.nextInt(1000) & 1;
        round = nnews = result = 0;
        news[0] = news[1] = null;
        rounds = ROUNDS;
        cr = ch = co = 0;
        cb = 1;
        startRound();
    }

    private void startRound() {
        player = thrown = on = -1;
        bet = gain[0] = gain[1] = 0;
        pact.phase(asks[0]);
        phase = P_DEAL;
        job = J_ASK;
        jobAt = 0;
        busy = true;
    }

    /** The prize of round {@code r} (from 0): 1 1 1 2 2 2 3 3 3 4 4, and 4 in a round more. */
    static int prize(int r) {
        return r < 3 ? 1 : r < 6 ? 2 : r < 9 ? 3 : 4;
    }

    /** How {@code mine} fares against {@code theirs}: 바위 beats 가위, 보 beats 바위, 가위 beats 보. */
    static int result(int mine, int theirs) {
        int d = (mine - theirs + 3) % 3;
        return d == 0 ? DRAW : d == 1 ? WIN : LOSE;
    }

    /**
     * What a bet of {@code n} chips on {@code on} brings when the hands fell {@code result}: right on a win or a loss
     * as much again, right on a draw twice as much again, nothing either way if they drew and the bet was elsewhere,
     * else the bet is lost.
     */
    static int pay(int n, int on, int result) {
        if (result == DRAW) return on == DRAW ? 2 * n : 0;
        return on == result ? n : -n;
    }

    // ---- the two who play, when a bot plays them ----
    /** What player {@code d} takes this round's hand to be: an open hand is that hand, a hidden one what its keeper told if {@code d} does not distrust it, else -1. */
    int known(int d) {
        int k = keeper[round];
        if (k < 0) return hand[round];
        return heard[d][k] >= 0 && pact.trust[d][2 + k] >= 0 ? heard[d][k] : -1;
    }

    /** What both can see: whether player {@code d} has reason to know this round's hand: it lies open, or {@code d} asked its keeper. */
    boolean aware(int d) {
        return keeper[round] < 0 || asked(d, keeper[round]);
    }

    /** What both can see: whether player {@code d} has asked keeper {@code k}. */
    boolean asked(int d, int k) {
        for (int p = 0; p < pact.np; p++) if (pact.from[p] == d && pact.to[p] == 2 + k) return true;
        return false;
    }

    /** Whether a bot with {@code left} questions asks this round's keeper: 어려움 keeps them for the last hidden rounds. */
    private boolean wants(int lvl, int left, int r) {
        if (lvl == EASY) return r < 30;
        if (lvl == NORMAL) return r < 75;
        int hidden = 0;
        for (int i = round; i < ROUNDS; i++) if (keeper[i] >= 0) hidden++;
        return hidden <= left;
    }

    /**
     * A bot leads: PLAY or BET. It is handed what it takes the hand to be (-1 = no idea), whether the other is seen to
     * know it, the chips of both and the prize. Playing costs nothing, so it bets only when the other is likely to win
     * and the bet brings more than the prize would.
     */
    static int role(int lvl, int known, boolean otherAware, int own, int other, int prize, int r) {
        if (lvl == EASY) return r % 2;
        if (!otherAware) return PLAY;
        if (lvl == NORMAL) return own / 2 >= prize ? BET : PLAY;
        return (known >= 0 ? (own + other) / 2 > 2 * prize : 3 * own > 8 * prize) ? BET : PLAY;
    }

    /**
     * A bot plays: the hand it puts down. {@code seen}: it is seen to know the hand, so the one who bets will put half
     * its chips ({@code otherChips}) on a win. 어려움 then loses on purpose every other time when the chips that bet
     * moves between the two (twice the bet) outweigh the prize; 보통 one time in three, and only when the bet alone
     * is as much as the prize, which is also where it would itself rather bet than play (role()).
     */
    static int thrown(int lvl, int known, boolean seen, int otherChips, int prize, int r) {
        if (lvl == EASY || known < 0) return r % 3;
        boolean lose = seen && (lvl == HARD ? 2 * Math.max(1, otherChips / 2) > prize && r / 3 % 2 == 0 : otherChips / 2 >= prize && r / 3 % 3 == 0);
        return (known + (lose ? 2 : 1)) % 3;
    }

    /** A bot bets: chips * 4 + the outcome. It is handed whether the one who plays is seen to know the hand, its own chips and the prize. */
    static int stake(int lvl, boolean playerAware, int own, int prize, int r) {
        if (lvl == EASY) return (1 + r / 3 % Math.max(1, (own + 1) / 2)) * 4 + r % 3;
        if (!playerAware) return 4 + r % 3;
        int n = Math.max(1, own / 2);
        if (lvl == HARD && 2 * n > prize && r % 100 >= 50 + 25 * prize / n) return n * 4 + LOSE;
        return n * 4 + WIN;
    }

    boolean think() {
        if (job == J_ASK) { // each bot player may ask this round's keeper
            int d = jobAt, k = keeper[round], r = rnd.nextInt(100);
            if (bot[d] >= 0 && !mute[d] && k >= 0 && asks[d] > 0 && heard[d][k] < 0 && wants(bot[d], asks[d], r)) {
                asks[d]--;
                pact.ask(d, 2 + k, Pact.offer(Pact.TELL, 0, 0));
            }
            if (++jobAt < 2) return false;
            phase = P_ROLE;
            if (bot[lead] >= 0) {
                job = J_ROLE;
                return false;
            }
            cr = PLAY;
            clock(ROLE_T);
            return true;
        }
        int r = rnd.nextInt(960), p = prize(round);
        if (job == J_ROLE) {
            pick(role(bot[lead], known(lead), aware(1 - lead), chips[lead], chips[1 - lead], p, r));
        } else if (job == J_HAND) {
            put(thrown(bot[player], known(player), aware(player), chips[1 - player], p, r));
        } else {
            int s = stake(bot[1 - player], aware(player), chips[1 - player], p, r);
            stake(s % 4, s / 4);
        }
        return !busy;
    }

    // ---- a round ----
    /** The lead takes 겨루기 (PLAY) or 걸기 (BET); the other does the other. */
    void pick(int role) {
        if (phase != P_ROLE) return;
        player = role == PLAY ? lead : 1 - lead;
        phase = P_HAND;
        time = full = 0;
        sound(Sound.MOVE);
        if (bot[player] >= 0) {
            job = J_HAND;
            busy = true;
        } else {
            busy = false;
            clock(HAND_T);
        }
    }

    /** The one who plays puts hand {@code h} face down. The other then bets, if it has a chip. */
    void put(int h) {
        if (phase != P_HAND) return;
        int b = 1 - player;
        thrown = h;
        phase = P_BET;
        time = full = 0;
        sound(Sound.MOVE);
        if (chips[b] == 0) {
            show();
        } else if (bot[b] >= 0) {
            job = J_BET;
            busy = true;
        } else {
            busy = false;
            co = WIN;
            cb = 1;
            clock(BET_T);
        }
    }

    /** The other bets {@code n} chips (one at least, all it has at most) on {@code outcome}, and the hands are shown. */
    void stake(int outcome, int n) {
        if (phase != P_BET) return;
        on = outcome;
        bet = Math.max(1, Math.min(n, chips[1 - player]));
        sound(Sound.MOVE);
        show();
    }

    private void show() {
        busy = false;
        time = full = 0;
        phase = P_SHOW;
        wait = SHOW_T;
    }

    private void settle() {
        int b = 1 - player, k = keeper[round];
        shown[round] = true;
        result = result(thrown, hand[round]);
        gain[player] = result == WIN ? prize(round) : 0;
        gain[b] = bet > 0 ? pay(bet, on, result) : 0;
        for (int d = 0; d < 2; d++) {
            chips[d] += gain[d];
            if (k >= 0 && heardIn[d][k] >= 0) pact.check(heardIn[d][k], hand[round]);
        }
        if (bot[0] < 0) asks[0] = pact.talks;
        phase = P_REST;
        wait = REST_T;
        sound(gain[0] > 0 ? Sound.GOOD : gain[0] < 0 ? Sound.BAD : Sound.TOGGLE);
        if (gain[0] < 0) buzz(100);
    }

    private void next() {
        if (round + 1 == rounds) {
            if (rounds > ROUNDS || chips[0] != chips[1]) {
                phase = P_END;
                over = true;
                return;
            }
            rounds = ROUNDS + EXTRA; // level: two rounds more, their hands open
            for (int r = ROUNDS; r < rounds; r++) hand[r] = rnd.nextInt(3);
        }
        round++;
        lead = 1 - lead;
        startRound();
    }

    private boolean mine() {
        return phase == P_ROLE && lead == 0 || phase == P_HAND && player == 0 || phase == P_BET && player == 1;
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || !mine()) return;
        if (pact.key(code, act)) return;
        boolean go = act == FIRE || code == '#';
        if (phase == P_ROLE) {
            if (act == UP || act == DOWN) cr = 1 - cr;
            else if (go) pick(cr);
        } else if (phase == P_HAND) {
            if (code >= '1' && code <= '3') ch = code - '1';
            else if (act == LEFT || act == RIGHT) ch = (ch + (act == LEFT ? 2 : 1)) % 3;
            else if (go) put(ch);
        } else if (act == UP || act == DOWN) {
            co = (co + (act == UP ? 2 : 1)) % 3;
        } else if (act == LEFT || act == RIGHT) {
            int by = chips[0] > 16 ? chips[0] / 8 : 1;
            cb = Math.max(1, Math.min(chips[0], cb + (act == LEFT ? -by : by)));
        } else if (go) {
            stake(co, cb);
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_ROLE) {
            if (timeUp()) pick(cr);
        } else if (phase == P_HAND) {
            if (timeUp()) put(ch);
        } else if (phase == P_BET) {
            if (timeUp()) stake(co, 1); // out of time: one chip
        } else if (phase == P_SHOW) {
            if (--wait == 0) settle();
        } else if (phase == P_REST && --wait == 0) {
            next();
        }
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (from != 0 || to < 2 || phase == P_END) return 0;
        int k = to - 2;
        if (shown[roundOf[k]] || heard[0][k] >= 0) return 0;
        out[0] = Pact.offer(Pact.TELL, 0, 0);
        return 1;
    }

    /** A keeper has no stake but whom it likes: telling the truth gains it nothing, and a lie gains it as much as it trusts the other player more than the one who asks. */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (keep || other > 1 || seat < 2) return 0;
        return pact.trust[seat][1 - other] - pact.trust[seat][other];
    }

    public void apply(int p) {
        int d = pact.from[p], k = pact.to[p] - 2;
        if (Pact.kind(pact.offer[p]) != Pact.TELL || d > 1 || k < 0) return;
        heard[d][k] = pact.told[p];
        heardIn[d][k] = p;
    }

    public String say(int offer, int told) {
        return told < 0 ? "무슨 손 냈어요" : HAND[told] + "예요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        int h = hand[roundOf[seat - 2]];
        return truth ? h : (h + 1 + r % 2) % 3;
    }

    public void rumour(String text) {
        if (nnews == news.length) {
            System.arraycopy(news, 1, news, 0, news.length - 1);
            nnews--;
        }
        news[nnews++] = text;
    }

    // ---- result ----
    String round() {
        return round + 1 + "/" + rounds;
    }

    int place(int seat) {
        return chips[1 - seat] > chips[seat] ? 2 : 1;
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

    /** What the round did for seat {@code d}, as a line. */
    String tale(int d) {
        if (d == player) return who(d) + (result == WIN ? " 이겨서 칩 " + gain[d] + "개를 받았어요" : result == LOSE ? " 졌어요" : " 비겼어요");
        String name = d == 0 ? "나는" : seat(d) + ((seat(d).charAt(seat(d).length() - 1) - 0xAC00) % 28 != 0 ? "은" : "는");
        if (bet == 0) return name + " 걸 칩이 없었어요";
        return name + (gain[d] > 0 ? " 맞혀서 칩 " + gain[d] + "개를 얻었어요" : gain[d] < 0 ? " 틀려서 칩 " + -gain[d] + "개를 잃었어요" : " 건 칩을 돌려받았어요");
    }

    // ---- painting ----
    /** A hand as a card centred on (cx, cy): face up it shows {@code h}, face down ({@code h} < 0) its back. */
    private static void slot(Graphics g, int cx, int cy, int r, int h) {
        Ui.pill(g, cx - r - 2, cy - r - 2, 2 * r + 5, 2 * r + 5, h >= 0 ? Ui.PAPER : Ui.PAPER_DIM);
        g.setColor(h >= 0 ? Ui.INK : Ui.FACE_SUB);
        if (h >= 0) Pieces.hand(g, h, cx, cy, r);
        else g.fillRect(cx - 2, cy - 2, 5, 5);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && mine(), done = phase == P_REST || phase == P_END;
        int cw = 234 / rounds, x0 = (w - cw * rounds) / 2;
        // the rounds: the prize, who keeps the hand, the hand (open, or played), and under it what the person was told and whether the rival asked
        for (int r = 0; r < rounds; r++) {
            int cx = x0 + r * cw + cw / 2, y = top + 2, k = keeper[r];
            boolean now = r == round && phase != P_END;
            if (now) Ui.pill(g, cx - cw / 2, y, cw, 58, Ui.RAISED);
            g.setColor(now ? Ui.TEXT : Ui.SUB);
            g.drawString("" + prize(r), cx, y + 1, TC);
            if (k >= 0) face(g, 2 + k, cx, y + 22, 6);
            slot(g, cx, y + 38, 6, k < 0 || shown[r] || now && phase == P_SHOW ? hand[r] : -1);
            if (k < 0) continue;
            if (me && heard[0][k] >= 0) {
                g.setColor(!shown[r] ? Ui.TEXT : heard[0][k] == hand[r] ? GOOD : BAD);
                Pieces.hand(g, heard[0][k], cx, y + 51, 3);
            }
            if (asked(1, k)) {
                g.setColor(Ui.FUR[0]);
                g.fillRect(cx - 2, y + 56, 5, 2);
            }
        }
        // the two who play
        for (int d = 0; d < 2; d++) {
            int x = 6 + d * 116, y = top + 62, pw = 112;
            Ui.panel(g, x, y, pw, 48);
            face(g, d, x + 14, y + 13, 8);
            g.setColor(Ui.TEXT);
            if (d == 0) Arcade.bold(g, seat(d), x + 28, y + 7, TL);
            else g.drawString(seat(d), x + 28, y + 7, TL);
            g.setColor(d == lead ? Ui.ACCENT : Ui.SUB);
            g.drawString(d == lead ? "먼저" : "나중", x + pw - 8, y + 7, TR);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "칩 " + chips[d], x + 8, y + 29, TL);
            if (player >= 0) {
                g.setColor(Ui.SUB);
                g.drawString(ROLE[d == player ? PLAY : BET], x + pw - 8, y + 29, TR);
            }
        }
        // this round: the hand to beat, the hand put down against it, the bet
        int ay = top + 114, k = keeper[round];
        Ui.panel(g, 6, ay, 228, 60);
        if (mine && phase == P_ROLE) {
            Ui.button(g, 16, ay + 10, 100, lineH, ROLE[PLAY], cr == PLAY);
            Ui.button(g, 124, ay + 10, 100, lineH, ROLE[BET], cr == BET);
            g.setColor(Ui.SUB);
            g.drawString(cr == PLAY ? "이기면 칩 " + prize(round) + "개를 받아요" : "맞수가 이길지 질지에 칩을 걸어요", w / 2, ay + 41, TC);
        } else {
            g.setColor(Ui.SUB);
            g.drawString(k < 0 ? "열린 손" : seat(2 + k), 36, ay + 4, TC);
            slot(g, 36, ay + 38, 11, k < 0 || shown[round] || phase == P_SHOW ? hand[round] : -1);
            if (mine && phase == P_HAND) {
                for (int i = 0; i < 3; i++) {
                    int cx = 100 + i * 44;
                    g.setColor(Ui.SUB);
                    g.drawString("" + (i + 1), cx, ay + 4, TC);
                    Ui.pill(g, cx - 14, ay + 24, 29, 29, i == ch ? Ui.ACCENT : Ui.RAISED);
                    g.setColor(i == ch ? Ui.INK : Ui.SUB);
                    Pieces.hand(g, i, cx, ay + 38, 10);
                }
            } else if (player >= 0) {
                int b = 1 - player;
                g.setColor(Ui.SUB);
                g.drawString("대", 70, ay + 32, TC);
                g.drawString(seat(player), 104, ay + 4, TC);
                if (thrown < 0) Pieces.hole(g, 91, ay + 25, 27, 27, null);
                else slot(g, 104, ay + 38, 11, done || phase == P_SHOW && wait <= SHOW_T / 2 || me && player == 0 ? thrown : -1);
                if (mine && phase == P_BET) {
                    for (int i = 0; i < 3; i++) {
                        int y = ay + 9 + i * 16;
                        if (i == co) Ui.pill(g, 138, y - 2, 52, 16, Ui.ACCENT);
                        g.setColor(i == co ? Ui.INK : Ui.SUB);
                        g.drawString(OUT[i], 164, y, TC);
                    }
                    g.setColor(Ui.ACCENT);
                    Arcade.bold(g, cb + "개", 211, ay + 25, TC);
                } else if (phase >= P_SHOW) {
                    g.setColor(Ui.SUB);
                    g.drawString(seat(b), 182, ay + 4, TC);
                    if (bet == 0) {
                        g.drawString("칩 없음", 182, ay + 30, TC);
                    } else {
                        g.setColor(Ui.TEXT);
                        Arcade.bold(g, OUT[on] + "에", 182, ay + 22, TC);
                        g.setColor(Ui.TEXT);
                        g.drawString(bet + "개", 182, ay + 38, TC);
                    }
                }
            }
        }
        if (done) { // what the round did, the line about the person in its colour
            for (int i = 0; i < 2; i++) {
                int d = i == 0 ? player : 1 - player;
                g.setColor(d != 0 || !me ? Ui.SUB : gain[0] > 0 ? GOOD : gain[0] < 0 ? BAD : Ui.TEXT);
                g.drawString(tale(d), w / 2, top + 178 + i * 14, TC);
            }
        } else { // who asked whom
            for (int i = 0; i < nnews; i++) {
                g.setColor(i == nnews - 1 ? Ui.TEXT : Ui.SUB);
                g.drawString(news[i], w / 2, top + 178 + i * 14, TC);
            }
        }
        if (phase == P_END) { // what the nine are like
            for (int i = 0; i < KEEPERS; i++) {
                int x = 12 + i % 3 * 76, y = top + 208 + i / 3 * 14;
                face(g, 2 + i, x + 7, y + 6, 5);
                g.setColor(Ui.SUB);
                g.drawString(SHORT[pact.temper[2 + i]], x + 18, y, TL);
            }
        } else if (me) {
            g.setColor(Ui.SUB);
            g.drawString("말 걸기 " + pact.talks + "번", w / 2, top + 208, TC);
        }
        String s;
        int color = Ui.ACCENT;
        if (mine && phase == P_ROLE) {
            s = "2 8 고르기  5 정하기  * 말 걸기";
        } else if (mine && phase == P_HAND) {
            s = "1 2 3 손  5 내기  * 말 걸기";
        } else if (mine) {
            s = "2 8 어디에  4 6 칩  5 걸기  * 말 걸기";
        } else if (phase == P_SHOW) {
            s = "손을 열어요";
            color = Ui.SUB;
        } else if (done) {
            s = gain[0] > 0 ? "칩 " + gain[0] + "개를 얻었어요" : gain[0] < 0 ? "칩 " + -gain[0] + "개를 잃었어요" : "칩은 그대로예요";
            color = gain[0] > 0 ? GOOD : gain[0] < 0 ? BAD : Ui.SUB;
        } else {
            s = "맞수가 고르고 있어요";
            color = Ui.SUB;
        }
        status(g, s, w, bottom, color);
        pact.paint(g, top, bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "맞수와 칩 한 개씩으로 시작해요", "열한 판 뒤에 칩이 많으면 이겨요", "판마다 친구 하나가 손을 숨겨 뒀어요", "두 판은 손이 처음부터 보여요", "먼저인 쪽이 겨루기와 걸기 가운데", "하나를 고르면 상대는 남은 것을 해요"},
            {"겨루기", "숨겨 둔 손에 맞서 손을 엎어 내요", "이기면 칩을 받아요", "첫 세 판은 1개, 다음 세 판은 2개", "그다음 세 판은 3개", "마지막 두 판은 4개예요", "지거나 비기면 칩은 그대로예요"},
            {"걸기", "겨루는 쪽이 이길지 질지 비길지에", "칩을 한 개부터 걸어요", "이김과 짐은 맞히면 건 만큼 더 받고", "비김은 맞히면 두 배를 더 받아요", "비겼는데 다른 데 걸었으면 돌려받고", "그 밖에는 건 칩을 잃어요"},
            {"말 걸기", "친구에게 무슨 손을 냈는지", "모두 여섯 번 물어볼 수 있어요", "참말을 하거나 거짓말을 하거나", "대답을 안 해요", "들은 손은 그 친구 아래에 보이고", "판이 열리면 참말이었는지 알아요"},
            {"맞수와 끝", "맞수도 친구들에게 물어요", "맞수가 물어본 친구는 점이 찍혀요", "칩이 없으면 걸지 못해요", "열한 판 뒤에 칩이 같으면", "손이 보이는 두 판을 더 하고", "그래도 같으면 비겨요"},
            {"키와 시간", "2 8 겨루기와 걸기, 1 2 3 손", "2 8 이김 짐 비김, 4 6 칩 수", "5 정하기, * 말 걸기", "고를 때마다 15초예요", "시간이 다 되면 고른 대로 하고", "걸기는 한 개만 걸어요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        g.setColor(tint());
        for (int i = 0; i < 3; i++) Pieces.hand(g, i, cx - 44 + i * 44, y + 13, 10);
        return 28;
    }
}
