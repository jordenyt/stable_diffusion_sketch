package com.jsoft.diffusionpaint;

import static java.lang.Math.max;
import static java.lang.Math.round;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jsoft.diffusionpaint.component.TouchImageView;
import com.jsoft.diffusionpaint.dto.ApiResult;
import com.jsoft.diffusionpaint.dto.SdParam;
import com.jsoft.diffusionpaint.dto.Sketch;
import com.jsoft.diffusionpaint.helper.PaintDb;
import com.jsoft.diffusionpaint.helper.SdApiHelper;
import com.jsoft.diffusionpaint.helper.SdApiResponseListener;
import com.jsoft.diffusionpaint.helper.Utils;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

public class ViewSdImageActivity extends AppCompatActivity implements SdApiResponseListener {

    public static final String CHANNEL_ID = "foreground_service_channel";
    private static Sketch mCurrentSketch;
    private TouchImageView sdImage;
    private View spinnerBg;
    private View topBar;
    private View bottomBar;
    private MaterialButton regenButton;
    private MaterialButton saveButton;
    private MaterialButton editButton;
    private ImageButton prevButton;
    private ImageButton nextButton;
    private ImageButton backButton;
    private ImageButton infoButton;
    private TextView txtCount;
    private TextView txtSdStatus;
    private boolean chromeVisible = true;

    public static Bitmap mBitmap = null;
    public static Bitmap inpaintBitmap = null;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("yyMMddHHmmss", Locale.getDefault());
    private static SharedPreferences sharedPreferences;
    @SuppressLint("StaticFieldLeak")
    private static SdApiHelper sdApiHelper;
    public static boolean isCallingDFL = false;
    public static String savedImageName = null;
    public static boolean isCallingAPI = false;
    private static List<ApiResult> apiResultList;
    private static int currentResult;
    public static Map<String, String> sdModelList = null;
    private static Handler handler;
    public static int remainGen = 0;
    private boolean isPaused = false;
    private ViewSdImageService mService;
    private boolean mBound = false;
    public static boolean isInterrupted = false;
    public static String rtResultType = null;
    public static List<Bitmap> rtBitmap = null;
    public static List<String> rtInfotext = null;
    public static String rtErrMsg = null;
    public static boolean rtQueued = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        boolean isFirstCall = (mBitmap == null && !isCallingAPI);
        sharedPreferences = getSharedPreferences("MyPrefs", Context.MODE_PRIVATE);
        Intent i = getIntent();
        int sketchId = i.getIntExtra("sketchId", -1);
        String cnMode = i.getStringExtra("cnMode");

        if (sdApiHelper == null) {
            sdApiHelper = new SdApiHelper(this, this);
        } else {
            sdApiHelper.setActivity(this);
            sdApiHelper.setListener(this);
        }
        PaintDb db = new PaintDb(this);

        if (isFirstCall) {
            MainActivity.isViewingSDImage = true;
            rtResultType = null;
            rtBitmap = null;
            rtInfotext = null;
            rtErrMsg = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        "Foreground Service Channel",
                        NotificationManager.IMPORTANCE_DEFAULT);
                channel.setDescription("Channel for foreground service notifications");

