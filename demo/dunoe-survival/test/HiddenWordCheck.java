/*
 * 숨은 낱말 (G19): the table, the rules, and bots against bots.
 *
 * The table is hand-written (../data/hidden-words.txt). This check is what keeps it a table the
 * game can be played with, on every build: audit() names the first thing wrong with it, and
 * each of its rules is shown to bite on a small table broken in exactly that way. Then the jar
 * just built is opened and its packed table is compared, word for word, with the text as this
 * file reads it (a second reader, not the build step's).
 * Run by the build; a FAIL fails it.
 */
import java.io.DataInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class HiddenWordCheck {
    static int bad;
    static final String[] TIER_NAME = {"아주 가까움", "가까움", "멀게 이어짐"};

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    // ---- the table as text ----
    /** One answer of the text: the word and its three tiers. */
    static final class Entry {
        String answer;
        String[][] tier = new String[3][];
    }

    static List<Entry> readText(List<String> lines) {
        List<Entry> out = new ArrayList<Entry>();
        Entry e = null;
        int t = 0;
        for (String raw : lines) {
            if (raw.trim().isEmpty() || raw.trim().startsWith("#")) continue;
            if (raw.charAt(0) != ' ' && raw.charAt(0) != '\t') {
                e = new Entry();
                e.answer = raw.trim();
                out.add(e);
                t = 0;
            } else {
                String[] half = raw.trim().split(":", 2);
                if (e == null || t > 2 || half.length != 2 || !half[0].trim().equals(TIER_NAME[t])) throw new IllegalStateException("표를 읽을 수 없다: " + raw);
                String rest = half[1].trim();
                e.tier[t++] = rest.isEmpty() ? new String[0] : rest.split("\\s+");
            }
        }
        return out;
    }

    static boolean hangul(String w) {
        for (int i = 0; i < w.length(); i++) if (w.charAt(i) < 0xAC00 || w.charAt(i) > 0xD7A3) return false;
        return w.length() > 0;
    }

    /** The first thing wrong with a table, or null. The rules are the ones at the head of the text. */
    static String audit(List<Entry> table) {
        if (table.isEmpty() || table.size() > 64) return "정답 수 " + table.size() + " (1 ~ 64)";
        Set<String> answers = new HashSet<String>();
        for (Entry e : table) {
            if (!hangul(e.answer) || e.answer.length() > 4) return e.answer + ": 정답은 한글 네 글자까지";
            if (!answers.add(e.answer)) return e.answer + ": 정답이 두 번 나온다";
            Set<String> seen = new HashSet<String>();
            int n = 0;
            for (int t = 0; t < 3; t++) {
                if (e.tier[t] == null || e.tier[t].length < HiddenWord.TAKE[t]) return e.answer + ": «" + TIER_NAME[t] + "» 단이 비었거나 " + HiddenWord.TAKE[t] + "개가 안 된다";
                for (String h : e.tier[t]) {
                    n++;
                    if (!hangul(h) || h.length() > 6) return e.answer + " / " + h + ": 힌트는 한글 여섯 글자까지";
                    if (!seen.add(h)) return e.answer + " / " + h + ": 같은 힌트가 두 번 나온다";
                    if (h.equals(e.answer)) return e.answer + " / " + h + ": 힌트가 정답과 같다";
                    for (int i = 0; i < h.length(); i++)
                        if (e.answer.indexOf(h.charAt(i)) >= 0) return e.answer + " / " + h + ": 힌트가 정답의 글자 «" + h.charAt(i) + "» 를 품는다";
                }
            }
            if (n < 20 || n > 30) return e.answer + ": 힌트 " + n + "개 (20 ~ 30)";
        }
        return null;
    }

    /** A sound two-answer table for the audit's own checks: 22 hints each, made-up syllables only. */
    static List<Entry> sample() {
        List<String> lines = new ArrayList<String>();
        for (int a = 0; a < 2; a++) {
            lines.add(a == 0 ? "가나" : "다라");
            for (int t = 0; t < 3; t++) {
                String s = "  " + TIER_NAME[t] + ":";
                for (int i = 0; i < (t == 0 ? 6 : 8); i++) s += " " + (char) ('마' + a * 2000 + t * 100 + i * 7) + "바";
                lines.add(s);
            }
        }
        return readText(lines);
    }

    // ---- driving a game ----
    static HiddenWord game(long seed, int[] bots, int only) {
        HiddenWord g = new HiddenWord();
        g.only = only;
        g.start(seed, bots);
        while (g.phase == HiddenWord.P_LOAD) PlayCheck.turn(g);
        return g;
    }

    /** A person's game, the way of playing chosen on the first screen, left at the first hint or the first pick. */
    static HiddenWord person(long seed, int level, int mode) {
        HiddenWord g = game(seed, new int[] {-1, level, level, level}, -1);
        if (mode == HiddenWord.HOST) PlayCheck.key(g, 0, Game.DOWN);
        PlayCheck.key(g, 0, Game.FIRE);
        return g;
    }

    static int turnsUntil(HiddenWord g, int phase, int cap) {
        int n = 0;
        while (g.phase != phase && !g.over && n < cap) {
            PlayCheck.turn(g);
            n++;
        }
        return n;
    }

    static String names(int[] a, int n) {
        String s = "";
        for (int i = 0; i < n; i++) s += (i > 0 ? " " : "") + HiddenWord.word[a[i]];
        return s;
    }

    /** The first consonant of a syllable by the platform's own decomposition, as a search group: not the game's arithmetic. */
    static int groupOf(char syllable) {
        char lead = Normalizer.normalize("" + syllable, Normalizer.Form.NFD).charAt(0); // U+1100 ㄱ .. U+1112 ㅎ
        return "ᄀᄁᄂᄃᄄ".indexOf(lead) >= 0 ? 0 : "ᄅᄆᄇᄈ".indexOf(lead) >= 0 ? 1 : "ᄉᄊᄋᄌᄍ".indexOf(lead) >= 0 ? 2 : "ᄎᄏᄐ".indexOf(lead) >= 0 ? 3 : 4;
    }

    public static void main(String[] args) throws Exception {
        File here = new File(HiddenWordCheck.class.getProtectionDomain().getCodeSource().getLocation().toURI()); // out/test
        File text = new File(here, "../../data/hidden-words.txt"), jar = new File(here, "../dunoe-survival.jar");
        List<Entry> table = readText(Files.readAllLines(text.toPath(), StandardCharsets.UTF_8));

        // ---- the table ----
        String wrong = audit(table);
        int hints = 0;
        for (Entry e : table) for (int t = 0; t < 3; t++) hints += e.tier[t].length;
        ok(wrong == null, "표 검사: 정답 " + table.size() + "개 · 힌트 " + hints + "개 — 단 셋이 다 있고, 힌트 20 ~ 30개, 정답 글자를 품은 힌트 0, 한 정답 안 중복 0, 정답 중복 0"
            + (wrong == null ? "" : " — " + wrong));
        ok(audit(sample()) == null, "검사의 견본 표(정답 2개)는 통과한다");
        List<Entry> s = sample();
        s.get(0).tier[1] = new String[0];
        ok(audit(s) != null, "빈 단을 잡는다");
        s = sample();
        s.get(0).tier[2] = Arrays.copyOf(s.get(0).tier[2], 5);
        ok(audit(s) != null, "힌트 19개를 잡는다");
        s = sample();
        s.get(1).tier[0][3] = "다라";
        ok(audit(s) != null, "정답과 같은 힌트를 잡는다");
        s = sample();
        s.get(1).tier[2][1] = "마라";
        ok(audit(s) != null, "정답의 글자 하나를 품은 힌트를 잡는다");
        s = sample();
        s.get(0).tier[2][7] = s.get(0).tier[0][0];
        ok(audit(s) != null, "한 정답 안에서 두 번 나온 힌트를 잡는다");
        s = sample();
        s.get(1).answer = "가나";
        ok(audit(s) != null, "두 번 나온 정답을 잡는다");

        // ---- the jar holds this text ----
        HiddenWord first = game(1, new int[] {0, 0, 0, 0}, HiddenWord.GUESS); // loads the table the way the game does
        String differs = null;
        ZipFile zip = new ZipFile(jar);
        try {
            ZipEntry e = zip.getEntry("hidden-words.bin");
            ok(e != null, "jar 안에 hidden-words.bin 이 있다" + (e == null ? "" : " (" + e.getSize() + "바이트)"));
            DataInputStream in = new DataInputStream(zip.getInputStream(e));
            int n = in.readUnsignedByte();
            if (n != table.size()) differs = "정답 수 " + n + " != " + table.size();
            for (int a = 0; a < n && differs == null; a++) {
                int[] ends = new int[3];
                String[] packed = HiddenWord.readAnswer(in, ends);
                Entry t = table.get(a);
                List<String> flat = new ArrayList<String>();
                flat.add(t.answer);
                for (int k = 0; k < 3; k++) flat.addAll(Arrays.asList(t.tier[k]));
                if (!Arrays.asList(packed).equals(flat)) differs = t.answer + ": 낱말이 다르다";
                else if (ends[0] != t.tier[0].length || ends[1] != ends[0] + t.tier[1].length || ends[2] != flat.size() - 1) differs = t.answer + ": 단의 경계가 다르다";
                else if (!packed[0].equals(HiddenWord.word[a]) || !Arrays.equals(Arrays.copyOfRange(packed, 1, packed.length), HiddenWord.hint[a])
                    || !Arrays.equals(ends, HiddenWord.tierEnd[a])) differs = t.answer + ": 게임이 읽은 표와 다르다";
            }
            if (differs == null && in.read() != -1) differs = "jar 의 표가 더 길다";
        } finally {
            zip.close();
        }
        ok(differs == null, "표 원본(data/hidden-words.txt)과 jar 안의 표, 게임이 읽어 든 표가 낱말 하나하나 같다" + (differs == null ? "" : " — " + differs));

        // ---- the per cent ----
        boolean bands = true, falls = true, ends = true;
        for (int a = 0; a < HiddenWord.word.length; a++) {
            for (int i = 0; i < HiddenWord.hint[a].length; i++) {
                int t = HiddenWord.tier(a, i), p = HiddenWord.pct(a, i);
                bands &= p >= HiddenWord.BAND[t][0] && p <= HiddenWord.BAND[t][1];
                if (i > 0) falls &= p <= HiddenWord.pct(a, i - 1) && (HiddenWord.tier(a, i - 1) == t || p < HiddenWord.pct(a, i - 1));
                boolean head = i == 0 || HiddenWord.tier(a, i - 1) != t, tail = i + 1 == HiddenWord.hint[a].length || HiddenWord.tier(a, i + 1) != t;
                if (head) ends &= p == HiddenWord.BAND[t][1];
                if (tail) ends &= p == HiddenWord.BAND[t][0];
            }
        }
        ok(bands && falls && ends, "퍼센트는 단의 구간 안이고(70~95 · 45~69 · 20~44), 단의 첫 낱말이 구간의 위 끝 · 끝 낱말이 아래 끝, 표에 적은 순서대로 내려간다");

        // ---- points ----
        boolean fewer = HiddenWord.points(1) == 80 && HiddenWord.points(HiddenWord.MAX_HINTS) == 10;
        for (int h = 1; h < HiddenWord.MAX_HINTS; h++) fewer &= HiddenWord.points(h) > HiddenWord.points(h + 1);
        ok(fewer, "점수: 힌트 1개에 80점, 8개에 10점, 힌트를 하나 더 쓸 때마다 줄어든다");
        boolean host = HiddenWord.pay(80, 2) == 75 && HiddenWord.pay(80, 1) == 70 && HiddenWord.pay(80, 0) == 60 && HiddenWord.pay(15, 0) == 0;
        ok(host, "출제 점수: 80점에서 준 힌트의 값이 빠진다 (멀게 이어짐 5 · 가까움 10 · 아주 가까움 20), 0 아래로는 안 간다");

        // ---- 맞히기: the order of the hints ----
        boolean order = true, count = true, own = true;
        for (int seed = 1; seed <= 200; seed++) {
            HiddenWord g = game(seed, new int[] {0, 0, 0, 0}, HiddenWord.GUESS);
            int[] per = new int[3];
            Set<Integer> seen = new HashSet<Integer>();
            for (int i = 0; i < g.lineN; i++) {
                if (i > 0) order &= g.linePct[i] > g.linePct[i - 1];
                per[HiddenWord.tier(g.answer, g.line[i])]++;
                own &= seen.add(g.line[i]) && g.linePct[i] == HiddenWord.pct(g.answer, g.line[i]);
            }
            count &= g.lineN == 8 && Arrays.equals(per, HiddenWord.TAKE);
        }
        ok(order && count && own, "맞히기 힌트 순서(시드 200개): 먼 것부터 나와 퍼센트가 매번 오르고, 멀게 이어짐 3 · 가까움 3 · 아주 가까움 2개이며, 같은 힌트가 두 번 없다");

        // ---- the search ----
        int[] out = new int[64];
        int all = HiddenWord.search(new int[0], 0, out);
        boolean dict = all == HiddenWord.word.length;
        for (int i = 1; i < all; i++) dict &= HiddenWord.word[out[i - 1]].compareTo(HiddenWord.word[out[i]]) < 0;
        ok(dict && HiddenWord.word[out[0]].equals("거미") && HiddenWord.word[out[all - 1]].equals("화산"), "초성 검색: 키가 없으면 정답 " + all + "개가 가나다순으로 다 나온다 (거미 ~ 화산)");
        int n = HiddenWord.search(new int[] {4}, 1, out);
        ok(names(out, n).equals("펭귄 편지 풍선 피아노 할머니 해바라기 호랑이 화산"), "초성 검색: 0 (ㅍㅎ) = " + names(out, n));
        n = HiddenWord.search(new int[] {1, 0}, 2, out);
        ok(names(out, n).equals("바다"), "초성 검색: 3 1 (ㄹㅁㅂ, ㄱㄴㄷ) = " + names(out, n));
        n = HiddenWord.search(new int[] {2, 1, 2}, 3, out);
        ok(names(out, n).equals("요리사"), "초성 검색: 7 3 7 (ㅅㅇㅈ, ㄹㅁㅂ, ㅅㅇㅈ) = " + names(out, n) + " — 두 글자 낱말은 세 번째 키에서 빠진다");
        boolean agree = true;
        int tried = 0;
        for (int k1 = 0; k1 < 5; k1++) {
            for (int k2 = -1; k2 < 5; k2++) {
                int[] keys = k2 < 0 ? new int[] {k1} : new int[] {k1, k2};
                n = HiddenWord.search(keys, keys.length, out);
                Set<String> got = new HashSet<String>(Arrays.asList(names(out, n).split(" ")));
                got.remove("");
                Set<String> want = new HashSet<String>();
                for (String w : HiddenWord.word)
                    if (w.length() >= keys.length && groupOf(w.charAt(0)) == k1 && (k2 < 0 || groupOf(w.charAt(1)) == k2)) want.add(w);
                agree &= got.equals(want);
                tried++;
            }
        }
        ok(agree, "초성 검색: 키 한두 개의 조합 " + tried + "가지 모두, 글자를 자모로 풀어 직접 고른 낱말들과 같다");
        HiddenWord g = person(7, Game.NORMAL, HiddenWord.GUESS);
        PlayCheck.key(g, '3', 0);
        PlayCheck.key(g, '1', 0);
        boolean typed = g.nKeys == 2 && g.nFound == 1 && HiddenWord.word[g.found[0]].equals("바다");
        PlayCheck.key(g, '*', 0);
        typed &= g.nKeys == 1 && g.nFound > 1;
        PlayCheck.key(g, '#', 0);
        typed &= g.nKeys == 0 && g.nFound == HiddenWord.word.length;
        ok(typed, "초성 검색: 3 1 을 누르면 바다 하나, * 은 한 칸을, # 은 전부를 지운다");

        // ---- naming a word ----
        g = person(11, Game.EASY, HiddenWord.GUESS);
        ok(g.phase == HiddenWord.P_GUESS && g.shown == 1 && g.full == HiddenWord.HINT_T, "맞히기를 고르면 첫 힌트가 나오고 " + HiddenWord.HINT_T / 10 + "초가 간다");
        int right = 0;
        while (g.found[right] != g.answer) right++;
        for (int i = 0; i < right; i++) PlayCheck.key(g, 0, Game.DOWN);
        PlayCheck.key(g, 0, Game.FIRE);
        ok(g.phase == HiddenWord.P_SHOW && g.gain[0] == HiddenWord.points(1) && g.points[0] == 80 && g.solved, "첫 힌트에 정답을 내면 80점이고 그 문제가 끝난다");
        g = person(11, Game.EASY, HiddenWord.GUESS);
        PlayCheck.key(g, 0, right == 0 ? Game.DOWN : Game.UP); // a word that is not the answer
        if (g.found[g.cur] == g.answer) PlayCheck.key(g, 0, Game.DOWN);
        PlayCheck.key(g, 0, Game.FIRE);
        boolean miss = g.gain[0] == 0 && g.rest[0] && !g.solved;
        turnsUntil(g, HiddenWord.P_GUESS, 1000);
        miss &= g.shown == 2 && g.full == HiddenWord.REST_T && g.soft() == null;
        PlayCheck.key(g, 0, Game.FIRE); // sitting out: the key does nothing
        miss &= g.phase == HiddenWord.P_GUESS;
        turnsUntil(g, HiddenWord.P_SHOW, 1000);
        miss &= g.said[0] == HiddenWord.SAT && !g.rest[0];
        ok(miss, "틀린 낱말을 내면 점수가 없고 다음 힌트 한 번을 쉰다 (그 힌트에는 키가 듣지 않고 " + HiddenWord.REST_T / 10 + "초 뒤 넘어간다)");

        // ---- out of time ----
        g = game(5, new int[] {-1, 2, 2, 2}, -1);
        boolean timed = g.phase == HiddenWord.P_MODE && turnsUntil(g, HiddenWord.P_GUESS, 1000) == HiddenWord.MODE_T && g.mode == HiddenWord.GUESS;
        timed &= turnsUntil(g, HiddenWord.P_SHOW, 1000) == HiddenWord.HINT_T && g.said[0] == HiddenWord.PASS && !g.rest[0];
        int turns = 0;
        while (!g.over && turns++ < 20000) PlayCheck.turn(g);
        timed &= g.over && g.points[0] == 0;
        ok(timed, "시간 초과: 고르지 않으면 " + HiddenWord.MODE_T / 10 + "초 뒤 맞히기로 시작하고, 힌트마다 " + HiddenWord.HINT_T / 10 + "초가 지나면 넘긴 것이 되며, 아무 키 없이도 판이 끝난다 (내 점수 0)");
        g = person(5, Game.EASY, HiddenWord.HOST);
        boolean far = g.phase == HiddenWord.P_PICK && g.full == HiddenWord.PICK_T && g.nLeft == HiddenWord.hint[g.answer].length;
        int q = g.q, was = 0;
        while (!g.over && g.q == q && g.phase != HiddenWord.P_END) {
            int before = g.shown;
            PlayCheck.turn(g);
            if (g.shown > before) {
                far &= g.linePct[g.shown - 1] > was && g.said[0] == HiddenWord.GAVE;
                was = g.linePct[g.shown - 1];
            }
        }
        far &= g.linePct[0] == HiddenWord.BAND[2][0];
        ok(far, "출제 시간 초과: " + HiddenWord.PICK_T / 10 + "초 안에 고르지 않으면 커서가 놓인 가장 먼 힌트(20%)부터 차례로 나간다");
        g = person(5, Game.HARD, HiddenWord.HOST);
        PlayCheck.key(g, 0, Game.UP); // from the farthest, round to the nearest
        PlayCheck.key(g, 0, Game.FIRE);
        ok(g.shown == 1 && g.linePct[0] == 95 && g.pot == 60 && g.nLeft == HiddenWord.hint[g.answer].length - 1, "출제: 고른 힌트가 나가고 목록에서 빠지며 값을 치른다 (가장 가까운 95%, 80점에서 20점)");
        // near hints until an animal names the word: the person gets what is left, the animal the usual points
        while (g.phase != HiddenWord.P_END && !g.over) {
            if (g.phase == HiddenWord.P_PICK) {
                PlayCheck.key(g, 0, Game.UP);
                PlayCheck.key(g, 0, Game.FIRE);
            } else {
                PlayCheck.turn(g);
            }
        }
        int namer = -1, paid = 0;
        for (int p = 1; p < HiddenWord.P; p++) if (g.said[p] == g.answer) namer = p;
        for (int i = 0; i < g.shown; i++) paid += HiddenWord.PRICE[HiddenWord.tier(g.answer, g.line[i])];
        ok(g.solved && namer > 0 && g.gain[namer] == HiddenWord.points(g.shown) && g.gain[0] == Math.max(0, 80 - paid) && g.points[0] == g.gain[0],
            "출제: 동물이 맞히면 그 동물은 힌트 수만큼의 점수를, 나는 남은 점수를 얻는다 (가까운 힌트 " + g.shown + "개에 " + paid + "점을 쓰고 " + g.gain[0] + "점)");
        g = person(9, Game.EASY, HiddenWord.HOST);
        while (g.q == 0 && !g.over && g.phase != HiddenWord.P_END) PlayCheck.turn(g); // the farthest eight by the clock: 20 ~ 44%
        ok(g.shown == 8 && !g.solved && g.pot == 40 && g.points[0] == 0, "출제: 여덟 개를 다 줘도 아무도 못 맞히면 남은 점수(" + g.pot + ")와 상관없이 0점이다");

        // ---- bots against bots ----
        String line = "";
        int[] avg = new int[3];
        boolean ended = true;
        for (int level = 0; level < 3; level++) {
            int used = 0, none = 0;
            for (int seed = 1; seed <= 100; seed++) {
                HiddenWord b = game(seed * 31 + level, new int[] {level, level, level, level}, HiddenWord.GUESS);
                turns = 0;
                while (!b.over && turns++ < 5000) PlayCheck.turn(b);
                ended &= b.over;
                used += b.hintsUsed;
                int top = 0;
                for (int p = 0; p < HiddenWord.P; p++) top = Math.max(top, b.points[p]);
                if (top == 0) none++;
            }
            avg[level] = used * 100 / (100 * HiddenWord.QUESTIONS);
            line += (level == 0 ? "쉬움 " : level == 1 ? " · 보통 " : " · 어려움 ") + avg[level] / 100 + "." + (avg[level] % 100 < 10 ? "0" : "") + avg[level] % 100 + (none > 0 ? " (아무도 0점 " + none + "판)" : "");
        }
        ok(ended && avg[0] > avg[1] && avg[1] > avg[2], "봇 대 봇 맞히기 100판씩(네 자리 모두 같은 단계), 문제마다 쓴 힌트 수 평균: " + line + " — 쉬움 > 보통 > 어려움");
        ok(line.equals(PINNED), "그 줄은 고정돼 있다 (봇이나 표를 고치면 다시 박는다)");
        int hostWins = 0, zero = 0;
        ended = true;
        for (int seed = 1; seed <= 100; seed++) {
            HiddenWord b = game(seed * 17, new int[] {seed % 3, seed % 3, seed % 3, seed % 3}, HiddenWord.HOST);
            turns = 0;
            while (!b.over && turns++ < 5000) PlayCheck.turn(b);
            ended &= b.over && b.said[0] == HiddenWord.GAVE;
            if (b.place(0) == 1) hostWins++;
            if (b.points[0] == 0) zero++;
        }
        ok(ended, "봇 대 봇 출제 100판: 모두 끝난다 — 출제자가 1등 " + hostWins + "판, 0점 " + zero + "판");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "쉬움 6.53 · 보통 5.34 · 어려움 4.25";
}
