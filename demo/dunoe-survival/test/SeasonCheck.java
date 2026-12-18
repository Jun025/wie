/*
 * 생존 모드: the calendar (Season.java) and the hub around it, checked on both. The plan's
 * three rules: (1) the schedule, (2) where being knocked out starts over, (3) saving and
 * coming back, a season saved under the calendar before this one too. Then 100 seeded seasons
 * of bots whose outcome is pinned. The second calendar, 열 고개, has its own six rules (passes()):
 * the table, the same pass again, the upper half on both sides of its line, the two calendars
 * kept apart, a record of an earlier layout, and no second stage; and how many of 100 bots get
 * over each pass, pinned.
 * Run by the build; a FAIL fails it.
 */
import java.util.Random;

public class SeasonCheck {
    static int bad;
    static final String[] OUTCOME = {"안전", "감옥", "탈락", "승", "패", "무", "우승"};

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static Game game(int id) {
        Game[] all = Games.all();
        for (int i = 0; i < all.length; i++) if (all[i].id() == id) return all[i];
        return null;
    }

    static String name(int id) {
        Game g = game(id);
        return g == null ? "(" + id + " 없음)" : g.name();
    }

    /** A season standing on `day`, at its main match. */
    static Season at(int day) {
        Season s = new Season();
        s.begin();
        s.day = day;
        return s;
    }

    static String where(Season s) {
        return s.day + "일 " + (s.day == Season.DAYS ? "결승 " + s.wins + "승 " + s.losses + "패" : s.stage == 0 ? "메인" : "감옥") + " " + name(s.game());
    }

    static boolean same(Season a, Season b) {
        return a.day == b.day && a.stage == b.stage && a.wins == b.wins && a.losses == b.losses && a.outs == b.outs && a.crowns == b.crowns
            && a.playing == b.playing;
    }

    /** A hub on the season's card: logo, title, main menu, down to 생존 모드, in. */
    static Hub hubOnCard(byte[] record) {
        Hub h = new Hub(null);
        if (record != null) h.unpack(record);
        h.keyPressed('5');
        h.keyPressed('5');
        while (h.items[h.menu] != Hub.SURVIVE) h.keyPressed('8');
        h.keyPressed('5');
        return h;
    }

    /** The round to its end with no key pressed: every clock runs out and plays for the person. */
    static void idle(Hub h) {
        for (int guard = 0; h.state == Hub.PLAY && guard < 2000000; guard++) h.turn();
    }

    /** One season of bots at one level, the person's seat too: {matches played, times out, the day most often lost on, 1 if the title came}. */
    static int[] season(long seed, int level, int most) {
        Season s = new Season();
        s.begin();
        int n = 0;
        int[] lost = new int[Season.DAYS + 1];
        while (s.day > 0 && n < most) {
            Game g = game(s.game());
            int[] bots = new int[g.id() == 10 ? 2 : g.seats()];
            for (int i = 0; i < bots.length; i++) bots[i] = level;
            g.start(seed * 1000 + n, bots);
            for (int guard = 0; !g.over && guard < 2000000; guard++) PlayCheck.turn(g);
            int day = s.day;
            if (s.result(g.place(0), g.seats(), g.place(1)) == Season.OUT) lost[day]++;
            n++;
        }
        for (int d = 1; d <= Season.DAYS; d++) fell[d] += lost[d];
        int worst = 1;
        for (int d = 1; d <= Season.DAYS; d++) if (lost[d] > lost[worst]) worst = d;
        return new int[] {n, s.outs, lost[worst] == 0 ? 0 : worst, s.day == 0 ? 1 : 0};
    }

    /** Times knocked out on each day, over the seasons of the last series(). */
    static int[] fell = new int[Season.DAYS + 1];

    static String series(int level) {
        fell = new int[Season.DAYS + 1];
        int titles = 0, matches = 0, outs = 0;
        int[] hard = new int[Season.DAYS + 1];
        for (int seed = 1; seed <= 100; seed++) {
            int[] r = season(seed, level, 60);
            titles += r[3];
            matches += r[0];
            outs += r[1];
            hard[r[2]]++;
        }
        int worst = 1;
        for (int d = 1; d <= Season.DAYS; d++) if (hard[d] > hard[worst]) worst = d;
        String days = "";
        for (int d = 1; d <= Season.DAYS; d++) days += " " + fell[d];
        return Hub.LEVELS[level] + " 봇끼리 100시즌: 60판 안에 우승 " + titles + "번, 시즌마다 평균 " + matches / 100 + "." + matches % 100 / 10 + matches % 10 + "판, 탈락 평균 "
            + outs / 100 + "." + outs % 100 / 10 + outs % 10 + "번, 가장 많이 걸린 날 " + worst + "일, 날마다 탈락" + days;
    }

