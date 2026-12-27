package com.termux.x11;

import android.app.AppOpsManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Enumeration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs inside CmdEntryPoint under Termux's UID.
 * Provides zero-daemon native Binder RPC for app launching, window management,
 * tmux inspection, and full Termux filesystem browsing.
 */
final class TermuxBridge {
    private static final String OPENBOX_RC = buildOpenboxRc(true);

    private static final String[] ICON_SIZES = {
            "256x256", "128x128", "96x96", "64x64", "48x48", "32x32"
    };
    private static final Pattern WIN_LINE =
            Pattern.compile("^(0x[0-9a-fA-F]+)\\s+(-?\\d+)\\s+(\\d+)\\s+(.*)$");
    private static final Pattern HEX_ID = Pattern.compile("^0x[0-9a-fA-F]+$");

    private static String envOr(String key, String fallback) {
        String v = System.getenv(key);
        return (v != null && !v.isEmpty()) ? v : fallback;
    }

    static String homeDir() {
        return envOr("HOME", "/data/data/com.termux/files/home");
    }

    static String prefixDir() {
        return envOr("PREFIX", "/data/data/com.termux/files/usr");
    }

    private static String displayName() {
        return envOr("DISPLAY", ":0");
    }

    static String handleRpc(String action, String payloadJson) {
        try {
            JSONObject req = (payloadJson != null && !payloadJson.trim().isEmpty())
                    ? new JSONObject(payloadJson)
                    : new JSONObject();

            switch (action == null ? "" : action) {
                case "status":
                    return handleStatus().toString();
                case "listApps":
                    return handleListApps().toString();
                case "launchApp":
                    return handleLaunchApp(req).toString();
                case "listWindows":
                    return handleListWindows().toString();
                case "focusWindow":
                    return handleFocusWindow(req).toString();
                case "closeWindow":
                    return handleWindowAction(req, "-ic").toString();
                case "listTmux":
                    return handleListTmux().toString();
                case "listDir":
                    return handleListDir(req).toString();
                case "readText":
                    return handleReadText(req).toString();
                case "writeText":
                    return handleWriteText(req).toString();
                case "mkdir":
                    return handleMkdir(req).toString();
                case "rename":
                    return handleRename(req).toString();
                case "delete":
                    return handleDelete(req).toString();
                case "openInTerminal":
                    return handleOpenInTerminal(req).toString();
                case "openInThunar":
                    return handleOpenInThunar(req).toString();
                case "statPath":
                    return handleStatPath(req).toString();
                case "copyPath":
                    return handleCopyPath(req).toString();
                case "movePath":
                    return handleMovePath(req).toString();
                case "listArchive":
                    return handleListArchive(req).toString();
                case "extractArchive":
                    return handleExtractArchive(req).toString();
                case "compressZip":
                    return handleCompressZip(req).toString();
                case "searchFiles":
                    return handleSearchFiles(req).toString();
                case "readHex":
                    return handleReadHex(req).toString();
                case "zcryptEncrypt":
                    return Zcrypt.encryptPaths(req.getJSONArray("paths"), req.optString("password", "")).toString();
                case "zcryptDecrypt":
                    return Zcrypt.decryptPaths(req.getJSONArray("paths"), req.optString("password", "")).toString();
                case "zcryptPeek":
                    return Zcrypt.peekFile(req.optString("path", ""), req.optString("password", "")).toString();
                case "zcryptWipePeek":
                    return Zcrypt.wipePeek(req.optString("path", "")).toString();
                case "setX11Theme":
                    return handleSetX11Theme(req).toString();
                case "setMobileMode":
                    return handleSetMobileMode(req).toString();
                case "pkgCatalog":
                    return TermuxPackages.handlePkgCatalog(req).toString();
                case "pkgJobStart":
                    return TermuxPackages.handlePkgJobStart(req).toString();
                case "pkgJobPoll":
                    return TermuxPackages.handlePkgJobPoll(req).toString();
                case "pkgJobCancel":
                    return TermuxPackages.handlePkgJobCancel(req).toString();
                case "pkgBinary":
                    return TermuxPackages.handlePkgBinary(req).toString();
                case "storageScan":
                    return TermuxStorage.handleStorageScan(req).toString();
                case "storageClean":
                    return TermuxStorage.handleStorageClean(req).toString();
                default:
                    return err("Unknown action: " + action).toString();
            }
        } catch (Throwable t) {
            return err(t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName()).toString();
        }
    }

