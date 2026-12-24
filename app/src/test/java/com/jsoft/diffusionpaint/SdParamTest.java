package com.jsoft.diffusionpaint;

import com.google.gson.Gson;
import com.jsoft.diffusionpaint.dto.SdParam;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class SdParamTest {
    private final Gson gson = new Gson();

    @Test
    public void defaults_areSafeForEmptyObject() {
        SdParam param = gson.fromJson("{}", SdParam.class);
        assertEquals(1024, param.sdSize);
        assertEquals(0, param.maskBlur);
        assertEquals(0, param.inpaintPartial);
        assertEquals("", param.prompt);
        assertEquals("", param.negPrompt);
        assertNull(param.type);
        assertNull(param.baseImage);
    }

    @Test
    public void cfg_parsesNewAndLegacyKeys() {
        SdParam modern = gson.fromJson("{\"cfg\": 1.5, \"steps\": 9, \"denoise\": 0.8}", SdParam.class);
        assertEquals(1.5, modern.cfg, 1e-6);
        assertEquals(9, modern.steps);
        assertEquals(0.8, modern.denoise, 1e-6);

        SdParam legacy = gson.fromJson("{\"cfgScale\": 7.0, \"baseImage\": \"sketch\"}", SdParam.class);
        assertEquals(7.0, legacy.cfg, 1e-6);
        assertEquals(SdParam.SD_INPUT_IMAGE_SKETCH, legacy.baseImage);
    }
}
