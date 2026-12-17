/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 주머니 캐기 (G49), the person and eight bots in three teams of three (seats 0 1 2, 3 4 5, 6 7 8). A bag holds 49
 * pouches: 14 gold (3 points), 14 silver (2), 14 bronze (1), 5 duds and 2 glow stones (one doubles what the dig
 * got, both make it four times). Three rounds, each team digs once a round. For a dig the six who do not dig
 * each write in secret the points they want, 1 ~ 50; then the three diggers take turns: draw up to five pouches,
 * or say 그만 before drawing, which ends the dig for the team. The third dud ends it as a failure.
 *
 * The reckoning (settle): what was dug reaches the sum of the six = the six get what they wrote and the three
 * split the rest; three duds = the three get nothing and the six what they wrote; it falls short = the six get
 * nothing and the three split what was dug. A split is the whole part, the rest is dropped. And always: whoever
 * wrote the most loses that much, and it goes to whoever wrote the least (several wrote the most: each loses its
 * own; several wrote the least: they split it evenly, the rest dropped; all six the same: nothing moves). Then
 * the pouches go back in the bag. Most points after nine digs wins.
 *
 * What is hidden: the six's numbers until they are opened, seat by seat, after the dig. A pouch is drawn from
 * what the bag holds at the moment it comes out, so there is no order to peek at. A digging bot reads what has
 * come out, the scores and the numbers of the digs before (guess()), never this dig's numbers; a writing bot
 * reads the digs before. 쉬움 draws and stops at random and writes 1 ~ 12. 보통 stops at two duds or twenty points
 * and writes just under the largest number of the dig before. 어려움 weighs the chance that the next pouch is the
 * third dud against what the three would share, stops just under the sum it expects when going well past it
 * would bring less, and writes the smallest number: the one who wrote the least is handed the largest number
 * whole, and that outweighs anything a larger number of one's own brings (../../test/PouchDigCheck has the
 * numbers). Every bot stops once TIRED pouches are out.
 *
 * Keys: digging 2 8 how many, 5 draw, # 그만; writing the number keys (5 is a number there), # or the left soft
 * key hands in, * erases. * is the score board and 0 what was said, except while writing.
 */

import javax.microedition.lcdui.Graphics;

final class PouchDig extends Game {
    static final int P = 9, TEAM = 3, ROUNDS = 3, DIGS = TEAM * ROUNDS;
    static final int GOLD = 0, SILVER = 1, BRONZE = 2, DUD = 3, GLOW = 4, POUCHES = 49, FAIL = 3;
    static final int[] COUNT = {14, 14, 14, 5, 2}, WORTH = {3, 2, 1, 0, 0};
    static final int P_DEAL = 0, P_WRITE = 1, P_DIG = 2, P_OUT = 3, P_OPEN = 4, P_SHOW = 5, P_END = 6;
    static final int WRITE_T = 200, DIG_T = 150, BOT_T = 6, OUT_T = 3, SHOW_T = 40;
    /** The most pouches a turn draws, the largest number one may write, when a bot has had enough, a bot's first guess at the six's sum, what a dig that goes on brings. */
    static final int MOST = 5, TOP = 50, TIRED = 24, GUESS = 18, FULL = 26;

    final Table table = new Table(P);
    /** Per seat: the points so far, what it wrote for this dig (the six), what this dig gave it. */
    final int[] total = new int[P], want = new int[P], gain = new int[P];
    /** The bag by kind, and what has come out of it this dig, in order. */
    final int[] left = new int[COUNT.length], out = new int[POUCHES];
    /** The digs so far, public once reckoned: what was dug, the six's sum, their largest and smallest number, whether it failed. */
    final int[] hDug = new int[DIGS], hSum = new int[DIGS], hMost = new int[DIGS], hLeast = new int[DIGS];
    final boolean[] hFailed = new boolean[DIGS];
    int phase, dig, team, turn, seat, count, typed, pending, wait, job;
    int nout, metal, duds, glows;
    boolean failed;

    int id() {
        return 49;
    }

    int tags() {
        return tags(SENSE, 0, BUNDLE2);
    }

    String name() {
        return "주머니 캐기";
    }

    int seats() {
        return P;
    }

