package com.litterboxd.app;

import com.litterboxd.app.util.FeedingGuidance;
import com.litterboxd.app.util.FeedingGuidance.Note;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class FeedingGuidanceTest {

    private static Note note(int months, int meals) {
        return FeedingGuidance.noteFor(months, meals);
    }

    @Test
    public void youngKittensExpectThreeToFourMeals() {
        assertEquals(Note.YOUNG_KITTEN_FEW, note(3, 2));
        assertEquals(Note.NONE, note(3, 3));
        assertEquals(Note.NONE, note(3, 4));
        assertEquals(Note.YOUNG_KITTEN_MANY, note(3, 5));
    }

    @Test
    public void olderKittensAreFineWithTwoOrThree() {
        assertEquals(Note.NONE, note(9, 2));
        assertEquals(Note.NONE, note(9, 3));
        assertEquals(Note.OLDER_KITTEN_MANY, note(9, 4));
    }

    @Test
    public void adultsGetANoteAboveTwoMeals() {
        assertEquals(Note.NONE, note(24, 1));
        assertEquals(Note.NONE, note(24, 2));
        assertEquals(Note.ADULT_MANY, note(24, 3));
        assertEquals(Note.ADULT_MANY, note(24, 4));
    }

    @Test
    public void seniorsAreFineWithUpToFour() {
        assertEquals(Note.NONE, note(120, 2));
        assertEquals(Note.NONE, note(120, 4));
        assertEquals(Note.SENIOR_MANY, note(120, 5));
    }

    @Test
    public void stageBoundaries() {
        assertEquals(Note.YOUNG_KITTEN_FEW, note(5, 2));
        assertEquals(Note.NONE, note(6, 2));
        assertEquals(Note.NONE, note(11, 3));
        assertEquals(Note.ADULT_MANY, note(12, 3));
        assertEquals(Note.ADULT_MANY, note(83, 3));
        assertEquals(Note.NONE, note(84, 3));
    }

    @Test
    public void unknownAgeShowsNothing() {
        assertEquals(Note.NONE, note(-1, 6));
    }
}
