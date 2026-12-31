use alloc::{boxed::Box, vec, vec::Vec};

use wie_backend::canvas::{Image, PixelType, Rgb565Pixel, VecImageBuffer, decode_image};
use wie_util::{Result, WieError};

use wipi_types::wipic::{WIPICImage, WIPICIndirectPtr, WIPICWord};

use crate::{api::graphics::framebuffer::FrameBuffer, context::WIPICContext};

/// `MC_grpCreateImage`'s record, with the image stored at the handset's 16bpp. Titles take the buffer
/// `MC_grpGetImageFrameBuffer` hands back and read it as RGB565 themselves — the display info says 16
/// — so a decoded 32bpp ARGB buffer came out as alternating garbage columns over the left half of
/// every picture (LGT: docs/report/0462; KTF: 5cb2f7a4c1b7, which never calls `MC_grpDrawImage`).
/// A transparent pixel keeps its colour too: titles key transparency on a colour they read out of the
/// image. The alpha goes beside it as an 8bpp `mask`, which the draw paths apply (`image_alpha`).
pub fn create_wipi_image(context: &mut dyn WIPICContext, buf: WIPICIndirectPtr, offset: WIPICWord, len: WIPICWord) -> Result<WIPICImage> {
    let image = decode(context, buf, offset, len)?;
    let colors = image.colors();
    let mut mask = FrameBuffer::empty();
    if colors.iter().any(|color| color.a != 0xff) {
        mask = FrameBuffer::new(context, image.width(), image.height(), 8)?;
        mask.write(context, &colors.iter().map(|color| color.a).collect::<Vec<_>>())?;
    }
    let pixels = colors.into_iter().map(Rgb565Pixel::from_color).collect();
    let rgb565 = VecImageBuffer::<Rgb565Pixel>::from_raw(image.width(), image.height(), pixels);

    Ok(WIPICImage {
        img: FrameBuffer::from_image(context, &rgb565)?.0,
        mask: mask.0,
        loop_count: 0,
        delay: 0,
        animated: 0,
        buf,
        offset,
        current: 0,
        len,
    })
}

fn decode(context: &mut dyn WIPICContext, buf: WIPICIndirectPtr, offset: WIPICWord, len: WIPICWord) -> Result<Box<dyn Image>> {
    let address = context.data_ptr(buf)?.checked_add(offset).ok_or(WieError::AllocationFailure)?;
    let mut data = vec![0; len as usize];
    context.read_bytes(address, &mut data)?;
    decode_image(&data)
}

pub fn decode_image_framebuffer(context: &mut dyn WIPICContext, buf: WIPICIndirectPtr, offset: WIPICWord, len: WIPICWord) -> Result<FrameBuffer> {
    let image = decode(context, buf, offset, len)?;
    FrameBuffer::from_image(context, &*image)
}
