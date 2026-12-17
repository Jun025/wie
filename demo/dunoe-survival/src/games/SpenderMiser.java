/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 큰손과 구두쇠 (G43), the person and five bots, on the shared table of many (Table.java). Everyone starts with
 * 150 in notes: ten 1s, ten 5s, four 10s and one 50. There is no change: an amount is the notes it is paid in.
 * Each of nine rounds everyone pays, in secret, what it likes into two boxes, 넣기 (put) and 베풀기 (give). Then
 * only the two sums are shown, and two names:
 *   - the 큰손 mark goes to whoever put the most. When several put the most, none of them gets it and it goes to
 *     whoever put the next most (and so on down: the highest amount only one seat put). Nobody who put 0 gets it.
 *   - the 구두쇠 mark goes to whoever gave the least, all of them when several did; 0 is the least there is. The
 *     round's 큰손 is spared: the least is looked for among the other five.
 * After nine rounds whoever has the most 구두쇠 marks is last, however many 큰손 marks it has. Of the rest, the
 * most 큰손 marks wins (level: fewer 구두쇠 marks). Money left over is worth nothing.
 *
 * What a seat never learns is another seat's amounts, so neither what another has left. The bots make up their
 * minds before the person does, each from its own notes, the sums of the round before and the round's number:
 * decide() reads nothing else (../../test/SpenderMiserCheck holds that, and that the screen shows no amount but
 * the person's own). Every bot keeps the 50 apart and puts it in whole in one round, any round as likely as
 * another. 쉬움 spreads the rest evenly over the rounds left, some to each box. 보통 takes one seat's share of
 * the last sums and pays a little over it into both, as far as an even share and a half goes. 어려움 gives one
 * or two over the round number of 5s a seat's share comes to (so it stands clear of whoever gave just that, and
 * its 1s last the game), puts nothing in most rounds and what it can spare in a few.
 *
 * Settled here, not in the plan: the 큰손 being spared means the least giver is found among the others (so every
 * round has a 구두쇠); 20 s to pay, and out of time the person pays what it had set, with one of its smallest
 * notes into 베풀기 if that box was empty; the two names come up one after the other once the sums are counted.
 */

import javax.microedition.lcdui.Graphics;

final class SpenderMiser extends Game {
    static final int P = 6, ROUNDS = 9, PUT = 0, GIVE = 1, NOTES = 4;
    static final int[] NOTE = {1, 5, 10, 50}, PURSE = {10, 10, 4, 1};
    static final String[] BOX = {"넣기", "베풀기"};
    static final int P_DEAL = 0, P_PICK = 1, P_OPEN = 2, P_BIG = 3, P_SMALL = 4, P_END = 5;
    static final int PICK_T = 200, BIG_T = 15, SMALL_T = 25;

    final Table table = new Table(P);
    /** Per seat: the notes it has, by kind; the notes it pays into each box this round; its marks so far. */
    final int[][] held = new int[P][NOTES];
    final int[][][] plan = new int[P][2][NOTES];
    final int[] spender = new int[P], miser = new int[P];
    /** Round by round, what everyone is shown: the two sums, who got the 큰손 mark (-1 = nobody), who got 구두쇠 marks (a bit a seat). */
    final int[][] sums = new int[ROUNDS][2];
    final int[] spenderOf = new int[ROUNDS], misersOf = new int[ROUNDS];
    /** The person's hand while it pays: the notes set for each box, the box and the kind of note the cursor is on. */
    final int[][] sel = new int[2][NOTES];
    int phase, round, wait, box, cd, jobSeat;

    int id() {
        return 43;
    }

    int tags() {
        return tags(SENSE, 0, BUNDLE2);
    }

    String name() {
        return "큰손과 구두쇠";
    }

    int seats() {
        return P;
    }

