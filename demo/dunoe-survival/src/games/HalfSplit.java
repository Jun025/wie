/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 반반 가르기 (G78): the person and two rivals, and ten guests who are not ranked. Each guest has a yes or a no
 * to twelve habits and likings (the table is dealt from the seed and hidden). First everyone may ask up to eight
 * questions, one guest about one trait each, and sees the answers alone. Then the three take turns putting a
 * sentence to the ten: a trait as it is, 「A 가 아니에요」, 「A 이면서 B」 or 「A 이거나 B」. Every guest answers
 * by the table, and a sentence that splits them five and five is a point. Three sentences each in the first
 * round, four in the second. Most points wins; level, whoever asked fewer questions.
 *
 * What the plan left open and is settled here:
 * - The questions are each seat's own, all at once: the person has a minute for its eight (# ends it early, and
 *   a question not asked counts in a tie), the bots ask theirs in a job before it.
 * - A turn is 25 s: 2 8 the trait, 4 6 how the sentence is made, 5 puts it (a joined one after 2 8 for its
 *   second trait). # is 5 in a turn, a key the result card does not hear. Out of time, the sentence on the line
 *   is put, or when that one is spent the first that is not. 0 shows the person its own sentences so far.
 * - Who put which sentence is public, and a sentence anyone has put is spent for everyone (「A 이면서 B」 and
 *   「B 이면서 A」 are one sentence). How the ten answered is shown to the one who put it, at once, and to nobody
 *   else until the end: then the whole table is opened and each seat's seven sentences with their counts
 *   (OPEN_T ticks), and only then is anyone's score but the person's own on screen.
 * - A plain or negated sentence tells its seat how many guests have that trait (cnt), which is what the later
 *   sentences are built on: a trait found at five gives its negation for certain, two traits of three give an
 *   「이거나」 that is five when exactly one guest has both.
 * - No promises: the plan has none here, so Pact is not used. The screen is not Table's either (that is for six
 *   to ten ranked seats): the board is the ten by twelve table, filled only where the person asked.
 *
 * A bot reads what it asked (seen, ans), what its own sentences told it (cnt) and what is public (used): never
 * the table, another seat's answers or another seat's counts (../../test/HalfSplitCheck turns over every cell a
 * bot has not seen and its choice stays). 쉬움 asks eight cells at random and puts any sentence not yet put.
 * 보통 asks four guests about each of two traits and puts the plain or negated sentence whose yes count looks
 * nearest to five, a cell not seen counted as half a yes. 어려움 asks six guests about one trait and weighs every
 * sentence by its chance of exactly five: a cell not seen is a coin, two traits whose counts it knows are
 * weighed by how many guests can have both. It weighs SLICE sentences a think().
 */

import javax.microedition.lcdui.Graphics;

