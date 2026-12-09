{
  config,
  pkgs,
  lib,
  ...
}:

{
  languages.javascript = {
    enable = true;
    package = pkgs.nodejs_24;
    npm.enable = false;
    pnpm = {
      enable = true;
      package = pkgs.pnpm_12;
      install.enable = true;
    };
  };
  languages.typescript.enable = true;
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
  # Both profiles share this development-only cluster and stable fixture identity.
  env.PGDATA = lib.mkForce "${config.devenv.root}/.devenv/state/development-postgres";
  env.NAHHASIO_BIND = "127.0.0.1:23103";
  env.NAHHASIO_CONFIG_ROOT = "${config.devenv.root}/data/development-local/demo/server-config";

  packages = with pkgs; [
    typos
    pkg-config
    openssl
    mpv
    ffmpeg
    yt-dlp
    deno
    podman
    flatpak-builder
    appstream
    chromium
    python3
    (import ./packaging/linux/anipy-resolver.nix { inherit pkgs; })
    noto-fonts-color-emoji
    gtk4
    libadwaita
    webkitgtk_6_0
    gtk4.dev
    libadwaita.dev
    webkitgtk_6_0.dev
    glib-networking
    gst_all_1.gstreamer
    gst_all_1.gst-plugins-base
    gst_all_1.gst-plugins-good
    gst_all_1.gst-plugins-bad
    gst_all_1.gst-libav
    libtorrent-rasterbar
    libtorrent-rasterbar.dev
    boost.dev
    cmake
    stdenv.cc
  ];
  # Remote WebKit playback needs HTTPS plus HLS/MP4 demuxers and audio/video decoders.
  env.GIO_EXTRA_MODULES = "${pkgs.glib-networking}/lib/gio/modules";
  env.GST_PLUGIN_SYSTEM_PATH_1_0 = pkgs.lib.makeSearchPath "lib/gstreamer-1.0" [
    pkgs.gst_all_1.gst-plugins-base
    pkgs.gst_all_1.gst-plugins-good
    pkgs.gst_all_1.gst-plugins-bad
    pkgs.gst_all_1.gst-libav
  ];
  env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH = "${pkgs.chromium}/bin/chromium";
  env.NAHHASIO_ANIPY_HELPER = "${import ./packaging/linux/anipy-resolver.nix { inherit pkgs; }}/bin/nahhasio-anime-resolver";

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
  scripts.nahhasio-client.exec = ''
    exec bash "${config.devenv.root}/bin/nahhasio-dev-client"
  '';
  scripts.nahhasio-client-live.exec = ''
    exec bash "${config.devenv.root}/bin/nahhasio-dev-client" --live
  '';
  scripts.nahhasio-ui-local.exec = ''
    exec env NAHHASIO_BROWSER_SERVER_URL=http://127.0.0.1:23103 \
      NAHHASIO_BROWSER_SERVER_ID=97900000-0000-4000-8000-000000000001 \
      NAHHASIO_BROWSER_CA_FILE= pnpm --filter @nahhasio/linux-ui dev
  '';
  scripts.nahhasio-test-recovery.exec = ''
    exec bash "${config.devenv.root}/bin/test-server-recovery"
  '';
  scripts.nahhasio-storage.exec = ''
    du -h -d 1 "${config.devenv.root}" | sort -h
  '';
  processes.client = {
    exec = lib.mkDefault "nahhasio-client";
    after = [ "devenv:processes:server" ];
    start.enable = lib.mkDefault true;
  };

  profiles.dev.module = {
    scripts.nahhasio-client-dev.exec = ''
      exec bash "${config.devenv.root}/bin/nahhasio-dev-client" --live
    '';
    processes.ui = {
      exec = "nahhasio-ui-local";
      ready = {
        http.get = {
          port = 23110;
          path = "/";
        };
        period = 1;
        timeout = 120;
      };
    };
    processes.client = {
      exec = "nahhasio-client-dev";
      after = [ "devenv:processes:ui" ];
      start.enable = true;
    };
  };

  enterShell = ''
    python3 "${config.devenv.root}/bin/nahhasio-clean" --maintain
    echo "Nahhasio environment ready"
    echo "Local development: devenv up (PostgreSQL -> Rust API -> GTK client)"
    echo "Live development: devenv --profile dev up (backend + Vite + GTK desktop)"
    echo "Built desktop: devenv up client"
    echo "React review: devenv --profile browser up (persistent local catalog + Vite, no GTK)"
    echo "Compose review: devenv --profile compose shell -- nahhasio-compose-local"
  '';

  profiles.browser.module = {
    processes.ui = {
      exec = "pnpm --filter @nahhasio/linux-ui dev";
      after = [ "devenv:processes:server" ];
      ready = {
        http.get = {
          port = 23110;
          path = "/";
        };
        period = 1;
        timeout = 120;
      };
    };
    processes.client.start.enable = lib.mkForce false;
  };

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
      pkgs.util-linux
      pkgs.libglvnd.dev
      pkgs.glfw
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
    pnpm check
  '';

  scripts.env-versions.exec = ''
    set -eu
    printf 'Project: %s\n' "$DEVENV_ROOT"
    command -v node
    node --version
    command -v pnpm
    pnpm --version
    command -v rustc
    rustc --version
    command -v cargo
    cargo --version
  '';

  scripts.env-check.exec = ''
    set -eu
    env-versions
    test "$(node -p 'process.versions.node.split(".")[0]')" = 24
    case "$(pnpm --version)" in 12.*) ;; *) echo "Expected pnpm 12" >&2; exit 1 ;; esac
    rustc --version | grep -Eq '^rustc [0-9]+\.[0-9]+\.[0-9]+ '
  '';
}
