package com.bibiagent.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** File-backed persistence for Agent chats, images, knowledge and work dirs. */
final class AgentStore {
    private final Context context;
    private final File root;
    private final File chatsFile;
    private final List<AgentModels.Chat> chats = new ArrayList<>();
    private String currentId = "";
    private boolean loaded;

    private static AgentStore shared;

    static synchronized AgentStore get(Context context) {
        if (shared == null) shared = new AgentStore(context);
        return shared;
    }

    AgentStore(Context context) {
        this.context = context.getApplicationContext();
        this.root = new File(this.context.getFilesDir(), "agent");
        this.chatsFile = new File(root, "chats.json");
    }

    // ---------------------------------------------------------------- load

    synchronized void load() {
        if (loaded) return;
        loaded = true;
        chats.clear();
        currentId = "";
        if (!chatsFile.exists()) return;
        try {
            String raw = readText(chatsFile);
            JSONObject json = new JSONObject(raw);
            currentId = json.optString("current", "");
            JSONArray array = json.optJSONArray("chats");
            if (array != null) {
                for (int i = 0; i < array.length(); i += 1) {
                    JSONObject obj = array.optJSONObject(i);
                    AgentModels.Chat chat = parseChat(obj);
                    if (chat != null && !chat.id.isEmpty()) chats.add(chat);
                }
            }
            sortChats();
        } catch (Throwable ignored) {
            chats.clear();
            currentId = "";
        }
    }

    private static AgentModels.Chat parseChat(JSONObject obj) {
        if (obj == null) return null;
        AgentModels.Chat chat = new AgentModels.Chat();
        chat.id = obj.optString("id", "");
        chat.title = obj.optString("title", "");
        chat.model = obj.optString("model", "");
        chat.systemPrompt = obj.optString("system_prompt", "");
        chat.createdAt = obj.optLong("created_at", 0);
        chat.updatedAt = obj.optLong("updated_at", 0);
        chat.tokensIn = obj.optLong("tokens_in", 0);
        chat.tokensOut = obj.optLong("tokens_out", 0);
        chat.tokensCached = obj.optLong("tokens_cached", 0);
        chat.costCny = obj.optDouble("cost_cny", 0);
        chat.modelMs = obj.optLong("model_ms", 0);
        chat.openedBvid = obj.optString("opened_bvid", "");
        chat.openedTitle = obj.optString("opened_title", "");
        chat.clipCount = obj.optInt("clip_count", 0);
        chat.messages = obj.optJSONArray("messages");
        chat.messages = chat.messages == null ? new JSONArray() : chat.messages;
        chat.sidebarBundle = obj.optJSONObject("sidebar_bundle");
        JSONArray steps = obj.optJSONArray("steps");
        if (steps != null) {
            for (int i = 0; i < steps.length(); i += 1) {
                JSONObject row = steps.optJSONObject(i);
                if (row != null) chat.steps.add(AgentModels.Step.fromJson(row));
            }
        }
        chat.state = "idle";
        chat.note = "等你说话。";
        return chat;
    }

