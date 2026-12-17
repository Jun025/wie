/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 이어 이기기 (G56): the person against one rival, and nine more who each play 가위바위보 against both. The two
 * meet the nine in the same order, one at a time: the rival plays a friend first, in the open, then the person
 * plays the same friend. A win makes the run of wins one longer, a loss ends the run, and a draw is played again
 * against the same friend with the run as it was. After the nine the longer best run wins. Level, three of the
 * nine (drawn from the seed) are met once more, the runs carrying on; still level after those, it is a draw.
 *
 * Every friend has a habit: one hand of the three it throws six times in ten. Nobody is told the habit; what
 * the friend has thrown so far is on the screen, which is why the rival's game before the person's is worth
 * watching.
 *
 * Promises (Pact.java) are the other half. Five times in a round the person may speak to a friend it has yet to
 * meet: three of them to ask 「뭐 낼지 알려 줘요」 or 「져 줘요」, two to say 「잘 부탁해요」, which a friend
 * likes. Asked what it will throw, a friend settles on a hand and tells it, or tells the hand that makes the
 * asker lose if it means to let the asker down. Asked to lose, a friend that keeps its word throws whatever
 * loses, and one that does not just plays. Giving a game away costs a friend something, so few say yes to it
 * unasked-for; one that was greeted first does. Whom a friend lets down goes by its temperament and by which of
 * the two it trusts more, and the rival speaks to the same friends: the person sees that it asked, never what
 * it was told.
 *
 * A bot player is handed what it was told, whether it trusts the teller, and the hands that friend has shown:
 * never a habit, a temperament or a hand to come (pick(); ../../test/LongRunCheck holds that). 쉬움 throws any
 * hand and speaks to nobody. 보통 beats the hand it was told when it trusts the teller, else the hand the friend
 * has shown most, and asks about every other friend or so. 어려움 does the same and spends its speaking on
 * getting games given: it greets two friends at the start and asks each to lose when their turn comes.
 *
 * Decided here, the plan being silent or otherwise (the plan = 세부기획 문서의 G56 절):
 * - The five times of speaking are three askings and two greetings. The plan names the two askings only; without
 *   something that raises trust 「믿음 쌓기에 말 걸기를 쓴다」 would have nothing to spend a turn on.
 * - A friend may be spoken to until the person has met it, not only when its turn has come.
 * - The three met again on a level game are drawn from the seed, and a game still level after them is a draw.
 * - Twenty seconds to throw; then a hand drawn from the seed goes out.
 */

import javax.microedition.lcdui.Graphics;

final class LongRun extends Game implements Pact.Host {
    static final int N = 9, EXTRA = 3, TALKS = 3, GREETS = 2, HABIT = 6;
    /** Seats of the frame: the person, the rival, then the nine. Only the first two are ranked. */
    static final int SEATS = 2 + N;
    static final String[] HAND = {"가위", "바위", "보"}, SHORT = {"의리", "계산", "눈치", "변덕"};
    static final int P_DEAL = 0, P_THROW = 1, P_SHOW = 2, P_END = 3;
    static final int PICK_T = 200, BOT_T = 8, SHOW_T = 18;
    static final int WIN = 1, LOSE = 2, DRAW = 3;
    private static final int J_GREET = 0, J_TALK = 1;

