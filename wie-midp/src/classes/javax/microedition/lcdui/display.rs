use alloc::{
    boxed::Box,
    string::{String as RustString, ToString},
    vec,
    vec::Vec,
};

use jvm::{ClassInstance, ClassInstanceRef, JavaError, JavaValue, Jvm, Result as JvmResult, runtime::JavaLangString};
use jvm_class_proto::{JavaFieldProto, JavaMethodProto};
use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};
use rustjava_runtime::classes::java::lang::{Runnable, String as JavaString};

use wie_backend::{Event, text_layout::wrap};
use wie_jvm_support::{JvmSupport, WieJavaClassProto, WieJvmContext};

use crate::classes::javax::microedition::{
    lcdui::{Alert, Displayable, Graphics, Image, Item, Ticker},
    midlet::MIDlet,
};

const FONT_HEIGHT: i32 = 12;
const TITLE_HORIZONTAL_PADDING: i32 = 4;
const TITLE_VERTICAL_PADDING: i32 = 2;
const TICKER_HEIGHT: i32 = 16;
const TICKER_INTERVAL_MS: u64 = 100;
// fork: upstream makes the command band 16 on an SKVM Canvas (#1581). Ours is 18 everywhere — the height a
// Canvas with commands reports is what the support list was measured with.
const SOFTKEY_HEIGHT: i32 = 18;
// Full mark-and-sweep cost ~10ms per paint on 배틀몬스터's heap, a fifth of its frame budget.
// Garbage now lives up to this long; before upstream `95555afe` it lived until the guest called gc().
const GC_INTERVAL_MS: i64 = 1000;
// A heavy heap makes each collection cost more, and every task stops for it: two SKT titles paid
// 91 and 165ms per collection, 15% of the wall clock at one a second. The next collection waits
// until the last one's cost is at most this fraction of the time between them.
const GC_COST_SHARE: i64 = 20;
// The longest a key waits for the other guest threads to reach a host call (handleKeyEvent).
const KEY_WAITS_FOR_GUEST_MS: u32 = 250;

const TITLE_BACKGROUND: i32 = 0x263746;
const WHITE: i32 = 0xffffff;

const LEFT_TOP: i32 = 4 | 16;

struct ChromeLayout {
    content_width: i32,
    content_height: i32,
    content_x: i32,
    content_y: i32,
    title_height: i32,
    title_lines: Vec<RustString>,
    ticker_y: i32,
    ticker_height: i32,
    softkey_y: i32,
    softkey_height: i32,
}

// class javax.microedition.lcdui.Display
pub struct Display;

