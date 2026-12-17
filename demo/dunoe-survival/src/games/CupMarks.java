/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 컵 속 무늬 (G22): the person against one rival, and eight more who each hide one of three marks (a circle,
 * a triangle, a square) under a cup. The two start with four chips. A round is one cup: the one who leads bets
 * on a mark, from nothing up to half the other's chips (rounded down); the other then bets on a mark exactly
 * twice that (everything it has if that is less; nothing if the lead bet nothing); the cup is lifted. A right
 * guess pays three times the bet, the bet included; a wrong one loses it. The lead changes every round. After
 * eight cups the one with more chips wins, and whoever falls to no chips loses at once. Level after eight, one of
 * the hiders hides a new mark for one more round, three times at the most.
 *
 * The game is the first use of promises (Pact.java), and they are its backbone: six times in a round of play the
 * person may ask a hider 「무늬 알려 줘요」, and to two of them say 「잘 부탁해요」 first, which they like. A hider
 * tells the truth, lies or will not say, by its temperament and by whom it trusts more of the two. The rival
 * asks the same hiders; the person sees who asked whom, never what was answered. What the person was told
 * stands under that hider's cup until the cup is lifted and shows whether it was true.
 *
 * The rival knows what it was told, how far it trusts who told it, the chips, and the lead's open bet: never a
 * mark under a cup (bet() and call() are handed nothing else; ../../test/CupMarksCheck holds that). 쉬움 guesses a
 * mark and bets as little as it may. 보통 bets all it may on what it was told when it trusts the teller, else
 * one chip on a guess. 어려움 does the same when it leads, betting nothing without word it trusts; when it
 * follows a big bet it takes the lead's mark (the lead knows something), and guesses after a bet of nothing.
 */

import javax.microedition.lcdui.Graphics;

final class CupMarks extends Game implements Pact.Host {
    static final int CUPS = 8, MARKS = 3, CHIPS = 4, EXTRA = 3, TALKS = 6, GREETS = 2;
    /** Seats of the frame: the person, the rival, then the eight who hide. Only the first two are ranked. */
    static final int SEATS = 2 + CUPS;
    static final String[] MARK = {"동그라미", "세모", "네모"}, SHORT = {"의리", "계산", "눈치", "변덕"};
    static final int P_DEAL = 0, P_LEAD = 1, P_FOLLOW = 2, P_LIFT = 3, P_REST = 4, P_END = 5;
    static final int LEAD_T = 200, FOLLOW_T = 150, LIFT_T = 25, REST_T = 30;
    private static final int J_GREET = 0, J_ASK = 1, J_LEAD = 2, J_FOLLOW = 3;

    final Pact pact = new Pact(this, this, SEATS);
    /** The mark under each cup, whether it has been lifted, and by cup what each of the two was told (-1 = nothing) in which promise. */
    final int[] mark = new int[CUPS];
    final boolean[] lifted = new boolean[CUPS];
    final int[][] heard = new int[2][CUPS], heardIn = new int[2][CUPS];
    /** By player: chips, the mark and the chips bet this round (-1 = not yet), times left to ask, whether the last guess was right. */
    final int[] chips = new int[2], on = new int[2], bet = new int[2], asks = new int[2];
    final boolean[] right = new boolean[2];
    /** The cup of each round: the eight in turn, then the ones picked for a round more. */
    final int[] cupOf = new int[CUPS + EXTRA];
    int phase, round, lead, wait, cm, cb, job, jobAt;
    /** What everyone saw happen, the latest last: who asked whom. */
    final String[] news = new String[3];
    int nnews;

    int id() {
        return 22;
    }

    int tags() {
        return tags(MIND, 0, BUNDLE2);
    }

    String name() {
        return "컵 속 무늬";
    }

    int seats() {
        return 2;
    }

    /** One of the three marks, within {@code r} of (cx, cy), in the colour set. */
    static void mark(Graphics g, int m, int cx, int cy, int r) {
        if (m == 0) g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
        else if (m == 1) g.fillTriangle(cx - r, cy + r, cx + r, cy + r, cx, cy - r);
        else g.fillRect(cx - r + 1, cy - r + 1, 2 * r - 1, 2 * r - 1);
    }

    /** A cup, mouth down, its top at y. */
    static void cup(Graphics g, int cx, int y, int color) {
        g.setColor(color);
        g.fillRoundRect(cx - 8, y, 17, 18, 6, 6);
        g.fillRect(cx - 10, y + 15, 21, 3);
    }

