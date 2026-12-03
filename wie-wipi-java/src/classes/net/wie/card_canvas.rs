use alloc::{boxed::Box, vec, vec::Vec};

use jvm::{ClassInstance, ClassInstanceRef, Jvm, Result as JvmResult};
use jvm_class_proto::{JavaFieldProto, JavaMethodProto};
use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};
use wie_midp::classes::{
    javax::microedition::lcdui::{Canvas as MidpCanvas, Graphics as MidpGraphics},
    net::wie::MIDPKeyCode,
};

use crate::classes::org::kwis::msp::{lcdui::Card, lwc::AnnunciatorComponent};

#[repr(i32)]
#[allow(clippy::upper_case_acronyms, non_camel_case_types)]
#[derive(Copy, Clone)]
pub enum WIPIKeyCode {
    UP = -1,
    DOWN = -2,
    LEFT = -3,
    RIGHT = -4,
    FIRE = -5, // Ok
    LEFT_SOFT_KEY = -6,
    RIGHT_SOFT_KEY = -7,
    CLEAR = -16,
    CALL = -10,
    HANGUP = -11,
    VOLUME_UP = -13,
    VOLUME_DOWN = -14,

    NUM0 = 48,
    NUM1 = 49,
    NUM2 = 50,
    NUM3 = 51,
    NUM4 = 52,
    NUM5 = 53,
    NUM6 = 54,
    NUM7 = 55,
    NUM8 = 56,
    NUM9 = 57,
    HASH = 35, // #
    STAR = 42, // *
}

impl WIPIKeyCode {
    pub fn from_raw(value: i32) -> Option<Self> {
        Some(match value {
            x if x == Self::UP as i32 => Self::UP,
            x if x == Self::DOWN as i32 => Self::DOWN,
            x if x == Self::LEFT as i32 => Self::LEFT,
            x if x == Self::RIGHT as i32 => Self::RIGHT,
            x if x == Self::FIRE as i32 => Self::FIRE,
            x if x == Self::LEFT_SOFT_KEY as i32 => Self::LEFT_SOFT_KEY,
            x if x == Self::RIGHT_SOFT_KEY as i32 => Self::RIGHT_SOFT_KEY,
            x if x == Self::CLEAR as i32 => Self::CLEAR,
            x if x == Self::CALL as i32 => Self::CALL,
            x if x == Self::HANGUP as i32 => Self::HANGUP,
            x if x == Self::VOLUME_UP as i32 => Self::VOLUME_UP,
            x if x == Self::VOLUME_DOWN as i32 => Self::VOLUME_DOWN,
            x if x == Self::NUM0 as i32 => Self::NUM0,
            x if x == Self::NUM1 as i32 => Self::NUM1,
            x if x == Self::NUM2 as i32 => Self::NUM2,
            x if x == Self::NUM3 as i32 => Self::NUM3,
            x if x == Self::NUM4 as i32 => Self::NUM4,
            x if x == Self::NUM5 as i32 => Self::NUM5,
            x if x == Self::NUM6 as i32 => Self::NUM6,
            x if x == Self::NUM7 as i32 => Self::NUM7,
            x if x == Self::NUM8 as i32 => Self::NUM8,
            x if x == Self::NUM9 as i32 => Self::NUM9,
            x if x == Self::HASH as i32 => Self::HASH,
            x if x == Self::STAR as i32 => Self::STAR,
            _ => return None,
        })
    }

