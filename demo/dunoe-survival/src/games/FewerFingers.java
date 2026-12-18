/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 적은 쪽 손가락 (G75), the person and nine bots, ten rounds. On every odd round each seat picks a thumb or a
 * forefinger in secret and holds it for two rounds. Each round has a ruler (임금): it puts the nine others in two
 * rooms and then steps into one itself, two seats a room at the least. Then each room's two counts come up and
 * nothing of who held what: every seat on the smaller side of its room gets a point (no point in a room whose
 * counts are level or that holds one kind only). The ruler then points at the next ruler, a seat that has not
 * been one, so everyone is ruler once. The most points win.
 *
 * It sits on the shared table of many (Table.java) and cannot be played without words (Pact.java): a ruler that
 * has heard nothing splits blind. Two times of speaking a round:
 *   to the ruler  「내 손가락은 ○예요」, as a true line and as a false one, and
 *                 「적은 쪽에 넣어 줘요 갚을게요」: the finger is told with the ruler's yes, and the word is kept if
 *                 that finger is the smaller side of the room the asker is put in. A seat that got its place and
 *                 has not been ruler yet owes one back: kept if the old ruler scores in the round the debtor rules;
 *   as the ruler  「손가락이 뭐예요」: the seat tells the truth or not by what it is like.
 * A bot's plain word to the ruler is a move of the round, not a promise (a round of ten has more words than the
 * frame keeps promises): it is true or false by the bot's temperament and its trust in the ruler (honest()).
 * A word is found out by the counts alone: a room with none of the finger a seat said (the hearer's own left
 * out) proves every seat there that said it a liar (trust -2, and since there are two fingers the hearer then
 * knows the true one); a room with fewer of a finger than were said costs each seat that said it one trust.
 * A seat that told the ruler the truth and scored trusts that ruler one more.
 *
 * What a bot reads: its own finger and points, what it heard itself (its row of heard[][]), its own trust and
 * promises, and the public record (who ruled, every round's rooms and counts). Never finger[], pts[] or hist[]
 * of another seat: those are read by the rules alone (reveal, judge, hear, apply) and by the last screen.
 * The ruler bot takes each seat's finger to be what it heard, weighs every seat (itself and a seat whose place
 * it keeps first, then by trust, a little for having spoken) and takes the best of every way to share the
 * believed fingers between two rooms. Which side scores is settled by how many of each finger go where, so that
 * is one short sum over those counts, not a search. A place counts for less the closer the counts are (a word
 * may be false), and a seat that said nothing is put where it cannot land on a smaller side, if there is such a
 * place. 어려움 as ruler reads, in the second round of a pair, the first round's counts: for a seat that said
 * nothing, and to know a word that cannot be true as it hears it. As a seat it asks every ruler for a place (보통
 * one time in three) and mostly picks the finger more held last round, which 보통 leaves. 쉬움 splits, speaks,
 * picks and points at random.
 *
 * Decided here, where the plan's G75 section leaves it open or the table of ten forces it: ten seats and ten
 * rounds instead of eleven; the ruler scores like anyone; nobody's points are shown before the end (a point
 * seen would give the finger away), so the board on # is how many points a seat can have at the most; the
 * first ruler is a seat the seed picks; a ruler gives one place a round, a second only to a seat it trusts; a
 * bot ruler hears the bots when the talk ends, so the person's word comes first; the fingers of all five pairs
 * of rounds are shown at the end. The person has 6 s to pick a finger (then what is lit), 20 s to split and
 * 5 s to step in (then as it stands, seats moved over if a room is short of two) and 8 s to point (then the
 * seat the cursor is on).
 */

import javax.microedition.lcdui.Graphics;

final class FewerFingers extends Game implements Pact.Host {
    static final int P = 10, ROUNDS = 10, PERIODS = ROUNDS / 2, ROOM_MIN = 2, TALKS = 2;
    static final int THUMB = 0, INDEX = 1;
    static final String[] FINGER = {"엄지", "검지"}, MARK = {"엄", "검"}, ROOM = {"왼쪽", "오른쪽"};
    static final int P_INTRO = 0, P_PICK = 1, P_TALK = 2, P_SPLIT = 3, P_SELF = 4, P_COUNT = 5, P_SHOW = 6, P_POINT = 7, P_REVEAL = 8, P_END = 9;
    static final int J_PICK = 0, J_TALK = 1, J_SPLIT = 2, J_POINT = 3;
    /** Ticks. HOLD_T: how long an open talk window may hold the ruler back. ENTER_T: a bot ruler's nine are seen before it steps in. */
    static final int ROUND_T = 15, PICK_T = 60, TALK_T = 60, HOLD_T = 100, SPLIT_T = 200, SELF_T = 50, ENTER_T = 20, COUNT_T = 10, SHOW_T = 40, POINT_T = 80, POINT_SHOW = 15;
    /** The last screen: a seat's points and fingers every OPEN_EACH ticks, then (from TEMPERS_AT) what each bot is like. */
    static final int REVEAL_T = 90, OPEN_EACH = 3, TEMPERS_AT = 55;
    static final int CLAIM = Pact.SPARE, PLACE = Pact.SAVE, REPAY = Pact.SWAP;
    /** In a hundred, by level: a bot asks the ruler for a place; without one, it says a finger. FOLLOW: 보통 picks the finger fewer held last round, 어려움 the other. */
    static final int[] PLACES = {0, 35, 100}, SPEAKS = {50, 85, 85};
    static final int FOLLOW = 60;
    /** Bots ask for a place BOT_ASKS times a round at the most and not at all once BOT_CAP promises are made: the rest of the frame's 64 is the person's. */
    static final int BOT_ASKS = 3, BOT_CAP = 44;
    /**
     * What a seat weighs to the ruler: itself or a seat it keeps a place for (below zero: denies one), each trust, a
     * grudge, having said a finger. A place kept comes before any weight (DUE). SILENT: what it costs, in tenths, to
     * leave a seat that said nothing where it may land on a smaller side.
     */
    static final int SELF_W = 12, DUE = 1 << 16, TRUST_W = 2, GRUDGE = 6, TOLD = 2, SILENT = 40;
    /** In tenths: how sure a side that is fewer by 0, 1, 2, 3 or more is to stay the smaller one when a word in ten or so is false. */
    static final int[] SURE = {0, 6, 9, 10};

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat says nothing to a ruler and, as ruler, is told nothing. */
    final boolean[] mute = new boolean[P];
    /** Hidden to the end: each seat's finger, its points, the fingers of each pair of rounds (a bit a seat: set = 검지), how many of its words were false. */
    final int[] finger = new int[P], pts = new int[P], hist = new int[PERIODS], lies = new int[P];
    /** What seat v heard seat s say its finger is in this pair of rounds (-1 nothing). found[v]: the seats v has proved liars (a bit a seat): heard[v][s] is then the true finger. */
    final int[][] heard = new int[P][P];
    final int[] found = new int[P];
    /** Public: the room each seat is in, how many points it can have at the most, who has ruled, and by round its ruler, its rooms (a bit a seat: set = right) and its four counts (room x 2 + finger). */
    final int[] room = new int[P], upper = new int[P], rulers = new int[ROUNDS], rooms = new int[ROUNDS], tally = new int[ROUNDS * 4];
    final boolean[] was = new boolean[P];
    int round, ruler, next, phase, wait, hold, job, jobSeat, first, asks, cur, choice;
    boolean placed, pointed, judging;
    /** For the checks' counts: the seats the ruler bot of this round stands by (a place it keeps, or trust), and over the whole round how many such seats there were, how many of them scored, words said, words proved false. */
    int pal, pals, palsWon, words, caught;

