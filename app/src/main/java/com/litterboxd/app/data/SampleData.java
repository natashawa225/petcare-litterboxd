package com.litterboxd.app.data;

import android.content.Context;
import android.util.Log;

import com.litterboxd.app.R;
import com.litterboxd.app.data.dao.CareTaskDao;
import com.litterboxd.app.data.dao.CatDao;
import com.litterboxd.app.data.dao.DailyCheckinDao;
import com.litterboxd.app.data.dao.DiaryDao;
import com.litterboxd.app.data.dao.FeedingScheduleDao;
import com.litterboxd.app.data.dao.WeightLogDao;
import com.litterboxd.app.data.db.LitterboxdDbHelper;
import com.litterboxd.app.data.file.FileStorageHelper;
import com.litterboxd.app.data.model.CareTask;
import com.litterboxd.app.data.model.Cat;
import com.litterboxd.app.data.model.DiaryEntry;
import com.litterboxd.app.data.model.FeedingMeal;
import com.litterboxd.app.data.model.TaskFrequency;
import com.litterboxd.app.data.model.WeightLog;
import com.litterboxd.app.data.session.AppPrefs;
import com.litterboxd.app.reminders.CareReminderScheduler;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fictional demo cats that show the data really is per cat. Each cat differs in every table:
 *
 *  - Mochi  (calico, home for a week, just turned 2 by her exact birthday): two meals; one-off tasks
 *           in every state (overdue microchip check, done blood test, booked booster, kibble with
 *           no date or reminder); weight drifting down from her shelter records; eating less with
 *           repeated vomiting plus straining today -> an "Urgent — contact a vet now" alert and a
 *           "Worth a vet visit" alert (+ nearby vets) and an inappetence "For you" card; a calendar
 *           with normal and noted days; seven photo diary pages and two text-only ones.
 *  - Biscuit (brown tabby Maine Coon, indoor/outdoor): two different meal times plus a full care
 *           routine (some done, some to do), weight drifting down, drinking more for 10 days and
 *           more litter visits than his 14-day baseline -> two "Worth watching" alerts; grumpy
 *           and tired today -> two "For you" reading cards; a profile photo and six photo diary
 *           pages.
 *  - Pip    (ginger kitten): three small meals, an overdue flea treatment, healthy check-ins
 *           ("All clear"), a profile photo and nine photo diary pages from her first weeks.
 *
 *
 * Seeded check-ins are timestamped on their own day (see checkin()), so history reads naturally.
 *
 * Feeding reminders are not written here: they are generated from each cat's schedule by
 * CareTaskSetup, exactly as for a real cat. Cats already present (by name) are skipped.
 */
public final class SampleData {

    private static final long DAY = 86_400_000L;

    private SampleData() {}

    /**
     * Background thread. Returns how many things were added: sample cats, plus 1 when an existing
     * Pip (e.g. loaded by an older build) got her diary pages. 0 means everything was already there.
     */
    public static int load(Context context) {
        LitterboxdDbHelper db = LitterboxdDbHelper.getInstance(context);
        CatDao catDao = new CatDao(db);
        Set<String> existing = new HashSet<>();
        Cat existingMochi = null;
        Cat existingPip = null;
        Cat existingBiscuit = null;
        AppPrefs prefs = new AppPrefs(context);
        List<Cat> allCats = catDao.getAllCats();
        Set<Long> knownIds = prefs.getSampleCatIds();
        boolean legacy = isLegacySampleSet(knownIds, allCats);
        for (Cat c : allCats) {
            existing.add(c.getName());
            // Only top up a cat that really is a sample: an owner's own cat called Mochi must
            // never get the demo history written into it.
            if (!isSampleCat(c, knownIds, legacy)) continue;
            if ("Mochi".equals(c.getName()) && existingMochi == null) existingMochi = c;
            if ("Pip".equals(c.getName()) && existingPip == null) existingPip = c;
            if ("Biscuit".equals(c.getName()) && existingBiscuit == null) existingBiscuit = c;
        }

        DailyCheckinDao checkins = new DailyCheckinDao(db);
        DiaryDao diary = new DiaryDao(db);
        long now = System.currentTimeMillis();
        long firstAdded = -1L;
        int added = 0;
        Set<Long> sampleIds = new HashSet<>(knownIds);
        boolean catsAdded = false;

        if (!existing.contains("Mochi")) {
            long id = addMochi(context, db, now);
            if (firstAdded < 0) firstAdded = id;
            sampleIds.add(id);
            catsAdded = true;
            added++;
        } else if (existingMochi != null) {
            if (checkins.getCheckinsForCat(existingMochi.getId()).isEmpty()) {
                seedMochiCheckins(db, existingMochi.getId());
                added++;
            }
            if (diary.getEntriesForCat(existingMochi.getId()).isEmpty()) {
                seedMochiPhotos(context, db, existingMochi.getId(), now);
                added++;
            }
        }
        if (!existing.contains("Biscuit")) {
            long id = addBiscuit(context, db, now);
            if (firstAdded < 0) firstAdded = id;
            sampleIds.add(id);
            catsAdded = true;
            added++;
            // Open the demo on Biscuit: his day has "For you" reading, an alert and a full diary.
            prefs.setSelectedCatId(id);
        } else if (existingBiscuit != null) {
            if (checkins.getCheckinsForCat(existingBiscuit.getId()).isEmpty()) {
                seedBiscuitCheckins(db, existingBiscuit.getId());
                added++;
            }
            if (diary.getEntriesForCat(existingBiscuit.getId()).isEmpty()) {
                // Biscuit was added before his diary existed: top up his pages (never duplicates them).
                seedBiscuitPhotos(context, db, existingBiscuit.getId(), now);
                added++;
            }
        }
        if (!existing.contains("Pip")) {
            long id = addPip(context, db, now);
            if (firstAdded < 0) firstAdded = id;
            sampleIds.add(id);
            catsAdded = true;
            added++;
        } else if (existingPip != null) {
            if (checkins.getCheckinsForCat(existingPip.getId()).isEmpty()) {
                seedPipCheckins(db, existingPip.getId());
                added++;
            }
            if (diary.getEntriesForCat(existingPip.getId()).isEmpty()) {
                // Pip was added before her diary existed: top up her pages (never duplicates them).
                seedPipPhotos(context, db, existingPip.getId(), now);
                added++;
            }
        }

        if (firstAdded > 0 && prefs.getSelectedCatId() == -1L) prefs.setSelectedCatId(firstAdded);
        if (catsAdded) prefs.setSampleCats(sampleIds, LocalDate.now().toString());
        if (added > 0) prefs.setOnboardingComplete(true);
        return added;
    }

