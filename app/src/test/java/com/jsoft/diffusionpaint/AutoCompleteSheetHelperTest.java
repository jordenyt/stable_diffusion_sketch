package com.jsoft.diffusionpaint;

import com.jsoft.diffusionpaint.helper.AutoCompleteSheetHelper;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class AutoCompleteSheetHelperTest {

    @Test
    public void parseBulkText_trimsSkipsBlanksAndDeduplicatesCaseInsensitive() {
        String raw = "  cinematic lighting, 85mm \n\n  anime style  \r\nCINEMATIC LIGHTING, 85MM\nsoft bokeh\n   ";
        List<String> parsed = AutoCompleteSheetHelper.parseBulkText(raw);
        assertEquals(Arrays.asList("cinematic lighting, 85mm", "anime style", "soft bokeh"), parsed);
        assertEquals(Collections.emptyList(), AutoCompleteSheetHelper.parseBulkText("   \n\n  "));
        assertEquals(Collections.emptyList(), AutoCompleteSheetHelper.parseBulkText(null));
    }

    @Test
    public void formatBulkText_joinsWithNewlines() {
        assertEquals("", AutoCompleteSheetHelper.formatBulkText(Collections.emptyList()));
        assertEquals("a\nb, c\nd", AutoCompleteSheetHelper.formatBulkText(Arrays.asList("a", "b, c", "d")));
    }

    @Test
    public void findDuplicateIndex_respectsIgnoreIndexAndCase() {
        List<String> list = Arrays.asList("Studio Lighting", "anime style", "8k");
        assertEquals(0, AutoCompleteSheetHelper.findDuplicateIndex(list, "  studio lighting ", -1));
        assertEquals(-1, AutoCompleteSheetHelper.findDuplicateIndex(list, "studio lighting", 0));
        assertEquals(1, AutoCompleteSheetHelper.findDuplicateIndex(list, "ANIME STYLE", 0));
        assertEquals(-1, AutoCompleteSheetHelper.findDuplicateIndex(list, "watercolor", -1));
    }

    @Test
    public void formatSummary_formatsEmptySingleAndMultiple() {
        assertEquals("No phrases yet", AutoCompleteSheetHelper.formatSummary(Collections.emptyList()));
        assertEquals("1 phrase · warm rim light",
                AutoCompleteSheetHelper.formatSummary(Collections.singletonList("warm rim light")));
        assertEquals("2 phrases · a, b",
                AutoCompleteSheetHelper.formatSummary(Arrays.asList("a", "b")));
        assertEquals("3 phrases · a, b…",
                AutoCompleteSheetHelper.formatSummary(Arrays.asList("a", "b", "c")));
    }
}
