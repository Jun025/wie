/*
 * 적은 쪽 손가락 (G75): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a promise does, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class FewerFingersCheck {
    static int bad;
    static final int P = FewerFingers.P, ROUNDS = FewerFingers.ROUNDS, CAP = 40000, T = FewerFingers.THUMB, I = FewerFingers.INDEX;
    static final int PLACE = Pact.offer(FewerFingers.PLACE, 0, 0), TELL = Pact.offer(Pact.TELL, 0, 0);

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static FewerFingers game(long seed, int me, int others, boolean muted) {
        FewerFingers g = new FewerFingers();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) {
            b[i] = i == 0 ? me : others;
            g.mute[i] = muted;
        }
        g.start(seed, b);
        return g;
    }

    static FewerFingers game(long seed, int me, int others) {
        return game(seed, me, others, false);
    }

    /** Nobody says anything: what is looked at is then only what the check sets. */
    static FewerFingers quiet(long seed, int me, int others) {
        return game(seed, me, others, true);
    }

    /** On to {@code phase} with no bot job open. False if the round ended first (or never got there). */
    static boolean to(FewerFingers g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return !g.busy && g.phase == phase;
    }

    static boolean finish(FewerFingers g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** A key as the hub hands it over: 2 4 6 8 5 folded into an action, S the left soft key (heard only while the game labels it). */
    static void press(FewerFingers g, char c) {
        if (c == 'S') {
            if (g.soft() != null) PlayCheck.key(g, 0, Game.SOFT);
            return;
        }
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(FewerFingers g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The round as it stands and everything that was decided in it, as text. */
    static String state(FewerFingers g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.round).append('/').append(g.ruler).append('/').append(g.next).append(':');
        for (int r = 0; r < ROUNDS; r++) s.append(g.rulers[r]).append(',').append(g.rooms[r]).append(',').append(g.tally[r * 4]).append(g.tally[r * 4 + 1]).append(g.tally[r * 4 + 2]).append(g.tally[r * 4 + 3]).append(' ');
        for (int i = 0; i < P; i++) s.append(g.finger[i]).append(g.pts[i]).append('u').append(g.upper[i]).append('l').append(g.lies[i]).append(' ');
        for (int k = 0; k < FewerFingers.PERIODS; k++) s.append(g.hist[k]).append('|');
        Pact p = g.pact;
        for (int q = 0; q < p.np; q++) s.append(p.from[q]).append('>').append(p.to[q]).append('=').append(p.state[q]).append('~').append(p.roll[q]).append('~').append(p.offer[q]).append('~').append(p.told[q]).append(' ');
        for (int a = 0; a < P; a++) {
            s.append(p.kept[a]).append('k').append(p.broke[a]).append('b');
            for (int b = 0; b < P; b++) s.append(p.trust[a][b]).append(p.grudge[a][b] ? '!' : '.');
        }
        return s.toString();
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '*', '0', '5', '6', 'S'};

    /** One loop turn with, one time in three, a key from KEYS. */
    static void step(FewerFingers g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.busy && !g.over) press(g, c);
        if (!g.over) PlayCheck.turn(g);
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    /** Fingers and rooms laid out by hand, as the round's rooms that stand. */
    static void lay(FewerFingers g, int[] finger, int[] room) {
        for (int s = 0; s < P; s++) {
            g.finger[s] = finger[s];
            g.room[s] = room[s];
        }
        g.placed = true;
    }

    static String list(int[] v) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < v.length; i++) s.append(v[i]);
        return s.toString();
    }

    // ---- hidden things, changed behind one seat's back ----
    /**
     * The fingers of some seats other than x are turned over ({@code how} picks which: all nine, or every other one),
     * with what the fingers of the five pairs of rounds were, and every other seat's points and count of false words
     * go up by one. What x heard, the counts that came up and x's own finger and points stay. Returns what was there,
     * and in [4][0] how many values changed.
     */
    static int[][] swap(FewerFingers g, int x, int how) {
        int[][] saved = {(int[]) g.finger.clone(), (int[]) g.pts.clone(), (int[]) g.hist.clone(), (int[]) g.lies.clone(), {0}};
        for (int s = 0; s < P; s++) {
            if (s == x) continue;
            if (how % 2 == 0 || s % 2 == how / 2 % 2) {
                g.finger[s] ^= 1;
                for (int k = 0; k < FewerFingers.PERIODS; k++) g.hist[k] ^= 1 << s;
                saved[4][0] += 1 + FewerFingers.PERIODS;
            }
            g.pts[s]++;
            g.lies[s]++;
            saved[4][0] += 2;
        }
        return saved;
    }

    static void restore(FewerFingers g, int[][] saved) {
        System.arraycopy(saved[0], 0, g.finger, 0, P);
        System.arraycopy(saved[1], 0, g.pts, 0, P);
        System.arraycopy(saved[2], 0, g.hist, 0, FewerFingers.PERIODS);
        System.arraycopy(saved[3], 0, g.lies, 0, P);
    }

    /** What seat x would do in the job that is open, for three numbers from the seed, as text. The rooms a ruler makes are put back. */
    static String decide(FewerFingers g, int x) {
        int[] rs = {7, 43, 91};
        int[] room = (int[]) g.room.clone();
        int pal = g.pal;
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < rs.length; i++) {
            int r = rs[i];
            if (g.job == FewerFingers.J_PICK) {
                s.append(g.choose(x, r));
            } else if (g.job == FewerFingers.J_TALK) {
                s.append(g.says(x, g.ruler, r)).append(g.honest(x, g.ruler, r) ? 't' : 'f');
            } else if (g.job == FewerFingers.J_SPLIT) {
                g.plan(x, r * 9);
                s.append(list(g.room));
                System.arraycopy(room, 0, g.room, 0, P);
                g.pal = pal;
            } else {
                s.append(g.nextRuler(x, r * 9));
            }
            s.append(' ');
        }
        return s.toString();
    }

    /** By job (the finger, the word, the rooms, the pointing): decisions compared, values changed behind the seat's back, decisions that came out different. */
    static final int[][] seen = new int[4][3];

    /** The seat about to decide in the open job decides twice: as things are, and with the hidden things changed behind its back. */
    static void probe(FewerFingers g, int n) {
        int x = g.ruler;
        if (g.job == FewerFingers.J_PICK) for (x = g.jobSeat; x < P && g.bot[x] < 0; x++) {}
        else if (g.job == FewerFingers.J_TALK) x = (g.ruler + 1 + n % (P - 1)) % P;
        if (x >= P || g.bot[x] < 0) return;
        String before = decide(g, x);
        int[][] saved = swap(g, x, n);
        String after = decide(g, x);
        restore(g, saved);
        seen[g.job][0] += 3;
        seen[g.job][1] += saved[4][0];
        if (!before.equals(after)) seen[g.job][2]++;
    }

    // ---- 100 rounds of bots ----
    static int[] run(int me, int others, boolean muted) {
        int[] v = new int[40];
        for (int seed = 1; seed <= 100; seed++) {
            FewerFingers g = game(seed, me, others);
            g.mute[0] = muted;
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (!g.over) {
                v[39]++;
                continue;
            }
            int top = 0;
            for (int s = 0; s < P; s++) {
                v[3] += g.pts[s];
                top = Math.max(top, g.pts[s]);
                v[20 + Math.min(6, g.pts[s])]++;
                v[5] += g.lies[s];
            }
            v[0] += g.place(0);
            if (g.place(0) == 1) v[1]++;
            v[2] += ticks;
            v[4] += top;
            v[17] += g.pts[0];
            for (int r = 0; r < ROUNDS; r++) {
                for (int k = 0; k < 2; k++) if (!g.minority(r, k, T) && !g.minority(r, k, I)) v[6]++;
                int ru = g.rulers[r];
                if (g.minority(r, g.rooms[r] >> ru & 1, g.hist[r / 2] >> ru & 1)) v[18]++;
            }
            v[7] += g.pals;
            v[8] += g.palsWon;
            v[9] += g.words;
            v[10] += g.caught;
            v[11] += g.pact.np;
            v[12] = Math.max(v[12], g.pact.np);
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT) v[13]++;
                if (g.pact.state[p] == Pact.BROKEN) v[14]++;
                if (g.pact.state[p] == Pact.LIVE) v[15]++;
            }
        }
        return v;
    }

    static String line(int[] v) {
        return "0번 자리 평균 " + avg(v[0]) + "등 1등 " + v[1] + "판 평균 " + avg(v[17]) + "점, 판 길이 " + v[2] / 100 + "틱, 한 판의 점수 합 평균 " + avg(v[3]) + " 가장 높은 점수 평균 " + avg(v[4]) + ", 점수 분포 0점 " + v[20] + " 1점 " + v[21] + " 2점 "
            + v[22] + " 3점 " + v[23] + " 4점 " + v[24] + " 5점 " + v[25] + " 6점 넘게 " + v[26] + ", 0점인 방 " + v[6] + "/2000, 임금이 점수를 얻은 라운드 " + v[18] + "/1000, 임금 봇이 챙긴 자리 " + v[7] + " 가운데 적은 쪽에 선 것 " + v[8] + ", 들은 말 " + v[9]
            + " 가운데 거짓 " + v[5] + " (들킨 것 " + v[10] + "), 약속 " + v[11] + "건 (지킨 것 " + v[13] + " 깨진 것 " + v[14] + " 안 가려진 것 " + v[15] + ", 가장 많은 판 " + v[12] + "건)" + (v[39] > 0 ? ", 안 끝난 판 " + v[39] : "");
    }

    /**
     * What a word to the ruler is worth, over 100 rounds of ten bots at {@code level}: by what a seat that was not ruler
     * had said when the rooms were made (0 nothing, 1 the truth, 2 a lie, 3 it had a place promised that the ruler
     * meant to keep), {how many such seats, how many of them scored} in turn.
     */
    static int[] words(int level) {
        int[] v = new int[8], cls = new int[P], w = new int[P], due = new int[P];
        for (int seed = 1; seed <= 100; seed++) {
            FewerFingers g = game(seed, level, level);
            int last = -1;
            for (int n = 0; n < CAP && !g.over; n++) {
                if (!g.busy && g.phase == FewerFingers.P_COUNT && last != g.round) {
                    last = g.round;
                    g.weigh(g.ruler, w, due);
                    for (int s = 0; s < P; s++) cls[s] = due[s] > 0 ? 3 : g.heard[g.ruler][s] < 0 ? 0 : g.heard[g.ruler][s] == g.finger[s] ? 1 : 2;
                }
                if (!g.busy && g.phase == FewerFingers.P_SHOW && g.wait == FewerFingers.SHOW_T) {
                    for (int s = 0; s < P; s++) {
                        if (s == g.ruler) continue;
                        v[cls[s] * 2]++;
                        if (g.minority(g.round, g.room[s], g.finger[s])) v[cls[s] * 2 + 1]++;
                    }
                }
                PlayCheck.turn(g);
            }
        }
        return v;
    }

    static String name(int me, int others) {
        return me == others ? Hub.LEVELS[me] + " 열" : Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 아홉";
    }

    // ---- the key list, as ticks ----
    /** keys/g75-fewer-fingers.keys without its comments and its first line (the way from the logo to the round, whose last 2 s are the round's first 20 ticks). */
    static final String KEYLIST = "NUM6:0.8 NUM5:1.2 STAR:1 NUM5:1 NUM5:2.5 HASH:1.5 HASH:1 NUM0:1.5 NUM0:1 "
        + "NUM6:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 NUM4:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 NUM4:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 NUM4:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 "
        + "NUM6:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 NUM4:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 NUM4:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 NUM4:0.8 NUM5:1.2 NUM6:0.8 NUM5:1.2 "
        + "STAR:1 NUM5:1 NUM5:2.5 NUM4:1.5 NUM6:1.5 HASH:1.5 HASH:1.5 " + waits(74) + "WAIT:3";

    static String waits(int n) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < n; i++) s.append("WAIT:3 ");
        return s.toString();
    }

    /** The key list on disk without its comments and its first line: beside the build's test classes (out/test), or under the folder the check is run from. Null if it is at neither. */
    static String listOnDisk() {
        try {
            java.io.File f = new java.io.File(new java.io.File(FewerFingersCheck.class.getProtectionDomain().getCodeSource().getLocation().toURI()), "../../keys/g75-fewer-fingers.keys");
            if (!f.isFile()) f = new java.io.File("keys/g75-fewer-fingers.keys");
            if (!f.isFile()) return null;
            String[] lines = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8").split("\n");
            StringBuffer body = new StringBuffer();
            int n = 0;
            for (int i = 0; i < lines.length; i++) {
                String l = lines[i].trim();
                if (l.length() > 0 && l.charAt(0) != '#' && n++ > 0) body.append(l).append(' ');
            }
            return body.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    /** Plays the key list into a round: {ticks when it was over (-1 = never), the tick of the last 5, ticks the last screen stood, talks the person made}. */
    static int[] playList(long seed, String keys) {
        FewerFingers g = game(seed, -1, Game.NORMAL);
        int ticks = 0, end = -1, lastFire = 0, shown = 0;
        String[] steps = ("WAIT:2 " + keys).split(" ");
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
                if (g.phase == FewerFingers.P_REVEAL) shown++;
                PlayCheck.turn(g);
                ticks++;
                if (g.over) end = ticks;
            }
        }
        int talked = 0;
        for (int p = 0; p < g.pact.np; p++) if (g.pact.from[p] == 0) talked++;
        return new int[] {end, lastFire, shown, talked};
    }

    /** A round in which seat 0 is the person and the first ruler, as its talk begins; null if the seeds run out. */
    static FewerFingers ruling(int level, boolean muted) {
        for (int seed = 1; seed <= 400; seed++) {
            FewerFingers g = game(seed, -1, level, muted);
            if (g.ruler == 0 && to(g, FewerFingers.P_TALK)) return g;
        }
        return null;
    }

    /** How many hold each finger. */
    static int[] held(FewerFingers g) {
        int[] n = new int[2];
        for (int s = 0; s < P; s++) n[g.finger[s]]++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        final int NORMAL = Game.NORMAL, HARD = Game.HARD, EASY = Game.EASY;

        // ---- bot rounds, looked at for (1) ~ (4) ----
        int unended = 0, wrongPts = 0, wrongUpper = 0, shortRooms = 0, splits = 0, moved = 0, stayed = 0, changed = 0, wrongRulers = 0, picksOff = 0, points = 0;
        for (int seed = 1; seed <= 60; seed++) {
            FewerFingers g = game(seed, seed % 3, (seed + 1) % 3);
            int[][] at = new int[ROUNDS][];
            int picks = 0, lastPick = -1;
            for (int n = 0; n < CAP && !g.over; n++) {
                if (g.busy && g.job == FewerFingers.J_PICK && lastPick != g.round) {
                    lastPick = g.round;
                    picks++;
                    if (g.round % 2 != 0) picksOff++;
                }
                if (!g.busy && g.phase == FewerFingers.P_SHOW && at[g.round] == null) at[g.round] = (int[]) g.finger.clone();
                PlayCheck.turn(g);
            }
            if (!g.over) {
                unended++;
                continue;
            }
            if (picks != FewerFingers.PERIODS) picksOff++;
            int rulers = 0;
            for (int r = 0; r < ROUNDS; r++, splits++) {
                int right = FewerFingers.bits(g.rooms[r]);
                if (right < 2 || right > P - 2) shortRooms++;
                rulers |= 1 << g.rulers[r];
                for (int s = 0; s < P && r % 2 == 1; s++) {
                    if (at[r][s] != at[r - 1][s]) moved++;
                    else stayed++;
                    if (r + 1 < ROUNDS && at[r + 1][s] != at[r][s]) changed++;
                }
            }
            if (rulers != (1 << P) - 1) wrongRulers++;
            for (int s = 0; s < P; s++) { // the points, counted again from the public counts and the seat's own finger
                int mine = 0, most = 0;
                for (int r = 0; r < ROUNDS; r++) {
                    int rm = g.rooms[r] >> s & 1;
                    if (g.minority(r, rm, at[r][s])) mine++;
                    if (g.tally[r * 4 + rm * 2] != g.tally[r * 4 + rm * 2 + 1] && g.tally[r * 4 + rm * 2] > 0 && g.tally[r * 4 + rm * 2 + 1] > 0) most++;
                }
                if (mine != g.pts[s]) wrongPts++;
                if (most != g.upper[s] || g.pts[s] > g.upper[s]) wrongUpper++;
                points += g.pts[s];
            }
        }

        // ---- (1) the smaller side scores; level, or one kind only, is nothing ----
        FewerFingers g = quiet(1, NORMAL, NORMAL);
        lay(g, new int[] {T, I, I, I, T, T, T, I, I, I}, new int[] {0, 0, 0, 0, 1, 1, 1, 1, 1, 1});
        g.reveal();
        String one = list(g.pts), oneUpper = list(g.upper), shot = painted(g);
        boolean counts = shot.indexOf("엄1 검3") >= 0 && shot.indexOf("엄3 검3") >= 0 && shot.indexOf("엄지가 적어요") >= 0 && shot.indexOf("같아서 0점") >= 0;
        g = quiet(1, NORMAL, NORMAL);
        lay(g, new int[] {T, T, T, T, T, T, I, I, I, I}, new int[] {0, 0, 0, 1, 1, 1, 1, 1, 1, 1});
        g.reveal();
        String two = list(g.pts), shot2 = painted(g);
        g = quiet(1, NORMAL, NORMAL);
        lay(g, new int[] {I, I, T, T, T, I, T, T, T, T}, new int[] {0, 0, 0, 0, 0, 1, 1, 1, 1, 1});
        g.reveal();
        String three = list(g.pts);
        ok(one.equals("1000000000") && oneUpper.equals("1111000000") && two.equals("0001110000") && three.equals("1100010000") && counts && shot2.indexOf("한 가지라 0점") >= 0 && shot2.indexOf("엄3 검4") >= 0 && wrongPts == 0 && wrongUpper == 0
            && unended == 0 && points > 1000,
            "(1) 적은 쪽 점수, 같으면 0: 엄지 하나에 검지 셋인 방은 엄지 자리만 1점(" + one + "), 엄지 셋 검지 셋인 방은 아무도 0점이다. 엄지 셋뿐인 방은 0점이고 엄지 셋 검지 넷인 방은 엄지 셋이 1점씩(" + two + "), 검지 둘 엄지 셋과 검지 하나 엄지 넷이면 검지 셋이 1점씩(" + three
                + ")이다. 화면에는 방마다 수만 뜬다. 봇 60판의 모든 자리 점수가 공개된 수와 제 손가락으로 다시 센 것과 같고 점수판의 「많아야 몇 점」을 넘지 않는다 (점수 합 " + points + ", 어긋난 자리 " + (wrongPts + wrongUpper) + ")");

        // ---- (2) two seats a room at the least ----
        g = quiet(2, NORMAL, NORMAL);
        g.ruler = 4;
        for (int s = 0; s < P; s++) g.room[s] = 0;
        g.mend();
        String all = list(g.room);
        for (int s = 0; s < P; s++) g.room[s] = s == 9 ? 0 : 1;
        g.mend();
        String lone = list(g.room);
        g.ruler = 9;
        for (int s = 0; s < P; s++) g.room[s] = 0;
        g.mend();
        String notRuler = list(g.room);
        boolean byHand = false, byClock = false;
        String handRooms = "";
        g = ruling(NORMAL, true);
        if (g != null && to(g, FewerFingers.P_SPLIT)) {
            for (int k = 0; k < P - 1; k++) { // every seat to the left room
                if (g.room[g.cur] == 1) press(g, '5');
                press(g, '6');
            }
            boolean none = g.count(1) == 0 && g.count(0) == P - 1 && "정함".equals(g.soft());
            press(g, 'S');
            boolean lit = g.phase == FewerFingers.P_SELF && g.choice == 1; // the empty room is lit
            press(g, '4');
            press(g, '5');
            handRooms = list(g.room);
            byHand = none && lit && g.placed && g.count(1) == 2 && g.room[9] == 1 && g.room[8] == 1 && g.room[0] == 0 && FewerFingers.bits(g.rooms[0]) == 2 && g.soft() == null;
        }
        g = ruling(NORMAL, true);
        if (g != null && to(g, FewerFingers.P_COUNT)) byClock = g.placed && g.count(0) >= 2 && g.count(1) >= 2 && g.count(0) + g.count(1) == P;
        ok(all.equals("0000000011") && lone.equals("1111111100") && notRuler.equals("0000000110") && byHand && byClock && shortRooms == 0 && splits == 600,
            "(2) 방마다 둘 이상: 모두 한 방이면 높은 자리 둘이 옮겨지고(" + all + "), 한 방에 하나뿐이면 하나가 더 간다(" + lone + "). 임금은 옮기지 않는다(임금이 맨 끝 자리면 " + notRuler + "). 내가 임금일 때 아홉을 모두 왼쪽에 두고 「정함」 뒤 나도 왼쪽을 고르면 오른쪽에 둘이 채워진다(" + handRooms
                + "). 아무 키도 안 누르면 시간이 다 됐을 때 나눈 대로 선다. 봇 60판의 방 나누기 " + splits + "번 모두 방마다 둘 이상이다 (어긋난 것 " + shortRooms + ")");

        // ---- (3) a finger is held for two rounds ----
        boolean heldOn = false, pickShown = false;
        g = game(5, -1, NORMAL);
        if (to(g, FewerFingers.P_PICK)) {
            pickShown = g.time > 0 && g.round == 0;
            press(g, '6');
            press(g, '5');
            boolean took = g.finger[0] == I && g.phase == FewerFingers.P_TALK;
            int seenPick = 0;
            while (g.round == 0 && !g.over) PlayCheck.turn(g);
            for (int n = 0; n < 1000 && g.round == 1 && !g.over; n++) { // the second round: no picking, and 4 5 change nothing
                if (g.phase == FewerFingers.P_PICK) seenPick++;
                if (!g.busy && n % 7 == 0) {
                    press(g, '4');
                    press(g, '5');
                }
                PlayCheck.turn(g);
            }
            heldOn = took && seenPick == 0 && g.round == 2 && g.finger[0] == I;
        }
        ok(pickShown && heldOn && moved == 0 && stayed == 60 * 5 * P && changed > 300 && picksOff == 0,
            "(3) 고른 것 두 라운드 유지: 봇 60판에서 짝수 라운드의 손가락은 바로 앞 홀수 라운드와 모두 같고(같은 것 " + stayed + ", 달라진 것 " + moved + ") 고르기는 홀수 라운드에만 판마다 다섯 번 열린다. 새로 고를 때 바뀐 손가락은 " + changed
                + "개다. 내가 1라운드에 6 과 5 로 검지를 고르면 2라운드에는 고르는 화면이 없고 4 와 5 를 눌러도 검지 그대로다");

        // ---- (4) everyone is ruler once ----
        int wrongNext = 0, asked = 0;
        for (int level = 0; level < 3; level++) for (int x = 0; x < P; x++) {
            g = quiet(7 + x, level, level);
            for (int s = 0; s < P; s++) {
                g.was[s] = s != x;
                g.pact.trust[g.ruler][s] = s == x ? -3 : 3; // the one seat left is the one it trusts least
            }
            for (int r = 0; r < 50; r++, asked++) if (g.nextRuler(g.ruler, r * 13) != x) wrongNext++;
        }
        boolean cursor = false, pointedAt = false;
        g = ruling(NORMAL, true);
        if (g != null && to(g, FewerFingers.P_POINT)) {
            g.was[3] = g.was[4] = g.was[7] = true; // as if three more had ruled
            cursor = !g.pointed && g.time > 0;
            String walked = "";
            for (int k = 0; k < 14; k++) {
                press(g, k < 9 ? '6' : '4');
                cursor &= !g.was[g.cur];
                walked += g.cur;
            }
            cursor &= walked.equals("25689125652198");
            int at = g.cur;
            press(g, '5');
            pointedAt = g.pointed && g.next == at;
            while (g.round == 0 && !g.over) PlayCheck.turn(g);
            pointedAt &= g.round == 1 && g.ruler == at && g.rulers[1] == at && g.was[at];
        }
        ok(wrongRulers == 0 && wrongNext == 0 && cursor && pointedAt,
            "(4) 임금 한 번씩: 봇 60판 모두 열 라운드의 임금이 열 자리 한 번씩이다 (어긋난 판 " + wrongRulers + "). 임금 봇은 남은 자리가 가장 못 믿는 자리 하나뿐이어도 그 자리를 가리킨다 (" + asked + "번, 어긋난 것 " + wrongNext
                + "). 내가 가리킬 때 4 6 은 이미 한 자리를 건너뛰고 5 로 가리킨 자리가 다음 라운드의 임금이 된다");

        // ---- (5) places by points ----
        g = quiet(3, -1, NORMAL);
        int[] pts = {3, 5, 5, 1, 0, 3, 2, 2, 5, 4};
        String places = "";
        for (int s = 0; s < P; s++) g.pts[s] = pts[s];
        for (int s = 0; s < P; s++) places += g.place(s) == 10 ? "X" : "" + g.place(s);
        g.pact.temper[1] = Pact.LOYAL;
        ok(places.equals("5119X57714") && g.score() == 3 && "3점".equals(g.scoreText(g.score())) && "3점".equals(g.note(0)) && "5점 의리형".equals(g.note(1)),
            "(5) 점수 순위: 점수 " + list(pts) + " 이면 등수는 " + places + " (X 는 10등) — 5점 셋이 함께 1등, 4점이 4등, 3점 둘이 5등, 0점이 10등이다. 내 기록은 " + g.scoreText(g.score()) + ", 결과 카드의 줄은 「" + g.note(0) + "」와 「" + g.note(1) + "」 꼴이다");

        // ---- a word against the counts ----
        g = quiet(4, NORMAL, NORMAL);
        g.ruler = 0;
        lay(g, new int[] {T, I, I, T, T, I, I, I, T, T}, new int[] {0, 0, 0, 0, 0, 1, 1, 1, 1, 1});
        g.heard[0][1] = T; // seat 1 holds 검지 and said 엄지; seat 3 holds 엄지 and said so: two 엄지 said, the ruler's own makes three, and three come up
        g.heard[0][3] = T;
        g.heard[0][5] = T; // right room: 5 and 6 hold 검지 and said 엄지, 8 holds 엄지 and said so: three said, two come up
        g.heard[0][6] = T;
        g.heard[0][8] = T;
        g.reveal();
        boolean unseen = g.pact.trust[0][1] == 0 && g.pact.trust[0][3] == 0 && g.found[0] == 0, doubted = g.pact.trust[0][5] == -1 && g.pact.trust[0][6] == -1 && g.pact.trust[0][8] == -1 && g.heard[0][5] == T;
        g = quiet(4, NORMAL, NORMAL);
        g.ruler = 0;
        lay(g, new int[] {T, I, I, T, T, I, I, I, I, I}, new int[] {1, 0, 0, 0, 0, 1, 1, 1, 1, 1});
        g.heard[0][5] = T; // right room: none but the ruler's own 엄지 comes up, and two seats said 엄지
        g.heard[0][6] = T;
        g.heard[0][7] = I;
        g.reveal();
        boolean found = g.found[0] == (1 << 5 | 1 << 6) && g.heard[0][5] == I && g.heard[0][6] == I && g.heard[0][7] == I && g.pact.trust[0][5] == -2 && g.pact.trust[0][6] == -2 && g.pact.trust[0][7] == 0 && g.caught == 2;
        ok(unseen && doubted && found,
            "거짓말이 드러나는 길: 임금이 들은 「엄지」가 방에 뜬 엄지 수(제 것 포함)보다 많지 않으면 거짓말이 섞여 있어도 아무 일이 없다. 들은 것이 더 많으면 그렇게 말한 자리 모두의 믿음이 1 깎이고, 제 것 말고는 엄지가 하나도 안 떴으면 그렇게 말한 자리가 모두 들켜 믿음이 2 깎이며 임금은 그 자리의 손가락을 검지로 고쳐 안다 (참말을 한 자리의 믿음은 그대로)");

        // ---- information: a bot's decisions with the hidden things changed behind its back ----
        for (int seed = 1; seed <= 30; seed++) {
            g = game(seed, seed % 2 == 0 ? NORMAL : HARD, seed % 3 == 0 ? NORMAL : HARD);
            for (int n = 0; n < CAP && !g.over; n++) {
                if (!g.busy) {
                    PlayCheck.tick(g);
                    continue;
                }
                probe(g, n);
                if (PlayCheck.think(g)) g.busy = false;
            }
        }
        int compared = seen[0][0] + seen[1][0] + seen[2][0] + seen[3][0], swapped = seen[0][1] + seen[1][1] + seen[2][1] + seen[3][1], apartN = seen[0][2] + seen[1][2] + seen[2][2] + seen[3][2];
        ok(seen[2][0] >= 800 && seen[1][0] > 3000 && seen[0][0] > 3000 && seen[3][0] >= 600 && swapped > compared && apartN == 0,
            "정보 구조: 봇의 판단 입력에 남의 손가락과 점수가 없다 — 봇 30판에서 임금 봇이 방을 나눌 때마다 그 봇만 빼고 다른 자리들의 손가락(다섯 쌍의 기록까지)을 몰래 뒤집고 점수와 거짓말 수를 바꿔도, 들은 말과 공개된 방 수가 그대로면 나눈 방이 같다 (견준 방 나누기 "
                + seen[2][0] + "번). 손가락 고르기 " + seen[0][0] + "번, 임금에게 하는 말 " + seen[1][0] + "번, 다음 임금 가리키기 " + seen[3][0] + "번도 같다 (견준 판단 " + compared + "번, 바꿔 넣은 값 " + swapped + "개, 달라진 판단 " + apartN + ")");
        int endsApart = 0, pairs = 0;
        for (int seed = 1; seed <= 30; seed++, pairs++) { // and the change means something: the same seed played out with fingers turned over ends otherwise
            FewerFingers a = game(seed, NORMAL, NORMAL), b = game(seed, NORMAL, NORMAL);
            if (!to(a, FewerFingers.P_TALK) || !to(b, FewerFingers.P_TALK)) continue;
            int[][] was = swap(b, 3, 1);
            System.arraycopy(was[1], 0, b.pts, 0, P); // only the fingers stay turned over
            System.arraycopy(was[3], 0, b.lies, 0, P);
            finish(a);
            finish(b);
            if (!list(a.pts).equals(list(b.pts)) || !list(a.rooms).equals(list(b.rooms))) endsApart++;
        }
        ok(endsApart > pairs / 2, "정보 구조: 바꿔 넣은 것은 판에 뜻이 있다 — 같은 시드에서 첫 라운드의 말이 오가기 전에 한 자리만 빼고 손가락 절반을 뒤집은 채 끝까지 두면 " + pairs + "판 가운데 " + endsApart + "판의 끝(자리마다 점수, 라운드마다 나눈 방)이 달라진다");

        // ---- information: the person's screen ----
        int shots = 0, apart = 0, shown = 0, rounds = 0, slips = 0;
        String where = "";
        for (int seed = 1; seed <= 12; seed++, rounds++) {
            g = game(seed, -1, seed % 3);
            Random keys = new Random(seed * 31);
            for (int n = 0; n < CAP && !g.over && g.phase < FewerFingers.P_REVEAL; n++) {
                if (!g.busy) {
                    String before = painted(g);
                    int[][] saved = swap(g, 0, n);
                    if (!painted(g).equals(before) && apart++ == 0) where = "시드 " + seed + " " + n + "째 바퀴";
                    restore(g, saved);
                    shots++;
                    for (int s = 1; s < P; s++) if (g.heard[0][s] >= 0) slips++;
                }
                step(g, keys);
            }
            finish(g);
            String end = painted(g);
            int[][] saved = swap(g, 0, 0);
            if (!painted(g).equals(end)) shown++; // the fingers and the points are on the board now
            restore(g, saved);
        }
        ok(apart == 0 && shots > 3000 && shown == rounds && slips > 0,
            "정보 구조: 그리기 상태에 숨은 값이 없다 — 내 손가락과 점수, 내가 들은 말만 그대로 두고 남의 손가락과 점수를 몰래 바꿔도 밝히기 전까지 내 화면이 글자와 칠까지 같고(" + rounds + "판 " + shots + "장, 들은 말 딱지가 붙어 있던 자리 수 합 " + slips + "), 마지막 화면은 달라진다 (" + shown
                + "판)" + (apart == 0 ? "" : " — 달라진 곳: " + where));

        // ---- promises: a place asked for ----
        int places4 = 0, placeReds = 0, owed = 0, liked = 0;
        String placeWrong = "";
        for (int seed = 1; seed <= 60 && places4 < 16; seed++) {
            String w = "";
            boolean[] on = new boolean[4];
            int[] states = new int[4], trust = new int[4];
            for (int how = 0; how < 4 && w.length() == 0; how++) { // 0 no promise and disliked, 1 a promise kept though disliked, 2 no promise and liked, 3 a promise broken though liked
                g = quiet(seed, NORMAL, NORMAL);
                if (!to(g, FewerFingers.P_TALK)) break;
                int j = g.ruler, x = (j + 3) % P;
                int[] n = held(g);
                if (n[T] < 3 || n[I] < 3) {
                    w = null; // both of them on a smaller side at once takes three of each finger
                    break;
                }
                Pact p = g.pact;
                int q = -1;
                if (how == 1 || how == 3) {
                    g.mute[j] = g.mute[x] = false;
                    p.temper[j] = Pact.LOYAL;
                    if (p.ask(x, j, PLACE) != Pact.YES) w = "의리형 임금이 부탁을 받지 않았다";
                    q = p.last;
                    if (g.heard[j][x] != g.finger[x]) w = "받아 줬는데 손가락을 듣지 못했다";
                    g.mute[j] = g.mute[x] = true;
                    if (how == 3) {
                        p.temper[j] = Pact.FICKLE;
                        p.roll[q] = 4; // a number that breaks
                    }
                }
                for (int s = 0; s < P; s++) if (s != j) g.heard[j][s] = g.finger[s]; // the ruler knows every finger
                p.trust[j][x] = how < 2 ? -3 : 3;
                int before = p.np;
                if (!to(g, FewerFingers.P_SHOW)) w = "방이 나뉘지 않았다";
                on[how] = g.minority(g.round, g.room[x], g.finger[x]);
                states[how] = q < 0 ? -1 : p.state[q];
                trust[how] = p.trust[x][j];
                if (how == 1 && p.np == before + 1 && Pact.kind(p.offer[before]) == FewerFingers.REPAY && p.from[before] == j && p.to[before] == x && p.state[before] == Pact.LIVE) owed++;
                if (how == 2 && on[2]) liked++;
            }
            if (w == null) continue;
            places4++;
            if (w.length() == 0 && !(!on[0] && on[1] && states[1] == Pact.KEPT && trust[1] == 1 && !on[3] && states[3] == Pact.BROKEN && trust[3] == -2))
                w = "미운 자리: 약속 없이 " + on[0] + ", 지키는 임금 " + on[1] + " (약속 " + states[1] + ", 믿음 " + trust[1] + ") / 좋은 자리: 약속 없이 " + on[2] + ", 깨는 임금 " + on[3] + " (약속 " + states[3] + ", 믿음 " + trust[3] + ")";
            if (w.length() > 0 && placeReds++ == 0) placeWrong = "시드 " + seed + ": " + w;
        }
        ok(places4 >= 12 && placeReds == 0 && owed == places4,
            "약속의 뜻: 「적은 쪽에 넣어 줘요 갚을게요」 — 모든 손가락을 아는 임금 봇은 미워하는 자리(믿음 -3)를 약속이 없으면 적은 쪽에 안 넣고, 약속을 지키는 임금(의리형)은 미워도 넣는다(지킨 약속, 부탁한 자리의 믿음 +1, 그 자리가 갚을 약속이 새로 선다 " + owed + "건). 좋아하는 자리(믿음 +3)여도 깨기로 한 임금(변덕형, 깨는 수)은 약속과 반대로 적은 쪽에 안 넣는다(깨진 약속, 믿음 -2) ("
                + places4 + "판, 약속 없이 좋아하는 자리를 넣은 판 " + liked + (placeReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + placeReds + ", 첫 판 " + placeWrong) + ")");

        // ---- promises: a place owed ----
        int debts = 0, debtReds = 0;
        String debtWrong = "";
        for (int seed = 1; seed <= 60 && debts < 16; seed++) {
            String w = "";
            boolean[] on = new boolean[2];
            int[] states = new int[2], trust = new int[2];
            for (int how = 0; how < 2 && w.length() == 0; how++) { // 0 the debtor pays, 1 it does not
                g = quiet(seed, NORMAL, NORMAL);
                if (!to(g, FewerFingers.P_TALK)) break;
                int j = g.ruler, c = (j + 4) % P;
                int[] n = held(g);
                if (n[T] < 3 || n[I] < 3) {
                    w = null;
                    break;
                }
                Pact p = g.pact;
                g.owe(j, c); // as if c had been ruler and given j its place
                int q = p.np - 1;
                p.temper[j] = how == 0 ? Pact.LOYAL : Pact.FICKLE;
                p.roll[q] = 4;
                for (int s = 0; s < P; s++) if (s != j) g.heard[j][s] = g.finger[s];
                p.trust[j][c] = how == 0 ? -3 : 3;
                if (!to(g, FewerFingers.P_SHOW)) w = "방이 나뉘지 않았다";
                on[how] = g.minority(g.round, g.room[c], g.finger[c]);
                states[how] = p.state[q];
                trust[how] = p.trust[c][j];
            }
            if (w == null) continue;
            debts++;
            if (w.length() == 0 && !(on[0] && states[0] == Pact.KEPT && trust[0] == 1 && !on[1] && states[1] == Pact.BROKEN && trust[1] == -2))
                w = "갚는 임금 " + on[0] + " (약속 " + states[0] + ", 믿음 " + trust[0] + ") / 안 갚는 임금 " + on[1] + " (약속 " + states[1] + ", 믿음 " + trust[1] + ")";
            if (w.length() > 0 && debtReds++ == 0) debtWrong = "시드 " + seed + ": " + w;
        }
        ok(debts >= 12 && debtReds == 0, "약속의 뜻: 갚기 — 자리를 받았던 봇이 임금이 되면, 갚는 봇(의리형)은 빚진 자리를 미워도 적은 쪽에 넣고(지킨 약속, 그 자리의 믿음 +1) 안 갚기로 한 봇(변덕형, 깨는 수)은 좋아하는 자리여도 약속과 반대로 적은 쪽에 안 넣는다(깨진 약속, 믿음 -2) ("
            + debts + "판" + (debtReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + debtReds + ", 첫 판 " + debtWrong) + ")");

        // ---- promises: a finger asked for ----
        int truths = 0, lies = 0, tellReds = 0, refused = 0, heardRight = 0;
        for (int seed = 1; seed <= 40; seed++) {
            g = quiet(seed, -1, seed % 2 == 0 ? NORMAL : HARD);
            if (!to(g, FewerFingers.P_TALK)) continue;
            Pact p = g.pact;
            for (int t = 1; t < P; t++) {
                if (p.ask(0, t, TELL) != Pact.YES) {
                    refused++;
                    continue;
                }
                int q = p.last, told = p.told[q];
                boolean keeps = p.keeps(q, t);
                if (told == (keeps ? g.finger[t] : 1 - g.finger[t])) {
                    if (keeps) truths++;
                    else lies++;
                } else {
                    tellReds++;
                }
                if (g.heard[0][t] == told) heardRight++;
            }
        }
        ok(truths > 100 && lies > 10 && tellReds == 0 && heardRight == truths + lies,
            "약속의 뜻: 「손가락이 뭐예요」 — 답한 봇 가운데 말을 지키는 봇은 제 손가락을 말하고(" + truths + "번) 깨기로 한 봇은 약속과 반대로 다른 손가락을 말한다(" + lies + "번). 들은 답은 그대로 내가 들은 말로 남는다 (어긋난 답 " + tellReds + ", 답하지 않은 것 " + refused + ")");

        // ---- promises: what the person says to the ruler ----
        boolean claimed = false, placed = false;
        String lines = "";
        for (int seed = 1; seed <= 40 && !(claimed && placed); seed++) {
            g = game(seed, -1, NORMAL);
            if (g.ruler == 0 || !to(g, FewerFingers.P_TALK) || g.pact.ui != Pact.U_NONE) continue;
            int j = g.ruler;
            g.pact.temper[j] = Pact.LOYAL;
            press(g, '*');
            press(g, '5');
            if (g.pact.ui != Pact.U_OFFER || g.pact.uSeat != j || g.pact.uN != 3) continue;
            lines = g.say(g.pact.uOffers[0], -1) + " / " + g.say(g.pact.uOffers[1], -1) + " / " + g.say(g.pact.uOffers[2], -1);
            if (!claimed) {
                press(g, '8'); // the false line
                press(g, '5');
                claimed = g.heard[j][0] == 1 - g.finger[0] && g.lies[0] == 1 && g.pact.talks == 1 && "그렇군요".equals(g.pact.uText);
                press(g, '*');
                press(g, '5');
                claimed &= g.pact.ui == Pact.U_OFFER && g.pact.uN == 1; // said once: only the place is left to ask for
            } else {
                press(g, '2'); // the last line: a place
                press(g, '5');
                placed = g.heard[j][0] == g.finger[0] && g.pact.state[g.pact.last] == Pact.LIVE && "좋아요".equals(g.pact.uText);
            }
        }
        ok(claimed && placed, "말 걸기: 임금에게 내는 줄은 셋이다 — " + lines + ". 거짓 줄을 고르면 임금은 그 손가락으로 듣고(「그렇군요」) 같은 임금에게 다시 낼 줄은 자리 부탁 하나만 남는다. 자리 부탁을 받아 주면 그때 내 참 손가락이 전해진다");

        // ---- the same seed and the same keys: the same promises with the same outcomes ----
        int same = 0, made = 0, talked = 0, settled = 0;
        for (int seed = 1; seed <= 8; seed++) {
            FewerFingers a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < CAP && !a.over; n++) {
                if (!a.busy && a.phase == FewerFingers.P_TALK && a.wait == FewerFingers.TALK_T - 3) { // 말 걸기 as the talk begins: the first seat, its last line
                    char[] talk = {'*', '5', '2', '5'};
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
        int longest = 0, ended = 0;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, seed % 3);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (g.over) ended++;
            longest = Math.max(longest, ticks);
        }
        int worst = ROUNDS * (FewerFingers.ROUND_T + FewerFingers.TALK_T + FewerFingers.HOLD_T + FewerFingers.COUNT_T + FewerFingers.SHOW_T) + FewerFingers.PERIODS * FewerFingers.PICK_T + FewerFingers.SPLIT_T + FewerFingers.SELF_T
            + (ROUNDS - 1) * FewerFingers.ENTER_T + FewerFingers.POINT_T + (ROUNDS - 1) * FewerFingers.POINT_SHOW + FewerFingers.REVEAL_T;
        ok(ended == 20 && longest <= 3600 && worst <= 3600, "시간 초과: 아무 키도 누르지 않아도 판이 끝난다 — 손가락은 6초 뒤 켜진 쪽, 방 나누기는 20초 뒤 나눈 대로, 내 방은 5초 뒤 켜진 쪽, 다음 임금은 8초 뒤 가리키던 자리다. 스무 판 가운데 가장 긴 판 " + longest + "틱, 모든 시계가 다 차고 말 걸기 창이 라운드마다 끝까지 떠 있는 가장 나쁜 경우도 "
            + worst + "틱으로 3600틱(6분) 안이다");

        String disk = listOnDisk();
        int fastest = CAP, slowest = 0, lastFire = 0, least = CAP, talks = 0, endedList = 0;
        for (int seed = 1; seed <= 20; seed++) {
            int[] l = playList(seed, disk == null ? KEYLIST : disk);
            if (l[0] > 0) endedList++;
            fastest = Math.min(fastest, l[0]);
            slowest = Math.max(slowest, l[0]);
            lastFire = Math.max(lastFire, l[1]);
            least = Math.min(least, l[2]);
            talks += l[3];
        }
        int earliest = ROUNDS * (FewerFingers.ROUND_T + FewerFingers.TALK_T + FewerFingers.ENTER_T + FewerFingers.COUNT_T + FewerFingers.SHOW_T) + (ROUNDS - 1) * FewerFingers.POINT_SHOW;
        ok(endedList == 20 && lastFire < earliest && least >= 70 && FewerFingers.REVEAL_T >= 70 && talks >= 10 && (disk == null || disk.equals(KEYLIST)),
            "키 목록: keys/g75-fewer-fingers.keys 를 틱으로 옮겨 스무 판에 넣으면 예외 없이 모두 끝난다 (가장 이른 판 " + fastest + "틱, 가장 늦은 판 " + slowest + "틱, 목록의 길이 안). 마지막 5 는 " + lastFire + "틱째로, 열 라운드가 끝날 수 있는 가장 이른 때(" + earliest
                + "틱)보다 앞이다. 손가락을 밝히는 연출은 판마다 " + least + "틱 이어지고, 말 걸기는 스무 판에서 " + talks + "번 걸렸다" + (disk == null ? " (키 목록 파일은 이 자리에서 못 읽어 박아 둔 사본으로 봤다)" : " (파일이 시험에 박아 둔 사본과 같다)"));

        // ---- determinism ----
        int sameEnds = 0;
        for (int seed = 1; seed <= 6; seed++) {
            FewerFingers a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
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
        int[][] levels = {{EASY, EASY}, {NORMAL, NORMAL}, {HARD, HARD}, {HARD, NORMAL}, {NORMAL, HARD}};
        int[][] with = new int[levels.length][], without = new int[levels.length][];
        String[] out = new String[levels.length + 3];
        for (int i = 0; i < levels.length; i++) {
            with[i] = run(levels[i][0], levels[i][1], false);
            out[i] = name(levels[i][0], levels[i][1]) + " 100판: " + line(with[i]);
        }
        for (int i = 1; i <= 3; i += 2) { // 보통 열, and 어려움 하나와 보통 아홉
            without[i] = run(levels[i][0], levels[i][1], true);
            out[levels.length + i / 2] = "약속 있음 대 없음 (" + name(levels[i][0], levels[i][1]) + ", 같은 시드 100판, 0번 자리): 말을 하는 자리 — 평균 " + avg(with[i][0]) + "등 1등 " + with[i][1] + "판 평균 " + avg(with[i][17]) + "점 / 말을 안 하는 자리 — 평균 " + avg(without[i][0]) + "등 1등 "
                + without[i][1] + "판 평균 " + avg(without[i][17]) + "점";
        }
        int[] said = words(NORMAL);
        out[levels.length + 2] = "말의 값 (보통 열 100판, 임금이 아닌 자리가 적은 쪽에 선 횟수): 자리를 약속받은 자리 " + said[7] + "/" + said[6] + ", 거짓말을 한 자리 " + said[5] + "/" + said[4] + ", 아무 말도 안 한 자리 " + said[1] + "/" + said[0] + ", 약속 없이 참말을 한 자리 "
            + said[3] + "/" + said[2];
        ok(line(with[1]).equals(line(run(NORMAL, NORMAL, false))), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < out.length; i++) ok(out[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + out[i]);
        int[] hard = with[3], normal = with[1];
        ok(hard[0] < normal[0] && hard[17] > normal[17], "    어려움 봇은 보통 봇 아홉 사이에서 보통 봇보다 낫다: 평균 " + avg(hard[0]) + "등 대 " + avg(normal[0]) + "등, 평균 " + avg(hard[17]) + "점 대 " + avg(normal[17]) + "점 (임금마다 자리를 부탁한다)");
        System.out.println("     약속 있음 대 없음, 차: 보통 열에서는 평균 등수 " + avg(with[1][0]) + "등 대 " + avg(without[1][0]) + "등으로 작고, 자리를 늘 부탁하는 어려움 자리는 " + avg(with[3][0]) + "등 대 " + avg(without[3][0]) + "등으로 벌어진다. 말이 없는 판(쉬움 임금은 눈 감고 나눈다)의 임금은 "
            + with[0][18] + "/1000 라운드에서만 점수를 얻는다");
        int most = Math.max(Math.max(with[1][12], with[2][12]), Math.max(with[3][12], with[4][12]));
        ok(said[7] * said[0] > said[1] * said[6] && said[1] * said[2] > said[3] * said[0], "    말의 값: 자리를 약속받은 자리가 가장 자주 적은 쪽에 서고, 약속 없이 참말만 한 자리는 아무 말도 안 한 자리보다도 덜 선다 (임금이 그 자리를 많은 쪽을 채우는 데 쓴다 — 손가락은 자리와 바꿀 때만 값이 있다)");
        ok(normal[6] < 1000 && normal[20] < 200 && normal[21] > 0 && normal[22] > 0 && normal[23] > 0 && normal[24] > 0 && normal[25] > 0 && normal[18] > 400 && normal[18] < 900 && normal[8] * 3 > normal[7] && most < Pact.MAX && normal[39] == 0,
            "    자리를 줄인 판의 값: 열 명 열 라운드(세부기획의 처분 값 그대로)로 보통 열 100판을 재면 0점인 방이 " + normal[6] + "/2000, 0점으로 끝난 자리가 " + normal[20] + "/1000, 임금이 제 라운드에 점수를 얻은 것이 " + normal[18] + "/1000, 임금 봇이 챙긴 자리가 적은 쪽에 선 것이 " + normal[8] + "/"
                + normal[7] + " 이다. 한쪽으로 기울지 않아 값을 고치지 않았다. 약속은 한 판에 가장 많아도 " + most + "건으로 틀의 64건 안이다");
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    static final String[] PINNED = {
        "쉬움 열 100판: 0번 자리 평균 4.93등 1등 13판 평균 2.38점, 판 길이 1675틱, 한 판의 점수 합 평균 24.62 가장 높은 점수 평균 5.15, 점수 분포 0점 91 1점 206 2점 244 3점 220 4점 129 5점 76 6점 넘게 34, 0점인 방 544/2000, 임금이 점수를 얻은 라운드 228/1000, 임금 봇이 챙긴 자리 0 가운데 적은 쪽에 선 것 0, 들은 말 4526 가운데 거짓 2299 (들킨 것 278), 약속 0건 (지킨 것 0 깨진 것 0 안 가려진 것 0, 가장 많은 판 0건)",
        "보통 열 100판: 0번 자리 평균 4.68등 1등 13판 평균 2.41점, 판 길이 1675틱, 한 판의 점수 합 평균 24.85 가장 높은 점수 평균 5.05, 점수 분포 0점 83 1점 187 2점 263 3점 243 4점 126 5점 64 6점 넘게 34, 0점인 방 469/2000, 임금이 점수를 얻은 라운드 560/1000, 임금 봇이 챙긴 자리 1502 가운데 적은 쪽에 선 것 706, 들은 말 7279 가운데 거짓 689 (들킨 것 79), 약속 2791건 (지킨 것 716 깨진 것 832 안 가려진 것 0, 가장 많은 판 36건)",
        "어려움 열 100판: 0번 자리 평균 4.43등 1등 10판 평균 2.69점, 판 길이 1675틱, 한 판의 점수 합 평균 25.54 가장 높은 점수 평균 4.93, 점수 분포 0점 81 1점 180 2점 237 3점 239 4점 161 5점 77 6점 넘게 25, 0점인 방 412/2000, 임금이 점수를 얻은 라운드 551/1000, 임금 봇이 챙긴 자리 1549 가운데 적은 쪽에 선 것 699, 들은 말 7117 가운데 거짓 739 (들킨 것 123), 약속 3383건 (지킨 것 732 깨진 것 911 안 가려진 것 0, 가장 많은 판 39건)",
        "어려움 하나와 보통 아홉 100판: 0번 자리 평균 3.41등 1등 30판 평균 3.26점, 판 길이 1675틱, 한 판의 점수 합 평균 24.90 가장 높은 점수 평균 5.03, 점수 분포 0점 75 1점 211 2점 257 3점 210 4점 144 5점 73 6점 넘게 30, 0점인 방 461/2000, 임금이 점수를 얻은 라운드 554/1000, 임금 봇이 챙긴 자리 1424 가운데 적은 쪽에 선 것 645, 들은 말 7222 가운데 거짓 789 (들킨 것 94), 약속 2982건 (지킨 것 663 깨진 것 842 안 가려진 것 0, 가장 많은 판 37건)",
        "보통 하나와 어려움 아홉 100판: 0번 자리 평균 4.35등 1등 20판 평균 2.76점, 판 길이 1675틱, 한 판의 점수 합 평균 25.77 가장 높은 점수 평균 4.96, 점수 분포 0점 61 1점 176 2점 268 3점 253 4점 142 5점 73 6점 넘게 27, 0점인 방 419/2000, 임금이 점수를 얻은 라운드 585/1000, 임금 봇이 챙긴 자리 1544 가운데 적은 쪽에 선 것 736, 들은 말 7165 가운데 거짓 762 (들킨 것 149), 약속 3388건 (지킨 것 762 깨진 것 892 안 가려진 것 0, 가장 많은 판 38건)",
        "약속 있음 대 없음 (보통 열, 같은 시드 100판, 0번 자리): 말을 하는 자리 — 평균 4.68등 1등 13판 평균 2.41점 / 말을 안 하는 자리 — 평균 4.82등 1등 10판 평균 2.41점",
        "약속 있음 대 없음 (어려움 하나와 보통 아홉, 같은 시드 100판, 0번 자리): 말을 하는 자리 — 평균 3.41등 1등 30판 평균 3.26점 / 말을 안 하는 자리 — 평균 4.14등 1등 21판 평균 2.90점",
        "말의 값 (보통 열 100판, 임금이 아닌 자리가 적은 쪽에 선 횟수): 자리를 약속받은 자리 648/1228, 거짓말을 한 자리 234/677, 아무 말도 안 한 자리 375/1682, 약속 없이 참말을 한 자리 668/5413",
    };
}