final class HalfSplit extends Game {
    static final int P = 3, GUESTS = 10, TRAITS = 12, HALF = 5, ASKS = 8, ROUND1 = 3, ROUND2 = 4, EACH = ROUND1 + ROUND2, TURNS = P * EACH;
    static final int ALL = (1 << GUESTS) - 1, PAIRS = TRAITS * (TRAITS - 1) / 2, SENTENCES = 2 * TRAITS + 2 * PAIRS;
    /** How a sentence is made, in the order 4 and 6 step through. */
    static final int PLAIN = 0, AND = 1, OR = 2, NOT = 3;
    /** The twelve traits: how each reads put to the guests, and its short name in the table and in a joined sentence. */
    static final String[] LONG = {"아침에 일찍 일어나요", "매운 음식을 좋아해요", "빗소리를 좋아해요", "콧노래를 자주 불러요", "여름보다 겨울이 좋아요", "산보다 바다가 좋아요", "할 일을 적어 둬요", "밥보다 국수가 좋아요",
        "안 가 본 길로 다녀요", "책을 자주 읽어요", "단것을 자주 찾아요", "낮잠을 자주 자요"};
    static final String[] SHORT = {"아침형", "매운맛파", "빗소리파", "콧노래파", "겨울파", "바다파", "메모파", "국수파", "모험파", "독서파", "단것파", "낮잠파"};
    static final String[] JOIN = {"그대로", "이면서", "이거나", "아니에요"};
    /** What a dealt table keeps: every trait's yes count within these, no more than FIVES traits at five, and at least JOINED joined sentences at five. */
    static final int MIN_YES = 2, MAX_YES = 8, FIVES = 2, JOINED = 8;
    static final int P_PLAN = 0, P_ASK = 1, P_GAP = 2, P_BOT = 3, P_MINE = 4, P_SAID = 5, P_OPEN = 6;
    static final int ASK_T = 600, LAST_T = 15, GAP_T = 20, MINE_T = 250, SAID_T = 15, MINE_SAID_T = 25, PAGE_T = 30, OPEN_T = (1 + P) * PAGE_T;
    /** 어려움 weighs this many sentences a think(). A chance is out of ONE; BLIND is a joined sentence of two traits nothing is known of. It asks HARD_ASKS questions and keeps the rest for a tie. */
    static final int SLICE = 6, ONE = 4096, BLIND = 239, HARD_ASKS = 6;
    private static final int J_PLAN = 0, J_PICK = 1;
    /** Whose sentences each page of the end shows, after the page of the table. */
    private static final int[] ORDER = {1, 2, 0};
    private static final int GX = 54, CW = 18, RH = 13;
    /** The two traits of each pair, and n choose k. */
    private static final int[] LO = new int[PAIRS], HI = new int[PAIRS];
    private static final int[][] C = new int[GUESTS + 1][GUESTS + 1];

    static {
        for (int a = 0, i = 0; a < TRAITS; a++) for (int b = a + 1; b < TRAITS; b++, i++) {
            LO[i] = a;
            HI[i] = b;
        }
        for (int n = 0; n <= GUESTS; n++) for (int k = 0; k <= n; k++) C[n][k] = k == 0 || k == n ? 1 : C[n - 1][k - 1] + C[n - 1][k];
    }

    /** Hidden: by trait, the guests who say yes, a bit a guest. */
    final int[] yes = new int[TRAITS];
    /** What a seat knows, by trait: the guests it asked, which of them said yes, and the yes count a sentence of its own told it (-1 = none did). */
    final int[][] seen = new int[P][TRAITS], ans = new int[P][TRAITS], cnt = new int[P][TRAITS];
    /** By seat: questions asked, sentences put, points. The sentences in order, and how many guests said yes to each. */
    final int[] asked = new int[P], said = new int[P], pts = new int[P];
    final int[][] sent = new int[P][EACH], got = new int[P][EACH];
    /** Public: the sentences anyone has put. */
    final boolean[] used = new boolean[SENTENCES];
    int phase, turnNo, lead, wait, last;
    /** The person's choice: trait, guest, how the sentence is made, its second trait, and whether that one is being chosen. The list of its own sentences is up. */
    int ca, cg, cc, cb, step;
    boolean log;
    /** The bot job: the seat, where the weighing started and how far it is, the best sentence so far and its weight. */
    int job, jobSeat, jobR, jobAt, jobBest, jobBestV;
    private final int[] dp = new int[HALF + 1];

    int id() {
        return 78;
    }

    int tags() {
        return tags(DEDUCE, 0, BUNDLE2);
    }

    String name() {
        return "반반 가르기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(tint());
        g.fillRect(cx - 10, cy - 9, 10, 18);
        g.setColor(Ui.PAPER_DIM);
        g.fillRect(cx, cy - 9, 10, 18);
    }

    // ---- sentences ----
    /** A sentence's number: 「A 이면서 B」 and 「B 이면서 A」 are the same one. */
    static int id(int kind, int a, int b) {
        if (kind == PLAIN) return a;
        if (kind == NOT) return TRAITS + a;
        int lo = Math.min(a, b), hi = Math.max(a, b);
        return 2 * TRAITS + (kind == OR ? PAIRS : 0) + lo * (2 * TRAITS - lo - 1) / 2 + hi - lo - 1;
    }

