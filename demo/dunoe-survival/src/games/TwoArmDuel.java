/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 양팔 대결 (G54), five against five on the shared table: the person and four bots (the upper row of seats)
 * against five bots (the lower row). Each side has ten weapons: 칼 four, 쌍칼 one, 방패 three, 맨손 two. Every
 * seat wears two of them, one on the right arm and one on the left, in secret and for the whole round. Each side
 * has one 대장, known to that seat alone.
 *
 * The sides take turns, one seat a turn. The seat whose turn it is says whom it strikes, with which arm and with
 * what (칼 or 쌍칼), or lets the turn go. It only says so: nothing is shown. The struck seat may say that one of
 * its arms is a 방패 and blocks. Whatever has just been said, the other side may doubt it: then that arm is
 * opened and stays open. If the word was false the one who said it leaves; if it was true the doubter leaves.
 * A strike that is not blocked puts the struck seat out. A 방패 that has been struck three times is used up,
 * and a 쌍칼 strikes twice, so it wears a 방패 by two. The side whose 대장 leaves has lost at once. After sixty
 * turns the side with more seats left wins. The places: the winning side, the seats still in first, then the
 * losing side.
 *
 * The bots know their own two arms and whether they are the 대장, and besides that only what everybody knows:
 * the arms that were opened, what was said of which arm, how often an arm blocked, who let turns go. From the
 * ten weapons of a side less the ones opened they count how likely a word is true (likely): how likely the seat
 * has such a weapon at all, against how often a seat without one says so anyway. 쉬움 says what is true nearly
 * always, gives up seven times in ten when it has no 방패, and doubts now and then for no reason. 보통 says a
 * 칼 it does not have four times in ten (never as 대장) and a 방패 it does not have nearly always, and doubts a
 * word it holds unlikely: a second 방패 on the same seat, a weapon of which all are open. 어려움 doubts sooner,
 * says a 칼 it does not have more often, strikes at the seat that is nearest to having no block left (then at
 * whoever let most turns go: a 대장 keeps quiet), and when it is not the 대장 lets a turn go now and then
 * although it has a 칼: it draws the strikes that look for the 대장.
 *
 * What differs from the plan (세부기획 문서의 G54 절), and what it left open:
 * - The seats are on the shared table: the person's side is the upper row, the other side the lower one (the
 *   plan has the other side on top). A seat's line on the strip is its two arms, right then left: ? unopened,
 *   a letter once opened, and behind it how often that arm blocked.
 * - Only the other side doubts (the plan says anybody: a seat doubting its own side could only lose a seat).
 *   The person is asked first and has 5 s; then the bots of that side, the one the word is about first.
 * - Letting a turn go is the key *, not #: # is the table's score board. 9 says and settles like 5, on the
 *   person's turn and when blocking (not in the doubt window): a list of keys can play a round with 9 and *.
 * - A 쌍칼 on a 방패 that has one strike left is still blocked, and the 방패 is used up.
 * - The plan names no time for a turn and no end for a round nobody wins: a turn is 20 s (then it is let go),
 *   blocking 10 s (then a 방패 of one's own is said, else none), sixty turns in all.
 * - An arm that is open can be said only as what it is, and is not doubted.
 */

import javax.microedition.lcdui.Graphics;

final class TwoArmDuel extends Game {
    static final int SIDE = 5, P = 2 * SIDE, LIMIT = 60, WORN = 3;
    static final int BLADE = 0, TWIN = 1, SHIELD = 2, BARE = 3;
    /** How many of each a side has. */
    static final int[] COUNT = {4, 1, 3, 2};
    static final String[] WEAPON = {"칼", "쌍칼", "방패", "맨손"}, LETTER = {"칼", "쌍", "방", "맨"}, IS = {"이에요", "이에요", "예요", "이에요"};
    static final String[] ARM = {"오른팔", "왼팔"};
    static final int P_PICK = 0, P_TURN = 1, P_SAID = 2, P_ASK = 3, P_OPENED = 4, P_BLOCK = 5, P_BSAID = 6, P_HIT = 7, P_PASS = 8, P_REVEAL = 9, P_END = 10;
    static final int PICK_T = 200, TURN_T = 200, ASK_T = 50, BLOCK_T = 100, SAY_T = 15, SHOW_T = 20, PASS_T = 8, END_T = 40;
    /** In 1000, by level: how often a seat without a 칼 says one (never as 대장 above 쉬움), and how often a struck seat without a 방패 says one. */
    static final int[] BLUFF = {100, 400, 700}, FEINT = {300, 850, 1000};
    /** What the bots take for granted of everyone, by weapon: how often in 1000 a seat that has none says one anyway. */
    static final int[] SAID_ANYWAY = {400, 100, 700, 0};
    /** A word less likely than this, in 1000, is doubted (보통, 어려움; as 대장: SURE). 쉬움 doubts WHIM times in 1000 whatever the word. */
    static final int[] TRUST = {0, 300, 450};
    static final int SURE = 100, WHIM = 15;
    /** How often in 1000 어려움, not the 대장, lets a turn go with a 칼 in hand. */
    static final int DECOY = 200;
    private static final int J_NONE = 0, J_ACT = 1, J_DOUBT = 2, J_BLOCK = 3;

    final Table table = new Table(P);
    /** Hidden: per seat its right and left arm, and each side's 대장. */
    final int[][] arm = new int[P][2];
    final int[] captain = new int[2];
    /** What everybody knows: the arms opened, how often each arm blocked, what was last said of it (-1 = nothing), who is out. */
    final boolean[][] open = new boolean[P][2];
    final int[][] hits = new int[P][2], claimed = new int[P][2];
    final boolean[] gone = new boolean[P];
    /** Per seat: the turns it let go, the strikes it said, the turn it was last in (the score board's number). */
    final int[] passes = new int[P], spoke = new int[P], lasted = new int[P];
    /** Per side: the seat whose turn comes next. */
    final int[] next = new int[2];
    /** The turn: whose side, who, whom, the arm and weapon said, the arm said to block (-1 = none), what that arm was said to be before. */
    int phase, turns, side, actor, target, aArm, aWeapon, bArm, was;
    /** A doubt: who, who leaves, whether the word was false. blocking = the word in question is the 방패. winner: a side, 2 = level, -1 = not yet. */
    int doubter, loser, winner, wait;
    boolean blocking, lied;

    // The person's keys: the weapons left to pick, the one picked first, the seats to strike, the words to choose from.
    final int[] left = new int[4], foes = new int[SIDE], opts = new int[4];
    int picked, cur, nfoes, nopts, tcur, ocur;

    private int job;
    private final int[] pool = new int[P];

    int id() {
        return 54;
    }

    int tags() {
        return tags(MIND, 0, BUNDLE2);
    }

    String name() {
        return "양팔 대결";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND[MIND - 1]);
        g.fillRoundRect(cx + 1, cy - 8, 9, 12, 4, 4);
        g.fillTriangle(cx + 1, cy + 2, cx + 10, cy + 2, cx + 5, cy + 9);
        g.setColor(Ui.PAPER);
        g.fillRect(cx - 7, cy - 9, 3, 13);
        g.setColor(Ui.SUB);
        g.fillRect(cx - 9, cy + 4, 7, 2);
        g.fillRect(cx - 6, cy + 6, 2, 4);
    }

    // ---- the rules ----
    /** Whether seat s may say that arm a is a 방패 and blocks: not used up, and not open as something else. */
    boolean canSay(int s, int a) {
        return hits[s][a] < WORN && (!open[s][a] || arm[s][a] == SHIELD);
    }

    /** The arm of seat s that is a 방패 and can still block, or -1. */
    int truthGuard(int s) {
        for (int a = 0; a < 2; a++) if (arm[s][a] == SHIELD && hits[s][a] < WORN) return a;
        return -1;
    }

    int left(int sd) {
        int n = 0;
        for (int s = sd * SIDE; s < sd * SIDE + SIDE; s++) if (!gone[s]) n++;
        return n;
    }

    void begin() {
        table.clear();
        for (int s = 0; s < P; s++) {
            gone[s] = false;
            passes[s] = spoke[s] = lasted[s] = 0;
            for (int a = 0; a < 2; a++) {
                arm[s][a] = BARE;
                hits[s][a] = 0;
                claimed[s][a] = -1;
                open[s][a] = false;
            }
        }
        captain[0] = captain[1] = winner = actor = target = doubter = loser = bArm = was = picked = -1;
        next[0] = 0;
        next[1] = SIDE;
        turns = side = aArm = aWeapon = wait = cur = tcur = ocur = nfoes = nopts = 0;
        blocking = lied = false;
        job = J_NONE;
        for (int w = 0; w < 4; w++) left[w] = COUNT[w];
        strip();
        if (bot[0] < 0) {
            phase = P_PICK;
            clock(PICK_T);
        } else {
            deal(-1, -1);
        }
    }

    private int take(int n, int w) {
        for (int i = 0; i < n; i++) {
            if (pool[i] != w) continue;
            pool[i] = pool[n - 1];
            return n - 1;
        }
        return n;
    }

    /**
     * The weapons are shared out: the person's two come off the side's ten first (right arm, left arm; -1 = the
     * person's seat is dealt like any other), the rest goes round at random. Then each side's 대장 and who begins.
     */
    void deal(int right, int other) {
        for (int sd = 0; sd < 2; sd++) {
            int n = 0, s = sd * SIDE;
            for (int w = 0; w < 4; w++) for (int i = 0; i < COUNT[w]; i++) pool[n++] = w;
            if (sd == 0 && right >= 0) {
                n = take(take(n, right), other);
                arm[0][0] = right;
                arm[0][1] = other;
                s = 1;
            }
            for (int i = n - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = pool[i];
                pool[i] = pool[j];
                pool[j] = t;
            }
            for (int k = 0; k < n; k += 2, s++) {
                arm[s][0] = pool[k];
                arm[s][1] = pool[k + 1];
            }
            captain[sd] = sd * SIDE + rnd.nextInt(SIDE);
        }
        side = rnd.nextInt(1000) & 1;
        sound(Sound.START);
        startTurn();
    }

    private void job(int j) {
        job = j;
        busy = true;
    }

    /** The next seat of the side whose turn it is: a job for a bot, the clock and the choices for the person. After LIMIT turns the round is counted out. */
    void startTurn() {
        if (turns == LIMIT) {
            int a = left(0), b = left(1);
            winner = a > b ? 0 : b > a ? 1 : 2;
            reveal();
            return;
        }
        turns++;
        int base = side * SIDE, s = next[side];
        while (gone[s]) s = base + (s - base + 1) % SIDE;
        next[side] = base + (s - base + 1) % SIDE;
        for (int i = 0; i < P; i++) if (!gone[i]) lasted[i] = turns;
        actor = s;
        target = doubter = loser = bArm = was = -1;
        blocking = lied = false;
        table.lit(actor);
        phase = P_TURN;
        if (bot[actor] >= 0) {
            job(J_ACT);
            return;
        }
        clock(TURN_T);
        nfoes = nopts = tcur = ocur = 0;
        for (int f = SIDE; f < P; f++) if (!gone[f]) foes[nfoes++] = f;
        // The words to choose from: an unopened arm may be called a 칼 or a 쌍칼, an open one only what it is. The cursor starts on a true word.
        boolean found = false;
        for (int a = 0; a < 2; a++) {
            for (int w = BLADE; w <= TWIN; w++) {
                if (open[0][a] && arm[0][a] != w) continue;
                if (arm[0][a] == w && !found) {
                    found = true;
                    ocur = nopts;
                }
                opts[nopts++] = a * 2 + w;
            }
        }
    }

    private void nextTurn() {
        side = 1 - side;
        startTurn();
    }

    /** Seat s lets its turn go. */
    void pass(int s) {
        passes[s]++;
        table.rumour(who(s) + " 차례를 넘겼어요");
        time = full = 0;
        phase = P_PASS;
        wait = PASS_T;
        sound(Sound.TOGGLE);
    }

    /** Seat s says it strikes seat t with arm a, a weapon w (칼 or 쌍칼). */
    void strike(int s, int t, int a, int w) {
        target = t;
        aArm = a;
        aWeapon = w;
        was = claimed[s][a];
        claimed[s][a] = w;
        spoke[s]++;
        blocking = false;
        table.rumour(who(s) + " " + seat(t) + "에게 " + WEAPON[w] + "을 들었어요");
        time = full = 0;
        phase = P_SAID;
        wait = SAY_T;
        sound(Sound.MOVE);
    }

    /** The word just said may be doubted by the other side: the person first, then its bots. An open arm is what it is. */
    private void askDoubt() {
        int sp = blocking ? target : actor;
        if (open[sp][blocking ? bArm : aArm]) {
            stands();
        } else if (sp >= SIDE && bot[0] < 0 && !gone[0]) {
            phase = P_ASK;
            clock(ASK_T);
        } else {
            job(J_DOUBT);
        }
    }

    /** Seat d doubts the word: the arm is opened, and whoever was wrong leaves. */
    void doubt(int d) {
        int sp = blocking ? target : actor, a = blocking ? bArm : aArm;
        doubter = d;
        open[sp][a] = true;
        lied = arm[sp][a] != (blocking ? SHIELD : aWeapon);
        loser = lied ? sp : d;
        table.rumour(who(d) + " 의심했어요, " + (lied ? "거짓말" : "참말") + "이었어요");
        leave(loser);
        time = full = 0;
        phase = P_OPENED;
        wait = SHOW_T;
    }

    /** Nobody doubted the word: the strike goes on to the struck seat, the block takes the strike. */
    void stands() {
        if (blocking) hitShield();
        else toBlock();
    }

    private void toBlock() {
        table.lit(target);
        phase = P_BLOCK;
        if (bot[target] >= 0) {
            job(J_BLOCK);
            return;
        }
        clock(BLOCK_T);
        int truth = truthGuard(0);
        nopts = ocur = 0;
        for (int a = 0; a < 2; a++) {
            if (!canSay(0, a)) continue;
            if (a == truth) ocur = nopts;
            opts[nopts++] = a + 1;
        }
        if (truth < 0) ocur = nopts;
        opts[nopts++] = 0;
    }

    /** The struck seat t says arm a is a 방패 and blocks, or (a = -1) does not block and is out. */
    void guard(int t, int a) {
        time = full = 0;
        if (a < 0) {
            bArm = -1;
            table.rumour(who(t) + " 못 막았어요");
            leave(t);
            phase = P_HIT;
            wait = SHOW_T;
            return;
        }
        bArm = a;
        was = claimed[t][a];
        claimed[t][a] = SHIELD;
        blocking = true;
        table.rumour(who(t) + " " + ARM[a] + " 방패로 막았어요");
        phase = P_BSAID;
        wait = SAY_T;
        sound(Sound.TOGGLE);
    }

    /** The block holds: the arm takes one strike of a 칼, two of a 쌍칼, and is used up at WORN. */
    private void hitShield() {
        hits[target][bArm] = Math.min(WORN, hits[target][bArm] + (aWeapon == TWIN ? 2 : 1));
        strip();
        time = full = 0;
        phase = P_HIT;
        wait = SHOW_T;
        sound(Sound.MOVE);
    }

    private void leave(int s) {
        gone[s] = true;
        table.out(s);
        if (s == captain[s / SIDE]) winner = 1 - s / SIDE;
        strip();
        sound(s < SIDE ? Sound.BAD : Sound.GOOD);
        buzz(40);
    }

    private void afterOpen() {
        if (winner >= 0) reveal();
        else if (lied || !blocking && gone[target]) nextTurn();
        else stands();
    }

    private void reveal() {
        for (int s = 0; s < P; s++) open[s][0] = open[s][1] = true;
        strip();
        table.lit(-1);
        time = full = 0;
        phase = P_REVEAL;
        wait = END_T;
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || table.key(code)) return;
        boolean star = code == '*', go = act == FIRE && !star || code == '9'; // 9 says and settles like 5: the result card does not hear it
        int d = star || code == '9' ? 0 : act == UP || act == LEFT ? -1 : act == DOWN || act == RIGHT ? 1 : 0;
        if (phase == P_PICK) {
            if (d != 0) {
                do cur = (cur + d + 4) % 4; while (left[cur] == 0);
                sound(Sound.MOVE);
            } else if (act == FIRE && !star) {
                if (picked < 0) {
                    picked = cur;
                    left[cur]--;
                    while (left[cur] == 0) cur = (cur + 1) % 4;
                    sound(Sound.TOGGLE);
                } else {
                    time = full = 0;
                    deal(picked, cur);
                }
            }
        } else if (phase == P_TURN && actor == 0) {
            if (star) {
                pass(0);
            } else if (act == LEFT || act == RIGHT) {
                tcur = (tcur + (act == LEFT ? nfoes - 1 : 1)) % nfoes;
                sound(Sound.MOVE);
            } else if (d != 0 && nopts > 0) {
                ocur = (ocur + d + nopts) % nopts;
                sound(Sound.MOVE);
            } else if (go && nopts > 0) {
                strike(0, foes[tcur], opts[ocur] >> 1, opts[ocur] & 1);
            }
        } else if (phase == P_ASK) {
            if (star) {
                time = full = 0;
                job(J_DOUBT);
            } else if (act == FIRE) {
                doubt(0);
            }
        } else if (phase == P_BLOCK && target == 0) {
            if (d != 0) {
                ocur = (ocur + d + nopts) % nopts;
                sound(Sound.MOVE);
            } else if (go) {
                guard(0, opts[ocur] - 1);
            }
        }
    }

    void tick() {
        if (phase == P_PICK) {
            if (!timeUp()) return;
            if (picked < 0) {
                deal(-1, -1);
            } else { // one was picked: the other is drawn from the nine weapons left
                int r = rnd.nextInt(P - 1), w = 0;
                while (r >= left[w]) r -= left[w++];
                deal(picked, w);
            }
        } else if (phase == P_TURN) {
            if (bot[actor] < 0 && timeUp()) pass(actor);
        } else if (phase == P_SAID || phase == P_BSAID) {
            if (--wait == 0) askDoubt();
        } else if (phase == P_ASK) {
            if (timeUp()) job(J_DOUBT);
        } else if (phase == P_OPENED) {
            if (--wait == 0) afterOpen();
        } else if (phase == P_BLOCK) {
            if (bot[target] < 0 && timeUp()) guard(target, truthGuard(target));
        } else if (phase == P_HIT || phase == P_PASS) {
            if (--wait > 0) return;
            if (winner >= 0) reveal();
            else nextTurn();
        } else if (phase == P_REVEAL && --wait == 0) {
            phase = P_END;
            over = true;
        }
    }

    // ---- the bots ----
    /** One decision a call. A decision may open the next job (nobody doubts, so the struck bot answers): then the job is not finished. */
    boolean think() {
        int j = job, r = rnd.nextInt(1000);
        job = J_NONE;
        if (j == J_ACT) {
            int m = plans(actor, r, rnd.nextInt(1000));
            if (m < 0) pass(actor);
            else strike(actor, m & 15, m >> 4 & 1, m >> 5);
        } else if (j == J_BLOCK) {
            guard(target, guards(target, r));
        } else if (j == J_DOUBT) { // the seat the word is about first, then the rest of its side
            int base = blocking ? actor / SIDE * SIDE : target / SIDE * SIDE, first = blocking ? actor : target;
            for (int k = 0; k <= SIDE; k++) {
                int c = k == 0 ? first : base + k - 1;
                if (k > 0 && c == first || gone[c] || bot[c] < 0) continue;
                if (doubts(c, k == 0 ? r : rnd.nextInt(1000))) {
                    doubt(c);
                    return true;
                }
            }
            stands();
        }
        return job == J_NONE;
    }

    /**
     * How likely, in 1000, the word «arm a of seat sp is a w» is true, to seat v. An open arm is known. Otherwise
     * v counts: of that side's w, less the ones opened (and v's own, on its own side), over the arms still
     * unopened, how likely the seat has one to say (on either arm, if both are unopened); and a seat that has
     * none says so anyway about SAID_ANYWAY[w] times in 1000. Above 쉬움 a word against what was said of that arm
     * before is not believed, and a seat whose other arm was called w already needs a second w. 어려움 also
     * thinks a third as much of a word when other seats of that side called arms w as often as there are w left.
     */
    int likely(int v, int sp, int a, int w) {
        if (open[sp][a]) return arm[sp][a] == w ? 1000 : 0;
        int base = sp / SIDE * SIDE, lvl = bot[v], unknown = 0, rem = COUNT[w], said = 0, p;
        for (int s = base; s < base + SIDE; s++) {
            for (int i = 0; i < 2; i++) {
                if (open[s][i] || s == v) {
                    if (arm[s][i] == w) rem--;
                } else {
                    unknown++;
                    if (s != sp && claimed[s][i] == w) said++;
                }
            }
        }
        if (rem <= 0 || lvl != EASY && was >= 0 && was != w) return 0;
        if (lvl != EASY && !open[sp][1 - a] && claimed[sp][1 - a] == w) p = 1000 * (rem - 1) / (unknown - 1);
        else if (open[sp][1 - a]) p = 1000 * rem / unknown;
        else p = 1000 - 1000 * (unknown - rem) * (unknown - rem - 1) / (unknown * (unknown - 1));
        if (lvl == HARD && said >= rem) p /= 3;
        return p == 0 ? 0 : 1000 * p / (p + (1000 - p) * SAID_ANYWAY[w] / 1000);
    }

    /**
     * Whether bot c doubts the word just said, on the draw r (0 ~ 999). A struck seat that has no arm left to say
     * loses nothing by a doubt. Otherwise 쉬움 doubts now and then, whatever the word; 보통 and 어려움 doubt a word
     * they hold less likely than TRUST, and as 대장 only one that is nearly sure to be false.
     */
    boolean doubts(int c, int r) {
        int lvl = bot[c], q = likely(c, blocking ? target : actor, blocking ? bArm : aArm, blocking ? SHIELD : aWeapon);
        if (!blocking && c == target && !canSay(c, 0) && !canSay(c, 1)) return lvl != EASY || r < 500;
        if (lvl == EASY) return r < (q == 0 ? 500 : WHIM);
        return q < (c == captain[c / SIDE] ? SURE : TRUST[lvl]);
    }

    /** How near seat f is to having no arm to block with, as everybody can see: the strikes its arms took, and three for an arm open as no 방패. */
    int worn(int f) {
        int n = 0;
        for (int a = 0; a < 2; a++) n += open[f][a] && arm[f][a] != SHIELD ? WORN : hits[f][a];
        return n;
    }

    /** What bot s does with its turn, on the draws r and r2: -1 = lets it go, else the seat struck | arm << 4 | weapon said << 5. */
    int plans(int s, int r, int r2) {
        int lvl = bot[s], sd = s / SIDE, a = -1, w = BLADE;
        boolean cap = s == captain[sd];
        for (int i = 0; i < 2; i++) {
            if (arm[s][i] > TWIN || a >= 0 && arm[s][i] == BLADE) continue;
            a = i;
            w = arm[s][i];
        }
        if (a >= 0) {
            if (lvl == HARD && !cap && r < DECOY) return -1;
        } else { // no 칼: say one of an arm that is not open and was not called a 방패, or let the turn go
            for (int i = 0; i < 2; i++) if (!open[s][i] && claimed[s][i] != SHIELD) a = i;
            if (a < 0 || r >= (cap && lvl != EASY ? 0 : BLUFF[lvl])) return -1;
        }
        // whom: 어려움 the seat nearest to having no block left, then the one that let most turns go and spoke least; the others anyone
        int base = (1 - sd) * SIDE, best = -1000, n = 0, t = -1;
        for (int f = base; f < base + SIDE; f++) {
            if (gone[f]) continue;
            int v = lvl == HARD ? 4 * worn(f) + 2 * passes[f] - spoke[f] : 0;
            if (v > best) {
                best = v;
                n = 0;
            }
            if (v == best) n++;
        }
        for (int f = base, k = r2 % n; f < base + SIDE; f++) {
            if (gone[f] || (lvl == HARD ? 4 * worn(f) + 2 * passes[f] - spoke[f] : 0) != best) continue;
            if (k-- == 0) t = f;
        }
        return t | a << 4 | w << 5;
    }

    /** The arm struck bot s says is a 방패, on the draw r: its own if it has one, else perhaps another that can be said, or -1. */
    int guards(int s, int r) {
        int a = truthGuard(s);
        if (a >= 0) return a;
        for (int i = 0; i < 2; i++) if (canSay(s, i) && (a < 0 || claimed[s][a] >= 0 && claimed[s][a] != SHIELD)) a = i;
        return a >= 0 && (s == captain[s / SIDE] || r < FEINT[bot[s]]) ? a : -1;
    }

    // ---- result ----
    String round() {
        return phase == P_PICK ? null : turns + "/" + LIMIT;
    }

    /** The winning side first, its seats still in before the ones out; then the losing side. A level round: the seats still in, then the rest. */
    int place(int seat) {
        int sd = seat / SIDE, in = winner == 2 ? left(0) + left(1) : left(winner < 0 ? sd : winner);
        if (winner != 2 && sd != winner) return 1 + SIDE;
        return gone[seat] ? 1 + in : 1;
    }

    String note(int seat) {
        return (seat == captain[seat / SIDE] ? "대장, " : "") + (gone[seat] ? "빠짐" : "남음");
    }

    int score() {
        return winner == 0 ? 1 + left(0) : 0;
    }

    String scoreText(int v) {
        return v > 0 ? "이김, " + (v - 1) + "명 남음" : "아직 못 이겼어요";
    }

    // ---- painting ----
    /** A seat's line on the strip: its right and left arm as everybody knows them, and how often each blocked. */
    void strip() {
        for (int s = 0; s < P; s++) {
            String t = "";
            for (int a = 0; a < 2; a++) t += (a > 0 ? " " : "") + (open[s][a] ? LETTER[arm[s][a]] : "?") + (hits[s][a] > 0 ? "" + hits[s][a] : "");
            table.say(s, t);
        }
    }

    private void put(Graphics g, String s, int w, int y, int color) {
        if (s == null) return;
        g.setColor(color);
        g.drawString(s, w / 2, y, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        Ui.panel(g, 4, y, w - 8, 64);
        if (phase == P_PICK) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, ARM[picked < 0 ? 0 : 1] + "에 붙일 무기를 골라요", w / 2, y + 5, TC);
            for (int k = 0; k < 4; k++) {
                int x = 10 + k * 56;
                Ui.pill(g, x, y + 22, 52, 36, k == cur ? Ui.ACCENT : Ui.RAISED);
                g.setColor(k == cur ? Ui.INK : left[k] > 0 ? Ui.TEXT : Ui.SUB);
                Arcade.bold(g, WEAPON[k], x + 26, y + 26, TC);
                g.drawString(left[k] + "장", x + 26, y + 41, TC);
            }
        } else {
            String s0 = null, s1 = null, s2 = null;
            String hit = target < 0 ? null : ARM[aArm] + " " + WEAPON[aWeapon] + "로 쳐요", blk = bArm < 0 ? null : ARM[bArm] + " 방패로 막아요";
            int c1 = Ui.TEXT, c2 = Ui.TEXT, to = target;
            boolean choosing = me && phase == P_TURN && actor == 0;
            if (choosing) {
                to = foes[tcur];
                s0 = nopts == 0 ? "칠 수 있는 팔이 없어요" : ARM[opts[ocur] >> 1] + " " + WEAPON[opts[ocur] & 1] + "로 친다고 말해요";
            } else if (phase == P_TURN) {
                s0 = "생각하고 있어요";
            } else if (phase == P_PASS) {
                s0 = "이번 차례는 넘겨요";
            } else if (phase == P_SAID || phase == P_BSAID) {
                s0 = hit;
                s1 = blk;
            } else if (phase == P_ASK) {
                s0 = hit;
                s1 = blk;
                s2 = "거짓말 같으면 5 로 의심해요";
                c2 = Ui.ACCENT;
            } else if (phase == P_BLOCK) {
                s0 = hit;
                s1 = !me || target != 0 ? "막을지 생각하고 있어요" : opts[ocur] == 0 ? "막지 않아요" : ARM[opts[ocur] - 1] + " 방패로 막는다고 말해요";
                if (me && target == 0) c1 = Ui.ACCENT;
            } else if (phase == P_OPENED) {
                int sp = blocking ? target : actor, a = blocking ? bArm : aArm;
                s0 = blocking ? blk : hit;
                s1 = who(doubter) + " 의심해서 " + ARM[a] + "을 열어요";
                s2 = WEAPON[arm[sp][a]] + IS[arm[sp][a]] + ", " + who(loser) + " 빠져요";
                c2 = loser < SIDE ? BAD : GOOD;
            } else if (phase == P_HIT) {
                s0 = hit;
                if (bArm < 0) {
                    s1 = who(target) + " 못 막고 빠져요";
                    c1 = target < SIDE ? BAD : GOOD;
                } else {
                    s1 = blk;
                    s2 = hits[target][bArm] >= WORN ? "방패가 막고 다 닳았어요" : "방패가 막았어요, " + hits[target][bArm] + "번 맞았어요";
                }
            } else {
                s0 = "우리 대장은 " + seat(captain[0]) + ", 상대 대장은 " + seat(captain[1]);
                s1 = winner == 0 ? "우리 편이 이겼어요" : winner == 1 ? "상대 편이 이겼어요" : "남은 수가 같아 비겼어요";
                c1 = winner == 0 ? GOOD : winner == 1 ? BAD : Ui.TEXT;
                s2 = "숨긴 팔을 모두 열었어요";
                c2 = Ui.SUB;
            }
            if (phase >= P_REVEAL) {
                g.setColor(Ui.TEXT);
                Arcade.bold(g, "판이 끝났어요", w / 2, y + 5, TC);
            } else {
                face(g, actor, 22, y + 12, 7);
                Arcade.bold(g, seat(actor), 34, y + 5, TL);
                if (to >= 0) {
                    g.setColor(Ui.SUB);
                    g.fillTriangle(108, y + 7, 108, y + 17, 116, y + 12);
                    if (choosing) Ui.pill(g, 124, y + 2, 104, 20, Ui.ACCENT);
                    face(g, to, 136, y + 12, 7);
                    g.setColor(choosing ? Ui.INK : Ui.TEXT);
                    Arcade.bold(g, seat(to), 148, y + 5, TL);
                }
            }
            put(g, s0, w, y + 23, Ui.TEXT);
            put(g, s1, w, y + 36, c1);
            put(g, s2, w, y + 49, c2);
        }
        if (table.rumours() == 0) put(g, "윗줄이 우리 편, 아랫줄이 상대 편이에요", w, y + 68, Ui.SUB);
        else table.paintRumours(g, y + 68, lineH);

        // what is the person's: the two arms, whether it is the 대장, what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, phase == P_PICK ? "오른팔 " + (picked < 0 ? "?" : WEAPON[picked]) + "  왼팔 ?" : "오른팔 " + WEAPON[arm[0][0]] + "  왼팔 " + WEAPON[arm[0][1]], 30, my + 6, TL);
        boolean cap = captain[0] == 0;
        if (cap) {
            g.setColor(Ui.ACCENT);
            Arcade.bold(g, "대장", w - 12, my + 6, TR);
        }
        put(g, phase == P_PICK ? "두 장을 고르면 나머지는 친구들이 나눠요" : gone[0] ? "나는 빠졌어요, 끝까지 지켜봐요" : cap ? "나는 우리 편 대장이에요, 빠지면 져요"
            : "우리 대장이 누구인지는 몰라요", w, my + 22, gone[0] ? BAD : Ui.SUB);
        boolean mine = me && !table.scores && !table.all;
        String keys = !mine ? null : phase == P_PICK ? "2 8 고르기  5 붙이기" : phase == P_TURN && actor == 0 ? "4 6 상대  2 8 무기  5 말하기  * 넘기기"
            : phase == P_ASK ? "5 의심하기  * 그냥 두기" : phase == P_BLOCK && target == 0 ? "2 8 고르기  5 정하기" : null;
        put(g, keys == null ? "# 점수판  0 지난 일" : keys, w, my + 41, keys == null ? Ui.SUB : Ui.ACCENT);
        table.paintOver(g, this, top, bottom, lasted, "차례");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "다섯씩 두 편이 겨뤄요", "저마다 두 팔에 무기를 숨겨요", "편마다 대장이 한 명 있어요", "대장은 본인만 알아요", "상대 대장을 빼면 이겨요", "윗줄이 우리 편이에요"},
            {"무기 열 장", "편마다 무기는 열 장이에요", "칼 넷, 쌍칼 하나", "방패 셋, 맨손 둘", "한 사람이 두 장씩 붙여요", "한번 붙이면 못 바꿔요"},
            {"말로 치기", "차례가 오면 누구를 어느 팔", "무슨 무기로 치는지 말해요", "말만 하고 무기는 안 보여 줘요", "맞은 사람은 방패로 막는다고", "말할 수 있어요", "못 막으면 빠져요"},
            {"의심", "방금 들은 말이 거짓 같으면", "상대 편이 의심할 수 있어요", "그러면 그 팔을 열어요", "거짓이면 말한 사람이 빠지고", "참이면 의심한 사람이 빠져요", "열린 팔은 끝까지 보여요"},
            {"쌍칼과 방패", "쌍칼은 두 번 쳐요", "방패는 세 번 맞으면 못 써요", "쌍칼은 방패를 두 번 깎아요", "자리의 숫자가 맞은 횟수예요", "예순 차례가 지나면", "많이 남은 편이 이겨요"},
            {"키와 시간", "4 6 상대, 2 8 팔과 무기", "5 말하기, * 차례 넘기기", "의심 창에서는 5 가 의심이에요", "# 점수판, 0 지난 일", "차례 20초, 의심 5초예요", "시간이 다 되면 넘겨요"},
        };
    }

    /** The ten weapons of a side: four tiles, each a weapon and how many there are. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        for (int k = 0; k < 4; k++) {
            int x = cx - 106 + k * 54;
            Ui.pill(g, x, y, 50, 34, Ui.RAISED);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, WEAPON[k], x + 25, y + 4, TC);
            g.setColor(Ui.SUB);
            g.drawString(COUNT[k] + "장", x + 25, y + 18, TC);
        }
        return 38;
    }
}
