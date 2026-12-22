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
}