    static int kind(int id) {
        return id < TRAITS ? PLAIN : id < 2 * TRAITS ? NOT : id < 2 * TRAITS + PAIRS ? AND : OR;
    }

    static int first(int id) {
        return id < 2 * TRAITS ? id % TRAITS : LO[(id - 2 * TRAITS) % PAIRS];
    }

    /** The second trait of a joined sentence, -1 of any other. */
    static int second(int id) {
        return id < 2 * TRAITS ? -1 : HI[(id - 2 * TRAITS) % PAIRS];
    }

    private static boolean closed(String n) {
        return (n.charAt(n.length() - 1) - 0xAC00) % 28 != 0;
    }

    /** How a sentence reads: one line of fourteen letters at the most. */
    static String text(int kind, int a, int b) {
        if (kind == PLAIN) return LONG[a];
        String x = SHORT[a];
        if (kind == NOT) return x + (closed(x) ? "이 아니에요" : "가 아니에요");
        String y = SHORT[b];
        return x + (closed(x) ? "이" : "") + (kind == AND ? "면서 " : "거나 ") + y + (closed(y) ? "이에요" : "예요");
    }

    static String text(int id) {
        return text(kind(id), first(id), second(id));
    }

    static int bits(int m) {
        int n = 0;
        for (; m != 0; m &= m - 1) n++;
        return n;
    }

    /** The guests who say yes to a sentence: the table as it is, joined ones too. */
    int mask(int id) {
        int k = kind(id), a = yes[first(id)];
        if (k == PLAIN) return a;
        if (k == NOT) return ~a & ALL;
        int b = yes[second(id)];
        return k == AND ? a & b : a | b;
    }

    boolean says(int guest, int id) {
        return (mask(id) >> guest & 1) != 0;
    }

    int tally(int id) {
        return bits(mask(id));
    }

    // ---- the table ----
    /** Whether a table is one the game deals: see MIN_YES. */
    static boolean fair(int[] t) {
        int fives = 0, least = GUESTS, most = 0, joined = 0;
        for (int a = 0; a < TRAITS; a++) {
            int n = bits(t[a]);
            if (n < MIN_YES || n > MAX_YES) return false;
            if (n == HALF) fives++;
            least = Math.min(least, n);
            most = Math.max(most, n);
            for (int b = a + 1; b < TRAITS; b++) joined += (bits(t[a] & t[b]) == HALF ? 1 : 0) + (bits(t[a] | t[b]) == HALF ? 1 : 0);
        }
        return fives <= FIVES && least <= 3 && most >= 7 && joined >= JOINED;
    }

    private void deal() {
        for (int tries = 0; tries < 40; tries++) {
            int fives = 0;
            for (int a = 0; a < TRAITS; a++) {
                int n = MIN_YES + rnd.nextInt(MAX_YES - MIN_YES + 1), m = 0;
                if (n == HALF && fives == FIVES) n = rnd.nextInt(2) == 0 ? HALF - 1 : HALF + 1;
                if (n == HALF) fives++;
                while (n > 0) {
                    int j = rnd.nextInt(GUESTS);
                    if ((m >> j & 1) != 0) continue;
                    m |= 1 << j;
                    n--;
                }
                yes[a] = m;
            }
            if (fair(yes)) return;
        }
    }

    void begin() {
        deal();
        for (int s = 0; s < P; s++) {
            asked[s] = said[s] = pts[s] = 0;
            for (int a = 0; a < TRAITS; a++) {
                seen[s][a] = ans[s][a] = 0;
                cnt[s][a] = -1;
            }
            for (int i = 0; i < EACH; i++) sent[s][i] = got[s][i] = -1;
        }
        for (int i = 0; i < SENTENCES; i++) used[i] = false;
        for (int i = 0; i <= HALF; i++) dp[i] = 0;
        lead = rnd.nextInt(P);
        turnNo = wait = ca = cg = cc = step = 0;
        cb = 1;
        last = -1;
        log = false;
        phase = P_PLAN;
        job = J_PLAN;
        jobSeat = jobR = jobAt = 0;
        jobBest = jobBestV = -1;
        busy = true;
    }

