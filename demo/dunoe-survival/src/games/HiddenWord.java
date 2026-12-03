/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 숨은 낱말 (G19), four seats, three questions. A word is hidden; hint words come out one at a
 * time, each with how close it is to the hidden word in per cent, far ones first. After every
 * hint each guesser may name the word once, all at the same moment: whoever is right takes
 * the question, and the fewer hints were out the more it is worth (points). A wrong word
 * costs the next hint's turn. Eight hints at most.
 *
 * Two ways to play, chosen on the first screen:
 *   맞히기  the game gives the hints (three far, three in between, two near, drawn from the
 *           table); the person and three animals guess. The person names a word from the
 *           list of all answers, found by the first consonants of its syllables (search).
 *   출제    the person knows the word and gives the hints, one at a time, from the word's own
 *           list; the animals guess. A question starts at 80 points for the person, every
 *           hint given is paid for out of them (a far one 5, one in between 10, a near one
 *           20: PRICE), and what is left is the person's when an animal names the word.
 *           Far hints are cheap but eight of them may not be enough; that is the game.
 *
 * How close a hint is was decided by the people who wrote the table, not measured: the table
 * (../../data/hidden-words.txt, packed into /hidden-words.bin by the build) lists for each
 * answer its hints in three tiers, closest first, and the per cent is the tier's band spread
 * over the tier in that order (pct). No word vectors, no model, no outside word list.
 *
 * The animals do not read the table. Each draws, per question, how much it has to hear before
 * the word comes to it (KNOW, by level) and adds up the per cents of the hints so far; until
 * then it now and then blurts a wrong word (SLIP).
 *
 * Unlike the plan (§4 G19): the closeness is ours, not an embedding's (the fifth round's
 * verdict, follow-up 1), and guessing is a race against three animals rather than a game for
 * one, so that a round has a ranking like every other game here.
 */

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import javax.microedition.lcdui.Graphics;

final class HiddenWord extends Game {
    static final int P = 4, QUESTIONS = 3, MAX_HINTS = 8, ROWS = 7, MAX_KEYS = 3;
    static final int GUESS = 0, HOST = 1;
    static final int MODE_T = 100, HINT_T = 120, REST_T = 40, PICK_T = 150, SHOW_T = 30, END_T = 50;
    /** A tier's band on the screen, in per cent: {from, to}, for 아주 가까움, 가까움, 멀게 이어짐. */
    static final int[][] BAND = {{70, 95}, {45, 69}, {20, 44}};
    /** How many hints of each tier a 맞히기 question shows. */
    static final int[] TAKE = {2, 3, 3};
    /** Per level: the word comes to a bot once the per cents it has heard add up to a number drawn from [from, to). */
    static final int[][] KNOW = {{240, 400}, {170, 300}, {110, 230}};
    /** Per level: the chance in 100, at each hint, that a bot which does not know yet names a wrong word. */
    static final int[] SLIP = {12, 6, 2};
    /** 출제: what the hint giver starts a question with, and what a hint of each tier costs. */
    static final int POT = 80;
    static final int[] PRICE = {20, 10, 5};
    /** The first consonant of a syllable (19 of them, ㄱ ㄲ ㄴ ... ㅎ) to its search key's group. */
    static final int[] GROUP = {0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 2, 3, 3, 3, 4, 4};
    static final char[] GROUP_KEY = {'1', '3', '7', '9', '0'};
    static final String[] GROUP_NAME = {"ㄱㄴㄷ", "ㄹㅁㅂ", "ㅅㅇㅈ", "ㅊㅋㅌ", "ㅍㅎ"};
    static final int P_LOAD = 0, P_MODE = 1, P_GUESS = 2, P_PICK = 3, P_SHOW = 4, P_END = 5, P_OVER = 6;
    /** What a seat did at a hint, besides naming answer number 0..: passed, sat out, gave the hint. */
    static final int PASS = -1, SAT = -2, GAVE = -3;
    static final int[] TIER_COLOR = {GOOD, WARN, 0x8B95A1};
    static final int TRACK = 0xE5E8EB;

