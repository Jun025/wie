/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 먹고 먹히는 숲 (G72), the person and nine bots: ten roles, one each, and a seat knows its own only. Four hunt,
 * in this order of strength: 범, 삵, 매, 담비. Six are hunted: 지네 (whoever strikes it dies), 나방 (looks like
 * another role when peeked at), 까치 (wins if 범 lives), 거북 (names a seat as the round begins and wins if that
 * seat does) and two 참새 (while both live and are in one place neither can be caught).
 *
 * Four places: 솔밭, 풀밭, 늪, 하늘. Every role has a home and the places it can reach (HOME, REACH: 풀밭 is open
 * to all, 하늘 to 매, 나방, 까치 and 참새 only, 늪 to 범, 삵, 담비, 지네 and 거북 only). Four nights. Each night
 * every seat goes to one place, all at once; a seat that spent the night away from home goes home the next. Then
 * each hunter may strike one seat in its place: a weaker role is caught, a stronger one is not harmed, 지네
 * kills its striker and lives. The strongest strikes first, and one that is caught before its turn does not
 * strike. A hunter that has not eaten goes hungry: 범 may once, 삵 and 매 twice, 담비 three times (STARVE); one
 * hungry night more and it dies as the night ends. Who went where and who died is public. A strike is seen only
 * by those in that place; what killed someone and what role it had is never shown before the end.
 *
 * Who wins: 범, 삵, 매, 나방 and 참새 by being alive at the end; 담비 if 범 is dead; 까치 if 범 is alive; 지네 if
 * more than MANY have died; 거북 if the seat it named wins. Everyone who made it is first; the rest stand by
 * how late they died, those who lived and still lost before them.
 *
 * It sits on the shared table of many (Table.java) and uses promises (Pact.java), two times of speaking a
 * night: 「무슨 역할이에요」 (the answer is 「나는 ○예요」, the truth or not), 「○에 같이 가요」 and 「○에는 가지
 * 마요」. Going is public, so the last two are settled as the night's places open. An answer is held against
 * what the asker saw when it peeked, against a strike it sees with its own eyes, and at the end against the role.
 *
 * What a bot reads: its own role, the one seat it peeked at and what that looked like (saw), the strikes it
 * was there for (know), what it was told (heard), its own promises and trust, and what is public: every seat's
 * places so far and who is dead. cand() turns the places into the roles a seat can still be, and sus counts how
 * often a seat was where someone died. Never role[] of another seat: choose(), target() and gain() take a seat
 * and read that seat's rows only (../../test/HungryForestCheck hands the other roles round behind a bot's back).
 * 쉬움 stays near home and strikes at random. 보통 goes by whom it knows and where the seats were last night,
 * and fears nobody in a place no stronger role reaches (the rules say so: 매 in 하늘). 어려움 also reckons from
 * the places which seats must go home tonight and what each can be, and a meal in a place by the roles that reach it.
 *
 * Decided here, where the plan's G72 section leaves it open: the names of the roles and places; ten seats for
 * the plan's thirteen (two of four 참새 and one hanger-on left out). With six to eat where the plan has nine,
 * the plan's hunger (범 never, 삵 and 매 once, 담비 twice) starved 범 in nine rounds of ten, which is also 담비
 * winning nine of ten: so every hunter bears one hungry night more. With that «more than seven dead» comes
 * about in 0 to 5 rounds of 100, so 지네 needs more than six (../../test/HungryForestCheck prints every role's
 * wins in 100 rounds of bots for both sets of numbers). The two 참새 have different homes (풀밭 and 하늘): with
 * one home, staying there kept them alive in nearly nine rounds of ten. A 참새 alone is not a flock; 지네 lives
 * when struck; a strike at a stronger role does nothing; hunger is counted over the whole round; 담비 and 까치
 * need not be alive themselves; when no hunter is left the round ends at once. The person cannot say 「나는
 * ○예요」 (it would need a screen to pick a lie on) and bots do not ask the person. A night's place is 20 s and
 * a strike 10 s, and when the time is up the cursor stands: home, and the first seat there that the person does
 * not take for 지네. # lets a strike go by, so the board of who is alive is on 9 (while it is up 9 or # shuts it).
 */

import javax.microedition.lcdui.Graphics;

