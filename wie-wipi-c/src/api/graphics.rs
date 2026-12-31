mod framebuffer;
mod grp_context;
mod image;
pub mod primitives;

pub use framebuffer::FrameBuffer;
pub use grp_context::WIPICGraphicsContextIdx;
pub use image::decode_image_framebuffer;

use alloc::{vec, vec::Vec};
use core::mem::size_of;

use wie_backend::{
    Event,
    canvas::{ArgbPixel, Clip, Color, FONT_SIZE, Image, ImageBuffer, PixelType, Rgb565Pixel, VecImageBuffer, encode_bmp, string_width},
};
use wie_util::{Result, read_generic, write_generic};

use wipi_types::wipic::{WIPICDisplayInfo, WIPICFramebuffer, WIPICGraphicsContext, WIPICImage, WIPICIndirectPtr, WIPICWord};

use crate::{context::WIPICContext, globals::SCREEN_FRAMEBUFFER_PTR};

use self::image::create_wipi_image;

const FRAMEBUFFER_DEPTH: u32 = 16; // XXX hardcode to 16bpp as some apps require a 16bpp framebuffer

/// Upstream's `MC_grpFillPolygon` stub. LGT's `0xf0` stays on our `draw_polygon` (the outline).
pub async fn fill_polygon(
    _context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    x_points: WIPICWord,
    y_points: WIPICWord,
    n_points: i32,
    pgc: WIPICWord,
) -> Result<()> {
    tracing::warn!("stub MC_grpFillPolygon({:#x}, {x_points:#x}, {y_points:#x}, {n_points}, {pgc:#x})", dst.0);

    Ok(())
}

pub async fn get_screen_framebuffer(context: &mut dyn WIPICContext, a0: WIPICWord) -> Result<WIPICIndirectPtr> {
    screen_framebuffer(context, a0, 0)
}

/// The handle `screen_framebuffer` handed out, or 0 before the first call.
pub fn screen_framebuffer_handle(context: &dyn WIPICContext) -> Result<u32> {
    read_generic(context, SCREEN_FRAMEBUFFER_PTR)
}

/// `spare_rows` are allocated below the reported height and never presented — room for a carrier
/// whose titles draw past the height they are told (LGT: `wie_lgt`'s `softkey_rows`).
pub fn screen_framebuffer(context: &mut dyn WIPICContext, a0: WIPICWord, spare_rows: u32) -> Result<WIPICIndirectPtr> {
    tracing::debug!("MC_grpGetScreenFrameBuffer({a0:#x})");

    let framebuffer_ptr: u32 = read_generic(context, SCREEN_FRAMEBUFFER_PTR)?;
    if framebuffer_ptr != 0 {
        return Ok(WIPICIndirectPtr(framebuffer_ptr));
    }

    let (width, height) = {
        let platform = context.system().platform();
        let screen = platform.screen();
        (screen.width(), screen.height())
    };

    let mut framebuffer = FrameBuffer::new(context, width, height + spare_rows, FRAMEBUFFER_DEPTH)?;
    framebuffer.0.height = height;

    let memory = context.alloc(size_of::<WIPICFramebuffer>() as WIPICWord)?;
    write_generic(context, context.data_ptr(memory)?, framebuffer.0)?;
    write_generic(context, SCREEN_FRAMEBUFFER_PTR, memory.0)?;

    Ok(memory)
}

/// Keeps the native screen framebuffer and the Java screen image one picture, at each Java paint
/// (KTF Java mode).
///
/// On the handset they are one memory, so a title may draw natively, call `Card.repaint`, and never
/// `MC_grpFlushLcd` (docs/report/0361). Here they are two buffers, synced both ways per paint: native
/// pixels changed since the last sync go onto the Java image, and Java pixels changed since then go
/// into the native framebuffer. A title that draws in Java and merely holds the framebuffer keeps
/// its picture; one that clears the screen in Java and redraws natively in the same colour — which
/// no value diff sees — still gets its native picture back.
// ponytail: a pixel both sides changed between two paints goes to native whatever the real order
// was; a per-draw dirty log would settle it if a title ever shows it.
#[derive(Default)]
pub struct ScreenFramebufferSync {
    native: Vec<u8>,
    java: Vec<u8>,
}

impl ScreenFramebufferSync {
    /// Returns whether any native pixel went onto `target`.
    pub fn compose(&mut self, context: &mut dyn WIPICContext, current: &dyn Image, target: &mut dyn ImageBuffer) -> Result<bool> {
        let handle: u32 = read_generic(context, SCREEN_FRAMEBUFFER_PTR)?;
        if handle == 0 {
            return Ok(false);
        }

        self.compose_framebuffer(context, WIPICIndirectPtr(handle), current, target)
    }

    fn compose_framebuffer(
        &mut self,
        context: &mut dyn WIPICContext,
        handle: WIPICIndirectPtr,
        current: &dyn Image,
        target: &mut dyn ImageBuffer,
    ) -> Result<bool> {
        let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(handle)?)?);
        let native = framebuffer.image(context)?;
        let mut native_raw = native.raw().into_owned();
        let java_raw = current.raw().into_owned();
        if self.native.len() != native_raw.len() || self.java.len() != java_raw.len() {
            // first sight: all of native counts as changed, black included
            self.native = native_raw.iter().map(|x| !x).collect();
            self.java = java_raw.clone();
        }

        let (nb, jb) = (native.bytes_per_pixel() as usize, current.bytes_per_pixel() as usize);
        let (nw, jw) = (native.width() as usize, current.width() as usize);
        let width = nw.min(jw);
        let height = native.height().min(current.height()) as usize;
        let mut mirrored = false;
        let mut drawn = false;
        for y in 0..height {
            let at_native = |x: usize| (y * nw + x) * nb..(y * nw + x + 1) * nb;
            let at_java = |x: usize| (y * jw + x) * jb..(y * jw + x + 1) * jb;
            let mut x = 0;
            while x < width {
                let start = x;
                while x < width && native_raw[at_native(x)] != self.native[at_native(x)] {
                    x += 1;
                }
                if x > start {
                    let colors: Vec<Color> = (start..x).map(|x| native.get_pixel(x as _, y as _)).collect();
                    target.put_pixels(start as _, y as _, (x - start) as _, &colors);
                    drawn = true;
                    continue;
                }

                if java_raw[at_java(x)] != self.java[at_java(x)] {
                    let color = current.get_pixel(x as _, y as _);
                    let pixel = match nb {
                        2 => bytemuck::bytes_of(&Rgb565Pixel::from_color(color)).to_vec(),
                        _ => bytemuck::bytes_of(&ArgbPixel::from_color(color)).to_vec(),
                    };
                    native_raw[at_native(x)].copy_from_slice(&pixel);
                    mirrored = true;
                }
                x += 1;
            }
        }

        if mirrored {
            framebuffer.write(context, &native_raw)?;
        }
        self.native = native_raw;
        self.java = current.raw().into_owned();

        Ok(drawn)
    }
}

/// A KTF title's graphics context: the same fields as `WIPICGraphicsContext` with every one a word,
/// `clip` and `offset` included (64 bytes). Measured on 3151fdc167b6, whose own SetContext writes
/// TRANS at +0x1c, ALPHA at +0x20 (and +0x30), OFFSET at +0x24/+0x28 and PIXELOP at +0x2c, calling
/// `MC_grpSetContext` only for the other indices (docs/report/0463). Read through the 52-byte layout,
/// its ALPHA write became the pixel-op pointer the blit then called (`0x7d00f81f` · 7da00ecd4804
/// `0x3000f81f`, the same studio) and its key colour was never seen. Only KTF SDK images get it: the
/// `wipi` crate that builds keydraw_ktf lays the record out packed, and LGT keeps its own (`wie-lgt`).
fn read_grp_ctx(context: &dyn WIPICContext, ptr: WIPICWord) -> Result<WIPICGraphicsContext> {
    if !context.wide_graphics_context() {
        return read_generic(context, ptr);
    }
    let w: [WIPICWord; 16] = read_generic(context, ptr)?;
    Ok(WIPICGraphicsContext {
        mask: w[0],
        clip: [w[1], w[2], w[3], w[4]].map(|value| value as u16),
        fgpxl: w[5],
        bgpxl: w[6],
        transpxl: w[7],
        alpha: w[8],
        offset: [w[9], w[10]].map(|value| value as u16),
        pixel_op_func_ptr: w[11],
        param1: w[12],
        reserved: w[13],
        font: w[14],
        style: w[15],
    })
}

fn write_grp_ctx(context: &mut dyn WIPICContext, ptr: WIPICWord, c: WIPICGraphicsContext) -> Result<()> {
    if !context.wide_graphics_context() {
        return write_generic(context, ptr, c);
    }
    let word = |value: u16| i32::from(value as i16) as WIPICWord;
    let [c0, c1, c2, c3] = c.clip.map(word);
    let [o0, o1] = c.offset.map(word);
    write_generic(
        context,
        ptr,
        [
            c.mask,
            c0,
            c1,
            c2,
            c3,
            c.fgpxl,
            c.bgpxl,
            c.transpxl,
            c.alpha,
            o0,
            o1,
            c.pixel_op_func_ptr,
            c.param1,
            c.reserved,
            c.font,
            c.style,
        ],
    )
}