    // ---- the table, read once ----
    /** The answers in the table's order, and each one's hints: the three tiers one after another, closest first. */
    static String[] word;
    static String[][] hint;
    /** tierEnd[a][t]: where tier t of answer a ends in hint[a]. */
    static int[][] tierEnd;
    /** The answers in dictionary order: the list the person names a word from. */
    static int[] sorted;
    private static DataInputStream in;
    private static int read;

    /** A check sets this to choose the way of playing when a bot sits in seat 0 (which then plays 맞히기 otherwise). */
    int only = -1;
    int mode, phase, q, answer, shown, lineN, wait, sel, pot;
    boolean solved;
    final int[] asked = new int[QUESTIONS];
    /** This question's hints in the order they come out, as places in hint[answer], and their per cents. */
    final int[] line = new int[MAX_HINTS], linePct = new int[MAX_HINTS];
    /** 출제: the hints not given yet, farthest first. */
    final int[] left = new int[32];
    int nLeft;
    final int[] points = new int[P], said = new int[P], need = new int[P], heard = new int[P], gain = new int[P];
    /** A seat that named a wrong word sits the next hint out. */
    final boolean[] rest = new boolean[P];
    /** The person's search: the keys so far (as groups), the answers they leave, the cursor. */
    final int[] keys = new int[MAX_KEYS], found = new int[64];
    int nKeys, nFound, cur;
    /** For the checks: the hints that were out when each question ended, added up. */
    int hintsUsed;

    int id() {
        return 19;
    }

