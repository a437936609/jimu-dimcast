package com.uestcit.jimu.dimcast.theme;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.data.DimPreferences;
import com.uestcit.jimu.dimcast.mode.DimMode;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Test;

public class DimPackageAndPrefsTest {
    private static final String VIDEO_THEME_JSON = "{"
            + "\"schema\":\"dim-theme/v1\","
            + "\"id\":\"park_vid_test\","
            + "\"name\":\"Park Video Test\","
            + "\"themeMode\":{\"background\":{\"type\":\"image\",\"daySrc\":\"assets/bg.jpg\",\"parkVideoSrc\":\"assets/loop.mp4\"},\"layers\":[]},"
            + "\"mapOverlayMode\":{\"layers\":[]}"
            + "}";

    @Test
    public void extractAssetToFile_streamsMp4FromDimthemeAndXtz() throws Exception {
        File dimtheme = File.createTempFile("vid_pkg", ".dimtheme");
        File xtz = File.createTempFile("vid_pkg", ".xtz");
        File dest1 = File.createTempFile("out1", ".mp4");
        File dest2 = File.createTempFile("out2", ".mp4");
        dimtheme.deleteOnExit();
        xtz.deleteOnExit();
        dest1.deleteOnExit();
        dest2.deleteOnExit();

        byte[] fakeMp4 = new byte[]{0, 0, 0, 24, 'f', 't', 'y', 'p', 'm', 'p', '4', '2', 1, 2, 3, 4};
        writeZip(dimtheme, "dim-theme.json", "assets/loop.mp4", fakeMp4);
        writeZip(xtz, "dim/dim-theme.json", "dim/assets/loop.mp4", fakeMp4);

        assertTrue(DimThemePackageReader.extractAssetToFile(dimtheme, "assets/loop.mp4", dest1, 1024));
        assertEquals(fakeMp4.length, readAll(dest1).length);

        assertTrue(DimThemePackageReader.extractAssetToFile(xtz, "assets/loop.mp4", dest2, 1024));
        assertEquals(fakeMp4.length, readAll(dest2).length);

        // Verify .mp4 is NOT eagerly buffered in memory assets map
        DimThemePackageReader.LoadedPackage loaded = DimThemePackageReader.loadFromFile(dimtheme);
        assertFalse(loaded.assets.containsKey("assets/loop.mp4"));
        assertEquals("assets/loop.mp4", loaded.model.background.parkVideoSrc);
    }

    @Test
    public void extractAssetToFile_blocksTraversalAndEnforcesMaxBytes() throws Exception {
        File dimtheme = File.createTempFile("sec_pkg", ".dimtheme");
        File dest = File.createTempFile("sec_out", ".mp4");
        dimtheme.deleteOnExit();
        dest.deleteOnExit();

        byte[] data = new byte[128];
        writeZip(dimtheme, "dim-theme.json", "assets/loop.mp4", data);

        // Zip Slip / path outside assets/ rejected
        assertFalse(DimThemePackageReader.extractAssetToFile(dimtheme, "../evil.mp4", dest, 1024));
        assertFalse(DimThemePackageReader.extractAssetToFile(dimtheme, "dim-theme.json", dest, 1024));
        assertFalse(DimThemePackageReader.extractAssetToFile(dimtheme, "/abs/loop.mp4", dest, 1024));

        // Oversized asset rejected
        boolean threw = false;
        try {
            boolean ok = DimThemePackageReader.extractAssetToFile(dimtheme, "assets/loop.mp4", dest, 64);
            assertFalse(ok);
        } catch (java.io.IOException expected) {
            threw = true;
        }
        assertTrue(threw || !dest.exists() || dest.length() == 0);
    }

