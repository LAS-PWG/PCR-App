package com.example.data.local

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.dataUsageStore by preferencesDataStore(name = "pcrs_data_usage_prefs")

data class DailyDataUsageState(
    val dateKey: String = todayDateKey(),
    val uploadedBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val photoUploadsToday: Int = 0,
    val syncCallsToday: Int = 0,
    val dailyLimitMb: Int = 50
) {
    val totalBytes: Long get() = uploadedBytes + downloadedBytes
    val dailyLimitBytes: Long get() = dailyLimitMb.coerceAtLeast(1).toLong() * 1024L * 1024L
    val usageFraction: Float get() = (totalBytes.toFloat() / dailyLimitBytes.toFloat()).coerceIn(0f, 1f)
    val isNearLimit: Boolean get() = usageFraction >= 0.80f && usageFraction < 1.0f
    val isOverLimit: Boolean get() = totalBytes >= dailyLimitBytes

    val totalFormatted: String get() = formatBytes(totalBytes)
    val uploadedFormatted: String get() = formatBytes(uploadedBytes)
    val downloadedFormatted: String get() = formatBytes(downloadedBytes)
    val remainingFormatted: String get() = formatBytes((dailyLimitBytes - totalBytes).coerceAtLeast(0L))

    companion object {
        fun todayDateKey(): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        fun formatBytes(bytes: Long): String {
            val safe = bytes.coerceAtLeast(0L)
            return when {
                safe < 1024L -> "$safe B"
                safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
                else -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
            }
        }
    }
}

