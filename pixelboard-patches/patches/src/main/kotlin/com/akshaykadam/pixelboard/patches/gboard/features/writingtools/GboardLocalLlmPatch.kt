package com.akshaykadam.pixelboard.patches.gboard.features.writingtools

import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.akshaykadam.pixelboard.patches.gboard.shared.childElements
import com.akshaykadam.pixelboard.patches.gboard.shared.ensureManifestUsesPermission
import com.akshaykadam.pixelboard.patches.gboard.shared.gboardPatchesExtensionCarrierPatch
import com.akshaykadam.pixelboard.patches.gboard.shared.runtimeabi.RuntimeAbiCatalog
import com.akshaykadam.pixelboard.patches.gboard.shared.runtimeabi.RuntimeCallEmitter
import com.akshaykadam.pixelboard.patches.gboard.shared.runtimeabi.RuntimeCallId
import com.akshaykadam.pixelboard.patches.gboard.shared.setManifestAndroidAttribute
import com.akshaykadam.pixelboard.patches.shared.Constants.COMPATIBILITY_GBOARD
import com.akshaykadam.pixelboard.patches.gboard.shared.isMethodReference
import com.akshaykadam.pixelboard.patches.gboard.shared.setAndroidAttribute
import com.akshaykadam.pixelboard.patches.shared.ExternalLabel
import com.akshaykadam.pixelboard.patches.shared.MutableMethod
import com.akshaykadam.pixelboard.patches.shared.addInstructionsWithLabels
import com.akshaykadam.pixelboard.patches.shared.bytecodePatch
import com.akshaykadam.pixelboard.patches.shared.resourcePatch

private val LOCAL_LLM_NATIVE_LIBS = listOf(
    "libggml-base.so",
    "libggml-cpu-android_armv8.0_1.so",
    "libggml-cpu-android_armv8.2_1.so",
    "libggml-cpu-android_armv8.2_2.so",
    "libggml-cpu-android_armv8.6_1.so",
    "libggml-cpu-android_armv9.0_1.so",
    "libggml-cpu-android_armv9.2_1.so",
    "libggml-cpu-android_armv9.2_2.so",
    "libggml.so",
    "libjllama.so",
    "libllama.so",
    "libmtmd.so",
)

/**
 * Routes Gboard's stock GenAI gRPC client (Proofread and Rephrase/tone
 * requests) to the local OpenAI-compatible server configured in PixelBoard
 * settings, keeping the original Gboard Writing Tools UI. The generic
 * prompt-template entry point (osq.c) is intentionally left untouched because
 * it returns a String prompt template, not a generation result.
 */
internal val gboardLocalLlmBytecodePatch = bytecodePatch(
    description = "Route AI Writing Tools Proofread/Rephrase requests to an in-process llama.cpp GGUF model.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)

    execute {
        val targetClass = mutableClassDefByOrNull { classDef ->
            val methods = classDef.methods
            methods.any { it.isProofreadRequest() && it.implementation != null } &&
                methods.any { it.isStylizeRequest() && it.implementation != null } &&
                methods.any { it.isGenericRequest() && it.implementation != null } &&
                classDef.fields.any { it.name == "b" && it.type == "Lqhz;" } &&
                methods.any { method ->
                    method.name == "k" && method.returnType == "Lwyz;" &&
                        method.parameterTypes.size == 4 && method.implementation != null
                }
        }
        if (targetClass == null) {
            return@execute
        }

        val proofread = targetClass.methods.firstOrNull {
            it.isProofreadRequest() && it.implementation != null
        }
            ?: return@execute
        val stylize = targetClass.methods.firstOrNull {
            it.isStylizeRequest() && it.implementation != null
        }
            ?: return@execute
        proofread.prependLocalHook(
            contextRegister = "p1 .. p1",
            helperCall = RuntimeCallId.LOCAL_LLM_RUNTIME_PROOFREAD,
            helperRegisters = "p1 .. p8",
        )
        stylize.prependLocalHook(
            contextRegister = "p5 .. p5",
            helperCall = RuntimeCallId.LOCAL_LLM_RUNTIME_STYLIZE,
            helperRegisters = "p1 .. p7",
        )
    }
}

private fun MethodReference.isProofreadRequest(): Boolean =
    name == "e" &&
        returnType == "Lycd;" &&
        parameterTypes.size == 8 &&
        parameterTypes[0].toString() == "Landroid/content/Context;" &&
        parameterTypes[1].toString() == "Ljava/lang/String;" &&
        parameterTypes[2].toString() == "Ljava/lang/String;" &&
        parameterTypes[3].toString() == "Landroid/view/inputmethod/EditorInfo;"

private fun MethodReference.isStylizeRequest(): Boolean =
    name == "f" &&
        returnType == "Lycd;" &&
        parameterTypes.size == 7 &&
        parameterTypes[0].toString() == "Ljava/lang/String;" &&
        parameterTypes[2].toString() == "Landroid/view/inputmethod/EditorInfo;" &&
        parameterTypes[4].toString() == "Landroid/content/Context;"

private fun MethodReference.isGenericRequest(): Boolean =
    name == "c" &&
        returnType == "Lycd;" &&
        parameterTypes.size == 4 &&
        parameterTypes[0].toString() == "Landroid/content/Context;" &&
        parameterTypes[2].toString() == "Landroid/view/inputmethod/EditorInfo;"

private fun MutableMethod.prependLocalHook(
    contextRegister: String,
    helperCall: RuntimeCallId,
    helperRegisters: String,
) {
    val implementation = implementation ?: return
    val firstInstruction = implementation.instructions.firstOrNull() ?: return
    val existing = implementation.instructions.any { instruction ->
        instruction.isMethodReference(
            RuntimeAbiCatalog.abi(RuntimeCallId.LOCAL_LLM_RUNTIME_IS_ENABLED).reference
        )
    }
    if (existing) {
        return
    }
    addInstructionsWithLabels(
        0,
        """
            ${RuntimeCallEmitter.invoke(RuntimeCallId.LOCAL_LLM_RUNTIME_IS_ENABLED, contextRegister)}
            move-result v0
            if-eqz v0, :pixel_local_llm_stock
            ${RuntimeCallEmitter.invoke(helperCall, helperRegisters)}
            move-result-object v0
            check-cast v0, Lycd;
            return-object v0
        """.trimIndent(),
        ExternalLabel("pixel_local_llm_stock", firstInstruction),
    )
}

/**
 * Bundles the llama.cpp arm64 native libraries into the APK and configures the
 * manifest so they are extracted at install time. Cleartext traffic stays
 * enabled for the optional HTTP fallback. INTERNET permission is already
 * present in Gboard, but ensure it is kept for other base versions.
 */
internal val gboardLocalLlmManifestPatch = resourcePatch(
    description = "Bundle on-device llama.cpp native libraries for the local LLM Writing Tools bridge.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)

    execute {
        val classLoader = object {}.javaClass.classLoader
        for (name in LOCAL_LLM_NATIVE_LIBS) {
            val target = get("lib/arm64-v8a/$name", false)
            target.parentFile?.mkdirs()
            val stream = classLoader.getResourceAsStream("pixel_local_llm/arm64-v8a/$name")
                ?: error("Missing bundled native library: $name")
            stream.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    finalize {
        document("AndroidManifest.xml").use { document ->
            val manifest = document.documentElement
            val application = manifest.childElements("application").firstOrNull() ?: return@use
            application.setAndroidAttribute("usesCleartextTraffic", "true")
            application.setAndroidAttribute("extractNativeLibs", "true")
            ensureManifestUsesPermission(document, manifest, "android.permission.INTERNET")
        }
    }
}
