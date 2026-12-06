package com.litterboxd.app.ui.onboarding;

import android.app.TimePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.URLSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.litterboxd.app.R;
import com.litterboxd.app.data.CareTaskSetup;
import com.litterboxd.app.data.dao.CatDao;
import com.litterboxd.app.data.dao.FeedingScheduleDao;
import com.litterboxd.app.data.db.LitterboxdDbHelper;
import com.litterboxd.app.data.model.Cat;
import com.litterboxd.app.data.model.FeedingMeal;
import com.litterboxd.app.data.session.AppPrefs;
import com.litterboxd.app.ui.home.HomeActivity;
import com.litterboxd.app.util.AgeUtils;
import com.litterboxd.app.util.AppExecutors;
import com.litterboxd.app.util.DateFormatUtils;
import com.litterboxd.app.util.FeedingGuidance;
import com.litterboxd.app.util.Validators;
import com.litterboxd.app.util.FormErrors;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Onboarding mode (default): step 3; Save/Skip/Back complete onboarding and open Home.
 * Edit mode (EXTRA_EDIT_MODE): loads the cat's meals; Save replaces them and Back just closes.
 */
public class FeedingScheduleActivity extends AppCompatActivity {

    public static final String EXTRA_CAT_ID = "cat_id";
    public static final String EXTRA_EDIT_MODE = "edit_mode";

    private Spinner spinnerMealsPerDay;
    private LinearLayout containerMealRows;
    private ProgressBar progressBar;
    private MaterialButton btnSaveSchedule, btnSkipSchedule;

    private long catId = -1L;
    private boolean editMode;
    private AppPrefs appPrefs;
    private FeedingScheduleDao feedingScheduleDao;
    private final List<MealRowView> mealRowViews = new ArrayList<>();
    private LinearLayout layoutMealNote;
    private TextView tvMealNote;
    /** The cat's age in months for the meal-count note; -1 until loaded (or if unknown). */
    private int catAgeMonths = -1;
    private BottomSheetDialog tipsDialog;

    private static class MealRowView {
        TextInputEditText etLabel;
        MaterialButton btnTime;
        TextInputEditText etPortion;
        TextInputLayout tilPortion;
        int hour = 8;
        int minute = 0;
    }

    private static final int DEFAULT_PORTION_GRAMS = 50;
    private static final String STATE_LABELS = "meal_labels";
    private static final String STATE_HOURS = "meal_hours";
    private static final String STATE_MINUTES = "meal_minutes";
    private static final String STATE_PORTIONS = "meal_portions";
    private static final String STATE_TIPS_OPEN = "feeding_tips_open";
    /** Meal counts offered. Above the usual range only shows a note; nothing is blocked. */
    private static final int MAX_MEALS_PER_DAY = 6;

