package com.akshaykadam.pixelboard.extension.writingtools;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.inputmethod.EditorInfo;

import net.ladenthin.llama.LlamaModel;
import net.ladenthin.llama.Session;
import net.ladenthin.llama.parameters.ModelParameters;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Local LLM bridge for Gboard AI Writing Tools.
 *
 * <p>Intercepts the stock GenAI gRPC client ({@code osq}) and sends Proofread,
 * Rephrase and tone requests to a GGUF model loaded in-process through the
 * bundled llama.cpp native library, instead of Google. An OpenAI-compatible
 * HTTP endpoint is still supported as an optional fallback when configured.
 * The stock Gboard UI is kept untouched: the response is converted back into
 * Gboard's internal {@code wyz<ovx>} result list.</p>
 */
public final class GboardLocalLlmRuntime {
    private static final String TAG = "GboardPatches";
    private static final String LOG_PREFIX = "[pixel-local-llm] ";

    public static final String PREF_ENABLED = "pref_local_llm_enabled";
    public static final String PREF_MODEL_PATH = "pref_local_llm_model_path";
    public static final String PREF_ENDPOINT = "pref_local_llm_endpoint";
    public static final String PREF_MODEL = "pref_local_llm_model";
    public static final String PREF_API_KEY = "pref_local_llm_api_key";

    public static final String DEFAULT_ENDPOINT = "http://127.0.0.1:8080/v1/chat/completions";
    public static final String DEFAULT_MODEL_FILE_NAME = "LFM2.5-350M-Q4_K_M.gguf";
    public static final String DEFAULT_MODEL_URL =
            "https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/resolve/main/"
                    + DEFAULT_MODEL_FILE_NAME + "?download=true";
    public static final String RECOMMENDED_MODEL_FILE_NAME = "gemma-3-1b-it-Q4_K_M.gguf";
    public static final String RECOMMENDED_MODEL_URL =
            "https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/resolve/main/"
                    + RECOMMENDED_MODEL_FILE_NAME + "?download=true";
    public static final String QWEN35_MODEL_FILE_NAME = "Qwen3.5-0.8B-IQ4_NL.gguf";
    public static final String QWEN35_MODEL_URL =
            "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/main/"
                    + QWEN35_MODEL_FILE_NAME + "?download=true";
    public static final String BONSAI_MODEL_FILE_NAME = "Ternary-Bonsai-2-2B-Q2_0.gguf";
    public static final String BONSAI_MODEL_URL =
            "https://huggingface.co/prism-ml/Ternary-Bonsai-2-2B-gguf/resolve/main/"
                    + BONSAI_MODEL_FILE_NAME + "?download=true";

    private static final int DIRECT_CONTEXT_SIZE = 4096;
    private static final int DIRECT_MAX_TOKENS = 768;
    private static final Object ENGINE_LOCK = new Object();
    private static final AtomicBoolean DOWNLOAD_RUNNING = new AtomicBoolean();
    private static LlamaModel engineModel;
    private static String enginePath;

    private static final int[] PROBE_PORTS = {
            8080, 11434, 8081, 8000, 1234, 1337, 5000, 3000, 8001, 11435, 8082, 12345
    };

    private static final int CONNECT_TIMEOUT_MS = 800;
    private static final int READ_TIMEOUT_MS = 120000;
    private static final int PROBE_CONNECT_TIMEOUT_MS = 350;
    private static final int PROBE_READ_TIMEOUT_MS = 600;

