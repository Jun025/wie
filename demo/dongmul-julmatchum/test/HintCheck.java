/*
 * When the hint shows, checked on the real game code like RechargeCheck (the build runs both):
 * (4) no hint 11.9 s after the last key (5) the hint is up once 12 s have passed (6) after a chain the
 * wait starts when the board comes to rest, not at the key. The wait is play time (Arcade.playMs), so
 * each case runs at three loop speeds: a tick every 20, 100 and 350 ms must all give the same answer.
 * A level with no best score yet hints after 8 s, and moving the cursor starts the wait again.
 */
public class HintCheck {
    /** What Arcade.run does for {@code ms} of play, a loop turn every {@code step} ms (the last one cut short). */
    private static void play(MatchGame g, int ms, int step) {
        for (int t = 0; t < ms; t += step) {
            g.playMs += Math.min(step, ms - t);
            g.tick();
        }
    }

    /** No hint {@code wait - 100} ms after now, a hint by {@code wait + step} ms. */
    private static void waits(MatchGame g, int wait, int step, String what) {
        play(g, wait - 100, step);
        RechargeCheck.check(g.hintA < 0, what + ": no hint after " + (wait - 100) + " ms (a tick every " + step + " ms)");
        play(g, 100 + step, step);
        RechargeCheck.check(g.hintA >= 0, what + ": the hint is up after " + (wait + step) + " ms");
    }

    public static void main(String[] args) {
        int[] steps = {20, 100, 350};
        for (int i = 0; i < steps.length; i++) {
            int step = steps[i];
            MatchGame g = RechargeCheck.round(600000, 1);
            g.best[1] = 100;
            g.key(Arcade.LEFT);
            waits(g, 12000, step, "(4)(5) after a key");
            g.key(Arcade.RIGHT);
            RechargeCheck.check(g.hintA < 0, "    a cursor move takes the hint away");
            play(g, 7000, step);
            g.key(Arcade.LEFT);
            waits(g, 12000, step, "    a cursor move starts the wait again");

            g = RechargeCheck.round(600000, 1);
            g.key(Arcade.LEFT);
            waits(g, 8000, step, "    no best score yet");

            g = RechargeCheck.board(true, 300000);
            g.best[1] = 100;
            g.motion = 0;
            g.key(Arcade.FIRE);
            g.key(Arcade.RIGHT);
            int frames = 0;
            while (g.phase != 0 && frames < 1000) {
                frames++;
                play(g, step, step);
            }
            RechargeCheck.check(g.score >= 90 && frames >= 10, "    the chain kept the board moving for " + frames * step + " ms (score " + g.score + ")");
            waits(g, 12000, step, "(6) after the chain came to rest");
        }
        if (RechargeCheck.fails > 0) {
            System.out.println(RechargeCheck.fails + " FAIL");
            System.exit(1);
        }
    }
}
