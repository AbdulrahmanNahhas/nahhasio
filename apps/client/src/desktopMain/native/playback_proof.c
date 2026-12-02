#define _POSIX_C_SOURCE 200112L
#include <jni.h>
#include <locale.h>
#include <mpv/client.h>
#include <mpv/render.h>
#include <mpv/stream_cb.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

enum { WIDTH = 640, HEIGHT = 360, FRAME_BYTES = WIDTH * HEIGHT * 4 };

struct proof {
    mpv_handle *player;
    mpv_render_context *render;
    void *pixels;
    JavaVM *vm;
    jobject source;
    jmethodID read;
    int64_t size;
    int64_t offset;
    double position;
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

static int64_t linked_read(void *cookie, char *buffer, uint64_t count) {
    struct proof *proof = cookie;
    if (proof->offset == proof->size || !count) return 0;
    int64_t remaining = proof->size - proof->offset;
    jsize length = count > 256 * 1024 ? 256 * 1024 : (jsize)count;
    if (length > remaining) length = (jsize)remaining;
    JNIEnv *env = NULL;
    jint status = (*proof->vm)->GetEnv(proof->vm, (void **)&env, JNI_VERSION_1_6);
    if (status == JNI_EDETACHED &&
        (*proof->vm)->AttachCurrentThreadAsDaemon(proof->vm, (void **)&env, NULL) != JNI_OK) return -1;
    if (!env) return -1;
    jbyteArray bytes = (*env)->CallObjectMethod(env, proof->source, proof->read, (jlong)proof->offset, length);
    int64_t read = -1;
    if (!(*env)->ExceptionCheck(env) && bytes && (*env)->GetArrayLength(env, bytes) == length) {
        (*env)->GetByteArrayRegion(env, bytes, 0, length, (jbyte *)buffer);
        if (!(*env)->ExceptionCheck(env)) {
            proof->offset += length;
            read = length;
        }
    }
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    if (bytes) (*env)->DeleteLocalRef(env, bytes);
    if (status == JNI_EDETACHED) (*proof->vm)->DetachCurrentThread(proof->vm);
    return read;
}

static int64_t linked_seek(void *cookie, int64_t offset) {
    struct proof *proof = cookie;
    if (offset < 0 || offset > proof->size) return MPV_ERROR_GENERIC;
    return proof->offset = offset;
}

static int64_t linked_size(void *cookie) { return ((struct proof *)cookie)->size; }
static void linked_close(void *cookie) { (void)cookie; }

static int linked_open(void *cookie, char *uri, mpv_stream_cb_info *info) {
    if (strcmp(uri, "nahhasio-media://linked") != 0) return MPV_ERROR_LOADING_FAILED;
    struct proof *proof = cookie;
    proof->offset = 0;
    info->cookie = proof;
    info->read_fn = linked_read;
    info->seek_fn = linked_seek;
    info->size_fn = linked_size;
    info->close_fn = linked_close;
    return 0;
}

static int start(struct proof *proof, const char *path) {
    proof->player = mpv_create();
    int status = proof->player ? 0 : MPV_ERROR_NOMEM;
    const char *options[][2] = {
        {"config", "no"}, {"load-scripts", "no"}, {"ytdl", "no"},
        {"access-references", "no"}, {"demuxer", "lavf"},
        {"sub-auto", "no"}, {"audio-file-auto", "no"},
        {"audio", proof->source ? "auto" : "no"}, {"hwdec", "no"}, {"vo", "libmpv"},
        {"keep-open", proof->source ? "yes" : "no"},
        {"loop-file", proof->source ? "no" : "inf"}, {"video-timing-offset", "0"},
    };
    for (size_t i = 0; status >= 0 && i < sizeof(options) / sizeof(*options); i++) {
        status = mpv_set_option_string(proof->player, options[i][0], options[i][1]);
    }
    char *keys[] = {"protocol_whitelist", "format_whitelist"};
    mpv_node values[] = {
        {.format = MPV_FORMAT_STRING, .u.string = proof->source ? "nahhasio-media" : "file"},
        {.format = MPV_FORMAT_STRING, .u.string = "matroska,webm,mov,mp4,m4a,3gp,3g2,mj2,avi,mpegts,mpeg,ogg,flv"},
    };
    mpv_node_list options_map = {.num = 2, .keys = keys, .values = values};
    mpv_node node = {.format = MPV_FORMAT_NODE_MAP, .u.list = &options_map};
    if (status >= 0) status = mpv_set_option(proof->player, "demuxer-lavf-o", MPV_FORMAT_NODE, &node);
    if (status >= 0) status = mpv_initialize(proof->player);
    if (status >= 0 && proof->source)
        status = mpv_stream_cb_add_ro(proof->player, "nahhasio-media", proof, linked_open);
    if (status >= 0 && proof->source)
        status = mpv_observe_property(proof->player, 1, "time-pos", MPV_FORMAT_DOUBLE);
    mpv_render_param render[] = {
        {MPV_RENDER_PARAM_API_TYPE, MPV_RENDER_API_TYPE_SW},
        {MPV_RENDER_PARAM_INVALID, NULL},
    };
    if (status >= 0) status = mpv_render_context_create(&proof->render, proof->player, render);
    const char *command[] = {"loadfile", path, "replace", NULL};
    return status < 0 ? status : mpv_command_async(proof->player, 0, command);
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
    int status = start(proof, path);
    free(path);
    if (status >= 0) return (jlong)(intptr_t)proof;
    release(proof);
    fail(env, mpv_error_string(status));
    return 0;
}

JNIEXPORT jlong JNICALL Java_io_nahhasio_client_NativeProof_openLinked(
    JNIEnv *env, jobject self, jobject source, jlong size
) {
    (void)self;
    const char *numeric = setlocale(LC_NUMERIC, NULL);
    if (!numeric || strcmp(numeric, "C") != 0 || !source || size <= 0) {
        fail(env, "Invalid linked playback environment");
        return 0;
    }
    struct proof *proof = calloc(1, sizeof(*proof));
    if (!proof || posix_memalign(&proof->pixels, 64, FRAME_BYTES) != 0) {
        release(proof);
        fail(env, "Could not allocate linked player");
        return 0;
    }
    proof->size = size;
    jclass type = (*env)->GetObjectClass(env, source);
    proof->read = (*env)->GetMethodID(env, type, "read", "(JI)[B");
    if (proof->read) proof->source = (*env)->NewGlobalRef(env, source);
    int status = proof->source && (*env)->GetJavaVM(env, &proof->vm) == JNI_OK
        ? start(proof, "nahhasio-media://linked") : MPV_ERROR_GENERIC;
    if (status >= 0) return (jlong)(intptr_t)proof;
    jobject ref = proof->source;
    release(proof);
    if (ref) (*env)->DeleteGlobalRef(env, ref);
    if (!(*env)->ExceptionCheck(env)) fail(env, mpv_error_string(status));
    return 0;
}

JNIEXPORT jbyteArray JNICALL Java_io_nahhasio_client_NativeProof_frame(
    JNIEnv *env, jobject self, jlong handle
) {
    (void)self;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    mpv_event *event;
    while ((event = mpv_wait_event(proof->player, 0))->event_id != MPV_EVENT_NONE) {
        if (event->event_id == MPV_EVENT_PROPERTY_CHANGE && event->reply_userdata == 1) {
            const mpv_event_property *property = event->data;
            if (property->format == MPV_FORMAT_DOUBLE && property->data)
                proof->position = *(const double *)property->data;
        }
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

JNIEXPORT jdouble JNICALL Java_io_nahhasio_client_NativeProof_position(
    JNIEnv *env, jobject self, jlong handle
) {
    (void)env;
    (void)self;
    return ((struct proof *)(intptr_t)handle)->position;
}

JNIEXPORT void JNICALL Java_io_nahhasio_client_NativeProof_close(
    JNIEnv *env, jobject self, jlong handle
) {
    (void)self;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    jobject source = proof ? proof->source : NULL;
    release(proof);
    if (source) (*env)->DeleteGlobalRef(env, source);
}

JNIEXPORT void JNICALL Java_io_nahhasio_client_NativeProof_control(
    JNIEnv *env, jobject self, jlong handle, jint action
) {
    (void)env;
    (void)self;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    const char *pause[] = {"cycle", "pause", NULL};
    const char *back[] = {"seek", "-10", "relative+exact", NULL};
    const char *forward[] = {"seek", "10", "relative+exact", NULL};
    const char **command = action == 0 ? pause : action == 1 ? back : forward;
    mpv_command_async(proof->player, 0, command);
}
