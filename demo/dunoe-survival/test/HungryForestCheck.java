/*
 * 먹고 먹히는 숲 (G72): the rules the plan lists, checked on the game itself, what a seat can and cannot know, what
 * a promise does, the ten-seat numbers against the plan's, and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class HungryForestCheck {
    static int bad;
    static final int P = HungryForest.P, K = HungryForest.KINDS, N = HungryForest.ROUNDS, CAP = 100000;
    static final int APEX = HungryForest.APEX, SECOND = HungryForest.SECOND, FLYER = HungryForest.FLYER, SCAVENGER = HungryForest.SCAVENGER, POISON = HungryForest.POISON;
    static final int MIMIC = HungryForest.MIMIC, HANGER = HungryForest.HANGER, SEER = HungryForest.SEER, FLOCK = HungryForest.FLOCK, FLOCK2 = HungryForest.FLOCK2;
    static final int PINE = HungryForest.PINE, MEADOW = HungryForest.MEADOW, MARSH = HungryForest.MARSH, SKY = HungryForest.SKY;
    static final int MISS = HungryForest.R_MISS, KILL = HungryForest.R_KILL, BACK = HungryForest.R_BACK;
    static final int TELL = Pact.offer(Pact.TELL, 0, 0);
    /**
     * keys/g72-hungry-forest.keys after the key that starts the round (the last of its first line, which then waits
     * 2 s), line for line: the peek, the first night by hand, then twelve lines of keys the result card does not hear.
     */
    static final String LEAD = "WAIT:2";
    static final String PEEK = "WAIT:1 NUM6:0.8 NUM6:0.8 NUM5:1 WAIT:3";
    static final String FIRST = "STAR:1 NUM5:1 NUM5:2.5 NUM9:1.5 NUM9:1 NUM0:1.5 NUM0:1 NUM6:1 NUM5:1 WAIT:2 NUM8:1 NUM5:1 WAIT:3";
    static final String REST = "NUM6:3 WAIT:3 NUM8:3 WAIT:3";
    static final int REST_LINES = 12;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static HungryForest game(long seed, int me, int others) {
        HungryForest g = new HungryForest();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /**
     * A round of bots with the roles laid by seat: seat k is role k (범 삵 매 담비 지네 나방 까치 거북 참새 참새),
     * everyone in 풀밭 on the first night, nobody about to strike, and 거북 has named seat {@code named}.
     */
    static HungryForest laid(int named) {
        HungryForest g = game(1, Game.NORMAL, Game.NORMAL);
        for (int s = 0; s < P; s++) g.role[s] = s;
        for (int s = 0; s < P; s++) g.saw[s] = g.shown(g.peek[s]);
        g.named = named;
        night(g, 0);
        return g;
    }

    /** Night r by hand: everyone alive in 풀밭, nobody about to strike. */
    static void night(HungryForest g, int r) {
        g.round = r;
        for (int s = 0; s < P; s++) {
            g.at[r][s] = g.dead[s] ? -1 : MEADOW;
            g.aim[s] = -1;
        }
    }

    static String flags(boolean[] b) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < b.length; i++) s.append(b[i] ? '1' : '0');
        return s.toString();
    }

    static String digits(int[] v) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < v.length; i++) s.append(v[i] < 0 ? "-" : "" + v[i]);
        return s.toString();
    }

    static boolean finish(HungryForest g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** On to {@code phase} with no bot job open. False if the round ended first. */
    static boolean to(HungryForest g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == phase) return true;
            if (!g.busy && (g.phase == HungryForest.P_PEEK || g.phase == HungryForest.P_SEER)) press(g, '5');
            PlayCheck.turn(g);
        }
        return false;
    }

    static void press(HungryForest g, char c) {
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(HungryForest g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** Everything a round came to, as text: the roles, the places, who died when and who won, and every promise. */
    static String state(HungryForest g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.round).append(' ').append(digits(g.role)).append(' ');
        for (int r = 0; r < N; r++) s.append(digits(g.at[r])).append(' ');
        s.append(digits(g.diedAt)).append(' ').append(digits(g.hungry)).append(' ').append(flags(g.won)).append(' ').append(g.named).append(' ');
        Pact p = g.pact;
        for (int i = 0; i < p.np; i++) s.append(p.from[i]).append('>').append(p.to[i]).append(':').append(p.offer[i]).append('=').append(p.state[i]).append('/').append(p.told[i]).append('/').append(p.roll[i]).append(' ');
        for (int a = 0; a < P; a++) for (int b = 0; b < P; b++) s.append(p.trust[a][b] + 3);
        return s.toString();
    }

    /** The roles of every seat but {@code x} and {@code y} handed round one seat: each of those seats now has another's. Returns how many. */
    static int rotate(HungryForest g, int x, int y) {
        int[] seats = new int[P];
        int n = 0;
        for (int s = 0; s < P; s++) if (s != x && s != y) seats[n++] = s;
        int first = g.role[seats[0]];
        for (int i = 0; i + 1 < n; i++) g.role[seats[i]] = g.role[seats[i + 1]];
        g.role[seats[n - 1]] = first;
        return n;
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '*', '0', '9', '5', '6'};

    /** One loop turn with, one time in three, a key from {@code keys}. */
    static void step(HungryForest g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.busy && !g.over) press(g, c);
        if (!g.over) PlayCheck.turn(g);
    }

    /** A line of a key list put in as the hub would: the key, then ten loop turns a second. Returns false if a 5 fell after the round was over. */
    static boolean typed(HungryForest g, String line) {
        boolean safe = true;
        String[] steps = line.split(" ");
        for (int i = 0; i < steps.length; i++) {
            String[] kv = steps[i].split(":");
            char c = kv[0].equals("STAR") ? '*' : kv[0].equals("HASH") ? '#' : kv[0].startsWith("NUM") ? kv[0].charAt(3) : 0;
            if (g.busy) PlayCheck.turn(g); // keys wait for a bot job
            if (c == '5' && g.over) safe = false;
            if (c != 0 && !g.over) press(g, c);
            for (int n = Math.round(Float.parseFloat(kv[1]) * 10); n > 0; n--) {
                if (g.busy) PlayCheck.turn(g);
                if (!g.over) PlayCheck.turn(g);
            }
        }
        return safe;
    }

    // ---- 100 rounds ----
    static final int WIN0 = 0, PLACE0 = 1, DEATHS = 2, TICKS = 3, EARLY = 4, PACTS = 5, BROKEN = 6, UNENDED = 7, OVER7 = 8, OVER6 = 9, TOLD = 10, LIES = 11, WINS = 12, ALIVE = WINS + K;

    static int[] run(int me, int others, boolean muted) {
        return run(me, others, muted, HungryForest.MANY);
    }

    /** {@code many}: 지네 is counted as winning with more than that many dead (and 거북 with it, when it named 지네): the game's own number, or the plan's seven. */
    static int[] run(int me, int others, boolean muted, int many) {
        int[] v = new int[ALIVE + K];
        for (int seed = 1; seed <= 100; seed++) {
            HungryForest g = new HungryForest();
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
            g.mute[0] = muted;
            g.start(seed, b);
            for (int n = 0; n < CAP && !g.over; n++) {
                if (!g.busy) v[TICKS]++;
                PlayCheck.turn(g);
            }
            if (!g.over) v[UNENDED]++;
            if (g.won[0]) v[WIN0]++;
            v[PLACE0] += g.place(0);
            v[DEATHS] += g.deaths();
            if (g.round + 1 < N) v[EARLY]++;
            if (g.deaths() > 7) v[OVER7]++;
            if (g.deaths() > 6) v[OVER6]++;
            v[PACTS] += g.pact.np;
            for (int p = 0; p < g.pact.np; p++) {
                boolean tell = Pact.kind(g.pact.offer[p]) == Pact.TELL && g.pact.told[p] >= 0;
                if (tell) v[TOLD]++;
                if (g.pact.state[p] == Pact.BROKEN) v[tell ? LIES : BROKEN]++;
            }
            for (int s = 0; s < P; s++) {
                boolean won = g.role[s] == POISON || g.role[s] == SEER && g.role[g.named] == POISON ? g.deaths() > many : g.won[s];
                if (many == HungryForest.MANY && won != g.won[s]) v[UNENDED]++; // the game's own count is the game's
                if (won) v[WINS + g.role[s]]++;
                if (!g.dead[s]) v[ALIVE + g.role[s]]++;
            }
        }
        return v;
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static String roles(int[] v, int from) {
        StringBuffer s = new StringBuffer();
        for (int k = 0; k < K; k++) s.append(k == 0 ? "" : ", ").append(k == FLOCK ? "풀밭 " : k == FLOCK2 ? "하늘 " : "").append(HungryForest.NAME[k]).append(' ').append(v[from + k]);
        return s.toString();
    }

    static String who(int me, int others) {
        return me == others ? Hub.LEVELS[me] + " 열" : Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 아홉";
    }

    static String series(int me, int others) {
        int[] v = run(me, others, false);
        return who(me, others) + " 100판: 내 자리가 이긴 판 " + v[WIN0] + ", 평균 " + avg(v[PLACE0]) + "등, 역할별 이긴 판 (" + roles(v, WINS) + "), 한 판에 죽은 수 평균 " + avg(v[DEATHS]) + ", 네 밤 전에 끝난 판 " + v[EARLY]
            + ", 판 길이 평균 " + v[TICKS] / 100 + "틱, 약속 " + v[PACTS] + "건 가운데 깨진 것 " + v[BROKEN] + "건, 들은 역할 " + v[TOLD] + "마디 가운데 거짓으로 드러난 것 " + v[LIES] + (v[UNENDED] > 0 ? ", 안 끝난 판 " + v[UNENDED] : "");
    }

    static String numbers(int[] v) {
        return "역할별 이긴 판 (" + roles(v, WINS) + "), 끝까지 산 판 (" + roles(v, ALIVE) + "), 일곱 넘게 죽은 판 " + v[OVER7] + ", 여섯 넘게 죽은 판 " + v[OVER6];
    }

    // ---- promises ----
    /**
     * A night about to begin in which only bot x and seat y speak, x takes y for a 참새 and nothing forces x home, with
     * y's offer of {@code kind} at 풀밭 standing. {@code how}: 0 x keeps its word (의리형), 1 it does not (변덕형, its
     * number set to break), 2 x reckons (계산형). What is wrong, "" if nothing; in out[0] where x went, in out[1] where it meant to go.
     */
    static String word(long seed, int x, int kind, int how, int[] out) {
        HungryForest g = new HungryForest();
        int y = x % (P - 1) + 1;
        for (int s = 0; s < P; s++) g.mute[s] = s != x && s != y;
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = Game.NORMAL;
        g.start(seed, b);
        Pact p = g.pact;
        g.peek[x] = y; // x takes y for a 참새: nothing to fear, and a meal if x hunts
        g.saw[x] = FLOCK;
        p.temper[x] = p.temper[y] = Pact.LOYAL;
        if (p.ask(y, x, Pact.offer(kind, MEADOW, 0)) != Pact.YES) return "시드 " + seed + ": 의리형 자리가 제안을 받지 않았다";
        int q = p.last;
        if (how == 1) {
            p.temper[x] = Pact.FICKLE;
            p.roll[q] = 4;
        } else if (how == 2) {
            p.temper[x] = Pact.CALC;
        }
        out[1] = g.decide(x);
        if (!to(g, HungryForest.P_OPEN)) return "시드 " + seed + ": 밤이 열리지 않았다";
        out[0] = g.at[0][x];
        boolean there = out[0] == MEADOW, kept = kind == Pact.TOGETHER ? there : !there;
        if (p.state[q] != (kept ? Pact.KEPT : Pact.BROKEN) || p.trust[y][x] != (kept ? 1 : -2) || p.grudge[y][x] == kept)
            return "시드 " + seed + " 자리 " + x + ": 간 곳 " + out[0] + ", 약속 " + p.state[q] + ", 믿음 " + p.trust[y][x] + ", 앙금 " + p.grudge[y][x];
        return "";
    }

    public static void main(String[] args) {
        // ---- (1) rank against rank, and 지네 ----
        String grid = "";
        boolean poison = true;
        for (int a = APEX; a <= SCAVENGER; a++) {
            for (int t = 0; t < P; t++) {
                if (t == a) {
                    grid += "-";
                    continue;
                }
                HungryForest g = laid(0);
                g.at[0][FLOCK2] = SKY; // the two 참새 apart: neither is with its flock
                int res = g.strike(a, t);
                grid += res;
                boolean right = res == KILL ? g.dead[t] && !g.dead[a] && g.diedAt[t] == 1 : res == BACK ? g.dead[a] && !g.dead[t] : g.deaths() == 0;
                if (!right || g.deaths() != (res == MISS ? 0 : 1)) grid += "!";
                if (t == POISON) poison &= res == BACK && g.dead[a] && !g.dead[POISON];
            }
            grid += " ";
        }
        ok(grid.equals("-111211111 0-11211111 00-1211111 000-211111 ") && poison,
            "(1) 급 비교와 독: 범 삵 매 담비가 열 역할을 하나씩 친 결과(1 잡힘, 0 아무 일 없음, 2 친 쪽이 죽음) = " + grid + "— 저보다 급이 낮으면 잡히고 높으면 아무 일 없고, 지네를 치면 누구든 친 쪽이 죽고 지네는 산다");
        HungryForest g = laid(0);
        g.aim[APEX] = SECOND;
        g.aim[SECOND] = MIMIC;
        g.aim[FLYER] = HANGER;
        g.aim[SCAVENGER] = HANGER;
        g.resolve();
        ok(flags(g.dead).equals("0100001000") && g.hungry[APEX] == 0 && g.hungry[FLYER] == 0 && g.hungry[SCAVENGER] == 1 && g.nh == 3 && g.hitRes[2] == MISS
            && (g.know[SEER][APEX] & HungryForest.HUNTER) != 0 && (g.know[SEER][SECOND] & HungryForest.HUNTER) == 0,
            "(1) 치는 차례: 급이 높은 쪽부터 푼다. 범이 삵을 잡으면 삵이 나방을 치려던 것은 없던 일이고(나방은 산다), 매와 담비가 같은 까치를 치면 매가 먹고 담비는 굶은 밤이 하나 는다 (죽은 자리 " + flags(g.dead) + ", 굶은 밤 " + digits(g.hungry).substring(0, 4) + ")");

        // ---- (2) hunger ----
        int[] bears = HungryForest.STARVE;
        String limits = "";
        for (int k = APEX; k <= SCAVENGER; k++) for (int n = 0; n <= 4; n++) limits += HungryForest.starves(k, n) ? "x" : "o";
        g = laid(0);
        String fasting = "";
        for (int r = 0; r < N; r++) { // nobody strikes: every hunter goes hungry every night
            night(g, r);
            g.resolve();
            fasting += flags(g.dead).substring(0, 4) + " ";
        }
        HungryForest fed = laid(0);
        fed.aim[APEX] = MIMIC; // 범 eats on the first night only
        fed.resolve();
        String eaten = "" + fed.hungry[APEX];
        for (int r = 1; r < N; r++) {
            night(fed, r);
            fed.resolve();
            eaten += fed.dead[APEX] ? "x" : "" + fed.hungry[APEX];
        }
        ok(bears[APEX] == 1 && bears[SECOND] == 2 && bears[FLYER] == 2 && bears[SCAVENGER] == 3 && limits.equals("ooxxxoooxxoooxxoooox") && fasting.equals("0000 1000 1110 1111 ") && g.diedAt[APEX] == 2 && g.diedAt[SECOND] == 3
            && g.diedAt[SCAVENGER] == 4 && g.deaths() == 4 && eaten.equals("01xx"),
            "(2) 굶는 한도: 범은 한 번, 삵과 매는 두 번, 담비는 세 번까지 굶어도 되고 한 번 더 굶은 밤 끝에 죽는다 (굶은 밤 0 ~ 4 에 사는지 " + limits + "). 아무도 안 치면 밤마다 죽은 잡는 쪽 = " + fasting
                + "(범 2밤, 삵과 매 3밤, 담비 4밤). 첫 밤에만 먹은 범은 둘째 밤을 넘기고 셋째 밤에 죽는다 (" + eaten + ")");

        // ---- (3) home after a night away ----
        g = laid(0);
        g.at[0][APEX] = MEADOW; // 범 lives in 솔밭
        g.at[0][POISON] = PINE; // 지네 too, and stayed
        g.round = 1;
        String may = "";
        for (int L = 0; L < 4; L++) may += g.canGo(APEX, L) ? "o" : "x";
        may += " ";
        for (int L = 0; L < 4; L++) may += g.canGo(POISON, L) ? "o" : "x";
        boolean homing = g.mustHome(APEX) && !g.mustHome(POISON);
        for (int n = 0; n < 50; n++) homing &= g.decide(APEX) == PINE;
        int checked = 0, astray = 0, beyond = 0, returns = 0, unended = 0;
        for (int seed = 1; seed <= 100; seed++) {
            HungryForest b = game(seed, seed % 3, (seed + 1) % 3);
            if (!finish(b)) unended++;
            for (int s = 0; s < P; s++) for (int r = 0; r < N && b.at[r][s] >= 0; r++) {
                int home = HungryForest.HOME[b.role[s]];
                checked++;
                if ((HungryForest.REACH[b.role[s]] >> b.at[r][s] & 1) == 0) beyond++;
                if (r == 0 || b.at[r - 1][s] == home) continue;
                returns++;
                if (b.at[r][s] != home) astray++;
            }
        }
        int byKey = 0, keyAstray = 0, moved = 0;
        for (int seed = 1; seed <= 30; seed++) {
            HungryForest h = game(seed, -1, Game.NORMAL);
            if (!to(h, HungryForest.P_GO)) continue;
            if (h.pact.ui == Pact.U_IN) press(h, '#');
            int home = HungryForest.HOME[h.role[0]];
            press(h, '6'); // away from home on the first night
            press(h, '5');
            if (h.at[0][0] == home || !to(h, HungryForest.P_GO) || h.dead[0]) continue;
            if (h.pact.ui == Pact.U_IN) press(h, '#');
            byKey++;
            for (int n = 0; n < 7; n++) {
                press(h, n % 3 == 0 ? '4' : '6');
                if (h.cv != home) moved++;
            }
            h.cv = h.at[0][0]; // even with the cursor forced back where it was
            press(h, '5');
            if (!h.mustHome(0) || h.at[1][0] != home) keyAstray++;
        }
        ok(may.equals("oxxx ooox") && homing && unended == 0 && astray == 0 && beyond == 0 && returns > 300 && byKey >= 10 && keyAstray == 0 && moved == 0,
            "(3) 집으로 돌아가기: 풀밭에서 밤을 보낸 범은 다음 밤 솔밭(집)만 갈 수 있고 집에 있던 지네는 솔밭 풀밭 늪을 다 갈 수 있다 (솔밭 풀밭 늪 하늘 = " + may + "). 봇 100판의 자리 " + checked + "번 가운데 제 역할이 못 가는 곳에 간 것 " + beyond
                + "번, 집 밖에서 보낸 다음 밤 " + returns + "번 가운데 집이 아닌 곳 " + astray + "번. 내가 집 밖에서 보낸 다음 밤 " + byKey + "번은 4 6 을 눌러도 커서가 집에 있고(벗어난 것 " + moved + "번) 집으로 간다 (어긋난 것 " + keyAstray + "번)");

        // ---- (4) the flock ----
        g = laid(0);
        boolean both = g.herded(FLOCK) && g.herded(FLOCK2) && !g.herded(MIMIC);
        int together = g.strike(APEX, FLOCK) * 10 + g.strike(SCAVENGER, FLOCK2);
        g.at[0][FLOCK2] = SKY;
        boolean apart = !g.herded(FLOCK) && !g.herded(FLOCK2);
        int split = g.strike(SCAVENGER, FLOCK);
        g.at[0][FLOCK2] = MEADOW; // the one that is left, where the flock was
        boolean alone = !g.herded(FLOCK2);
        int single = g.strike(APEX, FLOCK2);
        ok(both && together == 0 && apart && split == KILL && alone && single == KILL && HungryForest.FLOCK_MIN == 2 && g.dead[FLOCK] && g.dead[FLOCK2],
            "(4) 무리가 모이면 안 잡힘: 살아 있는 참새 둘이 한곳에 있으면 범이 쳐도 담비가 쳐도 아무 일 없다. 하나가 하늘로 가서 갈라지면 풀밭의 참새는 담비에게도 잡히고, 혼자 남은 참새는 무리가 아니라 잡힌다");

        // ---- (5) who wins ----
        g = laid(MIMIC);
        String none = "";
        for (int s = 0; s < P; s++) none += g.wins(s) ? "o" : "x";
        g.dead[APEX] = g.dead[SCAVENGER] = g.dead[MIMIC] = g.dead[FLOCK] = true;
        String four = "";
        for (int s = 0; s < P; s++) four += g.wins(s) ? "o" : "x";
        g.dead[SECOND] = g.dead[FLYER] = true;
        boolean six = !g.wins(POISON) && g.deaths() == HungryForest.MANY;
        g.dead[HANGER] = true;
        boolean seven = g.wins(POISON) && g.deaths() == HungryForest.MANY + 1;
        g.named = FLOCK2;
        boolean other = g.wins(SEER);
        g.named = SEER;
        other &= !g.wins(SEER);
        g.named = -1;
        other &= !g.wins(SEER);
        ok(none.equals("oooxxooooo") && four.equals("xoooxxxxxo") && six && seven && other,
            "(5) 역할별 이기는 조건: 아무도 안 죽으면 범 삵 매 나방 참새가 살아서 이기고 까치는 범이 살아서, 거북은 짚은 나방이 이겨서 이긴다 (" + none + "). 범 담비 나방 참새 하나가 죽으면 담비는 죽었어도 범이 죽어서 이기고 까치와 죽은 자리들과 나방을 짚은 거북은 진다 ("
                + four + "). 지네는 " + HungryForest.MANY + "명이 죽은 판에서는 지고 " + (HungryForest.MANY + 1) + "명째에 이긴다. 거북은 짚은 자리가 이길 때만 이긴다");
        g = laid(FLYER);
        int[] diedAt = {2, 0, 0, 1, 0, 3, 0, 0, 3, 0};
        for (int s = 0; s < P; s++) {
            g.diedAt[s] = diedAt[s];
            g.dead[s] = diedAt[s] > 0;
        }
        g.round = N - 1;
        g.phase = HungryForest.P_SHOW; // the last night has been shown: on to the roles
        g.wait = 1;
        g.busy = false;
        PlayCheck.turn(g);
        String places = "", notes = g.note(SCAVENGER) + " / " + g.note(FLOCK) + " / " + g.note(HANGER);
        for (int s = 0; s < P; s++) places += g.place(s) == 10 ? "X" : "" + g.place(s);
        int ticks = 0;
        while (!g.over && ticks++ < 1000) PlayCheck.turn(g);
        ok(g.phase == HungryForest.P_END && flags(g.won).equals("0111000101") && places.equals("X111686181") && g.score() == 1 && g.scoreText(104).equals("이김, 끝까지 살았어요") && g.scoreText(2).equals("짐, 2밤을 넘겼어요")
            && notes.startsWith("담비 이김 ") && notes.indexOf("/ 참새 3밤 ") > 0 && notes.indexOf("/ 까치 짐 ") > 0,
            "(5) 등수: 이긴 자리는 모두 1등이고, 진 자리는 끝까지 살고도 진 쪽(지네 까치)이 앞, 그다음은 늦게 죽은 순이다 (2밤에 죽은 범 10등 = X, 3밤에 죽은 나방과 참새 8등): " + places + ". 기록 값은 이기면 100 에 넘긴 밤 수를 더한다 (" + notes + ")");
        ok(ticks == HungryForest.REVEAL_T && ticks >= 70, "    밝히는 연출: 역할을 한 자리씩 여는 화면이 " + ticks + "틱 이어진 뒤에 판이 끝난다");

        // ---- information: a bot's reckoning reads no role but its own ----
        int compared = 0, swapped = 0, apartAt = 0, endsApart = 0, points = 0;
        String where = "";
        for (int seed = 1; seed <= 16; seed++) {
            int me = seed % 3, others = seed % 2 == 0 ? Game.HARD : Game.NORMAL;
            HungryForest a = game(seed, me, others), b = game(seed, me, others);
            for (int n = 0; n < CAP && !a.over; n++) {
                boolean go = a.busy && a.phase == HungryForest.P_DEAL && !a.dealt, hunt = a.busy && a.phase == HungryForest.P_HUNT && a.jobSeat == 0;
                for (int x = 0; (go || hunt) && x < P; x++) {
                    if (a.dead[x]) continue;
                    int[] keep = (int[]) b.role.clone();
                    swapped += rotate(b, x, a.peek[x]);
                    boolean same = true;
                    for (int t = 0; t < P; t++) {
                        if (t == x || a.dead[t]) continue;
                        same &= a.guess(x, t) == b.guess(x, t) && a.threat(x, t) == b.threat(x, t) && a.food(x, t) == b.food(x, t);
                        compared += 3;
                        for (int o = 0; go && o < 12; o++, compared++) {
                            int offer = o < 4 ? Pact.offer(Pact.TOGETHER, o, 0) : o < 8 ? Pact.offer(Pact.APART, o - 4, 0) : TELL;
                            same &= a.gain(x, t, o % 2 == 0, offer, o % 3 != 0) == b.gain(x, t, o % 2 == 0, offer, o % 3 != 0);
                        }
                    }
                    for (int r = 0; r < 1000; r += 77, compared++) {
                        if (go) for (int not = -1; not < 4; not++) same &= a.choose(x, r, not) == b.choose(x, r, not);
                        else if (HungryForest.RANK[a.role[x]] > 0) same &= a.target(x, r) == b.target(x, r);
                    }
                    if (!same && apartAt++ == 0) where = "시드 " + seed + " " + (a.round + 1) + "밤 자리 " + x;
                    System.arraycopy(keep, 0, b.role, 0, P);
                }
                if (go || hunt) points++;
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            // and that the roles matter: the same seed with the roles handed round from the start ends otherwise
            HungryForest c = game(seed, me, others);
            rotate(c, 0, c.peek[0]);
            finish(c);
            if (!flags(a.dead).equals(flags(c.dead)) || !digits(a.diedAt).equals(digits(c.diedAt))) endsApart++;
        }
        ok(apartAt == 0 && swapped > 5000 && endsApart >= 12 && points > 100,
            "정보 구조: 봇의 판단 입력에 남의 숨은 역할이 없다 — 열여섯 판의 밤마다(갈 곳을 정하기 전과 치기 전 " + points + "번) 산 봇 하나하나에 대해 그 봇과 그 봇이 엿본 자리만 빼고 나머지 자리의 역할을 몰래 한 칸씩 돌려도(바꿔 넣은 역할 " + swapped
                + "개) 그 봇이 가는 곳, 치는 상대, 약속에서 보는 이득, 상대를 무엇으로 보는지가 같다 (견준 판단 " + compared + "번, 달라진 것 " + apartAt + "번" + (apartAt == 0 ? "" : ", 첫 곳 " + where) + "). 처음부터 돌려 놓고 끝까지 두면 죽는 자리가 달라진다 (" + endsApart
                + "/16판)");

        // ---- information: 나방 looks like what it puts on ----
        g = laid(0);
        g.guise = POISON;
        g.hungry[APEX] = 1; // one more hungry night is its last
        g.peek[APEX] = MIMIC;
        g.saw[APEX] = g.shown(MIMIC);
        for (int s = 0; s < P; s++) if (s != APEX && s != MIMIC) g.at[0][s] = SKY; // 범 and 나방 alone in 풀밭
        boolean taken = g.shown(MIMIC) == POISON && g.guess(APEX, MIMIC) == POISON && g.food(APEX, MIMIC) == -100;
        for (int r = 0; r < 1000; r += 50) taken &= g.target(APEX, r) == -1;
        g.guise = HANGER;
        g.saw[APEX] = g.shown(MIMIC);
        boolean bitten = g.guess(APEX, MIMIC) == HANGER && g.food(APEX, MIMIC) == 100 && g.target(APEX, 0) == MIMIC && g.shown(HANGER) == HANGER;
        g.guise = APEX;
        g.peek[SECOND] = MIMIC;
        g.saw[SECOND] = g.shown(MIMIC);
        ok(taken && bitten && g.threat(SECOND, MIMIC) == 100 && g.food(SECOND, MIMIC) == 0,
            "정보 구조: 나방을 엿본 봇은 보인 역할대로 믿는다 — 지네로 보인 나방은 범이 굶어 죽게 됐어도 치지 않고, 까치로 보인 나방은 친다. 범으로 보인 나방은 삵이 피한다 (참 역할을 읽지 않는다)");

        // ---- information: nothing hidden is painted before the roles are opened ----
        int shots = 0, drawnApart = 0, opened = 0, phases = 0;
        for (int seed = 1; seed <= 8; seed++) {
            HungryForest a = game(seed, -1, seed % 3);
            Random keys = new Random(seed * 31);
            boolean[] seen = new boolean[HungryForest.P_END + 1];
            for (int n = 0; n < CAP && a.phase < HungryForest.P_REVEAL; n++) {
                String was = painted(a);
                int[] keep = (int[]) a.role.clone();
                rotate(a, 0, a.peek[0]);
                if (!was.equals(painted(a)) && drawnApart++ == 0) where = "시드 " + seed + " " + n + "째 바퀴 단계 " + a.phase;
                System.arraycopy(keep, 0, a.role, 0, P);
                shots++;
                seen[a.phase] = true;
                step(a, keys);
            }
            for (int i = 0; i < seen.length; i++) if (seen[i]) phases++;
            finish(a);
            String was = painted(a);
            rotate(a, 0, a.peek[0]);
            if (!was.equals(painted(a))) opened++; // the roles are on the board now
        }
        ok(drawnApart == 0 && opened == 8 && shots > 4000 && phases >= 8 * 7,
            "정보 구조: 그리기 상태에 남의 역할이 없다 — 내가 앉은 여덟 판에서 키를 눈 감고 누르며 바퀴마다 나와 내가 엿본 자리만 빼고 역할을 돌려 그려도 역할을 밝히기 전 화면 " + shots + "장이 글자와 칠까지 같고(달라진 것 " + drawnApart + "장"
                + (drawnApart == 0 ? "" : ", 첫 곳 " + where) + "), 역할을 밝힌 화면은 달라진다 (" + opened + "/8판)");

        // ---- promises ----
        int words = 0, reds = 0, wentKeep = 0, wentBreak = 0;
        String wrong = "";
        int[] out = new int[2];
        for (int seed = 1; seed <= 12; seed++) for (int x = 1; x <= 3; x++) for (int how = 0; how < 2; how++) {
            String w = word(seed, x, Pact.TOGETHER, how, out);
            if (w.length() == 0 && ((out[0] == MEADOW) != (how == 0) || (out[0] == MEADOW) != (out[1] == MEADOW))) w = "시드 " + seed + " 자리 " + x + ": 간 곳 " + out[0] + ", 마음먹은 곳 " + out[1];
            words++;
            if (how == 0 && out[0] == MEADOW) wentKeep++;
            if (how == 1 && out[0] != MEADOW) wentBreak++;
            if (w.length() > 0 && reds++ == 0) wrong = w;
        }
        ok(reds == 0 && wentKeep == 36 && wentBreak == 36, "약속의 뜻: 「풀밭에 같이 가요」를 지키는 봇(의리형)은 풀밭으로 가고(" + wentKeep + "/36, 지킨 약속, 상대의 믿음 +1), 깨기로 한 봇(변덕형, 깨는 수)은 약속과 반대로 다른 곳으로 간다(" + wentBreak
            + "/36, 깨진 약속, 믿음 -2, 의리형 상대의 앙금)" + (reds == 0 ? "" : " — 어긋난 " + reds + "번, 첫 곳 " + wrong));
        reds = wentKeep = wentBreak = 0;
        int calcBite = 0, calcStay = 0, hunters = 0;
        for (int seed = 1; seed <= 12; seed++) for (int x = 1; x <= 3; x++) for (int how = 0; how < 3; how++) {
            String w = word(seed, x, Pact.APART, how, out);
            boolean there = out[0] == MEADOW;
            if (how == 0 && !there) wentKeep++;
            if (how == 1 && there) wentBreak++;
            if (how == 2) { // 계산형: a hunter that takes the asker for a meal comes all the same, anything else keeps away
                HungryForest probe = game(seed, Game.NORMAL, Game.NORMAL);
                boolean hunts = HungryForest.RANK[probe.role[x]] > 0;
                if (hunts) hunters++;
                if (hunts && there) calcBite++;
                if (!hunts && !there) calcStay++;
            }
            if (w.length() > 0 && reds++ == 0) wrong = w;
        }
        ok(reds == 0 && wentKeep == 36 && wentBreak == 36 && hunters > 5 && calcBite == hunters && calcStay == 36 - hunters,
            "약속의 뜻: 「풀밭에는 가지 마요」를 지키는 봇은 풀밭을 피하고(" + wentKeep + "/36), 깨기로 한 봇은 약속과 반대로 풀밭으로 간다(" + wentBreak + "/36). 계산형은 상대를 먹이로 보는 잡는 쪽이면 간다고 해 놓고 가고(" + calcBite + "/" + hunters
                + "), 잡히는 쪽이면 지킨다(" + calcStay + "/" + (36 - hunters) + ")" + (reds == 0 ? "" : " — 어긋난 " + reds + "번, 첫 곳 " + wrong));

        g = laid(0);
        Pact p = g.pact;
        g.guise = FLYER;
        for (int s = 0; s < P; s++) { // nobody has peeked at anybody, but 거북 at 담비 and 까치 at 나방
            g.peek[s] = s == SEER ? SCAVENGER : s == HANGER ? MIMIC : s;
            g.saw[s] = g.shown(g.peek[s]);
        }
        for (int s = 0; s < P; s++) for (int t = 0; t < P; t++) p.trust[s][t] = 0;
        p.temper[SECOND] = Pact.CALC; // reckons: a hunter gains by not being known
        p.temper[FLYER] = p.temper[SCAVENGER] = p.temper[MIMIC] = Pact.LOYAL;
        boolean yes = p.ask(POISON, SECOND, TELL) == Pact.YES;
        int lie = p.last, told = p.told[lie];
        yes &= p.ask(POISON, FLYER, TELL) == Pact.YES;
        int truth = p.last;
        yes &= p.ask(SEER, SCAVENGER, TELL) == Pact.YES; // 거북 peeked at 담비: the word is held against that at once
        int checked1 = p.last;
        yes &= p.ask(HANGER, MIMIC, TELL) == Pact.YES; // 까치 peeked at 나방 and saw 매
        int curse = p.last;
        boolean said = yes && told >= MIMIC && told <= FLOCK && g.heard[POISON][SECOND] == told && p.told[truth] == FLYER && g.heard[POISON][FLYER] == FLYER && p.state[lie] == Pact.LIVE
            && p.state[checked1] == Pact.KEPT && p.trust[SEER][SCAVENGER] == 1 && p.told[curse] == MIMIC && p.state[curse] == Pact.BROKEN && p.trust[HANGER][MIMIC] == -2 && g.guess(HANGER, MIMIC) == FLYER;
        g.aim[SECOND] = HANGER; // 지네 is there to see 삵 strike
        g.aim[FLYER] = SEER;
        g.resolve();
        ok(said && p.state[lie] == Pact.BROKEN && p.trust[POISON][SECOND] == -2 && g.heard[POISON][SECOND] == -1 && (g.know[POISON][SECOND] & HungryForest.HUNTER) != 0 && p.state[truth] == Pact.LIVE && g.heard[POISON][FLYER] == FLYER,
            "약속의 뜻: 「무슨 역할이에요」 — 지키지 않기로 한 삵(계산형)은 잡히는 쪽 이름(" + (told >= 0 ? HungryForest.NAME[told] : "?") + ")을 대고, 지키는 매(의리형)는 매라고 한다. 같은 곳에서 삵이 치는 것을 본 순간 거짓말이 드러나고(믿음 -2), "
                + "엿본 것과 같은 답은 바로 지킨 말(믿음 +1), 엿본 것과 다른 답은 바로 거짓말이다 — 매로 보인 나방은 참말을 해도 거짓말쟁이가 된다");

        int same = 0, made = 0, talked = 0;
        for (int seed = 1; seed <= 6; seed++) {
            HungryForest a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < CAP && !a.over; n++) {
                if (!a.busy && a.phase == HungryForest.P_GO && a.time == HungryForest.GO_T - 3) { // 말 걸기: a seat by the night, its line by the seed
                    char[] talk = {'*', '6', seed % 2 == 0 ? '6' : '4', '5', '8', a.round % 2 == 0 ? '8' : '2', '5'};
                    for (int k = 0; k < talk.length; k++) {
                        press(a, talk[k]);
                        press(b, talk[k]);
                    }
                }
                step(a, ka);
                step(b, kb);
            }
            if (a.over && b.over && state(a).equals(state(b))) same++;
            made += a.pact.np;
            for (int q = 0; q < a.pact.np; q++) if (a.pact.from[q] == 0) talked++;
        }
        ok(same == 6 && talked >= 6, "같은 시드 같은 키면 약속의 결과가 같다: 여섯 판을 같은 키로 두 번 돌리면 약속 " + made + "건(내가 건 것 " + talked + "건)의 상대, 종류, 뽑힌 수, 들은 답, 지킴과 깨짐, 믿음, 간 곳과 죽은 밤이 모두 같다 (" + same + "/6)");

        // ---- clocks ----
        int longest = 0, idle = 0;
        for (int seed = 1; seed <= 20; seed++) {
            HungryForest h = game(seed, -1, Game.NORMAL);
            ticks = 0;
            while (!h.over && ticks < CAP) {
                if (!h.busy) ticks++;
                PlayCheck.turn(h);
            }
            if (h.over) idle++;
            longest = Math.max(longest, ticks);
        }
        ok(idle == 20 && longest <= 3600, "시간 초과: 아무 키도 누르지 않아도 엿보기 10초, 갈 곳 20초, 치기 10초가 지나면 커서가 선 대로(집, 그곳의 첫 자리) 두어 판이 끝난다 (스무 판 가운데 가장 긴 판 " + longest + "틱 = " + longest / 600 + "분 "
            + longest % 600 / 10 + "초, 3600틱 안)");
        int typedOver = 0, unsafe = 0, soonest = REST_LINES;
        longest = 0;
        for (int seed = 1; seed <= 20; seed++) {
            HungryForest h = game(seed, -1, Game.NORMAL);
            boolean safe = typed(h, LEAD) & typed(h, PEEK) & typed(h, FIRST) && !h.over;
            int lines = 0;
            for (int i = 0; i < REST_LINES; i++) {
                if (!h.over) lines = i + 1;
                safe &= typed(h, REST);
            }
            if (h.over) typedOver++;
            if (!safe) unsafe++;
            longest = Math.max(longest, lines);
            soonest = Math.min(soonest, lines);
        }
        ok(typedOver == 20 && unsafe == 0 && longest < REST_LINES, "키 목록: keys/g72-hungry-forest.keys 의 키를 틱으로 옮겨 스무 시드에 넣으면 모두 예외 없이 끝나고(" + typedOver + "/20), 판이 끝난 뒤에 떨어지는 5 가 없다 (손으로 하는 첫 밤 안에 끝난 판 0, 뒤쪽 " + REST_LINES
            + "줄 가운데 " + soonest + "줄째에서 " + longest + "줄째 사이에 끝난다)");

        // ---- ten seats: the plan's numbers against the ones the game has ----
        int[] have = (int[]) HungryForest.STARVE.clone(), plan = {0, 1, 1, 2};
        System.arraycopy(plan, 0, HungryForest.STARVE, 0, 4);
        String before = numbers(run(Game.NORMAL, Game.NORMAL, false, 7)), beforeHard = numbers(run(Game.HARD, Game.HARD, false, 7));
        System.arraycopy(have, 0, HungryForest.STARVE, 0, 4);
        int[] normal = run(Game.NORMAL, Game.NORMAL, false), hard = run(Game.HARD, Game.HARD, false);
        ok(before.equals(PLAN_NORMAL) && beforeHard.equals(PLAN_HARD), "    열 자리, 세부기획의 굶는 한도(범 0 삵 1 매 1 담비 2) 봇 100판: 보통 열 = " + before + " / 어려움 열 = " + beforeHard
            + " — 범이 살아남은 판이 열에 하나가 안 되어 담비가 열에 아홉 넘게 이기고, 지네의 «일곱 넘게»는 열에 하나쯤이다");
        ok(numbers(normal).equals(TEN_NORMAL) && numbers(hard).equals(TEN_HARD), "    열 자리, 고친 값(범 1 삵 2 매 2 담비 3, 지네는 여섯 넘게) 봇 100판: 보통 열 = " + numbers(normal) + " / 어려움 열 = " + numbers(hard)
            + " — 0번인 조건도 90판을 넘는 조건도 없다 (지네가 이긴 판은 «여섯 넘게 죽은 판»이다. «일곱 넘게»였다면 " + normal[OVER7] + "판과 " + hard[OVER7] + "판)");

        // ---- the bots ----
        String line = series(Game.HARD, Game.NORMAL);
        ok(line.equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        int[] one = run(Game.HARD, Game.NORMAL, false), peer = run(Game.NORMAL, Game.NORMAL, false);
        ok(one[PLACE0] < peer[PLACE0] && one[WIN0] > peer[WIN0], "    어려움 봇 하나가 보통 아홉 사이에 앉으면 같은 자리의 보통 봇보다 낫다: 평균 " + avg(one[PLACE0]) + "등 대 " + avg(peer[PLACE0]) + "등, 이긴 판 " + one[WIN0] + " 대 " + peer[WIN0] + " (같은 시드 100판, 역할은 판마다 시드가 나눈다)");
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.NORMAL));
        int[] with = peer, without = run(Game.NORMAL, Game.NORMAL, true);
        String pacts = "약속 있음 대 없음 (보통 하나와 보통 아홉, 같은 시드 100판): 약속을 쓰는 자리는 이긴 판 " + with[WIN0] + ", 평균 " + avg(with[PLACE0]) + "등 / 말을 걸지도 받지도 않는 자리는 이긴 판 " + without[WIN0] + ", 평균 " + avg(without[PLACE0])
            + "등 → 차: 이긴 판 " + (with[WIN0] - without[WIN0]) + ", 등수 " + (with[PLACE0] <= without[PLACE0] ? "-" : "+") + avg(Math.abs(with[PLACE0] - without[PLACE0]));
        ok(pacts.equals(WITH_WITHOUT), "    " + pacts);
        if (bad > 0) System.exit(1);
    }

    static final String PLAN_NORMAL = "역할별 이긴 판 (범 9, 삵 11, 매 14, 담비 91, 지네 8, 나방 64, 까치 9, 거북 46, 풀밭 참새 63, 하늘 참새 69), 끝까지 산 판 (범 9, 삵 11, 매 14, 담비 5, 지네 100, 나방 64, 까치 57, 거북 31, 풀밭 참새 63, 하늘 참새 69), 일곱 넘게 죽은 판 8, 여섯 넘게 죽은 판 27";
    static final String PLAN_HARD = "역할별 이긴 판 (범 2, 삵 8, 매 20, 담비 98, 지네 11, 나방 44, 까치 2, 거북 35, 풀밭 참새 45, 하늘 참새 50), 끝까지 산 판 (범 2, 삵 8, 매 20, 담비 24, 지네 100, 나방 44, 까치 53, 거북 37, 풀밭 참새 45, 하늘 참새 50), 일곱 넘게 죽은 판 11, 여섯 넘게 죽은 판 41";
    static final String TEN_NORMAL = "역할별 이긴 판 (범 25, 삵 39, 매 28, 담비 75, 지네 13, 나방 56, 까치 25, 거북 49, 풀밭 참새 50, 하늘 참새 70), 끝까지 산 판 (범 25, 삵 39, 매 28, 담비 8, 지네 100, 나방 56, 까치 56, 거북 26, 풀밭 참새 50, 하늘 참새 70), 일곱 넘게 죽은 판 0, 여섯 넘게 죽은 판 13";
    static final String TEN_HARD = "역할별 이긴 판 (범 27, 삵 33, 매 34, 담비 73, 지네 24, 나방 41, 까치 27, 거북 42, 풀밭 참새 42, 하늘 참새 45), 끝까지 산 판 (범 27, 삵 33, 매 34, 담비 27, 지네 100, 나방 41, 까치 49, 거북 36, 풀밭 참새 42, 하늘 참새 45), 일곱 넘게 죽은 판 5, 여섯 넘게 죽은 판 24";
    static final String PINNED = "어려움 하나와 보통 아홉 100판: 내 자리가 이긴 판 49, 평균 4.23등, 역할별 이긴 판 (범 23, 삵 36, 매 28, 담비 77, 지네 14, 나방 55, 까치 23, 거북 47, 풀밭 참새 56, 하늘 참새 73), 한 판에 죽은 수 평균 5.40, 네 밤 전에 끝난 판 2, 판 길이 평균 358틱, 약속 767건 가운데 깨진 것 24건, 들은 역할 399마디 가운데 거짓으로 드러난 것 124";
    static final String WITH_WITHOUT = "약속 있음 대 없음 (보통 하나와 보통 아홉, 같은 시드 100판): 약속을 쓰는 자리는 이긴 판 40, 평균 4.70등 / 말을 걸지도 받지도 않는 자리는 이긴 판 36, 평균 5.00등 → 차: 이긴 판 4, 등수 -0.30";
}
