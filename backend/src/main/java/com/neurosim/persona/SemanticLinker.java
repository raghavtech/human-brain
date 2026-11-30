package com.neurosim.persona;

import com.neurosim.cognition.ConceptWorld;
import com.neurosim.math.Linalg;
import com.neurosim.rag.TextEmbedder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Learns extra associations between a persona's concepts from text embeddings, on top of the links written
 * in the persona file. Semantic memory is organised by meaning as well as by shared episodes (Collins &amp; Loftus
 * 1975): "failing" sits near "exam revision" even if no single memory joins them.
 *
 * <p>Embedding similarities have a high baseline, so the threshold adapts to each persona:
 * {@code max(minSim, mean + z·sd)} over all pairs. Each concept keeps at most {@code topK} learned neighbours.
 * Weight = 0.25 … 0.6, rising with how far the similarity clears the threshold.
 */
public final class SemanticLinker {
    public record Learned(String a, String b, double similarity, double weight) {}

    private final TextEmbedder embedder;
    private final int topK;
    private final double z, minSim;

    public SemanticLinker(TextEmbedder embedder) { this(embedder, 2, 2.0, 0.5); }

    public SemanticLinker(TextEmbedder embedder, int topK, double z, double minSim) {
        this.embedder = embedder; this.topK = topK; this.z = z; this.minSim = minSim;
    }

    public List<Learned> learn(Persona p) {
        List<String[]> concepts = PersonaCompiler.conceptTexts(p);
        ConceptWorld existing = PersonaCompiler.compile(p, null, 60).world();
        double[][] v = embedder.embedDocuments(concepts.stream().map(c -> c[2]).toList());
        int n = concepts.size();
        double[][] sim = new double[n][n];
        double sum = 0, sq = 0; long cnt = 0;
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                double s = Linalg.dot(v[i], v[j]) / Math.max(1e-9, Linalg.norm(v[i]) * Linalg.norm(v[j]));
                sim[i][j] = sim[j][i] = s; sum += s; sq += s * s; cnt++;
            }
        if (cnt == 0) return List.of();
        double mean = sum / cnt, sd = Math.sqrt(Math.max(0, sq / cnt - mean * mean));
        double thr = Math.max(minSim, mean + z * sd), max = thr;
        for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) max = Math.max(max, sim[i][j]);

        List<Learned> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int[] degree = new int[n];
        List<int[]> pairs = new ArrayList<>();
        for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) if (sim[i][j] >= thr) pairs.add(new int[]{i, j});
        pairs.sort(Comparator.comparingDouble(pr -> -sim[pr[0]][pr[1]]));
        for (int[] pr : pairs) {
            int i = pr[0], j = pr[1];
            String ci = concepts.get(i)[1], cj = concepts.get(j)[1];
            if (isAmbient(ci) && isAmbient(cj)) continue;            // "rain" ~ "fog" adds nothing personal
            if (degree[i] >= topK || degree[j] >= topK) continue;
            if (existing.assoc[existing.id(concepts.get(i)[0])][existing.id(concepts.get(j)[0])] > 0) continue;  // already linked
            String key = concepts.get(i)[0] + "\u0000" + concepts.get(j)[0];
            if (!seen.add(key)) continue;
            double w = 0.25 + 0.35 * Math.min(1, (sim[i][j] - thr) / Math.max(1e-6, max - thr));
            out.add(new Learned(concepts.get(i)[0], concepts.get(j)[0], sim[i][j], w));
            degree[i]++; degree[j]++;
        }
        return out;
    }

    public static List<Object[]> asLinks(List<Learned> learned) {
        return learned.stream().map(l -> new Object[]{l.a(), l.b(), l.weight()}).toList();
    }

    private static boolean isAmbient(String category) {
        return category.equals("environment") || category.equals("season") || category.equals("body");
    }
}
