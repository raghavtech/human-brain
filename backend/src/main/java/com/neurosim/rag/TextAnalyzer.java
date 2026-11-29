package com.neurosim.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Tokenisation, stop-word removal, light suffix stemming and domain query expansion. */
public final class TextAnalyzer {
    private TextAnalyzer() {}

    private static final Set<String> STOP = Set.of(
            "a", "an", "the", "and", "or", "of", "to", "in", "on", "for", "with", "by", "is", "are", "was", "were", "be",
            "been", "it", "its", "as", "at", "that", "this", "these", "those", "from", "which", "what", "how", "why", "does",
            "do", "can", "will", "would", "should", "about", "into", "than", "then", "so", "such", "there", "their", "they",
            "we", "you", "i", "me", "my", "our", "when", "while", "also", "more", "most", "less", "not", "no", "but", "if",
            "has", "have", "had", "who", "whom", "each", "other", "between", "through", "under", "over", "e", "g", "al", "et");

    /** Domain synonyms: lay terms → mechanistic vocabulary used in the knowledge base. */
    private static final Map<String, List<String>> EXPAND = Map.ofEntries(
            Map.entry("stress", List.of("cortisol", "hpa", "norepinephrine", "allostatic")),
            Map.entry("anxious", List.of("anxiety", "amygdala", "threat")),
            Map.entry("worry", List.of("rumination", "anxiety", "threat")),
            Map.entry("sad", List.of("depression", "serotonin", "rumination")),
            Map.entry("depressed", List.of("depression", "serotonin", "anhedonia")),
            Map.entry("memory", List.of("hippocampus", "encoding", "recall")),
            Map.entry("remember", List.of("recall", "hippocampus", "retrieval")),
            Map.entry("forget", List.of("recall", "hippocampus", "interference")),
            Map.entry("focus", List.of("attention", "prefrontal", "working")),
            Map.entry("attention", List.of("prefrontal", "acetylcholine", "precision")),
            Map.entry("motivation", List.of("dopamine", "reward")),
            Map.entry("reward", List.of("dopamine", "striatum", "prediction")),
            Map.entry("fear", List.of("amygdala", "conditioning", "extinction")),
            Map.entry("thought", List.of("attractor", "assembly", "workspace", "latching")),
            Map.entry("thinking", List.of("attractor", "workspace", "latching")),
            Map.entry("conscious", List.of("workspace", "ignition", "complexity")),
            Map.entry("consciousness", List.of("workspace", "ignition", "complexity")),
            Map.entry("dream", List.of("sleep", "replay", "rem")),
            Map.entry("tired", List.of("sleep", "adenosine", "deprivation")),
            Map.entry("caffeine", List.of("adenosine", "antagonist")),
            Map.entry("alcohol", List.of("ethanol", "gaba", "nmda")),
            Map.entry("psychedelic", List.of("5-ht2a", "rebus", "entropy")),
            Map.entry("mind", List.of("default", "wandering")),
            Map.entry("rhythm", List.of("oscillation", "alpha", "gamma")),
            Map.entry("eeg", List.of("oscillation", "alpha", "theta", "band")),
            Map.entry("decision", List.of("drift", "diffusion", "basal", "ganglia")),
            Map.entry("risk", List.of("dopamine", "opal", "go", "nogo")),
            Map.entry("adhd", List.of("catecholamine", "prefrontal", "stimulant")),
            Map.entry("ptsd", List.of("extinction", "amygdala", "vmpfc")));

    public static List<String> tokens(String text) {
        List<String> out = new ArrayList<>();
        for (String raw : text.toLowerCase(Locale.ROOT).split("[^a-z0-9\\-]+")) {
            String t = raw.replaceAll("^-+|-+$", "");
            if (t.length() < 2 || STOP.contains(t)) continue;
            out.add(stem(t));
        }
        return out;
    }

    public static List<String> expandedQueryTokens(String query) {
        List<String> base = new ArrayList<>();
        for (String raw : query.toLowerCase(Locale.ROOT).split("[^a-z0-9\\-]+")) {
            if (raw.length() < 2 || STOP.contains(raw)) continue;
            base.add(stem(raw));
            for (String syn : EXPAND.getOrDefault(raw, List.of())) base.add(stem(syn));
        }
        return base;
    }

    /** Light English suffix stripping (S-stemmer + common derivational endings). */
    static String stem(String w) {
        if (w.length() <= 4) return w;
        for (String suf : new String[]{"ational", "ization", "ations", "ation", "ness", "ments", "ment", "ities", "ity",
                "ings", "ing", "ies", "ed", "es", "s", "ly"}) {
            if (w.endsWith(suf) && w.length() - suf.length() >= 4) {
                String root = w.substring(0, w.length() - suf.length());
                return suf.equals("ies") ? root + "y" : root;
            }
        }
        return w;
    }
}
