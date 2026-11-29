package com.neurosim.cognition;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Semantic memory: concepts (cortical cell assemblies) with affective tags and a weighted
 * association graph. Each concept also owns a sparse binary neural pattern used by the
 * hippocampus — distributed codes that can overlap, interfere and be completed.
 */
public class ConceptWorld {
    public record Concept(int id, String name, String category, double valence, double selfRelevance) {}

    public final List<Concept> concepts = new ArrayList<>();
    public final double[][] assoc;
    public final boolean[][] patterns;
    public final int patternDim;
    private final Map<String, Integer> byName = new HashMap<>();

    private static final Object[][] DEFAULT = {
            // name, category, valence (-1..1), self-relevance (0..1)
            {"deadline", "work", -0.5, 0.6}, {"boss", "work", -0.3, 0.5}, {"email", "work", -0.1, 0.3},
            {"presentation", "work", -0.2, 0.6}, {"math problem", "task", 0.0, 0.3}, {"solution", "task", 0.7, 0.4},
            {"idea", "task", 0.5, 0.4}, {"coffee", "body", 0.3, 0.3},
            {"friend", "social", 0.6, 0.5}, {"family", "social", 0.6, 0.7}, {"partner", "social", 0.7, 0.8},
            {"conversation", "social", 0.3, 0.4}, {"party", "social", 0.5, 0.4},
            {"danger", "threat", -0.9, 0.6}, {"failure", "threat", -0.8, 0.9}, {"embarrassment", "threat", -0.7, 0.9},
            {"illness", "threat", -0.7, 0.7}, {"money worries", "threat", -0.6, 0.7}, {"spider", "threat", -0.6, 0.2},
            {"success", "reward", 0.8, 0.8}, {"praise", "reward", 0.7, 0.8}, {"food", "reward", 0.5, 0.3},
            {"vacation", "reward", 0.8, 0.5}, {"beach", "reward", 0.7, 0.3}, {"music", "reward", 0.6, 0.3},
            {"tired", "body", -0.3, 0.6}, {"hunger", "body", -0.2, 0.5}, {"heartbeat", "body", -0.1, 0.6},
            {"breath", "body", 0.1, 0.5}, {"self-image", "self", -0.1, 1.0},
            {"childhood home", "memory", 0.4, 0.8}, {"last summer", "memory", 0.5, 0.7}, {"bed", "body", 0.3, 0.4},
            {"tone", "stimulus", 0.0, 0.1},
    };

    private static final Object[][] LINKS = {
            {"deadline", "boss", 0.8}, {"deadline", "presentation", 0.7}, {"deadline", "failure", 0.6}, {"deadline", "email", 0.5},
            {"boss", "presentation", 0.6}, {"boss", "praise", 0.4}, {"boss", "embarrassment", 0.5}, {"email", "boss", 0.5},
            {"presentation", "embarrassment", 0.6}, {"presentation", "success", 0.5}, {"math problem", "solution", 0.9},
            {"math problem", "idea", 0.7}, {"idea", "solution", 0.8}, {"solution", "success", 0.7}, {"math problem", "deadline", 0.3},
            {"coffee", "tired", 0.6}, {"coffee", "conversation", 0.4}, {"coffee", "email", 0.3}, {"friend", "conversation", 0.7},
            {"friend", "party", 0.7}, {"friend", "last summer", 0.6}, {"family", "childhood home", 0.8}, {"family", "partner", 0.6},
            {"partner", "vacation", 0.6}, {"partner", "conversation", 0.5}, {"party", "music", 0.7}, {"party", "embarrassment", 0.4},
            {"danger", "heartbeat", 0.7}, {"danger", "spider", 0.6}, {"failure", "embarrassment", 0.8}, {"failure", "self-image", 0.8},
            {"failure", "money worries", 0.5}, {"illness", "heartbeat", 0.6}, {"illness", "tired", 0.5}, {"money worries", "boss", 0.4},
            {"success", "praise", 0.8}, {"success", "self-image", 0.6}, {"food", "hunger", 0.9}, {"food", "family", 0.4},
            {"vacation", "beach", 0.9}, {"vacation", "last summer", 0.7}, {"beach", "music", 0.4}, {"music", "last summer", 0.4},
            {"tired", "bed", 0.8}, {"bed", "breath", 0.4}, {"breath", "heartbeat", 0.6}, {"heartbeat", "embarrassment", 0.3},
            {"self-image", "embarrassment", 0.6}, {"childhood home", "last summer", 0.4}, {"hunger", "tired", 0.3},
            {"money worries", "vacation", 0.3}, {"illness", "danger", 0.4}, {"tone", "danger", 0.05},
    };

    public ConceptWorld(long seed) { this(DEFAULT, LINKS, 200, 0.1, seed); }

    public ConceptWorld(Object[][] nodes, Object[][] links, int patternDim, double sparsity, long seed) {
        this.patternDim = patternDim;
        for (int k = 0; k < nodes.length; k++) {
            Object[] r = nodes[k];
            Concept c = new Concept(k, (String) r[0], (String) r[1], ((Number) r[2]).doubleValue(), ((Number) r[3]).doubleValue());
            concepts.add(c);
            byName.put(c.name(), k);
        }
        int n = concepts.size();
        assoc = new double[n][n];
        for (Object[] l : links) {
            int a = id((String) l[0]), b = id((String) l[1]);
            assoc[a][b] = assoc[b][a] = ((Number) l[2]).doubleValue();
        }
        Random rng = new Random(seed);
        patterns = new boolean[n][patternDim];
        int active = (int) Math.round(patternDim * sparsity);
        for (int k = 0; k < n; k++) {
            int placed = 0;
            while (placed < active) {
                int u = rng.nextInt(patternDim);
                if (!patterns[k][u]) { patterns[k][u] = true; placed++; }
            }
        }
    }

    public int id(String name) {
        Integer k = byName.get(name);
        if (k == null) throw new IllegalArgumentException("unknown concept: " + name);
        return k;
    }

    public boolean has(String name) { return byName.containsKey(name); }
    public int size() { return concepts.size(); }
    public Concept get(int k) { return concepts.get(k); }
}