impl Display {
    pub fn as_proto() -> WieJavaClassProto {
        WieJavaClassProto {
            name: "javax/microedition/lcdui/Display",
            parent_class: Some("java/lang/Object"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new("<clinit>", "()V", Self::cl_init, MethodAccessFlags::STATIC),
                JavaMethodProto::new("<init>", "()V", Self::init, MethodAccessFlags::empty()),
                JavaMethodProto::new(
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    Self::set_current,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new(
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Alert;Ljavax/microedition/lcdui/Displayable;)V",
                    Self::set_current_alert,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new(
                    "getCurrent",
                    "()Ljavax/microedition/lcdui/Displayable;",
                    Self::get_current,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new("getWidth", "()I", Self::get_width, MethodAccessFlags::empty()),
                JavaMethodProto::new("getHeight", "()I", Self::get_height, MethodAccessFlags::empty()),
                JavaMethodProto::new("callSerially", "(Ljava/lang/Runnable;)V", Self::call_serially, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("vibrate", "(I)Z", Self::vibrate, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("isColor", "()Z", Self::is_color, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("flashBacklight", "(I)Z", Self::flash_backlight, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("numAlphaLevels", "()I", Self::num_alpha_levels, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("numColors", "()I", Self::num_colors, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getColor", "(I)I", Self::get_color, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getBorderStyle", "(Z)I", Self::get_border_style, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getBestImageWidth", "(I)I", Self::get_best_image_width, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getBestImageHeight", "(I)I", Self::get_best_image_height, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new(
                    "setCurrentItem",
                    "(Ljavax/microedition/lcdui/Item;)V",
                    Self::set_current_item,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new(
                    "getDisplay",
                    "(Ljavax/microedition/midlet/MIDlet;)Ljavax/microedition/lcdui/Display;",
                    Self::get_display,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
                // wie private methods...
                JavaMethodProto::new(
                    "transition",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    Self::transition,
                    MethodAccessFlags::empty(),
                ),
                JavaMethodProto::new("alertChanged", "()V", Self::alert_changed, MethodAccessFlags::empty()),
                JavaMethodProto::new("tickerChanged", "()V", Self::ticker_changed, MethodAccessFlags::empty()),
                JavaMethodProto::new(
                    "getVisibleTicker",
                    "()Ljavax/microedition/lcdui/Ticker;",
                    Self::visible_ticker,
                    MethodAccessFlags::empty(),
                ),
                JavaMethodProto::new(
                    "getScreenGraphics",
                    "()Ljavax/microedition/lcdui/Graphics;",
                    Self::screen_graphics,
                    MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new(
                    "getContentHeight",
                    "(Ljavax/microedition/lcdui/Displayable;II)I",
                    Self::get_content_height,
                    MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new("serviceRepaints", "()V", Self::service_repaints, MethodAccessFlags::empty()),
                JavaMethodProto::new("handlePaintEvent", "()V", Self::handle_paint_event, MethodAccessFlags::empty()),
                JavaMethodProto::new("handleKeyEvent", "(II)V", Self::handle_key_event, MethodAccessFlags::empty()),
                JavaMethodProto::new("handleNotifyEvent", "(III)V", Self::handle_notify_event, MethodAccessFlags::empty()),
                JavaMethodProto::new("handleAlertTimeout", "(I)V", Self::handle_alert_timeout, MethodAccessFlags::empty()),
                JavaMethodProto::new("handleTickerTick", "(I)V", Self::handle_ticker_tick, MethodAccessFlags::empty()),
                JavaMethodProto::new("setFullscreen", "(Z)V", Self::set_fullscreen, MethodAccessFlags::empty()),
                JavaMethodProto::new("repaint", "(IIII)V", Self::repaint, MethodAccessFlags::empty()),
                JavaMethodProto::new("disablePaint", "()V", Self::disable_paint, MethodAccessFlags::empty()),
            ],
            fields: vec![
                JavaFieldProto::new("isInFullScreenMode", "Z", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("currentDisplayable", "Ljavax/microedition/lcdui/Displayable;", FieldAccessFlags::PRIVATE),
                // The Canvas whose hideNotify is running, so a switch made from inside it does not call it again.
                JavaFieldProto::new("hidingDisplayable", "Ljavax/microedition/lcdui/Displayable;", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new(
                    "screenImage",
                    "Ljavax/microedition/lcdui/Image;",
                    FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC,
                ),
                JavaFieldProto::new(
                    "screenGraphics",
                    "Ljavax/microedition/lcdui/Graphics;",
                    FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC,
                ),
                JavaFieldProto::new("width", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("height", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("paintDisabled", "Z", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("repaintPending", "Z", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("paintingThread", "Ljava/lang/Thread;", FieldAccessFlags::PRIVATE),
                // Union of the areas passed to repaint() since the last paint, as left/top/right/bottom.
                // Empty (right <= left) means «no area recorded» and paints the whole content area.
                JavaFieldProto::new("dirtyLeft", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("dirtyTop", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("dirtyRight", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("dirtyBottom", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("lastGcMillis", "J", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("lastGcCostMillis", "J", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("alertGeneration", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("tickerGeneration", "I", FieldAccessFlags::PRIVATE),
            ],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    async fn cl_init(jvm: &Jvm, context: &mut WieJvmContext) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::<clinit>()");

        // Vendor APIs can access the shared screen before a MIDlet is constructed.
        let (width, height) = {
            let platform = context.system().platform();
            let screen = platform.screen();
            // the title's units: a host screen at a render scale is that many pixels a unit
            let scale = context.system().render_scale();
            ((screen.width() / scale) as i32, (screen.height() / scale) as i32)
        };

        let screen_image: Box<dyn ClassInstance> = jvm
            .invoke_static(
                "javax/microedition/lcdui/Image",
                "createImage",
                "(II)Ljavax/microedition/lcdui/Image;",
                (width, height),
            )
            .await?;
        let screen_graphics: ClassInstanceRef<Graphics> = jvm
            .invoke_virtual(
                &screen_image,
                "javax/microedition/lcdui/Image",
                "getGraphics",
                "()Ljavax/microedition/lcdui/Graphics;",
                (),
            )
            .await?;

        jvm.put_static_field(
            "javax/microedition/lcdui/Display",
            "screenImage",
            "Ljavax/microedition/lcdui/Image;",
            screen_image,
        )
        .await?;
        jvm.put_static_field(
            "javax/microedition/lcdui/Display",
            "screenGraphics",
            "Ljavax/microedition/lcdui/Graphics;",
            screen_graphics,
        )
        .await?;

        Ok(())
    }

    async fn init(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::<init>({this:?})");

        let _: () = jvm.invoke_special(&this, "java/lang/Object", "<init>", "()V", ()).await?;
        let (width, height) = {
            let platform = context.system().platform();
            let screen = platform.screen();
            // the title's units: a host screen at a render scale is that many pixels a unit
            let scale = context.system().render_scale();
            ((screen.width() / scale) as i32, (screen.height() / scale) as i32)
        };
        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "width", "I", width).await?;
        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "height", "I", height)
            .await?;

        Ok(())
    }

    async fn get_content_height(
        jvm: &Jvm,
        context: &mut WieJvmContext,
        displayable: ClassInstanceRef<Displayable>,
        width: i32,
        height: i32,
    ) -> JvmResult<i32> {
        tracing::debug!("javax.microedition.lcdui.Display::getContentHeight({displayable:?}, {width}, {height})");

        let layout = Self::chrome_layout(jvm, context, &displayable, width, height).await?;
        Ok(layout.content_height)
    }

    async fn chrome_layout(
        jvm: &Jvm,
        context: &mut WieJvmContext,
        displayable: &ClassInstanceRef<Displayable>,
        width: i32,
        height: i32,
    ) -> JvmResult<ChromeLayout> {
        let width = width.max(0);
        let height = height.max(0);
        let fullscreen: bool = jvm
            .invoke_virtual(displayable, "javax/microedition/lcdui/Displayable", "isFullScreen", "()Z", ())
            .await?;
        if fullscreen {
            return Ok(ChromeLayout {
                content_x: 0,
                content_y: 0,
                content_width: width,
                content_height: height,
                title_height: 0,
                title_lines: Vec::new(),
                ticker_y: 0,
                ticker_height: 0,
                softkey_y: height,
                softkey_height: 0,
            });
        }

        let command_count: i32 = jvm
            .invoke_virtual(displayable, "javax/microedition/lcdui/Displayable", "getCommandCount", "()I", ())
            .await?;
        let ticker: ClassInstanceRef<Ticker> = jvm
            .invoke_virtual(
                displayable,
                "javax/microedition/lcdui/Displayable",
                "getTicker",
                "()Ljavax/microedition/lcdui/Ticker;",
                (),
            )
            .await?;
        let title: ClassInstanceRef<JavaString> = jvm
            .invoke_virtual(
                displayable,
                "javax/microedition/lcdui/Displayable",
                "getTitle",
                "()Ljava/lang/String;",
                (),
            )
            .await?;
        let title_lines = if title.is_null() {
            Vec::new()
        } else {
            let title = JavaLangString::to_rust_string(jvm, &title).await?;
            wrap(
                context.system().platform().font(),
                &title,
                10.0,
                Some((width - TITLE_HORIZONTAL_PADDING * 2).max(1)),
            )
        };

        let softkey_height = if command_count > 0 { SOFTKEY_HEIGHT.min(height) } else { 0 };
        let ticker_height = if ticker.is_null() {
            0
        } else {
            TICKER_HEIGHT.min((height - softkey_height).max(0))
        };
        let desired_title_height = if title_lines.is_empty() {
            0
        } else {
            title_lines.len() as i32 * FONT_HEIGHT + TITLE_VERTICAL_PADDING * 2
        };
        let title_height = desired_title_height.min((height - softkey_height - ticker_height).max(0));
        let content_y = title_height + ticker_height;
        let content_height = (height - content_y - softkey_height).max(0);

        Ok(ChromeLayout {
            content_x: 0,
            content_y,
            content_width: width,
            content_height,
            title_height,
            title_lines,
            ticker_y: title_height,
            ticker_height,
            softkey_y: height - softkey_height,
            softkey_height,
        })
    }

    async fn get_width(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::debug!("javax.microedition.lcdui.Display::getWidth({this:?})");

        let width = jvm.get_field(&this, "javax/microedition/lcdui/Display", "width", "I").await?;

        Ok(width)
    }

    async fn get_height(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::debug!("javax.microedition.lcdui.Display::getHeight({this:?})");

        let height = jvm.get_field(&this, "javax/microedition/lcdui/Display", "height", "I").await?;

        Ok(height)
    }

    async fn call_serially(
        jvm: &Jvm,
        _context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        event: ClassInstanceRef<Runnable>,
    ) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::callSerially({this:?}, {event:?})");

        let event_queue: Box<dyn ClassInstance> = jvm
            .invoke_static("net/wie/EventQueue", "getEventQueue", "()Lnet/wie/EventQueue;", ())
            .await?;
        let _: () = jvm
            .invoke_virtual(&event_queue, "net/wie/EventQueue", "callSerially", "(Ljava/lang/Runnable;)V", (event,))
            .await?;

        Ok(())
    }

    async fn set_current(
        jvm: &Jvm,
        _context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        displayable: ClassInstanceRef<Displayable>,
    ) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::setCurrent({this:?}, {displayable:?})");

        if displayable.is_null() {
            return Ok(());
        }

        if jvm.is_instance(&**displayable, "javax/microedition/lcdui/Alert") {
            let current: ClassInstanceRef<Displayable> = jvm
                .get_field(
                    &this,
                    "javax/microedition/lcdui/Display",
                    "currentDisplayable",
                    "Ljavax/microedition/lcdui/Displayable;",
                )
                .await?;
            if !current.is_null() && jvm.is_instance(&**current, "javax/microedition/lcdui/Alert") {
                return Err(jvm
                    .exception("java/lang/IllegalArgumentException", "An Alert cannot follow an Alert")
                    .await);
            }
            let alert: ClassInstanceRef<Alert> = JavaValue::from(displayable.clone()).into();
            jvm.invoke_virtual::<_, ()>(
                &alert,
                "javax/microedition/lcdui/Alert",
                "setNextDisplayable",
                "(Ljavax/microedition/lcdui/Displayable;)V",
                (current,),
            )
            .await?;
        }

        jvm.invoke_virtual(
            &this,
            "javax/microedition/lcdui/Display",
            "transition",
            "(Ljavax/microedition/lcdui/Displayable;)V",
            (displayable,),
        )
        .await
    }

    async fn set_current_alert(
        jvm: &Jvm,
        _context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        alert: ClassInstanceRef<Alert>,
        next_displayable: ClassInstanceRef<Displayable>,
    ) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::setCurrent({this:?}, {alert:?}, {next_displayable:?})");

        if alert.is_null() || next_displayable.is_null() {
            return Err(jvm.exception("java/lang/NullPointerException", "Alert transition argument is null").await);
        }
        if jvm.is_instance(&**next_displayable, "javax/microedition/lcdui/Alert") {
            return Err(jvm
                .exception("java/lang/IllegalArgumentException", "An Alert cannot follow an Alert")
                .await);
        }

        jvm.invoke_virtual::<_, ()>(
            &alert,
            "javax/microedition/lcdui/Alert",
            "setNextDisplayable",
            "(Ljavax/microedition/lcdui/Displayable;)V",
            (next_displayable,),
        )
        .await?;
        let displayable: ClassInstanceRef<Displayable> = JavaValue::from(alert).into();
        jvm.invoke_virtual(
            &this,
            "javax/microedition/lcdui/Display",
            "transition",
            "(Ljavax/microedition/lcdui/Displayable;)V",
            (displayable,),
        )
        .await
    }

    async fn transition(
        jvm: &Jvm,
        context: &mut WieJvmContext,
        mut this: ClassInstanceRef<Self>,
        displayable: ClassInstanceRef<Displayable>,
    ) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::transition({this:?}, {displayable:?})");

        let alert_generation: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "alertGeneration", "I").await?;
        let alert_generation = alert_generation.wrapping_add(1);
        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "alertGeneration", "I", alert_generation)
            .await?;
        let ticker_generation: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "tickerGeneration", "I").await?;
        let ticker_generation = ticker_generation.wrapping_add(1);
        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "tickerGeneration", "I", ticker_generation)
            .await?;

        let old_displayable: ClassInstanceRef<Displayable> = jvm
            .get_field(
                &this,
                "javax/microedition/lcdui/Display",
                "currentDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
            )
            .await?;

        let same_displayable = !old_displayable.is_null() && !displayable.is_null() && old_displayable.identity() == displayable.identity();
        const CANVAS: &str = "javax/microedition/lcdui/Canvas";
        if !old_displayable.is_null() && !same_displayable && jvm.is_instance(&**old_displayable, CANVAS) {
            // A hideNotify that itself switches screens re-enters here with the same screen still current
            // (it recursed until the host stack overflowed). It is told once, and the switch it made
            // supersedes this one — the end upstream reaches by switching before the callback.
            let hiding: ClassInstanceRef<Displayable> = jvm
                .get_field(
                    &this,
                    "javax/microedition/lcdui/Display",
                    "hidingDisplayable",
                    "Ljavax/microedition/lcdui/Displayable;",
                )
                .await?;
            if hiding.is_null() || hiding.identity() != old_displayable.identity() {
                const HIDING: (&str, &str, &str) = (
                    "javax/microedition/lcdui/Display",
                    "hidingDisplayable",
                    "Ljavax/microedition/lcdui/Displayable;",
                );
                jvm.put_field(&mut this, HIDING.0, HIDING.1, HIDING.2, old_displayable.clone()).await?;
                let hidden: JvmResult<()> = jvm.invoke_virtual(&old_displayable, CANVAS, "hideNotify", "()V", ()).await;
                jvm.put_field(&mut this, HIDING.0, HIDING.1, HIDING.2, None).await?;
                hidden?;
                if !Self::is_current(jvm, &this, &old_displayable).await? {
                    return Ok(());
                }
            }
        }
        if !old_displayable.is_null() && !same_displayable {
            let _: () = jvm
                .invoke_virtual(
                    &old_displayable,
                    "javax/microedition/lcdui/Displayable",
                    "setDisplay",
                    "(Ljavax/microedition/lcdui/Display;)V",
                    (None,),
                )
                .await?;
        }

        jvm.put_field(
            &mut this,
            "javax/microedition/lcdui/Display",
            "currentDisplayable",
            "Ljavax/microedition/lcdui/Displayable;",
            displayable.clone(),
        )
        .await?;

        if displayable.is_null() {
            jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "isInFullScreenMode", "Z", false)
                .await?;
            let width: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "width", "I").await?;
            let height: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "height", "I").await?;
            return jvm
                .invoke_virtual(&this, "javax/microedition/lcdui/Display", "repaint", "(IIII)V", (0, 0, width, height))
                .await;
        }

        if !same_displayable {
            let _: () = jvm
                .invoke_virtual(
                    &displayable,
                    "javax/microedition/lcdui/Displayable",
                    "setDisplay",
                    "(Ljavax/microedition/lcdui/Display;)V",
                    (this.clone(),),
                )
                .await?;
        }

        // A title may set up its first frame here: 38277d63b0ba sets the counter its loading screen
        // keys on, and without the call it paints a null image and its game thread never wakes.
        if !same_displayable && jvm.is_instance(&**displayable, CANVAS) {
            let _: () = jvm.invoke_virtual(&displayable, CANVAS, "showNotify", "()V", ()).await?;
        }

        let fullscreen_mode: bool = jvm
            .invoke_virtual(&displayable, "javax/microedition/lcdui/Displayable", "isFullScreen", "()Z", ())
            .await?;
        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "isInFullScreenMode", "Z", fullscreen_mode)
            .await?;

        let width: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "width", "I").await?;
        let height: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "height", "I").await?;
        let notification_result: JvmResult<()> = jvm
            .invoke_virtual(&displayable, "javax/microedition/lcdui/Displayable", "notifySizeChanged", "()V", ())
            .await;
        let timer_result = Self::schedule_alert_timeout(jvm, context, this.clone(), alert_generation).await;
        let ticker_result = Self::schedule_ticker_tick(jvm, context, this.clone(), ticker_generation).await;
        let repaint_result: JvmResult<()> = jvm
            .invoke_virtual(&this, "javax/microedition/lcdui/Display", "repaint", "(IIII)V", (0, 0, width, height))
            .await;
        notification_result?;
        timer_result?;
        ticker_result?;
        repaint_result?;

        Ok(())
    }

    async fn is_current(jvm: &Jvm, this: &ClassInstanceRef<Self>, displayable: &ClassInstanceRef<Displayable>) -> JvmResult<bool> {
        let current: ClassInstanceRef<Displayable> = jvm
            .get_field(
                this,
                "javax/microedition/lcdui/Display",
                "currentDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
            )
            .await?;

        Ok(if current.is_null() || displayable.is_null() {
            current.is_null() && displayable.is_null()
        } else {
            current.identity() == displayable.identity()
        })
    }

    async fn schedule_alert_timeout(jvm: &Jvm, context: &mut WieJvmContext, this: ClassInstanceRef<Self>, generation: i32) -> JvmResult<()> {
        let current_generation: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "alertGeneration", "I").await?;
        if current_generation != generation {
            return Ok(());
        }

        let current: ClassInstanceRef<Displayable> = jvm
            .get_field(
                &this,
                "javax/microedition/lcdui/Display",
                "currentDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
            )
            .await?;
        if current.is_null() || !jvm.is_instance(&**current, "javax/microedition/lcdui/Alert") {
            return Ok(());
        }
        let attached_display: ClassInstanceRef<Display> = jvm
            .invoke_virtual(
                &current,
                "javax/microedition/lcdui/Displayable",
                "getDisplay",
                "()Ljavax/microedition/lcdui/Display;",
                (),
            )
            .await?;
        if attached_display.is_null() || attached_display.identity() != this.identity() {
            return Ok(());
        }

        let timeout: i32 = jvm
            .invoke_virtual(&current, "javax/microedition/lcdui/Alert", "getTimeout", "()I", ())
            .await?;
        if timeout <= 0 {
            return Ok(());
        }

        let due = context.system().platform().now() + timeout as u64;
        let timer_jvm = jvm.clone();
        context.system().event_queue().push(Event::timer(due, move || {
            let jvm = timer_jvm;
            async move {
                let result: JvmResult<()> = async {
                    let midlet: ClassInstanceRef<MIDlet> = jvm
                        .get_static_field("javax/microedition/midlet/MIDlet", "currentMIDlet", "Ljavax/microedition/midlet/MIDlet;")
                        .await?;
                    if midlet.is_null() {
                        return Ok(());
                    }

                    let display: ClassInstanceRef<Display> = jvm
                        .invoke_static(
                            "javax/microedition/lcdui/Display",
                            "getDisplay",
                            "(Ljavax/microedition/midlet/MIDlet;)Ljavax/microedition/lcdui/Display;",
                            (midlet,),
                        )
                        .await?;
                    jvm.invoke_virtual(&display, "javax/microedition/lcdui/Display", "handleAlertTimeout", "(I)V", (generation,))
                        .await
                }
                .await;

                match result {
                    Ok(()) => Ok(()),
                    Err(error) => Err(JvmSupport::to_wie_err(&jvm, error).await),
                }
            }
        }));

        Ok(())
    }

    async fn alert_changed(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::alertChanged({this:?})");

        let generation: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "alertGeneration", "I").await?;
        let generation = generation.wrapping_add(1);
        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "alertGeneration", "I", generation)
            .await?;
        Self::schedule_alert_timeout(jvm, context, this, generation).await
    }

    async fn visible_ticker(jvm: &Jvm, context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<ClassInstanceRef<Ticker>> {
        tracing::debug!("javax.microedition.lcdui.Display::getVisibleTicker({this:?})");

        let current: ClassInstanceRef<Displayable> = jvm
            .get_field(
                &this,
                "javax/microedition/lcdui/Display",
                "currentDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
            )
            .await?;
        if current.is_null() {
            return Ok(None.into());
        }
        let attached_display: ClassInstanceRef<Display> = jvm
            .invoke_virtual(
                &current,
                "javax/microedition/lcdui/Displayable",
                "getDisplay",
                "()Ljavax/microedition/lcdui/Display;",
                (),
            )
            .await?;
        if attached_display.is_null() || attached_display.identity() != this.identity() {
            return Ok(None.into());
        }

        let width: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "width", "I").await?;
        let height: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "height", "I").await?;
        let layout = Self::chrome_layout(jvm, context, &current, width, height).await?;
        if layout.ticker_height == 0 || layout.content_width == 0 {
            return Ok(None.into());
        }
        jvm.invoke_virtual(
            &current,
            "javax/microedition/lcdui/Displayable",
            "getTicker",
            "()Ljavax/microedition/lcdui/Ticker;",
            (),
        )
        .await
    }

    async fn ticker_changed(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::tickerChanged({this:?})");

        let generation: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "tickerGeneration", "I").await?;
        let generation = generation.wrapping_add(1);
        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "tickerGeneration", "I", generation)
            .await?;
        Self::schedule_ticker_tick(jvm, context, this, generation).await
    }

    async fn schedule_ticker_tick(jvm: &Jvm, context: &mut WieJvmContext, this: ClassInstanceRef<Self>, generation: i32) -> JvmResult<()> {
        if jvm
            .get_field::<i32>(&this, "javax/microedition/lcdui/Display", "tickerGeneration", "I")
            .await?
            != generation
        {
            return Ok(());
        }
        let ticker: ClassInstanceRef<Ticker> = jvm
            .invoke_virtual(
                &this,
                "javax/microedition/lcdui/Display",
                "getVisibleTicker",
                "()Ljavax/microedition/lcdui/Ticker;",
                (),
            )
            .await?;
        if ticker.is_null() {
            return Ok(());
        }
        let text: ClassInstanceRef<JavaString> = jvm
            .invoke_virtual(&ticker, "javax/microedition/lcdui/Ticker", "getString", "()Ljava/lang/String;", ())
            .await?;
        if JavaLangString::to_rust_string(jvm, &text).await?.is_empty() {
            return Ok(());
        }

        let due = context.system().platform().now() + TICKER_INTERVAL_MS;
        let timer_jvm = jvm.clone();
        context.system().event_queue().push(Event::timer(due, move || {
            let jvm = timer_jvm;
            async move {
                let result: JvmResult<()> = async {
                    let midlet: ClassInstanceRef<MIDlet> = jvm
                        .get_static_field("javax/microedition/midlet/MIDlet", "currentMIDlet", "Ljavax/microedition/midlet/MIDlet;")
                        .await?;
                    if midlet.is_null() {
                        return Ok(());
                    }
                    let display: ClassInstanceRef<Display> = jvm
                        .invoke_static(
                            "javax/microedition/lcdui/Display",
                            "getDisplay",
                            "(Ljavax/microedition/midlet/MIDlet;)Ljavax/microedition/lcdui/Display;",
                            (midlet,),
                        )
                        .await?;
                    jvm.invoke_virtual(&display, "javax/microedition/lcdui/Display", "handleTickerTick", "(I)V", (generation,))
                        .await
                }
                .await;
                match result {
                    Ok(()) => Ok(()),
                    Err(error) => Err(JvmSupport::to_wie_err(&jvm, error).await),
                }
            }
        }));

        Ok(())
    }

    async fn handle_ticker_tick(jvm: &Jvm, context: &mut WieJvmContext, this: ClassInstanceRef<Self>, generation: i32) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::handleTickerTick({this:?}, {generation})");

        if jvm
            .get_field::<i32>(&this, "javax/microedition/lcdui/Display", "tickerGeneration", "I")
            .await?
            != generation
        {
            return Ok(());
        }
        let ticker: ClassInstanceRef<Ticker> = jvm
            .invoke_virtual(
                &this,
                "javax/microedition/lcdui/Display",
                "getVisibleTicker",
                "()Ljavax/microedition/lcdui/Ticker;",
                (),
            )
            .await?;
        if ticker.is_null() {
            return Ok(());
        }
        let width: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "width", "I").await?;
        let advanced: bool = jvm
            .invoke_virtual(&ticker, "javax/microedition/lcdui/Ticker", "advance", "(I)Z", (width,))
            .await?;
        if !advanced {
            return Ok(());
        }
        let _: () = jvm
            .invoke_virtual(&this, "javax/microedition/lcdui/Display", "repaint", "(IIII)V", (0, 0, -1, -1))
            .await?;
        Self::schedule_ticker_tick(jvm, context, this, generation).await
    }

    async fn get_current(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<ClassInstanceRef<Displayable>> {
        tracing::debug!("javax.microedition.lcdui.Display::getCurrent({this:?})");

        let current_displayable: ClassInstanceRef<Displayable> = jvm
            .get_field(
                &this,
                "javax/microedition/lcdui/Display",
                "currentDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
            )
            .await?;

        Ok(current_displayable)
    }

    async fn get_display(jvm: &Jvm, _context: &mut WieJvmContext, midlet: ClassInstanceRef<MIDlet>) -> JvmResult<ClassInstanceRef<Self>> {
        tracing::debug!("javax.microedition.lcdui.Display::getDisplay({midlet:?})");

        let display = MIDlet::display(jvm, &midlet).await?;

        Ok(display)
    }

    async fn vibrate(_jvm: &Jvm, context: &mut WieJvmContext, this: ClassInstanceRef<Self>, duration: i32) -> JvmResult<bool> {
        tracing::debug!("javax.microedition.lcdui.Display::vibrate({this:?}, {duration})");

        context.system().platform().vibrate(duration.max(0) as u64, 100);

        Ok(true)
    }

    async fn is_color(_jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<bool> {
        tracing::warn!("stub javax.microedition.lcdui.Display::isColor({this:?})");

        Ok(true)
    }

    async fn flash_backlight(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, duration: i32) -> JvmResult<bool> {
        tracing::warn!("stub javax.microedition.lcdui.Display::flashBacklight({this:?}, {duration})");

        if duration < 0 {
            return Err(jvm.exception("java/lang/IllegalArgumentException", "duration is negative").await);
        }

        Ok(false)
    }

    async fn num_alpha_levels(_jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Display::numAlphaLevels({this:?})");

        Ok(256)
    }

    async fn num_colors(_jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Display::numColors({this:?})");

        Ok(1 << 24)
    }

    async fn get_color(_jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, color_specifier: i32) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Display::getColor({this:?}, {color_specifier})");

        // COLOR_BACKGROUND and COLOR_HIGHLIGHTED_FOREGROUND are light, the rest are dark.
        Ok(if matches!(color_specifier, 0 | 3) { WHITE } else { 0 })
    }

    async fn get_border_style(_jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, highlighted: bool) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Display::getBorderStyle({this:?}, {highlighted})");

        Ok(0) // Graphics.SOLID
    }

    async fn get_best_image_width(_jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, image_type: i32) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Display::getBestImageWidth({this:?}, {image_type})");

        Ok(16)
    }

    async fn get_best_image_height(_jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, image_type: i32) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Display::getBestImageHeight({this:?}, {image_type})");

        Ok(16)
    }

