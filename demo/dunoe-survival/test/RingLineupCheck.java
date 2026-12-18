/*
 * 둥근 자리 줄 세우기 (G76): the rules the plan lists, checked on the game itself, what a seat can and cannot know, what
 * a word and an agreement are worth, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a
 * FAIL fails it.
 */
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Random;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

public class RingLineupCheck {
    static int bad;
    static final int P = RingLineup.P, CAP = 200000, X = RingLineup.X, UNK = RingLineup.UNK, ROUNDS = RingLineup.ROUNDS;
    static final int YES = RingLineup.R_YES, NO = RingLineup.R_NO, PASS = RingLineup.R_PASS;
    static final int P_SHOW = RingLineup.P_SHOW, P_MINE = RingLineup.P_MINE, P_ASKME = RingLineup.P_ASKME, P_DONE = RingLineup.P_DONE, P_OPEN = RingLineup.P_OPEN;
    static final int FIVE = RingLineup.END_FIVE, TWELVE = RingLineup.END_ROUNDS;
    static final int TELL = Pact.offer(Pact.TELL, 0, 0), SWAP = Pact.offer(Pact.SWAP, 0, 0);
    static final String KEY_FILE = "keys/g76-ring-lineup.keys";

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A round: seat 0 at {@code me} (-1 the person), the rest at {@code others}; {@code start}: with the three values the table of ten started from. */
    static RingLineup game(long seed, int me, int others, boolean muted, boolean start) {
        RingLineup g = new RingLineup();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.mute[0] = muted;
        if (start) {
            g.startMost = 2;
            g.asks = 60;
            g.indifferent = 0;
        }
        g.start(seed, b);
        return g;
    }

    static RingLineup game(long seed, int me, int others) {
        return game(seed, me, others, false, false);
    }

    /** One tick, with whatever bot job stands before it done first: what a loop turn of the hub comes to. */
    static void tick(RingLineup g) {
        if (g.busy) PlayCheck.turn(g);
        if (!g.over) PlayCheck.turn(g);
    }

