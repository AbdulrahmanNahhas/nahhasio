#define _GNU_SOURCE
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <mpv/client.h>
#include <mpv/render.h>
#include <mpv/stream_cb.h>
#include "gpu.h"

struct status {
    double position, duration;
    int64_t audio, subtitle;
    int paused, buffering, ended, hardware;
    uint32_t width, height;
};

typedef bool (*reader)(const void *, uint64_t, uint8_t *, size_t);
struct player {
    mpv_handle *mpv;
    mpv_render_context *render;
    struct gpu gpu;
    reader read;
    void *ctx;
    int64_t size;
    int w, h;
};
struct stream { struct player *player; int64_t offset; };

static int64_t stream_read(void *cookie, char *buf, uint64_t count) {
    struct stream *s = cookie;
    uint64_t remaining = s->player->size - s->offset;
    if (count > remaining) count = remaining;
    if (count > 262144) count = 262144;
    if (!count) return 0;
    if (!s->player->read(s->player->ctx, s->offset, (uint8_t *)buf, count)) return -1;
    s->offset += count;
    return count;
}

static int64_t stream_seek(void *cookie, int64_t offset) {
    struct stream *s = cookie;
    if (offset < 0 || offset > s->player->size) return -1;
    return s->offset = offset;
}

static int64_t stream_size(void *cookie) { return ((struct stream *)cookie)->player->size; }

static int stream_open(void *cookie, char *uri, mpv_stream_cb_info *info) {
    if (strcmp(uri, "watch://source")) return MPV_ERROR_LOADING_FAILED;
    struct stream *s = calloc(1, sizeof(*s));
    if (!s) return MPV_ERROR_NOMEM;
    s->player = cookie;
    info->cookie = s;
    info->read_fn = stream_read;
    info->seek_fn = stream_seek;
    info->size_fn = stream_size;
    info->close_fn = free;
    return 0;
}

void watch_close(struct player *p) {
    if (p->render) {
        mpv_render_context_set_update_callback(p->render, NULL, NULL);
        mpv_render_context_free(p->render);
    }
    if (p->mpv) {
        mpv_set_wakeup_callback(p->mpv, NULL, NULL);
        mpv_terminate_destroy(p->mpv);
    }
    free_gpu(&p->gpu);
    free(p);
}

struct player *watch_open(void *ctx, int64_t size, reader read, void (*wake)(void *),
                          const char *device, bool muted) {
    struct player *p = calloc(1, sizeof(*p));
    if (!p) return NULL;
    p->gpu.fd = -1;
    p->ctx = ctx;
    p->read = read;
    p->size = size;
    p->mpv = mpv_create();
    if (!p->mpv) goto fail;
    bool gpu = *device && init_gpu(&p->gpu, device);
    if (!gpu) free_gpu(&p->gpu);
    const char *options[][2] = {
        {"config", "no"}, {"access-references", "no"}, {"demuxer", "lavf"},
        {"sub-auto", "no"}, {"audio-file-auto", "no"}, {"slang", "ar,ara,en,eng"},
        {"subs-fallback", "yes"}, {"keep-open", "yes"}, {"vo", "libmpv"},
        {"hwdec", gpu ? "vulkan-copy,vaapi-copy" : "no"}, {"video-timing-offset", "0"},
        {"mute", muted ? "yes" : "no"}, {"demuxer-max-bytes", "32MiB"},
    };
    for (size_t i = 0; i < sizeof(options)/sizeof(options[0]); ++i)
        if (mpv_set_option_string(p->mpv, options[i][0], options[i][1]) < 0) goto fail;
    // The isolated native test compositor has no audio server.
    if (muted && mpv_set_option_string(p->mpv, "ao", "null") < 0) goto fail;
    const char *scripts[] = {"load-scripts", "ytdl"};
    for (size_t i = 0; i < 2; ++i) {
        int rc = mpv_set_option_string(p->mpv, scripts[i], "no");
        if (rc < 0 && rc != MPV_ERROR_OPTION_NOT_FOUND) goto fail;
    }
    // Only the app can read bytes. Never give a URL, credential or filesystem path to mpv.
    char *keys[] = {"protocol_whitelist", "format_whitelist"};
    mpv_node values[] = {
        {.format = MPV_FORMAT_STRING, .u.string = "watch"},
        {.format = MPV_FORMAT_STRING, .u.string = "matroska,webm,mov,mp4,m4a,3gp,3g2,mj2,avi,mpegts,mpeg,ogg,flv"},
    };
    mpv_node_list map = {.num = 2, .keys = keys, .values = values};
    mpv_node node = {.format = MPV_FORMAT_NODE_MAP, .u.list = &map};
    if (mpv_set_option(p->mpv, "demuxer-lavf-o", MPV_FORMAT_NODE, &node) < 0 ||
        mpv_initialize(p->mpv) < 0 || mpv_stream_cb_add_ro(p->mpv, "watch", p, stream_open) < 0) goto fail;
    mpv_opengl_init_params gl = {.get_proc_address = resolve};
    mpv_render_param params[] = {
        {MPV_RENDER_PARAM_API_TYPE, gpu ? MPV_RENDER_API_TYPE_OPENGL : MPV_RENDER_API_TYPE_SW},
        {gpu ? MPV_RENDER_PARAM_OPENGL_INIT_PARAMS : MPV_RENDER_PARAM_INVALID, &gl}, {0}
    };
    if (mpv_render_context_create(&p->render, p->mpv, params) < 0) goto fail;
    mpv_render_context_set_update_callback(p->render, wake, ctx);
    mpv_set_wakeup_callback(p->mpv, wake, ctx);
    const char *props[] = {"time-pos", "duration", "aid", "sid", "pause", "paused-for-cache",
                           "eof-reached", "hwdec-current"};
    const mpv_format formats[] = {MPV_FORMAT_DOUBLE, MPV_FORMAT_DOUBLE, MPV_FORMAT_INT64,
        MPV_FORMAT_INT64, MPV_FORMAT_FLAG, MPV_FORMAT_FLAG, MPV_FORMAT_FLAG, MPV_FORMAT_STRING};
    for (size_t i = 0; i < 8; i++)
        if (mpv_observe_property(p->mpv, i, props[i], formats[i]) < 0) goto fail;
    const char *load[] = {"loadfile", "watch://source", "replace", NULL};
    if (mpv_command_async(p->mpv, 0, load) >= 0) return p;
fail:
    watch_close(p);
    return NULL;
}

