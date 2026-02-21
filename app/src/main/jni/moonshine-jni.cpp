#include <jni.h>
#include <android/log.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <memory>
#include <string>
#include <vector>
#include <chrono>
#include <cmath>

#define LOG_TAG "MoonshineJNI"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#include "moonshine-c-api.h"
#include "utf8.h"

// Internal C-style speculative helper implemented in moonshine-c-api.cpp
extern "C" int32_t moonshine_transcribe_stream_speculative(
    int32_t transcriber_handle, int32_t stream_handle, 
    const int32_t *speculative_tokens, size_t speculative_tokens_count,
    uint32_t flags, struct transcript_t **out_transcript);

extern "C" int32_t moonshine_set_prompt(int32_t transcriber_handle, const char *prompt);

namespace {
// ... [get_class, get_field, get_method helpers same as before] ...
jclass get_class(JNIEnv *env, const char *className) {
  jclass clazz = env->FindClass(className);
  if (clazz == nullptr) throw std::runtime_error(std::string("Failed to find class: ") + className);
  return clazz;
}
jfieldID get_field(JNIEnv *env, jclass clazz, const char *fieldName, const char *fieldType) {
  jfieldID field = env->GetFieldID(clazz, fieldName, fieldType);
  if (field == nullptr) throw std::runtime_error(std::string("Failed to find field: ") + fieldName);
  return field;
}
jmethodID get_method(JNIEnv *env, jclass clazz, const char *methodName, const char *methodSignature) {
  jmethodID method = env->GetMethodID(clazz, methodName, methodSignature);
  if (method == nullptr) throw std::runtime_error(std::string("Failed to find method: ") + methodName);
  return method;
}

jobject c_transcript_to_jobject(JNIEnv *env, struct transcript_t *transcript) {
  jclass listClass = get_class(env, "java/util/ArrayList");
  jmethodID addMethod = get_method(env, listClass, "add", "(Ljava/lang/Object;)Z");
  jclass lineClass = get_class(env, "ai/moonshine/voice/TranscriptLine");
  jfieldID textField = get_field(env, lineClass, "text", "Ljava/lang/String;");
  jfieldID audioDataField = get_field(env, lineClass, "audioData", "[F");
  jfieldID startTimeField = get_field(env, lineClass, "startTime", "F");
  jfieldID durationField = get_field(env, lineClass, "duration", "F");
  jfieldID idField = get_field(env, lineClass, "id", "J");
  jfieldID isCompleteField = get_field(env, lineClass, "isComplete", "Z");
  jfieldID isUpdatedField = get_field(env, lineClass, "isUpdated", "Z");
  jfieldID isNewField = get_field(env, lineClass, "isNew", "Z");
  jfieldID hasTextChangedField = get_field(env, lineClass, "hasTextChanged", "Z");
  jfieldID hasSpeakerIdField = get_field(env, lineClass, "hasSpeakerId", "Z");
  jfieldID speakerIdField = get_field(env, lineClass, "speakerId", "J");
  jfieldID speakerIndexField = get_field(env, lineClass, "speakerIndex", "I");
  jmethodID listConstructor = get_method(env, listClass, "<init>", "()V");
  jobject linesList = env->NewObject(listClass, listConstructor);
  jmethodID lineConstructor = get_method(env, lineClass, "<init>", "()V");
  for (size_t i = 0; i < transcript->line_count; i++) {
    transcript_line_t *line = &transcript->lines[i];
    jobject jline = env->NewObject(lineClass, lineConstructor);
    std::string raw_text(line->text ? line->text : "");
    std::string sanitized_text = utf8::replace_invalid(raw_text);
    env->SetObjectField(jline, textField, env->NewStringUTF(sanitized_text.c_str()));
    jfloatArray audioDataArray = env->NewFloatArray(line->audio_data_count);
    env->SetFloatArrayRegion(audioDataArray, 0, line->audio_data_count, line->audio_data);
    env->SetObjectField(jline, audioDataField, audioDataArray);
    env->SetFloatField(jline, startTimeField, line->start_time);
    env->SetFloatField(jline, durationField, line->duration);
    env->SetLongField(jline, idField, line->id);
    env->SetBooleanField(jline, isCompleteField, line->is_complete);
    env->SetBooleanField(jline, isUpdatedField, line->is_updated);
    env->SetBooleanField(jline, isNewField, line->is_new);
    env->SetBooleanField(jline, hasTextChangedField, line->has_text_changed);
    env->SetBooleanField(jline, hasSpeakerIdField, line->has_speaker_id);
    env->SetLongField(jline, speakerIdField, line->speaker_id);
    env->SetIntField(jline, speakerIndexField, line->speaker_index);
    env->CallBooleanMethod(linesList, addMethod, jline);
    env->DeleteLocalRef(jline);
  }
  jclass transcriptClass = get_class(env, "ai/moonshine/voice/Transcript");
  jmethodID transcriptConstructor = get_method(env, transcriptClass, "<init>", "()V");
  jfieldID linesField = get_field(env, transcriptClass, "lines", "Ljava/util/List;");
  jobject jtranscript = env->NewObject(transcriptClass, transcriptConstructor);
  env->SetObjectField(jtranscript, linesField, linesList);
  return jtranscript;
}
}