    pub fn from_midp_raw(keycode: i32) -> i32 {
        match MIDPKeyCode::from_raw(keycode) {
            Some(MIDPKeyCode::UP) => Self::UP as i32,
            Some(MIDPKeyCode::DOWN) => Self::DOWN as i32,
            Some(MIDPKeyCode::LEFT) => Self::LEFT as i32,
            Some(MIDPKeyCode::RIGHT) => Self::RIGHT as i32,
            Some(MIDPKeyCode::FIRE) => Self::FIRE as i32,
            Some(MIDPKeyCode::LEFT_SOFT_KEY) => Self::LEFT_SOFT_KEY as i32,
            Some(MIDPKeyCode::RIGHT_SOFT_KEY) => Self::RIGHT_SOFT_KEY as i32,
            Some(MIDPKeyCode::CLEAR) => Self::CLEAR as i32,
            Some(MIDPKeyCode::CALL) => Self::CALL as i32,
            Some(MIDPKeyCode::HANGUP) => Self::HANGUP as i32,
            Some(MIDPKeyCode::VOLUME_UP) => Self::VOLUME_UP as i32,
            Some(MIDPKeyCode::VOLUME_DOWN) => Self::VOLUME_DOWN as i32,
            Some(MIDPKeyCode::KEY_NUM0) => Self::NUM0 as i32,
            Some(MIDPKeyCode::KEY_NUM1) => Self::NUM1 as i32,
            Some(MIDPKeyCode::KEY_NUM2) => Self::NUM2 as i32,
            Some(MIDPKeyCode::KEY_NUM3) => Self::NUM3 as i32,
            Some(MIDPKeyCode::KEY_NUM4) => Self::NUM4 as i32,
            Some(MIDPKeyCode::KEY_NUM5) => Self::NUM5 as i32,
            Some(MIDPKeyCode::KEY_NUM6) => Self::NUM6 as i32,
            Some(MIDPKeyCode::KEY_NUM7) => Self::NUM7 as i32,
            Some(MIDPKeyCode::KEY_NUM8) => Self::NUM8 as i32,
            Some(MIDPKeyCode::KEY_NUM9) => Self::NUM9 as i32,
            Some(MIDPKeyCode::KEY_POUND) => Self::HASH as i32,
            Some(MIDPKeyCode::KEY_STAR) => Self::STAR as i32,
            None => keycode,
        }
    }
}

// class net.wie.CardCanvas
pub struct CardCanvas;

