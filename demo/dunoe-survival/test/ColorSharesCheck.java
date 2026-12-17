/*
 * 색 맞춰 나누기 (G64): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a promise does, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class ColorSharesCheck {
    static int bad;
    static final int P = ColorShares.P, CAP = 30000;
    static final int TOGETHER = Pact.offer(Pact.TOGETHER, 0, 0), VOTE = Pact.offer(Pact.VOTE, 0, 0);

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static ColorShares game(long seed, int me, int others) {
        ColorShares g = new ColorShares();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** On to a deal that has just been drawn: its host and condition stand, nobody has joined yet. False if the round ended (or never got there). */
    static boolean toDeal(ColorShares g) {
        for (int n = 0; n < CAP && !g.over; n++) {
            PlayCheck.turn(g);
            if (g.busy && g.phase == ColorShares.P_JOB && g.job == ColorShares.J_SEATS) return true;
        }
        return false;
    }

    /** On to {@code phase} with no bot job open. False if the round ended first (or never got there). */
    static boolean to(ColorShares g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return !g.busy && g.phase == phase;
    }

    static boolean finish(ColorShares g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    static void press(ColorShares g, char c) {
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(ColorShares g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** What the bots have decided and what it came to, as text. */
    static String state(ColorShares g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.host).append('/').append(g.pot).append('/').append(g.fav).append('/').append(g.amt).append(':');
        for (int i = 0; i < ColorShares.COLORS; i++) s.append(g.seatOf[i]).append(',').append(g.share[i]).append(',').append(g.ans[i]).append(' ');
        for (int x = 0; x < P; x++) s.append(g.score[x]).append('|').append(g.guess[x]).append('|').append(g.floor[x]).append(' ');
        for (int p = 0; p < g.pact.np; p++) s.append(g.pact.from[p]).append('>').append(g.pact.to[p]).append('=').append(g.pact.state[p]).append(' ');
        return s.toString();
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '*', '0', '9', '5', '6'};

    /** One loop turn with, one time in three, a key from {@code keys}. */
    static void step(ColorShares g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.busy && !g.over) press(g, c);
        if (!g.over) PlayCheck.turn(g);
    }

    static String pct(int part, int whole) {
        return whole == 0 ? "0" : "" + (part * 100 + whole / 2) / whole;
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static int[] run(int me, int others, boolean muted) {
        return run(me, others, muted, false);
    }

    static int[] run(int me, int others, boolean muted, boolean quiet) {
        int[] v = new int[10];
        for (int seed = 1; seed <= 100; seed++) {
            ColorShares g = new ColorShares();
            g.mute[0] = muted;
            g.quiet[0] = quiet;
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
            g.start(seed, b);
            if (!finish(g)) v[8]++;
            if (g.place(0) == 1) v[0]++;
            v[1] += g.place(0);
            v[2] += g.score[0];
            v[3] += g.brokenDeals;
            for (int s = 0; s < P; s++) v[9] += g.score[s];
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) v[4]++;
                if (g.pact.state[p] == Pact.BROKEN) v[5]++;
            }
            for (int s = 0; s < P; s++) {
                if (g.guess[s] < 0) continue;
                v[6]++;
                if (g.guess[s] == g.mate[s]) v[7]++;
            }
        }
        return v;
    }

    static String series(int me, int others) {
        int[] v = run(me, others, false);
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 일곱 100판: 편 1등 " + v[0] + "번, 평균 " + avg(v[1]) + "등, 내 점수 평균 " + avg(v[2]) + "점 (자리 평균 " + avg(v[9] / P) + "점), 깨진 나누기 " + v[3] + "/2400, 약속 "
            + v[4] + "건 가운데 깨진 것 " + v[5] + "건, 짝 짐작 " + v[6] + "번 가운데 맞은 것 " + v[7] + "번" + (v[8] > 0 ? ", 안 끝난 판 " + v[8] : "");
    }

    // ---- promises ----
    static String side(String who, int[] v) {
        return who + ": 편 1등 " + v[0] + "번, 평균 " + avg(v[1]) + "등, 제 점수 평균 " + avg(v[2]) + "점";
    }

    static String signed(int v) {
        return (v >= 0 ? "+" : "") + v;
    }

    /**
     * A bot host with a 「서로 몰아주기로 해요」 standing between it and a seat that joins. {@code how}: 0 the host keeps its
     * word (loyal), 1 it does not (fickle, its number set to break), 2 it reckons (계산형) while the other still has a
     * deal to host, 3 it reckons in the last round after the other's last deal as host. What is wrong, "" if nothing, null if the seed has no
     * such deal.
     */
    static String hostWord(long seed, int how) {
        ColorShares g = game(seed, Game.NORMAL, Game.NORMAL);
        Pact p = g.pact;
        int h = -1, x = -1;
        for (int d = 0; d < ColorShares.DEALS && x < 0; d++) {
            if (!toDeal(g)) return null;
            if (how == 3 && g.round < ColorShares.ROUNDS - 1) continue;
            h = g.host;
            for (int s = 0; s < P && x < 0; s++) { // a seat that can only join on a colour the host does not hold
                if (s == h) continue;
                boolean fits = false;
                for (int i = 0; i < g.nc; i++) fits |= g.holds(s, g.cond[i]) && !g.holds(h, g.cond[i]);
                boolean fine = how == 3 ? !g.hostsLater(s) : how != 2 || g.hostsLater(s);
                boolean free = true;
                for (int q = 0; q < p.np; q++) free &= p.state[q] != Pact.LIVE || p.from[q] != h && p.to[q] != h && p.from[q] != s && p.to[q] != s;
                if (fits && fine && free && !g.lead(s)) x = s;
            }
        }
        if (x < 0) return null;
        p.temper[h] = Pact.LOYAL; // so that it takes the offer; what it is like when the plan is made is set below
        p.temper[x] = Pact.LOYAL;
        p.trust[h][x] = p.trust[x][h] = 0;
        p.grudge[h][x] = p.grudge[x][h] = false;
        g.guess[h] = g.guess[x] = -1;
        if (p.ask(x, h, TOGETHER) != Pact.YES) return "시드 " + seed + ": 의리형 자리가 제안을 받지 않았다";
        int q = p.last;
        if (how == 1) {
            p.temper[h] = Pact.FICKLE;
            p.roll[q] = 4;
        } else if (how >= 2) {
            p.temper[h] = Pact.CALC;
        }
        boolean keep = how == 0 || how == 2;
        PlayCheck.turn(g); // the deal's job: who joins, the plan, the answers
        int i = g.slotOf(x), half = ColorShares.half(g.pot);
        if (i <= 0) return null; // the colours could not be filled with it in
        String plan = "주인 " + h + ", 약속한 자리 " + x + "(칸 " + i + "), 판돈 " + g.pot + ", 몰아준 칸 " + g.fav + "에 " + g.amt + ", 그 자리 몫 " + g.share[i];
        if (keep ? g.fav != i || g.share[i] < half : g.fav != 0 || g.amt != half || g.share[i] >= half) return "시드 " + seed + ": " + plan;
        if (!to(g, ColorShares.P_SHOW)) return "시드 " + seed + ": 나누기가 끝나지 않았다";
        if (p.state[q] != (keep ? Pact.KEPT : Pact.BROKEN) || p.trust[x][h] != (keep ? (g.done ? 2 : 1) : -2) || p.grudge[x][h] == keep)
            return "시드 " + seed + ": " + plan + " — 약속 " + p.state[q] + ", 믿음 " + p.trust[x][h] + ", 앙금 " + p.grudge[x][h];
        if (!keep && g.least(x, h, 0) < 1000) return "시드 " + seed + ": 배신당한 의리형 자리의 문턱 " + g.least(x, h, 0);
        return "";
    }

    static void hostWords(int how, String what) {
        int seen = 0, reds = 0;
        String wrong = "";
        for (int seed = 1; seed <= 60 && seen < 12; seed++) {
            String w = hostWord(seed, how);
            if (w == null) continue;
            seen++;
            if (w.length() > 0 && reds++ == 0) wrong = w;
        }
        ok(seen >= 6 && reds == 0, what + " (" + seen + "판" + (reds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + reds + ", 첫 판 " + wrong) + ")");
    }

    /** The person's first deal as host, with the cursor on the plan. Null if the round has none (it always has). */
    static ColorShares hosting(long seed) {
        ColorShares g = game(seed, -1, Game.NORMAL);
        if (!to(g, ColorShares.P_HOST)) return null;
        if (g.pact.ui == Pact.U_IN) press(g, '#');
        for (int n = 0; n < 8 && g.cur < g.nc; n++) press(g, '5');
        return g.cur == g.nc ? g : null;
    }

    /** The person asks half the pot and then five points more for as long as everyone who joined still gets a point. */
    static void greedy(ColorShares g) {
        press(g, '6'); // 내가 반
        for (int n = 0; n < 12 && (g.pot - g.amt - 5) / (g.nc - 1) >= 1; n++) press(g, '2');
    }

    public static void main(String[] args) {
        int base1 = ColorShares.BASE[0], base3 = ColorShares.BASE[2];
        // ---- (1) the pot ----
        ok(ColorShares.pot(0, 3) == 15 && ColorShares.pot(0, 5) == 25 && ColorShares.pot(1, 4) == 20 && ColorShares.pot(2, 3) == 30 && ColorShares.pot(2, 5) == 50 && base1 == 5 && base3 == 10,
            "(1) 판돈 = 기본 x 색 수: 기본은 첫째와 둘째 판 5, 셋째 판 10 (색 셋이면 15, 15, 30. 다섯이면 25, 25, 50)");

        // ---- (1)(2)(3)(4) on the game: every deal of 30 rounds of bots ----
        int deals = 0, paid = 0, off = 0, wrongPot = 0, wrongPay = 0, wrongOff = 0, wrongSeat = 0, wrongSum = 0, colours = 0, unended = 0;
        int[] sizes = new int[6];
        for (int seed = 1; seed <= 30; seed++) {
            ColorShares g = game(seed, seed % 3, (seed + 1) % 3);
            int[] held = new int[ColorShares.COLORS];
            for (int s = 0; s < P; s++) {
                if (g.hue[s][0] == g.hue[s][1]) colours++;
                held[g.hue[s][0]]++;
                held[g.hue[s][1]]++;
            }
            for (int c = 0; c < ColorShares.COLORS; c++) if (held[c] < 3 || held[c] > 4) colours++;
            int[] hosted = new int[P];
            while (toDeal(g)) {
                int[] before = (int[]) g.score.clone();
                int round = g.round;
                if (!to(g, ColorShares.P_SHOW)) break;
                deals++;
                hosted[g.host]++;
                sizes[g.nc]++;
                if (g.nc < 3 || g.nc > 5 || g.pot != ColorShares.BASE[round] * g.nc) wrongPot++;
                boolean seats = g.seatOf[0] == g.host, all = true;
                int sum = 0, grew = 0;
                for (int i = 0; i < g.nc; i++) {
                    seats &= g.holds(g.seatOf[i], g.colOf[i]);
                    for (int j = 0; j < i; j++) seats &= g.seatOf[i] != g.seatOf[j] && g.colOf[i] != g.colOf[j];
                    boolean named = false;
                    for (int j = 0; j < g.nc; j++) named |= g.cond[j] == g.colOf[i];
                    seats &= named;
                    sum += g.share[i];
                    if (i > 0) all &= g.ans[i] == ColorShares.TAKE;
                }
                if (!seats) wrongSeat++;
                if (sum != g.pot) wrongSum++;
                for (int s = 0; s < P; s++) grew += g.score[s] - before[s];
                if (all) {
                    paid++;
                    boolean right = g.done && grew == g.pot;
                    for (int i = 0; i < g.nc; i++) right &= g.score[g.seatOf[i]] - before[g.seatOf[i]] == g.share[i];
                    if (!right) wrongPay++;
                } else {
                    off++;
                    if (g.done || grew != ColorShares.BASE[round] || g.score[g.host] - before[g.host] != ColorShares.BASE[round]) wrongOff++;
                }
            }
            if (!g.over) unended++;
            for (int s = 0; s < P; s++) if (hosted[s] != ColorShares.ROUNDS) wrongSeat++;
        }
        boolean whole = deals == 30 * ColorShares.DEALS && unended == 0;
        ok(whole && wrongPot == 0 && sizes[3] > 0 && sizes[4] > 0 && sizes[5] > 0, "(1) 판에서: 봇 30판의 나누기 " + deals + "번 모두 조건이 색 셋에서 다섯이고(" + sizes[3] + ", " + sizes[4] + ", " + sizes[5] + "번) 판돈이 그 판의 기본 x 색 수다 (어긋난 나누기 " + wrongPot + ")");
        ok(whole && paid > 0 && off > 0 && wrongOff == 0 && wrongPay == 0, "(2) 판에서: 모두 받은 나누기 " + paid + "번은 낀 사람마다 제 몫만큼 오르고, 한 명이라도 싫다고 한 " + off + "번은 주인만 기본 점수가 오른다 (어긋난 나누기 " + (wrongPay + wrongOff) + ")");
        ok(whole && wrongSeat == 0 && colours == 0, "(3) 한 사람 한 색: 나누기마다 주인이 제 색 하나를 맡고, 나머지 색마다 그 색을 가진 다른 한 사람이 끼고, 두 번 끼는 사람이 없다. 모두가 판마다 한 번 주인이다 (어긋난 곳 " + wrongSeat + "). 색은 한 사람에 서로 다른 둘, 색마다 셋이나 넷이 가진다 (어긋난 곳 " + colours + ")");
        ok(whole && wrongSum == 0, "(4) 판에서: 주인이 낸 안의 몫을 다 더하면 판돈이다 (어긋난 나누기 " + wrongSum + ")");

        // ---- (4) a plan as shares ----
        int odd = 0, plans = 0;
        for (int round = 0; round < ColorShares.ROUNDS; round++) for (int n = 3; n <= 5; n++) {
            int pot = ColorShares.pot(round, n);
            for (int fav = 0; fav < n; fav++) for (int amt = 0; amt <= pot; amt++) {
                int[] s = ColorShares.shares(pot, n, fav, amt);
                int sum = 0, low = pot, high = 0, drops = 0, last = pot;
                for (int i = 0; i < n; i++) {
                    sum += s[i];
                    if (i == fav) continue;
                    low = Math.min(low, s[i]);
                    high = Math.max(high, s[i]);
                    if (s[i] > last) drops++;
                    last = s[i];
                }
                plans++;
                if (sum != pot || s[fav] != amt || high - low > 1 || drops > 0) odd++;
            }
        }
        int[] halfMe = ColorShares.shares(15, 3, 0, ColorShares.half(15)), all = ColorShares.shares(40, 4, 2, ColorShares.half(40));
        ok(odd == 0 && halfMe[0] == 8 && halfMe[1] == 4 && halfMe[2] == 3 && all[0] == 7 && all[1] == 7 && all[2] == 20 && all[3] == 6,
            "(4) 몫의 합 = 판돈: 안 " + plans + "가지(판돈, 사람 수, 몰아줄 자리, 그 몫) 모두 합이 판돈이고 나머지는 고르게 나뉘며 남는 점은 주인부터다 (판돈 15 내가 반 = 8, 4, 3. 판돈 40 셋째에게 몰아주기 = 7, 7, 20, 6)");

        // ---- (2) on the game, by hand: the person joins and says no ----
        boolean refusedOnce = false, tookOnce = false, rightOff = false, rightPay = false;
        for (int seed = 1; seed <= 20 && !(refusedOnce && tookOnce); seed++) {
            ColorShares g = game(seed, -1, Game.EASY);
            for (int n = 0; n < 2 && to(g, ColorShares.P_ANSWER); n++) {
                for (int i = 1; i < g.nc; i++) if (g.seatOf[i] != 0) g.ans[i] = ColorShares.TAKE; // everyone else takes it
                int[] before = (int[]) g.score.clone();
                int base = ColorShares.BASE[g.round], grew = 0;
                boolean no = !refusedOnce;
                press(g, no ? '#' : '5');
                if (!to(g, ColorShares.P_SHOW)) break;
                for (int s = 0; s < P; s++) grew += g.score[s] - before[s];
                if (no) {
                    refusedOnce = true;
                    rightOff = !g.done && grew == base && g.score[g.host] - before[g.host] == base && g.score[0] == before[0] && g.brokenDeals >= 1;
                } else {
                    tookOnce = true;
                    rightPay = g.done && grew == g.pot && g.score[0] - before[0] == g.share[g.slotOf(0)];
                }
                if (!to(g, ColorShares.P_PLAN) && !to(g, ColorShares.P_ROUND)) break;
            }
        }
        ok(refusedOnce && rightOff && tookOnce && rightPay, "(2) 깨면 주인만 기본: 다른 사람이 모두 받은 안을 내가 # 으로 싫다고 하면 주인만 기본 점수를 얻고 나머지는 0점이다. 5 로 받으면 모두 제 몫을 얻는다");

        // ---- (3) the person as host: whoever is put in, one seat one colour ----
        int hostings = 0, pressed = 0, clash = 0, swapped = 0;
        for (int seed = 1; seed <= 12; seed++) {
            ColorShares g = game(seed, -1, Game.NORMAL);
            Random keys = new Random(seed);
            for (int n = 0; n < 3 && to(g, ColorShares.P_HOST); n++) {
                if (g.pact.ui == Pact.U_IN) press(g, '#');
                hostings++;
                for (int k = 0; k < 40 && g.phase == ColorShares.P_HOST && g.cur < g.nc; k++) {
                    int was = g.cur == 0 ? g.colOf[0] : g.seatOf[g.cur];
                    press(g, "464646468".charAt(keys.nextInt(9)));
                    pressed++;
                    if (g.cur < g.nc && was != (g.cur == 0 ? g.colOf[0] : g.seatOf[g.cur])) swapped++;
                    boolean fine = g.seatOf[0] == 0 && g.holds(0, g.colOf[0]);
                    for (int i = 0; i < g.nc; i++) {
                        fine &= g.seatOf[i] >= 0 && g.holds(g.seatOf[i], g.colOf[i]);
                        for (int j = 0; j < i; j++) fine &= g.seatOf[i] != g.seatOf[j] && g.colOf[i] != g.colOf[j];
                    }
                    if (!fine) clash++;
                }
                for (int k = 0; k < 8 && g.phase == ColorShares.P_HOST; k++) press(g, '5');
                if (!to(g, ColorShares.P_SHOW)) break;
            }
        }
        ok(hostings == 36 && swapped > 20 && clash == 0, "(3) 내가 주인일 때: 4 6 으로 낄 사람과 내 색을 " + pressed + "번 바꿔도(실제로 바뀐 것 " + swapped + "번) 한 사람이 두 색에 끼거나 제 색이 아닌 자리에 앉는 일이 없다 (" + hostings + "번의 주인 차례, 어긋난 순간 " + clash + ")");

        // ---- (5) the ranking ----
        ColorShares g = game(7, Game.EASY, Game.EASY);
        int[] mates = {1, 0, 3, 2, 5, 4, 7, 6}, points = {30, 20, 40, 10, 35, 35, 5, 10};
        System.arraycopy(mates, 0, g.mate, 0, P);
        System.arraycopy(points, 0, g.score, 0, P);
        String places = "";
        for (int s = 0; s < P; s++) places += g.place(s);
        g.score[2] = 30;
        g.score[3] = 20;
        String level = "";
        for (int s = 0; s < P; s++) level += g.place(s);
        ok(places.equals("33221144") && level.equals("22221144") && g.sum(0) == 50 && g.score() == 50 && g.note(4).equals("70점 짝 " + g.seat(5)),
            "(5) 편 합 순위: 짝 둘의 합이 큰 편이 앞이고 둘은 같은 등수다. 합이 같으면(50 대 50) 한 사람 점수가 더 높은 편(40 > 30)이 앞이다: " + places + ". 그것도 같으면 같은 등수다: " + level);

        // ---- information: who is whose partner is in nobody's reckoning and on no screen until the end ----
        int turns = 0, shots = 0, apart = 0, endsApart = 0, shown = 0;
        String where = "";
        for (int seed = 1; seed <= 8; seed++) {
            int me = seed % 2 == 0 ? -1 : Game.HARD, others = seed % 3;
            ColorShares a = game(seed, me, others), b = game(seed, me, others);
            int m0 = b.mate[0], other = -1; // b's pairs are made anew behind every seat's back: 0 with another pair's seat, the two left over together
            for (int s = 1; s < P && other < 0; s++) if (s != m0) other = s;
            int m1 = b.mate[other];
            b.mate[0] = other;
            b.mate[other] = 0;
            b.mate[m0] = m1;
            b.mate[m1] = m0;
            Random ka = new Random(seed * 31), kb = new Random(seed * 31);
            for (int n = 0; n < CAP && !a.over && a.phase < ColorShares.P_PAIRS; n++) {
                if (!state(a).equals(state(b)) || !painted(a).equals(painted(b))) {
                    if (apart++ == 0) where = "시드 " + seed + " " + n + "째 바퀴";
                    break;
                }
                turns++;
                shots++;
                step(a, ka);
                step(b, kb);
            }
            if (a.phase != ColorShares.P_PAIRS || b.phase != ColorShares.P_PAIRS) apart++;
            finish(a);
            finish(b);
            if (!painted(a).equals(painted(b))) shown++; // the pairs are on the board now
            if (a.place(0) != b.place(0) || !a.note(0).equals(b.note(0))) endsApart++;
        }
        ok(apart == 0 && shown == 8 && endsApart > 0, "정보 구조: 봇의 판단 입력과 그리기 상태에 숨은 값(누가 누구 짝인가)이 없다 — 여덟 판에서 짝을 몰래 다시 지어도 짝을 밝히기 전까지 " + turns
            + "바퀴 동안 봇이 정한 것(낀 사람, 안, 답, 짐작, 약속)과 화면(글자와 칠 " + shots + "장)이 같고, 짝을 밝히는 화면부터 달라진다 (결과 카드가 달라진 판 " + endsApart + ")" + (apart == 0 ? "" : " — 달라진 곳: " + where));

        // ---- promises ----
        hostWords(0, "약속의 뜻: 「서로 몰아주기로 해요」를 지키는 주인(의리형)은 약속한 자리에 판돈의 절반 이상을 몰아주고, 약속은 지킨 것으로 남고 그 자리의 믿음이 +1 이다(나누기가 성사돼 기본보다 많이 받으면 +1 더)");
        hostWords(1, "약속의 뜻: 깨기로 한 주인(변덕형, 깨는 수)은 반대로 간다 — 판돈의 절반을 제가 갖고, 약속은 깨진 것으로 남고 믿음이 -2, 배신당한 의리형 자리는 그 주인의 안을 다시는 받지 않는다");
        hostWords(2, "약속의 뜻: 계산형 주인은 상대가 주인이 될 차례가 남아 있으면 지킨다");
        hostWords(3, "약속의 뜻: 계산형 주인은 마지막 판에 상대의 주인 차례가 다 지났으면 갚지 않는다");

        int votes = 0, voteReds = 0;
        String voteWrong = "";
        for (int seed = 1; seed <= 12; seed++) {
            String w = "";
            int[] took = new int[3], trusted = new int[3], states = new int[3];
            for (int how = 0; how < 3 && w.length() == 0; how++) { // 0 no promise, 1 a promise kept, 2 a promise the seat goes back on
                ColorShares v = hosting(seed);
                if (v == null) {
                    w = "주인 차례가 없다";
                    break;
                }
                int x = v.seatOf[1];
                Pact p = v.pact;
                p.temper[x] = Pact.LOYAL;
                p.trust[x][0] = p.trust[0][x] = 0;
                p.grudge[x][0] = false;
                v.guess[x] = -1;
                int q = -1;
                if (how > 0) {
                    if (p.ask(0, x, VOTE) != Pact.YES) w = "의리형 자리가 제안을 받지 않았다";
                    q = p.last;
                    if (how == 2) {
                        p.temper[x] = Pact.FICKLE;
                        p.roll[q] = 4;
                    }
                }
                greedy(v);
                int mine = v.share[1], base = ColorShares.BASE[v.round];
                if (mine < 1 || mine * 100 >= 60 * base) w = "내 안에서 그 자리 몫이 " + mine;
                press(v, '5');
                if (!to(v, ColorShares.P_SHOW)) w = "나누기가 끝나지 않았다";
                took[how] = v.ans[1];
                trusted[how] = p.trust[0][x];
                states[how] = q < 0 ? -1 : p.state[q];
            }
            votes++;
            if (w.length() == 0 && !(took[0] == ColorShares.REFUSE && took[1] == ColorShares.TAKE && states[1] == Pact.KEPT && trusted[1] == 1 && took[2] == ColorShares.REFUSE && states[2] == Pact.BROKEN && trusted[2] == -2))
                w = "약속 없이 " + took[0] + ", 지키는 자리 " + took[1] + " (약속 " + states[1] + ", 믿음 " + trusted[1] + "), 깨는 자리 " + took[2] + " (약속 " + states[2] + ", 믿음 " + trusted[2] + ")";
            if (w.length() > 0 && voteReds++ == 0) voteWrong = "시드 " + seed + ": " + w;
        }
        ok(votes == 12 && voteReds == 0, "약속의 뜻: 「내 안을 받아 줘요」 — 기본의 6할에 못 미치는 몫을 의리형 자리는 약속이 없으면 싫다고 하고, 약속했으면 받고(지킨 약속, 내 믿음 +1), 깨기로 한 자리는 약속과 반대로 싫다고 한다(깨진 약속, 내 믿음 -2) (12판"
            + (voteReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + voteReds + ", 첫 판 " + voteWrong) + ")");

        int cuts = 0, cutReds = 0;
        String cutWrong = "";
        for (int seed = 1; seed <= 12; seed++) {
            int[] least = new int[2], trust = new int[2];
            boolean[] takes = new boolean[2];
            String w = "";
            for (int how = 0; how < 2 && w.length() == 0; how++) { // 0 the person shares evenly, 1 it leaves the seat under half the base
                ColorShares v = hosting(seed);
                if (v == null) {
                    w = "주인 차례가 없다";
                    break;
                }
                int x = v.seatOf[1], base = ColorShares.BASE[v.round];
                v.pact.temper[x] = Pact.CALC;
                v.pact.trust[x][0] = 0;
                v.pact.grudge[x][0] = false;
                if (how == 1) greedy(v);
                if (how == 1 && v.share[1] * 2 >= base) w = "깎은 몫이 " + v.share[1];
                press(v, '5');
                if (!to(v, ColorShares.P_SHOW)) w = "나누기가 끝나지 않았다";
                trust[how] = v.pact.trust[x][0];
                v.guess[x] = -1;
                v.fav = 0;
                least[how] = v.least(x, 0, 0);
                v.share[1] = base / 2; // the same plan put to both: half the base
                takes[how] = v.takes(1, 0);
            }
            cuts++;
            if (w.length() == 0 && !(trust[0] == 0 && least[0] == 40 && takes[0] && trust[1] == -1 && least[1] == 55 && !takes[1]))
                w = "고르게 받은 자리: 믿음 " + trust[0] + ", 문턱 " + least[0] + ", 받음 " + takes[0] + " / 깎인 자리: 믿음 " + trust[1] + ", 문턱 " + least[1] + ", 받음 " + takes[1];
            if (w.length() > 0 && cutReds++ == 0) cutWrong = "시드 " + seed + ": " + w;
        }
        ok(cuts == 12 && cutReds == 0, "믿음: 기본의 절반에 못 미치게 깎인 계산형 자리는 그 주인을 덜 믿어(-1) 문턱이 기본의 4할에서 5할 5푼으로 오르고, 기본의 절반을 주는 같은 안을 고르게 받았던 자리는 받고 깎였던 자리는 싫다고 한다 (12판"
            + (cutReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + cutReds + ", 첫 판 " + cutWrong) + ")");

        // ---- the same seed and the same keys: the same promises with the same outcomes ----
        int same = 0, made = 0, talked = 0;
        for (int seed = 1; seed <= 6; seed++) {
            ColorShares a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < CAP && !a.over; n++) {
                if (n % 150 == 20 && !a.busy) { // 말 걸기: the first seat that can be spoken to, its line by the turn
                    char[] talk = {'*', '5', n % 300 == 20 ? '5' : '8', '5'};
                    for (int k = 0; k < talk.length; k++) {
                        press(a, talk[k]);
                        press(b, talk[k]);
                    }
                }
                step(a, ka);
                step(b, kb);
            }
            boolean eq = a.over && b.over && state(a).equals(state(b)) && a.pact.np == b.pact.np;
            for (int p = 0; p < a.pact.np && eq; p++) {
                eq &= a.pact.offer[p] == b.pact.offer[p] && a.pact.roll[p] == b.pact.roll[p] && a.born[p] == b.born[p];
                if (a.pact.from[p] == 0) talked++;
            }
            for (int s = 0; s < P && eq; s++) for (int o = 0; o < P; o++) eq &= a.pact.trust[s][o] == b.pact.trust[s][o] && a.pact.grudge[s][o] == b.pact.grudge[s][o];
            if (eq) same++;
            made += a.pact.np;
        }
        ok(same == 6 && talked > 0, "같은 시드 같은 키면 약속의 결과가 같다: 여섯 판을 같은 키로 두 번 돌리면 약속 " + made + "건(내가 건 것 " + talked + "건)의 상대, 종류, 뽑힌 수, 지킴과 깨짐, 믿음, 점수가 모두 같다 (" + same + "/6)");

        // ---- clocks: a round nobody touches ends ----
        g = game(11, -1, Game.NORMAL);
        int ticks = 0;
        while (!g.over && ticks < CAP) {
            if (!g.busy) ticks++;
            PlayCheck.turn(g);
        }
        ok(g.over && ticks < 4300, "시간 초과: 아무 키도 누르지 않아도 주인 차례는 20초 뒤 그대로 내고 답은 8초 뒤 받아서 판이 끝난다 (" + ticks + "틱 = " + ticks / 600 + "분 " + ticks % 600 / 10 + "초)");

        // ---- the bots ----
        String line = series(Game.HARD, Game.NORMAL);
        ok(line.equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        for (int lvl = Game.NORMAL; lvl <= Game.HARD; lvl++) {
            int[] with = run(lvl, Game.NORMAL, false), quiet = run(lvl, Game.NORMAL, false, true), without = run(lvl, Game.NORMAL, true);
            System.out.println("     약속 있음 대 없음 (" + Hub.LEVELS[lvl] + " 하나와 보통 일곱, 같은 시드 100판): " + side("약속을 쓰는 자리", with) + " / " + side("약속만 안 쓰는 자리(안과 답은 그대로)", quiet) + " → 차: 1등 "
                + signed(with[0] - quiet[0]) + "번, 제 점수 " + (with[2] >= quiet[2] ? "+" : "-") + avg(Math.abs(with[2] - quiet[2])) + "점 / " + side("약속도 흥정도 안 쓰는 자리(고르게 내고 기본 이상만 받는다)", without) + " → 차: 1등 "
                + signed(with[0] - without[0]) + "번, 제 점수 " + (with[2] >= without[2] ? "+" : "-") + avg(Math.abs(with[2] - without[2])) + "점");
        }
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 보통 일곱 100판: 편 1등 26번, 평균 2.42등, 내 점수 평균 67.45점 (자리 평균 66.66점), 깨진 나누기 529/2400, 약속 708건 가운데 깨진 것 195건, 짝 짐작 386번 가운데 맞은 것 45번";
}
