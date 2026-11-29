package com.neurosim.rag;

import com.neurosim.math.Linalg;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Hybrid retrieval-augmented generation front end:
 * <ol>
 *   <li>Query expansion with domain synonyms (lay language → mechanism vocabulary).</li>
 *   <li>Sparse BM25 ranking, dense cosine ranking over hashed TF-IDF embeddings, and (when available)
 *       a neural embedding model such as nomic-embed-text served locally by Ollama.</li>
 *   <li>Reciprocal Rank Fusion: score(d) = Σ_r 1/(k + rank_r(d)), k = 60 (Cormack et al. 2009).</li>
 *   <li>Maximal Marginal Relevance re-ranking for diversity:
 *       argmax_d [λ·rel(d) − (1−λ)·max_{s∈S} sim(d, s)]  (Carbonell & Goldstein 1998).</li>
 * </ol>
 */
public class HybridRetriever {
    public record Passage(int rank, String docId, String docTitle, String section, String text, double score) {}

    private final KnowledgeBase kb;
    private final Bm25Index bm25;
    private final HashedEmbedder embedder;
    private final double[][] vectors;
    private final TextEmbedder neural;          // optional third channel (e.g. nomic-embed-text via Ollama)
    private final double[][] neuralVectors;
    private volatile String neuralStatus;

    public HybridRetriever(KnowledgeBase kb) { this(kb, null); }

    public HybridRetriever(KnowledgeBase kb, TextEmbedder neuralEmbedder) {
        this.kb = kb;
        List<List<String>> toks = kb.chunks().stream()
                .map(c -> TextAnalyzer.tokens(c.docTitle() + " " + c.section() + " " + c.text())).toList();
        bm25 = new Bm25Index(toks);
        embedder = new HashedEmbedder(2048, toks);
        vectors = toks.stream().map(embedder::embed).toArray(double[][]::new);
        double[][] nv = null;
        if (neuralEmbedder != null) {
            try {
                nv = neuralEmbedder.embedDocuments(kb.chunks().stream()
                        .map(c -> c.docTitle() + " — " + c.section() + "\n" + c.text()).toList());
                neuralStatus = "active: " + neuralEmbedder.name() + " (" + nv[0].length + " dims)";
            } catch (RuntimeException e) {
                neuralStatus = "unavailable (" + e.getMessage() + "); using BM25 + hashed vectors";
            }
        } else neuralStatus = "off";
        this.neural = nv == null ? null : neuralEmbedder;
        this.neuralVectors = nv;
    }

    /** Which retrieval channels are active — shown in the AI status. */
    public String channels() {
        return "BM25 + hashed TF-IDF" + (neural != null ? " + " + neural.name() : "") + " · RRF · MMR";
    }

    public String neuralStatus() { return neuralStatus; }

    public List<Passage> retrieve(String query, int k) {
        int n = kb.chunks().size();
        if (n == 0) return List.of();
        List<String> q = TextAnalyzer.expandedQueryTokens(query);
        double[] sparse = bm25.scores(q);
        double[] qv = embedder.embed(TextAnalyzer.tokens(query));
        double[] dense = new double[n];
        for (int i = 0; i < n; i++) dense[i] = Linalg.dot(qv, vectors[i]);

        int[] sparseRank = ranks(sparse), denseRank = ranks(dense);
        int[] neuralRank = null;
        if (neural != null) {
            try {
                double[] nq = neural.embedQuery(query);
                double[] ns = new double[n];
                for (int i = 0; i < n; i++) ns[i] = Linalg.dot(nq, neuralVectors[i]);
                neuralRank = ranks(ns);
            } catch (RuntimeException e) {
                neuralStatus = "query embedding failed (" + e.getMessage() + "); degraded to BM25 + hashed";
            }
        }
        double[] fused = new double[n];
        for (int i = 0; i < n; i++) {
            fused[i] = 1.0 / (60 + denseRank[i]);
            if (sparse[i] > 0) fused[i] += 1.0 / (60 + sparseRank[i]);
            if (neuralRank != null) fused[i] += 1.5 / (60 + neuralRank[i]);   // semantic channel weighted highest
        }

        // MMR over the top candidates
        List<Integer> cand = IntStream.range(0, n).boxed()
                .sorted(Comparator.comparingDouble(i -> -fused[i])).limit(Math.max(k * 4, 12)).toList();
        double maxF = fused[cand.get(0)];
        List<Integer> chosen = new ArrayList<>();
        List<Integer> pool = new ArrayList<>(cand);
        double lambda = 0.75;
        java.util.Map<String, Integer> perDoc = new java.util.HashMap<>();
        while (chosen.size() < k && !pool.isEmpty()) {
            int best = -1;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (int c : pool) {
                // source diversity: at most 2 passages per document while alternatives remain
                if (perDoc.getOrDefault(kb.chunks().get(c).docId(), 0) >= 2 && pool.size() > k - chosen.size()) continue;
                double redundancy = 0;
                for (int s : chosen) redundancy = Math.max(redundancy, Linalg.dot(vectors[c], vectors[s]));
                double mmr = lambda * fused[c] / maxF - (1 - lambda) * redundancy;
                if (mmr > bestScore) { bestScore = mmr; best = c; }
            }
            if (best < 0) best = pool.get(0);
            chosen.add(best);
            perDoc.merge(kb.chunks().get(best).docId(), 1, Integer::sum);
            pool.remove(Integer.valueOf(best));
        }
        List<Passage> out = new ArrayList<>();
        for (int r = 0; r < chosen.size(); r++) {
            KnowledgeBase.Chunk c = kb.chunks().get(chosen.get(r));
            out.add(new Passage(r + 1, c.docId(), c.docTitle(), c.section(), c.text(), fused[chosen.get(r)] / maxF));
        }
        return out;
    }

    private static int[] ranks(double[] s) {
        Integer[] idx = new Integer[s.length];
        for (int i = 0; i < s.length; i++) idx[i] = i;
        java.util.Arrays.sort(idx, (a, b) -> Double.compare(s[b], s[a]));
        int[] r = new int[s.length];
        for (int i = 0; i < idx.length; i++) r[idx[i]] = i + 1;
        return r;
    }

    public int size() { return kb.chunks().size(); }
}
