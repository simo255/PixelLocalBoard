package com.akshaykadam.pixelboard.extension.writingtools;

import org.junit.Assert;
import org.junit.Test;

public final class GboardLocalLlmRuntimeTest {
    @Test
    public void downloadConstantsPointToExpectedGgufModels() {
        Assert.assertEquals("Qwen3.5-0.8B-IQ4_NL.gguf",
                GboardLocalLlmRuntime.QWEN35_MODEL_FILE_NAME);
        Assert.assertTrue(GboardLocalLlmRuntime.QWEN35_MODEL_URL.endsWith(
                GboardLocalLlmRuntime.QWEN35_MODEL_FILE_NAME + "?download=true"));
        Assert.assertEquals("Ternary-Bonsai-2-2B-Q2_0.gguf",
                GboardLocalLlmRuntime.BONSAI_MODEL_FILE_NAME);
        Assert.assertTrue(GboardLocalLlmRuntime.BONSAI_MODEL_URL.endsWith(
                GboardLocalLlmRuntime.BONSAI_MODEL_FILE_NAME + "?download=true"));
    }

    @Test
    public void normalizeChatUrlAcceptsBareHostsAndOpenAiPaths() {
        Assert.assertEquals("", GboardLocalLlmRuntime.normalizeChatUrl(null));
        Assert.assertEquals("", GboardLocalLlmRuntime.normalizeChatUrl("   "));
        Assert.assertEquals(
                "http://127.0.0.1:11434/v1/chat/completions",
                GboardLocalLlmRuntime.normalizeChatUrl("127.0.0.1:11434"));
        Assert.assertEquals(
                "http://127.0.0.1:8080/v1/chat/completions",
                GboardLocalLlmRuntime.normalizeChatUrl("http://127.0.0.1:8080/v1/"));
        Assert.assertEquals(
                "http://127.0.0.1:8080/v1/chat/completions",
                GboardLocalLlmRuntime.normalizeChatUrl(
                        "http://127.0.0.1:8080/v1/chat/completions"));
        Assert.assertEquals(
                "https://example.test/custom/v1/chat/completions",
                GboardLocalLlmRuntime.normalizeChatUrl("https://example.test/custom/v1/"));
    }
}
