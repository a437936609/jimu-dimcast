package com.uestcit.jimu.dimcast.theme;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Dual-format theme package reader (pure Java, JVM-testable):
 * <ul>
 *   <li>Standalone {@code .dimtheme} ZIP ({@code dim-theme.json} at root)</li>
 *   <li>Embedded {@code .xtz} ZIP ({@code dim/dim-theme.json} or {@code &lt;folder&gt;/dim/dim-theme.json})</li>
 *   <li>Extracted directory ({@code dim-theme.json} or {@code dim/dim-theme.json})</li>
 * </ul>
 * Enforces entry path safety (blocks Zip Slip) and per-asset byte caps.
 */
public final class DimThemePackageReader {
    public static final int MAX_JSON_BYTES = 256 * 1024;
    public static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    public static final int MAX_FONT_BYTES = 4 * 1024 * 1024;
    public static final long MAX_VIDEO_BYTES = 24L * 1024L * 1024L;

    public static final class LoadedPackage {
        public final DimThemeModel model;
        public final String sourcePath;
        public final String sourceKind; // "builtin" | "dimtheme" | "xtz" | "dir"
        public final Map<String, byte[]> assets;

        public LoadedPackage(DimThemeModel model, String sourcePath, String sourceKind, Map<String, byte[]> assets) {
            this.model = model;
            this.sourcePath = sourcePath;
            this.sourceKind = sourceKind;
            this.assets = assets;
        }
    }

    private DimThemePackageReader() {}

    public static LoadedPackage loadFromFile(File file) throws IOException {
        if (file == null || !file.exists()) {
            throw new IOException("Theme package missing: " + file);
        }
        if (file.isDirectory()) {
            return loadFromDirectory(file);
        }
        String lower = file.getName().toLowerCase();
        String kind = lower.endsWith(".xtz") ? "xtz" : "dimtheme";
        return loadFromZip(file, kind);
    }

    public static boolean zipContainsDimTheme(File file) {
        if (file == null || !file.isFile()) {
            return false;
        }
        try (ZipFile zf = new ZipFile(file)) {
            return findManifestEntry(zf) != null;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static LoadedPackage loadFromZip(File zipFile, String kind) throws IOException {
        try (ZipFile zf = new ZipFile(zipFile)) {
            ZipEntry manifest = findManifestEntry(zf);
            if (manifest == null) {
                throw new IOException("No dim-theme.json found in " + zipFile.getName());
            }
            String manifestName = manifest.getName().replace('\\', '/');
            String prefix = manifestName.endsWith("dim-theme.json")
                    ? manifestName.substring(0, manifestName.length() - "dim-theme.json".length())
                    : "";
            String json = readEntryText(zf, manifest, MAX_JSON_BYTES);
            DimThemeModel model = DimThemeParser.parse(json);

            Map<String, byte[]> assets = new HashMap<>();
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (e.isDirectory()) continue;
                String name = e.getName().replace('\\', '/');
                if (name.contains("..") || name.startsWith("/")) continue;
                if (!prefix.isEmpty() && !name.startsWith(prefix)) continue;
                String rel = name.substring(prefix.length());
                if (rel.equals("dim-theme.json")) continue;
                if (!rel.startsWith("assets/") && !rel.equals("preview.png")) continue;
                int cap = rel.endsWith(".ttf") || rel.endsWith(".otf") ? MAX_FONT_BYTES : MAX_IMAGE_BYTES;
                if (e.getSize() > cap) continue;
                if (isSupportedAssetExt(rel)) {
                    assets.put(rel, readEntryBytes(zf, e, cap));
                }
            }
            return new LoadedPackage(model, zipFile.getAbsolutePath(), kind, assets);
        }
    }

    private static LoadedPackage loadFromDirectory(File dir) throws IOException {
        File manifest = new File(dir, "dim-theme.json");
        File base = dir;
        if (!manifest.isFile()) {
            File dimSub = new File(dir, "dim");
            manifest = new File(dimSub, "dim-theme.json");
            base = dimSub;
        }
        if (!manifest.isFile()) {
            throw new IOException("No dim-theme.json in directory " + dir.getAbsolutePath());
        }
        String json;
        try (InputStream is = new FileInputStream(manifest)) {
            json = new String(readAll(is, MAX_JSON_BYTES), StandardCharsets.UTF_8);
        }
        DimThemeModel model = DimThemeParser.parse(json);
        Map<String, byte[]> assets = new HashMap<>();
        File assetsDir = new File(base, "assets");
        if (assetsDir.isDirectory()) {
            collectDirAssets(assetsDir, "assets", assets);
        }
        return new LoadedPackage(model, dir.getAbsolutePath(), "dir", assets);
    }

    private static void collectDirAssets(File dir, String relPrefix, Map<String, byte[]> out) throws IOException {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File f : children) {
            if (f.isDirectory()) {
                collectDirAssets(f, relPrefix + "/" + f.getName(), out);
            } else {
                String rel = relPrefix + "/" + f.getName();
                if (!isSupportedAssetExt(rel)) continue;
                int cap = rel.endsWith(".ttf") || rel.endsWith(".otf") ? MAX_FONT_BYTES : MAX_IMAGE_BYTES;
                if (f.length() > cap) continue;
                try (InputStream is = new FileInputStream(f)) {
                    out.put(rel, readAll(is, cap));
                }
            }
        }
    }

