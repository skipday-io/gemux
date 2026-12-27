package com.termux.x11;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Native Termux APT / DPKG package catalog parser and non-interactive job runner.
 * Runs inside CmdEntryPoint under Termux's UID.
 */
final class TermuxPackages {
    private static final class PkgEntry {
        String name = "";
        String version = "";
        String installedVersion = "";
        String repo = "main";
        String section = "";
        String summary = "";
        String description = "";
        String homepage = "";
        String maintainer = "";
        String architecture = "";
        String dependsList = "";
        String sha256 = "";
        String filename = "";
        long downloadSizeBytes = 0L;
        long installedSizeKb = 0L;
        int dependsCount = 0;
        boolean installed = false;
        boolean upgradable = false;
    }

    static String envOr(String key, String fallback) {
        String v = System.getenv(key);
        return (v != null && !v.isEmpty()) ? v : fallback;
    }

    static String homeDir() {
        return envOr("HOME", "/data/data/com.termux/files/home");
    }

    static String prefixDir() {
        return envOr("PREFIX", "/data/data/com.termux/files/usr");
    }

    private static JSONObject err(String msg) {
        JSONObject o = new JSONObject();
        try {
            o.put("ok", false);
            o.put("error", msg == null ? "Unknown error" : msg);
        } catch (Exception ignored) {}
        return o;
    }

