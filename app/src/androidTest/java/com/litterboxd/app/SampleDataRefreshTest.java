package com.litterboxd.app;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.litterboxd.app.data.SampleData;
import com.litterboxd.app.data.dao.CatDao;
import com.litterboxd.app.data.dao.DailyCheckinDao;
import com.litterboxd.app.data.db.LitterboxdDbHelper;
import com.litterboxd.app.data.model.Cat;
import com.litterboxd.app.data.session.AppPrefs;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class SampleDataRefreshTest {

    @Test
    public void refreshReplacesOnlyOutdatedSampleCats() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        LitterboxdDbHelper db = LitterboxdDbHelper.getInstance(context);
        CatDao catDao = new CatDao(db);
        AppPrefs prefs = new AppPrefs(context);

        Cat own = new Cat();
        own.setName("Refresh Test Own Cat");
        own.setBreed("Domestic Shorthair");
        own.setSex("Female");
        own.setNeutered(true);
        own.setWeight(4.0);
        own.setCoatColor("Grey");
        own.setLifestyle("Indoor only");
        own.setCreatedAt(System.currentTimeMillis());
        long ownId = catDao.insertCat(own);
        try {
            // Start from known sample cats: other tests may leave untracked ones behind.
            prefs.setSampleCats(prefs.getSampleCatIds(), "");
            SampleData.refresh(context, SampleData.outdatedSampleCats(context));
            Set<Long> sampleIds = prefs.getSampleCatIds();
            // Three samples, less any whose name the owner's own cats already use.
            int expected = expectedSampleCount(catDao.getAllCats(), sampleIds);
            assertEquals(expected, sampleIds.size());
            assertFalse(sampleIds.isEmpty());
            assertTrue("Loaded today, so nothing to refresh", SampleData.outdatedSampleCats(context).isEmpty());

            // Pretend the samples were loaded two weeks ago.
            prefs.setSampleCats(sampleIds, LocalDate.now().minusDays(14).toString());
            List<Cat> outdated = SampleData.outdatedSampleCats(context);
            assertFalse(outdated.isEmpty());
            for (Cat cat : outdated) {
                assertTrue(sampleIds.contains(cat.getId()));
                assertTrue(cat.getId() != ownId);
            }

            prefs.setSelectedCatId(ownId);
            SampleData.refresh(context, outdated);

            assertNotNull("The owner's own cat is kept", catDao.getCatById(ownId));
            assertEquals("The owner's selection is kept", ownId, prefs.getSelectedCatId());
            for (Cat cat : outdated) {
                assertEquals("Old sample cat removed", null, catDao.getCatById(cat.getId()));
            }
            Set<Long> fresh = new HashSet<>(prefs.getSampleCatIds());
            assertEquals(expected, fresh.size());
            assertEquals(LocalDate.now().toString(), prefs.getSampleSeededOn());
            assertTrue(SampleData.outdatedSampleCats(context).isEmpty());

            // Fresh history reaches today: Pip's newest check-in is yesterday.
            DailyCheckinDao checkins = new DailyCheckinDao(db);
            String yesterday = LocalDate.now().minusDays(1).toString();
            boolean pipFound = false;
            for (Cat cat : catDao.getAllCats()) {
                if (fresh.contains(cat.getId()) && "Pip".equals(cat.getName())) {
                    pipFound = true;
                    assertTrue(checkins.getCheckinDatesForCat(cat.getId()).contains(yesterday));
                }
            }
            assertTrue(pipFound);
        } finally {
            catDao.deleteCat(ownId);
        }
    }

    private static int expectedSampleCount(List<Cat> cats, Set<Long> sampleIds) {
        int count = 0;
        for (String name : new String[] {"Mochi", "Biscuit", "Pip"}) {
            boolean ownersCat = false;
            for (Cat c : cats) {
                if (name.equals(c.getName()) && !sampleIds.contains(c.getId())) ownersCat = true;
            }
            if (!ownersCat) count++;
        }
        return count;
    }
}
