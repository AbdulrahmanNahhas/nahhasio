{
  config,
  pkgs,
  lib,
  ...
}:

{
  languages.rust.enable = true;
  languages.rust.channel = "stable";
  dotenv.enable = true;

  # A dedicated local development catalog; family/recovery databases are never adopted.
  services.postgres = {
    enable = true;
    package = pkgs.postgresql_17;
    initialDatabases = [ { name = "nahhasio_development"; } ];
    listen_addresses = "127.0.0.1";
    port = 23102;
  };
  env.DATABASE_URL = "postgresql://127.0.0.1:23102/nahhasio_development";
  # The development profiles share this development-only cluster and stable fixture identity.
  env.PGDATA = lib.mkForce "${config.devenv.root}/.devenv/state/development-postgres";
  env.NAHHASIO_BIND = "127.0.0.1:23103";
  env.NAHHASIO_CONFIG_ROOT = "${config.devenv.root}/data/development-local/demo/server-config";

  # Rune opens the Linux windowing and Vulkan libraries by SONAME at runtime.
  enterShell = lib.optionalString pkgs.stdenv.hostPlatform.isLinux ''
    export LD_LIBRARY_PATH="${
      lib.makeLibraryPath [
        pkgs.vulkan-loader
        pkgs.wayland
        pkgs.libxcb
        pkgs.libxkbcommon
      ]
    }''${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
    if [ -d /run/opengl-driver/share/vulkan ]; then
      export XDG_DATA_DIRS="/run/opengl-driver/share:''${XDG_DATA_DIRS:-/usr/local/share:/usr/share}"
    fi
  '';

  packages = with pkgs; [
    beads # Original bd, pinned by devenv.lock.
    typos
    pkg-config
    openssl
    mpv
    libglvnd.dev
    libgbm
    ffmpeg
    yt-dlp
    deno
    podman
    flatpak-builder
    appstream
    ostree
    zstd
    gnupg
    python3
    util-linux
    noto-fonts-color-emoji
    libtorrent-rasterbar
    libtorrent-rasterbar.dev
    boost.dev
    cmake
    stdenv.cc
  ];

  # Development bootstrap is explicit orchestration, separate from server startup.
  processes.server.exec = ''
    exec bash "${config.devenv.root}/bin/nahhasio-dev-server"
  '';
  processes.server.after = [ "devenv:processes:postgres" ];
  processes.server.ready = {
    http.get = {
      port = 23103;
      path = "/api/health/ready";
    };
    period = 1;
    timeout = 120;
  };
  processes.media-worker = {
    exec = ''exec bash "${config.devenv.root}/bin/nahhasio-dev-media-worker"'';
    after = [ "devenv:processes:server" ];
  };
  scripts.nahhasio-test-recovery.exec = ''
    exec bash "${config.devenv.root}/bin/test-server-recovery"
  '';
  scripts.nahhasio-storage.exec = ''
    du -h -d 1 "${config.devenv.root}" | sort -h
  '';
  scripts.nahhasio-tasks.exec = ''
    exec bash "${config.devenv.root}/bin/nahhasio-tasks" "$@"
  '';
  scripts.nahhas-rune.exec = ''
    exec bash "${config.devenv.root}/bin/nahhas-rune" "$@"
  '';

  # A private Wayland output keeps native frame tests independent of desktop occlusion.
  profiles.rune-test.module.packages = [ pkgs.weston ];

  profiles.compose.module = {
    scripts.nahhasio-compose-local.exec = ''
      exec bash "${config.devenv.root}/bin/nahhasio-compose-playback-proof" --local-catalog
    '';
    # Hot reload needs the JetBrains Runtime, not the plain JDK toolchain.
    scripts.nahhasio-compose-hot.exec = ''
      exec bash "${config.devenv.root}/bin/nahhasio-compose-hot" "$@"
    '';
    packages = [
      pkgs.jdk21
      pkgs.gradle_9
      pkgs.libsecret
    ];
    env.JAVA_HOME = "${pkgs.jdk21}/lib/openjdk";
    # Development-only runtime for Compose Hot Reload; never packaged.
    env.NAHHASIO_JBR_HOME = "${pkgs.jetbrains.jdk}/lib/openjdk";
    # Skiko loads its bundled JNI library at runtime, outside Nix's ELF fixups.
    env.LD_LIBRARY_PATH = lib.makeLibraryPath [
      pkgs.libglvnd
      pkgs.libx11
      pkgs.fontconfig
      pkgs.stdenv.cc.cc.lib
    ];
  };

  enterTest = ''
    set -e
    cargo fmt --all -- --check
    cargo clippy --workspace --all-targets --locked -- -D warnings
    cargo test --workspace --locked
    python3 tools/docs/check_docs.py
    python3 apps/watch/api/check_compose_compatibility.py
    python3 tools/fixtures/test_catalog_lists.py
  '';

  scripts.env-versions.exec = ''
    set -eu
    printf 'Project: %s\n' "$DEVENV_ROOT"
    command -v rustc
    rustc --version
    command -v cargo
    cargo --version
  '';

  scripts.env-check.exec = ''
    set -eu
    env-versions
    rustc --version | grep -Eq '^rustc [0-9]+\.[0-9]+\.[0-9]+ '
  '';
}
