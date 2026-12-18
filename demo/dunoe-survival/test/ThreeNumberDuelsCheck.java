/*
 * 세 숫자 맞대결 (G61): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a promise does to what a bot plays, and 100 seeded rounds of bots whose outcome is pinned.
 * Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class ThreeNumberDuelsCheck {
    static int bad;
    static final int P = ThreeNumberDuels.P, CAP = 60000;
    static final int PICK = 0, ASKED = 1, CARD = 2, SHOW = 3, OVER = 4;
    static final int FULL = 0, FEW = 1, NO3 = 2;
    static final int K_PLAY = ThreeNumberDuels.K_PLAY, K_TURNS = ThreeNumberDuels.K_TURNS, K_GIVE = ThreeNumberDuels.K_GIVE;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A round with the person (or a bot of level {@code me}) at seat 0; {@code talk}: which seats make and take offers (null = all, "" = none). */
    static ThreeNumberDuels game(long seed, int me, int others, String talk) {
        ThreeNumberDuels g = new ThreeNumberDuels();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) {
            b[i] = i == 0 ? me : others;
            g.mute[i] = talk != null && talk.indexOf((char) ('0' + i)) < 0;
        }
        g.start(seed, b);
        return g;
    }

    static void work(ThreeNumberDuels g) {
        for (int n = 0; g.busy && n < CAP; n++) PlayCheck.turn(g);
    }

    /**
     * Loop turns until the person has to pick (PICK), is challenged (ASKED), has to play (CARD), two cards are open
     * (SHOW) or the round is over (OVER). On the way an offer to the person is turned down, and so is a challenge that
     * is not waited for. False if it never came (a cap, so that a broken rule is a FAIL and not a hang).
     */
    static boolean until(ThreeNumberDuels g, int what) {
        for (int n = 0; n < CAP; n++) {
            if (g.over) return what == OVER;
            if (!g.busy) {
                if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
                boolean asked = g.phase == ThreeNumberDuels.P_ANSWER && g.opp == 0;
                if (what == PICK && g.phase == ThreeNumberDuels.P_PICK && g.cur == 0) return true;
                if (what == ASKED && asked) return true;
                if (what == CARD && g.phase == ThreeNumberDuels.P_CARD && (g.cur == 0 || g.opp == 0)) return true;
                if (what == SHOW && g.phase == ThreeNumberDuels.P_SHOW) return true;
                if (asked && what != ASKED) PlayCheck.key(g, '#', 0);
            }
            PlayCheck.turn(g);
        }
        return false;
    }

    static int total(ThreeNumberDuels g) {
        int n = 0;
        for (int s = 0; s < P; s++) n += g.left[s];
        return n;
    }

    /**
     * At the person's pick: it challenges a seat that holds {@code theirs}, that seat's card is made {@code theirs}
     * behind its back, the person plays {@code mine}, and the cards are opened. What changed:
     * {the seat, my wins, its wins, my cards of mine, its cards of theirs, my count, its count, all cards, who won}; null if it could not be done.
     */
    static int[] duel(ThreeNumberDuels g, int mine, int theirs) {
        for (int tries = 0; tries < 2 && g.hand[0][mine] > 0; tries++) {
            int x = -1;
            for (int o = P - 1; o > 0; o--) if (g.can(0, o) && g.hand[o][theirs] > 0) x = o;
            if (x < 0) return null;
            g.pick(x);
            work(g);
            if (g.phase != ThreeNumberDuels.P_CARD) continue; // turned down: the next seat has to take it
            if (g.opp != x || g.cardOpp == 0 || g.cardCur != 0) return null; // the bot's card is down before the person's
            g.cardOpp = theirs;
            int[] was = {x, g.wins[0], g.wins[x], g.hand[0][mine], g.hand[x][theirs], g.left[0], g.left[x], total(g), 0};
            g.play(mine);
            if (!until(g, SHOW)) return null;
            return new int[] {x, g.wins[0] - was[1], g.wins[x] - was[2], g.hand[0][mine] - was[3], g.hand[x][theirs] - was[4], g.left[0] - was[5], g.left[x] - was[6],
                total(g) - was[7], g.won};
        }
        return null;
    }

    static String list(int[] a) {
        String s = "";
        for (int i = 1; i < a.length; i++) s += (i > 1 ? " " : "") + a[i];
        return s;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(ThreeNumberDuels g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The round's promises and where they left everyone, as text. */
    static String print(ThreeNumberDuels g) {
        StringBuffer s = new StringBuffer();
        for (int p = 0; p < g.pact.np; p++) s.append(g.pact.from[p]).append('>').append(g.pact.to[p]).append(':').append(g.pact.offer[p]).append('=').append(g.pact.state[p]).append(' ');
        for (int i = 0; i < P; i++) s.append(g.wins[i]).append('/').append(g.left[i]).append('/').append(g.pact.kept[i]).append('/').append(g.pact.broke[i]).append(' ');
        return s.toString();
    }

    /**
     * The person and seat 3 alone may talk. The person asks 「한 번씩 져 줘요」, plays its 1 against seat 3 (which wins
     * with a 2), and the two meet again: what seat 3 plays then, by its temperament. Before that its hand is left as
     * it is (FULL: six cards or more), or made one each of 1 2 3 (FEW), or a 1 and a 2 (NO3). Returns {its card at the first meeting, at the second, the promise's state,
     * kept[0], kept[3], broke[3], trust[0][3], trust[3][0], who won the second, whether it would keep}; null if it never came to that.
     */
    static int[] inTurn(long seed, int temper, int hand) {
        ThreeNumberDuels g = game(seed, -1, Game.NORMAL, "03");
        if (!until(g, PICK)) return null;
        g.pact.temper[3] = temper;
        if (g.pact.ask(0, 3, Pact.offer(K_TURNS, 0, 0)) != Pact.YES) return null;
        int p = g.pact.last;
        g.pick(3);
        work(g);
        if (g.phase != ThreeNumberDuels.P_CARD || g.opp != 3) return null;
        int firstCard = g.cardOpp;
        g.play(1);
        if (!until(g, SHOW) || g.stage[p] != 1 || g.pact.state[p] != Pact.LIVE) return null;
        if (hand == FULL && g.left[3] < 6) return null;
        if (hand != FULL) {
            g.hand[3][1] = g.hand[3][2] = 1;
            g.hand[3][3] = hand == FEW ? 1 : 0;
            g.left[3] = hand == FEW ? 3 : 2;
        }
        for (int n = 0; n < CAP && !g.over; n++) { // on to the next time the two meet, whoever challenges
            if (!g.busy) {
                if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
                boolean card = g.phase == ThreeNumberDuels.P_CARD && (g.cur == 0 || g.opp == 0);
                if (card && (g.cur == 3 || g.opp == 3)) {
                    int second = g.cur == 3 ? g.cardCur : g.cardOpp, would = g.pact.keeps(p, 3) ? 1 : 0;
                    g.play(2);
                    if (!until(g, SHOW)) return null;
                    return new int[] {firstCard, second, g.pact.state[p], g.pact.kept[0], g.pact.kept[3], g.pact.broke[3], g.pact.trust[0][3], g.pact.trust[3][0], g.won, would};
                }
                if (card) g.play(g.defaultCard());
                else if (g.phase == ThreeNumberDuels.P_ANSWER && g.opp == 0) PlayCheck.key(g, '5', Game.FIRE);
                else if (g.phase == ThreeNumberDuels.P_PICK && g.cur == 0) g.pick(g.can(0, 3) ? 3 : g.cs);
            }
            PlayCheck.turn(g);
        }
        return null;
    }

    /**
     * The person asks seat 3 「다음 차례에 나를 골라 줘요」. Returns {the promise's state, whom seat 3 challenged on its
     * next turn, kept[3], broke[3], trust[0][3]}; null if it never came to that. {@code roll} >= 0: the promise's number
     * is set to it (a 변덕형 seat goes back on a promise whose number is under 40).
     */
    static int[] pickMe(long seed, int temper, int roll) {
        ThreeNumberDuels g = game(seed, -1, Game.NORMAL, "03");
        if (!until(g, PICK)) return null;
        g.pact.temper[3] = temper;
        if (roll >= 0) g.pact.trust[3][0] = 1; // so that it says yes whatever its number
        if (g.pact.ask(0, 3, Pact.offer(K_PLAY, 0, 0)) != Pact.YES) return null;
        int p = g.pact.last;
        if (roll >= 0) g.pact.roll[p] = roll;
        int other = -1;
        for (int o = 1; o < P; o++) if (o != 3 && g.can(0, o) && other < 0) other = o;
        g.pick(other); // the person's own turn goes to somebody else
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy) {
                if (g.pact.ui == Pact.U_IN) PlayCheck.key(g, '#', 0);
                if (g.cur == 3 && g.phase == ThreeNumberDuels.P_ANSWER && g.opp == 0) PlayCheck.key(g, '5', Game.FIRE); // it came: taken
                if (g.pact.state[p] != Pact.LIVE) return new int[] {g.pact.state[p], g.cur == 3 ? g.opp : -9, g.pact.kept[3], g.pact.broke[3], g.pact.trust[0][3]};
                if (g.phase == ThreeNumberDuels.P_CARD && (g.cur == 0 || g.opp == 0)) g.play(g.defaultCard());
                else if (g.phase == ThreeNumberDuels.P_ANSWER && g.opp == 0) PlayCheck.key(g, '#', 0);
                else if (g.phase == ThreeNumberDuels.P_PICK && g.cur == 0) g.pick(other);
            }
            PlayCheck.turn(g);
        }
        return null;
    }

    static int[] stats = new int[12];

    /** 100 seeded rounds of bots: seat 0 at {@code me}, the rest at {@code others}; {@code talk} as in game(). Fills stats. */
    static String series(int me, int others, String talk) {
        int first = 0, places = 0, won = 0, mine = 0, holding = 0, none = 0, made = 0, broken = 0, duels = 0, refusals = 0, most = 0, odd = 0, wrong = 0, hung = 0;
        for (int seed = 1; seed <= 100; seed++) {
            ThreeNumberDuels g = game(seed, me, others, talk);
            int n = 0;
            while (!g.over && n++ < CAP) PlayCheck.turn(g);
            if (!g.over) hung++;
            if (g.place(0) == 1) first++;
            places += g.place(0);
            won += g.score();
            if (g.left[0] > 0) mine++;
            int here = 0, cards = 0, hands = 0;
            for (int s = 0; s < P; s++) {
                if (g.left[s] > 0) here++;
                cards += g.left[s];
                for (int v = 1; v <= 3; v++) hands += g.hand[s][v];
                if (g.left[s] > 0 && (g.result(s) != 0 || g.tally[s] != 0)) wrong++;
                if (g.left[s] == 0 && g.result(s) != g.wins[s]) wrong++;
            }
            holding += here;
            if (here == 0) none++;
            if (cards % 2 == 1 && cards == hands && cards + 2 * g.duels == 81) odd++;
            for (int p = 0; p < g.pact.np; p++) {
                if (g.pact.state[p] == Pact.KEPT || g.pact.state[p] == Pact.BROKEN) made++;
                if (g.pact.state[p] == Pact.BROKEN) broken++;
                if (g.pact.state[p] == Pact.LIVE) wrong++;
            }
            duels += g.duels;
            refusals += g.refusals;
            most = Math.max(most, g.mostRefused);
        }
        stats = new int[] {first, places, won, mine, holding, none, made, broken, duels, refusals, most, odd, wrong, hung};
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여덟 100판: 1등 " + first + "번, 평균 " + places / 100 + "." + places % 100 / 10 + places % 10 + "등, 평균 "
            + won / 100 + "." + won % 100 / 10 + won % 10 + "승, 카드를 남긴 판 " + mine + "번 (판마다 남긴 자리 평균 " + holding / 100 + "." + holding % 100 / 10 + holding % 10 + "), 맞대결 " + duels
            + "번, 거절 " + refusals + "번, 약속 " + made + "건 가운데 깨진 것 " + broken + "건";
    }

    public static void main(String[] args) {
        // ---- (1) a card left is no wins at all ----
        ThreeNumberDuels g = game(4, Game.EASY, Game.EASY, "");
        ok(until(g, OVER), "    봇끼리 한 판이 끝난다");
        int[] wins = {5, 5, 4, 6, 2, 2, 0, 3, 4}, left = {0, 0, 0, 1, 0, 0, 0, 2, 0};
        System.arraycopy(wins, 0, g.wins, 0, P);
        System.arraycopy(left, 0, g.left, 0, P);
        String places = "", results = "";
        for (int s = 0; s < P; s++) {
            places += g.place(s);
            results += g.result(s);
        }
        ok(results.equals("554022004") && places.equals("113755773") && g.note(3).startsWith("남김 0승") && g.note(0).startsWith("5승"),
            "(1) 남기면 0승: 6승을 하고 한 장을 남긴 자리와 3승을 하고 두 장을 남긴 자리는 0승이고, 순위는 그 승수 순이다 (승수 " + results + ", 등수 " + places + ")");
        String end = "";
        for (int keep = 1; keep >= 0; keep--) { // the last duel of a round, by hand: I hold a 3 (and, the first time, a 2 as well), the rabbit one 1, nobody else a card
            g = game(7, -1, Game.NORMAL, "");
            boolean there = until(g, PICK);
            for (int s = 0; s < P; s++) {
                for (int v = 1; v <= 3; v++) g.hand[s][v] = s == 0 && (v == 3 || v == 2 && keep == 1) || s == 2 && v == 1 ? 1 : 0;
                g.left[s] = s == 0 ? 1 + keep : s == 2 ? 1 : 0;
            }
            for (int s = 0; s < P; s++) g.wins[s] = s == 4 ? 2 : 0;
            g.pick(2);
            work(g);
            there &= g.phase == ThreeNumberDuels.P_CARD && g.opp == 2; // the only seat with a card: it cannot turn the challenge down
            g.play(3);
            there &= until(g, OVER);
            end += (there ? "" : "?") + g.wins[0] + "승 " + g.left[0] + "장 → " + g.score() + "승 " + g.place(0) + "등 「" + g.table.said(0) + "」" + (keep == 1 ? ", " : "");
        }
        ok(end.equals("1승 1장 → 0승 2등 「남김0승」, 1승 0장 → 1승 2등 「1승0장」"), "(1) 판에서: 마지막 맞대결을 이기고도 한 장이 남으면 0승이고, 다 냈으면 이긴 그대로다 (" + end + ")");

        // ---- (2) eighty-one cards ----
        g = game(1, Game.NORMAL, Game.NORMAL, null);
        boolean nine = total(g) == 81;
        for (int s = 0; s < P; s++) nine &= g.hand[s][1] == 3 && g.hand[s][2] == 3 && g.hand[s][3] == 3 && g.left[s] == 9;
        ok(nine, "(2) 아홉 자리가 1 2 3 을 석 장씩, 모두 81장을 들고 시작한다");

        // ---- (3) the cards played are gone, the higher number wins ----
        g = game(11, -1, Game.NORMAL, "");
        boolean came = until(g, PICK);
        int[] a = came ? duel(g, 3, 2) : null;
        came = came && until(g, PICK);
        int[] b = came ? duel(g, 1, 2) : null;
        came = came && until(g, PICK);
        int[] c = came ? duel(g, 2, 2) : null;
        ok(a != null && b != null && c != null && list(a).equals("1 0 -1 -1 -1 -1 -2 0") && list(b).equals("0 1 -1 -1 -1 -1 -2 " + b[0]) && list(c).equals("0 0 -1 -1 -1 -1 -2 -1"),
            "(3) 낸 카드는 사라지고 큰 수가 1승이다: 3 대 2 는 내가 1승, 1 대 2 는 상대가 1승, 2 대 2 는 아무도 못 얻는다. 세 번 모두 두 사람의 그 카드가 한 장씩, 판의 카드가 두 장씩 준다"
                + (a == null || b == null || c == null ? " — 맞대결을 못 했다" : " (내 승, 상대 승, 내 카드, 상대 카드, 내 장수, 상대 장수, 모든 카드, 이긴 자리: " + list(a) + " / " + list(b) + " / " + list(c) + ")"));
        ok(c != null && g.seen[0][3] == 1 && g.seen[0][1] == 1 && g.seen[0][2] == 1 && g.table.said(0).equals("1승6장"), "    낸 카드는 모두가 본다: 내가 낸 1 2 3 한 장씩이 기록에 남고 자리 띠는 「" + g.table.said(0) + "」");

        // ---- a challenge may be turned down once a turn ----
        int turned = 0, forced = 0, again = 0;
        for (int seed = 1; seed <= 400; seed++) {
            g = game(seed, -1, Game.EASY, "");
            if (!until(g, PICK)) continue;
            int x = g.cs;
            g.pick(x);
            work(g);
            if (g.phase != ThreeNumberDuels.P_PICK || g.refused != x) continue;
            turned++;
            g.pick(x); // not the seat that turned it down
            if (g.phase != ThreeNumberDuels.P_PICK || g.opp >= 0 || g.cs == x) again++;
            int y = g.cs;
            g.pick(y);
            work(g);
            if (g.phase == ThreeNumberDuels.P_CARD && g.opp == y && g.refusedNow == 1) forced++;
        }
        ok(turned >= 20 && forced == turned && again == 0, "    거절은 한 차례에 한 번: 400 시드 가운데 내가 고른 쉬움 봇이 거절한 " + turned + "판 모두, 거절한 자리는 다시 못 고르고 다음에 고른 자리는 바로 카드를 낸다 ("
            + forced + "판)");
        boolean mine = false;
        for (int seed = 1; seed <= 40 && !mine; seed++) {
            g = game(seed, -1, Game.NORMAL, "");
            if (!until(g, ASKED)) continue;
            int challenger = g.cur;
            PlayCheck.key(g, '#', 0);
            work(g);
            mine = g.cur == challenger && g.refused == 0 && g.opp > 0 && g.phase == ThreeNumberDuels.P_SEALED;
        }
        ok(mine, "    나를 고른 봇을 # 으로 거절하면 그 봇은 다른 자리를 고르고 그 자리는 바로 받는다");

        // ---- (4) promises: what they do to what a bot plays, and the record of them ----
        int[] kept = inTurn(21, Pact.LOYAL, FEW), broke = inTurn(21, Pact.CALC, FEW), early = inTurn(21, Pact.CALC, FULL), poor = inTurn(21, Pact.CALC, NO3);
        ok(kept != null && list(kept).equals("1 3 1 1 0 1 1 0 1") && kept[0] == 2,
            "(4) 한 번씩 져 주기, 지키는 봇(의리형): 내가 1 을 낸 판에 2 로 이기고, 다시 만난 판에 1 을 내서 내가 이긴다. 약속은 지킨 것으로 남고 둘 다 지킨 수 1, 서로의 믿음 +1"
                + (kept == null ? " — 거기까지 못 갔다" : " (첫 판 카드 " + kept[0] + ", 다시 만난 판 카드 " + kept[1] + ")"));
        ok(broke != null && list(broke).equals("3 4 1 0 1 -2 1 3 0") && broke[0] == 2,
            "(4) 깨기로 한 봇은 약속과 반대로 간다(계산형, 1 2 3 한 장씩 남은 때): 같은 시드와 같은 키인데 다시 만난 판에 1 대신 가장 큰 3 을 내서 내 2 를 이긴다. 약속은 깨진 것으로 남고 깬 수 1, 내 믿음 -2"
                + (broke == null ? " — 거기까지 못 갔다" : " (다시 만난 판 카드 " + broke[1] + ")"));
        ok(early != null && early[1] == 1 && early[2] == Pact.KEPT && early[9] == 1 && poor != null && poor[1] == 1 && poor[2] == Pact.KEPT && poor[9] == 1,
            "    같은 계산형도 카드가 여섯 장 넘게 남았거나(믿음이 아직 값지다) 3 이 없으면(깨서 얻을 것이 없다) 1 을 낸다: 지키는 이득이 깨는 이득 이상일 때만 지킨다");
        int[] came3 = pickMe(31, Pact.LOYAL, -1), went = pickMe(31, Pact.FICKLE, 4), stayed = pickMe(31, Pact.FICKLE, 77);
        ok(came3 != null && list(came3).equals("0 1 0 1") && came3[0] == Pact.KEPT, "(4) 나를 골라 줘요, 지키는 봇(의리형): 제 차례에 나를 고르고, 내가 받으면 지킨 것으로 남는다 (지킨 수 1, 내 믿음 +1)"
            + (came3 == null ? " — 거기까지 못 갔다" : ""));
        ok(went != null && went[0] == Pact.BROKEN && went[1] > 0 && went[3] == 1 && went[4] == -2 && stayed != null && stayed[0] == Pact.KEPT && stayed[1] == 0,
            "(4) 깨기로 한 봇은 다른 자리를 고른다(변덕형, 약속의 수 4): 같은 시드인데 제 차례에 내가 아닌 자리를 고르고 깬 수 1, 내 믿음 -2. 약속의 수가 77 이면 나를 고른다"
                + (went == null || stayed == null ? " — 거기까지 못 갔다" : " (고른 자리 " + went[1] + " / " + stayed[1] + ")"));
        g = game(41, -1, Game.NORMAL, "03");
        came = until(g, PICK);
        g.pact.temper[3] = Pact.LOYAL;
        int[] was = {g.hand[0][3], g.hand[3][3], g.left[0], g.left[3], total(g)};
        boolean gave = came && g.pact.ask(0, 3, Pact.offer(K_GIVE, 3, 0)) == Pact.YES && g.hand[0][3] == was[0] - 1 && g.hand[3][3] == was[1] + 1 && g.left[0] == was[2] - 1
            && g.left[3] == was[3] + 1 && total(g) == was[4] && g.seen[0][3] == 0 && g.pact.trust[3][0] == 1 && g.pact.state[g.pact.last] == Pact.KEPT
            && g.table.said(0).equals(g.wins[0] + "승" + g.left[0] + "장") && g.table.rumour(g.table.rumours() - 1).equals("내가 고양이에게 카드를 줬어요");
        for (int s = 1; s < P; s++) if (s != 3) g.left[s] = 0; // nobody else holds a card, and the fox has played all of its: a card given to it now could never be played
        g.left[3] = 0;
        g.left[0] = 1;
        g.pact.trust[3][0] = Pact.TRUST_MAX;
        boolean dead = g.gain(3, 0, false, Pact.offer(K_GIVE, 1, 0), true) <= -9 && g.pact.ask(0, 3, Pact.offer(K_GIVE, 1, 0)) == Pact.NO && g.left[0] == 1;
        ok(gave && dead, "(4) 카드 한 장 줄게요: 준 카드는 바로 넘어가고(내 3 은 두 장, 받은 자리는 한 장 더, 판의 카드 수는 그대로) 받은 자리의 믿음이 +1. 낼 길이 없는 카드는 믿음이 가장 높아도 안 받는다");
        // The first run is played by a rule (말 걸기 on every turn of the person's, each seat and each offer in turn); the
        // second is given nothing but the keys of the first, tick for tick.
        String first = "", second = "";
        int spoke = 0, nkeys = 0;
        int[] at = new int[4000], key = new int[4000];
        for (int run = 0; run < 2; run++) {
            g = game(55, -1, Game.NORMAL, null);
            int next = 0, step = 0, turns = 0;
            for (int n = 0; n < CAP && !g.over; n++) {
                if (!g.busy && run == 0 && nkeys < at.length - 1) {
                    int k = 0;
                    boolean myPick = g.phase == ThreeNumberDuels.P_PICK && g.cur == 0;
                    if (!myPick) step = 0;
                    if (g.pact.ui == Pact.U_IN) k = n % 2 == 0 ? '5' : '#';
                    else if (g.pact.ui == Pact.U_SAY) k = 0;
                    else if (myPick && step == 0) k = '*';
                    else if (myPick && step == 1) k = g.pact.ui == Pact.U_SEAT && turns % 3 > 0 ? '6' : '5';
                    else if (myPick && step == 2) k = g.pact.ui == Pact.U_OFFER && turns % 2 > 0 ? '8' : '5';
                    else if (myPick) k = '5';
                    else if (g.phase == ThreeNumberDuels.P_ANSWER && g.opp == 0) k = n % 3 == 0 ? '#' : '5';
                    else if (g.phase == ThreeNumberDuels.P_CARD && (g.cur == 0 || g.opp == 0)) k = '1' + n % 3;
                    if (k != 0) {
                        if (myPick && g.pact.ui != Pact.U_IN) step++;
                        if (myPick && step == 1) turns++;
                        at[nkeys] = n;
                        key[nkeys++] = k;
                    }
                }
                while (next < nkeys && at[next] == n) {
                    int k = key[next++];
                    PlayCheck.key(g, k, k == '5' ? Game.FIRE : k == '4' ? Game.LEFT : k == '6' ? Game.RIGHT : k == '2' ? Game.UP : k == '8' ? Game.DOWN : 0);
                }
                PlayCheck.turn(g);
            }
            if (run == 0) first = print(g);
            else second = print(g);
            if (run == 0) for (int p = 0; p < g.pact.np; p++) if (g.pact.from[p] == 0) spoke++;
        }
        ok(first.equals(second) && spoke >= 3, "(4) 같은 시드와 같은 키면 약속의 결과가 같다: 내 차례마다 말을 건 판(내가 건 약속 " + spoke + "건, 키 " + nkeys
            + "개)을 그 키만 같은 틱에 다시 넣어 약속마다의 끝과 자리마다의 승수, 장수, 지킨 수, 깬 수가 같다");

        // ---- what is hidden: the card that is down, and a hand ----
        ThreeNumberDuels x = game(13, -1, Game.NORMAL, ""), y = game(13, -1, Game.NORMAL, "");
        boolean down = until(x, PICK) && until(y, PICK);
        int seat = x.cs;
        x.pick(seat);
        y.pick(seat);
        work(x);
        work(y);
        if (x.phase != ThreeNumberDuels.P_CARD) { // turned down: the next seat takes it
            seat = x.cs;
            x.pick(seat);
            y.pick(seat);
            work(x);
            work(y);
        }
        boolean before = x.phase == ThreeNumberDuels.P_CARD && x.cardOpp > 0 && x.cardCur == 0; // its card is down while the person has not played
        int other = 0;
        for (int v = 1; v <= 3; v++) if (v != x.cardOpp && x.hand[seat][v] > 0) other = v;
        y.cardOpp = other; // another card, behind everyone's back
        boolean same = other > 0 && painted(x).equals(painted(y));
        x.play(1);
        y.play(1);
        int shut = 0;
        while (x.phase == ThreeNumberDuels.P_SEALED && shut < 100) {
            same &= painted(x).equals(painted(y));
            PlayCheck.turn(x);
            PlayCheck.turn(y);
            shut++;
        }
        boolean opened = x.phase == ThreeNumberDuels.P_SHOW && !painted(x).equals(painted(y));
        ok(down && before && same && opened && shut == ThreeNumberDuels.SEAL_ME_T, "    엎어 낸 카드는 숨은 값이다: 봇은 내가 내기 전에 제 카드를 내 두고, 그 카드를 몰래 다른 수(" + x.cardOpp + " → " + other + ")로 바꿔도 고르는 화면과 엎어 둔 "
            + shut + "틱의 화면이 글자와 칠까지 같다. 열리면 달라진다");
        int hands = 0, sameBots = 0, sameScreens = 0;
        for (int seed = 1; seed <= 30; seed++) {
            x = game(seed, -1, Game.NORMAL, null);
            y = game(seed, -1, Game.NORMAL, null);
            boolean there = true;
            for (int k = 0; k < 2 && there; k++) { // the person's second turn: some cards have been seen by then
                there = until(x, PICK) && until(y, PICK);
                if (k == 0 && there) {
                    x.pick(x.cs);
                    y.pick(y.cs);
                }
            }
            int h = -1;
            for (int s = 1; s < P && there; s++) if (x.hand[s][1] > 0 && x.left[s] > 1 && h < 0) h = s;
            if (!there || h < 0) continue;
            hands++;
            y.hand[h][1]--; // seat h holds a 3 where it held a 1: as many cards, and nobody saw
            y.hand[h][3]++;
            if (painted(x).equals(painted(y))) sameScreens++;
            boolean eq = true;
            for (int s = 1; s < P; s++) {
                if (s == h || x.left[s] == 0) continue;
                for (int v = 1; v <= 3; v++) eq &= x.worth(h, v) == y.worth(h, v);
                eq &= x.value(s, h) == y.value(s, h) && x.bestWorth(s, h) == y.bestWorth(s, h);
                for (int kind = 0; kind < 3; kind++) {
                    int o = Pact.offer(kind == 0 ? K_PLAY : kind == 1 ? K_TURNS : K_GIVE, kind == 2 ? 1 : 0, 0);
                    for (int w = 0; w < 4; w++) eq &= x.gain(s, h, w < 2, o, w % 2 == 0) == y.gain(s, h, w < 2, o, w % 2 == 0);
                }
                eq &= x.card(s, h) == y.card(s, h) && x.takes(s, h) == y.takes(s, h);
            }
            if (eq) sameBots++;
        }
        ok(hands >= 20 && sameBots == hands && sameScreens == hands, "    남의 손은 숨은 값이다: 한 자리의 1 한 장을 몰래 3 으로 바꾼 " + hands + "판 모두, 다른 일곱 봇이 그 자리를 두고 하는 셈(카드 값어치, 고를 값, 약속의 이득, 낼 카드, 받을지)이 같고 화면도 글자와 칠까지 같다"
            + " — 봇의 판단 입력과 그리기 상태에 숨은 값이 없다 (낸 카드와 장수만 읽는다)");

        // ---- the bots ----
        String line = series(Game.HARD, Game.EASY, null);
        int[] t = stats;
        ok(line.equals(series(Game.HARD, Game.EASY, null)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        int odd = t[11], none = t[5], wrong = t[12], hung = t[13], most = t[10];
        int[][] mix = {{Game.NORMAL, Game.EASY}, {Game.EASY, Game.EASY}, {Game.NORMAL, Game.NORMAL}, {Game.HARD, Game.NORMAL}, {Game.EASY, Game.HARD}, {Game.HARD, Game.HARD}};
        String[] more = new String[mix.length];
        for (int i = 0; i < mix.length; i++) {
            more[i] = series(mix[i][0], mix[i][1], null);
            odd += stats[11];
            none += stats[5];
            wrong += stats[12];
            hung += stats[13];
            most = Math.max(most, stats[10]);
        }
        ok(odd == 700 && none == 0 && hung == 0, "(2) 81장이라 적어도 한 명은 남긴다: 봇 700판 모두 끝난 판의 카드가 홀수 장이고(81 빼기 맞대결 수의 두 배, 손의 합과 같다) 아무도 안 남긴 판 " + none + "번");
        ok(wrong == 0 && most == 1, "(1) 봇 700판: 카드를 남긴 자리는 모두 0승이고 다 낸 자리는 이긴 그대로다. 끝난 판에 서 있는 약속은 없고, 한 차례에 거절은 많아야 " + most + "번이다");
        for (int i = 0; i < more.length; i++) System.out.println("     " + more[i]);

        // ---- with promises and without ----
        series(Game.NORMAL, Game.NORMAL, null);
        int[] with = stats;
        series(Game.NORMAL, Game.NORMAL, "12345678");
        int[] without = stats;
        int d = without[1] - with[1];
        System.out.println("     약속 있음 대 없음 (보통 아홉, 같은 100 시드, 0번 자리만 약속을 쓰거나 안 쓴다): 쓰면 1등 " + with[0] + "번, 평균 " + with[1] / 100 + "." + with[1] % 100 / 10 + with[1] % 10 + "등, 평균 "
            + with[2] / 100 + "." + with[2] % 100 / 10 + with[2] % 10 + "승 / 안 쓰면 1등 " + without[0] + "번, 평균 " + without[1] / 100 + "." + without[1] % 100 / 10 + without[1] % 10 + "등, 평균 "
            + without[2] / 100 + "." + without[2] % 100 / 10 + without[2] % 10 + "승 → 1등 " + (with[0] - without[0] >= 0 ? "+" : "") + (with[0] - without[0]) + "번, 등수 "
            + (d >= 0 ? "" : "-") + Math.abs(d) / 100 + "." + Math.abs(d) % 100 / 10 + Math.abs(d) % 10 + "등 " + (d >= 0 ? "앞선다" : "뒤진다"));
        series(Game.NORMAL, Game.NORMAL, "");
        System.out.println("     아무도 약속을 안 쓰는 같은 100판에서는 0번 자리가 1등 " + stats[0] + "번, 평균 " + stats[1] / 100 + "." + stats[1] % 100 / 10 + stats[1] % 10 + "등, 평균 "
            + stats[2] / 100 + "." + stats[2] % 100 / 10 + stats[2] % 10 + "승 (약속 " + stats[6] + "건)");
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 여덟 100판: 1등 34번, 평균 3.06등, 평균 3.97승, 카드를 남긴 판 5번 (판마다 남긴 자리 평균 1.00), 맞대결 3989번, 거절 348번, 약속 1000건 가운데 깨진 것 299건";
}
