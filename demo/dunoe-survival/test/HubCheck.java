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
import java.util.IdentityHashMap;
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
        return differ(a, b, new IdentityHashMap<Object, Object>());
    }

    /** What a game is made of besides numbers: another game, or a part the games share (its table of many, its promises). Those are compared field by field too. */
    static boolean part(Object x) {
        return x instanceof Game || x instanceof Table || x instanceof Pact;
    }

    static String differ(Object a, Object b, IdentityHashMap<Object, Object> seen) throws Exception {
        if (seen.put(a, b) != null) return null; // a part that points back at its game: already being compared
        for (Class<?> c = a.getClass(); c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getName().equals("hub")) continue;
                f.setAccessible(true);
                Object x = f.get(a), y = f.get(b);
                if (x instanceof Random) {
                    x = ((Random) x).nextLong();
                    y = ((Random) y).nextLong();
                }
                if (part(x) && y != null && x.getClass() == y.getClass()) { // a game played inside the game (둘 중 하나), a table, promises: by its fields too
                    String d = differ(x, y, seen);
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
        ok(list.equals(" 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25 26 27 28 29 30 31 32 33 34 35 36 37 38 39 40 41 42 43 44 45 46 47 48 49 50 51 52 53 54 55 56 57 58 59 60 61 62 63 64 65 66 67 68 69 70 71 72 73 74 75 76 77 78 79 80"), "목록은 코드 순이고 빠진 게임이 없다:" + list + " (키 목록의 DOWN 수가 이 순서에 기댄다)");
        for (int i = 0; i < n; i++) {
            int back = 0, tried = 0, keysKept = 0;
            String first = null;
            // Twelve seeds, each paused a little later than the one before. A game whose rounds are often over before the pause
            // (컵 속 무늬 ends the moment one side has no chips) gets more seeds, the same twelve pauses again, until six were paused.
            for (int seed = 1; seed <= 12 || tried < 6 && seed <= 60; seed++) {
                Hub a = new Hub(null);
                a.pick = i;
                a.level = seed % 3;
                a.start(1000 + seed);
                Random keys = new Random(seed);
                play(a, keys, 60 + ((seed - 1) % 12 + 1) * 70);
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
        finding(n);
        keeping(n);
        rows(n);
        byCode(n);
        if (bad > 0) System.exit(1);
    }

    /** A hub on the kinds' screen (자유 대전). */
    static Hub kinds() {
        Hub h = new Hub(null);
        h.keyPressed('5');
        h.keyPressed('5');
        h.keyPressed('5');
        return h;
    }

    static String ids(Hub h, int[] at) {
        String s = "";
        for (int i = 0; i < at.length; i++) s += " " + h.games[at[i]].id();
        return s;
    }

    /** 자유 대전: every game has a kind, 전체 has every game, the tabs stand in one order for good, and a game opens within four keys. */
    static void finding(int n) {
        Game[] all = Games.all();
        String none = "";
        int[] count = new int[Game.KINDS.length + 1];
        for (int i = 0; i < n; i++) {
            Game g = all[i];
            boolean fits = g.kind() >= 1 && g.kind() <= Game.KINDS.length && g.also() >= 0 && g.also() <= Game.KINDS.length && g.also() != g.kind()
                && g.bundle() >= 1 && g.bundle() <= Game.BUNDLES.length;
            if (fits) count[g.kind()]++;
            else none += " " + g.name();
        }
        String counts = "";
        for (int k = 1; k <= Game.KINDS.length; k++) counts += " " + Game.KINDS[k - 1] + " " + count[k];
        ok(none.length() == 0, "게임 " + n + "가지 모두 갈래가 하나 이상이고 묶음이 있다 (으뜸 갈래로 세면" + counts + ")" + (none.length() == 0 ? "" : " — 없는 게임:" + none));

        Hub h = kinds();
        String every = "", code = "";
        for (int i = 0; i < n; i++) code += " " + all[i].id();
        ok(h.state == Hub.CATS && ids(h, h.list(Hub.ALL, 0)).equals(code), "「전체」에는 " + n + "가지가 목록 순서대로 빠짐없이 있다");
        boolean filed = true;
        for (int i = 0; i < n; i++) {
            boolean main = false, also = all[i].also() == 0;
            int[] own = h.list(Hub.KIND0 + all[i].kind() - 1, 0);
            for (int k = 0; k < own.length; k++) main |= own[k] == i;
            for (int k = 0; all[i].also() > 0 && k < h.list(Hub.KIND0 + all[i].also() - 1, 0).length; k++) also |= h.list(Hub.KIND0 + all[i].also() - 1, 0)[k] == i;
            filed &= main && also;
        }
        for (int t = Hub.KIND0; t < Hub.TABS; t++) {
            int[] in = h.list(t, 0);
            for (int k = 0; k < in.length; k++) filed &= all[in[k]].kind() == t - Hub.KIND0 + 1 || all[in[k]].also() == t - Hub.KIND0 + 1;
        }
        ok(filed, "게임마다 제 갈래 탭(과 버금 갈래 탭)에 있고, 갈래 탭에는 그 갈래 게임만 있다");
        int two = h.list(Hub.ALL, 1).length, more = h.list(Hub.ALL, 2).length;
        ok(two > 0 && more > 0 && two + more == n, "인원 거르기는 「전체」를 둘이서 " + two + "가지와 여럿이 " + more + "가지로 가른다 (합 " + n + ")");

        String order = "", walked = "", want = "";
        for (int t = 0; t < Hub.TABS; t++) {
            order += " " + Hub.tabName(t);
            if (t < Hub.KIND0 || h.list(t, 0).length > 0) want += " " + Hub.tabName(t);
        }
        h.keyPressed(-6); // 전체
        for (int guard = 0; guard < 2 * Hub.TABS && (guard == 0 || h.tab != Hub.ALL); guard++, h.keyPressed('6')) walked += " " + Hub.tabName(h.tab);
        ok(order.equals(" 전체 최근 즐겨찾기 계산 기억 심리 베팅 경매 공간 추리 정체 눈치 연합") && walked.equals(want),
            "분류 탭의 순서는 고정이다:" + order + " — 목록에서 6 으로 걸으면 게임이 있는 탭만 그 순서로 돈다:" + walked);

        // The keypad: each kind's own key, * the starred, # the latest, and a kind without a game stays shut.
        String keys = "";
        for (int c = 1; c <= 12; c++) {
            Hub k = kinds();
            int key = c <= 9 ? '0' + c : c == 10 ? '*' : c == 11 ? '0' : '#';
            k.keyPressed(key);
            boolean empty = Hub.CELL_TAB[c] >= Hub.KIND0 && k.list(Hub.CELL_TAB[c], 0).length == 0;
            if (empty ? k.state != Hub.CATS : k.state != Hub.GAMES || k.tab != Hub.CELL_TAB[c]) keys += " " + (char) key;
        }
        ok(keys.length() == 0, "갈래 화면의 숫자키 1 ~ 9, 0 은 그 갈래를, * 는 즐겨찾기를, # 은 최근을 연다 (게임이 없는 갈래는 안 열린다)"
            + (keys.length() == 0 ? "" : " — 다른 키:" + keys));
        // From the kinds' screen every game opens within four keys. A kind of five games or fewer: its number key, up or
        // down at most twice (the list runs on from its end to its start), 5. A longer kind: its number key, then 0 and the
        // game's two digits, which opens it without a 5. (Until a kind had six games the first way alone held this.)
        int far = 0, byCode = 0;
        String late = "";
        for (int i = 0; i < n; i++) {
            Hub k = kinds();
            int kind = all[i].kind(), id = all[i].id(), pressed = 1;
            k.keyPressed(kind == 10 ? '0' : '0' + kind);
            int at = -1;
            for (int r = 0; r < k.shown.length; r++) if (k.shown[r] == i) at = r;
            int down = at, up = k.shown.length - at, steps = Math.min(down, up);
            if (at >= 0 && steps <= 2) {
                for (int s = 0; s < steps; s++) k.keyPressed(down <= up ? '8' : '2');
                if (k.state != Hub.GAMES || k.shown[k.row] != i) late += " " + all[i].name() + "(커서)";
                k.keyPressed('5');
                pressed += steps + 1;
            } else {
                k.keyPressed('0');
                k.keyPressed('0' + id / 10);
                k.keyPressed('0' + id % 10);
                pressed += 3;
                byCode++;
            }
            if (at < 0 || k.state != Hub.LEVEL || k.pick != i || pressed > 4) late += " " + all[i].name();
            far = Math.max(far, pressed);
        }
        ok(late.length() == 0, "갈래 화면에서 어느 게임이든 키 네 번 안에 열린다 (갈래 숫자 + 위아래 두 번까지 + 5, 그보다 먼 " + byCode + "가지는 갈래 숫자 + 0 과 번호 두 자리. 가장 먼 게임이 " + far + "번)"
            + (late.length() == 0 ? "" : " — 못 연 게임:" + late));
    }

    /** What the list keeps (the second record), and that the first record is still what every earlier jar wrote and reads. */
    static void keeping(int n) {
        Hub a = kinds();
        a.keyPressed(-6); // 전체
        a.keyPressed('8');
        a.keyPressed('8');
        a.keyPressed('*'); // the third game is starred, and the hub writes its records
        int x = a.shown[a.row];
        Hub b = new Hub(null);
        b.unpackLists(a.packLists());
        boolean kept = a.fav[x] && b.fav[x] && ids(b, b.list(Hub.FAVS, 0)).equals(" " + b.games[x].id());
        a.keyPressed('*');
        Hub c = new Hub(null);
        c.unpackLists(b.packLists());
        c.unpackLists(a.packLists());
        ok(kept && !a.fav[x] && c.list(Hub.FAVS, 0).length == 0, "즐겨찾기: * 로 넣은 " + a.games[x].name() + "가 레코드를 다시 읽은 허브에도 남고, 다시 * 로 빼면 빠진 채로 남는다");

        a = new Hub(null);
        a.pick = 4;
        a.start(1);
        a.pick = 9;
        a.start(2);
        a.pick = 4;
        a.start(3);
        b = new Hub(null);
        b.unpackLists(a.packLists());
        ok(ids(b, b.list(Hub.RECENT, 0)).equals(" " + a.games[4].id() + " " + a.games[9].id()), "최근 한 것: 시작한 게임이 맨 앞으로 오고(같은 게임은 한 번만) 다시 읽어도 그 순서다:"
            + ids(b, b.list(Hub.RECENT, 0)));

        // An old save: the first record alone, as a jar from before 열 고개 wrote it (layout 2), and as one from before the season did (layout 1).
        // Today's layout is 3: layout 2 with the open calendar (a byte) and 열 고개's season after the season of seven days.
        Hub old = new Hub(null);
        for (int i = 0; i < n; i++) {
            old.plays[i] = 3 + i;
            old.wins[i] = 1 + i % 3;
            old.best[i] = 100 * i + 7;
        }
        old.pick = 6;
        old.level = Game.HARD;
        old.season.begin();
        old.season.day = 3;
        old.season.outs = 2;
        old.season.crowns = 1;
        old.start(77);
        play(old, new Random(5), 40);
        if (old.state == Hub.PLAY) old.keyPressed(-7); // paused: the round is in the record
        byte[] v3 = old.pack(), v2 = cut(v3, 7 + 9 * n + Season.BYTES, Season.BYTES + 1), v1 = cut(v2, 7 + 9 * n, Season.BYTES);
        v2[0] = 2;
        v1[0] = 1;
        Hub two = new Hub(null), one = new Hub(null);
        two.unpack(v2);
        one.unpack(v1);
        boolean scores = true, lists = true;
        for (int i = 0; i < n; i++) {
            scores &= two.plays[i] == 3 + i && two.wins[i] == 1 + i % 3 && one.plays[i] == 3 + i && one.wins[i] == 1 + i % 3 && one.best[i] == old.best[i] && two.best[i] == old.best[i];
            lists &= !two.fav[i] && !one.fav[i];
        }
        lists &= two.list(Hub.RECENT, 0).length == 0 && one.list(Hub.RECENT, 0).length == 0;
        boolean round = old.resume != null && same(two.resume, old.resume) && same(one.resume, old.resume);
        boolean season = two.season.day == 3 && two.season.outs == 2 && two.season.crowns == 1 && one.season.day == 0;
        season &= two.season.plan == Season.WEEK && two.plans[Season.PASSES].day == 0 && one.plans[Season.PASSES].day == 0;
        ok(scores && round && season && lists && v3[0] == 3 && v3.length == v2.length + Season.BYTES + 1 && same(two.pack(), v3), "옛 저장(첫 레코드뿐 · 형식 2)을 읽으면 기록과 이어하기 판(키 " + (old.resume.length - 18) / 6
            + "개)과 시즌(3일째)이 그대로 남고 별표와 최근은 비어 있다. 형식 1 은 시즌만 없다. 다시 쓰면 지금 형식(3 · 열 고개 아홉 바이트가 붙는다)이고 지금 허브가 쓴 것과 바이트까지 같다 (" + v3.length + "바이트, 형식 2 는 " + v2.length + "바이트)");
        two.keyPressed('5');
        two.keyPressed('5');
        two.keyPressed('5'); // 이어하기
        for (int guard = 0; two.state == Hub.LOADING && guard < 1000000; guard++) two.replay();
        String d = null;
        try {
            d = two.state != Hub.PLAY ? "state " + two.state : differ(old.game, two.game);
        } catch (Exception e) {
            d = "" + e;
        }
        ok(d == null, "옛 저장의 이어하기 판이 그대로 돌아온다" + (d == null ? "" : " — 다른 곳: " + d));
        Hub junk = new Hub(null);
        junk.unpackLists(a.packLists());
        byte[] before = junk.packLists();
        junk.unpackLists(new byte[] {9, 1, 1});
        junk.unpackLists(new byte[] {1, 5, 1});
        junk.unpackLists(null);
        Hub later = new Hub(null);
        later.unpackLists(new byte[] {1, 2, 99, (byte) junk.games[2].id(), 2, 98, (byte) junk.games[5].id()}); // ids no game has: a list written by a later jar
        ok(same(junk.packLists(), before) && later.fav[2] && ids(later, later.list(Hub.RECENT, 0)).equals(" " + later.games[5].id()),
            "둘째 레코드가 깨졌으면 아무것도 바꾸지 않고, 모르는 게임 번호는 건너뛴다");
    }

    /** {@code b} without the {@code len} bytes from {@code at}. */
    static byte[] cut(byte[] b, int at, int len) {
        byte[] out = new byte[b.length - len];
        System.arraycopy(b, 0, out, 0, at);
        System.arraycopy(b, at + len, out, at, b.length - at - len);
        return out;
    }

    /** The list is a table of rows: each says of its game what the game says of itself, and no game is made until one is picked. */
    static void rows(int n) {
        Hub h = new Hub(null);
        Game[] all = Games.all();
        String off = "";
        int made = 0;
        for (int i = 0; i < n; i++) {
            Games.Row r = h.games[i];
            Game g = all[i];
            if (r.id() != g.id() || !r.name().equals(g.name()) || r.seats() != g.seats() || r.kind() != g.kind() || r.also() != g.also() || r.bundle() != g.bundle()
                || r.tint() != g.tint()) off += " " + g.name();
        }
        ok(h.games.length == n && off.length() == 0, "목록 표 " + n + "줄의 번호, 이름, 인원, 갈래, 묶음이 그 게임이 말하는 것과 같다" + (off.length() == 0 ? "" : " — 다른 줄:" + off));
        h.keyPressed('5');
        h.keyPressed('5');
        h.keyPressed('5'); // 자유 대전: the kinds
        h.keyPressed(-6); // 전체
        for (int i = 0; i < n; i++) h.keyPressed('8');
        h.keyPressed('#');
        h.keyPressed('6');
        h.pack();
        h.packLists();
        for (int i = 0; i < n; i++) if (h.games[i].made()) made++;
        h.pick = 6;
        h.start(5);
        int after = 0;
        for (int i = 0; i < n; i++) if (h.games[i].made()) after++;
        ok(made == 0 && after == 1 && h.games[6].made() && h.game == h.games[6].game(), "허브를 열고 갈래와 목록을 오가고 저장을 해도 만들어진 게임은 " + made
            + "개이고, 한 게임을 시작하면 그 게임 " + after + "개만 만들어진다");
    }

    /** The list's 0 and two digits: to the game of that code from any tab, whatever its place on the list. */
    static void byCode(int n) {
        Game[] all = Games.all();
        String miss = "";
        for (int i = 0; i < n; i++) {
            Hub k = kinds();
            int id = all[i].id(), other = all[(i + 7) % n].kind();
            k.keyPressed(other == 10 ? '0' : '0' + other); // some kind's list: most often not this game's
            k.keyPressed('0');
            k.keyPressed('0' + id / 10);
            boolean typing = k.state == Hub.GAMES && k.findN == 1;
            k.keyPressed('0' + id % 10);
            boolean there = typing && k.state == Hub.LEVEL && k.pick == i && k.findN < 0;
            k.keyPressed(-7); // back: the list it lands on has the game under the cursor
            there &= k.state == Hub.GAMES && k.shown.length > 0 && k.shown[k.row] == i;
            if (!there) miss += " " + all[i].name();
        }
        ok(miss.length() == 0, "번호로 찾기: 어느 탭의 목록에서든 0 과 번호 두 자리로 그 게임이 열리고(" + n + "가지 모두), 뒤로 가면 그 게임에 커서가 있는 목록이다"
            + (miss.length() == 0 ? "" : " — 안 열린 게임:" + miss));
        Hub k = kinds();
        k.keyPressed(-6);
        k.keyPressed('0');
        k.keyPressed('9');
        k.keyPressed('9');
        boolean none = k.state == Hub.GAMES && k.findN < 0 && k.toast != null;
        k.keyPressed('0');
        k.keyPressed('0');
        k.keyPressed('0');
        none &= k.state == Hub.GAMES && k.findN < 0;
        int row = k.row, tab = k.tab;
        k.keyPressed('0');
        k.keyPressed('2');
        k.keyPressed('#'); // not a digit: the typing ends, and # does what # does
        boolean ended = k.findN < 0 && k.state == Hub.GAMES && k.seatF == 1;
        k.keyPressed('8'); // and 8 is 8 again
        ended &= k.state == Hub.GAMES && k.tab == tab && (k.shown.length < 2 || k.row == 1);
        ok(none && ended && row == 0, "번호로 찾기: 없는 번호(99, 00)는 목록에 남아 알림을 띄우고, 번호를 치다가 다른 키를 누르면 그 키가 제 일을 한다");
    }

    static String a(int i) {
        return Games.all()[i].name();
    }
}
