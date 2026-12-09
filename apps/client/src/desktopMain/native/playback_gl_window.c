/* GTK owns the window and GL context. mpv and Skia draw to its framebuffer. */
#include <epoxy/egl.h>
#include <epoxy/gl.h>
#include <gtk/gtk.h>
#include <mpv/client.h>
#include "playback_gl_window.h"

struct window {
    JNIEnv *env;
    jobject overlay, source;
    jmethodID draw, reset, pointer, cancel;
    GMainLoop *loop;
    GtkWindow *window;
    GtkGLArea *area;
    jlong size, player;
    int hardware, seconds, failed, ready, phase;
    int width, height, render_width, render_height;
    unsigned updates, draws, measured, stage_frames;
    gint64 started, phase_at, last_presented, frame_counter, intervals[2048];
};

static void *gl_proc(void *unused, const char *name) {
    (void)unused;
    return (void *)eglGetProcAddress(name);
}

static void native_failure(struct window *w, const char *message) {
    fprintf(stderr, "OpenGL window: %s\n", message);
    w->failed = 1;
    g_main_loop_quit(w->loop);
}

static void report(struct window *w, const char *property) {
    char *value = nahhasio_gl_property(w->player, property);
    printf("OpenGL window: %s=%s\n", property, value ? value : "unavailable");
    mpv_free(value);
}

static void report_media(struct window *w) {
    const char *properties[] = {"hwdec-current", "video-params/w", "video-params/h",
        "video-params/primaries", "video-params/gamma", "video-params/colormatrix",
        "video-params/colorlevels", "frame-drop-count", "decoder-frame-drop-count"};
    for (unsigned i = 0; i < G_N_ELEMENTS(properties); ++i) report(w, properties[i]);
}

static int compare_intervals(const void *a, const void *b) {
    gint64 left = *(const gint64 *)a, right = *(const gint64 *)b;
    return (left > right) - (left < right);
}

static void report_pacing(struct window *w) {
    if (!w->measured) {
        puts("OpenGL window: compositor presentation timestamps unavailable");
        return;
    }
    qsort(w->intervals, w->measured, sizeof(w->intervals[0]), compare_intervals);
    printf("OpenGL window: compositor intervals n=%u p50=%.2fms p95=%.2fms max=%.2fms\n",
        w->measured, w->intervals[w->measured / 2] / 1000.,
        w->intervals[w->measured * 95 / 100] / 1000., w->intervals[w->measured - 1] / 1000.);
}

static gboolean tick(GtkWidget *widget, GdkFrameClock *clock, gpointer user_data) {
    struct window *w = user_data;
    const gint64 latest = gdk_frame_clock_get_frame_counter(clock);
    if (w->ready && w->phase == 0) {
        gint64 start = MAX(w->frame_counter + 1, gdk_frame_clock_get_history_start(clock));
        for (gint64 n = start; n < latest; ++n) {
            GdkFrameTimings *timing = gdk_frame_clock_get_timings(clock, n);
            if (!timing || !gdk_frame_timings_get_complete(timing)) break;
            w->frame_counter = n;
            gint64 presented = gdk_frame_timings_get_presentation_time(timing);
            if (presented > w->last_presented) {
                if (w->last_presented && w->measured < G_N_ELEMENTS(w->intervals))
                    w->intervals[w->measured++] = presented - w->last_presented;
                w->last_presented = presented;
            }
        }
    }
    if (w->seconds && g_get_monotonic_time() - w->started > (w->seconds + 12) * G_USEC_PER_SEC) {
        native_failure(w, "timed out before playback and both window transitions");
        return G_SOURCE_REMOVE;
    }
    gtk_gl_area_queue_render(GTK_GL_AREA(widget));
    return G_SOURCE_CONTINUE;
}

