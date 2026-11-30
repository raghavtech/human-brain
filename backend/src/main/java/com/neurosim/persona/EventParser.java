package com.neurosim.persona;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fast, deterministic interpretation of everyday phrases into {@link LifeEvent}s. Anything it cannot
 * classify comes back as kind {@code custom}, so a language model can take over (see EventInterpreter).
 */
public final class EventParser {
    private EventParser() {}

    private static final Pattern CLOCK = Pattern.compile("\\b(?:at\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)\\b");
    private static final Pattern CLOCK24 = Pattern.compile("\\b(?:at\\s+)?([01]?\\d|2[0-3]):(\\d{2})\\b");
    private static final Pattern HOURS = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:h|hr|hrs|hour|hours)\\b");
    private static final Pattern MINUTES = Pattern.compile("(\\d+)\\s*(?:m|min|mins|minute|minutes)\\b");
    private static final Pattern BEFORE = Pattern.compile("\\bbefore\\s+(?:the\\s+|my\\s+|her\\s+|his\\s+|their\\s+)?([a-z][a-z\\s'-]{2,40})");
    private static final Pattern AFTER = Pattern.compile("\\bafter\\s+(?:the\\s+|my\\s+|her\\s+|his\\s+|their\\s+)?([a-z][a-z\\s'-]{2,40})");

    public static List<LifeEvent> parseAll(String text, Persona p, Persona.DayPlan day) {
        List<LifeEvent> out = new ArrayList<>();
        for (String clause : text.split("[;\\n]|,\\s*(?:and\\s+)?|\\s+then\\s+"))
            if (!clause.isBlank()) out.add(parse(clause.trim(), p, day));
        return out;
    }

    public static LifeEvent parse(String raw, Persona p, Persona.DayPlan day) {
        String t = " " + raw.toLowerCase(Locale.ROOT).replace('’', '\'') + " ";
        Double hour = hour(t, p, day);
        String after = afterPart(t, day);
        Double before = after == null ? beforeHour(t, day) : null;
        if (hour == null && before != null) hour = before;
        Double minutes = minutes(t);
        String person = person(t, p);
        String food = food(t, p);
        // classify on what happens, not on the part of the day it follows ("asked him out after football" is not exercise)
        if (after != null) t = AFTER.matcher(t).replaceFirst(" ") + " ";
        if (before != null) t = BEFORE.matcher(t).replaceFirst(" ") + " ";

        // ---- life events (no time of day → they change the whole life, not one moment)
        boolean timed = hour != null || after != null || has(t, "today", "this morning", "this evening", "tonight", "this afternoon");
        if (!timed && has(t, "lost her job", "lost his job", "lost their job", "lost my job", "lost the job", "got fired", "laid off", "broke up",
                "divorce", "passed away", "got promoted", "promotion", "new job", "got engaged", "got married", "pregnant", "moved house",
                "moved home", "retired", "graduated", "diagnosed", "adopted"))
            return ev(raw, "life", null, null, null, 0.85, sentiment(t), person, null, "life", lifeLabel(raw));

        if (has(t, "skip", "skipped", "missed", " no ", "without", "didn't have", "did not have", "forgot")) {
            if (has(t, "coffee", "caffeine", "espresso", "latte"))
                return ev(raw, "skip_caffeine", hour, after, null, null, null, null, null, "day", "No morning coffee");
            if (has(t, "breakfast", "lunch", "dinner", "meal", "eat"))
                return ev(raw, "skip_meal", hour == null ? mealHour(t, p, day) : hour, after, null, null, null, null, null, "day", "Missed " + mealWord(t));
        }
        // ---- removing or changing a part of the day that is already planned
        LifeEvent edit = editOfPart(raw, t, hour, p, day);
        if (edit != null) return edit;

        if (has(t, "cardio", "run ", "running", "jog", "gym", "hiit", "spin", "workout", "work out", "swim", "cycling", "cycle ", "bike ride", "football", "tennis", "yoga")) {
            double intensity = has(t, "yoga", "stretch") ? 0.35 : has(t, "hiit", "cardio", "run ", "running", "spin") ? 0.85 : 0.65;
            return ev(raw, "exercise", hour, after, minutes == null ? 60.0 : minutes, intensity, null, person, null, "day", label(raw, "Exercise"));
        }
        if (has(t, "walk", "stroll", "hike", "hiking"))
            return ev(raw, "walk", hour, after, minutes == null ? 30.0 : minutes, 0.4, null, person, null, "day", label(raw, "Walk"));
        if (has(t, "coffee", "espresso", "latte", "caffeine") && !has(t, "coffee with"))
            return ev(raw, "caffeine", hour, after, null, null, null, null, food, "day", "Coffee");
        if (has(t, "nap", "lie down"))
            return ev(raw, "nap", hour, after, minutes == null ? 30.0 : minutes, null, null, null, null, "day", "Nap");
        if (has(t, " news", "message from", "email from", "letter from", "text from") && !has(t, "call")) {
            double v = sentiment(t);
            return ev(raw, "news", hour, after, null, 0.8, v == 0 ? -0.6 : v, person, null, "day", label(raw, v > 0 ? "Good news" : "Bad news"));
        }
        if (has(t, "call", "phone", "facetime", "video chat", "rang"))
            return ev(raw, "call", hour, after, minutes == null ? 20.0 : minutes, null, null, person, null, "day", label(raw, "Phone call"));
        if (has(t, "visit", "comes over", "came over", "drop by", "dropped by", "coffee with", "dinner with", "lunch with") && person != null)
            return ev(raw, "visit", hour, after, minutes == null ? 60.0 : minutes, null, null, person, food, "day", label(raw, "Visit"));
        if (has(t, "breakfast", "lunch", "dinner", "meal", "snack", "eat", "salad", "soup", "food", "nutritious", "healthy")) {
            String f = food != null ? food : has(t, "nutritious", "healthy", "balanced", "home-cooked", "home cooked") ? "a nutritious " + mealWord(t) : "a " + mealWord(t);
            return ev(raw, "meal", hour == null ? mealHour(t, p, day) : hour, after, null, null, null, person, f, "day", label(raw, "Meal"));
        }
        if (has(t, "argument", "fight with", "row with", "criticised", "criticized", "yelled", "shouted"))
            return ev(raw, "news", hour, after, null, 0.8, -0.7, person, null, "day", label(raw, "Argument"));
        return ev(raw, "custom", hour, after, minutes, null, null, person, food, "day", label(raw, "Event"));
    }

    // ---------------------------------------------------------------------------------------------------------

    static Double hour(String t, Persona p, Persona.DayPlan day) {
        Matcher m = CLOCK.matcher(t);
        if (m.find()) {
            int h = Integer.parseInt(m.group(1)) % 12;
            if (m.group(3).startsWith("p")) h += 12;
            return h + (m.group(2) == null ? 0 : Integer.parseInt(m.group(2)) / 60.0);
        }
        m = CLOCK24.matcher(t);
        if (m.find()) return Integer.parseInt(m.group(1)) + Integer.parseInt(m.group(2)) / 60.0;
        if (has(t, "early morning", "at dawn", "sunrise")) return wakeHour(day, 6.5);
        if (has(t, "morning", "on waking", "when she wakes", "when he wakes", "when they wake", "wake up")) return wakeHour(day, 8.0);
        if (has(t, "noon", "midday", "lunchtime")) return 12.5;
        if (has(t, "afternoon")) return 15.0;
        if (has(t, "after work")) return 18.0;
        if (has(t, "evening", "tonight")) return 19.0;
        if (has(t, "before bed", "bedtime", "late at night", "midnight")) return 22.5;
        if (has(t, " night")) return 21.5;
        return null;
    }

    /** The first part of the day if it is a wake-up (night-shift workers wake in the afternoon). */
    static double wakeHour(Persona.DayPlan day, double fallback) {
        if (day != null && day.segments() != null && !day.segments().isEmpty()) {
            Persona.DaySegment first = day.segments().get(0);
            if (first.label() != null && first.label().toLowerCase(Locale.ROOT).contains("wak") && first.scene() != null && first.scene().hour() != null)
                return first.scene().hour();
        }
        return fallback;
    }

    static double mealHour(String t, Persona p, Persona.DayPlan day) {
        if (has(t, "breakfast")) return wakeHour(day, 8.0) + 0.5;
        if (has(t, "lunch")) return 12.5;
        return 19.0;
    }

    static String mealWord(String t) {
        return has(t, "breakfast") ? "breakfast" : has(t, "lunch") ? "lunch" : has(t, "snack") ? "snack" : "dinner";
    }

    /** "after dinner", "after the night shift" → the label of the best-matching part of the day. */
    static String afterPart(String t, Persona.DayPlan day) { return matchPart(AFTER, t, day); }

    /** "before the bus": 30 minutes before the start of that part of the day. */
    static Double beforeHour(String t, Persona.DayPlan day) {
        String label = matchPart(BEFORE, t, day);
        if (label == null) return null;
        for (Persona.DaySegment s : day.segments())
            if (label.equals(s.label()) && s.scene() != null) return ((s.scene().normalized().hour() - 0.5) % 24 + 24) % 24;
        return null;
    }

    private static String matchPart(Pattern pattern, String t, Persona.DayPlan day) {
        if (day == null || day.segments() == null) return null;
        Matcher m = pattern.matcher(t);
        if (!m.find()) return null;
        String[] words = m.group(1).trim().split("\\s+");
        String best = null;
        int bestScore = 0;
        for (Persona.DaySegment s : day.segments()) {
            String l = s.label() == null ? "" : s.label().toLowerCase(Locale.ROOT);
            int score = 0;
            for (String w : words) if (w.length() > 2 && l.contains(w)) score++;
            if (score > bestScore) { bestScore = score; best = s.label(); }
        }
        return best;
    }

    static Double minutes(String t) {
        if (t.contains("half an hour") || t.contains("half hour")) return 30.0;
        if (t.contains(" an hour") || t.contains(" one hour")) return 60.0;
        Matcher m = HOURS.matcher(t);
        if (m.find()) return Double.parseDouble(m.group(1)) * 60;
        m = MINUTES.matcher(t);
        if (m.find()) return Double.parseDouble(m.group(1));
        return null;
    }

    /** A person by name, then by relationship words ("mum", "best friend", "old friend", "boss"). */
    static String person(String t, Persona p) {
        if (p.people() == null) return null;
        for (Persona.Person x : p.people()) {
            String first = x.name().toLowerCase(Locale.ROOT).split("[\\s(]+")[0];
            if (first.length() > 2 && Pattern.compile("\\b" + Pattern.quote(first) + "\\b").matcher(t).find()) return x.id();
        }
        String[][] rel = {{"mum", "mother"}, {"mom", "mother"}, {"mother", "mother"}, {"dad", "father"}, {"father", "father"},
                {"sister", "sister"}, {"brother", "brother"}, {"fianc", "fianc"}, {"partner", "fianc"}, {"wife", "wife"},
                {"husband", "husband"}, {"son", "son"}, {"granddaughter", "granddaughter"}, {"grandson", "grandson"},
                {"grandpa", "grandfather"}, {"grandfather", "grandfather"}, {"grandma", "grandmother"}, {"neighbour", "neighbour"},
                {"neighbor", "neighbour"}, {"boss", "charge"}, {"manager", "charge"}, {"supervisor", "supervisor"},
                {"colleague", "colleague"}, {"roommate", "roommate"}, {"old friend", "old friend"}, {"childhood friend", "childhood"},
                {"best friend", "best friend"}, {"friend", "friend"}};
        if (t.contains("old friend")) {     // "an old friend" is someone from the past, not today's best friend
            for (Persona.Person x : p.people())
                if (x.relation() != null && (x.relation().toLowerCase(Locale.ROOT).contains("old friend") || x.relation().toLowerCase(Locale.ROOT).contains("childhood")))
                    return x.id();
            return "An old friend";
        }
        for (String[] r : rel)
            if (Pattern.compile("\\b" + r[0]).matcher(t).find())
                for (Persona.Person x : p.people())
                    if (x.relation() != null && x.relation().toLowerCase(Locale.ROOT).contains(r[1])) return x.id();
        if (t.contains("old friend")) return "An old friend";       // someone not in the persona yet
        if (Pattern.compile("\\bfriend\\b").matcher(t).find()) return "A friend";
        return null;
    }

    static String food(String t, Persona p) {
        if (p.foods() == null) return null;
        for (Persona.Food f : p.foods()) if (t.contains(f.name().toLowerCase(Locale.ROOT))) return f.name();
        return null;
    }

    static double sentiment(String t) {
        if (has(t, "sad", "bad", "terrible", "awful", "died", "death", "passed away", "lost", "fired", "laid off", "rejected", "rejection",
                "accident", "sick", "ill ", "diagnos", "broke up", "breakup", "divorce", "failed", "argument", "fight")) return -0.8;
        if (has(t, "good", "great", "happy", "wonderful", "promot", "passed", "won ", "engaged", "married", "pregnant", "accepted",
                "offer", "new job", "graduated", "adopted")) return 0.8;
        return 0;
    }

    // ================================================================== removals and changes

    private static final java.util.Set<String> STOP = java.util.Set.of("the", "with", "and", "after", "before", "a", "an", "at", "in", "on",
            "of", "to", "for", "up", "his", "her", "their", "my", "is", "day", "alone", "morning", "afternoon", "evening", "night", "late",
            "early", "today", "tonight", "home", "short", "hours", "hours'", "sleep", "own");

    /** The part of the day the text talks about, matched on the label's content words (people's names alone don't count). */
    static Persona.DaySegment partMentioned(String t, Persona p, Persona.DayPlan day) {
        if (day == null || day.segments() == null) return null;
        java.util.Set<String> names = new java.util.HashSet<>();
        if (p.people() != null) for (Persona.Person x : p.people()) names.add(x.name().toLowerCase(Locale.ROOT).split("[\\s(]+")[0]);
        Persona.DaySegment best = null;
        double bestScore = 0;
        for (Persona.DaySegment s : day.segments()) {
            double score = 0;
            for (String w : partName(s.label()).toLowerCase(Locale.ROOT).split("[^a-z']+")) {
                if (w.length() < 3 || STOP.contains(w) || !Pattern.compile("\\b" + Pattern.quote(w) + "\\b").matcher(t).find()) continue;
                score += names.contains(w) ? 0.25 : 1;       // a name only breaks ties between parts
            }
            if (score >= 1 && score > bestScore) { bestScore = score; best = s; }
        }
        return best;
    }

    /** "09:30 · The exam" → "The exam". */
    public static String partName(String label) {
        return label == null ? "" : label.replaceFirst("^[＋+✕✎\\s]*\\d{1,2}:\\d{2}\\s*·\\s*", "").replaceFirst("\\s*\\((?:changed|cancelled)[^)]*\\)$", "");
    }

    private static LifeEvent editOfPart(String raw, String t, Double hour, Persona p, Persona.DayPlan day) {
        Persona.DaySegment seg = partMentioned(t, p, day);
        if (seg == null) return null;
        String name = partName(seg.label());
        List<String> mentioned = peopleMentioned(t, p);
        Scene sc = seg.scene() == null ? null : seg.scene().normalized();
        List<String> there = sc == null ? List.of() : sc.people();

        // someone drops out ("Sam can't make dinner") — before cancellation, since it isn't the whole part that's off
        if (!mentioned.isEmpty() && has(t, "can't make", "cannot make", "can't come", "cannot come", "cancels on", "bails", "doesn't come",
                "does not come", "isn't there", "is not there", "not there", "without", "can't join", "doesn't show", "no-show", "stood up")) {
            List<String> out = mentioned.stream().filter(there::contains).toList();
            if (out.isEmpty()) out = List.of(mentioned.get(0));
            return change(raw, seg, new LifeEvent.PartChange(null, null, out, null, null, null, null, null, null), p);
        }
        if (has(t, "cancel", "called off", "call off", "calls off", "skip", "misses", "missed", " miss ", "doesn't go", "does not go",
                "didn't go", " no ", "isn't happening", "not happening", "doesn't happen", "stays home instead", "stays in instead",
                "drop ", "remove", "rained off", "postponed"))
            return LifeEvent.cancel(raw, seg.label(), "Cancel: " + name);

        Double newHour = null;
        if (hour != null && has(t, "move", "moved", "moves", "reschedul", "pushed", "shifted", "brought forward", "starts at", "is at",
                "now at", "happens at", "instead at", "later", "earlier")) newHour = hour;
        else if (hour == null && sc != null && has(t, "later", "earlier", "pushed back", "brought forward")) {
            double shift = has(t, "much later", "hours later") ? 2.5 : 1.5;
            newHour = ((sc.hour() + (has(t, "earlier", "brought forward") ? -shift : shift)) % 24 + 24) % 24;
        }
        Boolean alone = has(t, "alone", "by herself", "by himself", "by themselves", "on her own", "on his own", "on their own", "solo") ? Boolean.TRUE : null;
        List<String> add = new ArrayList<>(), remove = new ArrayList<>();
        if (has(t, "instead of")) {
            String afterInstead = t.substring(t.indexOf("instead of"));
            for (String id : mentioned) if (afterInstead.contains(firstName(p, id))) remove.add(id); else add.add(id);
        } else if (alone == null && has(t, "with ", "joined by", "joins", "comes too", "come along", "comes along", "brings"))
            for (String id : mentioned) if (!there.contains(id)) add.add(id);
        if (add.isEmpty() && alone == null && has(t, "with a friend", "with friends", "with an old friend")) {
            String friend = person(t, p);
            if (friend != null && !there.contains(friend)) add.add(friend);
        }
        String weather = weatherWord(t);
        Double outcome = has(t, "goes badly", "went badly", "goes wrong", "went wrong", "goes terribly", "bombs", "fails", "failed", "disaster",
                "awful", "terrible", "humiliat", "embarrass", "badly", "lost the", "loses") ? Double.valueOf(-0.8)
                : has(t, "goes well", "went well", "aced", "aces", "nails", "nailed", "goes great", "brilliant", "wins", "won the", "great time",
                "lovely time", "goes perfectly", "smoothly") ? Double.valueOf(0.8) : null;
        String place = null;
        if (has(t, "instead", "moves to", "moved to", "move to", "relocat")) {
            place = placeMentioned(t, p);
            if (place != null && sc != null && place.equals(sc.location())) place = null;
        }
        String food = null;
        if (has(t, "instead", "eats", "has ", "with ", "order")) {
            String f = food(t, p);
            if (f != null && (sc == null || !f.equals(sc.food()))) food = f;
        }
        LifeEvent.PartChange c = new LifeEvent.PartChange(newHour, add.isEmpty() ? null : add, remove.isEmpty() ? null : remove, alone,
                place, food, weather, null, outcome);
        if (c.isEmpty()) return null;
        return change(raw, seg, c, p);
    }

    private static LifeEvent change(String raw, Persona.DaySegment seg, LifeEvent.PartChange c, Persona p) {
        return LifeEvent.change(raw, seg.label(), c, partName(seg.label()) + ": " + describe(c, p));
    }

    /** "moved to 21:00, without Sam, in the rain, goes badly". */
    public static String describe(LifeEvent.PartChange c, Persona p) {
        List<String> bits = new ArrayList<>();
        if (c.hour() != null) bits.add("moved to " + DayModifier.clock(c.hour()));
        if (Boolean.TRUE.equals(c.alone())) bits.add("alone");
        if (c.removePeople() != null && !c.removePeople().isEmpty()) bits.add("without " + names(c.removePeople(), p));
        if (c.addPeople() != null && !c.addPeople().isEmpty()) bits.add("with " + names(c.addPeople(), p));
        if (c.location() != null) bits.add("at " + placeName(c.location(), p));
        if (c.food() != null) bits.add("eating " + c.food());
        if (c.weather() != null) bits.add(switch (c.weather()) { case "rain" -> "in the rain"; case "storm" -> "in a storm"; case "snow" -> "in the snow";
            case "sunny" -> "in the sunshine"; case "fog" -> "in fog"; default -> c.weather(); });
        if (c.activity() != null) bits.add("as " + c.activity());
        if (c.outcome() != null) bits.add(c.outcome() < 0 ? "goes badly" : "goes well");
        return bits.isEmpty() ? "changed" : String.join(", ", bits);
    }

    private static String names(List<String> ids, Persona p) {
        return String.join(" and ", ids.stream().map(id -> p.people() == null ? id : p.people().stream().filter(x -> x.id().equals(id))
                .map(x -> x.name().split(" \\(")[0]).findFirst().orElse(id)).toList());
    }

    private static String placeName(String id, Persona p) {
        return p.places() == null ? id : p.places().stream().filter(x -> x.id().equals(id)).map(Persona.Place::name).findFirst().orElse(id);
    }

    private static String firstName(Persona p, String id) {
        return p.people().stream().filter(x -> x.id().equals(id)).map(x -> x.name().toLowerCase(Locale.ROOT).split("[\\s(]+")[0]).findFirst().orElse(id);
    }

    /** Every persona person named in the text (by first name), in order of appearance. */
    static List<String> peopleMentioned(String t, Persona p) {
        if (p.people() == null) return List.of();
        record Hit(int at, String id) {}
        List<Hit> hits = new ArrayList<>();
        for (Persona.Person x : p.people()) {
            String first = x.name().toLowerCase(Locale.ROOT).split("[\\s(]+")[0];
            if (first.length() < 3) continue;
            Matcher m = Pattern.compile("\\b" + Pattern.quote(first) + "\\b").matcher(t);
            if (m.find()) hits.add(new Hit(m.start(), x.id()));
        }
        return hits.stream().sorted(java.util.Comparator.comparingInt(Hit::at)).map(Hit::id).toList();
    }

    static String placeMentioned(String t, Persona p) {
        if (p.places() == null) return null;
        String best = null; int bestScore = 0;
        for (Persona.Place pl : p.places()) {
            int score = 0;
            for (String w : pl.name().toLowerCase(Locale.ROOT).split("[^a-z']+"))
                if (w.length() > 3 && !STOP.contains(w) && Pattern.compile("\\b" + Pattern.quote(w) + "\\b").matcher(t).find()) score++;
            if (score > bestScore) { bestScore = score; best = pl.id(); }
        }
        return best;
    }

    static String weatherWord(String t) {
        if (has(t, "thunder", "storm")) return "storm";
        if (Pattern.compile("\\b(rain|raining|rainy|downpour|drizzle)\\b").matcher(t).find()) return "rain";
        if (Pattern.compile("\\b(snow|snowing|snowy)\\b").matcher(t).find()) return "snow";
        if (Pattern.compile("\\b(sun|sunny|sunshine)\\b").matcher(t).find()) return "sunny";
        if (Pattern.compile("\\b(fog|foggy|mist|misty)\\b").matcher(t).find()) return "fog";
        if (Pattern.compile("\\b(cloudy|overcast|grey)\\b").matcher(t).find()) return "cloudy";
        return null;
    }

    private static boolean has(String t, String... words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    private static String label(String raw, String fallback) {
        String s = raw.trim();
        if (s.isEmpty()) return fallback;
        s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
        return s.length() > 48 ? s.substring(0, 47) + "…" : s;
    }

    private static String lifeLabel(String raw) { return label(raw, "Life event"); }

    private static LifeEvent ev(String text, String kind, Double hour, String after, Double minutes, Double intensity, Double valence,
                                String person, String food, String scope, String label) {
        return new LifeEvent(text, kind, hour, after, minutes, intensity, valence, person, food, scope, label);
    }
}
