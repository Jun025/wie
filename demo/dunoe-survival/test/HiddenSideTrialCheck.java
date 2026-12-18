/*
 * 숨은 편 재판 (G69): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a promise does, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class HiddenSideTrialCheck {
    static int bad;
    static final int P = HiddenSideTrial.P, CAP = 30000, Z = HiddenSideTrial.CITIZEN, C = HiddenSideTrial.CULPRIT;
    static final int PICK = Pact.offer(HiddenSideTrial.PICK, 0, 0), VOTE = Pact.offer(HiddenSideTrial.VOTE, 0, 0);

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static HiddenSideTrial game(long seed, int me, int others, boolean muted, int culprits) {
        HiddenSideTrial g = new HiddenSideTrial();
        g.culprits = culprits;
        int[] b = new int[P];
        for (int i = 0; i < P; i++) {
            b[i] = i == 0 ? me : others;
            g.mute[i] = muted;
        }
        g.start(seed, b);
        return g;
    }

    static HiddenSideTrial game(long seed, int me, int others) {
        return game(seed, me, others, false, HiddenSideTrial.CULPRITS);
    }

    static HiddenSideTrial quiet(long seed, int me, int others) {
        return game(seed, me, others, true, HiddenSideTrial.CULPRITS);
    }

    /** On to {@code phase} with no bot job open. False if the round ended first (or never got there). */
    static boolean to(HiddenSideTrial g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return !g.busy && g.phase == phase;
    }

    static boolean finish(HiddenSideTrial g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** A key as the hub hands it over: 2 4 6 8 5 folded into an action, S the left soft key (heard only while the game labels it). */
    static void press(HiddenSideTrial g, char c) {
        if (c == 'S') {
            if (g.soft() != null) PlayCheck.key(g, 0, Game.SOFT);
            return;
        }
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(HiddenSideTrial g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The round as it stands and everything that was decided in it, as text. */
    static String state(HiddenSideTrial g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.round).append('/').append(g.tries).append('/').append(g.judge).append('/').append(g.panel).append('/').append(g.yes).append('/').append(g.guilty).append('/').append(g.cleared).append('/')
            .append(g.named).append('/').append(g.winner).append(':');
        for (int i = 0; i < g.nlog; i++) s.append(g.logJudge[i]).append(',').append(g.logPanel[i]).append(',').append(g.logYes[i]).append(' ');
        for (int r = 0; r < HiddenSideTrial.ROUNDS; r++) s.append(g.trialPanel[r]).append('|').append(g.castNo[r]).append('|').append(g.verdict[r]).append(' ');
        Pact p = g.pact;
        for (int q = 0; q < p.np; q++) s.append(p.from[q]).append('>').append(p.to[q]).append('=').append(p.state[q]).append('~').append(p.roll[q]).append('~').append(p.offer[q]).append(' ');
        for (int a = 0; a < P; a++) {
            s.append(p.kept[a]).append('k').append(p.broke[a]).append('b');
            for (int b = 0; b < P; b++) s.append(p.trust[a][b]).append(p.grudge[a][b] ? '!' : '.');
        }
        return s.toString();
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '*', '0', '5', '6', 'S'};

    /** One loop turn with, one time in three, a key from {@code keys}. */
    static void step(HiddenSideTrial g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.busy && !g.over) press(g, c);
        if (!g.over) PlayCheck.turn(g);
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static String sides(HiddenSideTrial g) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < P; i++) s.append(g.side[i] == C ? (i == g.chief[C] ? 'B' : 'b') : i == g.chief[Z] ? 'S' : 's');
        return s.toString();
    }

    // ---- hidden things, moved behind one seat's back ----
    /**
     * Sides, chiefs and who handed in 「없다」 are changed so that seat x still knows exactly what it knew. A plain
     * citizen knows nothing: every other seat's side (and chief's badge) goes to the next other seat. A culprit knows
     * the sides: only the chiefs move, the citizens' to another citizen, the culprits' (if it is not x) to another
     * culprit. The citizens' chief knows every culprit but their chief: that one changes places with a plain citizen.
     * Returns what was there, and in [3][0] how many values changed.
     */
    static int[][] swap(HiddenSideTrial g, int x) {
        int[][] saved = {(int[]) g.side.clone(), (int[]) g.chief.clone(), (int[]) g.castNo.clone(), {0}};
        int[] side = saved[0], chief = saved[1];
        if (side[x] == Z && chief[Z] != x) {
            int prev = -1, firstOther = -1;
            for (int s = 0; s < P; s++) if (s != x) {
                if (firstOther < 0) firstOther = s;
                prev = s; // ends as the last other seat
            }
            for (int s = 0, from = prev; s < P; s++) {
                if (s == x) continue;
                g.side[s] = side[from];
                for (int t = 0; t < 2; t++) if (chief[t] == from) g.chief[t] = s;
                from = s;
            }
        } else if (side[x] == C) {
            for (int k = 1; k < P; k++) {
                int s = (chief[Z] + k) % P;
                if (side[s] != Z) continue;
                g.chief[Z] = s;
                break;
            }
            for (int k = 1; k < P && chief[C] != x; k++) {
                int s = (chief[C] + k) % P;
                if (side[s] != C || s == x) continue;
                g.chief[C] = s;
                break;
            }
        } else {
            for (int s = 0; s < P; s++) {
                if (s == x || side[s] != Z) continue;
                g.side[chief[C]] = Z;
                g.side[s] = C;
                g.chief[C] = s;
                break;
            }
        }
        for (int r = 0; r < HiddenSideTrial.ROUNDS; r++) { // who said 「없다」: to the next seat of the panel that is not x
            int mask = 0, prev = -1;
            for (int s = 0; s < P; s++) if (s != x && HiddenSideTrial.in(g.trialPanel[r], s)) prev = s;
            for (int s = 0; s < P && prev >= 0; s++) {
                if (s == x || !HiddenSideTrial.in(g.trialPanel[r], s)) continue;
                if (HiddenSideTrial.in(saved[2][r], prev)) mask |= 1 << s;
                prev = s;
            }
            g.castNo[r] = mask | saved[2][r] & 1 << x;
        }
        int[] knew = (int[]) g.know[x].clone();
        g.learn();
        for (int s = 0; s < P; s++) {
            if (g.side[s] != side[s]) saved[3][0]++;
            if (g.know[x][s] != knew[s]) saved[3][0] = -1000000; // the check itself is wrong then
        }
        for (int t = 0; t < 2; t++) if (g.chief[t] != chief[t]) saved[3][0]++;
        for (int r = 0; r < HiddenSideTrial.ROUNDS; r++) if (g.castNo[r] != saved[2][r]) saved[3][0]++;
        return saved;
    }

    static void restore(HiddenSideTrial g, int[][] saved) {
        System.arraycopy(saved[0], 0, g.side, 0, P);
        System.arraycopy(saved[1], 0, g.chief, 0, 2);
        System.arraycopy(saved[2], 0, g.castNo, 0, HiddenSideTrial.ROUNDS);
        g.learn();
    }

    /** What seat x would do in the job that is open, for three numbers from the seed, as text. */
    static String decide(HiddenSideTrial g, int x) {
        int[] rs = {7, 43, 91};
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < rs.length; i++) {
            int r = rs[i];
            if (g.job == HiddenSideTrial.J_PICK) s.append(g.pickPanel(x, r * 9, 0));
            else if (g.job == HiddenSideTrial.J_VOTE) s.append(g.approves(x, r));
            else if (g.job == HiddenSideTrial.J_CAST) s.append(g.casts(x, r));
            else s.append(g.guess(x, r));
            s.append(' ');
        }
        return s.toString();
    }

    /** By what seat x is (0 a plain citizen, 1 a culprit, 2 the citizens' chief): decisions compared, values changed behind its back, decisions that came out different. */
    static final int[][] seen = new int[3][3];

    /** The seat about to decide in the open job decides twice: as things are, and with the hidden things moved behind its back. */
    static void probe(HiddenSideTrial g) {
        int x = -1;
        if (g.job == HiddenSideTrial.J_PICK) x = g.judge;
        else if (g.job == HiddenSideTrial.J_VOTE) x = g.jobSeat;
        else if (g.job == HiddenSideTrial.J_CAST) for (x = g.jobSeat; x < P && !HiddenSideTrial.in(g.panel, x); x++) {}
        else if (g.job == HiddenSideTrial.J_NAME) x = g.namer;
        if (x < 0 || x >= P) return;
        int role = g.side[x] == C ? 1 : x == g.chief[Z] ? 2 : 0;
        String before = decide(g, x);
        int[][] saved = swap(g, x);
        String after = decide(g, x);
        restore(g, saved);
        seen[role][0] += 3;
        seen[role][1] += saved[3][0];
        if (!before.equals(after)) seen[role][2]++;
    }

    // ---- 100 rounds of bots ----
    static int[] run(int me, int others, boolean muted, int culprits) {
        int[] v = new int[16];
        for (int seed = 1; seed <= 100; seed++) {
            HiddenSideTrial g = game(seed, me, others, false, culprits);
            g.mute[0] = muted;
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (!g.over) {
                v[15]++;
                continue;
            }
            int ahead = g.guilty == HiddenSideTrial.NEED ? Z : C;
            v[ahead]++;
            if (g.flipped) v[2 + ahead]++;
            v[4 + g.winner]++;
            v[6] += g.place(0);
            if (g.side[0] == g.winner) v[7]++;
            v[8] += ticks;
            v[9] += g.nlog;
            v[10] += g.round + 1;
            for (int i = 0; i < g.nlog; i++) if (g.logYes[i] < 0) v[11]++;
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) v[12]++;
                if (g.pact.state[p] == Pact.BROKEN) v[13]++;
            }
        }
        return v;
    }

    static String line(int[] v) {
        return "재판에서 앞선 편 시민 " + v[0] + " 범인 " + v[1] + ", 뒤집힌 판 " + (v[2] + v[3]) + " (범인 우두머리가 " + v[2] + ", 시민 우두머리가 " + v[3] + "), 이긴 편 시민 " + v[4] + " 범인 " + v[5] + ", 0번 자리 평균 " + avg(v[6]) + "등 이긴 판 "
            + v[7] + ", 판 길이 평균 " + avg(v[10]) + "라운드 " + v[8] / 100 + "틱, 고른 판정단 " + v[9] + " (묻지 않고 열린 것 " + v[11] + "), 약속 " + v[12] + "건 가운데 깨진 것 " + v[13] + "건" + (v[15] > 0 ? ", 안 끝난 판 " + v[15] : "");
    }

    static String series(int me, int others) {
        return (me == others ? Hub.LEVELS[me] + " 열" : Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 아홉") + " 100판: " + line(run(me, others, false, HiddenSideTrial.CULPRITS));
    }

    // ---- the key list, as ticks ----
    /** keys/g69-hidden-side-trial.keys without its comments and its first line (the way from the logo to the round, whose last 2 s are the round's first 20 ticks). */
    static final String KEYLIST = "STAR:1 NUM5:1 NUM5:2.5 HASH:1.5 HASH:1 NUM0:1.5 NUM0:1 "
        + "NUM6:0.8 NUM5:1 RIGHT:0.6 NUM5:0.8 DOWN:0.6 NUM5:1 NUM4:0.8 NUM5:1.4 NUM6:0.8 NUM5:1 NUM4:0.8 NUM5:1.4 NUM6:0.8 NUM5:1 NUM4:0.8 NUM5:1.4 "
        + "NUM4:1.5 NUM6:1.5 HASH:1.5 HASH:1.5 " + waits(106) + "WAIT:3";

    static String waits(int n) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < n; i++) s.append("WAIT:3 ");
        return s.toString();
    }

    /** Plays the key list into a round: {ticks when it was over (-1 = never), the tick of the last 5, ticks the last screen stood, 1 if the list on disk is this one (-1 if it is not there to read)}. */
    static int[] playList(long seed) throws Exception {
        HiddenSideTrial g = game(seed, -1, Game.NORMAL);
        int ticks = 0, end = -1, lastFire = 0, shown = 0;
        String[] steps = ("WAIT:2 " + KEYLIST).split(" ");
        for (int i = 0; i < steps.length; i++) {
            String name = steps[i].substring(0, steps[i].indexOf(':'));
            int turns = (int) Math.round(Double.parseDouble(steps[i].substring(name.length() + 1)) * 10);
            while (g.busy) PlayCheck.turn(g); // the hub holds a key back while a bot job runs
            if (!g.over) {
                int act = name.equals("RIGHT") ? Game.RIGHT : name.equals("LEFT") ? Game.LEFT : name.equals("UP") ? Game.UP : name.equals("DOWN") ? Game.DOWN : -1;
                if (act >= 0) PlayCheck.key(g, 0, act);
                else if (name.equals("STAR")) press(g, '*');
                else if (name.equals("HASH")) press(g, '#');
                else if (name.startsWith("NUM")) press(g, name.charAt(3));
                else if (!name.equals("WAIT")) throw new IllegalStateException("a key the check does not know: " + name);
                if (name.equals("NUM5")) lastFire = ticks;
            }
            for (int t = 0; t < turns; t++) {
                if (g.over) continue;
                while (g.busy) PlayCheck.turn(g);
                if (g.phase == HiddenSideTrial.P_REVEAL) shown++;
                PlayCheck.turn(g);
                ticks++;
                if (g.over) end = ticks;
            }
        }
        int onDisk = -1;
        java.io.File f = new java.io.File("keys/g69-hidden-side-trial.keys");
        if (f.isFile()) {
            StringBuffer body = new StringBuffer();
            java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            int n = 0;
            for (String l = in.readLine(); l != null; l = in.readLine()) if (l.length() > 0 && l.charAt(0) != '#' && n++ > 0) body.append(l.trim()).append(' ');
            in.close();
            onDisk = body.toString().trim().equals(KEYLIST) ? 1 : 0;
        }
        return new int[] {end, lastFire, shown, onDisk};
    }

    /** A new round laid out for trial {@code round}: its panel has {@code nos} culprits who all hand in 「없다」 and citizens who try to. Then the hands are counted. */
    static HiddenSideTrial tried(int round, int nos) {
        HiddenSideTrial g = quiet(5, Game.NORMAL, Game.NORMAL);
        g.round = round;
        g.panel = 0;
        for (int s = 0, c = 0, z = 0; s < P; s++) {
            if (g.side[s] == C ? c++ < nos : z++ < HiddenSideTrial.SIZE[round] - nos) g.panel |= 1 << s;
        }
        g.trialPanel[round] = g.panel;
        g.logYes[0] = -1;
        g.nlog = 1;
        for (int s = 0; s < P; s++) if (HiddenSideTrial.in(g.panel, s)) g.lay(s, true);
        g.sentence();
        return g;
    }

    static String places(HiddenSideTrial g) {
        String s = "";
        for (int i = 0; i < P; i++) s += g.place(i) == 10 ? "X" : "" + g.place(i);
        return s;
    }

    public static void main(String[] args) throws Exception {
        final int ROUNDS = HiddenSideTrial.ROUNDS, GUILTY = HiddenSideTrial.GUILTY, CLEARED = HiddenSideTrial.CLEARED;
        int[] size = HiddenSideTrial.SIZE;

        // ---- (1) the panel sizes ----
        int trials = 0, named = 0, wrongSize = 0, unended = 0, wrongCount = 0, flips = 0, wrongFlip = 0, wrongDeal = 0;
        for (int seed = 1; seed <= 60; seed++) {
            HiddenSideTrial g = game(seed, seed % 3, (seed + 1) % 3);
            int culprits = 0;
            for (int s = 0; s < P; s++) if (g.side[s] == C) culprits++;
            if (culprits != HiddenSideTrial.CULPRITS || g.side[g.chief[C]] != C || g.side[g.chief[Z]] != Z) wrongDeal++;
            if (!finish(g)) unended++;
            for (int i = 0; i < g.nlog; i++, named++) if (HiddenSideTrial.bits(g.logPanel[i]) != size[g.logRound[i]]) wrongSize++;
            for (int r = 0; r < ROUNDS; r++) {
                if (g.verdict[r] == 0) continue;
                trials++;
                if (HiddenSideTrial.bits(g.trialPanel[r]) != size[r]) wrongSize++;
                if (g.trialNo[r] != HiddenSideTrial.bits(g.castNo[r]) || g.verdict[r] != HiddenSideTrial.verdict(r, g.trialNo[r])) wrongCount++;
                for (int s = 0; s < P; s++) if (HiddenSideTrial.in(g.castNo[r], s) && (g.side[s] != C || !HiddenSideTrial.in(g.trialPanel[r], s))) wrongCount++;
            }
            int behind = g.guilty == HiddenSideTrial.NEED ? C : Z;
            if (g.flipped) flips++;
            if (g.guilty + g.cleared > ROUNDS || g.guilty != HiddenSideTrial.NEED && g.cleared != HiddenSideTrial.NEED || g.namer != g.chief[behind] || !g.cand(g.namer, g.named)
                || g.flipped != (g.named == g.chief[1 - behind]) || g.winner != (g.flipped ? behind : 1 - behind)) wrongFlip++;
        }
        ok(size.length == 5 && size[0] == 4 && size[1] == 4 && size[2] == 5 && size[3] == 5 && size[4] == 6 && unended == 0 && wrongSize == 0 && wrongDeal == 0 && trials >= 180,
            "(1) 판정단 수 표: 넷, 넷, 다섯, 다섯, 여섯 — 봇 60판에서 재판장이 고른 판정단 " + named + "개와 열린 재판 " + trials + "번이 모두 그 라운드의 수다 (어긋난 것 " + wrongSize + "). 판마다 시민 일곱에 범인 셋이고 편마다 우두머리가 하나다 (어긋난 판 "
                + wrongDeal + ")");
        HiddenSideTrial g = null;
        for (int seed = 1; seed <= 200 && g == null; seed++) {
            HiddenSideTrial t = quiet(seed, -1, Game.NORMAL);
            if (t.first == 0 && to(t, HiddenSideTrial.P_PICK)) g = t;
        }
        boolean most = true;
        for (int k = 0; k < 7; k++) { // seven seats asked for: four are on, the rest are refused
            press(g, '5');
            press(g, '6');
            most &= HiddenSideTrial.bits(g.panel) <= size[0];
        }
        boolean four = HiddenSideTrial.bits(g.panel) == size[0] && g.panel == 15 && "정함".equals(g.soft());
        g.cur = 1;
        press(g, '5'); // one taken off again
        press(g, '8');
        boolean below = g.cur == 1 + P / 2;
        press(g, '2');
        int three = g.panel, askedFor = HiddenSideTrial.bits(three);
        press(g, 'S');
        ok(most && four && below && g.cur == 1 && three == 13 && askedFor == 3 && g.fixed && HiddenSideTrial.bits(g.panel) == size[0] && (g.panel & three) == three && g.soft() == null,
            "(1) 내가 재판장일 때: 5 로 일곱 자리를 넣으려 해도 넷까지만 들어가고, 셋만 넣고 왼쪽 소프트키 「정함」을 누르면 덜 의심스러운 자리가 채워져 꼭 넷이 된다 (고른 셋은 그대로 들어 있다)");

        // ---- (2) the fourth trial ----
        boolean table = true;
        for (int r = 0; r < ROUNDS; r++)
            table &= HiddenSideTrial.verdict(r, 0) == GUILTY && HiddenSideTrial.verdict(r, 1) == (r == 3 ? GUILTY : CLEARED) && HiddenSideTrial.verdict(r, 2) == CLEARED;
        HiddenSideTrial r4one = tried(3, 1), r3one = tried(2, 1), r4two = tried(3, 2), r5one = tried(4, 1), r4none = tried(3, 0);
        ok(table && r4one.trialNo[3] == 1 && r4one.verdict[3] == GUILTY && r4one.guilty == 1 && r4one.cleared == 0 && r3one.trialNo[2] == 1 && r3one.verdict[2] == CLEARED && r3one.cleared == 1 && r3one.guilty == 0
            && r4two.trialNo[3] == 2 && r4two.verdict[3] == CLEARED && r5one.verdict[4] == CLEARED && r4none.verdict[3] == GUILTY,
            "(2) 4라운드 예외: 「없다」 한 표면 4라운드만 유죄이고(유죄 " + r4one.guilty + " 무죄 " + r4one.cleared + ") 3라운드와 5라운드는 무죄다(유죄 " + r3one.guilty + " 무죄 " + r3one.cleared + "). 4라운드도 두 표면 무죄, 모두 「있다」면 어느 라운드나 유죄다");

        // ---- (3) level is a no; the fourth panel sits unasked ----
        boolean level = false, six = false, fourth = false;
        g = quiet(3, Game.NORMAL, Game.NORMAL);
        if (to(g, HiddenSideTrial.P_OPEN)) {
            int judge = g.judge, panel = g.panel;
            g.yes = 31; // five say yes, five no
            g.tally();
            boolean no = !g.passed && g.logYes[0] == 31 && g.nlog == 1;
            PlayCheck.turn(g);
            level = no && to(g, HiddenSideTrial.P_OPEN) && g.tries == 1 && g.round == 0 && g.judge == (judge + 1) % P && g.verdict[0] == 0 && g.times[judge] == 0;
            panel = g.panel;
            g.yes = 63; // six say yes
            g.tally();
            six = g.passed && to(g, HiddenSideTrial.P_COUNT) && g.trialPanel[0] == panel && g.round == 0;
        }
        g = quiet(4, Game.NORMAL, Game.NORMAL);
        int asked = 0;
        for (int k = 0; k < 3 && to(g, HiddenSideTrial.P_OPEN); k++, asked++) { // three panels in a row, each turned down ten to nothing
            g.yes = 0;
            g.tally();
            PlayCheck.turn(g);
        }
        while (g.phase == HiddenSideTrial.P_TALLY && !g.busy && !g.over) PlayCheck.turn(g); // the third no is read out
        if (asked == 3 && to(g, HiddenSideTrial.P_TALLY)) {
            int panel = g.panel, judge = g.judge;
            fourth = g.tries == 3 && g.passed && g.nlog == 4 && g.logYes[3] == -1 && g.logYes[2] == 0 && judge == (g.first + 3) % P && to(g, HiddenSideTrial.P_COUNT) && g.trialPanel[0] == panel && g.round == 0;
        }
        ok(!HiddenSideTrial.passes(5) && HiddenSideTrial.passes(6) && !HiddenSideTrial.passes(4) && level && six,
            "(3) 같으면 안 됨: 찬성 다섯 반대 다섯이면 재판이 열리지 않고 다음 자리가 재판장이 된다(같은 라운드의 두 번째 판정단). 찬성 여섯이면 그 판정단으로 재판이 열린다");
        ok(fourth, "(3) 우리 설계: 잇달아 세 번 안 되면 네 번째 재판장이 고른 판정단은 찬반 없이 그대로 재판을 연다 (찬반을 물은 판정단 " + asked + "개, 넷째는 표 기록 없음)");

        // ---- (4) the chief's pointing turns the round over ----
        boolean[] turned = new boolean[4];
        String[] order = new String[2];
        for (int how = 0; how < 4; how++) { // 0 1 the citizens are ahead, 2 3 the culprits; 0 2 the chief is pointed at, 1 3 another seat
            g = quiet(9, Game.NORMAL, Game.NORMAL);
            int behind = how < 2 ? C : Z, other = -1;
            for (int s = 0; s < P; s++) if (g.side[s] != behind && s != g.chief[1 - behind]) other = s;
            if (how < 2) g.guilty = 3;
            else g.cleared = 3;
            g.namer = g.chief[behind];
            for (int s = 0; s < P; s++) g.times[s] = s % 3;
            g.reveal(how % 2 == 0 ? g.chief[1 - behind] : other);
            turned[how] = g.flipped == (how % 2 == 0) && g.winner == (how % 2 == 0 ? behind : 1 - behind) && g.phase == HiddenSideTrial.P_REVEAL;
            boolean ranked = true;
            for (int a = 0; a < P; a++) for (int b = 0; b < P; b++) { // the side that won first; in a side its chief, then by times on a panel
                boolean aWon = g.side[a] == g.winner, bWon = g.side[b] == g.winner, aHead = a == g.chief[g.side[a]], bHead = b == g.chief[g.side[b]];
                boolean ahead = aWon != bWon ? aWon : aHead != bHead ? aHead : g.times[a] > g.times[b];
                ranked &= ahead == g.place(a) < g.place(b) || !ahead && g.place(a) >= g.place(b);
            }
            turned[how] &= ranked && g.place(g.chief[g.winner]) == 1;
            if (how < 2) order[how] = sides(g) + " → " + places(g);
        }
        ok(turned[0] && turned[1] && turned[2] && turned[3] && wrongFlip == 0 && flips > 0,
            "(4) 뒤집기: 유죄 세 번 뒤 범인 우두머리가 시민 우두머리를 짚으면 범인이 이기고 다른 시민을 짚으면 시민이 그대로 이긴다. 무죄 세 번 뒤 시민 우두머리 쪽도 같다. 등수는 이긴 편이 먼저, 그 안에서 우두머리, 그다음 판정단에 든 횟수 순이다 (맞혔을 때 "
                + order[0] + ", 틀렸을 때 " + order[1] + "). 봇 60판에서 짚는 자리는 늘 진 편 우두머리이고 뒤집힌 판은 " + flips + "판이다 (어긋난 판 " + wrongFlip + ")");

        // ---- (5) only the counts come out ----
        g = quiet(5, Game.NORMAL, Game.NORMAL);
        int citizen = -1, culprit = -1;
        for (int s = P - 1; s >= 0; s--) {
            if (g.side[s] == Z) citizen = s;
            else culprit = s;
        }
        g.lay(citizen, true);
        boolean refused = g.castNo[0] == 0;
        g.lay(culprit, true);
        boolean taken = g.castNo[0] == 1 << culprit;
        int sameScreens = 0, otherScreens = 0, counts = 0;
        for (int seed = 1; seed <= 12; seed++) {
            g = quiet(seed, -1, Game.NORMAL);
            while (to(g, HiddenSideTrial.P_VERDICT)) {
                int r = g.round, no = g.trialNo[r], was = g.castNo[r];
                String shot = painted(g);
                if (shot.indexOf("있다 " + (size[r] - no) + " 없다 " + no) >= 0 && shot.indexOf(size[r] - no + " 대 " + no) >= 0) counts++;
                int moved = 0; // the same number of 「없다」 from other seats of the panel
                for (int s = P - 1, left = no; s >= 0 && left > 0; s--) if (HiddenSideTrial.in(g.trialPanel[r], s)) {
                    moved |= 1 << s;
                    left--;
                }
                g.castNo[r] = moved;
                if (moved != was) {
                    otherScreens++;
                    if (painted(g).equals(shot)) sameScreens++;
                }
                g.castNo[r] = was;
                while (g.phase == HiddenSideTrial.P_VERDICT && !g.over) PlayCheck.turn(g);
            }
        }
        ok(refused && taken && wrongCount == 0 && counts >= 36 && otherScreens >= 10 && sameScreens == otherScreens,
            "(5) 표 수만 공개: 판결 화면 " + counts + "장에 「있다」와 「없다」의 수가 뜨고, 「없다」를 낸 자리를 같은 판정단의 다른 자리로 바꿔도 화면이 글자와 칠까지 같다 (" + sameScreens + "/" + otherScreens
                + "장). 시민이 내는 「없다」는 받지 않고 범인 것만 센다. 봇 60판의 재판 " + trials + "번 모두 뜬 수가 낸 표의 수이고 「없다」는 판정단의 범인만 냈다 (어긋난 것 " + wrongCount + ")");

        // ---- information: who knows what ----
        int plainKnows = 0, chiefKnows = 0, chiefWrong = 0, culpritWrong = 0, deals = 0;
        for (int seed = 1; seed <= 50; seed++, deals++) {
            g = game(seed, Game.NORMAL, Game.NORMAL);
            for (int v = 0; v < P; v++) for (int s = 0; s < P; s++) {
                int k = g.know[v][s];
                if (v == s) {
                    if (k != g.side[v]) culpritWrong++;
                } else if (g.side[v] == C) {
                    if (k != g.side[s]) culpritWrong++; // every side, and nothing that tells a chief from the rest
                } else if (v == g.chief[Z]) {
                    if (k >= 0) chiefKnows++;
                    if (k != (g.side[s] == C && s != g.chief[C] ? C : -1)) chiefWrong++;
                } else if (k >= 0) {
                    plainKnows++;
                }
            }
        }
        ok(plainKnows == 0 && chiefKnows == deals * (HiddenSideTrial.CULPRITS - 1) && chiefWrong == 0 && culpritWrong == 0,
            "정보 구조: 아는 것 — " + deals + "판에서 우두머리가 아닌 시민이 남의 편을 아는 칸은 " + plainKnows + "개, 시민 우두머리가 아는 자리는 판마다 꼭 " + (HiddenSideTrial.CULPRITS - 1) + "(범인 우두머리를 뺀 범인)이고, 범인은 모든 자리의 편을 알되 그 칸에 우두머리 표시가 없다");

        // ---- information: a bot's decisions with the hidden things moved behind its back ----
        for (int seed = 1; seed <= 40; seed++) {
            g = game(seed, seed % 2 == 0 ? Game.NORMAL : Game.HARD, seed % 3 == 0 ? Game.NORMAL : Game.HARD);
            for (int n = 0; n < CAP && !g.over; n++) {
                if (!g.busy) {
                    PlayCheck.tick(g);
                    continue;
                }
                probe(g);
                if (PlayCheck.think(g)) g.busy = false;
            }
        }
        ok(seen[0][0] > 1000 && seen[0][1] > seen[0][0] && seen[0][2] == 0, "정보 구조: 시민 봇의 판단 입력에 남의 편이 없다 — 봇 40판에서 우두머리가 아닌 시민 봇이 판정단을 고르고 찬반을 낼 때마다 그 봇만 빼고 다른 자리들의 편과 우두머리, 「없다」를 낸 자리를 몰래 옮겨도(범인 수와 표 수는 그대로) 고른 판정단과 표가 같다 (견준 판단 "
            + seen[0][0] + "번, 바꿔 넣은 값 " + seen[0][1] + "개, 달라진 판단 " + seen[0][2] + ")");
        ok(seen[1][0] > 500 && seen[1][1] > 0 && seen[1][2] == 0, "정보 구조: 범인 봇의 판단 입력에 누가 우두머리인지가 없다 — 범인 봇이 고르고 찬반을 내고 표를 내고 짚을 때마다 두 편의 우두머리 자리만 다른 자리로 옮겨도 그 봇의 수가 같다 (견준 판단 " + seen[1][0] + "번, 바꿔 넣은 값 " + seen[1][1]
            + "개, 달라진 판단 " + seen[1][2] + ")");
        ok(seen[2][0] > 150 && seen[2][1] > 0 && seen[2][2] == 0, "정보 구조: 시민 우두머리 봇은 범인 우두머리를 모른다 — 범인 우두머리와 다른 시민 하나의 편을 맞바꿔도 시민 우두머리의 판정단, 찬반, 짚는 자리가 같다 (견준 판단 " + seen[2][0] + "번, 바꿔 넣은 값 " + seen[2][1] + "개, 달라진 판단 "
            + seen[2][2] + ")");
        int endsApart = 0, pairs = 0;
        for (int seed = 1; seed <= 30; seed++, pairs++) { // and the change means something: the same seed played out with the sides moved ends otherwise
            HiddenSideTrial a = quiet(seed, Game.NORMAL, Game.NORMAL), b = quiet(seed, Game.NORMAL, Game.NORMAL);
            int x = 0;
            while (a.side[x] != Z || x == a.chief[Z]) x++;
            swap(b, x);
            finish(a);
            finish(b);
            if (a.winner != b.winner || a.nlog != b.nlog || a.guilty != b.guilty || a.named != b.named) endsApart++;
        }
        ok(endsApart > pairs / 2, "정보 구조: 바꿔 넣은 것은 판에 뜻이 있다 — 같은 시드에서 시민 봇 하나만 빼고 편을 옮긴 채 끝까지 두면 " + pairs + "판 가운데 " + endsApart + "판의 끝(이긴 편, 유죄 수, 고른 판정단 수, 짚인 자리)이 달라진다");

        // ---- information: the person's screen ----
        int shots = 0, apart = 0, movedShots = 0, shown = 0, rounds = 0;
        int[] roles = new int[3];
        String where = "";
        for (int seed = 1; seed <= 12; seed++, rounds++) {
            g = game(seed, -1, seed % 3);
            roles[g.side[0] == C ? 1 : g.chief[Z] == 0 ? 2 : 0]++;
            Random keys = new Random(seed * 31);
            for (int n = 0; n < CAP && !g.over && g.phase < HiddenSideTrial.P_REVEAL; n++) {
                if (!g.busy) {
                    String shot = painted(g);
                    int[][] saved = swap(g, 0);
                    if (saved[3][0] > 0) movedShots++;
                    if (!painted(g).equals(shot) && apart++ == 0) where = "시드 " + seed + " " + n + "째 바퀴";
                    restore(g, saved);
                    shots++;
                }
                step(g, keys);
            }
            finish(g);
            String end = painted(g);
            int[][] saved = swap(g, 0);
            if (!painted(g).equals(end)) shown++; // the sides and the chiefs are on the board now
            restore(g, saved);
        }
        ok(apart == 0 && movedShots == shots && shots > 3000 && shown == rounds && roles[0] > 0 && roles[1] > 0,
            "정보 구조: 그리기 상태에 숨은 값이 없다 — 내 자리가 아는 것만 그대로 두고 남의 편, 우두머리, 「없다」를 낸 자리를 몰래 옮겨도 밝히기 전까지 내 화면이 글자와 칠까지 같고(" + rounds + "판 " + shots + "장, 내가 시민 " + roles[0] + " 범인 " + roles[1] + " 시민 우두머리 " + roles[2]
                + "판), 밝히는 화면부터 달라진다 (" + shown + "판)" + (apart == 0 ? "" : " — 달라진 곳: " + where));

        // ---- promises ----
        int picks = 0, pickReds = 0;
        String pickWrong = "";
        for (int seed = 1; seed <= 40 && picks < 12; seed++) {
            String w = "";
            boolean[] on = new boolean[4];
            int[] states = new int[4], trust = new int[4];
            for (int how = 0; how < 4 && w.length() == 0; how++) { // 0 2 no promise, 1 a promise kept, 3 a promise broken; 0 1 the asker doubted most, 2 3 doubted least
                g = quiet(seed, Game.NORMAL, Game.NORMAL);
                if (!to(g, HiddenSideTrial.P_INTRO)) break;
                int j = g.judge, f = (j + 3) % P;
                if (g.side[j] != Z || j == g.chief[Z]) {
                    w = null; // a plain citizen as judge is what is looked at
                    break;
                }
                Pact p = g.pact;
                g.mute[j] = g.mute[f] = false;
                int q = -1;
                if (how == 1 || how == 3) {
                    p.temper[j] = Pact.LOYAL;
                    if (p.ask(f, j, PICK) != Pact.YES) w = "의리형 재판장이 제안을 받지 않았다";
                    q = p.last;
                    if (how == 3) {
                        p.temper[j] = Pact.FICKLE;
                        p.roll[q] = 4; // a number that breaks
                    }
                }
                g.pub[f] = how < 2 ? 100 : 0;
                if (!to(g, HiddenSideTrial.P_OPEN)) w = "판정단이 정해지지 않았다";
                on[how] = HiddenSideTrial.in(g.panel, f);
                states[how] = q < 0 ? -1 : p.state[q];
                trust[how] = p.trust[f][j];
            }
            if (w == null) continue;
            picks++;
            if (w.length() == 0 && !(!on[0] && on[1] && states[1] == Pact.KEPT && trust[1] == 1 && on[2] && !on[3] && states[3] == Pact.BROKEN && trust[3] == -2))
                w = "가장 의심받는 자리: 약속 없이 " + on[0] + ", 지키는 재판장 " + on[1] + " (약속 " + states[1] + ", 믿음 " + trust[1] + ") / 가장 덜 의심받는 자리: 약속 없이 " + on[2] + ", 깨는 재판장 " + on[3] + " (약속 " + states[3] + ", 믿음 " + trust[3] + ")";
            if (w.length() > 0 && pickReds++ == 0) pickWrong = "시드 " + seed + ": " + w;
        }
        ok(picks >= 8 && pickReds == 0, "약속의 뜻: 「나를 뽑아 줘요」 — 가장 의심받는 자리를 재판장 봇은 약속이 없으면 빼고, 약속을 지키는 재판장(의리형)은 판정단에 넣는다(지킨 약속, 믿음 +1). 가장 덜 의심받는 자리는 약속이 없으면 넣지만 깨기로 한 재판장(변덕형, 깨는 수)은 약속과 반대로 뺀다(깨진 약속, 믿음 -2) ("
            + picks + "판" + (pickReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + pickReds + ", 첫 판 " + pickWrong) + ")");

        int votes = 0, voteReds = 0;
        String voteWrong = "";
        for (int seed = 1; seed <= 60 && votes < 12; seed++) {
            String w = "";
            boolean[] yes = new boolean[4], likes = new boolean[4];
            int[] states = new int[4], trust = new int[4];
            for (int how = 0; how < 4 && w.length() == 0; how++) { // 0 2 no promise, 1 kept, 3 broken; 0 1 a panel the seat is against, 2 3 one it is for
                g = quiet(seed, Game.NORMAL, Game.NORMAL);
                if (!to(g, HiddenSideTrial.P_INTRO)) break;
                int j = g.judge, t = -1;
                for (int s = 0; s < P && t < 0; s++) if (s != j && g.side[s] == Z && s != g.chief[Z]) t = s;
                Pact p = g.pact;
                g.mute[j] = g.mute[t] = false;
                int q = -1;
                if (how == 1 || how == 3) {
                    p.temper[t] = Pact.LOYAL;
                    if (p.ask(j, t, VOTE) != Pact.YES) w = "의리형 자리가 제안을 받지 않았다";
                    q = p.last;
                    if (how == 3) {
                        p.temper[t] = Pact.FICKLE;
                        p.roll[q] = 4;
                    }
                }
                while (g.phase == HiddenSideTrial.P_INTRO && !g.busy) PlayCheck.tick(g);
                PlayCheck.think(g); // the judge names its panel: the votes are the slices after this one
                if (!g.fixed || g.job != HiddenSideTrial.J_VOTE) {
                    w = "판정단이 정해지지 않았다";
                    break;
                }
                if (HiddenSideTrial.in(g.panel, t)) {
                    w = null; // a seat that is not on the panel is what is looked at
                    break;
                }
                for (int s = 0; s < P; s++) g.pub[s] = HiddenSideTrial.in(g.panel, s) == how < 2 ? 100 : 0;
                likes[how] = g.likes(t, 50);
                if (!to(g, HiddenSideTrial.P_TALLY)) w = "찬반이 열리지 않았다";
                yes[how] = HiddenSideTrial.in(g.logYes[0], t);
                states[how] = q < 0 ? -1 : p.state[q];
                trust[how] = p.trust[j][t];
            }
            if (w == null) continue;
            votes++;
            if (w.length() == 0 && !(!likes[0] && !yes[0] && !likes[1] && yes[1] && states[1] == Pact.KEPT && trust[1] == 1 && likes[2] && yes[2] && likes[3] && !yes[3] && states[3] == Pact.BROKEN && trust[3] == -2))
                w = "싫은 판정단: 약속 없이 " + yes[0] + ", 지키는 자리 " + yes[1] + " (약속 " + states[1] + ", 믿음 " + trust[1] + ") / 좋은 판정단: 약속 없이 " + yes[2] + ", 깨는 자리 " + yes[3] + " (약속 " + states[3] + ", 믿음 " + trust[3] + ")";
            if (w.length() > 0 && voteReds++ == 0) voteWrong = "시드 " + seed + ": " + w;
        }
        ok(votes >= 8 && voteReds == 0, "약속의 뜻: 「찬성해 줘요」 — 제 눈에 나쁜 판정단에 시민 봇은 약속이 없으면 반대하고, 약속을 지키는 자리(의리형)는 찬성한다(지킨 약속, 재판장의 믿음 +1). 제 눈에 좋은 판정단에는 약속이 없으면 찬성하지만 깨기로 한 자리는 약속과 반대로 반대한다(깨진 약속, 믿음 -2) ("
            + votes + "판" + (voteReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + voteReds + ", 첫 판 " + voteWrong) + ")");

        // ---- the same seed and the same keys: the same promises with the same outcomes ----
        int same = 0, made = 0, talked = 0, settled = 0;
        for (int seed = 1; seed <= 8; seed++) {
            HiddenSideTrial a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < CAP && !a.over; n++) {
                if (!a.busy && a.phase == HiddenSideTrial.P_INTRO && a.tries == 0 && a.wait == HiddenSideTrial.ROUND_T - 3) { // 말 걸기 as a round begins: the first seat, its line
                    char[] talk = {'*', '5', '5'};
                    for (int k = 0; k < talk.length; k++) {
                        press(a, talk[k]);
                        press(b, talk[k]);
                    }
                }
                step(a, ka);
                step(b, kb);
            }
            boolean eq = a.over && b.over && state(a).equals(state(b)) && sides(a).equals(sides(b));
            for (int p = 0; p < a.pact.np; p++) {
                if (a.pact.from[p] == 0) talked++;
                if (a.pact.state[p] == Pact.KEPT || a.pact.state[p] == Pact.BROKEN) settled++;
            }
            if (eq) same++;
            made += a.pact.np;
        }
        ok(same == 8 && talked > 0 && settled > 0, "같은 시드 같은 키면 약속의 결과가 같다: 여덟 판을 같은 키로 두 번 돌리면 약속 " + made + "건(내가 건 것 " + talked + "건, 지켜지거나 깨진 것 " + settled + "건)의 상대, 종류, 뽑힌 수, 지킴과 깨짐, 믿음과 판의 기록이 모두 같다 (" + same + "/8)");

        // ---- clocks ----
        int longest = 0, ended = 0;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, Game.NORMAL);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (g.over) ended++;
            longest = Math.max(longest, ticks);
        }
        int open = P * Table.OPEN_T, asks = HiddenSideTrial.LOG - ROUNDS;
        int worst = ROUNDS * (HiddenSideTrial.ROUND_T + HiddenSideTrial.HOLD_T) + asks * HiddenSideTrial.NEXT_T + 2 * HiddenSideTrial.PICK_T + asks * (HiddenSideTrial.VOTE_T + open + HiddenSideTrial.TALLY_T) + ROUNDS * HiddenSideTrial.TALLY_T
            + ROUNDS * (HiddenSideTrial.CAST_T + HiddenSideTrial.COUNT_T + HiddenSideTrial.VERDICT_T) + HiddenSideTrial.NAME_T + HiddenSideTrial.REVEAL_T;
        ok(ended == 20 && longest <= 3600 && worst <= 3600, "시간 초과: 아무 키도 누르지 않아도 판이 끝난다 — 재판장은 15초 뒤 덜 의심스러운 자리로 채우고, 찬반은 6초 뒤 찬성, 판결은 5초 뒤 켜진 쪽, 짚기는 10초 뒤 가리키던 자리다. 스무 판 가운데 가장 긴 판 " + longest + "틱, 모든 시계가 다 차는 가장 나쁜 경우도 "
            + worst + "틱으로 3600틱(6분) 안이다");

        int[] list = playList(69), list2 = playList(7);
        int earliest = HiddenSideTrial.NEED * (HiddenSideTrial.ROUND_T + open + HiddenSideTrial.TALLY_T + HiddenSideTrial.COUNT_T + HiddenSideTrial.VERDICT_T);
        ok(list[0] > 0 && list2[0] > 0 && list[1] < earliest && list[2] >= 70 && list2[2] >= 70 && list[3] != 0 && HiddenSideTrial.REVEAL_T >= 70,
            "키 목록: keys/g69-hidden-side-trial.keys 를 틱으로 옮겨 넣으면 예외 없이 판이 끝난다 (두 시드에서 " + list[0] + "틱, " + list2[0] + "틱). 마지막 5 는 " + list[1] + "틱째로, 세 라운드가 끝날 수 있는 가장 이른 때(" + earliest
                + "틱)보다 앞이다. 밝히는 연출은 " + list[2] + "틱 이어진다" + (list[3] < 0 ? " (키 목록 파일은 이 자리에서 못 읽어 박아 둔 사본으로 봤다)" : " (파일이 시험에 박아 둔 사본과 같다)"));

        // ---- determinism ----
        int sameEnds = 0;
        for (int seed = 1; seed <= 6; seed++) {
            HiddenSideTrial a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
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
            if (a.over && b.over && state(a).equals(state(b)) && pa.equals(pb) && painted(a).equals(painted(b))) sameEnds++;
        }
        ok(sameEnds == 6, "결정론: 같은 시드와 같은 키로 두 번 둔 여섯 판이 끝까지 같다 (기록, 약속, 등수, 마지막 화면 — " + sameEnds + "/6)");

        // ---- the bots ----
        String[] lines = {series(Game.EASY, Game.EASY), series(Game.NORMAL, Game.NORMAL), series(Game.HARD, Game.HARD), series(Game.HARD, Game.NORMAL), series(Game.NORMAL, Game.HARD),
            "출발값(시민 여섯 범인 넷, 판정단 수 표 그대로) " + Hub.LEVELS[Game.EASY] + " 열 100판: " + line(run(Game.EASY, Game.EASY, false, 4)),
            "출발값(시민 여섯 범인 넷, 판정단 수 표 그대로) " + Hub.LEVELS[Game.NORMAL] + " 열 100판: " + line(run(Game.NORMAL, Game.NORMAL, false, 4)),
            "출발값(시민 여섯 범인 넷, 판정단 수 표 그대로) " + Hub.LEVELS[Game.HARD] + " 열 100판: " + line(run(Game.HARD, Game.HARD, false, 4)),
            "약속 있음 대 없음 (보통 열, 같은 시드 100판, 0번 자리): 약속을 쓰는 자리 — " + line(run(Game.NORMAL, Game.NORMAL, false, HiddenSideTrial.CULPRITS)) + " / 약속을 안 쓰는 자리 — " + line(run(Game.NORMAL, Game.NORMAL, true, HiddenSideTrial.CULPRITS)),
        };
        ok(lines[1].equals(series(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < lines.length; i++) ok(lines[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + lines[i]);
        int[] hard = run(Game.HARD, Game.NORMAL, false, HiddenSideTrial.CULPRITS), normal = run(Game.NORMAL, Game.NORMAL, false, HiddenSideTrial.CULPRITS);
        ok(hard[6] < normal[6] && hard[7] > normal[7], "    어려움 봇은 보통 봇 아홉 사이에서 보통 봇보다 낫다: 평균 " + avg(hard[6]) + "등 대 " + avg(normal[6]) + "등, 이긴 판 " + hard[7] + " 대 " + normal[7]);
        int[] with = run(Game.NORMAL, Game.NORMAL, false, HiddenSideTrial.CULPRITS), without = run(Game.NORMAL, Game.NORMAL, true, HiddenSideTrial.CULPRITS);
        System.out.println("     약속 있음 대 없음, 차: 평균 등수 " + avg(with[6]) + "등 대 " + avg(without[6]) + "등, 이긴 판 " + with[7] + " 대 " + without[7] + " (봇은 재판장에게만, 재판장은 찬성만 청해서 한 판에 약속이 " + avg(with[12]) + "건꼴이다)");
        int[] before = run(Game.NORMAL, Game.NORMAL, false, 4);
        ok(before[1] > 90 && normal[1] <= 90 && normal[0] > 0 && normal[4] >= 30 && normal[4] <= 70,
            "    자리를 줄인 판의 값: 출발값(시민 여섯 범인 넷)은 보통 열 100판에서 무죄 세 번이 " + before[1] + "판, 유죄 세 번이 " + before[0] + "판으로 기울어서 범인을 하나 더 빼고 시민을 일곱으로 했다. 고친 값은 유죄 세 번 " + normal[0] + "판, 무죄 세 번 " + normal[1]
                + "판이고 뒤집기까지 이긴 편은 시민 " + normal[4] + " 범인 " + normal[5] + "이다");
        if (bad > 0) System.exit(1);
    }

    static final String[] PINNED = {
        "쉬움 열 100판: 재판에서 앞선 편 시민 54 범인 46, 뒤집힌 판 18 (범인 우두머리가 8, 시민 우두머리가 10), 이긴 편 시민 56 범인 44, 0번 자리 평균 4.57등 이긴 판 61, 판 길이 평균 4.14라운드 609틱, 고른 판정단 492 (묻지 않고 열린 것 4), 약속 351건 가운데 깨진 것 129건",
        "보통 열 100판: 재판에서 앞선 편 시민 21 범인 79, 뒤집힌 판 39 (범인 우두머리가 6, 시민 우두머리가 33), 이긴 편 시민 48 범인 52, 0번 자리 평균 4.91등 이긴 판 47, 판 길이 평균 3.79라운드 568틱, 고른 판정단 453 (묻지 않고 열린 것 3), 약속 280건 가운데 깨진 것 31건",
        "어려움 열 100판: 재판에서 앞선 편 시민 43 범인 57, 뒤집힌 판 55 (범인 우두머리가 21, 시민 우두머리가 34), 이긴 편 시민 56 범인 44, 0번 자리 평균 4.62등 이긴 판 55, 판 길이 평균 4.25라운드 604틱, 고른 판정단 470 (묻지 않고 열린 것 1), 약속 283건 가운데 깨진 것 23건",
        "어려움 하나와 보통 아홉 100판: 재판에서 앞선 편 시민 30 범인 70, 뒤집힌 판 50 (범인 우두머리가 9, 시민 우두머리가 41), 이긴 편 시민 62 범인 38, 0번 자리 평균 4.45등 이긴 판 61, 판 길이 평균 3.85라운드 565틱, 고른 판정단 441 (묻지 않고 열린 것 2), 약속 254건 가운데 깨진 것 25건",
        "보통 하나와 어려움 아홉 100판: 재판에서 앞선 편 시민 37 범인 63, 뒤집힌 판 54 (범인 우두머리가 16, 시민 우두머리가 38), 이긴 편 시민 59 범인 41, 0번 자리 평균 4.84등 이긴 판 52, 판 길이 평균 4.25라운드 604틱, 고른 판정단 470 (묻지 않고 열린 것 1), 약속 283건 가운데 깨진 것 29건",
        "출발값(시민 여섯 범인 넷, 판정단 수 표 그대로) 쉬움 열 100판: 재판에서 앞선 편 시민 32 범인 68, 뒤집힌 판 22 (범인 우두머리가 7, 시민 우두머리가 15), 이긴 편 시민 40 범인 60, 0번 자리 평균 4.86등 이긴 판 53, 판 길이 평균 4.10라운드 609틱, 고른 판정단 496 (묻지 않고 열린 것 4), 약속 313건 가운데 깨진 것 115건",
        "출발값(시민 여섯 범인 넷, 판정단 수 표 그대로) 보통 열 100판: 재판에서 앞선 편 시민 4 범인 96, 뒤집힌 판 27 (범인 우두머리가 1, 시민 우두머리가 26), 이긴 편 시민 29 범인 71, 0번 자리 평균 5.18등 이긴 판 42, 판 길이 평균 3.54라운드 513틱, 고른 판정단 378 (묻지 않고 열린 것 1), 약속 235건 가운데 깨진 것 27건",
        "출발값(시민 여섯 범인 넷, 판정단 수 표 그대로) 어려움 열 100판: 재판에서 앞선 편 시민 28 범인 72, 뒤집힌 판 79 (범인 우두머리가 22, 시민 우두머리가 57), 이긴 편 시민 63 범인 37, 0번 자리 평균 4.78등 이긴 판 58, 판 길이 평균 4.32라운드 632틱, 고른 판정단 515 (묻지 않고 열린 것 5), 약속 262건 가운데 깨진 것 28건",
        "약속 있음 대 없음 (보통 열, 같은 시드 100판, 0번 자리): 약속을 쓰는 자리 — 재판에서 앞선 편 시민 21 범인 79, 뒤집힌 판 39 (범인 우두머리가 6, 시민 우두머리가 33), 이긴 편 시민 48 범인 52, 0번 자리 평균 4.91등 이긴 판 47, 판 길이 평균 3.79라운드 568틱, 고른 판정단 453 (묻지 않고 열린 것 3), 약속 280건 가운데 깨진 것 31건 / 약속을 안 쓰는 자리 — 재판에서 앞선 편 시민 23 범인 77, 뒤집힌 판 36 (범인 우두머리가 7, 시민 우두머리가 29), 이긴 편 시민 45 범인 55, 0번 자리 평균 4.76등 이긴 판 48, 판 길이 평균 3.79라운드 560틱, 고른 판정단 438 (묻지 않고 열린 것 4), 약속 220건 가운데 깨진 것 28건",
    };
}