    private static ZipEntry findManifestEntry(ZipFile zf) {
        ZipEntry rootEntry = zf.getEntry("dim-theme.json");
        if (rootEntry != null && !rootEntry.isDirectory()) {
            return rootEntry;
        }
        ZipEntry xtzEntry = zf.getEntry("dim/dim-theme.json");
        if (xtzEntry != null && !xtzEntry.isDirectory()) {
            return xtzEntry;
        }
        // Fallback: handle wrapped single top-level folder inside .dimtheme or .xtz
        Enumeration<? extends ZipEntry> entries = zf.entries();
        while (entries.hasMoreElements()) {
            ZipEntry e = entries.nextElement();
            if (e.isDirectory()) continue;
            String name = e.getName().replace('\\', '/');
            if (name.contains("..") || name.startsWith("/")) continue;
            if (name.endsWith("/dim/dim-theme.json") || name.endsWith("/dim-theme.json")) {
                return e;
            }
        }
        return null;
    }

    private static boolean isSupportedAssetExt(String rel) {
        String lower = rel.toLowerCase();
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".webp") || lower.endsWith(".ttf") || lower.endsWith(".otf");
    }

    private static String readEntryText(ZipFile zf, ZipEntry entry, int maxBytes) throws IOException {
        return new String(readEntryBytes(zf, entry, maxBytes), StandardCharsets.UTF_8);
    }

    private static byte[] readEntryBytes(ZipFile zf, ZipEntry entry, int maxBytes) throws IOException {
        try (InputStream is = zf.getInputStream(entry)) {
            return readAll(is, maxBytes);
        }
    }

    public static boolean extractAssetToFile(File source, String relPath, File destFile, long maxBytes) throws IOException {
        if (source == null || !source.exists() || destFile == null) {
            return false;
        }
        String safeRel = DimThemeParser.safeRelativeAssetPath(relPath);
        if (safeRel.isEmpty() || !safeRel.startsWith("assets/")) {
            return false;
        }
        File parent = destFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return false;
        }
        if (source.isDirectory()) {
            File cand = new File(source, safeRel);
            if (!cand.isFile()) {
                cand = new File(new File(source, "dim"), safeRel);
            }
            if (!cand.isFile() || cand.length() > maxBytes) {
                return false;
            }
            try (InputStream is = new FileInputStream(cand)) {
                copyToFile(is, destFile, maxBytes);
            }
            return true;
        }
        try (ZipFile zf = new ZipFile(source)) {
            ZipEntry manifest = findManifestEntry(zf);
            if (manifest == null) return false;
            String manifestName = manifest.getName().replace('\\', '/');
            String prefix = manifestName.endsWith("dim-theme.json")
                    ? manifestName.substring(0, manifestName.length() - "dim-theme.json".length())
                    : "";
            ZipEntry target = zf.getEntry(prefix + safeRel);
            if (target == null || target.isDirectory()) return false;
            if (target.getSize() > maxBytes) return false;
            try (InputStream is = zf.getInputStream(target)) {
                copyToFile(is, destFile, maxBytes);
            }
            return true;
        }
    }

    private static void copyToFile(InputStream is, File destFile, long maxBytes) throws IOException {
        File tmp = new File(destFile.getAbsolutePath() + ".tmp");
        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp)) {
            byte[] buf = new byte[16384];
            long total = 0L;
            int n;
            while ((n = is.read(buf)) >= 0) {
                total += n;
                if (total > maxBytes) {
                    throw new IOException("Asset exceeds max allowed bytes: " + maxBytes);
                }
                fos.write(buf, 0, n);
            }
        } catch (IOException e) {
            tmp.delete();
            throw e;
        }
        if (destFile.exists()) {
            destFile.delete();
        }
        if (!tmp.renameTo(destFile)) {
            tmp.delete();
            throw new IOException("Failed to finalize extracted asset");
        }
    }

    private static byte[] readAll(InputStream is, int maxBytes) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = is.read(buf)) >= 0) {
            total += n;
            if (total > maxBytes) {
                throw new IOException("Asset exceeds max allowed bytes: " + maxBytes);
            }
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}
