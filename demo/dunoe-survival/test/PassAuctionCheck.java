/*
 * 떠넘기기 경매 (G46): the rules the plan lists, checked on the game itself, what nobody can know before the end
 * (the cube put away), the variant with two hidden cubes, and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class PassAuctionCheck {
    static int bad;
    static final int P = PassAuction.P, ALL = PassAuction.P * PassAuction.CHIPS;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static PassAuction game(long seed, int[] bots, int preset) {
        PassAuction g = new PassAuction();
        g.preset = preset;
        g.start(seed, (int[]) bots.clone());
        return g;
    }

    static PassAuction game(long seed, int me, int others, int preset) {
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        return game(seed, b, preset);
    }

    static boolean myTurn(PassAuction g) {
        return g.phase == PassAuction.P_TURN && g.turn == 0;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(PassAuction g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int chipsOut(PassAuction g) {
        int sum = g.pot + g.spent;
        for (int s = 0; s < P; s++) sum += g.chips[s];
        return sum;
    }

    /** A seat's score worked out another way: its cubes from the one nearest 0 down, a cube counted unless the one before it was its too. */
    static int byHand(PassAuction g, int seat) {
        int sum = g.chips[seat];
        boolean before = false;
        for (int v = PassAuction.LOW; v <= PassAuction.HIGH; v++) {
            boolean has = g.owner[v] == seat;
            if (has && !before) sum -= v;
            before = has;
        }
        return sum;
    }

    static String hundredths(long sum, int n) {
        long a = Math.abs(sum) * 100 / n;
        return (sum < 0 ? "-" : "") + a / 100 + "." + a % 100 / 10 + a % 10;
    }

    static String series(int me, int others, int preset) {
        int first = 0, places = 0, forced = 0, looks = 0, back = 0;
        long mine = 0, all = 0;
        for (int seed = 1; seed <= 100; seed++) {
            PassAuction g = game(seed, me, others, preset);
            while (!g.over) {
                if (g.phase == PassAuction.P_TURN && g.wait == 1 && g.chips[g.turn] == 0) forced++;
                PlayCheck.turn(g);
            }
            if (g.place(0) == 1) first++;
            places += g.place(0);
            mine += g.total(0);
            for (int s = 0; s < P; s++) all += g.total(s);
            if (g.saw >= 0) looks++;
            if (g.putIn) back++;
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 다섯 100판" + (preset == 1 ? " (숨긴 큐브 둘)" : "") + ": 1등 " + first + "번, 평균 " + hundredths(places, 100) + "등, 점수 평균 "
            + hundredths(mine, 100) + "점 (자리 평균 " + hundredths(all, 100 * P) + "점), 칩이 없어 가져간 큐브 " + forced + "개"
            + (preset == 1 ? ", 숨긴 큐브를 본 판 " + looks + ", 다시 넣은 판 " + back : "");
    }

    public static void main(String[] args) {
        // ---- (1) runs ----
        int[] own = new int[PassAuction.HIGH + 2];
        java.util.Arrays.fill(own, -1);
        own[5] = own[6] = own[10] = 2;
        boolean example = PassAuction.score(own, 2, 3) == -12 && PassAuction.score(own, 1, 4) == 4;
        boolean gains = PassAuction.gain(own, 2, 11) == 0 && PassAuction.gain(own, 2, 9) == 1 && PassAuction.gain(own, 2, 4) == 1 && PassAuction.gain(own, 2, 7) == 0
            && PassAuction.gain(own, 2, 20) == -20 && PassAuction.gain(own, 1, 7) == -7;
        own[8] = 2;
        gains &= PassAuction.gain(own, 2, 7) == 8 && PassAuction.gain(own, 2, 9) == 10; // 7 joins 5 6 to 8: 8 stops counting. 9 joins 8 to 10: 10 stops counting
        for (int v = PassAuction.LOW; v <= PassAuction.HIGH; v++) own[v] = 4;
        ok(example && gains && PassAuction.score(own, 4, 0) == -3,
            "(1) 이어진 수는 0 에 가장 가까운 하나만 센다: -5 -6 -10 과 칩 3개는 -12점, -3 부터 -35 까지 다 가져도 -3점. 이어 가는 큐브는 값이 없고 두 묶음을 잇는 큐브는 점수를 올린다");
        boolean same = true;
        String places = "";
        PassAuction g = game(7, Game.NORMAL, Game.NORMAL, 0);
        while (!g.over) PlayCheck.turn(g);
        for (int s = 0; s < P; s++) {
            same &= g.total(s) == byHand(g, s);
            int p = 1;
            for (int o = 0; o < P; o++) if (byHand(g, o) > byHand(g, s)) p++;
            same &= g.place(s) == p;
            places += " " + g.total(s) + "점 " + g.place(s) + "등";
        }
        ok(same && g.taken == 32, "(1) 판에서: 큐브 서른둘이 다 나온 뒤 자리마다의 점수가 손으로 센 값과 같고 0 에 가까운 순으로 등수가 난다:" + places);

        // ---- (2) no chips: taking only ----
        g = game(2, -1, Game.NORMAL, 0);
        while (!myTurn(g)) PlayCheck.turn(g);
        PlayCheck.key(g, '#', 0);
        boolean passed = g.chips[0] == PassAuction.CHIPS - 1 && g.pot >= 1 && g.turn == 1;
        g.pot += g.chips[0]; // the person's chips onto the cube: none left
        g.chips[0] = 0;
        while (!myTurn(g) && !g.over) PlayCheck.turn(g);
        int cube = g.cube, pot = g.pot;
        PlayCheck.key(g, '#', 0);
        boolean deaf = myTurn(g) && g.cube == cube && g.pot == pot && g.time == 0;
        int beats = 0;
        while (g.cube == cube) {
            PlayCheck.turn(g);
            beats++;
        }
        boolean took = g.owner[cube] == 0 && g.chips[0] == pot && beats == PassAuction.FORCED_T;
        boolean bots = true;
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) {
            for (int seed = 1; seed <= 40; seed++) {
                PassAuction b = game(seed, lvl, lvl, 0);
                b.pot += b.chips[b.turn];
                b.chips[b.turn] = 0;
                bots &= b.wants(b.turn);
            }
        }
        ok(passed && deaf && took && bots, "(2) 칩이 0 이면 가져가기만: 칩이 있을 때의 # 은 칩 하나를 올리고 넘기지만, 칩이 없으면 # 이 듣지 않고 " + PassAuction.FORCED_T
            + "틱 뒤 큐브와 쌓인 칩 " + pot + "개를 가져간다. 칩이 없는 봇은 세 단계 모두 가져간다");

        // ---- (3) the taker starts the next cube, (5) the chips stay fifty-four ----
        int starts = 0, wrong = 0, lost = 0, ticks = 0;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, new int[] {Game.HARD, Game.EASY, Game.NORMAL, Game.HARD, Game.EASY, Game.NORMAL}, seed % 2);
            int was = g.phase;
            while (!g.over) {
                PlayCheck.turn(g);
                ticks++;
                if (chipsOut(g) != ALL) lost++;
                if (was == PassAuction.P_GOT && g.phase == PassAuction.P_TURN && g.lastBy >= 0) {
                    starts++;
                    if (g.turn != g.lastBy || g.pot != 0) wrong++;
                }
                was = g.phase;
            }
        }
        ok(starts >= 600 && wrong == 0, "(3) 가져간 사람부터: 스무 판에서 큐브가 새로 나온 " + starts + "번 모두 방금 가져간 자리의 차례로 시작하고 쌓인 칩은 0 이다");
        ok(lost == 0, "(5) 칩 총량 보존: 스무 판(절반은 숨긴 큐브 둘) " + ticks + "틱 내내 자리의 칩 + 큐브 위의 칩 + 숨긴 큐브를 보려고 낸 칩 = " + ALL);

        // ---- (4) the cube put away stays unknown to the end ----
        int rounds = 0, blind = 0, shown = 0;
        for (int seed = 1; seed <= 12; seed++) {
            int[] seats = {seed % 3 == 0 ? -1 : Game.HARD, Game.HARD, Game.NORMAL, Game.HARD, Game.EASY, Game.NORMAL};
            PassAuction a = game(seed, seats, 0), b = game(seed, seats, 0);
            while (a.phase == PassAuction.P_MODE) { // the person lets the first screen of 어려움 run out: the plain round is dealt then
                PlayCheck.turn(a);
                PlayCheck.turn(b);
            }
            b.hidden = a.hidden == 20 ? 21 : 20; // another cube is the one put away: nothing that comes out changes
            boolean eq = true;
            while (!a.over && !b.over) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                if (!a.over) eq &= painted(a).equals(painted(b));
            }
            eq &= a.over && b.over;
            for (int v = 0; v < a.owner.length; v++) eq &= a.owner[v] == b.owner[v];
            for (int s = 0; s < P; s++) eq &= a.chips[s] == b.chips[s];
            rounds++;
            if (eq) blind++;
            if (!painted(a).equals(painted(b))) shown++;
        }
        ok(blind == rounds && shown == rounds, "(4) 숨긴 큐브는 끝까지 비공개: 숨긴 큐브만 다른 값으로 바꾼 두 판 " + rounds + "쌍에서 봇의 모든 선택(큐브의 주인과 칩)과 틱마다의 화면이 글자와 칠까지 같고("
            + blind + "쌍), 끝난 화면에서만 다르다(" + shown + "쌍)");

        // ---- the variant: two hidden cubes ----
        g = game(3, -1, Game.HARD, 0);
        boolean asked = g.phase == PassAuction.P_MODE && game(3, -1, Game.NORMAL, 0).phase == PassAuction.P_TURN && game(3, Game.HARD, Game.HARD, 0).phase == PassAuction.P_TURN;
        PassAuction plain = game(3, -1, Game.HARD, 0);
        for (int t = 0; t < PassAuction.MODE_T; t++) PlayCheck.turn(plain);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean apart = g.hidden != g.hidden2 && g.hidden2 > 0;
        for (int i = 0; i < g.npile; i++) apart &= g.pile[i] != g.hidden && g.pile[i] != g.hidden2;
        ok(asked && g.variant && g.npile == 31 && apart && !plain.variant && plain.npile == 32 && plain.hidden2 == 0 && plain.phase == PassAuction.P_TURN,
            "    숨긴 큐브 둘은 어려움에서 고르는 손잡이다: 어려움의 첫 화면에서 6 과 5 로 고르면 큐브 서른하나가 나오고 둘이 숨는다. " + PassAuction.MODE_T + "틱을 넘기면 기본 판이고, 쉬움과 보통에는 그 화면이 없다");
        ok(PassAuction.winner(new int[] {0, 2, 2, 1, 0, 0}, 2) == 2 && PassAuction.winner(new int[] {0, 2, 2, 1, 0, 0}, 3) == 1 && PassAuction.winner(new int[] {1, 0, 0, 0, 0, 3}, 0) == 5
            && PassAuction.winner(new int[P], 4) == -1, "    숨긴 큐브 보기: 칩을 가장 많이 쓴 자리가 보고, 같으면 다음 차례에 가까운 자리가 본다. 모두 0 이면 아무도 못 본다");
        while (g.phase != PassAuction.P_BID) { // the person takes every cube that comes to it: it keeps its chips
            if (myTurn(g) && g.wait == 0) PlayCheck.key(g, '5', Game.FIRE);
            PlayCheck.turn(g);
        }
        int[] before = (int[]) g.chips.clone();
        boolean sealed = g.taken == PassAuction.BID_AFTER && g.table.sealed(1) && g.cube == 0;
        for (int i = 0; i < 3; i++) PlayCheck.key(g, '2', Game.UP);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean paid = g.phase == PassAuction.P_LOOK && g.saw == 0 && g.chips[0] == before[0] - 3 && g.spent == 3;
        for (int s = 1; s < P; s++) paid &= g.chips[s] == before[s] && g.wrote[s] < 3;
        int second = g.hidden2;
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean in = g.putIn && g.npile == 32;
        while (!g.over) {
            if (myTurn(g) && g.wait == 0) PlayCheck.key(g, '#', 0);
            PlayCheck.turn(g);
        }
        ok(sealed && paid && in && g.taken == 32 && g.owner[second] >= 0 && g.owner[g.hidden] < 0 && chipsOut(g) == ALL,
            "    판에서: 열일곱째 큐브 뒤에 모두 칩을 몰래 쓴다. 3개를 쓴 내가 혼자 보고 3개를 낸다(다른 자리의 칩은 그대로). 다시 넣은 큐브(-" + second + ")는 뒤에 나와 주인이 생기고 큐브는 서른둘이 된다");
        int kept = 0, unseen = 0, tried = 0;
        for (int seed = 1; seed <= 60 && tried < 8; seed++) {
            PassAuction a = game(seed, Game.NORMAL, Game.NORMAL, 1);
            while (!a.bidDone) PlayCheck.turn(a);
            int w = a.saw, y = -1;
            if (w < 1 || a.putIn) continue; // the look was sold to a seat other than the one the screen belongs to, and the cube stayed out
            for (int v = PassAuction.LOW; v <= PassAuction.HIGH && y < 0; v++) if (v != a.hidden2 && a.owner[v - 1] != w && a.owner[v + 1] != w) y = v;
            tried++;
            a = game(seed, Game.NORMAL, Game.NORMAL, 1);
            PassAuction b = game(seed, Game.NORMAL, Game.NORMAL, 1);
            b.hidden2 = y; // what the one who looked saw is another cube it would also leave out
            boolean eq = true;
            while (!a.over && !b.over) {
                PlayCheck.turn(a);
                PlayCheck.turn(b);
                if (!a.over) eq &= painted(a).equals(painted(b));
            }
            for (int v = 0; v < a.owner.length; v++) eq &= a.owner[v] == b.owner[v];
            for (int s = 0; s < P; s++) eq &= a.chips[s] == b.chips[s];
            if (eq && a.over && b.over && !b.putIn && a.taken == 31) kept++;
            if (!painted(a).equals(painted(b))) unseen++;
        }
        ok(tried == 8 && kept == tried && unseen == tried, "    본 사람만 안다: 한 봇이 보고 빼 둔 " + tried + "판에서 그 큐브를 다른 값으로 바꿔도 나머지 자리의 선택과 틱마다의 화면이 같고(" + kept
            + "판), 끝난 화면에서만 다르다(" + unseen + "판). 빼 둔 판은 큐브 서른하나로 끝난다");

        // ---- the bots ----
        String line = series(Game.HARD, Game.EASY, 0);
        ok(line.equals(series(Game.HARD, Game.EASY, 0)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY, 0));
        System.out.println("     " + series(Game.EASY, Game.EASY, 0));
        System.out.println("     " + series(Game.HARD, Game.NORMAL, 0));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL, 0));
        System.out.println("     " + series(Game.NORMAL, Game.HARD, 0));
        System.out.println("     " + series(Game.HARD, Game.HARD, 0));
        System.out.println("     " + series(Game.HARD, Game.EASY, 1));
        System.out.println("     " + series(Game.HARD, Game.HARD, 1));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 다섯 100판: 1등 91번, 평균 1.10등, 점수 평균 -17.58점 (자리 평균 -73.32점), 칩이 없어 가져간 큐브 243개";
}
