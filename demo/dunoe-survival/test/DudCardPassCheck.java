/*
 * 꽝 카드 돌리기 (G71): the rules the plan lists, checked on the game itself, what a seat can and cannot know, what
 * a word and an agreement are worth, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a
 * FAIL fails it.
 */
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class DudCardPassCheck {
    static int bad;
    static final int P = DudCardPass.P, CAP = 200000;
    static final int UNK = DudCardPass.UNK, PLAIN = DudCardPass.PLAIN, HIGH = DudCardPass.HIGH, DUD = DudCardPass.DUD;
    static final int YES = DudCardPass.R_YES, NO = DudCardPass.R_NO, PASS = DudCardPass.R_PASS;
    static final int TELL = Pact.offer(Pact.TELL, 0, 0), SWAP = Pact.offer(Pact.SWAP, 0, 0);
    static final String KEY_FILE = "keys/g71-dud-card-pass.keys";

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static DudCardPass game(long seed, int me, int others, boolean muted) {
        DudCardPass g = new DudCardPass();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.mute[0] = muted;
        g.start(seed, b);
        return g;
    }

    static DudCardPass game(long seed, int me, int others) {
        return game(seed, me, others, false);
    }

    /** One tick, with whatever bot job stands before it done first: what a loop turn of the hub comes to. */
    static void tick(DudCardPass g) {
        if (g.busy) PlayCheck.turn(g);
        if (!g.over) PlayCheck.turn(g);
    }

    static void press(DudCardPass g, char c) {
        if (g.busy) PlayCheck.turn(g);
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** On to {@code phase} with no bot job open. False if the round ended first. */
    static boolean to(DudCardPass g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (g.busy) PlayCheck.turn(g);
            if (g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return false;
    }

    static boolean toEnd(DudCardPass g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** Every card laid by hand, a digit a seat (0 보통, 1 높은, 2 꽝), with nothing known, said or scored yet. */
    static void lay(DudCardPass g, String cards) {
        g.busy = false; // a round laid by hand is played by hand: the bots' job that was open is dropped
        for (int s = 0; s < P; s++) {
            g.card[s] = cards.charAt(s) - '0';
            g.score[s] = 0;
            for (int t = 0; t < P; t++) g.know[s][t] = g.said[s][t] = UNK;
        }
    }

    /** Seats f and t swap, by the game's own hand: the ask is put on the table and taken. Returns how it went. */
    static int deal(DudCardPass g, int f, int t) {
        g.oFrom = f;
        g.oTo = t;
        g.conclude(YES);
        return g.oRes;
    }

    static String cards(DudCardPass g) {
        String s = "";
        for (int i = 0; i < P; i++) s += g.card[i];
        return s;
    }

    static String places(DudCardPass g) {
        String s = "";
        for (int i = 0; i < P; i++) s += (i == 0 ? "" : " ") + g.place(i);
        return s;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(DudCardPass g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** What the round has come to, as text: the cards, the points, what is known and what was promised. */
    static String state(DudCardPass g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.turnNo).append('/').append(cards(g)).append('/').append(g.lastGiver).append('/').append(g.marks).append(' ');
        for (int x = 0; x < P; x++) {
            s.append(g.score[x]).append('|').append(g.pub[x]).append('|');
            for (int t = 0; t < P; t++) s.append(g.know[x][t] + 1).append(g.said[x][t] + 1).append(g.pact.trust[x][t] + 3);
            s.append(' ');
        }
        Pact p = g.pact;
        for (int i = 0; i < p.np; i++) s.append(p.from[i]).append('>').append(p.to[i]).append(' ').append(Pact.kind(p.offer[i])).append(p.state[i]).append(p.told[i]).append(' ').append(p.roll[i]).append(',');
        return s.toString();
    }

    /** Every card but seat {@code keep}'s is handed one seat round behind everyone's back. Returns how many seats now hold another kind of card. */
    static int handRound(DudCardPass g, int keep) {
        int[] seats = new int[P];
        int n = 0, moved = 0;
        for (int s = 0; s < P; s++) if (s != keep) seats[n++] = s;
        int firstCard = g.card[seats[0]];
        for (int i = 0; i < n; i++) {
            int next = i + 1 < n ? g.card[seats[i + 1]] : firstCard;
            if (next != g.card[seats[i]]) moved++;
            g.card[seats[i]] = next;
        }
        return moved;
    }

    /** A round of bots at {@code lvl}, stopped as the turn numbered {@code stop} is about to be thought out. */
    static DudCardPass upTo(long seed, int lvl, int stop) {
        DudCardPass g = game(seed, lvl, lvl);
        for (int n = 0; n < CAP && !g.over && !(g.turnNo == stop && g.phase == DudCardPass.P_SHOW && g.wait == 1); n++) tick(g);
        return g;
    }

    /**
     * A round in which the person lets every turn go by and says no to every ask, stopped at the first moment from
     * turn {@code from} on that is of {@code kind}: 0 the person's turn, 1 a bot asks the person, 2 two others have
     * just swapped, 3 one other asks another. Null if the round ended first.
     */
    static DudCardPass idle(long seed, int lvl, int from, int kind) {
        DudCardPass g = game(seed, -1, lvl);
        for (int n = 0; n < CAP && !g.over; n++) {
            if (g.busy) PlayCheck.turn(g);
            boolean others = g.oFrom > 0 && g.oTo > 0;
            if (g.turnNo >= from && (kind == 0 && g.phase == DudCardPass.P_MINE || kind == 1 && g.phase == DudCardPass.P_ASKME
                || kind == 2 && g.phase == DudCardPass.P_SHOW && g.oRes == YES && others || kind == 3 && g.phase == DudCardPass.P_OFFER && others)) return g;
            if (g.phase == DudCardPass.P_MINE) press(g, '1');
            else if (g.phase == DudCardPass.P_ASKME) press(g, '#');
            else PlayCheck.turn(g);
        }
        return null;
    }

    /** Behind the person's back: the bots' cards handed round, their points and who handed the 꽝 on made up. */
    static int hide(DudCardPass g) {
        int moved = handRound(g, 0);
        for (int s = 1; s < P; s++) g.score[s] = (s * 7 + 3) % 6;
        g.lastGiver = 5;
        g.passes = 3;
        return moved;
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '*', '0', '9', '1', '3', '7', '6'};

    /** One loop turn with, one time in three, a key from {@code keys}. */
    static void step(DudCardPass g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.over) press(g, c);
        if (!g.over) tick(g);
    }

    // ---- 100 rounds of bots ----
    /** {1등, 등수 합, 꽝 들고 끝남, 내 점수 합, 꽝이 넘어간 횟수, 맞바꾼 횟수, 바꿀 상대가 없던 차례, 약속 수, 깨진 약속, 틱 합, 가장 긴 판, 안 끝난 판, 한 쌍이 두 번 바꾼 판, 자리 점수 합}. */
    static int[] run(int me, int others, boolean muted, int[] dudAt, int[] points, int[] moves) {
        int[] v = new int[14];
        for (int seed = 1; seed <= 100; seed++) {
            DudCardPass g = game(seed, me, others, muted);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (!g.over) {
                v[11]++;
                continue;
            }
            int pairs = 0;
            for (int a = 0; a < P; a++) for (int b = a + 1; b < P; b++) if (g.met[a][b]) pairs++;
            if (pairs != g.swaps) v[12]++;
            if (g.place(0) == 1) v[0]++;
            v[1] += g.place(0);
            if (g.card[0] == DUD) v[2]++;
            v[3] += g.score[0];
            v[4] += g.passes;
            v[5] += g.swaps;
            v[6] += g.stuck;
            v[7] += g.pact.np;
            for (int p = 0; p < g.pact.np; p++) if (g.pact.state[p] == Pact.BROKEN) v[8]++;
            v[9] += ticks;
            v[10] = Math.max(v[10], ticks);
            for (int s = 0; s < P; s++) {
                v[13] += g.score[s];
                if (points != null) points[Math.min(g.score[s], points.length - 1)]++;
            }
            if (dudAt != null) dudAt[g.holder]++;
            if (moves != null) moves[Math.min(g.passes, moves.length - 1)]++;
        }
        return v;
    }

    /** One seat at {@code lvl} among nine 보통, at every seat in turn, 100 rounds a seat: {등수 합, 꽝 들고 끝남, 점수 합, 1등} of that seat over the 1000 rounds. */
    static int[] around(int lvl) {
        int[] v = new int[4];
        for (int at = 0; at < P; at++) for (int seed = 1; seed <= 100; seed++) {
            DudCardPass g = new DudCardPass();
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i == at ? lvl : Game.NORMAL;
            g.start(seed, b);
            toEnd(g);
            v[0] += g.place(at);
            if (g.card[at] == DUD) v[1]++;
            v[2] += g.score[at];
            if (g.place(at) == 1) v[3]++;
        }
        return v;
    }

    static String who(int me, int others) {
        return me == others ? Hub.LEVELS[me] + " 열" : Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 아홉";
    }

    static String series(int me, int others) {
        int[] v = run(me, others, false, null, null, null);
        return who(me, others) + " 100판: 첫 자리 1등 " + v[0] + "번, 평균 " + avg(v[1]) + "등, 꽝을 들고 끝난 판 " + v[2] + ", 점수 평균 " + avg(v[3]) + "점 (자리 평균 " + avg(v[13] / P) + "점), 꽝이 넘어간 횟수 평균 " + avg(v[4]) + ", 맞바꾸기 평균 "
            + avg(v[5]) + "번, 약속 " + v[7] + "건 가운데 깨진 것 " + v[8] + "건, 판 길이 평균 " + v[9] / 100 + "틱" + (v[11] + v[12] > 0 ? ", 안 끝난 판 " + v[11] + ", 한 쌍이 두 번 바꾼 판 " + v[12] : "");
    }

    static String list(int[] a) {
        String s = "";
        for (int i = 0; i < a.length; i++) s += (i == 0 ? "" : " ") + a[i];
        return s;
    }

    // ---- the key list ----
    /** The key list after its first line (which goes from the logo to the round), as tokens: the copy this check keeps. */
    static String[] listKept() {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < 12; i++) b.append("NUM6:0.5 HASH:0.5 ");
        b.append("STAR:0.6 NUM5:0.6 NUM5:1.5 NUM3:0.5 NUM9:0.9 NUM9:0.5 NUM5:0.6 WAIT:2 NUM0:1.2 NUM0:0.8 ");
        for (int i = 0; i < 90; i++) b.append("NUM1:1 HASH:1 ");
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

    /** Plays the list on a round of {@code seed}: every key, then a tick for each tenth of a second after it. {ticks to the opening of the cards, steps that began while they were being opened, 1 if the round ended}. */
    static int[] playList(String[] list, long seed, int lvl) {
        DudCardPass g = game(seed, -1, lvl);
        int ticks = 0, opening = 0, openedAt = -1;
        for (int i = 0; i < 20; i++, ticks++) tick(g); // the two seconds after the 5 that started the round
        for (int i = 0; i < list.length; i++) {
            String[] k = list[i].split(":");
            if (g.phase == DudCardPass.P_OPEN) opening++;
            if (!g.over && !k[0].equals("WAIT")) press(g, k[0].equals("STAR") ? '*' : k[0].equals("HASH") ? '#' : k[0].charAt(3));
            for (int t = Math.round(Float.parseFloat(k[1]) * 10); t > 0 && !g.over; t--, ticks++) {
                tick(g);
                if (g.phase == DudCardPass.P_OPEN && openedAt < 0) openedAt = ticks;
            }
        }
        return new int[] {openedAt, opening, g.over ? 1 : 0};
    }

    /** A whole round with the person's keys on every turn: a word asked for, an agreement, then an ask. Everything the promises came to. */
    static String scripted(long seed) {
        DudCardPass g = game(seed, -1, Game.NORMAL);
        for (int turns = 0; turns < 8 && to(g, DudCardPass.P_MINE); turns++) {
            for (int i = 0; i < turns % 4; i++) press(g, '6');
            press(g, '*');
            press(g, '5');
            press(g, '5'); // 「무슨 카드예요」
            press(g, '*');
            press(g, '5');
            press(g, '8');
            press(g, '5'); // the last line listed: 「다음에 나랑 바꿔요」 where it may be said
            press(g, '3');
            if (turns % 3 == 2) press(g, '1');
            else press(g, '5');
        }
        return (toEnd(g) ? "" : "안 끝남 ") + state(g);
    }

    public static void main(String[] args) {
        // ---- (1) the points of a swap: every pair of cards ----
        String cells = "";
        boolean changed = true, apart = true;
        for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++) {
            if (x == DUD && y == DUD) continue; // there is one 꽝
            DudCardPass g = game(3, Game.EASY, Game.EASY);
            lay(g, "0000000000");
            g.card[1] = x;
            g.card[2] = y;
            deal(g, 1, 2);
            changed &= g.card[1] == y && g.card[2] == x && g.oRes == YES;
            for (int s = 0; s < P; s++) apart &= s == 1 || s == 2 || g.score[s] == 0;
            cells += DudCardPass.NAME[x] + "↔" + DudCardPass.NAME[y] + " " + g.score[1] + ":" + g.score[2] + ", ";
        }
        ok(changed && apart && cells.equals("보통↔보통 0:0, 보통↔높은 0:1, 보통↔꽝 0:2, 높은↔보통 1:0, 높은↔높은 0:0, 높은↔꽝 0:0, 꽝↔보통 2:0, 꽝↔높은 0:0, "),
            "(1) 점수 세 가지: 높은 것을 주고 보통을 받으면 준 쪽 1점, 꽝을 주고 보통을 받으면 준 쪽 2점, 나머지 여섯 칸은 두 쪽 다 0점이고 둘의 카드만 바뀐다 (준 카드↔받은 카드 준 쪽:받은 쪽 — " + cells + "다른 자리는 0점)");

        // ---- (2) two seats swap once ----
        DudCardPass g = game(3, Game.EASY, Game.EASY);
        lay(g, "0100000002");
        int once = deal(g, 1, 2), twice = deal(g, 2, 1);
        g.oFrom = 3;
        g.oTo = 4;
        g.conclude(NO); // a «no» is not a swap: the two may still
        boolean rule = once == YES && twice == NO && cards(g).equals("0010000002") && g.score[1] == 1 && g.score[2] == 0 && g.swaps == 1 && !g.may(1, 2) && !g.may(2, 1) && g.may(1, 3) && g.may(3, 4) && g.may(4, 3);
        boolean never = true;
        int picks = 0;
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) { // a bot whose every seat but one is used up asks that one or nobody
            DudCardPass b = game(9, lvl, lvl);
            for (int t = 1; t < P; t++) if (t != 6) b.met[0][t] = b.met[t][0] = true;
            for (int r = 0; r < 1000; r += 7, picks++) never &= b.pick(0, r) == 6 || b.pick(0, r) == -1;
        }
        g = game(5, -1, Game.NORMAL);
        boolean mine = to(g, DudCardPass.P_MINE);
        g.met[0][g.cWhom] = g.met[g.cWhom][0] = true;
        String before = cards(g);
        int done = g.tally[YES] + g.tally[NO] + g.tally[PASS];
        press(g, '5');
        ok(rule && never && mine && g.phase == DudCardPass.P_MINE && g.tally[YES] + g.tally[NO] + g.tally[PASS] == done && cards(g).equals(before) && painted(g).indexOf("이미 바꿨어요") >= 0,
            "(2) 같은 사람 한 번: 한 번 바꾼 둘이 다시 바꾸려 하면 거절로 끝나고 카드와 점수는 그대로다(싫다고 한 것은 한 번으로 치지 않는다). 내가 이미 바꾼 자리에 5 를 눌러도 아무 일도 없고, 봇은 남은 한 자리나 넘기기만 고른다 (뽑아 본 수 "
                + picks + ")");

        // ---- (3) whoever holds the 꽝 is last ----
        g = game(3, Game.EASY, Game.EASY);
        lay(g, "0100010012");
        int[] points = {3, 5, 5, 0, 2, 3, 1, 0, 4, 9};
        System.arraycopy(points, 0, g.score, 0, P);
        String ranks = places(g);
        g.card[9] = PLAIN;
        g.card[0] = DUD;
        ok(ranks.equals("4 1 1 8 6 4 7 8 3 10") && places(g).equals("10 2 2 8 6 5 7 8 4 1") && g.score() == 0 && g.note(0).startsWith("3점 꽝"),
            "(3) 꽝 든 사람 꼴찌: 점수가 가장 높아도(9점) 꽝을 든 자리는 10등이고, 나머지는 점수 순이며 같은 점수는 같은 등수다: " + ranks + ". 꽝을 다른 자리로 옮기면 그 자리가 10등, 9점은 1등: " + places(g));

        // ---- (4) whoever handed the 꽝 on last gets three more ----
        g = game(3, Game.EASY, Game.EASY);
        lay(g, "0200000000");
        deal(g, 1, 2);
        deal(g, 2, 3);
        deal(g, 1, 4);
        boolean hidden = g.score[1] == 2 && g.score[2] == 2 && g.lastGiver == 2 && g.passes == 2;
        g.reveal();
        int openTicks = 0;
        boolean shut = !g.isOpen(3) && g.isOpen(4) && g.opened() == 1; // the seat after the 꽝 first, the 꽝 last
        while (!g.over && openTicks < 1000) {
            PlayCheck.turn(g);
            openTicks++;
        }
        DudCardPass still = game(3, Game.EASY, Game.EASY);
        lay(still, "0200000000");
        deal(still, 3, 4);
        still.reveal();
        int sum = 0;
        for (int s = 0; s < P; s++) sum += still.score[s];
        ok(hidden && g.score[2] == 2 + DudCardPass.LAST && g.score[1] == 2 && g.score[3] == 0 && g.holder == 3 && g.place(3) == P && g.place(2) == 1 && sum == 0 && still.lastGiver == -1 && still.holder == 1,
            "(4) 마지막으로 넘긴 사람 +3: 꽝이 곰 → 토끼 → 고양이로 넘어가면 판이 끝날 때 토끼(마지막으로 넘긴 자리)만 3점을 더 받아 5점이고 먼저 넘긴 곰은 2점 그대로다. 꽝이 한 번도 안 넘어간 판에서는 아무도 3점을 받지 않는다");
        ok(shut && g.over && openTicks == DudCardPass.OPEN_T && openTicks >= 70 && g.opened() == P && g.isOpen(3) && g.table.said(2).equals("5점"),
            "    밝히는 연출: 판이 끝나면 카드와 점수와 성향을 한 자리씩 " + DudCardPass.OPEN_EACH + "틱마다 열고(꽝을 든 자리가 맨 끝) " + openTicks + "틱 뒤에 결과 카드로 넘어간다");

        // ---- (5) the two of a swap see what they got ----
        g = game(3, Game.HARD, Game.HARD);
        lay(g, "0100200000");
        deal(g, 1, 2); // the bear's 높은 for the rabbit's 보통
        boolean saw = g.know[1][2] == HIGH && g.know[2][1] == PLAIN && g.know[3][1] == UNK && g.know[3][2] == UNK && g.know[0][1] == UNK;
        deal(g, 2, 4); // the rabbit hands that 높은 on, and gets the 꽝
        boolean followed = g.know[1][4] == HIGH && g.know[1][2] == UNK && g.know[2][4] == HIGH && g.know[4][2] == DUD && g.know[3][4] == UNK;
        deal(g, 2, 5);
        followed &= g.know[4][5] == DUD && g.know[4][2] == UNK && g.know[1][5] == UNK;
        DudCardPass plain = game(3, Game.NORMAL, Game.NORMAL);
        lay(plain, "0100200000");
        deal(plain, 1, 2);
        deal(plain, 2, 4);
        deal(plain, 2, 5);
        boolean lost = plain.know[1][2] == UNK && plain.know[1][4] == UNK && plain.know[4][5] == DUD && plain.odds(4, 5) == 1000 && plain.odds(4, 3) == 0 && plain.odds(1, 3) == 111;
        g = game(5, -1, Game.NORMAL);
        to(g, DudCardPass.P_MINE);
        lay(g, "0200000000"); // the bear holds the 꽝: it takes any swap
        String ahead = painted(g);
        press(g, '5');
        String after = painted(g);
        ok(saw && followed && lost && g.oRes == YES && g.card[0] == DUD && g.iGot[1] == DUD && g.iGave[1] == PLAIN && g.know[0][1] == PLAIN && g.know[1][0] == DUD && ahead.indexOf("받을 카드") >= 0 && ahead.indexOf("꽝") < 0
            && after.indexOf("받은 카드") >= 0 && after.indexOf("꽝을 받았어요") >= 0,
            "(5) 바꾼 뒤 둘 다 확인: 바꾼 둘은 받은 카드를 봐서 상대가 지금 든 것을 알고, 남은 자리는 모른다. 그 카드가 다시 넘어가면 어려움은 공개된 기록으로 따라가고 보통은 꽝만 따라간다(꽝을 넘긴 자리는 꽝이 어디 있는지 천 가운데 천으로 알고, 모르는 자리는 "
                + "아홉 자리에 고르게 111씩). 내가 바꾸면 받기 전에는 엎어진 카드이고 받은 뒤에 「받은 카드」와 「꽝을 받았어요」가 뜬다");

        // ---- clocks ----
        g = game(5, -1, Game.NORMAL);
        to(g, DudCardPass.P_MINE);
        before = cards(g);
        int turn = g.turnNo, ticks = 0;
        while (g.phase == DudCardPass.P_MINE && ticks < 1000) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean passed = ticks == DudCardPass.MINE_T && g.oRes == PASS && cards(g).equals(before) && g.turnNo == turn;
        int asked = -1;
        for (int seed = 1; seed <= 20 && asked < 0; seed++) {
            g = game(seed, -1, Game.NORMAL);
            if (!to(g, DudCardPass.P_ASKME)) continue;
            before = cards(g);
            asked = 0;
            while (g.phase == DudCardPass.P_ASKME && asked < 1000) {
                PlayCheck.turn(g);
                asked++;
            }
            if (g.oRes != NO || !cards(g).equals(before) || !g.sour[g.oFrom][0]) asked = -2;
        }
        ok(passed && asked == DudCardPass.ASK_T, "    시간 초과: 내 차례 " + DudCardPass.MINE_T + "틱이 지나면 아무에게도 청하지 않고 넘어가고, 봇이 바꾸자고 한 것은 " + DudCardPass.ASK_T + "틱 안에 답하지 않으면 거절이다 (카드는 그대로)");
        int longest = 0, asks = 0;
        boolean ended = true;
        for (int seed = 1; seed <= 30; seed++) {
            g = game(seed, -1, seed % 3);
            ticks = 0;
            while (!g.over && ticks < CAP) {
                if (g.busy) PlayCheck.turn(g);
                int was = g.phase;
                PlayCheck.turn(g);
                ticks++;
                if (was != DudCardPass.P_ASKME && g.phase == DudCardPass.P_ASKME) asks++;
            }
            ended &= g.over && g.swaps > 0 && g.pub[0] == 0;
            longest = Math.max(longest, ticks);
        }
        int most = LAPS() * (DudCardPass.MINE_T + DudCardPass.PASS_T) + (DudCardPass.TURNS - LAPS()) * (DudCardPass.OFFER_T + DudCardPass.SHOW_T) + (P - 1) * (DudCardPass.ASK_T + DudCardPass.SHOW_ME_T - DudCardPass.SHOW_T)
            + DudCardPass.OPEN_T;
        ok(ended && longest <= most && most <= 3600, "    시간 초과: 아무 키도 누르지 않아도 판이 끝난다. 서른 판(세 수준)에서 가장 긴 판 " + longest + "틱 (" + longest / 600 + "분 " + longest % 600 / 10 + "초), 봇이 내게 청한 것 " + asks
            + "번. 상한은 내 차례 여덟 번과 봇 차례 일흔두 번과 내게 온 청 아홉 번(거절당한 봇은 내가 바꾸기 전에는 다시 청하지 않는다)과 밝히는 연출을 더한 " + most + "틱이다");

        // ---- what is hidden: a bot's reckoning ----
        int compared = 0, moved = 0, seats = 0, endsApart = 0, dudMoved = 0;
        boolean blind = true;
        for (int seed = 1; seed <= 12; seed++) {
            int lvl = seed % 2 == 0 ? Game.HARD : Game.NORMAL, stop = 2 + seed;
            DudCardPass a = upTo(seed, lvl, stop);
            String endA = null;
            for (int s = 0; s < P && !a.over; s++) {
                if (a.pub[s] != 0) continue; // s has swapped with nobody yet: it has seen no card but its own
                DudCardPass b = upTo(seed, lvl, stop);
                int holderWas = -1, holderNow = -1;
                for (int t = 0; t < P; t++) if (b.card[t] == DUD) holderWas = t;
                moved += handRound(b, s);
                for (int t = 0; t < P; t++) if (b.card[t] == DUD) holderNow = t;
                if (holderWas != holderNow) dudMoved++;
                seats++;
                for (int t = 0; t < P; t++) {
                    if (t == s) continue;
                    blind &= a.odds(s, t) == b.odds(s, t) && a.worth(s, t) == b.worth(s, t);
                    compared += 2;
                    for (int r = 0; r < 100; r += 11, compared++) blind &= a.takes(s, t, r) == b.takes(s, t, r);
                    for (int k = 0; k < 2; k++, compared += 2)
                        blind &= a.gain(s, t, k == 0, TELL, true) == b.gain(s, t, k == 0, TELL, true) && a.gain(s, t, k == 0, SWAP, true) == b.gain(s, t, k == 0, SWAP, true)
                            && a.gain(s, t, k == 0, TELL, false) == b.gain(s, t, k == 0, TELL, false) && a.gain(s, t, k == 0, SWAP, false) == b.gain(s, t, k == 0, SWAP, false);
                }
                for (int r = 0; r < 1000; r += 37, compared++) blind &= a.pick(s, r) == b.pick(s, r);
                if (endA == null) {
                    DudCardPass c = upTo(seed, lvl, stop);
                    toEnd(c);
                    endA = places(c);
                }
                toEnd(b);
                if (!endA.equals(places(b))) endsApart++;
            }
        }
        ok(blind && seats >= 20 && moved > 100 && dudMoved > seats / 2 && endsApart > seats / 2,
            "정보 구조: 봇의 판단 입력에 남의 카드가 없다. 열두 판의 " + seats + "자리에서, 아직 누구와도 바꾸지 않은 봇 하나만 빼고 나머지 아홉 자리의 카드를 옆 자리 것으로 몰래 돌려도(바뀐 카드 " + moved + "장, 꽝의 자리가 바뀐 것 " + dudMoved
                + "번) 그 봇이 청하는 상대, 받을지 말지, 꽝 확률, 값어치, 약속의 셈이 같다 (견준 판단 " + compared + "개). 돌린 판을 끝까지 두면 끝은 달라진다 (등수가 달라진 것 " + endsApart + "번)");

        // ---- what is hidden: the person's screen ----
        int apartScreens = 0;
        int screens = 0, hiddenCards = 0, shown = 0, rounds = 0;
        for (int seed = 1; seed <= 6; seed++) {
            for (int kind = 0; kind < 4; kind++) for (int from = 3; from <= 43; from += 20) {
                DudCardPass a = idle(seed, seed % 3, from, kind), b = idle(seed, seed % 3, from, kind);
                if (a == null || b == null) continue;
                hiddenCards += hide(b);
                if (!painted(a).equals(painted(b))) apartScreens++;
                screens++;
                String[] boards = {"9", "9", "0", "0", "6", "3"}; // the board of swaps up and down, the rumours up and down, the choice moved, a question mark
                for (int k = 0; k < boards.length; k++, screens++) {
                    press(a, boards[k].charAt(0));
                    press(b, boards[k].charAt(0));
                    if (!painted(a).equals(painted(b))) apartScreens++;
                }
                if (kind == 2 && !(painted(a).indexOf("한 장씩") >= 0 && painted(a).indexOf("바꿨어요") >= 0)) apartScreens++;
            }
            DudCardPass a = idle(seed, seed % 3, 30, 2), b = idle(seed, seed % 3, 30, 2);
            if (a == null || b == null) continue;
            hide(b);
            rounds++;
            if (!painted(a).equals(painted(b))) apartScreens++;
            a.reveal(); // the round is cut short here in both: the cards are opened
            b.reveal();
            toEnd(a);
            toEnd(b);
            if (!painted(a).equals(painted(b))) shown++; // the cards are open now
        }
        ok(apartScreens == 0 && screens >= 300 && hiddenCards > 300 && rounds == 6 && shown == rounds,
            "정보 구조: 내 화면에 남의 카드와 점수가 없다. 봇 아홉의 카드를 돌리고(바뀐 카드 " + hiddenCards + "장) 점수와 마지막으로 넘긴 자리를 바꿔 넣어도 내 차례, 봇이 내게 청한 화면, 남들끼리 청하고 바꾼 화면, 횟수판과 소문이 글자와 칠까지 같다 (화면 " + screens
                + "장: 누가 누구와 바꿨는지만, 어긋난 화면 " + apartScreens + "장). 카드를 밝히는 화면부터 달라진다 (" + shown + "/" + rounds + "판)");

        // ---- what a word is worth ----
        g = game(11, -1, Game.NORMAL);
        to(g, DudCardPass.P_MINE);
        lay(g, "0100200000"); // the bear 높은, the fox the 꽝
        Pact p = g.pact;
        for (int s = 0; s < P; s++) for (int t = 0; t < P; t++) {
            p.trust[s][t] = 0;
            p.grudge[s][t] = false;
        }
        p.temper[1] = Pact.LOYAL;
        p.temper[2] = Pact.CALC;
        p.temper[4] = Pact.CALC;
        boolean answered = p.ask(0, 1, TELL) == Pact.YES;
        int p1 = p.last;
        answered &= p.ask(0, 2, TELL) == Pact.YES;
        int p2 = p.last;
        answered &= p.ask(0, 4, TELL) == Pact.YES;
        int p4 = p.last, lie = p.told[p4];
        ok(answered && p.keeps(p1, 1) && p.told[p1] == HIGH && g.said[0][1] == HIGH && p.keeps(p2, 2) && p.told[p2] == PLAIN && !p.keeps(p4, 4) && (lie == PLAIN || lie == HIGH) && g.said[0][4] == lie,
            "약속의 뜻: 「무슨 카드예요」에 말을 지키는 자리(의리형 곰, 잃을 것이 없는 계산형 토끼)는 제가 든 카드를 말하고, 깨기로 한 자리(꽝을 든 계산형 여우)는 반대로 간다 — 꽝이 아닌 것을 댄다: 곰 " + DudCardPass.NAME[p.told[p1]] + ", 토끼 "
                + DudCardPass.NAME[p.told[p2]] + ", 여우 " + DudCardPass.NAME[lie] + " (정말은 꽝)");
        deal(g, 2, 3); // the rabbit swaps with someone else: what it said was about a card that is gone
        boolean gone = p.state[p2] == Pact.OFF && g.said[0][2] == UNK;
        for (int i = 0; i < 3; i++) press(g, '6'); // the person's choice: from the bear to the fox
        g.phase = DudCardPass.P_MINE;
        press(g, '5');
        boolean caught = g.oRes == YES && g.card[0] == DUD && p.state[p4] == Pact.BROKEN && p.trust[0][4] == -2 && g.lied[4];
        g.phase = DudCardPass.P_MINE; // the same turn once more, for the check: the bear takes a swap from a seat it knows nothing of
        g.card[0] = PLAIN;
        g.know[1][0] = PLAIN;
        for (int i = 0; i < 6; i++) press(g, '6');
        press(g, '5');
        ok(gone && caught && g.cWhom == 1 && g.oRes == YES && p.state[p1] == Pact.KEPT && p.trust[0][1] == 1 && !g.lied[1],
            "약속의 뜻: 들은 말은 그 자리와 맞바꿀 때 받은 카드로 가려진다. 여우는 꽝을 넘겨서 들킨 거짓말(내 믿음 -2, 화면에 거짓말 표시), 곰은 말한 높은 것을 줘서 지킨 약속(내 믿음 +1). 토끼가 다른 자리와 먼저 바꾸면 그 말은 없던 것이 된다");

        // ---- what an agreement is worth ----
        String[] hows = {"의리형", "변덕형(깨는 수)", "계산형"};
        int[] tempers = {Pact.LOYAL, Pact.FICKLE, Pact.CALC}, took = new int[4], stood = new int[4], trusted = new int[4];
        boolean agreed = true;
        for (int how = 0; how < 4; how++) { // 0 ~ 2 the bear has agreed and has since come to know the person holds the 꽝; 3 계산형 with no agreement
            g = game(11, -1, Game.NORMAL);
            to(g, DudCardPass.P_MINE);
            lay(g, "2000000000");
            p = g.pact;
            for (int t = 0; t < P; t++) {
                p.trust[1][t] = p.trust[t][1] = 0;
                p.grudge[1][t] = p.grudge[t][1] = false;
            }
            p.temper[1] = Pact.LOYAL;
            int q = -1;
            if (how < 3) {
                agreed &= p.ask(0, 1, SWAP) == Pact.YES && g.bond(0, 1) == p.last;
                q = p.last;
                p.temper[1] = tempers[how];
                if (how == 1) p.roll[q] = 4;
            } else {
                p.temper[1] = Pact.CALC;
            }
            g.know[1][0] = DUD;
            agreed &= g.worth(1, 0) == DudCardPass.NEVER;
            press(g, '5');
            took[how] = g.oRes;
            stood[how] = q < 0 ? -1 : p.state[q];
            trusted[how] = p.trust[0][1];
        }
        ok(agreed && took[0] == YES && stood[0] == Pact.KEPT && took[1] == NO && stood[1] == Pact.BROKEN && trusted[1] == -2 && took[2] == NO && stood[2] == Pact.BROKEN && took[3] == NO,
            "약속의 뜻: 「다음에 나랑 바꿔요」를 받은 곰이 그 뒤에 내가 꽝을 든 것을 알게 됐을 때 — 지키는 자리(" + hows[0] + ")는 약속대로 받고(지킨 약속, 꽝이 곰에게 간다), 깨기로 한 자리(" + hows[1] + ", " + hows[2]
                + ")는 약속과 반대로 싫다고 한다(깨진 약속, 내 믿음 -2). 약속이 없으면 싫다고 한다");
        g = game(11, Game.NORMAL, Game.NORMAL);
        lay(g, "0010000000"); // the rabbit holds a 높은
        p = g.pact;
        p.np = 0;
        p.temper[2] = Pact.CALC;
        p.temper[3] = Pact.LOYAL;
        for (int t = 0; t < P; t++) {
            p.trust[2][t] = p.trust[t][2] = p.trust[3][t] = 0;
            p.grudge[2][t] = p.grudge[3][t] = false;
            g.sour[2][t] = false;
            g.met[2][t] = g.met[t][2] = false;
        }
        boolean made = p.ask(2, 3, SWAP) == Pact.YES;
        int q = p.last;
        boolean goes = true, turns = true;
        for (int r = 0; r < 1000; r += 13) goes &= g.pick(2, r) == 3;
        g.know[2][3] = HIGH; // it has come to know the cat holds a 높은 too: nothing in it any more
        for (int r = 0; r < 1000; r += 13) turns &= g.pick(2, r) != 3;
        g.oFrom = 2;
        g.oTo = 5;
        g.conclude(NO);
        ok(made && goes && turns && !p.keeps(q, 2) && p.state[q] == Pact.BROKEN && p.trust[3][2] == -2 && p.grudge[3][2] && !g.takes(3, 2, 50),
            "약속의 뜻: 「다음에 나랑 바꿔요」를 건 계산형 토끼는 그 맞바꾸기가 제게 값이 있는 동안에는 제 차례에 약속한 고양이에게 가고, 값이 없어지면(같은 높은 것인 줄 알게 되면) 약속과 반대로 다른 자리에 간다. 그러면 깨진 약속이고 의리형 고양이는 믿음 -2 에 앙금이 생겨 토끼의 청을 다시는 받지 않는다");
        g = game(11, -1, Game.NORMAL);
        to(g, DudCardPass.P_MINE);
        lay(g, "0100000002");
        p = g.pact;
        p.temper[1] = Pact.CALC;
        p.grudge[1][0] = false;
        p.trust[1][0] = 0;
        g.said[1][0] = PLAIN; // the bear holds a 높은 and was told the person holds a 보통
        boolean plainly = g.takes(1, 0, 50);
        p.trust[1][0] = -1;
        boolean doubted = g.takes(1, 0, 50);
        p.trust[1][0] = 0;
        p.grudge[1][0] = true;
        ok(plainly && !doubted && !g.takes(1, 0, 50), "믿음이 맞바꾸기를 가른다: 「보통이에요」라는 말을 들은 높은 것 든 계산형 곰은 믿음이 0 이면 받고, 믿음이 -1 이면 그 말을 안 믿어 싫다고 하고, 앙금이 있으면 싫다고 한다");

        // ---- the same seed and the same keys ----
        String first = scripted(21);
        int mineAsked = 0, at = -1;
        while ((at = first.indexOf(",0>", at + 1)) >= 0) mineAsked++;
        ok(first.equals(scripted(21)) && !first.startsWith("안 끝남") && mineAsked >= 8, "같은 시드 같은 키면 약속의 결과가 같다: 차례마다 말을 걸고 약속하고 청한 판을 두 번 돌리면 물은 말, 들은 답, 약속, 뽑힌 수, 믿음, 아는 카드, 끝난 카드와 점수가 모두 같다 (내가 건 말 " + (mineAsked + 1) + "마디쯤)");
        int same = 0;
        for (int seed = 1; seed <= 6; seed++) {
            DudCardPass a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < 1500 && !a.over; n++) {
                step(a, ka);
                step(b, kb);
            }
            if (state(a).equals(state(b)) && painted(a).equals(painted(b))) same++;
        }
        ok(same == 6, "결정론: 같은 시드에 같은 키를 눈 감고 1500걸음 넣은 두 판이 끝까지 같다 (카드, 점수, 아는 것, 약속, 화면 — " + same + "/6, 예외 0)");

        // ---- the key list, as ticks ----
        String[] kept = listKept(), disk = listOnDisk();
        boolean sameList = disk == null || java.util.Arrays.equals(kept, disk);
        int listTicks = 20, earliest = CAP, latest = 0, fewest = CAP, over = 0;
        for (int i = 0; i < kept.length; i++) listTicks += Math.round(Float.parseFloat(kept[i].split(":")[1]) * 10);
        for (int seed = 1; seed <= 20; seed++) {
            int[] v = playList(kept, seed, Game.NORMAL);
            over += v[2];
            earliest = Math.min(earliest, v[0]);
            latest = Math.max(latest, v[0]);
            fewest = Math.min(fewest, v[1]);
        }
        ok(sameList && over == 20 && fewest >= 2 && listTicks + 82 <= 4200, "키 목록(" + KEY_FILE + (disk == null ? " — 여기서는 파일을 못 찾아 시험 안의 사본으로" : " — 파일과 시험 안의 사본이 같다") + ")을 틱으로 옮겨 스무 판에 넣으면 모두 끝나고 예외가 없다: 카드를 밝히기 시작하는 때 "
            + earliest / 10 + " ~ " + latest / 10 + "초, 밝히는 동안 시작되는 걸음이 적어도 " + fewest + "번, 목록 길이 " + (listTicks + 82) / 10 + "초 (첫 줄 10초 포함)");

        // ---- the bots ----
        int[] dudAt = new int[P], pointsSeen = new int[9], moves = new int[9];
        int[] ten = run(Game.NORMAL, Game.NORMAL, false, dudAt, pointsSeen, moves);
        int leastDud = 100, mostDud = 0;
        for (int s = 0; s < P; s++) {
            leastDud = Math.min(leastDud, dudAt[s]);
            mostDud = Math.max(mostDud, dudAt[s]);
        }
        String tenLine = "열 자리로 줄인 판 (보통 열 100판): 꽝이 넘어간 횟수 평균 " + avg(ten[4]) + " (0번 1번 … 8번 이상인 판: " + list(moves) + "), 끝에 꽝을 든 자리 " + list(dudAt) + ", 점수 0점 1점 … 8점 이상인 자리 " + list(pointsSeen) + ", 맞바꾸기 평균 "
            + avg(ten[5]) + "번 (쌍은 45), 바꿀 상대가 바닥난 차례 " + ten[6] + "/8000";
        ok(tenLine.equals(TEN) && moves[0] == 0 && leastDud >= 3 && mostDud <= 25 && ten[6] * 20 < 8000 && ten[11] == 0 && ten[12] == 0,
            "    " + tenLine + " — 꽝이 한 번도 안 넘어간 판이 없고, 어느 자리에도 몰리지 않고, 상대가 바닥난 차례는 스무 번에 한 번이 안 된다");
        String[] lines = {series(Game.EASY, Game.EASY), series(Game.NORMAL, Game.NORMAL), series(Game.HARD, Game.HARD), series(Game.HARD, Game.NORMAL), series(Game.NORMAL, Game.EASY), series(Game.EASY, Game.NORMAL)};
        ok(lines[3].equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < lines.length; i++) ok(lines[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + lines[i]);
        int[] hard = run(Game.HARD, Game.NORMAL, false, null, null, null), normal = run(Game.NORMAL, Game.NORMAL, false, null, null, null);
        int[] h = around(Game.HARD), n = around(Game.NORMAL), e = around(Game.EASY);
        String levels = "수준 (보통 아홉 사이의 한 자리, 그 자리를 열 자리에 돌려 가며 자리마다 100판씩 1000판): 평균 등수 어려움 " + avg((h[0] + 5) / 10) + " < 보통 " + avg((n[0] + 5) / 10) + " < 쉬움 " + avg((e[0] + 5) / 10) + ", 꽝을 들고 끝난 판 "
            + h[1] + " < " + n[1] + " < " + e[1] + ", 점수 평균 " + avg((h[2] + 5) / 10) + "점, " + avg((n[2] + 5) / 10) + "점, " + avg((e[2] + 5) / 10) + "점, 1등 " + h[3] + "번, " + n[3] + "번, " + e[3] + "번";
        ok(levels.equals(LEVELS) && h[0] < n[0] && n[0] < e[0] && h[1] < n[1] && n[1] < e[1],
            "    " + levels + " — 어려움은 모든 카드를 기록으로 따라가고 보통은 꽝만 따라간다. 쉬움은 청의 절반을 받아서 꽝을 자주 떠안는다. 첫 자리만 보는 100판에서는 그 차가 판마다의 흔들림에 묻힌다 (평균 등수 어려움 " + avg(hard[1]) + ", 보통 "
                + avg(normal[1]) + ")");
        String words = "";
        for (int lvl = Game.NORMAL; lvl <= Game.HARD; lvl++) {
            int[] with = lvl == Game.NORMAL ? normal : hard, without = run(lvl, Game.NORMAL, true, null, null, null);
            int d = without[1] - with[1];
            words += "약속 있음 대 없음 (" + Hub.LEVELS[lvl] + " 하나와 보통 아홉, 같은 시드 100판): 1등 " + with[0] + "번 대 " + without[0] + "번, 평균 등수 " + avg(with[1]) + " 대 " + avg(without[1]) + " (말을 쓰는 쪽이 " + (d < 0 ? "-" : "+")
                + avg(Math.abs(d)) + "등 앞), 점수 평균 " + avg(with[3]) + "점 대 " + avg(without[3]) + "점, 맞바꾼 횟수 " + avg(with[5]) + " 대 " + avg(without[5]) + ". ";
        }
        ok(words.equals(WORDS), "    " + words + "말을 못 하는 자리는 무슨 카드인지 대지 못해 청이 덜 받아들여진다");
        if (bad > 0) System.exit(1);
    }

    static int LAPS() {
        return DudCardPass.LAPS;
    }

    static final String TEN = "열 자리로 줄인 판 (보통 열 100판): 꽝이 넘어간 횟수 평균 5.39 (0번 1번 … 8번 이상인 판: 0 0 3 7 18 24 24 17 7), 끝에 꽝을 든 자리 7 13 11 11 13 7 7 8 14 9, 점수 0점 1점 … 8점 이상인 자리 22 164 294 259 128 64 38 29 2, 맞바꾸기 평균 31.61번 (쌍은 45), 바꿀 상대가 바닥난 차례 193/8000";
    static final String[] PINNED = {
        "쉬움 열 100판: 첫 자리 1등 8번, 평균 4.73등, 꽝을 들고 끝난 판 10, 점수 평균 2.26점 (자리 평균 2.34점), 꽝이 넘어간 횟수 평균 5.91, 맞바꾸기 평균 29.61번, 약속 0건 가운데 깨진 것 0건, 판 길이 평균 898틱",
        "보통 열 100판: 첫 자리 1등 13번, 평균 4.53등, 꽝을 들고 끝난 판 7, 점수 평균 2.93점 (자리 평균 2.80점), 꽝이 넘어간 횟수 평균 5.39, 맞바꾸기 평균 31.61번, 약속 4173건 가운데 깨진 것 495건, 판 길이 평균 925틱",
        "어려움 열 100판: 첫 자리 1등 13번, 평균 4.39등, 꽝을 들고 끝난 판 7, 점수 평균 3.16점 (자리 평균 3.13점), 꽝이 넘어간 횟수 평균 4.00, 맞바꾸기 평균 31.59번, 약속 3821건 가운데 깨진 것 481건, 판 길이 평균 894틱",
        "어려움 하나와 보통 아홉 100판: 첫 자리 1등 8번, 평균 4.58등, 꽝을 들고 끝난 판 9, 점수 평균 2.91점 (자리 평균 2.80점), 꽝이 넘어간 횟수 평균 5.35, 맞바꾸기 평균 30.37번, 약속 4202건 가운데 깨진 것 504건, 판 길이 평균 927틱",
        "보통 하나와 쉬움 아홉 100판: 첫 자리 1등 7번, 평균 3.83등, 꽝을 들고 끝난 판 0, 점수 평균 2.57점 (자리 평균 2.49점), 꽝이 넘어간 횟수 평균 6.00, 맞바꾸기 평균 31.09번, 약속 623건 가운데 깨진 것 51건, 판 길이 평균 898틱",
        "쉬움 하나와 보통 아홉 100판: 첫 자리 1등 7번, 평균 6.74등, 꽝을 들고 끝난 판 40, 점수 평균 2.25점 (자리 평균 2.76점), 꽝이 넘어간 횟수 평균 5.40, 맞바꾸기 평균 30.97번, 약속 4112건 가운데 깨진 것 472건, 판 길이 평균 917틱",
    };
    static final String WORDS = "약속 있음 대 없음 (보통 하나와 보통 아홉, 같은 시드 100판): 1등 13번 대 14번, 평균 등수 4.53 대 6.01 (말을 쓰는 쪽이 +1.48등 앞), 점수 평균 2.93점 대 2.00점, 맞바꾼 횟수 31.61 대 29.30. 약속 있음 대 없음 (어려움 하나와 보통 아홉, 같은 시드 100판): 1등 8번 대 5번, 평균 등수 4.58 대 6.83 (말을 쓰는 쪽이 +2.25등 앞), 점수 평균 2.91점 대 1.54점, 맞바꾼 횟수 30.37 대 27.63. ";
    static final String LEVELS = "수준 (보통 아홉 사이의 한 자리, 그 자리를 열 자리에 돌려 가며 자리마다 100판씩 1000판): 평균 등수 어려움 4.31 < 보통 4.68 < 쉬움 6.51, 꽝을 들고 끝난 판 50 < 100 < 435, 점수 평균 2.91점, 2.81점, 2.56점, 1등 106번, 122번, 147번";
}
