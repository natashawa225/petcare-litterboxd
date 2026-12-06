package com.litterboxd.app.util;

/**
 * Age-aware note for the "Meals per day" choice. Plain Java so it can be unit-tested.
 *
 * The usual ranges follow published feeding guidance, not a medical rule:
 *  - Kittens under 6 months: 3-4 small meals (VCA "Feeding Times and Frequency for Your Cat";
 *    Cornell Feline Health Center "How often should you feed your cat?").
 *  - Kittens 6-12 months: about 2 meals (Cornell), so 2-3 is treated as usual.
 *  - Adults 1-7 years: at least 2 meals (VCA); smaller, more frequent meals also suit some cats.
 *  - Seniors 7 years and over: 2-4 smaller meals can suit individual needs.
 *
 * The note only informs; the owner's choice is never changed or blocked.
 */
public final class FeedingGuidance {

    public enum Note {
        /** The choice is within the usual range for this age: nothing to show. */
        NONE,
        /** Kitten under 6 months with fewer than 3 meals. */
        YOUNG_KITTEN_FEW,
        /** Kitten under 6 months with more than 4 meals. */
        YOUNG_KITTEN_MANY,
        /** Kitten 6-12 months with more than 3 meals. */
        OLDER_KITTEN_MANY,
        /** Adult 1-7 years with more than 2 meals. */
        ADULT_MANY,
        /** Senior 7+ years with more than 4 meals. */
        SENIOR_MANY
    }

    public static final int YOUNG_KITTEN_MONTHS = 6;
    public static final int KITTEN_MONTHS = 12;
    public static final int SENIOR_MONTHS = 7 * 12;

    private FeedingGuidance() {}

    /** @param ageMonths the cat's age in whole months, or a negative number if unknown */
    public static Note noteFor(int ageMonths, int mealsPerDay) {
        if (ageMonths < 0 || mealsPerDay < 1) return Note.NONE;
        if (ageMonths < YOUNG_KITTEN_MONTHS) {
            if (mealsPerDay < 3) return Note.YOUNG_KITTEN_FEW;
            if (mealsPerDay > 4) return Note.YOUNG_KITTEN_MANY;
            return Note.NONE;
        }
        if (ageMonths < KITTEN_MONTHS) {
            return mealsPerDay > 3 ? Note.OLDER_KITTEN_MANY : Note.NONE;
        }
        if (ageMonths < SENIOR_MONTHS) {
            return mealsPerDay > 2 ? Note.ADULT_MANY : Note.NONE;
        }
        return mealsPerDay > 4 ? Note.SENIOR_MANY : Note.NONE;
    }
}
