/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * 생존 모드: seven days through the collection's games. A day is its main match; a low place
 * there sends the person to the day's jail match, and a low place there knocks them out. Being
 * knocked out is not the end: the same day starts over, main match first. Day seven is the
 * final, the best of three one-against-one games.
 *
 * This is only the calendar and where a result leads. The hub (Hub.java) shows it, starts the
 * day's game like any other round and hands the person's place back to result(). It keeps no
 * board either: a paused match is the hub's 이어하기 round, and `playing` says it belongs here.
 *
 * Where a place leads:
 *   main match   둘 중 하나 has its own three bands (EitherOr.zone: safe, jail, out); in any
 *                other game the upper half is safe and the rest go to jail
 *   jail match   the upper half lives on to the next day, the rest are out
 *   final        a win or a loss each count one, a tie counts nothing and the next game is
 *                played; two wins is the title, two losses is out (day seven starts over)
 *
 * There is a second calendar, 열 고개 (PASSES): ten passes, one for each kind the list files games
 * under, and a pass is one round of one game. A place in the upper half takes the person over
 * it (one against one: a win; level, the round is played again and is not counted). Anything
 * else and the same pass is played again, which is all that is counted (outs). It has no jail
 * match, nobody is knocked out, and the tenth pass is one round like the others: its stage
 * never leaves 0. The two calendars are two Seasons, each with its own eight bytes, so how far
 * the person is on one says nothing about the other.
 */

final class Season {
    static final int DAYS = 7, BYTES = 8;
    /** The calendars. */
    static final int WEEK = 0, PASSES = 1;
    /**
     * 열 고개: the game of each pass, by id. Ours (../README.md, 생존 모드): one game of each of the ten kinds, two-seat
     * games first, then tables, then promises, then hidden roles.
     */
    static final int[] PASS = {34, 36, 42, 32, 47, 24, 48, 39, 74, 70};
    /**
     * Game ids by day: the main match and the jail match of days one to six, then the final's three games in turn.
     * The order is ours (../README.md, 생존 모드): being knocked out gets likelier day by day, a day's two games
     * are of different kinds and so are the main matches of neighbouring days. The record keeps the day and the
     * stage, never a game, so a season saved under an earlier calendar goes on with this one's game of that day.
     */
    static final int[] MAIN = {5, 7, 2, 16, 6, 20}, JAIL = {8, 18, 19, 15, 9, 10}, FINAL = {1, 12, 11};
    /** How many are still in on the morning of each day. */
    static final int[] LEFT = {16, 14, 12, 10, 8, 4, 2};
    /** What result() answers. */
    static final int SAFE = 0, TO_JAIL = 1, OUT = 2, WON = 3, LOST = 4, DREW = 5, CHAMPION = 6;
    /** What result() answers on 열 고개: over the pass, the pass again, level (again, not counted), over the last one. */
    static final int OVER_IT = 7, AGAIN = 8, TIED = 9, SUMMIT = 10;

    /** Which calendar this is. */
    final int plan;
    /** 0 = no season under way, else the day (on 열 고개 the pass). */
    int day;
    /** Days one to six: 0 = main match, 1 = jail match. Day seven: how many final games are done. */
    int stage;
    int wins, losses;
    /** Times knocked out this season (on 열 고개: passes played again), and seasons won ever (the ten passes done). */
    int outs, crowns;
    /** 열 고개 only: the fewest passes played again in a finished run, plus one (255 at the most: put() keeps it in a byte); 0 = none finished yet. */
    int best;
    /** A match of the season is in play, or kept paused as the hub's 이어하기 round. */
    boolean playing;

    Season() {
        this(WEEK);
    }

    Season(int plan) {
        this.plan = plan;
    }

    /** How many days (passes) the calendar has. */
    int days() {
        return plan == PASSES ? PASS.length : DAYS;
    }

    void begin() {
        day = 1;
        stage = wins = losses = outs = 0;
        playing = false;
    }

    /** The id of the game to play now. */
    int game() {
        if (plan == PASSES) return PASS[day - 1];
        return day == DAYS ? FINAL[stage % FINAL.length] : stage == 0 ? MAIN[day - 1] : JAIL[day - 1];
    }

    /**
     * The match is over: the person came `place` of `seats` (`rival` = the place of seat 1,
     * which tells a tie from a win in the final). Moves the calendar on and says how.
     */
    int result(int place, int seats, int rival) {
        playing = false;
        if (plan == PASSES) {
            if (seats == 2 && place == 1 && rival == 1) return TIED; // level between two: the same pass, and nothing is counted
            if (place * 2 > seats) {
                outs = Math.min(outs + 1, 255);
                return AGAIN;
            }
            if (day < PASS.length) {
                day++;
                return OVER_IT;
            }
            crowns = Math.min(crowns + 1, 255);
            int run = Math.min(outs + 1, 255); // the record is a byte: a run of 254 passes again or more is kept as 254
            best = best == 0 ? run : Math.min(best, run);
            day = 0;
            return SUMMIT;
        }
        if (day == DAYS) {
            stage++;
            if (place == 1 && rival == 1) return DREW;
            if (place != 1) return ++losses < 2 ? LOST : out();
            if (++wins < 2) return WON;
            crowns = Math.min(crowns + 1, 255);
            day = 0;
            return CHAMPION;
        }
        if (stage == 0) {
            int zone = game() == 20 ? EitherOr.zone(place) : place * 2 <= seats ? EitherOr.SAFE : EitherOr.JAIL;
            if (zone == EitherOr.OUT) return out();
            if (zone == EitherOr.JAIL) {
                stage = 1;
                return TO_JAIL;
            }
        } else if (place * 2 > seats) {
            return out();
        }
        day++;
        stage = 0;
        return SAFE;
    }

    /** Knocked out: the same day again, from its main match. */
    private int out() {
        outs = Math.min(outs + 1, 255);
        stage = wins = losses = 0;
        return OUT;
    }

    // ---- eight bytes of the hub's record ----
    void put(byte[] b, int at) {
        b[at] = (byte) day;
        b[at + 1] = (byte) stage;
        b[at + 2] = (byte) wins;
        b[at + 3] = (byte) losses;
        b[at + 4] = (byte) outs;
        b[at + 5] = (byte) crowns;
        b[at + 6] = (byte) (playing ? 1 : 0);
        b[at + 7] = (byte) best;
    }

    /** Reads what put() wrote; bytes that are no season leave none under way (the titles won are kept). */
    void get(byte[] b, int at) {
        day = b[at];
        stage = b[at + 1] & 0xFF;
        wins = b[at + 2];
        losses = b[at + 3];
        outs = b[at + 4] & 0xFF;
        crowns = b[at + 5] & 0xFF;
        playing = b[at + 6] != 0;
        best = plan == PASSES ? b[at + 7] & 0xFF : 0;
        boolean fits = day >= 1 && day <= DAYS && wins >= 0 && wins < 2 && losses >= 0 && losses < 2
            && (day == DAYS ? stage >= wins + losses : stage < 2 && wins + losses == 0);
        if (plan == PASSES) fits = day >= 1 && day <= PASS.length && stage == 0 && wins == 0 && losses == 0;
        if (!fits) {
            day = stage = wins = losses = outs = 0;
            playing = false;
        }
    }
}
