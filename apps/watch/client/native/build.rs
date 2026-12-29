fn main() {
    let mut build = cc::Build::new();
    build
        .file("player.c")
        .std("c11")
        .opt_level(2)
        .warnings_into_errors(true);
    for name in ["mpv", "egl", "gbm", "gl"] {
        let lib = pkg_config::probe_library(name).expect("missing Watch native playback library");
        build.includes(lib.include_paths);
    }
    build.compile("watch_player");
    println!("cargo:rerun-if-changed=player.c");
    println!("cargo:rerun-if-changed=gpu.h");
}