static gboolean draw(GtkGLArea *area, GdkGLContext *context, gpointer user_data) {
    (void)context;
    struct window *w = user_data;
    if (w->failed) return TRUE;
    GError *error = gtk_gl_area_get_error(area);
    if (error) {
        native_failure(w, error->message);
        return TRUE;
    }
    GLint fbo, viewport[4];
    glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING, &fbo);
    glGetIntegerv(GL_VIEWPORT, viewport);
    const int width = viewport[2], height = viewport[3];
    if (width <= 0 || height <= 0) return TRUE;
    if (!w->player) {
        w->started = g_get_monotonic_time();
        const mpv_opengl_init_params gl = {.get_proc_address = gl_proc};
        w->player = nahhasio_gl_open(w->env, w->source, w->size, &gl, w->hardware);
        if (!w->player) {
            native_failure(w, "could not initialize libmpv");
            return TRUE;
        }
        printf("OpenGL window: backend=%s GL=%s\n",
            G_OBJECT_TYPE_NAME(gtk_widget_get_display(GTK_WIDGET(area))), glGetString(GL_RENDERER));
    }
    // GTK may repaint the target independently of an mpv update. Redraw the
    // retained video before painting a transparent Compose scene over it.
    const int update = nahhasio_gl_frame(w->env, w->player, fbo, width, height, 1);
    if (update < 0) {
        native_failure(w, "libmpv render failed");
        return TRUE;
    }
    if (width != w->render_width || height != w->render_height) {
        w->render_width = width;
        w->render_height = height;
        printf("OpenGL window: target=%dx%d fbo=%d\n", width, height, fbo);
    }
    const int logical = gtk_widget_get_width(GTK_WIDGET(area));
    const float scale = logical > 0 ? (float)width / (float)logical : 1;
    (*w->env)->CallVoidMethod(w->env, w->overlay, w->draw, (jlong)(intptr_t)w, w->player, fbo, width, height,
        scale, (jlong)g_get_monotonic_time() * 1000);
    if ((*w->env)->ExceptionCheck(w->env)) {
        native_failure(w, "Compose draw failed");
        return TRUE;
    }
    ++w->draws;
    if (update) ++w->updates;
    const gint64 now = g_get_monotonic_time();
    if (!w->ready && update) {
        char *position = nahhasio_gl_property(w->player, "time-pos");
        w->ready = position != NULL;
        mpv_free(position);
        if (w->ready) {
            w->phase_at = now;
            w->width = width;
            w->height = height;
            printf("OpenGL window: first decoded draw %.2fms\n", (now - w->started) / 1000.);
            report_media(w);
        }
    }
    if (!w->ready || !w->seconds) return TRUE;
    if (w->phase == 0 && now - w->phase_at > w->seconds * G_USEC_PER_SEC) {
        report_pacing(w);
        w->phase = 1;
        gtk_window_fullscreen(w->window);
    } else if (w->phase == 1 && gtk_window_is_fullscreen(w->window)
        && (width != w->width || height != w->height)) {
        if (update && ++w->stage_frames >= 8) {
            printf("OpenGL window: fullscreen drew %u updated frames\n", w->stage_frames);
            w->stage_frames = 0;
            w->phase = 2;
            gtk_window_unfullscreen(w->window);
        }
    } else if (w->phase == 2 && !gtk_window_is_fullscreen(w->window)
        && width == w->width && height == w->height) {
        if (update && ++w->stage_frames >= 8) {
            printf("OpenGL window: restored drew %u updated frames, total draws=%u updates=%u\n",
                w->stage_frames, w->draws, w->updates);
            report_media(w);
            g_main_loop_quit(w->loop);
        }
    }
    return TRUE;
}

static void forward_pointer(struct window *w, int kind, double x, double y) {
    (*w->env)->CallVoidMethod(w->env, w->overlay, w->pointer, kind, x, y);
    if ((*w->env)->ExceptionCheck(w->env)) native_failure(w, "Compose input failed");
}

static void motion(GtkEventControllerMotion *controller, double x, double y, gpointer data) {
    (void)controller;
    forward_pointer(data, 0, x, y);
}

static void press(GtkGestureClick *gesture, int count, double x, double y, gpointer data) {
    (void)gesture; (void)count;
    forward_pointer(data, 1, x, y);
}

static void release(GtkGestureClick *gesture, int count, double x, double y, gpointer data) {
    (void)gesture; (void)count;
    forward_pointer(data, 2, x, y);
}

static gboolean keys(GtkEventControllerKey *controller, guint key, guint code,
                      GdkModifierType modifiers, gpointer data) {
    (void)controller; (void)code; (void)modifiers;
    struct window *w = data;
    if (key == GDK_KEY_F11 || (key == GDK_KEY_Escape && gtk_window_is_fullscreen(w->window))) {
        if (gtk_window_is_fullscreen(w->window)) gtk_window_unfullscreen(w->window);
        else gtk_window_fullscreen(w->window);
        return TRUE;
    }
    if (key == GDK_KEY_Escape) {
        g_main_loop_quit(w->loop);
        return TRUE;
    }
    return FALSE;
}

