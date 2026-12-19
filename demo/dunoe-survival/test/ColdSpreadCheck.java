/*
 * 감기 옮기기 (G67): the rules the plan lists, checked on the game itself, what a seat can and cannot know, what a
 * promise does, the clocks and the key list, and 100 seeded rounds of bots whose outcome is pinned. Run by the
 * build; a FAIL fails it.
 */
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class ColdSpreadCheck {
    static int bad;
    static final int P = ColdSpread.P, CAP = 30000;
    static final int TELL = Pact.offer(Pact.TELL, 0, 0), MEET = Pact.offer(Pact.TOGETHER, 0, 0);

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static ColdSpread game(long seed, int me, int others) {
        return game(seed, me, others, false);
    }

    static ColdSpread game(long seed, int me, int others, boolean muted) {
        ColdSpread g = new ColdSpread();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) {
            b[i] = i == 0 ? me : others;
            g.mute[i] = muted;
        }
        g.start(seed, b);
        return g;
    }

    /** A round laid out by hand: nobody has the cold but the two named, who had it first. */
    static ColdSpread table(int first, int second) {
        ColdSpread g = game(3, Game.NORMAL, Game.NORMAL, true);
        for (int s = 0; s < P; s++) g.sick[s] = g.origin[s] = s == first || s == second;
        return g;
    }

    static boolean finish(ColdSpread g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** On to a bot that is about to choose whom it asks. False if the round ended first. */
    static boolean toPick(ColdSpread g) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (g.busy && g.phase == ColdSpread.P_JOB && g.job == ColdSpread.J_PICK) return true;
            PlayCheck.turn(g);
        }
        return false;
    }

    static void press(ColdSpread g, char c) {
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(ColdSpread g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** Where the round stands and what came of everything so far, as text. */
    static String state(ColdSpread g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.round).append('/').append(g.stepNo).append('/').append(g.asker).append('>').append(g.target).append('=').append(g.res).append(':');
        for (int x = 0; x < P; x++) s.append(g.sick[x] ? 'S' : 'w').append(g.drug[x] ? 'd' : '-').append(g.score[x]).append(',').append(g.meets[x]).append(',').append(g.mate[x]).append(' ');
        for (int p = 0; p < g.pact.np; p++) s.append(g.pact.from[p]).append('>').append(g.pact.to[p]).append('=').append(g.pact.state[p]).append('/').append(g.pact.told[p]).append('/').append(g.pact.roll[p]).append(' ');
        return s.toString();
    }

    /** What is public of a lap: who is up, whom it asked, what came of it, and every seat's partner and count. */
    static String seen(ColdSpread g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.stepNo).append('/').append(g.asker).append('>').append(g.target).append('=').append(g.res).append(':');
        for (int x = 0; x < P; x++) s.append(g.mate[x]).append(',').append(g.meets[x]).append(' ');
        return s.toString();
    }

    static final char[] KEYS = {'4', '6', '5', '5', '6', '1', '#', '*', '0', '9', '7', '5', '2', '8'};

    /** One loop turn with, one time in three, a key from KEYS. */
    static void step(ColdSpread g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.busy && !g.over) press(g, c);
        if (!g.over) PlayCheck.turn(g);
    }

    // ---- what is hidden, taken out and put back ----
    static final class Hidden {
        boolean[] sick, origin, drug;
        int[] caught, score;
        boolean[][] sure;
        int[][] heard;
    }

    static Hidden take(ColdSpread g) {
        Hidden h = new Hidden();
        h.sick = (boolean[]) g.sick.clone();
        h.origin = (boolean[]) g.origin.clone();
        h.drug = (boolean[]) g.drug.clone();
        h.caught = (int[]) g.caught.clone();
        h.score = (int[]) g.score.clone();
        h.sure = new boolean[P][];
        h.heard = new int[P][];
        for (int s = 0; s < P; s++) {
            h.sure[s] = (boolean[]) g.sure[s].clone();
            h.heard[s] = (int[]) g.heard[s].clone();
        }
        return h;
    }

    static void put(ColdSpread g, Hidden h) {
        for (int s = 0; s < P; s++) give(g, s, h, s);
    }

    private static void give(ColdSpread g, int to, Hidden h, int from) {
        g.sick[to] = h.sick[from];
        g.origin[to] = h.origin[from];
        g.drug[to] = h.drug[from];
        g.caught[to] = h.caught[from];
        g.score[to] = h.score[from];
        System.arraycopy(h.sure[from], 0, g.sure[to], 0, P);
        System.arraycopy(h.heard[from], 0, g.heard[to], 0, P);
    }

    /**
     * Behind seat w's back: every other seat gets what the seat {@code k} places on (among the other nine) had: its cold,
     * whether it was one of the first two, its medicine, its true points, what it knows. Returns how many seats now have
     * another cold, medicine or score than before.
     */
    static int shift(ColdSpread g, Hidden h, int w, int k) {
        int[] o = new int[P - 1];
        int n = 0, changed = 0;
        for (int s = 0; s < P; s++) if (s != w) o[n++] = s;
        for (int i = 0; i < n; i++) {
            int to = o[i], from = o[(i + k) % n];
            give(g, to, h, from);
            if (h.sick[to] != h.sick[from] || h.origin[to] != h.origin[from] || h.drug[to] != h.drug[from] || h.score[to] != h.score[from]) changed++;
        }
        return changed;
    }

    static final int PICKS = 4, ANSWERS = 2;

    /** Everything bot w would decide as things stand: whom it asks (four draws), whether it takes each seat's ask (two draws), its doubts, what a promise is worth to it and whether it keeps the ones it has. */
    static String decide(ColdSpread g, int w) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < PICKS; i++) s.append(g.pick(w, i * 251 + 7)).append(' ');
        for (int f = 0; f < P; f++) {
            if (f == w) continue;
            for (int i = 0; i < ANSWERS; i++) s.append(g.accepts(w, f, 13 + i * 61) ? 'y' : 'n');
            s.append(g.doubt(w, f));
            for (int i = 0; i < 4; i++) s.append(g.gain(w, f, i < 2, i % 2 == 0 ? TELL : MEET, true)).append(g.gain(w, f, i < 2, i % 2 == 0 ? TELL : MEET, false));
            s.append(' ');
        }
        s.append(g.bold(w)).append(g.tell(w, TELL, true, 5)).append(g.tell(w, TELL, false, 5));
        for (int p = 0; p < g.pact.np; p++) if (g.pact.state[p] == Pact.LIVE && (g.pact.from[p] == w || g.pact.to[p] == w)) s.append(g.pact.keeps(p, w) ? 'k' : 'b');
        return s.toString();
    }

    static String pct(int part, int whole) {
        return whole == 0 ? "0" : "" + (part * 100 + whole / 2) / whole;
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static String signed(int v) {
        return (v >= 0 ? "+" : "-") + avg(Math.abs(v));
    }

    // ---- 100 rounds of bots ----
    static int[] run(int me, int others, boolean muted) {
        int[] v = new int[12];
        for (int seed = 1; seed <= 100; seed++) {
            ColdSpread g = new ColdSpread();
            g.mute[0] = muted;
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
            g.start(seed, b);
            int turns = 0;
            while (!g.over && turns < CAP) {
                PlayCheck.turn(g);
                turns++;
            }
            if (!g.over) v[11]++;
            v[0] += g.place(0);
            if (g.place(0) == 1) v[1]++;
            if (g.everyone()) v[2]++;
            for (int s = 0; s < P; s++) {
                if (g.sick[s]) v[3]++;
                if (!g.drug[s]) v[5]++;
                for (int t = s + 1; t < P; t++) if (g.met[s][t]) v[4]++;
            }
            v[6] += turns;
            if (g.origin[0]) {
                v[7]++;
                v[8] += g.place(0);
            } else {
                v[9] += g.place(0);
                if (!g.sick[0]) v[10]++;
            }
        }
        return v;
    }

    static String series(int me, int others) {
        int[] v = run(me, others, false);
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 아홉 100판: 평균 " + avg(v[0]) + "등, 1등 " + v[1] + "번, 모두 걸려 처음 걸린 둘이 이긴 판 " + v[2] + ", 끝에 걸린 사람 평균 " + avg(v[3]) + "명, 만남 평균 " + avg(v[4])
            + "번, 쓴 약 평균 " + avg(v[5]) + "개, 판 길이 평균 " + v[6] / 100 + "바퀴. 그 자리가 처음 걸린 " + v[7] + "판은 평균 " + avg(v[8] * 100 / Math.max(1, v[7]) ) + "등, 아닌 " + (100 - v[7]) + "판은 평균 " + avg(v[9] * 100 / Math.max(1, 100 - v[7]))
            + "등이고 끝까지 멀쩡한 판 " + v[10] + (v[11] > 0 ? ", 안 끝난 판 " + v[11] : "");
    }

    static String side(String who, int[] v) {
        return who + ": 평균 " + avg(v[0]) + "등, 1등 " + v[1] + "번 (처음 걸린 " + v[7] + "판 평균 " + avg(v[8] * 100 / Math.max(1, v[7])) + "등, 아닌 판 평균 " + avg(v[9] * 100 / Math.max(1, 100 - v[7])) + "등이고 끝까지 멀쩡한 판 " + v[10] + ")";
    }

    // ---- promises, laid out by hand ----
    /**
     * 「다음에 만나요」 between two well bots, brought forward to the lap that is on, the one who asked being up. Each has
     * been told by the other that it has the cold, so nothing but the word makes them meet. {@code how}: 0 both keep it,
     * 1 the one who asked does not, 2 the other does not (and has been told nothing, so that only the broken word makes
     * it turn the ask down). What is wrong, "" if nothing, null if the seed's first seat up has the cold.
     */
    static String wordCase(long seed, int how) {
        ColdSpread g = game(seed, Game.NORMAL, Game.NORMAL, true);
        if (!toPick(g)) return "아무도 고르지 않았다";
        int a = g.asker, b = -1;
        for (int s = 0; s < P && b < 0; s++) if (s != a && !g.sick[s]) b = s;
        if (g.sick[a]) return null;
        Pact p = g.pact;
        p.temper[a] = p.temper[b] = Pact.LOYAL;
        if (p.ask(a, b, MEET) != Pact.YES) return "시드 " + seed + ": 의리형 자리가 약속을 받지 않았다";
        int q = p.last, lap = g.stepNo;
        g.due[q] = lap;
        g.heard[a][b] = ColdSpread.T_SICK + 1;
        if (how != 2) g.heard[b][a] = ColdSpread.T_SICK + 1;
        if (how == 1) p.temper[a] = Pact.FICKLE;
        if (how == 2) p.temper[b] = Pact.FICKLE;
        if (how > 0) p.roll[q] = 0; // a number that breaks, whichever side it is
        ColdSpread bare = game(seed, Game.NORMAL, Game.NORMAL, true); // the same lap with no word between them
        toPick(bare);
        bare.heard[a][b] = g.heard[a][b];
        bare.heard[b][a] = g.heard[b][a];
        int asks = 0, takes = 0, bareAsks = 0, bareTakes = 0;
        for (int i = 0; i < 20; i++) {
            if (g.pick(a, i * 50 + 3) == b) asks++;
            if (g.accepts(b, a, i * 5)) takes++;
            if (bare.pick(a, i * 50 + 3) == b) bareAsks++;
            if (bare.accepts(b, a, i * 5)) bareTakes++;
        }
        String did = "시드 " + seed + ": 20번 가운데 약속한 자리를 고른 것 " + asks + " (약속 없이 " + bareAsks + "), 그 자리가 받은 것 " + takes + " (약속 없이 " + bareTakes + ")";
        if (bareAsks != 0 || bareTakes != (how == 2 ? 20 : 0)) return did;
        if (asks != (how == 1 ? 0 : 20) || takes != (how == 2 ? 0 : 20)) return did;
        for (int n = 0; n < CAP && g.stepNo == lap && !g.over; n++) PlayCheck.turn(g);
        boolean right = how == 0 ? g.met[a][b] && p.state[q] == Pact.KEPT && p.trust[a][b] == 1 && p.trust[b][a] == 1
            : how == 1 ? p.state[q] == Pact.BROKEN && p.broke[a] == 1 && p.broke[b] == 0 && p.trust[b][a] == -2 && p.grudge[b][a]
            : !g.met[a][b] && p.state[q] == Pact.BROKEN && p.broke[b] == 1 && p.broke[a] == 0 && p.trust[a][b] == -2 && p.grudge[a][b];
        return right ? "" : did + " — 만남 " + g.met[a][b] + ", 약속 " + p.state[q] + ", 믿음 " + p.trust[a][b] + " " + p.trust[b][a];
    }

    static void wordCases(int how, String what) {
        int seen = 0, reds = 0;
        String wrong = "";
        for (int seed = 1; seed <= 40 && seen < 12; seed++) {
            String w = wordCase(seed, how);
            if (w == null) continue;
            seen++;
            if (w.length() > 0 && reds++ == 0) wrong = w;
        }
        ok(seen == 12 && reds == 0, what + " (" + seen + "판" + (reds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + reds + ", 첫 판 " + wrong) + ")");
    }

    /** 「멀쩡해요?」 put by a well bot to: 0 a bot with the cold that keeps its word, 1 one that does not (계산형), 2 a well bot. Then the two meet. What is wrong, "" if nothing. */
    static String tellCase(long seed, int how) {
        ColdSpread g = game(seed, Game.NORMAL, Game.NORMAL, true);
        int f = -1, t = -1;
        for (int s = 0; s < P; s++) {
            if (!g.sick[s] && f < 0) f = s;
            else if (g.sick[s] == (how < 2) && t < 0) t = s;
        }
        Pact p = g.pact;
        p.temper[t] = how == 1 ? Pact.CALC : Pact.LOYAL;
        if (p.ask(f, t, TELL) != Pact.YES) return "시드 " + seed + ": 답하지 않았다";
        int q = p.last, shun = 0;
        for (int i = 0; i < 20; i++) if (g.pick(f, i * 50 + 3) != t) shun++;
        String did = "시드 " + seed + ": 들은 말 " + p.told[q] + ", 약속 " + p.state[q] + ", 의심 " + g.doubt(f, t) + ", 20번 가운데 그 자리를 피한 것 " + shun;
        if (how == 0) return p.told[q] == ColdSpread.T_SICK && p.state[q] == Pact.KEPT && p.trust[f][t] == 1 && g.doubt(f, t) == ColdSpread.SURE && shun == 20 ? "" : did;
        if (p.told[q] != ColdSpread.T_WELL || p.state[q] != Pact.LIVE || g.heard[f][t] != ColdSpread.T_WELL + 1) return did;
        g.meet(f, t);
        boolean right = how == 1 ? g.sick[f] && g.score[f] == 0 && p.state[q] == Pact.BROKEN && p.trust[f][t] == -2 && p.broke[t] == 1
            : !g.sick[f] && g.score[f] == 1 && p.state[q] == Pact.KEPT && p.trust[f][t] == 1 && p.kept[t] == 1;
        return right ? "" : did + " — 만난 뒤 약속 " + p.state[q] + ", 믿음 " + p.trust[f][t] + ", 물은 자리 " + (g.sick[f] ? "걸림" : "멀쩡") + " " + g.score[f] + "점";
    }

    static void tellCases(int how, String what) {
        int reds = 0;
        String wrong = "";
        for (int seed = 1; seed <= 12; seed++) {
            String w = tellCase(seed, how);
            if (w.length() > 0 && reds++ == 0) wrong = w;
        }
        ok(reds == 0, what + " (12판" + (reds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + reds + ", 첫 판 " + wrong) + ")");
    }

    // ---- the key list ----
    /** The steps of ../keys/g67-cold-spread.keys, line by line; null if the file is not where the build keeps it. */
    static ArrayList<String[]> keyList() throws Exception {
        File f = new File("keys/g67-cold-spread.keys");
        if (!f.exists()) f = new File("demo/dunoe-survival/keys/g67-cold-spread.keys");
        if (!f.exists()) f = new File(new File(ColdSpreadCheck.class.getProtectionDomain().getCodeSource().getLocation().toURI()), "../../keys/g67-cold-spread.keys");
        if (!f.exists()) return null;
        ArrayList<String[]> lines = new ArrayList<String[]>();
        BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
        for (String l = in.readLine(); l != null; l = in.readLine()) if (l.trim().length() > 0 && !l.startsWith("#")) lines.add(l.trim().split(" +"));
        in.close();
        return lines;
    }

    /**
     * The key list played on a round of {@code seed}: the round begins on the first line's last key, and each step is its
     * key and then a loop turn for every tenth of a second it waits. Returns {the second the seats began to be opened,
     * the second the round was over (-1 = never), how many 5 or soft keys fell on or after that, the list's length in seconds}.
     */
    static int[] playList(ArrayList<String[]> lines, long seed) {
        ColdSpread g = game(seed, -1, Game.NORMAL);
        int at = 0, opened = -1, over = -1, late = 0;
        for (int l = 0; l < lines.size(); l++) {
            String[] steps = lines.get(l);
            for (int i = 0; i < steps.length; i++) {
                String key = steps[i].substring(0, steps[i].indexOf(':'));
                int tenths = Math.round(Float.parseFloat(steps[i].substring(key.length() + 1)) * 10);
                boolean menu = l == 0 && i < steps.length - 1; // the hub's keys, before the round
                if (!menu && !(l == 0)) {
                    if (g.over && (key.equals("NUM5") || key.equals("LSOFT") || key.equals("CLR"))) late++;
                    if (!g.over && !g.busy) {
                        if (key.startsWith("NUM")) press(g, key.charAt(3));
                        else if (key.equals("STAR")) press(g, '*');
                        else if (key.equals("HASH")) press(g, '#');
                        else if (key.equals("LSOFT")) PlayCheck.key(g, 0, Game.SOFT);
                    }
                }
                for (int n = 0; n < tenths; n++) {
                    at++;
                    if (menu) continue;
                    if (!g.over) PlayCheck.turn(g);
                    if (opened < 0 && g.phase == ColdSpread.P_REVEAL) opened = at / 10;
                    if (over < 0 && g.over) over = at / 10;
                }
            }
        }
        return new int[] {opened, over, late, at / 10};
    }

    public static void main(String[] args) throws Exception {
        // ---- (1) a meeting, three ways ----
        ColdSpread g = table(4, 5);
        boolean m1 = g.meet(1, 2), m2 = g.meet(4, 3), m3 = g.meet(4, 5);
        ok(m1 && g.score[1] == 1 && g.score[2] == 1 && !g.sick[1] && !g.sick[2] && g.shown[1] == 0 && g.table.said(1).equals("0점1번")
            && m2 && g.sick[3] && g.caught[3] == 0 && g.score[3] == 0 && g.score[4] == 0 && g.sure[3][4] && !g.sure[4][3]
            && m3 && g.sick[4] && g.sick[5] && g.score[4] == 0 && g.score[5] == 0 && !g.sure[5][4] && g.meets[4] == 2,
            "(1) 만남 결과 세 가지: 멀쩡 + 멀쩡 = 둘 다 1점(자리 띠의 점수는 라운드가 끝나야 바뀐다: " + g.table.said(1) + "), 걸린 사람 + 멀쩡 = 멀쩡한 쪽이 걸리고 점수는 그대로이며 걸린 쪽은 상대가 걸렸던 것을 안다, 걸린 사람끼리 = 아무 일 없다");

        // ---- (1)(2)(4) on the game: every meeting of 30 rounds of bots ----
        int both = 0, caught = 0, cured = 0, none = 0, wrong1 = 0, twice = 0, unended = 0, meetings = 0, lateCure = 0;
        for (int seed = 1; seed <= 30; seed++) {
            g = game(seed, seed % 3, (seed + 1) % 3);
            boolean[][] seen = new boolean[P][P];
            for (int n = 0; n < CAP && !g.over; n++) {
                boolean[] sick = (boolean[]) g.sick.clone(), drug = (boolean[]) g.drug.clone();
                int[] score = (int[]) g.score.clone();
                int sum = 0, after = 0, round = g.round, a = -1, b = -1, pairs = 0;
                for (int s = 0; s < P; s++) sum += g.meets[s];
                boolean close = g.busy && g.job == ColdSpread.J_CURE;
                PlayCheck.turn(g);
                for (int s = 0; s < P; s++) {
                    after += g.meets[s];
                    if (close && sick[s] && !g.sick[s]) lateCure++; // 쉬움 takes its medicine as the round closes
                    for (int t = s + 1; t < P; t++) {
                        if (!g.met[s][t] || seen[s][t]) continue;
                        seen[s][t] = true;
                        a = s;
                        b = t;
                        pairs++;
                    }
                }
                if (g.round != round || after <= sum) continue; // no meeting in this turn (a new round empties the counts)
                meetings++;
                if (pairs != 1 || after != sum + 2) {
                    twice++;
                    continue;
                }
                if (!sick[a] && !sick[b]) {
                    both++;
                    if (g.score[a] != score[a] + 1 || g.score[b] != score[b] + 1 || g.sick[a] || g.sick[b]) wrong1++;
                } else if (sick[a] && sick[b]) {
                    none++;
                    if (g.score[a] != score[a] || g.score[b] != score[b] || !g.sick[a] || !g.sick[b]) wrong1++;
                } else {
                    int v = sick[a] ? b : a, x = a + b - v;
                    boolean took = !g.sick[v] && drug[v] && !g.drug[v]; // 보통 and 어려움 take their medicine at once
                    if (took) cured++;
                    else caught++;
                    if (g.score[a] != score[a] || g.score[b] != score[b] || !g.sick[x] || !took && !(g.sick[v] && g.caught[v] == g.round)) wrong1++;
                }
            }
            if (!g.over) unended++;
        }
        ok(unended == 0 && wrong1 == 0 && both > 0 && caught > 0 && cured > 0 && none > 0, "(1) 판에서: 봇 30판의 만남 " + meetings + "번 — 멀쩡한 둘 " + both + "번은 둘 다 1점, 한쪽만 걸린 " + (caught + cured) + "번은 점수 없이 멀쩡한 쪽이 걸리고(그 자리에서 약을 먹은 것 "
            + cured + "번), 걸린 둘 " + none + "번은 아무 일 없다 (어긋난 만남 " + wrong1 + ")");

        // ---- (2) two seats meet once in a game ----
        g = table(4, 5);
        g.meet(1, 2);
        boolean again = g.meet(1, 2) || g.meet(2, 1) || g.meet(3, 3);
        int never = 0, picks = 0;
        for (int seed = 1; seed <= 10; seed++) {
            ColdSpread v = game(seed, seed % 3, (seed + 1) % 3);
            while (toPick(v)) {
                for (int i = 0; i < 6; i++) {
                    int t = v.pick(v.asker, i * 131 + 5);
                    picks++;
                    if (t >= 0 && (v.met[v.asker][t] || v.mate[t] >= 0 || t == v.asker)) never++;
                }
                PlayCheck.turn(v);
            }
        }
        int cursors = 0, offCursor = 0, myMeets = 0;
        for (int seed = 1; seed <= 12; seed++) {
            ColdSpread v = game(seed, -1, seed % 3);
            Random keys = new Random(seed * 7);
            for (int n = 0; n < CAP && !v.over; n++) {
                if (v.phase == ColdSpread.P_MINE && !v.busy) {
                    cursors++;
                    if (v.cur < 1 || v.met[0][v.cur] || v.mate[v.cur] >= 0) offCursor++;
                }
                step(v, keys);
            }
            myMeets += v.nlog;
        }
        ok(!again && g.score[1] == 1 && g.meets[1] == 1 && twice == 0 && never == 0 && offCursor == 0 && cursors > 200 && myMeets > 20,
            "(2) 같은 사람 한 번: 만났던 둘이 다시 만나려 하면 아무 일도 없다(점수 " + g.score[1] + ", 만난 수 " + g.meets[1] + "). 봇 30판의 만남 " + meetings + "번에 같은 둘이 두 번 만난 일 " + twice + ", 봇이 고른 " + picks
            + "번에 만났던 자리나 이번 차례에 짝이 있는 자리 " + never + ". 내 차례 " + cursors + "틱 동안 키를 눈 감고 눌러도 커서가 그런 자리에 선 일 " + offCursor + " (내가 만난 " + myMeets + "번)");

        // ---- (3) met nobody in a round: the cold, and no medicine for it ----
        g = table(8, 9);
        for (int s = 0; s < P; s++) g.meets[s] = s == 2 || s == 8 ? 0 : 1;
        g.closeRound();
        int stillWell = 0;
        for (int s = 0; s < P; s++) if (!g.sick[s]) stillWell++;
        boolean noDose = !g.curable(2) && !g.cure(2) && g.drug[2] && g.sick[2];
        ColdSpread idle = game(5, -1, Game.NORMAL);
        if (idle.origin[0]) idle = game(6, -1, Game.NORMAL);
        for (int n = 0; n < CAP && idle.phase != ColdSpread.P_COUNT; n++) { // the person rests on every lap and turns every ask down
            if (!idle.busy && (idle.phase == ColdSpread.P_MINE || idle.phase == ColdSpread.P_ASKME)) press(idle, '1');
            PlayCheck.turn(idle);
        }
        ok(g.sick[2] && stillWell == 7 && g.sickN == 3 && noDose && g.phase == ColdSpread.P_COUNT && idle.sick[0] && !idle.origin[0] && idle.nlog == 0 && !idle.curable(0) && "한 번도 못 만나서 걸렸어요".equals(idle.msg),
            "(3) 안 만나면 걸림: 한 라운드에 한 번도 안 만난 멀쩡한 자리는 그 라운드가 닫힐 때 걸리고(멀쩡 " + stillWell + ", 걸림 " + g.sickN + "), 그 감기에는 약이 안 듣는다. 한 번이라도 만난 자리는 그대로다. 판에서: 차례마다 쉬고 청마다 거절한 나는 1라운드 끝에 걸린다");

        // ---- (4) the medicine: in the round it was caught in, and never the first two's ----
        g = table(8, 9);
        g.meet(8, 1);
        boolean can = g.curable(1), mended = g.cure(1) && !g.sick[1] && !g.drug[1];
        g.meet(9, 1);
        boolean secondTime = !g.cure(1) && g.sick[1];
        g.meet(8, 2);
        boolean first = !g.cure(8) && g.sick[8] && g.drug[8], well = !g.cure(3) && g.drug[3], inTime = g.curable(2);
        g.closeRound();
        boolean tooLate = !g.curable(2) && !g.cure(2) && g.sick[2] && g.drug[2];
        ColdSpread mine = game(1, -1, Game.NORMAL);
        if (mine.origin[0]) mine = game(2, -1, Game.NORMAL);
        while (mine.busy) PlayCheck.turn(mine);
        if (mine.pact.ui == Pact.U_IN) press(mine, '#');
        mine.sick[0] = true;
        mine.caught[0] = mine.round;
        press(mine, '0');
        boolean myDose = !mine.sick[0] && !mine.drug[0] && "약을 먹고 나았어요".equals(mine.msg);
        press(mine, '0');
        myDose &= "걸리지 않았어요".equals(mine.msg);
        mine.origin[0] = mine.sick[0] = true;
        mine.drug[0] = true;
        press(mine, '0');
        myDose &= mine.sick[0] && mine.drug[0] && "처음부터 걸려서 약이 안 들어요".equals(mine.msg);
        ok(can && mended && secondTime && first && well && inTime && tooLate && myDose && cured > 0 && lateCure > 0,
            "(4) 약의 때와 처음 걸린 둘: 걸린 그 라운드 안에 먹으면 낫고 약이 없어진다. 다시 걸리면 약이 없다. 라운드가 닫힌 뒤에는 안 듣고 약은 남는다. 처음 걸린 둘과 멀쩡한 자리는 먹지 못한다(약이 남는다). 내 키 0 도 같다. 봇 30판에서 보통과 어려움이 걸린 자리에서 먹은 약 "
            + cured + "번, 쉬움이 라운드가 닫힐 때 먹은 약 " + lateCure + "번");

        // ---- (5) the two ways a round ends ----
        g = table(3, 7);
        int[] points = {5, 3, 5, 0, 1, 4, 0, 0, 2, 2};
        System.arraycopy(points, 0, g.score, 0, P);
        g.sick[5] = g.sick[6] = g.sick[8] = g.sick[9] = true;
        String some = "";
        for (int s = 0; s < P; s++) some += g.place(s) + (s < P - 1 ? " " : "");
        int someScore = g.score();
        for (int s = 0; s < P; s++) g.sick[s] = true;
        String all = "";
        for (int s = 0; s < P; s++) all += g.place(s) + (s < P - 1 ? " " : "");
        ColdSpread early = game(9, Game.NORMAL, Game.NORMAL);
        for (int s = 0; s < P; s++) early.sick[s] = true;
        while (early.busy) PlayCheck.turn(early);
        early.closeRound();
        boolean endsAtOnce = early.phase == ColdSpread.P_COUNT && early.sickN == P;
        int shown = 0;
        for (int n = 0; n < CAP && !early.over; n++) {
            PlayCheck.turn(early);
            if (early.phase == ColdSpread.P_REVEAL) shown++;
        }
        endsAtOnce &= early.over && early.round == 1 && early.stepNo == 0 && early.score() == (early.origin[0] ? 30 : early.score[0]);
        ColdSpread whole = game(9, Game.NORMAL, Game.NORMAL);
        finish(whole);
        ok(some.equals("1 3 1 5 4 7 10 5 8 8") && someScore == 15 && all.equals("3 6 3 1 9 5 10 1 7 7") && g.score() == 5 && endsAtOnce && shown >= 70 && whole.over && !whole.everyone() && whole.round == 3 && whole.stepNo == 9
            && g.scoreText(30).equals("모두 옮겼어요") && g.scoreText(15).equals("멀쩡 5점") && g.scoreText(4).equals("걸림 4점"),
            "(5) 끝나는 두 갈래: 멀쩡한 사람이 남으면 세 라운드 아홉 번의 만남 뒤에 멀쩡한 사람이 점수 순으로 앞이고, 그 아래 처음 걸린 둘, 그 아래 옮은 사람이 점수 순이다: " + some + ". 모두 걸리면 그 라운드가 닫힐 때 바로 끝나고 처음 걸린 둘이 1등, 나머지가 점수 순이다: " + all
            + ". 밝히는 화면 " + shown + "틱");

        // ---- information: who has the cold is in no bot's reckoning and on no screen until the end ----
        int probes = 0, moved = 0, differ = 0;
        String where = "";
        for (int seed = 1; seed <= 12; seed++) {
            g = game(seed, seed % 3, (seed + 1) % 3);
            while (toPick(g)) {
                for (int w = 0; w < P; w++) {
                    String a = decide(g, w);
                    Hidden h = take(g);
                    int changed = shift(g, h, w, 1 + probes % (P - 2));
                    String b = decide(g, w);
                    put(g, h);
                    probes++;
                    if (changed > 0) moved++;
                    if (!a.equals(b) && differ++ == 0) where = "시드 " + seed + " 만남 " + g.stepNo + " 자리 " + w;
                }
                PlayCheck.turn(g);
            }
        }
        // The same seed twice, nobody speaking, 쉬움 or 보통 round the table: in the second round the first two are other
        // seats, behind seat 0's back (if it is one of them it stays one). Through the first round, for as long as seat 0
        // has not itself met a seat that has the cold in one of the two rounds only, who asks whom and who takes it is the
        // same, and so is seat 0's screen: what came of the others' meetings is nowhere on it.
        int sameLaps = 0, apartEarly = 0, shotsApart = 0, endsApart = 0, pairs = 0, movedSeats = 0;
        for (int seed = 1; seed <= 20; seed++) {
            ColdSpread a = game(seed, Game.NORMAL, seed % 2, true), b = game(seed, Game.NORMAL, seed % 2, true);
            int put = a.origin[0] ? 1 : 0;
            for (int s = 1; s < P; s++) b.sick[s] = b.origin[s] = false;
            for (int s = 1; s < P && put < 2; s++) {
                if (a.origin[s]) continue;
                b.sick[s] = b.origin[s] = true;
                put++;
                movedSeats++;
            }
            for (int n = 0; n < CAP && a.stepNo < ColdSpread.MEETS && a.sick[0] == b.sick[0] && a.score[0] == b.score[0] && a.drug[0] == b.drug[0]; n++) {
                if (!seen(a).equals(seen(b))) apartEarly++;
                if (!painted(a).equals(painted(b))) shotsApart++;
                sameLaps++;
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            pairs++;
            finish(a);
            finish(b);
            String ea = "", eb = "";
            for (int s = 0; s < P; s++) {
                ea += (a.sick[s] ? "S" : "w") + a.score[s];
                eb += (b.sick[s] ? "S" : "w") + b.score[s];
            }
            if (!ea.equals(eb)) endsApart++;
        }
        ok(differ == 0 && moved > probes / 2 && apartEarly == 0 && sameLaps > 1000 && movedSeats > pairs && endsApart == pairs,
            "정보 구조: 봇의 판단 입력에 남의 숨은 값(누가 걸렸나, 처음 걸린 둘, 누가 약을 썼나, 띠에 안 뜬 점수)이 없다 — 봇 12판에서 봇이 고를 때마다 한 봇만 빼고 나머지 아홉 자리의 숨은 값을 몰래 옆으로 돌려도(" + probes + "번 가운데 실제로 바뀐 것 " + moved
            + "번) 그 봇이 고르는 상대와 수락이 같다 (견준 판단 " + probes * (PICKS + ANSWERS * (P - 1)) + "번, 달라진 것 " + differ + (differ == 0 ? "" : ", 첫 곳 " + where) + "). 같은 시드의 두 판에서 한 봇만 빼고 처음 걸린 둘을 다른 자리로 옮기면(" + pairs + "쌍, 옮긴 자리 " + movedSeats
            + ") 그 봇이 한쪽 판에서만 걸린 자리와 만나기 전까지 첫 라운드 " + sameLaps + "바퀴는 누가 누구에게 청하고 받는지가 같고(달라진 바퀴 " + apartEarly + "), 끝은 " + endsApart + "쌍이 달라진다");

        int shots = 0, movedShots = 0, apart = 0, opened = 0;
        for (int seed = 1; seed <= 8; seed++) {
            g = game(seed, -1, seed % 3);
            Random keys = new Random(seed * 31);
            for (int n = 0; n < CAP && !g.over; n++) {
                String a = painted(g);
                Hidden h = take(g);
                int changed = shift(g, h, 0, 1 + n % (P - 2));
                String b = painted(g);
                put(g, h);
                if (g.phase < ColdSpread.P_REVEAL) {
                    shots++;
                    if (changed > 0) movedShots++;
                    if (!a.equals(b)) apart++;
                } else if (!a.equals(b)) {
                    opened++;
                }
                step(g, keys);
            }
        }
        ok(apart == 0 && movedShots > shots / 2 && opened > 100 && shotsApart == 0, "정보 구조: 그리기 상태에도 없다 — 내가 앉은 여덟 판에서 키를 눈 감고 누르며 바퀴마다 남의 숨은 값을 몰래 돌려 그려도 밝히기 전 화면 " + shots + "장(실제로 바뀐 것 " + movedShots
            + "장)이 글자와 칠까지 같고(달라진 화면 " + apart + "), 밝히는 화면부터 달라진다 (" + opened + "장). 처음 걸린 둘을 옮긴 두 판의 첫 라운드 화면 " + sameLaps + "장도 같다 (달라진 화면 " + shotsApart + "): 남들의 만남에서 점수가 올랐는지는 라운드가 닫히기 전에 어디에도 안 뜬다");

        // ---- promises ----
        wordCases(0, "약속의 뜻: 「다음에 만나요」를 지키는 둘(의리형)은 서로 걸렸다는 말을 들었어도 그 차례에 먼저 온 쪽이 상대를 고르고 상대가 받아서 만난다. 약속 없이는 20번 가운데 0번 고르고 0번 받는다. 약속은 지킨 것으로 남고 믿음이 서로 +1");
        wordCases(1, "약속의 뜻: 깨기로 한 쪽(변덕형, 깨는 수)이 먼저 오면 약속과 반대로 간다 — 20번 가운데 0번 그 자리를 고르고, 약속은 깨진 것으로 남고, 배신당한 의리형 자리의 믿음이 -2 이고 앙금이 남는다");
        wordCases(2, "약속의 뜻: 깨기로 한 쪽이 청을 받으면 약속과 반대로 간다 — 약속이 없으면 20번 모두 받을 청을 20번 모두 거절하고, 약속은 깨진 것으로 남고, 청한 의리형 자리의 믿음이 -2 이고 앙금이 남는다");
        tellCases(0, "약속의 뜻: 「멀쩡해요?」에 걸린 의리형은 「나는 걸렸어요」라고 한다. 그 말은 그 자리에서 지킨 약속이 되고(믿음 +1), 들은 봇은 그 자리를 끝까지 의심해(9) 20번 가운데 20번 피한다");
        tellCases(1, "약속의 뜻: 걸린 계산형은 거짓으로 「나는 멀쩡해요」라고 한다. 믿고 만난 봇은 점수가 안 오르고 걸리며, 그때 거짓말이 들켜 약속이 깨진 것으로 남고 믿음이 -2");
        tellCases(2, "약속의 뜻: 멀쩡한 자리는 「나는 멀쩡해요」라고 하고, 둘이 만나 점수가 오르면 지킨 약속이 된다(믿음 +1)");

        int same = 0, made = 0, talked = 0;
        for (int seed = 1; seed <= 6; seed++) {
            ColdSpread a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < CAP && !a.over; n++) {
                if (n % 40 == 12 && !a.busy) { // 말 걸기: the first seat that can be spoken to, its line by the turn
                    char[] talk = {'*', '5', n % 80 == 12 ? '5' : '8', '5'};
                    for (int k = 0; k < talk.length; k++) {
                        press(a, talk[k]);
                        press(b, talk[k]);
                    }
                }
                step(a, ka);
                step(b, kb);
            }
            boolean eq = a.over && b.over && state(a).equals(state(b)) && a.pact.np == b.pact.np;
            for (int p = 0; p < a.pact.np && eq; p++) {
                eq &= a.pact.offer[p] == b.pact.offer[p] && a.due[p] == b.due[p] && a.breach[p] == b.breach[p] && a.was[p] == b.was[p];
                if (a.pact.from[p] == 0) talked++;
            }
            for (int s = 0; s < P && eq; s++) for (int o = 0; o < P; o++) eq &= a.pact.trust[s][o] == b.pact.trust[s][o] && a.pact.grudge[s][o] == b.pact.grudge[s][o];
            if (eq) same++;
            made += a.pact.np;
        }
        ok(same == 6 && talked > 10, "같은 시드 같은 키면 약속의 결과가 같다: 여섯 판을 같은 키로 두 번 돌리면 약속 " + made + "건(내가 건 것 " + talked + "건)의 상대, 종류, 뽑힌 수, 들은 말, 지킴과 깨짐, 믿음, 누가 걸렸는지와 점수가 모두 같다 (" + same + "/6)");

        // ---- the keys ----
        g = game(4, -1, Game.NORMAL);
        while (g.busy) PlayCheck.turn(g);
        if (g.pact.ui == Pact.U_IN) press(g, '#');
        press(g, '9');
        boolean keys = g.table.scores;
        press(g, '5');
        press(g, '0');
        keys &= g.table.scores && g.msg == null;
        press(g, '#');
        keys &= !g.table.scores && !g.logUp;
        press(g, '7');
        keys &= g.table.all;
        press(g, '0');
        keys &= !g.table.all && g.msg == null;
        press(g, '#');
        keys &= g.logUp && painted(g).indexOf("내 만남 기록@") >= 0;
        press(g, '#');
        press(g, '0');
        keys &= !g.logUp && g.msg != null && g.drug[0];
        ok(keys, "    키: 9 는 점수판(9 나 # 로 닫는다), 7 은 소문(7 이나 0 으로 닫는다), # 은 내 만남 기록, 0 은 약. 판이 떠 있는 동안에는 5 와 0 이 판 뒤로 가지 않는다");

        // ---- the clocks: a round nobody touches ends ----
        int longest = 0, longSeed = 0, idleMeets = 0;
        for (int seed = 1; seed <= 30; seed++) {
            g = game(seed, -1, seed % 3);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            idleMeets += g.nlog;
            if (!g.over) ticks = CAP;
            if (ticks > longest) {
                longest = ticks;
                longSeed = seed;
            }
        }
        ok(longest <= 3600, "시간 초과: 아무 키도 누르지 않아도 내 차례는 10초 뒤 쉬고 청은 5초 뒤 받아서 판이 끝난다 — 30판 가운데 가장 긴 판이 " + longest + "틱 = " + longest / 600 + "분 " + longest % 600 / 10 + "초 (시드 " + longSeed
            + "), 그 30판에서 내가 만난 " + idleMeets + "번은 모두 받은 청이다");

        ArrayList<String[]> list = keyList();
        if (list == null) {
            ok(false, "키 목록: keys/g67-cold-spread.keys 를 찾지 못했다");
        } else {
            int ended = 0, late = 0, firstOpen = 9999, lastOver = 0, length = 0, fives = 0;
            for (int l = 1; l < list.size(); l++) for (String k : list.get(l)) if (k.startsWith("NUM5:")) fives++;
            for (int seed = 1; seed <= 40; seed++) {
                int[] v = playList(list, seed);
                if (v[1] >= 0) ended++;
                late += v[2];
                firstOpen = Math.min(firstOpen, v[0] < 0 ? 9999 : v[0]);
                lastOver = Math.max(lastOver, v[1]);
                length = v[3];
            }
            ok(ended == 40 && late == 0 && fives > 0 && length <= 420 && lastOver + 3 < length, "키 목록: keys/g67-cold-spread.keys 를 틱으로 옮겨 넣으면(키마다 뒤의 초 x 10 바퀴) 40판이 모두 끝나고 예외가 없다 — 목록 " + length + "초, 밝히는 화면이 가장 이른 판 " + firstOpen
                + "초, 결과 카드가 가장 늦은 판 " + lastOver + "초, 판 안에서 누른 5 " + fives + "번 가운데 판이 끝난 뒤에 떨어진 것 " + late);
        }

        // ---- the bots ----
        String line = series(Game.HARD, Game.NORMAL);
        ok(line.equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        String normal = series(Game.NORMAL, Game.NORMAL);
        ok(normal.equals(PINNED_NORMAL), "    " + normal);
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.HARD));
        int[] hard = run(Game.HARD, Game.NORMAL, false), plain = run(Game.NORMAL, Game.NORMAL, false);
        ok(hard[0] < plain[0], "    어려움 봇은 보통 봇 아홉 사이에서 보통 봇보다 평균 등수가 좋다: " + avg(hard[0]) + "등 대 " + avg(plain[0]) + "등 (띠에 열린 자리 가운데 몇이 걸렸는지 수로 따지고, 약이 있어도 덜 무릅쓴다)");
        String talk = "";
        for (int lvl = Game.NORMAL; lvl <= Game.HARD; lvl++) {
            int[] with = run(lvl, Game.NORMAL, false), without = run(lvl, Game.NORMAL, true);
            talk += "약속 있음 대 없음 (" + Hub.LEVELS[lvl] + " 하나와 보통 아홉, 같은 시드 100판): " + side("말을 거는 자리", with) + " / " + side("말을 걸지도 받지도 않는 자리", without) + " → 평균 등수 차 " + signed(with[0] - without[0])
                + ", 1등 " + (with[1] - without[1] >= 0 ? "+" : "") + (with[1] - without[1]) + "번" + (lvl == Game.NORMAL ? ". " : "");
        }
        ok(talk.equals(PINNED_TALK), "    " + talk);
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 보통 아홉 100판: 평균 3.53등, 1등 37번, 모두 걸려 처음 걸린 둘이 이긴 판 8, 끝에 걸린 사람 평균 6.09명, 만남 평균 34.68번, 쓴 약 평균 7.69개, 판 길이 평균 736바퀴. 그 자리가 처음 걸린 25판은 평균 4.60등, 아닌 75판은 평균 3.17등이고 끝까지 멀쩡한 판 64";
    static final String PINNED_NORMAL = "보통 하나와 보통 아홉 100판: 평균 4.49등, 1등 32번, 모두 걸려 처음 걸린 둘이 이긴 판 8, 끝에 걸린 사람 평균 5.92명, 만남 평균 35.96번, 쓴 약 평균 7.88개, 판 길이 평균 724바퀴. 그 자리가 처음 걸린 25판은 평균 5.16등, 아닌 75판은 평균 4.26등이고 끝까지 멀쩡한 판 40";
    static final String PINNED_TALK = "약속 있음 대 없음 (보통 하나와 보통 아홉, 같은 시드 100판): 말을 거는 자리: 평균 4.49등, 1등 32번 (처음 걸린 25판 평균 5.16등, 아닌 판 평균 4.26등이고 끝까지 멀쩡한 판 40) / 말을 걸지도 받지도 않는 자리: 평균 4.39등, 1등 27번 (처음 걸린 25판 평균 4.72등, 아닌 판 평균 4.28등이고 끝까지 멀쩡한 판 38) → 평균 등수 차 +0.10, 1등 +5번. 약속 있음 대 없음 (어려움 하나와 보통 아홉, 같은 시드 100판): 말을 거는 자리: 평균 3.53등, 1등 37번 (처음 걸린 25판 평균 4.60등, 아닌 판 평균 3.17등이고 끝까지 멀쩡한 판 64) / 말을 걸지도 받지도 않는 자리: 평균 3.90등, 1등 34번 (처음 걸린 25판 평균 4.80등, 아닌 판 평균 3.60등이고 끝까지 멀쩡한 판 60) → 평균 등수 차 -0.37, 1등 +3번";
}
