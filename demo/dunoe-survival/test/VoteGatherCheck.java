/*
 * 표 모으기 (G73): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a promise does, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class VoteGatherCheck {
    static int bad;
    static final int P = VoteGather.P, CAP = 30000, VOTER = VoteGather.VOTER, RUN = VoteGather.RUN, GONE = VoteGather.GONE, LAST = VoteGather.STRETCHES - 1;
    static final int ASK = Pact.offer(VoteGather.VOTE, 0, 0);

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A round: seat 0 at {@code me} (-1 the person), the others at {@code others}; {@code enter} says whether a bot at seat 0 runs (-1 the seed). */
    static VoteGather game(long seed, int me, int others, int enter, boolean muted) {
        VoteGather g = new VoteGather();
        g.enter = enter;
        int[] b = new int[P];
        for (int i = 0; i < P; i++) {
            b[i] = i == 0 ? me : others;
            g.mute[i] = muted;
        }
        g.start(seed, b);
        return g;
    }

    static VoteGather game(long seed, int me, int others) {
        return game(seed, me, others, -1, false);
    }

    static VoteGather quiet(long seed, int me, int others) {
        return game(seed, me, others, -1, true);
    }

    /** On to {@code phase} of {@code stretch} (any, below 0) with no bot job open. False if the round ended first. */
    static boolean to(VoteGather g, int phase, int stretch) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == phase && (stretch < 0 || g.stretch == stretch)) return true;
            PlayCheck.turn(g);
        }
        return false;
    }

    static boolean finish(VoteGather g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** A key as the hub hands it over: 2 4 6 8 5 folded into an action, S the left soft key (heard only while the game labels it). */
    static void press(VoteGather g, char c) {
        if (c == 'S') {
            if (g.soft() != null) PlayCheck.key(g, 0, Game.SOFT);
            return;
        }
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(VoteGather g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The round as it stands and everything that was decided in it, as text. */
    static String state(VoteGather g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.stretch).append('/').append(g.polls).append('/').append(g.elected).append('/').append(g.last).append('/').append(g.quits).append('/').append(g.split).append(':');
        for (int a = 0; a < P; a++) {
            s.append(g.role[a]).append('r').append(g.left[a]).append('l').append(g.lean[a]).append('n').append(g.vote[a]).append('v').append(g.votes[a]).append(' ');
            for (int b = 0; b < P; b++) s.append(g.got[a][b]).append(g.since[a][b]).append(',');
        }
        for (int k = 0; k < VoteGather.STRETCHES; k++) for (int a = 0; a < P; a++) s.append(g.poll[k][a]);
        Pact p = g.pact;
        for (int q = 0; q < p.np; q++) s.append(p.from[q]).append('>').append(p.to[q]).append('=').append(p.state[q]).append('~').append(p.roll[q]).append('~').append(p.offer[q]).append(' ');
        for (int a = 0; a < P; a++) {
            s.append(p.kept[a]).append('k').append(p.broke[a]).append('b');
            for (int b = 0; b < P; b++) s.append(p.trust[a][b]).append(p.grudge[a][b] ? '!' : '.');
        }
        return s.toString();
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '*', '0', '7', '5', '6', 'S'};

    /** One loop turn with, one time in three, a key from {@code keys}. */
    static void step(VoteGather g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.busy && !g.over) press(g, c);
        if (!g.over) PlayCheck.turn(g);
    }

    static String avg(int sum, int n) {
        if (n == 0) return "-";
        int v = sum * 100 / n;
        return v / 100 + "." + v % 100 / 10 + v % 10;
    }

    static int sum(int[] a) {
        int n = 0;
        for (int i = 0; i < a.length; i++) n += a[i];
        return n;
    }

    // ---- a round laid out by hand ----
    /**
     * A round of bots with everything on the table set by hand: {@code run} are the runners standing, nobody has
     * given or voted yet, and the three approvals are out with nobody ahead.
     */
    static VoteGather laid(int[] run) {
        VoteGather g = quiet(5, Game.NORMAL, Game.NORMAL);
        for (int s = 0; s < P; s++) {
            g.role[s] = VOTER;
            g.left[s] = g.vote[s] = 0;
            for (int o = 0; o < P; o++) g.got[s][o] = g.since[s][o] = g.opening[s][o] = 0;
        }
        for (int i = 0; i < run.length; i++) {
            g.role[run[i]] = RUN;
            g.left[run[i]] = VoteGather.CHIPS;
        }
        for (int k = 0; k <= LAST; k++) for (int s = 0; s < P; s++) g.poll[k][s] = 0;
        g.polls = VoteGather.STRETCHES;
        g.stretch = LAST;
        return g;
    }

    /** Seats vote for the runners of {@code run}, {@code n[i]} of them for run[i] (each runner for itself first), in seat order; then the votes are counted. */
    static void cast(VoteGather g, int[] run, int[] n) {
        int[] need = (int[]) n.clone();
        for (int i = 0; i < run.length; i++) {
            g.vote[run[i]] = run[i];
            need[i]--;
        }
        for (int s = 0, i = 0; s < P; s++) {
            if (g.role[s] == RUN) continue;
            while (need[i] == 0) i++;
            g.vote[s] = run[i];
            need[i]--;
        }
        g.count();
    }

    static String places(VoteGather g) {
        String s = "";
        for (int i = 0; i < P; i++) s += g.place(i) == 10 ? "X" : "" + g.place(i);
        return s;
    }

    // ---- hidden things, changed behind one seat's back ----
    /**
     * Everything seat x cannot know is handed round: every other seat gets the temperament and the taste of the
     * other seat before it, and in every runner's row of chips but x's own, every seat that is not running (but x)
     * gets what the one before it was handed (so each runner has given as many as before), with its leaning and
     * its vote. What x gave, what x holds and the approvals stay. Returns what was there, and in [9][0] how many
     * values changed.
     */
    static int[][][] swap(VoteGather g, int x) {
        int[][][] saved = {{(int[]) g.pact.temper.clone(), (int[]) g.lean.clone(), (int[]) g.vote.clone()}, copy(g.taste), copy(g.got), copy(g.now), copy(g.since), copy(g.opening), null, null, null, {{0}}};
        int prev = -1, back = -1;
        for (int s = 0; s < P; s++) if (s != x) prev = s; // ends as the last other seat
        for (int s = 0; s < P; s++) if (s != x && g.role[s] != RUN) back = s; // the last other seat that is not running
        for (int s = 0, from = prev, hand = back; s < P; s++) {
            if (s == x) continue;
            g.pact.temper[s] = saved[0][0][from];
            g.taste[s] = (int[]) saved[1][from].clone();
            from = s;
            if (g.role[s] == RUN) continue;
            g.lean[s] = saved[0][1][hand];
            g.vote[s] = saved[0][2][hand];
            for (int r = 0; r < P; r++) {
                if (r == x) continue;
                g.got[r][s] = saved[2][r][hand];
                g.now[r][s] = saved[3][r][hand];
                g.since[r][s] = saved[4][r][hand];
                g.opening[r][s] = saved[5][r][hand];
            }
            hand = s;
        }
        int n = 0;
        for (int s = 0; s < P; s++) {
            if (g.pact.temper[s] != saved[0][0][s]) n++;
            if (g.lean[s] != saved[0][1][s]) n++;
            if (g.vote[s] != saved[0][2][s]) n++;
            for (int o = 0; o < P; o++) {
                if (g.taste[s][o] != saved[1][s][o]) n++;
                if (g.got[s][o] != saved[2][s][o]) n++;
                if (s == x && g.got[s][o] != saved[2][s][o] || o == x && g.got[s][o] != saved[2][s][o]) n = -1000000; // the check itself is wrong then
            }
        }
        saved[9][0][0] = n;
        return saved;
    }

    static int[][] copy(int[][] a) {
        int[][] c = new int[a.length][];
        for (int i = 0; i < a.length; i++) c[i] = (int[]) a[i].clone();
        return c;
    }

    static void restore(VoteGather g, int[][][] saved) {
        System.arraycopy(saved[0][0], 0, g.pact.temper, 0, P);
        System.arraycopy(saved[0][1], 0, g.lean, 0, P);
        System.arraycopy(saved[0][2], 0, g.vote, 0, P);
        for (int s = 0; s < P; s++) {
            g.taste[s] = saved[1][s];
            System.arraycopy(saved[2][s], 0, g.got[s], 0, P);
            System.arraycopy(saved[3][s], 0, g.now[s], 0, P);
            System.arraycopy(saved[4][s], 0, g.since[s], 0, P);
            System.arraycopy(saved[5][s], 0, g.opening[s], 0, P);
        }
    }

    /** What seat x would do in the job that is open, for three numbers from the seed, as text: a runner's chips (or its stepping back), a voter's vote. */
    static String decide(VoteGather g, int x) {
        int[] rs = {7, 43, 91};
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < rs.length; i++) {
            if (g.job == VoteGather.J_GIVE) {
                int[] out = new int[P];
                g.share(x, rs[i] * 9, out);
                s.append(g.quits(x) ? "back" : "");
                for (int v = 0; v < P; v++) s.append(out[v]).append(',');
            } else {
                s.append(g.leans(x, rs[i]));
            }
            s.append(' ');
        }
        return s.toString();
    }

    /** By what seat x is (0 a runner handing out chips, 1 a voter leaning or voting): decisions compared, values changed behind its back, decisions that came out different. */
    static final int[][] seen = new int[2][3];

    /** The seat about to decide in the open job decides twice: as things are, and with the hidden things changed behind its back. */
    static void probe(VoteGather g) {
        int x = g.jobSeat, kind = g.job == VoteGather.J_GIVE ? 0 : 1;
        if (g.job == VoteGather.J_TALK) return;
        while (x < P && (g.role[x] == RUN) != (kind == 0)) x++;
        if (x >= P) return;
        String before = decide(g, x);
        int[][][] saved = swap(g, x);
        String after = decide(g, x);
        restore(g, saved);
        seen[kind][0] += 3;
        seen[kind][1] += saved[9][0][0];
        if (!before.equals(after)) seen[kind][2]++;
        int[] leftWas = (int[]) g.left.clone(); // and what the other runners have left, which swap() leaves alone
        seenLeft[kind][1] += otherLeft(g, x);
        String blind = decide(g, x);
        System.arraycopy(leftWas, 0, g.left, 0, P);
        seenLeft[kind][0] += 3;
        if (!before.equals(blind)) seenLeft[kind][2]++;
    }

    /** As seen[][], for what a runner has left. */
    static final int[][] seenLeft = new int[2][3];

    /** What every runner but seat x has left (one that stepped back too) is made up, within what a runner can hold. Returns how many changed. */
    static int otherLeft(VoteGather g, int x) {
        int n = 0;
        for (int s = 0; s < P; s++) {
            if (s == x || g.role[s] == VOTER) continue;
            g.left[s] = (g.left[s] * 7 + 3 + s) % (VoteGather.CHIPS + 1);
            n++;
        }
        return n;
    }

    // ---- 100 rounds of bots ----
    /**
     * What 100 rounds come to. [2..4] rounds by how many ran; seat 0 when it ran: [5] rounds [6] places summed [7]
     * first [8] last [9] stepped back, [30 + place - 1] its places; when it did not: [10] rounds [11] places summed,
     * [40 + place - 1] its places; the other runners: [12] how many [13] places summed [14] first; [17] steppings
     * back, [19] rounds a level vote was settled by the approvals, [20] ticks, [21] promises kept or broken, [22]
     * broken, [23] the winner's votes, [24] seat 0's places summed, [29] rounds that did not end.
     */
    static int[] run(int me, int others, int enter, boolean muted) {
        int[] v = new int[50];
        for (int seed = 1; seed <= 100; seed++) {
            VoteGather g = game(seed, me, others, enter, false);
            g.mute[0] = muted;
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (!g.over) {
                v[29]++;
                continue;
            }
            int ran = 0;
            for (int s = 0; s < P; s++) if (g.role[s] != VOTER) ran++;
            v[ran]++;
            if (g.role[0] != VOTER) {
                v[5]++;
                v[6] += g.place(0);
                if (g.place(0) == 1) v[7]++;
                if (g.last == 0) v[8]++;
                if (g.role[0] == GONE) v[9]++;
                v[30 + g.place(0) - 1]++;
            } else {
                v[10]++;
                v[11] += g.place(0);
                v[40 + g.place(0) - 1]++;
            }
            for (int s = 1; s < P; s++) if (g.role[s] != VOTER) {
                v[12]++;
                v[13] += g.place(s);
                if (g.place(s) == 1) v[14]++;
            }
            v[17] += g.quits;
            if (g.split) v[19]++;
            v[20] += ticks;
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) v[21]++;
                if (g.pact.state[p] == Pact.BROKEN) v[22]++;
            }
            v[23] += g.votes[g.elected];
            v[24] += g.place(0);
        }
        return v;
    }

    static String spread(int[] v, int at) {
        String s = "";
        for (int i = 0; i < P; i++) s += (i > 0 ? " " : "") + v[at + i];
        return s;
    }

    static String line(int[] v) {
        return "나선 사람이 둘 " + v[2] + "판 셋 " + v[3] + "판 넷 " + v[4] + "판, 0번 자리가 나선 " + v[5] + "판 평균 " + avg(v[6], v[5]) + "등 (1등 " + v[7] + " 꼴찌 " + v[8] + " 물러남 " + v[9] + ", 1등부터 " + spread(v, 30) + "), 안 나선 " + v[10] + "판 평균 "
            + avg(v[11], v[10]) + "등 (1등부터 " + spread(v, 40) + "), 다른 나선 봇 평균 " + avg(v[13], v[12]) + "등 1등 " + v[14] + "번, 물러난 횟수 " + v[17] + ", 표가 같아 지지율로 가린 판 " + v[19] + ", 1등의 표 평균 " + avg(v[23], 100) + ", 판 길이 " + v[20] / 100
            + "틱, 약속 " + v[21] + "건 가운데 깨진 것 " + v[22] + "건" + (v[29] > 0 ? ", 안 끝난 판 " + v[29] : "");
    }

    static String series(int me, int others, int enter) {
        return (me == others ? Hub.LEVELS[me] + " 열" : Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 아홉") + (enter < 0 ? "" : enter == 1 ? ", 0번 자리가 늘 나섬" : ", 0번 자리가 안 나섬") + " 100판: " + line(run(me, others, enter, false));
    }

    // ---- the key list, as ticks ----
    /** keys/g73-vote-gather.keys without its comments and its first line (the way from the logo to the round, whose last 2 s are the round's first 20 ticks). */
    static final String KEYLIST = "NUM6:1 NUM5:1.5 STAR:1 NUM5:1 NUM5:2.5 HASH:1.5 HASH:1 NUM7:1.5 NUM7:1 "
        + "NUM5:0.8 NUM6:0.6 NUM2:0.6 NUM2:0.6 NUM5:0.8 NUM6:0.6 NUM5:0.8 NUM6:0.6 NUM5:0.8 NUM6:0.6 NUM8:0.6 NUM5:0.8 WAIT:3 WAIT:3 WAIT:3 WAIT:3 WAIT:3 WAIT:2 "
        + "STAR:1 NUM5:1 NUM5:2.5 NUM4:0.6 NUM5:0.8 NUM4:0.6 NUM5:0.8 HASH:1.5 HASH:1 WAIT:3 WAIT:3 WAIT:3 WAIT:3 WAIT:3 WAIT:3 WAIT:3 WAIT:3 WAIT:2 "
        + "NUM6:0.6 NUM5:0.8 NUM6:0.6 NUM5:0.8 NUM2:0.6 NUM5:0.8 "
        + "NUM4:1.5 NUM6:1.5 HASH:1.5 HASH:1.5 NUM7:1.5 NUM7:1.5 " + waits(16) + "WAIT:3";

    static String waits(int n) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < n; i++) s.append("WAIT:3 ");
        return s.toString();
    }

    /** The key list on disk without its comments and its first line: beside the build's test classes (out/test), or under the folder the check is run from. Null if it is not there to read. */
    static String onDisk() {
        try {
            java.io.File f = new java.io.File(new java.io.File(VoteGatherCheck.class.getProtectionDomain().getCodeSource().getLocation().toURI()), "../../keys/g73-vote-gather.keys");
            if (!f.isFile()) f = new java.io.File("keys/g73-vote-gather.keys");
            if (!f.isFile()) return null;
            String[] lines = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8").split("\n");
            StringBuffer body = new StringBuffer();
            for (int i = 0, n = 0; i < lines.length; i++) if (lines[i].trim().length() > 0 && lines[i].charAt(0) != '#' && n++ > 0) body.append(lines[i].trim()).append(' ');
            return body.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    /** Plays the key list into a round: {ticks when it was over (-1 = never), the tick of the last 5, ticks the last screen stood, 1 if the person ran, chips the person handed out, promises the person asked for}. */
    static int[] playList(long seed) {
        VoteGather g = game(seed, -1, Game.NORMAL);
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
            for (int t = 0; t < turns; t++) {
                if (g.over) continue;
                while (g.busy) PlayCheck.turn(g);
                if (g.phase == VoteGather.P_REVEAL) shown++;
                PlayCheck.turn(g);
                ticks++;
                if (g.over) end = ticks;
            }
        }
        int asked = 0;
        for (int p = 0; p < g.pact.np; p++) if (g.pact.from[p] == 0) asked++;
        return new int[] {end, lastFire, shown, g.role[0] == VOTER ? 0 : 1, sum(g.got[0]), asked};
    }

    public static void main(String[] args) {
        final int STRETCHES = VoteGather.STRETCHES, CHIPS = VoteGather.CHIPS;

        // ---- (1) most votes is first, the fewest of the runners is last ----
        int[] three = {1, 4, 7};
        VoteGather g = laid(three);
        cast(g, three, new int[] {3, 5, 2});
        boolean counted = g.elected == 4 && g.last == 7 && g.votes[1] == 3 && g.votes[4] == 5 && g.votes[7] == 2 && g.place(4) == 1 && g.place(7) == P && g.place(1) > 1 && g.place(1) < P && g.phase == VoteGather.P_REVEAL;
        String shape = places(g);
        g = laid(three);
        cast(g, three, new int[] {1, 2, 7});
        counted &= g.elected == 7 && g.last == 1 && g.place(7) == 1 && g.place(1) == P;
        int rounds = 0, wrongCount = 0, wrongVote = 0, unended = 0, lowest = P, quitRounds = 0;
        for (int seed = 1; seed <= 60; seed++, rounds++) {
            g = game(seed, seed % 3, (seed + 1) % 3);
            if (!finish(g)) unended++;
            int[] n = new int[P];
            for (int s = 0; s < P; s++) {
                if (g.role[g.vote[s]] != RUN || g.role[s] == RUN && g.vote[s] != s) wrongVote++;
                n[g.vote[s]]++;
            }
            for (int s = 0; s < P; s++) {
                if (n[s] != g.votes[s]) wrongCount++;
                if (g.role[s] != RUN) continue;
                if (n[s] > n[g.elected] || n[s] < n[g.last]) wrongCount++;
            }
            if (g.place(g.elected) != 1 || g.place(g.last) != P || g.elected == g.last) wrongCount++;
            lowest = Math.min(lowest, g.standing());
            if (g.quits > 0) quitRounds++;
        }
        ok(counted && unended == 0 && wrongCount == 0 && wrongVote == 0,
            "(1) 가장 많은 표가 1등, 나선 사람 중 가장 적은 표가 꼴찌: 셋이 나서 3표 5표 2표를 받으면 5표가 1등이고 2표가 10등이다 (자리별 등수 " + shape + ", X 는 10등). 1표 2표 7표면 7표가 1등, 1표가 꼴찌다. 봇 " + rounds + "판에서 열 표가 모두 서 있는 나선 사람에게 갔고 나선 사람은 저를 찍었으며(어긋난 표 "
                + wrongVote + "), 1등은 가장 많이, 꼴찌는 서 있는 사람 중 가장 적게 받았다 (어긋난 것 " + wrongCount + ")");

        // ---- (2) stepping back ----
        g = laid(three);
        g.quit(7);
        cast(g, new int[] {1, 4}, new int[] {6, 4});
        boolean back = g.role[7] == GONE && g.votes[7] == 0 && g.elected == 1 && g.last == 4 && g.place(7) > 1 && g.place(7) < P && g.place(7) == g.place(0) && "물러남 ".equals(g.note(7).substring(0, 4));
        String backShape = places(g);
        g = laid(three); // the approvals before the last stretch closes: 1 trails both others by three, by two, and with only two standing
        g.polls = LAST;
        g.poll[LAST - 1][1] = 1;
        g.poll[LAST - 1][4] = 4;
        g.poll[LAST - 1][7] = 5;
        boolean trails = g.quits(1) && !g.quits(4) && !g.quits(7);
        g.poll[LAST - 1][1] = 2;
        g.poll[LAST - 1][7] = 4;
        boolean near = !g.quits(1);
        g.poll[LAST - 1][1] = 1;
        g.stretch = LAST - 1;
        boolean early = !g.quits(1);
        g.stretch = LAST;
        g.role[7] = GONE;
        boolean two = !g.quits(1);
        g.role[7] = RUN;
        g.bot[1] = Game.EASY;
        boolean easyStays = !g.quits(1);
        // the person: 0 twice steps back, any other key between lets go, and with two standing 0 does nothing
        boolean mine = false, held = false;
        String myShape = "";
        for (int seed = 1; seed <= 40 && !mine; seed++) {
            g = quiet(seed, -1, Game.NORMAL);
            press(g, '6');
            press(g, '5');
            if (!to(g, VoteGather.P_GIVE, 0) || g.standing() < 3) continue;
            press(g, '0');
            boolean armed = g.armed && g.role[0] == RUN;
            press(g, '4');
            press(g, '0');
            armed &= g.armed && g.role[0] == RUN;
            press(g, '0');
            boolean gone = g.role[0] == GONE && g.busy && g.quits == 1;
            finish(g);
            mine = armed && gone && g.elected != 0 && g.last != 0 && g.place(0) > 1 && g.place(0) < P && g.note(0).equals("물러남");
            myShape = "시드 " + seed + ", 내 등수 " + g.place(0) + "등";
            VoteGather h = quiet(seed, -1, Game.NORMAL);
            press(h, '6');
            press(h, '5');
            to(h, VoteGather.P_GIVE, 0);
            for (int s = 1; s < P && h.standing() > 2; s++) if (h.role[s] == RUN) h.role[s] = GONE;
            press(h, '0');
            press(h, '0');
            held = h.standing() == 2 && h.role[0] == RUN && !h.armed;
        }
        ok(back && trails && near && early && two && easyStays && mine && held && lowest >= 2 && quitRounds > 0,
            "(2) 물러난 사람은 1등도 꼴찌도 아니다: 셋 가운데 하나가 물러나고 남은 둘이 6표 4표면 4표가 꼴찌이고 물러난 자리는 뽑힌 사람의 칩이 없는 뽑는 사람과 같은 등수다 (" + backShape + "). 봇은 마지막 구간에 다른 나선 사람 모두에게 지지율 " + VoteGather.STEP_BACK
                + "칸 이상 뒤질 때만 물러나고(두 칸 차, 앞 구간, 둘만 남았을 때, 쉬움은 아니다) 내가 0 을 두 번 누르면 물러난다 (" + myShape + ", 사이에 다른 키를 누르면 풀린다). 둘만 서 있으면 0 이 듣지 않는다. 봇 " + rounds + "판에서 끝까지 선 사람은 적어도 " + lowest + "명이고 물러남이 나온 판은 "
                + quitRounds + "판이다");

        // ---- (3) only the winner's chips are points ----
        int[] pair = {1, 4};
        g = laid(pair);
        g.got[1][2] = 5;
        g.got[1][3] = 2;
        g.got[1][6] = 2;
        g.got[4][5] = 9;
        g.got[4][3] = 7;
        cast(g, pair, new int[] {6, 4});
        String first = places(g);
        boolean chips = g.elected == 1 && g.place(2) == 2 && g.place(3) == 3 && g.place(6) == 3 && g.place(5) == 5 && g.place(0) == 5 && g.place(4) == P && g.note(2).startsWith("칩 5 ") && g.note(5).startsWith("칩 0 ") && g.note(1).startsWith("표 6 ");
        g.got[4][5] = 0;
        g.got[4][0] = 20;
        chips &= places(g).equals(first); // the loser's chips, whoever holds them, change nothing
        g = laid(pair);
        g.got[1][2] = 5;
        g.got[1][3] = 2;
        g.got[1][6] = 2;
        g.got[4][5] = 9;
        g.got[4][3] = 7;
        cast(g, pair, new int[] {4, 6});
        chips &= g.elected == 4 && g.place(5) == 2 && g.place(3) == 3 && g.place(2) == 4 && g.place(1) == P;
        ok(chips, "(3) 뽑힌 사람의 칩만 점수다: 1번이 뽑히면 1번의 칩을 다섯 개, 두 개, 두 개 든 자리가 2등, 3등, 3등이고 4번의 칩 아홉 개만 든 자리는 한 개도 없는 자리와 같은 5등이다 (" + first + "). 진 사람의 칩을 스무 개로 바꿔도 등수가 그대로이고, 같은 칩에서 4번이 뽑히면 4번의 칩 순으로 뒤집힌다 (" + places(g)
            + ")");

        // ---- (4) twenty chips a runner ----
        int runners = 0, wrongChips = 0, spent = 0;
        for (int seed = 1; seed <= 60; seed++) {
            g = game(seed, seed % 3, (seed + 1) % 3);
            finish(g);
            for (int s = 0; s < P; s++) {
                int gave = sum(g.got[s]);
                if (g.role[s] == VOTER) {
                    if (gave != 0 || g.left[s] != 0) wrongChips++;
                    continue;
                }
                runners++;
                spent += gave;
                if (gave + g.left[s] != CHIPS || g.left[s] < 0 || gave > CHIPS) wrongChips++;
                for (int o = 0; o < P; o++) if (g.got[s][o] < 0 || g.got[s][o] > 0 && o == s) wrongChips++;
            }
        }
        g = quiet(3, -1, Game.NORMAL);
        press(g, '6');
        press(g, '5');
        to(g, VoteGather.P_GIVE, 0);
        boolean start = g.left[0] == CHIPS && g.amt == 1;
        press(g, '5');
        boolean one = g.left[0] == CHIPS - 1 && g.now[0][g.cur] == 1;
        for (int k = 0; k < 30; k++) press(g, '2');
        boolean capped = g.amt == CHIPS - 1;
        press(g, '6');
        press(g, '5');
        boolean all = g.left[0] == 0 && sum(g.now[0]) == CHIPS;
        for (int k = 0; k < 5; k++) {
            press(g, '2');
            press(g, '5');
        }
        boolean none = g.left[0] == 0 && sum(g.now[0]) == CHIPS && g.amt == 1;
        finish(g);
        VoteGather h = quiet(3, -1, Game.NORMAL); // five handed out in the first stretch: the other fifteen are there in the second
        press(h, '6');
        press(h, '5');
        to(h, VoteGather.P_GIVE, 0);
        for (int k = 0; k < 5; k++) press(h, '5');
        boolean carried = to(h, VoteGather.P_GIVE, 1) && h.left[0] == CHIPS - 5 && sum(h.got[0]) == 5;
        ok(wrongChips == 0 && runners >= 150 && start && one && capped && all && none && sum(g.got[0]) == CHIPS && g.left[0] == 0 && carried,
            "(4) 한 사람 칩 " + CHIPS + "개: 봇 60판의 나선 자리 " + runners + "개 모두 준 칩과 남은 칩의 합이 " + CHIPS + "이고(준 칩 평균 " + avg(spent, runners) + "개, 어긋난 것 " + wrongChips + ") 안 나선 자리는 준 칩이 없다. 내가 나서면 " + CHIPS
                + "개로 시작해 5 한 번에 한 개가 나가고, 2 를 서른 번 눌러도 줄 수는 남은 " + (CHIPS - 1) + "개까지만 오르며, 다 준 뒤에는 5 를 눌러도 더 나가지 않는다. 첫 구간에 다섯 개만 주면 둘째 구간에 열다섯 개가 남아 있다");

        // ---- (5) level votes go by the last approvals ----
        g = laid(pair);
        g.poll[LAST][1] = 4;
        g.poll[LAST][4] = 6;
        cast(g, pair, new int[] {5, 5});
        boolean byLast = g.elected == 4 && g.last == 1 && g.split;
        g = laid(pair);
        g.poll[LAST][1] = 6;
        g.poll[LAST][4] = 4;
        cast(g, pair, new int[] {5, 5});
        byLast &= g.elected == 1 && g.last == 4 && g.split;
        g = laid(pair); // level in the last approvals too: the ones before
        g.poll[LAST][1] = g.poll[LAST][4] = 5;
        g.poll[LAST - 1][1] = 3;
        g.poll[LAST - 1][4] = 7;
        cast(g, pair, new int[] {5, 5});
        boolean byEarlier = g.elected == 4 && g.last == 1;
        g = laid(pair); // level all the way: the order the runners are listed in
        cast(g, pair, new int[] {5, 5});
        boolean byOrder = g.elected == (g.rank[1] < g.rank[4] ? 1 : 4);
        g = laid(three); // the fewest level as well: the one behind in the last approvals is last
        g.poll[LAST][1] = 3;
        g.poll[LAST][4] = 2;
        g.poll[LAST][7] = 5;
        cast(g, three, new int[] {2, 2, 6});
        boolean lastToo = g.elected == 7 && g.last == 4 && !g.split;
        g = laid(pair);
        g.poll[LAST][1] = 4;
        g.poll[LAST][4] = 6;
        cast(g, pair, new int[] {6, 4});
        boolean clear = g.elected == 1 && !g.split; // not level: the approvals do not come into it
        ok(byLast && byEarlier && byOrder && lastToo && clear,
            "(5) 표가 같으면 마지막 지지율이 앞선 쪽: 둘이 5표씩일 때 마지막 지지율이 40% 대 60%면 60%가 1등이고 뒤집으면 1등도 뒤집힌다. 마지막 지지율도 같으면 그 앞 구간의 지지율, 그것도 같으면 판에 적힌 순서다. 꼴찌를 가릴 2표 2표도 지지율이 뒤진 쪽이 꼴찌다. 6표 대 4표면 지지율이 뒤져도 6표가 1등이다");

        // ---- information: a bot's decisions with the hidden things changed behind its back ----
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
        ok(seen[0][0] > 900 && seen[0][1] > seen[0][0] && seen[0][2] == 0, "정보 구조: 나선 봇의 판단 입력에 남의 성향과 남이 준 칩이 없다 — 봇 40판에서 나선 봇이 칩을 나누거나 물러날 때마다 그 봇만 빼고 다른 자리들의 성향과 취향, 다른 나선 사람이 준 칩, 뽑는 자리들의 속마음을 몰래 돌려 놓아도(지지율은 그대로) 칩을 주는 자리와 수가 같다 (견준 판단 "
            + seen[0][0] + "번, 바꿔 넣은 값 " + seen[0][1] + "개, 달라진 판단 " + seen[0][2] + ")");
        ok(seen[1][0] > 3000 && seen[1][1] > seen[1][0] && seen[1][2] == 0, "정보 구조: 뽑는 봇의 판단 입력에 남이 받은 칩과 남의 성향이 없다 — 뽑는 봇이 지지율에 답하고 표를 낼 때마다 그 봇만 빼고 다른 자리가 받은 칩, 성향, 취향, 속마음과 표를 몰래 돌려 놓아도 그 봇이 찍는 사람이 같다 (견준 판단 " + seen[1][0]
            + "번, 바꿔 넣은 값 " + seen[1][1] + "개, 달라진 판단 " + seen[1][2] + ")");
        int endsApart = 0, pairs = 0;
        for (int seed = 1; seed <= 30; seed++, pairs++) { // and the change means something: the same seed played out with the hidden things changed ends otherwise
            VoteGather a = quiet(seed, Game.NORMAL, Game.NORMAL), b = quiet(seed, Game.NORMAL, Game.NORMAL);
            to(a, VoteGather.P_POLL, 0);
            to(b, VoteGather.P_POLL, 0);
            int x = 0;
            while (a.role[x] != RUN) x++;
            swap(b, x);
            finish(a);
            finish(b);
            String va = "", vb = "";
            for (int s = 0; s < P; s++) {
                va += a.votes[s] + "," + a.place(s) + " ";
                vb += b.votes[s] + "," + b.place(s) + " ";
            }
            if (a.elected != b.elected || !va.equals(vb)) endsApart++;
        }
        ok(endsApart > pairs / 2, "정보 구조: 바꿔 넣은 것은 판에 뜻이 있다 — 같은 시드에서 첫 지지율이 뜬 뒤 나선 봇 하나만 빼고 성향과 받은 칩을 돌려 놓은 채 끝까지 두면 " + pairs + "판 가운데 " + endsApart + "판의 끝(뽑힌 사람, 표 수, 등수)이 달라진다");

        // ---- information: the person's screen ----
        int shots = 0, apart = 0, movedShots = 0, shown = 0, ranRounds = 0, leftShots = 0, leftApart = 0, leftMoved = 0;
        rounds = 0;
        String where = "";
        for (int seed = 1; seed <= 12; seed++, rounds++) {
            g = game(seed, -1, seed % 3);
            Random keys = new Random(seed * 31);
            if (seed % 2 == 0) { // every other round the person runs
                press(g, '6');
                press(g, '5');
            }
            for (int n = 0; n < CAP && !g.over && g.phase < VoteGather.P_REVEAL; n++) {
                if (!g.busy) {
                    String shot = painted(g);
                    int[][][] saved = swap(g, 0);
                    if (saved[9][0][0] > 0) movedShots++;
                    if (!painted(g).equals(shot) && apart++ == 0) where = "시드 " + seed + " " + n + "째 바퀴";
                    restore(g, saved);
                    shots++;
                    int[] leftWas = (int[]) g.left.clone(); // what the other runners have left: never on the person's screen
                    int n2 = otherLeft(g, 0);
                    if (n2 > 0) leftShots++;
                    leftMoved += n2;
                    if (!painted(g).equals(shot)) leftApart++;
                    System.arraycopy(leftWas, 0, g.left, 0, P);
                }
                step(g, keys);
            }
            if (g.role[0] != VOTER) ranRounds++;
            finish(g);
            String end = painted(g);
            int[][][] saved = swap(g, 0);
            if (!painted(g).equals(end)) shown++; // the votes and the temperaments are on the board now
            restore(g, saved);
        }
        ok(apart == 0 && movedShots == shots && shots > 3000 && shown == rounds && ranRounds > 0 && ranRounds < rounds,
            "정보 구조: 그리기 상태에 숨은 값이 없다 — 내가 준 칩과 받은 칩만 그대로 두고 남의 성향, 남이 주고받은 칩, 속마음과 표를 몰래 돌려 놓아도 밝히기 전까지 내 화면이 글자와 칠까지 같고(" + rounds + "판 " + shots + "장, 내가 나선 판 " + ranRounds + "), 밝히는 화면부터 달라진다 (" + shown + "판)"
                + (apart == 0 ? "" : " — 달라진 곳: " + where));

        g = game(4, -1, Game.NORMAL); // the person's own is on screen: a runner sees what it has left
        press(g, '6');
        press(g, '5');
        boolean ownLeft = to(g, VoteGather.P_GIVE, 0) && g.role[0] == RUN;
        String own = painted(g);
        g.left[0] -= 3;
        ownLeft &= !painted(g).equals(own);
        ok(seenLeft[0][0] > 900 && seenLeft[0][1] > seenLeft[0][0] / 3 && seenLeft[0][2] == 0 && seenLeft[1][0] > 3000 && seenLeft[1][1] > seenLeft[1][0] / 3 && seenLeft[1][2] == 0 && leftApart == 0 && leftShots > 3000 && ownLeft,
            "정보 구조: 나선 사람의 남은 칩은 제 것만 안다 — 나선 봇이 칩을 나누거나 물러날 때마다 다른 나선 자리들의 남은 칩을 꾸며 넣어도 판단이 같고(견준 판단 " + seenLeft[0][0] + "번, 바꿔 넣은 값 " + seenLeft[0][1] + "개, 달라진 판단 " + seenLeft[0][2]
                + "), 뽑는 봇이 지지율에 답하고 표를 낼 때마다 나선 자리 모두의 남은 칩을 꾸며 넣어도 찍는 사람이 같다(견준 판단 " + seenLeft[1][0] + "번, 바꿔 넣은 값 " + seenLeft[1][1] + "개, 달라진 판단 " + seenLeft[1][2] + "). 내 화면에도 남의 남은 칩은 없다(" + leftShots
                + "장에서 꾸며 넣은 값 " + leftMoved + "개, 어긋난 화면 " + leftApart + "장). 내가 나섰을 때 내 남은 칩은 화면에 있다(바꾸면 달라진다)");

        // ---- promises ----
        int words = 0, wordReds = 0;
        String wordWrong = "";
        for (int seed = 1; seed <= 40 && words < 12; seed++) {
            String w = "";
            int[] voted = new int[4], states = new int[4], trust = new int[4];
            int x = -1, y = -1, v = -1;
            for (int how = 0; how < 4 && w.length() == 0; how++) { // 0 2 no word, 1 a word kept, 3 a word broken; 0 1 the voter holds the other runner's chips, 2 3 the asker's
                g = quiet(seed, Game.NORMAL, Game.NORMAL);
                if (!to(g, VoteGather.P_POLL, LAST)) {
                    w = "마지막 지지율까지 가지 못했다";
                    break;
                }
                x = y = v = -1;
                for (int s = P - 1; s >= 0; s--) {
                    if (g.role[s] == VOTER) v = s;
                    else if (g.role[s] == RUN && y < 0) y = s;
                    else if (g.role[s] == RUN) x = s;
                }
                Pact p = g.pact;
                for (int s = 0; s < P; s++) g.got[s][v] = g.since[s][v] = g.opening[s][v] = 0;
                p.temper[v] = Pact.LOYAL;
                int q = -1;
                if (how == 1 || how == 3) {
                    g.got[y][v] = 5; // asked while the asker's chips are all it holds: taken
                    if (p.ask(y, v, ASK) != Pact.YES) w = "의리형 자리가 제안을 받지 않았다";
                    q = p.last;
                    if (how == 3) {
                        p.temper[v] = Pact.FICKLE;
                        p.roll[q] = 4; // a number that breaks
                    }
                }
                g.got[y][v] = how < 2 ? 0 : 9;
                g.got[x][v] = how < 2 ? 9 : 0;
                if (!finish(g)) w = "판이 끝나지 않았다";
                voted[how] = g.vote[v];
                states[how] = q < 0 ? -1 : p.state[q];
                trust[how] = p.trust[y][v];
            }
            words++;
            if (w.length() == 0 && !(voted[0] == x && voted[1] == y && states[1] == Pact.KEPT && trust[1] == 1 && voted[2] == y && voted[3] != y && states[3] == Pact.BROKEN && trust[3] == -2))
                w = "남의 칩만 든 자리: 약속 없이 " + voted[0] + ", 지키는 자리 " + voted[1] + " (약속 " + states[1] + ", 믿음 " + trust[1] + ") / 청한 사람의 칩만 든 자리: 약속 없이 " + voted[2] + ", 깨는 자리 " + voted[3] + " (약속 " + states[3] + ", 믿음 " + trust[3] + "), 청한 사람 " + y + " 다른 사람 " + x;
            if (w.length() > 0 && wordReds++ == 0) wordWrong = "시드 " + seed + ": " + w;
        }
        ok(words >= 8 && wordReds == 0, "약속의 뜻: 「나를 찍어 줘요」 — 다른 나선 사람의 칩만 아홉 개 든 뽑는 봇은 약속이 없으면 그 사람을 찍고, 약속을 지키는 자리(의리형)는 칩이 없어도 청한 사람을 찍는다(지킨 약속, 청한 사람의 믿음 +1). 청한 사람의 칩만 든 자리는 약속이 없으면 청한 사람을 찍지만 깨기로 한 자리(변덕형, 깨는 수)는 약속과 반대로 다른 사람을 찍는다(깨진 약속, 믿음 -2) ("
            + words + "판" + (wordReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + wordReds + ", 첫 판 " + wordWrong) + ")");

        // ---- the same seed and the same keys: the same promises with the same outcomes ----
        int same = 0, made = 0, talked = 0, settled = 0;
        for (int seed = 1; seed <= 8; seed++) {
            VoteGather a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            if (seed % 2 == 0) {
                char[] in = {'6', '5'};
                for (int k = 0; k < in.length; k++) {
                    press(a, in[k]);
                    press(b, in[k]);
                }
            }
            for (int n = 0; n < CAP && !a.over; n++) {
                if (!a.busy && a.phase == VoteGather.P_GIVE && (a.time == VoteGather.GIVE_T - 3 || a.wait == VoteGather.WATCH_T - 3)) { // 말 걸기 as a stretch begins: the first seat, its line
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
        int longest = 0, ended = 0, stayed = 0, byChips = 0, longestRun = 0, endedRun = 0;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, Game.NORMAL);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (g.over) ended++;
            if (g.role[0] == VOTER) stayed++;
            if (g.vote[0] == g.most(0)) byChips++;
            longest = Math.max(longest, ticks);
            g = game(seed, -1, Game.NORMAL); // and running, with nothing pressed after that
            press(g, '6');
            press(g, '5');
            for (ticks = 0; !g.over && ticks < CAP;) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (g.over && g.role[0] == RUN && g.left[0] == CHIPS) endedRun++;
            longestRun = Math.max(longestRun, ticks);
        }
        int worst = VoteGather.ENTER_T + STRETCHES * (Math.max(VoteGather.GIVE_T, VoteGather.WATCH_T + VoteGather.HOLD_T) + VoteGather.POLL_T) + VoteGather.VOTE_T + VoteGather.REVEAL_T;
        ok(ended == 20 && stayed == 20 && byChips == 20 && endedRun == 20 && longest <= 3600 && longestRun <= 3600 && worst <= 3600,
            "시간 초과: 아무 키도 누르지 않아도 판이 끝난다 — 나설지는 8초 뒤 안 나섬, 구간은 30초 뒤 닫히고 남은 칩은 다음 구간으로 가며, 마지막 표는 10초 뒤 칩을 가장 많이 준 사람에게 간다(스무 판 모두). 스무 판 가운데 가장 긴 판 " + longest + "틱, 나서기만 하고 손을 뗀 판은 " + longestRun
                + "틱(칩 " + CHIPS + "개가 그대로 남는다), 모든 시계가 다 차는 가장 나쁜 경우도 " + worst + "틱으로 3600틱(6분) 안이다");

        int[] list = playList(73), list2 = playList(7);
        int earliest = STRETCHES * (VoteGather.GIVE_T + VoteGather.POLL_T);
        String disk = onDisk();
        ok(list[0] > 0 && list2[0] > 0 && list[1] < earliest && list[2] >= 70 && list2[2] >= 70 && list[3] == 1 && list2[3] == 1 && list[4] > 0 && list[5] + list2[5] > 0 && (disk == null || disk.equals(KEYLIST)) && VoteGather.REVEAL_T >= 70,
            "키 목록: keys/g73-vote-gather.keys 를 틱으로 옮겨 넣으면 예외 없이 판이 끝난다 (두 시드에서 " + list[0] + "틱, " + list2[0] + "틱). 그 키로 나는 나서서 칩 " + list[4] + "개, " + list2[4] + "개를 나눠 주고 말을 " + list[5] + "번, " + list2[5] + "번 건다. 마지막 5 는 "
                + list[1] + "틱째로, 내가 나선 판이 끝날 수 있는 가장 이른 때(세 구간의 시계와 지지율 " + earliest + "틱)보다 앞이다. 밝히는 연출은 " + list[2] + "틱 이어진다" + (disk == null ? " (키 목록 파일은 이 자리에서 못 읽어 박아 둔 사본으로 봤다)" : " (파일이 시험에 박아 둔 사본과 같다)"));

        // ---- determinism ----
        int sameEnds = 0;
        for (int seed = 1; seed <= 6; seed++) {
            VoteGather a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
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
        ok(sameEnds == 6, "결정론: 같은 시드와 같은 키로 두 번 둔 여섯 판이 끝까지 같다 (칩, 지지율, 표, 약속, 등수, 마지막 화면 — " + sameEnds + "/6)");

        // ---- the result card's line fits beside a name ----
        int widest = 0;
        String wide = "";
        for (int seed = 1; seed <= 60; seed++) {
            g = game(seed, seed % 4 == 0 ? -1 : seed % 3, (seed + 1) % 3);
            finish(g);
            for (int s = 0; s < P; s++) {
                int w = javax.microedition.lcdui.Font.getDefaultFont().stringWidth(g.note(s));
                if (w > widest) {
                    widest = w;
                    wide = g.note(s);
                }
            }
        }
        ok(widest <= 84, "결과 카드의 한 줄은 이름 옆 84px 안이다: 60판에서 가장 넓은 줄이 「" + wide + "」 " + widest + "px");

        // ---- the bots ----
        String[] lines = {series(Game.EASY, Game.EASY, -1), series(Game.NORMAL, Game.NORMAL, -1), series(Game.HARD, Game.HARD, -1), series(Game.HARD, Game.NORMAL, 1), series(Game.NORMAL, Game.NORMAL, 1), series(Game.NORMAL, Game.EASY, 1),
            series(Game.EASY, Game.EASY, 1),
            "약속 있음 대 없음 (보통 열, 같은 시드 100판, 0번 자리가 늘 나섬): 약속을 쓰는 자리 — " + line(run(Game.NORMAL, Game.NORMAL, 1, false)) + " / 약속을 안 쓰는 자리 — " + line(run(Game.NORMAL, Game.NORMAL, 1, true)),
            "약속 있음 대 없음 (보통 열, 같은 시드 100판, 0번 자리가 안 나섬): 약속을 쓰는 자리 — " + line(run(Game.NORMAL, Game.NORMAL, 0, false)) + " / 약속을 안 쓰는 자리 — " + line(run(Game.NORMAL, Game.NORMAL, 0, true)),
        };
        ok(lines[1].equals(series(Game.NORMAL, Game.NORMAL, -1)), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < lines.length; i++) ok(lines[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + lines[i]);
        int[] hard = run(Game.HARD, Game.NORMAL, 1, false), normal = run(Game.NORMAL, Game.NORMAL, 1, false), overEasy = run(Game.NORMAL, Game.EASY, 1, false), easy = run(Game.EASY, Game.EASY, 1, false);
        ok(hard[6] < normal[6] && hard[7] > normal[7] && hard[6] * hard[12] < hard[13] * hard[5], "    어려움 봇은 보통 봇 아홉 사이에서 나섰을 때 보통 봇보다 낫다: 평균 " + avg(hard[6], hard[5]) + "등 대 " + avg(normal[6], normal[5]) + "등, 1등 " + hard[7] + " 대 " + normal[7] + " (같은 판의 다른 나선 보통 봇은 평균 "
            + avg(hard[13], hard[12]) + "등). 뽑는 자리의 표는 성향이 정하므로 수준 차는 나선 자리에서만 난다");
        ok(overEasy[6] < easy[6] && overEasy[7] > easy[7], "    보통 봇은 쉬움 봇 아홉 사이에서 나섰을 때 쉬움 봇보다 낫다: 평균 " + avg(overEasy[6], overEasy[5]) + "등 대 " + avg(easy[6], easy[5]) + "등, 1등 " + overEasy[7] + " 대 " + easy[7]);
        int[] with = run(Game.NORMAL, Game.NORMAL, 1, false), without = run(Game.NORMAL, Game.NORMAL, 1, true), stay = run(Game.NORMAL, Game.NORMAL, 0, false), stayMute = run(Game.NORMAL, Game.NORMAL, 0, true);
        System.out.println("     약속 있음 대 없음, 차: 나선 자리는 평균 " + avg(with[6], with[5]) + "등 대 " + avg(without[6], without[5]) + "등, 1등 " + with[7] + " 대 " + without[7] + " (약속한 표가 한 판에 " + avg(with[21], 100) + "건꼴로 가려진다). 안 나선 자리는 평균 "
            + avg(stay[11], stay[10]) + "등 대 " + avg(stayMute[11], stayMute[10]) + "등 (나선 봇은 제게 약속한 자리에 칩을 먼저 준다)");
        int[] cut = run(Game.NORMAL, Game.NORMAL, -1, false);
        int topRan = 0, topStayed = 0;
        for (int i = 0; i < P; i++) {
            topRan = Math.max(topRan, cut[30 + i]);
            topStayed = Math.max(topStayed, cut[40 + i]);
        }
        ok(cut[2] > 0 && cut[3] > 0 && cut[4] > 0 && cut[19] < 50 && cut[17] > 0 && cut[7] > 0 && cut[8] > 0 && topRan * 10 < 9 * cut[5] && topStayed * 10 < 9 * cut[10] && cut[29] == 0,
            "    자리를 줄인 판의 값: 세부기획 문서의 처분(열 명, 뽑는 사람을 둘 줄임, 나서는 봇 둘이나 셋, 칩 " + CHIPS + "개)을 보통 열 100판으로 재니 나선 사람이 둘 " + cut[2] + "판 셋 " + cut[3] + "판 넷 " + cut[4] + "판, 물러난 횟수 " + cut[17] + ", 표가 같아 지지율로 가린 판 " + cut[19]
                + "판이고 0번 자리의 등수는 나선 " + cut[5] + "판에서 1등부터 " + spread(cut, 30) + ", 안 나선 " + cut[10] + "판에서 " + spread(cut, 40) + " 으로 퍼진다. 어느 조건도 0번이 아니고 한 등수가 90% 를 넘지 않아 처분 값을 그대로 둔다");
        if (bad > 0) System.exit(1);
    }

    static final String[] PINNED = {
        "쉬움 열 100판: 나선 사람이 둘 24판 셋 50판 넷 26판, 0번 자리가 나선 51판 평균 6.84등 (1등 13 꼴찌 14 물러남 0, 1등부터 13 0 0 0 0 0 2 16 6 14), 안 나선 49판 평균 3.97등 (1등부터 0 13 11 6 8 5 6 0 0 0), 다른 나선 봇 평균 6.37등 1등 87번, 물러난 횟수 0, 표가 같아 지지율로 가린 판 21, 1등의 표 평균 4.93, 판 길이 430틱, 약속 240건 가운데 깨진 것 29건",
        "보통 열 100판: 나선 사람이 둘 24판 셋 50판 넷 26판, 0번 자리가 나선 51판 평균 5.84등 (1등 20 꼴찌 12 물러남 12, 1등부터 20 0 0 0 0 0 0 13 6 12), 안 나선 49판 평균 4.30등 (1등부터 0 14 11 0 2 15 6 1 0 0), 다른 나선 봇 평균 6.64등 1등 80번, 물러난 횟수 56, 표가 같아 지지율로 가린 판 29, 1등의 표 평균 5.42, 판 길이 430틱, 약속 254건 가운데 깨진 것 30건",
        "어려움 열 100판: 나선 사람이 둘 24판 셋 50판 넷 26판, 0번 자리가 나선 51판 평균 4.74등 (1등 20 꼴찌 9 물러남 8, 1등부터 20 0 0 0 0 22 0 0 0 9), 안 나선 49판 평균 3.79등 (1등부터 0 27 0 0 0 22 0 0 0 0), 다른 나선 봇 평균 5.85등 1등 80번, 물러난 횟수 42, 표가 같아 지지율로 가린 판 31, 1등의 표 평균 5.07, 판 길이 430틱, 약속 190건 가운데 깨진 것 36건",
        "어려움 하나와 보통 아홉, 0번 자리가 늘 나섬 100판: 나선 사람이 둘 0판 셋 49판 넷 51판, 0번 자리가 나선 100판 평균 2.85등 (1등 77 꼴찌 11 물러남 0, 1등부터 77 0 0 0 0 0 0 10 2 11), 안 나선 0판 평균 -등 (1등부터 0 0 0 0 0 0 0 0 0 0), 다른 나선 봇 평균 7.18등 1등 23번, 물러난 횟수 98, 표가 같아 지지율로 가린 판 27, 1등의 표 평균 5.18, 판 길이 430틱, 약속 173건 가운데 깨진 것 33건",
        "보통 열, 0번 자리가 늘 나섬 100판: 나선 사람이 둘 0판 셋 49판 넷 51판, 0번 자리가 나선 100판 평균 6.59등 (1등 31 꼴찌 31 물러남 19, 1등부터 31 0 0 0 0 0 0 24 14 31), 안 나선 0판 평균 -등 (1등부터 0 0 0 0 0 0 0 0 0 0), 다른 나선 봇 평균 6.76등 1등 69번, 물러난 횟수 66, 표가 같아 지지율로 가린 판 28, 1등의 표 평균 5.05, 판 길이 430틱, 약속 260건 가운데 깨진 것 39건",
        "보통 하나와 쉬움 아홉, 0번 자리가 늘 나섬 100판: 나선 사람이 둘 0판 셋 49판 넷 51판, 0번 자리가 나선 100판 평균 4.05등 (1등 58 꼴찌 9 물러남 9, 1등부터 58 0 0 0 1 1 9 15 7 9), 안 나선 0판 평균 -등 (1등부터 0 0 0 0 0 0 0 0 0 0), 다른 나선 봇 평균 7.68등 1등 42번, 물러난 횟수 9, 표가 같아 지지율로 가린 판 29, 1등의 표 평균 4.51, 판 길이 430틱, 약속 252건 가운데 깨진 것 59건",
        "쉬움 열, 0번 자리가 늘 나섬 100판: 나선 사람이 둘 0판 셋 49판 넷 51판, 0번 자리가 나선 100판 평균 6.95등 (1등 25 꼴찌 29 물러남 0, 1등부터 25 0 0 0 0 0 3 28 15 29), 안 나선 0판 평균 -등 (1등부터 0 0 0 0 0 0 0 0 0 0), 다른 나선 봇 평균 6.49등 1등 75번, 물러난 횟수 0, 표가 같아 지지율로 가린 판 21, 1등의 표 평균 4.46, 판 길이 430틱, 약속 266건 가운데 깨진 것 41건",
        "약속 있음 대 없음 (보통 열, 같은 시드 100판, 0번 자리가 늘 나섬): 약속을 쓰는 자리 — 나선 사람이 둘 0판 셋 49판 넷 51판, 0번 자리가 나선 100판 평균 6.59등 (1등 31 꼴찌 31 물러남 19, 1등부터 31 0 0 0 0 0 0 24 14 31), 안 나선 0판 평균 -등 (1등부터 0 0 0 0 0 0 0 0 0 0), 다른 나선 봇 평균 6.76등 1등 69번, 물러난 횟수 66, 표가 같아 지지율로 가린 판 28, 1등의 표 평균 5.05, 판 길이 430틱, 약속 260건 가운데 깨진 것 39건 / 약속을 안 쓰는 자리 — 나선 사람이 둘 0판 셋 49판 넷 51판, 0번 자리가 나선 100판 평균 7.25등 (1등 23 꼴찌 35 물러남 24, 1등부터 23 0 0 0 0 0 0 26 16 35), 안 나선 0판 평균 -등 (1등부터 0 0 0 0 0 0 0 0 0 0), 다른 나선 봇 평균 6.50등 1등 77번, 물러난 횟수 73, 표가 같아 지지율로 가린 판 26, 1등의 표 평균 5.15, 판 길이 430틱, 약속 197건 가운데 깨진 것 30건",
        "약속 있음 대 없음 (보통 열, 같은 시드 100판, 0번 자리가 안 나섬): 약속을 쓰는 자리 — 나선 사람이 둘 49판 셋 51판 넷 0판, 0번 자리가 나선 0판 평균 -등 (1등 0 꼴찌 0 물러남 0, 1등부터 0 0 0 0 0 0 0 0 0 0), 안 나선 100판 평균 4.19등 (1등부터 0 29 26 0 3 28 12 2 0 0), 다른 나선 봇 평균 6.21등 1등 100번, 물러난 횟수 33, 표가 같아 지지율로 가린 판 30, 1등의 표 평균 5.80, 판 길이 430틱, 약속 251건 가운데 깨진 것 42건 / 약속을 안 쓰는 자리 — 나선 사람이 둘 49판 셋 51판 넷 0판, 0번 자리가 나선 0판 평균 -등 (1등 0 꼴찌 0 물러남 0, 1등부터 0 0 0 0 0 0 0 0 0 0), 안 나선 100판 평균 4.51등 (1등부터 0 25 23 0 0 34 16 2 0 0), 다른 나선 봇 평균 6.21등 1등 100번, 물러난 횟수 34, 표가 같아 지지율로 가린 판 26, 1등의 표 평균 5.88, 판 길이 430틱, 약속 216건 가운데 깨진 것 34건",
    };
}
