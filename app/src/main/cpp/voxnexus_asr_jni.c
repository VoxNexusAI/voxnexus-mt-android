// JNI binding of the VoxNexus-sherpa-mnn streaming recognizer for speech input
// (ai.voxnexus.mt.demo.speech.AsrBridge).
//
// Plain C on purpose: the prebuilt sherpa-mnn libraries carry their own static C++ runtime, and this library links
// none, so the C API is the only thing between them and the app's libc++_shared.
//
// A handle owns one recognizer and its current stream. The calls are not thread-safe; the app makes all of them
// from its single speech thread (SpeechInput.ASR).

#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "sherpa-mnn/c-api/c-api.h"

typedef struct {
    const SherpaMnnOnlineRecognizer *recognizer;
    const SherpaMnnOnlineStream *stream;
    float *buf;
    jsize cap;
} Asr;

static Asr *asr(jlong handle) { return (Asr *) (intptr_t) handle; }

static void decode(Asr *a) {
    while (SherpaMnnIsOnlineStreamReady(a->recognizer, a->stream)) {
        SherpaMnnDecodeOnlineStream(a->recognizer, a->stream);
    }
}

JNIEXPORT jlong JNICALL
Java_ai_voxnexus_mt_demo_speech_AsrBridge_create(JNIEnv *env, jclass cls, jstring encoder, jstring decoder,
                                                 jstring joiner, jstring tokens, jint threads, jfloat blank_penalty) {
    (void) cls;
    const char *enc = (*env)->GetStringUTFChars(env, encoder, NULL);
    const char *dec = (*env)->GetStringUTFChars(env, decoder, NULL);
    const char *joi = (*env)->GetStringUTFChars(env, joiner, NULL);
    const char *tok = (*env)->GetStringUTFChars(env, tokens, NULL);

    // the settings of the VoxNexus ASR model cards and of the VoxNexus-ASR-Demo apps
    SherpaMnnOnlineRecognizerConfig cfg;
    memset(&cfg, 0, sizeof(cfg));
    cfg.feat_config.sample_rate = 16000;
    cfg.feat_config.feature_dim = 80;
    cfg.model_config.transducer.encoder = enc;
    cfg.model_config.transducer.decoder = dec;
    cfg.model_config.transducer.joiner = joi;
    cfg.model_config.tokens = tok;
    cfg.model_config.num_threads = threads;
    cfg.model_config.provider = "cpu";
    cfg.model_config.model_type = "zipformer2";
    cfg.decoding_method = "modified_beam_search";
    cfg.max_active_paths = 4;
    cfg.blank_penalty = blank_penalty;
    // endpoints split a long hold into segments at pauses: 2 s of silence before any text, 1 s after some, 20 s at most
    cfg.enable_endpoint = 1;
    cfg.rule1_min_trailing_silence = 2.0f;
    cfg.rule2_min_trailing_silence = 1.0f;
    cfg.rule3_min_utterance_length = 20.0f;

    const SherpaMnnOnlineRecognizer *recognizer = SherpaMnnCreateOnlineRecognizer(&cfg);

    (*env)->ReleaseStringUTFChars(env, encoder, enc);
    (*env)->ReleaseStringUTFChars(env, decoder, dec);
    (*env)->ReleaseStringUTFChars(env, joiner, joi);
    (*env)->ReleaseStringUTFChars(env, tokens, tok);
    if (recognizer == NULL) return 0;

    Asr *a = calloc(1, sizeof(Asr));
    if (a == NULL) {
        SherpaMnnDestroyOnlineRecognizer(recognizer);
        return 0;
    }
    a->recognizer = recognizer;
    a->stream = SherpaMnnCreateOnlineStream(recognizer);
    return (jlong) (intptr_t) a;
}

// Starts a new utterance: a fresh stream, because a finished one takes no more audio.
JNIEXPORT void JNICALL
Java_ai_voxnexus_mt_demo_speech_AsrBridge_begin(JNIEnv *env, jclass cls, jlong handle) {
    (void) env, (void) cls;
    Asr *a = asr(handle);
    if (a->stream != NULL) SherpaMnnDestroyOnlineStream(a->stream);
    a->stream = SherpaMnnCreateOnlineStream(a->recognizer);
}

JNIEXPORT void JNICALL
Java_ai_voxnexus_mt_demo_speech_AsrBridge_accept(JNIEnv *env, jclass cls, jlong handle, jfloatArray samples, jint n) {
    (void) cls;
    Asr *a = asr(handle);
    if (n <= 0) return;
    if (n > a->cap) {
        float *b = realloc(a->buf, sizeof(float) * (size_t) n);
        if (b == NULL) return;
        a->buf = b;
        a->cap = n;
    }
    (*env)->GetFloatArrayRegion(env, samples, 0, n, a->buf);
    SherpaMnnOnlineStreamAcceptWaveform(a->stream, 16000, a->buf, n);
    decode(a);
}

// The text of the current segment as UTF-8 (NewStringUTF wants modified UTF-8, so Kotlin decodes it).
JNIEXPORT jbyteArray JNICALL
Java_ai_voxnexus_mt_demo_speech_AsrBridge_text(JNIEnv *env, jclass cls, jlong handle) {
    (void) cls;
    Asr *a = asr(handle);
    const SherpaMnnOnlineRecognizerResult *r = SherpaMnnGetOnlineStreamResult(a->recognizer, a->stream);
    const char *text = (r != NULL && r->text != NULL) ? r->text : "";
    jsize len = (jsize) strlen(text);
    jbyteArray out = (*env)->NewByteArray(env, len);
    if (out != NULL) (*env)->SetByteArrayRegion(env, out, 0, len, (const jbyte *) text);
    if (r != NULL) SherpaMnnDestroyOnlineRecognizerResult(r);
    return out;
}

JNIEXPORT jboolean JNICALL
Java_ai_voxnexus_mt_demo_speech_AsrBridge_isEndpoint(JNIEnv *env, jclass cls, jlong handle) {
    (void) env, (void) cls;
    Asr *a = asr(handle);
    return SherpaMnnOnlineStreamIsEndpoint(a->recognizer, a->stream) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_ai_voxnexus_mt_demo_speech_AsrBridge_reset(JNIEnv *env, jclass cls, jlong handle) {
    (void) env, (void) cls;
    Asr *a = asr(handle);
    SherpaMnnOnlineStreamReset(a->recognizer, a->stream);
}

JNIEXPORT void JNICALL
Java_ai_voxnexus_mt_demo_speech_AsrBridge_finish(JNIEnv *env, jclass cls, jlong handle) {
    (void) env, (void) cls;
    Asr *a = asr(handle);
    SherpaMnnOnlineStreamInputFinished(a->stream);
    decode(a);
}

JNIEXPORT void JNICALL
Java_ai_voxnexus_mt_demo_speech_AsrBridge_free(JNIEnv *env, jclass cls, jlong handle) {
    (void) env, (void) cls;
    Asr *a = asr(handle);
    if (a == NULL) return;
    if (a->stream != NULL) SherpaMnnDestroyOnlineStream(a->stream);
    SherpaMnnDestroyOnlineRecognizer(a->recognizer);
    free(a->buf);
    free(a);
}
