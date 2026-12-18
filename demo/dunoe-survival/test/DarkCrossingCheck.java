/*
 * 불 꺼진 사이 (G77): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a promise does, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

public class DarkCrossingCheck {
    static int bad;
    static final int P = DarkCrossing.P, SIDE = DarkCrossing.SIDE, ROUNDS = DarkCrossing.ROUNDS, CAP = 30000, RED = DarkCrossing.RED, GREEN = DarkCrossing.GREEN;
    static final int ALL = Pact.offer(DarkCrossing.ALL, 0, 0), REST = Pact.offer(DarkCrossing.REST, 0, 0);

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A round: seat 0 at level {@code me} (-1 the person), the rest of its side at {@code mine}, the other side at {@code theirs}. {@code muted}: 0 nobody, 1 the person's side, 2 everybody. */
    static DarkCrossing game(long seed, int me, int mine, int theirs, int muted) {
        DarkCrossing g = new DarkCrossing();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) {
            b[i] = i == 0 ? me : i < SIDE ? mine : theirs;
            g.mute[i] = muted == 2 || muted == 1 && i < SIDE;
        }
        g.start(seed, b);
        return g;
    }

    static DarkCrossing game(long seed, int me, int others) {
        return game(seed, me, others, others, 0);
    }

    static DarkCrossing quiet(long seed, int me, int others) {
        return game(seed, me, others, others, 2);
    }

    /** On to {@code phase} with no bot job open. False if the round ended first (or never got there). */
    static boolean to(DarkCrossing g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return !g.busy && g.phase == phase;
    }

    static boolean finish(DarkCrossing g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** A quiet round whose first crossing side is {@code first}, at its first round with the talk over and nothing picked yet. */
    static DarkCrossing fresh(int first, int me) {
        for (int seed = 1; seed <= 400; seed++) {
            DarkCrossing g = quiet(seed, me, Game.NORMAL);
            if (g.first == first && to(g, DarkCrossing.P_INTRO)) return g;
        }
        throw new IllegalStateException("no seed whose first crossing side is " + first);
    }

    /** This round by hand: the seats of {@code cross} (a bit a seat) cross, the others still in stay, and the guard lights {@code lamp}. */
    static void play(DarkCrossing g, int cross, int lamp) {
        for (int s = 0; s < P; s++) if (g.live(s)) g.lay(s, DarkCrossing.in(cross, s));
        g.shine(lamp);
    }

    /** A key as the hub hands it over: 2 4 6 8 5 folded into an action. */
    static void press(DarkCrossing g, char c) {
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(DarkCrossing g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The round as it stands and everything that was decided in it, as text. */
    static String state(DarkCrossing g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.half).append('/').append(g.round).append('/').append(g.reds).append('/').append(g.guard).append('/').append(g.call).append('/').append(g.given).append('/').append(g.winner).append('/')
            .append(g.first).append(':');
        for (int i = 0; i < DarkCrossing.LOG; i++) s.append(g.logCall[i]).append(',').append(g.logCross[i]).append(',').append(g.logGiven[i]).append(' ');
        for (int i = 0; i < P; i++) s.append(g.pts[i]).append('|').append(g.wins[i]).append('|').append(g.pick[i]).append(g.gone[i] ? 'x' : '.').append(' ');
        Pact p = g.pact;
        for (int q = 0; q < p.np; q++) s.append(p.from[q]).append('>').append(p.to[q]).append('=').append(p.state[q]).append('~').append(p.roll[q]).append('~').append(p.offer[q]).append(' ');
        for (int a = 0; a < P; a++) {
            s.append(p.kept[a]).append('k').append(p.broke[a]).append('b');
            for (int b = 0; b < P; b++) s.append(p.trust[a][b]).append(p.grudge[a][b] ? '!' : '.');
        }
        return s.toString();
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '*', '0', '5', '6', '4'};

    /** One loop turn with, one time in three, a key from {@code keys}. */
    static void step(DarkCrossing g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.busy && !g.over) press(g, c);
        if (!g.over) PlayCheck.turn(g);
    }

    static String yn(boolean held) {
        return held ? " [맞음]" : " [어긋남]";
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    // ---- hidden things, changed behind one seat's back ----
    /** Every pick that is in, but seat x's own, is turned round, and with {@code hintToo} the guard's hint is another number. Returns what was there, and in [2][0] how many values changed. */
    static int[][] swap(DarkCrossing g, int x, boolean hintToo) {
        int[][] saved = {(int[]) g.pick.clone(), {g.hint}, {0}};
        for (int s = 0; s < P; s++) {
            if (s == x || g.pick[s] < 0) continue;
            g.pick[s] = 1 - g.pick[s];
            saved[2][0]++;
        }
        if (hintToo && g.phase == DarkCrossing.P_GUARD) {
            g.hint = (g.hint + 2) % (SIDE + 1);
            saved[2][0]++;
        }
        return saved;
    }

    static void restore(DarkCrossing g, int[][] saved) {
        System.arraycopy(saved[0], 0, g.pick, 0, P);
        g.hint = saved[1][0];
    }

    /** By level, for a guard and for a crossing seat: decisions compared, values changed behind its back, decisions that came out different. */
    static final int[][][] seen = new int[3][2][3];

    /** The seat about to decide in the open job decides for every tenth number from the seed, as things are and with the picks turned round behind its back. */
    static void probe(DarkCrossing g) {
        int x = -1;
        if (g.job == DarkCrossing.J_GUARD) x = g.guard;
        else if (g.job == DarkCrossing.J_PICK) for (x = g.jobSeat; x < P && !(g.bot[x] >= 0 && g.live(x)); x++) {}
        if (x < 0 || x >= P) return;
        int kind = g.job == DarkCrossing.J_GUARD ? 0 : 1;
        StringBuffer before = new StringBuffer(), after = new StringBuffer();
        for (int r = 0; r < 100; r += 9) before.append(kind == 0 ? g.guards(x, r) : g.crosses(x, r));
        int[][] saved = swap(g, x, g.level() != Game.EASY);
        for (int r = 0; r < 100; r += 9) after.append(kind == 0 ? g.guards(x, r) : g.crosses(x, r));
        restore(g, saved);
        int[] v = seen[g.bot[x]][kind];
        v[0] += 12;
        v[1] += saved[2][0];
        if (!before.toString().equals(after.toString())) v[2]++;
    }

    // ---- 100 rounds of bots ----
    static int[] run(int me, int mine, int theirs, int muted) {
        return run(me, mine, theirs, muted, 100);
    }

    static int[] run(int me, int mine, int theirs, int muted, int games) {
        int[] v = new int[20];
        for (int seed = 1; seed <= games; seed++) {
            DarkCrossing g = game(seed, me, mine, theirs, muted);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (!g.over) {
                v[19]++;
                continue;
            }
            v[g.winner < 0 ? 2 : g.winner]++;
            v[3] += g.place(0);
            v[4] += g.pts[0];
            v[5] += g.sum(0);
            v[6] += g.sum(1);
            v[7] += ticks;
            for (int i = 0; i < DarkCrossing.LOG; i++) {
                int n = DarkCrossing.bits(g.logCross[i]);
                if (g.logCall[i] == RED) {
                    v[8]++;
                    v[10] += n;
                    if (n == 0) v[9]++;
                } else if (g.logCall[i] == GREEN) {
                    v[11] += n;
                }
            }
            for (int h = 0; h < DarkCrossing.HALVES; h++) if (g.logCall[h * ROUNDS + ROUNDS - 1] == 0) v[12]++;
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) v[13]++;
                if (g.pact.state[p] == Pact.BROKEN) v[14]++;
            }
        }
        return v;
    }

    static String line(int[] v) {
        return "이긴 편 우리 " + v[0] + " 상대 " + v[1] + " 비김 " + v[2] + ", 0번 자리 평균 " + avg(v[3]) + "등 " + avg(v[4]) + "점, 편 합 평균 우리 " + avg(v[5]) + "점 상대 " + avg(v[6]) + "점, 판 길이 평균 " + v[7] / 100 + "틱, 빨강 " + v[8] + "번 (아무도 안 넘은 빨강 "
            + v[9] + "번, 걸린 사람 " + v[10] + "명), 초록에 넘은 성공 " + v[11] + "번, 모두 빠져 일찍 끝난 공격 " + v[12] + "번, 약속 " + v[13] + "건 가운데 깨진 것 " + v[14] + "건" + (v[19] > 0 ? ", 안 끝난 판 " + v[19] : "");
    }

    static String series(int me, int mine, int theirs) {
        String who = me == mine && mine == theirs ? Hub.LEVELS[me] + " 열" : mine == theirs ? Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[mine] + " 아홉" : Hub.LEVELS[mine] + " 다섯(우리) 대 " + Hub.LEVELS[theirs] + " 다섯";
        return who + " 100판: " + line(run(me, mine, theirs, 0));
    }

    // ---- the key list, as ticks ----
    /** keys/g77-dark-crossing.keys without its comments and its first line (the way from the logo to the round, whose last 2 s are the round's first 20 ticks). */
    static final String KEYLIST = "STAR:1 NUM5:1 NUM5:2 HASH:1 HASH:0.8 NUM0:1 NUM0:0.8 "
        + "NUM4:0.8 NUM5:1.5 NUM6:1.5 NUM5:1.5 NUM4:1.5 NUM5:1.5 NUM6:1.5 NUM5:1.5 NUM4:1.5 NUM5:1.5 " + repeat("NUM4:3 NUM6:3 ", 30) + repeat("WAIT:3 ", 20) + "WAIT:3";

    static String repeat(String s, int n) {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }

    /** The key list on disk as one line (comments and the first line dropped): beside the build's test classes (out/test), or under the folder the check is run from. Null if it is in neither place. */
    static String onDisk() {
        try {
            java.io.File f = new java.io.File(new java.io.File(DarkCrossingCheck.class.getProtectionDomain().getCodeSource().getLocation().toURI()), "../../keys/g77-dark-crossing.keys");
            if (!f.isFile()) f = new java.io.File("keys/g77-dark-crossing.keys");
            if (!f.isFile()) return null;
            StringBuffer body = new StringBuffer();
            String[] lines = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8").split("\n");
            int n = 0;
            for (int i = 0; i < lines.length; i++) if (lines[i].length() > 0 && lines[i].charAt(0) != '#' && n++ > 0) body.append(lines[i].trim()).append(' ');
            return body.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    /** Plays the key list into a round: {ticks when it was over (-1 = never), the tick of the last 5, ticks the last screen stood, ticks the list has in all}. */
    static int[] playList(long seed, int level) {
        DarkCrossing g = game(seed, -1, level);
        int ticks = 0, end = -1, lastFire = 0, shown = 0;
        String[] steps = ("WAIT:2 " + KEYLIST).split(" ");
        for (int i = 0; i < steps.length; i++) {
            String name = steps[i].substring(0, steps[i].indexOf(':'));
            int turns = (int) Math.round(Double.parseDouble(steps[i].substring(name.length() + 1)) * 10);
            while (g.busy) PlayCheck.turn(g); // the hub holds a key back while a bot job runs
            if (!g.over) {
                if (name.equals("STAR")) press(g, '*');
                else if (name.equals("HASH")) press(g, '#');
                else if (name.startsWith("NUM")) press(g, name.charAt(3));
                else if (!name.equals("WAIT")) throw new IllegalStateException("a key the check does not know: " + name);
                if (name.equals("NUM5")) lastFire = ticks;
            }
            for (int t = 0; t < turns; t++, ticks++) {
                if (g.over) continue;
                while (g.busy) PlayCheck.turn(g);
                if (g.phase == DarkCrossing.P_REVEAL) shown++;
                PlayCheck.turn(g);
                if (g.over) end = ticks + 1;
            }
        }
        return new int[] {end, lastFire, shown, ticks};
    }

    /** How a round came out: the side that won and every seat's points. */
    static String ends(DarkCrossing g) {
        String s = g.winner + ":";
        for (int i = 0; i < P; i++) s += g.pts[i] + " ";
        return s;
    }

    static String places(DarkCrossing g) {
        String s = "";
        for (int i = 0; i < P; i++) s += (i == SIDE ? " " : "") + g.place(i);
        return s;
    }

    static void points(DarkCrossing g, int[] pts) {
        for (int s = 0; s < P; s++) g.pts[s] = pts[s];
    }

    public static void main(String[] args) throws Exception {
        final int INTRO = DarkCrossing.P_INTRO, PICK = DarkCrossing.P_PICK, GUARD = DarkCrossing.P_GUARD, SHOW = DarkCrossing.P_SHOW, GIVE = DarkCrossing.P_GIVE, RESULT = DarkCrossing.P_RESULT;

        // ---- (1) the four outcomes ----
        DarkCrossing g = fresh(0, Game.NORMAL);
        play(g, 1 << 1 | 1 << 3, RED); // red, and two crossed: they are out, nobody scores
        boolean redCaught = g.gone[1] && g.gone[3] && !g.gone[0] && !g.gone[2] && !g.gone[4] && g.sum(0) == 0 && g.reds == 3 && to(g, RESULT) && g.given < 0 && g.sum(0) == 0;
        g = fresh(0, Game.NORMAL);
        play(g, 0, RED); // red, and nobody crossed: one seat of the crossing side counts as having crossed
        boolean lit = g.sum(0) == 0 && g.reds == 3;
        boolean redNone = lit && to(g, RESULT) && g.given >= 0 && g.given < SIDE && g.pts[g.given] == 1 && g.wins[g.given] == 1 && g.sum(0) == 1 && g.sum(1) == 0 && !g.gone[0] && !g.gone[1] && !g.gone[2] && !g.gone[3] && !g.gone[4];
        int gaveTo = g.given;
        g = fresh(0, Game.NORMAL);
        play(g, 1 << 1 | 1 << 3, GREEN); // green, and two crossed: they score
        boolean greenCross = g.pts[1] == 1 && g.pts[3] == 1 && g.sum(0) == 2 && !g.gone[1] && !g.gone[3] && g.reds == 4 && to(g, RESULT) && g.given < 0 && g.sum(0) == 2;
        g = fresh(0, Game.NORMAL);
        play(g, 0, GREEN); // green, and nobody crossed: nothing
        boolean greenNone = g.sum(0) == 0 && g.reds == 4 && to(g, RESULT) && g.given < 0 && g.sum(0) == 0 && g.sum(1) == 0 && !g.gone[0] && !g.gone[4];
        ok(redCaught && redNone && greenCross && greenNone,
            "(1) 네 갈래: 빨강에 두 자리가 넘었으면 그 둘이 빠지고 점수는 없다" + yn(redCaught) + ". 빨강인데 아무도 안 넘었으면 넘는 편 한 자리(" + gaveTo + "번)가 넘은 것으로 쳐서 1점을 받고 빠지는 사람은 없다" + yn(redNone)
                + ". 초록에 두 자리가 넘었으면 그 둘이 1점씩 받고 빠지지 않는다" + yn(greenCross) + ". 초록이고 아무도 안 넘었으면 점수도 빠진 사람도 없다" + yn(greenNone));
        g = fresh(0, -1);
        play(g, 0, RED);
        boolean asked = to(g, GIVE) && g.time > 0 && g.cur == g.heir();
        int was = g.cur;
        press(g, '6');
        int moved = g.cur;
        press(g, '5');
        boolean mine = asked && moved != was && moved < SIDE && g.given == moved && g.pts[moved] == 1 && g.sum(0) == 1 && g.phase == RESULT;
        g = fresh(0, -1);
        play(g, 0, RED);
        to(g, GIVE);
        int heir = g.heir(), waited = 0;
        while (g.phase == GIVE && waited < 1000) {
            PlayCheck.turn(g);
            waited++;
        }
        boolean byClock = waited == DarkCrossing.GIVE_T && g.given == heir && g.pts[heir] == 1;
        g = fresh(1, -1);
        play(g, 0, RED); // the other side crosses: it gives the point itself
        boolean theirs = to(g, RESULT) && g.given >= SIDE && g.pts[g.given] == 1 && g.sum(1) == 1;
        ok(mine && byClock && theirs, "(1) 「공격 편이 고른 한 명」: 우리 편이 넘는 판이면 내가 4 6 과 5 로 고른다 — 6 으로 " + was + "번에서 " + moved + "번으로 옮겨 5 를 누르면 그 자리가 1점을 받는다. 누르지 않으면 " + waited + "틱 뒤 커서가 있던 자리(성공이 가장 많은 자리)가 받는다. 상대 편이 넘는 판이면 묻지 않고 상대 편 한 자리가 받는다");

        // ---- (2) four reds a half ----
        g = fresh(0, Game.NORMAL);
        String lamps = "", left = "";
        for (int r = 0; r < ROUNDS; r++) { // nobody crosses, and the guard asks for red every time
            if (r > 0 && !to(g, INTRO)) break;
            play(g, 0, RED);
            lamps += g.call == RED ? "빨강 " : "초록 ";
            left += g.reds;
        }
        boolean fifth = lamps.equals("빨강 빨강 빨강 빨강 초록 ") && left.equals("32100") && to(g, RESULT) && g.given < 0;
        g = fresh(0, Game.NORMAL);
        g.reds = 0;
        boolean never = true;
        for (int r = 0; r < 100; r++) never &= !g.guards(g.guard, r);
        play(g, 1 << 2, RED); // a red that is not there: the lamp is green, and the seat that crossed scores
        boolean refused = never && g.call == GREEN && g.reds == 0 && g.pts[2] == 1 && !g.gone[2];
        DarkCrossing h = null;
        for (int seed = 1; seed <= 400 && h == null; seed++) { // the person guards the first round
            DarkCrossing t = quiet(seed, -1, Game.NORMAL);
            if (t.first == 1 && t.firstGuard[0] == 0 && to(t, INTRO)) h = t;
        }
        boolean guarding = to(h, GUARD) && h.time > 0 && h.guard == 0 && h.choice == 1;
        press(h, '4');
        press(h, '5');
        boolean myRed = guarding && h.call == RED && h.reds == 3 && h.phase == SHOW;
        DarkCrossing h2 = null;
        for (int seed = 1; seed <= 400 && h2 == null; seed++) {
            DarkCrossing t = quiet(seed, -1, Game.NORMAL);
            if (t.first == 1 && t.firstGuard[0] == 0 && to(t, INTRO)) h2 = t;
        }
        h2.reds = 0;
        boolean noChoice = true;
        for (int n = 0; n < CAP && h2.phase != SHOW; n++) {
            if (!h2.busy && h2.phase == GUARD && h2.time > 0) noChoice = false;
            if (!h2.busy) press(h2, n % 2 == 0 ? '4' : '5');
            PlayCheck.turn(h2);
        }
        boolean myGreen = noChoice && h2.call == GREEN && h2.reds == 0;
        int halves = 0, over4 = 0, used4 = 0, most = 0;
        for (int seed = 1; seed <= 100; seed++) {
            DarkCrossing t = game(seed, seed % 3, (seed + 1) % 3);
            finish(t);
            for (int hf = 0; hf < DarkCrossing.HALVES; hf++, halves++) {
                int n = 0;
                for (int r = 0; r < ROUNDS; r++) if (t.logCall[hf * ROUNDS + r] == RED) n++;
                if (n > DarkCrossing.REDS) over4++;
                if (n == DarkCrossing.REDS) used4++;
                most = Math.max(most, n);
            }
        }
        ok(DarkCrossing.REDS == 4 && fifth && refused && myRed && myGreen && over4 == 0 && most == 4 && used4 > 0,
            "(2) 빨강 네 번: 다섯 라운드 내리 빨강을 켜려 하면 불은 " + lamps.trim() + "이고 남은 빨강은 " + left + " 이다. 빨강이 0 일 때 켠 빨강은 초록이 되어 넘은 자리가 점수를 받고, 지키는 봇은 어떤 수에서도 빨강을 고르지 않는다. 내가 지킬 때 4 와 5 로 빨강이 켜지고(남은 3), 빨강이 0 이면 고르는 창 없이 초록이다. 봇 100판의 공격 "
                + halves + "번 가운데 빨강이 넷을 넘은 것 " + over4 + "번, 꼭 넷을 쓴 것 " + used4 + "번");

        // ---- (3) the nth success is worth n ----
        g = fresh(0, Game.NORMAL);
        String climb = "";
        for (int r = 0; r < ROUNDS; r++) { // seat 2 crosses under green three times, then is given two reds on nobody
            if (r > 0 && !to(g, INTRO)) break;
            play(g, r < 3 ? 1 << 2 : 0, r < 3 ? GREEN : RED);
            to(g, RESULT);
            climb += g.pts[2] + (r < 3 ? "" : g.given == 2 ? "+" : "?") + " ";
        }
        boolean nth = climb.equals("1 3 6 10+ 15+ ") && g.wins[2] == 5 && g.sum(0) == 15;
        int seats = 0, wrongPts = 0, wrongRound = 0, rounds = 0;
        int[] kinds = new int[4];
        for (int seed = 1; seed <= 60; seed++) {
            DarkCrossing t = game(seed, seed % 3, (seed + 1) % 3);
            finish(t);
            int[] n = new int[P];
            for (int i = 0; i < DarkCrossing.LOG; i++) {
                if (t.logCall[i] == 0) continue;
                rounds++;
                int cross = t.logCross[i];
                kinds[(t.logCall[i] == RED ? 0 : 2) + (cross == 0 ? 1 : 0)]++;
                if ((t.logGiven[i] >= 0) != (t.logCall[i] == RED && cross == 0)) wrongRound++;
                if (t.logGiven[i] >= 0) n[t.logGiven[i]]++;
                for (int s = 0; s < P; s++) if (t.logCall[i] == GREEN && DarkCrossing.in(cross, s)) n[s]++;
            }
            for (int s = 0; s < P; s++, seats++) if (t.wins[s] != n[s] || t.pts[s] != n[s] * (n[s] + 1) / 2) wrongPts++;
        }
        ok(nth && wrongPts == 0 && wrongRound == 0 && kinds[0] > 0 && kinds[1] > 0 && kinds[2] > 0 && kinds[3] > 0,
            "(3) n번째 성공 n점: 한 자리가 초록에 세 번 넘고 빨강에 아무도 안 넘은 두 번을 받으면 점수가 " + climb.trim() + " 로 오른다(+ 는 성공이 가장 많아 받은 것). 봇 60판 " + rounds + "라운드(빨강에 넘음 " + kinds[0] + ", 빨강에 아무도 " + kinds[1] + ", 초록에 넘음 " + kinds[2] + ", 초록에 아무도 "
                + kinds[3] + ")의 기록으로 센 성공 수가 " + seats + "자리 모두 판의 성공 수와 같고 점수는 1 부터 그 수까지의 합이다 (어긋난 자리 " + wrongPts + ", 받은 자리가 갈래와 어긋난 라운드 " + wrongRound + ")");

        // ---- (4) out of the rest of the half ----
        g = fresh(0, Game.NORMAL);
        play(g, 1 << 1 | 1 << 3, RED);
        boolean outNow = !g.live(1) && !g.live(3) && g.live(0) && g.live(2) && g.live(4);
        DarkCrossing x = fresh(0, Game.NORMAL);
        play(x, 1 << 1 | 1 << 3, RED);
        x.give(1); // a seat that is out cannot be given a point: it goes to a seat that is still in
        boolean notGiven = x.given != 1 && x.given != 3 && x.pts[1] == 0 && x.live(x.given);
        int pickedOut = 0, laterRounds = 0, offered = 0;
        int[] buf = new int[Pact.LINES];
        while (to(g, INTRO) && g.half == 0) {
            g.mute[1] = g.mute[2] = false;
            offered += g.offers(1, 2, buf) + g.offers(2, 1, buf);
            if (!"빠짐".equals(g.table.said(1)) || !"빠짐".equals(g.table.said(3))) pickedOut++;
            if (!to(g, SHOW)) break;
            laterRounds++;
            if (g.pick[1] >= 0 || g.pick[3] >= 0 || DarkCrossing.in(g.logCross[g.at()], 1) || DarkCrossing.in(g.logCross[g.at()], 3)) pickedOut++;
        }
        boolean back = g.half == 1 && !g.gone[1] && !g.gone[3] && g.pts[1] == 0 && g.pts[3] == 0;
        g = fresh(0, Game.NORMAL);
        play(g, 31, RED); // all five cross and are caught: no round is left that could change anything
        boolean allOut = to(g, DarkCrossing.P_SWAP) && g.half == 1 && g.round == 0 && g.logCall[1] == 0 && g.logCall[4] == 0 && g.reds == 4 && g.sum(0) == 0;
        boolean second = to(g, INTRO) && g.atk() == 1;
        play(g, 31 << SIDE, RED);
        boolean ends = second && to(g, DarkCrossing.P_REVEAL) && g.logCall[6] == 0;
        ok(outNow && notGiven && laterRounds >= 2 && pickedOut == 0 && offered == 0 && back && allOut && ends,
            "(4) 빠진 사람은 그 판 공격에서 빠진다: 첫 라운드 빨강에 걸린 두 자리는 남은 " + laterRounds + "라운드 동안 고르지 않고(고른 흔적 " + pickedOut + "), 점수를 받을 자리로도 약속 상대로도 뽑히지 않으며 자리 띠에 「빠짐」이 뜬다. 편을 바꾸면 빠진 표시가 걷힌다. 다섯이 한꺼번에 걸리면 남은 라운드 없이 편을 바꾸고, 뒤 판에서 그러면 판이 끝난다");

        // ---- (5) the sums decide, and the places ----
        g = fresh(0, Game.NORMAL);
        points(g, new int[] {5, 0, 0, 0, 0, 2, 2, 1, 1, 0}); // seat 0 has the most points of all, on the side that lost
        g.finish();
        String lost = places(g);
        boolean theyWin = g.winner == 1 && g.sum(0) == 5 && g.sum(1) == 6 && lost.equals("67777 11335") && g.phase == DarkCrossing.P_REVEAL;
        g = fresh(0, Game.NORMAL);
        points(g, new int[] {3, 0, 1, 0, 3, 6, 0, 0, 0, 0});
        g.finish();
        String won = places(g);
        boolean weWin = g.winner == 0 && won.equals("14341 67777") && g.note(1).startsWith("승 0점 ") && g.note(5).startsWith("패 6점 ");
        g = fresh(0, Game.NORMAL);
        points(g, new int[] {3, 0, 1, 0, 2, 6, 0, 0, 0, 0});
        g.finish();
        String level = places(g);
        boolean tie = g.winner < 0 && level.equals("25453 15555") && g.note(5).startsWith("무 6점 ");
        Font font = Font.getDefaultFont();
        int widest = 0;
        g = fresh(0, -1);
        points(g, new int[] {15, 15, 15, 15, 15, 15, 15, 15, 15, 15});
        for (int w = -1; w <= 1; w++) {
            g.winner = w;
            for (int s = 0; s < P; s++) for (int t = 0; t < Pact.TEMPERS.length; t++) {
                g.pact.temper[s] = t;
                widest = Math.max(widest, font.stringWidth(g.note(s)));
            }
        }
        ok(theyWin && weWin && tie && widest <= 84, "(5) 편 합: 합이 5 대 6 이면 혼자 5점을 낸 자리가 있어도 상대 편이 이기고 등수는 이긴 편 안의 점수 순 다음에 진 편 안의 점수 순이다(" + lost + "). 7 대 6 이면 우리 편이 먼저다(" + won + "). 합이 같으면 이긴 편 없이 열 자리가 점수 순이다(" + level
            + "). 결과 카드의 한 줄은 15점까지 가장 넓은 것이 " + widest + "px 로 84px 안이다");

        // ---- information: a bot's decisions with the picks turned round behind its back ----
        for (int seed = 1; seed <= 60; seed++) {
            g = game(seed, seed % 3, seed % 3);
            for (int n = 0; n < CAP && !g.over; n++) {
                if (!g.busy) {
                    PlayCheck.tick(g);
                    continue;
                }
                probe(g);
                if (PlayCheck.think(g)) g.busy = false;
            }
        }
        for (int l = Game.NORMAL; l <= Game.HARD; l++)
            ok(seen[l][0][0] > 1500 && seen[l][0][1] > seen[l][0][0] / 12 && seen[l][0][2] == 0, "정보 구조: 지키는 봇(" + Hub.LEVELS[l] + ")의 판단 입력에 넘는 편의 고르기가 없다 — 봇 20판에서 불을 켤 때마다 그 봇만 빼고 이번 고르기를 모두 뒤집고 기척 수까지 바꿔도 빨강과 초록이 같다 (견준 판단 " + seen[l][0][0] + "번, 바꿔 넣은 값 "
                + seen[l][0][1] + "개, 달라진 판단 " + seen[l][0][2] + ")");
        ok(seen[0][0][0] > 1500 && seen[0][0][1] > seen[0][0][0] / 12 && seen[0][0][2] == 0, "정보 구조: 쉬움의 지키는 봇은 제가 받은 기척만 읽는다 — 기척 수는 그대로 두고 이번 고르기를 모두 뒤집어도(참값이 달라져도) 빨강과 초록이 같다 (견준 판단 " + seen[0][0][0] + "번, 바꿔 넣은 값 " + seen[0][0][1]
            + "개, 달라진 판단 " + seen[0][0][2] + ")");
        int picks = seen[0][1][0] + seen[1][1][0] + seen[2][1][0], flips = seen[0][1][1] + seen[1][1][1] + seen[2][1][1], apartPicks = seen[0][1][2] + seen[1][1][2] + seen[2][1][2];
        ok(picks > 15000 && flips > picks / 12 && apartPicks == 0, "정보 구조: 넘는 봇의 판단 입력에 같은 편의 고르기가 없다 — 봇 60판(세 수준, 약속 있음)에서 고를 때마다 먼저 고른 같은 편 자리들의 고르기를 뒤집어도 그 봇의 고르기가 같다 (견준 판단 " + picks + "번, 바꿔 넣은 값 " + flips + "개, 달라진 판단 " + apartPicks + ")");
        int hintWrong = 0, hints = 0, hintSeen = 0;
        for (int seed = 1; seed <= 40; seed++) { // the hint itself: within one of how many crossed, and read by nobody above 쉬움
            g = game(seed, Game.EASY, Game.EASY);
            while (to(g, SHOW)) {
                int n = DarkCrossing.bits(g.logCross[g.at()]);
                hints++;
                if (g.hint != n) hintSeen++;
                if (Math.abs(g.hint - n) > 1 || g.hint < 0 || g.hint > SIDE) hintWrong++;
                while (g.phase == SHOW && !g.over) PlayCheck.turn(g);
            }
        }
        g = fresh(0, Game.NORMAL);
        boolean deaf = true;
        for (int hint = 0; hint <= SIDE; hint++) {
            g.hint = hint;
            for (int r = 0; r < 100; r++) deaf &= g.guards(g.guard, r) == (r < g.redGuess());
        }
        ok(hintWrong == 0 && hintSeen > hints / 3 && hintSeen < hints && deaf, "정보 구조: 기척 — 쉬움 봇 40판의 라운드 " + hints + "번에서 기척은 늘 넘은 수에서 1 안쪽이고(어긋난 것 " + hintWrong + ") " + hintSeen + "번은 참값과 달랐다. 보통의 지키는 봇은 기척 수를 0 에서 5 까지 바꿔 넣어도 읽지 않는다");
        int endsApart = 0, pairs = 0;
        for (int seed = 1; seed <= 30; seed++, pairs++) { // and the change means something: the same seed played out with the first round's picks turned round ends otherwise
            DarkCrossing a = quiet(seed, Game.NORMAL, Game.NORMAL), b = quiet(seed, Game.NORMAL, Game.NORMAL);
            for (int n = 0; n < CAP && !(b.busy && b.job == DarkCrossing.J_GUARD); n++) {
                if (!b.busy) PlayCheck.tick(b);
                else if (PlayCheck.think(b)) b.busy = false;
            }
            swap(b, b.guard, false);
            finish(a);
            finish(b);
            if (!ends(a).equals(ends(b))) endsApart++;
        }
        ok(endsApart > pairs / 2, "정보 구조: 바꿔 넣은 것은 판에 뜻이 있다 — 같은 시드에서 첫 라운드의 고르기만 뒤집은 채 끝까지 두면 " + pairs + "판 가운데 " + endsApart + "판의 끝(자리마다의 점수와 이긴 편)이 달라진다");

        // ---- information: the person's screen ----
        int shots = 0, apart = 0, movedShots = 0, shown = 0, lamps2 = 0, hintShots = 0, played = 0;
        String where = "";
        for (int seed = 1; seed <= 15; seed++, played++) {
            g = game(seed, -1, seed % 3);
            Random keys = new Random(seed * 31);
            boolean wasLit = false;
            for (int n = 0; n < CAP && !g.over; n++) {
                boolean dark = g.phase <= GUARD, litNow = g.phase == SHOW && g.wait == 1;
                if (dark || litNow) {
                    String shot = painted(g);
                    int[][] saved = swap(g, 0, g.guard != 0);
                    boolean same = painted(g).equals(shot);
                    restore(g, saved);
                    if (dark) {
                        shots++;
                        if (saved[2][0] > 0) movedShots++;
                        if (g.phase == GUARD && g.guard == 0 && g.time > 0 && g.level() == Game.EASY && shot.indexOf("기척: " + g.hint + "명쯤") >= 0) hintShots++;
                        if (!same && apart++ == 0) where = "시드 " + seed + " " + n + "째 걸음";
                    } else if (!wasLit && saved[2][0] > 0) {
                        lamps2++;
                        if (!same) shown++; // the faces that crossed are over the line now
                    }
                }
                wasLit = litNow;
                if (g.busy) { // a painting may fall between two slices of a bot job
                    if (PlayCheck.think(g)) g.busy = false;
                    continue;
                }
                if (keys.nextInt(3) == 0) press(g, KEYS[keys.nextInt(KEYS.length)]);
                if (!g.over && !g.busy) PlayCheck.tick(g);
            }
        }
        ok(apart == 0 && shots > 5000 && movedShots > 500 && hintShots > 0 && shown == lamps2 && lamps2 > 100,
            "정보 구조: 그리기 상태에 숨은 값이 없다 — 내 고르기만 그대로 두고 남의 고르기를 모두 뒤집어도(남이 지킬 때는 기척 수도 바꿔도) 불이 켜지기 전까지 내 화면이 글자와 칠까지 같다(" + played + "판 " + shots + "장, 그 가운데 값이 바뀐 것 " + movedShots + "장, 내가 지켜 기척이 뜬 것 "
                + hintShots + "장). 불이 켜져 얼굴이 금을 건넌 화면 " + lamps2 + "장은 모두 달라진다 (" + shown + "장)" + (apart == 0 ? "" : " — 달라진 곳: " + where));
        int leaks = 0, heard = 0, theirPacts = 0, ourPacts = 0;
        for (int seed = 1; seed <= 40; seed++) { // promises are a side's own: the other side's never reach the person's rumours
            g = game(seed, -1, Game.EASY);
            int prev = 0;
            for (int n = 0; n < CAP && !g.over; n++) {
                PlayCheck.turn(g);
                int now = 0;
                for (int i = 0; i < g.table.rumours(); i++) if (g.table.rumour(i).indexOf("약속") >= 0) now++;
                if (now > prev) {
                    if (g.atk() == 1) leaks += now - prev;
                    else heard += now - prev;
                }
                prev = now;
            }
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] != Pact.KEPT && g.pact.state[p] != Pact.BROKEN) continue;
                if (g.pact.from[p] >= SIDE) theirPacts++;
                else ourPacts++;
            }
        }
        ok(leaks == 0 && theirPacts > 20 && heard > 0, "정보 구조: 약속은 같은 편끼리만 안다 — 40판에서 상대 편 봇끼리 맺어 지켜지거나 깨진 약속 " + theirPacts + "건은 내 소문에 한 줄도 실리지 않았고(실린 것 " + leaks + "줄), 우리 편의 약속 " + ourPacts + "건에서는 " + heard + "줄이 들렸다");

        // ---- promises ----
        int cases = 0, reds = 0;
        String wrong = "";
        for (int seed = 1; seed <= 12; seed++) {
            for (int how = 0; how < 6; how++) { // 0 1 2 「다 같이 넘어요」, 3 4 5 「쉬어요」; kept by 의리형, broken by 변덕형 (a number that breaks), left to 계산형
                g = quiet(seed, Game.NORMAL, Game.NORMAL);
                if (!to(g, INTRO)) continue;
                int a = g.atk() * SIDE + seed % SIDE, b = g.atk() * SIDE + (seed + 1 + how) % SIDE, offer = how < 3 ? ALL : REST, want = how < 3 ? 1 : 0;
                if (a == b) b = g.atk() * SIDE + (seed + 2) % SIDE;
                Pact p = g.pact;
                p.temper[a] = p.temper[b] = Pact.LOYAL;
                p.trust[b][a] = Pact.TRUST_MAX;
                int answer = p.ask(a, b, offer), q = p.last;
                if (how % 3 == 1) {
                    p.temper[b] = Pact.FICKLE;
                    p.roll[q] = 4; // a number that breaks
                } else if (how % 3 == 2) {
                    p.temper[b] = Pact.CALC;
                }
                g.judging = true; // as the game asks it
                boolean keeps = p.keeps(q, b);
                g.judging = false;
                int fond = g.fond(b);
                String w = "";
                if (answer != Pact.YES) w = "의리형 자리가 제안을 받지 않았다";
                else if (!to(g, SHOW)) w = "불이 켜지지 않았다";
                else if (keeps != (how % 3 == 0 || how % 3 == 2 && (fond >= 50) == (want == 1))) w = "지킬지의 판단이 성향과 다르다 (성향 " + how % 3 + ", 지킴 " + keeps + ", 넘고 싶은 정도 " + fond + ")";
                else if (g.pick[a] != want || g.pick[b] != (keeps ? want : 1 - want)) w = "고르기가 약속과 다르다 (건 쪽 " + g.pick[a] + ", 받은 쪽 " + g.pick[b] + ", 약속 " + want + ", 지킴 " + keeps + ")";
                else if (p.state[q] != (keeps ? Pact.KEPT : Pact.BROKEN) || p.trust[a][b] != (keeps ? 1 : -2)) w = "약속의 끝이 다르다 (상태 " + p.state[q] + ", 믿음 " + p.trust[a][b] + ")";
                cases++;
                if (w.length() > 0 && reds++ == 0) wrong = "시드 " + seed + " 경우 " + how + ": " + w;
            }
        }
        ok(cases == 72 && reds == 0, "약속의 뜻: 「이번엔 다 같이 넘어요」와 「이번엔 쉬어요」 — 지키는 봇(의리형)은 약속대로 넘거나 쉬고(지킨 약속, 믿음 +1), 깨기로 한 봇(변덕형, 깨는 수)은 약속과 반대로 간다(깨진 약속, 믿음 -2). 계산형은 제가 넘고 싶은 정도가 약속과 맞을 때만 지킨다 (" + cases + "경우"
            + (reds == 0 ? ", 어긋난 것 0" : ", 어긋난 것 " + reds + ", 첫 경우 " + wrong) + ")");

        // ---- the same seed and the same keys: the same promises with the same outcomes ----
        int same = 0, made = 0, talked = 0, settled = 0;
        for (int seed = 1; seed <= 8; seed++) {
            DarkCrossing a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < CAP && !a.over; n++) {
                if (!a.busy && a.phase == INTRO && a.wait == DarkCrossing.ROUND_T - 3) { // 말 걸기 as a round begins: the first seat, its first line
                    char[] talk = {'*', '5', '5'};
                    for (int k = 0; k < talk.length; k++) {
                        press(a, talk[k]);
                        press(b, talk[k]);
                    }
                }
                step(a, ka);
                step(b, kb);
            }
            boolean eq = a.over && b.over && state(a).equals(state(b));
            for (int p = 0; p < a.pact.np; p++) {
                if (a.pact.from[p] == 0) talked++;
                if (a.pact.state[p] == Pact.KEPT || a.pact.state[p] == Pact.BROKEN) settled++;
            }
            if (eq) same++;
            made += a.pact.np;
        }
        ok(same == 8 && talked > 0 && settled > 0, "같은 시드 같은 키면 약속의 결과가 같다: 여덟 판을 같은 키로 두 번 돌리면 약속 " + made + "건(내가 건 것 " + talked + "건, 지켜지거나 깨진 것 " + settled + "건)의 상대, 종류, 뽑힌 수, 지킴과 깨짐, 믿음과 판의 기록이 모두 같다 (" + same + "/8)");

        // ---- clocks ----
        int longest = 0, ended = 0, myCross = 0, myReds = 0, myGuards = 0;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, Game.NORMAL);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (g.over) ended++;
            longest = Math.max(longest, ticks);
            int mySide = g.first == 0 ? 0 : 1; // the half in which the person's side crosses
            for (int r = 0; r < ROUNDS; r++) {
                if (DarkCrossing.in(g.logCross[mySide * ROUNDS + r], 0)) myCross++;
                int at = (1 - mySide) * ROUNDS + r;
                if (g.logCall[at] != 0 && (g.firstGuard[1 - mySide] + r) % SIDE == 0) {
                    myGuards++;
                    if (g.logCall[at] == RED) myReds++;
                }
            }
        }
        int worst = ROUNDS * (DarkCrossing.ROUND_T + DarkCrossing.HOLD_T + DarkCrossing.PICK_T + DarkCrossing.SHOW_T + DarkCrossing.GIVE_T + DarkCrossing.RESULT_T)
            + ROUNDS * (DarkCrossing.ROUND_T + DarkCrossing.SHOW_T + DarkCrossing.RESULT_T) + DarkCrossing.GUARD_T + DarkCrossing.SWAP_T + DarkCrossing.REVEAL_T;
        ok(ended == 20 && longest <= 3600 && worst <= 3600 && myCross == 0 && myReds == 0 && myGuards > 10, "시간 초과: 아무 키도 누르지 않아도 판이 끝난다 — 고르기는 10초 뒤 켜진 쪽(안 넘는다), 지키기는 8초 뒤 켜진 쪽(초록), 받을 사람은 6초 뒤 커서 자리다. 스무 판에서 내 자리가 넘은 것 " + myCross + "번, 내가 지킨 "
            + myGuards + "라운드의 빨강 " + myReds + "번, 가장 긴 판 " + longest + "틱이고 모든 시계가 다 차는 가장 나쁜 경우도 " + worst + "틱으로 3600틱(6분) 안이다");

        int earliest = DarkCrossing.HALVES * (DarkCrossing.ROUND_T + DarkCrossing.SHOW_T + DarkCrossing.RESULT_T) + DarkCrossing.SWAP_T + DarkCrossing.REVEAL_T;
        int listEnded = 0, lastFire = 0, fastest = CAP, slowest = 0, leastShown = CAP, listTicks = 0;
        for (int seed = 1; seed <= 30; seed++) {
            int[] list = playList(seed == 30 ? 77 : seed, seed % 3);
            if (list[0] > 0) listEnded++;
            lastFire = Math.max(lastFire, list[1]);
            fastest = Math.min(fastest, list[0]);
            slowest = Math.max(slowest, list[0]);
            leastShown = Math.min(leastShown, list[2]);
            listTicks = list[3];
        }
        String disk = onDisk();
        ok(listEnded == 30 && lastFire < earliest && leastShown >= 70 && DarkCrossing.REVEAL_T >= 70 && listTicks >= worst && (disk == null || disk.equals(KEYLIST)),
            "키 목록: keys/g77-dark-crossing.keys 를 틱으로 옮겨 서른 판(세 수준)에 넣으면 예외 없이 모두 끝난다 (가장 이른 판 " + fastest + "틱, 가장 늦은 판 " + slowest + "틱, 목록은 " + listTicks + "틱으로 가장 나쁜 경우 " + worst + "틱보다 길다). 마지막 5 는 " + lastFire
                + "틱째로, 판이 끝날 수 있는 가장 이른 때(" + earliest + "틱)보다 앞이다. 편 합을 밝히는 연출은 " + leastShown + "틱 이어진다" + (disk == null ? " (키 목록 파일은 이 자리에서 못 읽어 박아 둔 사본으로 봤다)" : " (파일이 시험에 박아 둔 사본과 같다)"));

        // ---- determinism ----
        int sameEnds = 0;
        for (int seed = 1; seed <= 6; seed++) {
            DarkCrossing a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 7), kb = new Random(seed * 7);
            for (int n = 0; n < CAP && !a.over; n++) {
                step(a, ka);
                step(b, kb);
            }
            String pa = "", pb = "";
            for (int s = 0; s < P; s++) {
                pa += a.place(s) + a.note(s);
                pb += b.place(s) + b.note(s);
            }
            if (a.over && b.over && state(a).equals(state(b)) && pa.equals(pb) && painted(a).equals(painted(b)) && a.score() == b.score()) sameEnds++;
        }
        ok(sameEnds == 6, "결정론: 같은 시드와 같은 키로 두 번 둔 여섯 판이 끝까지 같다 (기록, 약속, 등수, 마지막 화면 — " + sameEnds + "/6)");

        // ---- the bots ----
        String[] lines = {series(Game.EASY, Game.EASY, Game.EASY), series(Game.NORMAL, Game.NORMAL, Game.NORMAL), series(Game.HARD, Game.HARD, Game.HARD), series(Game.HARD, Game.NORMAL, Game.NORMAL),
            series(Game.NORMAL, Game.HARD, Game.HARD), series(Game.HARD, Game.HARD, Game.NORMAL), series(Game.NORMAL, Game.NORMAL, Game.HARD),
            "약속 있음 대 없음 (보통 열, 같은 시드 100판, 우리 편 다섯): 약속을 쓰는 편 — " + line(run(Game.NORMAL, Game.NORMAL, Game.NORMAL, 0)) + " / 약속을 안 쓰는 편 — " + line(run(Game.NORMAL, Game.NORMAL, Game.NORMAL, 1)),
            "약속 있음 대 없음 (어려움 열, 같은 시드 100판, 우리 편 다섯): 약속을 쓰는 편 — " + line(run(Game.HARD, Game.HARD, Game.HARD, 0)) + " / 약속을 안 쓰는 편 — " + line(run(Game.HARD, Game.HARD, Game.HARD, 1)),
        };
        ok(lines[1].equals(series(Game.NORMAL, Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < lines.length; i++) ok(lines[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + lines[i]);
        int[] hard = run(Game.HARD, Game.NORMAL, Game.NORMAL, 0), normal = run(Game.NORMAL, Game.NORMAL, Game.NORMAL, 0), among = run(Game.NORMAL, Game.HARD, Game.HARD, 0);
        ok(hard[3] < normal[3] && hard[4] > normal[4] && among[3] > normal[3], "    어려움 봇은 보통 봇 아홉 사이에서 보통 봇보다 낫다: 평균 " + avg(hard[3]) + "등 대 " + avg(normal[3]) + "등, 점수 " + avg(hard[4]) + "점 대 " + avg(normal[4]) + "점. 거꾸로 어려움 아홉 사이의 보통 봇은 평균 " + avg(among[3]) + "등이다");
        int[] hard1000 = run(Game.HARD, Game.NORMAL, Game.NORMAL, 0, 1000), normal1000 = run(Game.NORMAL, Game.NORMAL, Game.NORMAL, 0, 1000);
        String thousand = "어려움 봇 평균 " + avg(hard1000[3] / 10) + "등 " + avg(hard1000[4] / 10) + "점, 보통 봇 평균 " + avg(normal1000[3] / 10) + "등 " + avg(normal1000[4] / 10) + "점";
        ok(hard1000[3] < normal1000[3] && thousand.equals(THOUSAND), "    100판의 차는 작아서 같은 자리를 1000판으로도 쟀다: " + thousand);
        int[] teams = run(Game.HARD, Game.HARD, Game.NORMAL, 0);
        ok(teams[0] > teams[1] + 20 && teams[5] > normal[5] && teams[6] < normal[6], "    편으로 붙이면 차가 더 크다: 어려움 다섯은 보통 다섯을 " + teams[0] + " 대 " + teams[1] + "로 이기고, 넘어서 얻는 합이 " + avg(teams[5]) + "점(보통끼리 " + avg(normal[5]) + "점), 지켜서 내주는 합이 " + avg(teams[6]) + "점(보통끼리 " + avg(normal[6]) + "점)이다");
        int[] with = run(Game.NORMAL, Game.NORMAL, Game.NORMAL, 0), without = run(Game.NORMAL, Game.NORMAL, Game.NORMAL, 1), withH = run(Game.HARD, Game.HARD, Game.HARD, 0), withoutH = run(Game.HARD, Game.HARD, Game.HARD, 1);
        System.out.println("     약속 있음 대 없음, 차: 보통 — 이긴 판 " + with[0] + " 대 " + without[0] + ", 0번 자리 평균 " + avg(with[3]) + "등 대 " + avg(without[3]) + "등, 편 합 " + avg(with[5]) + "점 대 " + avg(without[5]) + "점 / 어려움 — 이긴 판 " + withH[0] + " 대 " + withoutH[0] + ", 평균 "
            + avg(withH[3]) + "등 대 " + avg(withoutH[3]) + "등 (봇끼리는 한 판에 약속이 " + avg(with[13]) + "건꼴이다)");
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    static final String THOUSAND = "어려움 봇 평균 4.55등 1.55점, 보통 봇 평균 4.77등 1.38점";
    static final String[] PINNED = {
        "쉬움 열 100판: 이긴 편 우리 47 상대 40 비김 13, 0번 자리 평균 4.24등 0.49점, 편 합 평균 우리 3.05점 상대 2.63점, 판 길이 평균 875틱, 빨강 448번 (아무도 안 넘은 빨강 77번, 걸린 사람 614명), 초록에 넘은 성공 354번, 모두 빠져 일찍 끝난 공격 26번, 약속 469건 가운데 깨진 것 35건",
        "보통 열 100판: 이긴 편 우리 45 상대 50 비김 5, 0번 자리 평균 4.88등 1.13점, 편 합 평균 우리 7.25점 상대 7.71점, 판 길이 평균 907틱, 빨강 507번 (아무도 안 넘은 빨강 221번, 걸린 사람 457명), 초록에 넘은 성공 737번, 모두 빠져 일찍 끝난 공격 5번, 약속 542건 가운데 깨진 것 87건",
        "어려움 열 100판: 이긴 편 우리 53 상대 44 비김 3, 0번 자리 평균 4.56등 1.27점, 편 합 평균 우리 7.28점 상대 7.17점, 판 길이 평균 862틱, 빨강 568번 (아무도 안 넘은 빨강 240번, 걸린 사람 831명), 초록에 넘은 성공 735번, 모두 빠져 일찍 끝난 공격 33번, 약속 441건 가운데 깨진 것 82건",
        "어려움 하나와 보통 아홉 100판: 이긴 편 우리 41 상대 48 비김 11, 0번 자리 평균 4.78등 1.38점, 편 합 평균 우리 6.73점 상대 6.83점, 판 길이 평균 907틱, 빨강 524번 (아무도 안 넘은 빨강 205번, 걸린 사람 524명), 초록에 넘은 성공 685번, 모두 빠져 일찍 끝난 공격 5번, 약속 442건 가운데 깨진 것 83건",
        "보통 하나와 어려움 아홉 100판: 이긴 편 우리 47 상대 49 비김 4, 0번 자리 평균 5.02등 0.98점, 편 합 평균 우리 6.30점 상대 7.21점, 판 길이 평균 864틱, 빨강 564번 (아무도 안 넘은 빨강 226번, 걸린 사람 812명), 초록에 넘은 성공 697번, 모두 빠져 일찍 끝난 공격 36번, 약속 427건 가운데 깨진 것 80건",
        "어려움 다섯(우리) 대 보통 다섯 100판: 이긴 편 우리 63 상대 31 비김 6, 0번 자리 평균 3.95등 1.73점, 편 합 평균 우리 9.07점 상대 5.22점, 판 길이 평균 888틱, 빨강 517번 (아무도 안 넘은 빨강 200번, 걸린 사람 693명), 초록에 넘은 성공 743번, 모두 빠져 일찍 끝난 공격 17번, 약속 448건 가운데 깨진 것 89건",
        "보통 다섯(우리) 대 어려움 다섯 100판: 이긴 편 우리 26 상대 68 비김 6, 0번 자리 평균 5.55등 0.81점, 편 합 평균 우리 4.62점 상대 9.24점, 판 길이 평균 890틱, 빨강 523번 (아무도 안 넘은 빨강 183번, 걸린 사람 710명), 초록에 넘은 성공 732번, 모두 빠져 일찍 끝난 공격 18번, 약속 457건 가운데 깨진 것 79건",
        "약속 있음 대 없음 (보통 열, 같은 시드 100판, 우리 편 다섯): 약속을 쓰는 편 — 이긴 편 우리 45 상대 50 비김 5, 0번 자리 평균 4.88등 1.13점, 편 합 평균 우리 7.25점 상대 7.71점, 판 길이 평균 907틱, 빨강 507번 (아무도 안 넘은 빨강 221번, 걸린 사람 457명), 초록에 넘은 성공 737번, 모두 빠져 일찍 끝난 공격 5번, 약속 542건 가운데 깨진 것 87건 / 약속을 안 쓰는 편 — 이긴 편 우리 37 상대 57 비김 6, 0번 자리 평균 5.29등 1.45점, 편 합 평균 우리 6.92점 상대 8.02점, 판 길이 평균 905틱, 빨강 491번 (아무도 안 넘은 빨강 214번, 걸린 사람 465명), 초록에 넘은 성공 735번, 모두 빠져 일찍 끝난 공격 6번, 약속 267건 가운데 깨진 것 47건",
        "약속 있음 대 없음 (어려움 열, 같은 시드 100판, 우리 편 다섯): 약속을 쓰는 편 — 이긴 편 우리 53 상대 44 비김 3, 0번 자리 평균 4.56등 1.27점, 편 합 평균 우리 7.28점 상대 7.17점, 판 길이 평균 862틱, 빨강 568번 (아무도 안 넘은 빨강 240번, 걸린 사람 831명), 초록에 넘은 성공 735번, 모두 빠져 일찍 끝난 공격 33번, 약속 441건 가운데 깨진 것 82건 / 약속을 안 쓰는 편 — 이긴 편 우리 53 상대 41 비김 6, 0번 자리 평균 4.60등 1.40점, 편 합 평균 우리 7.14점 상대 6.92점, 판 길이 평균 880틱, 빨강 570번 (아무도 안 넘은 빨강 233번, 걸린 사람 812명), 초록에 넘은 성공 721번, 모두 빠져 일찍 끝난 공격 26번, 약속 224건 가운데 깨진 것 41건",
    };
}
