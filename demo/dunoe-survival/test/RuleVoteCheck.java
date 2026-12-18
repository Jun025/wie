/*
 * 규칙 만들기 투표 (G74): the rules the plan lists, checked on the game itself, what a seat can and cannot know,
 * what a promise does to a vote, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL
 * fails it.
 */
import java.util.Arrays;
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class RuleVoteCheck {
    static int bad;
    static final int P = RuleVote.P, C = RuleVote.C, CAP = 30000, YES = RuleVote.V_YES, NO = RuleVote.V_NO, SYES = RuleVote.V_SURE, SNO = RuleVote.V_SURE | RuleVote.V_NO;
    static final int WORTH = RuleVote.F_WORTH, TALK = RuleVote.P_TALK, VOTE = RuleVote.P_VOTE, RESULT = RuleVote.P_RESULT, REVEAL = RuleVote.P_REVEAL;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static RuleVote game(long seed, int me, int others, boolean muted) {
        RuleVote g = new RuleVote();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) {
            b[i] = i == 0 ? me : others;
            g.mute[i] = muted;
        }
        g.start(seed, b);
        return g;
    }

    static RuleVote game(long seed, int me, int others) {
        return game(seed, me, others, false);
    }

    static RuleVote quiet(long seed, int me, int others) {
        return game(seed, me, others, true);
    }

    /** On to {@code phase} with no bot job open. False if the round ended first. */
    static boolean to(RuleVote g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return !g.busy && g.phase == phase;
    }

    static boolean finish(RuleVote g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** A key as the hub hands it over: 2 4 6 8 5 folded into an action. */
    static void press(RuleVote g, char c) {
        PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(RuleVote g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** The numbers on the score board that is up, sorted: every string that ends in 「점」 painted after its title. */
    static String boardNumbers(RuleVote g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        int at = -1, n = 0;
        String[] found = new String[gr.texts.size()];
        for (int i = 0; i < gr.texts.size(); i++) {
            String t = (String) gr.texts.get(i)[0];
            if (t.equals("점수판")) at = i;
            else if (at >= 0 && t.matches("-?[0-9]+점")) found[n++] = t;
        }
        String[] rows = Arrays.copyOf(found, n);
        Arrays.sort(rows);
        return Arrays.toString(rows);
    }

    static String sorted(int[] v) {
        String[] rows = new String[v.length];
        for (int i = 0; i < v.length; i++) rows[i] = v[i] + "점";
        Arrays.sort(rows);
        return Arrays.toString(rows);
    }

    /** The round as it stands and everything that was decided in it, as text. */
    static String state(RuleVote g) {
        StringBuffer s = new StringBuffer();
        s.append(g.phase).append('/').append(g.turnNo).append('/').append(g.cur).append('/').append(g.nb).append('/').append(g.pend).append('/').append(g.up).append(':');
        for (int i = 0; i < g.nb; i++) s.append(g.board[i]).append(',');
        for (int i = 0; i < g.nlog; i++) s.append(g.logRule[i]).append('|').append(g.logVotes[i]).append('|').append(g.logUp[i]).append(' ');
        for (int a = 0; a < P; a++) {
            s.append(g.secret[a]).append('s').append(g.pts[a]).append('p').append(g.fin[a]).append('f').append(g.sure[a] ? '!' : '.').append(g.used[a]).append('u');
            for (int c = 0; c < C; c++) s.append(g.chip[a][c]);
            for (int k = 0; k < RuleVote.SECRETS; k++) s.append(g.tell[a][k]).append(';');
        }
        Pact p = g.pact;
        for (int q = 0; q < p.np; q++) s.append(p.from[q]).append('>').append(p.to[q]).append('=').append(p.state[q]).append('~').append(p.roll[q]).append(g.half[q] ? 'h' : '-').append(' ');
        for (int a = 0; a < P; a++) {
            s.append(p.kept[a]).append('k').append(p.broke[a]).append('b');
            for (int b = 0; b < P; b++) s.append(p.trust[a][b]).append(p.grudge[a][b] ? '!' : '.');
        }
        return s.toString();
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '#', '*', '0', '0', '5', '7', '1', '8', '5'};

    /** One loop turn with, one time in three, a key from KEYS. */
    static void step(RuleVote g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.busy && !g.over) press(g, c);
        if (!g.over) PlayCheck.turn(g);
    }

    static String avg(int sum) {
        return (sum < 0 ? "-" : "") + Math.abs(sum) / 100 + "." + Math.abs(sum) % 100 / 10 + Math.abs(sum) % 10;
    }

    static String ruleText(int r) {
        return RuleVote.text(RuleVote.fOf(r), RuleVote.aOf(r), RuleVote.nOf(r));
    }

    static void chips(RuleVote g, int[][] ch) {
        for (int s = 0; s < P; s++) System.arraycopy(ch[s], 0, g.chip[s], 0, C);
        RuleVote.tally(g.pts, g.chip, g.board, g.nb);
    }

    static int[] scores(int[][] ch, int[] board) {
        int[] out = new int[P];
        RuleVote.tally(out, ch, board, board.length);
        return out;
    }

    static String list(int[] v) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < v.length; i++) s.append(i == 0 ? "" : " ").append(v[i]);
        return s.toString();
    }

    /** A round at its first rule on the table, the eight votes laid as {@code votes} (in seat order, the proposer left out) and counted. */
    static RuleVote voted(int[] votes) {
        RuleVote g = quiet(7, Game.NORMAL, Game.NORMAL);
        if (!to(g, TALK)) return g;
        for (int s = 0, k = 0; s < P; s++) if (s != g.cur) g.cast(s, votes[k++]);
        g.resolve();
        return g;
    }

    static boolean went(int[] votes, boolean up) {
        RuleVote g = voted(votes);
        return g.phase == RESULT && g.up == up && g.nb == (up ? 1 : 0) && g.logUp[g.nlog - 1] == up;
    }

    // ---- hidden things, moved behind one seat's back ----
    /** Every seat but x (-1: every seat) gets the secret rule of the seat before it. Returns what was there. */
    static int[] swap(RuleVote g, int x) {
        int[] was = (int[]) g.secret.clone();
        int prev = -1;
        for (int s = 0; s < P; s++) if (s != x) prev = s;
        for (int s = 0; s < P; s++) {
            if (s == x) continue;
            g.secret[s] = was[prev];
            prev = s;
        }
        return was;
    }

    static int moved(RuleVote g, int[] was) {
        int n = 0;
        for (int s = 0; s < P; s++) if (g.secret[s] != was[s]) n++;
        return n;
    }

    /** What seat x would do in the job that is open, as text: every fill weighed, or its vote for three numbers from the seed, its answer to the proposer's offer and whom it would ask. */
    static String decide(RuleVote g, int x) {
        StringBuffer s = new StringBuffer();
        if (g.job == RuleVote.J_PICK) {
            for (int i = 0; i < RuleVote.SLOTS; i++) if (g.open(x, i)) s.append(g.weigh(x, i)).append(' ');
            return s.toString();
        }
        int[] rs = {7, 43, 91};
        for (int i = 0; i < rs.length; i++) s.append(x == g.cur ? g.ally(x, rs[i]) : g.ballot(x, rs[i])).append(' ');
        if (x != g.cur) s.append(g.gain(x, g.cur, false, RuleVote.OFFER, true)).append(' ').append(g.rel(x)).append(' ');
        for (int o = 0; o < P; o++) if (o != x) s.append(g.guess(x, o)).append(g.expects(x, o) ? 'y' : 'n');
        return s.toString();
    }

    /** By the level of the seat that decides: decisions compared, values changed behind its back, decisions that came out different. */
    static final int[][] seen = new int[3][3];
    static int tells, tellsApart;

    /** The seat about to decide in the open job decides twice: as things are, and with the other seats' secret rules handed round behind its back. */
    static void probe(RuleVote g) {
        if (g.job == RuleVote.J_TELL) { // what an opened vote tells: with every secret rule handed round, the same
            int t = g.jobSeat;
            if (t >= P) return;
            int[] row = (int[]) g.tell[t].clone(), was = swap(g, -1);
            g.learn(t);
            int[] with = (int[]) g.tell[t].clone();
            System.arraycopy(was, 0, g.secret, 0, P);
            System.arraycopy(row, 0, g.tell[t], 0, row.length);
            g.learn(t);
            tells++;
            if (!Arrays.equals(with, g.tell[t])) tellsApart++;
            System.arraycopy(row, 0, g.tell[t], 0, row.length);
            return;
        }
        int x = g.cur;
        if (g.job == RuleVote.J_PICK) {
            if (g.jobI != 0 || g.bot[x] == Game.EASY) return;
        } else if (g.jobSeat > 0) {
            for (x = g.jobSeat; x < P && x == g.cur; x++) {}
            if (x >= P) return;
        }
        int level = g.bot[x];
        String before = decide(g, x);
        int[] was = swap(g, x);
        String after = decide(g, x);
        seen[level][1] += moved(g, was);
        System.arraycopy(was, 0, g.secret, 0, P);
        seen[level][0]++;
        if (!before.equals(after)) seen[level][2]++;
        if (g.job == RuleVote.J_PICK) return;
        int r = g.pend; // the scratch is the rule on the table again
        g.preview(RuleVote.fOf(r), RuleVote.aOf(r), RuleVote.nOf(r), g.cur);
    }

    // ---- 100 rounds of bots ----
    static int[] run(int me, int others, boolean muted) {
        int[] v = new int[16];
        for (int seed = 1; seed <= 100; seed++) {
            RuleVote g = game(seed, me, others);
            g.mute[0] = muted;
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (!g.over) {
                v[13]++;
                continue;
            }
            v[0] += g.place(0);
            if (g.place(0) == 1) v[1]++;
            v[2] += g.fin[0];
            v[3] += ticks;
            int ups = 0;
            for (int i = 0; i < g.nlog; i++) {
                if (g.logRule[i] < 0) {
                    v[6]++;
                    continue;
                }
                if (g.logUp[i]) ups++;
                else v[5]++;
                int y = 0, n = 0, strong = 0;
                for (int s = 0; s < P; s++) {
                    int b = (g.logVotes[i] >> 3 * s & 7) - 1;
                    if (b == YES) y++;
                    else if (b == NO) n++;
                    else if (b >= SYES) strong++;
                }
                v[8] += strong;
                if (strong == 0 && y == n) v[12]++;
            }
            v[4] += ups;
            v[7] += ups - g.nb;
            for (int p = 0; p < g.pact.np; p++) {
                v[9]++;
                if (g.pact.state[p] == Pact.KEPT) v[10]++;
                else if (g.pact.state[p] == Pact.BROKEN) v[11]++;
            }
            boolean level = true;
            for (int s = 0; s < P; s++) {
                v[14] += g.fin[s];
                level &= g.pts[s] == g.pts[0];
            }
            if (level) v[15]++;
        }
        return v;
    }

    static String line(int[] v) {
        return "0번 자리 평균 " + avg(v[0]) + "등 1등 " + v[1] + "판 평균 " + avg(v[2]) + "점 (아홉 자리 평균 " + avg(v[14] / P) + "점), 오른 규칙 " + v[4] + " 못 오른 규칙 " + v[5] + " 넘긴 차례 " + v[6] + ", 여덟째에 밀려 내려간 규칙 " + v[7] + ", 넷 대 넷 " + v[12]
            + "번, 꼭 표 " + v[8] + "번, 약속 " + v[9] + "건 가운데 지킨 것 " + v[10] + " 깨진 것 " + v[11] + ", 공개 점수가 모두 같게 끝난 판 " + v[15] + ", 판 길이 평균 " + v[3] / 100 + "틱" + (v[13] > 0 ? ", 안 끝난 판 " + v[13] : "");
    }

    static String series(int me, int others) {
        return (me == others ? Hub.LEVELS[me] + " 아홉" : Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 여덟") + " 100판: " + line(run(me, others, false));
    }

    // ---- the key list, as ticks ----
    static String times(String s, int n) {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < n; i++) b.append(s).append(' ');
        return b.toString();
    }

    /** keys/g74-rule-vote.keys without its comments and its first line (the way from the logo to the round, whose last 2 s are the round's first 20 ticks). */
    static final String KEYLIST = "HASH:1.2 HASH:0.8 NUM0:1.2 NUM0:0.8 " + times("NUM5:0.8 STAR:0.8 NUM5:0.8 NUM5:1.6 NUM8:0.6 NUM5:0.8 STAR:0.8 NUM5:0.8 NUM5:1.6", 2)
        + times("NUM7:1 STAR:0.7 NUM7:0.8 NUM7:1.5 NUM8:0.5 NUM7:1 STAR:0.7 NUM7:0.8 NUM7:1.5 NUM6:0.5", 26) + times("WAIT:3", 12) + "WAIT:3";

    /** The key list keys/g74-rule-vote.keys as one line of steps: beside the build's test classes (out/test), or under the folder the check is run from. Null if it is not there to read. */
    static String onDisk() {
        try {
            java.io.File f = new java.io.File(new java.io.File(RuleVoteCheck.class.getProtectionDomain().getCodeSource().getLocation().toURI()), "../../keys/g74-rule-vote.keys");
            if (!f.isFile()) f = new java.io.File("keys/g74-rule-vote.keys");
            if (!f.isFile()) return null;
            String[] lines = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8").split("\n");
            StringBuffer body = new StringBuffer();
            int n = 0;
            for (int i = 0; i < lines.length; i++) if (lines[i].trim().length() > 0 && lines[i].charAt(0) != '#' && n++ > 0) body.append(lines[i].trim()).append(' ');
            return body.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    /** Plays the key list into a round: {ticks when it was over (-1 = never), the tick of the last 5, steps that began while the secret rules were being opened, the list's length in ticks, keys the result card hears after the end}. */
    static int[] playList(long seed) {
        RuleVote g = game(seed, -1, Game.NORMAL);
        int ticks = 0, end = -1, lastFire = 0, shown = 0, late = 0;
        String[] steps = ("WAIT:2 " + KEYLIST).split(" ");
        for (int i = 0; i < steps.length; i++) {
            String name = steps[i].substring(0, steps[i].indexOf(':'));
            int turns = (int) Math.round(Double.parseDouble(steps[i].substring(name.length() + 1)) * 10);
            while (g.busy) PlayCheck.turn(g); // the hub holds a key back while a bot job runs
            if (g.phase == REVEAL) shown++;
            if (g.over && name.equals("NUM5")) late++;
            if (!g.over) {
                if (name.equals("STAR")) press(g, '*');
                else if (name.equals("HASH")) press(g, '#');
                else if (name.startsWith("NUM")) press(g, name.charAt(3));
                else if (!name.equals("WAIT")) throw new IllegalStateException("a key the check does not know: " + name);
                if (name.equals("NUM5")) lastFire = ticks;
            }
            for (int t = 0; t < turns; t++, ticks++) {
                if (g.over) continue;
                while (g.busy) PlayCheck.turn(g);
                PlayCheck.turn(g);
                if (g.over) end = ticks + 1;
            }
        }
        return new int[] {end, lastFire, shown, ticks, late};
    }

    // ---- a promise and the vote it is about ----
    static void hold(RuleVote g, int seat, int k) {
        for (int s = 0; s < P; s++) if (g.secret[s] == k) g.secret[s] = g.secret[seat];
        g.secret[seat] = k;
    }

    /**
     * A round at its first rule on the table, laid out so that the rule is all about one seat: only seat t holds red
     * ({@code reds} of them) and the rule on the table is 「빨강 하나는 n점이에요」. {@code mode}: 0 no promise, 1 a
     * promise t keeps (의리형), 2 one it breaks (변덕형, a number that breaks), 3 it reckons (계산형). {@code owes}: the
     * promise is the other half: t asked earlier and now owes the proposer a yes. Returns {t said yes, the promise's
     * state, the trust of the one t gave its word to, the first half is done, t keeps it as the frame sees it}; null if
     * the layout could not be made.
     */
    static int[] word(long seed, int reds, int n, int mode, boolean owes) {
        RuleVote g = quiet(seed, Game.NORMAL, Game.NORMAL);
        if (!to(g, TALK)) return null;
        int j = g.cur, t = (j + 2) % P, q = -1;
        hold(g, t, RuleVote.S_OWN); // a secret rule the worth of a colour does not touch
        int[][] ch = new int[P][C];
        for (int s = 0; s < P; s++) ch[s] = s == t ? new int[] {reds, 0, 0, 4 - reds} : new int[] {0, 2, 1, 1};
        chips(g, ch);
        g.used[j] = 0;
        g.propose(WORTH, 0, n);
        Pact p = g.pact;
        if (mode > 0) {
            g.mute[j] = g.mute[t] = false;
            int f = owes ? t : j, o = owes ? j : t; // who asks whom
            p.temper[o] = Pact.LOYAL;
            p.trust[o][f] = Pact.TRUST_MAX;
            if (p.ask(f, o, RuleVote.OFFER) != Pact.YES) return null;
            q = p.last;
            p.trust[o][f] = 0;
            g.half[q] = owes;
            p.temper[t] = mode == 1 ? Pact.LOYAL : mode == 2 ? Pact.FICKLE : Pact.CALC;
            if (mode == 2) p.roll[q] = owes ? 0 : 4; // numbers that break, for the one who asked and the one who was asked
        }
        g.sure[t] = true; // its vote is a plain one
        if (!to(g, RESULT)) return null;
        return new int[] {(g.vote[t] & 1) == 0 ? 1 : 0, q < 0 ? -1 : p.state[q], p.trust[j][t], q >= 0 && g.half[q] ? 1 : 0, q >= 0 && p.state[q] != Pact.BROKEN ? 1 : 0};
    }

    static boolean is(int[] v, int yes, int state, int trust, int half) {
        return v != null && v[0] == yes && v[1] == state && v[2] == trust && v[3] == half;
    }

    /** (4) again, by hand: the nine secret rules on both sides of where each begins to count. */
    static void nineSecrets() {
        // ---- (4) the nine secret rules, each on both sides of where it begins to count: laid by hand, the numbers written out ----
        int[] bare = new int[RuleVote.CAP];
        String nineEdges = "";
        boolean nine = true;
        for (int k = 0; k < C; k++) { // a colour counts twice: once more what the board makes it worth, and only that colour
            int[] two = new int[C], other = new int[C];
            two[k] = 2;
            two[(k + 1) % C] = 3;
            other[(k + 1) % C] = 3;
            int[] three = {RuleVote.rule(RuleVote.F_WORTH, k, 3, 1)}, zero = {RuleVote.rule(RuleVote.F_WORTH, k, 3, 1), RuleVote.rule(RuleVote.F_WORTH, k, 0, 2)}, next = {RuleVote.rule(RuleVote.F_WORTH, (k + 1) % C, 3, 1)};
            int plain = RuleVote.secretPts(k, 0, two, bare, 0), tripled = RuleVote.secretPts(k, 0, two, three, 1), nil = RuleVote.secretPts(k, 0, two, zero, 2), aside = RuleVote.secretPts(k, 0, two, next, 1), absent = RuleVote.secretPts(k, 0, other, bare, 0);
            nine &= plain == 2 && tripled == 6 && nil == 0 && aside == 2 && absent == 0;
            if (k == 0) nineEdges += "「" + RuleVote.secretText(k) + "」 빨강 둘에 파랑 셋이면 " + plain + "점, 「빨강 하나는 3점」이 서면 " + tripled + "점, 그 뒤에 0점이 서면 " + nil + "점, 파랑 값만 서면 " + aside + "점, 빨강이 없으면 " + absent + "점(네 색 모두 같다)";
        }
        int[][] hands = {{2, 2, 0, 0}, {2, 2, 1, 0}, {1, 1, 1, 0}, {1, 1, 1, 1}, {3, 2, 0, 0}, {3, 2, 1, 0}, {5, 0, 0, 0}, {2, 1, 1, 0}};
        // {the rule, the hand below the line, the hand over it, what each gives}
        int[][] lines9 = {{RuleVote.S_MANY, 0, 1, 0, 4}, {RuleVote.S_FEW, 2, 3, 4, 0}, {RuleVote.S_TWO, 4, 5, 4, 0}, {RuleVote.S_TWO, 6, 5, 4, 0}, {RuleVote.S_ALL, 7, 3, 0, 5}};
        String[] told9 = {"칩 넷이면 0점 다섯이면 4점", "칩 셋이면 4점 넷이면 0점", "두 색이면 4점 세 색이면 0점", "한 색이면 4점", "세 색이면 0점 네 색이면 5점"};
        for (int i = 0; i < lines9.length; i++) {
            int k = lines9[i][0], under = RuleVote.secretPts(k, 0, hands[lines9[i][1]], bare, 0), over = RuleVote.secretPts(k, 0, hands[lines9[i][2]], bare, 0);
            nine &= under == lines9[i][3] && over == lines9[i][4];
            nineEdges += (i == 3 ? ", " : ", 「" + RuleVote.secretText(k) + "」 ") + told9[i];
        }
        int[] stands = {RuleVote.rule(RuleVote.F_WORTH, 0, 2, 4), RuleVote.rule(RuleVote.F_DROP, 1, 0, 7)};
        int own7 = RuleVote.secretPts(RuleVote.S_OWN, 7, hands[0], stands, 2), own4 = RuleVote.secretPts(RuleVote.S_OWN, 4, hands[0], stands, 2), gone = RuleVote.secretPts(RuleVote.S_OWN, 7, hands[0], stands, 1), others = RuleVote.secretPts(RuleVote.S_OWN, 5, hands[0], stands, 2),
            empty = RuleVote.secretPts(RuleVote.S_OWN, 7, hands[0], bare, 0);
        nine &= own7 == 3 && own4 == 3 && gone == 0 && others == 0 && empty == 0;
        ok(nine, "(4) 나만의 규칙 아홉 가지를 경계 양쪽에서 손으로 놓고 본다: " + nineEdges + ", 「" + RuleVote.secretText(RuleVote.S_OWN) + "」 내가 올린 규칙이 서 있으면 " + own7 + "점, 그 규칙이 밀려나 없으면 " + gone + "점, 남의 규칙만 서 있으면 " + others + "점, 판이 비었으면 " + empty + "점");
    }

    public static void main(String[] args) throws Exception {
        final int CAPB = RuleVote.CAP, FEW = RuleVote.F_FEW_GAIN, MANY = RuleVote.F_MANY_LOSE, TOPL = RuleVote.F_TOP_LOSE, TOPG = RuleVote.F_TOP_GAIN, NONE = RuleVote.F_NONE_GAIN, ALL = RuleVote.F_ALL_GAIN;
        final int DROP = RuleVote.F_DROP, HAND = RuleVote.F_HAND, TAKE = RuleVote.F_TAKE;

        // ---- the texts ----
        int longest = 0, secretLongest = 0, texts = 0, wrongText = 0;
        String longestText = "", seenTexts = "|";
        for (int f = 0; f < RuleVote.FRAMES; f++) for (int a = 0; a < C; a++) for (int k = 0; k < RuleVote.FILLS; k++) {
            String t = RuleVote.text(f, a, RuleVote.value(f, k));
            texts++;
            if (t.length() > longest) {
                longest = t.length();
                longestText = t;
            }
            if (!t.endsWith("요") || t.indexOf('-') >= 0 || t.indexOf('—') >= 0 || t.indexOf('–') >= 0 || t.indexOf('·') >= 0 || t.indexOf('\n') >= 0) wrongText++;
        }
        for (int f = 0; f < RuleVote.FRAMES; f++) { // ten frames that read differently
            String t = RuleVote.text(f, 0, RuleVote.value(f, 0));
            if (seenTexts.indexOf("|" + t + "|") >= 0) wrongText++;
            seenTexts += t + "|";
        }
        for (int k = 0; k < RuleVote.SECRETS; k++) {
            String t = RuleVote.secretText(k);
            secretLongest = Math.max(secretLongest, t.length());
            if (!t.endsWith("요") || t.indexOf('-') >= 0 || t.indexOf('·') >= 0 || seenTexts.indexOf("|" + t + "|") >= 0) wrongText++;
            seenTexts += t + "|";
        }
        ok(longest <= 14 && secretLongest <= 14 && wrongText == 0 && RuleVote.FRAMES == 10 && RuleVote.SECRETS == 9 && RuleVote.COLOR.length == 4,
            "규칙 글 열아홉 가지가 모두 줄마다 14자 안이다: 모두의 규칙 틀 열 가지는 빈칸에 어떤 색과 수가 들어가도(" + texts + "가지 채움) 가장 긴 것이 " + longest + "자(「" + longestText + "」), 나만의 규칙 아홉 가지는 가장 긴 것이 " + secretLongest
                + "자다. 모두 한 줄이고 해요체이며 대시와 가운뎃점이 없고 서로 다르다 (어긋난 것 " + wrongText + ")");

        // ---- (1) the eighth pushes the oldest off ----
        RuleVote g = quiet(5, Game.NORMAL, Game.NORMAL);
        int[] rs = new int[16];
        for (int i = 0; i < 16; i++) rs[i] = i == 7 ? RuleVote.rule(DROP, 0, 0, 7) : RuleVote.rule(i < 7 ? TOPG : NONE, i % C, 1 + i % 3, i % P);
        boolean seven = true;
        for (int i = 0; i < 7; i++) {
            g.raise(rs[i]);
            seven &= g.nb == i + 1 && g.board[i] == rs[i] && g.board[0] == rs[0];
        }
        int[][] before = new int[P][];
        int reds = 0, dropped = 0;
        for (int s = 0; s < P; s++) {
            before[s] = (int[]) g.chip[s].clone();
            if (before[s][0] > 0) reds++;
        }
        g.raise(rs[7]); // the eighth: a rule that moves chips
        boolean eighth = g.nb == CAPB && g.board[CAPB - 1] == rs[7];
        for (int i = 0; i < CAPB; i++) eighth &= g.board[i] == rs[i + 1];
        for (int s = 0; s < P; s++) if (g.chip[s][0] == before[s][0] - 1) dropped++;
        for (int i = 8; i < 15; i++) g.raise(rs[i]); // seven more: the rule that moved chips is pushed off in its turn
        boolean gone = g.nb == CAPB, undone = false;
        for (int i = 0; i < CAPB; i++) gone &= g.board[i] == rs[i + 8] && RuleVote.fOf(g.board[i]) != DROP;
        for (int s = 0; s < P; s++) undone |= g.chip[s][0] != before[s][0] - (before[s][0] > 0 ? 1 : 0);
        int rounds = 0, ups = 0, pushed = 0, wrongBoard = 0, over7 = 0, unended = 0;
        for (int seed = 1; seed <= 60; seed++, rounds++) {
            RuleVote b = game(seed, seed % 3, (seed + 1) % 3);
            while (!b.over) {
                PlayCheck.turn(b);
                if (b.nb > CAPB) over7++;
            }
            int[] up = new int[RuleVote.TURNS];
            int n = 0;
            for (int i = 0; i < b.nlog; i++) if (b.logRule[i] >= 0 && b.logUp[i]) up[n++] = b.logRule[i];
            ups += n;
            pushed += n - b.nb;
            if (b.nb != Math.min(n, CAPB)) wrongBoard++;
            for (int i = 0; i < b.nb; i++) if (b.board[i] != up[n - b.nb + i]) wrongBoard++;
        }
        ok(CAPB == 7 && seven && eighth && dropped == reds && reds > 0 && gone && !undone && wrongBoard == 0 && over7 == 0 && pushed > 0,
            "(1) 여덟째가 오르면 가장 오래된 것이 내려간다: 일곱 개가 오른 판에 여덟째(「" + ruleText(rs[7]) + "」)를 올리면 맨 처음 것이 내려가고 나머지 여섯이 한 칸씩 당겨져 일곱이다. 그 규칙은 오르는 순간 빨강 가진 " + reds + "자리에서 하나씩 뺐고(" + dropped
                + "자리), 일곱 개가 더 올라 그 규칙이 내려간 뒤에도 뺀 칩은 돌아오지 않는다. 봇 " + rounds + "판에서 오른 규칙 " + ups + "개 가운데 " + pushed + "개가 밀려 내려갔고, 끝의 판은 늘 마지막으로 오른 일곱 개(까지)가 오른 순서대로다 (어긋난 판 " + wrongBoard + ")");

        // ---- (2) a sure yes against a sure no ----
        boolean table2 = RuleVote.passes(0, 7, 1, 0) && !RuleVote.passes(7, 0, 0, 1) && RuleVote.passes(0, 5, 2, 1) && !RuleVote.passes(5, 0, 1, 2) && RuleVote.passes(4, 2, 1, 1) && !RuleVote.passes(2, 4, 1, 1) && RuleVote.passes(2, 1, 2, 2)
            && !RuleVote.passes(1, 2, 2, 2);
        boolean alone = went(new int[] {SYES, NO, NO, NO, NO, NO, NO, NO}, true) && went(new int[] {YES, YES, YES, SNO, YES, YES, YES, YES}, false);
        boolean more = went(new int[] {SYES, SNO, SYES, NO, NO, NO, NO, NO}, true) && went(new int[] {SNO, SYES, SNO, YES, YES, YES, YES, YES}, false);
        boolean left = went(new int[] {SYES, SNO, YES, YES, YES, YES, NO, NO}, true) && went(new int[] {SYES, SNO, YES, YES, NO, NO, NO, NO}, false);
        g = quiet(7, Game.NORMAL, Game.NORMAL);
        g.cast(3, SYES);
        boolean spent = g.sure[3] && g.vote[3] == SYES;
        g.cast(3, SNO); // a second sure vote is a plain one
        boolean once = g.vote[3] == NO && g.sure[3];
        int twice = 0, sureVotes = 0, forced = 0, held = 0;
        for (int seed = 1; seed <= 60; seed++) {
            RuleVote b = game(seed, seed % 3, (seed + 1) % 3);
            finish(b);
            int[] per = new int[P];
            for (int i = 0; i < b.nlog; i++) {
                if (b.logRule[i] < 0) continue;
                int y = 0, n = 0, sy = 0, sn = 0;
                for (int s = 0; s < P; s++) {
                    int v = (b.logVotes[i] >> 3 * s & 7) - 1;
                    if (v >= SYES) per[s]++;
                    if (v == YES) y++;
                    else if (v == NO) n++;
                    else if (v == SYES) sy++;
                    else if (v == SNO) sn++;
                }
                sureVotes += sy + sn;
                if (sy > sn && y <= n && b.logUp[i]) forced++;
                if (sn > sy && y > n && !b.logUp[i]) held++;
            }
            for (int s = 0; s < P; s++) if (per[s] > 1) twice++;
        }
        g = game(3, -1, Game.NORMAL);
        boolean keyed = false, two = false;
        if (to(g, VOTE)) { // the person's vote: 8 walks the four, 5 hands the lit one in
            int lit = g.choice;
            for (int k = 0; k < 4; k++) press(g, '8');
            boolean four = g.choice == lit;
            while (g.choice != SYES) press(g, '8');
            press(g, '5');
            keyed = four && g.vote[0] == SYES && g.sure[0];
            PlayCheck.turn(g);
            if (to(g, VOTE)) {
                lit = g.choice;
                press(g, '8');
                press(g, '8');
                two = g.choice == lit && lit < SYES; // two left to walk
            }
        }
        ok(table2 && alone && more && left && spent && once && twice == 0 && sureVotes > 0 && forced > 0 && held > 0 && keyed && two,
            "(2) 꼭 찬성과 꼭 반대: 꼭 찬성 한 표면 반대 일곱에도 오르고, 꼭 반대 한 표면 찬성 일곱에도 못 오른다. 둘이 같이 나오면 많은 쪽(꼭 찬성 둘 대 꼭 반대 하나는 오르고 그 반대는 못 오른다), 같으면 꼭 표를 빼고 세어 찬성 넷 반대 둘은 오르고 찬성 둘 반대 넷은 못 오른다. 꼭 표는 판에 한 번이라 두 번째 꼭 표는 보통 표로 들어가고, 내 표는 8 로 넷을 돌다가 한 번 쓴 뒤에는 둘만 돈다. 봇 60판의 꼭 표 "
                + sureVotes + "번 가운데 한 자리가 두 번 쓴 일은 " + twice + "번, 꼭 찬성이 반대 많은 표를 올린 것 " + forced + "번, 꼭 반대가 찬성 많은 표를 막은 것 " + held + "번");

        // ---- (3) level is a no ----
        boolean table3 = !RuleVote.passes(4, 4, 0, 0) && RuleVote.passes(5, 3, 0, 0) && !RuleVote.passes(3, 5, 0, 0) && !RuleVote.passes(3, 3, 1, 1) && !RuleVote.passes(0, 0, 0, 0);
        boolean level = went(new int[] {YES, NO, YES, NO, YES, NO, YES, NO}, false) && went(new int[] {YES, NO, YES, NO, YES, NO, YES, YES}, true) && went(new int[] {SYES, SNO, YES, YES, YES, NO, NO, NO}, false);
        int levels = 0, levelUp = 0;
        for (int seed = 1; seed <= 60; seed++) {
            RuleVote b = game(seed, seed % 3, (seed + 1) % 3);
            finish(b);
            for (int i = 0; i < b.nlog; i++) {
                if (b.logRule[i] < 0) continue;
                int y = 0, n = 0, sy = 0, sn = 0;
                for (int s = 0; s < P; s++) {
                    int v = (b.logVotes[i] >> 3 * s & 7) - 1;
                    if (v == YES) y++;
                    else if (v == NO) n++;
                    else if (v == SYES) sy++;
                    else if (v == SNO) sn++;
                }
                if (y != n || sy != sn) continue;
                levels++;
                if (b.logUp[i]) levelUp++;
            }
        }
        ok(table3 && level && levels > 0 && levelUp == 0, "(3) 같으면 안 오른다: 낸 사람을 뺀 여덟 표가 찬성 넷 반대 넷이면 못 오르고 찬성 다섯 반대 셋이면 오른다. 꼭 찬성 하나와 꼭 반대 하나를 빼고 남은 표가 셋 대 셋이어도 못 오른다. 봇 60판에서 찬반이 같았던 표 " + levels + "번 가운데 오른 것 " + levelUp + "번");

        // ---- (5) the count ----
        int[][] ch = {{2, 1, 1, 0}, {0, 0, 4, 0}, {1, 1, 1, 1}, {3, 0, 0, 0}, {0, 2, 0, 3}, {3, 1, 0, 1}, {0, 0, 0, 2}, {1, 0, 2, 0}, {0, 0, 0, 0}};
        int red3 = RuleVote.rule(WORTH, 0, 3, 0), red0 = RuleVote.rule(WORTH, 0, 0, 1), redTop = RuleVote.rule(TOPL, 0, 2, 2), fewest = RuleVote.rule(FEW, 0, 3, 3), most = RuleVote.rule(MANY, 0, 1, 4), noGreen = RuleVote.rule(NONE, 2, 2, 5),
            allFour = RuleVote.rule(ALL, 0, 3, 6), blueTop = RuleVote.rule(TOPG, 1, 3, 7), redTop3 = RuleVote.rule(TOPL, 0, 3, 8);
        String[] got = {list(scores(ch, new int[0])), list(scores(ch, new int[] {red3})), list(scores(ch, new int[] {red3, red0})), list(scores(ch, new int[] {red0, red3})), list(scores(ch, new int[] {redTop})), list(scores(ch, new int[] {fewest, most})),
            list(scores(ch, new int[] {noGreen})), list(scores(ch, new int[] {allFour, blueTop})), list(scores(ch, new int[] {red0, redTop3})), list(scores(ch, new int[] {red3, redTop, fewest, noGreen, allFour}))};
        String[] want = {"4 4 4 3 5 5 2 3 0", "8 4 6 9 5 11 2 5 0", "2 4 3 0 5 2 2 2 0", "8 4 6 9 5 11 2 5 0", "4 4 4 1 5 3 2 3 0", "4 4 4 3 4 4 2 3 3", "4 4 4 5 7 7 4 3 2", "4 4 7 3 8 5 2 3 0", "2 4 3 -3 5 -1 2 2 0", "8 4 9 9 7 11 4 5 5"};
        int wrongCount = 0;
        String firstWrong = "";
        for (int i = 0; i < want.length; i++) if (!got[i].equals(want[i]) && wrongCount++ == 0) firstWrong = " — " + i + "째 판: " + got[i] + " (기대 " + want[i] + ")";
        int[][] none = new int[P][C];
        for (int s = 0; s < P; s++) none[s] = new int[] {ch[s][0], ch[s][1], ch[s][2], 0};
        int[] noYellow = scores(none, new int[] {RuleVote.rule(TOPG, 3, 3, 0)}), plain = scores(none, new int[0]);
        boolean nobody = Arrays.equals(noYellow, plain);
        int[][] moved = new int[P][];
        for (int s = 0; s < P; s++) moved[s] = (int[]) ch[s].clone();
        RuleVote.act(moved, DROP, 0);
        String dropRed = "";
        for (int s = 0; s < P; s++) dropRed += moved[s][0];
        for (int s = 0; s < P; s++) moved[s] = (int[]) ch[s].clone();
        RuleVote.act(moved, HAND, 2);
        String handGreen = "";
        for (int s = 0; s < P; s++) handGreen += moved[s][2];
        for (int s = 0; s < P; s++) moved[s] = (int[]) ch[s].clone();
        moved[6][3] = RuleVote.MOST;
        RuleVote.act(moved, TAKE, 3);
        String takeYellow = "";
        for (int s = 0; s < P; s++) takeYellow += moved[s][3];
        ok(wrongCount == 0 && nobody && dropRed.equals("100202000") && handGreen.equals("041100011") && takeYellow.equals("112142911"),
            "(5) 점수 계산기: 칩 하나는 1점(" + got[0] + "), 「빨강 하나는 3점」이면 " + got[1] + ", 같은 색 값을 정한 규칙이 둘이면 나중에 오른 것이 이긴다(3점 다음 0점 " + got[2] + ", 0점 다음 3점은 3점 그대로). 「빨강 1등은 2점 잃어요」는 빨강 셋인 두 자리 모두(" + got[4]
                + "), 「칩 꼴찌」와 「칩 1등」도 같은 자리 모두(" + got[5] + "), 「초록 없으면」 " + got[6] + ", 「네 색 모으면」과 「파랑 1등」 " + got[7] + ", 점수는 0 아래로 내려간다(" + got[8] + "), 다섯 규칙을 함께 올리면 " + got[9]
                + ". 아무도 없는 색에는 1등이 없다. 칩을 옮기는 규칙: 「빨강 있으면 하나씩 내요」 빨강 " + dropRed + ", 「초록을 다음 사람에게 줘요」 초록 " + handGreen + "(모두 한꺼번에), 「모두 노랑 하나씩 받아요」 노랑 " + takeYellow + "(아홉 개가 상한)" + firstWrong);

        // ---- (4) the secret rule counts at the end only ----
        g = game(11, -1, Game.NORMAL);
        boolean laid = to(g, TALK);
        hold(g, 0, RuleVote.S_FEW);
        hold(g, 1, RuleVote.S_ALL);
        int[][] four = new int[P][];
        for (int s = 0; s < P; s++) four[s] = s == 0 ? new int[] {1, 1, 0, 0} : s == 1 ? new int[] {1, 1, 1, 1} : new int[] {1, 2, 0, 0};
        chips(g, four);
        boolean publicOnly = g.pts[0] == 2 && g.pts[1] == 4 && g.pts[2] == 3 && g.fin[0] == 0;
        press(g, '#');
        String shownBoard = boardNumbers(g), publicBoard = sorted(g.pts);
        press(g, '#');
        int[] ptsWere = (int[]) g.pts.clone();
        g.reveal();
        boolean added = g.extra[0] == RuleVote.BONUS[RuleVote.S_FEW - C] && g.fin[0] == 2 + g.extra[0] && g.extra[1] == RuleVote.BONUS[RuleVote.S_ALL - C] && g.fin[1] == 4 + g.extra[1] && Arrays.equals(ptsWere, g.pts);
        boolean ranked = g.place(1) == 1 && g.place(0) > 1;
        for (int a = 0; a < P; a++) for (int b = 0; b < P; b++) ranked &= g.fin[a] > g.fin[b] == g.place(a) < g.place(b);
        int early = 0, earlyWrong = 0, lateWrong = 0, extras = 0, reranked = 0;
        for (int seed = 1; seed <= 60; seed++) {
            RuleVote b = game(seed, seed % 3, (seed + 1) % 3);
            int[] out = new int[P];
            while (b.phase < REVEAL && !b.over) {
                PlayCheck.turn(b);
                if (b.phase >= REVEAL) break;
                RuleVote.tally(out, b.chip, b.board, b.nb);
                early++;
                for (int s = 0; s < P; s++) if (b.pts[s] != out[s] || b.fin[s] != 0 || b.extra[s] != 0) earlyWrong++;
            }
            finish(b);
            for (int s = 0; s < P; s++) {
                int e = RuleVote.secretPts(b.secret[s], s, b.chip[s], b.board, b.nb), byPts = 1;
                for (int o = 0; o < P; o++) if (b.pts[o] > b.pts[s]) byPts++;
                if (b.extra[s] != e || b.fin[s] != b.pts[s] + e) lateWrong++;
                extras += e;
                if (byPts != b.place(s)) reranked++;
            }
        }
        ok(laid && publicOnly && shownBoard.equals(publicBoard) && added && ranked && earlyWrong == 0 && lateWrong == 0 && extras > 0 && reranked > 0,
            "(4) 나만의 규칙은 끝에: 칩 둘인 자리(나만의 규칙 「" + RuleVote.secretText(RuleVote.S_FEW) + "」)의 점수는 판이 끝나기 전에 2점이고 # 점수판에도 공개 점수만 뜬다(" + shownBoard + "). 끝나면 " + g.fin[0] + "점이 되고, 네 색을 쥔 자리는 4점에서 " + g.fin[1]
                + "점이 되어 1등이다. 등수는 나만의 규칙을 더한 점수 순이다. 봇 60판에서 끝나기 전 " + early + "걸음 동안 점수는 늘 오른 규칙만으로 센 값이고(어긋난 것 " + earlyWrong + "), 끝난 뒤 540자리의 점수는 그 값에 나만의 규칙을 더한 것이며(어긋난 것 " + lateWrong
                + ") 나만의 규칙으로 얻은 점수는 모두 " + extras + "점, 그 때문에 등수가 바뀐 자리는 " + reranked + "곳이다");

        nineSecrets();

        // ---- information: the deal ----
        int deals = 0, wrongDeal = 0;
        for (int seed = 1; seed <= 100; seed++, deals++) {
            g = game(seed, Game.NORMAL, Game.NORMAL);
            int mask = 0;
            for (int s = 0; s < P; s++) {
                mask |= 1 << g.secret[s];
                if (g.chip[s][0] + g.chip[s][1] + g.chip[s][2] + g.chip[s][3] != RuleVote.DEAL) wrongDeal++;
            }
            if (mask != (1 << RuleVote.SECRETS) - 1) wrongDeal++;
        }
        ok(wrongDeal == 0, "정보 구조: 나눠 주기 — " + deals + "판 모두 나만의 규칙 아홉 가지가 아홉 자리에 하나씩 겹치지 않게 돌아가고 자리마다 칩이 넷이다 (어긋난 판 " + wrongDeal + ")");

        // ---- information: a bot's decisions with the secret rules handed round behind its back ----
        for (int seed = 1; seed <= 40; seed++) {
            g = game(seed, seed % 2 == 0 ? Game.NORMAL : Game.HARD, seed % 3 == 0 ? Game.NORMAL : Game.HARD);
            for (int n = 0; n < CAP && !g.over; n++) {
                if (!g.busy) {
                    PlayCheck.tick(g);
                    continue;
                }
                probe(g);
                if (PlayCheck.think(g)) g.busy = false;
            }
        }
        int compared = seen[Game.NORMAL][0] + seen[Game.HARD][0], apartN = seen[Game.NORMAL][2] + seen[Game.HARD][2], handed = seen[Game.NORMAL][1] + seen[Game.HARD][1];
        ok(seen[Game.NORMAL][0] > 1000 && seen[Game.HARD][0] > 1000 && handed >= 8 * compared && apartN == 0,
            "정보 구조: 봇의 판단 입력에 남의 나만의 규칙이 없다 — 봇 40판에서 봇이 규칙을 고르고(채움마다의 값), 표를 내고, 부탁을 받을지 셈하고, 누구에게 부탁할지 정할 때마다 그 봇만 빼고 다른 여덟 자리의 나만의 규칙을 몰래 돌려도 판단이 같다 (견준 판단 " + compared + "번: 보통 " + seen[Game.NORMAL][0]
                + " 어려움 " + seen[Game.HARD][0] + ", 바꿔 넣은 값 " + handed + "개, 달라진 판단 " + apartN + ")");
        ok(tells > 4000 && tellsApart == 0, "정보 구조: 어려움 봇이 남의 나만의 규칙을 짐작하는 입력은 공개된 표 기록뿐이다 — 표가 열릴 때마다 짐작 표를 고치는 셈을 아홉 자리의 나만의 규칙을 모두 돌려 놓고 다시 해도 같은 값이 나온다 (견준 줄 " + tells + ", 달라진 줄 " + tellsApart + ")");
        int endsApart = 0, pairs = 0;
        for (int seed = 1; seed <= 30; seed++, pairs++) { // and the change means something: the same seed played out with the secret rules handed round ends otherwise
            RuleVote a = quiet(seed, Game.NORMAL, Game.NORMAL), b = quiet(seed, Game.NORMAL, Game.NORMAL);
            swap(b, 4);
            finish(a);
            finish(b);
            boolean same = a.fin[4] == b.fin[4] && a.nb == b.nb;
            for (int i = 0; i < a.nb && same; i++) same = a.board[i] == b.board[i];
            for (int i = 0; i < a.nlog && same; i++) same = a.logVotes[i] == b.logVotes[i];
            if (!same) endsApart++;
        }
        ok(endsApart > pairs / 2, "정보 구조: 바꿔 넣은 것은 판에 뜻이 있다 — 같은 시드에서 한 봇만 빼고 나만의 규칙을 돌린 채 끝까지 두면 " + pairs + "판 가운데 " + endsApart + "판의 끝(오른 규칙, 표 기록, 그 봇의 점수)이 달라진다");

        // ---- information: the person's screen ----
        int shots = 0, apart = 0, shownRounds = 0, screens = 0;
        String where = "";
        for (int seed = 1; seed <= 12; seed++, screens++) {
            g = game(seed, -1, seed % 3);
            Random keys = new Random(seed * 31);
            for (int n = 0; n < CAP && !g.over && g.phase < REVEAL; n++) {
                if (!g.busy) {
                    String shot = painted(g);
                    int[] was = swap(g, 0);
                    if (!painted(g).equals(shot) && apart++ == 0) where = "시드 " + seed + " " + n + "째 바퀴";
                    System.arraycopy(was, 0, g.secret, 0, P);
                    shots++;
                }
                step(g, keys);
            }
            for (int t = 0; t < 40 && !g.over; t++) PlayCheck.turn(g);
            String end = painted(g);
            int[] was = swap(g, 0);
            if (g.phase == REVEAL && !painted(g).equals(end)) shownRounds++; // the secret rules are on the board now
            System.arraycopy(was, 0, g.secret, 0, P);
        }
        ok(apart == 0 && shots > 3000 && shownRounds == screens, "정보 구조: 그리기 상태에 남의 나만의 규칙이 없다 — 내 것만 그대로 두고 다른 여덟 자리의 나만의 규칙을 몰래 돌려도 밝히기 전까지 내 화면이 글자와 칠까지 같고(" + screens + "판 " + shots + "장, 점수판과 소문을 띄운 화면 포함), 밝히는 화면부터 달라진다 ("
            + shownRounds + "판)" + (apart == 0 ? "" : " — 달라진 곳: " + where));

        // ---- promises: what a word does to a vote ----
        int words = 0, wordReds = 0;
        String wordWrong = "";
        for (int seed = 1; seed <= 30 && words < 12; seed++) {
            int[] noneBad = word(seed, 4, 0, 0, false), keptBad = word(seed, 4, 0, 1, false), noneGood = word(seed, 4, 3, 0, false), brokeGood = word(seed, 4, 3, 2, false), calcSmall = word(seed, 1, 0, 3, false),
                calcBig = word(seed, 4, 0, 3, false);
            if (noneBad == null || keptBad == null || noneGood == null || brokeGood == null || calcSmall == null || calcBig == null) continue;
            words++;
            boolean fine = is(noneBad, 0, -1, 0, 0) && is(keptBad, 1, Pact.LIVE, 0, 1) && keptBad[4] == 1 && is(noneGood, 1, -1, 0, 0) && is(brokeGood, 0, Pact.BROKEN, -2, 0) && is(calcSmall, 1, Pact.LIVE, 0, 1) && is(calcBig, 0, Pact.BROKEN, -2, 0);
            if (!fine && wordReds++ == 0) wordWrong = "시드 " + seed + ": 약속 없이 나쁜 규칙 " + Arrays.toString(noneBad) + ", 지키는 자리 " + Arrays.toString(keptBad) + ", 약속 없이 좋은 규칙 " + Arrays.toString(noneGood) + ", 깨는 자리 " + Arrays.toString(brokeGood) + ", 계산형 "
                + Arrays.toString(calcSmall) + " " + Arrays.toString(calcBig);
        }
        ok(words >= 8 && wordReds == 0, "약속의 뜻: 「찬성해 줘요 다음엔 내가 해 줄게요」의 앞 절반 — 제 빨강 넷이 0점이 되는 규칙에 봇은 약속이 없으면 반대하고, 약속을 지키는 자리(의리형)는 찬성한다(약속은 서 있고 앞 절반이 끝난 것으로 남는다). 제 빨강 넷이 3점이 되는 규칙에는 약속이 없으면 찬성하지만 깨기로 한 자리(변덕형, 깨는 수)는 약속과 반대로 반대한다(깨진 약속, 낸 사람의 믿음 -2). 계산형은 1점 잃는 규칙이면 나중에 받을 찬성을 보고 지키고 4점 잃는 규칙이면 깬다 ("
            + words + "판" + (wordReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + wordReds + ", 첫 판 " + wordWrong) + ")");
        int dues = 0, dueReds = 0;
        String dueWrong = "";
        for (int seed = 1; seed <= 30 && dues < 12; seed++) {
            int[] noneBad = word(seed, 4, 0, 0, true), keptBad = word(seed, 4, 0, 1, true), noneGood = word(seed, 4, 3, 0, true), brokeGood = word(seed, 4, 3, 2, true);
            if (noneBad == null || keptBad == null || noneGood == null || brokeGood == null) continue;
            dues++;
            boolean fine = is(noneBad, 0, -1, 0, 0) && is(keptBad, 1, Pact.KEPT, 1, 1) && is(noneGood, 1, -1, 0, 0) && is(brokeGood, 0, Pact.BROKEN, -2, 1);
            if (!fine && dueReds++ == 0) dueWrong = "시드 " + seed + ": 약속 없이 나쁜 규칙 " + Arrays.toString(noneBad) + ", 갚는 자리 " + Arrays.toString(keptBad) + ", 약속 없이 좋은 규칙 " + Arrays.toString(noneGood) + ", 안 갚는 자리 " + Arrays.toString(brokeGood);
        }
        ok(dues >= 8 && dueReds == 0, "약속의 뜻: 뒤 절반 — 찬성을 받았던 자리는 상대가 낸 다음 규칙이 제게 나빠도 약속을 지키면 찬성하고(지킨 약속, 상대의 믿음 +1), 제게 좋은 규칙이어도 깨기로 했으면 반대한다(깨진 약속, 믿음 -2). 약속이 없을 때는 나쁜 규칙에 반대, 좋은 규칙에 찬성이다 (" + dues + "판"
            + (dueReds == 0 ? ", 어긋난 판 0" : ", 어긋난 판 " + dueReds + ", 첫 판 " + dueWrong) + ")");

        // ---- the same seed and the same keys: the same promises with the same outcomes ----
        int sameRounds = 0, made = 0, talked = 0, settled = 0;
        for (int seed = 1; seed <= 8; seed++) {
            RuleVote a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < CAP && !a.over; n++) {
                if (!a.busy && a.phase == RuleVote.P_PICK && a.cur == 0 && a.time == RuleVote.PICK_T - 3) { // the person's turn: a rule, then 말 걸기 to the first seat
                    char[] talk = {'5', '*', '5', '5'};
                    for (int k = 0; k < talk.length; k++) {
                        press(a, talk[k]);
                        press(b, talk[k]);
                    }
                }
                step(a, ka);
                step(b, kb);
            }
            boolean eq = a.over && b.over && state(a).equals(state(b));
            for (int p = 0; p < a.pact.np; p++) {
                if (a.pact.from[p] == 0) talked++;
                if (a.pact.state[p] == Pact.KEPT || a.pact.state[p] == Pact.BROKEN) settled++;
            }
            if (eq) sameRounds++;
            made += a.pact.np;
        }
        ok(sameRounds == 8 && talked > 0 && settled > 0, "같은 시드 같은 키면 약속의 결과가 같다: 여덟 판을 같은 키로 두 번 돌리면 약속 " + made + "건(내가 건 것 " + talked + "건, 지켜지거나 깨진 것 " + settled + "건)의 상대, 뽑힌 수, 지킴과 깨짐, 믿음과 판의 기록이 모두 같다 (" + sameRounds + "/8)");

        // ---- clocks ----
        int slowest = 0, ended = 0;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, Game.NORMAL);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (g.over) ended++;
            slowest = Math.max(slowest, ticks);
        }
        int open = P * Table.OPEN_T, mine = RuleVote.LAPS, others = RuleVote.TURNS - mine;
        int worst = others * (RuleVote.ASK_T + RuleVote.SHOW_T + RuleVote.VOTE_T + open + RuleVote.RESULT_T) + mine * (RuleVote.PICK_T + RuleVote.TALK_T + RuleVote.HOLD_T + open + RuleVote.RESULT_T) + RuleVote.REVEAL_T;
        ok(ended == 20 && slowest <= 3600 && worst <= 3600, "시간 초과: 아무 키도 누르지 않아도 판이 끝난다 — 내 차례는 15초 뒤 넘어가고, 표는 8초 뒤 켜진 쪽(내 점수가 오르면 찬성)의 보통 표가 나간다. 스무 판 가운데 가장 긴 판 " + slowest + "틱, 모든 시계가 다 차는 가장 나쁜 경우도 " + worst
            + "틱으로 3600틱(6분) 안이다");

        String disk = onDisk();
        int earliest = RuleVote.TURNS * RuleVote.PASS_T + RuleVote.REVEAL_T, listEnded = 0, twiceShown = 0, lates = 0, fastest = CAP, latest = 0, lastFive = 0, length = 0;
        for (int seed = 1; seed <= 20; seed++) {
            int[] v = playList(seed);
            if (v[0] > 0) listEnded++;
            if (v[2] >= 2) twiceShown++;
            lates += v[4];
            fastest = Math.min(fastest, v[0]);
            latest = Math.max(latest, v[0]);
            lastFive = v[1];
            length = v[3];
        }
        ok(listEnded == 20 && twiceShown == 20 && lates == 0 && lastFive < earliest && (disk == null || disk.equals(KEYLIST)) && RuleVote.REVEAL_T >= 70 && length + 102 <= 4200,
            "키 목록: keys/g74-rule-vote.keys 를 틱으로 옮겨 스무 판에 넣으면 예외 없이 모두 끝나고(가장 이른 판 " + fastest + "틱, 가장 늦은 판 " + latest + "틱, 목록 길이 " + length + "틱) 나만의 규칙을 밝히는 " + RuleVote.REVEAL_T + "틱 동안 시작된 걸음이 판마다 둘 이상이다 (" + twiceShown
                + "/20). 마지막 5 는 " + lastFive + "틱째로, 열여덟 차례가 모두 넘어가는 가장 이른 끝(" + earliest + "틱)보다 앞이고 판이 끝난 뒤의 5 는 " + lates + "개다" + (disk == null ? " (키 목록 파일은 이 자리에서 못 읽어 박아 둔 사본으로 봤다)" : " (파일이 시험에 박아 둔 사본과 같다)"));

        // ---- determinism ----
        int sameEnds = 0;
        for (int seed = 1; seed <= 6; seed++) {
            RuleVote a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 7), kb = new Random(seed * 7);
            for (int n = 0; n < CAP && !a.over; n++) {
                step(a, ka);
                step(b, kb);
            }
            String pa = "", pb = "";
            for (int s = 0; s < P; s++) {
                pa += a.place(s) + a.note(s);
                pb += b.place(s) + b.note(s);
            }
            if (a.over && b.over && state(a).equals(state(b)) && pa.equals(pb) && painted(a).equals(painted(b))) sameEnds++;
        }
        ok(sameEnds == 6, "결정론: 같은 시드와 같은 키로 두 번 둔 여섯 판이 끝까지 같다 (오른 규칙, 표 기록, 약속, 등수, 마지막 화면 — " + sameEnds + "/6)");

        // ---- the bots ----
        String[] lines = {series(Game.EASY, Game.EASY), series(Game.NORMAL, Game.NORMAL), series(Game.HARD, Game.HARD), series(Game.HARD, Game.NORMAL), series(Game.NORMAL, Game.HARD), series(Game.EASY, Game.NORMAL),
            "약속 있음 대 없음 (보통 아홉, 같은 시드 100판, 0번 자리): 약속을 쓰는 자리 — " + line(run(Game.NORMAL, Game.NORMAL, false)) + " / 약속을 안 쓰는 자리 — " + line(run(Game.NORMAL, Game.NORMAL, true)),
        };
        ok(lines[1].equals(series(Game.NORMAL, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < lines.length; i++) ok(lines[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + lines[i]);
        int[] hard = run(Game.HARD, Game.NORMAL, false), normal = run(Game.NORMAL, Game.NORMAL, false), easy = run(Game.EASY, Game.NORMAL, false);
        ok(hard[0] < normal[0] && normal[0] < easy[0], "    어려움 봇은 보통 봇 여덟 사이에서 보통 봇보다 낫고 쉬움 봇은 못하다: 평균 " + avg(hard[0]) + "등 대 " + avg(normal[0]) + "등 대 " + avg(easy[0]) + "등, 1등 " + hard[1] + "판 대 " + normal[1] + "판 대 " + easy[1] + "판");
        int[] with = run(Game.NORMAL, Game.NORMAL, false), without = run(Game.NORMAL, Game.NORMAL, true);
        String pacts = "약속 있음 대 없음, 차: 평균 등수 " + avg(with[0]) + "등 대 " + avg(without[0]) + "등, 1등 " + with[1] + "판 대 " + without[1] + "판, 평균 점수 " + avg(with[2]) + "점 대 " + avg(without[2]) + "점";
        ok(pacts.equals(PINNED_PACTS), "    " + pacts);
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    static final String[] PINNED = {
        "쉬움 아홉 100판: 0번 자리 평균 4.81등 1등 16판 평균 6.54점 (아홉 자리 평균 6.73점), 오른 규칙 766 못 오른 규칙 862 넘긴 차례 172, 여덟째에 밀려 내려간 규칙 120, 넷 대 넷 318번, 꼭 표 476번, 약속 446건 가운데 지킨 것 298 깨진 것 51, 공개 점수가 모두 같게 끝난 판 0, 판 길이 평균 978틱",
        "보통 아홉 100판: 0번 자리 평균 4.62등 1등 16판 평균 7.74점 (아홉 자리 평균 7.32점), 오른 규칙 1009 못 오른 규칙 766 넘긴 차례 25, 여덟째에 밀려 내려간 규칙 320, 넷 대 넷 205번, 꼭 표 758번, 약속 1555건 가운데 지킨 것 638 깨진 것 220, 공개 점수가 모두 같게 끝난 판 0, 판 길이 평균 1034틱",
        "어려움 아홉 100판: 0번 자리 평균 4.31등 1등 20판 평균 6.99점 (아홉 자리 평균 6.34점), 오른 규칙 1080 못 오른 규칙 701 넘긴 차례 19, 여덟째에 밀려 내려간 규칙 388, 넷 대 넷 195번, 꼭 표 466번, 약속 1549건 가운데 지킨 것 663 깨진 것 270, 공개 점수가 모두 같게 끝난 판 0, 판 길이 평균 1036틱",
        "어려움 하나와 보통 여덟 100판: 0번 자리 평균 4.21등 1등 22판 평균 8.49점 (아홉 자리 평균 7.31점), 오른 규칙 1012 못 오른 규칙 763 넘긴 차례 25, 여덟째에 밀려 내려간 규칙 325, 넷 대 넷 195번, 꼭 표 744번, 약속 1569건 가운데 지킨 것 595 깨진 것 255, 공개 점수가 모두 같게 끝난 판 0, 판 길이 평균 1034틱",
        "보통 하나와 어려움 여덟 100판: 0번 자리 평균 4.24등 1등 25판 평균 7.31점 (아홉 자리 평균 6.43점), 오른 규칙 1066 못 오른 규칙 718 넘긴 차례 16, 여덟째에 밀려 내려간 규칙 373, 넷 대 넷 204번, 꼭 표 488번, 약속 1562건 가운데 지킨 것 658 깨진 것 261, 공개 점수가 모두 같게 끝난 판 0, 판 길이 평균 1037틱",
        "쉬움 하나와 보통 여덟 100판: 0번 자리 평균 5.92등 1등 4판 평균 5.73점 (아홉 자리 평균 7.72점), 오른 규칙 890 못 오른 규칙 879 넘긴 차례 31, 여덟째에 밀려 내려간 규칙 208, 넷 대 넷 256번, 꼭 표 668번, 약속 1434건 가운데 지킨 것 589 깨진 것 220, 공개 점수가 모두 같게 끝난 판 0, 판 길이 평균 1032틱",
        "약속 있음 대 없음 (보통 아홉, 같은 시드 100판, 0번 자리): 약속을 쓰는 자리 — 0번 자리 평균 4.62등 1등 16판 평균 7.74점 (아홉 자리 평균 7.32점), 오른 규칙 1009 못 오른 규칙 766 넘긴 차례 25, 여덟째에 밀려 내려간 규칙 320, 넷 대 넷 205번, 꼭 표 758번, 약속 1555건 가운데 지킨 것 638 깨진 것 220, 공개 점수가 모두 같게 끝난 판 0, 판 길이 평균 1034틱 / 약속을 안 쓰는 자리 — 0번 자리 평균 4.74등 1등 14판 평균 7.66점 (아홉 자리 평균 7.42점), 오른 규칙 1003 못 오른 규칙 775 넘긴 차례 22, 여덟째에 밀려 내려간 규칙 315, 넷 대 넷 216번, 꼭 표 766번, 약속 1368건 가운데 지킨 것 580 깨진 것 194, 공개 점수가 모두 같게 끝난 판 0, 판 길이 평균 1035틱",
    };
    static final String PINNED_PACTS = "약속 있음 대 없음, 차: 평균 등수 4.62등 대 4.74등, 1등 16판 대 14판, 평균 점수 7.74점 대 7.66점";
}
