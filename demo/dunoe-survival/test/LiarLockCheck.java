/*
 * 거짓말 자물쇠 (G58): the rules the plan lists, checked on the game itself, what a bot and the screen can and
 * cannot know, the clocks, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Graphics;

public class LiarLockCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** {@code me}, {@code rival}: a bot's level, or -1 for a seat the check plays by hand. */
    static LiarLock game(long seed, int me, int rival) {
        LiarLock g = new LiarLock();
        g.start(seed, new int[] {me, rival});
        return g;
    }

    static void job(LiarLock g) {
        while (g.busy) PlayCheck.turn(g);
    }

    /** The first answer on offer that is a lie for code {@code c} (and for {@code c2}). */
    static int lieFor(LiarLock g, int c, int c2) {
        for (int i = 0; i < g.nch; i++) if (g.choice[i] != LiarLock.value(g.q, c) && g.choice[i] != LiarLock.value(g.q, c2)) return g.choice[i];
        return -1;
    }

    /** Seat 0 by a careful hand: its code as the seed drew it, a lie whenever it is asked, on until it has the turn or the round is over. */
    static void toMyTurn(LiarLock g) {
        while (!g.over) {
            if (g.busy) PlayCheck.turn(g);
            else if (g.phase == LiarLock.P_SET) g.setCode();
            else if (g.phase == LiarLock.P_ASK && g.asker == 0) return;
            else if (g.phase == LiarLock.P_ANSWER && g.asker == 1) g.answer(lieFor(g, g.code[0], g.code[0]));
            else PlayCheck.turn(g);
        }
    }

    /** On until the hand at seat 0 is asked something, or the round is over. */
    static void toMyAnswer(LiarLock g) {
        while (!g.over && (g.busy || g.phase != LiarLock.P_ANSWER || g.asker != 1)) {
            if (!g.busy && g.phase == LiarLock.P_SET) g.setCode();
            else if (!g.busy && g.phase == LiarLock.P_ASK && g.asker == 0) g.askDefault();
            else PlayCheck.turn(g);
        }
    }

    /** What side {@code s} can still take the other's code to be, as a set. */
    static boolean[] set(LiarLock g, int s) {
        boolean[] in = new boolean[LiarLock.CODES];
        for (int i = 0; i < g.left[s]; i++) in[g.whole[s] ? i : g.cands[s][i]] = true;
        return in;
    }

    /** Whether the game's counts for side {@code s} are those of its candidates, question by question and value by value. */
    static boolean counted(LiarLock g, int s) {
        int[][] h = new int[LiarLock.QN][LiarLock.MOST];
        boolean[] in = set(g, s);
        int n = 0;
        for (int c = 0; c < LiarLock.CODES; c++) {
            if (!in[c]) continue;
            n++;
            for (int qi = 0; qi < LiarLock.QN; qi++) h[qi][LiarLock.value(qi, c)]++;
        }
        boolean same = n == g.left[s];
        for (int qi = 0; qi < LiarLock.QN; qi++) for (int v = 0; v < LiarLock.MOST; v++) same &= h[qi][v] == g.hist[s][qi][v];
        return same;
    }

    static String painted(LiarLock g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    static int[] tally = new int[8];

    static String series(int me, int rival) {
        int win = 0, draw = 0, hit = 0, caught = 0, miss = 0;
        long mine = 0, its = 0;
        for (int seed = 1; seed <= 100; seed++) {
            LiarLock g = game(seed, me, rival);
            int was = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                if (!g.busy && g.phase == LiarLock.P_SHOW && g.turn != was) {
                    was = g.turn;
                    if (g.ev == LiarLock.E_CAUGHT) caught++;
                    if (g.ev == LiarLock.E_MISS) miss++;
                }
            }
            if (g.place(0) == 1 && g.place(1) == 2) win++;
            if (g.place(0) == 1 && g.place(1) == 1) draw++;
            if (g.winner >= 0) hit++;
            mine += g.left[0];
            its += g.left[1];
        }
        tally[0] = hit;
        return Hub.LEVELS[me] + " 대 " + Hub.LEVELS[rival] + " 100판: " + win + "승 " + draw + "무 " + (100 - win - draw) + "패, 번호를 맞혀 끝난 판 " + hit + ", 남긴 후보 평균 " + mine / 100 + "개 대 " + its / 100
            + "개, 참말로 걸린 답 " + caught + "번, 틀린 맞히기 " + miss + "번";
    }

    /** The round of seed {@code seed} against a bot of {@code lvl} whose code is {@code its} (-1 = as drawn), the hand asking by the cursor and lying carefully: every screen on the way, then what was said. */
    static String[] played(long seed, int lvl, int its, java.util.ArrayList<String> screens) {
        LiarLock g = game(seed, -1, lvl);
        if (its >= 0) g.code[1] = its;
        StringBuffer said = new StringBuffer();
        int was = -1;
        while (!g.over) {
            if (!g.busy && g.phase == LiarLock.P_SET) g.setCode();
            else if (!g.busy && g.phase == LiarLock.P_ASK && g.asker == 0) g.askDefault();
            else if (!g.busy && g.phase == LiarLock.P_ANSWER && g.asker == 1) g.answer(lieFor(g, g.code[0], g.code[0]));
            else PlayCheck.turn(g);
            if (g.over) break;
            if (!g.busy) screens.add(painted(g));
            if (!g.busy && g.phase == LiarLock.P_SHOW && g.turn != was) {
                was = g.turn;
                said.append(g.evWho).append(':').append(g.ev).append(':').append(g.evQ).append(':').append(g.evA).append(' ');
            }
        }
        StringBuffer open = new StringBuffer();
        for (int i = 0; i < g.left[0] && i < 40; i++) open.append(g.cands[0][i]).append(' ');
        return new String[] {said.toString(), painted(g), open.toString(), "" + g.code[1]};
    }

    public static void main(String[] args) {
        // ---- (3) the answers on offer ----
        boolean exact = true;
        for (int qi = 0; qi < LiarLock.QN; qi++) {
            boolean[] can = new boolean[LiarLock.MOST + 1];
            for (int c = 0; c < LiarLock.CODES; c++) can[Math.min(LiarLock.MOST, LiarLock.value(qi, c))] = true;
            for (int v = 0; v <= LiarLock.MOST; v++) exact &= can[v] == (v < LiarLock.RANGE[LiarLock.kindOf(qi)]);
        }
        LiarLock g = game(1, -1, Game.NORMAL);
        ok(exact && counted(g, 0) && counted(g, 1) && g.left[0] == 10000,
            "(3) 질문 스물세 가지(자리 4, 숫자 10, 합, 홀수, 가장 큰 숫자, 두 자리 6)의 답 보기 범위가 그 질문이 실제로 가질 수 있는 값과 꼭 같고(자리 0 ~ 9, 몇 개 0 ~ 4, 합 0 ~ 36, 두 자리 합 0 ~ 18), 처음 값별 후보 수가 번호 만 개를 센 것과 같다");
        // ---- (1) a lie takes off that value and nothing else ----
        g = game(3, -1, Game.NORMAL);
        boolean only = true;
        int lies = 0, took = 0;
        for (toMyTurn(g); !g.over && lies < 12 && only; toMyTurn(g)) {
            boolean[] before = set(g, 0);
            int qi = new int[] {0, 14, 17, 15, 7, 16}[lies % 6];
            if (g.open(0, qi) < 2) qi = 1;
            g.ask(qi);
            job(g);
            boolean[] after = set(g, 0);
            only &= g.ev == LiarLock.E_LIE && g.evA != LiarLock.value(qi, g.code[1]);
            for (int c = 0; c < LiarLock.CODES; c++) {
                only &= after[c] == (before[c] && LiarLock.value(qi, c) != g.evA);
                if (before[c] && !after[c]) took++;
            }
            lies++;
        }
        ok(only && lies == 12 && counted(g, 0), "(1) 거짓 답은 후보에서 «그 값»만 지운다: 질문 여섯 가지를 두 번씩 물은 " + lies + "번 모두, 지워진 후보는 답한 값을 가진 번호뿐이고 나머지는 그대로다 (모두 " + took + "개가 지워져 "
            + g.left[0] + "개가 남았다)");

        // ---- (2) caught: the digit told is not in the code ----
        g = game(4, -1, Game.NORMAL);
        toMyAnswer(g);
        boolean[] before = set(g, 1);
        int truth = LiarLock.value(g.q, g.code[0]), asked = g.q;
        g.answer(truth);
        job(g);
        boolean[] after = set(g, 1);
        boolean kept = g.ev == LiarLock.E_CAUGHT && g.evDigit >= 0 && !LiarLock.has(g.code[0], g.evDigit) && after[g.code[0]] && g.heardT[1][0];
        for (int c = 0; c < LiarLock.CODES; c++) kept &= after[c] == (before[c] && LiarLock.value(asked, c) == truth && !LiarLock.has(c, g.evDigit));
        int caught = 0, clean = 0;
        try {
            for (int seed = 1; seed <= 100; seed++) {
                LiarLock b = game(seed, Game.EASY, Game.EASY);
                int was = -1;
                while (!b.over) {
                    PlayCheck.turn(b);
                    if (b.busy || b.phase != LiarLock.P_SHOW || b.turn == was || b.ev != LiarLock.E_CAUGHT) continue;
                    was = b.turn;
                    caught++;
                    if (b.evDigit >= 0 && b.evDigit <= 9 && !LiarLock.has(b.code[1 - b.evWho], b.evDigit)) clean++;
                }
            }
        } catch (RuntimeException e) {
            clean = -1; // a round that cannot go on
        }
        ok(kept && caught > 50 && clean == caught, "(2) 걸렸을 때 알려 주는 숫자는 번호에 없다: 내가 참값 " + truth + " 을 답하자 걸리고, 내 번호 " + LiarLock.digits(g.code[0]) + " 에 없는 " + g.evDigit
            + " 을 알려 준다. 묻는 쪽에는 그 답이 참인 번호 가운데 " + g.evDigit + " 이 없는 것만 남는다(" + g.left[1] + "개). 쉬움끼리 100판에서 걸린 " + caught + "번 모두 그렇다");

        // ---- (4) a guess is a turn too ----
        g = game(5, -1, Game.NORMAL);
        toMyTurn(g);
        int t0 = g.turn, n0 = g.left[0], wrong = (g.code[1] + 1) % LiarLock.CODES;
        PlayCheck.key(g, '#', 0);
        boolean typing = g.phase == LiarLock.P_GUESS && "맞히기".equals(g.soft());
        String digits = LiarLock.digits(wrong);
        for (int i = 0; i < 4; i++) PlayCheck.key(g, digits.charAt(i), digits.charAt(i) == '5' ? Game.FIRE : 0);
        PlayCheck.key(g, '#', 0);
        job(g);
        boolean missed = typing && g.ev == LiarLock.E_MISS && g.evA == wrong && !g.over && g.left[0] == n0 - 1 && !set(g, 0)[wrong];
        while (g.phase == LiarLock.P_SHOW) PlayCheck.turn(g);
        missed &= g.turn == t0 + 1 && g.asker == 1;
        toMyTurn(g);
        int t1 = g.turn;
        g.guess(g.code[1]);
        ok(missed && g.over && g.winner == 0 && g.place(0) == 1 && g.place(1) == 2 && g.turn == t1 && g.score() == LiarLock.CODES,
            "(4) 맞히기도 한 차례: # 과 숫자 넷으로 틀린 번호 " + digits + " 을 대면 그 번호 하나만 후보에서 빠지고 차례가 넘어간다(" + (t0 + 1) + "번째에서 " + (t0 + 2) + "번째로). 맞는 번호를 대면 그 자리에서 이긴다");

        try {
            rest(g);
        } catch (RuntimeException e) {
            ok(false, "    봇끼리 돌리던 판이 멈췄다: " + e);
        }
        if (bad > 0) System.exit(1);
    }

    /** The checks that run whole rounds of bots: a rule broken badly enough stops a round, and that is caught above as a FAIL. */
    static void rest(LiarLock g) {
        int asks = 0, offered = 0;
        boolean fits = true, counts = true, inside = true;
        for (int seed = 1; seed <= 100; seed++) {
            LiarLock b = game(seed, seed % 3, (seed / 3) % 3);
            int was = -1;
            while (!b.over) {
                PlayCheck.turn(b);
                if (b.busy || b.phase != LiarLock.P_SHOW || b.turn == was) continue;
                was = b.turn; // a turn has just been taken, and its cut is done
                if (seed <= 20) counts &= counted(b, 0) && counted(b, 1);
                inside &= set(b, 0)[b.code[1]] && set(b, 1)[b.code[0]];
                if (b.ev != LiarLock.E_LIE && b.ev != LiarLock.E_CAUGHT) continue;
                asks++;
                offered += b.nch;
                boolean truth = false;
                for (int i = 0; i < b.nch; i++) truth |= b.choice[i] == LiarLock.value(b.q, b.code[1 - b.evWho]);
                fits &= truth && b.nch >= 2;
            }
        }
        // the answers on offer against the candidates as they stood when the question was asked: by hand, turn by turn
        boolean live = true;
        int looked = 0;
        for (int seed = 1; seed <= 10; seed++) {
            LiarLock b = game(seed, -1, Game.HARD);
            for (toMyAnswer(b); !b.over; toMyAnswer(b)) {
                boolean[] in = set(b, 1), on = new boolean[LiarLock.MOST];
                for (int c = 0; c < LiarLock.CODES; c++) if (in[c]) on[LiarLock.value(b.q, c)] = true;
                int n = 0;
                for (int v = 0; v < LiarLock.MOST; v++) if (on[v]) live &= n < b.nch && b.choice[n++] == v;
                live &= n == b.nch;
                looked++;
                b.answer(lieFor(b, b.code[0], b.code[0]));
            }
        }
        ok(fits && live && looked > 100, "(3) 판에서: 봇 100판의 질문 " + asks + "번 모두 답 보기에 참값이 들어 있고 보기가 둘 이상이다(평균 " + offered / asks + "." + offered * 10 / asks % 10
            + "개). 손으로 한 열 판의 질문 " + looked + "번에서 보기는 묻는 쪽 후보가 실제로 가진 값과 꼭 같다 (이미 지운 값은 보기에 없다)");

        // ---- (5) the true code is always among a bot's candidates ----
        ok(inside && counts, "(5) 봇 후보에 정답이 늘 남아 있다: 세 단계를 섞은 100판의 모든 차례 뒤에 두 쪽 모두 그렇고, 앞 스무 판은 차례마다 값별 후보 수를 처음부터 다시 세어도 같다");

        // ---- turns, and the end ----
        g = game(6, Game.NORMAL, Game.NORMAL);
        String order = "";
        int was = -1;
        while (!g.over) {
            if (!g.busy && g.phase == LiarLock.P_ASK && g.turn != was) {
                was = g.turn;
                order += g.asker;
            }
            PlayCheck.turn(g);
        }
        boolean byCount = true;
        int ends = 0;
        for (int seed = 1; seed <= 100; seed++) {
            LiarLock b = game(seed, Game.NORMAL, Game.NORMAL);
            while (!b.over) PlayCheck.turn(b);
            if (b.winner >= 0) continue;
            ends++;
            byCount &= b.turn == LiarLock.TURNS && (b.left[0] < b.left[1] ? b.place(0) == 1 && b.place(1) == 2 : b.left[0] > b.left[1] ? b.place(0) == 2 && b.place(1) == 1 : b.place(0) == 1 && b.place(1) == 1);
        }
        g.left[0] = g.left[1];
        ok(order.length() == 30 && (order.startsWith("0101") || order.startsWith("1010")) && order.indexOf("00") < 0 && order.indexOf("11") < 0 && byCount && ends > 50 && g.place(0) == 1 && g.place(1) == 1,
            "    차례는 번갈아 서른 번이다(" + order + "). 아무도 못 맞힌 " + ends + "판은 모두 서른 차례에서 끝나고 상대 번호의 후보를 더 적게 남긴 쪽이 이긴다. 같으면 비긴다");

        // ---- the person's keys and clocks ----
        g = game(7, -1, Game.NORMAL);
        int drawn = g.code[0];
        PlayCheck.key(g, '9', 0);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '*', 0);
        PlayCheck.key(g, '2', Game.UP);
        boolean set = g.phase == LiarLock.P_SET && g.ntyped == 2 && "정하기".equals(g.soft());
        int t = 0;
        for (; g.phase == LiarLock.P_SET; t++) PlayCheck.turn(g);
        boolean typed = set && t == LiarLock.SET_T && g.code[0] == 9200 + drawn % 100;
        LiarLock h = game(7, -1, Game.NORMAL);
        for (int i = 0; i < 4; i++) PlayCheck.key(h, '1' + i, i == 1 ? Game.UP : i == 3 ? Game.LEFT : 0);
        PlayCheck.key(h, '#', 0);
        ok(typed && h.phase != LiarLock.P_SET && h.code[0] == 1234, "    번호 정하기: 숫자키가 숫자이고(5 와 2 도) * 는 지운다. 9 2 만 쓰고 " + LiarLock.SET_T + "틱이 지나면 남은 두 자리는 시드가 뽑은 숫자가 되어 "
            + LiarLock.digits(g.code[0]) + " 이다. 1 2 3 4 를 쓰고 # 을 누르면 바로 정해진다");

        toMyTurn(g);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '6', Game.RIGHT);
        PlayCheck.key(g, '4', Game.LEFT);
        boolean cursor = g.ck == 1 && g.carg[1] == 1;
        int n = g.heard[0];
        PlayCheck.key(g, '5', Game.FIRE);
        job(g);
        cursor &= g.heard[0] == n + 1 && g.heardQ[0][n] == 5 && !g.heardT[0][n];
        toMyTurn(g);
        n = g.heard[0];
        for (t = 0; g.phase == LiarLock.P_ASK && !g.busy; t++) PlayCheck.turn(g);
        job(g);
        boolean asked5 = t == LiarLock.ASK_T && g.heard[0] == n + 1 && g.heardQ[0][n] == 5;
        toMyTurn(g);
        n = g.heard[0];
        PlayCheck.key(g, '#', 0);
        PlayCheck.key(g, '3', 0);
        PlayCheck.key(g, '3', 0);
        for (t = 0; (g.phase == LiarLock.P_GUESS || g.phase == LiarLock.P_ASK) && !g.busy; t++) PlayCheck.turn(g);
        job(g);
        boolean half = t == LiarLock.ASK_T && g.heard[0] == n + 1 && g.ev == LiarLock.E_LIE;
        toMyTurn(g);
        int m = g.left[0], pick = (g.code[1] + 7) % LiarLock.CODES;
        PlayCheck.key(g, '#', 0);
        for (int i = 0; i < 4; i++) PlayCheck.key(g, LiarLock.digits(pick).charAt(i), 0);
        for (t = 0; g.phase == LiarLock.P_GUESS && !g.busy; t++) PlayCheck.turn(g);
        job(g);
        ok(cursor && asked5 && half && t == LiarLock.ASK_T && g.ev == LiarLock.E_MISS && g.evA == pick && g.left[0] <= m,
            "    묻기: 2 8 로 질문을, 4 6 으로 자리나 숫자를 고르고 5 로 묻는다(「숫자 1 은 몇 개」). " + LiarLock.ASK_T + "틱이 지나면 커서의 질문을 묻는다. 번호를 쓰다 만 채로 시간이 다 되면 질문을 묻고, 네 자리를 다 썼으면 그 번호를 댄다");

        int timed = 0, blurted = 0, cursors = 0;
        boolean onTime = true, offTruth = true;
        for (int seed = 1; seed <= 60; seed++) {
            LiarLock b = game(seed, -1, Game.NORMAL);
            toMyAnswer(b);
            offTruth &= b.choice[b.ca] != LiarLock.value(b.q, b.code[0]);
            if (seed % 2 == 0) { // by the keys: one to the right, and 5
                int to = b.choice[(b.ca + 1) % b.nch];
                PlayCheck.key(b, '6', Game.RIGHT);
                PlayCheck.key(b, '5', Game.FIRE);
                job(b);
                if (b.heardA[1][0] == to) cursors++;
                continue;
            }
            for (t = 0; b.phase == LiarLock.P_ANSWER && !b.busy; t++) PlayCheck.turn(b);
            job(b);
            onTime &= t == LiarLock.ANSWER_T && b.heard[1] == 1;
            timed++;
            if (b.ev == LiarLock.E_CAUGHT) blurted++;
        }
        ok(onTime && offTruth && cursors == 30 && blurted > 0 && blurted < timed, "    답하기: 커서는 참값이 아닌 보기에서 시작하고(60판) 4 6 으로 옮겨 5 로 답한다. " + LiarLock.ANSWER_T + "틱이 지나면 보기 가운데 아무 값이나 답한다 (" + timed + "판 가운데 "
            + blurted + "판은 그 값이 참이라 걸렸다)");

        g = game(8, -1, Game.NORMAL);
        toMyTurn(g);
        g.left[0] = 1;
        g.whole[0] = false;
        g.cands[0][0] = (short) g.code[1];
        for (int qi = 0; qi < LiarLock.QN; qi++) for (int v = 0; v < LiarLock.MOST; v++) g.hist[0][qi][v] = v == LiarLock.value(qi, g.code[1]) ? 1 : 0;
        PlayCheck.key(g, '0', 0);
        ok(g.over && g.winner == 0, "    후보가 하나 남으면 물을 것이 없다: 묻기 키(5 나 0)는 그 번호를 댄다 (차례를 넘기는 일은 없다)");

        // ---- what a bot knows, and what the screen shows ----
        int moves = 0, pairs = 0;
        boolean blind = true;
        for (int seed = 1; seed <= 30; seed++) {
            LiarLock x = game(seed, -1, seed % 2 == 0 ? Game.HARD : Game.NORMAL), y = game(seed, -1, seed % 2 == 0 ? Game.HARD : Game.NORMAL);
            y.code[0] = (x.code[0] + 1111 * (1 + seed % 8)) % LiarLock.CODES; // my code is another one
            String sx = "", sy = "";
            while (!x.over && !y.over) {
                for (int k = 0; k < 2; k++) {
                    LiarLock b = k == 0 ? x : y;
                    if (b.busy) PlayCheck.turn(b);
                    else if (b.phase == LiarLock.P_SET) b.setCode();
                    else if (b.phase == LiarLock.P_ASK && b.asker == 0) b.askDefault();
                    else if (b.phase == LiarLock.P_ANSWER && b.asker == 1) b.answer(lieFor(b, x.code[0], y.code[0])); // the same lie in both
                    else PlayCheck.turn(b);
                }
                if (x.busy || y.busy || x.phase != LiarLock.P_SHOW) continue;
                sx += x.evWho + ":" + x.ev + ":" + x.evQ + ":" + x.evA + " ";
                sy += y.evWho + ":" + y.ev + ":" + y.evQ + ":" + y.evA + " ";
                while (x.phase == LiarLock.P_SHOW && !x.over) {
                    PlayCheck.turn(x);
                    PlayCheck.turn(y);
                }
                moves++;
            }
            blind &= sx.equals(sy) && x.over == y.over && x.left[1] == y.left[1] && HubCheck.same(x.cands[1], y.cands[1]) && HubCheck.same(x.hist[1], y.hist[1]);
            if (blind) pairs++;
        }
        int shown = 0, frames = 0, tried = 0;
        boolean hidden = true, opened = true;
        for (int seed = 1; seed <= 40 && shown < 12; seed++) {
            java.util.ArrayList<String> a = new java.util.ArrayList<String>();
            String[] one = played(seed, seed % 2 == 0 ? Game.HARD : Game.NORMAL, -1, a);
            String[] open = one[2].split(" ");
            for (int i = 0; i < open.length && i < 8; i++) { // another code the answers leave open: does the bot say the same with it?
                if (open[i].length() == 0 || open[i].equals(one[3])) continue;
                tried++;
                java.util.ArrayList<String> b = new java.util.ArrayList<String>();
                String[] two = played(seed, seed % 2 == 0 ? Game.HARD : Game.NORMAL, Integer.parseInt(open[i]), b);
                if (!two[0].equals(one[0])) continue;
                shown++;
                frames += a.size();
                hidden &= a.equals(b);
                opened &= !one[1].equals(two[1]);
                break;
            }
        }
        ok(blind && pairs == 30 && hidden && opened && shown >= 12,
            "    정보 구조: 봇은 내 번호를 읽지 않는다. 내 번호만 다른 두 판 " + pairs + "쌍에서 같은 답을 들은 봇의 질문, 맞히기, 답, 남긴 후보가 차례 " + moves + "번 내내 같다. 화면에도 봇의 번호가 없다. 들은 답과 어긋나지 않는 다른 번호로 봇의 번호를 바꿔 봇이 같은 답을 한 "
                + shown + "쌍(바꿔 본 " + tried + "쌍 가운데)에서 끝나기 전 화면 " + frames + "장이 글자와 칠까지 같고, 끝난 화면에서만 다르다");

        // ---- the bots ----
        g = game(9, Game.HARD, Game.HARD);
        g.q = 14; // the sum of the four
        g.nch = 0;
        for (int v = 0; v < 37; v++) g.choice[g.nch++] = v;
        String lied = "" + g.lie(Game.HARD, 4077, 0, 5020) + " " + g.lie(Game.HARD, 0, 0, 5020) + " " + g.lie(Game.NORMAL, 4077, 0, 5020) + " " + g.lie(Game.EASY, 4077, 0, 5020) + " " + g.lie(Game.EASY, 4077, 0, 5007);
        ok(lied.equals("0 36 14 14 18"), "    봇의 답 (네 자리의 합을 물었을 때, 번호 4077): 어려움은 묻는 쪽 후보가 가장 적게 가진 값 0 을, 번호가 0000 이면 36 을 댄다. 보통과 쉬움은 거짓 값 가운데 아무것이나 대고(여기서는 14), 쉬움은 100 번에 "
            + LiarLock.SLIP + " 번 참값 18 을 댄다: " + lied);
        int[] firstQ = new int[3];
        for (int lvl = 0; lvl < 3; lvl++) {
            for (int seed = 1; seed <= 100; seed++) {
                LiarLock b = game(seed, lvl, lvl);
                while (b.heard[0] + b.heard[1] == 0) PlayCheck.turn(b);
                if (LiarLock.kindOf(b.q) == 0) firstQ[lvl]++;
            }
        }
        ok(firstQ[2] == 100 && firstQ[1] > 70 && firstQ[1] < 100 && firstQ[0] < 50, "    봇의 질문: 어려움의 첫 질문은 100판 모두 자리 숫자다 (가장 드문 값의 후보가 1000개로 가장 많다: 후보를 가장 고르게 가른다). 보통은 100 번에 " + LiarLock.FOCUS[1]
            + " 번 그렇게 묻고(자리 숫자 " + firstQ[1] + "판), 쉬움은 물을 수 있는 것 가운데 아무것이나 묻는다 (자리 숫자 " + firstQ[0] + "판)");

        // ---- why the answers on offer shrink, and why thirty turns end on the counts: the plan's rules, played out ----
        long leftAll = 0, second = 0;
        for (int seed = 1; seed <= 100; seed++) {
            int its = game(seed, 0, 0).code[1];
            boolean[] in = new boolean[LiarLock.CODES];
            java.util.Arrays.fill(in, true);
            for (int round = 0; round < 2; round++) {
                for (int qi = 0; qi < LiarLock.QN; qi++) { // every value the question can have is on offer: the liar names the false one fewest candidates have
                    int[] c = new int[LiarLock.MOST];
                    for (int k = 0; k < LiarLock.CODES; k++) if (in[k]) c[LiarLock.value(qi, k)]++;
                    int say = -1;
                    for (int v = 0; v < LiarLock.RANGE[LiarLock.kindOf(qi)]; v++) if (v != LiarLock.value(qi, its) && (say < 0 || c[v] < c[say])) say = v;
                    for (int k = 0; k < LiarLock.CODES; k++) {
                        if (!in[k] || LiarLock.value(qi, k) != say) continue;
                        in[k] = false;
                        if (round == 1) second++;
                    }
                }
            }
            for (int k = 0; k < LiarLock.CODES; k++) if (in[k]) leftAll++;
        }
        String line = series(Game.HARD, Game.EASY);
        ok(leftAll / 100 > 5000 && second == 0, "    세부기획 그대로(보기가 늘 그 질문의 모든 값)면: 가장 덜 줄이는 거짓을 대는 상대에게 질문 스물세 가지를 다 물어도 후보가 평균 " + leftAll / 100
            + "개 남고, 한 번 더 다 물으면 같은 거짓을 되풀이해 " + second + "개가 지워진다 (번호 100개). 그래서 보기는 아직 있을 수 있는 값만이다");
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        int hits = 0;
        String[] more = {series(Game.NORMAL, Game.EASY), series(Game.EASY, Game.EASY), series(Game.NORMAL, Game.NORMAL), series(Game.HARD, Game.NORMAL), series(Game.HARD, Game.HARD), series(Game.EASY, Game.HARD)};
        for (int i = 0; i < more.length; i++) System.out.println("     " + more[i]);
        series(Game.NORMAL, Game.NORMAL);
        hits += tally[0];
        series(Game.HARD, Game.HARD);
        hits += tally[0];
        System.out.println("     서른 차례 안에 번호를 맞힌 판은 보통끼리와 어려움끼리 200판 가운데 " + hits + "판이다: 세부기획의 «못 맞히면 비김»으로 세면 " + (200 - hits) + "판이 비긴다. 그래서 남긴 후보 수로 가른다");
    }

    static final String PINNED = "어려움 대 쉬움 100판: 100승 0무 0패, 번호를 맞혀 끝난 판 15, 남긴 후보 평균 41개 대 6491개, 참말로 걸린 답 148번, 틀린 맞히기 0번";
}
