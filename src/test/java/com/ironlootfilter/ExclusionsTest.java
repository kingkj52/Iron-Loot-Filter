package com.ironlootfilter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ExclusionsTest
{
    @Test public void anEmptyListMatchesNothing()
    {
        assertTrue(Exclusions.parse(null).isEmpty());
        assertTrue(Exclusions.parse("   ").isEmpty());
        assertFalse(Exclusions.parse("").matches("Dawnbringer"));
    }

    @Test public void matchesTheObviousSpelling()
    {
        assertTrue(Exclusions.parse("Dawnbringer").matches("Dawnbringer"));
        assertFalse(Exclusions.parse("Dawnbringer").matches("Dragon bones"));
    }

    @Test public void ignoresCapitalsSpacingAndPunctuation()
    {
        Exclusions typedBadly = Exclusions.parse(" dawn-bringer ");
        assertTrue(typedBadly.matches("Dawnbringer"));

        Exclusions apostrophe = Exclusions.parse("zamoraks grapes");
        assertTrue(apostrophe.matches("Zamorak's grapes"));
    }

    @Test public void readsSeveralEntries()
    {
        Exclusions several = Exclusions.parse("Dawnbringer, Dragon bones ,Rune platebody");
        assertTrue(several.matches("Dawnbringer"));
        assertTrue(several.matches("Dragon bones"));
        assertTrue(several.matches("Rune platebody"));
        assertFalse(several.matches("Rune platelegs"));
    }

    @Test public void supportsWildcards()
    {
        assertTrue(Exclusions.parse("*bringer").matches("Dawnbringer"));
        assertTrue(Exclusions.parse("dragon*").matches("Dragon bones"));
        assertFalse(Exclusions.parse("dragon*").matches("Baby dragon bones"));
        assertTrue(Exclusions.parse("*dragon*").matches("Baby dragon bones"));
    }

    @Test public void ignoresBlankEntries()
    {
        Exclusions padded = Exclusions.parse(",, Dawnbringer ,,");
        assertFalse(padded.isEmpty());
        assertTrue(padded.matches("Dawnbringer"));
        assertFalse(padded.matches("Coins"));
    }

    @Test public void aPunctuationOnlyEntryNeverMatches()
    {
        assertTrue(Exclusions.parse("---").isEmpty());
        assertFalse(Exclusions.parse("---").matches("Dragon bones"));
    }
}
