package com.jsoft.diffusionpaint.dto;

import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class SdParam {
    public String type; //txt2img, img2img, inpaint
    public String prompt = "";
    public String negPrompt = "";
    public String baseImage; //legacy fallback for old mode.config.json / saved overrides
    public double denoise;
    public int steps;
    @SerializedName(value = "cfg", alternate = {"cfgScale"})
    public double cfg;
    public int inpaintPartial = 0;
    public int sdSize = 1024;
    public int maskBlur = 0;

    public static final String SD_MODE_TYPE_TXT2IMG = "txt2img";
    public static final String SD_MODE_TYPE_IMG2IMG = "img2img";
    public static final String SD_MODE_TYPE_INPAINT = "inpaint";
    public static final String SD_INPUT_IMAGE_BACKGROUND = "background";
    public static final String SD_INPUT_IMAGE_SKETCH = "sketch";
    public static final int INPAINT_FULL = 0;
    public static final int INPAINT_PARTIAL = 1;

    public static List<String> getModelKeyList() {
        return new ArrayList<>(modeKeyList);
    }

    public static final List<String> modeKeyList = new ArrayList<>(Arrays.asList(
            "\"steps\":8",
            "\"cfg\":1.0",
            "\"denoise\":0.75",
            "\"sdSize\":1024",
            "\"sdSize\":1536",
            "\"maskBlur\":10",
            "\"maskBlur\":20",
            "\"prompt\":\"\"",
            "\"negPrompt\":\"\""
    ));


}