    // ---- Refreshing old sample cats ----

    /** The three sample cats' names; used only for installs from before sample cats were tracked. */
    static final List<String> SAMPLE_NAMES = Arrays.asList("Mochi", "Biscuit", "Pip");

    /**
     * True when the sample history was dated from an earlier day than today. Seeded logs are
     * placed a number of days before the day "Load sample cats" was pressed, while alerts and the
     * recap look back from today, so after a few days the demo shows nothing. An unknown date
     * (sample cats from an older build) counts as old.
     */
    static boolean isSeededBefore(String seededOn, LocalDate today) {
        if (seededOn == null || seededOn.isEmpty()) return true;
        try {
            return LocalDate.parse(seededOn).isBefore(today);
        } catch (RuntimeException e) {
            return true;
        }
    }

    /**
     * Background thread. The sample cats whose history no longer reaches today; empty when the
     * samples are up to date or not loaded. Cats are matched by the ids recorded when they were
     * added; only when no ids were recorded (an older build) and all three sample names are
     * present are they matched by name, so the
     * owner must confirm the list before {@link #refresh} replaces anything.
     */
    public static List<Cat> outdatedSampleCats(Context context) {
        AppPrefs prefs = new AppPrefs(context);
        List<Cat> found = new ArrayList<>();
        if (!isSeededBefore(prefs.getSampleSeededOn(), LocalDate.now())) return found;
        Set<Long> ids = prefs.getSampleCatIds();
        List<Cat> cats = new CatDao(LitterboxdDbHelper.getInstance(context)).getAllCats();
        boolean legacy = isLegacySampleSet(ids, cats);
        for (Cat cat : cats) {
            if (isSampleCat(cat, ids, legacy)) found.add(cat);
        }
        return found;
    }

    /**
     * True for an install from before sample ids were recorded that still holds all three sample
     * cats. One cat that merely shares a sample name is the owner's own cat, not a sample.
     */
    static boolean isLegacySampleSet(Set<Long> recordedIds, List<Cat> cats) {
        if (!recordedIds.isEmpty()) return false;
        Set<String> names = new HashSet<>();
        for (Cat c : cats) names.add(c.getName());
        return names.containsAll(SAMPLE_NAMES);
    }

    static boolean isSampleCat(Cat cat, Set<Long> recordedIds, boolean legacy) {
        if (!recordedIds.isEmpty()) return recordedIds.contains(cat.getId());
        return legacy && SAMPLE_NAMES.contains(cat.getName());
    }