    // ---- what a seat does ----
    /** Seat s asks guest j about trait a. False, and nothing is spent, when its eight are gone or it has asked that already. */
    boolean ask(int s, int a, int j) {
        if (asked[s] >= ASKS || (seen[s][a] >> j & 1) != 0) return false;
        seen[s][a] |= 1 << j;
        if ((yes[a] >> j & 1) != 0) ans[s][a] |= 1 << j;
        asked[s]++;
        return true;
    }

    /** Seat s puts a sentence to the ten. False, and nothing happens, when anyone has put it before. */
    boolean submit(int s, int id) {
        if (used[id] || said[s] >= EACH) return false;
        used[id] = true;
        int n = tally(id), i = said[s]++;
        sent[s][i] = id;
        got[s][i] = n;
        if (n == HALF) pts[s]++;
        if (kind(id) == PLAIN) cnt[s][id] = n;
        else if (kind(id) == NOT) cnt[s][first(id)] = GUESTS - n;
        last = s;
        return true;
    }

    /** A bot's eight questions, or fewer. */
    private void plan(int s) {
        int lvl = bot[s], a = rnd.nextInt(TRAITS), j = rnd.nextInt(GUESTS);
        if (lvl == EASY) {
            for (int i = 0; i < ASKS; i++) ask(s, rnd.nextInt(TRAITS), rnd.nextInt(GUESTS));
        } else if (lvl == NORMAL) {
            for (int i = 0; i < ASKS; i++) ask(s, (a + i / 4) % TRAITS, (j + i) % GUESTS);
        } else {
            for (int i = 0; i < HARD_ASKS; i++) ask(s, a, (j + i) % GUESTS);
        }
    }

    /** 보통: how near to five a plain or negated sentence looks to seat s (more is nearer, then the more it knows of the trait); never a joined one. */
    int near(int s, int id) {
        if (id >= 2 * TRAITS) return -1;
        int a = id % TRAITS, c = cnt[s][a], u = GUESTS - bits(seen[s][a]);
        int gap = c >= 0 ? 2 * Math.abs(c - HALF) : Math.abs(2 * bits(ans[s][a]) + u - GUESTS);
        return (2 * GUESTS - gap) * 16 + (c >= 0 ? GUESTS : GUESTS - u);
    }

    /** 어려움: the chance, out of ONE, that exactly five say yes to a sentence, by what seat s knows. */
    int odds(int s, int id) {
        int k = kind(id), a = first(id), na = cnt[s][a];
        if (k == PLAIN || k == NOT) {
            if (na >= 0) return na == HALF ? ONE : 0;
            int u = GUESTS - bits(seen[s][a]), need = HALF - bits(ans[s][a]);
            return need < 0 || need > u ? 0 : C[u][need] * ONE >> u;
        }
        int b = second(id), nb = cnt[s][b];
        if (na >= 0 && nb >= 0) { // both counts known: how many guests have both decides it
            int o = k == AND ? HALF : na + nb - HALF;
            return o < 0 || o > na || o > nb || nb - o > GUESTS - na ? 0 : C[na][o] * C[GUESTS - na][nb - o] * ONE / C[GUESTS][nb];
        }
        if (na < 0 && nb < 0 && seen[s][a] == 0 && seen[s][b] == 0) return BLIND;
        int ua = GUESTS - bits(seen[s][a]), ub = GUESTS - bits(seen[s][b]);
        int qa = na >= 0 && ua > 0 ? (na - bits(ans[s][a])) * ONE / ua : ONE / 2, qb = nb >= 0 && ub > 0 ? (nb - bits(ans[s][b])) * ONE / ub : ONE / 2;
        for (int i = 1; i <= HALF; i++) dp[i] = 0;
        dp[0] = ONE;
        for (int j = 0; j < GUESTS; j++) { // guest by guest: the chance of each count of yes so far, up to five
            int pa = (seen[s][a] >> j & 1) == 0 ? qa : (ans[s][a] >> j & 1) * ONE, pb = (seen[s][b] >> j & 1) == 0 ? qb : (ans[s][b] >> j & 1) * ONE;
            int p = k == AND ? pa * pb >> 12 : pa + pb - (pa * pb >> 12);
            for (int i = HALF; i > 0; i--) dp[i] = dp[i] * (ONE - p) + dp[i - 1] * p >> 12;
            dp[0] = dp[0] * (ONE - p) >> 12;
        }
        return dp[HALF];
    }

