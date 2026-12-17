/*
 * 셋 묶음 찾기 (G34): the rules the plan lists, checked on the game itself, both modes, and 100 seeded rounds
 * of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class TripleSetsCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code rival}: a bot's level, or -1 for a seat the check plays by hand. A person's seat picks the mode on the first screen, as the person does. */
    static TripleSets game(long seed, int me, int rival, int mode) {
        TripleSets g = new TripleSets();
        g.preset = mode;
        g.start(seed, new int[] {me, rival});
        if (me < 0) {
            for (int i = 0; i < mode; i++) PlayCheck.key(g, '8', Game.DOWN);
            PlayCheck.key(g, '5', Game.FIRE);
        }
        toTurn(g);
        return g;
    }

    /** On until a board is open (or the round is over). */
    static void toTurn(TripleSets g) {
        while (!g.over && (g.busy || g.phase != TripleSets.P_TURN)) PlayCheck.turn(g);
    }

    /** The person's three number keys for the cards of a mask. */
    static void type(TripleSets g, int mask) {
        for (int i = 0; i < TripleSets.N; i++) if ((mask >> i & 1) != 0) PlayCheck.key(g, '1' + i, 0);
    }

    /** A set of the open board that nobody has called. */
    static int fresh(TripleSets g) {
        for (int i = 0; i < g.nset; i++) {
            boolean was = false;
            for (int k = 0; k < g.ncalled; k++) was |= g.called[k] == g.sets[i];
            if (!was) return g.sets[i];
        }
        return 0;
    }

    /** Three cards of the open board that are no set. */
    static int stray(TripleSets g) {
        for (int m = 7; m < 512; m++) {
            if (Integer.bitCount(m) != 3) continue;
            boolean is = false;
            for (int i = 0; i < g.nset; i++) is |= g.sets[i] == m;
            if (!is) return m;
        }
        return 0;
    }

    /** A hand-played game (both seats) on a board of at least {@code least} sets. */
    static TripleSets handBoard(int least) {
        for (long seed = 1;; seed++) {
            TripleSets g = game(seed, -1, -1, TripleSets.DUEL5);
            if (g.nset >= least) return g;
        }
    }

    static String duel(int me, int rival) {
        int win = 0, draw = 0, points = 0, boards = 0, sets = 0, none = 0, idle = 0, more = 0, ticks = 0, calls = 0, slips = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TripleSets g = game(seed, me, rival, TripleSets.DUEL5);
            while (!g.over) {
                int phase = g.phase, p0 = g.points[0] + g.points[1], n = g.ncalled;
                PlayCheck.turn(g);
                if (phase == TripleSets.P_TURN) {
                    ticks++;
                    if (g.points[0] + g.points[1] != p0) {
                        calls++;
                        if (g.points[0] + g.points[1] < p0) slips++;
                    }
                    if (g.phase == TripleSets.P_REST) {
                        boards++;
                        sets += g.nset;
                        if (g.lastKind == TripleSets.K_NONE) none++;
                        else idle++;
                    }
                }
            }
            if (g.place(0) == 1 && g.place(1) == 2) win++;
            if (g.place(0) == 1 && g.place(1) == 1) draw++;
            if (g.extra > 0) more++;
            points += g.points[0];
        }
        return Hub.LEVELS[me] + " 대 " + Hub.LEVELS[rival] + " 100판: " + win + "승 " + draw + "무 " + (100 - win - draw) + "패, 내 점수 평균 " + points / 100 + "." + points % 100 / 10
            + points % 10 + ", 판 " + boards + "개(묶음 평균 " + sets * 10 / boards / 10 + "." + sets * 10 / boards % 10 + "개) 가운데 더 없다로 끝난 판 " + none + ", 여섯 번 넘겨 끝난 판 " + idle
            + ", 한 판 더 간 판 " + more + ", 판 하나에 평균 " + ticks / boards / 10 + "초, 댄 것 " + calls + "번 가운데 틀린 것 " + slips + "번";
    }

    static String solo(int level) {
        int done = 0, time = 0, wrong = 0, late = 0, win = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TripleSets g = game(seed, level, level, TripleSets.SOLO);
            while (!g.over) PlayCheck.turn(g);
            if (g.soloOk[0]) {
                done++;
                time += g.soloEnd[0];
            } else if (g.soloEnd[0] == TripleSets.SOLO_T) {
                late++;
            } else {
                wrong++;
            }
            if (g.place(0) == 1 && g.place(1) == 2) win++;
        }
        return "혼자 하기 " + Hub.LEVELS[level] + " 100판: 끝까지 간 판 " + done + "(평균 " + (done == 0 ? 0 : time / done / 10) + "초), 틀려서 끝난 판 " + wrong + ", 시간이 다 된 판 " + late
            + ", 같은 수준의 맞수보다 앞선 판 " + win;
    }

    public static void main(String[] args) {
        // ---- (1) what a set is ----
        int all = 0, off = 0;
        for (int a = 0; a < 27; a++) {
            for (int b = a + 1; b < 27; b++) {
                for (int c = b + 1; c < 27; c++) {
                    boolean want = true;
                    for (int k = 0, d = 1; k < 3; k++, d *= 3) {
                        int x = a / d % 3, y = b / d % 3, z = c / d % 3;
                        want &= x == y && y == z || x != y && y != z && x != z;
                    }
                    if (want) all++;
                    if (want != TripleSets.set(a, b, c)) off++;
                }
            }
        }
        // card = shape + 3 x colour + 9 x ground. 0 1 2: three shapes, one colour, one ground. 0 13 26: all three traits differ.
        // 0 1 3: shapes 0 1 0, two alike. 0 1 11: shapes differ and colours alike, but grounds 0 0 1.
        ok(TripleSets.set(0, 1, 2) && TripleSets.set(0, 13, 26) && !TripleSets.set(0, 1, 3) && !TripleSets.set(0, 1, 11) && off == 0 && all == 117,
            "(1) 묶음 판정기: 세 속성마다 모두 같거나 모두 달라야 묶음이고, 한 속성이라도 둘만 같으면 아니다 (27장의 석 장 2925가지를 속성별로 따로 따진 것과 모두 같고 묶음은 " + all + "가지)");

        // ---- (2) every set of a board, against three counted by hand ----
        // A: the nine cards of one ground are a 3 x 3 square of shape by colour. Its sets are its lines: 3 rows, 3 columns, 6 diagonals (wrapping) = 12.
        int[] a = {0, 1, 2, 3, 4, 5, 6, 7, 8};
        // B: ground = shape x shape + colour x colour (mod 3), a bowl over the square: no three of its nine cards are a set.
        int[] b = {0, 10, 11, 12, 22, 23, 15, 25, 26};
        // C: on the first ground a row (0 1 2) and a column (0 3 6) that share a card, and four cards of the second ground
        // no three of which are in a line (9 10 12 13): two sets, at places 1 2 3 and 1 4 5.
        int[] c = {0, 1, 2, 3, 6, 9, 10, 12, 13};
        int[] found = new int[12];
        int na = TripleSets.find(a, found), nb = TripleSets.find(b, found), nc = TripleSets.find(c, found);
        ok(na == 12 && nb == 0 && nc == 2 && found[0] == TripleSets.mask(0, 1, 2) && found[1] == TripleSets.mask(0, 3, 4),
            "(2) 묶음 전수 = 손으로 센 예 셋: 한 바탕의 아홉 장 " + na + "개 (가로 3, 세로 3, 대각 6), 그릇꼴 아홉 장 " + nb + "개, 한 장을 같이 쓰는 줄 둘 " + nc + "개 (1 2 3 과 1 4 5)");
        ok(TripleSets.set(TripleSets.EXAMPLE[0], TripleSets.EXAMPLE[1], TripleSets.EXAMPLE[2]), "    도움말 그림의 석 장은 묶음이다");

        // ---- the boards the game deals ----
        boolean inRange = true, recount = true;
        int boards = 0, tries = 0;
        int[] spread = new int[TripleSets.MOST + 1], again = new int[20];
        for (int seed = 1; seed <= 60; seed++) {
            TripleSets g = game(seed * 17, seed % 3, seed % 3, TripleSets.DUEL5);
            int seen = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase != TripleSets.P_TURN || g.round == seen) continue;
                seen = g.round;
                boards++;
                tries += g.tries;
                int n = TripleSets.find(g.card, again);
                inRange &= g.nset >= 0 && g.nset <= TripleSets.MOST;
                recount &= n == g.nset;
                for (int i = 0; i < n && i < g.nset; i++) recount &= again[i] == g.sets[i];
                for (int i = 0; i < TripleSets.N; i++) for (int j = 0; j < i; j++) recount &= g.card[i] != g.card[j] && g.card[i] >= 0 && g.card[i] < 27;
                spread[Math.min(g.nset, TripleSets.MOST)]++;
            }
        }
        String dist = "";
        for (int i = 0; i <= TripleSets.MOST; i++) dist += (i > 0 ? " " : "") + spread[i];
        ok(inRange && recount, "    판 만들기: " + boards + "판 모두 서로 다른 아홉 장이고 묶음이 0 ~ 6개다 (다시 센 것과 같다. 판 하나에 평균 " + tries * 100 / boards / 100 + "."
            + tries * 100 / boards % 100 / 10 + tries * 100 / boards % 10 + "번 뽑는다). 묶음 0 ~ 6개인 판의 수: " + dist);

        // Both ends are rare (a board in 2,200 has no set, one in 700 more than six), so each is looked for by seed.
        long zeroSeed = 1, againSeed = 1;
        TripleSets g = game(zeroSeed, -1, -1, TripleSets.DUEL5);
        while (g.nset != 0) g = game(++zeroSeed, -1, -1, TripleSets.DUEL5);
        g.none(0);
        boolean zero = g.points[0] == 3 && g.phase == TripleSets.P_REST;
        g = game(againSeed, -1, -1, TripleSets.DUEL5);
        while (g.tries == 1) g = game(++againSeed, -1, -1, TripleSets.DUEL5);
        ok(zero && g.tries > 1 && g.nset <= TripleSets.MOST && TripleSets.find(g.card, again) == g.nset, "    판 만들기: 묶음이 0개인 판도 나오고(시드 " + zeroSeed + ") 바로 「더 없다」가 +3 이다. 일곱 개 이상인 판은 버리고 다시 뽑는다(시드 "
            + againSeed + ": " + g.tries + "번째에 " + g.nset + "개)");

        // ---- a right call, a wrong call, and (3) a set already called ----
        g = handBoard(2);
        int first = fresh(g);
        type(g, first);
        boolean right = g.points[0] == 1 && g.ncalled == 1 && g.turn == 1 && g.lastKind == TripleSets.K_SET;
        g.call(1, first);
        ok(right && g.points[1] == -1 && g.ncalled == 1 && g.turn == 0 && g.lastKind == TripleSets.K_AGAIN, "(3) 묶음을 대면 +1 이고 차례가 넘어간다. 이미 나온 묶음을 다시 대면 -1 이다 (상대 " + g.points[1] + "점)");
        type(g, stray(g));
        ok(g.points[0] == 0 && g.ncalled == 1 && g.turn == 1 && g.lastKind == TripleSets.K_WRONG, "    묶음이 아닌 석 장을 대면 -1 이다 (1점에서 " + g.points[0] + "점)");
        g.call(0, fresh(g));
        ok(g.points[0] == 0 && g.ncalled == 1, "    제 차례가 아니면 댈 수 없다");
        g.none(1);
        PlayCheck.key(g, '1', 0);
        PlayCheck.key(g, '2', 0);
        PlayCheck.key(g, '*', 0);
        boolean erased = g.npick == 1 && g.pick[0] == 0;
        PlayCheck.key(g, '1', 0);
        ok(erased && g.npick == 1 && g.turn == 0, "    누른 카드는 * 로 하나씩 지우고, 같은 카드는 두 번 눌리지 않는다");

        // ---- (4) 「더 없다」 ----
        g = handBoard(1);
        g.none(0);
        boolean early = g.points[0] == -1 && g.phase == TripleSets.P_TURN && g.turn == 1 && g.lastKind == TripleSets.K_LEFT;
        while (fresh(g) != 0) g.call(g.turn, fresh(g));
        int who = g.turn, before = g.points[who], round = g.round;
        PlayCheck.key(g, '0', 0);
        if (who == 1) g.none(1);
        boolean paid = g.points[who] == before + 3 && g.phase == TripleSets.P_REST && g.lastKind == TripleSets.K_NONE;
        toTurn(g);
        ok(early && paid && g.round == round + 1 && g.ncalled == 0, "(4) 「더 없다」: 묶음이 남아 있으면 -1 이고 판이 이어진다. 다 나온 뒤면 +3 이고 그 판이 끝나 다음 판이 펴진다");

        // ---- (5) six turns nobody uses ----
        g = handBoard(1);
        g.call(0, fresh(g)); // a call: the count of unused turns starts over after it
        int t = 0, turns = 0, last = g.turn;
        while (g.phase == TripleSets.P_TURN) {
            PlayCheck.turn(g);
            t++;
            if (g.phase == TripleSets.P_TURN && g.turn != last) turns++;
            last = g.turn;
        }
        ok(t == 6 * TripleSets.TURN_T && turns == 5 && g.points[0] == 1 && g.points[1] == 0 && g.lastKind == TripleSets.K_PASS,
            "(5) 차례는 10초(" + TripleSets.TURN_T + "틱)이고 안 대면 점수 없이 넘어간다. 아무도 대지 않은 차례가 여섯 번 이어지면 판이 끝난다 (" + t + "틱)");
        g = handBoard(1);
        for (int i = 0; i < 5 * TripleSets.TURN_T; i++) PlayCheck.turn(g);
        boolean five = g.phase == TripleSets.P_TURN && g.idle == 5;
        g.none(g.turn);
        for (int i = 0; i < 5 * TripleSets.TURN_T; i++) PlayCheck.turn(g);
        ok(five && g.phase == TripleSets.P_TURN && g.idle == 5, "(5) 다섯 번 넘긴 뒤 누가 대면(틀려도) 다시 여섯 번을 센다");

        // ---- five boards or ten, and one more when level ----
        g = game(3, -1, -1, TripleSets.DUEL10);
        boolean ten = g.boards == 10 && g.round().equals("1/10");
        g = game(3, -1, -1, TripleSets.DUEL5);
        String leads = "", heads = "";
        while (!g.over) {
            toTurn(g);
            if (g.over) break;
            leads += g.turn;
            heads += " " + g.round();
            while (g.phase == TripleSets.P_TURN) PlayCheck.turn(g); // nobody calls: level at 0
        }
        ok(ten && leads.equals("01010101") && heads.equals(" 1/5 2/5 3/5 4/5 5/5 한 판 더 한 판 더 한 판 더") && g.place(0) == 1 && g.place(1) == 1 && g.round().equals("한 판 더"),
            "    다섯 판(또는 열 판)을 하고 선은 판마다 바뀐다(" + leads + "). 점수가 같으면 한 판 더, 세 번을 더 하고도 같으면 비긴다");

        // ---- alone ----
        g = game(5, -1, Game.NORMAL, TripleSets.SOLO);
        boolean alone = g.mode == TripleSets.SOLO && g.full == TripleSets.SOLO_T && g.round() == null;
        for (int i = 0; i < 77; i++) PlayCheck.turn(g);
        while (fresh(g) != 0) type(g, fresh(g));
        boolean going = g.phase == TripleSets.P_TURN && g.soloFound[0] == g.nset && !g.soloOk[0];
        PlayCheck.key(g, '0', 0);
        ok(alone && going && g.soloOk[0] && g.soloEnd[0] == 77 && g.phase == TripleSets.P_REST && g.score() == TripleSets.SOLO_SCORE + 923 && g.scoreText(g.score()).equals("혼자 7.7초")
            && g.note(0).equals("성공 7.7초"), "    혼자 하기: 묶음을 다 대고 「더 없다」까지 가면 성공이고 걸린 시간이 기록이다 (" + g.note(0) + ", 기록 글 「" + g.scoreText(g.score()) + "」)");
        TripleSets w = handSolo(2);
        type(w, fresh(w));
        type(w, stray(w));
        boolean wrong = w.phase == TripleSets.P_REST && !w.soloOk[0] && w.soloFound[0] == 1 && w.score() == 0 && w.note(0).equals("묶음 1개");
        w = handSolo(2);
        type(w, fresh(w));
        type(w, w.called[0]);
        boolean twice = w.phase == TripleSets.P_REST && !w.soloOk[0];
        w = handSolo(1);
        PlayCheck.key(w, '0', 0);
        ok(wrong && twice && w.phase == TripleSets.P_REST && !w.soloOk[0], "    혼자 하기: 한 번 틀리면 거기서 끝난다 (묶음이 아닌 석 장, 이미 댄 묶음, 이른 「더 없다」)");
        w = handSolo(0);
        t = 0;
        while (w.phase == TripleSets.P_TURN) {
            PlayCheck.turn(w);
            t++;
        }
        while (!w.over) PlayCheck.turn(w);
        ok(t == TripleSets.SOLO_T && !w.soloOk[0] && w.place(0) == 1 && w.place(1) == 1, "    혼자 하기: 100초(" + t + "틱)가 지나면 끝난다");
        // the result card alone: finished beats stopped, then the shorter time, then the more sets
        w.soloOk[1] = true;
        boolean rank = w.place(0) == 2 && w.place(1) == 1;
        w.soloOk[0] = true;
        w.soloEnd[0] = 300;
        w.soloEnd[1] = 301;
        rank &= w.place(0) == 1 && w.place(1) == 2;
        w.soloOk[0] = w.soloOk[1] = false;
        w.soloFound[1] = 2;
        ok(rank && w.place(0) == 2 && w.place(1) == 1, "    혼자 하기의 순위: 끝까지 간 쪽이 앞서고, 둘 다 갔으면 빠른 쪽, 둘 다 못 갔으면 묶음을 더 댄 쪽이다");
        ok(new TripleSets().scoreText(7).equals("7점"), "    기록: 둘이서는 점수, 혼자 하기에서 끝까지 간 판은 어느 점수보다 위에 걸린 시간으로 남는다");

        String line = duel(Game.NORMAL, Game.NORMAL);
        ok(line.equals(duel(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + duel(Game.EASY, Game.EASY));
        System.out.println("     " + duel(Game.HARD, Game.HARD));
        System.out.println("     " + duel(Game.HARD, Game.EASY));
        System.out.println("     " + duel(Game.HARD, Game.NORMAL));
        for (int level = 0; level < 3; level++) System.out.println("     " + solo(level));
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    /** A game alone, played by hand, on a board of at least {@code least} sets (exactly none for 0). */
    static TripleSets handSolo(int least) {
        for (long seed = 1;; seed++) {
            TripleSets g = game(seed, -1, -1, TripleSets.SOLO);
            if (least == 0 ? g.nset == 0 : g.nset >= least) return g;
        }
    }

    static final String PINNED = "보통 대 보통 100판: 46승 0무 54패, 내 점수 평균 14.46, 판 506개(묶음 평균 3.3개) 가운데 더 없다로 끝난 판 494, 여섯 번 넘겨 끝난 판 12, 한 판 더 간 판 4, 판 하나에 평균 66초, 댄 것 2300번 가운데 틀린 것 135번";
}
