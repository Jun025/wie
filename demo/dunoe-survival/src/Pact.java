/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * Promises between seats: what a game of alliances shares with every other one. One person plays with bots, so
 * talk is not typed: the person picks a seat and one of the offers the game lists for it, and the bot answers by
 * what it is like. A game that uses this holds one Pact and gives it a Host: which offers a seat may make
 * (offers), what a seat reckons it gets from one (gain) and what a standing promise does on the board (apply),
 * with the words for them (say), what a seat tells when asked (tell) and where rumours go (rumour).
 *
 * A bot is one of four temperaments, dealt from the round's seed (the level sets the mix, MIX) and shown on the
 * result card:
 *   의리형  keeps what it promised. Once someone breaks a promise to it, it takes nothing from that seat again.
 *   계산형  keeps a promise only while keeping gains it at least as much as breaking (Host.gain, both ways).
 *   눈치형  stands with the biggest crowd: of its standing promises it keeps those whose partner has the most
 *           standing promises (partners level with each other are both kept), and an offer from a seat with a
 *           crowd is easier for it to take.
 *   변덕형  breaks a promise by a number drawn from the seed when the promise was made (FICKLE in a hundred).
 * A seat's trust in another runs from -3 to +3: a promise kept +1, broken -2, a gift +1, a lie found out -2.
 * An offer is taken when gain + TRUST_W x trust + the temperament's leaning is 0 or more; at -1 the answer is
 * 「조금 있다 답할게요」 and the seat answers for good when the next stretch of talk begins (phase()).
 *
 * Everything is whole numbers, and every draw is from the round's seed (Game.rnd), in key(), tick() and think()
 * only: the same seed and the same keys make the same promises with the same outcomes (Game.java, rule 1).
 * What the bots settle between themselves is a job (think(), one seat a call), never a tick's work (rule 2).
 * Left out on purpose: free text, whispers, taking things. Only promises a game lists exist.
 */

import java.util.Random;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

final class Pact {
    static final int LOYAL = 0, CALC = 1, WIND = 2, FICKLE = 3;
    static final String[] TEMPERS = {"의리형", "계산형", "눈치형", "변덕형"};
    /** Of ten seats, how many are of each temperament, by level. */
    static final int[][] MIX = {{5, 2, 2, 1}, {3, 3, 2, 2}, {2, 4, 2, 2}};
    /** The kinds of offer; a game uses the ones that mean something in it. */
    static final int TOGETHER = 1, APART = 2, VOTE = 3, TELL = 4, SWAP = 5, SPARE = 6, GIFT = 7, SAVE = 8;
    static final int NO = 0, YES = 1, LATER = 2;
    /** A promise is: put to the person (a window is up), to be answered later, standing, kept, broken, or turned down. */
    static final int ASKED = 0, WAITING = 1, LIVE = 2, KEPT = 3, BROKEN = 4, OFF = 5;
    static final int TRUST_MAX = 3, TRUST_W = 2, FICKLE_BREAKS = 40, MAX = 64, LINES = 6;
    /** In a hundred, by level: how often a bot makes an offer in a stretch of talk, and what share of what happens gets round. */
    static final int[] PROPOSES = {45, 40, 35}, RUMOURS = {90, 60, 30};
    /** Ticks: how long an offer to the person waits for an answer (it is then turned down), and how long an answer stays up. */
    static final int WINDOW_T = 100, SAY_T = 25;
    static final int U_NONE = 0, U_SEAT = 1, U_OFFER = 2, U_SAY = 3, U_IN = 4;

    /** What a game gives the frame. */
    interface Host {
        /** The offers seat {@code from} may make to seat {@code to} now, into {@code out}: how many (LINES at the most, 0 = it has nothing to say to it). */
        int offers(int from, int to, int[] out);

        /**
         * What {@code seat} reckons it gets from {@code offer} with {@code other}: by keeping it ({@code keep}) or by going
         * back on it. {@code asker}: the seat is the one who made the offer. A whole number, 0 = nothing either way. It may
         * read only what that seat knows: never what another seat hides.
         */
        int gain(int seat, int other, boolean asker, int offer, boolean keep);

