package com.jsoft.diffusionpaint.helper;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.Filter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.jsoft.diffusionpaint.R;
import com.jsoft.diffusionpaint.dto.Sketch;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Option B runtime parameter override UI: collapsible chip strip + adaptive Add/Edit dialog. */
public final class ParamOverrideHelper {

    public enum ParamKind { LORA, SLIDER, SIZE, INT, FLOAT, BOOLEAN, STRING }

    public static final class ParamSpec {
        public final String key;
        public final Object defaultValue;
        public final ParamKind kind;
        public final String pairedStrengthKey;
        public final float sliderMin;
        public final float sliderMax;
        public final float sliderStep;

        ParamSpec(String key, Object defaultValue, ParamKind kind, String pairedStrengthKey,
                  float sliderMin, float sliderMax, float sliderStep) {
            this.key = key;
            this.defaultValue = defaultValue;
            this.kind = kind;
            this.pairedStrengthKey = pairedStrengthKey;
            this.sliderMin = sliderMin;
            this.sliderMax = sliderMax;
            this.sliderStep = sliderStep;
        }
    }

    private static final Set<String> SYSTEM_PLACEHOLDERS = new HashSet<>(Arrays.asList(
            "$positive", "$negative", "$background", "$sketch", "$mask",
            "$reference", "$batchSize", "$width", "$height", "$size", "$paint"
    ));

    private static final Set<String> IGNORED_DEFAULT_KEYS = new HashSet<>(Arrays.asList(
            "type", "baseImage", "prompt", "negPrompt"
    ));

    private ParamOverrideHelper() {}

    public static boolean isSystemPlaceholder(Object value) {
        return value instanceof String && SYSTEM_PLACEHOLDERS.contains(value);
    }

    public static ParamKind classifyKind(String key, Object defaultValue) {
        String lk = key == null ? "" : key.toLowerCase(Locale.ROOT);
        if (defaultValue instanceof Boolean) {
            return ParamKind.BOOLEAN;
        }
        if ("sdsize".equals(lk)) {
            return ParamKind.SIZE;
        }
        if (defaultValue instanceof String && lk.contains("lora")) {
            return ParamKind.LORA;
        }
        if (defaultValue instanceof Number) {
            if ("denoise".equals(lk) || "feathering".equals(lk)
                    || lk.contains("str")
                    || "left".equals(lk) || "right".equals(lk)
                    || "top".equals(lk) || "bottom".equals(lk)) {
                return ParamKind.SLIDER;
            }
            if (defaultValue instanceof Integer || defaultValue instanceof Long) {
                return ParamKind.INT;
            }
            return ParamKind.FLOAT;
        }
        return ParamKind.STRING;
    }

    public static String findPairedStrengthKey(String loraKey, Set<String> availableKeys) {
        if (loraKey == null || availableKeys == null) {
            return null;
        }
        String lk = loraKey.toLowerCase(Locale.ROOT);
        if (!lk.contains("lora") || lk.contains("str")) {
            return null;
        }
        String[] candidates = new String[] {
                loraKey + "_str",
                loraKey + "Str",
                loraKey + "_strength",
                loraKey + "Strength"
        };
        for (String c : candidates) {
            if (availableKeys.contains(c)) {
                return c;
            }
        }
        return null;
    }

    public static Object parseTypedValue(ParamKind kind, String raw) {
        if (raw == null) {
            return kind == ParamKind.STRING ? "" : null;
        }
        String trimmed = raw.trim();
        switch (kind) {
            case SIZE:
            case INT:
                if (trimmed.isEmpty()) return null;
                try {
                    return Integer.parseInt(trimmed);
                } catch (NumberFormatException e) {
                    return null;
                }
            case SLIDER:
            case FLOAT:
                if (trimmed.isEmpty()) return null;
                try {
                    return Double.parseDouble(trimmed);
                } catch (NumberFormatException e) {
                    return null;
                }
            case BOOLEAN:
                if ("true".equalsIgnoreCase(trimmed) || "1".equals(trimmed)) return Boolean.TRUE;
                if ("false".equalsIgnoreCase(trimmed) || "0".equals(trimmed)) return Boolean.FALSE;
                return null;
            case LORA:
            case STRING:
            default:
                return trimmed;
        }
    }

