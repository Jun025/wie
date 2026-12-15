// Builds test_data/mmpp_j2me.zip — a guest that is an LG handset title in the two ways that matter to
// the engine (wie-j2me/tests/test_mmpp.rs reads it):
//
//   startApp():  BackLight.on(0); Vibration.start(2, 200); Phone.getProperty("MIN").length();
//                MediaPlayer p = new MediaPlayer(); p.setPlayBackLoop(true); p.stop();
//                Display.getDisplay(this).setCurrent(new MmppCanvas());
//   paint(g):    GraphicsX x = (GraphicsX) g; x.setAlpha(128); g.fillRect(0, 0, 32, 32);
//                x.setAlpha(255); System.out.println("mmpp:painted");
//
// It reaches for the handset's own classes (`mmpp.*`) before its first frame, and it casts the
// `Graphics` that `paint` is handed to `GraphicsX`. A J2ME host without those classes ends the first
// in `NoClassDefFoundError` at `startApp`; one that hands `paint` a plain `Graphics` ends the second
// in `ClassCastException`. The marker is printed after the cast and both calls, so it is the proof
// that `paint` ran to its end — a paint count alone would not tell.
//
// Regenerate: `node scripts/make-mmpp-fixture.mjs` (writes the zip; byte-stable — STORED entries,
// zeroed timestamps). Verify a regeneration by re-running the test, not by diffing.

import { writeFileSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { ConstantPool, classFile, method, u2, zip } from "./make-draw-fixture.mjs";

export const PAINTED_MARK = "mmpp:painted";

const CANVAS = "javax/microedition/lcdui/Canvas";
const GRAPHICS = "javax/microedition/lcdui/Graphics";
const GRAPHICS_X = "mmpp/microedition/lcdui/GraphicsX";
const DISPLAY = "javax/microedition/lcdui/Display";
const MIDLET = "javax/microedition/midlet/MIDlet";
const PLAYER = "mmpp/media/MediaPlayer";

const b = (...xs) => Buffer.from(xs);
const initCalling = (cp, parent) => Buffer.concat([b(0x2a, 0xb7), u2(cp.method(parent, "<init>", "()V")), b(0xb1)]);

// Locals: 0 this, 1 g, 2 the same object as a GraphicsX.
const mmppCanvas = () => {
  const cp = new ConstantPool();
  const setAlpha = cp.method(GRAPHICS_X, "setAlpha", "(I)V");
  const paint = Buffer.concat([
    b(0x2b, 0xc0), // aload_1, checkcast GraphicsX
    u2(cp.class_(GRAPHICS_X)),
    b(0x4d), // astore_2
    b(0x2c, 0x11, 0x00, 0x80, 0xb6), // aload_2, sipush 128, invokevirtual setAlpha
    u2(setAlpha),
    b(0x2b, 0x03, 0x03, 0x10, 32, 0x10, 32, 0xb6), // aload_1, 0, 0, 32, 32, invokevirtual fillRect
    u2(cp.method(GRAPHICS, "fillRect", "(IIII)V")),
    b(0x2c, 0x11, 0x00, 0xff, 0xb6), // aload_2, sipush 255, invokevirtual setAlpha
    u2(setAlpha),
    b(0xb2), // getstatic System.out
    u2(cp.field("java/lang/System", "out", "Ljava/io/PrintStream;")),
    b(0x13), // ldc_w the marker
    u2(cp.string(PAINTED_MARK)),
    b(0xb6), // invokevirtual println
    u2(cp.method("java/io/PrintStream", "println", "(Ljava/lang/String;)V")),
    b(0xb1),
  ]);
  return classFile(cp, "MmppCanvas", CANVAS, [
    method(cp, "<init>", "()V", 1, 1, initCalling(cp, CANVAS)),
    method(cp, "paint", `(L${GRAPHICS};)V`, 5, 3, paint),
  ]);
};

// Locals: 0 this, 1 the player.
const mmppMidlet = () => {
  const cp = new ConstantPool();
  const startApp = Buffer.concat([
    b(0x03, 0xb8), // iconst_0, invokestatic BackLight.on
    u2(cp.method("mmpp/media/BackLight", "on", "(I)V")),
    b(0x05, 0x11, 0x00, 0xc8, 0xb8), // iconst_2, sipush 200, invokestatic Vibration.start
    u2(cp.method("mmpp/media/Vibration", "start", "(II)V")),
    b(0x13), // ldc_w "MIN"
    u2(cp.string("MIN")),
    b(0xb8), // invokestatic Phone.getProperty
    u2(cp.method("mmpp/phone/Phone", "getProperty", "(Ljava/lang/String;)Ljava/lang/String;")),
    b(0xb6), // invokevirtual String.length — a null answer ends here
    u2(cp.method("java/lang/String", "length", "()I")),
    b(0x57), // pop
    b(0xbb), // new MediaPlayer
    u2(cp.class_(PLAYER)),
    b(0x59, 0xb7), // dup, invokespecial <init>
    u2(cp.method(PLAYER, "<init>", "()V")),
    b(0x4c), // astore_1
    b(0x2b, 0x04, 0xb6), // aload_1, iconst_1, invokevirtual setPlayBackLoop
    u2(cp.method(PLAYER, "setPlayBackLoop", "(Z)V")),
    b(0x2b, 0xb6), // aload_1, invokevirtual stop
    u2(cp.method(PLAYER, "stop", "()V")),
    b(0x2a, 0xb8), // aload_0, invokestatic getDisplay
    u2(cp.method(DISPLAY, "getDisplay", `(L${MIDLET};)L${DISPLAY};`)),
    b(0xbb), // new MmppCanvas
    u2(cp.class_("MmppCanvas")),
    b(0x59, 0xb7), // dup, invokespecial <init>
    u2(cp.method("MmppCanvas", "<init>", "()V")),
    b(0xb6), // invokevirtual setCurrent
    u2(cp.method(DISPLAY, "setCurrent", "(Ljavax/microedition/lcdui/Displayable;)V")),
    b(0xb1),
  ]);
  return classFile(cp, "MmppMIDlet", MIDLET, [
    method(cp, "<init>", "()V", 1, 1, initCalling(cp, MIDLET)),
    method(cp, "startApp", "()V", 3, 2, startApp),
  ]);
};

const MANIFEST = ["Manifest-Version: 1.0", "MIDlet-Name: MmppFixture", "MIDlet-1: MmppFixture, , MmppMIDlet", ""].join("\n");

export const mmppFixtureJar = () =>
  zip([
    ["META-INF/MANIFEST.MF", Buffer.from(MANIFEST, "utf8")],
    ["MmppMIDlet.class", mmppMidlet()],
    ["MmppCanvas.class", mmppCanvas()],
  ]);

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const out = path.join(path.dirname(fileURLToPath(import.meta.url)), "..", "test_data", "mmpp_j2me.zip");
  // A zip holding the jar — the committed-fixture convention (*.jar is git-ignored, see test_boot.rs).
  writeFileSync(out, zip([["mmpp_j2me.jar", mmppFixtureJar()]]));
  console.log(`wrote ${out}`);
}