        /** Promise {@code p} has come to stand, or what was asked has been told: what that does on the board (the pact's from, to, offer, told say which). */
        void apply(int p);

        /** {@code told} < 0: the offer as a line. Else the answer to a TELL: what was told. */
        String say(int offer, int told);

        /** TELL: what {@code seat} says when asked: the truth, or a lie picked with {@code r} (0 ~ 99, from the seed). */
        int tell(int seat, int offer, boolean truth, int r);

        /** Something got round the table. */
        void rumour(String text);
    }

    static int offer(int kind, int a, int b) {
        return kind | a << 4 | b << 12;
    }

    static int kind(int offer) {
        return offer & 15;
    }

    static int a(int offer) {
        return offer >> 4 & 255;
    }

    static int b(int offer) {
        return offer >> 12 & 255;
    }

    private final Game game;
    private final Host host;
    final int n;
    final int[] temper, kept, broke;
    final int[][] trust;
    final boolean[][] grudge;
    /** The promises of the round, in the order they were asked: who asked whom what, how it stands, the number drawn for it, what was told (-1 = nothing). */
    final int[] from = new int[MAX], to = new int[MAX], offer = new int[MAX], state = new int[MAX], roll = new int[MAX], told = new int[MAX];
    int np;
    /** The promise the last ask() made, -1 if it made none. */
    int last = -1;
    /** What the person has left: times to speak in this stretch of talk, and greetings (GIFT) in this round. */
    int talks, gifts;
    private int jobSeat;
    /** The person's talking: what is up, the seat and the line chosen, the offers listed, ticks left, the promise in the window, the answer shown and whose it is. */
    int ui, uSeat, uRow, uN, uLeft, uP, uWho;
    final int[] uOffers = new int[LINES];
    String uText;
    private final int[] buf = new int[LINES];

    /** The frame for {@code game}, which is also (or brings) its {@code host}, with {@code seats} seats: more than Game.seats() when some only talk. */
    Pact(Game game, Host host, int seats) {
        this.game = game;
        this.host = host;
        n = seats;
        temper = new int[n];
        kept = new int[n];
        broke = new int[n];
        trust = new int[n][n];
        grudge = new boolean[n][n];
    }

    /** A new round: temperaments from the seed, nobody trusting or doubting anybody. Call from Game.begin(). */
    void begin() {
        Random r = game.rnd;
        int[] mix = MIX[game.level()];
        for (int s = 0; s < n; s++) {
            int k = r.nextInt(10), t = 0;
            while (k >= mix[t]) k -= mix[t++];
            temper[s] = t;
            kept[s] = broke[s] = 0;
            for (int o = 0; o < n; o++) {
                trust[s][o] = 0;
                grudge[s][o] = false;
            }
        }
        np = talks = gifts = 0;
        last = -1;
        jobSeat = n;
        ui = U_NONE;
        uSeat = uRow = uN = uLeft = uP = uWho = 0;
        uText = null;
    }

    boolean person(int s) {
        return s == 0 && game.bot[0] < 0;
    }

    /** Seat {@code who}'s trust in {@code whom} moves by {@code by} and stays within TRUST_MAX either way. A game's own reasons to trust go through here too (a favour, a lie found out). */
    void bump(int who, int whom, int by) {
        trust[who][whom] = Math.max(-TRUST_MAX, Math.min(TRUST_MAX, trust[who][whom] + by));
    }

    /** Seat {@code who} was let down by {@code whom}: a loyal seat bears a grudge, and takes nothing from that seat again. */
    void resent(int who, int whom) {
        if (temper[who] == LOYAL) grudge[who][whom] = true;
    }

    /** How many stand with seat {@code s}: itself, the promises it has standing, and the greetings it gave. */
    int crowd(int s) {
        int c = 1;
        for (int p = 0; p < np; p++)
            if ((from[p] == s || to[p] == s) && (state[p] == LIVE || state[p] == KEPT && kind(offer[p]) == GIFT)) c++;
        return c;
    }