/// The mask bit a set clip carries: WIPI marks a context field it holds as `1 << <field>_IDX`, and
/// CLIP_IDX is 0. Only `MC_grpSetContext(CLIP)` sets it here, so a context a title never clipped
/// draws exactly as before.
const CLIP_MASK: WIPICWord = 1;

/// `clip` narrowed to the context's clip when one is set. The context's rectangle is x1, y1, x2, y2
/// inclusive — LGT's record names the words that way (`clip_x1` … `clip_y2`), and 362c57e2b2b7's
/// values fit it: it sets [79, 143, 109, 172], draws a 62-wide image at x 47, then the same
/// image at 76 under [108, 143, 138, 172] — a logo revealed one 30-pixel window at a time. Drawn
/// unclipped, every window showed the whole image and the screen filled with overlapping copies.
/// ponytail: the pixel-op blit (`blit_with_pixel_op`) does not clip; no title clips and keys at once.
/// Text is the deliberate exception (`draw_string`).
fn context_clip(context: &dyn WIPICContext, p_gctx: WIPICWord, clip: Clip) -> Result<Clip> {
    if p_gctx == 0 {
        return Ok(clip);
    }
    let gctx = read_grp_ctx(context, p_gctx)?;
    if gctx.mask & CLIP_MASK == 0 {
        return Ok(clip);
    }
    let [x1, y1, x2, y2] = gctx.clip.map(|value| i32::from(value as i16));
    Ok(clip.intersect(&Clip {
        x: x1,
        y: y1,
        width: (i64::from(x2) + 1 - i64::from(x1)).max(0) as u32,
        height: (i64::from(y2) + 1 - i64::from(y1)).max(0) as u32,
    }))
}

pub async fn init_context(context: &mut dyn WIPICContext, p_grp_ctx: WIPICWord) -> Result<()> {
    tracing::debug!("MC_grpInitContext({p_grp_ctx:#x})");

    let grp_ctx = WIPICGraphicsContext::default();
    write_grp_ctx(context, p_grp_ctx, grp_ctx)?;
    Ok(())
}

pub async fn set_context(context: &mut dyn WIPICContext, p_grp_ctx: WIPICWord, op: WIPICGraphicsContextIdx, pv: WIPICWord) -> Result<()> {
    tracing::debug!("MC_grpSetContext({p_grp_ctx:#x}, {op:?}, {pv:#x})");

    let mut grp_ctx: WIPICGraphicsContext = read_grp_ctx(context, p_grp_ctx)?;
    match op {
        // A null clip is «no clip»: 362c57e2b2b7 passes 0 here in its startApp, and reading the four
        // words through it ended the boot. It goes back to the MC_grpInitContext state.
        // ponytail: OffsetIdx reads through pv the same way; no title passes it null.
        WIPICGraphicsContextIdx::ClipIdx if pv == 0 => {
            grp_ctx.clip = WIPICGraphicsContext::default().clip;
            grp_ctx.mask &= !CLIP_MASK;
        }
        WIPICGraphicsContextIdx::ClipIdx => {
            let clip: [i32; 4] = read_generic(context, pv)?;
            grp_ctx.clip = clip.map(|value| value as u16);
            grp_ctx.mask |= CLIP_MASK;
        }
        WIPICGraphicsContextIdx::FgPixelIdx => {
            grp_ctx.fgpxl = pv as _;
        }
        WIPICGraphicsContextIdx::BgPixelIdx => {
            grp_ctx.bgpxl = pv as _;
        }
        WIPICGraphicsContextIdx::TransPixelIdx => {
            grp_ctx.transpxl = pv as _;
        }
        WIPICGraphicsContextIdx::AlphaIdx => {
            grp_ctx.alpha = pv as _;
            // grp_ctx.pixel_op_func_ptr = todo!();
            // grp_ctx.param1 = todo!();
        }
        WIPICGraphicsContextIdx::PixelopIdx => {
            grp_ctx.pixel_op_func_ptr = pv;
        }
        WIPICGraphicsContextIdx::PixelParam1Idx => {
            grp_ctx.param1 = pv;
        }
        WIPICGraphicsContextIdx::FontIdx => {
            grp_ctx.font = pv;
        }
        WIPICGraphicsContextIdx::StyleIdx => {
            grp_ctx.style = pv;
        }
        WIPICGraphicsContextIdx::OffsetIdx => {
            let offset: [i32; 2] = read_generic(context, pv)?;
            grp_ctx.offset = offset.map(|value| value as u16);
        }
        _ => {
            tracing::warn!("MC_grpSetContext({p_grp_ctx:#x}, {op:?}, {pv:#x}): ignoring invalid op");
        }
    }
    write_grp_ctx(context, p_grp_ctx, grp_ctx)?;

    Ok(())
}

pub async fn get_context(context: &mut dyn WIPICContext, p_grp_ctx: WIPICWord, op: WIPICGraphicsContextIdx, pv: WIPICWord) -> Result<()> {
    tracing::debug!("MC_grpGetContext({p_grp_ctx:#x}, {op:?}, {pv:#x})");

    let grp_ctx: WIPICGraphicsContext = read_grp_ctx(context, p_grp_ctx)?;
    match op {
        WIPICGraphicsContextIdx::ClipIdx => write_generic(context, pv, grp_ctx.clip.map(|value| i32::from(value as i16)))?,
        WIPICGraphicsContextIdx::FgPixelIdx => write_generic(context, pv, grp_ctx.fgpxl)?,
        WIPICGraphicsContextIdx::BgPixelIdx => write_generic(context, pv, grp_ctx.bgpxl)?,
        WIPICGraphicsContextIdx::TransPixelIdx => write_generic(context, pv, grp_ctx.transpxl)?,
        WIPICGraphicsContextIdx::AlphaIdx => write_generic(context, pv, grp_ctx.alpha)?,
        WIPICGraphicsContextIdx::PixelopIdx => write_generic(context, pv, grp_ctx.pixel_op_func_ptr)?,
        WIPICGraphicsContextIdx::PixelParam1Idx => write_generic(context, pv, grp_ctx.param1)?,
        WIPICGraphicsContextIdx::FontIdx => write_generic(context, pv, grp_ctx.font)?,
        WIPICGraphicsContextIdx::StyleIdx => write_generic(context, pv, grp_ctx.style)?,
        WIPICGraphicsContextIdx::OffsetIdx => write_generic(context, pv, grp_ctx.offset.map(|value| i32::from(value as i16)))?,
        _ => tracing::warn!("MC_grpGetContext({p_grp_ctx:#x}, {op:?}, {pv:#x}): ignoring invalid op"),
    }

    Ok(())
}

pub async fn put_pixel(context: &mut dyn WIPICContext, dst_fb: WIPICIndirectPtr, x: i32, y: i32, p_gctx: WIPICWord) -> Result<()> {
    tracing::debug!("MC_grpPutPixel({:#x}, {x}, {y}, {p_gctx:?})", dst_fb.0);

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst_fb)?)?);
    let gctx: WIPICGraphicsContext = read_grp_ctx(context, p_gctx)?;

    let color = framebuffer.pixel_to_color(gctx.fgpxl);
    primitives::put_pixel(
        context,
        &framebuffer,
        x as _,
        y as _,
        color,
        Clip {
            x: 0,
            y: 0,
            width: framebuffer.0.width,
            height: framebuffer.0.height,
        },
    )
}

pub async fn fill_rect(context: &mut dyn WIPICContext, dst_fb: WIPICIndirectPtr, x: i32, y: i32, w: i32, h: i32, p_gctx: WIPICWord) -> Result<()> {
    tracing::debug!("MC_grpFillRect({:#x}, {x}, {y}, {w}, {h}, {p_gctx:#x})", dst_fb.0);

    if w <= 0 || h <= 0 {
        return Ok(());
    }

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst_fb)?)?);
    let gctx: WIPICGraphicsContext = read_grp_ctx(context, p_gctx)?;
    let clip = Clip {
        x: x as _,
        y: y as _,
        width: w as _,
        height: h as _,
    };

    let color = framebuffer.pixel_to_color(gctx.fgpxl);
    let clip = context_clip(context, p_gctx, clip)?;
    primitives::fill_rect(context, &framebuffer, x, y, w as u32, h as u32, color, clip)
}

#[allow(clippy::too_many_arguments)]
pub async fn draw_arc(
    context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    x: i32,
    y: i32,
    w: i32,
    h: i32,
    start_angle: i32,
    arc_angle: i32,
    p_gctx: WIPICWord,
) -> Result<()> {
    tracing::debug!("MC_grpDrawArc({:#x}, {x}, {y}, {w}, {h}, {start_angle}, {arc_angle}, {p_gctx:#x})", dst.0);

    if w <= 0 || h <= 0 {
        return Ok(());
    }

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst)?)?);
    let gctx: WIPICGraphicsContext = read_grp_ctx(context, p_gctx)?;
    let clip = Clip {
        x: x as _,
        y: y as _,
        width: w as _,
        height: h as _,
    };

    let color = framebuffer.pixel_to_color(gctx.fgpxl);
    let clip = context_clip(context, p_gctx, clip)?;
    primitives::draw_arc(context, &framebuffer, x, y, w as u32, h as u32, start_angle, arc_angle, color, clip)
}

