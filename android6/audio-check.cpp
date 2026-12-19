// Device smoke test: play silence only. No microphone, account or network.
#include <aaudio/AAudio.h>
#include <atomic>
#include <chrono>
#include <thread>
#include <cstring>
#include <cstdio>

static auto silence(AAudioStream* stream, void* context, void* buffer, int32_t frames)
{
    auto bytes = AAudioStream_getFormat(stream) == AAUDIO_FORMAT_PCM_FLOAT ? sizeof(float) : sizeof(int16_t);
    std::memset(buffer, 0, bytes * frames * AAudioStream_getChannelCount(stream));
    ++*static_cast<std::atomic<int>*>(context);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

int main()
{
    AAudioStreamBuilder* builder;
    AAudio_createStreamBuilder(&builder);
    AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_FLOAT);
    AAudioStreamBuilder_setUsage(builder, AAUDIO_USAGE_VOICE_COMMUNICATION);
    AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    std::atomic<int> callbacks {0};
    AAudioStream* stream;
    AAudioStreamBuilder_setDataCallback(builder, silence, &callbacks);
    auto result = AAudioStreamBuilder_openStream(builder, &stream);
    AAudioStreamBuilder_delete(builder);
    if (result != AAUDIO_OK) {
        std::fprintf(stderr, "Open: %s\n", AAudio_convertResultToText(result));
        return 1;
    }
    result = AAudioStream_requestStart(stream);
    std::this_thread::sleep_for(std::chrono::milliseconds(600));
    AAudioStream_requestStop(stream);
    AAudioStream_close(stream);
    std::printf("Start: %s, callbacks: %d\n", AAudio_convertResultToText(result), callbacks.load());
    return result == AAUDIO_OK && callbacks > 0 ? 0 : 2;
}