    void icon(Graphics g, int cx, int cy) {
        cup(g, cx - 4, cy - 10, Ui.PAPER_DIM);
        g.setColor(Ui.KIND[MIND - 1]);
        mark(g, 1, cx + 7, cy + 5, 4);
        g.setColor(Ui.ACCENT);
        mark(g, 0, cx - 6, cy + 9, 2);
    }

    void begin() {
        pact.begin();
        pact.gifts = bot[0] < 0 ? GREETS : 0;
        for (int c = 0; c < CUPS; c++) {
            mark[c] = rnd.nextInt(MARKS);
            lifted[c] = false;
            cupOf[c] = c;
            heard[0][c] = heard[1][c] = heardIn[0][c] = heardIn[1][c] = -1;
        }
        for (int d = 0; d < 2; d++) {
            chips[d] = CHIPS;
            asks[d] = TALKS;
            right[d] = false;
        }
        lead = rnd.nextInt(2);
        round = nnews = 0;
        cm = cb = 0;
        job = J_GREET;
        startRound();
    }

    int cup() {
        return cupOf[Math.min(round, CUPS + EXTRA - 1)];
    }

    private void startRound() {
        on[0] = on[1] = bet[0] = bet[1] = -1;
        pact.phase(asks[0]);
        phase = P_DEAL;
        if (job != J_GREET) job = J_ASK;
        jobAt = 0;
        busy = true;
    }

    /** The most the lead may bet: half the other's chips, and no more than it has. */
    static int cap(int own, int other) {
        return Math.min(own, other / 2);
    }

    /** What the one who follows must bet: twice the lead's bet, or all it has. */
    static int twice(int leadBet, int own) {
        return Math.min(2 * leadBet, own);
    }

    // ---- the two who play, when a bot plays them ----
    /** Whether player {@code d} goes by what it was told about cup {@code c}: it was told, and does not distrust the teller. */
    private boolean trusts(int d, int c) {
        return heard[d][c] >= 0 && pact.trust[d][2 + c] >= 0;
    }

    /**
     * Bot {@code d} leads: mark * 16 + chips. It is handed what it was told and the chips, and reads its trust in the
     * teller: nothing of what is under the cup.
     */
    int bet(int d, int lvl, int told, boolean trusted, int most, int r) {
        if (lvl == EASY) return r % MARKS * 16 + (most > 0 ? r / 8 % 2 : 0);
        if (told >= 0 && trusted) return told * 16 + most;
        return r % MARKS * 16 + (lvl == HARD ? 0 : Math.min(1, most));
    }

    /** Bot {@code d} follows a bet of {@code leadBet} on {@code leadMark}: the mark it takes. */
    int call(int d, int lvl, int told, boolean trusted, int leadMark, int leadBet, int r) {
        if (lvl == HARD && leadBet >= 2) return leadMark;
        if (lvl == HARD && leadBet == 0 || lvl == EASY) return r % MARKS;
        return told >= 0 && trusted ? told : r % MARKS;
    }

    boolean think() {
        if (job == J_GREET) { // once: each bot player says 「잘 부탁해요」 to two hiders
            int d = jobAt / GREETS;
            int pick = rnd.nextInt(CUPS);
            if (d < 2 && bot[d] >= 0) pact.ask(d, 2 + pick, Pact.offer(Pact.GIFT, 0, 0));
            if (++jobAt < 2 * GREETS) return false;
            job = J_ASK;
            jobAt = 0;
            return false;
        }
        if (job == J_ASK) { // each bot player may ask this round's hider
            int d = jobAt, lvl = d < 2 && bot[d] >= 0 ? bot[d] : -1, r = rnd.nextInt(100);
            if (lvl >= 0 && asks[d] > 0 && heard[d][cup()] < 0 && r < (lvl == EASY ? 30 : lvl == NORMAL ? 75 : 100)) {
                asks[d]--;
                pact.ask(d, 2 + cup(), Pact.offer(Pact.TELL, 0, 0));
            }
            if (++jobAt < 2) return false;
            phase = P_LEAD;
            if (bot[lead] >= 0) {
                job = J_LEAD;
                return false;
            }
            cm = 0;
            cb = 0;
            clock(LEAD_T);
            return true;
        }
        int d = job == J_LEAD ? lead : 1 - lead, c = cup(), r = rnd.nextInt(960);
        if (job == J_LEAD) {
            int b = bet(d, bot[d], heard[d][c], trusts(d, c), cap(chips[d], chips[1 - d]), r);
            lead(b / 16, b % 16);
        } else {
            follow(call(d, bot[d], heard[d][c], trusts(d, c), on[lead], bet[lead], r));
        }
        return !busy;
    }

