package com.litterboxd.app.data;

import com.litterboxd.app.data.model.Cat;

import org.junit.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SampleDataRefreshTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    @Test
    public void samplesLoadedTodayAreUpToDate() {
        assertFalse(SampleData.isSeededBefore("2026-12-05", TODAY));
    }

    @Test
    public void samplesLoadedOnAnEarlierDayAreOutdated() {
        assertTrue(SampleData.isSeededBefore("2026-12-04", TODAY));
        assertTrue(SampleData.isSeededBefore("2026-11-20", TODAY));
    }

    @Test
    public void unknownOrDamagedDateCountsAsOutdated() {
        assertTrue(SampleData.isSeededBefore("", TODAY));
        assertTrue(SampleData.isSeededBefore(null, TODAY));
        assertTrue(SampleData.isSeededBefore("not a date", TODAY));
    }

    private static Cat cat(long id, String name) {
        Cat c = new Cat();
        c.setId(id);
        c.setName(name);
        return c;
    }

    @Test
    public void ownersCatSharingASampleNameIsNotASample() {
        // A first-time owner names their real cat Mochi; no samples were ever loaded.
        Cat mochi = cat(1, "Mochi");
        List<Cat> cats = Arrays.asList(mochi, cat(2, "Luna"));
        Set<Long> none = Collections.emptySet();
        boolean legacy = SampleData.isLegacySampleSet(none, cats);
        assertFalse(legacy);
        assertFalse(SampleData.isSampleCat(mochi, none, legacy));
    }

    @Test
    public void olderInstallWithAllThreeSamplesIsMatchedByName() {
        List<Cat> cats = Arrays.asList(cat(1, "Mochi"), cat(2, "Biscuit"), cat(3, "Pip"), cat(4, "Luna"));
        Set<Long> none = Collections.emptySet();
        boolean legacy = SampleData.isLegacySampleSet(none, cats);
        assertTrue(legacy);
        assertTrue(SampleData.isSampleCat(cats.get(0), none, legacy));
        assertFalse(SampleData.isSampleCat(cats.get(3), none, legacy));
    }

    @Test
    public void recordedIdsWinOverNames() {
        Set<Long> ids = new HashSet<>(Arrays.asList(7L, 8L, 9L));
        List<Cat> cats = Arrays.asList(cat(1, "Mochi"), cat(7, "Mochi"));
        boolean legacy = SampleData.isLegacySampleSet(ids, cats);
        assertFalse(legacy);
        assertFalse("Owner's own Mochi", SampleData.isSampleCat(cats.get(0), ids, legacy));
        assertTrue("Sample Mochi", SampleData.isSampleCat(cats.get(1), ids, legacy));
    }
}
