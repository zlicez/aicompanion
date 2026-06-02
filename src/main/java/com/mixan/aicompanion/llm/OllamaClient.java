package com.mixan.aicompanion.llm;

import com.google.gson.JsonArray;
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
 * Local Ollama backend (default). Free and private — talks to the Ollama server
 * running on the player's own machine.
 */
public class OllamaClient implements LlmClient {

    private final String baseUrl;
    private final String model;
    private final HttpClient http;

    public OllamaClient(String baseUrl, String model) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.model = model;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public String name() {
        return "Ollama (" + model + ")";
    }

    @Override
    public boolean ping() {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/tags"))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public String chat(String system, List<ChatTurn> turns) throws Exception {
        JsonObject root = new JsonObject();
        root.addProperty("model", model);
        root.addProperty("stream", false);

        // Lower temperature keeps replies on-topic and curbs qwen2.5's tendency to drift
        // mid-sentence into another language (e.g. Chinese characters).
        JsonObject options = new JsonObject();
        options.addProperty("temperature", 0.6);
        options.addProperty("top_p", 0.9);
        options.addProperty("repeat_penalty", 1.1);
        root.add("options", options);

        JsonArray messages = new JsonArray();
        if (system != null && !system.isEmpty()) {
            JsonObject sys = new JsonObject();
            sys.addProperty("role", "system");
            sys.addProperty("content", system);
            messages.add(sys);
        }
        for (ChatTurn turn : turns) {
            JsonObject m = new JsonObject();
            m.addProperty("role", turn.role());
            m.addProperty("content", turn.content());
            messages.add(m);
        }
        root.add("messages", messages);

        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/chat"))
                .timeout(Duration.ofSeconds(120))
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(root.toString()))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            throw new IOException("Ollama HTTP " + resp.statusCode() + ": " + resp.body());
        }
        JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
        return obj.getAsJsonObject("message").get("content").getAsString().trim();
    }
}
