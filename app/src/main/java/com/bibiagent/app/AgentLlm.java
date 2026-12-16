package com.bibiagent.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;

/**
 * OpenCode Go chat-completions client (OpenAI-compatible SSE with tool calls
 * and reasoning). Mirrors the desktop engine's request, stream parsing,
 * pricing and cancellation rules.
 */
final class AgentLlm {
    interface DeltaListener {
        void onDelta(String reasoningDelta, String contentDelta);
    }

    static final class CancelledException extends Exception {
        CancelledException(String message) {
            super(message);
        }
    }

    static final class HttpException extends IOException {
        final int status;

        HttpException(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static AgentLlm shared;
    private final OkHttpClient http = new OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(240, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build();

    private AgentLlm() {
    }

    static synchronized AgentLlm get() {
        if (shared == null) shared = new AgentLlm();
        return shared;
    }

    // ------------------------------------------------------------- pricing

    /** DeepSeek V4.1 Flash's official peak window (Beijing weekdays 09–12, 14–18). */
    static boolean isPeak(long nowMs) {
        long secs = nowMs / 1000L + 8L * 3600L;
        long days = Math.floorDiv(secs, 86_400L);
        int weekday = (int) Math.floorMod(days + 4L, 7L);
        if (weekday == 0 || weekday == 6) return false;
        long hour = Math.floorMod(secs, 86_400L) / 3600L;
        return (hour >= 9 && hour < 12) || (hour >= 14 && hour < 18);
    }

    static double costCny(long cached, long miss, long output, boolean peak) {
        double hit = peak ? 0.04 : 0.02;
        double missPrice = peak ? 2.0 : 1.0;
        double outPrice = peak ? 8.0 : 4.0;
        return (Math.max(0, cached) * hit + Math.max(0, miss) * missPrice
            + Math.max(0, output) * outPrice) / 1_000_000.0;
    }

    // ------------------------------------------------------------- requests

    /** One user message turn for the conversational Agent. */
    static final class AskHandle {
        volatile Call call;
        volatile boolean cancelled;
    }

    AgentModels.Ask askAgent(String key, String model, String session, JSONArray messages,
                             JSONArray tools, DeltaListener listener, AtomicBoolean cancelFlag,
                             AskHandle handle) throws Exception {
        String modelName = model == null || model.trim().isEmpty() ? AgentAssets.DEFAULT_MODEL : model.trim();
        JSONObject body = new JSONObject();
        body.put("model", modelName);
        body.put("messages", messages);
        body.put("tools", tools);
        body.put("tool_choice", "auto");
        body.put("temperature", 0.4);
        body.put("max_tokens", 384000);
        body.put("stream", listener != null);
        if (listener != null) {
            body.put("stream_options", new JSONObject().put("include_usage", true));
        }
        Request request = new Request.Builder()
            .url(AgentAssets.OPENCODE_GO_URL)
            .header("Authorization", "Bearer " + (key == null ? "" : key.trim()))
            .header("x-opencode-session", session == null || session.isEmpty()
                ? AgentModels.nextId("o11a1-chat") : session)
            .header("Accept", listener != null ? "text/event-stream" : "application/json")
            .post(RequestBody.create(body.toString(), JSON))
            .build();
        Call call = http.newCall(request);
        if (handle != null) handle.call = call;
        if (cancelFlag != null && cancelFlag.get()) {
            call.cancel();
            throw new CancelledException("已取消");
        }
        Response response;
        try {
            response = call.execute();
        } catch (IOException error) {
            if ((cancelFlag != null && cancelFlag.get()) || (handle != null && handle.cancelled)) {
                throw new CancelledException("已取消");
            }
            throw new IOException("请求模型 API 失败：" + messageOf(error), error);
        }
        try (Response closeable = response) {
            int status = response.code();
            if (!response.isSuccessful()) {
                String text = safeBody(response.body());
                throw new HttpException(status, "模型 API 返回 HTTP " + status + "："
                    + AgentModels.clip(text == null ? "" : text.trim(), 300));
            }
            String contentType = response.header("Content-Type", "");
            boolean eventStream = contentType != null
                && contentType.toLowerCase().contains("text/event-stream");
            ResponseBody responseBody = response.body();
            if (responseBody == null) throw new IOException("读取模型 API 响应失败");
            if (listener != null && eventStream) {
                return readStream(modelName, responseBody, listener, cancelFlag, handle);
            }
            String text = responseBody.string();
            if (listener != null && text.trim().startsWith("data:")) {
                return parseStreamText(modelName, text, listener, cancelFlag, handle);
            }
            return parseJsonResponse(modelName, text);
        } catch (CancelledException error) {
            throw error;
        } catch (IOException error) {
            if ((cancelFlag != null && cancelFlag.get()) || (handle != null && handle.cancelled)) {
                throw new CancelledException("已取消");
            }
            if (error instanceof HttpException) throw error;
            throw new IOException("读取模型 API 响应失败：" + messageOf(error), error);
        } finally {
            if (handle != null) handle.call = null;
        }
    }

    /**
     * Internal non-streaming JSON helper used by video_keywords / analyze_taste /
     * make_poster. No tools; returns the assistant text.
     */
    AgentModels.Ask askJson(String key, String model, JSONArray messages, int maxTokens) throws Exception {
        String modelName = model == null || model.trim().isEmpty() ? AgentAssets.DEFAULT_MODEL : model.trim();
        JSONObject body = new JSONObject();
        body.put("model", modelName);
        body.put("messages", messages);
        body.put("temperature", 0.3);
        body.put("max_tokens", Math.max(256, maxTokens));
        body.put("stream", false);
        Request request = new Request.Builder()
            .url(AgentAssets.OPENCODE_GO_URL)
            .header("Authorization", "Bearer " + (key == null ? "" : key.trim()))
            .header("x-opencode-session", AgentModels.nextId("o11a1-fish"))
            .header("Accept", "application/json")
            .post(RequestBody.create(body.toString(), JSON))
            .build();
        try (Response response = http.newCall(request).execute()) {
            int status = response.code();
            String text = safeBody(response.body());
            if (!response.isSuccessful()) {
                throw new HttpException(status, "模型 API 返回 HTTP " + status + "："
                    + AgentModels.clip(text == null ? "" : text.trim(), 300));
            }
            return parseJsonResponse(modelName, text == null ? "" : text);
        } catch (IOException error) {
            if (error instanceof HttpException) throw error;
            throw new IOException("请求模型 API 失败：" + messageOf(error), error);
        }
    }

    // -------------------------------------------------------------- parsing

    private AgentModels.Ask readStream(String model, ResponseBody body, DeltaListener listener,
                                       AtomicBoolean cancelFlag, AskHandle handle) throws Exception {
        BufferedSource source = body.source();
        Accumulator acc = new Accumulator();
        String line;
        boolean done = false;
        while ((line = source.readUtf8Line()) != null) {
            if (cancelFlag != null && cancelFlag.get()) throw new CancelledException("已取消");
            if (handle != null && handle.cancelled) throw new CancelledException("已取消");
            if (applySseLine(line, acc, listener)) {
                done = true;
                break;
            }
        }
        if (!done && acc.pendingTail.length() > 0) {
            applySseLine(acc.pendingTail.toString(), acc, listener);
        }
        return acc.intoAsk(model);
    }

    private AgentModels.Ask parseStreamText(String model, String text, DeltaListener listener,
                                            AtomicBoolean cancelFlag, AskHandle handle) throws Exception {
        Accumulator acc = new Accumulator();
        for (String line : text.split("\n", -1)) {
            if (cancelFlag != null && cancelFlag.get()) throw new CancelledException("已取消");
            if (handle != null && handle.cancelled) throw new CancelledException("已取消");
            if (applySseLine(line, acc, listener)) break;
        }
        return acc.intoAsk(model);
    }

    /** Returns true on [DONE]. */
    private boolean applySseLine(String rawLine, Accumulator acc, DeltaListener listener) throws Exception {
        if (rawLine == null) return false;
        String line = rawLine.trim();
        if (!line.startsWith("data:")) {
            // Some gateways split one data payload across lines; remember non-data
            // tail only when it looks like JSON continuation.
            return false;
        }
        String data = line.substring(5).trim();
        if (data.isEmpty()) return false;
        if ("[DONE]".equals(data)) return true;
        JSONObject chunk;
        try {
            chunk = new JSONObject(data);
        } catch (Throwable error) {
            throw new IOException("模型流式响应解析失败：" + error.getMessage());
        }
        if (chunk.has("error") && !chunk.isNull("error")) {
            Object err = chunk.opt("error");
            String message;
            if (err instanceof JSONObject) {
                message = ((JSONObject) err).optString("message", err.toString());
            } else {
                message = String.valueOf(err);
            }
            throw new IOException("模型流式响应出错：" + message);
        }
        String[] delta = acc.feed(chunk);
        if (listener != null && (delta[0].length() > 0 || delta[1].length() > 0)) {
            listener.onDelta(delta[0], delta[1]);
        }
        return false;
    }

    private AgentModels.Ask parseJsonResponse(String model, String text) throws Exception {
        JSONObject json;
        try {
            json = new JSONObject(text);
        } catch (Throwable error) {
            throw new IOException("模型 API 响应解析失败：" + error.getMessage());
        }
        if (json.has("error") && !json.isNull("error")) {
            Object err = json.opt("error");
            String message = err instanceof JSONObject
                ? ((JSONObject) err).optString("message", err.toString())
                : String.valueOf(err);
            throw new IOException("模型 API 返回错误：" + message);
        }
        AgentModels.Ask ask = new AgentModels.Ask();
        JSONObject usage = json.optJSONObject("usage");
        applyUsage(ask, usage);
        JSONArray choices = json.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new IOException("模型没有返回 choice");
        }
        JSONObject choice = choices.optJSONObject(0);
        if (choice == null) throw new IOException("模型没有返回 choice");
        ask.finishReason = choice.optString("finish_reason", "");
        JSONObject message = choice.optJSONObject("message");
        if (message == null) {
            // Some responses stream-style message under delta.
            message = choice.optJSONObject("delta");
        }
        if (message == null) throw new IOException("模型没有返回 message");
        ask.content = stringValue(message, "content");
        ask.reasoning = stringValue(message, "reasoning_content");
        if (ask.reasoning.isEmpty()) ask.reasoning = stringValue(message, "reasoning");
        JSONArray calls = message.optJSONArray("tool_calls");
        Map<Integer, AgentModels.ToolCall> ordered = new TreeMap<>();
        if (calls != null) {
            for (int i = 0; i < calls.length(); i += 1) {
                JSONObject row = calls.optJSONObject(i);
                if (row == null) continue;
                AgentModels.ToolCall call = new AgentModels.ToolCall();
                call.id = row.optString("id", "");
                JSONObject fn = row.optJSONObject("function");
                if (fn != null) {
                    call.name = fn.optString("name", "");
                    call.arguments = fn.optString("arguments", "");
                }
                ordered.put(i, call);
            }
        }
        for (AgentModels.ToolCall call : ordered.values()) {
            if (!call.name.trim().isEmpty() || !call.arguments.trim().isEmpty()) ask.toolCalls.add(call);
        }
        if (ask.content.trim().isEmpty() && ask.toolCalls.isEmpty()) {
            throw new IOException("模型返回了空内容（finish_reason=" + ask.finishReason
                + "，reasoning " + codepointCount(ask.reasoning) + " 字符）。可能是输出上限用尽，请重试或把任务拆小。");
        }
        ask.costCny = costCny(ask.tokensCached, Math.max(0, ask.tokensIn - ask.tokensCached),
            ask.tokensOut, isPeak(System.currentTimeMillis()));
        return ask;
    }

    static void applyUsage(AgentModels.Ask ask, JSONObject usage) {
        if (usage == null) return;
        ask.tokensIn = Math.max(0, usage.optLong("prompt_tokens", 0));
        ask.tokensOut = Math.max(0, usage.optLong("completion_tokens", 0));
        long cached = usage.optLong("prompt_cache_hit_tokens", 0);
        JSONObject details = usage.optJSONObject("prompt_tokens_details");
        if (details != null) cached = Math.max(cached, details.optLong("cached_tokens", 0));
        JSONObject oc = usage.optJSONObject("opencode");
        if (oc != null) {
            JSONObject tokens = oc.optJSONObject("tokens");
            if (tokens != null) cached = Math.max(cached, tokens.optLong("cache_read", 0));
        }
        ask.tokensCached = Math.min(ask.tokensIn > 0 ? ask.tokensIn : cached, Math.max(0, cached));
    }

    private static String stringValue(JSONObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return "";
        return obj.optString(key, "");
    }

    private static int codepointCount(String text) {
        if (text == null) return 0;
        return text.codePointCount(0, text.length());
    }

    private static String safeBody(ResponseBody body) {
        if (body == null) return "";
        try {
            return body.string();
        } catch (Throwable ignored) {
            return "";
        }
    }

    static String messageOf(Throwable error) {
        if (error == null) return "unknown";
        String message = error.getMessage();
        return message == null || message.isEmpty() ? error.getClass().getSimpleName() : message;
    }

    /** Accumulates one SSE stream into a full AgentAsk. */
    private static final class Accumulator {
        String id = "";
        String model = "";
        StringBuilder content = new StringBuilder();
        StringBuilder reasoning = new StringBuilder();
        final Map<Integer, AgentModels.ToolCall> toolCalls = new TreeMap<>();
        String finishReason = "";
        JSONObject usage;
        final StringBuilder pendingTail = new StringBuilder();

        String[] feed(JSONObject chunk) {
            if (!chunk.isNull("id")) {
                String value = chunk.optString("id", "");
                if (!value.isEmpty()) id = value;
            }
            if (!chunk.isNull("model")) {
                String value = chunk.optString("model", "");
                if (!value.isEmpty()) model = value;
            }
            JSONObject usageObj = chunk.optJSONObject("usage");
            if (usageObj != null) usage = usageObj;
            StringBuilder rd = new StringBuilder();
            StringBuilder cd = new StringBuilder();
            JSONArray choices = chunk.optJSONArray("choices");
            if (choices != null) {
                for (int i = 0; i < choices.length(); i += 1) {
                    JSONObject choice = choices.optJSONObject(i);
                    if (choice == null) continue;
                    String fr = choice.optString("finish_reason", "");
                    if (!fr.isEmpty() && !"null".equals(fr)) finishReason = fr;
                    JSONObject delta = choice.optJSONObject("delta");
                    if (delta == null) delta = choice.optJSONObject("message");
                    if (delta == null) continue;
                    String reason = stringValue(delta, "reasoning_content");
                    if (reason.isEmpty()) reason = stringValue(delta, "reasoning");
                    if (!reason.isEmpty()) {
                        reasoning.append(reason);
                        rd.append(reason);
                    }
                    String text = stringValue(delta, "content");
                    if (!text.isEmpty()) {
                        content.append(text);
                        cd.append(text);
                    }
                    JSONArray calls = delta.optJSONArray("tool_calls");
                    if (calls != null) {
                        for (int j = 0; j < calls.length(); j += 1) {
                            JSONObject row = calls.optJSONObject(j);
                            if (row == null) continue;
                            int index = row.optInt("index", j);
                            AgentModels.ToolCall slot = toolCalls.get(index);
                            if (slot == null) {
                                slot = new AgentModels.ToolCall();
                                toolCalls.put(index, slot);
                            }
                            String callId = row.optString("id", "");
                            if (!callId.isEmpty()) slot.id = callId;
                            JSONObject fn = row.optJSONObject("function");
                            if (fn != null) {
                                String name = fn.optString("name", "");
                                if (!name.isEmpty()) slot.name = name;
                                String args = stringValue(fn, "arguments");
                                if (!args.isEmpty()) slot.arguments += args;
                            } else {
                                // Flat legacy shape: {name, arguments}
                                String name = row.optString("name", "");
                                if (!name.isEmpty()) slot.name = name;
                                String args = stringValue(row, "arguments");
                                if (!args.isEmpty()) slot.arguments += args;
                            }
                        }
                    }
                }
            }
            return new String[]{rd.toString(), cd.toString()};
        }

        AgentModels.Ask intoAsk(String fallbackModel) throws Exception {
            AgentModels.Ask ask = new AgentModels.Ask();
            ask.content = content.toString();
            ask.reasoning = reasoning.toString();
            for (AgentModels.ToolCall call : toolCalls.values()) {
                if (!call.name.trim().isEmpty() || !call.arguments.trim().isEmpty()) ask.toolCalls.add(call);
            }
            ask.finishReason = finishReason;
            applyUsage(ask, usage);
            if (ask.content.trim().isEmpty() && ask.toolCalls.isEmpty()) {
                throw new IOException("模型返回了空内容（finish_reason=" + finishReason
                    + "，reasoning " + codepointCount(ask.reasoning) + " 字符）。可能是输出上限用尽，请重试或把任务拆小。");
            }
            ask.costCny = costCny(ask.tokensCached, Math.max(0, ask.tokensIn - ask.tokensCached),
                ask.tokensOut, isPeak(System.currentTimeMillis()));
            return ask;
        }
    }
}