    async fn set_current_item(_jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, item: ClassInstanceRef<Item>) -> JvmResult<()> {
        tracing::warn!("stub javax.microedition.lcdui.Display::setCurrentItem({this:?}, {item:?})");

        Ok(())
    }

    async fn repaint(
        jvm: &Jvm,
        context: &mut WieJvmContext,
        mut this: ClassInstanceRef<Self>,
        x: i32,
        y: i32,
        width: i32,
        height: i32,
    ) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::repaint({this:?}, {x}, {y}, {width}, {height})");

        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "repaintPending", "Z", true)
            .await?;

        // The area becomes the paint's clip (MIDP Canvas.paint: «the clip region is set to the area
        // to be painted»). A title that tells its own partial repaint from a full one by
        // getClipWidth() otherwise never sees its partial paint and re-requests it forever.
        // Negative sizes are the engine's own «whole screen» request.
        let (left, top, right, bottom) = if width < 0 || height < 0 {
            (0, 0, i32::MAX, i32::MAX)
        } else {
            (x, y, x.saturating_add(width), y.saturating_add(height))
        };
        if right > left && bottom > top {
            let dirty_left: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "dirtyLeft", "I").await?;
            let dirty_top: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "dirtyTop", "I").await?;
            let dirty_right: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "dirtyRight", "I").await?;
            let dirty_bottom: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "dirtyBottom", "I").await?;
            let union = if dirty_right <= dirty_left || dirty_bottom <= dirty_top {
                (left, top, right, bottom)
            } else {
                (dirty_left.min(left), dirty_top.min(top), dirty_right.max(right), dirty_bottom.max(bottom))
            };
            jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "dirtyLeft", "I", union.0)
                .await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "dirtyTop", "I", union.1)
                .await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "dirtyRight", "I", union.2)
                .await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "dirtyBottom", "I", union.3)
                .await?;
        }

        // Timed from the guest's call, not from how the engine hands it on, so the latency stays
        // visible whichever path delivers the paint.
        let now = context.system().platform().now();
        context.system().pacing().redraw_requested(now);
        context.system().request_redraw();

        Ok(())
    }

    async fn handle_key_event(jvm: &Jvm, context: &mut WieJvmContext, this: ClassInstanceRef<Self>, event_type: i32, code: i32) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::handleKeyEvent({this:?}, {event_type:?}, {code})");

        // A key handler and another guest thread's frame do not interleave. wie slices guest threads
        // every 10k instructions; on a handset the key goes in while the others sit in a host call,
        // and runs to its own next one. 1b107b96bf4e's key handler nulls the menu images its game
        // thread draws: sliced into the middle of that frame, the frame resumes into an NPE, the
        // game thread dies and the match intro freezes (docs/report/0430). So wait for the others
        // to reach a host call, then hold them off while the handler is sliced. Both are bounded:
        // a thread that never reaches a host call costs a key the cap, as before.
        let waited = Self::wait_for_guest_threads(context).await;
        if waited > 0 {
            tracing::debug!("key waited {waited}ms for a guest thread sliced out mid-code");
        }

        let current_displayable: ClassInstanceRef<Displayable> = jvm
            .get_field(
                &this,
                "javax/microedition/lcdui/Display",
                "currentDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
            )
            .await?;

        if !current_displayable.is_null() {
            context.system().guest_hold_others(true);
            let result: JvmResult<()> = jvm
                .invoke_virtual(
                    &current_displayable,
                    "javax/microedition/lcdui/Displayable",
                    "routeKeyEvent",
                    "(II)V",
                    (event_type, code),
                )
                .await;
            context.system().guest_hold_others(false);

            if let Err(x) = result {
                Self::handle_exception(jvm, x).await?;
            }
        }

        Ok(())
    }

    /// Waits, at most [`KEY_WAITS_FOR_GUEST_MS`], for every other guest thread to reach a host call
    /// (sleep, wait, I/O) — where a handset hands over an event. Returns the milliseconds waited.
    async fn wait_for_guest_threads(context: &mut WieJvmContext) -> u32 {
        let mut waited = 0;
        while waited < KEY_WAITS_FOR_GUEST_MS && context.system().guest_others_preempted() {
            context.system().sleep(1).await;
            waited += 1;
        }
        waited
    }

    async fn handle_alert_timeout(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, generation: i32) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::handleAlertTimeout({this:?}, {generation})");

        let current_generation: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "alertGeneration", "I").await?;
        if current_generation != generation {
            return Ok(());
        }

        let current: ClassInstanceRef<Displayable> = jvm
            .get_field(
                &this,
                "javax/microedition/lcdui/Display",
                "currentDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
            )
            .await?;
        if current.is_null() || !jvm.is_instance(&**current, "javax/microedition/lcdui/Alert") {
            return Ok(());
        }
        let attached_display: ClassInstanceRef<Display> = jvm
            .invoke_virtual(
                &current,
                "javax/microedition/lcdui/Displayable",
                "getDisplay",
                "()Ljavax/microedition/lcdui/Display;",
                (),
            )
            .await?;
        if attached_display.is_null() || attached_display.identity() != this.identity() {
            return Ok(());
        }

        let result: JvmResult<()> = jvm
            .invoke_virtual(&current, "javax/microedition/lcdui/Displayable", "dispatchCommandAt", "(I)V", (0,))
            .await;
        if let Err(error) = result {
            Self::handle_exception(jvm, error).await?;
        }
        Ok(())
    }

    async fn service_repaints(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::serviceRepaints({this:?})");

        if jvm
            .get_field::<bool>(&this, "javax/microedition/lcdui/Display", "repaintPending", "Z")
            .await?
        {
            let _: () = jvm
                .invoke_virtual(&this, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
                .await?;
        }
        Ok(())
    }

    async fn handle_paint_event(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::handlePaintEvent({this:?})");

        // One paint at a time: the event thread and a game thread's serviceRepaints both land here,
        // and every paint drives the one shared screenGraphics. Two at once, the second paint's
        // reset() wiped the clip the first had just set, so its next drawImage blitted a whole
        // sprite sheet (ca7fa8ade8ad). A paint arriving from another thread is not made to wait:
        // the running paint() may itself be waiting on that thread, which deadlocked b475b6399684 when this
        // was a monitor. It stays pending instead and the next tick paints it. So does one from a
        // paint() that repaints and calls serviceRepaints on its own thread: let in, it nests a
        // paint per level that the next level repeats, every level's garbage rooted by the open
        // frames, until a 12-byte allocation fails and the host panics (1a69522a7d43).
        let painting: ClassInstanceRef<()> = jvm
            .get_field(&this, "javax/microedition/lcdui/Display", "paintingThread", "Ljava/lang/Thread;")
            .await?;
        let current = jvm.current_java_thread();
        if !painting.is_null() {
            jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "repaintPending", "Z", true)
                .await?;
            context.system().request_redraw();
            return Ok(());
        }
        jvm.put_field(
            &mut this,
            "javax/microedition/lcdui/Display",
            "paintingThread",
            "Ljava/lang/Thread;",
            current,
        )
        .await?;
        let result = Self::paint_serialized(jvm, context, this.clone()).await;
        jvm.put_field(
            &mut this,
            "javax/microedition/lcdui/Display",
            "paintingThread",
            "Ljava/lang/Thread;",
            painting,
        )
        .await?;
        result
    }

    async fn paint_serialized(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        let now = context.system().platform().now();
        context.system().pacing().paint_started(now);

        // Repaints requested during painting belong to the next cycle.
        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "repaintPending", "Z", false)
            .await?;
        let dirty_left: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "dirtyLeft", "I").await?;
        let dirty_top: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "dirtyTop", "I").await?;
        let dirty_right: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "dirtyRight", "I").await?;
        let dirty_bottom: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "dirtyBottom", "I").await?;
        for field in ["dirtyLeft", "dirtyTop", "dirtyRight", "dirtyBottom"] {
            jvm.put_field(&mut this, "javax/microedition/lcdui/Display", field, "I", 0).await?;
        }
        let current_displayable: ClassInstanceRef<Displayable> = jvm
            .get_field(
                &this,
                "javax/microedition/lcdui/Display",
                "currentDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
            )
            .await?;
        let screen_graphics: ClassInstanceRef<Graphics> = jvm
            .get_static_field(
                "javax/microedition/lcdui/Display",
                "screenGraphics",
                "Ljavax/microedition/lcdui/Graphics;",
            )
            .await?;
        let width: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "width", "I").await?;
        let height: i32 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "height", "I").await?;

        if current_displayable.is_null() {
            let _: () = jvm
                .invoke_virtual(&screen_graphics, "javax/microedition/lcdui/Graphics", "reset", "()V", ())
                .await?;
            let _: () = jvm
                .invoke_virtual(&screen_graphics, "javax/microedition/lcdui/Graphics", "setColor", "(I)V", (WHITE,))
                .await?;
            let _: () = jvm
                .invoke_virtual(
                    &screen_graphics,
                    "javax/microedition/lcdui/Graphics",
                    "fillRect",
                    "(IIII)V",
                    (0, 0, width, height),
                )
                .await?;
            let _: () = jvm
                .invoke_virtual(&screen_graphics, "javax/microedition/lcdui/Graphics", "reset", "()V", ())
                .await?;
        } else {
            let notification_result: JvmResult<()> = jvm
                .invoke_virtual(
                    &current_displayable,
                    "javax/microedition/lcdui/Displayable",
                    "notifySizeChanged",
                    "()V",
                    (),
                )
                .await;
            if let Err(error) = notification_result {
                Self::handle_exception(jvm, error).await?;
            }

            let layout = Self::chrome_layout(jvm, context, &current_displayable, width, height).await?;
            let _: () = jvm
                .invoke_virtual(&screen_graphics, "javax/microedition/lcdui/Graphics", "reset", "()V", ())
                .await?;
            let _: () = jvm
                .invoke_virtual(
                    &screen_graphics,
                    "javax/microedition/lcdui/Graphics",
                    "translate",
                    "(II)V",
                    (layout.content_x, layout.content_y),
                )
                .await?;
            let _: () = jvm
                .invoke_virtual(
                    &screen_graphics,
                    "javax/microedition/lcdui/Graphics",
                    "setClip",
                    "(IIII)V",
                    Self::paint_clip(
                        (dirty_left, dirty_top, dirty_right, dirty_bottom),
                        layout.content_width,
                        layout.content_height,
                    ),
                )
                .await?;

            // A paint() and another guest thread's code do not interleave either (see handleKeyEvent).
            // 5267badf20b3's paint() stores a "ready" static and then the object its game thread
            // draws with; sliced between the two stores, the game thread saw "ready", read the null
            // object and died on the first frame. Held up to paint()'s next blocking host call.
            // Nor does a paint start in the middle of another thread's frame — the half the hold
            // cannot cover. 3ccc6cf147d2's paint() frees a set of images while its game thread,
            // sliced in the middle of loading that same set, is still filling them; resumed, the
            // load read the nulled array, the game thread died and the stage briefing froze
            // (docs/report/0506). So wait as a key does, unless an outer handler already holds.
            let mut held = context.system().guest_hold_others(true);
            if !held {
                context.system().guest_hold_others(false);
                let waited = Self::wait_for_guest_threads(context).await;
                if waited > 0 {
                    tracing::debug!("paint waited {waited}ms for a guest thread sliced out mid-code");
                }
                held = context.system().guest_hold_others(true);
            }
            let result: JvmResult<()> = jvm
                .invoke_virtual(
                    &current_displayable,
                    "javax/microedition/lcdui/Displayable",
                    "handlePaintEvent",
                    "(Ljavax/microedition/lcdui/Graphics;)V",
                    (screen_graphics.clone(),),
                )
                .await;
            if !held {
                context.system().guest_hold_others(false);
            }
            let _: () = jvm
                .invoke_virtual(&screen_graphics, "javax/microedition/lcdui/Graphics", "reset", "()V", ())
                .await?;

            if let Err(x) = result {
                Self::handle_exception(jvm, x).await?;
            }

            let chrome_result = Self::paint_chrome(jvm, current_displayable, screen_graphics.clone(), &layout).await;
            let _: () = jvm
                .invoke_virtual(&screen_graphics, "javax/microedition/lcdui/Graphics", "reset", "()V", ())
                .await?;
            if let Err(error) = chrome_result {
                Self::handle_exception(jvm, error).await?;
            }
        }

        // Clet apps present by themselves (`MC_grpFlushLcd`), so their Java image is not presented —
        // unless the screen framebuffer changed: on the handset that buffer is LCD memory, and 11 KTF
        // Clet titles draw into it and only `MC_grpRepaint` (docs/report/0361 · 0391). A title that
        // flushes an off-screen buffer leaves it unchanged and is not repainted over.
        let disable_paint: bool = jvm.get_field(&this, "javax/microedition/lcdui/Display", "paintDisabled", "Z").await?;
        let screen_image: ClassInstanceRef<Image> = jvm
            .get_static_field("javax/microedition/lcdui/Display", "screenImage", "Ljavax/microedition/lcdui/Image;")
            .await?;
        let mut native_drawn = false;
        if context.system().has_screen_compositor() {
            let current = Image::image(jvm, &screen_image).await?;
            let mut buffer = Image::image_buffer(jvm, &screen_image).await?;
            native_drawn = context.system().compose_screen(&*current, &mut *buffer);
        }
        if !disable_paint || native_drawn {
            let image = Image::image(jvm, &screen_image).await?;

            let platform = context.system().platform();
            let screen = platform.screen();

            // a scaled screen image is presented pixel for pixel, not in the title's units
            screen.paint(image.scaled().map_or(&*image, |(_, pixels)| pixels));
        }
        let now = context.system().platform().now().raw() as i64;
        let last_gc: i64 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "lastGcMillis", "J").await?;
        let last_cost: i64 = jvm.get_field(&this, "javax/microedition/lcdui/Display", "lastGcCostMillis", "J").await?;
        if now - last_gc >= GC_INTERVAL_MS.max(last_cost * GC_COST_SHARE) {
            jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "lastGcMillis", "J", now)
                .await?;
            if let Err(error) = jvm.collect_garbage() {
                return Err(jvm.exception("net/wie/WieError", &error.to_string()).await);
            }
            let gc_ms = (context.system().platform().now().raw() as i64 - now).max(0);
            jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "lastGcCostMillis", "J", gc_ms)
                .await?;
            context.system().pacing().collected_garbage(gc_ms as u64);
        }

        Ok(())
    }

    /// The repaint area clipped to the content area, as setClip's (x, y, width, height). An empty
    /// area — a paint nobody asked for through repaint() — paints the whole content area.
    fn paint_clip((left, top, right, bottom): (i32, i32, i32, i32), content_width: i32, content_height: i32) -> (i32, i32, i32, i32) {
        if right <= left || bottom <= top {
            return (0, 0, content_width, content_height);
        }
        let (left, top) = (left.clamp(0, content_width), top.clamp(0, content_height));
        let (right, bottom) = (right.clamp(left, content_width), bottom.clamp(top, content_height));
        (left, top, right - left, bottom - top)
    }

    async fn paint_chrome(
        jvm: &Jvm,
        displayable: ClassInstanceRef<Displayable>,
        graphics: ClassInstanceRef<Graphics>,
        layout: &ChromeLayout,
    ) -> JvmResult<()> {
        if layout.title_height > 0 {
            let _: () = jvm
                .invoke_virtual(
                    &graphics,
                    "javax/microedition/lcdui/Graphics",
                    "setClip",
                    "(IIII)V",
                    (0, 0, layout.content_width, layout.title_height),
                )
                .await?;
            let _: () = jvm
                .invoke_virtual(&graphics, "javax/microedition/lcdui/Graphics", "setColor", "(I)V", (TITLE_BACKGROUND,))
                .await?;
            let _: () = jvm
                .invoke_virtual(
                    &graphics,
                    "javax/microedition/lcdui/Graphics",
                    "fillRect",
                    "(IIII)V",
                    (0, 0, layout.content_width, layout.title_height),
                )
                .await?;
            let _: () = jvm
                .invoke_virtual(&graphics, "javax/microedition/lcdui/Graphics", "setColor", "(I)V", (WHITE,))
                .await?;
            for (index, line) in layout.title_lines.iter().enumerate() {
                let line = JavaLangString::from_rust_string(jvm, line).await?;
                let _: () = jvm
                    .invoke_virtual(
                        &graphics,
                        "javax/microedition/lcdui/Graphics",
                        "drawString",
                        "(Ljava/lang/String;III)V",
                        (
                            line,
                            TITLE_HORIZONTAL_PADDING,
                            TITLE_VERTICAL_PADDING + index as i32 * FONT_HEIGHT,
                            LEFT_TOP,
                        ),
                    )
                    .await?;
            }
        }

        if layout.ticker_height > 0 {
            let ticker: ClassInstanceRef<Ticker> = jvm
                .invoke_virtual(
                    &displayable,
                    "javax/microedition/lcdui/Displayable",
                    "getTicker",
                    "()Ljavax/microedition/lcdui/Ticker;",
                    (),
                )
                .await?;
            let _: () = jvm
                .invoke_virtual(
                    &ticker,
                    "javax/microedition/lcdui/Ticker",
                    "paint",
                    "(Ljavax/microedition/lcdui/Graphics;III)V",
                    (graphics.clone(), layout.content_width, layout.ticker_y, layout.ticker_height),
                )
                .await?;
        }

        if layout.softkey_height > 0 {
            let _: () = jvm
                .invoke_virtual(
                    &displayable,
                    "javax/microedition/lcdui/Displayable",
                    "paintCommands",
                    "(Ljavax/microedition/lcdui/Graphics;III)V",
                    (graphics, layout.content_width, layout.softkey_y, layout.softkey_height),
                )
                .await?;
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
        tracing::debug!(
            "javax.microedition.lcdui.Display::handleNotifyEvent({this:?}, {}, {param1}, {param2})",
            r#type,
        );

        let current_displayable: ClassInstanceRef<Displayable> = jvm
            .get_field(
                &this,
                "javax/microedition/lcdui/Display",
                "currentDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
            )
            .await?;

        if !current_displayable.is_null() {
            let result: JvmResult<()> = jvm
                .invoke_virtual(
                    &current_displayable,
                    "javax/microedition/lcdui/Displayable",
                    "handleNotifyEvent",
                    "(III)V",
                    (r#type, param1, param2),
                )
                .await;

            if let Err(x) = result {
                Self::handle_exception(jvm, x).await?;
            }
        }

        Ok(())
    }

    async fn screen_graphics(jvm: &Jvm, _context: &mut WieJvmContext) -> JvmResult<ClassInstanceRef<Graphics>> {
        tracing::debug!("javax.microedition.lcdui.Display::getScreenGraphics()");

        jvm.get_static_field(
            "javax/microedition/lcdui/Display",
            "screenGraphics",
            "Ljavax/microedition/lcdui/Graphics;",
        )
        .await
    }

    async fn handle_exception(jvm: &Jvm, err: JavaError) -> JvmResult<()> {
        let JavaError::JavaException(x) = err;

        if jvm.is_instance(&*x, "java/lang/Error") {
            return Err(JavaError::JavaException(x));
        }

        let string_writer = jvm.new_class("java/io/StringWriter", "()V", ()).await?;
        let print_writer = jvm
            .new_class("java/io/PrintWriter", "(Ljava/io/Writer;)V", (string_writer.clone(),))
            .await?;

        let _: () = jvm
            .invoke_virtual(&x, "java/lang/Throwable", "printStackTrace", "(Ljava/io/PrintWriter;)V", (print_writer,))
            .await?;

        let trace: Box<dyn ClassInstance> = jvm
            .invoke_virtual(&string_writer, "java/io/StringWriter", "toString", "()Ljava/lang/String;", [])
            .await?;
        let trace = JavaLangString::to_rust_string(jvm, &trace).await?;

        tracing::warn!("Exception while event handling: {trace}");

        Ok(())
    }

    async fn set_fullscreen(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>, fullscreen: bool) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::setFullscreen({this:?}, {fullscreen})");

        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "isInFullScreenMode", "Z", fullscreen)
            .await?;
        let _: () = jvm
            .invoke_virtual(&this, "javax/microedition/lcdui/Display", "tickerChanged", "()V", ())
            .await?;
        let current: ClassInstanceRef<Displayable> = jvm
            .get_field(
                &this,
                "javax/microedition/lcdui/Display",
                "currentDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
            )
            .await?;
        if !current.is_null() {
            let _: () = jvm
                .invoke_virtual(&current, "javax/microedition/lcdui/Displayable", "decorationChanged", "()V", ())
                .await?;
        } else {
            let platform = context.system().platform();
            platform.screen().request_redraw().unwrap();
        }

        Ok(())
    }

    async fn disable_paint(jvm: &Jvm, _context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Display::disablePaint({this:?})");

        jvm.put_field(&mut this, "javax/microedition/lcdui/Display", "paintDisabled", "Z", true)
            .await?;

        Ok(())
    }
}

