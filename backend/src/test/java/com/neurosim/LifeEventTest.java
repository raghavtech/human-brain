package com.neurosim;

import com.neurosim.persona.DayModifier;
import com.neurosim.persona.EventParser;
import com.neurosim.persona.LifeEvent;
import com.neurosim.persona.Persona;
import com.neurosim.persona.PersonaLibrary;
import com.neurosim.persona.Scene;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** "Add something to their day": text → events → a changed day, run against the original. Offline. */
@SpringBootTest(properties = "neurosim.ai.enabled=false")
@AutoConfigureMockMvc
class LifeEventTest {

    @Autowired MockMvc mvc;

    private static Persona leo() { return PersonaLibrary.get("leo"); }
    private static Persona.DayPlan day(Persona p) { return p.days().get(0); }

    @Test
    void parsesTheExamplePhrases() {
        Persona p = leo();
        LifeEvent cardio = EventParser.parse("a 1hr cardio in the evening", p, day(p));
        assertEquals("exercise", cardio.kind());
        assertEquals(60.0, cardio.durationMin());
        assertNotNull(cardio.hour());
        assertTrue(cardio.hour() >= 17 && cardio.hour() <= 20);

        LifeEvent walk = EventParser.parse("30 min walk with a friend in the evening", p, day(p));
        assertEquals("walk", walk.kind());
        assertEquals(30.0, walk.durationMin());
        assertNotNull(walk.person());

        assertEquals("meal", EventParser.parse("a nutritious meal for dinner", p, day(p)).kind());
        LifeEvent call = EventParser.parse("phone call from mum", p, day(p));
        assertEquals("call", call.kind());
        assertEquals("mum", call.person());
        assertEquals("news", EventParser.parse("sad news at 3pm", p, day(p)).kind());
        assertTrue(EventParser.parse("sad news at 3pm", p, day(p)).valence() < 0);
        assertEquals("skip_meal", EventParser.parse("missed breakfast", p, day(p)).kind());
        assertEquals("skip_caffeine", EventParser.parse("no morning coffee", p, day(p)).kind());
        assertEquals("life", EventParser.parse("he got dumped and broke up with his girlfriend", p, day(p)).kind());
        assertEquals(15.0, EventParser.parse("sad news at 3pm", p, day(p)).hour());
    }

    @Test
    void placesAfterANamedPartOfTheDay() {
        Persona p = leo();
        LifeEvent e = EventParser.parse("a call from Mateus after the exam", p, day(p));
        assertEquals("call", e.kind());
        assertEquals("mateus", e.person());
        assertEquals("09:30 · The exam", e.after());

        // the "after …" phrase places the event; it must not decide what the event is
        LifeEvent ask = EventParser.parse("Inês asked him out after football", p, day(p));
        assertEquals("19:00 · Football with Dan", ask.after());
        assertNotEquals("exercise", ask.kind());

        DayModifier.Modified m = DayModifier.apply(p, day(p), List.of(e));
        List<String> labels = m.day().segments().stream().map(Persona.DaySegment::label).toList();
        int exam = labels.indexOf("09:30 · The exam");
        assertTrue(labels.get(exam + 1).startsWith("＋ 10:15"), labels.toString());
    }

    @Test
    void mealBeforeAPartLandsOnTheNearbyMeal() {
        Persona maya = PersonaLibrary.get("maya");
        Persona.DayPlan d = maya.days().get(0);
        LifeEvent e = EventParser.parse("a nutritious meal before the bus", maya, d);
        assertEquals("meal", e.kind());
        assertEquals(19.0, e.hour());                                   // 30 min before the 19:30 bus
        DayModifier.Modified m = DayModifier.apply(maya, d, List.of(e));
        Scene dinner = m.day().segments().stream().filter(s -> s.label().contains("Dinner")).findFirst().orElseThrow().scene();
        Scene bus = m.day().segments().stream().filter(s -> s.label().contains("Bus to work")).findFirst().orElseThrow().scene();
        assertTrue(dinner.food().startsWith("a nutritious"), dinner.food());
        assertNull(bus.food());
    }

