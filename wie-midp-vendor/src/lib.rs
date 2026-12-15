#![no_std]
extern crate alloc;

pub mod classes;

use wie_jvm_support::WieJavaClassProto;

/// The class every `Graphics` of this handset is (`javax.microedition.lcdui.Graphics.handsetClass`).
pub const GRAPHICS_CLASS: &str = "mmpp/microedition/lcdui/GraphicsX";

pub fn get_protos() -> [WieJavaClassProto; 9] {
    [
        classes::com::nokia::mid::ui::DeviceControl::as_proto(),
        classes::com::nokia::mid::ui::FullCanvas::as_proto(),
        classes::mmpp::media::BackLight::as_proto(),
        classes::mmpp::media::Beep::as_proto(),
        classes::mmpp::media::LED::as_proto(),
        classes::mmpp::media::MediaPlayer::as_proto(),
        classes::mmpp::media::Vibration::as_proto(),
        classes::mmpp::microedition::lcdui::GraphicsX::as_proto(),
        classes::mmpp::phone::Phone::as_proto(),
    ]
}
