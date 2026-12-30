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
import com.akshaykadam.pixelboard.patches.shared.ExternalLabel
import com.akshaykadam.pixelboard.patches.shared.MutableMethod
import com.akshaykadam.pixelboard.patches.shared.addInstructionsWithLabels
import com.akshaykadam.pixelboard.patches.shared.bytecodePatch
import com.akshaykadam.pixelboard.patches.shared.resourcePatch

/**
 * Routes Gboard's stock GenAI gRPC client (Proofread and Rephrase/tone
 * requests) to the local OpenAI-compatible server configured in PixelBoard
 * settings, keeping the original Gboard Writing Tools UI. The generic
 * prompt-template entry point (osq.c) is intentionally left untouched because
 * it returns a String prompt template, not a generation result.
 */
internal val gboardLocalLlmBytecodePatch = bytecodePatch(
    description = "Route AI Writing Tools requests to a local OpenAI-compatible LLM server.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)

    execute {
        val targetClass = mutableClassDefByOrNull { classDef ->
            val methods = classDef.methods
            methods.any { it.isProofreadRequest() } &&
                methods.any { it.isStylizeRequest() } &&
                methods.any { it.isGenericRequest() }
        } ?: return@execute

        val proofread = targetClass.methods.firstOrNull { it.isProofreadRequest() }
            ?: return@execute
        val stylize = targetClass.methods.firstOrNull { it.isStylizeRequest() }
            ?: return@execute
        proofread.prependLocalHook(
            contextRegister = "p1",
            helperCall = RuntimeCallId.LOCAL_LLM_RUNTIME_PROOFREAD,
            helperRegisters = "p1 .. p8",
        )
        stylize.prependLocalHook(
            contextRegister = "p5",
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
 * Gboard's manifest sets usesCleartextTraffic=false. Local LLM servers expose
 * plain HTTP on localhost (127.0.0.1), so allow cleartext traffic for the
 * patched app. INTERNET permission is already present in Gboard, but ensure it
 * is kept for other base versions.
 */
internal val gboardLocalLlmManifestPatch = resourcePatch(
    description = "Allow cleartext localhost HTTP for the local LLM Writing Tools bridge.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)

    finalize {
        document("AndroidManifest.xml").use { document ->
            val manifest = document.documentElement
            val application = manifest.childElements("application").firstOrNull() ?: return@use
            application.setManifestAndroidAttribute("usesCleartextTraffic", "true")
            ensureManifestUsesPermission(document, manifest, "android.permission.INTERNET")
        }
    }
}
