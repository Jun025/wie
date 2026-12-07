//! wie patch (README.md): holds the patch's call sites. `src/thread.rs`'s two tests hold what
//! `StackFrame::root` does; nothing held that `jvm` calls it. Every one of the seven could go back to
//! pushing onto the list and every test stayed green, and the list is private to the crate, so no
//! test outside it can see a frame grow. Re-vendoring re-applies the seven by hand, and a release
//! may add an eighth — this reads the source for both.

use std::{fs, path::Path};

/// Every `.rs` under `dir` as (path, text without whitespace) — rustfmt breaks a call chain across
/// lines wherever it likes.
fn sources(dir: &Path, out: &mut Vec<(String, String)>) {
    for entry in fs::read_dir(dir).unwrap() {
        let path = entry.unwrap().path();
        if path.is_dir() {
            sources(&path, out);
        } else if path.extension().is_some_and(|extension| extension == "rs") {
            let text = fs::read_to_string(&path).unwrap().split_whitespace().collect();
            out.push((path.to_string_lossy().into_owned(), text));
        }
    }
}

#[test]
fn a_frame_s_root_list_grows_only_through_stack_frame_root() {
    let src = Path::new(env!("CARGO_MANIFEST_DIR")).join("src");
    let mut files = Vec::new();
    sources(&src, &mut files);

    // (file, what is done with the list) and (file, calls to `root`), outside `thread.rs` where both live.
    let mut direct = Vec::new();
    let mut rooted = Vec::new();
    for (path, text) in &files {
        let file = path.strip_prefix(&*src.to_string_lossy()).unwrap().trim_start_matches(['/', '\\']);
        if file == "thread.rs" {
            continue;
        }
        for (at, taken) in text.match_indices(".local_variables_mut()") {
            direct.push((file, text[at + taken.len()..].split(['(', ';']).next().unwrap()));
        }
        let calls = text.matches(".root(").count();
        if calls != 0 {
            rooted.push((file, calls));
        }
    }
    direct.sort();

    // The two that stay neither grow a running frame: `Jvm::new` empties the first frame once the
    // bootstrap is over, and `push_native_frame` fills a frame it has just made.
    assert_eq!(
        direct,
        [("jvm.rs", ".clear"), ("jvm.rs", ".extend")],
        "a frame's root list is taken directly somewhere new — root through `StackFrame::root` (README.md)"
    );
    // instantiate_class, instantiate_array, get_resolved_static_field, get_resolved_field, load_array,
    // shallow_clone, pop_frame_with_result. A different count is a site dropped (nothing roots that
    // reference) or added: read the diff against the tarball, then move this number and the README's list.
    assert_eq!(rooted, [("jvm.rs", 7)], "the places that call `StackFrame::root` changed (README.md)");
}