    private static boolean closed(String name) {
        return (name.charAt(name.length() - 1) - 0xAC00) % 28 != 0;
    }

    /** "토끼와" / "곰과": the seat as the one something is done with. */
    String with(int s) {
        String name = game.seat(s);
        return name + (closed(name) ? "과" : "와");
    }

    /** Always draws, so that what gets round never changes what is drawn next; {@code always} = everyone sees this happen. */
    private void rumour(String text, boolean always) {
        if (game.rnd.nextInt(100) < RUMOURS[game.level()] || always) host.rumour(text);
    }

    // ---- asking and answering ----
    /**
     * Seat {@code f} puts {@code o} to seat {@code t}. A bot answers YES, NO or LATER (it answers for good at the next
     * phase()). Put to the person it opens a window and the answer is LATER until a key or the clock gives it; a second
     * offer while a window is up is turned down unseen.
     */
    int ask(int f, int t, int o) {
        int r = game.rnd.nextInt(100);
        last = -1;
        if (np == MAX) return NO;
        int p = last = np++;
        from[p] = f;
        to[p] = t;
        offer[p] = o;
        roll[p] = r;
        told[p] = -1;
        if (kind(o) == TELL && !person(f)) rumour(game.who(f) + " " + game.seat(t) + "에게 물었어요", true);
        if (person(t)) {
            if (ui == U_IN) {
                state[p] = OFF;
                return NO;
            }
            state[p] = ASKED;
            ui = U_IN;
            uP = p;
            uLeft = WINDOW_T;
            return LATER;
        }
        state[p] = ASKED;
        return answer(p);
    }

    /** What the asked seat is inclined to before it reckons anything: by its temperament. */
    int leaning(int t, int f, int r) {
        return temper[t] == LOYAL ? 1 : temper[t] == CALC ? 0 : temper[t] == WIND ? crowd(f) - 2 : r % 3 - 1;
    }

    private int answer(int p) {
        int f = from[p], t = to[p];
        int sum = grudge[t][f] ? -99 : host.gain(t, f, false, offer[p], true) + TRUST_W * trust[t][f] + leaning(t, f, roll[p]);
        if (sum == -1 && state[p] != WAITING) {
            state[p] = WAITING;
            return LATER;
        }
        if (sum < 0) {
            state[p] = OFF;
            return NO;
        }
        stand(p);
        return YES;
    }

    /** Promise {@code p} comes to stand. A gift is given and done with; what was asked is told at once, the truth if the seat keeps its word. */
    private void stand(int p) {
        int f = from[p], t = to[p], k = kind(offer[p]);
        state[p] = LIVE;
        if (k == GIFT) {
            bump(t, f, 1);
            state[p] = KEPT;
        } else if (k == TELL) {
            if (!person(t)) told[p] = host.tell(t, offer[p], keeps(p, t), roll[p]);
        } else if (!person(f) && !person(t)) {
            rumour(game.who(f) + " " + with(t) + " 약속했어요", false);
        }
        host.apply(p);
    }

    /**
     * Whether bot {@code s} does what promise {@code p} has it do, as things stand. Nothing is drawn here, so asking
     * again while nothing has changed answers the same.
     */
    boolean keeps(int p, int s) {
        int partner = s == to[p] ? from[p] : to[p];
        if (temper[s] == LOYAL) return true;
        if (temper[s] == CALC) return host.gain(s, partner, s == from[p], offer[p], true) >= host.gain(s, partner, s == from[p], offer[p], false);
        if (temper[s] == FICKLE) return (s == to[p] ? roll[p] : (roll[p] * 37 + 11) % 100) >= FICKLE_BREAKS;
        int mine = crowd(partner);
        for (int q = 0; q < np; q++) {
            if (q == p || state[q] != LIVE || from[q] != s && to[q] != s) continue;
            int other = crowd(s == to[q] ? from[q] : to[q]);
            if (other > mine) return false; // a bigger crowd elsewhere
        }
        return true;
    }

