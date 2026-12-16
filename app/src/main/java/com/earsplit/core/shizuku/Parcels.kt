package com.earsplit.core.shizuku

import android.os.Parcelable
import com.earsplit.model.PlaybackStreamSnapshot
import kotlinx.parcelize.Parcelize

@Parcelize
data class PlaybackSnapshotParcel(
    val piid: Int, val uid: Int, val pid: Int, val sessionId: Int,
    val playerState: Int, val playerType: Int, val usage: Int,
) : Parcelable {
    fun snapshot() = PlaybackStreamSnapshot(piid, uid, pid, sessionId, playerState, playerType, usage)
}

@Parcelize
data class AppOpRollbackParcel(
    val packageName: String, val uid: Int, val opName: String, val originalMode: String,
) : Parcelable
