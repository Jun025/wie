/*
 * How a check runs a game: turn(), tick(), think() and key() here are the game's own, counted. A check that
 * waits on a game in a loop (until it is over, until a phase, until a bot job is done, until the cursor is on a
 * choice) drives it through these, and a game that takes more than CAP steps ends the check with one FAIL line
 * and exit 1. Without the count a rule changed for the worse did not turn a check red: the loop waiting on that
 * rule never ended, and the build only stopped at its job's time limit.
 *
 * A step is a tick, one think() call of a bot job, or a key. The count is per game (the last few a check ran, so
 * two games run side by side are each counted), which makes one cap fit every check: no round is that long.
 * What it does not count: a loop that deals new games without end, a loop inside the game's own code, and a
 * game run through the hub (HubCheck, LookCheck and SeasonCheck call the hub's own turn()).
 *
 * The build runs this file like any check: main() is the count checked on games made for it.
 */
import javax.microedition.lcdui.Graphics;

public class PlayCheck {
    /**
     * The most steps a check may spend on one game. The longest game a check runs takes about a tenth of it (꼬마
     * 장기 between two 어려움 bots, which read a position a think(): 313,973 steps; then 먼저 고르기 경매 196,820;
     * every other check stays under 35,000), and a game that spins reaches it within seconds. longest() is the
     * line a check can print to show how far it is from the cap.
     */
    static final int CAP = 3000000;
    /** The games a check ran last and the steps each has taken. */
    private static final Game[] ran = new Game[4];
    private static final int[] used = new int[4];
    private static int next, cap = CAP;
    /** The most steps one game has taken in this check. */
    static int longest;
    /** Null in a check. main() sets it to read the line a game past the cap ends on, instead of ending on it. */
    private static String[] caught;

    /** The methods below that count: the line a game stopped on names the first caller that is none of these. */
    private static final String COUNTED = " step turn tick think key end ";

    private static final class Stopped extends RuntimeException {
    }

    private static void step(Game g) {
        int i = 0;
        while (i < ran.length && ran[i] != g) i++;
        if (i == ran.length) {
            i = next;
            next = (next + 1) % ran.length;
            ran[i] = g;
            used[i] = 0;
        }
        if (++used[i] > longest) longest = used[i];
        if (used[i] <= cap) return;
        String at = "";
        StackTraceElement[] st = new Throwable().getStackTrace();
        for (int k = 0; k < st.length && at.length() == 0; k++) {
            if (!(st[k].getClassName().equals("PlayCheck") && COUNTED.indexOf(" " + st[k].getMethodName() + " ") >= 0)) at = " (" + st[k].getFileName() + ":" + st[k].getLineNumber() + ")";
        }
        String line = "FAIL 틱 상한: " + g.name() + " 한 판이 " + cap + "걸음(틱, 봇 계산, 키) 안에 끝나지 않았다" + at;
        if (caught != null) {
            caught[0] = line;
            throw new Stopped();
        }
        System.out.println(line);
        System.exit(1);
    }

    /** g.turn(), counted: the bot job to its end (each think() a step), or one tick. */
    static void turn(Game g) {
        if (g.busy) {
            while (!think(g)) {}
            g.busy = false;
        } else {
            tick(g);
        }
    }

    static void tick(Game g) {
        step(g);
        g.tick();
    }

    static boolean think(Game g) {
        step(g);
        return g.think();
    }

    static void key(Game g, int code, int act) {
        step(g);
        g.key(code, act);
    }

    /** On to the end of the round; the turns that took. */
    static int end(Game g) {
        int n = 0;
        for (; !g.over; n++) turn(g);
        return n;
    }

    /** The line a check prints last: how far its longest game was from the cap. */
    static String longest() {
        return "     가장 긴 판 " + longest + "걸음 (상한 " + CAP + "걸음)";
    }

    // ---- the count itself ----
    /** A game for main(): over after {@code ticks} ticks (never, below 0), a bot job of {@code job} think() calls first (never done, below 0). */
    static final class Round extends Game {
        final int ticks, job;
        int ticked, thought, keys, cur;

        Round(int ticks, int job) {
            this.ticks = ticks;
            this.job = job;
        }

        int id() {
            return 0;
        }

        int tags() {
            return tags(CALC, 0, BUNDLE1);
        }

        String name() {
            return "시험용 판";
        }

        int seats() {
            return 2;
        }

