/*
 * The hub's 이어하기, for every game on the list: a round is played with keys, paused, and
 * brought back in a second hub from the kept record alone (seed + keys). The game that comes
 * back must equal the one that was paused, field for field, and still equal it after both
 * play on with the same keys. This is what holds a game to Game.java's two rules: a game that
 * read the clock, or let a bot job's length change the round, fails here.
 * Run by the build; a FAIL fails it.
 */
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Random;

public class HubCheck {
    static int bad;
    static final int[] KEYS = {'2', '4', '5', '5', '5', '6', '8', '#', '*', '0', '1', '3', '7', '9', -6};

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** Loop turns with a key before about one in three; stops when the round ends. Returns the turns done. */
    static int play(Hub h, Random keys, int turns) {
        int n = 0;
        for (; n < turns && h.state == Hub.PLAY; n++) {
            if (keys.nextInt(3) == 0) {
                int k = KEYS[keys.nextInt(KEYS.length)];
                if (k != -6 || h.game.soft() != null) h.keyPressed(k); // the left soft key would open the menu
            }
            if (h.state == Hub.PLAY) h.turn();
            // A bot job is finished within the step. The hub spreads a job over loop turns by the clock (50 ms a turn),
            // and here nothing may hang on the clock: a job cut short on a busy machine would shift every key after it by
            // a tick in one hub and not in the other. It also means a pause never falls between the tick that opens a job
            // and the job, which the record could not tell from the pause after it (playing back always does the job).
            while (h.state == Hub.PLAY && h.game.busy) h.turn();
        }
        return n;
    }

    /** Every field of the two games that is not static, by value; null if equal, else the first that differs. */
    static String differ(Object a, Object b) throws Exception {
        for (Class<?> c = a.getClass(); c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getName().equals("hub")) continue;
                f.setAccessible(true);
                Object x = f.get(a), y = f.get(b);
                if (x instanceof Random) {
                    x = ((Random) x).nextLong();
                    y = ((Random) y).nextLong();
                }
                if (x instanceof Game && y instanceof Game) { // a game played inside the game (둘 중 하나): by its fields too
                    String d = differ(x, y);
                    if (d != null) return c.getName() + "." + f.getName() + " > " + d;
                } else if (!same(x, y)) {
                    return c.getName() + "." + f.getName();
                }
            }
        }
        return null;
    }

    static boolean same(Object x, Object y) {
        if (x == null || y == null) return x == y;
        if (!x.getClass().isArray()) return x.equals(y);
        if (Array.getLength(x) != Array.getLength(y)) return false;
        for (int i = 0; i < Array.getLength(x); i++) if (!same(Array.get(x, i), Array.get(y, i))) return false;
        return true;
    }

    public static void main(String[] args) throws Exception {
        int n = Games.all().length;
        boolean ids = true;
        for (int i = 0; i < n; i++) for (int j = 0; j < i; j++) ids &= Games.all()[i].id() != Games.all()[j].id();
        ok(ids, "게임 " + n + "가지의 id 가 서로 다르다 (기록과 이어하기가 id 로 찾는다)");
        String list = "";
        for (int i = 0; i < n; i++) list += " " + Games.all()[i].id();
        ok(list.equals(" 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20"), "목록은 코드 순이고 빠진 게임이 없다:" + list + " (키 목록의 DOWN 수가 이 순서에 기댄다)");
        for (int i = 0; i < n; i++) {
            int back = 0, tried = 0, keysKept = 0;
            String first = null;
            for (int seed = 1; seed <= 12; seed++) {
                Hub a = new Hub(null);
                a.pick = i;
                a.level = seed % 3;
                a.start(1000 + seed);
                Random keys = new Random(seed);
                play(a, keys, 60 + seed * 70);
                if (a.state != Hub.PLAY) continue; // the round ended before the pause: nothing to bring back
                tried++;
                a.keyPressed(-7); // the right soft key: pause, and the record is written
                keysKept += (a.resume.length - 18) / 6;

                Hub b = new Hub(null);
                b.resume = (byte[]) a.resume.clone();
                b.keyPressed('5'); // logo -> title
                b.keyPressed('5'); // title -> menu, 이어하기 chosen
                b.keyPressed('5');
                for (int guard = 0; b.state == Hub.LOADING && guard < 1000000; guard++) b.replay();
                String d = b.state != Hub.PLAY || b.pick != i || b.level != a.level ? "state " + b.state : differ(a.game, b.game);

                a.keyPressed(-7); // 계속
                Random more = new Random(seed * 7);
                play(a, more, 400);
                play(b, new Random(seed * 7), 400);
                if (d == null) d = a.state != b.state ? "state after playing on" : differ(a.game, b.game);
                if (d == null) back++;
                else if (first == null) first = "seed " + seed + ": " + d;
            }
            ok(tried >= 6 && back == tried, a(i) + ": 멈춘 판 " + tried + "개를 시드와 키(모두 " + keysKept + "개)만으로 되살려 " + back + "개가 같고, 이어서 400틱 더 해도 같다"
                + (first == null ? "" : " — 다른 곳: " + first));
        }
        Hub h = new Hub(null);
        h.resume = new byte[] {9, 1, 0, 0, 0, 0};
        h.keyPressed('5');
        h.keyPressed('5');
        h.keyPressed('5');
        ok(h.state == Hub.MENU && h.resume == null, "깨진 이어하기 레코드는 버리고 메뉴에 남는다");
        if (bad > 0) System.exit(1);
    }

    static String a(int i) {
        return Games.all()[i].name();
    }
}
