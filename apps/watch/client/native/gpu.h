// Render into explicit linear GBM buffers. Only the playback thread touches GL.
#define GL_GLEXT_PROTOTYPES
#define EGL_EGLEXT_PROTOTYPES
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GL/gl.h>
#include <GL/glext.h>
#include <gbm.h>
#include <fcntl.h>
#include <unistd.h>
#include <mpv/render_gl.h>

struct slot {
    struct gbm_bo *bo;
    GLuint texture, fbo;
};

struct gpu {
    int fd;
    struct gbm_device *gbm;
    EGLDisplay display;
    EGLContext context;
    struct slot slots[3];
};

static void *resolve(void *ctx, const char *name) {
    (void)ctx;
    return (void *)eglGetProcAddress(name);
}

static void free_slot(struct slot *slot) {
    if (slot->fbo) glDeleteFramebuffers(1, &slot->fbo);
    if (slot->texture) glDeleteTextures(1, &slot->texture);
    if (slot->bo) gbm_bo_destroy(slot->bo);
    *slot = (struct slot){0};
}

static void free_gpu(struct gpu *g) {
    if (g->context) {
        for (int i = 0; i < 3; i++) free_slot(&g->slots[i]);
        eglMakeCurrent(g->display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        eglDestroyContext(g->display, g->context);
    }
    if (g->display) eglTerminate(g->display);
    if (g->gbm) gbm_device_destroy(g->gbm);
    if (g->fd >= 0) close(g->fd);
    *g = (struct gpu){.fd = -1};
}

static bool init_gpu(struct gpu *g, const char *device) {
    g->fd = open(device, O_RDWR | O_CLOEXEC);
    if (g->fd < 0 || !(g->gbm = gbm_create_device(g->fd))) return false;
    g->display = eglGetPlatformDisplay(EGL_PLATFORM_GBM_KHR, g->gbm, NULL);
    if (!g->display || !eglInitialize(g->display, NULL, NULL) || !eglBindAPI(EGL_OPENGL_API)) return false;
    g->context = eglCreateContext(g->display, EGL_NO_CONFIG_KHR, EGL_NO_CONTEXT, NULL);
    return g->context && eglMakeCurrent(g->display, EGL_NO_SURFACE, EGL_NO_SURFACE, g->context);
}

static bool target(struct gpu *g, struct slot *s, unsigned w, unsigned h) {
    if (s->bo && gbm_bo_get_width(s->bo) == w && gbm_bo_get_height(s->bo) == h) return true;
    free_slot(s);
    const uint64_t linear = 0;
    s->bo = gbm_bo_create_with_modifiers2(g->gbm, w, h, GBM_FORMAT_XRGB8888, &linear, 1,
                                          GBM_BO_USE_RENDERING);
    if (!s->bo || gbm_bo_get_modifier(s->bo) != 0 || gbm_bo_get_plane_count(s->bo) != 1 ||
        gbm_bo_get_offset(s->bo, 0) != 0) return false;
    int fd = gbm_bo_get_fd(s->bo);
    if (fd < 0) return false;
    const EGLAttrib attrs[] = {
        EGL_WIDTH, w, EGL_HEIGHT, h, EGL_LINUX_DRM_FOURCC_EXT, GBM_FORMAT_XRGB8888,
        EGL_DMA_BUF_PLANE0_FD_EXT, fd, EGL_DMA_BUF_PLANE0_OFFSET_EXT, 0,
        EGL_DMA_BUF_PLANE0_PITCH_EXT, gbm_bo_get_stride(s->bo),
        EGL_DMA_BUF_PLANE0_MODIFIER_LO_EXT, 0, EGL_DMA_BUF_PLANE0_MODIFIER_HI_EXT, 0, EGL_NONE
    };
    EGLImage image = eglCreateImage(g->display, EGL_NO_CONTEXT, EGL_LINUX_DMA_BUF_EXT, NULL, attrs);
    close(fd);
    if (!image) return false;
    typedef void (*bind_image)(GLenum, void *);
    bind_image bind = (bind_image)eglGetProcAddress("glEGLImageTargetTexture2DOES");
    glGenTextures(1, &s->texture);
    glBindTexture(GL_TEXTURE_2D, s->texture);
    if (bind) bind(GL_TEXTURE_2D, image);
    eglDestroyImage(g->display, image);
    glGenFramebuffers(1, &s->fbo);
    glBindFramebuffer(GL_FRAMEBUFFER, s->fbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, s->texture, 0);
    bool ok = glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE;
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glBindTexture(GL_TEXTURE_2D, 0);
    return ok;
}