    /**
     * Promise {@code p} is over: whether the one who asked and the one who was asked each did what it said. Trust
     * follows, a loyal seat that was let down bears a grudge, and a broken word may get round.
     */
    void settle(int p, boolean fromKept, boolean toKept) {
        if (state[p] != LIVE) return;
        int f = from[p], t = to[p];
        state[p] = fromKept && toKept ? KEPT : BROKEN;
        bump(t, f, fromKept ? 1 : -2);
        bump(f, t, toKept ? 1 : -2);
        for (int side = 0; side < 2; side++) {
            int who = side == 0 ? f : t, whom = side == 0 ? t : f;
            if (side == 0 ? fromKept : toKept) {
                kept[who]++;
                continue;
            }
            broke[who]++;
            resent(whom, who);
            rumour(game.who(who) + " " + with(whom) + "의 약속을 깼어요", false);
        }
    }

    /** What promise {@code p} told is held against {@code truth}: told true, the asker trusts the teller more; a lie found out costs it. */
    void check(int p, int truth) {
        if (state[p] != LIVE || told[p] < 0) return;
        boolean honest = told[p] == truth;
        state[p] = honest ? KEPT : BROKEN;
        bump(from[p], to[p], honest ? 1 : -2);
        if (honest) kept[to[p]]++;
        else broke[to[p]]++;
    }

    // ---- what a game does to a promise and to the talk besides asking and settling ----
    // A game calls these and never writes state[], ui, trust[][] or grudge[][] itself (../check-direct-calls.sh reads the
    // games for it): what they hold to is in one place, and ../test/PactCheck.java checks it there.
    /**
     * Promise {@code p} falls away: it can no longer be kept, or it came to stand too late to mean anything. It is turned
     * down as it stands. Nobody kept it and nobody broke it: the counts and the trust stay as they are.
     */
    void lapse(int p) {
        state[p] = OFF;
    }

    /**
     * A promise that stands without having been asked for (a debt the game's rule makes), written as it stands:
     * {@code f} holds {@code t} to {@code o}. {@code roll} is the number drawn for it, by the game and before this is
     * called, so that a full list draws the same. Returns the promise, -1 if no more can be kept.
     */
    int owed(int f, int t, int o, int roll) {
        if (np == MAX) return -1;
        int p = np++;
        from[p] = f;
        to[p] = t;
        offer[p] = o;
        state[p] = LIVE;
        this.roll[p] = roll;
        told[p] = -1;
        return p;
    }

    /** The person's own 말 걸기 shuts (who, what). An offer put to the person stays up, and so does an answer on show. */
    void closeAsking() {
        if (ui == U_SEAT || ui == U_OFFER) ui = U_NONE;
    }

    /**
     * The talk is over for now: the person's 말 걸기 shuts, and an offer put to the person and not answered is turned
     * down with its window. An answer on show stays its ticks. No promise is left «put to the person» without a
     * window: that one could never be answered.
     */
    void closeTalk() {
        if (ui == U_IN) state[uP] = OFF;
        if (ui != U_SAY) ui = U_NONE;
    }

    /** Nothing of the talk stays on screen (a round's last screen): as closeTalk(), and an answer on show goes too. */
    void closeAll() {
        if (ui == U_IN) state[uP] = OFF;
        ui = U_NONE;
    }

    // ---- a stretch of talk ----
    /**
     * A new stretch of talk: the person may speak {@code talks} times, an offer still waiting on the person is turned
     * down, whoever said 「조금 있다 답할게요」 answers, and the bots' dealings among themselves are opened as a job:
     * the game sets busy and calls think() until it is true.
     */
    void phase(int talks) {
        this.talks = talks;
        if (ui == U_IN) state[uP] = OFF;
        ui = U_NONE;
        for (int p = 0; p < np; p++) {
            if (state[p] != WAITING) continue;
            int a = answer(p);
            if (person(from[p])) say(to[p], a == YES ? (told[p] >= 0 ? host.say(offer[p], told[p]) : "좋아요") : "싫어요");
        }
        jobSeat = 0;
    }

