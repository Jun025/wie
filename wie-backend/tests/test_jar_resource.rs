use std::sync::{
    Arc,
    atomic::{AtomicBool, Ordering},
};

use test_utils::{TestPlatform, stored_zip};
use wie_util::Result;

use wie_backend::{DefaultTaskRunner, System};

/// `jar_resource` answers for the jar the class path names while that is the shipped file, and
/// says «ask the loader» (`None`) wherever the loader could answer otherwise.
#[test]
fn a_jar_entry_is_read_from_the_shipped_jar_or_left_to_the_loader() -> Result<()> {
    let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
    let (done, game) = (Arc::new(AtomicBool::new(false)), system.clone());
    let finished = done.clone();

    system.spawn(async move || {
        let jar = stored_zip(&[("a.png", b"image"), ("dir/b.bin", b""), ("dir/", b""), ("/led.png", b"led")]);
        let image = jar.windows(5).position(|bytes| bytes == b"image").unwrap();
        game.filesystem().add_virtual("t.jar", jar.clone());
        game.filesystem().add_virtual("text.jar", b"not a zip".to_vec());

        // No jar named: nothing is this class path's.
        assert_eq!(game.jar_resource("a.png").await, None);

        game.set_class_path_jar("t.jar");
        for (name, expected) in [
            ("a.png", Some(&b"image"[..])),
            ("dir/b.bin", Some(b"")),
            ("dir/", Some(b"")),
            ("dir", None),
            ("A.PNG", None),
            // A class loader's names carry no leading '/': it finds nothing under one, an entry stored so included.
            ("/a.png", None),
            ("/led.png", None),
            ("led.png", None),
            ("", None),
        ] {
            assert_eq!(game.jar_resource(name).await, Some(expected.map(Vec::from)), "{name}");
            assert_eq!(game.jar_resource_size(name).await, Some(expected.map(<[u8]>::len)), "{name}");
        }

        // An entry whose data does not read is the loader's to report; its length is still the directory's.
        let mut broken = jar.clone();
        broken[image] ^= 1;
        game.filesystem().add_virtual("broken.jar", broken);
        game.set_class_path_jar("broken.jar");
        assert_eq!(game.jar_resource("a.png").await, None);
        assert_eq!(game.jar_resource_size("a.png").await, Some(Some(5)));
        assert_eq!(game.jar_resource("dir/b.bin").await, Some(Some(Vec::new())));

        game.set_class_path_jar("text.jar");
        assert_eq!(game.jar_resource("a.png").await, None);
        game.set_class_path_jar("absent.jar");
        assert_eq!(game.jar_resource("a.png").await, None);

        // A file stored since under the jar's name is the one the class path opens.
        game.set_class_path_jar("t.jar");
        assert_eq!(game.jar_resource("a.png").await, Some(Some(b"image".to_vec())));
        game.filesystem().write("t.jar", 0, b"stored").await;
        assert_eq!(game.jar_resource("a.png").await, None);
        assert_eq!(game.jar_resource_size("a.png").await, None);

        finished.store(true, Ordering::Relaxed);
        Ok(())
    });
    while !done.load(Ordering::Relaxed) {
        system.tick()?;
    }

    Ok(())
}
