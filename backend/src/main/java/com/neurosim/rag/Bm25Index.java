package com.neurosim.rag;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Okapi BM25 sparse lexical retrieval:
 * <pre>
 *   score(q, d) = Σ_t idf(t) · tf(t,d)(k₁+1) / (tf(t,d) + k₁(1 − b + b·|d|/avgdl))
 *   idf(t)      = ln(1 + (N − n_t + 0.5)/(n_t + 0.5))
 * </pre>
 */
public class Bm25Index {
    private final double k1 = 1.4, b = 0.75;
    private final List<Map<String, Integer>> tf;
    private final int[] len;
    private final Map<String, Integer> df = new HashMap<>();
    private final double avgdl;

    public Bm25Index(List<List<String>> docs) {
        tf = docs.stream().map(d -> {
            Map<String, Integer> m = new HashMap<>();
            for (String t : d) m.merge(t, 1, Integer::sum);
            return m;
        }).toList();
        len = docs.stream().mapToInt(List::size).toArray();
        for (Map<String, Integer> m : tf) for (String t : m.keySet()) df.merge(t, 1, Integer::sum);
        double s = 0;
        for (int l : len) s += l;
        avgdl = docs.isEmpty() ? 1 : s / docs.size();
    }

    public double[] scores(List<String> query) {
        int n = tf.size();
        double[] sc = new double[n];
        for (String t : query) {
            Integer nt = df.get(t);
            if (nt == null) continue;
            double idf = Math.log(1 + (n - nt + 0.5) / (nt + 0.5));
            for (int d = 0; d < n; d++) {
                Integer f = tf.get(d).get(t);
                if (f == null) continue;
                sc[d] += idf * f * (k1 + 1) / (f + k1 * (1 - b + b * len[d] / avgdl));
            }
        }
        return sc;
    }
}
