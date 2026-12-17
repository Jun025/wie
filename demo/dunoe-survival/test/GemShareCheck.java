/*
 * 보석 나눠 먹기 (G44): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a temperament does to a bot's say, and 100 seeded rounds of bots whose outcome is pinned. Run by the
 * build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class GemShareCheck {
    static int bad;
    static final int P = GemShare.P, BIG = GemShare.BIG, SMALL = GemShare.SMALL, GUARD = GemShare.GUARD, PICKER = GemShare.PICKER;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static GemShare game(long seed, int me, int others) {
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        return game(seed, b);
    }

    static GemShare game(long seed, int[] bots) {
        GemShare g = new GemShare();
        g.start(seed, bots);
        return g;
    }

    /** On until it is the person's turn to pick. */
    static void toMine(GemShare g) {
        while (!g.over && !(g.phase == GemShare.P_TURN && !g.busy && g.order(g.at) == 0)) PlayCheck.turn(g);
    }

    static void to(GemShare g, int phase) {
        while (!g.over && (g.busy || g.phase != phase)) PlayCheck.turn(g);
    }

    /** The person picks {@code pick} and says {@code said}, with the keys. */
    static void speak(GemShare g, int pick, int said) {
        while (g.cv != pick) PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '5', Game.FIRE);
        while (g.cs != said) PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '5', Game.FIRE);
    }

    /** A round in which every seat picks and says what the check tells it to: on to the sharing. */
    static void round(GemShare g, int[] pick, int[] said) {
        toMine(g);
        speak(g, pick[0], said[0]);
        to(g, GemShare.P_OPEN);
        for (int s = 1; s < P; s++) { // nothing is open yet: the bots' picks and says are swapped for the check's
            g.choice[s] = pick[s];
            g.claim[s] = said[s];
        }
        to(g, GemShare.P_SHOW);
    }

    static int[] each(int big, int small, int guard, int picker) {
        int[] out = new int[GemShare.ROLES];
        GemShare.split(new int[] {big, small, guard, picker}, out);
        return out;
    }

    static String str(int[] a) {
        String s = "";
        for (int i = 0; i < a.length; i++) s += (i == 0 ? "" : " ") + a[i];
        return s;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(GemShare g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String two(int hundredths) {
        return hundredths / 100 + "." + hundredths % 100 / 10 + hundredths % 10;
    }

    static String series(int me, int others) {
        int first = 0, places = 0, mine = 0, all = 0, band = 0, keepers = 0, nobody = 0, gleaned = 0, lost = 0, fines = 0;
        int[] lies = new int[4], says = new int[4];
        for (int seed = 1; seed <= 100; seed++) {
            GemShare g = game(seed, me, others);
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase != GemShare.P_SHOW || g.wait != GemShare.SHOW_T) continue;
                int[] n = new int[GemShare.ROLES]; // a round has just been shared out
                int given = 0;
                for (int s = 0; s < P; s++) {
                    n[g.choice[s]]++;
                    given += g.got[s];
                    fines += g.fine[s];
                    says[g.temper[s]]++;
                    if (g.claim[s] != g.choice[s]) lies[g.temper[s]]++;
                }
                if (n[BIG] != n[SMALL]) band++;
                else if (n[GUARD] > 0) keepers++;
                else nobody++;
                if (g.each[PICKER] > 0) gleaned++;
                if (given == 0) lost++;
            }
            if (g.place(0) == 1) first++;
            places += g.place(0);
            mine += g.gems[0];
            for (int s = 0; s < P; s++) all += g.gems[s];
        }
        String by = "";
        for (int t = 0; t < 4; t++) by += " " + Pact.TEMPERS[t] + " " + says[t] + "번에 " + lies[t] + "번";
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 일곱 100판: 1등 " + first + "번, 평균 " + two(places) + "등, 내 보석 평균 " + two(mine) + "개 (자리 평균 " + two(all / P)
            + "개), 800번 가운데 많은 패가 나눈 것 " + band + "번, 지킴이가 나눈 것 " + keepers + "번, 지킴이가 없던 것 " + nobody + "번, 줍는 이가 주운 것 " + gleaned + "번, 아무도 못 얻은 것 " + lost
            + "번, 벌 " + fines + "번, 성향별 말과 거짓말" + by;
    }

    public static void main(String[] args) {
        // ---- (1) the bigger band takes the gems, each seat the whole part ----
        ok(str(each(3, 2, 1, 0)).equals("1 0 0 0") && str(each(1, 0, 3, 0)).equals("4 0 0 0") && str(each(2, 1, 2, 0)).equals("2 0 0 0") && str(each(1, 3, 0, 0)).equals("0 1 0 0")
            && str(each(0, 4, 2, 0)).equals("0 1 0 0") && str(each(5, 2, 1, 0)).equals("0 0 0 0"),
            "(1) 많은 패가 독차지하고 나머지는 못 가진다: 큰 패 3 작은 패 2 면 큰 패가 1개씩(넷째 보석은 패의 것이 아니다), 큰 패 1 이면 혼자 4개, 2 면 2개씩, 작은 패가 많으면 작은 패가,"
                + " 다섯이 넘으면 0개씩. 적은 패와 지킴이는 0개");
        GemShare g = game(1, -1, Game.EASY);
        g.gems[5] = 0;
        round(g, new int[] {BIG, BIG, BIG, SMALL, SMALL, GUARD, PICKER, PICKER}, new int[] {BIG, SMALL, BIG, BIG, SMALL, BIG, GUARD, PICKER});
        String got = str(g.got), gems = str(g.gems);
        boolean one = got.equals("1 1 1 0 0 0 0 0");
        ok(one, "(1) 판에서: 큰 패 3, 작은 패 2, 지킴이 1, 줍는 이 2 면 큰 패만 1개씩 얻는다 (자리별 얻은 것 " + got + ". 남은 1개는 줍는 이 둘이 못 나눠 사라진다)");

        // ---- (4) a lie that got nothing costs a gem ----
        ok(GemShare.fined(BIG, SMALL, 0, 3) && !GemShare.fined(BIG, BIG, 0, 3) && !GemShare.fined(BIG, SMALL, 1, 3) && !GemShare.fined(BIG, SMALL, 0, 0)
            && one && gems.equals("4 4 4 2 3 0 2 3") && g.fine[3] == 1 && g.fine[6] == 1 && g.fine[1] == 0 && g.fine[4] == 0 && g.fine[5] == 0
            && g.table.said(3).equals("거짓말") && g.table.said(1).equals("큰패+1") && g.table.said(4).equals("작패+0"),
            "(4) 거짓말 + 못 얻음 = 1개를 낸다 (0개면 면제): 못 얻고 거짓말한 두 자리는 3개에서 2개, 거짓말했지만 얻은 자리와 못 얻었지만 참말한 자리는 그대로, 0개인 자리는 낼 것이 없다 (자리별 보석 "
                + gems + ")");

        // ---- (2) level, or nobody in either band: the keepers ----
        ok(str(each(2, 2, 2, 0)).equals("0 0 2 0") && str(each(0, 0, 3, 0)).equals("0 0 1 0") && str(each(0, 0, 1, 0)).equals("0 0 4 0") && str(each(1, 1, 5, 0)).equals("0 0 0 0")
            && str(each(3, 3, 1, 0)).equals("0 0 4 0"), "(2) 두 패가 같거나 아무도 패를 안 고르면 지킴이가 나눈다: 2 대 2 에 지킴이 2 면 2개씩, 0 대 0 에 지킴이 3 이면 1개씩, 지킴이 1 이면 4개, 다섯이면 0개씩");
        round(g, new int[] {BIG, BIG, SMALL, SMALL, GUARD, GUARD, GUARD, PICKER}, new int[] {BIG, BIG, SMALL, SMALL, GUARD, GUARD, GUARD, PICKER});
        got = str(g.got);
        boolean two = got.equals("0 0 0 0 1 1 1 1");
        ok(two, "(2) 판에서: 2 대 2 에 지킴이 3 이면 지킴이가 1개씩, 남은 1개는 줍는 이 하나가 얻는다 (자리별 얻은 것 " + got + ")");

        // ---- (3) what is left over is the gleaners' ----
        ok(str(each(3, 1, 0, 1)).equals("1 0 0 1") && str(each(3, 0, 0, 2)).equals("1 0 0 0") && str(each(3, 3, 0, 2)).equals("0 0 0 2") && str(each(1, 1, 3, 1)).equals("0 0 1 1")
            && str(each(5, 1, 0, 2)).equals("0 0 0 2") && str(each(2, 1, 1, 4)).equals("2 0 0 0") && str(each(0, 0, 0, 8)).equals("0 0 0 0"),
            "(3) 남은 것은 줍는 이: 큰 패 3 이 1개씩 갖고 남은 1개는 줍는 이 하나의 것(둘이면 0개씩), 두 패가 같은데 지킴이가 없으면 4개 모두 줍는 이의 것, 패가 다섯이면 못 나눈 4개가 줍는 이의 것."
                + " 남은 것이 없으면 0개");
        round(g, new int[] {BIG, SMALL, PICKER, PICKER, PICKER, PICKER, BIG, SMALL}, new int[] {BIG, SMALL, PICKER, PICKER, PICKER, PICKER, BIG, SMALL});
        got = str(g.got);
        boolean three = got.equals("0 0 1 1 1 1 0 0");
        round(g, new int[] {BIG, BIG, BIG, BIG, BIG, SMALL, PICKER, PICKER}, new int[] {BIG, BIG, BIG, BIG, BIG, SMALL, PICKER, PICKER});
        ok(two && three && str(g.got).equals("0 0 0 0 0 0 2 2"), "(3) 판에서: 2 대 2 에 지킴이가 없으면 줍는 이 넷이 1개씩 (" + got + "), 큰 패가 다섯이면 아무도 못 갖고 줍는 이 둘이 2개씩 얻는다 (" + str(g.got) + ")");

        // ---- (5) opened from the last to speak back to the first ----
        g = game(2, -1, Game.NORMAL);
        toMine(g);
        speak(g, GUARD, PICKER);
        boolean said = g.table.said(0).equals("줍기") && g.table.sealed(0) && g.choice[0] == GUARD && g.claim[0] == PICKER;
        to(g, GemShare.P_OPEN);
        String seq = "", want = "", mineOpen = "";
        boolean[] shut = new boolean[P];
        for (int s = 0; s < P; s++) shut[s] = g.table.sealed(s);
        int steps = 0;
        while (g.phase == GemShare.P_OPEN) {
            PlayCheck.turn(g);
            int opened = 0;
            for (int s = 0; s < P; s++) {
                if (!shut[s] || g.table.sealed(s)) continue;
                shut[s] = false;
                seq += s;
                if (s == 0) mineOpen = g.table.said(0);
                opened++;
            }
            if (opened > 0) steps++;
        }
        for (int i = P - 1; i >= 0; i--) want += g.order(i);
        String leads = "";
        boolean[] led = new boolean[P];
        GemShare h = game(2, Game.EASY, Game.EASY);
        int lastRound = -1;
        while (!h.over) {
            if (h.round != lastRound) {
                lastRound = h.round;
                leads += h.order(0);
                led[h.order(0)] = true;
            }
            PlayCheck.turn(h);
        }
        boolean once = leads.length() == P;
        for (int s = 0; s < P; s++) once &= led[s];
        ok(said && seq.equals(want) && steps == P && mineOpen.equals("지킴") && once,
            "(5) 거꾸로 공개: 말한 것(줍는 이)이 자리 띠에 뜨고, 마지막에 말한 자리부터 한 자리씩 열려 먼저 말한 자리가 맨 끝에 열린다 (열린 순서 " + seq + ", 말한 순서의 거꾸로 " + want
                + "). 열리면 진짜(지킴이)가 뜬다. 여덟 판에 모두 한 번씩 먼저 말한다 (" + leads + ")");

        // ---- what a seat cannot know: a pick that is still face down ----
        int tried = 0, same = 0, later = 0, opened = 0;
        for (int seed = 1; seed <= 60; seed++) {
            int[] bots = new int[P];
            for (int s = 0; s < P; s++) bots[s] = s == 0 ? -1 : s % 2 == 0 ? Game.HARD : Game.NORMAL;
            GemShare a = game(seed, bots), b = game(seed, bots);
            toMine(a);
            toMine(b);
            int at = a.at;
            if (at < 2 || at > P - 3) continue; // two bots at least before the person and two after
            tried++;
            for (int i = 0; i < at; i++) b.choice[b.order(i)] = (a.choice[a.order(i)] + 1 + i % 3) % GemShare.ROLES; // the picks before the person: all different, the says as they were
            boolean eq = painted(a).equals(painted(b));
            speak(a, BIG, BIG);
            speak(b, BIG, BIG);
            while (a.phase == GemShare.P_TURN) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                eq &= painted(a).equals(painted(b));
            }
            for (int i = at + 1; i < P; i++) {
                int s = a.order(i);
                eq &= a.choice[s] == b.choice[s] && a.claim[s] == b.claim[s];
                later++;
            }
            if (eq) same++;
            to(a, GemShare.P_SHOW);
            to(b, GemShare.P_SHOW);
            if (!painted(a).equals(painted(b))) opened++;
        }
        ok(tried >= 20 && same == tried && opened == tried, "    남이 진짜로 고른 것은 숨은 값이다: 나보다 먼저 말한 봇들의 고른 것만 바꾼(말한 것은 그대로) " + tried + "판에서 모두 말할 때까지의 화면이 글자와 칠까지 같고,"
            + " 내 뒤의 보통과 어려움 봇이 고른 것과 말한 것 " + later + "번이 모두 같다 (" + same + "판). 다 열리면 화면이 달라진다 (" + opened + "판)");

        // ---- a temperament is how a bot lies ----
        int[] lies = new int[4], says = new int[4];
        boolean echo = true, opposite = true;
        for (int t = 0; t < 4; t++) {
            for (int seed = 1; seed <= 20; seed++) {
                g = game(seed, Game.NORMAL, Game.NORMAL);
                for (int s = 0; s < P; s++) g.temper[s] = t;
                while (!g.over) {
                    PlayCheck.turn(g);
                    if (g.phase != GemShare.P_SHOW || g.wait != GemShare.SHOW_T) continue;
                    int[] heard = new int[GemShare.ROLES];
                    for (int i = 0; i < P; i++) { // in the order they spoke
                        int s = g.order(i), most = 0;
                        for (int k = 0; k < GemShare.ROLES; k++) most = Math.max(most, heard[k]);
                        says[t]++;
                        if (g.claim[s] != g.choice[s]) {
                            lies[t]++;
                            if (t == Pact.WIND) echo &= most > 0 && heard[g.claim[s]] == most;
                            if (t == Pact.CALC) opposite &= g.claim[s] == (g.choice[s] ^ 1);
                        }
                        heard[g.claim[s]]++;
                    }
                }
            }
        }
        int fickle = lies[Pact.FICKLE] * 100 / says[Pact.FICKLE];
        ok(lies[Pact.LOYAL] == 0 && fickle >= 30 && fickle <= 50 && echo && lies[Pact.WIND] > 0 && opposite && lies[Pact.CALC] > 0,
            "    성향이 거짓말을 정한다 (한 성향만 앉힌 20판씩): 의리형은 " + says[Pact.LOYAL] + "번 가운데 거짓말 " + lies[Pact.LOYAL] + "번, 변덕형은 100번에 " + fickle + "번,"
                + " 눈치형의 거짓말은 늘 앞에서 가장 많이 나온 말이고 " + says[Pact.WIND] + "번 가운데 " + lies[Pact.WIND] + "번, 계산형의 거짓말은 늘 고른 것의 반대쪽이고 " + says[Pact.CALC] + "번 가운데 "
                + lies[Pact.CALC] + "번");

        // ---- out of time ----
        g = game(5, -1, Game.EASY);
        toMine(g);
        int ticks = 0, at = g.at;
        while (g.at == at && g.phase == GemShare.P_TURN) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean truth = ticks == GemShare.TURN_T && g.choice[0] == BIG && g.claim[0] == BIG;
        toMine(g);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '8', Game.DOWN);
        at = g.at;
        while (g.at == at && g.phase == GemShare.P_TURN) PlayCheck.turn(g);
        ok(truth && g.choice[0] == SMALL && g.cs == GUARD && g.claim[0] == SMALL, "    시간 초과: 내 차례는 " + GemShare.TURN_T
            + "틱 뒤 가리키던 것(큰 패)을 고르고 그대로 말한다. 고른 뒤 말할 것을 정하다 시간이 다 돼도 고른 대로(작은 패) 말한다");

        // ---- the bots ----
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

    static final String PINNED = "어려움 하나와 쉬움 일곱 100판: 1등 59번, 평균 1.76등, 내 보석 평균 9.27개 (자리 평균 5.88개), 800번 가운데 많은 패가 나눈 것 702번, 지킴이가 나눈 것 84번, 지킴이가 없던 것 14번, 줍는 이가 주운 것 168번, 아무도 못 얻은 것 23번, 벌 581번, 성향별 말과 거짓말 의리형 1288번에 0번 계산형 2560번에 85번 눈치형 1320번에 389번 변덕형 1232번에 492번";
}