    public static void main(String[] args) throws Exception {
        // ---- (1) the schedule ----
        String cal = "";
        boolean exist = true, once = true;
        int[] seen = new int[64];
        for (int d = 1; d < Season.DAYS; d++) {
            cal += d + "일 " + name(Season.MAIN[d - 1]) + " / " + name(Season.JAIL[d - 1]) + ", ";
            exist &= game(Season.MAIN[d - 1]) != null && game(Season.JAIL[d - 1]) != null;
            once &= seen[Season.MAIN[d - 1]]++ == 0 && seen[Season.JAIL[d - 1]]++ == 0;
        }
        cal += "7일 결승";
        for (int i = 0; i < Season.FINAL.length; i++) {
            cal += " " + name(Season.FINAL[i]);
            exist &= game(Season.FINAL[i]) != null && game(Season.FINAL[i]).seats() == 2;
            once &= seen[Season.FINAL[i]]++ == 0;
        }
        ok(exist && once, "(1) 일정표: " + cal + " (모두 목록에 있는 게임이고 한 번씩만 나온다, 결승 셋은 둘이서 하는 게임)");
        ok(java.util.Arrays.equals(Season.MAIN, new int[] {5, 7, 2, 16, 6, 20}) && java.util.Arrays.equals(Season.JAIL, new int[] {8, 18, 19, 15, 9, 10})
            && java.util.Arrays.equals(Season.FINAL, new int[] {1, 12, 11}), "(1) 일정표의 게임 코드: 메인 " + java.util.Arrays.toString(Season.MAIN) + " 감옥 "
            + java.util.Arrays.toString(Season.JAIL) + " 결승 " + java.util.Arrays.toString(Season.FINAL));
        String shared = shared();
        ok(shared.length() == 0, "(1) 앞선 일정표(1.6.0 까지)와 겹치는 곳이 없다: 같은 날 같은 메인 0, 같은 날 같은 감옥 0, 같은 날에 묶인 메인과 감옥 짝 0, 이웃한 날의 순서 0, 결승의 자리와 순서 0"
            + (shared.length() == 0 ? "" : " — 겹침:" + shared));
        boolean apart = true;
        for (int d = 1; d < Season.DAYS; d++) {
            apart &= kind(Season.MAIN[d - 1]) != kind(Season.JAIL[d - 1]);
            if (d > 1) apart &= kind(Season.MAIN[d - 1]) != kind(Season.MAIN[d - 2]);
        }
        apart &= kind(Season.FINAL[0]) != kind(Season.FINAL[1]) && kind(Season.FINAL[1]) != kind(Season.FINAL[2]) && kind(Season.FINAL[0]) != kind(Season.FINAL[2]);
        ok(apart, "(1) 하루의 두 판은 종류가 다르고, 이웃한 날의 메인 매치끼리도, 결승의 세 판끼리도 다르다");
        boolean tables = seen[13] + seen[4] + seen[17] + seen[3] == 0;
        for (int d = 1; d < Season.DAYS; d++) tables &= game(Season.MAIN[d - 1]).seats() >= 5 && game(Season.JAIL[d - 1]).seats() <= 4;
        ok(tables, "(1) 메인 매치는 다섯 이상 앉는 판, 감옥 매치는 넷까지의 판이고, 둘 중 하나가 품은 작은 게임 넷은 일정에 따로 없다");
        boolean fewer = Season.LEFT[0] == 16 && Season.LEFT[Season.DAYS - 1] == 2;
        for (int d = 1; d < Season.DAYS; d++) fewer &= Season.LEFT[d] < Season.LEFT[d - 1];
        ok(fewer, "(1) 남은 사람은 날마다 준다: " + java.util.Arrays.toString(Season.LEFT) + " (첫날 열여섯, 마지막 날은 둘)");

        Season s = new Season();
        s.begin();
        String walk = "";
        for (int d = 1; d < Season.DAYS; d++) {
            walk += s.game() + " ";
            ok2(s.result(1, game(s.game()).seats(), 2) == Season.SAFE);
        }
        walk += s.game() + " ";
        int r1 = s.result(1, 2, 2);
        walk += s.game();
        int r2 = s.result(1, 2, 2);
        ok(quiet && walk.equals("5 7 2 16 6 20 1 12") && r1 == Season.WON && r2 == Season.CHAMPION && s.day == 0 && s.crowns == 1 && s.outs == 0,
            "(1) 날마다 1등이면 메인 매치만 여섯 번 하고 결승 두 판에 우승한다: " + walk);

        String bands = "";
        for (int p = 1; p <= 16; p++) bands += OUTCOME[at(6).result(p, 16, 2)].charAt(0);
        ok(bands.equals("안안안안안안감감감감감감감감탈탈"), "(1) 6일 둘 중 하나: 1~6등 안전, 7~14등 감옥, 15~16등 탈락: " + bands);
        boolean half = at(2).result(4, 8, 1) == Season.SAFE && at(2).result(5, 8, 1) == Season.TO_JAIL && at(2).result(8, 8, 1) == Season.TO_JAIL
            && at(5).result(2, 5, 1) == Season.SAFE && at(5).result(3, 5, 1) == Season.TO_JAIL;
        ok(half, "(1) 그 밖의 메인 매치: 위쪽 절반은 안전, 나머지는 감옥 (8명이면 4등까지, 5명이면 2등까지), 메인 매치에서 바로 탈락하지는 않는다");
        s = at(2);
        s.result(8, 8, 1);
        boolean jail = s.day == 2 && s.stage == 1 && s.game() == 18;
        s.result(1, 2, 2);
        jail &= s.day == 3 && s.stage == 0 && s.game() == 2;
        ok(jail, "(1) 감옥 매치는 같은 날의 감옥 게임이고, 위쪽 절반에 들면 다음 날 메인 매치로 간다: 2일 짝 잇기 1등 → " + where(s));

        s = at(7);
        String fin = name(s.game());
        int a = s.result(1, 2, 2);
        fin += " 승, " + name(s.game());
        int b = s.result(2, 2, 1);
        fin += " 패, " + name(s.game());
        int c = s.result(1, 2, 1);
        fin += " 무, " + name(s.game());
        int d4 = s.result(1, 2, 2);
        ok(a == Season.WON && b == Season.LOST && c == Season.DREW && d4 == Season.CHAMPION && s.day == 0,
            "(1) 결승은 세 게임을 차례로, 두 번 먼저 이기면 우승, 비긴 판은 세지 않고 다음 게임: " + fin + " 승 → 우승");

        // ---- (2) where being knocked out starts over ----
        String back = "";
        boolean same = true;
        for (int d = 1; d < Season.DAYS; d++) {
            s = at(d);
            int seats = game(Season.MAIN[d - 1]).seats();
            s.result(Season.MAIN[d - 1] == 20 ? 14 : seats, seats, 1); // the lowest place that is not out of 둘 중 하나, last in the others
            same &= s.day == d && s.stage == 1;
            int r = s.result(2, 2, 1);
            same &= r == Season.OUT && s.day == d && s.stage == 0 && s.game() == Season.MAIN[d - 1] && s.outs == 1;
            back += s.day + " ";
        }
        ok(same, "(2) 감옥 매치에서 밀리면 탈락이고 그날 메인 매치부터 다시 한다 (첫날로 돌아가지 않는다): 1~6일에 탈락한 뒤의 날 " + back.trim());
        s = at(6);
        int r = s.result(15, 16, 2);
        ok(r == Season.OUT && s.day == 6 && s.stage == 0 && s.outs == 1, "(2) 둘 중 하나 15등은 감옥 없이 바로 탈락, 그날 메인 매치부터: " + where(s));
        s = at(7);
        s.result(1, 2, 2);
        s.result(2, 2, 1);
        r = s.result(2, 2, 1);
        ok(r == Season.OUT && s.day == 7 && s.stage == 0 && s.wins == 0 && s.losses == 0 && s.game() == 1 && s.outs == 1,
            "(2) 결승에서 두 번 지면 탈락이고 7일 첫 게임부터 다시 한다 (앞의 1승은 지워진다): " + where(s));
        s = at(4);
        s.outs = 3;
        s.result(8, 8, 1);
        s.result(2, 2, 1);
        int outs = s.outs;
        s.day = 0;
        s.crowns = 2;
        s.begin();
        ok(outs == 4 && s.outs == 0 && s.crowns == 2 && s.day == 1, "(2) 탈락 횟수는 시즌 동안 쌓이고, 새 시즌은 0번에서 시작한다 (우승 횟수는 남는다)");

        // ---- (3) saving and coming back ----
        Random rnd = new Random(5);
        boolean round = true;
        int states = 0;
        s = new Season();
        s.begin();
        byte[] eight = new byte[Season.BYTES];
        for (int i = 0; i < 4000; i++) {
            if (s.day == 0) s.begin();
            int seats = game(s.game()).seats();
            s.playing = rnd.nextBoolean();
            s.put(eight, 0);
            Season t = new Season();
            t.get(eight, 0);
            round &= same(s, t);
            states++;
            s.result(1 + rnd.nextInt(seats), seats, 1 + rnd.nextInt(2));
        }
        ok(round, "(3) 시즌 여덟 바이트: 아무 결과로 걸은 " + states + "걸음의 상태가 쓰고 읽어도 같다");
        Season t = new Season();
        t.get(new byte[] {9, 0, 0, 0, 0, 3, 1, 0}, 0);
        boolean none = t.day == 0 && !t.playing && t.crowns == 3;
        t.get(new byte[] {3, 5, 0, 0, 0, 0, 0, 0}, 0);
        none &= t.day == 0;
        t.get(new byte[] {7, 0, 2, 0, 0, 0, 0, 0}, 0);
        none &= t.day == 0;
        ok(none, "(3) 일정에 없는 값(9일, 3일의 다섯째 매치, 결승 2승 중)은 시즌 없음으로 읽는다, 우승 횟수는 남긴다");

        // The hub: a match of the season is paused, the record alone brings the season and the round back.
        Hub h = hubOnCard(null);
        boolean card = h.state == Hub.SEASON && h.season.day == 0;
        h.keyPressed('5');
        card &= h.season.day == 1 && h.state == Hub.SEASON;
        ok(card, "(3) 메인 메뉴의 생존 모드는 일정표를 열고, 5 를 누르면 1일에서 새 시즌이 시작된다");
        h.season.day = 3; // 열셋 저울 / 숨은 낱말
        h.level = Game.HARD;
        h.startMatch(4242);
        ok(h.state == Hub.PLAY && h.game.id() == 2 && h.season.playing, "(3) 시작하면 그날 메인 매치가 한 판으로 열린다: 3일 " + h.game.name());
        HubCheck.play(h, new Random(3), 150);
        h.keyPressed(-7);
        byte[] rec = h.pack();
        Hub k = hubOnCard(rec);
        boolean kept = k.state == Hub.SEASON && same(h.season, k.season) && k.season.playing && k.resume != null && k.level == Game.HARD;
        k.keyPressed('5');
        for (int guard = 0; k.state == Hub.LOADING && guard < 1000000; guard++) k.replay();
        String differ = k.state != Hub.PLAY ? "state " + k.state : HubCheck.differ(h.game, k.game);
        ok(kept && differ == null, "(3) 멈춘 매치: 레코드(" + rec.length + "바이트)만으로 연 허브가 같은 날 같은 매치를 들고 있고, 일정표에서 5 로 이어 한 판이 멈춘 판과 같다"
            + (differ == null ? "" : " — 다른 곳: " + differ));
        h.keyPressed(-7); // 계속
        idle(h);
        idle(k);
        Season want = at(3);
        int res = want.result(h.game.place(0), h.game.seats(), h.game.place(1));
        ok(h.state == Hub.OVER && k.state == Hub.OVER && h.outcome == res && k.outcome == res && same(h.season, want) && same(k.season, want),
            "(3) 두 허브 모두 판이 끝나면 내 순위를 일정에 넘긴다: " + h.game.place(0) + "등 → " + OUTCOME[res] + ", " + where(h.season));
        h.overAt = 0; // past the result card's short key lock
        h.keyPressed('5');
        ok(h.state == Hub.SEASON && !h.season.playing && h.resume == null, "(3) 결과 카드의 5 는 다시하기가 아니라 일정표로 간다");

        // A record of layout 1 (before the season): everything in it is kept, and no season is under way.
        byte[] two = h.pack();
        int games = 7 + 9 * two[6];
        byte[] v1 = new byte[games + 18];
        System.arraycopy(two, 0, v1, 0, games);
        v1[0] = v1[games] = v1[games + 1] = 1; // layout 1, then a kept round of game 1 at 보통
        Hub fresh = new Hub(null);
        fresh.unpack(v1);
        int at2 = 0;
        for (int i = 0; i < fresh.games.length; i++) if (fresh.games[i].id() == 2) at2 = i;
        ok(fresh.plays[at2] == 1 && fresh.resume != null && fresh.resume.length == 18 && fresh.season.day == 0 && !fresh.season.playing,
            "(3) 시즌이 없던 형식 1 의 레코드도 읽는다: 기록과 이어하기 판이 남고 시즌은 없음");

        // Knocked out through the hub: 3일 감옥 매치 (숨은 낱말) left to the clock until a round ends in the lower half.
        int tried = 0;
        boolean out = false, there = true;
        for (int seed = 1; seed <= 30 && !out; seed++) {
            Hub j = hubOnCard(null);
            j.keyPressed('5');
            j.season.day = 3;
            j.season.stage = 1;
            j.level = Game.HARD;
            j.startMatch(seed);
            idle(j);
            tried++;
            if (j.outcome != Season.OUT) continue;
            out = true;
            j.overAt = 0;
            j.keyPressed('5');
            there = j.state == Hub.SEASON && j.season.day == 3 && j.season.stage == 0 && j.season.outs == 1 && j.season.game() == 2;
            j.startMatch(seed);
            there &= j.game.id() == 2;
        }
        ok(out && there, "(2) 허브에서도: 3일 감옥 매치를 시계에 맡겨 " + tried + "판째에 탈락, 일정표는 3일 메인 매치(열셋 저울)를 다시 연다");

        // A round of 자유 대전 started over a paused match drops the match, not the day.
        Hub f = hubOnCard(null);
        f.keyPressed('5');
        f.season.day = 2;
        f.startMatch(7);
        f.keyPressed(-7);
        boolean paused = f.season.playing && f.resume != null;
        f.pick = 0;
        f.start(8);
        ok(paused && !f.season.playing && f.season.day == 2 && f.season.stage == 0 && f.outcome < 0, "(3) 멈춘 매치를 두고 자유 대전을 시작하면 그 매치만 버리고 2일은 그대로다");

        // A season saved by the jar before this one (1.6.0): the record holds a day, a stage and maybe a paused match of
        // that calendar's game. Every place such a season can stand on, with the paused match stamped by this version
        // (0 here, the stubs have no manifest) and by another one.
        int stands = 0;
        String broke = "";
        int[][] finals = {{0, 0, 0}, {1, 1, 0}, {1, 0, 1}, {2, 1, 1}};
        for (int d = 1; d <= Season.DAYS; d++) {
            for (int st = 0; st < (d == Season.DAYS ? finals.length : 2); st++) {
                for (int stamp = 0; stamp < 2; stamp++, stands++) {
                    int[] on = d == Season.DAYS ? finals[st] : new int[] {st, 0, 0};
                    try {
                        String got = reopen(d, on[0], on[1], on[2], stamp * 0x160);
                        if (got != null) broke += " [" + d + "일 단계 " + on[0] + (stamp == 0 ? "" : " 다른 버전") + ": " + got + "]";
                    } catch (Throwable e) {
                        broke += " [" + d + "일 단계 " + on[0] + (stamp == 0 ? "" : " 다른 버전") + ": " + e + "]";
                    }
                }
            }
        }
        ok(broke.length() == 0, "(3) 앞선 일정표로 저장한 시즌 " + stands + "가지(1~6일의 메인과 감옥, 결승의 0승 0패, 1승, 1패, 1승 1패, 멈춘 매치는 같은 버전과 다른 버전): 날과 단계와 승패가 그대로 남고, "
            + "앞선 일정의 멈춘 매치는 버려지고, 일정표가 그날의 지금 게임을 열어 끝까지 간다" + broke);

        passes();

        String line = series(Game.NORMAL);
        ok(line.equals(series(Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100시즌이 빌드마다 같다: " + line);
        boolean climb = true;
        for (int d = 1; d < Season.DAYS; d++) climb &= fell[1] <= fell[d] && fell[d] <= fell[Season.DAYS - 1];
        ok(climb && fell[1] < fell[Season.DAYS - 1], "(1) 그 100시즌에서 엿새 가운데 첫날보다 적게 탈락한 날이 없고 6일보다 많이 탈락한 날이 없다 (결승은 따로)");
        System.out.println("     " + series(Game.EASY));
        System.out.println("     " + series(Game.HARD));
        if (bad > 0) System.exit(1);
    }

    // ---- 열 고개, the second calendar ----
    static final String[] PASS_OUTCOME = {"넘음", "다시", "비김", "끝"};

    /** A run of 열 고개 standing on pass `day`. */
    static Season pass(int day) {
        Season s = new Season(Season.PASSES);
        s.begin();
        s.day = day;
        return s;
    }

    static String passName(int r) {
        return r >= Season.OVER_IT && r <= Season.SUMMIT ? PASS_OUTCOME[r - Season.OVER_IT] : "(" + r + ")";
    }

    /** One match of bots at one level for a pass: what the calendar answers. */
    static int passMatch(int day, long seed, int level) {
        Season s = pass(day);
        Game g = game(s.game());
        int[] bots = new int[g.seats()];
        for (int i = 0; i < bots.length; i++) bots[i] = level;
        g.start(seed, bots);
        for (int guard = 0; !g.over && guard < 3000000; guard++) PlayCheck.turn(g);
        return g.over ? s.result(g.place(0), g.seats(), g.place(1)) : -1;
    }

    /** 100 matches of bots at one level on every pass: how many take the first seat over it. */
    static String passRates(int level) {
        String line = Hub.LEVELS[level] + " 봇끼리 고개마다 100판, 첫 자리가 넘은 판(비긴 판):";
        lowestRate = 100;
        for (int d = 1; d <= Season.PASS.length; d++) {
            int over = 0, tied = 0;
            for (int seed = 1; seed <= 100; seed++) {
                int r = passMatch(d, 7000 + 100 * d + seed, level);
                if (r == Season.OVER_IT || r == Season.SUMMIT) over++;
                else if (r == Season.TIED) tied++;
            }
            line += " " + d + "고개 " + over + (tied > 0 ? "(" + tied + ")" : "");
            lowestRate = Math.min(lowestRate, over);
        }
        return line;
    }

    static int lowestRate;

    /** 100 runs of bots through the ten passes: {runs finished within `most` matches, matches, passes played again}. */
    static String passRuns(int level, int most) {
        int done = 0, matches = 0, again = 0, worst = 0;
        for (int seed = 1; seed <= 100; seed++) {
            Season s = pass(1);
            int n = 0;
            while (s.day > 0 && n < most) {
                Game g = game(s.game());
                int[] bots = new int[g.seats()];
                for (int i = 0; i < bots.length; i++) bots[i] = level;
                g.start(seed * 1000 + n, bots);
                for (int guard = 0; !g.over && guard < 3000000; guard++) PlayCheck.turn(g);
                s.result(g.place(0), g.seats(), g.place(1));
                n++;
            }
            if (s.day == 0) done++;
            matches += n;
            again += s.outs;
            worst = Math.max(worst, s.outs);
        }
        return Hub.LEVELS[level] + " 봇끼리 열 고개 100번: " + most + "판 안에 다 넘은 것 " + done + "번, 한 번에 평균 " + matches / 100 + "." + matches % 100 / 10 + matches % 10 + "판, 다시 한 고개 평균 "
            + again / 100 + "." + again % 100 / 10 + again % 10 + "번 (가장 많이 " + worst + "번)";
    }

    static void passes() throws Exception {
        // ---- (1) the table: ten passes, one round each ----
        int[] table = {34, 36, 42, 32, 47, 24, 48, 39, 74, 70};
        boolean exist = true, kinds = true;
        boolean[] kindSeen = new boolean[Game.KINDS.length + 1];
        String cal = "";
        for (int d = 1; d <= Season.PASS.length; d++) {
            Game g = game(Season.PASS[d - 1]);
            exist &= g != null && g.bundle() == Game.BUNDLE2;
            if (g == null) continue;
            kinds &= !kindSeen[g.kind()];
            kindSeen[g.kind()] = true;
            cal += (d == 1 ? "" : ", ") + d + " " + g.name() + "(" + Game.KINDS[g.kind() - 1] + " " + g.seats() + "명)";
        }
        Season s = pass(1);
        String walk = "";
        int rounds = 0, last = -1;
        while (s.day > 0 && rounds < 50) {
            walk += (rounds == 0 ? "" : " ") + s.game();
            last = s.result(1, game(s.game()).seats(), 2);
            rounds++;
        }
        ok(java.util.Arrays.equals(Season.PASS, table) && Season.PASS.length == 10 && new Season(Season.PASSES).days() == 10 && new Season().days() == Season.DAYS && exist && kinds && rounds == 10 && last == Season.SUMMIT
            && walk.equals("34 36 42 32 47 24 48 39 74 70") && s.crowns == 1 && s.outs == 0 && s.best == 1,
            "(열 고개 1) 일정표: " + cal + " — 게임 번호가 " + java.util.Arrays.toString(Season.PASS) + " 이고 모두 둘째 묶음의 게임이며 갈래 열 가지가 하나씩이다. 고개마다 1등이면 딱 열 판에 끝난다: " + walk);

        // ---- (2) not over it: the same pass again, and one more counted ----
        boolean again = true;
        String back = "";
        for (int d = 1; d <= Season.PASS.length; d++) {
            s = pass(d);
            int seats = game(s.game()).seats(), id = s.game();
            int r = s.result(seats, seats, 1);
            again &= r == Season.AGAIN && s.day == d && s.game() == id && s.outs == 1 && s.stage == 0;
            r = s.result(seats, seats, 1);
            again &= r == Season.AGAIN && s.day == d && s.outs == 2;
            back += s.day + " ";
        }
        s = pass(4);
        s.outs = 3;
        s.crowns = 2;
        s.best = 5;
        s.begin();
        ok(again && s.day == 1 && s.outs == 0 && s.crowns == 2 && s.best == 5, "(열 고개 2) 못 넘으면 그 고개를 다시 하고 다시 한 횟수가 1 는다(첫 고개로 돌아가지 않는다): 1 ~ 10고개에서 꼴찌를 두 번 한 뒤의 고개 " + back.trim() + ", 횟수는 2. 새로 시작하면 0번부터이고 다 넘은 횟수와 기록은 남는다");

        // ---- (3) the upper half, both sides of the line ----
        String edges = "";
        boolean half = true;
        int[][] line = {{3, 7, 3, 4}, {5, 5, 2, 3}, {9, 9, 4, 5}, {7, 7, 3, 4}, {10, 9, 4, 5}};
        for (int i = 0; i < line.length; i++) {
            int d = line[i][0], seats = game(Season.PASS[d - 1]).seats();
            int in = pass(d).result(line[i][2], seats, 1), outOf = pass(d).result(line[i][3], seats, 1);
            half &= seats == line[i][1] && (in == Season.OVER_IT || d == 10 && in == Season.SUMMIT) && outOf == Season.AGAIN;
            edges += (i == 0 ? "" : ", ") + d + "고개 " + seats + "자리 " + line[i][2] + "등 " + passName(in) + " " + line[i][3] + "등 " + passName(outOf);
        }
        s = pass(1);
        int won = s.result(1, 2, 2);
        Season lost = pass(1), tied = pass(1);
        int l = lost.result(2, 2, 1), t = tied.result(1, 2, 1);
        half &= won == Season.OVER_IT && s.day == 2 && l == Season.AGAIN && lost.day == 1 && lost.outs == 1 && t == Season.TIED && tied.day == 1 && tied.outs == 0;
        ok(half, "(열 고개 3) 위쪽 절반 경계: " + edges + ". 둘이 겨루는 판은 이기면 넘고 지면 다시(1번), 비기면 그 고개를 다시 하되 횟수는 그대로다");

        // ---- (6) no second stage, no best of three ----
        Random rnd = new Random(11);
        boolean flat = true, bytes = true;
        int[] seen = new int[Season.SUMMIT + 1];
        s = pass(1);
        byte[] eight = new byte[Season.BYTES];
        int steps = 0;
        for (int i = 0; i < 4000; i++, steps++) {
            if (s.day == 0) s.begin();
            int seats = game(s.game()).seats(), d = s.day;
            s.playing = rnd.nextBoolean();
            s.put(eight, 0);
            Season back2 = new Season(Season.PASSES);
            back2.get(eight, 0);
            bytes &= same(s, back2) && back2.best == s.best;
            int r = s.result(1 + rnd.nextInt(seats), seats, 1 + rnd.nextInt(2));
            seen[r]++;
            flat &= s.stage == 0 && s.wins == 0 && s.losses == 0 && r >= Season.OVER_IT && (s.day == d || s.day == d + 1 || s.day == 0 && d == 10);
        }
        Season tenth = pass(10);
        int end = tenth.result(4, 9, 1);
        flat &= end == Season.SUMMIT && tenth.day == 0 && tenth.crowns == 1 && seen[Season.TO_JAIL] + seen[Season.OUT] + seen[Season.WON] + seen[Season.LOST] + seen[Season.DREW] + seen[Season.CHAMPION] + seen[Season.SAFE] == 0;
        Season junk = new Season(Season.PASSES);
        junk.get(new byte[] {11, 0, 0, 0, 0, 3, 1, 2}, 0);
        boolean none = junk.day == 0 && !junk.playing && junk.crowns == 3 && junk.best == 2;
        junk.get(new byte[] {4, 1, 0, 0, 0, 0, 0, 0}, 0);
        none &= junk.day == 0;
        junk.get(new byte[] {4, 0, 1, 0, 0, 0, 0, 0}, 0);
        none &= junk.day == 0;
        ok(flat && bytes && none && seen[Season.OVER_IT] > 500 && seen[Season.AGAIN] > 500 && seen[Season.TIED] > 20 && seen[Season.SUMMIT] > 20,
            "(열 고개 6) «여럿 → 둘» 단계와 세 판 중 둘 먼저가 없다: 아무 결과로 걸은 " + steps + "걸음 내내 단계는 0 이고 승패 칸도 0 이며, 답은 넘음 " + seen[Season.OVER_IT] + " · 다시 " + seen[Season.AGAIN] + " · 비김 " + seen[Season.TIED] + " · 끝 " + seen[Season.SUMMIT]
                + " 넷뿐이다(감옥 · 탈락 · 결승의 답 0). 열째 고개도 한 판에 끝난다. 그 걸음마다 여덟 바이트로 쓰고 읽어도 같고, 일정에 없는 값(11고개 · 단계 1 · 승 1)은 진행 없음으로 읽되 다 넘은 횟수와 기록은 남긴다");

        // ---- (7) the record: the fewest passes played again in a run that was finished ----
        String runs7 = "";
        boolean fewest = true;
        int[][] finished = {{5, 6}, {2, 3}, {9, 3}, {2, 3}, {0, 1}}; // {passes played again in this run, the record after it}
        Season rec7 = new Season(Season.PASSES);
        for (int i = 0; i < finished.length; i++) {
            rec7.begin();
            for (int k = 0; k < finished[i][0]; k++) fewest &= rec7.result(9, 9, 1) == Season.AGAIN; // last of nine, on whatever pass the run stands
            while (rec7.day > 0) rec7.result(1, game(rec7.game()).seats(), 2);
            fewest &= rec7.best == finished[i][1] && rec7.crowns == i + 1;
            rec7.put(eight, 0);
            Season read = new Season(Season.PASSES);
            read.get(eight, 0);
            fewest &= read.best == finished[i][1] && read.crowns == i + 1;
            runs7 += (i == 0 ? "" : " → ") + "다시 " + finished[i][0] + "번(기록 " + (rec7.best - 1) + "번)";
        }
        // the counter stops at 255 and the record is one byte: a run that long is kept as the longest the byte holds, not as none
        Season far = pass(10);
        far.outs = 254;
        boolean capped = far.result(9, 9, 1) == Season.AGAIN && far.outs == 255 && far.result(9, 9, 1) == Season.AGAIN && far.outs == 255;
        capped &= far.result(1, 9, 2) == Season.SUMMIT && far.best == 255;
        far.put(eight, 0);
        Season farRead = new Season(Season.PASSES);
        farRead.get(eight, 0);
        capped &= farRead.best == 255 && (eight[7] & 0xFF) == 255;
        Season edge = pass(10); // one short of that: 254 passes again is 255 in the byte as well, the most it tells apart is 253
        edge.outs = 253;
        capped &= edge.result(1, 9, 2) == Season.SUMMIT && edge.best == 254;
        farRead.begin();
        farRead.outs = 7;
        while (farRead.day > 0) farRead.result(1, game(farRead.game()).seats(), 2);
        capped &= farRead.best == 8; // and a shorter run still takes the record from it
        ok(fewest && capped, "(열 고개 7) 가장 적게 다시 한 기록: 다 넘을 때마다 그 번의 다시 한 횟수와 견주어 적은 쪽이 남는다 — " + runs7 + ". 여덟 바이트로 쓰고 읽어도 같다. 다시 한 횟수는 255 에서 멈추고 기록은 한 바이트라, 255번 다시 하고 다 넘으면 기록 칸은 255(화면에는 254번)로 남아 «기록 없음»(0)이 되지 않으며 더 적게 다시 한 다음 번(7번)이 그 기록을 갈아 치운다");

        // ---- (4) the two calendars do not mix ----
        Hub h = hubOnCard(null);
        h.keyPressed('5'); // a season of seven days
        h.season.day = 3;
        h.season.stage = 1;
        h.season.outs = 2;
        boolean firstOpen = h.season.plan == Season.WEEK && h.state == Hub.SEASON;
        h.keyPressed('8'); // the other calendar
        boolean switched = h.season.plan == Season.PASSES && h.season.day == 0 && h.state == Hub.SEASON;
        h.keyPressed('5'); // a new run
        switched &= h.season.day == 1 && h.plans[Season.WEEK].day == 3;
        h.season.day = 4; // 한 바퀴 철길
        h.level = Game.NORMAL;
        h.startMatch(99);
        boolean match = h.state == Hub.PLAY && h.game.id() == 32 && h.season.playing && !h.plans[Season.WEEK].playing;
        idle(h);
        Season want = pass(4);
        int res = want.result(h.game.place(0), h.game.seats(), h.game.place(1));
        Season week = at(3);
        week.stage = 1;
        week.outs = 2;
        boolean apart = h.state == Hub.OVER && h.outcome == res && same(h.season, want) && same(h.plans[Season.WEEK], week);
        byte[] rec = h.pack();
        Hub k = hubOnCard(rec);
        apart &= rec[0] == 3 && k.season.plan == Season.PASSES && same(k.season, want) && same(k.plans[Season.WEEK], week);
        k.keyPressed('2');
        apart &= k.season.plan == Season.WEEK && same(k.season, week) && k.season.game() == Season.JAIL[2];
        // a paused match of 열 고개, the card of the seven days open: 이어하기 goes back to the match and to its calendar
        Hub p = hubOnCard(null);
        p.keyPressed('8');
        p.keyPressed('5');
        p.startMatch(5);
        HubCheck.play(p, new Random(4), 30);
        p.keyPressed(-7); // paused
        boolean kept = p.resume != null && p.season.playing && p.season.plan == Season.PASSES;
        Hub q = hubOnCard(p.pack()); // the record alone: a hub that comes up with the match kept
        q.keyPressed('2'); // the seven days' card
        kept &= q.season.plan == Season.WEEK && q.plans[Season.PASSES].playing && q.resume != null;
        q.keyPressed(-7); // back to the main menu
        while (q.items[q.menu] != Hub.RESUME) q.keyPressed('2');
        q.keyPressed('5');
        for (int guard = 0; q.state == Hub.LOADING && guard < 1000000; guard++) q.replay();
        kept &= q.state == Hub.PLAY && q.season.plan == Season.PASSES && q.season.playing && q.game.id() == 34;
        // a match of the seven days started over it drops the paused match, not 열 고개's place
        Hub r = hubOnCard(p.pack());
        r.keyPressed('2');
        r.keyPressed('5'); // a new season of seven days
        r.startMatch(8);
        kept &= r.season.plan == Season.WEEK && r.season.playing && !r.plans[Season.PASSES].playing && r.plans[Season.PASSES].day == 1 && r.game.id() == Season.MAIN[0];
        ok(firstOpen && switched && match && apart && kept,
            "(열 고개 4) 두 일정의 진행이 서로 안 섞인다: 일곱 날의 3일 감옥 매치(탈락 2번)에 서 있다가 일정표에서 2 8 로 열 고개를 열어 새로 시작하고 4고개 한 판을 끝내면 열 고개만 움직이고(" + passName(res) + ") 일곱 날은 그대로다. 레코드(" + rec.length
                + "바이트 · 형식 3)를 다시 읽은 허브도 두 진행과 열려 있던 일정이 같다. 멈춘 고개 판은 다른 일정표를 보다가 이어하기를 눌러도 그 고개로 돌아가고, 그 위에 일곱 날의 매치를 시작하면 멈춘 판만 버리고 고개는 그대로다");

        // ---- (5) a record of an earlier layout: the seven days stay ----
        Hub old = hubOnCard(null);
        old.keyPressed('5');
        old.season.day = 5;
        old.season.stage = 1;
        old.season.outs = 4;
        old.season.crowns = 2;
        old.plans[Season.PASSES].begin();
        old.plans[Season.PASSES].day = 7; // this must not be in a layout 2 record
        byte[] v3 = old.pack();
        int gamesEnd = 7 + 9 * v3[6];
        byte[] v2 = HubCheck.cut(v3, gamesEnd + Season.BYTES, Season.BYTES + 1), v1 = HubCheck.cut(v2, gamesEnd, Season.BYTES);
        v2[0] = 2;
        v1[0] = 1;
        Hub two = hubOnCard(v2), one = hubOnCard(v1), three = hubOnCard(v3);
        Season was = at(5);
        was.stage = 1;
        was.outs = 4;
        was.crowns = 2;
        boolean stays = same(two.season, was) && two.season.plan == Season.WEEK && two.plans[Season.PASSES].day == 0 && two.state == Hub.SEASON && one.season.day == 0 && one.plans[Season.PASSES].day == 0
            && same(three.plans[Season.WEEK], was) && three.plans[Season.PASSES].day == 7;
        two.keyPressed('8');
        two.keyPressed('5'); // 열 고개 begun on top of the old record
        byte[] now = two.pack();
        Hub again2 = hubOnCard(now);
        stays &= now[0] == 3 && now.length == v2.length + Season.BYTES + 1 && same(again2.plans[Season.WEEK], was) && again2.plans[Season.PASSES].day == 1 && again2.season.plan == Season.PASSES;
        Hub bad3 = new Hub(null);
        bad3.unpack(new byte[] {4, 1, 1, 0, 1, 1, 0}); // a layout from a later jar: nothing is taken
        bad3.unpack(HubCheck.cut(v3, v3.length - 3, 3)); // layout 3 cut short of its seasons
        stays &= bad3.season.day == 0 && bad3.plans[Season.PASSES].day == 0;
        ok(stays, "(열 고개 5) 옛 형식 레코드에서 첫 일정 진행이 남는다: 형식 2 의 레코드(" + v2.length + "바이트 · 5일 감옥 매치, 탈락 4번, 우승 2번)를 읽으면 일곱 날이 그대로이고 열 고개는 시작 전이다. 형식 1 은 시즌이 없다. 그 위에서 열 고개를 시작해 다시 쓰면 형식 3(" + now.length
            + "바이트)이고 일곱 날의 5일 감옥 매치가 그대로 남는다. 모르는 형식(4)과 잘린 형식 3 은 아무것도 바꾸지 않는다");

        // ---- through the hub: the last pass, and its card ----
        boolean summit = false, card = true;
        int tries = 0, agains = 0;
        for (int seed = 1; seed <= 40 && !summit; seed++, tries++) {
            Hub j = hubOnCard(null);
            j.keyPressed('8');
            j.keyPressed('5');
            j.season.day = 10;
            j.season.outs = 3;
            j.level = Game.EASY;
            j.startMatch(seed);
            card &= j.game.id() == 70;
            idle(j);
            if (j.outcome == Season.AGAIN) {
                agains++;
                j.overAt = 0;
                j.keyPressed('5');
                card &= j.state == Hub.SEASON && j.season.day == 10 && j.season.outs == 4;
                continue;
            }
            if (j.outcome != Season.SUMMIT) continue;
            summit = true;
            j.overAt = 0;
            j.keyPressed('5');
            card &= j.state == Hub.ENDING && j.season.day == 0 && j.season.crowns == 1 && j.season.best == 4 && j.plans[Season.WEEK].crowns == 0;
            j.keyPressed('5');
            card &= j.state == Hub.MENU;
        }
        ok(summit && card && agains > 0, "(열 고개) 허브에서도: 10고개(숫자 탑과 방해꾼)를 시계에 맡겨 " + tries + "판째에 넘으면 끝 카드가 뜨고 다 넘은 횟수 1 · 기록 「다시 3번」이 남는다(일곱 날의 우승 횟수는 그대로 0). 못 넘은 " + agains + "판은 결과 카드의 5 가 일정표로 가고 10고개 그대로에 횟수만 는다");

        String rates = passRates(Game.NORMAL);
        ok(rates.equals(passRates(Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(rates.equals(PASS_RATES) && lowestRate >= 20, "    고개마다 넘는 비율이 빌드마다 같고 20% 아래인 고개가 없다: " + rates);
        String runs = passRuns(Game.NORMAL, 80);
        ok(runs.equals(PASS_RUNS), "    봇 100번이 빌드마다 같다: " + runs);
        System.out.println("     " + passRates(Game.EASY));
        System.out.println("     " + passRates(Game.HARD));
    }

    static final String PASS_RATES = "보통 봇끼리 고개마다 100판, 첫 자리가 넘은 판(비긴 판): 1고개 61 2고개 60 3고개 50 4고개 53 5고개 50 6고개 48 7고개 41 8고개 49(12) 9고개 49 10고개 62";
    static final String PASS_RUNS = "보통 봇끼리 열 고개 100번: 80판 안에 다 넘은 것 100번, 한 번에 평균 20.14판, 다시 한 고개 평균 9.98번 (가장 많이 23번)";

    static boolean quiet = true;

    static void ok2(boolean pass) {
        quiet &= pass;
    }

    /**
     * The calendar up to 1.6.0, which followed the plan's table day for day (day five's main match was 17 in the jar
     * and 19 in the plan). This one is laid out on its own and must not fall back onto that one anywhere.
     */
    static final int[] WAS_MAIN = {20, 16, 14, 7, 17, 6}, WAS_JAIL = {2, 5, 8, 10, 15, 1}, WAS_FINAL = {9, 18, 12};
    static final int WAS_MAIN_5_PLAN = 19;

    /** What a game asks of the person, for telling a day's two games apart: 0 눈치, 1 기억, 2 셈, 3 경매, 4 추리, 5 판. */
    static int kind(int id) {
        return new int[] {-1, 0, 0, 1, 2, 0, 3, 3, 1, 5, 5, 3, 4, 2, 0, 2, 4, 5, 5, 4, 0}[id]; // by id, 1 to 20
    }

    static boolean near(int[] v, int a, int b) {
        for (int i = 1; i < v.length; i++) if (v[i - 1] == a && v[i] == b || v[i - 1] == b && v[i] == a) return true;
        return false;
    }

    /** Every place where today's calendar and the earlier one agree; empty when they share nothing. */
    static String shared() {
        String s = "";
        int[] main = Season.MAIN, jail = Season.JAIL, fin = Season.FINAL;
        for (int d = 0; d < 6; d++) {
            if (main[d] == WAS_MAIN[d] || d == 4 && main[d] == WAS_MAIN_5_PLAN) s += " " + (d + 1) + "일 메인 " + main[d];
            if (jail[d] == WAS_JAIL[d]) s += " " + (d + 1) + "일 감옥 " + jail[d];
            for (int e = 0; e < 6; e++) {
                boolean pair = main[d] == WAS_MAIN[e] || e == 4 && main[d] == WAS_MAIN_5_PLAN, turned = jail[d] == WAS_MAIN[e] || e == 4 && jail[d] == WAS_MAIN_5_PLAN;
                if (pair && jail[d] == WAS_JAIL[e] || turned && main[d] == WAS_JAIL[e]) s += " " + (d + 1) + "일 짝 " + main[d] + "/" + jail[d];
            }
            if (d > 0 && (near(WAS_MAIN, main[d - 1], main[d]) || near(new int[] {7, WAS_MAIN_5_PLAN, 6}, main[d - 1], main[d]))) s += " 메인 순서 " + main[d - 1] + "→" + main[d];
            if (d > 0 && near(WAS_JAIL, jail[d - 1], jail[d])) s += " 감옥 순서 " + jail[d - 1] + "→" + jail[d];
        }
        for (int i = 0; i < 3; i++) {
            if (fin[i] == WAS_FINAL[i]) s += " 결승 " + (i + 1) + "번째 " + fin[i];
            for (int k = 0; k < 3; k++) if (fin[i] == WAS_FINAL[k] && fin[(i + 1) % 3] == WAS_FINAL[(k + 1) % 3]) s += " 결승 순서 " + fin[i] + "→" + fin[(i + 1) % 3];
        }
        return s;
    }

    /**
     * The record the earlier calendar leaves on `day` at `stage` with its match of that moment paused, opened by
     * today's hub: null if the season stands where it stood, the paused match is dropped without a round opening,
     * and the calendar then plays today's game of that day to its end; else what went wrong.
     */
    static String reopen(int day, int stage, int wins, int losses, int stamp) {
        int was = day == Season.DAYS ? WAS_FINAL[stage % 3] : stage == 0 ? WAS_MAIN[day - 1] : WAS_JAIL[day - 1];
        Hub h = hubOnCard(null);
        h.keyPressed('5');
        for (int i = 0; i < h.games.length; i++) if (h.games[i].id() == was) h.pick = i;
        h.start(100 + day);
        HubCheck.play(h, new Random(day), 12);
        h.keyPressed(-7); // paused: the round is kept
        if (h.resume == null) return "앞선 일정의 매치가 멈추기 전에 끝났다";
        h.season.day = day;
        h.season.stage = stage;
        h.season.wins = wins;
        h.season.losses = losses;
        h.season.outs = 2;
        h.season.playing = true;
        byte[] rec = h.pack();
        Arcade.putInt(rec, rec.length - h.resume.length + 2, stamp);
        Season want = new Season();
        want.get(rec, 7 + 9 * rec[6]); // the season of seven days stands right after the games

        Hub k = hubOnCard(rec);
        if (k.state != Hub.SEASON || !same(k.season, want)) return "레코드를 읽은 시즌이 다르다";
        if (k.season.game() == was) return "그날 게임이 앞선 일정과 같다";
        k.keyPressed('5'); // 이어서: the paused match is not this calendar's
        for (int guard = 0; k.state == Hub.LOADING && guard < 1000000; guard++) k.replay();
        want.playing = false;
        if (k.state != Hub.MENU || k.resume != null || !same(k.season, want)) return "멈춘 매치를 버린 뒤가 다르다 (state " + k.state + ")";
        Hub again = hubOnCard(k.pack());
        if (again.state != Hub.SEASON || !same(again.season, want) || again.resume != null) return "버린 뒤의 레코드가 다르다";
        again.startMatch(200 + day);
        if (again.state != Hub.PLAY || again.game.id() != want.game()) return "그날의 지금 게임이 열리지 않는다";
        idle(again);
        want.result(again.game.place(0), again.game.seats(), again.game.place(1));
        return again.state == Hub.OVER && again.outcome >= 0 && same(again.season, want) ? null : "판이 끝난 뒤의 시즌이 다르다";
    }

    static final String PINNED = "보통 봇끼리 100시즌: 60판 안에 우승 100번, 시즌마다 평균 18.31판, 탈락 평균 3.34번, 가장 많이 걸린 날 7일, 날마다 탈락 21 21 30 46 39 67 110";
}
