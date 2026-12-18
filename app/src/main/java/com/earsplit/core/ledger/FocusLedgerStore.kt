package com.earsplit.core.ledger

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.earsplit.core.audiofx.DEFAULT_VOLUME_PERCENT
import com.earsplit.model.ChannelRoute
import kotlinx.coroutines.flow.first

const val FOCUS = "TAKE_AUDIO_FOCUS"
const val PLAY = "PLAY_AUDIO"

data class LedgerEntry(
    val packageName: String, val uid: Int, val opName: String, val originalMode: String,
    val modifiedAt: Long,
)

data class PreApprovedAppRecord(
    val packageName: String, val uid: Int, val defaultRoute: ChannelRoute,
    val allowConcurrent: Boolean, val forceAppOpsMute: Boolean,
    val volumePercent: Int = DEFAULT_VOLUME_PERCENT,
)

internal fun decodeApproval(row: String): PreApprovedAppRecord {
    val fields = row.split('|')
    require(fields.size in 5..6) { "预授权记录列数错误" }
    val (pkg, uid, route, allow, force) = fields
    return PreApprovedAppRecord(pkg, uid.toInt(), ChannelRoute.valueOf(route),
        allow.toBooleanStrict(), force.toBooleanStrict(),
        fields.getOrNull(5)?.toInt()?.coerceIn(0, 100) ?: DEFAULT_VOLUME_PERCENT)
}

internal fun encodeApproval(r: PreApprovedAppRecord) =
    "${r.packageName}|${r.uid}|${r.defaultRoute}|${r.allowConcurrent}|${r.forceAppOpsMute}|${r.volumePercent}"

interface LedgerStore {
    suspend fun entries(): List<LedgerEntry>
    suspend fun record(entry: LedgerEntry)
    suspend fun forget(entry: LedgerEntry)
    suspend fun approvals(): List<PreApprovedAppRecord>
    suspend fun saveApprovals(records: Collection<PreApprovedAppRecord>)
}

private val Context.routingData by preferencesDataStore("earsplit")

class FocusLedgerStore(context: Context) : LedgerStore {
    private val data = context.applicationContext.routingData
    private val ledger = stringSetPreferencesKey("ledger")
    private val approved = stringSetPreferencesKey("approved")

    // 包名、操作名、模式、数字、枚举值中均不含竖线。损坏记录抛错，禁止覆盖原账本。
    private fun encode(e: LedgerEntry) =
        "${e.packageName}|${e.uid}|${e.opName}|${e.originalMode}|${e.modifiedAt}"

    override suspend fun entries() = data.data.first()[ledger].orEmpty().map {
        val (pkg, uid, op, mode, time) = it.split('|')
        LedgerEntry(pkg, uid.toInt(), op, mode, time.toLong())
    }

    override suspend fun record(entry: LedgerEntry) {
        data.edit {
            val current = it[ledger].orEmpty()
            check(current.none { row -> row.startsWith("${entry.packageName}|${entry.uid}|${entry.opName}|") })
            it[ledger] = current + encode(entry)
        }
    }

    override suspend fun forget(entry: LedgerEntry) {
        data.edit { it[ledger] = it[ledger].orEmpty() - encode(entry) }
    }

    override suspend fun approvals() = data.data.first()[approved].orEmpty().map(::decodeApproval)

    override suspend fun saveApprovals(records: Collection<PreApprovedAppRecord>) {
        data.edit { it[approved] = records.mapTo(mutableSetOf(), ::encodeApproval) }
    }
}
