/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 몰래 응원 달리기 (G51), the person and nine bots at the shared table (Table.java). Five flags, one a colour,
 * run a track of twelve squares. Every seat holds five coins, one of each colour: two it keeps, in secret, and
 * those are the colours it cheers for; the other three go into the box, thirty coins in all.
 *
 * A round: in turn each seat draws three coins from the box and lays them on the three zones as it likes, all
 * three. When everyone has laid, each zone moves one flag: the colour with the most coins in it goes that zone's
 * squares (1, 2 and 4). When several colours share the most, none of them goes and the colour with the next most
 * does; when that is shared too it goes on down, and a zone where nothing is alone moves nobody. The coins go
 * back into the box. Before drawing, a seat may give its turn up, one seat a round: it lays nothing, and next
 * round it is the last to lay and the seat after it the first.
 *
 * The race is over the moment a flag reaches the last square, in whatever zone that was (the zones after it are
 * not moved). The colours are placed by how far they came, and a seat scores for the two it cheered: 3 for the
 * first, 2 for the second, 1 for the third. Colours that share places share those places' points evenly, the
 * whole part: two second flags are 1 each and there is no third.
 *
 * The second way to play, 「웅덩이 길」: the zones are 1, 2 and 3. A flag that stops where others stand climbs on
 * top of them, and the one on top is ahead. A flag that moves carries whatever stands on it. Squares 6 and 11
 * are puddles: a flag that would pass one stops in it.
 *
 * The bots never read what another seat cheers for. 쉬움 lays at random. 보통 tries all 27 ways to lay its three
 * coins and keeps the one after which the zones, as they stand, would move its own colours furthest and the
 * others least: so it feeds its own colour where that wins, and evens out a colour that is not its own. 어려움
 * plays the zones out on a copy of the track and counts places as well, and it keeps count of where every seat
 * has laid which colour (what it lays in the long zone, it likes): a colour that the seats still to lay are taken
 * to cheer for is held to be worth more to stop. 어려움 also gives its turn up whenever it would lay among the
 * first three, to lay last next round: whoever lays last has seen every other coin (alone among 보통 it scored
 * 2.79 on average that way and 2.20 without, ../../test/CheerRaceCheck).
 *
 * What differs from the plan (세부기획 문서의 G51 절), and what it left open:
 * - Giving up is *, not # (# and 0 are the table's: the score board and what has happened so far).
 * - The person draws with 5 (giving up has to come before the draw), then lays coin by coin. A turn is 20 s;
 *   when it runs out the coins are drawn and laid on the zone under the cursor.
 * - Without a seat giving up, the order of a round is the order of the round before.
 * - A race nobody has won after 20 rounds ends there, the flags placed as they stand.
 * - Shared places share the points evenly (the plan gives the case of two second flags only).
 * - In 「웅덩이 길」 a flag carries what stands on it (the plan says only that it climbs on), and the flags on the
 *   start square do not stand on each other.
 * - The score board opens only when the race is over: before that nobody has a score to show.
 */

import javax.microedition.lcdui.Graphics;

final class CheerRace extends Game {
    static final int P = 10, COLORS = 5, ZONES = 3, FINISH = 12, DRAW = 3, WAYS = 27, ROUNDS = 20, POOL_A = 6, POOL_B = 11;
    static final String[] COLOR = {"빨강", "파랑", "초록", "노랑", "보라"}, MARK = {"빨", "파", "초", "노", "보"};
    static final String[] MODE = {"곧은 길", "웅덩이 길"};
    /** Per way to play: how far each zone moves its flag. */
    static final int[][] STEP = {{1, 2, 4}, {1, 2, 3}};
    static final int[] POINTS = {3, 2, 1};
    /** What laying a colour in a zone says about liking it, for 어려움's count: the long zone is where a seat feeds its own. */
    static final int[] LEAN = {-1, 0, 2};
    static final int P_MODE = 0, P_CHEER = 1, P_TURN = 2, P_LAID = 3, P_ZONE = 4, P_MOVE = 5, P_REVEAL = 6, P_END = 7;
    static final int MODE_T = 100, CHEER_T = 200, TURN_T = 200, LAID_T = 5, ZONE_T = 10, MOVE_T = 3, REVEAL_T = 30;
    /** How many ways to lay one think() call weighs. */
    static final int SLICE = 3;

