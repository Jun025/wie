/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 주사위 짜 맞추기 (G55), the person and six bots on the shared table (Table.java). Every seat has two dice, and a
 * die comes apart: it is two halves of three faces each, and any two halves make a die. Dealt are the two halves
 * of the die 1 ~ 6 (1 2 3 and 4 5 6) and the two of an odd die (1 3 5 and 7 9 11) or of an even one (2 4 6 and
 * 8 10 12). That dice come apart is an open rule here, and which faces share a half is ours.
 *
 * Before the throwing a seat may do three things. It swaps halves with others, one for one, through promises
 * (Pact.java, 「물건 맞바꾸기」): the person speaks three times, each time offering the half under its cursor for
 * one the other seat holds. Promises are carried out together when the talk ends: a swap happens only if both
 * hand over, so every seat keeps four halves whatever happens; a seat that goes back on its word (or no longer
 * holds what it promised) has broken the promise, and that costs trust. Then it joins its four halves into two
 * dice (three ways), and it marks two sums on the board of 1 ~ 24.
 *
 * Then everyone throws both dice ten times, a throw each in turn. A throw whose two faces add up to one of the
 * thrower's marks is a point. Once a round a seat that has two points may stake them on the extra die (3 4 5 or
 * 4 5 6, each face twice, drawn from the seed): from then on it throws three dice and any two of them may make
 * the sum. A seat that took it and does not end with the most points loses the two. Places are by points.
 *
 * What is open and what is hidden: which halves a seat holds is open (they lie on the table: the board lists them
 * while halves are traded, and so do the offers one may make to a seat), every throw and every score is open. How
 * a seat has joined its halves and where its marks are stays its own until the result card. The bots read their
 * own halves and marks, the open scores and their promises: nothing of another seat's joining or marks.
 *
 * The bots count: a set of four halves is worth the number, of the 36 throws, that give its two likeliest sums.
 * 쉬움 never rejoins what it was dealt and reckons a swap on the dice as they are; 보통 reckons swaps the same way
 * but then joins its halves the best of the three ways; 어려움 reckons swaps over all three ways. All mark their
 * two likeliest sums. The extra die: 쉬움 never; 보통 at the half of the round when it is within a point of the
 * lead; 어려움 from the third throw on when it is within a point of the lead and not two clear in front.
 *
 * What differs from the plan (세부기획 문서의 G55 절): marks are put with a cursor on the board, not typed (0 is the
 * table's key for the rumours, so 10 and 20 could not be typed); joining is 4 6 through the three ways, not picking
 * two halves; the plan leaves open what the extra die does and when (here: a third die, any two of the three make
 * the sum, from the moment it is taken), whether a stake needs the points (it does), what a broken swap is (it does
 * not happen) and the times (trading 30 s, joining 20 s, marking 20 s; out of time the dice stay as they are and
 * the marks left open go to the likeliest sums).
 */

import javax.microedition.lcdui.Graphics;

final class DiceHalves extends Game implements Pact.Host {
    static final int P = 7, THROWS = 10, SUMS = 24, STAKE = 2, TALKS = 3, NEWS = 4;
    /** A half is three faces. The six kinds: the low and the high half of the die 1 ~ 6, of the odd die, of the even die. */
    static final int[][] FACES = {{1, 2, 3}, {4, 5, 6}, {1, 3, 5}, {7, 9, 11}, {2, 4, 6}, {8, 10, 12}};
    static final String[] HALF = {"1 2 3", "4 5 6", "1 3 5", "7 9 11", "2 4 6", "8 10 12"};
    /** The three ways four halves make two dice: the slots of the first die, then of the second. */
    static final int[][] WAYS = {{0, 1, 2, 3}, {0, 2, 1, 3}, {0, 3, 1, 2}};
    /** The extra die's two kinds. */
    static final int[][] EXTRA = {{3, 3, 4, 4, 5, 5}, {4, 4, 5, 5, 6, 6}};
    static final String[] EXTRA_NAME = {"3 4 5", "4 5 6"};
    static final int P_DEAL = 0, P_TRADE = 1, P_SWAPPED = 2, P_JOIN = 3, P_MARK = 4, P_THROW = 5, P_END = 6;
    static final int TRADE_T = 300, SWAPPED_T = 30, JOIN_T = 200, MARK_T = 200, START_T = 10, THROW_T = 4, END_T = 30;
    private static final int J_DEAL = 0, J_JOIN = 1;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** Per seat: the kinds of its four halves by slot, the way they are joined, its two marks (0 = none yet). */
    final int[][] hold = new int[P][4], mark = new int[P][2];
    final int[] way = new int[P];
    /** Per seat: the points thrown, the points that count (less a stake lost), the extra die's kind (-1 = not taken). */
    final int[] pts = new int[P], fin = new int[P], extra = new int[P];
    /** The throw on show: how many throws are done, whose the last was, its faces (the third 0 without an extra die) and whether it made a mark. */
    int phase, wait, lead, thrown, shown, d1, d2, d3;
    boolean hit;
    /** The person's cursors: the half to give, the square of the board; and what the last key was refused for. */
    int cur, sq, why;
    /** What became of the person's swaps, for the screen after the talk. */
    final String[] news = new String[NEWS];
    int nnews;
    private int job, jobSeat;
    private boolean swapping;

    int id() {
        return 55;
    }

    int tags() {
        return tags(CALC, 0, BUNDLE2);
    }

    String name() {
        return "주사위 짜 맞추기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int i = 0; i < 2; i++) {
            int x = cx - 10 + i * 11, y = cy - 6 + i * 3;
            g.setColor(i == 0 ? Ui.PAPER : Ui.KIND[CALC - 1]);
            g.fillRect(x, y, 4, 9);
            g.fillRect(x + 5, y, 4, 9);
            g.setColor(Ui.INK);
            g.fillRect(x + 1, y + 2, 2, 2);
            g.fillRect(x + 6, y + 5, 2, 2);
        }
    }

    // ---- the rules ----
    /** The six faces of the two dice that four halves make when joined the {@code w}th way, into a and b. */
    static void dice(int[] h, int w, int[] a, int[] b) {
        for (int i = 0; i < 6; i++) {
            a[i] = FACES[h[WAYS[w][i / 3]]][i % 3];
            b[i] = FACES[h[WAYS[w][2 + i / 3]]][i % 3];
        }
    }

    /** How many of the 36 throws of those two dice give each sum (index = the sum, 2 ~ 24). */
    static int[] spread(int[] h, int w) {
        int[] a = new int[6], b = new int[6], n = new int[SUMS + 1];
        dice(h, w, a, b);
        for (int i = 0; i < 6; i++) for (int j = 0; j < 6; j++) n[a[i] + b[j]]++;
        return n;
    }

    /** The three likeliest sums of a spread into out, the likeliest first (level: the smaller sum); returns how many throws of 36 give the first two. */
    static int likeliest(int[] n, int[] out) {
        for (int k = 0; k < 3; k++) {
            int best = 0;
            for (int s = 2; s <= SUMS; s++) {
                if (k > 0 && s == out[0] || k > 1 && s == out[1]) continue;
                if (best == 0 || n[s] > n[best]) best = s;
            }
            out[k] = best;
        }
        return n[out[0]] + n[out[1]];
    }

    /** What four halves are worth joined the {@code w}th way: the throws of 36 that give their two likeliest sums. */
    static int worth(int[] h, int w) {
        return likeliest(spread(h, w), new int[3]);
    }

    /** The best of the three ways to join four halves (the first of equals). */
    static int bestWay(int[] h) {
        int best = 0;
        for (int w = 1; w < 3; w++) if (worth(h, w) > worth(h, best)) best = w;
        return best;
    }

    /** Whether faces a and b, and c with either when there is a third die (c > 0), make one of two marks. */
    static boolean scores(int a, int b, int c, int m1, int m2) {
        return a + b == m1 || a + b == m2 || c > 0 && (a + c == m1 || a + c == m2 || b + c == m1 || b + c == m2);
    }

    /** What a seat ends with: its points, less the stake when it took the extra die and does not have the most. */
    static int settle(int points, boolean took, int most) {
        return points - (took && points < most ? STAKE : 0);
    }

    // ---- the flow ----
    void begin() {
        table.clear();
        pact.begin();
        int odd = 3 + (rnd.nextInt(1000) & 1); // three or four seats get the odd die, the others the even one
        for (int s = 0; s < P; s++) way[s] = s < odd ? 2 : 4;
        for (int s = P - 1; s > 0; s--) {
            int j = rnd.nextInt(s + 1), t = way[s];
            way[s] = way[j];
            way[j] = t;
        }
        for (int s = 0; s < P; s++) {
            hold[s][0] = 0;
            hold[s][1] = 1;
            hold[s][2] = way[s];
            hold[s][3] = way[s] + 1;
            way[s] = mark[s][0] = mark[s][1] = pts[s] = fin[s] = 0;
            extra[s] = -1;
            table.say(s, "준비");
        }
        lead = rnd.nextInt(1000) % P;
        thrown = d1 = d2 = d3 = cur = why = nnews = 0;
        shown = -1;
        sq = 6;
        hit = swapping = false;
        for (int i = 0; i < NEWS; i++) news[i] = null;
        pact.phase(TALKS);
        phase = P_DEAL;
        job = J_DEAL;
        jobSeat = 0;
        busy = true;
    }

    private int lvl(int s) {
        return bot[s] < 0 ? level() : bot[s];
    }

    /** The bots' jobs: their dealings before the person's talk (one seat a call), and after the swaps each one's joining and marks. */
    boolean think() {
        if (job == J_DEAL) {
            if (!pact.think()) return false;
            if (bot[0] < 0) {
                phase = P_TRADE;
                clock(TRADE_T);
                return true;
            }
            swapAll();
            job = J_JOIN;
            jobSeat = 0;
            return false;
        }
        while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
        if (jobSeat < P) {
            int s = jobSeat++;
            way[s] = lvl(s) == EASY ? 0 : bestWay(hold[s]);
            likeliest(spread(hold[s], way[s]), top);
            mark[s][0] = top[0];
            mark[s][1] = top[1];
            table.seal(s, true);
            return false;
        }
        if (bot[0] < 0) {
            phase = P_JOIN;
            clock(JOIN_T);
        } else {
            startThrows();
        }
        return true;
    }

    private final int[] top = new int[3], tmp = new int[4];

    // ---- swapping (Pact.Host) ----
    private int count(int s, int kind) {
        int n = 0;
        for (int i = 0; i < 4; i++) if (hold[s][i] == kind) n++;
        return n;
    }

    private int slot(int s, int kind) {
        for (int i = 0; i < 4; i++) if (hold[s][i] == kind) return i;
        return -1;
    }

    /** How many halves of a kind seat {@code s} holds that no standing promise has it give away. */
    int free(int s, int kind) {
        int n = count(s, kind);
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != Pact.SWAP) continue;
            if (pact.from[p] == s && Pact.a(pact.offer[p]) == kind || pact.to[p] == s && Pact.b(pact.offer[p]) == kind) n--;
        }
        return n;
    }

    /** What giving one half for another is worth to seat {@code s}: its halves' worth after, less before. 어려움 counts all three ways of joining, the others the dice as they lie. */
    private int better(int s, int gives, int gets) {
        System.arraycopy(hold[s], 0, tmp, 0, 4);
        tmp[slot(s, gives)] = gets;
        if (lvl(s) < HARD) return worth(tmp, 0) - worth(hold[s], 0);
        return worth(tmp, bestWay(tmp)) - worth(hold[s], bestWay(hold[s]));
    }

    /** A swap is Pact.SWAP, a = the kind the asker gives, b = the kind it gets. The person offers the half under its cursor; a bot its one best swap with that seat. */
    public int offers(int from, int to, int[] out) {
        if (phase != P_DEAL && phase != P_TRADE || from == to) return 0;
        int k = 0;
        if (pact.person(from)) {
            int a = hold[0][cur];
            if (free(0, a) < 1) return 0;
            for (int i = 0; i < 4; i++) {
                int b = hold[to][i];
                if (b != a && slot(to, b) == i) out[k++] = Pact.offer(Pact.SWAP, a, b);
            }
            return k;
        }
        int best = 0, gain = 0;
        for (int i = 0; i < 4; i++) {
            int a = hold[from][i];
            if (slot(from, a) != i || free(from, a) < 1) continue;
            for (int j = 0; j < 4; j++) {
                int b = hold[to][j];
                if (b == a || slot(to, b) != j) continue;
                int g = better(from, a, b);
                if (g > gain) {
                    gain = g;
                    best = Pact.offer(Pact.SWAP, a, b);
                }
            }
        }
        if (gain > 0) out[k++] = best;
        return k;
    }

    /** By the seat's own halves only: kept, a swap is worth what its dice gain by it; gone back on, nothing. A half it does not hold free cannot be promised. */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        if (!keep) return 0;
        int gives = asker ? Pact.a(offer) : Pact.b(offer), gets = asker ? Pact.b(offer) : Pact.a(offer);
        if (free(seat, gives) < (swapping ? 0 : 1)) return -9;
        return better(seat, gives, gets);
    }

    /** A promise stands until the talk ends: nothing changes hands before swapAll(). */
    public void apply(int p) {}

    public String say(int offer, int told) {
        return HALF[Pact.a(offer)] + " 주고 " + HALF[Pact.b(offer)] + " 받을게요";
    }

    public int tell(int seat, int offer, boolean truth, int r) {
        return 0;
    }

    public void rumour(String text) {
        table.rumour(text);
    }

    /**
     * The talk is over: every standing swap is carried out, in the order it was promised. A side hands over if it
     * still holds the half and (a bot) means to keep its word; the halves change hands only if both do, so every
     * seat keeps four. Trust follows (Pact.settle).
     */
    void swapAll() {
        swapping = true;
        nnews = 0;
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != Pact.SWAP) continue;
            int f = pact.from[p], t = pact.to[p], a = Pact.a(pact.offer[p]), b = Pact.b(pact.offer[p]), fs = slot(f, a), ts = slot(t, b);
            boolean fk = fs >= 0 && (pact.person(f) || pact.keeps(p, f)), tk = ts >= 0 && (pact.person(t) || pact.keeps(p, t));
            if (fk && tk) {
                hold[f][fs] = b;
                hold[t][ts] = a;
            }
            pact.settle(p, fk, tk);
            boolean mine = pact.person(f);
            if ((mine || pact.person(t)) && nnews < NEWS) {
                int o = mine ? t : f;
                news[nnews++] = fk && tk ? seat(o) + "에게 " + HALF[mine ? b : a] + " 받았어요" : (mine ? tk : fk) ? "내가 줄 반쪽이 없었어요" : who(o) + " 약속을 깼어요";
            }
        }
        swapping = false;
    }

    private void endTrade() {
        pact.phase(0); // whoever said 「조금 있다 답할게요」 answers now, and an offer still waiting on the person is turned down
        swapAll();
        time = full = 0;
        phase = P_SWAPPED;
        wait = SWAPPED_T;
        sound(Sound.TOGGLE);
    }

    private int marks(int s) {
        return (mark[s][0] > 0 ? 1 : 0) + (mark[s][1] > 0 ? 1 : 0);
    }

    /** The person's marks are final: the ones left open go to the likeliest sums of its dice. */
    private void startThrows() {
        if (bot[0] < 0) {
            likeliest(spread(hold[0], way[0]), top);
            for (int i = 0, k = 0; i < 2; i++) {
                if (mark[0][i] > 0) continue;
                while (top[k] == mark[0][0] || top[k] == mark[0][1]) k++;
                mark[0][i] = top[k];
            }
            table.seal(0, true);
        }
        for (int s = 0; s < P; s++) table.say(s, "0점");
        time = full = 0;
        phase = P_THROW;
        wait = START_T;
    }

    /** Whether bot {@code s} stakes two points on the extra die before throw {@code r} (0 ~ 9). It reads the open scores only. */
    boolean stakes(int s, int r) {
        if (extra[s] >= 0 || pts[s] < STAKE || lvl(s) == EASY) return false;
        int most = 0, rest = 0;
        for (int o = 0; o < P; o++) {
            most = Math.max(most, pts[o]);
            if (o != s) rest = Math.max(rest, pts[o]);
        }
        if (lvl(s) == NORMAL) return r == THROWS / 2 && most - pts[s] <= 1;
        return r >= 2 && most - pts[s] <= 1 && pts[s] - rest < 2;
    }

    private void take(int s) {
        extra[s] = rnd.nextInt(1000) & 1;
        table.say(s, pts[s] + "점 덤");
        if (s == 0) sound(Sound.TOGGLE);
    }

    /** The next throw: the seat whose turn it is throws its dice from the seed. Before the first seat of a turn round the table the bots decide about the extra die. */
    private void throwNext() {
        if (thrown == P * THROWS) {
            int most = 0;
            for (int s = 0; s < P; s++) most = Math.max(most, pts[s]);
            for (int s = 0; s < P; s++) {
                fin[s] = settle(pts[s], extra[s] >= 0, most);
                table.say(s, fin[s] + "점");
                table.seal(s, false);
            }
            shown = -1;
            phase = P_END;
            wait = END_T;
            return;
        }
        if (thrown % P == 0) for (int s = 0; s < P; s++) if (bot[s] >= 0 && stakes(s, thrown / P)) take(s);
        int s = (lead + thrown) % P;
        int[] a = new int[6], b = new int[6];
        dice(hold[s], way[s], a, b);
        d1 = a[rnd.nextInt(6)];
        d2 = b[rnd.nextInt(6)];
        d3 = extra[s] < 0 ? 0 : EXTRA[extra[s]][rnd.nextInt(6)];
        hit = scores(d1, d2, d3, mark[s][0], mark[s][1]);
        if (hit) {
            fin[s] = ++pts[s];
            table.say(s, pts[s] + (extra[s] < 0 ? "점" : "점 덤"));
        }
        shown = s;
        table.lit(s);
        thrown++;
        wait = THROW_T;
        if (s == 0) sound(hit ? Sound.GOOD : Sound.MOVE);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (phase == P_TRADE && pact.key(code, act)) return;
        if (table.key(code)) return;
        why = 0;
        if (phase == P_TRADE) {
            if (act == LEFT || act == RIGHT) {
                cur = (cur + (act == LEFT ? 3 : 1)) % 4;
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                endTrade();
            }
        } else if (phase == P_JOIN) {
            if (act == LEFT || act == RIGHT) {
                way[0] = (way[0] + (act == LEFT ? 2 : 1)) % 3;
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                phase = P_MARK;
                clock(MARK_T);
                sound(Sound.TOGGLE);
            }
        } else if (phase == P_MARK) {
            if (code == '*' || act == SOFT) {
                startThrows();
            } else if (act == FIRE) {
                int s = sq + 1, at = mark[0][0] == s ? 0 : mark[0][1] == s ? 1 : -1;
                if (at >= 0) mark[0][at] = 0;
                else if (marks(0) == 2) why = 1;
                else mark[0][mark[0][0] == 0 ? 0 : 1] = s;
                sound(why == 0 ? Sound.TOGGLE : Sound.BAD);
            } else if (act == LEFT || act == RIGHT) {
                sq = sq / 6 * 6 + (sq % 6 + (act == LEFT ? 5 : 1)) % 6;
            } else if (act == UP || act == DOWN) {
                sq = (sq + (act == UP ? 18 : 6)) % SUMS;
            }
        } else if (phase == P_THROW && act == FIRE && extra[0] < 0) {
            if (pts[0] < STAKE) why = 2;
            else take(0);
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_TRADE) {
            if (timeUp()) endTrade();
        } else if (phase == P_SWAPPED) {
            if (--wait == 0) {
                job = J_JOIN;
                jobSeat = 0;
                busy = true;
            }
        } else if (phase == P_JOIN) {
            if (timeUp()) {
                phase = P_MARK;
                clock(MARK_T);
            }
        } else if (phase == P_MARK) {
            if (timeUp()) startThrows();
        } else if (phase == P_THROW) {
            if (--wait == 0) throwNext();
        } else if (phase == P_END && wait > 0 && --wait == 0) {
            over = true;
        }
    }

    // ---- result ----
    String soft() {
        return phase == P_MARK && bot[0] < 0 ? "정하기" : null;
    }

    String round() {
        return phase < P_THROW ? null : Math.min(thrown / P + 1, THROWS) + "/" + THROWS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (fin[s] > fin[seat]) p++;
        return p;
    }

    String note(int seat) {
        return fin[seat] + "점 " + Math.min(mark[seat][0], mark[seat][1]) + " " + Math.max(mark[seat][0], mark[seat][1]) + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]].substring(0, 2));
    }

    int score() {
        return fin[0];
    }

    String scoreText(int v) {
        return v + "점";
    }

    // ---- painting ----
    private static final int HW = 48, HH = 18;

    /** One half: a light tile with its three faces. */
    private void half(Graphics g, int x, int y, int kind) {
        g.setColor(Ui.PAPER);
        g.fillRoundRect(x, y, HW, HH, 6, 6);
        g.setColor(Ui.INK);
        g.drawString(HALF[kind], x + HW / 2, y + 3, TC);
    }

    /** One face thrown: a square tile, the extra die's in the game's colour. */
    private void face(Graphics g, int x, int y, int n, boolean third) {
        g.setColor(third ? tint() : Ui.PAPER);
        g.fillRoundRect(x, y, 28, 28, 8, 8);
        g.setColor(Ui.INK);
        Arcade.bold(g, "" + n, x + 14, y + 8, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        String s = null;
        int color = Ui.SUB;
        if (phase <= P_SWAPPED) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "반쪽을 맞바꿔요", w / 2, y + 2, TC);
            if (phase == P_SWAPPED) {
                for (int i = 0; i < nnews; i++) {
                    g.setColor(news[i].endsWith("받았어요") ? GOOD : BAD);
                    g.drawString(news[i], w / 2, y + 22 + i * (lineH + 2), TC);
                }
                if (nnews == 0) {
                    g.setColor(Ui.SUB);
                    g.drawString("내가 맞바꾼 반쪽은 없어요", w / 2, y + 22, TC);
                }
                table.paintRumours(g, y + 82, lineH);
                s = "약속한 반쪽을 주고받았어요";
            } else {
                g.setColor(Ui.SUB);
                g.drawString(me ? "말 걸기 " + pact.talks + "번, 약속은 한꺼번에 치러요" : "약속은 한꺼번에 치러요", w / 2, y + 20, TC);
                for (int o = 1; o < P; o++) { // what the others hold lies open: a row a seat, its four halves
                    int ry = y + 36 + (o - 1) * (lineH + 2);
                    face(g, o, 22, ry + 6, 5);
                    g.setColor(Ui.SUB);
                    for (int i = 0; i < 4; i++) g.drawString(HALF[hold[o][i]], 62 + i * 50, ry, TC);
                }
                s = phase == P_DEAL ? "친구들이 반쪽을 흥정하고 있어요" : "4 6 줄 반쪽  * 말 걸기  5 그만";
                if (phase == P_TRADE && me) color = Ui.ACCENT;
            }
        } else if (phase <= P_MARK) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, phase == P_JOIN ? "주사위를 다시 짜요" : "합 두 곳에 표식을 놓아요", w / 2, y, TC);
            int[] best = new int[3];
            likeliest(spread(hold[0], way[0]), best);
            boolean easy = level() == EASY;
            for (int i = 0; i < SUMS; i++) {
                int x = 6 + i % 6 * 38, cy = y + 16 + i / 6 * 22, n = i + 1;
                boolean mine = me && (mark[0][0] == n || mark[0][1] == n);
                g.setColor(mine ? Ui.ACCENT : Ui.CARD);
                g.fillRoundRect(x + 1, cy + 1, 36, 20, 6, 6);
                if (easy && (n == best[0] || n == best[1] || n == best[2])) {
                    g.setColor(GOOD);
                    frame(g, x + 1, cy + 1, 36, 20, 2);
                }
                if (phase == P_MARK && me && i == sq) {
                    g.setColor(Ui.TEXT);
                    frame(g, x, cy, 38, 22, 2);
                }
                g.setColor(mine ? Ui.INK : Ui.TEXT);
                g.drawString("" + n, x + 19, cy + 5, TC);
            }
            g.setColor(easy ? GOOD : Ui.SUB);
            g.drawString(easy ? "잘 나오는 합 " + best[0] + " " + best[1] + " " + best[2] : "주사위 눈을 보고 합을 골라요", w / 2, y + 108, TC);
            s = why == 1 ? "표식은 두 곳까지예요" : phase == P_JOIN ? "4 6 다시 짜기  5 정하기" : "2 4 6 8 칸  5 표식  * 정하기";
            color = why == 1 ? BAD : Ui.ACCENT;
        } else {
            if (shown >= 0) {
                face(g, shown, 34, y + 30, 12);
                g.setColor(Ui.TEXT);
                Arcade.bold(g, shown == 0 && me ? "내가 던졌어요" : who(shown) + " 던졌어요", w / 2, y + 2, TC);
                int x = d3 > 0 ? 66 : 82;
                face(g, x, y + 20, d1, false);
                face(g, x + 34, y + 20, d2, false);
                if (d3 > 0) face(g, x + 68, y + 20, d3, true);
                g.setColor(hit ? GOOD : Ui.SUB);
                g.drawString(hit ? "표식에 맞았어요, 1점" : d3 > 0 ? "어느 둘도 표식이 아니에요" : "합 " + (d1 + d2) + ", 빗나갔어요", w / 2, y + 56, TC);
            } else {
                g.setColor(Ui.TEXT);
                Arcade.bold(g, phase == P_END ? "모두 열 번씩 던졌어요" : who(lead) + " 먼저 던져요", w / 2, y + 2, TC);
                int most = 0, ly = y + 22;
                for (int o = 0; o < P; o++) most = Math.max(most, pts[o]);
                for (int o = 0; phase == P_END && o < P && ly < y + 80; o++) {
                    if (extra[o] < 0) continue;
                    boolean kept = pts[o] == most;
                    g.setColor(kept ? GOOD : BAD);
                    g.drawString(seat(o) + (kept ? ": 건 2점을 지켰어요" : ": 건 2점을 잃었어요"), w / 2, ly, TC);
                    ly += lineH + 2;
                }
            }
            table.paintRumours(g, y + 82, lineH);
            if (phase == P_END) {
                s = "내 점수는 " + fin[0] + "점이에요";
                color = Ui.TEXT;
            } else if (extra[0] >= 0) {
                s = "덤 주사위와도 합을 맞춰요";
            } else if (pts[0] < STAKE) {
                s = "2점이 되면 덤 주사위를 뽑을 수 있어요";
                color = why == 2 ? BAD : Ui.SUB;
            } else {
                s = "5 덤 주사위 뽑기 (2점 걸기)";
                color = Ui.ACCENT;
            }
        }
        // what is the person's: its two dice (a gap where the halves join), its marks and points, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        for (int i = 0; i < 4; i++) {
            int at = WAYS[way[0]][i], x = 10 + i * (HW + 2) + (i > 1 ? 16 : 0);
            half(g, x, my + 4, hold[0][at]);
            if (me && phase <= P_TRADE) {
                if (free(0, hold[0][at]) < 1) { // promised away: a bar under it
                    g.setColor(WARN);
                    g.fillRect(x + 8, my + 4 + HH, HW - 16, 2);
                }
                if (at == cur && phase == P_TRADE && !pact.talking()) {
                    g.setColor(Ui.ACCENT);
                    frame(g, x - 1, my + 3, HW + 2, HH + 2, 2);
                }
            }
        }
        g.setColor(Ui.TEXT);
        g.drawString(marks(0) == 0 ? "표식 없음" : "표식 " + (mark[0][0] > 0 ? mark[0][0] + " " : "") + (mark[0][1] > 0 ? "" + mark[0][1] : ""), 12, my + 27, TL);
        g.drawString(extra[0] >= 0 ? "덤 " + EXTRA_NAME[extra[0]] + "  " + fin[0] + "점" : fin[0] + "점", w - 12, my + 27, TR);
        if (!me) s = null;
        if (s != null) {
            g.setColor(color);
            g.drawString(s, w / 2, my + 42, TC);
        }
        if (!table.paintOver(g, this, top, bottom, fin, "점")) pact.paint(g, Table.boardTop(top), bottom);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "주사위 둘을 열 번 던져요", "두 눈의 합이 내 표식 수면", "1점을 얻어요", "던지기 전에 주사위를 고치고", "합 두 곳에 표식을 놓아요", "점수가 가장 많으면 이겨요"},
            {"갈라지는 주사위", "주사위는 반쪽 둘로 갈라져요", "반쪽 하나에 눈이 셋이에요", "아무 반쪽 둘이나 붙이면", "주사위 하나가 돼요", "같은 눈이 겹치면", "그 합이 더 자주 나와요"},
            {"맞바꾸기", "던지기 전에 친구와", "반쪽을 하나씩 맞바꿔요", "* 로 말을 걸어 약속해요", "말은 세 번 걸 수 있어요", "약속은 한꺼번에 치러요", "약속을 깨는 친구도 있어요"},
            {"덤 주사위", "한 판에 한 번, 2점을 걸고", "덤 주사위를 뽑을 수 있어요", "눈은 3 4 5 나 4 5 6 이에요", "세 주사위 중 어느 둘이든", "합이 표식 수면 점수예요", "1등을 못 하면 2점을 잃어요"},
            {"키와 시간", "4 6 줄 반쪽, * 말 걸기", "5 로 맞바꾸기를 마쳐요", "4 6 다시 짜기, 5 정하기", "2 4 6 8 칸, 5 표식, * 정하기", "던지는 동안 5 는 덤 주사위예요", "# 점수판, 0 소문", "맞바꾸기 30초, 나머지 20초예요"},
        };
    }

    /** Two dice opened out: each is two halves side by side. */
    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        int[] kinds = {0, 3, 1, 2};
        for (int i = 0; i < 4; i++) half(g, cx - 106 + i * (HW + 2) + (i > 1 ? 16 : 0), y, kinds[i]);
        return HH + 4;
    }
}
