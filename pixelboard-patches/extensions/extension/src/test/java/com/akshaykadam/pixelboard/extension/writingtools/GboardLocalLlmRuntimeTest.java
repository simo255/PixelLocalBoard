package com.akshaykadam.pixelboard.extension.writingtools;

import org.junit.Assert;
import org.junit.Test;

public final class GboardLocalLlmRuntimeTest {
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
