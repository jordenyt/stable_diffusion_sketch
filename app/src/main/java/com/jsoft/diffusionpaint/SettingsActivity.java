package com.jsoft.diffusionpaint;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.MultiAutoCompleteTextView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.jsoft.diffusionpaint.dto.SdParam;
import com.jsoft.diffusionpaint.dto.Sketch;
import com.jsoft.diffusionpaint.helper.SdApiHelper;
import com.jsoft.diffusionpaint.helper.SdApiResponseListener;
import com.jsoft.diffusionpaint.helper.Utils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class SettingsActivity extends AppCompatActivity implements SdApiResponseListener {

    private static final String SETTING_FILE_NAME = "SDSketch.json";

    private SharedPreferences sharedPreferences;
    private SdApiHelper sdApiHelper;
    private boolean lastFetchFailed = false;

    private TextView valGatewayAddress;
    private View statusDot;
    private TextView valOutputDim;
    private TextView valSteps;
    private TextView valCfg;
    private TextView valMaskBlur;
    private TextView valBatchSize;
    private TextView valCanvasDim;
    private TextView valPicFolder;
    private TextView valPromptPrefix;
    private TextView valPromptPostfix;
    private TextView valNegativePrompt;
    private TextView valAutocomplete;
    private LinearLayout modesContainer;

    private final ActivityResultLauncher<Intent> pickJSONLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null && result.getData().getData() != null) {
                    Uri uri = result.getData().getData();
                    if (Utils.isJsonUri(this, uri)) {
                        boolean success = readSharedPreferencesFromUri(this, uri);
                        Toast.makeText(this,
                                success ? "Settings imported successfully." : "Failed to import settings.",
                                Toast.LENGTH_SHORT).show();
                        if (success) {
                            Sketch.comfyuiModes = null;
                            Sketch.loraList = null;
                            refreshGatewayMetadata();
                            refreshValues();
                        }
                    } else {
                        Toast.makeText(this, "Please select a .json file.", Toast.LENGTH_SHORT).show();
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        applySystemBarInsets();

        sharedPreferences = getSharedPreferences("MyPrefs", Context.MODE_PRIVATE);
        sdApiHelper = new SdApiHelper(this, this);

        MaterialToolbar toolbar = findViewById(R.id.settings_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        valGatewayAddress = findViewById(R.id.val_gateway_address);
        statusDot = findViewById(R.id.settings_status_dot);
        valOutputDim = findViewById(R.id.val_output_dim);
        valSteps = findViewById(R.id.val_steps);
        valCfg = findViewById(R.id.val_cfg);
        valMaskBlur = findViewById(R.id.val_mask_blur);
        valBatchSize = findViewById(R.id.val_batch_size);
        valCanvasDim = findViewById(R.id.val_canvas_dim);
        valPicFolder = findViewById(R.id.val_pic_folder);
        valPromptPrefix = findViewById(R.id.val_prompt_prefix);
        valPromptPostfix = findViewById(R.id.val_prompt_postfix);
        valNegativePrompt = findViewById(R.id.val_negative_prompt);
        valAutocomplete = findViewById(R.id.val_autocomplete);
        modesContainer = findViewById(R.id.modes_container);

        findViewById(R.id.row_gateway_address).setOnClickListener(v ->
                showTextInputDialog("dflApiAddress", "ComfyUI GW Address", "http://192.168.1.101:5000", ""));
        findViewById(R.id.btn_service_free).setOnClickListener(v -> sendServiceCommand("/comfyui_free"));
        findViewById(R.id.btn_service_start).setOnClickListener(v -> sendServiceCommand("/start_comfyui"));
        findViewById(R.id.btn_service_stop).setOnClickListener(v -> sendServiceCommand("/stop_comfyui"));

        findViewById(R.id.row_output_dim).setOnClickListener(v -> showOutputDimenDialog());
        findViewById(R.id.row_steps).setOnClickListener(v ->
                showTextInputDialog("defaultSteps", "Default Steps", "Integer from 1 to 150", "30"));
        findViewById(R.id.row_cfg).setOnClickListener(v ->
                showTextInputDialog("defaultCfgScale", "Default CFG Scale", "Decimal from 1.0 to 30.0", "7.0"));
        findViewById(R.id.row_mask_blur).setOnClickListener(v ->
                showTextInputDialog("inpaintMaskBlur", "Inpaint Mask Blur (px)", "Integer from 0 to 64", "10"));
        findViewById(R.id.row_batch_size).setOnClickListener(v ->
                showTextInputDialog("maxBatchSize", "Maximum Batch Size", "Integer (high values can cause OOM)", "1"));
        findViewById(R.id.row_canvas_dim).setOnClickListener(v ->
                showTextInputDialog("canvasDim", "Canvas Maximum Size (long edge)", "Pixels", "3840"));
        findViewById(R.id.row_pic_folder).setOnClickListener(v ->
                showTextInputDialog("picFolder", "Pictures Folder", "Folder name under /Pictures", "sdSketch"));

        findViewById(R.id.row_prompt_prefix).setOnClickListener(v ->
                showTextInputDialog("promptPrefix", "Prompt Prefix", "Color drawing of ", ""));
        findViewById(R.id.row_prompt_postfix).setOnClickListener(v ->
                showTextInputDialog("promptPostfix", "Prompt Postfix", "colorful background", ""));
        findViewById(R.id.row_negative_prompt).setOnClickListener(v ->
                showTextInputDialog("negativePrompt", "Default Negative Prompt", "nsfw, adult", ""));
        findViewById(R.id.row_autocomplete).setOnClickListener(v -> showAutoCompleteDialog());

        findViewById(R.id.btn_export_settings).setOnClickListener(v -> {
            boolean saved = saveSharedPreferencesToFile();
            new MaterialAlertDialogBuilder(this)
                    .setTitle(saved ? "Settings exported" : "Export failed")
                    .setMessage(saved
                            ? "Saved to Downloads/" + SETTING_FILE_NAME
                            : "Could not write settings file.")
                    .setPositiveButton(R.string.ok, null)
                    .show();
        });
        findViewById(R.id.btn_import_settings).setOnClickListener(v -> pickJSONFile());
        findViewById(R.id.row_about).setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setData(Uri.parse("https://github.com/jordenyt/stable_diffusion_sketch"));
            startActivity(intent);
        });

        refreshValues();
        if (Sketch.comfyuiModes == null) {
            refreshGatewayMetadata();
        }
    }

    private void applySystemBarInsets() {
        final View root = findViewById(R.id.settings_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private void sendServiceCommand(String path) {
        String url = sharedPreferences.getString("dflApiAddress", "");
        if (!Utils.isValidServerURL(url)) {
            Toast.makeText(this, R.string.app_not_configured_message, Toast.LENGTH_SHORT).show();
            return;
        }
        sdApiHelper.sendRequest("restart_Server", url, path, null, "GET");
    }

    private void refreshGatewayMetadata() {
        String url = sharedPreferences.getString("dflApiAddress", "");
        if (!Utils.isValidServerURL(url)) {
            updateStatusDot();
            populateModesSection();
            return;
        }
        lastFetchFailed = false;
        sdApiHelper.sendRequest("getComfyuiMode", url, "/mode_config", null, "GET");
        sdApiHelper.sendRequest("getLoras", url, "/loras", null, "GET");
        updateStatusDot();
    }

    private void refreshValues() {
        String url = sharedPreferences.getString("dflApiAddress", "");
        valGatewayAddress.setText(TextUtils.isEmpty(url) ? getString(R.string.gateway_not_configured) : url);
        updateStatusDot();

        int prefSize = readPrefInt("sdImageSize", 768);
        String prefAspect = readPrefString("sdImageAspect", Sketch.ASPECT_RATIO_SQUARE);
        valOutputDim.setText(prefSize + "px · " + formatAspect(prefAspect));

        valSteps.setText(readPrefString("defaultSteps", "30"));
        valCfg.setText(readPrefString("defaultCfgScale", "7.0"));
        valMaskBlur.setText(readPrefString("inpaintMaskBlur", "10") + " px");
        valBatchSize.setText(readPrefString("maxBatchSize", "1"));
        valCanvasDim.setText(readPrefString("canvasDim", "3840") + " px");
        valPicFolder.setText("/Pictures/" + readPrefString("picFolder", "sdSketch"));

        String prefix = readPrefString("promptPrefix", "");
        String postfix = readPrefString("promptPostfix", "");
        String neg = readPrefString("negativePrompt", "");
        valPromptPrefix.setText(prefix.isEmpty() ? "None" : prefix);
        valPromptPostfix.setText(postfix.isEmpty() ? "None" : postfix);
        valNegativePrompt.setText(neg.isEmpty() ? "None" : neg);

        int phraseCount = 0;
        try {
            phraseCount = new JSONArray(sharedPreferences.getString("autoCompletePhrases", "[]")).length();
        } catch (JSONException ignored) {}
        valAutocomplete.setText(phraseCount == 1 ? "1 phrase" : phraseCount + " phrases");

        populateModesSection();
    }

    private void updateStatusDot() {
        String url = sharedPreferences.getString("dflApiAddress", "");
        int colorRes;
        if (!Utils.isValidServerURL(url)) {
            colorRes = R.color.status_warning;
        } else if (Sketch.comfyuiModes != null) {
            colorRes = R.color.status_connected;
        } else if (lastFetchFailed) {
            colorRes = R.color.status_offline;
        } else {
            colorRes = R.color.status_idle;
        }
        ViewCompat.setBackgroundTintList(statusDot,
                ColorStateList.valueOf(ContextCompat.getColor(this, colorRes)));
    }

    private void populateModesSection() {
        modesContainer.removeAllViews();
        int padH = dp(16);
        int padV = dp(12);

        if (Sketch.comfyuiModes == null || Sketch.comfyuiModes.length() == 0) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(padH, padV, padH, padV);

            TextView hint = new TextView(this);
            hint.setText(R.string.modes_empty_hint);
            hint.setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            hintLp.setMarginEnd(dp(12));
            row.addView(hint, hintLp);

            MaterialButton refreshBtn = new MaterialButton(this);
            refreshBtn.setText(R.string.refresh);
            refreshBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            refreshBtn.setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSecondaryContainer));
            refreshBtn.setBackgroundTintList(ColorStateList.valueOf(
                    resolveAttrColor(com.google.android.material.R.attr.colorSecondaryContainer)));
            refreshBtn.setCornerRadius(dp(12));
            refreshBtn.setElevation(0f);
            refreshBtn.setOnClickListener(v -> refreshGatewayMetadata());
            row.addView(refreshBtn);

            modesContainer.addView(row);
            return;
        }

        int added = 0;
        for (int i = 0; i < Sketch.comfyuiModes.length(); i++) {
            try {
                JSONObject modeConfig = Sketch.comfyuiModes.getJSONObject(i);
                if (!modeConfig.optBoolean("configurable", false)) {
                    continue;
                }
                if (added > 0) {
                    View divider = new View(this);
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
                    dlp.setMarginStart(padH);
                    dlp.setMarginEnd(padH);
                    divider.setBackgroundColor(resolveAttrColor(com.google.android.material.R.attr.colorOutlineVariant));
                    modesContainer.addView(divider, dlp);
                }

                String name = modeConfig.getString("name");
                String title = modeConfig.getString("title");
                String prefKey = "modeComyui" + name;
                String defaultJson = modeConfig.getJSONObject("default").toString();
                boolean isCustomized = sharedPreferences.contains(prefKey);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(56));
                row.setPadding(padH, dp(8), padH, dp(8));
                TypedValue outValue = new TypedValue();
                getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
                row.setBackgroundResource(outValue.resourceId);
                row.setClickable(true);
                row.setFocusable(true);

                TextView label = new TextView(this);
                label.setText(title);
                label.setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSurface));
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                label.setTypeface(label.getTypeface(), android.graphics.Typeface.BOLD);
                row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView badge = new TextView(this);
                badge.setText(isCustomized ? R.string.customized : R.string.default_label);
                badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                badge.setTextColor(resolveAttrColor(isCustomized
                        ? com.google.android.material.R.attr.colorPrimary
                        : com.google.android.material.R.attr.colorOnSurfaceVariant));
                row.addView(badge);

                row.setOnClickListener(v -> showTextInputDialog(prefKey, title, "", defaultJson));
                modesContainer.addView(row);
                added++;
            } catch (JSONException ignored) {}
        }

        if (added == 0) {
            TextView empty = new TextView(this);
            empty.setText("No configurable modes published by the gateway.");
            empty.setTextColor(resolveAttrColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            empty.setPadding(padH, padV, padH, padV);
            modesContainer.addView(empty);
        }
    }

    private String formatAspect(String aspect) {
        if (Sketch.ASPECT_RATIO_PORTRAIT.equals(aspect)) return "Portrait (3:4)";
        if (Sketch.ASPECT_RATIO_LANDSCAPE.equals(aspect)) return "Landscape (4:3)";
        if (Sketch.ASPECT_RATIO_WIDE.equals(aspect)) return "Wide (16:9)";
        return "Square (1:1)";
    }

    private void showOutputDimenDialog() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_frame_dim, null);
        ChipGroup sizeGroup = dialogView.findViewById(R.id.chip_group_size);
        ChipGroup aspectGroup = dialogView.findViewById(R.id.chip_group_aspect);

        int prefSize = readPrefInt("sdImageSize", 768);
        int sizeId = prefSize == 512 ? R.id.chip_size_512
                : prefSize == 1024 ? R.id.chip_size_1024
                : prefSize == 1280 ? R.id.chip_size_1280
                : R.id.chip_size_768;
        sizeGroup.check(sizeId);

        String prefAspect = sharedPreferences.getString("sdImageAspect", Sketch.ASPECT_RATIO_SQUARE);
        int aspectId = Sketch.ASPECT_RATIO_PORTRAIT.equals(prefAspect) ? R.id.chip_aspect_3_4
                : Sketch.ASPECT_RATIO_LANDSCAPE.equals(prefAspect) ? R.id.chip_aspect_4_3
                : Sketch.ASPECT_RATIO_WIDE.equals(prefAspect) ? R.id.chip_aspect_16_9
                : R.id.chip_aspect_1_1;
        aspectGroup.check(aspectId);

        new MaterialAlertDialogBuilder(this)
                .setTitle("Output Size & Aspect Ratio")
                .setView(dialogView)
                .setPositiveButton(R.string.ok, (dialog, which) -> {
                    int checkedSize = sizeGroup.getCheckedChipId();
                    int ipSize = checkedSize == R.id.chip_size_512 ? 512
                            : checkedSize == R.id.chip_size_1024 ? 1024
                            : checkedSize == R.id.chip_size_1280 ? 1280
                            : 768;
                    int checkedAspect = aspectGroup.getCheckedChipId();
                    String ipAspect = checkedAspect == R.id.chip_aspect_3_4 ? Sketch.ASPECT_RATIO_PORTRAIT
                            : checkedAspect == R.id.chip_aspect_4_3 ? Sketch.ASPECT_RATIO_LANDSCAPE
                            : checkedAspect == R.id.chip_aspect_16_9 ? Sketch.ASPECT_RATIO_WIDE
                            : Sketch.ASPECT_RATIO_SQUARE;
                    sharedPreferences.edit()
                            .putInt("sdImageSize", ipSize)
                            .putString("sdImageAspect", ipAspect)
                            .apply();
                    refreshValues();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showTextInputDialog(String key, String title, String hint, String defaultValue) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_textbox, null);
        TextView tvTitle = dialogView.findViewById(R.id.text_title);
        tvTitle.setText(title);

        TextInputLayout inputLayout = dialogView.findViewById(R.id.edit_text_layout);
        inputLayout.setHint(hint);

        MultiAutoCompleteTextView editText = dialogView.findViewById(R.id.edit_text);
        String defaultText = sharedPreferences.getString(key, defaultValue);
        if (key.startsWith("mode")) {
            defaultText = defaultText.replace(",", ", ").replace("  ", " ");
            ArrayAdapter<String> modeKeyAdapter = new ArrayAdapter<>(
                    this, android.R.layout.simple_list_item_1, SdParam.getModelKeyList());
            editText.setAdapter(modeKeyAdapter);
            editText.setThreshold(2);
            editText.setTokenizer(new MultiAutoCompleteTextView.CommaTokenizer());
        }
        editText.setText(defaultText);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(dialogView)
                .setPositiveButton(R.string.ok, null)
                .setNegativeButton(R.string.cancel, (d, w) -> d.dismiss())
                .create();
        dialog.show();

        Button buttonOk = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        buttonOk.setOnClickListener(v -> {
            String inputText = editText.getText().toString();
            if (inputText.isEmpty()) {
                sharedPreferences.edit().remove(key).apply();
                if ("dflApiAddress".equals(key)) {
                    Sketch.comfyuiModes = null;
                    Sketch.loraList = null;
                }
                refreshValues();
                dialog.dismiss();
                return;
            }
            inputText = inputText.replace("“", "\"").replace("”", "\"");
            if (key.startsWith("mode") && !isValidModeJson(inputText)) {
                Toast.makeText(getApplicationContext(), "Invalid JSON", Toast.LENGTH_SHORT).show();
                return;
            }
            sharedPreferences.edit().putString(key, inputText).apply();
            if ("dflApiAddress".equals(key)) {
                Sketch.comfyuiModes = null;
                Sketch.loraList = null;
                refreshGatewayMetadata();
            }
            refreshValues();
            dialog.dismiss();
        });
    }

    private boolean isValidModeJson(String json) {
        try {
            new Gson().fromJson(json, SdParam.class);
            return true;
        } catch (JsonSyntaxException ex) {
            return false;
        }
    }

    private void showAutoCompleteDialog() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_autocomplete, null);
        ListView stringListView = dialogView.findViewById(R.id.autocomplete_phrase_list);
        MultiAutoCompleteTextView newStringInput = dialogView.findViewById(R.id.new_string_input);
        Button addButton = dialogView.findViewById(R.id.add_button);

        List<String> stringList = new ArrayList<>();
        try {
            JSONArray jsonArray = new JSONArray(sharedPreferences.getString("autoCompletePhrases", "[]"));
            for (int i = 0; i < jsonArray.length(); i++) {
                stringList.add(jsonArray.getString(i));
            }
        } catch (JSONException ignored) {}

        ArrayAdapter<String> stringAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, stringList);
        stringListView.setAdapter(stringAdapter);

        stringListView.setOnItemLongClickListener((parent, view, position, id) -> {
            stringList.remove(position);
            stringAdapter.notifyDataSetChanged();
            return true;
        });

        addButton.setOnClickListener(view -> {
            String newString = newStringInput.getText().toString().trim();
            if (!TextUtils.isEmpty(newString)) {
                stringList.add(newString);
                stringAdapter.notifyDataSetChanged();
                newStringInput.setText("");
            }
        });

        new MaterialAlertDialogBuilder(this)
                .setTitle("Auto-complete Phrases")
                .setView(dialogView)
                .setPositiveButton("Save List", (dialog, which) -> {
                    sharedPreferences.edit()
                            .putString("autoCompletePhrases", new Gson().toJson(stringList))
                            .apply();
                    refreshValues();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void pickJSONFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        pickJSONLauncher.launch(intent);
    }

    private boolean readSharedPreferencesFromUri(Context context, Uri uri) {
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
            StringBuilder stringBuilder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                stringBuilder.append(line);
            }
            JSONObject jsonObject = new JSONObject(stringBuilder.toString());
            SharedPreferences.Editor editor = sharedPreferences.edit();
            editor.clear();
            Iterator<String> keys = jsonObject.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = jsonObject.get(key);
                if (value instanceof Boolean) {
                    editor.putBoolean(key, (Boolean) value);
                } else if (value instanceof Float) {
                    editor.putFloat(key, (Float) value);
                } else if (value instanceof Integer) {
                    editor.putInt(key, (Integer) value);
                } else if (value instanceof Long) {
                    editor.putLong(key, (Long) value);
                } else if (value instanceof String) {
                    editor.putString(key, (String) value);
                }
            }
            editor.apply();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    private boolean saveSharedPreferencesToFile() {
        try {
            JSONObject jsonObject = new JSONObject(sharedPreferences.getAll());
            ContentValues contentValues = new ContentValues();
            contentValues.put(MediaStore.MediaColumns.DISPLAY_NAME, SETTING_FILE_NAME);
            contentValues.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);

            Uri uri;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues);
            } else {
                File file = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), SETTING_FILE_NAME);
                uri = Uri.fromFile(file);
            }
            if (uri != null) {
                try (OutputStream outputStream = getContentResolver().openOutputStream(uri)) {
                    if (outputStream != null) {
                        outputStream.write(jsonObject.toString().getBytes());
                        outputStream.flush();
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return false;
    }

    @Override
    public void onSdApiFailure(String requestType, String errMessage) {
        lastFetchFailed = true;
        updateStatusDot();
        populateModesSection();
        if (!isFinishing() && "restart_Server".equals(requestType)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Gateway request failed")
                    .setMessage(errMessage)
                    .setPositiveButton(R.string.ok, null)
                    .show();
        }
    }

    @Override
    public void onSdApiResponse(String requestType, String responseBody) {
        try {
            if ("getComfyuiMode".equals(requestType)) {
                Sketch.comfyuiModes = new JSONArray(responseBody);
                lastFetchFailed = false;
                updateStatusDot();
                populateModesSection();
            } else if ("getLoras".equals(requestType)) {
                Sketch.loraList = new JSONArray(responseBody);
            } else if ("restart_Server".equals(requestType)) {
                JSONObject jsonObject = new JSONObject(responseBody);
                if (!isFinishing()) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Service command sent")
                            .setMessage(jsonObject.getString("message"))
                            .setPositiveButton(R.string.ok, null)
                            .show();
                }
            }
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    private int readPrefInt(String key, int fallback) {
        Object val = sharedPreferences.getAll().get(key);
        if (val instanceof Number) {
            return ((Number) val).intValue();
        }
        if (val instanceof String) {
            try {
                return Integer.parseInt(((String) val).trim());
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    private String readPrefString(String key, String fallback) {
        Object val = sharedPreferences.getAll().get(key);
        if (val == null) return fallback;
        return String.valueOf(val);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private int resolveAttrColor(int attr) {
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(attr, tv, true);
        return tv.data;
    }
}