#[cfg(test)]
mod test {
    use alloc::sync::Arc;
    use alloc::{boxed::Box, vec};
    use core::{
        future::Future,
        pin::Pin,
        sync::atomic::{AtomicBool, AtomicU32, Ordering},
    };

    use jvm::{ClassInstance, ClassInstanceRef, JavaValue, Jvm, Result as JvmResult, runtime::JavaLangString};
    use jvm_class_proto::{JavaClassProto, JavaFieldProto, JavaMethodProto};
    use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};

    use test_utils::{TestClock, TestPlatform, run_jvm_test, run_jvm_test_with_runner, run_jvm_test_with_system};
    use wie_backend::{DefaultTaskRunner, Event, System, TaskRunner};
    use wie_jvm_support::{WieJavaClassProto, WieJvmContext};
    use wie_util::Result;

    use crate::{
        classes::{
            javax::microedition::lcdui::{Command, CommandListener, Display, Displayable, Graphics, Image},
            net::wie::{KeyboardEventType, MIDPKeyCode},
        },
        get_protos,
    };

    struct ViewportScreen;
    struct RecordingCommandListener;
    struct NotifyCanvas;

    // Counts its show/hide notifications, as a title that sets up its first frame in showNotify does.
    impl NotifyCanvas {
        fn as_proto() -> WieJavaClassProto {
            JavaClassProto {
                name: "javax/microedition/lcdui/TestNotifyCanvas",
                parent_class: Some("javax/microedition/lcdui/Canvas"),
                interfaces: vec![],
                methods: vec![
                    JavaMethodProto::new("<init>", "()V", Self::init, MethodAccessFlags::PUBLIC),
                    JavaMethodProto::new("paint", "(Ljavax/microedition/lcdui/Graphics;)V", Self::paint, MethodAccessFlags::PUBLIC),
                    JavaMethodProto::new("showNotify", "()V", Self::show_notify, MethodAccessFlags::PROTECTED),
                    JavaMethodProto::new("hideNotify", "()V", Self::hide_notify, MethodAccessFlags::PROTECTED),
                ],
                fields: vec![
                    JavaFieldProto::new("shown", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("hidden", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("paintedHeld", "Z", FieldAccessFlags::PUBLIC),
                ],
                access_flags: ClassAccessFlags::PUBLIC,
            }
        }

        async fn init(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<()> {
            jvm.invoke_special(&this, "javax/microedition/lcdui/Canvas", "<init>", "()V", ()).await
        }

        // Records whether the others were held while it ran, leaving the hold as it found it.
        async fn paint(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>, _: ClassInstanceRef<Graphics>) -> JvmResult<()> {
            let held = context.system().guest_hold_others(true);
            if !held {
                context.system().guest_hold_others(false);
            }
            jvm.put_field(&mut this, "javax/microedition/lcdui/TestNotifyCanvas", "paintedHeld", "Z", held)
                .await
        }

        async fn show_notify(jvm: &Jvm, _: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
            let shown: i32 = jvm.get_field(&this, "javax/microedition/lcdui/TestNotifyCanvas", "shown", "I").await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/TestNotifyCanvas", "shown", "I", shown + 1)
                .await
        }

        async fn hide_notify(jvm: &Jvm, _: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
            let hidden: i32 = jvm.get_field(&this, "javax/microedition/lcdui/TestNotifyCanvas", "hidden", "I").await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/TestNotifyCanvas", "hidden", "I", hidden + 1)
                .await
        }
    }
    struct YieldingPaintScreen;

    impl YieldingPaintScreen {
        fn as_proto() -> WieJavaClassProto {
            JavaClassProto {
                name: "javax/microedition/lcdui/TestYieldingPaintScreen",
                parent_class: Some("javax/microedition/lcdui/Screen"),
                interfaces: vec![],
                methods: vec![
                    JavaMethodProto::new("<init>", "()V", Self::init, MethodAccessFlags::PUBLIC),
                    JavaMethodProto::new(
                        "handlePaintEvent",
                        "(Ljavax/microedition/lcdui/Graphics;)V",
                        Self::handle_paint_event,
                        MethodAccessFlags::empty(),
                    ),
                ],
                fields: vec![
                    JavaFieldProto::new("paints", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("seenClipWidth", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("released", "Z", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("sawRelease", "Z", FieldAccessFlags::PUBLIC),
                ],
                access_flags: ClassAccessFlags::PUBLIC,
            }
        }

        async fn init(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<()> {
            jvm.invoke_special(&this, "javax/microedition/lcdui/Screen", "<init>", "()V", ()).await
        }

        // The first paint sets a clip, yields until another thread sets `released` (bounded, so a
        // deadlock fails the test instead of hanging it), then reads the clip back; any later
        // paint sets another.
        async fn handle_paint_event(
            jvm: &Jvm,
            _context: &mut WieJvmContext,
            mut this: ClassInstanceRef<Self>,
            graphics: ClassInstanceRef<Graphics>,
        ) -> JvmResult<()> {
            let paints: i32 = jvm
                .get_field(&this, "javax/microedition/lcdui/TestYieldingPaintScreen", "paints", "I")
                .await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/TestYieldingPaintScreen", "paints", "I", paints + 1)
                .await?;
            let width = if paints == 0 { 2 } else { 5 };
            let _: () = jvm
                .invoke_virtual(&graphics, "javax/microedition/lcdui/Graphics", "setClip", "(IIII)V", (0, 0, width, width))
                .await?;
            if paints == 0 {
                for _ in 0..50 {
                    if jvm
                        .get_field(&this, "javax/microedition/lcdui/TestYieldingPaintScreen", "released", "Z")
                        .await?
                    {
                        jvm.put_field(&mut this, "javax/microedition/lcdui/TestYieldingPaintScreen", "sawRelease", "Z", true)
                            .await?;
                        break;
                    }
                    let _: () = jvm.invoke_static("java/lang/Thread", "yield", "()V", ()).await?;
                }
                let seen: i32 = jvm
                    .invoke_virtual(&graphics, "javax/microedition/lcdui/Graphics", "getClipWidth", "()I", ())
                    .await?;
                jvm.put_field(&mut this, "javax/microedition/lcdui/TestYieldingPaintScreen", "seenClipWidth", "I", seen)
                    .await?;
            }
            Ok(())
        }
    }

    impl ViewportScreen {
        fn as_proto() -> WieJavaClassProto {
            JavaClassProto {
                name: "javax/microedition/lcdui/TestViewportScreen",
                parent_class: Some("javax/microedition/lcdui/Screen"),
                interfaces: vec![],
                methods: vec![
                    JavaMethodProto::new("<init>", "()V", Self::init, MethodAccessFlags::PUBLIC),
                    JavaMethodProto::new("sizeChanged", "(II)V", Self::size_changed, MethodAccessFlags::PROTECTED),
                    JavaMethodProto::new(
                        "handlePaintEvent",
                        "(Ljavax/microedition/lcdui/Graphics;)V",
                        Self::handle_paint_event,
                        MethodAccessFlags::empty(),
                    ),
                    JavaMethodProto::new("handleKeyEvent", "(II)V", Self::handle_key_event, MethodAccessFlags::empty()),
                ],
                fields: vec![
                    JavaFieldProto::new("callbackCount", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("callbackDepth", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("maximumCallbackDepth", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("lastWidth", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("lastHeight", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("mutateOnFirstCallback", "Z", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("translateX", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("translateY", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("clipX", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("clipY", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("clipWidth", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("clipHeight", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("keyCount", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("lastKeyType", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("lastKeyCode", "I", FieldAccessFlags::PUBLIC),
                ],
                access_flags: ClassAccessFlags::PUBLIC,
            }
        }

        async fn init(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<()> {
            jvm.invoke_special(&this, "javax/microedition/lcdui/Screen", "<init>", "()V", ()).await
        }

        async fn size_changed(jvm: &Jvm, _context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>, width: i32, height: i32) -> JvmResult<()> {
            let callback_count: i32 = jvm
                .get_field(&this, "javax/microedition/lcdui/TestViewportScreen", "callbackCount", "I")
                .await?;
            let callback_depth: i32 = jvm
                .get_field(&this, "javax/microedition/lcdui/TestViewportScreen", "callbackDepth", "I")
                .await?;
            let callback_count = callback_count + 1;
            let callback_depth = callback_depth + 1;

            jvm.put_field(
                &mut this,
                "javax/microedition/lcdui/TestViewportScreen",
                "callbackCount",
                "I",
                callback_count,
            )
            .await?;
            jvm.put_field(
                &mut this,
                "javax/microedition/lcdui/TestViewportScreen",
                "callbackDepth",
                "I",
                callback_depth,
            )
            .await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/TestViewportScreen", "lastWidth", "I", width)
                .await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/TestViewportScreen", "lastHeight", "I", height)
                .await?;

            let maximum_depth: i32 = jvm
                .get_field(&this, "javax/microedition/lcdui/TestViewportScreen", "maximumCallbackDepth", "I")
                .await?;
            if callback_depth > maximum_depth {
                jvm.put_field(
                    &mut this,
                    "javax/microedition/lcdui/TestViewportScreen",
                    "maximumCallbackDepth",
                    "I",
                    callback_depth,
                )
                .await?;
            }

            let mutate: bool = jvm
                .get_field(&this, "javax/microedition/lcdui/TestViewportScreen", "mutateOnFirstCallback", "Z")
                .await?;
            if mutate && callback_count == 1 {
                let title = JavaLangString::from_rust_string(jvm, "Changed\ninside callback").await?;
                let _: () = jvm
                    .invoke_virtual(
                        &this,
                        "javax/microedition/lcdui/Displayable",
                        "setTitle",
                        "(Ljava/lang/String;)V",
                        (title,),
                    )
                    .await?;

                let label = JavaLangString::from_rust_string(jvm, "Done").await?;
                let command: ClassInstanceRef<Command> = jvm
                    .new_class("javax/microedition/lcdui/Command", "(Ljava/lang/String;II)V", (label, 4, 0))
                    .await?
                    .into();
                let _: () = jvm
                    .invoke_virtual(
                        &this,
                        "javax/microedition/lcdui/Displayable",
                        "addCommand",
                        "(Ljavax/microedition/lcdui/Command;)V",
                        (command,),
                    )
                    .await?;
            }

            jvm.put_field(
                &mut this,
                "javax/microedition/lcdui/TestViewportScreen",
                "callbackDepth",
                "I",
                callback_depth - 1,
            )
            .await?;
            Ok(())
        }

        async fn handle_paint_event(
            jvm: &Jvm,
            _context: &mut WieJvmContext,
            mut this: ClassInstanceRef<Self>,
            graphics: ClassInstanceRef<Graphics>,
        ) -> JvmResult<()> {
            let _: () = jvm
                .invoke_special(
                    &this,
                    "javax/microedition/lcdui/Screen",
                    "handlePaintEvent",
                    "(Ljavax/microedition/lcdui/Graphics;)V",
                    (graphics.clone(),),
                )
                .await?;

            for (field, method) in [
                ("translateX", "getTranslateX"),
                ("translateY", "getTranslateY"),
                ("clipX", "getClipX"),
                ("clipY", "getClipY"),
                ("clipWidth", "getClipWidth"),
                ("clipHeight", "getClipHeight"),
            ] {
                let value: i32 = jvm
                    .invoke_virtual(&graphics, "javax/microedition/lcdui/Graphics", method, "()I", ())
                    .await?;
                jvm.put_field(&mut this, "javax/microedition/lcdui/TestViewportScreen", field, "I", value)
                    .await?;
            }

            let width: i32 = jvm
                .invoke_virtual(&this, "javax/microedition/lcdui/Displayable", "getWidth", "()I", ())
                .await?;
            let height: i32 = jvm
                .invoke_virtual(&this, "javax/microedition/lcdui/Displayable", "getHeight", "()I", ())
                .await?;

            let _: () = jvm
                .invoke_virtual(&graphics, "javax/microedition/lcdui/Graphics", "setColor", "(I)V", (0xcc1133,))
                .await?;
            let _: () = jvm
                .invoke_virtual(&graphics, "javax/microedition/lcdui/Graphics", "fillRect", "(IIII)V", (-4, -4, 8, 8))
                .await?;
            let _: () = jvm
                .invoke_virtual(&graphics, "javax/microedition/lcdui/Graphics", "setColor", "(I)V", (0x1188cc,))
                .await?;
            let _: () = jvm
                .invoke_virtual(
                    &graphics,
                    "javax/microedition/lcdui/Graphics",
                    "fillRect",
                    "(IIII)V",
                    (width - 2, height - 2, 6, 6),
                )
                .await?;

            Ok(())
        }

        async fn handle_key_event(
            jvm: &Jvm,
            _context: &mut WieJvmContext,
            mut this: ClassInstanceRef<Self>,
            event_type: i32,
            code: i32,
        ) -> JvmResult<()> {
            let count: i32 = jvm
                .get_field(&this, "javax/microedition/lcdui/TestViewportScreen", "keyCount", "I")
                .await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/TestViewportScreen", "keyCount", "I", count + 1)
                .await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/TestViewportScreen", "lastKeyType", "I", event_type)
                .await?;
            jvm.put_field(&mut this, "javax/microedition/lcdui/TestViewportScreen", "lastKeyCode", "I", code)
                .await
        }
    }

    impl RecordingCommandListener {
        fn as_proto() -> WieJavaClassProto {
            JavaClassProto {
                name: "javax/microedition/lcdui/TestRecordingCommandListener",
                parent_class: Some("java/lang/Object"),
                interfaces: vec!["javax/microedition/lcdui/CommandListener"],
                methods: vec![
                    JavaMethodProto::new("<init>", "()V", Self::init, MethodAccessFlags::PUBLIC),
                    JavaMethodProto::new(
                        "commandAction",
                        "(Ljavax/microedition/lcdui/Command;Ljavax/microedition/lcdui/Displayable;)V",
                        Self::command_action,
                        MethodAccessFlags::PUBLIC,
                    ),
                ],
                fields: vec![
                    JavaFieldProto::new("count", "I", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("lastCommand", "Ljavax/microedition/lcdui/Command;", FieldAccessFlags::PUBLIC),
                    JavaFieldProto::new("lastDisplayable", "Ljavax/microedition/lcdui/Displayable;", FieldAccessFlags::PUBLIC),
                ],
                access_flags: ClassAccessFlags::PUBLIC,
            }
        }

        async fn init(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<()> {
            jvm.invoke_special(&this, "java/lang/Object", "<init>", "()V", ()).await
        }

        async fn command_action(
            jvm: &Jvm,
            _context: &mut WieJvmContext,
            mut this: ClassInstanceRef<Self>,
            command: ClassInstanceRef<Command>,
            displayable: ClassInstanceRef<Displayable>,
        ) -> JvmResult<()> {
            let count: i32 = jvm
                .get_field(&this, "javax/microedition/lcdui/TestRecordingCommandListener", "count", "I")
                .await?;
            jvm.put_field(
                &mut this,
                "javax/microedition/lcdui/TestRecordingCommandListener",
                "count",
                "I",
                count + 1,
            )
            .await?;
            jvm.put_field(
                &mut this,
                "javax/microedition/lcdui/TestRecordingCommandListener",
                "lastCommand",
                "Ljavax/microedition/lcdui/Command;",
                command,
            )
            .await?;
            jvm.put_field(
                &mut this,
                "javax/microedition/lcdui/TestRecordingCommandListener",
                "lastDisplayable",
                "Ljavax/microedition/lcdui/Displayable;",
                displayable,
            )
            .await?;

            Ok(())
        }
    }

    fn test_protos() -> Box<[Box<[WieJavaClassProto]>]> {
        Box::new([
            get_protos().into(),
            [
                ViewportScreen::as_proto(),
                RecordingCommandListener::as_proto(),
                YieldingPaintScreen::as_proto(),
                NotifyCanvas::as_proto(),
            ]
            .into(),
        ])
    }

    async fn set_title(jvm: &Jvm, screen: &ClassInstanceRef<ViewportScreen>, title: &str) -> JvmResult<()> {
        let title = JavaLangString::from_rust_string(jvm, title).await?;
        jvm.invoke_virtual(
            screen,
            "javax/microedition/lcdui/Displayable",
            "setTitle",
            "(Ljava/lang/String;)V",
            (title,),
        )
        .await
    }

    async fn viewport_height(jvm: &Jvm, screen: &ClassInstanceRef<ViewportScreen>) -> JvmResult<i32> {
        jvm.invoke_virtual(screen, "javax/microedition/lcdui/Displayable", "getHeight", "()I", ())
            .await
    }

    async fn make_command(jvm: &Jvm, label: &str, command_type: i32, priority: i32) -> JvmResult<ClassInstanceRef<Command>> {
        let label = JavaLangString::from_rust_string(jvm, label).await?;
        Ok(jvm
            .new_class(
                "javax/microedition/lcdui/Command",
                "(Ljava/lang/String;II)V",
                (label, command_type, priority),
            )
            .await?
            .into())
    }

    async fn send_key(jvm: &Jvm, display: &ClassInstanceRef<Display>, event_type: KeyboardEventType, key: MIDPKeyCode) -> JvmResult<()> {
        let _: () = jvm
            .invoke_virtual(
                display,
                "javax/microedition/lcdui/Display",
                "handleKeyEvent",
                "(II)V",
                (event_type as i32, key as i32),
            )
            .await?;
        let queue: Box<dyn ClassInstance> = jvm
            .invoke_static("net/wie/EventQueue", "getEventQueue", "()Lnet/wie/EventQueue;", ())
            .await?;
        let _: () = jvm.invoke_virtual(&queue, "net/wie/EventQueue", "dispatchCallbacks", "()V", ()).await?;
        Ok(())
    }

    #[test]
    fn hidden_and_attached_viewports_follow_live_decorations() -> Result<()> {
        run_jvm_test(test_protos(), |jvm| async move {
            let screen: ClassInstanceRef<ViewportScreen> = jvm.new_class("javax/microedition/lcdui/TestViewportScreen", "()V", ()).await?.into();

            assert_eq!(
                jvm.invoke_virtual::<_, i32>(&screen, "javax/microedition/lcdui/Displayable", "getWidth", "()I", ())
                    .await?,
                320
            );
            let undecorated_height = viewport_height(&jvm, &screen).await?;
            assert_eq!(undecorated_height, 240);

            set_title(&jvm, &screen, "One line").await?;
            let one_line_height = viewport_height(&jvm, &screen).await?;
            assert!(one_line_height < undecorated_height);

            set_title(&jvm, &screen, "First line\nSecond line").await?;
            let explicit_newline_height = viewport_height(&jvm, &screen).await?;
            assert!(explicit_newline_height < one_line_height);

            set_title(
                &jvm,
                &screen,
                "A deliberately long title whose words must wrap because the available display width is finite and deterministic",
            )
            .await?;
            let wrapped_height = viewport_height(&jvm, &screen).await?;
            assert!(wrapped_height < one_line_height);

            set_title(&jvm, &screen, "Decorated").await?;
            let title_height = viewport_height(&jvm, &screen).await?;
            let command = make_command(&jvm, "Open", 4, 0).await?;
            let _: () = jvm
                .invoke_virtual(
                    &screen,
                    "javax/microedition/lcdui/Displayable",
                    "addCommand",
                    "(Ljavax/microedition/lcdui/Command;)V",
                    (command.clone(),),
                )
                .await?;
            let fully_decorated_height = viewport_height(&jvm, &screen).await?;
            assert!(fully_decorated_height < title_height);
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "callbackCount", "I")
                    .await?,
                0
            );

            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (screen.clone(),),
                )
                .await?;
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "callbackCount", "I")
                    .await?,
                1
            );
            assert!(
                jvm.invoke_virtual::<_, bool>(&screen, "javax/microedition/lcdui/Displayable", "isShown", "()Z", ())
                    .await?
            );
            assert_eq!(viewport_height(&jvm, &screen).await?, fully_decorated_height);

            let _: () = jvm
                .invoke_virtual(
                    &screen,
                    "javax/microedition/lcdui/Displayable",
                    "removeCommand",
                    "(Ljavax/microedition/lcdui/Command;)V",
                    (command.clone(),),
                )
                .await?;
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "callbackCount", "I")
                    .await?,
                2
            );
            assert_eq!(viewport_height(&jvm, &screen).await?, title_height);
            let _: () = jvm
                .invoke_virtual(
                    &screen,
                    "javax/microedition/lcdui/Displayable",
                    "addCommand",
                    "(Ljavax/microedition/lcdui/Command;)V",
                    (command,),
                )
                .await?;
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "callbackCount", "I")
                    .await?,
                3
            );
            assert_eq!(viewport_height(&jvm, &screen).await?, fully_decorated_height);

            let replacement: ClassInstanceRef<ViewportScreen> = jvm.new_class("javax/microedition/lcdui/TestViewportScreen", "()V", ()).await?.into();
            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (replacement,),
                )
                .await?;
            assert!(
                !jvm.invoke_virtual::<_, bool>(&screen, "javax/microedition/lcdui/Displayable", "isShown", "()Z", ())
                    .await?
            );

            let _: () = jvm
                .invoke_virtual(
                    &screen,
                    "javax/microedition/lcdui/Displayable",
                    "setTitle",
                    "(Ljava/lang/String;)V",
                    (None,),
                )
                .await?;
            let detached_height = viewport_height(&jvm, &screen).await?;
            assert!(detached_height > fully_decorated_height);
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "callbackCount", "I")
                    .await?,
                3
            );

            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (screen.clone(),),
                )
                .await?;
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "callbackCount", "I")
                    .await?,
                4
            );
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "lastHeight", "I")
                    .await?,
                detached_height
            );

            Ok(())
        })
    }

    #[test]
    fn set_current_notifies_the_canvas_shown_and_the_one_hidden() -> Result<()> {
        run_jvm_test(test_protos(), |jvm| async move {
            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let first = jvm.new_class("javax/microedition/lcdui/TestNotifyCanvas", "()V", ()).await?;
            let second = jvm.new_class("javax/microedition/lcdui/TestNotifyCanvas", "()V", ()).await?;
            for canvas in [&first, &first, &second] {
                let _: () = jvm
                    .invoke_virtual(
                        &display,
                        "javax/microedition/lcdui/Display",
                        "setCurrent",
                        "(Ljavax/microedition/lcdui/Displayable;)V",
                        (canvas.clone(),),
                    )
                    .await?;
            }

            // Shown once (setting the same canvas again is not a change), then hidden for the second.
            assert_eq!(
                jvm.get_field::<i32>(&first, "javax/microedition/lcdui/TestNotifyCanvas", "shown", "I")
                    .await?,
                1
            );
            assert_eq!(
                jvm.get_field::<i32>(&first, "javax/microedition/lcdui/TestNotifyCanvas", "hidden", "I")
                    .await?,
                1
            );
            assert_eq!(
                jvm.get_field::<i32>(&second, "javax/microedition/lcdui/TestNotifyCanvas", "shown", "I")
                    .await?,
                1
            );
            assert_eq!(
                jvm.get_field::<i32>(&second, "javax/microedition/lcdui/TestNotifyCanvas", "hidden", "I")
                    .await?,
                0
            );

            Ok(())
        })
    }

    /// A runner with one hold flag — enough for one guest thread.
    struct HoldRunner(Arc<AtomicBool>);

    #[async_trait::async_trait]
    impl TaskRunner for HoldRunner {
        async fn run(&self, future: Pin<Box<dyn Future<Output = Result<()>> + Send>>) -> Result<()> {
            future.await
        }

        fn hold_others(&self, on: bool) -> bool {
            self.0.swap(on, Ordering::Relaxed)
        }
    }

    #[test]
    fn paint_runs_with_the_other_guest_threads_held() -> Result<()> {
        // 5267badf20b3: paint() publishes "ready" and then the object its game thread draws with.
        let held = Arc::new(AtomicBool::new(false));
        let runner = HoldRunner(held.clone());
        run_jvm_test_with_runner(test_protos(), Box::new(TestPlatform::new()), runner, move |jvm, _| async move {
            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let canvas = jvm.new_class("javax/microedition/lcdui/TestNotifyCanvas", "()V", ()).await?;
            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (canvas.clone(),),
                )
                .await?;
            let _: () = jvm
                .invoke_virtual(&display, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
                .await?;

            assert!(
                jvm.get_field::<bool>(&canvas, "javax/microedition/lcdui/TestNotifyCanvas", "paintedHeld", "Z")
                    .await?
            );
            assert!(!held.load(Ordering::Relaxed), "and let go after");

            Ok(())
        })
    }

    /// A runner whose other guest thread stays sliced out mid-code for the first `.0` asks, and that
    /// records how many asks were left when paint() took its hold.
    struct SlicedRunner(Arc<AtomicU32>, Arc<AtomicU32>);

    #[async_trait::async_trait]
    impl TaskRunner for SlicedRunner {
        async fn run(&self, future: Pin<Box<dyn Future<Output = Result<()>> + Send>>) -> Result<()> {
            future.await
        }

        fn others_preempted(&self) -> bool {
            self.0
                .fetch_update(Ordering::Relaxed, Ordering::Relaxed, |left| left.checked_sub(1))
                .is_ok()
        }

        fn hold_others(&self, on: bool) -> bool {
            if on {
                self.1.store(self.0.load(Ordering::Relaxed), Ordering::Relaxed);
            }
            false
        }
    }

    #[test]
    fn paint_waits_for_a_thread_sliced_out_mid_code() -> Result<()> {
        // 3ccc6cf147d2: paint() frees what the game thread, sliced mid-frame, is still filling.
        let sliced = Arc::new(AtomicU32::new(3));
        let left_at_paint = Arc::new(AtomicU32::new(u32::MAX));
        let runner = SlicedRunner(sliced.clone(), left_at_paint.clone());
        run_jvm_test_with_runner(test_protos(), Box::new(TestPlatform::new()), runner, move |jvm, _| async move {
            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let canvas = jvm.new_class("javax/microedition/lcdui/TestNotifyCanvas", "()V", ()).await?;
            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (canvas.clone(),),
                )
                .await?;
            let _: () = jvm
                .invoke_virtual(&display, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
                .await?;

            // The last hold taken is paint()'s own (TestNotifyCanvas::paint): by then the other
            // thread had reached its host call.
            assert_eq!(left_at_paint.load(Ordering::Relaxed), 0);

            Ok(())
        })
    }

    #[test]
    fn a_paint_inside_a_held_key_handler_leaves_the_hold_in_place() -> Result<()> {
        // A key handler that repaints (serviceRepaints) holds the others; its paint must not let go.
        let held = Arc::new(AtomicBool::new(true));
        let runner = HoldRunner(held.clone());
        run_jvm_test_with_runner(test_protos(), Box::new(TestPlatform::new()), runner, move |jvm, _| async move {
            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let canvas = jvm.new_class("javax/microedition/lcdui/TestNotifyCanvas", "()V", ()).await?;
            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (canvas.clone(),),
                )
                .await?;
            let _: () = jvm
                .invoke_virtual(&display, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
                .await?;

            assert!(
                jvm.get_field::<bool>(&canvas, "javax/microedition/lcdui/TestNotifyCanvas", "paintedHeld", "Z")
                    .await?
            );
            assert!(held.load(Ordering::Relaxed), "the key handler's hold outlives its paint");

            Ok(())
        })
    }

    #[test]
    fn size_changed_coalesces_callback_decoration_mutation() -> Result<()> {
        run_jvm_test(test_protos(), |jvm| async move {
            let mut screen: ClassInstanceRef<ViewportScreen> = jvm.new_class("javax/microedition/lcdui/TestViewportScreen", "()V", ()).await?.into();
            jvm.put_field(
                &mut screen,
                "javax/microedition/lcdui/TestViewportScreen",
                "mutateOnFirstCallback",
                "Z",
                true,
            )
            .await?;
            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();

            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (screen.clone(),),
                )
                .await?;

            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "callbackCount", "I")
                    .await?,
                2
            );
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "maximumCallbackDepth", "I")
                    .await?,
                1
            );
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "callbackDepth", "I")
                    .await?,
                0
            );
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "lastWidth", "I")
                    .await?,
                320
            );
            let current_height = viewport_height(&jvm, &screen).await?;
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "lastHeight", "I")
                    .await?,
                current_height
            );
            assert!(current_height < 240);

            Ok(())
        })
    }

    async fn paint_at(jvm: &Jvm, clock: &TestClock, display: &ClassInstanceRef<Display>, millis: u64) -> JvmResult<()> {
        clock.set(millis);
        jvm.invoke_virtual(display, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
            .await
    }

    #[test]
    fn repaint_reaches_the_event_queue_when_the_guest_spins_on_yield() -> Result<()> {
        // The clock never moves, so the tick cannot end — and flush at its end — before the checks.
        let clock = TestClock::new();
        let platform = TestPlatform::with_clock(clock.clone());
        let host_redraw = platform.redraw_flag();
        run_jvm_test_with_system(test_protos(), Box::new(platform), move |jvm, system| async move {
            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let _: () = jvm
                .invoke_virtual(&display, "javax/microedition/lcdui/Display", "repaint", "(IIII)V", (0, 0, 1, 1))
                .await?;
            assert!(system.event_queue().pop().is_none(), "the repainting thread has not blocked yet");

            let _: () = jvm.invoke_static("java/lang/Thread", "yield", "()V", ()).await?;
            assert!(system.event_queue().pop().is_none(), "one yield is not a wait");
            let _: () = jvm.invoke_static("java/lang/Thread", "yield", "()V", ()).await?;
            assert!(
                matches!(system.event_queue().pop(), Some(Event::Redraw)),
                "a second one hands the paint over"
            );
            assert!(system.event_queue().pop().is_none());
            assert!(!host_redraw.load(Ordering::SeqCst), "the host is not asked for a second Redraw");
            clock.advance(100);
            Ok(())
        })
    }

    // Runs `a` and `b` as two tasks; `b` is polled between `a`'s two halves. The clock stands still
    // until `a` is done, so the tick cannot end (and flush) in between.
    fn in_two_tasks(a: impl FnOnce(System) -> bool + Send + 'static, b: impl FnOnce(System) + Send + 'static) -> bool {
        let clock = TestClock::new();
        let mut system = System::new(Box::new(TestPlatform::with_clock(clock.clone())), "", "", DefaultTaskRunner);
        let seen = Arc::new(AtomicBool::new(false));
        let (seen_a, system_a, system_b) = (seen.clone(), system.clone(), system.clone());
        system.spawn(async move || {
            system_a.request_redraw();
            system_a.guest_yielded();
            system_a.yield_now().await;
            seen_a.store(a(system_a), Ordering::SeqCst);
            clock.advance(100);
            Ok(())
        });
        system.spawn(async move || {
            b(system_b);
            Ok(())
        });
        system.tick().unwrap();
        seen.load(Ordering::SeqCst)
    }

    #[test]
    fn another_threads_sleep_does_not_break_a_yield_spin() {
        // 배틀몬스터 has a thread that sleeps while its game thread spins on yield.
        let queued = in_two_tasks(
            |system| {
                system.guest_yielded();
                matches!(system.event_queue().pop(), Some(Event::Redraw))
            },
            |system| system.guest_slept(),
        );
        assert!(queued, "the second yield must hand the paint over");
    }

    #[test]
    fn a_sleep_between_yields_is_not_a_spin() -> Result<()> {
        // 메이플스토리2007: repaint, one yield, sleep — its paint keeps waiting for the tick end.
        let clock = TestClock::new();
        run_jvm_test_with_system(
            test_protos(),
            Box::new(TestPlatform::with_clock(clock.clone())),
            move |jvm, system| async move {
                let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
                let _: () = jvm
                    .invoke_virtual(&display, "javax/microedition/lcdui/Display", "repaint", "(IIII)V", (0, 0, 1, 1))
                    .await?;
                let _: () = jvm.invoke_static("java/lang/Thread", "yield", "()V", ()).await?;
                let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (0i64,)).await?;
                let _: () = jvm.invoke_static("java/lang/Thread", "yield", "()V", ()).await?;
                assert!(system.event_queue().pop().is_none(), "the sleep ended the first streak");
                let _: () = jvm.invoke_static("java/lang/Thread", "yield", "()V", ()).await?;
                assert!(matches!(system.event_queue().pop(), Some(Event::Redraw)));
                clock.advance(100);
                Ok(())
            },
        )
    }

    #[test]
    fn tick_end_delivers_a_repaint_no_thread_blocked_after() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        system.request_redraw();
        assert!(system.event_queue().pop().is_none());
        system.tick()?;
        assert!(matches!(system.event_queue().pop(), Some(Event::Redraw)));
        Ok(())
    }

    #[test]
    fn paint_collects_garbage_at_most_once_per_interval() -> Result<()> {
        let clock = TestClock::new();
        run_jvm_test_with_system(
            test_protos(),
            Box::new(TestPlatform::with_clock(clock.clone())),
            move |jvm, _| async move {
                let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
                let garbage = async || -> JvmResult<()> {
                    let frame = jvm.push_native_frame(&[]);
                    let _ = JavaLangString::from_rust_string(&jvm, "garbage").await?;
                    drop(frame);
                    Ok(())
                };
                paint_at(&jvm, &clock, &display, 1000).await?;

                garbage().await?;
                paint_at(&jvm, &clock, &display, 1999).await?;
                assert!(
                    jvm.collect_garbage().unwrap() > 0,
                    "a paint 999ms after the last collection must not collect"
                );

                garbage().await?;
                paint_at(&jvm, &clock, &display, 2000).await?;
                assert_eq!(jvm.collect_garbage().unwrap(), 0, "a paint 1000ms after it must");
                Ok(())
            },
        )
    }

    // Clet mode skips presenting the Java image, but a screen framebuffer the title drew into is
    // presented: 11 KTF Clet titles draw there, only call MC_grpRepaint, and were a black screen.
    #[test]
    fn a_paint_disabled_display_presents_only_when_the_compositor_drew() -> Result<()> {
        let platform = TestPlatform::new();
        let paints = platform.paint_counter();
        run_jvm_test_with_system(test_protos(), Box::new(platform), move |jvm, system| async move {
            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let _: () = jvm
                .invoke_virtual(&display, "javax/microedition/lcdui/Display", "disablePaint", "()V", ())
                .await?;
            let paint = async || -> JvmResult<usize> {
                let _: () = jvm
                    .invoke_virtual(&display, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
                    .await?;
                Ok(paints.load(Ordering::SeqCst))
            };

            assert_eq!(paint().await?, 0, "no compositor: nothing to present");

            let drew = Arc::new(AtomicBool::new(false));
            let drew_clone = drew.clone();
            system.set_screen_compositor(Box::new(move |_, _| drew_clone.load(Ordering::SeqCst)));
            assert_eq!(paint().await?, 0, "native unchanged (an off-screen FlushLcd title): not repainted over");

            drew.store(true, Ordering::SeqCst);
            assert_eq!(paint().await?, 1, "native drawn: presented");
            Ok(())
        })
    }

    #[test]
    fn an_expensive_collection_spaces_out_the_next_one() -> Result<()> {
        let clock = TestClock::new();
        run_jvm_test_with_system(
            test_protos(),
            Box::new(TestPlatform::with_clock(clock.clone())),
            move |jvm, _| async move {
                let mut display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
                let garbage = async || -> JvmResult<()> {
                    let frame = jvm.push_native_frame(&[]);
                    let _ = JavaLangString::from_rust_string(&jvm, "garbage").await?;
                    drop(frame);
                    Ok(())
                };
                paint_at(&jvm, &clock, &display, 1000).await?;
                // The clock stands still, so a collection here costs 0ms; say the last one cost 165ms.
                jvm.put_field(&mut display, "javax/microedition/lcdui/Display", "lastGcCostMillis", "J", 165i64)
                    .await?;

                garbage().await?;
                paint_at(&jvm, &clock, &display, 2000).await?;
                assert!(
                    jvm.collect_garbage().unwrap() > 0,
                    "a 165ms collection must not be followed by another after 1s — at one a second that is 16% of the clock"
                );

                garbage().await?;
                paint_at(&jvm, &clock, &display, 1000 + 165 * 20).await?;
                assert_eq!(jvm.collect_garbage().unwrap(), 0, "once 20x its cost has passed, collect");
                let cost: i64 = jvm
                    .get_field(&display, "javax/microedition/lcdui/Display", "lastGcCostMillis", "J")
                    .await?;
                assert_eq!(cost, 0, "that collection's own cost (0ms on a still clock) replaces the old one");
                Ok(())
            },
        )
    }

    // 월드장기체스 re-requested repaint(60, 138, 120, 46) every frame and drew only once
    // getClipWidth() came back as the width it asked for; a whole-screen clip froze it.
    #[test]
    fn paint_clip_is_the_union_of_repaint_areas_since_the_last_paint() -> Result<()> {
        run_jvm_test(test_protos(), |jvm| async move {
            let screen: ClassInstanceRef<ViewportScreen> = jvm.new_class("javax/microedition/lcdui/TestViewportScreen", "()V", ()).await?.into();
            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (screen.clone(),),
                )
                .await?;

            async fn paint_clip(
                jvm: &Jvm,
                display: &ClassInstanceRef<Display>,
                screen: &ClassInstanceRef<ViewportScreen>,
                repaints: &[(i32, i32, i32, i32)],
            ) -> JvmResult<[i32; 4]> {
                for &area in repaints {
                    let _: () = jvm
                        .invoke_virtual(display, "javax/microedition/lcdui/Display", "repaint", "(IIII)V", area)
                        .await?;
                }
                let _: () = jvm
                    .invoke_virtual(display, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
                    .await?;
                let mut clip = [0; 4];
                for (slot, field) in clip.iter_mut().zip(["clipX", "clipY", "clipWidth", "clipHeight"]) {
                    *slot = jvm.get_field(screen, "javax/microedition/lcdui/TestViewportScreen", field, "I").await?;
                }
                Ok(clip)
            }

            let full = [0, 0, 320, viewport_height(&jvm, &screen).await?];
            assert_eq!(paint_clip(&jvm, &display, &screen, &[]).await?, full, "an unrequested paint is whole");
            assert_eq!(paint_clip(&jvm, &display, &screen, &[(60, 138, 120, 46)]).await?, [60, 138, 120, 46]);
            assert_eq!(
                paint_clip(&jvm, &display, &screen, &[(10, 20, 30, 40), (50, 60, 5, 5)]).await?,
                [10, 20, 45, 45],
                "two areas paint as their union"
            );
            assert_eq!(paint_clip(&jvm, &display, &screen, &[]).await?, full, "the area is consumed by the paint");
            assert_eq!(paint_clip(&jvm, &display, &screen, &[(5, 5, 1, 1), (0, 0, -1, -1)]).await?, full);
            assert_eq!(
                paint_clip(&jvm, &display, &screen, &[(300, 10, 100, 10)]).await?,
                [300, 10, 20, 10],
                "clipped to the content area"
            );

            Ok(())
        })
    }

    #[test]
    fn screen_paint_uses_content_coordinates_and_renders_chrome_bands() -> Result<()> {
        run_jvm_test(test_protos(), |jvm| async move {
            let screen: ClassInstanceRef<ViewportScreen> = jvm.new_class("javax/microedition/lcdui/TestViewportScreen", "()V", ()).await?.into();
            set_title(
                &jvm,
                &screen,
                "First title line\nA second title line that is long enough to wrap onto another visible title row",
            )
            .await?;
            let command = make_command(&jvm, "Select", 4, 0).await?;
            let _: () = jvm
                .invoke_virtual(
                    &screen,
                    "javax/microedition/lcdui/Displayable",
                    "addCommand",
                    "(Ljavax/microedition/lcdui/Command;)V",
                    (command,),
                )
                .await?;

            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let mut graphics: ClassInstanceRef<Graphics> = jvm
                .invoke_static(
                    "javax/microedition/lcdui/Display",
                    "getScreenGraphics",
                    "()Ljavax/microedition/lcdui/Graphics;",
                    (),
                )
                .await?;
            let _: () = jvm
                .invoke_virtual(&graphics, "javax/microedition/lcdui/Graphics", "setColor", "(I)V", (0xaa22aa,))
                .await?;
            let _: () = jvm
                .invoke_virtual(&graphics, "javax/microedition/lcdui/Graphics", "fillRect", "(IIII)V", (0, 0, 320, 240))
                .await?;

            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (screen.clone(),),
                )
                .await?;
            let _: () = jvm
                .invoke_virtual(&display, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
                .await?;

            let translate_x: i32 = jvm
                .get_field(&screen, "javax/microedition/lcdui/TestViewportScreen", "translateX", "I")
                .await?;
            let translate_y: i32 = jvm
                .get_field(&screen, "javax/microedition/lcdui/TestViewportScreen", "translateY", "I")
                .await?;
            let clip_width: i32 = jvm
                .get_field(&screen, "javax/microedition/lcdui/TestViewportScreen", "clipWidth", "I")
                .await?;
            let clip_height: i32 = jvm
                .get_field(&screen, "javax/microedition/lcdui/TestViewportScreen", "clipHeight", "I")
                .await?;
            assert_eq!(translate_x, 0);
            assert!(translate_y >= 40, "title newline/wrap must reserve multiple rows");
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "clipX", "I")
                    .await?,
                0
            );
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "clipY", "I")
                    .await?,
                0
            );
            assert_eq!(clip_width, 320);
            assert_eq!(clip_height, viewport_height(&jvm, &screen).await?);

            assert_eq!(
                jvm.invoke_virtual::<_, i32>(&graphics, "javax/microedition/lcdui/Graphics", "getTranslateX", "()I", ())
                    .await?,
                0
            );
            assert_eq!(
                jvm.invoke_virtual::<_, i32>(&graphics, "javax/microedition/lcdui/Graphics", "getTranslateY", "()I", ())
                    .await?,
                0
            );
            assert_eq!(
                jvm.invoke_virtual::<_, i32>(&graphics, "javax/microedition/lcdui/Graphics", "getClipHeight", "()I", ())
                    .await?,
                240
            );
            assert_eq!(
                jvm.invoke_virtual::<_, i32>(&graphics, "javax/microedition/lcdui/Graphics", "getClipWidth", "()I", ())
                    .await?,
                320
            );

            let image_ref = Graphics::image(&jvm, &mut graphics).await?;
            let image = Image::image(&jvm, &image_ref).await?;
            let rgb = |x, y| {
                let color = image.get_pixel(x, y);
                (color.r, color.g, color.b)
            };
            assert_eq!(rgb(0, translate_y), (0xcc, 0x11, 0x33));
            assert_ne!(rgb(0, translate_y - 1), (0xcc, 0x11, 0x33));
            assert_eq!(rgb(319, translate_y + clip_height - 1), (0x11, 0x88, 0xcc));
            assert_eq!(rgb(100, translate_y + 20), (0xff, 0xff, 0xff), "Screen must clear stale content pixels");
            assert_ne!(rgb(319, 0), (0xff, 0xff, 0xff), "title band must be painted in screen coordinates");
            assert_ne!(rgb(319, 0), (0xaa, 0x22, 0xaa), "title band must replace stale pixels");
            assert_ne!(
                rgb(319, translate_y - 1),
                (0xff, 0xff, 0xff),
                "title band must remain outside the content clip"
            );
            assert_ne!(rgb(319, translate_y - 1), (0xaa, 0x22, 0xaa), "title band must replace stale pixels");
            assert_ne!(
                rgb(319, 239),
                (0xff, 0xff, 0xff),
                "softkey band must be painted at the bottom of the screen"
            );
            assert_ne!(rgb(319, 239), (0xaa, 0x22, 0xaa), "softkey band must replace stale pixels");

            let bright_title_pixels = (0..translate_y - 16)
                .flat_map(|y| (0..200).map(move |x| (x, y)))
                .filter(|&(x, y)| {
                    let (r, g, b) = rgb(x, y);
                    r > 200 && g > 200 && b > 200
                })
                .count();
            assert!(bright_title_pixels > 20, "wrapped title rows must contain visible glyph pixels");

            Ok(())
        })
    }

    #[test]
    fn base_displayable_commands_use_direct_softkeys_and_ordered_options() -> Result<()> {
        run_jvm_test(test_protos(), |jvm| async move {
            let screen: ClassInstanceRef<ViewportScreen> = jvm.new_class("javax/microedition/lcdui/TestViewportScreen", "()V", ()).await?.into();
            let listener: ClassInstanceRef<RecordingCommandListener> = jvm
                .new_class("javax/microedition/lcdui/TestRecordingCommandListener", "()V", ())
                .await?
                .into();
            let listener_ref: ClassInstanceRef<CommandListener> = JavaValue::from(listener.clone()).into();
            let _: () = jvm
                .invoke_virtual(
                    &screen,
                    "javax/microedition/lcdui/Displayable",
                    "setCommandListener",
                    "(Ljavax/microedition/lcdui/CommandListener;)V",
                    (listener_ref,),
                )
                .await?;

            let low_priority = make_command(&jvm, "Later", 1, 5).await?;
            let first_tied = make_command(&jvm, "First", 4, 1).await?;
            let second_tied = make_command(&jvm, "Second", 5, 1).await?;
            let back = make_command(&jvm, "Back", 2, 2).await?;
            for command in [&low_priority, &first_tied, &second_tied, &back] {
                let _: () = jvm
                    .invoke_virtual(
                        &screen,
                        "javax/microedition/lcdui/Displayable",
                        "addCommand",
                        "(Ljavax/microedition/lcdui/Command;)V",
                        (command.clone(),),
                    )
                    .await?;
            }

            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (screen.clone(),),
                )
                .await?;

            send_key(&jvm, &display, KeyboardEventType::KeyPressed, MIDPKeyCode::RIGHT_SOFT_KEY).await?;
            assert_eq!(
                jvm.get_field::<i32>(&listener, "javax/microedition/lcdui/TestRecordingCommandListener", "count", "I")
                    .await?,
                1
            );
            let dispatched: ClassInstanceRef<Command> = jvm
                .get_field(
                    &listener,
                    "javax/microedition/lcdui/TestRecordingCommandListener",
                    "lastCommand",
                    "Ljavax/microedition/lcdui/Command;",
                )
                .await?;
            assert_eq!(dispatched.identity(), back.identity());
            let target: ClassInstanceRef<Displayable> = jvm
                .get_field(
                    &listener,
                    "javax/microedition/lcdui/TestRecordingCommandListener",
                    "lastDisplayable",
                    "Ljavax/microedition/lcdui/Displayable;",
                )
                .await?;
            assert_eq!(target.identity(), screen.identity());

            for event_type in [KeyboardEventType::KeyRepeated, KeyboardEventType::KeyReleased] {
                let _: () = jvm
                    .invoke_virtual(
                        &display,
                        "javax/microedition/lcdui/Display",
                        "handleKeyEvent",
                        "(II)V",
                        (event_type as i32, MIDPKeyCode::RIGHT_SOFT_KEY as i32),
                    )
                    .await?;
            }
            assert_eq!(
                jvm.get_field::<i32>(&listener, "javax/microedition/lcdui/TestRecordingCommandListener", "count", "I")
                    .await?,
                1
            );
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "keyCount", "I")
                    .await?,
                0
            );

            send_key(&jvm, &display, KeyboardEventType::KeyPressed, MIDPKeyCode::KEY_NUM1).await?;
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "keyCount", "I")
                    .await?,
                1
            );
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "lastKeyCode", "I")
                    .await?,
                MIDPKeyCode::KEY_NUM1 as i32
            );

            send_key(&jvm, &display, KeyboardEventType::KeyPressed, MIDPKeyCode::LEFT_SOFT_KEY).await?;
            assert_eq!(
                jvm.get_field::<i32>(&listener, "javax/microedition/lcdui/TestRecordingCommandListener", "count", "I")
                    .await?,
                1
            );

            let _: () = jvm
                .invoke_virtual(&display, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
                .await?;
            let mut graphics: ClassInstanceRef<Graphics> = jvm
                .invoke_static(
                    "javax/microedition/lcdui/Display",
                    "getScreenGraphics",
                    "()Ljavax/microedition/lcdui/Graphics;",
                    (),
                )
                .await?;
            let image_ref = Graphics::image(&jvm, &mut graphics).await?;
            let image = Image::image(&jvm, &image_ref).await?;
            let menu_band_non_white = (160..222)
                .flat_map(|y| (0..160).map(move |x| (x, y)))
                .filter(|&(x, y)| {
                    let color = image.get_pixel(x, y);
                    (color.r, color.g, color.b) != (0xff, 0xff, 0xff)
                })
                .count();
            assert!(menu_band_non_white > 100, "open options menu must render above the softkey bar");

            send_key(&jvm, &display, KeyboardEventType::KeyPressed, MIDPKeyCode::DOWN).await?;
            send_key(&jvm, &display, KeyboardEventType::KeyPressed, MIDPKeyCode::FIRE).await?;
            assert_eq!(
                jvm.get_field::<i32>(&listener, "javax/microedition/lcdui/TestRecordingCommandListener", "count", "I")
                    .await?,
                2
            );
            let dispatched: ClassInstanceRef<Command> = jvm
                .get_field(
                    &listener,
                    "javax/microedition/lcdui/TestRecordingCommandListener",
                    "lastCommand",
                    "Ljavax/microedition/lcdui/Command;",
                )
                .await?;
            assert_eq!(
                dispatched.identity(),
                second_tied.identity(),
                "equal priorities must retain registration order"
            );
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestViewportScreen", "keyCount", "I")
                    .await?,
                1,
                "menu keys must not leak to the Displayable"
            );

            send_key(&jvm, &display, KeyboardEventType::KeyPressed, MIDPKeyCode::LEFT_SOFT_KEY).await?;
            send_key(&jvm, &display, KeyboardEventType::KeyPressed, MIDPKeyCode::RIGHT_SOFT_KEY).await?;
            assert_eq!(
                jvm.get_field::<i32>(&listener, "javax/microedition/lcdui/TestRecordingCommandListener", "count", "I")
                    .await?,
                2,
                "right softkey must cancel an open menu"
            );

            for command in [&low_priority, &second_tied, &back] {
                let _: () = jvm
                    .invoke_virtual(
                        &screen,
                        "javax/microedition/lcdui/Displayable",
                        "removeCommand",
                        "(Ljavax/microedition/lcdui/Command;)V",
                        (command.clone(),),
                    )
                    .await?;
            }
            send_key(&jvm, &display, KeyboardEventType::KeyPressed, MIDPKeyCode::LEFT_SOFT_KEY).await?;
            assert_eq!(
                jvm.get_field::<i32>(&listener, "javax/microedition/lcdui/TestRecordingCommandListener", "count", "I")
                    .await?,
                3
            );
            let dispatched: ClassInstanceRef<Command> = jvm
                .get_field(
                    &listener,
                    "javax/microedition/lcdui/TestRecordingCommandListener",
                    "lastCommand",
                    "Ljavax/microedition/lcdui/Command;",
                )
                .await?;
            assert_eq!(dispatched.identity(), first_tied.identity());

            Ok(())
        })
    }

    #[test]
    fn a_paint_from_another_thread_neither_waits_nor_cuts_into_the_one_in_progress() -> Result<()> {
        // ca7fa8ade8ad: the event thread painted while the game thread's paint had yielded, and its
        // reset() on the shared screen graphics widened the game's clip — a whole sprite sheet drawn.
        // b475b6399684: when that second paint instead waited, the first paint() waited on the second thread
        // and neither ever finished. So the second paint returns at once and stays pending.
        run_jvm_test_with_system(test_protos(), Box::new(TestPlatform::new()), move |jvm, system| async move {
            let screen = jvm.new_class("javax/microedition/lcdui/TestYieldingPaintScreen", "()V", ()).await?;
            let display: ClassInstanceRef<Display> = jvm.new_class("javax/microedition/lcdui/Display", "()V", ()).await?.into();
            let _: () = jvm
                .invoke_virtual(
                    &display,
                    "javax/microedition/lcdui/Display",
                    "setCurrent",
                    "(Ljavax/microedition/lcdui/Displayable;)V",
                    (screen.clone(),),
                )
                .await?;

            let (other_jvm, other_display, mut other_screen) = (jvm.clone(), display.clone(), screen.clone());
            system.spawn(async move || {
                other_jvm.attach_thread(None).await.unwrap();
                let _: () = other_jvm
                    .invoke_virtual(&other_display, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
                    .await
                    .unwrap();
                other_jvm
                    .put_field(
                        &mut other_screen,
                        "javax/microedition/lcdui/TestYieldingPaintScreen",
                        "released",
                        "Z",
                        true,
                    )
                    .await
                    .unwrap();
                Ok(())
            });
            let _: () = jvm
                .invoke_virtual(&display, "javax/microedition/lcdui/Display", "handlePaintEvent", "()V", ())
                .await?;
            assert!(
                jvm.get_field::<bool>(&screen, "javax/microedition/lcdui/TestYieldingPaintScreen", "sawRelease", "Z")
                    .await?,
                "the other thread's paint returned"
            );
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestYieldingPaintScreen", "seenClipWidth", "I")
                    .await?,
                2,
                "the other paint did not touch this one's clip"
            );
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestYieldingPaintScreen", "paints", "I")
                    .await?,
                1
            );
            assert!(
                jvm.get_field::<bool>(&display, "javax/microedition/lcdui/Display", "repaintPending", "Z")
                    .await?,
                "the skipped paint is still owed"
            );

            let _: () = jvm
                .invoke_virtual(&display, "javax/microedition/lcdui/Display", "serviceRepaints", "()V", ())
                .await?;
            assert_eq!(
                jvm.get_field::<i32>(&screen, "javax/microedition/lcdui/TestYieldingPaintScreen", "paints", "I")
                    .await?,
                2,
                "and it is painted next"
            );
            Ok(())
        })
    }
}
