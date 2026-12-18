/*
 * The promises the alliance games share (../src/Pact.java), checked on the frame itself with a host that says
 * what it is told to: the four temperaments' way of keeping a promise, trust and its two ends, the rule for
 * taking an offer, that the same seed and the same keys make the same promises, and that what the bots settle
 * among themselves is a job (think()) and never a tick's work. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class PactCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A game that is nothing but its promises, and gains what the check says. */
    static final class Fake extends Game implements Pact.Host {
        final int seats;
        final Pact pact;
        int keepGain, breakGain, truth = 1, applied, ticks, madeInTick;
        String rumours = "";

        Fake(int seats) {
            this.seats = seats;
            pact = new Pact(this, this, seats);
        }

        int id() {
            return 99;
        }

        int tags() {
            return tags(PACT, 0, BUNDLE2);
        }

        String name() {
            return "약속";
        }

        int seats() {
            return seats;
        }

        void icon(Graphics g, int cx, int cy) {}

        void begin() {
            pact.begin();
        }

        void key(int code, int act) {
            pact.key(code, act);
        }

        void tick() {
            int before = pact.np;
            pact.tick();
            ticks++;
            madeInTick += pact.np - before;
        }

        boolean think() {
            return pact.think();
        }

        void paint(Graphics g, int top, int w, int bottom) {
            pact.paint(g, top, bottom);
        }

        int place(int seat) {
            return 1;
        }

        String note(int seat) {
            return "";
        }

        int score() {
            return 0;
        }

        String scoreText(int v) {
            return "";
        }

        String[][] help() {
            return new String[0][];
        }

        public int offers(int from, int to, int[] out) {
            out[0] = Pact.offer(Pact.TOGETHER, 1, 1);
            out[1] = Pact.offer(Pact.TELL, 0, 0);
            out[2] = Pact.offer(Pact.GIFT, 0, 0);
            return from == to ? 0 : 3;
        }

        public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
            return keep ? keepGain : breakGain;
        }

        public void apply(int p) {
            applied++;
        }

        public String say(int offer, int told) {
            return told < 0 ? "같이 해요" : "답 " + told;
        }

        public int tell(int seat, int offer, boolean honest, int r) {
            return honest ? truth : truth + 1;
        }

        public void rumour(String text) {
            rumours += text + "|";
        }
    }

    static final int TOGETHER = Pact.offer(Pact.TOGETHER, 1, 1), TELL = Pact.offer(Pact.TELL, 0, 0), GIFT = Pact.offer(Pact.GIFT, 0, 0);

    /** A table of bots only (level {@code lvl}), every seat of temperament {@code temper}. */
    static Fake table(long seed, int seats, int lvl, int temper) {
        Fake g = new Fake(seats);
        int[] b = new int[seats];
        for (int i = 0; i < seats; i++) b[i] = lvl;
        g.start(seed, b);
        for (int i = 0; i < seats; i++) g.pact.temper[i] = temper;
        return g;
    }

    /** A promise standing between f and t, whatever the asked seat would have answered. */
    static int standing(Fake g, int f, int t) {
        int keep = g.keepGain;
        g.keepGain = 9;
        g.pact.ask(f, t, TOGETHER);
        g.keepGain = keep;
        return g.pact.last;
    }

    public static void main(String[] args) throws Exception {
        // ---- (1) the four temperaments ----
        Fake g = table(1, 6, Game.NORMAL, Pact.LOYAL);
        Pact p = g.pact;
        int a = standing(g, 1, 2);
        g.keepGain = 0;
        g.breakGain = 9;
        ok(p.state[a] == Pact.LIVE && p.keeps(a, 2) && p.keeps(a, 1), "(1) 의리형: 깨는 쪽 이득이 9 여도 한 약속은 지킨다");
        p.settle(a, false, true); // seat 1 broke its word to seat 2
        g.keepGain = 9;
        int again = p.ask(1, 2, TOGETHER), other = p.ask(3, 2, TOGETHER);
        ok(p.grudge[2][1] && again == Pact.NO && other == Pact.YES && p.state[a] == Pact.BROKEN,
            "(1) 의리형: 배신당하면 그 자리의 제안은 이득이 9 여도 판 끝까지 거절하고, 다른 자리의 제안은 받는다");

        g = table(2, 6, Game.NORMAL, Pact.CALC);
        p = g.pact;
        a = standing(g, 1, 2);
        String calc = "";
        int[][] gains = {{3, 3}, {3, 4}, {4, 3}, {-2, -2}, {0, 1}};
        for (int i = 0; i < gains.length; i++) {
            g.keepGain = gains[i][0];
            g.breakGain = gains[i][1];
            calc += p.keeps(a, 2) ? "지" : "깸";
        }
        ok(calc.equals("지깸지지깸"), "(1) 계산형: 지키는 쪽 이득이 깨는 쪽 이득보다 크거나 같을 때만 지킨다 (3 대 3 지킴, 3 대 4 깸, 4 대 3 지킴, 같으면 지킴): " + calc);

        g = table(3, 8, Game.NORMAL, Pact.WIND);
        p = g.pact;
        int withA = standing(g, 1, 2), withB = standing(g, 1, 3); // seat 1 has promised both 2 and 3
        standing(g, 2, 4); // seat 2's crowd grows: 2 has two standing, 3 has one
        boolean first = p.crowd(2) == 3 && p.crowd(3) == 2 && p.keeps(withA, 1) && !p.keeps(withB, 1);
        standing(g, 3, 5);
        standing(g, 3, 6); // now 3 has the bigger crowd
        boolean flipped = p.crowd(3) == 4 && !p.keeps(withA, 1) && p.keeps(withB, 1);
        Fake t = table(3, 8, Game.NORMAL, Pact.WIND); // and two partners with crowds as big as each other

        int e1 = standing(t, 1, 2), e2 = standing(t, 1, 3);
        boolean level = t.pact.crowd(2) == t.pact.crowd(3) && t.pact.keeps(e1, 1) && t.pact.keeps(e2, 1);
        ok(first && flipped && level, "(1) 눈치형: 맺은 약속 가운데 편이 가장 큰 상대의 것만 지키고(2번 편 3 대 3번 편 2), 편이 뒤집히면 옮긴다(3번 편 4). 편이 같으면 둘 다 지킨다");

        g = table(4, 6, Game.NORMAL, Pact.FICKLE);
        p = g.pact;
        a = standing(g, 1, 2);
        p.roll[a] = Pact.FICKLE_BREAKS - 1;
        boolean breaks = !p.keeps(a, 2);
        p.roll[a] = Pact.FICKLE_BREAKS;
        boolean holds = p.keeps(a, 2) && p.keeps(a, 2);
        int kept = 0;
        for (int r = 0; r < 100; r++) {
            p.roll[a] = r;
            if (p.keeps(a, 2)) kept++;
        }
        ok(breaks && holds && kept == 100 - Pact.FICKLE_BREAKS, "(1) 변덕형: 약속할 때 시드에서 뽑은 수로 정한다 (39 는 깸, 40 은 지킴, 백 가운데 " + kept + "번 지킴). 물을 때마다 다시 뽑지 않는다");

        // ---- (2) trust and its two ends ----
        g = table(5, 6, Game.NORMAL, Pact.CALC);
        p = g.pact;
        String up = "", down = "";
        for (int i = 0; i < 5; i++) {
            p.settle(standing(g, 1, 2), true, true);
            up += " " + p.trust[2][1];
        }
        for (int i = 0; i < 4; i++) {
            p.settle(standing(g, 1, 2), false, true);
            down += " " + p.trust[2][1];
        }
        ok(up.equals(" 1 2 3 3 3") && down.equals(" 1 -1 -3 -3") && p.trust[1][2] == 3, "(2) 믿음: 지킨 약속마다 +1 이고 +3 에서 멈춘다:" + up + " / 깬 약속마다 -2 이고 -3 에서 멈춘다:" + down
            + " (약속을 지킨 쪽을 보는 믿음은 그대로 +3)");
        p.trust[3][1] = 0;
        g.keepGain = 0;
        p.ask(1, 3, GIFT);
        boolean gift = p.trust[3][1] == 1 && p.state[p.last] == Pact.KEPT;
        g.truth = 2;
        g.breakGain = 5; // 계산형: it lies
        p.ask(4, 5, TELL);
        int lie = p.last;
        boolean lied = p.told[lie] == 3 && p.trust[4][5] == 0;
        p.check(lie, 2);
        lied &= p.trust[4][5] == -2 && p.state[lie] == Pact.BROKEN;
        g.breakGain = -5; // now it tells the truth
        p.ask(4, 5, TELL);
        // the asked seat's answer is taken by gain + trust: trust[5][4] is still 0
        int honest = p.last;
        p.check(honest, 2);
        ok(gift && lied && p.told[honest] == 2 && p.trust[4][5] == -1, "(2) 믿음: 선물 +1, 거짓 정보가 들키면 -2, 참말이었으면 +1");

        // ---- (3) taking an offer ----
        g = table(6, 6, Game.NORMAL, Pact.CALC);
        p = g.pact;
        p.trust[2][1] = 1;
        String took = "";
        for (int gain = -2; gain >= -4; gain--) {
            g.keepGain = gain;
            int answer = p.ask(1, 2, TOGETHER);
            took += answer == Pact.YES ? " 좋아요" : answer == Pact.LATER ? " 조금 있다" : " 싫어요";
        }
        int waiting = p.last - 1;
        boolean later = p.state[waiting] == Pact.WAITING;
        p.phase(0);
        ok(took.equals(" 좋아요 조금 있다 싫어요") && later && p.state[waiting] == Pact.OFF,
            "(3) 수락은 이득 + 2 x 믿음 + 성향 보정이 0 이상일 때다 (믿음 1, 계산형: 이득 -2 좋아요, -3 조금 있다, -4 싫어요):" + took + ". 미룬 답은 다음 단계에 정해진다");
        g.keepGain = -1;
        p.temper[2] = Pact.LOYAL;
        p.trust[2][1] = 0;
        int loyal = p.ask(1, 2, TOGETHER);
        p.temper[2] = Pact.WIND;
        int alone = p.ask(3, 2, TOGETHER); // seat 3 stands alone: a crowd of one
        g.keepGain = 0;
        standing(g, 3, 4);
        standing(g, 3, 5);
        int crowd = p.ask(3, 2, TOGETHER);
        ok(loyal == Pact.YES && alone != Pact.YES && crowd == Pact.YES, "(3) 성향 보정: 의리형은 +1, 눈치형은 말을 건 자리의 편이 클수록 잘 받는다 (혼자인 자리의 제안은 미루고, 편이 셋인 자리의 제안은 받는다)");

        // ---- (4) the same seed and the same keys ----
        int[] script = {'*', '6', '5', '8', '5', '4', '*', '*', '5', '5', '#', '*', '5', '2', '5', '5', '6', '5'};
        String one = played(77, script, 0), two = played(77, script, 0), keyed = played(77, script, 1), seeded = played(78, script, 0);
        ok(one.equals(two) && !one.equals(keyed) && !one.equals(seeded), "(4) 같은 시드와 같은 키면 약속과 그 결과가 같다 (약속 " + one.substring(0, one.indexOf(' '))
            + "건, 키 하나를 바꾸면 달라지고 시드를 바꾸면 달라진다)");

        // ---- (5) the bots' dealings are a job ----
        BreadVillages v = new BreadVillages();
        int[] bots = new int[BreadVillages.P];
        for (int i = 0; i < bots.length; i++) bots[i] = Game.NORMAL;
        v.start(9, bots);
        int slices = 0, made = 0, madeInTick = 0, ticks = 0;
        while (!v.over) {
            int before = v.pact.np;
            if (v.busy) {
                int n = 0;
                while (!PlayCheck.think(v)) n++;
                v.busy = false;
                slices += n + 1;
                made += v.pact.np - before;
            } else {
                PlayCheck.tick(v);
                ticks++;
                madeInTick += v.pact.np - before;
            }
        }
        ok(made > 0 && madeInTick == 0 && slices >= BreadVillages.ROUNDS * BreadVillages.P, "(5) 봇끼리의 약속은 think() 에서만 맺어진다: 한 판(" + ticks + "틱)에 약속 " + made
            + "건이 모두 일 " + slices + "조각 안에서 나왔고 tick() 안에서는 " + madeInTick + "건이다 (한 조각에 한 자리)");
        Hub h = new Hub(null);
        h.pick = 20;
        h.level = Game.NORMAL;
        h.start(9);
        int turns = 0, tickedWhileBusy = 0;
        for (; turns < 4000 && h.state == Hub.PLAY; turns++) {
            boolean busy = h.game.busy;
            int before = h.ticks;
            h.turn();
            if (busy && h.ticks != before) tickedWhileBusy++;
        }
        ok(h.games[20].id() == 21 && tickedWhileBusy == 0 && h.ticks > 0, "(5) 허브에서: 일이 열려 있는 루프 바퀴에는 틱이 오지 않고(" + tickedWhileBusy + "번), 일이 끝나면 틱이 그대로 간다 (" + h.ticks + "틱)");
        // ---- (6) the 말 걸기 window ----
        String seatOnly = window(-1), lines = "";
        boolean clear = seatOnly.length() == 0;
        for (int row = 0; row < 5; row++) {
            String w = window(row);
            clear &= w.length() == 0;
            if (w.length() > 0 && lines.length() == 0) lines = w;
        }
        ok(clear, "(6) 말 걸기 창: 누구에게 걸지 고를 때와 제안 다섯 줄의 어느 줄을 고를 때나, 고른 줄의 바탕과 창의 글이 맨 아래 키 안내 줄과 겹치지 않고 창이 판 아래로 넘치지 않는다 (두 마을 빵 나누기의 창, 허브가 그리는 자리): "
            + (clear ? "겹침 0" : seatOnly + lines));
        frame();
        if (bad > 0) System.exit(1);
    }

    /** A table with the person at seat 0 and loyal bots, a stretch of talk open with two times to speak. */
    static Fake withPerson(long seed) {
        Fake g = new Fake(6);
        g.start(seed, new int[] {-1, Game.NORMAL, Game.NORMAL, Game.NORMAL, Game.NORMAL, Game.NORMAL});
        for (int i = 0; i < 6; i++) g.pact.temper[i] = Pact.LOYAL;
        g.pact.phase(2);
        return g;
    }

    /** (7) What a game does to a promise and to the talk besides asking and settling: the frame's own methods, and what each holds to. */
    static void frame() {
        // lapse(): turned down as it stands, nobody kept it, nobody broke it
        Fake g = table(2, 6, Game.NORMAL, Pact.LOYAL);
        Pact p = g.pact;
        int a = standing(g, 1, 2);
        boolean lapse = p.state[a] == Pact.LIVE;
        p.lapse(a);
        lapse &= p.state[a] == Pact.OFF && p.kept[1] + p.kept[2] + p.broke[1] + p.broke[2] == 0 && p.trust[1][2] == 0 && p.trust[2][1] == 0 && !p.grudge[1][2] && !p.grudge[2][1] && p.crowd(1) == 1;
        p.settle(a, false, false); // and it is not settled afterwards
        lapse &= p.state[a] == Pact.OFF && p.broke[1] + p.broke[2] == 0 && p.trust[1][2] == 0;
        // owed(): standing as written, nothing drawn, nothing applied; then it is kept or broken like any other
        int applied = g.applied, draw = table(2, 6, Game.NORMAL, Pact.LOYAL).rnd.nextInt(1000);
        Fake same = table(2, 6, Game.NORMAL, Pact.LOYAL);
        int o = same.pact.owed(3, 4, TOGETHER, 55);
        Pact q = same.pact;
        boolean owed = o == 0 && q.np == 1 && q.from[o] == 3 && q.to[o] == 4 && q.offer[o] == TOGETHER && q.state[o] == Pact.LIVE && q.roll[o] == 55 && q.told[o] == -1 && same.applied == 0 && same.rnd.nextInt(1000) == draw && q.crowd(3) == 2;
        q.settle(o, true, false);
        owed &= q.state[o] == Pact.BROKEN && q.kept[3] == 1 && q.broke[4] == 1 && q.grudge[3][4];
        while (q.np < Pact.MAX) q.owed(1, 2, TOGETHER, 0);
        owed &= q.owed(1, 2, TOGETHER, 0) == -1 && q.np == Pact.MAX && applied == g.applied;
        // bump() stops at three either way; resent() is a loyal seat's alone
        g = table(4, 6, Game.NORMAL, Pact.CALC);
        p = g.pact;
        p.bump(1, 3, 2);
        p.bump(1, 3, 2);
        boolean trust = p.trust[1][3] == Pact.TRUST_MAX && p.trust[3][1] == 0;
        p.bump(1, 3, -9);
        trust &= p.trust[1][3] == -Pact.TRUST_MAX;
        p.resent(2, 5);
        trust &= !p.grudge[2][5];
        p.temper[2] = Pact.LOYAL;
        p.resent(2, 5);
        trust &= p.grudge[2][5] && !p.grudge[5][2];
        // the three ways to take the talk off the screen
        g = withPerson(5);
        p = g.pact;
        g.keepGain = 9;
        boolean asked = p.ask(1, 0, TOGETHER) == Pact.LATER && p.ui == Pact.U_IN && p.state[p.uP] == Pact.ASKED;
        int in = p.uP;
        p.closeAsking(); // not the person's own asking: the offer stays up
        asked &= p.ui == Pact.U_IN && p.state[in] == Pact.ASKED;
        p.closeTalk();
        asked &= p.ui == Pact.U_NONE && p.state[in] == Pact.OFF;
        p.ask(2, 0, TOGETHER);
        in = p.uP;
        asked &= p.ui == Pact.U_IN && in == p.last;
        p.closeAll();
        asked &= p.ui == Pact.U_NONE && p.state[in] == Pact.OFF && g.applied == 0;
        PlayCheck.key(g, '*', 0);
        boolean own = p.ui == Pact.U_SEAT;
        p.closeAsking();
        own &= p.ui == Pact.U_NONE;
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '5', Game.FIRE);
        own &= p.ui == Pact.U_OFFER;
        p.closeTalk();
        own &= p.ui == Pact.U_NONE && p.talks == 2;
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '5', Game.FIRE); // said: the answer is on show
        boolean answer = p.ui == Pact.U_SAY && p.talks == 1;
        int said = p.last;
        p.closeAsking();
        p.closeTalk();
        answer &= p.ui == Pact.U_SAY && p.state[said] == Pact.LIVE;
        p.closeAll();
        answer &= p.ui == Pact.U_NONE && p.state[said] == Pact.LIVE;
        ok(lapse && owed && trust && asked && own && answer,
            "(7) 게임이 약속과 말 걸기에 손대는 길: 흐지부지된 약속(lapse)은 거절로 끝나고 지킨 수, 깬 수, 믿음, 앙금이 그대로이며 나중에 정산되지 않는다. 규칙이 만든 빚(owed)은 묻지 않고 선 약속으로 적히고 시드에서 아무것도 뽑지 않으며 여느 약속처럼 지키거나 깨진다(가득 차면 -1). 믿음(bump)은 "
                + "+3 과 -3 에서 멈추고 앙금(resent)은 의리형만 품는다. 창 닫기 셋: 내 말 걸기만 닫기(closeAsking)는 나에게 온 제안과 답을 그대로 두고, 말 닫기(closeTalk)는 답 없는 제안을 거절로 돌리고 답은 남기며, 모두 닫기(closeAll)는 답까지 내린다 — 어느 쪽도 선 약속은 건드리지 않는다");
    }

    /**
     * 두 마을 빵 나누기's 말 걸기 window where the hub paints it, with offer line {@code row} chosen ({@code row} < 0: still
     * choosing whom). What of it reaches the key line or leaves the board, "" if nothing: the chosen line's floor and every
     * other text of the window end at or above the key line's top, and the window's rim ends at or above the board's bottom.
     */
    static String window(int row) {
        BreadVillages g = new BreadVillages();
        int[] b = new int[BreadVillages.P];
        for (int i = 0; i < b.length; i++) b[i] = i == 0 ? -1 : Game.NORMAL;
        g.start(1, b);
        do PlayCheck.turn(g); while (g.busy || g.phase != BreadVillages.P_PICK);
        if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
        PlayCheck.key(g, '*', 0);
        if (row >= 0) PlayCheck.key(g, '5', Game.FIRE);
        for (int i = 0; i < row; i++) PlayCheck.key(g, '8', Game.DOWN);
        int top = 30, bottom = 298; // Hub.paintPlay: under the header, over the soft key bar
        Graphics gr = new Graphics();
        g.paint(gr, top, Table.WIDTH, bottom);
        int rim = -1, keys = -1;
        for (int i = 0; i < gr.fills.size(); i++) if (gr.fills.get(i)[1] == Ui.LINE && gr.fills.get(i)[4] == Table.WIDTH - 12) rim = i; // Pact.paint's first shape
        for (int i = 0; i < gr.texts.size(); i++) if (((String) gr.texts.get(i)[0]).endsWith("* 닫기")) keys = i;
        if (rim < 0 || keys < 0 || g.pact.ui != (row < 0 ? Pact.U_SEAT : Pact.U_OFFER) || g.pact.uRow != Math.max(0, row)) return "창이 안 떴다 (줄 " + row + ")";
        int keyTop = ((int[]) gr.texts.get(keys)[1])[1], floor = -1, text = -1;
        for (int i = rim; i < gr.fills.size(); i++) {
            int[] f = gr.fills.get(i);
            if (f[0] == 0 && f[1] == Ui.RAISED && f[4] == Table.WIDTH - 32) floor = f[3] + f[5]; // the chosen line's floor
        }
        for (int i = 0; i < gr.texts.size(); i++) {
            int[] box = (int[]) gr.texts.get(i)[1];
            if (i != keys && ((Integer) gr.texts.get(i)[3]).intValue() > rim) text = Math.max(text, box[1] + box[3]);
        }
        int[] r = gr.fills.get(rim);
        if ((row >= 0) != (floor >= 0)) return "고른 줄의 바탕을 못 찾았다 (줄 " + row + ")";
        return floor <= keyTop && text <= keyTop && r[3] + r[5] <= bottom ? ""
            : (row < 0 ? "누구" : "줄 " + (row + 1)) + ": 안내 줄 위 " + keyTop + ", 고른 줄 바탕 아래 " + floor + ", 창의 글 아래 " + text + ", 창 아래 " + (r[3] + r[5]) + " (판 아래 " + bottom + ") ";
    }

    /** 두 마을 빵 나누기 with the person's keys from {@code script} (one swapped when {@code swap} > 0): every promise of the round as text. */
    static String played(long seed, int[] script, int swap) {
        BreadVillages g = new BreadVillages();
        g.start(seed, Game.NORMAL);
        int at = 0;
        for (int turn = 0; turn < 3000 && !g.over; turn++) {
            if (!g.busy && turn % 7 == 3 && at < script.length) {
                int k = script[at++];
                if (swap > 0 && at == 3) k = '4';
                PlayCheck.key(g, k, k == '5' ? Game.FIRE : k == '4' ? Game.LEFT : k == '6' ? Game.RIGHT : k == '2' ? Game.UP : k == '8' ? Game.DOWN : 0);
            }
            PlayCheck.turn(g);
        }
        Pact p = g.pact;
        StringBuffer s = new StringBuffer(p.np + " ");
        for (int i = 0; i < p.np; i++) s.append(p.from[i]).append('>').append(p.to[i]).append(':').append(p.offer[i]).append('=').append(p.state[i]).append(' ');
        for (int i = 0; i < BreadVillages.P; i++) s.append(g.total[i]).append(',').append(p.temper[i]).append(',').append(p.trust[i][0]).append(' ');
        return s.toString();
    }
}
