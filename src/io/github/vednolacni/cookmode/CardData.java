// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * What the cards on a native dashboard read: data.plan, data.cooking, data.timers and data.words in the templates under
 * assets/cards. Kiosk Satellite takes maps, lists, text, numbers and booleans, keeps at most 64 KB for all of a plugin's
 * keys and refuses a change that would pass that, so everything here has a limit. The words come in the panel's
 * language, because a template cannot read the plugin's Language setting.
 */
final class CardData {
    static final String WORDS = "words";
    static final String PLAN = "plan";
    static final String COOKING = "cooking";
    static final String TIMERS = "timers";

    /** As many days as the plugin's own setting reads at most. */
    static final int DAYS_MOST = 14;
    /** A day with more meals than this shows its first ones. A card's list holds 50 rows at most. */
    static final int MEALS_MOST = 12;
    static final int TITLE_MOST = 120;
    static final int SLOT_MOST = 40;
    /** A step's text. The card shows a few lines of it, and the panel has all of it. */
    static final int TEXT_MOST = 600;
    static final int LABEL_MOST = 80;
    /** A picture's address. A signed one can be long, and many of them would take the room of the meals. */
    static final int PICTURE_MOST = 600;
    /** Past this much plan the later meals go without their pictures, and past the second no more meals are added. */
    static final int PICTURES_UNTIL = 24_000;
    static final int PLAN_MOST = 40_000;

    /**
     * An id that can be a part of a link as it is. Tandoor's and Mealie's are numbers and Norish's are made of letters,
     * digits and hyphens. A meal with any other kind opens the panel, not its recipe.
     */
    private static final Pattern LINK_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");

    /** Whether a picture's address may be given to a card, which loads it with nothing sent along. */
    interface Pictures {
        boolean open(String url);
    }

    private CardData() {}

    /**
     * The few words the cards say themselves, in the panel's language, since a template cannot ask which one that is.
     * Everything else they show is the cook's own data.
     */
    static Map<String, Object> words(Strings strings) {
        Map<String, Object> words = new LinkedHashMap<>();
        words.put("cooking", strings.cooking);
        words.put("idle", strings.nothingCooking);
        words.put("timers", strings.timers);
        words.put("no_timers", strings.noTimers);
        words.put("time_up", strings.timeIsUp);
        words.put("paused", strings.paused);
        words.put("stop", strings.stop);
        // As on the panel's own button for a timer that rings.
        words.put("minute", "+" + strings.duration(1));
        return words;
    }

    /**
     * The meal plan from today on: today first, also with no meals, then each later day that has some. A day's offset
     * counts the days from today, so a card set to three days shows today and the two after it. The note is what today
     * says in place of meals.
     */
    static Map<String, Object> plan(List<RecipeSource.Planned> plan, LocalDate today, Strings strings, String note, Pictures pictures) {
        // By day first, in whatever order the meals come: a day is one part of the card, and the limits count on that.
        List<List<RecipeSource.Planned>> byDay = new ArrayList<>();
        for (int i = 0; i < DAYS_MOST; i++) byDay.add(new ArrayList<RecipeSource.Planned>());
        for (RecipeSource.Planned meal : plan) {
            if (meal == null || meal.date == null || meal.date.isBefore(today)) continue;
            long offset = ChronoUnit.DAYS.between(today, meal.date);
            if (offset < DAYS_MOST && byDay.get((int) offset).size() < MEALS_MOST) byDay.get((int) offset).add(meal);
        }
        List<Object> days = new ArrayList<>();
        int size = 0;
        for (int offset = 0; offset < DAYS_MOST && size <= PLAN_MOST; offset++) {
            if (offset > 0 && byDay.get(offset).isEmpty()) continue;
            List<Object> meals = new ArrayList<>();
            for (RecipeSource.Planned meal : byDay.get(offset)) {
                if (size > PLAN_MOST) break;
                Map<String, Object> row = meal(meal, strings, size <= PICTURES_UNTIL ? pictures : null);
                size += size(row);
                meals.add(row);
            }
            Map<String, Object> day = day(offset == 0 ? strings.today : strings.day(today.plusDays(offset), today), offset, meals);
            if (offset == 0 && meals.isEmpty()) day.put("note", clip(note, TEXT_MOST));
            days.add(day);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("days", days);
        return data;
    }

    private static Map<String, Object> day(String label, int offset, List<Object> meals) {
        Map<String, Object> day = new LinkedHashMap<>();
        day.put("label", clip(label, LABEL_MOST));
        day.put("offset", offset);
        day.put("meals", meals);
        day.put("note", "");
        return day;
    }

    private static Map<String, Object> meal(RecipeSource.Planned meal, Strings strings, Pictures pictures) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("title", clip(meal.title, TITLE_MOST));
        row.put("slot", clip(meal.slot == null || meal.slot.isEmpty() ? "" : strings.slot(meal.slot), SLOT_MOST));
        row.put("time", meal.minutes > 0 ? strings.duration(meal.minutes) : "");
        if (meal.id != null && LINK_ID.matcher(meal.id).matches()) row.put("id", meal.id);
        if (meal.color != 0) row.put("color", String.format(Locale.ROOT, "#%06x", meal.color & 0xFFFFFF));
        if (pictures != null && picture(meal.image) && pictures.open(meal.image)) row.put("image", meal.image);
        return row;
    }

