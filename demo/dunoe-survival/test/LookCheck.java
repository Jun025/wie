/*
 * The look (../DESIGN.md, ../src/Ui.java), checked on what is really painted: every screen of the hub and every
 * game, played through by bots and by blind keys, is painted on the build's stub Graphics, which keeps each
 * filled shape and each string. Two things are then held, and a FAIL fails the build:
 *
 * 1. Every colour painted is a name in Ui: a game file that brings its own hex colour fails here.
 * 2. Every string stands out from what is under it: the contrast of its colour against the last shape filled
 *    under it (at three points along the string) is 4.5 : 1 or more. The table printed is every pair seen.
 *
 * Movement is off while this paints, so a screen is what it is once everything has arrived.
 */
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import javax.microedition.lcdui.Graphics;

public class LookCheck {
    static int bad, paints;
    static final int MIN = 450; // 4.5 : 1, in hundredths
    static final Map<Integer, String> NAME = new HashMap<Integer, String>();
    /** "text on floor" -> {ratio in hundredths, times seen}; and where each was first seen. */
    static final Map<String, int[]> PAIRS = new TreeMap<String, int[]>();
    static final Map<String, String> FIRST = new HashMap<String, String>();
    static final Map<String, String> STRAY = new TreeMap<String, String>();

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static double lum(int c) {
        double[] v = {(c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0};
        for (int i = 0; i < 3; i++) v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    /** The contrast of two colours as WCAG has it, in hundredths (2100 = black on white). */
    static int ratio(int a, int b) {
        double x = lum(a), y = lum(b);
        return (int) Math.round((Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05) * 100);
    }

    static boolean holds(int[] f, int px, int py) {
        if (f[0] == 0) return px >= f[2] && px < f[2] + f[4] && py >= f[3] && py < f[3] + f[5];
        if (f[0] == 1) {
            double rx = f[4] / 2.0, ry = f[5] / 2.0, dx = (px + 0.5 - f[2] - rx) / rx, dy = (py + 0.5 - f[3] - ry) / ry;
            return rx > 0 && ry > 0 && dx * dx + dy * dy <= 1;
        }
        if (px < Math.min(f[2], Math.min(f[4], f[6])) || px > Math.max(f[2], Math.max(f[4], f[6])) || py < Math.min(f[3], Math.min(f[5], f[7]))
            || py > Math.max(f[3], Math.max(f[5], f[7]))) return false; // a triangle seen edge-on is a line, and a line has no end
        long d1 = side(px, py, f[2], f[3], f[4], f[5]), d2 = side(px, py, f[4], f[5], f[6], f[7]), d3 = side(px, py, f[6], f[7], f[2], f[3]);
        return !((d1 < 0 || d2 < 0 || d3 < 0) && (d1 > 0 || d2 > 0 || d3 > 0));
    }

    static long side(int px, int py, int ax, int ay, int bx, int by) {
        return (long) (px - bx) * (ay - by) - (long) (ax - bx) * (py - by);
    }

    /** -Dlook="TEXT on ACCENT": prints where that pair is painted (for whoever is chasing a FAIL). */
    static final String LOOK = System.getProperty("look");
    static int looks;

    static void put(int c, String name) {
        if (!NAME.containsKey(c)) NAME.put(c, name);
    }

    static String name(int c) {
        String n = NAME.get(c);
        return n == null ? String.format("#%06X", c) : n;
    }

    /** One painted screen: its colours against Ui, its strings against what is under them. */
    static void read(Graphics g, String where) {
        paints++;
        for (int[] f : g.fills) if (!NAME.containsKey(f[1]) && !STRAY.containsKey(name(f[1]))) STRAY.put(name(f[1]), where + " (채움)");
        for (Object[] t : g.texts) {
            String s = (String) t[0];
            int[] box = (int[]) t[1];
            int fg = (Integer) t[2], under = (Integer) t[3];
            if (s.trim().length() == 0) continue;
            if (!NAME.containsKey(fg) && !STRAY.containsKey(name(fg))) STRAY.put(name(fg), where + " 「" + s + "」");
            for (int k = 1; k <= 3; k++) {
                int px = box[0] + box[2] * k / 4, py = box[1] + box[3] / 2, bg = -1;
                for (int i = under - 1; i >= 0 && bg < 0; i--) if (holds(g.fills.get(i), px, py)) bg = g.fills.get(i)[1];
                if (bg < 0) continue; // off the screen
                String pair = name(fg) + " on " + name(bg);
                if (LOOK != null && pair.equals(LOOK) && looks++ < 12) System.out.println("     " + pair + ": " + where + " 「" + s + "」 글자 상자 " + java.util.Arrays.toString(box));
                int[] seen = PAIRS.get(pair);
                if (seen == null) {
                    PAIRS.put(pair, new int[] {ratio(fg, bg), 1});
                    FIRST.put(pair, where + " 「" + s + "」");
                } else {
                    seen[1]++;
                }
            }
        }
    }

    static void shot(Hub h, String where) {
        Graphics g = new Graphics();
        h.paint(g);
        read(g, where);
    }

    static Hub hub() {
        Hub h = new Hub(null);
        h.motion = 2;
        return h;
    }

    /** A hub on the main menu with {@code item} chosen. */
    static Hub menu(int item) {
        Hub h = hub();
        h.keyPressed('5');
        h.keyPressed('5');
        while (h.items[h.menu] != item) h.keyPressed('8');
        return h;
    }

    public static void main(String[] args) throws Exception {
        for (Field f : Ui.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            // a value two names share goes by the one written first in Ui: BG before INK, TEXT before PAPER
            if (f.getType() == int.class) put(f.getInt(null), f.getName());
            else if (f.getType() == int[].class) for (int i = 0; i < ((int[]) f.get(null)).length; i++) put(((int[]) f.get(null))[i], f.getName() + "[" + i + "]");
        }
        // ---- the hub's screens ----
        Hub h = hub();
        shot(h, "로고");
        h.keyPressed('5');
        shot(h, "타이틀");
        h.keyPressed('5');
        int n = h.games.length;
        for (int i = 0; i < h.items.length; i++, h.keyPressed('8')) shot(h, "메인 메뉴");
        h.resume = new byte[18];
        h.season.day = 3;
        h.keyPressed(-7);
        h.keyPressed(-7); // out to the question and back: the menu is laid out again, with 이어하기
        h = menu(Hub.FREE);
        h.resume = null;
        h.keyPressed('5');
        for (int c = 0; c <= 12; c++) {
            h.cell = c;
            shot(h, "갈래 고르기");
        }
        h.keyPressed('8'); // a kind with no game
        shot(h, "갈래 고르기 알림");
        for (int c = 0; c <= 12; c++) {
            h.cell = c;
            h.keyPressed(-6);
            if (h.state != Hub.GAMES) continue;
            for (int f = 0; f < 3; f++, h.keyPressed('#')) for (int r = 0; r < Math.max(1, h.shown.length); r++, h.keyPressed('8')) shot(h, "게임 목록 " + Hub.tabName(h.tab));
            h.keyPressed('*');
            shot(h, "게임 목록 별표");
            h.keyPressed('0');
            shot(h, "게임 목록 번호로 찾기");
            h.keyPressed('2');
            shot(h, "게임 목록 번호로 찾기");
            h.keyPressed(-7);
        }
        h.keyPressed(-6); // 최근: nothing played yet
        for (int i = 0; i < n; i++) {
            h.pick = i;
            h.state = Hub.LEVEL;
            h.plays[i] = i % 2 * 12;
            h.wins[i] = i % 2 * 5;
            h.best[i] = i % 2 * 37;
            h.fav[i] = i % 3 == 0;
            for (h.row = 0; h.row < 3; h.row++) shot(h, "난이도 " + h.games[i].name());
        }
        h.state = Hub.SCORES;
        for (h.row = 0; h.row < n; h.row++) shot(h, "기록");
        h = menu(Hub.SETUP);
        h.keyPressed('5');
        for (int r = 0; r < 3; r++, h.keyPressed('8')) for (int v = 0; v < 3; v++, h.keyPressed('5')) shot(h, "설정");
        h = menu(Hub.HOWTO);
        h.motion = 2;
        h.keyPressed('5');
        for (int t = 0; t <= n; t++, h.keyPressed('8')) {
            shot(h, "게임 방법 목차");
            h.keyPressed('5');
            for (int p = 0; h.state == Hub.PAGE; p++, h.keyPressed('5')) shot(h, "게임 방법 " + (t == 0 ? "모음" : h.games[t - 1].name()) + " " + (p + 1) + "쪽");
        }
        h = menu(Hub.ABOUT);
        h.keyPressed('5');
        shot(h, "제작자 정보");
        h.keyPressed(-11);
        shot(h, "나가기 확인");
        for (int day = 0; day <= Season.DAYS; day++) {
            for (int stage = 0; stage < 2; stage++) {
                h = hub();
                h.state = Hub.SEASON;
                h.season.day = day;
                h.season.stage = day == Season.DAYS ? 0 : stage;
                h.season.outs = stage;
                h.season.crowns = stage;
                h.season.playing = stage == 1;
                h.resume = stage == 1 ? new byte[18] : null;
                shot(h, "생존 모드 일정표");
            }
        }
        h.state = Hub.ENDING;
        shot(h, "우승 카드");
        for (int day = 0; day <= Season.PASS.length; day++) {
            for (int stage = 0; stage < 2; stage++) {
                h = hub();
                h.state = Hub.SEASON;
                h.season = h.plans[Season.PASSES];
                h.season.day = day;
                h.season.outs = stage * 3;
                h.season.crowns = stage;
                h.season.best = stage * 2;
                h.season.playing = stage == 1;
                h.resume = stage == 1 ? new byte[18] : null;
                shot(h, "생존 모드 열 고개");
            }
        }
        h.state = Hub.ENDING;
        shot(h, "열 고개 끝 카드");
        h = menu(Hub.SURVIVE);
        h.season = h.plans[Season.PASSES];
        shot(h, "메인 메뉴 열 고개");
        h.season.day = 4;
        shot(h, "메인 메뉴 열 고개");
        h.keyPressed('8');
        shot(h, "메인 메뉴 열 고개");
        h.state = Hub.LOADING;
        shot(h, "이어하는 중");

        // ---- every game: bots at every seat to the result card, then the person's seat under blind keys ----
        for (int i = 0; i < n; i++) {
            String name = h.games[i].name();
            int over = 0;
            for (int seed = 1; seed <= 4; seed++) {
                Hub a = hub();
                a.pick = i;
                a.level = seed % 3;
                a.start(2000 + seed);
                int[] bots = new int[a.game.seats()];
                for (int s = 0; s < bots.length; s++) bots[s] = seed % 3;
                a.game.start(2000 + seed, bots);
                for (int t = 0; t < 30000 && a.state == Hub.PLAY; t++) {
                    a.turn();
                    while (a.state == Hub.PLAY && a.game.busy) a.turn(); // a bot's job to its end, as HubCheck.play does: the hub slices one by the clock, and which tick is painted must not hang on that
                    if (t % 9 == 0) shot(a, name);
                }
                if (a.state == Hub.OVER) {
                    over++;
                    for (a.outcome = -1; a.outcome <= Season.SUMMIT; a.outcome++) shot(a, name + " 결과 카드");
                }
                Hub b = hub();
                b.pick = i;
                b.level = seed % 3;
                b.start(3000 + seed);
                Random keys = new Random(seed);
                for (int t = 0; t < 1500 && b.state == Hub.PLAY; t++) {
                    HubCheck.play(b, keys, 1);
                    if (t % 5 == 0) shot(b, name);
                }
                if (b.state == Hub.PLAY) {
                    b.keyPressed(-7);
                    for (int r = 0; r < Hub.PAUSED.length; r++, b.keyPressed('8')) shot(b, name + " 일시정지");
                    b.keyPressed('8');
                    b.keyPressed('8');
                    b.keyPressed('8');
                    b.keyPressed('5');
                    shot(b, name + " 목록으로 확인");
                }
            }
            ok(over > 0, name + ": 봇끼리 결과 카드까지 간 판 " + over + "개를 틱 아홉마다, 키를 눈 감고 누른 판을 다섯 걸음마다 그려 봤다");
        }

        ok(STRAY.isEmpty(), "(1) 그린 색은 모두 Ui 의 이름이다" + (STRAY.isEmpty() ? " (화면 " + paints + "장)" : " — 아닌 색 " + STRAY));
        ArrayList<String> rows = new ArrayList<String>();
        int low = 2100, weak = 0;
        String lowest = "";
        for (Map.Entry<String, int[]> e : PAIRS.entrySet()) {
            int r = e.getValue()[0];
            rows.add(String.format("%5d.%02d  %-34s %7d번  %s", r / 100, r % 100, e.getKey(), e.getValue()[1], r < MIN ? "처음 본 곳: " + FIRST.get(e.getKey()) : ""));
            if (r < low) {
                low = r;
                lowest = e.getKey();
            }
            if (r < MIN) weak++;
        }
        Collections.sort(rows);
        System.out.println("     대비비   글자 색 on 바탕 색                    본 횟수");
        for (String r : rows) System.out.println("     " + r);
        ok(weak == 0, "(2) 글자 색과 바탕 색 " + PAIRS.size() + "쌍 모두 대비 4.5 이상이다 (가장 낮은 쌍 " + lowest + " " + low / 100 + "." + String.format("%02d", low % 100) + ")"
            + (weak == 0 ? "" : " — 못 미친 쌍 " + weak + "개는 위 표의 「처음 본 곳」"));
        if (bad > 0) System.exit(1);
    }
}
