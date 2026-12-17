/*
 * 두 마을 빵 나누기 (G21): the rules the plan lists, checked on the game itself, what a seat can and cannot
 * know, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class BreadVillagesCheck {
    static int bad;
    static final int P = BreadVillages.P, PLENTY = BreadVillages.PLENTY, LEAN = BreadVillages.LEAN;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static BreadVillages game(long seed, int me, int others) {
        BreadVillages g = new BreadVillages();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** On to the person's pick of the next round (or the end). */
    static void toPick(BreadVillages g) {
        do PlayCheck.turn(g); while (!g.over && (g.busy || g.phase != BreadVillages.P_PICK));
    }

    static void toShow(BreadVillages g) {
        while (!g.over && g.phase != BreadVillages.P_SHOW) PlayCheck.turn(g);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(BreadVillages g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String series(int me, int others) {
        int first = 0, places = 0, bread = 0, all = 0, made = 0, broken = 0, none = 0;
        for (int seed = 1; seed <= 100; seed++) {
            BreadVillages g = game(seed, me, others);
            while (!g.over) PlayCheck.turn(g);
            if (g.place(0) == 1) first++;
            places += g.place(0);
            bread += g.total[0];
            for (int s = 0; s < P; s++) all += g.total[s];
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) made++;
                if (g.pact.state[p] == Pact.BROKEN) broken++;
            }
            for (int r = 0; r < BreadVillages.ROUNDS; r++) for (int v = 0; v < 2; v++) if (BreadVillages.share(v, g.heads[r][v]) == 0) none++;
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여덟 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 빵 평균 "
            + bread / 100 + "." + bread % 100 / 10 + bread % 10 + "개 (자리 평균 " + all / 900 + "." + all % 900 * 100 / 900 / 10 + all % 900 * 100 / 900 % 10 + "개), 약속 " + made + "건 가운데 깨진 것 "
            + broken + "건, 아무도 못 받은 마을 " + none + "번";
    }

    /**
     * 「어디 가는지 알려 줘요」 answered 「조금 있다 답할게요」, and for good as the next round begins: before the deal, so
     * before any bot has made up its mind. Seat 4's doubt, its coming round and (for a seat that does not keep its word,
     * {@code honest} false) its temperament and number are set by hand. What is wrong, "" if nothing; {@code seen} counts
     * the rounds in which a promise made during the deal bound the seat afterwards.
     */
    static String putOff(long seed, boolean honest, int[] seen) {
        BreadVillages g = game(seed, -1, Game.NORMAL);
        Pact p = g.pact;
        toPick(g);
        if (p.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
        p.temper[4] = Pact.CALC;
        p.trust[4][0] = -1; // what telling is worth (1) + 2 x -1 = -1: it answers later
        if (p.ask(0, 4, Pact.offer(Pact.TELL, 0, 0)) != Pact.LATER) return "시드 " + seed + ": 답을 미루지 않았다";
        int q = p.last, trusted = p.trust[0][4];
        p.trust[4][0] = 0; // by the next round it has come round
        if (!honest) { // a fickle seat whose number has it break its word (4 < 40) and lean neither way (4 % 3 - 1 = 0)
            p.temper[4] = Pact.FICKLE;
            p.roll[q] = 4;
        }
        g.open(LEAN);
        int mind = -9, told = -9;
        try {
            while (!g.over && g.phase != BreadVillages.P_DEAL) PlayCheck.turn(g); // the turn the next round begins in: the answer is given there
            mind = g.plan[4];
            told = g.toldWhat;
            boolean alone = true;
            for (int s = 1; s < P; s++) alone &= s == 4 || g.plan[s] < 0;
            String said = p.ui == Pact.U_SAY && p.uWho == 4 ? p.uText : "";
            toPick(g);
            String screen = painted(g);
            int bind = -1; // the seat's latest standing promise to go somewhere: made in the deal, after it answered
            for (int i = 0; i < p.np; i++)
                if (p.state[i] == Pact.LIVE && Pact.kind(p.offer[i]) != Pact.TELL && (p.from[i] == 4 || p.to[i] == 4)) bind = i;
            int there = bind < 0 ? mind : p.from[bind] == 4 ? Pact.a(p.offer[bind]) : Pact.b(p.offer[bind]);
            if (bind >= 0) {
                seen[0]++;
                if (!p.keeps(bind, 4)) there = 1 - there;
            }
            int plan = g.plan[4];
            g.open(LEAN);
            toShow(g);
            boolean went = g.choice[4] == told;
            if (g.toldBy != 4 || mind != PLENTY && mind != LEAN || !alone) return "시드 " + seed + ": 답하는 순간 갈 곳 " + mind + " (다른 봇은 아직 안 정함 " + alone + ")";
            if (told != (honest ? mind : 1 - mind)) return "시드 " + seed + ": 정한 곳 " + mind + ", 들은 곳 " + told;
            if (!said.equals(BreadVillages.VILLAGE[told] + "에 가요") || screen.indexOf(g.seat(4) + ": " + BreadVillages.VILLAGE[told] + "에 가요@") < 0) return "시드 " + seed + ": 화면에 답이 없다";
            if (plan != there || g.choice[4] != plan) return "시드 " + seed + ": 정한 곳 " + mind + " 이 고를 때 " + plan + " (약속 " + bind + ")";
            if (p.state[q] != (went ? Pact.KEPT : Pact.BROKEN) || p.trust[0][4] != trusted + (went ? 1 : -2) || !g.table.said(4).equals(BreadVillages.SHORT[g.choice[4]]))
                return "시드 " + seed + ": 판이 열린 뒤 약속 " + p.state[q] + ", 믿음 " + p.trust[0][4] + ", 자리 띠 " + g.table.said(4);
            return bind < 0 && went != honest ? "시드 " + seed + ": 다른 약속이 없는데 참말 " + honest + ", 간 곳이 들은 곳 " + went : "";
        } catch (RuntimeException e) {
            return "시드 " + seed + ": 정한 곳 " + mind + ", 들은 곳 " + told + ", " + e;
        }
    }

    static void putOffs(boolean honest) {
        int[] seen = new int[1];
        String wrong = "";
        int reds = 0;
        for (int seed = 1; seed <= 40; seed++) {
            String w = putOff(seed, honest, seen);
            if (w.length() == 0) continue;
            if (reds++ == 0) wrong = w;
        }
        ok(reds == 0, "(5) 미룬 답: 「조금 있다 답할게요」라고 한 자리가 다음 판 첫머리에 답하는 순간 갈 곳이 정해져 있다 (" + (honest ? "말을 지키는 자리: 들은 곳이 정한 곳" : "말을 안 지키는 자리: 들은 곳이 정한 곳의 반대")
            + ", 다른 약속에 묶이지 않으면 고를 때까지 그 마음 그대로, 40 시드 가운데 뒤에 맺은 약속에 묶인 판 " + seen[0] + "): " + (reds == 0 ? "어긋난 판 0" : "어긋난 판 " + reds + ", 첫 판 " + wrong));
    }

    public static void main(String[] args) {
        // ---- (1) sharing, at its edges ----
        ok(BreadVillages.share(PLENTY, 5) == 1 && BreadVillages.share(PLENTY, 6) == 0 && BreadVillages.share(LEAN, 3) == 1 && BreadVillages.share(LEAN, 4) == 0
            && BreadVillages.share(PLENTY, 1) == 5 && BreadVillages.share(PLENTY, 2) == 2 && BreadVillages.share(LEAN, 0) == 0,
            "(1) 넉넉한 마을 5명은 1개씩, 6명은 0개. 모자란 마을 3명은 1개씩, 4명은 0개 (나머지는 사라진다)");
        BreadVillages g = game(1, -1, Game.EASY);
        toPick(g);
        for (int s = 1; s < P; s++) g.plan[s] = s <= 4 ? PLENTY : LEAN;
        g.open(PLENTY);
        toShow(g);
        boolean five = g.heads[0][PLENTY] == 5 && g.heads[0][LEAN] == 4 && g.gave[0] == 1 && g.gave[4] == 1 && g.gave[5] == 0 && g.total[0] == 1;
        toPick(g);
        for (int s = 1; s < P; s++) g.plan[s] = s <= 5 ? PLENTY : LEAN;
        g.open(PLENTY);
        toShow(g);
        ok(five && g.heads[1][PLENTY] == 6 && g.heads[1][LEAN] == 3 && g.gave[0] == 0 && g.gave[5] == 0 && g.gave[6] == 1 && g.total[0] == 1 && g.total[6] == 1,
            "(1) 판에서: 다섯이 넉넉한 마을에 가면 1개씩 받고 모자란 마을 넷은 0개, 다음 판에 여섯이 가면 0개이고 모자란 마을 셋이 1개씩 받는다");

        // ---- (2) only the head counts are public ----
        boolean found = false, blind = false, samePaint = false, differed = false;
        for (int seed = 1; seed <= 60 && !found; seed++) {
            BreadVillages a = game(seed, -1, Game.NORMAL), b = game(seed, -1, Game.NORMAL);
            toPick(a);
            toPick(b);
            boolean[] bound = new boolean[P];
            for (int p = 0; p < a.pact.np; p++) if (a.pact.state[p] == Pact.LIVE || a.pact.state[p] == Pact.ASKED) bound[a.pact.from[p]] = bound[a.pact.to[p]] = true;
            int i = -1, j = -1;
            for (int s = 1; s < P; s++) {
                if (bound[s]) continue;
                if (a.plan[s] == PLENTY && i < 0) i = s;
                if (a.plan[s] == LEAN && j < 0) j = s;
            }
            if (i < 0 || j < 0) continue;
            found = true;
            String before = painted(a);
            b.plan[i] = LEAN; // the two swap villages: the head counts stay, the picks do not
            b.plan[j] = PLENTY;
            samePaint = before.equals(painted(b));
            a.open(LEAN);
            b.open(LEAN);
            for (int k = 0; k < 7; k++) { // while the picks are counted out: the counts so far and nobody's pick
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            samePaint &= a.phase == BreadVillages.P_OPEN && painted(a).equals(painted(b));
            toShow(a);
            toShow(b);
            differed = a.before[i] != b.before[i] && a.heads[0][0] == b.heads[0][0] && a.heads[0][1] == b.heads[0][1];
            toPick(a);
            toPick(b);
            blind = true;
            for (int s = 1; s < P; s++) blind &= a.plan[s] == b.plan[s];
        }
        ok(found && differed && blind && samePaint, "(2) 고른 마을은 숨은 값이다: 약속이 없는 두 봇이 몰래 마을을 맞바꿔도(사람 수는 같다) 고르는 화면과 세는 화면이 글자와 칠까지 같고, 다음 판에 모든 봇이 정한 곳이 같다 (봇은 사람 수와 제 약속만 읽는다)");
        g = game(3, -1, Game.NORMAL);
        toPick(g);
        g.pact.temper[3] = Pact.LOYAL;
        g.pact.temper[4] = Pact.LOYAL;
        int went = g.plan[4];
        boolean yes = g.pact.ask(0, 3, Pact.offer(Pact.TOGETHER, PLENTY, PLENTY)) == Pact.YES && g.plan[3] == PLENTY;
        int tell = g.pact.ask(0, 4, Pact.offer(Pact.TELL, 0, 0));
        yes &= tell == Pact.YES && g.toldBy == 4 && g.toldWhat == went;
        g.open(LEAN); // the person does not go where it said
        toShow(g);
        String strip = "";
        int named = 0;
        for (int s = 0; s < P; s++) {
            strip += " " + g.table.said(s);
            if (!g.table.said(s).endsWith("개")) named++;
        }
        ok(yes && named == 2 && g.table.said(3).equals("넉넉") && g.table.said(4).equals(BreadVillages.SHORT[went]) && g.pact.trust[3][0] == -2 && g.pact.grudge[3][0]
            && g.pact.trust[0][4] == 1, "(2) 약속한 둘만 서로 간 곳을 본다: 같이 가자고 한 토끼(3번)와 어디 가는지 물어본 4번 자리만 자리 띠에 마을이 뜬다:" + strip
            + " — 내가 약속을 깨서 토끼의 믿음은 -2, 참말을 한 4번을 보는 내 믿음은 +1");
        toPick(g);
        ok(g.pact.ask(0, 3, Pact.offer(Pact.APART, PLENTY, LEAN)) == Pact.NO, "    의리형 토끼는 배신당한 뒤로 내 제안을 받지 않는다");

        // ---- (3) the ranking ----
        g = game(4, Game.EASY, Game.EASY);
        while (!g.over) PlayCheck.turn(g);
        int[] total = {5, 5, 4, 5, 2, 2, 0, 7, 4}, gave = {1, 0, 1, 1, 0, 0, 0, 0, 3};
        System.arraycopy(total, 0, g.total, 0, P);
        System.arraycopy(gave, 0, g.gave, 0, P);
        String places = "";
        for (int s = 0; s < P; s++) places += g.place(s);
        ok(places.equals("246277915"), "(3) 다섯 판 합이 많은 순이고, 같으면 마지막 판에 더 받은 쪽이 앞이다 (둘 다 같으면 같은 등수): " + places);

        // ---- (4) out of time ----
        g = game(5, -1, Game.EASY);
        toPick(g);
        int ticks = 0;
        while (g.phase == BreadVillages.P_PICK) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean lean = ticks == BreadVillages.PICK_T && g.choice[0] == LEAN;
        toPick(g);
        if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0); // a bot's offer is up: turned down, so that 5 is the pick
        PlayCheck.key(g, '4', Game.LEFT);
        PlayCheck.key(g, '5', Game.FIRE); // the plenty village this round
        boolean picked = g.choice[0] == PLENTY;
        toPick(g);
        while (g.phase == BreadVillages.P_PICK) PlayCheck.turn(g);
        ok(lean && picked && g.choice[0] == PLENTY, "(4) 시간 초과: 첫 판은 " + BreadVillages.PICK_T + "틱 뒤 모자란 마을로 가고, 그 뒤로는 지난 판에 간 마을로 간다");

        // ---- (5) an answer put off to the next round ----
        putOffs(true);
        putOffs(false);

        // ---- the bots ----
        long many = BreadVillages.expect(PLENTY, 0, 8, 1, 1), few = BreadVillages.expect(LEAN, 0, 8, 1, 1);
        ok(many == 5 + 8 * 2 + 28 + 56 + 70 && few == 3 + 8 + 28 && BreadVillages.share(PLENTY, P) == 0 && BreadVillages.share(LEAN, P) == 0,
            "    어려움 봇의 셈: 남은 여덟이 반반이면 기대 빵은 넉넉한 마을 " + many + "/256, 모자란 마을 " + few + "/256. 모두가 더 나은 쪽만 고르면 아홉이 한 마을에 몰려 0개다");
        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 여덟 100판: 1등 31번, 평균 3.49등, 빵 평균 2.71개 (자리 평균 2.14개), 약속 1490건 가운데 깨진 것 414건, 아무도 못 받은 마을 500번";
}
