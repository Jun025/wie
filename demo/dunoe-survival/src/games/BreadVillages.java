/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 두 마을 빵 나누기 (G21), the person and eight bots. Two villages: the plenty one bakes five loaves a round,
 * the lean one three. Each of five rounds everyone picks a village in secret; then only how many went to each is
 * shown, and a village's loaves are shared out evenly among those who came: each gets the whole part and the
 * rest is lost (five among five is one each, five among six is none). Most loaves after five rounds wins; level,
 * whoever got more in the last round.
 *
 * It is the first game on the shared table of many (Table.java: the seat strip, the score board, the rumours)
 * and it uses promises (Pact.java), two times of speaking a round: 「같이 가요」 to one village, 「갈라서 가요」
 * (one each), and 「어디 가는지 알려 줘요」. Only the head counts are public, so a promise could not be told
 * kept from broken; here the two of a promise are shown where the other went when the round opens (and whoever
 * was asked where it goes is shown to have gone there or not). That is the one thing a seat learns beyond the
 * counts, and only about a seat it dealt with.
 *
 * The bots settle their own promises and then each makes up its mind before the person does, from what is
 * public (the head counts of the rounds so far) and its own promises only: decide() reads nothing another seat
 * hides. A promise it means to keep binds it; one it means to break sends it to the other village. Otherwise
 * 쉬움 tosses a coin. 보통 goes, seven times in ten, where a head got more last round. 어려움 reckons the bread
 * it can expect in each village (the seats it has a promise with counted where they said, the rest as likely to
 * go to the plenty village as last round's count says) and picks a village as often as its share of that: always
 * taking the better one sends every such bot to the same village, where they all get nothing
 * (../../test/BreadVillagesCheck has the numbers).
 *
 * A bot that said 「조금 있다 답할게요」 to 「어디 가는지 알려 줘요」 answers as the next round begins, which is
 * before the deal: it makes up its mind in that answer (tell()), and the deal leaves that mind alone unless a
 * promise made in it binds the bot.
 */

import javax.microedition.lcdui.Graphics;

final class BreadVillages extends Game implements Pact.Host {
    static final int P = 9, ROUNDS = 5, PLENTY = 0, LEAN = 1;
    static final int[] BREAD = {5, 3};
    static final String[] VILLAGE = {"넉넉한 마을", "모자란 마을"}, SHORT = {"넉넉", "모자"};
    static final int P_DEAL = 0, P_PICK = 1, P_OPEN = 2, P_SHOW = 3, P_END = 4;
    static final int PICK_T = 200, SHOW_T = 35, TALKS = 2;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** Per seat: the village picked this round (-1 = not yet) and last round, the loaves so far, what the last round gave. */
    final int[] choice = new int[P], before = new int[P], total = new int[P], gave = new int[P];
    /** The bots' minds, made up before the person's: decide(). */
    final int[] plan = new int[P];
    /** How many went to each village, round by round; what the person picked and got. */
    final int[][] heads = new int[ROUNDS][2];
    final int[] mine = new int[ROUNDS], got = new int[ROUNDS];
    /** Whose pick the person is shown this round (the seats it has a promise with), and the last thing it was told. */
    final boolean[] shown = new boolean[P];
    int toldBy, toldWhat;
    int phase, round, wait, cv, jobSeat;
    boolean dealt;

    int id() {
        return 21;
    }

    int tags() {
        return tags(SENSE, 0, BUNDLE2);
    }

    String name() {
        return "두 마을 빵 나누기";
    }

    int seats() {
        return P;
    }

    static void loaf(Graphics g, int cx, int cy) {
        g.setColor(Ui.WOOD);
        g.fillArc(cx - 5, cy - 3, 11, 7, 0, 360);
        g.setColor(Ui.PAPER);
        g.fillRect(cx - 1, cy - 2, 2, 2);
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[SENSE - 1]);
        g.fillTriangle(cx - 10, cy - 2, cx - 1, cy - 2, cx - 6, cy - 9);
        g.fillRect(cx - 9, cy - 2, 8, 6);
        g.setColor(Ui.SUB);
        g.fillTriangle(cx + 1, cy - 2, cx + 10, cy - 2, cx + 5, cy - 9);
        g.fillRect(cx + 2, cy - 2, 8, 6);
        loaf(g, cx - 5, cy + 8);
        loaf(g, cx + 6, cy + 8);
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) {
            total[s] = gave[s] = 0;
            before[s] = choice[s] = plan[s] = -1;
            table.say(s, "0개");
        }
        for (int r = 0; r < ROUNDS; r++) heads[r][0] = heads[r][1] = mine[r] = got[r] = 0;
        round = 0;
        cv = LEAN;
        startRound();
    }

    private void startRound() {
        for (int s = 0; s < P; s++) {
            choice[s] = plan[s] = -1;
            shown[s] = false;
            table.seal(s, false);
        }
        toldBy = toldWhat = -1;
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
            if (round > 0) cv = before[0];
            clock(PICK_T);
        } else {
            open(plan[0]);
        }
        return true;
    }

    // ---- the bots ----
    /** The village a promise has seat {@code s} go to. */
    private int bound(int p, int s) {
        return s == pact.from[p] ? Pact.a(pact.offer[p]) : Pact.b(pact.offer[p]);
    }

    private static boolean binds(int offer) {
        return Pact.kind(offer) == Pact.TOGETHER || Pact.kind(offer) == Pact.APART;
    }

    /** How many seats {@code s} has a standing promise with are, by that promise, at village {@code v} (not counting {@code but}). */
    private int sure(int s, int v, int but) {
        int k = 0;
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || !binds(pact.offer[p]) || pact.from[p] != s && pact.to[p] != s) continue;
            int other = pact.from[p] == s ? pact.to[p] : pact.from[p];
            if (other != but && bound(p, other) == v) k++;
        }
        return k;
    }

    /** The bread to expect at village v, times (a + b)^m, when {@code known} others are sure to be there and each of m more goes to the plenty village a times in a + b. */
    static long expect(int v, int known, int m, int a, int b) {
        long sum = 0, c = 1;
        for (int x = 0; x <= m; x++) {
            long ways = c;
            for (int i = 0; i < x; i++) ways *= a;
            for (int i = x; i < m; i++) ways *= b;
            sum += ways * (BREAD[v] / (1 + known + (v == PLENTY ? x : m - x)));
            c = c * (m - x) / (x + 1);
        }
        return sum;
    }

    /**
     * Where bot {@code s} means to go. It reads the head counts of the rounds so far and its own promises: nothing of
     * what another seat has picked or means to pick.
     */
    int decide(int s) {
        int r = rnd.nextInt(1000), lvl = bot[s] < 0 ? level() : bot[s];
        for (int p = pact.np - 1; p >= 0; p--) { // its latest standing promise binds it, kept or broken
            if (pact.state[p] != Pact.LIVE || !binds(pact.offer[p]) || pact.from[p] != s && pact.to[p] != s) continue;
            return pact.keeps(p, s) ? bound(p, s) : 1 - bound(p, s);
        }
        if (plan[s] >= 0) return plan[s]; // no promise binds it and its mind was made up when it answered (tell()): it keeps that mind
        if (lvl == EASY) return r % 2;
        int a = round == 0 ? 1 : heads[round - 1][PLENTY], b = round == 0 ? 1 : heads[round - 1][LEAN];
        if (lvl == NORMAL) {
            if (round == 0) return r < 625 ? PLENTY : LEAN;
            int better = b == 0 ? LEAN : a == 0 ? PLENTY : BREAD[PLENTY] * b >= BREAD[LEAN] * a ? PLENTY : LEAN; // where a head got more
            return r < 700 ? better : 1 - better;
        }
        int k0 = sure(s, PLENTY, -1), k1 = sure(s, LEAN, -1), m = P - 1 - k0 - k1;
        long e0 = expect(PLENTY, k0, m, a + 1, b + 1), e1 = expect(LEAN, k1, m, a + 1, b + 1);
        return e0 + e1 == 0 ? r % 2 : r * (e0 + e1) < 1000 * e0 ? PLENTY : LEAN;
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (phase != P_DEAL && phase != P_PICK || from == to) return 0;
        int k = 0;
        if (from != 0 || bot[0] >= 0) { // a bot: one way to go together and one to part, by its seat and the round
            int v = (from + round) % 2;
            out[k++] = Pact.offer(Pact.TOGETHER, v, v);
            out[k++] = Pact.offer(Pact.APART, v, 1 - v);
            return k;
        }
        out[k++] = Pact.offer(Pact.TOGETHER, PLENTY, PLENTY);
        out[k++] = Pact.offer(Pact.TOGETHER, LEAN, LEAN);
        out[k++] = Pact.offer(Pact.APART, PLENTY, LEAN);
        out[k++] = Pact.offer(Pact.APART, LEAN, PLENTY);
        out[k++] = Pact.offer(Pact.TELL, 0, 0);
        return k;
    }

    /** By the seats a seat is sure of only: the loaves it would get if nobody else came, less the one loaf an even share is, and breaking costs a loaf of trust while rounds remain. */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        boolean more = round < ROUNDS - 1;
        if (Pact.kind(offer) == Pact.TELL) return keep ? (more ? 1 : 0) : 1;
        int to = asker ? Pact.a(offer) : Pact.b(offer), theirs = asker ? Pact.b(offer) : Pact.a(offer), v = keep ? to : 1 - to;
        int there = 1 + sure(seat, v, other) + (theirs == v ? 1 : 0);
        return BREAD[v] / there - 1 - (keep || !more ? 0 : 1);
    }

    public void apply(int p) {
        int k = Pact.kind(pact.offer[p]);
        if (k == Pact.TELL) {
            if (pact.person(pact.from[p])) {
                toldBy = pact.to[p];
                toldWhat = pact.told[p];
            }
            return;
        }
        if (phase != P_PICK) return; // during the deal every bot makes up its mind afterwards
        for (int side = 0; side < 2; side++) { // a promise made while the person picks: the bot thinks again
            int s = side == 0 ? pact.from[p] : pact.to[p];
            if (!pact.person(s)) plan[s] = decide(s);
        }
    }

    public String say(int offer, int told) {
        int k = Pact.kind(offer);
        if (k == Pact.TELL) return told < 0 ? "어디 가는지 알려 줘요" : VILLAGE[told] + "에 가요";
        if (k == Pact.TOGETHER) return VILLAGE[Pact.a(offer)] + "로 같이 가요";
        return "갈라서 가요 (나는 " + VILLAGE[Pact.a(offer)] + ")";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        if (plan[seat] < 0) plan[seat] = decide(seat); // asked last round, 「조금 있다 답할게요」, and answering as this one begins, before the deal: it makes up its mind here
        return truth ? plan[seat] : 1 - plan[seat];
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- a round ----
    /** Everyone is in (the person picks {@code v}): the picks are counted out. */
    void open(int v) {
        if (phase != P_PICK) return;
        int[] h = heads[round];
        h[0] = h[1] = 0;
        for (int s = 0; s < P; s++) {
            choice[s] = bot[s] < 0 ? v : plan[s];
            h[choice[s]]++;
            table.seal(s, true);
        }
        time = full = 0;
        table.open();
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    /** What a village gives each of {@code heads} who came: the whole part of an even share. */
    static int share(int v, int heads) {
        return heads == 0 ? 0 : BREAD[v] / heads;
    }

    private void close() {
        int[] h = heads[round];
        for (int s = 0; s < P; s++) {
            gave[s] = share(choice[s], h[choice[s]]);
            total[s] += gave[s];
            before[s] = choice[s];
        }
        mine[round] = choice[0];
        got[round] = gave[0];
        for (int p = 0; p < pact.np; p++) { // the promises of the round: the two of one see where the other went
            if (pact.state[p] != Pact.LIVE) continue;
            int f = pact.from[p], t = pact.to[p];
            if (pact.person(f)) shown[t] = true;
            if (pact.person(t)) shown[f] = true;
            if (binds(pact.offer[p])) pact.settle(p, choice[f] == bound(p, f), choice[t] == bound(p, t));
            else pact.check(p, choice[t]);
        }
        for (int s = 0; s < P; s++) table.say(s, shown[s] ? SHORT[choice[s]] : total[s] + "개");
        phase = P_SHOW;
        wait = SHOW_T;
        sound(gave[0] > 0 ? Sound.GOOD : Sound.BAD);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_PICK && pact.key(code, act)) return;
        if (table.key(code)) return;
        if (phase != P_PICK) return;
        if (act == LEFT || act == RIGHT) {
            cv = 1 - cv;
            sound(Sound.MOVE);
        } else if (act == FIRE) {
            open(cv);
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_PICK) {
            if (timeUp()) open(round == 0 ? LEAN : before[0]); // out of time: the same village as last round, the lean one in the first
        } else if (phase == P_OPEN) {
            if (table.opening()) close();
        } else if (phase == P_SHOW && --wait == 0) {
            table.shut();
            for (int s = 0; s < P; s++) table.say(s, total[s] + "개");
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

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (total[s] > total[seat] || total[s] == total[seat] && gave[s] > gave[seat]) p++;
        return p;
    }

    String note(int seat) {
        return "빵 " + total[seat] + "개" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return total[0];
    }

    String scoreText(int v) {
        return "빵 " + v + "개";
    }

    // ---- painting ----
    /**
     * How many heads village v shows: while a round is being opened the two counts go up in turn, one head a seat
     * opened, so the counting says how many and never who (it is the same whoever went where).
     */
    private int counted(int v) {
        int[] h = heads[Math.min(round, ROUNDS - 1)];
        if (phase != P_OPEN) return h[v];
        int a = 0, b = 0;
        for (int i = 0; i < table.opened(); i++) {
            if (a < h[PLENTY] && (a <= b || b == h[LEAN])) a++;
            else b++;
        }
        return v == PLENTY ? a : b;
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, picking = me && phase == P_PICK;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        for (int v = 0; v < 2; v++) {
            int x = 6 + v * 116, pw = 112, ph = 70;
            Ui.panel(g, x, y, pw, ph);
            if (picking && v == cv && !pact.talking()) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 1, y - 1, pw + 2, ph + 2, 2);
            }
            g.setColor(Ui.TEXT);
            Arcade.bold(g, VILLAGE[v], x + pw / 2, y + 5, TC);
            for (int i = 0; i < BREAD[v]; i++) loaf(g, x + pw / 2 + (2 * i - BREAD[v] + 1) * 8, y + 27);
            if (phase == P_OPEN || phase == P_SHOW || phase == P_END) {
                int heads = counted(v);
                g.setColor(Ui.TEXT);
                Arcade.bold(g, heads + "명", x + pw / 2, y + 38, TC);
                if (phase != P_OPEN) {
                    int each = share(v, heads);
                    g.setColor(heads == 0 ? Ui.SUB : each > 0 ? GOOD : BAD);
                    g.drawString(heads == 0 ? "아무도 안 왔어요" : "한 사람 " + each + "개", x + pw / 2, y + 53, TC);
                }
            } else {
                g.setColor(Ui.SUB);
                g.drawString("빵 " + BREAD[v] + "개를 나눠요", x + pw / 2, y + 42, TC);
            }
        }
        y += 74;
        if (toldBy >= 0 && phase == P_PICK) {
            g.setColor(Ui.ACCENT);
            g.drawString(seat(toldBy) + ": " + VILLAGE[toldWhat] + "에 가요", w / 2, y, TC);
            y += lineH + 1;
        }
        table.paintRumours(g, y, lineH);
        // what is the person's: the loaves, the rounds so far, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 빵 " + total[0] + "개", 30, my + 6, TL);
        if (picking) {
            g.setColor(Ui.SUB);
            g.drawString("말 걸기 " + pact.talks + "번", w - 12, my + 6, TR);
        }
        for (int r = 0; r < ROUNDS; r++) {
            int x = 10 + r * 45, done = r < round || r == round && phase >= P_SHOW ? 1 : 0;
            Ui.pill(g, x, my + 21, 41, 16, done == 0 ? Ui.RAISED : got[r] > 0 ? Ui.GOOD_BG : Ui.BAD_BG);
            g.setColor(done == 0 ? Ui.SUB : Ui.TEXT);
            g.drawString(done == 0 ? (r + 1) + "판" : SHORT[mine[r]] + " " + got[r], x + 20, my + 23, TC);
        }
        String s;
        int color = Ui.SUB;
        if (picking) {
            s = "4 6 마을  5 정하기  * 말 걸기  # 점수";
            color = Ui.ACCENT;
        } else if (phase == P_OPEN) {
            s = "간 사람 수를 세어요";
        } else if (phase == P_SHOW || phase == P_END) {
            s = gave[0] > 0 ? "빵 " + gave[0] + "개를 받았어요" : "이번에는 빵이 모자랐어요";
            color = gave[0] > 0 ? GOOD : BAD;
        } else {
            s = "모두 갈 곳을 정하고 있어요";
        }
        g.setColor(color);
        g.drawString(s, w / 2, my + 41, TC);
        if (!table.paintOver(g, this, top, bottom, total, "개")) pact.paint(g, Table.boardTop(top), bottom); // the talk stays under the seats it is with
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "마을이 둘 있어요", "넉넉한 마을은 빵이 다섯 개", "모자란 마을은 빵이 세 개예요", "판마다 갈 마을을 몰래 골라요", "다섯 판 동안 빵을", "가장 많이 받으면 이겨요"},
            {"빵 나누기", "모두 고르면 마을마다", "몇 명이 갔는지만 보여요", "빵은 온 사람끼리 똑같이 나눠요", "나누고 남는 빵은 사라져요", "다섯 개를 여섯이 나누면", "아무도 못 받아요"},
            {"말 걸기", "판마다 두 번 말을 걸 수 있어요", "같이 가자고 하거나", "갈라서 가자고 하거나", "어디 가는지 물어봐요", "약속한 친구가 어디 갔는지는", "판이 열릴 때 나만 볼 수 있어요"},
            {"약속과 믿음", "친구마다 성향이 달라요", "약속을 꼭 지키는 친구도 있고", "이득을 따지는 친구도 있어요", "약속을 깨면 믿음이 떨어지고", "소문이 날 수도 있어요", "성향은 판이 끝나면 보여요"},
            {"키와 시간", "4 6 마을 고르기, 5 정하기", "* 말 걸기, # 점수판", "0 은 들은 소문을 모두 보여요", "고르는 시간은 20초예요", "시간이 다 되면 지난 판과", "같은 마을로 가요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        for (int v = 0; v < 2; v++) {
            int x = cx - 104 + v * 108;
            Ui.panel(g, x, y, 100, 36);
            for (int i = 0; i < BREAD[v]; i++) loaf(g, x + 50 + (2 * i - BREAD[v] + 1) * 8, y + 11);
            g.setColor(Ui.TEXT);
            g.drawString(v == 0 ? "5명이면 1개씩" : "4명이면 0개", x + 50, y + 20, TC);
        }
        return 40;
    }
}