final class HungryForest extends Game implements Pact.Host {
    static final int P = 10, ROUNDS = 4, PLACES = 4, KINDS = 10;
    static final int APEX = 0, SECOND = 1, FLYER = 2, SCAVENGER = 3, POISON = 4, MIMIC = 5, HANGER = 6, SEER = 7, FLOCK = 8, FLOCK2 = 9;
    static final String[] NAME = {"범", "삵", "매", "담비", "지네", "나방", "까치", "거북", "참새", "참새"};
    /** How strong a role is: a strike catches a weaker one. The hunted are all 0. */
    static final int[] RANK = {4, 3, 2, 1, 0, 0, 0, 0, 0, 0};
    /** How many nights a hunter may go without eating, by role. */
    static final int[] STARVE = {1, 2, 2, 3};
    static final int PINE = 0, MEADOW = 1, MARSH = 2, SKY = 3;
    static final String[] PLACE = {"솔밭", "풀밭", "늪", "하늘"};
    /** Where a role lives, and the places it can go (a bit a place). */
    static final int[] HOME = {PINE, MARSH, SKY, MEADOW, PINE, PINE, SKY, MARSH, MEADOW, SKY};
    static final int[] REACH = {7, 6, 11, 7, 7, 11, 11, 6, 11, 11};
    /** 지네 wins when more than this many have died. A flock is this many 참새 at the least. */
    static final int MANY = 6, FLOCK_MIN = 2;
    static final int P_PEEK = 0, P_PEEKED = 1, P_SEER = 2, P_DEAL = 3, P_GO = 4, P_OPEN = 5, P_HUNT = 6, P_AIM = 7, P_SHOW = 8, P_REVEAL = 9, P_END = 10;
    static final int PEEK_T = 100, PEEKED_T = 30, SEER_T = 100, GO_T = 200, AIM_T = 100, SHOW_T = 45, REVEAL_T = 100, EACH = 8, TALKS = 2;
    /** How a strike went: nothing, the one struck is caught, the striker dies. */
    static final int R_MISS = 0, R_KILL = 1, R_BACK = 2;
    /** What a seat has seen of another with its own eyes: it struck someone, its striker died, my own strike did nothing to it. */
    static final int HUNTER = 1, TOXIC = 2, TOUGH = 4;
    /** In a hundred, by the striker's role: how likely a seat seen striking is weaker than it. What staying with the flock is worth to a 참새. */
    static final int[] HUNTER_FOOD = {100, 60, 30, 0};
    static final int HERD = 300;
    /** Bots stop making offers at this many promises, so the person's own always fit (Pact.MAX). */
    static final int BOT_ASKS = Pact.MAX - ROUNDS * TALKS;
    static final int[] FLOOR = {Ui.KIND_BG[5], Ui.KIND_BG[8], Ui.KIND_BG[9], Ui.KIND_BG[6]};

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat makes and takes no promise. Never reset. */
    final boolean[] mute = new boolean[P];
    /** Hidden: each seat's role, and the role 나방 looks like when peeked at. */
    final int[] role = new int[P];
    int guise;
    /** A seat's own: whom it peeked at (-1 = not yet) and what it saw; the seat 거북 named (-1 = not yet). */
    final int[] peek = new int[P], saw = new int[P];
    int named;
    /** What the clock picks for the person when it runs out: whom to peek at, whom to name. */
    int auto, autoNamed;
    /** Public: where each seat was, night by night (-1 = not there); who is dead, since which night (from 1), who died tonight. */
    final int[][] at = new int[ROUNDS][P];
    final boolean[] dead = new boolean[P], fell = new boolean[P], won = new boolean[P];
    final int[] diedAt = new int[P];
    /** Public: how often a seat was where someone died, in sixtieths shared among those there. */
    final int[] sus = new int[P];
    /** A hunter's own: the nights it went without eating. The bots' minds for tonight: where to go, whom to strike (-1 = nobody). */
    final int[] hungry = new int[P], plan = new int[P], aim = new int[P];
    /** know[s][t]: what s has seen of t (HUNTER, TOXIC, TOUGH). heard[s][t]: the role t told s it is (-1 = nothing, or found out). */
    final int[][] know = new int[P][P], heard = new int[P][P];
    /** Tonight's strikes in the order they fell: who, whom, how it went, and whether seat 0 was there to see it. */
    final int[] hitBy = new int[4], hitOn = new int[4], hitRes = new int[4];
    final boolean[] hitSeen = new boolean[4];
    int nh, phase, round, wait, jobSeat, cv, ct;
    boolean dealt;

    int id() {
        return 72;
    }

    int tags() {
        return tags(ROLE, 0, BUNDLE2);
    }