                NotificationManager notificationManager = getSystemService(NotificationManager.class);
                notificationManager.createNotificationChannel(channel);
            }
            apiResultList = null;
            currentResult = 0;
            remainGen = i.getIntExtra("numGen", 1);
            if (sketchId >= 0) {
                Sketch dbSketch = db.getSketch(sketchId);
                if (dbSketch != null) {
                    mCurrentSketch = dbSketch;
                    mCurrentSketch.setCnMode(cnMode);
                    mCurrentSketch.setParamOverrides(i.getStringExtra("paramOverrides"));
                    mBitmap = mCurrentSketch.getImgPreview();
                }
            } else if (sketchId == -3) {
                mCurrentSketch = new Sketch();
                mCurrentSketch.setPrompt(i.getStringExtra("prompt"));
                mCurrentSketch.setNegPrompt(i.getStringExtra("negPrompt"));
                mCurrentSketch.setCnMode(i.getStringExtra("cnMode"));
                mCurrentSketch.setParamOverrides(i.getStringExtra("paramOverrides"));
                mCurrentSketch.setId(-3);
                String aspectRatio = sharedPreferences.getString("sdImageAspect", Sketch.ASPECT_RATIO_SQUARE);
                if (i.hasExtra("aspectRatio")) aspectRatio = i.getStringExtra("aspectRatio");
                switch (Objects.requireNonNull(aspectRatio)) {
                    case Sketch.ASPECT_RATIO_PORTRAIT:
                        mCurrentSketch.setImgBackground(Bitmap.createBitmap(30, 40, Bitmap.Config.ARGB_8888));
                        break;
                    case Sketch.ASPECT_RATIO_LANDSCAPE:
                        mCurrentSketch.setImgBackground(Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888));
                        break;
                    case Sketch.ASPECT_RATIO_WIDE:
                        mCurrentSketch.setImgBackground(Bitmap.createBitmap(80, 45, Bitmap.Config.ARGB_8888));
                        break;
                    case Sketch.ASPECT_RATIO_TALL:
                        mCurrentSketch.setImgBackground(Bitmap.createBitmap(45, 80, Bitmap.Config.ARGB_8888));
                        break;
                    default:
                        mCurrentSketch.setImgBackground(Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888));
                        break;
                }
            }
            if (mCurrentSketch == null) {
                mCurrentSketch = new Sketch();
            }
        }

        initUI(cnMode);
        applyImmersiveMode();

        if (isFirstCall) {
            apiResultList = new ArrayList<>();
            currentResult = 0;
            savedImageName = null;
            if (cnMode != null && cnMode.equals(Sketch.CN_MODE_ORIGIN)) {
                if (mCurrentSketch.getImgReference() != null) {
                    mBitmap = mCurrentSketch.getImgBgRef(10);
                } else {
                    mBitmap = mCurrentSketch.getImgBackground();
                }
                sdImage.setImageBitmap(mBitmap);
                addResult("original", null);
                remainGen = 0;
            } else {
                SdParam param = sdApiHelper.getSdCnParm(mCurrentSketch.getCnMode(), mCurrentSketch.getParamOverrides());
                if (param.type.equals(SdParam.SD_MODE_TYPE_INPAINT) && param.inpaintPartial == 1) {
                    mBitmap = partialInpaintPreview(mCurrentSketch);
                }
                getSdModel();
            }
        }
        updateScreen();
    }

    private void applyImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.systemBars());
    }

    private void applyCutoutInsets() {
        final int basePadH = Math.round(12 * getResources().getDisplayMetrics().density);
        final int basePadTop = Math.round(12 * getResources().getDisplayMetrics().density);
        final int baseBottomMargin = Math.round(20 * getResources().getDisplayMetrics().density);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.viewer_root), (v, windowInsets) -> {
            Insets cutout = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout());
            topBar.setPadding(
                    basePadH + cutout.left,
                    basePadTop + cutout.top,
                    basePadH + cutout.right,
                    0);
            if (bottomBar.getLayoutParams() instanceof androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) {
                androidx.constraintlayout.widget.ConstraintLayout.LayoutParams lp =
                        (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) bottomBar.getLayoutParams();
                lp.bottomMargin = baseBottomMargin + cutout.bottom;
                bottomBar.setLayoutParams(lp);
            }
            return windowInsets;
        });
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyImmersiveMode();
        }
    }

    private Bitmap partialInpaintPreview(Sketch mCurrentSketch) {
        SdParam param = sdApiHelper.getSdCnParm(mCurrentSketch.getCnMode(), mCurrentSketch.getParamOverrides());
        DisplayMetrics displayMetrics = new DisplayMetrics();
        this.getWindowManager()
                .getDefaultDisplay()
                .getMetrics(displayMetrics);
        int screenWidth = displayMetrics.widthPixels;
        Bitmap bmEdit = Bitmap.createBitmap(mCurrentSketch.getImgBackground().getWidth(), mCurrentSketch.getImgBackground().getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvasEdit = new Canvas(bmEdit);
        canvasEdit.drawBitmap(mCurrentSketch.getImgPreview(), null, new RectF(0, 0, bmEdit.getWidth(), bmEdit.getHeight()), null);
        Paint paint = new Paint();
        paint.setColor(Color.RED);
        paint.setAlpha(128);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth((float) (15d * (double) mCurrentSketch.getImgBackground().getWidth() / (double) screenWidth));
        canvasEdit.drawRect(mCurrentSketch.getRectInpaint(param.sdSize), paint);
        return bmEdit;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void initUI(String cnMode) {
        handler = new Handler();
        setContentView(R.layout.activity_view_sd_image);
        sdImage = findViewById(R.id.sd_image);
        topBar = findViewById(R.id.viewer_top_bar);
        bottomBar = findViewById(R.id.viewer_bottom_bar);
        txtCount = findViewById(R.id.txtCount);
        spinnerBg = findViewById(R.id.spinner_bg);
        regenButton = findViewById(R.id.btn_regenerate);
        saveButton = findViewById(R.id.btn_save);
        backButton = findViewById(R.id.btn_back);
        infoButton = findViewById(R.id.btn_info);
        prevButton = findViewById(R.id.btn_prev);
        nextButton = findViewById(R.id.btn_next);
        editButton = findViewById(R.id.btn_paint_again);
        txtSdStatus = findViewById(R.id.txtSdStatus);

        applyCutoutInsets();

        if (mBitmap != null) {
            sdImage.setImageBitmap(mBitmap);
        }
        sdImage.setActivity(this);
        updateCountLabel();

        regenButton.setOnClickListener(view -> {
            if (!Sketch.CN_MODE_ORIGIN.equals(cnMode)) callSD4Img();
        });

        spinnerBg.setOnTouchListener((v, event) -> true);
        findViewById(R.id.btn_cancel_gen).setOnClickListener(v -> goBack());

        backButton.setOnClickListener(view -> this.goBack());
        infoButton.setOnClickListener(view -> showInfoDialog());

        saveButton.setOnClickListener(view -> {
            if (savedImageName != null) {
                Toast.makeText(this, "Already saved.", Toast.LENGTH_SHORT).show();
                return;
            }
            showSpinner();
            CompletableFuture.supplyAsync(() -> {
                saveImage();
                return "";
            }).thenRun(() -> runOnUiThread(() -> {
                Toast.makeText(this, "Image saved successfully", Toast.LENGTH_SHORT).show();
                hideSpinner();
            }));
        });

        editButton.setOnClickListener(view -> {
            showSpinner();
            CompletableFuture.supplyAsync(() -> {
                saveImage();
                return "";
            }).thenRun(() -> runOnUiThread(() -> {
                Toast.makeText(this, "Image saved successfully", Toast.LENGTH_SHORT).show();
                File picturesDirectory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
                File sdSketchFolder = new File(picturesDirectory, sharedPreferences.getString("picFolder", "sdSketch"));
                File file = new File(sdSketchFolder, savedImageName);
                Intent intent = new Intent(ViewSdImageActivity.this, DrawingActivity.class);
                intent.putExtra("sketchId", -2);
                intent.putExtra("bitmapPath", file.getAbsolutePath());
                intent.putExtra("prompt", mCurrentSketch.getPrompt());
                intent.putExtra("negPrompt", mCurrentSketch.getNegPrompt());
                if (mCurrentSketch.getId() >= 0) {
                    intent.putExtra("parentId", mCurrentSketch.getId());
                }
                setResult(Activity.RESULT_OK, intent);
                clearStaticVar();
                MainActivity.isViewingSDImage = false;
                finish();
            }));
        });

        prevButton.setOnClickListener(view -> changeResult(-1));
        nextButton.setOnClickListener(view -> changeResult(1));

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() { goBack(); }
        });
    }

    public void toggleChrome() {
        if (spinnerBg.getVisibility() == View.VISIBLE) {
            return;
        }
        chromeVisible = !chromeVisible;
        int vis = chromeVisible ? View.VISIBLE : View.GONE;
        topBar.setVisibility(vis);
        bottomBar.setVisibility(vis);
    }

    private void showInfoDialog() {
        String prompt = mCurrentSketch != null && mCurrentSketch.getPrompt() != null ? mCurrentSketch.getPrompt() : "";
        String neg = mCurrentSketch != null && mCurrentSketch.getNegPrompt() != null ? mCurrentSketch.getNegPrompt() : "";
        String mode = mCurrentSketch != null && mCurrentSketch.getCnMode() != null ? mCurrentSketch.getCnMode() : "";

        StringBuilder msg = new StringBuilder();
        msg.append("Mode:\n").append(mode.isEmpty() ? "Unknown" : mode);
        msg.append("\n\nPrompt:\n").append(prompt.isEmpty() ? "(none)" : prompt);
        if (!neg.trim().isEmpty()) {
            msg.append("\n\nNegative prompt:\n").append(neg);
        }
        if (savedImageName != null) {
            msg.append("\n\nSaved file:\n").append(savedImageName);
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.info_title)
                .setMessage(msg.toString())
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    private void updateCountLabel() {
        if (apiResultList != null && !apiResultList.isEmpty()) {
            txtCount.setVisibility(View.VISIBLE);
            txtCount.setText((currentResult + 1) + " / " + apiResultList.size());
        } else {
            txtCount.setVisibility(View.GONE);
        }
    }

    private void updateSaveButtonState() {
        boolean hasResults = apiResultList != null && !apiResultList.isEmpty();
        if (!hasResults) {
            saveButton.setVisibility(View.GONE);
            return;
        }
        saveButton.setVisibility(View.VISIBLE);
        if (savedImageName != null) {
            saveButton.setText(R.string.saved);
            saveButton.setIconResource(R.drawable.ic_check);
            saveButton.setAlpha(0.75f);
        } else {
            saveButton.setText(R.string.save);
            saveButton.setIconResource(R.drawable.ic_save);
            saveButton.setAlpha(1.0f);
        }
    }

    private void updateNavButtons() {
        boolean multi = apiResultList != null && apiResultList.size() > 1;
        prevButton.setVisibility(multi ? View.VISIBLE : View.GONE);
        nextButton.setVisibility(multi ? View.VISIBLE : View.GONE);
        if (multi) {
            boolean canPrev = currentResult > 0;
            boolean canNext = currentResult < apiResultList.size() - 1;
            prevButton.setEnabled(canPrev);
            prevButton.setAlpha(canPrev ? 1.0f : 0.35f);
            nextButton.setEnabled(canNext);
            nextButton.setAlpha(canNext ? 1.0f : 0.35f);
        }
    }

    public void clearStaticVar() {
        isCallingAPI = false;
        isInterrupted = false;
        isCallingDFL = false;
        rtResultType = null;
        rtBitmap = null;
        rtInfotext = null;
        rtErrMsg = null;
    }

    public void changeResult(int change) {
        if (apiResultList == null || apiResultList.isEmpty()) return;
        int newPosition = currentResult + change;
        if (newPosition < 0) {
            newPosition = 0;
        } else if (newPosition > apiResultList.size() - 1) {
            newPosition = apiResultList.size() - 1;
        }
        if (newPosition != currentResult) {
            currentResult = newPosition;
            ApiResult r = apiResultList.get(currentResult);
            savedImageName = r.savedImageName;
            mBitmap = r.mBitmap;
            inpaintBitmap = r.inpaintBitmap;
            sdImage.resetView();
            sdImage.setImageBitmap(mBitmap);
            updateCountLabel();
            updateSaveButtonState();
            updateNavButtons();
        }
    }

    private void saveImage() {
        if (savedImageName == null) {
            savedImageName = "sdsketch_" + (mCurrentSketch.getId() >= 0 ? (mCurrentSketch.getId() + "_") : "") + dateFormat.format(new Date()) + ".jpg";
            String exif = mCurrentSketch.getExif();
            if (exif == null || exif.length() < 2) { exif = "{}"; }
            try {
                JSONObject jsonExif = new JSONObject(exif);
                Date date = new Date();
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss");
                if (!jsonExif.has("DateTimeOriginal")) jsonExif.put("DateTimeOriginal", sdf.format(date));
                if (!jsonExif.has("CreateDate")) jsonExif.put("CreateDate", sdf.format(date));
                if (!jsonExif.has("Make")) jsonExif.put("Make", "samsung");
                if (!jsonExif.has("Model")) jsonExif.put("Model", "SM-S916B");
                if (!jsonExif.has("Software")) jsonExif.put("Software", "S916BXXU5CWL5");
                if (!jsonExif.has("ExposureTime")) jsonExif.put("ExposureTime", "0.005");
                if (!jsonExif.has("FNumber")) jsonExif.put("FNumber", "1.8");
                if (!jsonExif.has("ISOSpeedRatings")) jsonExif.put("ISOSpeedRatings", "200");
                if (!jsonExif.has("FocalLength")) jsonExif.put("FocalLength", "5.4 mm");
                if (!jsonExif.has("FocalLengthIn35mmFilm")) jsonExif.put("FocalLengthIn35mmFilm", "23 mm");
                if (!jsonExif.has("MaxApertureValue")) jsonExif.put("MaxApertureValue", "1.8");
                if (!jsonExif.has("ExposureProgram")) jsonExif.put("ExposureProgram", "2");
                if (!jsonExif.has("ExposureBiasValue")) jsonExif.put("ExposureBiasValue", "0");
                if (!jsonExif.has("MeteringMode")) jsonExif.put("MeteringMode", "5");
                if (!jsonExif.has("WhiteBalance")) jsonExif.put("WhiteBalance", "0");
                if (!jsonExif.has("Flash")) jsonExif.put("Flash", "0");
                if (!jsonExif.has("SceneCaptureType")) jsonExif.put("SceneCaptureType", "0");
                exif = jsonExif.toString();
            } catch (JSONException ignored) {}
            Utils.saveBitmapToExternalStorage(this, mBitmap, sharedPreferences.getString("picFolder", "sdSketch"), savedImageName, exif);
            apiResultList.get(currentResult).savedImageName = savedImageName;
        }
    }

    public void goBack() {
        if (isCallingDFL) {
            String sdBaseUrl = sharedPreferences.getString("dflApiAddress", "");
            String runningJobId = (mBound && mService != null) ? mService.getJobId() : null;
            if (runningJobId != null && !runningJobId.isEmpty()) {
                sdApiHelper.cancelJob(sdBaseUrl, runningJobId);
            } else {
                sdApiHelper.sendRequest("interrupt", sdBaseUrl, "/comfyui_interrupt", null, "GET");
            }
            isInterrupted = true;
            restoreScreen();
        } else if (isCallingAPI) {
            // do Nothing
        } else {
            clearStaticVar();
            Intent intent = new Intent(ViewSdImageActivity.this, DrawingActivity.class);
            intent.putExtra("sketchId", mCurrentSketch.getId());
            MainActivity.isViewingSDImage = false;
            setResult(Activity.RESULT_CANCELED, intent);
            finish();
        }
    }

    private void restoreScreen() {
        runOnUiThread(() -> {
            if (isFinishing()) return;
            isCallingDFL = false;
            isCallingAPI = false;
            txtSdStatus.setText("Cancelled.");
            updateScreen();
        });
    }

    public void onJobInterrupted() {
        restoreScreen();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Intent intent = new Intent(this, ViewSdImageService.class);
        bindService(intent, connection, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        unbindService(connection);
    }

    @Override
    public void onPause() {
        isPaused = true;
        handler.removeCallbacksAndMessages(null);
        super.onPause();
    }

    @Override
    public void onResume() {
        isPaused = false;
        if (rtResultType != null && rtBitmap != null && !rtQueued) {
            rtQueued = true;
            runOnUiThread(() -> {
                processResultBitmap(rtResultType, rtBitmap, rtInfotext);
                clearStaticVar();
                rtQueued = false;
            });
        } else if (rtResultType != null && rtErrMsg != null) {
            onSdApiFailure(rtResultType, rtErrMsg);
            clearStaticVar();
        } else {
            updateScreen();
        }
        super.onResume();
    }

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName className, IBinder service) {
            ViewSdImageService.ViewSdImageBinder binder = (ViewSdImageService.ViewSdImageBinder) service;
            mService = binder.getService();
            mService.setActivity(ViewSdImageActivity.this);
            mBound = true;
        }

        @Override
        public void onBindingDied(ComponentName className) {
            mBound = false;
        }

        @Override
        public void onServiceDisconnected(ComponentName arg0) {
            mBound = false;
        }
    };

    private void getSdModel() {
        callSD4Img();
    }

    private void showSpinner() {
        txtSdStatus.setText("Working...");
        spinnerBg.setVisibility(View.VISIBLE);
        topBar.setVisibility(View.GONE);
        bottomBar.setVisibility(View.GONE);
    }

    private void hideSpinner() {
        spinnerBg.setVisibility(View.GONE);
        chromeVisible = true;
        topBar.setVisibility(View.VISIBLE);
        bottomBar.setVisibility(View.VISIBLE);

        boolean isOrigin = Sketch.CN_MODE_ORIGIN.equals(mCurrentSketch.getCnMode());
        regenButton.setVisibility(isOrigin ? View.GONE : View.VISIBLE);
        editButton.setVisibility(apiResultList != null && !apiResultList.isEmpty() ? View.VISIBLE : View.GONE);
        updateSaveButtonState();
        updateNavButtons();
        updateCountLabel();
    }

    @Override
    public void onSdApiFailure(String requestType, String errMessage) {
        updateScreen();
        handler.removeCallbacksAndMessages(null);
        if (!isFinishing()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Generation failed (" + requestType + ")")
                    .setMessage(errMessage)
                    .setPositiveButton(R.string.ok, null)
                    .show();
        }
    }

    public void updateStatus(String progress) {
        txtSdStatus.setText(progress);
    }

    public void callSD4Img() {
        clearStaticVar();
        if (mBound) {
            Intent intent = new Intent(this, ViewSdImageService.class);
            int batchSize = 1;
            try {
                if (remainGen > 0) {
                    batchSize = Math.min(remainGen, Integer.parseInt(sharedPreferences.getString("maxBatchSize", "1")));
                    intent.putExtra("numGen", remainGen);
                }
            } catch (Exception ignored) {}

            if (mCurrentSketch.getCnMode() != null && mCurrentSketch.getCnMode().startsWith(Sketch.CN_MODE_COMFYUI)) {
                JSONObject jsonObject = sdApiHelper.getComfyuiJSON(mCurrentSketch, batchSize);
                String sdBaseUrl = sharedPreferences.getString("dflApiAddress", "");
                mService.setObject(sdBaseUrl, jsonObject);
                intent.putExtra("requestType", "comfyui");
                startService(intent);
            }
        } else {
            new Handler().postDelayed(this::callSD4Img, 200);
        }
    }

    @Override
    public void onSdApiResponse(String requestType, String responseBody) {}

    public static void addResult(String requestType, String infoTexts) {
        ApiResult r = new ApiResult();
        r.requestType = requestType;
        r.mBitmap = mBitmap.copy(mBitmap.getConfig(), true);
        if (inpaintBitmap != null) {
            r.inpaintBitmap = inpaintBitmap.copy(inpaintBitmap.getConfig(), true);
        }
        if (infoTexts == null && apiResultList != null && !apiResultList.isEmpty()) {
            r.infoTexts = apiResultList.get(currentResult).infoTexts;
        } else {
            r.infoTexts = infoTexts;
        }
        apiResultList.add(r);
        currentResult = apiResultList.size() - 1;
    }

    public void updateScreen() {
        sdImage.resetView();
        sdImage.setImageBitmap(mBitmap);
        updateCountLabel();

        handler.removeCallbacksAndMessages(null);

        if (isCallingAPI || isCallingDFL) {
            showSpinner();
        } else {
            hideSpinner();
        }
    }

    public void processResultBitmap(String requestType, List<Bitmap> results, List<String> listInfotext) {
        for (int i = 0; i < results.size(); i++) {
            if (results.get(i) != null) {
                mBitmap = results.get(i);
                if (!"txt2img".equals(requestType)) {
                    updateMBitmap();
                }
                savedImageName = null;
                if (listInfotext != null) {
                    addResult(requestType, listInfotext.get(i));
                } else {
                    addResult(requestType, null);
                }

                if (remainGen > 0) {
                    remainGen--;
                }
            }
        }
        if (remainGen > 0 && !isInterrupted) {
            callSD4Img();
        } else {
            isInterrupted = false;
        }
        updateScreen();
    }

    public static void updateMBitmap() {
        SdParam param = sdApiHelper.getSdCnParm(mCurrentSketch.getCnMode(), mCurrentSketch.getParamOverrides());
        boolean isSketch = sdApiHelper.usesSketchInput(mCurrentSketch.getCnMode());
        int effectiveSdSize = param.sdSize > 0 ? param.sdSize : 1024;
        int maskBlur = max(0, param.maskBlur);

        if (param.inpaintPartial == SdParam.INPAINT_PARTIAL) {
            inpaintBitmap = mBitmap.copy(mBitmap.getConfig(), true);
            Bitmap bmEdit = Bitmap.createBitmap(mCurrentSketch.getImgBackground().getWidth(), mCurrentSketch.getImgBackground().getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvasEdit = new Canvas(bmEdit);
            canvasEdit.drawBitmap(mCurrentSketch.getImgBackground(), null, new RectF(0, 0, bmEdit.getWidth(), bmEdit.getHeight()), null);
            canvasEdit.drawBitmap(mBitmap, null, mCurrentSketch.getRectInpaint(effectiveSdSize), null);
            RectF partialRect = mCurrentSketch.getRectInpaint(effectiveSdSize);
            double ratio = (double) max(partialRect.width(), partialRect.height()) / effectiveSdSize;
            int boundary = (int) round(maskBlur * (isSketch ? 1 : 0) * ratio);
            mBitmap = mCurrentSketch.getImgBgMerge(bmEdit, boundary, (int) round((maskBlur + 10) * ratio));
        } else if (SdParam.SD_MODE_TYPE_INPAINT.equals(param.type)) {
            inpaintBitmap = mBitmap.copy(mBitmap.getConfig(), true);
            double ratio = (double) max(mCurrentSketch.getImgBackground().getWidth(), mCurrentSketch.getImgBackground().getHeight()) / effectiveSdSize;
            int boundary = (int) round(maskBlur * (isSketch ? 1 : 0) * ratio);
            mBitmap = mCurrentSketch.getImgBgMerge(inpaintBitmap, boundary, (int) round((maskBlur + 10) * ratio));
        }
    }
}
