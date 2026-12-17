/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 떠넘기기 경매 (G46), the person and five bots on the shared table of many (Table.java). Penalty cubes -3 ~ -35
 * (thirty-three of them); one is put away unseen and the other thirty-two come out one at a time. Whoever's turn
 * it is takes the cube with the chips lying on it, or lays one of its nine chips on it and passes it on. A seat
 * without chips has to take. The taker is the first to face the next cube. At the end a seat's score is its cubes
 * plus a point a chip, and of numbers that run on (-5 -6) only the one nearest 0 counts; nearest 0 wins.
 *
 * Only the person's own chips are shown as a number (the others' could be counted from what everyone saw, and the
 * bots do count them, but the table does not do it for anyone). The cube put away is in {@link #hidden} and
 * nothing reads it until the round is over: not a bot, not the painting (../../test/PassAuctionCheck holds that).
 *
 * 숨긴 큐브 둘 is the variant, offered on a first screen when the table is 어려움: two cubes are put away. One
 * stays away. After the seventeenth cube is taken everyone writes a number of chips in secret, and whoever wrote
 * most (level: the seat nearest in turn) alone looks at the other one and says whether it goes back into what is
 * left of the pile or stays out. How that look is sold is decided here: 세부기획 문서의 G46 절 leaves it open. Here only the one
 * who looks pays what it wrote, those chips leave the round ({@link #spent}), and nobody looks if all wrote 0.
 *
 * The bots: what a cube costs a seat is the change of its score (a cube that runs on from its own costs nothing,
 * one that joins two runs pays), and it takes once the chips on the cube are a share of that cost, a smaller
 * share the fewer chips it has left. 쉬움 only keeps the rules: it takes one time in four. 어려움 also takes a
 * cube that another seat could run on from sooner, to cut that run, and lets a cube that is free for itself alone
 * go round once more for the chips while nobody is about to be forced to take it.
 */

import javax.microedition.lcdui.Graphics;

final class PassAuction extends Game {
    static final int P = 6, CHIPS = 9, LOW = 3, HIGH = 35, CUBES = HIGH - LOW + 1, BID_AFTER = 17;
    static final int P_MODE = 0, P_TURN = 1, P_GOT = 2, P_BID = 3, P_LOOK = 4, P_END = 5;
    static final int MODE_T = 100, TURN_T = 150, BOT_T = 5, FORCED_T = 10, GOT_T = 8, BID_T = 150, LOOK_T = 100, TOLD_T = 20;
    private static final String[] MODES = {"기본", "숨긴 큐브 둘"}, LOOKS = {"빼 두기", "다시 넣기"};
    private static final int[] MARK = {3, 10, 20, 30, 35};
    private static final String[] MARKS = {"-3", "-10", "-20", "-30", "-35"};

    final Table table = new Table(P);
    /** The variant for a round without a person (a check sets it; begin() leaves it): 1 = 숨긴 큐브 둘. */
    int preset;
    boolean variant;
    /** The cubes still to come are pile[at .. npile), as what they take off a score (3 ~ 35). */
    final int[] pile = new int[CUBES];
    int npile, at;
    /** Who holds each cube, by what it takes off (-1 = nobody yet). One spare cell at each end, never owned. */
    final int[] owner = new int[HIGH + 2];
    /** Per seat: chips, cubes taken, the cubes' score, what it wrote for the look. */
    final int[] chips = new int[P], got = new int[P], pts = new int[P], wrote = new int[P];
    /** The cube put away for good, and the variant's second one (0 = none). Read by nothing before the end but the one who bought the look. */
    int hidden, hidden2;
    /** The cube out now (0 = none) and the chips on it; the last one taken and by whom; who looked at hidden2 (-1 = nobody). */
    int cube, pot, last, lastBy, saw;
    int turn, taken, spent, phase, wait, cur;
    boolean bidDone, putIn;

    int id() {
        return 46;
    }

    int tags() {
        return tags(AUCTION, 0, BUNDLE2);
    }

    String name() {
        return "떠넘기기 경매";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        Ui.block(g, cx - 10, cy - 9, 15, 14, Ui.KIND[AUCTION - 1], Ui.KIND_LIP[AUCTION - 1]);
        g.setColor(Ui.INK);
        g.fillRect(cx - 7, cy - 3, 9, 2);
        Pieces.chip(g, cx + 6, cy + 5, 4, Ui.ACCENT);
    }

    void begin() {
        table.clear();
        for (int s = 0; s < P; s++) {
            chips[s] = CHIPS;
            got[s] = pts[s] = wrote[s] = 0;
            table.say(s, "0");
        }
        for (int v = 0; v < owner.length; v++) owner[v] = -1;
        cube = pot = last = taken = spent = wait = cur = npile = at = hidden = hidden2 = 0;
        lastBy = saw = -1;
        bidDone = putIn = false;
        variant = preset == 1;
        turn = rnd.nextInt(1000) % P;
        if (bot[0] < 0 && level() == HARD) {
            phase = P_MODE;
            clock(MODE_T);
        } else {
            deal();
        }
    }

    /** The cubes are shuffled: the last is put away (in the variant the last two), the rest is the pile. */
    private void deal() {
        int[] all = new int[CUBES];
        for (int i = 0; i < CUBES; i++) all[i] = LOW + i;
        for (int i = CUBES - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = all[i];
            all[i] = all[j];
            all[j] = t;
        }
        npile = CUBES - 1;
        hidden = all[npile];
        if (variant) hidden2 = all[--npile];
        System.arraycopy(all, 0, pile, 0, npile);
        next();
    }

    // ---- the rules ----
    /** A seat's score: its cubes, of each run only the one nearest 0, and a point a chip. */
    static int score(int[] owner, int seat, int chips) {
        int sum = chips;
        for (int v = LOW; v <= HIGH; v++) if (owner[v] == seat && owner[v - 1] != seat) sum -= v;
        return sum;
    }

    /** What taking cube {@code c} does to a seat's score: nothing if it runs on from a nearer one, and the next one down stops counting. */
    static int gain(int[] owner, int seat, int c) {
        return (owner[c - 1] == seat ? 0 : -c) + (owner[c + 1] == seat ? c + 1 : 0);
    }

    /** Who looks at the second hidden cube: whoever wrote most, of those level the first from seat {@code from} on. -1 if all wrote 0. */
    static int winner(int[] wrote, int from) {
        int w = -1;
        for (int i = 0; i < P; i++) {
            int s = (from + i) % P;
            if (wrote[s] > 0 && (w < 0 || wrote[s] > wrote[w])) w = s;
        }
        return w;
    }

    int total(int seat) {
        return score(owner, seat, chips[seat]);
    }

    /** The next cube comes out for seat {@link #turn} (or, in the variant, the look is sold first; or the round is over). */
    private void next() {
        phase = P_TURN;
        if (variant && !bidDone && taken == BID_AFTER) {
            bid();
        } else if (at == npile) {
            phase = P_END;
            table.lit(-1);
            over = true;
        } else {
            cube = pile[at++];
            pot = 0;
            arm();
        }
    }

    /** Seat {@link #turn} is to take or pass: the person gets a clock, a bot a beat, and the person without chips a beat too before it takes. */
    private void arm() {
        table.lit(turn);
        time = full = wait = 0;
        if (bot[turn] < 0 && chips[turn] > 0) clock(TURN_T);
        else wait = bot[turn] < 0 ? FORCED_T : BOT_T;
    }

    /** Seat {@link #turn} takes the cube, or passes it on with a chip. Without a chip there is only taking. */
    void act(boolean take) {
        int s = turn;
        if (!take && chips[s] > 0) {
            chips[s]--;
            pot++;
            turn = (s + 1) % P;
            sound(Sound.MOVE);
            arm();
            return;
        }
        owner[cube] = s;
        chips[s] += pot;
        got[s]++;
        taken++;
        pts[s] = score(owner, s, 0);
        table.say(s, "" + pts[s]);
        table.rumour(who(s) + " -" + cube + " 큐브를 가져갔어요" + (pot > 0 ? " 칩 " + pot + "개" : ""));
        last = cube;
        lastBy = s;
        cube = pot = 0;
        rest(GOT_T);
        sound(s == 0 ? Sound.BAD : Sound.TOGGLE);
    }

    /** A beat in which what just happened is read, then the next cube. */
    private void rest(int ticks) {
        phase = P_GOT;
        time = full = 0;
        wait = ticks;
    }

    // ---- the bots ----
    private boolean runs(int s, int c) {
        return owner[c - 1] == s || owner[c + 1] == s;
    }

    /** Whether bot {@code s} takes the cube. It reads the cubes on the table, the chips on this one and the chips each seat has (all of it seen by everyone). */
    boolean wants(int s) {
        if (chips[s] == 0) return true;
        if (bot[s] == EASY) return rnd.nextInt(4) == 0;
        int need = -gain(owner, s, cube), share = 20 + 4 * chips[s];
        if (bot[s] == HARD) {
            boolean theirs = false, forced = false;
            for (int o = 0; o < P; o++) {
                if (o == s) continue;
                theirs |= runs(o, cube);
                forced |= chips[o] == 0;
            }
            // free for this seat alone and nobody near taking it: once more round the table, for the chips
            if (need <= 0 && !theirs && !forced && chips[s] >= 2 && (pot + P) * 100 < cube * 30) return false;
            if (theirs && !runs(s, cube)) share = share * 2 / 3; // someone else's run: cut it sooner
        }
        return need <= 0 || pot * 100 >= need * share;
    }

    /** What bot {@code s} writes for the look at the second hidden cube. */
    private int offer(int s) {
        if (bot[s] == EASY) return Math.min(chips[s], rnd.nextInt(3));
        if (bot[s] == NORMAL) return chips[s] >= 6 ? 1 : 0;
        return chips[s] >= 4 ? 2 : chips[s] >= 2 ? 1 : 0;
    }

    // ---- the variant: the look at the second hidden cube ----
    private void bid() {
        for (int s = 0; s < P; s++) wrote[s] = bot[s] < 0 ? 0 : offer(s);
        if (bot[0] >= 0) {
            sell();
            return;
        }
        for (int s = 1; s < P; s++) table.seal(s, true);
        table.lit(-1);
        phase = P_BID;
        cur = 0;
        clock(BID_T);
    }

    /** Everyone has written: the one who wrote most pays that and looks. */
    void sell() {
        if (bot[0] < 0) wrote[0] = cur;
        for (int s = 0; s < P; s++) table.seal(s, false);
        bidDone = true;
        saw = winner(wrote, turn);
        if (saw < 0) {
            table.rumour("아무도 칩을 쓰지 않았어요");
            rest(TOLD_T);
            return;
        }
        chips[saw] -= wrote[saw];
        spent += wrote[saw];
        table.rumour(who(saw) + " 칩 " + wrote[saw] + "개를 내고 숨긴 큐브를 봤어요");
        if (bot[saw] < 0) {
            phase = P_LOOK;
            cur = 0;
            clock(LOOK_T);
        } else { // a bot puts back a cube that runs on from its own; 쉬움 tosses a coin
            settle(bot[saw] == EASY ? rnd.nextInt(1000) % 2 == 1 : runs(saw, hidden2));
        }
    }

    /** The one who looked puts the cube somewhere into what is left of the pile, or leaves it out. */
    void settle(boolean back) {
        if (back) {
            int k = at + rnd.nextInt(npile - at + 1);
            System.arraycopy(pile, k, pile, k + 1, npile - k);
            pile[k] = hidden2;
            npile++;
            putIn = true;
        }
        table.rumour(who(saw) + (back ? " 그 큐브를 다시 넣었어요" : " 그 큐브를 빼 두었어요"));
        rest(TOLD_T);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (code == '#' && table.scores) code = '*'; // the board says # shuts it: so it does, and that # is not the game's
        if (code == '*' && !table.all) {
            table.scores = !table.scores;
            return;
        }
        if (code != '#' && table.key(code) || table.scores || table.all) return;
        if (phase == P_MODE || phase == P_LOOK) {
            if (act == LEFT || act == RIGHT) {
                cur = 1 - cur;
                sound(Sound.MOVE);
            } else if (act == FIRE && phase == P_MODE) {
                variant = cur == 1;
                deal();
            } else if (act == FIRE) {
                settle(cur == 1);
            }
        } else if (phase == P_TURN && turn == 0 && wait == 0) {
            if (act == FIRE) act(true);
            else if (code == '#') act(false);
        } else if (phase == P_BID) {
            if (act == UP) cur = Math.min(chips[0], cur + 1);
            else if (act == DOWN) cur = Math.max(0, cur - 1);
            else if (act == FIRE) sell();
        }
    }

    void tick() {
        if (phase == P_MODE) {
            if (timeUp()) deal(); // out of time: the plain round
        } else if (phase == P_TURN) {
            if (wait > 0) {
                if (--wait == 0) act(bot[turn] < 0 || wants(turn));
            } else if (timeUp()) {
                act(false); // out of time: passed on
            }
        } else if (phase == P_GOT) {
            if (--wait == 0) next();
        } else if (phase == P_BID) {
            if (timeUp()) {
                cur = 0;
                sell();
            }
        } else if (phase == P_LOOK && timeUp()) {
            settle(false);
        }
    }

    String round() {
        return phase == P_MODE ? null : Math.min(taken + 1, npile) + "/" + npile;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (total(s) > total(seat)) p++;
        return p;
    }

    String note(int seat) {
        return total(seat) + "점 (칩 " + chips[seat] + "개)";
    }

    int score() {
        return total(0);
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    private static void cubeBlock(Graphics g, int x, int y, int value, int lineH) {
        Ui.block(g, x, y, 50, 32, Ui.KIND[AUCTION - 1], Ui.KIND_LIP[AUCTION - 1]);
        g.setColor(Ui.INK);
        Arcade.large(g, "-" + value, x + 25, y + (32 - lineH) / 2, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean mine = phase == P_TURN && turn == 0 && bot[0] < 0;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        Ui.panel(g, 4, y, w - 8, 46);
        if (phase == P_MODE) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "어떤 판으로 할까요", w / 2, y + 3, TC);
            for (int i = 0; i < 2; i++) Ui.button(g, 10 + i * 112, y + 19, 108, lineH, MODES[i], i == cur);
        } else if (phase == P_END) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "끝까지 숨긴 큐브는 -" + hidden, w / 2, y + (variant ? 8 : 16), TC);
            if (variant) {
                g.setColor(Ui.SUB);
                g.drawString((putIn ? "다시 넣은 큐브는 -" : "빼 둔 큐브는 -") + hidden2, w / 2, y + 25, TC);
            }
        } else if (phase == P_BID || phase == P_LOOK) {
            if (phase == P_LOOK) cubeBlock(g, 12, y + 5, hidden2, lineH);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, phase == P_LOOK ? "나만 보는 큐브예요" : "숨긴 큐브를 볼 사람을 정해요", phase == P_LOOK ? 72 : 14, y + 8, TL);
            g.setColor(Ui.SUB);
            g.drawString(phase == P_LOOK ? "넣을지 뺄지 정해요" : "칩을 가장 많이 쓴 사람만 봐요", phase == P_LOOK ? 72 : 14, y + 25, TL);
        } else {
            boolean out = cube > 0;
            if (out || last > 0) cubeBlock(g, 12, y + 5, out ? cube : last, lineH);
            g.setColor(Ui.TEXT);
            if (out) Arcade.bold(g, "쌓인 칩 " + pot + "개", 72, y + 8, TL);
            else if (last > 0) Arcade.bold(g, who(lastBy) + " 가져갔어요", 72, y + 8, TL);
            else Arcade.bold(g, "숨긴 큐브 소식이에요", 14, y + 8, TL);
            g.setColor(mine ? Ui.ACCENT : Ui.SUB);
            g.drawString(!out ? "다음 큐브가 나와요" : mine ? "내 차례예요" : seat(turn) + " 차례예요", out || last > 0 ? 72 : 14, y + 25, TL);
            g.setColor(Ui.SUB);
            g.drawString("남은 " + (npile - at) + "개", w - 12, y + 8, TR);
        }
        // every cube there is, nearest 0 on the left: a taken one in its owner's fur (the person's in the lit colour), so a run shows as neighbours
        int ly = y + 50;
        for (int v = LOW; v <= HIGH; v++) {
            int o = owner[v];
            g.setColor(v == cube ? Ui.PAPER : o < 0 ? Ui.RAISED : o == 0 ? Ui.ACCENT : Ui.FUR[o - 1]);
            g.fillRect(5 + (v - LOW) * 7, v == cube ? ly - 2 : ly, 6, v == cube ? 14 : 10);
        }
        g.setColor(Ui.SUB);
        for (int i = 0; i < MARK.length; i++) {
            int x = 8 + (MARK[i] - LOW) * 7;
            g.drawString(MARKS[i], i == 0 ? 5 : i == MARK.length - 1 ? w - 5 : x, ly + 12, i == 0 ? TL : i == MARK.length - 1 ? TR : TC);
        }
        table.paintRumours(g, ly + 27, lineH);
        // what is the person's: its chips (nobody else's are shown), its score, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 칩 " + chips[0] + "개", 30, my + 6, TL);
        g.drawString("점수 " + total(0), w - 12, my + 6, TR);
        String s;
        int color = Ui.SUB;
        if (phase == P_LOOK) {
            for (int i = 0; i < 2; i++) Ui.button(g, 10 + i * 112, my + 23, 108, lineH, LOOKS[i], i == cur);
            table.paintOver(g, this, top, bottom, pts, "점");
            return;
        }
        g.setColor(Ui.SUB);
        g.drawString(saw == 0 ? "내가 본 큐브 -" + hidden2 + (putIn ? " 다시 넣었어요" : " 빼 두었어요") : "큐브 " + got[0] + "개를 가져갔어요", 12, my + 23, TL);
        if (phase == P_MODE) {
            s = "4 6 고르기  5 정하기";
            color = Ui.ACCENT;
        } else if (phase == P_BID) {
            s = "쓸 칩 " + cur + "개  2 8 고르기  5 정하기";
            color = Ui.ACCENT;
        } else if (mine && wait == 0) {
            s = "5 가져가기  # 넘기기  * 점수";
            color = Ui.ACCENT;
        } else if (mine) {
            s = "칩이 없어서 가져가야 해요";
            color = BAD;
        } else if (phase == P_END) {
            s = "모든 큐브가 나왔어요";
        } else {
            s = "* 점수  0 지난 일";
        }
        g.setColor(color);
        g.drawString(s, w / 2, my + 41, TC);
        table.paintOver(g, this, top, bottom, pts, "점");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "벌점 큐브가 하나씩 나와요", "-3 부터 -35 까지 있어요", "차례가 오면 큐브를 가져가거나", "칩 하나를 올리고 넘겨요", "가져가면 쌓인 칩도 내 것이에요", "칩이 없으면 가져가야 해요"},
            {"점수", "큐브 합에 남은 칩 수를 더해요", "이어진 수는 0 에 가장 가까운", "하나만 세요", "0 에 가장 가까운 사람이 이겨요"},
            {"숨긴 큐브", "큐브 하나는 처음부터 빠져 있어요", "무엇이 빠졌는지는", "판이 끝나야 알 수 있어요", "이어 가려던 수가", "끝내 안 나올 수도 있어요", "친구들의 칩 수도 보이지 않아요"},
            {"숨긴 큐브 둘", "어려움에서 고를 수 있어요", "큐브 둘을 숨겨요", "열일곱째 큐브 뒤에", "모두 칩을 몰래 써요", "가장 많이 쓴 사람만 하나를 보고", "넣을지 뺄지 정해요"},
            {"키와 시간", "5 가져가기, # 넘기기", "* 점수판, 0 지난 일", "내 차례는 15초예요", "시간이 다 되면 넘겨요", "가져간 사람부터", "다음 큐브를 시작해요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        int[] v = {5, 6, 10};
        for (int i = 0; i < 3; i++) {
            int x = cx - 100 + i * 30 + (i == 2 ? 8 : 0);
            boolean counts = i != 1;
            Ui.pill(g, x, y + 4, 29, 22, counts ? Ui.KIND[AUCTION - 1] : Ui.RAISED);
            g.setColor(counts ? Ui.INK : Ui.SUB);
            g.drawString("-" + v[i], x + 14, y + 9, TC);
        }
        for (int i = 0; i < 3; i++) Pieces.chip(g, cx + 14 + i * 12, y + 15, 4, Ui.ACCENT);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "= -12점", cx + 72, y + 9, TC);
        return 32;
    }
}