    public static String formatValueShort(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Double || value instanceof Float) {
            double d = ((Number) value).doubleValue();
            if (Math.abs(d - Math.rint(d)) < 1e-6) {
                return String.format(Locale.US, "%.1f", d);
            }
            String s = String.format(Locale.US, "%.2f", d);
            return s.endsWith("0") ? s.substring(0, s.length() - 1) : s;
        }
        if (value instanceof String) {
            String str = (String) value;
            int slash = Math.max(str.lastIndexOf('\\'), str.lastIndexOf('/'));
            String base = slash >= 0 && slash < str.length() - 1 ? str.substring(slash + 1) : str;
            if (base.length() > 18) {
                return base.substring(0, 16) + "…";
            }
            return base;
        }
        return String.valueOf(value);
    }

    public static String formatChipLabel(String key, Object value) {
        return key + ": " + formatValueShort(value);
    }

    public static Map<String, Object> pruneToValidKeys(Map<String, Object> overrides, Set<String> validKeys) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (overrides == null || validKeys == null) {
            return result;
        }
        for (Map.Entry<String, Object> entry : overrides.entrySet()) {
            if (validKeys.contains(entry.getKey())) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    private static float[] sliderRangeForKey(String key) {
        String lk = key.toLowerCase(Locale.ROOT);
        if (lk.contains("str")) return new float[] {0f, 2f, 0.05f};
        if ("feathering".equals(lk)) return new float[] {0f, 0.5f, 0.05f};
        return new float[] {0f, 1f, 0.05f};
    }

    private static float snapSliderValue(double raw, float min, float max, float step) {
        float clamped = Math.max(min, Math.min(max, (float) raw));
        float snapped = min + Math.round((clamped - min) / step) * step;
        return Math.max(min, Math.min(max, snapped));
    }

    private static boolean valuesEqual(Object a, Object b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        if (a instanceof Number && b instanceof Number) {
            return Math.abs(((Number) a).doubleValue() - ((Number) b).doubleValue()) < 1e-6;
        }
        return a.equals(b);
    }

    private static List<String> availableLoraPaths() {
        List<String> list = new ArrayList<>();
        if (Sketch.loraList != null) {
            for (int i = 0; i < Sketch.loraList.length(); i++) {
                String item = Sketch.loraList.optString(i, "");
                if (!item.isEmpty()) {
                    list.add(item.replace("/", "\\"));
                }
            }
        }
        return list;
    }

    public static Controller attach(Context context, SdApiHelper sdApiHelper, View sheetView, String initialOverridesJson) {
        return new Controller(context, sdApiHelper, sheetView, initialOverridesJson);
    }

    public static final class Controller {
        private final Context context;
        private final SdApiHelper sdApiHelper;

        private final View section;
        private final View toggleRow;
        private final TextView summaryView;
        private final TextView resetButton;
        private final ImageView chevronView;
        private final View content;
        private final ChipGroup chipGroup;
        private final MaterialButton addButton;

        private final Map<String, ParamSpec> specMap = new LinkedHashMap<>();
        private final Map<String, Object> overrides = new LinkedHashMap<>();
        private boolean expanded = false;

        Controller(Context context, SdApiHelper sdApiHelper, View root, String initialOverridesJson) {
            this.context = context;
            this.sdApiHelper = sdApiHelper;

            section = root.findViewById(R.id.param_override_section);
            toggleRow = root.findViewById(R.id.param_override_toggle);
            summaryView = root.findViewById(R.id.param_override_summary);
            resetButton = root.findViewById(R.id.btn_reset_overrides);
            chevronView = root.findViewById(R.id.param_override_chevron);
            content = root.findViewById(R.id.param_override_content);
            chipGroup = root.findViewById(R.id.chip_group_overrides);
            addButton = root.findViewById(R.id.btn_add_override);

            JSONObject initial = SdApiHelper.parseOverrides(initialOverridesJson);
            for (Iterator<String> it = initial.keys(); it.hasNext(); ) {
                String k = it.next();
                Object v = initial.opt(k);
                if (v != null && v != JSONObject.NULL) {
                    overrides.put(k, v);
                }
            }

            toggleRow.setOnClickListener(v -> {
                expanded = !expanded;
                content.setVisibility(expanded ? View.VISIBLE : View.GONE);
                chevronView.animate().rotation(expanded ? 180f : 0f).setDuration(150).start();
            });

            resetButton.setOnClickListener(v -> {
                overrides.clear();
                refreshUI();
            });

            addButton.setOnClickListener(v -> openOverrideDialog(null));
        }

        public void setMode(String cnMode) {
            specMap.clear();
            if (cnMode == null || !cnMode.startsWith(Sketch.CN_MODE_COMFYUI)) {
                overrides.clear();
                section.setVisibility(View.GONE);
                return;
            }

            JSONObject modeConfig = sdApiHelper.getModeConfig(cnMode);
            JSONObject defaultJSON = sdApiHelper.getModeDefaultJSON(cnMode);
            JSONObject fields = modeConfig != null ? modeConfig.optJSONObject("fields") : null;

            Map<String, Object> rawParams = new LinkedHashMap<>();
            for (Iterator<String> it = defaultJSON.keys(); it.hasNext(); ) {
                String k = it.next();
                if (IGNORED_DEFAULT_KEYS.contains(k)) {
                    continue;
                }
                Object v = defaultJSON.opt(k);
                if (v != null && v != JSONObject.NULL) {
                    rawParams.put(k, v);
                }
            }
            if (fields != null) {
                for (Iterator<String> it = fields.keys(); it.hasNext(); ) {
                    String k = it.next();
                    if ("workflow".equals(k) || rawParams.containsKey(k)) {
                        continue;
                    }
                    Object v = fields.opt(k);
                    if (v == null || v == JSONObject.NULL || isSystemPlaceholder(v)) {
                        continue;
                    }
                    if (v instanceof String && ((String) v).startsWith("$")) {
                        continue;
                    }
                    rawParams.put(k, v);
                }
            }

            Set<String> allKeys = rawParams.keySet();
            for (Map.Entry<String, Object> entry : rawParams.entrySet()) {
                String key = entry.getKey();
                Object defVal = entry.getValue();
                ParamKind kind = classifyKind(key, defVal);
                String pairedStr = kind == ParamKind.LORA ? findPairedStrengthKey(key, allKeys) : null;
                float[] range = kind == ParamKind.SLIDER ? sliderRangeForKey(key) : new float[] {0f, 1f, 0.05f};
                specMap.put(key, new ParamSpec(key, defVal, kind, pairedStr, range[0], range[1], range[2]));
            }

            Map<String, Object> pruned = pruneToValidKeys(overrides, specMap.keySet());
            overrides.clear();
            overrides.putAll(pruned);

            if (specMap.isEmpty()) {
                section.setVisibility(View.GONE);
                return;
            }
            section.setVisibility(View.VISIBLE);
            if (!overrides.isEmpty()) {
                expanded = true;
            }
            content.setVisibility(expanded ? View.VISIBLE : View.GONE);
            chevronView.setRotation(expanded ? 180f : 0f);
            refreshUI();
        }

        public String toOverridesJson() {
            if (overrides.isEmpty()) {
                return null;
            }
            JSONObject obj = new JSONObject();
            for (Map.Entry<String, Object> entry : overrides.entrySet()) {
                try {
                    obj.put(entry.getKey(), entry.getValue());
                } catch (JSONException ignored) {}
            }
            return obj.length() == 0 ? null : obj.toString();
        }

        private void refreshUI() {
            chipGroup.removeAllViews();
            for (Map.Entry<String, Object> entry : overrides.entrySet()) {
                final String key = entry.getKey();
                final ParamSpec spec = specMap.get(key);
                if (spec == null) {
                    continue;
                }
                Chip chip = new Chip(context);
                chip.setText(formatChipLabel(key, entry.getValue()));
                chip.setCloseIconVisible(true);
                chip.setCheckable(false);
                chip.setClickable(true);
                chip.setChipBackgroundColor(ColorStateList.valueOf(
                        resolveAttrColor(com.google.android.material.R.attr.colorSecondaryContainer)));
                chip.setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSecondaryContainer));
                chip.setCloseIconTint(ColorStateList.valueOf(
                        resolveAttrColor(com.google.android.material.R.attr.colorOnSecondaryContainer)));
                chip.setOnClickListener(v -> openOverrideDialog(spec));
                chip.setOnCloseIconClickListener(v -> {
                    overrides.remove(key);
                    refreshUI();
                });
                chipGroup.addView(chip);
            }

            if (overrides.isEmpty()) {
                summaryView.setText(R.string.parameters_default_summary);
                summaryView.setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
                resetButton.setVisibility(View.GONE);
            } else {
                StringBuilder sb = new StringBuilder();
                int count = 0;
                for (Map.Entry<String, Object> entry : overrides.entrySet()) {
                    if (count > 0) sb.append(" · ");
                    sb.append(entry.getKey()).append(" ").append(formatValueShort(entry.getValue()));
                    count++;
                    if (count == 2 && overrides.size() > 2) {
                        sb.append("…");
                        break;
                    }
                }
                summaryView.setText(sb.toString());
                summaryView.setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorPrimary));
                resetButton.setVisibility(View.VISIBLE);
            }

            boolean hasMore = overrides.size() < specMap.size();
            addButton.setVisibility(hasMore ? View.VISIBLE : View.GONE);
        }

        private void openOverrideDialog(ParamSpec editingSpec) {
            boolean isEdit = editingSpec != null;
            List<ParamSpec> selectable = new ArrayList<>();
            if (isEdit) {
                selectable.add(editingSpec);
            } else {
                for (ParamSpec spec : specMap.values()) {
                    if (!overrides.containsKey(spec.key)) {
                        selectable.add(spec);
                    }
                }
            }
            if (selectable.isEmpty()) {
                return;
            }

            View view = LayoutInflater.from(context).inflate(R.layout.dialog_param_override, null);
            TextInputLayout keyLayout = view.findViewById(R.id.override_key_layout);
            AutoCompleteTextView keyDropdown = view.findViewById(R.id.override_key_dropdown);

            View loraContainer = view.findViewById(R.id.override_lora_container);
            AutoCompleteTextView loraInput = view.findViewById(R.id.override_lora_input);
            View loraStrengthContainer = view.findViewById(R.id.override_lora_strength_container);
            TextView loraStrengthLabel = view.findViewById(R.id.override_lora_strength_label);
            TextView loraStrengthVal = view.findViewById(R.id.override_lora_strength_val);
            Slider loraStrengthSlider = view.findViewById(R.id.override_lora_strength_slider);

            View sliderContainer = view.findViewById(R.id.override_slider_container);
            TextView sliderVal = view.findViewById(R.id.override_slider_val);
            Slider slider = view.findViewById(R.id.override_slider);
            TextInputLayout sliderInputLayout = view.findViewById(R.id.override_slider_input_layout);
            TextInputEditText sliderInput = view.findViewById(R.id.override_slider_input);

            View sizeContainer = view.findViewById(R.id.override_size_container);
            ChipGroup sizeChips = view.findViewById(R.id.override_size_chips);
            TextInputLayout sizeInputLayout = view.findViewById(R.id.override_size_input_layout);
            TextInputEditText sizeInput = view.findViewById(R.id.override_size_input);

            View boolContainer = view.findViewById(R.id.override_bool_container);
            MaterialSwitch boolSwitch = view.findViewById(R.id.override_bool_switch);

            TextInputLayout textLayout = view.findViewById(R.id.override_text_layout);
            TextInputEditText textInput = view.findViewById(R.id.override_text_input);

            List<String> keyLabels = new ArrayList<>();
            for (ParamSpec s : selectable) {
                keyLabels.add(s.key + "  (" + formatValueShort(s.defaultValue) + ")");
            }
            ArrayAdapter<String> keyAdapter = new ArrayAdapter<>(
                    context, android.R.layout.simple_dropdown_item_1line, keyLabels);
            keyDropdown.setAdapter(keyAdapter);

            final ParamSpec[] activeSpecHolder = new ParamSpec[] {selectable.get(0)};
            final boolean[] syncingSlider = new boolean[] {false};
            final boolean[] syncingSize = new boolean[] {false};

            Runnable bindEditorForActive = () -> {
                ParamSpec spec = activeSpecHolder[0];
                Object currentVal = overrides.containsKey(spec.key) ? overrides.get(spec.key) : spec.defaultValue;

                loraContainer.setVisibility(View.GONE);
                sliderContainer.setVisibility(View.GONE);
                sizeContainer.setVisibility(View.GONE);
                boolContainer.setVisibility(View.GONE);
                textLayout.setVisibility(View.GONE);
                sliderInputLayout.setError(null);
                sizeInputLayout.setError(null);
                textLayout.setError(null);

                switch (spec.kind) {
                    case LORA: {
                        loraContainer.setVisibility(View.VISIBLE);
                        List<String> loras = availableLoraPaths();
                        ContainsFilterAdapter loraAdapter = new ContainsFilterAdapter(context, loras);
                        loraInput.setAdapter(loraAdapter);
                        loraInput.setThreshold(1);
                        loraInput.setText(currentVal == null ? "" : String.valueOf(currentVal), false);
                        if (spec.pairedStrengthKey != null && specMap.containsKey(spec.pairedStrengthKey)) {
                            ParamSpec strSpec = specMap.get(spec.pairedStrengthKey);
                            Object curStrObj = overrides.containsKey(spec.pairedStrengthKey)
                                    ? overrides.get(spec.pairedStrengthKey)
                                    : strSpec.defaultValue;
                            double curStr = curStrObj instanceof Number ? ((Number) curStrObj).doubleValue() : 1.0;
                            if (!overrides.containsKey(spec.pairedStrengthKey) && Math.abs(curStr) < 1e-6) {
                                curStr = 1.0;
                            }
                            loraStrengthContainer.setVisibility(View.VISIBLE);
                            loraStrengthLabel.setText(spec.pairedStrengthKey);
                            float snapped = snapSliderValue(curStr, 0f, 2f, 0.05f);
                            loraStrengthSlider.setValue(snapped);
                            loraStrengthVal.setText(String.format(Locale.US, "%.2f", snapped));
                        } else {
                            loraStrengthContainer.setVisibility(View.GONE);
                        }
                        break;
                    }
                    case SLIDER: {
                        sliderContainer.setVisibility(View.VISIBLE);
                        double cur = currentVal instanceof Number ? ((Number) currentVal).doubleValue() : spec.sliderMin;
                        slider.setValueFrom(spec.sliderMin);
                        slider.setValueTo(spec.sliderMax);
                        slider.setStepSize(spec.sliderStep);
                        float snapped = snapSliderValue(cur, spec.sliderMin, spec.sliderMax, spec.sliderStep);
                        syncingSlider[0] = true;
                        slider.setValue(snapped);
                        sliderVal.setText(formatValueShort(cur));
                        sliderInput.setText(String.valueOf(cur));
                        syncingSlider[0] = false;
                        break;
                    }
                    case SIZE: {
                        sizeContainer.setVisibility(View.VISIBLE);
                        int cur = currentVal instanceof Number ? ((Number) currentVal).intValue() : 1024;
                        syncingSize[0] = true;
                        sizeInput.setText(String.valueOf(cur));
                        checkSizeChip(sizeChips, cur);
                        syncingSize[0] = false;
                        break;
                    }
                    case BOOLEAN: {
                        boolContainer.setVisibility(View.VISIBLE);
                        boolSwitch.setText(spec.key);
                        boolSwitch.setChecked(Boolean.TRUE.equals(currentVal));
                        break;
                    }
                    case INT: {
                        textLayout.setVisibility(View.VISIBLE);
                        textLayout.setHint(spec.key);
                        textInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
                        textInput.setText(currentVal == null ? "" : String.valueOf(currentVal));
                        break;
                    }
                    case FLOAT: {
                        textLayout.setVisibility(View.VISIBLE);
                        textLayout.setHint(spec.key);
                        textInput.setInputType(InputType.TYPE_CLASS_NUMBER
                                | InputType.TYPE_NUMBER_FLAG_DECIMAL
                                | InputType.TYPE_NUMBER_FLAG_SIGNED);
                        textInput.setText(currentVal == null ? "" : String.valueOf(currentVal));
                        break;
                    }
                    case STRING:
                    default: {
                        textLayout.setVisibility(View.VISIBLE);
                        textLayout.setHint(spec.key);
                        textInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                        textInput.setText(currentVal == null ? "" : String.valueOf(currentVal));
                        break;
                    }
                }
            };

            loraStrengthSlider.addOnChangeListener((s, value, fromUser) ->
                    loraStrengthVal.setText(String.format(Locale.US, "%.2f", value)));

            slider.addOnChangeListener((s, value, fromUser) -> {
                if (syncingSlider[0]) return;
                syncingSlider[0] = true;
                String formatted = String.format(Locale.US, "%.2f", value);
                sliderVal.setText(formatValueShort((double) value));
                sliderInput.setText(formatted);
                sliderInputLayout.setError(null);
                syncingSlider[0] = false;
            });

            sliderInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (syncingSlider[0]) return;
                    sliderInputLayout.setError(null);
                    try {
                        double val = Double.parseDouble(s.toString().trim());
                        ParamSpec spec = activeSpecHolder[0];
                        syncingSlider[0] = true;
                        sliderVal.setText(formatValueShort(val));
                        slider.setValue(snapSliderValue(val, spec.sliderMin, spec.sliderMax, spec.sliderStep));
                        syncingSlider[0] = false;
                    } catch (NumberFormatException ignored) {}
                }
                @Override public void afterTextChanged(Editable s) {}
            });

            sizeChips.setOnCheckedStateChangeListener((group, checkedIds) -> {
                if (syncingSize[0] || checkedIds.isEmpty()) return;
                int checked = checkedIds.get(0);
                int val = sizeFromChipId(checked);
                if (val > 0) {
                    syncingSize[0] = true;
                    sizeInput.setText(String.valueOf(val));
                    sizeInputLayout.setError(null);
                    syncingSize[0] = false;
                }
            });

            sizeInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (syncingSize[0]) return;
                    sizeInputLayout.setError(null);
                    try {
                        int val = Integer.parseInt(s.toString().trim());
                        syncingSize[0] = true;
                        checkSizeChip(sizeChips, val);
                        syncingSize[0] = false;
                    } catch (NumberFormatException ignored) {}
                }
                @Override public void afterTextChanged(Editable s) {}
            });

            keyLayout.setVisibility(isEdit ? View.GONE : View.VISIBLE);
            keyDropdown.setText(keyLabels.get(0), false);
            keyDropdown.setOnItemClickListener((parent, v, position, id) -> {
                activeSpecHolder[0] = selectable.get(position);
                bindEditorForActive.run();
            });
            bindEditorForActive.run();

            String title = isEdit
                    ? context.getString(R.string.parameters_dialog_edit_title, editingSpec.key)
                    : context.getString(R.string.parameters_dialog_add_title);

            AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                    .setTitle(title)
                    .setView(view)
                    .setPositiveButton(R.string.parameters_apply, null)
                    .setNegativeButton(R.string.cancel, null)
                    .create();
            dialog.show();

            Button applyBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            applyBtn.setOnClickListener(v -> {
                ParamSpec spec = activeSpecHolder[0];
                Object newVal;
                switch (spec.kind) {
                    case LORA: {
                        newVal = loraInput.getText() == null ? "" : loraInput.getText().toString().trim();
                        if (spec.pairedStrengthKey != null && specMap.containsKey(spec.pairedStrengthKey)) {
                            ParamSpec strSpec = specMap.get(spec.pairedStrengthKey);
                            double strVal = Math.round(loraStrengthSlider.getValue() * 100.0) / 100.0;
                            if (valuesEqual(strVal, strSpec.defaultValue)) {
                                overrides.remove(spec.pairedStrengthKey);
                            } else {
                                overrides.put(spec.pairedStrengthKey, strVal);
                            }
                        }
                        break;
                    }
                    case SLIDER: {
                        String raw = sliderInput.getText() == null ? "" : sliderInput.getText().toString();
                        newVal = parseTypedValue(ParamKind.SLIDER, raw);
                        if (newVal == null) {
                            sliderInputLayout.setError(context.getString(R.string.parameters_invalid_number));
                            return;
                        }
                        break;
                    }
                    case SIZE: {
                        String raw = sizeInput.getText() == null ? "" : sizeInput.getText().toString();
                        newVal = parseTypedValue(ParamKind.SIZE, raw);
                        if (newVal == null || ((Integer) newVal) <= 0) {
                            sizeInputLayout.setError(context.getString(R.string.parameters_invalid_number));
                            return;
                        }
                        break;
                    }
                    case BOOLEAN:
                        newVal = boolSwitch.isChecked();
                        break;
                    case INT:
                    case FLOAT: {
                        String raw = textInput.getText() == null ? "" : textInput.getText().toString();
                        newVal = parseTypedValue(spec.kind, raw);
                        if (newVal == null) {
                            textLayout.setError(context.getString(R.string.parameters_invalid_number));
                            return;
                        }
                        break;
                    }
                    case STRING:
                    default:
                        newVal = textInput.getText() == null ? "" : textInput.getText().toString().trim();
                        break;
                }

                if (valuesEqual(newVal, spec.defaultValue)) {
                    overrides.remove(spec.key);
                } else {
                    overrides.put(spec.key, newVal);
                }
                refreshUI();
                dialog.dismiss();
            });
        }

        private static void checkSizeChip(ChipGroup group, int val) {
            if (val == 768) group.check(R.id.chip_override_768);
            else if (val == 1024) group.check(R.id.chip_override_1024);
            else if (val == 1536) group.check(R.id.chip_override_1536);
            else if (val == 2048) group.check(R.id.chip_override_2048);
            else group.clearCheck();
        }

        private static int sizeFromChipId(int id) {
            if (id == R.id.chip_override_768) return 768;
            if (id == R.id.chip_override_1024) return 1024;
            if (id == R.id.chip_override_1536) return 1536;
            if (id == R.id.chip_override_2048) return 2048;
            return -1;
        }

        private int resolveAttrColor(int attr) {
            TypedValue tv = new TypedValue();
            context.getTheme().resolveAttribute(attr, tv, true);
            return tv.data;
        }
    }

    /** Substring case-insensitive filter adapter for Windows LoRA paths. */
    private static final class ContainsFilterAdapter extends ArrayAdapter<String> {
        private final List<String> allItems;
        private List<String> filtered;

        ContainsFilterAdapter(@NonNull Context context, @NonNull List<String> items) {
            super(context, android.R.layout.simple_dropdown_item_1line, new ArrayList<>(items));
            this.allItems = new ArrayList<>(items);
            this.filtered = new ArrayList<>(items);
        }

        @Override
        public int getCount() {
            return filtered.size();
        }

        @Override
        public String getItem(int position) {
            return filtered.get(position);
        }

        @NonNull
        @Override
        public Filter getFilter() {
            return new Filter() {
                @Override
                protected FilterResults performFiltering(CharSequence constraint) {
                    FilterResults results = new FilterResults();
                    List<String> matches = new ArrayList<>();
                    if (constraint == null || constraint.length() == 0) {
                        matches.addAll(allItems);
                    } else {
                        String q = constraint.toString().trim().toLowerCase(Locale.ROOT);
                        for (String item : allItems) {
                            if (item.toLowerCase(Locale.ROOT).contains(q)) {
                                matches.add(item);
                            }
                        }
                    }
                    results.values = matches;
                    results.count = matches.size();
                    return results;
                }

                @SuppressWarnings("unchecked")
                @Override
                protected void publishResults(CharSequence constraint, FilterResults results) {
                    filtered = results.values != null ? (List<String>) results.values : new ArrayList<>();
                    clear();
                    addAll(filtered);
                    notifyDataSetChanged();
                }
            };
        }
    }
}
