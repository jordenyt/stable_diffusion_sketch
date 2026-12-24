package com.jsoft.diffusionpaint.helper;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.ImageView;
import android.widget.MultiAutoCompleteTextView;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputLayout;
import com.jsoft.diffusionpaint.R;
import com.jsoft.diffusionpaint.dto.Sketch;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Shared setup helpers for the Material 3 Generate / Diffuse bottom sheet. */
public final class PromptSheetHelper {

    private PromptSheetHelper() {}

    public static void expandOnShow(BottomSheetDialog dialog) {
        dialog.setOnShowListener(d -> {
            View bottomSheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(bottomSheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
            }
        });
    }

    public static void attachPromptAutocomplete(
            Context context, SharedPreferences prefs, MultiAutoCompleteTextView promptView) {
        List<String> acList = new ArrayList<>();
        try {
            JSONArray jsonArray = new JSONArray(prefs.getString("autoCompletePhrases", "[]"));
            for (int i = 0; i < jsonArray.length(); i++) {
                acList.add(jsonArray.getString(i));
            }
            if (Sketch.loraList != null) {
                for (int i = 0; i < Sketch.loraList.length(); i++) {
                    acList.add("<lora:" + Sketch.loraList.getString(i).replace("/", "\\") + ">");
                }
            }
        } catch (JSONException ignored) {}

        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_list_item_1, acList);
        promptView.setAdapter(adapter);
        promptView.setThreshold(1);
        promptView.setTokenizer(new MultiAutoCompleteTextView.CommaTokenizer());
    }

    public static void setupNegativePromptToggle(
            View toggleRow,
            TextInputLayout negLayout,
            MultiAutoCompleteTextView negInput,
            TextView summaryView,
            ImageView chevronView,
            String initialText) {
        String text = initialText == null ? "" : initialText;
        negInput.setText(text);
        boolean startExpanded = !text.trim().isEmpty();
        negLayout.setVisibility(startExpanded ? View.VISIBLE : View.GONE);
        chevronView.setRotation(startExpanded ? 180f : 0f);
        summaryView.setText(startExpanded ? "" : "Tap to add");

        toggleRow.setOnClickListener(v -> {
            boolean show = negLayout.getVisibility() != View.VISIBLE;
            negLayout.setVisibility(show ? View.VISIBLE : View.GONE);
            chevronView.animate().rotation(show ? 180f : 0f).setDuration(150).start();
            if (show) {
                summaryView.setText("");
            } else {
                String current = negInput.getText() == null ? "" : negInput.getText().toString().trim();
                summaryView.setText(current.isEmpty() ? "Tap to add" : current);
            }
        });
    }

    public static void bindModeDropdown(
            Context context,
            TextInputLayout modeLayout,
            AutoCompleteTextView modeView,
            MaterialButton generateButton,
            List<String> labels,
            String initialSelection) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                context, android.R.layout.simple_dropdown_item_1line, labels);
        modeView.setAdapter(adapter);

        if (labels.isEmpty()) {
            modeView.setText("", false);
            modeLayout.setHelperText(context.getString(R.string.no_workflows_hint));
            generateButton.setEnabled(false);
        } else {
            modeLayout.setHelperText(null);
            generateButton.setEnabled(true);
            String selection = (initialSelection != null && labels.contains(initialSelection))
                    ? initialSelection : labels.get(0);
            modeView.setText(selection, false);
        }
    }

    public static void setupBatchSlider(Slider slider, TextView valueBadge) {
        valueBadge.setText(String.valueOf(Math.round(slider.getValue())));
        slider.addOnChangeListener((s, value, fromUser) ->
                valueBadge.setText(String.valueOf(Math.round(value))));
    }

    public static int aspectChipId(String aspectRatio) {
        if (Sketch.ASPECT_RATIO_PORTRAIT.equals(aspectRatio)) return R.id.chip_aspect_3_4;
        if (Sketch.ASPECT_RATIO_LANDSCAPE.equals(aspectRatio)) return R.id.chip_aspect_4_3;
        if (Sketch.ASPECT_RATIO_WIDE.equals(aspectRatio)) return R.id.chip_aspect_16_9;
        if (Sketch.ASPECT_RATIO_TALL.equals(aspectRatio)) return R.id.chip_aspect_9_16;
        return R.id.chip_aspect_1_1;
    }

    public static String aspectFromChipGroup(ChipGroup group) {
        int id = group.getCheckedChipId();
        if (id == R.id.chip_aspect_3_4) return Sketch.ASPECT_RATIO_PORTRAIT;
        if (id == R.id.chip_aspect_4_3) return Sketch.ASPECT_RATIO_LANDSCAPE;
        if (id == R.id.chip_aspect_16_9) return Sketch.ASPECT_RATIO_WIDE;
        if (id == R.id.chip_aspect_9_16) return Sketch.ASPECT_RATIO_TALL;
        return Sketch.ASPECT_RATIO_SQUARE;
    }
}