extern "C" JNIEXPORT jint JNICALL
JNI_OnLoad(JavaVM* vm, void* reserved) {
    LOGI("JNI_OnLoad called");
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jint JNICALL
Java_ai_moonshine_voice_JNI_moonshineGetVersion(JNIEnv*, jobject) {
  int ver = moonshine_get_version();
  LOGD("Java_ai_moonshine_voice_JNI_moonshineGetVersion -> %d", ver);
  return ver;
}

extern "C" JNIEXPORT jint JNICALL
Java_ai_moonshine_voice_JNI_moonshineLoadTranscriberFromAssets(
    JNIEnv *env, jobject, jobject asset_manager, jstring path,
    jint model_arch, jobjectArray joptions) {
  LOGI("Java_ai_moonshine_voice_JNI_moonshineLoadTranscriberFromAssets(arch=%d)", model_arch);
  AAssetManager *mgr = AAssetManager_fromJava(env, asset_manager);
  const char *path_str = env->GetStringUTFChars(path, nullptr);
  
  std::vector<transcriber_option_t> coptions;
  coptions.push_back({"log_api_calls", "true"});
  coptions.push_back({"log_ort_run", "true"});
  
  int result = moonshine_load_transcriber_from_assets(mgr, path_str, model_arch, coptions.data(), coptions.size(), MOONSHINE_HEADER_VERSION);
  LOGI("  -> Result Handle: %d", result);
  env->ReleaseStringUTFChars(path, path_str);
  return result;
}

extern "C" JNIEXPORT int JNICALL
Java_ai_moonshine_voice_JNI_moonshineAddAudioToStream(
    JNIEnv *env, jobject, jint handle, jint stream, jfloatArray audio, jint rate) {
  auto start = std::chrono::high_resolution_clock::now();
  jsize len = env->GetArrayLength(audio);
  float *data = env->GetFloatArrayElements(audio, nullptr);
  
  // Audio Packet stats
  float sum = 0, min = 1.0, max = -1.0;
  for(int i=0; i<len; i++) {
      sum += data[i]*data[i];
      if(data[i] < min) min = data[i];
      if(data[i] > max) max = data[i];
  }
  float rms = std::sqrt(sum/len);
  
  int res = moonshine_transcribe_add_audio_to_stream(handle, stream, data, len, rate, 0);
  env->ReleaseFloatArrayElements(audio, data, JNI_ABORT);
  
  auto end = std::chrono::high_resolution_clock::now();
  auto dur = std::chrono::duration_cast<std::chrono::microseconds>(end - start).count();
  
  LOGD("moonshineAddAudioToStream(h=%d, s=%d): len=%d, rms=%.4f, min=%.2f, max=%.2f, time=%lldus, res=%d", 
       handle, stream, len, rms, min, max, dur, res);
  return res;
}

extern "C" JNIEXPORT jobject JNICALL
Java_ai_moonshine_voice_JNI_moonshineTranscribeStream(JNIEnv *env, jobject, jint handle, jint stream, jint flags) {
  auto start = std::chrono::high_resolution_clock::now();
  struct transcript_t *transcript = nullptr;
  int err = moonshine_transcribe_stream(handle, stream, flags, &transcript);
  
  auto end = std::chrono::high_resolution_clock::now();
  auto dur = std::chrono::duration_cast<std::chrono::milliseconds>(end - start).count();
  
  if (err != 0 || !transcript) {
      LOGE("moonshineTranscribeStream ERROR: res=%d, time=%lldms", err, dur);
      return nullptr;
  }
  
  LOGD("moonshineTranscribeStream(h=%d, s=%d): lines=%llu, time=%lldms", 
       handle, stream, transcript->line_count, dur);
  return c_transcript_to_jobject(env, transcript);
}

extern "C" JNIEXPORT jobject JNICALL
Java_ai_moonshine_voice_JNI_moonshineTranscribeStreamSpeculative(
    JNIEnv *env, jobject, jint handle, jint stream, jintArray speculative_tokens, jint flags) {
  LOGD("moonshineTranscribeStreamSpeculative called");
  struct transcript_t *transcript = nullptr;
  std::vector<int32_t> spec_tokens;
  if (speculative_tokens) {
      jsize len = env->GetArrayLength(speculative_tokens);
      spec_tokens.resize(len);
      env->GetIntArrayRegion(speculative_tokens, 0, len, spec_tokens.data());
  }
  int err = moonshine_transcribe_stream_speculative(handle, stream, spec_tokens.data(), spec_tokens.size(), flags, &transcript);
  if (err != 0 || !transcript) return nullptr;
  return c_transcript_to_jobject(env, transcript);
}

extern "C" JNIEXPORT int JNICALL
Java_ai_moonshine_voice_JNI_moonshineSetPrompt(JNIEnv *env, jobject, jint handle, jstring prompt) {
  const char *p = env->GetStringUTFChars(prompt, nullptr);
  LOGI("moonshineSetPrompt(h=%d): %s", handle, p);
  int res = moonshine_set_prompt(handle, p);
  env->ReleaseStringUTFChars(prompt, p);
  return res;
}

extern "C" JNIEXPORT int JNICALL
Java_ai_moonshine_voice_JNI_moonshineCreateStream(JNIEnv*, jobject, jint handle) {
  int s = moonshine_create_stream(handle, 0);
  LOGI("moonshine_create_stream(h=%d) -> handle %d", handle, s);
  return s;
}

extern "C" JNIEXPORT int JNICALL
Java_ai_moonshine_voice_JNI_moonshineStartStream(JNIEnv*, jobject, jint handle, jint stream) {
  int res = moonshine_start_stream(handle, stream);
  LOGI("moonshine_start_stream(h=%d, s=%d) -> %d", handle, stream, res);
  return res;
}

extern "C" JNIEXPORT int JNICALL
Java_ai_moonshine_voice_JNI_moonshineStopStream(JNIEnv*, jobject, jint handle, jint stream) {
  int res = moonshine_stop_stream(handle, stream);
  LOGI("moonshine_stop_stream(h=%d, s=%d) -> %d", handle, stream, res);
  return res;
}

extern "C" JNIEXPORT void JNICALL
Java_ai_moonshine_voice_JNI_moonshineFreeTranscriber(JNIEnv*, jobject, jint handle) {
  LOGI("moonshine_free_transcriber(h=%d)", handle);
  moonshine_free_transcriber(handle);
}
