/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * The shell around the collection's games: maker logo, title, main menu, the game list, the
 * level card, the round (header with a time bar, the game's board, soft-key labels), the pause
 * menu, the result card, records, settings, help and credits. It behaves like the one-game
 * frame it sits beside (arcade-common/src/Arcade.java: same keys, same pause-and-continue,
 * same settings, same look) but that frame is one game with one score and one clock, so this
 * is its own canvas and only borrows Arcade's colours and drawing helpers and Sound. Nothing
 * in arcade-common changed for it.
 *
 * 이어하기 keeps no board: a round is its seed and the keys it got, each stamped with the tick
 * it arrived on, and coming back plays them into a fresh game (replay()). Game.java says what
 * a game must keep to for that to hold. The keys are kept with the jar's MIDlet-Version, and a
 * round kept by another version is dropped: its keys would play into different rules.
 *
 * 생존 모드 is a calendar over the same rounds (Season.java): its card names the day's game,
 * the round is started and kept like any other, and the result card hands the person's place
 * to the calendar instead of offering the round again.
 */

import java.io.ByteArrayOutputStream;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.midlet.MIDlet;
import javax.microedition.rms.RecordStore;

final class Hub extends Canvas implements Runnable {
    static final int LOGO = 0, TITLE = 1, MENU = 2, GAMES = 3, LEVEL = 4, PLAY = 5, PAUSE = 6, OVER = 7, SETTINGS = 8, HELP = 9,
        PAGE = 10, SCORES = 11, CREDITS = 12, ASK = 13, LOADING = 14, SEASON = 15, ENDING = 16;
    static final String NAME = "두뇌 서바이벌";
    static final int WHITE = Arcade.WHITE, SURFACE = Arcade.SURFACE, SURFACE2 = Arcade.SURFACE2, TEXT = Arcade.TEXT, SUB = Arcade.SUB,
        ACCENT = Arcade.ACCENT;
    static final int TL = Game.TL, TC = Game.TC, TR = Game.TR;

    /** Main menu entries; 이어하기 is only listed while a paused round is kept. */
    static final int FREE = 0, RESUME = 1, SURVIVE = 2, BEST = 3, SETUP = 4, HOWTO = 5, ABOUT = 6, EXIT = 7, HOME = 8;
    static final String[] MAIN = {"자유 대전", "이어하기", "생존 모드", "기록", "설정", "게임 방법", "제작자 정보", "나가기"};
    static final int[] PAUSED = {RESUME, HOWTO, SETUP, HOME, EXIT};
    static final String[] PAUSED_LABELS = {"계속하기", "게임 방법", "설정", "목록으로", "게임 나가기"};
    static final int[] ICON_BG = {0xCBE8C9, 0xCFE0F7, 0xF6D0C4, 0xF6E2A0, 0xE4DDF5, 0xF3D29B, 0xD4ECEE, 0xEDE0C8, 0xEDE0C8};
    static final String[] LEVELS = {"쉬움", "보통", "어려움"};
    static final String[] LEVEL_NOTES = {"봇이 느긋하게 둬요", "봇이 제법 따져요", "봇이 꼼꼼하게 따져요"};
    static final String[] MOTIONS = {"켬", "줄임", "끔"};
    static final String[] MOTION_NOTES = {"움직임을 다 보여 줘요", "짧게 보여 줘요", "움직임 없이 바로 바뀌어요"};
    static final String[][] HELP_HUB = {
        {"모음 안내", "두뇌 게임을 골라서 해요", "자유 대전에서 게임을 고르고", "난이도를 정하면 시작해요", "", "봇은 동물 친구들이에요", "난이도가 높을수록", "봇이 더 꼼꼼해져요"},
        {"키", "2 4 6 8 로 움직여요", "5 로 골라요", "", "오른쪽 키와 CLR 은 메뉴예요", "왼쪽 키는 화면 아래에", "적힌 일을 해요", "", "메뉴를 열면 시간이 멈추고", "그 판은 이어하기로 남아요"},
        {"생존 모드", "일곱 날을 버티는 모드예요", "날마다 메인 매치를 해요", "순위가 낮으면 감옥 매치로 가고", "거기서도 밀리면 탈락이에요", "탈락하면 그날부터 다시 해요", "",
            "마지막 날은 결승이에요", "세 게임을 차례로 해서", "두 번 먼저 이기면 우승이에요"},
    };
    /** The result card's last line after a match of the season, by what Season.result() answered. */
    static final String[] OUTCOMES = {"살아남았어요", "감옥 매치로 가요", "탈락이에요", "결승에서 이겼어요", "결승에서 졌어요", "비겼어요", "우승이에요!"};
    static final int ASK_EXIT = 0, ASK_HOME = 1;
    static final int LOGO_FIRST = 9, LOGO_AGAIN = 3;
    /** A bot job gets this much of a loop turn; the rest is for painting and keys. */
    static final int THINK_MS = 50;

    final Sound sound = new Sound();
    final int lineH = Font.getDefaultFont().getHeight();
    final Game[] games = Games.all();
    final MIDlet midlet;
    Display display;

    volatile boolean running = true;
    int state = LOGO, from = MENU;
    int menu, row, page, topic, ask, askBack, logoLeft, frame;
    int[] items = new int[0];
    String toast;
    long toastUntil;

    // One record: see save().
    boolean vibrate = true, seen;
    int motion, level = Game.NORMAL;
    final int[] plays = new int[games.length], wins = new int[games.length], best = new int[games.length];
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
    final Season season = new Season();
    /** What the round that just ended did to the season (Season.SAFE ..), or -1 after a round of 자유 대전. */
    int outcome = -1;

    Hub(MIDlet midlet) {
        this.midlet = midlet;
        setFullScreenMode(true);
        for (int i = 0; i < games.length; i++) games[i].hub = this;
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
        game = games[pick];
        this.seed = seed;
        ticks = npend = worstTurn = worstThink = worstPaint = 0;
        log = new ByteArrayOutputStream();
        replaying = false;
        resume = null;
        season.playing = match;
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
        if (r != null && r.length >= 18 && (r.length - 18) % 6 == 0 && Arcade.getInt(r, 2) == version())
            for (int i = 0; i < games.length; i++) if (games[i].id() == r[0]) at = i;
        if (at < 0 || r[1] < 0 || r[1] > 2 || season.playing && r[0] != season.game()) {
            dropResume();
            return;
        }
        pick = at;
        level = r[1];
        game = games[pick];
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
        season.playing = false;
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
            state = GAMES;
            row = pick;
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
                else Thread.sleep(rest);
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

    private String[] helpPages(int t) {
        String[][] h = t == 0 ? HELP_HUB : games[t - 1].help();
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
            case GAMES:
                if (upDown) {
                    row = (row + (action == UP ? games.length - 1 : 1)) % games.length;
                    sound.play(Sound.MOVE);
                } else if (fire) {
                    pick = row;
                    row = level;
                    state = LEVEL;
                } else if (back) {
                    toMenu(FREE);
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
                    row = pick;
                    state = GAMES;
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
                        row = pick;
                        state = GAMES;
                    }
                } else if (back) {
                    state = askBack;
                }
                break;
            case OVER:
                // A short lock so the key that ended the round does not also start the next one.
                if (System.currentTimeMillis() - overAt < 800) break;
                if (outcome >= 0) { // a match of the season: on to the calendar, there is no playing it again
                    if (outcome == Season.CHAMPION) state = ENDING;
                    else if (fire) state = SEASON;
                    else if (back) toMenu(SURVIVE);
                } else if (fire) {
                    start(System.currentTimeMillis());
                } else if (back) {
                    row = pick;
                    state = GAMES;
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
                if (upDown) {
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

    // ---- painting ----
    protected void paint(Graphics g) {
        long began = System.currentTimeMillis();
        int w = getWidth(), h = getHeight(), bar = lineH + 10;
        g.setColor(SURFACE);
        g.fillRect(0, 0, w, h);
        String left, right;
        synchronized (this) {
            int st = state == ASK ? askBack : state;
            paintScreen(g, st, w, h - bar);
            if (state == ASK) {
                if (ask == ASK_EXIT) ask(g, w, h - bar, "나가시겠어요?", null);
                else ask(g, w, h - bar, season.playing ? "일정표로 갈까요?" : "목록으로 갈까요?", "이 판은 이어하기로 남아요");
            }
            String[] s = softLabels();
            left = s[0];
            right = s[1];
        }
        if (left != null || right != null) {
            g.setColor(WHITE);
            g.fillRect(0, h - bar, w, bar);
            g.setColor(SURFACE2);
            g.drawLine(0, h - bar, w, h - bar);
            g.setColor(TEXT);
            if (left != null) Arcade.bold(g, left, 10, h - bar + 5, TL);
            if (right != null) Arcade.bold(g, right, w - 11, h - bar + 5, TR);
        }
        if (toast != null && System.currentTimeMillis() < toastUntil) {
            int tw = Font.getDefaultFont().stringWidth(toast) + 20;
            g.setColor(TEXT);
            g.fillRoundRect((w - tw) / 2, h - bar - lineH - 22, tw, lineH + 10, 12, 12);
            g.setColor(WHITE);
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
            g.setColor(TEXT);
            Arcade.large(g, NAME, w / 2, 12, TC);
            String[] labels = new String[items.length];
            for (int i = 0; i < items.length; i++) labels[i] = MAIN[items[i]];
            list(g, w, 22 + lineH, labels, items, state == MENU || state == ASK ? menu : -1);
        } else if (st == GAMES || st == LEVEL) {
            paintGames(g, w, h);
            if (st == LEVEL) paintLevel(g, w, h);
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
            g.setColor(TEXT);
            Arcade.bold(g, "이어하는 중이에요", w / 2, top + 80, TC);
            g.setColor(SURFACE2);
            g.fillRoundRect(40, top + 110, w - 80, 7, 7, 7);
            g.setColor(ACCENT);
            g.fillRoundRect(40, top + 110, Math.max(7, (int) ((long) (w - 80) * ticks / Math.max(1, rticks))), 7, 7, 7);
        } else {
            paintPlay(g, w, h, st == PAUSE);
            if (st == PAUSE) paintPause(g, w, h);
            if (st == OVER) paintOver(g, w, h);
        }
    }

    /** The maker's mark, as on every otterpebble game: three pebbles settle into a cairn, then the name. */
    private void paintLogo(Graphics g, int w, int h) {
        g.setColor(WHITE);
        g.fillRect(0, 0, w, h);
        int shown = (seen ? LOGO_AGAIN : LOGO_FIRST) - logoLeft;
        int cx = w / 2, base = h / 2 + 4, y = base;
        int[] pw = {64, 46, 30}, ph = {26, 20, 15}, col = {0x9AA5B4, 0xB9C2CE, 0xD5DBE3};
        for (int i = 0; i < 3; i++) {
            y -= ph[i] - 3;
            if (seen || shown > i) {
                g.setColor(col[i]);
                g.fillArc(cx - pw[i] / 2, y, pw[i], ph[i], 0, 360);
            }
        }
        if (seen || shown > 3) {
            g.setColor(TEXT);
            Arcade.bold(g, "otterpebble", cx, base + 34, TC);
        }
    }

    /** The title: the first four games' marks on tiles that bob in turn, the name under them. */
    private void paintTitle(Graphics g, int w, int h) {
        int cx = w / 2, cy = h / 2 - 50;
        for (int i = 0; i < 4 && i < games.length; i++) {
            int x = cx - 50 + (i % 2) * 52, y = cy - 50 + (i / 2) * 52 - (motion == 0 && (frame / 2) % 4 == i ? 4 : 0);
            g.setColor(ICON_BG[i]);
            g.fillRoundRect(x, y, 48, 48, 16, 16);
            games[i].icon(g, x + 24, y + 24);
        }
        g.setColor(TEXT);
        Arcade.large(g, NAME, cx, cy + 70, TC);
        g.setColor(SUB);
        g.drawString("머리로 겨루는 게임 모음", cx, cy + 76 + lineH, TC);
        if ((frame / 3) % 2 == 0) {
            g.setColor(TEXT);
            Arcade.bold(g, "아무 키나 누르세요", cx, h - lineH - 12, TC);
        }
    }

    private int header(Graphics g, int w, String title, String side) {
        int bar = lineH + 12;
        g.setColor(WHITE);
        g.fillRect(0, 0, w, bar);
        g.setColor(SURFACE2);
        g.drawLine(0, bar, w, bar);
        g.setColor(TEXT);
        Arcade.bold(g, title, w / 2, 6, TC);
        if (side != null) {
            g.setColor(SUB);
            g.drawString(side, w - 10, 6, TR);
        }
        return bar;
    }

    /** A vertical list with icons; the chosen row is taller and dark. */
    private void list(Graphics g, int w, int y, String[] labels, int[] icons, int sel) {
        int rh = lineH + 10;
        for (int i = 0; i < labels.length; i++) {
            int x = 22, rw = w - 44, bh = i == sel ? rh + 6 : rh;
            if (i == sel) {
                g.setColor(TEXT);
                g.fillRoundRect(x - 4, y, rw + 8, bh, 20, 20);
            } else {
                Arcade.card(g, x, y, rw, bh, 16);
            }
            int ic = x + 8 + (bh - 4) / 2, cy = y + bh / 2;
            icon(g, icons[i], ic, cy, bh - 6);
            g.setColor(i == sel ? WHITE : TEXT);
            if (i == sel) Arcade.bold(g, labels[i], ic + bh / 2 + 10, y + (bh - lineH) / 2, TL);
            else g.drawString(labels[i], ic + bh / 2 + 10, y + (bh - lineH) / 2, TL);
            if (icons[i] == SURVIVE && season.day > 0) { // a season under way: which day it stands on
                g.setColor(i == sel ? 0xC9CED6 : SUB);
                g.drawString(season.day + "일째", x + rw - 10, y + (bh - lineH) / 2, TR);
            } else if (i == sel) {
                g.setColor(WHITE);
                Arcade.play(g, x + rw - 12, cy, 5);
            }
            y += bh + 4;
        }
    }

    /** A menu icon: a pastel disc of diameter {@code d} with a dark glyph on it. */
    private void icon(Graphics g, int id, int cx, int cy, int d) {
        g.setColor(ICON_BG[id]);
        g.fillArc(cx - d / 2, cy - d / 2, d, d, 0, 360);
        g.setColor(TEXT);
        int r = d / 4;
        if (id == FREE) {
            Arcade.play(g, cx - r / 2, cy, r);
        } else if (id == RESUME) {
            g.fillRect(cx - r, cy - r, 2, 2 * r + 1);
            Arcade.play(g, cx - r + 3, cy, r);
        } else if (id == SURVIVE) { // a podium
            g.fillRect(cx - r - 1, cy, r, r);
            g.fillRect(cx - 1, cy - r, r, 2 * r);
            g.fillRect(cx + r - 1, cy + 2, r, r - 2);
        } else if (id == BEST) { // a cup
            g.fillRoundRect(cx - r, cy - r, 2 * r + 1, r + 3, 4, 4);
            g.fillRect(cx - 1, cy, 3, r);
            g.fillRect(cx - r + 1, cy + r - 1, 2 * r - 1, 2);
        } else if (id == SETUP) { // a gear
            g.fillRect(cx - 1, cy - r - 2, 3, 2 * r + 5);
            g.fillRect(cx - r - 2, cy - 1, 2 * r + 5, 3);
            g.fillArc(cx - r, cy - r, 2 * r + 1, 2 * r + 1, 0, 360);
            g.setColor(ICON_BG[id]);
            g.fillArc(cx - r / 2, cy - r / 2, r + 1, r + 1, 0, 360);
        } else if (id == HOWTO) {
            Arcade.bold(g, "?", cx, cy - lineH / 2, TC);
        } else if (id == ABOUT) {
            g.fillRect(cx - 1, cy - r - 1, 3, 3);
            g.fillRect(cx - 1, cy - r + 3, 3, 2 * r - 2);
        } else if (id == EXIT) { // a door with an arrow leaving it
            g.drawRect(cx - r, cy - r, r + 1, 2 * r);
            g.fillRect(cx - r + r / 2, cy - 1, r + r / 2 + 1, 2);
            Arcade.play(g, cx + r - 1, cy, 3);
        } else { // HOME: a roof over a box
            for (int i = 0; i <= r; i++) g.drawLine(cx - i, cy - r + i - 1, cx + i, cy - r + i - 1);
            g.fillRect(cx - r + 2, cy, 2 * r - 3, r);
        }
    }

    /** The game list: mark, name, how many play. It scrolls once there are more games than fit. */
    private void paintGames(Graphics g, int w, int h) {
        int y = header(g, w, "자유 대전", games.length + "가지") + 8, rh = lineH + 16;
        int fit = Math.max(1, (h - y) / (rh + 4)), sel = state == GAMES ? row : pick;
        int first = Math.max(0, Math.min(sel - fit / 2, games.length - fit));
        for (int i = first; i < games.length && i < first + fit; i++) {
            if (i == sel) {
                g.setColor(TEXT);
                g.fillRoundRect(10, y - 2, w - 20, rh + 4, 18, 18);
            }
            Arcade.card(g, 12, y, w - 24, rh, 16);
            g.setColor(ICON_BG[i % 8]);
            g.fillRoundRect(18, y + 3, rh - 6, rh - 6, 10, 10);
            games[i].icon(g, 18 + (rh - 6) / 2, y + rh / 2);
            g.setColor(TEXT);
            Arcade.bold(g, games[i].name(), 26 + rh, y + 8, TL);
            g.setColor(SUB);
            g.drawString(games[i].seats() + "명", w - 22, y + 8, TR);
            y += rh + 4;
        }
    }

    private void paintLevel(Graphics g, int w, int h) {
        int ch = 4 * lineH + 60, y = (h - ch) / 2;
        g.setColor(TEXT);
        g.fillRoundRect(10, y - 2, w - 20, ch + 4, 22, 22);
        g.setColor(WHITE);
        g.fillRoundRect(12, y, w - 24, ch, 20, 20);
        g.setColor(TEXT);
        Arcade.bold(g, games[pick].name(), w / 2, y + 12, TC);
        for (int i = 0; i < 3; i++) {
            int bx = w / 2 - 101 + i * 68, by = y + lineH + 24;
            if (i == row) {
                g.setColor(TEXT);
                g.fillRoundRect(bx - 2, by - 2, 70, lineH + 20, 18, 18);
                g.setColor(WHITE);
                Arcade.bold(g, LEVELS[i], bx + 33, by + 7, TC);
            } else {
                g.setColor(SURFACE2);
                g.fillRoundRect(bx, by, 66, lineH + 16, 16, 16);
                g.setColor(TEXT);
                g.drawString(LEVELS[i], bx + 33, by + 7, TC);
            }
        }
        g.setColor(SUB);
        g.drawString(LEVEL_NOTES[row], w / 2, y + 2 * lineH + 48, TC);
        g.drawString("4 6 고르고 5 로 시작해요", w / 2, y + 3 * lineH + 52, TC);
    }

    private void paintSettings(Graphics g, int w, int h) {
        int y = header(g, w, "설정", null) + 16;
        String[] names = {"소리", "진동", "움직임"};
        String[] values = {sound.enabled ? "켬" : "끔", vibrate ? "켬" : "끔", MOTIONS[motion]};
        int rh = lineH + 16;
        for (int i = 0; i < 3; i++) {
            int ry = y + i * (rh + 8);
            if (i == row) {
                g.setColor(TEXT);
                g.fillRoundRect(14, ry - 2, w - 28, rh + 4, 16, 16);
            }
            Arcade.card(g, 16, ry, w - 32, rh, 14);
            g.setColor(TEXT);
            g.drawString(names[i], 30, ry + 8, TL);
            g.setColor(values[i].equals("켬") ? ACCENT : SUB);
            Arcade.bold(g, values[i], w - 30, ry + 8, TR);
        }
        g.setColor(SUB);
        if (row == 2) g.drawString(MOTION_NOTES[motion], w / 2, y + 3 * (rh + 8) + 6, TC);
        g.drawString("2 8 로 고르고 5 로 바꿔요", w / 2, h - lineH - 8, TC);
    }

    private void paintTopics(Graphics g, int w, int h) {
        int y = header(g, w, "게임 방법", null) + 8, rh = lineH + 8, n = games.length + 1;
        int fit = Math.max(1, (h - y) / (rh + 3)), first = Math.max(0, Math.min(topic - fit / 2, n - fit));
        for (int i = first; i < n && i < first + fit; i++) {
            if (i == topic) {
                g.setColor(TEXT);
                g.fillRoundRect(16, y, w - 32, rh, 16, 16);
            } else {
                Arcade.card(g, 18, y, w - 36, rh, 14);
            }
            String t = i == 0 ? HELP_HUB[0][0] : games[i - 1].name();
            g.setColor(i == topic ? WHITE : TEXT);
            if (i == topic) Arcade.bold(g, t, 34, y + 4, TL);
            else g.drawString(t, 34, y + 4, TL);
            y += rh + 3;
        }
    }

    private void paintHelpPage(Graphics g, int w, int h) {
        String[][] pages = topic == 0 ? HELP_HUB : games[topic - 1].help();
        int n = pages.length, y = header(g, w, pages[page][0], (page + 1) + "/" + n) + 10;
        int bottom = h - lineH - 14;
        if (topic > 0) {
            int art = games[topic - 1].helpArt(g, page, w / 2, y);
            if (art > 0) y += art + 8;
        }
        g.setColor(SUB);
        for (int i = 1; i < pages[page].length; i++) g.drawString(pages[page][i], w / 2, y + (i - 1) * (lineH + 2), TC);
        for (int i = 0; i < n; i++) {
            g.setColor(i == page ? TEXT : 0xC9CED6);
            g.fillArc(w / 2 - n * 6 + i * 12 + 2, bottom, 7, 7, 0, 360);
        }
        g.setColor(SUB);
        g.drawString("4 6 넘기고 CLR 목차로", w / 2, h - lineH - 4, TC);
    }

    /** Per game: rounds played, firsts, and the best score in the game's own words. */
    private void paintScores(Graphics g, int w, int h) {
        int y = header(g, w, "기록", null) + 8, rh = 2 * lineH + 12;
        int fit = Math.max(1, (h - y) / (rh + 4)), first = Math.max(0, Math.min(row - fit / 2, games.length - fit));
        for (int i = first; i < games.length && i < first + fit; i++) {
            Arcade.card(g, 12, y, w - 24, rh, 16);
            g.setColor(TEXT);
            Arcade.bold(g, games[i].name(), 24, y + 5, TL);
            g.setColor(SUB);
            if (plays[i] == 0) {
                g.drawString("아직 안 해 봤어요", 24, y + lineH + 7, TL);
            } else {
                g.drawString(plays[i] + "판 가운데 1등 " + wins[i] + "번", 24, y + lineH + 7, TL);
                g.setColor(ACCENT);
                g.drawString(games[i].scoreText(best[i]), w - 24, y + 5, TR);
            }
            y += rh + 4;
        }
    }

    private void paintCredits(Graphics g, int w, int h) {
        int y = header(g, w, "제작자 정보", null) + 14;
        String version = midlet == null ? null : midlet.getAppProperty("MIDlet-Version");
        String[][] rows = {{"게임", NAME}, {"버전", version == null ? "?" : version}, {"만든 곳", "otterpebble"}, {"라이선스", "MIT"}};
        int rh = lineH + 8;
        Arcade.card(g, 16, y, w - 32, rows.length * rh + 8, 16);
        for (int i = 0; i < rows.length; i++) {
            int ry = y + 6 + i * rh;
            g.setColor(SUB);
            g.drawString(rows[i][0], 30, ry + 4, TL);
            g.setColor(TEXT);
            Arcade.bold(g, rows[i][1], w - 31, ry + 4, TR);
        }
        y += rows.length * rh + 22;
        g.setColor(SUB);
        g.drawString("그림, 소리, 글꼴을 빌려 오지 않고", w / 2, y, TC);
        g.drawString("모두 새로 만들었어요", w / 2, y + lineH + 2, TC);
        g.setColor(ACCENT);
        g.drawString("featurephone.otterpebble.com", w / 2, y + 2 * lineH + 14, TC);
    }

    /** The round: name, round count and the time bar on top, the game's board under it. */
    private void paintPlay(Graphics g, int w, int h, boolean hidden) {
        int bar = lineH + 8, top = bar + 10;
        if (!hidden) {
            long t0 = System.currentTimeMillis();
            game.paint(g, top, w, h);
            worstPaint = Math.max(worstPaint, (int) (System.currentTimeMillis() - t0));
        }
        g.setColor(WHITE);
        g.fillRect(0, 0, w, top);
        g.setColor(TEXT);
        Arcade.bold(g, game.name(), 8, 4, TL);
        String r = game.round();
        if (r != null) {
            g.setColor(SUB);
            g.drawString(r, w - 8, 4, TR);
        }
        if (game.busy && state == PLAY) {
            // 생각 중, with one to three dots walking
            g.setColor(ACCENT);
            g.drawString("생각 중", w / 2 + 14, 4, TL);
            int tw = Font.getDefaultFont().stringWidth("생각 중");
            for (int i = 0; i <= frame % 3; i++) g.fillRect(w / 2 + 18 + tw + i * 5, 4 + lineH - 5, 2, 2);
        }
        g.setColor(SURFACE2);
        g.fillRoundRect(8, bar, w - 16, 7, 7, 7);
        if (game.full > 0 && game.time > 0) {
            int fill = (int) ((long) (w - 16) * game.time / game.full);
            boolean blink = game.time * 10 < game.full && state == PLAY && (frame / 2) % 2 == 1;
            if (!blink) {
                g.setColor(game.time * 5 < game.full ? 0xE8685A : game.time * 2 < game.full ? 0xF2B84B : 0x4CC38A);
                g.fillRoundRect(8, bar, Math.max(fill, 7), 7, 7, 7);
            }
        }
    }

    private void paintPause(Graphics g, int w, int h) {
        int top = 2 * lineH + 20;
        g.setColor(SURFACE2);
        g.fillRoundRect(8, top, w - 16, h - top - 6, 18, 18);
        g.setColor(TEXT);
        Arcade.bold(g, "잠깐 쉬어요", w / 2, top + 12, TC);
        g.setColor(SUB);
        g.drawString("시간이 멈췄어요", w / 2, top + lineH + 16, TC);
        list(g, w, top + 2 * lineH + 30, PAUSED_LABELS, PAUSED, state == PAUSE ? menu : -1);
    }

    private void ask(Graphics g, int w, int h, String question, String note) {
        int cw = w - 40, ch = (note == null ? 3 : 4) * lineH + 40, x = 20, y = (h - ch) / 2;
        g.setColor(TEXT);
        g.fillRoundRect(x - 2, y - 2, cw + 4, ch + 4, 22, 22);
        g.setColor(WHITE);
        g.fillRoundRect(x, y, cw, ch, 20, 20);
        g.setColor(TEXT);
        Arcade.bold(g, question, w / 2, y + 14, TC);
        if (note != null) {
            g.setColor(SUB);
            g.drawString(note, w / 2, y + lineH + 20, TC);
        }
        int by = y + ch - lineH - 18;
        g.setColor(TEXT);
        g.fillRoundRect(w / 2 - 94, by - 4, 88, lineH + 8, 16, 16);
        g.setColor(WHITE);
        g.drawString("5 예", w / 2 - 50, by, TC);
        g.setColor(SURFACE2);
        g.fillRoundRect(w / 2 + 6, by - 4, 88, lineH + 8, 16, 16);
        g.setColor(TEXT);
        g.drawString("CLR 아니오", w / 2 + 50, by, TC);
    }

    /** The result card: every seat in finishing order, the person's row marked. A table of more than ten is in two columns. */
    private void paintOver(Graphics g, int w, int h) {
        int n = game.seats(), cols = n > 10 ? 2 : 1, rows = (n + cols - 1) / cols, rh = lineH + (cols > 1 ? 3 : 5);
        int cw = w - (cols > 1 ? 12 : 28), ch = rows * rh + 3 * lineH + 44, x = (w - cw) / 2, y = Math.max(4, (h - ch) / 2);
        g.setColor(TEXT);
        g.fillRoundRect(x - 2, y - 2, cw + 4, ch + 4, 22, 22);
        g.setColor(WHITE);
        g.fillRoundRect(x, y, cw, ch, 20, 20);
        int mine = game.place(0), firsts = 0;
        for (int s = 0; s < n; s++) if (game.place(s) == 1) firsts++;
        g.setColor(mine == 1 ? ACCENT : TEXT);
        String verdict = mine > 1 ? (n == 2 ? "졌어요" : mine + "등이에요") : firsts == 1 ? "1등이에요!" : n == 2 ? "비겼어요" : "공동 1등이에요";
        Arcade.bold(g, verdict, w / 2, y + 10, TC);
        int ry = y + lineH + 20, k = 0;
        for (int p = 1; p <= n; p++) {
            for (int s = 0; s < n; s++) {
                if (game.place(s) != p) continue;
                // one column: place, face, name, the seat's line. Two columns: the same, tighter and without 등.
                int colW = (cw - 12) / cols, cx = x + 6 + (k / rows) * colW, cy = ry + (k % rows) * rh;
                k++;
                if (s == 0) {
                    g.setColor(SURFACE2);
                    g.fillRoundRect(cx, cy - 2, colW, rh, 10, 10);
                }
                g.setColor(p == 1 ? ACCENT : SUB);
                g.drawString(cols > 1 ? "" + p : p + "등", cx + (cols > 1 ? 3 : 8), cy, TL);
                Game.face(g, s, cx + (cols > 1 ? 24 : 52), cy + lineH / 2, cols > 1 ? 6 : 7);
                g.setColor(TEXT);
                if (s == 0) Arcade.bold(g, game.seat(s), cx + (cols > 1 ? 33 : 66), cy, TL);
                else g.drawString(game.seat(s), cx + (cols > 1 ? 33 : 66), cy, TL);
                g.setColor(SUB);
                g.drawString(game.note(s), cx + colW - (cols > 1 ? 2 : 8), cy, TR);
            }
        }
        ry += rows * rh;
        if (outcome >= 0) {
            g.setColor(outcome == Season.OUT || outcome == Season.LOST ? Game.BAD : ACCENT);
            Arcade.bold(g, OUTCOMES[outcome], w / 2, ry + 6, TC);
        } else {
            g.setColor(newBest ? ACCENT : SUB);
            g.drawString(newBest ? "새 기록 " + game.scoreText(best[pick]) : "내 기록 " + game.scoreText(best[pick]), w / 2, ry + 6, TC);
        }
        int bw = Math.min(cw, w - 28) / 2 - 14, bx = w / 2;
        g.setColor(SURFACE2);
        g.fillRoundRect(bx - 4 - bw, ry + lineH + 12, bw, lineH + 8, 16, 16);
        g.fillRoundRect(bx + 4, ry + lineH + 12, bw, lineH + 8, 16, 16);
        g.setColor(TEXT);
        g.drawString(outcome >= 0 ? "5 다음" : "5 다시하기", bx - 4 - bw / 2, ry + lineH + 16, TC);
        g.drawString(outcome >= 0 ? "CLR 그만" : "CLR 목록", bx + 4 + bw / 2, ry + lineH + 16, TC);
    }

    private String gameName(int id) {
        for (int i = 0; i < games.length; i++) if (games[i].id() == id) return games[i].name();
        return "?";
    }

    /**
     * The season's card: the seven days (main match, and the jail match beside it), today
     * marked, and under them what is played next. With no season under way the same calendar
     * and how to begin one.
     */
    private void paintSeason(Graphics g, int w, int h) {
        Season s = season;
        int y = header(g, w, "생존 모드", s.day > 0 ? "남은 " + Season.LEFT[s.day - 1] + "명" : null) + 6, rh = lineH + 6;
        for (int d = 1; d <= Season.DAYS; d++, y += rh + 2) {
            boolean today = d == s.day;
            if (today) {
                g.setColor(TEXT);
                g.fillRoundRect(3, y, w - 6, rh, 14, 14);
            } else {
                Arcade.card(g, 5, y, w - 10, rh, 12);
            }
            // the two longest names side by side leave eight pixels: day at 11, main match at 36, jail match ending at w - 10
            g.setColor(today ? WHITE : d < s.day ? 0xC9CED6 : SUB);
            g.drawString(d + "일", 11, y + 3, TL);
            boolean jail = today && s.stage == 1;
            if (d == Season.DAYS) {
                g.setColor(today ? WHITE : TEXT);
                if (today) Arcade.bold(g, "결승", 36, y + 3, TL);
                else g.drawString("결승", 36, y + 3, TL);
                g.setColor(today ? 0xC9CED6 : SUB);
                g.drawString("두 번 먼저 이기기", w - 10, y + 3, TR);
                continue;
            }
            g.setColor(today && !jail ? WHITE : d < s.day ? 0xC9CED6 : today ? 0xC9CED6 : TEXT);
            if (today && !jail) Arcade.bold(g, gameName(Season.MAIN[d - 1]), 36, y + 3, TL);
            else g.drawString(gameName(Season.MAIN[d - 1]), 36, y + 3, TL);
            g.setColor(jail ? WHITE : today || d < s.day ? 0xC9CED6 : SUB);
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
        g.setColor(TEXT);
        Arcade.bold(g, a, w / 2, y, TC);
        g.setColor(SUB);
        g.drawString(b, w / 2, y + lineH + 2, TC);
        if (s.playing && resume != null) {
            g.setColor(ACCENT);
            g.drawString("하던 판을 5 로 이어서 해요", w / 2, y + 2 * lineH + 6, TC);
        } else {
            g.drawString("난이도 " + LEVELS[level] + " (4 6 으로 바꿔요)", w / 2, y + 2 * lineH + 6, TC);
        }
        if (s.outs > 0) {
            g.setColor(SUB);
            g.drawString("이번 시즌에 탈락 " + s.outs + "번", w / 2, y + 3 * lineH + 10, TC);
        }
    }

    /** The title card: a cup, and how the season went. */
    private void paintEnding(Graphics g, int w, int h) {
        int cx = w / 2, cy = h / 2 - 50;
        g.setColor(0xF6E2A0);
        g.fillArc(cx - 52, cy - 52, 104, 104, 0, 360);
        g.setColor(0xE0A84E);
        g.fillRect(cx - 4, cy + 4, 8, 16);
        g.fillRoundRect(cx - 18, cy + 18, 36, 8, 6, 6);
        g.fillRoundRect(cx - 34, cy - 26, 20, 22, 12, 12); // the handles: two rings behind the bowl
        g.fillRoundRect(cx + 14, cy - 26, 20, 22, 12, 12);
        g.setColor(0xF6E2A0);
        g.fillRoundRect(cx - 30, cy - 22, 9, 14, 8, 8);
        g.fillRoundRect(cx + 21, cy - 22, 9, 14, 8, 8);
        g.setColor(0xE0A84E);
        g.fillRoundRect(cx - 22, cy - 30, 44, 36, 16, 16);
        g.setColor(WHITE);
        g.fillRect(cx - 12, cy - 22, 4, 14);
        g.setColor(ACCENT);
        Arcade.bold(g, "우승이에요!", cx, cy + 66, TC);
        g.setColor(TEXT);
        g.drawString("일곱 날을 모두 버텼어요", cx, cy + 72 + lineH, TC);
        g.setColor(SUB);
        g.drawString(season.outs == 0 ? "한 번도 탈락하지 않았어요" : "탈락 " + season.outs + "번을 딛고 올라왔어요", cx, cy + 76 + 2 * lineH, TC);
        g.drawString("지금까지 우승 " + season.crowns + "번", cx, cy + 80 + 3 * lineH, TC);
    }

    // ---- one record, named after the collection ----
    // [0] the layout's version (2) · sound · vibration · motion · logo seen · level · how many games follow,
    // then per game: its id, rounds played (2), firsts (2), best score (4); then the season (Season.BYTES);
    // then the paused round, if any. Layout 1 is the same without the season, and is still read.
    // A game is found by its id, so the list may grow or change order between versions.
    private void load() {
        try {
            RecordStore rs = RecordStore.openRecordStore(NAME, true);
            byte[] b = rs.getNumRecords() > 0 ? rs.getRecord(1) : null;
            rs.closeRecordStore();
            unpack(b);
        } catch (Exception e) {
            // no storage: defaults, and nothing lasts past closing the game
        }
    }

    /** Takes the record's bytes in; anything that is not a record of layout 1 or 2 changes nothing. */
    void unpack(byte[] b) {
        if (b == null || b.length < 7 || b[0] != 1 && b[0] != 2 || b[6] < 0 || b.length < 7 + 9 * b[6] + (b[0] == 2 ? Season.BYTES : 0)) return;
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
        if (b[0] == 2) {
            season.get(b, at);
            at += Season.BYTES;
        }
        if (b.length > at) {
            resume = new byte[b.length - at];
            System.arraycopy(b, at, resume, 0, resume.length);
        }
        if (resume == null) season.playing = false; // a match is only in play while its round is kept
    }

    /** The record's bytes. */
    byte[] pack() {
        int n = games.length;
        byte[] b = new byte[7 + 9 * n + Season.BYTES + (resume == null ? 0 : resume.length)];
        b[0] = 2;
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
        season.put(b, at);
        if (resume != null) System.arraycopy(resume, 0, b, at + Season.BYTES, resume.length);
        return b;
    }

    private void save() {
        byte[] b = pack();
        try {
            RecordStore rs = RecordStore.openRecordStore(NAME, true);
            if (rs.getNumRecords() > 0) rs.setRecord(1, b, 0, b.length);
            else rs.addRecord(b, 0, b.length);
            rs.closeRecordStore();
        } catch (Exception e) {
            // keep playing without saving
        }
    }
}
