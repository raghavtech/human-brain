package com.neurosim.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Local LLM through Ollama's native chat API (POST /api/chat, non-streaming).
 * Structured output uses Ollama's {@code format} field with a JSON schema, so the model's
 * decoding is constrained to valid JSON of the right shape.
 */
public class OllamaProvider implements LlmProvider {
    private final String baseUrl, model;
    private final int contextTokens;
    private final double temperature;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper json = new ObjectMapper();
    private volatile long lastCheck = 0;
    private volatile String cachedReason = "not checked yet";

    public OllamaProvider(String baseUrl, String model, int contextTokens, double temperature) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.model = model;
        this.contextTokens = contextTokens;
        this.temperature = temperature;
    }

    @Override public String id() { return "ollama"; }
    @Override public String model() { return model; }

    /** Checks the server is up and the model is pulled; cached for 15 s. */
    @Override
    public String unavailableReason() {
        if (System.currentTimeMillis() - lastCheck < 15_000) return cachedReason;
        String reason;
        try {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/tags"))
                    .timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString());
            reason = null;
            boolean found = false;
            for (JsonNode m : json.readTree(r.body()).path("models"))
                if (m.path("name").asText().equals(model) || m.path("model").asText().equals(model)) found = true;
            if (!found) reason = "Ollama is running but model '" + model + "' is not pulled (run: ollama pull " + model + ")";
        } catch (Exception e) {
            reason = "Ollama not reachable at " + baseUrl + " (start the Ollama app or `ollama serve`)";
        }
        cachedReason = reason;
        lastCheck = System.currentTimeMillis();
        return reason;
    }

    @Override
    public String chat(String system, String user) {
        return call(system, user, null);
    }

    @Override
    public <T> T structured(String system, String user, Class<T> type, String jsonSchema) {
        String content = call(system, user + "\n\nRespond only with JSON matching the required schema.", jsonSchema);
        try {
            return json.readValue(content, type);
        } catch (Exception e) {
            throw new Unavailable("local model returned invalid JSON: " + e.getMessage());
        }
    }

    private String call(String system, String user, String schema) {
        try {
            ObjectNode body = json.createObjectNode();
            body.put("model", model);
            body.put("stream", false);
            body.putArray("messages")
                    .add(json.createObjectNode().put("role", "system").put("content", system))
                    .add(json.createObjectNode().put("role", "user").put("content", user));
            if (schema != null) body.set("format", json.readTree(schema));
            body.putObject("options").put("temperature", temperature).put("num_ctx", contextTokens);
            body.put("keep_alive", "15m");
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/chat"))
                            .timeout(Duration.ofMinutes(5))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),
                    HttpResponse.BodyHandlers.ofString());
            JsonNode res = json.readTree(r.body());
            if (r.statusCode() != 200) throw new Unavailable("Ollama HTTP " + r.statusCode() + ": " + res.path("error").asText(r.body()));
            String content = res.path("message").path("content").asText("").trim();
            if (content.isEmpty()) throw new Unavailable("local model returned an empty response");
            return content;
        } catch (Unavailable u) {
            throw u;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new Unavailable("interrupted");
        } catch (Exception e) {
            lastCheck = 0;   // force a fresh availability check next time
            throw new Unavailable("Ollama request failed: " + e.getClass().getSimpleName() + " " + e.getMessage());
        }
    }
}