    // ---- a round ----
    /** The lead bets {@code n} chips on mark {@code m}. */
    void lead(int m, int n) {
        if (phase != P_LEAD) return;
        on[lead] = m;
        bet[lead] = Math.max(0, Math.min(n, cap(chips[lead], chips[1 - lead])));
        phase = P_FOLLOW;
        time = full = 0;
        sound(Sound.MOVE);
        if (bot[1 - lead] >= 0) {
            job = J_FOLLOW;
            busy = true;
        } else {
            busy = false;
            cm = m;
            clock(FOLLOW_T);
        }
    }

    /** The other bets twice that on mark {@code m}, and the cup is lifted. */
    void follow(int m) {
        if (phase != P_FOLLOW) return;
        int d = 1 - lead;
        on[d] = m;
        bet[d] = twice(bet[lead], chips[d]);
        busy = false;
        time = full = 0;
        phase = P_LIFT;
        wait = LIFT_T;
        sound(Sound.MOVE);
    }

    /** A right guess is paid three times the bet, the bet included; a wrong one loses the bet. */
    static int settle(int chips, int bet, boolean right) {
        return right ? chips + 2 * bet : chips - bet;
    }

    private void lift() {
        int c = cup();
        lifted[c] = true;
        for (int d = 0; d < 2; d++) {
            right[d] = on[d] == mark[c];
            chips[d] = settle(chips[d], bet[d], right[d]);
            if (heardIn[d][c] >= 0) pact.check(heardIn[d][c], mark[c]);
        }
        asks[0] = bot[0] < 0 ? pact.talks : asks[0];
        phase = P_REST;
        wait = REST_T;
        sound(right[0] && bet[0] > 0 ? Sound.GOOD : right[0] || bet[0] == 0 ? Sound.TOGGLE : Sound.BAD);
        if (!right[0] && bet[0] > 0) buzz(100);
    }

    private void next() {
        round++;
        boolean broke = chips[0] == 0 || chips[1] == 0;
        if (broke || round >= CUPS && (chips[0] != chips[1] || round == CUPS + EXTRA)) {
            phase = P_END;
            over = true;
            return;
        }
        if (round >= CUPS) { // level: one of the hiders hides a new mark
            int c = rnd.nextInt(CUPS);
            cupOf[round] = c;
            mark[c] = rnd.nextInt(MARKS);
            lifted[c] = false;
            heard[0][c] = heard[1][c] = heardIn[0][c] = heardIn[1][c] = -1;
        }
        lead = 1 - lead;
        startRound();
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        boolean mine = phase == P_LEAD && lead == 0 || phase == P_FOLLOW && lead == 1;
        if (!mine) return;
        if (pact.key(code, act)) return;
        if (act == LEFT || act == RIGHT) {
            cm = (cm + (act == LEFT ? MARKS - 1 : 1)) % MARKS;
        } else if (phase == P_LEAD && (act == UP || act == DOWN)) {
            int most = cap(chips[0], chips[1]);
            cb = Math.max(0, Math.min(most, cb + (act == UP ? 1 : -1)));
        } else if (act == FIRE) {
            if (phase == P_LEAD) lead(cm, cb);
            else follow(cm);
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_LEAD) {
            if (timeUp()) lead(cm, 0); // out of time: nothing is bet
        } else if (phase == P_FOLLOW) {
            if (timeUp()) follow(on[lead]); // out of time: the lead's mark
        } else if (phase == P_LIFT) {
            if (--wait == 0) lift();
        } else if (phase == P_REST && --wait == 0) {
            next();
        }
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (from != 0 || to < 2 || phase == P_END) return 0;
        int k = 0, c = to - 2;
        if (!lifted[c] && heard[0][c] < 0) out[k++] = Pact.offer(Pact.TELL, 0, 0);
        if (pact.gifts > 0 && !greeted(0, to)) out[k++] = Pact.offer(Pact.GIFT, 0, 0);
        return k;
    }

