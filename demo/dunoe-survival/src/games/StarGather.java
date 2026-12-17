/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 별 모으기 (G42), the person and six bots, on the shared table of many (Table.java). A bag holds 25 stars of
 * each of four colours and 5 white ones. Seven stars and one dud lie open. Everyone has number cards 1 ~ 5 and
 * gets them back each round. A round: everyone plays a card face down and they open together. Seats that played
 * the same number are out of the round. The rest take, the smallest number first, as many things as their
 * number says, stars or the dud; whoever finds fewer left than its number takes all there is, the dud too. The
 * gaps are then filled from the bag, so every round starts with seven stars and a dud.
 *
 * Stars make shapes, each shape once: 3 red = 2 points, 4 yellow = 3, 5 blue = 5, 6 green = 7. A shape is made
 * the moment its stars are there, and they stay in it. A white star is used as any colour, said when it is
 * taken. Three stars of one colour may be traded for one of another from the bag (the three go back in).
 * The round ends the game when someone has made three shapes or the bag cannot fill the gaps; a third dud ends
 * it on the spot and puts that seat last, whatever its points. Otherwise most points wins; level, fewer duds.
 *
 * What is hidden is only the card a seat has played until they open. The bots play before the person does and
 * read what everyone sees: the open stars, every seat's stars, shapes and duds, the cards of the rounds so far.
 * 쉬움 plays any card and takes any stars. 보통 plays as many as it can use of the one colour it can use most
 * of, steps one aside from a number two or more played last round, four times in ten one beside that and twice
 * in ten any card, and takes what is worth most to it (worth()). 어려움 guesses the others' cards a few times
 * over (each seat a card as often as it has played it so far) and reckons what each of its own cards brings:
 * nothing when it clashes, else the stars the smaller numbers leave it, less what a dud costs it. It plays a
 * card as often as what it brings (always the best one would put every such bot on the same card). With two
 * duds 보통 and 어려움 never play above 3: the smaller lone cards take three stars at the most, so a 3 always
 * finds its stars and never the dud. Both trade three spare stars of a made shape for one they need.
 *
 * Settled here, not in the plan: there is always one dud open and it is not counted from the bag (fifteen is the
 * most a game can use); the traded three go back into the bag; a made shape is made at once and its stars are
 * locked; the dud may not be picked while a star is left (nobody gains by it); ROUNDS caps the game so that a
 * game left to its clocks stays short (12 s to play a card, 10 s to take, and out of time the card is 1 and the
 * taking is done as 보통 would). Three shapes let the round be played out; the third dud does not.
 */

import javax.microedition.lcdui.Graphics;

final class StarGather extends Game {
    static final int P = 7, RED = 0, YELLOW = 1, BLUE = 2, GREEN = 3, WHITE = 4, DUD = 5, NONE = -1;
    static final int[] NEED = {3, 4, 5, 6}, POINTS = {2, 3, 5, 7};
    static final int EACH = 25, WHITES = 5, STARS = 7, CELLS = 8, DUD_CELL = 7, CARDS = 5, DUDS_OUT = 3, SHAPES_END = 3, TRADE = 3, ROUNDS = 20;
    static final String[] COLOUR = {"빨강", "노랑", "파랑", "초록", "흰"}, LETTER = {"빨", "노", "파", "초", "흰", "꽝"};
    static final String[] MANY = {"둘", "셋", "넷", "다섯", "여섯", "일곱"};
    static final int[] HUE = {Ui.HUE[0], Ui.HUE[3], Ui.HUE[1], Ui.HUE[2], Ui.HUE[13]};
    static final int P_DEAL = 0, P_PLAY = 1, P_OPEN = 2, P_CLASH = 3, P_TAKE = 4, P_REST = 5, P_END = 6;
    static final int PLAY_T = 120, CLASH_T = 15, TAKE_T = 100, STEP_T = 4, REST_T = 20;
    /** Why the game ended. */
    static final int BY_DUDS = 1, BY_SHAPES = 2, BY_BAG = 3, BY_ROUNDS = 4;
    /** 어려움: how many times it guesses the others' cards, and what a dud costs a seat that has none, one, two. */
    static final int GUESSES = 8;
    /** The biggest card that can never bring the dud: the lone smaller cards take 1 + 2 at the most, and four stars are left. */
    static final int SAFE = 3;
    static final int[] DUD_COST = {12, 30, 400};

