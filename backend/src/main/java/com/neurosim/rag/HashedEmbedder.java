package com.neurosim.rag;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dense embeddings without an external model: TF-IDF over word unigrams, word bigrams and
 * character 4-grams, projected into D dimensions with the signed hashing trick
 * (Weinberger et al. 2009), sublinear tf (1 + ln tf), then L2-normalised.
 * Character n-grams give robustness to morphology and typos; bigrams capture phrases
 * ("working memory", "prediction error"). Swap in a neural embedding model by implementing
 * the same {@code embed} contract.
 */
public class HashedEmbedder {
    public final int dim;
    private final Map<String, Double> idf = new HashMap<>();

    public HashedEmbedder(int dim, List<List<String>> corpus) {
        this.dim = dim;
        Map<String, Integer> df = new HashMap<>();
        for (List<String> doc : corpus) for (String f : new java.util.HashSet<>(features(doc))) df.merge(f, 1, Integer::sum);
        int n = corpus.size();
        df.forEach((f, c) -> idf.put(f, Math.log((1.0 + n) / (1.0 + c)) + 1));
    }

    static List<String> features(List<String> tokens) {
        List<String> f = new java.util.ArrayList<>(tokens);
        for (int i = 0; i + 1 < tokens.size(); i++) f.add(tokens.get(i) + "_" + tokens.get(i + 1));
        for (String t : tokens) {
            String w = "<" + t + ">";
            for (int i = 0; i + 4 <= w.length(); i++) f.add("#" + w.substring(i, i + 4));
        }
        return f;
    }

    public double[] embed(List<String> tokens) {
        Map<String, Integer> tf = new HashMap<>();
        for (String f : features(tokens)) tf.merge(f, 1, Integer::sum);
        double[] v = new double[dim];
        tf.forEach((f, c) -> {
            int h = f.hashCode();
            int idx = Math.floorMod(h, dim);
            double sign = ((h >>> 31) & 1) == 0 ? 1 : -1;
            double w = (1 + Math.log(c)) * idf.getOrDefault(f, 1.0) * (f.startsWith("#") ? 0.35 : 1.0);
            v[idx] += sign * w;
        });
        double norm = 0;
        for (double x : v) norm += x * x;
        norm = Math.sqrt(norm);
        if (norm > 0) for (int i = 0; i < dim; i++) v[i] /= norm;
        return v;
    }
}