    /** What came out of a pouch, within 5 px of (cx, cy): a disc with as many pips as its points, a barred disc for a dud, a diamond for a glow stone. */
    static void pouch(Graphics g, int kind, int cx, int cy) {
        if (kind == GLOW) {
            g.setColor(Ui.KIND[CALC - 1]);
            g.fillTriangle(cx - 5, cy, cx + 5, cy, cx, cy - 5);
            g.fillTriangle(cx - 5, cy, cx + 5, cy, cx, cy + 5);
            return;
        }
        g.setColor(kind == GOLD ? Ui.ACCENT : kind == SILVER ? Ui.PAPER_DIM : kind == BRONZE ? Ui.WOOD : Ui.LINE);
        g.fillArc(cx - 5, cy - 5, 11, 11, 0, 360);
        if (kind == DUD) {
            g.setColor(Ui.BAD);
            g.fillRect(cx - 4, cy - 1, 9, 2);
            return;
        }
        g.setColor(Ui.INK);
        for (int i = 0; i < WORTH[kind]; i++) g.fillRect(cx - 2 * WORTH[kind] + 1 + 4 * i, cy - 1, 2, 2);
    }

    void icon(Graphics g, int cx, int cy) {
        g.setColor(Ui.WOOD);
        g.fillArc(cx - 10, cy - 5, 17, 15, 0, 360);
        g.fillTriangle(cx - 7, cy - 10, cx + 3, cy - 10, cx - 2, cy - 2);
        g.setColor(Ui.INK);
        g.fillRect(cx - 5, cy - 6, 7, 2);
        pouch(g, GOLD, cx + 6, cy + 5);
    }

    void begin() {
        table.clear();
        for (int s = 0; s < P; s++) total[s] = 0;
        for (int d = 0; d < DIGS; d++) {
            hDug[d] = hSum[d] = hMost[d] = hLeast[d] = 0;
            hFailed[d] = false;
        }
        for (int i = 0; i < POUCHES; i++) out[i] = 0;
        System.arraycopy(COUNT, 0, left, 0, COUNT.length);
        dig = 0;
        startDig();
    }

    private void startDig() {
        team = dig % TEAM;
        for (int s = 0; s < P; s++) {
            want[s] = gain[s] = 0;
            table.seal(s, false);
            table.say(s, total[s] + "점");
        }
        nout = metal = duds = glows = turn = typed = pending = wait = job = 0;
        count = 1;
        failed = false;
        seat = -1;
        table.lit(-1);
        phase = P_DEAL;
        busy = true;
    }

    /** The bots' job before a dig: each of the six that is a bot writes its number. */
    boolean think() {
        while (job < P && (job / TEAM == team || bot[job] < 0)) job++;
        if (job < P) {
            want[job] = write(job);
            table.seal(job, true);
            job++;
            return false;
        }
        if (bot[0] < 0 && team != 0) {
            table.scores = table.all = false; // the number keys are numbers now
            phase = P_WRITE;
            clock(WRITE_T);
        } else {
            startTurn();
        }
        return true;
    }

    // ---- the rules ----
    int left() {
        return POUCHES - nout;
    }

    /** What the dig has got so far: the metal, doubled by each glow stone. */
    int dug() {
        return metal << glows;
    }

    /** The sum of what the six wrote for this dig. */
    int asked() {
        int sum = 0;
        for (int s = 0; s < P; s++) if (s / TEAM != team) sum += want[s];
        return sum;
    }

    /**
     * The reckoning of one dig into gain[], a number per seat. want[] is what each of the six wrote; what stands there
     * for the three of {@code team} is not read.
     */
    static void settle(int dug, boolean failed, int[] want, int team, int[] gain) {
        int sum = 0, most = 0, least = TOP + 1, nLeast = 0, docked = 0;
        for (int s = 0; s < P; s++) {
            if (s / TEAM == team) continue;
            sum += want[s];
            most = Math.max(most, want[s]);
            least = Math.min(least, want[s]);
        }
        boolean paid = failed || dug >= sum;
        int each = failed ? 0 : (paid ? dug - sum : dug) / TEAM;
        for (int s = 0; s < P; s++) gain[s] = s / TEAM == team ? each : paid ? want[s] : 0;
        if (most == least) return; // all six wrote the same: nobody wrote the most
        for (int s = 0; s < P; s++) {
            if (s / TEAM == team) continue;
            if (want[s] == most) {
                gain[s] -= most;
                docked += most;
            }
            if (want[s] == least) nLeast++;
        }
        for (int s = 0; s < P; s++) if (s / TEAM != team && want[s] == least) gain[s] += docked / nLeast;
    }

