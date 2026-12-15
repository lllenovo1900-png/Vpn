#include <jni.h>
#include <whisper.h>
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <string>
#include <vector>

struct VoiceModel {
    whisper_context *ctx;
    std::atomic<bool> cancelled{false};
};
static VoiceModel *model(jlong ptr) { return reinterpret_cast<VoiceModel*>(ptr); }
extern "C" JNIEXPORT jlong JNICALL Java_app_pixelkeys_keyboard_WhisperEngine_open(JNIEnv *env,jclass,jstring path) {
    const char *p=env->GetStringUTFChars(path,nullptr);
    if(!p)return 0;
    auto params=whisper_context_default_params();
    params.use_gpu=false;
    auto *ctx=whisper_init_from_file_with_params(p,params);
    env->ReleaseStringUTFChars(path,p);
    if(!ctx)return 0;
    return reinterpret_cast<jlong>(new VoiceModel{ctx});
}
extern "C" JNIEXPORT void JNICALL Java_app_pixelkeys_keyboard_WhisperEngine_abort(JNIEnv*,jclass,jlong ptr) {
    if(ptr)model(ptr)->cancelled.store(true);
}
extern "C" JNIEXPORT void JNICALL Java_app_pixelkeys_keyboard_WhisperEngine_reset(JNIEnv*,jclass,jlong ptr) {
    if(ptr)model(ptr)->cancelled.store(false);
}
extern "C" JNIEXPORT void JNICALL Java_app_pixelkeys_keyboard_WhisperEngine_release(JNIEnv*,jclass,jlong ptr) {
    if(ptr){auto *m=model(ptr);whisper_free(m->ctx);delete m;}
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_app_pixelkeys_keyboard_WhisperEngine_decode(JNIEnv *env,jclass,jlong ptr,jshortArray audio,jstring lang,jint threads) {
    if(!ptr||!audio||!lang)return nullptr;
    auto *m=model(ptr);
    const int n=env->GetArrayLength(audio);
    if(n<=0||n>16000*120)return nullptr;
    std::vector<jshort> pcm(n);
    env->GetShortArrayRegion(audio,0,n,pcm.data());
    if(env->ExceptionCheck())return nullptr;
    std::vector<float> samples(n);
    for(int i=0;i<n;++i)samples[i]=pcm[i]/32768.f;
    const char *language=env->GetStringUTFChars(lang,nullptr);
    if(!language)return nullptr;
    auto p=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.n_threads=std::clamp((int)threads,1,6);
    p.language=language;p.translate=false;p.no_context=true;
    p.print_progress=false;p.print_realtime=false;p.print_timestamps=false;p.print_special=false;
    p.no_timestamps=true;p.temperature=0.f;p.temperature_inc=0.f;
    p.abort_callback=[](void *data){return static_cast<VoiceModel*>(data)->cancelled.load();};
    p.abort_callback_user_data=m;
    const int rc=whisper_full(m->ctx,p,samples.data(),n);
    env->ReleaseStringUTFChars(lang,language);
    if(rc!=0||m->cancelled.load())return nullptr;
    std::string text;
    for(int i=0;i<whisper_full_n_segments(m->ctx);i++)text+=whisper_full_get_segment_text(m->ctx,i);
    auto result=env->NewByteArray((jsize)text.size());
    if(result&&!text.empty())env->SetByteArrayRegion(result,0,(jsize)text.size(),reinterpret_cast<const jbyte*>(text.data()));
    return result;
}
