package com.neurosim.api;

import com.neurosim.persona.DayModifier;
import com.neurosim.persona.EventParser;
import com.neurosim.persona.LifeEvent;

import com.neurosim.ai.Narrator;
import com.neurosim.ai.NeuroAdvisor;
import com.neurosim.persona.LearnedLinkService;
import com.neurosim.persona.Persona;
import com.neurosim.persona.SemanticLinker;
import com.neurosim.persona.PersonaCompiler;
import com.neurosim.persona.PersonaLibrary;
import com.neurosim.persona.PersonaSimulator;
import com.neurosim.persona.Scene;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Persona Lab: run a (fictional) person through scenes and see how their thoughts change. */
@RestController
@RequestMapping("/api/personas")
public class PersonaController {
    private final NeuroAdvisor advisor;
    private final LearnedLinkService learned;

    private final com.neurosim.store.HistoryStore store;

    public PersonaController(NeuroAdvisor advisor, LearnedLinkService learned, com.neurosim.store.HistoryStore store) {
        this.store = store;
        this.advisor = advisor;
        this.learned = learned;
    }

    /** Either {@code personaId} (a bundled sample) or an inline {@code persona} (custom JSON, never stored). */
    public record SimulateRequest(String personaId, Persona persona, Scene scene, Double durationSec, Long seed,
                                  Map<String, Double> overrides, Boolean learnedLinks) {}
    public record CompareRequest(String personaId, Persona persona, Scene sceneA, Scene sceneB, String labelA, String labelB,
                                 Double durationSec, Long seed, Boolean learnedLinks) {}
    /** A day: either the name of one of the persona's day plans, or an inline plan. */
    public record DayRequest(String personaId, Persona persona, String dayName, Persona.DayPlan day, Long seed, Boolean learnedLinks) {}
    public record ValidateRequest(Persona persona) {}

    @GetMapping
    public List<Map<String, Object>> list() {
        List<Map<String, Object>> out = new ArrayList<>(PersonaLibrary.list().stream().map(PersonaController::summary).toList());
        for (Map<String, Object> row : store.listPersonas()) {
            if (!(row.get("persona") instanceof Persona sp)) continue;
            Map<String, Object> m = summary(sp);
            m.put("saved", true); m.put("baseId", row.get("baseId")); m.put("note", row.get("note")); m.put("createdAt", row.get("createdAt"));
            out.add(m);
        }
        return out;
    }

