/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 꽝 회전판 (G05), the person and five bots around a wheel of six slots, A to F. Two slots
 * hold a dud; nobody knows which. Everyone starts with 16 credits, kept secret. A round goes
 * once round the table clockwise from the lead, and the lead moves one seat counter-clockwise
 * each round. On a turn a seat does one thing:
 *   공개 엿보기 (1)  two slots side by side are shown to everyone
 *   비밀 엿보기 (2)  the same, shown to the seat alone
 *   한 칸 돌리기 (3), 두 칸 돌리기 (4)  the wheel turns clockwise under the seats
 *   바꿔치기 적립 (1~3)  credits put by in secret; on the turn the pile reaches 6 the seat swaps
 *                        what two slots side by side hold. The pile empties, anything over 6 is lost.
 * A peek in secret and a deposit look the same to the others («비밀 행동»), and a swap is never
 * announced. A seat with no credits sits its turns out. The moment three seats are out of
 * credits the slots open, from the seat at slot A clockwise: the two seats at a dud are out.
 *
 * The plan says «이웃 두 칸» for the peeks and the swap; here that is any two slots side by
 * side, chosen by the seat (the plan's own keys have «대상 칸 4 6»).
 *
 * The bots keep, per slot, how likely a dud is (in thousandths, summing to two duds). What is
 * shown fixes a slot; every secret action of another seat may have been a swap, so it blurs
 * each slot a little into its neighbours. 쉬움 acts at random. 보통 looks at its own slot when
 * it is unsure, turns the wheel (or completes a swap) when its slot is likely a dud, and
 * otherwise puts one credit by. 어려움 also plays the credits forward to see how many turns it
 * has left before three seats are out, saves towards a secret swap while there is time for
 * one, and spends its last credits to end the round while it is safe. (Reading a turn of the
 * wheel as «that seat's slot was a dud» was tried and cost it 3 to 4 survivals in a hundred:
 * it sent the bot turning the wheel after slots it had not looked at.)
 */

import javax.microedition.lcdui.Graphics;

final class DudWheel extends Game {
    static final int P = 6, DUDS = 2, START = 16, FULL = 6, OUT = 3;
    static final int A_SHOW = 0, A_PEEK = 1, A_ONE = 2, A_TWO = 3, A_SAVE = 4;
    static final int[] COST = {1, 2, 3, 4};
    static final String[] ACT = {"공개 엿보기", "비밀 엿보기", "한 칸 돌리기", "두 칸 돌리기", "바꿔치기 적립"};
    static final int P_TURN = 0, P_SHOW = 1, P_OPEN = 2, P_END = 3;
    static final int TURN_T = 200, SHOW_T = 12, OPEN_T = 7;
    static final int M_MENU = 0, M_PAIR = 1, M_PAY = 2;
    /** The six places round the wheel in thousandths of its radius, clockwise from the person at the bottom. */
    static final int[] DX = {0, -866, -866, 0, 866, 866}, DY = {1000, 500, -500, -1000, -500, 500};

    /** By slot (0 = A): whether it holds a dud. */
    final boolean[] dud = new boolean[P];
    final int[] credit = new int[P], bank = new int[P];
    /** Per bot seat, per slot: the chance of a dud in thousandths. */
    final int[][] bel = new int[P][P];
    /** What everyone can work out of a seat's credits: 16 less what its actions cost (a secret one counts 2). */
    final int[] guess = new int[P];
    /** The person's notes, per slot: 0 not seen, 1 empty, 2 dud, and the turn it was seen on. */
    final int[] memo = new int[P], memoAt = new int[P];
    /** The wheel has turned {@code rot} slots clockwise: seat s is at slot (s - rot) mod 6. */
    int rot, lead, at, round, actor, turns, zeros, phase, wait, opened;
    int mode, cur, pair, pending, pay;
    private String hint;
    final String[] log = new String[4];

    int id() {
        return 5;
    }

    String name() {
        return "꽝 회전판";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Arcade.TEXT);
        g.fillArc(cx - 10, cy - 10, 21, 21, 0, 360);
        g.setColor(Arcade.WHITE);
        for (int s = 0; s < P; s++) {
            if (s == 4) g.setColor(BAD);
            g.fillArc(cx + DX[s] * 6 / 1000 - 2, cy + DY[s] * 6 / 1000 - 2, 5, 5, 0, 360);
            if (s == 4) g.setColor(Arcade.WHITE);
        }
    }

    void begin() {
        for (int i = 0; i < P; i++) {
            dud[i] = false;
            credit[i] = guess[i] = START;
            bank[i] = memo[i] = memoAt[i] = 0;
            for (int j = 0; j < P; j++) bel[i][j] = 1000 * DUDS / P;
        }
        for (int n = 0; n < DUDS; ) {
            int i = rnd.nextInt(P);
            if (!dud[i]) {
                dud[i] = true;
                n++;
            }
        }
        for (int i = 0; i < log.length; i++) log[i] = null;
        rot = round = turns = zeros = at = 0;
        lead = rnd.nextInt(P);
        actor = lead;
        startTurn();
    }

    /** The slot in front of a seat. */
    int slotAt(int seat) {
        return ((seat - rot) % P + P) % P;
    }

    /** The seat a slot is in front of. */
    int seatAt(int slot) {
        return (slot + rot) % P;
    }

    private void say(String s) {
        for (int i = log.length - 1; i > 0; i--) log[i] = log[i - 1];
        log[0] = s;
    }

    private void startTurn() {
        phase = P_TURN;
        hint = null;
        time = full = 0;
        if (credit[actor] == 0) {
            say(who(actor) + " 크레딧이 없어서 쉬어요");
            phase = P_SHOW;
            wait = SHOW_T / 2;
        } else if (bot[actor] >= 0) {
            busy = true;
        } else {
            clock(TURN_T);
            mode = M_MENU;
            cur = 0;
        }
    }

    /**
     * The seat whose turn it is does {@code kind}. {@code slot} is the first of two slots side
     * by side (slot and the next one clockwise): the two a peek looks at, and the two a deposit
     * swaps if it brings the pile to 6. {@code paid} is the deposit, 1 to 3. False if it may not.
     */
    boolean act(int kind, int slot, int paid) {
        int s = actor, cost = kind == A_SAVE ? paid : COST[kind];
        if (phase != P_TURN || credit[s] == 0 || cost > credit[s] || kind == A_SAVE && (paid < 1 || paid > 3)) return false;
        int next = (slot + 1) % P;
        credit[s] -= cost;
        guess[s] = Math.max(0, guess[s] - (kind == A_PEEK || kind == A_SAVE ? 2 : cost));
        if (kind == A_SHOW) {
            for (int b = 0; b < P; b++) see(b, slot, next);
            say(who(s) + " 공개로 엿봤어요");
            say((char) ('A' + slot) + " 칸은 " + (dud[slot] ? "꽝" : "빈칸") + ", " + (char) ('A' + next) + " 칸은 " + (dud[next] ? "꽝" : "빈칸"));
            sound(Sound.TOGGLE);
        } else if (kind == A_ONE || kind == A_TWO) {
            rot = (rot + kind - A_ONE + 1) % P;
            say(who(s) + (kind == A_ONE ? " 한 칸 돌렸어요" : " 두 칸 돌렸어요"));
            sound(Sound.MOVE);
        } else {
            // Only the person's own screen says what a secret action was.
            String mine = "내가 크레딧 " + paid + " 을 쌓았어요";
            if (kind == A_PEEK) {
                see(s, slot, next);
                mine = "내가 몰래 엿봤어요";
            } else if ((bank[s] += paid) >= FULL) {
                // The swap, on the turn the pile reaches 6; what was over 6 is lost with it.
                bank[s] = 0;
                mine = "내가 " + (char) ('A' + slot) + " 칸과 " + (char) ('A' + next) + " 칸을 바꿨어요";
                boolean d = dud[slot];
                dud[slot] = dud[next];
                dud[next] = d;
                if (bot[s] >= 0) {
                    int t = bel[s][slot];
                    bel[s][slot] = bel[s][next];
                    bel[s][next] = t;
                } else {
                    int t = memo[slot];
                    memo[slot] = memo[next];
                    memo[next] = t;
                    t = memoAt[slot];
                    memoAt[slot] = memoAt[next];
                    memoAt[next] = t;
                }
            }
            // To the others it may have been a swap of any two neighbours: each slot leaks into the ones beside it.
            for (int b = 0; b < P; b++) {
                if (b == s || bot[b] < 0) continue;
                int[] p = bel[b];
                int first = p[0], prev = p[P - 1];
                for (int i = 0; i < P; i++) {
                    int here = p[i];
                    p[i] = (18 * here + prev + (i == P - 1 ? first : p[i + 1])) / 20;
                    prev = here;
                }
            }
            say(bot[s] < 0 ? mine : who(s) + " 비밀 행동을 했어요");
            sound(Sound.TOGGLE);
        }
        endTurn();
        return true;
    }

    /** Seat b sees what two slots hold. */
    private void see(int b, int slot, int next) {
        if (bot[b] < 0) {
            memo[slot] = dud[slot] ? 2 : 1;
            memo[next] = dud[next] ? 2 : 1;
            memoAt[slot] = memoAt[next] = turns;
            return;
        }
        bel[b][slot] = dud[slot] ? 1000 : 0;
        fit(bel[b], slot);
        bel[b][next] = dud[next] ? 1000 : 0;
        fit(bel[b], next);
    }

    /** Scales the chances that are neither 0 nor 1000, slot {@code keep} aside, so that all six sum to two duds again. */
    private static void fit(int[] p, int keep) {
        int fixed = p[keep], open = 0;
        for (int i = 0; i < P; i++) {
            if (i == keep) continue;
            if (p[i] == 0 || p[i] == 1000) fixed += p[i];
            else open += p[i];
        }
        if (open == 0) return;
        int left = Math.max(0, 1000 * DUDS - fixed);
        for (int i = 0; i < P; i++)
            if (i != keep && p[i] != 0 && p[i] != 1000) p[i] = Math.max(1, Math.min(999, p[i] * left / open));
    }

    /** The person let the clock run out: one credit gone, and the turn with it. */
    private void lose() {
        credit[actor]--;
        guess[actor] = Math.max(0, guess[actor] - 1);
        say("시간이 다 돼서 크레딧 1 을 잃었어요");
        sound(Sound.BAD);
        endTurn();
    }

    private void endTurn() {
        turns++;
        time = full = 0;
        zeros = 0;
        for (int i = 0; i < P; i++) if (credit[i] == 0) zeros++;
        if (zeros >= OUT) {
            // Three seats are out of credits: it ends here, whoever was still to play.
            phase = P_OPEN;
            opened = 0;
            wait = 2 * SHOW_T;
            say("세 사람이 크레딧을 다 썼어요");
        } else {
            phase = P_SHOW;
            wait = SHOW_T;
        }
    }

    /** Whether a seat's slot has been opened at the end: they open from the seat at slot A, clockwise. */
    boolean open(int seat) {
        return phase >= P_OPEN && (seat - seatAt(0) + P) % P < opened;
    }

    void key(int code, int act) {
        if (phase != P_TURN || bot[actor] >= 0) return;
        hint = null;
        if (mode == M_MENU) {
            if (act == UP || act == DOWN) {
                cur = (cur + (act == UP ? 4 : 1)) % 5;
            } else if (act == FIRE || code == '#') {
                if (cur < A_SAVE && COST[cur] > credit[0]) {
                    hint = "크레딧이 모자라요";
                } else if (cur == A_SHOW || cur == A_PEEK) {
                    mode = M_PAIR;
                    pending = cur;
                    pair = (slotAt(0) + P - 1) % P;
                } else if (cur == A_SAVE) {
                    mode = M_PAY;
                } else {
                    act(cur, 0, 0);
                }
            }
        } else if (code == '*') {
            mode = M_MENU;
        } else if (mode == M_PAY) {
            if (code < '1' || code > '3') return;
            pay = code - '0';
            if (pay > credit[0]) {
                hint = "크레딧이 모자라요";
            } else if (bank[0] + pay >= FULL) {
                mode = M_PAIR;
                pending = A_SAVE;
                pair = slotAt(0);
            } else {
                act(A_SAVE, 0, pay);
            }
        } else if (act == LEFT || act == RIGHT) {
            // Shown round the wheel, so 6 goes clockwise: towards the seat on the left of the person.
            pair = (pair + (act == RIGHT ? 1 : P - 1)) % P;
        } else if (act == FIRE || code == '#') {
            act(pending, pair, pay);
        }
    }

    void tick() {
        if (phase == P_TURN) {
            if (timeUp()) lose();
        } else if (phase == P_SHOW) {
            if (--wait > 0) return;
            if (++at == P) {
                at = 0;
                lead = (lead + P - 1) % P;
                round++;
            }
            actor = (lead + at) % P;
            startTurn();
        } else if (phase == P_OPEN && --wait == 0) {
            if (opened == P) {
                phase = P_END;
                over = true;
                return;
            }
            int seat = (seatAt(0) + opened++) % P;
            wait = opened == P ? 4 * OPEN_T : OPEN_T;
            sound(dud[slotAt(seat)] ? Sound.BAD : Sound.MOVE);
            if (seat == 0 && dud[slotAt(0)]) buzz(150);
        }
    }

    // ---- the bots ----
    /**
     * How many turns seat s still gets before three seats are out of credits, if the others go on
     * spending two a turn out of what everyone can work out they have left, and s one a turn.
     */
    int turnsLeft(int s) {
        int[] c = new int[P];
        int out = 0, mine = 0;
        for (int i = 0; i < P; i++) {
            c[i] = i == s ? credit[s] : guess[i];
            if (c[i] == 0) out++;
        }
        for (int l = lead, a = at + 1; out < OUT; a++) {
            if (a == P) {
                a = 0;
                l = (l + P - 1) % P;
            }
            int seat = (l + a) % P;
            if (c[seat] == 0) continue;
            if (seat == s) mine++;
            c[seat] = Math.max(0, c[seat] - (seat == s ? 1 : 2));
            if (c[seat] == 0) out++;
        }
        return mine;
    }

    boolean think() {
        int s = actor, c = credit[s], lvl = bot[s], my = slotAt(s);
        if (lvl == EASY) {
            int kind;
            do kind = rnd.nextInt(5); while (kind < A_SAVE && COST[kind] > c);
            act(kind, rnd.nextInt(P), 1 + rnd.nextInt(Math.min(3, c)));
            return true;
        }
        int[] p = bel[s];
        int risk = p[my], before = (my + P - 1) % P, after = (my + 1) % P, two = (my + P - 2) % P, need = FULL - bank[s];
        // A swap leaves the seat at the better of its two neighbours; with no better one it swaps two slots far from it.
        int better = p[before] <= p[after] ? before : after;
        int swap = p[better] < risk ? (better == before ? before : my) : (my + 2) % P;
        int kind = A_SAVE, slot = swap, paid = 1; // nothing to do: one credit put by
        if (lvl == HARD && risk <= 150 && zeros == OUT - 1 && c <= 3) {
            paid = c; // safe, and its last credits make the third seat out: the round ends here
        } else if (risk >= 500 && need <= Math.min(3, c) && p[better] < risk) {
            paid = need;
        } else if (risk >= 500 && lvl == HARD && need <= c && turnsLeft(s) >= 2) {
            paid = Math.min(3, c); // 어려움 would rather swap in secret than turn the wheel in the open, while it has the turns for it
        } else if (risk >= 500 && c >= 4 && p[two] < risk && p[two] < p[before]) {
            kind = A_TWO; // two slots clockwise bring the slot two before mine in front of me
        } else if (risk >= 500 && c >= 3 && p[before] < risk) {
            kind = A_ONE;
        } else if (risk > 150 && risk < 850 && c >= 2) {
            kind = A_PEEK; // my slot, and the one a turn of the wheel would bring
            slot = before;
        }
        act(kind, slot, paid);
        return true;
    }

    // ---- result ----
    String round() {
        return (round + 1) + "바퀴";
    }

    int place(int seat) {
        return dud[slotAt(seat)] ? P - DUDS + 1 : 1;
    }

    String note(int seat) {
        return dud[slotAt(seat)] ? "꽝, 탈락" : "생존";
    }

    int score() {
        return dud[slotAt(0)] ? 0 : 1 + credit[0];
    }

    String scoreText(int v) {
        return v == 0 ? "탈락" : "생존, 남은 크레딧 " + (v - 1);
    }

    // ---- painting ----
    private void slot(Graphics g, int cx, int cy, int r, int fill, char letter, boolean ring) {
        if (ring) {
            g.setColor(Arcade.ACCENT);
            g.fillArc(cx - r - 3, cy - r - 3, 2 * r + 7, 2 * r + 7, 0, 360);
        }
        g.setColor(fill);
        g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        g.setColor(fill == Arcade.WHITE ? Arcade.TEXT : Arcade.WHITE);
        Arcade.bold(g, "" + letter, cx, cy - lineH / 2, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && phase == P_TURN && actor == 0;
        int cx = 72, cy = top + 77;
        g.setColor(Arcade.SURFACE2);
        g.fillArc(cx - 52, cy - 52, 105, 105, 0, 360);
        g.setColor(Arcade.SURFACE);
        g.fillArc(cx - 18, cy - 18, 37, 37, 0, 360);
        for (int s = 0; s < P; s++) {
            int sl = slotAt(s), x = cx + DX[s] * 36 / 1000, y = cy + DY[s] * 36 / 1000;
            boolean picked = mine && mode == M_PAIR && (sl == pair || sl == (pair + 1) % P);
            int fill = Arcade.WHITE;
            if (open(s)) fill = dud[sl] ? BAD : GOOD;
            else if (phase < P_OPEN && me && memo[sl] > 0) fill = memo[sl] == 2 ? BAD : GOOD;
            slot(g, x, y, 11, fill, (char) ('A' + sl), picked);
            x = cx + DX[s] * 65 / 1000;
            y = cy + DY[s] * 65 / 1000;
            if (s == actor && phase <= P_SHOW) {
                g.setColor(Arcade.ACCENT);
                g.fillArc(x - 11, y - 11, 23, 23, 0, 360);
                g.setColor(Arcade.SURFACE);
                g.fillArc(x - 9, y - 9, 19, 19, 0, 360);
            }
            face(g, s, x, y, 7);
            if (open(s) && dud[sl]) {
                g.setColor(BAD);
                g.drawLine(x - 9, y - 9, x + 9, y + 9);
                g.drawLine(x - 8, y - 9, x + 10, y + 9);
                g.drawLine(x - 9, y + 9, x + 9, y - 9);
                g.drawLine(x - 8, y + 9, x + 10, y - 9);
            } else if (credit[s] == 0) {
                g.setColor(Arcade.SUB);
                g.fillArc(x + 4, y + 3, 11, 11, 0, 360);
                g.setColor(Arcade.WHITE);
                g.drawString("0", x + 10, y + 9 - lineH / 2, TC);
            }
            if (s == lead && phase <= P_SHOW) {
                // The round's lead: a dot at the seat's shoulder.
                g.setColor(Arcade.ACCENT);
                g.fillArc(x - 13, y - 13, 6, 6, 0, 360);
            }
        }
        int px = 146, y = top + 2;
        g.setColor(Arcade.TEXT);
        Arcade.bold(g, "크레딧 " + credit[0], px, y, TL);
        g.setColor(Arcade.SUB);
        g.drawString("적립 " + bank[0] + "/" + FULL, px, y + lineH + 1, TL);
        g.setColor(zeros == OUT - 1 ? BAD : Arcade.SUB);
        g.drawString("다 쓴 사람 " + zeros + "/" + OUT, px, y + 2 * lineH + 2, TL);
        // The person's notes: what was seen in each slot, and how many turns ago.
        y += 3 * lineH + 8;
        for (int i = 0; i < P; i++, y += lineH + 1) {
            if (i == slotAt(0)) {
                g.setColor(Arcade.SURFACE2);
                g.fillRoundRect(px - 4, y - 1, w - px, lineH + 1, 8, 8);
            }
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, "" + (char) ('A' + i), px, y, TL);
            boolean known = phase >= P_OPEN ? open(seatAt(i)) : memo[i] > 0;
            boolean bad = phase >= P_OPEN ? dud[i] : memo[i] == 2;
            g.setColor(!known ? 0xC9CED6 : bad ? BAD : GOOD);
            g.drawString(!known ? "모름" : bad ? "꽝" : "빈칸", px + 16, y, TL);
            if (known && phase < P_OPEN) {
                g.setColor(Arcade.SUB);
                g.drawString(turns - memoAt[i] + "", w - 8, y, TR);
            }
        }
        y = top + 156;
        if (mine && mode == M_MENU) {
            for (int i = 0; i < 5; i++, y += lineH + 3) {
                if (i == cur) {
                    g.setColor(Arcade.TEXT);
                    g.fillRoundRect(12, y - 1, w - 24, lineH + 2, 10, 10);
                }
                boolean can = i == A_SAVE || COST[i] <= credit[0];
                g.setColor(i == cur ? Arcade.WHITE : can ? Arcade.TEXT : 0xC9CED6);
                g.drawString(ACT[i], 22, y, TL);
                g.drawString(i == A_SAVE ? "1~3" : "" + COST[i], w - 22, y, TR);
            }
        } else {
            for (int i = 3; i >= 0; i--) {
                if (log[i] == null) continue;
                g.setColor(i == 0 ? Arcade.TEXT : Arcade.SUB);
                g.drawString(log[i], w / 2, y, TC);
                y += lineH + 3;
            }
        }
        String s = hint;
        int color = BAD;
        if (s == null) {
            color = Arcade.ACCENT;
            if (phase >= P_OPEN) {
                s = opened == 0 ? "A 칸 앞 사람부터 칸을 열어요" : opened < P ? "칸을 열고 있어요" : dud[slotAt(0)] && me ? "내 앞 칸이 꽝이에요" : "꽝 앞의 두 사람이 탈락이에요";
                color = Arcade.TEXT;
            } else if (!mine) {
                s = null;
            } else if (mode == M_MENU) {
                s = "2 8 고르기, 5 정하기";
            } else if (mode == M_PAY) {
                s = "1 2 3 을 눌러 쌓아요, * 뒤로";
            } else {
                s = pending == A_SAVE ? "바꿀 두 칸: 4 6 고르고 5" : "볼 두 칸: 4 6 고르고 5";
            }
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "원판 여섯 칸 가운데", "두 칸에 꽝 구슬이 있어요", "판이 끝날 때 내 앞 칸이", "꽝이면 탈락이에요", "칸을 엿보고 원판을 돌려서", "꽝을 피해요"},
            {"차례와 크레딧", "모두 크레딧 16 으로 시작해요", "차례마다 한 가지를 해요", "공개 엿보기 1, 비밀 엿보기 2", "한 칸 돌리기 3, 두 칸 돌리기 4", "크레딧이 없으면 쉬어요"},
            {"엿보기", "나란한 두 칸을 골라서 봐요", "공개 엿보기는 모두가 봐요", "비밀 엿보기는 나만 봐요", "비밀 엿보기와 적립은", "남에게 비밀 행동으로만 보여요"},
            {"바꿔치기", "크레딧을 1 에서 3 까지 몰래 쌓아요", "쌓은 것이 6 이 되는 차례에", "나란한 두 칸의 속을 바꿔요", "6 을 넘은 만큼은 사라져요", "바꾼 것은 아무도 몰라요"},
            {"끝", "크레딧을 다 쓴 사람이", "셋이 되면 바로 끝나요", "A 칸 앞 사람부터 칸을 열어요", "꽝 앞의 두 사람이 탈락이에요", "메모의 숫자는 그 칸을", "본 지 몇 차례인지예요"},
            {"키와 시간", "2 8 고르기, 5 정하기", "4 6 으로 두 칸을 골라요", "적립은 1 2 3 을 눌러요", "* 는 앞으로 돌아가요", "차례는 20초예요", "넘기면 크레딧 1 을 잃어요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        g.setColor(Arcade.SURFACE2);
        g.fillArc(cx - 34, y, 69, 69, 0, 360);
        for (int s = 0; s < P; s++)
            slot(g, cx + DX[s] * 23 / 1000, y + 34 + DY[s] * 23 / 1000, 8, s == 1 || s == 4 ? BAD : Arcade.WHITE, (char) ('A' + s), false);
        return 70;
    }
}
