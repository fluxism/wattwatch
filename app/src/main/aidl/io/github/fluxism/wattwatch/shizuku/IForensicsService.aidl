package io.github.fluxism.wattwatch.shizuku;

import android.os.ParcelFileDescriptor;
import io.github.fluxism.wattwatch.shizuku.ProcessSnapshot;
import io.github.fluxism.wattwatch.shizuku.AppPolicyState;

interface IForensicsService {
    // Standard Shizuku UserService teardown transaction ID
    void destroy() = 16777114;

    int getPrivilegeUid() = 1;

    // Streams IBinder.dump(fd, args) over a pipe to bypass the 1 MB Binder limit
    ParcelFileDescriptor dumpServicePipe(String serviceName, in String[] args) = 2;

    // Live running processes + PSS/PrivateDirty RAM via IActivityManager
    List<ProcessSnapshot> getRunningProcesses() = 3;

    // Standby buckets for all apps (via am / IUsageStatsManager)
    ParcelFileDescriptor getStandbyBucketsPipe() = 4;

    // Power save (Doze) whitelist arrays
    String[] getSystemPowerWhitelist() = 5;
    String[] getUserPowerWhitelist() = 6;

    // Crash & system events logcat collector (uses READ_LOGS)
    ParcelFileDescriptor readLogsPipe(String buffer, int tailLines) = 7;

    // Optional root-only kernel wakeup sources (/sys/class/wakeup)
    ParcelFileDescriptor readKernelWakeupsPipe() = 8;

    // Per-app policy inspection
    AppPolicyState getAppPolicy(String packageName, int uid, int userId) = 9;

    // Individual control mutations
    boolean setStandbyBucket(String packageName, int bucket, int userId) = 10;
    boolean setAppOpMode(String packageName, int uid, String opName, int opCode, int mode) = 11;
    boolean setDozeWhitelist(String packageName, boolean whitelisted) = 12;
    boolean forceStopPackage(String packageName, int userId) = 13;
    boolean setPackageSuspended(String packageName, int userId, boolean suspended) = 14;

    // Currently suspended packages across users ("packageName|uid|userId")
    String[] getSuspendedPackages() = 15;

    // Bounded Logcat snapshot for one live process
    String readProcessLogs(int pid, int uid, String processName) = 16;
}
