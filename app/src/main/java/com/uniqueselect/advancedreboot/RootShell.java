package com.uniqueselect.advancedreboot;

import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.LinkedList;
import java.util.concurrent.atomic.AtomicLong;

public final class RootShell {
    private static final String TAG = "USAdvReboot_Root";
    private static final RootShell INSTANCE = new RootShell();

    private final Object shellLock = new Object();
    private final AtomicLong seq = new AtomicLong(1);

    private Process rootProcess;
    private BufferedWriter rootWriter;
    private BufferedReader rootReader;
    private Thread stderrThread;
    private final Object errLock = new Object();
    private final LinkedList<String> errLines = new LinkedList<String>();
    private boolean errEof = false;

    public static final class ExecResult {
        public final int errno;
        public final String stdout;
        public final String stderr;

        public ExecResult(int errno, String stdout, String stderr) {
            this.errno = errno;
            this.stdout = stdout == null ? "" : stdout;
            this.stderr = stderr == null ? "" : stderr;
        }
    }

    private RootShell() {}

    public static RootShell getInstance() {
        return INSTANCE;
    }

    private void ensureOpen() throws Exception {
        boolean alive = false;
        if (rootProcess != null) {
            try {
                rootProcess.exitValue();
                alive = false;
            } catch (IllegalThreadStateException e) {
                alive = true;
            }
        }
        if (!alive) {
            closeLocked();
            ProcessBuilder pb = new ProcessBuilder("su");
            pb.redirectErrorStream(false);
            rootProcess = pb.start();
            rootWriter = new BufferedWriter(new OutputStreamWriter(rootProcess.getOutputStream(), "UTF-8"));
            rootReader = new BufferedReader(new InputStreamReader(rootProcess.getInputStream(), "UTF-8"));
            final BufferedReader errReader = new BufferedReader(new InputStreamReader(rootProcess.getErrorStream(), "UTF-8"));
            synchronized (errLock) {
                errLines.clear();
                errEof = false;
            }
            stderrThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        String line;
                        while ((line = errReader.readLine()) != null) {
                            synchronized (errLock) {
                                errLines.add(line);
                                errLock.notifyAll();
                            }
                        }
                    } catch (Exception ignored) {
                    } finally {
                        synchronized (errLock) {
                            errEof = true;
                            errLock.notifyAll();
                        }
                        try { errReader.close(); } catch (Exception ignored) {}
                    }
                }
            }, "USAdvReboot-SuErr");
            stderrThread.setDaemon(true);
            stderrThread.start();
            Log.d(TAG, "Persistent su session opened");
        }
    }

    private void closeLocked() {
        if (rootWriter != null) {
            try {
                rootWriter.write("exit\n");
                rootWriter.flush();
                rootWriter.close();
            } catch (Exception ignored) {}
            rootWriter = null;
        }
        if (rootReader != null) {
            try { rootReader.close(); } catch (Exception ignored) {}
            rootReader = null;
        }
        if (rootProcess != null) {
            try { rootProcess.destroy(); } catch (Exception ignored) {}
            rootProcess = null;
        }
        synchronized (errLock) {
            errEof = true;
            errLock.notifyAll();
        }
    }

    public void close() {
        synchronized (shellLock) {
            closeLocked();
        }
    }

    public ExecResult exec(String rawCmd) {
        synchronized (shellLock) {
            try {
                ensureOpen();
                long id = seq.getAndIncrement();
                String outMarker = "__USAR_OUT_" + id + "__";
                String errMarker = "__USAR_ERR_" + id + "__";

                synchronized (errLock) {
                    errLines.clear();
                }

                String fullCmd = "(\n" + (rawCmd == null ? "" : rawCmd) + "\n)\n";
                rootWriter.write(fullCmd);
                rootWriter.write("__usar_ec=$?\n");
                rootWriter.write("echo \"" + outMarker + ":$__usar_ec\"\n");
                rootWriter.write("echo \"" + errMarker + "\" >&2\n");
                rootWriter.flush();

                int errno = 0;
                StringBuilder stdout = new StringBuilder();
                boolean gotOutMarker = false;
                String outPrefix = outMarker + ":";
                String line;
                while ((line = rootReader.readLine()) != null) {
                    int markerIdx = line.indexOf(outPrefix);
                    if (markerIdx >= 0) {
                        if (markerIdx > 0) {
                            if (stdout.length() > 0) stdout.append('\n');
                            stdout.append(line.substring(0, markerIdx));
                        }
                        String codeStr = line.substring(markerIdx + outPrefix.length()).trim();
                        try {
                            errno = Integer.parseInt(codeStr);
                        } catch (Exception e) {
                            errno = 0;
                        }
                        gotOutMarker = true;
                        break;
                    }
                    if (stdout.length() > 0) stdout.append('\n');
                    stdout.append(line);
                }

                StringBuilder stderr = new StringBuilder();
                if (gotOutMarker) {
                    long deadline = System.currentTimeMillis() + 500L;
                    synchronized (errLock) {
                        while (true) {
                            boolean foundErrMarker = false;
                            while (!errLines.isEmpty()) {
                                String el = errLines.removeFirst();
                                int errIdx = el.indexOf(errMarker);
                                if (errIdx >= 0) {
                                    if (errIdx > 0) {
                                        if (stderr.length() > 0) stderr.append('\n');
                                        stderr.append(el.substring(0, errIdx));
                                    }
                                    foundErrMarker = true;
                                    break;
                                }
                                if (stderr.length() > 0) stderr.append('\n');
                                stderr.append(el);
                            }
                            if (foundErrMarker || errEof) break;
                            long rem = deadline - System.currentTimeMillis();
                            if (rem <= 0) break;
                            errLock.wait(rem);
                        }
                    }
                } else {
                    closeLocked();
                    errno = -1;
                    stderr.append("Root shell closed.");
                }

                return new ExecResult(errno, stdout.toString(), stderr.toString());
            } catch (Exception e) {
                Log.w(TAG, "Root exec failed: " + e.getMessage());
                closeLocked();
                return new ExecResult(-1, "", e.getMessage() == null ? "Root unavailable" : e.getMessage());
            }
        }
    }

    public static String formatDeviceName() {
        String mfg = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String model = Build.MODEL == null ? "" : Build.MODEL.trim();
        if (model.isEmpty()) return mfg.isEmpty() ? "Android Device" : mfg;
        if (mfg.isEmpty()) return model;
        if (model.toLowerCase().startsWith(mfg.toLowerCase())) return model;
        return mfg.substring(0, 1).toUpperCase() + mfg.substring(1) + " " + model;
    }

    public static String formatUptime() {
        long sec = SystemClock.elapsedRealtime() / 1000L;
        long days = sec / 86400L;
        long hrs = (sec % 86400L) / 3600L;
        long mins = (sec % 3600L) / 60L;
        if (days > 0) return days + "d " + hrs + "h";
        if (hrs > 0) return hrs + "h " + mins + "m";
        return Math.max(1L, mins) + "m";
    }

    public JSONObject probeEnvironment() {
        JSONObject result = new JSONObject();
        try {
            result.put("deviceName", formatDeviceName());
            result.put("androidVersion", Build.VERSION.RELEASE == null ? "?" : Build.VERSION.RELEASE);
            result.put("apiLevel", Build.VERSION.SDK_INT);
            result.put("uptime", formatUptime());
            result.put("userspaceSupported", Build.VERSION.SDK_INT >= 30);

            String script =
                    "ROOT_MGR='Root Shell'\n"
                    + "ROOT_VER=''\n"
                    + "if [ -d /data/adb/ksu ] || command -v ksud >/dev/null 2>&1; then\n"
                    + "  ROOT_MGR='KernelSU'\n"
                    + "  ROOT_VER=\"$(ksud -V 2>/dev/null | head -n 1)\"\n"
                    + "elif [ -d /data/adb/ap ] || command -v apd >/dev/null 2>&1; then\n"
                    + "  ROOT_MGR='APatch'\n"
                    + "  ROOT_VER=\"$(apd -V 2>/dev/null | head -n 1)\"\n"
                    + "elif [ -d /data/adb/magisk ] || command -v magisk >/dev/null 2>&1; then\n"
                    + "  ROOT_MGR='Magisk'\n"
                    + "  ROOT_VER=\"$(magisk -v 2>/dev/null | head -n 1)\"\n"
                    + "else\n"
                    + "  ROOT_VER=\"$(su -v 2>/dev/null | head -n 1)\"\n"
                    + "fi\n"
                    + "echo \"__UID__=$(id -u 2>/dev/null)\"\n"
                    + "echo \"__MGR__=$ROOT_MGR\"\n"
                    + "echo \"__VER__=$ROOT_VER\"\n"
                    + "echo \"__SLOT__=$(getprop ro.boot.slot_suffix 2>/dev/null)\"\n"
                    + "echo \"__AB__=$(getprop ro.build.ab_update 2>/dev/null)\"\n"
                    + "echo \"__SE__=$(getenforce 2>/dev/null)\"\n"
                    + "echo \"__USR__=$(getprop ro.init.userspace_reboot.is_supported 2>/dev/null)\"\n";

            ExecResult res = exec(script);
            boolean rootAvailable = false;
            String rootManager = "No Root Access";
            String rootVersion = "";
            String slotSuffix = "";
            String abUpdate = "";
            String selinux = "";
            String userspaceProp = "";

            if (res.errno == 0 || res.stdout.contains("__UID__=")) {
                String[] lines = res.stdout.split("\n");
                for (String raw : lines) {
                    String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
                    if (line.startsWith("__UID__=")) {
                        rootAvailable = "0".equals(line.substring(8).trim());
                    } else if (line.startsWith("__MGR__=")) {
                        rootManager = line.substring(8).trim();
                    } else if (line.startsWith("__VER__=")) {
                        rootVersion = line.substring(8).trim();
                    } else if (line.startsWith("__SLOT__=")) {
                        slotSuffix = line.substring(9).trim();
                    } else if (line.startsWith("__AB__=")) {
                        abUpdate = line.substring(7).trim();
                    } else if (line.startsWith("__SE__=")) {
                        selinux = line.substring(7).trim();
                    } else if (line.startsWith("__USR__=")) {
                        userspaceProp = line.substring(8).trim();
                    }
                }
            }

            String slotLabel = "Standard";
            if ("_a".equalsIgnoreCase(slotSuffix) || "a".equalsIgnoreCase(slotSuffix)) {
                slotLabel = "Slot A";
            } else if ("_b".equalsIgnoreCase(slotSuffix) || "b".equalsIgnoreCase(slotSuffix)) {
                slotLabel = "Slot B";
            } else if ("true".equalsIgnoreCase(abUpdate)) {
                slotLabel = "A/B Seamless";
            }

            result.put("rootAvailable", rootAvailable);
            result.put("rootManager", rootAvailable ? rootManager : "No Root Access");
            result.put("rootVersion", rootAvailable ? rootVersion : "");
            result.put("slotLabel", slotLabel);
            result.put("selinux", selinux.isEmpty() ? "Unknown" : selinux);
            if ("1".equals(userspaceProp) || "true".equalsIgnoreCase(userspaceProp)) {
                result.put("userspaceSupported", true);
            }
            if (!rootAvailable && !res.stderr.isEmpty()) {
                result.put("error", res.stderr);
            }
        } catch (Exception e) {
            try {
                result.put("rootAvailable", false);
                result.put("rootManager", "No Root Access");
                result.put("slotLabel", "Standard");
                result.put("selinux", "Unknown");
                result.put("error", e.getMessage());
            } catch (Exception ignored) {}
        }
        return result;
    }

    public JSONObject executePowerAction(String actionId, boolean syncBeforeReboot) {
        JSONObject out = new JSONObject();
        try {
            out.put("action", actionId);

            if ("userspace".equals(actionId) && Build.VERSION.SDK_INT < 30) {
                out.put("ok", false);
                out.put("rootAvailable", true);
                out.put("message", "Userspace reboot requires Android 11 or newer. Try Soft Reboot instead.");
                return out;
            }

            // Verify root first so denial is reported explicitly
            ExecResult idCheck = exec("id -u");
            boolean isRoot = "0".equals(idCheck.stdout.trim());
            if (!isRoot) {
                out.put("ok", false);
                out.put("rootAvailable", false);
                out.put("message", "Root permission required. Allow root access in Magisk, KernelSU, or APatch.");
                return out;
            }

            String syncPrefix = syncBeforeReboot ? "sync; " : "";
            String cmd;
            String label;

            if ("reboot".equals(actionId)) {
                label = "Rebooting device…";
                cmd = syncPrefix + "svc power reboot || setprop sys.powerctl reboot || reboot";
            } else if ("shutdown".equals(actionId)) {
                label = "Shutting down device…";
                cmd = syncPrefix + "svc power shutdown || setprop sys.powerctl shutdown || reboot -p";
            } else if ("recovery".equals(actionId)) {
                label = "Rebooting to Recovery…";
                cmd = syncPrefix + "svc power reboot recovery || setprop sys.powerctl reboot,recovery || reboot recovery";
            } else if ("bootloader".equals(actionId)) {
                label = "Rebooting to Bootloader…";
                cmd = syncPrefix + "svc power reboot bootloader || setprop sys.powerctl reboot,bootloader || reboot bootloader";
            } else if ("fastbootd".equals(actionId)) {
                label = "Rebooting to Fastbootd…";
                cmd = syncPrefix + "svc power reboot fastboot || setprop sys.powerctl reboot,fastboot || reboot fastboot";
            } else if ("soft_reboot".equals(actionId)) {
                label = "Performing Soft Reboot…";
                cmd = syncPrefix + "setprop ctl.restart zygote || killall zygote zygote64 || pkill -f zygote";
            } else if ("userspace".equals(actionId)) {
                label = "Performing Userspace Reboot…";
                cmd = syncPrefix + "svc power reboot userspace || setprop sys.powerctl reboot,userspace || reboot userspace";
            } else if ("safe_mode".equals(actionId)) {
                label = "Rebooting into Safe Mode…";
                cmd = syncPrefix + "setprop persist.sys.safemode 1 && (svc power reboot || setprop sys.powerctl reboot || reboot)";
            } else if ("download".equals(actionId)) {
                label = "Rebooting to Download Mode…";
                cmd = syncPrefix + "svc power reboot download || setprop sys.powerctl reboot,download || reboot download";
            } else if ("edl".equals(actionId)) {
                label = "Rebooting to EDL (9008) Mode…";
                cmd = syncPrefix + "svc power reboot edl || setprop sys.powerctl reboot,edl || reboot edl";
            } else if ("restart_systemui".equals(actionId)) {
                label = "SystemUI restarted.";
                cmd = "pkill -x com.android.systemui || pkill -f com.android.systemui || killall com.android.systemui";
            } else if ("screen_off".equals(actionId)) {
                label = "Screen locked.";
                cmd = "input keyevent 26";
            } else {
                out.put("ok", false);
                out.put("rootAvailable", true);
                out.put("message", "Unknown power action.");
                return out;
            }

            ExecResult res = exec(cmd);
            boolean isRebootingAction = !("restart_systemui".equals(actionId) || "screen_off".equals(actionId));

            // Note: Reboot commands may terminate the shell (-1) as the OS shuts down.
            if (res.errno == 0 || isRebootingAction) {
                out.put("ok", true);
                out.put("rootAvailable", true);
                out.put("message", label);
            } else {
                out.put("ok", false);
                out.put("rootAvailable", true);
                String errMsg = res.stderr.trim();
                out.put("message", errMsg.isEmpty() ? "Command returned code " + res.errno : errMsg);
            }
        } catch (Exception e) {
            try {
                out.put("ok", false);
                out.put("message", e.getMessage() == null ? "Execution failed." : e.getMessage());
            } catch (Exception ignored) {}
        }
        return out;
    }
}
