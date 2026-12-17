/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 열 타일 내기 (G28), one against one. Each side holds the number tiles 0 ~ 9 (even dark, odd light) and thirty
 * chips. Behind a screen it puts its ten tiles in an order and all thirty chips on them, one at least on each.
 * Then both rows are shown: of the other side's a tile's colour and the chips on it, never its number. The ten
 * places are played from the left. The same chips on both tiles: they are opened. Otherwise the side with fewer
 * chips there decides: 맞추기 (it adds what is missing, from the chips it has won first, then from its tiles
 * further on, the last one first, leaving one on each) or 접기 (neither tile is opened, and its chips go to the
 * other side). Opened, the bigger number takes the chips of both; the same number gives each its own back.
 * After ten places the one with more chips wins; level, a new set is played, three at most.
 *
 * What a bot knows of the other side is the row it is shown and the tiles that were opened. 쉬움 spreads its chips
 * at random and matches on a coin toss. 보통 puts more chips on bigger numbers and matches when its tile beats
 * more of the numbers the other tile can still be than it loses to. 어려움 lets its chips say no more than
 * "one of the five big numbers" or "one of the five small ones", and reads a big stake as a big number. 보통 and
 * 어려움 now and then put a small number under a big number's chips, to make the other fold.
 */

import javax.microedition.lcdui.Graphics;

final class TenTileBets extends Game {
    static final int N = 10, CHIPS = 30, SETS = 3;
    static final int P_SETUP = 0, P_CHOOSE = 1, P_DOWN = 2, P_SHOW = 3, P_END = 4;
    static final int SETUP_T = 900, MOVE_T = 150, DOWN_T = 10, SHOW_T = 22;
    /** What became of a place: not played yet, opened, or given up. */
    static final int YET = 0, OPENED = 1, FOLDED = 2;
    static final String[] WHY = {null, "칩을 모두 걸어야 해요", "타일마다 한 개는 걸어야 해요"};

    /** By side and place: the tile there and the chips on it. */
    final int[][] tile = new int[2][N], bet = new int[2][N];
    final boolean[] placed = new boolean[2];
    /** By side: the chips it has won (and got back). */
    final int[] bank = new int[2];
    /** By place: what became of it, and who took its chips (-1 = each its own, or not yet). */
    final int[] how = new int[N], won = new int[N];
    int phase, at, set, wait, low, cur, why, job;
    boolean grab;

    private static final int J_PLACE = 0, J_CHOOSE = 1;

    int id() {
        return 28;
    }

    int tags() {
        return tags(MIND, 0, BUNDLE2);
    }

    String name() {
        return "열 타일 내기";
    }

    int seats() {
        return 2;
    }

    /** Even numbers are dark. */
    static boolean dark(int v) {
        return v % 2 == 0;
    }

    void icon(Graphics g, int cx, int cy) {
        Pieces.tile(g, cx - 10, cy - 9, 9, 12, true, null);
        Pieces.tile(g, cx + 1, cy - 9, 9, 12, false, null);
        Pieces.chip(g, cx - 6, cy + 7, 3, Ui.ACCENT);
        Pieces.chip(g, cx + 5, cy + 7, 3, Ui.ACCENT);
    }

    void begin() {
        set = 1;
        newSet();
    }

    private void newSet() {
        at = 0;
        for (int s = 0; s < 2; s++) {
            bank[s] = 0;
            placed[s] = false;
            for (int p = 0; p < N; p++) { // the numbers in order, three chips on each: what a side that runs out of time has
                tile[s][p] = p;
                bet[s][p] = CHIPS / N;
            }
        }
        for (int p = 0; p < N; p++) {
            how[p] = YET;
            won[p] = -1;
        }
        phase = P_SETUP;
        cur = why = 0;
        grab = false;
        if (bot[0] < 0) clock(SETUP_T); // the bots place once the person has
        else placeBots();
    }

    private void placeBots() {
        if (bot[0] >= 0 && !placed[0] || bot[1] >= 0 && !placed[1]) {
            job = J_PLACE;
            busy = true;
        }
    }

