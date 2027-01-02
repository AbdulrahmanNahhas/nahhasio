/* Isolated framebuffer proof, not a Compose window or a replacement for its player. */
#define _POSIX_C_SOURCE 200809L
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GL/gl.h>
#include <mpv/client.h>
#include <mpv/render_gl.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

static void *gl_proc(void *unused, const char *name) {
    (void)unused;
    return (void *)eglGetProcAddress(name);
}

static bool ensure(int result, const char *operation) {
    if (result >= 0) return true;
    fprintf(stderr, "%s: %s\n", operation, mpv_error_string(result));
    return false;
}

static uint32_t framebuffer_sample(int width, int height) {
    uint32_t hash = 2166136261u;
    for (int y = 1; y < 8; ++y) {
        for (int x = 1; x < 8; ++x) {
            unsigned char pixel[4] = {0};
            glReadPixels(x * width / 8, y * height / 8, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
            for (int channel = 0; channel < 3; ++channel)
                hash = (hash ^ pixel[channel]) * 16777619u;
        }
    }
    return hash;
}

static bool moving_frames(
    mpv_handle *player, mpv_render_context *render, int width, int height, double after
) {
    mpv_opengl_fbo target = {.fbo = 0, .w = width, .h = height};
    mpv_render_param parameters[] = {
        {MPV_RENDER_PARAM_OPENGL_FBO, &target},
        {MPV_RENDER_PARAM_INVALID, NULL},
    };
    unsigned changed = 0;
    uint32_t previous = 0;
    struct timespec tick = {.tv_nsec = 10000000};
    for (int n = 0; n < 800; ++n) {
        for (mpv_event *event; (event = mpv_wait_event(player, 0))->event_id != MPV_EVENT_NONE;) {
            if (event->event_id == MPV_EVENT_END_FILE) {
                mpv_event_end_file *end = event->data;
                if (end->reason == MPV_END_FILE_REASON_ERROR)
                    return ensure(end->error, "decode");
            }
        }
        if (mpv_render_context_update(render) & MPV_RENDER_UPDATE_FRAME) {
            if (!ensure(mpv_render_context_render(render, parameters), "render")) return false;
            double position = 0;
            if (mpv_get_property(player, "time-pos", MPV_FORMAT_DOUBLE, &position) >= 0
                && position >= after) {
                uint32_t pixels = framebuffer_sample(width, height);
                if (glGetError() != GL_NO_ERROR) return false;
                if (pixels != previous && ++changed == 4) {
                    printf("%dx%d: changing rendered pixels at %.2fs\n", width, height, position);
                    return true;
                }
                previous = pixels;
            }
        }
        nanosleep(&tick, NULL);
    }
    fprintf(stderr, "Timed out waiting for moving OpenGL frames after %.1fs\n", after);
    return false;
}

static EGLSurface surface(EGLDisplay display, EGLConfig config, int width, int height) {
    EGLint attributes[] = {EGL_WIDTH, width, EGL_HEIGHT, height, EGL_NONE};
    return eglCreatePbufferSurface(display, config, attributes);
}

static bool hardware_decode(mpv_handle *player) {
    char *method = mpv_get_property_string(player, "hwdec-current");
    bool hardware = method && *method && strcmp(method, "no") != 0;
    printf("Active hardware decoding: %s\n", hardware ? method : "none");
    mpv_free(method);
    return hardware;
}

static bool probe(
    EGLDisplay display, EGLConfig config, const char *file, bool require_hw, bool software_decode
) {
    EGLContext context = eglCreateContext(display, config, EGL_NO_CONTEXT, NULL);
    EGLSurface target = surface(display, config, 320, 180);
    mpv_handle *player = NULL;
    mpv_render_context *render = NULL;
    bool passed = false;
    if (context == EGL_NO_CONTEXT || target == EGL_NO_SURFACE
        || !eglMakeCurrent(display, target, target, context)) goto done;
    printf("OpenGL renderer: %s\n", glGetString(GL_RENDERER));
    player = mpv_create();
    if (!player) goto done;
    const char *options[][2] = {
        {"config", "no"}, {"load-scripts", "no"}, {"ytdl", "no"},
        {"access-references", "no"}, {"sub-auto", "no"}, {"audio-file-auto", "no"},
        {"ao", "null"}, {"vo", "libmpv"}, {"hwdec", software_decode ? "no" : "auto-copy"},
    };
    for (size_t i = 0; i < sizeof(options) / sizeof(*options); ++i) {
        if (!ensure(mpv_set_option_string(player, options[i][0], options[i][1]), options[i][0]))
            goto done;
    }
    if (!ensure(mpv_initialize(player), "initialize mpv")) goto done;
    mpv_opengl_init_params gl = {.get_proc_address = gl_proc};
    mpv_render_param parameters[] = {
        {MPV_RENDER_PARAM_API_TYPE, MPV_RENDER_API_TYPE_OPENGL},
        {MPV_RENDER_PARAM_OPENGL_INIT_PARAMS, &gl},
        {MPV_RENDER_PARAM_INVALID, NULL},
    };
    if (!ensure(mpv_render_context_create(&render, player, parameters), "create mpv OpenGL context"))
        goto done;
    const char *load[] = {"loadfile", file, "replace", NULL};
    if (!ensure(mpv_command(player, load), "load") || !moving_frames(player, render, 320, 180, 0))
        goto done;
    if (!hardware_decode(player) && require_hw) goto done;

    EGLSurface replacement = surface(display, config, 640, 360);
    if (replacement == EGL_NO_SURFACE) goto done;
    if (!eglMakeCurrent(display, replacement, replacement, context)) {
        eglDestroySurface(display, replacement);
        goto done;
    }
    eglDestroySurface(display, target);
    target = replacement;
    const char *seek[] = {"seek", "4", "absolute+exact", NULL};
    passed = ensure(mpv_command(player, seek), "seek")
        && moving_frames(player, render, 640, 360, 4);
    if (passed && require_hw) passed = hardware_decode(player);
done:
    if (render) mpv_render_context_free(render);
    if (player) mpv_terminate_destroy(player);
    eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    if (target != EGL_NO_SURFACE) eglDestroySurface(display, target);
    if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context);
    return passed;
}

int main(int argc, char **argv) {
    if (argc != 2 && argc != 3) return 2;
    bool require_hw = argc == 3 && strcmp(argv[2], "--require-hwdec") == 0;
    bool software_decode = argc == 3 && strcmp(argv[2], "--software-decode") == 0;
    if (argc == 3 && !require_hw && !software_decode) return 2;
    EGLDisplay display = eglGetPlatformDisplay(EGL_PLATFORM_SURFACELESS_MESA, EGL_DEFAULT_DISPLAY, NULL);
    if (display == EGL_NO_DISPLAY || !eglInitialize(display, NULL, NULL)) {
        fprintf(stderr, "Surfaceless EGL unavailable: 0x%x\n", eglGetError());
        return 1;
    }
    EGLint attributes[] = {EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT,
                           EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_NONE};
    EGLConfig config;
    EGLint count;
    bool passed = eglBindAPI(EGL_OPENGL_API)
        && eglChooseConfig(display, attributes, &config, 1, &count) && count == 1
        && probe(display, config, argv[1], require_hw, software_decode)
        && probe(display, config, argv[1], require_hw, software_decode);
    if (!passed) fprintf(stderr, "OpenGL probe failed (EGL status: 0x%x)\n", eglGetError());
    eglTerminate(display);
    return passed ? 0 : 1;
}