    // Row values to re-apply the next time the rows are rebuilt (after rotation or a meal-count change).
    private String[] pendingLabels, pendingPortions;
    private int[] pendingHours, pendingMinutes;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_feeding_schedule);

        catId = getIntent().getLongExtra(EXTRA_CAT_ID, -1L);
        editMode = getIntent().getBooleanExtra(EXTRA_EDIT_MODE, false);
        appPrefs = new AppPrefs(this);
        feedingScheduleDao = new FeedingScheduleDao(LitterboxdDbHelper.getInstance(this));

        spinnerMealsPerDay = findViewById(R.id.spinnerMealsPerDay);
        containerMealRows = findViewById(R.id.containerMealRows);
        progressBar = findViewById(R.id.progressBar);
        btnSaveSchedule = findViewById(R.id.btnSaveSchedule);
        btnSkipSchedule = findViewById(R.id.btnSkipSchedule);

        if (savedInstanceState != null) {
            pendingLabels = savedInstanceState.getStringArray(STATE_LABELS);
            pendingHours = savedInstanceState.getIntArray(STATE_HOURS);
            pendingMinutes = savedInstanceState.getIntArray(STATE_MINUTES);
            pendingPortions = savedInstanceState.getStringArray(STATE_PORTIONS);
        }

        Integer[] mealCounts = new Integer[MAX_MEALS_PER_DAY];
        for (int i = 0; i < mealCounts.length; i++) mealCounts[i] = i + 1;
        ArrayAdapter<Integer> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, mealCounts);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerMealsPerDay.setAdapter(adapter);
        spinnerMealsPerDay.setSelection(1); // default 2 meals

        spinnerMealsPerDay.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                int count = (Integer) spinnerMealsPerDay.getSelectedItem();
                buildMealRows(count);
                updateMealNote();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        layoutMealNote = findViewById(R.id.layoutMealNote);
        tvMealNote = findViewById(R.id.tvMealNote);
        findViewById(R.id.btnFeedingTips).setOnClickListener(v -> showFeedingTips());
        if (savedInstanceState != null && savedInstanceState.getBoolean(STATE_TIPS_OPEN)) {
            showFeedingTips();
        }

        btnSaveSchedule.setOnClickListener(v -> saveScheduleAndFinish());
        btnSkipSchedule.setOnClickListener(v -> finishOnboarding());

        if (editMode) {
            findViewById(R.id.tvStepIndicator).setVisibility(View.GONE);
            btnSkipSchedule.setVisibility(View.GONE);
            if (savedInstanceState == null) loadExistingMeals();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadCatAge(); // again on return, in case the cat's age was edited meanwhile
    }

    /** Reads the cat's age so the meal-count note can match its life stage. */
    private void loadCatAge() {
        if (catId == -1L) return;
        CatDao catDao = new CatDao(LitterboxdDbHelper.getInstance(this));
        AppExecutors.getInstance().diskIO().execute(() -> {
            Cat cat = catDao.getCatById(catId);
            int months = cat == null ? -1
                    : AgeUtils.ageInMonths(cat.getBirthday(), cat.getApproxAgeYears(), cat.getApproxAgeMonths());
            AppExecutors.getInstance().mainThread().execute(() -> {
                if (isFinishing() || isDestroyed()) return;
                catAgeMonths = months;
                updateMealNote();
            });
        });
    }

    /** Shows a calm, age-aware note when the meal count is outside the usual range. Never blocks saving. */
    private void updateMealNote() {
        Object selected = spinnerMealsPerDay.getSelectedItem();
        int meals = selected instanceof Integer ? (Integer) selected : 0;
        int text;
        switch (FeedingGuidance.noteFor(catAgeMonths, meals)) {
            case YOUNG_KITTEN_FEW: text = R.string.meal_note_young_kitten_few; break;
            case YOUNG_KITTEN_MANY: text = R.string.meal_note_young_kitten_many; break;
            case OLDER_KITTEN_MANY: text = R.string.meal_note_older_kitten_many; break;
            case ADULT_MANY: text = R.string.meal_note_adult_many; break;
            case SENIOR_MANY: text = R.string.meal_note_senior_many; break;
            default: text = 0;
        }
        if (text == 0) {
            layoutMealNote.setVisibility(View.GONE);
        } else {
            tvMealNote.setText(text);
            layoutMealNote.setVisibility(View.VISIBLE);
        }
    }

    /** Optional tips in a bottom sheet, each with links to its sources. */
    private void showFeedingTips() {
        if (tipsDialog != null && tipsDialog.isShowing()) return;
        View sheet = LayoutInflater.from(this).inflate(R.layout.dialog_feeding_tips, null);
        LinearLayout container = sheet.findViewById(R.id.containerFeedingTips);
        addTip(container, R.string.feeding_tip_routine_title, R.string.feeding_tip_routine_body,
                R.string.source_vca, R.string.url_vca_feeding, R.string.source_cornell, R.string.url_cornell_feeding);
        addTip(container, R.string.feeding_tip_portions_title, R.string.feeding_tip_portions_body,
                R.string.source_hills, R.string.url_hills_feeding);
        addTip(container, R.string.feeding_tip_food_title, R.string.feeding_tip_food_body,
                R.string.source_petsafe, R.string.url_petsafe_feeding);
        addTip(container, R.string.feeding_tip_vet_title, R.string.feeding_tip_vet_body,
                R.string.source_vca, R.string.url_vca_feeding, R.string.source_cornell, R.string.url_cornell_feeding);

        tipsDialog = new BottomSheetDialog(this);
        tipsDialog.setContentView(sheet);
        tipsDialog.getBehavior().setSkipCollapsed(true);
        tipsDialog.setOnShowListener(d -> {
            // Let the sheet's own rounded, ink-edged background show instead of the default surface.
            View bottomSheet = tipsDialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) bottomSheet.setBackgroundResource(android.R.color.transparent);
        });
        tipsDialog.show();
    }

    /** @param sources pairs of (source name string, source URL string) */
    private void addTip(LinearLayout container, int titleRes, int bodyRes, int... sources) {
        View tip = LayoutInflater.from(this).inflate(R.layout.item_feeding_tip, container, false);
        TextView title = tip.findViewById(R.id.tvTipTitle);
        title.setText(titleRes);
        ViewCompat.setAccessibilityHeading(title, true);
        ((TextView) tip.findViewById(R.id.tvTipBody)).setText(bodyRes);

        SpannableStringBuilder links = new SpannableStringBuilder();
        for (int i = 0; i + 1 < sources.length; i += 2) {
            if (links.length() > 0) links.append(" · ");
            int start = links.length();
            links.append(getString(sources[i]));
            links.setSpan(new URLSpan(getString(sources[i + 1])), start, links.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        String prefix = getResources().getQuantityString(R.plurals.feeding_tips_sources, sources.length / 2, "");
        links.insert(0, prefix);
        TextView tvSources = tip.findViewById(R.id.tvTipSources);
        tvSources.setText(links);
        tvSources.setMovementMethod(LinkMovementMethod.getInstance());
        container.addView(tip);
    }

    /** Edit mode: shows the cat's saved meals instead of the defaults. */
    private void loadExistingMeals() {
        AppExecutors.getInstance().diskIO().execute(() -> {
            List<FeedingMeal> meals = feedingScheduleDao.getFeedingMealsForCat(catId);
            AppExecutors.getInstance().mainThread().execute(() -> {
                if (meals.isEmpty()) return; // keep the default rows
                int count = Math.min(meals.size(), spinnerMealsPerDay.getCount());
                pendingLabels = new String[count];
                pendingPortions = new String[count];
                pendingHours = new int[count];
                pendingMinutes = new int[count];
                for (int i = 0; i < count; i++) {
                    FeedingMeal meal = meals.get(i);
                    pendingLabels[i] = meal.getMealLabel();
                    pendingPortions[i] = DateFormatUtils.formatGrams(meal.getPortionGrams());
                    int[] time = parseTime(meal.getMealTime());
                    pendingHours[i] = time[0];
                    pendingMinutes[i] = time[1];
                }
                if (spinnerMealsPerDay.getSelectedItemPosition() == count - 1) {
                    buildMealRows(count); // selection unchanged, so the listener will not fire
                } else {
                    spinnerMealsPerDay.setSelection(count - 1);
                }
            });
        });
    }

    /** Parses "HH:mm" (also tolerates older "hh:mm AM/PM" values); falls back to 08:00. */
    private static int[] parseTime(String time) {
        try {
            String[] parts = time.trim().split("[: ]");
            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);
            if (parts.length > 2) {
                boolean pm = parts[2].equalsIgnoreCase("PM");
                if (hour == 12) hour = 0;
                if (pm) hour += 12;
            }
            return new int[]{hour, minute};
        } catch (RuntimeException e) {
            return new int[]{8, 0};
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingLabels == null) captureRows(); // rows not built yet: keep what is pending
        outState.putStringArray(STATE_LABELS, pendingLabels);
        outState.putIntArray(STATE_HOURS, pendingHours);
        outState.putIntArray(STATE_MINUTES, pendingMinutes);
        outState.putStringArray(STATE_PORTIONS, pendingPortions);
        outState.putBoolean(STATE_TIPS_OPEN, tipsDialog != null && tipsDialog.isShowing());
    }

    @Override
    protected void onDestroy() {
        if (tipsDialog != null) {
            tipsDialog.dismiss();
            tipsDialog = null;
        }
        super.onDestroy();
    }

    /** Copies what the user typed in the current rows into the pending arrays. */
    private void captureRows() {
        int n = mealRowViews.size();
        pendingLabels = new String[n];
        pendingPortions = new String[n];
        pendingHours = new int[n];
        pendingMinutes = new int[n];
        for (int i = 0; i < n; i++) {
            MealRowView row = mealRowViews.get(i);
            pendingLabels[i] = row.etLabel.getText() != null ? row.etLabel.getText().toString() : "";
            pendingPortions[i] = row.etPortion.getText() != null ? row.etPortion.getText().toString() : "";
            pendingHours[i] = row.hour;
            pendingMinutes[i] = row.minute;
        }
    }

    private void buildMealRows(int count) {
        if (pendingLabels == null && !mealRowViews.isEmpty()) {
            captureRows();
        }
        containerMealRows.removeAllViews();
        mealRowViews.clear();

        String[] defaultLabels = getResources().getStringArray(R.array.default_meal_labels);
        LayoutInflater inflater = LayoutInflater.from(this);

        for (int i = 0; i < count; i++) {
            View rowLayout = inflater.inflate(R.layout.item_meal_row, containerMealRows, false);
            ((TextView) rowLayout.findViewById(R.id.tvMealHeader)).setText(getString(R.string.meal_header, i + 1));

            TextInputEditText etLabel = rowLayout.findViewById(R.id.etMealLabel);
            etLabel.setText(i < defaultLabels.length ? defaultLabels[i] : getString(R.string.meal_header, i + 1));

            MaterialButton btnTime = rowLayout.findViewById(R.id.btnMealTime);
            // 08:00, 12:00, 16:00, 20:00, then 22:00 and 06:00 for a 5th and 6th meal, so no two
            // default meals share a time (the owner can change any of them).
            int defaultHour = i < 4 ? 8 + i * 4 : (i == 4 ? 22 : 6);
            final MealRowView mealRow = new MealRowView();
            mealRow.etLabel = etLabel;
            mealRow.btnTime = btnTime;
            mealRow.hour = defaultHour;
            mealRow.minute = 0;
            btnTime.setText(DateFormatUtils.formatClock(defaultHour, 0));
            btnTime.setOnClickListener(v -> {
                new TimePickerDialog(this, (view, hourOfDay, minute) -> {
                    mealRow.hour = hourOfDay;
                    mealRow.minute = minute;
                    btnTime.setText(DateFormatUtils.formatClock(hourOfDay, minute));
                }, mealRow.hour, mealRow.minute, android.text.format.DateFormat.is24HourFormat(this)).show();
            });

            TextInputEditText etPortion = rowLayout.findViewById(R.id.etMealPortion);
            etPortion.setText(String.valueOf(DEFAULT_PORTION_GRAMS));
            mealRow.etPortion = etPortion;
            mealRow.tilPortion = rowLayout.findViewById(R.id.tilMealPortion);

            if (pendingLabels != null && i < pendingLabels.length) {
                etLabel.setText(pendingLabels[i]);
                etPortion.setText(pendingPortions[i]);
                mealRow.hour = pendingHours[i];
                mealRow.minute = pendingMinutes[i];
                btnTime.setText(DateFormatUtils.formatClock(mealRow.hour, mealRow.minute));
            }

            containerMealRows.addView(rowLayout);
            mealRowViews.add(mealRow);
        }
        pendingLabels = null;
        pendingPortions = null;
        pendingHours = null;
        pendingMinutes = null;
    }

    private void saveScheduleAndFinish() {
        // Read the rows on the UI thread; the worker thread only writes to the database.
        List<FeedingMeal> meals = new ArrayList<>();
        for (MealRowView row : mealRowViews) {
            Double portion = Validators.parseDecimal(row.etPortion.getText() != null ? row.etPortion.getText().toString() : "");
            if (portion == null || !Validators.isValidPortion(portion)) {
                FormErrors.show(row.tilPortion, getString(R.string.error_invalid_portion));
                return;
            }
            row.tilPortion.setError(null);

            FeedingMeal meal = new FeedingMeal();
            meal.setCatId(catId);
            String label = row.etLabel.getText() != null ? row.etLabel.getText().toString().trim() : "";
            meal.setMealLabel(label.isEmpty() ? getString(R.string.meal_default_label) : label);
            meal.setMealTime(String.format(Locale.US, "%02d:%02d", row.hour, row.minute));
            meal.setPortionGrams(portion);
            meals.add(meal);
        }

        progressBar.setVisibility(View.VISIBLE);
        btnSaveSchedule.setEnabled(false);

        AppExecutors.getInstance().diskIO().execute(() -> {
            if (catId != -1L) {
                feedingScheduleDao.deleteFeedingMealsForCat(catId);
                for (FeedingMeal meal : meals) {
                    feedingScheduleDao.insertFeedingMeal(meal);
                }
                // One daily reminder per meal for this cat; edits update them, never duplicate.
                CareTaskSetup.syncFeedingTasks(this, catId);
            }

            if (!editMode) appPrefs.setOnboardingComplete(true);

            AppExecutors.getInstance().mainThread().execute(() -> {
                progressBar.setVisibility(View.GONE);
                if (editMode) {
                    finish();
                } else {
                    navigateToHome();
                }
            });
        });
    }

    /**
     * Onboarding: the cat was already saved in step 2, so going back to step 1 would let the
     * user add the same cat twice. Back here behaves like Skip instead.
     * Edit mode: Back just closes without saving.
     */
    @Override
    public void onBackPressed() {
        if (editMode) {
            super.onBackPressed();
        } else {
            finishOnboarding();
        }
    }

    private void finishOnboarding() {
        appPrefs.setOnboardingComplete(true);
        navigateToHome();
    }

    private void navigateToHome() {
        Intent intent = new Intent(this, HomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