    /** 0 if these chips may be put on the ten tiles, else which rule they break (an index into WHY). */
    static int check(int[] chips) {
        int sum = 0;
        for (int p = 0; p < N; p++) {
            if (chips[p] < 1) return 2;
            sum += chips[p];
        }
        return sum == CHIPS ? 0 : 1;
    }

    /** Seat s is done behind its screen; false if its chips may not stand as they are. Both done: the rows are shown. */
    boolean ready(int s) {
        if (phase != P_SETUP || placed[s] || check(bet[s]) != 0) return false;
        placed[s] = true;
        if (s == 0) time = full = 0;
        sound(Sound.GOOD);
        if (placed[0] && placed[1]) step();
        else placeBots();
        return true;
    }

    /** The place at hand: level chips are opened, else the side with fewer decides. */
    private void step() {
        int a = bet[0][at], b = bet[1][at];
        if (a == b) {
            phase = P_DOWN;
            wait = DOWN_T;
            return;
        }
        low = a < b ? 0 : 1;
        phase = P_CHOOSE;
        if (bot[low] >= 0) {
            job = J_CHOOSE;
            busy = true;
        } else {
            clock(MOVE_T);
        }
    }

    /** What seat s can still add to the tile at hand: the chips it has won, and all but one on each tile further on. */
    int spare(int s) {
        int n = bank[s];
        for (int p = at + 1; p < N; p++) n += bet[s][p] - 1;
        return n;
    }

    /** The side with fewer chips on the tile at hand matches (if it can) or folds; false if it is not for seat s to decide, or it cannot match. */
    boolean decide(int s, boolean match) {
        if (phase != P_CHOOSE || s != low) return false;
        int o = 1 - s, need = bet[o][at] - bet[s][at];
        if (match) {
            if (spare(s) < need) return false;
            int take = Math.min(need, bank[s]);
            bank[s] -= take;
            bet[s][at] += take;
            for (int p = N - 1; p > at && bet[s][at] < bet[o][at]; p--) { // the rest from the tiles further on, the last first
                take = Math.min(bet[o][at] - bet[s][at], bet[s][p] - 1);
                bet[s][p] -= take;
                bet[s][at] += take;
            }
            phase = P_DOWN;
            wait = DOWN_T;
            sound(Sound.MOVE);
        } else { // neither tile is opened: the chips of both go to the other side
            bank[o] += bet[0][at] + bet[1][at];
            how[at] = FOLDED;
            won[at] = o;
            phase = P_SHOW;
            wait = SHOW_T;
            sound(o == 0 ? Sound.GOOD : Sound.TOGGLE);
        }
        time = full = 0;
        return true;
    }

    private void open() {
        int a = tile[0][at], b = tile[1][at];
        how[at] = OPENED;
        won[at] = a > b ? 0 : b > a ? 1 : -1;
        if (won[at] >= 0) {
            bank[won[at]] += bet[0][at] + bet[1][at];
        } else { // the same number: each takes its own back
            bank[0] += bet[0][at];
            bank[1] += bet[1][at];
        }
        phase = P_SHOW;
        wait = SHOW_T;
        sound(won[at] == 0 ? Sound.GOOD : won[at] == 1 ? Sound.BAD : Sound.TOGGLE);
        if (won[at] == 0) buzz(40);
    }

    private void next() {
        if (++at < N) {
            step();
        } else if (bank[0] != bank[1] || set == SETS) {
            phase = P_END;
            over = true;
        } else {
            set++;
            newSet();
        }
    }

