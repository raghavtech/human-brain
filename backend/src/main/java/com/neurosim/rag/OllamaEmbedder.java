package com.neurosim.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * Local neural embeddings via Ollama (POST /api/embed). For nomic-embed-text, inputs carry the task
 * prefixes the model was trained with ("search_document: " / "search_query: "). Vectors are L2-normalised
 * so cosine similarity is a dot product.
 */
public class OllamaEmbedder implements TextEmbedder {
    private final String baseUrl, model;
    private final boolean nomicPrefixes;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper json = new ObjectMapper();

    public OllamaEmbedder(String baseUrl, String model) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.model = model;
        this.nomicPrefixes = model.startsWith("nomic-embed");
    }

    @Override public String name() { return "ollama:" + model; }

    @Override
    public double[][] embedDocuments(List<String> texts) {
        return embed(texts.stream().map(t -> nomicPrefixes ? "search_document: " + t : t).toList());
    }

    @Override
    public double[] embedQuery(String text) {
        return embed(List.of(nomicPrefixes ? "search_query: " + text : text))[0];
    }

    private double[][] embed(List<String> inputs) {
        try {
            ObjectNode body = json.createObjectNode().put("model", model);
            ArrayNode arr = body.putArray("input");
            inputs.forEach(arr::add);
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/embed"))
                            .timeout(Duration.ofSeconds(120)).header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode() + " " + r.body());
            JsonNode emb = json.readTree(r.body()).path("embeddings");
            double[][] out = new double[emb.size()][];
            for (int i = 0; i < emb.size(); i++) {
                JsonNode v = emb.get(i);
                double[] d = new double[v.size()];
                double n = 0;
                for (int k = 0; k < d.length; k++) { d[k] = v.get(k).asDouble(); n += d[k] * d[k]; }
                n = Math.sqrt(n);
                if (n > 0) for (int k = 0; k < d.length; k++) d[k] /= n;
                out[i] = d;
            }
            if (out.length != inputs.size()) throw new IllegalStateException("expected " + inputs.size() + " embeddings, got " + out.length);
            return out;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", ie);
        } catch (Exception e) {
            throw new IllegalStateException("Ollama embedding failed: " + e.getMessage(), e);
        }
    }
}