    final Table table = new Table(P);
    /** For the checks: the way to play when a bot sits at seat 0 (-1 = drawn from the seed). The person chooses on the first screen. */
    int want = -1;
    int mode, phase, round, turnAt, wait, gaveUp;
    /** The seats in the order they lay this round; per seat the two colours it cheers for (hidden until the race is over). */
    final int[] order = new int[P];
    final int[][] cheer = new int[P][2];
    /** Coins by colour: in the box, and on each zone. */
    final int[] box = new int[COLORS];
    final int[][] zone = new int[ZONES][COLORS];
    /** Per colour: its flag's square, and how many flags it stands on there (웅덩이 길). */
    final int[] pos = new int[COLORS], lift = new int[COLORS];
    final int[] pts = new int[COLORS], score = new int[P];
    /** The coins the seat whose turn it is has drawn, and how many of them it has laid. */
    final int[] hand = new int[DRAW];
    int nhand, laid;
    /** What the last seat did, for the board's line: its coins and where they went (lastN = 0: it gave its turn up). */
    final int[] lastC = new int[DRAW], lastZ = new int[DRAW];
    int lastSeat, lastN;
    /** The zone being moved, its colour (-1 = none), where that flag was and how far it goes; per zone what went this round. */
    int zi, mover, movedFrom, moved;
    final int[] went = new int[ZONES], far = new int[ZONES];
    /** Per seat and colour: where it has laid that colour so far (LEAN). Public: everyone sees a coin laid. */
    final int[][] lean = new int[P][COLORS];
    // The person's cursors: the way to play, the colour and the colours picked (a bit each), the zone; why a key was refused.
    int cm, cc, picked, cz;
    boolean why;
    // The running bot job.
    private static final int J_CHEER = 0, J_TURN = 1;
    private int job, jobSeat, cand, candBest, candVal;
    private final int[] sp = new int[COLORS], sl = new int[COLORS], tp = new int[COLORS];

    int id() {
        return 51;
    }

    int tags() {
        return tags(SENSE, 0, BUNDLE2);
    }

    String name() {
        return "몰래 응원 달리기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.SUB);
        g.fillRect(cx - 8, cy - 9, 2, 19);
        g.setColor(Ui.HUE[0]);
        g.fillTriangle(cx - 6, cy - 9, cx - 6, cy - 1, cx + 3, cy - 5);
        g.setColor(Ui.HUE[3]);
        g.fillArc(cx + 1, cy + 1, 9, 9, 0, 360);
        g.setColor(Ui.HUE[1]);
        g.fillArc(cx - 4, cy + 3, 7, 7, 0, 360);
    }

    // ---- the rules ----
    /** The colour a zone moves: the one alone at the most coins; where the most is shared, the one alone at the next most, and so on down (-1 = none). */
    static int winner(int[] n) {
        for (int v = P * DRAW; v >= 1; v--) {
            int who = -1, k = 0;
            for (int c = 0; c < COLORS; c++) {
                if (n[c] == v) {
                    who = c;
                    k++;
                }
            }
            if (k == 1) return who;
        }
        return -1;
    }

    /**
     * Colour c goes k squares; returns how far it really went. In 「웅덩이 길」 (m = 1) it stops in a puddle it would
     * pass, takes along what stands on it, and climbs on top of what stands where it stops.
     */
    static int advance(int[] pos, int[] lift, int c, int k, int m) {
        int from = pos[c], to = from + k;
        if (m == 1 && from < POOL_A && to > POOL_A) to = POOL_A;
        else if (m == 1 && from < POOL_B && to > POOL_B) to = POOL_B;
        if (to > FINISH) to = FINISH;
        if (m == 0) {
            pos[c] = to;
            return to - from;
        }
        int base = 0, h = lift[c];
        for (int d = 0; d < COLORS; d++) if (pos[d] == to) base++;
        for (int d = 0; d < COLORS; d++) {
            if (d != c && (from == 0 || pos[d] != from || lift[d] < h)) continue; // the start square is no pile
            lift[d] = base + (d == c ? 0 : lift[d] - h);
            pos[d] = to;
        }
        return to - from;
    }