    private void startTurn() {
        seat = team * TEAM + (dig / TEAM + turn) % TEAM; // who begins moves on a seat every round
        table.lit(seat);
        phase = P_DIG;
        count = 1;
        time = full = 0;
        if (bot[seat] < 0) clock(DIG_T);
        else wait = BOT_T;
    }

    private void handIn() {
        want[0] = Math.max(1, typed);
        table.seal(0, true);
        sound(Sound.MOVE);
        startTurn();
    }

    private void draw(int k) {
        pending = Math.min(k, left());
        phase = P_OUT;
        wait = OUT_T;
        time = full = 0;
    }

    /** One pouch out of the bag: any of those still in it, as likely as any other. */
    private void pull() {
        int r = rnd.nextInt(left()), k = 0;
        while (r >= left[k]) r -= left[k++];
        left[k]--;
        out[nout++] = k;
        if (k == DUD) failed = ++duds == FAIL;
        else if (k == GLOW) glows++;
        else metal += WORTH[k];
        sound(k == DUD ? Sound.BAD : Sound.MOVE);
    }

    private void stop() {
        table.rumour(who(seat) + " 그만을 외쳤어요");
        endDig();
    }

    private void endDig() {
        table.lit(-1);
        time = full = 0;
        phase = P_OPEN;
        table.open();
    }

    private void close() {
        int sum = asked(), most = 0, least = TOP + 1;
        for (int s = 0; s < P; s++) {
            if (s / TEAM == team) continue;
            most = Math.max(most, want[s]);
            least = Math.min(least, want[s]);
        }
        settle(dug(), failed, want, team, gain);
        hDug[dig] = dug();
        hSum[dig] = sum;
        hMost[dig] = most;
        hLeast[dig] = least;
        hFailed[dig] = failed;
        for (int s = 0; s < P; s++) {
            total[s] += gain[s];
            table.say(s, (gain[s] > 0 ? "+" : "") + gain[s] + "점");
        }
        table.rumour(failed ? "꽝이 세 개 나와서 캐기에 실패했어요" : "캔 점수 " + dug() + ", 요구 합 " + sum);
        if (most != least) table.rumour("가장 큰 요구 " + most + "점은 가장 작게 쓴 쪽으로");
        System.arraycopy(COUNT, 0, left, 0, COUNT.length); // the pouches go back in the bag
        phase = P_SHOW;
        wait = SHOW_T;
        sound(gain[0] > 0 ? Sound.GOOD : Sound.BAD);
    }

    // ---- the bots ----
    /** What a bot expects the six to have written in all: the mean of the digs so far, GUESS before there is one. */
    int guess() {
        if (dig == 0) return GUESS;
        int sum = 0;
        for (int d = 0; d < dig; d++) sum += hSum[d];
        return sum / dig;
    }

    /** The number bot {@code s} writes. It reads the digs before this one only. */
    int write(int s) {
        int r = rnd.nextInt(1000), lvl = bot[s];
        if (lvl == EASY) return 1 + r % 12;
        if (dig == 0) return lvl == NORMAL ? 2 + r % 3 : 2;
        if (lvl == NORMAL) return Math.max(1, Math.min(hMost[dig - 1] - 1, hDug[dig - 1] / 6 + 1) - r % 2);
        return Math.max(1, Math.min(2, hLeast[dig - 1] - 1)); // the least written is handed the most written
    }

    /** What digging bot {@code s} does on its turn: how many pouches it draws, 0 = 그만. It reads what is out, never what the six wrote. */
    int digBot(int s) {
        int r = rnd.nextInt(1000), lvl = bot[s], pts = dug();
        if (nout >= TIRED) return 0;
        if (lvl == EASY) return r < 200 ? 0 : 1 + r % 3;
        if (lvl == NORMAL) return duds == 2 || pts >= 20 ? 0 : duds == 0 ? 2 : 1;
        int est = guess(), k = FAIL - duds, next = 2 << glows; // a pouch is worth about two, times the glow stones
        int share = pts < est ? pts : pts - est; // what the three would split if the dig ended here
        if (pts < est && pts + k * next >= est && pts > FULL - est) return 0; // just under the six's sum, and going well past it would bring less
        if (duds < 2) return k;
        int d = COUNT[DUD] - duds; // one more dud ends it: go on while what a pouch adds outweighs what a dud would cost
        return (left() - d) * (share + next) > left() * share ? 1 : 0;
    }

