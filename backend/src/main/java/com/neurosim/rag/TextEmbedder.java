package com.neurosim.rag;

import java.util.List;

/** A neural text-embedding model (asymmetric: documents and queries may be encoded differently). */
public interface TextEmbedder {
    String name();
    double[][] embedDocuments(List<String> texts);
    double[] embedQuery(String text);
}
