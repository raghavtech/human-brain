package com.neurosim.persona;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Adds {@link LifeEvent}s to a person's day (or life) and returns the changed persona and day plan.
 *
 * <p>Each event is placed (explicit hour, "after" a part of the day, or the kind's usual time), then:
 * <ul>
 *   <li>it either edits a nearby part (a meal added to dinner, caffeine for the next hours) or inserts a new
 *       30-second part of the day (a run, a walk with a friend, a phone call, some news);</li>
 *   <li>its <b>after-effects</b> are written into the following parts as labelled chemistry adjustments and
 *       lingering cues, fading as e^(−Δhours/τ): exercise calms for hours, news keeps resurfacing, a call leaves
 *       an afterglow, a missed meal leaves hunger until the next one.</li>
 * </ul>
 * The effect sizes are illustrative, chosen to match the direction of published findings.
 */
public final class DayModifier {
    private DayModifier() {}

    /** {@code renamed}: label of a removed/changed part in the new day → its label in the original day. */
    public record Modified(Persona persona, Persona.DayPlan day, List<LifeEvent> applied, List<String> notes,
                           List<String> addedParts, Map<String, String> renamed) {}

    private static final int MAX_PARTS = 10;

    public static Modified apply(Persona persona, Persona.DayPlan day, List<LifeEvent> events) {
        P p = new P(persona);
        List<Part> parts = new ArrayList<>();
        for (Persona.DaySegment s : day.segments()) parts.add(new Part(s.label(), s.durationSec() == null ? 30 : s.durationSec(), new SB(s.scene()), false));
        double start = parts.isEmpty() ? 0 : parts.get(0).scene.hour;     // changes if the first part moves
        List<String> notes = new ArrayList<>(), added = new ArrayList<>();
        List<LifeEvent> applied = new ArrayList<>();

        Map<String, String> renamed = new LinkedHashMap<>();
        // removals and changes first, so additions (and their after-effects) land on the day as edited
        List<LifeEvent> ordered = new ArrayList<>(events);
        ordered.sort(Comparator.comparingInt(x -> x != null && x.editsExistingPart() ? 0 : 1));
        for (LifeEvent raw : ordered) {
            if (raw == null || raw.kind() == null) continue;
            LifeEvent e = raw;
            if (e.editsExistingPart()) {
                int i = findPart(parts, e.target(), renamed);
                if (i < 0) { notes.add("Couldn't find the part of the day “" + e.text() + "” refers to; skipped."); continue; }
                boolean ok = "cancel".equals(e.kind()) ? cancel(parts, i, p, renamed, notes) : change(e, parts, i, p, renamed, notes, start);
                if (ok) {
                    applied.add(e);
                    if (i == 0 && "change".equals(e.kind())) start = parts.stream().mapToDouble(x -> x.scene.hour).findFirst().orElse(start);
                }
                continue;
            }
            if ("custom".equals(e.kind())) { notes.add("Couldn't work out what “" + e.text() + "” is, so it was skipped. Try wording it like the examples."); continue; }
            if ("life".equals(e.kind()) || "life".equals(e.scope())) { applyLife(e, p, parts, notes); applied.add(e); continue; }

            // ---- placement: after a part, at a time, or the kind's usual time
            int afterIdx = -1;
            if (e.after() != null) afterIdx = findPart(parts, e.after(), renamed);
            double hour = e.hour() != null ? e.hour()
                    : afterIdx >= 0 ? (parts.get(afterIdx).scene.hour + 0.75) % 24
                    : defaultHour(e, parts);
            double dt = dayTime(hour, start);
            int ctx = afterIdx >= 0 ? afterIdx : contextIndex(parts, dt, start);
            int insertAt = afterIdx >= 0 ? afterIdx + 1 : insertIndex(parts, dt, start);
            SB base = parts.get(Math.max(0, ctx)).scene.copy();
            base.hour = hour;
            base.events = new ArrayList<>();
            String who = resolvePerson(e.person(), p, notes);
            if (who != null && p.isDeceased(who) && ("call".equals(e.kind()) || "visit".equals(e.kind()) || "walk".equals(e.kind()))) {
                notes.add(p.name(who) + " has died, so “" + e.text() + "” can't happen; skipped."); continue;
            }
            String clock = clock(hour);
            double mins = e.durationMin() == null ? 30 : e.durationMin();

            switch (e.kind()) {
                case "exercise", "walk" -> {
                    boolean walk = e.kind().equals("walk");
                    double effort = (e.intensity() == null ? (walk ? 0.4 : 0.75) : e.intensity()) * clamp(mins / 60, 0.3, 1.5);
                    base.activity = "exercise";
                    String outdoors = p.placeOfKind("nature", "sport");
                    if (outdoors != null && (walk || base.location == null)) base.location = outdoors;
                    base.people = who == null ? List.of() : List.of(who);
                    base.food = null;
                    base.noise = walk ? 0.25 : 0.4;
                    base.adjustments.add(new Scene.Adjustment((walk ? "Walking" : "Exercising") + " now",
                            String.format(Locale.ROOT, "%.0f min, effort %.0f%%: arousal and dopamine rise.", mins, effort * 100),
                            Map.of("norepinephrine", 0.3 * effort, "dopamine", 0.15 * effort, "serotonin", 0.05 * effort)));
                    if (insert(parts, insertAt, new Part("＋ " + clock + " · " + e.label(), 30, base, true), added, notes)) {
                        p.addTopic("exercise", "pleasure", 0.5, 0.5);
                        base.events.add(new Scene.SceneEvent(3.0, 3.0, "cue", "exercise", 0.5));
                        if (who != null) base.events.add(new Scene.SceneEvent(6.0, 2.0, "cue", p.name(who), 0.6));
                        after(parts, insertAt + 1, dt, start, 3.0, (part, f) -> part.scene.adjustments.add(new Scene.Adjustment(
                                "After the " + (walk ? "walk" : "exercise"), String.format(Locale.ROOT, "%s at %s: post-exercise calm (%.0f%% left).", e.label(), clock, f * 100),
                                Map.of("cortisol", -0.12 * effort * f, "serotonin", 0.08 * effort * f, "dopamine", 0.05 * effort * f, "norepinephrine", -0.05 * effort * f))));
                        if (who != null) afterglow(parts, insertAt + 1, dt, start, p, who, 0.06, notes);
                        applied.add(e);
                    }
                }
                case "meal" -> {
                    String food = p.ensureFood(e.food() == null ? "a nutritious dinner" : e.food(), nutritious(e) ? 0.6 : 0.5);
                    int near = nearest(parts, dt, start, 1.25, true);
                    if (near >= 0) {
                        parts.get(near).scene.food = food;
                        parts.get(near).scene.hoursSinceMeal = 0.3;
                        notes.add("Added " + food + " to “" + parts.get(near).label + "”.");
                        dt = dayTime(parts.get(near).scene.hour, start);
                        insertAt = near + 1;
                    } else {
                        base.food = food; base.hoursSinceMeal = 0.2; base.activity = "rest"; base.noise = 0.2;
                        if (!insert(parts, insertAt, new Part("＋ " + clock + " · " + e.label(), 30, base, true), added, notes)) continue;
                        insertAt++;
                    }
                    double mealDt = dt;
                    for (int i = insertAt; i < parts.size(); i++) {
                        double gap = dayTime(parts.get(i).scene.hour, start) - mealDt;
                        if (gap > 0) parts.get(i).scene.hoursSinceMeal = Math.min(parts.get(i).scene.hoursSinceMeal, gap);
                    }
                    if (nutritious(e)) after(parts, insertAt, dt, start, 4.0, (part, f) -> part.scene.adjustments.add(new Scene.Adjustment(
                            "After a nutritious meal", String.format(Locale.ROOT, "Steadier energy and mood (%.0f%% left).", f * 100),
                            Map.of("serotonin", 0.05 * f, "cortisol", -0.04 * f))));
                    applied.add(e);
                }
                case "skip_meal" -> {
                    int touched = 0;
                    for (int i = 0; i < parts.size(); i++) {
                        double pdt = dayTime(parts.get(i).scene.hour, start);
                        if (pdt < dt - 1.0) continue;
                        if (parts.get(i).scene.food != null && pdt > dt + 0.5) break;     // the next meal ends it
                        parts.get(i).scene.hoursSinceMeal = Math.min(14, parts.get(i).scene.hoursSinceMeal + 5);
                        if (parts.get(i).scene.food != null && pdt <= dt + 0.5) parts.get(i).scene.food = null;
                        touched++;
                    }
                    notes.add(touched == 0 ? "No part of the day follows that meal time." : "Hungrier in " + touched + " part(s) until the next meal.");
                    applied.add(e);
                }
                case "caffeine", "skip_caffeine" -> {
                    boolean on = e.kind().equals("caffeine");
                    boolean habitual = parts.stream().anyMatch(x -> x.scene.caffeine) || p.hasFood("coffee");
                    int touched = 0;
                    for (Part part : parts) {
                        double gap = dayTime(part.scene.hour, start) - dt;
                        if (gap < -0.5 || gap > (on ? 5 : 6)) continue;
                        part.scene.caffeine = on;
                        if (!on && habitual) {
                            part.scene.adjustments.add(new Scene.Adjustment("Caffeine withdrawal", "Missed the usual coffee: sleepier and a little flat.",
                                    Map.of("adenosine", 0.12, "serotonin", -0.03)));
                            part.scene.events.add(new Scene.SceneEvent(6.0, 2.0, "cue", "tired", 0.4));
                        }
                        touched++;
                    }
                    if (!on && !habitual) notes.add(p.src.name() + " doesn't usually have caffeine on this day, so skipping it changes little.");
                    else notes.add(touched == 0 ? "No part of the day falls within a few hours of that time." :

                            (on ? "Caffeine in " : "No caffeine in ") + touched + " part(s) of the day" + (!on && habitual ? ", with withdrawal tiredness." : "."));
                    applied.add(e);
                }
                case "call", "visit" -> {
                    if (who == null) { notes.add("Couldn't tell who “" + e.text() + "” is with, so it was skipped."); continue; }
                    base.people = e.kind().equals("visit") ? addTo(base.people, who) : List.of(who);
                    base.activity = "social";
                    if (e.food() != null) base.food = p.ensureFood(e.food(), 0.5);
                    base.events.add(new Scene.SceneEvent(1.0, 3.0, "cue", p.name(who), 0.7));
                    if (insert(parts, insertAt, new Part("＋ " + clock + " · " + e.label(), 30, base, true), added, notes)) {
                        afterglow(parts, insertAt + 1, dt, start, p, who, 0.08, notes);
                        applied.add(e);
                    }
                }
                case "news" -> {
                    double v = e.valence() == null ? -0.6 : e.valence();
                    double strength = e.intensity() == null ? 0.8 : e.intensity();
                    String topic = v < 0 ? "the bad news" : "the good news";
                    p.addTopic(topic, v < 0 ? "worry" : "hope", v, 0.9);
                    base.activity = "rest";
                    base.events.add(new Scene.SceneEvent(1.0, 4.0, "cue", topic, 0.9));
                    if (v < 0) base.events.add(new Scene.SceneEvent(1.0, 29.0, "threat", null, 0.35 * strength));
                    base.adjustments.add(new Scene.Adjustment(v < 0 ? "Bad news" : "Good news", e.label(),
                            v < 0 ? Map.of("cortisol", 0.25 * strength, "norepinephrine", 0.3 * strength, "serotonin", -0.08 * strength)
                                  : Map.of("dopamine", 0.2 * strength, "serotonin", 0.06 * strength)));
                    if (insert(parts, insertAt, new Part("＋ " + clock + " · " + e.label(), 30, base, true), added, notes)) {
                        after(parts, insertAt + 1, dt, start, 6.0, (part, f) -> {
                            part.scene.events.add(new Scene.SceneEvent(5.0, 2.0, "cue", topic, 0.6 * f));
                            part.scene.events.add(new Scene.SceneEvent(18.0, 2.0, "cue", topic, 0.45 * f));
                            part.scene.adjustments.add(new Scene.Adjustment("Still on their mind: " + topic,
                                    String.format(Locale.ROOT, "From %s (%.0f%% of its pull left).", clock, f * 100),
                                    v < 0 ? Map.of("cortisol", 0.15 * strength * f, "serotonin", -0.06 * strength * f) : Map.of("dopamine", 0.08 * strength * f)));
                        });
                        applied.add(e);
                    }
                }
                case "nap" -> {
                    base.activity = "rest"; base.people = List.of(); base.noise = 0.05;
                    if (insert(parts, insertAt, new Part("＋ " + clock + " · " + e.label(), 30, base, true), added, notes)) {
                        after(parts, insertAt + 1, dt, start, 5.0, (part, f) -> part.scene.adjustments.add(new Scene.Adjustment(
                                "After the nap", String.format(Locale.ROOT, "Sleep pressure relieved (%.0f%% left).", f * 100), Map.of("adenosine", -0.2 * f))));
                        applied.add(e);
                    }
                }
                default -> notes.add("“" + e.text() + "” isn't supported yet; skipped.");
            }
        }

        List<Persona.DaySegment> segs = parts.stream().map(x -> new Persona.DaySegment(x.label, x.duration, x.scene.build())).toList();
        return new Modified(p.build(), new Persona.DayPlan(day.name() + " (changed)", day.description(), segs), applied, notes, added, renamed);
    }

    // --------------------------------------------------------------------------------------------- removals / changes

    /** Index of a part by its current label, its label in the original day, or just its name ("The exam"). */
    private static int findPart(List<Part> parts, String label, Map<String, String> renamed) {
        if (label == null) return -1;
        for (int i = 0; i < parts.size(); i++) {
            String l = parts.get(i).label;
            if (l.equalsIgnoreCase(label) || label.equalsIgnoreCase(renamed.get(l))) return i;
        }
        String name = EventParser.partName(label);
        for (int i = 0; i < parts.size(); i++) if (EventParser.partName(parts.get(i).label).equalsIgnoreCase(name)) return i;
        return -1;
    }

    private static void rename(List<Part> parts, int i, String label, Map<String, String> renamed) {
        Part old = parts.get(i);
        String original = renamed.getOrDefault(old.label, old.label);
        renamed.remove(old.label);
        if (!old.added) renamed.put(label, original);
        parts.set(i, new Part(label, old.duration, old.scene, old.added));
    }

    /** The plan is off: they spend that time at home, resting, on their own. */
    private static boolean cancel(List<Part> parts, int i, P p, Map<String, String> renamed, List<String> notes) {
        Part part = parts.get(i);
        SB sc = part.scene;
        String was = EventParser.partName(part.label);
        boolean missedOut = "social".equals(sc.activity) || "exercise".equals(sc.activity) || !sc.people.isEmpty();
        String home = p.homePlace(parts);
        sc.activity = "rest"; sc.location = home; sc.people = new ArrayList<>(); sc.food = null; sc.noise = 0.15;
        sc.events = new ArrayList<>();
        if (missedOut) sc.adjustments.add(new Scene.Adjustment("Plans fell through", "“" + was + "” didn't happen.",
                Map.of("dopamine", -0.06, "serotonin", -0.02)));
        rename(parts, i, "✕ " + clock(sc.hour) + " · " + was + " (cancelled: at home)", renamed);
        notes.add("“" + was + "” is off: that time is spent resting at home" + (home == null ? "" : " (" + p.placeName(home) + ")") + " instead.");
        return true;
    }

    private static boolean change(LifeEvent e, List<Part> parts, int i, P p, Map<String, String> renamed, List<String> notes, double start) {
        LifeEvent.PartChange c = e.change();
        if (c == null || c.isEmpty()) { notes.add("“" + e.text() + "” doesn't say what changes; skipped."); return false; }
        Part part = parts.get(i);
        SB sc = part.scene;
        String was = EventParser.partName(part.label);
        if (Boolean.TRUE.equals(c.alone())) sc.people = new ArrayList<>();
        if (c.removePeople() != null) for (String ref : c.removePeople()) {
            String id = p.hasPerson(ref) ? ref : p.idByName(ref);
            if (id != null) sc.people.remove(id);
        }
        if (c.addPeople() != null) for (String ref : c.addPeople()) {
            String id = resolvePerson(ref, p, notes);
            if (id == null) continue;
            if (p.isDeceased(id)) { notes.add(p.name(id) + " has died, so they can't be at “" + was + "”."); continue; }
            if (!sc.people.contains(id)) sc.people.add(id);
        }
        if (c.location() != null) {
            String id = p.placeId(c.location());
            if (id != null) sc.location = id; else notes.add("Unknown place “" + c.location() + "”; location unchanged.");
        }
        if (c.food() != null) { sc.food = p.ensureFood(c.food(), 0.5); sc.hoursSinceMeal = 0.3; }
        if (c.weather() != null && List.of("sunny", "cloudy", "rain", "storm", "snow", "fog").contains(c.weather())) sc.weather = c.weather();
        if (c.activity() != null && Scene.ACTIVITIES.contains(c.activity())) sc.activity = c.activity();
        if (c.hour() != null) sc.hour = ((c.hour() % 24) + 24) % 24;
        if (c.outcome() != null) {
            double o = Math.max(-1, Math.min(1, c.outcome()));
            String topic = "how " + lowerFirst(was) + " went";
            p.addTopic(topic, o < 0 ? "worry" : "hope", 0.85 * o, 0.9);
            sc.events.add(new Scene.SceneEvent(12.0, 4.0, "cue", topic, 0.8));
            if (o < 0) sc.events.add(new Scene.SceneEvent(6.0, 22.0, "threat", null, 0.4 * -o));
            sc.adjustments.add(new Scene.Adjustment(o < 0 ? "It goes badly" : "It goes well", was,
                    o < 0 ? Map.of("cortisol", 0.2 * -o, "norepinephrine", 0.2 * -o, "serotonin", -0.05 * -o) : Map.of("dopamine", 0.2 * o, "serotonin", 0.05 * o)));
        }
        rename(parts, i, "✎ " + clock(sc.hour) + " · " + was + " (changed)", renamed);
        if (c.hour() != null) {
            Part moved = parts.get(i);
            double newStart = i == 0 ? sc.hour : start;
            parts.sort(Comparator.comparingDouble(x -> dayTime(x.scene.hour, newStart)));
            i = parts.indexOf(moved);
        }
        if (c.outcome() != null) {
            double o = Math.max(-1, Math.min(1, c.outcome()));
            String topic = "how " + lowerFirst(was) + " went";
            double dt = dayTime(sc.hour, start);
            after(parts, i + 1, dt, start, o < 0 ? 6.0 : 4.0, (later, f) -> {
                later.scene.events.add(new Scene.SceneEvent(7.0, 2.0, "cue", topic, 0.55 * f));
                later.scene.adjustments.add(new Scene.Adjustment("Still thinking about " + topic, String.format(Locale.ROOT, "%.0f%% of its pull left.", f * 100),
                        o < 0 ? Map.of("cortisol", 0.12 * -o * f, "serotonin", -0.04 * -o * f) : Map.of("dopamine", 0.08 * o * f)));
            });
        }
        notes.add("Changed “" + was + "”: " + EventParser.describe(c, p.build()) + ".");
        return true;
    }

    private static String lowerFirst(String s) {
        return s.isEmpty() ? s : (s.length() > 1 && Character.isUpperCase(s.charAt(1)) ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1));
    }

    // ---------------------------------------------------------------------------------------------------------

    private static void applyLife(LifeEvent e, P p, List<Part> parts, List<String> notes) {
        double v = e.valence() == null ? -0.6 : e.valence();
        String title = e.label() == null ? e.text() : e.label();
        String topic = v < 0 ? "what happened recently" : "the recent good news";
        p.addTopic(topic, v < 0 ? "worry" : "hope", v, 0.95);
        p.addMemory(title, v, e.person());
        for (Part part : parts) {
            part.scene.adjustments.add(new Scene.Adjustment("Recent life event", title,
                    v < 0 ? Map.of("serotonin", -0.08, "cortisol", 0.15) : Map.of("serotonin", 0.06, "dopamine", 0.08)));
            part.scene.events.add(new Scene.SceneEvent(12.0, 2.0, "cue", title, 0.35));
        }
        notes.add("Added “" + title + "” to their life story; it colours every part of the day.");
    }

    private static void afterglow(List<Part> parts, int from, double dt, double start, P p, String who, double lift, List<String> notes) {
        double v = p.valence(who), c = p.closeness(who);
        after(parts, from, dt, start, 2.5, (part, f) -> {
            part.scene.events.add(new Scene.SceneEvent(8.0, 2.0, "cue", p.name(who), 0.35 * f));
            if (v > 0) part.scene.adjustments.add(new Scene.Adjustment("Afterglow: " + p.name(who),
                    String.format(Locale.ROOT, "Time with someone close (%.0f%% left).", f * 100), Map.of("serotonin", lift * v * c * f, "cortisol", -0.05 * f)));
        });
    }

    /** Apply {@code effect(part, fade)} to the parts after an event, fade = e^(−Δhours/τ); skip when < 5%. */
    private static void after(List<Part> parts, int from, double eventDayTime, double start, double tauHours,
                              java.util.function.BiConsumer<Part, Double> effect) {
        for (int i = Math.max(0, from); i < parts.size(); i++) {
            double gap = dayTime(parts.get(i).scene.hour, start) - eventDayTime;
            if (gap <= 0) continue;
            double f = Math.exp(-gap / tauHours);
            if (f < 0.05) continue;
            effect.accept(parts.get(i), f);
        }
    }

    private static boolean insert(List<Part> parts, int at, Part part, List<String> added, List<String> notes) {
        if (parts.size() >= MAX_PARTS) { notes.add("A day holds at most " + MAX_PARTS + " parts; “" + part.label + "” was not added."); return false; }
        parts.add(Math.max(0, Math.min(at, parts.size())), part);
        added.add(part.label);
        return true;
    }

    /** Hours since the start of this person's day (wraps past midnight, so a night shift stays in order). */
    static double dayTime(double hour, double start) { return ((hour - start) % 24 + 24) % 24; }

    private static int contextIndex(List<Part> parts, double dt, double start) {
        int idx = 0;
        for (int i = 0; i < parts.size(); i++) if (dayTime(parts.get(i).scene.hour, start) <= dt) idx = i;
        return idx;
    }

    private static int insertIndex(List<Part> parts, double dt, double start) {
        for (int i = 0; i < parts.size(); i++) if (dayTime(parts.get(i).scene.hour, start) > dt) return i;
        return parts.size();
    }

    /** Nearest non-work part within {@code window} hours, or −1. A part that already has a meal wins (it's the meal being changed). */
    private static int nearest(List<Part> parts, double dt, double start, double window, boolean notWork) {
        int best = -1; double bestScore = Double.MAX_VALUE;
        for (int i = 0; i < parts.size(); i++) {
            SB sc = parts.get(i).scene;
            if (notWork && ("work".equals(sc.activity) || "commute".equals(sc.activity) || "exercise".equals(sc.activity))) continue;
            double gap = Math.abs(dayTime(sc.hour, start) - dt);
            if (gap > window) continue;
            double score = gap - (sc.food != null ? 1.0 : 0);
            if (score < bestScore) { bestScore = score; best = i; }
        }
        return best;
    }

    private static double defaultHour(LifeEvent e, List<Part> parts) {
        double wake = parts.isEmpty() ? 8 : parts.get(0).label.toLowerCase(Locale.ROOT).contains("wak") ? parts.get(0).scene.hour : 8;
        return switch (e.kind()) {
            case "exercise", "walk" -> 18.0;
            case "caffeine", "skip_caffeine" -> wake;
            case "skip_meal" -> wake + 0.5;
            case "meal" -> 19.0;
            case "call", "visit" -> 19.5;
            case "nap" -> 15.0;
            default -> 15.0;
        };
    }

    private static String resolvePerson(String ref, P p, List<String> notes) {
        if (ref == null || ref.isBlank()) return null;
        if (p.hasPerson(ref)) return ref;
        String byName = p.idByName(ref);
        if (byName != null) return byName;
        String id = p.addPerson(ref);
        notes.add("Added “" + ref + "” as a new person in their life.");
        return id;
    }

    private static boolean nutritious(LifeEvent e) {
        String s = ((e.text() == null ? "" : e.text()) + " " + (e.food() == null ? "" : e.food())).toLowerCase(Locale.ROOT);
        return s.contains("nutritious") || s.contains("healthy") || s.contains("balanced") || s.contains("home-cooked") || s.contains("home cooked") || s.contains("salad");
    }

    private static List<String> addTo(List<String> list, String x) {
        List<String> l = new ArrayList<>(list); if (!l.contains(x)) l.add(x); return l;
    }

    private static double clamp(double x, double lo, double hi) { return Math.max(lo, Math.min(hi, x)); }

    public static String clockOf(Scene s) { return clock(s == null ? 0 : s.normalized().hour()); }

    static String clock(double h) {
        int hh = (int) Math.floor(((h % 24) + 24) % 24), mm = (int) Math.round((h - Math.floor(h)) * 60);
        if (mm == 60) { hh = (hh + 1) % 24; mm = 0; }
        return String.format(Locale.ROOT, "%02d:%02d", hh, mm);
    }

    // ---------------------------------------------------------------------------------------------------------

    private record Part(String label, double duration, SB scene, boolean added) {}

    /** Mutable scene builder. */
    private static final class SB {
        String location, season, weather, food, activity;
        List<String> people;
        double temperatureC, hour, hoursSinceMeal, noise, sleepHours;
        boolean caffeine;
        List<Scene.SceneEvent> events;
        List<Scene.Adjustment> adjustments;

        SB(Scene raw) {
            Scene s = (raw == null ? new Scene(null, null, null, null, null, null, null, null, null, null, null, null, null) : raw).normalized();
            location = s.location(); people = new ArrayList<>(s.people()); season = s.season(); weather = s.weather();
            temperatureC = s.temperatureC(); hour = s.hour(); hoursSinceMeal = s.hoursSinceMeal(); food = s.food(); noise = s.noise();
            activity = s.activity(); sleepHours = s.sleepHours(); caffeine = s.caffeine();
            events = new ArrayList<>(s.events()); adjustments = new ArrayList<>(s.adjustments());
        }

        SB copy() { return new SB(build()); }

        Scene build() {
            return new Scene(location, List.copyOf(people), season, weather, temperatureC, hour, hoursSinceMeal, food, noise, activity,
                    sleepHours, caffeine, List.copyOf(events), List.copyOf(adjustments));
        }
    }

    /** Persona copy that can grow (new foods, people, topics, memories). */
    private static final class P {
        final Persona src;
        final List<Persona.Person> people;
        final List<Persona.Food> foods;
        final List<Persona.Topic> concepts;
        final List<Persona.Memory> memories;

        P(Persona p) {
            src = p;
            people = new ArrayList<>(p.people() == null ? List.of() : p.people());
            foods = new ArrayList<>(p.foods() == null ? List.of() : p.foods());
            concepts = new ArrayList<>(p.concepts() == null ? List.of() : p.concepts());
            memories = new ArrayList<>(p.memories() == null ? List.of() : p.memories());
        }

        boolean hasPerson(String id) { return people.stream().anyMatch(x -> x.id().equals(id)); }
        String idByName(String name) {
            return people.stream().filter(x -> x.name().equalsIgnoreCase(name)).map(Persona.Person::id).findFirst().orElse(null);
        }
        String name(String id) { return people.stream().filter(x -> x.id().equals(id)).map(Persona.Person::name).findFirst().orElse(id); }
        double valence(String id) { return people.stream().filter(x -> x.id().equals(id)).map(x -> x.valence() == null ? 0.3 : x.valence()).findFirst().orElse(0.3); }
        double closeness(String id) { return people.stream().filter(x -> x.id().equals(id)).map(x -> x.closeness() == null ? 0.5 : x.closeness()).findFirst().orElse(0.5); }
        boolean isDeceased(String id) {
            return people.stream().filter(x -> x.id().equals(id)).anyMatch(x -> x.relation() != null &&
                    (x.relation().toLowerCase(Locale.ROOT).contains("died") || x.relation().toLowerCase(Locale.ROOT).startsWith("late ")));
        }
        String addPerson(String name) {
            String id = "added_" + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
            if (!hasPerson(id)) people.add(new Persona.Person(id, name, "added in a what-if", 0.6, 0.5, null));
            return id;
        }
        String placeName(String id) {
            return src.places() == null ? id : src.places().stream().filter(x -> x.id().equals(id)).map(Persona.Place::name).findFirst().orElse(id);
        }
        String placeId(String ref) {
            if (src.places() == null) return null;
            for (Persona.Place pl : src.places()) if (pl.id().equals(ref) || pl.name().equalsIgnoreCase(ref)) return pl.id();
            return null;
        }
        /** Where "home" is on this day: the home-kind place they spend most parts in, else their first home-kind place. */
        String homePlace(List<Part> parts) {
            if (src.places() == null) return null;
            java.util.Set<String> homes = new java.util.HashSet<>();
            for (Persona.Place pl : src.places()) if ("home".equals(pl.kind())) homes.add(pl.id());
            Map<String, Integer> count = new LinkedHashMap<>();
            for (Part x : parts) if (x.scene.location != null && homes.contains(x.scene.location)) count.merge(x.scene.location, 1, Integer::sum);
            return count.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey)
                    .orElse(homes.isEmpty() ? null : src.places().stream().filter(pl -> "home".equals(pl.kind())).findFirst().get().id());
        }
        String placeOfKind(String... kinds) {
            if (src.places() == null) return null;
            for (String k : kinds) for (Persona.Place pl : src.places()) if (k.equals(pl.kind())) return pl.id();
            return null;
        }
        boolean hasFood(String fragment) { return foods.stream().anyMatch(f -> f.name().toLowerCase(Locale.ROOT).contains(fragment)); }
        String ensureFood(String name, double liking) {
            for (Persona.Food f : foods) if (f.name().equalsIgnoreCase(name)) return f.name();
            foods.add(new Persona.Food(name, liking));
            return name;
        }
        void addTopic(String name, String category, double valence, double self) {
            if (concepts.stream().noneMatch(c -> c.name().equals(name))) concepts.add(new Persona.Topic(name, category, valence, self));
        }
        void addMemory(String title, double valence, String person) {
            List<String> who = person != null && hasPerson(person) ? List.of(person) : List.of();
            memories.add(new Persona.Memory("added_" + memories.size(), title, src.age(), valence, 0.85, who, null, null, null, null,
                    List.of(), List.of(valence < 0 ? "what happened recently" : "the recent good news")));
        }
        Persona build() {
            return new Persona(src.id(), src.name(), src.age(), src.occupation(), src.home(), src.bio(), src.personality(), src.sensitivities(),
                    src.sleepNeedHours(), src.workGoals(), concepts, people, src.places(), foods, memories, src.links(), src.scenes(), src.days());
        }
    }

    static Comparator<Double> byDayTime(double start) { return Comparator.comparingDouble(h -> dayTime(h, start)); }
    static Map<String, Double> map(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        return m;
    }
}