    // ---- keys and time ----
    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_WRITE) {
            if (code >= '0' && code <= '9') {
                typed = Math.min(TOP, typed >= 10 ? code - '0' : typed * 10 + code - '0');
                sound(Sound.MOVE);
            } else if (code == '*') {
                typed = 0;
            } else if (code == '#' || act == SOFT || act == FIRE) {
                handIn();
            }
            return;
        }
        if (code == '#' && table.scores) code = '*'; // the board says # shuts it: so it does, and that # is not the game's
        if (code == '*' && !table.all) {
            table.scores = !table.scores;
            return;
        }
        if (code != '#' && table.key(code)) return;
        if (table.scores || table.all || phase != P_DIG || bot[seat] >= 0) return;
        if (act == UP) count = Math.min(count + 1, Math.min(MOST, left()));
        else if (act == DOWN) count = Math.max(1, count - 1);
        else if (act == FIRE) draw(count);
        else if (code == '#') stop();
    }

    void tick() {
        if (phase == P_WRITE) {
            if (timeUp()) handIn(); // out of time: what is typed, or 1
        } else if (phase == P_DIG) {
            if (bot[seat] < 0) {
                if (timeUp()) stop(); // out of time: 그만
            } else if (--wait == 0) {
                int k = digBot(seat);
                if (k == 0) stop();
                else draw(k);
            }
        } else if (phase == P_OUT) {
            if (--wait > 0) return;
            pull();
            if (failed || left() == 0) {
                endDig();
            } else if (--pending == 0) {
                turn++;
                startTurn();
            } else {
                wait = OUT_T;
            }
        } else if (phase == P_OPEN) {
            boolean done = table.opening();
            for (int s = 0; s < table.opened(); s++) if (s / TEAM != team && table.said(s).endsWith("점")) table.say(s, "요구 " + want[s]);
            if (done) close();
        } else if (phase == P_SHOW && --wait == 0) {
            table.shut();
            for (int s = 0; s < P; s++) table.say(s, total[s] + "점");
            if (++dig == DIGS) {
                dig = DIGS - 1;
                phase = P_END;
                over = true;
            } else {
                startDig();
            }
        }
    }

    String soft() {
        return phase == P_WRITE ? "내기" : null;
    }

    String round() {
        return dig / TEAM + 1 + "/" + ROUNDS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (total[s] > total[seat]) p++;
        return p;
    }

    String note(int seat) {
        return total[seat] + "점 " + (seat / TEAM + 1) + "조";
    }

    int score() {
        return total[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, digging = phase == P_DIG || phase == P_OUT, shown = phase == P_SHOW || phase == P_END;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        Ui.panel(g, 4, y, w - 8, 56);
        for (int i = 0; i < TEAM; i++) {
            int s = team * TEAM + i, cx = 18 + i * 22;
            if (digging && s == seat) Ui.pill(g, cx - 10, y + 2, 21, 18, Ui.RAISED);
            face(g, s, cx, y + 11, 7);
        }
        g.setColor(Ui.SUB);
        g.drawString("캐는 조", 80, y + 5, TL);
        g.setColor(duds > 0 ? BAD : Ui.SUB);
        g.drawString("꽝 " + duds + "/" + FAIL, w - 12, y + 5, TR);
        for (int i = 0; i < nout; i++) pouch(g, out[i], 16 + i % 17 * 13, y + 27 + i / 17 * 12);
        y += 58;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, shown ? "캔 점수 " + dug() + ", 요구 합 " + hSum[dig] : "캔 점수 " + dug() + (glows > 0 ? " (빛돌 " + (1 << glows) + "배)" : ""), w / 2, y, TC);
        y += lineH + 2;
        String s;
        int color = Ui.SUB;
        if (shown) {
            s = hFailed[dig] ? "실패예요. 여섯은 쓴 만큼 받아요" : hDug[dig] >= hSum[dig] ? "요구를 채워서 남은 점수를 셋이 나눠요" : "요구에 모자라요. 캔 셋이 다 가져요";
            color = Ui.TEXT;
        } else if (phase == P_OPEN) {
            s = "여섯이 쓴 요구를 열어요";
        } else if (digging) {
            s = who(seat) + (phase == P_OUT ? " 주머니를 열고 있어요" : " 캘 차례예요");
        } else {
            s = "여섯이 요구를 몰래 쓰고 있어요";
        }
        g.setColor(color);
        g.drawString(s, w / 2, y, TC);
        table.paintRumours(g, y + lineH + 2, lineH);

        // what is the person's: the points, what it wrote or how many it draws, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 점수 " + total[0] + "점", 30, my + 6, TL);
        boolean writing = me && phase == P_WRITE, mine = me && phase == P_DIG && seat == 0;
        g.setColor(Ui.SUB);
        if (me) g.drawString(team == 0 ? "우리 조가 캐요" : want[0] > 0 ? "내 요구 " + want[0] : "", w - 12, my + 6, TR);
        if (writing || mine) {
            g.drawString(writing ? "받고 싶은 점수" : "한 번에 뽑을 수", 12, my + 23, TL);
            Ui.pill(g, 120, my + 20, 60, 17, Ui.RAISED);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, writing ? (typed > 0 ? "" + typed : "_") : count + "개", 150, my + 23, TC);
        } else if (shown) {
            g.setColor(gain[0] > 0 ? GOOD : gain[0] < 0 ? BAD : Ui.SUB);
            g.drawString(gain[0] > 0 ? "이번에 " + gain[0] + "점을 받았어요" : gain[0] < 0 ? "이번에 " + -gain[0] + "점을 잃었어요" : "이번에는 받지 못했어요", w / 2, my + 23, TC);
        }
        g.setColor(writing || mine ? Ui.ACCENT : Ui.SUB);
        g.drawString(writing ? "숫자키로 쓰고 # 으로 내요  * 지우기" : mine ? "2 8 개수  5 뽑기  # 그만" : "* 점수판  0 지난 일", w / 2, my + 41, TC);
        table.paintOver(g, this, top, bottom, total, "점");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "아홉이 세 조로 나뉘어요", "조마다 돌아가며 주머니를 캐요", "주머니는 마흔아홉 개예요", "세 바퀴를 돌고 나서", "점수가 가장 많으면 이겨요"},
            {"주머니", "금은 3점, 은은 2점, 동은 1점", "꽝이 세 개 나오면 실패예요", "빛돌이 나오면 캔 점수가 두 배", "둘 다 나오면 네 배예요", "셈이 끝나면 주머니를 되돌려요"},
            {"요구 쓰기", "캐지 않는 여섯은", "받고 싶은 점수를 몰래 써요", "1부터 50까지 쓸 수 있어요", "캔 점수가 여섯의 요구를", "모두 합친 것보다 적으면", "여섯은 하나도 못 받아요"},
            {"셈", "요구를 채우면 여섯은 쓴 만큼 받고", "남은 점수는 캔 셋이 나눠요", "모자라면 캔 셋이 다 가져요", "꽝 셋이면 캔 조는 0점이에요", "가장 크게 쓴 사람은 그만큼 잃고", "가장 작게 쓴 사람이 그 점수를 받아요"},
            {"키와 시간", "캘 때 2 8 개수, 5 뽑기, # 그만", "그만하면 우리 조의 캐기가 끝나요", "쓸 때 숫자키, # 내기, * 지우기", "쓰는 시간 20초, 캐는 차례 15초", "시간이 다 되면 1을 쓰고 그만해요", "* 점수판, 0 지난 일"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        String[] says = {"3점", "2점", "1점", "꽝", "두 배"};
        Ui.panel(g, cx - 104, y, 208, 36);
        for (int k = 0; k < 5; k++) {
            pouch(g, k, cx - 80 + k * 40, y + 10);
            g.setColor(Ui.TEXT);
            g.drawString(says[k], cx - 80 + k * 40, y + 19, TC);
        }
        return 40;
    }
}
