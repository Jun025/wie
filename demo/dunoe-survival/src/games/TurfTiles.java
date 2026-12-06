/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 잔디 조각 깔기 (G17), the person and seven bots. A park of 8 x 7 = 56 cells and seven kinds
 * of turf piece, numbered 3~9: the number is how many cells the piece has and what it scores
 * once it lies in the park. Kinds 7 and 8 have a hole. One cell of a piece carries the number.
 * Three rounds, each on a bare park:
 *   1. An order is drawn (it breaks every tie below).
 *   2. Everyone picks a kind in the open, the lowest total first; a kind may be picked twice.
 *   3. Everyone decides three things in secret, opened together:
 *      공격 (the piece scores double, but 4 are lost if it finds no room) or 수비 (up to two
 *      cells that do not fit are cut off, never the number cell, and the rest must hang together);
 *      짝 (those who chose it are paired off in the drawn order; both partners get a point for
 *      every cell side where their two pieces touch) or 확인 (5 points if at most five pieces got
 *      laid this round);
 *      나무 (a tree: no piece may cover its cell) or 맨홀 (a manhole: a piece may cover it;
 *      covering one's own is +1, covering someone else's is -1).
 *   4. Manholes go down, then trees, each in the drawn order; then the pieces, the smallest
 *      number first. A piece may be turned but not flipped, and may not overlap a piece or a
 *      tree or stick out of the park. Who finds no room, or gives up, lays nothing.
 * Highest total after three rounds wins.
 *
 * The bots. 쉬움 picks and decides at random and lays at the first spot that fits. 보통 picks
 * the biggest kind that leaves room after the cells laid before it (ahead), attacks when little
 * is laid before it, takes 확인 when the picks add up to a crowded park, and lays where the
 * fewest lone cells get sealed off, tight against the edge and the pieces there, next to its
 * partner, on its own manhole and off the others' (cost). 어려움 puts a chance on each kind
 * finding room (chance: the cells laid before it, and for the 3 x 3 kinds how many of those go
 * before it) and picks the best expected score, attacks only when that chance is high, takes
 * 확인 when it expects five or fewer to lay and then a tree, which it plants on the cell that
 * most spots of the biggest rival piece need.
 *
 * Not in the plan, decided here: three rounds on a fresh park; the seven shapes; that a cut
 * takes exactly the cells that do not fit (no cells to choose); that pairs are made in the
 * drawn order and each partner gets the full count of shared sides (halved, 짝 was worth 1.4
 * points a seat against 확인's 2.4 among 어려움 bots, so nobody would take it); what a manhole
 * does; the time limits (pick, decide, mark 15 s, lay 30 s; when
 * time runs out the smallest kind, the choices as shown, the first free cell, the first spot
 * that fits). # hands in what time running out would: it is how a key list gets through a round.
 */

import javax.microedition.lcdui.Graphics;

final class TurfTiles extends Game {
    static final int P = 8, W = 8, H = 7, ROUNDS = 3, KINDS = 7, TREE = 9;
    /** 수비 cuts at most CUT cells; 공격 loses MISS without room; 확인 pays SURE when at most FEW laid. */
    static final int CUT = 2, MISS = 4, SURE = 5, FEW = P / 2 + 1;
    /** The seven kinds, 3 to 9: # a cell, N the cell with the number, / the next row. */
    static final String[] SHAPE = {"N#/#.", ".N#/##.", "#.../#N##", "#../##./#N#", "#N#/#.#/.##", "#N#/#.#/###", "###/#N#/###"};
    /** CELL[kind][turn]: the cells as x + 8 * y from the top left of the piece's box, the number cell first. */
    static final int[][][] CELL = new int[KINDS][4][];
    /** How many of a kind's four turns look different. */
    static final int[] TURNS = new int[KINDS];
    static final int P_ORDER = 0, P_PICK = 1, P_PICKED = 2, P_CHOOSE = 3, P_OPEN1 = 4, P_OPEN2 = 5, P_MARK = 6, P_MARKED = 7, P_LAY = 8,
        P_LAID = 9, P_SCORE = 10, P_END = 11;
    static final int ORDER_T = 20, PICK_T = 150, PICKED_T = 6, CHOOSE_T = 150, OPEN1_T = 20, OPEN2_T = 25, MARK_T = 150, MARKED_T = 5,
        LAY_T = 300, LAID_T = 8, SCORE_T = 45;
    /** 보통: the cells it lets a park hold with its piece, the cells before it under which it attacks, the picked cells from which it takes 확인. */
    static final int ROOM = 40, CALM = 22, CROWD = 58;
    /** What a seat that has not picked yet is taken to lay before kind k: the smaller kinds, one time in seven each. */
    static final int[] UNSEEN = {0, 0, 1, 2, 4, 5, 6};
    static final int CS = 26, SAND = Ui.CARD, LINE = Ui.LINE, LEAF = Ui.KIND[SPACE - 1], LEAF_DEEP = Ui.KIND_LIP[SPACE - 1];
    private static final int[] DX = {1, 0, -1, 0}, DY = {0, 1, 0, -1};
    private static final int J_PICK = 0, J_CHOOSE = 1, J_MARK = 2, J_LAY = 3;

    static {
        for (int k = 0; k < KINDS; k++) {
            CELL[k][0] = parse(SHAPE[k]);
            for (int t = 1; t < 4; t++) CELL[k][t] = turned(CELL[k][t - 1]);
            TURNS[k] = same(CELL[k][0], CELL[k][1]) ? 1 : same(CELL[k][0], CELL[k][2]) ? 2 : 4;
        }
    }

    /** How many rounds a game is: fewer when it is played small inside 둘 중 하나. */
    int rounds = ROUNDS;
    /** The park: 0 bare, seat + 1 a piece's cell, TREE. Manholes lie under it: 0 or the owner's seat + 1. */
    final int[] park = new int[W * H], hole = new int[W * H];
    /** The drawn order (prio[0] goes first) and each seat's place in it. */
    final int[] prio = new int[P], rank = new int[P];
    final int[] total = new int[P], gain = new int[P], kind = new int[P];
    /** The three secret choices, 1 for 공격 / 짝 / 나무; who has handed them in. */
    final int[] atk = new int[P], duo = new int[P], wood = new int[P];
    final boolean[] handed = new boolean[P];
    /** Per seat: its partner (-1 none), 1 laid or -1 gave up, and the park cell its number is on. */
    final int[] partner = new int[P], laid = new int[P], spot = new int[P];
    /** The seats in the order of the step going on: picking, marking, laying. */
    final int[] order = new int[P];
    int phase, round, wait, at, actor;
    /** The person: the list cursor, and the piece's box corner and turn (or the mark's cell). */
    int cur, ax, ay, turn, saidT;
    String said;

    private int job, jseat, jkind, jt, jx, jy, jbest, jcost;
    private boolean jon, jcut, jfirst;
    private final int[] cover = new int[W * H];

    int id() {
        return 17;
    }

    int tags() {
        return tags(SPACE, 0, BUNDLE1);
    }

    String name() {
        return "잔디 조각 깔기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(LEAF);
        g.fillRect(cx - 9, cy - 9, 8, 8);
        g.fillRect(cx - 9, cy + 1, 8, 8);
        g.fillRect(cx + 1, cy + 1, 8, 8);
        g.setColor(LEAF_DEEP);
        g.fillRect(cx + 1, cy - 9, 8, 8);
    }

    // ---- the pieces ----
    static int[] parse(String rows) {
        int n = 0;
        for (int i = 0; i < rows.length(); i++) if (rows.charAt(i) == '#' || rows.charAt(i) == 'N') n++;
        int[] c = new int[n];
        for (int i = 0, x = 0, y = 0, next = 1; i < rows.length(); i++, x++) {
            char ch = rows.charAt(i);
            if (ch == '/') {
                x = -1;
                y++;
            } else if (ch == 'N') {
                c[0] = x + 8 * y;
            } else if (ch == '#') {
                c[next++] = x + 8 * y;
            }
        }
        return c;
    }

    /** The piece a quarter turn clockwise, cell for cell (so the number cell stays first). */
    static int[] turned(int[] c) {
        int h = tall(c);
        int[] r = new int[c.length];
        for (int i = 0; i < c.length; i++) r[i] = h - 1 - (c[i] >> 3) + 8 * (c[i] & 7);
        return r;
    }

    static int wide(int[] c) {
        int w = 0;
        for (int i = 0; i < c.length; i++) w = Math.max(w, (c[i] & 7) + 1);
        return w;
    }

    static int tall(int[] c) {
        int h = 0;
        for (int i = 0; i < c.length; i++) h = Math.max(h, (c[i] >> 3) + 1);
        return h;
    }

    /** Whether two cell lists cover the same cells. */
    static boolean same(int[] a, int[] b) {
        for (int i = 0; i < a.length; i++) {
            boolean in = false;
            for (int j = 0; j < b.length; j++) in |= a[i] == b[j];
            if (!in) return false;
        }
        return a.length == b.length;
    }

    /** Whether the cells left after cutting those in {@code mask} still hang together by their sides. */
    static boolean joined(int[] c, int mask) {
        // Spreads from one cell that is left; each cell looks at the others once, as it is reached.
        int left = ~mask & (1 << c.length) - 1, seen = left & -left, edge = seen;
        while (edge != 0) {
            int next = 0;
            for (int i = 0; i < c.length; i++) {
                if ((edge >> i & 1) == 0) continue;
                for (int j = 0; j < c.length; j++) {
                    int d = c[i] - c[j];
                    if ((left >> j & 1) != 0 && ((seen | next) >> j & 1) == 0 && (d == 1 || d == -1 || d == 8 || d == -8)) next |= 1 << j;
                }
            }
            seen |= next;
            edge = next;
        }
        return seen == left;
    }

    /**
     * Kind k at turn t with its box corner on (ax, ay). Returns the cells to cut off as bits: 0
     * when the whole piece fits, -1 when it cannot go there. A cell does not fit outside the park
     * or on a piece or a tree (a manhole does not matter). With {@code cut} (수비) up to CUT such
     * cells are cut off, never the number cell, and only if the rest hangs together.
     */
    static int fit(int[] park, int k, int t, int ax, int ay, boolean cut) {
        int[] c = CELL[k][t];
        int mask = 0, n = 0;
        for (int i = 0; i < c.length; i++) {
            int x = ax + (c[i] & 7), y = ay + (c[i] >> 3);
            if (x >= 0 && x < W && y >= 0 && y < H && park[y * W + x] == 0) continue;
            if (!cut || i == 0 || ++n > CUT) return -1;
            mask |= 1 << i;
        }
        return mask == 0 || joined(c, mask) ? mask : -1;
    }

    /** The cell sides along which seat a's piece and seat b's piece touch. */
    static int edges(int[] park, int a, int b) {
        int n = 0;
        for (int c = 0; c < W * H; c++) {
            if (park[c] != a + 1) continue;
            for (int d = 0; d < 4; d++) {
                int x = c % W + DX[d], y = c / W + DY[d];
                if (x >= 0 && x < W && y >= 0 && y < H && park[y * W + x] == b + 1) n++;
            }
        }
        return n;
    }

    // ---- a round ----
    void begin() {
        for (int s = 0; s < P; s++) total[s] = 0;
        round = job = jseat = jkind = jt = jx = jy = jbest = jcost = 0;
        jon = jcut = jfirst = false;
        startRound();
    }

    private void startRound() {
        for (int c = 0; c < W * H; c++) park[c] = hole[c] = cover[c] = 0;
        for (int s = 0; s < P; s++) {
            prio[s] = order[s] = s;
            kind[s] = partner[s] = spot[s] = -1;
            gain[s] = laid[s] = atk[s] = duo[s] = wood[s] = 0;
            handed[s] = false;
        }
        for (int i = P - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = prio[i];
            prio[i] = prio[j];
            prio[j] = t;
        }
        for (int i = 0; i < P; i++) rank[prio[i]] = i;
        at = cur = ax = ay = turn = saidT = 0;
        actor = -1;
        said = null;
        phase = P_ORDER;
        wait = ORDER_T;
    }

    /** Fills order with the seats by key, smallest first; level keys go by the drawn order. */
    private void sortBy(int[] key) {
        for (int i = 0; i < P; i++) {
            // Seats come in by the drawn order, so one only moves up past a strictly bigger key.
            int s = prio[i], j = i;
            for (; j > 0 && key[order[j - 1]] > key[s]; j--) order[j] = order[j - 1];
            order[j] = s;
        }
    }

    private void say(String s) {
        said = s;
        saidT = 20;
    }

    private void job(int j) {
        job = j;
        jon = false;
        busy = true;
    }

    private void nextPick() {
        if (at == P) {
            // The laying order, which anyone can work out from the picks.
            sortBy(kind);
            phase = P_CHOOSE;
            actor = -1;
            cur = 0;
            said = null;
            if (bot[0] < 0) {
                clock(CHOOSE_T);
            } else {
                jseat = 0;
                job(J_CHOOSE);
            }
            return;
        }
        actor = order[at];
        phase = P_PICK;
        if (bot[actor] >= 0) {
            job(J_PICK);
        } else {
            cur = 0;
            clock(PICK_T);
        }
    }

    /** Seat s, whose turn it is, picks kind k. */
    void pick(int s, int k) {
        if (phase != P_PICK || s != actor) return;
        kind[s] = k;
        at++;
        time = full = 0;
        say(who(s) + " " + (k + 3) + "번을 골랐어요");
        phase = P_PICKED;
        wait = PICKED_T;
    }

    /** The person hands the three choices in as they stand; the bots follow. */
    void handIn() {
        if (phase != P_CHOOSE || handed[0]) return;
        handed[0] = true;
        time = full = 0;
        jseat = 0;
        job(J_CHOOSE);
    }

    /** Those who chose 짝, two by two in the drawn order; one left over has no partner. */
    void pairUp() {
        int open = -1;
        for (int i = 0; i < P; i++) {
            int s = prio[i];
            partner[s] = -1;
            if (duo[s] == 0) continue;
            if (open < 0) {
                open = s;
            } else {
                partner[s] = open;
                partner[open] = s;
                open = -1;
            }
        }
    }

    private void nextMark() {
        if (at == P) {
            sortBy(kind);
            at = 0;
            nextLay();
            return;
        }
        actor = order[at];
        phase = P_MARK;
        if (bot[actor] >= 0) {
            job(J_MARK);
        } else {
            ax = W / 2;
            ay = H / 2;
            saidT = 0;
            clock(MARK_T);
        }
    }

    /** Seat s, whose turn it is, puts its tree or manhole on cell c. False on a cell that has one already. */
    boolean mark(int s, int c) {
        if (phase != P_MARK || s != actor || park[c] != 0 || hole[c] != 0) return false;
        if (wood[s] != 0) park[c] = TREE;
        else hole[c] = s + 1;
        at++;
        time = full = 0;
        say(who(s) + (wood[s] != 0 ? " 나무를 심었어요" : " 맨홀을 놓았어요"));
        sound(Sound.MOVE);
        phase = P_MARKED;
        wait = MARKED_T;
        return true;
    }

    private int freeCell(int nth) {
        for (int c = 0; c < W * H; c++) if (park[c] == 0 && hole[c] == 0 && nth-- == 0) return c;
        return -1;
    }

    private int freeCount() {
        int n = 0;
        for (int c = 0; c < W * H; c++) if (park[c] == 0 && hole[c] == 0) n++;
        return n;
    }

    private void nextLay() {
        if (at == P) {
            settle();
            return;
        }
        actor = order[at];
        phase = P_LAY;
        if (bot[actor] >= 0) {
            jfirst = bot[actor] == EASY;
            job(J_LAY);
        } else {
            turn = ax = ay = saidT = 0;
            clock(LAY_T);
        }
    }

    /** Seat s, whose turn it is, lays its piece at turn t with the box corner on (x, y). False where it cannot go. */
    boolean lay(int s, int t, int x, int y) {
        if (phase != P_LAY || s != actor) return false;
        int[] c = CELL[kind[s]][t];
        int m = fit(park, kind[s], t, x, y, atk[s] == 0);
        if (m < 0) return false;
        for (int i = 0; i < c.length; i++) if ((m >> i & 1) == 0) park[(y + (c[i] >> 3)) * W + x + (c[i] & 7)] = s + 1;
        spot[s] = (y + (c[0] >> 3)) * W + x + (c[0] & 7);
        laid[s] = 1;
        laidEnd(who(s) + " " + (kind[s] + 3) + "번을 " + (m != 0 ? "잘라서 " : "") + "놓았어요");
        sound(Sound.MOVE);
        return true;
    }

    /** Seat s, whose turn it is, lays nothing this round. */
    void giveUp(int s) {
        if (phase != P_LAY || s != actor) return;
        laid[s] = -1;
        laidEnd(who(s) + " 못 놓았어요");
        sound(Sound.BAD);
    }

    private void laidEnd(String s) {
        at++;
        time = full = 0;
        say(s);
        phase = P_LAID;
        wait = LAID_T;
    }

    /** The round's points from what lies in the park, added to the totals. */
    void settle() {
        int laidN = 0;
        for (int s = 0; s < P; s++) if (laid[s] == 1) laidN++;
        for (int s = 0; s < P; s++) {
            int n = kind[s] + 3;
            gain[s] = laid[s] == 1 ? (atk[s] != 0 ? 2 * n : n) : atk[s] != 0 ? -MISS : 0;
            if (duo[s] == 0 && laidN <= FEW) gain[s] += SURE;
        }
        for (int s = 0; s < P; s++) {
            int o = partner[s];
            if (o < s) continue; // each pair once
            int e = edges(park, s, o);
            gain[s] += e;
            gain[o] += e;
        }
        for (int c = 0; c < W * H; c++) {
            int owner = hole[c] - 1, on = park[c] - 1;
            if (owner >= 0 && on >= 0 && on < P) gain[on] += on == owner ? 1 : -1;
        }
        for (int s = 0; s < P; s++) total[s] += gain[s];
        phase = P_SCORE;
        wait = SCORE_T;
        actor = -1;
        said = null;
        sound(gain[0] > 0 ? Sound.GOOD : Sound.TOGGLE);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_PICK && actor == 0) {
            if (act == LEFT || act == UP) cur = (cur + KINDS - 1) % KINDS;
            else if (act == RIGHT || act == DOWN) cur = (cur + 1) % KINDS;
            else if (act == FIRE) pick(0, cur);
            else if (code == '#') pick(0, 0);
        } else if (phase == P_CHOOSE && !handed[0]) {
            if (act == UP || act == DOWN) {
                cur = (cur + (act == UP ? 2 : 1)) % 3;
            } else if (act == LEFT || act == RIGHT) {
                int[] row = cur == 0 ? atk : cur == 1 ? duo : wood;
                row[0] ^= 1;
                sound(Sound.TOGGLE);
            } else if (act == FIRE || code == '#') {
                sound(Sound.GOOD);
                handIn();
            }
        } else if (phase == P_MARK && actor == 0) {
            if (act == LEFT || act == RIGHT) ax = (ax + (act == LEFT ? W - 1 : 1)) % W;
            else if (act == UP || act == DOWN) ay = (ay + (act == UP ? H - 1 : 1)) % H;
            else if (code == '#') mark(0, freeCell(0));
            else if (act == FIRE && !mark(0, ay * W + ax)) {
                say("거기에는 이미 있어요");
                sound(Sound.BAD);
            }
        } else if (phase == P_LAY && actor == 0) {
            if (code == '#') {
                giveUp(0);
                return;
            }
            if (act == FIRE) {
                if (!lay(0, turn, ax, ay)) {
                    say("거기에는 못 놓아요");
                    sound(Sound.BAD);
                }
                return;
            }
            if (code == '*') turn = (turn + 1) % 4;
            else if (act == LEFT || act == RIGHT) ax += act == LEFT ? -1 : 1;
            else if (act == UP || act == DOWN) ay += act == UP ? -1 : 1;
            // 수비 may hang up to two cells over the edge: they are the ones cut off.
            int[] c = CELL[kind[0]][turn];
            int m = atk[0] == 0 ? CUT : 0;
            ax = Math.max(-m, Math.min(ax, W - wide(c) + m));
            ay = Math.max(-m, Math.min(ay, H - tall(c) + m));
        }
    }

    void tick() {
        if (saidT > 0) saidT--;
        switch (phase) {
            case P_ORDER:
                if (--wait == 0) {
                    sortBy(total);
                    at = 0;
                    nextPick();
                }
                break;
            case P_PICK:
                if (timeUp()) pick(0, 0);
                break;
            case P_PICKED:
                if (--wait == 0) nextPick();
                break;
            case P_CHOOSE:
                if (timeUp()) handIn();
                break;
            case P_OPEN1:
                if (--wait == 0) {
                    pairUp();
                    phase = P_OPEN2;
                    wait = OPEN2_T;
                    sound(Sound.TOGGLE);
                }
                break;
            case P_OPEN2:
                if (--wait == 0) {
                    sortBy(wood); // manholes before trees
                    at = 0;
                    nextMark();
                }
                break;
            case P_MARK:
                if (timeUp()) mark(0, freeCell(0));
                break;
            case P_MARKED:
                if (--wait == 0) nextMark();
                break;
            case P_LAY:
                if (timeUp()) {
                    jfirst = true;
                    job(J_LAY);
                }
                break;
            case P_LAID:
                if (--wait == 0) nextLay();
                break;
            case P_SCORE:
                if (--wait > 0) break;
                if (++round == rounds) {
                    phase = P_END;
                    over = true;
                } else {
                    startRound();
                }
                break;
            default:
        }
    }

    // ---- the bots ----
    /** The cells laid before seat s's piece if it is of kind k: the smaller picks, and level ones earlier in the order. */
    int ahead(int s, int k) {
        int sum = 0;
        for (int o = 0; o < P; o++) {
            if (o == s) continue;
            if (kind[o] < 0) sum += UNSEEN[k];
            else if (kind[o] < k || kind[o] == k && rank[o] < rank[s]) sum += kind[o] + 3;
        }
        return sum;
    }

    /**
     * 어려움's guess, in a hundred, that kind k still finds room for seat s. A park takes about 36
     * cells before pieces start to miss, and the 3 x 3 kinds (7 8 9) have four boxes at best, so
     * each of them laid before costs the next one dearly.
     */
    int chance(int s, int k) {
        int boxes = 0;
        for (int o = 0; o < P && k >= 4; o++)
            if (o != s && kind[o] >= 4 && (kind[o] < k || kind[o] == k && rank[o] < rank[s])) boxes++;
        int p = 100 - 4 * Math.max(0, ahead(s, k) + k + 3 - 34) - (k >= 4 ? 22 * boxes : 0);
        return Math.max(p, 0);
    }

    private int botPick(int s) {
        if (bot[s] == EASY) return rnd.nextInt(KINDS);
        int k = KINDS - 1;
        if (bot[s] == NORMAL) {
            while (k > 0 && ahead(s, k) + k + 3 > ROOM) k--;
            return k < KINDS - 1 && rnd.nextInt(4) == 0 ? k + 1 : k;
        }
        // 어려움: the chance times the score, doubled where it would attack.
        int best = 0, bestV = -1;
        for (k = 0; k < KINDS; k++) {
            int p = chance(s, k), v = p >= 85 ? 2 * (k + 3) * p - MISS * (100 - p) : (k + 3) * p;
            if (v > bestV) {
                best = k;
                bestV = v;
            }
        }
        return best;
    }

    private void choose(int s) {
        if (bot[s] == EASY) {
            atk[s] = rnd.nextInt(2);
            duo[s] = rnd.nextInt(2);
            wood[s] = rnd.nextInt(2);
        } else if (bot[s] == NORMAL) {
            int cells = 0;
            for (int o = 0; o < P; o++) cells += kind[o] + 3;
            atk[s] = ahead(s, kind[s]) <= CALM ? 1 : 0;
            duo[s] = cells >= CROWD ? 0 : 1;
            wood[s] = rnd.nextInt(2);
        } else {
            int lay = 0;
            for (int o = 0; o < P; o++) if (chance(o, kind[o]) >= 50) lay++;
            atk[s] = chance(s, kind[s]) >= 85 ? 1 : 0;
            duo[s] = lay <= FEW ? 0 : 1;
            wood[s] = 1 - duo[s];
        }
    }

    private void scan(int k, boolean cut) {
        jkind = k;
        jcut = cut;
        jt = jbest = jcost = 0;
        jx = jy = cut ? -CUT : 0;
        jbest = -1;
    }

    /** The next spot of the scan: along the row, down the rows, then the next turn. False after the last. */
    private boolean step() {
        int lo = jcut ? -CUT : 0;
        if (++jx < W) return true;
        jx = lo;
        if (++jy < H) return true;
        jy = lo;
        return ++jt < TURNS[jkind];
    }

    /**
     * How bad a spot is for seat s (the piece is put down and taken up again): each bare cell
     * beside it that is left with no bare neighbour counts 12, each side against the edge or a
     * piece or a tree takes 1 off, each side against the partner 6 more, a manhole under it 8
     * either way, a cell cut off 20.
     */
    private int cost(int s, int t, int x, int y, int m) {
        int[] c = CELL[kind[s]][t];
        int v = 0;
        for (int i = 0; i < c.length; i++) if ((m >> i & 1) == 0) park[(y + (c[i] >> 3)) * W + x + (c[i] & 7)] = s + 1;
        for (int i = 0; i < c.length; i++) {
            if ((m >> i & 1) != 0) {
                v += 20;
                continue;
            }
            int px = x + (c[i] & 7), py = y + (c[i] >> 3), h = hole[py * W + px];
            if (h != 0) v += h == s + 1 ? -8 : 8;
            for (int d = 0; d < 4; d++) {
                int nx = px + DX[d], ny = py + DY[d], on = nx < 0 || nx >= W || ny < 0 || ny >= H ? TREE : park[ny * W + nx];
                if (on == s + 1) continue;
                if (on != 0) v -= on == partner[s] + 1 ? 7 : 1;
                else if (sealed(nx, ny)) v += 12;
            }
        }
        for (int i = 0; i < c.length; i++) if ((m >> i & 1) == 0) park[(y + (c[i] >> 3)) * W + x + (c[i] & 7)] = 0;
        return v;
    }

    private boolean sealed(int x, int y) {
        for (int d = 0; d < 4; d++) {
            int nx = x + DX[d], ny = y + DY[d];
            if (nx >= 0 && nx < W && ny >= 0 && ny < H && park[ny * W + nx] == 0) return false;
        }
        return true;
    }

    boolean think() {
        int s = actor;
        if (job == J_PICK) {
            pick(s, botPick(s));
            return true;
        }
        if (job == J_CHOOSE) {
            if (jseat == P) {
                phase = P_OPEN1;
                wait = OPEN1_T;
                return true;
            }
            if (bot[jseat] >= 0) choose(jseat);
            handed[jseat++] = true;
            return false;
        }
        if (job == J_MARK) {
            // 어려움 plants its tree on the cell that most spots of the biggest rival piece need; everything else goes anywhere.
            if (wood[s] == 0 || bot[s] != HARD) {
                mark(s, freeCell(rnd.nextInt(freeCount())));
                return true;
            }
            if (!jon) {
                int big = -1;
                for (int i = 0; i < P; i++) if (prio[i] != s && (big < 0 || kind[prio[i]] >= kind[big])) big = prio[i];
                scan(kind[big], false);
                for (int c = 0; c < W * H; c++) cover[c] = 0;
                jon = true;
            }
            boolean more = true;
            for (int n = 0; n < 8 && more; n++) {
                if (fit(park, jkind, jt, jx, jy, false) == 0) {
                    int[] c = CELL[jkind][jt];
                    for (int i = 0; i < c.length; i++) cover[(jy + (c[i] >> 3)) * W + jx + (c[i] & 7)]++;
                    n++;
                }
                more = step();
            }
            if (more) return false;
            int best = -1;
            for (int c = 0; c < W * H; c++) if (park[c] == 0 && hole[c] == 0 && (best < 0 || cover[c] > cover[best])) best = c;
            mark(s, cover[best] > 0 ? best : freeCell(rnd.nextInt(freeCount())));
            return true;
        }
        // J_LAY: every spot and turn, a few per call. jfirst (쉬움, and the person out of time) stops at the first that fits,
        // whole pieces before cut ones; otherwise the spot that costs least.
        if (!jon) {
            scan(kind[s], !jfirst && atk[s] == 0);
            jon = true;
        }
        boolean more = true;
        for (int n = 0; n < 8 && more && (jbest < 0 || !jfirst); n++) {
            int m = fit(park, jkind, jt, jx, jy, jcut);
            if (m >= 0) {
                int v = jfirst ? 0 : cost(s, jt, jx, jy, m);
                if (jbest < 0 || v < jcost) {
                    jbest = jt * 10000 + (jx + CUT) * 100 + jy + CUT;
                    jcost = v;
                }
                n += 7; // one spot weighed is a call's worth
            }
            more = step();
        }
        if (more && (jbest < 0 || !jfirst)) return false;
        if (jbest < 0 && jfirst && !jcut && atk[s] == 0) {
            scan(jkind, true);
            return false;
        }
        if (jbest < 0) giveUp(s);
        else lay(s, jbest / 10000, jbest / 100 % 100 - CUT, jbest % 100 - CUT);
        return true;
    }

    // ---- result ----
    String round() {
        return Math.min(round + 1, rounds) + "/" + rounds;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (total[s] > total[seat]) p++;
        return p;
    }

    /** A number of points for the screen: one under zero is put in words. */
    static String pts(int v) {
        return v < 0 ? "빼기 " + -v : "" + v;
    }

    String note(int seat) {
        return pts(total[seat]) + "점";
    }

    int score() {
        return total[0] + 100;
    }

    String scoreText(int v) {
        return pts(v - 100) + "점";
    }

    // ---- painting ----
    static int hue(int seat) {
        return seat == 0 ? Ui.ACCENT : Ui.FUR[seat - 1];
    }

    private void piece(Graphics g, int k, int x, int y, int cs, int rgb) {
        int[] c = CELL[k][0];
        for (int i = 0; i < c.length; i++) {
            g.setColor(i == 0 ? Ui.TEXT : rgb);
            g.fillRect(x + (c[i] & 7) * cs, y + (c[i] >> 3) * cs, cs - 1, cs - 1);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0;
        if (phase >= P_MARK && phase <= P_LAID) paintPark(g, top, w, bottom, me);
        else paintTable(g, top, w, bottom, me);
    }

    /** Which pair seat s is in, counted in the drawn order from 1. */
    private int team(int s) {
        int n = 1, mine = Math.min(rank[s], rank[partner[s]]);
        for (int o = 0; o < P; o++) if (partner[o] >= 0 && rank[o] < rank[partner[o]] && rank[o] < mine) n++;
        return n;
    }

    /** Everything but marking and laying: the eight seats in the drawn order with what each picked, chose and scored. */
    private void paintTable(Graphics g, int top, int w, int bottom, boolean me) {
        int rh = 17, y = top + 1;
        for (int i = 0; i < P; i++, y += rh) {
            int s = prio[i];
            if (s == actor && phase <= P_PICKED) {
                g.setColor(Ui.RAISED);
                g.fillRoundRect(2, y - 1, w - 4, rh, 8, 8);
            }
            g.setColor(Ui.SUB);
            g.drawString("" + (i + 1), 4, y, TL);
            face(g, s, 24, y + 8, 6);
            g.setColor(Ui.TEXT);
            if (s == 0) Arcade.bold(g, seat(s), 34, y, TL);
            else g.drawString(seat(s), 34, y, TL);
            if (kind[s] >= 0) g.drawString(kind[s] + 3 + "번", 104, y, TR);
            if (phase >= P_SCORE) {
                g.setColor(laid[s] == 1 ? Ui.SUB : BAD);
                g.drawString(laid[s] == 1 ? "놓음" : "못 놓음", 110, y, TL);
                g.setColor(gain[s] < 0 ? BAD : gain[s] > 0 ? GOOD : Ui.SUB);
                g.drawString(pts(gain[s]), 196, y, TR);
                g.setColor(Ui.TEXT);
                Arcade.bold(g, pts(total[s]), w - 7, y, TR);
            } else if (phase == P_OPEN2 || s == 0 && me && handed[0]) {
                g.setColor(atk[s] != 0 ? BAD : Ui.TEXT);
                g.drawString(atk[s] != 0 ? "공격" : "수비", 112, y, TL);
                g.setColor(duo[s] == 0 || partner[s] >= 0 || phase < P_OPEN2 ? Ui.TEXT : Ui.SUB);
                g.drawString(duo[s] == 0 ? "확인" : phase < P_OPEN2 ? "짝" : partner[s] < 0 ? "짝 없음" : "짝 " + team(s), 150, y, TL);
                g.setColor(wood[s] != 0 ? LEAF : Ui.TEXT);
                g.drawString(wood[s] != 0 ? "나무" : "맨홀", 200, y, TL);
            } else if (handed[s]) {
                for (int c = 0; c < 3; c++) {
                    g.setColor(Ui.RAISED);
                    g.fillRoundRect(112 + c * 42, y, 30, rh - 3, 6, 6);
                    g.setColor(Ui.TEXT);
                    g.drawString("?", 127 + c * 42, y - 1, TC);
                }
            }
        }
        y += 6;
        String s = said;
        int color = Ui.TEXT;
        if (phase <= P_PICKED) {
            boolean mine = me && phase == P_PICK && actor == 0;
            for (int k = 0; k < KINDS; k++) {
                int x = 6 + k * 33;
                piece(g, k, x + (k == 2 ? 0 : 4), y + (tall(CELL[k][0]) == 2 ? 4 : 0), 7, LEAF_DEEP);
                g.setColor(Ui.TEXT);
                g.drawString("" + (k + 3), x + 14, y + 23, TC);
                if (mine && k == cur) {
                    g.setColor(Ui.ACCENT);
                    frame(g, x - 3, y - 3, 34, 28 + lineH, 2);
                }
            }
            if (phase == P_ORDER) s = "이번 판의 순서예요";
            else if (mine) s = "4 6 조각 고르기, 5 정하기";
            if (phase == P_ORDER || mine) color = mine ? Ui.ACCENT : Ui.SUB;
        } else if (phase == P_CHOOSE && me && !handed[0]) {
            String[] names = {"공격", "수비", "짝", "확인", "나무", "맨홀"};
            int[] on = {atk[0], duo[0], wood[0]};
            for (int r = 0; r < 3; r++) {
                int ry = y + r * (lineH + 5);
                if (r == cur) {
                    g.setColor(Ui.ACCENT);
                    Arcade.play(g, 40, ry + lineH / 2, 4);
                }
                for (int c = 0; c < 2; c++) {
                    boolean sel = on[r] == 1 - c;
                    if (sel) {
                        g.setColor(Ui.ACCENT);
                        g.fillRoundRect(58 + c * 80, ry - 2, 64, lineH + 4, 10, 10);
                    }
                    g.setColor(sel ? Ui.INK : Ui.SUB);
                    g.drawString(names[r * 2 + c], 90 + c * 80, ry, TC);
                }
            }
            s = "2 8 줄, 4 6 바꾸기, 5 내기";
            color = Ui.ACCENT;
        } else if (phase == P_CHOOSE) {
            s = "모두 낼 때까지 기다려요";
            color = Ui.SUB;
        } else if (phase == P_OPEN1) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "모두 냈어요", w / 2, y + 8, TC);
            s = "이제 한꺼번에 열어요";
            color = Ui.SUB;
        } else if (phase == P_OPEN2) {
            g.setColor(Ui.ACCENT);
            Arcade.bold(g, "한꺼번에 열었어요", w / 2, y + 8, TC);
            s = "맨홀과 나무부터 놓아요";
            color = Ui.SUB;
        } else {
            int n = 0;
            for (int i = 0; i < P; i++) if (laid[i] == 1) n++;
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "놓은 사람 " + n + "명", w / 2, y + 8, TC);
            s = "이번 판 점수와 모두 더한 점수예요";
            color = Ui.SUB;
        }
        status(g, s, w, bottom, color);
    }

    /** Marking and laying: the seats and their totals, the park, whose turn it is. */
    private void paintPark(Graphics g, int top, int w, int bottom, boolean me) {
        for (int s = 0; s < P; s++) {
            int x = 4 + s * 29;
            if (s == actor) {
                g.setColor(Ui.RAISED);
                g.fillRoundRect(x - 2, top - 1, 29, 18, 8, 8);
            }
            face(g, s, x + 7, top + 8, 6);
            g.setColor(total[s] < 0 ? BAD : Ui.TEXT);
            g.drawString("" + Math.abs(total[s]), x + 15, top, TL);
        }
        int x0 = (w - W * CS) / 2, y0 = top + 20;
        g.setColor(SAND);
        g.fillRect(x0, y0, W * CS, H * CS);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W;) {
                int v = park[y * W + x], x1 = x + 1;
                if (v != 0 && v != TREE) {
                    while (x1 < W && park[y * W + x1] == v) x1++;
                    g.setColor(hue(v - 1));
                    g.fillRect(x0 + x * CS, y0 + y * CS, (x1 - x) * CS, CS);
                }
                x = x1;
            }
        }
        g.setColor(LINE);
        for (int i = 1; i < W; i++) g.drawLine(x0 + i * CS, y0, x0 + i * CS, y0 + H * CS - 1);
        for (int i = 1; i < H; i++) g.drawLine(x0, y0 + i * CS, x0 + W * CS - 1, y0 + i * CS);
        for (int c = 0; c < W * H; c++) {
            int cx = x0 + c % W * CS + CS / 2, cy = y0 + c / W * CS + CS / 2;
            if (park[c] == TREE) {
                g.setColor(Ui.WOOD);
                g.fillRect(cx - 2, cy + 2, 4, 9);
                g.setColor(LEAF);
                g.fillArc(cx - 9, cy - 11, 18, 18, 0, 360);
            } else if (hole[c] != 0) {
                // A manhole shows through the piece on it, with its owner's colour in the middle.
                g.setColor(Ui.TEXT);
                g.fillArc(cx - 8, cy - 8, 16, 16, 0, 360);
                g.setColor(hue(hole[c] - 1));
                g.fillArc(cx - 5, cy - 5, 10, 10, 0, 360);
            }
        }
        for (int s = 0; s < P; s++) {
            if (spot[s] < 0) continue;
            int x = x0 + spot[s] % W * CS, y = y0 + spot[s] / W * CS;
            g.setColor(Ui.PAPER);
            g.fillRoundRect(x + 5, y + 5, CS - 9, CS - 9, 8, 8);
            g.setColor(Ui.INK);
            g.drawString("" + (kind[s] + 3), x + CS / 2 + 1, y + (CS - lineH) / 2, TC);
        }
        boolean mine = me && actor == 0;
        String s = said;
        int color = Ui.TEXT;
        if (mine && phase == P_MARK) {
            g.setColor(Ui.ACCENT);
            frame(g, x0 + ax * CS, y0 + ay * CS, CS + 1, CS + 1, 3);
            if (saidT == 0) {
                s = "5 놓기, # 아무 데나";
                color = Ui.ACCENT;
            }
        } else if (mine && phase == P_LAY) {
            // The piece in hand: dark where it fits, yellow where 수비 cuts it, red where it cannot go.
            int[] c = CELL[kind[0]][turn];
            int m = fit(park, kind[0], turn, ax, ay, atk[0] == 0);
            for (int i = 0; i < c.length; i++) {
                int x = ax + (c[i] & 7), y = ay + (c[i] >> 3);
                if (x < 0 || x >= W || y < 0 || y >= H) continue;
                g.setColor(park[y * W + x] == 0 ? (m < 0 ? Ui.SUB : Ui.TEXT) : m < 0 ? BAD : WARN);
                frame(g, x0 + x * CS + 1, y0 + y * CS + 1, CS - 1, CS - 1, 3);
                if (i == 0) { // its number on a chip of its own: what lies under the piece may be any seat's colour
                    g.setColor(Ui.PAPER);
                    g.fillRoundRect(x0 + x * CS + 5, y0 + y * CS + 5, CS - 9, CS - 9, 8, 8);
                    g.setColor(Ui.INK);
                    g.drawString("" + (kind[0] + 3), x0 + x * CS + CS / 2 + 1, y0 + y * CS + (CS - lineH) / 2, TC);
                }
            }
            if (saidT == 0) {
                s = m > 0 ? "안 맞는 칸은 잘라서 놓아요" : "* 돌리기, 5 놓기, # 포기";
                color = m < 0 ? Ui.SUB : Ui.ACCENT;
            }
        }
        if (actor >= 0) {
            g.setColor(Ui.TEXT);
            String line = phase < P_LAY ? who(actor) + (wood[actor] != 0 ? " 나무를 심을 차례예요" : " 맨홀을 놓을 차례예요")
                : seat(actor) + " " + (kind[actor] + 3) + "번 " + (atk[actor] != 0 ? "공격" : "수비") + (partner[actor] >= 0 ? ", 짝 " + seat(partner[actor]) : "");
            g.drawString(line, w / 2, y0 + H * CS + 3, TC);
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "공원에 잔디 조각을 깔아요", "조각의 숫자가 점수예요", "작은 숫자부터 놓으니까", "큰 조각은 자리가 없을 수 있어요"},
            {"한 판의 차례", "순서를 뽑고 조각을 골라요", "점수가 낮은 사람부터 골라요", "그다음 세 가지를 몰래 정해요", "맨홀과 나무를 먼저 놓고", "작은 숫자 조각부터 깔아요", "세 판의 점수를 더해요"},
            {"공격과 수비", "공격은 놓으면 점수가 두 배예요", "못 놓으면 4점을 잃어요", "수비는 안 맞는 칸을", "두 칸까지 잘라 내고 놓아요", "숫자 칸은 못 잘라요"},
            {"짝과 확인", "짝을 고른 사람끼리 짝이 돼요", "짝의 조각과 맞닿은 변마다", "둘 다 1점씩 얻어요", "확인은 놓은 사람이", "다섯 명 이하면 5점이에요"},
            {"나무와 맨홀", "나무 칸에는 조각을 못 놓아요", "맨홀은 조각으로 덮을 수 있어요", "내 맨홀을 덮으면 1점을 얻고", "남의 맨홀을 덮으면", "1점을 잃어요"},
            {"키와 시간", "2 4 6 8 로 옮겨요", "* 돌리기, 5 놓기, # 포기", "조각은 뒤집을 수 없어요", "고를 때 # 은 그대로 내기예요", "고르기 15초, 놓기 30초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        for (int k = 0; k < KINDS; k++) {
            int x = cx - 112 + k * 33;
            piece(g, k, x + (k == 2 ? 0 : 4), y + (tall(CELL[k][0]) == 2 ? 4 : 0), 7, LEAF);
            g.setColor(Ui.TEXT);
            g.drawString("" + (k + 3), x + 14, y + 24, TC);
        }
        return 26 + lineH;
    }
}