    int id() {
        return 75;
    }

    int tags() {
        return tags(PACT, 0, BUNDLE2);
    }

    String name() {
        return "적은 쪽 손가락";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.KIND_LIP[PACT - 1]); // two rooms
        g.fillRoundRect(cx - 11, cy - 9, 10, 18, 4, 4);
        g.fillRoundRect(cx + 1, cy - 9, 10, 18, 4, 4);
        g.setColor(Ui.KIND[PACT - 1]);
        for (int i = 0; i < 3; i++) g.fillRect(cx - 8, cy - 6 + i * 5, 4, 3);
        g.fillRect(cx + 4, cy - 6, 4, 3);
        g.fillRect(cx + 4, cy - 1, 4, 3);
        g.setColor(Ui.ACCENT); // the one that is on the smaller side
        g.fillRect(cx + 4, cy + 4, 4, 3);
    }

    void begin() {
        table.clear();
        pact.begin();
        for (int s = 0; s < P; s++) {
            finger[s] = pts[s] = lies[s] = found[s] = room[s] = upper[s] = 0;
            was[s] = false;
            for (int o = 0; o < P; o++) heard[s][o] = -1;
        }
        for (int r = 0; r < ROUNDS; r++) rulers[r] = rooms[r] = tally[r * 4] = tally[r * 4 + 1] = tally[r * 4 + 2] = tally[r * 4 + 3] = 0;
        for (int k = 0; k < PERIODS; k++) hist[k] = 0;
        round = wait = hold = job = jobSeat = first = asks = cur = choice = pal = pals = palsWon = words = caught = 0;
        next = -1;
        placed = pointed = judging = false;
        ruler = rnd.nextInt(P);
        startRound();
    }

    // ---- what is counted ----
    static int bits(int x) {
        int n = 0;
        for (; x != 0; x &= x - 1) n++;
        return n;
    }

    static boolean in(int mask, int s) {
        return (mask >> s & 1) != 0;
    }

    /** Whether finger {@code f} was the smaller side of room {@code r} in round {@code rd}: fewer than the other finger, and not none. */
    boolean minority(int rd, int r, int f) {
        int mine = tally[rd * 4 + r * 2 + f], other = tally[rd * 4 + r * 2 + 1 - f];
        return mine > 0 && mine < other;
    }

    int count(int r) {
        int n = 0;
        for (int s = 0; s < P; s++) if (room[s] == r) n++;
        return n;
    }

    /** By points, the most first; seats level with each other share a place. */
    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (pts[s] > pts[seat]) p++;
        return p;
    }

    String note(int seat) {
        return pts[seat] + "점" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return pts[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    String round() {
        return (round + 1) + "/" + ROUNDS;
    }

    String soft() {
        return bot[0] < 0 && ruler == 0 && (phase == P_SPLIT || phase == P_SELF) && !pact.talking() ? "정함" : null;
    }

    private void bump(int who, int whom, int by) {
        pact.trust[who][whom] = Math.max(-Pact.TRUST_MAX, Math.min(Pact.TRUST_MAX, pact.trust[who][whom] + by));
    }

    // ---- a round ----
    private void startRound() {
        was[ruler] = true;
        rulers[round] = ruler;
        placed = pointed = false;
        for (int s = 0; s < P; s++) {
            table.say(s, s == ruler ? "임금" : null);
            table.seal(s, false);
        }
        table.lit(ruler);
        time = full = 0;
        phase = P_INTRO;
        wait = ROUND_T;
    }

    /** An odd round: what was heard is of the old fingers and goes; the bots pick (a job), then the person. */
    private void startPick() {
        for (int s = 0; s < P; s++) {
            found[s] = 0;
            for (int o = 0; o < P; o++) heard[s][o] = -1;
        }
        phase = P_PICK;
        job = J_PICK;
        jobSeat = 0;
        busy = true;
    }

    private void pick(int f) {
        finger[0] = f;
        table.seal(0, true);
        time = full = 0;
        startTalk();
    }

    /** The talk of the round: whoever still owes the person an answer gives it. To the person as ruler the bots say their words now (a job). */
    private void startTalk() {
        if (round % 2 == 0) {
            hist[round / 2] = 0;
            for (int s = 0; s < P; s++) if (finger[s] == INDEX) hist[round / 2] |= 1 << s;
        }
        for (int s = 0; s < P; s++) table.seal(s, false);
        phase = P_TALK;
        wait = TALK_T;
        hold = HOLD_T;
        asks = 0;
        for (int p = 0; p < pact.np; p++) if (pact.state[p] == Pact.WAITING && Pact.kind(pact.offer[p]) != Pact.TELL) pact.state[p] = Pact.OFF; // a word to the last ruler
        pact.phase(TALKS);
        if (bot[ruler] >= 0) return; // a bot ruler hears the bots as the talk ends: the person's word comes first
        job = J_TALK;
        jobSeat = 0;
        busy = true;
    }

    /** The talk is over. A bot ruler hears the bots and splits (a job); the person starts from the seats turn and turn about and moves them. */
    private void startSplit() {
        pact.phase(pact.talks); // 「조금 있다 답할게요」 is answered before the rooms are made
        if (bot[ruler] >= 0) {
            job = J_TALK;
            jobSeat = 0;
            busy = true;
            return;
        }
        for (int s = 0; s < P; s++) {
            room[s] = s == ruler ? -1 : s & 1; // its own room comes last
            table.say(s, s == ruler ? "임금" : ROOM[s & 1]);
        }
        cur = (ruler + 1) % P;
        phase = P_SPLIT;
        clock(SPLIT_T);
    }

    /** The nine are placed: the person picks its own room, the smaller one lit. */
    private void toSelf() {
        choice = count(0) <= count(1) ? 0 : 1;
        phase = P_SELF;
        clock(SELF_T);
    }

    /** No room is left with fewer than two: the highest seats of the other room (never the ruler) are moved over. */
    void mend() {
        for (int r = 0; r < 2; r++) for (int s = P - 1; s >= 0 && count(r) < ROOM_MIN; s--) if (s != ruler && room[s] != r) room[s] = r;
    }

    /** The ruler steps into room {@code r}, last: the rooms stand. */
    void enter(int r) {
        room[ruler] = r;
        mend();
        if (pact.ui == Pact.U_IN) pact.state[pact.uP] = Pact.OFF; // an offer nobody answered
        if (pact.ui != Pact.U_SAY) pact.ui = Pact.U_NONE;
        placed = true;
        time = full = 0;
        rooms[round] = 0;
        for (int s = 0; s < P; s++) {
            if (room[s] == 1) rooms[round] |= 1 << s;
            table.say(s, ROOM[room[s]]);
        }
        phase = P_COUNT;
        wait = COUNT_T;
        sound(Sound.MOVE);
    }

    /** The counts come up: the smaller side of each room scores, and every word and promise is held against the counts. */
    void reveal() {
        int base = round * 4, won = 0;
        for (int i = 0; i < 4; i++) tally[base + i] = 0;
        for (int s = 0; s < P; s++) tally[base + room[s] * 2 + finger[s]]++;
        for (int s = 0; s < P; s++) {
            if (minority(round, room[s], finger[s])) {
                pts[s]++;
                won |= 1 << s;
            }
            if (minority(round, room[s], THUMB) || minority(round, room[s], INDEX)) upper[s]++;
        }
        pals += bits(pal);
        palsWon += bits(pal & won);
        pal = 0;
        judge(won);
        table.rumour((round + 1) + "라운드 " + ROOM[0] + " " + counts(round, 0) + ", " + ROOM[1] + " " + counts(round, 1));
        phase = P_SHOW;
        wait = SHOW_T;
        sound(Sound.BIG);
    }

    private String counts(int rd, int r) {
        return MARK[THUMB] + tally[rd * 4 + r * 2] + " " + MARK[INDEX] + tally[rd * 4 + r * 2 + 1];
    }

    /**
     * What the counts say of what was said, {@code won} the seats that scored. A hearer goes by the counts and its own
     * finger: a room with fewer of a finger than it was told has a liar among those who said it (one trust less each),
     * and if the room has none but the hearer's own they all are (catchLie). Then the promises: a word not found out
     * counts as kept; a place asked for is given if the finger that was said is the room's smaller side (and is owed
     * back by a seat that can still rule); a place owed is given if the old ruler scored.
     */
    void judge(int won) {
        int base = round * 4, paid = 0;
        for (int v = 0; v < P; v++) for (int k = 0; k < 4; k++) {
            int r = k >> 1, f = k & 1, said = 0, own = room[v] == r && finger[v] == f ? 1 : 0;
            if (k == 0) { // few seats have heard anything: the rulers of this pair of rounds, and the person
                for (int s = 0; s < P; s++) if (heard[v][s] >= 0) said = 1;
                if (said == 0) break;
                said = 0;
            }
            for (int s = 0; s < P; s++) if (s != v && room[s] == r && heard[v][s] == f && !in(found[v], s)) said |= 1 << s;
            if (said == 0 || bits(said) + own <= tally[base + k]) continue;
            for (int s = 0; s < P; s++) {
                if (!in(said, s)) continue;
                if (tally[base + k] == own) catchLie(v, s);
                else bump(v, s, -1);
            }
        }
        for (int p = 0, n = pact.np; p < n; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            int k = Pact.kind(pact.offer[p]), f = pact.from[p], t = pact.to[p];
            if (k == Pact.TELL) {
                if (pact.told[p] >= 0) pact.check(p, pact.told[p]);
            } else if (k == CLAIM) {
                pact.settle(p, true, true);
            } else if (k == PLACE && t == ruler) {
                boolean kept = heard[t][f] >= 0 && minority(round, room[f], heard[t][f]);
                pact.settle(p, true, kept);
                paid |= 1 << f;
                if (kept && !was[f]) owe(f, t);
            } else if (k == REPAY && t == ruler) {
                pact.settle(p, true, in(won, f));
                paid |= 1 << f;
            }
        }
        for (int s = 0; s < P; s++) // told the ruler the truth and scored: it trusts that ruler one more
            if (s != ruler && in(won, s) && !in(paid, s) && !in(found[ruler], s) && heard[ruler][s] == finger[s]) bump(s, ruler, 1);
    }

    /** Seat {@code debtor} got the place it asked {@code creditor} for and can still rule: a standing promise to give one back, written into the frame as it stands. */
    void owe(int debtor, int creditor) {
        int roll = rnd.nextInt(100);
        if (pact.np == Pact.MAX) return;
        int q = pact.np++;
        pact.from[q] = creditor;
        pact.to[q] = debtor;
        pact.offer[q] = Pact.offer(REPAY, 0, 0);
        pact.state[q] = Pact.LIVE;
        pact.roll[q] = roll;
        pact.told[q] = -1;
    }

    /** Seat v has proof that what seat s told it is false: it knows the true finger now, and trusts s two less (through the promise the word was, if it was one). */
    private void catchLie(int v, int s) {
        found[v] |= 1 << s;
        heard[v][s] ^= 1;
        caught++;
        if (pact.person(v)) table.rumour(seat(s) + "의 말은 거짓이었어요");
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            int k = Pact.kind(pact.offer[p]);
            if ((k == CLAIM || k == PLACE) && pact.from[p] == s && pact.to[p] == v) {
                pact.settle(p, false, true);
                return;
            }
            if (k == Pact.TELL && pact.from[p] == v && pact.to[p] == s && pact.told[p] >= 0) {
                pact.check(p, 1 - pact.told[p]);
                return;
            }
        }
        bump(v, s, -2);
    }

    /**
     * Seat v hears seat s say its finger is {@code f}: the first word of a pair of rounds stands. 어려움 holds a word
     * heard in the second round against the first round's counts as it hears it.
     */
    void hear(int v, int s, int f) {
        if (heard[v][s] >= 0) return;
        heard[v][s] = f;
        words++;
        if (f != finger[s]) lies[s]++;
        if (pact.person(v)) table.rumour(seat(s) + ": 내 손가락은 " + FINGER[f] + "예요");
        if (bot[v] == HARD && round % 2 == 1 && left(v, s, f) == 0) catchLie(v, s);
    }

    /** How many of finger {@code f} the room seat s was in last round held, seat v's own left out: public counts and v's own finger. */
    int left(int v, int s, int f) {
        int rd = round - 1, r = rooms[rd] >> s & 1;
        return tally[rd * 4 + r * 2 + f] - ((rooms[rd] >> v & 1) == r && finger[v] == f ? 1 : 0);
    }

    private void startPoint() {
        int n = 0, only = -1;
        for (int s = 0; s < P; s++) {
            table.say(s, was[s] ? "했음" : null);
            if (!was[s]) {
                n++;
                only = s;
            }
        }
        phase = P_POINT;
        if (n == 1) {
            point(only);
        } else if (bot[ruler] >= 0) {
            job = J_POINT;
            busy = true;
        } else {
            cur = ruler;
            step(1);
            clock(POINT_T);
        }
    }

    /** The ruler points at seat {@code s}: the next ruler. */
    void point(int s) {
        next = s;
        pointed = true;
        time = full = 0;
        wait = POINT_SHOW;
        table.say(s, "다음");
    }

    private void startReveal() {
        table.scores = table.all = false; // no key is heard from here on: a board left up would hide the last screen
        pact.ui = Pact.U_NONE;
        table.lit(-1);
        for (int s = 0; s < P; s++) table.say(s, null);
        phase = P_REVEAL;
        wait = REVEAL_T;
        sound(Sound.BIG);
    }

    private int opened() {
        return phase == P_END ? P : Math.min(P, (REVEAL_T - wait + OPEN_EACH - 1) / OPEN_EACH);
    }

    // ---- the bots: each reads its own finger, what it heard itself, its own trust and promises, and the public record ----
    /** The finger bot s picks for the next two rounds. 보통 mostly takes the one fewer held last round (the counts are public); 어려움 mostly the other, which 보통 leaves. */
    int choose(int s, int r) {
        if (bot[s] == EASY || round == 0) return r & 1;
        int thumbs = tally[(round - 1) * 4] + tally[(round - 1) * 4 + 2];
        if (thumbs * 2 == P) return r & 1;
        return (r < FOLLOW) == (thumbs * 2 < P) == (bot[s] == NORMAL) ? THUMB : INDEX;
    }

    /** Whether bot s tells seat {@code to} its true finger: by what it is like and how far it trusts that seat. {@code r} is 0 ~ 99 from the seed. */
    boolean honest(int s, int to, int r) {
        if (pact.grudge[s][to]) return false;
        int t = pact.temper[s], trust = pact.trust[s][to];
        return t == Pact.LOYAL || (t == Pact.CALC ? trust >= 0 : t == Pact.WIND ? trust >= 0 && pact.crowd(to) >= pact.crowd(s) : r >= Pact.FICKLE_BREAKS);
    }

    /** The finger bot s says it holds, to seat {@code to}. 쉬움 says either. */
    int says(int s, int to, int r) {
        return bot[s] == EASY ? r & 1 : honest(s, to, r) ? finger[s] : 1 - finger[s];
    }

    /**
     * Bot s's turn to talk. It may ask the ruler for a place (not a ruler it distrusts): its finger goes with the
     * ruler's yes and not before. Without a place it may still say a finger, true or not (says()).
     */
    private void speak(int s) {
        int r = rnd.nextInt(100), go = rnd.nextInt(100), ask = rnd.nextInt(100);
        if (mute[s] || mute[ruler]) return;
        if (bot[s] != EASY && ask < PLACES[bot[s]] && asks < (pact.person(ruler) ? 1 : BOT_ASKS) && pact.np < BOT_CAP && pact.trust[s][ruler] >= 0) {
            asks++;
            if (pact.ask(s, ruler, Pact.offer(PLACE, 0, 0)) != Pact.NO) return;
        }
        if (go < SPEAKS[bot[s]]) hear(ruler, s, says(s, ruler, r));
    }

    /**
     * What ruler v takes seat s's finger to be, -1 if it has nothing to go by: what it heard, and for 어려움 in the
     * second round of a pair what the counts of the room that seat was in the round before leave no doubt of.
     */
    int belief(int v, int s) {
        if (s == v) return finger[v];
        int h = heard[v][s];
        if (h >= 0) return h;
        if (bot[v] != HARD || round % 2 == 0) return -1;
        int t = left(v, s, THUMB), i = left(v, s, INDEX);
        return i == 0 ? THUMB : t == 0 ? INDEX : -1;
    }

    private boolean keepsWord(int p, int s) {
        judging = true;
        boolean k = pact.keeps(p, s);
        judging = false;
        return k;
    }

    /**
     * What each seat weighs to ruler v, into {@code w}: itself and a seat it keeps a place for (asked for this round, or
     * owed from before) the most, the others by its trust. {@code due}: 1 for a seat whose place it keeps, -1 for one
     * whose place it means to deny, else 0.
     */
    void weigh(int v, int[] w, int[] due) {
        for (int s = 0; s < P; s++) {
            w[s] = s == v ? SELF_W : TRUST_W * pact.trust[v][s] - (pact.grudge[v][s] ? GRUDGE : 0) + (heard[v][s] >= 0 && !in(found[v], s) ? TOLD : 0);
            due[s] = s == v ? 1 : 0;
        }
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || pact.to[p] != v) continue;
            int k = Pact.kind(pact.offer[p]), s = pact.from[p];
            if (k != PLACE && k != REPAY) continue;
            due[s] = keepsWord(p, v) ? 1 : -1;
            w[s] = due[s] * SELF_W;
        }
    }

    /** How sure a side is to stay the smaller one, in tenths: by how many it is fewer, less one for every two seats in the room whose finger the ruler does not know. */
    static int sure(int fewer, int unknown) {
        fewer -= (unknown + 1) / 2;
        return fewer <= 0 ? 0 : SURE[Math.min(fewer, SURE.length - 1)];
    }

    /** What the seats of one finger are worth: {@code a} of them in one room, {@code sa} sure to score there, {@code b} and {@code sb} in the other; the heaviest go where it is surer, and {@code pre[n]} is the weight of the n heaviest. */
    private static int worth(int a, int sa, int b, int sb, int[] pre) {
        return sa >= sb ? sa * pre[a] + sb * (pre[a + b] - pre[a]) : sb * pre[b] + sa * (pre[a + b] - pre[b]);
    }

    /**
     * The rooms ruler v makes, into room[], its own seat with them. Which finger scores where is settled by how many
     * of each go where, so every such count is tried (and the seats it knows nothing of all in one room, all in the
     * other or half and half) and the heaviest seats take the surest scoring places. The best is: first as many places it
     * keeps, and as few it denies, on a smaller side as can be; then weight times how sure the place is, since a
     * word may be false; then rooms of a size. {@code r} is 0 ~ 999 from the seed: it orders what is alike.
     * 쉬움 splits at random.
     */
    void plan(int v, int r) {
        pal = 0;
        if (bot[v] == EASY) {
            for (int s = 0; s < P; s++) room[s] = r >> s & 1;
            return;
        }
        int[] w = new int[P], due = new int[P], ts = new int[P], is = new int[P], free = new int[P];
        int[] pt = new int[P + 1], pi = new int[P + 1], dt = new int[P + 1], di = new int[P + 1];
        int nT = 0, nI = 0, nF = 0;
        weigh(v, w, due);
        for (int k = 0; k < P; k++) {
            int s = (k + r) % P, b = belief(v, s);
            if (s != v && (due[s] > 0 || pact.trust[v][s] > 0)) pal |= 1 << s;
            if (b == THUMB) ts[nT++] = s;
            else if (b == INDEX) is[nI++] = s;
            else free[nF++] = s;
        }
        sort(ts, nT, w, due);
        sort(is, nI, w, due);
        for (int i = 0; i < nT; i++) {
            pt[i + 1] = pt[i] + w[ts[i]];
            dt[i + 1] = dt[i] + due[ts[i]];
        }
        for (int i = 0; i < nI; i++) {
            pi[i + 1] = pi[i] + w[is[i]];
            di[i + 1] = di[i] + due[is[i]];
        }
        // t0 thumbs, i0 forefingers and u0 unknown seats in one room, t1, i1 and u1 in the other. Half of the counts will do: the
        // other half is the same rooms with their names changed. The last turn of the loop is the best once more.
        int best = -1, top = 0, all = ((nT + 1) * (nI + 1) + 1) / 2 * 3, t0 = 0, i0 = 0, t1 = 0, i1 = 0, u0 = 0, u1 = 0;
        for (int k = 0; k <= all; k++) {
            int c = k < all ? (k + r) % all : best, rest;
            t0 = c / 3 / (nI + 1);
            i1 = c / 3 % (nI + 1);
            i0 = nI - i1;
            t1 = nT - t0;
            u0 = Math.max(0, ROOM_MIN - t0 - i0);
            u1 = Math.max(0, ROOM_MIN - t1 - i1);
            rest = nF - u0 - u1;
            if (rest < 0 || k < all && c % 3 > (rest + 1) / 2) continue; // with nobody (or one seat) left to place the three ways (two) are one
            u0 += c % 3 == 0 ? rest : c % 3 == 1 ? 0 : rest / 2;
            u1 = nF - u0;
            int tl = sure(i0 - t0, u0), tr = sure(i1 - t1, u1), ir = sure(t1 - i1, u1), il = sure(t0 - i0, u0);
            int kept = worth(t0, t0 < i0 ? 1 : 0, t1, t1 < i1 ? 1 : 0, dt) + worth(i1, i1 < t1 ? 1 : 0, i0, i0 < t0 ? 1 : 0, di);
            int silent = (Math.abs(t0 - i0) > 1 ? u0 : 0) + (Math.abs(t1 - i1) > 1 ? u1 : 0); // seats that said nothing and may land on a smaller side all the same
            int val = kept * DUE + (worth(t0, tl, t1, tr, pt) + worth(i1, ir, i0, il, pi) - SILENT * silent) * 16 - Math.abs(t0 + i0 + u0 - t1 - i1 - u1);
            if (best < 0 || val > top) {
                best = c;
                top = val;
            }
        }
        boolean thumbsLeft = sure(i0 - t0, u0) >= sure(i1 - t1, u1), indexRight = sure(t1 - i1, u1) >= sure(t0 - i0, u0);
        if (sure(i0 - t0, u0) + sure(i1 - t1, u1) == 0) thumbsLeft = t0 < i0 || t1 >= i1; // too close to call: still on the smaller side by the count
        if (sure(t1 - i1, u1) + sure(t0 - i0, u0) == 0) indexRight = i1 < t1 || i0 >= t0;
        int flip = r / 3 & 1; // which of the two rooms is the left one: the seed's
        for (int i = 0; i < nT; i++) room[ts[i]] = (thumbsLeft ? i >= t0 : i < t1) ? 1 - flip : flip; // the heaviest where their finger is surest to score
        for (int i = 0; i < nI; i++) room[is[i]] = (indexRight ? i < i1 : i >= i0) ? 1 - flip : flip;
        for (int i = 0; i < nF; i++) room[free[i]] = i < u0 ? flip : 1 - flip;
    }

    /** The first n seats of {@code list}, those whose place is kept first and those denied last, the heaviest first between; seats alike stay as they were. */
    private static void sort(int[] list, int n, int[] w, int[] due) {
        for (int i = 1; i < n; i++) for (int j = i; j > 0 && due[list[j]] * DUE + w[list[j]] > due[list[j - 1]] * DUE + w[list[j - 1]]; j--) {
            int t = list[j];
            list[j] = list[j - 1];
            list[j - 1] = t;
        }
    }

    /** The seat ruler v points at: of those that have not ruled, the one it trusts the most; of seats trusted alike the seed picks ({@code r}). 쉬움 points at any. */
    int nextRuler(int v, int r) {
        int best = -1, top = 0;
        for (int k = 0; k < P; k++) {
            int s = (k + r) % P;
            if (was[s]) continue;
            int t = bot[v] == EASY ? 0 : pact.trust[v][s];
            if (best < 0 || t > top) {
                best = s;
                top = t;
            }
        }
        return best;
    }

    /** The bots' work, one seat a call: each one's finger, each one's word to the ruler, the ruler's rooms, its pointing. */
    boolean think() {
        if (job == J_PICK) {
            while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
            if (jobSeat < P) {
                finger[jobSeat] = choose(jobSeat, rnd.nextInt(100));
                table.seal(jobSeat++, true);
                return false;
            }
            if (bot[0] < 0) {
                choice = finger[0];
                clock(PICK_T);
                return true;
            }
            startTalk();
            return true; // seat 0 is a bot, so the ruler is one: its hearing is a job of its own, when the talk ends
        }
        if (job == J_TALK) {
            if (jobSeat == 0) first = rnd.nextInt(P - 1); // who speaks first: the ruler has one place to give
            for (; jobSeat < P - 1; jobSeat++) {
                int s = (ruler + 1 + (first + jobSeat) % (P - 1)) % P;
                if (bot[s] < 0) continue;
                speak(s);
                jobSeat++;
                return false;
            }
            if (bot[ruler] < 0) return true;
            job = J_SPLIT; // the bot ruler has heard everyone
            return false;
        }
        if (job == J_SPLIT) {
            plan(ruler, rnd.nextInt(1000));
            mend();
            choice = room[ruler];
            room[ruler] = -1; // the nine are seen first
            for (int s = 0; s < P; s++) table.say(s, s == ruler ? "임금" : ROOM[room[s]]);
            phase = P_SELF;
            wait = ENTER_T;
            return true;
        }
        point(nextRuler(ruler, rnd.nextInt(1000)));
        return true;
    }

    // ---- the promises (Pact.Host) ----
    /** Whether seat f has put something to seat t that still waits for an answer, or a promise of {@code kind} that stands. */
    private boolean open(int f, int t, int kind) {
        for (int p = 0; p < pact.np; p++) {
            int st = pact.state[p];
            if (pact.from[p] == f && pact.to[p] == t && (st == Pact.ASKED || st == Pact.WAITING || st == Pact.LIVE && Pact.kind(pact.offer[p]) == kind)) return true;
        }
        return false;
    }

    /**
     * Only the person talks through the frame's window (a bot's word to the ruler is speak()). As ruler, until the
     * rooms stand: 「손가락이 뭐예요」 to a seat it has not heard yet. To the ruler, while the talk lasts: its finger as a
     * true line and as a false one (once), and a place on the smaller side for the finger it said (else its own).
     */
    public int offers(int from, int to, int[] out) {
        if (from == to || !pact.person(from) || mute[from] || mute[to] || placed) return 0;
        if (from == ruler) {
            if (phase != P_TALK && phase != P_SPLIT || heard[from][to] >= 0 || open(from, to, Pact.TELL)) return 0;
            out[0] = Pact.offer(Pact.TELL, 0, 0);
            return 1;
        }
        if (to != ruler || phase != P_TALK) return 0;
        int k = 0, said = heard[to][from];
        if (said < 0 && !open(from, to, CLAIM)) {
            out[k++] = Pact.offer(CLAIM, finger[from], 0);
            out[k++] = Pact.offer(CLAIM, 1 - finger[from], 1);
        }
        if (!open(from, to, PLACE)) out[k++] = Pact.offer(PLACE, 0, 0);
        return k;
    }

    /**
     * A finger said is heard out by a seat that does not distrust the speaker. A place is worth giving to a seat that
     * can still rule and give one back, and (when the game asks whether the ruler keeps its word: judging) worth
     * keeping for such a seat or for one it trusts. The truth, and a place owed, are for a seat it does not distrust.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        int k = Pact.kind(offer), trust = pact.trust[seat][other];
        if (asker || k == CLAIM) return keep ? 1 : 0;
        if (k == PLACE) {
            if (judging) return (!was[other] || trust > 0) == keep ? 1 : 0;
            int given = 0; // a ruler has one place to give a round: a second is for a seat it trusts
            for (int p = 0; p < pact.np; p++) if (pact.state[p] == Pact.LIVE && pact.to[p] == seat && Pact.kind(pact.offer[p]) == PLACE) given++;
            return keep ? (was[other] ? 0 : 1) - 2 * given : 0;
        }
        return (trust >= 0) == keep ? 1 : 0;
    }

    /** What was told or said is heard. A word to a ruler whose rooms already stand, or who is no longer ruler, comes to nothing. */
    public void apply(int p) {
        int k = Pact.kind(pact.offer[p]), f = pact.from[p], t = pact.to[p];
        if (k == Pact.TELL) {
            if (pact.told[p] >= 0) hear(f, t, pact.told[p]);
            return;
        }
        if (t != ruler || placed) {
            pact.state[p] = Pact.OFF;
            return;
        }
        hear(t, f, k == CLAIM ? Pact.a(pact.offer[p]) : finger[f]); // a place is given: the finger is told with it (the first word of the pair of rounds stands)
        if (k == CLAIM) pact.told[p] = in(found[t], f) ? 0 : 1; // what the ruler answers (say())
    }

    public String say(int offer, int told) {
        int k = Pact.kind(offer);
        if (k == Pact.TELL) return told < 0 ? "손가락이 뭐예요" : "내 손가락은 " + FINGER[told] + "예요";
        if (k == CLAIM) return told < 0 ? "내 손가락은 " + FINGER[Pact.a(offer)] + "예요 (" + (Pact.b(offer) == 0 ? "참" : "거짓") + ")" : told == 1 ? "그렇군요" : "그럴 리가 없어요";
        return "적은 쪽에 넣어 줘요 갚을게요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return truth ? finger[seat] : 1 - finger[seat];
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    // ---- the person ----
    /** The cursor to the next seat that has not ruled. */
    private void step(int by) {
        for (int k = 1; k <= P; k++) {
            int s = ((cur + by * k) % P + P) % P;
            if (was[s]) continue;
            cur = s;
            return;
        }
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_REVEAL) return;
        if ((phase == P_TALK || phase == P_SPLIT || pact.talking()) && pact.key(code, act)) return;
        if (table.key(code)) return;
        if (phase == P_PICK && time > 0) {
            if (act == LEFT || act == RIGHT) choice = act == LEFT ? THUMB : INDEX;
            else if (act == FIRE) pick(choice);
        } else if (phase == P_SPLIT) {
            if (act == SOFT) {
                toSelf();
            } else if (act == LEFT || act == RIGHT || act == UP || act == DOWN) {
                cur = (cur + (act == LEFT ? P - 1 : act == RIGHT ? 1 : P / 2)) % P;
                if (cur == ruler) cur = (cur + (act == LEFT ? P - 1 : 1)) % P; // its own room comes last
            } else if (act == FIRE) {
                room[cur] ^= 1;
                table.say(cur, ROOM[room[cur]]);
                sound(Sound.MOVE);
            }
        } else if (phase == P_SELF && ruler == 0 && time > 0) {
            if (act == LEFT || act == RIGHT) choice = act == LEFT ? 0 : 1;
            else if (act == FIRE || act == SOFT) enter(choice);
        } else if (phase == P_POINT && !pointed && time > 0) {
            if (act == LEFT || act == RIGHT) step(act == LEFT ? -1 : 1);
            else if (act == FIRE) point(cur);
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_INTRO) {
            if (--wait > 0) return;
            if (round % 2 == 0) startPick();
            else startTalk();
        } else if (phase == P_PICK) {
            if (timeUp()) pick(choice); // out of time: what is lit
        } else if (phase == P_TALK) {
            if (pact.talking() && hold > 0) hold--; // the talk is heard out first, for a while
            else if (--wait <= 0) startSplit();
        } else if (phase == P_SPLIT) {
            if (timeUp()) toSelf(); // out of time: as the nine stand
        } else if (phase == P_SELF) {
            if (bot[ruler] < 0 ? timeUp() : --wait <= 0) enter(choice); // out of time: the room that is lit
        } else if (phase == P_COUNT) {
            if (--wait <= 0) reveal();
        } else if (phase == P_SHOW) {
            if (--wait > 0) return;
            if (round == ROUNDS - 1) startReveal();
            else startPoint();
        } else if (phase == P_POINT) {
            if (!pointed) {
                if (timeUp()) point(cur); // out of time: the seat the cursor is on
            } else if (--wait <= 0) {
                round++;
                ruler = next;
                startRound();
            }
        } else if (phase == P_REVEAL) {
            wait--;
            boolean tempers = REVEAL_T - wait > TEMPERS_AT;
            for (int s = 0; s < opened(); s++) table.say(s, tempers && bot[s] >= 0 ? Pact.TEMPERS[pact.temper[s]] : pts[s] + "점");
            if (wait <= 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    // ---- painting ----
    private void options(Graphics g, int y, int w, String a, String b) {
        for (int i = 0; i < 2; i++) {
            boolean on = choice == i;
            Ui.pill(g, w / 2 - 76 + i * 78, y - 2, 74, lineH + 3, on ? Ui.ACCENT : Ui.RAISED);
            g.setColor(on ? Ui.INK : Ui.TEXT);
            g.drawString(i == 0 ? a : b, w / 2 - 39 + i * 78, y, TC);
        }
    }

    /** The two rooms: this round's once the ruler is at them, else the round before as it ended (a public record, and in the second round of a pair the same fingers). */
    private void paintRooms(Graphics g, int y, boolean me) {
        boolean now = placed || phase == P_SPLIT || phase == P_SELF;
        int rd = now ? round : round - 1;
        for (int r = 0; r < 2; r++) {
            int x = 4 + r * 118, k = 0;
            Ui.pill(g, x, y, 114, 66, now ? Ui.RAISED : Ui.CARD);
            g.setColor(now ? Ui.TEXT : Ui.SUB);
            g.drawString((now ? "" : "지난 ") + ROOM[r], x + 5, y + 3, TL);
            if (rd < 0) continue;
            for (int s = 0; s < P; s++) {
                if ((now ? room[s] : rooms[rd] >> s & 1) != r) continue;
                int cx = x + 13 + k % 5 * 22, cy = y + 24 + k / 5 * 16;
                face(g, s, cx, cy, 6);
                if (me && phase == P_SPLIT && s == cur) {
                    g.setColor(Ui.ACCENT);
                    g.fillRect(cx - 6, cy + 8, 13, 2);
                }
                k++;
            }
            if (now && phase < P_SHOW) continue;
            boolean thumbs = minority(rd, r, THUMB), index = minority(rd, r, INDEX);
            g.setColor(now ? Ui.TEXT : Ui.SUB);
            g.drawString(counts(rd, r), x + 109, y + 3, TR);
            g.setColor(now && (thumbs || index) ? GOOD : Ui.SUB);
            g.drawString(thumbs ? "엄지가 적어요" : index ? "검지가 적어요" : tally[rd * 4 + r * 2] > 0 && tally[rd * 4 + r * 2 + 1] > 0 ? "같아서 0점" : "한 가지라 0점", x + 57, y + 51, TC);
        }
    }

    private void paintBoard(Graphics g, int y, int w, boolean me) {
        boolean mine = me && ruler == 0;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, (round + 1) + "라운드 임금 " + seat(ruler), 8, y, TL);
        g.setColor(round % 2 == 0 ? Ui.ACCENT : Ui.SUB);
        g.drawString(round % 2 == 0 ? "새 손가락" : "손가락 그대로", w - 8, y, TR);
        paintRooms(g, y + 15, me);
        String a, b = null;
        int color = Ui.TEXT;
        if (phase == P_INTRO) {
            a = mine ? "내가 임금이에요" : "임금은 " + seat(ruler) + "예요";
            b = round % 2 == 0 ? "모두 손가락을 새로 골라요" : "손가락은 지난 라운드 그대로예요";
        } else if (phase == P_PICK) {
            a = "엄지와 검지 가운데 몰래 골라요";
            b = "두 라운드 동안 그대로 써요";
        } else if (phase == P_TALK) {
            a = mine ? "손가락을 물어볼 수 있어요" : "임금에게 말할 수 있어요";
            b = me && pact.talks > 0 ? "* 로 말을 걸어요" : "임금이 곧 방을 나눠요";
        } else if (phase == P_SPLIT) {
            a = "아홉을 두 방에 나눠요";
            b = "왼쪽 " + count(0) + "명 오른쪽 " + count(1) + "명";
            color = Ui.ACCENT;
        } else if (phase == P_SELF) {
            a = mine ? "마지막으로 내 방을 골라요" : who(ruler) + " 마지막으로 들어가요";
            b = "방마다 둘 이상이어야 해요";
        } else if (phase == P_COUNT) {
            a = "방마다 손가락을 세요";
        } else if (phase == P_SHOW) {
            boolean any = false;
            for (int k = 0; k < 4; k++) any |= minority(round, k >> 1, k & 1);
            a = any ? "적은 쪽이 1점씩 얻었어요" : "두 방 모두 점수가 없어요";
            b = "누가 무엇을 냈는지는 안 보여요";
            color = any ? GOOD : Ui.SUB;
        } else {
            a = pointed ? "다음 임금: " + seat(next) : mine ? "다음 임금을 가리켜요" : who(ruler) + " 다음 임금을 가리켜요";
            b = "이미 한 사람은 안 돼요";
            color = pointed ? Ui.ACCENT : Ui.TEXT;
        }
        g.setColor(color);
        g.drawString(a, w / 2, y + 84, TC);
        g.setColor(Ui.SUB);
        if (b != null) g.drawString(b, w / 2, y + 97, TC);
    }

    /** The last screen: seat by seat the fingers of the five pairs of rounds, a line a pair. */
    private void paintReveal(Graphics g, int y, int w) {
        int open = opened(), top = 0;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "손가락을 밝혀요", w / 2, y, TC);
        for (int s = 0; s < open; s++) {
            int cx = 16 + s * 23;
            face(g, s, cx, y + 23, 6);
            for (int k = 0; k < PERIODS; k++) {
                g.setColor(in(hist[k], s) ? Ui.ACCENT : tint());
                g.drawString(MARK[hist[k] >> s & 1], cx, y + 32 + k * 13, TC);
            }
            top = Math.max(top, pts[s]);
        }
        g.setColor(Ui.SUB);
        g.drawString(open < P ? "한 줄이 두 라운드예요" : "가장 높은 점수는 " + top + "점이에요", w / 2, y + 98, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine = me && ruler == 0 && !pact.talking();
        table.paint(g, top);
        for (int s = 1; s < P && phase < P_REVEAL; s++) { // what seat 0 heard a seat say: a slip at the face's side, red once it was proved false (it then reads the true finger)
            if (heard[0][s] < 0) continue;
            int[] c = table.cell(s, top);
            Ui.pill(g, c[0] + 3, c[1] + 4, 13, 14, in(found[0], s) ? Ui.BAD : Ui.PAPER);
            g.setColor(Ui.INK);
            g.drawString(MARK[heard[0][s]], c[0] + 9, c[1] + 5, TC);
        }
        for (int p = 0; p < pact.np && phase < P_REVEAL; p++) { // a place seat 0 has promised or is owed: a slip at the face's other side, lit if it is seat 0's to give
            int k = Pact.kind(pact.offer[p]), f = pact.from[p], t = pact.to[p];
            if (pact.state[p] != Pact.LIVE || k != PLACE && k != REPAY || f != 0 && t != 0) continue;
            int[] c = table.cell(f + t, top);
            Ui.pill(g, c[0] + c[2] - 16, c[1] + 4, 13, 14, t == 0 ? Ui.ACCENT : GOOD);
            g.setColor(Ui.INK);
            g.drawString("약", c[0] + c[2] - 10, c[1] + 5, TC);
        }
        if (mine && (phase == P_SPLIT || phase == P_POINT && !pointed && time > 0)) {
            int[] c = table.cell(cur, top);
            g.setColor(Ui.ACCENT);
            frame(g, c[0], c[1], c[2], c[3], 2);
        }
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        if (phase >= P_REVEAL) paintReveal(g, y, w);
        else paintBoard(g, y, w, me);
        // what is the person's: its finger, its points, what the keys do now
        boolean held = round > 0 || phase > P_PICK, scored = placed && phase >= P_SHOW && minority(round, room[0], finger[0]);
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, held ? "나는 " + FINGER[finger[0]] + "예요" : "손가락을 골라요", 30, my + 6, TL);
        g.setColor(Ui.ACCENT);
        g.drawString("내 점수 " + pts[0] + "점", w - 10, my + 6, TR);
        String info = null, keys;
        if (phase >= P_REVEAL) {
            int kept = 0, broke = 0, lied = 0;
            for (int s = 0; s < P; s++) {
                kept += pact.kept[s];
                broke += pact.broke[s];
                lied += lies[s];
            }
            info = opened() < P ? "점수와 손가락을 밝혀요" : pts[0] + "점으로 " + place(0) + "등이에요";
            keys = "지킨 약속 " + kept + "건, 깨진 " + broke + "건, 거짓말 " + lied + "번";
        } else if (me && phase == P_PICK && time > 0) {
            options(g, my + 23, w, "4 엄지", "6 검지");
            keys = "4 6 고르기  5 정하기";
        } else if (mine && phase == P_SPLIT) {
            info = "지금 자리: " + seat(cur) + " (" + ROOM[room[cur]] + " 방)";
            keys = "방향키 자리  5 방 바꾸기  * 말";
        } else if (mine && phase == P_SELF && time > 0) {
            options(g, my + 23, w, "4 왼쪽 방", "6 오른쪽 방");
            keys = "4 6 고르기  5 들어가기";
        } else if (mine && phase == P_POINT && !pointed && time > 0) {
            info = "다음 임금: " + seat(cur);
            keys = "4 6 고르기  5 정하기";
        } else {
            info = !placed || phase < P_SHOW ? (me && phase == P_TALK ? "말 " + pact.talks + "번 남았어요" : "적은 쪽에 서면 1점이에요") : scored ? FINGER[finger[0]] + "가 적은 쪽이라 1점 얻었어요" : "이번에는 점수가 없어요";
            keys = "# 점수판  0 소문  * 말 걸기";
        }
        g.setColor(Ui.TEXT);
        if (info != null) g.drawString(info, w / 2, my + 23, TC);
        g.setColor(me && phase < P_REVEAL && time > 0 ? Ui.ACCENT : Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        // an answer (a pill) is kept above the person's band: that band holds the buttons
        if (!table.paintOver(g, this, top, bottom, upper, "점까지")) pact.paint(g, Table.boardTop(top), pact.ui == Pact.U_SAY ? Table.mineTop(bottom) : bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "열 명이 열 라운드를 해요", "홀수 라운드마다 엄지나 검지를", "몰래 골라 두 라운드 동안 써요", "임금이 모두를 두 방에 나누면", "방마다 엄지와 검지 수가 떠요", "방에서 적은 쪽이 1점을 얻어요"},
            {"방과 점수", "방마다 둘 이상이어야 해요", "수가 같거나 한 가지뿐이면", "그 방은 아무도 점수가 없어요", "임금도 적은 쪽이면 1점이에요", "누가 무엇을 냈는지와 점수는", "끝까지 숨겨져요"},
            {"임금", "모두 한 번씩 임금이 돼요", "임금은 남 아홉을 먼저 나누고", "마지막에 제 방을 골라요", "임금은 손가락을 물어볼 수 있어요", "다음 임금은 지금 임금이 가리키고", "이미 한 사람은 못 가리켜요"},
            {"말 걸기", "라운드마다 두 번 말해요", "임금에게 내 손가락을 알려요", "참말도 거짓말도 할 수 있어요", "적은 쪽에 넣어 달라고 하면", "받아 줄 때 손가락이 전해지고", "내가 임금이 되면 갚아야 해요"},
            {"딱지", "들은 말은 얼굴 왼쪽에 붙어요", "방에 그 손가락이 하나도 없으면", "거짓말이 들켜 빨간 딱지가 돼요", "약속이 선 자리는 오른쪽에 약", "노랑은 내가 넣어 줄 자리", "초록은 나를 넣어 줄 자리예요"},
            {"키와 시간", "고르기: 4 6 고르고 5", "임금: 방향키 자리, 5 방 바꾸기", "왼쪽 키 정함, 그다음 내 방", "# 많아야 몇 점, 0 소문, * 말", "시간이 다 되면 고른 대로 가고", "모자란 방은 자리를 옮겨 채워요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        String[] says = {"엄1 검3", "엄2 검2"}, ends = {"엄지 1점", "0점"};
        for (int i = 0; i < 2; i++) {
            int x = cx - 62 + i * 64;
            Ui.pill(g, x, y, 60, 30, i == 0 ? Ui.RAISED : Ui.CARD);
            g.setColor(Ui.TEXT);
            g.drawString(says[i], x + 30, y + 2, TC);
            g.setColor(i == 0 ? GOOD : Ui.SUB);
            g.drawString(ends[i], x + 30, y + 15, TC);
        }
        return 34;
    }
}
