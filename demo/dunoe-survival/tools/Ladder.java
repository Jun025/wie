/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * How the bots' levels were measured for the balance pass (README 「사슬 뒤 손질 — 봇 밸런스」). Not a check and
 * never packaged: the build does not run it, since a line a build can afford (100 rounds) cannot tell ranks that
 * are 0.3 apart. After ./build.sh:
 *
 *   javac -encoding UTF-8 -cp out/stubs:out/classes:out/test -d out/test tools/Ladder.java
 *   java -cp out/stubs:out/classes:out/test Ladder 20000 72 75 80
 *
 * For each game: seat 0 as 쉬움, 보통 and 어려움 among bots that are all 보통, then all 어려움, seeds 1000 up — the
 * mean place and how often it is first. In a game with promises also seat 0 with and without them (mute[0]), at
 * its neighbours' level. 20,000 seeds a figure take about twenty seconds a game.
 */
public class Ladder {
    static double[] run(int id, int n, int lvl, int others, boolean mute) throws Exception {
        long sum = 0;
        int first = 0, longest = 0;
        for (int s = 0; s < n; s++) {
            Game g = Games.make(id);
            int[] b = new int[g.seats()];
            for (int i = 0; i < b.length; i++) b[i] = i == 0 ? lvl : others;
            if (mute) ((boolean[]) g.getClass().getDeclaredField("mute").get(g))[0] = true;
            g.start(1000 + s, b);
            longest = Math.max(longest, PlayCheck.end(g));
            sum += g.place(0);
            if (g.place(0) == 1) first++;
        }
        return new double[] {sum / (double) n, first * 100.0 / n, longest};
    }

    public static void main(String[] a) throws Exception {
        int n = Integer.parseInt(a[0]);
        for (int k = 1; k < a.length; k++) {
            int id = Integer.parseInt(a[k]);
            StringBuilder sb = new StringBuilder("G" + id + " n=" + n);
            int longest = 0;
            for (int others = Game.NORMAL; others <= Game.HARD; others++) {
                sb.append(others == Game.NORMAL ? " | 보통 사이:" : " | 어려움 사이:");
                for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) {
                    double[] r = run(id, n, lvl, others, false);
                    sb.append(String.format(" %.3f(%.1f%%)", r[0], r[1]));
                    longest = Math.max(longest, (int) r[2]);
                }
            }
            sb.append(" | 가장 긴 판 " + longest + "틱");
            boolean pact = true;
            try {
                Games.make(id).getClass().getDeclaredField("mute");
            } catch (NoSuchFieldException e) {
                pact = false;
            }
            for (int lvl = Game.NORMAL; pact && lvl <= Game.HARD; lvl++) {
                double[] on = run(id, n, lvl, lvl, false), off = run(id, n, lvl, lvl, true);
                sb.append(String.format(" | 약속 %s: 쓰면 %.3f(%.1f%%) 안 쓰면 %.3f(%.1f%%)", lvl == Game.NORMAL ? "보통" : "어려움", on[0], on[1], off[0], off[1]));
            }
            System.out.println(sb);
        }
    }
}
