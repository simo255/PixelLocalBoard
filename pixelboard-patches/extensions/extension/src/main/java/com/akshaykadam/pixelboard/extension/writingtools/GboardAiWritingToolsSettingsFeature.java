/**
 * PixelBoard - Gboard Enhancement Mod
 *
 * Maintained and customized by Akshay Kadam (@Akshayykadam)
 * Repository: https://github.com/Akshayykadam/PixelBoard
 * Licensed under the GNU General Public License v3.0 (GPLv3)
 */
package com.akshaykadam.pixelboard.extension.writingtools;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.akshaykadam.pixelboard.extension.R;
import com.akshaykadam.pixelboard.extension.settings.GboardPatchesFeatureAvailability;
import com.akshaykadam.pixelboard.extension.settings.GboardPatchesSettingsContract;
import com.akshaykadam.pixelboard.extension.settings.GboardSettingsText;

public final class GboardAiWritingToolsSettingsFeature
        implements GboardPatchesSettingsContract.Feature {
    private static final String TAG = "GboardPatches";
    private static final String[] BACKEND_TYPES = {
            GboardAiWritingToolsSettings.BACKEND_GBOARD_SERVER,
            GboardAiWritingToolsSettings.BACKEND_PRIVATE_INFERENCE_AICORE,
            GboardAiWritingToolsSettings.BACKEND_PRIVATE_INFERENCE_ASTREA
    };
    private final String headerBadge;
    private final String entryTitle;
    private final String entrySummary;
    private final String headerSummary;
    private final String errorTitle;
    private final String errorSummary;
    private final String enabledTitle;
    private final String enabledSummary;
    private final String allKeyboardsTitle;
    private final String allKeyboardsSummary;
    private final String sectionBehavior;
    private final String sectionLocalLlm;
    private final String localLlmEnabledTitle;
    private final String localLlmEnabledSummary;
    private final String localLlmEndpointTitle;
    private final String localLlmEndpointAutoSummary;
    private final String localLlmEndpointDialogTitle;
    private final String localLlmEndpointHint;
    private final String localLlmModelTitle;
    private final String localLlmModelAutoSummary;
    private final String localLlmModelDialogTitle;
    private final String localLlmModelHint;
    private final String localLlmApiKeyTitle;
    private final String localLlmApiKeyUnsetSummary;
    private final String localLlmApiKeySetSummary;
    private final String localLlmApiKeyDialogTitle;
    private final String localLlmApiKeyHint;
    private final String localLlmTestTitle;
    private final String localLlmTestSummary;
    private final String localLlmTestTesting;
    private final String localLlmInvalidUrl;

    public GboardAiWritingToolsSettingsFeature(Context context) {
        headerBadge = GboardSettingsText.get(context, R.string.gboard_patches_header_badge);
        entryTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_title);
        entrySummary = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_summary);
        headerSummary = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_header_summary);
        errorTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_error_title);
        errorSummary = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_error_summary);
        enabledTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_enabled_title);
        enabledSummary = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_enabled_summary);
        allKeyboardsTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_all_keyboards_title);
        allKeyboardsSummary = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_all_keyboards_summary);
        sectionBehavior = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_section_behavior);
        sectionLocalLlm = GboardSettingsText.get(context,
                R.string.gboard_patches_ai_writing_tools_section_local_llm);
        localLlmEnabledTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_enabled_title);
        localLlmEnabledSummary = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_enabled_summary);
        localLlmEndpointTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_endpoint_title);
        localLlmEndpointAutoSummary = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_endpoint_summary_auto);
        localLlmEndpointDialogTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_endpoint_dialog_title);
        localLlmEndpointHint = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_endpoint_hint);
        localLlmModelTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_model_title);
        localLlmModelAutoSummary = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_model_summary_auto);
        localLlmModelDialogTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_model_dialog_title);
        localLlmModelHint = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_model_hint);
        localLlmApiKeyTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_api_key_title);
        localLlmApiKeyUnsetSummary = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_api_key_summary_unset);
        localLlmApiKeySetSummary = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_api_key_summary_set);
        localLlmApiKeyDialogTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_api_key_dialog_title);
        localLlmApiKeyHint = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_api_key_hint);
        localLlmTestTitle = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_test_title);
        localLlmTestSummary = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_test_summary);
        localLlmTestTesting = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_test_testing);
        localLlmInvalidUrl = GboardSettingsText.get(context,
                R.string.gboard_patches_local_llm_invalid_url);
    }

    @Override
    public String getEntryTitle() {
        return entryTitle;
    }

    @Override
    public String getEntrySummary() {
        return entrySummary;
    }

    @Override
    public boolean isAvailable(Context context) {
        return GboardPatchesFeatureAvailability.hasFeature(
                context,
                GboardPatchesFeatureAvailability.FEATURE_AI_WRITING_TOOLS);
    }

    @Override
    public GboardPatchesSettingsContract.Screen buildScreen(
            GboardPatchesSettingsContract.FeatureHost host) {
        try {
            if (host == null || host.getContext() == null) {
                return buildErrorScreen();
            }

            SharedPreferences preferences =
                    GboardAiWritingToolsSettings.preferences(host.getContext());
            GboardAiWritingToolsSettings.ensureDefaults(preferences);

            boolean enabled = GboardAiWritingToolsSettings.readEnabled(preferences);
            boolean allKeyboardsEnabled =
                    GboardAiWritingToolsSettings.readAllKeyboardsEnabled(preferences);

            List<GboardPatchesSettingsContract.Row> behaviorRows =
                    new ArrayList<GboardPatchesSettingsContract.Row>();
            behaviorRows.add(new GboardPatchesSettingsContract.ToggleRow(
                    enabledTitle,
                    enabledSummary,
                    true,
                    enabled,
                    value -> GboardAiWritingToolsSettings.writeEnabled(preferences, value)));
            behaviorRows.add(new GboardPatchesSettingsContract.ToggleRow(
                    allKeyboardsTitle,
                    allKeyboardsSummary,
                    enabled,
                    allKeyboardsEnabled,
                    value -> GboardAiWritingToolsSettings.writeAllKeyboardsEnabled(
                            preferences,
                            value)));
            if (GboardAiWritingToolsDeviceSupport.isSupportedDevice()) {
                behaviorRows.add(buildBackendRow(host, preferences, enabled));
            }
            List<GboardPatchesSettingsContract.Row> localLlmRows =
                    buildLocalLlmRows(host, preferences, enabled);

            return new GboardPatchesSettingsContract.Screen(
                    entryTitle,
                    headerBadge,
                    entryTitle,
                    headerSummary,
                    Collections.emptyList(),
                    Arrays.asList(
                            new GboardPatchesSettingsContract.Section(
                                    sectionBehavior,
                                    behaviorRows),
                            new GboardPatchesSettingsContract.Section(
                                    sectionLocalLlm,
                                    localLlmRows)),
                    GboardPatchesSettingsContract.RefreshPolicy.none(),
                    GboardPatchesSettingsContract.PanelStyle.FLAT);
        } catch (Throwable throwable) {
            Log.w(TAG, "Failed to render AI Writing Tools settings screen", throwable);
            return buildErrorScreen();
        }
    }

    private List<GboardPatchesSettingsContract.Row> buildLocalLlmRows(
            GboardPatchesSettingsContract.FeatureHost host, SharedPreferences preferences,
            boolean enabled) {
        final Context context = host.getContext();
        List<GboardPatchesSettingsContract.Row> rows =
                new ArrayList<GboardPatchesSettingsContract.Row>();
        boolean localEnabled = GboardLocalLlmRuntime.isEnabled(preferences);
        rows.add(new GboardPatchesSettingsContract.ToggleRow(
                localLlmEnabledTitle,
                localLlmEnabledSummary,
                enabled,
                localEnabled,
                value -> GboardLocalLlmRuntime.setEnabled(context, value)));

        final String endpoint = GboardLocalLlmRuntime.readEndpoint(preferences);
        rows.add(new GboardPatchesSettingsContract.CommandRow(
                localLlmEndpointTitle,
                endpoint.isEmpty() ? localLlmEndpointAutoSummary : endpoint,
                enabled,
                () -> GboardPatchesSettingsContract.showTextInputDialog(
                        host,
                        localLlmEndpointDialogTitle,
                        localLlmEndpointHint,
                        endpoint,
                        value -> {
                            String trimmed = value == null ? "" : value.trim();
                            if (!trimmed.isEmpty()) {
                                validateEndpoint(trimmed);
                            }
                            GboardLocalLlmRuntime.setEndpoint(context, trimmed);
                        })));

        final String model = GboardLocalLlmRuntime.readModel(preferences);
        rows.add(new GboardPatchesSettingsContract.CommandRow(
                localLlmModelTitle,
                model.isEmpty() ? localLlmModelAutoSummary : model,
                enabled,
                () -> GboardPatchesSettingsContract.showTextInputDialog(
                        host,
                        localLlmModelDialogTitle,
                        localLlmModelHint,
                        model,
                        value -> GboardLocalLlmRuntime.setModel(context, value))));

        final String apiKey = GboardLocalLlmRuntime.readApiKey(preferences);
        rows.add(new GboardPatchesSettingsContract.CommandRow(
                localLlmApiKeyTitle,
                apiKey.isEmpty() ? localLlmApiKeyUnsetSummary : localLlmApiKeySetSummary,
                enabled,
                () -> GboardPatchesSettingsContract.showTextInputDialog(
                        host,
                        localLlmApiKeyDialogTitle,
                        localLlmApiKeyHint,
                        apiKey,
                        value -> GboardLocalLlmRuntime.setApiKey(context, value))));

        rows.add(new GboardPatchesSettingsContract.CommandRow(
                localLlmTestTitle,
                localLlmTestSummary,
                enabled,
                () -> runConnectionTest(host)));
        return rows;
    }

    private void validateEndpoint(String rawEndpoint) {
        String normalized = GboardLocalLlmRuntime.normalizeChatUrl(rawEndpoint);
        try {
            URL url = new URL(normalized);
            if (url.getHost() == null || url.getHost().isEmpty()) {
                throw new IllegalArgumentException(localLlmInvalidUrl);
            }
        } catch (MalformedURLException exception) {
            throw new IllegalArgumentException(localLlmInvalidUrl);
        }
    }

    private void runConnectionTest(GboardPatchesSettingsContract.FeatureHost host) {
        final Context context = host.getContext();
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        GboardPatchesSettingsContract.showMessage(host, localLlmTestTesting);
        Thread thread = new Thread(() -> {
            final String result = GboardLocalLlmRuntime.testConnection(context);
            mainHandler.post(() -> GboardPatchesSettingsContract.showMessage(host, result));
        }, "PixelBoardLocalLlmConnectionTest");
        thread.setDaemon(true);
        thread.start();
    }

    private GboardPatchesSettingsContract.SelectorRow buildBackendRow(
            GboardPatchesSettingsContract.FeatureHost host, SharedPreferences preferences,
            boolean enabled) {
        Context context = host.getContext();
        String[] labels = {
                GboardSettingsText.get(context, R.string.gboard_patches_writing_backend_cloud),
                GboardSettingsText.get(context, R.string.gboard_patches_writing_backend_aicore),
                GboardSettingsText.get(context, R.string.gboard_patches_writing_backend_astrea)
        };
        String current = GboardAiWritingToolsSettings.readBackendType(preferences);
        String currentLabel = labels[java.util.Arrays.asList(BACKEND_TYPES).indexOf(current)];
        return new GboardPatchesSettingsContract.SelectorRow(
                GboardSettingsText.get(context, R.string.gboard_patches_ai_writing_tools_backend_type_title),
                GboardSettingsText.get(context, R.string.gboard_patches_ai_writing_tools_backend_type_summary),
                currentLabel,
                enabled,
                () -> GboardPatchesSettingsContract.showChoiceDialog(host,
                        GboardSettingsText.get(context,
                                R.string.gboard_patches_ai_writing_tools_backend_type_dialog_title),
                        labels, BACKEND_TYPES.clone(), current, null, null,
                        value -> {
                            if (GboardAiWritingToolsSettings.writeBackendType(preferences, value)) {
                                GboardPatchesSettingsContract.refresh(host);
                            }
                        }));
    }

    private GboardPatchesSettingsContract.Screen buildErrorScreen() {
        List<GboardPatchesSettingsContract.StatusBlock> statusBlocks =
                new ArrayList<GboardPatchesSettingsContract.StatusBlock>();
        statusBlocks.add(new GboardPatchesSettingsContract.StatusBlock(
                errorTitle,
                errorSummary,
                GboardPatchesSettingsContract.StatusTone.WARNING));
        return new GboardPatchesSettingsContract.Screen(
                entryTitle,
                headerBadge,
                entryTitle,
                headerSummary,
                statusBlocks,
                Collections.emptyList());
    }
}