    String name() {
        return "숨은 낱말";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Arcade.ACCENT);
        g.fillRoundRect(cx - 10, cy - 10, 20, 16, 8, 8);
        g.fillTriangle(cx - 5, cy + 5, cx + 1, cy + 5, cx - 6, cy + 10);
        g.setColor(Arcade.WHITE);
        g.fillRect(cx - 6, cy - 3, 3, 3);
        g.fillRect(cx - 1, cy - 3, 3, 3);
        g.fillRect(cx + 4, cy - 3, 3, 3);
    }

    void begin() {
        for (int s = 0; s < P; s++) points[s] = 0;
        q = hintsUsed = 0;
        if (sorted == null) {
            phase = P_LOAD;
            busy = true;
        } else {
            enter();
        }
    }

    // ---- the table ----
    /** The next answer of the packed table: itself, then its hints; ends[t] = where tier t ends among the hints. */
    static String[] readAnswer(DataInputStream d, int[] ends) throws IOException {
        String a = d.readUTF();
        String[][] tier = new String[3][];
        int n = 0;
        for (int t = 0; t < 3; t++) {
            tier[t] = new String[d.readUnsignedByte()];
            for (int i = 0; i < tier[t].length; i++) tier[t][i] = d.readUTF();
            ends[t] = n += tier[t].length;
        }
        String[] out = new String[n + 1];
        out[0] = a;
        for (int t = 0, k = 1; t < 3; t++) for (int i = 0; i < tier[t].length; i++) out[k++] = tier[t][i];
        return out;
    }

    /** Reads the table, two answers a call; true once all of it is in and sorted. */
    boolean think() {
        try {
            if (in == null && word == null) {
                InputStream s = getClass().getResourceAsStream("/hidden-words.bin");
                in = new DataInputStream(s);
                int n = in.readUnsignedByte();
                word = new String[n];
                hint = new String[n][];
                tierEnd = new int[n][3];
                read = 0;
                return false;
            }
            if (in != null) {
                for (int k = 0; k < 2 && read < word.length; k++, read++) {
                    String[] a = readAnswer(in, tierEnd[read]);
                    word[read] = a[0];
                    hint[read] = new String[a.length - 1];
                    System.arraycopy(a, 1, hint[read], 0, a.length - 1);
                }
                if (read < word.length) return false;
                in.close();
                in = null;
                return false;
            }
        } catch (IOException e) {
            throw new RuntimeException("hidden-words.bin: " + e);
        }
        int[] order = new int[word.length];
        for (int i = 0; i < order.length; i++) {
            int j = i;
            for (; j > 0 && word[order[j - 1]].compareTo(word[i]) > 0; j--) order[j] = order[j - 1];
            order[j] = i;
        }
        sorted = order;
        enter();
        return true;
    }

    /** The per cent shown for hint i of answer a: its tier's band, spread over the tier in the table's order. */
    static int pct(int a, int i) {
        int t = 0;
        while (i >= tierEnd[a][t]) t++;
        int from = t == 0 ? 0 : tierEnd[a][t - 1], n = tierEnd[a][t] - from;
        return n < 2 ? BAND[t][1] : BAND[t][1] - (i - from) * (BAND[t][1] - BAND[t][0]) / (n - 1);
    }

    static int tier(int a, int i) {
        int t = 0;
        while (i >= tierEnd[a][t]) t++;
        return t;
    }

    // ---- the rules ----
    /** What naming the word is worth with this many hints out: 80 at the first, 10 at the eighth. */
    static int points(int hints) {
        return (MAX_HINTS + 1 - hints) * 10;
    }

    /** 출제: what is left of {@code pot} after paying for a hint of tier t. */
    static int pay(int pot, int t) {
        return Math.max(0, pot - PRICE[t]);
    }

    /** Whether the word's syllables begin with consonants of the keyed groups, one key a syllable from the first. */
    static boolean matches(String w, int[] keys, int n) {
        if (n > w.length()) return false;
        for (int i = 0; i < n; i++) {
            int c = w.charAt(i) - 0xAC00;
            if (c < 0 || c >= 11172 || GROUP[c / 588] != keys[i]) return false;
        }
        return true;
    }

    /** The answers the keys leave, in dictionary order; returns how many. */
    static int search(int[] keys, int n, int[] out) {
        int k = 0;
        for (int i = 0; i < sorted.length; i++) if (matches(word[sorted[i]], keys, n)) out[k++] = sorted[i];
        return k;
    }

    private void enter() {
        if (bot[0] >= 0) {
            mode = only < 0 ? GUESS : only;
            ask();
        } else {
            phase = P_MODE;
            sel = GUESS;
            clock(MODE_T);
        }
    }

    private void ask() {
        boolean again;
        do {
            answer = rnd.nextInt(word.length);
            again = false;
            for (int i = 0; i < q; i++) again |= asked[i] == answer;
        } while (again);
        asked[q] = answer;
        shown = 0;
        pot = POT;
        solved = false;
        for (int s = 0; s < P; s++) {
            heard[s] = gain[s] = 0;
            rest[s] = false;
            said[s] = PASS;
            need[s] = bot[s] < 0 ? 0 : KNOW[bot[s]][0] + rnd.nextInt(KNOW[bot[s]][1] - KNOW[bot[s]][0]);
        }
        nKeys = 0;
        nFound = search(keys, 0, found);
        cur = 0;
        int n = hint[answer].length;
        if (mode == GUESS) {
            // far tier first, and inside a tier the far end first: the per cents only go up
            boolean[] take = new boolean[n];
            lineN = 0;
            for (int t = 2; t >= 0; t--) {
                int from = t == 0 ? 0 : tierEnd[answer][t - 1], size = tierEnd[answer][t] - from;
                for (int k = Math.min(TAKE[t], size); k > 0; ) {
                    int i = from + rnd.nextInt(size);
                    if (!take[i]) {
                        take[i] = true;
                        k--;
                    }
                }
                for (int i = from + size - 1; i >= from; i--) if (take[i]) line[lineN++] = i;
            }
            for (int i = 0; i < lineN; i++) linePct[i] = pct(answer, line[i]);
        } else {
            nLeft = Math.min(n, left.length);
            for (int i = 0; i < nLeft; i++) left[i] = n - 1 - i;
            lineN = Math.min(MAX_HINTS, nLeft);
        }
        next();
    }

    /** Opens the next hint: in 맞히기 it is out and the guessers have their time; in 출제 the person picks it first. */
    private void next() {
        if (mode == GUESS) {
            shown++;
            said[0] = rest[0] ? SAT : PASS;
            phase = P_GUESS;
            clock(bot[0] >= 0 ? 1 : rest[0] ? REST_T : HINT_T);
        } else {
            cur = 0;
            phase = P_PICK;
            clock(bot[0] >= 0 ? 1 : PICK_T);
        }
    }

    /** 출제: hint k of those left goes out. */
    private void give(int k) {
        int i = left[k];
        for (nLeft--; k < nLeft; k++) left[k] = left[k + 1];
        line[shown] = i;
        linePct[shown] = pct(answer, i);
        pot = pay(pot, tier(answer, i));
        shown++;
        said[0] = GAVE;
        close();
    }

    /** The hint's time is over: the bots name their words (the person has), and all are opened together. */
    private void close() {
        int p = linePct[shown - 1];
        for (int s = 0; s < P; s++) {
            if (bot[s] < 0 || mode == HOST && s == 0) continue;
            heard[s] += p;
            if (rest[s]) {
                said[s] = SAT;
            } else if (heard[s] >= need[s]) {
                said[s] = answer;
            } else if (rnd.nextInt(100) < SLIP[bot[s]]) {
                int o = rnd.nextInt(word.length - 1);
                said[s] = o >= answer ? o + 1 : o;
            } else {
                said[s] = PASS;
            }
        }
        solved = false;
        for (int s = 0; s < P; s++) {
            gain[s] = said[s] == answer ? points(shown) : 0;
            solved |= gain[s] > 0;
            rest[s] = said[s] >= 0 && said[s] != answer;
        }
        if (mode == HOST && solved) gain[0] = pot;
        for (int s = 0; s < P; s++) points[s] += gain[s];
        phase = P_SHOW;
        wait = SHOW_T;
        time = full = 0;
        sound(gain[0] > 0 ? Sound.GOOD : said[0] >= 0 ? Sound.BAD : Sound.TOGGLE);
        if (said[0] >= 0 && gain[0] == 0) buzz(80);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_MODE) {
            if (act == UP || act == DOWN || act == LEFT || act == RIGHT) {
                sel ^= 1;
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                choose();
            }
        } else if (phase == P_GUESS && !rest[0]) {
            int group = -1;
            for (int i = 0; i < GROUP_KEY.length; i++) if (code == GROUP_KEY[i]) group = i;
            if (group >= 0) {
                if (nKeys < MAX_KEYS) keys[nKeys++] = group;
                refind();
            } else if (code == '*') {
                if (nKeys > 0) nKeys--;
                refind();
            } else if (code == '#') {
                nKeys = 0;
                refind();
            } else if (act == SOFT) {
                close();
            } else if (act == FIRE) {
                if (nFound == 0) return;
                said[0] = found[cur];
                close();
            } else {
                move(act, nFound);
            }
        } else if (phase == P_PICK) {
            if (act == FIRE) give(cur);
            else move(act, nLeft);
        }
    }

    private void refind() {
        nFound = search(keys, nKeys, found);
        cur = 0;
        sound(Sound.MOVE);
    }

    /** 2 8 step the cursor round a list of n; 4 6 go a screenful, stopping at the ends. */
    private void move(int act, int n) {
        if (n == 0) return;
        if (act == UP) cur = (cur + n - 1) % n;
        else if (act == DOWN) cur = (cur + 1) % n;
        else if (act == LEFT) cur = Math.max(0, cur - ROWS);
        else if (act == RIGHT) cur = Math.min(n - 1, cur + ROWS);
        else return;
        sound(Sound.MOVE);
    }

    private void choose() {
        mode = sel;
        time = full = 0;
        ask();
    }

    void tick() {
        if (phase == P_MODE) {
            if (timeUp()) choose();
        } else if (phase == P_GUESS) {
            if (timeUp()) close(); // out of time is a pass
        } else if (phase == P_PICK) {
            // out of time the hint under the cursor goes out (the farthest, untouched); an easy bot gives any
            if (timeUp()) give(bot[0] == EASY ? rnd.nextInt(nLeft) : cur);
        } else if (phase == P_SHOW) {
            if (--wait > 0) return;
            if (solved || shown == lineN) {
                hintsUsed += shown;
                phase = P_END;
                wait = END_T;
            } else {
                next();
            }
        } else if (phase == P_END) {
            if (--wait > 0) return;
            if (++q == QUESTIONS) {
                phase = P_OVER;
                over = true;
            } else {
                ask();
            }
        }
    }

    // ---- result ----
    String soft() {
        return phase == P_GUESS && bot[0] < 0 && !rest[0] ? "넘기기" : null;
    }

    String round() {
        return phase <= P_MODE ? null : Math.min(q + 1, QUESTIONS) + "/" + QUESTIONS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (points[s] > points[seat]) p++;
        return p;
    }

    String note(int seat) {
        return points[seat] + "점";
    }

    int score() {
        return points[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    /** A hint with its per cent and a bar under it, 108 wide from x. */
    private void hintCell(Graphics g, String w, int p, int t, int x, int y, boolean fresh) {
        g.setColor(Arcade.TEXT);
        if (fresh) Arcade.bold(g, w, x, y, TL);
        else g.drawString(w, x, y, TL);
        g.setColor(TIER_COLOR[t]);
        g.drawString(p + "%", x + 108, y, TR);
        g.setColor(TRACK);
        g.fillRect(x, y + lineH + 1, 108, 2);
        g.setColor(TIER_COLOR[t]);
        g.fillRect(x, y + lineH + 1, p * 108 / 100, 2);
    }

    /** Small arrows at the right edge when a list goes on above or below. */
    private static void more(Graphics g, int x, int y, boolean up) {
        g.setColor(Arcade.SUB);
        if (up) g.fillTriangle(x - 4, y + 5, x + 4, y + 5, x, y);
        else g.fillTriangle(x - 4, y, x + 4, y, x, y + 5);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        g.setColor(Arcade.TEXT);
        if (phase == P_LOAD) {
            g.drawString("낱말을 꺼내고 있어요", w / 2, top + 100, TC);
            return;
        }
        if (phase == P_MODE) {
            Arcade.bold(g, "어떻게 할까요?", w / 2, top + 22, TC);
            String[] name = {"맞히기", "출제"}, what = {"힌트를 보고 낱말을 맞혀요", "내가 힌트를 주고 동물들이 맞혀요"};
            for (int i = 0; i < 2; i++) {
                int y = top + 58 + i * 66;
                g.setColor(i == sel ? Arcade.ACCENT : Arcade.SURFACE);
                g.fillRoundRect(16, y, w - 32, 54, 14, 14);
                g.setColor(i == sel ? Arcade.WHITE : Arcade.TEXT);
                Arcade.bold(g, name[i], w / 2, y + 10, TC);
                g.setColor(i == sel ? Arcade.WHITE : Arcade.SUB);
                g.drawString(what[i], w / 2, y + 30, TC);
            }
            status(g, "2 8 로 고르고 5 로 정해요", w, bottom, Arcade.SUB);
            return;
        }
        // the top line: what is asked, and how many hints are out
        boolean open = phase >= P_END || mode == HOST;
        if (open) {
            g.setColor(Arcade.SUB);
            g.drawString("정답", 8, top + 3, TL);
            g.setColor(phase >= P_END ? GOOD : Arcade.ACCENT);
            Arcade.bold(g, word[answer], 12 + Arcade.PLAIN.stringWidth("정답"), top + 3, TL);
        } else {
            Arcade.bold(g, "숨은 낱말은?", 8, top + 3, TL);
        }
        g.setColor(Arcade.SUB);
        g.drawString("힌트 " + shown + "/" + lineN, w - 8, top + 3, TR);
        // the hints so far, two to a row
        int y1 = top + 20;
        for (int i = 0; i < shown; i++)
            hintCell(g, hint[answer][line[i]], linePct[i], tier(answer, line[i]), 8 + i % 2 * 116, y1 + i / 2 * 17, i == shown - 1 && phase < P_END);
        int y2 = y1 + 4 * 17 + 2, y3 = y2 + 16;
        String s = null;
        int color = Arcade.SUB;
        if (phase == P_GUESS && rest[0]) {
            g.setColor(BAD);
            Arcade.bold(g, "이번 힌트는 쉬어요", w / 2, y3 + 30, TC);
            s = "틀린 낱말을 내서 한 번 쉬어요";
        } else if (phase == P_GUESS) {
            g.setColor(Arcade.SUB);
            String k = "초성";
            for (int i = 0; i < nKeys; i++) k += " " + GROUP_NAME[keys[i]];
            g.drawString(nKeys == 0 ? "초성으로 찾아요" : k, 8, y2, TL);
            g.drawString(nFound + "개", w - 8, y2, TR);
            int first = Math.max(0, Math.min(cur - ROWS / 2, nFound - ROWS));
            for (int i = 0; i < ROWS && first + i < nFound; i++) {
                int y = y3 + i * 15;
                if (first + i == cur) {
                    g.setColor(Arcade.ACCENT);
                    g.fillRoundRect(8, y - 1, w - 30, 15, 8, 8);
                    g.setColor(Arcade.WHITE);
                    Arcade.bold(g, word[found[first + i]], 16, y + 1, TL);
                } else {
                    g.setColor(Arcade.TEXT);
                    g.drawString(word[found[first + i]], 16, y + 1, TL);
                }
            }
            if (first > 0) more(g, w - 12, y3 + 2, true);
            if (first + ROWS < nFound) more(g, w - 12, y3 + ROWS * 15 - 9, false);
            if (nFound == 0) {
                g.setColor(Arcade.SUB);
                g.drawString("맞는 낱말이 없어요", w / 2, y3 + 30, TC);
            }
            s = nKeys == 0 ? "1 3 7 9 0 초성, 5 내기" : "* 지우기, 5 내기";
        } else if (phase == P_PICK) {
            g.setColor(Arcade.SUB);
            g.drawString("줄 힌트를 골라요", 8, y2, TL);
            g.drawString("남은 점수 " + pot, w - 8, y2, TR);
            int first = Math.max(0, Math.min(cur - ROWS / 2, nLeft - ROWS));
            for (int i = 0; i < ROWS && first + i < nLeft; i++) {
                int y = y3 + i * 15, h = left[first + i], t = tier(answer, h);
                boolean on = first + i == cur;
                if (on) {
                    g.setColor(Arcade.ACCENT);
                    g.fillRoundRect(8, y - 1, w - 30, 15, 8, 8);
                }
                g.setColor(on ? Arcade.WHITE : Arcade.TEXT);
                if (on) Arcade.bold(g, hint[answer][h], 16, y + 1, TL);
                else g.drawString(hint[answer][h], 16, y + 1, TL);
                g.setColor(on ? Arcade.WHITE : TIER_COLOR[t]);
                g.drawString(pct(answer, h) + "%", w - 70, y + 1, TR);
                g.setColor(on ? Arcade.WHITE : Arcade.SUB);
                g.drawString(PRICE[t] + "점", w - 30, y + 1, TR);
            }
            if (first > 0) more(g, w - 12, y3 + 2, true);
            if (first + ROWS < nLeft) more(g, w - 12, y3 + ROWS * 15 - 9, false);
            s = "2 8 로 고르고 5 로 줘요";
        } else {
            // what every seat named, opened together
            int best = -1;
            for (int i = 0; i < P; i++) {
                int y = y2 + 2 + i * 21;
                boolean right = said[i] == answer;
                if (right || said[i] == GAVE && gain[i] > 0) {
                    g.setColor(0xD9F2E4);
                    g.fillRoundRect(6, y - 2, w - 12, 20, 8, 8);
                }
                if (right && best < 0) best = i;
                face(g, i, 18, y + 8, 7);
                g.setColor(Arcade.TEXT);
                g.drawString(seat(i), 32, y + 2, TL);
                g.setColor(said[i] >= 0 ? Arcade.TEXT : Arcade.SUB);
                g.drawString(said[i] >= 0 ? word[said[i]] : said[i] == SAT ? "쉬어요" : said[i] == GAVE ? "출제" : "넘겼어요", 92, y + 2, TL);
                if (right) {
                    g.setColor(GOOD);
                    g.drawArc(168, y + 2, 11, 11, 0, 360);
                    g.drawArc(169, y + 3, 9, 9, 0, 360);
                } else if (said[i] >= 0) {
                    g.setColor(BAD);
                    g.drawLine(169, y + 3, 178, y + 12);
                    g.drawLine(170, y + 3, 179, y + 12);
                    g.drawLine(178, y + 3, 169, y + 12);
                    g.drawLine(179, y + 3, 170, y + 12);
                }
                if (gain[i] > 0) {
                    g.setColor(GOOD);
                    Arcade.bold(g, "+" + gain[i], w - 12, y + 2, TR);
                }
            }
            if (phase >= P_END) {
                s = solved ? (q + 1 < QUESTIONS ? "다음 문제로 가요" : "판이 끝났어요") : "아무도 못 맞혔어요";
            } else if (solved) {
                s = who(best) + " 맞혔어요";
                color = best == 0 ? GOOD : Arcade.TEXT;
            } else {
                s = shown == lineN ? "힌트가 다 나왔어요" : said[0] >= 0 ? "틀렸어요. 다음 힌트는 쉬어요" : "아직 아무도 못 맞혔어요";
                if (said[0] >= 0) color = BAD;
            }
        }
        int ys = bottom - lineH - 3 - 22;
        for (int i = 0; i < P; i++) {
            int x = 10 + i * 58;
            face(g, i, x + 4, ys + 8, 7);
            g.setColor(Arcade.TEXT);
            Arcade.bold(g, "" + points[i], x + 16, ys + 2, TL);
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "숨은 낱말 하나를 맞혀요", "힌트 낱말이 하나씩 나와요", "퍼센트가 클수록 가까운 말이에요", "힌트를 적게 보고 맞힐수록 좋아요"},
            {"맞히기", "힌트는 먼 것부터 나와요", "힌트마다 한 번 답할 수 있어요", "먼저 맞힌 쪽이 점수를 얻어요", "틀리면 다음 힌트는 쉬어요", "힌트는 여덟 개까지예요"},
            {"초성 검색", "1 은 ㄱ ㄴ ㄷ, 3 은 ㄹ ㅁ ㅂ", "7 은 ㅅ ㅇ ㅈ, 9 는 ㅊ ㅋ ㅌ", "0 은 ㅍ ㅎ 이에요", "첫 글자부터 차례로 눌러요", "* 은 한 칸, # 은 모두 지워요"},
            {"출제", "내가 정답을 알고 힌트를 골라요", "문제마다 80점에서 시작해요", "힌트 값은 먼 것부터 5, 10, 20점", "동물이 맞히면 남은 점수를 얻어요", "아무도 못 맞히면 0점이에요"},
            {"키와 시간", "2 8 로 낱말을 고르고 5 로 내요", "4 6 은 여러 줄씩 넘겨요", "왼쪽 키는 넘기기예요", "힌트마다 12초예요", "한 판은 세 문제예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        String[] w = {"여름", "소금", "파도"};
        int[] p = {22, 57, 95}, t = {2, 1, 0};
        for (int i = 0; i < 3; i++) hintCell(g, w[i], p[i], t[i], cx - 96, y + 6 + i * 19, false);
        g.setColor(Arcade.ACCENT);
        g.fillRoundRect(cx + 32, y + 12, 62, 38, 12, 12);
        g.setColor(Arcade.WHITE);
        Arcade.bold(g, "바다", cx + 63, y + 12 + (38 - lineH) / 2, TC);
        return 68;
    }
}
