cmake_minimum_required(VERSION 3.22.1)

project("moonshine-jni")

set(CMAKE_CXX_STANDARD 20)

# Path to ONNX Runtime
set(ONNXRUNTIME_LIB_PATH "/home/wwhite/git-repos/yap/moonshine/core/third-party/onnxruntime/lib/android/arm64/libonnxruntime.so")

add_library(moonshine-jni SHARED
    moonshine-jni.cpp
    moonshine-c-api.cpp
    cosine-distance.cpp
    moonshine-model.cpp
    moonshine-streaming-model.cpp
    voice-activity-detector.cpp
    silero-vad.cpp
    resampler.cpp
    transcriber.cpp
    online-clusterer.cpp
    intent-recognizer.cpp
    gemma-embedding-model.cpp
    speaker-embedding-model.cpp
    speaker-embedding-model-data.cpp
    # Add utility files
    moonshine-utils/string-utils.cpp
    moonshine-utils/debug-utils.cpp
    ort-utils/ort-utils.cpp
    ort-utils/moonshine-ort-allocator.cpp
    ort-utils/moonshine-tensor-view.cpp
    ort-utils/moonshine-tensor.cpp
    bin-tokenizer/bin-tokenizer.cpp
)

target_include_directories(moonshine-jni PRIVATE
    .
    ./moonshine-utils
    ./ort-utils
    ./bin-tokenizer
    ./third-party/onnxruntime/include
    ./third-party/utf-8/
)

target_link_libraries(moonshine-jni
    ${ONNXRUNTIME_LIB_PATH}
    android
    log
)
