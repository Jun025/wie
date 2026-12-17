/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 못 믿을 윷놀이 (G60): four animals play 윷놀이 on the shared board (Yut.java) and three watch and bet beads:
 * the person and two rivals. Only the three are ranked, by beads when the board is done.
 *
 * The board. Each of the four has six pieces and in turn throws a ten-sided die: 도 2 faces, 개 2, 걸 2, 윷 1,
 * 모 1, 꽝 2. Only the thrower sees it. It then says aloud what it threw, and it may lie, and moves a piece by
 * what it said. Saying 꽝 costs it one of its own pieces on the board (the one furthest from home; none on the
 * board, nothing happens). A piece that lands on another's sends it back to its owner; on its own they go on
 * together. Nobody throws again for a 윷, a 모 or a catch. The first to bring two pieces home wins the board. It is
 * also done after CAP throws, or when no piece is left to move (they leave the game fast): then most pieces home
 * wins it, then the piece nearest home, then the earlier to throw.
 *
 * The three start with ten beads each and four lie on the table. They earn beads three ways.
 *   우승    before the first throw each puts 1 ~ 10 beads on who will win; right pays three times the stake.
 *   의심    for a second and a half after a call (not a 꽝) the first of the three to press doubts it. A lie: the doubter
 *           takes a bead from the table (none there, none taken), the piece that was to move leaves the game and
 *           the move is not made, and the real throw is shown. The truth: the doubter pays a bead to the table and
 *           the move is made. It takes a bead to doubt.
 *   다음    each time a piece comes home each may put up to five beads on whose piece comes home next; right pays
 *           twice the stake. The board waits while they bet. A stake left standing at the end is given back.
 * Stakes are put down when the bet is made, the three bet at once (the bots first, in think(), shown when the
 * person has bet), and what is lost goes to the bank, not to the table.
 *
 * The four lie by their temperament (Pact.java deals it from the seed and the level's mix; the game holds a Pact
 * for that alone and lists no offers, as the plan's G60 section has no 말 걸기). It is shown when the board is done.
 *   의리형  never lies.
 *   계산형  hides every 꽝 behind the call that moves it best, and calls a 도 or a 개 something else only when
 *           that catches a piece or brings one home and the true throw would not.
 *   눈치형  hides a 꽝 behind a 도, 개 or 걸, until it is caught once; then it is honest until somebody's doubt
 *           turns out wrong.
 *   변덕형  forty throws in a hundred it calls a 꽝, a 도, a 개 or a 걸 a 윷 or a 모.
 * A mover takes the move worth most to it (value()): home above all, then steps gained towards home, a catch,
 * joining its own, less what it stands to lose where it lands (risks(): how likely another's next throw lands
 * there); where its move begins on a corner or the centre it weighs both ways, and the way across mostly wins.
 *
 * A betting bot never sees a throw: it reads what was called (odd(): how far a player's calls are from the die,
 * the 꽝 it never calls and the 윷 and 모 it calls too often, and what doubts have shown) and the board. 쉬움 doubts
 * eight calls in a hundred whoever calls, and bets a bead on anyone. 보통 doubts a 윷 or a 모 from a player whose
 * calls are far from the die, and bets two on the piece nearest home. 어려움 doubts a 윷 or a 모 sooner, but only
 * when it is also the very call that moves the thrower best as the board stands (handy: a hidden 꽝 of a 계산형
 * is always that), never the player its 우승 stake is on and never with an empty table; it presses first, and bets
 * on the nearest piece by how far ahead it is. ../../test/BluffYutCheck prints what doubting is worth to each.
 *
 * Where the plan (세부기획 문서의 G60 절) is silent, decided here: the cap and the board that runs out of pieces;
 * a doubt is settled before the move, so a lie never catches anything and only one piece of those that were to
 * move leaves; no bead for a right doubt from an empty table; what is lost goes to a bank; the length of the
 * window and the ticks the bots press on; that the board waits while the three bet.
 */

import javax.microedition.lcdui.Graphics;

final class BluffYut extends Game implements Pact.Host {
    static final int BETTORS = 3, PLAYERS = 4, PIECES = 6, BEADS = 10, TABLE = 4, GOAL = 2, CAP = 160, GONE = -1;
    /** The die's ten faces by the steps each is worth; 0 is 꽝. The first eight are the ones that move. */
    static final int[] DIE = {1, 1, 2, 2, 3, 3, 4, 5, 0, 0};
    static final int P_PICK = 0, P_THROW = 1, P_CALL = 2, P_SHOW = 3, P_BET = 4, P_END = 5;
    static final int PICK_T = 150, DOUBT_T = 15, SHOW_T = 8, BET_T = 100, WIN_MAX = 10, NEXT_MAX = 5;
    /** What the tick after a call shows: the move, a lie found out, a doubt that was wrong, a 꽝 that cost a piece, a 꽝 that cost nothing. */
    static final int S_MOVE = 0, S_LIE = 1, S_TRUE = 2, S_DUD = 3, S_DUD0 = 4;
    private static final int J_PICK = 0, J_THROW = 1, J_HEAR = 2, J_BET = 3;
    static final String[] SHORT = {"의리", "계산", "눈치", "변덕"};
    /** By level: the first tick of the window a bot may press on, and how many ticks its press is drawn over. */
    static final int[] PRESS = {7, 5, 3}, SPAN = {8, 7, 5};
    /** In tenths of a step: what a catch is worth to the mover, and by what margin a lie must move a 계산형 better than its 도 or 개 would. */
    static final int CATCH = 20, GREED = 40;
    /** Steps home from each station for a piece that turns in wherever it can. */
    static final int[] DIST = new int[Yut.OUT + 1];

    static {
        for (int s = 0; s < Yut.OUT; s++) for (int a = s; a != Yut.OUT; a = Yut.step(a, 0, true)) DIST[s]++;
    }

    /** Only its temperaments are used: seats 0 ~ 2 bet, 3 ~ 6 play the board. */
    final Pact pact = new Pact(this, this, BETTORS + PLAYERS);
    /** By player: where each piece is (Yut.WAIT, a station, Yut.OUT, GONE), pieces home, calls made by what was called, lies found out, calls proved true, and whether a 눈치형 is lying low. */
    final int[][] pos = new int[PLAYERS][PIECES], said = new int[PLAYERS][6];
    final int[] home = new int[PLAYERS], lies = new int[PLAYERS], truths = new int[PLAYERS];
    final boolean[] wary = new boolean[PLAYERS];
    /** By station, for the player about to move: risks(). */
    final int[] risk = new int[Yut.OUT + 1];
    /** By bettor: beads, the 우승 stake (on whom, how many), the 다음 stake, and the tick of this window a bot presses on (-1 = it does not). */
    final int[] beads = new int[BETTORS], win = new int[BETTORS], winN = new int[BETTORS], nextOn = new int[BETTORS], nextN = new int[BETTORS], pressAt = new int[BETTORS];
    /** For ../../test: a betting bot that never doubts. Set before start(); begin() leaves it alone. */
    final boolean[] meek = new boolean[BETTORS];
    /** Beads on the table, and what the bank has taken less what it has paid. */
    int table, bank;
    /** The throw in hand: how many throws so far, whose, what it really was, what was called, the move (from, to, turning in), who doubted (-1 = nobody). */
    int throwsN, who, thrown, called, mvFrom, mvTo, doubter;
    /** The call that would move the thrower best as the board stands: anyone can work it out, and a 어려움 bettor does. */
    int handy;
    boolean mvTurn, picked, homeEvent;
    int phase, show, wait, elapsed, winner, lastHome, job, jobAt, weight, cv, cn;

    int id() {
        return 60;
    }

    int tags() {
        return tags(BET, 0, BUNDLE2);
    }

    String name() {
        return "못 믿을 윷놀이";
    }

    int seats() {
        return BETTORS;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.PAPER_DIM);
        for (int s = 1; s <= 20; s += 2) g.fillRect(Yut.x(s, cx, 9) - 1, Yut.y(s, cy, 9) - 1, 2, 2);
        Yut.piece(g, cx + 4, cy + 3, Ui.KIND[BET - 1], 1);
        g.setColor(Ui.ACCENT);
        g.fillArc(cx - 8, cy - 8, 7, 7, 0, 360);
    }

    void begin() {
        pact.begin();
        for (int p = 0; p < PLAYERS; p++) {
            for (int i = 0; i < PIECES; i++) pos[p][i] = Yut.WAIT;
            for (int c = 0; c < 6; c++) said[p][c] = 0;
            home[p] = lies[p] = truths[p] = 0;
            wary[p] = false;
        }
        for (int d = 0; d < BETTORS; d++) {
            beads[d] = BEADS;
            win[d] = nextOn[d] = pressAt[d] = -1;
            winN[d] = nextN[d] = 0;
        }
        for (int s = 0; s <= Yut.OUT; s++) risk[s] = 0;
        table = TABLE;
        bank = handy = weight = throwsN = thrown = called = mvFrom = mvTo = show = wait = elapsed = cv = 0;
        who = PLAYERS - 1;
        doubter = winner = lastHome = -1;
        mvTurn = picked = homeEvent = false;
        cn = 1;
        phase = P_PICK;
        job = J_PICK;
        jobAt = 0;
        busy = true;
    }

    // ---- the board ----
    int waiting(int p) {
        int n = 0;
        for (int i = 0; i < PIECES; i++) if (pos[p][i] == Yut.WAIT) n++;
        return n;
    }

    static boolean on(int s) {
        return s >= 1 && s <= Yut.LAST;
    }

    /** The steps home of player {@code p}'s piece nearest home, 99 with no piece left to bring. */
    int nearest(int p) {
        int d = 99;
        for (int i = 0; i < PIECES; i++) if (pos[p][i] >= Yut.WAIT && pos[p][i] != Yut.OUT) d = Math.min(d, DIST[pos[p][i]]);
        return d;
    }

    /** What is lost when a piece at {@code s} is sent back: about the steps it has come. */
    static int lost(int s) {
        return on(s) ? Math.max(2, 13 - DIST[s]) : 0;
    }

    /**
     * Before player {@code p} weighs its moves: for every station, how likely another's next throw lands a piece on
     * it, in tenths added up over those pieces (a 도, a 개 or a 걸 is two faces of ten, a 윷 or a 모 one).
     */
    void risks(int p) {
        for (int q = 0; q < PLAYERS; q++) risks(p, q);
    }

    /** One player's part of risks(): {@code q}'s pieces (the first part clears the count; the mover's own add nothing). */
    private void risks(int p, int q) {
        for (int s = 0; q == 0 && s <= Yut.OUT; s++) risk[s] = 0;
        if (q == p) return;
        for (int i = -1; i < PIECES; i++) {
            int from = i < 0 ? Yut.WAIT : pos[q][i];
            boolean seen = i < 0 ? waiting(q) == 0 : !on(from);
            for (int j = 0; j < i && !seen; j++) seen = pos[q][j] == from;
            if (seen) continue;
            for (int c = 1; c <= 5; c++) {
                risk[Yut.land(from, c, true)] += c <= 3 ? 2 : 1;
                if (Yut.forks(from)) risk[Yut.land(from, c, false)] += c <= 3 ? 2 : 1;
            }
        }
        risk[Yut.OUT] = 0;
    }

    /**
     * What moving from {@code from} by a call of {@code c} is worth to player {@code p}, in tenths of a step: home
     * above all, then steps gained, a catch, joining its own, less what it stands to lose where it lands and plus what
     * it stood to lose where it was (risks() first).
     */
    int value(int p, int from, boolean turn, int c) {
        int to = Yut.land(from, c, turn), k = 0;
        for (int i = 0; i < PIECES; i++) if (pos[p][i] == from) k++;
        if (from == Yut.WAIT) k = 1;
        if (to == Yut.OUT) return (home[p] + k >= GOAL ? 100000 : 10000 * k) + DIST[from] * k;
        int v = (10 * (DIST[from] - DIST[to]) - risk[to] * lost(to) + risk[from] * lost(from)) * k;
        for (int q = 0; q < PLAYERS; q++) for (int i = 0; i < PIECES; i++) if (pos[q][i] == to) v += q == p ? 10 - risk[to] * lost(to) : CATCH;
        return v;
    }

    /** Player {@code p}'s best move for a call of {@code c} (1 ~ 5), into mvFrom, mvTurn, mvTo; what it is worth. */
    int plan(int p, int c) {
        int best = Integer.MIN_VALUE;
        for (int i = -1; i < PIECES; i++) {
            int from = i < 0 ? Yut.WAIT : pos[p][i];
            boolean seen = i < 0 ? waiting(p) == 0 : !on(from);
            for (int j = 0; j < i && !seen; j++) seen = pos[p][j] == from; // pieces that stand together move as one
            if (seen) continue;
            for (int t = 0; t < (Yut.forks(from) ? 2 : 1); t++) {
                int v = value(p, from, t == 0, c);
                if (v <= best) continue;
                best = v;
                mvFrom = from;
                mvTurn = t == 0;
            }
        }
        mvTo = Yut.land(mvFrom, c, mvTurn);
        return best;
    }

    /**
     * What player {@code p} says it threw when it threw {@code t}, by its temperament; {@code r}, {@code r2} are 0 ~ 99
     * from the seed. It reads the board and its own throw only.
     */
    int call(int p, int t, int r, int r2) {
        risks(p);
        handy = best(p);
        return claim(p, t, r, r2);
    }

    /** call(), once risks() and handy stand: a throw works those out a slice at a time (think()). */
    private int claim(int p, int t, int r, int r2) {
        int temper = pact.temper[BETTORS + p];
        if (temper == Pact.LOYAL) return t;
        if (temper == Pact.FICKLE) return r >= Pact.FICKLE_BREAKS || t > 3 ? t : 4 + r2 % 2;
        if (temper == Pact.WIND) return t == 0 && !wary[p] ? 1 + r2 % 3 : t;
        if (t > 2) return t;
        risks(p);
        return t == 0 || plan(p, handy) >= plan(p, t) + GREED ? handy : t;
    }

    /** The call that would move player {@code p} best as the board stands (risks() first): anyone can work it out. */
    int best(int p) {
        int best = 5, bv = plan(p, 5);
        for (int c = 4; c >= 1; c--) {
            int v = plan(p, c);
            if (v > bv) {
                bv = v;
                best = c;
            }
        }
        return best;
    }

    /** A 꽝 that was called: the piece of {@code p} on the board furthest from home leaves the game. */
    void dud(int p) {
        int worst = -1;
        for (int i = 0; i < PIECES; i++) if (on(pos[p][i]) && (worst < 0 || DIST[pos[p][i]] > DIST[pos[p][worst]])) worst = i;
        show = worst < 0 ? S_DUD0 : S_DUD;
        mvFrom = worst < 0 ? Yut.WAIT : pos[p][worst];
        if (worst >= 0) pos[p][worst] = GONE;
    }

    /** The move in hand is made: the pieces at mvFrom (one, if they wait) go to mvTo; home counts, another's piece there goes back. */
    void move(int p) {
        int k = 0;
        for (int i = 0; i < PIECES; i++) {
            if (pos[p][i] != mvFrom || mvFrom == Yut.WAIT && k > 0) continue;
            pos[p][i] = mvTo;
            k++;
        }
        if (mvTo == Yut.OUT) {
            home[p] += k;
            homeEvent = true;
            lastHome = p;
            settleNext(p);
            if (home[p] >= GOAL) winner = p;
            return;
        }
        for (int q = 0; q < PLAYERS; q++) for (int i = 0; i < PIECES; i++) if (q != p && pos[q][i] == mvTo) pos[q][i] = Yut.WAIT;
    }

    // ---- the beads ----
    /** A piece of {@code p} has come home: a 다음 stake on it is paid twice, any other is the bank's. */
    void settleNext(int p) {
        for (int d = 0; d < BETTORS; d++) {
            if (nextOn[d] == p) beads[d] += 2 * nextN[d];
            bank += nextOn[d] == p ? -nextN[d] : nextN[d];
            nextN[d] = 0;
        }
    }

    /** How far player {@code p}'s calls are from the die, in tenths of a call: the 꽝 it should have called by now and has not, 윷 and 모 beyond their share, and what doubts have shown. */
    int odd(int p) {
        int n = 0;
        for (int c = 0; c < 6; c++) n += said[p][c];
        return Math.max(0, 2 * n - 10 * said[p][0]) + Math.max(0, 10 * (said[p][4] + said[p][5]) - 2 * n) + 20 * lies[p] - 10 * truths[p];
    }

    /** Whether betting bot {@code d} of level {@code lvl} doubts player {@code p}'s call of {@code c}; {@code r} is 0 ~ 99 from the seed. It reads calls, beads and its own stake. */
    boolean wants(int d, int lvl, int p, int c, int r) {
        if (beads[d] < 1 || c == 0) return false;
        if (lvl == EASY) return r < 8;
        if (lvl == NORMAL) return c >= 4 && odd(p) >= 80;
        return table > 0 && win[d] != p && c >= 4 && c == handy && odd(p) >= 20;
    }

    /** Betting bot's 우승 stake: player * 16 + beads. Nothing is known yet, so the better the bot the less it stakes. */
    static int pickWin(int lvl, int r) {
        return r % PLAYERS * 16 + (lvl == EASY ? 1 + r / 4 % 3 : lvl == NORMAL ? 2 : 1);
    }

    /** Betting bot {@code d}'s 다음 stake: player * 16 + beads. It reads the board. */
    int betNext(int d, int lvl, int r) {
        if (lvl == EASY) return r % PLAYERS * 16 + Math.min(1, beads[d]);
        int first = 0, d1 = 99, d2 = 99;
        for (int p = 0; p < PLAYERS; p++) {
            int n = nearest(p);
            if (n < d1) {
                d2 = d1;
                d1 = n;
                first = p;
            } else if (n < d2) {
                d2 = n;
            }
        }
        int gap = d2 - d1, n = lvl == NORMAL ? 2 : gap >= 6 ? 4 : gap >= 3 ? 2 : gap >= 1 ? 1 : 0;
        return first * 16 + Math.max(0, Math.min(n, beads[d] - (lvl == HARD ? 1 : 0)));
    }

    /** Bettor {@code d} puts {@code n} beads on {@code p} to win the board. */
    private void stakeWin(int d, int p, int n) {
        win[d] = p;
        winN[d] = Math.max(1, Math.min(n, Math.min(WIN_MAX, beads[d])));
        beads[d] -= winN[d];
    }

    private void stakeNext(int d, int p, int n) {
        nextOn[d] = p;
        nextN[d] = Math.max(0, Math.min(n, Math.min(NEXT_MAX, beads[d])));
        beads[d] -= nextN[d];
    }

    /** The person's 우승 stake; the throwing begins. */
    void pick(int p, int n) {
        if (phase != P_PICK || busy) return;
        stakeWin(0, p, n);
        picked = true;
        time = full = 0;
        sound(Sound.MOVE);
        next();
    }

    /** The person's 다음 stake (0 = none); the throwing goes on. */
    void bet(int p, int n) {
        if (phase != P_BET || busy) return;
        stakeNext(0, p, n);
        time = full = 0;
        sound(Sound.MOVE);
        next();
    }

    // ---- a throw ----
    /** The next player with a piece left to move throws; with none the board is done. */
    private void next() {
        for (int k = 1; k <= PLAYERS; k++) {
            int p = (who + k) % PLAYERS;
            if (nearest(p) == 99) continue;
            who = p;
            phase = P_THROW;
            job = J_THROW;
            jobAt = 0;
            busy = true;
            return;
        }
        busy = false;
        end();
    }

    boolean think() {
        if (job == J_PICK || job == J_BET) { // the bots stake first, one a call; then the person, by the clock
            int d = jobAt, r = rnd.nextInt(960);
            if (bot[d] >= 0) {
                int b = job == J_PICK ? pickWin(bot[d], r) : betNext(d, bot[d], r);
                if (job == J_PICK) stakeWin(d, b / 16, b % 16);
                else stakeNext(d, b / 16, b % 16);
            }
            if (++jobAt < BETTORS) return false;
            if (bot[0] >= 0) {
                picked = true;
                next();
                return !busy;
            }
            cv = 0;
            cn = job == J_PICK ? 1 : 0;
            clock(job == J_PICK ? PICK_T : BET_T);
            return true;
        }
        int p = who;
        if (job == J_THROW) { // a slice a step: the risks player by player, the five calls weighed, then the throw and the call
            int step = jobAt++;
            if (step < PLAYERS) {
                risks(p, step);
                return false;
            }
            if (step < PLAYERS + 5) {
                int c = PLAYERS + 5 - step, v = plan(p, c);
                if (c == 5 || v > weight) {
                    weight = v;
                    handy = c;
                }
                return false;
            }
            int face = rnd.nextInt(DIE.length), r = rnd.nextInt(100), r2 = rnd.nextInt(100);
            thrown = DIE[face];
            called = claim(p, thrown, r, r2);
            said[p][called]++;
            throwsN++;
            doubter = -1;
            job = J_HEAR;
            return false;
        }
        for (int d = 0; d < BETTORS; d++) { // always drawn, so that who doubts never changes what is thrown next
            int a = rnd.nextInt(100), b = rnd.nextInt(100);
            pressAt[d] = bot[d] >= 0 && !meek[d] && wants(d, bot[d], p, called, a) ? PRESS[bot[d]] + b % SPAN[bot[d]] : -1;
        }
        if (called == 0) {
            dud(p);
            phase = P_SHOW;
            wait = SHOW_T;
            sound(Sound.BAD);
        } else {
            plan(p, called);
            phase = P_CALL;
            elapsed = 0;
            clock(DOUBT_T);
            sound(Sound.TOGGLE);
        }
        return true;
    }

    /** Bettor {@code d} doubts the call: the first to, and it takes a bead to. */
    void doubt(int d) {
        if (phase != P_CALL || doubter >= 0 || beads[d] < 1) return;
        doubter = d;
        resolve();
    }

    /** The window is over: a lie that was doubted costs the piece and the move, anything else moves. */
    private void resolve() {
        int p = who;
        if (doubter >= 0 && thrown != called) {
            if (table > 0) {
                table--;
                beads[doubter]++;
            }
            for (int i = 0; i < PIECES; i++) {
                if (pos[p][i] != mvFrom) continue;
                pos[p][i] = GONE;
                break;
            }
            lies[p]++;
            wary[p] = true;
            show = S_LIE;
        } else {
            show = S_MOVE;
            if (doubter >= 0) {
                beads[doubter]--;
                table++;
                truths[p]++;
                for (int q = 0; q < PLAYERS; q++) wary[q] = false;
                show = S_TRUE;
            }
            move(p);
        }
        phase = P_SHOW;
        wait = SHOW_T;
        time = full = 0;
        boolean mine = doubter == 0 && bot[0] < 0;
        sound(mine ? show == S_LIE ? Sound.GOOD : Sound.BAD : Sound.MOVE);
        if (mine && show == S_TRUE) buzz(100);
    }

    /** After a throw has been shown: the board is done, or the three bet on the next piece home, or the next player throws. */
    private void after() {
        if (winner >= 0 || throwsN >= CAP) {
            end();
        } else if (homeEvent) {
            homeEvent = false;
            phase = P_BET;
            job = J_BET;
            jobAt = 0;
            busy = true;
        } else {
            next();
        }
    }

    /** The board is done. With nobody at two pieces home (the cap, or no piece left to move), most pieces home wins it, then the piece nearest home, then the earlier to throw. */
    void end() {
        for (int p = 0; p < PLAYERS && winner < 0; p++) {
            boolean top = true;
            for (int q = 0; q < PLAYERS; q++) top &= home[q] < home[p] || home[q] == home[p] && (nearest(q) > nearest(p) || nearest(q) == nearest(p) && q >= p);
            if (top) winner = p;
        }
        for (int d = 0; d < BETTORS; d++) {
            if (win[d] == winner) beads[d] += 3 * winN[d];
            bank += win[d] == winner ? -2 * winN[d] : winN[d];
            winN[d] = 0;
            beads[d] += nextN[d]; // a stake on a piece that never came is given back
            nextN[d] = 0;
        }
        phase = P_END;
        time = full = 0;
        over = true;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        boolean go = act == FIRE || code == '#';
        if (phase == P_CALL) {
            if (go) doubt(0);
        } else if (phase == P_PICK || phase == P_BET) {
            int low = phase == P_PICK ? 1 : 0, most = Math.min(phase == P_PICK ? WIN_MAX : NEXT_MAX, beads[0]);
            if (act == UP || act == DOWN) cv = (cv + (act == UP ? PLAYERS - 1 : 1)) % PLAYERS;
            else if (act == LEFT || act == RIGHT) cn = Math.max(low, Math.min(most, cn + (act == RIGHT ? 1 : -1)));
            else if (go && phase == P_PICK) pick(cv, cn);
            else if (go) bet(cv, cn);
        }
    }

    void tick() {
        if (phase == P_PICK) {
            if (timeUp()) pick(cv, cn);
        } else if (phase == P_BET) {
            if (timeUp()) bet(cv, 0); // out of time: nothing is staked
        } else if (phase == P_CALL) {
            elapsed++;
            for (int d = 0; d < BETTORS; d++) if (pressAt[d] == elapsed) doubt(d);
            if (phase == P_CALL && timeUp()) resolve();
        } else if (phase == P_SHOW && --wait == 0) {
            after();
        }
    }

    // ---- Pact.Host: the frame deals the temperaments; this game has no offers ----
    public int offers(int from, int to, int[] out) {
        return 0;
    }

    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        return 0;
    }

    public void apply(int p) {}

    public String say(int offer, int told) {
        return "";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    public void rumour(String text) {}

    // ---- result ----
    String round() {
        return throwsN + "/" + CAP;
    }

    int place(int seat) {
        int place = 1;
        for (int d = 0; d < BETTORS; d++) if (beads[d] > beads[seat]) place++;
        return place;
    }

    String note(int seat) {
        return "구슬 " + beads[seat] + "개";
    }

    int score() {
        return beads[0];
    }

    String scoreText(int v) {
        return "구슬 " + v + "개";
    }

    // ---- painting ----
    /** Player {@code q}'s piece: its colour, and its number so that colour is not all that tells it. */
    static void mark(Graphics g, int q, int x, int y) {
        Yut.piece(g, x, y, Ui.HUE[q], 1);
        g.setColor(Ui.INK);
        g.drawString("" + (q + 1), x, y - 6, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, staking = me && !busy && (phase == P_PICK || phase == P_BET);
        int cx = 76, cy = top + 76, r = 64, p = who;
        g.setColor(Ui.SUB);
        g.drawString("탁자", 4, top, TL);
        g.setColor(Ui.TEXT);
        g.drawString(table + "개", 4, top + lineH, TL);
        Yut.board(g, cx, cy, r);
        if (phase == P_CALL || phase == P_SHOW && show != S_DUD0) { // the move in hand: where from, and before it is made where to
            if (on(mvFrom)) {
                g.setColor(phase == P_CALL ? Ui.ACCENT : Ui.TRAIL_END);
                g.fillArc(Yut.x(mvFrom, cx, r) - 9, Yut.y(mvFrom, cy, r) - 9, 19, 19, 0, 360);
            }
            if (phase == P_CALL && on(mvTo)) {
                g.setColor(Ui.TRAIL_END);
                g.fillArc(Yut.x(mvTo, cx, r) - 9, Yut.y(mvTo, cy, r) - 9, 19, 19, 0, 360);
            }
        }
        for (int q = 0; q < PLAYERS; q++) {
            for (int i = 0; i < PIECES; i++) {
                int s = pos[q][i], k = 0;
                if (!on(s)) continue;
                for (int j = 0; j < PIECES; j++) if (pos[q][j] == s) k = j < i ? PIECES + 1 : k + 1;
                if (k > PIECES) continue; // drawn with the first of its stack
                int x = Yut.x(s, cx, r), y = Yut.y(s, cy, r);
                for (int j = Math.min(k - 1, 2); j > 0; j--) Yut.piece(g, x + 3 * j, y - 2 * j, Ui.HUE[q], 1);
                mark(g, q, x, y);
            }
        }
        // the four who play: face, piece, pieces home, pieces waiting (at the end what the player is like)
        for (int q = 0; q < PLAYERS; q++) {
            int x = 148, y = top + 2 + q * 36;
            boolean aim = staking && q == cv;
            if (over && q == winner) Ui.pill(g, x, y, 90, 34, Ui.GOOD_BG);
            else if (aim || !over && phase != P_PICK && q == who) Ui.pill(g, x, y, 90, 34, Ui.RAISED);
            if (aim) {
                g.setColor(Ui.ACCENT);
                frame(g, x, y, 90, 34, 2);
            }
            face(g, BETTORS + q, x + 13, y + 17, 8);
            mark(g, q, x + 34, y + 17);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "집 " + home[q], x + 46, y + 4, TL);
            g.setColor(Ui.SUB);
            g.drawString(over ? SHORT[pact.temper[BETTORS + q]] : "대기 " + waiting(q), x + 46, y + 18, TL);
        }
        // what was said, and what came of it
        String s = null, under = null;
        int color = Ui.TEXT;
        if (phase == P_PICK) {
            s = "누가 이길지 구슬을 걸어요";
        } else if (phase == P_CALL) {
            s = who(BETTORS + p) + " 「" + Yut.NAME[called] + "」 나왔대요";
        } else if (phase == P_BET) {
            s = seat(BETTORS + lastHome) + " 말이 집에 들어왔어요";
            under = "다음에 들어올 말에 걸어요";
        } else if (phase == P_END) {
            s = who(BETTORS + winner) + " 이겼어요";
        } else if (phase == P_SHOW && show == S_MOVE) {
            s = seat(BETTORS + p) + " 말이 「" + Yut.NAME[called] + "」만큼 갔어요";
        } else if (phase == P_SHOW && (show == S_LIE || show == S_TRUE)) {
            s = who(doubter) + " 의심했어요. " + (show == S_LIE ? "거짓말이었어요" : "참말이었어요");
            if (doubter == 0 && me) color = show == S_LIE ? GOOD : BAD;
            if (show == S_LIE) under = "진짜 윷은 「" + (thrown == 0 ? "꽝" : Yut.NAME[thrown]) + "」";
        } else if (phase == P_SHOW) {
            s = who(BETTORS + p) + " 꽝이래요" + (show == S_DUD ? ". 말 하나가 빠져요" : "");
        }
        if (s != null) {
            g.setColor(color);
            g.drawString(s, w / 2, top + 150, TC);
        }
        if (under != null) {
            g.setColor(Ui.SUB);
            g.drawString(under, w / 2, top + 163, TC);
        }
        // the three who bet: beads, the stake on the winner, the stake on the next piece home
        for (int d = 0; d < BETTORS; d++) {
            int x = 4 + d * 78, y = top + 178;
            boolean mine = d == 0 && staking;
            Ui.panel(g, x, y, 76, 60);
            face(g, d, x + 12, y + 12, 8);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, beads[d] + "개", x + 70, y + 6, TR);
            g.setColor(Ui.SUB);
            g.drawString("우승", x + 6, y + 24, TL);
            g.drawString("다음", x + 6, y + 42, TL);
            if (mine && phase == P_PICK || picked && win[d] >= 0) {
                boolean now = mine && phase == P_PICK;
                mark(g, now ? cv : win[d], x + 40, y + 30);
                g.setColor(now ? Ui.ACCENT : !over ? Ui.TEXT : win[d] == winner ? GOOD : BAD);
                g.drawString(now ? cn + "개" : over ? (win[d] == winner ? "맞음" : "틀림") : winN[d] + "개", x + 70, y + 24, TR);
            }
            if (mine && phase == P_BET || phase != P_BET && nextN[d] > 0) {
                boolean now = mine && phase == P_BET;
                mark(g, now ? cv : nextOn[d], x + 40, y + 48);
                g.setColor(now ? Ui.ACCENT : Ui.TEXT);
                g.drawString((now ? cn : nextN[d]) + "개", x + 70, y + 42, TR);
            }
        }
        if (!me) return;
        if (staking) status(g, "2 8 누구  4 6 몇 개  5 걸기", w, bottom, Ui.ACCENT);
        else if (phase == P_CALL) status(g, beads[0] > 0 ? "5 의심하기" : "구슬이 없어 의심할 수 없어요", w, bottom, beads[0] > 0 ? Ui.ACCENT : Ui.SUB);
        else if (phase == P_SHOW && doubter == 0 && show == S_LIE) status(g, "탁자 구슬 하나를 얻었어요", w, bottom, GOOD);
        else if (phase == P_SHOW && doubter == 0 && show == S_TRUE) status(g, "구슬 하나를 탁자에 냈어요", w, bottom, BAD);
        else if (phase == P_END) status(g, "구슬 " + beads[0] + "개로 끝났어요", w, bottom, Ui.SUB);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "동물 넷이 윷놀이를 해요", "나는 맞수 둘과 구경하면서", "구슬을 걸어요", "구슬 열 개로 시작해서", "윷놀이가 끝났을 때", "구슬이 많으면 이겨요"},
            {"윷과 거짓말", "던진 윷은 던진 동물만 봐요", "도 개 걸 윷 모 아니면 꽝이에요", "동물은 나온 것을 말하고", "말한 만큼 말을 옮겨요", "거짓말을 할 수도 있어요", "꽝이면 제 말 하나가 빠져요"},
            {"의심", "윷을 말하면 1.5초 동안", "5 로 의심할 수 있어요", "먼저 누른 한 사람만 의심해요", "거짓말이면 탁자 구슬 하나를 얻고", "옮기려던 말이 판에서 빠져요", "참말이면 내 구슬 하나를 내요"},
            {"걸기", "시작하기 전에 이길 동물에게", "구슬을 열 개까지 걸어요", "맞히면 세 배를 받아요", "말이 집에 들어올 때마다", "다음에 들어올 말의 주인에게", "다섯 개까지 걸고 맞히면 두 배예요"},
            {"윷판", "동물마다 말이 여섯 개예요", "두 개를 먼저 집에 넣으면 이겨요", "남의 말이 있는 자리에 서면", "그 말은 주인에게 돌아가요", "제 말과 만나면 함께 가요", "윷은 모두 160번까지 던져요", "말이 다 빠져도 끝나요"},
            {"키와 시간", "2 8 누구, 4 6 몇 개, 5 걸기", "의심도 5 예요", "이길 동물은 15초 안에 골라요", "넘기면 구슬 한 개를 걸어요", "다음 말은 10초 안에 걸어요", "넘기면 걸지 않아요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        Yut.board(g, cx, y + 30, 26);
        mark(g, 0, Yut.x(5, cx, 26), Yut.y(5, y + 30, 26));
        mark(g, 2, Yut.x(13, cx, 26), Yut.y(13, y + 30, 26));
        return 62;
    }
}
