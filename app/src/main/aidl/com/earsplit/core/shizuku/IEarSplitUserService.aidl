package com.earsplit.core.shizuku;
import com.earsplit.core.shizuku.IPlaybackSnapshotListener;
import com.earsplit.core.shizuku.PlaybackSnapshotParcel;
import com.earsplit.core.shizuku.AppOpRollbackParcel;

interface IEarSplitUserService {
    void open(IPlaybackSnapshotListener listener) = 1;
    List<PlaybackSnapshotParcel> snapshots() = 2;
    void syncRollback(in List<AppOpRollbackParcel> entries) = 3;
    boolean configureFocus(boolean enabled, in int[] approvedUids) = 4;
    String readMode(String pkg, int uid, String op) = 5;
    void writeMode(String pkg, int uid, String op, String mode) = 6;
    void close() = 7;
    String diagnosticDump(in int[] uids, in int[] sessionIds) = 8;
    void destroy() = 16777114;
}
