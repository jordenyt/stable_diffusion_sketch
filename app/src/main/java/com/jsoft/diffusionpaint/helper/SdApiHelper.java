package com.jsoft.diffusionpaint.helper;

import static com.jsoft.diffusionpaint.dto.Sketch.CN_MODE_ORIGIN;

import static java.lang.Math.*;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.google.gson.Gson;
import com.jsoft.diffusionpaint.dto.SdParam;
import com.jsoft.diffusionpaint.dto.Sketch;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Iterator;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class SdApiHelper {
    private SharedPreferences sharedPreferences = null;
    private Activity activity;
    private SdApiResponseListener listener;
    private OkHttpClient client;
    private OkHttpClient longTimeoutClient;

    public SdApiHelper(Activity activity, SdApiResponseListener listener) {
        this.activity  = activity;
        this.listener = listener;
        sharedPreferences = activity.getSharedPreferences("MyPrefs", Context.MODE_PRIVATE);
        client = getClient(10, 120);
        // Captions and other blocking calls may have to wait for their turn in
        // the gateway queue, so they need a much longer read timeout.
        longTimeoutClient = getClient(10, 900);
    }

    public void setActivity(Activity activity) { this.activity  = activity;}
    public void setListener(SdApiResponseListener listener) { this.listener = listener;}

    public boolean isValid() {
        String sdAddress = sharedPreferences.getString("dflApiAddress", "");
        return Utils.isValidServerURL(sdAddress);
    }

    public void sendRequest(String requestType, String baseUrl, String url, JSONObject jsonObject, String httpMethod) {
        sendRequest(requestType, baseUrl, url, jsonObject, httpMethod, this.client);
    }

    /** A request that may block for a long time (caption, upscale, ...). */
    public void sendLongRequest(String requestType, String baseUrl, String url, JSONObject jsonObject, String httpMethod) {
        sendRequest(requestType, baseUrl, url, jsonObject, httpMethod, this.longTimeoutClient);
    }

    /** Cancel one job on the gateway. Only that job is stopped. */
    public void cancelJob(String baseUrl, String jobId) {
        if (baseUrl == null || jobId == null || jobId.isEmpty()) {
            return;
        }
        sendRequest("cancel", baseUrl, "/comfyui_cancel/" + jobId, null, "POST");
    }

    /** Build a url that addresses one job. */
    public static String withJobId(String url, String jobId) {
        if (jobId == null || jobId.isEmpty()) {
            return url;
        }
        return url + (url.contains("?") ? "&" : "?") + "job_id=" + jobId;
    }

    public static OkHttpClient getClient(long connectTimeout, long readTimeout) {
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(connectTimeout, TimeUnit.SECONDS)
                .readTimeout(readTimeout, TimeUnit.SECONDS)
                .build();
        return client;
    }

    public void sendRequest(String requestType, String baseUrl, String url, JSONObject jsonObject, String httpMethod, OkHttpClient client) {
        Request.Builder requestBuilder = new Request.Builder()
                .url(baseUrl + url);
        if ("GET".equals(httpMethod)) {
            requestBuilder.get();
        } else {
            MediaType JSON = MediaType.get("application/json; charset=utf-8");
            String body = (jsonObject == null) ? "{}" : jsonObject.toString();
            RequestBody requestBody = RequestBody.create(body, JSON);
            requestBuilder.post(requestBody);
        }
        Request request = requestBuilder.build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                e.printStackTrace();
                activity.runOnUiThread(() -> listener.onSdApiFailure(requestType, e.getMessage()));
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (ResponseBody responseBody = response.body()) {
                    if (!response.isSuccessful()) {
                        String errorBody = "";
                        try {
                            errorBody = (responseBody == null) ? "" : responseBody.string();
                        } catch (IOException ignored) {}
                        final String message = buildErrorMessage(response.code(), errorBody);
                        activity.runOnUiThread(() -> listener.onSdApiFailure(requestType, message));
                        return;
                    }

                    /*Headers responseHeaders = response.headers();
                    for (int i = 0, size = responseHeaders.size(); i < size; i++) {
                        Log.d("diffusionPaint", responseHeaders.name(i) + ": " + responseHeaders.value(i));
                    }*/

                    assert responseBody != null;
                    String responseString = responseBody.string();
                    activity.runOnUiThread(() -> listener.onSdApiResponse(requestType, responseString));

                } catch (IOException e) {
                    e.printStackTrace();
                    activity.runOnUiThread(() -> listener.onSdApiFailure(requestType, "IOException: " + e.getMessage()));
                }
            }
        });
    }

    /** Turn an error response into a readable message, keeping the server's detail. */
    private static String buildErrorMessage(int code, String errorBody) {
        String detail = null;
        if (errorBody != null && !errorBody.isEmpty()) {
            try {
                JSONObject json = new JSONObject(errorBody);
                if (json.has("detail")) {
                    detail = json.get("detail").toString();
                } else if (json.has("error")) {
                    detail = json.get("error").toString();
                }
            } catch (JSONException ignored) {
                detail = errorBody;
            }
        }
        if (detail == null || detail.isEmpty()) {
            return "Response Code: " + code;
        }
        return "Response Code: " + code + " - " + detail;
    }

    public static JSONObject parseOverrides(String overridesJson) {
        if (overridesJson == null || overridesJson.trim().isEmpty()) {
            return new JSONObject();
        }
        try {
            return new JSONObject(overridesJson);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    public JSONObject getComfyuiJSON(Sketch mCurrentSketch, int batchSize){
        JSONObject jsonObject = new JSONObject();
        String cnMode = mCurrentSketch.getCnMode();
        String paramOverrides = mCurrentSketch.getParamOverrides();
        JSONObject runtimeOverrides = parseOverrides(paramOverrides);
        SdParam sdParam = getSdCnParm(cnMode, paramOverrides);
        JSONObject fields = getComfyuiFields(cnMode);

        boolean usesSketchField = fieldsUsePlaceholder(fields, "$sketch");
        boolean legacySketchBase = !usesSketchField && SdParam.SD_INPUT_IMAGE_SKETCH.equals(sdParam.baseImage);
        boolean isSketchInput = usesSketchField || legacySketchBase;

        Bitmap backgroundImage = mCurrentSketch.getImgBackground();
        Bitmap sketchImage = null;
        if (isSketchInput && backgroundImage != null && mCurrentSketch.getImgPreview() != null) {
            sketchImage = Bitmap.createScaledBitmap(mCurrentSketch.getImgPreview(), backgroundImage.getWidth(), backgroundImage.getHeight(), true);
        }

        Bitmap maskImage = null;
        int effectiveSdSize = sdParam.sdSize > 0 ? sdParam.sdSize : 1024;
        int size = effectiveSdSize;
        if (SdParam.SD_MODE_TYPE_INPAINT.equals(sdParam.type) && backgroundImage != null) {
            if (sdParam.inpaintPartial == SdParam.INPAINT_PARTIAL) {
                RectF inpaintArea = mCurrentSketch.getRectInpaint(effectiveSdSize);
                backgroundImage = Utils.extractBitmap(backgroundImage, inpaintArea);
                if (sketchImage != null) {
                    sketchImage = Utils.extractBitmap(sketchImage, inpaintArea);
                }
                double ratio = max(inpaintArea.width(), inpaintArea.height()) / effectiveSdSize;
                int boundary = (int) round(sdParam.maskBlur * (isSketchInput ? 1 : 0) * ratio);
                mCurrentSketch.setImgInpaintMask(Sketch.getInpaintMaskFromPaint(mCurrentSketch, boundary, false));
                maskImage = Utils.extractBitmap(mCurrentSketch.getImgInpaintMask(), inpaintArea);
                size = min(effectiveSdSize, (int)max(inpaintArea.width(), inpaintArea.height()));
            } else {
                double ratio = (double)max(backgroundImage.getWidth(), backgroundImage.getHeight()) / effectiveSdSize;
                int boundary = (int) round(sdParam.maskBlur * (isSketchInput ? 1 : 0) * ratio);
                maskImage = Sketch.getInpaintMaskFromPaint(mCurrentSketch, boundary, false);
                mCurrentSketch.setImgInpaintMask(maskImage);
            }
        }

        long width = 1024;
        long height = 1024;
        if (backgroundImage != null) {
            if (backgroundImage.getHeight() > backgroundImage.getWidth()) {
                width = Utils.getShortSize(backgroundImage, effectiveSdSize);
            } else {
                width = effectiveSdSize;
            }
            if (backgroundImage.getHeight() < backgroundImage.getWidth()) {
                height = Utils.getShortSize(backgroundImage, effectiveSdSize);
            } else {
                height = effectiveSdSize;
            }
        }

        String prompt = getPrompt(sdParam, mCurrentSketch.getPrompt() == null ? "" : mCurrentSketch.getPrompt().trim());
        String negPrompt = getNegPrompt(sdParam, mCurrentSketch.getNegPrompt() == null ? "" : mCurrentSketch.getNegPrompt().trim());
        JSONObject modeJSON = parseOverrides(getSdParmJSON(cnMode));

        for (Iterator<String> it = fields.keys(); it.hasNext(); ) {
            String key = it.next();
            try {
                Object rawValue = fields.get(key);
                if (rawValue instanceof String && ((String) rawValue).startsWith("$")) {
                    String value = (String) rawValue;
                    if ("$positive".equals(value)) {
                        jsonObject.put(key, prompt);
                    } else if ("$negative".equals(value)) {
                        jsonObject.put(key, negPrompt);
                    } else if ("$size".equals(value)) {
                        jsonObject.put(key, size);
                    } else if ("$batchSize".equals(value)) {
                        jsonObject.put(key, batchSize);
                    } else if ("$width".equals(value)) {
                        jsonObject.put(key, width);
                    } else if ("$height".equals(value)) {
                        jsonObject.put(key, height);
                    } else if ("$background".equals(value)) {
                        jsonObject.put(key, Utils.jpg2Base64String(legacySketchBase && sketchImage != null ? sketchImage : backgroundImage));
                    } else if ("$sketch".equals(value)) {
                        jsonObject.put(key, Utils.jpg2Base64String(sketchImage != null ? sketchImage : backgroundImage));
                    } else if ("$mask".equals(value)) {
                        if (maskImage == null && backgroundImage != null) {
                            double ratio = (double) max(backgroundImage.getWidth(), backgroundImage.getHeight()) / effectiveSdSize;
                            int boundary = (int) round(sdParam.maskBlur * (isSketchInput ? 1 : 0) * ratio);
                            maskImage = Sketch.getInpaintMaskFromPaint(mCurrentSketch, boundary, false);
                            mCurrentSketch.setImgInpaintMask(maskImage);
                        }
                        if (maskImage != null) {
                            jsonObject.put(key, Utils.jpg2Base64String(maskImage));
                        }
                    } else if ("$reference".equals(value)) {
                        jsonObject.put(key, Utils.jpg2Base64String(mCurrentSketch.getImgReference()));
                    } else if ("$paint".equals(value)) {
                        jsonObject.put(key, Utils.jpg2Base64String(mCurrentSketch.getImgPaint()));
                    } else {
                        String paramName = value.substring(1);
                        if (runtimeOverrides.has(key)) {
                            jsonObject.put(key, runtimeOverrides.get(key));
                        } else if (runtimeOverrides.has(paramName)) {
                            jsonObject.put(key, runtimeOverrides.get(paramName));
                        } else if (modeJSON.has(paramName)) {
                            jsonObject.put(key, modeJSON.get(paramName));
                        } else if ("cfg".equals(paramName) && modeJSON.has("cfgScale")) {
                            jsonObject.put(key, modeJSON.get("cfgScale"));
                        } else if ("maskBlur".equals(paramName)) {
                            jsonObject.put(key, sdParam.maskBlur);
                        }
                    }
                } else if (runtimeOverrides.has(key)) {
                    jsonObject.put(key, runtimeOverrides.get(key));
                } else if (modeJSON.has(key)) {
                    jsonObject.put(key, modeJSON.get(key));
                } else {
                    jsonObject.put(key, rawValue);
                }
            } catch (JSONException ignored) {}
        }

        return jsonObject;
    }

    public static boolean fieldsUsePlaceholder(JSONObject fields, String placeholder) {
        if (fields == null || placeholder == null) {
            return false;
        }
        for (Iterator<String> it = fields.keys(); it.hasNext(); ) {
            String key = it.next();
            if (placeholder.equals(fields.opt(key))) {
                return true;
            }
        }
        return false;
    }

    public boolean usesSketchInput(String cnMode) {
        if (fieldsUsePlaceholder(getComfyuiFields(cnMode), "$sketch")) {
            return true;
        }
        SdParam sdParam = getSdCnParm(cnMode);
        return SdParam.SD_INPUT_IMAGE_SKETCH.equals(sdParam.baseImage);
    }

    private static int parsePartialFlag(Object val, int fallback) {
        if (val instanceof Boolean) {
            return ((Boolean) val) ? SdParam.INPAINT_PARTIAL : SdParam.INPAINT_FULL;
        }
        if (val instanceof Number) {
            return ((Number) val).intValue() != 0 ? SdParam.INPAINT_PARTIAL : SdParam.INPAINT_FULL;
        }
        return fallback;
    }

    private String getComfyuiModeName(String cnMode) {
        return cnMode.substring(Sketch.CN_MODE_COMFYUI.length());
    }

    private JSONObject getComfyuiModeConfig(String cnMode) {
        if (cnMode == null || !cnMode.startsWith(Sketch.CN_MODE_COMFYUI) || Sketch.comfyuiModes == null) {
            return null;
        }
        String modeName = getComfyuiModeName(cnMode);
        for (int i = 0; i < Sketch.comfyuiModes.length(); i++) {
            try {
                JSONObject cfMode = Sketch.comfyuiModes.getJSONObject(i);
                if (modeName.equals(cfMode.optString("name"))) {
                    return cfMode;
                }
            } catch (JSONException ignored) {}
        }
        return null;
    }

    private String getComfyuiDefault(String cnMode) {
        JSONObject cfMode = getComfyuiModeConfig(cnMode);
        if (cfMode != null) {
            JSONObject def = cfMode.optJSONObject("default");
            return def != null ? def.toString() : "{}";
        }
        return Sketch.defaultJSON.get(CN_MODE_ORIGIN);
    }

    private JSONObject getComfyuiFields(String cnMode) {
        JSONObject cfMode = getComfyuiModeConfig(cnMode);
        if (cfMode != null) {
            JSONObject fields = cfMode.optJSONObject("fields");
            if (fields != null) {
                return fields;
            }
        }
        return new JSONObject();
    }

    public String getSdParmJSON(String cnMode) {
        return cnMode.startsWith(Sketch.CN_MODE_COMFYUI) ? sharedPreferences.getString("modeComyui" + getComfyuiModeName(cnMode), getComfyuiDefault(cnMode)) :
                Sketch.defaultJSON.get(cnMode) != null ? Sketch.defaultJSON.get(cnMode) : Sketch.defaultJSON.get(CN_MODE_ORIGIN);
    }

    public JSONObject getModeConfig(String cnMode) {
        return getComfyuiModeConfig(cnMode);
    }

    public JSONObject getModeDefaultJSON(String cnMode) {
        return parseOverrides(getSdParmJSON(cnMode));
    }

    public JSONObject getEffectiveModeJSON(String cnMode, String paramOverridesJson) {
        JSONObject merged = parseOverrides(getSdParmJSON(cnMode));
        JSONObject overrides = parseOverrides(paramOverridesJson);
        for (Iterator<String> it = overrides.keys(); it.hasNext(); ) {
            String key = it.next();
            try {
                merged.put(key, overrides.get(key));
            } catch (JSONException ignored) {}
        }
        return merged;
    }

    public SdParam getSdCnParm(String cnMode) {
        return getSdCnParm(cnMode, null);
    }

    public SdParam getSdCnParm(String cnMode, String paramOverridesJson) {
        Gson gson = new Gson();
        JSONObject effectiveJSON = getEffectiveModeJSON(cnMode, paramOverridesJson);
        String jsonMode = effectiveJSON.toString();
        SdParam param = gson.fromJson(jsonMode, SdParam.class);
        if (param == null) {
            param = new SdParam();
        }
        if (cnMode != null && cnMode.startsWith(Sketch.CN_MODE_COMFYUI)) {
            JSONObject cfMode = getComfyuiModeConfig(cnMode);
            if (!effectiveJSON.has("type") && cfMode != null) {
                String topType = cfMode.optString("type", "");
                if (!topType.isEmpty()) {
                    param.type = topType;
                }
            }
            if (effectiveJSON.has("inpaintPartial")) {
                param.inpaintPartial = parsePartialFlag(effectiveJSON.opt("inpaintPartial"), param.inpaintPartial);
            } else if (cfMode != null && cfMode.has("inpaintPartial")) {
                param.inpaintPartial = parsePartialFlag(cfMode.opt("inpaintPartial"), param.inpaintPartial);
            } else {
                param.inpaintPartial = SdParam.SD_MODE_TYPE_INPAINT.equals(param.type) ? SdParam.INPAINT_PARTIAL : SdParam.INPAINT_FULL;
            }
        }
        if (param.type == null || param.type.isEmpty()) {
            param.type = SdParam.SD_MODE_TYPE_IMG2IMG;
        }
        if (param.sdSize <= 0) {
            param.sdSize = 1024;
        }
        if (param.maskBlur < 0) {
            param.maskBlur = 0;
        }
        if (param.prompt == null) {
            param.prompt = "";
        }
        if (param.negPrompt == null) {
            param.negPrompt = "";
        }
        return param;
    }

    private String getPrompt(SdParam param, String prompt) {
        String promptPrefix = sharedPreferences.getString("promptPrefix", "");
        String promptPostfix = sharedPreferences.getString("promptPostfix", "");
        return (promptPrefix.length() > 0 ? promptPrefix + ", " : "") +
                (prompt.length() > 0 ? prompt + ", " : "") +
                (param.prompt.length() > 0 ? param.prompt + ", " : "") +
                (promptPostfix.length() > 0 ? promptPostfix : "");
    }

    private String getNegPrompt(SdParam param, String negPrompt) {
        String promptNeg = sharedPreferences.getString("negativePrompt", "");
        return (negPrompt.length() > 0 ? negPrompt + ", " : "") +
                (param.negPrompt.length() > 0 ? param.negPrompt + ", " : "") +
                (promptNeg.length() > 0 ? promptNeg : "");
    }



}