    final Pact pact = new Pact(this, this, SEATS);
    /** For the checks: a bot player that speaks to nobody. Not a part of the round, so begin() leaves it be. */
    final boolean[] quiet = new boolean[2];
    /** By friend: the hand it throws most, and how often it has shown each hand so far (that much is public). */
    final int[] habit = new int[N];
    final int[][] shown = new int[N][3];
    /** The friend of each step: the nine in turn, then the three met again (-1 until they are drawn). */
    final int[] order = new int[N + EXTRA];
    /**
     * By player and friend: the hand told (-1 = none), the promise it was told in while that is still to be proved
     * (-1 = none or proved), whether it proved true (1) or a lie (2), a standing promise to lose (-1 = none), the hand
     * the friend settled on when it told (-1 = none), the last game's result, and whether a bot means to ask it to lose.
     */
    final int[][] heard = new int[2][N], heardIn = new int[2][N], proved = new int[2][N], spare = new int[2][N], commit = new int[2][N], mark = new int[2][N];
    final boolean[][] plan = new boolean[2][N];
    /** By player: the run now and the best, askings and greetings left, steps done, this step's hands (-1 = not yet) and result. */
    final int[] run = new int[2], best = new int[2], asks = new int[2], greets = new int[2], done = new int[2], hand = new int[2], their = new int[2], result = new int[2];
    int phase, step, turn, wait, job, jobAt;
    /** What everyone saw happen, the latest last. */
    final String[] news = new String[3];
    int nnews;

    int id() {
        return 56;
    }

    int tags() {
        return tags(MIND, 0, BUNDLE2);
    }

    String name() {
        return "이어 이기기";
    }

