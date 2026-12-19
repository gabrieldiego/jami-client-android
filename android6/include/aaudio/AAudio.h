#pragma once

// The subset of AAudio used by Jami. No Android system library is replaced.
// Oboe maps call playback, voice capture and ringtone usage to OpenSL ES.
#include <oboe/Oboe.h>
#include <memory>

using aaudio_result_t = oboe::Result;
using aaudio_data_callback_result_t = oboe::DataCallbackResult;
using aaudio_usage_t = oboe::Usage;
using aaudio_content_type_t = oboe::ContentType;
using aaudio_input_preset_t = oboe::InputPreset;
constexpr auto AAUDIO_OK = oboe::Result::OK;
constexpr auto AAUDIO_ERROR_DISCONNECTED = oboe::Result::ErrorDisconnected;
constexpr auto AAUDIO_CALLBACK_RESULT_STOP = oboe::DataCallbackResult::Stop;
constexpr auto AAUDIO_CALLBACK_RESULT_CONTINUE = oboe::DataCallbackResult::Continue;
constexpr auto AAUDIO_DIRECTION_INPUT = oboe::Direction::Input;
constexpr auto AAUDIO_DIRECTION_OUTPUT = oboe::Direction::Output;
constexpr auto AAUDIO_FORMAT_PCM_FLOAT = oboe::AudioFormat::Float;
constexpr auto AAUDIO_SHARING_MODE_SHARED = oboe::SharingMode::Shared;
constexpr auto AAUDIO_PERFORMANCE_MODE_LOW_LATENCY = oboe::PerformanceMode::LowLatency;
constexpr auto AAUDIO_PERFORMANCE_MODE_POWER_SAVING = oboe::PerformanceMode::PowerSaving;
constexpr auto AAUDIO_USAGE_VOICE_COMMUNICATION = oboe::Usage::VoiceCommunication;
constexpr auto AAUDIO_USAGE_NOTIFICATION_RINGTONE = oboe::Usage::NotificationRingtone;
constexpr auto AAUDIO_CONTENT_TYPE_SPEECH = oboe::ContentType::Speech;
constexpr auto AAUDIO_CONTENT_TYPE_MUSIC = oboe::ContentType::Music;
constexpr auto AAUDIO_INPUT_PRESET_VOICE_COMMUNICATION = oboe::InputPreset::VoiceCommunication;

struct AAudioStream;
using DataFn = aaudio_data_callback_result_t (*)(AAudioStream*, void*, void*, int32_t);
using ErrorFn = void (*)(AAudioStream*, void*, aaudio_result_t);

struct AAudioStreamBuilder : oboe::AudioStreamBuilder {
    DataFn data = nullptr;
    ErrorFn error = nullptr;
    void* dataContext = nullptr;
    void* errorContext = nullptr;
};

// Jami compares stream addresses in callbacks. Keep that identity stable
// until close(), independently of the temporary builder.
struct AAudioStream : oboe::AudioStreamCallback {
    explicit AAudioStream(const AAudioStreamBuilder& b)
        : data(b.data), error(b.error), dataContext(b.dataContext), errorContext(b.errorContext) {}

    aaudio_data_callback_result_t onAudioReady(oboe::AudioStream*, void* buffer, int32_t frames) override {
        return data(this, dataContext, buffer, frames);
    }
    bool onError(oboe::AudioStream*, oboe::Result result) override {
        if (!error) return false;
        error(this, errorContext, result);
        return true; // Jami's recovery thread stops and closes the stream.
    }
    DataFn data;
    ErrorFn error;
    void* dataContext;
    void* errorContext;
    std::shared_ptr<oboe::AudioStream> stream;
};

inline void AAudio_createStreamBuilder(AAudioStreamBuilder** out) {
    *out = new AAudioStreamBuilder;
    (*out)->setAudioApi(oboe::AudioApi::OpenSLES);
}
inline void AAudioStreamBuilder_delete(AAudioStreamBuilder* b) { delete b; }
inline void AAudioStreamBuilder_setDirection(AAudioStreamBuilder* b, oboe::Direction v) { b->setDirection(v); }
inline void AAudioStreamBuilder_setFormat(AAudioStreamBuilder* b, oboe::AudioFormat v) { b->setFormat(v); }
inline void AAudioStreamBuilder_setSharingMode(AAudioStreamBuilder* b, oboe::SharingMode v) { b->setSharingMode(v); }
inline void AAudioStreamBuilder_setPerformanceMode(AAudioStreamBuilder* b, oboe::PerformanceMode v) { b->setPerformanceMode(v); }
inline void AAudioStreamBuilder_setUsage(AAudioStreamBuilder* b, aaudio_usage_t v) { b->setUsage(v); }
inline void AAudioStreamBuilder_setContentType(AAudioStreamBuilder* b, aaudio_content_type_t v) { b->setContentType(v); }
inline void AAudioStreamBuilder_setInputPreset(AAudioStreamBuilder* b, aaudio_input_preset_t v) { b->setInputPreset(v); }
inline void AAudioStreamBuilder_setDataCallback(AAudioStreamBuilder* b, DataFn fn, void* ctx) {
    b->data = fn;
    b->dataContext = ctx;
}
inline void AAudioStreamBuilder_setErrorCallback(AAudioStreamBuilder* b, ErrorFn fn, void* ctx) {
    b->error = fn;
    b->errorContext = ctx;
}
inline aaudio_result_t AAudioStreamBuilder_openStream(AAudioStreamBuilder* b, AAudioStream** out) {
    *out = nullptr;
    if (!b->data) return oboe::Result::ErrorNull;
    auto s = std::make_unique<AAudioStream>(*b);
    b->setDataCallback(s.get())->setErrorCallback(s.get());
    auto result = b->openStream(s->stream);
    if (result == AAUDIO_OK) *out = s.release();
    return result;
}
inline void AAudioStream_close(AAudioStream* s) {
    s->stream->close();
    delete s;
}
inline auto AAudioStream_requestStart(AAudioStream* s) { return s->stream->requestStart(); }
inline auto AAudioStream_requestStop(AAudioStream* s) { return s->stream->requestStop(); }
inline auto AAudioStream_getFormat(AAudioStream* s) { return s->stream->getFormat(); }
inline auto AAudioStream_getDirection(AAudioStream* s) { return s->stream->getDirection(); }
inline auto AAudioStream_getSampleRate(AAudioStream* s) { return s->stream->getSampleRate(); }
inline auto AAudioStream_getChannelCount(AAudioStream* s) { return s->stream->getChannelCount(); }
inline auto AAudioStream_getFramesPerBurst(AAudioStream* s) { return s->stream->getFramesPerBurst(); }
inline auto AAudioStream_getBufferSizeInFrames(AAudioStream* s) { return s->stream->getBufferSizeInFrames(); }
inline auto AAudioStream_getBufferCapacityInFrames(AAudioStream* s) { return s->stream->getBufferCapacityInFrames(); }
inline void AAudioStream_setBufferSizeInFrames(AAudioStream* s, int32_t size) { s->stream->setBufferSizeInFrames(size); }
inline int32_t AAudioStream_getXRunCount(AAudioStream* s) {
    auto count = s->stream->getXRunCount();
    return count ? count.value() : 0;
}
inline auto AAudio_convertResultToText(aaudio_result_t result) { return oboe::convertToText(result); }
