/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 규칙 만들기 투표 (G74), the person and eight bots. Every seat starts with four chips of four colours, drawn
 * from the seed and open to all; a chip is worth one point. Twice round the table (eighteen turns) the seat
 * whose turn it is fills in one of ten rule frames and puts it up (or lets the turn go by), and the other eight
 * vote: yes, no, a sure yes or a sure no. A seat has one sure vote a round. With no sure vote the rule goes up
 * if yes outnumbers no (four against four does not). A sure yes puts it up and a sure no keeps it down; when
 * both are cast the side with more sure votes has it, and when they are as many the sure votes are left out and
 * the plain ones counted (passes()). Seven rules stand at the most: the eighth pushes the oldest off.
 *
 * A rule either counts at the end (a colour's worth, points for whoever has the most or the fewest, ...) or
 * moves chips, and a rule that moves chips does so once, as it goes up; what it did stays done when it is
 * pushed off. Besides the common rules every seat holds one secret rule, one of nine dealt one to a seat, which
 * counts for that seat alone when the round is over: its chips of one colour count twice, or it gets points for
 * many chips, few chips, two colours at the most, all four colours, or a rule of its own left standing. The
 * texts of all nineteen are ours (text(), secretText()), each within fourteen characters.
 *
 * How the score is counted (tally()): a chip is one point unless a rule on the board gives its colour a worth,
 * the later of two such rules on one colour standing; then every other rule on the board adds or takes away.
 * «1등» and «꼴찌» are everyone level at the top or the bottom (nobody is 1등 of a colour nobody has). A score
 * may go below zero. The board on # is this count, without the secret rules.
 *
 * It sits on the shared table of many (Table.java) and uses promises (Pact.java). The one promise is the
 * proposer's, once a turn: 「찬성해 줘요 다음엔 내가 해 줄게요」. The seat that takes it is to say yes now; the
 * proposer is to say yes to the next rule that seat puts up (half[] marks a promise whose first half is done).
 * Every vote is opened, so who went back on a word is seen to.
 *
 * What is hidden: the other seats' secret rules, to the end. A bot reads its own secret rule, the chips, the
 * board and the votes, nothing else (../../test/RuleVoteCheck hands the secret rules round behind a bot's back).
 * 쉬움 puts up any rule and votes by a coin. 보통 reckons against the table (rel(): its own gain, its secret rule
 * counted in, against what the other eight gain on average), votes yes to what puts it ahead and puts up the
 * fill that puts it furthest ahead among those it expects to go up. 어려움 does the same and three things more:
 * it guesses each seat's secret rule from that seat's votes (tell[][], which everyone could keep: for each of
 * the nine rules, how often a seat holding it would have voted as the seat did) and counts what a rule feeds a
 * guessed secret against the rule; it knows that a rule put up early is pushed off before the end (lasts()), so
 * early on it moves chips instead; and it keeps its sure vote for where it turns a vote on a rule that lasts.
 *
 * Decided here, where the plan's G74 section leaves it open: a bot's yes is for what puts it ahead of the table,
 * not for whatever raises its score (measured: nine such bots vote every rule up that pays everyone, and the
 * nine public scores ended level in 21 rounds of 100); the proposer does not vote (eight votes, so that
 * level can happen); «the next seat» for the plan's «left»; the frames, the secret rules, their numbers and the
 * colour names; a colour holds nine chips a seat at the most; 4 changes the colour and 6 the number; 1 lets the
 * turn go by; 7 does what 5 does (a key the result card does not hear); the person has 15 s to put a rule up
 * (then the turn goes by) and 8 s to vote (then the plain vote of the side that is lit: yes if the rule raises
 * the person's score); the promise's line is shortened to fit the talk window.
 */

import javax.microedition.lcdui.Graphics;

final class RuleVote extends Game implements Pact.Host {
    static final int P = 9, C = 4, LAPS = 2, TURNS = LAPS * P, CAP = 7, FRAMES = 10, SECRETS = 9, DEAL = 4, MOST = 9;
    /** Of the eight who vote, how many plain yes votes put a rule up. */
    static final int NEED = (P - 1) / 2 + 1;
    static final int F_WORTH = 0, F_TOP_LOSE = 1, F_TOP_GAIN = 2, F_FEW_GAIN = 3, F_MANY_LOSE = 4, F_NONE_GAIN = 5, F_ALL_GAIN = 6, F_DROP = 7, F_HAND = 8, F_TAKE = 9;
    /** Which blanks a frame has. A frame's number is 1 ~ 3, a colour's worth one of WORTHS. */
    static final boolean[] HAS_COLOR = {true, true, true, false, false, true, false, true, true, true};
    static final boolean[] HAS_N = {true, true, true, true, true, true, true, false, false, false};
    static final int[] WORTHS = {0, 2, 3};
    /** Every way to fill a frame is a slot: frame, colour, which number. */
    static final int FILLS = 3, SLOTS = FRAMES * C * FILLS;
    /** The four colours are the first four of Ui.HUE, in this order. */
    static final String[] COLOR = {"빨강", "파랑", "초록", "노랑"};
    /** The secret rules: 0 ~ 3 the seat's chips of that colour count twice; then BONUS[k - C] for many chips, few chips, two colours at the most, all four colours, a rule of its own left standing. */
    static final int S_MANY = 4, S_FEW = 5, S_TWO = 6, S_ALL = 7, S_OWN = 8;
    static final int MANY = 5, FEW = 3;
    static final int[] BONUS = {4, 4, 4, 5, 3};
    static final int V_YES = 0, V_NO = 1, V_SURE = 2;
    static final int P_PICK = 0, P_PASS = 1, P_TALK = 2, P_VOTE = 3, P_OPEN = 4, P_RESULT = 5, P_REVEAL = 6, P_END = 7;
    static final int J_PICK = 0, J_VOTE = 1, J_TELL = 2;
    /** Ticks. HOLD_T: how long the person's open talk window may hold the vote back; ASK_T: how long a bot's offer to the person may. */
    static final int PICK_T = 150, TALK_T = 30, HOLD_T = 40, SHOW_T = 15, ASK_T = 50, VOTE_T = 80, RESULT_T = 20, PASS_T = 15;
    /** The last screen: a seat's secret rule every OPEN_EACH ticks, and from TEMPER_AT what each bot is like. */
    static final int REVEAL_T = 90, OPEN_EACH = 6, TEMPER_AT = 66;
    static final int OFFER = Pact.offer(Pact.VOTE, 0, 0);
    /** What a yes to come is worth to a seat asked for one now; from what swing (rel(): eight times the gain against the others') a bot spends the sure vote; 쉬움's yes in a hundred. */
    static final int FAVOUR = 1, SURE_REL = 24, EASY_YES = 50;
    /** 어려움: a guess stands when one secret rule fits a seat's votes by CLEAR more than any other; a rule that counts at the end is likely to be pushed off again while more than LATE turns are to come. */
    static final int CLEAR = 2, LATE = 10;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat makes and takes no promise. Never reset. */
    final boolean[] mute = new boolean[P];
    /** Hidden to the end: the secret rule each seat holds. A seat reads its own. */
    final int[] secret = new int[P];
    /** Public: the chips, the rules that stand (the oldest first, each as rule() packs it), the score they give, the frames each seat has put up (a bit a frame), who has spent the sure vote. */
    final int[][] chip = new int[P][C];
    final int[] board = new int[CAP], pts = new int[P], used = new int[P];
    final boolean[] sure = new boolean[P];
    int nb;
    /** The votes on the rule on the table (-1 = none: the proposer), open to all once they are opened. */
    final int[] vote = new int[P];
    /** Public, from the opened votes: tell[t][k] is how well seat t's votes so far fit a seat that holds secret rule k. */
    final int[][] tell = new int[P][SECRETS];
    /** A promise whose first half is done: the seat asked has said yes, and the asker's yes is still to come. */
    final boolean[] half = new boolean[Pact.MAX];
    /** Every turn so far: the rule put up (-1 = the turn went by), whether it went up, and the votes (three bits a seat: 0 none, else the vote and one). */
    final int[] logRule = new int[TURNS], logVotes = new int[TURNS];
    final boolean[] logUp = new boolean[TURNS];
    int nlog;
    /** When the round is over: what each seat's secret rule gave it, and its score with that. */
    final int[] extra = new int[P], fin = new int[P];
    /** The rule being weighed up: the chips and the board as they would be with it, and what each seat's public score would gain. */
    final int[][] tChip = new int[P][C];
    final int[] tBoard = new int[CAP], gainPub = new int[P];
    int tCnt;
    /** The rule on the table (-1 = none), and how its vote went: plain and sure votes each way. */
    int pend, yes, no, sureYes, sureNo;
    boolean up, judging;
    int phase, turnNo, first, cur, wait, hold, job, jobI, jobR, jobBest, jobVal, jobSeat;
    /** The person's: the frame, colour and number being filled in, what the rule shown would do to the person's score, and the vote that is lit. */
    int dF, dA, dK, myGain, choice;

    int id() {
        return 74;
    }

    int tags() {
        return tags(PACT, 0, BUNDLE2);
    }

    String name() {
        return "규칙 만들기 투표";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.PAPER); // a slip with two lines on it, and the box that was ticked
        g.fillRoundRect(cx - 9, cy - 10, 18, 20, 4, 4);
        g.setColor(Ui.KIND_LIP[PACT - 1]);
        g.fillRect(cx - 6, cy - 6, 12, 2);
        g.fillRect(cx - 6, cy - 1, 12, 2);
        g.setColor(Ui.KIND[PACT - 1]);
        g.fillRect(cx - 6, cy + 3, 5, 5);
    }

    int lvl(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) secret[s] = s;
        for (int i = P - 1; i > 0; i--) { // nine secret rules, one to a seat
            int j = rnd.nextInt(i + 1), t = secret[i];
            secret[i] = secret[j];
            secret[j] = t;
        }
        for (int s = 0; s < P; s++) {
            for (int c = 0; c < C; c++) chip[s][c] = tChip[s][c] = 0;
            for (int k = 0; k < DEAL; k++) chip[s][rnd.nextInt(C)]++;
            used[s] = extra[s] = fin[s] = gainPub[s] = 0;
            sure[s] = false;
            vote[s] = -1;
            for (int k = 0; k < SECRETS; k++) tell[s][k] = 0;
        }
        for (int i = 0; i < CAP; i++) board[i] = tBoard[i] = 0;
        for (int i = 0; i < TURNS; i++) {
            logRule[i] = logVotes[i] = 0;
            logUp[i] = false;
        }
        for (int i = 0; i < Pact.MAX; i++) half[i] = false;
        first = rnd.nextInt(P);
        nb = nlog = tCnt = yes = no = sureYes = sureNo = turnNo = wait = hold = job = jobI = jobR = jobVal = jobSeat = dF = dA = dK = myGain = choice = 0;
        pend = jobBest = -1;
        up = judging = false;
        tally(pts, chip, board, nb);
        startTurn();
    }

    // ---- a rule: its text, what it counts, what it moves ----
    static int rule(int f, int a, int n, int by) {
        return f | a << 4 | n << 6 | by << 8;
    }

    static int fOf(int r) {
        return r & 15;
    }

    static int aOf(int r) {
        return r >> 4 & 3;
    }

    static int nOf(int r) {
        return r >> 6 & 3;
    }

    static int byOf(int r) {
        return r >> 8 & 15;
    }

    static int slotF(int i) {
        return i / (C * FILLS);
    }

    static int slotA(int i) {
        return i / FILLS % C;
    }

    /** The number that goes into frame f's blank at choice k (0 ~ 2); 0 for a frame with no number. */
    static int value(int f, int k) {
        return !HAS_N[f] ? 0 : f == F_WORTH ? WORTHS[k] : k + 1;
    }

    /** A common rule as it reads on the board: one line, fourteen characters at the most. */
    static String text(int f, int a, int n) {
        String c = COLOR[a];
        switch (f) {
            case F_WORTH: return c + " 하나는 " + n + "점이에요";
            case F_TOP_LOSE: return c + " 1등은 " + n + "점 잃어요";
            case F_TOP_GAIN: return c + " 1등은 " + n + "점 얻어요";
            case F_FEW_GAIN: return "칩 꼴찌는 " + n + "점 얻어요";
            case F_MANY_LOSE: return "칩 1등은 " + n + "점 잃어요";
            case F_NONE_GAIN: return c + " 없으면 " + n + "점 얻어요";
            case F_ALL_GAIN: return "네 색 모으면 " + n + "점 얻어요";
            case F_DROP: return c + " 있으면 하나씩 내요";
            case F_HAND: return c + "을 다음 사람에게 줘요";
            default: return "모두 " + c + " 하나씩 받아요";
        }
    }

    /** A secret rule as its holder reads it. */
    static String secretText(int k) {
        if (k < C) return "내 " + COLOR[k] + "은 두 배로 세요";
        int n = BONUS[k - C];
        if (k == S_MANY) return "칩 " + MANY + "개부터 " + n + "점 얻어요";
        if (k == S_FEW) return "칩 " + FEW + "개까지 " + n + "점 얻어요";
        if (k == S_TWO) return "두 색뿐이면 " + n + "점 얻어요";
        if (k == S_ALL) return "네 색 다 쥐면 " + n + "점이에요";
        return "내 규칙 남으면 " + n + "점이에요";
    }

    /** What secret rule k gives seat s, which holds the chips ch, when the cnt rules of b stand. */
    static int secretPts(int k, int s, int[] ch, int[] b, int cnt) {
        int all = 0, kinds = 0, mine = 0, worth = 1;
        for (int i = 0; i < cnt; i++) {
            if (byOf(b[i]) == s) mine++;
            if (k < C && fOf(b[i]) == F_WORTH && aOf(b[i]) == k) worth = nOf(b[i]);
        }
        if (k < C) return ch[k] * worth; // once more what the board makes them worth
        for (int c = 0; c < C; c++) {
            all += ch[c];
            if (ch[c] > 0) kinds++;
        }
        return (k == S_MANY ? all >= MANY : k == S_FEW ? all <= FEW : k == S_TWO ? kinds <= 2 : k == S_ALL ? kinds == C : mine > 0) ? BONUS[k - C] : 0;
    }

    /** A rule goes onto a board of cnt rules: the eighth pushes the oldest off. Returns how many stand. */
    static int push(int[] b, int cnt, int r) {
        if (cnt == CAP) {
            System.arraycopy(b, 1, b, 0, CAP - 1);
            cnt--;
        }
        b[cnt] = r;
        return cnt + 1;
    }

    /** What a rule that moves chips does, once, as it goes up. Everyone moves at once: who gives is who had one before anyone moved. */
    static void act(int[][] ch, int f, int a) {
        if (f == F_HAND) {
            boolean[] had = new boolean[P];
            for (int s = 0; s < P; s++) had[s] = ch[s][a] > 0;
            for (int s = 0; s < P; s++) ch[s][a] += (had[(s + P - 1) % P] ? 1 : 0) - (had[s] ? 1 : 0);
            return;
        }
        for (int s = 0; s < P; s++) {
            if (f == F_DROP && ch[s][a] > 0) ch[s][a]--;
            else if (f == F_TAKE && ch[s][a] < MOST) ch[s][a]++;
        }
    }

    /**
     * The score the cnt rules of b (the oldest first) give the chips ch, into out: a chip is 1 unless a rule gives its
     * colour a worth (of two on one colour the later stands), then every other rule adds or takes away. Whoever is level
     * at the top or the bottom all count; nobody is 1등 of a colour nobody has.
     */
    static void tally(int[] out, int[][] ch, int[] b, int cnt) {
        int[] worth = {1, 1, 1, 1}, all = new int[P];
        for (int i = 0; i < cnt; i++) if (fOf(b[i]) == F_WORTH) worth[aOf(b[i])] = nOf(b[i]);
        int most = 0, least = Integer.MAX_VALUE;
        for (int s = 0; s < P; s++) {
            int[] c = ch[s];
            all[s] = c[0] + c[1] + c[2] + c[3];
            out[s] = c[0] * worth[0] + c[1] * worth[1] + c[2] * worth[2] + c[3] * worth[3];
            most = Math.max(most, all[s]);
            least = Math.min(least, all[s]);
        }
        for (int i = 0; i < cnt; i++) {
            int f = fOf(b[i]), a = aOf(b[i]), n = f == F_TOP_LOSE || f == F_MANY_LOSE ? -nOf(b[i]) : nOf(b[i]), top = 0;
            if (f == F_WORTH || f >= F_DROP) continue; // a worth is counted above; a rule that moved chips has done its work
            for (int s = 0; s < P && f <= F_TOP_GAIN; s++) top = Math.max(top, ch[s][a]);
            for (int s = 0; s < P; s++) {
                boolean hit;
                switch (f) {
                    case F_TOP_LOSE:
                    case F_TOP_GAIN: hit = top > 0 && ch[s][a] == top; break;
                    case F_FEW_GAIN: hit = all[s] == least; break;
                    case F_MANY_LOSE: hit = most > 0 && all[s] == most; break;
                    case F_NONE_GAIN: hit = ch[s][a] == 0; break;
                    default: hit = ch[s][0] > 0 && ch[s][1] > 0 && ch[s][2] > 0 && ch[s][3] > 0;
                }
                if (hit) out[s] += n;
            }
        }
    }

    /**
     * Whether a rule goes up on these votes. With sure votes on one side only, or more of them on one side, that side
     * has it. With none, or as many each way, the sure votes are left out and the plain ones counted: level is a no.
     */
    static boolean passes(int yes, int no, int sureYes, int sureNo) {
        if (sureYes != sureNo) return sureYes > sureNo;
        return yes > no;
    }

    /** By the score with the secret rule; level seats share a place. */
    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (fin[s] > fin[seat]) p++;
        return p;
    }

    String note(int seat) {
        return fin[seat] + "점" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return fin[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    String round() {
        return Math.min(turnNo + 1, TURNS) + "/" + TURNS;
    }

    // ---- a turn ----
    private void startTurn() {
        cur = (first + turnNo) % P;
        pend = -1;
        for (int s = 0; s < P; s++) {
            vote[s] = -1;
            table.seal(s, false);
        }
        table.lit(cur);
        time = full = 0;
        phase = P_PICK;
        if (bot[cur] >= 0) {
            job = J_PICK;
            jobI = jobVal = 0;
            jobBest = -1;
            busy = true;
            return;
        }
        table.scores = table.all = false; // the person has something to do: a board that is up comes down
        dF = free(FRAMES - 1, 1);
        dA = 0;
        dK = FILLS - 1;
        draft();
        clock(PICK_T);
        sound(Sound.TOGGLE);
    }

    /** How many turns seat s still has after this one. */
    int turnsLeft(int s) {
        int at = (s - first + P) % P;
        return (at > turnNo ? 1 : 0) + (at + P > turnNo ? 1 : 0);
    }

    /** The turn goes by. */
    void pass() {
        time = full = 0;
        pend = -1;
        logRule[nlog] = -1;
        logVotes[nlog++] = cur;
        table.rumour(who(cur) + " 넘겼어요");
        phase = P_PASS;
        wait = PASS_T;
    }

    /** The seat whose turn it is puts a rule up. The vote waits a little: on the proposer's one word, or on its being read. */
    void propose(int f, int a, int n) {
        time = full = 0;
        used[cur] |= 1 << f;
        pend = rule(f, a, n, cur);
        preview(f, a, n, cur);
        myGain = own(0);
        boolean me = bot[cur] < 0;
        phase = P_TALK;
        wait = me ? TALK_T : SHOW_T;
        hold = me ? HOLD_T : ASK_T;
        pact.talks = me ? 1 : 0;
        sound(Sound.MOVE);
    }

    /** The talk is over (an offer nobody answered is turned down, a 「조금 있다」 is answered for good) and the bots vote, a job. */
    private void startVote() {
        pact.phase(0);
        phase = P_VOTE;
        job = J_VOTE;
        jobSeat = 0;
        busy = true;
    }

    /** Seat s hands its vote in. The sure vote is one a round: a second one counts as plain. */
    void cast(int s, int b) {
        if (b >= V_SURE) {
            if (sure[s]) b &= 1;
            else sure[s] = true;
        }
        vote[s] = b;
        table.seal(s, true);
    }

    private void openVotes() {
        time = full = 0;
        table.open();
        phase = P_OPEN;
    }

    private boolean saidYes(int s) {
        return vote[s] >= 0 && (vote[s] & 1) == 0;
    }

    /** Every vote is open. The rule goes up or not, and each promise that was about this vote is kept or broken by it. */
    void resolve() {
        yes = no = sureYes = sureNo = 0;
        int packed = 0;
        for (int s = 0; s < P; s++) {
            if (vote[s] < 0) continue;
            packed |= (vote[s] + 1) << 3 * s;
            if (vote[s] == V_YES) yes++;
            else if (vote[s] == V_NO) no++;
            else if (vote[s] == V_SURE) sureYes++;
            else sureNo++;
        }
        up = passes(yes, no, sureYes, sureNo);
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            if (!half[p] && pact.from[p] == cur) { // the seat asked was to say yes now
                if (saidYes(pact.to[p])) half[p] = true;
                else pact.settle(p, true, false);
            } else if (half[p] && pact.to[p] == cur) { // and now it is the asker's turn to
                pact.settle(p, saidYes(pact.from[p]), true);
            }
        }
        logRule[nlog] = pend;
        logUp[nlog] = up;
        logVotes[nlog++] = packed;
        table.rumour((bot[cur] < 0 ? "내" : seat(cur)) + " 규칙이 " + (up ? "올랐어요 " : "못 올랐어요 ") + (yes + sureYes) + " 대 " + (no + sureNo));
        if (up) raise(pend);
        phase = P_RESULT;
        wait = RESULT_T;
        sound(up ? Sound.GOOD : Sound.BAD);
    }

    /** Rule r goes up: the eighth pushes the oldest off, and a rule that moves chips moves them now. What a rule did is not undone when it leaves. */
    void raise(int r) {
        nb = push(board, nb, r);
        act(chip, fOf(r), aOf(r));
        tally(pts, chip, board, nb);
    }

    private void next() {
        table.shut();
        if (++turnNo == TURNS) reveal();
        else startTurn();
    }

    /** The round is over: only now does each seat's secret rule count, and they are opened a seat at a time. */
    void reveal() {
        for (int s = 0; s < P; s++) {
            extra[s] = secretPts(secret[s], s, chip[s], board, nb);
            fin[s] = pts[s] + extra[s];
            table.say(s, null);
            table.seal(s, false);
        }
        for (int p = 0; p < pact.np; p++) if (pact.state[p] == Pact.LIVE) pact.state[p] = Pact.OFF; // a yes that never came due
        pact.ui = Pact.U_NONE;
        table.scores = table.all = false; // no key is heard from here on
        table.lit(-1);
        time = full = 0;
        pend = -1;
        phase = P_REVEAL;
        wait = REVEAL_T;
        sound(Sound.BIG);
    }

    private int opened() {
        return phase == P_END ? P : Math.min(P, (REVEAL_T - wait + OPEN_EACH - 1) / OPEN_EACH);
    }

    // ---- what a seat makes of a rule: the chips, the board, the opened votes and its own secret rule ----
    /** Rule (f, a, n) is weighed up: the chips and the board as it would leave them, and what every seat's public score would gain. */
    void preview(int f, int a, int n, int by) {
        for (int s = 0; s < P; s++) for (int c = 0; c < C; c++) tChip[s][c] = chip[s][c];
        System.arraycopy(board, 0, tBoard, 0, CAP);
        tCnt = push(tBoard, nb, rule(f, a, n, by));
        act(tChip, f, a);
        tally(gainPub, tChip, tBoard, tCnt);
        for (int s = 0; s < P; s++) gainPub[s] -= pts[s];
    }

    /** What the rule weighed up would do to what secret rule k (-1 = none) gives seat s. */
    int secretGain(int k, int s) {
        return k < 0 ? 0 : secretPts(k, s, tChip[s], tBoard, tCnt) - secretPts(k, s, chip[s], board, nb);
    }

    /** What the rule weighed up is worth to seat v: its public score and its own secret rule. */
    int own(int v) {
        return gainPub[v] + secretGain(secret[v], v);
    }

    /** Whether a seat that gains {@code mine} by the rule weighed up is for it: it gains more than the other eight do on average. */
    boolean wants(int v, int mine) {
        int others = 0;
        for (int o = 0; o < P; o++) if (o != v) others += gainPub[o];
        return (P - 1) * mine > others;
    }

    /** The secret rule seat v takes seat o to hold, from o's opened votes: the one they fit best by CLEAR or more, never v's own; -1 while none stands out. */
    int guess(int v, int o) {
        // ponytail: nine steps a call and eight calls a fill weighed; keep each seat's three best of tell[] (set in learn()) if 어려움's job has to be shorter
        int best = -1, next = Integer.MIN_VALUE;
        for (int k = 0; k < SECRETS; k++) {
            if (k == secret[v]) continue;
            if (best < 0 || tell[o][k] > tell[o][best]) {
                if (best >= 0) next = tell[o][best];
                best = k;
            } else {
                next = Math.max(next, tell[o][k]);
            }
        }
        return tell[o][best] - next >= CLEAR ? best : -1;
    }

    /** What seat v reckons the rule weighed up is worth to seat o: what everyone sees, and for 어려움 the secret rule it takes o to hold. */
    int reckons(int v, int o) {
        return gainPub[o] + (lvl(v) == HARD ? secretGain(guess(v, o), o) : 0);
    }

    /** Whether seat v expects seat o to say yes to the rule weighed up. */
    boolean expects(int v, int o) {
        return wants(o, reckons(v, o));
    }

    /**
     * Seat v's gain by the rule weighed up against everyone else's, eight times over (so that nothing is divided): above
     * 0 it gains more than the others do on average.
     */
    int rel(int v) {
        int r = (P - 1) * own(v);
        for (int o = 0; o < P; o++) if (o != v) r -= reckons(v, o);
        return r;
    }

    /** Whether what a rule of frame f does, put up now, is likely to be there at the end: it moves chips (done for good), or few enough turns are to come. */
    boolean lasts(int f) {
        return f >= F_DROP || TURNS - 1 - turnNo <= LATE;
    }

    /** Whether seat v may put up the fill in slot i: a frame it has not used, and a slot that is one. */
    boolean open(int v, int i) {
        int f = slotF(i);
        return (used[v] >> f & 1) == 0 && (HAS_COLOR[f] || slotA(i) == 0) && (HAS_N[f] || i % FILLS == 0);
    }

    /**
     * Whether a bot weighs slot i at all. What a rule is worth runs straight with its number, so the number in the
     * middle never beats both ends; and the low end only matters for a colour's worth (0) or when the rule would push
     * another off (then a rule that does little may be the one to put up).
     */
    boolean ends(int i) {
        int f = slotF(i), k = i % FILLS;
        return !HAS_N[f] || k == FILLS - 1 || k == 0 && (f == F_WORTH || nb == CAP);
    }

    /**
     * What putting up the fill in slot i is worth to bot v (0 or less: not worth a turn): its gain against the table's
     * (rel()), cut down when it does not expect the rule to go up. 어려움 also cuts down a rule that will not last.
     */
    int weigh(int v, int i) {
        int f = slotF(i);
        preview(f, slotA(i), value(f, i % FILLS), v);
        int w = (P - 1) * own(v), likely = 0;
        for (int o = 0; o < P; o++) { // rel() and the forecast in one pass
            if (o == v) continue;
            int e = reckons(v, o);
            w -= e;
            if (wants(o, e)) likely++;
        }
        if (lvl(v) == HARD && !lasts(f)) w /= 4;
        return w <= 0 || likely >= NEED ? w : likely == NEED - 1 ? w / 2 : w / 4;
    }

    /** Whom bot v asks for a yes to the rule it has just put up; -1 nobody. A seat it does not expect to say yes, trusted and little hurt first. */
    int ally(int v, int r) {
        if (lvl(v) == EASY && r % 3 != 0) return -1;
        int best = -1, top = 0;
        for (int i = 0; i < P - 1; i++) {
            int t = (v + 1 + (r + i) % (P - 1)) % P;
            if (pact.grudge[v][t] || offers(v, t, null) == 0 || expects(v, t)) continue;
            int w = 4 * pact.trust[v][t] + gainPub[t];
            if (best < 0 || w > top) {
                best = t;
                top = w;
            }
        }
        return best;
    }

    /** The promise that binds seat v's vote on the rule on the table: it took the proposer's offer, or it owes the proposer a yes. -1 if none. */
    int bound(int v) {
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            if (!half[p] && pact.from[p] == cur && pact.to[p] == v || half[p] && pact.to[p] == cur && pact.from[p] == v) return p;
        }
        return -1;
    }

    private boolean keepsWord(int p, int s) {
        judging = true;
        boolean k = pact.keeps(p, s);
        judging = false;
        return k;
    }

    /**
     * Bot v's vote on the rule on the table, {@code r} (0 ~ 99) from the seed. A promise about this vote binds it,
     * kept (yes) or broken (no). 쉬움 votes by a coin. 보통 and 어려움 are for what gains them more than it gains the
     * table (rel()); 보통 spends the sure vote on any big swing, 어려움 only where the vote would go the other way
     * without it and the rule will last.
     */
    int ballot(int v, int r) {
        int p = bound(v);
        if (p >= 0) return keepsWord(p, v) ? V_YES : V_NO;
        if (lvl(v) == EASY) return (r < EASY_YES ? V_YES : V_NO) | (!sure[v] && r % 20 == 7 ? V_SURE : 0);
        int w = rel(v), likely = 0;
        boolean y = w > 0, strong = Math.abs(w) >= SURE_REL && !sure[v];
        if (strong && lvl(v) == HARD) { // only where the vote would go the other way without it
            for (int o = 0; o < P; o++) if (o != v && o != cur && expects(v, o)) likely++;
            strong = (y ? likely + 1 < NEED : likely >= NEED) && lasts(fOf(pend));
        }
        return (y ? V_YES : V_NO) | (strong ? V_SURE : 0);
    }

    /** What seat t's opened vote says of its secret rule, to everyone: for each of the nine, whether a seat holding it would have voted so. */
    void learn(int t) {
        if (vote[t] < 0) return;
        for (int k = 0; k < SECRETS; k++) tell[t][k] += wants(t, gainPub[t] + secretGain(k, t)) == saidYes(t) ? 1 : -1;
    }

    /** The bots' work: the proposer's rule (a fill a call), each vote (a seat a call), and what the opened votes tell (a seat a call), then the count. */
    boolean think() {
        if (job == J_PICK) {
            int v = cur;
            if (jobI == 0) jobR = rnd.nextInt(1000);
            if (lvl(v) == EASY) { // any fill it may, one turn in ten nothing
                int n = 0;
                for (int i = 0; i < SLOTS; i++) if (open(v, i)) n++;
                int k = jobR / 10 % n;
                for (int i = 0; i < SLOTS && jobR % 10 != 0 && jobBest < 0; i++) if (open(v, i) && k-- == 0) jobBest = i;
            } else {
                while (jobI < SLOTS) {
                    int i = (jobI++ + jobR) % SLOTS; // from a slot the seed picks, so that fills worth the same take turns
                    if (!open(v, i) || !ends(i)) continue;
                    int w = weigh(v, i);
                    if (w > jobVal) {
                        jobVal = w;
                        jobBest = i;
                    }
                    break;
                }
                if (jobI < SLOTS) return false;
            }
            if (jobBest < 0) {
                pass();
                return true;
            }
            int f = slotF(jobBest);
            propose(f, slotA(jobBest), value(f, jobBest % FILLS));
            int t = ally(v, jobR);
            if (t >= 0) pact.ask(v, t, OFFER);
            return true;
        }
        if (job == J_VOTE) {
            while (jobSeat < P && (jobSeat == cur || bot[jobSeat] < 0)) jobSeat++; // the person votes with a key
            if (jobSeat < P) {
                cast(jobSeat, ballot(jobSeat, rnd.nextInt(100)));
                jobSeat++;
                return false;
            }
            if (bot[0] < 0 && cur != 0) {
                choice = bound(0) >= 0 || myGain > 0 ? V_YES : V_NO;
                table.scores = table.all = false;
                clock(VOTE_T);
            } else {
                openVotes();
            }
            return true;
        }
        if (jobSeat < P) {
            learn(jobSeat++);
            return false;
        }
        resolve();
        return true;
    }

    // ---- the promise (Pact.Host) ----
    private boolean tied(int a, int b) {
        for (int p = 0; p < pact.np; p++) {
            int st = pact.state[p], f = pact.from[p], t = pact.to[p];
            if ((st == Pact.LIVE || st == Pact.ASKED || st == Pact.WAITING) && (f == a && t == b || f == b && t == a)) return true;
        }
        return false;
    }

    /** Only the proposer, while its rule waits for the vote, and only to a seat that still has a turn in which the yes can be given back. */
    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to] || phase != P_TALK || from != cur || turnsLeft(to) == 0 || tied(from, to)) return 0;
        if (out != null) out[0] = OFFER;
        return 1;
    }

    /**
     * The seat asked: a yes now is worth what the rule does to it and the yes to come (FAVOUR). When the game asks
     * whether a word is kept (judging), keeping is worth just that; for the asker, whose yes comes due on the other's
     * rule, what that rule does to it.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (!keep) return 0;
        if (asker) return judging ? own(seat) : 1;
        int g = own(seat) + FAVOUR;
        return judging ? g : g > 0 ? 2 : g == 0 ? 0 : g == -1 ? -1 : -3;
    }

    public void apply(int p) {}

    public String say(int offer, int told) {
        return "찬성해 줘요 다음엔 내가 해 줄게요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- the person ----
    /** The next frame after f, going d, that the person has not put up yet. */
    private int free(int f, int d) {
        for (int k = 0; k < FRAMES; k++) {
            f = (f + d + FRAMES) % FRAMES;
            if ((used[0] >> f & 1) == 0) break;
        }
        return f;
    }

    private int draftRule() {
        return rule(dF, HAS_COLOR[dF] ? dA : 0, value(dF, dK), 0);
    }

    /** The rule the person is filling in is weighed up, to show what it would do to the person's score. */
    private void draft() {
        int r = draftRule();
        preview(fOf(r), aOf(r), nOf(r), 0);
        myGain = own(0);
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_REVEAL) return;
        if (code == '7') act = FIRE; // 5 under a key the result card does not hear
        if (pact.key(code, act)) return;
        if (table.key(code)) return;
        if (phase == P_PICK && cur == 0) {
            if (act == FIRE) {
                int r = draftRule();
                propose(fOf(r), aOf(r), nOf(r));
                return;
            }
            if (code == '1') {
                pass();
                return;
            }
            if (act == UP || act == DOWN) dF = free(dF, act == UP ? -1 : 1);
            else if (act == LEFT) dA = (dA + 1) % C;
            else if (act == RIGHT) dK = (dK + 1) % FILLS;
            else return;
            draft();
            sound(Sound.MOVE);
        } else if (phase == P_TALK && cur == 0) {
            if (act == FIRE) startVote(); // nothing (more) to say: on to the vote
        } else if (phase == P_VOTE && time > 0) {
            int n = sure[0] ? 2 : 4;
            if (act == UP || act == LEFT) choice = (choice % n + n - 1) % n;
            else if (act == DOWN || act == RIGHT) choice = (choice + 1) % n;
            else if (act == FIRE) hand(choice);
        }
    }

    private void hand(int b) {
        cast(0, b);
        openVotes();
    }

    void tick() {
        pact.tick();
        if (phase == P_PICK) {
            if (timeUp()) pass(); // out of time: the turn goes by
        } else if (phase == P_PASS || phase == P_RESULT) {
            if (--wait <= 0) next();
        } else if (phase == P_TALK) {
            if (pact.talking() && hold > 0) hold--; // the talk is heard out first, for a while
            else if (--wait <= 0) startVote();
        } else if (phase == P_VOTE) {
            if (timeUp()) hand(choice & 1); // out of time: the plain vote of the side that is lit
        } else if (phase == P_OPEN) {
            if (!table.opening()) return;
            job = J_TELL;
            jobSeat = 0;
            busy = true;
        } else if (phase == P_REVEAL) {
            wait--;
            boolean tempers = REVEAL_T - wait > TEMPER_AT;
            for (int s = 0; s < opened(); s++) table.say(s, tempers && bot[s] >= 0 ? Pact.TEMPERS[pact.temper[s]] : fin[s] + "점");
            if (wait <= 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    // ---- painting ----
    /** A seat's chips of colour k: a square of the colour with how many on it. */
    private static void chips(Graphics g, int x, int y, int k, int n) {
        g.setColor(Ui.HUE[k]);
        g.fillRect(x, y, 10, 12);
        g.setColor(Ui.INK);
        g.drawString("" + n, x + 5, y, TC);
    }

    /** Whether seat s's vote is still face down. */
    private boolean hidden(int s) {
        return phase == P_VOTE || phase == P_OPEN && s >= table.opened();
    }

    /** One rule as a line: who put it up, its colour, its text. */
    private void ruleLine(Graphics g, int y, int r, int color) {
        face(g, byOf(r), 12, y + 6, 5);
        int f = fOf(r);
        if (HAS_COLOR[f]) {
            g.setColor(Ui.HUE[aOf(r)]);
            g.fillRect(22, y + 2, 8, 8);
        }
        g.setColor(color);
        g.drawString(text(f, aOf(r), nOf(r)), 34, y, TL);
    }

    private String verdict() {
        if (sureYes != sureNo) return sureYes > sureNo ? (sureNo == 0 ? "꼭 찬성이 있어 올랐어요" : "꼭 찬성이 많아 올랐어요") : sureYes == 0 ? "꼭 반대가 있어 못 올라요" : "꼭 반대가 많아 못 올라요";
        if (sureYes > 0) return "꼭 표 빼고 세서 " + (up ? "올랐어요" : "못 올라요");
        return up ? "찬성이 많아 올랐어요" : yes == no ? "같아서 못 올라요" : "반대가 많아 못 올라요";
    }

    private void paintBoard(Graphics g, int y, int w, boolean me) {
        boolean mine = me && cur == 0, shown = mine && phase == P_PICK || phase >= P_TALK && phase <= P_OPEN;
        String a = phase == P_PICK ? (mine ? "내 차례예요" : who(cur) + " 규칙을 골라요") : phase == P_PASS ? who(cur) + " 넘겼어요" : phase == P_OPEN ? "표를 열어요" : phase == P_RESULT ? verdict() : who(cur) + " 낸 규칙이에요";
        g.setColor(phase != P_RESULT ? Ui.TEXT : up ? GOOD : BAD);
        Arcade.bold(g, a, 8, y, TL);
        if (phase == P_RESULT) {
            g.setColor(Ui.SUB);
            g.drawString((yes + sureYes) + " 대 " + (no + sureNo), w - 8, y, TR);
        } else if (me && shown) { // what the rule shown would do to the person's score, its secret rule counted in
            g.setColor(myGain > 0 ? Ui.ACCENT : myGain < 0 ? BAD : Ui.SUB);
            g.drawString(myGain > 0 ? "나는 " + myGain + "점 올라요" : myGain < 0 ? "나는 " + -myGain + "점 내려요" : "나는 그대로예요", w - 8, y, TR);
        }
        if (shown || phase == P_RESULT) {
            Ui.pill(g, 4, y + 12, w - 8, 14, Ui.RAISED);
            ruleLine(g, y + 13, phase == P_PICK ? draftRule() : pend, Ui.ACCENT);
        }
        for (int i = 0; i < CAP; i++) {
            int ry = y + 27 + i * 13;
            if (i >= nb) {
                g.setColor(Ui.FAINT);
                g.drawString("" + (i + 1), 12, ry, TC);
                continue;
            }
            ruleLine(g, ry, board[i], fOf(board[i]) >= F_DROP ? Ui.SUB : Ui.TEXT); // a rule that moved chips has done its work
            if (i == 0 && nb == CAP && shown) {
                g.setColor(WARN);
                g.drawString("곧 내려요", w - 8, ry, TR);
            }
        }
    }

    private void paintReveal(Graphics g, int y, int w) {
        for (int s = 0; s < opened(); s++) {
            int ry = y + s * 13;
            face(g, s, 12, ry + 6, 5);
            g.setColor(s == 0 ? Ui.ACCENT : Ui.TEXT);
            g.drawString(secretText(secret[s]), 22, ry, TL);
            g.setColor(extra[s] > 0 ? GOOD : Ui.SUB);
            g.drawString(extra[s] + "점", w - 8, ry, TR);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, live = phase < P_REVEAL;
        table.paint(g, top);
        for (int s = 0; s < P; s++) {
            int[] c = table.cell(s, top);
            if (table.said(s) == null) for (int k = 0; k < C; k++) chips(g, c[0] + 2 + k * 11, c[1] + 25, k, chip[s][k]);
            if (!live) continue;
            boolean down = vote[s] >= 0 && hidden(s);
            if (!sure[s] || down && vote[s] >= V_SURE) { // the sure vote is still in hand, as far as anyone can see
                g.setColor(Ui.ACCENT);
                g.fillRect(c[0] + 4, c[1] + 4, 4, 4);
            }
            if (vote[s] < 0 || down) continue;
            Ui.pill(g, c[0] + 3, c[1] + 4, 13, 14, saidYes(s) ? GOOD : BAD);
            g.setColor(Ui.INK);
            g.drawString(saidYes(s) ? "찬" : "반", c[0] + 9, c[1] + 5, TC);
            if (vote[s] < V_SURE) continue;
            Ui.pill(g, c[0] + c[2] - 16, c[1] + 4, 13, 14, Ui.ACCENT);
            g.setColor(Ui.INK);
            g.drawString("꼭", c[0] + c[2] - 10, c[1] + 5, TC);
        }
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        if (live) paintBoard(g, y, w, me);
        else paintReveal(g, y, w);
        // what is the person's: its secret rule, and what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, secretText(secret[0]), 30, my + 6, TL);
        g.setColor(Ui.SUB);
        g.drawString("나만의 규칙", w - 10, my + 6, TR);
        String info = null, keys;
        boolean lit = false;
        if (!live) {
            boolean all = opened() == P;
            info = "나만의 규칙을 밝혀요";
            keys = all ? "나는 " + fin[0] + "점 " + place(0) + "등이에요" : "저마다 제 점수에 더해요";
        } else if (me && phase == P_PICK && cur == 0) {
            info = "틀을 고르고 빈칸을 채워요";
            keys = "2 8 틀  4 색  6 수  5 내기  1 넘김";
            lit = true;
        } else if (me && phase == P_TALK && cur == 0) {
            info = pact.talks > 0 ? "찬성을 부탁할 수 있어요" : "곧 표를 받아요";
            keys = "* 말 걸기  5 바로 표 받기";
            lit = true;
        } else if (me && phase == P_VOTE && time > 0) {
            for (int i = 0; i < (sure[0] ? 2 : 4); i++) {
                boolean on = choice == i;
                Ui.pill(g, 6 + i * 57, my + 21, 54, lineH + 3, on ? Ui.ACCENT : Ui.RAISED);
                g.setColor(on ? Ui.INK : Ui.TEXT);
                g.drawString(i == 0 ? "찬성" : i == 1 ? "반대" : i == 2 ? "꼭 찬성" : "꼭 반대", 33 + i * 57, my + 23, TC);
            }
            keys = bound(0) >= 0 ? pact.with(cur) + " 찬성하기로 약속했어요" : "2 8 고르기  5 표 내기";
            lit = true;
        } else {
            info = sure[0] ? "꼭 표는 이미 썼어요" : "꼭 표가 한 번 남았어요";
            keys = "# 점수판  0 소문";
        }
        g.setColor(Ui.TEXT);
        if (info != null) g.drawString(info, w / 2, my + 23, TC);
        g.setColor(lit ? Ui.ACCENT : Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        // an answer (a pill) is kept above the person's band: that band holds the vote buttons
        if (!table.paintOver(g, this, top, bottom, pts, "점")) pact.paint(g, Table.boardTop(top), pact.ui == Pact.U_SAY ? Table.mineTop(bottom) : bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "아홉 명이 칩 네 개씩 받아요", "칩 하나는 1점이에요", "차례마다 한 명이 규칙을 내고", "나머지 여덟이 표를 내요", "오른 규칙이 점수를 바꿔요", "두 바퀴 뒤 점수로 겨뤄요"},
            {"표", "찬성이 반대보다 많아야 올라요", "넷 대 넷이면 안 올라요", "꼭 찬성은 혼자서도 올리고", "꼭 반대는 혼자서도 막아요", "둘이 부딪히면 많은 쪽이 이기고", "같으면 꼭 표를 빼고 세요", "꼭 표는 한 판에 한 번뿐이에요"},
            {"오른 규칙", "규칙은 일곱 개까지 올라요", "여덟째가 오르면", "가장 오래된 것이 내려가요", "칩을 옮기는 규칙은", "오를 때 바로 한 번 해요", "내려가도 되돌리지 않아요"},
            {"읽는 법", "1등은 가장 많은 사람이고", "꼴찌는 가장 적은 사람이에요", "여럿이 같으면 모두예요", "다음 사람은 자리 띠의", "바로 다음 자리예요", "같은 색 값은 나중 것이 이겨요", "노란 점은 남은 꼭 표예요"},
            {"나만의 규칙과 약속", "나만의 규칙은 나만 봐요", "끝에 내 점수에 더해져요", "규칙을 낸 뒤 * 로 부탁하면", "받은 사람이 찬성해 주고", "나는 그 사람의 다음 규칙에", "찬성해요. 표는 모두 열려요"},
            {"키와 시간", "내 차례: 2 8 틀, 4 색, 6 수", "5 내기, 1 넘기기", "표: 2 8 고르고 5", "# 점수판, 0 소문, * 말 걸기", "차례 15초, 표 8초가 지나면", "넘기거나 켜진 쪽 표를 내요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        for (int k = 0; k < C; k++) chips(g, cx - 29 + k * 16, y + 2, k, 1);
        return 18;
    }
}