    static void press(RingLineup g, char c) {
        if (g.busy) PlayCheck.turn(g);
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** On to {@code phase} with no bot job open. False if the round ended first. */
    static boolean to(RingLineup g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (g.busy) PlayCheck.turn(g);
            if (g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return false;
    }

    static boolean toEnd(RingLineup g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** The ring laid by hand: seat i at place i with the i-th number of {@code nums} (X for the X). Nothing said, nobody swapped, nobody doubted; the bots' job that was open is dropped. */
    static void lay(RingLineup g, String nums) {
        g.busy = false;
        for (int s = 0; s < P; s++) {
            g.ring[s] = g.at[s] = s;
            g.num[s] = nums.charAt(s) == 'X' ? X : nums.charAt(s) - '0';
            g.claim[s] = UNK;
            g.done[s] = g.declined[s] = false;
            g.since[s] = 0;
            for (int t = 0; t < P; t++) {
                g.doubt[s][t] = false;
                g.pact.trust[s][t] = 0;
                g.pact.grudge[s][t] = false;
            }
        }
    }

    /** Every bot has said its number, and said the truth. */
    static void allSaid(RingLineup g, boolean person) {
        for (int s = person ? 0 : 1; s < P; s++) g.claim[s] = g.num[s];
    }

    /** The numbers round the ring, from place 0. */
    static String nums(RingLineup g) {
        String s = "";
        for (int i = 0; i < P; i++) s += g.num[g.ring[i]] == X ? "X" : "" + g.num[g.ring[i]];
        return s;
    }

    static String seats(RingLineup g) {
        String s = "";
        for (int i = 0; i < P; i++) s += g.ring[i];
        return s;
    }

    static String places(RingLineup g) {
        String s = "";
        for (int i = 0; i < P; i++) s += (i == 0 ? "" : " ") + g.place(i);
        return s;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(RingLineup g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** What the round has come to, as text: the numbers, the seating, what was said, doubted and promised. */
    static String state(RingLineup g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.round).append('/').append(g.turnNo).append('/').append(nums(g)).append('/').append(seats(g)).append('/').append(g.shown).append('/').append(g.end).append('/').append(g.cWhom).append(' ');
        for (int x = 0; x < P; x++) {
            s.append(g.claim[x]).append('|').append(g.moves[x]).append('|');
            for (int t = 0; t < P; t++) s.append(g.doubt[x][t] ? 1 : 0).append(g.pact.trust[x][t] + 3);
            s.append(' ');
        }
        Pact p = g.pact;
        for (int i = 0; i < p.np; i++) s.append(p.from[i]).append('>').append(p.to[i]).append(' ').append(Pact.kind(p.offer[i])).append(p.state[i]).append(p.told[i]).append(' ').append(p.roll[i]).append(',');
        return s.toString();
    }

    /** Every number but seat {@code keep}'s is handed one seat on behind everyone's back. Returns how many seats now hold another number. */
    static int handRound(RingLineup g, int keep) {
        int[] seats = new int[P];
        int n = 0, moved = 0;
        for (int s = 0; s < P; s++) if (s != keep) seats[n++] = s;
        int firstNum = g.num[seats[0]];
        for (int i = 0; i < n; i++) {
            int next = i + 1 < n ? g.num[seats[i + 1]] : firstNum;
            if (next != g.num[seats[i]]) moved++;
            g.num[seats[i]] = next;
        }
        return moved;
    }

    static int turns(RingLineup g) {
        return g.tally[YES] + g.tally[NO] + g.tally[PASS];
    }

    /** A round of bots at {@code lvl}, stopped as the turn after the {@code stop}-th is about to begin. */
    static RingLineup upTo(long seed, int lvl, int stop) {
        RingLineup g = game(seed, lvl, lvl);
        for (int n = 0; n < CAP && !g.over && !(turns(g) == stop && g.phase == P_DONE && g.wait == 1); n++) tick(g);
        return g;
    }

    /**
     * A round in which the person lets every turn go by and says no to every ask, stopped at the first moment from
     * round {@code from} on that is of {@code kind}: 0 the person's turn, 1 a bot asks the person, 2 two others have
     * just swapped, 3 a showing. Null if the round ended first.
     */
    static RingLineup idle(long seed, int lvl, int from, int kind) {
        RingLineup g = game(seed, -1, lvl);
        for (int n = 0; n < CAP && !g.over; n++) {
            if (g.busy) PlayCheck.turn(g);
            if (g.round >= from && (kind == 0 && g.phase == P_MINE || kind == 1 && g.phase == P_ASKME || kind == 2 && g.phase == P_DONE && g.oRes == YES && g.oFrom > 0 && g.oTo > 0
                || kind == 3 && g.phase == P_SHOW)) return g;
            if (g.phase == P_MINE || g.phase == P_ASKME) press(g, '1');
            else PlayCheck.turn(g);
        }
        return null;
    }

    /** Behind the person's back: the bots' numbers handed round, and whom they doubt made up. */
    static int hide(RingLineup g) {
        int moved = handRound(g, 0);
        for (int s = 1; s < P; s++) for (int t = 0; t < P; t++) g.doubt[s][t] = (s * 3 + t) % 4 == 0;
        return moved;
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '*', '0', '9', '1', '3', '7', '6'};

    /** One loop turn with, one time in three, a key from {@code keys}. */
    static void step(RingLineup g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.over) press(g, c);
        if (!g.over) tick(g);
    }

    // ---- 100 rounds of bots ----
    /** {딱 다섯으로 끝난 판, 첫 자리 등수 합, 첫 자리 1등, 맞바꾸기, 틱 합, 약속 수, 깨진 약속, 말한 번호, 거짓 번호, 가장 긴 판, 안 끝난 판, 한 판 약속 최대, 첫 자리가 X 로 끝남, X 가 꼴찌인 판, 길이가 어긋난 보여 주기}. */
    static int[] run(int me, int others, boolean muted, boolean start, int[] rounds, int[] xAt) {
        int[] v = new int[15];
        for (int seed = 1; seed <= 100; seed++) {
            RingLineup g = game(seed, me, others, muted, start);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                int was = g.phase;
                PlayCheck.turn(g);
                if (g.phase == P_SHOW && was != P_SHOW && (g.shown != g.longest() || painted(g).indexOf("지금 가장 긴 줄 " + g.longest() + "명") < 0)) v[14]++;
            }
            if (!g.over) {
                v[10]++;
                continue;
            }
            if (g.end == FIVE) {
                v[0]++;
                if (rounds != null) rounds[g.round - 1]++;
            }
            v[1] += g.place(0);
            if (g.place(0) == 1) v[2]++;
            v[3] += g.swaps;
            v[4] += ticks;
            v[5] += g.pact.np;
            for (int p = 0; p < g.pact.np; p++) if (g.pact.state[p] == Pact.BROKEN) v[6]++;
            for (int s = 0; s < P; s++) {
                if (g.claim[s] >= 0) v[7]++;
                if (g.claim[s] >= 0 && g.claim[s] != g.num[s]) v[8]++;
            }
            v[9] = Math.max(v[9], ticks);
            v[11] = Math.max(v[11], g.pact.np);
            if (g.xSeat == 0) v[12]++;
            if (g.place(g.xSeat) == P) v[13]++;
            if (xAt != null) xAt[g.xSeat]++;
        }
        return v;
    }

    /** One seat at {@code lvl} among nine at {@code others}, at every seat in turn, 100 rounds a seat: {등수 합, 1등, 줄에 든 판, X 로 끝난 판} of that seat over the 1000 rounds. */
    static int[] around(int lvl, int others, boolean muted) {
        int[] v = new int[4];
        for (int at = 0; at < P; at++) for (int seed = 1; seed <= 100; seed++) {
            RingLineup g = new RingLineup();
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i == at ? lvl : others;
            g.mute[at] = muted;
            g.start(seed, b);
            toEnd(g);
            v[0] += g.place(at);
            if (g.place(at) == 1) v[1]++;
            if (g.lined[at]) v[2]++;
            if (g.xSeat == at) v[3]++;
        }
        return v;
    }

    static String who(int me, int others) {
        return me == others ? Hub.LEVELS[me] + " 열" : Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 아홉";
    }

    static String list(int[] a) {
        String s = "";
        for (int i = 0; i < a.length; i++) s += (i == 0 ? "" : " ") + a[i];
        return s;
    }

    static String series(int me, int others) {
        int[] rounds = new int[ROUNDS], v = run(me, others, false, false, rounds, null);
        return who(me, others) + " 100판: 딱 다섯으로 끝난 판 " + v[0] + " (끝난 라운드 1 ~ 12: " + list(rounds) + "), 첫 자리 평균 " + avg(v[1]) + "등, 1등 " + v[2] + "번, X 로 끝남 " + v[12] + "번, 맞바꾸기 평균 " + avg(v[3]) + "번, 말한 번호 " + v[7] + "개 가운데 거짓 "
            + v[8] + "개, 약속 " + v[5] + "건 가운데 깨진 것 " + v[6] + "건 (한 판 최대 " + v[11] + "건), 판 길이 평균 " + v[4] / 100 + "틱" + (v[10] + v[14] > 0 ? ", 안 끝난 판 " + v[10] + ", 길이가 어긋난 보여 주기 " + v[14] : "");
    }

    // ---- the key list ----
    /** The key list after its first line (which goes from the logo to the round), as tokens: the copy this check keeps. */
    static String[] listKept() {
        StringBuffer b = new StringBuffer();
        b.append("STAR:0.8 NUM5:0.8 NUM5:2.4 HASH:1 HASH:0.6 NUM0:1 NUM0:0.6 ");
        b.append("NUM6:0.4 NUM6:0.4 STAR:0.6 NUM5:0.6 NUM8:0.4 NUM8:0.4 NUM5:2.2 ");
        for (int i = 0; i < 120; i++) b.append("NUM1:1 NUM6:1 ");
        for (int i = 0; i < 11; i++) b.append("WAIT:3 ");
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

    /** Plays the list on a round of {@code seed}: every key, then a tick for each tenth of a second after it. {ticks to the opening of the numbers, steps that began while they were being opened, 1 if the round ended, 5s that fell on a round already over}. */
    static int[] playList(String[] list, long seed, int lvl) {
        RingLineup g = game(seed, -1, lvl);
        int ticks = 0, opening = 0, openedAt = -1, late = 0;
        for (int i = 0; i < 20; i++, ticks++) tick(g); // the two seconds after the 5 that started the round
        for (int i = 0; i < list.length; i++) {
            String[] k = list[i].split(":");
            if (g.phase == P_OPEN) opening++;
            if (g.over && k[0].equals("NUM5")) late++;
            if (!g.over && !k[0].equals("WAIT")) press(g, k[0].equals("STAR") ? '*' : k[0].equals("HASH") ? '#' : k[0].charAt(3));
            for (int t = Math.round(Float.parseFloat(k[1]) * 10); t > 0 && !g.over; t--, ticks++) {
                tick(g);
                if (g.phase == P_OPEN && openedAt < 0) openedAt = ticks;
            }
        }
        return new int[] {openedAt, opening, g.over ? 1 : 0, late};
    }

    /** A whole round with the person's keys on every turn: a number asked, an agreement, its own number said, then an ask. Everything the promises came to. */
    static String scripted(long seed) {
        RingLineup g = game(seed, -1, Game.NORMAL);
        for (int turn = 0; turn < 8 && to(g, P_MINE); turn++) {
            for (int i = 0; i < turn % 4; i++) press(g, '6');
            press(g, '*');
            press(g, '5');
            press(g, '5'); // the first line listed
            press(g, '*');
            press(g, '5');
            press(g, '8');
            press(g, '5'); // the second
            if (turn == 2) {
                press(g, '*');
                press(g, '5');
                press(g, '2');
                press(g, '5'); // the last: its own number, made up
            }
            if (turn % 3 == 2) press(g, '1');
            else press(g, '5');
        }
        return (toEnd(g) ? "" : "안 끝남 ") + state(g);
    }

    /** One laid ring read by the game: the longest line, and the five if there is one with the number of its third seat. */
    static String read(String nums) {
        RingLineup g = game(3, Game.EASY, Game.EASY);
        lay(g, nums);
        int n = g.longest(), f = g.five();
        g.finish(f >= 0 ? FIVE : TWELVE);
        return nums + " " + n + "명" + (f >= 0 ? " 다섯(가운데 " + g.num[g.mid] + "번)" : "") + ", ";
    }

    public static void main(String[] args) {
        // ---- (1) what a line is ----
        String lines = read("34567X1928") + read("76543X1982") + read("78912X5364") + read("123X456978") + read("123456X978") + read("123456789X") + read("21435X6879");
        RingLineup g = game(3, Game.EASY, Game.EASY);
        lay(g, "78912X5364");
        g.phase = P_SHOW;
        g.fiveAt = g.five();
        g.wait = 1;
        PlayCheck.tick(g); // the showing is over: a five ends the round
        boolean ends = g.phase == P_OPEN && g.end == FIVE && g.num[g.mid] == 9;
        g = game(3, Game.EASY, Game.EASY);
        lay(g, "123456X978");
        g.phase = P_SHOW;
        g.fiveAt = g.five();
        g.second = true;
        g.wait = 1;
        PlayCheck.tick(g); // six in a row: the round goes on
        ok(ends && g.end == 0 && g.round == 2 && !g.over
            && lines.equals("34567X1928 5명 다섯(가운데 5번), 76543X1982 5명 다섯(가운데 5번), 78912X5364 5명 다섯(가운데 9번), 123X456978 3명, 123456X978 6명, 123456789X 9명, 21435X6879 2명, "),
            "(1) 이어짐 판정: 번호가 한쪽으로 1씩 커지는 이웃이 줄이다(시계 방향이든 반대든). 9 다음은 1 이고, X 는 줄을 끊고, 여섯은 다섯으로 안 치고, 차례가 안 맞는 다섯은 줄이 아니다 (둥근 자리 순서대로 번호 → 가장 긴 줄: " + lines
                + "딱 다섯이 뜬 보여 주기에서 판이 끝나고 여섯이면 다음 라운드로 간다)");

        // ---- (2) the numbers go round ----
        g = game(3, Game.EASY, Game.EASY);
        lay(g, "456789X132");
        g.claim[0] = 4;
        g.claim[5] = 9;
        g.claim[6] = 3; // the X passes itself off as 3
        int was = g.longest(), fiveWas = g.five();
        g.rotate();
        String turned = nums(g);
        boolean said = g.claim[0] == 5 && g.claim[5] == X && g.claim[6] == 4 && g.claim[1] == UNK;
        int now = g.longest();
        g.finish(FIVE);
        boolean lastIsOld9 = g.xSeat == 5 && g.place(5) == P && g.place(6) != P;
        int checked = 0;
        boolean flow = true;
        for (int seed = 1; seed <= 12; seed++) { // and in rounds played: every seat's number a round later
            RingLineup r = game(seed, Game.EASY, Game.EASY);
            int[] first = r.num.clone();
            for (int n = 0; n < CAP && !r.over && r.round < 3; n++) PlayCheck.turn(r);
            if (r.over) continue;
            checked++;
            for (int s = 0; s < P; s++) flow &= r.num[s] == RingLineup.next(RingLineup.next(first[s]));
        }
        ok(turned.equals("56789X1243") && was == 6 && fiveWas < 0 && now == 5 && said && lastIsOld9 && flow && checked >= 8 && RingLineup.next(9) == X && RingLineup.next(X) == 1 && RingLineup.next(1) == 2,
            "(2) 번호 돌기: 새 라운드에 모두 +1, 9 는 X 가 되고 X 는 1 이 된다: 456789X132 → " + turned + " (여섯이던 줄이 9 가 빠져 딱 다섯이 되고, 방금 X 가 된 자리가 꼴찌다). 말한 번호도 따라 오른다(4 → 5, 9 → X, X 가 지어낸 3 → 4). 돌려 본 " + checked
                + "판에서 3라운드의 번호는 모든 자리가 처음 번호의 두 칸 뒤다");

        // ---- (3) both must say yes ----
        g = game(3, Game.EASY, Game.EASY);
        lay(g, "123X586479");
        g.oFrom = 1;
        g.oTo = 2;
        g.conclude(NO);
        boolean stays = seats(g).equals("0123456789") && g.declined[2] && !g.done[1] && !g.done[2] && g.swaps == 0;
        g.oFrom = 7;
        g.oTo = 5;
        g.conclude(YES);
        boolean swapped = seats(g).equals("0123476589") && nums(g).equals("123X546879") && g.at[7] == 5 && g.at[5] == 7 && g.done[7] && g.done[5] && g.swaps == 1 && g.oRes == YES;
        g.oFrom = 5;
        g.oTo = 1;
        g.conclude(YES); // seat 5 has swapped this round: the yes comes to nothing
        boolean once = g.oRes == NO && seats(g).equals("0123476589") && !g.may(5, 1) && !g.may(1, 7) && g.may(1, 2) && g.swaps == 1;
        boolean never = true, weighs = true;
        int picks = 0;
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) { // a bot whose every seat but one has swapped asks that one or nobody
            RingLineup b = game(9, lvl, lvl);
            lay(b, "123X586479");
            allSaid(b, true);
            for (int t = 1; t < P; t++) if (t != 6) b.done[t] = true;
            for (int r = 0; r < 1000; r += 7, picks++) never &= b.pick(0, r) == 6 || b.pick(0, r) == -1;
            if (lvl == Game.EASY) continue;
            for (int t = 1; t < P; t++) b.done[t] = false;
            // seat 7 (4) and seat 5 (8) both sit better swapped: 5 4 6 and 6 8 7. Seat 1 (2) sits in 9 1 2 3 and would lose
            for (int r = 0; r < 100; r += 7) weighs &= b.delta(7, 7, 5) > 0 && b.delta(5, 7, 5) > 0 && b.takes(5, 7, r) && b.delta(1, 5, 1) < 0 && !b.takes(1, 5, r);
        }
        g = game(5, -1, Game.NORMAL);
        boolean mine = to(g, P_MINE);
        g.done[g.cWhom] = true;
        String before = seats(g);
        int doneTurns = turns(g);
        press(g, '5');
        boolean deaf = mine && g.phase == P_MINE && turns(g) == doneTurns && seats(g).equals(before) && painted(g).indexOf("이미 바꿨어요") >= 0;
        int keyed = 0;
        boolean keys = true;
        for (int seed = 1; seed <= 40 && keyed < 4; seed++) { // a bot asks the person: 1 leaves the seating, 5 swaps the two
            for (int yes = 0; yes < 2; yes++) {
                RingLineup r = game(seed, -1, Game.NORMAL);
                if (!to(r, P_ASKME)) continue;
                before = seats(r);
                int f = r.oFrom, pf = r.at[f], p0 = r.at[0];
                press(r, yes == 1 ? '5' : '1');
                keys &= yes == 1 ? r.oRes == YES && r.at[0] == pf && r.at[f] == p0 && r.done[0] && r.done[f] : r.oRes == NO && seats(r).equals(before) && r.declined[0] && !r.done[0];
                keyed++;
            }
        }
        ok(stays && swapped && once && never && weighs && deaf && keys && keyed >= 4,
            "(3) 서로 좋아야 바꿈: 싫다고 하면 앉은 순서가 그대로이고, 좋다고 해야 둘의 자리만 바뀐다(번호는 사람을 따라간다: 123X586479 → " + "123X546879). 한 라운드에 한 사람 한 번이라 이미 바꾼 자리와는 좋다고 해도 안 바뀐다. 봇은 제게 득인 청만 받고 잃는 청은 싫다고 하며, 이미 바꾼 자리에는 청하지 않는다 (뽑아 본 수 "
                + picks + "). 내가 이미 바꾼 자리에 5 를 눌러도 아무 일도 없고, 봇의 청에 1 이면 그대로, 5 면 바뀐다 (" + keyed + "번)");

        // ---- (4) the third of the five is first ----
        g = game(3, Game.NORMAL, Game.NORMAL);
        lay(g, "34567X1928");
        g.finish(FIVE);
        String fiveRanks = places(g);
        int widest = 0;
        boolean third = g.mid == 2 && g.note(2).startsWith("5번 셋째 ") && g.note(0).startsWith("3번 줄 ") && g.note(5).startsWith("X ") && g.note(8).startsWith("2번 ");
        for (int t = 0; t < 4; t++) for (int s = 0; s < P; s++) {
            g.pact.temper[s] = t;
            widest = Math.max(widest, Font.getDefaultFont().stringWidth(g.note(s)));
        }
        int openTicks = 0;
        boolean shut = g.opened() == 1 && g.isOpen(6) && !g.isOpen(5) && !g.isOpen(7); // the place after the X's first, the X last
        while (!g.over && openTicks < 1000) {
            PlayCheck.turn(g);
            openTicks++;
        }
        RingLineup back = game(3, Game.NORMAL, Game.NORMAL);
        lay(back, "76543X1982");
        back.finish(FIVE);
        RingLineup twelve = game(3, Game.NORMAL, Game.NORMAL);
        lay(twelve, "123X456978");
        twelve.finish(TWELVE);
        RingLineup person = game(3, -1, Game.NORMAL);
        lay(person, "567X192834"); // 3 4 5 6 7 across the top of the ring: the person holds the third number
        person.finish(FIVE);
        ok(third && fiveRanks.equals("2 2 1 2 2 10 6 6 6 6") && back.mid == 2 && places(back).equals("2 2 1 2 2 10 6 6 6 6") && twelve.mid == -1 && twelve.best == 3 && places(twelve).equals("1 1 1 10 1 1 1 7 7 7")
            && person.mid == 0 && person.place(0) == 1 && person.note(0).equals("5번 셋째") && person.score() == P && person.scoreText(P).equals("1등") && widest <= 84,
            "(4) 가운데 = 셋째: 3 4 5 6 7 이 나란히 앉으면 셋째(5번)가 1등, 나머지 넷이 2등, 그 밖이 6등, X 가 10등이다: " + fiveRanks + " (반대 방향으로 커지는 줄도 같다). 열두 라운드를 채우면 가장 긴 줄(3명짜리 두 줄)에 든 여섯이 1등, 그 밖이 7등, X 가 10등: "
                + places(twelve) + ". 결과 카드의 한 줄은 가장 넓어도 " + widest + "px 이다");
        ok(shut && g.over && openTicks == RingLineup.OPEN_T && openTicks >= 70 && g.opened() == P && painted(twelve).indexOf("열두 라운드가 끝났어요") >= 0,
            "    밝히는 연출: 판이 끝나면 번호를 X 다음 자리부터 " + RingLineup.OPEN_EACH + "틱마다 하나씩 열고(X 가 맨 끝), 다섯 줄과 가운데와 X 를 짚고, " + RingLineup.TEMPER_AT + "틱부터 성향 두 글자를 보인 뒤 " + openTicks + "틱에 결과 카드로 넘어간다");

        // ---- (5) only the length is shown ----
        g = game(5, -1, Game.NORMAL);
        to(g, P_MINE);
        lay(g, "132X586479");
        g.shown = g.longest();
        String head = "지금 가장 긴 줄 " + g.shown + "명";
        boolean atShow = g.shown == 2 && painted(g).indexOf(head) >= 0;
        g.oFrom = 1;
        g.oTo = 2;
        g.conclude(YES); // 9 1 2 3 now sit in a row: nobody is told until the next showing
        boolean kept = g.longest() == 4 && g.shown == 2 && painted(g).indexOf(head) >= 0 && painted(g).indexOf("긴 줄 4명") < 0;
        g.turnNo = P - 1; // the last turn of the round is done: the length is taken and shown again
        to(g, P_SHOW);
        boolean again = g.shown == 4 && g.second && g.seen[g.nseen - 1] == 4 && painted(g).indexOf("지금 가장 긴 줄 4명") >= 0;
        int[] shows = run(Game.NORMAL, Game.NORMAL, false, false, null, null);
        ok(atShow && kept && again && shows[14] == 0 && shows[10] == 0,
            "(5) 길이만 공개: 화면 위의 「지금 가장 긴 줄 n명」은 보여 주기 때 잰 수다. 자리를 바꿔 줄이 2명에서 4명이 돼도 다음 보여 주기 전에는 2명 그대로이고, 라운드의 차례가 끝나면 4명으로 다시 뜬다. 보통 열 100판의 모든 보여 주기에서 그 수가 실제 가장 긴 줄과 같았다 (남의 번호는 아래 「정보 구조」)");

        // ---- clocks ----
        g = game(5, -1, Game.NORMAL);
        to(g, P_MINE);
        before = seats(g);
        int ticks = 0;
        while (g.phase == P_MINE && ticks < 1000) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean passed = ticks == RingLineup.MINE_T && g.oRes == PASS && seats(g).equals(before);
        int asked = -1;
        for (int seed = 1; seed <= 20 && asked < 0; seed++) {
            g = game(seed, -1, Game.NORMAL);
            if (!to(g, P_ASKME)) continue;
            before = seats(g);
            asked = 0;
            while (g.phase == P_ASKME && asked < 1000) {
                PlayCheck.turn(g);
                asked++;
            }
            if (g.oRes != NO || !seats(g).equals(before) || !g.declined[0]) asked = -2;
        }
        ok(passed && asked == RingLineup.ASK_T, "    시간 초과: 내 차례 " + RingLineup.MINE_T + "틱이 지나면 아무에게도 청하지 않고 넘어가고, 봇이 바꾸자고 한 것은 " + RingLineup.ASK_T + "틱 안에 답하지 않으면 거절이다 (앉은 순서는 그대로)");
        int longest = 0, asks = 0, fives = 0;
        boolean ended = true;
        for (int seed = 1; seed <= 30; seed++) {
            g = game(seed, -1, seed % 3);
            ticks = 0;
            while (!g.over && ticks < CAP) {
                if (g.busy) PlayCheck.turn(g);
                int phaseWas = g.phase;
                PlayCheck.turn(g);
                ticks++;
                if (phaseWas != P_ASKME && g.phase == P_ASKME) asks++;
            }
            ended &= g.over && g.moves[0] == 0;
            if (g.end == FIVE) fives++;
            longest = Math.max(longest, ticks);
        }
        int most = ROUNDS * (2 * RingLineup.SHOW_T + RingLineup.MINE_T + RingLineup.PASS_T + RingLineup.OFFER_T + RingLineup.ASK_T + RingLineup.DONE_ME_T + (P - 2) * (RingLineup.OFFER_T + RingLineup.DONE_T)) + RingLineup.OPEN_T;
        ok(ended && longest <= most && most <= 3600, "    시간 초과: 아무 키도 누르지 않아도 판이 끝난다. 서른 판(세 수준)에서 가장 긴 판 " + longest + "틱 (" + longest / 600 + "분 " + longest % 600 / 10 + "초), 딱 다섯으로 끝난 판 " + fives + ", 봇이 내게 청한 것 " + asks
            + "번. 상한은 열두 라운드마다 보여 주기 두 번, 내 차례, 내게 온 청 한 번(싫다고 한 자리에는 그 라운드에 다시 청하지 않는다), 봇 차례 여덟 번을 더하고 밝히는 연출을 더한 " + most + "틱이다");

        // ---- what is hidden: a bot's reckoning ----
        int compared = 0, moved = 0, seats = 0, endsApart = 0;
        boolean blind = true;
        for (int seed = 1; seed <= 12; seed++) {
            int lvl = seed % 2 == 0 ? Game.HARD : Game.NORMAL, stop = 3 + 2 * seed;
            RingLineup a = upTo(seed, lvl, stop);
            String endA = null;
            for (int s = 0; s < P && !a.over; s++) {
                RingLineup b = upTo(seed, lvl, stop);
                moved += handRound(b, s);
                seats++;
                for (int t = 0; t < P; t++) {
                    if (t == s) continue;
                    blind &= a.bel(s, t) == b.bel(s, t) && a.delta(s, s, t) == b.delta(s, s, t);
                    compared += 2;
                    for (int r = 0; r < 100; r += 11, compared += 3) blind &= a.takes(s, t, r) == b.takes(s, t, r) && a.tell(s, TELL, true, r) == b.tell(s, TELL, true, r) && a.tell(s, TELL, false, r) == b.tell(s, TELL, false, r);
                    for (int k = 0; k < 2; k++, compared += 4)
                        blind &= a.gain(s, t, k == 0, TELL, true) == b.gain(s, t, k == 0, TELL, true) && a.gain(s, t, k == 0, SWAP, true) == b.gain(s, t, k == 0, SWAP, true)
                            && a.gain(s, t, k == 0, TELL, false) == b.gain(s, t, k == 0, TELL, false) && a.gain(s, t, k == 0, SWAP, false) == b.gain(s, t, k == 0, SWAP, false);
                }
                for (int r = 0; r < 1000; r += 37, compared++) blind &= a.pick(s, r) == b.pick(s, r);
                if (endA == null) {
                    RingLineup c = upTo(seed, lvl, stop);
                    toEnd(c);
                    endA = places(c);
                }
                toEnd(b);
                if (!endA.equals(places(b))) endsApart++;
            }
        }
        int sliced = 0;
        boolean whole = true;
        for (int seed = 1; seed <= 20; seed++) { // a bot's turn is thought out a seat a call: it comes to what pick() says in one go
            RingLineup r = game(seed, seed % 2 == 0 ? Game.HARD : Game.NORMAL, 1 + seed % 2);
            int phaseWas = -1;
            while (!r.over) {
                if (r.busy) PlayCheck.turn(r);
                if (r.phase == RingLineup.P_OFFER && phaseWas != RingLineup.P_OFFER) {
                    whole &= r.pick(r.oFrom, r.pr) == r.oTo;
                    sliced++;
                }
                phaseWas = r.phase;
                PlayCheck.turn(r);
            }
        }
        ok(blind && whole && sliced > 300 && seats >= 60 && moved == 9 * seats && endsApart > seats / 2,
            "정보 구조: 봇의 판단 입력에 남의 번호가 없다. 열두 판의 " + seats + "자리에서, 봇 하나만 빼고 나머지 아홉 자리의 번호를 옆 자리 것으로 몰래 돌려도(바뀐 번호 " + moved + "개) 그 봇이 남을 몇 번으로 여기는지, 청하는 상대, 받을지 말지, 값어치, 대는 번호, 약속의 셈이 같다 (견준 판단 " + compared
                + "개). 봇은 제 번호와 모두가 들은 번호와 공개된 길이만 읽는다. 돌린 판을 끝까지 두면 끝은 달라진다 (등수가 달라진 것 " + endsApart + "번). 봇의 차례 계산은 한 번에 한 자리씩 나눠 하는데, 스무 판의 청 " + sliced + "번이 한 번에 셈한 것과 같다");

        // ---- what is hidden: the person's screen ----
        int apartScreens = 0, screens = 0, hiddenNums = 0, shown = 0, rounds = 0;
        for (int seed = 1; seed <= 8; seed++) {
            for (int kind = 0; kind < 4; kind++) for (int from = 1; from <= 5; from += 2) {
                RingLineup a = idle(seed, seed % 3, from, kind), b = idle(seed, seed % 3, from, kind);
                if (a == null || b == null) continue;
                hiddenNums += hide(b);
                if (!painted(a).equals(painted(b))) apartScreens++;
                screens++;
                String over = "##006*5*"; // the record of swaps up and down, the rumours up and down, the choice moved, the talk opened, a seat picked, the talk shut
                for (int k = 0; k < over.length(); k++, screens++) {
                    press(a, over.charAt(k));
                    press(b, over.charAt(k));
                    if (!painted(a).equals(painted(b))) apartScreens++;
                }
                if (kind == 3 && painted(a).indexOf("지금 가장 긴 줄 " + a.shown + "명") < 0) apartScreens++;
            }
            RingLineup a = idle(seed, seed % 3, 2, 3), b = idle(seed, seed % 3, 2, 3);
            if (a == null || b == null) continue;
            hide(b);
            rounds++;
            if (!painted(a).equals(painted(b))) apartScreens++;
            a.finish(TWELVE); // the round is cut short here in both: the numbers are opened
            b.finish(TWELVE);
            toEnd(a);
            toEnd(b);
            if (!painted(a).equals(painted(b))) shown++;
        }
        ok(apartScreens == 0 && screens >= 500 && hiddenNums > 500 && rounds >= 6 && shown == rounds,
            "정보 구조: 내 화면에 남의 번호가 없다. 봇 아홉의 번호를 돌리고(바뀐 번호 " + hiddenNums + "개) 봇들의 의심을 바꿔 넣어도 보여 주기, 내 차례, 봇이 내게 청한 화면, 남들끼리 바꾼 화면, 횟수판과 소문과 말 걸기 창이 글자와 칠까지 같다 (화면 " + screens
                + "장: 길이와 앉은 순서와 말한 번호만, 어긋난 화면 " + apartScreens + "장). 번호를 밝히는 화면부터 달라진다 (" + shown + "/" + rounds + "판)");

        // ---- what a word is worth ----
        g = game(11, -1, Game.NORMAL);
        to(g, P_SHOW);
        lay(g, "1234X56789"); // the bear 2, the rabbit 3, the fox the X
        Pact p = g.pact;
        p.temper[1] = Pact.LOYAL;
        p.temper[2] = Pact.CALC;
        p.temper[4] = Pact.CALC;
        boolean answered = p.ask(0, 1, TELL) == Pact.YES;
        int p1 = p.last;
        answered &= p.ask(0, 2, TELL) == Pact.YES;
        int p2 = p.last;
        answered &= p.ask(0, 4, TELL) == Pact.YES;
        int p4 = p.last, lie = p.told[p4], holder = lie % P; // seat i holds i + 1 up to the X at seat 4, i from there on
        if (lie < 5) holder = lie - 1;
        RingLineup loyalX = game(11, -1, Game.NORMAL);
        to(loyalX, P_SHOW);
        lay(loyalX, "1234X56789");
        loyalX.pact.temper[4] = Pact.LOYAL;
        boolean invents = loyalX.pact.ask(0, 4, TELL) == Pact.YES && loyalX.pact.keeps(loyalX.pact.last, 4) && loyalX.claim[4] >= 1 && loyalX.claim[4] <= 9;
        int kepts = 0, brokens = 0;
        boolean asSaid = true;
        for (int seed = 1; seed <= 40; seed++) { // every bot that has said nothing yet, whatever it is like: its word is its number exactly when it keeps its word and has one
            RingLineup r = game(seed, -1, Game.NORMAL);
            to(r, P_SHOW);
            for (int t = 1; t < P; t++) {
                if (r.claim[t] >= 0 || r.pact.ask(0, t, TELL) != Pact.YES) continue;
                int q = r.pact.last;
                boolean keeps = r.pact.keeps(q, t) && r.num[t] != X;
                asSaid &= keeps == (r.pact.told[q] == r.num[t]) && r.claim[t] == r.pact.told[q];
                if (keeps) kepts++;
                else brokens++;
            }
        }
        ok(answered && p.keeps(p1, 1) && p.told[p1] == 2 && g.claim[1] == 2 && p.keeps(p2, 2) && p.told[p2] == 3 && !p.keeps(p4, 4) && lie >= 1 && lie <= 9 && lie != 2 && lie != 3 && g.claim[4] == lie && g.num[holder] == lie
            && p.trust[holder][4] == -2 && invents && asSaid && kepts > 100 && brokens > 20,
            "약속의 뜻: 「번호 알려 줘요」에 말을 지키는 자리(의리형 곰, 계산형 토끼)는 제 번호를 말하고(2번, 3번), 깨기로 한 자리(X 인 계산형 여우)는 반대로 간다 — 아무도 말하지 않은 번호를 지어낸다(" + lie + "번). 그 번호를 정말 든 자리는 그 자리에서 알아채 믿음이 -2 다. X 는 의리형이어도 댈 번호가 없어 지어낸다. 마흔 판에서 물어본 "
                + (kepts + brokens) + "자리 모두, 지키는 자리(" + kepts + ")는 제 번호를 댔고 깨는 자리와 X(" + brokens + ")는 다른 번호를 댔다");

        // ---- a lie comes out ----
        boolean[] all = new boolean[2], one = new boolean[2];
        for (int lvl = Game.NORMAL; lvl <= Game.HARD; lvl++) {
            g = game(11, lvl, lvl);
            lay(g, "1234X97586");
            for (int s = 0; s < 4; s++) g.claim[s] = g.num[s];
            g.claim[4] = 5; // the X passes itself off as 5: 1 2 3 4 5 by what was said, four in a row by the length
            g.since[4] = 1; // and it came to its place last
            g.phase = P_DONE;
            g.turnNo = P - 1;
            g.wait = 1;
            to(g, P_SHOW);
            all[lvl - 1] = g.shown == 4 && g.doubt[1][0] && g.doubt[1][2] && g.doubt[1][3] && g.doubt[1][4];
            one[lvl - 1] = g.shown == 4 && !g.doubt[1][0] && !g.doubt[1][2] && !g.doubt[1][3] && g.doubt[1][4] && g.bel(1, 4) == UNK && g.bel(1, 2) == 3;
        }
        g = game(11, Game.NORMAL, Game.NORMAL);
        lay(g, "1234X97586");
        g.claim[7] = 5;
        g.claim[4] = 5; // two seats say 5
        boolean two = g.twice(4) && g.twice(7) && !g.twice(1) && g.bel(1, 4) == UNK && g.bel(1, 7) == UNK && g.bel(4, 7) == 5 && g.bel(7, 4) == UNK;
        ok(all[0] && !one[0] && one[1] && !all[1] && two,
            "거짓이 들키는 길: 말한 번호대로면 1 2 3 4 5 다섯인데 뜬 길이가 4명이면 그 줄에 거짓말이 있다. 보통은 그 줄의 남을 모두 안 믿고, 어려움은 맨 나중에 그 줄에 온 자리(X)만 안 믿는다. 같은 번호를 둘이 말하면 남들은 둘 다 안 믿고, 정말 그 번호인 자리는 상대가 거짓말인 줄 안다");

        // ---- what an agreement is worth ----
        String[] hows = {"의리형", "변덕형(깨는 수)", "계산형", "계산형, 약속 없음", "계산형, 득이 되는 자리"};
        int[] tempers = {Pact.LOYAL, Pact.FICKLE, Pact.CALC, Pact.CALC, Pact.CALC}, took = new int[5], stood = new int[5], trusted = new int[5];
        boolean agreed = true;
        for (int how = 0; how < 5; how++) { // 0 ~ 3: the bear sits in 1 2 3 and loses by changing places with the person; 4: it sits alone and gains
            g = game(11, -1, Game.NORMAL);
            to(g, P_MINE);
            lay(g, how == 4 ? "5712346X98" : "5123X46978");
            allSaid(g, false);
            p = g.pact;
            p.temper[1] = Pact.LOYAL;
            p.trust[1][0] = 3;
            int q = -1;
            if (how != 3) {
                agreed &= p.ask(0, 1, SWAP) == Pact.YES && g.due[p.last] == g.round + 1 && g.pending(0) && g.pending(1);
                q = p.last;
                g.due[q] = g.round; // the round it was agreed for has come
                agreed &= g.bond(0, 1) == q && g.bond(1, -1) == q;
            }
            p.temper[1] = tempers[how];
            p.trust[1][0] = 0;
            if (how == 1) p.roll[q] = 4;
            agreed &= how == 4 ? g.delta(1, 0, 1) > 0 : g.delta(1, 0, 1) < 0;
            press(g, '5');
            took[how] = g.oRes;
            stood[how] = q < 0 ? -1 : p.state[q];
            trusted[how] = p.trust[0][1];
        }
        ok(agreed && g.cWhom == 1 && took[0] == YES && stood[0] == Pact.KEPT && trusted[0] == 1 && took[1] == NO && stood[1] == Pact.BROKEN && trusted[1] == -2 && took[2] == NO && stood[2] == Pact.BROKEN && took[3] == NO
            && took[4] == YES && stood[4] == Pact.KEPT,
            "약속의 뜻: 「다음에 자리 바꿔요」를 받은 곰이 나와 바꾸면 제 줄(1 2 3)을 잃을 때 — 지키는 자리(" + hows[0] + ")는 약속대로 받고(지킨 약속, 내 믿음 +1), 깨기로 한 자리(" + hows[1] + ", " + hows[2]
                + ")는 약속과 반대로 싫다고 한다(깨진 약속, 내 믿음 -2). 약속이 없으면 싫다고 하고, 바꾸는 것이 제게도 득이면 계산형도 약속대로 받는다");
        g = game(11, Game.NORMAL, Game.NORMAL);
        lay(g, "5712346X98"); // the bear (7) sits alone; in seat 0's place it would sit next to the 8
        allSaid(g, true);
        g.round = 2;
        p = g.pact;
        p.np = 0;
        p.temper[0] = Pact.LOYAL;
        p.temper[1] = Pact.CALC;
        boolean made = p.ask(1, 0, SWAP) == Pact.YES;
        int q = p.last;
        g.due[q] = g.round;
        boolean goes = p.keeps(q, 1), turns = true;
        for (int r = 0; r < 1000; r += 13) goes &= g.pick(1, r) == 0;
        g.doubt[1][9] = true; // it no longer takes the 8's word: nothing in the swap for it any more
        for (int r = 0; r < 1000; r += 13) turns &= g.pick(1, r) != 0;
        g.oFrom = 1;
        g.oTo = 3;
        g.conclude(NO);
        ok(made && goes && turns && !p.keeps(q, 1) && p.state[q] == Pact.BROKEN && p.trust[0][1] == -2 && p.grudge[0][1] && !g.takes(0, 1, 50),
            "약속의 뜻: 「다음에 자리 바꿔요」를 건 계산형 곰은 그 맞바꾸기가 제게 값이 있는 동안에는 제 차례에 약속한 자리에 청하고, 값이 없어지면(옆에 앉을 8번의 말을 안 믿게 되면) 약속과 반대로 다른 자리에 간다. 그러면 깨진 약속이고 의리형인 상대는 믿음 -2 에 앙금이 생겨 곰의 청을 다시는 받지 않는다");

        // ---- the same seed and the same keys ----
        String first = scripted(21);
        int mineAsked = 0, at = -1;
        while ((at = first.indexOf(",0>", at + 1)) >= 0) mineAsked++;
        ok(first.equals(scripted(21)) && !first.startsWith("안 끝남") && mineAsked >= 3, "같은 시드 같은 키면 약속의 결과가 같다: 차례마다 번호를 묻고 약속하고 청한 판을 두 번 돌리면 물은 말, 들은 번호, 약속, 뽑힌 수, 믿음, 의심, 끝난 자리와 번호가 모두 같다 (내가 건 말 " + (mineAsked + 1) + "마디쯤)");
        int same = 0;
        for (int seed = 1; seed <= 6; seed++) {
            RingLineup a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < 1500 && !a.over; n++) {
                step(a, ka);
                step(b, kb);
            }
            if (state(a).equals(state(b)) && painted(a).equals(painted(b))) same++;
        }
        ok(same == 6, "결정론: 같은 시드에 같은 키를 눈 감고 1500걸음 넣은 두 판이 끝까지 같다 (번호, 앉은 순서, 말한 번호, 약속, 화면 — " + same + "/6, 예외 0)");

        // ---- the key list, as ticks ----
        String[] keptList = listKept(), disk = listOnDisk();
        boolean sameList = disk == null || java.util.Arrays.equals(keptList, disk);
        int listTicks = 20, earliest = CAP, latest = 0, fewest = CAP, over = 0, late = 0;
        for (int i = 0; i < keptList.length; i++) listTicks += Math.round(Float.parseFloat(keptList[i].split(":")[1]) * 10);
        for (int seed = 1; seed <= 20; seed++) {
            int[] v = playList(keptList, seed, Game.NORMAL);
            over += v[2];
            earliest = Math.min(earliest, v[0]);
            latest = Math.max(latest, v[0]);
            fewest = Math.min(fewest, v[1]);
            late += v[3];
        }
        ok(sameList && over == 20 && fewest >= 2 && late == 0 && listTicks + 82 <= 4200, "키 목록(" + KEY_FILE + (disk == null ? " — 여기서는 파일을 못 찾아 시험 안의 사본으로" : " — 파일과 시험 안의 사본이 같다") + ")을 틱으로 옮겨 스무 판에 넣으면 모두 끝나고 예외가 없다: 번호를 밝히기 시작하는 때 "
            + earliest / 10 + " ~ " + latest / 10 + "초, 밝히는 동안 시작되는 걸음이 적어도 " + fewest + "번, 끝난 판에 떨어진 5 는 " + late + "번, 목록 길이 " + (listTicks + 82) / 10 + "초 (첫 줄 8초 포함)");

        // ---- the table of ten: the values it started from, and the values it plays with ----
        int[] roundsWas = new int[ROUNDS], roundsNow = new int[ROUNDS], xAt = new int[P];
        int[] started = run(Game.NORMAL, Game.NORMAL, false, true, roundsWas, null), ten = run(Game.NORMAL, Game.NORMAL, false, false, roundsNow, xAt);
        int leastX = 100, mostX = 0;
        for (int s = 0; s < P; s++) {
            leastX = Math.min(leastX, xAt[s]);
            mostX = Math.max(mostX, xAt[s]);
        }
        String tenLine = "열 자리로 줄인 판 (보통 열 100판, 번호 1 ~ 9 와 X): 출발값(첫 자리에 2명 줄까지, 옆자리 번호를 묻는 비율 60%, 득실 없는 청을 늘 받음)으로는 딱 다섯으로 끝난 판 " + started[0] + ", 끝난 라운드 1 ~ 12: " + list(roundsWas) + " (둘째 라운드까지 "
            + (roundsWas[0] + roundsWas[1]) + "판), 판 길이 평균 " + started[4] / 100 + "틱. 고친 값(1명 줄까지, 35%, 믿음이나 성향이 받쳐 줄 때만 받음)으로는 딱 다섯으로 끝난 판 " + ten[0] + ", 끝난 라운드 1 ~ 12: " + list(roundsNow) + " (둘째 라운드까지 " + (roundsNow[0] + roundsNow[1])
            + "판), 열두 라운드를 채운 판 " + (100 - ten[0]) + ", 판 길이 평균 " + ten[4] / 100 + "틱, X 가 꼴찌가 된 판 " + ten[13] + ", 끝에 X 인 자리 " + list(xAt);
        ok(tenLine.equals(TEN) && ten[0] >= 60 && roundsNow[0] <= 3 && roundsNow[0] + roundsNow[1] < roundsWas[0] + roundsWas[1] && ten[13] == 100 && leastX >= 3 && mostX <= 25 && ten[10] == 0 && started[10] == 0,
            "    " + tenLine + " — 첫 라운드에 끝나는 판이 거의 없고, 열 판에 여덟 판 넘게 딱 다섯으로 끝나며, X 는 어느 자리에도 몰리지 않는다");

        // ---- the bots ----
        String[] series = {series(Game.EASY, Game.EASY), series(Game.NORMAL, Game.NORMAL), series(Game.HARD, Game.HARD), series(Game.HARD, Game.NORMAL), series(Game.NORMAL, Game.EASY), series(Game.EASY, Game.NORMAL)};
        ok(series[3].equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < series.length; i++) ok(series[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + series[i]);
        int[] h = around(Game.HARD, Game.NORMAL, false), n = around(Game.NORMAL, Game.NORMAL, false), e = around(Game.EASY, Game.NORMAL, false);
        String levels = "수준 (보통 아홉 사이의 한 자리, 그 자리를 열 자리에 돌려 가며 자리마다 100판씩 1000판): 평균 등수 어려움 " + avg((h[0] + 5) / 10) + " < 보통 " + avg((n[0] + 5) / 10) + " < 쉬움 " + avg((e[0] + 5) / 10) + ", 1등 " + h[1] + "번, " + n[1] + "번, "
            + e[1] + "번, 줄에 든 판 " + h[2] + ", " + n[2] + ", " + e[2] + ", X 로 끝난 판 " + h[3] + ", " + n[3] + ", " + e[3];
        ok(levels.equals(LEVELS) && h[0] < n[0] && n[0] < e[0],
            "    " + levels + " — 쉬움은 아무에게나 청하고 절반을 받아 제 줄을 스스로 깬다. 어려움과 보통의 차는 작다: 둘 다 같은 값어치로 청하고, 어려움은 거짓말을 더 좁게 가려내고 상대가 잃을 청을 하지 않을 뿐이다");
        int[] hm = around(Game.HARD, Game.NORMAL, true), nm = around(Game.NORMAL, Game.NORMAL, true);
        String words = "약속 있음 대 없음 (보통 아홉 사이의 한 자리, 자리마다 같은 시드 100판씩 1000판): 보통은 평균 등수 " + avg((n[0] + 5) / 10) + " 대 " + avg((nm[0] + 5) / 10) + ", 1등 " + n[1] + "번 대 " + nm[1] + "번, 줄에 든 판 " + n[2] + " 대 " + nm[2] + ". 어려움은 평균 등수 "
            + avg((h[0] + 5) / 10) + " 대 " + avg((hm[0] + 5) / 10) + ", 1등 " + h[1] + "번 대 " + hm[1] + "번, 줄에 든 판 " + h[2] + " 대 " + hm[2] + ". ";
        ok(words.equals(WORDS), "    " + words + "말을 안 하는 자리는 번호를 대지 않아 남들이 제 줄에 끼워 주지 않는다");
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    static final String TEN = "열 자리로 줄인 판 (보통 열 100판, 번호 1 ~ 9 와 X): 출발값(첫 자리에 2명 줄까지, 옆자리 번호를 묻는 비율 60%, 득실 없는 청을 늘 받음)으로는 딱 다섯으로 끝난 판 96, 끝난 라운드 1 ~ 12: 6 19 21 14 14 10 5 4 1 1 0 1 (둘째 라운드까지 25판), 판 길이 평균 454틱. 고친 값(1명 줄까지, 35%, 믿음이나 성향이 받쳐 줄 때만 받음)으로는 딱 다섯으로 끝난 판 86, 끝난 라운드 1 ~ 12: 1 6 15 14 12 13 7 8 5 2 2 1 (둘째 라운드까지 7판), 열두 라운드를 채운 판 14, 판 길이 평균 656틱, X 가 꼴찌가 된 판 100, 끝에 X 인 자리 11 8 16 8 6 8 15 14 7 7";
    static final String[] PINNED = {
        "쉬움 열 100판: 딱 다섯으로 끝난 판 6 (끝난 라운드 1 ~ 12: 0 0 1 0 0 1 0 1 2 1 0 0), 첫 자리 평균 3.56등, 1등 42번, X 로 끝남 13번, 맞바꾸기 평균 35.72번, 말한 번호 0개 가운데 거짓 0개, 약속 0건 가운데 깨진 것 0건 (한 판 최대 0건), 판 길이 평균 1340틱",
        "보통 열 100판: 딱 다섯으로 끝난 판 86 (끝난 라운드 1 ~ 12: 1 6 15 14 12 13 7 8 5 2 2 1), 첫 자리 평균 3.96등, 1등 19번, X 로 끝남 11번, 맞바꾸기 평균 7.80번, 말한 번호 890개 가운데 거짓 144개, 약속 1106건 가운데 깨진 것 202건 (한 판 최대 18건), 판 길이 평균 656틱",
        "어려움 열 100판: 딱 다섯으로 끝난 판 76 (끝난 라운드 1 ~ 12: 2 3 10 10 10 5 10 4 6 7 3 6), 첫 자리 평균 3.97등, 1등 22번, X 로 끝남 9번, 맞바꾸기 평균 8.29번, 말한 번호 922개 가운데 거짓 154개, 약속 1149건 가운데 깨진 것 214건 (한 판 최대 17건), 판 길이 평균 763틱",
        "어려움 하나와 보통 아홉 100판: 딱 다섯으로 끝난 판 86 (끝난 라운드 1 ~ 12: 2 5 13 9 16 5 10 6 4 7 5 4), 첫 자리 평균 3.83등, 1등 18번, X 로 끝남 10번, 맞바꾸기 평균 7.77번, 말한 번호 891개 가운데 거짓 143개, 약속 1107건 가운데 깨진 것 209건 (한 판 최대 19건), 판 길이 평균 710틱",
        "보통 하나와 쉬움 아홉 100판: 딱 다섯으로 끝난 판 7 (끝난 라운드 1 ~ 12: 0 0 0 1 0 0 2 0 0 0 1 3), 첫 자리 평균 3.66등, 1등 42번, X 로 끝남 12번, 맞바꾸기 평균 32.00번, 말한 번호 280개 가운데 거짓 42개, 약속 289건 가운데 깨진 것 48건 (한 판 최대 5건), 판 길이 평균 1327틱",
        "쉬움 하나와 보통 아홉 100판: 딱 다섯으로 끝난 판 83 (끝난 라운드 1 ~ 12: 1 4 14 11 16 8 7 7 6 4 4 1), 첫 자리 평균 5.53등, 1등 6번, X 로 끝남 19번, 맞바꾸기 평균 9.64번, 말한 번호 859개 가운데 거짓 129개, 약속 1055건 가운데 깨진 것 189건 (한 판 최대 19건), 판 길이 평균 708틱",
    };
    static final String WORDS = "약속 있음 대 없음 (보통 아홉 사이의 한 자리, 자리마다 같은 시드 100판씩 1000판): 보통은 평균 등수 4.20 대 4.64, 1등 152번 대 111번, 줄에 든 판 496 대 407. 어려움은 평균 등수 4.15 대 4.67, 1등 155번 대 118번, 줄에 든 판 504 대 402. ";
    static final String LEVELS = "수준 (보통 아홉 사이의 한 자리, 그 자리를 열 자리에 돌려 가며 자리마다 100판씩 1000판): 평균 등수 어려움 4.15 < 보통 4.20 < 쉬움 4.93, 1등 155번, 152번, 114번, 줄에 든 판 504, 496, 354, X 로 끝난 판 100, 100, 132";
}
