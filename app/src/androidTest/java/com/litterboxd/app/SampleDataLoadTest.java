package com.litterboxd.app;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.litterboxd.app.data.SampleData;
import com.litterboxd.app.data.dao.CatDao;
import com.litterboxd.app.data.dao.DailyCheckinDao;
import com.litterboxd.app.data.dao.WeightLogDao;
import com.litterboxd.app.data.db.LitterboxdDbHelper;
import com.litterboxd.app.data.model.Cat;
import com.litterboxd.app.data.model.WeightLog;
import com.litterboxd.app.data.session.AppPrefs;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class SampleDataLoadTest {

    @Test
    public void loadSampleDataIntoApp() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        LitterboxdDbHelper db = LitterboxdDbHelper.getInstance(context);

        // Load sample data
        int added = SampleData.load(context);

        CatDao catDao = new CatDao(db);
        List<Cat> cats = catDao.getAllCats();
        assertTrue("Cats should be seeded", cats.size() >= 3);

        // The device may also hold the owner's own cats, even one called Mochi. Sample cats are
        // the ones whose ids were recorded when they were added; an owner's cat that already uses
        // a sample name keeps its own data, and that sample is simply not added.
        Set<Long> sampleIds = new AppPrefs(context).getSampleCatIds();
        Cat biscuit = sampleCat(cats, sampleIds, "Biscuit");
        Cat pip = sampleCat(cats, sampleIds, "Pip");
        Cat mochi = sampleCat(cats, sampleIds, "Mochi");

        if (!hasOwnersCat(cats, sampleIds, "Biscuit")) assertNotNull("Biscuit should be present", biscuit);
        if (!hasOwnersCat(cats, sampleIds, "Pip")) assertNotNull("Pip should be present", pip);
        if (!hasOwnersCat(cats, sampleIds, "Mochi")) assertNotNull("Mochi should be present", mochi);

        DailyCheckinDao checkinDao = new DailyCheckinDao(db);
        WeightLogDao weightLogDao = new WeightLogDao(db);

        // Check Biscuit
        if (biscuit != null) {

        Map<String, Map<String, List<String>>> biscuitAnswers = checkinDao.getAnswersByDateForCat(biscuit.getId());
        assertTrue("Biscuit should have ~36 logged days", biscuitAnswers.size() >= 30);
        List<WeightLog> biscuitWeights = weightLogDao.getWeightLogsForCat(biscuit.getId());
        assertEquals("Biscuit should have 7 weight points", 7, biscuitWeights.size());
        }

        // Check Pip
        if (pip != null) {
        Map<String, Map<String, List<String>>> pipAnswers = checkinDao.getAnswersByDateForCat(pip.getId());
        assertTrue("Pip should have ~29 logged days", pipAnswers.size() >= 25);
        List<WeightLog> pipWeights = weightLogDao.getWeightLogsForCat(pip.getId());
        assertEquals("Pip should have 6 weight points", 6, pipWeights.size());
        }

        // Check Mochi
        if (mochi != null) {
        Map<String, Map<String, List<String>>> mochiAnswers = checkinDao.getAnswersByDateForCat(mochi.getId());
        assertEquals("Mochi should have 7 logged days", 7, mochiAnswers.size());
        List<WeightLog> mochiWeights = weightLogDao.getWeightLogsForCat(mochi.getId());
        assertEquals("Mochi should have 4 weight points", 4, mochiWeights.size());
        }
    }

    private static Cat sampleCat(List<Cat> cats, Set<Long> sampleIds, String name) {
        for (Cat c : cats) {
            if (name.equals(c.getName()) && sampleIds.contains(c.getId())) return c;
        }
        return null;
    }

    private static boolean hasOwnersCat(List<Cat> cats, Set<Long> sampleIds, String name) {
        for (Cat c : cats) {
            if (name.equals(c.getName()) && !sampleIds.contains(c.getId())) return true;
        }
        return false;
    }
}
