package com.neurosim.persona;

import com.neurosim.rag.OllamaEmbedder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Computes and caches learned associations per persona with the local embedding model.
 * If the embedder is unavailable the persona simply runs on its hand-written links.
 */
@Service
public class LearnedLinkService {
    private static final Logger log = LoggerFactory.getLogger(LearnedLinkService.class);

    public record Result(List<SemanticLinker.Learned> links, String status) {}

    private final SemanticLinker linker;
    private final com.neurosim.store.HistoryStore store;     // persists learned links across restarts
    private final Map<String, Result> cache = new ConcurrentHashMap<>();

    public LearnedLinkService(@Value("${neurosim.ai.enabled:true}") boolean enabled,
                              @Value("${neurosim.ai.embeddings:ollama}") String embeddings,
                              @Value("${neurosim.ai.ollama.url:http://localhost:11434}") String url,
                              @Value("${neurosim.ai.ollama.embed-model:nomic-embed-text}") String model,
                              com.neurosim.store.HistoryStore store) {
        this.store = store;
        this.linker = enabled && "ollama".equalsIgnoreCase(embeddings) ? new SemanticLinker(new OllamaEmbedder(url, model)) : null;
    }

    public Result linksFor(Persona p) {
        if (linker == null) return new Result(List.of(), "off (no embedding model configured)");
        String key = cacheKey(p);
        Result cached = cache.get(key);
        if (cached != null) return cached;
        List<SemanticLinker.Learned> saved = store == null ? null : store.learnedLinks(key);
        if (saved != null) {
            Result r = new Result(saved, saved.size() + " associations learned earlier with the local embedding model");
            cache.put(key, r);
            return r;
        }
        try {
            List<SemanticLinker.Learned> learned = linker.learn(p);
            Result r = new Result(learned, "learned " + learned.size() + " associations with the local embedding model");
            cache.put(key, r);
            if (store != null) store.saveLearnedLinks(key, p.id(), learned);
            log.info("Persona {}: {}", p.id(), r.status());
            return r;
        } catch (RuntimeException e) {
            return new Result(List.of(), "unavailable (" + e.getMessage() + ")");   // not cached: retry when the model is back
        }
    }

    private static String cacheKey(Persona p) {
        int h = p.toString().hashCode();     // records hash their whole content, so edits to a custom persona re-learn
        return (p.id() == null ? "custom" : p.id()) + ":" + h;
    }
}
