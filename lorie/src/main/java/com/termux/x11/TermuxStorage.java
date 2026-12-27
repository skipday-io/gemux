package com.termux.x11;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Storage scanner and safe cleaner for Termux caches and prunable artifacts.
 * Only whitelisted target IDs can be cleaned — arbitrary paths are never accepted.
 */
final class TermuxStorage {

    private static final class Target {
        final String id;
        final String name;
        final String category;
        final String description;
        final String[] paths;
        final boolean aptClean;
        final boolean safeTmp;

        Target(String id, String name, String category, String description, boolean aptClean, boolean safeTmp, String... paths) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.description = description;
            this.aptClean = aptClean;
            this.safeTmp = safeTmp;
            this.paths = paths;
        }
    }

    private static List<Target> buildTargets() {
        String home = TermuxBridge.homeDir();
        String prefix = TermuxBridge.prefixDir();
        List<Target> list = new ArrayList<>();

        // Build & Dev caches
        list.add(new Target("gradle_caches", "Gradle Build Caches", "BUILD",
                "Downloaded jars, transforms & build cache", false, false,
                home + "/.gradle/caches"));
        list.add(new Target("gradle_wrapper", "Gradle Wrapper Dists", "BUILD",
                "Cached Gradle distribution ZIPs & unpacks", false, false,
                home + "/.gradle/wrapper/dists"));
        list.add(new Target("gradle_daemon", "Gradle Daemon Logs", "BUILD",
                "Background Gradle daemon logs & registry", false, false,
                home + "/.gradle/daemon"));
        list.add(new Target("maven_repo", "Maven Local Repo", "BUILD",
                "Cached Maven dependencies (~/.m2/repository)", false, false,
                home + "/.m2/repository"));
        list.add(new Target("android_build_cache", "Android Build Cache", "BUILD",
                "Cached Android plugin build intermediates", false, false,
                home + "/.android/build-cache"));
        list.add(new Target("go_build_cache", "Go Build Cache", "BUILD",
                "Compiled Go packages (~/.cache/go-build)", false, false,
                home + "/.cache/go-build"));
        list.add(new Target("cargo_cache", "Cargo Registry Cache", "BUILD",
                "Downloaded Rust crate archives", false, false,
                home + "/.cargo/registry/cache"));
        list.add(new Target("ccache", "Compiler Cache (ccache)", "BUILD",
                "Cached C/C++ compilation objects", false, false,
                home + "/.ccache", home + "/.cache/ccache"));

        // Package manager caches
        list.add(new Target("pnpm_store", "pnpm Content Store", "PKG",
                "Global content-addressable pnpm store", false, false,
                home + "/.local/share/pnpm/store", home + "/.pnpm-store"));
        list.add(new Target("npm_cache", "npm Cache", "PKG",
                "Cached npm tarballs & metadata", false, false,
                home + "/.npm/_cacache", home + "/.cache/npm"));
        list.add(new Target("yarn_cache", "Yarn Cache", "PKG",
                "Cached Yarn package archives", false, false,
                home + "/.cache/yarn"));
        list.add(new Target("bun_cache", "Bun Install Cache", "PKG",
                "Cached Bun packages", false, false,
                home + "/.bun/install/cache"));
        list.add(new Target("pip_cache", "Python pip Cache", "PKG",
                "Downloaded Python wheels & HTTP cache", false, false,
                home + "/.cache/pip", home + "/.cache/pip-wheel"));
        list.add(new Target("apt_archives", "APT Package Cache", "PKG",
                "Downloaded .deb installers (apt-get clean)", true, false,
                prefix + "/var/cache/apt/archives"));

        // Browser & Desktop caches
        list.add(new Target("mozilla_cache", "Firefox Browser Cache", "BROWSER",
                "Cached web pages, scripts & media", false, false,
                home + "/.cache/mozilla"));
        list.add(new Target("chromium_cache", "Chromium Browser Cache", "BROWSER",
                "Cached web pages, scripts & media", false, false,
                home + "/.cache/chromium"));
        list.add(new Target("thumbnails_cache", "Desktop Thumbnails", "DESKTOP",
                "Thunar & X11 image/video thumbnails", false, false,
                home + "/.cache/thumbnails"));
        list.add(new Target("shader_cache", "GPU Shader Cache", "DESKTOP",
                "Compiled Mesa / OpenGL shaders", false, false,
                home + "/.cache/mesa_shader_cache", home + "/.cache/mesa_shader_cache_db"));
        list.add(new Target("fontconfig_cache", "Fontconfig Cache", "DESKTOP",
                "Font index cache (rebuilt on launch)", false, false,
                home + "/.cache/fontconfig"));

        // Temp & Logs
        list.add(new Target("pm2_logs", "PM2 Process Logs", "TEMP",
                "PM2 stdout/stderr log files", false, false,
                home + "/.pm2/logs"));
        list.add(new Target("termux_tmp", "Termux Temp Files", "TEMP",
                "Safe temp files (keeps active X11 & tmux sockets)", false, true,
                prefix + "/tmp"));

        return list;
    }

    private static boolean isProtectedTmpName(String name) {
        if (name == null || name.isEmpty()) return true;
        return name.equals(".X11-unix")
                || name.startsWith(".X") && name.endsWith("-lock")
                || name.startsWith("pulse-")
                || name.startsWith("tmux-")
                || name.startsWith("ssh-")
                || name.startsWith("gemux")
                || name.startsWith(".gemux");
    }

    private static long duBytes(File f, boolean excludeStorage, int timeoutMs) {
        if (f == null || !f.exists()) return 0L;
        String duBin = TermuxBridge.prefixDir() + "/bin/du";
        if (new File(duBin).canExecute()) {
            try {
                List<String> cmd = new ArrayList<>();
                cmd.add(duBin);
                cmd.add("-sb");
                if (excludeStorage) {
                    cmd.add("--exclude=storage");
                }
                cmd.add(f.getAbsolutePath());
                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.redirectErrorStream(false);
                Process p = pb.start();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                try (InputStream is = p.getInputStream()) {
                    int n;
                    while ((n = is.read(buf)) != -1) out.write(buf, 0, n);
                }
                if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                    p.destroyForcibly();
                } else {
                    String s = out.toString(StandardCharsets.UTF_8.name()).trim();
                    int tab = s.indexOf('\t');
                    if (tab <= 0) tab = s.indexOf(' ');
                    if (tab > 0) {
                        return Long.parseLong(s.substring(0, tab).trim());
                    }
                }
            } catch (Throwable ignored) {}
        }
        return walkSize(f, excludeStorage);
    }

    private static long walkSize(File f, boolean excludeStorage) {
        if (f == null || !f.exists()) return 0L;
        try {
            Path p = f.toPath();
            if (Files.isSymbolicLink(p)) return 0L;
            if (f.isFile()) return f.length();
            File[] kids = f.listFiles();
            if (kids == null) return 0L;
            long total = 0L;
            for (File k : kids) {
                if (excludeStorage && "storage".equals(k.getName())) continue;
                total += walkSize(k, false);
            }
            return total;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static long safeTmpSize(File tmpDir) {
        if (tmpDir == null || !tmpDir.isDirectory()) return 0L;
        File[] kids = tmpDir.listFiles();
        if (kids == null) return 0L;
        long total = 0L;
        for (File k : kids) {
            if (isProtectedTmpName(k.getName())) continue;
            try {
                Path p = k.toPath();
                if (Files.isSymbolicLink(p)) continue;
                if (!Files.isRegularFile(p) && !Files.isDirectory(p)) continue;
                total += duBytes(k, false, 3000);
            } catch (Throwable ignored) {}
        }
        return total;
    }

    private static long measureTarget(Target t) {
        if (t.safeTmp) {
            return safeTmpSize(new File(t.paths[0]));
        }
        if (t.aptClean) {
            File dir = new File(t.paths[0]);
            if (!dir.isDirectory()) return 0L;
            File[] kids = dir.listFiles();
            if (kids == null) return 0L;
            long total = 0L;
            for (File k : kids) {
                if ("lock".equals(k.getName())) continue;
                if (k.isFile() && k.getName().endsWith(".deb")) {
                    total += k.length();
                } else if (k.isDirectory() && "partial".equals(k.getName())) {
                    total += duBytes(k, false, 2000);
                }
            }
            return total;
        }
        long sum = 0L;
        for (String path : t.paths) {
            File f = new File(path);
            if (f.exists()) {
                sum += duBytes(f, false, 8000);
            }
        }
        return sum;
    }

    private static String primaryExistingPath(Target t) {
        String home = TermuxBridge.homeDir();
        String prefix = TermuxBridge.prefixDir();
        String chosen = t.paths[0];
        for (String path : t.paths) {
            if (new File(path).exists()) {
                chosen = path;
                break;
            }
        }
        if (chosen.startsWith(home)) return "~" + chosen.substring(home.length());
        if (chosen.startsWith(prefix)) return "$PREFIX" + chosen.substring(prefix.length());
        return chosen;
    }

    static JSONObject handleStorageScan(JSONObject req) throws Exception {
        String home = TermuxBridge.homeDir();
        String prefix = TermuxBridge.prefixDir();
        File homeFile = new File(home);
        File prefixFile = new File(prefix);

        long deviceTotal = homeFile.getTotalSpace();
        long deviceFree = homeFile.getUsableSpace();
        long homeBytes = duBytes(homeFile, true, 12000);
        long prefixBytes = duBytes(prefixFile, false, 12000);

        List<Target> targets = buildTargets();
        List<JSONObject> found = new ArrayList<>();
        for (Target t : targets) {
            long bytes = measureTarget(t);
            if (bytes <= 0L) continue;
            JSONObject obj = new JSONObject();
            obj.put("id", t.id);
            obj.put("name", t.name);
            obj.put("category", t.category);
            obj.put("path", primaryExistingPath(t));
            obj.put("description", t.description);
            obj.put("bytes", bytes);
            found.add(obj);
        }
        found.sort(Comparator.comparingLong((JSONObject o) -> o.optLong("bytes", 0L)).reversed());

        JSONArray arr = new JSONArray();
        for (JSONObject o : found) arr.put(o);

        JSONObject res = new JSONObject();
        res.put("ok", true);
        res.put("homeBytes", homeBytes);
        res.put("prefixBytes", prefixBytes);
        res.put("deviceTotalBytes", deviceTotal);
        res.put("deviceFreeBytes", deviceFree);
        res.put("items", arr);
        return res;
    }

    private static void deleteRecursiveNoFollow(File f) {
        if (f == null || !f.exists()) return;
        try {
            Path p = f.toPath();
            if (Files.isSymbolicLink(p)) {
                Files.deleteIfExists(p);
                return;
            }
            if (f.isDirectory()) {
                File[] kids = f.listFiles();
                if (kids != null) {
                    for (File k : kids) {
                        deleteRecursiveNoFollow(k);
                    }
                }
            }
            Files.deleteIfExists(p);
        } catch (Throwable ignored) {}
    }

    private static void deleteChildrenNoFollow(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            deleteRecursiveNoFollow(k);
        }
    }

    static JSONObject handleStorageClean(JSONObject req) throws Exception {
        JSONArray idsArr = req.optJSONArray("ids");
        if (idsArr == null || idsArr.length() == 0) {
            JSONObject err = new JSONObject();
            err.put("ok", false);
            err.put("error", "No storage items selected");
            return err;
        }
        Set<String> requested = new HashSet<>();
        for (int i = 0; i < idsArr.length(); i++) {
            String id = idsArr.optString(i, "").trim();
            if (!id.isEmpty()) requested.add(id);
        }

        Map<String, Target> map = new LinkedHashMap<>();
        for (Target t : buildTargets()) {
            map.put(t.id, t);
        }

        long freedBytes = 0L;
        JSONArray cleaned = new JSONArray();
        JSONArray errors = new JSONArray();

        for (String id : requested) {
            Target t = map.get(id);
            if (t == null) {
                errors.put("Unknown target: " + id);
                continue;
            }
            long before = measureTarget(t);
            try {
                if (t.aptClean) {
                    String aptGet = TermuxBridge.prefixDir() + "/bin/apt-get";
                    if (new File(aptGet).canExecute()) {
                        Process p = new ProcessBuilder(aptGet, "clean").start();
                        p.waitFor(15, TimeUnit.SECONDS);
                    }
                    File arch = new File(t.paths[0]);
                    File[] kids = arch.listFiles();
                    if (kids != null) {
                        for (File k : kids) {
                            if (k.isFile() && k.getName().endsWith(".deb")) {
                                k.delete();
                            } else if (k.isDirectory() && "partial".equals(k.getName())) {
                                deleteChildrenNoFollow(k);
                            }
                        }
                    }
                } else if (t.safeTmp) {
                    File tmpDir = new File(t.paths[0]);
                    File[] kids = tmpDir.listFiles();
                    if (kids != null) {
                        for (File k : kids) {
                            if (isProtectedTmpName(k.getName())) continue;
                            Path p = k.toPath();
                            if (Files.isSymbolicLink(p)) continue;
                            if (!Files.isRegularFile(p) && !Files.isDirectory(p)) continue;
                            deleteRecursiveNoFollow(k);
                        }
                    }
                } else {
                    for (String path : t.paths) {
                        File f = new File(path);
                        if (f.isDirectory()) {
                            deleteChildrenNoFollow(f);
                        } else if (f.exists()) {
                            deleteRecursiveNoFollow(f);
                        }
                    }
                }
                long after = measureTarget(t);
                freedBytes += Math.max(0L, before - after);
                cleaned.put(id);
            } catch (Throwable ex) {
                errors.put(id + ": " + (ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName()));
            }
        }

        JSONObject res = new JSONObject();
        res.put("ok", true);
        res.put("freedBytes", freedBytes);
        res.put("cleaned", cleaned);
        res.put("errors", errors);
        return res;
    }
}
