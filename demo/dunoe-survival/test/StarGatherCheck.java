/*
 * 별 모으기 (G42): the rules the plan lists, checked on the game itself, what a seat can and cannot know, and
 * 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class StarGatherCheck {
    static int bad;
    static final int P = StarGather.P, RED = StarGather.RED, YELLOW = StarGather.YELLOW, BLUE = StarGather.BLUE, GREEN = StarGather.GREEN, WHITE = StarGather.WHITE,
        DUD = StarGather.DUD, NONE = StarGather.NONE, DUD_CELL = StarGather.DUD_CELL;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static StarGather game(long seed, int me, int others) {
        StarGather g = new StarGather();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** On to the person's card of the next round (or the end). */
    static void toPlay(StarGather g) {
        do PlayCheck.turn(g); while (!g.over && (g.busy || g.phase != StarGather.P_PLAY));
    }

    static boolean myTurn(StarGather g) {
        return g.phase == StarGather.P_TAKE && g.order[g.at] == 0 && g.bot[0] < 0 && !g.auto;
    }

    /** The person plays {@code cards[0]} and the bots are made to have played the rest; then on to where the person takes (or the round rests, or the game ends). */
    static void play(StarGather g, int[] cards) {
        for (int s = 1; s < P; s++) g.play[s] = cards[s];
        PlayCheck.key(g, '0' + cards[0], 0);
        while (!g.over && g.phase != StarGather.P_REST && !myTurn(g)) PlayCheck.turn(g);
    }

    /** The person takes with 5 whatever the cursor is on (a white star as the colour offered), and the round runs to its rest (or the end). */
    static void rest(StarGather g) {
        while (!g.over && g.phase != StarGather.P_REST) {
            if (myTurn(g)) PlayCheck.key(g, '5', Game.FIRE);
            else PlayCheck.turn(g);
        }
    }

    /** How many stars seat s holds, loose and in shapes. */
    static int held(StarGather g, int s) {
        int n = 0;
        for (int c = 0; c < 4; c++) n += g.have[s][c] + (g.done[s][c] ? StarGather.NEED[c] : 0);
        return n;
    }

    static int stars(StarGather g) {
        int n = g.inBag();
        for (int i = 0; i < StarGather.STARS; i++) if (g.show[i] != NONE) n++;
        for (int s = 0; s < P; s++) n += held(g, s);
        return n;
    }

    static boolean laid(StarGather g) {
        boolean seven = g.show[DUD_CELL] == DUD;
        for (int i = 0; i < StarGather.STARS; i++) seven &= g.show[i] >= RED && g.show[i] <= WHITE;
        return seven;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(StarGather g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static boolean sound = true;
    static int starts;

    static String series(int me, int others) {
        int first = 0, places = 0, points = 0, rounds = 0, longest = 0, dudsAll = 0, clashes = 0, cards = 0;
        int[] why = new int[5];
        for (int seed = 1; seed <= 100; seed++) {
            StarGather g = game(seed, me, others);
            while (!g.over) {
                if (g.busy && g.phase == StarGather.P_DEAL) { // a round begins
                    sound &= laid(g);
                    starts++;
                }
                PlayCheck.turn(g);
                sound &= stars(g) == 4 * StarGather.EACH + StarGather.WHITES;
                if (g.phase == StarGather.P_CLASH && g.wait == StarGather.CLASH_T) {
                    for (int s = 0; s < P; s++) if (g.clash[s]) clashes++;
                    cards += P;
                }
            }
            if (g.place(0) == 1) first++;
            places += g.place(0);
            points += g.pts[0];
            rounds += g.round + 1;
            longest = Math.max(longest, g.round + 1);
            why[g.ended]++;
            for (int s = 0; s < P; s++) dudsAll += g.duds[s];
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여섯 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 내 점수 평균 "
            + points / 100 + "." + points % 100 / 10 + points % 10 + "점, 한 판에 평균 " + rounds / 100 + "." + rounds % 100 / 10 + rounds % 10 + "라운드 (가장 긴 판 " + longest + "), 끝난 까닭은 꽝 셋 "
            + why[StarGather.BY_DUDS] + " 모양 셋 " + why[StarGather.BY_SHAPES] + " 빈 주머니 " + why[StarGather.BY_BAG] + " 라운드 상한 " + why[StarGather.BY_ROUNDS] + ", 겹친 카드 " + clashes * 100 / cards
            + "%, 꽝 모두 " + dudsAll + "개";
    }

    public static void main(String[] args) {
        // ---- (1) the same number is out ----
        StarGather g = game(1, -1, Game.EASY);
        toPlay(g);
        play(g, new int[] {2, 3, 3, 1, 5, 5, 4});
        boolean out = g.clash[1] && g.clash[2] && g.clash[4] && g.clash[5] && !g.clash[0] && !g.clash[3] && !g.clash[6] && g.norder == 3 && g.order[0] == 3 && g.order[1] == 0 && g.order[2] == 6;
        boolean first = myTurn(g) && held(g, 3) == 1 && held(g, 6) == 0 && g.left == 2;
        rest(g);
        ok(out && first && held(g, 1) + held(g, 2) + held(g, 4) + held(g, 5) == 0 && held(g, 3) == 1 && held(g, 0) == 2 && held(g, 6) == 4 && g.duds[6] == 0 && g.show[DUD_CELL] == DUD
            && g.table.said(1).equals("0점꽝0"), "(1) 겹친 수는 빠진다: 2 3 3 1 5 5 4 를 내면 3 을 낸 둘과 5 를 낸 둘은 아무것도 못 가져가고, 1 과 2 와 4 를 낸 셋이 1개, 2개, 4개를 가져간다 (별이 남아 꽝은 그대로)");

        // ---- (2) the smallest first; fewer left than the number: all of it, the dud too ----
        g = game(2, -1, Game.EASY);
        toPlay(g);
        play(g, new int[] {2, 3, 3, 1, 4, 4, 5});
        first = myTurn(g) && held(g, 3) == 1 && held(g, 0) == 0 && held(g, 6) == 0;
        rest(g);
        boolean all = held(g, 6) == 4 && g.duds[6] == 1 && g.remaining() == 0 && held(g, 0) == 2;
        toPlay(g);
        play(g, new int[] {4, 1, 1, 3, 2, 2, 5}); // three, four, and then only the dud is left for the five
        rest(g);
        ok(first && all && held(g, 3) == 1 + 3 && held(g, 0) == 2 + 4 && held(g, 6) == 4 && g.duds[6] == 2 && g.remaining() == 0,
            "(2) 작은 수부터 고른다: 1 을 낸 자리가 먼저 1개, 내가 2개. 5 를 낸 자리는 남은 별이 넷뿐이라 넷과 꽝까지 다 가져간다. 다음 판에 3 과 4 가 별 일곱을 다 가져가면 5 는 꽝만 가져간다");

        // ---- (3) the third dud ends the game there and then, and that seat is last ----
        g = game(3, -1, Game.EASY);
        toPlay(g);
        g.duds[6] = 2;
        g.pts[6] = 17; // the most points there can be
        play(g, new int[] {2, 3, 3, 1, 4, 4, 5});
        rest(g);
        String places = "";
        for (int s = 0; s < P; s++) places += g.place(s);
        ok(g.over && g.phase == StarGather.P_END && g.ended == StarGather.BY_DUDS && g.outSeat == 6 && g.duds[6] == 3 && g.round == 0 && g.remaining() == 0 && g.place(6) == P && places.indexOf('1') >= 0
            && g.note(6).indexOf("꼴찌") >= 0, "(3) 꽝 셋이면 그 자리에서 끝난다: 꽝 둘을 가진 자리가 셋째 꽝을 집는 순간 판이 끝나고(빈 칸을 채우지 않는다) 점수가 가장 높아도(17점) 그 자리가 꼴찌다: " + places);
        g = game(3, -1, Game.EASY);
        toPlay(g);
        g.duds[6] = 1;
        play(g, new int[] {2, 3, 3, 1, 4, 4, 5});
        rest(g);
        ok(!g.over && g.duds[6] == 2 && g.phase == StarGather.P_REST, "    꽝이 둘까지는 판이 이어진다");

        // ---- (4) three of a colour for one of another ----
        g = game(4, -1, Game.EASY);
        toPlay(g);
        g.bag[YELLOW] -= 3;
        g.have[0][YELLOW] = 3;
        g.bag[RED] -= 2;
        g.have[0][RED] = 2;
        int yellow = g.bag[YELLOW], green = g.bag[GREEN];
        boolean traded = !g.trade(0, YELLOW, YELLOW) && !g.trade(0, RED, GREEN) && g.have[0][RED] == 2 && g.trade(0, YELLOW, GREEN) && g.have[0][YELLOW] == 0 && g.have[0][GREEN] == 1 && g.bag[YELLOW] == yellow + 3
            && g.bag[GREEN] == green - 1 && !g.trade(0, YELLOW, GREEN) && stars(g) == 105;
        g.bag[BLUE] -= 3;
        g.have[0][BLUE] = 3;
        int red = g.bag[RED];
        g.bag[RED] = 0;
        boolean none = !g.trade(0, BLUE, RED) && g.have[0][BLUE] == 3;
        g.bag[RED] = red;
        PlayCheck.key(g, '*', 0);
        boolean up = g.trading && g.cg == BLUE;
        PlayCheck.key(g, '5', Game.FIRE);
        ok(traded && none && up && !g.trading && g.have[0][BLUE] == 0 && (g.have[0][g.ct] >= 1 || g.done[0][g.ct]) && stars(g) == 105 && g.phase == StarGather.P_PLAY,
            "(4) 같은 색 별 셋을 다른 색 하나로 바꾼다: 노랑 셋이 주머니로 돌아가고 초록 하나가 나온다. 둘뿐이거나 같은 색끼리거나 주머니에 그 색이 없으면 거절된다. 키로는 * 와 5 (별은 그대로 105개)");
        g = game(4, -1, Game.EASY);
        toPlay(g);
        PlayCheck.key(g, '*', 0);
        ok(!g.trading && g.msg != null, "    바꿀 별 셋이 없으면 바꾸기 창이 안 열린다");

        // ---- (5) a shape is made once ----
        g = game(5, -1, Game.EASY);
        toPlay(g);
        for (int i = 0; i < StarGather.STARS; i++) g.show[i] = RED;
        play(g, new int[] {3, 1, 1, 2, 2, 4, 4});
        rest(g);
        boolean once = g.done[0][RED] && g.pts[0] == 2 && g.shapes[0] == 1 && g.have[0][RED] == 0;
        toPlay(g);
        for (int i = 0; i < StarGather.STARS; i++) g.show[i] = RED;
        play(g, new int[] {3, 1, 1, 2, 2, 4, 4});
        rest(g);
        ok(once && g.pts[0] == 2 && g.shapes[0] == 1 && g.have[0][RED] == 3 && !g.complete(0, RED), "(5) 같은 모양은 두 번 완성되지 않는다: 빨강 셋으로 2점을 얻은 뒤 빨강 셋을 더 가져가도 점수는 2점 그대로이고 별만 남는다");
        g.have[0][YELLOW] = 3;
        boolean notYet = !g.complete(0, YELLOW);
        g.have[0][YELLOW] = 4;
        g.have[0][BLUE] = 5;
        g.have[0][GREEN] = 6;
        ok(notYet && g.complete(0, YELLOW) && g.complete(0, BLUE) && g.complete(0, GREEN) && g.pts[0] == 2 + 3 + 5 + 7 && g.have[0][GREEN] == 0,
            "    모양과 점수: 빨강 셋 2점, 노랑 넷 3점(셋으로는 안 된다), 파랑 다섯 5점, 초록 여섯 7점. 완성한 모양의 별은 묶인다");

        // ---- how it ends otherwise ----
        g = game(6, -1, Game.EASY);
        toPlay(g);
        g.done[0][RED] = g.done[0][YELLOW] = true;
        g.shapes[0] = 2;
        g.pts[0] = 5;
        g.have[0][BLUE] = 4;
        g.show[0] = BLUE;
        play(g, new int[] {1, 3, 3, 2, 4, 4, 3});
        PlayCheck.key(g, '5', Game.FIRE); // the fifth blue: the third shape
        boolean playedOut = !g.over && g.shapes[0] == 3 && g.pts[0] == 10 && held(g, 3) == 0;
        rest(g);
        boolean resting = !g.over && held(g, 3) == 2;
        while (!g.over && g.phase == StarGather.P_REST) PlayCheck.turn(g);
        ok(playedOut && resting && g.over && g.ended == StarGather.BY_SHAPES && g.place(0) == 1, "    모양 셋을 완성하면 그 라운드를 마저 하고 끝난다 (뒤에 고르는 자리도 제 몫을 가져간다)");
        g = game(7, -1, Game.EASY);
        toPlay(g);
        for (int c = 0; c < 5; c++) g.bag[c] = c == RED ? 2 : 0;
        play(g, new int[] {3, 1, 1, 2, 2, 4, 4}); // three gaps, two stars in the bag
        rest(g);
        while (!g.over && g.phase == StarGather.P_REST) PlayCheck.turn(g);
        boolean empty = g.over && g.ended == StarGather.BY_BAG;
        g = game(7, -1, Game.EASY);
        toPlay(g);
        for (int c = 0; c < 5; c++) g.bag[c] = c == RED ? 3 : 0;
        play(g, new int[] {3, 1, 1, 2, 2, 4, 4});
        rest(g);
        toPlay(g);
        ok(empty && !g.over && laid(g) && g.inBag() == 0 && g.round == 1, "    주머니가 빈 칸을 못 채우면 끝난다: 빈 칸 셋에 별 둘이면 끝나고, 셋이면 채워서 다음 라운드를 한다");
        g = game(8, Game.EASY, Game.EASY);
        while (!g.over) PlayCheck.turn(g);
        g.outSeat = 6;
        System.arraycopy(new int[] {5, 5, 7, 2, 5, 0, 17}, 0, g.pts, 0, P);
        System.arraycopy(new int[] {1, 0, 2, 0, 1, 0, 3}, 0, g.duds, 0, P);
        places = "";
        for (int s = 0; s < P; s++) places += g.place(s);
        ok(places.equals("3215367"), "    순위는 점수 순이고 같으면 꽝이 적은 쪽이 앞이다 (꽝 셋은 맨 끝): " + places);

        // ---- the person's hand ----
        g = game(9, -1, Game.EASY);
        toPlay(g);
        g.show[0] = WHITE;
        g.have[0][BLUE] = 2;
        play(g, new int[] {2, 1, 1, 3, 3, 4, 4});
        PlayCheck.key(g, '4', Game.LEFT); // back from the first star: the dud
        boolean onDud = g.cur == DUD_CELL;
        PlayCheck.key(g, '5', Game.FIRE);
        boolean refused = g.show[DUD_CELL] == DUD && g.left == 2 && g.duds[0] == 0 && g.msg != null;
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE); // the white star
        boolean asked = g.asking && g.cur == 0 && g.show[0] == NONE && g.left == 2;
        int offered = g.cw;
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        ok(onDud && refused && asked && !g.asking && g.left == 1 && g.have[0][(offered + 1) % 4] >= 1 && myTurn(g),
            "    고르기: 별이 남아 있으면 꽝은 못 고른다. 흰 별을 고르면 어느 색으로 쓸지 묻고(4 6 과 5) 그 색 별이 된다");

        // ---- out of time ----
        g = game(10, -1, Game.EASY);
        toPlay(g);
        for (int s = 1; s < P; s++) g.play[s] = 2 + (s - 1) / 2;
        int ticks = 0;
        while (g.phase == StarGather.P_PLAY) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean one = ticks == StarGather.PLAY_T && g.play[0] == 1 && g.auto;
        while (!g.over && g.phase != StarGather.P_REST) PlayCheck.turn(g);
        one &= held(g, 0) == 1;
        toPlay(g);
        play(g, new int[] {2, 1, 1, 3, 3, 4, 4});
        ticks = 0;
        while (myTurn(g)) {
            PlayCheck.turn(g);
            ticks++;
        }
        boolean waited = ticks == StarGather.TAKE_T && g.auto;
        while (!g.over && g.phase != StarGather.P_REST) PlayCheck.turn(g);
        ok(one && waited && held(g, 0) == 3, "    시간 초과: 카드는 " + StarGather.PLAY_T + "틱 뒤 1 을 내고 고르기도 알아서 한다. 고르기는 " + StarGather.TAKE_T + "틱 뒤 가장 쓸모 있는 별부터 알아서 가져간다");

        // ---- what is hidden: the cards played, until they open ----
        int same = 0, shots = 0, opened = 0;
        for (int seed = 1; seed <= 20; seed++) {
            StarGather a = game(seed, -1, Game.NORMAL), b = game(seed, -1, Game.NORMAL);
            toPlay(a);
            toPlay(b);
            for (int s = 1; s < P; s++) b.play[s] = a.play[s] % 5 + 1; // every bot has played another card
            for (int t = 0; t < 5; t++) {
                if (painted(a).equals(painted(b))) same++;
                shots++;
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            for (int s = 1; s < P - 1; s++) b.play[s] = a.play[s]; // and now only the last seat has
            PlayCheck.key(a, '3', 0);
            PlayCheck.key(b, '3', 0);
            while (a.phase == StarGather.P_OPEN && a.table.opened() < P - 1) { // the seats before it open: still the same screen
                if (painted(a).equals(painted(b))) same++;
                shots++;
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            while (a.phase == StarGather.P_OPEN) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            if (!painted(a).equals(painted(b))) opened++;
        }
        ok(same == shots && opened == 20, "    엎어 낸 카드는 열리기 전에 화면에 없다: 봇들이 다른 카드를 낸 두 판의 화면이 카드를 고르는 동안과 그 자리가 열리기 전까지 " + shots + "장 모두 글자와 칠까지 같고(" + same
            + "장), 열리면 달라진다 (" + opened + "판)");
        int levels = 0, alike = 0;
        for (int seed = 1; seed <= 20; seed++) { // the same table with other bots at it: they play other cards, and until the cards open nothing on screen may tell
            StarGather a = game(seed, -1, Game.EASY), b = game(seed, -1, Game.HARD);
            toPlay(a);
            toPlay(b);
            boolean other = false;
            for (int s = 1; s < P; s++) other |= a.play[s] != b.play[s];
            if (!other) continue;
            levels++;
            if (painted(a).equals(painted(b))) alike++;
        }
        ok(levels >= 15 && alike == levels, "    같은 시드의 첫 라운드에 쉬움 봇들이 앉은 판과 어려움 봇들이 앉은 판(낸 카드가 다르다)의 카드 고르는 화면이 " + levels + "판 모두 글자와 칠까지 같다 (" + alike + "판)");
        int blind = 0, played = 0;
        for (int lvl = Game.NORMAL; lvl <= Game.HARD; lvl++) {
            for (int seed = 1; seed <= 30; seed++) {
                StarGather a = game(seed, -1, lvl), b = game(seed, -1, lvl);
                for (int r = 0; r < seed % 4 && !a.over; r++) { // a few rounds played alike, so that later rounds are tried too
                    toPlay(a);
                    toPlay(b);
                    if (a.over) break;
                    PlayCheck.key(a, '1' + r, 0);
                    PlayCheck.key(b, '1' + r, 0);
                    while (!a.over && !(a.busy && a.phase == StarGather.P_DEAL)) {
                        if (myTurn(a)) {
                            PlayCheck.key(a, '5', Game.FIRE);
                            PlayCheck.key(b, '5', Game.FIRE);
                        } else {
                            PlayCheck.turn(a);
                            PlayCheck.turn(b);
                        }
                    }
                }
                if (a.over) continue;
                PlayCheck.turn(a); // the bots' job, whole
                int[] was = new int[P];
                for (boolean fin = false; !fin;) { // the same job a slice at a time: whatever a bot has played is changed behind its back before the next one thinks
                    fin = PlayCheck.think(b);
                    for (int s = 1; s < P; s++) {
                        if (b.play[s] == 0 || was[s] != 0) continue;
                        was[s] = b.play[s];
                        b.play[s] = was[s] % 5 + 1;
                    }
                }
                for (int s = 1; s < P; s++) {
                    played++;
                    if (was[s] == a.play[s]) blind++;
                }
            }
        }
        ok(played >= 300 && blind == played, "    봇은 남이 엎어 낸 카드를 읽지 않는다: 먼저 낸 봇들의 카드를 몰래 바꿔 놓아도 보통과 어려움 봇이 낸 카드 " + played + "장이 모두 같다 (" + blind + "장)");

        // ---- the bots ----
        g = game(11, -1, Game.NORMAL);
        toPlay(g);
        g.have[3][GREEN] = 5;
        System.arraycopy(new int[] {RED, YELLOW, GREEN, BLUE, RED, RED, YELLOW}, 0, g.show, 0, StarGather.STARS);
        boolean needs = g.pick(3, Game.NORMAL) == 2 && g.worth(3, GREEN) > g.worth(3, BLUE) && g.whiteFor(3) == GREEN;
        g.done[3][GREEN] = true;
        g.have[3][GREEN] = 0;
        ok(needs && g.worth(3, GREEN) == 1 && g.pick(3, Game.NORMAL) != 2, "    보통과 어려움은 제게 가장 쓸모 있는 별부터 가져간다: 초록 다섯을 가진 자리는 초록을 먼저 집고, 완성한 색은 맨 나중이다");
        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.EASY, Game.EASY));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.NORMAL));
        System.out.println("     " + series(Game.HARD, Game.HARD));
        ok(sound && starts > 0, "(6) 라운드마다 별 일곱과 꽝 하나가 펴져 있다: 위 봇 판들의 라운드 " + starts + "번 모두 그렇게 시작하고, 주머니와 펴진 별과 가진 별을 더하면 늘 105개다");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 여섯 100판: 1등 40번, 평균 2.70등, 내 점수 평균 5.97점, 한 판에 평균 14.46라운드 (가장 긴 판 20), 끝난 까닭은 꽝 셋 18 모양 셋 69 빈 주머니 2 라운드 상한 11, 겹친 카드 73%, 꽝 모두 459개";
}
