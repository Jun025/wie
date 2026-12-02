/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 열셋 저울 (G02), the person and six bots. Three scales (red, green, blue). Everyone holds
 * weight cards 0~6 and seven chips (two of each colour, one rainbow). Each of 14 rounds all
 * hand in one card and one chip in secret; they open together and go on in order: rainbow
 * chips first, then the bigger card, then clockwise from the lead. A stone goes on its chip's
 * scale (a rainbow picks its scale as it goes on). On your turn you may pass once: passed
 * stones go on after everyone, last passer first, and then must go on. A stone that brings
 * its scale to 13 or more takes every stone that was there: that many penalty points, and only
 * the new stone stays. The last to be hit leads next. After round 7 everyone gets a new hand;
 * the scales stay as they are. Fewest points wins; level, the one hit more recently is lower.
 *
 * The bots know what everyone knows: the scales and which cards and chips each seat has left.
 * 쉬움 plays at random and never passes. 보통 hands in one of its two biggest cards that keep
 * its lowest scale at 9 or under, and passes rather than tip a scale. 어려움 takes the others to hand in
 * by the 보통 rule, plays the round out for every card and chip it holds, and keeps the 보통
 * choice unless another costs it fewer points; on its turn it plays the rest of the real round
 * out for each thing it may do. (Sampling the others' hands at random instead read the table
 * wrong: among six 보통 bots it came 5.8th on average. The numbers: ../../test/ThirteenScaleCheck.)
 */

import javax.microedition.lcdui.Graphics;

final class ThirteenScale extends Game {
    static final int P = 7, LIMIT = 13, ROUNDS = 14, RAINBOW = 3;
    static final int[] RGB = {0xE8685A, 0x4CC38A, 0x4A90E2};
    static final String[] CHIP = {"빨강", "초록", "파랑", "무지개"};
    static final int P_PICK = 0, P_REVEAL = 1, P_TURN = 2, P_MOVE = 3, P_REST = 4, P_END = 5;
    static final int PICK_T = 300, PLACE_T = 150, MOVE_T = 7, REST_T = 8;
    /** 어려움 handing in: rounds played out per think() call. */
    static final int SIMS = 6;

    final int[] total = new int[3], stones = new int[3];
    /** Per seat: the cards in hand as bits, the chips by kind, and what it handed in (-1 = nothing yet). */
    final int[] cards = new int[P], subCard = new int[P], subChip = new int[P];
    final int[][] chips = new int[P][4];
    final int[] penalty = new int[P], lastHit = new int[P];
    /** The placing order, who passed (a stack), and the seats in the order their stones went on. */
    final int[] ord = new int[P], passed = new int[P], log = new int[P], putOn = new int[P];
    int phase, lead, round, at, npass, nlog, actor, hits, hitRound, wait, shown, flash;
    boolean canPass;
    /** The person's cursors: card, chip, scale. */
    int cc, ck, cs;
    private String said;

    private static final int J_SUBMIT = 0, J_TURN = 1;
    private int job, jobSeat, opt;
    private boolean guessed;
    private final int[] acc = new int[28], sc = new int[P], sk = new int[P];
    private final int[] tc = new int[P], tk = new int[P], to = new int[P], st = new int[3], ss = new int[3], sp = new int[P];

    int id() {
        return 2;
    }