    String name() {
        return "먹고 먹히는 숲";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.WOOD);
        g.fillRect(cx - 7, cy + 3, 3, 7); // a tree, and a pair of eyes over a fang beside it
        g.setColor(Ui.KIND[ROLE - 1]);
        g.fillTriangle(cx - 11, cy + 3, cx - 1, cy + 3, cx - 6, cy - 10);
        g.setColor(Ui.ACCENT);
        g.fillRect(cx + 2, cy - 5, 3, 3);
        g.fillRect(cx + 7, cy - 5, 3, 3);
        g.setColor(Ui.BAD);
        g.fillTriangle(cx + 2, cy + 1, cx + 10, cy + 1, cx + 6, cy + 7);
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) role[s] = s;
        for (int i = P - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = role[i];
            role[i] = role[j];
            role[j] = t;
        }
        guise = (MIMIC + 1 + rnd.nextInt(KINDS - 1)) % KINDS; // any role but its own, the same all round
        for (int s = 0; s < P; s++) {
            peek[s] = (s + 1 + rnd.nextInt(P - 1)) % P;
            saw[s] = shown(peek[s]);
            dead[s] = fell[s] = won[s] = false;
            diedAt[s] = hungry[s] = sus[s] = 0;
            plan[s] = aim[s] = -1;
            for (int t = 0; t < P; t++) {
                know[s][t] = 0;
                heard[s][t] = -1;
            }
        }
        for (int r = 0; r < ROUNDS; r++) for (int s = 0; s < P; s++) at[r][s] = -1;
        for (int i = 0; i < 4; i++) {
            hitBy[i] = hitOn[i] = hitRes[i] = 0;
            hitSeen[i] = false;
        }
        int seer = seatOf(SEER);
        named = autoNamed = (seer + 1 + rnd.nextInt(P - 1)) % P;
        auto = peek[0];
        nh = round = wait = jobSeat = cv = 0;
        ct = 1;
        dealt = false;
        if (bot[0] >= 0) {
            label();
            startRound();
            return;
        }
        peek[0] = saw[0] = -1; // the person peeks and names by key
        if (seer == 0) named = -1;
        label();
        table.lit(ct);
        phase = P_PEEK;
        clock(PEEK_T);
    }

    // ---- the rules ----
    int seatOf(int k) {
        for (int s = 0; s < P; s++) if (role[s] == k) return s;
        return -1;
    }

    static boolean flock(int k) {
        return k == FLOCK || k == FLOCK2;
    }

    /** What is seen when seat t is peeked at: its role, or the one 나방 puts on. */
    int shown(int t) {
        return role[t] == MIMIC ? guise : role[t];
    }

    /** Whether seat s spent last night away from home: tonight it goes home. */
    boolean mustHome(int s) {
        return round > 0 && at[round - 1][s] >= 0 && at[round - 1][s] != HOME[role[s]];
    }

    /** Whether seat s may go to place L tonight: a place its role reaches, and only home after a night away. */
    boolean canGo(int s, int L) {
        return (REACH[role[s]] >> L & 1) != 0 && (!mustHome(s) || L == HOME[role[s]]);
    }

    /** Whether seat t cannot be caught tonight: a 참새 with every living 참새 in its place, FLOCK_MIN of them at the least. */
    boolean herded(int t) {
        if (!flock(role[t])) return false;
        int n = 0;
        for (int s = 0; s < P; s++) {
            if (!flock(role[s]) || dead[s]) continue;
            if (at[round][s] != at[round][t]) return false;
            n++;
        }
        return n >= FLOCK_MIN;
    }

    /** Whether a hunter of role k that has now gone {@code nights} nights without eating dies of it. */
    static boolean starves(int k, int nights) {
        return nights > STARVE[k];
    }

    private void die(int s) {
        dead[s] = fell[s] = true;
        diedAt[s] = round + 1;
    }

    /** Seat a strikes seat t: 지네 kills its striker and lives, a weaker role that is not with its flock is caught, anything else is not harmed. */
    int strike(int a, int t) {
        if (dead[t]) return R_MISS;
        if (role[t] == POISON) {
            die(a);
            return R_BACK;
        }
        if (RANK[role[t]] >= RANK[role[a]] || herded(t)) return R_MISS;
        die(t);
        return R_KILL;
    }

    int deaths() {
        int n = 0;
        for (int s = 0; s < P; s++) if (dead[s]) n++;
        return n;
    }

    /** Whether seat s has done what its role is after, as things stand. */
    boolean wins(int s) {
        int k = role[s];
        if (k == SCAVENGER) return dead[seatOf(APEX)];
        if (k == HANGER) return !dead[seatOf(APEX)];
        if (k == POISON) return deaths() > MANY;
        if (k == SEER) return named >= 0 && named != s && wins(named);
        return !dead[s];
    }

    /** The nights seat s has lived through: all of them for one that is alive at the end. */
    int lived(int s) {
        return dead[s] ? diedAt[s] - 1 : phase >= P_REVEAL ? ROUNDS : round + 1;
    }

    /** Everyone who won is first. The others stand by how late they died, those still alive before them. */
    int place(int seat) {
        if (won[seat]) return 1;
        int p = 1;
        for (int s = 0; s < P; s++) if (life(s) > life(seat)) p++;
        return p;
    }

    private int life(int s) {
        return won[s] ? ROUNDS + 2 : dead[s] ? diedAt[s] : ROUNDS + 1;
    }

    String note(int seat) {
        String s = NAME[role[seat]] + " " + (won[seat] ? "이김" : dead[seat] ? diedAt[seat] + "밤" : "짐");
        return bot[seat] < 0 ? s : s + " " + Pact.TEMPERS[pact.temper[seat]];
    }

    /** Winning is 100; the nights lived through come on top (0 ~ 4). */
    int score() {
        return (won[0] ? 100 : 0) + lived(0);
    }

    String scoreText(int v) {
        return (v >= 100 ? "이김, " : "짐, ") + (v % 100 >= ROUNDS ? "끝까지 살았어요" : v % 100 + "밤을 넘겼어요");
    }

    String round() {
        return (round + 1) + "/" + ROUNDS;
    }

    int lvl(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    // ---- what a seat knows and reckons: its own rows and what is public, never another seat's role ----
    /** What seat s takes seat t for: what it saw when it peeked, else what t told it (-1 = no idea). */
    int guess(int s, int t) {
        return peek[s] == t ? saw[s] : heard[s][t];
    }

    /** Public: the roles seat t can still be, a bit a role, by where it has been: only where a role reaches, and home after every night away. */
    int cand(int t) {
        int m = 0;
        for (int c = 0; c < KINDS; c++) {
            boolean fits = true;
            for (int r = 0; r <= round && fits; r++) {
                int L = at[r][t];
                if (L < 0) break;
                fits = (REACH[c] >> L & 1) != 0 && (r == 0 || at[r - 1][t] == HOME[c] || L == HOME[c]);
            }
            if (fits) m |= 1 << c;
        }
        return m;
    }

    /** In a hundred: how likely hunter s reckons a strike of its own at t is a meal, wherever t may be. Under 0: it takes t for 지네. */
    int food(int s, int t) {
        return food(s, t, -1);
    }

    /**
     * The same with t in place L. Of a seat it knows nothing of 보통 takes an even chance; 어려움 counts what the seat's
     * places leave it to be, and of those only the roles that reach L (in 하늘 there is no 지네 and nothing stronger than 매).
     */
    int food(int s, int t, int L) {
        int mine = RANK[role[s]], b = guess(s, t), k = know[s][t];
        if ((k & TOXIC) != 0 || b == POISON) return -100;
        if ((k & TOUGH) != 0 || mine == 0) return 0;
        if (b >= 0) return RANK[b] >= mine ? 0 : flock(b) ? 60 : 100;
        if ((k & HUNTER) != 0) return HUNTER_FOOD[role[s]];
        if (lvl(s) < HARD) return 50;
        int m = cand(t), n = 0, eat = 0, bad = 0;
        for (int c = 0; c < KINDS; c++) {
            if ((m >> c & 1) == 0 || L >= 0 && (REACH[c] >> L & 1) == 0) continue;
            n++;
            if (c == POISON) bad++;
            else if (RANK[c] < mine) eat++;
        }
        return n == 0 ? 50 : (100 * eat - 100 * bad) / n;
    }

    /** In a hundred: how likely seat s reckons seat t is one that can catch it. */
    int threat(int s, int t) {
        int mine = RANK[role[s]], b = guess(s, t), k = know[s][t];
        if (b >= 0) return RANK[b] > mine ? 100 : 0;
        if ((k & TOXIC) != 0) return 0;
        if ((k & HUNTER) != 0) return mine == 0 ? 100 : mine == RANK[APEX] ? 0 : 50;
        if (lvl(s) < HARD) return 10 * (RANK[APEX] - mine);
        int m = cand(t), n = 0, over = 0;
        for (int c = 0; c < KINDS; c++) {
            if ((m >> c & 1) == 0) continue;
            n++;
            if (RANK[c] > mine) over++;
        }
        return n == 0 ? 40 : Math.min(100, 100 * over / n + (mine == 0 ? Math.min(40, sus[t]) : 0));
    }

    /** The place of a standing 「같이 가요」 between s and t, -1 if there is none. */
    private int pledged(int s, int t) {
        for (int p = pact.np - 1; p >= 0; p--)
            if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == Pact.TOGETHER && (pact.from[p] == s && pact.to[p] == t || pact.from[p] == t && pact.to[p] == s))
                return Pact.a(pact.offer[p]);
        return -1;
    }

    /**
     * In quarters: what share of seat t seat s expects at place L tonight. From its own promise with t, else from where t
     * was last night; 어려움 also from what t's places leave it to be ({@code m}, cand(t): a seat that was away from every
     * home it can have goes home).
     */
    private int presence(int s, int t, int L, int pledge, int m) {
        if (pledge >= 0) return pledge == L ? 4 : 0;
        if (round == 0) return L == MEADOW ? 2 : 1;
        int last = at[round - 1][t], homes = 0, reach = 0;
        if (lvl(s) < HARD) return last == L ? 3 : 1;
        for (int c = 0; c < KINDS; c++) {
            if ((m >> c & 1) == 0) continue;
            homes |= 1 << HOME[c];
            reach |= REACH[c];
        }
        if ((reach >> L & 1) == 0) return 0;
        if ((homes >> last & 1) == 0) return (homes >> L & 1) != 0 ? 3 : 0;
        return last == L ? 2 : 1;
    }

    /**
     * Where bot s goes tonight when nothing binds it, {@code r} (0 ~ 999) from the seed; {@code not}: a place it keeps
     * away from (-1 = none). 쉬움: home half the time, else any place it reaches. The others weigh every place by who
     * they expect there: a hunter is after food and keeps off the stronger, the hunted keep off whoever may catch
     * them (nobody is kept off in a place no stronger role reaches), 지네 goes where it may be struck, and a 참새 is drawn to 풀밭, where the two can meet.
     */
    int choose(int s, int r, int not) {
        int k = role[s], pick = -1, top = 0;
        if (lvl(s) == EASY) {
            if (r % 2 == 0 && HOME[k] != not) return HOME[k];
            for (int i = 0; i < PLACES; i++) {
                int L = (r / 2 + i) % PLACES;
                if (L != not && (REACH[k] >> L & 1) != 0) return L;
            }
            return HOME[k];
        }
        int[] v = new int[PLACES];
        int open = 0; // the places a role stronger than its own reaches: nobody can catch it anywhere else (매 in 하늘)
        for (int c = 0; c < KINDS; c++) if (RANK[c] > RANK[k]) open |= REACH[c];
        for (int t = 0; t < P; t++) {
            if (t == s || dead[t]) continue;
            int th = threat(s, t), pledge = pledged(s, t), m = cand(t);
            for (int L = 0; L < PLACES; L++) v[L] += presence(s, t, L, pledge, m) * (k == POISON ? th : food(s, t, L) - ((open >> L & 1) != 0 ? th : 0));
        }
        if (flock(k)) v[MEADOW] += HERD;
        for (int L = 0; L < PLACES; L++) {
            if (L == not || (REACH[k] >> L & 1) == 0) continue;
            int w = v[L] * 8 + (r >> 3 * L & 7); // places worth the same: the seed picks
            if (pick < 0 || w > top) {
                pick = L;
                top = w;
            }
        }
        return pick < 0 ? HOME[k] : pick;
    }

    /**
     * Where bot s means to go. After a night away: home. Else its latest standing promise binds it, kept or broken:
     * 「같이 가요」 kept is that place and broken another, 「가지 마요」 kept is another place and broken that one.
     */
    int decide(int s) {
        int r = rnd.nextInt(1000);
        if (mustHome(s)) return HOME[role[s]];
        for (int p = pact.np - 1; p >= 0 && !mute[s]; p--) {
            if (pact.state[p] != Pact.LIVE) continue;
            int k = Pact.kind(pact.offer[p]), L = Pact.a(pact.offer[p]);
            if (!(k == Pact.TOGETHER && (pact.from[p] == s || pact.to[p] == s) || k == Pact.APART && pact.to[p] == s)) continue;
            boolean there = pact.keeps(p, s) == (k == Pact.TOGETHER);
            return there && canGo(s, L) ? L : choose(s, r, there ? -1 : L);
        }
        return choose(s, r, -1);
    }

    /**
     * Whom hunter bot s strikes among those in its place, {@code r} (0 ~ 999) from the seed; -1 = nobody. 쉬움 strikes
     * anyone. The others strike the likeliest meal, and nobody when there is none to be had, unless one more hungry
     * night is the last: then anything it does not take for 지네.
     */
    int target(int s, int r) {
        int here = at[round][s], lvl = lvl(s), pick = -1, top = 0;
        for (int i = 0; i < P; i++) {
            int t = (r + i) % P;
            if (t == s || dead[t] || at[round][t] != here) continue;
            int v = lvl == EASY ? 50 : food(s, t, here);
            if (pick < 0 || v > top) {
                pick = t;
                top = v;
            }
        }
        if (pick < 0 || top <= -100) return -1;
        return top > 0 || hungry[s] >= STARVE[role[s]] ? pick : -1;
    }

    // ---- the promises (Pact.Host) ----
    /** Whether something is already asked or standing between the two for tonight, or (a question) was ever answered. */
    private boolean tied(int a, int b, boolean question) {
        for (int p = 0; p < pact.np; p++) {
            int st = pact.state[p], f = pact.from[p], t = pact.to[p];
            if (!(f == a && t == b || f == b && t == a)) continue;
            boolean tell = Pact.kind(pact.offer[p]) == Pact.TELL;
            if (st == Pact.ASKED || st == Pact.WAITING || st == Pact.LIVE && !tell || question && tell && f == a && st != Pact.OFF) return true;
        }
        return false;
    }

    public int offers(int from, int to, int[] out) {
        if (from == to || mute[from] || mute[to] || dead[from] || dead[to] || phase != P_DEAL && phase != P_GO || tied(from, to, false)) return 0;
        int k = 0, home = HOME[role[from]];
        boolean ask = !tied(from, to, true);
        if (!pact.person(from)) { // a bot, as a night begins: it asks what it does not know, and names its home or 풀밭
            if (phase != P_DEAL || pact.np >= BOT_ASKS) return 0;
            int L = mustHome(from) || (from + round) % 2 == 0 ? home : MEADOW;
            if (ask && !pact.person(to) && lvl(from) > EASY && guess(from, to) < 0) out[k++] = Pact.offer(Pact.TELL, 0, 0);
            out[k++] = Pact.offer(Pact.TOGETHER, L, 0);
            out[k++] = Pact.offer(Pact.APART, L, 0);
            return k;
        }
        if (ask) out[k++] = Pact.offer(Pact.TELL, 0, 0);
        for (int L = 0; L < PLACES; L++) if (canGo(0, L)) out[k++] = Pact.offer(Pact.TOGETHER, L, 0);
        out[k++] = Pact.offer(Pact.APART, cv, 0);
        return k;
    }

    /**
     * By what the seat itself reckons of the other (food, threat). A question is worth asking of a seat it knows nothing
     * of; a hunter and 지네 gain by not being known, the others by being believed. Going together is a meal to a hunter,
     * a strike to 지네, safe with a seat taken for harmless and a risk otherwise. Keeping away costs nothing, and a
     * hunter that could eat the one who asked gains by coming all the same. A place the seat cannot go to is refused.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        int k = Pact.kind(offer), L = Pact.a(offer), mine = role[seat], th = threat(seat, other);
        boolean hunts = RANK[mine] > 0, bite = hunts && food(seat, other) > 0;
        if (dead[seat] || dead[other]) return -99; // asked last night, and one of the two did not live to hear the answer
        if (k == Pact.TELL) {
            if (asker) return keep && guess(seat, other) < 0 ? 1 : 0;
            return keep == (hunts || mine == POISON) ? 0 : 1;
        }
        if (k == Pact.TOGETHER) {
            if (!asker && !canGo(seat, L)) return -99;
            if (!keep) return 0;
            if (mine == POISON) return th >= 50 ? 2 : 0;
            return (bite ? 2 : 0) + (th >= 50 ? -3 : hunts ? 0 : th <= 20 ? 1 : -1);
        }
        if (asker) return keep && !hunts && th >= 50 ? 1 : 0;
        if (mustHome(seat) && L == HOME[mine]) return -99;
        return keep ? 0 : bite ? 1 : 0;
    }

    public void apply(int p) {
        int f = pact.from[p], t = pact.to[p], told = pact.told[p];
        if (Pact.kind(pact.offer[p]) == Pact.TELL) {
            if (told < 0) return;
            if (peek[f] == t) pact.check(p, saw[f]); // held against what it saw with its own eyes
            else if ((know[f][t] & HUNTER) != 0 && RANK[told] == 0 || (know[f][t] & TOXIC) != 0 && told != POISON) pact.check(p, -1);
            else heard[f][t] = told;
            if (f == 0) label();
            return;
        }
        if (phase != P_GO) return; // as a night begins every bot makes up its mind afterwards
        for (int side = 0; side < 2; side++) { // made while the person chooses: the bot thinks again
            int s = side == 0 ? f : t;
            if (!pact.person(s)) plan[s] = decide(s);
        }
    }

    private static boolean closed(String n) {
        return (n.charAt(n.length() - 1) - 0xAC00) % 28 != 0;
    }

    static String am(int k) {
        return NAME[k] + (closed(NAME[k]) ? "이에요" : "예요");
    }

    public String say(int offer, int told) {
        int k = Pact.kind(offer);
        if (k == Pact.TELL) return told < 0 ? "무슨 역할이에요" : "나는 " + am(told);
        return PLACE[Pact.a(offer)] + (k == Pact.TOGETHER ? "에 같이 가요" : "에는 가지 마요");
    }

    /** The truth is its role. A hunter and 지네 lie by naming something harmless; the hunted lie by saying 지네. */
    public int tell(int seat, int offer, boolean truth, int r) {
        int k = role[seat];
        return truth ? k : RANK[k] > 0 || k == POISON ? MIMIC + r % 4 : POISON;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- a night ----
    /** The seat strip as seat 0 knows it: its own role, what it peeked, what it saw struck or struck in vain, what it was told. */
    private void label() {
        for (int s = 0; s < P; s++) {
            int k = know[0][s];
            table.say(s, s == 0 ? NAME[role[0]] : peek[0] == s ? NAME[saw[0]] : (k & TOXIC) != 0 ? "독" : (k & HUNTER) != 0 ? "사냥꾼" : (k & TOUGH) != 0 ? "못 잡음" : heard[0][s] >= 0 ? NAME[heard[0][s]] + "?" : null);
        }
    }

    private void look(int t) {
        ct = t;
        peek[0] = t;
        saw[0] = shown(t);
        time = full = 0;
        label();
        table.lit(t);
        phase = P_PEEKED;
        wait = PEEKED_T;
        sound(Sound.TOGGLE);
    }

    private void name(int t) {
        named = t;
        time = full = 0;
        startRound();
    }

    private void startRound() {
        for (int s = 0; s < P; s++) {
            plan[s] = aim[s] = -1;
            fell[s] = false;
            table.seal(s, false);
        }
        nh = 0;
        table.lit(-1);
        pact.phase(dead[0] ? 0 : TALKS);
        phase = P_DEAL;
        dealt = false;
        jobSeat = 0;
        busy = true;
    }

    /** The bots' jobs: as a night begins their promises and then each one's place; after the places open each hunter's strike. One seat a call. */
    boolean think() {
        if (phase == P_DEAL) {
            if (!dealt) {
                dealt = pact.think();
                return false;
            }
            while (jobSeat < P && (bot[jobSeat] < 0 || dead[jobSeat])) jobSeat++;
            if (jobSeat < P) {
                plan[jobSeat] = decide(jobSeat);
                table.seal(jobSeat, true);
                jobSeat++;
                return false;
            }
            if (bot[0] < 0 && !dead[0]) {
                phase = P_GO;
                cv = HOME[role[0]];
                clock(GO_T);
            } else {
                open();
            }
            return true;
        }
        if (phase != P_HUNT) return true;
        while (jobSeat < P && (bot[jobSeat] < 0 || dead[jobSeat] || RANK[role[jobSeat]] == 0)) jobSeat++;
        if (jobSeat < P) {
            aim[jobSeat] = target(jobSeat, rnd.nextInt(1000));
            jobSeat++;
            return false;
        }
        ct = bot[0] < 0 && !dead[0] && RANK[role[0]] > 0 ? near(0, 1) : 0;
        for (int i = 1; i < P && ct > 0 && food(0, ct) <= -100; i++) ct = near(ct, 1); // the cursor starts on a seat the person does not take for 지네
        if (ct > 0) {
            phase = P_AIM;
            clock(AIM_T);
        } else {
            resolve();
        }
        return true;
    }

    /** Everyone is in: the places are public, and the promises about them are kept or broken. */
    private void open() {
        pact.closeTalk(); // the night goes on: an offer not answered is turned down
        time = full = 0;
        for (int s = 0; s < P; s++) {
            at[round][s] = dead[s] ? -1 : bot[s] >= 0 ? plan[s] : canGo(0, cv) ? cv : HOME[role[0]];
            table.seal(s, !dead[s]);
        }
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            int k = Pact.kind(pact.offer[p]), L = Pact.a(pact.offer[p]), f = pact.from[p], t = pact.to[p];
            if (k == Pact.TOGETHER) pact.settle(p, at[round][f] == L, at[round][t] == L);
            else if (k == Pact.APART) pact.settle(p, true, at[round][t] != L);
        }
        table.open();
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    private void hunt() {
        table.shut();
        phase = P_HUNT;
        jobSeat = 0;
        busy = true;
    }

    /** The next living seat in the person's place after {@code t}, going {@code step}; {@code t} itself if there is none. */
    private int near(int t, int step) {
        for (int i = 1; i < P; i++) {
            int o = ((t + step * i) % P + P) % P;
            if (o != 0 && !dead[o] && at[round][o] == at[round][0]) return o;
        }
        return t;
    }

    /**
     * The night's strikes, the strongest hunter first; one caught before its turn does not strike. Then hunger: a hunter
     * that has not eaten counts a night, and dies when that is one more than its role bears. Whoever was in the place
     * of a strike has seen it, and a word that goes against what was seen is found out.
     */
    void resolve() {
        boolean[] ate = new boolean[P], was = new boolean[P];
        time = full = 0;
        nh = 0;
        for (int s = 0; s < P; s++) {
            was[s] = !dead[s];
            fell[s] = false;
        }
        for (int k = APEX; k <= SCAVENGER; k++) {
            int a = seatOf(k), t = dead[a] ? -1 : aim[a];
            if (t < 0 || t == a || !was[t] || at[round][t] != at[round][a]) continue;
            int res = strike(a, t);
            if (res == R_KILL) ate[a] = true;
            hitBy[nh] = a;
            hitOn[nh] = t;
            hitRes[nh] = res;
            hitSeen[nh++] = was[0] && at[round][0] == at[round][a];
            for (int w = 0; w < P; w++) {
                if (!was[w] || at[round][w] != at[round][a]) continue;
                if (w != a) know[w][a] |= HUNTER;
                if (res == R_BACK) know[w][t] |= TOXIC;
            }
            if (res == R_MISS) know[a][t] |= TOUGH;
        }
        for (int s = 0; s < P; s++) {
            if (dead[s] || RANK[role[s]] == 0 || ate[s]) continue;
            if (starves(role[s], ++hungry[s])) die(s);
        }
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != Pact.TELL || pact.told[p] < 0) continue;
            int f = pact.from[p], t = pact.to[p], told = pact.told[p], k = know[f][t];
            if ((k & TOXIC) != 0 && told == POISON) {
                pact.check(p, POISON);
            } else if ((k & HUNTER) != 0 && RANK[told] == 0 || (k & TOXIC) != 0) {
                pact.check(p, -1);
                heard[f][t] = -1;
            }
        }
        String names = "";
        int n = 0, last = -1;
        for (int v = 0; v < P; v++) {
            if (!fell[v]) continue;
            int there = 0;
            for (int s = 0; s < P; s++) if (!dead[s] && at[round][s] == at[round][v]) there++;
            for (int s = 0; s < P; s++) if (!dead[s] && at[round][s] == at[round][v]) sus[s] += 60 / there;
            table.out(v);
            if (last >= 0) names += seat(last) + ", ";
            last = v;
            n++;
        }
        if (n > 0) table.rumour((round + 1) + "밤: " + (n > 4 ? n + "명이" : names + who(last)) + " 죽었어요");
        label();
        phase = P_SHOW;
        wait = SHOW_T;
        sound(fell[0] ? Sound.BAD : n > 0 ? Sound.BIG : Sound.MOVE);
    }

    private void next() {
        boolean hunters = false;
        for (int s = 0; s < P; s++) hunters |= !dead[s] && RANK[role[s]] > 0;
        if (round + 1 < ROUNDS && hunters) {
            round++;
            startRound();
            return;
        }
        phase = P_REVEAL; // every role is opened, one seat at a time
        wait = REVEAL_T;
        for (int p = 0; p < pact.np; p++) // every word still standing is held against the role
            if (pact.state[p] == Pact.LIVE && pact.told[p] >= 0) pact.check(p, role[pact.to[p]]);
        for (int s = 0; s < P; s++) {
            won[s] = wins(s);
            table.say(s, bot[s] < 0 ? NAME[role[s]] : Pact.TEMPERS[pact.temper[s]]);
        }
        table.lit(-1);
        sound(Sound.BIG);
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_REVEAL) return;
        if (table.scores) { // the board of who is alive is on 9 here: # lets a strike go by. Up, either shuts it
            if (code == '9' || code == '#') table.key('#');
            return;
        }
        if (phase == P_GO && pact.key(code, act)) return;
        if (table.all || code == '0') {
            table.key(code);
            return;
        }
        if (code == '9') {
            table.key('#');
        } else if (phase == P_PEEK || phase == P_SEER) {
            if (act == LEFT || act == RIGHT) {
                ct = (ct - 1 + (act == LEFT ? P - 2 : 1)) % (P - 1) + 1;
                table.lit(ct);
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                if (phase == P_PEEK) look(ct);
                else name(ct);
            }
        } else if (phase == P_GO) {
            if (act == LEFT || act == RIGHT) {
                for (int i = 1; i <= PLACES; i++) {
                    int L = ((cv + (act == LEFT ? -i : i)) % PLACES + PLACES) % PLACES;
                    if (!canGo(0, L)) continue;
                    cv = L;
                    break;
                }
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                open();
            }
        } else if (phase == P_AIM) {
            if (act == UP || act == DOWN) {
                ct = near(ct, act == UP ? -1 : 1);
                sound(Sound.MOVE);
            } else if (act == FIRE || code == '#') {
                aim[0] = act == FIRE ? ct : -1;
                resolve();
            }
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_PEEK) {
            if (timeUp()) look(auto); // out of time: the seed picks
        } else if (phase == P_PEEKED) {
            if (--wait > 0) return;
            if (role[0] == SEER) {
                phase = P_SEER;
                clock(SEER_T);
            } else {
                startRound();
            }
        } else if (phase == P_SEER) {
            if (timeUp()) name(autoNamed);
        } else if (phase == P_GO) {
            if (timeUp()) open(); // out of time: where the cursor stands (home if untouched)
        } else if (phase == P_OPEN) {
            if (table.opening()) hunt();
        } else if (phase == P_AIM) {
            if (timeUp()) { // out of time: the seat the cursor stands on, unless the person knows it for 지네
                aim[0] = food(0, ct) > -100 ? ct : -1;
                resolve();
            }
        } else if (phase == P_SHOW) {
            if (--wait <= 0) next();
        } else if (phase == P_REVEAL && --wait <= 0) {
            phase = P_END;
            over = true;
        }
    }

    // ---- painting ----
    private String obj(int s) {
        String n = seat(s);
        return n + (closed(n) ? "을" : "를");
    }

    private String hit(int i) {
        String s = who(hitBy[i]) + " " + obj(hitOn[i]);
        return s + (hitRes[i] == R_KILL ? " 잡았어요" : hitRes[i] == R_BACK ? " 치고 쓰러졌어요" : " 쳤지만 그대로예요");
    }

    private static String goal(int k) {
        return k == SCAVENGER ? "범이 죽으면 이겨요" : k == HANGER ? "범이 살아남으면 이겨요" : k == POISON ? MANY + "명 넘게 죽으면 이겨요" : k == SEER ? "짚은 친구가 이기면 이겨요" : "끝까지 살아남으면 이겨요";
    }

    private void paintForest(Graphics g, int y, int w, boolean me) {
        boolean going = me && phase == P_GO && !pact.talking(), aiming = me && phase == P_AIM;
        int r = phase <= P_GO ? round - 1 : round, k = role[0]; // while tonight's places are chosen: last night's
        for (int L = 0; L < PLACES; L++) {
            int x = 3 + L * 59, n = 0;
            boolean mine = (REACH[k] >> L & 1) != 0;
            Ui.pill(g, x, y, 57, 58, FLOOR[L]);
            if (going && L == cv) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 1, y - 1, 59, 60, 2);
            }
            g.setColor(mine ? Ui.TEXT : Ui.SUB);
            String title = PLACE[L] + (L == HOME[k] ? " 집" : mine ? "" : " 못 감");
            if (going && L == cv) Arcade.bold(g, title, x + 28, y + 2, TC);
            else g.drawString(title, x + 28, y + 2, TC);
            for (int s = 0; r >= 0 && s < P; s++) {
                if (at[r][s] != L || phase == P_OPEN && s >= table.opened() || dead[s] && !(phase == P_SHOW && fell[s])) continue;
                int fx = x + 8 + n % 4 * 14, fy = y + 24 + n / 4 * 12;
                n++;
                if (aiming && s == ct) Ui.pill(g, fx - 8, fy - 8, 17, 17, Ui.ACCENT);
                face(g, s, fx, fy, 5);
                if (!dead[s]) continue;
                g.setColor(Ui.BAD); // died tonight: struck out
                g.fillRect(fx - 7, fy - 1, 15, 2);
            }
        }
        int ly = y + 62;
        String head;
        if (phase == P_SHOW) {
            String names = "";
            int n = 0, last = -1;
            for (int s = 0; s < P; s++) {
                if (!fell[s]) continue;
                if (last >= 0) names += seat(last) + ", ";
                last = s;
                n++;
            }
            g.setColor(n > 0 ? BAD : Ui.SUB);
            Arcade.bold(g, n == 0 ? "아무도 죽지 않았어요" : (n > 4 ? n + "명이" : names + who(last)) + " 죽었어요", w / 2, ly, TC);
            g.setColor(Ui.TEXT);
            for (int i = 0; i < nh; i++) {
                if (!hitSeen[i]) continue;
                ly += lineH + 1;
                g.drawString(hit(i), w / 2, ly, TC);
            }
            return;
        }
        if (phase == P_PEEK) head = "누구를 엿볼까요";
        else if (phase == P_PEEKED) head = seat(peek[0]) + ": " + NAME[saw[0]] + (closed(NAME[saw[0]]) ? "으로" : "로") + " 보여요";
        else if (phase == P_SEER) head = "이길 것 같은 친구를 짚어요";
        else if (phase == P_GO) head = mustHome(0) ? "오늘 밤은 집으로 돌아가요" : "오늘 밤 어디로 갈까요";
        else if (phase == P_AIM) head = "누구를 칠까요";
        else if (phase == P_DEAL) head = "모두 갈 곳을 정하고 있어요";
        else head = phase == P_OPEN ? "모두 자리를 옮겨요" : "숲이 술렁여요";
        g.setColor(me && (phase == P_PEEK || phase == P_SEER || phase == P_GO || phase == P_AIM) ? Ui.ACCENT : Ui.TEXT);
        Arcade.bold(g, head, w / 2, ly, TC);
        if (phase == P_PEEK || phase == P_SEER) {
            g.setColor(Ui.TEXT);
            g.drawString(seat(ct), w / 2, ly + lineH + 2, TC);
        } else if (phase == P_AIM) {
            g.setColor(Ui.TEXT);
            g.drawString(seat(ct) + (table.said(ct) != null ? " (" + table.said(ct) + ")" : ""), w / 2, ly + lineH + 2, TC);
        } else if (phase <= P_GO && round > 0) { // the faces in the places are where everyone was, not where they are going
            g.setColor(Ui.SUB);
            g.drawString("얼굴은 어젯밤 자리예요", w / 2, ly + lineH + 2, TC);
            table.paintRumours(g, ly + 2 * lineH + 3, lineH - 1);
        } else {
            table.paintRumours(g, ly + lineH + 2, lineH - 1);
        }
    }

    private void paintRoles(Graphics g, int y, int w) {
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "역할을 밝혀요", w / 2, y, TC);
        int open = phase == P_END ? P : Math.min(P, 1 + (REVEAL_T - wait) / EACH);
        for (int s = 0; s < P; s++) {
            int x = 4 + s % 2 * 117, ry = y + 15 + s / 2 * 22;
            Ui.pill(g, x, ry, 115, 20, s >= open ? Ui.CARD : won[s] ? Ui.GOOD_BG : Ui.BAD_BG);
            face(g, s, x + 11, ry + 10, 7);
            if (s >= open) {
                g.setColor(Ui.FAINT);
                g.drawString("?", x + 24, ry + 4, TL);
                continue;
            }
            g.setColor(Ui.TEXT);
            g.drawString(seat(s) + " " + NAME[role[s]], x + 22, ry + 4, TL);
            g.setColor(won[s] ? GOOD : BAD);
            g.drawString(won[s] ? "이김" : dead[s] ? diedAt[s] + "밤" : "짐", x + 111, ry + 4, TR);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0;
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom), k = role[0];
        table.paint(g, top);
        if (phase >= P_REVEAL) paintRoles(g, y, w);
        else paintForest(g, y, w, me);
        // what is the person's: its role and what that is after, its hunger, what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(dead[0] ? Ui.SUB : Ui.TEXT);
        Arcade.bold(g, dead[0] ? "나는 " + NAME[k] + ", 죽었어요" : "나는 " + am(k), 30, my + 6, TL);
        g.setColor(Ui.SUB);
        g.drawString(RANK[k] > 0 ? "굶은 밤 " + hungry[0] + "/" + STARVE[k] : k == SEER && named >= 0 ? "짚은 친구 " + seat(named) : k == POISON ? "죽은 친구 " + deaths() + "명" : "", w - 10, my + 6, TR);
        boolean shown = phase == P_END || phase == P_REVEAL && wait <= REVEAL_T - EACH;
        g.setColor(!shown ? Ui.TEXT : won[0] ? GOOD : BAD);
        g.drawString(shown ? (won[0] ? "이겼어요" : "졌어요") : goal(k), w / 2, my + 23, TC);
        boolean mine = me && (phase == P_PEEK || phase == P_SEER || phase == P_GO || phase == P_AIM);
        g.setColor(mine ? Ui.ACCENT : Ui.SUB);
        g.drawString(!me || phase >= P_REVEAL ? "" : phase == P_PEEK || phase == P_SEER ? "4 6 누구  5 정하기" : phase == P_GO ? "4 6 갈 곳  5 정하기  * 말 " + pact.talks + "번"
            : phase == P_AIM ? "2 8 누구  5 치기  # 넘김" : "9 산 친구  0 소문", w / 2, my + 39, TC);
        if (!table.scores && !table.all) {
            pact.paint(g, Table.boardTop(top), bottom); // the talk stays under the seats it is with
            return;
        }
        int[] nights = new int[P];
        for (int s = 0; s < P; s++) nights[s] = lived(s);
        table.paintOver(g, this, top, bottom, nights, "밤");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "열이 숲에서 네 밤을 보내요", "역할은 하나씩이고 나만 알아요", "밤마다 갈 곳을 하나 골라요", "잡는 쪽은 같은 곳의 하나를 쳐요", "역할마다 이기는 길이 달라요", "이긴 친구는 모두 1등이에요"},
            {"잡는 쪽", "범, 삵, 매, 담비 순서로 세요", "저보다 약한 친구를 치면 잡아요", "범은 밤마다 먹어야 살아요", "삵과 매는 한 번 굶어도 되고", "담비는 두 번 굶어도 돼요", "끝까지 살면 이겨요", "담비는 범이 죽으면 이겨요"},
            {"잡히는 쪽", "지네를 치면 친 쪽이 죽어요", "지네는 " + MANY + "명 넘게 죽으면 이겨요", "나방은 엿보면 딴 역할로 보여요", "까치는 범이 살아남으면 이겨요", "거북은 이길 친구를 짚어요", "참새 둘은 한곳에 모이면 안 잡혀요", "나방과 참새는 살면 이겨요"},
            {"사는 곳", "풀밭은 누구나 갈 수 있어요", "하늘은 매 나방 까치 참새만 가요", "늪은 범 삵 담비 지네 거북만 가요", "솔밭은 삵과 거북만 못 가요", "집 밖에서 밤을 보냈으면", "다음 밤은 집으로 돌아가요"},
            {"엿보기와 말 걸기", "처음에 한 친구를 엿봐요", "밤마다 두 번 말을 걸어요", "무슨 역할인지 묻거나", "같이 가자고 하거나", "거긴 가지 말라고 해요", "치는 것은 같은 곳에서만 보여요", "누가 죽었는지는 모두 알아요"},
            {"키와 시간", "4 6 갈 곳, 5 정하기", "잡는 쪽은 2 8 누구, 5 치기", "# 은 치지 않고 넘겨요", "9 산 친구, 0 소문, * 말 걸기", "갈 곳은 20초, 치기는 10초예요", "시간이 다 되면 고른 대로 해요"},
        };
    }

    /** Who lives where: the four places, each with its dwellers. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 3) return 0;
        String[] who = {"범 지네", "담비 참새", "삵 거북", "매 까치"}, more = {"나방", "", "", "참새"};
        for (int L = 0; L < PLACES; L++) {
            int x = cx - 118 + L * 59;
            Ui.pill(g, x, y, 57, 40, FLOOR[L]);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, PLACE[L], x + 28, y + 1, TC);
            g.setColor(Ui.SUB);
            g.drawString(who[L], x + 28, y + 14, TC);
            g.drawString(more[L], x + 28, y + 26, TC);
        }
        return 44;
    }
}
