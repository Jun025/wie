/*
 * 열 타일 내기 (G28): the rules the plan lists, checked on the game itself, that the other side's numbers reach
 * neither a bot nor the screen unless a tile was opened, and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class TenTileBetsCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code other}: a bot's level, or -1 for a seat the check plays by hand. */
    static TenTileBets game(long seed, int me, int other) {
        TenTileBets g = new TenTileBets();
        g.start(seed, new int[] {me, other});
        return g;
    }

    static void set(int[] to, int... v) {
        System.arraycopy(v, 0, to, 0, v.length);
    }

    /** A game of two seats played by hand, both rows as given (tiles, then chips), on its first place. */
    static TenTileBets rows(int[] myTiles, int[] myChips, int[] theirTiles, int[] theirChips) {
        TenTileBets g = game(1, -1, -1);
        set(g.tile[0], myTiles);
        set(g.bet[0], myChips);
        set(g.tile[1], theirTiles);
        set(g.bet[1], theirChips);
        g.ready(0);
        g.ready(1);
        return g;
    }

    /** On until someone has to decide, or the place at hand is settled, or the game is over. */
    static void on(TenTileBets g) {
        int at = g.at;
        while (!g.over && g.at == at && g.phase != TenTileBets.P_SHOW && (g.busy || g.phase != TenTileBets.P_CHOOSE)) PlayCheck.turn(g);
    }

    static void past(TenTileBets g) {
        int at = g.at, set = g.set;
        while (!g.over && g.at == at && g.set == set) PlayCheck.turn(g);
    }

    /** The chips in the game: what both have won and what lies on the tiles not played yet. */
    static int chips(TenTileBets g) {
        int n = g.bank[0] + g.bank[1];
        for (int p = 0; p < TenTileBets.N; p++) if (g.how[p] == TenTileBets.YET) n += g.bet[0][p] + g.bet[1][p];
        return n;
    }

    static String painted(TenTileBets g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static final int[] ORDER = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9}, THREES = {3, 3, 3, 3, 3, 3, 3, 3, 3, 3};
    static int kept = 0, moved = 0;

    static String series(int a, int b) {
        int win = 0, lose = 0, sets = 0, folds = 0, matches = 0, mine = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TenTileBets g = game(seed, a, b);
            int was = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                moved++;
                if (chips(g) == 60) kept++;
                if (g.phase == TenTileBets.P_SHOW && g.at + 100 * g.set != was) {
                    was = g.at + 100 * g.set;
                    if (g.how[g.at] == TenTileBets.FOLDED) folds++;
                    else if (g.bet[0][g.at] == g.bet[1][g.at]) matches++;
                }
            }
            if (g.bank[0] > g.bank[1]) win++;
            else if (g.bank[0] < g.bank[1]) lose++;
            sets += g.set;
            mine += g.bank[0];
        }
        return Hub.LEVELS[a] + " 대 " + Hub.LEVELS[b] + " 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 내 칩 평균 " + mine / 100 + "." + mine % 100 / 10 + mine % 10
            + "개, 한 판에 평균 " + sets / 100 + "." + sets % 100 / 10 + sets % 10 + "세트, 접은 칸 " + folds + ", 연 칸 " + matches;
    }

    public static void main(String[] args) {
        // ---- (1) thirty chips, one at least on each tile ----
        ok(TenTileBets.check(THREES) == 0 && TenTileBets.check(new int[] {21, 1, 1, 1, 1, 1, 1, 1, 1, 1}) == 0 && TenTileBets.check(new int[] {3, 3, 3, 3, 3, 3, 3, 3, 3, 2}) == 1
            && TenTileBets.check(new int[] {3, 3, 3, 3, 3, 3, 3, 3, 3, 4}) == 1 && TenTileBets.check(new int[] {6, 0, 3, 3, 3, 3, 3, 3, 3, 3}) == 2,
            "(1) 칩은 합이 30 이고 타일마다 1개 이상이어야 한다: 3개씩과 21 + 1 x 9 는 되고, 합 29, 합 31, 0개인 타일은 안 된다");
        TenTileBets g = game(1, -1, -1);
        PlayCheck.key(g, '8', Game.DOWN); // a chip off the first tile: 29 on the table
        PlayCheck.key(g, '5', Game.FIRE);
        boolean refused = !g.placed[0] && g.why == 1 && g.pool() == 1;
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '2', Game.UP); // only one to add
        boolean added = g.bet[0][0] == 2 && g.bet[0][1] == 4 && g.pool() == 0;
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '6', Game.RIGHT); // the tile goes one place on, with its chips
        boolean swapped = g.tile[0][1] == 2 && g.tile[0][2] == 1 && g.bet[0][2] == 4 && g.bet[0][1] == 3 && g.cur == 2;
        PlayCheck.key(g, '5', Game.FIRE);
        ok(refused && added && swapped && g.placed[0], "    준비 화면에서: 칩이 남아 있으면 마치기가 거절되고, 8 로 덜고 2 로 더하고(남은 칩까지만), * 뒤 6 으로 타일이 칩과 함께 옮겨진다");
        g = game(1, -1, -1);
        int t = 0;
        while (!g.placed[0]) {
            PlayCheck.turn(g);
            t++;
        }
        boolean def = t == TenTileBets.SETUP_T;
        for (int p = 0; p < TenTileBets.N; p++) def &= g.tile[0][p] == p && g.bet[0][p] == 3;
        ok(def, "    시간 초과: 준비는 " + TenTileBets.SETUP_T + "틱 뒤 숫자 순서로 3개씩 건 것이 된다");

        // ---- level chips are opened; the bigger number takes both; the same number gives each its own back ----
        g = rows(new int[] {5, 7, 2, 0, 1, 3, 4, 6, 8, 9}, THREES, new int[] {4, 7, 9, 0, 1, 2, 3, 5, 6, 8}, THREES);
        boolean open0 = g.phase == TenTileBets.P_DOWN;
        past(g);
        boolean took = g.how[0] == TenTileBets.OPENED && g.won[0] == 0 && g.bank[0] == 6 && g.bank[1] == 0;
        past(g);
        boolean back = g.how[1] == TenTileBets.OPENED && g.won[1] == -1 && g.bank[0] == 9 && g.bank[1] == 3;
        past(g);
        ok(open0 && took && g.won[2] == 1 && g.bank[1] == 9 && chips(g) == 60, "    건 칩이 같으면 바로 열어 큰 수가 두 사람의 칩을 가진다 (5 대 4 로 6개)");
        ok(back, "(4) 같은 수(7 대 7)면 각자 건 칩을 돌려받는다 (3개씩)");

        // ---- (2) matching: from the chips won first, then from the tiles further on, one left on each ----
        g = rows(ORDER, new int[] {1, 1, 1, 1, 1, 1, 1, 1, 2, 20}, new int[] {9, 8, 7, 6, 5, 4, 3, 2, 1, 0}, new int[] {8, 6, 2, 2, 2, 2, 2, 2, 2, 2});
        boolean lower = g.phase == TenTileBets.P_CHOOSE && g.low == 0 && g.spare(0) == 20 && !g.decide(1, true);
        g.decide(0, true);
        boolean fromLast = g.bet[0][0] == 8 && g.bet[0][9] == 13 && g.bet[0][8] == 2 && g.bank[0] == 0;
        past(g); // 0 against 9: lost
        g.decide(0, true);
        boolean again = g.bet[0][1] == 6 && g.bet[0][9] == 8;
        past(g); // 1 against 8: lost
        g.bet[0][9] = 1;
        g.bet[0][8] = 2; // one spare chip left, and the place at hand wants one
        g.bet[1][8] += 7; // (the check keeps sixty chips in the game)
        boolean spare1 = g.spare(0) == 1 && g.decide(0, true) && g.bet[0][8] == 1 && g.bet[0][9] == 1 && g.bet[0][2] == 2;
        ok(lower && fromLast && again && spare1, "(2) 맞출 칩은 뒤 타일에서 맨 뒤부터 가져오고 타일마다 1개는 남긴다: 1개 대 8개에 7개를 맞추면 맨 뒤 타일이 20 → 13 이 된다 (적게 건 쪽만 정한다)");
        g = rows(ORDER, new int[] {2, 1, 1, 1, 1, 1, 1, 1, 1, 20}, new int[] {1, 0, 2, 3, 4, 5, 6, 7, 8, 9}, new int[] {2, 9, 9, 1, 2, 1, 1, 1, 2, 2});
        past(g); // 0 against 1: seat 1 takes four
        g.bet[0][9] = 1;
        g.bet[0][8] = 20; // all spare chips on the tile next but six
        g.decide(0, true);
        boolean far = g.bet[0][1] == 9 && g.bet[0][8] == 12;
        past(g); // 1 against 0: the person takes eighteen
        g.decide(0, true);
        ok(far && g.bank[0] == 10 && g.bet[0][2] == 9 && g.bet[0][8] == 12, "    딴 칩이 있으면 거기서 먼저 낸다: 딴 칩 18개에서 8개를 내고 뒤 타일은 그대로다");
        g = rows(ORDER, new int[] {1, 1, 1, 1, 1, 1, 1, 1, 1, 21}, new int[] {9, 8, 7, 6, 5, 4, 3, 2, 1, 0}, new int[] {2, 2, 2, 2, 2, 2, 2, 2, 12, 2});
        for (int p = 0; p < 8; p++) {
            g.decide(0, false);
            past(g);
        }
        g.bet[0][9] = 5; // four spare chips against eleven wanted
        boolean cannot = g.at == 8 && g.spare(0) == 4 && !g.decide(0, true) && g.phase == TenTileBets.P_CHOOSE;
        ok(cannot && g.decide(0, false), "    맞출 칩이 모자라면 맞추기는 거절되고 접기만 된다");

        // ---- (3) folding: neither tile is opened, the chips go over ----
        g = rows(ORDER, new int[] {2, 1, 1, 1, 1, 1, 1, 1, 1, 20}, new int[] {9, 8, 7, 6, 5, 4, 3, 2, 1, 0}, new int[] {5, 5, 5, 5, 5, 1, 1, 1, 1, 1});
        String before = painted(g);
        g.decide(0, false);
        boolean folded = g.how[0] == TenTileBets.FOLDED && g.won[0] == 1 && g.bank[1] == 7 && g.bank[0] == 0 && g.phase == TenTileBets.P_SHOW;
        TenTileBets h = rows(ORDER, new int[] {2, 1, 1, 1, 1, 1, 1, 1, 1, 20}, new int[] {5, 8, 7, 6, 9, 4, 3, 2, 1, 0}, new int[] {5, 5, 5, 5, 5, 1, 1, 1, 1, 1});
        boolean sameBefore = before.equals(painted(h)); // an odd 5 in place of the odd 9: nothing of it shows
        h.decide(0, false);
        boolean sameAfter = painted(g).equals(painted(h));
        past(g);
        past(h);
        ok(folded && sameBefore && sameAfter && painted(g).equals(painted(h)) && chips(g) == 60, "(3) 접으면 타일을 열지 않고 내 칩이 상대에게 간다 (2개와 5개가 상대의 7개가 된다). 접은 칸의 상대 숫자는 화면에 없다 (9 인 판과 5 인 판의 화면이 같다)");

        // ---- the end: more chips; level: a new set, three at most ----
        g = rows(ORDER, THREES, ORDER, THREES);
        int sets = 0;
        while (!g.over) {
            if (g.phase == TenTileBets.P_SETUP) {
                sets++;
                g.ready(0);
                g.ready(1);
            } else {
                PlayCheck.turn(g);
            }
        }
        ok(sets == 2 && g.set == 3 && g.bank[0] == 30 && g.bank[1] == 30 && g.place(0) == 1 && g.place(1) == 1 && g.round().equals("3판 10/10"),
            "    열 번 뒤 칩이 같으면 새 판을 하고, 세 판을 하고도 같으면 비긴다 (머리의 판 수 " + g.round() + ")");
        g = rows(ORDER, THREES, ORDER, THREES);
        g.tile[0][0] = 9; // the first place is 9 against 0, the last 9 against 9, the rest the same number
        g.tile[0][9] = 9;
        while (!g.over) PlayCheck.turn(g);
        ok(g.set == 1 && g.bank[0] == 33 && g.bank[1] == 27 && g.place(0) == 1 && g.place(1) == 2, "    열 번 뒤 칩이 많은 쪽이 이긴다 (33개 대 27개)");

        // ---- out of time ----
        g = rows(ORDER, new int[] {2, 1, 1, 1, 1, 1, 1, 1, 1, 20}, ORDER, THREES);
        t = 0;
        while (g.phase == TenTileBets.P_CHOOSE) {
            PlayCheck.turn(g);
            t++;
        }
        ok(t == TenTileBets.MOVE_T && g.how[0] == TenTileBets.FOLDED && g.won[0] == 1, "    시간 초과: 맞출지 정하는 차례는 " + TenTileBets.MOVE_T + "틱 뒤 접는다");

        // ---- a bot is handed the other tile's colour, never its number ----
        int looked = 0, same = 0, other = 0;
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) {
            for (int seed = 1; seed <= 80; seed++) {
                TenTileBets a = game(seed, -1, lvl), b = game(seed, -1, lvl);
                // the person: the numbers in order, and more chips on most tiles than a bot puts there, so that the bot is the one to decide
                set(a.bet[0], 7, 7, 4, 4, 2, 2, 1, 1, 1, 1);
                set(b.bet[0], 7, 7, 4, 4, 2, 2, 1, 1, 1, 1);
                a.ready(0);
                b.ready(0);
                while (a.busy) PlayCheck.turn(a);
                while (b.busy) PlayCheck.turn(b);
                while (!a.over && !b.over && a.set == 1) {
                    on(a);
                    on(b);
                    if (a.phase == TenTileBets.P_CHOOSE && a.low == 0) { // the person: matches when it can, in both
                        if (!a.decide(0, true)) a.decide(0, false);
                        if (!b.decide(0, true)) b.decide(0, false);
                    }
                    if (a.at != b.at || a.phase != b.phase) break;
                    // before the bot decides at the place at hand, b's person holds another tile of the same colour there
                    int p = a.at + 1;
                    if (p < TenTileBets.N && a.bet[1][p] < a.bet[0][p]) {
                        for (int q = p + 1; q < TenTileBets.N; q++) {
                            if ((b.tile[0][q] & 1) != (b.tile[0][p] & 1)) continue;
                            int tmp = b.tile[0][p];
                            b.tile[0][p] = b.tile[0][q];
                            b.tile[0][q] = tmp;
                            other++;
                            break;
                        }
                    }
                    past(a);
                    past(b);
                    if (a.at >= TenTileBets.N || a.over || b.over) break;
                    while (a.busy) PlayCheck.turn(a);
                    while (b.busy) PlayCheck.turn(b);
                    looked++;
                    if (a.how[a.at] == b.how[b.at] && a.phase == b.phase && a.bet[1][a.at] == b.bet[1][b.at] && a.at == b.at) same++;
                    if (a.tile[0][a.at] != b.tile[0][b.at]) break; // from here the two games are different games
                }
            }
        }
        ok(looked > 200 && other > 60 && same == looked, "    봇의 판단에 상대 타일의 숫자가 없다: 내 타일을 같은 색의 다른 숫자로 바꾼 " + other + "번을 포함해 봇이 맞출지 정한 " + looked + "번이 모두 같다 (" + same + "번)");
        ok(TenTileBets.matches(Game.NORMAL, 8, 1, 6, 1 << 1 | 1 << 3 | 1 << 5, true, 0) && !TenTileBets.matches(Game.NORMAL, 2, 1, 6, 1 << 5 | 1 << 7 | 1 << 9, true, 0)
            && !TenTileBets.matches(Game.NORMAL, 8, 1, 6, 1 << 1, false, 0),
            "    보통은 상대 타일이 될 수 있는 숫자들보다 내 타일이 크면 맞추고(8 대 1 3 5), 작으면 접는다(2 대 5 7 9). 칩이 모자라면 접는다");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        ok(kept == moved, "(5) 칩은 늘 60개다: 위 봇 판들의 " + moved + "틱 모두에서 딴 칩과 아직 겨루지 않은 타일의 칩의 합이 60");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 대 쉬움 100판: 86승 14패 0무, 내 칩 평균 36.98개, 한 판에 평균 1.02세트, 접은 칸 429, 연 칸 591";
}
