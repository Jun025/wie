/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 두 마을 도둑 (G68), the person and seven bots: a big village of five and a small one of three, and one of
 * the eight is the thief (it may be the person). Everyone starts with ten gold, the thief with none. Ten rounds.
 * By day each village votes one of its own out (level votes: the seed draws). By night the thief, if it is still
 * in its village, takes one gold from everyone else who slept there. Whoever was voted out sleeps outside and
 * walks into the other village in the morning, so the villages stay five and three. After every second night
 * everyone's gold is listed without names, the most first. At the end the village without the thief has won: its
 * seats rank by gold, then the other village's. The thief is first with them if it has more gold than anyone,
 * and else stands with the last of the village that lost.
 *
 * What is hidden: who the thief is, and every seat's gold (a seat knows its own). What is public: who is in which
 * village, every vote once the votes are opened, who was sent out, and the list of numbers every second morning.
 * The seat strip carries the village and the votes only. # is that list here (the plan gives it the key), drawn
 * by this game: the table's score board would put names to the numbers, so it is never used.
 *
 * It sits on the shared table of many (Table.java) and uses promises (Pact.java), two times of speaking a day:
 * 「같이 곰에게 표 줘요」 (both vote for the seat under the person's cursor; votes are opened, so whoever went
 * back on it is seen to), 「금이 몇 개예요」 (the seat answers 「내 금은 n개예요」) and the person's own
 * 「내 금은 n개예요」, true or false. A villager bot tells its gold as it is, whatever it is like: it has
 * nothing to hide. The thief bot never does, whatever it is like. A number that was said is held against the
 * next list: a lie is found out when no number on the list could be that seat's by then (between the number
 * and one less for every night since), and then the seat that heard it trusts the liar two less and doubts it
 * as much as three robbed nights. What was true is never found out. Trust weighs in whether a promise is taken
 * (Pact's own reckoning); a vote goes by nights and lies found out only: with trust in the vote too, a thief that
 * kept cheap promises was voted for less (measured, 1000 rounds).
 *
 * What a bot reads: where everyone is and was, the opened votes, and of the hidden things only its own gold: a
 * night it lost one, the thief slept in its village; a night it lost none, nobody it slept beside is the thief
 * (learn()). Never who the thief is, never another seat's gold, and not the list either except to hold a number
 * it was told against it. 쉬움 votes at random and does not speak. 보통 adds up doubt (two for every seat beside
 * it on a night that cost it gold: the plan's bot, and no more) and votes for the most doubted of its village.
 * 어려움 also strikes out for good everyone a quiet night clears and everyone who was elsewhere on a night it was
 * robbed, and catches at once a number that cannot be: a seat that slept beside it on robbed nights and still
 * claims the gold of one who lost less, or a number lower than any villager can have by that day. Taking doubt
 * off for quiet nights at 보통 too was measured and dropped: a table of 보통 then sent the thief out eight nights
 * in ten and the thief was first 5 rounds in 100.
 * The thief bot knows what it is and what it took: 쉬움 votes at random and names any number from six to ten,
 * 보통 votes for whoever drew the most votes the day before and says nine or ten (ten on the first day), 어려움
 * also points at whoever slept beside it on the most robbed nights (the one the others doubt too) and tells each
 * asker exactly the number that asker's own nights allow. A bot takes a vote together when the seat named is one
 * it wants out as much as any, and proposes one for the seat it wants out the most.
 *
 * Decided here, where the plan's G68 section leaves it open: the round ends after the tenth morning, so whoever
 * is sent out on the last day ends in the other village; the thief needs more gold than everyone, not as much;
 * a vote is 12 s and then goes to the seat the cursor is on, which starts on the seat the person's own nights
 * point at (the seed picks among equals); the board notes under each face what the person's nights say of it
 * (how many robbed nights beside it, or 아님 once a quiet night cleared it).
 */

import javax.microedition.lcdui.Graphics;

final class VillageThief extends Game implements Pact.Host {
    static final int P = 8, ROUNDS = 10, BIG = 0, SMALL = 1, START = 10;
    static final int[] SIZE = {5, 3};
    static final String[] VILLAGE = {"큰 마을", "작은 마을"}, SHORT = {"큰", "작"};
    static final int P_DAY = 0, P_VOTE = 1, P_OPEN = 2, P_SHOW = 3, P_NIGHT = 4, P_MORN = 5, P_LIST = 6, P_REVEAL = 7, P_END = 8;
    static final int J_TALK = 0, J_PLAN = 1, J_LEARN = 2;
    /** Ticks: a vote, the last vote left open, who goes out, the night, the morning, the list, and the end: the thief's name comes NAME_T into it, the gold GOLD_T. */
    static final int VOTE_T = 120, SEEN_T = 8, SHOW_T = 22, NIGHT_T = 22, MORN_T = 12, LIST_T = 30, REVEAL_T = 80, NAME_T = 20, GOLD_T = 45, TALKS = 2;
    /** Bots stop asking each other at this many promises, so the person's own always fit (Pact.MAX). */
    static final int BOT_ASKS = Pact.MAX - ROUNDS * TALKS;
    /** The person's 「내 금은 n개예요」: a = the number, b = 1 when it is the false one. */
    static final int CLAIM = Pact.SPARE;
    /** Doubt: a robbed night beside a seat, a lie found out; and what a cleared seat is worth to 어려움. */
    static final int ROBBED = 2, LIED = 6, CLEARED = -50;

    final Table table = new Table(P);
    final Pact pact = new Pact(this, this, P);
    /** For the checks: a muted seat makes and takes no promise and is told nothing. Never reset. */
    final boolean[] mute = new boolean[P];
    /** Hidden to the end: who the thief is, and every seat's gold (a seat knows its own). */
    int thief;
    final int[] gold = new int[P];
    /** Public: the village of each seat, its vote once opened, the votes it drew, who was sent out of each village (-1 = nobody yet). */
    final int[] vil = new int[P], vote = new int[P], got = new int[P], out = new int[2];
    /** The bots' votes, fixed before the person's and hidden until all are opened. */
    final int[] plan = new int[P];
    /** Each seat's own: whether last night cost it a gold. */
    final boolean[] lost = new boolean[P];
    /** What each seat keeps of its own nights about every other: doubt, robbed nights spent beside it, and whether a quiet night cleared it. */
    final int[][] sus = new int[P][P], met = new int[P][P];
    final boolean[][] clear = new boolean[P][P];
    /** The numbers last listed, the most first, and after which night (0 = the start). */
    final int[] list = new int[P];
    int listAt;
    /** Per promise: the round its number is of, and the gold the seat that told it really had. */
    final int[] born = new int[Pact.MAX], was = new int[Pact.MAX];
    /** The seats by finishing place, for the last screen. */
    final int[] order = new int[P];
    int phase, round, wait, job, jobSeat, cv, stolen;
    boolean listUp, planned;

    int id() {
        return 68;
    }

    int tags() {
        return tags(ROLE, 0, BUNDLE2);
    }

    String name() {
        return "두 마을 도둑";
    }

    int seats() {
        return P;
    }

    private static void house(Graphics g, int x, int y, int w, int color) {
        g.setColor(color);
        g.fillTriangle(x - 1, y, x + w, y, x + w / 2, y - 6);
        g.fillRect(x, y, w, 6);
    }

    void icon(Graphics g, int cx, int cy) {
        house(g, cx - 10, cy - 3, 11, Ui.HUE[1]);
        house(g, cx + 2, cy - 3, 8, Ui.HUE[5]);
        g.setColor(Ui.ACCENT);
        g.fillArc(cx - 4, cy + 3, 8, 8, 0, 360);
        g.setColor(Ui.INK);
        g.fillRect(cx - 4, cy + 5, 8, 2);
    }

    void begin() {
        table.clear();
        pact.begin();
        int[] seats = new int[P];
        for (int s = 0; s < P; s++) seats[s] = s;
        for (int i = P - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = seats[i];
            seats[i] = seats[j];
            seats[j] = t;
        }
        for (int i = 0; i < P; i++) vil[seats[i]] = i < SIZE[BIG] ? BIG : SMALL;
        thief = rnd.nextInt(1000) % P;
        for (int s = 0; s < P; s++) {
            gold[s] = s == thief ? 0 : START;
            vote[s] = plan[s] = -1;
            got[s] = order[s] = 0;
            lost[s] = false;
            for (int o = 0; o < P; o++) {
                sus[s][o] = met[s][o] = 0;
                clear[s][o] = false;
            }
        }
        for (int p = 0; p < Pact.MAX; p++) born[p] = was[p] = 0;
        out[BIG] = out[SMALL] = -1;
        round = wait = job = jobSeat = cv = stolen = 0;
        listUp = planned = false;
        sorted();
        listAt = 0;
        startRound();
    }

    // ---- what is counted ----
    boolean isOut(int s) {
        return s == out[BIG] || s == out[SMALL];
    }

    private int lvl(int s) {
        return bot[s] < 0 ? HARD : bot[s];
    }

    /** The seat village {@code v} sends out: the one its votes name the most; of seats named alike the seed picks ({@code r}). */
    int sentOut(int v, int r) {
        int most = -1, ties = 0;
        for (int s = 0; s < P; s++) {
            if (vil[s] != v) continue;
            if (got[s] > most) {
                most = got[s];
                ties = 1;
            } else if (got[s] == most) {
                ties++;
            }
        }
        int k = r % ties;
        for (int s = 0; s < P; s++) if (vil[s] == v && got[s] == most && k-- == 0) return s;
        return -1;
    }

    /** The night: the thief, unless it sleeps outside, takes one gold from everyone else who sleeps in its village and has any. Returns how many it took. */
    int steal() {
        int n = 0;
        for (int s = 0; s < P; s++) lost[s] = false;
        if (isOut(thief)) return 0;
        for (int s = 0; s < P; s++) {
            if (s == thief || vil[s] != vil[thief] || isOut(s) || gold[s] == 0) continue;
            gold[s]--;
            gold[thief]++;
            lost[s] = true;
            n++;
        }
        return n;
    }

    /** The morning: the two who slept outside walk into the other village, so five and three stay five and three. */
    void morning() {
        vil[out[BIG]] = SMALL;
        vil[out[SMALL]] = BIG;
    }

    /** Everyone's gold into the list, the most first: the numbers and nothing of whose they are. */
    private void sorted() {
        for (int s = 0; s < P; s++) list[s] = gold[s];
        for (int i = 1; i < P; i++) for (int j = i; j > 0 && list[j] > list[j - 1]; j--) {
            int t = list[j];
            list[j] = list[j - 1];
            list[j - 1] = t;
        }
    }

    /** Whether a seat that said {@code n} could be on the list {@code nights} nights later: a number from n down to one less a night. */
    boolean fits(int n, int nights) {
        for (int i = 0; i < P; i++) if (list[i] <= n && list[i] >= n - nights) return true;
        return false;
    }

    /** The list goes up, and every number that was said is held against it: a lie that fits no number on it is found out. */
    void publish() {
        sorted();
        listAt = round + 1;
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE) continue;
            int k = Pact.kind(pact.offer[p]);
            if (k == CLAIM) {
                if (Pact.b(pact.offer[p]) == 0 || fits(Pact.a(pact.offer[p]), round - born[p] + 1)) pact.settle(p, true, true);
                else found(p);
            } else if (k == Pact.TELL && pact.told[p] >= 0) {
                if (pact.told[p] == was[p] || fits(pact.told[p], round - born[p] + 1)) pact.check(p, pact.told[p]);
                else found(p);
            }
        }
    }

    /** The number of promise p is found to be a lie: the seat that heard it trusts the liar two less and doubts it more. */
    private void found(int p) {
        int f = pact.from[p], t = pact.to[p];
        if (Pact.kind(pact.offer[p]) == CLAIM) {
            pact.settle(p, false, true);
            sus[t][f] += LIED;
        } else {
            pact.check(p, -1);
            sus[f][t] += LIED;
            if (pact.person(f)) table.rumour(seat(t) + "의 금 이야기는 거짓이었어요");
        }
    }

    boolean thiefFirst() {
        for (int s = 0; s < P; s++) if (s != thief && gold[s] >= gold[thief]) return false;
        return true;
    }

    /** Where a seat stands, more is ahead: the village without the thief before the other, then by gold. The thief stands with the last of its village. */
    private int rank(int s) {
        if (s != thief) return (vil[s] != vil[thief] ? 100 : 0) + gold[s];
        int low = 1000;
        for (int o = 0; o < P; o++) if (o != thief && vil[o] == vil[thief]) low = Math.min(low, gold[o]);
        return low;
    }

    int place(int seat) {
        if (seat == thief && thiefFirst()) return 1;
        int p = 1, mine = rank(seat);
        for (int o = 0; o < P; o++) if (o != thief && rank(o) > mine) p++;
        return p;
    }

    String note(int seat) {
        return (seat == thief ? "도둑 " : "금 ") + gold[seat] + "개" + (bot[seat] < 0 ? "" : " " + Pact.TEMPERS[pact.temper[seat]]);
    }

    int score() {
        return gold[0];
    }

    String scoreText(int v) {
        return "금 " + v + "개";
    }

    String round() {
        return Math.min(round + 1, ROUNDS) + "/" + ROUNDS;
    }

    // ---- a round ----
    private void startRound() {
        for (int s = 0; s < P; s++) {
            vote[s] = plan[s] = -1;
            table.say(s, null);
            table.seal(s, false);
        }
        out[BIG] = out[SMALL] = -1;
        planned = listUp = false;
        phase = P_DAY;
        pact.phase(TALKS);
        job = J_TALK;
        busy = true;
    }

    /** The bots' work: by day their promises and then each one's vote, a seat a call; by night what each seat makes of it, a seat a call. */
    boolean think() {
        if (job == J_TALK) {
            if (pact.think()) {
                job = J_PLAN;
                jobSeat = 0;
            }
            return false;
        }
        if (job == J_LEARN) {
            learn(jobSeat++);
            return jobSeat >= P;
        }
        while (jobSeat < P && bot[jobSeat] < 0) jobSeat++;
        if (jobSeat < P) {
            plan[jobSeat] = decide(jobSeat, rnd.nextInt(1000));
            table.seal(jobSeat, true);
            jobSeat++;
            return false;
        }
        planned = true;
        int r = rnd.nextInt(1000), p = word(0);
        cv = p >= 0 ? Pact.a(pact.offer[p]) : pick(0, r, -1); // where the cursor starts, and where the vote goes if the time runs out
        phase = P_VOTE;
        if (bot[0] < 0) clock(VOTE_T);
        else open();
        return true;
    }

    // ---- the bots: each reads its own nights, its own promises, and what is public ----
    /**
     * What seat {@code s} makes of the night. It reads whether it lost a gold itself, and who slept where (public). The
     * thief reads what it took. Nothing of who the thief is unless it is the thief, nothing of another seat's gold.
     */
    void learn(int s) {
        if (isOut(s)) return; // it slept outside and saw nothing
        boolean robber = s == thief, hit = robber ? stolen > 0 : lost[s];
        if (!robber && !hit && gold[s] == 0) return; // nothing to lose: a quiet night says nothing
        for (int o = 0; o < P; o++) {
            if (o == s) continue;
            boolean beside = vil[o] == vil[s] && !isOut(o);
            if (robber) {
                if (beside && lost[o]) met[s][o]++;
            } else if (hit) {
                if (beside) {
                    met[s][o]++;
                    sus[s][o] += ROBBED;
                } else {
                    clear[s][o] = true;
                }
            } else if (beside) {
                clear[s][o] = true;
            }
        }
    }

    /**
     * How strongly seat {@code s} wants seat {@code o} out. A villager: its doubt; 어려움 never the seats its own nights
     * cleared. The thief: whoever the others point at already (last day's votes are public), and at 어려움 whoever
     * slept beside it on the most robbed nights.
     */
    int want(int s, int o) {
        int l = lvl(s);
        if (l == EASY) return 0;
        if (s == thief) return got[o] + (l == HARD ? 2 * met[s][o] : 0);
        if (l == HARD && clear[s][o]) return CLEARED;
        return sus[s][o];
    }

    /** The seat of its village that {@code s} wants out the most, never {@code but}; of seats wanted alike the seed picks ({@code r}). */
    int pick(int s, int r, int but) {
        int best = -100000, ties = 0;
        for (int o = 0; o < P; o++) {
            if (o == s || o == but || vil[o] != vil[s]) continue;
            int w = want(s, o);
            if (w > best) {
                best = w;
                ties = 1;
            } else if (w == best) {
                ties++;
            }
        }
        int k = ties == 0 ? 0 : r % ties;
        for (int o = 0; o < P; o++) if (o != s && o != but && vil[o] == vil[s] && want(s, o) == best && k-- == 0) return o;
        return -1;
    }

    /** The latest standing promise to vote that seat {@code s} is in, -1 if none. */
    int word(int s) {
        for (int p = pact.np - 1; p >= 0; p--)
            if (pact.state[p] == Pact.LIVE && Pact.kind(pact.offer[p]) == Pact.VOTE && (pact.from[p] == s || pact.to[p] == s)) return p;
        return -1;
    }

    /** Bot {@code s}'s vote. A promise it means to keep binds it; one it means to break sends its vote anywhere else. */
    int decide(int s, int r) {
        int p = word(s);
        if (p < 0) return pick(s, r, -1);
        int x = Pact.a(pact.offer[p]);
        return pact.keeps(p, s) ? x : pick(s, r, x);
    }

    /** The number the thief gives seat {@code to} (and the person's false line). The thief at 어려움: what a villager who slept beside that seat on the same nights would have. */
    int fake(int s, int to, int r) {
        if (s != thief) return gold[s] == START ? START - 1 : gold[s] + 1;
        int l = lvl(s);
        return l == EASY ? 6 + r % 5 : l == NORMAL ? START - Math.min(round, r % 2) : Math.max(0, START - met[s][to]);
    }

    private boolean asked(int f, int t) {
        for (int p = 0; p < pact.np; p++) if (pact.from[p] == f && pact.to[p] == t && Pact.kind(pact.offer[p]) == Pact.TELL) return true;
        return false;
    }

    // ---- the promises (Pact.Host) ----
    public int offers(int from, int to, int[] o) {
        if (from == to || mute[from] || mute[to]) return 0;
        int k = 0;
        if (pact.person(from)) {
            if (phase != P_VOTE) return 0;
            if (vil[to] == vil[0] && cv != to) o[k++] = Pact.offer(Pact.VOTE, cv, 0);
            o[k++] = Pact.offer(Pact.TELL, 0, 0);
            o[k++] = Pact.offer(CLAIM, gold[0], 0);
            int lie = fake(0, to, 0);
            if (lie != gold[0]) o[k++] = Pact.offer(CLAIM, lie, 1);
            return k;
        }
        if (phase != P_DAY || lvl(from) == EASY || pact.np >= BOT_ASKS) return 0; // a bot speaks as the day begins
        int x = pick(from, 0, -1);
        if (vil[to] == vil[from] && x != to && want(from, x) > 0) o[k++] = Pact.offer(Pact.VOTE, x, 0);
        if (!pact.person(to) && !asked(from, to)) o[k++] = Pact.offer(Pact.TELL, from, 0);
        return k;
    }

    /**
     * A vote together is worth keeping when the seat named is the one this seat wants out anyway, and worth breaking
     * when it wants another more; 어려움 will not name a seat its nights cleared. The thief gains from any vote that is
     * not on itself. Asking a number costs nothing; a number the person says is heard out.
     */
    public int gain(int seat, int other, boolean asker, int offer, boolean keep) {
        int k = Pact.kind(offer);
        if (k == CLAIM) return keep ? 1 : 0;
        if (k == Pact.TELL) return asker ? (keep ? 1 : 0) : seat == thief ? (keep ? 0 : 2) : keep ? 1 : 0;
        if (lvl(seat) == EASY) return 0;
        if (seat == thief) return keep ? 1 : 0;
        int w = want(seat, Pact.a(offer)), top = want(seat, pick(seat, 0, -1));
        if (keep) return w >= top ? 1 : w <= CLEARED ? -3 : -2;
        return w >= top ? 0 : 1;
    }

    public void apply(int p) {
        int k = Pact.kind(pact.offer[p]), f = pact.from[p], t = pact.to[p];
        born[p] = round;
        if (k == Pact.VOTE) {
            int x = Pact.a(pact.offer[p]);
            if (phase > P_VOTE || x == f || x == t || vil[f] != vil[x] || vil[t] != vil[x]) { // answered a day late and the three are no longer together
                pact.state[p] = Pact.OFF;
                return;
            }
            if (!planned) return; // the bots fix their votes after the talk
            if (bot[f] >= 0) plan[f] = decide(f, rnd.nextInt(1000));
            if (bot[t] >= 0) plan[t] = decide(t, rnd.nextInt(1000));
            if (bot[0] < 0 && (f == 0 || t == 0)) cv = x;
            return;
        }
        int teller = k == CLAIM ? f : t, hearer = k == CLAIM ? t : f, n = k == CLAIM ? Pact.a(pact.offer[p]) : pact.told[p];
        if (n < 0) return;
        was[p] = gold[teller];
        if (k == CLAIM && phase == P_DAY) born[p]--; // taken a day late: the number was last day's
        // 어려움 knows a number that cannot be: more than is left after the nights it lost gold with that seat beside it, or less than a villager can have by now
        boolean cannot = lvl(hearer) == HARD && hearer != thief && (n > START - met[hearer][teller] || n < START - round);
        if (k == CLAIM) pact.told[p] = cannot ? 0 : 1; // what the seat answers (say())
        if (pact.person(hearer)) table.rumour(seat(teller) + ": 내 금은 " + n + "개예요");
        if (cannot) found(p);
    }

    public String say(int offer, int told) {
        int k = Pact.kind(offer);
        if (k == Pact.VOTE) return "같이 " + seat(Pact.a(offer)) + "에게 표 줘요";
        if (k == Pact.TELL) return told < 0 ? "금이 몇 개예요" : "내 금은 " + told + "개예요";
        return told < 0 ? "내 금은 " + Pact.a(offer) + "개예요 (" + (Pact.b(offer) == 0 ? "참" : "거짓") + ")" : told == 1 ? "그렇군요" : "그럴 리가 없어요";
    }

    /** A villager tells its gold whatever it is like: it has nothing to hide. The thief never does: it names a villager's number. */
    public int tell(int seat, int offer, boolean truth, int r) {
        return seat != thief ? gold[seat] : fake(seat, Pact.a(offer), r);
    }

    /** Who asked whom its gold is left out: the bots ask every day, and the lines would push who was sent out off the twelve that are kept. */
    public void rumour(String text) {
        if (!text.endsWith("물었어요")) table.rumour(text);
    }

    // ---- the votes are opened, the night, the morning ----
    private void open() {
        for (int s = 0; s < P; s++) if (bot[s] >= 0) vote[s] = plan[s];
        time = full = 0;
        if (pact.talking()) pact.ui = Pact.U_NONE; // the vote is in: the talk goes with it
        table.seal(0, true);
        table.open();
        phase = P_OPEN;
        sound(Sound.MOVE);
    }

    /** Every vote is open: each village sends one seat out, and the promises to vote are held against the votes. */
    private void resolve() {
        for (int s = 0; s < P; s++) got[s] = 0;
        for (int s = 0; s < P; s++) got[vote[s]]++;
        out[BIG] = sentOut(BIG, rnd.nextInt(1000));
        out[SMALL] = sentOut(SMALL, rnd.nextInt(1000));
        for (int p = 0; p < pact.np; p++) {
            if (pact.state[p] != Pact.LIVE || Pact.kind(pact.offer[p]) != Pact.VOTE) continue;
            int x = Pact.a(pact.offer[p]);
            pact.settle(p, vote[pact.from[p]] == x, vote[pact.to[p]] == x);
        }
        for (int s = 0; s < P; s++) table.say(s, got[s] + "표");
        table.rumour((round + 1) + "낮 " + pact.with(out[BIG]) + " " + who(out[SMALL]) + " 나갔어요");
        phase = P_SHOW;
        wait = SHOW_T;
        sound(isOut(0) ? Sound.BAD : Sound.TOGGLE);
    }

    private void night() {
        table.shut();
        stolen = steal();
        for (int s = 0; s < P; s++) table.say(s, isOut(s) ? "밖" : null);
        phase = P_NIGHT;
        wait = NIGHT_T;
        job = J_LEARN;
        jobSeat = 0;
        busy = true;
        if (bot[0] < 0) sound(lost[0] ? Sound.BAD : Sound.GOOD);
    }

    private void next() {
        if (++round < ROUNDS) {
            startRound();
            return;
        }
        int k = 0;
        for (int p = 1; p <= P; p++) for (int s = 0; s < P; s++) if (place(s) == p) order[k++] = s;
        for (int s = 0; s < P; s++) table.say(s, bot[s] < 0 ? null : Pact.TEMPERS[pact.temper[s]]);
        out[BIG] = out[SMALL] = -1;
        listUp = table.all = false;
        pact.ui = Pact.U_NONE;
        phase = P_REVEAL;
        wait = REVEAL_T;
        sound(Sound.BIG);
    }

    // ---- the person ----
    /** The next seat of the person's village after {@code from}, going {@code step}. */
    private int mate(int from, int step) {
        for (int i = 1; i < P; i++) {
            int s = ((from + step * i) % P + P) % P;
            if (s != 0 && vil[s] == vil[0]) return s;
        }
        return from;
    }

    private void cast() {
        vote[0] = cv;
        open();
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase >= P_REVEAL) return;
        if (listUp) { // the list is up: # shuts it, nothing else is heard
            if (code == '#') listUp = false;
            return;
        }
        if (pact.key(code, act)) return;
        if (table.all || code == '0') {
            table.key(code);
            return;
        }
        if (code == '#') {
            listUp = true;
        } else if (phase == P_VOTE) {
            if (act == LEFT || act == RIGHT) {
                cv = mate(cv, act == LEFT ? -1 : 1);
                sound(Sound.MOVE);
            } else if (act == FIRE) {
                cast();
            }
        }
    }

    void tick() {
        pact.tick();
        if (phase == P_VOTE) {
            if (timeUp()) cast(); // out of time: the seat the cursor is on
        } else if (phase == P_OPEN) {
            if (table.opened() < P) {
                if (table.opening()) wait = SEEN_T;
                for (int s = 0; s < table.opened(); s++) table.say(s, seat(vote[s]));
            } else if (--wait <= 0) {
                resolve();
            }
        } else if (phase == P_SHOW) {
            if (--wait <= 0) night();
        } else if (phase == P_NIGHT) {
            if (--wait <= 0) {
                morning();
                for (int s = 0; s < P; s++) table.say(s, null);
                phase = P_MORN;
                wait = MORN_T;
            }
        } else if (phase == P_MORN) {
            if (--wait > 0) return;
            if (round % 2 == 0) {
                next();
                return;
            }
            publish(); // after every second night
            phase = P_LIST;
            wait = LIST_T;
            sound(Sound.TOGGLE);
        } else if (phase == P_LIST) {
            if (--wait <= 0) next();
        } else if (phase == P_REVEAL) {
            if (wait == REVEAL_T - NAME_T) table.lit(thief);
            if (--wait <= 0) {
                phase = P_END;
                over = true;
            }
        }
    }

    // ---- painting ----
    private static final int[] TINT = {Ui.HUE[1], Ui.HUE[5]};

    private void chip(Graphics g, int x, int y, String text, int fill, int ink) {
        Ui.pill(g, x, y, 13, 14, fill);
        g.setColor(ink);
        g.drawString(text, x + 6, y + 1, TC);
    }

    /** 「곰이었어요」 / 「토끼였어요」. */
    private String wasIt(int s) {
        String n = seat(s);
        return n + ((n.charAt(n.length() - 1) - 0xAC00) % 28 != 0 ? "이었어요" : "였어요");
    }

    /** The two villages with who is in them, and under each face what the person's own nights say of it (or the votes it drew); then who is outside. */
    private void paintBoard(Graphics g, int y, int w, boolean me) {
        boolean night = phase == P_NIGHT;
        for (int v = 0; v < 2; v++) {
            int x = v == BIG ? 4 : 150, pw = v == BIG ? 142 : 86, k = 0;
            Ui.panel(g, x, y, pw, 58);
            g.setColor(TINT[v]);
            Arcade.bold(g, VILLAGE[v], x + 6, y + 4, TL);
            for (int s = 0; s < P; s++) {
                if (vil[s] != v || night && isOut(s)) continue;
                int cx = x + 15 + k++ * 28, cy = y + 30;
                boolean going = phase == P_SHOW && isOut(s);
                if (going) Ui.pill(g, cx - 13, cy - 13, 27, 39, Ui.BAD_BG);
                face(g, s, cx, cy, 8);
                if (me && phase == P_VOTE && s == cv && !pact.talking()) {
                    g.setColor(Ui.ACCENT);
                    frame(g, cx - 14, cy - 14, 28, 41, 2);
                }
                String memo = phase == P_SHOW ? got[s] + "표" : s == 0 ? "나" : clear[0][s] ? "아님" : met[0][s] > 0 ? met[0][s] + "번" : null;
                if (memo == null) continue;
                g.setColor(phase == P_SHOW ? (going ? BAD : Ui.TEXT) : s == 0 ? Ui.ACCENT : clear[0][s] ? Ui.FAINT : WARN);
                g.drawString(memo, cx, cy + 12, TC);
            }
        }
        Ui.panel(g, 4, y + 61, w - 8, 20);
        g.setColor(Ui.SUB);
        g.drawString("밖", 10, y + 65, TL);
        if (out[BIG] >= 0 && phase >= P_SHOW && phase <= P_MORN) {
            if (night) {
                face(g, out[BIG], 36, y + 71, 7);
                face(g, out[SMALL], 54, y + 71, 7);
            }
            g.setColor(Ui.TEXT);
            g.drawString(night ? "두 사람은 밖에서 자요" : phase == P_SHOW ? pact.with(out[BIG]) + " " + who(out[SMALL]) + " 나가요" : "서로 반대쪽 마을로 들어갔어요", night ? 68 : 28, y + 65, TL);
        } else {
            g.setColor(Ui.FAINT);
            g.drawString("표를 가장 많이 받으면 나가요", 28, y + 65, TL);
        }
        String s, more = table.rumours() > 0 ? table.rumour(table.rumours() - 1) : null;
        int color = Ui.SUB;
        if (phase == P_VOTE) {
            s = me ? "내보낼 사람에게 표를 줘요" : "모두 표를 정하고 있어요";
            if (me) color = Ui.ACCENT;
        } else if (phase == P_OPEN) {
            s = "표를 하나씩 열어요";
        } else if (phase == P_SHOW) {
            s = (round + 1) + "번째 밤이 와요";
        } else if (night && isOut(0)) {
            s = thief == 0 ? "밖에 있어서 못 훔쳤어요" : "밖에서 자서 금은 그대로예요";
            more = "밤사이 일은 알 수 없어요";
        } else if (night && thief == 0) {
            s = "밤사이 금 " + stolen + "개를 훔쳤어요";
            more = "같은 마을 모두에게서 하나씩이에요";
            color = Ui.ACCENT;
        } else if (night) {
            s = lost[0] ? "밤사이 내 금이 1개 줄었어요" : "밤사이 내 금은 그대로예요";
            more = lost[0] ? "도둑이 우리 마을에 있었어요" : "함께 있던 사람은 도둑이 아니에요";
            color = lost[0] ? BAD : GOOD;
        } else {
            s = phase == P_DAY ? "낮이 됐어요" : "아침이에요";
        }
        g.setColor(color);
        g.drawString(s, w / 2, y + 85, TC);
        if (more != null) {
            g.setColor(Ui.SUB);
            g.drawString(more, w / 2, y + 99, TC);
        }
    }

    /** The end: first who it might have been, then the thief and the village that won, then everyone's gold with names. */
    private void paintReveal(Graphics g, int y, int w) {
        int t = phase == P_END ? REVEAL_T : REVEAL_T - wait;
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "도둑을 밝혀요", w / 2, y, TC);
        if (t < NAME_T) {
            for (int s = 0; s < P; s++) face(g, s, 22 + s * 28, y + 36, 8);
            g.setColor(Ui.SUB);
            g.drawString("도둑은 누구였을까요", w / 2, y + 58, TC);
            return;
        }
        Ui.pill(g, 6, y + 15, w - 12, 22, Ui.ACCENT_BG);
        face(g, thief, 22, y + 26, 8);
        g.setColor(Ui.ACCENT);
        Arcade.bold(g, "도둑은 " + wasIt(thief), 38, y + 20, TL);
        g.setColor(Ui.TEXT);
        g.drawString("금 " + gold[thief] + "개", w - 12, y + 20, TR);
        g.setColor(GOOD);
        g.drawString("도둑이 없는 " + VILLAGE[1 - vil[thief]] + "이 이겼어요", w / 2, y + 40, TC);
        if (t < GOLD_T) return;
        for (int i = 0; i < P; i++) {
            int s = order[i], x = 6 + i / 4 * 116, ry = y + 55 + i % 4 * 16;
            face(g, s, x + 8, ry + 6, 5);
            g.setColor(s == thief ? Ui.ACCENT : Ui.TEXT);
            g.drawString(seat(s), x + 20, ry, TL);
            g.setColor(Ui.SUB);
            g.drawString(SHORT[vil[s]] + " " + gold[s] + "개", x + 110, ry, TR);
        }
    }

    /** # : the numbers last listed, the most first, and nothing of whose they are. */
    private void paintList(Graphics g, int top, int bottom) {
        int x = 8, w = Table.WIDTH - 16, y = top + 2, h = bottom - top - 8, mid = Table.WIDTH / 2;
        Ui.pill(g, x - 2, y - 2, w + 4, h + 7, Ui.LINE);
        Ui.card(g, x, y, w, h);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "금 목록", mid, y + 6, TC);
        g.setColor(Ui.SUB);
        g.drawString(listAt == 0 ? "처음에 가진 금이에요" : listAt + "번째 밤이 지난 아침이에요", mid, y + lineH + 14, TC);
        g.drawString("누구 것인지는 알 수 없어요", mid, y + 2 * lineH + 16, TC);
        for (int i = 0; i < P; i++) {
            int cx = x + 32 + i % 4 * 53, cy = y + 64 + i / 4 * 34;
            Ui.pill(g, cx - 22, cy, 44, 26, Ui.RAISED);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, list[i] + "개", cx, cy + 7, TC);
        }
        g.setColor(Ui.ACCENT);
        g.drawString("지금 내 금은 " + gold[0] + "개예요", mid, y + 140, TC);
        g.setColor(Ui.SUB);
        g.drawString("목록은 두 밤마다 새로 떠요", mid, y + 156, TC);
        g.drawString(listUp ? "# 을 누르면 닫혀요" : "잠시 뒤에 닫혀요", mid, y + h - lineH - 6, TC);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        boolean me = bot[0] < 0, end = phase >= P_REVEAL;
        table.paint(g, top);
        for (int s = 0; s < P; s++) { // every seat's village at its face's side, or that it is outside
            int[] c = table.cell(s, top);
            if (isOut(s) && phase == P_NIGHT) chip(g, c[0] + 3, c[1] + 4, "밖", Ui.RAISED, Ui.TEXT);
            else chip(g, c[0] + 3, c[1] + 4, SHORT[vil[s]], TINT[vil[s]], Ui.INK);
        }
        int y = Table.boardTop(top) + 2, my = Table.mineTop(bottom);
        if (end) paintReveal(g, y, w);
        else paintBoard(g, y, w, me);
        // what is the person's: its gold, what it is, what the keys do now
        Ui.panel(g, 4, my + 1, w - 8, Table.MINE_H - 4);
        face(g, 0, 18, my + 12, 7);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "내 금 " + gold[0] + "개", 30, my + 6, TL);
        g.setColor(thief == 0 ? Ui.ACCENT : Ui.SUB);
        g.drawString(thief == 0 ? "나는 도둑" : "나는 주민", 104, my + 6, TL);
        if (me && phase == P_VOTE) {
            g.setColor(Ui.SUB);
            g.drawString("말 " + pact.talks + "번", w - 10, my + 6, TR);
        }
        String info, keys;
        if (end) {
            boolean known = phase == P_END || REVEAL_T - wait >= GOLD_T;
            info = known ? "나는 " + place(0) + "등이에요" : "누가 도둑이었을까요";
            keys = known ? (vil[0] != vil[thief] ? "우리 마을이 이겼어요" : thief == 0 ? "금으로 겨뤘어요" : "우리 마을이 졌어요") : "열 번의 밤이 지났어요";
        } else if (me && phase == P_VOTE) {
            info = "표 줄 사람: " + seat(cv);
            keys = "4 6 사람  5 표  * 말 걸기  # 금";
        } else {
            info = (round + 1) + "번째 " + (phase == P_NIGHT ? "밤" : phase > P_NIGHT ? "아침" : "낮") + ", " + (phase == P_NIGHT && isOut(0) ? "밖" : VILLAGE[vil[0]]) + "에 있어요";
            keys = "# 금 목록  0 소문";
        }
        g.setColor(Ui.TEXT);
        g.drawString(info, w / 2, my + 23, TC);
        g.setColor(me && phase == P_VOTE ? Ui.ACCENT : Ui.SUB);
        g.drawString(keys, w / 2, my + 39, TC);
        if (end) return;
        if (listUp || phase == P_LIST) paintList(g, top, bottom);
        else if (!table.paintOver(g, this, top, bottom, got, "표")) pact.paint(g, Table.boardTop(top), bottom); // the talk stays under the seats it is with
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "큰 마을에 다섯, 작은 마을에 셋", "여덟 가운데 하나가 도둑이에요", "모두 금 열 개로 시작하고", "도둑만 빈손으로 시작해요", "열 번의 낮과 밤이 지난 뒤", "도둑이 없는 마을이 이겨요"},
            {"낮과 밤", "낮에는 마을마다 표를 모아", "한 사람을 밖으로 내보내요", "밤에 도둑은 같은 마을 모두에게서", "금을 하나씩 훔쳐요", "밖에서 잔 사람은 아침에", "반대쪽 마을로 들어가요"},
            {"도둑을 찾아요", "밤사이 내 금이 줄었다면", "도둑이 우리 마을에 있었어요", "그대로라면 함께 있던 사람은", "도둑이 아니에요", "얼굴 아래에 금이 준 밤 수와", "아님 표시가 적혀요"},
            {"순위", "이긴 마을에서 금이 많은 순", "그다음이 진 마을이에요", "도둑은 금이 누구보다 많으면", "함께 1등이고 아니면 꼴찌예요", "도둑이 밖에서 잔 밤에는", "아무도 금을 잃지 않아요"},
            {"말 걸기", "낮마다 두 번 말을 걸어요", "고른 사람에게 같이 표를 주자거나", "금이 몇 개인지 물어봐요", "내 금을 참이나 거짓으로 말해요", "거짓말은 금 목록과 안 맞으면", "들켜서 믿음을 잃어요"},
            {"키와 시간", "4 6 사람 고르기, 5 표 주기", "* 말 걸기, 0 들은 소문", "# 은 이름 없는 금 목록이에요", "목록은 두 밤마다 새로 떠요", "표는 12초 안에 줘요", "늦으면 고른 사람에게 가요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 1) return 0;
        for (int v = 0; v < 2; v++) {
            int x = v == BIG ? cx - 108 : cx + 32, pw = v == BIG ? 134 : 76;
            Ui.panel(g, x, y, pw, 38);
            for (int i = 0; i < SIZE[v]; i++) face(g, v == BIG ? i : i + 5, x + 14 + i * 26, y + 13, 7);
            g.setColor(TINT[v]);
            g.drawString(VILLAGE[v], x + pw / 2, y + 24, TC);
        }
        return 42;
    }
}