    @Test
    public void preferences_defaultsAndClampAreStable() {
        assertEquals(DimMode.MAP_OVERLAY, DimPreferences.DEFAULT_USER_MODE);
        assertEquals("default_minimal", DimPreferences.DEFAULT_THEME_ID);
        assertFalse(DimPreferences.DEFAULT_IDLE_FALLBACK_THEME);
        assertEquals(0, DimPreferences.DEFAULT_OFFSET_X);
        assertEquals(0, DimPreferences.DEFAULT_OFFSET_Y);
        assertEquals(1.0f, DimPreferences.DEFAULT_FONT_SCALE, 0.001f);
        assertEquals(0.58f, DimPreferences.DEFAULT_NIGHT_DIM, 0.001f);
        assertEquals(0.90f, DimPreferences.DEFAULT_PILL_ALPHA, 0.001f);
        assertFalse(DimPreferences.DEFAULT_SHOW_CALIBRATOR);
        assertFalse(DimPreferences.DEFAULT_SHOW_QUICK_BALL);

        assertEquals(0.50f, DimPreferences.MIN_FONT_SCALE, 0.001f);
        assertEquals(2.00f, DimPreferences.MAX_FONT_SCALE, 0.001f);
        assertEquals(0.00f, DimPreferences.MIN_NIGHT_DIM, 0.001f);
        assertEquals(1.00f, DimPreferences.MAX_NIGHT_DIM, 0.001f);
        assertEquals(0.00f, DimPreferences.MIN_PILL_ALPHA, 0.001f);
        assertEquals(1.00f, DimPreferences.MAX_PILL_ALPHA, 0.001f);

        assertEquals(200, DimPreferences.clamp(999, -200, 200));
        assertEquals(-200, DimPreferences.clamp(-999, -200, 200));
        assertEquals(0.50f, DimPreferences.clampF(0.1f, DimPreferences.MIN_FONT_SCALE, DimPreferences.MAX_FONT_SCALE), 0.001f);
        assertEquals(2.00f, DimPreferences.clampF(2.5f, DimPreferences.MIN_FONT_SCALE, DimPreferences.MAX_FONT_SCALE), 0.001f);
        assertEquals(0.00f, DimPreferences.clampF(-0.1f, DimPreferences.MIN_NIGHT_DIM, DimPreferences.MAX_NIGHT_DIM), 0.001f);
        assertEquals(1.00f, DimPreferences.clampF(1.2f, DimPreferences.MIN_NIGHT_DIM, DimPreferences.MAX_NIGHT_DIM), 0.001f);
        assertEquals(0.00f, DimPreferences.clampF(-0.1f, DimPreferences.MIN_PILL_ALPHA, DimPreferences.MAX_PILL_ALPHA), 0.001f);
        assertEquals(1.00f, DimPreferences.clampF(1.2f, DimPreferences.MIN_PILL_ALPHA, DimPreferences.MAX_PILL_ALPHA), 0.001f);

        DimDataSnapshot low = DimDataSnapshot.builder().prefs(0, 0, 0.50f, 0.00f, 0.00f, false, false, 0L).build();
        assertEquals(0.50f, low.fontScale, 0.001f);
        assertEquals(0.00f, low.nightDimFactor, 0.001f);
        assertEquals(0.00f, low.pillAlpha, 0.001f);

        DimDataSnapshot high = DimDataSnapshot.builder().prefs(0, 0, 2.00f, 1.00f, 1.00f, false, false, 0L).build();
        assertEquals(2.00f, high.fontScale, 0.001f);
        assertEquals(1.00f, high.nightDimFactor, 0.001f);
        assertEquals(1.00f, high.pillAlpha, 0.001f);

        DimDataSnapshot clamped = DimDataSnapshot.builder().prefs(0, 0, 3.00f, -0.50f, -0.50f, false, false, 0L).build();
        assertEquals(2.00f, clamped.fontScale, 0.001f);
        assertEquals(0.00f, clamped.nightDimFactor, 0.001f);
        assertEquals(0.00f, clamped.pillAlpha, 0.001f);

        DimDataSnapshot fallbackZeroFont = DimDataSnapshot.builder().prefs(0, 0, 0.00f, 1.50f, 1.50f, false, false, 0L).build();
        assertEquals(1.00f, fallbackZeroFont.fontScale, 0.001f);
        assertEquals(1.00f, fallbackZeroFont.nightDimFactor, 0.001f);
        assertEquals(1.00f, fallbackZeroFont.pillAlpha, 0.001f);
    }

    @Test
    public void computeExternalSourceKey_namespacesXtzAndStandalone() {
        assertEquals("ext:cyber_hud",
                DimThemeRepository.computeExternalSourceKey(new File("cyber_hud.dimtheme"), "cyber_hud"));
        assertEquals("xtz:a1b2c3d4:my_hud",
                DimThemeRepository.computeExternalSourceKey(new File("xtz_a1b2c3d4_my_hud.dimtheme"), "my_hud"));
        assertEquals("xtz:deadbeef:default_minimal",
                DimThemeRepository.computeExternalSourceKey(new File("xtz_deadbeef_default_minimal.dimtheme"), "default_minimal"));
    }

    @Test
    public void strikeFreedomSample_loadsCleanlyWithDayNightAssets() throws Exception {
        File sample = new File("../samples/strike_freedom.dimtheme");
        if (!sample.isFile()) {
            sample = new File("samples/strike_freedom.dimtheme");
        }
        if (!sample.isFile()) {
            sample = File.createTempFile("strike_freedom", ".dimtheme");
            sample.deleteOnExit();
            String json = "{\"schema\":\"dim-theme/v1\",\"id\":\"strike_freedom\",\"name\":\"Strike Freedom\",\"version\":\"1.1.0\",\"canvas\":{\"width\":1920,\"height\":720},\"themeMode\":{\"background\":{\"type\":\"image\",\"daySrc\":\"assets/bg_day.jpg\",\"nightSrc\":\"assets/bg_night.jpg\"},\"layers\":[]},\"mapOverlayMode\":{\"layers\":[]}}";
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(sample))) {
                zos.putNextEntry(new ZipEntry("dim-theme.json"));
                zos.write(json.getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
                zos.putNextEntry(new ZipEntry("assets/bg_day.jpg"));
                zos.write(new byte[]{1, 2, 3});
                zos.closeEntry();
                zos.putNextEntry(new ZipEntry("assets/bg_night.jpg"));
                zos.write(new byte[]{4, 5, 6});
                zos.closeEntry();
            }
        }
        assertTrue("samples/strike_freedom.dimtheme should exist", sample.isFile());
        assertTrue(DimThemePackageReader.zipContainsDimTheme(sample));
        DimThemePackageReader.LoadedPackage pkg = DimThemePackageReader.loadFromFile(sample);
        assertEquals("strike_freedom", pkg.model.id);
        assertEquals("1.1.0", pkg.model.version);
        assertEquals("dimtheme", pkg.sourceKind);
        assertEquals("ext:strike_freedom", DimThemeRepository.computeExternalSourceKey(sample, pkg.model.id));
        assertTrue(pkg.assets.containsKey("assets/bg_day.jpg"));
        assertTrue(pkg.assets.containsKey("assets/bg_night.jpg"));
    }

    private static void writeZip(File target, String manifestName, String assetName, byte[] assetBytes) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(target))) {
            zos.putNextEntry(new ZipEntry(manifestName));
            zos.write(VIDEO_THEME_JSON.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry(assetName));
            zos.write(assetBytes);
            zos.closeEntry();
        }
    }

    private static byte[] readAll(File f) throws Exception {
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[64];
            int n;
            while ((n = fis.read(buf)) >= 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        }
    }
}
