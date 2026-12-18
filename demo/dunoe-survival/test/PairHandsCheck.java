/*
 * 짝꿍 족보 (G79): the rules the plan lists, checked on the game itself, what a seat can and cannot know, the
 * words written for it, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class PairHandsCheck {
    static int bad;
    static final int P = PairHands.P, PAIRS = PairHands.PAIRS, TOP = PairHands.TOP, MARBLES = PairHands.MARBLES, ROUNDS = PairHands.ROUNDS, SLOTS = PairHands.SLOTS, CAP = 200000;
    static final int SIT = PairHands.P_SIT, DEAL = PairHands.P_DEAL, PUZ = PairHands.P_PUZ, LAY = PairHands.P_LAY, LAID = PairHands.P_LAID, BET = PairHands.P_BET, OPEN = PairHands.P_OPEN, SHOW = PairHands.P_SHOW;
    static final int IN = PairHands.S_IN, FOLDED = PairHands.S_FOLD;
    static final String KEY_FILE = "keys/g79-pair-hands.keys";

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** Seat 0 at {@code me} (-1 = the person), every other seat at {@code others}. */
    static PairHands game(long seed, int me, int others) {
        PairHands g = new PairHands();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** The first pair (seats 0 and 4) at {@code mine}, the other three pairs at {@code others}. */
    static PairHands pairs(long seed, int mine, int others) {
        PairHands g = new PairHands();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i % PAIRS == 0 ? mine : others;
        g.start(seed, b);
        return g;
    }

    /** One tick, with whatever bot job stands before it done first: what a loop turn of the hub comes to. */
    static void tick(PairHands g) {
        if (g.busy) PlayCheck.turn(g);
        if (!g.over) PlayCheck.turn(g);
    }

    /** A key: a digit, * or #, or S for the left soft key. */
    static void press(PairHands g, char c) {
        if (g.busy) PlayCheck.turn(g);
        if (c == 'S') PlayCheck.key(g, 0, Game.SOFT);
        else PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    static void type(PairHands g, String keys) {
        for (int i = 0; i < keys.length(); i++) press(g, keys.charAt(i));
    }

    static boolean toEnd(PairHands g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    static boolean myBet(PairHands g) {
        return g.bot[0] < 0 && g.phase == BET && !g.solving() && g.turnPair() == 0;
    }

    /** One loop turn of a game the person plays by a fixed hand: # at the 족보 자리 (넘기기 or 맞추기), nothing at the balance, and from round seven the other table every other round. */
    static void hand(PairHands g) {
        if (g.busy) {
            PlayCheck.turn(g);
        } else if (g.phase == SIT) {
            if (g.round % 2 == 0) press(g, '6');
            press(g, '5');
        } else if (myBet(g)) {
            press(g, '#');
        } else {
            PlayCheck.turn(g);
        }
    }

    /**
     * A game the person plays by that hand, stopped at the first moment from round {@code from} on that is of {@code kind}:
     * 0 the person's say at the 족보 자리, 1 a bot's say while the person sits there, 2 a race the person sits out, 3 a card just
     * laid while the person sits at the 족보 자리, 4 a race the person is in, 5 the table being picked, 6 a card just laid while
     * the person sits at the 문제 자리. Null if the game ended first.
     */
    static PairHands at(long seed, int lvl, int kind, int from) {
        PairHands g = game(seed, -1, lvl);
        for (int n = 0; n < CAP && !g.over; n++) {
            boolean there = !g.busy && g.round >= from;
            if (there && (kind == 0 && myBet(g) || kind == 1 && g.phase == BET && !g.solving() && g.turnPair() != 0 || kind == 2 && g.phase == PUZ && !g.solving()
                || kind == 3 && g.phase == LAID && !g.solving() || kind == 4 && g.phase == PUZ && g.solving() || kind == 5 && g.phase == SIT || kind == 6 && g.phase == LAID && g.solving())) return g;
            hand(g);
        }
        return null;
    }

    /** A game the person plays by hand(), stopped as the {@code nth} race the person sits out opens: the problem is on the table and nobody has answered. Null if the game ended first. */
    static PairHands atRace(long seed, int lvl, int nth) {
        PairHands g = game(seed, -1, lvl);
        int was = -1, seen = 0;
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == PUZ && was != PUZ && !g.solving() && seen++ == nth) return g;
            if (!g.busy) was = g.phase;
            hand(g);
        }
        return null;
    }

    /** Every word the game has made so far, on screen now or not: the rumours kept, the line under the board, each seat's line on the strip. */
    static String words(PairHands g) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < g.table.rumours(); i++) s.append(g.table.rumour(i)).append('|');
        s.append(g.says).append('|');
        for (int seat = 0; seat < P; seat++) s.append(g.table.said(seat)).append('|');
        return s.toString();
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(PairHands g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** What the game has come to, as text. */
    static String state(PairHands g) {
        StringBuffer s = new StringBuffer();
        s.append(g.round).append('/').append(g.phase).append('/').append(g.which).append('/').append(g.lead).append('/').append(g.turn).append('/').append(g.pot).append('/').append(g.stake).append('/').append(g.winner).append('/').append(g.solver).append('/')
            .append(g.puzT).append('/').append(g.need).append('/').append(g.cur).append(',').append(g.mask).append(',').append(g.sel).append(',').append(g.amt).append(',').append(g.sit).append(',').append(g.why).append(' ').append(g.open[0]).append(',').append(g.open[1])
            .append(' ').append(g.laidBy[0]).append(',').append(g.laidBy[1]).append(' ');
        for (int i = 0; i < SLOTS; i++) s.append(g.weigh[i]);
        for (int p = 0; p < PAIRS; p++) s.append(' ').append(g.marb[p]).append('|').append(g.at[p]).append('|').append(g.st[p]).append('|').append(g.paid[p]).append('|').append(g.put[p]).append('|').append(g.card[p]).append('|').append(g.shown[p]).append('|')
            .append(g.solveAt[p]).append('|').append(g.wrong[p]).append('|').append(g.outOf[p]);
        return s.toString();
    }

    static int total(PairHands g) {
        int t = g.pot;
        for (int p = 0; p < PAIRS; p++) t += g.marb[p];
        return t;
    }

    static int in(PairHands g) {
        int n = 0;
        for (int p = 0; p < PAIRS; p++) if (g.st[p] == IN) n++;
        return n;
    }

    /** Every way to put weights on the balance, tried one by one: how many of exactly n level it. */
    static int brute(int[] w, int n) {
        int c = 0;
        for (int m = 1; m < 1 << SLOTS; m++) {
            int k = 0, l = 0, r = 0;
            for (int i = 0; i < SLOTS; i++) {
                if ((m >> i & 1) == 0) continue;
                k++;
                if (i < SLOTS / 2) l += w[i];
                else r += w[i];
            }
            if (k == n && l == r) c++;
        }
        return c;
    }

    /** An answer to the problem on the table (the lowest in bits), or -1. */
    static int answer(PairHands g) {
        for (int m = 1; m < 1 << SLOTS; m++) if (PairHands.solves(g.weigh, g.need, m)) return m;
        return -1;
    }

    /** The person puts the weights of {@code mask} on the balance, walking right from where the cursor is. */
    static void put(PairHands g, int mask) {
        for (int i = 0; i < SLOTS; i++) {
            if ((mask >> g.cur & 1) != 0 && (g.mask >> g.cur & 1) == 0) press(g, '5');
            press(g, '6');
        }
    }

    /**
     * Behind the back of the 족보 자리, everything it is not to know made up: the cards of the pairs other than {@code keep}
     * (-1 = of every pair), who laid each card, and when each bot at the balance will answer and whether rightly. Returns how
     * many numbers were changed.
     */
    static int hide(PairHands g, int keep) {
        int turned = 0;
        for (int p = 0; p < PAIRS; p++) {
            if (p != keep) {
                g.card[p] = (g.card[p] + 2 + p) % TOP + 1;
                turned++;
            }
            g.solveAt[p] = g.solveAt[p] == 0 ? 0 : 1 + (g.solveAt[p] * 7 + p) % 300;
            g.wrong[p] = !g.wrong[p];
            turned += 2;
        }
        for (int k = 0; k < 2; k++) {
            g.laidBy[k] = (g.laidBy[k] + 2) % PAIRS;
            turned++;
        }
        return turned;
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '#', '*', '0', '9', '1', '3', '7', 'S', '6'};

    /** One loop turn with, one time in three, a key from KEYS. */
    static void step(PairHands g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.over) press(g, c);
        if (!g.over) tick(g);
    }

    // ---- 100 games of bots ----
    /** {첫 편 1등, 등수 합, 첫 편 구슬 합, 끝까지 간 판 수 합, 구슬이 떨어져 끝난 판, 틱 합, 안 끝난 판, 카드를 열지 않고 끝난 손, 손 수, 뽑은 카드}. */
    static int[] run(int mine, int others) {
        int[] v = new int[10];
        for (int seed = 1; seed <= 100; seed++) {
            PairHands g = pairs(seed, mine, others);
            int ticks = 0, was = -1;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
                if (g.phase == SHOW && was != SHOW) {
                    v[8]++;
                    if (g.open[1] == 0 || in(g) == 1) v[7]++;
                }
                if (g.phase == LAID && was != LAID && g.laidBy[g.which] < 0) v[9]++;
                was = g.phase;
            }
            if (!g.over) {
                v[6]++;
                continue;
            }
            boolean bust = false;
            for (int p = 0; p < PAIRS; p++) bust |= g.marb[p] == 0;
            if (g.place(0) == 1) v[0]++;
            v[1] += g.place(0);
            v[2] += g.marb[0];
            v[3] += g.round + 1;
            if (bust) v[4]++;
            v[5] += ticks;
        }
        return v;
    }

    /** One pair at {@code lvl} among three 보통 pairs, at every pair's place in turn, 100 games a place: {등수 합, 구슬 합, 1등} of that pair over the 400 games. */
    static int[] around(int lvl) {
        int[] v = new int[3];
        for (int at = 0; at < PAIRS; at++) for (int seed = 1; seed <= 100; seed++) {
            PairHands g = new PairHands();
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i % PAIRS == at ? lvl : Game.NORMAL;
            g.start(seed, b);
            toEnd(g);
            v[0] += g.place(at);
            v[1] += g.marb[at];
            if (g.place(at) == 1) v[2]++;
        }
        return v;
    }

    static String who(int mine, int others) {
        return mine == others ? Hub.LEVELS[mine] + " 네 편" : Hub.LEVELS[mine] + " 한 편과 " + Hub.LEVELS[others] + " 세 편";
    }

    static String series(int mine, int others) {
        int[] v = run(mine, others);
        return who(mine, others) + " 100판: 첫 편 1등 " + v[0] + "번, 평균 " + avg(v[1]) + "등, 구슬 평균 " + avg(v[2]) + "개, 한 판 평균 " + avg(v[3]) + "라운드, 구슬이 떨어져 끝난 판 " + v[4] + ", 손 " + v[8] + "번 가운데 카드를 안 열고 끝난 손 " + v[7] + ", 아무도 못 풀어 뽑은 카드 "
            + v[9] + ", 판 길이 " + v[5] / 100 + "틱" + (v[6] > 0 ? ", 안 끝난 판 " + v[6] : "");
    }

    // ---- the key list ----
    static final int CYCLES = 220;

    /** The key list after its first line (which goes from the logo to the round), as tokens: the copy this check keeps. */
    static String[] listKept() {
        StringBuffer b = new StringBuffer();
        b.append("WAIT:2 STAR:1.2 STAR:0.6 NUM0:1.2 NUM0:0.6 ");
        for (int i = 0; i < 4; i++) b.append("NUM8:0.5 NUM6:0.5 NUM5:1 ");
        for (int i = 0; i < CYCLES; i++) b.append("NUM6:0.4 NUM2:0.4 HASH:0.8 ");
        for (int i = 0; i < 3; i++) b.append("WAIT:3 ");
        return b.toString().trim().split(" ");
    }

    /** The same from the file, wherever the build was started from; null if the file is not to be found from here. */
    static String[] listOnDisk() {
        String[] at = {KEY_FILE, "demo/dunoe-survival/" + KEY_FILE};
        for (int i = 0; i < at.length; i++) {
            if (!new File(at[i]).isFile()) continue;
            try {
                BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(at[i]), "UTF-8"));
                StringBuffer b = new StringBuffer();
                boolean first = true;
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    if (line.startsWith("#") || line.trim().length() == 0) continue;
                    if (!first) b.append(line.trim()).append(' ');
                    first = false;
                }
                in.close();
                return b.toString().trim().split(" +");
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    /** Plays the list on a game of {@code seed}: every key, then a tick for each tenth of a second after it. {the tick it ended on (-1: it did not), the tick of the last 5, rounds the person sat at the balance, answers the person handed in, the rounds played, the tick round three began}. */
    static int[] playList(String[] list, long seed, int lvl) {
        PairHands g = game(seed, -1, lvl);
        int ticks = 0, ended = -1, lastFive = 0, sat = 0, answers = 0, seenRound = -1, third = -1;
        for (int i = 0; i < 20; i++, ticks++) tick(g); // the two seconds after the 5 that started the round
        for (int i = 0; i < list.length; i++) {
            String[] k = list[i].split(":");
            if (!g.over && !k[0].equals("WAIT")) {
                char c = k[0].equals("STAR") ? '*' : k[0].equals("HASH") ? '#' : k[0].charAt(3);
                if (c == '5') lastFive = ticks;
                boolean mine = c == '#' && g.phase == PUZ && g.solving() && !g.outOf[0] && PairHands.bits(g.mask) == g.need;
                press(g, c);
                if (mine) answers++;
            }
            for (int t = Math.round(Float.parseFloat(k[1]) * 10); t > 0; t--, ticks++) {
                if (g.over) {
                    if (ended < 0) ended = ticks;
                    continue;
                }
                tick(g);
                if (g.phase == DEAL && g.round != seenRound) {
                    seenRound = g.round;
                    if (g.solving()) sat++;
                    if (g.round == 2) third = ticks;
                }
            }
        }
        return new int[] {g.over ? (ended < 0 ? ticks : ended) : -1, lastFive, sat, answers, g.round + 1, third};
    }

    public static void main(String[] args) {
        // ---- (1) the balance: the checker and the problems ----
        int[] w = {3, 4, 2, 7, 7, 5, 1, 9};
        boolean checker = PairHands.solves(w, 3, 0x13) // 3 + 4 against 7
            && !PairHands.solves(w, 3, 0x23) // 3 + 4 against 5: two apart
            && !PairHands.solves(w, 3, 0x18) && PairHands.solves(w, 2, 0x18) // 7 against 7 is level, with two weights and not three
            && PairHands.solves(w, 4, 0x87) && !PairHands.solves(w, 3, 0x87) // 3 + 4 + 2 against 9: four weights
            && !PairHands.solves(w, 3, 0x07) && !PairHands.solves(w, 3, 0) && !PairHands.solves(w, 1, 0x01) && PairHands.arm(w, 0x87, 0) == 9 && PairHands.arm(w, 0x87, 1) == 9 && PairHands.arm(w, 0x23, 1) == 5;
        Random rr = new Random(7);
        int boards = 0, countsApart = 0, solvesApart = 0;
        for (int i = 0; i < 300; i++, boards++) {
            int[] ww = new int[SLOTS];
            for (int k = 0; k < SLOTS; k++) ww[k] = 1 + rr.nextInt(9);
            for (int n = 1; n <= 5; n++) {
                if (PairHands.count(ww, n) != brute(ww, n)) countsApart++;
                int c = 0;
                for (int m = 0; m < 1 << SLOTS; m++) if (PairHands.solves(ww, n, m)) c++;
                if (c != brute(ww, n)) solvesApart++;
            }
        }
        int problems = 0, unfit = 0;
        int[] byCount = new int[6], byNeed = new int[5];
        for (int seed = 1; seed <= 100; seed++) {
            PairHands g = game(seed, seed % 3, (seed + 1) % 3);
            int was = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase == PUZ && was != PUZ) {
                    int c = brute(g.weigh, g.need);
                    problems++;
                    if (c < 1 || c > 5 || g.need < 3 || g.need > 4) unfit++;
                    else {
                        byCount[c]++;
                        byNeed[g.need]++;
                    }
                    for (int i = 0; i < SLOTS; i++) if (g.weigh[i] < 1 || g.weigh[i] > 9) unfit++;
                }
                was = g.phase;
            }
        }
        PairHands g = at(11, Game.EASY, 4, 3);
        boolean mineRace = g != null && g.solving() && g.round == 3;
        int ans = answer(g), needed = g.need;
        put(g, ans & ans - 1); // one weight short
        press(g, 'S');
        boolean short1 = g.phase == PUZ && !g.outOf[0] && g.why == 1 && painted(g).indexOf("추를 " + needed + "개 올려야 해요") >= 0;
        put(g, ans);
        boolean full = g.mask == ans && PairHands.bits(g.mask) == needed;
        int spare = 0;
        while ((ans >> spare & 1) != 0) spare++;
        while (g.cur != spare) press(g, '6');
        press(g, '5'); // one weight too many: not put
        boolean over1 = g.mask == ans && g.why == 2 && painted(g).indexOf("추는 " + needed + "개까지예요") >= 0;
        press(g, '8');
        press(g, '2'); // 8 takes nothing off an empty place, 2 puts nothing on when the weights are all out
        over1 &= g.mask == ans;
        press(g, 'S');
        boolean right = g.phase == LAY && g.solver == 0 && !g.outOf[0];
        g = at(11, Game.EASY, 4, 3);
        int wrongMask = -1;
        for (int m = 1; m < 1 << SLOTS && wrongMask < 0; m++) if (PairHands.bits(m) == g.need && !PairHands.solves(g.weigh, g.need, m)) wrongMask = m;
        put(g, wrongMask);
        press(g, '#');
        boolean out = g.phase == PUZ && g.outOf[0] && g.solver < 0 && painted(g).indexOf("틀려서 이번 문제는 쉬어요") >= 0 && g.soft() == null;
        int maskWas = g.mask;
        type(g, "565S#");
        out &= g.mask == maskWas && g.phase == PUZ; // out of the problem: the balance is no longer the person's
        ok(checker && countsApart == 0 && solvesApart == 0 && boards == 300 && unfit == 0 && problems > 1500 && byNeed[3] > 300 && byNeed[4] > 300 && mineRace && short1 && full && over1 && right && out,
            "(1) 저울 문제 검증기: 올린 추가 딱 n개이고 두 팔의 무게가 같을 때만 맞다 — 3 + 4 와 7 은 맞고 3 + 4 와 5 는 틀리며, 7 과 7 은 추 둘짜리 문제에서만 맞고(셋짜리에서는 틀림), 3 + 4 + 2 와 9 는 넷짜리에서만 맞다. 한쪽 팔에만 올린 것과 아무것도 안 올린 것은 틀리다. 무작위 판 " + boards
                + "개에서 답의 수가 256가지를 하나씩 해 본 수와 같다(다른 판 " + countsApart + "). 봇 100판이 낸 문제 " + problems + "개는 모두 답이 1 ~ 5가지이고(답 수별 " + byCount[1] + " " + byCount[2] + " " + byCount[3] + " " + byCount[4] + " " + byCount[5] + ") 추는 셋(" + byNeed[3] + ")이나 넷(" + byNeed[4]
                + ")이다. 내가 추를 하나 덜 올리고 내면 받지 않고(틀린 것이 아니다), 하나 더는 올라가지 않으며, 맞게 올리고 내면 내가 카드를 고르고, 틀리게 올리고 내면 그 문제에서 빠진다");

        // ---- (2) whoever solves it first picks the card ----
        int races = 0, drawn = 0, notFirst = 0, laidApart = 0, partnerCards = 0, normalLays = 0;
        for (int seed = 1; seed <= 100; seed++) {
            g = game(seed, seed % 3, (seed + 1) % 3);
            int was = -1, expect = -2;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase == PUZ && was != PUZ) { // the race opens: who answers rightly first, by the drawn ticks; level, the one nearer the lead
                    expect = -1;
                    for (int k = 0; k < PAIRS; k++) {
                        int p = (g.lead + k) % PAIRS;
                        if (!g.wrong[p] && (expect < 0 || g.solveAt[p] < g.solveAt[expect])) expect = p;
                    }
                    if (expect >= 0 && g.solveAt[expect] > PairHands.PUZ_T) expect = -1;
                    races++;
                }
                if (g.phase == LAY && was != LAY && g.solver != expect) notFirst++;
                if (g.phase == LAID && was != LAID) {
                    int by = g.laidBy[g.which];
                    if (by != expect || g.open[g.which] < 1 || g.open[g.which] > TOP) laidApart++;
                    if (by < 0) drawn++;
                    else if (g.bot[g.puzSeat(by)] == Game.NORMAL) {
                        normalLays++;
                        if (g.open[g.which] == g.card[by]) partnerCards++;
                    }
                }
                was = g.phase;
            }
        }
        g = at(11, Game.HARD, 4, 3);
        int first = CAP;
        for (int p = 1; p < PAIRS; p++) if (!g.wrong[p]) first = Math.min(first, g.solveAt[p]);
        put(g, answer(g));
        press(g, 'S');
        boolean ahead = g.phase == LAY && g.solver == 0 && g.puzT < first && painted(g).indexOf("깔 카드를 숫자키로 골라요") >= 0 && painted(g).indexOf("내가 먼저 풀었어요") >= 0;
        int cardWas = g.which;
        press(g, '*'); // not a card
        ahead &= g.phase == LAY;
        press(g, '0'); // 0 is the ten
        ahead &= g.phase == LAID && g.open[cardWas] == TOP && g.laidBy[cardWas] == 0;
        g = at(11, Game.HARD, 4, 3);
        put(g, answer(g));
        press(g, 'S');
        press(g, '7');
        ahead &= g.open[g.which] == 7 && g.laidBy[g.which] == 0;
        g = at(11, Game.HARD, 4, 3);
        put(g, answer(g));
        press(g, 'S');
        int partner = g.card[0];
        while (g.phase == LAY) PlayCheck.turn(g);
        ahead &= g.open[g.which] == partner && g.laidBy[g.which] == 0; // out of time: the partner's own number
        g = at(11, Game.HARD, 4, 3);
        while (g.phase == PUZ) PlayCheck.turn(g); // the person does nothing: a bot is first
        boolean behind = g.solver != 0 && (g.phase == LAY || g.phase == LAID);
        while (g.phase == LAY) PlayCheck.turn(g);
        behind &= g.laidBy[g.which] == g.solver && g.solver > 0;
        int openWas = g.open[g.which];
        type(g, "37");
        behind &= g.open[g.which] == openWas;
        g = game(3, Game.NORMAL, Game.NORMAL);
        while (g.phase != PUZ) PlayCheck.turn(g);
        for (int p = 0; p < PAIRS; p++) g.wrong[p] = true; // every bot will answer wrongly: nobody picks
        while (g.phase == PUZ) PlayCheck.turn(g);
        boolean nobody = g.phase == LAID && g.laidBy[0] == -1 && g.solver == -1 && g.open[0] >= 1 && g.open[0] <= TOP && g.table.rumour(g.table.rumours() - 1).equals("첫째 카드로 " + g.open[0] + "번이 깔렸어요");
        ok(notFirst == 0 && laidApart == 0 && races > 1500 && nobody && partnerCards == normalLays && normalLays > 100 && ahead && behind,
            "(2) 먼저 푼 사람이 깔 카드를 고른다: 봇 100판의 문제 " + races + "개마다, 틀리지 않는 봇 가운데 가장 이른 틱에 답하는 자리(같은 틱이면 선에 가까운 자리)가 카드를 깔았다 (다른 문제 " + (notFirst + laidApart) + ", 아무도 못 풀어 뽑은 카드 " + drawn + "장 — 넷이 다 틀리면 카드는 시드에서 뽑고 깐 편은 없다). 보통 봇이 깐 " + normalLays
                + "장은 모두 제 짝의 카드 수다. 내가 봇보다 먼저 맞히면 내가 숫자키로 고르고(0 은 10, 시간이 다 되면 짝의 카드 수), 가만히 있으면 먼저 푼 봇이 깔고 내 숫자키는 듣지 않는다");

        // ---- (3) hands: the table of 이마 족보 ----
        int triples = 0, runs = 0, pairsN = 0, kindsApart = 0;
        for (int a = 1; a <= TOP; a++) for (int b = 1; b <= TOP; b++) for (int own = 1; own <= TOP; own++) {
            int k = PairHands.kind(a, b, own);
            if (k != ForeheadHands.kind(a, b, own) || PairHands.strength(a, b, own) != ForeheadHands.strength(a, b, own)) kindsApart++;
            if (k == PairHands.TRIPLE) triples++;
            else if (k == PairHands.RUN) runs++;
            else if (k == PairHands.PAIR) pairsN++;
        }
        boolean hands = PairHands.kind(7, 7, 7) == PairHands.TRIPLE && PairHands.kind(9, 1, 10) == PairHands.RUN && PairHands.kind(1, 2, 10) == PairHands.RUN && PairHands.kind(1, 3, 10) == PairHands.NONE
            && PairHands.kind(4, 9, 4) == PairHands.PAIR && PairHands.kind(4, 4, 9) == PairHands.NONE && PairHands.strength(3, 4, 5) > PairHands.strength(10, 2, 10) && PairHands.strength(2, 2, 2) > PairHands.strength(8, 9, 10)
            && PairHands.strength(5, 9, 9) > PairHands.strength(5, 9, 5) && PairHands.strength(6, 3, 6) > PairHands.strength(1, 4, 10);
        boolean pick = PairHands.best(new int[] {5, 9, 2, 7}, new int[] {IN, IN, IN, IN}, 5, 9) == 1 && PairHands.best(new int[] {5, 9, 2, 7}, new int[] {IN, FOLDED, IN, IN}, 5, 9) == 0
            && PairHands.best(new int[] {5, 9, 2, 7}, new int[] {IN, IN, IN, IN}, 6, 8) == 3 && PairHands.best(new int[] {5, 9, 2, 7}, new int[] {FOLDED, FOLDED, FOLDED, FOLDED}, 6, 8) == -1;
        int showdowns = 0, wrongWinner = 0, level = 0;
        for (int seed = 1; seed <= 100; seed++) {
            g = game(seed, seed % 3, (seed + 2) % 3);
            int was = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase == SHOW && was == OPEN) {
                    showdowns++;
                    int best = -1, n = 0;
                    for (int p = 0; p < PAIRS; p++) if (g.st[p] == IN && (best < 0 || ForeheadHands.strength(g.open[0], g.open[1], g.card[p]) > ForeheadHands.strength(g.open[0], g.open[1], g.card[best]))) best = p;
                    for (int p = 0; p < PAIRS; p++) if (g.st[p] == IN && ForeheadHands.strength(g.open[0], g.open[1], g.card[p]) == ForeheadHands.strength(g.open[0], g.open[1], g.card[best])) n++;
                    if (best != g.winner) wrongWinner++;
                    if (n > 1) level++;
                }
                was = g.phase;
            }
        }
        ok(kindsApart == 0 && triples == 10 && runs == 60 && pairsN == 180 && hands && pick && showdowns > 300 && wrongWinner == 0 && level == 0,
            "(3) 족보 비교: 깔린 두 장과 내 카드 1000가지 모두 이마 족보의 표와 같다(셋 같음 " + triples + ", 이어짐 " + runs + ", 둘 같음 " + pairsN + "가지 — 깔린 두 장이 내 카드와 같으면 셋 같음, 9 10 1 과 10 1 2 는 이어짐, 깔린 둘만 같은 것은 없음). 이어짐이 둘 같음을, 셋 같음이 이어짐을 이기고 같은 족보는 내 카드가 큰 쪽이다. 봇 100판의 카드를 연 손 "
                + showdowns + "번에서 판돈을 얻은 편이 그 표로 가장 높은 편이다(다른 손 " + wrongWinner + ", 비긴 손 " + level + " — 네 카드가 서로 달라 비기지 않는다)");

        // ---- (4) what the 족보 자리 does not know ----
        int says = 0, saysApart = 0, changed = 0, moments = 0, endsApart = 0, played = 0;
        for (int seed = 1; seed <= 24; seed++) {
            int lvl = seed % 3, stop = 2 + seed * 7 % 40;
            PairHands a = pairs(seed, lvl, lvl), b = pairs(seed, lvl, lvl), c = pairs(seed, lvl, lvl);
            int bets = 0;
            for (int n = 0; n < CAP && !a.over; n++) { // on to the stop-th say of the game, a bot about to speak
                if (!a.busy && a.phase == BET && ++bets >= stop) break;
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                PlayCheck.turn(c);
            }
            if (a.over) continue;
            moments++;
            int p = a.turnPair();
            changed += hide(b, p);
            for (int r = 0; r < 1000; r++, says++) if (a.sayOf(p, r) != b.sayOf(p, r)) saysApart++;
            String endA = state(pairsEnd(a));
            for (int q = 0; q < PAIRS; q++) if (q != p) c.card[q] = (c.card[q] + 2 + q) % TOP + 1; // the other cards alone, and the game played out
            played++;
            if (!endA.equals(state(pairsEnd(c)))) endsApart++;
        }
        boolean handed = PairHands.judge(Game.HARD, 7, 7, 0, 0, 20, 5) == PairHands.judge(Game.HARD, 7, 7, 0, 0, 3, 5);
        ok(saysApart == 0 && moments >= 20 && changed >= 180 && endsApart * 3 >= played && handed,
            "(4) 족보 자리의 봇 입력에 «누가 골랐나»가 없다: 봇이 말할 차례 " + moments + "곳에서, 다른 세 편의 카드와 두 카드를 누가 깔았는지와 문제 자리 봇들이 언제 답하고 맞히는지를 바꿔 넣어도(바꾼 수 " + changed + "개) 그 봇의 말이 같다 (견준 말 " + says + "개, 달라진 말 " + saysApart
                + "). 봇이 받는 것은 제 카드, 깔린 카드, 이번 걸기, 제 편 구슬뿐이다. 다른 편의 카드만 바꾼 판을 끝까지 두면 끝은 달라진다 (" + endsApart + "/" + played + ")");

        // ---- (5) the marbles are all there, always ----
        int steps = 0, lost = 0, games = 0;
        for (int seed = 1; seed <= 100; seed++, games++) {
            g = game(seed, seed % 3, (seed + 1) % 3);
            while (!g.over) {
                PlayCheck.turn(g);
                steps++;
                if (total(g) != PAIRS * MARBLES) lost++;
                for (int p = 0; p < PAIRS; p++) if (g.marb[p] < 0) lost++;
            }
            if (g.pot != 0) lost++;
        }
        for (int seed = 1; seed <= 12; seed++, games++) {
            g = game(seed, -1, seed % 3);
            Random keys = new Random(seed * 31);
            for (int n = 0; n < 6000 && !g.over; n++, steps++) {
                step(g, keys);
                if (total(g) != PAIRS * MARBLES) lost++;
            }
        }
        ok(lost == 0 && steps > 100000, "(5) 구슬 보존: 네 편의 구슬과 판돈을 더하면 언제나 " + PAIRS * MARBLES + "개다 — 봇 100판과 내 자리에 키를 눈 감고 넣은 12판의 " + steps + "걸음마다 세었다(어긋난 걸음 " + lost + "). 판이 끝나면 판돈은 0 이고 구슬이 0 아래로 내려간 편은 없다");

        // ---- the betting: one stake a card, three marbles at the most ----
        g = game(4, Game.EASY, Game.EASY);
        while (g.phase != BET || g.busy) PlayCheck.turn(g);
        for (int p = 0; p < PAIRS; p++) { // the hand as dealt, nobody has spoken
            g.st[p] = IN;
            g.put[p] = 0;
        }
        g.stake = 0;
        g.turn = 0;
        int p0 = g.turnPair(), p1 = (p0 + 1) % PAIRS, p2 = (p0 + 2) % PAIRS, p3 = (p0 + 3) % PAIRS, potWas = g.pot;
        g.say(p0, PairHands.PASS);
        boolean bet = g.stake == 0 && g.turnPair() == p1 && g.pot == potWas;
        g.marb[p1] = 9;
        g.say(p1, PairHands.STAKE + 4 * 4); // four asked: three is the most
        bet &= g.stake == 3 && g.marb[p1] == 6 && g.put[p1] == 3 && g.pot == potWas + 3 && g.turnPair() == p2;
        g.marb[p2] = 2;
        g.say(p2, PairHands.STAKE + 4 * 2); // a stake is named: nobody raises, the answer is 맞추기, and two marbles are all it has
        bet &= g.stake == 3 && g.marb[p2] == 0 && g.put[p2] == 2 && g.st[p2] == IN && g.turnPair() == p3;
        g.say(p3, PairHands.FOLD);
        bet &= g.st[p3] == FOLDED && g.turnPair() == p0 && g.turn == PAIRS; // back to the one who passed before the stake
        int mineWas = g.marb[p0];
        g.say(p0, PairHands.CALL);
        bet &= g.marb[p0] == mineWas - 3 && g.put[p0] == 3 && g.busy && g.which == 1; // everyone has spoken: on to the second card's problem
        g = game(4, Game.EASY, Game.EASY);
        while (g.phase != BET || g.busy) PlayCheck.turn(g);
        for (int p = 0; p < PAIRS; p++) {
            g.st[p] = IN;
            g.put[p] = 0;
        }
        g.stake = 0;
        g.turn = 0;
        p0 = g.turnPair();
        g.marb[p0] = 3;
        g.say(p0, PairHands.STAKE + 4 * 3); // three with three marbles: all of them, and it is still in
        boolean edge = g.stake == 3 && g.marb[p0] == 0 && g.st[p0] == IN;
        int potNow = g.pot;
        g.say(g.turnPair(), PairHands.FOLD);
        g.say(g.turnPair(), PairHands.FOLD);
        boolean second = g.open[1] == 0 && g.phase == BET;
        g.say(g.turnPair(), PairHands.FOLD);
        edge &= second && g.phase == SHOW && g.winner == p0 && g.marb[p0] == potNow && g.pot == 0 && g.open[1] == 0 && !g.shown[p0] && g.says.indexOf("혼자 남아") >= 0;
        g = game(4, Game.EASY, Game.EASY);
        while (g.phase != BET || g.busy) PlayCheck.turn(g);
        g.stake = 0;
        g.turn = 0;
        p0 = g.turnPair();
        g.marb[p0] = 2;
        g.say(p0, PairHands.STAKE + 4 * 3); // three with two marbles: two
        edge &= g.stake == 2 && g.marb[p0] == 0;
        g = game(4, Game.EASY, Game.EASY);
        while (g.phase != BET || g.busy) PlayCheck.turn(g);
        g.stake = 0;
        g.turn = 0;
        p0 = g.turnPair();
        g.say(p0, PairHands.FOLD); // nothing to fold to: 넘기기
        edge &= g.st[p0] == IN && g.stake == 0;
        ok(bet && edge, "걸기: 카드 한 장에 걸기는 하나다 — 넘긴 뒤 다음 자리가 넷을 걸려 해도 셋까지이고(셋은 받고 넷은 셋이 된다), 그 뒤 자리는 더 걸 수 없어 맞추며 구슬이 둘뿐이면 둘만 내고 남는다. 접으면 빠지고, 걸기 전에 넘긴 자리가 마지막에 맞추거나 접는다. 구슬 셋으로 셋을 걸면 구슬이 0 이어도 남고, 둘로 셋을 걸면 둘이 된다. "
            + "다른 세 편이 접으면 둘째 카드를 깔지 않고 카드를 안 연 채 판돈을 얻는다. 걸린 것이 없을 때 접기는 넘기기다");

        // ---- the end: a pair without marbles, or ten rounds ----
        g = game(6, Game.EASY, Game.EASY);
        while (g.phase != SHOW) PlayCheck.turn(g);
        int loser = g.winner == 0 ? 1 : 0;
        g.marb[g.winner] += g.marb[loser] - 1; // one marble left
        g.marb[loser] = 1;
        while (g.phase == SHOW) PlayCheck.turn(g);
        boolean goesOn = !g.over && g.round == 1;
        g = game(6, Game.EASY, Game.EASY);
        while (g.phase != SHOW) PlayCheck.turn(g);
        loser = g.winner == 0 ? 1 : 0;
        g.marb[g.winner] += g.marb[loser]; // none left
        g.marb[loser] = 0;
        while (g.phase == SHOW && !g.over) PlayCheck.turn(g);
        boolean ends = g.over && g.round == 0 && g.place(loser) == 7 && g.place(loser + PAIRS) == 7 && g.place(g.winner) == 1 && g.place(g.winner + PAIRS) == 1;
        g = game(6, Game.EASY, Game.EASY);
        g.marb[0] = 30;
        g.marb[1] = 30;
        g.marb[2] = 12;
        g.marb[3] = 8;
        String places = "";
        for (int s = 0; s < P; s++) places += (s == 0 ? "" : " ") + g.place(s);
        int fullGames = 0, tenRounds = 0;
        for (int seed = 1; seed <= 100; seed++) {
            PairHands b = game(seed, Game.NORMAL, Game.NORMAL);
            toEnd(b);
            boolean bust = false;
            for (int p = 0; p < PAIRS; p++) bust |= b.marb[p] == 0;
            if (!bust) {
                fullGames++;
                if (b.round == ROUNDS - 1) tenRounds++;
            }
        }
        ok(goesOn && ends && places.equals("1 1 5 7 1 1 5 7") && g.note(2).equals("구슬 12개") && g.note(6).equals("구슬 12개") && g.score() == 30 && g.scoreText(30).equals("구슬 30개") && fullGames > 50 && tenRounds == fullGames,
            "끝: 구슬이 하나 남은 편이 있으면 다음 라운드로 가고, 0 이 된 편이 나오면 그 라운드에서 끝난다(그 편의 두 자리가 꼴찌). 등수는 편의 구슬 순이고 한 편의 두 자리는 같은 등수다 — 구슬 30 30 12 8 이면 여덟 자리가 " + places + ". 보통 봇 100판 가운데 구슬이 안 떨어진 " + fullGames + "판은 모두 열 라운드를 했다");

        // ---- who sits where ----
        boolean byRound = true, asked = false;
        int satHand = 0, satPuzzle = 0;
        g = game(15, -1, Game.NORMAL);
        int seenRound = -1;
        for (int n = 0; n < CAP && !g.over; n++) {
            if (g.phase == DEAL && g.round != seenRound) {
                seenRound = g.round;
                for (int p = 0; p < PAIRS && g.round < 6; p++) byRound &= g.at[p] == (g.round < 3 ? 0 : 1);
                if (g.round >= 6) {
                    for (int p = 1; p < PAIRS; p++) {
                        if (g.at[p] == 0) satHand++;
                        else satPuzzle++;
                    }
                }
            }
            if (g.phase == SIT && !asked) {
                asked = g.round == 6 && g.sit == 1 && painted(g).indexOf("일곱째 판부터는 자리를 골라요") >= 0;
                press(g, '6');
                asked &= g.sit == 0;
                press(g, '4');
                asked &= g.sit == 1;
                press(g, '6');
                press(g, '5');
                asked &= g.phase == DEAL && g.at[0] == 0 && !g.solving();
                continue;
            }
            if (g.phase == SIT && g.round == 7) { // left alone: the table of the round before
                int was = g.at[0];
                while (g.phase == SIT) PlayCheck.turn(g);
                byRound &= g.at[0] == was;
                continue;
            }
            hand(g);
        }
        int sixth = 0;
        for (int seed = 1; seed <= 40; seed++) { // bots at every seat: the same table for rounds one to six, their own pick after
            PairHands b = game(seed, Game.NORMAL, Game.NORMAL);
            int seen2 = -1;
            while (!b.over) {
                PlayCheck.turn(b);
                if (b.phase != DEAL || b.round == seen2) continue;
                seen2 = b.round;
                for (int p = 0; p < PAIRS && b.round < 6; p++) byRound &= b.at[p] == (b.round < 3 ? 0 : 1);
                if (b.round == 5) sixth++;
                if (b.round >= 6 && b.at[0] == 0) satHand++;
                else if (b.round >= 6) satPuzzle++;
            }
        }
        ok(byRound && asked && satHand > 20 && satPuzzle > 20 && sixth > 20,
            "자리: 첫 세 라운드는 족보 자리, 넷째부터 여섯째까지는 문제 자리이고(봇 편들도 같다), 일곱째부터는 내가 고른다 — 4 6 으로 고르고 5 로 정하며 가만히 두면 앞 라운드의 자리다. 봇 편들은 일곱째부터 저마다 고른다 (족보 자리 " + satHand + "번, 문제 자리 " + satPuzzle + "번)");

        // ---- what is hidden: the person's screen ----
        int screens = 0, apartScreens = 0, hidden = 0, spots = 0, shownApart = 0, seenAtBalance = 0, balanceSpots = 0, faceSpots = 0;
        for (int seed = 1; seed <= 6; seed++) for (int kind = 0; kind < 7; kind++) for (int from = 0; from < ROUNDS; from += 3) {
            PairHands a = at(seed, seed % 3, kind, from), b = at(seed, seed % 3, kind, from);
            if (a == null || b == null) continue;
            spots++;
            boolean solving = a.solving() && a.phase != SIT;
            hidden += hide(b, solving ? -2 : 0); // at the balance the four cards are the person's to see: they stay
            if (solving) {
                for (int p = 0; p < PAIRS; p++) b.card[p] = a.card[p];
                balanceSpots++;
                PairHands c = at(seed, seed % 3, kind, from);
                c.card[1] = c.card[1] % TOP + 1;
                if (!painted(a).equals(painted(c))) seenAtBalance++;
            }
            if (!painted(a).equals(painted(b))) apartScreens++;
            screens++;
            String keys = "**00642#"; // the score board and the rumours up and down, the choice moved about, a say
            for (int k = 0; k < keys.length(); k++, screens++) {
                press(a, keys.charAt(k));
                press(b, keys.charAt(k));
                if (!painted(a).equals(painted(b))) apartScreens++;
            }
            if (solving || kind == 5) continue; // while the table is being picked no card is dealt
            faceSpots++;
            PairHands c = at(seed, seed % 3, kind, from), d = at(seed, seed % 3, kind, from);
            for (int p = 1; p < PAIRS; p++) d.card[p] = (d.card[p] + 2 + p) % TOP + 1;
            for (int p = 0; p < PAIRS; p++) c.shown[p] = d.shown[p] = true; // the cards are turned up in both: now they are on screen
            if (!painted(c).equals(painted(d))) shownApart++;
        }
        ok(apartScreens == 0 && screens >= 500 && spots >= 80 && hidden > 800 && shownApart == faceSpots && faceSpots >= 40 && seenAtBalance == balanceSpots && balanceSpots >= 20,
            "정보 구조: 족보 자리에 앉은 내 화면에 남의 카드와 누가 깔았는지가 없다. 다른 세 편의 카드, 두 카드를 깐 편, 문제 자리 봇들이 답할 틱과 맞고 틀림을 바꿔 넣어도(바꾼 수 " + hidden + "개) 내 차례, 봇의 차례, 문제를 푸는 동안, 카드가 깔린 화면, 자리 고르기, 점수판과 소문을 여닫은 화면이 글자와 칠까지 같다 (화면 " + screens
                + "장, 어긋난 화면 " + apartScreens + "장). 문제 자리에 앉았을 때도 봇이 답할 틱과 깐 편은 화면에 없다(그 " + balanceSpots + "곳에서는 네 카드가 규칙대로 보인다 — 한 장을 바꾸면 화면이 달라진다 " + seenAtBalance + "/" + balanceSpots + "). 족보 자리에서는 카드를 열어야 달라진다 (" + shownApart + "/" + faceSpots + ")");

        // ---- what is hidden, from the moment it is made: who laid a card ----
        // A word made from a hidden number (a rumour, the line under the board) does not change when the number is changed
        // afterwards, so the line above cannot see one. Here the same card is laid by hand in five games of one seed, by each
        // of the four pairs and by nobody, and the five are played on with the same keys until the hand is over.
        int laysBy = 0, laidShots = 0, laidOff = 0, wordsApart = 0, byApart = 0, cardsLaid = 0;
        for (int seed = 1; seed <= 9; seed++) for (int nth = 0; nth < 6; nth++) {
            PairHands[] five = new PairHands[PAIRS + 1];
            for (int k = 0; k <= PAIRS; k++) five[k] = atRace(seed, seed % 3, nth);
            if (five[0] == null) continue;
            laysBy++;
            int v = 1 + (seed * 3 + nth) % TOP, card = five[0].which;
            cardsLaid |= 1 << card;
            for (int k = 0; k <= PAIRS; k++) {
                five[k].lay(k - 1, v); // the first by nobody (drawn), then by pair 0, 1, 2, 3
                if (five[k].laidBy[card] != k - 1) byApart++;
            }
            String keys = "0*"; // every rumour up, then the score board
            for (int n = 0; n < 3000 && !five[1].over && five[1].laidBy[card] == 0; n++) { // until the next deal clears who laid it
                for (int k = 0; k <= PAIRS; k++) {
                    if (n % 9 == 4 || n % 9 == 5) press(five[k], keys.charAt(n / 9 % 2)); // a board up for a step, and down again
                    else hand(five[k]);
                }
                String shot = painted(five[0]), said = words(five[0]);
                for (int k = 1; k <= PAIRS; k++, laidShots++) {
                    if (!painted(five[k]).equals(shot)) laidOff++;
                    if (!words(five[k]).equals(said)) wordsApart++;
                }
            }
        }
        ok(laidOff == 0 && wordsApart == 0 && byApart == 0 && laysBy >= 30 && laidShots >= 20000 && cardsLaid == 3,
            "정보 구조(깔리는 때부터): 깐 편에서 만든 글이 없다 — 같은 시드의 다섯 판에서 같은 카드를 한 판은 뽑아서, 네 판은 네 편이 저마다 깔게 하고(깐 편만 다르다) 같은 키로 그 손이 끝날 때까지 두어도, 걸음마다 내 화면(소문과 점수판을 올린 화면까지)과 그동안 생긴 글 전부(소문 열두 줄, 판 아래 한 줄, 자리 띠 여덟 줄)가 다섯 판에서 같다 (카드를 깐 곳 "
                + laysBy + "곳, 견준 화면 " + laidShots + "장, 어긋난 화면 " + laidOff + "장, 어긋난 글 " + wordsApart + "번)");

        // ---- what is hidden: who is out of the problem ----
        int outSpots = 0, outShots = 0, outApart = 0, outSays = 0, outSaysApart = 0, ownSeen = 0, ownSpots = 0, othersApart = 0;
        for (int seed = 1; seed <= 9; seed++) for (int nth = 0; nth < 6; nth++) {
            PairHands a = atRace(seed, seed % 3, nth), b = atRace(seed, seed % 3, nth);
            if (a == null) continue;
            outSpots++;
            for (int t = 0; t < 4 + seed; t++) { // a few ticks into the race: nobody has laid a card yet
                if (a.phase != PUZ) break;
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            for (int p = 0; p < PAIRS; p++) b.outOf[p] = !b.outOf[p];
            String keys = "x0*0*"; // as it stands, then the rumours and the score board up and down
            for (int k = 0; k < keys.length(); k++, outShots++) {
                if (k > 0) {
                    press(a, keys.charAt(k));
                    press(b, keys.charAt(k));
                }
                if (!painted(a).equals(painted(b))) outApart++;
            }
        }
        for (int seed = 1; seed <= 12; seed++) { // a bot about to speak at the 족보 자리: its say with every pair's «out of the problem» turned over
            PairHands a = at(seed, seed % 3, 1, seed % 3), b = at(seed, seed % 3, 1, seed % 3);
            if (a == null) continue;
            for (int p = 0; p < PAIRS; p++) b.outOf[p] = !b.outOf[p];
            for (int r = 0; r < 1000; r++, outSays++) if (a.sayOf(a.turnPair(), r) != b.sayOf(b.turnPair(), r)) outSaysApart++;
        }
        for (int seed = 1; seed <= 9; seed++) for (int from = 3; from < ROUNDS; from += 3) { // at the balance: the person's own is on screen, the other three are not
            PairHands a = at(seed, seed % 3, 4, from), b = at(seed, seed % 3, 4, from), c = at(seed, seed % 3, 4, from);
            if (a == null) continue;
            ownSpots++;
            for (int p = 1; p < PAIRS; p++) b.outOf[p] = !b.outOf[p];
            if (!painted(a).equals(painted(b))) othersApart++;
            c.outOf[0] = !c.outOf[0];
            if (!painted(a).equals(painted(c))) ownSeen++;
        }
        ok(outApart == 0 && outSaysApart == 0 && othersApart == 0 && outSpots >= 30 && outShots >= 150 && outSays >= 8000 && ownSeen == ownSpots && ownSpots >= 10,
            "정보 구조(문제에서 빠진 편): 누가 틀려서 빠졌는지는 족보 자리의 화면에도 봇의 말에도 없다 — 내가 족보 자리에 앉아 문제를 기다리는 " + outSpots + "곳에서 네 편의 «빠짐»을 모두 뒤집어도 화면이 글자와 칠까지 같고(소문과 점수판을 여닫은 화면까지 " + outShots
                + "장, 어긋난 화면 " + outApart + "장), 봇이 말할 차례에 뒤집어도 그 말이 같다(견준 말 " + outSays + "개, 달라진 말 " + outSaysApart + "). 문제 자리에 앉았을 때 화면에 있는 것은 내 것뿐이다: 다른 세 편의 것을 뒤집으면 그대로이고(어긋난 화면 " + othersApart
                + "장) 내 것을 뒤집으면 달라진다 (" + ownSeen + "/" + ownSpots + ")");

        // ---- the showdown opens one card after another ----
        g = null;
        for (int seed = 1; seed <= 40 && g == null; seed++) {
            PairHands b = game(seed, -1, Game.NORMAL);
            for (int n = 0; n < CAP && !b.over && b.round == 0 && b.phase != OPEN; n++) hand(b);
            if (b.phase == OPEN && in(b) >= 3) g = b;
        }
        boolean opening = g != null;
        int inWas = opening ? in(g) : 0, openedCards = 0, lastOpen = -1, gaps = 0;
        String orderSeen = "";
        for (int t = 0; opening && g.phase == OPEN && t < 200; t++) {
            int n = 0;
            for (int p = 0; p < PAIRS; p++) if (g.shown[p]) n++;
            if (n > openedCards) {
                if (lastOpen >= 0 && t - lastOpen != PairHands.OPEN_T) gaps++;
                lastOpen = t;
                openedCards = n;
                orderSeen += g.turnPair();
            }
            opening &= g.winner < 0 && g.pot > 0;
            PlayCheck.turn(g);
        }
        opening = opening && g.phase == SHOW && openedCards == inWas && gaps == 0 && g.winner >= 0 && g.shown[g.winner] && g.pot == 0 && g.says.indexOf("으로 구슬") >= 0;
        ok(opening, "공개 연출: 걸기가 끝나면 남은 " + inWas + "편의 카드가 선부터 " + PairHands.OPEN_T + "틱마다 한 장씩 열리고(연 순서 " + orderSeen + "), 다 열린 뒤에야 가장 높은 족보가 판돈을 얻는다. 접은 편의 카드는 열리지 않는다");

        // ---- the race when nobody is watching ----
        int fullMin = CAP, quickMax = 0;
        for (int seed = 1; seed <= 30; seed++) {
            PairHands a = at(seed, Game.NORMAL, 4, 3), b = at(seed, Game.NORMAL, 2, 0);
            for (int p = 1; p < PAIRS && a != null; p++) fullMin = Math.min(fullMin, a.solveAt[p]);
            for (int p = 0; p < PAIRS && b != null; p++) quickMax = Math.max(quickMax, b.solveAt[p]);
        }
        ok(fullMin >= PairHands.SOLVE_LO[Game.NORMAL] && quickMax <= PairHands.SOLVE_HI[Game.NORMAL] / PairHands.QUICK && quickMax > 0,
            "문제 풀이 시간: 내가 문제 자리에 앉은 라운드의 보통 봇은 " + PairHands.SOLVE_LO[Game.NORMAL] + " ~ " + PairHands.SOLVE_HI[Game.NORMAL] + "틱에 답하고(가장 이른 답 " + fullMin + "틱), 내가 족보 자리에서 기다리는 라운드는 순서 그대로 " + PairHands.QUICK + "배 빨리 답한다(가장 늦은 답 "
                + quickMax + "틱)");

        // ---- the words written for it ----
        String[][] help = new PairHands().help();
        boolean words = true;
        int lines = 0;
        Graphics measure = new Graphics();
        for (int p = 0; p < help.length; p++) for (int l = 0; l < help[p].length; l++, lines++) {
            String s = help[p][l];
            measure.drawString(s, 0, 0, 0);
            words &= s.indexOf('-') < 0 && s.indexOf('—') < 0 && s.indexOf('–') < 0 && s.indexOf('·') < 0 && ((int[]) measure.texts.get(measure.texts.size() - 1)[1])[2] <= 212;
        }
        String[] strip = {"족보", "문제", "걸기 3", "맞춤", "접음", "넘김", "10번"};
        for (int i = 0; i < strip.length; i++) {
            measure.drawString(strip[i], 0, 0, 0);
            words &= ((int[]) measure.texts.get(measure.texts.size() - 1)[1])[2] <= Table.widest();
        }
        ok(words && help.length == 6 && new PairHands().helpArt(new Graphics(), 2, 120, 100) > 0, "도움말 " + help.length + "쪽 " + lines + "줄에 대시와 가운뎃점이 없고 줄마다 212px 안이며(그림은 셋째 쪽), 자리 띠에 싣는 글 일곱 가지가 모두 「123가나」 폭 안이다");

        // ---- clocks ----
        int longest = 0, shortest = CAP;
        boolean ended = true;
        for (int seed = 1; seed <= 30; seed++) {
            g = game(seed, -1, seed % 3);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (g.busy) PlayCheck.turn(g);
                PlayCheck.turn(g);
                ticks++;
            }
            ended &= g.over && total(g) == PAIRS * MARBLES;
            longest = Math.max(longest, ticks);
            shortest = Math.min(shortest, ticks);
        }
        int cardT = PairHands.PUZ_T + PairHands.LAY_T + PairHands.LAID_T + PairHands.BET_T + 2 * (PAIRS - 1) * PairHands.BOT_T;
        int bound = ROUNDS * (PairHands.SIT_T + PairHands.DEAL_T + 2 * cardT + PAIRS * PairHands.OPEN_T + PairHands.OPEN_T + PairHands.SHOW_T);
        ok(ended && longest <= bound && bound <= 15000, "시간 초과: 아무 키도 누르지 않아도 판이 끝난다 — 걸 차례는 넘기거나 맞추고, 문제는 봇이 풀고, 자리는 앞 라운드 그대로다. 서른 판(세 수준)이 " + shortest + " ~ " + longest + "틱 (가장 긴 판 " + longest / 600 + "분 " + longest % 600 / 10
            + "초)이고 상한은 " + bound + "틱이다");

        // ---- the same seed and the same keys ----
        int same = 0;
        for (int seed = 1; seed <= 6; seed++) {
            PairHands a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < 4000 && !a.over; n++) {
                step(a, ka);
                step(b, kb);
            }
            if (state(a).equals(state(b)) && painted(a).equals(painted(b))) same++;
        }
        PairHands one = game(21, Game.HARD, Game.NORMAL), two = game(21, Game.HARD, Game.NORMAL);
        toEnd(one);
        toEnd(two);
        ok(same == 6 && state(one).equals(state(two)), "결정론: 같은 시드의 봇 판 둘이 끝까지 같고, 같은 시드에 같은 키를 눈 감고 4000걸음 넣은 두 판도 끝까지 같다 (카드, 문제, 구슬, 화면 — " + same + "/6, 예외 0)");

        // ---- the key list, as ticks ----
        String[] kept = listKept(), disk = listOnDisk();
        boolean sameList = disk == null || java.util.Arrays.equals(kept, disk);
        int listTicks = 20, earliest = CAP, latest = 0, done = 0, lastFive = 0, earlyThird = CAP, satSum = 0, answered = 0, roundsSum = 0;
        for (int i = 0; i < kept.length; i++) listTicks += Math.round(Float.parseFloat(kept[i].split(":")[1]) * 10);
        for (int seed = 1; seed <= 20; seed++) {
            int[] v = playList(kept, seed, Game.NORMAL);
            if (v[0] >= 0) done++;
            earliest = Math.min(earliest, v[0]);
            latest = Math.max(latest, v[0]);
            lastFive = Math.max(lastFive, v[1]);
            satSum += v[2];
            answered += v[3];
            roundsSum += v[4];
            if (v[5] >= 0) earlyThird = Math.min(earlyThird, v[5]);
        }
        ok(sameList && done == 20 && lastFive < earlyThird && latest + 60 <= listTicks && satSum >= 60 && answered >= 20,
            "키 목록(" + KEY_FILE + (disk == null ? " — 여기서는 파일을 못 찾아 시험 안의 사본으로" : " — 파일과 시험 안의 사본이 같다") + ")을 틱으로 옮겨 스무 판에 넣으면 모두 끝나고 예외가 없다: 마지막 5 는 " + lastFive / 10 + "초이고 셋째 라운드는 빨라도 " + earlyThird / 10
                + "초에 시작한다(두 라운드로는 구슬이 떨어지지 않는다). 그 뒤로는 6 2 # 만 눌러 족보 자리에서는 넘기거나 맞추고 문제 자리에서는 추를 올려 답을 낸다 (문제 자리에 앉은 라운드 " + satSum + ", 낸 답 " + answered + "번, 라운드 합 " + roundsSum + "). 판이 끝나는 때 " + earliest / 10 + " ~ " + latest / 10
                + "초, 목록 길이 " + (listTicks + 80) / 10 + "초 (첫 줄 10초 포함)");

        // ---- the bots ----
        String[] lines2 = {series(Game.EASY, Game.EASY), series(Game.NORMAL, Game.NORMAL), series(Game.HARD, Game.HARD), series(Game.HARD, Game.NORMAL), series(Game.NORMAL, Game.EASY), series(Game.EASY, Game.NORMAL)};
        ok(lines2[3].equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < lines2.length; i++) ok(lines2[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + lines2[i]);
        int[] h = around(Game.HARD), n = around(Game.NORMAL), e = around(Game.EASY);
        String levels = "수준 (보통 세 편 사이의 한 편, 그 편을 네 자리에 돌려 가며 자리마다 100판씩 400판): 평균 등수 어려움 " + avg((h[0] + 2) / 4) + " < 보통 " + avg((n[0] + 2) / 4) + " < 쉬움 " + avg((e[0] + 2) / 4) + ", 구슬 평균 " + avg((h[1] + 2) / 4) + "개, "
            + avg((n[1] + 2) / 4) + "개, " + avg((e[1] + 2) / 4) + "개, 1등 " + h[2] + "번, " + n[2] + "번, " + e[2] + "번";
        ok(levels.equals(LEVELS) && h[0] < n[0] && n[0] < e[0] && h[1] > n[1] && n[1] > e[1],
            "    " + levels + " — 어려움은 깔린 카드가 제 수와 같으면 짝이 깐 것으로, 다른 한 장은 남의 수로 읽어 이길 손에만 걸고, 문제 자리에서는 열 장을 다 대어 보고 깐다. 보통은 제 족보만 보고 걸고 짝의 수를 깔며, 쉬움은 동전을 던진다");
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    /** The game played out; itself, for the state at the end. */
    static PairHands pairsEnd(PairHands g) {
        toEnd(g);
        return g;
    }

    static final String[] PINNED = {
        "쉬움 네 편 100판: 첫 편 1등 31번, 평균 3.88등, 구슬 평균 20.11개, 한 판 평균 10.00라운드, 구슬이 떨어져 끝난 판 0, 손 1000번 가운데 카드를 안 열고 끝난 손 336, 아무도 못 풀어 뽑은 카드 4, 판 길이 2455틱",
        "보통 네 편 100판: 첫 편 1등 27번, 평균 3.94등, 구슬 평균 19.75개, 한 판 평균 10.00라운드, 구슬이 떨어져 끝난 판 0, 손 1000번 가운데 카드를 안 열고 끝난 손 736, 아무도 못 풀어 뽑은 카드 0, 판 길이 1902틱",
        "어려움 네 편 100판: 첫 편 1등 23번, 평균 4.08등, 구슬 평균 19.86개, 한 판 평균 9.92라운드, 구슬이 떨어져 끝난 판 10, 손 992번 가운데 카드를 안 열고 끝난 손 829, 아무도 못 풀어 뽑은 카드 0, 판 길이 1661틱",
        "어려움 한 편과 보통 세 편 100판: 첫 편 1등 100번, 평균 1.00등, 구슬 평균 49.39개, 한 판 평균 10.00라운드, 구슬이 떨어져 끝난 판 1, 손 1000번 가운데 카드를 안 열고 끝난 손 925, 아무도 못 풀어 뽑은 카드 0, 판 길이 1567틱",
        "보통 한 편과 쉬움 세 편 100판: 첫 편 1등 100번, 평균 1.00등, 구슬 평균 61.13개, 한 판 평균 9.73라운드, 구슬이 떨어져 끝난 판 42, 손 973번 가운데 카드를 안 열고 끝난 손 446, 아무도 못 풀어 뽑은 카드 1, 판 길이 2110틱",
        "쉬움 한 편과 보통 세 편 100판: 첫 편 1등 0번, 평균 6.74등, 구슬 평균 5.01개, 한 판 평균 9.84라운드, 구슬이 떨어져 끝난 판 19, 손 984번 가운데 카드를 안 열고 끝난 손 630, 아무도 못 풀어 뽑은 카드 2, 판 길이 1935틱",
    };
    static final String LEVELS = "수준 (보통 세 편 사이의 한 편, 그 편을 네 자리에 돌려 가며 자리마다 100판씩 400판): 평균 등수 어려움 1.01 < 보통 3.91 < 쉬움 6.83, 구슬 평균 48.89개, 20.00개, 4.57개, 1등 398번, 103번, 0번";
}
