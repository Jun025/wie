/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 * The MIDlet: show the hub's canvas and start its loop. The collection itself: Hub.java,
 * what a game is: Game.java, which games there are: Games.java.
 */

import javax.microedition.lcdui.Display;
import javax.microedition.midlet.MIDlet;

public class DunoeSurvival extends MIDlet {
    private Hub hub;

    protected void startApp() {
        if (hub == null) {
            hub = new Hub(this);
            hub.display = Display.getDisplay(this);
            hub.display.setCurrent(hub);
            new Thread(hub).start();
        }
    }

    protected void pauseApp() {}

    protected void destroyApp(boolean unconditional) {
        if (hub != null) hub.quit();
    }
}