#[allow(clippy::too_many_arguments)]
pub async fn fill_arc(
    context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    x: i32,
    y: i32,
    w: i32,
    h: i32,
    start_angle: i32,
    arc_angle: i32,
    p_gctx: WIPICWord,
) -> Result<()> {
    tracing::debug!("MC_grpFillArc({:#x}, {x}, {y}, {w}, {h}, {start_angle}, {arc_angle}, {p_gctx:#x})", dst.0);

    if w <= 0 || h <= 0 {
        return Ok(());
    }

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst)?)?);
    let gctx: WIPICGraphicsContext = read_grp_ctx(context, p_gctx)?;
    let clip = Clip {
        x: x as _,
        y: y as _,
        width: w as _,
        height: h as _,
    };

    let color = framebuffer.pixel_to_color(gctx.fgpxl);
    let clip = context_clip(context, p_gctx, clip)?;
    primitives::fill_arc(context, &framebuffer, x, y, w as u32, h as u32, start_angle, arc_angle, color, clip)
}

pub async fn create_image(
    context: &mut dyn WIPICContext,
    ptr_image: WIPICWord,
    image_data: WIPICIndirectPtr,
    offset: u32,
    len: u32,
) -> Result<WIPICWord> {
    tracing::debug!("MC_grpCreateImage({ptr_image:#x}, {:#x}, {offset}, {len})", image_data.0);

    let image = create_wipi_image(context, image_data, offset, len)?;

    let memory = context.alloc(size_of::<WIPICImage>() as WIPICWord)?;
    write_generic(context, ptr_image, memory)?;
    write_generic(context, context.data_ptr(memory)?, image)?;

    Ok(1) // MC_GRP_IMAGE_DONE
}

/// `MC_grpEncodeImage(src, x, y, w, h, *len)`: the region as image bytes in a new memory block, whose
/// id is returned and `*len` its size — what `MC_grpCreateImage(img, bufID, off, len)` reads back.
/// BMP, the handsets' own format. An empty region is 0 with `*len` untouched.
pub async fn encode_image(
    context: &mut dyn WIPICContext,
    src: WIPICIndirectPtr,
    x: i32,
    y: i32,
    w: i32,
    h: i32,
    p_len: WIPICWord,
) -> Result<WIPICWord> {
    tracing::debug!("MC_grpEncodeImage({:#x}, {x}, {y}, {w}, {h}, {p_len:#x})", src.0);

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(src)?)?);
    let image = framebuffer.image(context)?;
    let (x0, y0) = (x.clamp(0, image.width() as i32), y.clamp(0, image.height() as i32));
    let x1 = x.saturating_add(w).clamp(x0, image.width() as i32);
    let y1 = y.saturating_add(h).clamp(y0, image.height() as i32);
    if x1 == x0 || y1 == y0 {
        return Ok(0);
    }

    let mut region = VecImageBuffer::<ArgbPixel>::new((x1 - x0) as u32, (y1 - y0) as u32);
    for row in y0..y1 {
        for col in x0..x1 {
            region.put_pixel(col - x0, row - y0, image.get_pixel(col, row));
        }
    }
    let data = encode_bmp(&region)?;
    let memory = context.alloc(data.len() as WIPICWord)?;
    let ptr_data = context.data_ptr(memory)?;
    context.write_bytes(ptr_data, &data)?;
    if p_len != 0 {
        write_generic(context, p_len, data.len() as WIPICWord)?;
    }

    Ok(memory.0)
}

pub async fn destroy_image(context: &mut dyn WIPICContext, image: WIPICIndirectPtr) -> Result<()> {
    tracing::debug!("MC_grpDestroyImage({:#x})", image.0);

    if image.0 == 0 {
        return Ok(()); // see `get_image_property`
    }
    // The pixels (and an LGT image's mask) are their own allocations; freeing only the record leaked them.
    let backing: WIPICImage = read_generic(context, context.data_ptr(image)?)?;
    for buf in [backing.img.buf, backing.mask.buf] {
        if buf.0 != 0 {
            context.free(buf)?;
        }
    }
    context.free(image)?;

    Ok(())
}

#[allow(clippy::too_many_arguments)]
pub async fn draw_image(
    context: &mut dyn WIPICContext,
    framebuffer: WIPICIndirectPtr,
    dx: i32,
    dy: i32,
    w: i32,
    h: i32,
    image: WIPICIndirectPtr,
    sx: i32,
    sy: i32,
    graphics_context: WIPICWord,
) -> Result<()> {
    tracing::debug!(
        "MC_grpDrawImage({:#x}, {dx}, {dy}, {w}, {h}, {:#x}, {sx}, {sy}, {graphics_context:#x})",
        framebuffer.0,
        image.0
    );
    if image.0 == 0 {
        return Ok(()); // see `get_image_property`
    }

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(framebuffer)?)?);
    let image: WIPICImage = read_generic(context, context.data_ptr(image)?)?;

    // only the part of the image this draw reads: `Canvas::draw` stays inside [sx, sx + w) x [sy, sy + h)
    let (x0, y0) = (sx.max(0), sy.max(0));
    let x1 = (sx as i64 + w as i64).min(image.img.width as i64);
    let y1 = (sy as i64 + h as i64).min(image.img.height as i64);
    if x0 as i64 >= x1 || y0 as i64 >= y1 {
        return Ok(());
    }
    let region = Clip {
        x: x0,
        y: y0,
        width: (x1 - x0 as i64) as u32,
        height: (y1 - y0 as i64) as u32,
    };
    let mask = image_mask(&image).map(FrameBuffer);
    let src_image = FrameBuffer(image.img).region_image(context, region, mask.as_ref())?;
    let clip = Clip {
        x: dx as _,
        y: dy as _,
        width: w as _,
        height: h as _,
    };

    let clip = context_clip(context, graphics_context, clip)?;
    primitives::draw_image(context, &framebuffer, dx, dy, w as u32, h as u32, &*src_image, sx, sy, clip)
}

/// The alpha of an image whose colours are stored without it: LGT's `MC_grpCreateImage` keeps the
/// pixels at the handset's 16bpp and the transparency beside them in `mask`, one byte per pixel.
/// `None` when the image carries no such mask (its pixels are opaque or hold their own alpha).
pub fn image_alpha(context: &mut dyn WIPICContext, image: &WIPICImage) -> Result<Option<Vec<u8>>> {
    let Some(mask) = image_mask(image) else {
        return Ok(None);
    };
    let mut alpha = vec![0; (mask.bpl * mask.height) as usize];
    context.read_bytes(context.data_ptr(mask.buf)?, &mut alpha)?;
    Ok(Some(alpha))
}

fn image_mask(image: &WIPICImage) -> Option<WIPICFramebuffer> {
    let mask = image.mask;
    (mask.bpp == 8 && mask.buf.0 != 0 && (mask.width, mask.height) == (image.img.width, image.img.height)).then_some(mask)
}

pub async fn flush_lcd(
    context: &mut dyn WIPICContext,
    i: WIPICWord,
    framebuffer: WIPICIndirectPtr,
    x: WIPICWord,
    y: WIPICWord,
    w: WIPICWord,
    h: WIPICWord,
) -> Result<()> {
    tracing::debug!("MC_grpFlushLcd({i:#x}, {:#x}, {x:#x}, {y:#x}, {w:#x}, {h:#x})", framebuffer.0);

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(framebuffer)?)?);

    let src_canvas = framebuffer.image(context)?;

    let platform = context.system().platform();
    let screen = platform.screen();

    screen.paint(&*src_canvas);

    Ok(())
}

pub async fn get_pixel_from_rgb(_context: &mut dyn WIPICContext, r: i32, g: i32, b: i32) -> Result<WIPICWord> {
    tracing::debug!("MC_grpGetPixelFromRGB({r:#x}, {g:#x}, {b:#x})");
    if (r > 0xff) || (g > 0xff) | (b > 0xff) {
        tracing::debug!("MC_grpGetPixelFromRGB({r:#x}, {g:#x}, {b:#x}): value clipped to 8 bits");
    }

    let color = Rgb565Pixel::from_color(Color {
        a: 0xff,
        r: r as u8,
        g: g as u8,
        b: b as u8,
    });

    Ok(color as WIPICWord)
}

pub async fn get_rgb_from_pixel(context: &mut dyn WIPICContext, pixel: i32, r: WIPICWord, g: WIPICWord, b: WIPICWord) -> Result<i32> {
    tracing::debug!("MC_grpGetRGBFromPixel({pixel}, {r:#x}, {g:#x}, {b:#x})");

    let color = Rgb565Pixel::to_color(pixel as u16);

    write_generic(context, r, color.r as i32)?;
    write_generic(context, g, color.g as i32)?;
    write_generic(context, b, color.b as i32)?;

    Ok(pixel)
}

