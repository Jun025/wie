/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 백 칸 오르기 (G53), three against three: the person and two bots on one side, three bots on the other. A board
 * of squares 1 ~ 100 with ten ways (통로) on it: a piece that stops where a way is boarded is carried to the
 * square the way leads to, five of them up and five down. Each side has one piece, both starting on square 1.
 *
 * Setting up: the three of the person's side take turns laying their ten marks (표식) each, the first two worth
 * 2 points and the other eight 1. A mark does not go where a way is boarded, where a mark already lies, or on
 * the first or the last square; it may lie where a way ends.
 *
 * A turn: every seat presses 쉬기 (0) or 가기 (1) in secret, and each side's piece advances by as many squares
 * as its three pressed 가기. Only the two counts are ever shown, never who pressed what. A piece that stops where
 * a way is boarded rides it. Then whichever piece has moved and stands on a mark, of either side, gives the
 * mark's owner its points: on the square it ended on only, and again every time. The round is over when a piece
 * reaches or passes 100 (or after 150 turns). Places are settled among the person's own three by their points;
 * the other side has no marks and no points and comes after them.
 *
 * The board is laid by a generator from the round's seed: ten boarding squares no two of which are neighbours
 * and none of which is where another way ends, so no ride leads into a second one, and from any square one of
 * the next two is free of a way: 100 can always be reached (../../test/HundredClimbCheck holds it over seeds).
 * Before the marks are laid a walk over the board is reckoned (how often a piece stepping one to three squares
 * comes to stop on each square, DP_STEPS slices of think()): that is the 추천 자리 of the * key, where the clock
 * lays a mark for the person, and what the bots lay by.
 *
 * The bots read the board, the marks, the two pieces and their level; never what another seat pressed.
 * 쉬움 lays its marks anywhere and presses 가기 two times in three. On the person's side 보통 lays on one of the five best
 * squares and presses whichever of its two keys more often ends on a mark of its own, taking its two partners
 * for a coin each; 어려움 lays on the best square, reckons what each partner would wish for by that same rule,
 * and counts a partner's points against its own, since the places are among the three. The other side moves as
 * one: it settles on the advance that takes its piece furthest (어려움: but away from the marks) and the first
 * so many of its three press 가기.
 *
 * What differs from the plan (세부기획 문서의 G53 절):
 * - The keys. The plan's 0 and 1 are 4 (쉬기) and 6 (가기) here, with 5 or * to settle: 0 and # are the table's
 *   (# the points so far, 0 its list of rumours, which here is who was given points). A mark is laid with a cursor (2 4 6 8, then 5), not by
 *   typing the square's number, for the same reason.
 * - The board keeps the plan's 22 px squares, so the table's seat strip (80 px) is not drawn: the six seats are
 *   one row under the board, each with the card it has handed in and, on the person's side, its points. The
 *   table still keeps the seats' lines, the points board (#) and the list of points given (0).
 * - Left open by the plan and settled here: a turn in which a side's piece does not move gives nobody points
 *   for the mark it stands on; one mark a square; none on squares 1 and 100; the first two marks a seat lays are
 *   its 2s; who lays first is drawn from the seed; 20 s to lay a mark (then the best free square is taken) and
 *   10 s to press (then the key last chosen); the other side takes place 4, all three; 150 turns at the most.
 */

import java.util.Random;
import javax.microedition.lcdui.Graphics;

final class HundredClimb extends Game {
    static final int P = 6, SIDE = 3, GOAL = 100, WAYS = 10, MARKS = 10, TWOS = 2, MAX_TURNS = 150;
    static final int P_BOARD = 0, P_LAY = 1, P_PRESS = 2, P_PICK = 3, P_COUNT = 4, P_MOVE = 5, P_RIDE = 6, P_SCORE = 7, P_END = 8;
    static final int LAY_T = 200, PICK_T = 100, LAID_T = 3, COUNT_T = 8, MOVE_T = 6, RIDE_T = 7, SCORE_T = 10, QUIET_T = 2, WHY_T = 15;
    /** How many steps of the walk are reckoned (one a think() call), and how many squares * goes round. */
    static final int DP_STEPS = 80, TOP = 5;
    static final String[] WHY = {null, "통로를 타는 칸에는 못 놓아요", "표식이 이미 있는 칸이에요", "첫 칸과 끝 칸에는 못 놓아요"};
    private static final int J_BOARD = 0, J_LAY = 1, J_PRESS = 2;

    final Table table = new Table(P);
    /** The ten ways: where each is boarded and where it leads. rideTo[square] is where a piece stopping there is carried (0 = nowhere). */
    final int[] wayFrom = new int[WAYS], wayTo = new int[WAYS], rideTo = new int[GOAL + 1];
    /** Per square: whose mark lies there (-1 = none) and what it is worth; how often a walk comes to stop there. */
    final int[] markOwner = new int[GOAL + 1], markValue = new int[GOAL + 1], traffic = new int[GOAL + 1];
    private final int[] dist = new int[GOAL + 1], nxt = new int[GOAL + 1];
    /** Per seat: the marks laid (the person's side), the points, the key of this turn (-1 = not yet; never shown), the points of this turn. */
    final int[] laid = new int[SIDE], score = new int[P], pressed = new int[P], gained = new int[P];
    /** Per side: its piece, where it stood before this turn, how many pressed 가기, and where it boarded a way this turn (0 = it did not). */
    final int[] pos = new int[2], prev = new int[2], count = new int[2], via = new int[2];
    int phase, wait, turns, layTurn, starter, cur, choice, rec, why, whyT, lastLaid;
    boolean auto;
    private int job, jobSeat, dp;

    int id() {
        return 53;
    }

    int tags() {
        return tags(SPACE, 0, BUNDLE2);
    }

    String name() {
        return "백 칸 오르기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[SPACE - 1]);
        g.fillRect(cx - 10, cy + 4, 6, 6);
        g.fillRect(cx - 3, cy - 2, 6, 12);
        g.fillRect(cx + 4, cy - 8, 6, 18);
        g.setColor(Ui.ACCENT);
        g.fillArc(cx - 10, cy - 3, 6, 6, 0, 360);
    }

    // ---- the rules ----
    /**
     * Lays the ten ways: even ones lead up, odd ones down, 4 to 15 squares. No two are boarded on neighbouring
     * squares, none is boarded where another ends, and none begins or ends on square 1 or 100.
     */
    static void ways(Random r, int[] from, int[] to) {
        boolean[] board = new boolean[GOAL + 2], land = new boolean[GOAL + 2];
        for (int i = 0; i < WAYS;) {
            int a = 2 + r.nextInt(GOAL - 2), len = 4 + r.nextInt(12), b = i % 2 == 0 ? a + len : a - len;
            if (b < 2 || b >= GOAL || board[a] || board[a - 1] || board[a + 1] || land[a] || board[b] || land[b]) continue;
            from[i] = a;
            to[i] = b;
            board[a] = land[b] = true;
            i++;
        }
    }

    /** Where a piece on p ends that advances adv squares: 100 at the most, and along the way boarded where it stops. */
    static int dest(int[] rideTo, int p, int adv) {
        int q = p + adv;
        return q >= GOAL ? GOAL : rideTo[q] != 0 ? rideTo[q] : q;
    }

    /** Whether 100 can be reached from 1 by turns of one to three squares. */
    static boolean reachable(int[] rideTo) {
        boolean[] seen = new boolean[GOAL + 1];
        int[] q = new int[GOAL + 1];
        int n = 0;
        q[n++] = 1;
        seen[1] = true;
        for (int i = 0; i < n; i++) {
            for (int a = 1; a <= 3; a++) {
                int d = dest(rideTo, q[i], a);
                if (!seen[d]) {
                    seen[d] = true;
                    q[n++] = d;
                }
            }
        }
        return seen[GOAL];
    }

    /** Whether no way ends where a way is boarded: a ride never leads into another, so none can come round. */
    static boolean loopFree(int[] from, int[] to) {
        for (int i = 0; i < WAYS; i++) for (int j = 0; j < WAYS; j++) if (to[i] == from[j]) return false;
        return true;
    }

    boolean legal(int sq) {
        return why(sq) == 0;
    }

    /** Why a mark cannot go on sq, as an index of WHY (0 = it can). */
    int why(int sq) {
        return sq < 2 || sq >= GOAL ? 3 : rideTo[sq] != 0 ? 1 : markOwner[sq] >= 0 ? 2 : 0;
    }

    /** What seat s gets when its side's piece, on p, advances adv squares: nothing for a piece that does not move. */
    int gain(int s, int p, int adv) {
        if (adv == 0) return 0;
        int q = dest(rideTo, p, adv);
        return q < GOAL && markOwner[q] == s ? markValue[q] : 0;
    }

    /** The n-th best free square to lay a mark on (0 = the best): by how often a walk stops there, the lower square first of two alike. */
    int best(int n) {
        int last = -1;
        for (int k = 0; k <= n; k++) {
            int b = -1;
            for (int sq = 2; sq < GOAL; sq++) {
                if (!legal(sq) || last >= 0 && (traffic[sq] > traffic[last] || traffic[sq] == traffic[last] && sq <= last)) continue;
                if (b < 0 || traffic[sq] > traffic[b]) b = sq;
            }
            if (b < 0) break;
            last = b;
        }
        return last;
    }

    // ---- the flow ----
    void begin() {
        table.clear();
        for (int sq = 0; sq <= GOAL; sq++) {
            markOwner[sq] = -1;
            markValue[sq] = traffic[sq] = rideTo[sq] = dist[sq] = 0;
        }
        ways(rnd, wayFrom, wayTo);
        for (int i = 0; i < WAYS; i++) rideTo[wayFrom[i]] = wayTo[i];
        starter = rnd.nextInt(1000) % SIDE;
        for (int s = 0; s < P; s++) {
            score[s] = gained[s] = 0;
            pressed[s] = -1;
            table.say(s, s < SIDE ? "0점" : "상대");
        }
        for (int d = 0; d < 2; d++) {
            pos[d] = prev[d] = 1;
            count[d] = via[d] = 0;
        }
        laid[0] = laid[1] = laid[2] = 0;
        turns = layTurn = cur = rec = why = whyT = lastLaid = wait = 0;
        choice = 1;
        auto = false;
        dist[1] = 1 << 24;
        dp = 0;
        phase = P_BOARD;
        job = J_BOARD;
        busy = true;
    }

    /** Whose turn it is to lay a mark. */
    int laySeat() {
        return (starter + layTurn) % SIDE;
    }

    private void lay(int s, int sq) {
        markOwner[sq] = s;
        markValue[sq] = laid[s] < TWOS ? 2 : 1;
        laid[s]++;
        lastLaid = sq;
        time = full = 0;
        wait = LAID_T;
        sound(Sound.MOVE);
    }

    private void startTurn() {
        turns++;
        for (int s = 0; s < P; s++) {
            pressed[s] = -1;
            table.seal(s, false);
        }
        phase = P_PRESS;
        job = J_PRESS;
        jobSeat = 0;
        busy = true;
    }

    /** The person presses x (0 쉬기, 1 가기): everybody is in, and the two counts are shown. */
    void press(int x) {
        if (phase != P_PICK) return;
        pressed[0] = x;
        table.seal(0, true);
        resolve();
    }

    private void resolve() {
        count[0] = count[1] = 0;
        for (int s = 0; s < P; s++) count[s / SIDE] += pressed[s];
        time = full = 0;
        phase = P_COUNT;
        wait = COUNT_T;
        sound(Sound.TOGGLE);
    }

    /** The pieces have stopped (and ridden): whoever owns the mark a moved piece stands on is given its points. */
    private void settle() {
        boolean any = false;
        for (int s = 0; s < P; s++) gained[s] = 0;
        for (int d = 0; d < 2; d++) {
            int q = pos[d];
            if (count[d] == 0 || q >= GOAL || markOwner[q] < 0) continue;
            gained[markOwner[q]] += markValue[q];
            any = true;
        }
        for (int s = 0; s < SIDE; s++) {
            if (gained[s] == 0) continue;
            score[s] += gained[s];
            table.say(s, score[s] + "점");
            table.rumour(who(s) + " " + gained[s] + "점을 얻었어요");
        }
        phase = P_SCORE;
        wait = any ? SCORE_T : QUIET_T;
        if (any) sound(gained[0] > 0 ? Sound.GOOD : Sound.TOGGLE);
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || table.key(code)) return;
        if (phase == P_LAY && laySeat() == 0 && wait == 0) {
            if (code == '*') {
                rec = (rec + 1) % TOP;
                cur = best(rec);
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                why = why(cur);
                whyT = why == 0 ? 0 : WHY_T;
                if (why == 0) lay(0, cur);
                else sound(Sound.BAD);
            } else {
                int to = act == LEFT ? cur - 1 : act == RIGHT ? cur + 1 : act == UP ? cur + 10 : act == DOWN ? cur - 10 : 0;
                if (to >= 1 && to <= GOAL) cur = to;
            }
        } else if (phase == P_PICK) {
            if (code == '*' || act == FIRE) {
                press(choice);
            } else if (act == LEFT || act == RIGHT) {
                choice = act == LEFT ? 0 : 1;
                sound(Sound.MOVE);
            }
        }
    }

    void tick() {
        if (whyT > 0) whyT--;
        if (phase == P_LAY) {
            if (wait > 0) {
                if (--wait == 0) {
                    layTurn++;
                    job = J_LAY;
                    busy = true;
                }
            } else if (timeUp()) { // out of time: the best free square is taken
                auto = true;
                job = J_LAY;
                busy = true;
            }
        } else if (phase == P_PICK) {
            if (timeUp()) press(choice);
        } else if (phase == P_COUNT) {
            if (--wait > 0) return;
            for (int d = 0; d < 2; d++) {
                prev[d] = pos[d];
                pos[d] = Math.min(GOAL, pos[d] + count[d]);
                via[d] = pos[d] < GOAL && count[d] > 0 && rideTo[pos[d]] != 0 ? pos[d] : 0;
            }
            phase = P_MOVE;
            wait = MOVE_T;
        } else if (phase == P_MOVE) {
            if (--wait > 0) return;
            if (via[0] == 0 && via[1] == 0) {
                settle();
                return;
            }
            for (int d = 0; d < 2; d++) if (via[d] != 0) pos[d] = rideTo[via[d]];
            phase = P_RIDE;
            wait = RIDE_T;
            sound(Sound.MOVE);
        } else if (phase == P_RIDE) {
            if (--wait == 0) settle();
        } else if (phase == P_SCORE) {
            if (--wait > 0) return;
            if (pos[0] >= GOAL || pos[1] >= GOAL || turns == MAX_TURNS) {
                phase = P_END;
                over = true;
            } else {
                startTurn();
            }
        }
    }

    // ---- the bots ----
    boolean think() {
        if (job == J_BOARD) { // one step of the walk: from every square a third of what stands there goes one, two and three on
            for (int sq = 0; sq <= GOAL; sq++) nxt[sq] = 0;
            for (int p = 1; p < GOAL; p++) {
                int m = dist[p] / 3;
                if (m == 0) continue;
                for (int a = 1; a <= 3; a++) {
                    int d = dest(rideTo, p, a);
                    nxt[d] += m;
                    if (d < GOAL) traffic[d] += m >> 8;
                }
            }
            System.arraycopy(nxt, 0, dist, 0, GOAL + 1);
            if (++dp == DP_STEPS) job = J_LAY;
            return false;
        }
        if (job == J_LAY) {
            if (layTurn == SIDE * MARKS) {
                startTurn();
                return false;
            }
            int s = laySeat();
            phase = P_LAY;
            if (bot[s] >= 0 || auto) {
                lay(s, pick(s));
                auto = false;
                return true;
            }
            if (!legal(cur)) cur = best(0);
            rec = 0;
            clock(LAY_T);
            return true;
        }
        while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
        if (jobSeat < P) {
            pressed[jobSeat] = decide(jobSeat, rnd.nextInt(1000));
            table.seal(jobSeat, true);
            jobSeat++;
            return false;
        }
        if (bot[0] < 0) {
            phase = P_PICK;
            clock(PICK_T);
        } else {
            resolve();
        }
        return true;
    }

    /** Where seat s lays its next mark: 쉬움 anywhere, 보통 one of the five best free squares, 어려움 (and the clock, for the person) the best. */
    private int pick(int s) {
        int lvl = bot[s] < 0 ? HARD : bot[s];
        if (lvl != EASY) return best(lvl == HARD ? 0 : rnd.nextInt(TOP));
        int sq = 2 + rnd.nextInt(GOAL - 2);
        while (!legal(sq)) sq = sq + 1 < GOAL ? sq + 1 : 2;
        return sq;
    }

    /**
     * What seat s of the person's side wishes to press, taking each of its two partners for a coin: 2 for 가기, 0 for
     * 쉬기, 1 when it is all the same to it. Of the three squares its key may lead to, the one two ahead counts twice.
     */
    int wish(int s) {
        int p = pos[0], e0 = gain(s, p, 1) * 2 + gain(s, p, 2), e1 = gain(s, p, 1) + gain(s, p, 2) * 2 + gain(s, p, 3);
        return e1 > e0 ? 2 : e1 < e0 ? 0 : 1;
    }

    /**
     * The key of bot s this turn, r being its draw from the seed. It reads the board, the marks, the two pieces and
     * its level: nothing of what any seat has pressed.
     */
    int decide(int s, int r) {
        int lvl = bot[s] < 0 ? level() : bot[s];
        if (lvl == EASY) return r % 3 != 0 ? 1 : 0;
        if (s >= SIDE) { // the other side moves as one: the advance it settles on, and the first so many of its three press 가기
            int go = 1, bestV = -1000;
            for (int t = 1; t <= 3; t++) {
                int q = dest(rideTo, pos[1], t), v = q - (lvl == HARD && q < GOAL && markOwner[q] >= 0 ? 5 * markValue[q] : 0);
                if (v >= bestV) {
                    bestV = v;
                    go = t;
                }
            }
            return s - SIDE < go ? 1 : 0;
        }
        int w = wish(s);
        if (lvl == HARD) { // what each partner wishes for by that rule, and a partner's points counted against its own
            int a = wish((s + 1) % SIDE), b = wish((s + 2) % SIDE), u0 = 0, u1 = 0;
            for (int k = 0; k <= 2; k++) {
                int ways = k == 0 ? (2 - a) * (2 - b) : k == 1 ? a * (2 - b) + (2 - a) * b : a * b;
                u0 += ways * worth(s, k);
                u1 += ways * worth(s, k + 1);
            }
            w = u1 > u0 ? 2 : u1 < u0 ? 0 : 1;
        }
        return w == 1 ? (r % 3 != 0 ? 1 : 0) : w / 2;
    }

    /** What an advance of adv squares is worth to seat s of the person's side: its own points three times, less its partners'. */
    private int worth(int s, int adv) {
        int p = pos[0];
        return 3 * gain(s, p, adv) - gain((s + 1) % SIDE, p, adv) - gain((s + 2) % SIDE, p, adv);
    }

    // ---- result ----
    String round() {
        return phase <= P_LAY ? "표식 " + Math.min(layTurn / SIDE + 1, MARKS) + "/" + MARKS : pos[0] + " 대 " + pos[1];
    }

    /** Among the person's own three, by points; the other side comes after them. */
    int place(int seat) {
        if (seat >= SIDE) return SIDE + 1;
        int p = 1;
        for (int s = 0; s < SIDE; s++) if (score[s] > score[seat]) p++;
        return p;
    }

    String note(int seat) {
        return seat < SIDE ? score[seat] + "점" : "상대 편";
    }

    int score() {
        return score[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    private static final int C = 22, BX = 10;
    private static final String[] LABEL = new String[GOAL + 1];

    static {
        for (int r = 0; r < 10; r++) {
            LABEL[r * 10 + 1] = "" + (r * 10 + 1);
            LABEL[r * 10 + 10] = "" + (r * 10 + 10);
        }
    }

    private static int cx(int sq) {
        return BX + (sq - 1) % 10 * C + C / 2;
    }

    private static int cy(int sq, int by) {
        return by + (9 - (sq - 1) / 10) * C + C / 2;
    }

    /** A seat's mark: the person's a square, the first partner's a disc, the second's a triangle. */
    private static void glyph(Graphics g, int owner, int x, int y) {
        if (owner == 0) {
            g.setColor(Ui.ACCENT);
            g.fillRect(x - 3, y - 3, 7, 7);
        } else if (owner == 1) {
            g.setColor(Ui.FUR[0]);
            g.fillArc(x - 3, y - 3, 6, 6, 0, 360);
        } else {
            g.setColor(Ui.FUR[1]);
            g.fillTriangle(x - 3, y + 2, x + 3, y + 2, x, y - 3);
        }
    }

    /** A way's end where it is boarded: a triangle pointing the way it goes. */
    private static void arrow(Graphics g, int x, int y, boolean up) {
        g.setColor(up ? GOOD : BAD);
        if (up) g.fillTriangle(x - 5, y + 4, x + 5, y + 4, x, y - 5);
        else g.fillTriangle(x - 5, y - 4, x + 5, y - 4, x, y + 5);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int by = top + 2;
        boolean me = bot[0] < 0, laying = me && phase == P_LAY && laySeat() == 0 && wait == 0 && !busy;
        g.setColor(Ui.LINE);
        g.fillRect(BX, by, 10 * C + 1, 10 * C + 1);
        g.setColor(Ui.CARD);
        for (int x = 0; x < 10; x++) g.fillRect(BX + x * C + 1, by + 1, C - 1, 10 * C - 1);
        g.setColor(Ui.LINE);
        for (int y = 1; y < 10; y++) g.drawLine(BX, by + y * C, BX + 10 * C, by + y * C);
        g.setColor(Ui.FAINT);
        for (int r = 0; r < 10; r++) {
            g.drawString(LABEL[r * 10 + 1], BX + 3, by + (9 - r) * C + 1, TL);
            g.drawString(LABEL[r * 10 + 10], BX + 10 * C - 2, by + (9 - r) * C + 1, TR);
        }
        for (int i = 0; i < WAYS; i++) {
            int a = wayFrom[i], b = wayTo[i], ax = cx(a), ay = cy(a, by), bx = cx(b), bY = cy(b, by);
            arrow(g, ax, ay, b > a);
            g.drawLine(ax, ay, bx, bY);
            g.drawLine(ax + 1, ay, bx + 1, bY);
            g.fillRect(bx - 2, bY - 2, 5, 5);
        }
        for (int sq = 2; sq < GOAL; sq++) {
            int n = markValue[sq];
            for (int k = 0; k < n; k++) glyph(g, markOwner[sq], cx(sq) + (2 * k - n + 1) * 4, cy(sq, by) + 6);
        }
        if (phase == P_LAY && wait > 0 || phase == P_SCORE) { // the mark just laid, the marks that just gave points
            g.setColor(phase == P_LAY ? Ui.SUB : GOOD);
            for (int d = 0; d < 2; d++) {
                int sq = phase == P_LAY ? lastLaid : count[d] > 0 && pos[d] < GOAL && markOwner[pos[d]] >= 0 ? pos[d] : 0;
                if (sq > 0) frame(g, cx(sq) - C / 2 + 1, cy(sq, by) - C / 2 + 1, C - 1, C - 1, 2);
            }
        }
        if (phase >= P_PRESS) {
            for (int d = 1; d >= 0; d--) face(g, d * SIDE, cx(pos[d]) + (pos[0] == pos[1] ? 10 * d - 5 : 0), cy(pos[d], by) - 1, 7);
        }
        if (laying) {
            g.setColor(Ui.ACCENT);
            frame(g, cx(cur) - C / 2, cy(cur, by) - C / 2, C + 1, C + 1, 2);
        }

        // the six seats in one row: the card a seat has handed in, and the points of the person's three
        int y0 = by + 10 * C + 4;
        Ui.pill(g, 2, y0 - 1, 117, 18, Ui.ACCENT_BG);
        Ui.pill(g, 121, y0 - 1, 117, 18, Ui.KIND_BG[2]);
        for (int s = 0; s < P; s++) {
            int x = (s < SIDE ? 4 : 123) + s % SIDE * 38;
            face(g, s, x + 7, y0 + 8, 6);
            if (table.sealed(s)) {
                g.setColor(Ui.PAPER_DIM);
                g.fillRoundRect(x - 1, y0, 6, 8, 3, 3);
            }
            if (s >= SIDE) continue;
            g.setColor(phase == P_SCORE && gained[s] > 0 ? GOOD : s == 0 ? Ui.TEXT : Ui.SUB);
            g.drawString(score[s] + "점", x + 38, y0 + 2, TR);
        }

        String s = null;
        int color = Ui.TEXT;
        if (phase == P_BOARD) {
            s = "판을 만들고 있어요";
        } else if (phase == P_LAY) {
            if (laying && whyT > 0) {
                s = WHY[why];
                color = BAD;
            } else if (laying) {
                s = (laid[0] < TWOS ? "2점" : "1점") + " 표식, " + cur + "번 칸  5 놓기  * 추천";
            } else {
                s = who(laySeat()) + (wait > 0 ? " " + lastLaid + "번 칸에 놓았어요" : " 놓을 칸을 고르고 있어요");
                color = Ui.SUB;
            }
        } else if (phase == P_PRESS) {
            s = "모두 몰래 고르고 있어요";
            color = Ui.SUB;
        } else if (phase == P_PICK) {
            int py = bottom - lineH - 7;
            for (int x = 0; x < 2; x++) {
                Ui.pill(g, 6 + x * 66, py, 62, lineH + 4, choice == x ? Ui.ACCENT : Ui.RAISED);
                g.setColor(choice == x ? Ui.INK : Ui.TEXT);
                g.drawString(x == 0 ? "4 쉬기" : "6 가기", 37 + x * 66, py + 2, TC);
            }
            g.setColor(Ui.SUB);
            g.drawString("5 정하기  # 점수", 142, py + 2, TL);
        } else if (phase == P_RIDE) {
            int d = via[0] != 0 ? 0 : 1;
            s = (d == 0 ? "우리" : "상대") + " 말이 통로를 타고 " + (pos[d] > via[d] ? "올라가요" : "내려가요");
        } else if (phase == P_SCORE && wait > 0 && (gained[0] | gained[1] | gained[2]) != 0) {
            int who = gained[0] > 0 ? 0 : gained[1] > 0 ? 1 : 2;
            s = who(who) + " " + gained[who] + "점을 얻었어요";
            color = who == 0 ? GOOD : Ui.TEXT;
        } else if (phase == P_END) {
            s = pos[0] >= GOAL && pos[1] >= GOAL ? "두 말이 함께 100 에 닿았어요" : pos[0] >= GOAL ? "우리 말이 100 에 닿았어요"
                : pos[1] >= GOAL ? "상대 말이 100 에 닿았어요" : MAX_TURNS + "번을 골라서 끝났어요";
        } else {
            s = "우리 " + count[0] + "칸, 상대 " + count[1] + "칸 나아가요";
        }
        status(g, s, w, bottom, color);
        table.paintOver(g, this, top, bottom, score, "점");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "셋씩 두 편이 말 하나씩을", "1 번 칸에서 100 번 칸까지 올려요", "우리 편 셋은 판에 표식을 놓고", "말이 내 표식에 멈출 때마다", "점수를 얻어요", "우리 편 셋 중 점수 1등이 이겨요"},
            {"표식 놓기", "돌아가며 열 개씩 놓아요", "처음 둘은 2점, 나머지는 1점이에요", "통로를 타는 칸과 표식이 있는 칸,", "첫 칸과 끝 칸에는 못 놓아요", "통로에서 내리는 칸에는 놓아요"},
            {"나아가기", "차례마다 모두가 몰래", "쉬기나 가기를 골라요", "가기를 고른 사람 수만큼", "그 편의 말이 나아가요", "누가 무엇을 골랐는지는", "끝까지 알 수 없어요"},
            {"통로와 점수", "세모가 있는 칸에 멈추면", "선으로 이어진 칸으로 옮겨 가요", "위 세모는 오르고 아래 세모는 내려요", "어느 편 말이든 표식에 멈추면", "표식 주인이 점수를 얻어요", "통로를 탔으면 내린 칸만 쳐요"},
            {"승부", "한 편의 말이 100 에 닿으면 끝나요", "순위는 우리 편 셋끼리 가려요", "상대 편은 표식도 점수도 없어요", "말이 안 움직인 차례에는", "표식 위에 서 있어도 점수가 없어요"},
            {"키와 시간", "놓기는 2 4 6 8 로 칸을 골라 5", "* 는 추천 자리로 가요", "고르기는 4 쉬기, 6 가기, 5 정하기", "# 점수판, 0 은 점수 소문이에요", "놓기 20초, 고르기 10초예요", "시간이 다 되면 대신 정해져요"},
        };
    }

    /** The three marks and the two ends of a way, each with its word. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        String[] word = {"나", "곰", "토끼", "오름", "내림"};
        for (int i = 0; i < 5; i++) {
            int x = cx - 88 + i * 44;
            Ui.panel(g, x - 18, y, 36, 22);
            if (i < 3) glyph(g, i, x, y + 11);
            else arrow(g, x, y + 11, i == 3);
            g.setColor(Ui.TEXT);
            g.drawString(word[i], x, y + 25, TC);
        }
        return 27 + lineH;
    }
}
