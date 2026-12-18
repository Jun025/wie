/*
 * 기억 족보 (G03): the rules the plan lists, checked on the game itself, and 100 seeded
 * rounds of bots whose outcome is pinned. Run by the build; a FAIL fails it.
 */
public class MemoryHandsCheck {
    static int bad;
    static final int P = MemoryHands.P;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** A hand from words like "AS KH 10D 2C": rank, then S H D C. */
    static int hand(String cards) {
        String[] w = cards.split(" ");
        int[] c = new int[5];
        for (int i = 0; i < 5; i++) {
            String r = w[i].substring(0, w[i].length() - 1);
            int rank = 0;
            while (!MemoryHands.RANK[rank].equals(r)) rank++;
            c[i] = rank + 13 * "SHDC".indexOf(w[i].charAt(w[i].length() - 1));
        }
        return MemoryHands.value(c);
    }

    static String kind(String cards) {
        return MemoryHands.HAND[hand(cards) >> 20];
    }

    static MemoryHands game(long seed, int me, int others) {
        MemoryHands g = new MemoryHands();
        g.start(seed, new int[] {me, others, others, others});
        return g;
    }

    static String series(int me, int others) {
        int first = 0, sole = 0, deals = 0, points = 0, shared = 0;
        for (int seed = 1; seed <= 100; seed++) {
            MemoryHands g = game(seed, me, others);
            int seen = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase != MemoryHands.P_REST || g.deal == seen) continue;
                seen = g.deal;
                if (g.winners > 1) shared++;
            }
            int firsts = 0;
            for (int s = 0; s < P; s++) if (g.place(s) == 1) firsts++;
            if (g.place(0) == 1) first++;
            if (g.place(0) == 1 && firsts == 1) sole++;
            deals += g.deal;
            points += g.points[0];
        }
        return Hub.LEVELS[me] + " 하나와 " + Hub.LEVELS[others] + " 셋 100판: 1등 " + first + "번 (혼자 " + sole + "번), 한 판에 평균 " + deals / 100 + "."
            + deals % 100 / 10 + deals % 10 + "딜, " + points / 100 + "." + points % 100 / 10 + points % 10 + "점, 가장 센 패가 여럿인 딜 " + shared + "/" + deals;
    }

    public static void main(String[] args) {
        ok(hand("KS KH KD 7C 7S") > hand("AS JS 9S 5S 2S"), "(1) 풀하우스 > 플러시: " + kind("KS KH KD 7C 7S") + " 대 " + kind("AS JS 9S 5S 2S"));
        ok(hand("AS 2H 3D 4C 5S") >> 20 == 4 && hand("AS 2H 3D 4C 5S") < hand("2S 3H 4D 5C 6S") && hand("AS 2H 3D 4C 5S") > hand("AS AH AD KC QS"),
            "(1) 휠 스트레이트: A 2 3 4 5 는 " + kind("AS 2H 3D 4C 5S") + ", 2 3 4 5 6 보다 낮고 트리플보다 높다");
        ok(hand("10S JH QD KC AS") >> 20 == 4 && hand("10S JH QD KC AS") > hand("9S 10H JD QC KS") && hand("JS QH KD AC 2S") >> 20 == 0,
            "    A 가 높은 스트레이트가 가장 높고, J Q K A 2 는 스트레이트가 아니다");
        ok(hand("AS KH 9D 9C 4S") == hand("AD KC 9S 9H 4H") && hand("AS KS 9S 5S 2S") == hand("AH KH 9H 5H 2H"),
            "(1) 무늬 무관 동점: 숫자가 같으면 무늬가 달라도 같은 세기");
        ok(hand("9S 9H 4D 4C AS") > hand("9D 9C 4S 4H KS") && hand("2S 2H 2D 3C 3S") > hand("AS KS QS JS 9S") && hand("5S 5H 5D 5C 2S") > hand("AS AH AD KC KS")
            && hand("5S 6S 7S 8S 9S") >> 20 == 8 && hand("AS AH KD QC JS") > hand("KS KH AD QC JS"), "    투 페어 키커, 풀하우스 > 플러시, 포카드 > 풀하우스, 스트레이트 플러시, 페어 높이");

        // (2) and (3): every bot remembers every card.
        int[] recall = (int[]) MemoryHands.RECALL.clone();
        MemoryHands.RECALL[Game.HARD] = 100;
        boolean distinct = true, bestPick = true;
        int deals = 0;
        for (int seed = 1; seed <= 100; seed++) {
            MemoryHands g = game(seed, Game.HARD, Game.HARD);
            int seen = -1;
            while (!g.over) {
                PlayCheck.turn(g);
                if (g.phase != MemoryHands.P_OPEN || g.deal == seen) continue;
                seen = g.deal;
                deals++;
                boolean[] used = new boolean[52];
                for (int i = 0; i < 19; i++) {
                    int c = i < 16 ? g.board[i] : g.common[i - 16];
                    distinct &= !used[c];
                    used[c] = true;
                }
                int best = 0;
                for (int i = 0; i < 16; i++) for (int j = i + 1; j < 16; j++) best = Math.max(best, g.value(i, j));
                for (int s = 0; s < P; s++) bestPick &= g.hand[s] == best;
            }
        }
        System.arraycopy(recall, 0, MemoryHands.RECALL, 0, 3);
        ok(distinct, "(2) 공용 3장이 16장과 겹치지 않음: " + deals + "딜의 19장이 모두 다르다");
        ok(bestPick, "(3) 봇 p=1 은 항상 최선 조합: " + deals + "딜 x 4자리가 120쌍 가운데 가장 센 패");

        MemoryHands g = game(7, -1, Game.NORMAL);
        while (g.phase != MemoryHands.P_PICK || g.busy) PlayCheck.turn(g);
        PlayCheck.key(g, 0, Game.FIRE);
        PlayCheck.key(g, 0, Game.SOFT);
        ok(!g.in[0], "    한 장만 고르고는 확정되지 않는다");
        for (int i = 0; i < MemoryHands.PICK_T; i++) PlayCheck.turn(g);
        while (g.phase == MemoryHands.P_OPEN) PlayCheck.turn(g);
        ok(g.hand[0] == -1 && g.points[0] == 0, "    시간 안에 못 고르면 그 딜은 진다");
        int[][] rig = {{0, 1}, {0, 1}, {2, 3}, {-1, -1}};
        g = game(8, -1, -1);
        while (g.phase != MemoryHands.P_PICK) PlayCheck.turn(g);
        g.board[0] = 12;
        g.board[1] = 12 + 13;
        g.board[2] = 0;
        g.board[3] = 1;
        g.common[0] = 5;
        g.common[1] = 7 + 13;
        g.common[2] = 9 + 26;
        for (int s = 0; s < P; s++) {
            g.pick[s][0] = rig[s][0];
            g.pick[s][1] = rig[s][1];
            g.in[s] = s > 0;
        }
        g.sel[0] = 0;
        g.sel[1] = 1;
        g.nsel = 2;
        PlayCheck.key(g, 0, Game.SOFT);
        while (g.phase == MemoryHands.P_OPEN) PlayCheck.turn(g);
        ok(g.points[0] == 1 && g.points[1] == 1 && g.points[2] == 0 && g.points[3] == 0 && g.winners == 2,
            "    같은 칸을 둘이 골라 가장 센 패가 같으면 둘 다 1점 (기획의 무득점에서 바꾼 규칙)");

        String line = series(Game.HARD, Game.EASY);
        ok(line.equals(series(Game.HARD, Game.EASY)), "    같은 시드로 다시 돌려도 같은 결과");
        ok(line.equals(PINNED), "    봇 100판이 빌드마다 같다: " + line);
        System.out.println("     " + series(Game.NORMAL, Game.EASY));
        System.out.println("     " + series(Game.HARD, Game.NORMAL));
        System.out.println("     " + series(Game.NORMAL, Game.NORMAL));
        if (bad > 0) System.exit(1);
    }

    static final String PINNED = "어려움 하나와 쉬움 셋 100판: 1등 100번 (혼자 100번), 한 판에 평균 5.00딜, 4.84점, 가장 센 패가 여럿인 딜 222/500";
}
