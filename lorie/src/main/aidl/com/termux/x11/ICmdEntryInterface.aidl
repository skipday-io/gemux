package com.termux.x11;

import android.os.Bundle;
import android.os.ParcelFileDescriptor;

// This interface is used by utility on termux side.
interface ICmdEntryInterface {
    ParcelFileDescriptor getXConnection();
    ParcelFileDescriptor getLogcatOutput();
    void reportFatalError(String message);
    void windowChanged(in Surface surface);
    void cursorWindowChanged(in Surface surface);
    boolean isProbing();
    void probeDrawn(int pixel);

    // Native zero-daemon shell & file manager RPC (executed inside Termux UID)
    String runShellRpc(String action, String payloadJson);
    byte[] readFileBytes(String path, int maxBytes);
    ParcelFileDescriptor openFileFd(String path);

    // Native PTY terminal sessions (executed inside Termux UID)
    Bundle openTerminal(String cwd, int cols, int rows);
    void resizeTerminal(int pid, int cols, int rows);
    void closeTerminal(int pid);
}
