package com.uestcit.jimu.dimcast.theme;

import android.content.Context;
import android.content.res.AssetManager;
import android.os.Environment;
import com.ecarx.log.LogUtils;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Discovers, loads, and imports {@code .dimtheme}, {@code .xtz} (with {@code dim/}),
 * extracted theme folders, and built-in APK starter themes.
 */
public final class DimThemeRepository {
    private static final String TAG = "DimThemeRepo";
    public static final String EXTERNAL_THEMES_DIR = "jimu-dim/themes";
    private static final String BUILTIN_PREFIX = "themes";

    public static final class ThemeEntry {
        public final String sourceKey; // builtin:<id> | ext:<id> | xtz:<tag>:<id>
        public final String id;
        public final String name;
        public final String author;
        public final String version;
        public final String sourceKind; // builtin | dimtheme | xtz | dir
        public final String sourcePath;
        public final boolean supportsTheme;
        public final boolean supportsMapOverlay;
        public final boolean hasParkVideo;

        public ThemeEntry(
                String sourceKey,
                String id,
                String name,
                String author,
                String version,
                String sourceKind,
                String sourcePath,
                boolean supportsTheme,
                boolean supportsMapOverlay,
                boolean hasParkVideo) {
            this.sourceKey = sourceKey;
            this.id = id;
            this.name = name;
            this.author = author;
            this.version = version;
            this.sourceKind = sourceKind;
            this.sourcePath = sourcePath;
            this.supportsTheme = supportsTheme;
            this.supportsMapOverlay = supportsMapOverlay;
            this.hasParkVideo = hasParkVideo;
        }
    }

    private final Context appContext;
    private final Map<String, ThemeEntry> catalog = new LinkedHashMap<>();

    public DimThemeRepository(Context context) {
        this.appContext = context.getApplicationContext();
        reloadCatalog();
    }

    public synchronized void reloadCatalog() {
        catalog.clear();
        scanBuiltins();
        scanDirectory(getInternalThemesDir());
        scanDirectory(getExternalThemesDir());
        LogUtils.i(TAG, "Theme catalog loaded: " + catalog.size());
    }

    public synchronized List<ThemeEntry> listThemes() {
        return new ArrayList<>(catalog.values());
    }

    public synchronized boolean hasTheme(String keyOrId) {
        return findEntryExactOrRaw(keyOrId) != null;
    }

    public synchronized ThemeEntry findEntryExactOrRaw(String keyOrId) {
        if (keyOrId == null || keyOrId.isEmpty()) return null;
        ThemeEntry exact = catalog.get(keyOrId);
        if (exact != null) return exact;
        ThemeEntry builtin = catalog.get("builtin:" + keyOrId);
        if (builtin != null) return builtin;
        ThemeEntry ext = catalog.get("ext:" + keyOrId);
        if (ext != null) return ext;
        for (ThemeEntry e : catalog.values()) {
            if (keyOrId.equals(e.id)) {
                return e;
            }
        }
        return null;
    }

    public synchronized String resolveSourceKey(String keyOrId) {
        ThemeEntry e = findEntryExactOrRaw(keyOrId);
        return e != null ? e.sourceKey : "";
    }

    public synchronized DimThemePackageReader.LoadedPackage loadThemeById(String id) {
        ThemeEntry entry = findEntryExactOrRaw(id);
        if (entry == null && !catalog.isEmpty()) {
            entry = catalog.values().iterator().next();
        }
        if (entry == null) {
            return null;
        }
        try {
            if ("builtin".equals(entry.sourceKind)) {
                return loadBuiltinPackage(entry.sourcePath);
            }
            return DimThemePackageReader.loadFromFile(new File(entry.sourcePath));
        } catch (Throwable t) {
            LogUtils.w(TAG, "Failed to load theme " + entry.sourceKey + ": " + t.getMessage());
            return null;
        }
    }

    public synchronized String loadThemeKeyFallback(String keyOrId) {
        ThemeEntry entry = findEntryExactOrRaw(keyOrId);
        if (entry == null && !catalog.isEmpty()) {
            entry = catalog.values().iterator().next();
        }
        return entry != null ? entry.sourceKey : "";
    }