    final Table table = new Table(P);
    /** The bag by colour; what lies open (a colour, DUD, or NONE for a gap): seven stars' places and the dud's. */
    final int[] bag = new int[5], show = new int[CELLS];
    /** Per seat: loose stars by colour, the shapes made, duds, points, how many shapes. */
    final int[][] have = new int[P][4];
    final boolean[][] done = new boolean[P][4];
    final int[] duds = new int[P], pts = new int[P], shapes = new int[P];
    /** Per seat: the card played this round (0 = none yet), the one played last round, whether it clashed. */
    final int[] play = new int[P], before = new int[P];
    final boolean[] clash = new boolean[P];
    /** The seats that take this round, the smallest card first; whose turn it is; how many it still has to take. */
    final int[] order = new int[P];
    int norder, at, left;
    int phase, round, wait, outSeat, ended;
    /** The round is the last (someone made three shapes). The person's taking is done for it (it ran out of time). */
    boolean lastRound, auto;
    /** The person: the cursor on the open things; a white star is waiting for its colour (cw); the trade is up (cg for ct). */
    int cur, cw, cg, ct;
    boolean asking, trading;
    String msg;
    private int jobSeat, jobStep;
    private final int[][] guess = new int[GUESSES][P];
    private final int[] sum = new int[CARDS + 1], rank = new int[STARS];
    /** Per seat: how often it has played each card in the rounds so far (everyone saw them open). */
    final int[][] seen = new int[P][CARDS + 1];

    int id() {
        return 42;
    }

    int tags() {
        return tags(SENSE, 0, BUNDLE2);
    }

    String name() {
        return "별 모으기";
    }

    int seats() {
        return P;
    }

    /** A star of colour c, or the dud, within 8 px of (cx, cy). */
    static void piece(Graphics g, int cx, int cy, int c) {
        if (c != DUD) {
            Ui.star(g, cx, cy, HUE[c]);
            return;
        }
        g.setColor(Ui.BAD);
        g.fillArc(cx - 6, cy - 7, 13, 13, 0, 360);
        g.setColor(Ui.INK);
        g.fillRect(cx - 4, cy - 2, 9, 3);
    }

    void icon(Graphics g, int cx, int cy) {
        Ui.star(g, cx - 3, cy - 2, HUE[YELLOW]);
        Ui.star(g, cx + 4, cy + 4, HUE[BLUE]);
    }

    void begin() {
        table.clear();
        for (int c = 0; c < 4; c++) bag[c] = EACH;
        bag[WHITE] = WHITES;
        for (int s = 0; s < P; s++) {
            duds[s] = pts[s] = shapes[s] = play[s] = before[s] = 0;
            clash[s] = false;
            for (int n = 0; n <= CARDS; n++) seen[s][n] = 0;
            for (int c = 0; c < 4; c++) {
                have[s][c] = 0;
                done[s][c] = false;
            }
        }
        for (int i = 0; i < STARS; i++) show[i] = draw();
        show[DUD_CELL] = DUD;
        round = ended = 0;
        outSeat = -1;
        lastRound = false;
        lines();
        startRound();
    }

    /** One star out of the bag, any of those in it as likely as another; NONE when it is empty. */
    private int draw() {
        int all = inBag();
        if (all == 0) return NONE;
        int r = rnd.nextInt(all);
        for (int c = 0;; c++) {
            if ((r -= bag[c]) >= 0) continue;
            bag[c]--;
            return c;
        }
    }

    int inBag() {
        return bag[0] + bag[1] + bag[2] + bag[3] + bag[4];
    }

    private void lines() {
        for (int s = 0; s < P; s++) table.say(s, pts[s] + "점꽝" + duds[s]);
    }

    private void startRound() {
        for (int s = 0; s < P; s++) {
            play[s] = 0;
            clash[s] = false;
            table.seal(s, false);
        }
        auto = asking = trading = false;
        norder = at = left = cur = cw = cg = ct = 0;
        msg = null;
        table.lit(-1);
        phase = P_DEAL;
        jobSeat = jobStep = 0;
        busy = true;
    }

