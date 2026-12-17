/*
 * 단서 경주 (G66): the rules the plan lists, checked on the game itself, what a seat can and cannot know, what a
 * promise means, the two formulas for the multiple side by side, and 100 seeded rounds of bots whose outcome is
 * pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class ClueRaceCheck {
    static int bad;
    static final int P = ClueRace.P, R = ClueRace.R, CAP = 40000;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static int eager0;

    static ClueRace fresh(int style0, boolean mute0, boolean muteAll, int div) {
        ClueRace g = new ClueRace();
        g.style[0] = style0;
        g.eager[0] = eager0;
        for (int s = 0; s < P; s++) g.mute[s] = muteAll || s == 0 && mute0;
        g.multDiv = div;
        return g;
    }

    static ClueRace start(ClueRace g, long seed, int me, int others) {
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    static ClueRace game(long seed, int me, int others) {
        return start(new ClueRace(), seed, me, others);
    }

    /** On to the person's next staking. False if the round ended first, or never got there (a rule changed for the worse must not hang the build). */
    static boolean toStake(ClueRace g) {
        int cap = CAP;
        do PlayCheck.turn(g); while (!g.over && (g.busy || g.phase != ClueRace.P_STAKE) && --cap > 0);
        if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0); // a bot's offer is up: turned down
        return !g.over && cap > 0;
    }

    static boolean run(ClueRace g) {
        int cap = CAP;
        while (!g.over && --cap > 0) PlayCheck.turn(g);
        return g.over;
    }

    static void settle(ClueRace g) {
        int cap = CAP;
        while (g.busy && --cap > 0) PlayCheck.turn(g);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(ClueRace g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    // ---- the race and its clues, worked out here apart from the game ----
    /** Every runner's place as the race ends, then the round it ends in; null if two are not home in twelve rounds. */
    static int[] places(int[][] steps) {
        int[] sum = new int[R], homeAt = new int[R], out = new int[R + 1];
        int home = 0;
        for (int r = 0; r < 12 && home < 2; r++) {
            for (int k = 0; k < R; k++) {
                if (homeAt[k] > 0) continue;
                sum[k] += steps[r][k];
                if (sum[k] >= 20) {
                    homeAt[k] = r + 1;
                    home++;
                }
            }
            out[R] = r + 1;
        }
        if (home < 2) return null;
        for (int k = 0; k < R; k++) {
            out[k] = 1;
            for (int j = 0; j < R; j++) {
                boolean ahead = homeAt[j] > 0 && homeAt[k] > 0 ? homeAt[j] < homeAt[k] || homeAt[j] == homeAt[k] && sum[j] > sum[k] : homeAt[j] > 0 || homeAt[k] == 0 && sum[j] > sum[k];
                if (j != k && ahead) out[k]++;
            }
        }
        return out;
    }

    static int who(int[] place, int at) {
        int found = -1, n = 0;
        for (int k = 0; k < R; k++) {
            if (place[k] == at) {
                found = k;
                n++;
            }
        }
        return n == 1 ? found : -1;
    }

    /** Whether a clue is true of those places: by what its words say. */
    static boolean truth(int c, int[] place) {
        int a = ClueRace.a(c), b = ClueRace.b(c);
        switch (ClueRace.kind(c)) {
            case ClueRace.K_AHEAD:
                return place[a] < place[b];
            case ClueRace.K_FIRST:
                return ((who(place, 1) + 1) % 2 == 1) == (a == 0);
            case ClueRace.K_SECOND:
                return ((who(place, 2) + 1) % 2 == 1) == (a == 0);
            case ClueRace.K_OUT3:
                return place[a] > 3;
            default:
                return place[a] <= 3;
        }
    }

    static String one(int v) {
        return v / 100 + "." + v % 100 / 10 + v % 10;
    }

    // ---- 100 seeded rounds ----
    /** {firsts, places, chips, chips of all seats, promises, lies handed over, chips on the winner, the winner's multiple, rounds with that multiple on the floor, chips left unstaked by seat 0} */
    static int[] rounds(int me, int others, int style0, boolean mute0, int div) {
        return rounds(me, others, style0, mute0, div, 100);
    }

    static int[] rounds(int me, int others, int style0, boolean mute0, int div, int n) {
        int[] t = new int[11];
        for (int seed = 1; seed <= n; seed++) {
            ClueRace g = start(fresh(style0, mute0, false, div), seed, me, others);
            if (!run(g)) return null;
            if (g.place(0) == 1) t[0]++;
            t[1] += g.place(0);
            t[2] += g.won[0];
            for (int s = 0; s < P; s++) {
                t[3] += g.won[s];
                t[5] += g.lies[s];
            }
            t[4] += g.pact.np;
            t[6] += g.on[g.home1];
            t[7] += g.multiple(g.on[g.home1]);
            if (g.multiple(g.on[g.home1]) == g.multFloor) t[8]++;
            t[9] += g.left[0];
            t[10] += g.nheard[0];
        }
        return t;
    }

    static String series(int me, int others) {
        int[] t = rounds(me, others, ClueRace.BY_LEVEL, false, 9);
        if (t == null) return "판이 끝나지 않았다";
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여덟 100판: 1등 " + t[0] + "번, 평균 " + one(t[1]) + "등, 칩 평균 " + one(t[2]) + "개 (자리 평균 " + one(t[3] / 9) + "개), 약속 " + t[4]
            + "건, 건넨 거짓 단서 " + t[5] + "개, 1등 말에 걸린 칩 평균 " + one(t[6]) + "개, 그 배수 평균 " + one(t[7]);
    }

    /**
     * The fixed result changed behind the bots' backs to a race they cannot tell from the real one (every clue dealt so far is
     * still true of it) and in which another runner is first ({@code winner}) or, the winner staying, another is second: what
     * was changed if the bots then stake the same chips and the screens are the same, "" if not (or if no such race was found).
     */
    static String hidden(boolean winner, int level) {
        boolean found = false, sameStakes = false, sameScreen = false;
        String moved = "";
        for (int seed = 1; seed <= 300 && !found; seed++) {
            ClueRace a = game(seed, -1, level), b = game(seed, -1, level);
            boolean on = true;
            for (int i = 0; i < 3 && on; i++) { // to the staking after the third round, the second deal of clues
                on = toStake(a) && toStake(b);
                if (i < 2) {
                    a.handIn();
                    b.handIn();
                }
            }
            if (!on || a.round != 3) continue;
            // behind the bots' backs: from the fifth round on two runners change lanes. A race is looked for whose
            // result is another one while every clue dealt so far is still true of it: one the bots cannot tell apart.
            for (int x = 0; x < R && !found; x++) for (int y = x + 1; y < R && !found; y++) {
                for (int r = 4; r < 12; r++) {
                    int t = b.steps[r][x];
                    b.steps[r][x] = b.steps[r][y];
                    b.steps[r][y] = t;
                }
                boolean fine = b.judge() && (winner ? b.first != a.first : b.first == a.first && b.second != a.second);
                for (int s = 0; s < P && fine; s++) for (int i = 0; i < b.nown[s]; i++) fine &= b.holds(b.own[s][i]);
                if (fine) {
                    found = true;
                    moved = "시드 " + seed + ", " + (x + 1) + "번과 " + (y + 1) + "번 말의 5라운드부터의 칸 수를 맞바꿈: 1 2 3등이 " + (a.first + 1) + " " + (a.second + 1) + " " + (a.third + 1) + "번에서 " + (b.first + 1) + " "
                        + (b.second + 1) + " " + (b.third + 1) + "번으로";
                } else { // back as it was
                    for (int r = 4; r < 12; r++) {
                        int t = b.steps[r][x];
                        b.steps[r][x] = b.steps[r][y];
                        b.steps[r][y] = t;
                    }
                    b.judge();
                }
            }
            if (!found) continue;
            a.handIn();
            b.handIn();
            sameStakes = toStake(a) && toStake(b) && a.round == 4;
            int chips = 0;
            for (int s = 1; s < P; s++) for (int k = 0; k < R; k++) {
                sameStakes &= a.now[s][k] == b.now[s][k] && a.staked[s][k] == b.staked[s][k];
                chips += a.now[s][k];
            }
            sameStakes &= chips > 0;
            sameScreen = painted(a).equals(painted(b));
            PlayCheck.key(a, '0', 0);
            PlayCheck.key(b, '0', 0);
            sameScreen &= painted(a).equals(painted(b)) && painted(a).indexOf("단서@") >= 0;
        }
        return found && sameStakes && sameScreen ? moved : "";
    }

    public static void main(String[] args) {
        // ---- the generator, and (1) every clue it makes ----
        boolean steps03 = true, twoHome = true, single = true, same = true, played = true, cluesTrue = true, turned = true, oneLeft = true, dealt = true, agree = true, legal = true, counted = true;
        int tries = 0, minEnd = 99, maxEnd = 0, distinct = 0, closedChips = 0, most = 0, together = 0;
        int[] kinds = new int[5];
        for (int seed = 1; seed <= 100; seed++) {
            ClueRace g = game(seed, Game.NORMAL, Game.NORMAL);
            settle(g);
            for (int r = 0; r < 12; r++) for (int k = 0; k < R; k++) steps03 &= g.steps[r][k] >= 0 && g.steps[r][k] <= 3;
            int[] place = places(g.steps);
            twoHome &= place != null;
            if (place == null) continue;
            int first = who(place, 1), second = who(place, 2), third = who(place, 3), end = place[R];
            single &= first >= 0 && second >= 0 && third >= 0;
            same &= g.first == first && g.second == second && g.third == third && g.ends == end;
            tries += g.tries;
            int[] run = new int[R]; // how far the first two had run when the race ended, and whether they came home in one round
            for (int r = 0; r < end; r++) for (int k = 0; k < R; k++) run[k] += g.steps[r][k];
            if (first >= 0 && second >= 0 && run[first] - g.steps[end - 1][first] < 20 && run[first] > run[second]) together++;
            minEnd = Math.min(minEnd, end);
            maxEnd = Math.max(maxEnd, end);
            // (1) the 36 clues: true by their words, false turned round, and together one first and one second
            for (int i = 0; i < ClueRace.DECK; i++) {
                int c = g.deck[i];
                cluesTrue &= truth(c, place) && g.holds(c);
                turned &= !truth(ClueRace.negate(c), place) && !g.holds(ClueRace.negate(c));
                kinds[ClueRace.kind(c)]++;
                boolean seen = false;
                for (int j = 0; j < i; j++) seen |= g.deck[j] == c;
                if (!seen) distinct++;
            }
            for (int c = 0; c < 5 << 6; c++) { // what the bots take a clue to rule out never rules out the truth
                int k = ClueRace.kind(c), a = ClueRace.a(c), b = ClueRace.b(c);
                if (k == ClueRace.K_AHEAD ? a == b : b != 0 || (k == ClueRace.K_FIRST || k == ClueRace.K_SECOND) && a > 1) continue;
                boolean fits = ClueRace.fits(c, first, second, third);
                agree &= k == ClueRace.K_AHEAD ? !truth(c, place) || fits : fits == truth(c, place);
            }
            int pairs = 0;
            boolean[] pair = new boolean[R * R];
            for (int f = 0; f < R; f++) for (int s = 0; s < R; s++) for (int t = 0; t < R; t++) {
                if (f == s || f == t || s == t) continue;
                boolean all = true;
                for (int i = 0; i < ClueRace.DECK && all; i++) all = ClueRace.fits(g.deck[i], f, s, t);
                if (all && !pair[f * R + s]) {
                    pair[f * R + s] = true;
                    pairs++;
                }
            }
            oneLeft &= pairs == 1 && pair[first * R + second];
            // the round played: it ends in the round the second runner comes home, nothing is staked against the rules
            int[] before = new int[P];
            int was = -1, cap = CAP;
            while (!g.over && --cap > 0) {
                PlayCheck.turn(g);
                if (g.phase == ClueRace.P_OPEN && was != ClueRace.P_OPEN) {
                    for (int k = 0; k < R; k++) if (g.added[k] > 0 && g.pos[k] >= 17) closedChips += g.added[k];
                    for (int s = 0; s < P; s++) {
                        int sum = 0;
                        for (int k = 0; k < R; k++) sum += g.staked[s][k];
                        legal &= sum - before[s] <= 3 && sum <= 20 && g.left[s] == 20 - sum;
                        most = Math.max(most, sum - before[s]);
                        before[s] = sum;
                    }
                }
                was = g.phase;
            }
            int[] sum = new int[R];
            for (int r = 0; r < end; r++) for (int k = 0; k < R; k++) sum[k] += g.steps[r][k];
            played &= g.over && g.round == end && g.home1 == first && g.home2 == second;
            for (int k = 0; k < R; k++) played &= k == first || k == second ? g.pos[k] == 20 : g.pos[k] == Math.min(20, sum[k]);
            int deals = 1 + (end > 3 ? 1 : 0) + (end > 6 ? 1 : 0) + (end > 9 ? 1 : 0);
            for (int s = 0; s < P; s++) {
                dealt &= g.nown[s] == deals;
                for (int i = 0; i < g.nown[s]; i++) dealt &= g.own[s][i] == g.deck[i * P + s];
            }
            // (5) only the first two pay: every seat's chips, reckoned again from what it staked
            for (int s = 0; s < P; s++) {
                int m1 = Math.max(2, 12 - g.on[first] / 9), m2 = Math.max(2, 12 - g.on[second] / 9);
                counted &= g.won[s] == g.staked[s][first] * m1 + g.staked[s][second] * m2 / 2;
            }
            for (int k = 0; k < R; k++) {
                int on = 0;
                for (int s = 0; s < P; s++) on += g.staked[s][k];
                counted &= on == g.on[k];
            }
        }
        ok(steps03 && twoHome && single && same && together > 0, "경주 생성 100판: 말마다 라운드마다 0 ~ 3칸이고, 12라운드 안에 둘 이상 들어오고, 1등 2등 3등이 저마다 하나다. 같은 라운드에 둘이 들어오면 더 달린 말이 1등이고(" + together
            + "판) 그것도 같은 경주는 안 낸다 (한 판에 평균 " + one(tries) + "번 만에 나오고 " + minEnd + " ~ " + maxEnd + "라운드에 끝난다)");
        ok(played, "    판에서: 둘째 말이 들어온 라운드에 경주가 끝나고, 들어온 두 말이 생성기가 정한 1등과 2등이며, 다른 말은 그때까지 달린 칸에 서 있다");
        ok(cluesTrue && turned && agree, "(1) 만든 단서 3,600개(판마다 36개)가 모두 결과와 맞고, 뒤집은 단서는 모두 틀리다 (앞서요 " + kinds[0] + ", 1등 홀짝 " + kinds[1] + ", 2등 홀짝 " + kinds[2] + ", 3등 안에 못 들어요 " + kinds[3]
            + ", 3등 안에 들어요 " + kinds[4] + ". 판마다 서로 다른 단서 평균 " + one(distinct) + "개)");
        ok(oneLeft, "(1) 서른여섯 단서를 다 모으면 있을 수 있는 1등과 2등이 꼭 한 쌍이고 그것이 결과다 (100판 모두)");
        ok(dealt, "(1) 단서는 시작할 때 한 사람에 하나, 3 6 9라운드 뒤에 하나씩 더 온다 (그 전에 끝난 경주는 거기까지)");

        // ---- (2) the closed stretch ----
        boolean refused = false, taken = false, said = false, edge = false;
        for (int seed = 1; seed <= 20 && !refused; seed++) {
            ClueRace g = game(seed, -1, Game.NORMAL);
            while (toStake(g) && !refused) {
                int near = -1, far = -1;
                for (int k = 0; k < R; k++) {
                    if (g.pos[k] >= 17 && g.pos[k] < 20) near = k;
                    if (g.pos[k] < 17) far = k;
                }
                if (near >= 0 && far >= 0) {
                    refused = !g.add(0, near) && g.now[0][near] == 0;
                    g.cur = near;
                    PlayCheck.key(g, '6', Game.RIGHT);
                    said = g.now[0][near] == 0 && "결승 가까운 말에는 못 걸어요".equals(g.msg) && painted(g).indexOf("결승 가까운 말에는 못 걸어요@") >= 0;
                    taken = g.add(0, far) && g.now[0][far] == 1;
                    g.now[0][far] = 0;
                    g.pos[far] = 16; // the edge, set by hand: four squares from home is open, three is not
                    edge = g.add(0, far);
                    g.now[0][far] = 0;
                    g.pos[far] = 17;
                    edge &= !g.add(0, far);
                }
                g.handIn();
            }
        }
        ok(refused && said && taken && edge && closedChips == 0, "(2) 결승까지 세 칸 안에 든 말(17칸부터)에는 걸 수 없다: 걸기가 거부되고 6 을 눌러도 칩이 안 올라가며 화면에 까닭이 뜬다. 16칸의 말은 받는다. 봇 100판에서 막힌 구역에 걸린 칩 "
            + closedChips + "개");

        // ---- (3) three a round, twenty in all ----
        boolean three = false, twenty = false, none = false;
        for (int seed = 1; seed <= 30 && !none; seed++) {
            ClueRace g = game(seed, -1, Game.EASY);
            if (!toStake(g) || g.ends < 10) continue;
            three = twenty = true;
            for (int stakes = 1; stakes <= 8; stakes++) {
                int k = 0;
                for (int j = 0; j < R; j++) if (g.pos[j] < g.pos[k]) k = j; // the last runner: open to the end
                g.cur = k;
                for (int i = 0; i < 4; i++) PlayCheck.key(g, '6', Game.RIGHT);
                int want = stakes <= 6 ? 3 : stakes == 7 ? 2 : 0;
                boolean right = g.now[0][k] == want && (want == 3 ? "한 번에 세 개까지 걸어요" : "남은 칩이 없어요").equals(g.msg);
                if (stakes <= 6) three &= right;
                else twenty &= right;
                if (stakes == 8) none = g.left[0] == 0 && g.full == ClueRace.IDLE_T && !g.add(0, k);
                PlayCheck.key(g, '5', Game.FIRE);
                if (!toStake(g)) break;
            }
        }
        ok(three && twenty && none && legal && most == 3, "(3) 한 라운드에 세 개까지, 모두 스무 개: 넷째 칩은 거부되고, 여섯 라운드에 열여덟 개를 건 뒤 일곱째 라운드에는 두 개만 올라가고, 그 뒤로는 하나도 못 건다. 봇 100판에서 한 자리가 한 라운드에 건 가장 많은 칩 "
            + most + "개");

        // ---- (4) the multiple ----
        ClueRace g = game(7, -1, Game.NORMAL);
        boolean mult = g.multiple(0) == 12 && g.multiple(8) == 12 && g.multiple(9) == 11 && g.multiple(17) == 11 && g.multiple(18) == 10 && g.multiple(89) == 3 && g.multiple(90) == 2
            && g.multiple(99) == 2 && g.multiple(180) == 2;
        boolean shown = toStake(g);
        g.handIn();
        shown &= toStake(g);
        String screen = painted(g);
        int out = 0;
        for (int k = 0; k < R; k++) {
            out += g.on[k];
            shown &= screen.indexOf(g.on[k] + "개 " + Math.max(2, 12 - g.on[k] / 9) + "배@") >= 0;
        }
        ok(mult && shown && out > 0, "(4) 배수 = 12 - (그 말에 걸린 모든 칩 ÷ 9, 내림), 가장 작게 2: 0개 12배, 8개 12배, 9개 11배, 18개 10배, 89개 3배, 90개부터 2배 (180개도 2배). 줄 끝에 걸린 칩과 지금 배수가 적혀 있다 (칩 "
            + out + "개가 걸린 화면)");

        // ---- (5) only the first and the second pay ----
        boolean pays = g.pays(18, 4, 9, 3) == 4 * 10 + 3 * 11 / 2 && g.pays(0, 0, 9, 1) == 5 && g.pays(90, 20, 0, 0) == 40;
        int[] got = new int[3], put = new int[3], want = new int[3];
        for (int which = 0; which < 3; which++) { // the person stakes on one runner only: the first, the second, the third
            g = game(7, -1, Game.NORMAL);
            int k = which == 0 ? g.first : which == 1 ? g.second : g.third;
            while (toStake(g)) {
                if (k < 0) k = which == 0 ? g.first : which == 1 ? g.second : g.third;
                g.cur = k;
                for (int i = 0; i < 3; i++) PlayCheck.key(g, '6', Game.RIGHT);
                PlayCheck.key(g, '5', Game.FIRE);
            }
            got[which] = g.won[0];
            put[which] = g.staked[0][k];
            int m = Math.max(2, 12 - g.on[k] / 9);
            want[which] = which == 0 ? put[0] * m : which == 1 ? put[1] * m / 2 : 0;
            pays &= g.over && put[which] > 0 && g.left[0] == 20 - put[which];
        }
        ok(pays && counted && got[0] == want[0] && got[1] == want[1] && got[2] == 0, "(5) 1등과 2등만 셈한다: 1등 말에 건 칩 × 배수, 2등 말은 그 반(내림), 다른 말에 건 칩과 안 건 칩은 사라진다. 같은 판에서 1등 말에만 " + put[0] + "개 걸면 "
            + got[0] + "개, 2등 말에만 " + put[1] + "개 걸면 " + got[1] + "개, 3등 말에만 " + put[2] + "개 걸면 " + got[2] + "개. 봇 100판의 모든 자리가 같은 셈이다");

        // ---- the clocks ----
        g = game(9, -1, Game.NORMAL);
        boolean clock = toStake(g);
        g.cur = 0;
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '6', Game.RIGHT);
        int ticks = 0;
        while (g.phase == ClueRace.P_STAKE && ticks < CAP) {
            if (!g.busy) ticks++;
            PlayCheck.turn(g);
        }
        clock &= ticks == ClueRace.STAKE_T && g.staked[0][0] == 2 && g.left[0] == 18;
        int all = 0, cap = CAP;
        while (!g.over && --cap > 0) {
            if (!g.busy) all++;
            PlayCheck.turn(g);
        }
        ok(clock && g.over && g.left[0] == 18, "시간: 거는 시간은 " + ClueRace.STAKE_T + "틱이고, 다 되면 올려 둔 칩만 걸린다 (두 개를 올려 두고 5 를 안 눌렀더니 두 개가 걸렸다). 그 뒤로 키를 하나도 안 눌러도 시계만으로 판이 끝난다 ("
            + (ticks + all) + "틱, 안 건 칩 " + g.left[0] + "개는 사라졌다)");

        // ---- information: the rounds to come and the fixed result ----
        // Four times: with a race whose winner is another runner and with one whose second is (a bot that read the fixed
        // winner would stake the same in two races that only differ in who comes second), each against 보통 bots and
        // against 어려움 bots (the two levels pick their runner by different lines of the product).
        String movedFirst = hidden(true, Game.NORMAL), movedSecond = hidden(false, Game.NORMAL);
        boolean hardToo = hidden(true, Game.HARD).length() > 0 && hidden(false, Game.HARD).length() > 0;
        boolean found;
        ok(movedFirst.length() > 0 && movedSecond.length() > 0 && hardToo, "정보 구조: 앞으로 달릴 칸 수와 정해진 결과는 숨은 값이다. 봇들이 든 단서가 모두 참인 채로 결과가 다른 경주로 몰래 바꿔도, 1등 말이 바뀌는 경주로도("
            + (movedFirst.length() > 0 ? movedFirst : "어긋남") + ") 2등 말이 바뀌는 경주로도(" + (movedSecond.length() > 0 ? movedSecond : "어긋남")
            + ") 다음 라운드에 봇 여덟이 건 칩이 말 하나하나 같고, 거는 화면과 단서 목록이 글자와 칠까지 같다 (보통 봇 여덟의 판. 어려움 봇 여덟의 판에서도 두 가지 모두 " + (hardToo ? "같다" : "어긋남") + ")");

        // ---- information: the clues another seat holds ----
        found = false;
        boolean blind = false;
        for (int seed = 1; seed <= 60 && !found; seed++) {
            ClueRace a = start(fresh(0, false, true, 9), seed, -1, Game.HARD), b = start(fresh(0, false, true, 9), seed, -1, Game.HARD);
            settle(a);
            settle(b);
            if (b.own[3][0] == b.own[5][0]) continue;
            int t = b.own[3][0]; // two bots change clues behind everyone's back
            b.own[3][0] = b.own[5][0];
            b.own[5][0] = t;
            if (!toStake(a) || !toStake(b)) continue;
            boolean changed = false;
            blind = painted(a).equals(painted(b));
            for (int k = 0; k < R; k++) {
                changed |= a.now[3][k] != b.now[3][k] || a.now[5][k] != b.now[5][k];
                for (int s = 1; s < P; s++) if (s != 3 && s != 5) blind &= a.now[s][k] == b.now[s][k];
            }
            found = changed;
        }
        ok(found && blind, "정보 구조: 남이 든 단서는 숨은 값이다. 두 봇의 단서를 몰래 맞바꾸면 그 둘이 거는 말은 달라지지만, 다른 여섯 봇이 건 칩과 내 화면은 그대로다 (말을 걸지 않는 판)");

        // ---- what a promise means ----
        int truths = 0, lies = 0, wrong = 0, loyal = 0;
        boolean mine = true;
        for (int seed = 1; seed <= 12; seed++) {
            g = game(seed, -1, Game.NORMAL);
            if (!toStake(g)) continue;
            for (int t = 1; t < P; t++) {
                g.pact.temper[t] = t % 2 == 0 ? Pact.FICKLE : Pact.LOYAL;
                if (g.pact.ask(0, t, Pact.offer(Pact.SWAP, 0, 0)) != Pact.YES) {
                    wrong++;
                    continue;
                }
                int p = g.pact.last, c = g.gaveT[p];
                boolean kept = t % 2 != 0 || g.pact.roll[p] >= Pact.FICKLE_BREAKS, own = false, turned2 = false;
                for (int i = 0; i < g.nown[t]; i++) {
                    own |= c == g.own[t][i];
                    turned2 |= c == ClueRace.negate(g.own[t][i]);
                }
                if (kept ? !(g.holds(c) && own) : !(!g.holds(c) && turned2)) wrong++;
                if (t % 2 != 0) loyal++;
                else if (kept) truths++;
                else lies++;
                mine &= g.gaveF[p] == g.own[0][0] && g.heard[t][g.nheard[t] - 1] == g.own[0][0] && g.heard[0][g.nheard[0] - 1] == c && g.hfrom[0][g.nheard[0] - 1] == t;
            }
        }
        ok(wrong == 0 && truths > 0 && lies > 0 && loyal > 0 && mine, "약속의 뜻: 단서를 맞바꾸면 말을 지키는 자리는 제가 받은 참 단서를, 안 지키는 자리는 제 단서를 뒤집은 거짓 단서를 준다. 의리형 " + loyal + "번은 모두 참, 변덕형은 뽑힌 수가 "
            + Pact.FICKLE_BREAKS + " 이상인 " + truths + "번은 참이고 그 아래 " + lies + "번은 거짓 (어긋난 것 " + wrong + "). 나는 내 단서를 주고 받은 단서는 내 목록에 온다");
        boolean early = false, late = false;
        for (int seed = 1; seed <= 30 && !(early && late); seed++) {
            g = game(seed, -1, Game.NORMAL);
            if (!toStake(g)) continue;
            g.pact.temper[2] = Pact.CALC;
            if (g.pact.ask(0, 2, Pact.offer(Pact.SWAP, 0, 0)) == Pact.YES) early = g.holds(g.gaveT[g.pact.last]);
            boolean on = true;
            while (on && g.round < ClueRace.TRADE_TO) {
                g.handIn();
                on = toStake(g);
            }
            if (!on || g.round != ClueRace.TRADE_TO || g.left[4] == 0) continue;
            g.pinned[4] = false;
            g.pact.temper[4] = Pact.CALC;
            g.pact.trust[4][0] = 0;
            if (g.pact.ask(0, 4, Pact.offer(Pact.SWAP, 0, 0)) == Pact.YES) late = !g.holds(g.gaveT[g.pact.last]);
        }
        ok(early && late, "약속의 뜻: 계산형은 봇들이 서로 말을 거는 동안(6라운드 전)에는 참 단서를 주고, 6라운드부터는 거짓 단서를 준다 (거짓말의 값을 치를 일이 없어서)");

        // a lie against what the bot was dealt is caught at once: dropped, trust down, a loyal seat shut for good
        g = game(3, -1, Game.NORMAL);
        ClueRace twin = game(3, -1, Game.NORMAL);
        boolean caught = toStake(g) && toStake(twin);
        g.own[0][0] = g.own[3][0]; // the person holds the clue seat 3 holds, and hands it over turned round
        g.pact.temper[3] = Pact.LOYAL;
        caught &= g.pact.ask(0, 3, Pact.offer(Pact.SWAP, 1, 0)) == Pact.YES && g.busy;
        settle(g);
        int last = g.nheard[3] - 1;
        caught &= g.heard[3][last] == ClueRace.negate(g.own[3][0]) && g.hdrop[3][last] == ClueRace.CAUGHT && g.pact.trust[3][0] == -2 && g.pact.grudge[3][0] && g.lies[0] == 1;
        for (int k = 0; k < R; k++) caught &= g.cand[3][k] == twin.cand[3][k] && g.now[3][k] == twin.now[3][k];
        caught &= g.pact.ask(0, 3, Pact.offer(Pact.SWAP, 0, 0)) == Pact.NO;
        ok(caught, "약속의 뜻: 봇은 들은 단서가 제가 받은 단서와 어긋나는 순간 버린다. 토끼가 든 단서를 뒤집어 건넸더니 그 자리에서 버리고(남은 경우와 건 칩이 듣기 전과 같다) 나를 보는 믿음이 -2 가 되고, 의리형이라 그 뒤 내 제안을 안 받는다");

        // a lie the bot cannot tell is believed, and moves its chips
        found = false;
        boolean fooled = false;
        for (int seed = 1; seed <= 40 && !found; seed++) {
            for (int t = 1; t < P && !found; t++) {
                g = game(seed, -1, Game.HARD);
                if (!toStake(g)) break;
                int x = -1;
                for (int k = 0; k < R; k++) if (g.now[t][k] > 0) x = k;
                if (x < 0 || g.own[t][0] == ClueRace.clue(ClueRace.K_IN3, x, 0)) continue;
                g.own[0][0] = ClueRace.clue(ClueRace.K_IN3, x, 0); // 「x번은 3등 안에 들어요」, handed over turned round
                g.pact.temper[t] = Pact.LOYAL;
                if (g.pact.ask(0, t, Pact.offer(Pact.SWAP, 1, 0)) != Pact.YES) continue;
                settle(g);
                int i = g.nheard[t] - 1;
                if (g.hdrop[t][i] != 0) continue;
                found = true;
                fooled = g.heard[t][i] == ClueRace.clue(ClueRace.K_OUT3, x, 0) && g.now[t][x] == 0 && g.pact.trust[t][0] == 0;
                int moved2 = 0;
                for (int k = 0; k < R; k++) moved2 += g.now[t][k];
                fooled &= moved2 > 0;
            }
        }
        ok(found && fooled, "약속의 뜻: 봇이 가릴 수 없는 거짓 단서는 믿고 따른다. 봇이 걸려던 말을 두고 「3등 안에 못 들어요」라고 거짓 단서를 건네면 그 봇은 그 말에 건 칩을 다른 말로 옮긴다");

        // the same seed and the same keys: the same promises with the same outcomes
        ClueRace[] two = new ClueRace[2];
        int[][] keys = {{'*', 0}, {'5', Game.FIRE}, {'5', Game.FIRE}, {0, 0}, {'*', 0}, {'6', Game.RIGHT}, {'5', Game.FIRE}, {'8', Game.DOWN}, {'8', Game.DOWN}, {'5', Game.FIRE}, {0, 0}, {'6', Game.RIGHT}, {'5', Game.FIRE}};
        for (int i = 0; i < 2; i++) {
            two[i] = game(11, -1, Game.NORMAL);
            for (int round = 0; round < 4; round++) {
                int c = CAP;
                do PlayCheck.turn(two[i]); while (!two[i].over && (two[i].busy || two[i].phase != ClueRace.P_STAKE) && --c > 0);
                for (int k = 0; k < keys.length; k++) {
                    if (keys[k][0] == 0) for (int t = 0; t < 30; t++) PlayCheck.turn(two[i]);
                    else PlayCheck.key(two[i], keys[k][0], keys[k][1]);
                    settle(two[i]);
                }
            }
        }
        Pact pa = two[0].pact, pb = two[1].pact;
        boolean det = pa.np == pb.np && pa.np > 0 && two[0].nheard[0] == two[1].nheard[0] && two[0].nheard[0] > 0;
        int stood = 0;
        for (int p = 0; p < pa.np; p++) {
            det &= pa.from[p] == pb.from[p] && pa.to[p] == pb.to[p] && pa.offer[p] == pb.offer[p] && pa.state[p] == pb.state[p] && pa.told[p] == pb.told[p] && two[0].gaveF[p] == two[1].gaveF[p]
                && two[0].gaveT[p] == two[1].gaveT[p];
            if (pa.state[p] == Pact.KEPT || pa.state[p] == Pact.BROKEN || pa.state[p] == Pact.LIVE) stood++;
        }
        for (int i = 0; i < two[0].nheard[0]; i++) det &= two[0].heard[0][i] == two[1].heard[0][i] && two[0].hfrom[0][i] == two[1].hfrom[0][i];
        ok(det && stood > 0, "같은 시드 같은 키면 약속의 결과가 같다: 네 라운드 동안 말 걸기 키를 똑같이 누른 두 판의 약속 " + pa.np + "건(맺어진 것 " + stood + "건)이 누가 누구에게 무엇을, 어떻게 됐는지, 건넨 단서까지 같고 내가 들은 단서 "
            + two[0].nheard[0] + "개도 같다");

        // ---- the bots ----
        String line = series(Game.HARD, Game.NORMAL);
        ok(line.equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        System.out.println("     " + series(Game.NORMAL, Game.HARD));

        // ---- promises: with and without ----
        for (int me = Game.NORMAL; me <= Game.HARD; me++) {
            int[] with = rounds(me, Game.NORMAL, 0, false, 9), without = rounds(me, Game.NORMAL, 0, true, 9);
            eager0 = 2;
            int[] keen = rounds(me, Game.NORMAL, 0, false, 9);
            eager0 = 0;
            System.out.println("     약속 있음 대 없음 (" + Hub.LEVELS[me] + " 한 자리, 보통 여덟 상대, 같은 100 시드): 말을 걸지도 받지도 않으면 1등 " + without[0] + "번, 평균 " + one(without[1]) + "등, 칩 평균 " + one(without[2])
                + "개. 봇답게 약속을 쓰면(들은 단서 평균 " + one(with[10]) + "개) 1등 " + with[0] + "번, 평균 " + one(with[1]) + "등, 칩 평균 " + one(with[2]) + "개: 차는 1등 " + (with[0] - without[0]) + "번, 칩 "
                + (with[2] >= without[2] ? "+" : "-") + one(Math.abs(with[2] - without[2])) + "개. 사람처럼 걸 때마다 두 번씩 맞바꾸자고 하면(들은 단서 평균 " + one(keen[10]) + "개) 1등 " + keen[0] + "번, 평균 " + one(keen[1])
                + "등, 칩 평균 " + one(keen[2]) + "개: 차는 1등 " + (keen[0] - without[0]) + "번, 칩 " + (keen[2] >= without[2] ? "+" : "-") + one(Math.abs(keen[2] - without[2])) + "개");
        }
        int[] far = rounds(Game.HARD, Game.HARD, 0, true, 9, 1000), near = rounds(Game.HARD, Game.HARD, 0, false, 9, 1000);
        eager0 = 2;
        int[] keen = rounds(Game.HARD, Game.HARD, 0, false, 9, 1000);
        eager0 = 0;
        System.out.println("     같은 것을 1,000 시드로 (어려움 한 자리, 어려움 여덟 상대): 약속 없이 평균 " + one(far[1] / 10) + "등, 칩 " + one(far[2] / 10) + "개. 봇답게 쓰면 " + one(near[1] / 10) + "등, " + one(near[2] / 10) + "개. 걸 때마다 두 번씩이면 "
            + one(keen[1] / 10) + "등, " + one(keen[2] / 10) + "개 (1등 " + far[0] / 10 + "% 에서 " + keen[0] / 10 + "% 로)");

        // ---- the multiple: the plan's formula (every three chips) and the one the game has (every nine) ----
        int[] floor = new int[10];
        for (int div = 3; div <= 9; div += 6) {
            int[] nine = rounds(Game.NORMAL, Game.NORMAL, 0, false, div), hard = rounds(Game.HARD, Game.HARD, 0, false, div);
            int[] stub = rounds(Game.NORMAL, Game.NORMAL, ClueRace.STUBBORN, false, div), with = rounds(Game.HARD, Game.NORMAL, 0, false, div), without = rounds(Game.HARD, Game.NORMAL, ClueRace.NAIVE, false, div);
            floor[div] = nine[8];
            ClueRace f = fresh(0, false, false, div);
            System.out.println("     배수 식 12 - 칩 ÷ " + div + (div == 3 ? " (세부기획 문서)" : " (고른 식)") + ": 보통 아홉 100판에서 1등 말에 걸린 칩 평균 " + one(nine[6]) + "개, 그 배수 평균 " + one(nine[7]) + ", 바닥 2 인 판 " + nine[8]
                + ". 어려움 아홉은 칩 " + one(hard[6]) + "개, 배수 " + one(hard[7]) + ", 바닥 " + hard[8] + "판. 아홉이 모두 1등 말에 스무 개씩 걸면 " + f.multiple(180) + "배, 혼자 스무 개면 " + f.multiple(20) + "배");
            System.out.println("       한 말에 몰기 (보통 한 자리가 처음 고른 말에만 건다, 보통 여덟 상대): 칩 평균 " + one(stub[2]) + "개, 평균 " + one(stub[1]) + "등, 못 건 칩 평균 " + one(stub[9]) + "개. 수준대로 걸면 칩 평균 "
                + one(nine[2]) + "개, 평균 " + one(nine[1]) + "등");
            System.out.println("       어려움 한 자리 (보통 여덟 상대, 이길 말에는 칩이 마흔다섯 개는 몰린다고 본다): 칩 평균 " + one(with[2]) + "개, 평균 " + one(with[1]) + "등. 지금 배수를 그대로 곱하는 같은 봇: 칩 평균 " + one(without[2]) + "개, 평균 "
                + one(without[1]) + "등");
        }
        ok(floor[3] >= 90 && floor[9] <= 40, "배수 식을 고른 까닭: 세부기획 문서의 식(칩 셋마다 1)이면 보통 아홉 100판 가운데 " + floor[3] + "판에서 1등 말의 배수가 바닥 2 라 «많이 걸릴수록 낮다»가 일을 하지 않는다. 고른 식(칩 아홉마다 1)은 "
            + floor[9] + "판");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 보통 여덟 100판: 1등 13번, 평균 4.33등, 칩 평균 56.31개 (자리 평균 49.02개), 약속 1923건, 건넨 거짓 단서 564개, 1등 말에 걸린 칩 평균 70.21개, 그 배수 평균 4.89";
}
