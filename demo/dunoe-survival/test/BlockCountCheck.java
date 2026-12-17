/*
 * 블록 세기 (G13): the rules the plan lists and the turning heap's own (what shows from where,
 * the order of painting, the angle by the tick), checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class BlockCountCheck {
    static int bad;
    static final int P = BlockCount.P, TURN = BlockCount.TURN, LOOKS = BlockCount.LOOKS, TALL = BlockCount.TALL;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static BlockCount game(long seed, int me, int others) {
        BlockCount g = new BlockCount();
        g.start(seed, new int[] {me, others, others, others});
        return g;
    }

    static void type(BlockCount g, int answer) {
        PlayCheck.key(g, '#', 0);
        if (answer > 9) PlayCheck.key(g, '0' + answer / 10, 0);
        PlayCheck.key(g, '0' + answer % 10, 0);
        PlayCheck.key(g, 0, Game.SOFT);
    }

    /** What a painting draws, as one number: every call and its arguments, in order. Also how many lines, and the strings. */
    static final class Ink extends Graphics {
        long sum = 1;
        int lines;
        String strings = "";

        void add(int... v) {
            for (int i = 0; i < v.length; i++) sum = sum * 1000003 + v[i];
        }

        public void setColor(int rgb) {
            add(1, rgb);
        }

        public void fillRect(int x, int y, int w, int h) {
            add(2, x, y, w, h);
        }

        public void fillRoundRect(int x, int y, int w, int h, int aw, int ah) {
            add(3, x, y, w, h, aw, ah);
        }

        public void fillArc(int x, int y, int w, int h, int s, int a) {
            add(4, x, y, w, h, s, a);
        }

        public void drawLine(int x1, int y1, int x2, int y2) {
            add(5, x1, y1, x2, y2);
            lines++;
        }

        public void fillTriangle(int x1, int y1, int x2, int y2, int x3, int y3) {
            add(6, x1, y1, x2, y2, x3, y3);
        }

        public void drawString(String s, int x, int y, int anchor) {
            add(7, s.hashCode(), x, y, anchor);
            strings += s + "|";
        }
    }

    static Ink frame(BlockCount g, boolean moves, int part) {
        Ink ink = new Ink();
        g.scene(ink, 30, 240, 300, moves, part);
        return ink;
    }

    /**
     * Whether a point on top of pillar (x, y) is hidden from angle a, the long way: not by
     * walking the cells under the line to the eye as the game does, but by asking every other
     * pillar, as a box, whether the line passes over its cell and comes in below its top. The
     * point is (x + ox / d, y + oy / d); the distances along the line are fractions, compared
     * exactly.
     */
    static boolean hiddenTheLongWay(int[] h, int n, int x, int y, int ox, int oy, int d, int a) {
        long vx = -BlockCount.sin(a), vy = BlockCount.cos(a), ax = Math.abs(vx), ay = Math.abs(vy);
        long fx = x * d + ox, fy = y * d + oy; // the point, in d-ths of a cell
        for (int c = 0; c < n * n; c++) {
            if (h[c] <= h[y * n + x]) continue;
            // In along x after ix / ax and out after (ix + d) / ax; the same along y. Standing still along an axis, the line is over the cell's strip or never.
            long ix = vx > 0 ? (c % n) * d - fx : fx - (c % n + 1) * d, iy = vy > 0 ? (c / n) * d - fy : fy - (c / n + 1) * d;
            if (ax == 0 && (ix >= 0 || ix + d <= 0) || ay == 0 && (iy >= 0 || iy + d <= 0)) continue;
            // The later way in (num / den) and the earlier way out.
            long inN, inD, outN, outD;
            if (ax == 0 || ay != 0 && iy * ax >= ix * ay) {
                inN = iy;
                inD = ay;
            } else {
                inN = ix;
                inD = ax;
            }
            if (ax == 0 || ay != 0 && (iy + d) * ax <= (ix + d) * ay) {
                outN = iy + d;
                outD = ay;
            } else {
                outN = ix + d;
                outD = ax;
            }
            if (inN < 0) continue; // the pillar is behind the point, or the point is on it
            if (outN * inD <= inN * outD) continue; // only touched, at a corner
            if ((h[c] - h[y * n + x]) * d * inD * BlockCount.HIGH > (inN << 14) * BlockCount.DEEP) return true;
        }
        return false;
    }

    /** How many of the k by k points spread over the top of (x, y) show from angle a, the long way. */
    static int open(int[] h, int n, int x, int y, int k, int a) {
        int open = 0;
        for (int i = 0; i < k * k; i++) if (!hiddenTheLongWay(h, n, x, y, 2 * (i % k) + 1, 2 * (i / k) + 1, 2 * k, a)) open++;
        return open;
    }

    /**
     * Whether pillar a stands between the eye and some part of pillar b at this angle, in
     * decimals: points all through b are followed towards the eye, and a is in the way of one
     * if the line comes over a's cell below a's top.
     */
    static boolean covers(int[] h, int n, int a, int b, int angle) {
        double vx = -BlockCount.sin(angle) / 16384.0, vy = BlockCount.cos(angle) / 16384.0, up = (double) BlockCount.DEEP / BlockCount.HIGH;
        for (int i = 0; i < 16 * (h[b] + 1); i++) {
            double x = b % n + (2 * (i % 4) + 1) / 8.0, y = b / n + (2 * (i / 4 % 4) + 1) / 8.0, z = i / 16, in = 0, out = 1e9;
            for (int k = 0; k < 2; k++) {
                double v = k == 0 ? vx : vy, p = k == 0 ? x : y, lo = k == 0 ? a % n : a / n;
                if (v == 0) {
                    if (p <= lo || p >= lo + 1) out = -1;
                    continue;
                }
                in = Math.max(in, Math.min((lo - p) / v, (lo + 1 - p) / v));
                out = Math.min(out, Math.max((lo - p) / v, (lo + 1 - p) / v));
            }
            if (out - in > 1e-6 && z + in * up < h[a] - 1e-6) return true;
        }
        return false;
    }

    static String series(int me, int others) {
        int first = 0, points = 0, nobody = 0, ticks = 0, problems = 0;
        for (int seed = 1; seed <= 100; seed++) {
            BlockCount g = game(seed, me, others);
            while (!g.over) {
                boolean solving = g.phase == BlockCount.P_SOLVE;
                PlayCheck.turn(g);
                if (solving) ticks++;
                if (solving && g.phase == BlockCount.P_REST) {
                    problems++;
                    if (g.solver < 0) nobody++;
                }
            }
            if (g.place(0) == 1) first++;
            points += g.points[0];
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 셋 100판: 1등 " + first + "번, 평균 " + points / 100 + "." + points % 100 / 10 + points % 10
            + "문제, 문제마다 평균 " + ticks / problems / 10 + "초, 아무도 못 맞힌 문제 " + nobody + "/" + problems;
    }

    /** The count a painting of the answer shows at the top right: the first string that ends in 개 and names no level. */
    static int counted(Ink ink) {
        String[] s = ink.strings.split("\\|");
        for (int i = 0; i < s.length; i++) if (s[i].endsWith("개") && s[i].indexOf("층") < 0 && s[i].indexOf(" ") < 0) return Integer.parseInt(s[i].substring(0, s[i].length() - 1));
        return -1;
    }

    public static void main(String[] args) {
        // The angle: whole numbers only, and close to the real sine.
        int off = 0;
        for (int a = 0; a < TURN; a++) {
            off = Math.max(off, (int) Math.ceil(Math.abs(BlockCount.sin(a) - 16384 * Math.sin(2 * Math.PI * a / TURN))));
            off = Math.max(off, (int) Math.ceil(Math.abs(BlockCount.cos(a) - 16384 * Math.cos(2 * Math.PI * a / TURN))));
        }
        ok(off <= 2 && BlockCount.sin(-TURN / 4) == -16384 && BlockCount.cos(5 * TURN) == 16384,
            "    각도는 정수다: 한 바퀴 " + TURN + "칸의 모든 각도에서 sin 과 cos 가 참값의 16384배와 " + off + " 이하로 다르다");

        // (3) What shows, by hand. The eye is on the +y side at angle 0 and goes round from there.
        int[] pit = {1, 1, 1, 1, 0, 1, 1, 1, 1}, wall = {0, 0, 0, 0, 0, 0, 0, 3, 0}, ridge = {0, 1, 0, 0, 1, 0, 0, 1, 0};
        ok(!BlockCount.seen(pit, 3) && BlockCount.seen(new int[] {1, 1, 1, 1, 1, 1, 1, 1, 1}, 3) && BlockCount.seen(new int[] {1, 1, 1, 1, 0, 1, 1, 0, 1}, 3),
            "(3) 사방이 막힌 낮은 칸은 어느 각도에서도 안 보여 문제로 못 낸다. 채우거나 한쪽을 트면 낸다");
        ok(!BlockCount.shows(wall, 3, 1, 1, BlockCount.look(0)) && BlockCount.shows(wall, 3, 1, 1, BlockCount.look(0) + TURN / 2) && BlockCount.seen(wall, 3) && BlockCount.seen(ridge, 3),
            "(3) 세 층 기둥 뒤의 빈칸은 그쪽에서는 가려지고 반 바퀴 돌면 보인다. 종전에는 못 내던 가운데 줄만 선 더미도 이제 낸다");
        // The rule against asking every pillar: random heaps of any shape, each cell from two angles.
        Random r = new Random(13);
        int cells = 0, differ = 0, hid = 0;
        int[] any = new int[25];
        for (int i = 0; i < 3000; i++) {
            int n = 2 + r.nextInt(4);
            for (int c = 0; c < n * n; c++) any[c] = r.nextInt(TALL + 1);
            for (int k = 0; k < 2; k++) {
                int a = k == 0 ? BlockCount.look(r.nextInt(LOOKS)) : r.nextInt(TURN / 256) * 256 + r.nextInt(2) * r.nextInt(256);
                for (int c = 0; c < n * n; c++) {
                    boolean shows = open(any, n, c % n, c / n, 4, a) >= BlockCount.HALF;
                    cells++;
                    if (!shows) hid++;
                    if (shows != BlockCount.shows(any, n, c % n, c / n, a)) differ++;
                }
            }
        }
        ok(differ == 0 && hid > cells / 10, "(3) 보임 판정 = 기둥마다 상자로 물어본 결과: 아무 더미 3000개를 두 각도씩(행, 열, 대각선 방향 포함), " + cells + "칸 모두 같다 (가려진 칸 " + hid + ")");

        // (2) (3) on every heap the game asks.
        boolean sums = true, seen = true, sized = true;
        int heaps = 0, tries = 0, most = 0, least = 100, biggest = 0, needTurn = 0, thin = 64, rising = 0;
        for (int level = 0; level < 3; level++) {
            for (int seed = 1; seed <= 70; seed++) {
                BlockCount g = game(seed * 31 + level, level, level);
                int at = -1;
                while (!g.over) {
                    PlayCheck.turn(g);
                    if (g.phase != BlockCount.P_SOLVE || g.prob == at) continue;
                    at = g.prob;
                    heaps++;
                    tries += g.tries;
                    most = Math.max(most, g.tries);
                    int n = g.n, cubes = 0;
                    for (int z = 0; z < TALL; z++) for (int c = 0; c < n * n; c++) if (g.tall[c] > z) cubes++;
                    boolean fromOne = true, inward = true;
                    for (int c = 0; c < n * n; c++) {
                        int best = 0, fine = 0;
                        for (int k = 0; k < LOOKS; k++) {
                            best = Math.max(best, open(g.tall, n, c % n, c / n, 4, BlockCount.look(k)));
                            fine = Math.max(fine, open(g.tall, n, c % n, c / n, 8, BlockCount.look(k)));
                        }
                        seen &= best >= BlockCount.HALF;
                        thin = Math.min(thin, fine);
                        fromOne &= open(g.tall, n, c % n, c / n, 4, BlockCount.look(0)) >= BlockCount.HALF;
                        sized &= g.tall[c] >= 0 && g.tall[c] <= TALL;
                        int x = c % n, y = c / n, ix = x < (n - 1) / 2 ? x + 1 : x > n / 2 ? x - 1 : x, iy = y < (n - 1) / 2 ? y + 1 : y > n / 2 ? y - 1 : y;
                        inward &= g.tall[c] <= g.tall[y * n + ix] && g.tall[c] <= g.tall[iy * n + x];
                    }
                    if (!fromOne) needTurn++;
                    if (!inward) rising++;
                    sums &= g.answer == cubes && g.answer == BlockCount.count(g.tall, n) && g.answer < 100;
                    seen &= BlockCount.seen(g.tall, n);
                    sized &= n == BlockCount.SIZE[level];
                    least = Math.min(least, g.answer);
                    biggest = Math.max(biggest, g.answer);
                }
            }
        }
        ok(heaps >= 1000 && sums && sized, "(2) 정답 = 기둥 높이 합: 낸 더미 " + heaps + "개 모두 블록을 층마다 센 수와 같다 (가장 적은 답 " + least + ", 가장 많은 답 " + biggest + ", 기둥은 4층까지)");
        ok(seen && thin >= 32, "(3) 숨은 칸 없음: " + heaps + "개 모두 모든 기둥 윗면과 빈 바닥 칸이 한 바퀴 " + LOOKS + "각 중 어느 각도에서 16점 중 " + BlockCount.HALF
            + "점 이상 보인다 (촘촘히 64점으로 재도 가장 덜 보이는 칸이 " + thin + "점으로 절반 이상), 더미 하나에 평균 " + tries * 10 / heaps / 10 + "." + tries * 10 / heaps % 10 + "번 (가장 많이 " + most + "번) 만에 나온다");
        ok(needTurn > heaps / 2, "(3) 그 판정은 한 바퀴 전체에 걸려 있다: 한 각도만으로는 다 보이지 않는 더미가 " + needTurn + "개다");
        ok(rising > heaps / 2, "(1) 가운데가 높다는 제한은 풀렸다: 바깥 기둥이 안쪽보다 높은 더미가 " + rising + "개다");
        ok(BlockCount.count(BlockCount.EXAMPLE, 3) == 16 && BlockCount.seen(BlockCount.EXAMPLE, 3), "    도움말 그림의 답: 16개");

        // The order of painting: whenever one pillar stands in front of part of another, it is painted later.
        r = new Random(21);
        int pairs = 0, wrong = 0;
        int[] seq = new int[25], pos = new int[25];
        for (int i = 0; i < 300; i++) {
            int n = 2 + r.nextInt(4), a = i % 3 == 0 ? r.nextInt(8) * TURN / 8 : i % 3 == 1 ? BlockCount.look(r.nextInt(LOOKS)) : r.nextInt(TURN);
            for (int c = 0; c < n * n; c++) any[c] = r.nextInt(TALL + 1);
            BlockCount.order(n, a, seq);
            boolean[] in = new boolean[n * n];
            for (int c = 0; c < n * n; c++) {
                pos[seq[c]] = c;
                in[seq[c]] = true;
            }
            for (int c = 0; c < n * n; c++) if (!in[c]) wrong++;
            for (int front = 0; front < n * n; front++) {
                for (int back = 0; back < n * n; back++) {
                    if (front == back || any[front] == 0 || any[back] == 0 || !covers(any, n, front, back, a)) continue;
                    pairs++;
                    if (pos[front] < pos[back]) wrong++;
                }
            }
        }
        ok(wrong == 0 && pairs > 5000, "    그리는 순서: 아무 더미 300개의 각도마다, 앞 기둥이 뒤 기둥을 가리는 " + pairs + "쌍 모두 뒤 기둥을 먼저 그린다");

        // The turning: by the tick and the keys alone.
        BlockCount g = game(5, -1, Game.EASY), twin = game(5, -1, Game.EASY), other = game(5, -1, Game.EASY);
        boolean same = true, smooth = true, moved = true;
        long last = 0;
        int start = 0, round = -1;
        for (int t = 0; t < 400; t++) {
            if (g.phase == BlockCount.P_SOLVE && g.elapsed == 0) start = g.ang;
            BlockCount[] three = {g, twin, other};
            for (int k = 0; k < 3; k++) {
                int at = k < 2 ? t : t - 3; // the third presses the same keys three ticks later
                if (at == 150) PlayCheck.key(three[k], '6', Game.RIGHT);
                if (at == 170) PlayCheck.key(three[k], 0, Game.RELEASE);
                if (at == 200) PlayCheck.key(three[k], '5', Game.FIRE);
                if (at == 230) PlayCheck.key(three[k], '4', Game.LEFT);
                PlayCheck.turn(three[k]);
            }
            if (g.phase != BlockCount.P_SOLVE) continue;
            smooth &= Math.abs(g.ang - g.was) <= BlockCount.FAST;
            for (int part = 0; part <= 100; part += 50) {
                Ink a = frame(g, true, part), b = frame(twin, true, part);
                same &= g.ang == twin.ang && a.sum == b.sum;
                moved &= part == 0 || a.sum != last || Math.abs(g.ang - g.was) < BlockCount.SPIN / 2;
                last = a.sum;
            }
            if (g.elapsed == 140) round = g.ang - start;
        }
        ok(round == 140 * BlockCount.SPIN && Math.abs(round - TURN) < TURN / 1000, "    저절로 도는 속도: 140틱(14초)에 " + round + "칸, 한 바퀴는 " + TURN + "칸");
        ok(same && g.ang != other.ang, "    같은 시드와 같은 틱의 키면 틱마다 같은 각도와 같은 그림이다 (틱 사이 0, 50, 100 세 장씩). 키가 세 틱 늦으면 각도가 다르다");
        ok(smooth && moved, "    각도는 틱마다 이어진다: 한 틱에 " + BlockCount.FAST + "칸(" + BlockCount.FAST * 360 / TURN + "도)을 넘게 뛰지 않고, 틱 사이의 그림도 장마다 다르다");

        // Keys: 4 and 6 while held, 5 to stop and go.
        g = game(9, -1, Game.EASY);
        while (g.phase != BlockCount.P_SOLVE) PlayCheck.turn(g);
        for (int s = 1; s < P; s++) g.botAt[s] = 100000; // the bots stay out of this one
        ok(g.live() && g.vel == BlockCount.SPIN, "    돌아가는 화면이다: 허브가 틱 사이에도 그리고, 키를 떼는 것도 알려 준다");
        PlayCheck.key(g, '6', Game.RIGHT);
        for (int i = 0; i < 5; i++) PlayCheck.turn(g);
        boolean fast = g.vel == BlockCount.FAST;
        PlayCheck.key(g, 0, Game.RELEASE);
        for (int i = 0; i < 12; i++) PlayCheck.turn(g);
        boolean slow = g.vel > 0 && g.vel <= BlockCount.SPIN;
        PlayCheck.key(g, '4', Game.LEFT);
        PlayCheck.turn(g);
        PlayCheck.key(g, 0, Game.RELEASE);
        for (int i = 0; i < 12; i++) PlayCheck.turn(g);
        ok(fast && slow && g.vel < 0 && g.vel >= -BlockCount.SPIN, "    6 을 누르는 동안 오른쪽으로 다섯 배 빨리 돌고, 떼면 천천히 돈다. 4 는 왼쪽이고 뗀 뒤에도 그쪽으로 돈다");
        PlayCheck.key(g, '5', Game.FIRE);
        for (int i = 0; i < 12; i++) PlayCheck.turn(g);
        boolean still = g.vel == 0 && g.ang == g.was && g.stopped;
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.turn(g);
        boolean nudged = g.ang != g.was;
        PlayCheck.key(g, 0, Game.RELEASE);
        for (int i = 0; i < 15; i++) PlayCheck.turn(g);
        still &= g.vel == 0;
        PlayCheck.key(g, '5', Game.FIRE);
        for (int i = 0; i < 12; i++) PlayCheck.turn(g);
        ok(still && nudged && g.vel > 0 && !g.stopped, "    5 는 멈춘다. 멈춘 채로 6 을 누르면 그동안만 돌고, 5 를 다시 누르면 또 돈다");

        // A wrong answer locks answering for 20 seconds.
        g = game(9, -1, Game.EASY);
        while (g.phase != BlockCount.P_SOLVE) PlayCheck.turn(g);
        for (int s = 1; s < P; s++) g.botAt[s] = 100000;
        type(g, g.answer + 1);
        ok(g.lock == 200 && g.points[0] == 0, "    오답이면 20초(200틱) 잠긴다: " + g.lock + "틱");
        for (int i = 0; i < 199; i++) PlayCheck.turn(g);
        type(g, g.answer);
        ok(g.points[0] == 0 && g.phase == BlockCount.P_SOLVE && !g.typing, "    잠긴 199틱째에는 답을 쓸 수 없다");
        PlayCheck.turn(g);
        type(g, g.answer);
        ok(g.points[0] == 1 && g.solver == 0 && g.phase == BlockCount.P_REST, "    20초(200틱) 뒤에는 정답이 받아들여진다");

        // The movement: levels coming down as a problem opens, and counted up as the answer shows.
        int high = 0, before = -1;
        for (int c = 0; c < g.n * g.n; c++) high = Math.max(high, g.tall[c]);
        int[] asked = (int[]) g.tall.clone();
        boolean climbs = true;
        String counts = "";
        while (g.phase == BlockCount.P_REST && g.wait > 1) {
            int now = counted(frame(g, true, 0));
            climbs &= now >= before;
            if (now != before) counts += " " + now;
            before = now;
            PlayCheck.turn(g);
        }
        ok(climbs && before == g.answer && counts.trim().split(" ").length > high && counted(frame(g, false, 100)) == g.answer,
            "    정답을 보일 때 수가 층마다 세어 올라간다:" + counts + " (" + high + "층 더미, 움직임을 끄면 바로 " + g.answer + ")");
        g = game(9, -1, Game.EASY);
        while (g.phase != BlockCount.P_SOLVE) PlayCheck.turn(g);
        int lines = 0;
        boolean grows = java.util.Arrays.equals(asked, g.tall);
        for (int level = 0; level < high; level++) {
            Ink falling = frame(g, true, 0); // the level has just appeared, a block's height above its place
            for (int i = 0; i < BlockCount.FALL / 100; i++) PlayCheck.turn(g);
            Ink down = frame(g, true, 0);
            grows &= down.lines > lines && falling.sum != down.sum;
            lines = down.lines;
            for (int i = BlockCount.FALL / 100; i < BlockCount.RISE / 100; i++) PlayCheck.turn(g);
        }
        ok(grows && lines == frame(g, false, 0).lines && frame(g, true, 0).sum == frame(g, false, 0).sum,
            "    문제가 열릴 때 블록이 한 층씩 내려앉는다: " + high + "층 더미의 층마다 그린 선이 늘어 " + lines + "개가 되고, 다 내려앉으면 움직임을 끈 화면과 같다");

        // Inside 둘 중 하나 the same heap turns, and the keys let go reach it.
        EitherOr either = new EitherOr();
        either.start(3, Game.EASY);
        ok(!either.live(), "    둘 중 하나: 고르는 동안에는 돌아가는 화면이 아니다");
        for (int i = 0; i < 100000 && !(either.sub == either.blocks && either.blocks.phase == BlockCount.P_SOLVE); i++) PlayCheck.turn(either);
        PlayCheck.key(either, '6', Game.RIGHT);
        boolean held = either.blocks.hold == 1;
        PlayCheck.key(either, 0, Game.RELEASE);
        ok(either.live() && held && either.blocks.hold == 0, "    둘 중 하나의 작은 블록 세기도 돌아가는 화면이다: 누르는 동안 빨리 돌고 떼면 그친다");

        String line = series(Game.NORMAL, Game.NORMAL);
        ok(line.equals(series(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.HARD, Game.EASY));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "보통 하나와 보통 셋 100판: 1등 20번, 평균 1.19문제, 문제마다 평균 47초, 아무도 못 맞힌 문제 1/500";
}