    /**
     * Whether text can be a picture's address on a card. KS reads anything that does not start with http:// or https://
     * as a path on Home Assistant and sends Home Assistant's token along, so nothing else may ever get there. An address
     * with no host after that would only fail on the card.
     */
    static boolean picture(String url) {
        if (url == null || url.length() > PICTURE_MOST) return false;
        int start = url.startsWith("https://") ? 8 : url.startsWith("http://") ? 7 : -1;
        if (start < 0) return false;
        for (int i = 0; i < url.length(); i++) {
            if (url.charAt(i) <= ' ') return false;
        }
        // The host stands before the path, after a name and a password if there are any.
        int end = start;
        while (end < url.length() && "/?#".indexOf(url.charAt(end)) < 0) end++;
        int host = Math.max(start, url.lastIndexOf('@', end - 1) + 1);
        return host < end && url.charAt(host) != ':';
    }

    /** The recipe being cooked and its step, or only that nothing is. A session from before a restart has its name and step, and no text yet. */
    static Map<String, Object> cooking(String recipe, int step, int steps, String text, Strings strings) {
        Map<String, Object> data = new LinkedHashMap<>();
        boolean active = recipe != null && !recipe.isEmpty();
        data.put("active", active);
        if (!active) return data;
        data.put("recipe", clip(recipe, TITLE_MOST));
        data.put("step", step);
        data.put("steps", steps);
        data.put("label", step <= 0 ? "" : strings.stepWord + " " + step + (steps > 0 ? "/" + steps : ""));
        data.put("text", clip(text, TEXT_MOST));
        return data;
    }

    /**
     * The timers as the panel lists them, ringing first. A running one has its end in epoch milliseconds, from which
     * the card counts down by itself each second. Its seconds left are not here: they would be a change every second.
     */
    static Map<String, Object> timers(List<Timers.Timer> timers) {
        List<Object> list = new ArrayList<>();
        boolean running = false;
        boolean ringing = false;
        for (Timers.Timer timer : timers) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", timer.id);
            row.put("label", clip(timer.shown(), LABEL_MOST));
            row.put("total", timer.total);
            if (timer.state == Timers.State.RUNNING) {
                running = true;
                row.put("state", "running");
                row.put("ends", timer.value);
            } else if (timer.state == Timers.State.PAUSED) {
                row.put("state", "paused");
                row.put("left", timer.left);
            } else {
                ringing = true;
                row.put("state", "ringing");
            }
            list.add(row);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", list);
        data.put("count", list.size());
        data.put("running", running);
        data.put("ringing", ringing);
        return data;
    }

    /**
     * How much of KS's 64 KB a value takes, counted as KS counts it: 4 for each value, 8 more for a number, and the
     * length of each text and of each key.
     */
    static int size(Object value) {
        int size = 4;
        if (value instanceof Number) {
            size += 8;
        } else if (value instanceof String) {
            size += ((String) value).length();
        } else if (value instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) size += String.valueOf(entry.getKey()).length() + size(entry.getValue());
        } else if (value instanceof List) {
            for (Object item : (List<?>) value) size += size(item);
        }
        return size;
    }

    /** Text no longer than a card has room for, cut between two characters and never inside one. */
    static String clip(String text, int most) {
        if (text == null || most <= 0) return "";
        if (text.length() <= most) return text;
        int end = most - 1;
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end).trim() + "…";
    }
}
