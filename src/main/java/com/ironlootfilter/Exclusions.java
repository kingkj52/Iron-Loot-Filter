package com.ironlootfilter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.runelite.client.util.Text;
import net.runelite.client.util.WildcardMatcher;

/**
 * The names a player has asked the filter to leave alone, matched loosely so that what they type
 * does not have to agree with the cache about capitals, apostrophes, hyphens or spacing.
 * <p>
 * Names rather than IDs. A name is what a player can read off the ground, and the Hub does not
 * accept plugins whose behaviour depends on IDs typed in by the player.
 */
final class Exclusions
{
    static final Exclusions NONE = new Exclusions(Collections.emptyList());

    private final List<String> patterns;

    private Exclusions(List<String> patterns)
    { this.patterns = patterns; }

    static Exclusions parse(String csv)
    {
        if (csv == null || csv.trim().isEmpty()) return NONE;
        List<String> patterns = new ArrayList<>();
        for (String entry : Text.fromCSV(csv))
        {
            String key = key(entry);
            if (!key.isEmpty()) patterns.add(key);
        }
        return patterns.isEmpty() ? NONE : new Exclusions(Collections.unmodifiableList(patterns));
    }

    boolean isEmpty()
    { return patterns.isEmpty(); }

    /**
     * The entries of csv that do not cover itemName. Every matching entry goes, wildcards
     * included, because leaving one behind would mean asking to rehide something and watching it
     * stay visible.
     */
    static List<String> without(String csv, String itemName)
    {
        List<String> kept = new ArrayList<>();
        for (String entry : Text.fromCSV(csv == null ? "" : csv))
        {
            if (!parse(entry).matches(itemName)) kept.add(entry);
        }
        return kept;
    }

    boolean matches(String itemName)
    {
        if (itemName == null) return false;
        String key = key(itemName);
        if (key.isEmpty()) return false;
        for (int i = 0; i < patterns.size(); i++)
        {
            String pattern = patterns.get(i);
            boolean hit = pattern.indexOf('*') < 0 ? pattern.equals(key) : WildcardMatcher.matches(pattern, key);
            if (hit) return true;
        }
        return false;
    }

    /** Lower case letters, digits and wildcards only, so "Dawnbringer" and "dawn bringer" agree. */
    private static String key(String text)
    {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++)
        {
            char c = Character.toLowerCase(text.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '*') out.append(c);
        }
        return out.toString();
    }
}