    /**
     * Background thread. Deletes the given sample cats (their reminders, rows and photo files)
     * and adds them again with history dated from today. Other cats are not touched, and the
     * selected cat stays selected unless it was one of the samples.
     */
    public static int refresh(Context context, List<Cat> sampleCats) {
        LitterboxdDbHelper db = LitterboxdDbHelper.getInstance(context);
        CatDao catDao = new CatDao(db);
        CareTaskDao taskDao = new CareTaskDao(db);
        DiaryDao diary = new DiaryDao(db);
        FileStorageHelper files = new FileStorageHelper(context);
        AppPrefs prefs = new AppPrefs(context);
        long selected = prefs.getSelectedCatId();
        boolean keepSelection = true;

        for (Cat cat : sampleCats) {
            long id = cat.getId();
            if (id == selected) keepSelection = false;
            CareReminderScheduler.cancelForCat(context, taskDao, id);
            List<String> diaryPhotos = diary.getPhotoPathsForCat(id);
            catDao.deleteCat(id); // check-ins, weights, meals, tasks and diary go too (ON DELETE CASCADE)
            for (String photo : diaryPhotos) {
                if (diary.countPhotoReferences(photo) == 0) files.deleteImage(photo);
            }
            String photo = cat.getPhotoPath();
            if (photo != null && photo.startsWith(FileStorageHelper.CAT_PHOTO_PREFIX)) files.deleteImage(photo);
            prefs.forgetCat(id);
        }
        prefs.setSampleCats(new HashSet<>(), "");
        if (!keepSelection) prefs.setSelectedCatId(-1L);

        int added = load(context);
        if (keepSelection && selected != -1L && catDao.getCatById(selected) != null) {
            prefs.setSelectedCatId(selected);
        }
        return added;
    }

    // ---- The cats ----

