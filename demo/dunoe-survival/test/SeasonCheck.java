/*
 * 생존 모드: the calendar (Season.java) and the hub around it, checked on both. The plan's
 * three rules: (1) the schedule, (2) where being knocked out starts over, (3) saving and
 * coming back. Then 100 seeded seasons of bots whose outcome is pinned.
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
            for (int guard = 0; !g.over && guard < 2000000; guard++) g.turn();
            int day = s.day;
            if (s.result(g.place(0), g.seats(), g.place(1)) == Season.OUT) lost[day]++;
            n++;
        }
        int worst = 1;
        for (int d = 1; d <= Season.DAYS; d++) if (lost[d] > lost[worst]) worst = d;
        return new int[] {n, s.outs, lost[worst] == 0 ? 0 : worst, s.day == 0 ? 1 : 0};
    }

    static String series(int level) {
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
        return Hub.LEVELS[level] + " 봇끼리 100시즌: 60판 안에 우승 " + titles + "번, 시즌마다 평균 " + matches / 100 + "." + matches % 100 / 10 + matches % 10 + "판, 탈락 평균 "
            + outs / 100 + "." + outs % 100 / 10 + outs % 10 + "번, 가장 많이 걸린 날 " + worst + "일";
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
        ok(java.util.Arrays.equals(Season.MAIN, PLAN_MAIN) && java.util.Arrays.equals(Season.JAIL, new int[] {2, 5, 8, 10, 15, 1})
            && java.util.Arrays.equals(Season.FINAL, new int[] {9, 18, 12}), "(1) 일정표의 게임 코드가 기획 표와 같다 (5일 메인만 숨은 낱말 19 대신 잔디 조각 깔기 17): 메인 " + java.util.Arrays.toString(Season.MAIN) + " 감옥 "
            + java.util.Arrays.toString(Season.JAIL) + " 결승 " + java.util.Arrays.toString(Season.FINAL));
        boolean fewer = Season.LEFT[0] == game(20).seats() && Season.LEFT[Season.DAYS - 1] == 2;
        for (int d = 1; d < Season.DAYS; d++) fewer &= Season.LEFT[d] < Season.LEFT[d - 1];
        ok(fewer, "(1) 남은 사람은 날마다 준다: " + java.util.Arrays.toString(Season.LEFT) + " (첫날 16명은 둘 중 하나의 인원, 마지막 날은 둘)");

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
        ok(quiet && walk.equals("20 16 14 7 " + PLAN_MAIN[4] + " 6 9 18") && r1 == Season.WON && r2 == Season.CHAMPION && s.day == 0 && s.crowns == 1 && s.outs == 0,
            "(1) 날마다 1등이면 메인 매치만 여섯 번 하고 결승 두 판에 우승한다: " + walk);

        s = at(1);
        String bands = "";
        for (int p = 1; p <= 16; p++) bands += OUTCOME[at(1).result(p, 16, 2)].charAt(0);
        ok(bands.equals("안안안안안안감감감감감감감감탈탈"), "(1) 첫날 둘 중 하나: 1~6등 안전, 7~14등 감옥, 15~16등 탈락: " + bands);
        s = at(2);
        boolean half = at(2).result(4, 8, 1) == Season.SAFE && at(2).result(5, 8, 1) == Season.TO_JAIL && at(2).result(8, 8, 1) == Season.TO_JAIL
            && at(6).result(2, 5, 1) == Season.SAFE && at(6).result(3, 5, 1) == Season.TO_JAIL;
        ok(half, "(1) 그 밖의 메인 매치: 위쪽 절반은 안전, 나머지는 감옥 (8명이면 4등까지, 5명이면 2등까지), 메인 매치에서 바로 탈락하지는 않는다");
        s = at(2);
        s.result(8, 8, 1);
        boolean jail = s.day == 2 && s.stage == 1 && s.game() == 5;
        s.result(3, 6, 1);
        jail &= s.day == 3 && s.stage == 0 && s.game() == 14;
        ok(jail, "(1) 감옥 매치는 같은 날의 감옥 게임이고, 위쪽 절반에 들면 다음 날 메인 매치로 간다: 2일 꽝 회전판 3등 → " + where(s));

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
            s.result(d == 1 ? 14 : seats, seats, 1); // the lowest place that is not out of 둘 중 하나, last in the others
            same &= s.day == d && s.stage == 1;
            int r = s.result(2, 2, 1);
            same &= r == Season.OUT && s.day == d && s.stage == 0 && s.game() == Season.MAIN[d - 1] && s.outs == 1;
            back += s.day + " ";
        }
        ok(same, "(2) 감옥 매치에서 밀리면 탈락이고 그날 메인 매치부터 다시 한다 (첫날로 돌아가지 않는다): 1~6일에 탈락한 뒤의 날 " + back.trim());
        s = at(1);
        int r = s.result(15, 16, 2);
        ok(r == Season.OUT && s.day == 1 && s.stage == 0 && s.outs == 1, "(2) 둘 중 하나 15등은 감옥 없이 바로 탈락, 첫날 메인 매치부터: " + where(s));
        s = at(7);
        s.result(1, 2, 2);
        s.result(2, 2, 1);
        r = s.result(2, 2, 1);
        ok(r == Season.OUT && s.day == 7 && s.stage == 0 && s.wins == 0 && s.losses == 0 && s.game() == 9 && s.outs == 1,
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
        h.season.day = 3; // 보석 바꿔치기 / 동전 항아리
        h.level = Game.HARD;
        h.startMatch(4242);
        ok(h.state == Hub.PLAY && h.game.id() == 14 && h.season.playing, "(3) 시작하면 그날 메인 매치가 한 판으로 열린다: 3일 " + h.game.name());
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
        int at14 = 0;
        for (int i = 0; i < fresh.games.length; i++) if (fresh.games[i].id() == 14) at14 = i;
        ok(fresh.plays[at14] == 1 && fresh.resume != null && fresh.resume.length == 18 && fresh.season.day == 0 && !fresh.season.playing,
            "(3) 시즌이 없던 형식 1 의 레코드도 읽는다: 기록과 이어하기 판이 남고 시즌은 없음");

        // Knocked out through the hub: 3일 감옥 매치 (동전 항아리) left to the clock until a round ends in the lower half.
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
            there = j.state == Hub.SEASON && j.season.day == 3 && j.season.stage == 0 && j.season.outs == 1 && j.season.game() == 14;
            j.startMatch(seed);
            there &= j.game.id() == 14;
        }
        ok(out && there, "(2) 허브에서도: 3일 감옥 매치를 시계에 맡겨 " + tried + "판째에 탈락, 일정표는 3일 메인 매치(보석 바꿔치기)를 다시 연다");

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

        String line = series(Game.NORMAL);
        ok(line.equals(series(Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100시즌이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.EASY));
        System.out.println("     " + series(Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static boolean quiet = true;

    static void ok2(boolean pass) {
        quiet &= pass;
    }

    /** The plan's table, but for day five: 숨은 낱말 (19) is not in the collection, 잔디 조각 깔기 (17) stands in. */
    static final int[] PLAN_MAIN = {20, 16, 14, 7, 17, 6};
    static final String PINNED = "보통 봇끼리 100시즌: 60판 안에 우승 100번, 시즌마다 평균 17.37판, 탈락 평균 3.11번, 가장 많이 걸린 날 1일";
}
