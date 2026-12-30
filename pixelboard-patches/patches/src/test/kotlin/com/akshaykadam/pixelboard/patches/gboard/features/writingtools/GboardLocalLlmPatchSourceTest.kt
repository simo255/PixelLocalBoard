package com.akshaykadam.pixelboard.patches.gboard.features.writingtools

import com.akshaykadam.pixelboard.patches.gboard.shared.runtimeabi.RuntimeCallId
import java.nio.file.Files
import java.nio.file.Path
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GboardLocalLlmPatchSourceTest {
    @Test
    fun `local llm patch hooks proofread and stylize through the runtime ABI`() {
        val source = Files.readString(
            repositoryRoot().resolve(
                "patches/src/main/kotlin/com/akshaykadam/pixelboard/patches/gboard/" +
                    "features/writingtools/GboardLocalLlmPatch.kt",
            ),
        )

        assertTrue(source.contains(RuntimeCallId.LOCAL_LLM_RUNTIME_PROOFREAD.name))
        assertTrue(source.contains(RuntimeCallId.LOCAL_LLM_RUNTIME_STYLIZE.name))
        assertTrue(source.contains(RuntimeCallId.LOCAL_LLM_RUNTIME_IS_ENABLED.name))
        assertTrue(source.contains("isProofreadRequest"))
        assertTrue(source.contains("isStylizeRequest"))
        assertTrue(source.contains("methods.any { it.isGenericRequest() && it.implementation != null }"))
        assertFalse(source.contains("generic.prependLocalHook"))
        assertFalse(source.contains("GENERATE_HELPER"))
        assertTrue(source.contains("setAndroidAttribute(\"usesCleartextTraffic\", \"true\")"))
        assertTrue(source.contains("setAndroidAttribute(\"extractNativeLibs\", \"true\")"))
        assertTrue(source.contains("libjllama.so"))
        assertTrue(source.contains("libggml-cpu-android_armv8.0_1.so"))
    }

    private fun repositoryRoot(): Path {
        val workingDirectory = Path.of("").toAbsolutePath().normalize()
        return generateSequence(workingDirectory) { it.parent }
            .firstOrNull { Files.isRegularFile(it.resolve("settings.gradle.kts")) }
            ?: error("Could not locate repository root from $workingDirectory")
    }
}
