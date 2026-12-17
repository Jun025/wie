/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * A row of number and sign tiles read as a sum: what 열 만들기 경매 (G47) and 열까 넘길까 (G50) share. A tile is
 * 0 ~ 9 or one of the four signs. Times and divided-by go before plus and minus, from the left, and the reading is
 * exact: the value is a fraction in lowest terms (7 ÷ 2 × 4 is 14), never rounded on the way.
 *
 * 수식 신호등 (G12) reads sums too, and its reader was not taken: it answers into scratch of its own that is sized for
 * the five numbers nine cells can hold (ten cells with a 0 put before them hold six), it also knows powers and an
 * equals sign, and calling it would load that whole game for a game that is not it. ../test/TenAuctionCheck.java
 * holds the two readers to the same value on sums both can read.
 */

import javax.microedition.lcdui.Graphics;

final class Formula {
    private Formula() {}

    static final int ADD = 10, SUB = 11, MUL = 12, DIV = 13;
    /** What value() last read, in lowest terms, the lower part above zero. One thread runs a game. */
    static long num, den;

    static boolean sign(int tile) {
        return tile >= ADD;
    }

    /** Whether e[0..n) is a sum as written: a number first and last, numbers and signs in turn (so no two numbers side by side). */
    static boolean whole(int[] e, int n) {
        if (n < 1 || n % 2 == 0) return false;
        for (int i = 0; i < n; i++) if (sign(e[i]) != (i % 2 == 1)) return false;
        return true;
    }

    /** The value of the sum e[0..n), which is whole(), into num / den. False if it divides by zero. */
    static boolean value(int[] e, int n) {
        long sn = 0, sd = 1, tn = e[0], td = 1;
        int plus = 1;
        for (int i = 1; i < n; i += 2) {
            int v = e[i + 1];
            if (e[i] == MUL) {
                tn *= v;
            } else if (e[i] == DIV) {
                if (v == 0) return false;
                td *= v;
            } else { // the term so far is whole: into the sum, and a new term
                sn = sn * td + plus * tn * sd;
                sd *= td;
                long k = gcd(sn, sd);
                sn /= k;
                sd /= k;
                plus = e[i] == ADD ? 1 : -1;
                tn = v;
                td = 1;
            }
        }
        sn = sn * td + plus * tn * sd;
        sd *= td;
        long k = gcd(sn, sd);
        num = sn / k;
        den = sd / k;
        return true;
    }

    private static long gcd(long a, long b) {
        a = Math.abs(a);
        while (b != 0) {
            long t = a % b;
            a = b;
            b = t;
        }
        return a == 0 ? 1 : a;
    }

    /**
     * 열까 넘길까's reading of a row e[0..n) into out (room for n + 1): of numbers side by side, or signs side by side,
     * only the leftmost counts; a sign at the end is dropped; a sign at the start gets a 0 before it. Nothing left is 0.
     * Returns how many tiles out holds, and out is whole().
     */
    static int squeeze(int[] e, int n, int[] out) {
        int m = 0;
        for (int i = 0; i < n; i++) if (i == 0 || sign(e[i]) != sign(e[i - 1])) out[m++] = e[i];
        if (m > 0 && sign(out[m - 1])) m--;
        if (m == 0 || sign(out[0])) {
            System.arraycopy(out, 0, out, 1, m);
            out[0] = 0;
            m++;
        }
        return m;
    }

    /** an / ad against bn / bd: below zero, zero, above zero. */
    static int compare(long an, long ad, long bn, long bd) {
        long d = an * bd - bn * ad;
        return d < 0 ? -1 : d > 0 ? 1 : 0;
    }

    /** A value as text: 14, or 19/2. */
    static String text(long n, long d) {
        return d == 1 ? "" + n : n + "/" + d;
    }

    /** A tile's face in the pen's colour, centred on (cx, cy). The signs are drawn: the host font may not have them all. */
    static void tile(Graphics g, int tile, int cx, int cy, int lineH) {
        if (tile < ADD) {
            Arcade.bold(g, "" + tile, cx, cy - lineH / 2, Graphics.TOP | Graphics.HCENTER);
        } else if (tile == MUL) {
            for (int i = -3; i <= 3; i++) {
                g.fillRect(cx + i - 1, cy + i - 1, 2, 2);
                g.fillRect(cx + i - 1, cy - i - 1, 2, 2);
            }
        } else {
            g.fillRect(cx - 4, cy - 1, 9, 2);
            if (tile == ADD) g.fillRect(cx - 1, cy - 4, 2, 9);
            if (tile == DIV) {
                g.fillRect(cx - 1, cy - 5, 2, 2);
                g.fillRect(cx - 1, cy + 3, 2, 2);
            }
        }
    }
}