    /** The bots' job at the start of a round: each trades if it will and plays its card, before the person does. */
    boolean think() {
        while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
        if (jobSeat < P) {
            if (card(jobSeat)) {
                table.seal(jobSeat, true);
                jobSeat++;
                jobStep = 0;
            }
            return false;
        }
        phase = P_PLAY;
        if (bot[0] < 0) clock(PLAY_T);
        else reveal();
        return true;
    }

    // ---- the bots ----
    /** What a star of colour c is worth to seat s as things stand: more for a shape that pays more a star, and more the nearer it is. A star of a made shape is a third of a trade. */
    int worth(int s, int c) {
        if (c == WHITE) return worth(s, whiteFor(s)) + 2;
        return done[s][c] ? 1 : 4 + POINTS[c] * 12 / NEED[c] + 4 * have[s][c];
    }

    /** The colour a white star is best used as by seat s: the shape not yet made that lacks the fewest stars, the dearer one when level. */
    int whiteFor(int s) {
        int best = GREEN;
        for (int c = 0; c < 4; c++) if (!done[s][c] && (done[s][best] || NEED[c] - have[s][c] <= NEED[best] - have[s][best])) best = c;
        return best;
    }

    /** How many of the open stars seat s can use for the one shape it can use most for (white ones count for it). */
    int uses(int s) {
        int most = 0, white = 0;
        for (int i = 0; i < STARS; i++) if (show[i] == WHITE) white++;
        for (int c = 0; c < 4; c++) {
            if (done[s][c]) continue;
            int n = white;
            for (int i = 0; i < STARS; i++) if (show[i] == c) n++;
            most = Math.max(most, Math.min(n, NEED[c] - have[s][c]));
        }
        return most;
    }

    /** The card seat s would play by the plain rule (보통), before any chance: as many as it can use, never above SAFE with two duds, one aside from a crowded number. */
    int plain(int s, int r) {
        int n = Math.max(1, Math.min(CARDS, uses(s))), same = 0;
        if (duds[s] == DUDS_OUT - 1) n = Math.min(n, SAFE);
        for (int o = 0; o < P; o++) if (before[o] == n) same++;
        if (same >= 2) n += n == 1 ? 1 : n == CARDS || r % 2 == 0 ? -1 : 1;
        return n;
    }

    /** One slice of bot s making up its mind; true when its card is played. It reads nothing another seat has played this round. */
    private boolean card(int s) {
        int lvl = bot[s];
        if (jobStep == 0) {
            if (lvl != EASY) tradeUp(s);
            int r = rnd.nextInt(1000);
            if (lvl == EASY) {
                play[s] = 1 + r % CARDS;
                return true;
            }
            if (lvl == NORMAL) {
                int n = plain(s, r);
                if (r / 2 % 10 < 4) n = Math.max(1, Math.min(CARDS, n + (r / 20 % 2 == 0 ? -1 : 1)));
                else if (r / 2 % 10 < 6) n = 1 + r / 40 % CARDS;
                if (duds[s] == DUDS_OUT - 1) n = Math.min(n, SAFE);
                play[s] = n;
                return true;
            }
            for (int i = 0; i < STARS; i++) rank[i] = show[i] == NONE ? 0 : worth(s, show[i]);
            for (int i = 1; i < STARS; i++) for (int j = i; j > 0 && rank[j] > rank[j - 1]; j--) { // its own worths, the best first
                int t = rank[j];
                rank[j] = rank[j - 1];
                rank[j - 1] = t;
            }
            for (int n = 1; n <= CARDS; n++) sum[n] = 0;
            jobStep = 1;
            return false;
        }
        if (jobStep == 1) { // what the others may play, a few times over: each seat a card as often as it has played it so far (and once more)
            for (int k = 0; k < GUESSES; k++) {
                for (int o = 0; o < P; o++) {
                    int q = rnd.nextInt(round + CARDS), n = 1;
                    while ((q -= seen[o][n] + 1) >= 0) n++;
                    guess[k][o] = o == s ? 0 : n;
                }
            }
            jobStep = 2;
            return false;
        }
        for (int k = 0; k < GUESSES; k++) sum[jobStep - 1] += outcome(s, jobStep - 1, guess[k]);
        if (++jobStep <= CARDS + 1) return false;
        int best = 1, all = 0, r = rnd.nextInt(1000);
        for (int n = 2; n <= CARDS; n++) if (sum[n] > sum[best]) best = n;
        play[s] = best;
        // not always the best card: every such bot would then play the same one. Each card as often as what it brings; with two duds none that could bring the third.
        int top = duds[s] == DUDS_OUT - 1 ? SAFE : CARDS;
        for (int n = 1; n <= top; n++) all += Math.max(0, sum[n]);
        if (all > 0) {
            r = r % all;
            for (int n = 1; n <= top; n++) {
                if ((r -= Math.max(0, sum[n])) >= 0) continue;
                play[s] = n;
                break;
            }
        } else {
            play[s] = Math.min(best, top);
        }
        return true;
    }

