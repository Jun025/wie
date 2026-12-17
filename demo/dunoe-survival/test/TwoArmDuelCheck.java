/*
 * 양팔 대결 (G54): the rules the plan lists, checked on the game itself, what a seat can and cannot know, and 100
 * seeded rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 * Seats 0 ~ 4 are the person's side (the person is seat 0), seats 5 ~ 9 the other side. An arm is 0 (right) or 1 (left).
 */
import java.util.Random;
import javax.microedition.lcdui.Graphics;

public class TwoArmDuelCheck {
    static int bad;
    static final int P = TwoArmDuel.P, SIDE = TwoArmDuel.SIDE, BLADE = TwoArmDuel.BLADE, TWIN = TwoArmDuel.TWIN, SHIELD = TwoArmDuel.SHIELD, BARE = TwoArmDuel.BARE;
    static final int[] DRAWS = {0, 99, 137, 250, 333, 399, 512, 650, 777, 999};
    static final int[] CODES = {'5', '2', '4', '6', '8', '*', '5'}, ACTS = {Game.FIRE, Game.UP, Game.LEFT, Game.RIGHT, Game.DOWN, 0, Game.FIRE};

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** Seat 0 at level me (-1 = the person), the rest of its side at ours, the other side at theirs. */
    static TwoArmDuel game(long seed, int me, int ours, int theirs) {
        TwoArmDuel g = new TwoArmDuel();
        int[] b = new int[P];
        for (int i = 0; i < P; i++) b[i] = i == 0 ? me : i < SIDE ? ours : theirs;
        g.start(seed, b);
        return g;
    }

    /**
     * A round with the person at seat 0 and these arms (per seat: right, left), these two for 대장, nothing said yet,
     * and the turn with the first seat of the given side: the person's choices are up, or seat 5 is about to speak.
     */
    static TwoArmDuel at(int[][] arms, int cap0, int cap1, int side) {
        TwoArmDuel g = game(7, -1, Game.NORMAL, Game.NORMAL);
        PlayCheck.key(g, '5', Game.FIRE);
        PlayCheck.key(g, '5', Game.FIRE); // two picked: the weapons are dealt
        for (int s = 0; s < P; s++) for (int a = 0; a < 2; a++) g.arm[s][a] = arms[s][a];
        g.captain[0] = cap0;
        g.captain[1] = cap1;
        g.turns = 0;
        turn(g, side);
        return g;
    }

    /** The turn is the first seat's of the given side (whoever spoke before). */
    static void turn(TwoArmDuel g, int side) {
        g.busy = false;
        g.side = side;
        g.next[0] = 0;
        g.next[1] = SIDE;
        g.startTurn();
        g.busy = false; // a bot's turn: the check says its word for it
    }

    static void ticks(TwoArmDuel g, int n) {
        for (int i = 0; i < n; i++) PlayCheck.turn(g);
    }

    /** Arms that make everybody's word easy to set: every seat a 칼 on the right and a 방패 on the left, unless given. */
    static int[][] arms(int[]... given) {
        int[][] a = new int[P][];
        for (int s = 0; s < P; s++) a[s] = new int[] {BLADE, SHIELD};
        for (int i = 0; i < given.length; i++) a[given[i][0]] = new int[] {given[i][1], given[i][2]};
        return a;
    }

    /** Everything a painting of the game puts on screen, as text (the seat strip's lines made anew from the arms as they are now). */
    static String painted(TwoArmDuel g) {
        g.strip();
        Graphics gr = new Graphics();
        g.paint(gr, 30, 240, 298);
        StringBuffer s = new StringBuffer();
        for (int[] f : gr.fills) for (int v : f) s.append(v).append(',');
        for (Object[] t : gr.texts) s.append(t[0]).append('@').append(((int[]) t[1])[0]).append(',').append(((int[]) t[1])[1]).append('#').append(t[2]).append(' ');
        return s.toString();
    }

    /** What bot c would do in this position on a row of draws: its turn, its block, its doubt. */
    static String minds(TwoArmDuel g, int c) {
        StringBuffer s = new StringBuffer();
        for (int i = 0; i < DRAWS.length; i++) {
            int r = DRAWS[i];
            s.append(g.plans(c, r, r * 7 % 1000)).append(' ').append(g.guards(c, r)).append(' ');
            if (g.target >= 0 && g.phase < TwoArmDuel.P_REVEAL) s.append(g.doubts(c, r) ? 'd' : '-').append(g.likely(c, g.blocking ? g.target : g.actor, g.blocking ? g.bArm : g.aArm, g.blocking ? SHIELD : g.aWeapon)).append(' ');
        }
        return s.toString();
    }

