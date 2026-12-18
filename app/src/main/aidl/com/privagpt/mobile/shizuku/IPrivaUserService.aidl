package com.privagpt.mobile.shizuku;

interface IPrivaUserService {
    int getUid();
    long pingLatencyUs();
    boolean tapNode(int x, int y);
    boolean swipe(int x1, int y1, int x2, int y2, int durationMs);
    boolean pressKey(int keyCode);
    boolean inputText(String text);
    boolean launchApp(String packageName);
    boolean forceStopApp(String packageName);
    boolean setSystemSetting(String table, String key, String value);
    boolean grantSelfAppOps(String packageName);
    String dumpUiXml();
    String captureScreenToFile(String outputPath);
    String runShellCommand(String command, int timeoutMs);
    void destroy();
}