    private static long addMochi(Context context, LitterboxdDbHelper db, long now) {
        // Her diary is her first week home, so she arrived 7 days ago. Her 2nd birthday fell
        // during that week: an exact birthday (not an approximate age) gives "2 years" exactly.
        long id = insertCat(db, "Mochi", 2, 0, "Domestic Shorthair", "Female", true,
                "Calico", "Indoor only", now - 7 * DAY);
        CatDao catDao = new CatDao(db);
        Cat mochi = catDao.getCatById(id);
        if (mochi != null) {
            mochi.setBirthday(LocalDate.now().minusYears(2).plusDays(-3)
                    .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
            catDao.updateCat(mochi);
        }
        // A steady loss over two months (the trend pill and chart going down). The first two
        // readings are from the shelter's records, before she came home.
        weights(db, id, new double[]{4.6, 4.5, 4.3, 4.2}, new int[]{60, 30, 6, 1},
                "Shelter record", "Shelter record", "Vet weigh-in on arrival", "A little lighter again");
        meals(db, id, new String[][]{{"Breakfast", "08:00", "45"}, {"Dinner", "18:00", "45"}});
        finishTasks(context, id);

        // One-off tasks in every state: overdue, done, coming up, and no date or reminder at all.
        CareTaskDao tasks = new CareTaskDao(db);
        long litter = ownerTask(context, tasks, id, "Litter scoop", null, TaskFrequency.DAILY, 9, 0, null, now);
        complete(tasks, litter, now - 2 * 3_600_000L); // done earlier today
        long due = LocalDate.now().plusDays(12).atTime(10, 30)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        ownerTask(context, tasks, id, "Booster vaccination", "Booked at Willow Lane Vets",
                TaskFrequency.ONCE, 10, 30, due, now);
        long overdueDue = now - 3 * 86_400_000L; // 3 days ago
        ownerTask(context, tasks, id, "Microchip check", "Overdue initial check",
                TaskFrequency.ONCE, 10, 0, overdueDue, now);
        long bloodTest = ownerTask(context, tasks, id, "Kidney blood test", "New-cat health check",
                TaskFrequency.ONCE, 9, 30, now - 6 * DAY, now);
        complete(tasks, bloodTest, now - 5 * DAY); // a one-off in the Done list
        ownerTaskWithoutReminder(tasks, id, "Buy new kibble", "No date, no reminder", now);

        seedMochiCheckins(db, id);

        // Text-only diary pages (no photo): a milestone with tags and a memory with none.
        DiaryDao diary = new DiaryDao(db);
        textEntry(diary, id, DiaryEntry.Type.MILESTONE, "Two years young",
                "Mochi's 2nd birthday, and her first one with us. Celebrated with a sardine and "
                        + "an extra long nap in the sun.",
                3, now, "snack", "cuddles");
        textEntry(diary, id, DiaryEntry.Type.MEMORY, "Off her food",
                "Left most of her breakfast again and was sick on the rug. Booking a vet visit "
                        + "if she still isn't eating properly tomorrow.",
                1, now);

        seedMochiPhotos(context, db, id, now);
        return id;
    }

    /**
     * Settling in well for four days, then eating less for 3 days with repeated vomiting yesterday
     * and straining / little urine today -> "Urgent — contact a vet now" (urine_blockage_urgent)
     * plus "Worth a vet visit" (low_appetite_vomiting, superseding appetite_less_repeat).
     */
    private static void seedMochiCheckins(LitterboxdDbHelper db, long id) {
        DailyCheckinDao checkins = new DailyCheckinDao(db);
        for (int i = 6; i >= 3; i--) {
            checkin(checkins, id, i, answers("appetite", "normal", "water", "normal",
                    "litter", "normal", "energy", "normal", "mood", "normal"));
        }
        checkin(checkins, id, 2, answers("appetite", "less", "water", "normal",
                "litter", "normal", "vomiting", "once", "energy", "normal"));
        checkin(checkins, id, 1, answers("appetite", "less", "water", "normal",
                "litter", "normal", "vomiting", "repeated", "energy", "normal"));
        checkin(checkins, id, 0, answers("appetite", "less", "water", "normal",
                "litter", "straining", "urine_output", "little_or_none",
                "vomiting", "none", "energy", "normal"));
    }

    /**
     * Mochi's photos (bundled in res/raw) become her profile picture and her first diary pages.
     */
    private static void seedMochiPhotos(Context context, LitterboxdDbHelper db, long id, long now) {
        setProfilePhotoIfMissing(context, db, id, R.raw.sample_mochi_profile, "sample_mochi_profile.jpg");
        DiaryDao diary = new DiaryDao(db);
        diaryEntry(context, diary, id, DiaryEntry.Type.MILESTONE, "Eyes on the prize.",
                "She figured out exactly where the treat drawer is on her very first afternoon here. "
                        + "Those big amber eyes staring up at me from the floorboards are going to be absolutely impossible to say no to.",
                R.raw.sample_mochi_prize, "sample_mochi_", "prize", 6, now, "everyday", "snack");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "The inspection phase.",
                "I had to scoop her up before she could dart behind the boxes in the hallway. "
                        + "She just dangled there looking incredibly unimpressed with her new living arrangements, "
                        + "but at least we avoided a stressful game of hide-and-seek on day one.",
                R.raw.sample_mochi_inspection, "sample_mochi_", "inspection", 5, now, "funny", "everyday");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Airplane ears engaged.",
                "It's our first night together and she's already claimed my bed, "
                        + "though she still looks a little unsure about the new noises in the house. "
                        + "I'm hoping she settles down soon so we can both get some rest before her morning check-in.",
                R.raw.sample_mochi_cute, "sample_mochi_", "cute", 4, now, "cuddles", "everyday");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Tucked in.",
                "After a long first day of exploring her new territory, she finally crashed hard. "
                        + "Finding her curled up into a tiny calico bean on the softest blanket in the house absolutely melted my heart.",
                R.raw.sample_mochi_tiny, "sample_mochi_", "tiny", 3, now, "cuddles", "first_time");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Having a lot to say.",
                "She has only been here for a few hours, but she is already loudly demanding her dinner. "
                        + "I love that she's getting comfortable enough to march right up to the camera and shout at me like she owns the place.",
                R.raw.sample_mochi_yap, "sample_mochi_", "yap", 2, now, "funny", "everyday");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "First day blep.",
                "I looked over and caught her making this incredibly silly sleepy face with her tiny tongue sticking out. "
                        + "It seems like all the excitement and stress of moving in today has her completely exhausted.",
                R.raw.sample_mochi_blep, "sample_mochi_", "blep", 1, now, "funny", "everyday");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Officially settled.",
                "She finally curled her paws up on the polka-dot bedsheets for a proper nap to end her first day with me. "
                        + "Seeing her sleep so peacefully makes me think she is already feeling perfectly safe and right at home.",
                R.raw.sample_mochi_nap, "sample_mochi_", "nap", 0, now, "cuddles", "everyday");
    }

    private static long addBiscuit(Context context, LitterboxdDbHelper db, long now) {
        long id = insertCat(db, "Biscuit", 5, 0, "Maine Coon", "Male", true,
                "Brown tabby", "Indoor / Outdoor", now - 300 * DAY);
        weights(db, id, new double[]{6.9, 6.85, 6.8, 6.75, 6.7, 6.65, 6.5},
                new int[]{40, 34, 27, 20, 13, 7, 2},
                "Vet weigh-in", "Home scales", "Home scales", "Home scales",
                "Home scales", "Home scales", "Home scales");
        meals(db, id, new String[][]{{"Morning feed", "07:30", "70"}, {"Evening feed", "19:00", "60"}});
        finishTasks(context, id);

        // Biscuit is the established cat with a full care routine (the classic set of routines,
        // minus a generic "Meals" task: his feeding reminders above already cover meals).
        // Saved as the owner's own tasks, so the placeholder tidy-up never removes them.
        // Statuses are mixed so the demo shows both "To do" and "Done".
        CareTaskDao tasks = new CareTaskDao(db);
        long scoop = ownerTask(context, tasks, id, context.getString(R.string.default_task_poop_scoop),
                null, TaskFrequency.DAILY, 9, 0, null, now);
        complete(tasks, scoop, now - 2 * 3_600_000L); // done earlier today
        ownerTask(context, tasks, id, context.getString(R.string.default_task_play),
                null, TaskFrequency.DAILY, 18, 0, null, now);
        ownerTask(context, tasks, id, context.getString(R.string.default_task_brushing),
                null, TaskFrequency.DAILY, 19, 0, null, now);
        long vet = ownerTask(context, tasks, id, context.getString(R.string.default_task_vet),
                "Annual check-up booked", TaskFrequency.MONTHLY, 10, 0, null, now);
        int dayOfMonth = LocalDate.now().getDayOfMonth();
        complete(tasks, vet, now - Math.min(3, dayOfMonth - 1) * DAY); // done this month
        ownerTask(context, tasks, id, context.getString(R.string.default_task_grooming),
                null, TaskFrequency.MONTHLY, 10, 0, null, now);

        seedBiscuitCheckins(db, id);

        seedBiscuitPhotos(context, db, id, now);
        return id;
    }

    /**
     * Drinking more on each of the last 10 days -> "Worth watching" (water_rising_week),
     * plus more litter visits on 5 of the last 7 days vs 2 of 12 in the prior 14-day baseline
     * -> "Worth watching" (litter_baseline_double).
     * Today he is also grumpy and low on energy -> two "For you" cards in the Reading Corner.
     */
    private static void seedBiscuitCheckins(LitterboxdDbHelper db, long id) {
        DailyCheckinDao checkins = new DailyCheckinDao(db);
        Set<Integer> skippedDays = new HashSet<>(Arrays.asList(12, 19, 26, 33, 38, 41));

        // Days 42 down to 10: mostly normal with occasional isolated grumpy/low-energy days
        // and 2 "more litter visits" days (18 and 13) in the 14-day baseline window.
        for (int i = 42; i >= 10; i--) {
            if (skippedDays.contains(i)) continue;
            String energy = (i == 15 || i == 28) ? "low" : "normal";
            String mood = (i == 18 || i == 25) ? "grumpy" : "normal";
            if (i == 18 || i == 13) {
                checkin(checkins, id, i,
                        answers("appetite", "normal", "water", "normal", "urination_more", "no",
                                "litter", "more", "drinking_more", "no",
                                "energy", energy, "mood", mood));
                continue;
            }
            checkin(checkins, id, i,
                    answers("appetite", "normal", "water", "normal", "urination_more", "no",
                            "litter", "normal", "energy", energy, "mood", mood));
        }

        // Days 9 down to 7: water rising pattern starts
        for (int i = 9; i >= 7; i--) {
            checkin(checkins, id, i,
                    answers("appetite", "normal", "water", "more", "urination_more", "no",
                            "litter", "normal", "energy", "normal", "mood", "normal"));
        }

        // Days 6 down to 2: water rising + 5 "more litter visits" days (baseline comparison alert)
        for (int i = 6; i >= 2; i--) {
            checkin(checkins, id, i,
                    answers("appetite", "normal", "water", "more", "urination_more", "no",
                            "litter", "more", "drinking_more", "no",
                            "energy", "normal", "mood", "normal"));
        }

        // Day 1: water "more"
        checkin(checkins, id, 1,
                answers("appetite", "normal", "water", "more", "urination_more", "no",
                        "litter", "normal", "energy", "normal", "mood", "normal"));

        // Day 0: today's checkin
        checkin(checkins, id, 0,
                answers("appetite", "normal", "water", "more", "urination_more", "no", "litter", "normal",
                        "energy", "low", "mood", "grumpy"));
    }

    /**
     * Biscuit's photos (bundled in res/raw) become his profile picture and a diary spread over his
     * time at home. A profile picture the owner already chose is kept.
     */
    private static void seedBiscuitPhotos(Context context, LitterboxdDbHelper db, long id, long now) {
        setProfilePhotoIfMissing(context, db, id, R.raw.sample_biscuit_profile, "sample_biscuit.jpg");
        DiaryDao diary = new DiaryDao(db);
        diaryEntry(context, diary, id, DiaryEntry.Type.MILESTONE, "First bath (under protest)",
                "Biscuit's very first bath. He clung to the edge of the tub with both paws and gave "
                        + "me a look I will never forget. The rubber duck was his only friend.",
                R.raw.sample_biscuit_first_bath, "biscuit_first_bath", 210, now, "first_time", "funny");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Bubble bath, round two",
                "Round two went much better. He sat in the bubbles like a tiny king, wearing the "
                        + "duck as a crown, and only complained a little.",
                R.raw.sample_biscuit_bubbles, "biscuit_bubbles", 95, now, "funny");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Head chef, very grumpy",
                "Found him sitting in the frying pan on the (switched off!) cooker, looking deeply "
                        + "unimpressed that dinner was not ready yet.",
                R.raw.sample_biscuit_pan, "biscuit_pan", 40, now, "funny", "snack");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Trying to help with the laundry",
                "Biscuit climbed into the washing machine to supervise. Very proud of himself. "
                        + "Laundry postponed until the inspector left.",
                R.raw.sample_biscuit_laundry, "biscuit_laundry", 12, now, "funny", "everyday");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Sunbeam squint",
                "First sunny morning in weeks. He sat by the window with his eyes squeezed shut, "
                        + "soaking up every bit of warmth.",
                R.raw.sample_biscuit_sun, "biscuit_sun", 2, now, "everyday", "cuddles");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Is the ground lava?",
                "He absolutely refuses to step on the dry autumn leaves, claiming this single stone square as his designated safe zone. "
                        + "I guess our backyard patrol is officially paused until the walkway is clear.",
                R.raw.sample_biscuit_outing, "biscuit_outing", 15, now, "funny", "everyday");
    }

    /** Copies a bundled photo as the cat's profile picture, unless the cat already has one. */
    private static void setProfilePhotoIfMissing(Context context, LitterboxdDbHelper db, long catId,
                                                 int rawRes, String name) {
        CatDao catDao = new CatDao(db);
        Cat cat = catDao.getCatById(catId);
        if (cat == null || (cat.getPhotoPath() != null && !cat.getPhotoPath().isEmpty())) return;
        String file = copyPhoto(context, rawRes, FileStorageHelper.CAT_PHOTO_PREFIX + name);
        if (file != null) {
            cat.setPhotoPath(file);
            catDao.updateCat(cat);
        }
    }

    private static long addPip(Context context, LitterboxdDbHelper db, long now) {
        long id = insertCat(db, "Pip", 0, 5, "Domestic Shorthair", "Female", false,
                "Ginger tabby", "Indoor only", now - 35 * DAY);
        // About 100 g a week, the rapid-growth figure the kitten weight insight cites.
        weights(db, id, new double[]{1.8, 1.9, 2.0, 2.1, 2.2, 2.3},
                new int[]{35, 28, 21, 14, 7, 1},
                "Adoption checkup", "Weekly weigh-in", "Weekly weigh-in",
                "Weekly weigh-in", "Weekly weigh-in", "Weekly weigh-in");
        meals(db, id, new String[][]{{"Breakfast", "07:00", "25"}, {"Lunch", "12:30", "25"},
                {"Supper", "18:30", "25"}});
        finishTasks(context, id);

        seedPipCheckins(db, id);

        CareTaskDao tasks = new CareTaskDao(db);
        long overdueDue = now - 2 * 86_400_000L; // 2 days ago
        ownerTask(context, tasks, id, "Kitten flea treatment", "Sample overdue treatment",
                TaskFrequency.ONCE, 10, 0, overdueDue, now);

        seedPipPhotos(context, db, id, now);
        return id;
    }

    private static void seedPipCheckins(LitterboxdDbHelper db, long id) {
        DailyCheckinDao checkins = new DailyCheckinDao(db);
        Set<Integer> skippedDays = new HashSet<>(Arrays.asList(5, 11, 17, 23, 29, 34));
        for (int i = 35; i >= 1; i--) {
            if (skippedDays.contains(i)) continue;
            // A healthy, playful kitten: usual energy most days, extra playful now and then.
            checkin(checkins, id, i,
                    answers("appetite", "normal", "water", "normal", "litter", "normal",
                            "energy", i % 6 == 0 ? "high" : "normal", "mood", "normal"));
        }
    }

    /**
     * Pip's photos (bundled in res/raw) become her profile picture and her first diary pages.
     * Only Pip gets these: she is the cat whose first weeks at home the demo walks through.
     * A profile picture the owner already chose (built-in avatar or own photo) is kept.
     */
    private static void seedPipPhotos(Context context, LitterboxdDbHelper db, long id, long now) {
        setProfilePhotoIfMissing(context, db, id, R.raw.sample_pip_profile, "sample_pip.jpg");
        DiaryDao diary = new DiaryDao(db);
        diaryEntry(context, diary, id, DiaryEntry.Type.MILESTONE, "First belly-up nap",
                "Pip fell asleep on her back in my lap for the first time, paws folded like a "
                        + "little thank-you. I think she has decided she lives here now.",
                R.raw.sample_pip_smile, "smile", 18, now, "cuddles", "first_time");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Window seat inspector",
                "Spent the whole morning on the windowsill watching the street. In the low sun "
                        + "her shadow on the wall looked twice her size.",
                R.raw.sample_pip_window, "window", 12, now, "everyday");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Staring contest with her shadow",
                "Pip spotted her own shadow on the yellow wall and stared it down for a full "
                        + "minute. The shadow did not back off. Neither did Pip.",
                R.raw.sample_pip_shadow, "shadow", 7, now, "funny", "play");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Biggest yawn yet",
                "Woke up from her afternoon nap with the biggest yawn I have ever seen. "
                        + "All teeth, eyes squeezed shut, zero shame.",
                R.raw.sample_pip_yawn, "yawn", 2, now, "funny", "everyday");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Why are you like this?",
                "I found her aggressively resting her forehead against the metal table leg today. "
                        + "I can't tell if she's deep in thought or just actively ignoring me, "
                        + "but this goofy posture is definitely going into today's photo diary check-in.",
                R.raw.sample_pip_weird, "weird", 5, now, "funny", "everyday");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Pure sunshine.",
                "I caught her soaking up the bright sunshine on the pavement, looking absolutely blissful. "
                        + "That little squinty smile is all the serotonin I need, so I'm logging her mood as a perfect ten out of ten today.",
                R.raw.sample_pip_closeup, "closeup", 3, now, "everyday", "cuddles");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "The window inspector.",
                "I heard a strange rustling sound and found her trying to squeeze her head through the closed blinds to get a better look outside. "
                        + "The immediate look of guilt and airplane ears when I caught her in the act was absolutely priceless. "
                        + "I'm just glad she didn't break the plastic slats this time.",
                R.raw.sample_pip_windowcat, "windowcat", 15, now, "funny", "everyday");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "No paparazzi, please.",
                "She marched right up to me while I was taking pictures and stretched her paw out directly toward the camera lens. "
                        + "With those big, wide eyes, I think she is officially demanding that I put the phone down. "
                        + "It is definitely time to stop working and give her some undivided attention.",
                R.raw.sample_pip_scratch, "scratch", 10, now, "funny", "play");
        diaryEntry(context, diary, id, DiaryEntry.Type.MEMORY, "Turn off the lights.",
                "After a long morning of causing chaos, she finally crashed hard on the fuzzy grey blanket. "
                        + "She even threw her little paws completely over her face to block out the light while she snoozed. "
                        + "Seeing her curled up so peacefully like a little ginger shrimp is definitely the highlight of my day.",
                R.raw.sample_pip_silau, "silau", 4, now, "cuddles", "everyday");
    }

    /** A diary page with no photo (a text-only memory or milestone), dated {@code daysAgo} at 5 pm. */
    private static void textEntry(DiaryDao dao, long catId, DiaryEntry.Type type, String title,
                                  String text, int daysAgo, long now, String... tagKeys) {
        DiaryEntry entry = new DiaryEntry();
        entry.setCatId(catId);
        entry.setType(type);
        entry.setTitle(title);
        entry.setDescription(text);
        entry.setEntryAt(LocalDate.now().minusDays(daysAgo).atTime(17, 0)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        entry.setTags(new ArrayList<>(Arrays.asList(tagKeys)));
        entry.setCreatedAt(now);
        entry.setUpdatedAt(now);
        dao.insertEntry(entry);
    }

    /** One diary page with a bundled photo, dated {@code daysAgo} days back at 5 pm. */
    private static void diaryEntry(Context context, DiaryDao dao, long catId, DiaryEntry.Type type,
                                   String title, String text, int photoRes, String photoKey,
                                   int daysAgo, long now, String... tagKeys) {
        diaryEntry(context, dao, catId, type, title, text, photoRes, "sample_pip_", photoKey, daysAgo, now, tagKeys);
    }

    private static void diaryEntry(Context context, DiaryDao dao, long catId, DiaryEntry.Type type,
                                   String title, String text, int photoRes, String prefix, String photoKey,
                                   int daysAgo, long now, String... tagKeys) {
        DiaryEntry entry = new DiaryEntry();
        entry.setCatId(catId);
        entry.setType(type);
        entry.setTitle(title);
        entry.setDescription(text);
        entry.setEntryAt(LocalDate.now().minusDays(daysAgo).atTime(17, 0)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        entry.setPhotoPath(copyPhoto(context, photoRes,
                FileStorageHelper.DIARY_PHOTO_PREFIX + prefix + photoKey + ".jpg"));
        entry.setTags(new ArrayList<>(Arrays.asList(tagKeys)));
        entry.setCreatedAt(now);
        entry.setUpdatedAt(now);
        dao.insertEntry(entry);
    }

    /**
     * Copies a bundled sample photo into the app's private storage, where every cat and diary
     * photo lives, and returns its file name (null if the copy failed: the entry keeps no photo).
     */
    private static String copyPhoto(Context context, int rawRes, String fileName) {
        File out = new FileStorageHelper(context).getInternalImageFile(fileName);
        try (InputStream in = context.getResources().openRawResource(rawRes);
             OutputStream os = new FileOutputStream(out)) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) os.write(buffer, 0, n);
            return fileName;
        } catch (IOException e) {
            Log.w("SampleData", "Could not copy sample photo " + fileName, e);
            return null;
        }
    }

    // ---- Helpers ----

    private static long insertCat(LitterboxdDbHelper db, String name, int years, int months,
                                  String breed, String sex, boolean neutered, String coat,
                                  String lifestyle, long createdAt) {
        Cat cat = new Cat();
        cat.setName(name);
        cat.setApproxAgeYears(years);
        cat.setApproxAgeMonths(months);
        cat.setBreed(breed);
        cat.setSex(sex);
        cat.setNeutered(neutered);
        cat.setCoatColor(coat);
        cat.setLifestyle(lifestyle);
        cat.setCreatedAt(createdAt);
        return new CatDao(db).insertCat(cat);
    }

    /** Weight logs (kg) taken {@code daysAgo} days back; the profile weight is the newest one. */
    private static void weights(LitterboxdDbHelper db, long catId, double[] kg, int[] daysAgo,
                                String... notes) {
        WeightLogDao dao = new WeightLogDao(db);
        long now = System.currentTimeMillis();
        int newest = 0;
        for (int i = 0; i < kg.length; i++) {
            WeightLog log = new WeightLog();
            log.setCatId(catId);
            log.setWeight(kg[i]);
            log.setDate(now - daysAgo[i] * DAY);
            log.setNotes(i < notes.length ? notes[i] : "");
            dao.insertWeightLog(log);
            if (daysAgo[i] < daysAgo[newest]) newest = i;
        }
        CatDao catDao = new CatDao(db);
        Cat cat = catDao.getCatById(catId);
        if (cat != null) {
            cat.setWeight(kg[newest]);
            catDao.updateCat(cat);
        }
    }

    /** Rows of {label, "HH:mm", grams}. */
    private static void meals(LitterboxdDbHelper db, long catId, String[][] rows) {
        FeedingScheduleDao dao = new FeedingScheduleDao(db);
        for (String[] row : rows) {
            FeedingMeal meal = new FeedingMeal();
            meal.setCatId(catId);
            meal.setMealLabel(row[0]);
            meal.setMealTime(row[1]);
            meal.setPortionGrams(Double.parseDouble(row[2]));
            dao.insertFeedingMeal(meal);
        }
    }

    /** Feeding reminders from the schedule (same path as a real cat), then mark the cat prepared. */
    private static void finishTasks(Context context, long catId) {
        CareTaskSetup.syncFeedingTasks(context, catId);
        new AppPrefs(context).setCareTasksPrepared(catId);
    }

    private static long ownerTask(Context context, CareTaskDao dao, long catId, String name,
                                  String description, TaskFrequency frequency, int hour, int minute,
                                  Long dueAt, long now) {
        CareTask task = new CareTask();
        task.setCatId(catId);
        task.setName(name);
        task.setDescription(description);
        task.setFrequency(frequency);
        task.setReminderHour(hour);
        task.setReminderMinute(minute);
        task.setDueAt(dueAt);
        task.setCreatedAt(now);
        task.setId(dao.insertTask(task));
        CareReminderScheduler.schedule(context, task);
        return task.getId();
    }

    /** A one-off task with no due date and no reminder (nothing is scheduled for it). */
    private static long ownerTaskWithoutReminder(CareTaskDao dao, long catId, String name,
                                                 String description, long now) {
        CareTask task = new CareTask();
        task.setCatId(catId);
        task.setName(name);
        task.setDescription(description);
        task.setFrequency(TaskFrequency.ONCE);
        task.setCreatedAt(now);
        task.setId(dao.insertTask(task));
        return task.getId();
    }

    /**
     * Saves a check-in for {@code daysAgo} days back, logged that evening at 8:30 pm (today's:
     * half an hour ago), so the Diary's care history spreads them over their own days.
     */
    private static void checkin(DailyCheckinDao dao, long catId, int daysAgo,
                                Map<String, List<String>> answers) {
        long checkinId = dao.saveCheckin(catId, LocalDate.now().minusDays(daysAgo).toString(), answers);
        long loggedAt = daysAgo == 0
                ? System.currentTimeMillis() - 30 * 60_000L
                : LocalDate.now().minusDays(daysAgo).atTime(20, 30)
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        dao.setLoggedAt(checkinId, loggedAt);
    }

    private static void complete(CareTaskDao dao, long taskId, long at) {
        dao.insertLog(taskId, at);
        CareTask task = dao.getTaskById(taskId);
        if (task != null) {
            task.setLastCompletedAt(at);
            dao.updateTask(task);
        }
    }

    /** answers("water", "more", "litter", "normal") -> {water=[more], litter=[normal]} */
    private static Map<String, List<String>> answers(String... pairs) {
        Map<String, List<String>> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(pairs[i], Collections.singletonList(pairs[i + 1]));
        }
        return map;
    }
}
