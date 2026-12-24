package com.jsoft.diffusionpaint;

import com.jsoft.diffusionpaint.helper.ParamOverrideHelper;
import com.jsoft.diffusionpaint.helper.ParamOverrideHelper.ParamKind;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ParamOverrideHelperTest {

    @Test
    public void classifyKind_detectsExpectedKinds() {
        assertEquals(ParamKind.LORA, ParamOverrideHelper.classifyKind("lora", "zImage\\a.safetensors"));
        assertEquals(ParamKind.LORA, ParamOverrideHelper.classifyKind("character_lora_high", "WAN22\\a.safetensors"));
        assertEquals(ParamKind.SLIDER, ParamOverrideHelper.classifyKind("denoise", 0.8));
        assertEquals(ParamKind.SLIDER, ParamOverrideHelper.classifyKind("loraStr", 0.0));
        assertEquals(ParamKind.SLIDER, ParamOverrideHelper.classifyKind("character_lora_high_str", 1.0));
        assertEquals(ParamKind.SLIDER, ParamOverrideHelper.classifyKind("feathering", 0.1));
        assertEquals(ParamKind.SIZE, ParamOverrideHelper.classifyKind("sdSize", 1024));
        assertEquals(ParamKind.INT, ParamOverrideHelper.classifyKind("steps", 9));
        assertEquals(ParamKind.INT, ParamOverrideHelper.classifyKind("length", 161));
        assertEquals(ParamKind.FLOAT, ParamOverrideHelper.classifyKind("cfg", 1.5));
        assertEquals(ParamKind.BOOLEAN, ParamOverrideHelper.classifyKind("rewrite_prompt", true));
        assertEquals(ParamKind.STRING, ParamOverrideHelper.classifyKind("mask_object", "person"));
    }

    @Test
    public void findPairedStrengthKey_matchesConventions() {
        Set<String> keys1 = new HashSet<>(Arrays.asList("lora", "loraStr", "steps"));
        assertEquals("loraStr", ParamOverrideHelper.findPairedStrengthKey("lora", keys1));

        Set<String> keys2 = new HashSet<>(Arrays.asList("character_lora_high", "character_lora_high_str"));
        assertEquals("character_lora_high_str",
                ParamOverrideHelper.findPairedStrengthKey("character_lora_high", keys2));

        assertNull(ParamOverrideHelper.findPairedStrengthKey("loraStr", keys1));
        assertNull(ParamOverrideHelper.findPairedStrengthKey("unet", keys1));
    }

    @Test
    public void parseTypedValue_returnsNativeTypesOrNull() {
        assertEquals(12, ParamOverrideHelper.parseTypedValue(ParamKind.INT, " 12 "));
        assertEquals(1536, ParamOverrideHelper.parseTypedValue(ParamKind.SIZE, "1536"));
        assertEquals(0.65, (Double) ParamOverrideHelper.parseTypedValue(ParamKind.SLIDER, "0.65"), 1e-6);
        assertEquals(1.5, (Double) ParamOverrideHelper.parseTypedValue(ParamKind.FLOAT, "1.5"), 1e-6);
        assertEquals(Boolean.TRUE, ParamOverrideHelper.parseTypedValue(ParamKind.BOOLEAN, "true"));
        assertEquals("person", ParamOverrideHelper.parseTypedValue(ParamKind.STRING, " person "));
        assertNull(ParamOverrideHelper.parseTypedValue(ParamKind.INT, "abc"));
        assertNull(ParamOverrideHelper.parseTypedValue(ParamKind.FLOAT, ""));
    }

    @Test
    public void isSystemPlaceholder_filtersAutomaticFields() {
        assertTrue(ParamOverrideHelper.isSystemPlaceholder("$positive"));
        assertTrue(ParamOverrideHelper.isSystemPlaceholder("$background"));
        assertTrue(ParamOverrideHelper.isSystemPlaceholder("$sketch"));
        assertTrue(ParamOverrideHelper.isSystemPlaceholder("$batchSize"));
        assertFalse(ParamOverrideHelper.isSystemPlaceholder("$denoise"));
        assertFalse(ParamOverrideHelper.isSystemPlaceholder("fixed_value"));
    }

    @Test
    public void formatChipLabel_shortensLoraPathsAndNumbers() {
        assertEquals("denoise: 0.65", ParamOverrideHelper.formatChipLabel("denoise", 0.65));
        assertEquals("loraStr: 1.0", ParamOverrideHelper.formatChipLabel("loraStr", 1.0));
        assertEquals("lora: Jorden_zImage_Tu…",
                ParamOverrideHelper.formatChipLabel("lora", "zImage\\Jorden_zImage_Turbo.safetensors"));
    }

    @Test
    public void pruneToValidKeys_dropsUnknownKeys() {
        Map<String, Object> overrides = new LinkedHashMap<>();
        overrides.put("denoise", 0.6);
        overrides.put("length", 81);
        Set<String> valid = new HashSet<>(Arrays.asList("denoise", "steps"));
        Map<String, Object> pruned = ParamOverrideHelper.pruneToValidKeys(overrides, valid);
        assertEquals(1, pruned.size());
        assertEquals(0.6, pruned.get("denoise"));
    }
}
