/*
 * 두 마을 도둑 (G68): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a promise does, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class VillageThiefCheck {
    static int bad;
    static final int P = VillageThief.P, CAP = 30000, BIG = VillageThief.BIG, SMALL = VillageThief.SMALL;
    static final int[] HOMES = {0, 0, 0, 0, 0, 1, 1, 1};

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static VillageThief game(long seed, int[] bots, boolean muted) {
        VillageThief g = new VillageThief();
        for (int s = 0; s < P; s++) g.mute[s] = muted;
        g.start(seed, bots);
        return g;
    }

    static VillageThief game(long seed, int me, int others) {
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        return game(seed, b, false);
    }

    /** On to {@code phase} with no bot job open. False if the round ended first (or never got there). */
    static boolean to(VillageThief g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return !g.busy && g.phase == phase;
    }

    static boolean finish(VillageThief g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    static void press(VillageThief g, char c) {
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(VillageThief g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static String row(int[] a) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < a.length; i++) s.append(i == 0 ? "" : " ").append(a[i]);
        return s.toString();
    }

    static String places(VillageThief g) {
        String s = "";
        for (int i = 0; i < P; i++) s += g.place(i);
        return s;
    }

    /** Seats 0 ~ 4 in the big village and 5 ~ 7 in the small one, nobody outside, this thief and this gold. */
    static void lay(VillageThief g, int thief, int[] gold) {
        System.arraycopy(HOMES, 0, g.vil, 0, P);
        System.arraycopy(gold, 0, g.gold, 0, P);
        g.thief = thief;
        g.out[BIG] = g.out[SMALL] = -1;
    }

    static int[] tens(int thief) {
        int[] v = new int[P];
        for (int s = 0; s < P; s++) v[s] = s == thief ? 0 : VillageThief.START;
        return v;
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '*', '0', '9', '5', '6'};

    /** One loop turn with, one time in three, a key from {@code keys}. */
    static void step(VillageThief g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.busy && !g.over) press(g, c);
        if (!g.over) PlayCheck.turn(g);
    }

    /**
     * What seat x has gone through: what is public (where everyone is, the opened votes, who went out) and its own gold
     * and night. {@code list}: the list of gold too, which is public as well but which no bot's vote reads.
     */
    static String seen(VillageThief g, int x, boolean list) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.round).append('/').append(g.busy).append('/').append(g.out[BIG]).append(',').append(g.out[SMALL]).append('/').append(g.listAt).append(':');
        for (int i = 0; i < P; i++) s.append(g.vil[i]).append(',').append(g.vote[i]).append(',').append(g.got[i]).append(',').append(list ? g.list[i] : 0).append(' ');
        return s.append(g.gold[x]).append(g.lost[x]).append(g.thief == x).toString();
    }

    /** Every promise standing so far is put down, so that a check's own promise is the only one the next list settles. */
    static void hush(VillageThief g) {
        for (int p = 0; p < g.pact.np; p++) if (g.pact.state[p] == Pact.LIVE) g.pact.state[p] = Pact.OFF;
    }

    /** What seat x has made of it: its doubt, the nights it counts, whom it cleared, how strongly it wants each seat out, and its vote. */
    static String judge(VillageThief g, int x) {
        StringBuffer s = new StringBuffer();
        for (int o = 0; o < P; o++) s.append(g.sus[x][o]).append(',').append(g.met[x][o]).append(',').append(g.clear[x][o]).append(',').append(o == x ? 0 : g.want(x, o)).append(' ');
        return s.append(g.plan[x]).append('/').append(x == 0 ? g.cv : 0).toString();
    }

    /** The whole round as text: what every seat holds and did, and every promise. */
    static String state(VillageThief g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.round).append('/').append(g.thief).append('/').append(g.cv).append(':');
        for (int i = 0; i < P; i++) s.append(seen(g, i, true)).append(judge(g, i)).append('|');
        Pact p = g.pact;
        for (int q = 0; q < p.np; q++) s.append(p.from[q]).append('>').append(p.to[q]).append(':').append(p.offer[q]).append('=').append(p.state[q]).append(',').append(p.told[q]).append(',').append(p.roll[q]).append(' ');
        for (int a = 0; a < P; a++) for (int b = 0; b < P; b++) s.append(p.trust[a][b]).append(p.grudge[a][b] ? 'g' : '.');
        return s.toString();
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static String per(int sum, int n) {
        return n == 0 ? "0.00" : avg((sum * 100 + n / 2) / n);
    }

    // ---- hidden things, swapped behind the screen ----
    static int[] keptGold = new int[P];
    static int keptThief;

    /** The other seats' gold handed one seat on, and the thief (if it is not seat 0) moved one seat on. True if that changed anything. */
    static boolean shuffled(VillageThief g) {
        System.arraycopy(g.gold, 0, keptGold, 0, P);
        keptThief = g.thief;
        boolean moved = false;
        for (int s = 1; s < P; s++) {
            g.gold[s] = keptGold[s % (P - 1) + 1];
            moved |= g.gold[s] != keptGold[s];
        }
        if (g.thief != 0) {
            g.thief = g.thief % (P - 1) + 1;
            moved = true;
        }
        return moved;
    }

    static void restore(VillageThief g) {
        System.arraycopy(keptGold, 0, g.gold, 0, P);
        g.thief = keptThief;
    }

    // ---- 100 rounds of bots ----
    static int[] run(int me, int others, boolean muted) {
        int[] v = new int[16];
        for (int seed = 1; seed <= 100; seed++) {
            VillageThief g = new VillageThief();
            g.mute[0] = muted;
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
            g.start(seed, b);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                boolean job = g.busy;
                int ph = g.phase;
                PlayCheck.turn(g);
                if (!job) ticks++;
                if (ph == VillageThief.P_SHOW && g.phase == VillageThief.P_NIGHT && g.isOut(g.thief)) v[2]++;
            }
            if (!g.over) v[15]++;
            if (g.thiefFirst()) v[0]++;
            v[1] += g.gold[g.thief];
            if (g.vil[g.thief] == SMALL) v[3]++;
            v[4] += g.place(0);
            if (g.thief == 0) {
                v[5]++;
                if (g.thiefFirst()) v[6]++;
            } else {
                v[7] += g.place(0);
                v[13] += g.gold[0];
                if (g.vil[0] != g.vil[g.thief]) v[8]++;
            }
            v[9] += ticks;
            v[10] += g.pact.np;
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT) v[11]++;
                if (g.pact.state[p] == Pact.BROKEN) v[12]++;
            }
        }
        return v;
    }

    static String series(int me, int others) {
        int[] v = run(me, others, false);
        int asVillager = 100 - v[5];
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 일곱 100판: 도둑이 1등 " + v[0] + "번, 도둑 금 평균 " + avg(v[1]) + "개, 도둑이 밖에서 잔 밤 평균 " + avg(v[2]) + "/10, 큰 마을이 이긴 판 " + v[3] + ", 0번 자리 평균 " + avg(v[4]) + "등 (주민인 "
            + asVillager + "판 평균 " + per(v[7], asVillager) + "등, 금 " + per(v[13], asVillager) + "개, 이긴 마을에 있던 판 " + v[8] + " / 도둑인 " + v[5] + "판 가운데 1등 " + v[6] + "), 판 길이 평균 " + v[9] / 100 + "틱, 약속 " + v[10] + "건 가운데 지킨 것 " + v[11]
            + " 깨진 것 " + v[12] + (v[15] > 0 ? ", 안 끝난 판 " + v[15] : "");
    }

    static String side(String who, int[] v) {
        int asVillager = 100 - v[5];
        return who + ": 평균 " + avg(v[4]) + "등, 주민일 때 " + per(v[7], asVillager) + "등에 금 " + per(v[13], asVillager) + "개, 이긴 마을에 있던 판 " + v[8] + "/" + asVillager + ", 도둑일 때 1등 " + v[6] + "/" + v[5];
    }

    // ---- promises ----
    /**
     * The person's round stopped at the first vote; three bots of the big village: f asks s to vote x out with it.
     * {@code keep}: s is loyal; else s is fickle with its number set to break. What is wrong, "" if nothing.
     */
    static String voteWord(long seed, boolean keep) {
        VillageThief g = game(seed, -1, Game.NORMAL);
        if (!to(g, VillageThief.P_VOTE)) return "표를 줄 때까지 못 갔다";
        if (g.pact.ui == Pact.U_IN) press(g, '#');
        int[] m = new int[3];
        int k = 0;
        for (int s = 1; s < P && k < 3; s++) if (g.vil[s] == BIG) m[k++] = s;
        int f = m[0], s = m[1], x = m[2];
        Pact p = g.pact;
        p.temper[s] = p.temper[f] = Pact.LOYAL;
        p.trust[s][f] = 3;
        p.trust[f][s] = 0;
        if (p.ask(f, s, Pact.offer(Pact.VOTE, x, 0)) != Pact.YES) return "의리형 자리가 제안을 받지 않았다";
        int q = p.last;
        if (!keep) {
            p.temper[s] = Pact.FICKLE;
            p.roll[q] = 4;
        }
        if (p.keeps(q, s) != keep) return "지킬지가 차린 것과 다르다";
        for (int r = 0; r < 1000; r += 37) { // whatever the seed draws
            int v = g.decide(s, r);
            if (keep ? v != x : v == x || v == s || v < 0 || g.vil[v] != BIG) return "약속한 자리 " + x + ", 뽑은 수 " + r + "에서 표 " + v;
        }
        g.plan[s] = g.decide(s, 0);
        g.plan[f] = g.decide(f, 0);
        press(g, '5');
        if (!to(g, VillageThief.P_SHOW)) return "표가 열리지 않았다";
        boolean right = g.vote[f] == x && (g.vote[s] == x) == keep && p.state[q] == (keep ? Pact.KEPT : Pact.BROKEN) && p.trust[f][s] == (keep ? 1 : -2) && p.grudge[f][s] != keep;
        return right ? "" : "표 " + g.vote[f] + ", " + g.vote[s] + " (약속한 자리 " + x + "), 약속 " + p.state[q] + ", 믿음 " + p.trust[f][s] + ", 앙금 " + p.grudge[f][s];
    }

    static void voteWords(boolean keep, String what) {
        int reds = 0;
        String wrong = "";
        for (int seed = 1; seed <= 12; seed++) {
            String w = voteWord(seed, keep);
            if (w.length() > 0 && reds++ == 0) wrong = "시드 " + seed + ": " + w;
        }
        ok(reds == 0, what + " (12판" + (reds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + reds + ", 첫 판 " + wrong) + ")");
    }

    /** A round stopped at the first vote, with bot {@code f} having asked bot {@code t} its gold: the promise's index, -1 if it was not answered. */
    static int asks(VillageThief g, int f, int t) {
        Pact p = g.pact;
        p.temper[t] = Pact.LOYAL;
        p.trust[t][f] = 3;
        p.trust[f][t] = 0;
        g.sus[f][t] = 0;
        return p.ask(f, t, Pact.offer(Pact.TELL, f, 0)) == Pact.YES ? p.last : -1;
    }

    /** The key list keys/g68-village-thief.keys as text: beside the build's test classes (out/test), or under the folder the check is run from. */
    static String keyList() {
        try {
            java.io.File f = new java.io.File(new java.io.File(VillageThiefCheck.class.getProtectionDomain().getCodeSource().getLocation().toURI()), "../../keys/g68-village-thief.keys");
            if (!f.isFile()) f = new java.io.File("keys/g68-village-thief.keys");
            return f.isFile() ? new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8") : null;
        } catch (Exception e) {
            return null;
        }
    }

    static int ticksOf(String step) {
        return (int) Math.round(Double.parseDouble(step.substring(step.indexOf(':') + 1)) * 10);
    }

    /**
     * The key list played into a round of {@code seed}: every step is its key and then a loop turn for each tenth of a
     * second after it. Returns {the tick the round was over (-1 = never), the list's length in ticks, steps that began
     * while the thief was being shown, the tick of the last 5 or left soft key, keys the result card hears after the end}.
     */
    static int[] played(String list, long seed) {
        VillageThief g = game(seed, -1, Game.NORMAL);
        String[] lines = list.split("\n");
        int at = 0, over = -1, shown = 0, last5 = 0, late = 0;
        boolean first = true;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.length() == 0 || line.charAt(0) == '#') continue;
            String[] steps = line.split(" +");
            for (int k = 0; k < steps.length; k++) {
                String name = steps[k].substring(0, steps[k].indexOf(':'));
                int n = ticksOf(steps[k]);
                if (first && k < steps.length - 1) continue; // the first line is the hub's, up to the 5 that starts the round
                if (g.busy) PlayCheck.turn(g);
                if (g.phase == VillageThief.P_REVEAL) shown++;
                boolean five = name.equals("NUM5") || name.equals("LSOFT") || name.equals("CLR");
                if (!first) {
                    if (five) last5 = at;
                    if (five && g.over) late++;
                    if (name.equals("STAR")) press(g, '*');
                    else if (name.equals("HASH")) press(g, '#');
                    else if (name.startsWith("NUM")) press(g, name.charAt(3));
                    else if (name.equals("LSOFT")) PlayCheck.key(g, 0, Game.SOFT);
                }
                for (int j = 0; j < n; j++) {
                    if (g.over) continue;
                    if (g.busy) PlayCheck.turn(g);
                    PlayCheck.turn(g);
                    at++;
                    if (g.over) over = at;
                }
            }
            first = false;
        }
        int length = 0;
        first = true;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.length() == 0 || line.charAt(0) == '#') continue;
            String[] steps = line.split(" +");
            for (int k = first ? steps.length - 1 : 0; k < steps.length; k++) length += ticksOf(steps[k]);
            first = false;
        }
        return new int[] {over, length, shown, last5, late};
    }

    public static void main(String[] args) {
        // ---- (1) the night ----
        VillageThief g = game(3, Game.EASY, Game.EASY);
        lay(g, 2, tens(2));
        g.out[BIG] = 4;
        g.out[SMALL] = 7;
        int took = g.steal();
        String stayed = row(g.gold);
        boolean marks = g.lost[0] && g.lost[1] && g.lost[3] && !g.lost[2] && !g.lost[4] && !g.lost[5] && !g.lost[6] && !g.lost[7];
        lay(g, 2, tens(2));
        g.out[BIG] = 2;
        g.out[SMALL] = 7;
        int tookOut = g.steal();
        String outside = row(g.gold);
        lay(g, 6, tens(6));
        g.out[BIG] = 4;
        g.out[SMALL] = 7;
        int tookSmall = g.steal();
        String small = row(g.gold);
        int[] poor = tens(2);
        poor[1] = 0;
        lay(g, 2, poor);
        g.out[BIG] = 4;
        g.out[SMALL] = 7;
        int tookPoor = g.steal();
        ok(took == 3 && stayed.equals("9 9 3 9 10 10 10 10") && marks && tookOut == 0 && outside.equals("10 10 0 10 10 10 10 10") && tookSmall == 1 && small.equals("10 10 10 10 10 9 1 10") && tookPoor == 2
            && row(g.gold).equals("9 0 2 9 10 10 10 10") && !g.lost[1],
            "(1) 밤 도둑질: 큰 마을에 남은 도둑은 같은 마을에서 잔 셋에게서 1개씩 3개를 얻고(" + stayed + ") 밖에서 잔 자리와 다른 마을은 그대로다. 도둑이 밖에서 자면 아무도 안 잃는다(" + outside + "). 작은 마을에서는 남은 하나에게서 1개(" + small
                + "). 금이 0개인 자리에게서는 못 훔친다(" + row(g.gold) + ")");

        // ---- (2) the morning ----
        lay(g, 2, tens(2));
        g.out[BIG] = 4;
        g.out[SMALL] = 7;
        g.morning();
        int big = 0;
        for (int s = 0; s < P; s++) if (g.vil[s] == BIG) big++;
        ok(g.vil[4] == SMALL && g.vil[7] == BIG && big == 5 && row(g.vil).equals("0 0 0 0 1 1 1 0"), "(2) 맞바꾸기: 큰 마을에서 나간 자리는 아침에 작은 마을로, 작은 마을에서 나간 자리는 큰 마을로 들어가 다섯과 셋이 그대로다 (마을: " + row(g.vil) + ")");

        // ---- (1)(2)(5) on the game: every night of 30 rounds of bots ----
        int nights = 0, quiet = 0, wrongNight = 0, wrongSize = 0, wrongMove = 0, wrongOut = 0, draws = 0, drawnHigh = 0, golds = 0, unended = 0;
        for (int seed = 1; seed <= 30; seed++) {
            g = game(seed, seed % 3, (seed + 1) % 3);
            int[] before = (int[]) g.gold.clone(), home = (int[]) g.vil.clone();
            for (int n = 0; n < CAP && !g.over; n++) {
                int ph = g.phase;
                PlayCheck.turn(g);
                int inBig = 0;
                for (int s = 0; s < P; s++) {
                    if (g.vil[s] == BIG) inBig++;
                    String line = g.table.said(s);
                    if (line != null && line.endsWith("개")) golds++;
                }
                if (inBig != 5) wrongSize++;
                if (ph == VillageThief.P_OPEN && g.phase == VillageThief.P_SHOW) { // the votes are counted: who goes out
                    for (int v = 0; v < 2; v++) {
                        int most = 0, ties = 0, lowest = -1;
                        for (int s = 0; s < P; s++) if (g.vil[s] == v) most = Math.max(most, g.got[s]);
                        for (int s = P - 1; s >= 0; s--) {
                            if (g.vil[s] != v || g.got[s] != most) continue;
                            ties++;
                            lowest = s;
                        }
                        int o = g.out[v];
                        if (o < 0 || g.vil[o] != v || g.got[o] != most) wrongOut++;
                        if (ties > 1) draws++;
                        if (ties > 1 && o != lowest) drawnHigh++;
                    }
                    for (int s = 0; s < P; s++) if (g.vote[s] == s || g.vote[s] < 0 || g.vil[g.vote[s]] != g.vil[s]) wrongOut++;
                }
                if (ph == VillageThief.P_SHOW && g.phase == VillageThief.P_NIGHT) { // the night has been
                    nights++;
                    boolean away = g.isOut(g.thief);
                    if (away) quiet++;
                    int gain = 0;
                    for (int s = 0; s < P; s++) {
                        if (s == g.thief) continue;
                        boolean beside = !away && g.vil[s] == g.vil[g.thief] && !g.isOut(s);
                        if (before[s] - g.gold[s] != (beside ? 1 : 0) || g.lost[s] != beside) wrongNight++;
                        gain += before[s] - g.gold[s];
                    }
                    if (g.gold[g.thief] - before[g.thief] != gain || gain != (away ? 0 : g.vil[g.thief] == BIG ? 3 : 1)) wrongNight++;
                    before = (int[]) g.gold.clone();
                    home = (int[]) g.vil.clone();
                }
                if (ph == VillageThief.P_NIGHT && g.phase == VillageThief.P_MORN) { // the morning: the two who were outside, and nobody else, have moved
                    for (int s = 0; s < P; s++) if (g.vil[s] != (g.isOut(s) ? 1 - home[s] : home[s])) wrongMove++;
                }
            }
            if (!g.over) unended++;
        }
        boolean whole = nights == 300 && unended == 0;
        ok(whole && wrongNight == 0 && quiet > 0 && quiet < nights, "(1) 판에서: 봇 30판의 밤 " + nights + "번 모두 도둑이 마을에 남았으면 그 마을에서 잔 다른 모두가 1개씩 잃어 도둑이 그만큼(큰 마을 3, 작은 마을 1) 얻고, 도둑이 밖에서 잔 " + quiet + "번은 아무도 잃지 않았다 (어긋난 밤 "
            + wrongNight + ")");
        ok(whole && wrongSize == 0 && wrongMove == 0, "(2) 판에서: 아침마다 밖에서 잔 둘만 반대 마을로 들어갔고, 판 내내 큰 마을은 다섯 작은 마을은 셋이다 (어긋난 아침 " + wrongMove + ", 어긋난 순간 " + wrongSize + ")");

        // ---- (3) the list has no names ----
        int[] held = {10, 7, 12, 9, 10, 8, 10, 4};
        g = game(5, -1, Game.NORMAL);
        to(g, VillageThief.P_VOTE);
        if (g.pact.ui == Pact.U_IN) press(g, '#');
        int who = g.thief == 0 ? 1 : g.thief;
        lay(g, who, held);
        g.publish();
        press(g, '#');
        String listed = row(g.list), screen = painted(g);
        boolean up = g.listUp;
        int[] dealt = (int[]) held.clone(); // the same numbers in other hands: every seat but mine holds what the next one held, and the thief is another seat
        for (int s = 1; s < P; s++) dealt[s] = held[s % (P - 1) + 1];
        lay(g, who % (P - 1) + 1, dealt);
        g.publish();
        ok(listed.equals("12 10 10 10 9 8 7 4") && up && row(g.list).equals(listed) && painted(g).equals(screen) && !row(dealt).equals(row(held)) && golds == 0,
            "(3) 금 목록에 이름이 없다: 금 " + row(held) + " 의 목록은 큰 순으로 " + listed + " 이고, 남의 금을 서로 바꿔(" + row(dealt) + ") 다시 내도 목록과 # 화면이 글자와 칠까지 같다. 봇 30판 내내 자리 띠에 금 수가 실린 순간 " + golds);

        // ---- (4) when the thief is first ----
        g = game(7, Game.EASY, Game.EASY);
        lay(g, 5, new int[] {10, 8, 9, 9, 7, 11, 10, 6});
        String rich = places(g);
        boolean first = g.thiefFirst();
        g.gold[5] = 10;
        String level = places(g);
        boolean notFirst = !g.thiefFirst();
        lay(g, 0, new int[] {3, 8, 9, 9, 7, 10, 10, 6});
        String bigLost = places(g);
        ok(rich.equals("14225167") && first && level.equals("14225767") && notFirst && bigLost.equals("76447113"),
            "(4) 도둑이 이기는 조건: 도둑(작은 마을, 금 11개)이 누구보다 금이 많으면 이긴 마을 1등과 함께 1등이다: " + rich + ". 가장 많은 금과 같기만 하면(10개) 진 마을 맨 아래와 같은 꼴찌다: " + level
                + ". 이긴 마을이 금 많은 순으로 앞이고 진 마을이 그 뒤다(도둑이 큰 마을에서 끝난 판: " + bigLost + ")");

        // ---- (5) level votes ----
        g = game(9, Game.EASY, Game.EASY);
        lay(g, 2, tens(2));
        int[] votes = {2, 2, 1, 0, 0, 1, 1, 1};
        System.arraycopy(votes, 0, g.got, 0, P);
        String tied = "" + g.sentOut(BIG, 0) + g.sentOut(BIG, 1) + g.sentOut(BIG, 2) + g.sentOut(BIG, 3), three = "" + g.sentOut(SMALL, 0) + g.sentOut(SMALL, 1) + g.sentOut(SMALL, 2) + g.sentOut(SMALL, 3);
        g.got[0] = 3;
        g.got[1] = 1;
        String clear = "" + g.sentOut(BIG, 0) + g.sentOut(BIG, 1) + g.sentOut(BIG, 2);
        ok(tied.equals("0101") && three.equals("5675") && clear.equals("000"), "(5) 표가 같을 때: 가장 많이 받은 자리가 둘이면 시드에서 뽑은 수로 그 둘 가운데 하나가 나가고(뽑은 수 0 1 2 3 → 자리 " + tied + "), 셋이면 셋 가운데 하나다(" + three
            + "). 혼자 가장 많으면 뽑은 수와 무관하게 그 자리다(" + clear + ")");
        ok(whole && wrongOut == 0 && draws > 0 && drawnHigh > 0 && drawnHigh < draws, "(5) 판에서: 봇 30판의 낮 300번에 마을마다 나간 자리는 그 마을에서 표를 가장 많이 받은 자리이고 표는 모두 제 마을의 남에게 갔다 (어긋난 곳 " + wrongOut + "). 표가 같아 뽑은 " + draws
            + "번 가운데 번호가 가장 낮은 자리가 아닌 쪽이 나간 것 " + drawnHigh + "번");

        // ---- information: who the thief is, is in no other seat's reckoning and on no screen until the end ----
        int swapped = 0, compared = 0, ballots = 0, informed = 0, leaks = 0, went = 0, endsApart = 0, shots = 0, paintLeaks = 0;
        int[] others = {Game.EASY, Game.NORMAL, Game.EASY, Game.HARD};
        String where = "";
        for (int seed = 1; seed <= 16; seed++) for (int x = 0; x < P; x++) {
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i == x ? ((seed + x) % 2 == 0 ? Game.HARD : Game.NORMAL) : others[seed % 4];
            boolean person = x == 0 && seed % 2 == 0;
            if (person) b[0] = -1;
            VillageThief a = game(seed, b, true), z = game(seed, b, true);
            int y = -1; // z's thief, behind every seat's back: another seat of the same village, and not x. The gold stays where it is
            for (int s = 0; s < P && y < 0; s++) if (s != x && s != a.thief && a.vil[s] == a.vil[a.thief]) y = s;
            if (x == a.thief || y < 0) continue;
            z.thief = y;
            swapped++;
            Random ka = new Random(seed * 31 + x), kz = new Random(seed * 31 + x);
            for (int n = 0; n < CAP && !a.over; n++) {
                int ph = a.phase;
                step(a, ka);
                step(z, kz);
                if (!judge(a, x).equals(judge(z, x))) { // made on what x had gone through a turn ago, which was the same
                    if (leaks++ == 0) where = "시드 " + seed + " 자리 " + x + " " + n + "째 바퀴";
                    break;
                }
                if (!seen(a, x, false).equals(seen(z, x, false))) { // x has now gone through the difference: its own gold, or what the others did in the open
                    went++;
                    break;
                }
                compared++;
                if (ph != VillageThief.P_OPEN && a.phase == VillageThief.P_OPEN) {
                    ballots++;
                    boolean knows = false;
                    for (int o = 0; o < P; o++) knows |= a.sus[x][o] != 0 || a.clear[x][o];
                    if (knows) informed++;
                }
                if (!person || !seen(a, x, true).equals(seen(z, x, true))) continue; // the list is on the person's screen: from the first list that differs the screens may
                shots++;
                if (!painted(a).equals(painted(z))) paintLeaks++;
            }
            finish(a);
            finish(z);
            if (!places(a).equals(places(z))) endsApart++;
        }
        ok(leaks == 0 && swapped > 80 && ballots > 200 && informed > 60 && went > 0 && endsApart > swapped / 2,
            "정보 구조: 봇의 판단 입력에 남의 숨은 역할이 없다 — 한 자리만 빼고 «도둑인 자리»를 같은 마을의 다른 자리로 몰래 옮긴 " + swapped + "판(금은 그대로)에서, 그 자리가 차이를 겪기 전까지(제 금이 준 밤과 공개된 표, 마을이 같은 동안) 의심 점수, 지운 자리, 내보내고 싶은 정도, 표가 같다: 견준 판단 "
                + compared + "번, 그 가운데 표 " + ballots + "번(밤을 겪고 난 뒤의 표 " + informed + "번). 차이를 겪어 갈라진 판 " + went + ", 끝의 등수가 달라진 판 " + endsApart + (leaks == 0 ? "" : " — 달라진 곳: " + where));
        ok(paintLeaks == 0 && shots > 300, "정보 구조: 그 가운데 사람이 앉은 판에서 도둑을 옮겨도 내가 차이를 겪기 전까지(금 목록이 달라지기 전까지) 내 화면이 글자와 칠까지 같다 (화면 " + shots + "장, 달라진 화면 " + paintLeaks + ")");

        int frames = 0, moved = 0, differ = 0, lists = 0, shown = 0, mine = 0;
        for (int seed = 1; seed <= 8; seed++) {
            g = game(seed, -1, seed % 3);
            Random keys = new Random(seed * 17);
            for (int n = 0; n < CAP && g.phase < VillageThief.P_REVEAL; n++) {
                step(g, keys);
                if (g.phase >= VillageThief.P_REVEAL) break;
                frames++;
                if (g.listUp || g.phase == VillageThief.P_LIST) lists++;
                String before = painted(g);
                if (shuffled(g)) moved++;
                if (!before.equals(painted(g))) differ++;
                restore(g);
            }
            if (g.thief == 0) mine++;
            for (int n = 0; n < VillageThief.GOLD_T + 2; n++) PlayCheck.turn(g);
            String before = painted(g);
            shuffled(g);
            if (g.phase == VillageThief.P_REVEAL && !before.equals(painted(g))) shown++;
            restore(g);
        }
        ok(differ == 0 && moved > 5000 && lists > 300 && shown == 8, "정보 구조: 그리기 상태에 숨은 값이 없다 — 사람이 앉은 여덟 판(내가 도둑인 판 " + mine + ")에서 화면마다 남의 금을 옆 자리로 돌리고 도둑을 옮겨 다시 그려도 밝히기 전 " + frames + "장(금 목록이 뜬 화면 " + lists
            + "장)이 글자와 칠까지 같고(실제로 바뀐 것 " + moved + "번, 달라진 화면 " + differ + "), 밝히는 화면에서는 여덟 판 모두 달라진다 (" + shown + "/8)");

        // a bot's dealings read nothing of another seat either: what it reckons of an offer and what it tells
        int reckoned = 0, reckonedApart = 0, reckonedMoved = 0;
        for (int seed = 1; seed <= 6; seed++) {
            VillageThief a = game(seed, Game.HARD, Game.HARD);
            for (int n = 0; n < 3; n++) { // three nights in, and the fourth day's votes fixed
                to(a, VillageThief.P_NIGHT);
                to(a, VillageThief.P_MORN);
            }
            to(a, VillageThief.P_OPEN);
            int thief = a.thief;
            int[] gold = (int[]) a.gold.clone();
            for (int x = 0; x < P; x++) {
                if (x == thief) continue;
                String as = "", zs = "";
                for (int pass = 0; pass < 2; pass++) {
                    if (pass == 1) { // behind x's back: another thief, and everyone else's gold handed one seat on
                        for (int s = 0; s < P; s++) a.gold[s] = s == x ? gold[x] : gold[(s + 1) % P == x ? (s + 2) % P : (s + 1) % P];
                        a.thief = (thief + 1) % P == x ? (thief + 2) % P : (thief + 1) % P;
                        if (!row(a.gold).equals(row(gold))) reckonedMoved++;
                    }
                    StringBuffer s = new StringBuffer();
                    for (int o = 0; o < P; o++) {
                        if (o == x) continue;
                        for (int t = 0; t < P; t++) {
                            int vote = Pact.offer(Pact.VOTE, t, 0), tell = Pact.offer(Pact.TELL, o, 0);
                            s.append(a.gain(x, o, true, vote, true)).append(a.gain(x, o, false, vote, true)).append(a.gain(x, o, false, vote, false)).append(a.gain(x, o, false, tell, true)).append(a.gain(x, o, false, tell, false));
                        }
                        s.append(a.tell(x, Pact.offer(Pact.TELL, o, 0), true, 7)).append(a.tell(x, Pact.offer(Pact.TELL, o, 0), false, 7)).append(' ');
                    }
                    for (int r = 0; r < 1000; r += 111) s.append(a.pick(x, r, -1)).append(a.decide(x, r));
                    if (pass == 0) as = s.toString();
                    else zs = s.toString();
                    reckoned += pass == 0 ? 7 * 8 * 5 + 7 * 2 + 20 : 0;
                }
                System.arraycopy(gold, 0, a.gold, 0, P);
                a.thief = thief;
                if (!as.equals(zs)) reckonedApart++;
            }
        }
        ok(reckonedApart == 0 && reckonedMoved > 30, "정보 구조: 약속의 셈도 같다 — 며칠 밤이 지난 여섯 판에서 한 자리만 빼고 도둑을 옮기고 남의 금을 돌려도 그 자리가 보는 약속의 이득, 묻는 말에 하는 답, 표가 같다 (견준 값 " + reckoned + "개, 금이 실제로 바뀐 것 " + reckonedMoved + "번, 달라진 자리 " + reckonedApart + ")");

        // ---- promises ----
        voteWords(true, "약속의 뜻: 「같이 누구에게 표 줘요」를 지키는 자리(의리형)는 시드가 무엇을 뽑든 약속한 자리에 표를 주고, 표가 열리면 약속은 지킨 것으로 남고 상대의 믿음이 +1 이다");
        voteWords(false, "약속의 뜻: 깨기로 한 자리(변덕형, 깨는 수)는 약속과 반대로 간다 — 시드가 무엇을 뽑든 약속한 자리가 아닌 제 마을의 다른 자리에 표를 주고, 약속은 깨진 것으로 남고 믿음이 -2, 배신당한 의리형 자리에 앙금이 남는다");

        int told = 0, toldReds = 0;
        String toldWrong = "";
        for (int seed = 1; seed <= 16; seed++) {
            g = game(seed, -1, Game.NORMAL);
            if (!to(g, VillageThief.P_VOTE) || g.thief == 0) continue;
            hush(g);
            int t = g.thief, f = t == 1 ? 2 : 1, v = t == 3 ? 4 : 3;
            Pact p = g.pact;
            String w = "";
            int q = asks(g, f, v), honest = q < 0 ? -1 : p.told[q];
            int fickle = g.tell(v, Pact.offer(Pact.TELL, f, 0), false, 7);
            int q2 = asks(g, f, t), cover = q2 < 0 ? -1 : p.told[q2];
            if (honest != g.gold[v] || fickle != g.gold[v] || cover == g.gold[t] || cover < 9) w = "주민의 답 " + honest + ", 깨려는 주민의 답 " + fickle + " (금 " + g.gold[v] + "), 도둑의 말 " + cover + " (금 " + g.gold[t] + ")";
            if (w.length() == 0) { // the thief's number is held against the list: nine fits no number on it, ten is every villager's
                p.told[q2] = 9;
                int doubt = g.sus[f][t];
                g.publish();
                if (p.state[q2] != Pact.BROKEN || p.trust[f][t] != -2 || g.sus[f][t] != doubt + VillageThief.LIED || p.state[q] != Pact.KEPT || p.trust[f][v] != 1)
                    w = "목록 뒤: 도둑의 9개 약속 " + p.state[q2] + " 믿음 " + p.trust[f][t] + " 의심 " + (g.sus[f][t] - doubt) + ", 주민의 참말 약속 " + p.state[q] + " 믿음 " + p.trust[f][v];
            }
            if (w.length() == 0) {
                int q3 = asks(g, f, t);
                if (q3 < 0) w = "두 번째로 묻지 못했다";
                else {
                    p.told[q3] = 10;
                    g.publish();
                    if (p.state[q3] != Pact.KEPT || p.trust[f][t] != 1) w = "목록 뒤: 도둑의 10개 약속 " + p.state[q3] + " 믿음 " + p.trust[f][t];
                }
            }
            told++;
            if (w.length() > 0 && toldReds++ == 0) toldWrong = "시드 " + seed + ": " + w;
        }
        ok(told >= 10 && toldReds == 0, "약속의 뜻: 「금이 몇 개예요」 — 주민은 약속을 깨려는 성향이어도 제 금 그대로 답한다(숨길 것이 없다). 도둑은 의리형이어도 제 금(0개)을 대지 않고 9개나 10개라고 한다. 다음 금 목록에 맞는 수가 없는 9개는 들켜서 깨진 약속, 믿음 -2, 의심 +" + VillageThief.LIED
            + " 이고, 주민들의 10개와 같은 수는 들키지 않는다(믿음 +1). 참말은 지킨 약속이다 (" + told + "판" + (toldReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + toldReds + ", 첫 판 " + toldWrong) + ")");

        int caught = 0, caughtReds = 0;
        String caughtWrong = "";
        for (int seed = 1; seed <= 16; seed++) {
            String w = "";
            int[] states = new int[2], said = new int[2], trust = new int[2];
            int low = -1, lowTrust = 0;
            String lowSaid = "";
            boolean skip = false;
            for (int how = 0; how < 2 && !skip; how++) { // 0 the thief has not kept count of the asker's nights (the asker lost two beside it), 1 it has
                g = game(seed, -1, Game.HARD);
                if (!to(g, VillageThief.P_VOTE) || g.thief == 0) {
                    skip = true;
                    break;
                }
                int t = g.thief, f = t == 1 ? 2 : 1;
                g.round = 2; // the third day: two nights have been
                g.met[f][t] = 2;
                if (how == 1) g.met[t][f] = 2;
                int q = asks(g, f, t);
                states[how] = q < 0 ? -1 : g.pact.state[q];
                said[how] = q < 0 ? -1 : g.pact.told[q];
                trust[how] = g.pact.trust[f][t];
                if (how == 0) continue;
                g.pact.temper[f] = Pact.LOYAL; // and my own number, lower than two nights can leave a villager
                g.pact.trust[f][0] = 0;
                int five = Pact.offer(VillageThief.CLAIM, 5, 1);
                if (g.pact.ask(0, f, five) != Pact.YES) continue;
                low = g.pact.state[g.pact.last];
                lowTrust = g.pact.trust[f][0];
                lowSaid = g.say(five, g.pact.told[g.pact.last]);
            }
            if (skip) continue;
            caught++;
            if (!(said[0] == 10 && states[0] == Pact.BROKEN && trust[0] == -2 && said[1] == 8 && states[1] == Pact.LIVE && trust[1] == 0 && low == Pact.BROKEN && lowTrust == -2 && lowSaid.equals("그럴 리가 없어요")))
                w = "밤을 안 센 도둑의 말 " + said[0] + " (약속 " + states[0] + ", 믿음 " + trust[0] + "), 센 도둑의 말 " + said[1] + " (약속 " + states[1] + ", 믿음 " + trust[1] + "), 내 5개 (약속 " + low + ", 믿음 " + lowTrust + ", 답 " + lowSaid + ")";
            if (w.length() > 0 && caughtReds++ == 0) caughtWrong = "시드 " + seed + ": " + w;
        }
        ok(caught >= 10 && caughtReds == 0, "약속의 뜻: 어려움 자리는 있을 수 없는 수를 그 자리에서 거짓으로 안다 — 두 밤을 같이 잃은 자리에게 10개라고 하면 바로 깨진 약속에 믿음 -2 이고, 어려움 도둑은 그 자리와 보낸 밤을 세어 8개라고 해서 걸리지 않는다. 두 밤 뒤에 내가 5개라고 하면(주민은 8개 아래일 수 없다) 「그럴 리가 없어요」와 믿음 -2 다 ("
            + caught + "판" + (caughtReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + caughtReds + ", 첫 판 " + caughtWrong) + ")");

        // the person's own number, true and false, and what the next list makes of it
        g = null;
        for (int seed = 4; g == null || g.thief == 0; seed++) g = game(seed, -1, Game.NORMAL); // a round in which I am not the thief
        to(g, VillageThief.P_VOTE);
        if (g.pact.ui == Pact.U_IN) press(g, '#');
        hush(g);
        int[] lines = new int[Pact.LINES];
        int far = -1, near = -1;
        for (int s = 1; s < P; s++) {
            if (g.vil[s] != g.vil[0]) far = s;
            else if (s != g.cv) near = s;
        }
        int nFar = g.offers(0, far, lines), nNear = g.offers(0, near, lines);
        String menu = "";
        for (int i = 0; i < nNear; i++) menu += (i == 0 ? "" : " / ") + g.say(lines[i], -1);
        g.pact.temper[far] = Pact.LOYAL;
        g.pact.trust[far][0] = 0;
        int a1 = g.pact.ask(0, far, Pact.offer(VillageThief.CLAIM, 10, 0)), p1 = g.pact.last;
        g.pact.temper[near] = Pact.LOYAL;
        g.pact.trust[near][0] = 0;
        int a2 = g.pact.ask(0, near, Pact.offer(VillageThief.CLAIM, 9, 1)), p2 = g.pact.last;
        g.publish();
        ok(nFar == 3 && nNear == 4 && menu.equals("같이 " + g.seat(g.cv) + "에게 표 줘요 / 금이 몇 개예요 / 내 금은 10개예요 (참) / 내 금은 9개예요 (거짓)") && a1 == Pact.YES && a2 == Pact.YES && g.pact.state[p1] == Pact.KEPT && g.pact.trust[far][0] == 1
            && g.pact.state[p2] == Pact.BROKEN && g.pact.trust[near][0] == -2, "약속의 뜻: 내가 걸 수 있는 말은 같은 마을 자리에게 넷(" + menu + "), 다른 마을 자리에게는 표 약속을 뺀 셋이다. 참으로 말한 내 금은 다음 목록 뒤 믿음 +1, 거짓으로 말한 9개는 목록에 8개도 9개도 없어 들켜서 믿음 -2 다");

        int same = 0, made = 0, talked = 0;
        for (int seed = 1; seed <= 6; seed++) {
            VillageThief a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            boolean eq = true;
            for (int n = 0; n < CAP && !a.over; n++) {
                if (n % 40 == 5 && !a.busy) { // 말 걸기: the first seat that can be spoken to, its line by the turn
                    char[] talk = {'*', '5', n % 80 == 5 ? '5' : '8', '5'};
                    for (int k = 0; k < talk.length; k++) {
                        press(a, talk[k]);
                        press(b, talk[k]);
                    }
                }
                step(a, ka);
                step(b, kb);
                if (n % 50 == 0) eq &= state(a).equals(state(b)) && painted(a).equals(painted(b));
            }
            eq &= a.over && b.over && state(a).equals(state(b)) && a.pact.np == b.pact.np;
            for (int p = 0; p < a.pact.np; p++) if (a.pact.from[p] == 0) talked++;
            if (eq) same++;
            made += a.pact.np;
        }
        ok(same == 6 && talked > 10, "같은 시드 같은 키면 약속의 결과가 같다: 여섯 판을 같은 키로 두 번 돌리면 약속 " + made + "건(내가 건 것 " + talked + "건)의 상대, 종류, 뽑힌 수, 들은 수, 지킴과 깨짐, 믿음, 그리고 표와 금과 화면이 끝까지 같다 (" + same + "/6)");

        // ---- clocks: a round nobody touches ends ----
        int longest = 0, idle = 0;
        for (int seed = 1; seed <= 10; seed++) {
            g = game(seed, -1, seed % 3);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (g.over) idle++;
            longest = Math.max(longest, ticks);
        }
        ok(idle == 10 && longest <= 3600, "시간 초과: 아무 키도 누르지 않아도 표는 12초 뒤 커서가 있던 자리(가장 의심하던 자리)로 가서 열 판 모두 끝난다 (가장 긴 판 " + longest + "틱 = " + longest / 600 + "분 " + longest % 600 / 10 + "초, 상한 3600틱)");

        String list = keyList();
        int runs = 0, ended = 0, twice = 0, lates = 0, slowest = 0, fastest = CAP, length = 0, last5 = 0;
        for (int seed = 1; list != null && seed <= 20; seed++) {
            int[] v = played(list, seed);
            runs++;
            if (v[0] >= 0) ended++;
            if (v[2] >= 2) twice++;
            lates += v[4];
            slowest = Math.max(slowest, v[0]);
            fastest = Math.min(fastest, v[0]);
            length = v[1];
            last5 = v[3];
        }
        ok(list != null && ended == 20 && twice == 20 && lates == 0 && last5 < 1000 && length <= 4000, list == null ? "키 목록 keys/g68-village-thief.keys 를 찾지 못했다" : "키 목록: keys/g68-village-thief.keys 를 틱으로 옮겨 스무 판에 넣으면 예외 없이 모두 끝나고(가장 이른 판 " + fastest + "틱, 가장 늦은 판 " + slowest
            + "틱, 목록 길이 " + length + "틱 = 벽시계 " + length / 600 + "분 " + length % 600 / 10 + "초) 도둑을 밝히는 동안 시작된 걸음이 판마다 둘 이상이다 (" + twice + "/20). 마지막 5 는 " + last5 + "틱째로 봇끼리 두는 판의 길이(1030틱)보다 앞이고, 판이 끝난 뒤의 5 는 " + lates + "개다");

        // ---- the bots ----
        String[] lines100 = new String[PINNED.length];
        int[][] tables = {{Game.HARD, Game.NORMAL}, {Game.NORMAL, Game.NORMAL}, {Game.EASY, Game.EASY}, {Game.HARD, Game.HARD}, {Game.NORMAL, Game.HARD}};
        for (int i = 0; i < tables.length; i++) lines100[i] = series(tables[i][0], tables[i][1]);
        ok(lines100[0].equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < tables.length; i++) ok(lines100[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + lines100[i]);
        int[] hard = run(Game.HARD, Game.NORMAL, false), normal = run(Game.NORMAL, Game.NORMAL, false), mute = run(Game.HARD, Game.NORMAL, true);
        String better = "어려움 대 보통 (보통 일곱 사이의 0번 자리, 같은 시드 100판): " + side("어려움", hard) + " / " + side("보통", normal);
        ok(better.equals(PINNED_LEVELS) && hard[7] < normal[7], "    " + better + " → 주민일 때 어려움이 앞선다");
        String pacts = "약속 있음 대 없음 (어려움 하나와 보통 일곱, 같은 시드 100판): " + side("약속을 쓰는 자리", hard) + " / " + side("말을 걸지도 받지도 않는 자리", mute);
        ok(pacts.equals(PINNED_PACTS), "    " + pacts);
        if (bad > 0) System.exit(1);
    }

    static final String[] PINNED = {
        "어려움 하나와 보통 일곱 100판: 도둑이 1등 32번, 도둑 금 평균 8.96개, 도둑이 밖에서 잔 밤 평균 6.12/10, 큰 마을이 이긴 판 45, 0번 자리 평균 3.07등 (주민인 76판 평균 2.89등, 금 9.21개, 이긴 마을에 있던 판 45 / 도둑인 24판 가운데 1등 12), 판 길이 평균 1030틱, 약속 2301건 가운데 지킨 것 2078 깨진 것 84",
        "보통 하나와 보통 일곱 100판: 도둑이 1등 45번, 도둑 금 평균 9.76개, 도둑이 밖에서 잔 밤 평균 5.82/10, 큰 마을이 이긴 판 49, 0번 자리 평균 3.82등 (주민인 76판 평균 3.47등, 금 8.82개, 이긴 마을에 있던 판 38 / 도둑인 24판 가운데 1등 5), 판 길이 평균 1030틱, 약속 2647건 가운데 지킨 것 2398 깨진 것 104",
        "쉬움 하나와 쉬움 일곱 100판: 도둑이 1등 86번, 도둑 금 평균 17.23개, 도둑이 밖에서 잔 밤 평균 2.29/10, 큰 마을이 이긴 판 44, 0번 자리 평균 3.31등 (주민인 76판 평균 3.72등, 금 7.51개, 이긴 마을에 있던 판 41 / 도둑인 24판 가운데 1등 20), 판 길이 평균 1030틱, 약속 0건 가운데 지킨 것 0 깨진 것 0",
        "어려움 하나와 어려움 일곱 100판: 도둑이 1등 19번, 도둑 금 평균 5.03개, 도둑이 밖에서 잔 밤 평균 8.01/10, 큰 마을이 이긴 판 42, 0번 자리 평균 3.65등 (주민인 76판 평균 3.30등, 금 9.25개, 이긴 마을에 있던 판 40 / 도둑인 24판 가운데 1등 3), 판 길이 평균 1030틱, 약속 2304건 가운데 지킨 것 2111 깨진 것 45",
        "보통 하나와 어려움 일곱 100판: 도둑이 1등 16번, 도둑 금 평균 5.04개, 도둑이 밖에서 잔 밤 평균 7.90/10, 큰 마을이 이긴 판 51, 0번 자리 평균 4.04등 (주민인 76판 평균 3.58등, 금 9.05개, 이긴 마을에 있던 판 38 / 도둑인 24판 가운데 1등 0), 판 길이 평균 1030틱, 약속 2305건 가운데 지킨 것 2099 깨진 것 62",
    };
    static final String PINNED_LEVELS = "어려움 대 보통 (보통 일곱 사이의 0번 자리, 같은 시드 100판): 어려움: 평균 3.07등, 주민일 때 2.89등에 금 9.21개, 이긴 마을에 있던 판 45/76, 도둑일 때 1등 12/24 / 보통: 평균 3.82등, 주민일 때 3.47등에 금 8.82개, 이긴 마을에 있던 판 38/76, 도둑일 때 1등 5/24";
    static final String PINNED_PACTS = "약속 있음 대 없음 (어려움 하나와 보통 일곱, 같은 시드 100판): 약속을 쓰는 자리: 평균 3.07등, 주민일 때 2.89등에 금 9.21개, 이긴 마을에 있던 판 45/76, 도둑일 때 1등 12/24 / 말을 걸지도 받지도 않는 자리: 평균 3.30등, 주민일 때 3.00등에 금 9.16개, 이긴 마을에 있던 판 43/76, 도둑일 때 1등 10/24";
}