    /** Opens seat s's choice of a sentence: the weighing starts at sentence r and goes round. */
    void open(int s, int r) {
        jobSeat = s;
        jobR = r;
        jobAt = 0;
        jobBest = jobBestV = -1;
    }

    /** Weighs up to n more sentences nobody has put; true when all have been weighed and jobBest is the choice. */
    boolean weigh(int n) {
        int s = jobSeat, lvl = bot[s] < 0 ? NORMAL : bot[s];
        for (; n > 0 && jobAt < SENTENCES; n--, jobAt++) {
            int id = (jobR + jobAt) % SENTENCES;
            if (used[id]) continue;
            int v = lvl == EASY ? 0 : lvl == NORMAL ? near(s, id) : odds(s, id);
            if (v > jobBestV) {
                jobBestV = v;
                jobBest = id;
            }
        }
        return jobAt == SENTENCES;
    }

    /** The sentence seat s would put, all at once (the checks; the game weighs in slices). */
    int pick(int s, int r) {
        open(s, r);
        while (!weigh(SLICE)) {}
        return jobBest;
    }

    boolean think() {
        if (job == J_PLAN) {
            if (bot[jobAt] >= 0) plan(jobAt);
            if (++jobAt < P) return false;
            if (bot[0] < 0) {
                phase = P_ASK;
                clock(ASK_T);
            } else {
                gap();
            }
            return true;
        }
        if (!weigh(bot[jobSeat] == HARD ? SLICE : SENTENCES)) return false;
        put(jobSeat, jobBest);
        return true;
    }

    // ---- the round ----
    int turnSeat() {
        return (lead + turnNo) % P;
    }

    private void gap() {
        phase = P_GAP;
        wait = GAP_T;
        time = full = 0;
    }

    private void startTurn() {
        int s = turnSeat();
        if (bot[s] >= 0) {
            phase = P_BOT;
            job = J_PICK;
            open(s, rnd.nextInt(SENTENCES));
            busy = true;
        } else {
            phase = P_MINE;
            step = 0;
            cc = PLAIN;
            clock(MINE_T);
        }
    }

    /** The seat whose turn it is puts a sentence, and the turn is over if it was a new one. */
    private void put(int s, int id) {
        if (!submit(s, id)) {
            sound(Sound.BAD);
            return;
        }
        phase = P_SAID;
        wait = bot[s] < 0 ? MINE_SAID_T : SAID_T;
        time = full = 0;
        log = false;
        sound(bot[s] < 0 && got[s][said[s] - 1] == HALF ? Sound.GOOD : Sound.MOVE);
    }

    /** The sentence the person has on the line, or when that one is spent the first that is not. */
    int standing() {
        int id = id(cc, ca, cb);
        if (!used[id]) return id;
        for (id = 0; used[id]; id++) {}
        return id;
    }

