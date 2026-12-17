/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../../LICENSE).
 *
 * 열두 이름 외우기 (G38), the person and three bots, each on its own. Twelve cards carry a number, 1 ~ 12, and a
 * name: twelve everyday words drawn from the sixty below. The cards are shown in the order of their numbers
 * (쉬움 60 seconds, 보통 45, 어려움 30), then laid out again shuffled with only the numbers showing. From the
 * left, each seat names the card it has come to by picking one of the twelve names. A right name moves on to the
 * next card; the first wrong one ends that seat's run. Most cards named wins; level, the run that ended sooner.
 *
 * Everybody answers at once, each seat for itself: the strip on top says how many cards each has named and who
 * has stopped. The person has 15 seconds for a card (the header's bar); out of time ends the run like a wrong
 * name. When the person's run ends the card it ended on is named. When all four have ended the board stands for
 * four seconds and the round is over.
 *
 * The bots: when the cards are dealt each bot draws, per card, whether it has it by heart (KNOW by level). It
 * answers a card every BOT_T ticks. A card it knows it names right. A card it does not know it names by drawing
 * among the names it has not used yet, and that draw never looks at whose name is whose: the check swaps the
 * names of two such cards and the bot picks the same.
 *
 * What differs from 세부기획 문서의 G38 절, and why:
 * - A card has 15 seconds: the plan gives no limit for answering, and a round must end.
 * - All four answer at the same time and the order to rank level seats is the tick the run ended, as the plan
 *   says (「같으면 걸린 틱」): a run that stopped early on the same count therefore ranks above a longer one.
 * - A name already used right is dimmed and cannot be picked again: each name belongs to one card.
 */

import javax.microedition.lcdui.Graphics;

final class TwelveNames extends Game {
    static final int P = 4, N = 12, ANSWER_T = 150, REVEAL_T = 40;
    static final int[] SHOW_T = {600, 450, 300};
    /** Per level: the chance in a hundred that a bot has a card by heart, and its ticks per answer [from, to). */
    static final int[] KNOW = {60, 80, 95};
    static final int[][] BOT_T = {{25, 55}, {20, 45}, {15, 40}};
    static final int P_DEAL = 0, P_SHOW = 1, P_ANSWER = 2, P_REVEAL = 3, P_END = 4;
    /** Our own sixty: things of the house, the road and the table. */
    static final String[] WORDS = {
        "사과", "우산", "기차", "연필", "바다", "구름", "시계", "나무", "모자", "신발",
        "가방", "의자", "창문", "달력", "거울", "열쇠", "안경", "수건", "냄비", "접시",
        "주전자", "자전거", "비행기", "호수", "등대", "풍선", "편지", "우표", "지도", "나침반",
        "피아노", "그네", "팽이", "주사위", "양말", "장갑", "목도리", "단추", "가위", "공책",
        "지우개", "칠판", "사다리", "망치", "화분", "촛불", "난로", "부채", "우물", "지붕",
        "굴뚝", "호박", "감자", "옥수수", "수박", "포도", "딸기", "호두", "국수", "만두",
    };

    int phase, wait, elapsed, cur;
    /** Card c (number c + 1) carries WORDS[word[c]]; order[i] is the card laid i-th from the left; slot[j] is the card whose name is the j-th choice. */
    final int[] word = new int[N], order = new int[N], slot = new int[N];
    /** Per seat: cards named, the tick its run ended, the choice it picked last (-1 = none, or out of time), and a bot's next answer tick. */
    final int[] right = new int[P], endAt = new int[P], last = new int[P], nextAt = new int[P];
    final boolean[] ended = new boolean[P];
    /** Per seat: the choices it has used, and (a bot) the cards it has by heart. */
    final boolean[][] gone = new boolean[P][N], known = new boolean[P][N];
    private int step;
    private final int[] pool = new int[WORDS.length];

    int id() {
        return 38;
    }

    int tags() {
        return tags(MEMORY, 0, BUNDLE2);
    }

    String name() {
        return "열두 이름 외우기";
    }

    int seats() {
        return P;
    }

    void icon(Graphics g, int cx, int cy) {
        for (int i = 0; i < 6; i++) {
            g.setColor(i == 4 ? tint() : Ui.SUB);
            g.fillRect(cx - 10 + i % 3 * 7, cy - 8 + i / 3 * 9, 6, 8);
        }
    }

    void begin() {
        phase = P_DEAL;
        wait = elapsed = cur = step = 0;
        for (int s = 0; s < P; s++) {
            right[s] = endAt[s] = nextAt[s] = 0;
            last[s] = -1;
            ended[s] = false;
            for (int i = 0; i < N; i++) gone[s][i] = known[s][i] = false;
        }
        busy = true;
    }

    /** Shuffles 0 ~ n-1 into a (every order as likely as another). */
    private void shuffle(int[] a, int n) {
        for (int i = 0; i < n; i++) a[i] = i;
        for (int i = n - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
    }

    /** The deal, a slice per call: the twelve words, the two shuffles (how the cards are laid, how the names are listed), what each bot has by heart. */
    boolean think() {
        if (step == 0) {
            shuffle(pool, WORDS.length);
            for (int c = 0; c < N; c++) word[c] = pool[c];
        } else if (step == 1) {
            shuffle(order, N);
            shuffle(slot, N);
        } else {
            for (int s = 0; s < P; s++) {
                if (bot[s] < 0) continue;
                for (int c = 0; c < N; c++) known[s][c] = rnd.nextInt(100) < KNOW[bot[s]];
                nextAt[s] = pace(s);
            }
        }
        if (step++ < 2) return false;
        step = 0;
        phase = P_SHOW;
        clock(SHOW_T[level()]);
        return true;
    }

    private int pace(int s) {
        return BOT_T[bot[s]][0] + rnd.nextInt(BOT_T[bot[s]][1] - BOT_T[bot[s]][0]);
    }

    /** The card seat s has come to. */
    int card(int s) {
        return order[Math.min(right[s], N - 1)];
    }

    /** The choice a bot picks for the card it has come to: the card's own if it knows it, else any it has not used, without a look at which is right. */
    int guess(int s) {
        int c = card(s);
        if (known[s][c]) {
            for (int j = 0; j < N; j++) if (slot[j] == c) return j;
        }
        int k = rnd.nextInt(N - right[s]);
        for (int j = 0; j < N; j++) if (!gone[s][j] && k-- == 0) return j;
        return 0;
    }

    /** Seat s names the card it has come to with choice j. */
    void answer(int s, int j) {
        if (phase != P_ANSWER || ended[s] || gone[s][j]) return;
        last[s] = j;
        if (slot[j] != card(s)) {
            stop(s);
            if (s == 0) sound(Sound.BAD);
            return;
        }
        gone[s][j] = true;
        if (s == 0) sound(Sound.GOOD);
        if (++right[s] == N) stop(s);
        else if (bot[s] < 0) clock(ANSWER_T);
    }

    private void stop(int s) {
        ended[s] = true;
        endAt[s] = elapsed;
        if (bot[s] < 0) time = full = 0;
        for (int i = 0; i < P; i++) if (!ended[i]) return;
        phase = P_REVEAL;
        wait = REVEAL_T;
        time = full = 0;
    }

    void key(int code, int act) {
        if (bot[0] >= 0 || phase != P_ANSWER || ended[0]) return;
        if (act == UP || act == DOWN) {
            cur = cur / 6 * 6 + (cur % 6 + (act == UP ? 5 : 1)) % 6;
            sound(Sound.MOVE);
        } else if (act == LEFT || act == RIGHT) {
            cur = (cur + 6) % N;
            sound(Sound.MOVE);
        } else if (act == FIRE) {
            answer(0, cur);
        }
    }

    void tick() {
        if (phase == P_SHOW) {
            if (!timeUp()) return;
            phase = P_ANSWER;
            elapsed = 0;
            for (int s = 0; s < P; s++) if (bot[s] < 0) clock(ANSWER_T);
        } else if (phase == P_ANSWER) {
            elapsed++;
            for (int s = 0; s < P && phase == P_ANSWER; s++) {
                if (ended[s]) continue;
                if (bot[s] < 0) {
                    if (timeUp()) {
                        last[s] = -1;
                        stop(s);
                    }
                } else if (elapsed == nextAt[s]) {
                    answer(s, guess(s));
                    if (!ended[s]) nextAt[s] = elapsed + pace(s);
                }
            }
        } else if (phase == P_REVEAL && --wait == 0) {
            phase = P_END;
            over = true;
        }
    }

    // ---- result ----
    int place(int seat) {
        int p = 1;
        for (int s = 0; s < P; s++) if (right[s] > right[seat] || right[s] == right[seat] && endAt[s] < endAt[seat]) p++;
        return p;
    }

    String note(int seat) {
        return right[seat] + (right[seat] == N ? "개 성공 " : "개 ") + endAt[seat] / 10 + "초";
    }

    int score() {
        return right[0];
    }

    String scoreText(int v) {
        return v + "개";
    }

    // ---- painting ----
    private void paintShow(Graphics g, int top, int w, int bottom) {
        for (int c = 0; c < N; c++) {
            int x = 4 + c % 3 * 78, y = top + 4 + c / 3 * 56;
            Ui.card(g, x, y, 76, 48);
            g.setColor(tint());
            g.drawString("" + (c + 1), x + 6, y + 4, TL);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, WORDS[word[c]], x + 38, y + 24, TC);
        }
        status(g, "번호와 이름을 짝지어 외워요", w, bottom, Ui.SUB);
    }

    void paint(Graphics g, int top, int w, int bottom) {
        g.setColor(Ui.TEXT);
        if (phase == P_DEAL) {
            g.drawString("카드를 고르고 있어요", w / 2, top + 100, TC);
            return;
        }
        if (phase == P_SHOW) {
            paintShow(g, top, w, bottom);
            return;
        }
        boolean me = bot[0] < 0, mine = me && phase == P_ANSWER && !ended[0], open = phase >= P_REVEAL || me && ended[0];
        // the four seats: face, cards named, and whether the run is over
        for (int s = 0; s < P; s++) {
            int x = s * 60;
            Ui.pill(g, x + 1, top, 58, 19, s == 0 ? Ui.RAISED : Ui.CARD);
            face(g, s, x + 9, top + 9, 6);
            g.setColor(right[s] == N ? GOOD : s == 0 ? Ui.TEXT : Ui.SUB);
            g.drawString(right[s] + (ended[s] && right[s] < N ? "개 끝" : "개"), x + 18, top + 3, TL);
        }
        // the cards as they are laid: named ones ticked off, the one the person has come to lit
        int at = right[0], y = top + 24;
        for (int i = 0; i < N; i++) {
            int x = 6 + i * 19;
            boolean now = i == at && at < N, lost = now && ended[0];
            Ui.pill(g, x, y, 18, lineH + 6, i < at ? Ui.GOOD_BG : lost ? Ui.BAD_BG : now ? Ui.ACCENT : Ui.CARD);
            g.setColor(i < at || lost ? Ui.TEXT : now ? Ui.INK : Ui.SUB);
            g.drawString("" + (order[i] + 1), x + 9, y + 3, TC);
        }
        y += lineH + 12;
        int c = card(0);
        String ask;
        int color = Ui.TEXT;
        if (right[0] == N) {
            ask = "열두 장을 다 맞혔어요";
            color = GOOD;
        } else if (!ended[0]) {
            ask = (c + 1) + "번 카드의 이름은?";
        } else {
            String name = WORDS[word[c]];
            ask = (last[0] < 0 ? "시간이 다 됐어요. " : "") + (c + 1) + "번은 " + name + ((name.charAt(name.length() - 1) - 0xAC00) % 28 != 0 ? "이었어요" : "였어요");
            color = BAD;
        }
        g.setColor(color);
        Arcade.bold(g, ask, w / 2, y, TC);
        y += lineH + 8;
        // the twelve names, six to a column: used ones dimmed; once the person's run is over, the right one and the one picked
        for (int j = 0; j < N; j++) {
            int x = 6 + j / 6 * 116, cy = y + j % 6 * 22;
            boolean truth = open && right[0] < N && slot[j] == c, wrong = open && right[0] < N && last[0] == j, lit = mine && j == cur;
            if (lit) Ui.block(g, x, cy, 112, 17, Ui.ACCENT, Ui.ACCENT_LIP);
            else if (truth || wrong) Ui.pill(g, x, cy, 112, 19, truth ? Ui.GOOD_BG : Ui.BAD_BG);
            else if (!gone[0][j]) Ui.pill(g, x, cy, 112, 19, Ui.CARD);
            g.setColor(lit ? Ui.INK : truth || wrong ? Ui.TEXT : gone[0][j] ? Ui.FAINT : Ui.TEXT);
            if (lit) Arcade.bold(g, WORDS[word[slot[j]]], x + 56, cy + 3, TC);
            else g.drawString(WORDS[word[slot[j]]], x + 56, cy + 3, TC);
        }
        String s = mine ? "2 8 4 6 보기  5 고르기" : phase == P_ANSWER ? "친구들이 답하고 있어요" : "모두 끝났어요";
        status(g, s, w, bottom, mine ? Ui.ACCENT : Ui.SUB);
    }

    String[][] help() {
        return new String[][] {
            {"놀이 방법", "카드 열두 장에 번호와", "이름이 하나씩 있어요", "번호 순서대로 보여 줄 때", "번호와 이름을 짝지어 외워요"},
            {"이름 대기", "카드를 섞어서 번호만 보이게 깔아요", "왼쪽 카드부터 차례로", "그 번호의 이름을 골라요", "이름은 열두 개 가운데서 골라요", "맞힌 이름은 다시 못 골라요"},
            {"겨루기", "곰, 토끼, 고양이도 함께 해요", "하나라도 틀리면 거기서 끝나요", "많이 맞힌 쪽이 이기고", "같으면 먼저 끝난 쪽이 이겨요", "열두 장을 다 맞히면 성공이에요"},
            {"키와 시간", "2 8 4 6 으로 이름을 옮기고", "5 로 골라요", "카드 한 장에 15초예요", "외우는 시간은 쉬움 60초", "보통 45초, 어려움 30초예요"},
        };
    }

    int helpArt(Graphics g, int page, int cx, int y) {
        if (page != 0) return 0;
        String[] names = {WORDS[0], WORDS[1], WORDS[2]};
        for (int i = 0; i < 3; i++) {
            int x = cx - 112 + i * 76;
            Ui.card(g, x, y, 72, 40);
            g.setColor(tint());
            g.drawString("" + (i + 1), x + 6, y + 4, TL);
            g.setColor(Ui.TEXT);
            Arcade.bold(g, names[i], x + 36, y + 20, TC);
        }
        return 46;
    }
}
