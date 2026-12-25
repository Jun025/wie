/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 가운데 등수 달리기 (G52), the person and nine bots on a track of 30 squares. Everyone holds the move cards
 * 1 2 3 4 (dealt again when the last is used) and one ability; the abilities are numbered and the seats move in
 * that order, one card each, round after round. Whoever passes the 30th square is in. The first in and the
 * last one lose; the second and the ninth in are placed highest and the rest follow in the order they came in.
 *
 * The abilities (the number is the turn in a round):
 *   1 끌기      instead of moving, throw a card away and bring one seat to the square before or behind one's own
 *   2 되감기    whenever it moves backward, another seat's cards are dealt again; it may play a card backward
 *   3 밀기      whenever it comes to share a square, it pushes one piece there one square on or back
 *   4 지우기    moved by another's ability, it looks at one seat's cards and leaves that seat one of them
 *   5 함께      with the last card of a hand it takes one seat along, as many squares
 *   6 모으기    after its card every piece one square ahead comes to its square
 *   7 하나      when another seat plays a 1, it steps one square on or back
 *   8 거울      moved by another's ability, it sends one seat as many squares the other way
 *   9 건너뛰기  squares with a piece on them are not counted; its cards are 0 1 2 3 4
 *  10 입막음    before its card it silences one seat's ability until its own next turn (or until it is in)
 *  11 두 배     its cards are 2 4 6 8, and of a hand of four only two may be played forward
 * Ten sit here, so one of the eleven rests each round, drawn from the seed; the seats pick theirs from what is
 * left, in an order the seed draws.
 *
 * Abilities that follow from one event go off by number, and what an ability calls forth goes before what was
 * already waiting (flush). An ability goes off once in the chain a card starts, which is also what ends every
 * chain. A seat may not name the seat it named the last time. A piece that is in has no ability and is named by
 * nobody. Nobody is pushed behind the start, and the start is not a square where pieces meet.
 *
 * The second mode, 「다섯째 여섯째」: the fifth and the sixth in win and the round ends with them. 하나, 건너뛰기
 * and 두 배 are out; in their places stand 건네기 (7: whenever its cards are dealt it hands one of them to another
 * seat) and 따라 하기 (9: whenever its cards are dealt it takes on another seat's ability), and 모으기 is used or
 * not as its holder likes. A hand that was emptied is dealt once its last card's chain has run out, so 따라 하기
 * goes off on it whatever went off on that card.
 *
 * The bots: 쉬움 plays any card and names anyone. 보통 tries every play it has on a copy of the round (the whole
 * chain the play starts) and takes the one that leaves it nearest the middle of the field once everyone else has
 * had an average card, or in a placed finish. 어려움 also plays the next two seats' turns on the copy, an average
 * card each with their abilities going off, and in the first mode it does not make for the middle but for the
 * second place (from far back for the ninth). With 두 배 the two of them go forward on the 6 and the 8 only. A bot
 * reads the squares, the abilities and how many cards a seat holds, never which cards (only 지우기 looks, at the
 * hand it empties). One play is tried per think() call.
 *
 * What differs from the plan (세부기획 문서의 G52 절): ten seats, not eleven (above); so the ninth in takes the
 * tenth's place of honour. Cards and seats are picked with 4 6 and 2 8 and set with 5, not with the number keys
 * (4 is also a direction, 0 belongs to the table, and 두 배 has a 6 and an 8). The plan leaves open and this file
 * decides: 되감기 may play backward; an ability once a chain; a round ends after 40 laps with the pieces still
 * out placed by their squares; the two new abilities take the numbers 7 and 9; how the second mode places the
 * other eight (the fourth and seventh third, and so on outward); a turn is 20 s and an answer 10 s.
 */

import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

final class MidRankRun extends Game {
    static final int P = 10, TRACK = 30, CAP = 40;
    /** A card being played, then the abilities by their numbers; 건네기 and 따라 하기 move in the places of 하나 and 건너뛰기. */
    static final int CARD = 0, PULL = 1, REWIND = 2, PUSH = 3, ERASE = 4, TOGETHER = 5, GATHER = 6, ONE = 7, MIRROR = 8, SKIP = 9, GAG = 10, DOUBLE = 11, HAND = 12, COPY = 13;
    static final String[] NAME = {"", "끌기", "되감기", "밀기", "지우기", "함께", "모으기", "하나", "거울", "건너뛰기", "입막음", "두 배", "건네기", "따라 하기"};
    static final String[] SHORT = {"", "끌기", "되감", "밀기", "지움", "함께", "모음", "하나", "거울", "건넘", "입막", "두배", "건넴", "따라"};
    static final String[] HINT = {"", "카드를 버리고 쉬면 한 명을 끌어와요", "뒤로 가면 남의 카드를 새로 채워요", "같은 칸이 되면 그 말을 한 칸 밀어요", "남이 나를 옮기면 한 장만 남겨요",
        "마지막 카드를 쓸 때 한 명을 데려가요", "한 칸 앞의 말을 모두 내 칸으로 불러요", "남이 1 을 쓰면 나도 앞뒤로 한 칸 가요", "남이 나를 옮기면 한 명을 반대로 보내요", "말이 있는 칸은 세지 않아요, 카드 0 ~ 4",
        "카드를 내기 전에 한 명의 능력을 막아요", "카드가 두 배예요, 두 장만 앞으로 가요", "카드를 새로 받으면 한 장을 남에게 줘요", "카드를 새로 받으면 남의 능력을 베껴요"};
    static final String[] ASK = {"낼 카드를 골라요", "", "누구의 카드를 채울까요", "누구를 어느 쪽으로 밀까요", "누구에게 어느 카드만 남길까요", "누구를 데려갈까요", "", "어느 쪽으로 한 칸 갈까요",
        "누구를 반대로 보낼까요", "", "누구의 능력을 막을까요", "", "어느 카드를 누구에게 줄까요", "누구의 능력을 베낄까요"};
    static final String[] MODES = {"가운데 등수", "다섯째 여섯째"};
    /** The order a bot that is not 쉬움 wants the abilities in, per mode. */
    static final int[][] PREF = {{PUSH, MIRROR, GATHER, PULL, ONE, REWIND, ERASE, TOGETHER, GAG, SKIP, DOUBLE}, {PUSH, MIRROR, GATHER, PULL, COPY, REWIND, ERASE, TOGETHER, GAG, HAND}};
    static final int P_MODE = 0, P_PICK = 1, P_RUN = 2, P_END = 3;
    static final int MODE_T = 150, PICK_T = 150, CARD_T = 200, ASK_T = 100, SHOW_T = 6, PICKED_T = 4;
    static final int F_CARD = 0, F_TARGET = 1, F_DIR = 2, F_OPT = 3;

    /** The mode a check wants (-1: the person chooses, bots alone draw it from the seed). Kept from round to round. */
    int want = -1;
    final Table table = new Table(P);
    int mode, phase, rest, nin, rounds, turnAt, cur, wait, mc, pc, pickAt;
    /** Per seat: its ability, the ability it uses now (따라 하기: the one it took on), its square, the order it came in (0 = still out), who silenced it, whom it named last, cards played forward (두 배), its final rank. */
    final int[] abil = new int[P], act = new int[P], pos = new int[P], fin = new int[P], gagBy = new int[P], last = new int[P], fwd = new int[P], rank = new int[P];
    final int[] order = new int[P], pickOrder = new int[P];
    /** Per seat and card value: how many of it the seat holds. */
    final int[][] cards = new int[P][9];
    final boolean[] fired = new boolean[P], free = new boolean[14];
    boolean dealt, asking;
    /** A copy of the round a bot tries its plays on: nothing is shown, nobody is asked, nothing is drawn from the seed. */
    boolean fake;
    /** On the copy: the card played is one the seat is only supposed to hold (its hand is not looked at), and the seats that have had such a turn (a bit each). */
    private boolean nominal;
    private int played;

    // What waits to go off (kind, holder, a number that came with it), what one event has just called forth, and the numbers that went off in this chain.
    final int[] qk = new int[64], qh = new int[64], qa = new int[64], seq = new int[16];
    private final int[] bk = new int[40], bh = new int[40], ba = new int[40];
    int qn, bn, nseq;
    /** For the checks: the choices to take instead of a bot's own, in the order they are asked for. */
    int[] script;
    int si;

    // The person's answer on the keys: the things to set, the seats that can be named, the cards that can be chosen.
    final int[] fl = new int[5], tl = new int[P], hv = new int[16];
    int nfl, fa, ntl, nhv, fcard, fti, fdir, fopt;

    // The running bot job: its plays, one tried per step.
    private final int[] cand = new int[48];
    private int ncand, ci, bestCh, bestVal;
    MidRankRun sim;
    /** For the screen only: what happened last, whose doing it was and to whom, and how many were in when it was written. */
    String msg;
    int msgSeat, msgTarget, shownIn;

    int id() {
        return 52;
    }

    int tags() {
        return tags(SPACE, 0, BUNDLE2);
    }

    String name() {
        return "가운데 등수 달리기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.LINE);
        g.fillRect(cx - 10, cy + 5, 21, 3);
        g.setColor(Ui.SUB);
        g.fillArc(cx - 10, cy - 4, 7, 7, 0, 360);
        g.fillArc(cx + 4, cy - 4, 7, 7, 0, 360);
        g.setColor(Ui.ACCENT);
        g.fillArc(cx - 4, cy - 6, 9, 9, 0, 360);
        g.setColor(GOOD);
        g.fillRect(cx + 9, cy - 9, 2, 14);
    }

    // ---- the rules ----
    static int enc(int card, int target, int dir, int opt) {
        return card | target << 4 | dir << 8 | opt << 9;
    }

    /** The number an ability moves at. */
    static int slot(int a) {
        return a <= DOUBLE ? a : a == HAND ? ONE : SKIP;
    }

    int num(int h) {
        return slot(abil[h]);
    }

    /** Whether seat h can use ability a now: still out, holding it, not silenced. */
    boolean has(int h, int a) {
        return fin[h] == 0 && act[h] == a && gagBy[h] < 0;
    }

    int cnt(int h) {
        int c = 0;
        for (int v = 0; v < 9; v++) c += cards[h][v];
        return c;
    }

    private int lowest(int h) {
        for (int v = 0; v < 9; v++) if (cards[h][v] > 0) return v;
        return 0;
    }

    private int highest(int h) {
        for (int v = 8; v >= 0; v--) if (cards[h][v] > 0) return v;
        return 0;
    }

    boolean backOk(int h) {
        return abil[h] == DOUBLE || has(h, REWIND);
    }

    boolean fwdOk(int h) {
        return abil[h] != DOUBLE || fwd[h] < 2;
    }

    /** Whether seat h may name seat t: another seat, still out, and not the one h named the last time. */
    boolean ok(int h, int t) {
        return t != h && fin[t] == 0 && t != last[h];
    }

    /** The place a rank is worth: by mode, 1 for the two that win. */
    static int placeOf(int mode, int rank) {
        if (mode == 1) return 1 + 2 * (Math.abs(2 * rank - 11) / 2);
        return rank == 2 || rank == 9 ? 1 : rank == 1 || rank == 10 ? 9 : rank;
    }

    /** Seat h's hand is dealt (again): the cards of its ability. 건네기 and 따라 하기 go off on it. */
    void deal(int h) {
        int a = abil[h];
        for (int v = 0; v < 9; v++) cards[h][v] = a == DOUBLE ? (v >= 2 && v % 2 == 0 ? 1 : 0) : v >= 1 && v <= 4 || v == 0 && a == SKIP ? 1 : 0;
        fwd[h] = 0;
        if (a == COPY) {
            if (fin[h] == 0 && gagBy[h] < 0) add(COPY, h, 0);
        } else if (has(h, HAND)) {
            add(HAND, h, 0);
        }
    }

    /**
     * The hand seat h has emptied is dealt again. The chain of its last card has run out by now, so what went off
     * in it does not count: 따라 하기 takes on an ability with this hand even when the one it had went off on that card.
     */
    void refill(int h) {
        fired[h] = false;
        bn = 0;
        deal(h);
        flush();
    }

    private void add(int k, int h, int a) {
        if (fired[h]) return;
        bk[bn] = k;
        bh[bn] = h;
        ba[bn++] = a;
    }

    /** What the last event called forth goes to the front of what waits, in the order of the holders' numbers. */
    private void flush() {
        for (int i = 1; i < bn; i++) {
            for (int j = i; j > 0 && num(bh[j]) < num(bh[j - 1]); j--) {
                int t = bk[j];
                bk[j] = bk[j - 1];
                bk[j - 1] = t;
                t = bh[j];
                bh[j] = bh[j - 1];
                bh[j - 1] = t;
                t = ba[j];
                ba[j] = ba[j - 1];
                ba[j - 1] = t;
            }
        }
        System.arraycopy(qk, 0, qk, bn, qn);
        System.arraycopy(qh, 0, qh, bn, qn);
        System.arraycopy(qa, 0, qa, bn, qn);
        System.arraycopy(bk, 0, qk, 0, bn);
        System.arraycopy(bh, 0, qh, 0, bn);
        System.arraycopy(ba, 0, qa, 0, bn);
        qn += bn;
        bn = 0;
    }

    private void drop() {
        qn--;
        System.arraycopy(qk, 1, qk, 0, qn);
        System.arraycopy(qh, 1, qh, 0, qn);
        System.arraycopy(qa, 1, qa, 0, qn);
    }

    private boolean empty(int p, int but) {
        for (int o = 0; o < P; o++) if (o != but && fin[o] == 0 && pos[o] == p) return false;
        return true;
    }

    /** Where 건너뛰기 comes to with a card of v: v squares on, the ones with a piece on them not counted. */
    int skipTo(int s, int v) {
        int p = pos[s];
        while (v > 0) {
            if (++p >= TRACK) return TRACK;
            if (empty(p, s)) v--;
        }
        return p;
    }

    /**
     * Seat s moves d squares (by seat cause's ability, -1 = by itself). Never behind the start; past the last
     * square it is in and its ability is gone (whom it silenced is free). What the move calls forth is noted: 지우기
     * and 거울 of a seat moved by another's ability, 되감기 of a seat that went back, 밀기 of whoever now shares a square.
     */
    void move(int s, int d, int cause) {
        if (fin[s] > 0) return;
        int from = pos[s], to = Math.max(0, from + d);
        if (to >= TRACK) {
            pos[s] = TRACK;
            fin[s] = ++nin;
            for (int o = 0; o < P; o++) if (gagBy[o] == s) gagBy[o] = -1; // it has no next turn to free them on
            return;
        }
        if (to == from) return;
        pos[s] = to;
        if (cause >= 0 && cause != s) {
            if (has(s, ERASE)) add(ERASE, s, 0);
            if (has(s, MIRROR)) add(MIRROR, s, to - from);
        }
        if (to < from && has(s, REWIND)) add(REWIND, s, 0);
        if (to == 0) return;
        boolean met = false;
        for (int o = 0; o < P; o++) {
            if (o == s || fin[o] > 0 || pos[o] != to) continue;
            met = true;
            if (has(o, PUSH)) add(PUSH, o, 0);
        }
        if (met && has(s, PUSH)) add(PUSH, s, 0);
    }

    private void used(int h) {
        fired[h] = true;
        seq[nseq++] = num(h);
    }

    private String obj(int s) {
        String n = seat(s);
        return n + ((n.charAt(n.length() - 1) - 0xAC00) % 28 != 0 ? "을" : "를");
    }

    /**
     * What waits first goes off with choice ch (enc: a card, a seat, a direction 0 = on, 1 = back, a yes).
     * k is CARD (seat h plays a card) or the ability that goes off; a is the number that came with it.
     */
    void fire(int k, int h, int a, int ch) {
        int v = ch & 15, t = ch >> 4 & 15, dir = ch >> 8 & 1, opt = ch >> 9 & 1, from = pos[h];
        bn = 0;
        msgSeat = h;
        msgTarget = t < P && k != CARD ? t : -1;
        String say = null;
        if (k != CARD) {
            if (t < P && !ok(h, t)) return; // a seat that may not be named: the ability does not go off
            used(h);
            if (t < P) last[h] = t;
        }
        if (k == CARD) {
            if (!nominal) cards[h][v]--;
            boolean lastCard = cnt(h) == (nominal ? 1 : 0);
            if (opt == 1 && t < P && ok(h, t) && has(h, PULL)) { // rests, and brings a seat to the square before or behind its own
                used(h);
                last[h] = t;
                msgTarget = t;
                move(t, from + (dir == 0 ? 1 : -1) - pos[t], h);
                if (!fake) say = who(h) + " 쉬고 " + obj(t) + " 끌어왔어요";
            } else {
                boolean back = dir == 1 && backOk(h);
                if (abil[h] == DOUBLE && !back) fwd[h]++;
                move(h, back ? -v : has(h, SKIP) ? skipTo(h, v) - from : v, -1);
                if (v == 1) for (int o = 0; o < P; o++) if (o != h && has(o, ONE)) add(ONE, o, 0);
                if (lastCard && has(h, TOGETHER)) add(TOGETHER, h, v);
                if (has(h, GATHER) && (mode == 0 || opt == 1)) add(GATHER, h, 0);
                if (!fake) say = who(h) + " " + (pos[h] == from ? "제자리에 있어요" : Math.abs(pos[h] - from) + "칸 " + (pos[h] < from ? "뒤로 " : "") + "갔어요");
            }
        } else if (k == GAG) {
            gagBy[t] = h;
            if (!fake) say = who(h) + " " + seat(t) + "의 능력을 막았어요";
        } else if (k == PUSH) {
            move(t, dir == 0 ? 1 : -1, h);
            if (!fake) say = who(h) + " " + obj(t) + (dir == 0 ? " 앞으로" : " 뒤로") + " 밀었어요";
        } else if (k == REWIND) {
            deal(t);
            if (!fake) say = who(h) + " " + seat(t) + "의 카드를 채웠어요";
        } else if (k == ERASE) {
            if (cards[t][v] == 0) v = lowest(t);
            if (cnt(t) > 0) for (int i = 0; i < 9; i++) cards[t][i] = i == v ? 1 : 0;
            if (!fake) say = who(h) + " " + seat(t) + "의 카드를 지웠어요";
        } else if (k == TOGETHER) {
            move(t, a, h);
            if (!fake) say = who(h) + " " + obj(t) + " " + a + "칸 데려갔어요";
        } else if (k == GATHER) {
            for (int i = 0; i < P; i++) if (order[i] != h && fin[order[i]] == 0 && pos[order[i]] == from + 1) move(order[i], -1, h);
            if (!fake) say = who(h) + " 앞 칸의 말을 불러 모았어요";
        } else if (k == ONE) {
            move(h, dir == 0 ? 1 : -1, -1);
            if (!fake) say = seat(h) + "도 한 칸 " + (dir == 0 ? "앞으로" : "뒤로") + " 갔어요";
        } else if (k == MIRROR) {
            move(t, -a, h);
            if (!fake) say = who(h) + " " + obj(t) + " 반대로 " + Math.abs(a) + "칸 보냈어요";
        } else if (k == HAND) {
            if (cards[h][v] == 0) v = highest(h);
            cards[h][v]--;
            cards[t][v]++;
            if (!fake) say = who(h) + " " + seat(t) + "에게 카드 한 장을 줬어요";
        } else if (k == COPY) {
            act[h] = act[t];
            if (!fake) say = who(h) + " " + seat(t) + "의 능력을 베꼈어요";
        }
        flush();
        if (fake) return;
        for (int s = 0; s < P; s++) if (nin > shownIn && fin[s] == nin) say = who(s) + " " + nin + "번째로 들어왔어요";
        shownIn = nin;
        msg = say;
        labels();
    }

    /** A new chain: nothing has gone off yet, nothing waits, and what seat h silenced is free again (its turn has come round). */
    void chain(int h) {
        for (int s = 0; s < P; s++) {
            fired[s] = false;
            if (h >= 0 && gagBy[s] == h) gagBy[s] = -1;
        }
        qn = nseq = 0;
    }

    /** The seats seat h can name for ability k (for a card: the seats 끌기 can bring), into out. */
    int list(int k, int h, int[] out) {
        int n = 0;
        if (k == CARD && !has(h, PULL)) return 0;
        for (int t = 0; t < P; t++) {
            if (!ok(h, t) || k == PUSH && pos[t] != pos[h] || k == COPY && (act[t] == HAND || act[t] == COPY)) continue;
            out[n++] = t;
        }
        return n;
    }

    /** How near the middle of the field seat h stands (0 at the very middle, lower outward) with seat t moved by dt and h by dh; a step over the line is worth its place. */
    private int near(int h, int t, int dt, int dh) {
        int mine = Math.max(0, pos[h] + dh), r = 1 + nin;
        if (mine >= TRACK) return 1 - placeOf(mode, r);
        for (int o = 0; o < P; o++) {
            if (o == h || fin[o] > 0) continue;
            int p = Math.max(0, pos[o] + (o == t ? dt : 0));
            if (p > mine || p == mine && num(o) < num(h)) r++;
        }
        return -off(h, r);
    }

    /** How far rank r is from where seat h wants to stand: the middle of the field. 어려움 in the first mode wants the second place, from far back the eighth and ninth, and neither end. */
    private int off(int h, int r) {
        if (mode == 0 && bot[h] == HARD) return r == 1 || r == P ? 12 : Math.min(2 * Math.abs(r - 2), 5 + 2 * Math.abs(r - 8));
        return Math.abs(2 * r - 11);
    }

    /** What a state is worth to seat h: its place if it is in, else how near the middle it stands once the others have had an average card (2.5). */
    int value(int h) {
        if (fin[h] > 0) return 1000 - 100 * placeOf(mode, fin[h]);
        int r = 1 + nin;
        for (int o = 0; o < P; o++) if (o != h && fin[o] == 0 && 2 * pos[o] + ((played >> o & 1) != 0 ? 0 : 5) > 2 * pos[h]) r++;
        return (mode == 0 && bot[h] == HARD ? 760 : 500) - 40 * off(h, r);
    }

    private int prefAt(int a) {
        for (int i = 0; i < PREF[mode].length; i++) if (PREF[mode][i] == a) return i;
        return 99;
    }

    /** The choice that is taken when nobody chooses otherwise (-1: there is nobody to name). Drawn from nothing: the same state, the same choice. */
    int heur(int k, int h, int a) {
        if (k == CARD) { // the lowest card, forward; 두 배 goes back with its 2 and 4 and keeps its two forward cards for the 6 and the 8
            int v = lowest(h);
            return enc(v, 15, abil[h] == DOUBLE ? (v >= 6 && fwdOk(h) ? 0 : 1) : 0, mode == 1 && has(h, GATHER) ? 1 : 0);
        }
        if (k == ONE) return enc(0, 15, near(h, -1, 0, 1) >= near(h, -1, 0, -1) ? 0 : 1, 0);
        if (k == GATHER) return enc(0, 15, 0, 0);
        int best = -1, bd = 0, bv = -99999, card = 0;
        for (int i = 1; i < P; i++) { // from the seat after its own on, so that no one seat is everybody's first choice
            int t = (h + i) % P;
            if (!ok(h, t) || k == PUSH && pos[t] != pos[h] || k == COPY && (act[t] == HAND || act[t] == COPY)) continue;
            for (int d = 0; d < (k == PUSH ? 2 : 1); d++) {
                int val = k == PUSH ? near(h, t, d == 0 ? 1 : -1, 0) : k == TOGETHER ? near(h, t, a, 0) : k == MIRROR ? near(h, t, -a, 0) : k == REWIND ? -cnt(t)
                    : k == HAND ? -pos[t] : k == COPY ? -prefAt(act[t]) : -Math.abs(pos[t] - pos[h]);
                if (val > bv) {
                    bv = val;
                    best = t;
                    bd = d;
                }
            }
        }
        if (best < 0) return -1;
        if (k == ERASE) card = pos[best] >= pos[h] ? highest(best) : lowest(best); // the one hand a seat looks at: the hand it empties
        if (k == HAND) card = highest(h);
        return enc(card, best, bd, 0);
    }

    private int nth(int s, int i) {
        for (int v = 0; v < 9; v++) {
            i -= cards[s][v];
            if (i < 0) return v;
        }
        return 0;
    }

    /** 쉬움: any card, anyone. */
    private int wild(int k, int h) {
        int n = list(k, h, tl);
        if (k == CARD) {
            int v = nth(h, rnd.nextInt(cnt(h)));
            if (n > 0 && rnd.nextInt(4) == 0) return enc(v, tl[rnd.nextInt(n)], pos[h] >= 1 ? rnd.nextInt(2) : 0, 1);
            return enc(v, 15, !fwdOk(h) || backOk(h) && rnd.nextInt(4) == 0 ? 1 : 0, mode == 1 && has(h, GATHER) ? rnd.nextInt(2) : 0);
        }
        if (k == ONE) return enc(0, 15, rnd.nextInt(2), 0);
        if (n == 0) return -1;
        int t = tl[rnd.nextInt(n)];
        return enc(k == ERASE ? (cnt(t) > 0 ? nth(t, rnd.nextInt(cnt(t))) : 0) : k == HAND ? nth(h, rnd.nextInt(cnt(h))) : 0, t, k == PUSH ? rnd.nextInt(2) : 0, 0);
    }

    private int auto(int k, int h, int a) {
        if (script != null && si < script.length) return script[si++];
        return !fake && bot[h] == EASY ? wild(k, h) : heur(k, h, a);
    }

    /** Works off what waits: until nothing does, or (in the round itself) until something is to be seen, the person is to answer or a bot is to think. */
    void pump() {
        while (qn > 0) {
            int k = qk[0], h = qh[0], a = qa[0];
            if (k != CARD && (fin[h] > 0 || fired[h] || gagBy[h] >= 0)) { // gone in, used in this chain, or silenced since it was called
                drop();
                continue;
            }
            if (!fake && k == CARD && bot[h] > EASY) {
                plays(h);
                return;
            }
            int ch = auto(k, h, a);
            if (ch < 0) { // nobody it may name
                drop();
                continue;
            }
            if (!fake && bot[h] < 0 && k != GATHER) { // 모으기 names nobody (whether to use it is set with the card)
                ask(k, h, ch);
                return;
            }
            drop();
            fire(k, h, a, ch);
            if (!fake) {
                wait = SHOW_T;
                return;
            }
        }
        if (!fake) endTurn();
    }

    /** One whole turn of seat h at once, its card choice ch (a copy or a check only): its silencing, the card, everything that follows, a new hand. */
    void whole(int h, int ch, boolean supposed) {
        chain(h);
        if (has(h, GAG)) {
            int c = auto(GAG, h, 0);
            if (c >= 0) fire(GAG, h, 0, c);
        }
        nominal = supposed;
        fire(CARD, h, 0, ch);
        nominal = false;
        pump();
        if (!supposed && fin[h] == 0 && cnt(h) == 0) {
            refill(h);
            pump();
        }
    }

    // ---- the flow ----
    void begin() {
        table.clear();
        for (int s = 0; s < P; s++) {
            abil[s] = act[s] = pos[s] = fin[s] = fwd[s] = rank[s] = order[s] = pickOrder[s] = 0;
            gagBy[s] = last[s] = -1;
            fired[s] = false;
            for (int v = 0; v < 9; v++) cards[s][v] = 0;
        }
        nin = rounds = turnAt = wait = mc = pc = pickAt = rest = qn = bn = nseq = shownIn = 0;
        nfl = fa = ntl = nhv = fcard = fti = fdir = fopt = ncand = ci = bestCh = bestVal = 0;
        cur = msgSeat = msgTarget = -1;
        dealt = asking = nominal = false;
        msg = null;
        if (want >= 0) {
            mode = want;
            setup();
        } else if (bot[0] < 0) {
            mode = 0;
            phase = P_MODE;
            clock(MODE_T);
        } else {
            mode = rnd.nextInt(1000) & 1;
            setup();
        }
    }

    /** The mode is set: which abilities there are (one of the eleven rests), and the order the seats pick in. */
    private void setup() {
        time = full = 0;
        for (int a = 1; a <= COPY; a++) free[a] = mode == 0 ? a <= DOUBLE : a != ONE && a != SKIP && a != DOUBLE;
        rest = mode == 0 ? 1 + rnd.nextInt(DOUBLE) : 0;
        free[rest] = false;
        for (int i = 0; i < P; i++) pickOrder[i] = i;
        for (int i = P - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = pickOrder[i];
            pickOrder[i] = pickOrder[j];
            pickOrder[j] = t;
        }
        phase = P_PICK;
        pickAt = 0;
        nextPick();
    }

    private void nextPick() {
        if (pickAt == P) {
            lay();
            return;
        }
        int s = pickOrder[pickAt];
        table.lit(s);
        if (bot[s] < 0) {
            pc = 1;
            while (!free[pc]) pc++;
            clock(PICK_T);
        } else {
            wait = PICKED_T;
        }
    }

    private void take(int s, int a) {
        abil[s] = act[s] = a;
        free[a] = false;
        table.say(s, slot(a) + SHORT[a]);
        time = full = 0;
        pickAt++;
        sound(Sound.MOVE);
        nextPick();
    }

    private int botPick(int s) {
        if (bot[s] == EASY) {
            int n = 0, r;
            for (int a = 1; a <= COPY; a++) if (free[a]) n++;
            r = rnd.nextInt(n);
            for (int a = 1; a <= COPY; a++) if (free[a] && r-- == 0) return a;
        }
        for (int i = 0; i < PREF[mode].length; i++) if (free[PREF[mode][i]]) return PREF[mode][i];
        return 0;
    }

    /** Everyone has an ability (a check sets them itself): the pieces stand at the start, the hands are dealt, the lowest number moves first. */
    void lay() {
        int n = 0;
        for (int a = 1; a <= DOUBLE; a++) for (int s = 0; s < P; s++) if (num(s) == a) order[n++] = s;
        for (int s = 0; s < P; s++) {
            act[s] = abil[s];
            pos[s] = fin[s] = fwd[s] = rank[s] = 0;
            gagBy[s] = last[s] = -1;
        }
        nin = rounds = turnAt = shownIn = 0;
        cur = -1;
        dealt = true;
        phase = P_RUN;
        chain(-1);
        bn = 0;
        for (int i = 0; i < P; i++) deal(order[i]);
        flush();
        labels();
        pump();
    }

    private void labels() {
        for (int s = 0; s < P; s++) table.say(s, fin[s] > 0 ? fin[s] + "번째" : gagBy[s] >= 0 ? num(s) + "막힘" : num(s) + SHORT[act[s]]);
        table.lit(cur);
    }

    private boolean ended() {
        return nin >= (mode == 0 ? P - 1 : 6) || rounds >= CAP;
    }

    private void startTurn() {
        while (turnAt < P && fin[order[turnAt]] > 0) turnAt++;
        if (turnAt == P) {
            turnAt = 0;
            if (++rounds >= CAP) {
                finish();
                return;
            }
            while (fin[order[turnAt]] > 0) turnAt++;
        }
        cur = order[turnAt];
        dealt = false;
        chain(cur);
        qk[0] = GAG;
        qh[0] = qh[1] = cur;
        qa[0] = qa[1] = 0;
        qk[1] = CARD;
        qn = 2;
        if (!has(cur, GAG)) drop();
        labels();
        pump();
    }

    /** A chain has run out: the hand that was emptied is dealt again, then the round is over or the next seat moves. */
    private void endTurn() {
        if (cur >= 0) {
            if (!dealt && fin[cur] == 0 && cnt(cur) == 0) {
                dealt = true;
                refill(cur);
                pump();
                return;
            }
            turnAt++;
        }
        if (ended()) finish();
        else startTurn();
    }

    /** The round is over: the ranks are the order of coming in, then whoever is still out by its square (level: the lower number first). */
    private void finish() {
        int r = 0;
        for (int s = 0; s < P; s++) {
            rank[s] = fin[s];
            if (fin[s] > 0) r++;
        }
        while (r < P) {
            int best = -1;
            for (int s = 0; s < P; s++) if (rank[s] == 0 && (best < 0 || pos[s] > pos[best] || pos[s] == pos[best] && num(s) < num(best))) best = s;
            rank[best] = ++r;
        }
        asking = false;
        time = full = 0;
        table.lit(-1);
        phase = P_END;
        over = true;
    }

    // ---- the bots' card ----
    /** Seat h's plays are listed; think() tries one a step. */
    private void plays(int h) {
        ncand = 0;
        boolean gather = mode == 1 && has(h, GATHER);
        for (int v = 0; v < 9; v++) {
            if (cards[h][v] == 0) continue;
            for (int dir = 0; dir < 2; dir++) {
                if (dir == 0 ? !fwdOk(h) : !backOk(h)) continue;
                if (abil[h] == DOUBLE && (dir == 0) != (v >= 6)) continue; // the 6 and the 8 forward, the 2 and the 4 back: the other way round it never leaves the start
                cand[ncand++] = enc(v, 15, dir, gather ? 1 : 0);
                if (gather) cand[ncand++] = enc(v, 15, dir, 0);
            }
        }
        int n = list(CARD, h, tl);
        for (int i = 0; i < n; i++) for (int side = 0; side < (pos[h] >= 1 ? 2 : 1); side++) cand[ncand++] = enc(highest(h), tl[i], side, 1);
        ci = 0;
        bestVal = -99999;
        busy = true;
    }

    boolean think() {
        int h = qh[0];
        if (ci < ncand) {
            int val = tryPlay(h, cand[ci]);
            if (val > bestVal) {
                bestVal = val;
                bestCh = cand[ci];
            }
            ci++;
            return false;
        }
        drop();
        fire(CARD, h, 0, bestCh);
        wait = SHOW_T;
        return true;
    }

    /** What play ch is worth to seat h: on a copy of the round the whole chain it starts, and for 어려움 the next two seats' turns with an average card each. */
    private int tryPlay(int h, int ch) {
        if (sim == null) {
            sim = new MidRankRun();
            sim.fake = true;
        }
        MidRankRun s = sim;
        s.bot = bot;
        s.mode = mode;
        s.nin = nin;
        s.rounds = rounds;
        s.qn = s.played = 0;
        s.nseq = nseq;
        System.arraycopy(abil, 0, s.abil, 0, P);
        System.arraycopy(act, 0, s.act, 0, P);
        System.arraycopy(pos, 0, s.pos, 0, P);
        System.arraycopy(fin, 0, s.fin, 0, P);
        System.arraycopy(gagBy, 0, s.gagBy, 0, P);
        System.arraycopy(last, 0, s.last, 0, P);
        System.arraycopy(fwd, 0, s.fwd, 0, P);
        System.arraycopy(order, 0, s.order, 0, P);
        System.arraycopy(fired, 0, s.fired, 0, P);
        for (int i = 0; i < P; i++) System.arraycopy(cards[i], 0, s.cards[i], 0, 9);
        s.fire(CARD, h, 0, ch);
        s.pump();
        if (s.fin[h] == 0 && s.cnt(h) == 0) {
            s.refill(h);
            s.pump();
        }
        if (bot[h] == HARD) {
            int at = 0, done = 0;
            while (order[at] != h) at++;
            for (int i = 1; i < P && done < 2; i++) {
                int o = order[(at + i) % P];
                if (s.fin[o] > 0) continue;
                s.whole(o, enc(s.abil[o] == DOUBLE ? 4 : 2 + done, 15, s.fwdOk(o) ? 0 : 1, 1), true);
                s.played |= 1 << o;
                done++;
            }
        }
        return s.value(h);
    }

    // ---- the person's answer ----
    /** The person, seat h, is asked: ch is what is set to begin with (and what stands when the time runs out untouched). */
    private void ask(int k, int h, int ch) {
        asking = true;
        clock(k == CARD ? CARD_T : ASK_T);
        ntl = list(k, h, tl);
        nfl = fa = fti = fcard = 0;
        if (k == CARD) {
            fl[nfl++] = F_CARD;
            if (ntl > 0) {
                fl[nfl++] = F_OPT;
                fl[nfl++] = F_TARGET;
                fl[nfl++] = F_DIR;
            } else if (backOk(h) && fwdOk(h)) {
                fl[nfl++] = F_DIR;
            }
            if (mode == 1 && has(h, GATHER)) fl[nfl++] = F_OPT;
        } else if (k == ONE) {
            fl[nfl++] = F_DIR;
        } else if (k == HAND) {
            fl[nfl++] = F_CARD;
            fl[nfl++] = F_TARGET;
        } else {
            fl[nfl++] = F_TARGET;
            if (k == PUSH) fl[nfl++] = F_DIR;
            if (k == ERASE) fl[nfl++] = F_CARD;
        }
        fdir = ch >> 8 & 1;
        fopt = ch >> 9 & 1;
        for (int i = 0; i < ntl; i++) if (tl[i] == (ch >> 4 & 15)) fti = i;
        hand(k == ERASE ? tl[fti] : h);
        for (int i = 0; i < nhv; i++) if (hv[i] == (ch & 15)) fcard = i;
        sound(Sound.TOGGLE);
    }

    private void hand(int s) {
        nhv = 0;
        for (int v = 0; v < 9; v++) for (int c = 0; c < cards[s][v]; c++) hv[nhv++] = v;
        fcard = 0;
    }

    private void answer() {
        int k = qk[0], h = qh[0], a = qa[0], v = nhv > 0 ? hv[fcard] : 0, t = ntl > 0 ? tl[fti] : 15, ch;
        if (k != CARD) ch = enc(v, t, fdir, 0);
        else if (ntl > 0 && fopt == 1) ch = enc(v, t, fdir == 1 && pos[h] >= 1 ? 1 : 0, 1);
        else ch = enc(v, 15, ntl > 0 ? 0 : fdir, mode == 1 && has(h, GATHER) ? fopt : 0);
        asking = false;
        time = full = 0;
        drop();
        fire(k, h, a, ch);
        wait = SHOW_T;
    }

    void key(int code, int press) {
        if (bot[0] >= 0 || table.key(code)) return;
        boolean go = press == FIRE && code != '#' || code == '*';
        int step = code == '*' || code == '#' ? 0 : press == LEFT || press == UP ? -1 : press == RIGHT || press == DOWN ? 1 : 0;
        if (phase == P_MODE) {
            if (step != 0) mc = 1 - mc;
            if (go) {
                mode = mc;
                setup();
            }
        } else if (phase == P_PICK && pickAt < P && pickOrder[pickAt] == 0) {
            if (go) take(0, pc);
            else if (step != 0) do pc = (pc + step + COPY - 1) % COPY + 1; while (!free[pc]);
        } else if (phase == P_RUN && asking) {
            if (go) {
                answer();
            } else if (press == UP || press == DOWN) {
                if (step != 0) fa = (fa + step + nfl) % nfl;
            } else if (step != 0) {
                int f = fl[fa], k = qk[0];
                if (f == F_CARD) {
                    if (nhv > 0) fcard = (fcard + step + nhv) % nhv;
                } else if (f == F_TARGET) {
                    if (ntl > 0) {
                        fti = (fti + step + ntl) % ntl;
                        if (k == ERASE) hand(tl[fti]);
                    }
                } else if (f == F_DIR) {
                    if (k != CARD || ntl == 0 || pos[qh[0]] >= 1) fdir = 1 - fdir;
                } else {
                    fopt = 1 - fopt;
                }
            }
            if (step != 0) sound(Sound.MOVE);
        }
    }

    void tick() {
        if (phase == P_MODE) {
            if (timeUp()) {
                mode = mc;
                setup();
            }
        } else if (phase == P_PICK) {
            int s = pickOrder[pickAt];
            if (bot[s] < 0) {
                if (timeUp()) take(s, pc);
            } else if (--wait == 0) {
                take(s, botPick(s));
            }
        } else if (phase == P_RUN) {
            if (asking) {
                if (timeUp()) answer();
            } else if (wait > 0 && --wait == 0) {
                pump();
            }
        }
    }

    // ---- result ----
    String round() {
        return phase == P_RUN || phase == P_END ? Math.min(rounds + 1, CAP) + "바퀴" : null;
    }

    int place(int seat) {
        return placeOf(mode, rank[seat]);
    }

    String note(int seat) {
        return (fin[seat] > 0 ? fin[seat] + "번째" : pos[seat] + "칸") + " " + NAME[abil[seat]];
    }

    int score() {
        return 10 - place(0);
    }

    String scoreText(int v) {
        return (10 - v) + "등";
    }

    // ---- painting ----
    private static final int X0 = 5, CW = 23, RH = 30;

    private void piece(Graphics g, int s, int cx, int cy) {
        if (asking && ntl > 0 && tl[fti] == s || !asking && s == msgTarget) {
            g.setColor(Ui.ACCENT);
            g.fillRect(cx - 6, cy - 7, 13, 14);
        } else if (s == cur) {
            g.setColor(Ui.TRAIL_END);
            g.fillRect(cx - 6, cy - 7, 13, 14);
        }
        face(g, s, cx, cy, 4);
    }

    private void track(Graphics g, int bt) {
        int y0 = bt + 15, n = 0;
        g.setColor(Ui.SUB);
        g.drawString("출발", 6, bt + 1, TL);
        for (int i = 0; i < P; i++) if (fin[order[i]] == 0 && pos[order[i]] == 0) piece(g, order[i], 40 + 13 * n++, bt + 8);
        for (int i = 1; i <= TRACK; i++) {
            int x = X0 + (i - 1) % 10 * CW, y = y0 + (i - 1) / 10 * RH;
            g.setColor(Ui.LINE);
            g.fillRect(x, y, CW, RH);
            g.setColor(i % 5 == 0 ? Ui.RAISED : Ui.CARD);
            g.fillRect(x + 1, y + 1, CW - 2, RH - 2);
            n = 0;
            for (int k = 0; k < P; k++) {
                int s = order[k];
                if (fin[s] > 0 || pos[s] != i) continue;
                if (n < 4) piece(g, s, x + 6 + n % 2 * 11, y + 8 + n / 2 * 14);
                else piece(g, s, x + 11, y + 15);
                n++;
            }
        }
        g.setColor(GOOD);
        g.fillRect(X0 + 10 * CW, y0 + 2 * RH, 3, RH);
    }

    private void pickList(Graphics g, int bt) {
        int n = 0;
        boolean mine = pickAt < P && pickOrder[pickAt] == 0 && bot[0] < 0;
        for (int a = 1; a <= COPY; a++) {
            if (mode == 0 ? a > DOUBLE : a == ONE || a == SKIP || a == DOUBLE) continue;
            int x = 8 + n / 6 * 116, y = bt + 4 + n % 6 * 16, by = -1;
            n++;
            for (int s = 0; s < P; s++) if (abil[s] == a) by = s;
            if (mine && a == pc) Ui.pill(g, x - 2, y - 2, 110, 15, Ui.RAISED);
            if (by >= 0) face(g, by, x + 100, y + 5, 5);
            g.setColor(a == rest ? Ui.FAINT : by >= 0 ? Ui.SUB : Ui.TEXT);
            g.drawString(slot(a) + " " + NAME[a] + (a == rest ? " 쉬어요" : ""), x + 2, y, TL);
        }
    }

    /** The person's cards (while 지우기 is being answered: the cards of the seat it looks at), the one the keys are on framed. */
    private void tiles(Graphics g, int y) {
        int src = asking && qk[0] == ERASE && ntl > 0 ? tl[fti] : 0, i = 0, x = 12;
        for (int v = 0; v < 9; v++) {
            for (int c = 0; c < cards[src][v]; c++, i++, x += 18) {
                if (asking && i == fcard && shows(F_CARD)) {
                    g.setColor(fl[fa] == F_CARD ? Ui.ACCENT : Ui.SUB);
                    g.fillRect(x - 2, y - 2, 19, 17);
                }
                g.setColor(Ui.PAPER);
                g.fillRoundRect(x, y, 15, 13, 4, 4);
                g.setColor(Ui.INK);
                g.drawString("" + v, x + 8, y + 1, TC);
            }
        }
    }

    private boolean shows(int field) {
        for (int i = 0; i < nfl; i++) if (fl[i] == field) return true;
        return false;
    }

    /** One line of what is set, the thing the keys change now in the lit colour (with nothing but a card to set: what the person's ability does). */
    private void fields(Graphics g, int y) {
        int k = qk[0], x = 12;
        boolean pull = k == CARD && ntl > 0;
        for (int i = 0; i < nfl; i++) {
            int f = fl[i];
            String s = null;
            if (f == F_TARGET) s = seat(tl[fti]);
            else if (f == F_OPT) s = pull && i == 1 ? (fopt == 1 ? "쉬고 끌기" : "카드 내기") : fopt == 1 ? "불러 모으기" : "안 부르기";
            else if (f == F_DIR) s = pull ? (fdir == 1 ? "내 뒤로" : "내 앞으로") : fdir == 1 ? "뒤로" : "앞으로";
            if (s == null) continue;
            g.setColor(i == fa ? Ui.ACCENT : Ui.TEXT);
            g.drawString(s, x, y, TL);
            x += Font.getDefaultFont().stringWidth(s) + 12;
        }
        if (x == 12 && act[0] > 0) {
            g.setColor(Ui.SUB);
            g.drawString(HINT[act[0]], x, y, TL);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0;
        int bt = Table.boardTop(top), my = Table.mineTop(bottom);
        String line = null, hint = null;
        table.paint(g, top);
        if (phase == P_MODE) {
            for (int m = 0; m < 2; m++) {
                int x = 6 + m * 116;
                Ui.panel(g, x, bt + 6, 112, 64);
                if (m == mc) {
                    g.setColor(Ui.ACCENT);
                    frame(g, x - 1, bt + 5, 114, 66, 2);
                }
                g.setColor(Ui.TEXT);
                Arcade.bold(g, MODES[m], x + 56, bt + 14, TC);
                g.setColor(Ui.SUB);
                g.drawString(m == 0 ? "1등과 꼴찌가 져요" : "5등과 6등이 이겨요", x + 56, bt + 32, TC);
                g.drawString(m == 0 ? "2등과 9등이 높아요" : "여섯이 들면 끝나요", x + 56, bt + 46, TC);
            }
            line = "어떻게 달릴지 골라요";
            hint = "4 6 고르기  5 정하기";
        } else if (phase == P_PICK) {
            pickList(g, bt);
            boolean mine = me && pickAt < P && pickOrder[pickAt] == 0;
            line = pickAt < P ? who(pickOrder[pickAt]) + " 능력을 골라요" : null;
            hint = mine ? "2 8 고르기  5 정하기" : null;
        } else {
            track(g, bt);
            line = asking ? null : msg;
            hint = asking ? (nfl > 1 ? "4 6 바꾸기  2 8 다음 것  5 정하기" : "4 6 바꾸기  5 정하기") : busy ? who(qh[0]) + " 생각하고 있어요" : cur >= 0 && phase == P_RUN ? who(cur) + " 낼 차례예요" : null;
        }
        if (line != null) {
            g.setColor(Ui.TEXT);
            g.drawString(line, w / 2, my - lineH - 1, TC);
        }
        // what is the person's: its ability, its cards, what is being set, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 16, my + 9, 6);
        int a = phase == P_PICK && pickAt < P && pickOrder[pickAt] == 0 && me ? pc : act[0];
        g.setColor(Ui.TEXT);
        Arcade.bold(g, asking ? ASK[qk[0]] : a > 0 ? slot(a) + " " + NAME[a] : "가운데 등수 달리기", 28, my + 3, TL);
        if (phase >= P_RUN) {
            g.setColor(Ui.SUB);
            g.drawString(fin[0] > 0 ? fin[0] + "번째" : pos[0] + "칸", w - 12, my + 3, TR);
        }
        if (phase >= P_RUN) tiles(g, my + 17);
        if (asking) {
            fields(g, my + 32);
        } else if (a > 0 && phase != P_MODE) {
            g.setColor(Ui.SUB);
            g.drawString(HINT[a], 12, phase == P_PICK ? my + 18 : my + 32, TL);
        }
        if (hint != null) {
            g.setColor(asking || phase != P_RUN ? Ui.ACCENT : Ui.SUB);
            g.drawString(hint, w / 2, my + 44, TC);
        }
        table.paintOver(g, this, top, bottom, pos, "칸");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "서른 칸 길을 열 명이 달려요", "차례마다 카드 한 장을 내고", "그 수만큼 앞으로 가요", "먼저 들어온 1등과 꼴찌는 져요", "2등과 9등이 가장 높고", "나머지는 들어온 순서예요"},
            {"카드와 능력", "카드는 1 2 3 4 넉 장이에요", "다 쓰면 다시 받아요", "저마다 능력이 하나씩 있어요", "능력의 번호 순서로 움직여요", "능력은 뽑힌 순서대로 골라요", "판마다 능력 하나는 쉬어요"},
            {"능력 1 ~ 6", "1 끌기: 쉬고 한 명을 끌어와요", "2 되감기: 뒤로 가면 카드를 채워 줘요", "3 밀기: 같은 칸의 말을 밀어요", "4 지우기: 남의 카드를 한 장만 남겨요", "5 함께: 마지막 카드에 한 명을 데려가요",
                "6 모으기: 한 칸 앞의 말을 불러요"},
            {"능력 7 ~ 11", "7 하나: 남이 1 을 쓰면 한 칸 가요", "8 거울: 옮겨지면 남을 반대로 보내요", "9 건너뛰기: 말 있는 칸은 안 세요", "10 입막음: 한 명의 능력을 막아요", "11 두 배: 두 장만 앞으로 가요",
                "들어온 말은 능력이 사라져요"},
            {"다섯째 여섯째", "다른 방식도 고를 수 있어요", "5등과 6등이 이겨요", "여섯이 들어오면 끝나요", "하나, 건너뛰기, 두 배가 빠지고", "건네기와 따라 하기가 들어와요", "모으기는 쓸지 말지 골라요"},
            {"키와 시간", "4 6 으로 카드나 대상을 골라요", "2 8 은 고를 것을 바꿔요", "5 나 * 로 정해요", "# 은 등수판이에요", "카드는 20초, 능력은 10초예요", "시간이 다 되면 알아서 정해요"},
        };
    }

    /** A stretch of track: three pieces, the person in the middle, and the line at the end. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        for (int i = 0; i < 8; i++) {
            g.setColor(Ui.LINE);
            g.fillRect(cx - 92 + i * CW, y, CW, RH);
            g.setColor(Ui.CARD);
            g.fillRect(cx - 91 + i * CW, y + 1, CW - 2, RH - 2);
        }
        face(g, 2, cx - 92 + CW + 11, y + 15, 4);
        face(g, 0, cx - 92 + 4 * CW + 11, y + 15, 4);
        face(g, 4, cx - 92 + 6 * CW + 11, y + 15, 4);
        g.setColor(GOOD);
        g.fillRect(cx - 92 + 8 * CW, y, 3, RH);
        return RH + 4;
    }
}