impl CardCanvas {
    pub fn as_proto() -> WieJavaClassProto {
        WieJavaClassProto {
            name: "net/wie/CardCanvas",
            parent_class: Some("javax/microedition/lcdui/Canvas"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new("<init>", "()V", Self::init, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new(
                    "paint",
                    "(Ljavax/microedition/lcdui/Graphics;)V",
                    Self::paint,
                    MethodAccessFlags::PROTECTED,
                ),
                JavaMethodProto::new("keyPressed", "(I)V", Self::key_pressed, MethodAccessFlags::PROTECTED),
                JavaMethodProto::new("keyRepeated", "(I)V", Self::key_repeated, MethodAccessFlags::PROTECTED),
                JavaMethodProto::new("keyReleased", "(I)V", Self::key_released, MethodAccessFlags::PROTECTED),
                JavaMethodProto::new("pushCard", "(Lorg/kwis/msp/lcdui/Card;)V", Self::push_card, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("popCard", "()Lorg/kwis/msp/lcdui/Card;", Self::pop_card, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("removeCard", "(Lorg/kwis/msp/lcdui/Card;)Z", Self::remove_card, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("countCard", "()I", Self::count_card, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("removeAllCards", "()V", Self::remove_all_cards, MethodAccessFlags::PUBLIC),
                // wie private
                JavaMethodProto::new("handleNotifyEvent", "(III)V", Self::handle_notify_event, MethodAccessFlags::PROTECTED),
            ],
            fields: vec![
                JavaFieldProto::new("cards", "Ljava/util/Vector;", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("held", "Ljavax/microedition/lcdui/Graphics;", FieldAccessFlags::PRIVATE),
            ],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    async fn init(jvm: &Jvm, _context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("net.wie.CardCanvas::<init>({this:?})");

        let _: () = jvm.invoke_special(&this, "javax/microedition/lcdui/Canvas", "<init>", "()V", ()).await?;

        let _: () = jvm
            .invoke_virtual(&this, "javax/microedition/lcdui/Canvas", "setFullScreenMode", "(Z)V", (true,))
            .await?;

        let cards = jvm.new_class("java/util/Vector", "()V", ()).await?;
        jvm.put_field(&mut this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;", cards)
            .await?;

        Ok(())
    }

    async fn paint(
        jvm: &Jvm,
        _context: &mut WieJvmContext,
        mut this: ClassInstanceRef<Self>,
        mut g: ClassInstanceRef<MidpGraphics>,
    ) -> JvmResult<()> {
        tracing::debug!("net.wie.CardCanvas::paint({this:?}, {g:?})");

        let screen = MidpGraphics::image(jvm, &mut g).await?;

        // The clip Display set is the repaint area; the per-card reset below would widen it back
        // to the whole screen, so keep it (absolute coordinates) and re-apply it inside each card.
        let clip_x: i32 = jvm.get_field(&g, "javax/microedition/lcdui/Graphics", "clipX", "I").await?;
        let clip_y: i32 = jvm.get_field(&g, "javax/microedition/lcdui/Graphics", "clipY", "I").await?;
        let clip_width: i32 = jvm.get_field(&g, "javax/microedition/lcdui/Graphics", "clipWidth", "I").await?;
        let clip_height: i32 = jvm.get_field(&g, "javax/microedition/lcdui/Graphics", "clipHeight", "I").await?;

        let mut graphics = jvm
            .new_class("org/kwis/msp/lcdui/Graphics", "(Ljavax/microedition/lcdui/Graphics;)V", (g,))
            .await?;

        let cards: Box<dyn ClassInstance> = jvm.get_field(&this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;").await?;
        let length: i32 = jvm.invoke_virtual(&cards, "java/util/Vector", "size", "()I", ()).await?;

        // An opaque card hides every card under it that it covers, and those are not painted at all:
        // a title may leave such a card in a state its paint() cannot survive (aa3fcba4598b nulls its
        // logo card's image array, then pushes the game card over it), and an exception from it would
        // abort the loop before the card on top is drawn.
        let mut stack: Vec<(Box<dyn ClassInstance>, [i32; 4], bool)> = Vec::with_capacity(length as usize);
        for i in 0..length {
            let card: Box<dyn ClassInstance> = jvm
                .invoke_virtual(&cards, "java/util/Vector", "elementAt", "(I)Ljava/lang/Object;", (i,))
                .await?;
            let x: i32 = jvm.invoke_virtual(&card, "org/kwis/msp/lcdui/Card", "getX", "()I", ()).await?;
            let y: i32 = jvm.invoke_virtual(&card, "org/kwis/msp/lcdui/Card", "getY", "()I", ()).await?;
            let w: i32 = jvm.invoke_virtual(&card, "org/kwis/msp/lcdui/Card", "getWidth", "()I", ()).await?;
            let h: i32 = jvm.invoke_virtual(&card, "org/kwis/msp/lcdui/Card", "getHeight", "()I", ()).await?;
            let transparent: bool = jvm.get_field(&card, "org/kwis/msp/lcdui/Card", "transparent", "Z").await?;
            stack.push((card, [x, y, w, h], transparent));
        }

        // A title may keep the Graphics its paint() was handed and draw with it after paint() returns
        // — 145f760b2f4a draws every frame that way. `g` is the display's and is back at the top of
        // the screen by then, so under a shown status strip that picture landed on the strip's rows
        // and left as many rows empty at the bottom. Such a Graphics is moved onto a context of the
        // canvas's own, set again at every paint to the origin of the card on top — a card that
        // moves itself (e538cbb4e687) takes it along. Everything else stays as it was through `g`:
        // while the cards paint it carries the repaint clip (4d6f8e78cf92 draws inside paint() with
        // the Graphics kept from its first one, and that clip is what keeps its background off the
        // strip's rows), afterwards none (6eb93824daf8 moves the origin back to the top of the
        // screen itself and draws there). Only once a card sits off the screen's origin under a
        // shown strip: until then `g` is already where the card is.
        let strip = AnnunciatorComponent::shown_height(jvm).await?;
        let mut held: ClassInstanceRef<MidpGraphics> = jvm
            .get_field(&this, "net/wie/CardCanvas", "held", "Ljavax/microedition/lcdui/Graphics;")
            .await?;
        let top = stack.last().map(|(_, [x, y, _, _], _)| (*x, *y)).unwrap_or((0, 0));
        if held.is_null() && strip > 0 && top != (0, 0) {
            held = jvm
                .new_class(
                    "javax/microedition/lcdui/Graphics",
                    "(Ljavax/microedition/lcdui/Image;)V",
                    (screen.clone(),),
                )
                .await?
                .into();
            jvm.put_field(
                &mut this,
                "net/wie/CardCanvas",
                "held",
                "Ljavax/microedition/lcdui/Graphics;",
                held.clone(),
            )
            .await?;
        }
        if !held.is_null() {
            Self::aim(jvm, &held, top).await?;
            let _: () = jvm
                .invoke_virtual(
                    &held,
                    "javax/microedition/lcdui/Graphics",
                    "clipRect",
                    "(IIII)V",
                    (clip_x - top.0, clip_y - top.1, clip_width, clip_height),
                )
                .await?;
        }

        for (i, (card, [x, y, w, h], _)) in stack.iter().enumerate() {
            let covered = stack[i + 1..]
                .iter()
                .any(|(_, [ox, oy, ow, oh], transparent)| !transparent && *ox <= *x && *oy <= *y && ox + ow >= x + w && oy + oh >= y + h);
            if covered {
                continue;
            }
            let (x, y) = (*x, *y);

            let _: () = jvm.invoke_virtual(&graphics, "org/kwis/msp/lcdui/Graphics", "reset", "()V", ()).await?;
            let _: () = jvm
                .invoke_virtual(&graphics, "org/kwis/msp/lcdui/Graphics", "translate", "(II)V", (x, y))
                .await?;
            let _: () = jvm
                .invoke_virtual(
                    &graphics,
                    "org/kwis/msp/lcdui/Graphics",
                    "clipRect",
                    "(IIII)V",
                    (clip_x - x, clip_y - y, clip_width, clip_height),
                )
                .await?;

            let paint_result: JvmResult<()> = jvm
                .invoke_virtual(
                    card,
                    "org/kwis/msp/lcdui/Card",
                    "paint",
                    "(Lorg/kwis/msp/lcdui/Graphics;)V",
                    (graphics.clone(),),
                )
                .await;
            let reset_result: JvmResult<()> = jvm.invoke_virtual(&graphics, "org/kwis/msp/lcdui/Graphics", "reset", "()V", ()).await;
            paint_result?;
            reset_result?;
        }
        if !held.is_null() {
            Self::aim(jvm, &held, top).await?;
            jvm.put_field(
                &mut graphics,
                "org/kwis/msp/lcdui/Graphics",
                "midpGraphics",
                "Ljavax/microedition/lcdui/Graphics;",
                held,
            )
            .await?;
        }

        // The status strip takes its rows only while no card's own area starts above its bottom: a
        // card made before show() begins at the top of the screen and those rows are its picture
        // (2cbd63e4427a).
        if strip > 0 && stack.iter().all(|(_, [_, y, _, _], _)| *y >= strip) {
            AnnunciatorComponent::paint(jvm, &screen, strip).await?;
        }

        Ok(())
    }

    // Resets `held` and puts its origin at `origin`.
    async fn aim(jvm: &Jvm, held: &ClassInstanceRef<MidpGraphics>, origin: (i32, i32)) -> JvmResult<()> {
        let _: () = jvm.invoke_virtual(held, "javax/microedition/lcdui/Graphics", "reset", "()V", ()).await?;
        jvm.invoke_virtual(held, "javax/microedition/lcdui/Graphics", "translate", "(II)V", origin)
            .await
    }

    async fn key_pressed(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, key_code: i32) -> JvmResult<()> {
        tracing::debug!("net.wie.CardCanvas::keyPressed({this:?}, {key_code})");

        let key_code = WIPIKeyCode::from_midp_raw(key_code);

        let cards: Box<dyn ClassInstance> = jvm.get_field(&this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;").await?;
        let length = jvm.invoke_virtual(&cards, "java/util/Vector", "size", "()I", ()).await?;

        for i in (0..length).rev() {
            let card: Box<dyn ClassInstance> = jvm
                .invoke_virtual(&cards, "java/util/Vector", "elementAt", "(I)Ljava/lang/Object;", (i,))
                .await?;
            let propagate: bool = jvm
                .invoke_virtual(&card, "org/kwis/msp/lcdui/Card", "keyNotify", "(II)Z", (1i32, key_code))
                .await?;

            if !propagate {
                break;
            }
        }

        Ok(())
    }

    async fn key_repeated(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, key_code: i32) -> JvmResult<()> {
        tracing::debug!("net.wie.CardCanvas::keyRepeated({this:?}, {key_code})");

        let key_code = WIPIKeyCode::from_midp_raw(key_code);

        let cards: Box<dyn ClassInstance> = jvm.get_field(&this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;").await?;
        let length = jvm.invoke_virtual(&cards, "java/util/Vector", "size", "()I", ()).await?;

        for i in (0..length).rev() {
            let card: Box<dyn ClassInstance> = jvm
                .invoke_virtual(&cards, "java/util/Vector", "elementAt", "(I)Ljava/lang/Object;", (i,))
                .await?;
            let propagate: bool = jvm
                .invoke_virtual(&card, "org/kwis/msp/lcdui/Card", "keyNotify", "(II)Z", (3i32, key_code))
                .await?;

            if !propagate {
                break;
            }
        }

        Ok(())
    }

    async fn key_released(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, key_code: i32) -> JvmResult<()> {
        tracing::debug!("net.wie.CardCanvas::keyReleased({this:?}, {key_code})");

        let key_code = WIPIKeyCode::from_midp_raw(key_code);

        let cards: Box<dyn ClassInstance> = jvm.get_field(&this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;").await?;
        let length = jvm.invoke_virtual(&cards, "java/util/Vector", "size", "()I", ()).await?;

        for i in (0..length).rev() {
            let card: Box<dyn ClassInstance> = jvm
                .invoke_virtual(&cards, "java/util/Vector", "elementAt", "(I)Ljava/lang/Object;", (i,))
                .await?;
            let propagate: bool = jvm
                .invoke_virtual(&card, "org/kwis/msp/lcdui/Card", "keyNotify", "(II)Z", (2i32, key_code))
                .await?;

            if !propagate {
                break;
            }
        }

        Ok(())
    }

    async fn push_card(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>, c: ClassInstanceRef<Card>) -> JvmResult<()> {
        tracing::debug!("net.wie.CardCanvas::pushCard({this:?}, {c:?})");

        if c.is_null() {
            return Ok(());
        }

        let cards: Box<dyn ClassInstance> = jvm.get_field(&this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;").await?;
        let canvas: ClassInstanceRef<MidpCanvas> = jvm
            .get_field(&c, "org/kwis/msp/lcdui/Card", "canvas", "Ljavax/microedition/lcdui/Canvas;")
            .await?;
        let index: i32 = jvm
            .invoke_virtual(&cards, "java/util/Vector", "indexOf", "(Ljava/lang/Object;)I", (c.clone(),))
            .await?;
        if !canvas.is_null() || index >= 0 {
            return Ok(());
        }

        let _: () = jvm
            .invoke_virtual(&cards, "java/util/Vector", "addElement", "(Ljava/lang/Object;)V", (c.clone(),))
            .await?;

        let _: () = jvm
            .invoke_virtual(
                &c,
                "org/kwis/msp/lcdui/Card",
                "setCanvas",
                "(Ljavax/microedition/lcdui/Canvas;)V",
                (this.clone(),),
            )
            .await?;
        let _: () = jvm.invoke_virtual(&c, "org/kwis/msp/lcdui/Card", "showNotify", "(Z)V", (true,)).await?;

        let _: () = jvm.invoke_virtual(&this, "javax/microedition/lcdui/Canvas", "repaint", "()V", ()).await?;

        Ok(())
    }

    async fn pop_card(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<ClassInstanceRef<Card>> {
        tracing::debug!("net.wie.CardCanvas::popCard({this:?})");

        let cards: Box<dyn ClassInstance> = jvm.get_field(&this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;").await?;
        let length: i32 = jvm.invoke_virtual(&cards, "java/util/Vector", "size", "()I", ()).await?;
        if length == 0 {
            return Ok(None.into());
        }

        let card: ClassInstanceRef<Card> = jvm
            .invoke_virtual(&cards, "java/util/Vector", "elementAt", "(I)Ljava/lang/Object;", (length - 1,))
            .await?;
        let _: () = jvm
            .invoke_virtual(&card, "org/kwis/msp/lcdui/Card", "showNotify", "(Z)V", (false,))
            .await?;
        let _: ClassInstanceRef<Card> = jvm
            .invoke_virtual(&cards, "java/util/Vector", "remove", "(I)Ljava/lang/Object;", (length - 1,))
            .await?;
        let _: () = jvm
            .invoke_virtual(
                &card,
                "org/kwis/msp/lcdui/Card",
                "setCanvas",
                "(Ljavax/microedition/lcdui/Canvas;)V",
                (None,),
            )
            .await?;
        let _: () = jvm.invoke_virtual(&this, "javax/microedition/lcdui/Canvas", "repaint", "()V", ()).await?;

        Ok(card)
    }

    async fn remove_card(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>, card: ClassInstanceRef<Card>) -> JvmResult<bool> {
        tracing::debug!("net.wie.CardCanvas::removeCard({this:?}, {card:?})");

        if card.is_null() {
            return Ok(false);
        }

        let cards: Box<dyn ClassInstance> = jvm.get_field(&this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;").await?;
        let index: i32 = jvm
            .invoke_virtual(&cards, "java/util/Vector", "indexOf", "(Ljava/lang/Object;)I", (card.clone(),))
            .await?;
        if index < 0 {
            return Ok(false);
        }

        let _: () = jvm
            .invoke_virtual(&card, "org/kwis/msp/lcdui/Card", "showNotify", "(Z)V", (false,))
            .await?;
        let _: bool = jvm
            .invoke_virtual(&cards, "java/util/Vector", "removeElement", "(Ljava/lang/Object;)Z", (card.clone(),))
            .await?;
        let _: () = jvm
            .invoke_virtual(
                &card,
                "org/kwis/msp/lcdui/Card",
                "setCanvas",
                "(Ljavax/microedition/lcdui/Canvas;)V",
                (None,),
            )
            .await?;
        let _: () = jvm.invoke_virtual(&this, "javax/microedition/lcdui/Canvas", "repaint", "()V", ()).await?;

        Ok(true)
    }

    async fn count_card(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::debug!("net.wie.CardCanvas::countCard({this:?})");

        let cards: Box<dyn ClassInstance> = jvm.get_field(&this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;").await?;
        jvm.invoke_virtual(&cards, "java/util/Vector", "size", "()I", ()).await
    }

    async fn remove_all_cards(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("net.wie.CardCanvas::removeAllCards");

        let cards: Box<dyn ClassInstance> = jvm.get_field(&this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;").await?;
        let length = jvm.invoke_virtual(&cards, "java/util/Vector", "size", "()I", ()).await?;

        for i in 0..length {
            let card: Box<dyn ClassInstance> = jvm
                .invoke_virtual(&cards, "java/util/Vector", "elementAt", "(I)Ljava/lang/Object;", (i,))
                .await?;
            let _: () = jvm
                .invoke_virtual(&card, "org/kwis/msp/lcdui/Card", "showNotify", "(Z)V", (false,))
                .await?;
            let _: () = jvm
                .invoke_virtual(
                    &card,
                    "org/kwis/msp/lcdui/Card",
                    "setCanvas",
                    "(Ljavax/microedition/lcdui/Canvas;)V",
                    (None,),
                )
                .await?;
        }

        let _: () = jvm.invoke_virtual(&cards, "java/util/Vector", "removeAllElements", "()V", ()).await?;
        if length != 0 {
            let _: () = jvm.invoke_virtual(&this, "javax/microedition/lcdui/Canvas", "repaint", "()V", ()).await?;
        }

        Ok(())
    }

    async fn handle_notify_event(
        jvm: &Jvm,
        _context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        r#type: i32,
        param1: i32,
        param2: i32,
    ) -> JvmResult<()> {
        tracing::debug!("net.wie.CardCanvas::handleNotifyEvent({this:?}, {type}, {param1}, {param2})");

        let cards: Box<dyn ClassInstance> = jvm.get_field(&this, "net/wie/CardCanvas", "cards", "Ljava/util/Vector;").await?;
        let length: i32 = jvm.invoke_virtual(&cards, "java/util/Vector", "size", "()I", ()).await?;
        if length == 0 {
            return Ok(());
        }
        let top_card: Box<dyn ClassInstance> = jvm
            .invoke_virtual(&cards, "java/util/Vector", "elementAt", "(I)Ljava/lang/Object;", (length - 1,))
            .await?;

        let _: () = jvm
            .invoke_virtual(&top_card, "org/kwis/msp/lcdui/Card", "notifyEvent", "(III)V", (r#type, param1, param2))
            .await?;

        Ok(())
    }
}
