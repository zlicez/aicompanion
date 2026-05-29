package com.mixan.aicompanion.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * Claude API backend (opt-in, paid). Used only when backend = anthropic and an API key is set.
 */
public class AnthropicClient implements LlmClient {

    private static final String API_URL = "https://api.anthropic.com/v1/messages";
    private static final String API_VERSION = "2023-06-01";

    private final String apiKey;
    private final String model;
    private final HttpClient http;

    public AnthropicClient(String apiKey, String model) {
        this.apiKey = apiKey == null ? "" : apiKey;
        this.model = model;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override
    public String name() {
        return "Claude API (" + model + ")";
    }

    @Override
    public boolean ping() {
        if (apiKey.isBlank()) {
            return false;
        }
        try {
            String body = "{\"model\":\"" + model + "\",\"max_tokens\":1,"
                    + "\"messages\":[{\"role\":\"user\",\"content\":\"ping\"}]}";
            HttpRequest req = HttpRequest.newBuilder(URI.create(API_URL))
                    .timeout(Duration.ofSeconds(15))
                    .header("content-type", "application/json")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", API_VERSION)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public String chat(String system, List<ChatTurn> turns) throws Exception {
        if (apiKey.isBlank()) {
            throw new IOException("No Anthropic API key configured");
        }
        JsonObject root = new JsonObject();
        root.addProperty("model", model);
        root.addProperty("max_tokens", 1024);
        if (system != null && !system.isEmpty()) {
            root.addProperty("system", system);
        }
        JsonArray messages = new JsonArray();
        for (ChatTurn turn : turns) {
            JsonObject m = new JsonObject();
            m.addProperty("role", turn.role());
            m.addProperty("content", turn.content());
            messages.add(m);
        }
        root.add("messages", messages);

        HttpRequest req = HttpRequest.newBuilder(URI.create(API_URL))
                .timeout(Duration.ofSeconds(120))
                .header("content-type", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", API_VERSION)
                .POST(HttpRequest.BodyPublishers.ofString(root.toString()))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            throw new IOException("Anthropic HTTP " + resp.statusCode() + ": " + resp.body());
        }
        JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
        JsonArray content = obj.getAsJsonArray("content");
        StringBuilder sb = new StringBuilder();
        for (JsonElement el : content) {
            JsonObject block = el.getAsJsonObject();
            if ("text".equals(block.get("type").getAsString())) {
                sb.append(block.get("text").getAsString());
            }
        }
        return sb.toString().trim();
    }
}
