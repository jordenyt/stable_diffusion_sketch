package com.jsoft.diffusionpaint;

import static com.jsoft.diffusionpaint.dto.Sketch.*;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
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
import com.jaredrummler.android.colorpicker.ColorPickerDialog;
import com.jaredrummler.android.colorpicker.ColorPickerDialogListener;
import com.jsoft.diffusionpaint.component.CircleView;
import com.jsoft.diffusionpaint.component.DrawingView;
import com.jsoft.diffusionpaint.component.DrawingViewListener;
import com.jsoft.diffusionpaint.dto.PromptTool;
import com.jsoft.diffusionpaint.dto.SdParam;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DrawingActivity extends AppCompatActivity implements ColorPickerDialogListener, DrawingViewListener, SdApiResponseListener {

    private DrawingView mDrawingView;
    private CircleView circleView;
    private int mCurrentColor;
    private int mCurrentStroke;
    private int mCurrentBlur;
    private PaintDb db;
    private Sketch mCurrentSketch;
    private Slider seekWidth;
    private Slider seekBlur;
    private TextView tvWidth;
    private TextView tvBlur;
    private String aspectRatio;
    private SdApiHelper sdApiHelper;
    private Button btnCaption;
    private Button btnStop;

    private MaterialCardView colorButton;
    private ImageButton undoButton;
    private ImageButton redoButton;
    private ImageButton sdButton;
    private ImageButton brushButton;
    private ImageButton eraserButton;
    private ImageButton eyedropperButton;
    private ImageButton brushSettingsButton;
    private ImageButton refButton;
    private ImageButton moveButton;
    private View brushSettingsCard;
    private View modeStatusPill;
    private ImageView modeIcon;
    private TextView modeLabel;
    private MaterialCardView imgRefCard;
    private ImageView imgRef;
    private Bitmap bmRef;
    private boolean isEyedropperActive = false;
    private int startIntentSketchId;

    public static ArrayList<Path> mPaths = new ArrayList<>();
    public static ArrayList<Paint> mPaints = new ArrayList<>();
    public static ArrayList<Path> mUndonePaths = new ArrayList<>();
    public static ArrayList<Paint> mUndonePaints = new ArrayList<>();
    private MultiAutoCompleteTextView promptTextView;
    private SharedPreferences sharedPreferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        db = new PaintDb(this);
        sdApiHelper = new SdApiHelper(this, this);
        sharedPreferences = getSharedPreferences("MyPrefs", Context.MODE_PRIVATE);

        String dflApiAddress = sharedPreferences.getString("dflApiAddress", "");
        if (Utils.isValidServerURL(dflApiAddress)) {
            if (Sketch.comfyuiModes == null) {
                sdApiHelper.sendRequest("getComfyuiMode", dflApiAddress, "/mode_config", null, "GET");
            }
            if (Sketch.loraList == null) {
                sdApiHelper.sendRequest("getLoras", dflApiAddress, "/loras", null, "GET");
            }
        }
        loadSketch(getIntent());
    }

    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        loadSketch(intent);
    }

    public static void clearPath() {
        mPaths = new ArrayList<>();
        mPaints = new ArrayList<>();
        mUndonePaths = new ArrayList<>();
        mUndonePaints = new ArrayList<>();
    }

    private void loadSketch(Intent i) {
        mCurrentSketch = new Sketch();
        int sketchId = i.getIntExtra("sketchId", -1);
        int parentId = i.getIntExtra("parentId", -1);
        String bitmapPath = i.getStringExtra("bitmapPath");
        aspectRatio = sharedPreferences.getString("sdImageAspect", ASPECT_RATIO_SQUARE);
        Bitmap rotatedBitmap = null;
        startIntentSketchId = sketchId;
        if (sketchId >= 0) {
            Sketch dbSketch = db.getSketch(sketchId);
            if (dbSketch != null) {
                mCurrentSketch = dbSketch;
            }
        } else if (sketchId == -2) {
            mCurrentSketch.setId(sketchId);
            mCurrentSketch.setParentId(parentId);
            mCurrentSketch.setPrompt(i.getStringExtra("prompt"));
            mCurrentSketch.setNegPrompt(i.getStringExtra("negPrompt"));

            mCurrentSketch.setExif(Utils.getImageExif(bitmapPath));
            if (!i.hasExtra("prompt")) {
                try {
                    JSONObject jsonExif = new JSONObject(mCurrentSketch.getExif());
                    if (jsonExif.has("UserComment")) {
                        String userComment = jsonExif.getString("UserComment");
                        Matcher matcher = Pattern.compile("(.*)[\\n\\?]Negative prompt: (.*)[\\n\\?]Steps: (.*)").matcher(userComment);
                        if (matcher.find()) {
                            if (mCurrentSketch.getPrompt() == null) {
                                mCurrentSketch.setPrompt(matcher.group(1));
                            }
                            if (mCurrentSketch.getNegPrompt() == null) {
                                mCurrentSketch.setNegPrompt(matcher.group(2));
                            }
                        } else {
                            matcher = Pattern.compile("(.*)[\\n\\?]Steps: (.*)").matcher(userComment);
                            if (matcher.find()) {
                                if (mCurrentSketch.getPrompt() == null) {
                                    mCurrentSketch.setPrompt(matcher.group(1));
                                }
                                if (mCurrentSketch.getNegPrompt() == null) {
                                    mCurrentSketch.setNegPrompt("");
                                }
                            }
                        }
                    }
                    if (!jsonExif.has("ImageDescription")) {
                        String filename = bitmapPath.substring(bitmapPath.lastIndexOf("/") + 1);
                        jsonExif.put("ImageDescription", filename);
                        mCurrentSketch.setExif(jsonExif.toString());
                    }
                } catch (Exception ignored) {}
            }
            rotatedBitmap = Utils.getBitmapFromPath(bitmapPath);
        } else if (sketchId == -3) {
            ViewSdImageActivity.mBitmap = null;
            ViewSdImageActivity.inpaintBitmap = null;
            ViewSdImageActivity.isCallingAPI = false;
            String cnMode = i.getStringExtra("cnMode");
            String promptText = i.getStringExtra("prompt");
            String negPromptText = i.getStringExtra("negPrompt");
            String aspectRatioText = i.getStringExtra("aspectRatio");
            String style = i.getStringExtra("style");
            int numGen = i.getIntExtra("numGen", 1);
            Intent intent = new Intent(DrawingActivity.this, ViewSdImageActivity.class);
            intent.putExtra("sketchId", -3);
            intent.putExtra("cnMode", cnMode);
            intent.putExtra("prompt", promptText);
            intent.putExtra("negPrompt", negPromptText);
            intent.putExtra("style", style);
            intent.putExtra("aspectRatio", aspectRatioText);
            intent.putExtra("paramOverrides", i.getStringExtra("paramOverrides"));
            intent.putExtra("numGen", numGen);
            sdViewerActivityResultLauncher.launch(intent);
        }

        setContentView(R.layout.activity_drawing);
        applyCutoutInsets();

        mDrawingView = findViewById(R.id.drawing_view);
        try {
            int canvasDim = Integer.parseInt(sharedPreferences.getString("canvasDim", "3840"));
            mDrawingView.setCanvasSize(canvasDim);
        } catch (Exception ignored) {}
        mCurrentColor = Color.argb(127, 0, 0, 255);
        mDrawingView.setPaintColor(mCurrentColor);
        mDrawingView.setListener(this);

        seekWidth = findViewById(R.id.seek_width);
        seekBlur = findViewById(R.id.seek_blur);
        tvWidth = findViewById(R.id.txt_width);
        tvBlur = findViewById(R.id.txt_blur);
        mCurrentStroke = Math.round(seekWidth.getValue());
        mCurrentBlur = Math.round(seekBlur.getValue());
        tvWidth.setText(mCurrentStroke + " px");
        tvBlur.setText(String.valueOf(mCurrentBlur));
        mDrawingView.setPaintStrokeWidth(mCurrentStroke);
        mDrawingView.setPaintStrokeBlur(mCurrentBlur);

        circleView = findViewById(R.id.circle_pen);
        circleView.setColor(mCurrentColor);
        circleView.setRadius((float) mCurrentStroke);
        circleView.setBlur((float) mCurrentBlur);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() { goBack(); }
        });

        if (sketchId >= 0) {
            if (mCurrentSketch.getImgPreview() != null) {
                mDrawingView.setmBaseBitmap(mCurrentSketch.getImgBackground() == null
                        ? mCurrentSketch.getImgPreview() : mCurrentSketch.getImgBackground());
                mDrawingView.setmBasePathBitmap(mCurrentSketch.getImgPaint());
            }
        }

        initButtons();
        applyImmersiveMode();

        if (sketchId == -2) {
            mDrawingView.setmBaseBitmap(rotatedBitmap);
            mDrawingView.prepareBitmap(mCurrentSketch, null);
        } else if (sketchId == -1) {
            Bitmap emptyImg = Utils.getEmptyBackground(1280, aspectRatio);
            mDrawingView.setmBaseBitmap(emptyImg);
            mCurrentSketch.setImgBackground(emptyImg);
            mDrawingView.prepareBitmap(mCurrentSketch, null);
        }
    }

    private void applyCutoutInsets() {
        final View topBar = findViewById(R.id.drawing_top_bar);
        final View bottomDock = findViewById(R.id.pill_bottom_dock);
        final int basePadH = Math.round(12 * getResources().getDisplayMetrics().density);
        final int basePadTop = Math.round(12 * getResources().getDisplayMetrics().density);
        final int baseBottomMargin = Math.round(16 * getResources().getDisplayMetrics().density);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.drawing_root), (v, windowInsets) -> {
            Insets cutout = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout());
            topBar.setPadding(
                    basePadH + cutout.left,
                    basePadTop + cutout.top,
                    basePadH + cutout.right,
                    0);
            if (bottomDock.getLayoutParams() instanceof androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) {
                androidx.constraintlayout.widget.ConstraintLayout.LayoutParams lp =
                        (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) bottomDock.getLayoutParams();
                lp.bottomMargin = baseBottomMargin + cutout.bottom;
                bottomDock.setLayoutParams(lp);
            }
            return windowInsets;
        });
    }

    public void goBack() {
        gotoMainActivity();
    }

    private void applyImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.systemBars());
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyImmersiveMode();
        }
    }

    protected void initButtons() {
        modeStatusPill = findViewById(R.id.pill_mode_status);
        modeIcon = findViewById(R.id.img_drawing_mode);
        modeLabel = findViewById(R.id.txt_drawing_mode);
        brushSettingsCard = findViewById(R.id.card_brush_settings);

        colorButton = findViewById(R.id.btn_color);
        colorButton.setCardBackgroundColor(mCurrentColor);
        colorButton.setOnClickListener(view -> ColorPickerDialog.newBuilder()
                .setDialogType(ColorPickerDialog.TYPE_PRESETS)
                .setAllowPresets(true)
                .setDialogId(0)
                .setColor(mCurrentColor)
                .setShowAlphaSlider(true)
                .show(this));

        seekWidth.addOnChangeListener((slider, value, fromUser) -> {
            mCurrentStroke = Math.round(value);
            tvWidth.setText(mCurrentStroke + " px");
            mDrawingView.setPaintStrokeWidth(mCurrentStroke);
            circleView.setRadius((float) mCurrentStroke);
        });

        seekBlur.addOnChangeListener((slider, value, fromUser) -> {
            mCurrentBlur = Math.round(value);
            tvBlur.setText(String.valueOf(mCurrentBlur));
            mDrawingView.setPaintStrokeBlur(mCurrentBlur);
            circleView.setBlur((float) mCurrentBlur);
        });

        undoButton = findViewById(R.id.btn_undo);
        undoButton.setOnClickListener(view -> mDrawingView.undo());

        redoButton = findViewById(R.id.btn_redo);
        redoButton.setOnClickListener(view -> mDrawingView.redo());

        ImageButton saveButton = findViewById(R.id.btn_save_back);
        saveButton.setOnClickListener(view -> {
            saveSketch();
            gotoMainActivity();
        });

        moveButton = findViewById(R.id.btn_move);
        moveButton.setOnClickListener(view -> {
            if (!mDrawingView.getIsTranslate()) {
                if (isEyedropperActive) {
                    isEyedropperActive = false;
                    mDrawingView.setEyedropper(false);
                }
                brushSettingsCard.setVisibility(View.GONE);
                mDrawingView.setIsTranslate(true);
            } else {
                mDrawingView.setIsTranslate(false);
            }
            updateToolStates();
        });

        modeStatusPill.setOnClickListener(v -> {
            if (mDrawingView.getIsTranslate()) {
                mDrawingView.setIsTranslate(false);
                updateToolStates();
            } else if (isEyedropperActive) {
                isEyedropperActive = false;
                mDrawingView.setEyedropper(false);
                updateToolStates();
            }
        });

        sdButton = findViewById(R.id.btn_stable_diffusion);
        sdButton.setOnClickListener(view -> showInputDialog());

        brushButton = findViewById(R.id.btn_brush);
        brushButton.setOnClickListener(v -> {
            mDrawingView.setIsTranslate(false);
            isEyedropperActive = false;
            mDrawingView.setEyedropper(false);
            mDrawingView.setPenMode();
            circleView.setColor(mCurrentColor);
            updateToolStates();
        });

        eraserButton = findViewById(R.id.btn_eraser);
        eraserButton.setOnClickListener(v -> {
            mDrawingView.setIsTranslate(false);
            isEyedropperActive = false;
            mDrawingView.setEyedropper(false);
            if (!mDrawingView.getIsEraserMode()) {
                mDrawingView.setEraserMode();
                circleView.setColor(Color.BLACK);
            } else {
                mDrawingView.setPenMode();
                circleView.setColor(mCurrentColor);
            }
            updateToolStates();
        });

        eyedropperButton = findViewById(R.id.btn_eyedropper);
        eyedropperButton.setOnClickListener(v -> enterEyedropper());

        circleView.setOnClickListener(view -> {
            if (!mDrawingView.getIsEraserMode()) {
                enterEyedropper();
            }
        });

        brushSettingsButton = findViewById(R.id.btn_brush_settings);
        brushSettingsButton.setOnClickListener(v -> {
            boolean show = brushSettingsCard.getVisibility() != View.VISIBLE;
            brushSettingsCard.setVisibility(show ? View.VISIBLE : View.GONE);
            updateToolStates();
        });

        refButton = findViewById(R.id.btn_img_reference);
        refButton.setOnClickListener(view -> pickImage());

        imgRefCard = findViewById(R.id.img_reference_card);
        imgRef = findViewById(R.id.img_reference);
        imgRefCard.setOnClickListener(view -> pickImage());
        imgRefCard.setOnLongClickListener(view -> {
            bmRef = null;
            mCurrentSketch.setImgReference(null);
            updateReferencePreview();
            Toast.makeText(this, R.string.clear_ref_hint, Toast.LENGTH_SHORT).show();
            return true;
        });

        bmRef = mCurrentSketch.getImgReference();
        updateReferencePreview();
        updateToolStates();
    }

    private void enterEyedropper() {
        mDrawingView.setIsTranslate(false);
        brushSettingsCard.setVisibility(View.GONE);
        isEyedropperActive = !isEyedropperActive;
        mDrawingView.setEyedropper(isEyedropperActive);
        updateToolStates();
    }

    private void updateReferencePreview() {
        if (bmRef != null) {
            imgRef.setImageBitmap(bmRef);
            imgRefCard.setVisibility(View.VISIBLE);
            refButton.setVisibility(View.GONE);
        } else {
            imgRefCard.setVisibility(View.GONE);
            refButton.setVisibility(View.VISIBLE);
        }
    }

    private void updateToolStates() {
        boolean isTranslate = mDrawingView.getIsTranslate();
        boolean isEraser = mDrawingView.getIsEraserMode();
        boolean settingsOpen = brushSettingsCard.getVisibility() == View.VISIBLE;

        boolean brushActive = !isTranslate && !isEyedropperActive && !isEraser;
        boolean eraserActive = !isTranslate && !isEyedropperActive && isEraser;

        brushButton.setBackgroundResource(brushActive ? R.drawable.bg_studio_tool_active : android.R.color.transparent);
        eraserButton.setBackgroundResource(eraserActive ? R.drawable.bg_studio_tool_active : android.R.color.transparent);
        eyedropperButton.setBackgroundResource(isEyedropperActive ? R.drawable.bg_studio_tool_active : android.R.color.transparent);
        moveButton.setBackgroundResource(isTranslate ? R.drawable.bg_studio_tool_active : android.R.color.transparent);
        brushSettingsButton.setBackgroundResource(settingsOpen ? R.drawable.bg_studio_tool_active : android.R.color.transparent);

        colorButton.setEnabled(!isEraser && !isTranslate);
        colorButton.setAlpha(isEraser || isTranslate ? 0.35f : 1.0f);

        if (isTranslate) {
            modeIcon.setImageResource(R.drawable.magnifying_glass_icon);
            modeLabel.setText(R.string.pan_zoom);
        } else if (isEyedropperActive) {
            modeIcon.setImageResource(R.drawable.ic_eyedropper);
            modeLabel.setText(R.string.eyedropper);
        } else if (isEraser) {
            modeIcon.setImageResource(R.drawable.ic_eraser);
            modeLabel.setText(R.string.eraser);
        } else {
            modeIcon.setImageResource(R.drawable.ic_brush);
            modeLabel.setText(R.string.brush);
        }
    }

    public void gotoMainActivity() {
        clearPath();
        Intent intent = new Intent(this, MainActivity.class);
        startActivity(intent);
        finish();
    }

    private void showInputDialog() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_prompt, null);
        dialog.setContentView(sheetView);
        PromptSheetHelper.expandOnShow(dialog);

        TextView sheetTitle = sheetView.findViewById(R.id.sheet_title);
        sheetTitle.setText("Diffuse Sketch");

        final MultiAutoCompleteTextView promptTV = sheetView.findViewById(R.id.sd_prompt);
        final MultiAutoCompleteTextView negPromptTV = sheetView.findViewById(R.id.sd_negative_prompt);
        promptTV.setText(mCurrentSketch.getPrompt());
        PromptSheetHelper.attachPromptAutocomplete(this, sharedPreferences, promptTV);
        PromptSheetHelper.setupNegativePromptToggle(
                sheetView.findViewById(R.id.neg_prompt_toggle),
                sheetView.findViewById(R.id.neg_prompt_layout),
                negPromptTV,
                sheetView.findViewById(R.id.neg_prompt_summary),
                sheetView.findViewById(R.id.neg_prompt_chevron),
                mCurrentSketch.getNegPrompt());

        promptTextView = promptTV;

        btnCaption = sheetView.findViewById(R.id.btnCaption);
        btnStop = sheetView.findViewById(R.id.btnStop);
        btnCaption.setOnClickListener(view -> choosePromptTool());
        btnStop.setOnClickListener(view -> {
            PromptGenService.cancel(DrawingActivity.this);
            Toast.makeText(DrawingActivity.this, "Stopping...", Toast.LENGTH_SHORT).show();
        });
        updatePromptGenButtons();

        // DrawingActivity shows mode category filter chips and hides aspect ratio chips
        sheetView.findViewById(R.id.mode_filter_scroll).setVisibility(View.VISIBLE);
        sheetView.findViewById(R.id.aspect_ratio_section).setVisibility(View.GONE);

        Map<String, String> modeMap = new LinkedHashMap<>();
        Map<String, String> cnModeMap = Sketch.cnModeMap();
        for (String mode : cnModeMap.keySet()) {
            modeMap.put(mode, cnModeMap.get(mode));
        }

        TextInputLayout modeLayout = sheetView.findViewById(R.id.sd_mode_layout);
        AutoCompleteTextView modeView = sheetView.findViewById(R.id.sd_mode_selection);
        MaterialButton btnGenerate = sheetView.findViewById(R.id.btn_generate);
        ChipGroup modeTypeGroup = sheetView.findViewById(R.id.chip_group_mode_type);
        ParamOverrideHelper.Controller paramController =
                ParamOverrideHelper.attach(this, sdApiHelper, sheetView, mCurrentSketch.getParamOverrides());

        Runnable applyFilter = () -> {
            int checkedId = modeTypeGroup.getCheckedChipId();
            String modeType = "all";
            if (checkedId == R.id.chip_txt2img) {
                modeType = SdParam.SD_MODE_TYPE_TXT2IMG;
            } else if (checkedId == R.id.chip_img2img) {
                modeType = SdParam.SD_MODE_TYPE_IMG2IMG;
            } else if (checkedId == R.id.chip_inpaint) {
                modeType = SdParam.SD_MODE_TYPE_INPAINT;
            }
            List<String> filtered = new ArrayList<>();
            String matchLabel = null;
            for (String displayName : modeMap.keySet()) {
                SdParam sdParam = sdApiHelper.getSdCnParm(modeMap.get(displayName));
                if ("all".equals(modeType) || modeType.equals(sdParam.type)) {
                    filtered.add(displayName);
                    if (Objects.equals(modeMap.get(displayName), mCurrentSketch.getCnMode())) {
                        matchLabel = displayName;
                    }
                }
            }
            PromptSheetHelper.bindModeDropdown(this, modeLayout, modeView, btnGenerate, filtered, matchLabel);
            String activeMode = modeView.getText() == null ? "" : modeView.getText().toString();
            paramController.setMode(modeMap.get(activeMode));
        };
        modeTypeGroup.setOnCheckedStateChangeListener((group, checkedIds) -> applyFilter.run());
        modeView.setOnItemClickListener((parent, view, position, id) -> {
            String activeMode = modeView.getText() == null ? "" : modeView.getText().toString();
            paramController.setMode(modeMap.get(activeMode));
        });
        applyFilter.run();

        Slider batchSlider = sheetView.findViewById(R.id.sd_num_generation);
        TextView batchVal = sheetView.findViewById(R.id.sd_num_generation_val);
        PromptSheetHelper.setupBatchSlider(batchSlider, batchVal);

        sheetView.findViewById(R.id.btn_cancel).setOnClickListener(v -> dialog.dismiss());
        btnGenerate.setOnClickListener(v -> {
            String selectedMode = modeView.getText() == null ? "" : modeView.getText().toString();
            String cnMode = modeMap.get(selectedMode);
            if (cnMode == null) {
                Toast.makeText(this, R.string.no_workflows_hint, Toast.LENGTH_SHORT).show();
                return;
            }
            mCurrentSketch.setPrompt(promptTV.getText().toString());
            mCurrentSketch.setCnMode(cnMode);
            mCurrentSketch.setNegPrompt(negPromptTV.getText().toString());
            mCurrentSketch.setParamOverrides(paramController.toOverridesJson());
            saveSketch();
            int numGen = Math.round(batchSlider.getValue());
            dialog.dismiss();
            if (mCurrentSketch.getCnMode().startsWith("inpaint") && mDrawingView.isEmpty() && Utils.isEmptyBitmap(mCurrentSketch.getImgPaint())) {
                gotoViewSdImageActivity(mCurrentSketch.getId(), CN_MODE_ORIGIN, numGen, null);
            } else {
                gotoViewSdImageActivity(mCurrentSketch.getId(), mCurrentSketch.getCnMode(), numGen, mCurrentSketch.getParamOverrides());
            }
        });

        dialog.setOnDismissListener(d -> {
            promptTextView = null;
            btnCaption = null;
            btnStop = null;
        });
        if (!isFinishing()) dialog.show();
    }

    // ------------------------------------------------------------------
    // Prompt generation: image (+ text) -> text
    // ------------------------------------------------------------------

    private final PromptGenStore.Listener promptGenListener =
            store -> runOnUiThread(this::onPromptGenChanged);

    private String shownPromptGenError = "";
    private String shownPromptGenState = "";

    @Override
    protected void onResume() {
        super.onResume();
        PromptGenStore.setAppContext(this);
        PromptGenStore.get().restore(this);
        PromptGenStore.get().addListener(promptGenListener);
        onPromptGenChanged();
    }

    @Override
    protected void onPause() {
        super.onPause();
        PromptGenStore.get().removeListener(promptGenListener);
    }

    private void onPromptGenChanged() {
        updatePromptGenButtons();
        applyPromptGenResult();

        PromptGenStore store = PromptGenStore.get();
        String state = store.getState();
        if (PromptGenStore.STATE_ERROR.equals(state)) {
            String message = store.getError();
            if (!message.isEmpty() && !message.equals(shownPromptGenError)) {
                shownPromptGenError = message;
                showMessage(message);
            }
        } else if (PromptGenStore.STATE_CANCELLED.equals(state)
                && !PromptGenStore.STATE_CANCELLED.equals(shownPromptGenState)) {
            Toast.makeText(this, "The request was stopped.", Toast.LENGTH_SHORT).show();
        }
        shownPromptGenState = state;
    }

    private void applyPromptGenResult() {
        String text = PromptGenStore.get().takeResult();
        if (text == null) {
            return;
        }
        if (promptTextView != null) {
            promptTextView.setText(text);
        }
        mCurrentSketch.setPrompt(text);
        saveSketch();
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
        Bitmap reference = currentReference();
        List<PromptTool> usable = PromptTool.usableFor(tools, true, reference != null);
        if (usable.isEmpty()) {
            showMessage("No workflow fits the images of this sketch.");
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

            if (!tool.image1Key.isEmpty()) {
                Bitmap background = mCurrentSketch.getImgBackground() != null
                        ? mCurrentSketch.getImgBackground() : mCurrentSketch.getImgPreview();
                if (background != null) {
                    payload.put(tool.image1Key, Utils.jpg2Base64String(scaleForPrompt(background)));
                }
            }
            if (!tool.image2Key.isEmpty()) {
                Bitmap reference = currentReference();
                if (reference != null) {
                    payload.put(tool.image2Key, Utils.jpg2Base64String(scaleForPrompt(reference)));
                }
            }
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

        PromptGenService.start(this, file.getAbsolutePath(), tool.workflow, tool.label(),
                mCurrentSketch.getId());
        shownPromptGenError = "";
        shownPromptGenState = "";
        Toast.makeText(this, "Generating...", Toast.LENGTH_SHORT).show();
        updatePromptGenButtons();
    }

    private Bitmap currentReference() {
        return bmRef != null ? bmRef : mCurrentSketch.getImgReference();
    }

    private String currentPrompt() {
        if (promptTextView != null) {
            CharSequence text = promptTextView.getText();
            if (text != null && !text.toString().trim().isEmpty()) {
                return text.toString();
            }
        }
        String prompt = mCurrentSketch.getPrompt();
        return prompt == null ? "" : prompt;
    }

    private static Bitmap scaleForPrompt(Bitmap bitmap) {
        int maxSide = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if (maxSide <= 1280) {
            return bitmap;
        }
        double scale = maxSide / 1280d;
        return Bitmap.createScaledBitmap(bitmap,
                (int) Math.round(bitmap.getWidth() / scale),
                (int) Math.round(bitmap.getHeight() / scale), true);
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

    ActivityResultLauncher<Intent> sdViewerActivityResultLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_CANCELED) {
                    if (startIntentSketchId == -3) {
                        gotoMainActivity();
                    } else {
                        Intent i = result.getData();
                        if (i != null && i.getIntExtra("sketchId", -1) != startIntentSketchId) {
                            clearPath();
                            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            finish();
                            startActivity(i);
                        }
                    }
                } else if (result.getResultCode() == Activity.RESULT_OK) {
                    Intent i = result.getData();
                    if (i != null) {
                        int sketchId = i.getIntExtra("sketchId", -1);
                        if (sketchId == -2) {
                            clearPath();
                            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            finish();
                            startActivity(i);
                        } else {
                            gotoMainActivity();
                        }
                    } else {
                        gotoMainActivity();
                    }
                }
            });

    public void gotoViewSdImageActivity(int sketchID, String cnMode, int numGen, String paramOverrides) {
        ViewSdImageActivity.mBitmap = null;
        ViewSdImageActivity.inpaintBitmap = null;
        ViewSdImageActivity.isCallingAPI = false;
        Intent intent = new Intent(DrawingActivity.this, ViewSdImageActivity.class);
        intent.putExtra("sketchId", sketchID);
        intent.putExtra("cnMode", cnMode);
        intent.putExtra("numGen", numGen);
        if (paramOverrides != null) {
            intent.putExtra("paramOverrides", paramOverrides);
        }
        sdViewerActivityResultLauncher.launch(intent);
    }

    public void saveSketch() {
        mCurrentSketch = mDrawingView.prepareBitmap(mCurrentSketch, bmRef);
        if (mCurrentSketch.getId() < 0) {
            long rowId = db.insertSketch(mCurrentSketch);
            int sketchID = db.getId4rowid(rowId);
            mCurrentSketch.setId(sketchID);
        } else {
            db.updateSketch(mCurrentSketch);
        }
    }

    @Override
    public void onColorSelected(int dialogId, int color) {
        if (dialogId == 0) {
            mCurrentColor = color;
            mDrawingView.setPaintColor(mCurrentColor);
            circleView.setColor(mCurrentColor);
            colorButton.setCardBackgroundColor(mCurrentColor);
        } else {
            throw new IllegalStateException("Unexpected value: " + dialogId);
        }
    }

    @Override
    public void onDialogDismissed(int dialogId) {}

    @Override
    public void onEyedropperResult(int color) {
        isEyedropperActive = false;
        mDrawingView.setEyedropper(false);
        mCurrentColor = color;
        mDrawingView.setPaintColor(mCurrentColor);
        circleView.setColor(mCurrentColor);
        colorButton.setCardBackgroundColor(mCurrentColor);
        updateToolStates();
    }

    private void pickImage() {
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
                    bmRef = Utils.getBitmapFromPath(filePath);
                    updateReferencePreview();
                }
            });

    @Override
    public void onSdApiFailure(String requestType, String errMessage) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Call Stable Diffusion API failed")
                .setMessage(errMessage)
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    @Override
    public void onSdApiResponse(String requestType, String responseBody) {
        if ("getComfyuiMode".equals(requestType)) {
            try {
                Sketch.comfyuiModes = new JSONArray(responseBody);
            } catch (JSONException ignored) {}
        } else if ("getLoras".equals(requestType)) {
            try {
                Sketch.loraList = new JSONArray(responseBody);
            } catch (JSONException ignored) {}
        }
    }
}