    static void note(Graphics g, int x, int y, int k) {
        Ui.pill(g, x, y, 22, 16, Ui.PAPER_DIM);
        g.setColor(Ui.INK);
        g.drawString("" + NOTE[k], x + 11, y + 2, TC);
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[SENSE - 1]);
        g.fillRoundRect(cx - 10, cy - 9, 13, 9, 3, 3);
        g.setColor(Ui.PAPER_DIM);
        g.fillRoundRect(cx - 3, cy - 3, 13, 9, 3, 3);
        g.setColor(Ui.ACCENT);
        g.fillArc(cx - 9, cy + 2, 8, 8, 0, 360);
        g.setColor(Ui.INK);
        g.fillRect(cx + 2, cy, 3, 3);
    }

    void begin() {
        table.clear();
        for (int s = 0; s < P; s++) {
            spender[s] = miser[s] = 0;
            for (int k = 0; k < NOTES; k++) held[s][k] = PURSE[k];
        }
        for (int r = 0; r < ROUNDS; r++) {
            sums[r][PUT] = sums[r][GIVE] = misersOf[r] = 0;
            spenderOf[r] = -1;
        }
        round = 0;
        marks();
        startRound();
    }

    private void marks() {
        for (int s = 0; s < P; s++) table.say(s, "큰" + spender[s] + "구" + miser[s]);
    }

    private void startRound() {
        for (int s = 0; s < P; s++) {
            table.seal(s, false);
            for (int k = 0; k < NOTES; k++) plan[s][PUT][k] = plan[s][GIVE][k] = 0;
        }
        for (int k = 0; k < NOTES; k++) sel[PUT][k] = sel[GIVE][k] = 0;
        box = PUT;
        cd = 0;
        table.lit(-1);
        phase = P_DEAL;
        jobSeat = 0;
        busy = true;
    }

    /** The bots' job at the start of a round: each makes up its mind, a seat a call, before the person does. */
    boolean think() {
        while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
        if (jobSeat < P) {
            decide(jobSeat);
            table.seal(jobSeat, true);
            jobSeat++;
            return false;
        }
        phase = P_PICK;
        if (bot[0] < 0) clock(PICK_T);
        else open();
        return true;
    }

    // ---- money ----
    static int worth(int[] notes) {
        int v = 0;
        for (int k = 0; k < NOTES; k++) v += notes[k] * NOTE[k];
        return v;
    }

    /** Whether {@code amount} can be paid in the notes {@code notes}, there being no change; {@code out} (if given) gets one way to, the bigger notes first. */
    static boolean makes(int[] notes, int amount, int[] out) {
        if (amount < 0) return false;
        for (int a = Math.min(notes[3], amount / 50); a >= 0; a--) {
            for (int b = Math.min(notes[2], (amount - 50 * a) / 10); b >= 0; b--) {
                int rest = amount - 50 * a - 10 * b;
                for (int c = Math.min(notes[1], rest / 5); c >= 0; c--) {
                    if (rest - 5 * c > notes[0]) break; // fewer 5s only needs more 1s
                    if (out != null) {
                        out[3] = a;
                        out[2] = b;
                        out[1] = c;
                        out[0] = rest - 5 * c;
                    }
                    return true;
                }
            }
        }
        return false;
    }

    /** The amount nearest {@code want} that the notes can pay; of two as near, the higher one if {@code up}. */
    static int near(int[] notes, int want, boolean up) {
        want = Math.max(0, Math.min(worth(notes), want));
        for (int d = 0;; d++) {
            if (makes(notes, up ? want + d : want - d, null)) return up ? want + d : want - d;
            if (makes(notes, up ? want - d : want + d, null)) return up ? want - d : want + d;
        }
    }

    /** Seat {@code s} pays these notes into the two boxes this round. Refused, with nothing changed, if it does not have them. */
    boolean hand(int s, int[] put, int[] give) {
        if (phase != P_DEAL && phase != P_PICK) return false;
        for (int k = 0; k < NOTES; k++) if (put[k] < 0 || give[k] < 0 || put[k] + give[k] > held[s][k]) return false;
        for (int k = 0; k < NOTES; k++) {
            plan[s][PUT][k] = put[k];
            plan[s][GIVE][k] = give[k];
        }
        table.seal(s, true);
        return true;
    }

    // ---- the two marks ----
    /** Who gets the 큰손 mark for these amounts put: the seat that alone put the highest amount only one seat put, 0 never counting. -1 = nobody. */
    static int topPutter(int[] put) {
        for (int under = Integer.MAX_VALUE;;) {
            int most = 0, who = -1, n = 0;
            for (int s = 0; s < put.length; s++) if (put[s] < under && put[s] > most) most = put[s];
            if (most == 0) return -1;
            for (int s = 0; s < put.length; s++) {
                if (put[s] != most) continue;
                who = s;
                n++;
            }
            if (n == 1) return who;
            under = most;
        }
    }

    /** Who gets a 구두쇠 mark for these amounts given, a bit a seat: everyone who gave the least, the seat {@code spared} (the round's 큰손, -1 = none) left out. */
    static int leastGivers(int[] give, int spared) {
        int least = Integer.MAX_VALUE, mask = 0;
        for (int s = 0; s < give.length; s++) if (s != spared && give[s] < least) least = give[s];
        for (int s = 0; s < give.length; s++) if (s != spared && give[s] == least) mask |= 1 << s;
        return mask;
    }

    // ---- the bots ----
    /**
     * What bot {@code s} pays this round, into plan[s]. It reads its own notes, the round's number and the two sums of
     * the round before: no other seat's amounts or notes. One draw from the seed, whatever it decides.
     *
     * The 50 is a third of the money in one note, so every bot keeps it out of its reckoning and puts it in whole
     * in one round, any of those left as likely as another (the last one for sure). The rest it spreads.
     */
    void decide(int s) {
        int r = rnd.nextInt(1000), lvl = bot[s] < 0 ? level() : bot[s], left = ROUNDS - round;
        int[] small = {held[s][0], held[s][1], held[s][2], 0};
        int per = worth(small) / left;
        int putShare = round == 0 ? 8 : sums[round - 1][PUT] / P, giveShare = round == 0 ? 5 : sums[round - 1][GIVE] / P;
        boolean push = held[s][3] > 0 && r / 100 % left == 0;
        int put, give;
        if (lvl == EASY) { // an even share of what it has, some of it to each box
            give = per * (30 + r % 41) / 100;
            put = per - give;
        } else if (lvl == NORMAL) { // a little over one seat's share of the last sums, as far as an even share and a half goes
            give = Math.min(giveShare + 1 + r % 4, per * (40 + r % 31) / 100);
            put = Math.min(putShare + 1 + r / 7 % 12, Math.max(0, per * 3 / 2 - give));
        } else { // one over the round number of 5s a seat's share comes to, so that it stands clear of those who gave just that; and all it can spare into a few rounds
            give = Math.min(5 * ((giveShare + 4) / 5) + (small[0] > 0 ? 1 + r / 7 % 2 : 0), Math.max(per, 6));
            int spare = worth(small) - left * give, pushes = Math.max(1, (left + 1) / 3);
            put = push || r % 100 < 30 ? Math.max(0, Math.max(spare / pushes, Math.min(spare, 2 * putShare + 6)) + r / 14 % 5) : 0;
        }
        if (left == 1) put = worth(small); // the last round: what is left is worth nothing
        give = near(small, give, true);
        makes(small, give, plan[s][GIVE]);
        for (int k = 0; k < NOTES; k++) small[k] -= plan[s][GIVE][k];
        makes(small, near(small, put, lvl == HARD), plan[s][PUT]);
        if (push) plan[s][PUT][3] = 1;
    }

    // ---- a round ----
    /** Everyone has paid: the notes are gone, the sums are counted and the two marks are found. */
    void open() {
        if (phase != P_PICK) return;
        int[] put = new int[P], give = new int[P];
        sums[round][PUT] = sums[round][GIVE] = 0;
        for (int s = 0; s < P; s++) {
            put[s] = worth(plan[s][PUT]);
            give[s] = worth(plan[s][GIVE]);
            sums[round][PUT] += put[s];
            sums[round][GIVE] += give[s];
            for (int k = 0; k < NOTES; k++) held[s][k] -= plan[s][PUT][k] + plan[s][GIVE][k];
            table.seal(s, true);
        }
        spenderOf[round] = topPutter(put);
        misersOf[round] = leastGivers(give, spenderOf[round]);
        time = full = 0;
        table.open();
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    private static String count(int n) {
        return n == 2 ? "둘" : n == 3 ? "셋" : n == 4 ? "넷" : "다섯";
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (table.key(code)) return;
        if (phase != P_PICK) return;
        if (code == '*') {
            box = 1 - box;
            sound(Sound.TOGGLE);
        } else if (act == UP || act == DOWN) {
            cd = (cd + (act == UP ? NOTES - 1 : 1)) % NOTES;
            sound(Sound.MOVE);
        } else if (act == LEFT) {
            if (sel[box][cd] > 0) sel[box][cd]--;
        } else if (act == RIGHT) {
            if (sel[box][cd] + sel[1 - box][cd] < held[0][cd]) sel[box][cd]++;
        } else if (act == FIRE) {
            if (hand(0, sel[PUT], sel[GIVE])) open();
        }
    }

    void tick() {
        if (phase == P_PICK) {
            if (!timeUp()) return;
            if (worth(sel[GIVE]) == 0) { // out of time with nothing to give: one of the smallest notes not set for the other box
                for (int k = 0; k < NOTES; k++) {
                    if (sel[PUT][k] >= held[0][k]) continue;
                    sel[GIVE][k]++;
                    break;
                }
            }
            hand(0, sel[PUT], sel[GIVE]);
            open();
        } else if (phase == P_OPEN) {
            if (!table.opening()) return;
            int who = spenderOf[round];
            if (who >= 0) spender[who]++;
            marks();
            table.lit(who);
            phase = P_BIG;
            wait = BIG_T;
            sound(who == 0 && bot[0] < 0 ? Sound.GOOD : Sound.MOVE);
        } else if (phase == P_BIG && --wait == 0) {
            int mask = misersOf[round], n = 0;
            String names = "";
            for (int s = 0; s < P; s++) {
                if ((mask >> s & 1) == 0) continue;
                miser[s]++;
                names += " " + seat(s);
                n++;
            }
            marks();
            table.lit(-1);
            table.rumour((round + 1) + "판 큰손 " + (spenderOf[round] < 0 ? "없음" : seat(spenderOf[round])) + ", 구두쇠" + (n > 2 ? " " + count(n) : names));
            phase = P_SMALL;
            wait = SMALL_T;
            sound((mask & 1) != 0 && bot[0] < 0 ? Sound.BAD : Sound.MOVE);
        } else if (phase == P_SMALL && --wait == 0) {
            table.shut();
            if (++round == ROUNDS) {
                phase = P_END;
                over = true;
            } else {
                startRound();
            }
        }
    }

    String round() {
        return Math.min(round + 1, ROUNDS) + "/" + ROUNDS;
    }

    /** Whether seat {@code s} is at the bottom as the marks stand: it has the most 구두쇠 marks, and somebody has one. */
    boolean bottom(int s) {
        int most = 0;
        for (int o = 0; o < P; o++) most = Math.max(most, miser[o]);
        return most > 0 && miser[s] == most;
    }

    int place(int seat) {
        int last = 0, p = 1;
        for (int s = 0; s < P; s++) if (bottom(s)) last++;
        if (bottom(seat)) return P - last + 1;
        for (int s = 0; s < P; s++) {
            if (bottom(s)) continue;
            if (spender[s] > spender[seat] || spender[s] == spender[seat] && miser[s] < miser[seat]) p++;
        }
        return p;
    }

    String note(int seat) {
        return "큰손 " + spender[seat] + " 구두쇠 " + miser[seat];
    }

    int score() {
        return spender[0];
    }

    String scoreText(int v) {
        return "큰손 표 " + v + "장";
    }

    // ---- painting ----
    /** A sum as it is shown: while the seats open it climbs evenly with how many have, never by whose amount came in. */
    private int counted(int b) {
        int sum = sums[Math.min(round, ROUNDS - 1)][b];
        return phase == P_OPEN ? sum * table.opened() / P : sum;
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, picking = me && phase == P_PICK;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom), now = Math.min(round, ROUNDS - 1);
        for (int b = 0; b < 2; b++) {
            int x = 6 + b * 116, pw = 112;
            Ui.panel(g, x, y, pw, 56);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, BOX[b], x + pw / 2, y + 4, TC);
            if (phase < P_OPEN) {
                g.setColor(Ui.SUB);
                g.drawString(b == PUT ? "가장 많으면 큰손" : "가장 적으면 구두쇠", x + pw / 2, y + 22, TC);
                continue;
            }
            g.setColor(Ui.TEXT);
            g.drawString("모두 " + counted(b), x + pw / 2, y + 20, TC);
            if (b == PUT && phase >= P_BIG) {
                int who = spenderOf[now];
                if (who >= 0) face(g, who, x + 20, y + 44, 6);
                g.setColor(who >= 0 ? Ui.ACCENT : Ui.SUB);
                g.drawString(who >= 0 ? "큰손 " + seat(who) : "큰손 없음", who >= 0 ? x + 32 : x + pw / 2, y + 38, who >= 0 ? TL : TC);
            } else if (b == GIVE && phase >= P_SMALL) {
                g.setColor(Ui.BAD);
                g.drawString("구두쇠", x + 6, y + 38, TL);
                for (int s = 0, n = 0; s < P; s++) if ((misersOf[now] >> s & 1) != 0) face(g, s, x + 50 + 13 * n++, y + 44, 5);
            }
        }
        // the rounds so far: what was put and who got the mark, what was given and who got that one
        int hy = y + 60;
        Ui.panel(g, 4, hy - 2, w - 8, 58);
        g.setColor(Ui.SUB);
        g.drawString("넣", 8, hy, TL);
        g.drawString("베", 8, hy + 27, TL);
        for (int r = 0; r < ROUNDS; r++) {
            int cx = 37 + r * 23;
            boolean put = r < round || r == round && phase >= P_BIG, give = r < round || r == round && phase >= P_SMALL;
            if (!put) {
                g.setColor(Ui.FAINT);
                g.drawString("" + (r + 1), cx, hy, TC);
                continue;
            }
            g.setColor(r == now ? Ui.TEXT : Ui.SUB);
            g.drawString("" + sums[r][PUT], cx, hy, TC);
            if (spenderOf[r] >= 0) {
                face(g, spenderOf[r], cx, hy + 19, 5);
            } else {
                g.setColor(Ui.FAINT);
                g.fillRect(cx - 4, hy + 18, 9, 2);
            }
            if (!give) continue;
            g.setColor(r == now ? Ui.TEXT : Ui.SUB);
            g.drawString("" + sums[r][GIVE], cx, hy + 27, TC);
            int n = 0, one = -1;
            for (int s = 0; s < P; s++) {
                if ((misersOf[r] >> s & 1) == 0) continue;
                n++;
                one = s;
            }
            if (n == 1) {
                face(g, one, cx, hy + 46, 5);
            } else {
                g.setColor(Ui.SUB);
                g.drawString(n + "명", cx, hy + 40, TC);
            }
        }
        // what is the person's: the two boxes, the notes, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        for (int b = 0; b < 2; b++) {
            int x = 8 + b * 76;
            boolean on = picking && b == box;
            Ui.pill(g, x, my + 3, 72, 15, on ? Ui.ACCENT : Ui.RAISED);
            g.setColor(on ? Ui.INK : Ui.TEXT);
            g.drawString(BOX[b] + " " + worth(picking ? sel[b] : plan[0][b]), x + 36, my + 4, TC);
        }
        g.setColor(Ui.SUB);
        g.drawString("내 돈 " + (worth(held[0]) - (picking ? worth(sel[PUT]) + worth(sel[GIVE]) : 0)), w - 10, my + 4, TR);
        for (int k = 0; k < NOTES; k++) {
            int x = 9 + k * 56;
            if (picking && k == cd) Ui.pill(g, x - 3, my + 20, 58, 18, Ui.RAISED);
            note(g, x, my + 21, k);
            g.setColor(picking && k == cd ? Ui.TEXT : Ui.SUB);
            g.drawString(picking ? sel[box][k] + "/" + (held[0][k] - sel[1 - box][k]) : held[0][k] + "장", x + 24, my + 23, TL);
        }
        String s;
        int color = Ui.SUB;
        if (picking) {
            s = "2 8 돈  4 6 장 수  * 칸  5 내기";
            color = Ui.ACCENT;
        } else if (phase == P_OPEN) {
            s = "모두 낸 돈을 세어요";
        } else if (phase == P_BIG) {
            s = spenderOf[now] < 0 ? "이번에는 큰손이 없어요" : spenderOf[now] == 0 ? "큰손 표를 받았어요" : who(spenderOf[now]) + " 큰손 표를 받았어요";
            if (spenderOf[now] == 0) color = GOOD;
        } else if (phase == P_SMALL || phase == P_END) {
            boolean mine = (misersOf[now] & 1) != 0;
            s = mine ? "구두쇠 표를 받았어요" : "구두쇠 표를 피했어요";
            color = mine ? BAD : GOOD;
        } else {
            s = "모두 낼 돈을 정하고 있어요";
        }
        g.setColor(color);
        g.drawString(s, w / 2, my + 42, TC);
        if (table.scores) paintScores(g, top, bottom);
        else table.paintOver(g, this, top, bottom, spender, "장");
    }

    /** The score board (#), the game's own: the order is not one number here, so every seat is listed by its place with both its marks. */
    private void paintScores(Graphics g, int top, int bottom) {
        int x = 8, w = Table.WIDTH - 16, y = top + 2, h = bottom - top - 8, ry = y + lineH + 14, rh = lineH + 8;
        Ui.pill(g, x - 2, y - 2, w + 4, h + 7, Ui.LINE);
        Ui.card(g, x, y, w, h);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "점수판", Table.WIDTH / 2, y + 6, TC);
        for (int p = 1; p <= P; p++) {
            for (int s = 0; s < P; s++) {
                if (place(s) != p) continue;
                if (s == 0) Ui.pill(g, x + 6, ry - 2, w - 12, rh, Ui.RAISED);
                g.setColor(bottom(s) ? Ui.BAD : p == 1 ? Ui.ACCENT : Ui.SUB);
                g.drawString(bottom(s) ? "꼴찌" : p + "등", x + 14, ry, TL);
                face(g, s, x + 58, ry + lineH / 2, 7);
                g.setColor(Ui.TEXT);
                if (s == 0) Arcade.bold(g, seat(s), x + 72, ry, TL);
                else g.drawString(seat(s), x + 72, ry, TL);
                g.drawString("큰손 " + spender[s] + " 구두쇠 " + miser[s], x + w - 14, ry, TR);
                ry += rh;
            }
        }
        g.setColor(Ui.SUB);
        g.drawString("구두쇠 표가 가장 많으면", Table.WIDTH / 2, ry + 12, TC);
        g.drawString("큰손 표가 많아도 꼴찌예요", Table.WIDTH / 2, ry + 12 + lineH + 2, TC);
        g.drawString("# 을 누르면 닫혀요", Table.WIDTH / 2, y + h - lineH - 6, TC);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "여섯이 돈 150 을 들고 시작해요", "판마다 넣기와 베풀기에", "돈을 몰래 나눠 내요", "가장 많이 넣으면 큰손 표", "가장 적게 베풀면 구두쇠 표", "아홉 판을 해요"},
            {"큰손 표", "넣기에 가장 많이 낸 사람이", "큰손 표를 받아요", "가장 많이 낸 사람이 여럿이면", "그다음으로 많이 낸 사람이 받아요", "하나도 안 넣으면 못 받아요", "큰손은 그 판의 구두쇠를 면해요"},
            {"구두쇠 표", "베풀기에 가장 적게 낸 사람이", "구두쇠 표를 받아요", "여럿이면 모두 받아요", "하나도 안 낸 것도 세요", "보이는 것은 모두의 합과", "표를 받은 이름뿐이에요"},
            {"이기는 법", "구두쇠 표가 가장 많으면", "큰손 표가 많아도 꼴찌예요", "나머지 가운데 큰손 표가", "가장 많은 사람이 이겨요", "남은 돈은 점수가 아니에요", "거스름돈은 없어요"},
            {"키와 시간", "2 8 돈 종류, 4 6 장 수", "* 넣기와 베풀기 바꾸기", "5 내기, # 점수판", "0 은 지난 판들을 보여요", "내는 시간은 20초예요", "시간이 다 되면 고른 대로 내요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        int[] put = {30, 30, 20};
        Ui.panel(g, cx - 96, y, 192, 44);
        for (int i = 0; i < 3; i++) {
            int x = cx - 60 + i * 60;
            face(g, i + 1, x - 14, y + 13, 7);
            g.setColor(Ui.TEXT);
            g.drawString("" + put[i], x, y + 7, TL);
            if (i == topPutter(put)) {
                g.setColor(Ui.ACCENT);
                g.drawString("큰손 표", x - 4, y + 26, TC);
            }
        }
        return 48;
    }
}
