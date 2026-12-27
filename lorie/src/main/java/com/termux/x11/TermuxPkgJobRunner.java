package com.termux.x11;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Single-flight non-interactive APT/DPKG job runner with ring-buffered log streaming.
 */
final class TermuxPkgJobRunner {
    private static final Pattern VALID_PKG_NAME = Pattern.compile("^[a-z0-9][a-z0-9+.-]*$");
    private static final ExecutorService JOB_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final AtomicInteger JOB_SEQ = new AtomicInteger(1);
    private static final int MAX_LOG_LINES = 500;

    private static final Object JOB_LOCK = new Object();
    private static volatile ActiveJob activeJob = null;

    private static final class ActiveJob {
        final String id;
        final List<String> lines = new ArrayList<>();
        int droppedLines = 0;
        volatile boolean running = true;
        volatile int exitCode = -1;
        volatile Process process = null;

        ActiveJob(String id) {
            this.id = id;
        }

        void appendLine(String line) {
            synchronized (this) {
                lines.add(line);
                if (lines.size() > MAX_LOG_LINES) {
                    lines.remove(0);
                    droppedLines++;
                }
            }
        }
    }

    private static JSONObject err(String msg) {
        JSONObject o = new JSONObject();
        try {
            o.put("ok", false);
            o.put("error", msg == null ? "Unknown error" : msg);
        } catch (Exception ignored) {}
        return o;
    }

    static JSONObject handlePkgJobStart(JSONObject req) throws Exception {
        String action = req.optString("action", "").trim();
        JSONArray pkgArr = req.optJSONArray("packages");
        List<String> pkgs = new ArrayList<>();
        if (pkgArr != null) {
            for (int i = 0; i < pkgArr.length(); i++) {
                String p = pkgArr.optString(i, "").trim();
                if (!p.isEmpty()) {
                    if (!VALID_PKG_NAME.matcher(p).matches()) {
                        return err("Invalid package name: " + p);
                    }
                    pkgs.add(p);
                }
            }
        }

        if (("install".equals(action) || "uninstall".equals(action) || "upgrade".equals(action)) && pkgs.isEmpty()) {
            return err("No package specified");
        }

        final String shellCmd;
        String aptFlags = "-y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold";
        String pkgArgs = joinArgs(pkgs);
        switch (action) {
            case "update":
                shellCmd = "apt-get update";
                break;
            case "enableX11":
                shellCmd = "apt-get update && apt-get install " + aptFlags + " x11-repo && apt-get update";
                break;
            case "install":
                shellCmd = "apt-get install " + aptFlags + " " + pkgArgs;
                break;
            case "uninstall":
                shellCmd = "apt-get remove -y " + pkgArgs;
                break;
            case "upgrade":
                shellCmd = "apt-get install " + aptFlags + " --only-upgrade " + pkgArgs;
                break;
            case "upgradeAll":
                shellCmd = "apt-get update && apt-get upgrade " + aptFlags;
                break;
            default:
                return err("Unsupported package action: " + action);
        }

        ActiveJob job;
        synchronized (JOB_LOCK) {
            if (activeJob != null && activeJob.running) {
                return err("Another package job is already running");
            }
            job = new ActiveJob("pkg-" + JOB_SEQ.getAndIncrement());
            activeJob = job;
        }

        job.appendLine("$ " + shellCmd);
        JOB_EXECUTOR.execute(() -> runJobProcess(job, shellCmd));

        JSONObject res = new JSONObject();
        res.put("ok", true);
        res.put("jobId", job.id);
        return res;
    }

    private static String joinArgs(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(' ');
            sb.append(items.get(i));
        }
        return sb.toString();
    }

    private static void runJobProcess(ActiveJob job, String shellCmd) {
        try {
            String prefix = TermuxPackages.prefixDir();
            String home = TermuxPackages.homeDir();
            ProcessBuilder pb = new ProcessBuilder(prefix + "/bin/sh", "-c", shellCmd);
            File homeFile = new File(home);
            if (homeFile.isDirectory()) pb.directory(homeFile);
            Map<String, String> env = pb.environment();
            env.remove("CLASSPATH");
            env.put("HOME", home);
            env.put("PREFIX", prefix);
            env.put("TMPDIR", prefix + "/tmp");
            env.put("LANG", "en_US.UTF-8");
            env.put("DEBIAN_FRONTEND", "noninteractive");
            env.put("APT_LISTCHANGES_FRONTEND", "none");
            env.put("PATH", prefix + "/bin:" + TermuxPackages.envOr("PATH", "/system/bin"));
            File ldPreload = new File(prefix + "/lib/libtermux-exec-ld-preload.so");
            if (ldPreload.exists()) {
                env.put("LD_PRELOAD", ldPreload.getAbsolutePath());
            }
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            job.process = proc;

            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    job.appendLine(line);
                }
            }
            job.exitCode = proc.waitFor();
            job.appendLine(job.exitCode == 0 ? "[Done · exit 0]" : "[Failed · exit " + job.exitCode + "]");
        } catch (Throwable t) {
            job.exitCode = 1;
            job.appendLine("[Error: " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName()) + "]");
        } finally {
            job.process = null;
            job.running = false;
        }
    }

    static JSONObject handlePkgJobPoll(JSONObject req) throws Exception {
        String jobId = req.optString("jobId", "");
        int since = req.optInt("since", 0);
        ActiveJob job = activeJob;
        if (job == null || (!jobId.isEmpty() && !jobId.equals(job.id))) {
            return err("Job not found");
        }
        JSONArray outLines = new JSONArray();
        int totalLines;
        synchronized (job) {
            totalLines = job.droppedLines + job.lines.size();
            int startIdx = Math.max(0, since - job.droppedLines);
            for (int i = startIdx; i < job.lines.size(); i++) {
                outLines.put(job.lines.get(i));
            }
        }
        JSONObject res = new JSONObject();
        res.put("ok", true);
        res.put("jobId", job.id);
        res.put("running", job.running);
        res.put("exitCode", job.exitCode);
        res.put("totalLines", totalLines);
        res.put("lines", outLines);
        return res;
    }

    static JSONObject handlePkgJobCancel(JSONObject req) throws Exception {
        ActiveJob job = activeJob;
        if (job != null && job.running) {
            Process p = job.process;
            if (p != null) {
                p.destroyForcibly();
            }
            job.appendLine("[Cancelled by user]");
        }
        JSONObject res = new JSONObject();
        res.put("ok", true);
        return res;
    }
}
