# Yap: Professional Streaming Voice IME

Yap is a high-performance, minimalist Voice Input Method Editor (IME) for Android, purpose-built for the Pixel 10 (Tensor G5) and the Android 16 aesthetic. It utilizes the Moonshine Streaming V2 engine to provide near-instant, hardware-accelerated speech-to-text.

## ✨ Key Features

*   **Moonshine Streaming V2 Core**: Full implementation of the Moonshine spec, including Chunked Context Encoding.
*   **Android 16 Minimalist UI**: A sleek, floating "pill" interface built with Jetpack Compose and Material You (Dynamic Color) support.
*   **Hardware Accelerated**: Strictly configured for **NNAPI (FP16)** hardware execution. It runs exclusively on the TPU/GPU for maximum battery efficiency.
*   **Stable Prefix Engine**: A custom stability heuristic that eliminates the "jumping text" effect. It ensures only high-confidence words are committed to the document, while tentative hypotheses are shown in the composing region.
*   **500ms High-Accuracy Lookahead**: Tuned with a 500ms "Right Context" window, allowing the model to hear the beginning of the next word before finalizing the current one.
*   **Speculative Decoding**: Loops back previous hypotheses to accelerate convergence and reduce self-correction latency.
*   **Contextual Prompting**: Automatically reads the text before the cursor to prime the model with semantic context from your conversation.
*   **Inter-app Callability**: Registered as a standard `voice` subtype, making it callable from Gboard, FUTO, and other major keyboards.

## 🛠 Tech Stack

*   **Language**: Kotlin (IME/UI) & C++20 (Inference Engine)
*   **UI Framework**: Jetpack Compose with Material 3
*   **Inference**: ONNX Runtime with NNAPI Execution Provider
*   **Build System**: Gradle 8.13+ with CMake 3.22.1

## 📜 License Compliance

This project is built using components from the following open-source projects:

1.  **[Moonshine](https://github.com/moonshine-ai/moonshine)**: MIT Licensed. Used for the core ASR engine and JNI layer.
2.  **[Android Transcribe App](https://github.com/notune/android_transcribe_app)**: MIT Licensed. Referenced for sliding-window transcription patterns.
3.  **[FlorisBoard](https://github.com/florisboard/florisboard)**: Apache License 2.0. Referenced for IME lifecycle and subtype management.

This project is licensed under the **MIT License**. (Note: Components derived from FlorisBoard are used under the terms of the Apache License 2.0).

## 🚀 Building

1.  Place your Moonshine **Small Streaming (Arch 4)** models in:
    `app/src/main/assets/moonshine/small/`
2.  Build the debug APK:
    ```bash
    ./gradlew assembleDebug
    ```
3.  Install via ADB:
    ```bash
    adb install -r app/build/outputs/apk/debug/app-debug.apk
    ```
