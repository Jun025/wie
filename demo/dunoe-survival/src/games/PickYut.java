/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 고르는 윷놀이 (G59): two against two on the 윷놀이 board (Yut.java). The person and a partner, a rival and its
 * partner; each has two pieces and two sticks, one that always shows its flat side (배) and one that always
 * shows its round side (등). Every turn all four put one stick down in secret, and how many flat sides there are
 * is the throw: two 개, three 걸, four 윷, none 모, and one alone is 뒷도, one step back. The piece of whoever's
 * turn it is moves (나, 맞수, 내 짝, 맞수 짝, round and round). Landing on the other side's pieces sends them
 * back to wait; one's own two pieces that meet go on together. 윷, 모 and a catch give no second throw. A step
 * back from the first station is 20 with the round made. Whoever of the person and the rival first brings both
 * pieces home wins: a partner's pieces only catch and stand in the way, so a partner going home ends nothing.
 *
 * Promises (Pact.java): once a turn the person may ask the partner 「배 내 줘요」 or 「등 내 줘요」. The partner
 * keeps its word (it is always 의리형) and takes the asking unless that stick makes it likelier that a piece of
 * its own is caught this turn. The rival asks its partner the same, and that the two agreed gets round.
 *
 * What the plan leaves open and is decided here: the table of flat sides to throws and the order of turns are
 * the plan's own; that pieces of one side may share a station but only one seat's own two go on together; that
 * a throw nobody can use (a step back with no piece on the board) is lost; and that the game stops after CAP
 * turns, when the one of the two with more pieces home, then with less way left, wins.
 *
 * The bots put their sticks down before the person does, from the board, the sticks of turns past and their own
 * promise only: never another seat's stick of this turn (../../test/PickYutCheck holds that). Every throw has a
 * worth to the side whose turn it is (worth[]: the best move it allows). 쉬움 puts down either. 보통 can be
 * read: on its side's turn it takes the others as likely to show flat as round and shows what is worth most,
 * and on the other side's turn it takes them to do just that and shows what makes the least of it. That is
 * five turns in six. One in six it looks a step further (normal()): on its side's turn it answers that answer
 * (none, where two would be met with none: a 모), and on the other side's turn it shows one flat side, which
 * turns such a 모 into a step back, unless a step back is not the worst of that for the side that moves. Each
 * of the two draws that for itself, so a side that does not ask may look further with one stick only, and none
 * and two that miss each other are one: a step back. (Before, 보통 only ever did what plain() says, and asking
 * was worth nothing to it: of 100 games between four 보통 the side that asked won 1 fewer and 4 more.) 어려움 takes
 * the other side to answer as well as it can: the two sides' flat sides, none to two each, are a game of their
 * own (who moves wants the worth high, the other low), and it draws its side's number from the mix that game
 * settles on (settle(): both sides answering each other's choices so far, sixty times over), so it cannot be
 * read. And it reads: once the other side has shown what 보통 would in three of its last four turns or more (of
 * eight at the most), it answers that. One of the two asks its partner for the stick that makes its side's
 * number three times in ten, seven in ten or always, by level. A move is the one that scores best: way gained,
 * pieces caught, pieces home, less whatever could land on it next.
 */

import javax.microedition.lcdui.Graphics;

final class PickYut extends Game implements Pact.Host {
    static final int P = 4, PIECES = 2, CAP = 100, ROUND = 0, FLAT = 1;
    /** The throw by how many of the four sticks show flat: steps on, 0 = one step back. */
    static final int[] STEPS = {5, 0, 2, 3, 4};
    static final String[] STICK = {"등", "배"}, SAYS = {"뒷도예요", "도예요", "개예요", "걸이에요", "윷이에요", "모예요"};
    static final int P_PLAN = 0, P_THROW = 1, P_SHOW = 2, P_MOVE = 3, P_REST = 4, P_END = 5;
    static final int THROW_T = 150, MOVE_T = 150, SHOW_T = 15, REST_T = 10;
    /** In a hundred, by level: how often a bot of the two asks its partner for a stick. */
    static final int[] ASKS = {30, 70, 100};
    /** How many times over the two sides answer each other in settle(). */
    static final int ROUNDS = 60;
    private static final int J_PLAN = 0, J_MOVE = 1;
    /** The slices of a turn's job: five of worth, four of risk, three of settle(), then the two who lead (J_LEADS), then the partners (J_PARTNERS). */
    static final int J_LEADS = 12, J_PARTNERS = 14;
    /** From each place, the fewest steps home. */
    static final int[] REMAIN = new int[Yut.OUT + 1];

    static {
        REMAIN[Yut.START] = 1;
        for (int s = 19; s >= 11; s--) REMAIN[s] = REMAIN[s + 1] + 1;
        REMAIN[29] = 2;
        REMAIN[28] = 3;
        REMAIN[25] = REMAIN[15] + 1;
        REMAIN[24] = REMAIN[25] + 1;
        REMAIN[Yut.CENTRE] = 4;
        REMAIN[27] = 5;
        REMAIN[26] = 6;
        REMAIN[22] = 5;
        REMAIN[21] = 6;
        REMAIN[10] = 7;
        for (int s = 9; s >= 6; s--) REMAIN[s] = REMAIN[s + 1] + 1;
        REMAIN[5] = 7;
        for (int s = 4; s >= 0; s--) REMAIN[s] = REMAIN[s + 1] + 1;
    }

    final Pact pact = new Pact(this, this, P);
    /** By seat and piece: the way it has come (Yut.move). */
    final int[][][] way = new int[P][PIECES][Yut.WAY];
    final int[][] len = new int[P][PIECES];
    /** This turn by seat: the stick put down (-1 = not yet), and the promise it was asked for one (-1 = none). */
    final int[] pick = new int[P], asked = new int[P];
    /** This turn: how often each side would show none, one or two flat sides if both answered each other as well as they could (0 the side that moves, 1 the other). */
    final int[][] mix = new int[2][3];
    /** What everyone has seen, by side (0 the person's, 1 the rival's): how many turns, and whether in each of the last ones (the latest the lowest bit) it showed what plain() said. */
    final int[] seen = new int[2], trace = new int[2];
    /** This turn: what each throw (by flat sides) is worth to the side that moves, and by partner and stick how many of the eight ways the others may throw let a piece of its be caught. */
    final int[] worth = new int[5];
    final int[][] risk = new int[2][2];
    /** The moves the throw allows: which piece, and whether it turns in. */
    final int[] optPiece = new int[4];
    final boolean[] optTurn = new boolean[4];
    int nopt, sel;
    /** The last move, for the board: where it began and the stations it passed. */
    final int[] trail = new int[Yut.WAY];
    int ntrail;
    int phase, turn, mover, wait, cur, job, jobAt, steps, flatsNow, winner;
    String news;
    /** For the checks: a bot of the two that never asks its partner. Not a round's state: begin() leaves it. */
    final boolean[] mute = new boolean[2];

    int id() {
        return 59;
    }

    int tags() {
        return tags(SPACE, 0, BUNDLE2);
    }

    String name() {
        return "고르는 윷놀이";
    }

    int seats() {
        return P;
    }

    /** A stick standing with its top at y: flat side (light, marked), round side (wood), or face down. */
    static void stick(Graphics g, int cx, int y, int side) {
        g.setColor(side < 0 ? Ui.RAISED : side == FLAT ? Ui.PAPER : Ui.WOOD);
        g.fillRoundRect(cx - 7, y, 15, 30, 8, 8);
        g.setColor(side < 0 ? Ui.SUB : Ui.INK);
        g.drawString(side < 0 ? "?" : STICK[side], cx, y + 9, TC);
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.PAPER);
        g.fillRoundRect(cx - 9, cy - 9, 5, 18, 4, 4);
        g.fillRoundRect(cx - 3, cy - 9, 5, 18, 4, 4);
        g.setColor(Ui.WOOD);
        g.fillRoundRect(cx + 3, cy - 9, 5, 18, 4, 4);
        g.setColor(Ui.KIND[SPACE - 1]);
        g.fillArc(cx + 4, cy + 3, 8, 8, 0, 360);
    }

    void begin() {
        pact.begin();
        pact.temper[2] = pact.temper[3] = Pact.LOYAL; // a partner keeps its word
        for (int s = 0; s < P; s++) {
            len[s][0] = len[s][1] = 0;
            pick[s] = asked[s] = -1;
        }
        seen[0] = seen[1] = trace[0] = trace[1] = 0;
        turn = nopt = sel = ntrail = steps = flatsNow = 0;
        winner = -1;
        news = null;
        cur = FLAT;
        startTurn();
    }

    static int team(int s) {
        return s & 1;
    }

    int at(int s, int i) {
        return Yut.where(way[s][i], len[s][i]);
    }

    static boolean on(int a) {
        return a >= 1 && a <= Yut.LAST;
    }

    /** Whether the seat's two pieces go on together. */
    boolean stacked(int s) {
        return on(at(s, 0)) && at(s, 0) == at(s, 1);
    }

    int home(int s) {
        return (at(s, 0) == Yut.OUT ? 1 : 0) + (at(s, 1) == Yut.OUT ? 1 : 0);
    }

    private void startTurn() {
        mover = turn % P;
        pact.phase(1);
        for (int s = 0; s < P; s++) pick[s] = asked[s] = -1;
        phase = P_PLAN;
        job = J_PLAN;
        jobAt = 0;
        busy = true;
        time = full = 0;
    }

    // ---- moves ----
    /** Where piece {@code i} of seat {@code s} would stand after a throw of {@code st}. */
    int landing(int s, int i, int st, boolean t) {
        return st > 0 ? Yut.land(at(s, i), st, t) : Yut.back(way[s][i], len[s][i]);
    }

    /** The moves a throw of {@code st} allows seat {@code s}, into optPiece and optTurn: how many. Two pieces that go together, or both wait, are one move. */
    int options(int s, int st) {
        int n = 0;
        for (int i = 0; i < PIECES; i++) {
            int a = at(s, i);
            if (a == Yut.OUT || i == 1 && a == at(s, 0) || st == 0 && a == Yut.WAIT) continue;
            for (int t = 0; t < (st > 0 && Yut.forks(a) ? 2 : 1); t++) {
                optPiece[n] = i;
                optTurn[n++] = t == 1;
            }
        }
        return n;
    }

    /** Whether something of seat {@code e} could land on station {@code l} with a throw of two to five. */
    private boolean reaches(int e, int l) {
        for (int j = 0; j < PIECES; j++) {
            int b = at(e, j);
            if (b == Yut.OUT) continue;
            for (int k = 2; k <= 5; k++) if (Yut.land(b, k, false) == l || Yut.forks(b) && Yut.land(b, k, true) == l) return true;
        }
        return false;
    }

    /**
     * What a move is worth to the side that makes it. One of the two who play for the win counts way gained, pieces
     * home and pieces caught four times over; a partner's piece is there to catch and to stand near what it can catch.
     */
    int score(int s, int i, int st, boolean t) {
        int a = at(s, i), l = landing(s, i, st, t), g = stacked(s) ? 2 : 1;
        boolean lead = s < 2;
        int v = (REMAIN[a] - REMAIN[l]) * g * (lead ? 4 : 1);
        if (l == Yut.OUT) return v + (lead ? 30 * g : -10 * g);
        if (!on(l)) return v;
        for (int e = 1 - team(s); e < P; e += 2) {
            for (int j = 0; j < PIECES; j++) if (at(e, j) == l) v += (REMAIN[Yut.WAIT] - REMAIN[l] + 6) * (e < 2 ? 4 : 1);
            if (reaches(e, l)) v -= g * (lead ? 5 : 1);
        }
        if (lead && !stacked(s) && at(s, 1 - i) == l) v += 6;
        if (!lead) {
            int foe = 1 - team(s);
            for (int j = 0; j < PIECES; j++) {
                int b = at(foe, j);
                if (!on(b)) continue;
                for (int k = 2; k <= 5; k++) {
                    if (Yut.land(l, k, false) != b && !(Yut.forks(l) && Yut.land(l, k, true) == b)) continue;
                    v += 3;
                    break;
                }
            }
        }
        return v;
    }

    /** The best of the moves options() has just listed for seat {@code s}: its place in the list. */
    private int best(int s, int st, int n) {
        int b = 0, bv = 0;
        for (int o = 0; o < n; o++) {
            int v = score(s, optPiece[o], st, optTurn[o]);
            if (o == 0 || v > bv) {
                b = o;
                bv = v;
            }
        }
        return b;
    }

    /** Seat {@code s} moves piece {@code i} (and the one it carries) by a throw of {@code st}. */
    void move(int s, int i, int st, boolean t) {
        boolean both = stacked(s);
        int from = at(s, i), l0 = len[s][i];
        len[s][i] = Yut.move(way[s][i], l0, st, t);
        int l = at(s, i);
        ntrail = 0;
        trail[ntrail++] = from;
        if (st > 0) for (int k = l0; k < len[s][i] && ntrail < Yut.WAY; k++) trail[ntrail++] = way[s][i][k];
        else trail[ntrail++] = l;
        if (both) {
            System.arraycopy(way[s][i], 0, way[s][1 - i], 0, len[s][i]);
            len[s][1 - i] = len[s][i];
        }
        String did = l == Yut.OUT ? " 말을 집에 들였어요" : " 말을 옮겼어요";
        if (on(l)) {
            for (int e = 1 - team(s); e < P; e += 2) {
                for (int j = 0; j < PIECES; j++) {
                    if (at(e, j) != l) continue;
                    len[e][j] = 0;
                    did = e == 0 ? " 내 말을 잡았어요" : " " + seat(e) + "의 말을 잡았어요";
                }
            }
        }
        news = who(s) + did;
        sound(l == Yut.OUT ? Sound.GOOD : Sound.MOVE);
        rest();
    }

    private void rest() {
        phase = P_REST;
        wait = REST_T;
        time = full = 0;
        busy = false;
    }

    /** How the two who play for the win stand: pieces home first, then the way left. */
    int standing(int d) {
        return home(d) * 100 - REMAIN[at(d, 0)] - REMAIN[at(d, 1)];
    }

    private void next() {
        if (home(0) == PIECES || home(1) == PIECES || turn + 1 >= CAP) {
            winner = home(0) == PIECES ? 0 : home(1) == PIECES ? 1 : standing(0) > standing(1) ? 0 : standing(1) > standing(0) ? 1 : -1;
            phase = P_END;
            over = true;
            return;
        }
        turn++;
        startTurn();
    }

    // ---- the sticks ----
    /**
     * The game within a turn: the side that moves shows s flat sides and the other t, and the throw of s + t is worth
     * worth[s + t] to the side that moves. Both sides answer what the other has chosen so far, ROUNDS times over (a
     * third of them a call: three slices of the turn's job); how often each number was chosen is the mix a side that
     * cannot be read draws from.
     */
    void settle(boolean first) {
        for (int k = 0; k < 3 && first; k++) mix[0][k] = mix[1][k] = 1;
        for (int n = 0; n < ROUNDS / 3; n++) {
            int bs = 0, bt = 0, vs = 0, vt = 0;
            for (int k = 0; k < 3; k++) {
                int a = 0, b = 0;
                for (int o = 0; o < 3; o++) {
                    a += mix[1][o] * worth[k + o];
                    b += mix[0][o] * worth[o + k];
                }
                if (k == 0 || a > vs) {
                    vs = a;
                    bs = k;
                }
                if (k == 0 || b < vt) {
                    vt = b;
                    bt = k;
                }
            }
            mix[0][bs]++;
            mix[1][bt]++;
        }
    }

    /**
     * What a side that can be read shows. The side that moves (0) takes the other as likely to show flat as round
     * (none, one, two in 1 : 2 : 1) and shows what is worth most; the other side (1) takes the first to do just that,
     * and shows what makes the least of it.
     */
    int plain(int side) {
        int best = 0, bv = 0;
        for (int k = 0; k < 3; k++) {
            int v = worth[k] + 2 * worth[k + 1] + worth[k + 2];
            if (k == 0 || v > bv) {
                bv = v;
                best = k;
            }
        }
        if (side == 0) return best;
        int least = 0;
        for (int k = 1; k < 3; k++) if (worth[best + k] < worth[best + least]) least = k;
        return least;
    }

    /** Whether side {@code tm} can be read: of its last eight turns (four at the least), three in four showed what plain() said. */
    boolean readable(int tm) {
        int n = Math.min(seen[tm], 8), hit = 0;
        for (int k = 0; k < n; k++) hit += trace[tm] >> k & 1;
        return n >= 4 && 4 * hit >= 3 * n;
    }

    /**
     * What 보통 shows between its two: five times in six what plain() says. One time in six ({@code r} is drawn by the
     * seat for itself) it looks a step further: the side that moves answers what plain() says of the other side, and
     * the other side shows one flat side, a step back where the first went for 모. It does so only where that step
     * back is the least of what none can come to (모 with none, a step back with one, 개 with two): a piece on the
     * first station would make a round of it.
     */
    int normal(int side, int r) {
        if (r / 800 % 6 != 0) return plain(side);
        if (side == 0) return answer(0);
        return worth[1] <= worth[0] && worth[1] <= worth[2] ? 1 : plain(1);
    }

    /** What a side should show against a side that can be read: the best answer to what plain() says of it. */
    private int answer(int side) {
        int p = plain(1 - side), best = 0, bv = 0;
        for (int k = 0; k < 3; k++) {
            int v = side == 0 ? worth[k + p] : -worth[k + p];
            if (k == 0 || v > bv) {
                bv = v;
                best = k;
            }
        }
        return best;
    }

    /** How many flat sides seat {@code x}'s side should show between its two, as its level reckons: {@code r} is drawn for it. */
    int sideSum(int x, int r) {
        int side = team(x) == team(mover) ? 0 : 1;
        if (bot[x] <= EASY) return (r & 1) + (r >> 1 & 1);
        if (bot[x] == NORMAL) return normal(side, r);
        if (readable(1 - team(x))) return answer(side);
        int at = r % (ROUNDS + 3), k = 0;
        while (at >= mix[side][k]) at -= mix[side][k++];
        return k;
    }

    /**
     * The stick seat {@code x} puts down with no promise to go by: its share of what its side should show. Two flat
     * sides or none are sure; one is a guess at which of the two shows it, and may come out none or two.
     */
    int stickOf(int x, int r) {
        int side = team(x) == team(mover) ? 0 : 1;
        if (bot[x] <= EASY) return r & 1;
        if (bot[x] == HARD && !readable(1 - team(x))) return r % (2 * (ROUNDS + 3)) < mix[side][1] + 2 * mix[side][2] ? FLAT : ROUND;
        int k = bot[x] == HARD ? answer(side) : normal(side, r);
        return k == 1 ? r & 1 : k / 2;
    }

    /** One of the two, played by a bot, asks its partner for the stick that makes its side's number with its own, and puts its own down. */
    private void lead(int d, int r) {
        int sum = sideSum(d, r), mine = sum == 2 || sum == 1 && (r >> 2 & 1) == 1 ? FLAT : ROUND;
        if (!mute[d] && r / 8 % 100 < ASKS[bot[d]] && pact.ask(d, d + 2, Pact.offer(Pact.TOGETHER, sum - mine, 0)) == Pact.YES) pick[d] = mine;
        else pick[d] = stickOf(d, r);
    }

    private void reveal() {
        flatsNow = 0;
        for (int s = 0; s < P; s++) {
            flatsNow += pick[s];
            if (asked[s] >= 0) pact.settle(asked[s], true, pick[s] == Pact.a(pact.offer[asked[s]]));
        }
        for (int tm = 0; tm < 2; tm++) {
            trace[tm] = (trace[tm] << 1 | (pick[tm] + pick[tm + 2] == plain(tm == team(mover) ? 0 : 1) ? 1 : 0)) & 255;
            seen[tm]++;
        }
        steps = STEPS[flatsNow];
        phase = P_SHOW;
        wait = SHOW_T;
        time = full = 0;
        busy = false;
        sound(Sound.TOGGLE);
    }

    boolean think() {
        if (job == J_MOVE) { // the throw is known: the moves it allows, and the one a bot takes
            nopt = options(mover, steps);
            if (nopt == 0) {
                news = "움직일 말이 없어요";
                ntrail = 0;
                rest();
                return true;
            }
            int r = rnd.nextInt(1000);
            sel = bot[mover] == EASY ? r % nopt : best(mover, steps, nopt);
            if (bot[mover] < 0 && nopt > 1) {
                phase = P_MOVE;
                clock(MOVE_T);
                return true;
            }
            move(mover, optPiece[sel], steps, optTurn[sel]);
            return true;
        }
        int at = jobAt++;
        if (at < 5) { // what each throw would be worth to the side that moves
            int st = STEPS[at], n = options(mover, st), b = n == 0 ? 0 : best(mover, st, n);
            worth[at] = n == 0 ? 0 : score(mover, optPiece[b], st, optTurn[b]);
        } else if (at < 9) { // by partner and stick: in how many of the others' eight throws a piece of its can be caught
            int q = at - 5 >> 1, b = at - 5 & 1;
            risk[q][b] = 0;
            for (int m = 0; m < 8 && team(mover) != q; m++) {
                int st = STEPS[b + (m & 1) + (m >> 1 & 1) + (m >> 2)], n = options(mover, st);
                boolean hit = false;
                for (int o = 0; o < n && !hit; o++) {
                    int l = landing(mover, optPiece[o], st, optTurn[o]);
                    hit = on(l) && (at(q + 2, 0) == l || at(q + 2, 1) == l);
                }
                if (hit) risk[q][b]++;
            }
        } else if (at < J_LEADS) {
            settle(at == 9);
        } else if (at < J_PARTNERS) { // the rival, then the person's seat when a bot plays it
            int d = J_PARTNERS - 1 - at, r = rnd.nextInt(100800);
            if (bot[d] >= 0) lead(d, r);
        } else { // the partners that were not asked, or said no
            int s = J_PARTNERS + 3 - at, r = rnd.nextInt(100800);
            if (pick[s] < 0) pick[s] = stickOf(s, r);
            if (s == 2) {
                if (bot[0] >= 0) {
                    reveal();
                } else {
                    phase = P_THROW;
                    clock(THROW_T);
                }
                return true;
            }
        }
        return false;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_THROW) {
            if (pact.key(code, act)) return;
            if (act == LEFT || act == RIGHT) {
                cur = 1 - cur;
            } else if (act == FIRE || code == '#') {
                pick[0] = cur;
                reveal();
            }
        } else if (phase == P_MOVE) {
            if (act == UP || act == DOWN) { // the other piece, its first way
                for (int o = 0; o < nopt; o++) {
                    if (optPiece[o] == optPiece[sel]) continue;
                    sel = o;
                    break;
                }
            } else if (act == LEFT || act == RIGHT) { // the same piece, its other way
                for (int o = 0; o < nopt; o++) if (o != sel && optPiece[o] == optPiece[sel]) {
                    sel = o;
                    break;
                }
            } else if (act == FIRE || code == '#') {
                move(0, optPiece[sel], steps, optTurn[sel]);
            }
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_THROW) {
            if (timeUp()) { // out of time: the stick under the cursor
                pick[0] = cur;
                reveal();
            }
        } else if (phase == P_SHOW) {
            if (--wait == 0) {
                job = J_MOVE;
                busy = true;
            }
        } else if (phase == P_MOVE) {
            if (timeUp()) move(0, optPiece[sel], steps, optTurn[sel]); // out of time: the move a bot would make
        } else if (phase == P_REST && --wait == 0) {
            next();
        }
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (from > 1 || to != from + 2 || asked[to] >= 0 || phase != (pact.person(from) ? P_THROW : P_PLAN)) return 0;
        out[0] = Pact.offer(Pact.TOGETHER, FLAT, 0);
        out[1] = Pact.offer(Pact.TOGETHER, ROUND, 0);
        return 2;
    }

    /** A partner loses by a stick that makes it likelier a piece of its own is caught this turn, and by nothing else. */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (asker || seat < 2 || !keep) return 0;
        int b = Pact.a(offer);
        return risk[seat - 2][b] > risk[seat - 2][1 - b] ? -20 : 0;
    }

    public void apply(int p) {
        int t = pact.to[p], b = Pact.a(pact.offer[p]);
        asked[t] = p;
        pick[t] = pact.keeps(p, t) ? b : 1 - b;
    }

    public String say(int offer, int told) {
        return STICK[Pact.a(offer)] + " 내 줘요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    public void rumour(String text) {
        news = text;
    }

    // ---- result ----
    String round() {
        return Math.min(turn + 1, CAP) + "/" + CAP;
    }

    int place(int seat) {
        return winner >= 0 && winner != team(seat) ? 2 : 1;
    }

    String note(int seat) {
        if (seat < 2) return "집에 든 말 " + home(seat) + "개";
        return "받은 부탁 " + pact.kept[seat] + "번";
    }

    int score() {
        return home(0) * 1000 + (winner == 0 ? 500 - turn : 0);
    }

    String scoreText(int v) {
        return "말 " + v / 1000 + "개" + (v % 1000 > 0 ? " " + (501 - v % 1000) + "차례" : "");
    }

    // ---- painting ----
    static final int[] TINT = {Ui.ACCENT, Ui.HUE[1], Ui.HUE[5], Ui.HUE[6]};

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, throwing = me && phase == P_THROW && !pact.talking(), moving = me && phase == P_MOVE;
        int cx = w / 2, cy = top + 90, r = 84;
        Yut.board(g, cx, cy, r);
        // the last move: the stations it passed, and where it ended
        for (int k = 0; k < ntrail && phase != P_THROW && phase != P_PLAN; k++) {
            int s = trail[k];
            if (!on(s)) continue;
            g.setColor(k == ntrail - 1 ? Ui.TRAIL_END : Ui.TRAIL);
            g.fillArc(Yut.x(s, cx, r) - 9, Yut.y(s, cy, r) - 9, 19, 19, 0, 360);
        }
        if (moving) { // where the chosen move would end
            int l = landing(0, optPiece[sel], steps, optTurn[sel]);
            if (on(l)) {
                g.setColor(Ui.ACCENT_LIP);
                g.fillArc(Yut.x(l, cx, r) - 10, Yut.y(l, cy, r) - 10, 21, 21, 0, 360);
            }
        }
        // the pieces on the board: a seat's own two together show 2; the two who play for the win carry a dot
        for (int s = 0; s < P; s++) {
            for (int i = 0; i < PIECES; i++) {
                int a = at(s, i);
                if (!on(a) || i == 1 && stacked(s)) continue;
                int x = Yut.x(a, cx, r) + (s >= 2 ? 5 : 0), y = Yut.y(a, cy, r) - (s >= 2 ? 5 : 0), n = stacked(s) ? 2 : 1;
                Yut.piece(g, x, y, TINT[s], n);
                if (s < 2 && n == 1) {
                    g.setColor(Ui.INK);
                    g.fillRect(x - 1, y - 1, 3, 3);
                }
                if (moving && s == 0 && i == optPiece[sel]) {
                    g.setColor(Ui.TEXT);
                    g.drawArc(x - 9, y - 9, 18, 18, 0, 360);
                }
            }
        }
        // the four corners: who sits there, the pieces that wait, the pieces home
        for (int s = 0; s < P; s++) {
            boolean left = team(s) == 0, low = s < 2;
            int x = left ? 4 : w - 4, y = low ? top + 152 : top + 2, dir = left ? 1 : -1;
            face(g, s, x + dir * 8, y + 7, 7);
            g.setColor(s == mover && phase != P_END ? Ui.ACCENT : Ui.TEXT);
            if (s == 0) Arcade.bold(g, seat(s), x + dir * 19, y + 1, left ? TL : TR);
            else g.drawString(seat(s), x + dir * 19, y + 1, left ? TL : TR);
            g.setColor(TINT[s]); // the colour of its pieces, also when none of them waits
            g.fillRect(left ? x + 19 : x - 31, y + 13, 12, 3);
            int px = x + dir * 6;
            for (int i = 0; i < PIECES; i++) {
                if (at(s, i) != Yut.WAIT) continue;
                g.setColor(TINT[s]);
                g.fillArc(px - 4, y + 18, 9, 9, 0, 360);
                px += dir * 11;
            }
            g.setColor(Ui.SUB);
            g.drawString("집 " + home(s), left ? 30 : w - 30, y + 16, left ? TL : TR);
        }
        // the four sticks, and the throw they make
        int sy = top + 186;
        boolean open = phase >= P_SHOW;
        for (int s = 0; s < P; s++) {
            int x = 34 + s * 34;
            int side = open ? pick[s] : s == 0 && me ? (phase == P_THROW ? cur : -1) : asked[s] >= 0 && s == 2 && me ? Pact.a(pact.offer[asked[s]]) : -1;
            if (throwing && s == 0) Ui.pill(g, x - 11, sy - 4, 23, 38, Ui.ACCENT);
            stick(g, x, sy, side);
            face(g, s, x, sy + 38, 5);
        }
        if (open) {
            g.setColor(Ui.TEXT);
            Arcade.large(g, Yut.NAME[steps], 196, sy + 2, TC);
            g.setColor(Ui.SUB);
            g.drawString("배 " + flatsNow + "개", 196, sy + 22, TC);
        } else if (me) {
            g.setColor(Ui.SUB);
            g.drawString("말 걸기", 196, sy + 4, TC);
            g.drawString(pact.talks + "번", 196, sy + 18, TC);
        }
        String s;
        int color = Ui.SUB;
        if (throwing) {
            s = "4 6 가락  5 내기  * 말 걸기";
            color = Ui.ACCENT;
        } else if (moving) {
            s = "2 8 말  4 6 길  5 가기";
            color = Ui.ACCENT;
        } else if (phase == P_SHOW) {
            s = SAYS[steps];
            color = Ui.TEXT;
        } else if (phase == P_END) {
            s = winner < 0 ? "비겼어요" : winner == 0 ? "우리 편이 이겼어요" : "맞수 편이 이겼어요";
            color = winner == 0 ? GOOD : winner == 1 ? BAD : Ui.TEXT;
        } else if (phase == P_REST && news != null) {
            s = news;
            color = Ui.TEXT;
        } else {
            s = news != null && phase == P_THROW ? news : "가락을 고르고 있어요";
        }
        status(g, s, w, bottom, color);
        pact.paint(g, top, bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "둘씩 편을 먹고 윷놀이를 해요", "나와 맞수 가운데 말 둘을", "먼저 집에 들인 쪽이 이겨요", "짝의 말은 잡거나 막는 데만 써요", "차례는 나, 맞수, 내 짝,", "맞수 짝 순서로 돌아요"},
            {"가락 고르기", "저마다 가락이 둘이에요", "하나는 늘 배, 하나는 늘 등이에요", "차례마다 넷이 몰래 하나씩 내요", "배가 몇 개인지로 끗수가 정해지고", "차례인 사람의 말이 가요"},
            {"끗수", "배 둘은 개, 셋은 걸, 넷은 윷이에요", "배가 하나도 없으면 모예요", "배가 하나면 뒷도예요", "뒷도는 뒤로 한 칸 가요", "윷이나 모가 나와도 한 번만 가요"},
            {"윷판", "모퉁이나 가운데에서 출발하면", "지름길로 꺾을 수 있어요", "상대 말이 있는 자리에 서면 잡아요", "잡힌 말은 처음부터 다시 가요", "내 말끼리 만나면 업고 같이 가요", "첫 자리에서 뒷도면 한 바퀴예요"},
            {"말 걸기", "차례마다 한 번 짝에게", "배나 등을 내 달라고 할 수 있어요", "짝은 거의 들어주지만", "제 말이 잡힐 것 같으면 거절해요", "맞수도 제 짝에게 부탁해요"},
            {"키와 시간", "4 6 가락, 5 내기, * 말 걸기", "내 차례에는 2 8 로 말을 고르고", "갈림길에서 4 6 으로 길을 골라요", "가락과 말 고르기는 15초씩이에요", "백 차례 안에 못 끝내면", "집에 든 말과 남은 길로 가려요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 2) return 0;
        for (int i = 0; i < 4; i++) stick(g, cx - 51 + i * 22, y + 2, i < 3 ? FLAT : ROUND);
        g.setColor(Ui.TEXT);
        Arcade.large(g, "걸", cx + 52, y + 8, TC);
        return 36;
    }
}
