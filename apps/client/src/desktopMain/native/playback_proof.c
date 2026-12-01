#define _POSIX_C_SOURCE 200112L
#include <jni.h>
#include <locale.h>
#include <mpv/client.h>
#include <mpv/render.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

enum { WIDTH = 640, HEIGHT = 360, FRAME_BYTES = WIDTH * HEIGHT * 4 };

struct proof {
    mpv_handle *player;
    mpv_render_context *render;
    void *pixels;
};

static void release(struct proof *proof) {
    if (!proof) return;
    if (proof->render) mpv_render_context_free(proof->render);
    if (proof->player) mpv_terminate_destroy(proof->player);
    free(proof->pixels);
    free(proof);
}

static void fail(JNIEnv *env, const char *reason) {
    jclass type = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (type) (*env)->ThrowNew(env, type, reason);
}

JNIEXPORT jlong JNICALL Java_io_nahhasio_client_NativeProof_open(
    JNIEnv *env, jobject self, jbyteArray filename
) {
    (void)self;
    const char *numeric = setlocale(LC_NUMERIC, NULL);
    if (!numeric || strcmp(numeric, "C") != 0) {
        fail(env, "The playback proof requires LC_NUMERIC=C");
        return 0;
    }
    jsize length = (*env)->GetArrayLength(env, filename);
    if (length <= 0 || length > 16384) {
        fail(env, "Invalid local fixture path");
        return 0;
    }
    char *path = calloc((size_t)length + 1, 1);
    struct proof *proof = calloc(1, sizeof(*proof));
    if (!path || !proof || posix_memalign(&proof->pixels, 64, FRAME_BYTES) != 0) {
        free(path);
        release(proof);
        fail(env, "Could not allocate playback proof");
        return 0;
    }
    (*env)->GetByteArrayRegion(env, filename, 0, length, (jbyte *)path);
    if ((*env)->ExceptionCheck(env)) {
        free(path);
        release(proof);
        return 0;
    }
    proof->player = mpv_create();
    int status = proof->player ? 0 : MPV_ERROR_NOMEM;
    const char *options[][2] = {
        {"config", "no"}, {"load-scripts", "no"}, {"ytdl", "no"},
        {"access-references", "no"}, {"demuxer", "lavf"},
        {"demuxer-lavf-o", "protocol_whitelist=file"},
        {"audio", "no"}, {"hwdec", "no"}, {"vo", "libmpv"},
        {"loop-file", "inf"}, {"video-timing-offset", "0"},
    };
    for (size_t i = 0; status >= 0 && i < sizeof(options) / sizeof(*options); i++) {
        status = mpv_set_option_string(proof->player, options[i][0], options[i][1]);
    }
    if (status >= 0) status = mpv_initialize(proof->player);
    mpv_render_param render[] = {
        {MPV_RENDER_PARAM_API_TYPE, MPV_RENDER_API_TYPE_SW},
        {MPV_RENDER_PARAM_INVALID, NULL},
    };
    if (status >= 0) status = mpv_render_context_create(&proof->render, proof->player, render);
    const char *command[] = {"loadfile", path, "replace", NULL};
    if (status >= 0) status = mpv_command(proof->player, command);
    free(path);
    if (status >= 0) return (jlong)(intptr_t)proof;
    release(proof);
    fail(env, mpv_error_string(status));
    return 0;
}

JNIEXPORT jbyteArray JNICALL Java_io_nahhasio_client_NativeProof_frame(
    JNIEnv *env, jobject self, jlong handle
) {
    (void)self;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    mpv_event *event;
    while ((event = mpv_wait_event(proof->player, 0))->event_id != MPV_EVENT_NONE) {
        if (event->event_id != MPV_EVENT_END_FILE) continue;
        const mpv_event_end_file *end = event->data;
        if (end->reason == MPV_END_FILE_REASON_ERROR) {
            fail(env, mpv_error_string(end->error));
            return NULL;
        }
    }
    if (!(mpv_render_context_update(proof->render) & MPV_RENDER_UPDATE_FRAME)) return NULL;

    int size[] = {WIDTH, HEIGHT};
    size_t stride = WIDTH * 4;
    int block = 0;
    mpv_render_param render[] = {
        {MPV_RENDER_PARAM_SW_SIZE, size},
        {MPV_RENDER_PARAM_SW_FORMAT, "rgb0"},
        {MPV_RENDER_PARAM_SW_STRIDE, &stride},
        {MPV_RENDER_PARAM_SW_POINTER, proof->pixels},
        {MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME, &block},
        {MPV_RENDER_PARAM_INVALID, NULL},
    };
    int status = mpv_render_context_render(proof->render, render);
    if (status < 0) {
        fail(env, mpv_error_string(status));
        return NULL;
    }
    jbyteArray pixels = (*env)->NewByteArray(env, FRAME_BYTES);
    if (pixels) (*env)->SetByteArrayRegion(env, pixels, 0, FRAME_BYTES, proof->pixels);
    return pixels;
}

JNIEXPORT void JNICALL Java_io_nahhasio_client_NativeProof_close(
    JNIEnv *env, jobject self, jlong handle
) {
    (void)env;
    (void)self;
    release((struct proof *)(intptr_t)handle);
}
