/*
 * Reads where every character of a page is, in one call. Asking for them one by one over JNI takes
 * seconds on a full page. Like pdf_annotations.c this uses the PDFium that is already loaded and a
 * page handle owned by the isolated worker, under its lock.
 * ABI declarations match https://pdfium.googlesource.com/pdfium/+/main/public/fpdf_text.h
 */
#include <jni.h>
#include <dlfcn.h>
#include <math.h>
#include <pthread.h>
#include <stdint.h>
#include <stdlib.h>

typedef void *PdfPage;
typedef void *PdfTextPage;
typedef struct { float left, top, right, bottom; } PdfRect;

/* Code, generated flag, left, top, right, bottom. A code point fits a float exactly. */
enum { FIELDS = 6 };

static struct {
    PdfTextPage (*load)(PdfPage);
    void (*close)(PdfTextPage);
    int (*count)(PdfTextPage);
    unsigned int (*unicode)(PdfTextPage, int);
    int (*generated)(PdfTextPage, int);
    int (*looseBox)(PdfTextPage, int, PdfRect *);
    int (*box)(PdfTextPage, int, double *, double *, double *, double *);
    int (*toDevice)(PdfPage, int, int, int, int, int, double, double, int *, int *);
} api;
static pthread_once_t once = PTHREAD_ONCE_INIT;
static const char *load_error;

static void load_api(void) {
    void *library = dlopen("libpdfium.so", RTLD_NOW | RTLD_LOCAL);
    if (!library) { load_error = "Existing PDFium library is unavailable"; return; }
#define LOAD(field, symbol) do { \
    *(void **)(&api.field) = dlsym(library, symbol); \
    if (!api.field) { load_error = "Existing PDFium is missing " symbol; return; } \
} while (0)
    LOAD(load, "FPDFText_LoadPage");
    LOAD(close, "FPDFText_ClosePage");
    LOAD(count, "FPDFText_CountChars");
    LOAD(unicode, "FPDFText_GetUnicode");
    LOAD(generated, "FPDFText_IsGenerated");
    LOAD(looseBox, "FPDFText_GetLooseCharBox");
    LOAD(box, "FPDFText_GetCharBox");
    LOAD(toDevice, "FPDF_PageToDevice");
#undef LOAD
}

static void fail(JNIEnv *env, const char *message) {
    if ((*env)->ExceptionCheck(env)) return;
    jclass type = (*env)->FindClass(env, "java/io/IOException");
    if (type) (*env)->ThrowNew(env, type, message);
}

/* From page space, with its own origin, rotation and crop box, to points from the top left. */
typedef struct { double x0, y0, xx, xy, yx, yy; } Mapping;

static int mapping_of(PdfPage page, int width, int height, Mapping *out) {
    /* The engine answers in whole device pixels, so a large device is asked for exact fractions. */
    const int scale = 1000000 / (width > height ? width : height);
    const double step = 1000;
    int x0, y0, x1, y1, x2, y2;
    if (scale < 1) return 0;
    const int w = width * scale, h = height * scale;
    if (!api.toDevice(page, 0, 0, w, h, 0, 0, 0, &x0, &y0) ||
            !api.toDevice(page, 0, 0, w, h, 0, step, 0, &x1, &y1) ||
            !api.toDevice(page, 0, 0, w, h, 0, 0, step, &x2, &y2)) return 0;
    out->x0 = (double)x0 / scale;
    out->y0 = (double)y0 / scale;
    out->xx = (x1 - x0) / step / scale;
    out->yx = (y1 - y0) / step / scale;
    out->xy = (x2 - x0) / step / scale;
    out->yy = (y2 - y0) / step / scale;
    return 1;
}

static int map_box(const Mapping *m, const PdfRect *in, float *out) {
    const double ax = m->x0 + m->xx * in->left + m->xy * in->top;
    const double ay = m->y0 + m->yx * in->left + m->yy * in->top;
    const double bx = m->x0 + m->xx * in->right + m->xy * in->bottom;
    const double by = m->y0 + m->yx * in->right + m->yy * in->bottom;
    out[0] = (float)fmin(ax, bx);
    out[1] = (float)fmin(ay, by);
    out[2] = (float)fmax(ax, bx);
    out[3] = (float)fmax(ay, by);
    for (int i = 0; i < 4; ++i) if (!isfinite(out[i]) || fabsf(out[i]) > 1e7f) return 0;
    return 1;
}

JNIEXPORT jfloatArray JNICALL
Java_com_example_frogreader_data_pdf_compat_PdfiumTextNative_readCharacters(
        JNIEnv *env, jclass type, jlong page_pointer, jint width, jint height, jint limit) {
    (void)type;
    pthread_once(&once, load_api);
    if (load_error) { fail(env, load_error); return NULL; }
    if (!page_pointer || width < 1 || height < 1) { fail(env, "Invalid PDF text page"); return NULL; }
    PdfPage page = (PdfPage)(uintptr_t)page_pointer;
    Mapping mapping;
    if (!mapping_of(page, width, height, &mapping)) { fail(env, "Cannot map PDF page"); return NULL; }
    PdfTextPage text = api.load(page);
    if (!text) { fail(env, "Cannot read PDF page text"); return NULL; }

    jfloatArray result = NULL;
    float *values = NULL;
    const int count = api.count(text);
    if (count < 0 || count > limit) { fail(env, "PDF page text exceeds the supported size"); goto done; }
    values = malloc(((size_t)count * FIELDS + 1) * sizeof(float));
    if (!values) { fail(env, "Could not allocate PDF page text"); goto done; }
    for (int i = 0; i < count; ++i) {
        float *out = values + (size_t)i * FIELDS;
        PdfRect box = { 0, 0, 0, 0 };
        const unsigned int code = api.unicode(text, i);
        out[0] = code > 0x10FFFF ? (float)0xFFFD : (float)code;
        out[1] = api.generated(text, i) == 1 ? 1.f : 0.f;
        /* The loose box is as high as the font; a font without that size only has the drawn shape. */
        if (!api.looseBox(text, i, &box) || box.left == box.right || box.top == box.bottom) {
            double left = 0, right = 0, bottom = 0, top = 0;
            if (api.box(text, i, &left, &right, &bottom, &top)) {
                box = (PdfRect) { (float)left, (float)top, (float)right, (float)bottom };
            }
        }
        if (!map_box(&mapping, &box, out + 2)) {
            /* A character with a broken place cannot be selected, but the page still can. */
            out[1] = 1.f;
            out[2] = out[3] = out[4] = out[5] = 0.f;
        }
    }
    result = (*env)->NewFloatArray(env, count * FIELDS);
    if (result) (*env)->SetFloatArrayRegion(env, result, 0, count * FIELDS, values);
done:
    free(values);
    api.close(text);
    return result;
}
