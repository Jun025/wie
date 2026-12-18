/*
 * 숫자 탑과 방해꾼 (G70): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 * The game makes no promises (no Pact), so there is nothing about promises here.
 */
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class NumberTowerCheck {
    static int bad;
    static final int P = NumberTower.P, CAP = 40000;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static NumberTower fresh(long seed, int me, int others, boolean plain) {
        NumberTower g = new NumberTower();
        for (int i = 0; i < P; i++) g.plain[i] = plain;
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    static NumberTower game(long seed, int me, int others) {
        return fresh(seed, me, others, false);
    }

    static boolean finish(NumberTower g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** On to {@code phase} with no bot job open. False if the round ended first (or never got there). */
    static boolean to(NumberTower g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return !g.busy && g.phase == phase;
    }

    /** On to a bot's turn with its digits dealt and its number not yet chosen. */
    static boolean toMove(NumberTower g) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (g.busy) {
                if (g.job == NumberTower.J_MOVE) return true;
                if (PlayCheck.think(g)) g.busy = false;
            } else {
                PlayCheck.tick(g);
            }
        }
        return false;
    }

    /** On to a turn whose seat has just been dealt its digits: nothing reckoned yet. */
    static boolean toDeal(NumberTower g) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (g.busy && g.job == NumberTower.J_EXPECT && g.jobAt == 0) return true;
            PlayCheck.turn(g);
        }
        return false;
    }

    static void press(NumberTower g, char c) {
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    static void type(NumberTower g, String keys) {
        for (int i = 0; i < keys.length(); i++) press(g, keys.charAt(i));
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(NumberTower g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** Everything that is public or a bot's own reckoning, as text: the tower, the tallies, what each bot remembers, the votes, the king and its two. Neither who is a spoiler nor anyone's digits. */
    static String state(NumberTower g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.busy ? g.job : -1).append('/').append(g.now).append('/').append(g.lap).append('/').append(g.king).append('/').append(g.pick[0]).append(',').append(g.pick[1]);
        s.append('/').append(g.exp10).append('/').append(g.last).append('/').append(g.ended).append(':');
        for (int r = 0; r < NumberTower.ROWS; r++) {
            for (int c = 0; c < g.fill[r]; c++) s.append(g.cell[r][c]).append('@').append(g.by[r][c]).append(' ');
            s.append('|');
        }
        for (int x = 0; x < P; x++) {
            s.append(g.heat[x]).append(',').append(g.rise[x]).append(',').append(g.vote[x]).append(',').append(g.votes[x]).append(',').append(g.locked[x] ? 1 : 0).append(',').append(g.locks[x]).append(';');
            for (int o = 0; o < P; o++) s.append(g.know[x][o]).append(o == P - 1 ? ' ' : ',');
        }
        return s.append(g.msg).toString();
    }

    /** The row as these numbers, each put by seat 1. */
    static void lay(NumberTower g, int r, int... v) {
        g.fill[r] = v.length;
        for (int i = 0; i < v.length; i++) {
            g.cell[r][i] = v[i];
            g.by[r][i] = 1;
        }
    }

    static void deal(NumberTower g, int s, int a, int b, int c, int d) {
        g.hand[s][0] = a;
        g.hand[s][1] = b;
        g.hand[s][2] = c;
        g.hand[s][3] = d;
    }

    static String tower(NumberTower g, int r) {
        String s = "";
        for (int c = 0; c < g.fill[r]; c++) s += (c > 0 ? " " : "") + g.cell[r][c];
        return s;
    }

    // ---- the rules once more, the check's own way: for the numbers the bots put ----
    static int digits(int x) {
        return ("" + x).length();
    }

    /** Whether every digit of x is one of the four, each used once. */
    static boolean from(int[] hand, int x) {
        boolean[] used = new boolean[4];
        String t = "" + x;
        for (int k = 0; k < t.length(); k++) {
            boolean hit = false;
            for (int i = 0; i < 4 && !hit; i++) {
                if (used[i] || hand[i] != t.charAt(k) - '0') continue;
                used[i] = hit = true;
            }
            if (!hit) return false;
        }
        return true;
    }

    /** Other digits that still make x: the ones x does not use are changed. False if x uses all four. */
    static boolean swapHand(int[] hand, int x) {
        boolean[] used = new boolean[4];
        String t = "" + x;
        for (int k = 0; k < t.length(); k++) for (int i = 0; i < 4; i++) {
            if (used[i] || hand[i] != t.charAt(k) - '0') continue;
            used[i] = true;
            break;
        }
        boolean any = false;
        for (int i = 0; i < 4; i++) {
            if (used[i]) continue;
            hand[i] = (hand[i] + 3 + i) % 10;
            any = true;
        }
        return any;
    }

    /**
     * 100 rounds of bots, their numbers put one by one by the check: [0] numbers put, [1] not of the seat's digits,
     * [2] not bigger or more than a digit longer, [3] put by a seat locked up, [4] refused by the game, [5] votes held,
     * [6] ballots for a seat locked up or for oneself, [7] kings that were locked up or did not have the most votes,
     * [8] kings' picks that were the king, the same seat twice, or a seat that had just sat out, [9] laps after which
     * not exactly two sit out, [10] rounds whose end is not what the tower and the last king's two say, [11] rounds not ended,
     * [12] last votes, [13] passes.
     */
    static int[] audit() {
        int[] v = new int[14];
        for (int seed = 1; seed <= 100; seed++) {
            NumberTower g = game(seed, seed % 3, seed / 3 % 3);
            boolean[] sat = new boolean[P];
            for (int n = 0; n < CAP && !g.over; n++) {
                int was = g.phase;
                if (g.busy && g.job == NumberTower.J_MOVE) {
                    int c = g.choose(g.now), r = c / 10000, x = c % 10000, under = g.fill[r] == 0 ? -1 : g.cell[r][g.fill[r] - 1];
                    v[0]++;
                    if (!from(g.hand[g.now], x)) v[1]++;
                    if (x <= under || digits(x) > (under < 0 ? 0 : digits(under)) + 1) v[2]++;
                    if (g.locked[g.now]) v[3]++;
                    if (!g.put(g.now, r, x)) v[4]++;
                    g.busy = false;
                } else if (g.busy) {
                    if (was == NumberTower.P_CROWN) System.arraycopy(g.locked, 0, sat, 0, P);
                    if (PlayCheck.think(g)) g.busy = false;
                    if (was == NumberTower.P_CROWN && g.phase == NumberTower.P_LOCKED) { // a bot king has locked its two up
                        int a = g.pick[0], b = g.pick[1], now = 0;
                        if (a == b || a == g.king || b == g.king || !g.last && (sat[a] || sat[b])) v[8]++;
                        for (int s = 0; s < P; s++) if (g.locked[s]) now++;
                        if (now != 2 || !g.locked[a] || !g.locked[b]) v[9]++;
                    }
                } else {
                    PlayCheck.tick(g);
                    if (was == NumberTower.P_OPEN && g.phase == NumberTower.P_CROWN) { // a king has been voted: those locked up are still the lap's
                        v[5]++;
                        if (g.last) v[12]++;
                        int most = 0;
                        for (int s = 0; s < P; s++) {
                            if (g.locked[g.vote[s]] || g.vote[s] == s) v[6]++;
                            if (!g.locked[s]) most = Math.max(most, g.votes[s]);
                        }
                        if (g.locked[g.king] || g.votes[g.king] != most) v[7]++;
                    }
                }
            }
            if (!g.over) v[11]++;
            v[13] += g.passes;
            int overs = 0, cells = g.fill[0] + g.fill[1];
            for (int r = 0; r < NumberTower.ROWS; r++) for (int c = 0; c < g.fill[r]; c++) if (g.cell[r][c] > 1000) overs += c == g.fill[r] - 1 ? 1 : 100;
            boolean both = g.pick[0] >= 0 && g.spoiler[g.pick[0]] && g.spoiler[g.pick[1]];
            boolean right = overs == 0 ? cells == 30 && g.ended == NumberTower.E_FULL && g.winner == NumberTower.BUILDERS
                : overs == 1 && g.last && g.ended == (both ? NumberTower.E_FLIP : NumberTower.E_OVER) && g.winner == (both ? NumberTower.BUILDERS : NumberTower.FOES);
            if (!right) v[10]++;
        }
        return v;
    }

    /** A round in which a bot has just put a number over 1000 on the first row, run on until the last king has locked two up. Null if it did not get there. */
    static NumberTower lastKing(long seed) {
        NumberTower g = game(seed, Game.NORMAL, Game.NORMAL);
        if (!toMove(g)) return null;
        lay(g, 0, 5, 50, 987);
        deal(g, g.now, 1, 2, 3, 4);
        if (!g.put(g.now, 0, 1234)) return null;
        g.busy = false;
        return to(g, NumberTower.P_LOCKED) && g.last ? g : null;
    }

    /** The spoilers are these three, whatever they were. */
    static void roles(NumberTower g, int a, int b, int c) {
        for (int s = 0; s < P; s++) g.spoiler[s] = s == a || s == b || s == c;
    }

    /** A seat that is neither the king nor one of its two, the {@code k}th such. */
    static int other(NumberTower g, int k) {
        for (int s = 0; s < P; s++) if (s != g.king && s != g.pick[0] && s != g.pick[1] && k-- == 0) return s;
        return -1;
    }

    static String places(NumberTower g) {
        String s = "";
        for (int i = 0; i < P; i++) s += g.place(i);
        return s;
    }

    static final char[] KEYS = {'1', '2', '3', '4', '5', '5', '7', '6', '*', '#', '0', '5', '4', '8'};

    /** One loop turn with, one time in three, a key from KEYS. */
    static void step(NumberTower g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.busy && !g.over) press(g, c);
        if (!g.over) PlayCheck.turn(g);
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static int[] run(int me, int others) {
        int[] v = new int[11];
        for (int seed = 1; seed <= 100; seed++) {
            NumberTower g = game(seed, me, others);
            int ticks = 0;
            for (int n = 0; n < CAP && !g.over; n++) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (!g.over) v[10]++;
            if (g.ended == NumberTower.E_FULL) v[0]++;
            else if (g.ended == NumberTower.E_FLIP) v[1]++;
            else v[2]++;
            v[3] += g.fill[0] + g.fill[1];
            v[4] += g.lap;
            v[5] += g.place(0);
            if (g.won(0)) v[6]++;
            v[7] += ticks;
            v[8] = Math.max(v[8], ticks);
            if (g.ended != NumberTower.E_FULL && !g.spoiler[g.by[g.overRow][g.fill[g.overRow] - 1]]) v[9]++;
        }
        return v;
    }

    /** How many of 100 rounds the builders win when the six builders are bots of one level and the three spoilers of another (the seed deals the sides before anything else, so a first start shows them). */
    static int side(int builders, int spoilers) {
        int wins = 0;
        for (int seed = 1; seed <= 100; seed++) {
            NumberTower g = game(seed, Game.NORMAL, Game.NORMAL);
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = g.spoiler[i] ? spoilers : builders;
            g = new NumberTower();
            g.start(seed, b);
            if (finish(g) && g.winner == NumberTower.BUILDERS) wins++;
        }
        return wins;
    }

    static String series(int me, int others) {
        int[] v = run(me, others);
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여덟 100판: 쌓는 쪽 승 " + (v[0] + v[1]) + "판(서른 칸을 채운 판 " + v[0] + ", 마지막 임금이 뒤집은 판 " + v[1] + "), 방해꾼 승 " + v[2] + "판. 1000 을 넘긴 " + (v[1] + v[2])
            + "판 가운데 쌓는 사람이 넘긴 판 " + v[9] + ". 평균 " + avg(v[3]) + "칸 " + avg(v[4]) + "바퀴 " + v[7] / 100 + "틱(가장 긴 판 " + v[8] + "틱), 첫 자리 평균 " + avg(v[5]) + "등 이긴 판 " + v[6] + (v[10] > 0 ? ", 안 끝난 판 " + v[10] : "");
    }

    // ---- the key list ----
    static final String TRY1 = "STAR:0.2 STAR:0.2 STAR:0.2 STAR:0.2 STAR:0.2 NUM1:0.5 NUM7:0.8 NUM7:0.8 NUM6:0.6 NUM7:0.8 ";
    static final String TRY2 = "STAR:0.2 STAR:0.2 STAR:0.2 STAR:0.2 STAR:0.2 NUM2:0.5 NUM1:0.5 NUM7:0.8 NUM7:0.8 NUM4:0.6 NUM7:0.8 ";
    static final String TRY3 = "STAR:0.2 STAR:0.2 STAR:0.2 STAR:0.2 STAR:0.2 NUM3:0.5 NUM2:0.5 NUM4:0.5 NUM7:0.8 NUM7:0.8 NUM6:0.6 NUM7:0.8 ";

    /** keys/g70-number-tower.keys after its first line (which is the hub's: from the logo to the round). */
    static String keyList() {
        StringBuffer s = new StringBuffer("WAIT:1 HASH:1.5 HASH:1 NUM0:1.5 NUM0:1 ");
        for (int i = 0; i < 4; i++) s.append(TRY1).append(TRY2).append(TRY3);
        for (int i = 0; i < 89; i++) s.append("WAIT:3 ");
        return s.toString().trim();
    }

    /** The same from the file, if the check is run where it can be found: null if not. */
    static String keyFile() {
        String[] at = {"keys/g70-number-tower.keys", "demo/dunoe-survival/keys/g70-number-tower.keys"};
        for (int i = 0; i < at.length; i++) {
            if (!new File(at[i]).isFile()) continue;
            try {
                BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(at[i]), "UTF-8"));
                StringBuffer s = new StringBuffer();
                boolean first = true;
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    if (line.startsWith("#") || line.trim().length() == 0) continue;
                    if (!first) s.append(line.trim()).append(' ');
                    first = false;
                }
                in.close();
                return s.toString().trim();
            } catch (Exception e) {
                return "" + e;
            }
        }
        return null;
    }

    /** The key list played on a round as ticks (a step's seconds times ten). Returns the tick the round was over at, -1 if it was not, -2 on a key the result card hears after the round could be over. */
    static int playList(NumberTower g, String list) {
        String[] steps = list.split(" ");
        int ticks = 0, overAt = -1;
        for (int i = 0; i < steps.length; i++) {
            String k = steps[i].substring(0, steps[i].indexOf(':'));
            int wait = (int) Math.round(Double.parseDouble(steps[i].substring(k.length() + 1)) * 10);
            if (k.equals("NUM5") || k.equals("LSOFT") || k.equals("CLR")) return -2;
            char c = k.equals("STAR") ? '*' : k.equals("HASH") ? '#' : k.startsWith("NUM") ? k.charAt(3) : 0;
            if (c != 0 && !g.busy && !g.over) press(g, c);
            for (int t = 0; t < wait; t++, ticks++) {
                if (g.over) continue;
                PlayCheck.turn(g);
                while (g.busy) PlayCheck.turn(g); // a bot's job is over within its loop turn
                if (g.over) overAt = ticks;
            }
        }
        return overAt;
    }

    public static void main(String[] args) {
        // ---- (1) a bigger number, one digit longer at the most ----
        ok(NumberTower.fits(-1, 0) && NumberTower.fits(-1, 9) && !NumberTower.fits(-1, 10) && !NumberTower.fits(7, 7) && !NumberTower.fits(7, 3) && NumberTower.fits(7, 8) && NumberTower.fits(7, 12) && !NumberTower.fits(7, 123)
            && !NumberTower.fits(47, 47) && NumberTower.fits(47, 48) && NumberTower.fits(47, 150) && !NumberTower.fits(47, 1234) && !NumberTower.fits(150, 149) && NumberTower.fits(150, 1234) && NumberTower.fits(999, 1000),
            "(1) 더 큰 수, 자릿수 한 단계: 빈 줄의 첫 칸은 한 자리(0 과 9 는 되고 10 은 안 된다). 7 다음에 7 과 3 은 안 되고 8 과 12 는 되고 123 은 안 된다. 47 다음에 48 과 150 은 되고 1234 는 안 된다. 150 다음에 149 는 안 되고 1234 는 된다");
        NumberTower g = game(3, Game.EASY, Game.EASY), z;
        boolean at = toMove(g);
        int s = g.now;
        lay(g, 0, 3, 8, 47);
        lay(g, 1);
        deal(g, s, 4, 7, 1, 5);
        String before = state(g);
        boolean refused = !g.put(s, 0, 47) && !g.put(s, 0, 45) && !g.put(s, 0, 1574) && !g.put(s, 1, 15) && !g.put(s, 2, 51) && state(g).equals(before);
        boolean took = g.put(s, 0, 51) && g.fill[0] == 4 && g.cell[0][3] == 51 && g.by[0][3] == s && g.put(s, 0, 157) && g.put(s, 1, 4) && g.fill[1] == 1 && g.put(s, 1, 75);
        ok(at && refused && took && tower(g, 0).equals("3 8 47 51 157") && tower(g, 1).equals("4 75"),
            "(1) 판에서: 첫째 줄 3 8 47, 둘째 줄이 빈 판에 숫자 4 7 1 5 를 받은 자리가 47, 45(크지 않다), 1574(두 단계), 둘째 줄 15(첫 칸은 한 자리)를 넣으면 거절되고 판이 그대로다. 51, 157, 둘째 줄 4, 75 는 가장 아래 빈칸에 들어간다: " + tower(g, 0) + " / " + tower(g, 1));

        int[] a = audit();
        ok(a[0] > 2000 && a[2] == 0 && a[4] == 0 && a[11] == 0, "(1) 봇 100판: 넣은 수 " + a[0] + "개 모두 같은 줄 앞 칸보다 크고 자릿수가 한 단계까지만 늘었다 (어긋난 수 " + a[2] + ", 판이 거절한 수 " + a[4] + ")");

        // ---- (2) the 1000 line ----
        g = game(5, Game.NORMAL, Game.NORMAL);
        at = toMove(g);
        lay(g, 0, 5, 50, 987);
        deal(g, g.now, 1, 0, 0, 0);
        boolean thousand = g.put(g.now, 0, 1000) && g.ended == 0;
        g.busy = false;
        boolean on = toMove(g) && !g.last && g.ended == 0 && g.phase == NumberTower.P_DEAL;
        deal(g, g.now, 1, 0, 0, 1);
        boolean past = g.put(g.now, 0, 1001) && g.ended == NumberTower.E_OVER && g.overRow == 0;
        g.busy = false;
        boolean voting = to(g, NumberTower.P_OPEN) && g.last;
        ok(!NumberTower.over(999) && !NumberTower.over(1000) && NumberTower.over(1001) && at && thousand && on && past && voting,
            "(2) 1000 경계: 987 다음에 딱 1000 을 넣으면 넘은 것이 아니라 다음 자리 차례로 이어지고, 그 위에 1001 을 넣으면 넘은 것이라 바로 마지막 임금을 뽑는다");
        ok(a[10] == 0 && a[12] > 0, "(2) 봇 100판: 끝난 꼴이 탑과 맞는다 — 1000 을 넘은 수가 없으면 서른 칸이 다 찼고 쌓는 쪽 승, 넘은 수가 있으면 그 줄의 마지막 한 칸뿐이고 바로 마지막 임금을 뽑았다 (마지막 임금 " + a[12] + "판, 어긋난 판 " + a[10] + ")");

        // ---- (3) the two locked up sit the lap out ----
        g = game(8, Game.NORMAL, Game.NORMAL);
        at = toMove(g);
        int la = (g.first + 3) % P, lb = (g.first + 6) % P;
        g.locked[la] = g.locked[lb] = true;
        boolean crowned = to(g, NumberTower.P_CROWN);
        int[] turns = new int[P];
        for (int r = 0; r < NumberTower.ROWS; r++) for (int c = 0; c < g.fill[r]; c++) turns[g.by[r][c]]++;
        boolean rest = turns[la] == 0 && turns[lb] == 0 && g.king != la && g.king != lb && !g.free(la) && !g.free(lb), others = true;
        for (int i = 0; i < P; i++) {
            rest &= g.vote[i] != la && g.vote[i] != lb;
            if (i != la && i != lb) others &= turns[i] == 1;
        }
        ok(at && crowned && rest && others && g.fill[0] + g.fill[1] == 7, "(3) 갇힌 둘은 쉰다: 첫 바퀴에 두 자리(" + la + ", " + lb + ")를 가둬 두면 나머지 일곱만 한 번씩 넣고(" + (g.fill[0] + g.fill[1]) + "칸), 그 둘은 임금 표를 한 표도 못 받고 임금도 아니다");
        ok(a[5] > 200 && a[3] == 0 && a[6] == 0 && a[7] == 0 && a[8] == 0 && a[9] == 0, "(3) 봇 100판: 임금 뽑기 " + a[5] + "번 내내 갇힌 자리가 넣은 수 " + a[3] + "개, 갇힌 자리나 저 자신에게 간 표 " + a[6] + "표, 갇혀 있거나 표가 가장 많지 않은 임금 " + a[7]
            + "명, 임금이 저 자신이나 방금 쉰 자리를 가둔 일 " + a[8] + "번, 가둔 뒤 쉬는 자리가 딱 둘이 아닌 바퀴 " + a[9] + "번");
        g = game(4, -1, Game.NORMAL);
        at = to(g, NumberTower.P_VOTE);
        g.locked[2] = g.locked[5] = true;
        boolean skips = true;
        for (int i = 0; i < 24; i++) {
            press(g, i % 5 == 4 ? '4' : '6');
            skips &= g.cur != 0 && g.cur != 2 && g.cur != 5;
        }
        ok(at && skips, "(3) 내 표: 임금을 고를 때 4 6 을 스물네 번 눌러도 갇힌 두 자리와 내 자리에는 서지 않는다");

        // ---- (4) the last king turns it round ----
        boolean flips = true;
        String shownPlaces = "";
        int kings = 0;
        for (int seed = 1; seed <= 12; seed++) {
            NumberTower both = lastKing(seed), one = lastKing(seed), none = lastKing(seed);
            if (both == null || one == null || none == null) continue;
            kings++;
            roles(both, both.pick[0], both.pick[1], other(both, 0));
            roles(one, one.pick[0], other(one, 0), other(one, 1));
            roles(none, none.king, other(none, 0), other(none, 1));
            finish(both);
            finish(one);
            finish(none);
            flips &= both.over && both.winner == NumberTower.BUILDERS && both.ended == NumberTower.E_FLIP && both.verdict() == NumberTower.BUILDERS;
            flips &= one.over && one.winner == NumberTower.FOES && one.ended == NumberTower.E_OVER && none.over && none.winner == NumberTower.FOES && none.ended == NumberTower.E_OVER;
            for (int i = 0; i < P; i++) flips &= both.won(i) == !both.spoiler[i] && one.won(i) == one.spoiler[i] && (both.place(i) == 1) == (both.won(i) && both.locks[i] == 0);
            if (seed == 1) shownPlaces = places(both) + " / " + places(one);
        }
        ok(kings >= 10 && flips, "(4) 마지막 임금 뒤집기: 한 줄이 1000 을 넘은 뒤 마지막 임금이 가둔 둘이 모두 방해꾼이면 쌓는 사람들이 이기고, 하나만 방해꾼이거나 둘 다 쌓는 사람이면 방해꾼들이 이긴다 (" + kings
            + "판씩. 첫 판의 등수: 뒤집힌 판 " + shownPlaces + ")");

        // ---- (5) only the digits dealt ----
        int[] hand = {3, 7, 0, 3};
        int[] all = new int[64];
        int n = NumberTower.numbers(hand, all);
        boolean made = n == 49;
        for (int i = 0; i < n; i++) made &= from(hand, all[i]);
        made &= NumberTower.makes(hand, 3) && NumberTower.makes(hand, 0) && NumberTower.makes(hand, 33) && NumberTower.makes(hand, 70) && NumberTower.makes(hand, 307) && NumberTower.makes(hand, 3703) && NumberTower.makes(hand, 7033);
        made &= !NumberTower.makes(hand, 77) && !NumberTower.makes(hand, 333) && !NumberTower.makes(hand, 8) && !NumberTower.makes(hand, 37033) && !NumberTower.makes(hand, 300);
        ok(made, "(5) 받은 숫자만 쓴다: 3 7 0 3 으로는 3, 0, 33, 70, 307, 3703, 7033 을 만들 수 있고 77(7 은 하나), 333(3 은 둘), 8, 300 은 못 만든다. 만들 수 있는 수 " + n + "개(겹친 것 포함)가 모두 그 넷에서 한 번씩만 쓴 것이다");
        g = game(3, Game.EASY, Game.EASY);
        at = toMove(g);
        s = g.now;
        lay(g, 0, 3);
        lay(g, 1, 6);
        deal(g, s, 9, 9, 2, 0);
        before = state(g);
        refused = !g.put(s, 0, 8) && !g.put(s, 0, 7) && !g.put(s, 0, 22) && !g.put(s, 1, 91) && state(g).equals(before);
        ok(at && refused && g.put(s, 0, 9) && g.put(s, 1, 29), "(5) 판에서: 9 9 2 0 을 받은 자리가 8, 7, 22(2 는 하나), 91 을 넣으면 규칙에 맞는 크기여도 거절되고 판이 그대로다. 9 와 29 는 들어간다");
        ok(a[1] == 0, "(5) 봇 100판: 넣은 수 " + a[0] + "개 모두 그 자리가 그 차례에 받은 숫자 넷에서 한 번씩만 쓴 수다 (어긋난 수 " + a[1] + "). 넣을 수 있는 수가 없어 넘긴 차례는 " + a[13] + "번이다");

        // ---- no number at all: the turn goes by; any number at all: it does not ----
        g = game(5, Game.NORMAL, Game.NORMAL);
        at = toDeal(g);
        s = g.now;
        lay(g, 0, 3, 8);
        lay(g, 1, 5);
        deal(g, s, 0, 0, 0, 0);
        PlayCheck.turn(g);
        boolean passed = g.passes == 1 && g.phase == NumberTower.P_SHOW && tower(g, 0).equals("3 8") && tower(g, 1).equals("5");
        PlayCheck.turn(g);
        at &= toDeal(g) && g.now == (s + 1) % P;
        lay(g, 0, 3, 999);
        lay(g, 1, 5, 50, 1000);
        deal(g, g.now, 1, 2, 3, 4);
        PlayCheck.turn(g);
        boolean must = g.passes == 1 && g.ended == NumberTower.E_OVER && g.fill[0] + g.fill[1] == 6;
        z = game(5, -1, Game.NORMAL);
        boolean mine = toDeal(z);
        while (mine && z.now != 0) {
            PlayCheck.turn(z);
            mine = toDeal(z);
        }
        lay(z, 0, 3, 8);
        lay(z, 1, 5);
        deal(z, 0, 0, 0, 0, 0);
        PlayCheck.turn(z);
        ok(at && passed && must && mine && z.passes == 1 && z.phase == NumberTower.P_SHOW, "    넘기기: 두 줄이 3 8 과 5 인데 0 0 0 0 을 받은 자리는 넣을 수 있는 수가 없어 차례가 넘어가고(나도 고르는 화면 없이 넘어간다) 탑은 그대로다. 두 줄이 999 와 1000 인데 1 2 3 4 를 받은 자리는 1000 을 넘는 수뿐이어도 넣어야 한다");

        // ---- the ranking ----
        g = game(7, Game.EASY, Game.EASY);
        roles(g, 1, 4, 7);
        int[] locks = {1, 0, 0, 2, 3, 0, 1, 0, 0};
        System.arraycopy(locks, 0, g.locks, 0, P);
        g.winner = NumberTower.BUILDERS;
        String builders = places(g);
        g.winner = NumberTower.FOES;
        String foes = places(g);
        ok(builders.equals("471691471") && foes.equals("714934714") && g.note(4).equals("방해꾼 갇힘3번") && g.note(0).equals("쌓는 쪽 갇힘1번") && g.score() == 8 && g.scoreText(108).equals("이김, 갇힘 1번"),
            "    순위: 이긴 쪽이 먼저이고 그 안에서는 갇힌 횟수가 적은 순이다. 방해꾼이 1 4 7 번 자리이고 갇힌 횟수가 1 0 0 2 3 0 1 0 0 일 때 쌓는 쪽이 이기면 " + builders + ", 방해꾼이 이기면 " + foes);

        // ---- the person's keys ----
        g = game(2, -1, Game.NORMAL);
        at = to(g, NumberTower.P_MINE);
        lay(g, 0, 3, 8);
        lay(g, 1, 5);
        deal(g, 0, 4, 1, 9, 0);
        type(g, "23");
        boolean typed = g.built == 19 && g.nbuilt == 2;
        type(g, "3*1");
        typed &= g.built == 14 && g.nbuilt == 2 && g.step == 0;
        type(g, "5");
        typed &= g.step == 1 && g.row == 0;
        type(g, "6");
        typed &= g.row == 1;
        type(g, "4");
        typed &= g.row == 0;
        type(g, "*");
        typed &= g.step == 0 && g.built == 14;
        type(g, "77");
        typed &= g.phase == NumberTower.P_SHOW && tower(g, 0).equals("3 8 14") && g.by[0][2] == 0;
        z = game(2, -1, Game.NORMAL);
        to(z, NumberTower.P_MINE);
        lay(z, 0, 3, 8);
        lay(z, 1, 5);
        deal(z, 0, 4, 1, 9, 0);
        type(z, "42");
        boolean zero = z.built == 0 && z.nbuilt == 1 && z.warn != null;
        type(z, "5");
        zero &= z.step == 0 && z.warn != null && z.phase == NumberTower.P_MINE;
        type(z, "*3215");
        zero &= z.built == 914 && z.step == 0 && z.warn != null;
        ok(at && typed && zero, "    내 키: 숫자 4 1 9 0 에서 2 3 으로 19, 이미 쓴 3 은 안 먹고 * 로 하나 지우고 1 을 붙여 14, 5 로 정하면 덜 오르는 첫째 줄에 서고 4 6 으로 줄을 바꾸고 * 로 돌아가고 7 은 5 와 같아서 7 7 로 들어간다(" + tower(g, 0)
            + "). 0 뒤에는 숫자가 안 붙고, 어느 줄에도 못 넣는 수(0, 두 단계 오른 914)는 5 를 눌러도 그대로다");

        // ---- clocks ----
        g = game(6, -1, Game.NORMAL);
        at = to(g, NumberTower.P_MINE);
        int want = g.least(g.hand[0]), ticks = 0, cellsBefore = g.fill[0] + g.fill[1];
        while (g.phase == NumberTower.P_MINE && ticks < 1000) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean turnOut = ticks == NumberTower.TURN_T && g.fill[0] + g.fill[1] == cellsBefore + 1 && g.cell[want / 10000][g.fill[want / 10000] - 1] == want % 10000 && g.by[want / 10000][g.fill[want / 10000] - 1] == 0;
        at &= to(g, NumberTower.P_VOTE);
        int cool = g.cur;
        boolean coolest = true;
        for (int i = 1; i < P; i++) coolest &= g.heat[cool] <= g.heat[i];
        for (ticks = 0; g.phase == NumberTower.P_VOTE && ticks < 1000; ticks++) PlayCheck.turn(g);
        boolean voteOut = ticks == NumberTower.VOTE_T && g.vote[0] == cool && coolest;
        for (int i = 1; i < P; i++) g.vote[i] = 0; // every bot's ballot for the person, behind the table's back: the person is king
        at &= to(g, NumberTower.P_LOCK) && g.king == 0;
        int hot = g.cur;
        for (ticks = 0; g.phase == NumberTower.P_LOCK && ticks < 1000; ticks++) PlayCheck.turn(g);
        boolean lockOut = ticks == 2 * NumberTower.LOCK_T && g.pick[0] == hot && g.pick[1] != hot && g.pick[1] > 0 && g.locked[g.pick[0]] && g.locked[g.pick[1]] && g.locks[hot] == 1;
        for (int i = 1; i < P; i++) lockOut &= g.heat[hot] >= g.heat[i] && (i == hot || g.heat[g.pick[1]] >= g.heat[i]);
        ok(at && turnOut && voteOut && lockOut, "    시간 초과: 내 차례 " + NumberTower.TURN_T + "틱이 지나면 넣을 수 있는 가장 덜 오르는 수(" + want % 10000 + ")가 들어가고, 표는 " + NumberTower.VOTE_T + "틱 뒤 의심이 가장 낮은 자리에, 내가 임금이면 " + NumberTower.LOCK_T
            + "틱마다 의심이 가장 높은 자리부터 둘이 갇힌다");
        g = game(9, -1, Game.NORMAL);
        to(g, NumberTower.P_VOTE);
        for (int i = 1; i < P; i++) g.vote[i] = 0;
        type(g, "65");
        at = to(g, NumberTower.P_LOCK) && g.king == 0;
        int first = g.cur;
        type(g, "7");
        int second = g.cur;
        type(g, "64");
        boolean kept = g.cur == second;
        type(g, "65");
        ok(at && kept && g.phase == NumberTower.P_LOCKED && g.pick[0] == first && g.pick[1] != first && g.pick[1] != 0 && g.locked[first] && g.locked[g.pick[1]], "    내가 임금: 4 6 으로 자리를 옮기고 5 나 7 로 두 번 가둔다. 가둔 둘은 서로 다르고 나 자신은 못 가둔다");

        int idle = 0, slow = 0, unended = 0;
        for (int seed = 1; seed <= 60; seed++) {
            g = game(seed, -1, seed % 3);
            ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (!g.over) unended++;
            if (ticks > idle) {
                idle = ticks;
                slow = seed;
            }
        }
        ok(unended == 0 && idle <= 3600, "    아무 키도 누르지 않아도 판이 끝난다: 60판(난이도 셋) 가운데 가장 긴 판이 " + idle + "틱 = " + idle / 600 + "분 " + idle % 600 / 10 + "초 (시드 " + slow + ", 3600틱 안)");

        // ---- the end is shown ----
        g = game(12, Game.NORMAL, Game.NORMAL);
        for (int i = 0; i < CAP && g.phase != NumberTower.P_REVEAL; i++) PlayCheck.turn(g);
        boolean hidden = g.shown() == 0, oneByOne = true;
        for (int i = 0; i < P; i++) hidden &= !g.table.said(i).equals("방해꾼") && !g.table.said(i).equals("쌓기");
        int open = 0;
        for (ticks = 0; !g.over && ticks < 1000; ticks++) {
            PlayCheck.turn(g);
            int now = 0;
            for (int i = 0; i < P; i++) if (g.table.said(i).equals(g.spoiler[i] ? "방해꾼" : "쌓기")) now++;
            oneByOne &= now == g.shown() && now >= open && now <= open + 1;
            open = now;
        }
        ok(hidden && oneByOne && open == P && ticks == NumberTower.REVEAL_T && ticks >= 70, "    밝히는 연출: 판이 끝나면 자리마다 한 사람씩(" + NumberTower.REVEAL_EACH + "틱마다) 방해꾼인지 쌓는 사람인지 열리고, 그 화면이 " + ticks + "틱 이어진 뒤에 결과 카드로 간다");

        // ---- information: who is a spoiler is in no builder's reckoning and on no screen until the end ----
        int steps = 0, moved = 0, apart = 0, endsApart = 0, shown = 0, judged = 0;
        String where = "";
        for (int seed = 1; seed <= 10; seed++) {
            int me = seed % 2 == 0 ? -1 : seed % 3, bots = seed / 2 % 3;
            NumberTower x = fresh(seed, me, bots, true), y = fresh(seed, me, bots, true);
            if (x.spoiler[0]) { // the person's own side is its own knowledge: a builder in both
                int to = 1;
                while (x.spoiler[to]) to++;
                x.spoiler[0] = y.spoiler[0] = false;
                x.spoiler[to] = y.spoiler[to] = true;
            }
            boolean[] was = (boolean[]) x.spoiler.clone();
            for (int i = 1, to = 1; i < P; i++) { // y's spoilers sit somewhere else, behind every seat's back
                if (!was[i]) continue;
                while (was[to] || y.spoiler[to]) to = to % (P - 1) + 1;
                y.spoiler[i] = false;
                y.spoiler[to] = true;
                moved++;
            }
            Random kx = new Random(seed * 31), ky = new Random(seed * 31);
            for (n = 0; n < CAP && !x.over && x.phase < NumberTower.P_REVEAL; n++) {
                if (!state(x).equals(state(y)) || !painted(x).equals(painted(y))) {
                    if (apart++ == 0) where = "시드 " + seed + " " + n + "째 바퀴";
                    break;
                }
                steps++;
                step(x, kx);
                step(y, ky);
            }
            if (x.phase != NumberTower.P_REVEAL || y.phase != NumberTower.P_REVEAL) apart++;
            judged += x.fill[0] + x.fill[1] + (x.lap + (x.last ? 1 : 0)) * (P + 2);
            finish(x);
            finish(y);
            if (!painted(x).equals(painted(y))) shown++; // the spoilers are on the board now
            boolean differs = false;
            for (int i = 0; i < P; i++) differs |= x.place(i) != y.place(i) || !x.note(i).equals(y.note(i));
            if (differs) endsApart++;
        }
        ok(apart == 0 && moved == 30 && shown == 10 && endsApart == 10, "정보 구조: 봇의 판단 입력과 그리기 상태에 숨은 값(누가 방해꾼인가)이 없다 — 열 판에서 모두 쌓는 사람처럼 두게 해 놓고 방해꾼 " + moved + "명을 몰래 다른 자리로 옮겨도 밝히기 전까지 " + steps
            + "바퀴 동안 탑, 의심 점수, 표, 임금, 가둔 둘(견준 판단 " + judged + "번)과 내 화면(글자와 칠)이 같고, 밝히는 화면부터 달라진다 (결과 카드가 달라진 판 " + endsApart + ")" + (apart == 0 ? "" : " — 달라진 곳: " + where));

        // ---- information: nobody else's four digits ----
        int swapped = 0, puts = 0, screens = 0;
        apart = 0;
        where = "";
        for (int seed = 1; seed <= 10; seed++) {
            int me = seed % 2 == 0 ? -1 : seed % 3, bots = seed / 2 % 3;
            NumberTower x = game(seed, me, bots), y = game(seed, me, bots);
            Random kx = new Random(seed * 17), ky = new Random(seed * 17);
            for (n = 0; n < CAP && !x.over; n++) {
                if (!state(x).equals(state(y)) || !painted(x).equals(painted(y)) || x.over != y.over) {
                    if (apart++ == 0) where = "시드 " + seed + " " + n + "째 걸음";
                    break;
                }
                screens++;
                if (x.busy && x.job == NumberTower.J_MOVE) { // a bot's number: chosen from its own digits, then put with other digits in its hand that make it too
                    int c = x.choose(x.now), d = y.choose(y.now);
                    if (c != d) apart++;
                    if (swapHand(y.hand[y.now], d % 10000)) swapped++;
                    puts++;
                    if (!x.put(x.now, c / 10000, c % 10000) || !y.put(y.now, d / 10000, d % 10000)) apart++;
                    x.busy = y.busy = false;
                } else if (x.busy) {
                    if (PlayCheck.think(x)) x.busy = false;
                    if (PlayCheck.think(y)) y.busy = false;
                } else {
                    step(x, kx);
                    step(y, ky);
                }
            }
            if (!x.over || !y.over || !state(x).equals(state(y)) || !places(x).equals(places(y))) apart++;
        }
        ok(apart == 0 && swapped > 150, "정보 구조: 남이 받은 숫자 넷은 숨은 값이다 — 열 판에서 봇이 수를 넣을 때마다 그 손을 «넣은 수는 만들 수 있는 다른 넷»으로 몰래 바꿔도(" + puts + "번 가운데 바꾼 손 " + swapped + "개) 의심 점수, 표, 임금, 가둔 둘, 결과와 내 화면 "
            + screens + "장이 끝까지 같다" + (apart == 0 ? "" : " — 달라진 곳: " + where));
        g = game(1, -1, Game.NORMAL);
        roles(g, 0, 3, 6);
        String mineShot = painted(g);
        roles(g, 2, 3, 6);
        String theirs = painted(g);
        ok(mineShot.indexOf("방해꾼 한편: 고양이, 개구리") >= 0 && mineShot.indexOf("나는 방해꾼") >= 0 && theirs.indexOf("한편") < 0 && theirs.indexOf("나는 쌓는 사람") >= 0 && theirs.indexOf("고양이, 개구리") < 0,
            "    내가 방해꾼이면 내 띠에 한편 둘(고양이, 개구리)이 뜨고, 쌓는 사람이면 누구의 편도 뜨지 않는다");

        // ---- the same seed, the same keys: the same round ----
        int same = 0;
        for (int seed = 1; seed <= 6; seed++) {
            NumberTower x = game(seed, -1, seed % 3), y = game(seed, -1, seed % 3);
            Random kx = new Random(seed * 13), ky = new Random(seed * 13);
            boolean eq = true;
            for (n = 0; n < CAP && !x.over; n++) {
                step(x, kx);
                step(y, ky);
                eq &= x.busy == y.busy;
            }
            if (eq && x.over && y.over && state(x).equals(state(y)) && places(x).equals(places(y)) && painted(x).equals(painted(y))) same++;
        }
        ok(same == 6, "    결정론: 같은 시드에 같은 키를 같은 틱에 넣은 두 판이 끝까지 같다 (" + same + "/6)");

        // ---- the key list ----
        String list = keyList(), file = keyFile();
        int listTicks = 0, latest = 0, soonest = CAP, notOver = 0, heard = 0;
        String[] parts = list.split(" ");
        for (int i = 0; i < parts.length; i++) listTicks += (int) Math.round(Double.parseDouble(parts[i].substring(parts[i].indexOf(':') + 1)) * 10);
        for (int seed = 1; seed <= 40; seed++) {
            int end = playList(game(seed, -1, Game.NORMAL), list);
            if (end == -2) heard++;
            else if (end < 0) notOver++;
            else {
                latest = Math.max(latest, end);
                soonest = Math.min(soonest, end);
            }
        }
        ok((file == null || file.equals(list)) && notOver == 0 && heard == 0 && latest + 30 <= listTicks && listTicks <= 3600, "    키 목록(keys/g70-number-tower.keys 의 둘째 줄부터 " + parts.length + "걸음, " + listTicks
            + "틱)을 틱으로 옮겨 40판에 넣으면 예외 없이 모두 끝난다: 가장 이른 판 " + soonest + "틱, 가장 늦은 판 " + latest + "틱. 결과 카드가 듣는 키(5, 왼쪽 소프트키)는 한 번도 없다" + (file == null || file.equals(list) ? "" : " — 파일과 다르다"));

        // ---- the bots ----
        String line = series(Game.HARD, Game.NORMAL);
        ok(line.equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED[0]), "    봇 100판이 빌드마다 같다: " + line);
        String normal = series(Game.NORMAL, Game.NORMAL), easy = series(Game.EASY, Game.EASY), hard = series(Game.HARD, Game.HARD), low = series(Game.NORMAL, Game.HARD);
        ok(normal.equals(PINNED[1]), "    " + normal);
        ok(easy.equals(PINNED[2]), "    " + easy);
        ok(hard.equals(PINNED[3]), "    " + hard);
        ok(low.equals(PINNED[4]), "    " + low);
        int[] h = run(Game.HARD, Game.NORMAL), m = run(Game.NORMAL, Game.NORMAL);
        int bb = side(Game.NORMAL, Game.NORMAL), hb = side(Game.HARD, Game.NORMAL), bh = side(Game.NORMAL, Game.HARD), hh = side(Game.HARD, Game.HARD), he = side(Game.HARD, Game.EASY), be = side(Game.NORMAL, Game.EASY);
        String strength = "방해꾼 셋이 보통일 때 쌓는 여섯이 어려움이면 쌓는 쪽 승 " + hb + "판, 보통이면 " + bb + "판(방해꾼이 쉬움이면 " + he + "판 대 " + be + "판). 쌓는 여섯이 보통일 때 방해꾼 셋이 어려움이면 방해꾼 승 " + (100 - bh) + "판, 보통이면 " + (100 - bb)
            + "판. 둘 다 어려움이면 쌓는 쪽 승 " + hh + "판. 한 자리만 어려움이면 그 자리 평균 " + avg(h[5]) + "등, 보통이면 " + avg(m[5]) + "등";
        ok(strength.equals(PINNED[5]) && hb > bb && he > be && bh < bb, "    난이도의 몫(같은 시드 100판): 어려움은 편 단위로 뚜렷이 세다 — " + strength + " (등수는 편의 승패가 먼저라, 아홉 가운데 한 자리만 바꾼 차이는 100판의 흔들림 안이고 더 좋지 않다)");
        int sides = 0;
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) {
            int[] v = run(lvl, lvl);
            if (v[0] + v[1] >= 10 && v[0] + v[1] <= 90) sides++;
        }
        ok(sides == 3, "    한 편이 열에 아홉 넘게 이기는 난이도가 없다 (쉬움, 보통, 어려움끼리 100판씩 쌓는 쪽 승이 모두 10판에서 90판 사이)");
        if (bad > 0) System.exit(1);
    }

    static final String[] PINNED = {
        "어려움 하나와 보통 여덟 100판: 쌓는 쪽 승 77판(서른 칸을 채운 판 51, 마지막 임금이 뒤집은 판 26), 방해꾼 승 23판. 1000 을 넘긴 49판 가운데 쌓는 사람이 넘긴 판 23. 평균 28.89칸 2.95바퀴 551틱(가장 긴 판 592틱), 첫 자리 평균 4.15등 이긴 판 58",
        "보통 하나와 보통 여덟 100판: 쌓는 쪽 승 77판(서른 칸을 채운 판 48, 마지막 임금이 뒤집은 판 29), 방해꾼 승 23판. 1000 을 넘긴 52판 가운데 쌓는 사람이 넘긴 판 28. 평균 29.20칸 2.98바퀴 557틱(가장 긴 판 592틱), 첫 자리 평균 3.92등 이긴 판 64",
        "쉬움 하나와 쉬움 여덟 100판: 쌓는 쪽 승 26판(서른 칸을 채운 판 1, 마지막 임금이 뒤집은 판 25), 방해꾼 승 74판. 1000 을 넘긴 99판 가운데 쌓는 사람이 넘긴 판 71. 평균 19.69칸 1.97바퀴 433틱(가장 긴 판 592틱), 첫 자리 평균 4.15등 이긴 판 45",
        "어려움 하나와 어려움 여덟 100판: 쌓는 쪽 승 41판(서른 칸을 채운 판 37, 마지막 임금이 뒤집은 판 4), 방해꾼 승 59판. 1000 을 넘긴 63판 가운데 쌓는 사람이 넘긴 판 5. 평균 26.26칸 2.69바퀴 518틱(가장 긴 판 655틱), 첫 자리 평균 4.25등 이긴 판 48",
        "보통 하나와 어려움 여덟 100판: 쌓는 쪽 승 54판(서른 칸을 채운 판 46, 마지막 임금이 뒤집은 판 8), 방해꾼 승 46판. 1000 을 넘긴 54판 가운데 쌓는 사람이 넘긴 판 10. 평균 27.35칸 2.84바퀴 532틱(가장 긴 판 592틱), 첫 자리 평균 4.87등 이긴 판 41",
        "방해꾼 셋이 보통일 때 쌓는 여섯이 어려움이면 쌓는 쪽 승 87판, 보통이면 77판(방해꾼이 쉬움이면 79판 대 66판). 쌓는 여섯이 보통일 때 방해꾼 셋이 어려움이면 방해꾼 승 43판, 보통이면 23판. 둘 다 어려움이면 쌓는 쪽 승 41판. 한 자리만 어려움이면 그 자리 평균 4.15등, 보통이면 3.92등",
    };
}
