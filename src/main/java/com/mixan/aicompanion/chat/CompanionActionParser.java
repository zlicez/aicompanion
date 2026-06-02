package com.mixan.aicompanion.chat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lenient parser for the action-mode reply. The model is asked for
 * {@code {"say": "...", "commands": [ {"verb": "...", ...}, ... ]}}, but a local 7B may wrap it in prose
 * or markdown, send a single {@code action} object (older format), or just talk. We extract the first
 * {@code {...}} block, accept several shapes, hard-clamp the command list, and tolerate missing fields.
 * If no JSON is found at all, the whole reply becomes a plain chat line ({@code none}).
 */
public final class CompanionActionParser {

    private static final int MAX_COMMANDS = 3;

    public static CompanionReply parse(String raw) {
        if (raw == null) {
            return new CompanionReply("", List.of());
        }
        String text = raw.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            try {
                JsonObject obj = JsonParser.parseString(text.substring(start, end + 1)).getAsJsonObject();
                String say = optString(obj, "say");
                List<CompanionCommand> commands = new ArrayList<>();

                if (obj.has("commands") && obj.get("commands").isJsonArray()) {
                    JsonArray arr = obj.getAsJsonArray("commands");
                    for (JsonElement el : arr) {
                        if (el.isJsonObject()) {
                            commands.add(toCommand(el.getAsJsonObject()));
                            if (commands.size() >= MAX_COMMANDS) {
                                break;
                            }
                        }
                    }
                } else if (obj.has("action") && obj.get("action").isJsonObject()) {
                    // Back-compat: {"say":..., "action":{"type":..., "target":...}}
                    JsonObject action = obj.getAsJsonObject("action");
                    JsonObject converted = new JsonObject();
                    if (action.has("type")) {
                        converted.add("verb", action.get("type"));
                    }
                    for (Map.Entry<String, JsonElement> e : action.entrySet()) {
                        if (!e.getKey().equals("type")) {
                            converted.add(e.getKey(), e.getValue());
                        }
                    }
                    commands.add(toCommand(converted));
                } else if (obj.has("verb") || obj.has("type")) {
                    // A single command object at the top level.
                    commands.add(toCommand(obj));
                }

                return new CompanionReply(say, commands);
            } catch (Exception ignored) {
                // fall through to plain-text handling
            }
        }
        // No parseable JSON — treat the entire reply as something the companion said.
        return new CompanionReply(text, List.of());
    }

    /** Build a command from an object: "verb" (or "type"), and every other primitive field as a string arg. */
    private static CompanionCommand toCommand(JsonObject obj) {
        String verb = obj.has("verb") ? optString(obj, "verb") : optString(obj, "type");
        Map<String, String> args = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            String key = e.getKey();
            if (key.equals("verb") || key.equals("type") || key.equals("say")) {
                continue;
            }
            JsonElement v = e.getValue();
            if (v != null && v.isJsonPrimitive()) {
                JsonPrimitive p = v.getAsJsonPrimitive();
                args.put(key, p.isString() ? p.getAsString().trim() : p.getAsString());
            }
        }
        return new CompanionCommand(verb, args);
    }

    private static String optString(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString().trim() : "";
    }

    private CompanionActionParser() {
    }
}
