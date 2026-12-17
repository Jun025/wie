/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 구슬 아끼기 (G45), three against three: the person with two bots, and three bots across. Everyone starts with
 * ten marbles. Each round everyone puts any number of its marbles, none to all, into its side's jar in secret;
 * the side whose jar holds more wins the round. Only what the losing side put in is shown, as one number: not
 * who put what, and nothing of the winning jar. Marbles put in are gone, won or lost. Level jars make the round
 * void (the marbles are gone all the same). The first side to win three rounds ends the game, five rounds at
 * the most. Then the winning side stands first, the one with the most marbles left at its head, and the losing
 * side after it in the same order: a side has to win, and a seat has to save.
 *
 * Promises (Pact.java), one time of speaking a round, to a seat of one's own side: 「이번엔 내가 n개 낼게요」
 * (the one who says it puts in n or more) and 「이번엔 많이 내 줘요」 (the one asked puts in MANY or more, or all
 * it has). Nobody's own count is ever public, so a promise could not be told kept from broken: here the two of a
 * promise are shown what the other put in when the round opens.
 *
 * The bots make up their minds before the person does: decide() reads the seat's own marbles, the rounds each
 * side has won, the losing sums shown so far, and its own promises. It reads nothing another seat put in or has
 * left. 쉬움 puts in any number up to four. 보통 spreads what it has over the rounds left and one more (it means
 * to have a round's worth over at the end: spreading it all left every seat with nothing) and leans by its
 * temperament: 의리형 one more while its side is behind, 계산형 one less, 변덕형 one either way; everyone one more
 * when the other side needs one round only. 어려움 first reckons what the other side has left from the sums it
 * was shown to lose with (a side that won put in at least that round's losing sum, taken as two more), spreads
 * that over the rounds left, and puts in its third of one more than that. A promise it keeps lifts what it puts
 * in to what it said; one it breaks holds it under that.
 *
 * What the plan's section for G45 does not say and is settled here: after five rounds the side with more rounds
 * won wins, then the side with more marbles left, and with those level too there is no winning side (all six
 * stand by marbles left); the time limit (20 s, then what the cursor shows goes in); what a seat's line on the
 * strip may show (the person's own marbles; a promise's partner's count for that round; everyone's marbles left
 * once the game is over).
 */

import javax.microedition.lcdui.Graphics;

final class MarbleSave extends Game implements Pact.Host {
    static final int P = 6, TEAM = 3, ROUNDS = 5, NEED = 3, START = 10, MANY = 3, WIN = 3;
    static final int P_DEAL = 0, P_PICK = 1, P_OPEN = 2, P_SHOW = 3, P_END = 4;
    static final int PICK_T = 200, COUNT_T = 2, SHOW_T = 40, TALKS = 1;
    static final int VOID = -1;
    static final String[] SIDE = {"우리 편", "상대 편"};

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** Per seat: marbles left, what it put in this round, a bot's mind before everyone is in. */
    final int[] left = new int[P], put = new int[P], plan = new int[P];
    /** Rounds won by each side; the same per seat, for the score board. */
    final int[] won = new int[2], wins = new int[P];
    /** The public record, round by round: the side that won (VOID = level jars) and what the losing side put in (-1 = void). */
    final int[] winner = new int[ROUNDS], lost = new int[ROUNDS];
    /** Whose count the person is shown this round (the seats it has a promise with). */
    final boolean[] sawP = new boolean[P];
    int phase, round, wait, ago, cv, jobSeat;
    boolean dealt;

    int id() {
        return 45;
    }

    int tags() {
        return tags(SENSE, 0, BUNDLE2);
    }

    String name() {
        return "구슬 아끼기";
    }

    int seats() {
        return P;
    }

    static int team(int s) {
        return s / TEAM;
    }

    private static void marble(Graphics g, int cx, int cy, int color) {
        g.setColor(color);
        g.fillArc(cx - 3, cy - 3, 7, 7, 0, 360);
        g.setColor(Ui.PAPER);
        g.fillRect(cx - 1, cy - 2, 1, 1);
    }

    /** A jar with its top left corner at (x, y), 40 by 50: {@code n} marbles in it, or a lid on it when what is inside is not shown (n < 0). */
    private static void jar(Graphics g, int x, int y, int n, int color) {
        g.setColor(Ui.LINE);
        g.fillRoundRect(x + 8, y, 24, 8, 4, 4);
        g.setColor(Ui.RAISED);
        g.fillRoundRect(x, y + 6, 40, 44, 10, 10);
        if (n < 0) {
            g.setColor(Ui.PAPER_DIM);
            g.fillRoundRect(x + 6, y - 2, 28, 6, 4, 4);
            return;
        }
        for (int i = 0; i < n && i < 30; i++) marble(g, x + 8 + i % 5 * 6, y + 44 - i / 5 * 6, color);
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.SUB);
        g.fillRoundRect(cx - 4, cy - 10, 9, 4, 2, 2);
        g.setColor(Ui.RAISED);
        g.fillRoundRect(cx - 8, cy - 7, 17, 17, 6, 6);
        marble(g, cx - 4, cy + 6, Ui.KIND[SENSE - 1]);
        marble(g, cx + 3, cy + 6, Ui.KIND[SENSE - 1]);
        marble(g, cx, cy, Ui.ACCENT);
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) {
            left[s] = START;
            put[s] = plan[s] = wins[s] = 0;
            sawP[s] = false;
        }
        for (int r = 0; r < ROUNDS; r++) {
            winner[r] = VOID;
            lost[r] = -1;
        }
        won[0] = won[1] = round = wait = ago = 0;
        cv = 2;
        lines();
        startRound();
    }

    private void startRound() {
        for (int s = 0; s < P; s++) {
            put[s] = plan[s] = 0;
            sawP[s] = false;
            table.seal(s, false);
        }
        pact.phase(TALKS);
        phase = P_DEAL;
        dealt = false;
        jobSeat = 0;
        busy = true;
    }

    /** The bots' job at the start of a round: their promises among themselves, then each one's mind. */
    boolean think() {
        if (!dealt) {
            dealt = pact.think();
            return false;
        }
        while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
        if (jobSeat < P) {
            plan[jobSeat] = decide(jobSeat);
            table.seal(jobSeat, true);
            jobSeat++;
            return false;
        }
        phase = P_PICK;
        if (bot[0] < 0) {
            cv = Math.min(cv, left[0]);
            clock(PICK_T);
        } else {
            open(plan[0]);
        }
        return true;
    }

    // ---- the bots ----
    /** What side {@code t} has left, as the record shows it: thirty less what it lost with, and less two more than the losing sum for each round it won (four for a void round). */
    int guess(int t) {
        int has = TEAM * START;
        for (int r = 0; r < round; r++) has -= winner[r] == VOID ? 4 : winner[r] == t ? lost[r] + 2 : lost[r];
        return Math.max(0, has);
    }

    /**
     * What bot {@code s} means to put in. It reads its own marbles, the rounds won, the losing sums shown so far and
     * its own promises: nothing of what another seat put in, means to put in, or has left.
     */
    int decide(int s) {
        int r = rnd.nextInt(1000), l = bot[s] < 0 ? level() : bot[s], t = team(s), rest = ROUNDS - round, base;
        if (l == EASY) {
            base = r % (Math.min(left[s], 4) + 1);
        } else {
            int temper = pact.temper[s], fair = (left[s] + rest) / (rest + 1);
            if (l == HARD) fair = (guess(1 - t) / rest + 1 + TEAM - 1) / TEAM;
            base = fair + (temper == Pact.LOYAL && won[t] < won[1 - t] ? 1 : 0) - (temper == Pact.CALC ? 1 : 0) + (temper == Pact.FICKLE ? r % 3 - 1 : 0)
                + (won[1 - t] == NEED - 1 ? 1 : 0);
            base = Math.max(0, Math.min(left[s], base));
        }
        for (int p = pact.np - 1; p >= 0; p--) { // its latest standing promise to put something in binds it, kept or broken
            if (pact.state[p] != Pact.LIVE) continue;
            boolean gives = Pact.kind(pact.offer[p]) == Pact.SPARE ? pact.from[p] == s : pact.to[p] == s;
            if (!gives) continue;
            int n = Math.min(left[s], promised(pact.offer[p]));
            return pact.keeps(p, s) ? Math.max(base, n) : Math.min(base, Math.max(0, n - 1));
        }
        return base;
    }

    /** How many marbles a promise has its giver put in, at the least. */
    static int promised(int offer) {
        return Pact.kind(offer) == Pact.SPARE ? Pact.a(offer) : MANY;
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (phase != P_DEAL && phase != P_PICK || from == to || team(from) != team(to)) return 0;
        int k = 0;
        if (from != 0 || bot[0] >= 0) { // a bot: it offers to put in two, or asks for a lot, by its seat and the round
            if ((from + round) % 2 == 0) {
                if (left[from] >= 2) out[k++] = Pact.offer(Pact.SPARE, 2, 0);
            } else {
                out[k++] = Pact.offer(Pact.SAVE, 0, 0);
            }
            return k;
        }
        if (left[0] >= 2) out[k++] = Pact.offer(Pact.SPARE, 2, 0);
        if (left[0] >= 4) out[k++] = Pact.offer(Pact.SPARE, 4, 0);
        out[k++] = Pact.offer(Pact.SAVE, 0, 0);
        return k;
    }

    /**
     * A round won is worth WIN to a seat and a marble put in costs one; going back on a promise saves one marble and
     * costs two of trust while rounds remain. The one who is given to gains what it is given.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        int n = promised(offer);
        boolean gives = Pact.kind(offer) == Pact.SPARE == asker;
        if (!gives) return n;
        return keep ? WIN - n : WIN - (n - 1) - (round < ROUNDS - 1 ? 2 : 0);
    }

    public void apply(int p) {
        if (phase != P_PICK) return; // during the deal every bot makes up its mind afterwards
        for (int side = 0; side < 2; side++) { // a promise made while the person picks: the bot thinks again
            int s = side == 0 ? pact.from[p] : pact.to[p];
            if (!pact.person(s)) plan[s] = decide(s);
        }
    }

    public String say(int offer, int told) {
        return Pact.kind(offer) == Pact.SPARE ? "이번엔 내가 " + Pact.a(offer) + "개 낼게요" : "이번엔 많이 내 줘요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- a round ----
    int sum(int t, int[] of) {
        int n = 0;
        for (int s = t * TEAM; s < (t + 1) * TEAM; s++) n += of[s];
        return n;
    }

    /** Everyone is in (the person puts in {@code v}): the marbles leave their owners, the jars are weighed, and the seats open one after another. */
    void open(int v) {
        if (phase != P_PICK) return;
        if (pact.ui == Pact.U_IN) pact.key('#', 0); // an offer still up when the person hands in is turned down
        else if (pact.talking()) pact.key('*', 0); // and 말 걸기 is shut
        for (int s = 0; s < P; s++) {
            put[s] = Math.max(0, Math.min(left[s], bot[s] < 0 ? v : plan[s]));
            left[s] -= put[s];
            table.seal(s, true);
        }
        int a = sum(0, put), b = sum(1, put);
        winner[round] = a == b ? VOID : a > b ? 0 : 1;
        lost[round] = a == b ? -1 : Math.min(a, b);
        if (a != b) won[winner[round]]++;
        time = full = 0;
        table.open();
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    private void lines() {
        for (int s = 0; s < P; s++) {
            wins[s] = won[team(s)];
            table.say(s, over || s == 0 ? left[s] + "개" : team(s) == 0 ? "우리" : "상대");
        }
    }

    private void close() {
        lines();
        for (int p = 0; p < pact.np; p++) { // the promises of the round: the two of one see what the other put in
            if (pact.state[p] != Pact.LIVE) continue;
            int f = pact.from[p], t = pact.to[p], giver = Pact.kind(pact.offer[p]) == Pact.SPARE ? f : t;
            if (pact.person(f)) sawP[t] = true;
            if (pact.person(t)) sawP[f] = true;
            boolean did = put[giver] >= Math.min(put[giver] + left[giver], promised(pact.offer[p]));
            pact.settle(p, giver != f || did, giver != t || did);
        }
        for (int s = 1; s < P; s++) if (sawP[s]) table.say(s, put[s] + "개 냄");
        phase = P_SHOW;
        ago = 0;
        wait = SHOW_T + Math.max(0, lost[round]) * COUNT_T;
        sound(winner[round] == 0 ? Sound.GOOD : Sound.BAD);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_PICK && pact.key(code, act)) return;
        if (table.key(code)) return;
        if (phase != P_PICK) return;
        if (act == UP || act == DOWN) {
            cv = Math.max(0, Math.min(left[0], cv + (act == UP ? 1 : -1)));
            sound(Sound.MOVE);
        } else if (act == FIRE) {
            open(cv);
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_PICK) {
            if (timeUp()) open(cv); // out of time: what the cursor shows
        } else if (phase == P_OPEN) {
            if (table.opening()) close();
        } else if (phase == P_SHOW) {
            ago++;
            if (--wait > 0) return;
            table.shut();
            if (won[0] == NEED || won[1] == NEED || round + 1 == ROUNDS) {
                phase = P_END;
                over = true;
                lines();
            } else {
                lines();
                round++;
                startRound();
            }
        }
    }

    String round() {
        return Math.min(round + 1, ROUNDS) + "/" + ROUNDS;
    }

    /** The side that won the game: more rounds, then more marbles left; -1 when both are level. */
    int winSide() {
        if (won[0] != won[1]) return won[0] > won[1] ? 0 : 1;
        int a = sum(0, left), b = sum(1, left);
        return a == b ? -1 : a > b ? 0 : 1;
    }

    int place(int seat) {
        int w = winSide(), p = 1;
        for (int s = 0; s < P; s++) {
            if (w >= 0 && team(s) != team(seat)) p += team(s) == w ? 1 : 0;
            else if (left[s] > left[seat]) p++;
        }
        return p;
    }

    String note(int seat) {
        int w = winSide();
        return (w < 0 ? "비김 " : team(seat) == w ? "이김 " : "짐 ") + left[seat] + "개" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return winSide() == 0 ? left[0] : 0;
    }

    String scoreText(int v) {
        return "이기고 남긴 구슬 " + v + "개";
    }

    // ---- painting ----
    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, picking = me && phase == P_PICK, shown = phase == P_SHOW || phase == P_END;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        int count = shown && lost[round] >= 0 ? Math.min(lost[round], ago / COUNT_T) : 0;
        for (int t = 0; t < 2; t++) {
            int x = 6 + t * 116, pw = 112, tint = t == 0 ? Ui.ACCENT : Ui.KIND[MIND - 1];
            boolean loser = shown && winner[round] == 1 - t, win = shown && winner[round] == t;
            Ui.panel(g, x, y, pw, 84);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, SIDE[t], x + pw / 2, y + 4, TC);
            for (int i = 0; i < NEED; i++) {
                g.setColor(i < won[t] ? tint : Ui.LINE);
                g.fillArc(x + pw / 2 - 17 + i * 13, y + 19, 9, 9, 0, 360);
            }
            jar(g, x + 10, y + 31, loser ? count : -1, tint);
            int tx = x + 80;
            if (loser) {
                g.setColor(Ui.TEXT);
                Arcade.bold(g, count + "개", tx, y + 40, TC);
                g.setColor(BAD);
                g.drawString("졌어요", tx, y + 58, TC);
            } else if (win) {
                g.setColor(GOOD);
                Arcade.bold(g, "이겼어요", tx, y + 48, TC);
            } else {
                g.setColor(Ui.SUB);
                g.drawString(shown ? "같아요" : "?", tx, y + 48, TC);
            }
        }
        y += 88;
        for (int r = 0; r < ROUNDS; r++) {
            int x = 8 + r * 45;
            boolean done = r < round || r == round && shown;
            Ui.pill(g, x, y, 43, 16, !done || winner[r] == VOID ? Ui.RAISED : winner[r] == 0 ? Ui.GOOD_BG : Ui.BAD_BG);
            g.setColor(done ? Ui.TEXT : Ui.SUB);
            g.drawString(!done ? (r + 1) + "판" : winner[r] == VOID ? "무" : (winner[r] == 0 ? "승 " : "패 ") + lost[r], x + 21, y + 2, TC);
        }
        y += 19;
        if (table.rumours() > 0) {
            g.setColor(Ui.SUB);
            g.drawString(table.rumour(table.rumours() - 1), w / 2, y, TC);
        }
        // what is the person's: its marbles, what goes in, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 구슬 " + left[0] + "개", 30, my + 6, TL);
        if (picking) {
            g.setColor(Ui.SUB);
            g.drawString("말 걸기 " + pact.talks + "번", w - 12, my + 6, TR);
        }
        Ui.pill(g, 10, my + 21, w - 20, 16, Ui.RAISED);
        if (picking && !pact.talking()) {
            g.setColor(Ui.ACCENT);
            frame(g, 9, my + 20, w - 18, 18, 1);
        }
        g.setColor(Ui.TEXT);
        String s = picking ? "넣을 구슬 " + cv + "개" : phase == P_DEAL ? "넣을 구슬을 골라요" : "이번에 " + put[0] + "개 넣었어요";
        Arcade.bold(g, s, w / 2, my + 23, TC);
        int color = Ui.SUB;
        if (picking) {
            s = "2 8 개수  5 넣기  * 말 걸기  # 점수";
            color = Ui.ACCENT;
        } else if (phase == P_OPEN) {
            s = "두 병을 견줘요";
        } else if (shown) {
            s = winner[round] == VOID ? "두 병이 같아서 없던 일이에요" : winner[round] == 0 ? "우리 편이 이겼어요" : "상대 편이 이겼어요";
            color = winner[round] == VOID ? Ui.SUB : winner[round] == 0 ? GOOD : BAD;
        } else {
            s = "모두 넣을 구슬을 정하고 있어요";
        }
        g.setColor(color);
        g.drawString(s, w / 2, my + 41, TC);
        if (!table.paintOver(g, this, top, bottom, wins, "승")) pact.paint(g, Table.boardTop(top), bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "셋씩 두 편으로 겨뤄요", "모두 구슬 열 개로 시작해요", "판마다 구슬을 몇 개든", "우리 편 병에 몰래 넣어요", "병에 든 구슬이 많은 편이", "그 판을 이겨요"},
            {"병 열기", "진 편이 넣은 구슬 수만 보여요", "누가 몇 개 넣었는지와", "이긴 편이 넣은 수는 안 보여요", "넣은 구슬은 돌아오지 않아요", "두 병이 같으면", "그 판은 없던 일이에요"},
            {"이기는 법", "세 판을 먼저 이긴 편이 이겨요", "많아도 다섯 판까지 해요", "이긴 편에서 구슬이 가장 많이", "남은 사람이 1등이에요", "진 편에서 구슬이 가장 적게", "남은 사람이 꼴찌예요"},
            {"말 걸기", "판마다 한 번 같은 편에게", "말을 걸 수 있어요", "내가 몇 개 내겠다고 하거나", "많이 내 달라고 해요", "약속한 친구가 넣은 수는", "판이 열릴 때 나만 봐요"},
            {"키와 시간", "2 8 넣을 개수, 5 넣기", "* 말 걸기, # 점수판", "0 은 들은 소문을 모두 보여요", "넣는 시간은 20초예요", "시간이 다 되면", "보이는 수만큼 넣어요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        Ui.panel(g, cx - 100, y, 200, 58);
        jar(g, cx - 88, y + 6, 7, Ui.ACCENT);
        jar(g, cx + 8, y + 6, -1, Ui.KIND[MIND - 1]);
        g.setColor(Ui.TEXT);
        g.drawString("7개", cx - 30, y + 16, TC);
        g.drawString("?", cx + 66, y + 16, TC);
        g.setColor(BAD);
        g.drawString("졌어요", cx - 26, y + 32, TC);
        g.setColor(GOOD);
        g.drawString("이겼어요", cx + 70, y + 32, TC);
        return 62;
    }
}
