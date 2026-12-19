/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * The shell around the collection's games: maker logo, title, main menu, the game list, the
 * level card, the round (header with a time bar, the game's board, soft-key labels), the pause
 * menu, the result card, records, settings, help and credits. It behaves like the one-game
 * frame it sits beside (arcade-common/src/Arcade.java: same keys, same pause-and-continue,
 * same settings) but that frame is one game with one score and one clock, so this is its own
 * canvas and only borrows Arcade's text helpers and Sound. The look is its own: every colour
 * and shape is in Ui.java (../DESIGN.md), and nothing in Arcade changed for it.
 *
 * Finding a game (자유 대전): first the kinds, laid out as the keypad is, a number key opening
 * each (CATS); then that kind's games as a list under a strip of tabs (GAMES), where 4 6 walk
 * the tabs, # filters by how many play, * stars a game, and 0 with two digits goes to the game of
 * that code. What is starred and what was played last are kept in a second record, so the first
 * one is still what every earlier jar wrote. The list is rows, not games (Games.java): a game is
 * made when it is picked or when its row first comes on screen, so the collection starts as fast
 * with eighty games as with twenty.
 *
 * 이어하기 keeps no board: a round is its seed and the keys it got, each stamped with the tick
 * it arrived on, and coming back plays them into a fresh game (replay()). Game.java says what
 * a game must keep to for that to hold. The keys are kept with the jar's MIDlet-Version, and a
 * round kept by another version is dropped: its keys would play into different rules.
 *
 * 생존 모드 is a calendar over the same rounds (Season.java): its card names the day's game,
 * the round is started and kept like any other, and the result card hands the person's place
 * to the calendar instead of offering the round again. There are two calendars (the seven days,
 * and the ten passes of 열 고개); 2 and 8 on the card go from one to the other, each keeps its
 * own place in the record, and a paused match belongs to the one it was started on.
 */

import java.io.ByteArrayOutputStream;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import javax.microedition.midlet.MIDlet;
import javax.microedition.rms.RecordStore;

final class Hub extends Canvas implements Runnable {
    static final int LOGO = 0, TITLE = 1, MENU = 2, GAMES = 3, LEVEL = 4, PLAY = 5, PAUSE = 6, OVER = 7, SETTINGS = 8, HELP = 9,
        PAGE = 10, SCORES = 11, CREDITS = 12, ASK = 13, LOADING = 14, SEASON = 15, ENDING = 16, CATS = 17;
    static final String NAME = "두뇌 서바이벌";
    static final int TL = Game.TL, TC = Game.TC, TR = Game.TR;
    /** How deep a screen lies under the title: one that lies deeper comes in from the right, one that lies higher from the left. */
    static final int[] DEPTH = {0, 1, 2, 4, 5, 6, 6, 6, 3, 3, 4, 3, 3, 0, 6, 3, 7, 3};

    /**
     * The list's tabs, in this order for good: everything, what was played last, what is starred, then the ten kinds
     * as the keypad has them (Game.KINDS: 1 ~ 9, then 0). A kind with no game yet keeps its place and is passed over.
     */
    static final int ALL = 0, RECENT = 1, FAVS = 2, KIND0 = 3, TABS = KIND0 + Game.KINDS.length;
    /** The kinds' screen: the cell under the cursor is 0 for 전체, else 1 ~ 12 as the keypad runs; which tab each opens, and its key. */
    static final int[] CELL_TAB = {ALL, 3, 4, 5, 6, 7, 8, 9, 10, 11, FAVS, 12, RECENT};
    static final String[] CELL_KEY = {"", "1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#"};
    static final String[] SEATS = {"모두", "둘이서", "여럿이"};
    static final int RECENTS = 8;

    /** Main menu entries; 이어하기 is only listed while a paused round is kept. */
    static final int FREE = 0, RESUME = 1, SURVIVE = 2, BEST = 3, SETUP = 4, HOWTO = 5, ABOUT = 6, EXIT = 7, HOME = 8;
    static final String[] MAIN = {"자유 대전", "이어하기", "생존 모드", "기록", "설정", "게임 방법", "제작자 정보", "나가기"};
    static final int[] PAUSED = {RESUME, HOWTO, SETUP, HOME, EXIT};
    static final String[] PAUSED_LABELS = {"계속하기", "게임 방법", "설정", "목록으로", "게임 나가기"};
    static final String[] LEVELS = {"쉬움", "보통", "어려움"};
    static final String[] LEVEL_NOTES = {"봇이 느긋하게 둬요", "봇이 제법 따져요", "봇이 꼼꼼하게 따져요"};
    static final String[] MOTIONS = {"켬", "줄임", "끔"};
    static final String[] MOTION_NOTES = {"움직임을 다 보여 줘요", "짧게 보여 줘요", "움직임 없이 바로 바뀌어요"};
    static final String[][] HELP_HUB = {
        {"모음 안내", "두뇌 게임을 골라서 해요", "자유 대전에서 게임을 고르고", "난이도를 정하면 시작해요", "", "봇은 동물 친구들이에요", "난이도가 높을수록", "봇이 더 꼼꼼해져요"},
        {"게임 찾기", "자유 대전은 갈래부터 골라요", "갈래에 적힌 숫자를 누르면", "그 갈래의 게임이 나와요", "", "목록에서 4 6 은 옆 갈래예요", "* 는 즐겨찾기에 넣고 빼요", "# 은 인원으로 걸러요", "0 과 번호 두 자리는 그 게임이에요", "",
            "별표한 게임은 * 갈래에", "요즘 한 게임은 # 갈래에 모여요"},
        {"키", "2 4 6 8 로 움직여요", "5 로 골라요", "", "오른쪽 키와 CLR 은 메뉴예요", "왼쪽 키는 화면 아래에", "적힌 일을 해요", "", "메뉴를 열면 시간이 멈추고", "그 판은 이어하기로 남아요"},
        {"생존 모드", "일곱 날을 버티는 모드예요", "날마다 메인 매치를 해요", "순위가 낮으면 감옥 매치로 가고", "거기서도 밀리면 탈락이에요", "탈락하면 그날부터 다시 해요", "",
            "마지막 날은 결승이에요", "세 게임을 차례로 해서", "두 번 먼저 이기면 우승이에요"},
        {"열 고개", "생존 모드의 둘째 일정이에요", "일정표에서 2 8 로 바꿔요", "", "고개마다 게임 한 판을 해요", "위쪽 절반에 들면 넘어요", "둘이 겨루면 이겨야 넘어요", "못 넘으면 그 고개를 다시 해요", "", "다시 한 횟수가 기록이에요"},
    };
    /** The result card's last line after a match of the season, by what Season.result() answered. */
    static final String[] OUTCOMES = {"살아남았어요", "감옥 매치로 가요", "탈락이에요", "결승에서 이겼어요", "결승에서 졌어요", "비겼어요", "우승이에요!",
        "고개를 넘었어요", "이 고개를 다시 해요", "비겨서 다시 해요", "열 고개를 다 넘었어요!"};
    /** The calendars of 생존 모드 by name, as the card's last line names the other one. */
    static final String[] PLANS = {"일곱 날", "열 고개"};
    static final int ASK_EXIT = 0, ASK_HOME = 1;
    static final int LOGO_FIRST = 9, LOGO_AGAIN = 3;
    /** A bot job gets this much of a loop turn; the rest is for painting and keys. */
    static final int THINK_MS = 50;

    final Sound sound = new Sound();
    final int lineH = Font.getDefaultFont().getHeight();
    /** The list: one row a game, and no game behind a row until it is picked or drawn (Games.java). How long making it took, for the emulator log. */
    private final long listAt = System.currentTimeMillis();
    final Games.Row[] games = Games.rows(this);
    private final int listMs = (int) (System.currentTimeMillis() - listAt);
    final MIDlet midlet;
    Display display;

    volatile boolean running = true;
    int state = LOGO, from = MENU;
    int menu, row, page, topic, ask, askBack, logoLeft, frame;
    int[] items = new int[0];
    /** Finding a game: the tab open, the filter by seats (SEATS), the games the list shows (indexes into games), the kinds' cursor. */
    int tab, seatF, cell;
    /** Finding a game by its code, on the list: -1 = not typing, else how many of the two digits are in, and their value. */
    int findN = -1, findV;
    int[] shown = new int[0];
    String toast;
    long toastUntil;

    // One record: see save().
    boolean vibrate = true, seen;
    int motion, level = Game.NORMAL;
    final int[] plays = new int[games.length], wins = new int[games.length], best = new int[games.length];
    // The second record: see packLists().
    final boolean[] fav = new boolean[games.length];
    /** Ids of the games played last, the latest first; 0 = none. */
    int[] recent = new int[RECENTS];
    /** The paused round: game id, level, version, seed, ticks, then its keys. */
    byte[] resume;

    // The round in play.
    int pick;
    Game game;
    long seed;
    int ticks;
    /** When the loop turn in progress began (Game.between). */
    volatile long turnAt;
    /** When the next tick of a game that is painted between ticks is due, and how long the last painting of the screen took (linger). */
    private long due;
    private volatile int paintMs;
    private ByteArrayOutputStream log = new ByteArrayOutputStream();
    /** Keys that arrived during a bot job, as code << 8 | act. */
    private final int[] pend = new int[8];
    private int npend;
    /** 이어하기 in progress: the kept keys, how far in, and where the round stood. */
    boolean replaying;
    private byte[] rlog;
    private int rpos, rticks;
    boolean newBest;
    long overAt;
    /** The slowest loop turn, single think() call and paint of the round, in ms: printed when it ends (the emulator log). */
    int worstTurn, worstThink, worstPaint;
    /** The two calendars of 생존 모드, and the one that is open: its card is the one shown, and a match that starts is its match. */
    final Season[] plans = {new Season(Season.WEEK), new Season(Season.PASSES)};
    Season season = plans[Season.WEEK];
    /** What the round that just ended did to the season (Season.SAFE ..), or -1 after a round of 자유 대전. */
    int outcome = -1;

    Hub(MIDlet midlet) {
        this.midlet = midlet;
        setFullScreenMode(true);
        load();
        logoLeft = seen ? LOGO_AGAIN : LOGO_FIRST;
    }

    void buzz(int ms) {
        if (vibrate && display != null) display.vibrate(ms);
    }

    void toast(String text) {
        toast = text;
        toastUntil = System.currentTimeMillis() + 1200;
    }

    private int version() {
        String v = midlet == null ? null : midlet.getAppProperty("MIDlet-Version");
        return v == null ? 0 : v.hashCode();
    }

    // ---- the flow ----
    /** A new round of games[pick] at {@code level}. The seed is the clock's; ../test/HubCheck passes its own. */
    void start(long seed) {
        start(seed, false);
    }

    /** {@code match}: the round is the season's match of the day. Any new round drops the paused one, a season's match too. */
    private void start(long seed, boolean match) {
        game = games[pick].game();
        this.seed = seed;
        ticks = npend = worstTurn = worstThink = worstPaint = 0;
        log = new ByteArrayOutputStream();
        replaying = false;
        resume = null;
        plans[Season.WEEK].playing = plans[Season.PASSES].playing = false;
        season.playing = match;
        int[] r = new int[RECENTS]; // to the front of 최근 한 것
        r[0] = game.id();
        for (int i = 0, n = 1; i < RECENTS && n < RECENTS; i++) if (recent[i] != 0 && recent[i] != r[0]) r[n++] = recent[i];
        recent = r;
        save();
        game.start(seed, level);
        state = PLAY;
        sound.play(Sound.START);
    }

    /** The season's match of the day, as a round like any other. */
    void startMatch(long seed) {
        for (int i = 0; i < games.length; i++) if (games[i].id() == season.game()) pick = i;
        start(seed, true);
    }

    /** A key for the game: now, or after the bot job that is running. Logged with the tick it lands on. */
    private void deliver(int code, int act) {
        if (game.busy) {
            if (npend < pend.length) pend[npend++] = code << 8 | act;
            return;
        }
        byte[] e = new byte[6];
        Arcade.putInt(e, 0, ticks);
        e[4] = (byte) code;
        e[5] = (byte) act;
        log.write(e, 0, 6);
        game.key(code, act);
        if (game.over) finish();
    }

    /** One loop turn of the round: a slice of the bot's job, or one tick. */
    void turn() {
        long t0 = System.currentTimeMillis();
        if (game.busy) {
            long t1 = t0, t2;
            do {
                if (game.think()) game.busy = false;
                worstThink = Math.max(worstThink, (int) ((t2 = System.currentTimeMillis()) - t1));
                t1 = t2;
            } while (game.busy && t1 - t0 < THINK_MS);
            if (!game.busy) {
                int n = npend;
                npend = 0;
                for (int i = 0; i < n && state == PLAY; i++) deliver(pend[i] >> 8, pend[i] & 0xFF);
            }
        } else {
            game.tick();
            ticks++;
        }
        worstTurn = Math.max(worstTurn, (int) (System.currentTimeMillis() - t0));
        if (state == PLAY && game.over) finish();
    }

    private void finish() {
        plays[pick]++;
        if (game.place(0) == 1) wins[pick]++;
        int s = game.score();
        newBest = plays[pick] > 1 && s > best[pick]; // a first round sets the record without beating one
        if (newBest || plays[pick] == 1) best[pick] = s;
        resume = null;
        outcome = season.playing ? season.result(game.place(0), game.seats(), game.place(1)) : -1;
        save();
        state = OVER;
        overAt = System.currentTimeMillis();
        animate(REVEAL_MS + COUNT_MS);
        sound.play(game.place(0) == 1 ? Sound.BIG : Sound.OVER);
        buzz(200);
        report("over");
    }

    /** One line for the emulator log (wie_validate --guest-stdout): how slow the round's slowest loop turn and paint were. */
    private void report(String at) {
        if (display != null)
            System.out.println("dunoe G" + game.id() + " " + at + " level " + level + " ticks " + ticks + " worst-turn-ms " + worstTurn
                + " worst-think-ms " + worstThink + " worst-paint-ms " + worstPaint);
    }

    /** Stops the round, keeps it for 이어하기, and opens the pause menu. */
    private void pause() {
        if (game.live()) deliver(0, Game.RELEASE); // a key let go while the menu is up would never be heard
        byte[] keys = log.toByteArray();
        byte[] r = new byte[18 + keys.length];
        r[0] = (byte) game.id();
        r[1] = (byte) level;
        Arcade.putInt(r, 2, version());
        Arcade.putInt(r, 6, (int) (seed >>> 32));
        Arcade.putInt(r, 10, (int) seed);
        Arcade.putInt(r, 14, ticks);
        System.arraycopy(keys, 0, r, 18, keys.length);
        resume = r;
        npend = 0;
        save();
        report("pause");
        state = PAUSE;
        menu = 0;
    }

    /** 이어하기 from the main menu: a fresh game, then the kept keys played back over the next loop turns. */
    private void resumeGame() {
        byte[] r = resume;
        int at = -1;
        for (int p = 0; p < plans.length; p++) if (plans[p].playing) season = plans[p]; // the kept round is a match of that calendar
        if (r != null && r.length >= 18 && (r.length - 18) % 6 == 0 && Arcade.getInt(r, 2) == version())
            for (int i = 0; i < games.length; i++) if (games[i].id() == r[0]) at = i;
        if (at < 0 || r[1] < 0 || r[1] > 2 || season.playing && r[0] != season.game()) {
            dropResume();
            return;
        }
        pick = at;
        level = r[1];
        game = games[pick].game();
        seed = ((long) Arcade.getInt(r, 6) << 32) | (Arcade.getInt(r, 10) & 0xFFFFFFFFL);
        rticks = Arcade.getInt(r, 14);
        rlog = r;
        rpos = 18;
        ticks = npend = worstTurn = worstThink = worstPaint = 0;
        log = new ByteArrayOutputStream();
        replaying = true;
        game.start(seed, level);
        state = LOADING;
    }

    private void dropResume() {
        resume = null;
        replaying = false;
        plans[Season.WEEK].playing = plans[Season.PASSES].playing = false;
        save();
        toMenu(FREE);
        toast("이어할 판이 없어요");
    }

    /** A loop turn of 이어하기: the same steps the round took (job, key, tick), as many as fit in 40 ms. */
    void replay() {
        long t0 = System.currentTimeMillis();
        try {
            while (System.currentTimeMillis() - t0 < 40) {
                if (game.busy) {
                    if (game.think()) game.busy = false;
                } else if (rpos < rlog.length && Arcade.getInt(rlog, rpos) <= ticks) {
                    log.write(rlog, rpos, 6);
                    game.key(rlog[rpos + 4], rlog[rpos + 5]);
                    rpos += 6;
                } else if (ticks < rticks) {
                    game.tick();
                    ticks++;
                } else {
                    replaying = false;
                    rlog = null;
                    state = PLAY;
                    sound.play(Sound.START);
                    return;
                }
                if (game.over) {
                    dropResume();
                    return;
                }
            }
        } catch (RuntimeException e) {
            dropResume(); // the keys do not fit this game: a broken record
        }
    }

    private void toMenu(int select) {
        state = MENU;
        items = new int[resume == null ? MAIN.length - 1 : MAIN.length];
        int n = 0;
        for (int i = 0; i < MAIN.length; i++) if (i != RESUME || resume != null) items[n++] = i;
        menu = 0;
        for (int i = 0; i < items.length; i++) if (items[i] == select) menu = i;
    }

    private void toTitle() {
        state = TITLE;
        if (!seen) {
            seen = true;
            save();
        }
    }

    private void askFor(int kind) {
        ask = kind;
        askBack = state;
        state = ASK;
    }

    private void exit() {
        save();
        quit();
        if (midlet != null) midlet.notifyDestroyed();
    }

    void quit() {
        running = false;
        sound.stop();
    }

    /** Opens a main-menu or pause-menu entry. */
    private void choose(int item) {
        row = page = 0;
        if (item == FREE) {
            state = CATS;
        } else if (item == RESUME) {
            if (state == PAUSE) state = PLAY;
            else resumeGame();
        } else if (item == SURVIVE) {
            state = SEASON;
        } else if (item == HOWTO) {
            from = state;
            if (state == PAUSE) {
                topic = pick + 1;
                state = PAGE;
            } else {
                topic = 0;
                state = HELP;
            }
        } else if (item == SETUP) {
            from = state;
            state = SETTINGS;
        } else if (item == BEST) {
            state = SCORES;
        } else if (item == ABOUT) {
            state = CREDITS;
        } else if (item == HOME) {
            askFor(ASK_HOME);
        } else {
            askFor(ASK_EXIT);
        }
    }

    public void run() {
        // One line for the emulator log: how long the list took to make, and the font's numbers the seat strip is laid out by (Table.java).
        if (display != null)
            System.out.println("dunoe list " + games.length + " rows " + listMs + " ms line " + lineH + " widest-seat-text " + Font.getDefaultFont().stringWidth(Table.WIDEST));
        while (running) {
            long t0 = turnAt = System.currentTimeMillis();
            synchronized (this) {
                if (state == PLAY) turn();
                else if (state == LOADING) replay();
                else if (state == LOGO && --logoLeft <= 0) toTitle();
            }
            frame++;
            repaint();
            int spent = (int) (System.currentTimeMillis() - t0);
            try {
                int rest = state == LOADING ? 10 : state == PLAY ? Math.max(20, 100 - spent) : 200;
                if (state == PLAY && motion == 0 && game.live()) linger(rest);
                else if (state == PLAY || state == LOADING) Thread.sleep(rest);
                else idle(rest);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /**
     * The wait until the next loop turn, for a game that shows something turning (Game.live): it is painted up to twice more
     * on the way. Two things keep that from costing the round its time. The tick is due 100 ms after the last one was due, not
     * after it came (the engine paints while this thread sleeps, and a sleep comes back late). And a painting is only asked
     * for while one as long as the last (paintMs) would be done before the tick, with 25 ms left at the least: one still
     * being drawn when the tick comes is drawn in between the tick's own steps, and the tick takes that much longer (seen:
     * 150 ms, while the engine was first running a new screen's code and a painting took 100 ms and more).
     * So a slow host gets fewer pictures, not a slow clock.
     */
    private void linger(int rest) throws InterruptedException {
        long now = System.currentTimeMillis();
        due = Math.max(now + 20, Math.min(now + rest, due + 100));
        for (int i = 3; i > 1; i--) {
            Thread.sleep(Math.max(1, (due - System.currentTimeMillis()) / i));
            if (due - System.currentTimeMillis() >= Math.max(25, paintMs + 10)) repaint();
        }
        Thread.sleep(Math.max(1, due - System.currentTimeMillis()));
    }

    /**
     * The wait between loop turns outside a round, in slices: while something on screen is on its way (a screen sliding in, the
     * lit block moving to the row just chosen, the result card counting up: animate()) it is painted again every slice.
     * The loop turn itself stays 200 ms, so what counts frames (a blink, the logo) keeps its pace.
     */
    private void idle(int rest) throws InterruptedException {
        long end = System.currentTimeMillis() + rest, now;
        while ((now = System.currentTimeMillis()) < end) {
            Thread.sleep(Math.min(SLICE_MS, end - now));
            if (System.currentTimeMillis() < animUntil) repaint();
        }
    }

    /** Something painted by the clock has {@code ms} to go: keep painting till then. Nothing moves with 설정 「움직임」 끔. */
    private void animate(int ms) {
        if (motion != 2) animUntil = Math.max(animUntil, System.currentTimeMillis() + ms);
    }

    static final int SLICE_MS = 40, SLIDE_MS = 160, GLIDE_MS = 110, REVEAL_MS = 700, COUNT_MS = 400;
    private volatile long animUntil;

    // ---- finding a game ----
    static String tabName(int t) {
        return t == ALL ? "전체" : t == RECENT ? "최근" : t == FAVS ? "즐겨찾기" : Game.KINDS[t - KIND0];
    }

    /** The games tab {@code t} holds, as indexes into games: a kind's own games first, then those that are also of it. Filtered by seats. */
    int[] list(int t, int seats) {
        int[] out = new int[games.length];
        int n = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < (t == RECENT ? RECENTS : games.length); k++) {
                int i = k;
                if (t == RECENT) {
                    i = -1;
                    for (int j = 0; j < games.length; j++) if (games[j].id() == recent[k]) i = j;
                    if (i < 0) continue;
                }
                Games.Row gm = games[i];
                boolean in = t == ALL || t == RECENT ? pass == 0 : t == FAVS ? pass == 0 && fav[i] : (pass == 0 ? gm.kind() : gm.also()) == t - KIND0 + 1;
                if (in && (seats == 0 || seats == 1 == (gm.seats() == 2))) out[n++] = i;
            }
        }
        int[] fit = new int[n];
        System.arraycopy(out, 0, fit, 0, n);
        return fit;
    }

    /** The list of tab {@code t}, the cursor on the game last picked if it is there. */
    private void toList(int t) {
        findN = -1;
        tab = t;
        shown = list(tab, seatF);
        row = 0;
        for (int i = 0; i < shown.length; i++) if (shown[i] == pick) row = i;
        state = GAMES;
    }

    /** A code typed whole (0 and two digits, on the list and on the topics of 게임 방법): where its game stands in games, or a word that there is none and -1. */
    private int coded(int id) {
        findN = -1;
        for (int i = 0; i < games.length; i++) if (games[i].id() == id) return i;
        toast("그 번호의 게임이 없어요");
        return -1;
    }

    /** The list's 0 and two digits: straight to the game of that code, wherever it stands on the list. */
    private void find(int id) {
        int at = coded(id);
        if (at < 0) return;
        pick = at;
        boolean here = false;
        for (int i = 0; i < shown.length; i++) here |= shown[i] == at;
        if (!here) { // coming back from the game lands on a list that has it
            tab = ALL;
            seatF = 0;
        }
        row = level;
        state = LEVEL;
        sound.play(Sound.MOVE);
    }

    /** From the kinds' screen: a kind with no game yet stays shut. */
    private void open(int c) {
        cell = c;
        if (CELL_TAB[c] >= KIND0 && list(CELL_TAB[c], 0).length == 0) {
            toast("아직 게임이 없어요");
            return;
        }
        toList(CELL_TAB[c]);
        sound.play(Sound.MOVE);
    }

    private String[] helpPages(int t) {
        String[][] h = t == 0 ? HELP_HUB : games[t - 1].game().help();
        String[] titles = new String[h.length];
        for (int i = 0; i < h.length; i++) titles[i] = h[i][0];
        return titles;
    }

    protected synchronized void keyReleased(int key) {
        if (state == PLAY && game.live()) deliver(0, Game.RELEASE);
    }

    protected synchronized void keyPressed(int key) {
        // The same reading of keys as Arcade.keyPressed: both the standard codes and an older wie's.
        boolean lsoft = key == Arcade.KEY_LSOFT || key == -Arcade.KEY_LSOFT;
        boolean back = key == Arcade.KEY_RSOFT || key == -Arcade.KEY_RSOFT || key == Arcade.KEY_CLR || key == -Arcade.KEY_CLR;
        boolean hangup = key == Arcade.KEY_HANGUP || key == -1 && getKeyCode(UP) != -1;
        int action = lsoft ? FIRE : back || hangup ? 0 : getGameAction(key);
        if (key == KEY_NUM2) action = UP;
        else if (key == KEY_NUM8) action = DOWN;
        else if (key == KEY_NUM4) action = LEFT;
        else if (key == KEY_NUM6) action = RIGHT;
        else if (key == KEY_NUM5) action = FIRE;
        boolean fire = action == FIRE;
        boolean upDown = action == UP || action == DOWN;
        int n;

        if (hangup) {
            if (state == PLAY) pause();
            if (state != ASK && state != LOADING) askFor(ASK_EXIT);
            repaint();
            return;
        }
        switch (state) {
            case LOGO:
                toTitle();
                break;
            case TITLE:
                toMenu(resume != null ? RESUME : FREE);
                sound.play(Sound.MOVE);
                break;
            case MENU:
                if (upDown) {
                    menu = (menu + (action == UP ? items.length - 1 : 1)) % items.length;
                    sound.play(Sound.MOVE);
                } else if (fire) {
                    choose(items[menu]);
                } else if (back) {
                    askFor(ASK_EXIT);
                }
                break;
            case CATS: {
                // Here a number key is the kind written on it, 2 4 6 8 5 too: only the arrow keys move the cursor.
                int c = key >= KEY_NUM1 && key <= KEY_NUM9 ? key - KEY_NUM0 : key == KEY_STAR ? 10 : key == KEY_NUM0 ? 11 : key == KEY_POUND ? 12 : 0;
                if (c > 0) {
                    open(c);
                } else if (lsoft || getGameAction(key) == FIRE) {
                    open(cell);
                } else if (back) {
                    toMenu(FREE);
                } else if (action != 0) {
                    if (cell == 0) cell = action == DOWN ? 1 : action == UP ? 11 : 0;
                    else if (action == LEFT || action == RIGHT) cell = (cell - 1) / 3 * 3 + (cell - 1 + (action == LEFT ? 2 : 1)) % 3 + 1;
                    else cell = action == UP ? Math.max(0, cell - 3) : cell > 9 ? 0 : cell + 3;
                    sound.play(Sound.MOVE);
                }
                break;
            }
            case GAMES:
                if (findN >= 0 && key >= KEY_NUM0 && key <= KEY_NUM9) { // a code being typed: every digit is a digit here
                    findV = findV * 10 + key - KEY_NUM0;
                    if (++findN == 2) find(findV);
                    break;
                }
                findN = -1; // any other key ends the typing, and does what it does
                if (key == KEY_NUM0) {
                    findN = findV = 0;
                    sound.play(Sound.MOVE);
                } else if (upDown && shown.length > 0) {
                    row = (row + (action == UP ? shown.length - 1 : 1)) % shown.length;
                    sound.play(Sound.MOVE);
                } else if (action == LEFT || action == RIGHT) {
                    do tab = (tab + (action == LEFT ? TABS - 1 : 1)) % TABS; while (tab >= KIND0 && list(tab, 0).length == 0);
                    shown = list(tab, seatF);
                    row = 0;
                    sound.play(Sound.MOVE);
                } else if (key == KEY_POUND) {
                    seatF = (seatF + 1) % SEATS.length;
                    shown = list(tab, seatF);
                    row = 0;
                    sound.play(Sound.TOGGLE);
                } else if (key == KEY_STAR && shown.length > 0) {
                    int at = shown[row];
                    fav[at] = !fav[at];
                    save();
                    toast(fav[at] ? "즐겨찾기에 넣었어요" : "즐겨찾기에서 뺐어요");
                    if (tab == FAVS) {
                        shown = list(tab, seatF);
                        row = Math.max(0, Math.min(row, shown.length - 1));
                    }
                    sound.play(Sound.TOGGLE);
                } else if (fire && shown.length > 0) {
                    pick = shown[row];
                    row = level;
                    state = LEVEL;
                } else if (back) {
                    state = CATS;
                }
                break;
            case LEVEL:
                if (action == LEFT || action == RIGHT || upDown) {
                    row = (row + (action == LEFT || action == UP ? 2 : 1)) % 3;
                    sound.play(Sound.MOVE);
                } else if (fire) {
                    level = row;
                    start(System.currentTimeMillis());
                } else if (back) {
                    toList(tab);
                }
                break;
            case PLAY:
                if (back || lsoft && game.soft() == null) {
                    pause();
                } else {
                    boolean typed = key >= KEY_NUM0 && key <= KEY_NUM9 || key == KEY_STAR || key == KEY_POUND;
                    deliver(typed ? key : 0, lsoft ? Game.SOFT : action);
                }
                break;
            case PAUSE:
                if (upDown) {
                    menu = (menu + (action == UP ? PAUSED.length - 1 : 1)) % PAUSED.length;
                    sound.play(Sound.MOVE);
                } else if (fire) {
                    choose(PAUSED[menu]);
                } else if (back) {
                    state = PLAY;
                }
                break;
            case ASK:
                if (fire) {
                    if (ask == ASK_EXIT) {
                        exit();
                    } else if (season.playing) {
                        state = SEASON;
                    } else {
                        toList(tab);
                    }
                } else if (back) {
                    state = askBack;
                }
                break;
            case OVER:
                // A short lock so the key that ended the round does not also start the next one.
                if (System.currentTimeMillis() - overAt < 800) break;
                if (outcome >= 0) { // a match of the season: on to the calendar, there is no playing it again
                    if (outcome == Season.CHAMPION || outcome == Season.SUMMIT) state = ENDING;
                    else if (fire) state = SEASON;
                    else if (back) toMenu(SURVIVE);
                } else if (fire) {
                    start(System.currentTimeMillis());
                } else if (back) {
                    toList(tab);
                }
                break;
            case SETTINGS:
                if (back) {
                    save();
                    state = from;
                } else if (upDown) {
                    row = (row + (action == UP ? 2 : 1)) % 3;
                } else if (fire || action == LEFT || action == RIGHT) {
                    if (row == 0) {
                        sound.enabled = !sound.enabled;
                        if (!sound.enabled) sound.stop();
                    } else if (row == 1) {
                        vibrate = !vibrate;
                        buzz(80);
                    } else {
                        motion = (motion + (action == LEFT ? 2 : 1)) % 3;
                    }
                    sound.play(Sound.TOGGLE);
                }
                break;
            case HELP:
                n = games.length + 1;
                if (findN >= 0 && key >= KEY_NUM0 && key <= KEY_NUM9) { // a code being typed, as on the list: to that game's line, and the order of the lines is as it was
                    findV = findV * 10 + key - KEY_NUM0;
                    if (++findN == 2) {
                        int at = coded(findV);
                        if (at >= 0) {
                            topic = at + 1;
                            sound.play(Sound.MOVE);
                        }
                    }
                    break;
                }
                findN = -1; // any other key ends the typing, and does what it does
                if (key == KEY_NUM0) {
                    findN = findV = 0;
                    sound.play(Sound.MOVE);
                } else if (upDown) {
                    topic = (topic + (action == UP ? n - 1 : 1)) % n;
                    sound.play(Sound.MOVE);
                } else if (fire) {
                    page = 0;
                    state = PAGE;
                } else if (back) {
                    state = from;
                }
                break;
            case PAGE:
                n = helpPages(topic).length;
                if (back || fire && page == n - 1) state = from == PAUSE ? PAUSE : HELP;
                else if ((action == RIGHT || fire) && page < n - 1) page++;
                else if (action == LEFT && page > 0) page--;
                break;
            case SCORES:
                if (upDown) row = (row + (action == UP ? games.length - 1 : 1)) % games.length;
                else if (back || fire) toMenu(BEST);
                break;
            case CREDITS:
                if (back || fire) toMenu(ABOUT);
                break;
            case SEASON:
                if (back) {
                    toMenu(SURVIVE);
                } else if (upDown) { // the other calendar: each stands where it stood
                    season = plans[1 - season.plan];
                    save();
                    sound.play(Sound.MOVE);
                } else if (season.playing && resume != null) {
                    if (fire) resumeGame(); // the day's match is paused: back into it
                } else if (action == LEFT || action == RIGHT) {
                    level = (level + (action == LEFT ? 2 : 1)) % 3;
                    sound.play(Sound.MOVE);
                } else if (fire && season.day == 0) {
                    season.begin();
                    save();
                    sound.play(Sound.TOGGLE);
                } else if (fire) {
                    startMatch(System.currentTimeMillis());
                }
                break;
            case ENDING:
                if (back || fire) toMenu(SURVIVE);
                break;
            default: // LOADING: the keys wait for the round to be back
        }
        repaint();
    }

    // ---- painting (the colours and shapes are Ui's: ../DESIGN.md) ----
    /** The screen last painted and when it came up, for the slide. */
    private int shownSt = -1, slideDir;
    private long slideAt;

    protected void paint(Graphics g) {
        long began = System.currentTimeMillis();
        int w = getWidth(), h = getHeight(), bar = lineH + 10;
        g.setColor(Ui.BG);
        g.fillRect(0, 0, w, h);
        String left, right;
        synchronized (this) {
            int st = state == ASK ? askBack : state;
            if (st != shownSt) { // another screen: it slides in from the side it lies on
                slideDir = shownSt < 0 || motion != 0 ? 0 : DEPTH[st] > DEPTH[shownSt] ? 1 : DEPTH[st] < DEPTH[shownSt] ? -1 : 0;
                shownSt = st;
                slideAt = began;
                if (slideDir != 0) animate(SLIDE_MS);
            }
            int dx = slideDir * (18 - Ui.mix(0, 18, Ui.ease(slideAt, SLIDE_MS)));
            g.translate(dx, 0);
            paintScreen(g, st, w, h - bar);
            g.translate(-dx, 0);
            if (state == ASK) {
                if (ask == ASK_EXIT) ask(g, w, h - bar, "나가시겠어요?", null);
                else ask(g, w, h - bar, season.playing ? "일정표로 갈까요?" : "목록으로 갈까요?", "이 판은 이어하기로 남아요");
            }
            String[] s = softLabels();
            left = s[0];
            right = s[1];
        }
        if (left != null || right != null) {
            g.setColor(Ui.CARD);
            g.fillRect(0, h - bar, w, bar);
            g.setColor(Ui.TEXT);
            if (left != null) Arcade.bold(g, left, 10, h - bar + 5, TL);
            if (right != null) Arcade.bold(g, right, w - 11, h - bar + 5, TR);
        }
        if (toast != null && System.currentTimeMillis() < toastUntil) {
            int tw = Font.getDefaultFont().stringWidth(toast) + 20;
            Ui.pill(g, (w - tw) / 2, h - bar - lineH - 22, tw, lineH + 10, Ui.PAPER);
            g.setColor(Ui.INK);
            g.drawString(toast, w / 2, h - bar - lineH - 17, TC);
        }
        paintMs = (int) (System.currentTimeMillis() - began);
    }

    private String[] softLabels() {
        switch (state) {
            case LOGO:
            case TITLE:
            case LOADING:
                return new String[] {null, null};
            case PLAY:
                return game.soft() == null ? new String[] {"메뉴", null} : new String[] {game.soft(), "메뉴"};
            case PAUSE:
                return new String[] {"선택", "계속"};
            case ASK:
                return new String[] {"예", "아니오"};
            case CATS:
                return new String[] {"열기", "뒤로"};
            case LEVEL:
                return new String[] {"시작", "뒤로"};
            case OVER:
                return outcome >= 0 ? new String[] {"다음", "그만"} : new String[] {"다시", "목록"};
            case SEASON:
                return new String[] {season.day == 0 ? "새로" : season.playing && resume != null ? "이어서" : "시작", "뒤로"};
            case ENDING:
                return new String[] {"확인", null};
            case SETTINGS:
                return new String[] {"바꾸기", "뒤로"};
            case PAGE:
                return new String[] {page < helpPages(topic).length - 1 ? "다음" : "목차", "목차"};
            case SCORES:
            case CREDITS:
                return new String[] {null, "뒤로"};
            default: // MENU, GAMES, HELP
                return new String[] {"선택", "뒤로"};
        }
    }

    private void paintScreen(Graphics g, int st, int w, int h) {
        if (st == LOGO) {
            paintLogo(g, w, h);
        } else if (st == TITLE) {
            paintTitle(g, w, h);
        } else if (st == MENU) {
            paintMenu(g, w, h);
        } else if (st == CATS) {
            paintCats(g, w, h);
        } else if (st == GAMES) {
            paintGames(g, w, h);
        } else if (st == LEVEL) {
            paintLevel(g, w, h);
        } else if (st == SETTINGS) {
            paintSettings(g, w, h);
        } else if (st == HELP) {
            paintTopics(g, w, h);
        } else if (st == PAGE) {
            paintHelpPage(g, w, h);
        } else if (st == SCORES) {
            paintScores(g, w, h);
        } else if (st == CREDITS) {
            paintCredits(g, w, h);
        } else if (st == SEASON) {
            paintSeason(g, w, h);
        } else if (st == ENDING) {
            paintEnding(g, w, h);
        } else if (st == LOADING) {
            int top = header(g, w, games[pick].name(), null);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "이어하는 중이에요", w / 2, top + 80, TC);
            Ui.bar(g, 40, top + 110, w - 80, ticks, Math.max(1, rticks), Ui.ACCENT);
        } else {
            paintPlay(g, w, h, st == PAUSE);
            if (st == PAUSE) paintPause(g, w, h);
            if (st == OVER) paintOver(g, w, h);
        }
    }

    // The lit block's way from the last choice to this one (설정 「움직임」 켬): where it set out from, where it is going, since when.
    private int gKey = -1, fx, fy, fw, fh, gx, gy, gw, gh;
    private long gAt;

    /**
     * Where the lit block is now, on its way to (x, y, w, h). {@code key} names the list it moves in: in another
     * list it is there at once. Returns {x, y, w, h}.
     */
    private int[] glide(int key, int x, int y, int w, int h) {
        if (key != gKey || motion != 0) {
            gKey = key;
            gAt = 0;
        } else if (x != gx || y != gy || w != gw || h != gh) {
            int[] now = lit();
            fx = now[0];
            fy = now[1];
            fw = now[2];
            fh = now[3];
            gAt = System.currentTimeMillis();
            animate(GLIDE_MS);
        }
        gx = x;
        gy = y;
        gw = w;
        gh = h;
        return lit();
    }

    private int[] lit() {
        int e = Ui.ease(gAt, GLIDE_MS);
        return new int[] {Ui.mix(fx, gx, e), Ui.mix(fy, gy, e), Ui.mix(fw, gw, e), Ui.mix(fh, gh, e)};
    }

    /** The maker's mark, as on every otterpebble game: three pebbles settle into a cairn, then the name. */
    private void paintLogo(Graphics g, int w, int h) {
        int shown = (seen ? LOGO_AGAIN : LOGO_FIRST) - logoLeft;
        int cx = w / 2, base = h / 2 + 4, y = base;
        int[] pw = {64, 46, 30}, ph = {26, 20, 15}, col = {Ui.FAINT, Ui.SUB, Ui.PAPER_DIM};
        for (int i = 0; i < 3; i++) {
            y -= ph[i] - 3;
            if (seen || shown > i) {
                g.setColor(col[i]);
                g.fillArc(cx - pw[i] / 2, y, pw[i], ph[i], 0, 360);
            }
        }
        if (seen || shown > 3) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, "otterpebble", cx, base + 34, TC);
        }
    }

    private Image titleArt;

    /** The title: the ten kinds as a keypad of lit keys, pressed one after another, and the name in letters twice the size. */
    private void paintTitle(Graphics g, int w, int h) {
        int cx = w / 2, cy = h / 2 - 84;
        for (int i = 0; i < Ui.KIND.length; i++) {
            int x = cx - 98 + (i % 5) * 40, y = cy + (i / 5) * 38;
            boolean down = motion == 0 && frame % Ui.KIND.length == i;
            if (down) Ui.pill(g, x, y + 3, 36, 28, Ui.KIND[i]);
            else Ui.block(g, x, y, 36, 28, Ui.KIND[i], Ui.KIND_LIP[i]);
            g.setColor(Ui.INK);
            Arcade.bold(g, CELL_KEY[i == 9 ? 11 : i + 1], x + 18, y + 8 + (down ? 3 : 0), TC);
        }
        if (titleArt == null) titleArt = Arcade.big(NAME, 2, Ui.TEXT, Ui.BG);
        if (titleArt != null && titleArt.getWidth() > 0 && titleArt.getWidth() <= w) {
            g.drawImage(titleArt, cx, cy + 96, TC);
        } else {
            g.setColor(Ui.TEXT);
            Arcade.large(g, NAME, cx, cy + 106, TC);
        }
        g.setColor(Ui.SUB);
        g.drawString("머리로 겨루는 게임 " + games.length + "가지", cx, cy + 142, TC);
        if ((frame / 3) % 2 == 0) {
            g.setColor(Ui.ACCENT);
            Arcade.bold(g, "아무 키나 누르세요", cx, h - lineH - 14, TC);
        }
    }

    /** A screen's name at the top left, and a word about it at the right. Returns where the screen begins under it. */
    private int header(Graphics g, int w, String title, String side) {
        g.setColor(Ui.TEXT);
        Arcade.bold(g, title, 12, 6, TL);
        if (side != null) {
            g.setColor(Ui.SUB);
            g.drawString(side, w - 12, 6, TR);
        }
        return lineH + 12;
    }

    /**
     * The main menu: the two ways to play (and the round kept, if any) as wide keys, the rest as a short list under them.
     * The chosen one is lit; the lit block slides to it.
     */
    private void paintMenu(Graphics g, int w, int h) {
        g.setColor(Ui.TEXT);
        Arcade.large(g, NAME, 14, 14, TL);
        g.setColor(Ui.SUB);
        g.drawString("두뇌 게임 " + games.length + "가지", 14, 34, TL);
        int n = items.length, sel = state == MENU || state == ASK ? menu : -1, rh = n > 7 ? 21 : 24;
        int[] top = new int[n], tall = new int[n];
        for (int i = 0, y = 54; i < n; i++) {
            top[i] = y;
            tall[i] = items[i] == FREE ? 46 : items[i] == RESUME || items[i] == SURVIVE ? (n > 7 ? 32 : 36) : rh - 2;
            y += tall[i] + (items[i] <= SURVIVE ? 9 : 2);
        }
        for (int i = 0; i < n; i++) if (items[i] <= SURVIVE) Ui.card(g, 10, top[i], w - 20, tall[i]);
        int[] at = sel < 0 ? null : glide(MENU, 10, top[sel], w - 20, tall[sel]);
        if (at != null && items[sel] <= SURVIVE) Ui.block(g, at[0], at[1], at[2], at[3], Ui.ACCENT, Ui.ACCENT_LIP);
        else if (at != null) Ui.pill(g, at[0], at[1], at[2], at[3], Ui.RAISED);
        for (int i = 0; i < n; i++) {
            int it = items[i], y = top[i], ink = i == sel ? Ui.INK : Ui.TEXT, sub = i == sel ? Ui.INK : Ui.SUB;
            if (it == FREE) {
                g.setColor(ink);
                Arcade.large(g, MAIN[it], 24, y + 7, TL);
                g.setColor(sub);
                g.drawString("갈래별로 찾아요", 24, y + 26, TL);
                g.setColor(i == sel ? Ui.INK : Ui.RAISED);
                g.fillArc(w - 46, y + 11, 24, 24, 0, 360);
                g.setColor(i == sel ? Ui.ACCENT : Ui.TEXT);
                Arcade.play(g, w - 37, y + 23, 6);
            } else if (it == RESUME) {
                g.setColor(ink);
                Arcade.bold(g, MAIN[it], 24, y + (tall[i] - 2 * lineH) / 2, TL);
                g.setColor(sub);
                g.drawString(resume != null && resume.length > 0 ? gameName(resume[0]) : "", 24, y + (tall[i] - 2 * lineH) / 2 + lineH + 1, TL);
                g.setColor(i == sel ? Ui.INK : Ui.SUB);
                g.fillRect(w - 38, y + tall[i] / 2 - 5, 2, 11);
                Arcade.play(g, w - 34, y + tall[i] / 2, 5);
            } else if (it == SURVIVE) {
                g.setColor(ink);
                Arcade.bold(g, MAIN[it], 24, y + (tall[i] - 2 * lineH) / 2, TL);
                g.setColor(sub);
                boolean passes = season.plan == Season.PASSES;
                g.drawString(passes ? (season.day > 0 ? season.day + "고개째" : season.crowns > 0 ? "열 고개를 " + season.crowns + "번 넘었어요" : "열 고개를 넘어요")
                    : season.day > 0 ? season.day + "일째" : season.crowns > 0 ? "우승 " + season.crowns + "번" : "일곱 날을 버텨요", 24, y + (tall[i] - 2 * lineH) / 2 + lineH + 1, TL);
                for (int d = 1, days = season.days(), step = passes ? 9 : 13; d <= days; d++) { // the season's days: done, today, to come
                    g.setColor(i == sel ? (d <= season.day ? Ui.INK : Ui.ACCENT_LIP) : d < season.day ? Ui.GOOD : d == season.day ? Ui.ACCENT : Ui.RAISED);
                    g.fillRoundRect(w - 29 - (days - d) * step, y + tall[i] / 2 - 5, step - 3, 10, 4, 4);
                }
            } else {
                icon(g, it, 26, y + tall[i] / 2, i == sel ? Ui.ACCENT : Ui.SUB, i == sel ? Ui.RAISED : Ui.BG);
                g.setColor(Ui.TEXT);
                if (i == sel) Arcade.bold(g, MAIN[it], 44, y + (tall[i] - lineH) / 2, TL);
                else g.drawString(MAIN[it], 44, y + (tall[i] - lineH) / 2, TL);
            }
        }
    }

    /** A short list with marks, on whatever is under it; the chosen row is on a raised pill that slides to it. */
    private void rows(Graphics g, int key, int w, int y, String[] labels, int[] icons, int sel, int under) {
        int rh = lineH + 12;
        if (sel >= 0) {
            int[] at = glide(key, 14, y + sel * rh, w - 28, rh - 2);
            Ui.pill(g, at[0], at[1], at[2], at[3], Ui.RAISED);
        }
        for (int i = 0; i < labels.length; i++, y += rh) {
            icon(g, icons[i], 32, y + rh / 2 - 1, i == sel ? Ui.ACCENT : Ui.SUB, i == sel ? Ui.RAISED : under);
            g.setColor(Ui.TEXT);
            if (i == sel) Arcade.bold(g, labels[i], 50, y + 5, TL);
            else g.drawString(labels[i], 50, y + 5, TL);
            if (i == sel) {
                g.setColor(Ui.ACCENT);
                Arcade.play(g, w - 30, y + rh / 2 - 1, 4);
            }
        }
    }

    /** A menu mark in {@code ink}, about 12 px across; {@code under} is the colour it sits on (a mark with a hole shows it). */
    private void icon(Graphics g, int id, int cx, int cy, int ink, int under) {
        g.setColor(ink);
        int r = 5;
        if (id == RESUME) {
            g.fillRect(cx - r, cy - r, 2, 2 * r + 1);
            Arcade.play(g, cx - r + 3, cy, r);
        } else if (id == BEST) { // a cup
            g.fillRoundRect(cx - r, cy - r, 2 * r + 1, r + 3, 4, 4);
            g.fillRect(cx - 1, cy, 3, r);
            g.fillRect(cx - r + 1, cy + r - 1, 2 * r - 1, 2);
        } else if (id == SETUP) { // a gear: four teeth, a disc, a hole
            g.fillRect(cx - 1, cy - r - 1, 3, 2 * r + 3);
            g.fillRect(cx - r - 1, cy - 1, 2 * r + 3, 3);
            g.fillArc(cx - r + 1, cy - r + 1, 2 * r - 1, 2 * r - 1, 0, 360);
            g.setColor(under);
            g.fillRect(cx - 1, cy - 1, 3, 3);
        } else if (id == HOWTO) {
            Arcade.bold(g, "?", cx, cy - lineH / 2, TC);
        } else if (id == ABOUT) {
            g.fillRect(cx - 1, cy - r, 3, 3);
            g.fillRect(cx - 1, cy - r + 4, 3, 2 * r - 3);
        } else if (id == EXIT) { // a door with an arrow leaving it
            g.fillRect(cx - r, cy - r, 2, 2 * r + 1);
            g.fillRect(cx - r, cy - r, r + 1, 2);
            g.fillRect(cx - r, cy + r - 1, r + 1, 2);
            g.fillRect(cx - 1, cy - 1, r + 1, 2);
            Arcade.play(g, cx + r - 2, cy, 3);
        } else { // HOME: a roof over a box
            g.fillTriangle(cx - r - 1, cy - 1, cx + r + 1, cy - 1, cx, cy - r - 2);
            g.fillRect(cx - r + 1, cy, 2 * r - 1, r);
        }
    }

    /**
     * 자유 대전, first: the kinds, laid out as the keypad is, the key that opens each written on it, and everything
     * as a wide key above them. A kind's colour is its games' colour everywhere else.
     */
    private void paintCats(Graphics g, int w, int h) {
        int bundles = 0;
        for (int i = 0; i < games.length; i++) bundles = Math.max(bundles, games[i].bundle());
        // the place for where the games came from: one bundle today, a filter once there are two
        header(g, w, MAIN[FREE], bundles == 1 ? Game.BUNDLES[0] : "묶음 " + bundles + "개");
        int cw = 70, ch = 46, sel = state == CATS || state == ASK ? cell : -1;
        Ui.card(g, 10, 30, w - 20, 30);
        for (int c = 1; c <= 12; c++) Ui.card(g, 10 + (c - 1) % 3 * 75, 70 + (c - 1) / 3 * 54, cw, ch);
        if (sel >= 0) {
            int t = CELL_TAB[sel], k = t - KIND0;
            int[] at = sel == 0 ? glide(CATS, 10, 30, w - 20, 30) : glide(CATS, 10 + (sel - 1) % 3 * 75, 70 + (sel - 1) / 3 * 54, cw, ch);
            Ui.block(g, at[0], at[1], at[2], at[3], t >= KIND0 ? Ui.KIND[k] : Ui.ACCENT, t >= KIND0 ? Ui.KIND_LIP[k] : Ui.ACCENT_LIP);
        }
        g.setColor(sel == 0 ? Ui.INK : Ui.TEXT);
        Arcade.bold(g, tabName(ALL), 22, 39, TL);
        g.setColor(sel == 0 ? Ui.INK : Ui.SUB);
        g.drawString(games.length + "가지", w - 22, 39, TR);
        for (int c = 1; c <= 12; c++) {
            int x = 10 + (c - 1) % 3 * 75, y = 70 + (c - 1) / 3 * 54, t = CELL_TAB[c], n = list(t, 0).length;
            boolean on = c == sel, none = t >= KIND0 && n == 0;
            int color = t >= KIND0 ? Ui.KIND[t - KIND0] : Ui.ACCENT;
            // the key's cap
            if (!none) Ui.pill(g, x + 6, y + 6, 14, 14, on ? Ui.INK : color);
            g.setColor(none ? (on ? Ui.INK : Ui.FAINT) : on ? color : Ui.INK);
            Arcade.bold(g, CELL_KEY[c], x + 13, y + 7, TC);
            g.setColor(on ? Ui.INK : none ? Ui.FAINT : Ui.TEXT);
            if (on) Arcade.bold(g, tabName(t), x + 6, y + 26, TL);
            else g.drawString(tabName(t), x + 6, y + 26, TL);
            g.setColor(on ? Ui.INK : none ? Ui.FAINT : Ui.SUB);
            g.drawString(none ? "곧" : "" + n, x + cw - 6, y + 7, TR);
        }
        g.setColor(Ui.SUB);
        g.drawString("숫자를 누르면 바로 열려요", w / 2, h - lineH - 4, TC);
    }

    private static String seatsText(Games.Row gm) {
        return gm.seats() == 2 ? "둘이서" : gm.seats() + "명";
    }

    /** A game's mark on its tile: the tile is the floor's colour, with a line of the game's kind under the mark. */
    private void tile(Graphics g, Games.Row gm, int x, int y, int d, int under) {
        Ui.pill(g, x, y, d, d, under);
        g.setColor(gm.tint());
        g.fillRect(x + 4, y + d - 3, d - 8, 2);
        gm.game().icon(g, x + d / 2, y + d / 2 - 1); // the game draws its own mark: a row first on screen makes its game
    }

    /**
     * 자유 대전, then: one tab's games. The strip shows the tab and its neighbours (4 6), the header how many play (#),
     * a starred game carries its star (*). The list scrolls once there are more games than fit.
     */
    private void paintGames(Graphics g, int w, int h) {
        header(g, w, MAIN[FREE], "# " + SEATS[seatF]);
        // the strip: up to five tabs, this one in the middle where it can be. A kind without a game is not on it.
        int[] tabs = new int[TABS];
        int nt = 0, cur = 0;
        for (int t = 0; t < TABS; t++) {
            if (t >= KIND0 && list(t, 0).length == 0) continue;
            if (t == tab) cur = nt;
            tabs[nt++] = t;
        }
        Font f = Font.getDefaultFont();
        int first = Math.max(0, cur - 2);
        for (int x = 5, i = first; i <= cur; i++) { // as many tabs before this one as leave it whole on the strip
            x += f.stringWidth(tabName(tabs[i])) + 16;
            if (x > w - 3) {
                first++;
                i = first - 1;
                x = 5;
            }
        }
        for (int x = 5, i = first; i < nt; i++) {
            int t = tabs[i], tw = f.stringWidth(tabName(t)) + 14;
            if (x + tw > w - 5) break;
            if (t == tab) Ui.pill(g, x, 26, tw, 20, t >= KIND0 ? Ui.KIND[t - KIND0] : Ui.ACCENT);
            g.setColor(t == tab ? Ui.INK : Ui.SUB);
            if (t == tab) Arcade.bold(g, tabName(t), x + tw / 2, 30, TC);
            else g.drawString(tabName(t), x + tw / 2, 30, TC);
            x += tw + 2;
        }
        int y = 52, rh = 36, n = shown.length, fit = Math.max(1, (h - y - lineH - 6) / rh), sel = state == GAMES || state == ASK ? row : -1;
        if (n == 0) {
            g.setColor(Ui.TEXT);
            Arcade.bold(g, tab == FAVS ? "별표한 게임이 없어요" : tab == RECENT ? "아직 한 게임이 없어요" : "맞는 게임이 없어요", w / 2, y + 60, TC);
            g.setColor(Ui.SUB);
            g.drawString(tab == FAVS ? "목록에서 * 를 눌러 넣어요" : tab == RECENT ? "한 판 하면 여기에 모여요" : "# 으로 인원을 바꿔요", w / 2, y + 66 + lineH, TC);
        }
        int top = Math.max(0, Math.min(sel - fit / 2, n - fit));
        if (sel >= 0 && n > 0) {
            int[] at = glide(GAMES, 8, y + (sel - top) * rh, w - 16 - (n > fit ? 4 : 0), rh - 4);
            Ui.block(g, at[0], at[1], at[2], at[3], Ui.RAISED, Ui.LIP);
        }
        for (int i = top; i < n && i < top + fit; i++, y += rh) {
            Games.Row gm = games[shown[i]];
            tile(g, gm, 14, y + 4, 24, i == sel ? Ui.BG : Ui.CARD);
            g.setColor(Ui.TEXT);
            if (i == sel) Arcade.bold(g, gm.name(), 46, y + 3, TL);
            else g.drawString(gm.name(), 46, y + 3, TL);
            g.setColor(Ui.SUB);
            g.drawString(code(gm.id()) + "  " + seatsText(gm) + "  " + Game.KINDS[gm.kind() - 1] + (gm.also() > 0 ? " " + Game.KINDS[gm.also() - 1] : ""), 46, y + 16, TL);
            if (fav[shown[i]]) Ui.star(g, w - 26 - (n > fit ? 4 : 0), y + 16, Ui.ACCENT);
        }
        if (n > fit) { // where the list stands
            int track = fit * rh - 4;
            g.setColor(Ui.CARD);
            g.fillRect(w - 6, 52, 3, track);
            g.setColor(Ui.SUB);
            g.fillRect(w - 6, 52 + track * top / n, 3, Math.max(8, track * fit / n));
        }
        codeLine(g, w, h, "* 즐겨찾기  # 인원  4 6 갈래  0 번호");
    }

    /** A game's number as the list and the topics write it and as 0 takes it: two digits. */
    static String code(int id) {
        return (id < 10 ? "0" : "") + id;
    }

    /** The line under the list and under the topics: what the keys do, or the code being typed (the digits still to come as bars). */
    private void codeLine(Graphics g, int w, int h, String keys) {
        if (findN >= 0) {
            g.setColor(Ui.ACCENT);
            Arcade.bold(g, "번호 " + (findN == 1 ? findV + "_" : "__") + "  두 자리를 눌러요", w / 2, h - lineH - 4, TC);
        } else {
            g.setColor(Ui.SUB);
            g.drawString(keys, w / 2, h - lineH - 4, TC);
        }
    }

    /** The picked game's own screen: its colour, what it is, how the person has done at it, and the level to play it at. */
    private void paintLevel(Graphics g, int w, int h) {
        Games.Row gm = games[pick];
        int k = gm.kind() - 1, y = header(g, w, MAIN[FREE], Game.BUNDLES[Math.max(0, Math.min(Game.BUNDLES.length, gm.bundle()) - 1)]) + 6;
        Ui.block(g, 10, y, w - 20, 60, Ui.KIND[k], Ui.KIND_LIP[k]);
        tile(g, gm, 20, y + 12, 36, Ui.BG);
        g.setColor(Ui.INK);
        Arcade.large(g, gm.name(), 66, y + 15, TL);
        g.drawString(seatsText(gm) + "  " + Game.KINDS[k] + (gm.also() > 0 ? " " + Game.KINDS[gm.also() - 1] : ""), 66, y + 35, TL);
        if (fav[pick]) Ui.star(g, w - 24, y + 14, Ui.INK);
        y += 72;
        g.setColor(plays[pick] == 0 ? Ui.SUB : Ui.TEXT);
        g.drawString(plays[pick] == 0 ? "아직 안 해 봤어요" : plays[pick] + "판 가운데 1등 " + wins[pick] + "번", 14, y, TL);
        if (plays[pick] > 0) {
            g.setColor(Ui.ACCENT);
            Arcade.bold(g, gm.game().scoreText(best[pick]), w - 14, y, TR);
        }
        y += lineH + 16;
        g.setColor(Ui.SUB);
        g.drawString("난이도", 14, y, TL);
        y += lineH + 6;
        int[] at = glide(LEVEL, 10 + row * 75, y, 70, lineH + 16);
        for (int i = 0; i < 3; i++) Ui.card(g, 10 + i * 75, y, 70, lineH + 16);
        Ui.block(g, at[0], at[1], at[2], at[3], Ui.ACCENT, Ui.ACCENT_LIP);
        for (int i = 0; i < 3; i++) {
            g.setColor(i == row ? Ui.INK : Ui.TEXT);
            if (i == row) Arcade.bold(g, LEVELS[i], 45 + i * 75, y + 8, TC);
            else g.drawString(LEVELS[i], 45 + i * 75, y + 8, TC);
        }
        g.setColor(Ui.TEXT);
        g.drawString(LEVEL_NOTES[row], w / 2, y + lineH + 30, TC);
        g.setColor(Ui.SUB);
        g.drawString("4 6 고르고 5 로 시작해요", w / 2, h - lineH - 4, TC);
    }

    private void paintSettings(Graphics g, int w, int h) {
        int y = header(g, w, "설정", null) + 8, rh = lineH + 18;
        String[] names = {"소리", "진동", "움직임"};
        boolean[] on = {sound.enabled, vibrate};
        for (int i = 0; i < 3; i++) Ui.card(g, 10, y + i * (rh + 8), w - 20, rh);
        int[] at = glide(SETTINGS, 10, y + row * (rh + 8), w - 20, rh);
        Ui.block(g, at[0], at[1], at[2], at[3], Ui.RAISED, Ui.LIP);
        for (int i = 0; i < 3; i++) {
            int ry = y + i * (rh + 8), under = i == row ? Ui.RAISED : Ui.CARD;
            g.setColor(Ui.TEXT);
            if (i == row) Arcade.bold(g, names[i], 22, ry + 9, TL);
            else g.drawString(names[i], 22, ry + 9, TL);
            if (i < 2) { // a switch: the knob is at the right and the track is lit while it is on
                g.setColor(on[i] ? Ui.TEXT : Ui.SUB);
                g.drawString(on[i] ? "켬" : "끔", w - 62, ry + 9, TR);
                Ui.pill(g, w - 54, ry + 8, 32, 14, on[i] ? Ui.GOOD : Ui.LINE);
                Ui.pill(g, on[i] ? w - 36 : w - 52, ry + 10, 12, 10, on[i] ? Ui.INK : Ui.SUB);
            } else { // three in a row, the chosen one lit
                for (int m = 0; m < 3; m++) {
                    int mx = w - 22 - (3 - m) * 38;
                    Ui.pill(g, mx, ry + 5, 36, lineH + 8, m == motion ? Ui.ACCENT : i == row ? Ui.CARD : Ui.RAISED);
                    g.setColor(m == motion ? Ui.INK : Ui.SUB);
                    g.drawString(MOTIONS[m], mx + 18, ry + 9, TC);
                }
            }
        }
        g.setColor(Ui.TEXT);
        if (row == 2) g.drawString(MOTION_NOTES[motion], w / 2, y + 3 * (rh + 8) + 6, TC);
        g.setColor(Ui.SUB);
        g.drawString("2 8 로 고르고 5 로 바꿔요", w / 2, h - lineH - 4, TC);
    }

    private void paintTopics(Graphics g, int w, int h) {
        int y = header(g, w, "게임 방법", null) + 4, rh = lineH + 10, n = games.length + 1;
        int fit = Math.max(1, (h - y - lineH - 6) / rh), first = Math.max(0, Math.min(topic - fit / 2, n - fit));
        int nameX = 48; // past the dot and the two digits (30 + 12 at the engine's digit width) and a gap
        int[] at = glide(HELP, 8, y + (topic - first) * rh, w - 20, rh - 2);
        Ui.pill(g, at[0], at[1], at[2], at[3], Ui.RAISED);
        for (int i = first; i < n && i < first + fit; i++, y += rh) {
            g.setColor(i == 0 ? Ui.ACCENT : games[i - 1].tint()); // the kind's colour, as a dot
            g.fillRoundRect(16, y + rh / 2 - 5, 8, 8, 4, 4);
            if (i > 0) { // the number 0 takes, before the name: the collection's own line is no game and has none
                g.setColor(Ui.SUB);
                g.drawString(code(games[i - 1].id()), 30, y + 4, TL);
            }
            g.setColor(Ui.TEXT);
            if (i == topic) Arcade.bold(g, i == 0 ? HELP_HUB[0][0] : games[i - 1].name(), nameX, y + 4, TL);
            else g.drawString(i == 0 ? HELP_HUB[0][0] : games[i - 1].name(), nameX, y + 4, TL);
        }
        int track = fit * rh - 2, top = lineH + 16;
        g.setColor(Ui.CARD);
        g.fillRect(w - 6, top, 3, track);
        g.setColor(Ui.SUB);
        g.fillRect(w - 6, top + track * first / n, 3, Math.max(8, track * fit / n));
        codeLine(g, w, h, "0 과 번호 두 자리는 그 게임이에요");
    }

    private void paintHelpPage(Graphics g, int w, int h) {
        String[][] pages = topic == 0 ? HELP_HUB : games[topic - 1].game().help();
        int n = pages.length, y = header(g, w, pages[page][0], (page + 1) + "/" + n) + 10;
        int bottom = h - lineH - 14;
        if (topic > 0) {
            int art = games[topic - 1].game().helpArt(g, page, w / 2, y);
            if (art > 0) y += art + 8;
        }
        g.setColor(Ui.TEXT);
        for (int i = 1; i < pages[page].length; i++) g.drawString(pages[page][i], w / 2, y + (i - 1) * (lineH + 2), TC);
        for (int i = 0; i < n; i++) {
            g.setColor(i == page ? Ui.ACCENT : Ui.LINE);
            g.fillRect(w / 2 - n * 6 + i * 12 + 1, bottom + 1, 8, 4);
        }
        g.setColor(Ui.SUB);
        g.drawString("4 6 넘기고 CLR 목차로", w / 2, h - lineH - 4, TC);
    }

    /** Per game: rounds played, firsts, and the best score in the game's own words. */
    private void paintScores(Graphics g, int w, int h) {
        int y = header(g, w, "기록", null) + 4, rh = 2 * lineH + 12, n = games.length;
        int fit = Math.max(1, (h - y) / (rh + 5)), first = Math.max(0, Math.min(row - fit / 2, n - fit)), top = y;
        for (int i = first; i < n && i < first + fit; i++, y += rh + 5) {
            Ui.card(g, 8, y, w - 22, rh);
            g.setColor(games[i].tint());
            g.fillRect(8, y + 6, 3, rh - 12);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, games[i].name(), 20, y + 5, TL);
            g.setColor(Ui.SUB);
            if (plays[i] == 0) {
                g.drawString("아직 안 해 봤어요", 20, y + lineH + 7, TL);
            } else {
                g.drawString(plays[i] + "판 가운데 1등 " + wins[i] + "번", 20, y + lineH + 7, TL);
                g.setColor(Ui.ACCENT);
                g.drawString(games[i].game().scoreText(best[i]), w - 22, y + 5, TR);
            }
        }
        int track = fit * (rh + 5) - 5;
        g.setColor(Ui.CARD);
        g.fillRect(w - 6, top, 3, track);
        g.setColor(Ui.SUB);
        g.fillRect(w - 6, top + track * first / n, 3, Math.max(8, track * fit / n));
    }

    private void paintCredits(Graphics g, int w, int h) {
        int y = header(g, w, "제작자 정보", null) + 8;
        String version = midlet == null ? null : midlet.getAppProperty("MIDlet-Version");
        String[][] rows = {{"게임", NAME}, {"버전", version == null ? "?" : version}, {"만든 곳", "otterpebble"}, {"라이선스", "MIT"}};
        int rh = lineH + 8;
        Ui.card(g, 10, y, w - 20, rows.length * rh + 8);
        for (int i = 0; i < rows.length; i++) {
            int ry = y + 6 + i * rh;
            g.setColor(Ui.SUB);
            g.drawString(rows[i][0], 22, ry + 4, TL);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, rows[i][1], w - 23, ry + 4, TR);
        }
        y += rows.length * rh + 26;
        g.setColor(Ui.SUB);
        g.drawString("그림, 소리, 글꼴을 빌려 오지 않고", w / 2, y, TC);
        g.drawString("모두 새로 만들었어요", w / 2, y + lineH + 2, TC);
        g.setColor(Ui.ACCENT);
        g.drawString("featurephone.otterpebble.com", w / 2, y + 2 * lineH + 14, TC);
    }

    /** The round: the game's name (after a mark of its kind's colour), the round count and the time bar on top, the game's board under it. */
    private void paintPlay(Graphics g, int w, int h, boolean hidden) {
        int bar = lineH + 8, top = bar + 10;
        if (!hidden) {
            long t0 = System.currentTimeMillis();
            game.paint(g, top, w, h);
            worstPaint = Math.max(worstPaint, (int) (System.currentTimeMillis() - t0));
        }
        g.setColor(Ui.BG);
        g.fillRect(0, 0, w, top);
        g.setColor(game.tint());
        g.fillRect(8, 5, 3, lineH - 2);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, game.name(), 16, 4, TL);
        String r = game.round();
        if (r != null) {
            g.setColor(Ui.SUB);
            g.drawString(r, w - 8, 4, TR);
        }
        if (game.busy && state == PLAY) {
            // 생각 중, with one to three dots walking
            g.setColor(Ui.ACCENT);
            g.drawString("생각 중", w / 2 + 14, 4, TL);
            int tw = Font.getDefaultFont().stringWidth("생각 중");
            for (int i = 0; i <= frame % 3; i++) g.fillRect(w / 2 + 18 + tw + i * 5, 4 + lineH - 5, 2, 2);
        }
        boolean blink = game.time * 10 < game.full && state == PLAY && (frame / 2) % 2 == 1;
        Ui.bar(g, 8, bar, w - 16, blink ? 0 : game.time, game.full, game.time * 5 < game.full ? Ui.BAD : game.time * 2 < game.full ? Ui.WARN : Ui.GOOD);
    }

    private void paintPause(Graphics g, int w, int h) {
        int top = 2 * lineH + 20;
        Ui.card(g, 8, top, w - 16, h - top - 10);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, "잠깐 쉬어요", w / 2, top + 12, TC);
        g.setColor(Ui.SUB);
        g.drawString("시간이 멈췄어요", w / 2, top + lineH + 16, TC);
        rows(g, PAUSE, w, top + 2 * lineH + 28, PAUSED_LABELS, PAUSED, state == PAUSE ? menu : -1, Ui.CARD);
    }

    private void ask(Graphics g, int w, int h, String question, String note) {
        int cw = w - 40, ch = (note == null ? 3 : 4) * lineH + 40, x = 20, y = (h - ch) / 2;
        g.setColor(Ui.BG); // the question clears a band of the screen under it, and has a rim: it lies over cards
        g.fillRect(0, y - 14, w, ch + 34);
        Ui.pill(g, x - 3, y - 3, cw + 6, ch + 9, Ui.LINE);
        Ui.card(g, x, y, cw, ch);
        g.setColor(Ui.TEXT);
        Arcade.bold(g, question, w / 2, y + 14, TC);
        if (note != null) {
            g.setColor(Ui.SUB);
            g.drawString(note, w / 2, y + lineH + 20, TC);
        }
        int by = y + ch - lineH - 22;
        Ui.button(g, w / 2 - 94, by, 88, lineH, "5 예", true);
        Ui.button(g, w / 2 + 6, by, 88, lineH, "CLR 아니오", false);
    }

    /**
     * The result card: every seat in finishing order, the person's row marked. A table of more than ten is in two columns.
     * With movement on the places are read out from the last up to the first, each line's number counting up, and the
     * verdict comes when the first place is out.
     */
    private void paintOver(Graphics g, int w, int h) {
        int n = game.seats(), cols = n > 10 ? 2 : 1, rows = (n + cols - 1) / cols, rh = lineH + (cols > 1 ? 3 : 5);
        int cw = w - (cols > 1 ? 12 : 28), ch = rows * rh + 3 * lineH + 46, x = (w - cw) / 2, y = Math.max(4, (h - ch - 3) / 2);
        Ui.pill(g, x - 3, y - 3, cw + 6, ch + 9, Ui.LINE);
        Ui.card(g, x, y, cw, ch);
        long since = motion == 0 ? System.currentTimeMillis() - overAt : REVEAL_MS + COUNT_MS;
        int step = REVEAL_MS / n;
        boolean out = since >= REVEAL_MS;
        int mine = game.place(0), firsts = 0;
        for (int s = 0; s < n; s++) if (game.place(s) == 1) firsts++;
        if (out) {
            g.setColor(mine == 1 ? Ui.ACCENT : Ui.TEXT);
            String verdict = mine > 1 ? (n == 2 ? "졌어요" : mine + "등이에요") : firsts == 1 ? "1등이에요!" : n == 2 ? "비겼어요" : "공동 1등이에요";
            Arcade.bold(g, verdict, w / 2, y + 10, TC);
        }
        int ry = y + lineH + 20, k = 0;
        for (int p = 1; p <= n; p++) {
            for (int s = 0; s < n; s++) {
                if (game.place(s) != p) continue;
                // one column: place, face, name, the seat's line. Two columns: the same, tighter and without 등.
                int colW = (cw - 12) / cols, cx = x + 6 + (k / rows) * colW, cy = ry + (k % rows) * rh;
                long shownFor = since - (long) (n - 1 - k) * step; // the last place is read out first
                k++;
                if (shownFor < 0) continue;
                if (s == 0) Ui.pill(g, cx, cy - 2, colW, rh, Ui.RAISED);
                g.setColor(p == 1 ? Ui.ACCENT : Ui.SUB);
                g.drawString(cols > 1 ? "" + p : p + "등", cx + (cols > 1 ? 3 : 8), cy, TL);
                Game.face(g, s, cx + (cols > 1 ? 24 : 52), cy + lineH / 2, cols > 1 ? 6 : 7);
                g.setColor(Ui.TEXT);
                if (s == 0) Arcade.bold(g, game.seat(s), cx + (cols > 1 ? 33 : 66), cy, TL);
                else g.drawString(game.seat(s), cx + (cols > 1 ? 33 : 66), cy, TL);
                g.setColor(s == 0 ? Ui.TEXT : Ui.SUB);
                g.drawString(Ui.count(game.note(s), (int) Math.min(256, shownFor * 256 / COUNT_MS)), cx + colW - (cols > 1 ? 2 : 8), cy, TR);
            }
        }
        ry += rows * rh;
        if (out && outcome >= 0) {
            g.setColor(outcome == Season.OUT || outcome == Season.LOST || outcome == Season.AGAIN ? Ui.BAD : Ui.ACCENT);
            Arcade.bold(g, OUTCOMES[outcome], w / 2, ry + 6, TC);
        } else if (out && !(newBest && motion == 0 && since < REVEAL_MS + 1200 && (since / 200) % 2 == 1)) { // a new record blinks in
            g.setColor(newBest ? Ui.ACCENT : Ui.SUB);
            g.drawString((newBest ? "새 기록 " : "내 기록 ") + game.scoreText(best[pick]), w / 2, ry + 6, TC);
        }
        if (newBest && motion == 0 && since < REVEAL_MS + 1200) animate(200);
        int bw = Math.min(cw, w - 28) / 2 - 14, bx = w / 2;
        Ui.button(g, bx - 4 - bw, ry + lineH + 11, bw, lineH, outcome >= 0 ? "5 다음" : "5 다시하기", true);
        Ui.button(g, bx + 4, ry + lineH + 11, bw, lineH, outcome >= 0 ? "CLR 그만" : "CLR 목록", false);
    }

    private String gameName(int id) {
        for (int i = 0; i < games.length; i++) if (games[i].id() == id) return games[i].name();
        return "?";
    }

    /**
     * The season's card: the seven days (main match, and the jail match beside it), today
     * lit, the days behind it ticked, and under them what is played next. With no season
     * under way the same calendar and how to begin one.
     */
    private void paintSeason(Graphics g, int w, int h) {
        Season s = season;
        g.setColor(Ui.SUB); // the last line: how to get to the other calendar
        g.drawString("2 8 다른 일정은 " + PLANS[1 - s.plan], w / 2, h - lineH - 6, TC);
        if (s.plan == Season.PASSES) {
            paintPasses(g, w, h);
            return;
        }
        int y = header(g, w, "생존 모드", s.day > 0 ? "남은 " + Season.LEFT[s.day - 1] + "명" : null) + 4, rh = lineH + 6;
        for (int d = 1; d <= Season.DAYS; d++, y += rh + 3) {
            boolean today = d == s.day, done = d < s.day;
            if (today) Ui.block(g, 4, y, w - 8, rh, Ui.ACCENT, Ui.ACCENT_LIP);
            else if (!done) Ui.pill(g, 4, y, w - 8, rh, Ui.CARD);
            // the two longest names side by side leave eight pixels: day at 11, main match at 36, jail match ending at w - 10
            int ink = today ? Ui.INK : done ? Ui.FAINT : Ui.TEXT, dim = today ? Ui.INK : done ? Ui.FAINT : Ui.SUB;
            g.setColor(done ? Ui.GOOD : dim);
            g.drawString(d + "일", 11, y + 3, TL);
            boolean jail = today && s.stage == 1;
            if (d == Season.DAYS) {
                g.setColor(ink);
                if (today) Arcade.bold(g, "결승", 36, y + 3, TL);
                else g.drawString("결승", 36, y + 3, TL);
                g.setColor(dim);
                g.drawString("두 번 먼저 이기기", w - 10, y + 3, TR);
                continue;
            }
            g.setColor(ink);
            if (today && !jail) Arcade.bold(g, gameName(Season.MAIN[d - 1]), 36, y + 3, TL);
            else g.drawString(gameName(Season.MAIN[d - 1]), 36, y + 3, TL);
            g.setColor(dim);
            String jn = gameName(Season.JAIL[d - 1]);
            Font f = Font.getDefaultFont();
            if (36 + f.stringWidth(gameName(Season.MAIN[d - 1])) + 8 + f.stringWidth(jn) > w - 10) { // too long a pair: the jail match's name without its spaces
                StringBuffer tight = new StringBuffer();
                for (int i = 0; i < jn.length(); i++) if (jn.charAt(i) != ' ') tight.append(jn.charAt(i));
                jn = tight.toString();
            }
            if (jail) Arcade.bold(g, jn, w - 10, y + 3, TR);
            else g.drawString(jn, w - 10, y + 3, TR);
        }
        y += 4;
        String a, b;
        if (s.day == 0) {
            a = "일곱 날을 버티면 우승이에요";
            b = s.crowns > 0 ? "지금까지 우승 " + s.crowns + "번" : "왼쪽 메인 매치, 오른쪽 감옥 매치";
        } else if (s.day == Season.DAYS) {
            a = "결승 " + s.wins + "승 " + s.losses + "패";
            b = "다음 게임은 " + gameName(s.game());
        } else if (s.stage == 1) {
            a = "감옥 매치 " + gameName(s.game());
            b = "위쪽 절반에 못 들면 탈락이에요";
        } else {
            a = "메인 매치 " + gameName(s.game());
            b = s.game() == 20 ? "6등까지 안전, 15등부터 탈락이에요" : "위쪽 절반에 들면 안전해요";
        }
        g.setColor(Ui.TEXT);
        Arcade.bold(g, a, w / 2, y, TC);
        g.setColor(Ui.SUB);
        g.drawString(b, w / 2, y + lineH + 2, TC);
        if (s.playing && resume != null) {
            g.setColor(Ui.ACCENT);
            g.drawString("하던 판을 5 로 이어서 해요", w / 2, y + 2 * lineH + 6, TC);
        } else {
            g.drawString("난이도 " + LEVELS[level] + " (4 6 으로 바꿔요)", w / 2, y + 2 * lineH + 6, TC);
        }
        if (s.outs > 0) {
            g.setColor(Ui.SUB);
            g.drawString("이번 시즌에 탈락 " + s.outs + "번", w / 2, y + 3 * lineH + 10, TC);
        }
    }

    /**
     * 열 고개's card: the ten passes, each with its game and the kind it stands for, today's lit and the ones behind
     * it ticked, and under them what is played next and how often a pass was played again.
     */
    private void paintPasses(Graphics g, int w, int h) {
        Season s = season;
        int y = header(g, w, "생존 모드", s.day > 0 ? "다시 " + s.outs + "번" : null) + 4, rh = lineH + 3;
        for (int d = 1; d <= Season.PASS.length; d++, y += rh + 3) {
            boolean today = d == s.day, done = s.day > 0 && d < s.day;
            if (today) Ui.block(g, 4, y, w - 8, rh, Ui.ACCENT, Ui.ACCENT_LIP);
            else if (!done) Ui.pill(g, 4, y, w - 8, rh, Ui.CARD);
            int ink = today ? Ui.INK : done ? Ui.FAINT : Ui.TEXT, dim = today ? Ui.INK : done ? Ui.FAINT : Ui.SUB, kind = 1;
            for (int i = 0; i < games.length; i++) if (games[i].id() == Season.PASS[d - 1]) kind = games[i].kind();
            g.setColor(done ? Ui.GOOD : dim);
            g.drawString(d + "고개", 11, y + 1, TL);
            g.setColor(ink);
            if (today) Arcade.bold(g, gameName(Season.PASS[d - 1]), 52, y + 1, TL);
            else g.drawString(gameName(Season.PASS[d - 1]), 52, y + 1, TL);
            g.setColor(dim);
            g.drawString(Game.KINDS[kind - 1], w - 10, y + 1, TR);
        }
        y += 2;
        String a, b;
        if (s.day == 0) {
            a = "열 고개를 차례로 넘어요";
            b = s.best > 0 ? "가장 적게 다시 한 기록 " + (s.best - 1) + "번" : "고개마다 한 판, 위쪽 절반이면 넘어요";
        } else {
            int seats = 2;
            for (int i = 0; i < games.length; i++) if (games[i].id() == s.game()) seats = games[i].seats();
            a = s.day + "고개 " + gameName(s.game());
            b = seats == 2 ? "이기면 넘어요. 비기면 다시 해요" : seats + "명 가운데 " + seats / 2 + "등 안에 들면 넘어요";
        }
        g.setColor(Ui.TEXT);
        Arcade.bold(g, a, w / 2, y, TC);
        g.setColor(Ui.SUB);
        g.drawString(b, w / 2, y + lineH + 2, TC);
        if (s.playing && resume != null) {
            g.setColor(Ui.ACCENT);
            g.drawString("하던 판을 5 로 이어서 해요", w / 2, y + 2 * lineH + 5, TC);
        } else {
            g.drawString("난이도 " + LEVELS[level] + " (4 6 으로 바꿔요)", w / 2, y + 2 * lineH + 5, TC);
        }
    }

    /** The title card: a cup under falling paper in the kinds' colours, and how the season went. */
    private void paintEnding(Graphics g, int w, int h) {
        int cx = w / 2, cy = h / 2 - 50;
        animate(250);
        for (int i = 0; i < 24; i++) { // paper: each piece has its own column and pace, and falls only with movement on
            int fall = motion == 0 ? (int) (System.currentTimeMillis() / 40 % 100000) * (1 + i % 3) : 0;
            g.setColor(Ui.KIND[i % Ui.KIND.length]);
            g.fillRect((i * 53 + 11) % w, (i * 37 + fall) % (h - 8), 4 + i % 3, 4);
        }
        g.setColor(Ui.RAISED);
        g.fillArc(cx - 52, cy - 52, 104, 104, 0, 360);
        g.setColor(Ui.ACCENT_LIP);
        g.fillRect(cx - 4, cy + 4, 8, 16);
        g.fillRoundRect(cx - 18, cy + 18, 36, 8, 6, 6);
        g.fillRoundRect(cx - 34, cy - 26, 20, 22, 12, 12); // the handles: two rings behind the bowl
        g.fillRoundRect(cx + 14, cy - 26, 20, 22, 12, 12);
        g.setColor(Ui.RAISED);
        g.fillRoundRect(cx - 30, cy - 22, 9, 14, 8, 8);
        g.fillRoundRect(cx + 21, cy - 22, 9, 14, 8, 8);
        g.setColor(Ui.ACCENT);
        g.fillRoundRect(cx - 22, cy - 30, 44, 36, 16, 16);
        g.setColor(Ui.PAPER);
        g.fillRect(cx - 12, cy - 22, 4, 14);
        Ui.pill(g, cx - 86, cy + 60, 172, 4 * lineH + 28, Ui.BG); // the words stand clear of the paper
        g.setColor(Ui.ACCENT);
        boolean passes = season.plan == Season.PASSES;
        Arcade.large(g, passes ? "다 넘었어요!" : "우승이에요!", cx, cy + 66, TC);
        g.setColor(Ui.TEXT);
        g.drawString(passes ? "열 고개를 모두 넘었어요" : "일곱 날을 모두 버텼어요", cx, cy + 72 + lineH, TC);
        g.setColor(Ui.SUB);
        if (passes) {
            g.drawString(season.outs == 0 ? "한 번도 다시 하지 않았어요" : "다시 " + season.outs + "번", cx, cy + 76 + 2 * lineH, TC);
            g.drawString("가장 적게 다시 한 기록 " + Math.max(0, season.best - 1) + "번", cx, cy + 80 + 3 * lineH, TC);
            return;
        }
        g.drawString(season.outs == 0 ? "한 번도 탈락하지 않았어요" : "탈락 " + season.outs + "번을 딛고 올라왔어요", cx, cy + 76 + 2 * lineH, TC);
        g.drawString("지금까지 우승 " + season.crowns + "번", cx, cy + 80 + 3 * lineH, TC);
    }

    // ---- one record, named after the collection ----
    // [0] the layout's version (3) · sound · vibration · motion · logo seen · level · how many games follow,
    // then per game: its id, rounds played (2), firsts (2), best score (4); then the season of seven days
    // (Season.BYTES), which calendar is open (1), the season of 열 고개 (Season.BYTES); then the paused round, if any.
    // Layout 2 is the same without the open calendar and 열 고개, layout 1 without any season: both are still read,
    // and what they hold of the seven days stays.
    // A game is found by its id, so the list may grow or change order between versions.
    // A second record holds what the list keeps (packLists): the first is byte for byte what every jar before wrote, and
    // a jar from before reads it without noticing the second.
    private void load() {
        try {
            RecordStore rs = RecordStore.openRecordStore(NAME, true);
            byte[] b = rs.getNumRecords() > 0 ? rs.getRecord(1) : null;
            byte[] lists = rs.getNumRecords() > 1 ? rs.getRecord(2) : null;
            rs.closeRecordStore();
            unpack(b);
            unpackLists(lists);
        } catch (Exception e) {
            // no storage: defaults, and nothing lasts past closing the game
        }
    }

    /** What the seasons take of a record of each layout. */
    static final int[] SEASON_BYTES = {0, 0, Season.BYTES, 2 * Season.BYTES + 1};

    /** Takes the record's bytes in; anything that is not a record of layout 1, 2 or 3 changes nothing. */
    void unpack(byte[] b) {
        if (b == null || b.length < 7 || b[0] < 1 || b[0] > 3 || b[6] < 0 || b.length < 7 + 9 * b[6] + SEASON_BYTES[b[0]]) return;
        sound.enabled = b[1] != 0;
        vibrate = b[2] != 0;
        if (b[3] >= 0 && b[3] < 3) motion = b[3];
        seen = b[4] != 0;
        if (b[5] >= 0 && b[5] < 3) level = b[5];
        int at = 7;
        for (int k = 0; k < b[6]; k++, at += 9) {
            for (int i = 0; i < games.length; i++) {
                if (games[i].id() != b[at]) continue;
                plays[i] = (b[at + 1] & 0xFF) << 8 | b[at + 2] & 0xFF;
                wins[i] = (b[at + 3] & 0xFF) << 8 | b[at + 4] & 0xFF;
                best[i] = Arcade.getInt(b, at + 5);
            }
        }
        if (b[0] >= 2) {
            plans[Season.WEEK].get(b, at);
            at += Season.BYTES;
        }
        if (b[0] == 3) {
            season = plans[b[at] == Season.PASSES ? Season.PASSES : Season.WEEK];
            plans[Season.PASSES].get(b, at + 1);
            at += Season.BYTES + 1;
        }
        if (b.length > at) {
            resume = new byte[b.length - at];
            System.arraycopy(b, at, resume, 0, resume.length);
        }
        if (resume == null) plans[Season.WEEK].playing = plans[Season.PASSES].playing = false; // a match is only in play while its round is kept
        if (plans[Season.WEEK].playing && plans[Season.PASSES].playing) plans[1 - season.plan].playing = false; // one kept round: one calendar's
    }

    /** The record's bytes. */
    byte[] pack() {
        int n = games.length;
        byte[] b = new byte[7 + 9 * n + SEASON_BYTES[3] + (resume == null ? 0 : resume.length)];
        b[0] = 3;
        b[1] = (byte) (sound.enabled ? 1 : 0);
        b[2] = (byte) (vibrate ? 1 : 0);
        b[3] = (byte) motion;
        b[4] = (byte) (seen ? 1 : 0);
        b[5] = (byte) level;
        b[6] = (byte) n;
        int at = 7;
        for (int i = 0; i < n; i++, at += 9) {
            b[at] = (byte) games[i].id();
            b[at + 1] = (byte) (plays[i] >> 8);
            b[at + 2] = (byte) plays[i];
            b[at + 3] = (byte) (wins[i] >> 8);
            b[at + 4] = (byte) wins[i];
            Arcade.putInt(b, at + 5, best[i]);
        }
        plans[Season.WEEK].put(b, at);
        b[at + Season.BYTES] = (byte) season.plan;
        plans[Season.PASSES].put(b, at + Season.BYTES + 1);
        if (resume != null) System.arraycopy(resume, 0, b, at + SEASON_BYTES[3], resume.length);
        return b;
    }

    /** The second record: [0] its layout (1) · how many games are starred, their ids · how many were played last, their ids, the latest first. */
    byte[] packLists() {
        byte[] b = new byte[3 + games.length + RECENTS];
        int at = 2;
        b[0] = 1;
        for (int i = 0; i < games.length; i++) if (fav[i]) b[at++] = (byte) games[i].id();
        b[1] = (byte) (at - 2);
        int count = at++;
        for (int i = 0; i < RECENTS; i++) if (recent[i] != 0) b[at++] = (byte) recent[i];
        b[count] = (byte) (at - count - 1);
        byte[] fit = new byte[at];
        System.arraycopy(b, 0, fit, 0, at);
        return fit;
    }

    /** Takes the second record's bytes in; anything that is not one changes nothing. An id no game has (a game from a later jar) is passed over. */
    void unpackLists(byte[] b) {
        if (b == null || b.length < 3 || b[0] != 1 || b[1] < 0 || b.length < 3 + b[1] || b[2 + b[1]] < 0 || b.length < 3 + b[1] + b[2 + b[1]]) return;
        for (int i = 0; i < games.length; i++) {
            fav[i] = false;
            for (int k = 0; k < b[1]; k++) fav[i] |= games[i].id() == b[2 + k];
        }
        recent = new int[RECENTS];
        for (int k = 0, n = 0; k < b[2 + b[1]] && n < RECENTS; k++) {
            int id = b[3 + b[1] + k];
            for (int i = 0; i < games.length; i++) if (games[i].id() == id) recent[n++] = id;
        }
    }

    private void save() {
        byte[] b = pack(), lists = packLists();
        try {
            RecordStore rs = RecordStore.openRecordStore(NAME, true);
            if (rs.getNumRecords() > 0) rs.setRecord(1, b, 0, b.length);
            else rs.addRecord(b, 0, b.length);
            if (rs.getNumRecords() > 1) rs.setRecord(2, lists, 0, lists.length);
            else rs.addRecord(lists, 0, lists.length);
            rs.closeRecordStore();
        } catch (Exception e) {
            // keep playing without saving
        }
    }
}