        void icon(Graphics g, int cx, int cy) {
        }

        void begin() {
            ticked = thought = keys = cur = 0;
            busy = job != 0;
        }

        void key(int code, int act) {
            keys++;
            if (!over && act == DOWN) cur = (cur + 1) % 12;
        }

        void tick() {
            if (++ticked == ticks) over = true;
        }

        boolean think() {
            return ++thought == job;
        }

        void paint(Graphics g, int top, int w, int bottom) {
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

        String scoreText(int score) {
            return "";
        }

        String[][] help() {
            return new String[0][];
        }
    }

    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static Round round(int ticks, int job) {
        Round g = new Round(ticks, job);
        g.start(1, new int[] {Game.NORMAL, Game.NORMAL});
        return g;
    }

    /** The line a loop over g ends on (null: it came to its own end). {@code how}: 0 turns to the end, 1 a key until the cursor is on a choice it never reaches. */
    static String stopped(Round g, int how) {
        caught = new String[1];
        try {
            if (how == 0) end(g);
            else while (g.cur != 99) key(g, '8', Game.DOWN);
        } catch (Stopped e) {
        }
        String line = caught[0];
        caught = null;
        return line;
    }

    public static void main(String[] args) {
        // ---- counted, a game runs as it does under Game.turn() ----
        boolean alike = true;
        int most = 0;
        for (int seed = 1; seed <= 20; seed++) {
            PairRace a = new PairRace(), b = new PairRace();
            a.start(seed, new int[] {Game.NORMAL, Game.EASY});
            b.start(seed, new int[] {Game.NORMAL, Game.EASY});
            int n = 0;
            for (; !a.over; n++) a.turn();
            alike &= end(b) == n && b.over && a.place(0) == b.place(0) && a.steps[0] == b.steps[0] && a.steps[1] == b.steps[1] && a.slack[0] == b.slack[0] && a.slack[1] == b.slack[1];
            most = Math.max(most, n);
        }
        Round g = round(50, 30), h = round(50, 30);
        int n = 0;
        for (; !g.over; n++) g.turn();
        int m = end(h);
        ok(alike && m == n && n == 51 && h.thought == g.thought && h.ticked == g.ticked && !h.busy,
            "세면서 돌린 판은 Game.turn() 으로 돌린 판과 같다: 그림 짝 달리기 봇 20판의 틱 수와 결과가 같고(가장 긴 판 " + most + "틱), 봇 계산 30번과 50틱짜리 판도 같다");

        // ---- a game that does not end is stopped at the cap, on one line ----
        cap = 1000;
        int was = longest;
        g = round(1000, 0);
        String in = stopped(g, 0);
        g = round(-1, 0);
        String tick = stopped(g, 0);
        boolean ticks = in == null && tick != null && g.ticked == cap;
        g = round(5, -1);
        String job = stopped(g, 0);
        boolean jobs = job != null && g.thought == cap && g.ticked == 0;
        g = round(-1, 0);
        String key = stopped(g, 1);
        boolean keyed = key != null && g.keys == cap;
        String head = "FAIL 틱 상한: 시험용 판 한 판이 1000걸음(틱, 봇 계산, 키) 안에 끝나지 않았다 (PlayCheck.java:";
        ok(ticks && jobs && keyed && tick.startsWith(head) && job.startsWith(head) && key.startsWith(head),
            "끝나지 않는 판은 상한에서 빨강 한 줄로 멈춘다: 상한이 1000걸음일 때 1000틱짜리 판은 끝까지 가고, 안 끝나는 판은 1000틱, 안 끝나는 봇 계산은 think() 1000번, 못 닿는 보기로 가는 키는 1000번에서 멈췄다. 그 줄은 멈춘 시험의 파일과 줄을 적는다");

        // ---- two games run side by side are each counted ----
        g = round(-1, 0);
        h = round(700, 0);
        caught = new String[1];
        int turns = 0;
        try {
            for (;; turns++) {
                turn(g);
                if (!h.over) turn(h);
            }
        } catch (Stopped e) {
        }
        caught = null;
        ok(turns == cap && g.ticked == cap && h.ticked == 700, "나란히 돌리는 두 판은 따로 센다: 700틱에 끝난 판 옆에서 안 끝나는 판이 1000틱에서 멈췄다");
        cap = CAP;
        longest = was;
        if (bad > 0) System.exit(1);
    }
}
