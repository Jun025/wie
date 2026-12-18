/*
 * 꽝 회전판 (G05): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class DudWheelCheck {
    static int bad;
    static final int P = DudWheel.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static DudWheel game(long seed, int me, int others) {
        DudWheel g = new DudWheel();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** Ticks until a seat has to decide (seats out of credits sit out by themselves), or the slots open. */
    static void toTurn(DudWheel g) {
        do PlayCheck.turn(g); while (g.phase == DudWheel.P_SHOW);
    }

    static String duds(DudWheel g) {
        String s = "";
        for (int i = 0; i < P; i++) if (g.dud[i]) s += (char) ('A' + i);
        return s;
    }

    /** The seats at a dud, as the wheel stands. */
    static String atDud(DudWheel g) {
        String s = "";
        for (int i = 0; i < P; i++) if (g.dud[g.slotAt(i)]) s += i;
        return s;
    }

    static String series(int me, int others) {
        int alive = 0, turns = 0, rounds = 0;
        boolean two = true;
        for (int seed = 1; seed <= 100; seed++) {
            DudWheel g = game(seed, me, others);
            while (!g.over) PlayCheck.turn(g);
            int out = 0;
            for (int s = 0; s < P; s++) {
                if (g.place(s) != 1) out++;
                two &= g.place(s) == 1 != g.dud[g.slotAt(s)];
            }
            two &= out == DudWheel.DUDS && duds(g).length() == DudWheel.DUDS;
            if (g.place(0) == 1) alive++;
            turns += g.turns;
            rounds += g.round + 1;
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 다섯 100판: 생존 " + alive + "번, 한 판에 평균 " + turns / 100 + "." + turns % 100 / 10
            + turns % 10 + "차례 (" + rounds / 100 + "." + rounds % 100 / 10 + "바퀴)" + (two ? "" : ", 탈락이 둘이 아닌 판이 있다");
    }

    public static void main(String[] args) {
        // Six persons: the check acts for every seat.
        DudWheel g = game(3, -1, -1);
        boolean face = true;
        for (int s = 0; s < P; s++) face &= g.slotAt(s) == s && g.seatAt(s) == s;
        String before = atDud(g);
        int a = g.actor;
        g.act(DudWheel.A_ONE, 0, 0);
        boolean one = g.credit[a] == 13;
        String after1 = atDud(g);
        for (int s = 0; s < P; s++) one &= g.slotAt((s + 1) % P) == s; // the slot that was at seat s is at the next seat clockwise
        toTurn(g);
        int b = g.actor;
        g.act(DudWheel.A_TWO, 0, 0);
        boolean twoSlots = g.credit[b] == 12;
        for (int s = 0; s < P; s++) twoSlots &= g.slotAt((s + 3) % P) == s;
        ok(face && one && twoSlots && b == (a + 1) % P && !before.equals(after1),
            "(2) 회전 후 앞 칸 대응: 한 칸 돌리면 자리 s 앞의 칸이 자리 s+1 앞으로, 이어서 두 칸이면 s+3 앞으로 (꽝 앞 자리 " + before + " → " + after1 + " → " + atDud(g)
                + ", 크레딧 13 과 12)");

        // (3) One seat puts by 3, then 2, then 3: only the third brings the pile to 6. The two slots it names differ, so a swap shows.
        g = game(3, -1, -1);
        int slot = 0;
        while (g.dud[slot] == g.dud[(slot + 1) % P]) slot++;
        String start = duds(g);
        int seat = g.actor;
        g.act(DudWheel.A_SAVE, slot, 3);
        boolean pile = g.bank[seat] == 3 && duds(g).equals(start);
        do {
            toTurn(g);
            if (g.actor != seat) g.act(DudWheel.A_SHOW, 0, 0);
        } while (g.actor != seat);
        g.act(DudWheel.A_SAVE, slot, 2);
        pile &= g.bank[seat] == 5 && duds(g).equals(start);
        do {
            toTurn(g);
            if (g.actor != seat) g.act(DudWheel.A_SHOW, 0, 0);
        } while (g.actor != seat);
        boolean refused = !g.act(DudWheel.A_SAVE, slot, 4); // a deposit is 1 to 3
        g.act(DudWheel.A_SAVE, slot, 3);
        ok(pile && refused && g.bank[seat] == 0 && g.credit[seat] == 8 && !duds(g).equals(start) && g.dud[slot] != g.dud[(slot + 1) % P],
            "(3) 적립 6 도달 차례에만 교환, 초과 소멸: 3, 2 를 쌓는 동안 꽝은 " + start + " 그대로, 3 을 더 쌓아 8 이 된 차례에 " + (char) ('A' + slot)
                + " 와 다음 칸이 바뀌어 " + duds(g) + ", 적립은 0, 크레딧은 8");

        // (1) Two seats out and a third spending its last credit ends it at once; with one seat out it goes on.
        g = game(7, -1, -1);
        int x = g.actor, y = (x + 2) % P, z = (x + 3) % P;
        g.credit[x] = 1;
        g.credit[y] = 0;
        g.act(DudWheel.A_SHOW, 0, 0);
        boolean goesOn = g.phase == DudWheel.P_SHOW && g.zeros == 2;
        toTurn(g);
        int next = g.actor;
        g.credit[next] = 1;
        g.act(DudWheel.A_SHOW, 0, 0);
        boolean ends = g.phase == DudWheel.P_OPEN && g.zeros == 3 && !g.act(DudWheel.A_SHOW, 0, 0);
        int turnsAtEnd = g.turns;
        while (!g.over) PlayCheck.turn(g);
        ok(goesOn && ends && next == (x + 1) % P && g.turns == turnsAtEnd && g.credit[z] == DudWheel.START,
            "(1) 3명 0 크레딧 즉시 종료: 둘이 0 일 때는 이어지고, 셋째가 0 이 된 차례(" + turnsAtEnd + "번째)에 칸이 열린다. 남은 네 자리는 차례가 오지 않는다");
        int out = 0;
        for (int s = 0; s < P; s++) if (g.place(s) != 1) out++;
        ok(out == 2 && atDud(g).length() == 2 && g.place(atDud(g).charAt(0) - '0') == 5 && g.place(atDud(g).charAt(1) - '0') == 5,
            "(4) 꽝 정확히 2명 탈락: 꽝 앞 자리 " + atDud(g) + " 가 5등, 나머지 넷이 1등 (아래 봇 400판도 모두)");

        // A bot keeps a slot's chance fixed once it is shown, and all six still sum to the two duds.
        g = game(11, Game.NORMAL, Game.NORMAL);
        boolean sums = true;
        while (!g.over) {
            PlayCheck.turn(g);
            for (int s = 0; s < P; s++) {
                int sum = 0;
                for (int i = 0; i < P; i++) sum += g.bel[s][i];
                sums &= sum > 1900 && sum < 2100;
            }
        }
        ok(sums, "    봇이 보는 칸별 꽝 확률의 합은 판 내내 꽝 둘이다 (천분율 1900~2100)");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 다섯 100판: 생존 79번, 한 판에 평균 39.45차례 (7.1바퀴)";
}