    @Test
    void exerciseLeavesALingeringCalmThatFades() {
        Persona p = leo();
        LifeEvent run = EventParser.parse("a 1 hour run at 17:00", p, day(p));
        DayModifier.Modified m = DayModifier.apply(p, day(p), List.of(run));
        assertEquals(7, m.day().segments().size());
        Scene football = m.day().segments().stream().filter(s -> s.label().contains("Football")).findFirst().orElseThrow().scene();
        Scene late = m.day().segments().stream().filter(s -> s.label().contains("Late night")).findFirst().orElseThrow().scene();
        double c19 = cortisolAdj(football), c23 = cortisolAdj(late);
        assertTrue(c19 < 0 && c23 < 0, "both after the run should be calmer");
        assertTrue(Math.abs(c19) > Math.abs(c23), "and the calm fades over the hours");
        // parts before the run are untouched
        Scene exam = m.day().segments().stream().filter(s -> s.label().contains("exam")).findFirst().orElseThrow().scene();
        assertEquals(0.0, cortisolAdj(exam));
    }

    @Test
    void deceasedPeopleCannotCall() {
        Persona h = PersonaLibrary.get("harold");
        LifeEvent e = new LifeEvent("a call from Margaret", "call", 19.0, null, 20.0, null, null, "margaret", null, "day", "Call from Margaret");
        DayModifier.Modified m = DayModifier.apply(h, h.days().get(0), List.of(e));
        assertTrue(m.applied().isEmpty());
        assertTrue(m.notes().get(0).contains("died"));
    }

    @Test
    void missedBreakfastMakesTheMorningHungry() {
        Persona h = PersonaLibrary.get("harold");
        Persona.DayPlan d = h.days().get(0);
        DayModifier.Modified m = DayModifier.apply(h, d, EventParser.parseAll("skipped breakfast", h, d));
        Scene breakfast = m.day().segments().get(1).scene().normalized();
        assertNull(breakfast.food());
        assertTrue(breakfast.hoursSinceMeal() > d.segments().get(1).scene().normalized().hoursSinceMeal());
    }