class DailyDataUsageTracker(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val uid = Process.myUid()

    private var lastUidTx: Long = readUidTx()
    private var lastUidRx: Long = readUidRx()

    private val _usage = MutableStateFlow(DailyDataUsageState())
    val usage: StateFlow<DailyDataUsageState> = _usage.asStateFlow()

    private object Keys {
        val DATE_KEY = stringPreferencesKey("usage_date_key")
        val UPLOADED_BYTES = longPreferencesKey("usage_uploaded_bytes")
        val DOWNLOADED_BYTES = longPreferencesKey("usage_downloaded_bytes")
        val PHOTO_UPLOADS = intPreferencesKey("usage_photo_uploads")
        val SYNC_CALLS = intPreferencesKey("usage_sync_calls")
        val DAILY_LIMIT_MB = intPreferencesKey("usage_daily_limit_mb")
        val LAST_SAVED_UID_TX = longPreferencesKey("usage_last_uid_tx")
        val LAST_SAVED_UID_RX = longPreferencesKey("usage_last_uid_rx")
    }

    init {
        scope.launch {
            loadAndSyncTrafficStats()
        }
    }

    private fun readUidTx(): Long {
        val raw = TrafficStats.getUidTxBytes(uid)
        return if (raw == TrafficStats.UNSUPPORTED.toLong() || raw < 0L) -1L else raw
    }

    private fun readUidRx(): Long {
        val raw = TrafficStats.getUidRxBytes(uid)
        return if (raw == TrafficStats.UNSUPPORTED.toLong() || raw < 0L) -1L else raw
    }

    suspend fun refreshFromSystemStats() {
        loadAndSyncTrafficStats()
    }

    private suspend fun loadAndSyncTrafficStats() {
        mutex.withLock {
            val today = DailyDataUsageState.todayDateKey()
            val prefs = context.dataUsageStore.data.first()
            val savedDate = prefs[Keys.DATE_KEY].orEmpty()
            val limitMb = (prefs[Keys.DAILY_LIMIT_MB] ?: 50).coerceIn(5, 1000)

            var up = if (savedDate == today) prefs[Keys.UPLOADED_BYTES] ?: 0L else 0L
            var down = if (savedDate == today) prefs[Keys.DOWNLOADED_BYTES] ?: 0L else 0L
            val photos = if (savedDate == today) prefs[Keys.PHOTO_UPLOADS] ?: 0 else 0
            val syncs = if (savedDate == today) prefs[Keys.SYNC_CALLS] ?: 0 else 0

            val currentTx = readUidTx()
            val currentRx = readUidRx()
            val prevTx = prefs[Keys.LAST_SAVED_UID_TX] ?: currentTx
            val prevRx = prefs[Keys.LAST_SAVED_UID_RX] ?: currentRx

            if (currentTx >= 0L && prevTx >= 0L) {
                val deltaTx = if (currentTx >= prevTx) currentTx - prevTx else currentTx
                // Only add OS-level delta if it exceeds what OkHttp may already have tracked
                if (deltaTx > 0L && savedDate == today) {
                    up = maxOf(up, up + (deltaTx - (currentTx - lastUidTx).coerceAtLeast(0L)).coerceAtLeast(0L))
                }
            }
            if (currentRx >= 0L && prevRx >= 0L) {
                val deltaRx = if (currentRx >= prevRx) currentRx - prevRx else currentRx
                if (deltaRx > 0L && savedDate == today) {
                    down = maxOf(down, down + (deltaRx - (currentRx - lastUidRx).coerceAtLeast(0L)).coerceAtLeast(0L))
                }
            }

            lastUidTx = currentTx
            lastUidRx = currentRx

            val state = DailyDataUsageState(
                dateKey = today,
                uploadedBytes = up,
                downloadedBytes = down,
                photoUploadsToday = photos,
                syncCallsToday = syncs,
                dailyLimitMb = limitMb
            )
            persistLocked(state, currentTx, currentRx)
            _usage.value = state
        }
    }

    fun recordApiTransfer(
        txBytes: Long,
        rxBytes: Long,
        isPhotoUpload: Boolean = false,
        isSyncCall: Boolean = false
    ) {
        val safeTx = txBytes.coerceAtLeast(0L)
        val safeRx = rxBytes.coerceAtLeast(0L)
        scope.launch {
            mutex.withLock {
                val today = DailyDataUsageState.todayDateKey()
                val cur = _usage.value
                val base = if (cur.dateKey == today) cur else DailyDataUsageState(
                    dateKey = today,
                    dailyLimitMb = cur.dailyLimitMb
                )
                val updated = base.copy(
                    uploadedBytes = base.uploadedBytes + safeTx,
                    downloadedBytes = base.downloadedBytes + safeRx,
                    photoUploadsToday = base.photoUploadsToday + if (isPhotoUpload) 1 else 0,
                    syncCallsToday = base.syncCallsToday + if (isSyncCall) 1 else 0
                )
                lastUidTx = readUidTx()
                lastUidRx = readUidRx()
                persistLocked(updated, lastUidTx, lastUidRx)
                _usage.value = updated
            }
        }
    }

    suspend fun updateDailyLimitMb(limitMb: Int) {
        val clamped = limitMb.coerceIn(5, 1000)
        mutex.withLock {
            val updated = _usage.value.copy(dailyLimitMb = clamped)
            persistLocked(updated, lastUidTx, lastUidRx)
            _usage.value = updated
        }
    }

    suspend fun resetTodayUsage() {
        mutex.withLock {
            val today = DailyDataUsageState.todayDateKey()
            val updated = DailyDataUsageState(
                dateKey = today,
                dailyLimitMb = _usage.value.dailyLimitMb
            )
            lastUidTx = readUidTx()
            lastUidRx = readUidRx()
            persistLocked(updated, lastUidTx, lastUidRx)
            _usage.value = updated
        }
    }

    private suspend fun persistLocked(state: DailyDataUsageState, uidTx: Long, uidRx: Long) {
        context.dataUsageStore.edit { prefs ->
            prefs[Keys.DATE_KEY] = state.dateKey
            prefs[Keys.UPLOADED_BYTES] = state.uploadedBytes
            prefs[Keys.DOWNLOADED_BYTES] = state.downloadedBytes
            prefs[Keys.PHOTO_UPLOADS] = state.photoUploadsToday
            prefs[Keys.SYNC_CALLS] = state.syncCallsToday
            prefs[Keys.DAILY_LIMIT_MB] = state.dailyLimitMb
            if (uidTx >= 0L) prefs[Keys.LAST_SAVED_UID_TX] = uidTx
            if (uidRx >= 0L) prefs[Keys.LAST_SAVED_UID_RX] = uidRx
        }
    }
}
