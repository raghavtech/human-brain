package com.neurosim.rag;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Loads markdown documents and splits them into retrievable chunks: one chunk per section,
 * long sections split on paragraph boundaries into ≤ ~900-character windows with one-paragraph overlap.
 */
public class KnowledgeBase {
    public record Chunk(int id, String docId, String docTitle, String section, String text) {}

    private final List<Chunk> chunks = new ArrayList<>();

    public static KnowledgeBase fromDocuments(Map<String, String> docs) {
        KnowledgeBase kb = new KnowledgeBase();
        docs.forEach(kb::addDocument);
        return kb;
    }

    public static KnowledgeBase fromClasspath(String dir, List<String> files) throws IOException {
        KnowledgeBase kb = new KnowledgeBase();
        for (String f : files) {
            try (InputStream in = KnowledgeBase.class.getClassLoader().getResourceAsStream(dir + "/" + f)) {
                if (in == null) throw new IOException("missing knowledge file " + f);
                kb.addDocument(f.replace(".md", ""), new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return kb;
    }

    public void addDocument(String docId, String markdown) {
        String title = docId, section = "Introduction";
        StringBuilder buf = new StringBuilder();
        for (String line : markdown.split("\n")) {
            if (line.startsWith("# ")) { title = line.substring(2).trim(); continue; }
            if (line.startsWith("## ")) {
                flush(docId, title, section, buf.toString());
                buf.setLength(0);
                section = line.substring(3).trim();
                continue;
            }
            buf.append(line).append('\n');
        }
        flush(docId, title, section, buf.toString());
    }

    private void flush(String docId, String title, String section, String body) {
        String text = body.trim();
        if (text.isEmpty()) return;
        String[] paras = text.split("\\n\\s*\\n");
        StringBuilder win = new StringBuilder();
        String last = "";
        for (String p : paras) {
            if (win.length() > 0 && win.length() + p.length() > 900) {
                chunks.add(new Chunk(chunks.size(), docId, title, section, win.toString().trim()));
                win.setLength(0);
                win.append(last).append("\n\n");      // overlap for context continuity
            }
            win.append(p.trim()).append("\n\n");
            last = p.trim();
        }
        if (win.length() > 0) chunks.add(new Chunk(chunks.size(), docId, title, section, win.toString().trim()));
    }

    public List<Chunk> chunks() { return chunks; }
}
