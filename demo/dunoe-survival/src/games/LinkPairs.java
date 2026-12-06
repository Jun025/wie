/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 짝 잇기 (G18), the person against one bot. Every colour has two pieces. The first turn of a
 * board lays one piece, every later turn two of different colours (one when a single colour
 * is left), anywhere empty. Nothing checks a placement: keeping the board joinable is the
 * placer's business. Joinable means every colour on the board can have its own path at once:
 * up, down, left, right through empty cells, no two paths on one cell, six cells or more with
 * both ends counted. A colour with one piece on the board needs such a path from the piece to
 * an empty cell (where its twin could go). At the start of a turn the mover may say 불가능:
 * then whoever laid last has to draw every path. Done = the drawer's point; not done, given
 * up or out of time (3 minutes) = the caller's point. When every piece is down and nobody
 * called, the last placer draws at once. First to three points; the loser begins the next board.
 *
 * The bots keep a certificate: a set of paths that joins the board as it stands (own, cpath).
 * A new piece tears up the paths it touches, and the next bot to act first tries to route
 * just those colours around the rest (a repair), then everything from nothing (a full
 * search). The search walks depth first, one path cell a step, colour after colour; when it
 * gets nowhere in FIRST steps it starts again with the colours in another order (the ones
 * that were cut off first), AGAIN steps a go, until the budget of its level is spent. Steps
 * are counted, never the clock, so its answer is the same on any machine: 이어진다, 못 잇는다
 * or 모른다. 못 잇는다 is only said when one go ran out without the length cap cutting a
 * branch, so it is certain.
 * 쉬움 lays anywhere unchecked and calls only what it is sure cannot be joined. 보통 and
 * 어려움 lay only what they can still join (a few random places, else a single piece's twin
 * on the end of the path it already has, which costs no room), and anywhere once nothing
 * works; they call 불가능 on 모른다 too. 어려움 searches longer, tries more places and of
 * four takes the one that eats the most room.
 *
 * Unlike the plan: 보통 calls on 모른다 as well (a bot that waits to be sure lays last on a
 * board nobody can join: someone laying pieces blindly took 24 rounds of 100 from such a 보통
 * and takes none now, ../../test/LinkPairsCheck); undo while drawing is * (CLR is the hub's menu key);
 * 불가능 and 포기 take two presses of 0; the loser begins the next board instead of naming who
 * does; 쉬움 is 6x6 with four colours and 보통 8x8 with eight (SIZE, COLORS).
 */

import javax.microedition.lcdui.Graphics;

final class LinkPairs extends Game {
    static final int P = 2, GOAL = 3, MIN = 6, MAXC = 14, CELLS = 100;
    /** Per level: the board's side and how many colours. */
    static final int[] SIZE = {6, 8, 10}, COLORS = {4, 8, 14};
    static final int TURN_T = 400, PROVE_T = 1800, REST_T = 35, HOLD_T = 20, ARM_T = 50;
    /** One think() does about this many search steps; a repair gets REPAIR steps, a full search FULL[level]. */
    static final int SLICE = 48, REPAIR = 600, FIRST = 1000, AGAIN = 1000, SLACK = 2;
    static final int[] FULL = {3000, 12000, 40000}, TRIES = {0, 4, 10};
    static final int STALE = 0, YES = 1, NO = 2, UNKNOWN = 3, RUN = 4;
    static final int P_PLACE = 0, P_SEEK = 1, P_SHOW = 2, P_PROVE = 3, P_REST = 4, P_END = 5;
    static final int S_ASSESS = 0, S_REPAIR = 1, S_FULL = 2, S_DECIDE = 3, S_PICK = 4, S_EVAL = 5;
    static final int TURN = 0, PROVE = 1;
    static final int W_DRAWN = 0, W_GAVE_UP = 1, W_TIME = 2;
    static final int M_SHORT = 1, M_BLOCKED = 2, M_CALLED = 3, M_LAST = 4;
    static final int[] PAINT = {0, Ui.HUE[0], Ui.HUE[1], Ui.HUE[2], Ui.HUE[3], Ui.HUE[4], Ui.HUE[5], Ui.HUE[6], Ui.HUE[7], Ui.HUE[8], Ui.HUE[9], Ui.HUE[10],
        Ui.HUE[11], Ui.HUE[12], Ui.HUE[13]};
    /** The board on the help page: 5 wide, 3 high; one pair and its six-cell path. */
    static final int[] EXAMPLE = {0, 1, 2, 7, 12, 11};

    int n, colors, phase, wait;
    /** A cell's piece (a colour 1.., 0 = empty), a colour's pieces still in hand, and where its two pieces lie (-1 = in hand). */
    final int[] cell = new int[CELLS], left = new int[MAXC + 1], at = new int[2 * MAXC + 2];
    /** Whose turn, who began the board, pieces laid this turn of how many, the first one's colour, who laid last, turns so far. */
    int turn, first, placed, need, firstColor, last, moves;
    final int[] pts = new int[P], recent = new int[2];
    int caller, prover, winner, why;

    // The certificate: per cell the colour whose path holds it, per colour its path. dirty = torn up, to be routed again.
    final int[] own = new int[CELLS], clen = new int[MAXC + 1];
    final int[][] cpath = new int[MAXC + 1][CELLS];
    final boolean[] dirty = new boolean[MAXC + 1];
    /** Whether the paths that are not dirty hold, and what is known of the board: STALE, YES, NO or UNKNOWN. */
    boolean certOk;
    int verdict;

    // The search: the colours to route, which one is being routed, and per path cell the next direction to try.
    final int[] todo = new int[MAXC], cap = new int[MAXC + 1], blame = new int[MAXC + 1], mark = new int[CELLS], queue = new int[CELLS];
    final byte[][] nextd = new byte[MAXC + 1][CELLS];
    int nt, k, chk, steps, budget, quota, lcg, result, stamp, flood, spent;
    boolean capped;

    // The bot's job: what it is for, where it stands, and the placement being tried.
    int purpose, stage, tries, tryX, tryC, keepLen;
    final int[] keep = new int[CELLS];
    boolean more, called;

    // The person: cursor, colour in hand, and the paths being drawn.
    int cur, sel, drawing, shown, total, showing, msg, msgT, arm;
    final int[] mine = new int[CELLS], mlen = new int[MAXC + 1];
    final int[][] mpath = new int[MAXC + 1][CELLS];
    final boolean[] fin = new boolean[MAXC + 1];

    int id() {
        return 18;
    }

    int tags() {
        return tags(SPACE, 0, BUNDLE1);
    }

    String name() {
        return "짝 잇기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(PAINT[2]);
        g.fillRect(cx - 7, cy - 7, 3, 12);
        g.fillRect(cx - 7, cy + 3, 15, 3);
        g.fillRect(cx + 5, cy - 6, 3, 12);
        g.fillArc(cx - 10, cy - 10, 8, 8, 0, 360);
        g.fillArc(cx + 2, cy - 10, 8, 8, 0, 360);
    }

    void begin() {
        n = SIZE[level()];
        colors = COLORS[level()];
        pts[0] = pts[1] = 0;
        first = rnd.nextInt() >> 4 & 1; // not nextInt(2): its first draw barely changes from one small seed to the next
        spent = 0;
        board();
    }

    private void board() {
        for (int i = 0; i < CELLS; i++) cell[i] = own[i] = mine[i] = 0;
        for (int c = 0; c <= MAXC; c++) {
            left[c] = c >= 1 && c <= colors ? 2 : 0;
            at[2 * c] = at[2 * c + 1] = -1;
            clen[c] = mlen[c] = 0;
            dirty[c] = fin[c] = false;
        }
        certOk = true;
        verdict = YES;
        result = moves = placed = firstColor = drawing = showing = shown = total = msg = msgT = arm = 0;
        more = called = false;
        turn = last = first;
        need = 1;
        recent[0] = recent[1] = -1;
        cur = n / 2 * n + n / 2;
        sel = 1;
        phase = P_PLACE;
        if (bot[turn] < 0) clock(TURN_T);
    }

    // ---- the board ----
    /** The cell next to i towards d (0 right, 1 down, 2 left, 3 up), -1 off the board. */
    int nb(int i, int d) {
        int x = i % n, y = i / n;
        if (d == 0) return x + 1 < n ? i + 1 : -1;
        if (d == 1) return y + 1 < n ? i + n : -1;
        if (d == 2) return x > 0 ? i - 1 : -1;
        return y > 0 ? i - n : -1;
    }

    int md(int i, int j) {
        return Math.abs(i % n - j % n) + Math.abs(i / n - j / n);
    }

    private boolean open(int i) {
        return cell[i] == 0 && own[i] == 0;
    }

    /** How many colours still have a piece in hand. */
    int kinds() {
        int k = 0;
        for (int c = 1; c <= colors; c++) if (left[c] > 0) k++;
        return k;
    }

    private boolean allowed(int c) {
        return left[c] > 0 && c != firstColor;
    }

    private void rip(int c) {
        for (int i = 0; i < clen[c]; i++) own[cpath[c][i]] = 0;
        if (clen[c] > 0) dirty[c] = true;
        clen[c] = 0;
    }

    /** A piece of colour c goes on x. The certificate's path through x and c's own are torn up for the next search. */
    void put(int x, int c) {
        if (own[x] != 0) rip(own[x]);
        rip(c);
        cell[x] = c;
        at[2 * c + (at[2 * c] < 0 ? 0 : 1)] = x;
        left[c]--;
        dirty[c] = true;
        // A board that cannot be joined stays so: a piece only takes room away.
        if (verdict != NO) verdict = STALE;
        laid(x, c);
    }

    private void laid(int x, int c) {
        if (placed == 0) recent[1] = -1;
        recent[placed++] = x;
        firstColor = c;
    }

    /** The turn's pieces are down: the other seat moves, or with every piece down the last placer draws. */
    private void endTurn() {
        last = turn;
        moves++;
        if (kinds() == 0) {
            caller = 1 - last;
            startProof();
            return;
        }
        turn = 1 - turn;
        placed = firstColor = 0;
        need = Math.min(2, kinds());
        while (!allowed(sel)) sel = sel % colors + 1;
        time = full = 0;
        if (bot[turn] < 0) clock(TURN_T);
    }

    boolean canCall() {
        return phase == P_PLACE && placed == 0 && moves > 0;
    }

    private void call(int seat) {
        caller = seat;
        called = true;
        msg = M_CALLED;
        msgT = 30;
        sound(Sound.TOGGLE);
        startProof();
    }

    /** The last placer has to draw: the person by hand, a bot from its certificate or from a search (more = that job is open). */
    private void startProof() {
        prover = last;
        time = full = arm = 0;
        if (bot[prover] < 0) {
            phase = P_PROVE;
            showing = 2;
            clock(PROVE_T);
        } else if (verdict == YES) {
            startShow();
        } else {
            phase = P_SEEK;
            purpose = PROVE;
            stage = S_ASSESS;
            if (verdict == UNKNOWN) verdict = STALE; // the caller's budget ran out; the drawer has its own
            more = true;
        }
    }

    private void startShow() {
        phase = P_SHOW;
        showing = 1;
        shown = total = 0;
        for (int c = 1; c <= colors; c++) total += clen[c];
        wait = HOLD_T;
    }

    private void point(int seat, int reason) {
        pts[seat]++;
        winner = seat;
        why = reason;
        phase = P_REST;
        wait = REST_T;
        drawing = 0;
        time = full = 0;
        sound(seat == 0 ? Sound.GOOD : Sound.BAD);
    }

    // ---- the search ----
    /** The j-th direction to try from i for a path that has to end on to: towards it first, away from it last. */
    private int dirAt(int i, int to, int j) {
        int dx = to % n - i % n, dy = to / n - i / n;
        int px = dx >= 0 ? 0 : 2, py = dy >= 0 ? 1 : 3;
        boolean xFirst = Math.abs(dx) >= Math.abs(dy);
        return j == 0 ? (xFirst ? px : py) : j == 1 ? (xFirst ? py : px) : j == 2 ? (xFirst ? py : px) ^ 2 : (xFirst ? px : py) ^ 2;
    }

    /**
     * Whether colour c can still be joined at all as the cells stand: from its first piece
     * the open cells reached are enough for a path, and for a pair one of them touches the twin.
     */
    private boolean reach(int c) {
        int a = at[2 * c], b = left[c] == 0 ? at[2 * c + 1] : -1, want = b < 0 ? MIN - 1 : MIN - 2;
        int head = 0, tail = 0, size = 0;
        boolean saw = b < 0;
        stamp++;
        queue[tail++] = a;
        mark[a] = stamp;
        while (head < tail && !(saw && size >= want)) {
            int i = queue[head++];
            for (int d = 0; d < 4; d++) {
                int j = nb(i, d);
                if (j < 0 || mark[j] == stamp) continue;
                if (j == b) {
                    if (i != a) saw = true;
                    continue;
                }
                if (!open(j)) continue;
                mark[j] = stamp;
                queue[tail++] = j;
                size++;
            }
        }
        flood = tail;
        return saw && size >= want;
    }

    /** Whether laying a path on x shut in a piece next to it that is still to be routed (to = the twin being headed for). */
    private boolean shuts(int x, int to) {
        for (int d = 0; d < 4; d++) {
            int m = nb(x, d);
            if (m < 0 || m == to || cell[m] == 0 || own[m] != 0) continue;
            boolean way = false;
            for (int e = 0; e < 4 && !way; e++) {
                int f = nb(m, e);
                way = f >= 0 && open(f);
            }
            if (!way) return true;
        }
        return false;
    }

    /** Starts a search for the colours in todo[0..nt): pairs first, the far ones before the near, then the single pieces. */
    private void search(int limit) {
        for (int i = 1; i < nt; i++) {
            int c = todo[i], j = i;
            for (; j > 0 && rank(todo[j - 1]) < rank(c); j--) todo[j] = todo[j - 1];
            todo[j] = c;
        }
        for (int i = 0; i < nt; i++) {
            int c = todo[i];
            if (left[c] > 0) continue;
            int least = md(at[2 * c], at[2 * c + 1]) + 1;
            if (least < MIN) least = MIN + (MIN - least & 1);
            cap[c] = least + SLACK;
        }
        for (int c = 0; c <= MAXC; c++) blame[c] = 0;
        steps = 0;
        quota = limit;
        budget = Math.min(limit, FIRST);
        lcg = nt * 7919 + moves;
        capped = false;
        k = 0;
        result = RUN;
        start();
    }

    /** The search so far got nowhere: another go with the colours in another order, while the budget lasts. */
    private boolean again() {
        quota -= steps;
        if (quota <= 0 || nt < 2) return false;
        clear();
        for (int i = nt - 1; i > 0; i--) {
            lcg = lcg * 1103515245 + 12345;
            int j = (lcg >>> 16) % (i + 1), t = todo[i];
            todo[i] = todo[j];
            todo[j] = t;
        }
        // The colours that were cut off most go first: what is in their way is then found early.
        for (int i = 1; i < nt; i++) {
            int c = todo[i], j = i;
            for (; j > 0 && blame[todo[j - 1]] < blame[c]; j--) todo[j] = todo[j - 1];
            todo[j] = c;
        }
        for (int c = 0; c <= MAXC; c++) blame[c] = 0;
        capped = false;
        steps = 0;
        budget = Math.min(quota, AGAIN);
        k = 0;
        start();
        return true;
    }

    private int rank(int c) {
        return left[c] > 0 ? 0 : 1 + md(at[2 * c], at[2 * c + 1]);
    }

    /** Colour todo[k] starts from its first piece, once every colour from it on is seen to be joinable still (chk). */
    private void start() {
        int c = todo[k], a = at[2 * c];
        cpath[c][0] = a;
        clen[c] = 1;
        own[a] = c;
        nextd[c][0] = 0;
        chk = k;
    }

    /** One step of the search; returns what it cost. Ends by setting result to YES, NO or UNKNOWN. */
    private int step() {
        if (++steps > budget) {
            if (!again()) {
                clear();
                result = UNKNOWN;
            }
            return 1;
        }
        int c = todo[k];
        if (chk < nt) {
            if (reach(todo[chk])) {
                chk++;
            } else {
                blame[todo[chk]]++;
                nextd[c][0] = 4;
                chk = nt;
            }
            steps += flood / 8; // a flood is paid for by the cells it visits
            return 1 + flood / 8;
        }
        int len = clen[c], at0 = cpath[c][len - 1], b = left[c] == 0 ? at[2 * c + 1] : -1;
        int j = nextd[c][len - 1];
        if (j >= 4) { // nothing more from this cell: step back
            own[at0] = 0;
            clen[c] = len - 1;
            if (len > 1) return 1;
            if (k == 0) {
                if (!capped) {
                    clear();
                    result = NO;
                } else if (!again()) {
                    clear();
                    result = UNKNOWN;
                }
                return 1;
            }
            c = todo[--k]; // the colour before takes its next path
            if (left[c] == 0) own[at[2 * c + 1]] = 0;
            return 1;
        }
        nextd[c][len - 1] = (byte) (j + 1);
        int x = nb(at0, b < 0 ? len - 1 + j & 3 : dirAt(at0, b, j)); // a single piece's path coils: it turns at every cell
        if (x < 0) return 1;
        if (x == b) {
            if (len + 1 >= MIN) {
                own[b] = c;
                next();
            }
            return 1;
        }
        if (!open(x)) return 1;
        if (b >= 0 && len + 1 + md(x, b) > cap[c]) {
            capped = true;
            return 1;
        }
        cpath[c][len] = x;
        nextd[c][len] = 0;
        own[x] = c;
        clen[c] = len + 1;
        if (shuts(x, b)) {
            own[x] = 0;
            clen[c] = len;
        } else if (b < 0 && len + 1 == MIN) {
            nextd[c][len] = 4; // a longer path from a single piece only takes more room
            next();
        }
        return 1;
    }

    private void next() {
        if (++k < nt) {
            start();
            return;
        }
        for (int i = 0; i < nt; i++) {
            int c = todo[i];
            if (left[c] == 0) cpath[c][clen[c]++] = at[2 * c + 1];
            dirty[c] = false;
        }
        result = YES;
    }

    /** Takes the unfinished paths of the search off the board. */
    private void clear() {
        for (int i = 0; i < nt; i++) {
            int c = todo[i];
            for (int j = 0; j < clen[c]; j++) own[cpath[c][j]] = 0;
            clen[c] = 0;
            own[at[2 * c]] = 0;
            if (left[c] == 0) own[at[2 * c + 1]] = 0;
        }
    }

    /** For the checks: a search of the whole board as it stands, run to its end. Returns YES, NO or UNKNOWN. */
    int solve(int limit) {
        fullSearch(limit);
        while (result == RUN) spent += step();
        advance();
        return verdict;
    }

    /** Starts a search of the whole board from nothing, at most `limit` steps long. */
    private void fullSearch(int limit) {
        for (int i = 0; i < n * n; i++) own[i] = 0;
        nt = 0;
        for (int c = 1; c <= colors; c++) {
            clen[c] = 0;
            dirty[c] = false;
            if (at[2 * c] >= 0) todo[nt++] = c;
        }
        certOk = false;
        stage = S_FULL;
        if (nt == 0) result = YES;
        else search(limit);
    }

    // ---- the bot's job ----
    boolean think() {
        for (int work = 0; work < SLICE; ) {
            if (result == RUN) {
                int cost = step();
                work += cost;
                spent += cost;
            } else if (advance()) {
                return true;
            } else {
                work++;
            }
        }
        return false;
    }

    /** The job's next move when no search is running; true when the job is over. */
    private boolean advance() {
        int lvl = bot[purpose == PROVE ? last : turn];
        switch (stage) {
            case S_ASSESS:
                if (verdict != STALE) {
                    stage = S_DECIDE;
                } else if (!certOk && placed > 0) { // mid-turn there is no full search
                    verdict = UNKNOWN;
                    stage = S_DECIDE;
                } else if (certOk) {
                    nt = 0;
                    for (int c = 1; c <= colors; c++) if (dirty[c]) todo[nt++] = c;
                    stage = S_REPAIR;
                    if (nt == 0) result = YES;
                    else search(REPAIR);
                } else {
                    fullSearch(FULL[lvl]);
                }
                return false;
            case S_REPAIR:
                if (result == YES || placed > 0) { // mid-turn the repair is all the look it gets
                    verdict = result == YES ? YES : UNKNOWN;
                    stage = S_DECIDE;
                    result = 0;
                } else {
                    fullSearch(FULL[lvl]);
                }
                return false;
            case S_FULL:
                verdict = result;
                certOk = result == YES;
                result = 0;
                stage = S_DECIDE;
                return false;
            case S_DECIDE:
                if (purpose == PROVE) {
                    if (verdict == YES) startShow();
                    else point(caller, W_GAVE_UP);
                    return true;
                }
                if (placed > 0) {
                    stage = S_PICK;
                    return false;
                }
                if (moves > 0 && (verdict == NO || verdict == UNKNOWN && lvl > EASY)) {
                    call(turn);
                    return jobDone();
                }
                stage = S_PICK;
                tries = 0;
                return false;
            case S_PICK:
                if (placed == need) {
                    endTurn();
                    return jobDone();
                }
                if (lvl > EASY && verdict == STALE) { // its own unchecked piece is down: see what still holds before the next
                    stage = S_ASSESS;
                    return false;
                }
                boolean sure = lvl > EASY && verdict == YES;
                if (sure && tries < TRIES[lvl] && candidate(lvl)) {
                    tries++;
                } else if (sure && twin()) {
                    tries = 0;
                    return false;
                } else { // nothing it can vouch for: anywhere
                    int c = 1 + rnd.nextInt(colors), x = rnd.nextInt(n * n);
                    while (!allowed(c)) c = c % colors + 1;
                    while (cell[x] != 0) x = (x + 1) % (n * n);
                    put(x, c);
                    tries = 0;
                    return false;
                }
                // Lay it for now, keeping the colour's old path in case it has to come back.
                keepLen = clen[tryC];
                for (int i = 0; i < keepLen; i++) keep[i] = cpath[tryC][i];
                rip(tryC);
                cell[tryX] = tryC;
                at[2 * tryC + (at[2 * tryC] < 0 ? 0 : 1)] = tryX;
                left[tryC]--;
                todo[0] = tryC;
                nt = 1;
                stage = S_EVAL;
                search(REPAIR);
                return false;
            default: // S_EVAL
                if (result == YES) {
                    laid(tryX, tryC);
                    tries = 0;
                } else {
                    cell[tryX] = 0;
                    left[tryC]++;
                    at[2 * tryC + (left[tryC] == 2 ? 0 : 1)] = -1;
                    clen[tryC] = keepLen;
                    for (int i = 0; i < keepLen; i++) own[cpath[tryC][i] = keep[i]] = tryC;
                }
                dirty[tryC] = false;
                result = 0;
                stage = S_PICK;
                return false;
        }
    }

    /**
     * The placement that costs no room: a single piece's twin on the far end of the path the
     * certificate already gives it, which then is the pair's path. False if no colour has one.
     */
    private boolean twin() {
        for (int c = 1; c <= colors; c++) {
            if (left[c] != 1 || !allowed(c) || clen[c] != MIN) continue;
            int x = cpath[c][MIN - 1];
            cell[x] = c;
            at[2 * c + 1] = x;
            left[c] = 0;
            laid(x, c);
            return true;
        }
        return false;
    }

    /** The job ends here unless what just happened opened a bot's drawing job. */
    private boolean jobDone() {
        if (!more) return true;
        more = false;
        return false;
    }

    /**
     * A placement to try: a colour that may be laid on an empty cell no path runs through.
     * 어려움 draws four and takes the one that eats the most room: a twin far from its pair.
     */
    private boolean candidate(int lvl) {
        int best = -1;
        for (int t = lvl == HARD ? 4 : 1; t > 0; t--) {
            int c = 1 + rnd.nextInt(colors), x = -1;
            while (!allowed(c)) c = c % colors + 1;
            for (int i = 0; i < 8 && x < 0; i++) {
                int at0 = rnd.nextInt(n * n);
                if (open(at0)) x = at0;
            }
            if (x < 0) continue;
            int score = left[c] == 1 ? md(x, at[2 * c]) : 3;
            if (score > best) {
                best = score;
                tryX = x;
                tryC = c;
            }
        }
        return best >= 0;
    }

    // ---- the person's drawing ----
    /** How many colours are on the board, and how many of them the person has joined. */
    int onBoard() {
        int k = 0;
        for (int c = 1; c <= colors; c++) if (at[2 * c] >= 0) k++;
        return k;
    }

    int joined() {
        int k = 0;
        for (int c = 1; c <= colors; c++) if (fin[c]) k++;
        return k;
    }

    private void erase(int c) {
        for (int i = 0; i < mlen[c]; i++) mine[mpath[c][i]] = 0;
        mlen[c] = 0;
        fin[c] = false;
        if (drawing == c) drawing = 0;
    }

    private void refuse(int m) {
        msg = m;
        msgT = 15;
        sound(Sound.BAD);
    }

    private void finish(int c) {
        fin[c] = true;
        drawing = 0;
        sound(Sound.TOGGLE);
        if (joined() == onBoard()) point(prover, W_DRAWN);
    }

    /**
     * The path being drawn takes one step to x. Back onto the cell before is an undo. The twin
     * ends the path if that makes six cells or more; any other piece and any cell a path holds
     * (this path too) is refused.
     */
    boolean draw(int x) {
        int c = drawing, len = mlen[c];
        if (len > 1 && x == mpath[c][len - 2]) {
            undo();
            return true;
        }
        boolean twin = cell[x] == c && x != mpath[c][0];
        if (twin && len + 1 < MIN) {
            refuse(M_SHORT);
            return false;
        }
        if (!twin && cell[x] != 0 || mine[x] != 0) {
            refuse(M_BLOCKED);
            return false;
        }
        mpath[c][len] = x;
        mlen[c] = len + 1;
        mine[x] = c;
        cur = x;
        if (twin) finish(c);
        return true;
    }

    private void undo() {
        int c = drawing, len = mlen[c];
        mine[mpath[c][len - 1]] = 0;
        mlen[c] = len - 1;
        if (len == 1) drawing = 0;
        else cur = mpath[c][len - 2];
    }

    void key(int code, int act) {
        int d = act == RIGHT ? 0 : act == DOWN ? 1 : act == LEFT ? 2 : act == UP ? 3 : -1;
        // 불가능 and 포기 (0 or the left soft key) take two presses in a row: the first only arms it (ARM_T), any other key disarms.
        boolean big = code == '0' || act == SOFT, sure = big && arm > 0;
        arm = big && !sure && (phase == P_PROVE || canCall() && bot[turn] < 0) ? ARM_T : 0;
        if (phase == P_PROVE && bot[prover] < 0) {
            if (big) {
                if (sure) point(caller, W_GAVE_UP);
            } else if (code == '*') {
                if (drawing != 0) undo();
            } else if (d >= 0) {
                int x = nb(drawing != 0 ? mpath[drawing][mlen[drawing] - 1] : cur, d);
                if (x < 0) return;
                if (drawing != 0) draw(x);
                else cur = x;
            } else if (act == FIRE) {
                int c = drawing;
                if (c != 0) { // a single piece's path ends where the person says, once it is long enough
                    if (left[c] == 0) refuse(M_BLOCKED);
                    else if (mlen[c] < MIN) refuse(M_SHORT);
                    else finish(c);
                } else if (mine[cur] != 0) {
                    erase(mine[cur]);
                } else if (cell[cur] != 0) {
                    drawing = c = cell[cur];
                    mpath[c][0] = cur;
                    mlen[c] = 1;
                    mine[cur] = c;
                }
            }
            return;
        }
        if (phase != P_PLACE || bot[turn] >= 0) return;
        if (code == '0' || act == SOFT) {
            if (sure && canCall()) {
                call(turn);
                if (more) {
                    more = false;
                    busy = true;
                }
            }
        } else if (code == '*' || code == '#') {
            do sel = code == '#' ? sel % colors + 1 : (sel + colors - 2) % colors + 1;
            while (!allowed(sel));
        } else if (d >= 0) {
            int x = nb(cur, d);
            if (x >= 0) cur = x;
        } else if (act == FIRE) {
            if (cell[cur] != 0) {
                refuse(M_BLOCKED);
                return;
            }
            put(cur, sel);
            sound(Sound.MOVE);
            if (placed == need) personDone();
            else while (!allowed(sel)) sel = sel % colors + 1;
        }
    }

    private void personDone() {
        endTurn();
        if (more) {
            more = false;
            busy = true;
        }
        if (phase == P_PROVE) {
            msg = M_LAST;
            msgT = 30;
        }
    }

    void tick() {
        if (msgT > 0) msgT--;
        if (arm > 0) arm--;
        if (phase == P_PLACE) {
            if (bot[turn] >= 0) {
                purpose = TURN;
                stage = S_ASSESS;
                busy = true;
            } else if (timeUp()) { // out of time: what is left of the turn is laid anywhere
                while (placed < need) {
                    int c = 1 + rnd.nextInt(colors), x = rnd.nextInt(n * n);
                    while (!allowed(c)) c = c % colors + 1;
                    while (cell[x] != 0) x = (x + 1) % (n * n);
                    put(x, c);
                }
                personDone();
            }
        } else if (phase == P_SHOW) {
            if (shown < total) {
                shown++;
                if (shown % 3 == 0) sound(Sound.MOVE);
            } else if (--wait <= 0) {
                point(prover, W_DRAWN);
            }
        } else if (phase == P_PROVE) {
            if (timeUp()) point(caller, W_TIME);
        } else if (phase == P_REST && --wait <= 0) {
            if (pts[winner] == GOAL) {
                phase = P_END;
                over = true;
            } else {
                first = 1 - winner;
                board();
            }
        }
    }

    // ---- result ----
    String soft() {
        return phase == P_PROVE ? "포기" : canCall() && bot[turn] < 0 ? "불가능" : null;
    }

    String round() {
        return pts[0] + pts[1] + (phase < P_REST ? 1 : 0) + "판";
    }

    int place(int seat) {
        return pts[seat] >= pts[1 - seat] ? 1 : 2;
    }

    String note(int seat) {
        return pts[seat] + "점";
    }

    int score() {
        return pts[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    private static void piece(Graphics g, int c, int cx, int cy, int r, int lineH) {
        g.setColor(PAINT[c]);
        g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        g.setColor(c == 12 || c == 13 ? Ui.PAPER : Ui.INK); // the two deep colours carry a light number
        g.drawString("" + c, cx + 1, cy - lineH / 2, TC);
    }

    /** A path as a band through the middles of its first `len` cells; the board is `side` cells wide. */
    private static void band(Graphics g, int[] cells, int len, int color, int side, int x0, int y0, int cs) {
        int t = cs / 4 + 1;
        g.setColor(color);
        for (int i = 0; i < len; i++) {
            int x = x0 + cells[i] % side * cs + cs / 2, y = y0 + cells[i] / side * cs + cs / 2;
            if (i == 0) {
                g.fillRect(x - t / 2, y - t / 2, t, t);
                continue;
            }
            int px = x0 + cells[i - 1] % side * cs + cs / 2, py = y0 + cells[i - 1] / side * cs + cs / 2;
            g.fillRect(Math.min(x, px) - t / 2, Math.min(y, py) - t / 2, Math.abs(x - px) + t, Math.abs(y - py) + t);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int cs = n == 10 ? 21 : n == 8 ? 26 : 32, x0 = (w - n * cs) / 2, y0 = top + lineH + 8;
        boolean myTurn = phase == P_PLACE && bot[turn] < 0;
        for (int s = 0; s < P; s++) {
            if (phase == P_PLACE && s == turn || phase >= P_REST && s == winner) {
                g.setColor(phase >= P_REST ? Ui.GOOD_BG : Ui.RAISED);
                g.fillRoundRect(4 + s * 54, top, 50, lineH + 4, 8, 8);
            }
            face(g, s, 16 + s * 54, top + lineH / 2 + 2, 7);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, pts[s] + "점", 28 + s * 54, top + 2, TL);
        }
        g.setColor(Ui.SUB);
        if (myTurn) {
            g.drawString(left[sel] + "개  " + (placed + 1) + "/" + need, w - 8, top + 2, TR);
            piece(g, sel, w - 76, top + lineH / 2 + 2, 8, lineH);
        } else if (phase == P_PROVE || showing == 2) {
            g.drawString("이은 색 " + joined() + "/" + onBoard(), w - 8, top + 2, TR);
        }
        g.setColor(Ui.LINE);
        g.fillRoundRect(x0 - 3, y0 - 3, n * cs + 6, n * cs + 6, 8, 8);
        g.setColor(Ui.CARD);
        for (int i = 0; i < n * n; i++) g.fillRect(x0 + i % n * cs + 1, y0 + i / n * cs + 1, cs - 2, cs - 2);
        if (showing == 1) {
            int rest = shown;
            for (int c = 1; c <= colors && rest > 0; rest -= clen[c++]) band(g, cpath[c], Math.min(rest, clen[c]), PAINT[c], n, x0, y0, cs);
        } else if (showing == 2) {
            for (int c = 1; c <= colors; c++) band(g, mpath[c], mlen[c], PAINT[c], n, x0, y0, cs);
        }
        for (int i = 0; i < n * n; i++) {
            if (cell[i] == 0) continue;
            int cx = x0 + i % n * cs + cs / 2, cy = y0 + i / n * cs + cs / 2;
            if (phase == P_PLACE && (i == recent[0] || i == recent[1])) {
                g.setColor(Ui.TEXT);
                g.fillArc(cx - cs / 2 + 1, cy - cs / 2 + 1, cs - 2, cs - 2, 0, 360);
            }
            piece(g, cell[i], cx, cy, cs / 2 - 3, lineH);
        }
        if (myTurn || phase == P_PROVE) {
            int x = x0 + cur % n * cs, y = y0 + cur / n * cs;
            g.setColor(drawing != 0 ? PAINT[drawing] : Ui.TEXT);
            frame(g, x, y, cs, cs, 2);
            if (myTurn && cell[cur] == 0) {
                g.setColor(PAINT[sel]);
                g.fillArc(x + cs / 2 - 3, y + cs / 2 - 3, 7, 7, 0, 360);
            }
        }
        String s;
        int color = Ui.SUB;
        if (arm > 0) {
            s = phase == P_PROVE ? "한 번 더 누르면 포기해요" : "한 번 더 누르면 불가능이에요";
            color = WARN;
        } else if (msgT > 0 && msg == M_SHORT) {
            s = "여섯 칸보다 짧아요";
            color = BAD;
        } else if (msgT > 0 && msg == M_BLOCKED) {
            s = "거기는 못 가요";
            color = BAD;
        } else if (phase >= P_REST) {
            s = who(prover) + (why == W_DRAWN ? " 다 이었어요. " : why == W_TIME ? " 시간 안에 못 이었어요. " : " 못 이었어요. ") + seat(winner) + " 1점";
            color = winner == 0 ? GOOD : Ui.TEXT;
        } else if (phase == P_SHOW) {
            s = (called ? "불가능! " : "다 놓았어요. ") + who(prover) + " 길을 그려요";
            color = Ui.TEXT;
        } else if (phase == P_SEEK) {
            s = who(prover) + " 길을 찾고 있어요";
        } else if (phase == P_PROVE) {
            s = msgT > 0 && msg == M_CALLED ? who(caller) + " 불가능이라 했어요" : msgT > 0 && msg == M_LAST ? "다 놓았어요. 길을 그려요"
                : drawing == 0 ? "말에서 5 로 길을 시작해요" : left[drawing] == 0 ? "짝까지 이어요. * 되돌리기" : "여섯 칸부터 5, * 되돌리기";
            color = msgT > 0 ? Ui.TEXT : Ui.SUB;
        } else if (myTurn) {
            s = canCall() ? "5 놓기, * # 색, 0 불가능" : "5 놓기, * # 색 바꾸기";
        } else {
            s = who(turn) + " 놓을 자리를 찾아요";
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "색마다 말이 두 개예요", "차례마다 말을 놓아요", "판은 늘 모든 짝을", "이을 수 있어야 해요", "못 잇는 판을 만들면 져요"},
            {"길", "길은 가로세로로 이어요", "말과 다른 길은 못 지나요", "양끝까지 세어 여섯 칸 이상", "짝이 없는 말도 빈칸으로", "여섯 칸 길이 나야 해요"},
            {"불가능", "내 차례를 시작할 때", "불가능이라고 할 수 있어요", "그러면 마지막에 놓은 쪽이", "모든 길을 그려 보여요", "다 그리면 그쪽이 1점", "못 그리면 말한 쪽이 1점"},
            {"놓기", "첫 차례는 한 개", "다음부터는 색이 다른 두 개", "한 색만 남으면 한 개예요", "다 놓으면 마지막에 놓은 쪽이", "바로 길을 그려요", "3점을 먼저 얻으면 이겨요"},
            {"키와 시간", "2 4 6 8 로 움직여요", "* # 로 색을 바꾸고 5 로 놓아요", "0 을 두 번 누르면 불가능이에요", "길은 말에서 5 로 시작하고", "* 로 한 칸 되돌려요", "그리다가 0 두 번은 포기예요", "차례 40초, 길 그리기 3분"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        int cs = 24, x0 = cx - 60, y0 = y + 4;
        g.setColor(Ui.LINE);
        g.fillRoundRect(x0 - 3, y0 - 3, 5 * cs + 6, 3 * cs + 6, 8, 8);
        g.setColor(Ui.CARD);
        for (int i = 0; i < 15; i++) g.fillRect(x0 + i % 5 * cs + 1, y0 + i / 5 * cs + 1, cs - 2, cs - 2);
        band(g, EXAMPLE, EXAMPLE.length, PAINT[2], 5, x0, y0, cs);
        piece(g, 2, x0 + cs / 2, y0 + cs / 2, cs / 2 - 3, lineH);
        piece(g, 2, x0 + cs + cs / 2, y0 + 2 * cs + cs / 2, cs / 2 - 3, lineH);
        piece(g, 1, x0 + 3 * cs + cs / 2, y0 + 2 * cs + cs / 2, cs / 2 - 3, lineH);
        return 3 * cs + 12;
    }
}
