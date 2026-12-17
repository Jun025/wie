/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 보석 나눠 먹기 (G44), the person and seven bots, each starting with three gems. Eight rounds, each with four
 * gems on the table and a lead that moves on a seat a round, so everyone leads once. From the lead on, each
 * seat picks one of four in secret (큰 패, 작은 패, 지킴이, 줍는 이) and then says which it picked: the say is
 * public and may be a lie. When all have spoken the picks are opened, from the last to speak back to the lead.
 *
 * Sharing: of the two bands (큰 패, 작은 패) the one with more seats shares the four gems out evenly, each of
 * its seats getting the whole part. If the two bands are level, none in both counted, the keepers (지킴이) share
 * them the same way. Whatever a sharing leaves over (all four when it is the keepers' turn and there is no
 * keeper) goes to the gleaners (줍는 이), shared the same way; what that leaves is lost. A seat that got nothing
 * this round and had lied gives one gem back (none if it has none). Most gems after eight rounds wins.
 *
 * The plan reads «the rest is not had» for the band and «what is left goes to the gleaners»: here the rest of
 * the band's (or the keepers') sharing is what is left, so three in the bigger band get one each and the
 * fourth gem is the gleaners'. A band of five or more gets nothing, and all four gems are left.
 *
 * The bots have the four temperaments of Pact.java, dealt from the seed in the same mix (shown on the result
 * card), and a temperament is how a bot lies: 의리형 never; 계산형 when what it picked paid in three tries
 * of four (then it names the pick's opposite); 눈치형 says what most before it said, when its pick paid in
 * half its tries (쉬움 tries nothing: half the time); 변덕형 lies forty times in a hundred. What a bot picks:
 * 쉬움 anything. 보통 and 어려움 try the round out a few times (8 and 24) with the seats still to come picking
 * anything, and take what paid most. 보통 takes every say before it as true; 어려움 trusts a say by how often
 * that seat was seen lying when earlier rounds were opened. A bot reads the says and what earlier rounds
 * opened: never a pick that is still face down (../../test/GemShareCheck has the numbers).
 */

import javax.microedition.lcdui.Graphics;

final class GemShare extends Game {
    static final int P = 8, ROUNDS = 8, GEMS = 4, START = 3;
    static final int BIG = 0, SMALL = 1, GUARD = 2, PICKER = 3, ROLES = 4;
    static final String[] ROLE = {"큰 패", "작은 패", "지킴이", "줍는 이"}, SHORT = {"큰패", "작패", "지킴", "줍기"};
    static final int P_TURN = 0, P_OPEN = 1, P_SHOW = 2, P_END = 3;
    static final int TURN_T = 150, BOT_T = 6, OPEN_T = 5, SHOW_T = 40;
    /** How many times a bot tries the round out, by level, and how many of them one think() does; in a hundred, how often 변덕형 lies and a 눈치형 of 쉬움 goes with the crowd. */
    static final int[] TRIES = {0, 8, 24};
    static final int SLICE = 4, FICKLE_LIES = Pact.FICKLE_BREAKS, WIND_ECHOES = 50;

    final Table table = new Table(P);
    final int[] temper = new int[P];
    /** Per seat: the gems, the pick and the say of this round (-1 = not yet), what the round gave, the gem given back, how often it was seen lying. */
    final int[] gems = new int[P], choice = new int[P], claim = new int[P], got = new int[P], fine = new int[P], caught = new int[P];
    /** Per pick: how many opened so far are it, and what each of its seats got when the round was shared out. */
    final int[] shown = new int[ROLES], each = new int[ROLES];
    /** The person's rounds: what each gave, -1 for a gem given back. */
    final int[] mine = new int[ROUNDS];
    /** A bot's trying out: tries left, what each pick paid in all and how often it paid at all; scratch for one try. */
    final int[] sum = new int[ROLES], hit = new int[ROLES], tally = new int[ROLES], part = new int[ROLES];
    int jobLeft;
    int lead, round, phase, at, wait, step, cv, cs, opened;

    int id() {
        return 44;
    }

    int tags() {
        return tags(SENSE, 0, BUNDLE2);
    }

    String name() {
        return "보석 나눠 먹기";
    }

    int seats() {
        return P;
    }

    static void gem(Graphics g, int cx, int cy, int r) {
        g.setColor(Ui.HUE[7]);
        g.fillTriangle(cx - r, cy - 1, cx + r, cy - 1, cx, cy - r);
        g.fillTriangle(cx - r, cy - 1, cx + r, cy - 1, cx, cy + r + 1);
    }

    void icon(Graphics g, int cx, int cy) {
        gem(g, cx - 5, cy - 4, 5);
        gem(g, cx + 5, cy - 4, 5);
        gem(g, cx - 5, cy + 6, 5);
        gem(g, cx + 5, cy + 6, 5);
    }

    /** A number below {@code n} from the seed. */
    private int roll(int n) {
        return rnd.nextInt(1000 * n) % n;
    }

    void begin() {
        table.clear();
        int[] mix = Pact.MIX[level()];
        for (int s = 0; s < P; s++) { // the temperaments, as Pact deals them
            int k = rnd.nextInt(10), t = 0;
            while (k >= mix[t]) k -= mix[t++];
            temper[s] = t;
            gems[s] = START;
            caught[s] = 0;
        }
        for (int r = 0; r < ROUNDS; r++) mine[r] = 0;
        lead = roll(P);
        round = 0;
        cv = cs = BIG;
        startRound();
    }

    /** The seat that is {@code i}th to speak this round: the lead moves on a seat a round. */
    int order(int i) {
        return (lead + round + i) % P;
    }

    private void startRound() {
        for (int s = 0; s < P; s++) {
            choice[s] = claim[s] = -1;
            got[s] = fine[s] = 0;
            table.seal(s, false);
            table.say(s, gems[s] + "개");
        }
        for (int c = 0; c < ROLES; c++) shown[c] = each[c] = sum[c] = hit[c] = tally[c] = part[c] = 0;
        at = opened = step = jobLeft = 0;
        time = full = 0;
        phase = P_TURN;
        startTurn();
    }

    private void startTurn() {
        int cur = order(at);
        table.lit(cur);
        if (bot[cur] >= 0) { // a bot: it makes up its mind at once (a job), and speaks a moment later
            for (int c = 0; c < ROLES; c++) sum[c] = hit[c] = 0;
            jobLeft = TRIES[bot[cur]];
            wait = BOT_T;
            busy = true;
        } else {
            step = 0;
            clock(TURN_T);
        }
    }

    // ---- the rule ----
    /** What each seat of a pick gets, into {@code each}, when {@code n} seats picked each of the four. */
    static void split(int[] n, int[] each) {
        each[BIG] = each[SMALL] = each[GUARD] = each[PICKER] = 0;
        int left = GEMS;
        if (n[BIG] != n[SMALL]) { // the bigger band shares the gems out
            int w = n[BIG] > n[SMALL] ? BIG : SMALL;
            each[w] = GEMS / n[w];
            left = GEMS - each[w] * n[w];
        } else if (n[GUARD] > 0) { // level, or nobody in either: the keepers do
            each[GUARD] = GEMS / n[GUARD];
            left = GEMS - each[GUARD] * n[GUARD];
        }
        if (n[PICKER] > 0) each[PICKER] = left / n[PICKER]; // what is left over is the gleaners'
    }

    /** Whether a seat that picked {@code pick}, said {@code said}, got {@code share} and holds {@code held} gems gives one back. */
    static boolean fined(int pick, int said, int share, int held) {
        return share == 0 && said != pick && held > 0;
    }

    // ---- the bots ----
    /**
     * One try of the round for the bot whose turn it is: the seats that spoke picked what they said (어려움: or, as
     * often as that seat was seen lying, something else), the seats still to come pick anything, and each of the
     * bot's four picks is paid. It reads the says and the count of lies seen: no pick that is face down.
     */
    private void tryOut(int cur) {
        for (int c = 0; c < ROLES; c++) tally[c] = 0;
        for (int i = 0; i < P; i++) {
            int s = order(i);
            if (s == cur) continue;
            if (i >= at) {
                tally[roll(ROLES)]++;
                continue;
            }
            int c = claim[s];
            if (bot[cur] == HARD && roll(round + 3) >= round - caught[s] + 2) c = (c + 1 + roll(ROLES - 1)) % ROLES;
            tally[c]++;
        }
        for (int c = 0; c < ROLES; c++) {
            tally[c]++;
            split(tally, part);
            sum[c] += part[c];
            if (part[c] > 0) hit[c]++;
            tally[c]--;
        }
    }

    /** What the bot picks once it has tried the round out: what paid most (then what paid most often), anything when it did not try. */
    private int pick(int cur) {
        int from = roll(ROLES), best = from;
        if (TRIES[bot[cur]] == 0) return from;
        for (int k = 1; k < ROLES; k++) {
            int c = (from + k) % ROLES;
            if (sum[c] > sum[best] || sum[c] == sum[best] && hit[c] > hit[best]) best = c;
        }
        return best;
    }

    /** What the bot says it picked: by its temperament. */
    private int speak(int cur) {
        int r = rnd.nextInt(3000), c = choice[cur], t = temper[cur], tries = TRIES[bot[cur]];
        if (t == Pact.CALC) return tries > 0 && hit[c] * 4 >= tries * 3 ? c ^ 1 : c; // sure enough of a share to risk it: the pick's opposite
        if (t == Pact.FICKLE) return r % 100 < FICKLE_LIES ? (c + 1 + r / 100 % (ROLES - 1)) % ROLES : c;
        if (t != Pact.WIND || (tries == 0 ? r % 100 >= WIND_ECHOES : hit[c] * 2 < tries)) return c; // 눈치형 goes with the crowd when it has a share to expect (쉬움: half the time)
        int most = c, n = 0;
        for (int k = 0; k < ROLES; k++) { // what most before it said; its own pick when that is among them
            int m = 0;
            for (int i = 0; i < at; i++) if (claim[order(i)] == k) m++;
            if (m > n || m == n && k == c) {
                n = m;
                most = k;
            }
        }
        return n == 0 ? c : most;
    }

    /** The job of the bot whose turn it is: its tries, a few a call, then its pick and its say (both kept to itself until it speaks). */
    boolean think() {
        int cur = order(at);
        if (jobLeft > 0) {
            for (int k = 0; k < SLICE && jobLeft > 0; k++, jobLeft--) tryOut(cur);
            return false;
        }
        choice[cur] = pick(cur);
        claim[cur] = speak(cur);
        return true;
    }

    // ---- a round ----
    /** The seat whose turn it is has picked and now says so: the say goes on the strip, and the turn passes on. */
    private void spoken() {
        int cur = order(at);
        table.say(cur, SHORT[claim[cur]]);
        table.seal(cur, true);
        time = full = 0;
        sound(Sound.MOVE);
        if (++at < P) {
            startTurn();
            return;
        }
        table.lit(-1);
        phase = P_OPEN;
        wait = 2 * OPEN_T;
    }

    /** The next pick is opened: the last to speak first, back to the lead. */
    private void reveal() {
        int s = order(P - 1 - opened);
        table.seal(s, false);
        table.lit(s);
        table.say(s, SHORT[choice[s]]);
        shown[choice[s]]++;
        if (claim[s] != choice[s]) caught[s]++;
        opened++;
        sound(Sound.MOVE);
    }

    /** All picks are open: the gems are shared out, and whoever got nothing and had lied gives one back. */
    void close() {
        int[] n = new int[ROLES];
        for (int s = 0; s < P; s++) n[choice[s]]++;
        split(n, each);
        if (n[BIG] != n[SMALL]) {
            int w = n[BIG] > n[SMALL] ? BIG : SMALL;
            table.rumour(ROLE[w] + " " + n[w] + (each[w] > 0 ? "명이 " + each[w] + "개씩 가졌어요" : "명은 너무 많아 못 가졌어요"));
        } else if (n[GUARD] == 0) {
            table.rumour("두 패가 같고 지킴이가 없어요");
        } else {
            table.rumour(each[GUARD] > 0 ? "두 패가 같아 지킴이가 " + each[GUARD] + "개씩 가졌어요" : "두 패가 같은데 지킴이가 너무 많아요");
        }
        if (each[PICKER] > 0) table.rumour("줍는 이가 남은 보석을 " + each[PICKER] + "개씩 주웠어요");
        for (int s = 0; s < P; s++) {
            got[s] = each[choice[s]];
            gems[s] += got[s];
            if (fined(choice[s], claim[s], got[s], gems[s])) {
                gems[s]--;
                fine[s] = 1;
                table.rumour(who(s) + " 거짓말로 1개를 냈어요");
            }
            table.say(s, fine[s] > 0 ? "거짓말" : SHORT[choice[s]] + "+" + got[s]);
        }
        mine[round] = fine[0] > 0 ? -1 : got[0];
        table.lit(-1);
        phase = P_SHOW;
        wait = SHOW_T;
        sound(got[0] > 0 ? Sound.GOOD : Sound.BAD);
    }

    void key(int code, int act) {
        if (bot[0] >= 0) return;
        if (table.key(code)) return;
        if (phase != P_TURN || order(at) != 0) return;
        int move = act == UP || act == LEFT ? ROLES - 1 : act == DOWN || act == RIGHT ? 1 : 0;
        if (move > 0) {
            if (step == 0) cv = (cv + move) % ROLES;
            else cs = (cs + move) % ROLES;
            sound(Sound.MOVE);
        } else if (act == FIRE && step == 0) { // the pick, in secret; then what to say
            choice[0] = cs = cv;
            step = 1;
            sound(Sound.TOGGLE);
        } else if (act == FIRE) {
            claim[0] = cs;
            spoken();
        }
    }

    void tick() {
        if (phase == P_TURN) {
            int cur = order(at);
            if (bot[cur] >= 0) {
                if (--wait <= 0) spoken();
            } else if (timeUp()) { // out of time: what the cursor points at, and the truth about it
                if (step == 0) choice[0] = cv;
                claim[0] = choice[0];
                spoken();
            }
        } else if (phase == P_OPEN) {
            if (--wait > 0) return;
            if (opened == P) {
                close();
                return;
            }
            reveal();
            wait = OPEN_T;
        } else if (phase == P_SHOW && --wait == 0) {
            if (round + 1 == ROUNDS) {
                for (int s = 0; s < P; s++) table.say(s, gems[s] + "개");
                phase = P_END;
                over = true;
                return;
            }
            round++;
            startRound();
        }
    }

    String round() {
        return (round + 1) + "/" + ROUNDS;
    }

    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (gems[s] > gems[seat]) p++;
        return p;
    }

    String note(int seat) {
        return "보석 " + gems[seat] + "개" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[temper[seat]]);
    }

    int score() {
        return gems[0];
    }

    String scoreText(int v) {
        return "보석 " + v + "개";
    }

    // ---- painting ----
    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, mine0 = me && phase == P_TURN && order(at) == 0;
        table.paint(g, top);
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom), first = order(0);
        face(g, first, 14, y + 7, 6);
        g.setColor(Ui.SUB);
        g.drawString(seat(first) + "부터 말해요", 26, y + 1, TL);
        for (int i = 0; i < GEMS; i++) gem(g, w - 54 + i * 14, y + 8, 5);
        y += 18;
        for (int c = 0; c < ROLES; c++) {
            int x = 3 + c * 59, pw = 56, ph = 56, said = 0;
            for (int i = 0; i < at && i < P; i++) if (claim[order(i)] == c) said++;
            Ui.panel(g, x, y, pw, ph);
            if (mine0 && c == (step == 0 ? cv : cs)) {
                g.setColor(Ui.ACCENT);
                frame(g, x - 1, y - 1, pw + 2, ph + 2, 2);
            }
            g.setColor(Ui.TEXT);
            Arcade.bold(g, ROLE[c], x + pw / 2, y + 3, TC);
            g.setColor(Ui.SUB);
            g.drawString("말 " + said + "명", x + pw / 2, y + 17, TC);
            if (phase != P_TURN) {
                g.setColor(Ui.TEXT);
                g.drawString("진짜 " + shown[c] + "명", x + pw / 2, y + 30, TC);
            } else if (me && choice[0] == c) { // the person's own pick, which only the person knows
                face(g, 0, x + pw / 2, y + 37, 5);
            }
            if (phase >= P_SHOW && shown[c] > 0) {
                g.setColor(each[c] > 0 ? GOOD : Ui.SUB);
                g.drawString(each[c] + "개씩", x + pw / 2, y + 43, TC);
            }
        }
        y += 60;
        String line;
        if (phase == P_TURN) line = mine0 ? (step == 0 ? "무엇을 고를까요" : "무엇을 골랐다고 말할까요") : who(order(at)) + " 고르고 있어요";
        else if (phase == P_OPEN) line = "마지막 사람부터 거꾸로 열어요";
        else line = "보석을 나눴어요";
        g.setColor(mine0 ? Ui.ACCENT : Ui.SUB);
        g.drawString(line, w / 2, y, TC);
        y += lineH + 2;
        for (int i = Math.max(0, table.rumours() - 2); i < table.rumours(); i++, y += lineH + 1) {
            g.setColor(i == table.rumours() - 1 ? Ui.TEXT : Ui.SUB);
            g.drawString(table.rumour(i), w / 2, y, TC);
        }
        // what is the person's: the gems, this round's pick and say, the rounds so far, what the keys do
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 보석 " + gems[0] + "개", 30, my + 6, TL);
        if (me && choice[0] >= 0 && phase != P_END) {
            g.setColor(Ui.SUB);
            g.drawString(ROLE[choice[0]] + (claim[0] >= 0 && claim[0] != choice[0] ? ", 말은 " + ROLE[claim[0]] : ""), w - 12, my + 6, TR);
        }
        for (int r = 0; r < ROUNDS; r++) {
            int x = 9 + r * 28;
            boolean done = r < round || r == round && phase >= P_SHOW;
            Ui.pill(g, x, my + 21, 26, 16, !done || mine[r] == 0 ? Ui.RAISED : mine[r] > 0 ? Ui.GOOD_BG : Ui.BAD_BG);
            g.setColor(done && mine[r] != 0 ? Ui.TEXT : Ui.SUB);
            g.drawString(!done ? "" + (r + 1) : mine[r] < 0 ? "벌" : "+" + mine[r], x + 13, my + 23, TC);
        }
        String s;
        int color = Ui.SUB;
        if (mine0) {
            s = step == 0 ? "2 8 고르기  5 정하기  # 점수" : "2 8 말할 것  5 말하기";
            color = Ui.ACCENT;
        } else if (phase == P_SHOW || phase == P_END) {
            s = fine[0] > 0 ? "못 얻고 거짓말을 해서 1개를 냈어요" : got[0] > 0 ? "보석 " + got[0] + "개를 얻었어요" : "이번에는 못 얻었어요";
            color = got[0] > 0 ? GOOD : BAD;
        } else if (phase == P_OPEN) {
            s = "진짜 고른 것이 열려요";
        } else {
            s = "차례를 기다려요";
        }
        g.setColor(color);
        g.drawString(s, w / 2, my + 41, TC);
        table.paintOver(g, this, top, bottom, gems, "개");
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "판마다 보석 네 개가 나와요", "넷 가운데 하나를 몰래 골라요", "큰 패, 작은 패", "지킴이, 줍는 이", "여덟 판 뒤 보석이", "가장 많으면 이겨요"},
            {"나누기", "사람이 많은 패가 네 개를", "똑같이 나눠 가져요", "두 패가 같으면", "지킴이들이 나눠요", "나누고 남은 보석은", "줍는 이들이 나눠요"},
            {"말하기와 거짓말", "먼저 말할 사람부터 차례로", "고르고 무엇을 골랐다고 말해요", "거짓말을 해도 돼요", "모두 말하면 마지막 사람부터", "거꾸로 진짜를 열어요"},
            {"거짓말의 값", "보석을 못 얻었는데", "거짓말까지 했다면", "보석 한 개를 내요", "보석이 없으면 안 내요", "친구마다 성향이 달라서", "거짓말이 잦은 친구도 있어요"},
            {"키와 시간", "2 8 고르기, 5 정하기", "한 번 더 2 8 로 말할 것을", "고르고 5 로 말해요", "# 점수판, 0 은 지난 일", "내 차례는 15초예요", "시간이 다 되면 참말을 해요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        Ui.panel(g, cx - 104, y, 208, 36);
        for (int i = 0; i < GEMS; i++) gem(g, cx - 90 + i % 2 * 14, y + 11 + i / 2 * 14, 5);
        g.setColor(Ui.TEXT);
        g.drawString("큰 패 셋, 작은 패 둘이면", cx + 20, y + 5, TC);
        g.setColor(Ui.ACCENT);
        g.drawString("큰 패가 1개씩, 줍는 이가 1개", cx + 20, y + 19, TC);
        return 40;
    }
}
