package dev.ffmpegkit.llama;

/**
 * Minimal Java binding for the llama.cpp JNI entry points shipped in
 * libllama_jni.so. Kept as plain Java so the extension does not need the
 * Kotlin coroutine wrapper or its transitive dependencies.
 */
public final class LlamaJNI {
    public static final LlamaJNI INSTANCE = new LlamaJNI();

    private LlamaJNI() {
    }

    public native long nativeLoadModel(String modelPath, int contextSize, int threads,
            int gpuLayers);

    public native String nativeComplete(long handle, String prompt, String systemPrompt,
            int maxTokens, float temperature, float topP, int topK, int seed);

    public native float[] nativeEmbed(long handle, String text);

    public native void nativeReleaseModel(long handle);

    public native String nativeGetSystemInfo();

    static {
        loadQuietly("ggml-base");
        loadQuietly("ggml-cpu");
        loadQuietly("ggml");
        loadQuietly("llama");
        System.loadLibrary("llama_jni");
    }

    private static void loadQuietly(String name) {
        try {
            System.loadLibrary(name);
        } catch (Throwable ignored) {
            // The linker will resolve the dependency when llama_jni is loaded.
        }
    }
}
