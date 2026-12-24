package com.wsjtz.android;

import android.text.Editable;
import android.text.TextWatcher;

import java.util.function.Consumer;

/** Minimal {@link TextWatcher} that forwards only the final text, for the many plain-text settings fields that don't need before/during callbacks. */
final class SimpleTextWatcher implements TextWatcher {
    private final Consumer<String> onChanged;

    SimpleTextWatcher(Consumer<String> onChanged) {
        this.onChanged = onChanged;
    }

    @Override
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
    }

    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {
    }

    @Override
    public void afterTextChanged(Editable s) {
        onChanged.accept(s.toString());
    }
}
