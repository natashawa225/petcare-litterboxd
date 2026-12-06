package com.litterboxd.app.util;

import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;

import com.google.android.material.textfield.TextInputLayout;
import com.litterboxd.app.R;

/** Field errors that go away as soon as the owner edits the field, instead of lingering until the next save. */
public final class FormErrors {

    private FormErrors() {}

    public static void show(TextInputLayout field, CharSequence message) {
        field.setError(message);
        EditText input = field.getEditText();
        if (input == null || input.getTag(R.id.tag_clears_error) != null) return;
        input.setTag(R.id.tag_clears_error, Boolean.TRUE);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (field.getError() != null) field.setError(null);
            }
        });
    }
}
