/*
 * The table of many (../src/Table.java): whether its seat strip can be read is numbers, and they are held here.
 * For six to thirteen seats: how the seats split into two rows, a seat's width, the width of the widest line a
 * seat may carry in the font the strip is drawn in, and whether it fits. The numbers must be the ones the plan
 * reckoned (the widths 80 60 60 48 48 40 40 34, the line 40, fitting up to ten seats), and the table must take
 * six to ten seats and refuse the rest. Then, on the painted strip: no seat narrower than 34, none over another,
 * a row within the screen, the default font and no other, every line whole inside its seat, and a board of 120
 * pixels or more left between the strip and the person's band. Run by the build; a FAIL fails it.
 */
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

public class TableCheck {
    static int bad;

    static void ok(boolean pass, String what) {
        System.out.println((pass ? "ok   " : "FAIL ") + what);
        if (!pass) bad++;
    }

    /** The stub Graphics, counting the fonts it is handed: the strip must hand it none. */
    static final class Counting extends Graphics {
        int fonts;

        public void setFont(Font f) {
            fonts++;
            super.setFont(f);
        }
    }

    static boolean refuses(int seats) {
        try {
            new Table(seats);
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    /** A game to name the seats on the score board. */
    static Game host() {
        BreadVillages g = new BreadVillages();
        g.start(1, Game.NORMAL);
        return g;
    }

    public static void main(String[] args) {
        // ---- the table of the plan: seats, rows, a seat's width, the widest line, fits ----
        int[] planned = {80, 60, 60, 48, 48, 40, 40, 34};
        int widest = Table.widest(), lineH = Font.getDefaultFont().getHeight(), most = 0;
        boolean same = widest == 40;
        System.out.println("     자리 수 | 줄 나눔 | 자리 폭 | 자리 폭 - 2 | 「" + Table.WIDEST + "」 stringWidth | 판정");
        for (int n = 6; n <= 13; n++) {
            int up = Table.upper(n), cw = Table.seatW(n);
            boolean fits = widest <= cw - Table.SPARE && cw >= Table.SEAT_MIN, reads = Table.reads(n);
            if (reads) most = n;
            same &= cw == planned[n - 6] && fits == (n <= 10) && reads == (n <= 10);
            System.out.println("     " + n + " | " + up + " + " + (n - up) + " | " + cw + " | " + (cw - Table.SPARE) + " | " + widest + " | "
                + (fits ? (reads ? "통과" : "통과 (한 줄에 다섯을 넘어 틀은 받지 않음)") : "미달 (" + (widest - cw + Table.SPARE) + "px 넘침)"));
        }
        ok(same, "자리 수 6 ~ 13 의 자리 폭 80 60 60 48 48 40 40 34 와 「" + Table.WIDEST + "」 폭 " + widest + " 이 기획의 계산 표와 같고, 10자리까지 통과한다");
        ok(most == 10 && Table.limit() == 10, "상한 10: 통과하는 가장 큰 자리 수는 " + most + " 이고 틀의 상한은 " + Table.limit() + " 이다");
        String takes = "";
        for (int n = 4; n <= 14; n++) takes += refuses(n) ? "" : " " + n;
        ok(takes.equals(" 6 7 8 9 10"), "틀은 6 ~ 10 자리만 받는다 (5 자리 아래와 11 자리부터는 거부):" + takes);

        // ---- the painted strip, for every table the frame takes ----
        int top = lineH + 18, bottom = 320 - (lineH + 10); // where the hub puts a game's board (Hub.paintPlay, Hub.paint)
        boolean wide = true, apart = true, within = true, whole = true, plain = true;
        int narrowest = 999;
        for (int n = Table.MIN; n <= Table.MAX; n++) {
            Table t = new Table(n);
            int[][] c = new int[n][];
            int[] rowSum = new int[2];
            for (int s = 0; s < n; s++) {
                c[s] = t.cell(s, top);
                t.say(s, Table.WIDEST);
                narrowest = Math.min(narrowest, c[s][2]);
                wide &= c[s][2] >= Table.SEAT_MIN;
                within &= c[s][0] >= 0 && c[s][0] + c[s][2] <= Table.WIDTH && c[s][1] >= top && c[s][1] + c[s][3] <= top + Table.STRIP_H;
                rowSum[(c[s][1] - top) / Table.ROW_H] += c[s][2];
                for (int o = 0; o < s; o++)
                    apart &= c[s][0] >= c[o][0] + c[o][2] || c[o][0] >= c[s][0] + c[s][2] || c[s][1] >= c[o][1] + c[o][3] || c[o][1] >= c[s][1] + c[s][3];
            }
            within &= rowSum[0] <= Table.WIDTH && rowSum[1] <= Table.WIDTH;
            Counting g = new Counting();
            t.paint(g, top);
            plain &= g.fonts == 0 && g.texts.size() == n;
            for (int i = 0; i < g.texts.size(); i++) {
                Object[] text = g.texts.get(i);
                int[] box = (int[]) text[1];
                int[] seat = null;
                for (int s = 0; s < n; s++) if (box[0] >= c[s][0] && box[0] < c[s][0] + c[s][2] && box[1] >= c[s][1] && box[1] < c[s][1] + c[s][3]) seat = c[s];
                whole &= text[0].equals(Table.WIDEST) && box[3] == lineH && seat != null && box[0] >= seat[0] + 1 && box[0] + box[2] <= seat[0] + seat[2] - 1
                    && box[1] + box[3] <= seat[1] + seat[3];
            }
        }
        ok(wide && apart && within, "(1) 6 ~ 10 자리: 자리마다 가로 34px 이상(가장 좁은 자리 " + narrowest + "px)이고 자리끼리 겹치지 않고 한 줄의 합이 240px 안이다");
        ok(lineH >= 12 && plain, "(2) 글자 높이 " + lineH + "px (기본 글꼴 그대로): 자리 띠는 글꼴을 바꾸지 않고 자리마다 한 줄만 그린다");
        ok(whole, "(3) 상태 줄 잘림 0: 10자리가 모두 「" + Table.WIDEST + "」(폭 " + widest + ")일 때도 글자가 그대로 자리 안에 양옆 1px 이상을 두고 들어간다");
        Table t = new Table(10);
        boolean refused = false;
        try {
            t.say(3, "1234가나");
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        boolean widerKorean = false;
        try {
            t.say(3, "가나다라");
        } catch (IllegalArgumentException e) {
            widerKorean = true;
        }
        t.say(3, "가나다");
        t.say(4, Table.WIDEST);
        ok(refused && widerKorean && "가나다".equals(t.said(3)) && Table.WIDEST.equals(t.said(4)), "(3) 「" + Table.WIDEST + "」보다 넓은 글은 틀이 막는다 (「1234가나」 폭 "
            + Font.getDefaultFont().stringWidth("1234가나") + ", 「가나다라」 폭 " + Font.getDefaultFont().stringWidth("가나다라") + " 거부). 줄이거나 자르지 않는다");
        int board = Table.mineTop(bottom) - Table.boardTop(top);
        ok(Table.STRIP_H <= 80 && board >= 120, "(4) 자리 띠 두 줄 합 " + Table.STRIP_H + "px, 가운데 판 높이 " + board + "px (120 이상), 내 띠 " + Table.MINE_H + "px");

        // ---- what else the table does ----
        t = new Table(9);
        boolean keys = !t.key('5') && t.key('#') && t.scores && t.key('5') && t.key('0') && t.scores && !t.all && t.key('#') && !t.scores && t.key('0') && t.all && t.key('0') && !t.all;
        ok(keys, "# 은 점수판을, 0 은 소문 전체를 열고 닫는다. 하나가 떠 있는 동안 다른 키는 판에 가지 않는다");
        Table up9 = new Table(9);
        up9.rumour("들은 말");
        up9.scores = true;
        up9.hide();
        boolean down = !up9.scores && !up9.all;
        up9.all = true;
        up9.hide();
        down &= !up9.scores && !up9.all;
        up9.scores = up9.all = true;
        up9.hide();
        down &= !up9.scores && !up9.all && up9.rumours() == 1 && up9.rumour(0).equals("들은 말");
        ok(down, "게임이 판을 내리는 길(hide): 점수판이든 소문 전체든 둘 다든 떠 있던 것이 내려간다. 들은 소문은 그대로 남는다");
        for (int i = 1; i <= Table.KEPT + 3; i++) t.rumour("소문 " + i);
        Graphics g = new Graphics();
        t.paintRumours(g, 100, lineH);
        ok(t.rumours() == Table.KEPT && t.rumour(0).equals("소문 4") && g.texts.size() == Table.LATEST && g.texts.get(2)[0].equals("소문 " + (Table.KEPT + 3)),
            "소문은 최근 " + Table.KEPT + "줄을 두고 판에는 최근 " + Table.LATEST + "줄을 보인다");
        for (int s = 0; s < 9; s++) t.seal(s, true);
        t.open();
        int ticks = 0, done = 0;
        String order = "";
        for (; ticks < 100 && done == 0; ticks++) {
            int before = t.opened();
            if (t.opening()) done = ticks + 1;
            if (t.opened() != before) order += t.opened();
        }
        boolean none = true;
        for (int s = 0; s < 9; s++) none &= !t.sealed(s);
        ok(done == 9 * Table.OPEN_T && order.equals("123456789") && none && !t.opening(), "동시 제출 공개: 자리가 " + Table.OPEN_T + "틱마다 하나씩 열려 " + done + "틱에 다 열린다");
        t.out(4);
        t.say(4, "탈락");
        g = new Graphics();
        t.paint(g, top);
        int faint = 0;
        for (int i = 0; i < g.texts.size(); i++) if (g.texts.get(i)[0].equals("탈락") && (Integer) g.texts.get(i)[2] == Ui.FAINT) faint++;
        int[] score = {3, 9, 9, 1, 0, 4, 2, 2, 7};
        t.key('#');
        g = new Graphics();
        boolean up = t.paintOver(g, host(), top, bottom, score, "개");
        String places = "";
        for (int i = 0; i < g.texts.size(); i++) if (((String) g.texts.get(i)[0]).endsWith("등")) places += g.texts.get(i)[0];
        ok(faint == 1 && t.isOut(4) && up && places.equals("1등1등3등4등5등6등6등8등9등"), "탈락한 자리는 꺼진 글자로 남고, 점수판은 많은 순으로 같은 점수는 같은 등수로 적는다: " + places);
        if (bad > 0) System.exit(1);
    }
}