    static byte[] readFileBytes(String path, int maxBytes) {
        if (path == null || path.isEmpty()) return null;
        int cap = Math.max(1, Math.min(maxBytes > 0 ? maxBytes : 1024 * 1024, 2 * 1024 * 1024));
        File file = new File(path);
        if (!file.isFile() || !file.canRead()) return null;
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = fis.read(buf, 0, Math.min(buf.length, cap - total))) > 0) {
                out.write(buf, 0, n);
                total += n;
                if (total >= cap) break;
            }
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    private static JSONObject ok() throws Exception {
        JSONObject o = new JSONObject();
        o.put("ok", true);
        return o;
    }

    private static JSONObject err(String msg) {
        JSONObject o = new JSONObject();
        try {
            o.put("ok", false);
            o.put("error", msg == null ? "Unknown error" : msg);
        } catch (Exception ignored) {}
        return o;
    }

    private static boolean cmdExists(String bin) {
        File direct = new File(prefixDir() + "/bin/" + bin);
        if (direct.canExecute()) return true;
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String p : pathEnv.split(":")) {
                if (new File(p, bin).canExecute()) return true;
            }
        }
        return false;
    }

    private static String runCmd(int timeoutMs, String... cmd) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        Map<String, String> env = pb.environment();
        env.put("HOME", homeDir());
        env.put("PREFIX", prefixDir());
        env.put("DISPLAY", displayName());
        if (sMobileMode) {
            env.put("QT_QUICK_CONTROLS_MOBILE", "1");
            env.put("QT_AUTO_SCREEN_SCALE_FACTOR", "1");
            env.put("GTK_OVERLAY_SCROLLING", "1");
            env.put("GDK_CORE_DEVICE_EVENTS", "1");
            env.put("MOZ_USE_XINPUT2", "1");
        }
        String curPath = env.get("PATH");
        String prefixBin = prefixDir() + "/bin";
        if (curPath == null || !curPath.contains(prefixBin)) {
            env.put("PATH", prefixBin + ":" + (curPath != null ? curPath : "/system/bin"));
        }
        pb.redirectErrorStream(true);
        Process p = pb.start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thread reader = new Thread(() -> {
            try {
                byte[] buf = new byte[4096];
                int n;
                while ((n = p.getInputStream().read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            } catch (Throwable ignored) {}
        });
        reader.start();
        boolean finished = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
        if (!finished) {
            p.destroyForcibly();
            throw new RuntimeException("Command timed out");
        }
        reader.join(500);
        return out.toString("UTF-8");
    }

    private static boolean isProcessRunning(String exactName) {
        try {
            Process p = new ProcessBuilder(prefixDir() + "/bin/pgrep", "-x", exactName).start();
            return p.waitFor(1500, TimeUnit.MILLISECONDS) && p.exitValue() == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void ensureWindowManager() {
        try {
            if (isProcessRunning("openbox") || isProcessRunning("matchbox-window-manager")) {
                return;
            }
            if (cmdExists("openbox")) {
                File cfgDir = new File(homeDir(), ".config/tgui");
                if (!cfgDir.exists()) cfgDir.mkdirs();
                File rc = new File(cfgDir, "openbox-rc.xml");
                if (!rc.exists()) {
                    try (FileOutputStream fos = new FileOutputStream(rc)) {
                        fos.write(buildOpenboxRc(true).getBytes(StandardCharsets.UTF_8));
                    }
                }
                spawnDetached(Arrays.asList(prefixDir() + "/bin/openbox", "--config-file", rc.getAbsolutePath()), homeDir());
                Thread.sleep(250);
            } else if (cmdExists("matchbox-window-manager")) {
                spawnDetached(Arrays.asList(prefixDir() + "/bin/matchbox-window-manager", "-use_titlebar", "no"), homeDir());
                Thread.sleep(250);
            }
        } catch (Throwable ignored) {}
    }

    private static void spawnDetached(List<String> cmd, String cwd) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        File dir = new File(cwd != null && !cwd.isEmpty() ? cwd : homeDir());
        if (dir.isDirectory()) pb.directory(dir);
        Map<String, String> env = pb.environment();
        env.put("HOME", homeDir());
        env.put("PREFIX", prefixDir());
        env.put("DISPLAY", displayName());
        env.put("GDK_BACKEND", "x11");
        env.put("QT_QPA_PLATFORM", "xcb");
        // Propagate GEMUX light/dark theme to GTK3/GTK4/libadwaita apps
        env.put("GTK_THEME", sDarkTheme ? "Adwaita:dark" : "Adwaita");
        env.put("GTK_APPLICATION_PREFER_DARK_THEME", sDarkTheme ? "1" : "0");
        env.put("ADW_DEBUG_COLOR_SCHEME", sDarkTheme ? "prefer-dark" : "default");
        if (sMobileMode) {
            env.put("QT_QUICK_CONTROLS_MOBILE", "1");
            env.put("QT_AUTO_SCREEN_SCALE_FACTOR", "1");
            env.put("GTK_OVERLAY_SCROLLING", "1");
            env.put("GDK_CORE_DEVICE_EVENTS", "1");
            env.put("MOZ_USE_XINPUT2", "1");
        }
        if (!cmd.isEmpty()) {
            String binLower = cmd.get(0).toLowerCase(Locale.ROOT);
            if (binLower.contains("firefox") || binLower.contains("librewolf") || binLower.contains("waterfox")) {
                // Force software GL/WebRender on Termux-X11 (prevents blank black window when EGL/DRI3 is absent)
                env.put("LIBGL_ALWAYS_SOFTWARE", "1");
                env.put("MOZ_X11_EGL", "0");
                env.put("MOZ_ACCELERATED", "0");
                env.put("MOZ_DISABLE_CONTENT_SANDBOX", "1");
                env.put("MOZ_DISABLE_RDD_SANDBOX", "1");
                env.put("MOZ_FAKE_NO_SANDBOX", "1");
            }
        }
        String curPath = env.get("PATH");
        String prefixBin = prefixDir() + "/bin";
        if (curPath == null || !curPath.contains(prefixBin)) {
            env.put("PATH", prefixBin + ":" + (curPath != null ? curPath : "/system/bin"));
        }
        File devNull = new File("/dev/null");
        pb.redirectInput(devNull);
        pb.redirectOutput(devNull);
        pb.redirectError(devNull);
        pb.start();
    }

    private static JSONObject handleStatus() throws Exception {
        ensureWindowManager();
        JSONObject res = ok();
        res.put("home", homeDir());
        res.put("prefix", prefixDir());
        res.put("display", displayName());
        res.put("openboxRunning", isProcessRunning("openbox"));
        res.put("matchboxRunning", isProcessRunning("matchbox-window-manager"));
        res.put("wmctrlAvailable", cmdExists("wmctrl"));
        res.put("tmuxAvailable", cmdExists("tmux"));
        res.put("terminalAvailable", cmdExists("xfce4-terminal"));
        res.put("thunarAvailable", cmdExists("thunar"));
        res.put("termuxDrawOverApps", checkTermuxDrawOverApps());
        res.put("bridgeApkPath", envOr("CLASSPATH", ""));

        // Read MemTotal / MemAvailable from /proc/meminfo
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream("/proc/meminfo")))) {
            long totalKb = 0, availKb = 0;
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("MemTotal:")) totalKb = parseKb(line);
                else if (line.startsWith("MemAvailable:")) availKb = parseKb(line);
            }
            res.put("memTotalMb", totalKb / 1024);
            res.put("memUsedMb", Math.max(0, (totalKb - availKb) / 1024));
        } catch (Throwable ignored) {}

        return res;
    }

    private static boolean checkTermuxDrawOverApps() {
        try {
            Context ctx = CmdEntryPoint.ctx;
            if (ctx == null) return false;
            AppOpsManager appOps = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            int uid = Os.getuid();
            int mode;
            if (Build.VERSION.SDK_INT >= 29) {
                mode = appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, "com.termux");
            } else {
                //noinspection deprecation
                mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, "com.termux");
            }
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static long parseKb(String line) {
        String[] parts = line.trim().split("\\s+");
        if (parts.length >= 2) {
            try { return Long.parseLong(parts[1]); } catch (NumberFormatException ignored) {}
        }
        return 0;
    }

    private static JSONObject handleListApps() throws Exception {
        String[] dirs = {
                homeDir() + "/.local/share/applications",
                prefixDir() + "/share/applications"
        };
        Set<String> seen = new HashSet<>();
        List<JSONObject> apps = new ArrayList<>();

        for (String dirPath : dirs) {
            File dir = new File(dirPath);
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!f.isFile() || !f.getName().endsWith(".desktop")) continue;
                String id = f.getName().substring(0, f.getName().length() - ".desktop".length());
                if (seen.contains(id)) continue;
                JSONObject app = parseDesktop(id, f);
                if (app != null) {
                    seen.add(id);
                    apps.add(app);
                }
            }
        }

        apps.sort(Comparator.comparing(a -> a.optString("name", "").toLowerCase(Locale.ROOT)));
        JSONArray arr = new JSONArray();
        for (JSONObject a : apps) arr.put(a);

        JSONObject res = ok();
        res.put("apps", arr);
        return res;
    }

    private static JSONObject parseDesktop(String id, File file) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            boolean inEntry = false;
            Map<String, String> map = new HashMap<>();
            String line;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                if (t.isEmpty() || t.startsWith("#")) continue;
                if (t.startsWith("[") && t.endsWith("]")) {
                    inEntry = "[Desktop Entry]".equals(t);
                    continue;
                }
                if (!inEntry) continue;
                int eq = t.indexOf('=');
                if (eq <= 0) continue;
                String k = t.substring(0, eq).trim();
                String v = t.substring(eq + 1).trim();
                if (!map.containsKey(k)) map.put(k, v);
            }
            if (!"Application".equals(map.get("Type"))) return null;
            if ("true".equalsIgnoreCase(map.get("NoDisplay")) || "true".equalsIgnoreCase(map.get("Hidden"))) return null;
            String name = map.get("Name");
            String exec = map.get("Exec");
            if (name == null || exec == null || name.isEmpty() || exec.isEmpty()) return null;

            String cleanExec = exec.replaceAll("%[fFuUdDnNickvm]", "").replaceAll("\\s+", " ").trim();
            if (cleanExec.isEmpty()) return null;

            String iconName = map.get("Icon");
            String iconPath = resolveIconPath(iconName);
            String cats = map.get("Categories");
            String primaryCat = "Other";
            if (cats != null && !cats.isEmpty()) {
                for (String c : cats.split(";")) {
                    String ct = c.trim();
                    if (!ct.isEmpty()) {
                        primaryCat = ct;
                        break;
                    }
                }
            }

            JSONObject obj = new JSONObject();
            obj.put("id", id);
            obj.put("name", name);
            obj.put("comment", map.containsKey("Comment") ? map.get("Comment") : (map.containsKey("GenericName") ? map.get("GenericName") : ""));
            obj.put("exec", cleanExec);
            obj.put("iconPath", iconPath != null ? iconPath : "");
            obj.put("category", primaryCat);
            obj.put("terminal", "true".equalsIgnoreCase(map.get("Terminal")));
            return obj;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String resolveIconPath(String iconName) {
        if (iconName == null || iconName.isEmpty()) return null;
        if (iconName.startsWith("/")) {
            File f = new File(iconName);
            if (f.isFile() && isRasterImage(f.getName())) return f.getAbsolutePath();
            return null;
        }
        String[] roots = {
                homeDir() + "/.local/share/icons/hicolor",
                prefixDir() + "/share/icons/hicolor",
                prefixDir() + "/share/icons/Adwaita",
                prefixDir() + "/share/pixmaps"
        };
        String[] exts = {".png", ".webp", ".jpg"};
        for (String root : roots) {
            for (String ext : exts) {
                File direct = new File(root, iconName + ext);
                if (direct.isFile()) return direct.getAbsolutePath();
            }
            for (String size : ICON_SIZES) {
                for (String ext : exts) {
                    File f = new File(root + "/" + size + "/apps/" + iconName + ext);
                    if (f.isFile()) return f.getAbsolutePath();
                }
            }
        }
        return null;
    }

    private static boolean isRasterImage(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        return low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".webp");
    }

    private static List<String> splitCommand(String cmdLine) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        char quote = 0;
        for (int i = 0; i < cmdLine.length(); i++) {
            char ch = cmdLine.charAt(i);
            if (quote != 0) {
                if (ch == quote) quote = 0;
                else cur.append(ch);
            } else if (ch == '"' || ch == '\'') {
                quote = ch;
            } else if (Character.isWhitespace(ch)) {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
            } else {
                cur.append(ch);
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static JSONObject handleLaunchApp(JSONObject req) throws Exception {
        String id = req.optString("id", "");
        if (id.isEmpty()) return err("Missing app id");
        JSONObject appsRes = handleListApps();
        JSONArray apps = appsRes.getJSONArray("apps");
        JSONObject found = null;
        for (int i = 0; i < apps.length(); i++) {
            JSONObject a = apps.getJSONObject(i);
            if (id.equals(a.getString("id"))) {
                found = a;
                break;
            }
        }
        if (found == null) return err("App not found: " + id);

        ensureWindowManager();
        List<String> tokens = new ArrayList<>(splitCommand(found.getString("exec")));
        if (tokens.isEmpty()) return err("Empty Exec command");
        String binLower = tokens.get(0).toLowerCase(Locale.ROOT);
        boolean isChromiumLike = binLower.contains("chromium") || binLower.contains("chrome")
                || binLower.contains("electron") || binLower.endsWith("/code") || binLower.equals("code");
        if (sMobileMode && isChromiumLike && !tokens.contains("--touch-events=enabled")) {
            tokens.add("--touch-events=enabled");
        }
        if (sDarkTheme && isChromiumLike && !tokens.contains("--force-dark-mode")) {
            tokens.add("--force-dark-mode");
        }
        spawnDetached(tokens, homeDir());

        JSONObject res = ok();
        res.put("launched", found.getString("name"));
        return res;
    }

    private static String normalizeWinId(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.isEmpty()) return "";
        try {
            long val = t.startsWith("0x") || t.startsWith("0X")
                    ? Long.parseUnsignedLong(t.substring(2), 16)
                    : Long.parseUnsignedLong(t, 10);
            if (val == 0L) return "";
            return "0x" + Long.toHexString(val);
        } catch (Throwable ignored) {
            return t.toLowerCase(Locale.ROOT);
        }
    }

    private static String extractXpropQuoted(String line) {
        int q1 = line.indexOf('"');
        int q2 = line.lastIndexOf('"');
        if (q1 >= 0 && q2 > q1) {
            return line.substring(q1 + 1, q2).replace("\\\"", "\"").trim();
        }
        return "";
    }

    private static JSONObject handleListWindows() throws Exception {
        JSONObject res = ok();
        JSONArray arr = new JSONArray();
        boolean hasXprop = cmdExists("xprop");
        boolean hasXdotool = cmdExists("xdotool");
        boolean hasWmctrl = cmdExists("wmctrl");
        if (!hasXprop && !hasXdotool && !hasWmctrl) {
            res.put("available", false);
            res.put("windows", arr);
            return res;
        }
        res.put("available", true);
        java.util.LinkedHashSet<String> seenIds = new java.util.LinkedHashSet<>();

        // 1. Primary: EWMH _NET_CLIENT_LIST via xprop (reliable for Thunar/GTK/Qt under Openbox
        //    where wmctrl -lp can return empty output).
        if (hasXprop) {
            try {
                String out = runCmd(2000, prefixDir() + "/bin/xprop", "-root", "_NET_CLIENT_LIST");
                Matcher m = Pattern.compile("(0x[0-9a-fA-F]+)").matcher(out);
                while (m.find()) {
                    String wid = normalizeWinId(m.group(1));
                    if (wid.isEmpty() || !seenIds.add(wid)) continue;
                    String title = "";
                    int pid = 0;
                    boolean skipType = false;
                    try {
                        String props = runCmd(1500, prefixDir() + "/bin/xprop", "-id", wid,
                                "_NET_WM_WINDOW_TYPE", "_NET_WM_NAME", "WM_NAME", "_NET_WM_PID");
                        String netName = "";
                        String wmName = "";
                        for (String pl : props.split("\\r?\\n")) {
                            if (pl.startsWith("_NET_WM_WINDOW_TYPE")) {
                                if (pl.contains("_NET_WM_WINDOW_TYPE_DESKTOP")
                                        || pl.contains("_NET_WM_WINDOW_TYPE_DOCK")) {
                                    skipType = true;
                                }
                            } else if (pl.startsWith("_NET_WM_NAME")) {
                                netName = extractXpropQuoted(pl);
                            } else if (pl.startsWith("WM_NAME")) {
                                wmName = extractXpropQuoted(pl);
                            } else if (pl.startsWith("_NET_WM_PID")) {
                                Matcher pm = Pattern.compile("=\\s*(\\d+)").matcher(pl);
                                if (pm.find()) pid = Integer.parseInt(pm.group(1));
                            }
                        }
                        title = !netName.isEmpty() ? netName : wmName;
                    } catch (Throwable ignored) {}
                    if (skipType) continue;
                    if (title.isEmpty() && hasXdotool) {
                        try { title = runCmd(1000, prefixDir() + "/bin/xdotool", "getwindowname", wid).trim(); } catch (Throwable ignored) {}
                    }
                    JSONObject w = new JSONObject();
                    w.put("id", wid);
                    w.put("desktop", 0);
                    w.put("pid", pid);
                    w.put("title", !title.isEmpty() ? title : "Untitled");
                    arr.put(w);
                }
            } catch (Throwable ignored) {}
        }

        // 2. Secondary: wmctrl -lp for any windows not already captured
        if (hasWmctrl) {
            try {
                String localHost = "";
                try { localHost = java.net.InetAddress.getLocalHost().getHostName(); } catch (Throwable ignored) {}
                String out = runCmd(2500, prefixDir() + "/bin/wmctrl", "-lp");
                for (String line : out.split("\\r?\\n")) {
                    Matcher m = WIN_LINE.matcher(line.trim());
                    if (m.matches()) {
                        String wid = normalizeWinId(m.group(1));
                        if (wid.isEmpty() || !seenIds.add(wid)) continue;
                        String rest = m.group(4) != null ? m.group(4).trim() : "";
                        String title = rest;
                        int sp = rest.indexOf(' ');
                        if (sp > 0) {
                            String first = rest.substring(0, sp);
                            if ("N/A".equals(first) || "localhost".equalsIgnoreCase(first)
                                    || (!localHost.isEmpty() && localHost.equalsIgnoreCase(first))) {
                                title = rest.substring(sp + 1).trim();
                            }
                        }
                        if (title.isEmpty() && hasXdotool) {
                            try { title = runCmd(1000, prefixDir() + "/bin/xdotool", "getwindowname", wid).trim(); } catch (Throwable ignored) {}
                        }
                        JSONObject w = new JSONObject();
                        w.put("id", wid);
                        w.put("desktop", Integer.parseInt(m.group(2)));
                        w.put("pid", Integer.parseInt(m.group(3)));
                        w.put("title", !title.isEmpty() ? title : "Untitled");
                        arr.put(w);
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 3. Tertiary fallback: xdotool visible named windows if both EWMH list & wmctrl returned none
        if (arr.length() == 0 && hasXdotool) {
            try {
                String out = runCmd(2000, prefixDir() + "/bin/xdotool", "search", "--onlyvisible", "--name", ".");
                for (String line : out.split("\\r?\\n")) {
                    String wid = normalizeWinId(line);
                    if (wid.isEmpty() || !seenIds.add(wid)) continue;
                    String title = "";
                    try { title = runCmd(1000, prefixDir() + "/bin/xdotool", "getwindowname", wid).trim(); } catch (Throwable ignored) {}
                    if (title.isEmpty()) continue;
                    JSONObject w = new JSONObject();
                    w.put("id", wid);
                    w.put("desktop", 0);
                    w.put("pid", 0);
                    w.put("title", title);
                    arr.put(w);
                }
            } catch (Throwable ignored) {}
        }

        String activeId = "";
        try {
            if (hasXprop) {
                String out = runCmd(1500, prefixDir() + "/bin/xprop", "-root", "_NET_ACTIVE_WINDOW");
                Matcher am = Pattern.compile("(0x[0-9a-fA-F]+)").matcher(out);
                if (am.find()) activeId = normalizeWinId(am.group(1));
            } else if (hasXdotool) {
                String out = runCmd(1500, prefixDir() + "/bin/xdotool", "getactivewindow").trim();
                if (!out.isEmpty()) activeId = normalizeWinId(out);
            }
        } catch (Throwable ignored) {}
        res.put("activeId", activeId);
        res.put("windows", arr);
        return res;
    }

    private static JSONObject handleFocusWindow(JSONObject req) throws Exception {
        String id = req.optString("id", "");
        if (!HEX_ID.matcher(id).matches()) return err("Invalid window id");
        // 1. Ensure window is not iconified/hidden
        if (cmdExists("wmctrl")) {
            try { runCmd(1500, prefixDir() + "/bin/wmctrl", "-i", "-r", id, "-b", "remove,hidden"); } catch (Throwable ignored) {}
        }
        // 2. Map, raise, and activate via xdotool (reliable under Openbox even for maximized windows)
        if (cmdExists("xdotool")) {
            try { runCmd(1500, prefixDir() + "/bin/xdotool", "windowmap", id); } catch (Throwable ignored) {}
            try { runCmd(1500, prefixDir() + "/bin/xdotool", "windowraise", id); } catch (Throwable ignored) {}
            try { runCmd(1500, prefixDir() + "/bin/xdotool", "windowactivate", "--sync", id); } catch (Throwable ignored) {}
        }
        // 3. Also bring to current desktop & activate via wmctrl
        if (cmdExists("wmctrl")) {
            try { runCmd(1500, prefixDir() + "/bin/wmctrl", "-i", "-R", id); } catch (Throwable ignored) {}
            try { runCmd(1500, prefixDir() + "/bin/wmctrl", "-i", "-a", id); } catch (Throwable ignored) {}
        }
        return ok();
    }

    private static JSONObject handleWindowAction(JSONObject req, String flag) throws Exception {
        String id = req.optString("id", "");
        if (!HEX_ID.matcher(id).matches()) return err("Invalid window id");
        if ("-ic".equals(flag) && cmdExists("xdotool")) {
            try { runCmd(2000, prefixDir() + "/bin/xdotool", "windowclose", id); } catch (Throwable ignored) {}
        }
        if (cmdExists("wmctrl")) {
            try { runCmd(2500, prefixDir() + "/bin/wmctrl", flag, id); } catch (Throwable ignored) {}
        }
        return ok();
    }

    private static JSONObject handleListTmux() throws Exception {
        JSONObject res = ok();
        JSONArray arr = new JSONArray();
        if (!cmdExists("tmux")) {
            res.put("available", false);
            res.put("sessions", arr);
            return res;
        }
        res.put("available", true);
        try {
            String out = runCmd(2000, prefixDir() + "/bin/tmux", "list-sessions", "-F", "#{session_name}\t#{session_windows}\t#{session_attached}");
            for (String line : out.split("\\r?\\n")) {
                String t = line.trim();
                if (t.isEmpty() || t.startsWith("no server") || t.startsWith("error")) continue;
                String[] p = t.split("\t");
                if (p.length >= 2) {
                    JSONObject s = new JSONObject();
                    s.put("name", p[0]);
                    s.put("windows", p[1]);
                    s.put("attached", p.length >= 3 && !"0".equals(p[2]));
                    arr.put(s);
                }
            }
        } catch (Throwable ignored) {}
        res.put("sessions", arr);
        return res;
    }

    private static final ExecutorService STAT_POOL = Executors.newFixedThreadPool(4);

    private static final class FastEntry {
        final String name;
        final String nameLower;
        final String fullPath;
        final boolean isDir;
        final long size;
        final long modified;
        final boolean readable;
        final boolean writable;
        final String ext;
        final boolean isZcrypt;

        FastEntry(String name, String fullPath, boolean isDir, long size, long modified, boolean readable, boolean writable) {
            this.name = name;
            this.nameLower = name.toLowerCase(Locale.ROOT);
            this.fullPath = fullPath;
            this.isDir = isDir;
            this.size = size;
            this.modified = modified;
            this.readable = readable;
            this.writable = writable;
            int dot = name.lastIndexOf('.');
            this.ext = (!isDir && dot > 0 && dot < name.length() - 1)
                    ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
            // Zero-I/O pattern check only; actual header verification happens on decrypt
            this.isZcrypt = !isDir && looksLikeZcryptName(name);
        }
    }

    private static FastEntry statOne(String baseDir, String name) {
        String full = baseDir.equals("/") ? ("/" + name) : (baseDir + "/" + name);
        try {
            StructStat st;
            try {
                st = Os.stat(full);
            } catch (Throwable brokenLink) {
                st = Os.lstat(full);
            }
            boolean isDir = OsConstants.S_ISDIR(st.st_mode);
            long size = isDir ? 0L : st.st_size;
            long modified = st.st_mtime * 1000L;
            boolean readable = (st.st_mode & 0444) != 0;
            boolean writable = (st.st_mode & 0222) != 0;
            return new FastEntry(name, full, isDir, size, modified, readable, writable);
        } catch (Throwable t) {
            File f = new File(full);
            boolean isDir = f.isDirectory();
            return new FastEntry(name, full, isDir, isDir ? 0L : f.length(), f.lastModified(), true, true);
        }
    }

    private static JSONObject handleListDir(JSONObject req) throws Exception {
        long t0 = System.nanoTime();
        String reqPath = req.optString("path", "");
        boolean showHidden = req.optBoolean("showHidden", false);
        long cachedMtime = req.optLong("cachedMtime", -1L);
        File dir = new File(reqPath.isEmpty() ? homeDir() : reqPath);
        if (!dir.exists() || !dir.isDirectory()) {
            return err("Directory not accessible: " + dir.getAbsolutePath());
        }
        File canonical;
        try { canonical = dir.getCanonicalFile(); } catch (Throwable t) { canonical = dir.getAbsoluteFile(); }
        final String canonPath = canonical.getAbsolutePath();
        final String parentPath = canonical.getParent() != null ? canonical.getParent() : "";

        long dirMtime = 0L;
        try {
            dirMtime = Os.stat(canonPath).st_mtime * 1000L;
        } catch (Throwable ignored) {
            dirMtime = canonical.lastModified();
        }

        if (cachedMtime > 0L && dirMtime > 0L && dirMtime == cachedMtime) {
            JSONObject res = ok();
            res.put("unchanged", true);
            res.put("path", canonPath);
            res.put("parent", parentPath);
            res.put("dirMtime", dirMtime);
            res.put("home", homeDir());
            res.put("prefix", prefixDir());
            res.put("elapsedMs", (System.nanoTime() - t0) / 1_000_000L);
            return res;
        }

        String[] rawNames = canonical.list();
        List<String> names = new ArrayList<>(rawNames != null ? rawNames.length : 0);
        if (rawNames != null) {
            for (String n : rawNames) {
                if (!showHidden && n.startsWith(".")) continue;
                names.add(n);
            }
        }

        List<FastEntry> rows = new ArrayList<>(names.size());
        if (names.size() > 32) {
            int chunks = 4;
            int chunkSize = (names.size() + chunks - 1) / chunks;
            List<Future<List<FastEntry>>> futures = new ArrayList<>(chunks);
            for (int start = 0; start < names.size(); start += chunkSize) {
                final int s = start;
                final int e = Math.min(names.size(), start + chunkSize);
                futures.add(STAT_POOL.submit(() -> {
                    List<FastEntry> part = new ArrayList<>(e - s);
                    for (int i = s; i < e; i++) {
                        part.add(statOne(canonPath, names.get(i)));
                    }
                    return part;
                }));
            }
            for (Future<List<FastEntry>> fut : futures) {
                rows.addAll(fut.get());
            }
        } else {
            for (String n : names) {
                rows.add(statOne(canonPath, n));
            }
        }

        rows.sort((a, b) -> {
            if (a.isDir != b.isDir) return a.isDir ? -1 : 1;
            return a.nameLower.compareTo(b.nameLower);
        });

        JSONArray entries = new JSONArray();
        for (FastEntry row : rows) {
            JSONObject item = new JSONObject();
            item.put("name", row.name);
            item.put("path", row.fullPath);
            item.put("isDir", row.isDir);
            item.put("size", row.size);
            item.put("modified", row.modified);
            item.put("readable", row.readable);
            item.put("writable", row.writable);
            item.put("ext", row.ext);
            item.put("isZcrypt", row.isZcrypt);
            entries.put(item);
        }

        JSONObject res = ok();
        res.put("unchanged", false);
        res.put("path", canonPath);
        res.put("parent", parentPath);
        res.put("dirMtime", dirMtime);
        res.put("home", homeDir());
        res.put("prefix", prefixDir());
        res.put("elapsedMs", (System.nanoTime() - t0) / 1_000_000L);
        res.put("entries", entries);
        return res;
    }

    private static JSONObject handleReadText(JSONObject req) throws Exception {
        String path = req.optString("path", "");
        File f = new File(path);
        if (!f.isFile() || !f.canRead()) return err("Cannot read file");
        long max = 512 * 1024;
        boolean truncated = f.length() > max;
        byte[] data = readFileBytes(path, (int) Math.min(f.length(), max));
        if (data == null) return err("Failed to read file");
        JSONObject res = ok();
        res.put("path", f.getAbsolutePath());
        res.put("name", f.getName());
        res.put("size", f.length());
        res.put("truncated", truncated);
        res.put("writable", f.canWrite());
        res.put("content", new String(data, StandardCharsets.UTF_8));
        return res;
    }

    private static JSONObject handleWriteText(JSONObject req) throws Exception {
        String path = req.optString("path", "");
        String content = req.optString("content", "");
        if (path.isEmpty()) return err("Missing path");
        File f = new File(path);
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
        JSONObject res = ok();
        res.put("path", f.getAbsolutePath());
        res.put("size", f.length());
        return res;
    }

    private static JSONObject handleMkdir(JSONObject req) throws Exception {
        String path = req.optString("path", "");
        if (path.isEmpty()) return err("Missing path");
        File f = new File(path);
        if (!f.mkdirs() && !f.isDirectory()) return err("Failed to create folder");
        return ok();
    }

    private static JSONObject handleRename(JSONObject req) throws Exception {
        String from = req.optString("from", "");
        String to = req.optString("to", "");
        if (from.isEmpty() || to.isEmpty()) return err("Missing paths");
        File src = new File(from);
        File dst = new File(to);
        if (!src.exists()) return err("Source not found");
        if (!src.renameTo(dst)) return err("Rename failed");
        return ok();
    }

    private static boolean isSymlink(File f) {
        try {
            return Files.isSymbolicLink(f.toPath());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static JSONObject handleDelete(JSONObject req) throws Exception {
        String path = req.optString("path", "");
        if (path.isEmpty()) return err("Missing path");
        File target = new File(path);
        // CRITICAL: Never follow symlinks on delete — only unlink the symlink itself!
        if (isSymlink(target)) {
            if (!Files.deleteIfExists(target.toPath())) return err("Delete symlink failed");
            return ok();
        }
        String canonical = target.getCanonicalPath();
        // Safety guard against wiping home/prefix/root/storage roots
        if (canonical.equals("/")
                || canonical.equals(homeDir())
                || canonical.equals(homeDir() + "/storage")
                || canonical.equals(prefixDir())
                || canonical.equals("/sdcard")
                || canonical.equals("/storage/emulated/0")
                || canonical.equals("/storage/emulated/0/Download")
                || canonical.equals("/storage/emulated/0/DCIM")
                || canonical.equals("/storage/emulated/0/Pictures")
                || canonical.equals("/storage/emulated/0/Documents")) {
            return err("Protected directory cannot be deleted");
        }
        if (!deleteRecursive(target)) return err("Delete failed");
        return ok();
    }

    private static boolean deleteRecursive(File f) {
        // CRITICAL: Never recurse into symlinks — unlink the symlink itself only
        if (isSymlink(f)) {
            try {
                return Files.deleteIfExists(f.toPath());
            } catch (Throwable t) {
                return f.delete();
            }
        }
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) {
                    if (!deleteRecursive(c)) return false;
                }
            }
        }
        return f.delete();
    }

    private static JSONObject handleOpenInTerminal(JSONObject req) throws Exception {
        String dir = req.optString("path", homeDir());
        String tmuxSession = req.optString("tmuxSession", "");
        ensureWindowManager();
        if (!cmdExists("xfce4-terminal")) return err("xfce4-terminal not installed");
        List<String> cmd = new ArrayList<>();
        cmd.add(prefixDir() + "/bin/xfce4-terminal");
        cmd.add("--working-directory=" + dir);
        if (!tmuxSession.isEmpty() && cmdExists("tmux")) {
            cmd.add("-e");
            cmd.add(prefixDir() + "/bin/tmux attach -t " + tmuxSession);
        }
        spawnDetached(cmd, dir);
        return ok();
    }

    private static JSONObject handleOpenInThunar(JSONObject req) throws Exception {
        String dir = req.optString("path", homeDir());
        ensureWindowManager();
        if (!cmdExists("thunar")) return err("thunar not installed");
        spawnDetached(Arrays.asList(prefixDir() + "/bin/thunar", dir), dir);
        return ok();
    }

    // ---- Zero-copy file FD + Native PTY sessions ----

    private static final ConcurrentHashMap<Integer, ParcelFileDescriptor> PTY_MAP = new ConcurrentHashMap<>();

    static ParcelFileDescriptor openFileFd(String path) {
        if (path == null || path.isEmpty()) return null;
        try {
            File f = new File(path);
            if (!f.exists() || !f.isFile() || !f.canRead()) return null;
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String detectTermuxShell() {
        String home = homeDir();
        String prefix = prefixDir();
        // 1. Termux official configured login shell symlink (~/.termux/shell)
        File termuxShell = new File(home, ".termux/shell");
        if (termuxShell.exists() && termuxShell.canExecute()) {
            try {
                String canonical = termuxShell.getCanonicalPath();
                if (new File(canonical).canExecute()) return canonical;
            } catch (Throwable ignored) {}
            return termuxShell.getAbsolutePath();
        }
        // 2. $SHELL env var if executable
        String envShell = System.getenv("SHELL");
        if (envShell != null && !envShell.isEmpty()) {
            File sf = new File(envShell);
            if (sf.exists() && sf.canExecute()) return sf.getAbsolutePath();
        }
        // 3. Fallback order: zsh -> fish -> bash -> sh
        String[] candidates = {
            prefix + "/bin/zsh",
            prefix + "/bin/fish",
            prefix + "/bin/bash",
            prefix + "/bin/sh",
            "/system/bin/sh"
        };
        for (String c : candidates) {
            File f = new File(c);
            if (f.exists() && f.canExecute()) return f.getAbsolutePath();
        }
        return "/system/bin/sh";
    }

    static Bundle openTerminal(String cwd, int cols, int rows) {
        Bundle b = new Bundle();
        try {
            String shellPath = detectTermuxShell();
            String shellName = new File(shellPath).getName();
            String home = homeDir();
            String prefix = prefixDir();
            String workDir = (cwd != null && !cwd.isEmpty() && new File(cwd).isDirectory()) ? cwd : home;

            Map<String, String> envMap = new HashMap<>(System.getenv());
            // Strip CmdEntryPoint / nohup launcher artifacts so Java/Gradle/shell tools behave like stock Termux
            envMap.remove("CLASSPATH");
            envMap.remove("SHLVL");
            envMap.remove("_");
            envMap.remove("OLDPWD");

            envMap.put("HOME", home);
            envMap.put("PREFIX", prefix);
            envMap.put("PWD", workDir);
            envMap.put("SHELL", shellPath);
            envMap.put("TERM", "xterm-256color");
            envMap.put("COLORTERM", "truecolor");
            envMap.put("LANG", "en_US.UTF-8");
            envMap.put("TMPDIR", prefix + "/tmp");
            envMap.put("DISPLAY", displayName());
            if (!envMap.containsKey("TERMUX_MAIN_PACKAGE_FORMAT")) {
                envMap.put("TERMUX_MAIN_PACKAGE_FORMAT", "debian");
            }
            String curPath = envMap.get("PATH");
            String prefixBin = prefix + "/bin";
            if (curPath == null || curPath.isEmpty()) {
                envMap.put("PATH", prefixBin);
            } else if (!curPath.contains(prefixBin)) {
                envMap.put("PATH", prefixBin + ":" + curPath);
            }
            File ldPreloadLib = new File(prefix + "/lib/libtermux-exec-ld-preload.so");
            File fallbackExecLib = new File(prefix + "/lib/libtermux-exec.so");
            if (ldPreloadLib.exists()) {
                envMap.put("LD_PRELOAD", ldPreloadLib.getAbsolutePath());
            } else if (fallbackExecLib.exists()) {
                envMap.put("LD_PRELOAD", fallbackExecLib.getAbsolutePath());
            }

            List<String> envList = new ArrayList<>();
            for (Map.Entry<String, String> e : envMap.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    envList.add(e.getKey() + "=" + e.getValue());
                }
            }

            // Use "-" prefix on argv[0] for login shell (works for bash, zsh, fish, sh)
            String[] args = new String[] { "-" + shellName };
            int[] outPid = new int[1];
            int masterFd = CmdEntryPoint.nativeCreatePty(
                    shellPath,
                    workDir,
                    args,
                    envList.toArray(new String[0]),
                    cols > 0 ? cols : 80,
                    rows > 0 ? rows : 24,
                    outPid
            );
            if (masterFd < 0 || outPid[0] <= 0) {
                b.putString("error", "Failed to create PTY for " + shellPath);
                return b;
            }
            ParcelFileDescriptor masterPfd = ParcelFileDescriptor.adoptFd(masterFd);
            PTY_MAP.put(outPid[0], masterPfd);
            b.putParcelable("fd", masterPfd.dup());
            b.putInt("pid", outPid[0]);
            b.putString("shell", shellName);
            b.putString("shellPath", shellPath);
            b.putString("cwd", workDir);
            return b;
        } catch (Throwable t) {
            b.putString("error", t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName());
            return b;
        }
    }

    static void resizeTerminal(int pid, int cols, int rows) {
        ParcelFileDescriptor pfd = PTY_MAP.get(pid);
        if (pfd != null) {
            try {
                CmdEntryPoint.nativeResizePty(pfd.getFd(), cols, rows);
            } catch (Throwable ignored) {}
        }
    }

    static void closeTerminal(int pid) {
        ParcelFileDescriptor pfd = PTY_MAP.remove(pid);
        try { CmdEntryPoint.nativeKillProcessGroup(pid); } catch (Throwable ignored) {}
        if (pfd != null) {
            try { pfd.close(); } catch (Throwable ignored) {}
        }
    }

    // ---- Enhanced File Manager RPCs ----

    private static JSONObject handleStatPath(JSONObject req) throws Exception {
        String path = req.optString("path", "");
        File f = new File(path);
        if (!f.exists()) return err("Not found");
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("name", f.getName());
        out.put("path", f.getAbsolutePath());
        boolean isDir = f.isDirectory();
        out.put("isDir", isDir);
        if (isDir) {
            long[] stats = new long[4]; // [totalBytes, fileCount, dirCount, truncated(0/1)]
            long deadline = System.currentTimeMillis() + 2000L;
            computeDirStats(f, stats, deadline);
            out.put("size", stats[0]);
            out.put("fileCount", stats[1]);
            out.put("dirCount", stats[2]);
            out.put("sizeTruncated", stats[3] != 0L);
        } else {
            out.put("size", f.length());
            out.put("fileCount", 0L);
            out.put("dirCount", 0L);
            out.put("sizeTruncated", false);
        }
        out.put("mtime", f.lastModified());
        out.put("canRead", f.canRead());
        out.put("canWrite", f.canWrite());
        out.put("canExecute", f.canExecute());
        try {
            Path np = f.toPath();
            boolean isLink = Files.isSymbolicLink(np);
            out.put("isSymlink", isLink);
            if (isLink) {
                out.put("symlinkTarget", Files.readSymbolicLink(np).toString());
            }
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(np);
            out.put("permissions", PosixFilePermissions.toString(perms));
        } catch (Throwable ignored) {
            out.put("isSymlink", false);
            out.put("permissions", (f.canRead() ? "r" : "-") + (f.canWrite() ? "w" : "-") + (f.canExecute() ? "x" : "-"));
        }
        return out;
    }

    private static void computeDirStats(File dir, long[] stats, long deadlineMs) {
        if (stats[3] != 0L) return;
        if (System.currentTimeMillis() > deadlineMs || (stats[1] + stats[2]) >= 50000L) {
            stats[3] = 1L;
            return;
        }
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (stats[3] != 0L) return;
            try {
                if (Files.isSymbolicLink(k.toPath())) continue;
            } catch (Throwable ignored) {}
            if (k.isDirectory()) {
                stats[2]++;
                computeDirStats(k, stats, deadlineMs);
            } else if (k.isFile()) {
                stats[1]++;
                stats[0] += k.length();
            }
        }
    }

    private static void copyRecursive(File src, File dst) throws Exception {
        if (isSymlink(src)) {
            File parent = dst.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            Files.createSymbolicLink(dst.toPath(), Files.readSymbolicLink(src.toPath()));
            return;
        }
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) throw new Exception("Cannot create dir " + dst.getPath());
            File[] kids = src.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    copyRecursive(k, new File(dst, k.getName()));
                }
            }
        } else {
            File parent = dst.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (FileInputStream in = new FileInputStream(src);
                 FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        }
    }

    private static JSONObject handleCopyPath(JSONObject req) throws Exception {
        String srcPath = req.optString("src", "");
        String dstDir = req.optString("dstDir", "");
        File src = new File(srcPath);
        File dir = new File(dstDir);
        if (!src.exists() || !dir.isDirectory()) return err("Invalid source or destination");
        File dst = new File(dir, src.getName());
        int idx = 1;
        while (dst.exists()) {
            dst = new File(dir, src.getName() + "_copy" + idx++);
        }
        copyRecursive(src, dst);
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("path", dst.getAbsolutePath());
        return out;
    }

    private static JSONObject handleMovePath(JSONObject req) throws Exception {
        String srcPath = req.optString("src", "");
        String dstDir = req.optString("dstDir", "");
        File src = new File(srcPath);
        File dir = new File(dstDir);
        if (!src.exists() || !dir.isDirectory()) return err("Invalid source or destination");
        File dst = new File(dir, src.getName());
        if (src.getAbsolutePath().equals(dst.getAbsolutePath())) {
            JSONObject out = new JSONObject();
            out.put("ok", true);
            out.put("path", dst.getAbsolutePath());
            return out;
        }
        if (!src.renameTo(dst)) {
            copyRecursive(src, dst);
            deleteRecursive(src);
        }
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("path", dst.getAbsolutePath());
        return out;
    }

    private static JSONObject handleListArchive(JSONObject req) throws Exception {
        String path = req.optString("path", "");
        File f = new File(path);
        if (!f.exists() || !f.isFile()) return err("Archive not found");
        String lower = f.getName().toLowerCase(Locale.ROOT);
        JSONArray entries = new JSONArray();
        if (lower.endsWith(".zip") || lower.endsWith(".jar") || lower.endsWith(".apk")) {
            try (ZipFile zf = new ZipFile(f)) {
                Enumeration<? extends ZipEntry> en = zf.entries();
                int count = 0;
                while (en.hasMoreElements() && count < 1000) {
                    ZipEntry ze = en.nextElement();
                    JSONObject item = new JSONObject();
                    item.put("name", ze.getName());
                    item.put("size", ze.getSize());
                    item.put("compressedSize", ze.getCompressedSize());
                    item.put("isDir", ze.isDirectory());
                    entries.put(item);
                    count++;
                }
            }
        } else {
            // Use tar -tvf for .tar / .tar.gz / .tgz / .tar.xz / .tar.bz2
            ProcessBuilder pb = new ProcessBuilder("tar", "-tvf", f.getAbsolutePath());
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                int count = 0;
                while ((line = br.readLine()) != null && count < 1000) {
                    String[] parts = line.trim().split("\\s+", 6);
                    if (parts.length >= 6) {
                        JSONObject item = new JSONObject();
                        item.put("name", parts[5]);
                        long sz = 0;
                        try { sz = Long.parseLong(parts[2]); } catch (Throwable ignored) {}
                        item.put("size", sz);
                        item.put("compressedSize", sz);
                        item.put("isDir", parts[0].startsWith("d"));
                        entries.put(item);
                        count++;
                    }
                }
            }
            proc.waitFor(10, TimeUnit.SECONDS);
        }
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("entries", entries);
        return out;
    }

    private static JSONObject handleExtractArchive(JSONObject req) throws Exception {
        String path = req.optString("path", "");
        String destPath = req.optString("destDir", "");
        File f = new File(path);
        if (!f.exists() || !f.isFile()) return err("Archive not found");
        File dest = (destPath != null && !destPath.isEmpty()) ? new File(destPath) : f.getParentFile();
        if (dest == null) return err("No destination");
        if (!dest.exists()) dest.mkdirs();
        String lower = f.getName().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".zip") || lower.endsWith(".jar") || lower.endsWith(".apk")) {
            String canonicalDest = dest.getCanonicalPath() + File.separator;
            try (ZipInputStream zis = new ZipInputStream(new FileInputStream(f))) {
                ZipEntry ze;
                byte[] buf = new byte[32768];
                while ((ze = zis.getNextEntry()) != null) {
                    File outFile = new File(dest, ze.getName());
                    if (!outFile.getCanonicalPath().startsWith(canonicalDest)) continue;
                    if (ze.isDirectory()) {
                        outFile.mkdirs();
                    } else {
                        File parent = outFile.getParentFile();
                        if (parent != null && !parent.exists()) parent.mkdirs();
                        try (FileOutputStream fos = new FileOutputStream(outFile)) {
                            int n;
                            while ((n = zis.read(buf)) > 0) fos.write(buf, 0, n);
                        }
                    }
                }
            }
        } else {
            ProcessBuilder pb = new ProcessBuilder("tar", "-xf", f.getAbsolutePath(), "-C", dest.getAbsolutePath());
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            proc.waitFor(30, TimeUnit.SECONDS);
            if (proc.exitValue() != 0) return err("tar extract failed");
        }
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("destDir", dest.getAbsolutePath());
        return out;
    }

    private static void addToZip(File file, String baseName, ZipOutputStream zos) throws Exception {
        if (file.isDirectory()) {
            File[] kids = file.listFiles();
            if (kids == null || kids.length == 0) {
                zos.putNextEntry(new ZipEntry(baseName + "/"));
                zos.closeEntry();
            } else {
                for (File k : kids) {
                    addToZip(k, baseName + "/" + k.getName(), zos);
                }
            }
        } else {
            zos.putNextEntry(new ZipEntry(baseName));
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = fis.read(buf)) > 0) zos.write(buf, 0, n);
            }
            zos.closeEntry();
        }
    }

    private static JSONObject handleCompressZip(JSONObject req) throws Exception {
        JSONArray paths = req.optJSONArray("paths");
        String outPath = req.optString("outPath", "");
        if (paths == null || paths.length() == 0 || outPath.isEmpty()) return err("Missing paths or outPath");
        File outFile = new File(outPath);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outFile))) {
            for (int i = 0; i < paths.length(); i++) {
                File f = new File(paths.getString(i));
                if (f.exists()) addToZip(f, f.getName(), zos);
            }
        }
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("path", outFile.getAbsolutePath());
        return out;
    }

    private static void searchRec(File dir, String queryLower, boolean showHidden, int depth, JSONArray results) {
        if (depth > 5 || results.length() >= 250) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (results.length() >= 250) return;
            String name = f.getName();
            if (!showHidden && name.startsWith(".")) continue;
            if (name.toLowerCase(Locale.ROOT).contains(queryLower)) {
                try {
                    JSONObject item = new JSONObject();
                    item.put("name", name);
                    item.put("path", f.getAbsolutePath());
                    item.put("isDir", f.isDirectory());
                    item.put("size", f.isDirectory() ? 0L : f.length());
                    item.put("mtime", f.lastModified());
                    item.put("isZcrypt", !f.isDirectory() && looksLikeZcryptName(name));
                    results.put(item);
                } catch (Throwable ignored) {}
            }
            if (f.isDirectory() && !name.equals("node_modules") && !name.equals(".git")) {
                searchRec(f, queryLower, showHidden, depth + 1, results);
            }
        }
    }

    private static JSONObject handleSearchFiles(JSONObject req) throws Exception {
        String root = req.optString("path", homeDir());
        String q = req.optString("query", "").trim().toLowerCase(Locale.ROOT);
        boolean showHidden = req.optBoolean("showHidden", false);
        JSONArray results = new JSONArray();
        if (!q.isEmpty()) {
            File dir = new File(root);
            if (dir.isDirectory()) searchRec(dir, q, showHidden, 0, results);
        }
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("entries", results);
        return out;
    }

    private static JSONObject handleReadHex(JSONObject req) throws Exception {
        String path = req.optString("path", "");
        long offset = Math.max(0L, req.optLong("offset", 0L));
        int length = Math.min(65536, Math.max(16, req.optInt("length", 4096)));
        File f = new File(path);
        if (!f.exists() || !f.isFile()) return err("File not found");
        long total = f.length();
        int toRead = (int) Math.min(length, Math.max(0L, total - offset));
        byte[] buf = new byte[toRead];
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            raf.seek(offset);
            raf.readFully(buf);
        }
        StringBuilder sb = new StringBuilder(toRead * 2);
        for (byte b : buf) {
            sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        }
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("totalSize", total);
        out.put("offset", offset);
        out.put("length", toRead);
        out.put("hex", sb.toString());
        return out;
    }


    private static boolean looksLikeZcryptName(String name) {
        if (name == null || name.length() != 32) return false;
        for (int i = 0; i < 32; i++) {
            char c = name.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!hex) return false;
        }
        return true;
    }

    private static String buildOpenboxRc(boolean dark) {
        String themeName = dark ? "Onyx" : "Clearlooks";
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<openbox_config xmlns=\"http://openbox.org/3.4/rc\">\n" +
                "  <focus><focusNew>yes</focusNew><followMouse>no</followMouse><raiseOnFocus>yes</raiseOnFocus></focus>\n" +
                "  <placement><policy>Smart</policy><center>yes</center></placement>\n" +
                "  <desktops><number>1</number><firstdesk>1</firstdesk><popupTime>0</popupTime></desktops>\n" +
                "  <resize><drawContents>no</drawContents><popupShow>Nonpixel</popupShow></resize>\n" +
                "  <margins><top>0</top><bottom>0</bottom><left>0</left><right>0</right></margins>\n" +
"  <mouse>\n" +
"    <dragThreshold>12</dragThreshold>\n" +
"    <doubleClickTime>400</doubleClickTime>\n" +
"    <context name=\"Frame\">\n" +
"      <mousebind button=\"A-Left\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/></mousebind>\n" +
"      <mousebind button=\"A-Left\" action=\"Click\"><action name=\"Unshade\"/></mousebind>\n" +
"      <mousebind button=\"A-Left\" action=\"Drag\"><action name=\"Move\"/></mousebind>\n" +
"      <mousebind button=\"A-Right\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/><action name=\"Unshade\"/></mousebind>\n" +
"      <mousebind button=\"A-Right\" action=\"Drag\"><action name=\"Resize\"/></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Titlebar\">\n" +
"      <mousebind button=\"Left\" action=\"Drag\"><action name=\"Move\"/></mousebind>\n" +
"      <mousebind button=\"Left\" action=\"DoubleClick\"><action name=\"ToggleMaximize\"/></mousebind>\n" +
"      <mousebind button=\"Right\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/><action name=\"ShowMenu\"><menu>client-menu</menu></action></mousebind>\n" +
"    </context>\n" +
"    <context name=\"TitlebarTop\">\n" +
"      <mousebind button=\"Left\" action=\"Drag\"><action name=\"Move\"/></mousebind>\n" +
"      <mousebind button=\"Left\" action=\"DoubleClick\"><action name=\"ToggleMaximize\"/></mousebind>\n" +
"      <mousebind button=\"Right\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/><action name=\"ShowMenu\"><menu>client-menu</menu></action></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Top\">\n" +
"      <mousebind button=\"Left\" action=\"Drag\"><action name=\"Resize\"><edge>top</edge></action></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Bottom\">\n" +
"      <mousebind button=\"Left\" action=\"Drag\"><action name=\"Resize\"><edge>bottom</edge></action></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Left\">\n" +
"      <mousebind button=\"Left\" action=\"Drag\"><action name=\"Resize\"><edge>left</edge></action></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Right\">\n" +
"      <mousebind button=\"Left\" action=\"Drag\"><action name=\"Resize\"><edge>right</edge></action></mousebind>\n" +
"    </context>\n" +
"    <context name=\"TLCorner\">\n" +
"      <mousebind button=\"Left\" action=\"Drag\"><action name=\"Resize\"/></mousebind>\n" +
"    </context>\n" +
"    <context name=\"TRCorner\">\n" +
"      <mousebind button=\"Left\" action=\"Drag\"><action name=\"Resize\"/></mousebind>\n" +
"    </context>\n" +
"    <context name=\"BLCorner\">\n" +
"      <mousebind button=\"Left\" action=\"Drag\"><action name=\"Resize\"/></mousebind>\n" +
"    </context>\n" +
"    <context name=\"BRCorner\">\n" +
"      <mousebind button=\"Left\" action=\"Drag\"><action name=\"Resize\"/></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Client\">\n" +
"      <mousebind button=\"Left\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/></mousebind>\n" +
"      <mousebind button=\"Middle\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/></mousebind>\n" +
"      <mousebind button=\"Right\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Icon\">\n" +
"      <mousebind button=\"Left\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/><action name=\"Unshade\"/><action name=\"ShowMenu\"><menu>client-menu</menu></action></mousebind>\n" +
"    </context>\n" +
"    <context name=\"AllDesktops\">\n" +
"      <mousebind button=\"Left\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/><action name=\"Unshade\"/></mousebind>\n" +
"      <mousebind button=\"Left\" action=\"Click\"><action name=\"ToggleOmnipresent\"/></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Iconify\">\n" +
"      <mousebind button=\"Left\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/></mousebind>\n" +
"      <mousebind button=\"Left\" action=\"Click\"><action name=\"Iconify\"/></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Maximize\">\n" +
"      <mousebind button=\"Left\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/><action name=\"Unshade\"/></mousebind>\n" +
"      <mousebind button=\"Left\" action=\"Click\"><action name=\"ToggleMaximize\"/></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Close\">\n" +
"      <mousebind button=\"Left\" action=\"Press\"><action name=\"Focus\"/><action name=\"Raise\"/><action name=\"Unshade\"/></mousebind>\n" +
"      <mousebind button=\"Left\" action=\"Click\"><action name=\"Close\"/></mousebind>\n" +
"    </context>\n" +
"    <context name=\"Root\">\n" +
"      <mousebind button=\"Right\" action=\"Press\"><action name=\"ShowMenu\"><menu>root-menu</menu></action></mousebind>\n" +
"      <mousebind button=\"Middle\" action=\"Press\"><action name=\"ShowMenu\"><menu>client-list-combined-menu</menu></action></mousebind>\n" +
"    </context>\n" +
"  </mouse>\n" +
                "  <theme>\n" +
                "    <name>" + themeName + "</name>\n" +
                "    <titleLayout>NLIMC</titleLayout>\n" +
                "    <keepBorder>yes</keepBorder>\n" +
                "    <animateIconify>no</animateIconify>\n" +
                "    <font place=\"ActiveWindow\"><name>sans</name><size>11</size><weight>bold</weight></font>\n" +
                "    <font place=\"InactiveWindow\"><name>sans</name><size>11</size><weight>normal</weight></font>\n" +
                "  </theme>\n" +
                "  <applications>\n" +
                "    <application type=\"normal\">\n" +
                "      <decor>yes</decor>\n" +
                "      <maximized>yes</maximized>\n" +
                "      <focus>yes</focus>\n" +
                "    </application>\n" +
                "    <application type=\"dialog\">\n" +
                "      <decor>yes</decor>\n" +
                "      <maximized>no</maximized>\n" +
                "      <position force=\"yes\"><x>center</x><y>center</y></position>\n" +
                "      <focus>yes</focus>\n" +
                "    </application>\n" +
                "  </applications>\n" +
                "</openbox_config>\n";
    }

    private static void writeFileUtf8(File f, String content) {
        try {
            File p = f.getParentFile();
            if (p != null && !p.exists()) p.mkdirs();
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(content.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {}
    }

    private static volatile boolean sMobileMode = true;
    private static volatile boolean sDarkTheme = true;

    private static JSONObject handleSetMobileMode(JSONObject req) throws Exception {
        boolean enabled = req.optBoolean("enabled", true);
        sMobileMode = enabled;
        if (cmdExists("xfconf-query")) {
            try {
                runCmd(2000, prefixDir() + "/bin/xfconf-query", "-c", "thunar", "-p", "/misc-single-click", "-n", "-t", "bool", "-s", enabled ? "true" : "false");
            } catch (Throwable ignored) {}
            try {
                runCmd(2000, prefixDir() + "/bin/xfconf-query", "-c", "thunar", "-p", "/last-icon-view-zoom-level", "-n", "-t", "string", "-s", enabled ? "THUNAR_ZOOM_LEVEL_100_PERCENT" : "THUNAR_ZOOM_LEVEL_75_PERCENT");
            } catch (Throwable ignored) {}
        }
        File gtkCss = new File(homeDir(), ".config/gtk-3.0/gtk.css");
        if (enabled) {
            String css = "/* tgui mobile mode */\n" +
                    "menuitem, modelbutton { padding-top: 6px; padding-bottom: 6px; }\n" +
                    "headerbar button, toolbar button { min-height: 30px; min-width: 30px; }\n" +
                    "scrollbar slider { min-width: 6px; min-height: 6px; }\n";
            writeFileUtf8(gtkCss, css);
        } else {
            writeFileUtf8(gtkCss, "/* tgui desktop mode */\n");
        }
        JSONObject out = ok();
        out.put("enabled", enabled);
        return out;
    }

    private static JSONObject handleSetX11Theme(JSONObject req) throws Exception {
        boolean dark = req.optBoolean("dark", true);
        sDarkTheme = dark;
        String bgHex = dark ? "#0E0F11" : "#F2F1EC";
        int bgPixel = dark ? 0x0E0F11 : 0xF2F1EC;
        String gtkTheme = dark ? "Adwaita-dark" : "Adwaita";

        String gtkIni = "[Settings]\n" +
                "gtk-application-prefer-dark-theme=" + (dark ? "1" : "0") + "\n" +
                "gtk-theme-name=" + gtkTheme + "\n";
        writeFileUtf8(new File(homeDir(), ".config/gtk-3.0/settings.ini"), gtkIni);
        writeFileUtf8(new File(homeDir(), ".config/gtk-4.0/settings.ini"), gtkIni);

        File obRc = new File(homeDir(), ".config/tgui/openbox-rc.xml");
        writeFileUtf8(obRc, buildOpenboxRc(dark));
        if (isProcessRunning("openbox") && cmdExists("openbox")) {
            try {
                runCmd(2000, prefixDir() + "/bin/openbox", "--reconfigure");
            } catch (Throwable ignored) {}
        }

        if (cmdExists("xfconf-query")) {
            try {
                runCmd(2000, prefixDir() + "/bin/xfconf-query", "-c", "xsettings", "-p", "/Net/ThemeName", "-n", "-t", "string", "-s", gtkTheme);
            } catch (Throwable ignored) {}
        }

        if (cmdExists("xsetroot")) {
            try {
                runCmd(2000, prefixDir() + "/bin/xsetroot", "-solid", bgHex);
            } catch (Throwable ignored) {}
        } else if (cmdExists("python3")) {
            String py = "import ctypes, os\n" +
                    "x11 = ctypes.CDLL('libX11.so')\n" +
                    "x11.XOpenDisplay.restype = ctypes.c_void_p\n" +
                    "d = x11.XOpenDisplay(os.environ.get('DISPLAY', ':0').encode())\n" +
                    "if d:\n" +
                    "    s = x11.XDefaultScreen(ctypes.c_void_p(d))\n" +
                    "    r = x11.XRootWindow(ctypes.c_void_p(d), s)\n" +
                    "    x11.XSetWindowBackground(ctypes.c_void_p(d), r, ctypes.c_ulong(" + bgPixel + "))\n" +
                    "    x11.XClearWindow(ctypes.c_void_p(d), r)\n" +
                    "    x11.XFlush(ctypes.c_void_p(d))\n" +
                    "    x11.XCloseDisplay(ctypes.c_void_p(d))\n";
            try {
                runCmd(2500, prefixDir() + "/bin/python3", "-c", py);
            } catch (Throwable ignored) {}
        }

        JSONObject out = ok();
        out.put("dark", dark);
        out.put("bg", bgHex);
        return out;
    }

}