static gboolean close_window(GtkWindow *window, gpointer data) {
    (void)window;
    struct window *w = data;
    g_main_loop_quit(w->loop);
    return TRUE;
}

JNIEXPORT void JNICALL Java_io_nahhasio_client_GlWindow_fullscreen(JNIEnv *env, jobject self, jlong token) {
    (void)env; (void)self;
    struct window *w = (struct window *)(intptr_t)token;
    if (gtk_window_is_fullscreen(w->window)) gtk_window_unfullscreen(w->window);
    else gtk_window_fullscreen(w->window);
}

JNIEXPORT jboolean JNICALL Java_io_nahhasio_client_GlWindow_initialize(JNIEnv *env, jobject self) {
    (void)env; (void)self;
    return gtk_init_check() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL Java_io_nahhasio_client_GlWindow_run(
    JNIEnv *env, jobject self, jobject source, jlong size, jobject overlay, jint seconds, jboolean hw
) {
    (void)self;
    struct window w = {.env = env, .source = source, .overlay = overlay, .size = size,
        .hardware = hw, .seconds = seconds, .started = g_get_monotonic_time()};
    jclass type = (*env)->GetObjectClass(env, overlay);
    w.draw = (*env)->GetMethodID(env, type, "draw", "(JJIIIFJ)V");
    w.reset = (*env)->GetMethodID(env, type, "close", "()V");
    w.pointer = (*env)->GetMethodID(env, type, "pointer", "(IDD)V");
    w.cancel = (*env)->GetMethodID(env, (*env)->GetObjectClass(env, source), "cancel", "()V");
    if (!w.draw || !w.reset || !w.pointer || !w.cancel) return 1;
    w.loop = g_main_loop_new(NULL, FALSE);
    w.window = GTK_WINDOW(gtk_window_new());
    w.area = GTK_GL_AREA(gtk_gl_area_new());
    gtk_window_set_title(w.window, "Nahhasio OpenGL surface review");
    gtk_window_set_default_size(w.window, 960, 600);
    gtk_gl_area_set_allowed_apis(w.area, GDK_GL_API_GL);
    gtk_gl_area_set_required_version(w.area, 3, 3);
    gtk_gl_area_set_has_stencil_buffer(w.area, TRUE);
    gtk_gl_area_set_auto_render(w.area, FALSE);
    gtk_window_set_child(w.window, GTK_WIDGET(w.area));
    GtkEventController *pointer = gtk_event_controller_motion_new();
    GtkGesture *click = gtk_gesture_click_new();
    gtk_gesture_single_set_button(GTK_GESTURE_SINGLE(click), GDK_BUTTON_PRIMARY);
    GtkEventController *key = gtk_event_controller_key_new();
    g_signal_connect(pointer, "motion", G_CALLBACK(motion), &w);
    g_signal_connect(click, "pressed", G_CALLBACK(press), &w);
    g_signal_connect(click, "released", G_CALLBACK(release), &w);
    g_signal_connect(key, "key-pressed", G_CALLBACK(keys), &w);
    gtk_widget_add_controller(GTK_WIDGET(w.area), pointer);
    gtk_widget_add_controller(GTK_WIDGET(w.area), GTK_EVENT_CONTROLLER(click));
    gtk_widget_add_controller(GTK_WIDGET(w.window), key);
    g_signal_connect(w.area, "render", G_CALLBACK(draw), &w);
    g_signal_connect(w.window, "close-request", G_CALLBACK(close_window), &w);
    guint ticking = gtk_widget_add_tick_callback(GTK_WIDGET(w.area), tick, &w, NULL);
    gtk_window_present(w.window);
    if (!gtk_gl_area_get_error(w.area)) g_main_loop_run(w.loop);
    else native_failure(&w, gtk_gl_area_get_error(w.area)->message);
    const jthrowable exception = (*env)->ExceptionOccurred(env);
    if (exception) (*env)->ExceptionClear(env);
    gtk_gl_area_make_current(w.area);
    (*env)->CallVoidMethod(env, source, w.cancel);
    (*env)->CallVoidMethod(env, overlay, w.reset);
    if (w.player) nahhasio_gl_close(env, w.player);
    if (!w.failed) gtk_widget_remove_tick_callback(GTK_WIDGET(w.area), ticking);
    gtk_window_destroy(w.window);
    g_main_loop_unref(w.loop);
    if (exception && !(*env)->ExceptionCheck(env)) (*env)->Throw(env, exception);
    return w.failed;
}