    private boolean greeted(int d, int seat) {
        for (int p = 0; p < pact.np; p++) if (pact.from[p] == d && pact.to[p] == seat && Pact.kind(pact.offer[p]) == Pact.GIFT) return true;
        return false;
    }

    /** A hider has no stake but whom it likes: telling the truth gains it nothing, and a lie gains it as much as it trusts the other player more than the one who asks. */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (keep || other > 1 || seat < 2) return 0;
        return pact.trust[seat][1 - other] - pact.trust[seat][other];
    }

    public void apply(int p) {
        int d = pact.from[p], c = pact.to[p] - 2;
        if (Pact.kind(pact.offer[p]) != Pact.TELL || d > 1 || c < 0) return;
        heard[d][c] = pact.told[p];
        heardIn[d][c] = p;
    }

    public String say(int offer, int told) {
        if (Pact.kind(offer) == Pact.GIFT) return "잘 부탁해요";
        return told < 0 ? "무늬 알려 줘요" : MARK[told] + "예요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        int m = mark[seat - 2];
        return truth ? m : (m + 1 + r % 2) % MARKS;
    }

    public void rumour(String text) {
        if (nnews == news.length) {
            System.arraycopy(news, 1, news, 0, news.length - 1);
            nnews--;
        }
        news[nnews++] = text;
    }

    // ---- result ----
    /** The round being played, or once the game is over the last one that was. */
    String round() {
        int r = over ? round - 1 : round;
        return r < CUPS ? r + 1 + "/" + CUPS : "한 판 더";
    }

    int place(int seat) {
        return chips[1 - seat] > chips[seat] ? 2 : 1;
    }

    String note(int seat) {
        return "칩 " + chips[seat] + "개";
    }

    int score() {
        return chips[0];
    }

    String scoreText(int v) {
        return "칩 " + v + "개";
    }

    // ---- painting ----
    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, leading = me && phase == P_LEAD && lead == 0, following = me && phase == P_FOLLOW && lead == 1;
        int now = phase == P_END ? -1 : cup(), tint = tint();
        // the eight who hide: face, cup (lifted: its mark), and under it what the person was told, or at the end what the hider is like
        for (int c = 0; c < CUPS; c++) {
            int cx = 15 + c * 30, y = top + 2;
            if (c == now) Ui.pill(g, cx - 14, y, 29, 58, Ui.RAISED);
            face(g, 2 + c, cx, y + 9, 7);
            if (lifted[c]) {
                Ui.pill(g, cx - 9, y + 20, 19, 19, c == now ? Ui.BG : Ui.CARD);
                g.setColor(tint);
                mark(g, mark[c], cx, y + 29, 6);
            } else {
                cup(g, cx, y + 20, c == now ? Ui.ACCENT : Ui.PAPER_DIM);
            }
            if (over) {
                g.setColor(c == now ? Ui.TEXT : Ui.SUB);
                g.drawString(SHORT[pact.temper[2 + c]], cx, y + 41, TC);
            } else if (me && heard[0][c] >= 0) {
                g.setColor(!lifted[c] ? Ui.TEXT : heard[0][c] == mark[c] ? GOOD : BAD);
                mark(g, heard[0][c], cx, y + 50, 4);
            }
        }
        // the two who play
        for (int d = 0; d < 2; d++) {
            int x = 6 + d * 116, y = top + 64, pw = 112, ph = 66;
            Ui.panel(g, x, y, pw, ph);
            face(g, d, x + 14, y + 13, 8);
            g.setColor(Ui.TEXT);
            if (d == 0) Arcade.bold(g, seat(d), x + 28, y + 7, TL);
            else g.drawString(seat(d), x + 28, y + 7, TL);
            g.setColor(d == lead ? Ui.ACCENT : Ui.SUB);
            g.drawString(d == lead ? "먼저" : "나중", x + pw - 8, y + 7, TR);
            boolean picking = d == 0 && (leading || following) && !pact.talking();
            for (int m = 0; m < MARKS; m++) {
                int mx = x + 20 + m * 26, my = y + 34;
                boolean chosen = on[d] == m && !picking, cursor = picking && cm == m;
                Ui.pill(g, mx - 10, my - 10, 21, 21, chosen ? tint : Ui.RAISED);
                if (cursor) {
                    g.setColor(Ui.ACCENT);
                    frame(g, mx - 12, my - 12, 25, 25, 2);
                }
                g.setColor(chosen ? Ui.INK : Ui.SUB);
                mark(g, m, mx, my, 6);
            }
            // beside the marks the chips bet (being chosen: lit), under them the chips held and what the cup did to them
            g.setColor(picking ? Ui.ACCENT : Ui.TEXT);
            g.drawString(picking ? (leading ? cb : twice(bet[lead], chips[0])) + "개" : bet[d] < 0 ? "" : bet[d] + "개", x + pw - 8, y + 28, TR);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "칩 " + chips[d], x + 8, y + 50, TL);
            if ((phase == P_REST || phase == P_END) && bet[d] > 0) {
                g.setColor(right[d] ? GOOD : BAD);
                g.drawString(right[d] ? "맞혔어요" : "틀렸어요", x + pw - 8, y + 50, TR);
            }
        }
        int y = top + 134;
        for (int i = 0; i < nnews; i++, y += lineH + 1) {
            g.setColor(i == nnews - 1 ? Ui.TEXT : Ui.SUB);
            g.drawString(news[i], w / 2, y, TC);
        }
        if (me && phase != P_END) {
            g.setColor(Ui.SUB);
            g.drawString("말 걸기 " + pact.talks + "번" + (pact.gifts > 0 ? "  인사 " + pact.gifts + "번" : ""), w / 2, top + 176, TC);
        }
        String s;
        int color = Ui.SUB;
        if (leading) {
            s = "4 6 무늬  2 8 칩  5 걸기  * 말 걸기";
            color = Ui.ACCENT;
        } else if (following) {
            s = "4 6 무늬  5 걸기  * 말 걸기";
            color = Ui.ACCENT;
        } else if (phase == P_LIFT) {
            s = "컵을 열어요";
        } else if (phase == P_REST || phase == P_END) {
            s = bet[0] <= 0 ? "이번에는 걸지 않았어요" : right[0] ? "맞혔어요. 칩 " + 2 * bet[0] + "개를 얻었어요" : "틀렸어요. 칩 " + bet[0] + "개를 잃었어요";
            color = bet[0] <= 0 ? Ui.SUB : right[0] ? GOOD : BAD;
        } else {
            s = "상대가 고르고 있어요";
        }
        status(g, s, w, bottom, color);
        pact.paint(g, top, bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "친구 여덟이 컵 속에", "무늬를 하나씩 숨겨요", "무늬는 동그라미, 세모, 네모예요", "맞수와 번갈아 무늬를 맞혀요", "칩 네 개로 시작해서", "여덟 판 뒤에 칩이 많으면 이겨요"},
            {"걸기", "먼저 거는 쪽은 무늬 하나에", "상대 칩의 절반까지 걸어요", "나중에 거는 쪽은 꼭 그 두 배를 걸어요", "모자라면 가진 칩을 다 걸어요", "먼저 거는 쪽이 0 개면", "나중 쪽도 0 개예요"},
            {"컵 열기", "맞히면 건 칩의 세 배를 받아요", "틀리면 건 칩을 잃어요", "칩이 0 개가 되면 바로 져요", "여덟 판 뒤에 칩이 같으면", "새 무늬로 한 판 더 해요", "세 번까지 더 해요"},
            {"말 걸기", "한 판에 여섯 번 물어볼 수 있어요", "무늬를 숨긴 친구에게 물으면", "참말을 하거나 거짓말을 하거나", "대답을 안 해요", "두 친구에게는 먼저", "잘 부탁한다고 인사할 수 있어요"},
            {"들은 말", "들은 무늬는 컵 아래에 보여요", "컵이 열리면 참말이었는지 알아요", "맞수도 친구들에게 물어요", "누가 누구에게 물었는지만 보여요", "친구들의 성향은", "판이 끝나면 컵 아래에 보여요"},
            {"키와 시간", "4 6 무늬, 2 8 칩 수, 5 걸기", "* 말 걸기", "먼저 걸 때 20초, 나중에 15초예요", "시간이 다 되면 먼저는 0 개를 걸고", "나중은 상대와 같은 무늬에 걸어요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        for (int m = 0; m < MARKS; m++) {
            int x = cx - 52 + m * 52;
            cup(g, x - 12, y + 2, Ui.PAPER_DIM);
            g.setColor(tint());
            mark(g, m, x + 10, y + 12, 6);
        }
        return 26;
    }
}