pub async fn get_display_info(context: &mut dyn WIPICContext, reserved: WIPICWord, out_ptr: WIPICWord) -> Result<WIPICWord> {
    tracing::debug!("MC_grpGetDisplayInfo({reserved:#x}, {out_ptr:#x})");

    assert_eq!(reserved, 0);

    let platform = context.system().platform();
    let screen = platform.screen();

    let info = WIPICDisplayInfo {
        bpp: FRAMEBUFFER_DEPTH,
        depth: 16,
        width: screen.width(),
        height: screen.height(),
        bpl: 2 * screen.width(),
        color_type: 1, // 1==MC_GRP_DIRECT_COLOR_TYPE
        red_mask: 0xf800,
        green_mask: 0x7e0,
        blue_mask: 0x1f,
    };

    write_generic(context, out_ptr, info)?;
    Ok(1)
}

#[allow(clippy::too_many_arguments)]
pub async fn copy_area(
    context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    dx: i32,
    dy: i32,
    w: i32,
    h: i32,
    x: i32,
    y: i32,
    pgc: WIPICWord,
) -> Result<()> {
    tracing::debug!("MC_grpCopyArea({:#x}, {dx}, {dy}, {w}, {h}, {x}, {y}, {pgc:#x})", dst.0);

    if w < 0 || h < 0 {
        tracing::warn!("Skipping negative dimension");

        return Ok(());
    }

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst)?)?);

    let clip = Clip {
        x: dx as _,
        y: dy as _,
        width: w as _,
        height: h as _,
    };

    let clip = context_clip(context, pgc, clip)?;
    primitives::copy_area(context, &framebuffer, dx, dy, w as u32, h as u32, x, y, clip)
}

pub async fn create_offscreen_framebuffer(context: &mut dyn WIPICContext, w: i32, h: i32) -> Result<WIPICIndirectPtr> {
    tracing::debug!("MC_grpCreateOffScreenFrameBuffer({w}, {h})");

    let framebuffer = FrameBuffer::new(context, w as _, h as _, FRAMEBUFFER_DEPTH)?;

    let memory = context.alloc(size_of::<WIPICFramebuffer>() as WIPICWord)?;
    write_generic(context, context.data_ptr(memory)?, framebuffer.0)?;

    Ok(memory)
}

pub async fn destroy_offscreen_framebuffer(context: &mut dyn WIPICContext, framebuffer: WIPICIndirectPtr) -> Result<()> {
    tracing::debug!("MC_grpDestroyOffScreenFrameBuffer({:#x})", framebuffer.0);

    // The pixels are a second allocation (`FrameBuffer::new`). Freeing only the record leaked
    // them: 7e2247bdf565 makes and drops a 9x11 buffer ~400 times a second and filled the
    // 256-byte bucket in about 5 minutes.
    if let Some(record) = read_framebuffer_or_null(context, framebuffer)?
        && record.buf.0 != 0
    {
        context.free(record.buf)?;
    }
    context.free(framebuffer)?;

    Ok(())
}

#[allow(clippy::too_many_arguments)]
pub async fn copy_frame_buffer(
    context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    dx: i32,
    dy: i32,
    w: i32,
    h: i32,
    src: WIPICIndirectPtr,
    sx: i32,
    sy: i32,
    pgc: WIPICWord,
) -> Result<()> {
    tracing::debug!(
        "MC_grpCopyFrameBuffer({:#x}, {dx}, {dy}, {w}, {h}, {:#x}, {sx}, {sy}, {pgc:#x})",
        dst.0,
        src.0
    );

    let src_framebuffer = FrameBuffer(read_generic(context, context.data_ptr(src)?)?);
    let dst_framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst)?)?);

    let clip = Clip {
        x: dx as _,
        y: dy as _,
        width: w as _,
        height: h as _,
    };

    let clip = context_clip(context, pgc, clip)?;
    primitives::copy_framebuffer(context, &dst_framebuffer, dx, dy, w as u32, h as u32, &src_framebuffer, sx, sy, clip)
}

// KTF titles key their sprites the same way LGT ones do, but through the API: they set the proc with
// `MC_grpSetContext(PIXELOP)` on the context they hand to `MC_grpDrawImage`/`MC_grpCopyFrameBuffer`.
// Read from two titles (docs/report/0447): one keys glyph tiles on magenta and returns its text
// colour for the rest, so without the proc the glyphs were drawn on magenta boxes.
#[allow(clippy::too_many_arguments)]
pub async fn draw_image_with_context_pixel_op(
    context: &mut dyn WIPICContext,
    framebuffer: WIPICIndirectPtr,
    dx: i32,
    dy: i32,
    w: i32,
    h: i32,
    image: WIPICIndirectPtr,
    sx: i32,
    sy: i32,
    graphics_context: WIPICWord,
) -> Result<()> {
    if image.0 == 0 {
        return Ok(()); // see `get_image_property`
    }
    // A `WIPICImage` starts with its `img` framebuffer, so the image handle reads as one.
    let (pixel_op, args) = context_pixel_op(context, graphics_context)?;
    if !blit_with_pixel_op(context, framebuffer, dx, dy, w, h, image, sx, sy, pixel_op, args, true).await? {
        draw_image(context, framebuffer, dx, dy, w, h, image, sx, sy, graphics_context).await?;
    }
    Ok(())
}

#[allow(clippy::too_many_arguments)]
pub async fn copy_frame_buffer_with_context_pixel_op(
    context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    dx: i32,
    dy: i32,
    w: i32,
    h: i32,
    src: WIPICIndirectPtr,
    sx: i32,
    sy: i32,
    pgc: WIPICWord,
) -> Result<()> {
    let (pixel_op, args) = context_pixel_op(context, pgc)?;
    if !blit_with_pixel_op(context, dst, dx, dy, w, h, src, sx, sy, pixel_op, args, false).await? {
        copy_frame_buffer(context, dst, dx, dy, w, h, src, sx, sy, pgc).await?;
    }
    Ok(())
}

fn context_pixel_op(context: &mut dyn WIPICContext, graphics_context: WIPICWord) -> Result<(WIPICWord, PixelOpArgs)> {
    if graphics_context == 0 {
        return Ok((0, PixelOpArgs::SrcDstParam1(0)));
    }
    let grp_ctx: WIPICGraphicsContext = read_grp_ctx(context, graphics_context)?;
    Ok((grp_ctx.pixel_op_func_ptr, PixelOpArgs::SrcDstParam1(grp_ctx.param1)))
}

/// How a title's pixel-op proc takes its pixels — the two carriers disagree, both read off the procs.
pub enum PixelOpArgs {
    /// LGT: `proc(dst, src)` (docs/report/0399).
    DstSrc,
    /// KTF: `proc(src, dst, param1)` — the WIPI `MC_GrpPixelOpProc` order (docs/report/0447).
    SrcDstParam1(WIPICWord),
}