    private void next() {
        if (++turnNo == TURNS) {
            phase = P_OPEN;
            wait = OPEN_T;
            sound(Sound.BIG);
        } else if (turnNo == P * ROUND1) {
            gap();
        } else {
            startTurn();
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || over) return;
        if (code == '0') {
            if (phase != P_PLAN && phase != P_OPEN) log = !log;
            return;
        }
        log = false;
        boolean up = act == UP, down = act == DOWN;
        if (phase == P_ASK) {
            if (code == '#') gap();
            else if (up || down) ca = (ca + (up ? TRAITS - 1 : 1)) % TRAITS;
            else if (act == LEFT || act == RIGHT) cg = (cg + (act == LEFT ? GUESTS - 1 : 1)) % GUESTS;
            else if (act == FIRE && ask(0, ca, cg)) {
                sound(Sound.TOGGLE);
                if (asked[0] == ASKS) clock(LAST_T);
            }
            if (cb == ca) cb = (ca + 1) % TRAITS;
        } else if (phase == P_MINE) {
            boolean fire = act == FIRE || code == '#';
            if (step == 0) {
                if (up || down) ca = (ca + (up ? TRAITS - 1 : 1)) % TRAITS;
                else if (act == LEFT || act == RIGHT) cc = (cc + (act == LEFT ? 3 : 1)) % 4;
                else if (fire && (cc == AND || cc == OR)) step = 1;
                else if (fire) put(0, id(cc, ca, cb));
                if (cb == ca) cb = (ca + 1) % TRAITS;
            } else if (up || down) {
                do cb = (cb + (up ? TRAITS - 1 : 1)) % TRAITS; while (cb == ca);
            } else if (act == LEFT) {
                step = 0;
            } else if (fire) {
                put(0, id(cc, ca, cb));
            }
        }
    }

    void tick() {
        if (phase == P_ASK) {
            if (timeUp()) gap();
        } else if (phase == P_GAP) {
            if (--wait <= 0) startTurn();
        } else if (phase == P_MINE) {
            if (timeUp()) put(0, standing()); // out of time: the sentence on the line
        } else if (phase == P_SAID) {
            if (--wait <= 0) next();
        } else if (phase == P_OPEN && --wait <= 0) {
            over = true;
        }
    }

    // ---- result ----
    String round() {
        return phase <= P_ASK ? "조사" : turnNo < P * ROUND1 ? "1/2" : "2/2";
    }

    /** By points; level, whoever asked fewer questions; level in both, the same place. */
    int place(int seat) {
        int n = 1;
        for (int t = 0; t < P; t++) if (pts[t] > pts[seat] || pts[t] == pts[seat] && asked[t] < asked[seat]) n++;
        return n;
    }

    String note(int seat) {
        return pts[seat] + "점 조사 " + asked[seat] + "번";
    }

    int score() {
        return pts[0] * 10 + ASKS - asked[0];
    }

    String scoreText(int v) {
        return v / 10 + "점 조사 " + (ASKS - v % 10) + "번";
    }

    // ---- painting ----
    /** The ten by twelve table: what seat 0 asked, or with {@code all} every cell. */
    private void grid(Graphics g, int top, int w, boolean me, boolean all) {
        boolean asking = me && phase == P_ASK, making = me && phase == P_MINE;
        for (int j = 0; j < GUESTS; j++) {
            int cx = GX + j * CW + CW / 2;
            if (asking && j == cg) Ui.pill(g, cx - 8, top + 1, 17, 17, Ui.RAISED);
            face(g, P + j, cx, top + 10, 5);
        }
        for (int a = 0; a < TRAITS; a++) {
            int y = top + 18 + a * RH;
            boolean one = (asking || making) && a == ca, two = making && (cc == AND || cc == OR) && a == cb;
            g.setColor(one || two ? Ui.RAISED : a % 2 == 0 ? Ui.CARD : Ui.BG);
            g.fillRect(2, y, w - 4, RH);
            g.setColor(one ? Ui.ACCENT : two ? tint() : Ui.SUB);
            g.drawString(SHORT[a], 6, y, TL);
            for (int j = 0; j < GUESTS; j++) {
                int cx = GX + j * CW + CW / 2, cy = y + RH / 2;
                if (!all && (seen[0][a] >> j & 1) == 0) {
                    g.setColor(Ui.LINE);
                    g.fillRect(cx - 1, cy - 1, 2, 2);
                } else if (((all ? yes[a] : ans[0][a]) >> j & 1) != 0) {
                    g.setColor(GOOD);
                    g.fillArc(cx - 4, cy - 4, 9, 9, 0, 360);
                } else {
                    g.setColor(BAD);
                    g.fillRect(cx - 4, cy - 1, 9, 3);
                }
            }
            if (asking && a == ca) {
                g.setColor(Ui.ACCENT);
                frame(g, GX + cg * CW, y, CW, RH, 1);
            }
        }
    }

