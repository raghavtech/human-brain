package com.neurosim.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns a run's thought sequence into a first-person inner monologue.
 * The language model writes it when available; otherwise a deterministic template does, so the feature
 * always works. Either way the text is a <i>narration of the model's state</i>, not a claim about a real mind.
 */
public final class Narrator {
    private Narrator() {}

    public record Thought(String concept, String category, Double seconds, String source) {}
    public record Memory(String title, List<String> triggers) {}
    /** {@code facts}: short ground-truth lines (who each person is, when and where a memory happened). */
    public record Request(String personaName, String bio, String scene, List<Thought> thoughts, List<Memory> memories,
                          Double positiveShare, Double ruminationShare, List<String> facts) {}

    static final String SYSTEM = """
            You write the inner monologue of a fictional person in NeuroSim, a brain simulator. You are given the \
            exact sequence of thoughts the simulation produced, in order, and the memories that surfaced.

            Rules:
            1. Follow the thought sequence in order. Give more words to thoughts that lasted longer.
            2. Do not invent events, people, places, objects, times or facts beyond the persona summary, the facts, \
            the scene and the listed memories, and never contradict the facts (for example what kind of being someone \
            is, or the season and weather of a memory). Do not add time phrases such as "last year". You may add \
            brief, natural connecting phrases.
            3. Memories are remembered, not happening now: describe them briefly in the past tense.
            4. First person, present tense, plain everyday language, 120 to 180 words, one or two paragraphs. \
            No headings, no lists, no quotation marks, no stage directions.
            5. No diagnoses, advice or commentary about psychology. Only the voice of the person.""";

    /** Collapse immediate repeats and very short flickers so the narration follows what dominated. */
    static List<Thought> condense(List<Thought> thoughts, int max) {
        List<Thought> out = new ArrayList<>();
        for (Thought t : thoughts) {
            if (t == null || t.concept() == null) continue;
            if (!out.isEmpty() && out.get(out.size() - 1).concept().equals(t.concept())) continue;
            if (t.seconds() != null && t.seconds() < 0.6) continue;
            out.add(t);
            if (out.size() >= max) break;
        }
        return out;
    }

    static String userPrompt(Request r) {
        StringBuilder sb = new StringBuilder();
        sb.append("<persona>").append(r.personaName()).append(". ").append(r.bio() == null ? "" : r.bio()).append("</persona>\n");
        if (r.facts() != null && !r.facts().isEmpty()) {
            sb.append("<facts>\n");
            r.facts().stream().limit(60).forEach(f -> sb.append("- ").append(f).append("\n"));
            sb.append("</facts>\n");
        }
        sb.append("<scene>").append(r.scene() == null ? "" : r.scene()).append("</scene>\n<thoughts>\n");
        int i = 1;
        for (Thought t : condense(r.thoughts(), 40))
            sb.append(i++).append(". ").append(t.concept()).append(" [").append(t.category())
              .append(t.seconds() == null ? "" : String.format(Locale.ROOT, ", %.1f s", t.seconds())).append("]\n");
        sb.append("</thoughts>\n<memories>\n");
        if (r.memories() != null) for (Memory m : r.memories())
            sb.append("- ").append(m.title()).append(m.triggers() == null || m.triggers().isEmpty() ? "" : " (brought back by " + String.join(", ", m.triggers()) + ")").append("\n");
        sb.append("</memories>\nWrite the inner monologue.");
        return sb.toString();
    }

    private static final Map<String, String> AMBIENT = new LinkedHashMap<>();
    static {
        AMBIENT.put("rain", "The rain keeps on.");
        AMBIENT.put("sunshine", "The sun is warm.");
        AMBIENT.put("snow", "The snow keeps falling.");
        AMBIENT.put("storm", "The storm rattles outside.");
        AMBIENT.put("fog", "Everything is grey with fog.");
        AMBIENT.put("heat", "It's too hot.");
        AMBIENT.put("cold", "It's so cold.");
        AMBIENT.put("darkness", "It's dark already.");
        AMBIENT.put("noise", "That noise again.");
        AMBIENT.put("hunger", "I'm hungry.");
        AMBIENT.put("tired", "I'm so tired.");
        AMBIENT.put("breath", "Breathe in. Breathe out.");
        AMBIENT.put("heartbeat", "I can feel my heartbeat.");
    }

    /** Deterministic fallback narration. */
    public static String template(Request r) {
        List<String> lines = new ArrayList<>();
        for (Thought t : condense(r.thoughts(), 24)) {
            String c = t.concept(), cat = t.category() == null ? "" : t.category();
            String line = switch (cat) {
                case "memory" -> "I remember " + lowerFirst(c) + ".";
                case "person" -> "I think of " + c + ".";
                case "place" -> c + ".";
                case "food" -> "The smell of " + c + ".";
                case "worry" -> capital(c) + ", again.";
                case "hope" -> "Maybe " + c + ".";
                case "season" -> capital(c) + ".";
                default -> AMBIENT.getOrDefault(c, capital(c) + ".");
            };
            if (lines.isEmpty() || !lines.get(lines.size() - 1).equals(line)) lines.add(line);
        }
        return String.join(" ", lines);
    }

    private static final java.util.Set<String> FUNCTION_WORDS = java.util.Set.of("a", "an", "the", "my", "our", "first", "last", "that", "this");

    /** "Making soup" → "making soup", "The exam" → "the exam", but "Grandma's funeral" and "Sam proposing" keep their capital. */
    private static String lowerFirst(String s) {
        if (s.isEmpty()) return s;
        String first = s.split("\\s+")[0];
        boolean lower = first.toLowerCase(Locale.ROOT).endsWith("ing") || FUNCTION_WORDS.contains(first.toLowerCase(Locale.ROOT));
        return lower ? Character.toLowerCase(s.charAt(0)) + s.substring(1) : s;
    }

    private static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
