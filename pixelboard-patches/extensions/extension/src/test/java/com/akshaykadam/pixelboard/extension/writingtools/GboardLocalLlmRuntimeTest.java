package com.akshaykadam.pixelboard.extension.writingtools;

import org.junit.Assert;
import org.junit.Test;

import java.util.Locale;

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

    @Test
    public void detectLanguageReturnsFrenchForFrenchPhrases() {
        Assert.assertEquals("fr",
                GboardLocalLlmRuntime.detectLanguage("sqlut comlent ca va", "en"));
        Assert.assertEquals("fr",
                GboardLocalLlmRuntime.detectLanguage("Bonjour je voudrais un cafe", "en"));
        Assert.assertEquals("fr",
                GboardLocalLlmRuntime.detectLanguage("Les enfant joue dans le jardin", "en"));
        Assert.assertEquals("fr",
                GboardLocalLlmRuntime.detectLanguage("Je c est pas si sa va marcher.", "en"));
        Assert.assertEquals("fr",
                GboardLocalLlmRuntime.detectLanguage("j'ai c'est qu'il aujourd'hui", "en"));
        Assert.assertTrue(GboardLocalLlmRuntime.isLikelyFrench(
                "Bonjour je voudrais un cafe", "en"));
        Assert.assertEquals("fr", GboardLocalLlmRuntime.detectLanguage("Bonjour", "en"));
        Assert.assertEquals("fr", GboardLocalLlmRuntime.detectLanguage("Très bien", "en"));
    }

    @Test
    public void detectLanguageReturnsEnglishForEnglishPhrases() {
        Assert.assertEquals("en",
                GboardLocalLlmRuntime.detectLanguage("Hello, how are you today?", "fr"));
        Assert.assertEquals("en",
                GboardLocalLlmRuntime.detectLanguage(
                        "The weather is nice and I am happy.", "fr"));
        Assert.assertEquals("en",
                GboardLocalLlmRuntime.detectLanguage("it's don't I'm", "fr"));
        Assert.assertFalse(GboardLocalLlmRuntime.isLikelyFrench(
                "Hello, how are you today?", "fr"));
        Assert.assertEquals("en", GboardLocalLlmRuntime.detectLanguage("Hello", "fr"));
    }

    @Test
    public void detectLanguageFallsBackToLocaleWhenAmbiguous() {
        Assert.assertEquals("fr", GboardLocalLlmRuntime.detectLanguage("ok", "fr"));
        Assert.assertEquals("en", GboardLocalLlmRuntime.detectLanguage("ok", "en"));
        Assert.assertEquals("fr", GboardLocalLlmRuntime.detectLanguage("", "fr"));
        Assert.assertEquals("en", GboardLocalLlmRuntime.detectLanguage(null, "en"));
        Assert.assertEquals("fr", GboardLocalLlmRuntime.detectLanguage("   ", "fr"));
        Assert.assertEquals("fr", GboardLocalLlmRuntime.detectLanguage("ok", "fr-CA"));
        Assert.assertEquals("en", GboardLocalLlmRuntime.detectLanguage("ok", null));
        Assert.assertTrue(GboardLocalLlmRuntime.isLikelyFrench("ok", "fr"));
        Assert.assertFalse(GboardLocalLlmRuntime.isLikelyFrench("ok", "en"));
        // Ambiguous words shared by both languages must not decide on their own.
        Assert.assertEquals("fr", GboardLocalLlmRuntime.detectLanguage("on a comment", "fr"));
        Assert.assertEquals("en", GboardLocalLlmRuntime.detectLanguage("on a comment", "en"));
    }

    @Test
    public void detectLanguageWithoutLocaleUsesDefaultLocaleForAmbiguousInput() {
        String expected = "fr".equals(Locale.getDefault().getLanguage()) ? "fr" : "en";
        Assert.assertEquals(expected, GboardLocalLlmRuntime.detectLanguage("ok"));
        Assert.assertEquals("fr", GboardLocalLlmRuntime.detectLanguage("Bonjour"));
        Assert.assertEquals("en", GboardLocalLlmRuntime.detectLanguage("Hello"));
        Assert.assertTrue(GboardLocalLlmRuntime.isLikelyFrench("Bonjour"));
        Assert.assertFalse(GboardLocalLlmRuntime.isLikelyFrench("Hello"));
    }
}