    /** A seat's sentences and how many said yes to each: the person's own while the round runs, everyone's at the end. */
    private void list(Graphics g, int top, int w, int seat) {
        Ui.panel(g, 4, top + 2, w - 8, 172);
        face(g, seat, 18, top + 16, 7);
        Arcade.bold(g, (seat == 0 ? "내가 낸 문장 " : seat(seat) + "의 문장 ") + pts[seat] + "점", 30, top + 10, TL);
        g.setColor(Ui.SUB);
        g.drawString("조사 " + asked[seat] + "번", w - 10, top + 10, TR);
        for (int i = 0; i < said[seat]; i++) {
            int y = top + 30 + i * 20;
            boolean hit = got[seat][i] == HALF;
            if (hit) Ui.pill(g, 8, y - 3, w - 16, 18, Ui.GOOD_BG);
            g.setColor(hit ? GOOD : Ui.TEXT);
            g.drawString(text(sent[seat][i]), 12, y, TL);
            g.drawString("예 " + got[seat][i] + "명", w - 12, y, TR);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, open = phase == P_OPEN;
        int page = open ? Math.min(P, (OPEN_T - wait) / PAGE_T) : -1;
        if (page > 0) list(g, top, w, ORDER[page - 1]);
        else if (log) list(g, top, w, 0);
        else grid(g, top, w, me, open);
        // the three who play: questions asked are public, points are the person's own until the end
        int holder = phase == P_MINE || phase == P_BOT ? turnSeat() : phase == P_SAID ? last : -1;
        for (int s = 0, x = 4; s < P; s++) {
            int cw = s == 0 ? 92 : 68, y = top + 177;
            Ui.pill(g, x, y, cw, 17, s == holder ? Ui.RAISED : Ui.CARD);
            face(g, s, x + 9, y + 8, 6);
            g.setColor(s == 0 ? Ui.TEXT : Ui.SUB);
            g.drawString(open ? pts[s] + "점 " + place(s) + "등" : (s == 0 ? pts[0] + "점 " : "") + "조사 " + asked[s] + "번", x + 19, y + 2, TL);
            x += cw + 2;
        }
        String line = null, under = null, keys = null;
        int lineC = Ui.TEXT, underC = Ui.SUB;
        if (phase == P_ASK) {
            boolean known = (seen[0][ca] >> cg & 1) != 0, y = (ans[0][ca] >> cg & 1) != 0;
            g.setColor(Ui.SUB);
            g.drawString(seat(P + cg) + "에게 물어요", w / 2, top + 198, TC);
            line = LONG[ca];
            under = known ? who(P + cg) + (y ? " 예라고 했어요" : " 아니오라고 했어요") : asked[0] == ASKS ? "질문을 다 썼어요" : "남은 질문 " + (ASKS - asked[0]) + "번";
            if (known) underC = y ? GOOD : BAD;
            keys = "2 8 속성  4 6 손님  5 묻기  # 끝";
        } else if (phase == P_GAP) {
            line = turnNo == 0 ? "첫째 라운드예요" : "둘째 라운드예요";
            under = turnNo == 0 ? "세 문장씩 내요" : "네 문장씩 내요";
        } else if (phase == P_BOT) {
            line = who(turnSeat()) + " 고르고 있어요";
            lineC = Ui.SUB;
        } else if (phase == P_MINE) {
            for (int k = 0, x = 26; k < JOIN.length; k++) {
                int pw = (k == NOT ? 44 : 33) + 8;
                Ui.pill(g, x, top + 196, pw, 15, k == cc ? Ui.ACCENT : Ui.RAISED);
                g.setColor(k == cc ? Ui.INK : Ui.SUB);
                g.drawString(JOIN[k], x + pw / 2, top + 197, TC);
                x += pw + 4;
            }
            boolean spent = used[id(cc, ca, cb)];
            line = text(cc, ca, cb);
            under = spent ? "이미 쓴 문장이에요" : step == 1 ? "둘째 속성을 골라요" : cc == AND || cc == OR ? "5 를 누르고 둘째 속성을 골라요" : null;
            if (spent) lineC = underC = WARN;
            keys = step == 1 ? "2 8 둘째 속성  5 내기  4 뒤로" : "2 8 속성  4 6 잇는 말  5 내기  0 기록";
        } else if (phase == P_SAID) {
            int n = got[last][said[last] - 1];
            line = text(sent[last][said[last] - 1]);
            if (last == 0) {
                under = n == HALF ? "딱 반반으로 갈렸어요 1점" : "예 " + n + "명 아니오 " + (GUESTS - n) + "명";
                underC = n == HALF ? GOOD : Ui.TEXT;
            } else {
                under = who(last) + " 낸 문장이에요";
            }
        } else if (open) {
            line = page == 0 ? "손님들의 답을 모두 열어요" : "예가 딱 다섯 명이면 1점이에요";
            under = "나는 " + place(0) + "등이에요";
        }
        if (line != null) {
            g.setColor(lineC);
            g.drawString(line, w / 2, top + 214, TC);
        }
        if (under != null) {
            g.setColor(underC);
            g.drawString(under, w / 2, top + 228, TC);
        }
        status(g, me ? keys : null, w, bottom, Ui.ACCENT);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "손님 열 명에게는 저마다", "버릇과 취향 열두 가지가 있어요", "문장을 내면 손님들이 답해요", "예가 딱 다섯 명이면 1점이에요", "두 맞수와 번갈아 일곱 문장을 내고", "점수가 높으면 이겨요"},
            {"조사", "먼저 여덟 번까지 물어볼 수 있어요", "손님 하나와 속성 하나를 골라요", "답은 나만 보고 표에 남아요", "맞수들도 저마다 물어봐요", "점수가 같으면", "덜 물어본 쪽이 앞이에요"},
            {"문장", "속성 하나를 그대로 내거나", "둘을 이면서, 이거나로 이어요", "아니에요를 붙여 뒤집어도 돼요", "누가 한 번 낸 문장은", "아무도 다시 못 내요", "순서만 바꾼 문장도 같은 문장이에요"},
            {"결과", "예가 몇 명인지는 낸 사람만 봐요", "맞수가 낸 문장은 보이지만", "점수는 끝까지 숨겨요", "첫 라운드는 세 문장씩", "둘째 라운드는 네 문장씩 내요", "끝나면 표와 결과를 모두 열어요"},
            {"키와 시간", "조사 2 8 속성, 4 6 손님, 5 묻기", "# 조사 끝내기 (1분)", "문장 2 8 속성, 4 6 잇는 말, 5 내기", "이을 때는 둘째 속성도 골라요", "0 내가 낸 문장 보기", "25초가 지나면 고른 문장이 나가요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        for (int j = 0; j < GUESTS; j++) {
            int x = cx - 63 + j * 14;
            g.setColor(j < HALF ? GOOD : BAD);
            if (j < HALF) g.fillArc(x - 4, y + 2, 9, 9, 0, 360);
            else g.fillRect(x - 4, y + 5, 9, 3);
        }
        return 14;
    }
}