/// Blit through a title's per-pixel proc on 16-bit pixels. `false` when there is no proc (or the
/// target is not 16-bit): the caller blits as before.
#[allow(clippy::too_many_arguments)]
pub async fn blit_with_pixel_op(
    context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    dx: i32,
    dy: i32,
    width: i32,
    height: i32,
    src: WIPICIndirectPtr,
    sx: i32,
    sy: i32,
    pixel_op: WIPICWord,
    args: PixelOpArgs,
    source_is_image: bool,
) -> Result<bool> {
    let target: WIPICFramebuffer = read_generic(context, context.data_ptr(dst)?)?;
    let source: WIPICFramebuffer = read_generic(context, context.data_ptr(src)?)?;
    if pixel_op == 0 || target.bpp != 16 || !matches!(source.bpp, 16 | 32) {
        return Ok(false);
    }
    let alpha = if source_is_image {
        let image: WIPICImage = read_generic(context, context.data_ptr(src)?)?;
        image_alpha(context, &image)?
    } else {
        None
    };
    tracing::debug!(
        "pixel op {pixel_op:#x}: {:#x} ({dx}, {dy}, {width}x{height}) <- {:#x} ({sx}, {sy})",
        dst.0,
        src.0
    );

    let x0 = 0.max(-dx).max(-sx);
    let y0 = 0.max(-dy).max(-sy);
    let x1 = width.min(target.width as i32 - dx).min(source.width as i32 - sx);
    let y1 = height.min(target.height as i32 - dy).min(source.height as i32 - sy);
    if x0 >= x1 {
        return Ok(true);
    }
    let bytes_per_pixel = source.bpp / 8;
    let target_base = context.data_ptr(target.buf)?;
    let source_base = context.data_ptr(source.buf)?;
    let mut source_row = vec![0u8; ((x1 - x0) as u32 * bytes_per_pixel) as usize];
    let mut target_row = vec![0u16; (x1 - x0) as usize];
    // The procs read only their arguments and the title's globals, which cannot change mid-blit.
    let mut results = alloc::collections::BTreeMap::new();
    for y in y0..y1 {
        let source_at = source_base + (sy + y) as u32 * source.bpl + (sx + x0) as u32 * bytes_per_pixel;
        let target_at = target_base + (dy + y) as u32 * target.bpl + (dx + x0) as u32 * 2;
        context.read_bytes(source_at, &mut source_row)?;
        context.read_bytes(target_at, bytemuck::cast_slice_mut(&mut target_row))?;
        let alpha_at = ((sy + y) as u32 * source.width + (sx + x0) as u32) as usize;
        for (i, (target_pixel, source_pixel)) in target_row.iter_mut().zip(source_row.chunks_exact(bytes_per_pixel as usize)).enumerate() {
            // The proc compares 16-bit pixels, so a decoded (ARGB) image pixel goes in as the RGB565
            // value it would have on the handset; a fully transparent one is skipped like the shared blit.
            if alpha.as_ref().is_some_and(|alpha| alpha[alpha_at + i] == 0) {
                continue;
            }
            let source_pixel = if bytes_per_pixel == 2 {
                u16::from_le_bytes([source_pixel[0], source_pixel[1]])
            } else {
                let color = ArgbPixel::to_color(u32::from_le_bytes([source_pixel[0], source_pixel[1], source_pixel[2], source_pixel[3]]));
                if color.a == 0 {
                    continue;
                }
                Rgb565Pixel::from_color(color)
            };
            let pair = (*target_pixel as u32) << 16 | source_pixel as u32;
            *target_pixel = match results.get(&pair) {
                Some(&result) => result,
                None => {
                    let (target, source) = (*target_pixel as u32, source_pixel as u32);
                    let result = match args {
                        PixelOpArgs::DstSrc => context.call_function(pixel_op, &[target, source]).await?,
                        PixelOpArgs::SrcDstParam1(param1) => context.call_function(pixel_op, &[source, target, param1]).await?,
                    } as u16;
                    results.insert(pair, result);
                    result
                }
            };
        }
        context.write_bytes(target_at, bytemuck::cast_slice(&target_row))?;
    }
    Ok(true)
}

pub async fn get_font(_: &mut dyn WIPICContext, face: i32, size: i32, style: i32) -> Result<i32> {
    tracing::warn!("stub MC_grpGetFont({face}, {size}, {style})");

    Ok(0)
}

pub async fn get_font_height(_: &mut dyn WIPICContext, font: i32) -> Result<i32> {
    tracing::warn!("stub MC_grpGetFontHeight({font})");

    Ok(12)
}

pub async fn get_font_ascent(_: &mut dyn WIPICContext, font: i32) -> Result<i32> {
    tracing::warn!("stub MC_grpGetFontAscent({font})");

    Ok(10)
}

pub async fn get_font_descent(_: &mut dyn WIPICContext, font: i32) -> Result<i32> {
    tracing::warn!("stub MC_grpGetFontDescent({font})");

    Ok(2)
}

pub async fn get_string_width(context: &mut dyn WIPICContext, font: i32, ptr_string: WIPICWord, length: i32) -> Result<i32> {
    tracing::debug!("MC_grpGetStringWidth({font}, {ptr_string:#x}, {length})");

    let Some(string) = primitives::read_text(context, ptr_string, length, true)? else {
        return Ok(0);
    };
    Ok(string_width(context.system().platform().font(), &string, FONT_SIZE) as i32)
}

pub async fn draw_string(
    context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    x: i32,
    y: i32,
    ptr_string: WIPICWord,
    length: i32,
    pgc: WIPICWord,
) -> Result<()> {
    tracing::debug!("MC_grpDrawString({:#x}, {x}, {y}, {ptr_string:#x}, {length}, {pgc:#x})", dst.0);

    let Some(string) = primitives::read_text(context, ptr_string, length, false)? else {
        return Ok(());
    };

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst)?)?);
    let gctx: WIPICGraphicsContext = read_grp_ctx(context, pgc)?;

    let clip = Clip {
        x: 0,
        y: 0,
        width: framebuffer.0.width,
        height: framebuffer.0.height,
    };

    let color = framebuffer.pixel_to_color(gctx.fgpxl);
    // Not narrowed by the context clip, on purpose: this layer's glyphs sit a few pixels lower than
    // the handset's, and 4decaeed58b1 clips each text line and menu label to its box, so clipping
    // cut every line in half (its labels already overhung the button's lower edge unclipped).
    primitives::draw_text(context, &framebuffer, &string, x, y, color, clip)
}

pub async fn repaint(context: &mut dyn WIPICContext, lcd: i32, x: i32, y: i32, width: i32, height: i32) -> Result<()> {
    tracing::debug!("MC_grpRepaint({lcd}, {x}, {y}, {width}, {height})");

    // The engine hands the Redraw on, as it does `Display.repaint`'s — where the host would have, at
    // the end of the host frame's tick, and for a key handler's own repaint as soon as the handler
    // returns (`EventQueue::dispatch_event`).
    context.system().request_redraw();

    Ok(())
}

#[allow(clippy::too_many_arguments)]
pub async fn get_rgb_pixels(
    context: &mut dyn WIPICContext,
    src: WIPICIndirectPtr,
    x: i32,
    y: i32,
    w: i32,
    h: i32,
    pd: WIPICWord,
    ipl: i32,
) -> Result<()> {
    tracing::debug!("MC_grpGetRGBPixels({:#x}, {x}, {y}, {w}, {h}, {pd:#x}, {ipl})", src.0);
    if w <= 0 || h <= 0 {
        return Ok(());
    }
    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(src)?)?);
    let image = framebuffer.image(context)?;
    primitives::get_rgb_pixels(context, &*image, x, y, w, h, pd, ipl)
}

#[allow(clippy::too_many_arguments)]
pub async fn set_rgb_pixels(
    context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    x: i32,
    y: i32,
    w: i32,
    h: i32,
    psrc: WIPICWord,
    ibpl: i32,
    _pgc: WIPICWord,
) -> Result<()> {
    tracing::debug!("MC_grpSetRGBPixels({:#x}, {x}, {y}, {w}, {h}, {psrc:#x}, {ibpl})", dst.0);
    if w <= 0 || h <= 0 {
        return Ok(());
    }

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst)?)?);
    let clip = Clip {
        x: 0,
        y: 0,
        width: framebuffer.0.width,
        height: framebuffer.0.height,
    };
    primitives::set_rgb_pixels(context, &framebuffer, x, y, w, h, psrc, ibpl, clip)
}

pub async fn get_image_framebuffer(_context: &mut dyn WIPICContext, image: WIPICIndirectPtr) -> Result<WIPICIndirectPtr> {
    tracing::debug!("MC_grpGetImageFrameBuffer({:#x})", image.0);

    // WIPICImage starts with `img: WIPICFramebuffer` at offset 0,
    // so the image handle doubles as a framebuffer handle.
    Ok(image)
}

pub async fn get_image_property(context: &mut dyn WIPICContext, image: WIPICIndirectPtr, property: i32) -> Result<i32> {
    tracing::debug!("MC_grpGetImageProperty({:#x}, {property})", image.0);

    // A NULL image is one the guest never created. The handsets had readable memory at 0, so a
    // title that sizes and draws it goes on (f44271803135's first map, docs/report/ for
    // wie-ktf-dragoneyes2-connecting-wall-offline-path); here it has no size and draws nothing —
    // the host-side half of the guest null-read rule in `wie_core_arm` (docs/report/0391).
    if image.0 == 0 {
        tracing::debug!("MC_grpGetImageProperty(NULL, {property}) -> 0");
        return Ok(0);
    }
    let image: WIPICImage = read_generic(context, context.data_ptr(image)?)?;

    Ok(match property {
        4 => image.img.width as _,
        5 => image.img.height as _,
        _ => {
            tracing::warn!("unknown property {property}");
            0
        }
    })
}

pub async fn draw_rect(context: &mut dyn WIPICContext, dst: WIPICIndirectPtr, x: i32, y: i32, w: i32, h: i32, pgc: WIPICWord) -> Result<()> {
    tracing::debug!("MC_grpDrawRect({:#x}, {x}, {y}, {w}, {h}, {pgc:#x})", dst.0);

    if w <= 0 || h <= 0 {
        return Ok(());
    }

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst)?)?);
    let gctx: WIPICGraphicsContext = read_grp_ctx(context, pgc)?;
    let clip = Clip {
        x: x as _,
        y: y as _,
        width: w as _,
        height: h as _,
    };

    let color = framebuffer.pixel_to_color(gctx.fgpxl);
    let clip = context_clip(context, pgc, clip)?;
    primitives::draw_rect(context, &framebuffer, x, y, w as u32, h as u32, color, clip)
}