    /**
     * Changes only what seat v cannot know: the unopened arms of all other seats go round within their side, and a
     * side's 대장 moves to another seat still in (v's own being it or not stays). Returns how many arms changed.
     */
    static int scramble(TwoArmDuel g, int v, Random x) {
        int moved = 0;
        for (int sd = 0; sd < 2; sd++) {
            int n = 0;
            int[] at = new int[2 * SIDE], val = new int[2 * SIDE];
            for (int s = sd * SIDE; s < sd * SIDE + SIDE; s++) {
                for (int a = 0; a < 2; a++) {
                    if (s == v || g.open[s][a]) continue;
                    at[n] = s * 2 + a;
                    val[n++] = g.arm[s][a];
                }
            }
            for (int i = n - 1; i > 0; i--) {
                int j = x.nextInt(i + 1), t = val[i];
                val[i] = val[j];
                val[j] = t;
            }
            for (int i = 0; i < n; i++) {
                if (g.arm[at[i] / 2][at[i] % 2] != val[i]) moved++;
                g.arm[at[i] / 2][at[i] % 2] = val[i];
            }
            if (g.captain[sd] == v) continue;
            int k = 0;
            for (int s = sd * SIDE; s < sd * SIDE + SIDE; s++) if (s != v && !g.gone[s] && x.nextInt(++k) == 0) g.captain[sd] = s;
        }
        return moved;
    }

    static int sum(int[] v) {
        int n = 0;
        for (int i = 0; i < v.length; i++) n += v[i];
        return n;
    }

    /** Per side the weapons on its ten arms, as "4 1 3 2 / 4 1 3 2", and whether each 대장 sits on its own side. */
    static String counted(TwoArmDuel g) {
        String s = "";
        for (int sd = 0; sd < 2; sd++) {
            int[] n = new int[4];
            for (int i = sd * SIDE; i < sd * SIDE + SIDE; i++) for (int a = 0; a < 2; a++) n[g.arm[i][a]]++;
            s += (sd > 0 ? " / " : "") + n[0] + " " + n[1] + " " + n[2] + " " + n[3] + (g.captain[sd] / SIDE == sd ? "" : " 대장이 남의 편");
        }
        return s;
    }

    static int words, lies, doubts, right;

    /** 100 rounds, the person's side at level a against the other side at level b: the line the build prints. */
    static String series(int a, int b) {
        int win = 0, lose = 0, turns = 0, full = 0;
        words = lies = doubts = right = 0;
        for (int seed = 1; seed <= 100; seed++) {
            TwoArmDuel g = game(seed, a, a, b);
            int before = g.phase;
            for (int t = 0; !g.over; t++) {
                if (t > 100000) {
                    ok(false, "    판이 끝나지 않는다 (시드 " + seed + ")");
                    break;
                }
                if (g.phase != before) {
                    if (g.phase == TwoArmDuel.P_SAID || g.phase == TwoArmDuel.P_BSAID) {
                        words++;
                        if (g.phase == TwoArmDuel.P_SAID ? g.arm[g.actor][g.aArm] != g.aWeapon : g.arm[g.target][g.bArm] != SHIELD) lies++;
                    } else if (g.phase == TwoArmDuel.P_OPENED) {
                        doubts++;
                        if (g.lied) right++;
                    }
                }
                before = g.phase;
                PlayCheck.turn(g);
            }
            if (g.winner == 0) win++;
            else if (g.winner == 1) lose++;
            turns += g.turns;
            if (!g.gone[g.captain[0]] && !g.gone[g.captain[1]]) full++;
        }
        return Hub.LEVELS[a] + " 편 대 " + Hub.LEVELS[b] + " 편 100판: " + win + "승 " + lose + "패 " + (100 - win - lose) + "무, 한 판에 평균 " + turns / 100 + "." + turns % 100 / 10
            + "차례, 말 " + words + "번 가운데 거짓말 " + lies + "번, 의심 " + doubts + "번 (맞은 것 " + right + "번), 예순 차례를 채운 판 " + full;
    }

