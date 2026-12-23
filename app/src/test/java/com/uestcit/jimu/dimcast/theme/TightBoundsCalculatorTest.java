package com.uestcit.jimu.dimcast.theme;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import java.util.Collections;
import org.junit.Test;

public class TightBoundsCalculatorTest {
    private static DimDataSnapshot snap(boolean musicActive, String lyric, boolean crossView, int offX, int offY) {
        return new DimDataSnapshot(
                musicActive ? "Song" : "", "Artist", "", "pkg",
                musicActive, musicActive, 1000L, 10000L, 1f, 0L,
                "", lyric, "", "", 0.5f,
                true, false, crossView, true, "",
                false, 0f, "D", "", "",
                offX, offY, 1f, 0.58f, 0.9f, false, 0L);
    }

    @Test
    public void compute_respectsCrossViewAndOffsetAndEmptySuppression() {
        DimThemeModel.LayerSpec pill = new DimThemeModel.LayerSpec(
                "pill", "lyric", 520, 564, 760, 50, 25f,
                "#FFFFFF", "#38BDF8", "#CC000000", "#5538BDF8", 2f,
                "", 0f, 1f, 26f, "center", "", "", "", "",
                1, true, false, 0f, 100f, "",
                new DimThemeModel.ConditionSpec(true, null, null, null, null, null, ""),
                new DimThemeModel.AdjustSpec(510, null, 750, null, null),
                Collections.emptyList());

        TightBoundsCalculator.Bounds normal = TightBoundsCalculator.compute(
                Collections.singletonList(pill), snap(true, "hello", false, 0, 0), 1920, 720, 4);
        assertEquals(514, normal.x); // 520 - (4 + 2)
        assertEquals(558, normal.y); // 564 - 6
        assertEquals(772, normal.w); // 760 + 12
        assertEquals(62, normal.h);  // 50 + 12

        TightBoundsCalculator.Bounds cross = TightBoundsCalculator.compute(
                Collections.singletonList(pill), snap(true, "hello", true, 10, -4), 1920, 720, 4);
        assertEquals(514, cross.x); // 510 + 10 - 6
        assertEquals(554, cross.y); // 564 - 4 - 6
        assertEquals(762, cross.w); // 750 + 12

        TightBoundsCalculator.Bounds empty = TightBoundsCalculator.compute(
                Collections.singletonList(pill), snap(false, "", false, 0, 0), 1920, 720, 4);
        assertTrue(empty.isEmpty());
    }

    @Test
    public void compute_recursesIntoGroupsAndSkipsHidden() {
        DimThemeModel.LayerSpec hiddenChild = new DimThemeModel.LayerSpec(
                "hid", "shape", 0, 0, 1920, 720, 0f,
                "#000", "#000", "#000", "", 0f, "", 0f, 1f, 20f, "left", "", "", "", "",
                1, false, false, 0f, 100f, "", null, null, Collections.emptyList(),
                "", false, "", Float.NaN, "above", "", null, true);
        DimThemeModel.LayerSpec visibleChild = new DimThemeModel.LayerSpec(
                "vis", "text", 20, 30, 200, 40, 0f,
                "#FFF", "#FFF", "", "", 0f, "", 0f, 1f, 20f, "left", "", "hi", "", "",
                1, false, false, 0f, 100f, "", null, null, Collections.emptyList(),
                "", false, "", Float.NaN, "above", "", null, false);
        DimThemeModel.LayerSpec group = new DimThemeModel.LayerSpec(
                "grp", "group", 100, 50, 0, 0, 0f,
                "", "", "", "", 0f, "", 0f, 1f, 20f, "left", "", "", "", "",
                1, false, false, 0f, 100f, "", null, null,
                java.util.Arrays.asList(hiddenChild, visibleChild));

        TightBoundsCalculator.Bounds b = TightBoundsCalculator.compute(
                Collections.singletonList(group), snap(true, "hello", false, 0, 0), 1920, 720, 4);
        assertEquals(116, b.x); // 100+20-4
        assertEquals(76, b.y);  // 50+30-4
        assertEquals(208, b.w); // 200+8
        assertEquals(48, b.h);  // 40+8
    }

    @Test
    public void compute_includesPaintedGroupBackgroundBox() {
        DimThemeModel.LayerSpec paintedGroup = new DimThemeModel.LayerSpec(
                "pgrp", "group", 100, 50, 400, 120, 12f,
                "", "", "#CC000000", "#FFFFFF", 2f, "", 0f, 1f, 20f, "left", "", "", "", "",
                1, false, false, 0f, 100f, "", null, null, Collections.emptyList());
        TightBoundsCalculator.Bounds b = TightBoundsCalculator.compute(
                Collections.singletonList(paintedGroup), snap(true, "hello", false, 0, 0), 1920, 720, 4);
        assertEquals(94, b.x);  // 100 - (4+2)
        assertEquals(44, b.y);  // 50 - 6
        assertEquals(412, b.w); // 400 + 12
        assertEquals(132, b.h); // 120 + 12
    }
}