    /** The person's chips not yet on a tile. */
    int pool() {
        int n = CHIPS;
        for (int p = 0; p < N; p++) n -= bet[0][p];
        return n;
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_SETUP && !placed[0]) {
            if (code == '*') {
                grab = !grab;
            } else if (act == LEFT || act == RIGHT) {
                int to = (cur + (act == LEFT ? N - 1 : 1)) % N;
                if (grab) { // the tile goes along, with its chips
                    int t = tile[0][cur], b = bet[0][cur];
                    tile[0][cur] = tile[0][to];
                    bet[0][cur] = bet[0][to];
                    tile[0][to] = t;
                    bet[0][to] = b;
                }
                cur = to;
            } else if (act == UP) {
                if (pool() > 0) bet[0][cur]++;
            } else if (act == DOWN) {
                if (bet[0][cur] > 1) bet[0][cur]--;
            } else if (act == FIRE) {
                why = check(bet[0]);
                if (why == 0) ready(0);
                else sound(Sound.BAD);
                return;
            }
            why = 0;
        } else if (phase == P_CHOOSE && low == 0) {
            if (act == FIRE) {
                if (!decide(0, true)) sound(Sound.BAD);
            } else if (code == '#') {
                decide(0, false);
            }
        }
    }

    void tick() {
        if (phase == P_SETUP) {
            if (!placed[0] && timeUp()) { // out of time: the numbers in order, three chips on each
                for (int p = 0; p < N; p++) {
                    tile[0][p] = p;
                    bet[0][p] = CHIPS / N;
                }
                ready(0);
            }
        } else if (phase == P_CHOOSE) {
            if (timeUp()) decide(0, false); // out of time: folded
        } else if (phase == P_DOWN) {
            if (--wait == 0) open();
        } else if (phase == P_SHOW && --wait == 0) {
            next();
        }
    }

    // ---- the bots ----
    /** A bot's ten tiles and thirty chips, by its level. */
    private void arrange(int s) {
        int lvl = bot[s];
        int[] chipsOf = new int[N]; // by number
        if (lvl == EASY) {
            for (int v = 0; v < N; v++) chipsOf[v] = 1;
            for (int i = N; i < CHIPS; i++) chipsOf[rnd.nextInt(N)]++;
        } else {
            int out = 0;
            for (int v = 0; v < N; v++) out += chipsOf[v] = 1 + (CHIPS - N) * v / 45; // more on the bigger numbers
            for (int v = N - 1; out < CHIPS; v--, out++) chipsOf[v]++;
            if (lvl == HARD) { // the chips say "big" or "small" and no more: within each half they go round at random
                for (int half = 0; half < N; half += 5) {
                    for (int i = 4; i > 0; i--) {
                        int j = rnd.nextInt(i + 1), t = chipsOf[half + i];
                        chipsOf[half + i] = chipsOf[half + j];
                        chipsOf[half + j] = t;
                    }
                }
            }
            if (rnd.nextInt(2) == 0) { // and now and then a big number and a small one change chips
                int big = 5 + rnd.nextInt(5), small = rnd.nextInt(5), t = chipsOf[big];
                chipsOf[big] = chipsOf[small];
                chipsOf[small] = t;
            }
        }
        for (int p = 0; p < N; p++) tile[s][p] = p;
        for (int p = N - 1; p > 0; p--) {
            int q = rnd.nextInt(p + 1), t = tile[s][p];
            tile[s][p] = tile[s][q];
            tile[s][q] = t;
        }
        for (int p = 0; p < N; p++) bet[s][p] = chipsOf[tile[s][p]];
    }

    /**
     * Whether a bot matches. It is handed its own tile and chips there, the other's chips there, which numbers the
     * other tile can still be (a bit a number: its colour's, less the ones the other side has had opened), and
     * whether it can match at all: never the other tile's number.
     */
    static boolean matches(int lvl, int mine, int myChips, int theirChips, int could, boolean can, int r) {
        if (!can) return false;
        if (lvl == EASY) return r % 2 == 0;
        int win = 0, lose = 0, of = 0;
        for (int x = 0; x < N; x++) {
            if ((could >> x & 1) == 0) continue;
            // 어려움: many chips are more often on a big number, few on a small one
            int w = lvl != HARD ? 1 : theirChips >= 4 ? 1 + x : theirChips <= 2 ? N - x : 1;
            of += w;
            if (mine > x) win += w;
            else if (mine < x) lose += w;
        }
        // matching wins or loses the other's chips; folding loses its own
        return (win - lose) * theirChips + of * myChips >= 0;
    }

    boolean think() {
        busy = false;
        if (job == J_PLACE) {
            for (int s = 0; s < 2; s++) {
                if (bot[s] < 0 || placed[s]) continue;
                arrange(s);
                placed[s] = true;
            }
            if (placed[0] && placed[1]) step();
            return !busy;
        }
        int s = low, o = 1 - s, could = 0;
        for (int x = tile[o][at] & 1; x < N; x += 2) could |= 1 << x; // the colour of the tile is all that is read of it
        for (int p = 0; p < N; p++) if (how[p] == OPENED) could &= ~(1 << tile[o][p]);
        decide(s, matches(bot[s], tile[s][at], bet[s][at], bet[o][at], could, spare(s) >= bet[o][at] - bet[s][at], rnd.nextInt(1000)));
        return !busy;
    }

    // ---- result ----
    /** The place being played, or once the game is over the last one that was. */
    String round() {
        String head = set > 1 ? set + "판 " : "";
        return phase == P_SETUP ? head + "준비" : head + Math.min(at + 1, N) + "/" + N;
    }

    int place(int seat) {
        return bank[seat] >= bank[1 - seat] ? 1 : 2;
    }

    String note(int seat) {
        return "칩 " + bank[seat] + "개";
    }

    int score() {
        return bank[0];
    }

    String scoreText(int v) {
        return "칩 " + v + "개";
    }

    // ---- painting ----
    /** A side's row: the tiles from the left with the chips on each. The other side's numbers are shown only where a tile was opened. */
    private void row(Graphics g, int s, int y, boolean chipsAbove) {
        boolean screen = phase == P_SETUP && s != 0; // behind its screen
        for (int p = 0; p < N; p++) {
            int x = 5 + p * 23, ty = chipsAbove ? y + 14 : y;
            boolean gone = how[p] != YET;
            if (screen) {
                Pieces.hole(g, x, ty, 21, 24, null);
                continue;
            }
            String text = s == 0 || how[p] == OPENED ? "" + tile[s][p] : null;
            Pieces.tile(g, x, ty, 21, 24, dark(tile[s][p]), text);
            if (gone && won[p] == s) {
                g.setColor(GOOD);
                frame(g, x - 2, ty - 2, 25, 28, 2);
            }
            g.setColor(gone ? Ui.FAINT : s == 0 ? Ui.TEXT : Ui.SUB);
            g.drawString(how[p] == FOLDED && won[p] != s ? "접" : "" + bet[s][p], x + 10, chipsAbove ? y : y + 27, TC);
        }
    }

    void paint(Graphics g, int top, int w, int bottom) {
        int me = 0, op = 1, y = top + 2;
        boolean setting = phase == P_SETUP && bot[me] < 0 && !placed[me], mine = phase == P_CHOOSE && low == me && bot[me] < 0;
        face(g, op, 16, y + 9, 8);
        g.setColor(Ui.TEXT);
        g.drawString(seat(op), 30, y + 3, TL);
        Arcade.bold(g, "칩 " + bank[op] + "개", w - 10, y + 3, TR);
        row(g, op, top + 22, false);
        row(g, me, top + 144, true);
        // the place at hand
        int mark = setting ? cur : phase == P_SETUP || phase == P_END ? -1 : at;
        if (mark >= 0) {
            g.setColor(Ui.ACCENT);
            if (!setting) frame(g, 2 + mark * 23, top + 19, 27, 30, 2);
            frame(g, 2 + mark * 23, top + 155 - (grab && setting ? 3 : 0), 27, 30, 2);
        }
        y = top + 66;
        if (phase == P_SETUP) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, setting ? "타일을 놓고 칩을 걸어요" : "상대를 기다려요", w / 2, y + 10, TC);
            if (setting) {
                g.setColor(pool() > 0 ? Ui.ACCENT : Ui.SUB);
                g.drawString(pool() > 0 ? "더 걸 칩 " + pool() + "개" : "칩 서른 개를 모두 걸었어요", w / 2, y + 30, TC);
                g.setColor(Ui.SUB);
                g.drawString(grab ? "4 6 으로 타일을 옮기고 * 로 놓아요" : "4 6 칸, 2 8 칩, * 타일 옮기기", w / 2, y + 48, TC);
            }
        } else if (phase != P_END) {
            boolean shown = how[at] == OPENED;
            for (int s = 0; s < 2; s++) {
                int x = s == op ? w / 2 - 62 : w / 2 + 22;
                Pieces.tile(g, x, y + 2, 40, 40, dark(tile[s][at]), s == me || shown ? "" + tile[s][at] : null);
                if (how[at] != YET && won[at] == s) {
                    g.setColor(GOOD);
                    frame(g, x - 4, y - 2, 48, 48, 3);
                }
                g.setColor(Ui.TEXT);
                g.drawString(bet[s][at] + "개", x + 20, y + 48, TC);
            }
            g.setColor(Ui.SUB);
            g.drawString("대", w / 2, y + 16, TC);
        }
        y = top + 188;
        face(g, me, 16, y + 9, 8);
        g.setColor(Ui.TEXT);
        g.drawString(seat(me), 30, y + 3, TL);
        Arcade.bold(g, "칩 " + bank[me] + "개", w - 10, y + 3, TR);
        String s = null;
        int color = Ui.SUB;
        if (setting) {
            s = why > 0 ? WHY[why] : "다 걸었으면 5 로 마쳐요";
            if (why > 0) color = BAD;
        } else if (phase == P_CHOOSE) {
            int need = bet[1 - low][at] - bet[low][at];
            if (!mine) {
                s = who(op) + " 맞출지 정하고 있어요";
            } else if (spare(me) >= need) {
                s = "5 맞추기 " + need + "개, # 접기";
                color = Ui.ACCENT;
            } else {
                s = "맞출 칩이 모자라요. # 접기";
                color = Ui.ACCENT;
            }
        } else if (phase == P_DOWN) {
            s = "타일을 열어요";
        } else if (phase == P_SHOW) {
            int took = bet[0][at] + bet[1][at];
            s = how[at] == FOLDED ? who(1 - won[at]) + " 접었어요. " + who(won[at]) + " " + took + "개를 가져요"
                : won[at] < 0 ? "같은 수라 건 칩을 돌려받아요" : who(won[at]) + " 칩 " + took + "개를 얻었어요";
            color = won[at] == me ? GOOD : Ui.TEXT;
        } else if (phase == P_END) {
            s = "열 번을 다 겨뤘어요";
        }
        status(g, s, w, bottom, color);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "타일 열 장에 칩 서른 개를 나눠 걸고", "한 장씩 차례로 겨뤄요", "타일은 0 부터 9 까지예요", "큰 수가 그 칸의 칩을 다 가져요", "열 번 뒤에 칩이 많은 쪽이 이겨요"},
            {"준비", "타일의 순서를 정하고", "칩 서른 개를 모두 걸어요", "타일마다 한 개 이상 걸어야 해요", "준비가 끝나면 서로", "타일의 색과 건 칩 수를 봐요", "짝수는 검정, 홀수는 흰색이에요"},
            {"겨루기", "건 칩이 같으면 바로 열어요", "다르면 적게 건 쪽이 정해요", "맞추면 모자란 만큼 더 걸고 열어요", "접으면 타일을 열지 않고", "건 칩을 상대에게 줘요", "같은 수면 건 칩을 돌려받아요"},
            {"맞출 칩", "맞출 칩은 딴 칩에서 먼저 내고", "모자라면 뒤 타일에서 가져와요", "뒤 타일마다 한 개는 남겨요", "그래도 모자라면 접어야 해요", "칩이 같게 끝나면 새 판을 해요"},
            {"키와 시간", "준비: 4 6 칸, 2 8 칩 수", "* 누르고 4 6 으로 타일을 옮겨요", "5 로 준비를 마쳐요 (90초)", "겨루기: 5 맞추기, # 접기 (15초)", "준비 시간이 다 되면 3개씩 걸고", "겨루기 시간이 다 되면 접어요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        int[] eg = {7, 2, 9, 4, 1}, chips = {6, 1, 9, 2, 3};
        for (int p = 0; p < eg.length; p++) {
            Pieces.tile(g, cx - 60 + p * 25, y + 2, 21, 24, dark(eg[p]), "" + eg[p]);
            g.setColor(Ui.TEXT);
            g.drawString("" + chips[p], cx - 50 + p * 25, y + 29, TC);
        }
        return 44;
    }
}