    /** One slice of the bots' dealings: one seat makes up its mind. True when every seat has. */
    boolean think() {
        while (jobSeat < n && person(jobSeat)) jobSeat++;
        if (jobSeat >= n) return true;
        int s = jobSeat++;
        Random r = game.rnd;
        int go = r.nextInt(100), pick = r.nextInt(n - 1);
        int t = (s + 1 + pick) % n;
        if (go < PROPOSES[game.level()]) {
            int k = host.offers(s, t, buf), best = -1;
            for (int i = 0; i < k; i++) if (best < 0 || host.gain(s, t, true, buf[i], true) > host.gain(s, t, true, buf[best], true)) best = i;
            if (best >= 0 && host.gain(s, t, true, buf[best], true) > 0) ask(s, t, buf[best]);
        }
        return jobSeat >= n;
    }

    // ---- the person ----
    private void say(int who, String text) {
        uWho = who;
        uText = text;
        ui = U_SAY;
        uLeft = SAY_T;
    }

    /** The next seat after {@code s} the person has something to say to, going {@code step} (+1 or -1); -1 if there is none. */
    private int reach(int s, int step) {
        for (int i = 1; i < n; i++) {
            int t = ((s + step * i) % n + n) % n;
            if (t != 0 && host.offers(0, t, buf) > 0) return t;
        }
        return -1;
    }

    /**
     * A key, if it is the frame's: true when it was. * opens 말 걸기 (4 6 who, 5, then 2 8 what, 5) and closes it. While an
     * offer to the person is up, 5 takes it and # turns it down. With nothing up, or only an answer, the key is the game's.
     */
    boolean key(int code, int act) {
        if (ui == U_IN) {
            if (act == Game.FIRE) reply(true);
            else if (code == '#') reply(false);
            return true;
        }
        if (ui == U_SEAT || ui == U_OFFER) {
            if (code == '*') {
                ui = U_NONE;
            } else if (ui == U_SEAT) {
                if (act == Game.LEFT || act == Game.RIGHT) {
                    int t = reach(uSeat, act == Game.LEFT ? -1 : 1);
                    if (t > 0) uSeat = t;
                } else if (act == Game.FIRE) {
                    uN = host.offers(0, uSeat, uOffers);
                    uRow = 0;
                    if (uN > 0) ui = U_OFFER;
                }
            } else if (act == Game.UP || act == Game.DOWN) {
                uRow = (uRow + (act == Game.UP ? uN - 1 : 1)) % uN;
            } else if (act == Game.LEFT || act == Game.RIGHT) {
                ui = U_SEAT;
            } else if (act == Game.FIRE) {
                speak();
            }
            return true;
        }
        if (code != '*' || !person(0) || talks + gifts == 0) return false;
        int t = uSeat > 0 && uSeat < n && host.offers(0, uSeat, buf) > 0 ? uSeat : reach(0, 1);
        if (t > 0) {
            uSeat = t;
            ui = U_SEAT;
        }
        return true;
    }

    private void speak() {
        int o = uOffers[uRow];
        if (kind(o) == GIFT ? gifts == 0 : talks == 0) {
            say(uSeat, "더 말할 수 없어요");
            return;
        }
        if (kind(o) == GIFT) gifts--;
        else talks--;
        int a = ask(0, uSeat, o);
        say(uSeat, a == LATER ? "조금 있다 답할게요" : a == NO ? "싫어요" : last >= 0 && told[last] >= 0 ? host.say(o, told[last]) : "좋아요");
    }

    private void reply(boolean yes) {
        ui = U_NONE;
        if (state[uP] != ASKED) return;
        if (yes) stand(uP);
        else state[uP] = OFF;
    }

    /** One tick: an offer to the person runs out (turned down), an answer goes away. */
    void tick() {
        if (ui == U_IN && --uLeft <= 0) reply(false);
        else if (ui == U_SAY && --uLeft <= 0) ui = U_NONE;
    }

    /** Whether the talk has the screen: the game holds its own cursor still meanwhile. */
    boolean talking() {
        return ui == U_SEAT || ui == U_OFFER || ui == U_IN;
    }