pub async fn draw_line(context: &mut dyn WIPICContext, dst: WIPICIndirectPtr, x1: i32, y1: i32, x2: i32, y2: i32, pgc: WIPICWord) -> Result<()> {
    tracing::debug!("MC_grpDrawLine({:#x}, {x1}, {y1}, {x2}, {y2}, {pgc:#x})", dst.0);

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst)?)?);
    let gctx: WIPICGraphicsContext = read_grp_ctx(context, pgc)?;
    let clip = Clip {
        x: 0,
        y: 0,
        width: framebuffer.0.width as _,
        height: framebuffer.0.height as _,
    };

    let color = framebuffer.pixel_to_color(gctx.fgpxl);
    let clip = context_clip(context, pgc, clip)?;
    primitives::draw_line(context, &framebuffer, x1, y1, x2, y2, color, clip)
}

/// `MC_grpDrawPolygon(dst, xPoints, yPoints, nPoints, pgc)`: the closed outline through the points.
/// Named by argument shape; it may be `MC_grpFillPolygon` — the screen did not tell them apart.
pub async fn draw_polygon(
    context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    x_points: WIPICWord,
    y_points: WIPICWord,
    count: i32,
    pgc: WIPICWord,
) -> Result<()> {
    tracing::debug!("MC_grpDrawPolygon({:#x}, {x_points:#x}, {y_points:#x}, {count}, {pgc:#x})", dst.0);

    if count <= 0 {
        return Ok(());
    }

    let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(dst)?)?);
    let gctx: WIPICGraphicsContext = read_grp_ctx(context, pgc)?;
    let clip = Clip {
        x: 0,
        y: 0,
        width: framebuffer.0.width as _,
        height: framebuffer.0.height as _,
    };
    let clip = context_clip(context, pgc, clip)?;
    let color = framebuffer.pixel_to_color(gctx.fgpxl);
    // Read as we draw: `count` is guest-supplied, so nothing is allocated from it.
    let read_point = |context: &mut dyn WIPICContext, i: u32| -> Result<(i32, i32)> {
        Ok((read_generic(context, x_points + i * 4)?, read_generic(context, y_points + i * 4)?))
    };
    let first = read_point(context, 0)?;
    let mut prev = first;
    for i in 1..=count as u32 {
        let next = if i == count as u32 { first } else { read_point(context, i)? };
        primitives::draw_line(context, &framebuffer, prev.0, prev.1, next.0, next.1, color, clip)?;
        prev = next;
    }

    Ok(())
}