    /** What each colour is worth as the flags stand: 3, 2, 1 by place (further on, then higher up), shared places sharing their points evenly. */
    static void points(int[] pos, int[] lift, int[] out) {
        for (int c = 0; c < COLORS; c++) {
            int place = 1, same = 0, sum = 0;
            for (int d = 0; d < COLORS; d++) {
                int a = pos[d] * 8 + lift[d], b = pos[c] * 8 + lift[c];
                if (a > b) place++;
                else if (a == b) same++;
            }
            for (int k = place; k < place + same; k++) if (k <= POINTS.length) sum += POINTS[k - 1];
            out[c] = sum / same;
        }
    }

    // ---- the flow ----
    void begin() {
        table.clear();
        for (int s = 0; s < P; s++) {
            cheer[s][0] = cheer[s][1] = -1;
            score[s] = 0;
            order[s] = s;
            for (int c = 0; c < COLORS; c++) lean[s][c] = 0;
        }
        for (int c = 0; c < COLORS; c++) {
            box[c] = pos[c] = lift[c] = pts[c] = 0;
            for (int z = 0; z < ZONES; z++) zone[z][c] = 0;
        }
        for (int z = 0; z < ZONES; z++) went[z] = far[z] = -1;
        round = turnAt = wait = nhand = laid = lastN = zi = moved = movedFrom = cm = cc = picked = cz = 0;
        gaveUp = lastSeat = mover = -1;
        why = false;
        job = jobSeat = cand = candBest = candVal = 0;
        if (bot[0] < 0) {
            mode = 0;
            phase = P_MODE;
            clock(MODE_T);
        } else {
            mode = want >= 0 ? want : rnd.nextInt(1000) & 1;
            cheering();
        }
    }

    /** The way to play is settled: the bots pick their colours (a job), then the person does. */
    private void cheering() {
        time = full = 0;
        phase = P_CHEER;
        job = J_CHEER;
        jobSeat = 0;
        busy = true;
    }

    /** Everyone has kept two coins: the other three of each seat are the box, and a seat drawn from the seed lays first. */
    private void startRace() {
        time = full = 0;
        for (int c = 0; c < COLORS; c++) box[c] = P;
        for (int s = 0; s < P; s++) {
            box[cheer[s][0]]--;
            box[cheer[s][1]]--;
            table.seal(s, true);
        }
        int first = rnd.nextInt(1000) % P;
        for (int i = 0; i < P; i++) order[i] = (first + i) % P;
        round = 0;
        startRound();
    }

    private void startRound() {
        gaveUp = -1;
        turnAt = 0;
        for (int z = 0; z < ZONES; z++) went[z] = far[z] = -1;
        for (int i = 0; i < P; i++) table.say(order[i], (i + 1) + "번");
        nextTurn();
    }

    /** The next seat in the order lays (a job for a bot, the clock for the person), or everyone has and the zones move. */
    private void nextTurn() {
        nhand = laid = 0;
        why = false;
        if (turnAt == P) {
            table.lit(-1);
            zi = 0;
            startZone();
            return;
        }
        int s = order[turnAt];
        table.lit(s);
        phase = P_TURN;
        if (bot[s] < 0) {
            cz = 0;
            clock(TURN_T);
        } else {
            job = J_TURN;
            jobSeat = s;
            cand = -1;
            busy = true;
        }
    }

    /** The seat whose turn it is draws three coins from the box. */
    void draw() {
        for (nhand = 0; nhand < DRAW; nhand++) {
            int all = 0, c = 0;
            for (int i = 0; i < COLORS; i++) all += box[i];
            for (int r = rnd.nextInt(all); r >= box[c]; c++) r -= box[c];
            box[c]--;
            hand[nhand] = c;
        }
        laid = 0;
        sound(Sound.TOGGLE);
    }

    /** Seat s lays its next coin on zone z; with the third its turn is done. */
    void put(int s, int z) {
        int c = hand[laid];
        zone[z][c]++;
        lean[s][c] += LEAN[z];
        lastC[laid] = c;
        lastZ[laid] = z;
        if (++laid < DRAW) {
            sound(Sound.MOVE);
            return;
        }
        lastSeat = s;
        lastN = DRAW;
        table.say(s, "놓음");
        done();
    }