    public static void main(String[] args) {
        // ---- (5) the weapons of a side ----
        boolean sums = true;
        for (int seed = 1; seed <= 100; seed++) sums &= counted(game(seed, Game.EASY, Game.EASY, Game.EASY)).equals("4 1 3 2 / 4 1 3 2");
        TwoArmDuel g = game(3, -1, Game.NORMAL, Game.NORMAL);
        PlayCheck.key(g, '8', Game.DOWN);
        PlayCheck.key(g, '5', Game.FIRE); // 쌍칼 on the right arm: none is left, the cursor goes on to 방패
        boolean one = g.phase == TwoArmDuel.P_PICK && g.picked == TWIN && g.left[TWIN] == 0 && g.cur == SHIELD;
        PlayCheck.key(g, '5', Game.FIRE);
        ok(sums && one && g.arm[0][0] == TWIN && g.arm[0][1] == SHIELD && counted(g).equals("4 1 3 2 / 4 1 3 2") && g.phase != TwoArmDuel.P_PICK,
            "(5) 편 무기 합계: 시드 100개 모두 편마다 칼 4 쌍칼 1 방패 3 맨손 2 이고 대장은 제 편에 한 명이다. 내가 쌍칼(오른팔)과 방패(왼팔)를 먼저 고르면 그 둘이 내 팔에 붙고 나머지 여덟 장을 친구 넷이 나눈다: " + counted(g));
        g = game(3, -1, Game.NORMAL, Game.NORMAL);
        PlayCheck.key(g, '5', Game.FIRE);
        ticks(g, TwoArmDuel.PICK_T - 1);
        boolean waits = g.phase == TwoArmDuel.P_PICK;
        ticks(g, 1);
        TwoArmDuel h = game(4, -1, Game.NORMAL, Game.NORMAL);
        ticks(h, TwoArmDuel.PICK_T);
        ok(waits && g.phase != TwoArmDuel.P_PICK && g.arm[0][0] == BLADE && counted(g).equals("4 1 3 2 / 4 1 3 2") && h.phase != TwoArmDuel.P_PICK && counted(h).equals("4 1 3 2 / 4 1 3 2"),
            "    고르는 시간 20초: 한 장만 고르고 199틱까지는 기다리고 200틱째에 나머지 한 장이 남은 아홉 장에서 뽑힌다. 아무것도 안 고르면 두 장 다 뽑힌다 (합계는 그대로)");

        // ---- (1) a doubt, both ways, of a strike and of a block ----
        g = at(arms(new int[] {0, BARE, SHIELD}), 1, 6, 0);
        boolean choices = g.phase == TwoArmDuel.P_TURN && g.actor == 0 && g.nopts == 4;
        PlayCheck.key(g, '5', Game.FIRE); // no 칼 on either arm: the first word offered is 오른팔 칼, a lie
        boolean said = g.phase == TwoArmDuel.P_SAID && g.target == 5 && g.aArm == 0 && g.aWeapon == BLADE && g.claimed[0][0] == BLADE;
        g.doubt(5);
        boolean lie = g.lied && g.loser == 0 && g.gone[0] && !g.gone[5] && g.open[0][0] && !g.open[0][1] && g.table.isOut(0);
        ticks(g, TwoArmDuel.SHOW_T);
        ok(choices && said && lie && g.turns == 2 && g.side == 1 && g.winner < 0,
            "(1) 의심, 말이 거짓일 때: 맨손인 오른팔을 칼이라고 한 나를 5번 자리가 의심하자 그 팔이 열리고 말한 내가 빠진다 (의심한 자리는 남고, 치기는 없던 일이 되고 차례가 넘어간다)");
        g = at(arms(), 1, 6, 0);
        PlayCheck.key(g, '5', Game.FIRE); // 오른팔 칼, true
        g.doubt(7);
        boolean truth = !g.lied && g.loser == 7 && g.gone[7] && !g.gone[0] && g.open[0][0];
        ticks(g, TwoArmDuel.SHOW_T);
        ok(truth && g.phase == TwoArmDuel.P_BLOCK && g.target == 5 && g.turns == 1,
            "(1) 의심, 말이 참일 때: 칼인 오른팔을 칼이라고 한 나를 7번 자리가 의심하자 의심한 7번이 빠지고, 치기는 그대로 맞은 5번에게 간다");
        g = at(arms(new int[] {5, BLADE, BARE}), 1, 6, 1);
        g.strike(5, 0, 0, BLADE);
        g.stands();
        boolean mine = g.phase == TwoArmDuel.P_BLOCK && g.nopts == 3 && g.opts[g.ocur] == 2; // the cursor is on my 방패, the left arm
        PlayCheck.key(g, '5', Game.FIRE);
        g.doubt(5);
        boolean kept = !g.lied && g.gone[5] && !g.gone[0] && g.open[0][1];
        ticks(g, TwoArmDuel.SHOW_T);
        boolean worn = g.phase == TwoArmDuel.P_HIT && g.hits[0][1] == 1;
        g = at(arms(new int[] {0, BLADE, BARE}, new int[] {5, BLADE, BARE}), 1, 6, 1);
        g.strike(5, 0, 0, BLADE);
        g.stands();
        boolean none = g.opts[g.ocur] == 0; // no 방패 of mine: the cursor is on 막지 않아요
        PlayCheck.key(g, '2', Game.UP); // the left arm, a 맨손, said to be a 방패
        PlayCheck.key(g, '5', Game.FIRE);
        boolean feint = g.phase == TwoArmDuel.P_BSAID && g.bArm == 1 && g.claimed[0][1] == SHIELD;
        g.doubt(5);
        ok(mine && kept && worn && none && feint && g.lied && g.gone[0] && !g.gone[5] && g.hits[0][1] == 0,
            "(1) 막는 말도 의심한다: 방패인 왼팔로 막는다는 나를 친 자리가 의심하면 의심한 쪽이 빠지고 방패는 한 번 맞는다. 맨손인 왼팔을 방패라고 했다가 의심받으면 내가 빠진다");
        g = at(arms(new int[] {5, BLADE, BARE}), 1, 6, 1);
        g.strike(5, 0, 0, BLADE);
        ticks(g, TwoArmDuel.SAY_T);
        boolean asked = g.phase == TwoArmDuel.P_ASK && g.full == TwoArmDuel.ASK_T;
        PlayCheck.key(g, '5', Game.FIRE);
        boolean wrong = g.doubter == 0 && g.gone[0] && !g.lied;
        g = at(arms(new int[] {5, BARE, BARE}), 1, 6, 1);
        g.strike(5, 0, 0, BLADE);
        ticks(g, TwoArmDuel.SAY_T);
        PlayCheck.key(g, '5', Game.FIRE);
        boolean caught = g.doubter == 0 && g.gone[5] && g.lied;
        ticks(g, TwoArmDuel.SHOW_T);
        ok(asked && wrong && caught && g.turns == 2 && g.side == 0,
            "    의심 창: 상대의 말이 뜨고 1.5초 뒤에 나에게 먼저 묻고(5초), 5 를 누르면 그 팔이 열린다. 참말이면 내가 빠지고, 거짓말이면 말한 자리가 빠지고 차례가 우리 편으로 온다");

        // ---- (2) a 방패 is used up by three strikes ----
        g = at(arms(new int[] {0, BARE, SHIELD}), 1, 6, 1);
        String took = "";
        for (int k = 0; k < 3; k++) {
            if (k > 0) turn(g, 1);
            g.strike(5, 0, 0, BLADE);
            g.stands();
            PlayCheck.key(g, '5', Game.FIRE);
            g.stands();
            took += " " + g.hits[0][1] + (g.gone[0] ? "(빠짐)" : "");
        }
        boolean three = took.equals(" 1 2 3") && !g.canSay(0, 1) && g.truthGuard(0) < 0 && g.table.said(0).equals("? ?3");
        turn(g, 1);
        g.strike(5, 0, 0, BLADE);
        g.stands();
        boolean spent = g.nopts == 2 && g.opts[0] == 1 && g.opts[g.ocur] == 0; // the worn arm is not offered: the right arm (a lie) or nothing
        PlayCheck.key(g, '5', Game.FIRE);
        ok(three && spent && g.gone[0] && g.phase == TwoArmDuel.P_HIT,
            "(2) 방패 세 번: 왼팔 방패로 칼을 세 번 막으면 맞은 횟수가" + took + " 이 되고 자리 띠에 「? ?3」이 뜬다. 네 번째에는 그 팔을 말할 수 없어서(고를 것은 오른팔 또는 막지 않기) 막지 못하고 빠진다");

        // ---- (3) a 쌍칼 strikes twice ----
        g = at(arms(new int[] {0, BARE, SHIELD}, new int[] {5, TWIN, BARE}), 1, 6, 1);
        g.strike(5, 0, 0, TWIN);
        g.stands();
        PlayCheck.key(g, '5', Game.FIRE);
        g.stands();
        boolean two = g.hits[0][1] == 2 && !g.gone[0];
        turn(g, 1);
        g.strike(5, 0, 0, TWIN);
        g.stands();
        PlayCheck.key(g, '5', Game.FIRE);
        g.stands();
        boolean last = g.hits[0][1] == 3 && !g.gone[0];
        turn(g, 1);
        g.strike(5, 0, 0, TWIN);
        g.stands();
        boolean bare = g.opts[g.ocur] == 0;
        PlayCheck.key(g, '5', Game.FIRE);
        ok(two && last && bare && g.gone[0],
            "(3) 쌍칼 두 번: 쌍칼 한 번에 방패가 두 번 맞는다(0 에서 2). 한 번 남은 방패는 쌍칼을 막고 다 닳는다(2 에서 3). 그다음 쌍칼은 막을 방패가 없어 빠진다");

        // ---- (4) the 대장 leaves: the round is over at once ----
        g = at(arms(new int[] {5, BARE, BARE}), 1, 5, 0);
        g.gone[3] = true;
        PlayCheck.key(g, '5', Game.FIRE);
        g.stands();
        g.busy = false;
        g.guard(5, -1);
        boolean atOnce = g.winner == 0 && g.gone[5] && !g.over && g.turns == 1;
        ticks(g, TwoArmDuel.SHOW_T);
        boolean shown = g.phase == TwoArmDuel.P_REVEAL && g.turns == 1 && g.open[9][0] && g.open[9][1];
        ticks(g, TwoArmDuel.END_T);
        ok(atOnce && shown && g.over && g.place(0) == 1 && g.place(1) == 1 && g.place(3) == 5 && g.place(5) == 6 && g.place(9) == 6 && g.score() == 5 && g.note(5).equals("대장, 빠짐"),
            "(4) 대장이 빠지면 바로 끝: 상대 대장(5번)이 못 막고 빠지자 다음 차례 없이 숨긴 팔이 모두 열리고 판이 끝난다. 순위는 이긴 편의 남은 넷이 1등, 빠진 하나가 5등, 진 편 다섯이 6등");
        g = at(arms(new int[] {5, BARE, BARE}), 1, 6, 0);
        PlayCheck.key(g, '5', Game.FIRE);
        g.stands();
        g.busy = false;
        g.guard(5, -1);
        ticks(g, TwoArmDuel.SHOW_T);
        boolean goesOn = g.winner < 0 && g.gone[5] && g.turns == 2 && g.side == 1 && g.actor == 6;
        g = at(arms(), 0, 6, 1);
        g.strike(5, 0, 0, BLADE);
        ticks(g, TwoArmDuel.SAY_T);
        PlayCheck.key(g, '5', Game.FIRE); // the person, its side's 대장, doubts a true word
        ticks(g, TwoArmDuel.SHOW_T + TwoArmDuel.END_T);
        ok(goesOn && g.over && g.winner == 1 && g.place(0) == 6 && g.place(5) == 1 && g.score() == 0,
            "    대장이 아닌 자리가 빠지면 판이 이어진다(다음 차례는 그 편의 다음 자리). 대장인 내가 참말을 의심했다가 빠지면 그 자리에서 우리 편이 진다");

        // ---- sixty turns, the clocks, an open arm ----
        g = at(arms(), 1, 6, 0);
        g.gone[7] = true;
        g.turns = TwoArmDuel.LIMIT - 1;
        turn(g, 0);
        boolean sixty = g.turns == TwoArmDuel.LIMIT && g.winner < 0;
        PlayCheck.key(g, '*', 0);
        ticks(g, TwoArmDuel.PASS_T);
        boolean more = g.winner == 0 && g.phase == TwoArmDuel.P_REVEAL;
        g = at(arms(), 1, 6, 0);
        g.turns = TwoArmDuel.LIMIT;
        turn(g, 0);
        ticks(g, TwoArmDuel.END_T);
        ok(sixty && more && g.winner == 2 && g.over && g.place(0) == 1 && g.place(5) == 1,
            "    예순 차례: 예순 번째 차례까지는 두고, 그 뒤에는 더 많이 남은 편이 이긴다(다섯 대 넷). 남은 수가 같으면 비기고 남은 자리가 모두 1등이다");
        g = at(arms(), 1, 6, 0);
        ticks(g, TwoArmDuel.TURN_T - 1);
        boolean mineStill = g.phase == TwoArmDuel.P_TURN && g.passes[0] == 0;
        ticks(g, 1);
        boolean passed = g.phase == TwoArmDuel.P_PASS && g.passes[0] == 1 && g.spoke[0] == 0;
        g = at(arms(new int[] {5, BLADE, BARE}), 1, 6, 1);
        g.strike(5, 0, 0, BLADE);
        g.stands();
        ticks(g, TwoArmDuel.BLOCK_T);
        boolean real = g.phase == TwoArmDuel.P_BSAID && g.bArm == 1;
        g = at(arms(new int[] {0, BLADE, BARE}, new int[] {5, BLADE, BARE}), 1, 6, 1);
        g.strike(5, 0, 0, BLADE);
        g.stands();
        ticks(g, TwoArmDuel.BLOCK_T);
        ok(mineStill && passed && real && g.gone[0] && g.bArm < 0,
            "    시간 초과: 내 차례 20초가 지나면 차례를 넘긴다. 막는 시간 10초가 지나면 방패인 팔을 말하고, 방패가 없으면 막지 못하고 빠진다");
        g = at(arms(), 1, 6, 0);
        PlayCheck.key(g, '5', Game.FIRE);
        g.doubt(7); // my right arm is open now: a 칼
        ticks(g, TwoArmDuel.SHOW_T);
        turn(g, 0);
        boolean only = g.nopts == 3 && g.opts[0] == 0 && g.opts[1] == 2 && g.opts[2] == 3; // the open arm only as a 칼, the other either way
        PlayCheck.key(g, '5', Game.FIRE);
        ticks(g, TwoArmDuel.SAY_T);
        ok(only && g.phase == TwoArmDuel.P_BLOCK && g.doubter < 0 && g.likely(5, 0, 0, BLADE) == 1000 && g.likely(5, 0, 0, TWIN) == 0,
            "    열린 팔은 그 무기로만 말할 수 있고(오른팔은 칼만, 왼팔은 칼이나 쌍칼) 의심 없이 바로 맞은 자리의 차례가 된다");

        // ---- the bots' counting, their doubts and their three levels ----
        g = at(arms(), 1, 6, 0);
        g.strike(0, 5, 0, BLADE);
        int blade = g.likely(5, 0, 0, BLADE), twin = g.likely(5, 0, 0, TWIN), shield = g.likely(5, 0, 1, SHIELD), own = g.likely(1, 0, 1, SHIELD);
        g.open[2][1] = true; // a 방패 of that side is open
        int fewer = g.likely(5, 0, 1, SHIELD);
        g.claimed[0][0] = SHIELD; // the seat's other arm was called a 방패 already
        int second = g.likely(5, 0, 1, SHIELD);
        g.claimed[3][0] = TWIN; // another seat of that side called an arm the one 쌍칼 already
        int once = g.likely(5, 0, 1, TWIN);
        g.bot[5] = Game.HARD;
        int twice = g.likely(5, 0, 1, TWIN);
        ok(blade == 833 && twin == 714 && shield == 620 && own == 554 && fewer == 505 && second == 169 && once == 743 && twice == 445,
            "    참일 확률 셈(천분율 " + blade + " " + twin + " " + shield + " " + own + " " + fewer + " " + second + " " + once + " " + twice + "): 열린 팔이 없으면 칼이라는 말 833(두 팔 중 칼이 있을 확률 667, 없는 자리가 그래도 말하는 것 400), 쌍칼 714, 방패 620. "
                + "같은 편 자리는 제 팔을 빼고 554. 그 편의 방패 하나가 열리면 505, 그 자리의 다른 팔이 이미 방패라고 했으면 169. 어려움은 다른 자리가 쌍칼이라고 한 뒤의 쌍칼을 743 이 아니라 445 로 본다");
        g = at(arms(), 1, 6, 0);
        g.strike(0, 5, 0, BLADE);
        g.stands();
        g.busy = false;
        g.guard(5, 1); // 5번 자리가 왼팔 방패로 막는다고 한다: 우리 편(1번이 대장)이 의심할 수 있다
        String doubt = "";
        boolean steady = true;
        for (int step = 0; step < 4; step++) {
            if (step == 1) g.claimed[5][0] = SHIELD; // its right arm was called a 방패 before
            if (step == 2) {
                g.claimed[5][0] = -1;
                g.open[7][1] = g.open[8][1] = true; // two of the three 방패 are open elsewhere
            }
            if (step == 3) g.open[9][1] = true; // all three are
            for (int lvl = 1; lvl < 3; lvl++) {
                g.bot[2] = g.bot[1] = lvl;
                for (int r = 1; r < 1000; r++) steady &= g.doubts(2, r) == g.doubts(2, 0) && g.doubts(1, r) == g.doubts(1, 0);
                doubt += (g.doubts(2, 0) ? "의" : "-") + (g.doubts(1, 0) ? "의" : "-");
            }
            doubt += " ";
        }
        g.bot[2] = Game.EASY;
        int whim = 0, free = 0, easyFree = 0;
        for (int r = 0; r < 1000; r++) if (g.doubts(2, r)) whim++;
        g = at(arms(), 1, 6, 0);
        g.strike(0, 5, 0, BLADE);
        g.hits[5][0] = g.hits[5][1] = TwoArmDuel.WORN; // the struck seat has no arm left to say
        for (int r = 0; r < 1000; r++) if (g.doubts(5, r)) free++;
        g.bot[5] = Game.EASY;
        for (int r = 0; r < 1000; r++) if (g.doubts(5, r)) easyFree++;
        ok(steady && doubt.equals("---- 의-의- --의- 의의의의 ") && whim == 500 && free == 1000 && easyFree == 500,
            "    의심 3단계(보통 자리, 보통 대장, 어려움 자리, 어려움 대장 순): 처음 듣는 방패는 아무도 의심하지 않고, 같은 자리의 둘째 방패는 대장이 아닌 자리가 의심하고, 방패 둘이 딴 데서 열린 뒤의 방패는 어려움만, "
                + "셋이 다 열린 뒤에는 대장도 의심한다: " + doubt + "— 쉬움은 까닭 없이 가끔 의심하고(천 번에 15번, 틀림없는 거짓말은 500번), 말할 팔이 없는 채로 맞은 자리는 잃을 것이 없어 의심한다(1000번, 쉬움 500번)");
        g = at(arms(new int[] {6, BARE, BARE}, new int[] {7, BARE, SHIELD}), 1, 7, 1);
        int[] bluffs = new int[3], decoy = new int[3], capBluffs = new int[3], gives = new int[3], capGives = new int[3];
        for (int lvl = 0; lvl < 3; lvl++) {
            g.bot[5] = g.bot[6] = g.bot[7] = lvl;
            for (int r = 0; r < 1000; r++) {
                if (g.plans(6, r, r) >= 0) bluffs[lvl]++; // no 칼, not the 대장
                if (g.plans(7, r, r) >= 0) capBluffs[lvl]++; // no 칼, the 대장
                if (g.plans(5, r, r) < 0) decoy[lvl]++; // a 칼, not the 대장
                if (g.guards(6, r) < 0) gives[lvl]++; // no 방패, not the 대장
            }
            g.captain[1] = 6;
            for (int r = 0; r < 1000; r++) if (g.guards(6, r) < 0) capGives[lvl]++;
            g.captain[1] = 7;
        }
        boolean quiet = true, weak = true;
        g.passes[2] = 2;
        g.spoke[2] = 1;
        for (int r = 0; r < 1000; r++) quiet &= g.plans(5, 250, r) == 2;
        g.hits[3][1] = 1;
        for (int r = 0; r < 1000; r++) weak &= g.plans(5, 250, r) == 3;
        ok(bluffs[0] == 100 && bluffs[1] == 400 && bluffs[2] == 700 && capBluffs[0] == 100 && capBluffs[1] == 0 && capBluffs[2] == 0 && decoy[0] == 0 && decoy[1] == 0 && decoy[2] == 200
            && gives[0] == 700 && gives[1] == 150 && gives[2] == 0 && capGives[0] + capGives[1] + capGives[2] == 0 && quiet && weak,
            "    봇 3단계(천 번 가운데): 칼이 없는데 칼이라고 하는 것은 쉬움 100 보통 400 어려움 700 번이고 보통과 어려움의 대장은 0번. 방패가 없을 때 막기를 포기하는 것은 700 150 0 번이고 대장은 0번. "
                + "어려움만 칼이 있어도 200번은 차례를 넘기고(미끼), 방패가 가장 많이 닳은 자리를, 닳은 자리가 없으면 차례를 가장 많이 넘긴 자리를 친다");

        // ---- what a seat can and cannot know ----
        Random x = new Random(54);
        int points = 0, sameMind = 0, moved = 0, ownSeen = 0, screens = 0, sameScreen = 0, ownScreen = 0;
        for (int seed = 1; seed <= 20; seed++) {
            g = game(seed, -1, seed % 3, (seed + 1) % 3);
            Random keys = new Random(seed);
            for (int t = 0; t < 4000 && !g.over; t++) {
                if (!g.busy && t % 7 == 0) {
                    int k = keys.nextInt(CODES.length);
                    PlayCheck.key(g, CODES[k], ACTS[k]);
                }
                PlayCheck.turn(g);
                if (g.phase == TwoArmDuel.P_PICK || g.winner >= 0 || t % 5 != 0) continue; // while the round is open
                int[][] arm = new int[P][];
                for (int s = 0; s < P; s++) arm[s] = (int[]) g.arm[s].clone();
                int[] cap = (int[]) g.captain.clone();
                for (int c = 1; c < P; c++) { // every bot still in: the same position with everything it cannot know changed
                    if (g.gone[c]) continue;
                    String before = minds(g, c);
                    moved += scramble(g, c, x);
                    points++;
                    if (minds(g, c).equals(before)) sameMind++;
                    for (int s = 0; s < P; s++) System.arraycopy(arm[s], 0, g.arm[s], 0, 2);
                    System.arraycopy(cap, 0, g.captain, 0, 2);
                    int a = g.open[c][0] ? 1 : 0; // and its own arm changed, to see that the comparison can tell
                    if (g.open[c][a]) continue;
                    g.arm[c][a] = (g.arm[c][a] + 2) % 4;
                    if (!minds(g, c).equals(before)) ownSeen++;
                    g.arm[c][a] = arm[c][a];
                }
                String screen = painted(g);
                scramble(g, 0, x);
                screens++;
                if (painted(g).equals(screen)) sameScreen++;
                for (int s = 0; s < P; s++) System.arraycopy(arm[s], 0, g.arm[s], 0, 2);
                System.arraycopy(cap, 0, g.captain, 0, 2);
                g.arm[0][1] = (g.arm[0][1] + 1) % 4;
                if (!painted(g).equals(screen)) ownScreen++;
                g.arm[0][1] = arm[0][1];
            }
        }
        ok(points > 1000 && sameMind == points && screens > 200 && sameScreen == screens && ownSeen > points / 2 && ownScreen == screens,
            "    봇의 판단 입력과 그리기 상태에 숨은 값이 없다: 봇마다 " + points + "곳에서 남의 안 열린 팔을 모두 섞고(바뀐 팔 " + moved + "개) 남의 대장을 옮겨도 차례에 할 말, 막을 팔, 의심 여부가 같고(" + sameMind + "/" + points
                + "), 내 화면 " + screens + "장도 글자와 칠까지 같다(" + sameScreen + "/" + screens + "). 제 팔을 바꾸면 판단이 달라지고(" + ownSeen + "곳) 내 팔을 바꾸면 화면이 달라진다(" + ownScreen + "장)");

        // ---- two keys that the result card does not hear end a round ----
        int longest = 0, mineWon = 0, struck = 0;
        boolean ended = true;
        for (int seed = 1; seed <= 400; seed++) {
            g = game(seed, -1, Game.NORMAL, Game.NORMAL);
            int t = 0;
            for (; t < 20000 && !g.over; t++) {
                if (!g.busy && t % 5 == 0) PlayCheck.key(g, t % 10 == 0 ? '9' : '*', 0);
                PlayCheck.turn(g);
            }
            ended &= g.over;
            longest = Math.max(longest, t);
            struck += g.spoke[0];
            if (g.winner == 0) mineWon++;
        }
        ok(ended && struck > 400, "    9 와 * 만 번갈아 눌러도 판이 끝난다(9 는 권해진 말을 하고 * 는 의심 없이 넘긴다): 보통 상대 400판 모두, 가장 긴 판 " + longest + "틱, 내가 친 말 " + struck + "번, 우리 편이 이긴 판 " + mineWon);

        String line = series(Game.HARD, Game.EASY);
        int easyWords = 0, easyLies = 0;
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 대 봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.EASY, Game.HARD));
        String easy = series(Game.EASY, Game.EASY);
        easyWords = words;
        easyLies = lies;
        System.out.println("     " + easy);
        String normal = series(Game.NORMAL, Game.NORMAL);
        ok(easyLies * 5 < easyWords && lies * 4 > words, "    쉬움은 거의 참만 말한다: 쉬움끼리는 말 " + easyWords + "번 가운데 거짓말 " + easyLies + "번(다섯에 하나 아래), 보통끼리는 " + words + "번 가운데 " + lies + "번(넷에 하나 위)");
        System.out.println("     " + normal);
        System.out.println("     " + series(Game.HARD, Game.HARD));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 편 대 쉬움 편 100판: 85승 15패 0무, 한 판에 평균 19.8차례, 말 2921번 가운데 거짓말 701번, 의심 233번 (맞은 것 120번), 예순 차례를 채운 판 0";
}