    String name() {
        return "열셋 저울";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Arcade.TEXT);
        g.fillRect(cx - 1, cy - 8, 2, 16);
        g.fillRect(cx - 10, cy - 7, 20, 2);
        g.fillRect(cx - 6, cy + 7, 12, 2);
        for (int i = 0; i < 2; i++) {
            g.setColor(RGB[i * 2]);
            g.fillArc(cx - 13 + i * 16, cy - 3 + i * 3, 10, 7, 0, 360);
        }
    }

    void begin() {
        for (int c = 0; c < 3; c++) total[c] = stones[c] = 0;
        for (int s = 0; s < P; s++) penalty[s] = lastHit[s] = 0;
        round = hits = 0;
        lead = rnd.nextInt(P);
        deal();
        startRound();
    }

    private void deal() {
        for (int s = 0; s < P; s++) {
            cards[s] = 0x7F;
            chips[s][0] = chips[s][1] = chips[s][2] = 2;
            chips[s][RAINBOW] = 1;
        }
    }

    private void startRound() {
        for (int s = 0; s < P; s++) subCard[s] = subChip[s] = putOn[s] = -1;
        nlog = npass = 0;
        hitRound = flash = -1;
        said = null;
        phase = P_PICK;
        if (bot[0] < 0) {
            cc = lowest(cards[0]);
            for (ck = 0; chips[0][ck] == 0; ck++) {}
            clock(PICK_T);
        }
        job = J_SUBMIT;
        jobSeat = 0;
        guessed = false;
        busy = true;
    }

    private static int lowest(int mask) {
        int v = 0;
        while ((mask >> v & 1) == 0) v++;
        return v;
    }

    /** Seat s hands in card v and a chip of kind c; the last one in opens them all. */
    void submit(int s, int v, int c) {
        if (phase != P_PICK || subCard[s] >= 0 || (cards[s] >> v & 1) == 0 || chips[s][c] == 0) return;
        subCard[s] = v;
        subChip[s] = c;
        for (int i = 0; i < P; i++) if (subCard[i] < 0) return;
        for (int i = 0; i < P; i++) {
            cards[i] &= ~(1 << subCard[i]);
            chips[i][subChip[i]]--;
        }
        order(subCard, subChip, lead, ord);
        phase = P_REVEAL;
        shown = at = 0;
        wait = 2;
        time = full = 0;
    }

    /** Fills ord with the seats in placing order: rainbow chips first, then the bigger card, then clockwise from the lead. */
    static void order(int[] card, int[] chip, int lead, int[] ord) {
        for (int i = 0; i < P; i++) {
            // Seats come in clockwise, so one only moves up past seats it is strictly ahead of.
            int s = (lead + i) % P, j = i;
            for (; j > 0 && (chip[s] == RAINBOW != (chip[ord[j - 1]] == RAINBOW) ? chip[s] == RAINBOW : card[s] > card[ord[j - 1]]); j--)
                ord[j] = ord[j - 1];
            ord[j] = s;
        }
    }

    /** Puts weight v on scale c. Returns the penalty: 0, or once the scale reaches LIMIT the stones that were on it (only the new one stays). */
    static int load(int[] tot, int[] stn, int c, int v) {
        tot[c] += v;
        if (tot[c] < LIMIT) {
            stn[c]++;
            return 0;
        }
        int pen = stn[c];
        tot[c] = v;
        stn[c] = 1;
        return pen;
    }

    /** The next stone: the order first, then the passed ones, last passer first. */
    private void nextActor() {
        if (at < P) {
            actor = ord[at++];
            canPass = true;
        } else if (npass > 0) {
            actor = passed[--npass];
            canPass = false;
        } else {
            endRound();
            return;
        }
        phase = P_TURN;
        if (bot[actor] >= 0) {
            job = J_TURN;
            busy = true;
        } else if (canPass || subChip[actor] == RAINBOW) {
            clock(PLACE_T);
            cs = 0;
            for (int c = 1; c < 3; c++) if (total[c] < total[cs]) cs = c;
        } else {
            move(subChip[actor]);
        }
    }

    /** The seat whose turn it is passes (choice < 0) or puts its stone on scale {@code choice}. */
    void move(int choice) {
        int s = actor;
        if (phase != P_TURN || choice < 0 && !canPass) return;
        time = full = 0;
        flash = -1;
        if (choice < 0) {
            passed[npass++] = s;
            said = who(s) + " 넘겼어요";
            sound(Sound.TOGGLE);
        } else {
            int pen = load(total, stones, choice, subCard[s]);
            putOn[s] = choice;
            log[nlog++] = s;
            said = who(s) + " " + CHIP[choice] + "에 " + subCard[s] + " 올렸어요";
            if (pen > 0) {
                penalty[s] += pen;
                lastHit[s] = ++hits;
                hitRound = s;
                flash = choice;
                said = who(s) + " 넘쳤어요. 벌점 " + pen;
                sound(Sound.BAD);
                if (s == 0) buzz(120);
            } else {
                sound(Sound.MOVE);
            }
        }
        phase = P_MOVE;
        wait = flash >= 0 ? MOVE_T + 6 : MOVE_T;
    }

    private void endRound() {
        if (hitRound >= 0) lead = hitRound;
        if (++round == ROUNDS) {
            phase = P_END;
            over = true;
            return;
        }
        if (round == ROUNDS / 2) deal();
        phase = P_REST;
        wait = round == ROUNDS / 2 ? 3 * REST_T : REST_T;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_PICK && subCard[0] < 0) {
            if (act == LEFT || act == RIGHT) {
                do cc = (cc + (act == LEFT ? 6 : 1)) % 7; while ((cards[0] >> cc & 1) == 0);
            } else if (act == UP || act == DOWN) {
                do ck = (ck + (act == UP ? 3 : 1)) % 4; while (chips[0][ck] == 0);
            } else if (act == FIRE) {
                sound(Sound.GOOD);
                submit(0, cc, ck);
            }
        } else if (phase == P_TURN && actor == 0) {
            boolean rainbow = subChip[0] == RAINBOW;
            if (rainbow && (act == LEFT || act == RIGHT)) cs = (cs + (act == LEFT ? 2 : 1)) % 3;
            else if (act == FIRE) move(rainbow ? cs : subChip[0]);
            else if (code == '#') move(-1);
        }
    }

    void tick() {
        if (phase == P_PICK) {
            if (timeUp()) {
                int c = 0;
                while (chips[0][c] == 0) c++;
                submit(0, lowest(cards[0]), c);
            }
        } else if (phase == P_REVEAL) {
            if (--wait == 0) {
                wait = 2;
                if (++shown == P + 3) nextActor();
            }
        } else if (phase == P_TURN) {
            if (timeUp()) move(subChip[0] == RAINBOW ? cs : subChip[0]);
        } else if (phase == P_MOVE) {
            if (--wait == 0) nextActor();
        } else if (phase == P_REST) {
            if (--wait == 0) startRound();
        }
    }

    // ---- the bots ----
    /** The 보통 rule for a stone: its chip's scale, or for a rainbow the lowest scale it does not tip; a pass (-1) rather than tip one. */
    private static int usual(int v, int chip, boolean canPass, int[] tot, int[] stn) {
        if (chip != RAINBOW) return tot[chip] + v >= LIMIT && canPass ? -1 : chip;
        int best = -1;
        for (int c = 0; c < 3; c++) if (tot[c] + v < LIMIT && (best < 0 || tot[c] < tot[best])) best = c;
        if (best >= 0) return best;
        if (canPass) return -1;
        best = 0;
        for (int c = 1; c < 3; c++) if (stn[c] < stn[best]) best = c;
        return best;
    }

    /**
     * Plays a round on from stone {@code from} of order o, on the scratch scales st/ss and pass
     * stack sp (np deep), every seat on the 보통 rule. Returns seat me's penalty times 100, less
     * everyone else's: smaller is better for me.
     */
    private int sim(int[] card, int[] chip, int[] o, int from, int np, int me) {
        int mine = 0, theirs = 0;
        for (;;) {
            int s;
            boolean can = from < P;
            if (can) s = o[from++];
            else if (np > 0) s = sp[--np];
            else return mine * 100 - theirs;
            int ch = usual(card[s], chip[s], can, st, ss);
            if (ch < 0) {
                sp[np++] = s;
                continue;
            }
            int pen = load(st, ss, ch, card[s]);
            if (s == me) mine += pen;
            else theirs += pen;
        }
    }

    private int pickCard(int mask) {
        int n = 0;
        for (int v = 0; v < 7; v++) n += mask >> v & 1;
        int k = rnd.nextInt(n), v = 0;
        for (; (mask >> v & 1) == 0 || k-- > 0; v++) {}
        return v;
    }

    private int pickChip(int s) {
        int k = rnd.nextInt(chips[s][0] + chips[s][1] + chips[s][2] + chips[s][3]), c = 0;
        for (; k >= chips[s][c]; c++) k -= chips[s][c];
        return c;
    }

    /**
     * The 보통 rule for handing in, as card * 4 + chip: the colour whose scale is lowest (seats
     * break a tie differently, so they do not all crowd one scale; the rainbow once that scale is
     * at 8), and a card that keeps it at 9 or under: the biggest, or with {@code roll} one of the
     * two biggest. No such card: the smallest.
     */
    private int usualHand(int s, boolean roll) {
        int c = -1, low = 0;
        for (int k = 0; k < 3; k++) {
            int i = (k + s) % 3;
            if (total[i] < total[low]) low = i;
            if (chips[s][i] > 0 && (c < 0 || total[i] < total[c])) c = i;
        }
        if (chips[s][RAINBOW] > 0 && (c < 0 || total[c] >= 8)) c = RAINBOW;
        int room = 9 - total[c == RAINBOW ? low : c], v = -1, next = -1;
        for (int i = 6; i >= 0 && next < 0; i--) {
            if ((cards[s] >> i & 1) == 0 || i > room) continue;
            if (v < 0) v = i;
            else next = i;
        }
        if (roll && next >= 0 && rnd.nextInt(2) == 0) v = next;
        return (v < 0 ? lowest(cards[s]) : v) * 4 + c;
    }

    boolean think() {
        if (job == J_TURN) {
            busy = false;
            move(turnChoice(actor));
            return true;
        }
        while (jobSeat < P && (bot[jobSeat] < 0 || subCard[jobSeat] >= 0)) jobSeat++;
        if (jobSeat == P) return true;
        int s = jobSeat, lvl = bot[s];
        if (lvl == EASY) {
            submit(s, pickCard(cards[s]), pickChip(s));
        } else if (lvl == NORMAL) {
            int h = usualHand(s, true);
            submit(s, h / 4, h % 4);
        } else {
            // 어려움: the others are taken to hand in by the 보통 rule, and each card and chip it holds is played out against that.
            if (!guessed) {
                for (int o = 0; o < P; o++) {
                    int h = usualHand(o, false);
                    sc[o] = h / 4;
                    sk[o] = h % 4;
                }
                opt = 0;
                guessed = true;
                return false;
            }
            // Choice opt is card 6 - opt / 4 with chip opt % 4; acc is the penalty it would cost.
            for (int n = 0; n < SIMS && opt < 28; opt++) {
                int v = 6 - opt / 4, c = opt % 4;
                if ((cards[s] >> v & 1) == 0 || chips[s][c] == 0) continue;
                System.arraycopy(sc, 0, tc, 0, P);
                System.arraycopy(sk, 0, tk, 0, P);
                tc[s] = v;
                tk[s] = c;
                order(tc, tk, lead, to);
                System.arraycopy(total, 0, st, 0, 3);
                System.arraycopy(stones, 0, ss, 0, 3);
                acc[opt] = (sim(tc, tk, to, 0, 0, s) + 99) / 100;
                n++;
            }
            if (opt < 28) return false;
            // What the 보통 rule would hand in, unless something else costs fewer points.
            int best = (6 - sc[s]) * 4 + sk[s];
            for (int i = 0; i < 28; i++)
                if ((cards[s] >> (6 - i / 4) & 1) != 0 && chips[s][i % 4] > 0 && acc[i] < acc[best]) best = i;
            guessed = false;
            submit(s, 6 - best / 4, best % 4);
        }
        jobSeat++;
        return false;
    }

    /** What bot s does with its stone now: a scale, or -1 to pass. */
    private int turnChoice(int s) {
        int v = subCard[s], chip = subChip[s], lvl = bot[s];
        if (lvl == EASY) return chip == RAINBOW ? rnd.nextInt(3) : chip;
        if (lvl == NORMAL) return usual(v, chip, canPass, total, stones);
        // 어려움: each thing it may do, then the rest of the round on the 보통 rule. Putting it on comes before passing on a level score.
        int best = -2, bestScore = 0;
        for (int ch = 0; ch < 4; ch++) {
            int choice = ch == 3 ? -1 : ch;
            if (choice < 0 ? !canPass : chip != RAINBOW && chip != choice) continue;
            System.arraycopy(total, 0, st, 0, 3);
            System.arraycopy(stones, 0, ss, 0, 3);
            System.arraycopy(passed, 0, sp, 0, npass);
            int np = npass, score = 0;
            if (choice < 0) sp[np++] = s;
            else score = 100 * load(st, ss, choice, v);
            score += sim(subCard, subChip, ord, at, np, s);
            if (best == -2 || score < bestScore) {
                best = choice;
                bestScore = score;
            }
        }
        return best;
    }

    // ---- result ----
    String round() {
        return Math.min(round + 1, ROUNDS) + "/" + ROUNDS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++)
            if (penalty[s] < penalty[seat] || penalty[s] == penalty[seat] && lastHit[s] < lastHit[seat]) p++;
        return p;
    }

    String note(int seat) {
        return "벌점 " + penalty[seat] + (place(seat) >= P - 1 ? " 탈락" : "");
    }

    int score() {
        return 100 - penalty[0];
    }

    String scoreText(int v) {
        return "벌점 " + (100 - v);
    }

    // ---- painting ----
    /** A chip of kind c: each colour has its own shape, the rainbow is a striped square. */
    static void chip(Graphics g, int c, int cx, int cy, int r) {
        if (c == RAINBOW) {
            for (int i = 0; i < 3; i++) {
                g.setColor(RGB[i]);
                g.fillRect(cx - r, cy - r + i * (2 * r + 1) / 3, 2 * r + 1, (2 * r + 1) / 3 + 1);
            }
            return;
        }
        g.setColor(RGB[c]);
        if (c == 0) g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        else if (c == 1) g.fillRect(cx - r, cy - r, 2 * r + 1, 2 * r + 1);
        else for (int i = 0; i <= 2 * r; i++) g.drawLine(cx - i / 2, cy - r + i, cx + i / 2, cy - r + i);
    }

    private void card(Graphics g, int x, int y, int w, int h, String text, boolean on) {
        g.setColor(on ? Arcade.TEXT : Arcade.SUB);
        g.fillRoundRect(x - 1, y - 1, w + 2, h + 2, 6, 6);
        g.setColor(Arcade.WHITE);
        g.fillRoundRect(x, y, w, h, 4, 4);
        g.setColor(Arcade.TEXT);
        g.drawString(text, x + w / 2, y + (h - lineH) / 2, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, picking = me && phase == P_PICK && subCard[0] < 0, placing = me && phase == P_TURN && actor == 0;
        for (int c = 0; c < 3; c++) {
            int x = 6 + c * 77, y = top + 2;
            Arcade.card(g, x, y, 74, 50, 12);
            if (c == flash && phase == P_MOVE) {
                g.setColor(BAD);
                frame(g, x - 1, y - 1, 76, 52, 3);
            } else if (placing && subChip[0] == RAINBOW && c == cs) {
                g.setColor(Arcade.ACCENT);
                frame(g, x - 1, y - 1, 76, 52, 2);
            }
            chip(g, c, x + 13, y + 11, 5);
            g.setColor(Arcade.SUB);
            g.drawString(CHIP[c], x + 24, y + 3, TL);
            g.drawString("돌 " + stones[c], x + 68, y + 21, TR);
            int danger = total[c] >= 12 ? BAD : total[c] >= 9 ? WARN : Arcade.TEXT;
            g.setColor(danger);
            Arcade.bold(g, "" + total[c], x + 8, y + 21, TL);
            g.setColor(Arcade.SURFACE2);
            g.fillRect(x + 6, y + 40, 62, 5);
            g.setColor(danger == Arcade.TEXT ? GOOD : danger);
            g.fillRect(x + 6, y + 40, 62 * total[c] / LIMIT, 5);
        }
        int y = top + 57;
        for (int s = 0; s < P; s++, y += 18) {
            if ((phase == P_TURN || phase == P_MOVE) && actor == s) {
                g.setColor(Arcade.SURFACE2);
                g.fillRoundRect(2, y - 1, w - 4, 18, 8, 8);
            }
            if (s == lead) {
                g.setColor(Arcade.ACCENT);
                Arcade.play(g, 2, y + 8, 4);
            }
            face(g, s, 18, y + 8, 7);
            g.setColor(Arcade.TEXT);
            if (s == 0) Arcade.bold(g, seat(s), 30, y, TL);
            else g.drawString(seat(s), 30, y, TL);
            if (subCard[s] >= 0) {
                boolean open = phase > P_REVEAL || phase == P_REVEAL && s < shown || s == 0 && me;
                card(g, 84, y, 15, 15, open ? "" + subCard[s] : "?", open);
                if (open) chip(g, subChip[s], 110, y + 8, 5);
                if (putOn[s] >= 0) {
                    g.setColor(Arcade.SUB);
                    g.drawLine(120, y + 8, 130, y + 8);
                    Arcade.play(g, 130, y + 8, 3);
                    chip(g, putOn[s], 142, y + 8, 5);
                } else if (phase >= P_TURN) {
                    boolean waits = false;
                    for (int i = 0; i < npass; i++) waits |= passed[i] == s;
                    if (waits) {
                        g.setColor(Arcade.ACCENT);
                        g.drawString("넘김", 122, y, TL);
                    }
                }
            }
            g.setColor(s == hitRound && flash >= 0 && phase == P_MOVE ? BAD : Arcade.SUB);
            g.drawString("벌점 " + penalty[s], w - 6, y, TR);
        }
        y += 4;
        for (int v = 0; v < 7; v++) {
            int x = 8 + v * 26;
            if ((cards[0] >> v & 1) == 0) {
                g.setColor(Arcade.SURFACE2);
                g.fillRoundRect(x, y, 22, 20, 6, 6);
                continue;
            }
            card(g, x, y, 22, 20, "" + v, true);
            if (picking && v == cc) {
                g.setColor(Arcade.ACCENT);
                frame(g, x - 3, y - 3, 28, 26, 2);
            }
        }
        for (int c = 0; c < 4; c++) {
            int x = 8 + c * 46;
            chip(g, c, x + 8, y + 34, 6);
            g.setColor(chips[0][c] > 0 ? Arcade.TEXT : 0xC9CED6);
            g.drawString("x" + chips[0][c], x + 18, y + 26, TL);
            if (picking && c == ck) {
                g.setColor(Arcade.ACCENT);
                frame(g, x - 2, y + 24, 40, 20, 2);
            }
        }
        String s = said;
        int color = flash >= 0 && phase == P_MOVE ? BAD : Arcade.TEXT;
        if (phase == P_PICK) {
            s = picking ? "4 6 카드, 2 8 칩, 5 내기" : "모두 낼 때까지 기다려요";
            color = Arcade.SUB;
        } else if (phase == P_REVEAL) {
            s = "한꺼번에 열어요";
        } else if (placing) {
            s = (subChip[0] == RAINBOW ? "4 6 저울, " : "") + "5 놓기" + (canPass ? ", # 넘기기" : "");
            color = Arcade.ACCENT;
        } else if (phase == P_REST) {
            s = round == ROUNDS / 2 ? "카드와 칩을 새로 받아요" : "다음 판이에요";
            color = Arcade.SUB;
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "저울 셋에 무게를 올려요", "저울이 13 이상이 되면", "올린 사람이 넘친 거예요", "그 저울에 있던 돌 수만큼", "벌점을 받아요", "벌점이 적어야 이겨요"},
            {"몰래 내기", "무게 카드 0 부터 6 까지와", "색 칩 일곱 개를 받아요", "판마다 카드 한 장과", "칩 하나를 몰래 내요", "칩 색이 올릴 저울이에요"},
            {"놓는 순서", "모두 한꺼번에 열어요", "무지개 칩이 가장 먼저예요", "그다음은 큰 숫자부터예요", "같으면 선부터 차례로 가요", "무지개는 놓을 때", "저울을 골라요"},
            {"넘기기", "내 차례에 한 번 넘길 수 있어요", "넘긴 돌은 모두 놓은 뒤에", "늦게 넘긴 사람부터 놓아요", "그때는 꼭 놓아야 해요"},
            {"넘치면", "저울에 있던 돌을 다 가져가고", "내 돌만 저울에 남아요", "마지막에 넘친 사람이", "다음 판의 선이에요", "일곱 판 뒤에 카드와 칩을", "새로 받고 저울은 그대로예요"},
            {"키와 시간", "4 6 카드, 2 8 칩, 5 내기", "내 차례에 5 놓기, # 넘기기", "무지개는 4 6 으로 저울을 골라요", "내기 30초, 놓기 15초예요", "시간이 다 되면 가장 작은 카드와", "앞쪽 칩이 나가요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        int[] eg = {7, 12, 3};
        for (int c = 0; c < 3; c++) {
            int x = cx - 100 + c * 70;
            Arcade.card(g, x, y, 60, 34, 10);
            chip(g, c, x + 14, y + 17, 6);
            g.setColor(eg[c] >= 12 ? BAD : Arcade.TEXT);
            Arcade.bold(g, "" + eg[c], x + 40, y + 9, TC);
        }
        return 38;
    }
}