    /** Seat s gives its turn up: it lays nothing, and the order of the next round turns on it. */
    void giveUp(int s) {
        gaveUp = lastSeat = s;
        lastN = 0;
        table.say(s, "포기");
        table.rumour((round + 1) + "판: " + who(s) + " 차례를 포기했어요");
        done();
    }

    private void done() {
        time = full = 0;
        nhand = 0;
        phase = P_LAID;
        wait = LAID_T;
        sound(Sound.GOOD);
    }

    /** The next zone names the colour it moves, or all three have and the round is over. */
    private void startZone() {
        if (zi == ZONES) {
            endRound();
            return;
        }
        mover = went[zi] = winner(zone[zi]);
        phase = P_ZONE;
        wait = ZONE_T;
    }

    /** The zones have moved (or a flag is home): the coins go back into the box, and the next round begins or the race is over. */
    private void endRound() {
        String s = (round + 1) + "판:";
        boolean any = false, home = false;
        for (int z = 0; z < ZONES; z++) {
            for (int c = 0; c < COLORS; c++) {
                box[c] += zone[z][c];
                zone[z][c] = 0;
                home |= pos[c] >= FINISH;
            }
            if (went[z] < 0) continue;
            s += (any ? ", " : " ") + COLOR[went[z]] + " " + far[z] + "칸";
            any = true;
        }
        table.rumour(any ? s : s + " 아무도 못 갔어요");
        if (home || ++round == ROUNDS) {
            finish();
            return;
        }
        if (gaveUp >= 0) { // the seat after the one that gave up is first, the one that gave up last
            int at = 0;
            for (int i = 0; i < P; i++) if (order[i] == gaveUp) at = i;
            int[] old = new int[P];
            System.arraycopy(order, 0, old, 0, P);
            for (int i = 0; i < P; i++) order[i] = old[(at + 1 + i) % P];
        }
        startRound();
    }

    /** The race is over: the colours' points, each seat's score, and the seats open one after another. */
    private void finish() {
        points(pos, lift, pts);
        for (int s = 0; s < P; s++) {
            score[s] = pts[cheer[s][0]] + pts[cheer[s][1]];
            table.seal(s, true);
            table.say(s, null);
        }
        table.lit(-1);
        table.open();
        phase = P_REVEAL;
        wait = REVEAL_T;
        sound(Sound.BIG);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (code == '#' && phase < P_REVEAL) return; // no score to show before the end
        if (table.key(code)) return;
        boolean side = act == LEFT || act == RIGHT;
        if (phase == P_MODE) {
            if (side) cm = 1 - cm;
            else if (act == FIRE) {
                mode = cm;
                cheering();
            }
        } else if (phase == P_CHEER) {
            if (side) {
                cc = (cc + (act == LEFT ? COLORS - 1 : 1)) % COLORS;
            } else if (act == FIRE) {
                picked ^= 1 << cc;
                sound(Sound.TOGGLE);
                if (bits(picked) == 2) kept();
            }
        } else if (phase == P_TURN && bot[order[turnAt]] < 0) {
            if (nhand == 0) {
                if (code == '*') {
                    why = gaveUp >= 0;
                    if (!why) giveUp(0);
                } else if (act == FIRE) {
                    draw();
                }
            } else if (side) {
                cz = (cz + (act == LEFT ? ZONES - 1 : 1)) % ZONES;
            } else if (act == FIRE) {
                put(0, cz);
            }
        }
    }

    private static int bits(int x) {
        int n = 0;
        for (; x != 0; x >>= 1) n += x & 1;
        return n;
    }

    /** The person's two colours are picked (the bits of picked): the race begins. */
    private void kept() {
        for (int c = 0, k = 0; c < COLORS; c++) if ((picked >> c & 1) != 0) cheer[0][k++] = c;
        startRace();
    }

