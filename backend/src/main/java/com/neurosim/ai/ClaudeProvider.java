package com.neurosim.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Collectors;

/** Anthropic Claude through the official Java SDK (optional; select with neurosim.ai.provider=claude). */
public class ClaudeProvider implements LlmProvider {
    private final String model;
    private volatile AnthropicClient client;
    private volatile String authFailure;

    public ClaudeProvider(String model) { this.model = model; }

    @Override public String id() { return "claude"; }
    @Override public String model() { return model; }

    @Override
    public String unavailableReason() {
        if (authFailure != null) return authFailure;
        String home = System.getProperty("user.home");
        boolean creds = notBlank(System.getenv("ANTHROPIC_API_KEY")) || notBlank(System.getenv("ANTHROPIC_AUTH_TOKEN"))
                || notBlank(System.getenv("ANTHROPIC_FEDERATION_RULE_ID")) || Files.isDirectory(Path.of(home, ".config", "anthropic"));
        return creds ? null : "no Anthropic credentials found (set ANTHROPIC_API_KEY or run `ant auth login`, then restart)";
    }

    private AnthropicClient client() {
        if (client == null) synchronized (this) { if (client == null) client = AnthropicOkHttpClient.fromEnv(); }
        return client;
    }

    @Override
    public String chat(String system, String user) {
        try {
            MessageCreateParams params = MessageCreateParams.builder()
                    .model(model)
                    .maxTokens(16000L)
                    .system(system)
                    .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.MEDIUM).build())
                    // server-side refusal fallback (beta): reroutes a declined request instead of failing it
                    .putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
                    .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                    .addUserMessage(user)
                    .build();
            Message resp = client().messages().create(params);
            if (resp.stopReason().map(Object::toString).orElse("").toLowerCase(Locale.ROOT).contains("refusal"))
                throw new Unavailable("Claude declined this request");
            return resp.content().stream().flatMap(b -> b.text().stream()).map(t -> t.text()).collect(Collectors.joining("\n")).trim();
        } catch (UnauthorizedException | PermissionDeniedException e) {
            authFailure = "Anthropic credentials were rejected (" + e.statusCode() + ")";
            throw new Unavailable(authFailure);
        } catch (Unavailable u) {
            throw u;
        } catch (RuntimeException e) {
            throw new Unavailable("Claude request failed: " + e.getClass().getSimpleName());
        }
    }

    @Override
    public <T> T structured(String system, String user, Class<T> type, String jsonSchema) {
        try {
            StructuredMessageCreateParams<T> params = MessageCreateParams.builder()
                    .model(model)
                    .maxTokens(16000L)
                    .system(system)
                    .putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
                    .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                    .outputConfig(type)
                    .addUserMessage(user)
                    .build();
            StructuredMessage<T> resp = client().messages().create(params);
            return resp.content().stream().flatMap(b -> b.text().stream()).map(t -> t.text()).findFirst()
                    .orElseThrow(() -> new Unavailable("Claude returned no structured content"));
        } catch (UnauthorizedException | PermissionDeniedException e) {
            authFailure = "Anthropic credentials were rejected (" + e.statusCode() + ")";
            throw new Unavailable(authFailure);
        } catch (Unavailable u) {
            throw u;
        } catch (RuntimeException e) {
            throw new Unavailable("Claude request failed: " + e.getClass().getSimpleName());
        }
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
}
