#pragma once
#include <jni.h>
#include <mpv/render_gl.h>

/* All GL operations and disposal are called with the same current context. */
jlong nahhasio_gl_open(JNIEnv *, jobject source, jlong size, const mpv_opengl_init_params *, int hw);
int nahhasio_gl_frame(JNIEnv *, jlong, int fbo, int width, int height, int resized);
char *nahhasio_gl_property(jlong, const char *);
void nahhasio_gl_close(JNIEnv *, jlong);
