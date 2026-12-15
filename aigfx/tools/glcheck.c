/* Local Mesa/GLX shader compile+link checker (fallback when
 * glslangValidator is absent). Usage: glcheck a.vert a.frag [b.vert b.frag...]
 * Run under xvfb-run. The Python validator adapts the one ES-only
 * construct (samplerExternalOES -> sampler2D, extension line removed)
 * before invoking this; everything else is the shipped shader text. */
#include <stdio.h>
#include <stdlib.h>

typedef struct _XDisplay Display;
typedef unsigned long XID;
typedef XID GLXDrawable;
typedef struct __GLXcontextRec *GLXContext;
typedef struct __GLXFBConfigRec *GLXFBConfig;

extern Display *XOpenDisplay(const char *);
extern int XDefaultScreen(Display *);
extern GLXFBConfig *glXChooseFBConfig(Display *, int, const int *, int *);
extern GLXDrawable glXCreatePbuffer(Display *, GLXFBConfig, const int *);
extern GLXContext glXCreateNewContext(Display *, GLXFBConfig, int, GLXContext, int);
extern int glXMakeCurrent(Display *, GLXDrawable, GLXContext);
extern unsigned int glCreateShader(unsigned int);
extern void glShaderSource(unsigned int, int, const char *const *, const int *);
extern void glCompileShader(unsigned int);
extern void glGetShaderiv(unsigned int, unsigned int, int *);
extern void glGetShaderInfoLog(unsigned int, int, int *, char *);
extern unsigned int glCreateProgram(void);
extern void glAttachShader(unsigned int, unsigned int);
extern void glLinkProgram(unsigned int);
extern void glGetProgramiv(unsigned int, unsigned int, int *);
extern void glGetProgramInfoLog(unsigned int, int, int *, char *);
extern const unsigned char *glGetString(unsigned int);

static char *readf(const char *p) {
    FILE *f = fopen(p, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    char *s = malloc(n + 1);
    if (!s || fread(s, 1, n, f) != (size_t)n) { fclose(f); free(s); return NULL; }
    s[n] = 0;
    fclose(f);
    return s;
}

static unsigned shader(unsigned type, const char *src, const char *label) {
    unsigned s = glCreateShader(type);
    glShaderSource(s, 1, &src, NULL);
    glCompileShader(s);
    int ok = 0;
    glGetShaderiv(s, 0x8B81, &ok); /* GL_COMPILE_STATUS */
    char log[8192];
    int len = 0;
    glGetShaderInfoLog(s, sizeof log, &len, log);
    printf("%s compile %s %s\n", label, ok ? "OK" : "FAIL", len ? log : "");
    return ok ? s : 0;
}

int main(int argc, char **argv) {
    Display *d = XOpenDisplay(NULL);
    if (!d) { puts("no display"); return 2; }
    int scr = XDefaultScreen(d);
    /* GLX_DRAWABLE_TYPE=PBUFFER_BIT, GLX_RENDER_TYPE=RGBA_BIT,
     * GLX_X_RENDERABLE=True, RGBA8 */
    int at[] = {0x8010, 0x0004, 0x8011, 0x0001, 0x8012, 1, 8, 8, 9, 8, 10, 8, 11, 8, 0};
    int n = 0;
    GLXFBConfig *c = glXChooseFBConfig(d, scr, at, &n);
    if (!c || !n) { puts("no fbconfig"); return 2; }
    int pa[] = {0x8041, 64, 0x8042, 64, 0}; /* pbuffer width/height */
    GLXDrawable pb = glXCreatePbuffer(d, c[0], pa);
    GLXContext ctx = glXCreateNewContext(d, c[0], 0x8014, NULL, 1);
    if (!ctx || !glXMakeCurrent(d, pb, ctx)) { puts("no context"); return 2; }
    printf("GL %s | %s\n", glGetString(0x1F02), glGetString(0x1F01));
    int fails = 0;
    for (int i = 1; i + 1 < argc; i += 2) {
        char *v = readf(argv[i]), *f = readf(argv[i + 1]);
        if (!v || !f) { printf("read fail %s %s\n", argv[i], argv[i + 1]); fails++; continue; }
        char label[512];
        snprintf(label, sizeof label, "%s vertex", argv[i]);
        unsigned vs = shader(0x8B31, v, label);
        snprintf(label, sizeof label, "%s fragment", argv[i + 1]);
        unsigned fs = shader(0x8B30, f, label);
        if (!vs || !fs) { fails++; continue; }
        unsigned p = glCreateProgram();
        glAttachShader(p, vs);
        glAttachShader(p, fs);
        glLinkProgram(p);
        int ok = 0;
        glGetProgramiv(p, 0x8B82, &ok); /* GL_LINK_STATUS */
        char log[8192];
        int len = 0;
        glGetProgramInfoLog(p, sizeof log, &len, log);
        printf("%s link %s %s\n", argv[i], ok ? "OK" : "FAIL", len ? log : "");
        if (!ok) fails++;
    }
    return fails ? 1 : 0;
}