    int seats() {
        return 2;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[MIND - 1]);
        Pieces.hand(g, 1, cx - 5, cy - 2, 5);
        g.setColor(Ui.ACCENT);
        Pieces.hand(g, 0, cx + 6, cy + 3, 5);
    }

    /** The hand that beats {@code h}: 바위 beats 가위, 보 beats 바위, 가위 beats 보. */
    static int beat(int h) {
        return (h + 1) % 3;
    }

    void begin() {
        pact.begin();
        pact.gifts = bot[0] < 0 ? GREETS : 0;
        for (int k = 0; k < N; k++) {
            habit[k] = rnd.nextInt(3);
            shown[k][0] = shown[k][1] = shown[k][2] = 0;
            for (int d = 0; d < 2; d++) {
                heard[d][k] = heardIn[d][k] = spare[d][k] = commit[d][k] = -1;
                proved[d][k] = mark[d][k] = 0;
                plan[d][k] = false;
            }
        }
        for (int i = 0; i < N + EXTRA; i++) order[i] = i < N ? i : -1;
        for (int d = 0; d < 2; d++) {
            run[d] = best[d] = done[d] = result[d] = 0;
            asks[d] = TALKS;
            greets[d] = GREETS;
            hand[d] = their[d] = -1;
        }
        step = turn = wait = nnews = 0;
        for (int i = 0; i < news.length; i++) news[i] = null;
        job = J_GREET;
        startStep();
    }

    /** How many steps this round has: the nine, and three more once they are drawn. */
    int steps() {
        return order[N] < 0 ? N : N + EXTRA;
    }

    /** Whether player {@code d} has still to meet friend {@code k}. */
    boolean coming(int d, int k) {
        for (int i = done[d]; i < steps(); i++) if (order[i] == k) return true;
        return false;
    }

    private void startStep() {
        hand[0] = hand[1] = their[0] = their[1] = -1;
        result[0] = result[1] = 0;
        pact.phase(asks[0]);
        phase = P_DEAL;
        if (job != J_GREET) job = J_TALK;
        jobAt = 0;
        time = full = 0;
        busy = true;
    }

    // ---- the two who play, when a bot plays them ----
    /**
     * A bot's hand against a friend. It is handed what it was told (-1 = nothing), whether it trusts who told it, how
     * often that friend has shown each hand, and a number from the seed: nothing a friend hides.
     */
    static int pick(int lvl, int told, boolean trusted, int[] seen, int r) {
        if (lvl == EASY) return r % 3;
        if (told >= 0 && trusted) return beat(told);
        int most = seen[1] > seen[0] ? 1 : 0;
        if (seen[2] > seen[most]) most = 2;
        return seen[most] > 0 ? beat(most) : r % 3;
    }

    private void greet(int d, int k) {
        if (greets[d] == 0 || plan[d][k]) return;
        greets[d]--;
        plan[d][k] = true;
        pact.ask(d, 2 + k, Pact.offer(Pact.GIFT, d, 0));
    }

    /** Bot player {@code d} speaks, or not, to the friend of this step. */
    private void talk(int d, int r) {
        int lvl = d < 2 ? bot[d] : -1, k = order[step];
        if (lvl < NORMAL || quiet[d] || asks[d] == 0) return;
        if (lvl == HARD) {
            int kept = 0; // askings kept back for the greeted friends still to come
            for (int i = step + 1; i < steps(); i++) if (plan[d][order[i]]) kept++;
            if (plan[d][k] && spare[d][k] < 0) {
                asks[d]--;
                if (pact.ask(d, 2 + k, Pact.offer(Pact.SPARE, d, 0)) == Pact.YES) return;
            }
            if (asks[d] <= kept || heardIn[d][k] >= 0) return;
        } else if (r >= 50 || heardIn[d][k] >= 0) {
            return;
        }
        asks[d]--;
        pact.ask(d, 2 + k, Pact.offer(Pact.TELL, d, 0));
    }

    boolean think() {
        if (job == J_GREET) { // once: 어려움 greets two friends
            int d = jobAt, a = rnd.nextInt(N), b = (a + 1 + rnd.nextInt(N - 1)) % N;
            if (bot[d] == HARD && !quiet[d]) {
                greet(d, a);
                greet(d, b);
            }
            if (++jobAt == 2) {
                job = J_TALK;
                jobAt = 0;
            }
            return false;
        }
        talk(1 - jobAt, rnd.nextInt(100)); // the rival first, as it plays first
        if (++jobAt < 2) return false;
        turn = 1;
        toThrow();
        return true;
    }

    // ---- a step ----
    private void toThrow() {
        phase = P_THROW;
        hand[turn] = their[turn] = -1;
        result[turn] = 0;
        time = full = 0;
        if (bot[turn] >= 0) wait = BOT_T;
        else clock(PICK_T);
    }

    /** What friend {@code k} throws left to itself: its habit HABIT times in ten, else one of the other two. */
    int free(int k, int r) {
        return r % 10 < HABIT ? habit[k] : (habit[k] + 1 + r / 10 % 2) % 3;
    }

    /** The player whose turn it is throws {@code a}; the friend throws, and the game is counted. */
    void throwHand(int a) {
        if (phase != P_THROW) return;
        int d = turn, k = order[step], r = rnd.nextInt(100), b = commit[d][k] >= 0 ? commit[d][k] : free(k, r);
        if (spare[d][k] >= 0) { // it said it would lose: it does, or it just plays
            boolean kept = pact.keeps(spare[d][k], 2 + k);
            if (kept) b = (a + 2) % 3;
            pact.settle(spare[d][k], true, kept);
            spare[d][k] = -1;
        }
        commit[d][k] = -1;
        if (heardIn[d][k] >= 0) { // what it told is held against what it throws
            pact.check(heardIn[d][k], b);
            proved[d][k] = heard[d][k] == b ? 1 : 2;
            heardIn[d][k] = -1;
        }
        shown[k][b]++;
        hand[d] = a;
        their[d] = b;
        result[d] = a == beat(b) ? WIN : b == beat(a) ? LOSE : DRAW;
        if (result[d] == WIN) best[d] = Math.max(best[d], ++run[d]);
        else if (result[d] == LOSE) run[d] = 0;
        if (result[d] != DRAW) mark[d][k] = result[d];
        if (d == 0 && pact.talking()) pact.ui = Pact.U_NONE;
        phase = P_SHOW;
        wait = SHOW_T;
        time = full = 0;
        sound(d == 1 ? Sound.MOVE : result[d] == WIN ? Sound.GOOD : result[d] == LOSE ? Sound.BAD : Sound.TOGGLE);
        if (d == 0 && result[d] == LOSE) buzz(100);
    }

    private void after() {
        int d = turn;
        if (result[d] == DRAW) { // again, the same friend
            toThrow();
            return;
        }
        done[d] = step + 1;
        if (d == 1) {
            turn = 0;
            toThrow();
            return;
        }
        if (bot[0] < 0) asks[0] = pact.talks;
        step++;
        if (step == N && best[0] == best[1]) { // level: three of the nine once more
            int[] left = new int[N];
            for (int i = 0; i < N; i++) left[i] = i;
            for (int i = 0; i < EXTRA; i++) {
                int j = i + rnd.nextInt(N - i), t = left[i];
                left[i] = left[j];
                left[j] = t;
                order[N + i] = left[i];
            }
        }
        if (step == steps()) {
            phase = P_END;
            over = true;
            return;
        }
        startStep();
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase != P_THROW || turn != 0) return;
        if (pact.key(code, act)) return;
        if (code >= '1' && code <= '3') throwHand(code - '1');
    }

    void tick() {
        pact.tick();
        if (phase == P_THROW) {
            int d = turn, k = order[step];
            if (bot[d] >= 0) {
                if (--wait == 0) throwHand(pick(bot[d], heardIn[d][k] >= 0 ? heard[d][k] : -1, pact.trust[d][2 + k] >= 0, shown[k], rnd.nextInt(300)));
            } else if (timeUp()) {
                throwHand(rnd.nextInt(300) % 3); // out of time: any hand
            }
        } else if (phase == P_SHOW && --wait == 0) {
            after();
        }
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] out) {
        if (from != 0 || to < 2 || phase == P_END || !coming(0, to - 2)) return 0;
        int n = 0, k = to - 2;
        if (heardIn[0][k] < 0 && spare[0][k] < 0) out[n++] = Pact.offer(Pact.TELL, 0, 0);
        if (spare[0][k] < 0) out[n++] = Pact.offer(Pact.SPARE, 0, 0);
        if (pact.gifts > 0 && !greeted(0, to)) out[n++] = Pact.offer(Pact.GIFT, 0, 0);
        return n;
    }

    private boolean greeted(int d, int seat) {
        for (int p = 0; p < pact.np; p++) if (pact.from[p] == d && pact.to[p] == seat && Pact.kind(pact.offer[p]) == Pact.GIFT) return true;
        return false;
    }

    /**
     * A friend has no stake but whom it likes. Keeping its word gains it nothing, and giving a game away costs it one;
     * letting the asker down gains it as much as it trusts the other player more than the one who asks.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (seat < 2 || other > 1) return 0;
        if (keep) return Pact.kind(offer) == Pact.SPARE ? -1 : 0;
        return pact.trust[seat][1 - other] - pact.trust[seat][other];
    }

    public void apply(int p) {
        int d = pact.from[p], k = pact.to[p] - 2, kind = Pact.kind(pact.offer[p]);
        if (d > 1 || k < 0 || !coming(d, k)) return; // an answer that comes after the friend was met says nothing any more
        if (kind == Pact.TELL) {
            heard[d][k] = pact.told[p];
            heardIn[d][k] = p;
            proved[d][k] = 0;
        } else if (kind == Pact.SPARE) {
            spare[d][k] = p;
        }
    }

    public String say(int offer, int told) {
        int kind = Pact.kind(offer);
        if (kind == Pact.GIFT) return "잘 부탁해요";
        if (kind == Pact.SPARE) return "져 줘요";
        return told < 0 ? "뭐 낼지 알려 줘요" : HAND[told] + " 낼게요";
    }

    /** The friend settles on its hand against whoever asks (the offer says who), and tells it, or tells the hand that has the asker lose. */
    public int tell(int seat, int offer, boolean truth, int r) {
        int k = seat - 2, d = Pact.a(offer) & 1, b = free(k, r);
        commit[d][k] = b;
        return truth ? b : beat(b);
    }

    public void rumour(String text) {
        if (nnews == news.length) {
            System.arraycopy(news, 1, news, 0, news.length - 1);
            nnews--;
        }
        news[nnews++] = text;
    }

    // ---- result ----
    /** The step being played, or once the game is over the last one that was. */
    String round() {
        int s = over ? step - 1 : step;
        return s < N ? s + 1 + "/" + N : "더 " + (s - N + 1) + "/" + EXTRA;
    }

    int place(int seat) {
        return best[1 - seat] > best[seat] ? 2 : 1;
    }

    String note(int seat) {
        return "이어서 " + best[seat] + "번";
    }

    int score() {
        return best[0];
    }

    String scoreText(int v) {
        return "이어서 " + v + "번";
    }

    // ---- painting ----
    /** A game's result as a mark: a disc for a win, a bar for a loss, a dot for none yet. */
    private static void mark(Graphics g, int result, int cx, int cy) {
        g.setColor(result == WIN ? GOOD : result == LOSE ? BAD : Ui.LINE);
        if (result == WIN) g.fillArc(cx - 4, cy - 4, 9, 9, 0, 360);
        else if (result == LOSE) g.fillRect(cx - 4, cy - 1, 9, 3);
        else g.fillRect(cx - 1, cy - 1, 3, 3);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && phase == P_THROW && turn == 0;
        int now = phase == P_END ? -1 : order[step], friend = order[Math.min(step, steps() - 1)], tint = tint();
        // the nine: face, the rival's result, the person's, and under them what the person was told (at the end: what the friend is like)
        face(g, 1, 9, top + 29, 5);
        face(g, 0, 9, top + 43, 5);
        for (int k = 0; k < N; k++) {
            int cx = 32 + k * 24, y = top + 2;
            if (k == now) Ui.pill(g, cx - 12, y, 24, 63, Ui.RAISED);
            face(g, 2 + k, cx, y + 10, 7);
            mark(g, mark[1][k], cx, y + 27);
            mark(g, mark[0][k], cx, y + 41);
            if (over) {
                g.setColor(Ui.SUB);
                g.drawString(SHORT[pact.temper[2 + k]], cx, y + 50, TC);
            } else if (me && spare[0][k] >= 0) {
                g.setColor(Ui.ACCENT);
                g.fillTriangle(cx - 4, y + 52, cx + 4, y + 52, cx, y + 59);
            } else if (me && heard[0][k] >= 0) {
                g.setColor(proved[0][k] == 0 ? Ui.TEXT : proved[0][k] == 1 ? GOOD : BAD);
                Pieces.hand(g, heard[0][k], cx, y + 55, 4);
            }
        }
        // the two who play: the rival's game with this friend on the left, the person's on the right
        for (int d = 0; d < 2; d++) {
            int x = d == 1 ? 6 : 122, y = top + 68, pw = 112, ph = 70;
            Ui.panel(g, x, y, pw, ph);
            face(g, d, x + 14, y + 13, 8);
            g.setColor(Ui.TEXT);
            if (d == 0) Arcade.bold(g, seat(d), x + 28, y + 7, TL);
            else g.drawString(seat(d), x + 28, y + 7, TL);
            g.setColor(best[d] > best[1 - d] ? Ui.ACCENT : Ui.TEXT);
            g.drawString("최고 " + best[d], x + pw - 8, y + 7, TR);
            boolean open = hand[d] >= 0;
            for (int side = 0; side < 2; side++) { // the player's hand, then the friend's
                int px = x + 8 + side * 66, py = y + 24, h = side == 0 ? hand[d] : their[d];
                boolean won = open && result[d] == (side == 0 ? WIN : LOSE);
                Ui.pill(g, px, py, 30, 28, won ? tint : Ui.RAISED);
                if (open) {
                    g.setColor(won ? Ui.INK : Ui.PAPER);
                    Pieces.hand(g, h, px + 15, py + 14, 9);
                } else if (phase == P_THROW && turn == d) {
                    g.setColor(Ui.TEXT);
                    g.drawString("?", px + 15, py + 8, TC);
                }
            }
            face(g, 2 + friend, x + 56, y + 38, 7);
            g.setColor(Ui.SUB);
            g.drawString("지금 " + run[d], x + pw - 8, y + 55, TR);
            if (open) {
                g.setColor(result[d] == WIN ? GOOD : result[d] == LOSE ? BAD : WARN);
                g.drawString(result[d] == WIN ? "이겼어요" : result[d] == LOSE ? "졌어요" : "비겼어요", x + 8, y + 55, TL);
            }
        }
        int y = top + 143;
        for (int i = 0; i < nnews; i++, y += lineH + 1) {
            g.setColor(i == nnews - 1 ? Ui.TEXT : Ui.SUB);
            g.drawString(news[i], w / 2, y, TC);
        }
        if (me && phase != P_END) {
            g.setColor(Ui.SUB);
            g.drawString("말 걸기 " + pact.talks + "번" + (pact.gifts > 0 ? "  인사 " + pact.gifts + "번" : ""), w / 2, top + 185, TC);
        }
        String s;
        int color = Ui.SUB;
        if (phase == P_END) {
            s = best[0] > best[1] ? "더 길게 이어 이겼어요" : best[0] < best[1] ? who(1) + " 더 길게 이어 이겼어요" : "끝까지 같았어요";
            color = best[0] > best[1] ? GOOD : best[0] < best[1] ? BAD : Ui.SUB;
        } else if (mine) {
            s = "1 가위  2 바위  3 보  * 말 걸기";
            color = Ui.ACCENT;
        } else if (phase == P_SHOW && result[turn] == DRAW) {
            s = "비겼어요. 같은 친구와 다시 해요";
        } else if (phase == P_SHOW && turn == 0) {
            s = result[0] == WIN ? "이겼어요. 이어서 " + run[0] + "번째예요" : "졌어요. 다시 0 부터예요";
            color = result[0] == WIN ? GOOD : BAD;
        } else if (phase == P_SHOW) {
            s = who(1) + (result[1] == WIN ? " 이겼어요" : " 졌어요");
        } else if (phase == P_THROW) {
            s = who(turn) + " 내고 있어요";
        } else {
            s = "다음 친구를 만나요";
        }
        status(g, s, w, bottom, color);
        pact.paint(g, top, bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "맞수와 내가 저마다", "친구 아홉과 차례로", "가위바위보를 한 판씩 해요", "이기면 이어 이긴 수가 늘어요", "가장 길게 이어 이긴 수가", "큰 쪽이 이겨요"},
            {"지거나 비기면", "지면 이어 이긴 수가", "0 으로 돌아가요", "비기면 그 친구와 다시 해요", "이어 이긴 수는 그대로예요", "아홉 판 뒤에 최고가 같으면", "친구 셋과 한 판씩 더 해요"},
            {"친구의 버릇", "친구마다 잘 내는 손이 있어요", "맞수가 먼저 하고 내가 해요", "맞수 판에서 친구가 낸 손을", "보고 내 손을 골라요"},
            {"말 걸기", "아직 안 만난 친구에게", "말을 걸 수 있어요", "뭐 낼지 묻거나 져 달라는", "부탁은 합쳐서 세 번이에요", "잘 부탁한다는 인사는 두 번이에요", "인사한 친구는 부탁을 잘 들어줘요"},
            {"믿어도 될까", "친구는 참말을 하거나", "거짓말을 하거나 싫다고 해요", "져 준다더니 안 져 주기도 해요", "맞수도 친구들에게 말을 걸어요", "친구들의 성향은", "판이 끝나면 보여요"},
            {"키와 시간", "1 가위, 2 바위, 3 보", "* 말 걸기", "한 번에 20초예요", "시간이 다 되면", "아무 손이나 나가요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        g.setColor(tint());
        for (int h = 0; h < 3; h++) Pieces.hand(g, h, cx - 44 + h * 44, y + 13, 10);
        return 28;
    }
}