    // ---- painting ----
    /** What the frame has up, over the board between {@code top} and {@code bottom}. */
    void paint(Graphics g, int top, int bottom) {
        if (ui == U_NONE) return;
        int w = Table.WIDTH, lineH = game.lineH;
        Font f = Font.getDefaultFont();
        if (ui == U_SAY) { // one line: whose answer, and the answer
            int tw = f.stringWidth(uText) + 36, x = (w - tw) / 2, y = bottom - 2 * lineH - 24;
            Ui.pill(g, x, y, tw, lineH + 10, Ui.PAPER);
            Game.face(g, uWho, x + 14, y + lineH / 2 + 5, 7);
            g.setColor(Ui.INK);
            g.drawString(uText, x + 28, y + 5, Game.TL);
            return;
        }
        // The 말 걸기 window's height is what is in it: the title, the faces and the name (2 lines and 48), the offer lines
        // (the chosen one's floor ends 3 px above where the next would begin), then the key line 2 px under that floor
        // and 6 px over the card's end. An offer to the person keeps the height it had: two lines' worth of answer.
        int rows = ui == U_OFFER ? uN : 0;
        int ch = ui == U_IN ? 5 * lineH + 58 : 3 * lineH + 53 + rows * (lineH + 6), x = 8, cw = w - 16, y = top + Math.max(4, (bottom - top - ch) / 2);
        Ui.pill(g, x - 2, y - 2, cw + 4, ch + 7, Ui.LINE);
        Ui.card(g, x, y, cw, ch);
        if (ui == U_IN) { // an offer to the person
            int who = from[uP];
            Game.face(g, who, x + 22, y + 18, 9);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, game.who(who) + " 말을 걸어요", x + 40, y + 11, Game.TL);
            g.setColor(Ui.TEXT);
            g.drawString(host.say(offer[uP], -1), w / 2, y + lineH + 26, Game.TC);
            Ui.bar(g, x + 14, y + 2 * lineH + 34, cw - 28, uLeft, WINDOW_T, Ui.ACCENT);
            int by = y + ch - lineH - 20;
            Ui.button(g, w / 2 - 94, by, 88, lineH, "5 좋아요", true);
            Ui.button(g, w / 2 + 6, by, 88, lineH, "# 싫어요", false);
            return;
        }
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "말 걸기", x + 12, y + 8, Game.TL);
        g.setColor(Ui.SUB);
        g.drawString("남은 " + talks + "번" + (gifts > 0 ? "  인사 " + gifts + "번" : ""), x + cw - 12, y + 8, Game.TR);
        // who: the seats that can be spoken to, the chosen one in the middle of up to seven
        int[] seats = new int[n];
        int ns = 0, at = 0;
        for (int s = 1; s < n; s++) {
            if (host.offers(0, s, buf) == 0) continue;
            if (s == uSeat) at = ns;
            seats[ns++] = s;
        }
        int show = Math.min(7, ns), first = Math.max(0, Math.min(at - show / 2, ns - show)), fy = y + lineH + 26;
        for (int i = 0; i < show; i++) {
            int s = seats[first + i], cx = w / 2 + (2 * i - show + 1) * 15;
            if (s == uSeat) Ui.pill(g, cx - 13, fy - 13, 27, 27, ui == U_SEAT ? Ui.ACCENT : Ui.RAISED);
            Game.face(g, s, cx, fy, 8);
        }
        g.setColor(Ui.TEXT);
        Arcade.bold(g, game.seat(uSeat), w / 2, fy + 16, Game.TC);
        int ry = fy + lineH + 22;
        for (int i = 0; i < rows; i++, ry += lineH + 6) {
            if (i == uRow) Ui.pill(g, x + 8, ry - 3, cw - 16, lineH + 6, Ui.RAISED);
            g.setColor(i == uRow ? Ui.TEXT : Ui.SUB);
            g.drawString(host.say(uOffers[i], -1), w / 2, ry, Game.TC);
        }
        g.setColor(Ui.SUB);
        g.drawString(ui == U_SEAT ? "4 6 누구  5 고르기  * 닫기" : "2 8 무엇  5 말하기  * 닫기", w / 2, y + ch - lineH - 6, Game.TC);
    }
}
