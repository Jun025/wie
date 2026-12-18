/*
 * 반반 가르기 (G78): the rules the plan lists, checked on the game itself, what a seat can and cannot know, the
 * words written for it, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class HalfSplitCheck {
    static int bad;
    static final int P = HalfSplit.P, GUESTS = HalfSplit.GUESTS, TRAITS = HalfSplit.TRAITS, EACH = HalfSplit.EACH, N = HalfSplit.SENTENCES, CAP = 200000;
    static final int PLAIN = HalfSplit.PLAIN, AND = HalfSplit.AND, OR = HalfSplit.OR, NOT = HalfSplit.NOT;
    static final int ASK = HalfSplit.P_ASK, GAP = HalfSplit.P_GAP, MINE = HalfSplit.P_MINE, SAID = HalfSplit.P_SAID, OPEN = HalfSplit.P_OPEN;
    static final String KEY_FILE = "keys/g78-half-split.keys";

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static HalfSplit game(long seed, int me, int others) {
        HalfSplit g = new HalfSplit();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** One tick, with whatever bot job stands before it done first: what a loop turn of the hub comes to. */
    static void tick(HalfSplit g) {
        if (g.busy) PlayCheck.turn(g);
        if (!g.over) PlayCheck.turn(g);
    }

    static void press(HalfSplit g, char c) {
        if (g.busy) PlayCheck.turn(g);
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** On to {@code phase} with no bot job open. False if the round ended first. */
    static boolean to(HalfSplit g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (g.busy) PlayCheck.turn(g);
            if (g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return false;
    }

    static boolean toEnd(HalfSplit g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** A round of bots whose table is laid by hand, before any question: trait by trait the guests who say yes, a bit a guest (the rest of the twelve nobody). */
    static HalfSplit laid(int lvl, int[] table) {
        HalfSplit g = game(3, lvl, lvl);
        g.busy = false; // a round laid by hand is played by hand: the bots' questions that were about to be asked are dropped
        for (int a = 0; a < TRAITS; a++) g.yes[a] = a < table.length ? table[a] : 0;
        return g;
    }

    /** The guests 0 ~ 9 in {@code m}, a digit a guest. */
    static String row(int m) {
        String s = "";
        for (int j = 0; j < GUESTS; j++) s += m >> j & 1;
        return s;
    }

    /** What each guest says to a sentence, asked one by one. */
    static String answers(HalfSplit g, int id) {
        String s = "";
        for (int j = 0; j < GUESTS; j++) s += g.says(j, id) ? 1 : 0;
        return s;
    }

    static int total(HalfSplit g) {
        return g.said[0] + g.said[1] + g.said[2];
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(HalfSplit g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** How many cells of the table a painting fills: a yes is a disc of GOOD, a no a bar of BAD. {the yeses, the noes}. */
    static int[] cells(HalfSplit g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        int[] n = new int[2];
        for (int[] f : gr.fills) {
            if (f[0] == 1 && f[1] == Ui.GOOD && f[4] == 9 && f[5] == 9) n[0]++;
            if (f[0] == 0 && f[1] == Ui.BAD && f[4] == 9 && f[5] == 3) n[1]++;
        }
        return n;
    }

    static int marks(HalfSplit g) {
        return cells(g)[0] + cells(g)[1];
    }

    /** Who put which sentence, and what it came to. */
    static String results(HalfSplit g) {
        StringBuffer s = new StringBuffer();
        for (int x = 0; x < P; x++) {
            s.append(g.pts[x]).append('|');
            for (int i = 0; i < EACH; i++) s.append(g.sent[x][i]).append('=').append(g.got[x][i]).append(',');
            s.append(' ');
        }
        return s.toString();
    }

    static String sentences(HalfSplit g) {
        StringBuffer s = new StringBuffer();
        for (int x = 0; x < P; x++) for (int i = 0; i < EACH; i++) s.append(g.sent[x][i]).append(',');
        return s.toString();
    }

    /** What the round has come to, as text: the table, what each seat knows, the sentences and the person's choice. */
    static String state(HalfSplit g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.turnNo).append('/').append(g.lead).append('/').append(g.last).append('/').append(g.ca).append(',').append(g.cg).append(',').append(g.cc).append(',').append(g.cb).append(',').append(g.step).append(g.log).append(' ');
        for (int a = 0; a < TRAITS; a++) s.append(g.yes[a]).append(',');
        for (int x = 0; x < P; x++) {
            s.append(' ').append(g.asked[x]).append('|');
            for (int a = 0; a < TRAITS; a++) s.append(g.seen[x][a]).append('.').append(g.ans[x][a]).append('.').append(g.cnt[x][a]).append(',');
        }
        return s.append(' ').append(results(g)).toString();
    }

    static String places(HalfSplit g) {
        return g.place(0) + " " + g.place(1) + " " + g.place(2);
    }

    /** A round of bots at {@code lvl}, stopped right after sentence number {@code stop} was put, with no bot job open. */
    static HalfSplit upTo(long seed, int lvl, int stop) {
        HalfSplit g = game(seed, lvl, lvl);
        for (int n = 0; n < CAP && !g.over && !(total(g) == stop && !g.busy); n++) PlayCheck.turn(g);
        return g;
    }

    /** Behind seat {@code keep}'s back: every cell it has not asked about turned over, and what the other two asked, learnt and scored made up. Returns the cells turned. */
    static int hide(HalfSplit g, int keep) {
        int turned = 0;
        for (int a = 0; a < TRAITS; a++) {
            int unseen = ~g.seen[keep][a] & HalfSplit.ALL;
            g.yes[a] ^= unseen;
            turned += HalfSplit.bits(unseen);
            for (int t = 0; t < P; t++) {
                if (t == keep) continue;
                g.seen[t][a] = (a * 37 + t * 11) % 1024;
                g.ans[t][a] = g.seen[t][a] & (a * 101 + 7);
                g.cnt[t][a] = (a + t) % 11;
            }
        }
        for (int t = 0; t < P; t++) if (t != keep) turned += retell(g, t);
        return turned;
    }

    /** Seat t's results made up: how many said yes to each of its sentences, and its points. Returns the results changed. */
    static int retell(HalfSplit g, int t) {
        for (int i = 0; i < g.said[t]; i++) g.got[t][i] = (g.got[t][i] + 3) % 11;
        g.pts[t] += 2;
        return g.said[t];
    }

    /** One loop turn of a round the person plays by a fixed hand: three questions and out of the asking, then a joined or a negated sentence a turn. */
    static void hand(HalfSplit g) {
        if (g.busy) {
            PlayCheck.turn(g);
        } else if (g.phase == ASK && g.asked[0] < 3) {
            press(g, '6');
            press(g, '8');
            press(g, '5');
        } else if (g.phase == ASK) {
            press(g, '#');
        } else if (g.phase == MINE) {
            press(g, '8');
            press(g, g.said[0] % 2 == 0 ? '6' : '4');
            press(g, '5');
            press(g, '8');
            press(g, '5');
            if (g.phase == MINE) PlayCheck.turn(g);
        } else {
            PlayCheck.turn(g);
        }
    }

    /**
     * A round played by that hand, stopped at the first moment once {@code from} sentences are out that is of {@code kind}:
     * 0 the asking with two questions asked, 1 the person's turn, 2 the person has just put a sentence, 3 a rival
     * has, 4 the wait before the second round. Null if the round ended first.
     */
    static HalfSplit at(long seed, int lvl, int kind, int from) {
        HalfSplit g = game(seed, -1, lvl);
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && (kind == 0 && g.phase == ASK && g.asked[0] == 2 || total(g) >= from && (kind == 1 && g.phase == MINE || kind == 2 && g.phase == SAID && g.last == 0
                || kind == 3 && g.phase == SAID && g.last != 0 || kind == 4 && g.phase == GAP && g.turnNo > 0))) return g;
            hand(g);
        }
        return null;
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '*', '0', '9', '1', '3', '7', '6', '8'};

    /** One loop turn with, one time in three, a key from {@code keys}. */
    static void step(HalfSplit g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.over) press(g, c);
        if (!g.over) tick(g);
    }

    // ---- 100 rounds of bots ----
    /** {1등, 등수 합, 내 점수 합, 세 자리 점수 합, 내 질문 합, 1등이 여럿인 판, 틱 합, 가장 긴 판, 안 끝난 판, 0점으로 끝난 자리}. */
    static int[] run(int me, int others) {
        int[] v = new int[10];
        for (int seed = 1; seed <= 100; seed++) {
            HalfSplit g = game(seed, me, others);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (!g.over) {
                v[8]++;
                continue;
            }
            int firsts = 0;
            for (int s = 0; s < P; s++) {
                if (g.place(s) == 1) firsts++;
                v[3] += g.pts[s];
                if (g.pts[s] == 0) v[9]++;
            }
            if (g.place(0) == 1) v[0]++;
            v[1] += g.place(0);
            v[2] += g.pts[0];
            v[4] += g.asked[0];
            if (firsts > 1) v[5]++;
            v[6] += ticks;
            v[7] = Math.max(v[7], ticks);
        }
        return v;
    }

    /** One seat at {@code lvl} between two 보통, at every seat in turn, 100 rounds a seat: {등수 합, 점수 합, 1등} of that seat over the 300 rounds. */
    static int[] around(int lvl) {
        int[] v = new int[3];
        for (int at = 0; at < P; at++) for (int seed = 1; seed <= 100; seed++) {
            HalfSplit g = new HalfSplit();
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i == at ? lvl : Game.NORMAL;
            g.start(seed, b);
            toEnd(g);
            v[0] += g.place(at);
            v[1] += g.pts[at];
            if (g.place(at) == 1) v[2]++;
        }
        return v;
    }

    static String who(int me, int others) {
        return me == others ? Hub.LEVELS[me] + " 셋" : Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 둘";
    }

    static String series(int me, int others) {
        int[] v = run(me, others);
        return who(me, others) + " 100판: 첫 자리 1등 " + v[0] + "번, 평균 " + avg(v[1]) + "등, 점수 평균 " + avg(v[2]) + "점 (자리 평균 " + avg(v[3] / P) + "점, 0점으로 끝난 자리 " + v[9] + "/300), 질문 평균 " + avg(v[4]) + "번, 1등이 여럿인 판 " + v[5]
            + ", 판 길이 " + v[6] / 100 + "틱" + (v[8] > 0 ? ", 안 끝난 판 " + v[8] : "");
    }

    // ---- the key list ----
    /** The key list after its first line (which goes from the logo to the round), as tokens: the copy this check keeps. */
    static String[] listKept() {
        StringBuffer b = new StringBuffer();
        b.append("NUM5:0.7 NUM6:0.4 NUM5:0.7 NUM8:0.4 NUM5:0.7 NUM6:0.4 NUM6:0.4 NUM5:0.7 HASH:1 WAIT:2 WAIT:2.5 ");
        b.append("NUM8:0.5 NUM6:0.6 NUM5:0.8 NUM8:0.5 NUM5:1.5 NUM0:1.2 NUM0:0.6 ");
        for (int i = 0; i < 40; i++) b.append("NUM8:0.4 NUM6:0.4 HASH:0.4 HASH:0.8 ");
        for (int i = 0; i < 7; i++) b.append("WAIT:3 ");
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

    /** Plays the list on a round of {@code seed}: every key, then a tick for each tenth of a second after it. {ticks to the opening, steps that began while it was open, 1 if the round ended, sentences by hand, questions asked}. */
    static int[] playList(String[] list, long seed, int lvl) {
        HalfSplit g = game(seed, -1, lvl);
        int ticks = 0, opening = 0, openedAt = -1;
        for (int i = 0; i < 20; i++, ticks++) tick(g); // the two seconds after the 5 that started the round
        for (int i = 0; i < list.length; i++) {
            String[] k = list[i].split(":");
            if (g.phase == OPEN && !g.over) opening++;
            if (!g.over && !k[0].equals("WAIT")) press(g, k[0].equals("STAR") ? '*' : k[0].equals("HASH") ? '#' : k[0].charAt(3));
            for (int t = Math.round(Float.parseFloat(k[1]) * 10); t > 0 && !g.over; t--, ticks++) {
                tick(g);
                if (g.phase == OPEN && openedAt < 0) openedAt = ticks;
            }
        }
        int joined = 0;
        for (int i = 0; i < g.said[0]; i++) if (HalfSplit.kind(g.sent[0][i]) == AND) joined++;
        return new int[] {openedAt, opening, g.over ? 1 : 0, joined, g.asked[0]};
    }

    public static void main(String[] args) {
        // ---- (1) a point for five and five, and for nothing else ----
        String byCount = "";
        boolean recorded = true;
        for (int n = 0; n <= GUESTS; n++) {
            HalfSplit g = laid(Game.EASY, new int[] {(1 << n) - 1});
            recorded &= g.submit(1, HalfSplit.id(PLAIN, 0, 0)) && g.got[1][0] == n && g.pts[0] == 0 && g.pts[2] == 0;
            byCount += (n == 0 ? "" : " ") + g.pts[1];
        }
        // guests 0 ~ 6 and 2 ~ 8: both is 2 ~ 6 (five), either is 0 ~ 8 (nine). guests 0 ~ 2 and 3 ~ 4: either is five, both nobody. guests 0 ~ 4: five, and five who are not. guests 0 ~ 3: four, and six who are not.
        HalfSplit g = laid(Game.EASY, new int[] {0x07F, 0x1FC, 0x007, 0x018, 0x01F, 0x00F});
        int[] ids = {HalfSplit.id(AND, 0, 1), HalfSplit.id(OR, 0, 1), HalfSplit.id(OR, 2, 3), HalfSplit.id(AND, 2, 3), HalfSplit.id(NOT, 4, 0), HalfSplit.id(NOT, 5, 0), HalfSplit.id(PLAIN, 5, 0)};
        String joined = "";
        for (int i = 0; i < ids.length; i++) {
            int before = g.pts[2];
            recorded &= g.submit(2, ids[i]);
            joined += (i == 0 ? "" : ", ") + g.got[2][i] + "명 " + (g.pts[2] - before) + "점";
        }
        ok(recorded && byCount.equals("0 0 0 0 0 1 0 0 0 0 0") && joined.equals("5명 1점, 9명 0점, 5명 1점, 0명 0점, 5명 1점, 6명 0점, 4명 0점") && g.pts[2] == 3 && g.pts[0] == 0 && g.pts[1] == 0,
            "(1) 다섯 대 다섯일 때만 1점: 예가 딱 다섯 명인 문장만 낸 자리에 1점을 준다. 예가 0 ~ 10명인 속성을 그대로 내면 점수는 " + byCount + " 이고, 이은 문장과 뒤집은 문장도 같다 (이면서, 이거나, 이거나, 이면서, 아니에요, 아니에요, 그대로 — " + joined
                + "). 다른 자리의 점수는 그대로다");

        // ---- (2) a sentence anyone has put is spent ----
        g = laid(Game.EASY, new int[] {0x07F, 0x1FC, 0x007});
        int both = HalfSplit.id(AND, 2, 7);
        boolean first = g.submit(1, both), again = g.submit(2, HalfSplit.id(AND, 7, 2)), own = g.submit(1, both);
        boolean untouched = g.said[2] == 0 && g.pts[2] == 0 && g.sent[2][0] == -1 && g.said[1] == 1;
        boolean other = g.submit(2, HalfSplit.id(OR, 7, 2)) && g.said[2] == 1;
        boolean[] met = new boolean[N];
        int distinct = 0;
        boolean round = true;
        for (int k = 0; k < 4; k++) for (int a = 0; a < TRAITS; a++) for (int b = 0; b < TRAITS; b++) {
            if (a == b) continue;
            int id = HalfSplit.id(k, a, b);
            if (!met[id]) distinct++;
            met[id] = true;
            round &= HalfSplit.kind(id) == k && (k == PLAIN || k == NOT ? HalfSplit.first(id) == a && HalfSplit.second(id) == -1 : HalfSplit.first(id) == Math.min(a, b) && HalfSplit.second(id) == Math.max(a, b));
        }
        boolean never = true;
        int picks = 0;
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) { // a bot's choice is never a sentence that is out
            HalfSplit b = upTo(9 + lvl, lvl, 14);
            for (int s = 0; s < P; s++) for (int r = 0; r < N; r++, picks++) never &= !b.used[b.pick(s, r)];
        }
        g = game(5, -1, Game.NORMAL);
        boolean mine = to(g, MINE);
        int on = HalfSplit.id(g.cc, g.ca, g.cb), free = 0;
        g.used[on] = true; // someone has put the sentence the person has on the line
        while (g.used[free]) free++;
        int saidWas = total(g);
        press(g, '5');
        boolean refused = g.phase == MINE && total(g) == saidWas && painted(g).indexOf("이미 쓴 문장이에요") >= 0;
        press(g, '#');
        refused &= g.phase == MINE && total(g) == saidWas;
        int waited = 0;
        while (g.phase == MINE && waited < 1000) {
            PlayCheck.turn(g);
            waited++;
        }
        ok(first && !again && !own && untouched && other && distinct == N && round && never && mine && refused && g.said[0] == 1 && g.sent[0][0] == free && free != on,
            "(2) 쓴 문장 거부: 누가 한 번 낸 문장은 아무도 다시 못 낸다. 곰이 낸 「" + HalfSplit.text(both) + "」를 토끼가 순서만 바꿔 내면 거절이고 토끼의 문장 수와 점수는 그대로다(「이거나」로 이은 것은 다른 문장이라 받는다). 문장은 모두 " + distinct
                + "가지이고 순서를 바꾼 짝은 같은 번호다. 내가 이미 나온 문장에 5 나 # 을 눌러도 아무 일도 없고 「이미 쓴 문장이에요」가 뜨며, 시간이 다 되면 아직 안 나온 첫 문장이 대신 나간다. 봇은 나온 문장을 고르지 않는다 (뽑아 본 수 " + picks + ")");

        // ---- (3) eight questions ----
        g = game(7, -1, Game.NORMAL);
        boolean asking = to(g, ASK);
        press(g, '5');
        press(g, '5'); // the same guest and trait again: nothing is spent
        boolean once = g.asked[0] == 1;
        for (int i = 0; i < 7; i++) {
            press(g, '6');
            press(g, '5');
        }
        boolean eight = g.asked[0] == 8 && HalfSplit.bits(g.seen[0][0]) == 8;
        press(g, '6');
        eight &= painted(g).indexOf("질문을 다 썼어요") >= 0;
        press(g, '5'); // the ninth
        boolean ninth = g.asked[0] == 8 && g.seen[0][0] == 0xFF && g.ans[0][0] == (g.yes[0] & 0xFF) && marks(g) == 8;
        HalfSplit direct = laid(Game.EASY, new int[] {0x07F});
        boolean spent = true;
        for (int j = 0; j < 8; j++) spent &= direct.ask(1, 0, j);
        spent &= !direct.ask(1, 0, 8) && !direct.ask(1, 3, 3) && direct.asked[1] == 8 && direct.seen[1][3] == 0 && direct.ask(2, 0, 8);
        g = game(7, -1, Game.NORMAL);
        to(g, ASK);
        press(g, '5');
        press(g, '#');
        boolean early = g.phase == GAP && g.asked[0] == 1;
        to(g, MINE);
        press(g, '5'); // in a turn 5 puts a sentence: it asks nothing
        early &= g.asked[0] == 1;
        int[] most = new int[3], least = {9, 9, 9};
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) for (int seed = 1; seed <= 100; seed++) {
            HalfSplit b = game(seed, lvl, lvl);
            PlayCheck.turn(b);
            for (int s = 0; s < P; s++) {
                most[lvl] = Math.max(most[lvl], b.asked[s]);
                least[lvl] = Math.min(least[lvl], b.asked[s]);
            }
        }
        ok(asking && once && eight && ninth && spent && early && most[0] <= 8 && most[1] == 8 && least[1] == 8 && most[2] == HalfSplit.HARD_ASKS && least[2] == HalfSplit.HARD_ASKS,
            "(3) 질문 수 한도: 여덟 번을 다 쓰면 아홉 번째 물음은 받지 않는다 (질문 수 8 그대로, 그 칸은 빈칸 그대로, 내 표에 채워진 칸 8). 이미 물은 칸을 다시 눌러도 질문은 줄지 않는다. # 은 덜 쓰고 조사를 끝낸다(한 번 묻고 끝내면 1번). 봇 300판의 질문 수: 쉬움 " + least[0]
                + " ~ " + most[0] + "번(같은 칸을 두 번 뽑으면 그만큼 덜 쓴다), 보통 " + most[1] + "번, 어려움 " + most[2] + "번");

        // ---- (4) the guests answer by the table, joined sentences too ----
        g = laid(Game.EASY, new int[] {0x01F, 0x07C, 0x201}); // trait 0: guests 0 ~ 4, trait 1: guests 2 ~ 6, trait 2: guests 0 and 9
        int[] asks = {HalfSplit.id(PLAIN, 0, 0), HalfSplit.id(NOT, 0, 0), HalfSplit.id(AND, 0, 1), HalfSplit.id(AND, 1, 0), HalfSplit.id(OR, 0, 1), HalfSplit.id(OR, 2, 1), HalfSplit.id(NOT, 2, 0), HalfSplit.id(AND, 0, 2), HalfSplit.id(OR, 0, 2)};
        String[] want = {"1111100000", "0000011111", "0011100000", "0011100000", "1111111000", "1011111001", "0111111110", "1000000000", "1111100001"};
        int[] count = {5, 5, 3, 3, 7, 7, 8, 1, 6};
        boolean table = true;
        String shown = "";
        for (int i = 0; i < asks.length; i++) {
            table &= answers(g, asks[i]).equals(want[i]) && g.tally(asks[i]) == count[i];
            shown += (i == 0 ? "" : ", ") + HalfSplit.text(asks[i]) + " " + answers(g, asks[i]);
        }
        table &= g.submit(1, asks[4]) && g.got[1][0] == 7 && g.submit(1, asks[6]) && g.got[1][1] == 8 && g.cnt[1][2] == 2;
        String[] rows = {"1111100000", "0011111000", "1000000001"};
        boolean told = true;
        for (int a = 0; a < 3; a++) {
            for (int j = 0; j < GUESTS; j++) {
                g.asked[2] = 0;
                told &= g.ask(2, a, j);
            }
            told &= row(g.ans[2][a]).equals(rows[a]) && g.seen[2][a] == HalfSplit.ALL;
        }
        int sentencesSeen = 0, apartFromTable = 0;
        for (int seed = 1; seed <= 100; seed++) {
            HalfSplit b = game(seed, seed % 3, (seed + 1) % 3);
            toEnd(b);
            for (int s = 0; s < P; s++) for (int i = 0; i < EACH; i++, sentencesSeen++) {
                int n = 0;
                for (int j = 0; j < GUESTS; j++) if (b.says(j, b.sent[s][i])) n++;
                if (n != b.got[s][i]) apartFromTable++;
            }
        }
        ok(table && told && sentencesSeen == 2100 && apartFromTable == 0,
            "(4) 손님 답은 속성 표 그대로: 손으로 채운 표에서 손님 열의 답이 그대로, 뒤집은, 이면서, 이거나 문장마다 표와 같다 (손님 0 ~ 9, 1 이 예 — " + shown + "). 조사로 본 칸도 표 그대로다(" + rows[0] + " " + rows[1] + " " + rows[2]
                + "). 봇 100판의 문장 " + sentencesSeen + "개에 적힌 예 수가 표를 손님마다 다시 물은 수와 다른 것 " + apartFromTable + "개");

        // ---- (5) how the ten answered is the one's who put the sentence ----
        int rivalScreens = 0, leaked = 0, myScreens = 0, mineShown = 0, listed = 0, evens = 0;
        for (int seed = 1; seed <= 6; seed++) for (int from = 1; from <= 16; from += 5) {
            HalfSplit a = at(seed, seed % 3, 3, from);
            if (a != null) {
                String s = painted(a);
                rivalScreens++;
                if (s.indexOf("명") >= 0 || s.indexOf("아니오") >= 0 || s.indexOf("반반으로") >= 0 || s.indexOf(HalfSplit.text(a.sent[a.last][a.said[a.last] - 1])) < 0 || s.indexOf("낸 문장이에요") < 0) leaked++;
            }
            a = at(seed, seed % 3, 2, from);
            if (a == null) continue;
            int n = a.got[0][a.said[0] - 1];
            myScreens++;
            if (painted(a).indexOf(n == 5 ? "딱 반반으로 갈렸어요 1점" : "예 " + n + "명 아니오 " + (GUESTS - n) + "명") >= 0) mineShown++;
            if (n == 5) evens++;
            press(a, '0');
            String list = painted(a);
            if (list.indexOf("내가 낸 문장 " + a.pts[0] + "점") >= 0 && list.indexOf("예 " + n + "명") >= 0 && list.indexOf(a.seat(1) + "의 문장") < 0) listed++;
        }
        int walked = 0, apart = 0, changed = 0, openApart = 0;
        for (int seed = 1; seed <= 6; seed++) { // the rivals' results made up after five sentences: the round goes on as it was, on the person's screen and in what the rivals put
            HalfSplit a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 17), kb = new Random(seed * 17);
            for (int n = 0; n < CAP && total(a) < 5; n++) {
                step(a, ka);
                step(b, kb);
            }
            changed += retell(b, 1) + retell(b, 2);
            for (int n = 0; n < CAP && a.phase != OPEN; n++, walked++) {
                step(a, ka);
                step(b, kb);
                if (a.phase != OPEN && (!painted(a).equals(painted(b)) || !sentences(a).equals(sentences(b)))) apart++;
            }
            for (int i = 0; i < HalfSplit.PAGE_T + 3; i++) {
                tick(a);
                tick(b);
            }
            if (b.phase == OPEN && !painted(a).equals(painted(b))) openApart++;
        }
        ok(rivalScreens >= 20 && leaked == 0 && myScreens >= 20 && mineShown == myScreens && listed == myScreens && changed >= 20 && apart == 0 && walked > 1000 && openApart == 6,
            "(5) 결과가 남에게 안 보인다: 맞수가 문장을 낸 화면에는 그 문장과 「낸 문장이에요」만 있고 예가 몇 명인지는 없다 (화면 " + rivalScreens + "장, 샌 것 " + leaked + "장). 내가 낸 문장은 「예 n명 아니오 m명」(다섯이면 「딱 반반으로 갈렸어요 1점」 — " + evens + "장)이 뜨고 0 의 내 기록에 남는다 (" + mineShown + "/" + myScreens
                + "장). 문장 다섯 개 뒤에 맞수 둘의 결과와 점수를 몰래 바꿔 넣어도(바꾼 결과 " + changed + "개) 밝히기 전까지 맞수들이 내는 문장과 내 화면이 걸음마다 같고(" + walked + "걸음, 어긋난 것 " + apart + "), 밝히는 화면에서야 달라진다 (" + openApart + "/6판)");

        // ---- places ----
        g = laid(Game.EASY, new int[] {0x01F});
        g.pts[0] = 2;
        g.pts[1] = 2;
        g.pts[2] = 1;
        g.asked[0] = 8;
        g.asked[1] = 5;
        g.asked[2] = 0;
        String byAsked = places(g) + " (" + g.note(0) + ", " + g.note(1) + ", " + g.note(2) + ")";
        g.asked[1] = 8;
        String level = places(g);
        g.pts[2] = 3;
        ok(byAsked.equals("2 1 3 (2점 조사 8번, 2점 조사 5번, 1점 조사 0번)") && level.equals("1 1 3") && places(g).equals("2 2 1") && g.score() == 20 && g.scoreText(g.score()).equals("2점 조사 8번") && g.scoreText(37).equals("3점 조사 1번"),
            "등수: 점수 순이고 같으면 질문을 덜 쓴 쪽이 앞, 그것도 같으면 같은 등수다. 나 곰 토끼 순으로 " + byAsked + " → 곰의 질문을 8번으로 맞추면 " + level + " → 토끼가 3점이면 " + places(g) + ". 내 기록 값은 점수 x 10 + 남긴 질문 수다");

        // ---- the words written for it ----
        int longest = 0, widest = 0, made = 0;
        boolean words = true;
        Graphics measure = new Graphics();
        for (int k = 0; k < 4; k++) for (int a = 0; a < TRAITS; a++) for (int b = 0; b < TRAITS; b++) {
            if (a == b) continue;
            String s = HalfSplit.text(k, a, b);
            made++;
            longest = Math.max(longest, s.length());
            words &= s.length() <= 14 && s.endsWith("요") && s.indexOf('-') < 0 && s.indexOf('—') < 0 && s.indexOf('–') < 0 && s.indexOf('·') < 0;
            measure.drawString(s, 0, 0, 0);
            widest = Math.max(widest, ((int[]) measure.texts.get(measure.texts.size() - 1)[1])[2]);
        }
        for (int a = 0; a < TRAITS; a++) {
            words &= HalfSplit.LONG[a].length() <= 14 && HalfSplit.SHORT[a].length() <= 4 && HalfSplit.SHORT[a].length() >= 2;
            for (int b = 0; b < a; b++) words &= !HalfSplit.LONG[a].equals(HalfSplit.LONG[b]) && !HalfSplit.SHORT[a].equals(HalfSplit.SHORT[b]);
        }
        for (int k = 0; k < 4; k++) words &= HalfSplit.JOIN[k].length() <= 4;
        String forms = HalfSplit.text(PLAIN, 0, 1) + " / " + HalfSplit.text(NOT, 0, 1) + " / " + HalfSplit.text(NOT, 1, 0) + " / " + HalfSplit.text(AND, 0, 1) + " / " + HalfSplit.text(OR, 1, 0);
        ok(words && longest == 13 && widest <= 154 && forms.equals("아침에 일찍 일어나요 / 아침형이 아니에요 / 매운맛파가 아니에요 / 아침형이면서 매운맛파예요 / 매운맛파거나 아침형이에요"),
            "속성 글 열두 가지와 문장 꼴이 모두 줄마다 14자 안이다: 속성 글 12줄, 짧은 이름 2 ~ 4자, 문장 꼴 네 가지를 모든 속성 짝과 순서로 만든 " + made + "줄 가운데 가장 긴 것이 " + longest + "자(" + widest + "px)이고 모두 「요」로 끝나며 대시와 가운뎃점이 없다 (" + forms
                + ")");

        // ---- the table the game deals ----
        int[] byYes = new int[GUESTS + 1];
        int unfair = 0, noFive = 0, fewestJoined = 999, joinedSum = 0, mostFives = 0, fewestWhenNoFive = 999;
        for (int seed = 1; seed <= 1000; seed++) {
            HalfSplit b = game(seed, Game.NORMAL, Game.NORMAL);
            int fives = 0, lo = GUESTS, hi = 0, halves = 0;
            for (int a = 0; a < TRAITS; a++) {
                int n = b.tally(HalfSplit.id(PLAIN, a, 0));
                byYes[n]++;
                if (n == 5) fives++;
                lo = Math.min(lo, n);
                hi = Math.max(hi, n);
            }
            for (int id = 2 * TRAITS; id < N; id++) if (b.tally(id) == 5) halves++;
            if (fives > HalfSplit.FIVES || lo > 3 || hi < 7 || halves < HalfSplit.JOINED || !HalfSplit.fair(b.yes)) unfair++;
            if (fives == 0) {
                noFive++;
                fewestWhenNoFive = Math.min(fewestWhenNoFive, halves);
            }
            mostFives = Math.max(mostFives, fives);
            fewestJoined = Math.min(fewestJoined, halves);
            joinedSum += halves;
        }
        String spread = "";
        boolean even = byYes[0] + byYes[1] + byYes[9] + byYes[10] == 0;
        for (int n = HalfSplit.MIN_YES; n <= HalfSplit.MAX_YES; n++) {
            spread += (n == HalfSplit.MIN_YES ? "" : " ") + byYes[n];
            even &= byYes[n] >= 1000;
        }
        int[] allFive = new int[TRAITS];
        for (int a = 0; a < TRAITS; a++) allFive[a] = 0x01F << a % 6;
        ok(unfair == 0 && even && noFive > 100 && fewestJoined >= HalfSplit.JOINED && mostFives == HalfSplit.FIVES && !HalfSplit.fair(allFive),
            "속성 표 생성기: 시드 1000개의 표가 모두 지킨다 — 속성마다 예가 2 ~ 8명(예 수 2 ~ 8 인 속성 수 " + spread + "), 예가 딱 다섯인 속성은 둘까지, 3명 아래와 7명 위인 속성이 하나씩은 있고, 두 속성을 이어 다섯이 되는 문장이 132가지 가운데 " + HalfSplit.JOINED
                + "가지 이상 (가장 적은 표 " + fewestJoined + "가지, 평균 " + joinedSum / 1000 + "가지). 다섯인 속성이 하나도 없는 표 " + noFive + "개에서도 이은 문장으로 반이 되는 것이 " + fewestWhenNoFive + "가지 이상이다. 전부 다섯인 표는 내지 않는다");

        // ---- the bots' reckoning ----
        g = laid(Game.HARD, new int[] {0x01F});
        int blindOne = g.odds(1, 0), blindPair = g.odds(1, HalfSplit.id(OR, 4, 5));
        g.seen[1][0] = 0x0FF;
        g.ans[1][0] = 0x00F; // four of the eight asked said yes: one of the two left must
        int halfSeen = g.odds(1, 0), halfSeenNot = g.odds(1, HalfSplit.id(NOT, 0, 0));
        g.cnt[1][2] = 3;
        g.cnt[1][3] = 3;
        int either = g.odds(1, HalfSplit.id(OR, 2, 3)), bothOdds = g.odds(1, HalfSplit.id(AND, 2, 3)), known = g.odds(1, 2);
        g.cnt[1][6] = 7;
        g.cnt[1][7] = 7;
        int bothHigh = g.odds(1, HalfSplit.id(AND, 6, 7));
        g.cnt[1][1] = 5;
        g.used[1] = true; // it put that trait and found five: the negation is five for certain
        boolean sure = g.odds(1, HalfSplit.id(NOT, 1, 0)) == HalfSplit.ONE;
        for (int r = 0; r < N; r += 5) sure &= g.pick(1, r) == HalfSplit.id(NOT, 1, 0);
        HalfSplit plain = laid(Game.NORMAL, new int[] {0x01F});
        plain.seen[1][0] = 0x00F;
        plain.ans[1][0] = 0x003; // two of four: looks like five
        plain.seen[1][1] = 0x00F;
        plain.ans[1][1] = 0x00F; // four of four: looks like seven
        plain.cnt[1][2] = 3;
        boolean nearest = plain.near(1, 0) > plain.near(1, 5) && plain.near(1, 5) > plain.near(1, 2) && plain.near(1, 2) > plain.near(1, 1) && plain.near(1, HalfSplit.id(AND, 0, 5)) < 0;
        for (int r = 0; r < N; r += 5) nearest &= plain.pick(1, r) % TRAITS == 0 && plain.pick(1, r) < 2 * TRAITS;
        ok(blindOne == 1008 && blindPair == HalfSplit.BLIND && halfSeen == 2048 && halfSeenNot == 2048 && either == 2150 && bothOdds == 0 && known == 0 && bothHigh == 2150 && sure && nearest,
            "봇의 셈: 어려움은 다섯이 될 확률을 4096 가운데 얼마로 센다 — 아무것도 모르는 속성 " + blindOne + ", 모르는 두 속성을 이은 문장 " + blindPair + ", 여덟에게 물어 넷이 예인 속성 " + halfSeen + "(남은 둘 가운데 하나), 예가 셋인 줄 아는 두 속성을 「이거나」로 이으면 " + either
                + "(둘 다인 손님이 딱 하나일 때), 「이면서」로 이으면 " + bothOdds + ", 예가 일곱인 두 속성을 「이면서」로 이으면 " + bothHigh + ". 다섯인 줄 아는 속성은 뒤집은 문장을 꼭 고른다. 보통은 넷 가운데 둘이 예인 속성을 모르는 속성보다, 모르는 속성을 치우친 속성보다 먼저 낸다");

        // ---- clocks ----
        int longestRound = 0, shortest = CAP;
        boolean ended = true;
        for (int seed = 1; seed <= 30; seed++) {
            g = game(seed, -1, seed % 3);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (g.busy) PlayCheck.turn(g);
                PlayCheck.turn(g);
                ticks++;
            }
            ended &= g.over && g.asked[0] == 0 && g.said[0] == EACH && g.said[1] == EACH && g.said[2] == EACH;
            longestRound = Math.max(longestRound, ticks);
            shortest = Math.min(shortest, ticks);
        }
        int bound = HalfSplit.ASK_T + 2 * HalfSplit.GAP_T + EACH * (HalfSplit.MINE_T + HalfSplit.MINE_SAID_T) + 2 * EACH * HalfSplit.SAID_T + HalfSplit.OPEN_T;
        ok(ended && longestRound <= bound && shortest == longestRound && bound <= 3600,
            "시간 초과: 아무 키도 누르지 않아도 판이 끝난다 — 조사는 질문 0번으로 닫히고 내 차례마다 줄에 있던 문장이 나간다. 서른 판(세 수준) 모두 " + longestRound + "틱 (" + longestRound / 600 + "분 " + longestRound % 600 / 10 + "초), 상한은 조사 " + HalfSplit.ASK_T
                + "틱과 내 차례 일곱 번(" + HalfSplit.MINE_T + " + " + HalfSplit.MINE_SAID_T + "틱)과 맞수 차례 열네 번과 밝히는 연출을 더한 " + bound + "틱이다");

        // ---- the end: everything is opened ----
        g = game(4, -1, Game.NORMAL);
        to(g, OPEN);
        int yesAll = 0;
        for (int a = 0; a < TRAITS; a++) yesAll += HalfSplit.bits(g.yes[a]);
        String firstPage = painted(g);
        boolean opened = cells(g)[0] == yesAll && marks(g) == TRAITS * GUESTS && firstPage.indexOf("손님들의 답을 모두 열어요") >= 0 && firstPage.indexOf(g.pts[1] + "점 " + g.place(1) + "등") >= 0;
        int openTicks = 0, pages = 0;
        String seenPages = "";
        while (!g.over && openTicks < 1000) {
            PlayCheck.turn(g);
            openTicks++;
            String s = painted(g);
            for (int t = 0; t < P; t++) {
                String title = (t == 0 ? "내가 낸 문장 " : g.seat(t) + "의 문장 ") + g.pts[t] + "점";
                if (s.indexOf(title) >= 0 && seenPages.indexOf("/" + t) < 0 && s.indexOf(HalfSplit.text(g.sent[t][6])) >= 0 && s.indexOf("예 " + g.got[t][0] + "명") >= 0) {
                    seenPages += "/" + t;
                    pages++;
                }
            }
        }
        ok(opened && g.over && openTicks == HalfSplit.OPEN_T && openTicks >= 70 && pages == 3 && seenPages.equals("/1/2/0"),
            "밝히는 연출: 판이 끝나면 속성 표를 모두 열고(예 " + yesAll + "칸이 다 보인다) 세 자리의 점수와 등수를 띄운 뒤, 곰, 토끼, 나 순으로 일곱 문장과 문장마다 예가 몇 명이었는지를 한 쪽씩 " + HalfSplit.PAGE_T + "틱 동안 보이고 " + openTicks + "틱 뒤에 결과 카드로 넘어간다");

        // ---- what is hidden: a bot's reckoning ----
        int compared = 0, turned = 0, seats = 0, endsApart = 0;
        boolean blind = true;
        for (int seed = 1; seed <= 12; seed++) {
            int lvl = seed % 2 == 0 ? Game.HARD : Game.NORMAL, stop = 1 + seed * 3 % 19;
            HalfSplit a = upTo(seed, lvl, stop);
            String endA = null;
            for (int s = 0; s < P; s++) {
                HalfSplit b = upTo(seed, lvl, stop);
                turned += hide(b, s);
                seats++;
                for (int id = 0; id < N; id++, compared += 2) blind &= a.odds(s, id) == b.odds(s, id) && a.near(s, id) == b.near(s, id);
                for (int r = 0; r < N; r += 7, compared++) blind &= a.pick(s, r) == b.pick(s, r);
                if (endA == null) {
                    HalfSplit c = upTo(seed, lvl, stop);
                    toEnd(c);
                    endA = results(c);
                }
                HalfSplit c = upTo(seed, lvl, stop);
                for (int t = 0; t < TRAITS; t++) c.yes[t] ^= ~c.seen[s][t] & HalfSplit.ALL; // the table alone turned over, and the round played out
                toEnd(c);
                if (!endA.equals(results(c))) endsApart++;
            }
        }
        ok(blind && seats == 36 && turned > 3600 && endsApart > seats * 3 / 4,
            "정보 구조: 봇의 판단 입력에 속성 표와 남의 조사가 없다. 열두 판의 " + seats + "자리에서, 한 봇이 묻지 않은 칸의 예와 아니오를 모두 뒤집고 다른 두 자리의 조사와 결과와 점수를 바꿔 넣어도(바뀐 칸과 결과 " + turned + "개) 그 봇이 고르는 문장, 문장마다의 확률, 반에 가까운 정도가 같다 (견준 판단 "
                + compared + "개). 표만 뒤집은 판을 끝까지 두면 끝은 달라진다 (문장이나 예 수가 달라진 것 " + endsApart + "/" + seats + ")");

        // ---- what is hidden: the person's screen ----
        int screens = 0, apartScreens = 0, hiddenCells = 0, moments = 0, openedApart = 0, mineOnly = 0;
        for (int seed = 1; seed <= 6; seed++) for (int kind = 0; kind < 5; kind++) for (int from = 0; from <= 16; from += 8) {
            if (kind == 0 && from > 0) continue;
            HalfSplit a = at(seed, seed % 3, kind, from), b = at(seed, seed % 3, kind, from);
            if (a == null || b == null) continue;
            moments++;
            hiddenCells += hide(b, 0);
            int filled = 0;
            for (int t = 0; t < TRAITS; t++) filled += HalfSplit.bits(a.seen[0][t]);
            if (marks(a) == filled && marks(b) == filled) mineOnly++;
            if (!painted(a).equals(painted(b))) apartScreens++;
            screens++;
            String keys = "00862468"; // the person's own list up and down, the choice moved about
            for (int k = 0; k < keys.length(); k++, screens++) {
                press(a, keys.charAt(k));
                press(b, keys.charAt(k));
                if (!painted(a).equals(painted(b))) apartScreens++;
            }
            a.busy = b.busy = false; // the round is cut short here in both: everything is opened
            a.phase = b.phase = OPEN;
            a.wait = b.wait = HalfSplit.OPEN_T;
            if (!painted(a).equals(painted(b))) openedApart++;
        }
        ok(apartScreens == 0 && screens >= 500 && moments >= 60 && hiddenCells > 6000 && mineOnly == moments && openedApart == moments,
            "정보 구조: 내 화면에 내가 묻지 않은 칸과 남의 결과가 없다. 내가 묻지 않은 칸을 모두 뒤집고 맞수 둘의 조사와 결과와 점수를 바꿔 넣어도(바뀐 칸과 결과 " + hiddenCells + "개) 조사 화면, 내 차례, 내가 낸 화면, 맞수가 낸 화면, 라운드 사이, 내 기록과 커서를 옮긴 화면이 글자와 칠까지 같다 (화면 "
                + screens + "장, 어긋난 화면 " + apartScreens + "장). 표에 채워진 칸은 내가 물은 칸뿐이고 (" + mineOnly + "/" + moments + "), 표를 여는 화면부터 달라진다 (" + openedApart + "/" + moments + ")");

        // ---- the same seed and the same keys ----
        int same = 0;
        for (int seed = 1; seed <= 6; seed++) {
            HalfSplit a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < 1500 && !a.over; n++) {
                step(a, ka);
                step(b, kb);
            }
            if (state(a).equals(state(b)) && painted(a).equals(painted(b))) same++;
        }
        HalfSplit one = game(21, Game.HARD, Game.NORMAL), two = game(21, Game.HARD, Game.NORMAL);
        toEnd(one);
        toEnd(two);
        ok(same == 6 && state(one).equals(state(two)), "결정론: 같은 시드의 봇 판 둘이 끝까지 같고, 같은 시드에 같은 키를 눈 감고 1500걸음 넣은 두 판도 끝까지 같다 (속성 표, 본 칸, 문장, 예 수, 점수, 화면 — " + same + "/6, 예외 0)");

        // ---- the key list, as ticks ----
        String[] kept = listKept(), disk = listOnDisk();
        boolean sameList = disk == null || java.util.Arrays.equals(kept, disk);
        int listTicks = 20, earliest = CAP, latest = 0, fewest = CAP, over = 0, byHand = 0, askedByHand = 0;
        for (int i = 0; i < kept.length; i++) listTicks += Math.round(Float.parseFloat(kept[i].split(":")[1]) * 10);
        for (int seed = 1; seed <= 20; seed++) {
            int[] v = playList(kept, seed, Game.NORMAL);
            over += v[2];
            earliest = Math.min(earliest, v[0]);
            latest = Math.max(latest, v[0]);
            fewest = Math.min(fewest, v[1]);
            byHand += v[3];
            askedByHand += v[4];
        }
        ok(sameList && over == 20 && fewest >= 2 && byHand == 140 && askedByHand == 80 && listTicks + 82 <= 4200,
            "키 목록(" + KEY_FILE + (disk == null ? " — 여기서는 파일을 못 찾아 시험 안의 사본으로" : " — 파일과 시험 안의 사본이 같다") + ")을 틱으로 옮겨 스무 판에 넣으면 모두 끝나고 예외가 없다: 판마다 질문 넷을 묻고 일곱 문장을 모두 「이면서」로 이어 내며(" + byHand + "개), 표를 열기 시작하는 때 " + earliest / 10 + " ~ "
                + latest / 10 + "초, 밝히는 동안 시작되는 걸음이 적어도 " + fewest + "번, 목록 길이 " + (listTicks + 82) / 10 + "초 (첫 줄 10초 포함)");

        // ---- the bots ----
        String[] lines = {series(Game.EASY, Game.EASY), series(Game.NORMAL, Game.NORMAL), series(Game.HARD, Game.HARD), series(Game.HARD, Game.NORMAL), series(Game.NORMAL, Game.EASY), series(Game.EASY, Game.NORMAL)};
        ok(lines[3].equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < lines.length; i++) ok(lines[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + lines[i]);
        int[] h = around(Game.HARD), n = around(Game.NORMAL), e = around(Game.EASY);
        String levels = "수준 (보통 둘 사이의 한 자리, 그 자리를 세 자리에 돌려 가며 자리마다 100판씩 300판): 평균 등수 어려움 " + avg((h[0] + 1) / 3) + " < 보통 " + avg((n[0] + 1) / 3) + " < 쉬움 " + avg((e[0] + 1) / 3) + ", 점수 평균 " + avg((h[1] + 1) / 3) + "점, "
            + avg((n[1] + 1) / 3) + "점, " + avg((e[1] + 1) / 3) + "점, 1등 " + h[2] + "번, " + n[2] + "번, " + e[2] + "번";
        ok(levels.equals(LEVELS) && h[0] < n[0] && n[0] < e[0] && h[1] > n[1] && n[1] > e[1],
            "    " + levels + " — 어려움은 제 문장이 알려 준 예 수로 두 속성을 이어 반을 맞추고 질문 둘을 아껴 같은 점수에서 앞선다. 보통은 그대로와 뒤집은 문장만 내고, 쉬움은 아무 문장이나 낸다");
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    static final String[] PINNED = {
        "쉬움 셋 100판: 첫 자리 1등 48번, 평균 1.73등, 점수 평균 0.71점 (자리 평균 0.72점, 0점으로 끝난 자리 136/300), 질문 평균 7.77번, 1등이 여럿인 판 28, 판 길이 475틱",
        "보통 셋 100판: 첫 자리 1등 57번, 평균 1.63등, 점수 평균 0.86점 (자리 평균 0.91점, 0점으로 끝난 자리 163/300), 질문 평균 8.00번, 1등이 여럿인 판 62, 판 길이 475틱",
        "어려움 셋 100판: 첫 자리 1등 40번, 평균 1.81등, 점수 평균 1.79점 (자리 평균 1.86점, 0점으로 끝난 자리 41/300), 질문 평균 6.00번, 1등이 여럿인 판 20, 판 길이 475틱",
        "어려움 하나와 보통 둘 100판: 첫 자리 1등 71번, 평균 1.40등, 점수 평균 1.71점 (자리 평균 1.26점, 0점으로 끝난 자리 112/300), 질문 평균 6.00번, 1등이 여럿인 판 10, 판 길이 475틱",
        "보통 하나와 쉬움 둘 100판: 첫 자리 1등 63번, 평균 1.47등, 점수 평균 1.58점 (자리 평균 0.99점, 0점으로 끝난 자리 128/300), 질문 평균 8.00번, 1등이 여럿인 판 23, 판 길이 475틱",
        "쉬움 하나와 보통 둘 100판: 첫 자리 1등 29번, 평균 2.02등, 점수 평균 0.67점 (자리 평균 1.06점, 0점으로 끝난 자리 129/300), 질문 평균 7.77번, 1등이 여럿인 판 42, 판 길이 475틱",
    };
    static final String LEVELS = "수준 (보통 둘 사이의 한 자리, 그 자리를 세 자리에 돌려 가며 자리마다 100판씩 300판): 평균 등수 어려움 1.44 < 보통 1.54 < 쉬움 1.99, 점수 평균 1.72점, 0.91점, 0.64점, 1등 202번, 182번, 87번";
}