    static JSONObject handlePkgCatalog(JSONObject req) throws Exception {
        String prefix = prefixDir();
        boolean force = req.optBoolean("force", false);
        File dpkgStatus = new File(prefix + "/var/lib/dpkg/status");
        File listsDir = new File(prefix + "/var/lib/apt/lists");
        File x11List = new File(prefix + "/etc/apt/sources.list.d/x11.list");
        File cacheFile = new File(prefix + "/tmp/.gemux_pkg_catalog_v2.ndjson");

        long latestMtime = dpkgStatus.lastModified();
        List<File> packageFiles = new ArrayList<>();
        if (listsDir.isDirectory()) {
            File[] files = listsDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.isFile() && f.getName().endsWith("_Packages")) {
                        packageFiles.add(f);
                        if (f.lastModified() > latestMtime) latestMtime = f.lastModified();
                    }
                }
            }
        }
        Collections.sort(packageFiles, Comparator.comparing(File::getName));

        Map<String, PkgEntry> map = new HashMap<>(4600);

        // 1. Parse installed packages from dpkg/status
        if (dpkgStatus.isFile() && dpkgStatus.canRead()) {
            parseControlFile(dpkgStatus, null, true, map);
        }

        // 2. Parse available packages from apt/lists/*_Packages
        for (File pf : packageFiles) {
            String fn = pf.getName().toLowerCase(Locale.ROOT);
            String repo = fn.contains("x11") ? "x11" : (fn.contains("root") ? "root" : "main");
            parseControlFile(pf, repo, false, map);
        }

        // 3. Compute upgradable flags & counts
        int installedCount = 0;
        int upgradableCount = 0;
        List<PkgEntry> list = new ArrayList<>(map.values());
        for (PkgEntry e : list) {
            if (e.installed) {
                installedCount++;
                if (!e.version.isEmpty() && !e.installedVersion.isEmpty()
                        && compareDebianVersions(e.version, e.installedVersion) > 0) {
                    e.upgradable = true;
                    upgradableCount++;
                }
            }
            if (e.version.isEmpty()) e.version = e.installedVersion;
        }
        Collections.sort(list, Comparator.comparing(a -> a.name));

        // 4. Write NDJSON catalog file so Android reads via zero-copy ParcelFileDescriptor (avoids 1MB Binder limit)
        boolean x11RepoEnabled = x11List.exists() || (map.containsKey("x11-repo") && map.get("x11-repo").installed);
        if (force || !cacheFile.isFile() || cacheFile.lastModified() < latestMtime) {
            File parent = cacheFile.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            File tmp = new File(prefix + "/tmp/.gemux_pkg_catalog.ndjson.tmp");
            try (BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8), 32768)) {
                for (PkgEntry e : list) {
                    JSONObject row = new JSONObject();
                    row.put("n", e.name);
                    row.put("v", e.version);
                    if (!e.installedVersion.isEmpty()) row.put("iv", e.installedVersion);
                    row.put("r", e.repo);
                    if (!e.section.isEmpty()) row.put("sc", e.section);
                    if (!e.summary.isEmpty()) row.put("s", e.summary);
                    if (!e.description.isEmpty()) row.put("d", e.description);
                    if (!e.homepage.isEmpty()) row.put("h", e.homepage);
                    if (!e.maintainer.isEmpty()) row.put("m", e.maintainer);
                    if (!e.architecture.isEmpty()) row.put("a", e.architecture);
                    if (!e.dependsList.isEmpty()) row.put("dpl", e.dependsList);
                    if (!e.sha256.isEmpty()) row.put("sha", e.sha256);
                    if (!e.filename.isEmpty()) row.put("fn", e.filename);
                    if (e.downloadSizeBytes > 0) row.put("dl", e.downloadSizeBytes);
                    if (e.installedSizeKb > 0) row.put("is", e.installedSizeKb);
                    if (e.dependsCount > 0) row.put("dp", e.dependsCount);
                    if (e.installed) row.put("in", true);
                    if (e.upgradable) row.put("up", true);
                    bw.write(row.toString());
                    bw.newLine();
                }
            }
            tmp.renameTo(cacheFile);
        }

        JSONObject res = new JSONObject();
        res.put("ok", true);
        res.put("path", cacheFile.getAbsolutePath());
        res.put("mtime", latestMtime);
        res.put("x11RepoEnabled", x11RepoEnabled);
        res.put("installedCount", installedCount);
        res.put("upgradableCount", upgradableCount);
        res.put("totalCount", list.size());
        return res;
    }

    private static void parseControlFile(File file, String repoTag, boolean isDpkgStatus, Map<String, PkgEntry> map) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8), 32768)) {
            String pkg = null;
            String status = null;
            String version = "";
            String section = "";
            String homepage = "";
            String maintainer = "";
            String arch = "";
            String dependsStr = "";
            String sha256 = "";
            String filename = "";
            String summary = "";
            StringBuilder desc = new StringBuilder();
            long dlBytes = 0L;
            long instKb = 0L;
            int deps = 0;
            boolean inDesc = false;

            String line;
            while ((line = br.readLine()) != null) {
                if (line.isEmpty()) {
                    commitStanza(pkg, status, version, section, homepage, maintainer, arch, dependsStr, sha256, filename, summary, desc, dlBytes, instKb, deps, repoTag, isDpkgStatus, map);
                    pkg = null;
                    status = null;
                    version = "";
                    section = "";
                    homepage = "";
                    maintainer = "";
                    arch = "";
                    dependsStr = "";
                    sha256 = "";
                    filename = "";
                    summary = "";
                    desc.setLength(0);
                    dlBytes = 0L;
                    instKb = 0L;
                    deps = 0;
                    inDesc = false;
                    continue;
                }
                if (line.charAt(0) == ' ' || line.charAt(0) == '\t') {
                    if (inDesc && desc.length() < 420) {
                        String trimmed = line.trim();
                        if (".".equals(trimmed)) {
                            desc.append('\n');
                        } else {
                            if (desc.length() > 0 && desc.charAt(desc.length() - 1) != '\n') desc.append(' ');
                            desc.append(trimmed);
                        }
                    }
                    continue;
                }
                inDesc = false;
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String key = line.substring(0, colon);
                String val = line.substring(colon + 1).trim();
                switch (key) {
                    case "Package":
                        pkg = val;
                        break;
                    case "Status":
                        status = val;
                        break;
                    case "Version":
                        version = val;
                        break;
                    case "Section":
                        section = val;
                        break;
                    case "Homepage":
                        homepage = val;
                        break;
                    case "Maintainer":
                        maintainer = val;
                        break;
                    case "Architecture":
                        arch = val;
                        break;
                    case "SHA256":
                        sha256 = val;
                        break;
                    case "Filename":
                        filename = val;
                        break;
                    case "Size":
                        try { dlBytes = Long.parseLong(val); } catch (NumberFormatException ignored) {}
                        break;
                    case "Installed-Size":
                        try { instKb = Long.parseLong(val); } catch (NumberFormatException ignored) {}
                        break;
                    case "Depends":
                        dependsStr = val.length() > 360 ? val.substring(0, 360) + "…" : val;
                        deps = val.isEmpty() ? 0 : val.split(",").length;
                        break;
                    case "Description":
                        summary = val;
                        inDesc = true;
                        break;
                    default:
                        break;
                }
            }
            if (pkg != null) {
                commitStanza(pkg, status, version, section, homepage, maintainer, arch, dependsStr, sha256, filename, summary, desc, dlBytes, instKb, deps, repoTag, isDpkgStatus, map);
            }
        } catch (Throwable ignored) {}
    }

    private static void commitStanza(
            String pkg,
            String status,
            String version,
            String section,
            String homepage,
            String maintainer,
            String arch,
            String dependsStr,
            String sha256,
            String filename,
            String summary,
            StringBuilder desc,
            long dlBytes,
            long instKb,
            int deps,
            String repoTag,
            boolean isDpkgStatus,
            Map<String, PkgEntry> map
    ) {
        if (pkg == null || pkg.isEmpty()) return;
        if (isDpkgStatus && (status == null || !status.contains("install ok installed"))) return;

        PkgEntry e = map.get(pkg);
        if (e == null) {
            e = new PkgEntry();
            e.name = pkg;
            map.put(pkg, e);
        }
        if (isDpkgStatus) {
            e.installed = true;
            e.installedVersion = version;
            if (e.version.isEmpty()) e.version = version;
            if (instKb > 0) e.installedSizeKb = instKb;
            if (e.summary.isEmpty()) e.summary = summary;
            if (e.description.isEmpty() && desc.length() > 0) e.description = desc.toString();
            if (e.homepage.isEmpty()) e.homepage = homepage;
            if (e.maintainer.isEmpty()) e.maintainer = maintainer;
            if (e.architecture.isEmpty()) e.architecture = arch;
            if (e.dependsList.isEmpty()) e.dependsList = dependsStr;
            if (e.section.isEmpty()) e.section = section;
            if (e.dependsCount == 0) e.dependsCount = deps;
        } else {
            // Keep higher available version if package appears in multiple lists
            if (e.version.isEmpty() || !e.installed || compareDebianVersions(version, e.version) >= 0) {
                e.version = version;
                if (repoTag != null) e.repo = repoTag;
                if (dlBytes > 0) e.downloadSizeBytes = dlBytes;
                if (instKb > 0) e.installedSizeKb = instKb;
                if (!summary.isEmpty()) e.summary = summary;
                if (desc.length() > 0) e.description = desc.toString();
                if (!homepage.isEmpty()) e.homepage = homepage;
                if (!maintainer.isEmpty()) e.maintainer = maintainer;
                if (!arch.isEmpty()) e.architecture = arch;
                if (!dependsStr.isEmpty()) e.dependsList = dependsStr;
                if (!sha256.isEmpty()) e.sha256 = sha256;
                if (!filename.isEmpty()) e.filename = filename;
                if (!section.isEmpty()) e.section = section;
                e.dependsCount = deps;
            }
        }
    }

    /**
     * Standard Debian version comparison (epoch:upstream-revision).
     */
    static int compareDebianVersions(String a, String b) {
        if (a == null) a = "";
        if (b == null) b = "";
        if (a.equals(b)) return 0;

        long epochA = 0, epochB = 0;
        int colonA = a.indexOf(':');
        if (colonA > 0) {
            try { epochA = Long.parseLong(a.substring(0, colonA)); } catch (NumberFormatException ignored) {}
            a = a.substring(colonA + 1);
        }
        int colonB = b.indexOf(':');
        if (colonB > 0) {
            try { epochB = Long.parseLong(b.substring(0, colonB)); } catch (NumberFormatException ignored) {}
            b = b.substring(colonB + 1);
        }
        if (epochA != epochB) return Long.compare(epochA, epochB);

        int dashA = a.lastIndexOf('-');
        int dashB = b.lastIndexOf('-');
        String upA = dashA >= 0 ? a.substring(0, dashA) : a;
        String revA = dashA >= 0 ? a.substring(dashA + 1) : "";
        String upB = dashB >= 0 ? b.substring(0, dashB) : b;
        String revB = dashB >= 0 ? b.substring(dashB + 1) : "";

        int cmp = compareDebSegment(upA, upB);
        if (cmp != 0) return cmp;
        return compareDebSegment(revA, revB);
    }

    private static int compareDebSegment(String a, String b) {
        int ia = 0, ib = 0;
        int la = a.length(), lb = b.length();
        while (ia < la || ib < lb) {
            while ((ia < la && !Character.isDigit(a.charAt(ia))) || (ib < lb && !Character.isDigit(b.charAt(ib)))) {
                int oa = ia < la && !Character.isDigit(a.charAt(ia)) ? debCharOrder(a.charAt(ia)) : 0;
                int ob = ib < lb && !Character.isDigit(b.charAt(ib)) ? debCharOrder(b.charAt(ib)) : 0;
                if (oa != ob) return Integer.compare(oa, ob);
                if (ia < la && !Character.isDigit(a.charAt(ia))) ia++;
                if (ib < lb && !Character.isDigit(b.charAt(ib))) ib++;
            }
            while (ia < la && a.charAt(ia) == '0') ia++;
            while (ib < lb && b.charAt(ib) == '0') ib++;
            int firstDiff = 0;
            while (ia < la && Character.isDigit(a.charAt(ia)) && ib < lb && Character.isDigit(b.charAt(ib))) {
                if (firstDiff == 0) firstDiff = a.charAt(ia) - b.charAt(ib);
                ia++;
                ib++;
            }
            if (ia < la && Character.isDigit(a.charAt(ia))) return 1;
            if (ib < lb && Character.isDigit(b.charAt(ib))) return -1;
            if (firstDiff != 0) return firstDiff;
        }
        return 0;
    }

    private static int debCharOrder(char c) {
        if (c == '~') return -1;
        if (Character.isLetter(c)) return c;
        return c + 256;
    }

    static JSONObject handlePkgJobStart(JSONObject req) throws Exception {
        return TermuxPkgJobRunner.handlePkgJobStart(req);
    }

    static JSONObject handlePkgJobPoll(JSONObject req) throws Exception {
        return TermuxPkgJobRunner.handlePkgJobPoll(req);
    }

    static JSONObject handlePkgJobCancel(JSONObject req) throws Exception {
        return TermuxPkgJobRunner.handlePkgJobCancel(req);
    }

    static JSONObject handlePkgBinary(JSONObject req) throws Exception {
        String name = req.optString("name", "").trim();
        if (name.isEmpty()) return err("Missing package name");
        String prefix = prefixDir();
        String binPrefix = prefix + "/bin/";
        List<String> bins = new ArrayList<>();
        File listFile = new File(prefix + "/var/lib/dpkg/info/" + name + ".list");
        if (listFile.isFile() && listFile.canRead()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(listFile), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.startsWith(binPrefix)) {
                        String rel = line.substring(binPrefix.length());
                        if (!rel.isEmpty() && !rel.contains("/")) {
                            File f = new File(line);
                            if (f.isFile() && f.canExecute()) {
                                bins.add(rel);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        String chosen = name;
        if (bins.contains(name)) {
            chosen = name;
        } else if (!bins.isEmpty()) {
            Collections.sort(bins, (a, b) -> {
                boolean aCfg = a.endsWith("-config") || a.endsWith("d");
                boolean bCfg = b.endsWith("-config") || b.endsWith("d");
                if (aCfg != bCfg) return aCfg ? 1 : -1;
                int lenCmp = Integer.compare(a.length(), b.length());
                return lenCmp != 0 ? lenCmp : a.compareTo(b);
            });
            chosen = bins.get(0);
        }
        JSONObject res = new JSONObject();
        res.put("ok", true);
        res.put("binary", chosen);
        return res;
    }
}