    private static JSONObject chatJson(AgentModels.Chat chat) {
        JSONObject out = new JSONObject();
        try {
            out.put("id", chat.id);
            out.put("title", chat.title);
            out.put("model", chat.model);
            out.put("system_prompt", chat.systemPrompt);
            out.put("created_at", chat.createdAt);
            out.put("updated_at", chat.updatedAt);
            out.put("tokens_in", chat.tokensIn);
            out.put("tokens_out", chat.tokensOut);
            out.put("tokens_cached", chat.tokensCached);
            out.put("cost_cny", chat.costCny);
            out.put("model_ms", chat.modelMs);
            out.put("opened_bvid", chat.openedBvid);
            out.put("opened_title", chat.openedTitle);
            out.put("clip_count", chat.clipCount);
            JSONArray messages = new JSONArray();
            if (chat.messages != null) {
                for (int i = 0; i < chat.messages.length(); i += 1) {
                    Object item = chat.messages.opt(i);
                    if (item instanceof JSONObject) {
                        JSONObject copy = new JSONObject(item.toString());
                        redactMessage(copy);
                        messages.put(copy);
                    }
                }
            }
            out.put("messages", messages);
            JSONArray steps = new JSONArray();
            if (chat.steps != null) {
                for (AgentModels.Step step : chat.steps) {
                    if (step != null) steps.put(step.toJson());
                }
            }
            out.put("steps", steps);
            if (chat.sidebarBundle != null) {
                out.put("sidebar_bundle", new JSONObject(chat.sidebarBundle.toString()));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** Replace base64 image data URLs inside persisted API messages with a short marker. */
    static void redactMessage(JSONObject message) {
        if (message == null) return;
        if ("user".equals(message.optString("role", ""))) {
            Object content = message.opt("content");
            if (content instanceof JSONArray) {
                try {
                    message.put("content", "[之前看过的画面拼图已从上下文移除；需要时重新请求分段画面。]");
                } catch (Throwable ignored) {
                }
            }
        }
    }

    // ---------------------------------------------------------------- chats

    synchronized void save(AgentModels.Chat chat) {
        if (chat == null || chat.id.isEmpty()) return;
        long now = System.currentTimeMillis() / 1000L;
        if (chat.createdAt <= 0) chat.createdAt = now;
        chat.updatedAt = now;
        boolean replaced = false;
        for (int i = 0; i < chats.size(); i += 1) {
            if (chat.id.equals(chats.get(i).id)) {
                chats.set(i, chat);
                replaced = true;
                break;
            }
        }
        if (!replaced) chats.add(chat);
        sortChats();
        currentId = chat.id;
        writeStore();
    }

    /** Persist a chat updated by the AI sidebar without hijacking the active chat slot. */
    synchronized void saveFromSidebar(AgentModels.Chat chat) {
        if (chat == null || chat.id.isEmpty()) return;
        long now = System.currentTimeMillis() / 1000L;
        if (chat.createdAt <= 0) chat.createdAt = now;
        chat.updatedAt = now;
        boolean replaced = false;
        for (int i = 0; i < chats.size(); i += 1) {
            if (chat.id.equals(chats.get(i).id)) {
                chats.set(i, chat);
                replaced = true;
                break;
            }
        }
        if (!replaced) chats.add(chat);
        sortChats();
        writeStore();
    }

    synchronized void setCurrent(String id) {
        currentId = id == null ? "" : id;
        writeStore();
    }

    synchronized void delete(String id) {
        if (id == null || id.isEmpty()) return;
        AgentModels.Chat found = null;
        for (int i = 0; i < chats.size(); i += 1) {
            if (id.equals(chats.get(i).id)) {
                found = chats.remove(i);
                break;
            }
        }
        if (id.equals(currentId)) {
            currentId = chats.isEmpty() ? "" : chats.get(0).id;
        }
        writeStore();
        deleteTree(imageDir(id));
        deleteTree(workDir(id));
        if (found != null) found.busy = false;
    }

    synchronized void clear() {
        List<String> ids = new ArrayList<>();
        for (AgentModels.Chat chat : chats) ids.add(chat.id);
        chats.clear();
        currentId = "";
        writeStore();
        for (String id : ids) {
            deleteTree(imageDir(id));
            deleteTree(workDir(id));
        }
    }

    private synchronized void writeStore() {
        try {
            if (!root.exists()) root.mkdirs();
            JSONObject json = new JSONObject();
            json.put("current", currentId);
            JSONArray array = new JSONArray();
            for (AgentModels.Chat chat : chats) array.put(chatJson(chat));
            json.put("chats", array);
            writeText(chatsFile, json.toString());
        } catch (Throwable ignored) {
        }
    }

    synchronized String currentId() {
        return currentId;
    }

    synchronized List<AgentModels.Chat> chats() {
        List<AgentModels.Chat> copy = new ArrayList<>();
        for (AgentModels.Chat chat : chats) copy.add(chat.copyMeta());
        return copy;
    }

    synchronized int chatCount() {
        return chats.size();
    }

    /** Copy only one page of chat metadata for the lazily loaded history drawer. */
    synchronized List<AgentModels.Chat> chatsPage(int offset, int limit) {
        List<AgentModels.Chat> copy = new ArrayList<>();
        if (limit <= 0) return copy;
        int start = Math.max(0, offset);
        if (start >= chats.size()) return copy;
        int end = Math.min(chats.size(), start + limit);
        for (int i = start; i < end; i += 1) copy.add(chats.get(i).copyMeta());
        return copy;
    }

    synchronized AgentModels.Chat get(String id) {
        for (AgentModels.Chat chat : chats) {
            if (chat.id != null && chat.id.equals(id)) return chat;
        }
        return null;
    }

    private void sortChats() {
        Collections.sort(chats, new Comparator<AgentModels.Chat>() {
            @Override
            public int compare(AgentModels.Chat a, AgentModels.Chat b) {
                int byTime = Long.compare(b.updatedAt, a.updatedAt);
                return byTime != 0 ? byTime : Long.compare(b.createdAt, a.createdAt);
            }
        });
    }

    // ------------------------------------------------------------ directories

    synchronized File workDir(String chatId) {
        File dir = new File(new File(root, "workspace"), safeName(chatId));
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    synchronized File imageDir(String chatId) {
        File dir = new File(new File(root, "images"), safeName(chatId));
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /** Decode a stored data path or relative image key back to an existing file. */
    File imageFile(String chatId, AgentModels.ImageRef ref) {
        if (ref == null) return null;
        if (ref.path != null && !ref.path.isEmpty()) {
            File direct = new File(ref.path);
            if (direct.exists()) return direct;
        }
        if (ref.key != null && !ref.key.isEmpty()) {
            return new File(imageDir(chatId), safeName(ref.key) + ".jpg");
        }
        return null;
    }

    private static String safeName(String value) {
        if (value == null || value.isEmpty()) return "chat";
        return value.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    // ------------------------------------------------------------- knowledge

    private File knowledgeFile(String scope) {
        return new File(root, "video".equals(scope) ? "video-knowledge.json" : "profile-knowledge.json");
    }

    synchronized JSONObject knowledge(String scope) {
        JSONObject out = new JSONObject();
        File file = knowledgeFile(scope);
        if (!file.exists()) return out;
        try {
            JSONObject raw = new JSONObject(readText(file));
            JSONArray items = raw.optJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.length(); i += 1) {
                    JSONObject item = items.optJSONObject(i);
                    if (item == null) continue;
                    String key = item.optString("key", "");
                    if (!key.isEmpty()) out.put(key, item.opt("value"));
                }
            } else {
                JSONArray keys = raw.names();
                if (keys != null) {
                    for (int i = 0; i < keys.length(); i += 1) {
                        String key = keys.optString(i, "");
                        if (!key.isEmpty()) out.put(key, raw.opt(key));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    synchronized JSONObject knowledgeAdd(String scope, String key, String value) throws Exception {
        JSONObject map = knowledge(scope);
        if (map.has(key)) throw new IllegalStateException(scopeLabel(scope) + "里已经有 key「" + key + "」");
        map.put(key, value);
        saveKnowledge(scope, map);
        return new JSONObject().put("key", key).put("value", value);
    }

    synchronized JSONObject knowledgeUpdate(String scope, String key, String value) throws Exception {
        JSONObject map = knowledge(scope);
        if (!map.has(key)) throw new IllegalStateException(scopeLabel(scope) + "里没有 key「" + key + "」");
        map.put(key, value);
        saveKnowledge(scope, map);
        return new JSONObject().put("key", key).put("value", value);
    }

    synchronized JSONObject knowledgeDelete(String scope, String key) throws Exception {
        JSONObject map = knowledge(scope);
        if (!map.has(key)) throw new IllegalStateException(scopeLabel(scope) + "里没有 key「" + key + "」");
        map.remove(key);
        saveKnowledge(scope, map);
        return new JSONObject().put("key", key);
    }

    private void saveKnowledge(String scope, JSONObject map) throws Exception {
        if (!root.exists()) root.mkdirs();
        JSONArray items = new JSONArray();
        JSONArray keys = map.names();
        if (keys != null) {
            for (int i = 0; i < keys.length(); i += 1) {
                String key = keys.optString(i, "");
                if (key.isEmpty()) continue;
                Object value = map.opt(key);
                if (value == null) continue;
                items.put(new JSONObject().put("key", key).put("value", value));
            }
        }
        JSONObject file = new JSONObject();
        file.put("items", items);
        writeText(knowledgeFile(scope), file.toString());
    }

    static String scopeLabel(String scope) {
        return "video".equals(scope) ? "视频知识库" : "用户 Profile 知识库";
    }

    // --------------------------------------------------------------- file io

    static String readText(File file) throws Exception {
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static void writeText(File file, String text) throws Exception {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File temp = new File(file.getAbsolutePath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        if (!temp.renameTo(file)) {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