    /**
     * What card n brings seat s if the others play {@code cards}: nothing on a clash; else the smaller lone numbers
     * take their stars first, s takes n of what is left (its best ones as likely gone as any) and the dud with them
     * when fewer than n are left.
     */
    private int outcome(int s, int n, int[] cards) {
        int taken = 0;
        for (int c = 1; c <= n; c++) {
            int lone = 0;
            for (int o = 0; o < P; o++) if (o != s && cards[o] == c) lone++;
            if (c == n) {
                if (lone > 0) return 0;
            } else if (lone == 1) {
                taken += c;
            }
        }
        int there = Math.max(0, STARS - taken), get = Math.min(n, there), v = there < n ? -DUD_COST[duds[s]] : 0;
        for (int i = 0; i < get; i++) v += rank[Math.min(STARS - 1, i * STARS / there)];
        return v;
    }

    /** A bot with three spare stars of a made shape trades them for one of the shape it is nearest to. */
    private void tradeUp(int s) {
        for (int c = 0; c < 4; c++) {
            int get = whiteFor(s);
            if (done[s][c] && have[s][c] >= TRADE && !done[s][get]) trade(s, c, get);
        }
    }

    /** The thing seat s takes next: for 쉬움 any star, else the one worth most to it. The dud only when no star is left. -1 = nothing is. */
    int pick(int s, int lvl) {
        int best = -1, stars = 0;
        for (int i = 0; i < STARS; i++) {
            if (show[i] == NONE) continue;
            stars++;
            if (best < 0 || worth(s, show[i]) > worth(s, show[best])) best = i;
        }
        if (stars == 0) return show[DUD_CELL] == DUD ? DUD_CELL : -1;
        if (lvl != EASY) return best;
        int k = rnd.nextInt(1000) % stars;
        for (int i = 0;; i++) if (show[i] != NONE && k-- == 0) return i;
    }

    // ---- shapes and trades ----
    /** Seat s's shape of colour c is made if its stars are there and it was not made before: a shape is made once. */
    boolean complete(int s, int c) {
        if (done[s][c] || have[s][c] < NEED[c]) return false;
        done[s][c] = true;
        have[s][c] -= NEED[c];
        pts[s] += POINTS[c];
        table.rumour(who(s) + " " + COLOUR[c] + " 모양을 완성했어요");
        if (++shapes[s] >= SHAPES_END) lastRound = true;
        if (s == 0) sound(Sound.GOOD);
        return true;
    }

    private void gain(int s, int c) {
        have[s][c]++;
        complete(s, c);
    }

    /** Seat s gives three loose stars of one colour back to the bag for one of another out of it. Refused, with nothing changed, without the three or with none of the other in the bag. */
    boolean trade(int s, int give, int get) {
        if (give < 0 || give > 3 || get < 0 || get > 3 || give == get || have[s][give] < TRADE || bag[get] == 0) return false;
        have[s][give] -= TRADE;
        bag[give] += TRADE;
        bag[get]--;
        table.rumour(who(s) + " " + COLOUR[give] + " 셋을 " + COLOUR[get] + " 하나로 바꿨어요");
        gain(s, get);
        return true;
    }