    @GetMapping("/{id}")
    public Persona get(@PathVariable String id) {
        Persona p = id.startsWith("saved-") ? store.getPersona(id) : PersonaLibrary.get(id);
        if (p == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no persona '" + id + "'");
        return p;
    }

    @PostMapping("/simulate")
    public Map<String, Object> simulate(@RequestBody SimulateRequest r, @RequestParam(defaultValue = "true") boolean record) {
        Persona p = resolve(r.personaId(), r.persona());
        Map<String, Object> out = PersonaSimulator.run(p, r.scene(), duration(r.durationSec()), r.seed() == null ? 7 : r.seed(),
                r.overrides(), links(p, r.learnedLinks()));
        out.put("learnedLinksStatus", status(p, r.learnedLinks()));
        Map<String, Object> req = request(r.personaId(), r.persona(), "scene", r.scene(), "durationSec", duration(r.durationSec()),
                "seed", r.seed() == null ? 7 : r.seed(), "learnedLinks", r.learnedLinks(), "overrides", r.overrides());
        if (record) out.put("runId", store.recordRun("scene", p, String.valueOf(out.get("sceneDescription")), req, Summaries.scene(out)));
        return out;
    }

    @PostMapping("/day")
    public Map<String, Object> day(@RequestBody DayRequest r, @RequestParam(defaultValue = "true") boolean record) {
        Persona p = resolve(r.personaId(), r.persona());
        Persona.DayPlan plan = r.day();
        if (plan == null && r.dayName() != null && p.days() != null)
            plan = p.days().stream().filter(d -> r.dayName().equals(d.name())).findFirst().orElse(null);
        if (plan == null && r.dayName() == null && p.days() != null && !p.days().isEmpty()) plan = p.days().get(0);
        if (plan == null || plan.segments() == null || plan.segments().isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "provide a day plan with at least one segment");
        if (plan.segments().size() > 10) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "at most 10 segments in a day");
        double total = 0;
        for (Persona.DaySegment sg : plan.segments()) {
            double d = sg.durationSec() == null ? 30 : sg.durationSec();
            if (d < 10 || d > 90) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "each segment needs 10–90 s");
            total += d;
        }
        if (total > 300) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a day can sample at most 300 s of thought");
        Map<String, Object> out = PersonaSimulator.runDay(p, plan, r.seed() == null ? 7 : r.seed(), links(p, r.learnedLinks()));
        out.put("learnedLinksStatus", status(p, r.learnedLinks()));
        if (record) out.put("runId", store.recordRun("day", p, plan.name(), request(r.personaId(), r.persona(), "day", plan,
                "seed", r.seed() == null ? 7 : r.seed(), "learnedLinks", r.learnedLinks()), Summaries.day(out)));
        return out;
    }

    public record WhatIfRequest(String personaId, Persona persona, String dayName, Persona.DayPlan day, Persona.DayPlan baseDay, String text,
                                List<LifeEvent> events, Double hour, String after, Long seed, Boolean learnedLinks, Boolean useModel) {}

    /** Turn typed text into events (rules first, the language model for anything the rules can't place). */
    @PostMapping("/parse-events")
    public Map<String, Object> parseEvents(@RequestBody WhatIfRequest r) {
        Persona p = resolve(r.personaId(), r.persona());
        Persona.DayPlan plan = plan(p, r.dayName(), r.day());
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> notes = new ArrayList<>();
        out.put("events", interpret(r, p, plan, notes));
        out.put("notes", notes);
        return out;
    }

    /**
     * Run the original day and the changed day (events added, removed or changed, plus any hand edits) with the same seeds,
     * and report what changed, part by part.
     */
    @PostMapping("/what-if")
    @SuppressWarnings("unchecked")
    public Map<String, Object> whatIf(@RequestBody WhatIfRequest r, @RequestParam(defaultValue = "true") boolean record) {
        Persona p = resolve(r.personaId(), r.persona());
        Persona.DayPlan plan = plan(p, r.dayName(), r.day());                 // the day as the user has it (maybe hand-edited)
        Persona.DayPlan basePlan = r.baseDay() != null ? r.baseDay() : plan;  // the original day to compare against
        validateDay(plan); validateDay(basePlan);
        List<String> notes = new ArrayList<>();
        boolean noText = r.text() == null || r.text().isBlank();
        List<LifeEvent> events = r.events() != null && (!r.events().isEmpty() || noText) ? r.events() : interpret(r, p, plan, notes);
        if (events.size() > 6) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "add at most 6 things at once");
        List<String> handEdited = handEdits(basePlan, plan);
        if (events.isEmpty() && handEdited.isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nothing to change: type something, or edit a part of the day first");
        DayModifier.Modified m = DayModifier.apply(p, plan, events);
        notes.addAll(m.notes());
        if (!handEdited.isEmpty()) notes.add(0, "Includes your edits to " + String.join(", ", handEdited.stream().map(EventParser::partName).toList()) + ".");
        Map<String, String> renamed = m.renamed();
        long seed = r.seed() == null ? 7 : r.seed();
        List<Object[]> extra = links(p, r.learnedLinks());

        // the first part that differs; everything before it is the same moment of the same day
        int firstChange = 0;
        while (firstChange < basePlan.segments().size() && firstChange < m.day().segments().size()
                && same(basePlan.segments().get(firstChange), m.day().segments().get(firstChange))) firstChange++;
        // average a few runs per side so the difference reflects the change, not one run's chance
        int runs = 3;
        List<Map<String, Object>> bases = new ArrayList<>(), mods = new ArrayList<>();
        for (int k = 0; k < runs; k++) {
            bases.add(PersonaSimulator.runDay(p, basePlan, seed + k, extra));
            mods.add(PersonaSimulator.runDay(m.persona(), m.day(), seed + k, extra));
        }
        Map<String, Object> base = bases.get(0), mod = mods.get(0);
        List<PersonaSimulator.SegmentSummary> bs = (List<PersonaSimulator.SegmentSummary>) base.get("segments");
        List<PersonaSimulator.SegmentSummary> ms = new ArrayList<>((List<PersonaSimulator.SegmentSummary>) mod.get("segments"));
        for (int i = 0; i < firstChange; i++) ms.set(i, bs.get(i));
        mod.put("segments", ms);
        Set<String> cancelled = new java.util.HashSet<>(), changed = new java.util.HashSet<>(handEdited);
        renamed.forEach((now, orig) -> (now.startsWith("✕") ? cancelled : changed).add(now));

        List<Map<String, Object>> diffs = new ArrayList<>();
        for (int i = 0; i < ms.size(); i++) {
            PersonaSimulator.SegmentSummary s = ms.get(i);
            String baseLabel = renamed.getOrDefault(s.label(), s.label());
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("label", s.label());
            if (!baseLabel.equals(s.label())) d.put("was", baseLabel);
            PersonaSimulator.SegmentSummary b = bs.stream().filter(x -> x.label().equals(baseLabel)).findFirst().orElse(null);
            d.put("added", b == null);
            d.put("cancelled", cancelled.contains(s.label()));
            d.put("changed", changed.contains(s.label()));
            d.put("beforeChange", i < firstChange);
            // 3-run averages for the before/after bars (part i before the change is identical by construction)
            boolean pre = i < firstChange;
            d.put("afterPositive", pre ? s.positiveShare() : avg(mods, s.label(), PersonaSimulator.SegmentSummary::positiveShare));
            d.put("afterNegative", pre ? s.negativeShare() : avg(mods, s.label(), PersonaSimulator.SegmentSummary::negativeShare));
            if (b != null) {
                d.put("beforePositive", pre ? b.positiveShare() : avg(bases, baseLabel, PersonaSimulator.SegmentSummary::positiveShare));
                d.put("beforeNegative", pre ? b.negativeShare() : avg(bases, baseLabel, PersonaSimulator.SegmentSummary::negativeShare));
            }
            if (b != null) {
                boolean before = i < firstChange;
                d.put("positiveShare", before ? 0.0 : avg(mods, s.label(), PersonaSimulator.SegmentSummary::positiveShare) - avg(bases, baseLabel, PersonaSimulator.SegmentSummary::positiveShare));
                d.put("negativeShare", before ? 0.0 : avg(mods, s.label(), PersonaSimulator.SegmentSummary::negativeShare) - avg(bases, baseLabel, PersonaSimulator.SegmentSummary::negativeShare));
                d.put("memoryShare", before ? 0.0 : avg(mods, s.label(), PersonaSimulator.SegmentSummary::memoryShare) - avg(bases, baseLabel, PersonaSimulator.SegmentSummary::memoryShare));
                // standard error of the difference in mood shares: changes smaller than ~2× this are within run-to-run chance
                d.put("noise", before ? 0.0 : Math.sqrt((sq(bases, baseLabel) + sq(mods, s.label())) / runs));
                Map<String, Double> chem = new LinkedHashMap<>();
                for (String k : s.chemistry().keySet())
                    chem.put(k, before ? 0.0 : avg(mods, s.label(), x -> x.chemistry().getOrDefault(k, 0.0)) - avg(bases, baseLabel, x -> x.chemistry().getOrDefault(k, 0.0)));
                d.put("chemistry", chem);
                List<String> st = s.themes().stream().map(PersonaSimulator.Theme::name).toList(), bt = b.themes().stream().map(PersonaSimulator.Theme::name).toList();
                d.put("newThemes", st.stream().filter(t -> !bt.contains(t)).toList());
                d.put("goneThemes", bt.stream().filter(t -> !st.contains(t)).toList());
            }
            diffs.add(d);
        }
        if (firstChange > 0 && firstChange < m.day().segments().size())
            notes.add("Parts before " + DayModifier.clockOf(m.day().segments().get(firstChange).scene())
                    + " happen before anything changes, so they are shown exactly as in the original day.");
        notes.add("Differences are averaged over " + runs + " runs of each day (seeds " + seed + "–" + (seed + runs - 1) + ").");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("events", m.applied());
        out.put("notes", notes);
        out.put("addedParts", m.addedParts());
        out.put("handEdited", handEdited);
        out.put("baseline", base);
        out.put("modified", mod);
        out.put("modifiedDay", m.day());
        out.put("modifiedPersona", m.persona());
        out.put("diffs", diffs);
        String what = String.join(" + ", m.applied().stream().map(LifeEvent::label).toList());
        if (!handEdited.isEmpty()) what = (what.isEmpty() ? "" : what + " + ") + "hand edits";
        if (record) out.put("runId", store.recordRun("what-if", p, basePlan.name() + " + " + what,
                request(r.personaId(), r.persona(), "day", plan, "baseDay", handEdited.isEmpty() ? null : basePlan, "events", m.applied(),
                        "seed", seed, "learnedLinks", r.learnedLinks()), Summaries.whatIf(out)));
        return out;
    }

    /** Labels of parts the user edited by hand (same label in both days, different scene). */
    private static List<String> handEdits(Persona.DayPlan base, Persona.DayPlan edited) {
        if (base == edited) return List.of();
        List<String> out = new ArrayList<>();
        for (Persona.DaySegment s : edited.segments()) {
            Persona.DaySegment b = base.segments().stream().filter(x -> x.label().equals(s.label())).findFirst().orElse(null);
            if (b == null || !same(b, s)) out.add(s.label());
        }
        return out;
    }

    private static void validateDay(Persona.DayPlan plan) {
        if (plan == null || plan.segments() == null || plan.segments().isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "provide a day plan with at least one segment");
        if (plan.segments().size() > 10) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "at most 10 segments in a day");
        double total = 0;
        for (Persona.DaySegment sg : plan.segments()) {
            double d = sg.durationSec() == null ? 30 : sg.durationSec();
            if (d < 10 || d > 90) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "each segment needs 10–90 s");
            total += d;
        }
        if (total > 300) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "a day can sample at most 300 s of thought");
    }

    /** Sample variance (across runs) of a part's positive-minus-negative share. */
    @SuppressWarnings("unchecked")
    private static double sq(List<Map<String, Object>> runs, String label) {
        List<Double> xs = new ArrayList<>();
        for (Map<String, Object> run : runs)
            for (PersonaSimulator.SegmentSummary s : (List<PersonaSimulator.SegmentSummary>) run.get("segments"))
                if (s.label().equals(label)) xs.add(s.positiveShare() - s.negativeShare());
        if (xs.size() < 2) return 0;
        double m = xs.stream().mapToDouble(x -> x).average().orElse(0);
        return xs.stream().mapToDouble(x -> (x - m) * (x - m)).sum() / (xs.size() - 1);
    }

    private static boolean same(Persona.DaySegment a, Persona.DaySegment b) {
        Scene sa = a.scene() == null ? null : a.scene().normalized(), sb = b.scene() == null ? null : b.scene().normalized();
        return a.label().equals(b.label()) && java.util.Objects.equals(sa, sb);
    }

    @SuppressWarnings("unchecked")
    private static double avg(List<Map<String, Object>> runs, String label, java.util.function.ToDoubleFunction<PersonaSimulator.SegmentSummary> f) {
        double sum = 0; int n = 0;
        for (Map<String, Object> run : runs)
            for (PersonaSimulator.SegmentSummary s : (List<PersonaSimulator.SegmentSummary>) run.get("segments"))
                if (s.label().equals(label)) { sum += f.applyAsDouble(s); n++; }
        return n == 0 ? 0 : sum / n;
    }

    private List<LifeEvent> interpret(WhatIfRequest r, Persona p, Persona.DayPlan plan, List<String> notes) {
        if (r.text() == null || r.text().isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "type what to add to their day");
        if (r.text().length() > 500) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "keep it under 500 characters");
        List<LifeEvent> parsed = new ArrayList<>(EventParser.parseAll(r.text(), p, plan));
        boolean useModel = r.useModel() == null || r.useModel();
        for (int i = 0; i < parsed.size(); i++) {
            LifeEvent e = parsed.get(i);
            if (!"custom".equals(e.kind()) || !useModel) continue;
            List<LifeEvent> llm = advisor.interpretEvents(e.text(), eventContext(p, plan));
            LifeEvent fixed = llm == null ? null : llm.stream().map(x -> clean(x, e, p, plan)).filter(x -> x != null).findFirst().orElse(null);
            if (fixed != null) { parsed.set(i, fixed); notes.add("The local model read “" + e.text() + "” as: " + fixed.label() + " (" + fixed.kind() + ")."); }
        }
        // the placement selector overrides whatever the text said
        if (r.hour() != null || r.after() != null)
            parsed.replaceAll(e -> "life".equals(e.kind()) || e.editsExistingPart() ? e : e.withPlacement(r.hour(), r.after()));
        return parsed;
    }

    /** Never trust model output blindly: keep only kinds, people, parts and ranges the simulator understands. */
    private static LifeEvent clean(LifeEvent x, LifeEvent orig, Persona p, Persona.DayPlan plan) {
        if (x == null || x.kind() == null || !LifeEvent.KINDS.contains(x.kind()) || "custom".equals(x.kind())) return null;
        Double hour = x.hour() == null ? orig.hour() : Math.max(0, Math.min(23.99, x.hour()));
        String after = x.after() != null && plan.segments().stream().anyMatch(s -> s.label().equals(x.after())) ? x.after() : orig.after();
        String person = x.person();
        if (person != null && person.length() > 40) person = null;
        Double intensity = x.intensity() == null ? null : Math.max(0, Math.min(1, x.intensity()));
        Double valence = x.valence() == null ? null : Math.max(-1, Math.min(1, x.valence()));
        Double mins = x.durationMin() == null ? null : Math.max(5, Math.min(240, x.durationMin()));
        String label = x.label() == null || x.label().isBlank() ? orig.label() : x.label().substring(0, Math.min(40, x.label().length()));
        String food = x.food() != null && x.food().length() > 40 ? null : x.food();
        if (x.editsExistingPart()) {
            String target = x.target() == null ? null : plan.segments().stream().map(Persona.DaySegment::label)
                    .filter(l -> l.equalsIgnoreCase(x.target()) || EventParser.partName(l).equalsIgnoreCase(EventParser.partName(x.target()))).findFirst().orElse(null);
            if (target == null) return null;
            if ("cancel".equals(x.kind())) return LifeEvent.cancel(orig.text(), target, "Cancel: " + EventParser.partName(target));
            LifeEvent.PartChange c = x.change();
            if (c == null) return null;
            Double o = c.outcome() == null ? null : Math.max(-1, Math.min(1, c.outcome()));
            Double h = c.hour() == null ? null : Math.max(0, Math.min(23.99, c.hour()));
            String wx = c.weather() != null && List.of("sunny", "cloudy", "rain", "storm", "snow", "fog").contains(c.weather()) ? c.weather() : null;
            String act = c.activity() != null && Scene.ACTIVITIES.contains(c.activity()) ? c.activity() : null;
            String loc = c.location() != null && p.places() != null && p.places().stream().anyMatch(pl -> pl.id().equals(c.location())) ? c.location() : null;
            List<String> addP = c.addPeople() == null ? null : c.addPeople().stream().filter(s -> s != null && s.length() <= 40).limit(4).toList();
            List<String> remP = c.removePeople() == null ? null : c.removePeople().stream().filter(s -> s != null && s.length() <= 40).limit(4).toList();
            String f = c.food() != null && c.food().length() <= 40 ? c.food() : null;
            LifeEvent.PartChange safe = new LifeEvent.PartChange(h, addP, remP, c.alone(), loc, f, wx, act, o);
            if (safe.isEmpty()) return null;
            return LifeEvent.change(orig.text(), target, safe, EventParser.partName(target) + ": " + EventParser.describe(safe, p));
        }
        return new LifeEvent(orig.text(), x.kind(), hour, after, mins, intensity, valence, person, food,
                "life".equals(x.kind()) ? "life" : "day", label);
    }

    private static String eventContext(Persona p, Persona.DayPlan plan) {
        StringBuilder sb = new StringBuilder("<person>").append(p.name()).append(", ").append(p.age()).append(", ").append(p.occupation()).append("</person>\n<people>");
        if (p.people() != null) p.people().forEach(x -> sb.append(x.id()).append(" = ").append(x.name()).append(" (").append(x.relation()).append("); "));
        sb.append("</people>\n<places>");
        if (p.places() != null) p.places().forEach(x -> sb.append(x.id()).append(" = ").append(x.name()).append("; "));
        sb.append("</places>\n<day_parts>");
        plan.segments().forEach(s -> sb.append(s.label()).append(" @ ").append(s.scene() == null ? "?" : s.scene().hour()).append("h; "));
        return sb.append("</day_parts>").toString();
    }

    private static Persona.DayPlan plan(Persona p, String dayName, Persona.DayPlan given) {
        Persona.DayPlan plan = given;
        if (plan == null && p.days() != null)
            plan = p.days().stream().filter(d -> dayName == null || dayName.equals(d.name())).findFirst().orElse(null);
        if (plan == null || plan.segments() == null || plan.segments().isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "this persona has no day to change");
        return plan;
    }

    public record SaveRequest(Persona persona, String baseId, String note) {}

    /** Keep a persona version (e.g. with a what-if made part of their life) in the local database. */
    @PostMapping("/saved")
    public Map<String, Object> save(@RequestBody SaveRequest r) {
        if (r == null || r.persona() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "provide the persona to save");
        List<String> errors = PersonaLibrary.validate(r.persona());
        if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid persona: " + String.join("; ", errors));
        String note = r.note() == null ? null : r.note().substring(0, Math.min(300, r.note().length()));
        Persona saved = store.savePersona(r.persona(), r.baseId(), note);
        Map<String, Object> m = summary(saved);
        m.put("saved", true); m.put("baseId", r.baseId()); m.put("note", note);
        return m;
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/saved/{id}")
    public Map<String, Object> deleteSaved(@PathVariable String id) {
        if (!store.deletePersona(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no saved persona '" + id + "'");
        return Map.of("deleted", id);
    }

    private static Map<String, Object> request(String personaId, Persona inline, Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (personaId != null) m.put("personaId", personaId);
        if (inline != null) m.put("persona", inline);
        for (int i = 0; i + 1 < kv.length; i += 2) if (kv[i + 1] != null) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @PostMapping("/narrate")
    public NeuroAdvisor.Answer narrate(@RequestBody Narrator.Request r, @RequestParam(required = false) Long runId,
                                       @RequestParam(required = false) String part) {
        if (r == null || r.thoughts() == null || r.thoughts().isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "provide the thought sequence to narrate");
        if (r.thoughts().size() > 400) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "too many thoughts");
        NeuroAdvisor.Answer a = advisor.narrate(r);
        if (runId != null && a.answer() != null) store.recordNarration(runId, part, a.answer(), a.model() == null ? a.mode() : a.model());
        return a;
    }

    @GetMapping("/{id}/learned-links")
    public Map<String, Object> learnedLinks(@PathVariable String id) {
        Persona p = get(id);
        LearnedLinkService.Result res = learned.linksFor(p);
        return Map.of("status", res.status(), "links", res.links());
    }

    private List<Object[]> links(Persona p, Boolean use) {
        return use != null && use ? SemanticLinker.asLinks(learned.linksFor(p).links()) : List.of();
    }

    private String status(Persona p, Boolean use) {
        return use != null && use ? learned.linksFor(p).status() : "off";
    }

    @PostMapping("/compare")
    @SuppressWarnings("unchecked")
    public Map<String, Object> compare(@RequestBody CompareRequest r, @RequestParam(defaultValue = "true") boolean record) {
        Persona p = resolve(r.personaId(), r.persona());
        double d = duration(r.durationSec());
        long seed = r.seed() == null ? 7 : r.seed();
        List<Object[]> extra = links(p, r.learnedLinks());
        Map<String, Object> a = PersonaSimulator.run(p, r.sceneA(), d, seed, null, extra);
        Map<String, Object> b = PersonaSimulator.run(p, r.sceneB(), d, seed, null, extra);
        Map<String, Object> ma = (Map<String, Object>) a.get("metrics"), mb = (Map<String, Object>) b.get("metrics");
        Map<String, Double> delta = new LinkedHashMap<>();
        for (String k : ma.keySet())
            if (ma.get(k) instanceof Number x && mb.get(k) instanceof Number y) delta.put(k, y.doubleValue() - x.doubleValue());
        Set<String> memA = titles(a), memB = titles(b);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("labelA", r.labelA() == null ? "Scene A" : r.labelA());
        out.put("labelB", r.labelB() == null ? "Scene B" : r.labelB());
        out.put("a", a);
        out.put("b", b);
        out.put("delta", delta);
        out.put("memoriesOnlyInA", memA.stream().filter(t -> !memB.contains(t)).toList());
        out.put("memoriesOnlyInB", memB.stream().filter(t -> !memA.contains(t)).toList());
        out.put("memoriesInBoth", memA.stream().filter(memB::contains).toList());
        if (record) out.put("runId", store.recordRun("compare", p, out.get("labelA") + " vs " + out.get("labelB"),
                request(r.personaId(), r.persona(), "sceneA", r.sceneA(), "sceneB", r.sceneB(), "labelA", out.get("labelA"), "labelB", out.get("labelB"),
                        "durationSec", d, "seed", seed, "learnedLinks", r.learnedLinks()), Summaries.compare(out)));
        return out;
    }

    @PostMapping("/validate")
    public Map<String, Object> validate(@RequestBody ValidateRequest r) {
        List<String> errors = PersonaLibrary.validate(r.persona());
        List<String> warnings = new ArrayList<>();
        if (errors.isEmpty()) warnings.addAll(PersonaCompiler.compile(r.persona(), null, 60).warnings());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("valid", errors.isEmpty());
        out.put("errors", errors);
        out.put("warnings", warnings);
        if (r.persona() != null) out.put("summary", summary(r.persona()));
        return out;
    }

    private Persona resolve(String id, Persona inline) {
        if (inline != null) {
            List<String> errors = PersonaLibrary.validate(inline);
            if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid persona: " + String.join("; ", errors));
            return inline;
        }
        Persona p = id == null ? null : id.startsWith("saved-") ? store.getPersona(id) : PersonaLibrary.get(id);
        if (p == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "provide a known personaId or an inline persona");
        return p;
    }

    private static double duration(Double d) {
        double v = d == null ? 60 : d;
        if (v < 10 || v > 180) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "durationSec must be in [10, 180]");
        return v;
    }

    @SuppressWarnings("unchecked")
    private static Set<String> titles(Map<String, Object> run) {
        return ((List<PersonaSimulator.MemorySurfaced>) run.get("memoriesSurfaced")).stream()
                .map(PersonaSimulator.MemorySurfaced::title).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    private static Map<String, Object> summary(Persona p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.id());
        m.put("name", p.name());
        m.put("age", p.age());
        m.put("occupation", p.occupation());
        m.put("bio", p.bio());
        m.put("people", p.people() == null ? 0 : p.people().size());
        m.put("places", p.places() == null ? 0 : p.places().size());
        m.put("memories", p.memories() == null ? 0 : p.memories().size());
        m.put("scenes", p.scenes() == null ? List.of() : p.scenes().stream().map(Persona.ScenePreset::name).toList());
        m.put("days", p.days() == null ? List.of() : p.days().stream().map(Persona.DayPlan::name).toList());
        return m;
    }
}