    void tick() {
        if (phase == P_MODE) {
            if (timeUp()) {
                mode = cm;
                cheering();
            }
        } else if (phase == P_CHEER) {
            if (bot[0] >= 0) {
                startRace(); // the bots' job is done and a bot sits at seat 0 too
            } else if (timeUp()) { // out of time: what is missing is drawn
                while (bits(picked) < 2) picked |= 1 << rnd.nextInt(COLORS);
                kept();
            }
        } else if (phase == P_TURN) {
            if (timeUp()) { // out of time: the coins are drawn and go where the cursor is
                if (nhand == 0) draw();
                while (phase == P_TURN) put(0, cz);
            }
        } else if (phase == P_LAID) {
            if (--wait == 0) {
                turnAt++;
                nextTurn();
            }
        } else if (phase == P_ZONE) {
            if (--wait > 0) return;
            if (mover < 0) {
                zi++;
                startZone();
            } else {
                movedFrom = pos[mover];
                moved = far[zi] = advance(pos, lift, mover, STEP[mode][zi], mode);
                phase = P_MOVE;
                wait = MOVE_T * moved + ZONE_T / 2;
                sound(Sound.MOVE);
            }
        } else if (phase == P_MOVE) {
            if (--wait > 0) return;
            if (pos[mover] >= FINISH) { // the zones after this one are not moved
                endRound();
            } else {
                zi++;
                startZone();
            }
        } else if (phase == P_REVEAL) {
            if (table.opened() < P) {
                table.opening();
                for (int s = 0; s < table.opened(); s++) table.say(s, score[s] + "점");
            } else if (--wait == 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    // ---- the bots ----
    boolean think() {
        int s = jobSeat;
        if (job == J_CHEER) {
            while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
            if (jobSeat < P) {
                int a = rnd.nextInt(COLORS), b = (a + 1 + rnd.nextInt(COLORS - 1)) % COLORS;
                cheer[jobSeat][0] = Math.min(a, b);
                cheer[jobSeat][1] = Math.max(a, b);
                table.seal(jobSeat, true);
                jobSeat++;
                return false;
            }
            if (bot[0] < 0) {
                cc = picked = 0;
                clock(CHEER_T);
            }
            return true; // a bot at seat 0: tick() starts the race
        }
        if (cand < 0) {
            if (gaveUp < 0 && quits(s)) {
                giveUp(s);
                return true;
            }
            draw();
            cand = 0;
            if (bot[s] == EASY) {
                candBest = rnd.nextInt(WAYS);
                cand = WAYS;
            }
            return false;
        }
        for (int i = 0; i < SLICE && cand < WAYS; i++, cand++) {
            int v = value(s, cand) * 8 + rnd.nextInt(8); // ways that come out equal are taken in a different order every time
            if (cand == 0 || v > candVal) {
                candVal = v;
                candBest = cand;
            }
        }
        if (cand < WAYS) return false;
        for (int x = candBest; phase == P_TURN; x /= ZONES) put(s, x % ZONES);
        return true;
    }

    /** Whether bot s gives its turn up (nobody has this round): 쉬움 now and then, 어려움 whenever it would lay among the first three, to lay last next round. */
    private boolean quits(int s) {
        if (bot[s] == EASY) return rnd.nextInt(30) == 0;
        return bot[s] == HARD && turnAt < 3 && round < ROUNDS - 1;
    }

    /** The colour seat t is taken to cheer for, first (k = 0) or second: by where it has laid which colour (-1: nothing it has laid says so). */
    private int liked(int t, int k) {
        int a = 0, b = -1;
        for (int c = 1; c < COLORS; c++) if (lean[t][c] > lean[t][a]) a = c;
        for (int c = 0; c < COLORS; c++) if (c != a && (b < 0 || lean[t][c] > lean[t][b])) b = c;
        int c = k == 0 ? a : b;
        return lean[t][c] > 0 ? c : -1;
    }

    /**
     * What bot s thinks of laying its three coins the way {@code a} says (coin i on zone a / 3^i % 3). It reads the
     * zones, the flags, the order, where coins were laid by whom, and its own two colours: nothing another seat hides.
     */
    int value(int s, int a) {
        int m0 = cheer[s][0], m1 = cheer[s][1], v = 0;
        for (int i = 0, x = a; i < DRAW; i++, x /= ZONES) zone[x % ZONES][hand[i]]++;
        if (bot[s] == NORMAL) {
            for (int z = 0; z < ZONES; z++) {
                int w = winner(zone[z]);
                if (w >= 0) v += STEP[mode][z] * (w == m0 || w == m1 ? 3 : -1);
            }
        } else {
            System.arraycopy(pos, 0, sp, 0, COLORS);
            System.arraycopy(lift, 0, sl, 0, COLORS);
            int top = 0;
            for (int z = 0; z < ZONES; z++) {
                int w = winner(zone[z]);
                if (w < 0) continue;
                advance(sp, sl, w, STEP[mode][z], mode);
                if (sp[w] >= FINISH) break;
            }
            points(sp, sl, tp);
            for (int c = 0; c < COLORS; c++) {
                boolean own = c == m0 || c == m1;
                int w = own ? 6 : -2;
                for (int i = turnAt + 1; !own && i < P; i++) if (liked(order[i], 0) == c || liked(order[i], 1) == c) w--; // those still to lay will push it
                v += w * (sp[c] - pos[c]);
                top = Math.max(top, sp[c]);
            }
            v += (top >= FINISH ? 60 : top >= 8 ? 12 : 4) * (tp[m0] + tp[m1]);
        }
        for (int i = 0, x = a; i < DRAW; i++, x /= ZONES) zone[x % ZONES][hand[i]]--;
        return v;
    }

    // ---- result ----
    String round() {
        return phase < P_TURN ? null : Math.min(round + 1, ROUNDS) + "판";
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (score[s] > score[seat]) p++;
        return p;
    }

    String note(int seat) {
        return COLOR[cheer[seat][0]] + " " + COLOR[cheer[seat][1]] + " " + score[seat] + "점";
    }

    int score() {
        return score[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    private static final int TX = 3, CW = 18, LANE = 13, ZW = 78;

    /** A coin of colour c, its first syllable on it: a colour is never told by its colour alone. */
    static void coin(Graphics g, int c, int cx, int cy) {
        g.setColor(Ui.HUE[c]);
        g.fillArc(cx - 6, cy - 6, 13, 13, 0, 360);
        g.setColor(Ui.INK);
        g.drawString(MARK[c], cx, cy - 6, TC);
    }

    /** The track: thirteen squares from the start to the last, each flag in its colour's row (곧은 길) or on its pile (웅덩이 길). */
    private void track(Graphics g, int y) {
        g.setColor(Ui.LINE);
        g.fillRect(TX, y, 13 * CW + 1, COLORS * LANE + 2);
        for (int q = 0; q <= FINISH; q++) {
            g.setColor(q == FINISH ? Ui.GOOD_BG : mode == 1 && (q == POOL_A || q == POOL_B) ? Ui.KIND_BG[0] : q == 0 ? Ui.RAISED : Ui.CARD);
            g.fillRect(TX + q * CW + 1, y + 1, CW - 1, COLORS * LANE);
        }
        for (int c = 0; c < COLORS; c++) {
            int at = pos[c];
            // while a zone's flag is on its way, it and what it carries are drawn a square further every MOVE_T ticks
            if (phase == P_MOVE && pos[c] == pos[mover] && (c == mover || mode == 1 && movedFrom > 0 && lift[c] > lift[mover]))
                at = Math.min(pos[c], movedFrom + moved - (wait - ZONE_T / 2 + MOVE_T - 1) / MOVE_T);
            int row = mode == 1 && pos[c] > 0 ? COLORS - 1 - lift[c] : c;
            coin(g, c, TX + at * CW + CW / 2, y + 1 + row * LANE + LANE / 2);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, myTurn = me && phase == P_TURN && order[turnAt] == 0;
        table.paint(g, top);
        int by = Table.boardTop(top), my = Table.mineTop(bottom);
        String s = null, hint = null;
        int color = Ui.SUB;
        if (phase == P_MODE) {
            for (int m = 0; m < 2; m++) {
                Ui.block(g, 8 + m * 116, by + 8, 108, 24, m == cm ? Ui.ACCENT : Ui.RAISED, m == cm ? Ui.ACCENT_LIP : Ui.LIP);
                g.setColor(m == cm ? Ui.INK : Ui.TEXT);
                g.drawString(MODE[m], 62 + m * 116, by + 14, TC);
            }
            g.setColor(Ui.TEXT);
            g.drawString(cm == 0 ? "구역은 1칸, 2칸, 4칸이에요" : "구역은 1칸, 2칸, 3칸이에요", w / 2, by + 46, TC);
            g.setColor(Ui.SUB);
            g.drawString(cm == 0 ? "깃발은 겹쳐 서도 나란히 가요" : "멈춘 칸의 깃발 위에 업혀요", w / 2, by + 62, TC);
            g.drawString(cm == 0 ? "먼저 끝 칸에 닿으면 끝나요" : "여섯째와 열한째 칸은 웅덩이예요", w / 2, by + 78, TC);
            hint = "4 6 길 고르기  5 정하기";
        } else if (phase == P_CHEER) {
            g.setColor(Ui.TEXT);
            g.drawString("응원할 색 둘을 몰래 골라요", w / 2, by + 10, TC);
            for (int c = 0; c < COLORS; c++) {
                int x = 12 + c * 44;
                boolean on = (picked >> c & 1) != 0;
                Ui.pill(g, x, by + 34, 40, 40, on ? Ui.RAISED : Ui.CARD);
                coin(g, c, x + 20, by + 48);
                g.setColor(on ? Ui.TEXT : Ui.SUB);
                g.drawString(on ? "응원" : COLOR[c], x + 20, by + 58, TC);
                if (me && !busy && c == cc) {
                    g.setColor(Ui.ACCENT);
                    frame(g, x - 1, by + 33, 42, 42, 2);
                }
            }
            g.setColor(Ui.SUB);
            g.drawString("남은 동전 셋은 상자에 들어가요", w / 2, by + 86, TC);
            hint = busy ? "모두 색을 고르고 있어요" : "4 6 색  5 고르기";
        } else {
            track(g, by + 1);
            int zy = by + 70;
            for (int z = 0; z < ZONES; z++) {
                int x = 2 + z * (ZW + 1), win = winner(zone[z]);
                Ui.panel(g, x, zy, ZW, 44);
                g.setColor(Ui.TEXT);
                Arcade.bold(g, STEP[mode][z] + "칸 구역", x + ZW / 2, zy + 2, TC);
                for (int c = 0; c < COLORS; c++) {
                    int cx = x + 9 + c * 15, n = zone[z][c];
                    coin(g, c, cx, zy + 21);
                    g.setColor(n == 0 ? Ui.FAINT : c == win ? Ui.TEXT : Ui.SUB);
                    if (c == win) Arcade.bold(g, "" + n, cx, zy + 29, TC);
                    else g.drawString("" + n, cx, zy + 29, TC);
                }
                if (myTurn && nhand > 0 && z == cz || (phase == P_ZONE || phase == P_MOVE) && z == zi) {
                    g.setColor(myTurn ? Ui.ACCENT : GOOD);
                    frame(g, x - 1, zy - 1, ZW + 2, 46, 2);
                }
            }
            if (phase == P_ZONE || phase == P_MOVE) {
                s = STEP[mode][zi] + "칸 구역: " + (mover < 0 ? "아무도 못 가요" : COLOR[mover] + " 깃발이 " + (phase == P_MOVE ? moved : STEP[mode][zi]) + "칸 가요");
                color = Ui.TEXT;
            } else if (phase >= P_REVEAL) {
                s = "달리기가 끝났어요";
                for (int c = 0; c < COLORS; c++) if (pts[c] == POINTS[0]) s = COLOR[c] + " 깃발이 1등이에요";
                color = Ui.TEXT;
            } else if (lastSeat >= 0 && (phase == P_LAID || !myTurn)) {
                s = who(lastSeat) + (lastN == 0 ? " 차례를 포기했어요" : "");
                for (int i = 0; i < lastN; i++) s += (i == 0 ? " " : ", ") + COLOR[lastC[i]] + " " + STEP[mode][lastZ[i]] + "칸";
            }
            if (s != null) {
                g.setColor(color);
                g.drawString(s, w / 2, by + 115, TC);
            }
            if (myTurn) hint = why ? "이번 판은 이미 한 명이 쉬어요" : nhand == 0 ? "5 동전 뽑기  * 차례 포기" : "4 6 구역  5 놓기";
            else if (phase == P_TURN) hint = who(order[turnAt]) + " 동전을 놓고 있어요";
            else if (phase == P_REVEAL || phase == P_END) hint = "응원한 색을 모두 열었어요";
            else if (phase == P_ZONE || phase == P_MOVE) hint = "구역마다 가장 많은 색이 가요";
        }
        // what is the person's: the two colours it cheers for, the coins in hand, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 응원", 30, my + 6, TL);
        for (int k = 0; k < 2; k++) if (cheer[0][k] >= 0) coin(g, cheer[0][k], 86 + k * 16, my + 12);
        if (phase >= P_TURN) {
            int all = 0;
            for (int c = 0; c < COLORS; c++) all += box[c];
            g.setColor(Ui.SUB);
            g.drawString("상자 " + all + "개", w - 12, my + 6, TR);
            if (myTurn && nhand > 0) {
                g.drawString("뽑은 동전", 12, my + 23, TL);
                for (int i = laid; i < nhand; i++) coin(g, hand[i], 76 + (i - laid) * 18, my + 29);
                g.setColor(Ui.ACCENT);
                frame(g, 68, my + 21, 17, 17, 2);
            } else if (phase < P_REVEAL) {
                g.drawString((round + 1) + "판째, 0 은 지난 일 보기", 12, my + 23, TL);
            } else {
                g.setColor(Ui.TEXT);
                g.drawString("내 점수 " + score[0] + "점, # 점수판", 12, my + 23, TL);
            }
        }
        if (hint != null) {
            g.setColor(myTurn || phase == P_MODE || phase == P_CHEER && !busy ? (why ? WARN : Ui.ACCENT) : Ui.SUB);
            g.drawString(hint, w / 2, my + 41, TC);
        }
        table.paintOver(g, this, top, bottom, score, "점");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "깃발 다섯이 열두 칸 길을 달려요", "나는 두 색을 몰래 응원해요", "응원한 색이 1등이면 3점", "2등이면 2점, 3등이면 1점이에요", "두 색의 점수를 더해서", "가장 높으면 이겨요"},
            {"동전 놓기", "차례마다 상자에서 동전 셋을 뽑아", "세 구역에 마음대로 놓아요", "모두 놓으면 구역마다", "동전이 가장 많은 색이 가요", "1칸, 2칸, 4칸 구역이에요"},
            {"겹치면", "가장 많은 색이 여럿이면", "그 색들은 못 가요", "그다음으로 많은 색이 가요", "그것도 겹치면 더 아래로 가고", "전부 겹치면 아무도 못 가요"},
            {"차례 포기", "동전을 뽑기 전에 * 를 누르면", "이번 차례를 쉬어요", "한 판에 한 명만 쉴 수 있어요", "쉰 사람은 다음 판 맨 끝 차례", "그다음 사람이 첫 차례예요", "맨 끝은 남이 놓은 걸 다 봐요"},
            {"웅덩이 길", "구역이 1칸, 2칸, 3칸이에요", "멈춘 칸에 다른 깃발이 있으면", "그 위에 업혀요, 위가 앞이에요", "업힌 깃발은 함께 가요", "여섯째와 열한째 칸은 웅덩이라", "지나가다 거기서 멈춰요"},
            {"끝과 키", "한 색이 끝 칸에 닿으면 끝나요", "공동 2등은 1점씩, 3등은 0점", "4 6 구역, 5 뽑기와 놓기", "0 은 지난 일을 보여 줘요", "차례는 20초예요", "시간이 다 되면 고른 구역에 놓여요"},
        };
    }

    /** One zone as an example: the two colours that share the most stay, the one alone below them goes. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 2) return 0;
        int[] n = {3, 3, 2, 0, 1};
        Ui.panel(g, cx - ZW / 2, y, ZW, 30);
        for (int c = 0; c < COLORS; c++) {
            int x = cx - ZW / 2 + 9 + c * 15;
            coin(g, c, x, y + 8);
            g.setColor(c == winner(n) ? Ui.TEXT : Ui.SUB);
            g.drawString("" + n[c], x, y + 16, TC);
        }
        g.setColor(GOOD);
        frame(g, cx - ZW / 2 + 31, y, 17, 30, 2);
        return 34;
    }
}