void watch_command(struct player *p, int command, double seconds) {
    if (command == 7 && seconds >= 0 && seconds <= 31536000) {
        mpv_set_property_async(p->mpv, 1, "time-pos", MPV_FORMAT_DOUBLE, &seconds);
        return;
    }
    const char *args[][4] = {
        {"cycle", "pause"}, {"seek", "10", "relative+exact"}, {"seek", "-10", "relative+exact"},
        {"cycle", "audio"}, {"cycle", "sub"}, {"seek", "0", "absolute+exact"}, {"cycle", "mute"}
    };
    if (command < 0 || command > 6) return;
    mpv_command_async(p->mpv, 1, args[command]);
    if (command == 5) {
        const char *resume[] = {"set", "pause", "no", NULL};
        mpv_command_async(p->mpv, 1, resume);
    }
}

int watch_tick(struct player *p, struct status *s) {
    for (;;) {
        mpv_event *event = mpv_wait_event(p->mpv, 0);
        if (event->event_id == MPV_EVENT_NONE) break;
        if (event->event_id == MPV_EVENT_SHUTDOWN ||
            (event->event_id == MPV_EVENT_COMMAND_REPLY && !event->reply_userdata && event->error < 0) ||
            (event->event_id == MPV_EVENT_END_FILE &&
             ((mpv_event_end_file *)event->data)->reason == MPV_END_FILE_REASON_ERROR)) return -1;
        if (event->event_id == MPV_EVENT_VIDEO_RECONFIG) {
            int64_t w = 0, h = 0;
            mpv_get_property(p->mpv, "dwidth", MPV_FORMAT_INT64, &w);
            mpv_get_property(p->mpv, "dheight", MPV_FORMAT_INT64, &h);
            if (w > 0 && h > 0 && w <= 65536 && h <= 65536) {
                if (w > 1920) { h = h * 1920 / w; w = 1920; }
                if (h > 1080) { w = w * 1080 / h; h = 1080; }
                s->width = p->w = w;
                s->height = p->h = h;
            }
        }
        if (event->event_id != MPV_EVENT_PROPERTY_CHANGE) continue;
        mpv_event_property *prop = event->data;
        void *v = prop->data;
        if (prop->format == MPV_FORMAT_NONE) v = NULL;
        switch (event->reply_userdata) {
        case 0: if (v) s->position = *(double *)v; break;
        case 1: if (v) s->duration = *(double *)v; break;
        case 2: s->audio = v ? *(int64_t *)v : 0; break;
        case 3: s->subtitle = v ? *(int64_t *)v : 0; break;
        case 4: s->paused = v && *(int *)v; break;
        case 5: s->buffering = v && *(int *)v; break;
        case 6: s->ended = v && *(int *)v; break;
        case 7: s->hardware = v && *(char **)v && strcmp(*(char **)v, "no"); break;
        }
    }
    return (mpv_render_context_update(p->render) & MPV_RENDER_UPDATE_FRAME) && p->w && p->h;
}

int watch_render(struct player *p, unsigned index, void *pixels, size_t capacity, uint32_t *stride) {
    if (index >= 3 || !p->w || !p->h) return -1;
    if (p->gpu.context) {
        struct slot *s = &p->gpu.slots[index];
        if (!target(&p->gpu, s, p->w, p->h)) return -1;
        mpv_opengl_fbo fbo = {.fbo = (int)s->fbo, .w = p->w, .h = p->h};
        mpv_render_param params[] = {{MPV_RENDER_PARAM_OPENGL_FBO, &fbo}, {0}};
        if (mpv_render_context_render(p->render, params) < 0) return -1;
        glFinish();
        *stride = gbm_bo_get_stride(s->bo);
        return gbm_bo_get_fd(s->bo);
    }
    if (!pixels) return -2;
    int size[] = {p->w, p->h};
    size_t pitch = (size_t)p->w * 4;
    if (capacity < pitch * p->h) return -1;
    mpv_render_param params[] = {
        {MPV_RENDER_PARAM_SW_SIZE, size}, {MPV_RENDER_PARAM_SW_FORMAT, "bgr0"},
        {MPV_RENDER_PARAM_SW_STRIDE, &pitch}, {MPV_RENDER_PARAM_SW_POINTER, pixels}, {0}
    };
    return mpv_render_context_render(p->render, params) < 0 ? -1 : -3;
}
