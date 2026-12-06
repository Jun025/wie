/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 동전 항아리 (G08), the person and three bots. A jar starts with one black coin and one
 * white coin inside; nobody sees into it again. On a turn a seat puts in one to five coins,
 * black and white as it likes, in front of everyone, and hands the jar to another seat. That
 * seat has to say how many coins of one colour are in the jar: black the first time, white the
 * next, and so on in turn. Then anyone else may doubt it (only the first doubt counts):
 *   the number was wrong: the doubter +1, the seat that said it -1, and it takes the next turn;
 *   the number was right: the doubter -1, and takes the next turn;
 *   no number in time: -1, and it takes the next turn.
 * In each of these the jar is opened, thrown away and replaced by a new one. If nobody doubts,
 * the jar stays shut and the seat that answered takes the next turn with it.
 * Anyone may press reset at any time. Once three have, the jar is opened and replaced, and the
 * seat that did not press has to name both counts first: +3 if right, -2 if either is wrong.
 * First to 5 points wins.
 *
 * Made to fit the handset: doubting goes by turns (the person is asked first, for five seconds,
 * then the bots in seat order); reset presses are counted as a turn starts; one jar is in play
 * at a time (the plan's «모든 항아리» is that jar); and after 30 turns the highest score wins,
 * because bots that remember well never doubt each other and a round would not end.
 *
 * A bot's memory: each time another seat puts coins in, it gets one colour's count wrong by
 * one with a chance by level (FORGET), and trusts itself that much less. It says the number it
 * believes, doubts a number that is not the one it believes as often as it trusts itself, and
 * presses reset once it trusts itself too little (VOTE). 쉬움 puts in one to five coins and
 * hands the jar to anyone; 보통 three to five; 어려움 four or five, and to whoever is ahead.
 */

import javax.microedition.lcdui.Graphics;

final class CoinJar extends Game {
    static final int P = 4, GOAL = 5, TURNS = 30, MOST = 5;
    static final int[] FORGET = {30, 15, 6}, VOTE = {40, 35, 30};
    static final String[] COLOR = {"검정", "흰색"};
    static final int P_PUT = 0, P_SHOW = 1, P_ASK = 2, P_DOUBT = 3, P_RESET = 4, P_OPEN = 5, P_REST = 6, P_END = 7;
    static final int O_DOUBT = 0, O_SILENT = 1, O_RESET = 2;
    static final int PUT_T = 150, ASK_T = 100, DOUBT_T = 50, GUESS_T = 150, SHOW_T = 18, BOT_T = 8, OPEN_T = 12, RESULT_T = 28, REST_T = 8;
    /** The jar is the game's kind's colour, its rim and lid that colour in shade. */
    static final int CLAY = Ui.KIND[MEMORY - 1], CLAY2 = Ui.KIND_LIP[MEMORY - 1];

    /** What the jar holds, black and white; what each bot believes it holds, and how much it trusts that (out of 100). */
    final int[] jar = new int[2], conf = new int[P], score = new int[P];
    final int[][] mem = new int[P][2];
    final boolean[] reset = new boolean[P];
    /** What went into this jar, put by put: for 기록 도움. */
    final int[] hb = new int[TURNS + 1], hw = new int[TURNS + 1];
    /** The colour asked next, whose turn it is, who holds the jar, the number said, who doubted (-1 nobody). */
    int nh, jarNo, ask, turn, to, said, doubter, challenger, turns, phase, wait;
    /** While the jar is open: why (O_*), whether its counts show yet, the counts, and whether the number or the guess was right. */
    int why, wasB, wasW, guessB, guessW;
    boolean shown, right, ending;
    /** The person's entries: coins to put in, the seat to hand to, the field the cursor is on, the digits typed, 기록 도움. */
    int pb, pw, pto, field, typed, typedB;
    boolean aid;
    private String flash, hint;
    final String[] log = new String[3];

    int id() {
        return 8;
    }

    int tags() {
        return tags(MEMORY, MIND, BUNDLE1);
    }

    String name() {
        return "동전 항아리";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        jar(g, cx, cy - 4, 2, false);
    }

    void begin() {
        for (int s = 0; s < P; s++) score[s] = 0;
        for (int i = 0; i < log.length; i++) log[i] = null;
        jarNo = turns = 0;
        ask = 0;
        challenger = doubter = -1;
        aid = shown = ending = false;
        newJar();
        turn = rnd.nextInt(P);
        startTurn();
    }

    private void newJar() {
        jar[0] = jar[1] = 1;
        jarNo++;
        nh = 0;
        for (int s = 0; s < P; s++) {
            mem[s][0] = mem[s][1] = 1;
            conf[s] = 100;
            reset[s] = false;
        }
    }

    private void say(String s) {
        for (int i = log.length - 1; i > 0; i--) log[i] = log[i - 1];
        log[0] = s;
    }

    /** A score for the screen: one under zero in words. */
    static String points(int v) {
        return v < 0 ? "빼기 " + -v + "점" : v + "점";
    }

    private void startTurn() {
        time = full = 0;
        flash = hint = null;
        shown = false;
        // Reset presses are counted as a turn starts. A bot presses once it trusts its memory too little.
        int votes = 0;
        for (int s = 0; s < P; s++) {
            if (bot[s] >= 0 && conf[s] < VOTE[bot[s]]) reset[s] = true;
            if (reset[s]) votes++;
        }
        if (votes >= 3) {
            challenger = -1;
            for (int s = 0; s < P; s++) if (!reset[s]) challenger = s;
            say(votes == P ? "모두 리셋을 눌렀어요" : "세 사람이 리셋을 눌렀어요");
            if (challenger < 0) {
                open(O_RESET);
                return;
            }
            say(who(challenger) + " 전부 맞히기에 도전해요");
            phase = P_RESET;
            if (bot[challenger] >= 0) {
                wait = BOT_T;
            } else {
                clock(GUESS_T);
                typed = typedB = -1;
            }
            return;
        }
        phase = P_PUT;
        if (bot[turn] >= 0) {
            busy = true;
        } else {
            clock(PUT_T);
            pb = 1;
            pw = field = 0;
            pto = (turn + 1) % P;
        }
    }

    /** One more press for reset; it counts when the next turn starts. */
    void vote(int s) {
        if (phase < P_OPEN) reset[s] = true;
    }

    /** The seat whose turn it is puts b black and w white coins in, one to five in all, and hands the jar to another seat. */
    boolean put(int b, int w, int receiver) {
        if (phase != P_PUT || b < 0 || w < 0 || b + w < 1 || b + w > MOST || receiver < 0 || receiver >= P || receiver == turn) return false;
        jar[0] += b;
        jar[1] += w;
        hb[nh] = b;
        hw[nh++] = w;
        for (int s = 0; s < P; s++) {
            if (bot[s] < 0) continue;
            int rb = b, rw = w;
            if (s != turn) {
                // What it saw go in, with one colour off by one now and then; and it knows its memory wears.
                if (rnd.nextInt(100) < FORGET[bot[s]]) {
                    int slip = rnd.nextInt(2) == 0 ? 1 : -1;
                    if (rnd.nextInt(2) == 0) rb += slip;
                    else rw += slip;
                }
                conf[s] = conf[s] * (100 - FORGET[bot[s]]) / 100;
            }
            mem[s][0] = Math.max(0, mem[s][0] + rb);
            mem[s][1] = Math.max(0, mem[s][1] + rw);
        }
        to = receiver;
        flash = who(turn) + " 검정 " + b + ", 흰색 " + w + " 넣었어요";
        say(who(turn) + " " + (to == 0 ? "나" : seat(to)) + "에게 건넸어요");
        sound(Sound.MOVE);
        phase = P_SHOW;
        wait = SHOW_T;
        time = full = 0;
        return true;
    }

    /** The seat holding the jar says how many coins of the asked colour are in it; n under 0: it said nothing in time. */
    boolean answer(int n) {
        if (phase != P_ASK) return false;
        time = full = 0;
        if (n < 0) {
            say(who(to) + " 답하지 못했어요");
            score[to]--;
            doubter = -1;
            open(O_SILENT);
            return true;
        }
        said = n;
        say(who(to) + " " + COLOR[ask] + "이 " + n + "개라고 했어요");
        sound(Sound.TOGGLE);
        phase = P_DOUBT;
        // The person is asked first; the bots after, in seat order.
        if (bot[0] < 0 && to != 0) clock(DOUBT_T);
        else wait = BOT_T;
        return true;
    }

    /** Seat s doubts the number said (only the first doubt counts); s under 0: nobody does, and the jar goes on. */
    boolean doubt(int s) {
        if (phase != P_DOUBT || s == to) return false;
        time = full = 0;
        if (s < 0) {
            say("아무도 의심하지 않았어요");
            ask ^= 1;
            turn = to;
            endTurn();
            return true;
        }
        doubter = s;
        say(who(s) + " 의심했어요");
        open(O_DOUBT);
        return true;
    }

    private void botsDoubt() {
        for (int i = 1; i < P; i++) {
            int s = (to + i) % P;
            if (bot[s] >= 0 && mem[s][ask] != said && rnd.nextInt(100) < conf[s]) {
                doubt(s);
                return;
            }
        }
        doubt(-1);
    }

    /** The seat that did not press reset names both counts; b under 0: it named nothing in time, which counts as wrong. */
    boolean guess(int b, int w) {
        if (phase != P_RESET) return false;
        guessB = b;
        guessW = w;
        say(b < 0 ? who(challenger) + " 답하지 못했어요" : who(challenger) + " 검정 " + b + "개, 흰색 " + w + "개라고 했어요");
        open(O_RESET);
        return true;
    }

    private void open(int reason) {
        why = reason;
        phase = P_OPEN;
        shown = false;
        wait = OPEN_T;
        time = full = 0;
    }

    /** The open jar shows, and the points move. */
    private void reveal() {
        shown = true;
        wasB = jar[0];
        wasW = jar[1];
        if (why == O_DOUBT) {
            right = jar[ask] == said;
            if (right) {
                score[doubter]--;
                turn = doubter;
                say("말이 맞았어요. " + who(doubter) + " 1점을 잃어요");
            } else {
                score[doubter]++;
                score[to]--;
                turn = to;
                say("말이 틀렸어요. " + who(doubter) + " 1점을 얻어요");
            }
            ask ^= 1;
        } else if (why == O_SILENT) {
            turn = to;
            ask ^= 1;
        } else if (challenger >= 0) {
            right = guessB == jar[0] && guessW == jar[1];
            score[challenger] += right ? 3 : -2;
            say(right ? "다 맞혔어요. " + who(challenger) + " 3점을 얻어요" : "틀렸어요. " + who(challenger) + " 2점을 잃어요");
        }
        sound(Sound.TOGGLE);
        for (int s = 0; s < P; s++) ending |= score[s] >= GOAL; // five points: it ends here, with no turn after
    }

    private void endTurn() {
        turns++;
        for (int s = 0; s < P; s++) ending |= score[s] >= GOAL;
        if (ending || turns >= TURNS) {
            phase = P_END;
            over = true;
        } else {
            phase = P_REST;
            wait = REST_T;
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        hint = null;
        boolean digit = code >= '0' && code <= '9', typing = phase == P_ASK && to == 0 || phase == P_RESET && challenger == 0;
        if (code == '*') {
            vote(0);
        } else if (typing) {
            // Two digits at most; a third starts the number again. # (or the left soft key) hands it in.
            if (digit) {
                typed = typed < 0 || typed > 9 ? code - '0' : typed * 10 + code - '0';
            } else if ((code == '#' || act == SOFT) && typed >= 0) {
                if (phase == P_ASK) {
                    answer(typed);
                } else if (typedB < 0) {
                    typedB = typed;
                    typed = -1;
                } else {
                    guess(typedB, typed);
                }
            }
        } else if (code == '0') {
            if (level() == EASY) aid = !aid;
        } else if (phase == P_PUT && turn == 0) {
            if (act == LEFT || act == RIGHT) {
                field = (field + (act == LEFT ? 2 : 1)) % 3;
            } else if (act == UP || act == DOWN) {
                int d = act == UP ? 1 : -1;
                if (field == 0) pb = Math.max(0, Math.min(MOST - pw, pb + d));
                else if (field == 1) pw = Math.max(0, Math.min(MOST - pb, pw + d));
                else pto = 1 + (pto - 1 + (d > 0 ? 1 : P - 2)) % (P - 1);
            } else if (act == FIRE || code == '#') {
                if (!put(pb, pw, pto)) hint = "동전은 1개에서 5개까지 넣어요";
            }
        } else if (phase == P_DOUBT && to != 0 && full > 0) {
            if (act == FIRE) doubt(0);
            else if (code == '#') botsDoubt();
        }
    }

    void tick() {
        if (phase == P_PUT) {
            if (timeUp()) put(1, 0, (turn + 1) % P);
        } else if (phase == P_ASK) {
            if (full > 0 ? timeUp() : --wait == 0) answer(bot[to] >= 0 ? mem[to][ask] : -1);
        } else if (phase == P_DOUBT) {
            if (full > 0 ? timeUp() : --wait == 0) botsDoubt();
        } else if (phase == P_RESET) {
            if (full > 0) {
                if (timeUp()) guess(-1, -1);
            } else if (--wait == 0) {
                guess(mem[challenger][0], mem[challenger][1]);
            }
        } else if (--wait > 0) {
            return;
        } else if (phase == P_SHOW) {
            phase = P_ASK;
            flash = null;
            if (bot[to] >= 0) {
                wait = BOT_T;
            } else {
                clock(ASK_T);
                typed = -1;
            }
        } else if (phase == P_OPEN) {
            if (!shown) {
                reveal();
                wait = RESULT_T;
            } else {
                // The opened jar is thrown away. After a reset the turn stays where it was.
                newJar();
                challenger = -1;
                endTurn();
            }
        } else if (phase == P_REST) {
            startTurn();
        }
    }

    boolean think() {
        int s = turn, lvl = bot[s], n = lvl == EASY ? 1 + rnd.nextInt(5) : lvl == NORMAL ? 3 + rnd.nextInt(3) : 4 + rnd.nextInt(2);
        int b = rnd.nextInt(n + 1), receiver = (s + 1 + rnd.nextInt(P - 1)) % P;
        if (lvl == HARD) {
            // To whoever is ahead: that seat has the most to lose from a wrong number.
            for (int i = 1; i < P; i++) if (score[(s + i) % P] > score[receiver]) receiver = (s + i) % P;
        }
        put(b, n - b, receiver);
        return true;
    }

    // ---- result ----
    String round() {
        return Math.min(turns + 1, TURNS) + "/" + TURNS;
    }

    String soft() {
        return bot[0] < 0 && (phase == P_ASK && to == 0 || phase == P_RESET && challenger == 0) ? "답하기" : null;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (score[s] > score[seat]) p++;
        return p;
    }

    String note(int seat) {
        return points(score[seat]);
    }

    int score() {
        return score[0] + 100;
    }

    String scoreText(int v) {
        return points(v - 100);
    }

    // ---- painting ----
    /** A coin of colour c; the pen is left dark, for the number that goes beside it. */
    private static void coin(Graphics g, int c, int cx, int cy, int r) {
        g.setColor(c == 0 ? Ui.FAINT : Ui.PAPER); // a black coin is black inside a rim, so it shows on the dark
        g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        if (c == 0) {
            g.setColor(Ui.BLACK);
            g.fillArc(cx - r + 1, cy - r + 1, 2 * r - 1, 2 * r - 1, 0, 360);
        }
        g.setColor(Ui.TEXT);
    }

    /** A jar with the middle of its mouth at (cx, y), {@code k} times 11 pixels wide; open, its lid is off and coins look out. */
    private static void jar(Graphics g, int cx, int y, int k, boolean open) {
        if (open) {
            coin(g, 0, cx - 2 * k, y - k, 2 * k);
            coin(g, 1, cx + 3 * k, y - 2 * k, 2 * k);
        }
        g.setColor(CLAY2);
        g.fillRoundRect(cx - 4 * k, y, 8 * k, 2 * k, k, k);
        g.setColor(CLAY);
        g.fillRoundRect(cx - 3 * k, y + k, 6 * k, 3 * k, k, k);
        g.fillRoundRect(cx - 5 * k - k / 2, y + 3 * k, 11 * k, 9 * k, 6 * k, 6 * k);
        if (open) return;
        g.setColor(CLAY2);
        g.fillRoundRect(cx - 3 * k, y - k, 6 * k, 2 * k, k, k);
        g.fillRect(cx - k, y - 2 * k, 2 * k, k);
    }

    private void box(Graphics g, int x, int y, int bw, boolean on) {
        g.setColor(on ? Ui.ACCENT : Ui.LINE);
        g.fillRoundRect(x - 2, y - 2, bw + 4, lineH + 12, 12, 12);
        g.setColor(Ui.CARD);
        g.fillRoundRect(x, y, bw, lineH + 8, 10, 10);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0;
        int ph = 3 * lineH + 6;
        for (int s = 0; s < P; s++) {
            int x = 3 + s * 59, y = top + 1;
            boolean acts = phase <= P_SHOW ? s == turn : phase <= P_DOUBT ? s == to : phase == P_RESET && s == challenger;
            if (acts) {
                g.setColor(Ui.ACCENT);
                g.fillRoundRect(x - 2, y - 2, 60, ph + 4, 12, 12);
            }
            Ui.panel(g, x, y, 56, ph);
            face(g, s, x + 10, y + 9, 6);
            g.setColor(Ui.TEXT);
            if (s == 0) Arcade.bold(g, seat(s), x + 20, y + 2, TL);
            else g.drawString(seat(s), x + 20, y + 2, TL);
            g.setColor(score[s] >= GOAL - 1 ? GOOD : score[s] < 0 ? BAD : Ui.TEXT);
            Arcade.bold(g, points(score[s]), x + 28, y + lineH + 2, TC);
            if (reset[s]) {
                g.setColor(WARN);
                g.drawString("리셋", x + 28, y + 2 * lineH + 3, TC);
            } else if (phase == P_DOUBT && s == to) {
                g.setColor(Ui.SUB);
                g.drawString(said + "개", x + 28, y + 2 * lineH + 3, TC);
            }
        }
        // The jar, and what everyone knows about it.
        int jy = top + ph + 22;
        boolean open = phase == P_OPEN && shown;
        jar(g, 44, jy, 5, open);
        g.setColor(Ui.INK);
        Arcade.bold(g, "" + jarNo, 44, jy + 30, TC);
        int tx = 88, y = top + ph + 10;
        g.setColor(Ui.TEXT);
        if (open) {
            Arcade.bold(g, "열어 보니", tx, y, TL);
            coin(g, 0, tx + 6, y + lineH + 10, 6);
            Arcade.bold(g, "" + wasB, tx + 18, y + lineH + 3, TL);
            coin(g, 1, tx + 56, y + lineH + 10, 6);
            Arcade.bold(g, "" + wasW, tx + 68, y + lineH + 3, TL);
            if (why != O_SILENT) {
                g.setColor(right ? GOOD : BAD);
                g.drawString(why == O_RESET ? (challenger < 0 ? "" : right ? "다 맞혔어요" : "틀렸어요") : right ? "말이 맞았어요" : "말이 틀렸어요", tx, y + 2 * lineH + 8, TL);
            }
        } else {
            Arcade.bold(g, jarNo + "번 항아리", tx, y, TL);
            g.setColor(Ui.SUB);
            g.drawString("처음에 검정 1, 흰색 1", tx, y + lineH + 2, TL);
            g.drawString("다음에 물을 색", tx, y + 2 * lineH + 6, TL);
            coin(g, ask, tx + 102, y + 2 * lineH + 13, 6);
            g.drawString(COLOR[ask], tx + 112, y + 2 * lineH + 6, TL);
        }
        y = top + ph + 88;
        if (flash != null) {
            g.setColor(Ui.RAISED);
            g.fillRoundRect(6, y - 3, w - 12, lineH + 6, 10, 10);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, flash, w / 2, y, TC);
        } else if (log[1] != null) {
            g.setColor(Ui.SUB);
            g.drawString(log[1], w / 2, y, TC);
        }
        if (log[0] != null) {
            g.setColor(Ui.TEXT);
            g.drawString(log[0], w / 2, y + lineH + 5, TC);
        }
        y += 2 * lineH + 14;
        String s = hint;
        int color = BAD;
        boolean asked = me && phase == P_ASK && to == 0, guessing = me && phase == P_RESET && challenger == 0;
        if (me && phase == P_PUT && turn == 0) {
            for (int f = 0; f < 3; f++) {
                int x = 8 + f * 76;
                box(g, x, y, 72, f == field);
                g.setColor(Ui.TEXT);
                if (f == 2) {
                    face(g, pto, x + 14, y + lineH / 2 + 4, 6);
                    g.drawString(seat(pto) + "에게", x + 24, y + 4, TL);
                } else {
                    coin(g, f, x + 14, y + lineH / 2 + 4, 6);
                    g.drawString(COLOR[f], x + 24, y + 4, TL);
                    Arcade.bold(g, "" + (f == 0 ? pb : pw), x + 60, y + 4, TC);
                }
            }
            if (s == null) {
                s = "4 6 칸, 2 8 바꾸기, 5 넣기";
                color = Ui.ACCENT;
            }
        } else if (asked || guessing) {
            for (int f = guessing ? 0 : ask; f <= (guessing ? 1 : ask); f++) {
                int x = guessing ? 44 + f * 80 : 84, v = guessing && f == 0 && typedB >= 0 ? typedB : typed;
                boolean on = !guessing || f == (typedB < 0 ? 0 : 1);
                box(g, x, y, 72, on);
                coin(g, f, x + 14, y + lineH / 2 + 4, 6);
                g.setColor(Ui.TEXT);
                Arcade.bold(g, on && v < 0 || !on && f == 1 ? "?" : v + "개", x + 46, y + 4, TC);
            }
            if (s == null) {
                s = guessing ? "검정, 흰색 순서로 숫자와 #" : COLOR[ask] + "이 몇 개인가요? 숫자와 #";
                color = Ui.ACCENT;
            }
        } else if (me && phase == P_DOUBT && to != 0 && full > 0 && s == null) {
            s = "5 의심, # 넘김";
            color = Ui.ACCENT;
        }
        if (aid && nh > 0 && phase < P_OPEN) {
            // 기록 도움 (쉬움): every put into this jar, black then white.
            int n = Math.min(nh, 6), ay = bottom - 4 * lineH - 4;
            g.setColor(Ui.SUB);
            g.drawString("넣은 기록", 8, ay, TL);
            for (int i = 0; i < n; i++) {
                int x = 8 + i * 38, k = nh - n + i;
                coin(g, 0, x + 5, ay + lineH + 8, 4);
                g.setColor(Ui.TEXT);
                g.drawString("" + hb[k], x + 11, ay + lineH + 1, TL);
                coin(g, 1, x + 23, ay + lineH + 8, 4);
                g.setColor(Ui.TEXT);
                g.drawString("" + hw[k], x + 29, ay + lineH + 1, TL);
            }
        }
        if (s == null && me && phase < P_OPEN) {
            s = level() == EASY ? (reset[0] ? "0 기록 도움" : "0 기록 도움, * 리셋") : reset[0] ? "리셋을 눌렀어요" : "* 리셋";
            color = Ui.SUB;
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "항아리에 동전을 넣고 건네요", "받은 사람은 그 색 동전이", "몇 개인지 말해야 해요", "넣는 것을 잘 보고 외워요", "먼저 5점이 되면 이겨요"},
            {"차례", "항아리에는 처음에 검정 하나와", "흰색 하나가 들어 있어요", "차례에 동전을 1개에서 5개까지", "넣고 다른 사람에게 건네요", "받은 사람은 검정과 흰색을", "번갈아 가며 답해요"},
            {"의심", "답이 나오면 5초 동안", "의심할 수 있어요", "답이 틀렸으면 의심한 사람이", "1점을 얻고 답한 사람이 잃어요", "답이 맞았으면 의심한 사람이", "1점을 잃어요"},
            {"항아리 바꾸기", "의심하면 항아리를 열어 보고", "새 항아리로 바꿔요", "점수를 잃은 사람이", "새 항아리로 차례를 시작해요", "아무도 의심하지 않으면", "답한 사람이 다음 차례예요"},
            {"리셋", "* 를 누르면 리셋에 한 표예요", "세 사람이 누르면 항아리를 열어요", "누르지 않은 한 사람은", "검정과 흰색을 모두 맞혀야 해요", "맞히면 3점을 얻고", "틀리면 2점을 잃어요"},
            {"키와 시간", "넣기는 4 6 칸, 2 8 바꾸기, 5", "답하기는 숫자를 누르고 #", "의심은 5, 넘기려면 #", "넣기 15초, 답하기 10초예요", "서른 차례가 지나면 점수 순서예요", "쉬움은 0 으로 넣은 기록을 봐요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        jar(g, cx, y + 16, 4, true);
        return 68;
    }
}
