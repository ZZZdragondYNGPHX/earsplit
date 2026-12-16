package com.earsplit.core.shizuku;
import com.earsplit.core.shizuku.PlaybackSnapshotParcel;

oneway interface IPlaybackSnapshotListener {
    void onSnapshots(in List<PlaybackSnapshotParcel> streams);
    void onLog(String message);
    void onFailure(boolean focusOnly, String reason);
}
