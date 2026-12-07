package com.example.data.local

import com.example.data.model.AppSettings
import com.example.data.model.LanPeer
import com.example.data.model.TransferStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class LanDropRepository(
    private val historyDao: TransferHistoryDao,
    private val trustedDao: TrustedDeviceDao,
    val preferences: AppPreferencesRepository
) {
    val historyFlow: Flow<List<TransferHistoryEntity>> = historyDao.observeAll()
    val trustedDevicesFlow: Flow<List<TrustedDeviceEntity>> = trustedDao.observeAll()
    val settingsFlow: Flow<AppSettings> = preferences.settingsFlow

    val statsFlow: Flow<TransferStats> = combine(
        historyDao.observeCompletedCount(),
        historyDao.observeTotalSentBytes(),
        historyDao.observeTotalReceivedBytes()
    ) { count, sent, received ->
        TransferStats(
            totalCount = count,
            sentBytes = sent,
            receivedBytes = received
        )
    }

    suspend fun recordHistory(entity: TransferHistoryEntity): Long = historyDao.insert(entity)

    suspend fun deleteHistoryItem(id: Long) = historyDao.deleteById(id)

    suspend fun clearAllHistory() = historyDao.clearAll()

    suspend fun isDeviceTrustedForAutoAccept(deviceId: String): Boolean {
        if (deviceId.isBlank()) return false
        return trustedDao.findById(deviceId)?.autoAccept == true
    }

    suspend fun trustPeer(peer: LanPeer, autoAccept: Boolean = true) {
        trustedDao.upsert(
            TrustedDeviceEntity(
                deviceId = peer.id,
                alias = peer.alias,
                deviceModel = peer.deviceModel,
                deviceType = peer.deviceType.name,
                lastKnownIp = peer.ipAddress,
                lastKnownPort = peer.port,
                autoAccept = autoAccept,
                lastSeenAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun trustSender(
        deviceId: String,
        alias: String,
        model: String,
        deviceType: String,
        ip: String,
        port: Int
    ) {
        if (deviceId.isBlank()) return
        trustedDao.upsert(
            TrustedDeviceEntity(
                deviceId = deviceId,
                alias = alias,
                deviceModel = model,
                deviceType = deviceType,
                lastKnownIp = ip,
                lastKnownPort = port,
                autoAccept = true,
                lastSeenAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun setTrustedAutoAccept(deviceId: String, autoAccept: Boolean) {
        trustedDao.updateAutoAccept(deviceId, autoAccept)
    }

    suspend fun removeTrustedDevice(deviceId: String) {
        trustedDao.deleteById(deviceId)
    }
}