    private static final AtomicInteger LOG_COUNT = new AtomicInteger();
    private static final AtomicInteger ERROR_LOG_COUNT = new AtomicInteger();
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(
            new ThreadFactory() {
                @Override
                public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable, "PixelBoardLocalLlm");
                    thread.setDaemon(true);
                    return thread;
                }
            });

    private static volatile String cachedEndpoint;
    private static volatile long cachedEndpointAt;
    private static volatile String cachedModel;
    private static volatile String cachedModelEndpoint;

    private GboardLocalLlmRuntime() {
    }

    // ---------------------------------------------------------------------
    // Settings
    // ---------------------------------------------------------------------

    public static SharedPreferences preferences(Context context) {
        Context applicationContext = context == null ? null : context.getApplicationContext();
        Context lookupContext = applicationContext != null ? applicationContext : context;
        if (lookupContext == null) {
            return null;
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                android.os.UserManager um = (android.os.UserManager) lookupContext
                        .getSystemService(Context.USER_SERVICE);
                if (um != null && !um.isUserUnlocked()) {
                    Context dpsContext = lookupContext.createDeviceProtectedStorageContext();
                    if (dpsContext != null) {
                        return dpsContext.getSharedPreferences(
                                GboardAiWritingToolsSettings.PREF_FILE, Context.MODE_PRIVATE);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return lookupContext.getSharedPreferences(
                GboardAiWritingToolsSettings.PREF_FILE, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context context) {
        return isEnabled(preferences(context));
    }

    public static boolean isEnabled(SharedPreferences preferences) {
        if (preferences == null) {
            return false;
        }
        try {
            return preferences.getBoolean(PREF_ENABLED, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String readEndpoint(SharedPreferences preferences) {
        if (preferences == null) {
            return "";
        }
        try {
            String value = preferences.getString(PREF_ENDPOINT, "");
            return value == null ? "" : value.trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String readModel(SharedPreferences preferences) {
        if (preferences == null) {
            return "";
        }
        try {
            String value = preferences.getString(PREF_MODEL, "");
            return value == null ? "" : value.trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String readApiKey(SharedPreferences preferences) {
        if (preferences == null) {
            return "";
        }
        try {
            String value = preferences.getString(PREF_API_KEY, "");
            return value == null ? "" : value.trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String readModelPath(SharedPreferences preferences) {
        if (preferences == null) {
            return "";
        }
        try {
            String value = preferences.getString(PREF_MODEL_PATH, "");
            return value == null ? "" : value.trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static void setEnabled(Context context, boolean enabled) {
        SharedPreferences preferences = preferences(context);
        if (preferences == null) {
            return;
        }
        try {
            preferences.edit().putBoolean(PREF_ENABLED, enabled).commit();
            clearProbeCache();
        } catch (Throwable ignored) {
        }
    }

    public static void setEndpoint(Context context, String endpoint) {
        SharedPreferences preferences = preferences(context);
        if (preferences == null) {
            return;
        }
        try {
            String value = endpoint == null ? "" : endpoint.trim();
            preferences.edit().putString(PREF_ENDPOINT, value).commit();
            clearProbeCache();
        } catch (Throwable ignored) {
        }
    }

    public static void setModel(Context context, String model) {
        SharedPreferences preferences = preferences(context);
        if (preferences == null) {
            return;
        }
        try {
            String value = model == null ? "" : model.trim();
            preferences.edit().putString(PREF_MODEL, value).commit();
            cachedModel = null;
        } catch (Throwable ignored) {
        }
    }

    public static void setApiKey(Context context, String apiKey) {
        SharedPreferences preferences = preferences(context);
        if (preferences == null) {
            return;
        }
        try {
            String value = apiKey == null ? "" : apiKey.trim();
            preferences.edit().putString(PREF_API_KEY, value).commit();
        } catch (Throwable ignored) {
        }
    }

    public static void setModelPath(Context context, String modelPath) {
        SharedPreferences preferences = preferences(context);
        if (preferences == null) {
            return;
        }
        try {
            String value = modelPath == null ? "" : modelPath.trim();
            preferences.edit().putString(PREF_MODEL_PATH, value).commit();
        } catch (Throwable ignored) {
        }
        synchronized (ENGINE_LOCK) {
            releaseEngineLocked();
        }
    }

    private static void releaseEngineLocked() {
        if (engineModel == null) {
            enginePath = null;
            return;
        }
        try {
            engineModel.close();
        } catch (Throwable throwable) {
            logError("failed to release llama.cpp model", throwable);
        }
        engineModel = null;
        enginePath = null;
    }

    private static LlamaModel loadEngineLocked(Context context) {
        String path = readModelPath(preferences(context));
        if (path.isEmpty()) {
            throw new IllegalStateException("No model file selected");
        }
        if (engineModel != null && path.equals(enginePath)) {
            return engineModel;
        }
        releaseEngineLocked();
        File file = new File(path);
        if (!file.isFile()) {
            throw new IllegalStateException("Model file not found: " + path);
        }
        int threads = Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() / 2));
        ModelParameters parameters = new ModelParameters()
                .setModel(path)
                .setCtxSize(DIRECT_CONTEXT_SIZE)
                .setThreads(threads)
                .setThreadsBatch(threads)
                .setGpuLayers(0)
                .setReasoningBudget(0)
                .enableJinja();
        LlamaModel model = new LlamaModel(parameters);
        engineModel = model;
        enginePath = path;
        log("loaded GGUF model with llama-android 6.0.0: " + file.getName()
                + " threads=" + threads);
        return model;
    }

    private static String generateDirect(Context context, String systemPrompt, String userPrompt,
            float temperature, int maxTokens) throws Exception {
        synchronized (ENGINE_LOCK) {
            LlamaModel model = loadEngineLocked(context);
            int seed = (int) (System.currentTimeMillis() & 0x7fffffffL);
            Session session = new Session(model, 0, systemPrompt, params -> params
                    .withNPredict(maxTokens)
                    .withTemperature(temperature)
                    .withTopP(0.9f)
                    .withTopK(40)
                    .withSeed(seed)
                    .withChatTemplateKwargs(
                            Collections.singletonMap("enable_thinking", "false")));
            try {
                String text = session.send(userPrompt);
                if (text == null || text.trim().isEmpty()) {
                    throw new IllegalStateException("empty llama.cpp result");
                }
                return text;
            } finally {
                try {
                    session.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void clearProbeCache() {
        cachedEndpoint = null;
        cachedEndpointAt = 0L;
        cachedModel = null;
        cachedModelEndpoint = null;
    }

    /** Turns a user supplied URL into a chat-completions URL. */
    public static String normalizeChatUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return "";
        }
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "http://" + value;
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        if (value.endsWith("/chat/completions")) {
            return value;
        }
        if (value.endsWith("/v1")) {
            return value + "/chat/completions";
        }
        // Bare host or custom prefix: use the standard OpenAI compatible path.
        return value + "/v1/chat/completions";
    }

    private static String modelsUrlFor(String chatUrl) {
        if (chatUrl.endsWith("/chat/completions")) {
            return chatUrl.substring(0, chatUrl.length() - "/chat/completions".length()) + "/models";
        }
        return chatUrl + "/models";
    }

    /** Resolves the configured endpoint, or auto-discovers a local server. */
    public static String resolveEndpoint(Context context) {
        SharedPreferences preferences = preferences(context);
        String configured = readEndpoint(preferences);
        if (!configured.isEmpty()) {
            return normalizeChatUrl(configured);
        }
        String cached = cachedEndpoint;
        long now = System.currentTimeMillis();
        if (cached != null && now - cachedEndpointAt < 30000L) {
            return cached;
        }
        String discovered = probeLocalServers();
        if (discovered != null) {
            cachedEndpoint = discovered;
            cachedEndpointAt = now;
            log("auto-detected local server: " + discovered);
            return discovered;
        }
        cachedEndpoint = DEFAULT_ENDPOINT;
        cachedEndpointAt = now;
        return DEFAULT_ENDPOINT;
    }

    private static String probeLocalServers() {
        for (int port : PROBE_PORTS) {
            String base = "http://127.0.0.1:" + port;
            String modelsUrl = base + "/v1/models";
            String body = httpGetQuiet(modelsUrl, PROBE_CONNECT_TIMEOUT_MS, PROBE_READ_TIMEOUT_MS);
            if (body != null && body.contains("\"data\"")) {
                String model = firstModelId(body);
                if (model != null && !model.isEmpty()) {
                    cachedModel = model;
                    cachedModelEndpoint = base + "/v1/chat/completions";
                }
                return base + "/v1/chat/completions";
            }
        }
        return null;
    }

    /** Resolves the model id: configured value, else first model of /v1/models. */
    public static String resolveModel(Context context, String chatUrl) {
        SharedPreferences preferences = preferences(context);
        String configured = readModel(preferences);
        if (!configured.isEmpty()) {
            return configured;
        }
        if (cachedModel != null && chatUrl.equals(cachedModelEndpoint)) {
            return cachedModel;
        }
        String body = httpGetQuiet(modelsUrlFor(chatUrl), PROBE_CONNECT_TIMEOUT_MS, 2000);
        if (body != null) {
            String model = firstModelId(body);
            if (model != null && !model.isEmpty()) {
                cachedModel = model;
                cachedModelEndpoint = chatUrl;
                return model;
            }
        }
        return "local";
    }

    private static String firstModelId(String body) {
        try {
            JSONObject json = new JSONObject(body);
            JSONArray data = json.optJSONArray("data");
            if (data != null && data.length() > 0) {
                JSONObject first = data.optJSONObject(0);
                if (first != null) {
                    String id = first.optString("id", "");
                    if (!id.isEmpty()) {
                        return id;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String httpGetQuiet(String urlString, int connectTimeout, int readTimeout) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(urlString);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(connectTimeout);
            connection.setReadTimeout(readTimeout);
            connection.setUseCaches(false);
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                return null;
            }
            return readAll(connection.getInputStream());
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /** User-facing connection test, executed off the main thread. */
    public static String testConnection(Context context) {
        SharedPreferences preferences = preferences(context);
        String modelPath = readModelPath(preferences);
        if (!modelPath.isEmpty()) {
            try {
                File file = new File(modelPath);
                if (!file.isFile()) {
                    return "Model file not found: " + modelPath;
                }
                synchronized (ENGINE_LOCK) {
                    loadEngineLocked(context);
                }
                return "OK - local model loaded: " + file.getName()
                        + " (" + (file.length() / (1024L * 1024L)) + " MB)";
            } catch (Throwable throwable) {
                return "Local model failed: " + throwable.getClass().getSimpleName()
                        + (throwable.getMessage() == null ? "" : ": " + throwable.getMessage());
            }
        }
        String configuredEndpoint = readEndpoint(preferences);
        if (configuredEndpoint.isEmpty()) {
            return "No model file selected. Choose a .gguf file or download the default model.";
        }
        try {
            String endpoint = normalizeChatUrl(configuredEndpoint);
            String modelsUrl = modelsUrlFor(endpoint);
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(modelsUrl).openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(1500);
                connection.setReadTimeout(3000);
                connection.setUseCaches(false);
                String apiKey = readApiKey(preferences);
                if (!apiKey.isEmpty()) {
                    connection.setRequestProperty("Authorization", "Bearer " + apiKey);
                }
                int code = connection.getResponseCode();
                if (code == HttpURLConnection.HTTP_OK) {
                    String body = readAll(connection.getInputStream());
                    String model = firstModelId(body);
                    if (model == null) {
                        model = resolveModel(context, endpoint);
                    }
                    return "OK (" + code + ") " + endpoint + " - model: " + model;
                }
                String detail = safeErrorBody(connection);
                return "HTTP " + code + " from " + modelsUrl
                        + (detail.isEmpty() ? "" : ": " + detail);
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        } catch (Throwable throwable) {
            return "Connection failed: " + throwable.getClass().getSimpleName()
                    + (throwable.getMessage() == null ? "" : ": " + throwable.getMessage());
        }
    }

    /** Downloads the small default GGUF model into the app's private files dir. */
    public static boolean isModelDownloadRunning() {
        return DOWNLOAD_RUNNING.get();
    }

    public static String downloadDefaultModel(Context context) throws Exception {
        return downloadModel(context, DEFAULT_MODEL_URL, DEFAULT_MODEL_FILE_NAME);
    }

    public static String downloadRecommendedModel(Context context) throws Exception {
        return downloadModel(context, RECOMMENDED_MODEL_URL, RECOMMENDED_MODEL_FILE_NAME);
    }

    public static String downloadQwen35Model(Context context) throws Exception {
        return downloadModel(context, QWEN35_MODEL_URL, QWEN35_MODEL_FILE_NAME);
    }

    public static String downloadBonsaiModel(Context context) throws Exception {
        return downloadModel(context, BONSAI_MODEL_URL, BONSAI_MODEL_FILE_NAME);
    }

    private static String downloadModel(Context context, String url, String fileName)
            throws Exception {
        if (!DOWNLOAD_RUNNING.compareAndSet(false, true)) {
            throw new IllegalStateException("A model download is already running");
        }
        File part = null;
        HttpURLConnection connection = null;
        try {
            File dir = new File(context.getFilesDir(), "local_llm");
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IllegalStateException("Cannot create model directory: " + dir);
            }
            File target = new File(dir, fileName);
            if (target.isFile() && target.length() > 100L * 1024L * 1024L
                    && isGgufFile(target)) {
                return target.getAbsolutePath();
            }
            if (target.exists() && !target.delete()) {
                throw new IllegalStateException("Cannot replace model: " + target);
            }
            part = new File(dir, fileName + ".part");
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(120000);
            connection.setRequestProperty("User-Agent", "PixelBoard/1.4.3");
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IllegalStateException("HTTP " + code + " downloading model");
            }
            int expected = connection.getContentLength();
            long written = 0L;
            try (InputStream input = connection.getInputStream();
                    FileOutputStream output = new FileOutputStream(part)) {
                byte[] buffer = new byte[65536];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    output.write(buffer, 0, read);
                    written += read;
                }
                output.getFD().sync();
            }
            if (expected > 0 && written != expected) {
                throw new IllegalStateException(
                        "Incomplete model download: " + written + "/" + expected);
            }
            if (!isGgufFile(part)) {
                throw new IllegalStateException("Downloaded file is not a GGUF model");
            }
            if (!part.renameTo(target)) {
                throw new IllegalStateException("Cannot finalize model: " + target);
            }
            return target.getAbsolutePath();
        } catch (Throwable throwable) {
            if (part != null && part.exists()) {
                part.delete();
            }
            if (throwable instanceof Exception) {
                throw (Exception) throwable;
            }
            throw new IllegalStateException(throwable);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
            DOWNLOAD_RUNNING.set(false);
        }
    }

    private static boolean isGgufFile(File file) {
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] magic = new byte[4];
            if (input.read(magic) != 4) {
                return false;
            }
            return magic[0] == 'G' && magic[1] == 'G' && magic[2] == 'U' && magic[3] == 'F';
        } catch (Throwable ignored) {
            return false;
        }
    }

    // ---------------------------------------------------------------------
    // Gboard GenAI client hooks (called from patched smali)
    // ---------------------------------------------------------------------

    /**
     * Proofread hook. Mirrors osq.e(Context, text, instruction, EditorInfo,
     * sky, yxh, rme, oth) -> ycd.
     */
    public static Object proofread(Context context, String text, String instruction,
            EditorInfo editorInfo, Object sky, Object yxh, Object rme, Object oth) {
        return generateAsync(context, text, instruction, "proofread", null);
    }

    /**
     * Stylization hook. Mirrors osq.f(text, wyz styles, EditorInfo, yxh,
     * Context, rme, oth) -> ycd.
     */
    public static Object stylize(String text, Object styles, EditorInfo editorInfo, Object yxh,
            Context context, Object rme, Object oth) {
        List<Object> styleEnums = new ArrayList<Object>();
        try {
            if (styles instanceof List) {
                for (Object style : (List<?>) styles) {
                    if (style != null) {
                        styleEnums.add(style);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (styleEnums.isEmpty()) {
            styleEnums.add(null);
        }
        return generateStylesAsync(context, text, styleEnums);
    }

    private static Object generateStylesAsync(final Context context, final String text,
            final List<Object> styleEnums) {
        final CompletableFuture<Object> future = new CompletableFuture<Object>();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                Object result;
                try {
                    List<Object> candidates = new ArrayList<Object>();
                    for (int index = 0; index < styleEnums.size(); index++) {
                        Object styleEnum = styleEnums.get(index);
                        String mode = "style:" + styleModeName(styleEnum);
                        candidates.add(executeCandidate(context, text, null, mode, styleEnum, index));
                    }
                    result = wrapCandidates(candidates);
                } catch (Throwable throwable) {
                    logError("style request failed", throwable);
                    Object styleEnum = styleEnums.get(0);
                    result = wrapSingleCandidate(
                            buildErrorCandidate(styleEnum, "OTHER",
                                    "style:" + styleModeName(styleEnum), 0));
                }
                future.complete(result);
            }
        });
        return wrapFuture(future);
    }

    private static String styleModeName(Object styleEnum) {
        if (styleEnum instanceof Enum) {
            return ((Enum<?>) styleEnum).name();
        }
        return styleEnum == null ? "rephrase" : String.valueOf(styleEnum);
    }

    private static Object generateAsync(final Context context, final String text,
            final String instruction, final String mode, final Object styleEnum) {
        final CompletableFuture<Object> future = new CompletableFuture<Object>();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                Object result;
                try {
                    result = wrapSingleCandidate(
                            executeCandidate(context, text, instruction, mode, styleEnum, 0));
                } catch (Throwable throwable) {
                    logError("request failed", throwable);
                    result = wrapSingleCandidate(buildErrorCandidate(styleEnum, "OTHER", mode, 0));
                }
                future.complete(result);
            }
        });
        return wrapFuture(future);
    }

    private static Object executeCandidate(Context context, String text, String instruction,
            String mode, Object styleEnum, int index) {
        String safeText = text == null ? "" : text;
        if (safeText.trim().isEmpty()) {
            return buildErrorCandidate(styleEnum, "NO_OR_EMPTY_RESPONSE", mode, index);
        }
        SharedPreferences preferences = preferences(context);
        boolean french = isLikelyFrench(safeText);
        String systemPrompt = buildSystemPrompt(mode, french);
        String content;
        String modelPath = readModelPath(preferences);
        if (!modelPath.isEmpty()) {
            String directText = safeText;
            if (directText.length() > 4000) {
                directText = directText.substring(0, 4000);
                log("truncated text for local context: " + safeText.length() + " -> 4000 chars");
            }
            String directPrompt = buildUserPrompt(mode, directText, instruction, french);
            log("request mode=" + mode + " engine=llama.cpp chars=" + directText.length());
            try {
                float temperature = "proofread".equalsIgnoreCase(mode) ? 0.1f : 0.4f;
                content = generateDirect(context, systemPrompt, directPrompt,
                        temperature, DIRECT_MAX_TOKENS);
            } catch (Throwable throwable) {
                logError("local GGUF inference failed", throwable);
                return buildErrorCandidate(styleEnum, "OTHER", mode, index);
            }
        } else {
            String endpoint = readEndpoint(preferences);
            if (endpoint.isEmpty()) {
                logError("no local model selected", null);
                return buildErrorCandidate(styleEnum, "OTHER", mode, index);
            }
            endpoint = normalizeChatUrl(endpoint);
            String model = resolveModel(context, endpoint);
            String apiKey = readApiKey(preferences);
            String userPrompt = buildUserPrompt(mode, safeText, instruction, french);
            log("request mode=" + mode + " engine=http model=" + model + " endpoint=" + endpoint
                    + " chars=" + safeText.length());
            try {
                content = chatCompletion(endpoint, apiKey, model, systemPrompt, userPrompt, mode);
            } catch (Throwable throwable) {
                logError("HTTP request failed (" + endpoint + ")", throwable);
                return buildErrorCandidate(styleEnum, "OTHER", mode, index);
            }
        }
        content = cleanOutput(content);
        if ("proofread".equalsIgnoreCase(mode)) {
            content = ProofreadOutputValidator.sanitize(content, safeText);
        }
        if (content.isEmpty()) {
            logError("empty response from local model", null);
            return buildErrorCandidate(styleEnum, "NO_OR_EMPTY_RESPONSE", mode, index);
        }
        log("response mode=" + mode + " chars=" + content.length());
        return buildSuccessCandidate(styleEnum, content, mode, index);
    }

    static final String LANGUAGE_FRENCH = "fr";
    static final String LANGUAGE_ENGLISH = "en";

    private static final int ACCENT_WEIGHT = 2;
    private static final String FRENCH_ACCENT_CHARS = "éèêàçùîôûëïœæ";
    private static final Map<String, Integer> FRENCH_ELISIONS = createFrenchElisions();
    private static final Map<String, Integer> FRENCH_WORDS = createFrenchWords();
    private static final Map<String, Integer> ENGLISH_WORDS = createEnglishWords();
    private static final Map<String, Integer> ENGLISH_CONTRACTIONS =
            createEnglishContractions();

    /**
     * Detects the likely language of {@code text}, returning {@link #LANGUAGE_FRENCH} ("fr")
     * or {@link #LANGUAGE_ENGLISH} ("en"). Ambiguous input falls back to the device locale.
     */
    static String detectLanguage(String text) {
        return detectLanguage(text, Locale.getDefault().getLanguage());
    }

    static String detectLanguage(String text, String localeLanguage) {
        String fallback = isFrenchLocale(localeLanguage) ? LANGUAGE_FRENCH : LANGUAGE_ENGLISH;
        if (text == null || text.trim().isEmpty()) {
            return fallback;
        }
        String lower = text.toLowerCase(Locale.ROOT)
                .replace('\u2019', '\'').replace('\u02BC', '\'');
        int frenchScore = 0;
        int englishScore = 0;
        for (int i = 0; i < lower.length(); i++) {
            if (FRENCH_ACCENT_CHARS.indexOf(lower.charAt(i)) >= 0) {
                frenchScore += ACCENT_WEIGHT;
            }
        }
        int i = 0;
        while (i < lower.length()) {
            char c = lower.charAt(i);
            if (Character.isLetter(c) || c == '\'') {
                int start = i;
                while (i < lower.length()) {
                    char next = lower.charAt(i);
                    if (!Character.isLetter(next) && next != '\'') {
                        break;
                    }
                    i++;
                }
                String token = trimApostrophes(lower.substring(start, i));
                if (!token.isEmpty()) {
                    frenchScore += scoreFrenchToken(token);
                    englishScore += scoreEnglishToken(token);
                }
            } else {
                i++;
            }
        }
        if (frenchScore > englishScore) {
            return LANGUAGE_FRENCH;
        }
        if (englishScore > frenchScore) {
            return LANGUAGE_ENGLISH;
        }
        return fallback;
    }

    static boolean isLikelyFrench(String text) {
        return LANGUAGE_FRENCH.equals(detectLanguage(text));
    }

    static boolean isLikelyFrench(String text, String localeLanguage) {
        return LANGUAGE_FRENCH.equals(detectLanguage(text, localeLanguage));
    }

    private static final java.util.regex.Pattern SMS_SLANG = java.util.regex.Pattern.compile(
            "(?i)\\b(?:keski|qd\\s*mm|vrm|tunfais|tkt|jsp|jsuis|jveux|pk|stp|svp|mdr|ptdr|wesh)\\b");

    private static boolean isSmsSlang(String text) {
        return text != null && SMS_SLANG.matcher(text).find();
    }

    private static boolean isFrenchLocale(String localeLanguage) {
        if (localeLanguage == null) {
            return false;
        }
        String normalized = localeLanguage.trim().toLowerCase(Locale.ROOT);
        return normalized.equals("fr") || normalized.startsWith("fr-")
                || normalized.startsWith("fr_");
    }

    private static String trimApostrophes(String token) {
        int start = 0;
        int end = token.length();
        while (start < end && token.charAt(start) == '\'') {
            start++;
        }
        while (end > start && token.charAt(end - 1) == '\'') {
            end--;
        }
        return token.substring(start, end);
    }

    private static int scoreFrenchToken(String token) {
        String[] parts = token.split("'");
        int score = 0;
        if (parts.length > 1) {
            Integer elision = FRENCH_ELISIONS.get(parts[0]);
            if (elision != null) {
                score += elision.intValue();
            }
        }
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                continue;
            }
            Integer weight = FRENCH_WORDS.get(foldAccents(parts[i]));
            if (weight != null) {
                score += weight.intValue();
            }
        }
        return score;
    }

    private static int scoreEnglishToken(String token) {
        int score = 0;
        Integer contraction = ENGLISH_CONTRACTIONS.get(token);
        if (contraction != null) {
            score += contraction.intValue();
        }
        String[] parts = token.split("'");
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                continue;
            }
            Integer weight = ENGLISH_WORDS.get(foldAccents(parts[i]));
            if (weight != null) {
                score += weight.intValue();
            }
        }
        return score;
    }

    private static String foldAccents(String word) {
        StringBuilder builder = new StringBuilder(word.length());
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            switch (c) {
                case 'à': case 'á': case 'â': case 'ã': case 'ä': case 'å':
                    builder.append('a');
                    break;
                case 'ç':
                    builder.append('c');
                    break;
                case 'è': case 'é': case 'ê': case 'ë':
                    builder.append('e');
                    break;
                case 'ì': case 'í': case 'î': case 'ï':
                    builder.append('i');
                    break;
                case 'ñ':
                    builder.append('n');
                    break;
                case 'ò': case 'ó': case 'ô': case 'õ': case 'ö':
                    builder.append('o');
                    break;
                case 'ù': case 'ú': case 'û': case 'ü':
                    builder.append('u');
                    break;
                case 'ý': case 'ÿ':
                    builder.append('y');
                    break;
                case 'œ':
                    builder.append("oe");
                    break;
                case 'æ':
                    builder.append("ae");
                    break;
                default:
                    builder.append(c);
            }
        }
        return builder.toString();
    }

    private static void putWords(Map<String, Integer> map, int weight, String... words) {
        for (int i = 0; i < words.length; i++) {
            map.put(words[i], Integer.valueOf(weight));
        }
    }

    private static Map<String, Integer> createFrenchElisions() {
        Map<String, Integer> map = new HashMap<String, Integer>();
        putWords(map, 3, "jusqu", "lorsqu", "puisqu", "quoiqu");
        putWords(map, 2, "j", "c", "qu");
        putWords(map, 1, "l", "d", "n", "s", "m", "t");
        return map;
    }

    private static Map<String, Integer> createFrenchWords() {
        Map<String, Integer> map = new HashMap<String, Integer>();
        putWords(map, 3,
                "bonjour", "salut", "merci", "oui", "pourquoi", "tres", "avec",
                "dans", "les", "des", "une", "aujourd", "hui", "demain", "hier",
                "bien", "mal", "faire", "suis", "sommes", "etes", "ont", "avait",
                "etait", "etaient", "cette", "leur", "voudrais", "voudrait", "veux",
                "voulez", "peux", "pouvez", "dois", "devez", "avais", "avons",
                "avez", "etre", "avoir", "beaucoup", "toujours", "jamais", "rien",
                "personne", "quelque", "aussi", "alors", "donc", "parce", "quand",
                "combien", "quel", "quelle", "quels", "quelles", "chez", "entre",
                "vers", "depuis", "deja", "maintenant", "ici", "voici", "monsieur",
                "madame", "francais", "francaise", "france", "paris", "enfant",
                "enfants", "joue", "jouer", "jardin", "maison", "ecole", "travail",
                "monde", "jour", "jours", "soir", "matin", "nuit", "temps", "vie",
                "gens", "femme", "homme", "fille", "garcon", "chien", "livre",
                "musique", "voiture", "ville", "eau", "lait", "bon", "bonne", "joli",
                "jolie", "petit", "nouveau", "nouvelle", "vieux", "jeune", "contente",
                "heureux", "heureuse", "vraiment", "peut", "veut", "veulent",
                "bonsoir", "coucou", "bisous", "anniversaire", "joyeux", "plait",
                "svp", "stp", "mdr", "fait", "fais", "faites", "besoin");
        putWords(map, 2,
                "je", "tu", "il", "elle", "nous", "vous", "ils", "elles", "le",
                "la", "est", "pas", "pour", "que", "qui", "sur", "ce", "mais",
                "sa", "mon", "aux", "du", "au", "et", "un", "jai", "cest", "ai",
                "ou", "notre", "votre", "nos", "vos", "leurs", "cet", "ces",
                "celui", "celle", "ceux", "quoi", "lui", "eux", "moi", "toi",
                "tout", "toute", "tous", "toutes", "autre", "autres", "si", "non",
                "es", "sera", "serait", "seront", "dit", "dis", "vois", "voir",
                "sais", "sait", "savoir", "prend", "prendre", "donne", "donner",
                "parle", "parler", "pense", "penser", "aime", "aimer", "cafe");
        putWords(map, 1,
                "ca", "va", "comment", "on", "a", "son", "ton", "me", "an", "as");
        return map;
    }

    private static Map<String, Integer> createEnglishWords() {
        Map<String, Integer> map = new HashMap<String, Integer>();
        putWords(map, 3,
                "the", "and", "is", "are", "you", "this", "that", "with", "for",
                "not", "have", "has", "hello", "thanks", "thank", "please", "what",
                "why", "how", "was", "were", "will", "would", "should", "could",
                "from", "they", "them", "their", "there", "here", "been", "being",
                "does", "did", "doing", "my", "your", "our", "am", "to", "of",
                "she", "him", "her", "his", "because");
        putWords(map, 2,
                "i", "in", "it", "be", "do", "we", "he", "us", "no", "so", "if",
                "can", "had", "its", "may", "must", "shall", "about", "which", "who",
                "when", "where", "then", "than", "now", "also", "too", "only", "just",
                "very", "really", "well", "good", "great", "happy", "today", "weather",
                "nice", "day", "love", "like", "want", "need", "make", "made", "take",
                "see", "look", "going", "know", "think", "thing", "things", "time",
                "people", "work", "help", "home", "house", "school", "food", "water",
                "coffee", "sorry", "welcome", "morning", "evening", "night", "maybe",
                "yes", "yeah", "hey", "hi", "bye", "goodbye", "sure", "right", "wrong",
                "true", "big", "small", "new", "old", "short", "high", "low", "first",
                "last", "next", "same", "easy", "hard", "sad", "tired", "hungry",
                "beautiful", "awesome", "amazing", "music", "book", "city", "country",
                "man", "woman", "boy", "girl", "family", "friend", "world", "life",
                "phone");
        putWords(map, 1, "me", "an", "as", "on", "a", "comment", "cafe");
        return map;
    }

    private static Map<String, Integer> createEnglishContractions() {
        Map<String, Integer> map = new HashMap<String, Integer>();
        putWords(map, 3,
                "i'm", "i've", "i'll", "i'd", "you're", "you've", "you'll", "you'd",
                "we're", "we've", "we'll", "we'd", "they're", "they've", "they'll",
                "they'd", "he's", "she's", "it's", "that's", "there's", "here's",
                "what's", "who's", "where's", "let's", "don't", "doesn't", "didn't",
                "can't", "won't", "isn't", "aren't", "wasn't", "weren't", "haven't",
                "hasn't", "hadn't", "wouldn't", "shouldn't", "couldn't", "mustn't",
                "ain't");
        return map;
    }

    private static String buildSystemPrompt(String mode, boolean french) {
        if (french) {
            if ("proofread".equalsIgnoreCase(mode)) {
                return "Tu es un correcteur de français. Corrige toutes les fautes sans reformuler, "
                        + "sans traduire et sans remplacer un mot par un autre. Accorde les adjectifs "
                        + "avec le sujet. Distingue c'est, s'est et ces ; sa et ça ; a et à ; ou et où. "
                        + "Corrige aussi les fautes de frappe et les accents. Retourne uniquement le "
                        + "texte corrigé, sans explication. Si le texte est déjà correct, recopie-le tel quel.";
            }
            return "Tu es un assistant de rédaction. Réponds uniquement avec le texte "
                    + "transformé, en français, sans explication.";
        }
        return "You are a writing assistant embedded in an Android keyboard. "
                + "Follow the user's instruction exactly. "
                + "Return ONLY the resulting text, with no explanations, no preamble, "
                + "no markdown code fences and no surrounding quotes. "
                + "Keep the same language as the input text unless the instruction says otherwise.";
    }

    private static String buildUserPrompt(String mode, String text, String instruction,
            boolean french) {
        String lower = mode == null ? "" : mode.toLowerCase(Locale.US);
        if (french) {
            if ("proofread".equals(lower)) {
                StringBuilder builder = new StringBuilder();
                builder.append("Exemples :\n")
                        .append("- Le cafe est ouvert. -> Le café est ouvert.\n")
                        .append("- Sa va etre long. -> Ça va être long.\n")
                        .append("- C'est romans sont intéressants. -> Ces romans sont intéressants.\n")
                        .append("- Il c'est trompe de route. -> Il s'est trompé de route.\n")
                        .append("- Mes amis vient d'arriver. -> Mes amis viennent d'arriver.\n")
                        .append("- Elles sont fatigue de leur journee. -> Elles sont fatiguées de leur journée.\n")
                        .append("- Tu sais pas ou est la gare. -> Tu ne sais pas où est la gare.\n")
                        .append("- Je c est pas ou il est. -> Je ne sais pas où il est.\n")
                        .append("- Je voudrai deu cafe. -> Je voudrais deux cafés.\n")
                        .append("- Il y a deu personne ici. -> Il y a deux personnes ici.\n")
                        .append("- bsoir comen tu va -> Bonsoir, comment vas-tu ?\n")
                        .append("- Es-tu sur de toi ? -> Es-tu sûr de toi ?\n")
                        .append("- Sa va tres bien merci. -> Ça va très bien, merci.\n");
                if (isSmsSlang(text)) {
                    builder.append("- Je dais pas keski te prend mais qd mm tunfais vrm chier. ")
                            .append("-> Je ne sais pas ce qui te prend, mais quand même tu me fais ")
                            .append("vraiment chier.\n");
                }
                builder.append("\n")
                        .append("Corrige le texte ci-dessous en français : orthographe, accents, ")
                        .append("homophones, grammaire, conjugaison, accords, ponctuation, majuscules ")
                        .append("et fautes de frappe. Ne change pas le sens, le ton ni le style. ")
                        .append("Ne recopie jamais une faute, ne supprime aucun mot et n'utilise pas ")
                        .append("les exemples comme réponse. Réponds uniquement avec le texte corrigé.")
                        .append("\n\nTexte :\n")
                        .append(text);
                if (instruction != null && !instruction.trim().isEmpty()) {
                    builder.append("\n\nInstruction supplémentaire : ").append(instruction.trim());
                }
                return builder.toString();
            }
            if (lower.startsWith("style:")) {
                String style = lower.substring("style:".length());
                String task;
                if (style.contains("shorten") || style.contains("concise")) {
                    task = "Raccourcis ce texte en français en gardant le même sens :";
                } else if (style.contains("formalize") || style.contains("professional")) {
                    task = "Réécris ce texte en français dans un registre professionnel et formel, "
                            + "en gardant le même sens :";
                } else if (style.contains("casualize") || style.contains("friendly")
                        || style.contains("casual")) {
                    task = "Réécris ce texte en français dans un ton décontracté et amical, "
                            + "en gardant le même sens :";
                } else if (style.contains("emojify")) {
                    task = "Réécris ce texte en français en ajoutant des emojis appropriés, "
                            + "en gardant le même sens :";
                } else if (style.contains("elaborate") || style.contains("emotive")) {
                    task = "Réécris ce texte en français de façon plus développée et expressive, "
                            + "en gardant le même sens :";
                } else if (style.contains("rephrase")) {
                    task = "Reformule ce texte en français avec d'autres mots, en gardant le même "
                            + "sens et le même ton :";
                } else {
                    task = "Réécris ce texte en français comme demandé, en gardant le même sens :";
                }
                StringBuilder builder = new StringBuilder(task).append("\n\nTexte :\n").append(text);
                if (instruction != null && !instruction.trim().isEmpty()) {
                    builder.append("\n\nInstruction supplémentaire : ").append(instruction.trim());
                }
                return builder.toString();
            }
            StringBuilder builder = new StringBuilder()
                    .append("Aide l'utilisateur à écrire ou modifier le texte ci-dessous. ")
                    .append("Suis l'instruction et retourne uniquement le texte résultant.\n\nTexte :\n")
                    .append(text);
            if (instruction != null && !instruction.trim().isEmpty()) {
                builder.append("\n\nInstruction supplémentaire : ").append(instruction.trim());
            }
            return builder.toString();
        }
        String task;
        if ("proofread".equals(lower)) {
            task = "Proofread the following text. Fix spelling, grammar, punctuation and "
                    + "capitalization mistakes. Keep the original meaning, tone, style, language "
                    + "and line breaks. Do not add, remove or rephrase content.";
        } else if (lower.startsWith("style:")) {
            String style = lower.substring("style:".length());
            if (style.contains("shorten") || style.contains("concise")) {
                task = "Rewrite the following text to be shorter and more concise while keeping "
                        + "the same meaning and language.";
            } else if (style.contains("formalize") || style.contains("professional")) {
                task = "Rewrite the following text in a professional, formal tone while keeping "
                        + "the same meaning and language.";
            } else if (style.contains("casualize") || style.contains("friendly")
                    || style.contains("casual")) {
                task = "Rewrite the following text in a casual, friendly tone while keeping "
                        + "the same meaning and language.";
            } else if (style.contains("emojify")) {
                task = "Rewrite the following text and add appropriate emojis naturally while "
                        + "keeping the same meaning and language.";
            } else if (style.contains("elaborate") || style.contains("emotive")) {
                task = "Rewrite the following text to be more elaborate, expressive and emotive "
                        + "while keeping the same meaning and language.";
            } else if (style.contains("rephrase")) {
                task = "Rephrase the following text with different wording while keeping the "
                        + "same meaning, tone and language.";
            } else {
                task = "Rewrite the following text as requested while keeping the same meaning "
                        + "and language.";
            }
        } else {
            task = "You are helping the user write or edit text. Follow the instruction in the "
                    + "text below and return only the resulting text.";
        }
        StringBuilder builder = new StringBuilder();
        builder.append(task);
        if (instruction != null && !instruction.trim().isEmpty()) {
            builder.append("\nAdditional instruction: ").append(instruction.trim());
        }
        builder.append("\n\nText:\n").append(text);
        return builder.toString();
    }

    private static String chatCompletion(String endpoint, String apiKey, String model,
            String systemPrompt, String userPrompt, String mode) throws Exception {
        String payload = buildPayload(model, systemPrompt, userPrompt, mode, true);
        HttpResponse response = postJson(endpoint, apiKey, payload);
        if (response.code == HttpURLConnection.HTTP_BAD_REQUEST
                && response.body != null && response.body.contains("chat_template_kwargs")) {
            payload = buildPayload(model, systemPrompt, userPrompt, mode, false);
            response = postJson(endpoint, apiKey, payload);
        }
        if (response.code < 200 || response.code >= 300) {
            throw new IllegalStateException("HTTP " + response.code + " " + truncate(response.body, 300));
        }
        JSONObject json = new JSONObject(response.body);
        JSONArray choices = json.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new IllegalStateException("no choices in response: " + truncate(response.body, 200));
        }
        JSONObject choice = choices.optJSONObject(0);
        if (choice == null) {
            throw new IllegalStateException("empty choice in response");
        }
        JSONObject message = choice.optJSONObject("message");
        String content = message == null ? null : message.optString("content", null);
        if (content == null) {
            content = choice.optString("text", "");
        }
        return content == null ? "" : content;
    }

    private static String buildPayload(String model, String systemPrompt, String userPrompt,
            String mode, boolean includeThinkingHint) throws Exception {
        JSONObjectCompat root = new JSONObjectCompat();
        root.put("model", model);
        JSONArray messages = new JSONArray();
        JSONObject system = new JSONObject();
        system.put("role", "system");
        system.put("content", systemPrompt);
        messages.put(system);
        JSONObject user = new JSONObject();
        user.put("role", "user");
        user.put("content", userPrompt);
        messages.put(user);
        root.put("messages", messages);
        root.put("stream", false);
        root.put("max_tokens", 2048);
        root.put("temperature", "proofread".equalsIgnoreCase(mode) ? 0.1 : 0.4);
        if (includeThinkingHint) {
            JSONObject templateKwargs = new JSONObject();
            templateKwargs.put("enable_thinking", false);
            root.put("chat_template_kwargs", templateKwargs);
        }
        return root.toString();
    }

    /** Tiny wrapper so we do not depend on a specific JSONObject.put chaining API. */
    private static final class JSONObjectCompat {
        private final JSONObject object = new JSONObject();

        void put(String key, Object value) throws Exception {
            object.put(key, value);
        }

        @Override
        public String toString() {
            return object.toString();
        }
    }

    private static final class HttpResponse {
        final int code;
        final String body;

        HttpResponse(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static HttpResponse postJson(String endpoint, String apiKey, String payload)
            throws Exception {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(endpoint);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Accept", "application/json");
            if (apiKey != null && !apiKey.isEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer " + apiKey);
            }
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(bytes.length);
            OutputStream outputStream = connection.getOutputStream();
            try {
                outputStream.write(bytes);
                outputStream.flush();
            } finally {
                outputStream.close();
            }
            int code = connection.getResponseCode();
            String body;
            if (code >= 200 && code < 300) {
                body = readAll(connection.getInputStream());
            } else {
                body = safeErrorBody(connection);
            }
            return new HttpResponse(code, body);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String safeErrorBody(HttpURLConnection connection) {
        try {
            InputStream errorStream = connection.getErrorStream();
            return errorStream == null ? "" : truncate(readAll(errorStream), 500);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String readAll(InputStream inputStream) throws Exception {
        StringBuilder builder = new StringBuilder();
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(inputStream, StandardCharsets.UTF_8));
        try {
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                builder.append(buffer, 0, read);
            }
        } finally {
            reader.close();
        }
        return builder.toString();
    }

    private static String cleanOutput(String content) {
        if (content == null) {
            return "";
        }
        String value = content.trim();
        if (value.startsWith("```") && value.endsWith("```") && value.length() > 6) {
            int firstNewline = value.indexOf('\n');
            if (firstNewline > 0) {
                value = value.substring(firstNewline + 1, value.length() - 3).trim();
            }
        }
        return value;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }

    // ---------------------------------------------------------------------
    // Gboard result list construction (reflection over obfuscated classes)
    // ---------------------------------------------------------------------

    private static Object buildSuccessCandidate(Object styleEnum, String text, String mode, int index) {
        try {
            Class<?> ovxClass = Class.forName("ovx");
            Object builder = ovxClass.getMethod("a").invoke(null);
            Class<?> ovvClass = Class.forName("ovv");
            ovvClass.getMethod("i", String.class).invoke(builder, text);
            ovvClass.getMethod("d", int.class).invoke(builder, Integer.valueOf(index));
            ovvClass.getMethod("g", double.class).invoke(builder, Double.valueOf(1.0d));
            ovvClass.getMethod("h", String.class).invoke(builder, "local");
            ovvClass.getMethod("f", String.class).invoke(builder, "local");
            ovvClass.getMethod("e", boolean.class).invoke(builder, Boolean.FALSE);

            Class<?> ovyClass = Class.forName("ovy");
            Object noError = enumConstant(ovyClass, "NO_ERROR");
            ovvClass.getMethod("c", ovyClass).invoke(builder, noError);

            Class<?> ovtClass = Class.forName("ovt");
            Field imageServer = ovtClass.getDeclaredField("b");
            imageServer.setAccessible(true);
            ovvClass.getMethod("b", ovtClass).invoke(builder, imageServer.get(null));

            Class<?> otxClass = Class.forName("otx");
            Field citation = otxClass.getDeclaredField("a");
            citation.setAccessible(true);
            ovvClass.getMethod("j", otxClass).invoke(builder, citation.get(null));

            Object typeOptional = buildOptional(resolveStyleEnum(styleEnum, mode));
            Class<?> optionalClass = Class.forName("j$.util.Optional");
            ovvClass.getMethod("k", optionalClass).invoke(builder, typeOptional);

            return ovvClass.getMethod("a").invoke(builder);
        } catch (Throwable throwable) {
            logError("failed to build success result", throwable);
            return buildErrorCandidate(styleEnum, "OTHER", mode, index);
        }
    }

    private static Object buildErrorCandidate(Object styleEnum, String errorName, String mode, int index) {
        try {
            Class<?> ovxClass = Class.forName("ovx");
            Object builder = ovxClass.getMethod("r").invoke(null);
            Class<?> ovyClass = Class.forName("ovy");
            Object error = enumConstant(ovyClass, errorName);
            Class<?> ovvClass = Class.forName("ovv");
            ovvClass.getMethod("c", ovyClass).invoke(builder, error);
            ovvClass.getMethod("d", int.class).invoke(builder, Integer.valueOf(index));
            Object typeOptional = buildOptional(resolveStyleEnum(styleEnum, mode));
            Class<?> optionalClass = Class.forName("j$.util.Optional");
            ovvClass.getMethod("k", optionalClass).invoke(builder, typeOptional);
            return ovvClass.getMethod("a").invoke(builder);
        } catch (Throwable throwable) {
            logError("failed to build error result", throwable);
            return null;
        }
    }

    private static Object resolveStyleEnum(Object styleEnum, String mode) {
        try {
            if (styleEnum != null) {
                return styleEnum;
            }
            Class<?> ovwClass = Class.forName("ovw");
            String lower = mode == null ? "" : mode.toLowerCase(Locale.US);
            String constant = "PROOFREAD";
            if (lower.startsWith("style:")) {
                String style = lower.substring("style:".length());
                if (style.contains("shorten") || style.contains("concise")) {
                    constant = "TEXT_STYLE_SHORTEN";
                } else if (style.contains("formalize") || style.contains("professional")) {
                    constant = "TEXT_STYLE_FORMALIZE";
                } else if (style.contains("casualize") || style.contains("friendly")
                        || style.contains("casual")) {
                    constant = "TEXT_STYLE_CASUALIZE";
                } else if (style.contains("emojify")) {
                    constant = "TEXT_STYLE_EMOJIFY";
                } else if (style.contains("elaborate") || style.contains("emotive")) {
                    constant = "TEXT_STYLE_ELABORATE";
                } else if (style.contains("rephrase")) {
                    constant = "TEXT_STYLE_REPHRASE";
                }
            } else if ("prompt".equals(lower)) {
                constant = "PROMPT";
            }
            return enumConstant(ovwClass, constant);
        } catch (Throwable throwable) {
            return styleEnum;
        }
    }

    private static Object enumConstant(Class<?> enumClass, String name) throws Exception {
        @SuppressWarnings({"unchecked", "rawtypes"})
        Object value = Enum.valueOf((Class<? extends Enum>) enumClass, name);
        return value;
    }

    private static Object buildOptional(Object value) throws Exception {
        Class<?> optionalClass = Class.forName("j$.util.Optional");
        if (value == null) {
            return optionalClass.getMethod("empty").invoke(null);
        }
        return optionalClass.getMethod("ofNullable", Object.class).invoke(null, value);
    }

    private static Object wrapSingleCandidate(Object ovx) {
        try {
            Class<?> wyzClass = Class.forName("wyz");
            return wyzClass.getMethod("q", Object.class).invoke(null, ovx);
        } catch (Throwable throwable) {
            logError("failed to wrap single result", throwable);
            return null;
        }
    }

    private static Object wrapCandidates(Collection<?> candidates) {
        try {
            Class<?> wyzClass = Class.forName("wyz");
            return wyzClass.getMethod("n", Collection.class).invoke(null, candidates);
        } catch (Throwable throwable) {
            logError("failed to wrap result candidates", throwable);
            return null;
        }
    }

    private static Object wrapFuture(final CompletableFuture<Object> future) {
        try {
            Class<?> ycdClass = Class.forName("ycd");
            return Proxy.newProxyInstance(ycdClass.getClassLoader(), new Class<?>[]{ycdClass},
                    new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args)
                                throws Throwable {
                            String name = method.getName();
                            if ("b".equals(name) && args != null && args.length == 2
                                    && args[0] instanceof Runnable && args[1] instanceof Executor) {
                                final Runnable runnable = (Runnable) args[0];
                                final Executor executor = (Executor) args[1];
                                future.whenComplete((value, throwable) -> {
                                    try {
                                        executor.execute(runnable);
                                    } catch (Throwable ignored) {
                                    }
                                });
                                return null;
                            }
                            if ("isDone".equals(name)) {
                                return Boolean.valueOf(future.isDone());
                            }
                            if ("isCancelled".equals(name)) {
                                return Boolean.valueOf(future.isCancelled());
                            }
                            if ("cancel".equals(name) && args != null && args.length == 1) {
                                return Boolean.valueOf(future.cancel(Boolean.TRUE.equals(args[0])));
                            }
                            if ("get".equals(name)) {
                                if (args == null || args.length == 0) {
                                    return future.get();
                                }
                                if (args.length == 2) {
                                    return future.get(((Long) args[0]).longValue(),
                                            (TimeUnit) args[1]);
                                }
                            }
                            if ("toString".equals(name)) {
                                return "PixelBoardLocalLlmFuture[" + future + "]";
                            }
                            if ("hashCode".equals(name)) {
                                return Integer.valueOf(System.identityHashCode(proxy));
                            }
                            if ("equals".equals(name) && args != null && args.length == 1) {
                                return Boolean.valueOf(proxy == args[0]);
                            }
                            return null;
                        }
                    });
        } catch (Throwable throwable) {
            logError("failed to wrap ycd future", throwable);
            return null;
        }
    }

    // ---------------------------------------------------------------------
    // Logging
    // ---------------------------------------------------------------------

    private static void log(String message) {
        if (LOG_COUNT.incrementAndGet() <= 80) {
            try {
                Log.i(TAG, LOG_PREFIX + message);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void logError(String message, Throwable throwable) {
        if (ERROR_LOG_COUNT.incrementAndGet() <= 80) {
            try {
                if (throwable == null) {
                    Log.w(TAG, LOG_PREFIX + message);
                } else {
                    Log.w(TAG, LOG_PREFIX + message + ": " + throwable, throwable);
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