    // ---- a round ----
    /** Everyone has played: the cards open, one seat after another. */
    private void reveal() {
        for (int s = 0; s < P; s++) table.seal(s, true);
        trading = false;
        msg = null;
        time = full = 0;
        table.open();
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    /** The person plays card n. */
    void playCard(int n) {
        if (phase != P_PLAY || n < 1 || n > CARDS) return;
        play[0] = n;
        reveal();
    }

    /** The cards are open: the same numbers are out, the rest stand in the order they take. */
    private void clashes() {
        norder = 0;
        for (int n = 1; n <= CARDS; n++) {
            int who = -1, k = 0;
            for (int s = 0; s < P; s++) {
                if (play[s] != n) continue;
                who = s;
                k++;
            }
            if (k == 1) order[norder++] = who;
            if (k < 2) continue;
            for (int s = 0; s < P; s++) {
                if (play[s] != n) continue;
                clash[s] = true;
                table.say(s, n + " 겹침");
            }
            table.rumour("카드 " + n + " 은 " + MANY[k - 2] + "이 겹쳤어요");
        }
        for (int s = 0; s < P; s++) seen[s][before[s] = play[s]]++;
        table.shut();
        phase = P_CLASH;
        wait = CLASH_T;
        if (bot[0] < 0) sound(clash[0] ? Sound.BAD : Sound.MOVE);
    }

    int remaining() {
        int n = 0;
        for (int i = 0; i < CELLS; i++) if (show[i] != NONE) n++;
        return n;
    }

    private int stars() {
        return remaining() - (show[DUD_CELL] == DUD ? 1 : 0);
    }

    /** The next seat with something to take has its turn; with nobody left the round rests. */
    private void seatTurn() {
        for (; at < norder; at++) {
            left = Math.min(play[order[at]], remaining());
            if (left > 0) break;
        }
        asking = false;
        time = full = 0;
        if (at == norder) {
            lines();
            table.lit(-1);
            phase = P_REST;
            wait = REST_T;
            return;
        }
        int s = order[at];
        table.lit(s);
        if (bot[s] < 0 && !auto) {
            clock(TAKE_T);
            cur = 0;
            step(1, true);
        } else {
            wait = STEP_T;
        }
    }

    /** The cursor goes to the next thing open, {@code d} = +1 or -1; {@code here}: it may stay where it is. */
    private void step(int d, boolean here) {
        for (int i = here ? 0 : 1; i <= CELLS; i++) {
            int c = ((cur + d * i) % CELLS + CELLS) % CELLS;
            if (show[c] == NONE) continue;
            cur = c;
            return;
        }
    }

    /** Seat s takes what lies at {@code cell}. A white star the person takes by hand waits for its colour. */
    private void take(int s, int cell, boolean byHand) {
        int c = show[cell];
        show[cell] = NONE;
        if (c == WHITE && byHand) {
            asking = true;
            cw = whiteFor(s);
            return;
        }
        land(s, c == WHITE ? whiteFor(s) : c);
    }

    /** What seat s took is its own now: a star of colour c, or the dud. Then it takes on, or the next seat does. */
    private void land(int s, int c) {
        asking = false;
        if (c == DUD) {
            duds[s]++;
            table.rumour(who(s) + " 꽝을 가져갔어요");
            if (s == 0) sound(Sound.BAD);
            if (duds[s] == DUDS_OUT) {
                outSeat = s;
                finish(BY_DUDS);
                return;
            }
        } else {
            gain(s, c);
        }
        if (--left == 0 || remaining() == 0) {
            table.say(s, pts[s] + "점꽝" + duds[s]);
            at++;
            seatTurn();
        } else if (bot[s] < 0 && !auto) {
            step(1, true);
        } else {
            wait = STEP_T;
        }
    }

    /** The round is over: the game ends, or the gaps are filled and the next one begins. */
    private void next() {
        int gaps = 0;
        for (int i = 0; i < STARS; i++) if (show[i] == NONE) gaps++;
        if (lastRound) {
            finish(BY_SHAPES);
        } else if (inBag() < gaps) {
            finish(BY_BAG);
        } else if (round + 1 == ROUNDS) {
            finish(BY_ROUNDS);
        } else {
            round++;
            for (int i = 0; i < STARS; i++) if (show[i] == NONE) show[i] = draw();
            show[DUD_CELL] = DUD;
            startRound();
        }
    }

    private void finish(int why) {
        ended = why;
        asking = trading = false;
        time = full = 0;
        table.lit(-1);
        table.shut();
        lines();
        if (outSeat >= 0) table.say(outSeat, "꽝 셋");
        phase = P_END;
        over = true;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (trading) {
            tradeKey(code, act);
            return;
        }
        if (table.key(code)) return;
        if (phase == P_PLAY) {
            if (code >= '1' && code <= '0' + CARDS) {
                playCard(code - '0');
            } else if (code == '*') {
                cg = -1;
                for (int c = 3; c >= 0; c--) if (have[0][c] >= TRADE) cg = c;
                if (cg < 0) {
                    msg = "같은 색 별 셋이 있어야 바꿔요";
                } else {
                    ct = cg == whiteFor(0) ? (cg + 1) % 4 : whiteFor(0);
                    trading = true;
                }
            }
        } else if (phase == P_TAKE && order[at] == 0 && !auto) {
            if (act == LEFT || act == RIGHT || act == FIRE) msg = null;
            if (asking) {
                if (act == LEFT || act == RIGHT) cw = (cw + (act == LEFT ? 3 : 1)) % 4;
                else if (act == FIRE) land(0, cw);
            } else if (act == LEFT || act == RIGHT) {
                step(act == LEFT ? -1 : 1, false);
            } else if (act == FIRE && show[cur] != NONE) {
                if (show[cur] == DUD && stars() > 0) msg = "별이 남아 있으면 꽝은 못 골라요";
                else take(0, cur, true);
            }
        }
    }

    private void tradeKey(int code, int act) {
        if (code == '*') {
            trading = false;
        } else if (act == UP || act == DOWN) {
            cg = (cg + (act == UP ? 3 : 1)) % 4;
            if (ct == cg) ct = (ct + 1) % 4;
        } else if (act == LEFT || act == RIGHT) {
            do ct = (ct + (act == LEFT ? 3 : 1)) % 4; while (ct == cg);
        } else if (act == FIRE) {
            if (trade(0, cg, ct)) {
                trading = false;
                msg = COLOUR[ct] + " 별 하나로 바꿨어요";
            } else {
                msg = have[0][cg] < TRADE ? "그 색은 별이 셋보다 적어요" : "주머니에 그 색 별이 없어요";
            }
        }
    }

    void tick() {
        if (phase == P_PLAY) {
            if (!timeUp()) return;
            auto = true; // out of time: card 1, and the taking is done for the person too
            playCard(1);
        } else if (phase == P_OPEN) {
            boolean all = table.opening();
            for (int s = 0; s < table.opened(); s++) table.say(s, "카드 " + play[s]);
            if (all) clashes();
        } else if (phase == P_CLASH) {
            if (--wait > 0) return;
            phase = P_TAKE;
            at = 0;
            seatTurn();
        } else if (phase == P_TAKE) {
            int s = order[at];
            if (bot[s] < 0 && !auto) {
                if (!timeUp()) return;
                auto = true;
                if (asking) land(s, whiteFor(s));
                else wait = 1;
                return;
            }
            if (--wait > 0) return;
            take(s, pick(s, bot[s] < 0 ? NORMAL : bot[s]), false);
        } else if (phase == P_REST && --wait == 0) {
            next();
        }
    }

    String round() {
        return (round + 1) + "/" + ROUNDS;
    }

    int place(int seat) {
        if (seat == outSeat) return P;
        int p = 1;
        for (int s = 0; s < P; s++) if (s != outSeat && (pts[s] > pts[seat] || pts[s] == pts[seat] && duds[s] < duds[seat])) p++;
        return p;
    }

    String note(int seat) {
        return seat == outSeat ? "꽝 셋 꼴찌" : pts[seat] + "점, 꽝 " + duds[seat] + "개";
    }

    int score() {
        return pts[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    private void seatCard(Graphics g, int x, int y, int s, int floor) {
        Ui.pill(g, x, y, 31, 18, floor);
        face(g, s, x + 9, y + 9, 6);
        g.setColor(Ui.TEXT);
        g.drawString("" + play[s], x + 20, y + 3, TL);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && phase == P_TAKE && order[at] == 0 && !auto;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        Ui.panel(g, 4, y, w - 8, 40);
        for (int i = 0; i < CELLS; i++) {
            int x = 8 + i * 28, c = show[i];
            Ui.pill(g, x, y + 2, 26, 36, c == NONE ? Ui.LIP : Ui.RAISED);
            if (mine && !asking && i == cur) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 1, y + 1, 28, 38, 2);
            }
            if (c == NONE) continue;
            piece(g, x + 13, y + 13, c);
            g.setColor(Ui.TEXT);
            g.drawString(LETTER[c], x + 13, y + 23, TC);
        }
        // the cards: as they open, then in the order of taking with the clashes marked
        int ry = y + 44;
        if (mine && asking) {
            g.setColor(Ui.SUB);
            g.drawString("흰 별을 쓸 색", 8, ry + 3, TL);
            for (int c = 0; c < 4; c++) {
                int x = 90 + c * 36;
                Ui.pill(g, x, ry, 32, 18, c == cw ? Ui.ACCENT_BG : Ui.RAISED);
                if (c == cw) {
                    g.setColor(Ui.ACCENT);
                    frame(g, x - 1, ry - 1, 34, 20, 2);
                }
                piece(g, x + 9, ry + 10, c);
                g.setColor(Ui.TEXT);
                g.drawString(LETTER[c], x + 19, ry + 3, TL);
            }
        } else if (phase == P_OPEN) {
            for (int s = 0; s < table.opened(); s++) seatCard(g, 5 + s * 33, ry, s, Ui.RAISED);
        } else if (phase >= P_CLASH) {
            int k = 0;
            for (int n = 1; n <= CARDS; n++) {
                for (int s = 0; s < P; s++) {
                    if (play[s] != n) continue;
                    seatCard(g, 5 + k++ * 33, ry, s, clash[s] ? Ui.BAD_BG : phase == P_TAKE && order[at] == s ? Ui.ACCENT_BG : Ui.RAISED);
                }
            }
        } else {
            g.setColor(Ui.SUB);
            g.drawString("같은 수를 내면 그 판은 쉬어요", w / 2, ry + 3, TC);
        }
        String s = msg;
        if (phase == P_DEAL) s = "모두 카드를 고르고 있어요";
        else if (phase == P_PLAY && s == null) s = "1 부터 5 까지 한 장을 내요";
        else if (phase == P_OPEN) s = "카드를 열어요";
        else if (phase == P_CLASH) s = me && clash[0] ? "내 카드가 겹쳐서 이번에는 쉬어요" : norder == 0 ? "모두 겹쳐서 아무도 못 가져가요" : "작은 수부터 가져가요";
        else if (phase == P_TAKE && (s == null || !mine)) s = mine ? (asking ? "흰 별을 어느 모양에 쓸까요" : "내 차례예요. " + left + "개를 골라요") : who(order[at]) + " " + left + "개를 가져가요";
        else if (phase == P_REST) s = "빈 칸을 주머니에서 채워요";
        else if (phase == P_END) s = ended == BY_DUDS ? who(outSeat) + " 꽝 셋을 모았어요" : ended == BY_SHAPES ? "모양 셋이 완성돼서 끝났어요" : ended == BY_BAG ? "주머니가 비어서 끝났어요" : "마지막 판까지 했어요";
        g.setColor(Ui.TEXT);
        g.drawString(s, w / 2, y + 67, TC);
        table.paintRumours(g, y + 82, lineH);
        // what is the person's: points and duds, the four shapes, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 10, 6);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 점수 " + pts[0] + "점", 30, my + 4, TL);
        g.setColor(duds[0] > 0 ? BAD : Ui.SUB);
        g.drawString("꽝 " + duds[0] + "개", 124, my + 4, TL);
        g.setColor(Ui.SUB);
        g.drawString("주머니 " + inBag(), w - 10, my + 4, TR);
        for (int c = 0; c < 4; c++) {
            int x = 8 + c * 56;
            Ui.pill(g, x, my + 19, 54, 20, done[0][c] ? Ui.GOOD_BG : Ui.RAISED);
            piece(g, x + 9, my + 30, c);
            g.setColor(Ui.TEXT);
            g.drawString(!done[0][c] ? have[0][c] + "/" + NEED[c] : have[0][c] > 0 ? "남음 " + have[0][c] : "완성", x + 19, my + 23, TL);
        }
        boolean keys = me && phase == P_PLAY || mine;
        g.setColor(keys ? Ui.ACCENT : Ui.SUB);
        g.drawString(me && phase == P_PLAY ? "1 부터 5 카드  * 바꾸기  # 점수" : mine ? (asking ? "4 6 색  5 정하기" : "4 6 고르기  5 가져가기") : "# 점수판  0 소문", w / 2, my + 42, TC);
        if (!table.paintOver(g, this, top, bottom, pts, "점") && trading) paintTrade(g, y, w);
    }

    /** The trade (*), over the board: which colour's three go (2 8) for which one (4 6). */
    private void paintTrade(Graphics g, int y, int w) {
        int x = 8, pw = w - 16, ch = 118;
        Ui.pill(g, x - 2, y - 2, pw + 4, ch + 7, Ui.LINE);
        Ui.card(g, x, y, pw, ch);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "별 셋을 하나로 바꾸기", w / 2, y + 6, TC);
        for (int c = 0; c < 4; c++) {
            int ry = y + 25 + c * 17;
            if (c == cg) Ui.pill(g, x + 8, ry - 2, 104, 16, Ui.RAISED);
            piece(g, x + 20, ry + 7, c);
            g.setColor(c == cg ? Ui.TEXT : Ui.SUB);
            g.drawString(COLOUR[c] + " " + have[0][c] + "개", x + 34, ry, TL);
        }
        g.setColor(Ui.SUB);
        g.drawString("받을 별", x + 164, y + 27, TC);
        Ui.pill(g, x + 132, y + 42, 64, 34, Ui.RAISED);
        piece(g, x + 164, y + 53, ct);
        g.setColor(Ui.TEXT);
        g.drawString(COLOUR[ct], x + 164, y + 61, TC);
        g.setColor(Ui.SUB);
        g.drawString("2 8 낼 색  4 6 받을 색", w / 2, y + 92, TC);
        g.drawString("5 바꾸기  * 닫기", w / 2, y + 105, TC);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "별 일곱 개와 꽝 하나를 펴요", "모두 숫자 카드를 엎어 내요", "작은 수를 낸 사람부터", "낸 수만큼 별을 가져가요", "같은 색 별을 모아", "모양을 완성하면 점수예요"},
            {"겹친 수와 꽝", "같은 수를 낸 사람들은", "그 판에 아무것도 못 가져요", "남은 것이 낸 수보다 적으면", "꽝까지 모두 가져가야 해요", "꽝이 셋이면 판이 바로 끝나고", "그 사람이 꼴찌예요"},
            {"모양과 점수", "빨강 셋은 2점, 노랑 넷은 3점", "파랑 다섯은 5점", "초록 여섯은 7점이에요", "모양마다 한 번만 완성해요", "흰 별은 어느 색으로나 써요"},
            {"바꾸기와 끝", "같은 색 별 셋을", "다른 색 별 하나로 바꿀 수 있어요", "누가 모양 셋을 완성하거나", "주머니가 비거나 스무 판을 하면", "끝나고 점수가 높으면 이겨요", "같으면 꽝이 적은 쪽이 앞이에요"},
            {"키와 시간", "1 부터 5 까지 카드 내기", "고를 때는 4 6 과 5", "* 별 셋 바꾸기", "# 점수판, 0 소문", "카드는 12초, 고르기는 10초", "시간이 다 되면 1 을 내요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 2) return 0;
        Ui.panel(g, cx - 104, y, 208, 34);
        for (int c = 0; c < 4; c++) {
            int x = cx - 100 + c * 52;
            piece(g, x + 10, y + 12, c);
            g.setColor(Ui.TEXT);
            g.drawString(NEED[c] + "개", x + 21, y + 3, TL);
            g.setColor(Ui.SUB);
            g.drawString(POINTS[c] + "점", x + 21, y + 17, TL);
        }
        return 38;
    }
}
