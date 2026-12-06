/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * Build step (never packaged): turns hidden-words.txt, the hand-written table of 숨은 낱말
 * (G19), into hidden-words.bin inside the jar. Run by ../../arcade-common/build-game.sh as
 *   java HiddenWordTable.java <this directory> <class directory>
 *
 * The text is the one source. What the game reads (games/HiddenWord.load):
 *   byte  number of answers
 *   per answer: UTF answer, then for each of the three tiers (아주 가까움, 가까움, 멀게 이어짐)
 *               byte number of hints, UTF hint ...
 * This step only parses; a line it cannot read stops the build. Whether the table is a good
 * table (counts, repeats, a hint that gives a syllable of its answer away) and whether the jar
 * holds exactly this text is ../test/HiddenWordCheck's to say, on every build.
 */

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class HiddenWordTable {
    static final String[] TIERS = {"아주 가까움", "가까움", "멀게 이어짐"};

    /** The text as answers: each is {answer, tier 0 hints..., null, tier 1 hints..., null, tier 2 hints...}. */
    public static List<List<String>> parse(List<String> lines) {
        List<List<String>> out = new ArrayList<List<String>>();
        List<String> cur = null;
        int tier = 0, n = 0;
        for (String raw : lines) {
            n++;
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (!Character.isWhitespace(raw.charAt(0))) {
                if (cur != null && tier != 3) throw new IllegalArgumentException("line " + n + ": «" + cur.get(0) + "» has " + tier + " tiers, not 3");
                if (line.indexOf(':') >= 0 || line.indexOf(' ') >= 0) throw new IllegalArgumentException("line " + n + ": an answer is one word on its own line");
                cur = new ArrayList<String>();
                cur.add(line);
                out.add(cur);
                tier = 0;
                continue;
            }
            int colon = line.indexOf(':');
            if (cur == null || colon < 0 || tier > 2 || !line.substring(0, colon).trim().equals(TIERS[tier]))
                throw new IllegalArgumentException("line " + n + ": expected «" + (tier > 2 ? "an answer" : TIERS[tier] + ":") + "»");
            if (tier > 0) cur.add(null);
            for (String w : line.substring(colon + 1).trim().split("\\s+")) if (!w.isEmpty()) cur.add(w);
            tier++;
        }
        if (cur == null || tier != 3) throw new IllegalArgumentException("the last answer has " + tier + " tiers, not 3");
        return out;
    }

    public static byte[] pack(List<List<String>> table) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(table.size());
        for (List<String> a : table) {
            out.writeUTF(a.get(0));
            int i = 1;
            for (int t = 0; t < 3; t++) {
                int end = i;
                while (end < a.size() && a.get(end) != null) end++;
                out.writeByte(end - i);
                for (; i < end; i++) out.writeUTF(a.get(i));
                i++;
            }
        }
        return bytes.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        List<List<String>> table = parse(Files.readAllLines(Paths.get(args[0], "hidden-words.txt"), StandardCharsets.UTF_8));
        byte[] bin = pack(table);
        Files.write(Paths.get(args[1], "hidden-words.bin"), bin);
        System.out.println("hidden-words.bin: " + table.size() + " answers, " + bin.length + " bytes");
    }
}