    @Test
    void whatIfEndpointComparesTheTwoDays() throws Exception {
        mvc.perform(post("/api/personas/what-if").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personaId\":\"leo\",\"text\":\"sad news at 3pm; a call from mum at 8pm\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events", hasSize(2)))
                .andExpect(jsonPath("$.addedParts", hasSize(2)))
                .andExpect(jsonPath("$.baseline.segments", hasSize(6)))
                .andExpect(jsonPath("$.modified.segments", hasSize(8)))
                .andExpect(jsonPath("$.diffs[?(@.added == true)]", hasSize(2)));
    }

    @Test
    void placementSelectorOverridesTheText() throws Exception {
        mvc.perform(post("/api/personas/parse-events").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personaId\":\"leo\",\"text\":\"a nap\",\"after\":\"13:00 · Pizza with Dan\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events[0].kind").value("nap"))
                .andExpect(jsonPath("$.events[0].after").value("13:00 · Pizza with Dan"));
    }

    @Test
    void parsesRemovalsAndChanges() {
        Persona p = leo();
        Persona.DayPlan d = day(p);
        LifeEvent off = EventParser.parse("football is cancelled", p, d);
        assertEquals("cancel", off.kind());
        assertEquals("19:00 · Football with Dan", off.target());

        LifeEvent noDan = EventParser.parse("Dan can't make pizza", p, d);
        assertEquals("change", noDan.kind());
        assertEquals(List.of("dan"), noDan.change().removePeople());

        LifeEvent bad = EventParser.parse("the exam goes badly", p, d);
        assertEquals("change", bad.kind());
        assertTrue(bad.change().outcome() < 0);

        assertEquals("rain", EventParser.parse("pizza with Dan in the rain", p, d).change().weather());
        assertEquals(14.5, EventParser.parse("move the pizza to 14:30", p, d).change().hour());
        assertEquals(List.of("ines"), EventParser.parse("Inês joins the library revision", p, d).change().addPeople());

        // additions are still additions
        Persona maya = PersonaLibrary.get("maya");
        assertEquals("meal", EventParser.parse("a nutritious meal for dinner", maya, maya.days().get(0)).kind());
        assertEquals("call", EventParser.parse("phone call from Sam", maya, maya.days().get(0)).kind());
        Persona h = PersonaLibrary.get("harold");
        assertEquals("walk", EventParser.parse("30 min walk with a friend in the evening", h, h.days().get(0)).kind());
        LifeEvent alone = EventParser.parse("Maya has dinner alone", maya, maya.days().get(0));
        assertEquals("change", alone.kind());
        assertEquals(Boolean.TRUE, alone.change().alone());
    }

    @Test
    void cancellingAndChangingRewriteThoseParts() {
        Persona p = leo();
        Persona.DayPlan d = day(p);
        DayModifier.Modified m = DayModifier.apply(p, d, EventParser.parseAll("football is cancelled; the exam goes badly; move the pizza to 14:30", p, d));
        assertEquals(3, m.applied().size());
        List<String> labels = m.day().segments().stream().map(Persona.DaySegment::label).toList();
        assertEquals(6, labels.size());
        Persona.DaySegment football = m.day().segments().stream().filter(s -> s.label().startsWith("✕")).findFirst().orElseThrow();
        assertEquals("rest", football.scene().normalized().activity());
        assertTrue(football.scene().normalized().people().isEmpty());
        assertEquals("19:00 · Football with Dan", m.renamed().get(football.label()));
        assertTrue(labels.get(2).startsWith("✎ 14:30 · Pizza with Dan"), labels.toString());
        // a bad exam lingers into later parts, fading
        Scene pizza = m.day().segments().get(2).scene().normalized();
        Scene late = m.day().segments().get(5).scene().normalized();
        double c1 = lingering(pizza), c2 = lingering(late);
        assertTrue(c1 > 0 && c2 > 0 && c1 > c2, c1 + " vs " + c2);
    }

    @Test
    void whatIfReportsCancelledPartsAgainstTheOriginal() throws Exception {
        mvc.perform(post("/api/personas/what-if").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personaId\":\"leo\",\"text\":\"football is cancelled\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events[0].kind").value("cancel"))
                .andExpect(jsonPath("$.diffs[4].cancelled").value(true))
                .andExpect(jsonPath("$.diffs[4].was").value("19:00 · Football with Dan"))
                .andExpect(jsonPath("$.diffs[4].positiveShare").isNumber())
                .andExpect(jsonPath("$.diffs[3].beforeChange").value(true));
    }

    @Test
    void handEditsAreComparedWithTheOriginalDay() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();
        Persona p = leo();
        Persona.DayPlan d = day(p);
        Persona.DaySegment exam = d.segments().get(1);
        Scene s = exam.scene();
        Scene stormy = new Scene(s.location(), s.people(), s.season(), "storm", s.temperatureC(), s.hour(), s.hoursSinceMeal(), s.food(),
                s.noise(), s.activity(), s.sleepHours(), s.caffeine(), s.events());
        List<Persona.DaySegment> segs = new java.util.ArrayList<>(d.segments());
        segs.set(1, new Persona.DaySegment(exam.label(), exam.durationSec(), stormy));
        Persona.DayPlan edited = new Persona.DayPlan(d.name(), d.description(), segs);
        String body = "{\"personaId\":\"leo\",\"events\":[],\"day\":" + json.writeValueAsString(edited) + ",\"baseDay\":" + json.writeValueAsString(d) + "}";
        mvc.perform(post("/api/personas/what-if").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.handEdited", contains("09:30 · The exam")))
                .andExpect(jsonPath("$.diffs[0].beforeChange").value(true))
                .andExpect(jsonPath("$.diffs[1].changed").value(true))
                .andExpect(jsonPath("$.diffs[1].beforeChange").value(false));
    }

    private static double lingering(Scene s) {
        return s.adjustments().stream().filter(a -> a.label().startsWith("Still thinking"))
                .mapToDouble(a -> a.deltas().getOrDefault("cortisol", 0.0)).sum();
    }

    private static double cortisolAdj(Scene s) {
        return s.normalized().adjustments().stream().filter(a -> a.label().startsWith("After the"))
                .mapToDouble(a -> a.deltas().getOrDefault("cortisol", 0.0)).sum();
    }
}
