/*
 * The 윷놀이 board two games share (../src/Yut.java): how many stations, how long each way home is, where a
 * move turns in and where it walks on, and one step back along whichever way a piece came. Run by the build;
 * a FAIL fails it.
 */
public class YutCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** The way of a piece that makes the throws in {@code steps} from waiting; {@code turns} says move by move whether it turns in where it may (t) or not (f). */
    static String way(int[] steps, String turns) {
        int[] way = new int[Yut.WAY];
        int len = 0;
        for (int i = 0; i < steps.length; i++) len = Yut.move(way, len, steps[i], turns.charAt(i) == 't');
        String s = "";
        for (int i = 0; i < len; i++) s += (i > 0 ? " " : "") + way[i];
        return s;
    }

    /** How many steps from waiting until the piece is home, when it stops on every station and turns in where it is told to. */
    static int home(boolean turnFirst, boolean turnSecond, boolean turnCentre) {
        int at = Yut.WAIT, n = 0;
        while (at != Yut.OUT) {
            at = Yut.step(at, 0, at == 5 ? turnFirst : at == 10 ? turnSecond : turnCentre);
            n++;
        }
        return n;
    }

    public static void main(String[] args) {
        boolean apart = true;
        for (int a = 1; a <= Yut.LAST; a++)
            for (int b = 1; b < a; b++) apart &= Math.abs(Yut.x(a, 120, 96) - Yut.x(b, 120, 96)) + Math.abs(Yut.y(a, 160, 96) - Yut.y(b, 160, 96)) >= 14;
        ok(Yut.LAST == 29 && apart && Yut.x(20, 120, 96) == 120 && Yut.y(20, 160, 96) == 256 && Yut.x(5, 120, 96) == 216 && Yut.y(10, 160, 96) == 64 && Yut.x(15, 120, 96) == 24
            && Yut.x(Yut.CENTRE, 120, 96) == 120 && Yut.y(Yut.CENTRE, 160, 96) == 160,
            "윷판은 스물아홉 자리다: 지름 192px 판에서 어느 두 자리도 14px 이상 떨어져 있고, 20 이 맨 아래, 5 가 오른쪽, 10 이 맨 위, 15 가 왼쪽, 23 이 가운데다");
        ok(home(false, false, false) == 21 && home(true, false, false) == 17 && home(false, true, true) == 17 && home(true, false, true) == 12,
            "집까지: 바깥으로만 돌면 21걸음, 첫 모퉁이나 둘째 모퉁이에서 꺾으면 17걸음, 첫 모퉁이와 가운데에서 꺾으면 12걸음이다");
        ok(way(new int[] {5, 3}, "ft").equals("1 2 3 4 5 21 22 23") && way(new int[] {5, 3}, "ff").equals("1 2 3 4 5 6 7 8") && way(new int[] {4, 3}, "tt").equals("1 2 3 4 5 6 7"),
            "지름길 갈림: 모퉁이에서 시작하는 수만 꺾는다 (5 에 선 말의 걸은 21 22 23, 꺾지 않으면 6 7 8, 4 에서 걸로 5 를 지나치면 6 7)");
        ok(way(new int[] {5, 5}, "tt").equals("1 2 3 4 5 21 22 23 24 25") && way(new int[] {5, 3, 2}, "ttt").equals("1 2 3 4 5 21 22 23 28 29")
            && way(new int[] {5, 3, 2}, "ttf").equals("1 2 3 4 5 21 22 23 24 25") && way(new int[] {5, 5, 4}, "fft").equals("1 2 3 4 5 6 7 8 9 10 26 27 23 28"),
            "가운데: 지나치면 곧장 가고(22 23 24), 가운데에서 시작하면 집 쪽 28 로 꺾거나 24 로 곧장 가고, 둘째 모퉁이에서 온 말은 가운데를 지나 28 로 간다");
        ok(way(new int[] {5, 5, 5, 5}, "ffff").equals("1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20") && way(new int[] {5, 5, 5, 5, 1}, "fffff").endsWith("20 30")
            && way(new int[] {5, 5, 5, 4, 5}, "fffff").endsWith("19 20 30") && Yut.land(18, 5, false) == Yut.OUT && Yut.land(Yut.START, 1, false) == Yut.OUT,
            "20 에 딱 서면 아직 판 위이고, 20 을 지나가야 집이다 (19 에서 모는 20 을 지나 집에서 멈춘다)");
        ok(way(new int[] {3, 0}, "ff").equals("1 2") && way(new int[] {5, 3, 0}, "ttt").equals("1 2 3 4 5 21 22") && way(new int[] {5, 5, 1, 0}, "tttt").equals("1 2 3 4 5 21 22 23 24 25")
            && way(new int[] {5, 5, 4, 0, 0}, "fftff").equals("1 2 3 4 5 6 7 8 9 10 26 27"),
            "뒤로 한 칸은 온 길로 간다: 지름길로 15 에 온 말은 25 로, 둘째 모퉁이에서 가운데를 지난 말은 27 로 돌아간다");
        ok(way(new int[] {1, 0}, "ff").equals("20") && way(new int[] {1, 0, 1}, "fff").equals("20 30") && way(new int[] {1, 0, 0}, "fff").equals("19") && way(new int[] {0}, "f").equals("")
            && way(new int[] {2, 0, 0}, "fff").equals("20"),
            "첫 자리에서 뒤로 가면 20 이고 한 바퀴를 돈 것이다 (다음 한 걸음이 집). 기다리는 말은 뒤로 못 간다");
        if (bad > 0) System.exit(1);
    }
}
