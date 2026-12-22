package com.uestcit.jimu.dimcast.theme;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Test;

public class DimThemeParserTest {
    private static final String SAMPLE_JSON = "{"
            + "\"schema\":\"dim-theme/v1\","
            + "\"id\":\"sample_hud\","
            + "\"name\":\"Sample HUD\","
            + "\"tokens\":{\"day\":{\"accent\":\"#FF3B30\"},\"night\":{\"accent\":\"#AA1122\"}},"
            + "\"themeMode\":{\"background\":{\"type\":\"image\",\"daySrc\":\"../evil.jpg\",\"nightSrc\":\"assets/bg.jpg\"},\"layers\":[]},"
            + "\"mapOverlayMode\":{\"layers\":[{\"id\":\"p\",\"type\":\"lyric\",\"x\":520,\"y\":564,\"w\":760,\"h\":50}]}"
            + "}";

    @Test
    public void parse_blocksPathTraversalAndResolvesDayNightTokens() {
        DimThemeModel m = DimThemeParser.parse(SAMPLE_JSON);
        assertEquals("sample_hud", m.id);
        assertEquals("", m.background.daySrc);
        assertEquals("assets/bg.jpg", m.background.nightSrc);
        assertEquals("#FF3B30", m.resolveToken("$accent", false));
        assertEquals("#AA1122", m.resolveToken("$accent", true));
        assertEquals(0xFFFF3B30, DimThemeParser.parseColorHex("#FF3B30", 0));
        assertEquals(0xCC112233, DimThemeParser.parseColorHex("#CC112233", 0));
    }

    @Test
    public void packageReader_supportsBothDimthemeAndXtzDimSubdir() throws Exception {
        File dimtheme = File.createTempFile("test_pkg", ".dimtheme");
        File xtz = File.createTempFile("test_pkg", ".xtz");
        File plainXtz = File.createTempFile("plain_pkg", ".xtz");
        dimtheme.deleteOnExit();
        xtz.deleteOnExit();
        plainXtz.deleteOnExit();

        writeZip(dimtheme, "dim-theme.json", "assets/bg.jpg");
        writeZip(xtz, "dim/dim-theme.json", "dim/assets/bg.jpg");
        writeZip(plainXtz, "theme.info.json", null);

        DimThemePackageReader.LoadedPackage p1 = DimThemePackageReader.loadFromFile(dimtheme);
        assertEquals("dimtheme", p1.sourceKind);
        assertEquals("sample_hud", p1.model.id);
        assertTrue(p1.assets.containsKey("assets/bg.jpg"));

        DimThemePackageReader.LoadedPackage p2 = DimThemePackageReader.loadFromFile(xtz);
        assertEquals("xtz", p2.sourceKind);
        assertEquals("sample_hud", p2.model.id);
        assertTrue(p2.assets.containsKey("assets/bg.jpg"));

        assertFalse(DimThemePackageReader.zipContainsDimTheme(plainXtz));
    }

    @Test
    public void parse_supportsDriveModeTokensFontsWarnAndCabinConditions() {
        String ext = "{"
                + "\"schema\":\"dim-theme/v1\","
                + "\"id\":\"pro_hud\","
                + "\"tokens\":{\"day\":{\"accent\":\"#38BDF8\"},\"night\":{\"accent\":\"#22D3EE\"}},"
                + "\"driveModeTokens\":{\"SPORT\":{\"accent\":\"#FF3B30\"},\"ECO\":{\"accent\":\"#22C55E\"}},"
                + "\"fonts\":{\"mono\":\"assets/hud.ttf\",\"bad\":\"../evil.ttf\"},"
                + "\"themeMode\":{\"background\":{\"type\":\"gradient\",\"blurAlbumArtFallback\":true},\"layers\":["
                + "{\"id\":\"g1\",\"type\":\"vehicle_gauge\",\"x\":500,\"y\":320,\"w\":160,\"h\":160,\"valueBind\":\"vehicle.tireFL\",\"warnThreshold\":210,\"warnDirection\":\"below\",\"warnColor\":\"#EF4444\",\"warnWhen\":{\"tireAlert\":true}},"
                + "{\"id\":\"na\",\"type\":\"navi_arrow\",\"x\":760,\"y\":320,\"w\":80,\"h\":80,\"when\":{\"navigating\":true,\"hasCamera\":true,\"driveMode\":\"SPORT,POWER\"}}"
                + "]}}";
        DimThemeModel m = DimThemeParser.parse(ext);
        assertEquals("#FF3B30", m.resolveToken("$accent", false, "SPORT"));
        assertEquals("#FF3B30", m.resolveToken("$accent", true, "SPORT+"));
        assertEquals("#22C55E", m.resolveToken("$accent", false, "ECO"));
        assertEquals("#38BDF8", m.resolveToken("$accent", false, "COMFORT"));
        assertEquals("#22D3EE", m.resolveToken("$accent", true, "COMFORT"));
        assertEquals("assets/hud.ttf", m.fonts.get("mono"));
        assertFalse(m.fonts.containsKey("bad"));
        assertTrue(m.background.blurAlbumArtFallback);
        assertEquals(2, m.themeLayers.size());
        DimThemeModel.LayerSpec g = m.themeLayers.get(0);
        assertTrue(g.hasWarnThreshold);
        assertEquals("below", g.warnDirection);
        assertEquals("#EF4444", g.warnColor);
        assertEquals(Boolean.TRUE, g.warnWhen.tireAlert);
        DimThemeModel.LayerSpec na = m.themeLayers.get(1);
        assertEquals("navi_arrow", na.type);
        assertEquals(Boolean.TRUE, na.when.hasCamera);
        assertEquals("SPORT,POWER", na.when.driveModeEquals);
    }

    @Test
    public void parse_supportsMapLayerInThemeMode() {
        String mapJson = "{"
                + "\"schema\":\"dim-theme/v1\","
                + "\"id\":\"theme_with_map\","
                + "\"themeMode\":{\"layers\":["
                + "{\"id\":\"map_widget\",\"type\":\"map\",\"x\":480,\"y\":110,\"w\":960,\"h\":500,\"radius\":24.0,\"borderColor\":\"#38BDF8\",\"borderWidth\":2.0,\"background\":\"#1E293B33\",\"src\":\"assets/placeholder.png\"}"
                + "]},"
                + "\"mapOverlayMode\":{\"layers\":[]}"
                + "}";
        DimThemeModel m = DimThemeParser.parse(mapJson);
        assertTrue(m.hasThemeMapLayer());
        DimThemeModel.LayerSpec map = m.getFirstThemeMapLayer();
        assertEquals("map_widget", map.id);
        assertEquals("map", map.type);
        assertEquals(480, map.x);
        assertEquals(110, map.y);
        assertEquals(960, map.w);
        assertEquals(500, map.h);
        assertEquals(24.0f, map.radius, 0.01f);
        assertEquals("#38BDF8", map.borderColor);
        assertEquals(2.0f, map.borderWidth, 0.01f);
        assertEquals("#1E293B33", map.background);
        assertEquals("assets/placeholder.png", map.src);
    }

    private static void writeZip(File target, String manifestName, String assetName) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(target))) {
            zos.putNextEntry(new ZipEntry(manifestName));
            zos.write(SAMPLE_JSON.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            if (assetName != null) {
                zos.putNextEntry(new ZipEntry(assetName));
                zos.write(new byte[]{1, 2, 3, 4});
                zos.closeEntry();
            }
        }
    }
}
