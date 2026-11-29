package com.neurosim.math;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Information theory for quantifying thought dynamics and neural complexity. */
public final class Info {
    private Info() {}

    /** Shannon entropy H = -Σ p log2 p of a discrete distribution given by counts. */
    public static double entropy(Map<?, Integer> counts) {
        double n = 0, h = 0;
        for (int c : counts.values()) n += c;
        for (int c : counts.values()) if (c > 0) { double p = c / n; h -= p * log2(p); }
        return h;
    }

    /** Conditional (transition) entropy H(X_{t+1} | X_t) of a symbol sequence — unpredictability of the next thought. */
    public static <T> double transitionEntropy(List<T> seq) {
        if (seq.size() < 2) return 0;
        Map<T, Map<T, Integer>> trans = new HashMap<>();
        for (int i = 0; i + 1 < seq.size(); i++)
            trans.computeIfAbsent(seq.get(i), k -> new HashMap<>()).merge(seq.get(i + 1), 1, Integer::sum);
        double total = seq.size() - 1, h = 0;
        for (Map<T, Integer> row : trans.values()) {
            double rowN = row.values().stream().mapToInt(Integer::intValue).sum();
            h += (rowN / total) * entropy(row);
        }
        return h;
    }

    /**
     * Lempel–Ziv (LZ76) complexity of a binary string, normalised by n / log2(n).
     * Used clinically as a consciousness index (PCI): higher in wake/psychedelics, lower in sleep/anaesthesia.
     */
    public static double lempelZiv(boolean[] s) {
        int n = s.length;
        if (n < 2) return 0;
        int c = 1, l = 1, i = 0, k = 1, kMax = 1;
        while (true) {
            if (s[i + k - 1] == s[l + k - 1]) {
                k++;
                if (l + k > n) { c++; break; }
            } else {
                if (k > kMax) kMax = k;
                i++;
                if (i == l) {
                    c++;
                    l += kMax;
                    if (l + 1 > n) break;
                    i = 0; k = 1; kMax = 1;
                } else k = 1;
            }
        }
        return c * log2(n) / n;
    }

    /** Binarise a signal around its median, then compute LZ complexity. */
    public static double lempelZivOfSignal(double[] x) {
        double[] sorted = x.clone();
        java.util.Arrays.sort(sorted);
        double med = sorted[sorted.length / 2];
        boolean[] b = new boolean[x.length];
        for (int i = 0; i < x.length; i++) b[i] = x[i] > med;
        return lempelZiv(b);
    }

    public static double log2(double x) { return Math.log(x) / Math.log(2); }
}
