package com.neurosim.ai;

/**
 * A language model backend for the advisor. Implementations: {@link OllamaProvider} (local models,
 * the default) and {@link ClaudeProvider} (Anthropic API). Selected with {@code neurosim.ai.provider}.
 */
public interface LlmProvider {

    /** Thrown when a provider cannot answer; the advisor falls back to an offline, evidence-only answer. */
    class Unavailable extends RuntimeException {
        public Unavailable(String message) { super(message); }
    }

    /** Short id, e.g. "ollama" or "claude". */
    String id();

    /** Model identifier shown in the UI. */
    String model();

    /** Null when ready, otherwise a human-readable reason (checked cheaply; may be cached). */
    String unavailableReason();

    /** Free-text completion. */
    String chat(String system, String user);

    /** JSON completion constrained to {@code jsonSchema}, parsed into {@code type}. */
    <T> T structured(String system, String user, Class<T> type, String jsonSchema);
}