    /** Computes stable namespaced key matching com.ecarx.thememanager's DimThemeCatalogHelper. */
    public static String computeExternalSourceKey(File file, String dimId) {
        String name = file.getName();
        if (name.startsWith("xtz_") && name.endsWith(".dimtheme")) {
            int secondUnderscore = name.indexOf('_', 4);
            if (secondUnderscore > 4) {
                String tag = name.substring(4, secondUnderscore);
                return "xtz:" + tag + ":" + dimId;
            }
        }
        return "ext:" + dimId;
    }

    public File importThemeStream(InputStream is, String suggestedFileName) throws IOException {
        File dir = getInternalThemesDir();
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Cannot create themes directory");
        }
        String safeName = suggestedFileName == null ? "imported.dimtheme"
                : suggestedFileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (!safeName.toLowerCase().endsWith(".dimtheme") && !safeName.toLowerCase().endsWith(".xtz")) {
            safeName = safeName + ".dimtheme";
        }
        File target = new File(dir, safeName);
        File tmp = new File(dir, safeName + ".tmp");
        long total = 0L;
        long maxPkg = 64L * 1024L * 1024L;
        boolean committed = false;
        try {
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) >= 0) {
                    total += n;
                    if (total > maxPkg) {
                        throw new IOException("Theme package exceeds 64MB limit");
                    }
                    fos.write(buf, 0, n);
                }
            }
            if (!DimThemePackageReader.zipContainsDimTheme(tmp)) {
                throw new IOException("Package missing dim-theme.json (root or dim/dim-theme.json)");
            }
            // Validate JSON strictly before replacing any existing file
            DimThemePackageReader.loadFromFile(tmp);
            if (target.exists()) {
                target.delete();
            }
            if (!tmp.renameTo(target)) {
                throw new IOException("Failed to finalize imported package");
            }
            committed = true;
        } finally {
            if (!committed && tmp.exists()) {
                tmp.delete();
            }
        }
        reloadCatalog();
        return target;
    }

    public File getExternalThemesDir() {
        return new File(Environment.getExternalStorageDirectory(), EXTERNAL_THEMES_DIR);
    }

    public File getInternalThemesDir() {
        return new File(appContext.getFilesDir(), "themes");
    }

    /** Returns preview.png or day/night background image bytes for thumbnail rendering (null if none). */
    public byte[] loadThumbnailBytes(ThemeEntry entry) {
        if (entry == null) return null;
        try {
            DimThemePackageReader.LoadedPackage pkg = "builtin".equals(entry.sourceKind)
                    ? loadBuiltinPackage(entry.sourcePath)
                    : DimThemePackageReader.loadFromFile(new File(entry.sourcePath));
            if (pkg == null) return null;
            byte[] p = pkg.assets.get("preview.png");
            if (p != null && p.length > 0) return p;
            if (pkg.model != null && pkg.model.background != null) {
                if (!pkg.model.background.daySrc.isEmpty()) {
                    byte[] d = pkg.assets.get(pkg.model.background.daySrc);
                    if (d != null && d.length > 0) return d;
                }
                if (!pkg.model.background.nightSrc.isEmpty()) {
                    byte[] n = pkg.assets.get(pkg.model.background.nightSrc);
                    if (n != null && n.length > 0) return n;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Deletes an internal cached theme copy (never deletes built-ins or escapes internal dir). */
    public synchronized boolean deleteInternalTheme(String keyOrId, String fileName) {
        File dir = getInternalThemesDir();
        if (dir == null || !dir.isDirectory()) {
            return false;
        }
        boolean deleted = false;
        if (fileName != null && !fileName.trim().isEmpty()) {
            String safeName = fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
            File candidate = new File(dir, safeName);
            try {
                if (candidate.isFile()
                        && candidate.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator)) {
                    deleted = candidate.delete() || deleted;
                }
            } catch (IOException ignored) {
            }
        }
        if (keyOrId != null && !keyOrId.isEmpty()) {
            ThemeEntry e = findEntryExactOrRaw(keyOrId);
            if (e != null && !"builtin".equals(e.sourceKind) && e.sourcePath != null) {
                File f = new File(e.sourcePath);
                try {
                    if (f.exists() && f.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator)) {
                        deleted = deleteRecursive(f) || deleted;
                    }
                } catch (IOException ignored) {
                }
            }
        }
        reloadCatalog();
        return deleted;
    }

    /** Deletes an external theme package/directory (built-ins are never deleted). */
    public boolean deleteExternalTheme(ThemeEntry entry) {
        if (entry == null || "builtin".equals(entry.sourceKind) || entry.sourcePath == null) {
            return false;
        }
        File target = new File(entry.sourcePath);
        if (!target.exists()) {
            reloadCatalog();
            return true;
        }
        boolean deleted = deleteRecursive(target);
        reloadCatalog();
        return deleted;
    }

    private static boolean deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File c : kids) {
                    if (!deleteRecursive(c)) return false;
                }
            }
        }
        return f.delete();
    }

    /**
     * Streams {@code background.parkVideoSrc} (.mp4) to cacheDir without buffering megabytes in heap.
     * Returns null if theme defines no park video or extraction fails.
     */
    public File prepareParkVideoFile(DimThemePackageReader.LoadedPackage pkg) {
        if (pkg == null || pkg.model == null || pkg.model.background == null) {
            return null;
        }
        String rel = DimThemeParser.safeRelativeAssetPath(pkg.model.background.parkVideoSrc);
        if (rel.isEmpty() || !rel.toLowerCase().endsWith(".mp4")) {
            return null;
        }
        File cacheDir = new File(appContext.getCacheDir(), "dim_video");
        if (!cacheDir.exists() && !cacheDir.mkdirs()) {
            return null;
        }
        String safeName = DimThemeParser.sanitizeId(pkg.model.id) + "_" + Math.abs(rel.hashCode()) + ".mp4";
        File dest = new File(cacheDir, safeName);
        try {
            if ("builtin".equals(pkg.sourceKind)) {
                try (InputStream is = appContext.getAssets().open(pkg.sourcePath + "/" + rel);
                     FileOutputStream fos = new FileOutputStream(dest)) {
                    byte[] buf = new byte[16384];
                    long total = 0L;
                    int n;
                    while ((n = is.read(buf)) >= 0) {
                        total += n;
                        if (total > DimThemePackageReader.MAX_VIDEO_BYTES) {
                            dest.delete();
                            return null;
                        }
                        fos.write(buf, 0, n);
                    }
                }
                return dest.isFile() && dest.length() > 0 ? dest : null;
            }
            boolean ok = DimThemePackageReader.extractAssetToFile(
                    new File(pkg.sourcePath), rel, dest, DimThemePackageReader.MAX_VIDEO_BYTES);
            return ok && dest.isFile() && dest.length() > 0 ? dest : null;
        } catch (Throwable t) {
            LogUtils.w(TAG, "Park video extract failed for " + pkg.model.id + ": " + t.getMessage());
            if (dest.exists()) dest.delete();
            return null;
        }
    }

    private void scanBuiltins() {
        AssetManager am = appContext.getAssets();
        try {
            String[] folders = am.list(BUILTIN_PREFIX);
            if (folders == null) return;
            List<String> sorted = new ArrayList<>();
            Collections.addAll(sorted, folders);
            Collections.sort(sorted);
            for (String folder : sorted) {
                String path = BUILTIN_PREFIX + "/" + folder;
                try (InputStream is = am.open(path + "/dim-theme.json")) {
                    String json = new String(readAll(is, DimThemePackageReader.MAX_JSON_BYTES), StandardCharsets.UTF_8);
                    DimThemeModel m = DimThemeParser.parse(json);
                    String sk = "builtin:" + m.id;
                    catalog.put(sk, new ThemeEntry(
                            sk, m.id, m.name, m.author, m.version, "builtin", path,
                            m.supportsTheme, m.supportsMapOverlay,
                            m.background != null && !m.background.parkVideoSrc.isEmpty()));
                } catch (Throwable t) {
                    LogUtils.w(TAG, "Skip invalid builtin theme " + folder + ": " + t.getMessage());
                }
            }
        } catch (IOException ignored) {
        }
    }

    private void scanDirectory(File dir) {
        if (dir == null) return;
        if (!dir.exists()) {
            LogUtils.i(TAG, "External theme dir missing: " + dir.getAbsolutePath());
            return;
        }
        if (!dir.isDirectory()) {
            LogUtils.w(TAG, "External theme path is not a directory: " + dir.getAbsolutePath());
            return;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            boolean hasReadPerm = true;
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    hasReadPerm = appContext.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                            == android.content.pm.PackageManager.PERMISSION_GRANTED;
                }
            } catch (Throwable ignored) {
            }
            LogUtils.w(TAG, "Cannot list theme dir: " + dir.getAbsolutePath()
                    + " (canRead=" + dir.canRead() + " READ_EXTERNAL_STORAGE=" + hasReadPerm + ")");
            return;
        }
        int loaded = 0;
        for (File f : files) {
            try {
                if (f.isFile()) {
                    String lower = f.getName().toLowerCase();
                    if (!lower.endsWith(".dimtheme") && !lower.endsWith(".xtz")) continue;
                    if (lower.endsWith(".xtz") && !DimThemePackageReader.zipContainsDimTheme(f)) continue;
                    DimThemePackageReader.LoadedPackage pkg = DimThemePackageReader.loadFromFile(f);
                    DimThemeModel m = pkg.model;
                    String sk = computeExternalSourceKey(f, m.id);
                    catalog.put(sk, new ThemeEntry(
                            sk, m.id, m.name, m.author, m.version, pkg.sourceKind, pkg.sourcePath,
                            m.supportsTheme, m.supportsMapOverlay,
                            m.background != null && !m.background.parkVideoSrc.isEmpty()));
                    loaded++;
                } else if (f.isDirectory()) {
                    File m1 = new File(f, "dim-theme.json");
                    File m2 = new File(new File(f, "dim"), "dim-theme.json");
                    if (!m1.isFile() && !m2.isFile()) continue;
                    DimThemePackageReader.LoadedPackage pkg = DimThemePackageReader.loadFromFile(f);
                    DimThemeModel m = pkg.model;
                    String sk = "ext:" + m.id;
                    catalog.put(sk, new ThemeEntry(
                            sk, m.id, m.name, m.author, m.version, pkg.sourceKind, pkg.sourcePath,
                            m.supportsTheme, m.supportsMapOverlay,
                            m.background != null && !m.background.parkVideoSrc.isEmpty()));
                    loaded++;
                }
            } catch (Throwable t) {
                LogUtils.w(TAG, "Skip invalid theme " + f.getName() + ": " + t.getMessage());
            }
        }
        LogUtils.i(TAG, "Scanned " + dir.getAbsolutePath() + ": entries=" + files.length + " loaded=" + loaded);
    }

    private DimThemePackageReader.LoadedPackage loadBuiltinPackage(String folderPath) throws IOException {
        AssetManager am = appContext.getAssets();
        String json;
        try (InputStream is = am.open(folderPath + "/dim-theme.json")) {
            json = new String(readAll(is, DimThemePackageReader.MAX_JSON_BYTES), StandardCharsets.UTF_8);
        }
        DimThemeModel model = DimThemeParser.parse(json);
        Map<String, byte[]> assets = new HashMap<>();
        String[] assetNames = null;
        try {
            assetNames = am.list(folderPath + "/assets");
        } catch (IOException ignored) {
        }
        if (assetNames != null) {
            for (String name : assetNames) {
                String rel = "assets/" + name;
                try (InputStream is = am.open(folderPath + "/" + rel)) {
                    assets.put(rel, readAll(is, DimThemePackageReader.MAX_IMAGE_BYTES));
                } catch (IOException ignored) {
                }
            }
        }
        return new DimThemePackageReader.LoadedPackage(model, folderPath, "builtin", assets);
    }

    private static byte[] readAll(InputStream is, int maxBytes) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = is.read(buf)) >= 0) {
            total += n;
            if (total > maxBytes) {
                throw new IOException("Asset exceeds limit: " + maxBytes);
            }
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}
