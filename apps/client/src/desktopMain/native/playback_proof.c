#define _POSIX_C_SOURCE 200112L
#include <jni.h>
#include <locale.h>
#include <math.h>
#include <mpv/client.h>
#include <mpv/render.h>
#include <mpv/stream_cb.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

enum { MAX_SW_EDGE = 1920, MAX_SW_PIXELS = 1920 * 1080 };
enum { PROP_POSITION = 1, PROP_DURATION, PROP_PAUSE, PROP_BUFFERED, PROP_BUFFERING, PROP_EOF };
enum { SUBTITLE_COMMAND = 100, MAX_SUBTITLE_BYTES = 2 * 1024 * 1024 };

struct proof {
    mpv_handle *player;
    mpv_render_context *render;
    void *pixels;
    size_t pixel_capacity;
    int frame_width;
    int frame_height;
    JavaVM *vm;
    jobject source;
    jmethodID read;
    int64_t size;
    int64_t offset;
    double position;
    double duration;
    double buffered;
    int paused;
    int buffering;
    int eof;
    int subtitle_result;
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

static int64_t media_read(void *cookie, char *buffer, uint64_t count) {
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

static int64_t media_seek(void *cookie, int64_t offset) {
    struct proof *proof = cookie;
    if (offset < 0 || offset > proof->size) return MPV_ERROR_GENERIC;
    return proof->offset = offset;
}

static int64_t media_size(void *cookie) { return ((struct proof *)cookie)->size; }
static void media_close(void *cookie) { (void)cookie; }

static int media_open(void *cookie, char *uri, mpv_stream_cb_info *info) {
    if (strcmp(uri, "nahhasio-media://source") != 0) return MPV_ERROR_LOADING_FAILED;
    struct proof *proof = cookie;
    proof->offset = 0;
    info->cookie = proof;
    info->read_fn = media_read;
    info->seek_fn = media_seek;
    info->size_fn = media_size;
    info->close_fn = media_close;
    return 0;
}

static int start(struct proof *proof) {
    proof->player = mpv_create();
    int status = proof->player ? 0 : MPV_ERROR_NOMEM;
    const char *options[][2] = {
        {"config", "no"},
        {"access-references", "no"}, {"demuxer", "lavf"},
        {"sub-auto", "no"}, {"sub-ass-override", "no"}, {"audio-file-auto", "no"},
        {"slang", "ar,ara,en,eng"}, {"subs-fallback", "yes"},
        {"sub-font-size", "48"},
        {"audio", "auto"}, {"hwdec", "no"}, {"vo", "libmpv"},
        {"keep-open", "yes"},
        {"video-timing-offset", "0"},
    };
    for (size_t i = 0; status >= 0 && i < sizeof(options) / sizeof(*options); i++) {
        status = mpv_set_option_string(proof->player, options[i][0], options[i][1]);
    }
    // These options are absent when the corresponding script support is compiled out.
    const char *script_options[] = {"load-scripts", "ytdl"};
    for (size_t i = 0; status >= 0 && i < sizeof(script_options) / sizeof(*script_options); i++) {
        int result = mpv_set_option_string(proof->player, script_options[i], "no");
        if (result != MPV_ERROR_OPTION_NOT_FOUND) status = result;
    }
    char *keys[] = {"protocol_whitelist", "format_whitelist"};
    mpv_node values[] = {
        {.format = MPV_FORMAT_STRING, .u.string = "nahhasio-media"},
        {.format = MPV_FORMAT_STRING, .u.string = "matroska,webm,mov,mp4,m4a,3gp,3g2,mj2,avi,mpegts,mpeg,ogg,flv,srt,ass,webvtt"},
    };
    mpv_node_list options_map = {.num = 2, .keys = keys, .values = values};
    mpv_node node = {.format = MPV_FORMAT_NODE_MAP, .u.list = &options_map};
    if (status >= 0) status = mpv_set_option(proof->player, "demuxer-lavf-o", MPV_FORMAT_NODE, &node);
    if (status >= 0) status = mpv_initialize(proof->player);
    if (status >= 0)
        status = mpv_stream_cb_add_ro(proof->player, "nahhasio-media", proof, media_open);
    if (status >= 0)
        status = mpv_observe_property(proof->player, PROP_POSITION, "time-pos", MPV_FORMAT_DOUBLE);
    if (status >= 0)
        status = mpv_observe_property(proof->player, PROP_DURATION, "duration", MPV_FORMAT_DOUBLE);
    if (status >= 0)
        status = mpv_observe_property(proof->player, PROP_PAUSE, "pause", MPV_FORMAT_FLAG);
    if (status >= 0)
        status = mpv_observe_property(proof->player, PROP_BUFFERED, "demuxer-cache-time", MPV_FORMAT_DOUBLE);
    if (status >= 0)
        status = mpv_observe_property(proof->player, PROP_BUFFERING, "paused-for-cache", MPV_FORMAT_FLAG);
    if (status >= 0)
        status = mpv_observe_property(proof->player, PROP_EOF, "eof-reached", MPV_FORMAT_FLAG);
    mpv_render_param render[] = {
        {MPV_RENDER_PARAM_API_TYPE, MPV_RENDER_API_TYPE_SW},
        {MPV_RENDER_PARAM_INVALID, NULL},
    };
    if (status >= 0) status = mpv_render_context_create(&proof->render, proof->player, render);
    const char *command[] = {"loadfile", "nahhasio-media://source", "replace", NULL};
    return status < 0 ? status : mpv_command_async(proof->player, 0, command);
}

JNIEXPORT jlong JNICALL Java_io_nahhasio_client_NativeProof_openMedia(
    JNIEnv *env, jobject self, jobject source, jlong size
) {
    (void)self;
    const char *numeric = setlocale(LC_NUMERIC, NULL);
    if (!numeric || strcmp(numeric, "C") != 0 || !source || size <= 0) {
        fail(env, "Invalid media playback environment");
        return 0;
    }
    struct proof *proof = calloc(1, sizeof(*proof));
    if (!proof) {
        release(proof);
        fail(env, "Could not allocate media player");
        return 0;
    }
    proof->size = size;
    jclass type = (*env)->GetObjectClass(env, source);
    proof->read = (*env)->GetMethodID(env, type, "read", "(JI)[B");
    if (proof->read) proof->source = (*env)->NewGlobalRef(env, source);
    int status = proof->source && (*env)->GetJavaVM(env, &proof->vm) == JNI_OK
        ? start(proof) : MPV_ERROR_GENERIC;
    if (status >= 0) return (jlong)(intptr_t)proof;
    jobject ref = proof->source;
    release(proof);
    if (ref) (*env)->DeleteGlobalRef(env, ref);
    if (!(*env)->ExceptionCheck(env)) fail(env, mpv_error_string(status));
    return 0;
}

static int update_player(JNIEnv *env, struct proof *proof) {
    mpv_event *event;
    while ((event = mpv_wait_event(proof->player, 0))->event_id != MPV_EVENT_NONE) {
        if (event->event_id == MPV_EVENT_COMMAND_REPLY && event->reply_userdata == SUBTITLE_COMMAND)
            proof->subtitle_result = event->error < 0 ? -1 : 1;
        if (event->event_id == MPV_EVENT_PROPERTY_CHANGE) {
            const mpv_event_property *property = event->data;
            const void *value = property->data;
            if (event->reply_userdata == PROP_POSITION)
                proof->position = value && property->format == MPV_FORMAT_DOUBLE ? *(const double *)value : 0;
            if (event->reply_userdata == PROP_DURATION)
                proof->duration = value && property->format == MPV_FORMAT_DOUBLE ? *(const double *)value : 0;
            if (event->reply_userdata == PROP_PAUSE)
                proof->paused = value && property->format == MPV_FORMAT_FLAG && *(const int *)value;
            if (event->reply_userdata == PROP_BUFFERED)
                proof->buffered = value && property->format == MPV_FORMAT_DOUBLE ? *(const double *)value : 0;
            if (event->reply_userdata == PROP_BUFFERING)
                proof->buffering = value && property->format == MPV_FORMAT_FLAG && *(const int *)value;
            if (event->reply_userdata == PROP_EOF)
                proof->eof = value && property->format == MPV_FORMAT_FLAG && *(const int *)value;
        }
        if (event->event_id != MPV_EVENT_END_FILE) continue;
        const mpv_event_end_file *end = event->data;
        if (end->reason == MPV_END_FILE_REASON_ERROR) {
            fail(env, mpv_error_string(end->error));
            return -1;
        }
    }
    return !!(mpv_render_context_update(proof->render) & MPV_RENDER_UPDATE_FRAME);
}

JNIEXPORT jstring JNICALL Java_io_nahhasio_client_NativeProof_videoInfo(
    JNIEnv *env, jobject self, jlong handle
) {
    (void)self;
    if (!handle) return NULL;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    int64_t width = 0, height = 0;
    if (mpv_get_property(proof->player, "video-params/w", MPV_FORMAT_INT64, &width) < 0 ||
        mpv_get_property(proof->player, "video-params/h", MPV_FORMAT_INT64, &height) < 0) return NULL;
    double fps = 0.0;
    mpv_get_property(proof->player, "container-fps", MPV_FORMAT_DOUBLE, &fps);
    char *codec = mpv_get_property_string(proof->player, "video-codec");
    const char *format = codec && strspn(codec, "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-") == strlen(codec)
        ? codec : "";
    char details[96];
    if (isfinite(fps) && fps > 0 && fps < 1000)
        snprintf(details, sizeof(details), "%lld x %lld | %.3f fps%s%.24s", (long long)width, (long long)height,
            fps, *format ? " | " : "", format);
    else
        snprintf(details, sizeof(details), "%lld x %lld%s%.24s", (long long)width, (long long)height,
            *format ? " | " : "", format);
    mpv_free(codec);
    return (*env)->NewStringUTF(env, details);
}

JNIEXPORT jbyteArray JNICALL Java_io_nahhasio_client_NativeProof_frameSized(
    JNIEnv *env, jobject self, jlong handle, jint width, jint height
) {
    (void)self;
    if (width <= 0 || width > MAX_SW_EDGE || height <= 0 || height > MAX_SW_EDGE ||
        width % 16 != 0 || width * height > MAX_SW_PIXELS) {
        fail(env, "Invalid software framebuffer size");
        return NULL;
    }
    struct proof *proof = (struct proof *)(intptr_t)handle;
    int updated = update_player(env, proof);
    if (updated < 0 || (!updated && (!proof->frame_width ||
        (proof->frame_width == width && proof->frame_height == height)))) return NULL;

    int size[] = {width, height};
    size_t stride = (size_t)width * 4;
    size_t bytes = stride * height;
    if (bytes > proof->pixel_capacity) {
        void *pixels = NULL;
        if (posix_memalign(&pixels, 64, bytes) != 0) {
            fail(env, "Could not allocate software framebuffer");
            return NULL;
        }
        free(proof->pixels);
        proof->pixels = pixels;
        proof->pixel_capacity = bytes;
    }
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
    proof->frame_width = width;
    proof->frame_height = height;
    jbyteArray pixels = (*env)->NewByteArray(env, (jsize)bytes);
    if (pixels) (*env)->SetByteArrayRegion(env, pixels, 0, (jsize)bytes, proof->pixels);
    return pixels;
}

JNIEXPORT jdoubleArray JNICALL Java_io_nahhasio_client_NativeProof_status(
    JNIEnv *env, jobject self, jlong handle
) {
    (void)self;
    const struct proof *proof = (struct proof *)(intptr_t)handle;
    const jdouble values[] = {proof->position, proof->duration, proof->paused, proof->buffered, proof->buffering, proof->eof};
    const jsize count = sizeof(values) / sizeof(values[0]);
    jdoubleArray status = (*env)->NewDoubleArray(env, count);
    if (status) (*env)->SetDoubleArrayRegion(env, status, 0, count, values);
    return status;
}

JNIEXPORT void JNICALL Java_io_nahhasio_client_NativeProof_seek(
    JNIEnv *env, jobject self, jlong handle, jdouble seconds
) {
    (void)env;
    (void)self;
    if (!handle || !isfinite(seconds) || seconds < 0 || seconds > 1e9) return;
    char argument[32];
    snprintf(argument, sizeof(argument), "%.3f", seconds);
    struct proof *proof = (struct proof *)(intptr_t)handle;
    const char *command[] = {"seek", argument, "absolute+exact", NULL};
    mpv_command_async(proof->player, 0, command);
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
    if (!handle || action < 0 || action > 2) return;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    const char *pause[] = {"cycle", "pause", NULL};
    const char *back[] = {"seek", "-10", "relative+exact", NULL};
    const char *forward[] = {"seek", "10", "relative+exact", NULL};
    const char **command = action == 0 ? pause : action == 1 ? back : forward;
    mpv_command_async(proof->player, 0, command);
}

static mpv_node *entry_value(mpv_node_list *map, const char *key) {
    for (int i = 0; i < map->num; ++i) {
        if (strcmp(map->keys[i], key) == 0) return &map->values[i];
    }
    return NULL;
}

JNIEXPORT void JNICALL Java_io_nahhasio_client_NativeProof_setCaptionStyle(
    JNIEnv *env, jobject self, jlong handle, jint size, jint delay_ms, jboolean bold, jint rgb, jint opacity,
    jint background_rgb, jint background_opacity, jint position, jint outline
) {
    (void)env;
    (void)self;
    if (!handle || size < 24 || size > 80 || delay_ms < -5000 || delay_ms > 5000 ||
        opacity < 10 || opacity > 100 || background_opacity < 0 || background_opacity > 100 ||
        position < 0 || position > 100 || outline < 0 || outline > 8) return;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    double font_size = size, delay = delay_ms / 1000.0;
    int heavy = !!bold;
    double vertical_position = position, border_size = outline;
    char foreground[10], background[10];
    snprintf(foreground, sizeof(foreground), "#%02X%06X", (unsigned)(opacity * 255 / 100), (unsigned)rgb & 0xFFFFFF);
    snprintf(background, sizeof(background), "#%02X%06X", (unsigned)(background_opacity * 255 / 100), (unsigned)background_rgb & 0xFFFFFF);
    const char *color = foreground, *back_color = background_opacity > 0 ? background : "#AF000000";
    const char *border_style = background_opacity > 0 ? "background-box" : "outline-and-shadow";
    mpv_set_property_async(proof->player, 0, "sub-font-size", MPV_FORMAT_DOUBLE, &font_size);
    mpv_set_property_async(proof->player, 0, "sub-delay", MPV_FORMAT_DOUBLE, &delay);
    mpv_set_property_async(proof->player, 0, "sub-bold", MPV_FORMAT_FLAG, &heavy);
    mpv_set_property_async(proof->player, 0, "sub-color", MPV_FORMAT_STRING, &color);
    mpv_set_property_async(proof->player, 0, "sub-back-color", MPV_FORMAT_STRING, &back_color);
    mpv_set_property_async(proof->player, 0, "sub-border-style", MPV_FORMAT_STRING, &border_style);
    mpv_set_property_async(proof->player, 0, "sub-pos", MPV_FORMAT_DOUBLE, &vertical_position);
    mpv_set_property_async(proof->player, 0, "sub-outline-size", MPV_FORMAT_DOUBLE, &border_size);
}

JNIEXPORT jboolean JNICALL Java_io_nahhasio_client_NativeProof_addSubtitle(
    JNIEnv *env, jobject self, jlong handle, jbyteArray contents
) {
    (void)self;
    if (!handle || !contents) return JNI_FALSE;
    jsize size = (*env)->GetArrayLength(env, contents);
    if (size <= 0 || size > MAX_SUBTITLE_BYTES) return JNI_FALSE;
    const char prefix[] = "memory://";
    char *uri = malloc(sizeof(prefix) + (size_t)size);
    if (!uri) return JNI_FALSE;
    memcpy(uri, prefix, sizeof(prefix) - 1);
    char *data = uri + sizeof(prefix) - 1;
    (*env)->GetByteArrayRegion(env, contents, 0, size, (jbyte *)data);
    data[size] = '\0';
    int status = MPV_ERROR_INVALID_PARAMETER;
    if (!(*env)->ExceptionCheck(env) && !memchr(data, '\0', (size_t)size)) {
        struct proof *proof = (struct proof *)(intptr_t)handle;
        const char *args[] = {"sub-add", uri, "select", "Nahhasio", NULL};
        status = mpv_command_async(proof->player, SUBTITLE_COMMAND, args);
    }
    free(uri);
    return status >= 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL Java_io_nahhasio_client_NativeProof_takeSubtitleResult(
    JNIEnv *env, jobject self, jlong handle
) {
    (void)env;
    (void)self;
    if (!handle) return 0;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    int result = proof->subtitle_result;
    proof->subtitle_result = 0;
    return result;
}

JNIEXPORT void JNICALL Java_io_nahhasio_client_NativeProof_setPlaybackOption(
    JNIEnv *env, jobject self, jlong handle, jboolean speed, jdouble value
) {
    (void)env;
    (void)self;
    if (!handle || !isfinite(value) || (speed ? value < 0.25 || value > 3 : value < 0 || value > 100)) return;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    double setting = value;
    mpv_set_property_async(proof->player, 0, speed ? "speed" : "volume", MPV_FORMAT_DOUBLE, &setting);
}

JNIEXPORT jobjectArray JNICALL Java_io_nahhasio_client_NativeProof_tracks(
    JNIEnv *env, jobject self, jlong handle
) {
    (void)self;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    mpv_node node = {0};
    int status = mpv_get_property(proof->player, "track-list", MPV_FORMAT_NODE, &node);
    if (status < 0) return NULL;
    jclass string = (*env)->FindClass(env, "java/lang/String");
    int count = node.format == MPV_FORMAT_NODE_ARRAY ? node.u.list->num : 0;
    if (count > 128) count = 128;
    jobjectArray result = string ? (*env)->NewObjectArray(env, count, string, NULL) : NULL;
    for (int i = 0; result && i < count; ++i) {
        mpv_node *entry = &node.u.list->values[i];
        if (entry->format != MPV_FORMAT_NODE_MAP) continue;
        mpv_node_list *map = entry->u.list;
        mpv_node *type = entry_value(map, "type");
        mpv_node *id = entry_value(map, "id");
        if (!type || type->format != MPV_FORMAT_STRING ||
            !id || id->format != MPV_FORMAT_INT64 || id->u.int64 <= 0 ||
            id->u.int64 > INT32_MAX) continue;
        char kind = strcmp(type->u.string, "audio") == 0 ? 'a'
            : strcmp(type->u.string, "sub") == 0 ? 's' : 0;
        if (!kind) continue;
        mpv_node *language = entry_value(map, "lang");
        mpv_node *selected = entry_value(map, "selected");
        char tag[16] = {0};
        if (language && language->format == MPV_FORMAT_STRING) {
            for (size_t j = 0; j < sizeof(tag) - 1; ++j) {
                char ch = language->u.string[j];
                if (!ch) break;
                if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') ||
                    (ch >= '0' && ch <= '9') || ch == '-') tag[j] = ch;
                else { tag[0] = 0; break; }
            }
        }
        mpv_node *codec = entry_value(map, "codec");
        char format[32] = {0};
        if (codec && codec->format == MPV_FORMAT_STRING) {
            const char *allowed = "abcdefghijklmnopqrstuvwxyz0123456789_-";
            size_t length = strspn(codec->u.string, allowed);
            if (length < sizeof(format) && codec->u.string[length] == '\0')
                memcpy(format, codec->u.string, length);
        }
        mpv_node *external = entry_value(map, "external");
        char text[80];
        snprintf(text, sizeof(text), "%c:%d:%s:%d:%s:%d", kind, (int)id->u.int64, tag,
            selected && selected->format == MPV_FORMAT_FLAG && selected->u.flag, format,
            external && external->format == MPV_FORMAT_FLAG && external->u.flag);
        jstring value = (*env)->NewStringUTF(env, text);
        if (!value) break;
        (*env)->SetObjectArrayElement(env, result, i, value);
        (*env)->DeleteLocalRef(env, value);
        if ((*env)->ExceptionCheck(env)) break;
    }
    mpv_free_node_contents(&node);
    return result;
}

JNIEXPORT void JNICALL Java_io_nahhasio_client_NativeProof_selectTrack(
    JNIEnv *env, jobject self, jlong handle, jboolean subtitle, jint id
) {
    (void)env;
    (void)self;
    if (!handle || id < 0 || (!subtitle && id == 0)) return;
    struct proof *proof = (struct proof *)(intptr_t)handle;
    char track[16];
    if (id == 0) strcpy(track, "no");
    else snprintf(track, sizeof(track), "%d", id);
    const char *command[] = {"set", subtitle ? "sid" : "aid", track, NULL};
    mpv_command_async(proof->player, 0, command);
}