pub async fn post_event(context: &mut dyn WIPICContext, id: i32, r#type: i32, param1: i32, param2: i32) -> Result<i32> {
    tracing::debug!("MC_grpPostEvent({id}, {type}, {param1}, {param2})");

    context.system().event_queue().push(Event::Notify { r#type, param1, param2 });

    Ok(0)
}

/// Read a `WIPICFramebuffer` from an indirect handle, or `None` if the handle is
/// null (0).
///
/// LGT clets have been observed handing a 0 framebuffer handle to the framebuffer
/// info accessors below mid-render (놈ZERO, reached after repeated input). A 0
/// handle resolves to guest address 0, so the unconditional struct read faulted
/// ("Invalid memory access; address: 0") and killed the whole VM. A null handle is
/// invalid input, not a fatal condition on real hardware, so the accessors treat it
/// as an empty framebuffer and return a benign default, letting the game's input
/// loop continue. Valid (non-zero) handles are read byte-for-byte as before, so no
/// normal game's behaviour changes.
fn read_framebuffer_or_null(context: &mut dyn WIPICContext, framebuffer: WIPICIndirectPtr) -> Result<Option<WIPICFramebuffer>> {
    if framebuffer.0 == 0 {
        tracing::warn!("WIPI-C framebuffer accessor called with null (0) handle; treating as empty framebuffer");
        return Ok(None);
    }

    Ok(Some(read_generic(context, context.data_ptr(framebuffer)?)?))
}

// it's not documented api, but lgt apps gets pointer via api call
pub async fn get_framebuffer_pointer(context: &mut dyn WIPICContext, framebuffer: WIPICIndirectPtr) -> Result<WIPICWord> {
    tracing::debug!("MC_GRP_GET_FRAME_BUFFER_POINTER({:#x})", framebuffer.0);

    let Some(framebuffer) = read_framebuffer_or_null(context, framebuffer)? else {
        return Ok(0);
    };

    Ok(framebuffer.buf.0)
}

pub async fn get_framebuffer_width(context: &mut dyn WIPICContext, framebuffer: WIPICIndirectPtr) -> Result<i32> {
    tracing::debug!("MC_GRP_GET_FRAME_BUFFER_WIDTH({:#x})", framebuffer.0);

    let Some(framebuffer) = read_framebuffer_or_null(context, framebuffer)? else {
        return Ok(0);
    };

    Ok(framebuffer.width as _)
}

pub async fn get_framebuffer_height(context: &mut dyn WIPICContext, framebuffer: WIPICIndirectPtr) -> Result<i32> {
    tracing::debug!("MC_GRP_GET_FRAME_BUFFER_HEIGHT({:#x})", framebuffer.0);

    let Some(framebuffer) = read_framebuffer_or_null(context, framebuffer)? else {
        return Ok(0);
    };

    Ok(framebuffer.height as _)
}

pub async fn get_framebuffer_bpl(context: &mut dyn WIPICContext, framebuffer: WIPICIndirectPtr) -> Result<i32> {
    tracing::debug!("MC_GRP_GET_FRAME_BUFFER_BPL({:#x})", framebuffer.0);

    let Some(framebuffer) = read_framebuffer_or_null(context, framebuffer)? else {
        return Ok(0);
    };

    Ok(framebuffer.bpl as _)
}

pub async fn get_framebuffer_bpp(context: &mut dyn WIPICContext, framebuffer: WIPICIndirectPtr) -> Result<i32> {
    tracing::debug!("MC_GRP_GET_FRAME_BUFFER_BPP({:#x})", framebuffer.0);

    // Fall back to the default depth (not 0) so a caller deriving a pixel stride
    // from bpp on a null framebuffer doesn't divide by zero.
    let Some(framebuffer) = read_framebuffer_or_null(context, framebuffer)? else {
        return Ok(FRAMEBUFFER_DEPTH as _);
    };

    Ok(framebuffer.bpp as _)
}

#[cfg(test)]
mod tests {
    use alloc::boxed::Box;

    use test_utils::TestPlatform;

    use wie_backend::{DefaultTaskRunner, System, canvas::VecImageBuffer};
    use wie_util::ByteWrite;

    use crate::{MethodImpl, context::test::TestContext};

    use super::*;

    #[futures_test::test]
    async fn strings_are_positioned_at_the_requested_baseline() -> Result<()> {
        let system = System::new(Box::new(TestPlatform::new()), "test-pid", "test-aid", DefaultTaskRunner);
        let mut context = TestContext::with_system(system);
        let destination = create_offscreen_framebuffer(&mut context, 32, 32).await?;
        let framebuffer = FrameBuffer(read_generic(&context, context.data_ptr(destination)?)?);
        framebuffer.write(&mut context, &[0; 32 * 32 * 2])?;
        let graphics = context.alloc_raw(size_of::<WIPICGraphicsContext>() as u32)?;
        init_context(&mut context, graphics).await?;
        set_context(&mut context, graphics, WIPICGraphicsContextIdx::FgPixelIdx, 0xffff).await?;
        let text = context.alloc_raw(3)?;
        context.write_bytes(text, &[0xb0, 0xa1, 0])?;
        draw_string(&mut context, destination, 2, 16, text, -1, graphics).await?;

        let bottom = 16 + get_font_descent(&mut context, 0).await?;
        let image = framebuffer.image(&mut context)?;
        assert!((0..16).any(|y| (0..32).any(|x| image.get_pixel(x, y).r != 0)));
        assert!((bottom..32).all(|y| (0..32).all(|x| image.get_pixel(x, y).r == 0)));
        Ok(())
    }

    /// A length that stops inside a two-byte character: measured, it is as wide as with the character
    /// whole — the cut a title makes before the first too-wide length then never halves one — and drawn,
    /// the half leaves no ink (it was the replacement glyph, an empty box).
    #[futures_test::test]
    async fn a_length_that_stops_mid_character_measures_it_whole_and_draws_none_of_it() -> Result<()> {
        let system = System::new(Box::new(TestPlatform::new()), "test-pid", "test-aid", DefaultTaskRunner);
        let mut context = TestContext::with_system(system);
        let text = context.alloc_raw(8)?;
        context.write_bytes(text, &[b'a', 0xb0, 0xa1, 0xb3, 0xaa, 0xb0, 0, 0])?; // a가나 and a first byte the string ends on
        let mut widths = [0; 7];
        for (length, width) in widths.iter_mut().enumerate() {
            *width = get_string_width(&mut context, 0, text, length as i32).await?;
        }
        assert_eq!(widths[2], widths[3], "a + half of 가 is a가");
        assert_eq!(widths[4], widths[5], "a가 + half of 나 is a가나");
        assert!(widths[0] < widths[1] && widths[1] < widths[3] && widths[3] < widths[5], "{widths:?}");
        // The string's last byte opens a character that never comes: there is nothing to take whole.
        assert_eq!(widths[6], widths[5]);
        assert_eq!(widths[6], get_string_width(&mut context, 0, text, -1).await?);

        let graphics = context.alloc_raw(size_of::<WIPICGraphicsContext>() as u32)?;
        init_context(&mut context, graphics).await?;
        set_context(&mut context, graphics, WIPICGraphicsContextIdx::FgPixelIdx, 0xffff).await?;
        let mut drawn = Vec::new();
        for length in [1, 2, 3, 4] {
            let destination = create_offscreen_framebuffer(&mut context, 48, 32).await?;
            let framebuffer = FrameBuffer(read_generic(&context, context.data_ptr(destination)?)?);
            framebuffer.write(&mut context, &[0; 48 * 32 * 2])?;
            draw_string(&mut context, destination, 2, 16, text, length, graphics).await?;
            drawn.push(framebuffer.image(&mut context)?.raw().to_vec());
        }
        assert!(drawn[0] != drawn[2], "a가 is not a");
        assert!(drawn[0] == drawn[1], "a + half of 가 draws a");
        assert!(drawn[2] == drawn[3], "a가 + half of 나 draws a가");
        Ok(())
    }

    /// 3151fdc167b6 sets TRANS and ALPHA by storing words at +0x1c and +0x20 itself, between
    /// `MC_grpSetContext` calls for the rest (docs/report/0463).
    #[futures_test::test]
    async fn a_wide_context_is_read_where_the_title_wrote_it() -> Result<()> {
        let mut context = TestContext::new();
        context.wide_graphics_context = true;
        let ptr = context.alloc_raw(64)?;
        let out = context.alloc_raw(4)?;
        init_context(&mut context, ptr).await?;
        let set = set_context.into_body();
        let get = get_context.into_body();
        set.call(&mut context, Box::new([ptr, 1, 0x1234])).await?;
        assert_eq!(read_generic::<WIPICWord, _>(&context, ptr + 0x14)?, 0x1234, "fg after four clip words");

        write_generic(&mut context, ptr + 0x1c, 0xf81fu32)?;
        write_generic(&mut context, ptr + 0x20, 0x3000_f81fu32)?;
        for (op, expected) in [(3, 0xf81f), (4, 0x3000_f81f), (5, 0)] {
            get.call(&mut context, Box::new([ptr, op, out])).await?;
            assert_eq!(read_generic::<WIPICWord, _>(&context, out)?, expected, "op {op}");
        }

        Ok(())
    }

    #[futures_test::test]
    async fn context_values_are_written_to_the_output_pointer() -> Result<()> {
        let mut context = TestContext::new();
        let ptr_context = context.alloc_raw(size_of::<WIPICGraphicsContext>() as u32)?;
        let input = context.alloc_raw(16)?;
        let output = context.alloc_raw(20)?;
        init_context(&mut context, ptr_context).await?;

        let set = set_context.into_body();
        let get = get_context.into_body();
        for (op, value) in [
            (1, 0x12345678),
            (2, 0x87654321),
            (3, 0xff00ff),
            (4, 128),
            (5, 0x1001),
            (6, 42),
            (7, 8),
            (8, 1),
        ] {
            set.call(&mut context, Box::new([ptr_context, op, value])).await?;
            write_generic(&mut context, output, [0xccccccccu32; 5])?;
            get.call(&mut context, Box::new([ptr_context, op, output])).await?;
            assert_eq!(
                read_generic::<[u32; 5], _>(&context, output)?,
                [value, 0xcccccccc, 0xcccccccc, 0xcccccccc, 0xcccccccc]
            );
        }

        write_generic(&mut context, input, [-5i32, -8, 176, 220])?;
        set.call(&mut context, Box::new([ptr_context, 0, input])).await?;
        write_generic(&mut context, output, [999i32; 5])?;
        get.call(&mut context, Box::new([ptr_context, 0, output])).await?;
        assert_eq!(read_generic::<[i32; 5], _>(&context, output)?, [-5, -8, 176, 220, 999]);

        let graphics: WIPICGraphicsContext = read_generic(&context, ptr_context)?;
        assert_eq!(graphics.mask & 1, 1);
        set.call(&mut context, Box::new([ptr_context, 0, 0])).await?;
        let graphics: WIPICGraphicsContext = read_generic(&context, ptr_context)?;
        assert_eq!(graphics.mask & 1, 0);
        assert_eq!(graphics.fgpxl, 0x12345678);

        write_generic(&mut context, input, [-12i32, 34])?;
        set.call(&mut context, Box::new([ptr_context, 10, input])).await?;
        write_generic(&mut context, output, [999i32; 5])?;
        get.call(&mut context, Box::new([ptr_context, 10, output])).await?;
        assert_eq!(read_generic::<[i32; 5], _>(&context, output)?, [-12, 34, 999, 999, 999]);

        get.call(&mut context, Box::new([ptr_context, 0xff, output])).await?;
        assert_eq!(read_generic::<[i32; 5], _>(&context, output)?, [-12, 34, 999, 999, 999]);
        Ok(())
    }

    // f44271803135 sizes and draws an image it never created on its first map; that faulted the host.
    #[futures_test::test]
    async fn a_null_image_has_no_size_and_draws_nothing() -> Result<()> {
        let mut context = TestContext::new();
        let gc = context.alloc_raw(size_of::<WIPICGraphicsContext>() as u32)?;
        init_context(&mut context, gc).await?;

        assert_eq!(get_image_property(&mut context, WIPICIndirectPtr(0), 4).await?, 0);
        assert_eq!(get_image_property(&mut context, WIPICIndirectPtr(0), 5).await?, 0);
        draw_image_with_context_pixel_op(&mut context, WIPICIndirectPtr(0), 0, 0, 8, 8, WIPICIndirectPtr(0), 0, 0, gc).await?;
        draw_image(&mut context, WIPICIndirectPtr(0), 0, 0, 8, 8, WIPICIndirectPtr(0), 0, 0, gc).await?;

        Ok(())
    }

    // 362c57e2b2b7 clears the clip with a null pointer in its startApp; that is not an address to read.
    #[futures_test::test]
    async fn a_null_clip_resets_the_clip() -> Result<()> {
        let mut context = TestContext::new();
        let ptr_context = context.alloc_raw(size_of::<WIPICGraphicsContext>() as u32)?;
        let input = context.alloc_raw(16)?;
        let output = context.alloc_raw(16)?;
        init_context(&mut context, ptr_context).await?;
        let set = set_context.into_body();
        let get = get_context.into_body();
        get.call(&mut context, Box::new([ptr_context, 0, output])).await?;
        let initial: [i32; 4] = read_generic(&context, output)?;

        write_generic(&mut context, input, [1i32, 2, 30, 40])?;
        set.call(&mut context, Box::new([ptr_context, 0, input])).await?;
        set.call(&mut context, Box::new([ptr_context, 0, 0])).await?;
        get.call(&mut context, Box::new([ptr_context, 0, output])).await?;
        assert_eq!(read_generic::<[i32; 4], _>(&context, output)?, initial);
        Ok(())
    }

    // 362c57e2b2b7 reveals its logo through a moving clip window; ignoring the clip drew the whole
    // image every time. A null clip lifts it again.
    #[futures_test::test]
    async fn drawing_stays_inside_the_context_clip() -> Result<()> {
        let mut context = TestContext::new();
        let fb = create_offscreen_framebuffer(&mut context, 4, 2).await?;
        let gctx = context.alloc_raw(size_of::<WIPICGraphicsContext>() as u32)?;
        let rect = context.alloc_raw(16)?;
        init_context(&mut context, gctx).await?;
        let set = set_context.into_body();
        set.call(&mut context, Box::new([gctx, 1, 0xffff])).await?;
        let pixels = |context: &mut TestContext| -> Result<Vec<u16>> {
            let framebuffer = FrameBuffer(read_generic(context, context.data_ptr(fb)?)?);
            Ok(bytemuck::pod_collect_to_vec(&framebuffer.image(context)?.raw()))
        };

        write_generic(&mut context, rect, [1i32, 1, 2, 1])?;
        set.call(&mut context, Box::new([gctx, 0, rect])).await?;
        fill_rect(&mut context, fb, 0, 0, 4, 2, gctx).await?;
        assert_eq!(pixels(&mut context)?, [0, 0, 0, 0, 0, 0xffff, 0xffff, 0]);

        set.call(&mut context, Box::new([gctx, 0, 0])).await?;
        fill_rect(&mut context, fb, 0, 0, 4, 2, gctx).await?;
        assert_eq!(pixels(&mut context)?, [0xffff; 8]);
        Ok(())
    }

    // 33801c1ba14f encodes the whole screen at startApp. What comes back must be something
    // MC_grpCreateImage reads, clipped to the framebuffer, with its size written to *len.
    #[futures_test::test]
    async fn encoded_image_reads_back_through_create_image() -> Result<()> {
        let mut context = TestContext::new();
        let framebuffer = create_offscreen_framebuffer(&mut context, 4, 3).await?;
        let p_len = context.alloc_raw(4)?;

        let memory = encode_image(&mut context, framebuffer, 1, 0, 10, 2, p_len).await?;
        let len: u32 = read_generic(&context, p_len)?;
        assert!(memory != 0 && len > 0);

        let ptr_image = context.alloc_raw(4)?;
        assert_eq!(create_image(&mut context, ptr_image, WIPICIndirectPtr(memory), 0, len).await?, 1);
        let image = WIPICIndirectPtr(read_generic(&context, ptr_image)?);
        assert_eq!(get_image_property(&mut context, image, 4).await?, 3);
        assert_eq!(get_image_property(&mut context, image, 5).await?, 2);

        assert_eq!(encode_image(&mut context, framebuffer, 5, 0, 2, 2, p_len).await?, 0);
        Ok(())
    }

    #[derive(Default)]
    struct Spans(Vec<(i32, i32, usize, u8)>);

    impl ImageBuffer for Spans {
        fn put_pixel(&mut self, _: i32, _: i32, _: Color) {
            unreachable!()
        }
        fn put_pixels(&mut self, x: i32, y: i32, width: u32, colors: &[Color]) {
            assert_eq!(width as usize, colors.len());
            self.0.push((x, y, colors.len(), colors[0].r));
        }
        fn xor_pixel(&mut self, _: i32, _: i32, _: Color) {
            unreachable!()
        }
    }

    // native changes go to the Java image; Java changes go into native, so a later native redraw in
    // the same colour is a change again
    #[test]
    fn screen_sync_is_two_way() -> Result<()> {
        let mut context = TestContext::new();
        let framebuffer = FrameBuffer::new(&mut context, 4, 2, 16)?;
        let handle = context.alloc(size_of::<WIPICFramebuffer>() as _)?;
        let data = context.data_ptr(handle)?;
        write_generic(&mut context, data, framebuffer.0)?;
        let mut sync = ScreenFramebufferSync::default();
        let white = Color {
            a: 0xff,
            r: 0xff,
            g: 0xff,
            b: 0xff,
        };
        let red = Rgb565Pixel::from_color(Color {
            a: 0xff,
            r: 0xff,
            g: 0,
            b: 0,
        });
        let mut java = VecImageBuffer::<ArgbPixel>::new(4, 2);
        let native = |context: &mut TestContext| -> Result<Vec<u16>> {
            let raw = framebuffer.image(context)?.raw().into_owned();
            Ok(bytemuck::pod_collect_to_vec(&raw))
        };

        let mut spans = Spans::default();
        assert!(sync.compose_framebuffer(&mut context, handle, &java, &mut spans)?);
        assert_eq!(spans.0, [(0, 0, 4, 0), (0, 1, 4, 0)]);

        // the returned flag is what a Clet paint presents on: nothing native changed, nothing drawn
        let mut spans = Spans::default();
        assert!(!sync.compose_framebuffer(&mut context, handle, &java, &mut spans)?);
        assert!(spans.0.is_empty());

        framebuffer.write(&mut context, bytemuck::cast_slice(&[0u16, red, red, 0, 0, 0, 0, red]))?;
        assert!(sync.compose_framebuffer(&mut context, handle, &java, &mut spans)?);
        assert_eq!(spans.0, [(1, 0, 2, 0xff), (3, 1, 1, 0xff)]);

        // Java clears one pixel white: it reaches native, and nothing goes back to Java
        let mut spans = Spans::default();
        java.put_pixel(0, 1, white);
        assert!(!sync.compose_framebuffer(&mut context, handle, &java, &mut spans)?);
        assert!(spans.0.is_empty());
        assert_eq!(native(&mut context)?[4], 0xffff);

        // native redraws it black — the value it had before Java's clear — and that is a change
        framebuffer.write(&mut context, bytemuck::cast_slice(&[0u16, red, red, 0, 0, 0, 0, red]))?;
        sync.compose_framebuffer(&mut context, handle, &java, &mut spans)?;
        assert_eq!(spans.0, [(0, 1, 1, 0)]);
        Ok(())
    }
    /// The buffer `MC_grpGetImageFrameBuffer` hands back is the display's RGB565, both ways. 5cb2f7a4c1b7
    /// never calls `MC_grpDrawImage` — it reads every image's pixels itself, and at 32bpp its whole
    /// screen was garbage columns. 33801c1ba14f keeps its back buffer in an image and fills it with
    /// 16-bit pixels, which a 32bpp target read as RGB888: its #3399ff sky came out (0, 53, 222).
    #[futures_test::test]
    async fn an_image_is_stored_as_the_display_pixels_a_title_reads_and_draws() -> Result<()> {
        let mut context = TestContext::new();
        let png = wie_backend::canvas::encode_png(&VecImageBuffer::<ArgbPixel>::from_raw(2, 1, vec![0xff12_3456, 0x00ff_00ff]))?;
        let data = context.alloc(png.len() as u32)?;
        let ptr_data = context.data_ptr(data)?;
        context.write_bytes(ptr_data, &png)?;
        let out = context.alloc_raw(4)?;
        create_image(&mut context, out, data, 0, png.len() as u32).await?;
        let handle = WIPICIndirectPtr(read_generic(&context, out)?);
        let surface = get_image_framebuffer(&mut context, handle).await?;

        let image: WIPICImage = read_generic(&context, context.data_ptr(surface)?)?;
        assert_eq!((image.img.bpp, image.img.bpl), (16, 4));
        let pixels = |context: &TestContext| read_generic::<[u16; 2], _>(context, context.data_ptr(image.img.buf)?);
        assert_eq!(
            pixels(&context)?,
            [0x11aa, 0xf81f],
            "#123456, and the transparent pixel's own colour: titles key on it"
        );
        assert_eq!((image.mask.bpp, image.mask.bpl), (8, 2));
        assert_eq!(read_generic::<[u8; 2], _>(&context, context.data_ptr(image.mask.buf)?)?, [0xff, 0]);

        let graphics = context.alloc_raw(size_of::<WIPICGraphicsContext>() as u32)?;
        init_context(&mut context, graphics).await?;
        set_context(&mut context, graphics, WIPICGraphicsContextIdx::FgPixelIdx, 0x34df).await?;
        fill_rect(&mut context, surface, 0, 0, 1, 1, graphics).await?;
        assert_eq!(pixels(&context)?, [0x34df, 0xf81f], "a fill lands as the pixel the title set");

        // `MC_grpDrawImage` reads only the part of the image it draws, mask included
        let target = create_offscreen_framebuffer(&mut context, 2, 1).await?;
        let target_pixels = FrameBuffer(read_generic(&context, context.data_ptr(target)?)?);
        for ((dx, w, sx), expected) in [
            ((0, 2, 0), [0x34df, 0xaaaa]),
            ((1, 1, 0), [0xaaaa, 0x34df]),
            ((0, 1, 1), [0xaaaa, 0xaaaa]),
        ] {
            target_pixels.write(&mut context, bytemuck::cast_slice(&[0xaaaau16; 2]))?;
            draw_image(&mut context, target, dx, 0, w, 1, handle, sx, 0, 0).await?;
            let drawn: [u16; 2] = read_generic(&context, context.data_ptr(target_pixels.0.buf)?)?;
            assert_eq!(drawn, expected, "dx {dx}, w {w}, sx {sx}: the masked pixel leaves the target");
        }
        Ok(())
    }

    /// A negative width or height draws nothing, as `draw_rect` and `fill_arc` beside it. Read as an
    /// unsigned size it reached to the image's end: 7e2247bdf565 asks so every frame, and columns of
    /// its text crossed the screen.
    #[futures_test::test]
    async fn an_image_drawn_with_a_negative_size_leaves_the_target() -> Result<()> {
        let mut context = TestContext::new();
        let png = wie_backend::canvas::encode_png(&VecImageBuffer::<ArgbPixel>::from_raw(2, 2, vec![0xff12_3456; 4]))?;
        let data = context.alloc(png.len() as u32)?;
        let ptr_data = context.data_ptr(data)?;
        context.write_bytes(ptr_data, &png)?;
        let out = context.alloc_raw(4)?;
        create_image(&mut context, out, data, 0, png.len() as u32).await?;
        let image = WIPICIndirectPtr(read_generic(&context, out)?);

        let target = create_offscreen_framebuffer(&mut context, 2, 2).await?;
        let target_pixels = FrameBuffer(read_generic(&context, context.data_ptr(target)?)?);
        for ((w, h), expected) in [
            ((2, 2), [0x11aa; 4]),
            ((-1, 2), [0xaaaa; 4]),
            ((2, -1), [0xaaaa; 4]),
            ((-1, -1), [0xaaaa; 4]),
        ] {
            target_pixels.write(&mut context, bytemuck::cast_slice(&[0xaaaau16; 4]))?;
            draw_image(&mut context, target, 0, 0, w, h, image, 0, 0, 0).await?;
            let drawn: [u16; 4] = read_generic(&context, context.data_ptr(target_pixels.0.buf)?)?;
            assert_eq!(drawn, expected, "w {w}, h {h}");
        }
        Ok(())
    }
}
