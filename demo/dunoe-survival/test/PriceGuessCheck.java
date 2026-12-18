/*
 * 값 눈치 보기 (G80): the rules the plan lists, checked on the game itself, what a seat can and cannot know, the
 * words written for it, and 100 seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class PriceGuessCheck {
    static int bad;
    static final int P = PriceGuess.P, GUESTS = PriceGuess.GUESTS, ITEMS = PriceGuess.ITEMS, SORTS = PriceGuess.SORTS, ROUNDS = PriceGuess.ROUNDS, BUDGET = PriceGuess.BUDGET, CAP = 200000;
    static final int SAY = PriceGuess.P_SAY, PUB = PriceGuess.P_PUB, LOOK = PriceGuess.P_LOOK, BID = PriceGuess.P_BID, OPEN = PriceGuess.P_OPEN, FOUR = PriceGuess.FOUR;
    static final int RANK = PriceGuess.RANK, PRICE = PriceGuess.PRICE;
    static final String KEY_FILE = "keys/g80-price-guess.keys";

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    static PriceGuess game(long seed, int me, int others) {
        PriceGuess g = new PriceGuess();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : others;
        g.start(seed, b);
        return g;
    }

    /** One tick, with whatever bot job stands before it done first: what a loop turn of the hub comes to. */
    static void tick(PriceGuess g) {
        if (g.busy) PlayCheck.turn(g);
        if (!g.over) PlayCheck.turn(g);
    }

    /** A key: a digit, * or #, or S for the left soft key. */
    static void press(PriceGuess g, char c) {
        if (g.busy) PlayCheck.turn(g);
        if (c == 'S') PlayCheck.key(g, 0, Game.SOFT);
        else PlayCheck.key(g, c, c == '2' ? Game.UP : c == '8' ? Game.DOWN : c == '4' ? Game.LEFT : c == '6' ? Game.RIGHT : c == '5' ? Game.FIRE : 0);
    }

    static void type(PriceGuess g, String keys) {
        for (int i = 0; i < keys.length(); i++) press(g, keys.charAt(i));
    }

    /** On to {@code phase} with no bot job open. False if the round ended first. */
    static boolean to(PriceGuess g, int phase) {
        for (int n = 0; n < CAP && !g.over; n++) {
            if (g.busy) PlayCheck.turn(g);
            if (g.phase == phase) return true;
            PlayCheck.turn(g);
        }
        return false;
    }

    static boolean toEnd(PriceGuess g) {
        for (int n = 0; n < CAP && !g.over; n++) PlayCheck.turn(g);
        return g.over;
    }

    /** A first round of bots stopped before anything opens, with the guests' prices for the thing in play and the three values laid by hand. */
    static PriceGuess laid(int[] prices, int[] values) {
        PriceGuess g = game(3, Game.EASY, Game.EASY);
        PlayCheck.turn(g); // the bots' own values: replaced below
        for (int j = 0; j < GUESTS; j++) g.price[j][g.item()] = prices[j];
        for (int s = 0; s < P; s++) g.bid[s] = values[s];
        return g;
    }

    /** On until the round in play is decided (the highest price is open), or the game is over. */
    static void decide(PriceGuess g) {
        int r = g.round;
        for (int n = 0; n < CAP && !g.over && g.round == r && !(g.phase == OPEN && g.step >= FOUR); n++) PlayCheck.turn(g);
    }

    /** The rule written again, apart from the game: from the highest price down, the first value exactly one seat wrote. */
    static int ref(int[] bid, int top) {
        for (int v = top; v >= 1; v--) {
            int n = 0, who = -1;
            for (int s = 0; s < bid.length; s++) {
                if (bid[s] != v) continue;
                n++;
                who = s;
            }
            if (n == 1) return who;
        }
        return -1;
    }

    /** Everything a painting of the game puts on screen, as text. */
    static String painted(PriceGuess g) {
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** What the round has come to, as text: the table, what each seat knows, the values and the person's choice. */
    static String state(PriceGuess g) {
        StringBuffer s = new StringBuffer();
        s.append(g.round).append('/').append(g.phase).append('/').append(g.step).append('/').append(g.winner).append('/').append(g.none).append('/').append(g.took10).append('/').append(g.pubJ).append(g.pubK).append('/').append(g.cg).append(g.ck).append('/')
            .append(g.typed).append(',').append(g.ndig).append(',').append(g.why).append(g.log).append(' ');
        for (int j = 0; j < GUESTS; j++) {
            s.append(g.purse[j]).append(':').append(g.sum[j]).append(':');
            for (int c = 0; c < SORTS; c++) s.append(g.taste[j][c]);
            for (int i = 0; i < ITEMS; i++) s.append(',').append(g.price[j][i]);
            s.append(' ');
        }
        for (int i = 0; i < ITEMS; i++) s.append(g.order[i]);
        for (int x = 0; x < P; x++) {
            s.append(' ').append(g.left[x]).append('|').append(g.pts[x]).append('|').append(g.bid[x]).append('|').append(g.lookJ[x]).append(g.lookK[x]).append('|');
            for (int j = 0; j < GUESTS; j++) s.append(g.knowP[x][j]).append('.').append(g.knowR[x][j]).append('.').append(g.posSum[x][j]).append('.').append(g.posN[x][j]).append(',');
        }
        return s.append(' ').append(results(g)).toString();
    }

    /** The rounds played: the highest price, the three values, who scored. */
    static String results(PriceGuess g) {
        StringBuffer s = new StringBuffer();
        for (int r = 0; r < ROUNDS; r++) s.append(g.topWas[r]).append('=').append(g.bidWas[r][0]).append(',').append(g.bidWas[r][1]).append(',').append(g.bidWas[r][2]).append('>').append(g.won[r]).append(' ');
        return s.toString();
    }

    static String places(PriceGuess g) {
        return g.place(0) + " " + g.place(1) + " " + g.place(2);
    }

    /** A round of bots at {@code lvl}, stopped in round {@code round} (from 0) right after the bots' job, before anything of it opens. */
    static PriceGuess upTo(long seed, int lvl, int round) {
        PriceGuess g = game(seed, lvl, lvl);
        for (int n = 0; n < CAP && !g.over && !(g.round == round && !g.busy); n++) PlayCheck.turn(g);
        return g;
    }

    /**
     * Behind seat {@code keep}'s back, everything it is not to know made up: every price (and what made it), the
     * likings of the sorts no thing has come up of yet, and what the other two seats were shown, learnt, asked and
     * wrote. Returns how many numbers were changed.
     */
    static int hide(PriceGuess g, int keep) {
        int turned = 0;
        boolean[] said = new boolean[SORTS];
        for (int r = 0; r <= g.round; r++) said[g.order[r] / 2] = true;
        for (int j = 0; j < GUESTS; j++) {
            g.purse[j] = (g.purse[j] + 3 + j) % 10;
            turned++;
            for (int c = 0; c < SORTS; c++) {
                if (said[c]) continue;
                g.taste[j][c] = (g.taste[j][c] + 1 + (j + c) % 2) % 3;
                turned++;
            }
            for (int i = 0; i < ITEMS; i++) {
                g.quirk[j][i] = (g.quirk[j][i] + 1 + i) % 10;
                g.price[j][i] = 10 + (g.price[j][i] + 130 + 10 * (i + j)) % 400;
                turned += 2;
            }
        }
        for (int t = 0; t < P; t++) {
            if (t == keep) continue;
            g.bid[t] = 1 + (g.bid[t] + 77) % 400;
            g.lookJ[t] = (t + 2) % GUESTS;
            g.lookK[t] = t % 2;
            turned += 3;
            for (int j = 0; j < GUESTS; j++) {
                g.knowP[t][j] = (j * 37 + t * 110) % 400;
                g.knowR[t][j] = 1 + (j + t) % GUESTS;
                g.posSum[t][j] = (j * 23 + t * 7) % 91;
                g.posN[t][j] = 1;
                turned += 4;
            }
        }
        return turned;
    }

    /** One loop turn of a round the person plays by a fixed hand: a look-up one guest on, then 120 + the round. */
    static void hand(PriceGuess g) {
        if (g.busy) {
            PlayCheck.turn(g);
        } else if (g.phase == LOOK) {
            press(g, '8');
            press(g, g.round % 2 == 0 ? '6' : '8');
            press(g, '5');
        } else if (g.phase == BID) {
            type(g, "12" + g.round % 10 + "#");
        } else {
            PlayCheck.turn(g);
        }
    }

    /** A round played by that hand, stopped at the first moment from round {@code from} on that is of {@code kind}: 0 the guests speak, 1 the look-up for all, 2 the person's look-up, 3 the person's value. Null if the game ended first. */
    static PriceGuess at(long seed, int lvl, int kind, int from) {
        PriceGuess g = game(seed, -1, lvl);
        for (int n = 0; n < CAP && !g.over; n++) {
            if (!g.busy && g.round >= from && g.phase == (kind == 0 ? SAY : kind == 1 ? PUB : kind == 2 ? LOOK : BID)) return g;
            hand(g);
        }
        return null;
    }

    static String avg(int sum) {
        return sum / 100 + "." + sum % 100 / 10 + sum % 10;
    }

    static final char[] KEYS = {'2', '4', '5', '5', '6', '8', '#', '#', '*', '0', '9', '1', '3', '7', 'S', '1'};

    /** One loop turn with, one time in three, a key from KEYS. */
    static void step(PriceGuess g, Random keys) {
        boolean key = keys.nextInt(3) == 0;
        char c = KEYS[keys.nextInt(KEYS.length)];
        if (key && !g.over) press(g, c);
        if (!g.over) tick(g);
    }

    // ---- 100 rounds of bots ----
    /** {1등, 등수 합, 내 점수 합, 세 자리 점수 합, 내 남은 돈 합, 아무도 못 얻은 판, 최고가를 넘긴 값, 틱 합, 안 끝난 판, 1등이 여럿인 판}. */
    static int[] run(int me, int others) {
        int[] v = new int[10];
        for (int seed = 1; seed <= 100; seed++) {
            PriceGuess g = game(seed, me, others);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (!g.busy) ticks++;
                PlayCheck.turn(g);
            }
            if (!g.over) {
                v[8]++;
                continue;
            }
            int firsts = 0;
            for (int s = 0; s < P; s++) {
                if (g.place(s) == 1) firsts++;
                v[3] += g.pts[s];
                for (int r = 0; r < ROUNDS; r++) if (g.bidWas[r][s] > g.topWas[r]) v[6]++;
            }
            for (int r = 0; r < ROUNDS; r++) if (g.won[r] < 0) v[5]++;
            if (g.place(0) == 1) v[0]++;
            v[1] += g.place(0);
            v[2] += g.pts[0];
            v[4] += g.left[0];
            v[7] += ticks;
            if (firsts > 1) v[9]++;
        }
        return v;
    }

    /** One seat at {@code lvl} between two 보통, at every seat in turn, 100 rounds a seat: {등수 합, 점수 합, 1등} of that seat over the 300 rounds. */
    static int[] around(int lvl) {
        int[] v = new int[3];
        for (int at = 0; at < P; at++) for (int seed = 1; seed <= 100; seed++) {
            PriceGuess g = new PriceGuess();
            int[] b = new int[P];
            for (int i = 0; i < P; i++) b[i] = i == at ? lvl : Game.NORMAL;
            g.start(seed, b);
            toEnd(g);
            v[0] += g.place(at);
            v[1] += g.pts[at];
            if (g.place(at) == 1) v[2]++;
        }
        return v;
    }

    static String who(int me, int others) {
        return me == others ? Hub.LEVELS[me] + " 셋" : Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 둘";
    }

    static String series(int me, int others) {
        int[] v = run(me, others);
        return who(me, others) + " 100판: 첫 자리 1등 " + v[0] + "번, 평균 " + avg(v[1]) + "등, 점수 평균 " + avg(v[2]) + "점 (세 자리 합 평균 " + avg(v[3]) + "점), 남긴 돈 평균 " + v[4] / 100 + ", 아무도 못 얻은 판 " + v[5] + "/1000, 최고가를 넘긴 값 " + v[6]
            + "/3000, 1등이 여럿인 판 " + v[9] + ", 판 길이 " + v[7] / 100 + "틱" + (v[8] > 0 ? ", 안 끝난 판 " + v[8] : "");
    }

    // ---- the key list ----
    /** The key list after its first line (which goes from the logo to the round), as tokens: the copy this check keeps. */
    static String[] listKept() {
        StringBuffer b = new StringBuffer();
        b.append("WAIT:3.5 NUM8:0.5 NUM6:0.5 NUM5:1 NUM1:0.4 NUM2:0.4 NUM0:0.4 STAR:0.4 NUM3:0.6 HASH:1 WAIT:1 WAIT:1.5 WAIT:1.5 WAIT:2 ");
        b.append("WAIT:2.5 LSOFT:1.2 LSOFT:0.6 NUM5:1 ");
        for (int i = 0; i < 70; i++) b.append("HASH:0.5 NUM1:0.4 NUM3:0.4 NUM0:0.4 HASH:0.8 ");
        for (int i = 0; i < 3; i++) b.append("WAIT:3 ");
        return b.toString().trim().split(" ");
    }

    /** The same from the file, wherever the build was started from; null if the file is not to be found from here. */
    static String[] listOnDisk() {
        String[] at = {KEY_FILE, "demo/dunoe-survival/" + KEY_FILE};
        for (int i = 0; i < at.length; i++) {
            if (!new File(at[i]).isFile()) continue;
            try {
                BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(at[i]), "UTF-8"));
                StringBuffer b = new StringBuffer();
                boolean first = true;
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    if (line.startsWith("#") || line.trim().length() == 0) continue;
                    if (!first) b.append(line.trim()).append(' ');
                    first = false;
                }
                in.close();
                return b.toString().trim().split(" +");
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    /** Plays the list on a round of {@code seed}: every key, then a tick for each tenth of a second after it. {the tick it ended on (-1: it did not), the first value, the sum of the values, rounds the person scored in, 1 if the first look-up was the second guest's rank}. */
    static int[] playList(String[] list, long seed, int lvl) {
        PriceGuess g = game(seed, -1, lvl);
        int ticks = 0, ended = -1, first = 0;
        for (int i = 0; i < 20; i++, ticks++) tick(g); // the two seconds after the 5 that started the round
        for (int i = 0; i < list.length; i++) {
            String[] k = list[i].split(":");
            if (!g.over && !k[0].equals("WAIT")) press(g, k[0].equals("STAR") ? '*' : k[0].equals("HASH") ? '#' : k[0].equals("LSOFT") ? 'S' : k[0].charAt(3));
            if (g.round == 0 && g.phase == BID && first == 0 && g.lookJ[0] == 1 && g.lookK[0] == RANK) first = 1;
            for (int t = Math.round(Float.parseFloat(k[1]) * 10); t > 0; t--, ticks++) {
                if (g.over) {
                    if (ended < 0) ended = ticks;
                    continue;
                }
                tick(g);
            }
        }
        int sum = 0, scored = 0;
        for (int r = 0; r < ROUNDS; r++) {
            sum += g.bidWas[r][0];
            if (g.won[r] == 0) scored++;
        }
        return new int[] {g.over ? Math.max(ended, 0) : -1, g.bidWas[0][0], sum, scored, first};
    }

    public static void main(String[] args) {
        // ---- (1) a value over the highest price is out ----
        int[][] over = {{300, 200, 100}, {301, 200, 100}, {301, 302, 100}, {301, 302, 303}, {1, 1, 300}, {300, 301, 299}};
        int[] overWant = {0, 1, 2, -1, 2, 0};
        boolean rule = true;
        String overs = "";
        for (int i = 0; i < over.length; i++) {
            int w = PriceGuess.winner(over[i], 300);
            rule &= w == overWant[i] && w == ref(over[i], 300);
            overs += (i == 0 ? "" : ", ") + over[i][0] + " " + over[i][1] + " " + over[i][2] + " → " + (w < 0 ? "없음" : "자리 " + w);
        }
        PriceGuess g = laid(new int[] {300, 40, 150, 20, 220}, new int[] {301, 299, 150});
        decide(g);
        boolean played = g.winner == 1 && g.pts[1] == 1 && g.pts[0] == 0 && g.pts[2] == 0 && g.left[0] == BUDGET - 301 && g.left[1] == BUDGET - 299 && g.left[2] == BUDGET - 150 && g.topWas[0] == 300
            && painted(g).indexOf("301 넘음") >= 0 && painted(g).indexOf("손님 최고가 300") >= 0;
        g = laid(new int[] {300, 40, 150, 20, 220}, new int[] {300, 299, 150});
        decide(g);
        played &= g.winner == 0 && g.pts[0] == 1 && painted(g).indexOf("넘음") < 0;
        g = laid(new int[] {300, 40, 150, 20, 220}, new int[] {301, 400, 999});
        decide(g);
        played &= g.winner == -1 && g.none == 1 && g.pts[0] + g.pts[1] + g.pts[2] == 0 && painted(g).indexOf("모두 최고가를 넘겼어요") >= 0 && g.left[2] == BUDGET - 999;
        int rounds = 0, apart = 0, pastTop = 0, wonOver = 0;
        for (int seed = 1; seed <= 100; seed++) {
            PriceGuess b = game(seed, seed % 3, (seed + 1) % 3);
            toEnd(b);
            for (int r = 0; r < ROUNDS; r++, rounds++) {
                if (ref(b.bidWas[r], b.topWas[r]) != b.won[r]) apart++;
                if (b.won[r] >= 0 && b.bidWas[r][b.won[r]] > b.topWas[r]) wonOver++;
                for (int s = 0; s < P; s++) if (b.bidWas[r][s] > b.topWas[r]) pastTop++;
            }
        }
        ok(rule && played && rounds == 1000 && apart == 0 && wonOver == 0 && pastTop > 50,
            "(1) 최고가를 넘으면 빠짐: 손님 최고가가 300 일 때 세 자리의 값과 점수를 얻는 자리 — " + overs + ". 딱 300 은 넘지 않은 것이고 301 은 넘은 것이다. 판에서도 같다(301 299 150 이면 299 를 낸 자리가 1점, 넘긴 값에는 「넘음」이 붙고 낸 값은 넘겼어도 돈에서 빠진다. 셋 다 넘기면 「모두 최고가를 넘겼어요」이고 아무도 못 얻는다). 봇 100판의 " + rounds
                + "판을 규칙을 따로 다시 적어 견주면 다른 판 " + apart + ", 넘긴 값이 점수를 얻은 판 " + wonOver + " (넘긴 값 " + pastTop + "개)");

        // ---- (2) the same value: the next one down ----
        int[][] same = {{250, 250, 100}, {250, 250, 250}, {250, 250, 301}, {300, 300, 299}, {299, 300, 300}, {100, 250, 250}, {250, 100, 250}};
        int[] sameWant = {2, -1, -1, 2, 0, 0, 1};
        boolean next = true;
        String sames = "";
        for (int i = 0; i < same.length; i++) {
            int w = PriceGuess.winner(same[i], 300);
            next &= w == sameWant[i] && w == ref(same[i], 300);
            sames += (i == 0 ? "" : ", ") + same[i][0] + " " + same[i][1] + " " + same[i][2] + " → " + (w < 0 ? "없음" : "자리 " + w);
        }
        g = laid(new int[] {300, 40, 150, 20, 220}, new int[] {250, 250, 100});
        decide(g);
        next &= g.winner == 2 && g.pts[2] == 1 && g.pts[0] == 0 && g.pts[1] == 0 && painted(g).indexOf("토끼가 1점을 얻었어요") >= 0;
        g = laid(new int[] {300, 40, 150, 20, 220}, new int[] {250, 250, 250});
        decide(g);
        next &= g.winner == -1 && g.none == 2 && painted(g).indexOf("같은 값끼리 지워졌어요") >= 0 && painted(g).indexOf("아무도 점수를 못 얻어요") >= 0;
        int tied = 0, tiedNext = 0;
        for (int seed = 1; seed <= 100; seed++) {
            PriceGuess b = game(seed, Game.HARD, Game.HARD);
            toEnd(b);
            for (int r = 0; r < ROUNDS; r++) {
                int best = 0, n = 0;
                for (int s = 0; s < P; s++) if (b.bidWas[r][s] <= b.topWas[r]) best = Math.max(best, b.bidWas[r][s]);
                for (int s = 0; s < P; s++) if (b.bidWas[r][s] == best) n++;
                if (best == 0 || n < 2) continue;
                tied++;
                if (b.won[r] >= 0 && b.bidWas[r][b.won[r]] < best) tiedNext++;
                next &= b.won[r] < 0 || b.bidWas[r][b.won[r]] < best;
            }
        }
        ok(next && tied > 0, "(2) 같은 값이면 다음 사람: 넘지 않은 값 가운데 가장 높은 값을 둘이 냈으면 그 둘은 지워지고 그다음으로 높게 낸 자리가 얻는다 (최고가 300 — " + sames + "). 셋이 같으면 「같은 값끼리 지워졌어요」이고 아무도 못 얻는다. 어려움 봇 100판에서 가장 높은 값이 겹친 판 " + tied
            + "판 가운데 겹친 자리가 얻은 판은 없고, 그 아래 자리가 얻은 판 " + tiedNext);

        // ---- (3) the money: ten values never add up to more than 2,000 ----
        g = game(5, Game.EASY, Game.EASY);
        PlayCheck.turn(g);
        g.bid[1] = g.bid[2] = 0;
        int freshRoom = g.room(1);
        g.left[1] = 50; // nine rounds to come: 41 may be written
        boolean room = g.room(1) == 41 && !g.submit(1, 42) && g.bid[1] == 0 && g.submit(1, 41) && g.bid[1] == 41 && !g.submit(1, 5);
        g.left[2] = 10; // exactly a 1 for every round
        room &= g.room(2) == 1 && !g.submit(2, 2) && !g.submit(2, 0) && !g.submit(2, -3) && g.submit(2, 1);
        int most = 0, least = BUDGET, lowest = BUDGET, seatsSeen = 0;
        boolean within = true;
        for (int lvl = Game.EASY; lvl <= Game.HARD; lvl++) for (int seed = 1; seed <= 100; seed++) {
            PriceGuess b = game(seed, lvl, (lvl + seed) % 3);
            toEnd(b);
            for (int s = 0; s < P; s++, seatsSeen++) {
                int sum = 0;
                for (int r = 0; r < ROUNDS; r++) {
                    sum += b.bidWas[r][s];
                    within &= b.bidWas[r][s] >= 1;
                    lowest = Math.min(lowest, b.bidWas[r][s]);
                }
                within &= sum <= BUDGET && b.left[s] == BUDGET - sum;
                most = Math.max(most, sum);
                least = Math.min(least, sum);
            }
        }
        g = game(9, -1, Game.NORMAL);
        boolean typing = to(g, BID);
        g.left[0] = 60; // 51 may be written
        type(g, "52#");
        boolean refused = g.phase == BID && g.bid[0] == 0 && g.why == 1 && painted(g).indexOf("돈이 모자라요. 51까지 낼 수 있어요") >= 0;
        type(g, "*1");
        refused &= g.typed == 51 && g.why == 0;
        press(g, '#');
        boolean taken = g.phase == OPEN && g.bid[0] == 51;
        g = game(9, -1, Game.NORMAL);
        to(g, BID);
        press(g, '#');
        boolean empty = g.phase == BID && g.why == 2 && painted(g).indexOf("값을 먼저 눌러요") >= 0;
        type(g, "0");
        empty &= g.ndig == 0; // a value does not begin with 0
        type(g, "1234");
        empty &= g.typed == 123 && g.ndig == 3; // three digits at the most
        g = game(9, -1, Game.NORMAL);
        to(g, BID);
        g.left[0] = 60;
        type(g, "700");
        while (g.phase == BID) PlayCheck.turn(g);
        boolean late = g.bid[0] == 1; // out of time with a value that may not go in: 1
        g = game(9, -1, Game.NORMAL);
        to(g, BID);
        type(g, "77");
        while (g.phase == BID) PlayCheck.turn(g);
        late &= g.bid[0] == 77; // out of time with one that may: that one
        ok(freshRoom == 999 && room && within && seatsSeen == 900 && most <= BUDGET && typing && refused && taken && empty && late,
            "(3) 예산 누적 한도: 남은 판마다 1 을 남기고 낼 수 있다 — 돈 50 에 아홉 판이 남았으면 41 은 받고 42 는 거절, 돈이 10 이면 1 만 받는다(0 과 음수는 거절, 한 판에 두 번도 거절). 한 번에 적는 값은 세 자리(999)까지다. 봇 300판 " + seatsSeen + "자리의 열 값의 합은 " + least + " ~ " + most
                + " 으로 2000 을 넘지 않고 남은 돈은 2000 에서 그 합을 뺀 값이다(가장 작은 값 " + lowest + "). 내가 낼 수 있는 값보다 크게 누르고 # 을 누르면 「돈이 모자라요」와 함께 거절되고 값은 들어가지 않는다. 시간이 다 되면 누른 값이 나가고, 못 내는 값이면 1 이 나간다");

        // ---- (4) what a round is worth ----
        String table = "";
        int whole = 0;
        for (int r = 0; r < ROUNDS; r++) {
            table += (r == 0 ? "" : " ") + PriceGuess.points(r);
            whole += PriceGuess.points(r);
        }
        boolean paid = true;
        int given = 0, tenth = 0;
        for (int seed = 1; seed <= 100; seed++) {
            PriceGuess b = game(seed, seed % 3, (seed + 2) % 3);
            int[] was = new int[P];
            for (int r = 0; r < ROUNDS && !b.over; r++) {
                for (int n = 0; n < CAP && !b.over && !(b.round == r && b.phase == OPEN && b.step >= FOUR); n++) PlayCheck.turn(b);
                for (int s = 0; s < P; s++) {
                    paid &= b.pts[s] - was[s] == (b.won[r] == s ? PriceGuess.points(r) : 0);
                    given += b.pts[s] - was[s];
                    was[s] = b.pts[s];
                }
                if (r == ROUNDS - 1) {
                    paid &= b.took10 == b.won[r];
                    if (b.won[r] >= 0) tenth++;
                }
                for (int n = 0; n < CAP && !b.over && b.round == r; n++) PlayCheck.turn(b);
            }
        }
        ok(table.equals("1 1 1 1 1 1 1 2 2 4") && whole == 15 && paid && given > 500 && tenth > 50,
            "(4) 라운드 점수표: 첫째부터 열째 판까지 " + table + " (모두 " + whole + "점). 봇 100판의 판마다 점수를 얻은 자리의 점수만 그 판의 값만큼 올랐다 (준 점수 " + given + "점, 마지막 판을 누가 딴 판 " + tenth + ")");

        // ---- (5) the guests' prices come from the table of likings, and from nothing else ----
        boolean bands = true;
        int[] lo = {9999, 9999, 9999}, hi = new int[3];
        for (int l = 0; l < 3; l++) for (int pu = 0; pu < 10; pu++) for (int q = 0; q < 10; q++) {
            int v = PriceGuess.price(l, pu, q);
            lo[l] = Math.min(lo[l], v);
            hi[l] = Math.max(hi[l], v);
            bands &= v % 10 == 0 && (pu == 9 || PriceGuess.price(l, pu + 1, q) >= v) && (q == 9 || PriceGuess.price(l, pu, q + 1) >= v);
        }
        bands &= hi[0] < lo[1] && hi[1] < lo[2] && PriceGuess.price(0, 9, 9) == 90 && PriceGuess.price(1, 0, 0) == 100 && PriceGuess.price(1, 9, 9) == 220 && PriceGuess.price(2, 0, 0) == 240;
        boolean fromTable = true, sameSeed = true, ordered = true, cared = true;
        int[] likings = new int[3];
        int lowTop = 9999, highTop = 0, topSum = 0;
        for (int seed = 1; seed <= 1000; seed++) {
            PriceGuess a = game(seed, Game.NORMAL, Game.NORMAL), b = game(seed, Game.EASY, Game.HARD);
            int[] total = new int[ITEMS];
            boolean[] met = new boolean[ITEMS];
            for (int j = 0; j < GUESTS; j++) {
                int sum = 0;
                for (int i = 0; i < ITEMS; i++) {
                    fromTable &= a.price[j][i] == PriceGuess.price(a.taste[j][i / 2], a.purse[j], a.quirk[j][i]);
                    sameSeed &= a.price[j][i] == b.price[j][i];
                    sum += a.price[j][i];
                    total[i] += a.price[j][i];
                }
                fromTable &= a.sum[j] == sum;
                for (int c = 0; c < SORTS; c++) likings[a.taste[j][c]]++;
            }
            for (int c = 0; c < SORTS; c++) {
                int best = 0;
                for (int j = 0; j < GUESTS; j++) best = Math.max(best, a.taste[j][c]);
                cared &= best > 0;
            }
            for (int r = 0; r < ROUNDS; r++) {
                ordered &= !met[a.order[r]] && (r == 0 || total[a.order[r - 1]] < total[a.order[r]] || total[a.order[r - 1]] == total[a.order[r]] && a.order[r - 1] < a.order[r]) && a.order[r] == b.order[r];
                met[a.order[r]] = true;
                lowTop = Math.min(lowTop, a.top(a.order[r]));
                highTop = Math.max(highTop, a.top(a.order[r]));
                topSum += a.top(a.order[r]);
            }
        }
        g = game(12, -1, Game.NORMAL);
        to(g, SAY);
        String said = painted(g);
        boolean spoken = true;
        for (int j = 0; j < GUESTS; j++) spoken &= said.indexOf(PriceGuess.SAY[g.taste[j][g.item() / 2]] + "@108," + (32 + 15 * j)) >= 0 && said.indexOf("합 " + g.sum[j] + "@") >= 0;
        ok(bands && fromTable && sameSeed && ordered && cared && spoken && lowTop >= 100 && highTop == 400 && topSum / 10000 > BUDGET / 10,
            "(5) 손님 값은 취향 표에서 결정론: 값은 취향(관심 없어요 " + lo[0] + " ~ " + hi[0] + ", 그저 그래요 " + lo[1] + " ~ " + hi[1] + ", 아주 좋아해요 " + lo[2] + " ~ " + hi[2] + ")과 손님의 씀씀이와 물건의 몫으로만 정해지고 띠는 서로 안 겹친다(경계 90 < 100, 220 < 240, 모두 10 단위). 시드 1000개의 표에서 값 5만 개가 표로 다시 계산한 값과 같고, 같은 시드는 봇 수준이 달라도 같은 표다. 물건은 값의 합이 낮은 것부터 나오고(같으면 목록 순), 갈래마다 관심 있는 손님이 하나는 있다 (취향 수 "
                + likings[0] + " " + likings[1] + " " + likings[2] + "). 판의 최고가는 " + lowTop + " ~ " + highTop + ", 열 판 최고가의 합 평균 " + topSum / 1000 + " 으로 돈 2000 보다 많다. 화면의 한마디와 값의 합이 표와 같다");

        // ---- (6) the look-ups ----
        boolean answers = true, forAll = true, alone = true, last = true;
        int looked = 0, ranksSeen = 0, pricesSeen = 0;
        for (int seed = 1; seed <= 60; seed++) {
            PriceGuess b = game(seed, seed % 3, (seed + 1) % 3);
            for (int r = 0; r < ROUNDS && !b.over; r++) {
                for (int n = 0; n < CAP && !(b.round == r && !b.busy); n++) PlayCheck.turn(b);
                int it = b.item();
                if (r == ROUNDS - 1) {
                    last &= b.pubJ < 0 && b.lookJ[0] < 0 && b.lookJ[1] < 0 && b.lookJ[2] < 0;
                    for (int s = 0; s < P; s++) for (int j = 0; j < GUESTS; j++) last &= b.knowP[s][j] < 0 && b.knowR[s][j] == 0;
                    break;
                }
                for (int s = 0; s < P; s++) {
                    for (int j = 0; j < GUESTS; j++) {
                        int rank = 1;
                        for (int k = 0; k < GUESTS; k++) if (b.price[k][it] > b.price[j][it]) rank++;
                        boolean pub = j == b.pubJ, own = j == b.lookJ[s];
                        boolean seesP = pub && b.pubK == PRICE || own && b.lookK[s] == PRICE, seesR = pub && b.pubK == RANK || own && b.lookK[s] == RANK;
                        answers &= (b.knowP[s][j] < 0 || b.knowP[s][j] == b.price[j][it]) && (b.knowR[s][j] == 0 || b.knowR[s][j] == rank);
                        alone &= b.knowP[s][j] >= 0 == seesP && b.knowR[s][j] > 0 == seesR;
                        if (b.knowP[s][j] >= 0) pricesSeen++;
                        if (b.knowR[s][j] > 0) ranksSeen++;
                    }
                    forAll &= b.pubK == PRICE ? b.knowP[s][b.pubJ] == b.price[b.pubJ][it] : b.knowR[s][b.pubJ] > 0;
                    looked++;
                }
                for (int n = 0; n < CAP && !b.over && b.round == r; n++) PlayCheck.turn(b);
            }
        }
        g = game(14, -1, Game.NORMAL);
        boolean mine = to(g, LOOK);
        String before = painted(g);
        type(g, "886"); // two guests on, and the other question
        int jj = g.cg, kk = g.ck;
        press(g, '5');
        int it0 = g.item(), rank0 = 1;
        for (int k = 0; k < GUESTS; k++) if (g.price[k][it0] > g.price[jj][it0]) rank0++;
        mine &= jj == 2 && kk == RANK && g.phase == BID && g.lookJ[0] == 2 && g.knowR[0][2] == rank0 && painted(g).indexOf(rank0 + "째@") >= 0 && before.indexOf("에게 하나만 알아봐요") >= 0;
        g = game(14, -1, Game.NORMAL);
        to(g, LOOK);
        while (g.phase == LOOK) PlayCheck.turn(g); // out of time: the look-up under the cursor
        mine &= g.phase == BID && g.lookJ[0] == 0 && g.lookK[0] == PRICE && g.knowP[0][0] == g.price[0][g.item()];
        g = game(14, -1, Game.NORMAL);
        for (int n = 0; n < CAP && g.round < ROUNDS - 1; n++) hand(g);
        boolean noLook = to(g, SAY) && painted(g).indexOf("마지막 판은 알아보기가 없어요") >= 0;
        while (g.phase == SAY) PlayCheck.turn(g);
        noLook &= g.phase == BID && g.lookJ[0] < 0;
        ok(answers && forAll && alone && last && looked == 60 * 9 * 3 && ranksSeen > 500 && pricesSeen > 500 && mine && noLook,
            "(6) 알아보기: 모두 같이 보는 하나는 세 자리가 다 알고, 혼자 본 하나는 그 자리만 안다 (봇 60판의 " + looked + "번 — 본 값 " + pricesSeen + "개와 본 순위 " + ranksSeen + "개가 표와 같고, 보지 않은 칸을 아는 자리가 없다). 내 알아보기는 2 8 로 손님, 4 6 으로 물을 것을 고르고 5 로 묻는다(시간이 다 되면 커서의 것). 마지막 판은 알아보기 없이 바로 값을 적는다");

        // ---- (7) places ----
        g = game(3, Game.EASY, Game.EASY);
        g.pts[0] = 5;
        g.pts[1] = 5;
        g.pts[2] = 3;
        String level = places(g);
        g.took10 = 1;
        String byTenth = places(g);
        g.took10 = 2;
        String other = places(g);
        g.pts[2] = 6;
        ok(level.equals("1 1 3") && byTenth.equals("2 1 3") && other.equals("1 1 3") && places(g).equals("2 2 1") && g.score() == 5 && g.scoreText(5).equals("5점") && g.note(1).equals("5점 남은 돈 2000"),
            "(7) 등수: 점수 순이고 같으면 마지막 판을 딴 쪽이 앞이다. 나 곰 토끼가 5 5 3점이면 " + level + ", 곰이 마지막 판을 땄으면 " + byTenth + ", 토끼가 땄으면 " + other + ", 토끼가 6점이면 " + places(g));

        // ---- what is hidden: a bot's reckoning ----
        int compared = 0, turned = 0, seats = 0, endsApart = 0, wishesApart = 0;
        boolean blind = true;
        for (int seed = 1; seed <= 12; seed++) {
            int lvl = seed % 3, stop = seed * 5 % ROUNDS;
            PriceGuess a = upTo(seed, lvl, stop);
            PriceGuess whole0 = upTo(seed, lvl, stop);
            toEnd(whole0);
            String endA = results(whole0);
            for (int s = 0; s < P; s++) {
                PriceGuess b = upTo(seed, lvl, stop);
                turned += hide(b, s);
                seats++;
                for (int r = 0; r < 3000; r += 7, compared += 2) {
                    blind &= a.want(s, r) == b.want(s, r);
                    if (a.wish(s, r) != b.wish(s, r)) wishesApart++;
                }
                for (int j = 0; j < GUESTS; j++, compared++) blind &= a.est(s, j) == b.est(s, j);
                PriceGuess c = upTo(seed, lvl, stop);
                for (int j = 0; j < GUESTS; j++) for (int i = 0; i < ITEMS; i++) c.price[j][i] = 10 + (c.price[j][i] + 130 + 10 * (i + j)) % 400; // the prices alone, and the game played out
                toEnd(c);
                if (!endA.equals(results(c))) endsApart++;
            }
        }
        ok(blind && wishesApart == 0 && seats == 36 && turned > 5000 && endsApart == seats,
            "정보 구조: 봇의 판단 입력에 값 표와 남의 것이 없다. 열두 판의 " + seats + "자리에서, 그 자리가 보지 않은 것 전부 — 손님 값 50칸과 씀씀이와 물건 몫, 아직 안 나온 갈래의 취향, 다른 두 자리가 본 값과 순위와 배운 것과 고른 알아보기와 적어 낸 값 — 을 바꿔 넣어도(바꾼 수 " + turned + "개) 그 봇이 적을 값, 고를 알아보기, 손님 값 어림이 같다 (견준 판단 "
                + compared + "개, 달라진 알아보기 " + wishesApart + "). 값 표만 바꾼 판을 끝까지 두면 끝은 달라진다 (" + endsApart + "/" + seats + ")");

        // ---- what is hidden: the person's screen ----
        int screens = 0, apartScreens = 0, hidden = 0, moments = 0, openedApart = 0, sealed = 0;
        for (int seed = 1; seed <= 6; seed++) for (int kind = 0; kind < 4; kind++) for (int from = 0; from < ROUNDS; from += 3) {
            if (kind > 0 && kind < 3 && from == ROUNDS - 1) continue; // the last round has no look-up
            PriceGuess a = at(seed, seed % 3, kind, from), b = at(seed, seed % 3, kind, from);
            if (a == null || b == null) continue;
            moments++;
            hidden += hide(b, 0);
            String shut = painted(a);
            if (shut.indexOf("적어 냈어요@") >= 0 && shut.indexOf("적어 냈어요@") != shut.lastIndexOf("적어 냈어요@") && shut.indexOf("넘음") < 0) sealed++;
            if (!painted(a).equals(painted(b))) apartScreens++;
            screens++;
            String keys = kind == 3 ? "1*27*S2S" : "S8S26464"; // the rounds so far up and down; the choice moved about, digits typed and rubbed out
            for (int k = 0; k < keys.length(); k++, screens++) {
                press(a, keys.charAt(k));
                press(b, keys.charAt(k));
                if (!painted(a).equals(painted(b))) apartScreens++;
            }
            a.busy = b.busy = false; // the round is cut short here in both: the values open
            a.bid[0] = b.bid[0] = 100;
            a.log = b.log = false;
            a.phase = b.phase = OPEN;
            a.step = b.step = 0;
            a.wait = b.wait = 1;
            for (int n = 0; n < 4 * PriceGuess.STEP_T; n++) {
                PlayCheck.tick(a);
                PlayCheck.tick(b);
            }
            if (a.step >= FOUR && !painted(a).equals(painted(b))) openedApart++;
        }
        ok(apartScreens == 0 && screens >= 500 && moments >= 60 && hidden > 9000 && sealed == moments && openedApart == moments,
            "정보 구조: 내 화면에 내가 보지 않은 값과 맞수가 적어 낸 값이 없다. 손님 값 표와 아직 안 나온 갈래의 취향, 맞수 둘이 본 것과 배운 것과 적어 낸 값을 바꿔 넣어도(바꾼 수 " + hidden + "개) 한마디 화면, 모두 본 알아보기, 내 알아보기, 내 값 적기, 지난 판 기록과 커서를 옮기고 숫자를 누른 화면이 글자와 칠까지 같다 (화면 "
                + screens + "장, 어긋난 화면 " + apartScreens + "장). 맞수의 값은 열리기 전에는 「적어 냈어요」뿐이고 (" + sealed + "/" + moments + "), 값이 열리고 최고가가 뜨는 화면부터 달라진다 (" + openedApart + "/" + moments + ")");

        // ---- the values open one after another, and only then the highest price ----
        g = game(8, -1, Game.NORMAL);
        to(g, BID);
        type(g, "200#");
        int opens = 0;
        String seen = "";
        boolean inOrder = g.phase == OPEN, noTop = true;
        int[] openAt = {-1, -1, -1};
        for (int t = 0; t < 4 * PriceGuess.STEP_T + PriceGuess.SHOW_T && g.phase == OPEN && g.round == 0; t++) {
            String s = painted(g);
            int n = 0;
            for (int x = 0; x < P; x++) {
                boolean on = s.indexOf(g.bid[x] + "@") >= 0 || s.indexOf(g.bid[x] + " 넘음@") >= 0;
                if (on && openAt[x] < 0) {
                    openAt[x] = t;
                    seen += x;
                }
                if (on) n++;
            }
            if (g.step < FOUR) noTop &= s.indexOf("손님 최고가") < 0 && s.indexOf("점을 얻었어요") < 0 && g.left[0] == BUDGET;
            opens = Math.max(opens, n);
            PlayCheck.turn(g);
        }
        ok(inOrder && noTop && seen.equals("120") && openAt[2] - openAt[1] == PriceGuess.STEP_T && openAt[0] - openAt[2] == PriceGuess.STEP_T && g.round == 1 && g.left[0] == BUDGET - 200,
            "공개 연출: 값을 다 적으면 곰, 토끼, 나 순으로 " + PriceGuess.STEP_T + "틱마다 하나씩 열리고(열린 순서 " + seen + "), 그 뒤에야 손님 최고가와 점수가 뜨고 돈이 빠진다. " + PriceGuess.SHOW_T + "틱 뒤에 다음 판으로 간다");

        // ---- the words written for it ----
        boolean words = true;
        int widest = 0;
        Graphics measure = new Graphics();
        for (int i = 0; i < ITEMS; i++) {
            words &= PriceGuess.ITEM[i].length() >= 2 && PriceGuess.ITEM[i].length() <= 4;
            for (int k = 0; k < i; k++) words &= !PriceGuess.ITEM[i].equals(PriceGuess.ITEM[k]);
        }
        for (int c = 0; c < SORTS; c++) {
            measure.drawString(PriceGuess.ITEM[2 * c + 1] + " " + PriceGuess.SORT[c], 0, 0, 0);
            widest = Math.max(widest, ((int[]) measure.texts.get(measure.texts.size() - 1)[1])[2]);
        }
        String[][] help = new PriceGuess().help();
        int lines = 0;
        for (int p = 0; p < help.length; p++) for (int l = 0; l < help[p].length; l++, lines++) {
            String s = help[p][l];
            measure.drawString(s, 0, 0, 0);
            words &= s.indexOf('-') < 0 && s.indexOf('—') < 0 && s.indexOf('–') < 0 && s.indexOf('·') < 0 && ((int[]) measure.texts.get(measure.texts.size() - 1)[1])[2] <= 212;
        }
        for (int l = 0; l < 3; l++) words &= PriceGuess.SAY[l].endsWith("요");
        ok(words && widest <= 150 && help.length == 5 && new PriceGuess().helpArt(new Graphics(), 2, 120, 100) > 0,
            "물건 열 가지와 갈래 다섯은 이 게임에 쓴 목록이고 이름이 겹치지 않는다. 물건 이름과 갈래 이름을 나란히 적은 줄이 " + widest + "px 안이고, 도움말 " + help.length + "쪽 " + lines + "줄에 대시와 가운뎃점이 없고 줄마다 212px 안이다 (그림은 셋째 쪽)");

        // ---- clocks ----
        int longest = 0, shortest = CAP;
        boolean ended = true;
        for (int seed = 1; seed <= 30; seed++) {
            g = game(seed, -1, seed % 3);
            int ticks = 0;
            while (!g.over && ticks < CAP) {
                if (g.busy) PlayCheck.turn(g);
                PlayCheck.turn(g);
                ticks++;
            }
            int sum = 0;
            for (int r = 0; r < ROUNDS; r++) sum += g.bidWas[r][0];
            ended &= g.over && sum == ROUNDS && g.left[0] == BUDGET - ROUNDS;
            longest = Math.max(longest, ticks);
            shortest = Math.min(shortest, ticks);
        }
        int openT = 4 * PriceGuess.STEP_T + PriceGuess.SHOW_T, bound = ROUNDS * (PriceGuess.SAY_T + PriceGuess.BID_T + openT) + (ROUNDS - 1) * (PriceGuess.PUB_T + PriceGuess.LOOK_T);
        ok(ended && longest == bound && shortest == bound && bound <= 4200,
            "시간 초과: 아무 키도 누르지 않아도 판이 끝난다 — 알아보기는 커서의 것으로, 값은 1 로 나간다(열 판에 10). 서른 판(세 수준) 모두 " + longest + "틱 (" + longest / 600 + "분 " + longest % 600 / 10 + "초)이고 그것이 상한이다: 한마디 " + PriceGuess.SAY_T + ", 모두 보기 " + PriceGuess.PUB_T + ", 내 알아보기 "
                + PriceGuess.LOOK_T + ", 값 적기 " + PriceGuess.BID_T + ", 여는 연출 " + openT + "틱");

        // ---- the same seed and the same keys ----
        int same2 = 0;
        for (int seed = 1; seed <= 6; seed++) {
            PriceGuess a = game(seed, -1, seed % 3), b = game(seed, -1, seed % 3);
            Random ka = new Random(seed * 13), kb = new Random(seed * 13);
            for (int n = 0; n < 2500 && !a.over; n++) {
                step(a, ka);
                step(b, kb);
            }
            if (state(a).equals(state(b)) && painted(a).equals(painted(b))) same2++;
        }
        PriceGuess one = game(21, Game.HARD, Game.NORMAL), two = game(21, Game.HARD, Game.NORMAL);
        toEnd(one);
        toEnd(two);
        ok(same2 == 6 && state(one).equals(state(two)), "결정론: 같은 시드의 봇 판 둘이 끝까지 같고, 같은 시드에 같은 키를 눈 감고 2500걸음 넣은 두 판도 끝까지 같다 (값 표, 본 것, 적어 낸 값, 점수, 화면 — " + same2 + "/6, 예외 0)");

        // ---- the key list, as ticks ----
        String[] kept = listKept(), disk = listOnDisk();
        boolean sameList = disk == null || java.util.Arrays.equals(kept, disk);
        int listTicks = 20, earliest = CAP, latest = 0, done = 0, firsts = 0, asked = 0, sums = 0, scored = 0;
        for (int i = 0; i < kept.length; i++) listTicks += Math.round(Float.parseFloat(kept[i].split(":")[1]) * 10);
        for (int seed = 1; seed <= 20; seed++) {
            int[] v = playList(kept, seed, Game.NORMAL);
            if (v[0] >= 0) done++;
            earliest = Math.min(earliest, v[0]);
            latest = Math.max(latest, v[0]);
            if (v[1] == 123) firsts++;
            sums += v[2];
            scored += v[3];
            asked += v[4];
        }
        ok(sameList && done == 20 && firsts == 20 && asked == 20 && latest + 60 <= listTicks && sums <= 20 * BUDGET,
            "키 목록(" + KEY_FILE + (disk == null ? " — 여기서는 파일을 못 찾아 시험 안의 사본으로" : " — 파일과 시험 안의 사본이 같다") + ")을 틱으로 옮겨 스무 판에 넣으면 모두 끝나고 예외가 없다: 첫 판은 둘째 손님의 순위를 묻고 120 을 누르다 한 자리 지우고 123 을 내며(" + firsts + "/20), 그 뒤로는 판마다 130 을 낸다 (값의 합 평균 "
                + sums / 20 + ", 점수를 얻은 판 " + scored + "/200). 판이 끝나는 때 " + earliest / 10 + " ~ " + latest / 10 + "초, 목록 길이 " + (listTicks + 80) / 10 + "초 (첫 줄 10초 포함)");

        // ---- the bots ----
        String[] lines2 = {series(Game.EASY, Game.EASY), series(Game.NORMAL, Game.NORMAL), series(Game.HARD, Game.HARD), series(Game.HARD, Game.NORMAL), series(Game.NORMAL, Game.EASY), series(Game.EASY, Game.NORMAL)};
        ok(lines2[3].equals(series(Game.HARD, Game.NORMAL)), "    같은 시드로 다시 돌려도 같은 결과");
        for (int i = 0; i < lines2.length; i++) ok(lines2[i].equals(PINNED[i]), "    봇 100판이 빌드마다 같다: " + lines2[i]);
        int[] h = around(Game.HARD), n = around(Game.NORMAL), e = around(Game.EASY);
        String levels = "수준 (보통 둘 사이의 한 자리, 그 자리를 세 자리에 돌려 가며 자리마다 100판씩 300판): 평균 등수 어려움 " + avg((h[0] + 1) / 3) + " < 보통 " + avg((n[0] + 1) / 3) + " < 쉬움 " + avg((e[0] + 1) / 3) + ", 점수 평균 " + avg((h[1] + 1) / 3) + "점, "
            + avg((n[1] + 1) / 3) + "점, " + avg((e[1] + 1) / 3) + "점, 1등 " + h[2] + "번, " + n[2] + "번, " + e[2] + "번";
        ok(levels.equals(LEVELS) && h[0] < n[0] && n[0] < e[0] && h[1] > n[1] && n[1] > e[1],
            "    " + levels + " — 어려움은 가장 높을 손님의 값을 알아보고 바로 밑을 적으며 마지막 세 판(15점 가운데 8점)을 위해 돈을 남긴다. 보통은 좋아하는 손님의 값을 알아보고 조금 밑을 적고, 쉬움은 값의 합에서 어림한다");
        System.out.println(PlayCheck.longest());
        if (bad > 0) System.exit(1);
    }

    static final String[] PINNED = {
        "쉬움 셋 100판: 첫 자리 1등 38번, 평균 1.84등, 점수 평균 3.29점 (세 자리 합 평균 9.51점), 남긴 돈 평균 19, 아무도 못 얻은 판 276/1000, 최고가를 넘긴 값 672/3000, 1등이 여럿인 판 10, 판 길이 855틱",
        "보통 셋 100판: 첫 자리 1등 32번, 평균 1.99등, 점수 평균 4.75점 (세 자리 합 평균 14.78점), 남긴 돈 평균 261, 아무도 못 얻은 판 12/1000, 최고가를 넘긴 값 42/3000, 1등이 여럿인 판 1, 판 길이 855틱",
        "어려움 셋 100판: 첫 자리 1등 33번, 평균 1.98등, 점수 평균 4.80점 (세 자리 합 평균 14.44점), 남긴 돈 평균 130, 아무도 못 얻은 판 34/1000, 최고가를 넘긴 값 35/3000, 1등이 여럿인 판 0, 판 길이 855틱",
        "어려움 하나와 보통 둘 100판: 첫 자리 1등 72번, 평균 1.34등, 점수 평균 7.80점 (세 자리 합 평균 14.89점), 남긴 돈 평균 130, 아무도 못 얻은 판 9/1000, 최고가를 넘긴 값 37/3000, 1등이 여럿인 판 0, 판 길이 855틱",
        "보통 하나와 쉬움 둘 100판: 첫 자리 1등 99번, 평균 1.02등, 점수 평균 10.35점 (세 자리 합 평균 14.84점), 남긴 돈 평균 261, 아무도 못 얻은 판 15/1000, 최고가를 넘긴 값 462/3000, 1등이 여럿인 판 0, 판 길이 855틱",
        "쉬움 하나와 보통 둘 100판: 첫 자리 1등 17번, 평균 2.23등, 점수 평균 3.92점 (세 자리 합 평균 14.83점), 남긴 돈 평균 19, 아무도 못 얻은 판 17/1000, 최고가를 넘긴 값 252/3000, 1등이 여럿인 판 0, 판 길이 855틱",
    };
    static final String LEVELS = "수준 (보통 둘 사이의 한 자리, 그 자리를 세 자리에 돌려 가며 자리마다 100판씩 300판): 평균 등수 어려움 1.35 < 보통 1.96 < 쉬움 2.26, 점수 평균 7.94점, 4.93점, 3.96점, 1등 213번, 101번, 42번";
}
