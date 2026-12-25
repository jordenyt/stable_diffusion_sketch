package com.jsoft.diffusionpaint;

import static com.jsoft.diffusionpaint.dto.Sketch.ASPECT_RATIO_SQUARE;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.CursorWindow;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MultiAutoCompleteTextView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputLayout;
import com.jsoft.diffusionpaint.adapter.SketchGridAdapter;
import com.jsoft.diffusionpaint.dto.PromptTool;
import com.jsoft.diffusionpaint.dto.Sketch;
import com.jsoft.diffusionpaint.helper.PaintDb;
import com.jsoft.diffusionpaint.helper.PromptGenService;
import com.jsoft.diffusionpaint.helper.ParamOverrideHelper;
import com.jsoft.diffusionpaint.helper.PromptGenStore;
import com.jsoft.diffusionpaint.helper.PromptSheetHelper;
import com.jsoft.diffusionpaint.helper.PromptToolCatalog;
import com.jsoft.diffusionpaint.helper.SdApiHelper;
import com.jsoft.diffusionpaint.helper.SdApiResponseListener;
import com.jsoft.diffusionpaint.helper.Utils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class MainActivity extends AppCompatActivity implements SdApiResponseListener {

    private PaintDb db;
    private RecyclerView recyclerView;
    private List<Sketch> sketches = new ArrayList<>();
    private SharedPreferences sharedPreferences;
    private static File mImageFile;
    private SdApiHelper sdApiHelper;
    private int currentRootId = -1;
    private static String lastModeLabel = null;
    private static String lastAspectRatio = null;
    public static boolean isViewingSDImage = false;

    private String lastCheckedGatewayUrl = "";
    private boolean gatewayFetchFailed = false;

    private View gatewayStatusDot;
    private TextView gatewayStatusText;
    private TextView headerTitle;
    private View appIconCard;
    private ImageButton btnProjectBack;
    private TextView galleryCount;

    /** The prompt field of the "Generate image" bottom sheet. */
    private MultiAutoCompleteTextView txt2imgPromptView;
    private Button btnCaption;
    private Button btnStop;
    private String shownPromptGenError = "";
    private String lastParamOverrides;

    private final PromptGenStore.Listener promptGenListener =
            store -> runOnUiThread(this::onPromptGenChanged);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (isViewingSDImage) {
            Intent viewSdIntent = new Intent(this, ViewSdImageActivity.class);
            viewSdIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(viewSdIntent);
            finish();
            return;
        }
        Intent intent = getIntent();
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            Intent drawIntent = getIntentFromImage(intent);
            if (drawIntent != null) {
                gotoDrawingActivity(drawIntent);
                finish();
                return;
            }
        }

        setContentView(R.layout.activity_main);
        applySystemBarInsets();
        if (mImageFile == null) {
            mImageFile = new File(getExternalFilesDir(null), "captured_image.jpg");
        }
        sharedPreferences = getSharedPreferences("MyPrefs", Context.MODE_PRIVATE);
        db = new PaintDb(this);

        gatewayStatusDot = findViewById(R.id.gateway_status_dot);
        gatewayStatusText = findViewById(R.id.gateway_status_text);
        headerTitle = findViewById(R.id.header_title);
        appIconCard = findViewById(R.id.app_icon_card);
        btnProjectBack = findViewById(R.id.btn_project_back);
        galleryCount = findViewById(R.id.gallery_count);

        recyclerView = findViewById(R.id.recycler_sketch_list);
        recyclerView.setLayoutManager(new GridLayoutManager(this, computeSpanCount()));

        MaterialCardView addSketchButton = findViewById(R.id.fab_add);
        addSketchButton.setOnClickListener(view -> gotoDrawingActivity(-1));

        MaterialCardView addTxt2img = findViewById(R.id.fab_add_txt2img);
        addTxt2img.setOnClickListener(view -> addTxt2img());

        MaterialButton addFromFile = findViewById(R.id.fab_add_file);
        addFromFile.setOnClickListener(view -> pickImage());

        MaterialButton addCameraButton = findViewById(R.id.fab_add_camera);
        addCameraButton.setOnClickListener(view -> launchCamera());

        View.OnClickListener openSettings = v ->
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
        findViewById(R.id.menu_button).setOnClickListener(openSettings);
        findViewById(R.id.gateway_status_pill).setOnClickListener(openSettings);

        btnProjectBack.setOnClickListener(v -> showGrid(-1));

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() { goBack(); }
        });

        isPermissionGranted();

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            try {
                Field field = CursorWindow.class.getDeclaredField("sCursorWindowSize");
                field.setAccessible(true);
                field.set(null, 100 * 1024 * 1024);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        sdApiHelper = new SdApiHelper(this, this);
        fetchGatewayMetadataIfNeeded();
        updateGatewayStatus();
    }

    private int computeSpanCount() {
        Configuration config = getResources().getConfiguration();
        int widthDp = config.screenWidthDp;
        boolean isTablet = config.smallestScreenWidthDp >= 600;
        int targetCardDp = isTablet ? 200 : 170;
        if (config.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            int railDp = isTablet ? 290 : 260;
            return Math.min(5, Math.max(2, (widthDp - railDp) / targetCardDp));
        }
        return Math.min(4, Math.max(2, widthDp / targetCardDp));
    }

    private void fetchGatewayMetadataIfNeeded() {
        String url = sharedPreferences.getString("dflApiAddress", "");
        boolean urlChanged = !Objects.equals(url, lastCheckedGatewayUrl);
        lastCheckedGatewayUrl = url;
        if (!Utils.isValidServerURL(url)) {
            gatewayFetchFailed = false;
            return;
        }
        if (urlChanged || Sketch.comfyuiModes == null) {
            gatewayFetchFailed = false;
            sdApiHelper.sendRequest("getComfyuiMode", url, "/mode_config", null, "GET");
        }
        if (urlChanged || Sketch.loraList == null) {
            sdApiHelper.sendRequest("getLoras", url, "/loras", null, "GET");
        }
    }

    private void updateGatewayStatus() {
        String url = sharedPreferences.getString("dflApiAddress", "");
        int colorRes;
        int labelRes;
        if (!Utils.isValidServerURL(url)) {
            colorRes = R.color.status_warning;
            labelRes = R.string.status_setup;
        } else if (Sketch.comfyuiModes != null) {
            colorRes = R.color.status_connected;
            labelRes = R.string.status_connected;
        } else if (gatewayFetchFailed) {
            colorRes = R.color.status_offline;
            labelRes = R.string.status_offline;
        } else {
            colorRes = R.color.status_idle;
            labelRes = R.string.status_connecting;
        }
        ViewCompat.setBackgroundTintList(gatewayStatusDot,
                ColorStateList.valueOf(ContextCompat.getColor(this, colorRes)));
        gatewayStatusText.setText(labelRes);
    }

    private void applySystemBarInsets() {
        final View root = findViewById(R.id.main_root);
        if (root == null) {
            return;
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private boolean validateSettings() {
        if (!sdApiHelper.isValid()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.app_not_configured_title)
                    .setMessage(R.string.app_not_configured_message)
                    .setNegativeButton(R.string.cancel, (dialog, which) -> dialog.dismiss())
                    .setPositiveButton(R.string.configure, (dialog, which) ->
                            startActivity(new Intent(MainActivity.this, SettingsActivity.class)))
                    .show();
            return false;
        }
        return true;
    }

    public void gotoDrawingActivity(int sketchID) {
        if (!validateSettings()) return;
        Intent intent = new Intent(MainActivity.this, DrawingActivity.class);
        intent.putExtra("sketchId", sketchID);
        gotoDrawingActivity(intent);
    }

    private void gotoDrawingActivity(Intent intent) {
        DrawingActivity.clearPath();
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (sdApiHelper != null) {
            fetchGatewayMetadataIfNeeded();
            updateGatewayStatus();
        }
        showGrid(-1);
        PromptGenStore.setAppContext(this);
        PromptGenStore.get().restore(this);
        PromptGenStore.get().addListener(promptGenListener);
        onPromptGenChanged();
    }

    @Override
    protected void onPause() {
        PromptGenStore.get().removeListener(promptGenListener);
        super.onPause();
    }

    public Intent getIntentFromImage(Intent intent) {
        Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (uri == null) return null;
        String mimeType = this.getContentResolver().getType(uri);
        if (mimeType != null && mimeType.startsWith("image/")) {
            String filePath = Utils.getPathFromUri(uri, this);
            if (filePath != null) {
                Intent drawIntent = new Intent(this, DrawingActivity.class);
                drawIntent.putExtra("sketchId", -2);
                drawIntent.putExtra("bitmapPath", filePath);
                return drawIntent;
            }
        }
        return null;
    }

    public void showGrid(int rootSketchId) {
        LinearLayout noRecentImages = findViewById(R.id.no_recent_images);
        noRecentImages.setVisibility(View.GONE);
        View loCreateDrawing = findViewById(R.id.lo_create_drawing);
        TextView projectTitle = findViewById(R.id.textView2);

        if (rootSketchId == -1) {
            currentRootId = -1;
            loCreateDrawing.setVisibility(View.VISIBLE);
            btnProjectBack.setVisibility(View.GONE);
            appIconCard.setVisibility(View.VISIBLE);
            headerTitle.setText(R.string.home_title);
            projectTitle.setText(R.string.my_images);

            List<Sketch> dbSketchList = db.getSketchList();
            List<Sketch> showSketches = new ArrayList<>();
            Map<Integer, List<Sketch>> mapSketch = new HashMap<>();

            for (Sketch sketch : dbSketchList) {
                int rootId = getRootId(dbSketchList, sketch.getId());
                mapSketch.computeIfAbsent(rootId, k -> new ArrayList<>());
                Objects.requireNonNull(mapSketch.get(rootId)).add(sketch);
            }
            List<Integer> addedId = new ArrayList<>();
            for (Sketch s : dbSketchList) {
                int rootId = getRootId(dbSketchList, s.getId());
                if (!addedId.contains(rootId)) {
                    List<Sketch> members = mapSketch.get(rootId);
                    assert members != null;
                    if (members.size() > 1) {
                        Sketch sketchGroup = new Sketch();
                        sketchGroup.setId(rootId);
                        sketchGroup.setImgPreview(db.getSketchPreview(members.get(0).getId()));
                        sketchGroup.setChildren(members);
                        sketchGroup.setCreateDate(members.get(0).getCreateDate());
                        sketchGroup.setPrompt(members.get(0).getPrompt());
                        showSketches.add(sketchGroup);
                    } else if (members.size() == 1) {
                        members.get(0).setImgPreview(db.getSketchPreview(members.get(0).getId()));
                        showSketches.add(members.get(0));
                    }
                    addedId.add(rootId);
                }
            }
            sketches = showSketches;
            recyclerView.setAdapter(new SketchGridAdapter(this, showSketches));
            updateGalleryCount(showSketches.size());

            if (sketches.isEmpty()) {
                noRecentImages.setVisibility(View.VISIBLE);
            }
        } else {
            if (this.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
                loCreateDrawing.setVisibility(View.GONE);
            } else {
                loCreateDrawing.setVisibility(View.VISIBLE);
            }
            btnProjectBack.setVisibility(View.VISIBLE);
            appIconCard.setVisibility(View.GONE);
            headerTitle.setText("Project #" + rootSketchId);
            projectTitle.setText("Project images");
            for (Sketch sketchGroup : sketches) {
                if (sketchGroup.getId() == rootSketchId && sketchGroup.getChildren() != null) {
                    currentRootId = rootSketchId;
                    for (Sketch s : sketchGroup.getChildren()) {
                        if (s.getImgPreview() == null) {
                            s.setImgPreview(db.getSketchPreview(s.getId()));
                        }
                    }
                    recyclerView.setAdapter(new SketchGridAdapter(this, sketchGroup.getChildren()));
                    updateGalleryCount(sketchGroup.getChildren().size());
                    break;
                }
            }
        }
    }

    private void updateGalleryCount(int count) {
        if (count == 0) {
            galleryCount.setText("");
        } else {
            galleryCount.setText(count == 1 ? "1 item" : count + " items");
        }
    }

    public void deleteSketch(Sketch sketch) {
        if (sketch.getChildren() == null) {
            db.deleteSketch(sketch.getId());
        } else {
            db.deleteGroup(sketch.getChildren());
        }
        showGrid(-1);
    }

    public int getRootId(List<Sketch> sketches, int sketchId) {
        for (Sketch sketch : sketches) {
            if (sketch.getId() == sketchId) {
                if (sketch.getParentId() >= 0) {
                    int rootId = getRootId(sketches, sketch.getParentId());
                    return rootId >= 0 ? rootId : sketchId;
                } else if (sketch.getParentId() == -1) {
                    return sketchId;
                }
                break;
            }
        }
        return -1;
    }

    public void goBack() {
        if (currentRootId != -1) {
            showGrid(-1);
        } else {
            moveTaskToBack(true);
        }
    }

    private void showPromptDialog() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_prompt, null);
        dialog.setContentView(sheetView);
        PromptSheetHelper.expandOnShow(dialog);

        TextView sheetTitle = sheetView.findViewById(R.id.sheet_title);
        sheetTitle.setText("Generate Image");

        final MultiAutoCompleteTextView promptTV = sheetView.findViewById(R.id.sd_prompt);
        final MultiAutoCompleteTextView negPromptTV = sheetView.findViewById(R.id.sd_negative_prompt);
        promptTV.setText(sharedPreferences.getString("txt2imgPrompt", ""));
        PromptSheetHelper.attachPromptAutocomplete(this, sharedPreferences, promptTV);
        PromptSheetHelper.setupNegativePromptToggle(
                sheetView.findViewById(R.id.neg_prompt_toggle),
                sheetView.findViewById(R.id.neg_prompt_layout),
                negPromptTV,
                sheetView.findViewById(R.id.neg_prompt_summary),
                sheetView.findViewById(R.id.neg_prompt_chevron),
                sharedPreferences.getString("txt2imgNegPrompt", ""));

        txt2imgPromptView = promptTV;

        btnCaption = sheetView.findViewById(R.id.btnCaption);
        btnCaption.setVisibility(View.VISIBLE);
        btnCaption.setOnClickListener(view -> choosePromptTool());

        btnStop = sheetView.findViewById(R.id.btnStop);
        btnStop.setOnClickListener(view -> {
            PromptGenService.cancel(MainActivity.this);
            Toast.makeText(MainActivity.this, "Stopping...", Toast.LENGTH_SHORT).show();
        });
        updatePromptGenButtons();

        // txt2img sheet hides mode category filter and shows aspect ratio chips
        sheetView.findViewById(R.id.mode_filter_scroll).setVisibility(View.GONE);
        sheetView.findViewById(R.id.aspect_ratio_section).setVisibility(View.VISIBLE);

        Map<String, String> txt2imgModeMap = Sketch.txt2imgModeMap();
        List<String> filteredModes = new ArrayList<>(txt2imgModeMap.keySet());
        TextInputLayout modeLayout = sheetView.findViewById(R.id.sd_mode_layout);
        AutoCompleteTextView modeView = sheetView.findViewById(R.id.sd_mode_selection);
        MaterialButton btnGenerate = sheetView.findViewById(R.id.btn_generate);
        PromptSheetHelper.bindModeDropdown(this, modeLayout, modeView, btnGenerate, filteredModes, lastModeLabel);

        ParamOverrideHelper.Controller paramController =
                ParamOverrideHelper.attach(this, sdApiHelper, sheetView, lastParamOverrides);
        String initialModeText = modeView.getText() == null ? "" : modeView.getText().toString();
        paramController.setMode(txt2imgModeMap.get(initialModeText));
        modeView.setOnItemClickListener((parent, view, position, id) -> {
            String sel = modeView.getText() == null ? "" : modeView.getText().toString();
            paramController.setMode(txt2imgModeMap.get(sel));
        });

        ChipGroup aspectGroup = sheetView.findViewById(R.id.chip_group_aspect);
        String initialAspect = lastAspectRatio != null
                ? lastAspectRatio
                : sharedPreferences.getString("sdImageAspect", ASPECT_RATIO_SQUARE);
        aspectGroup.check(PromptSheetHelper.aspectChipId(initialAspect));

        Slider batchSlider = sheetView.findViewById(R.id.sd_num_generation);
        TextView batchVal = sheetView.findViewById(R.id.sd_num_generation_val);
        PromptSheetHelper.setupBatchSlider(batchSlider, batchVal);

        sheetView.findViewById(R.id.btn_cancel).setOnClickListener(v -> dialog.dismiss());
        btnGenerate.setOnClickListener(v -> {
            String selectedMode = modeView.getText() == null ? "" : modeView.getText().toString();
            String cnMode = txt2imgModeMap.get(selectedMode);
            if (cnMode == null) {
                Toast.makeText(this, R.string.no_workflows_hint, Toast.LENGTH_SHORT).show();
                return;
            }
            String promptText = promptTV.getText().toString();
            String negPromptText = negPromptTV.getText().toString();
            sharedPreferences.edit()
                    .putString("txt2imgPrompt", promptText)
                    .putString("txt2imgNegPrompt", negPromptText)
                    .apply();

            lastModeLabel = selectedMode;
            lastAspectRatio = PromptSheetHelper.aspectFromChipGroup(aspectGroup);
            lastParamOverrides = paramController.toOverridesJson();

            Intent intent = new Intent(MainActivity.this, DrawingActivity.class);
            intent.putExtra("sketchId", -3);
            intent.putExtra("cnMode", cnMode);
            intent.putExtra("prompt", promptText);
            intent.putExtra("negPrompt", negPromptText);
            intent.putExtra("aspectRatio", lastAspectRatio);
            intent.putExtra("paramOverrides", lastParamOverrides);
            intent.putExtra("numGen", Math.round(batchSlider.getValue()));
            dialog.dismiss();
            gotoDrawingActivity(intent);
        });

        dialog.setOnDismissListener(d -> {
            txt2imgPromptView = null;
            btnCaption = null;
            btnStop = null;
        });
        dialog.show();
    }

    // ------------------------------------------------------------------
    // Prompt generation: text -> text
    // ------------------------------------------------------------------

    private void onPromptGenChanged() {
        updatePromptGenButtons();
        applyPromptGenResult();

        PromptGenStore store = PromptGenStore.get();
        if (PromptGenStore.STATE_ERROR.equals(store.getState())) {
            String message = store.getError();
            if (!message.isEmpty() && !message.equals(shownPromptGenError)) {
                shownPromptGenError = message;
                showMessage(message);
            }
        }
    }

    private void applyPromptGenResult() {
        String text = PromptGenStore.get().takeResult();
        if (text == null) {
            return;
        }
        if (txt2imgPromptView != null) {
            txt2imgPromptView.setText(text);
        }
        sharedPreferences.edit().putString("txt2imgPrompt", text).apply();
        Toast.makeText(this, "Prompt generated.", Toast.LENGTH_SHORT).show();
    }

    private void updatePromptGenButtons() {
        boolean running = PromptGenStore.get().isRunning();
        if (btnCaption != null) {
            btnCaption.setEnabled(!running);
            btnCaption.setText(running ? "Running…" : getString(R.string.ai_prompt));
        }
        if (btnStop != null) {
            btnStop.setVisibility(running ? View.VISIBLE : View.GONE);
        }
    }

    private void choosePromptTool() {
        String baseUrl = sharedPreferences.getString("dflApiAddress", "");
        PromptToolCatalog.load(this, baseUrl, new PromptToolCatalog.Callback() {
            @Override
            public void onTools(List<PromptTool> tools) {
                runOnUiThread(() -> showToolPicker(tools));
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> showMessage(message));
            }
        });
    }

    private void showToolPicker(List<PromptTool> tools) {
        if (isFinishing()) {
            return;
        }
        List<PromptTool> usable = PromptTool.usableFor(tools, false, false);
        if (usable.isEmpty()) {
            showMessage("The gateway offers no workflow that works without an image.");
            return;
        }
        String[] labels = new String[usable.size()];
        for (int i = 0; i < usable.size(); i++) {
            labels[i] = usable.get(i).label();
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Choose AI Prompt Tool")
                .setItems(labels, (dialog, which) -> startPromptGen(usable.get(which)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void startPromptGen(PromptTool tool) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("workflow", tool.workflow);
            if (!tool.promptKey.isEmpty()) {
                String prompt = currentPrompt();
                if (!prompt.isEmpty()) {
                    payload.put(tool.promptKey, prompt);
                }
            }
        } catch (JSONException e) {
            showMessage("Cannot build the request: " + e.getMessage());
            return;
        }

        File file;
        try {
            file = File.createTempFile("promptgen", ".json", getCacheDir());
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            showMessage("Cannot store the request: " + e.getMessage());
            return;
        }

        PromptGenService.start(this, file.getAbsolutePath(), tool.workflow, tool.label(), -1);
        shownPromptGenError = "";
        Toast.makeText(this, "Generating...", Toast.LENGTH_SHORT).show();
        updatePromptGenButtons();
    }

    private String currentPrompt() {
        if (txt2imgPromptView != null) {
            CharSequence text = txt2imgPromptView.getText();
            if (text != null && !text.toString().trim().isEmpty()) {
                return text.toString();
            }
        }
        String prompt = sharedPreferences.getString("txt2imgPrompt", "");
        return prompt == null ? "" : prompt;
    }

    private void showMessage(String message) {
        if (isFinishing()) {
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setMessage(message)
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    private void addTxt2img() {
        if (!validateSettings()) return;
        showPromptDialog();
    }

    private void launchCamera() {
        if (!validateSettings()) return;

        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        if (intent.resolveActivity(getPackageManager()) != null) {
            Uri imageUri = FileProvider.getUriForFile(this, "com.jsoft.diffusionpaint.fileprovider", mImageFile);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, imageUri);
            List<ResolveInfo> resInfoList = getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
            for (ResolveInfo resolveInfo : resInfoList) {
                String packageName = resolveInfo.activityInfo.packageName;
                grantUriPermission(packageName, imageUri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
            cameraResultLauncher.launch(intent);
        }
    }

    private void pickImage() {
        if (!validateSettings()) return;

        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        pickImageLauncher.launch(intent);
    }

    ActivityResultLauncher<Intent> pickImageLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null && result.getData().getData() != null) {
                    Uri uri = result.getData().getData();
                    String mimeType = this.getContentResolver().getType(uri);
                    String filePath = null;
                    if (mimeType != null && mimeType.startsWith("image/")) {
                        filePath = Utils.getPathFromUri(uri, this);
                    }
                    Intent intent = new Intent(MainActivity.this, DrawingActivity.class);
                    intent.putExtra("sketchId", -2);
                    intent.putExtra("bitmapPath", filePath);
                    gotoDrawingActivity(intent);
                }
            });

    ActivityResultLauncher<Intent> cameraResultLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            (ActivityResult result) -> {
                if (result.getResultCode() == Activity.RESULT_OK) {
                    Intent intent = new Intent(MainActivity.this, DrawingActivity.class);
                    intent.putExtra("sketchId", -2);
                    intent.putExtra("bitmapPath", mImageFile.getAbsolutePath());
                    gotoDrawingActivity(intent);
                }
            });

    private static final int REQ_APP_PERMISSIONS = 100;

    public void isPermissionGranted() {
        List<String> missing = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.CAMERA);
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
            if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
            if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (Build.VERSION.SDK_INT >= 37
                && checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.ACCESS_LOCAL_NETWORK);
        }
        if (!missing.isEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toArray(new String[0]), REQ_APP_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @androidx.annotation.NonNull String[] permissions, @androidx.annotation.NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_APP_PERMISSIONS && Build.VERSION.SDK_INT >= 37) {
            for (int i = 0; i < permissions.length; i++) {
                if (Manifest.permission.ACCESS_LOCAL_NETWORK.equals(permissions[i])
                        && i < grantResults.length
                        && grantResults[i] == PackageManager.PERMISSION_GRANTED) {
                    lastCheckedGatewayUrl = null;
                    fetchGatewayMetadataIfNeeded();
                    updateGatewayStatus();
                    break;
                }
            }
        }
    }

    @Override
    public void onSdApiFailure(String requestType, String errMessage) {
        if ("getComfyuiMode".equals(requestType)) {
            gatewayFetchFailed = true;
            updateGatewayStatus();
        }
    }

    @Override
    public void onSdApiResponse(String requestType, String responseBody) {
        try {
            if ("getComfyuiMode".equals(requestType)) {
                Sketch.comfyuiModes = new JSONArray(responseBody);
                gatewayFetchFailed = false;
                updateGatewayStatus();
            } else if ("getLoras".equals(requestType)) {
                Sketch.loraList = new JSONArray(responseBody);
            }
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }
}
