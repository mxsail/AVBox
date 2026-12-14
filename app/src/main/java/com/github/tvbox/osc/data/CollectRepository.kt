package com.github.tvbox.osc.data

import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.util.SyncHooks
import kotlinx.coroutines.flow.Flow

interface CollectRepository {

    fun currentCid(): String

    suspend fun isVodCollect(sourceKey: String?, vodId: String?): Boolean

    suspend fun allVodCollect(): List<VodCollect>

    fun observeAll(): Flow<List<VodCollect>>

    suspend fun insertVodCollect(sourceKey: String?, vodInfo: VodInfo)

    suspend fun deleteVodCollect(sourceKey: String?, vodInfo: VodInfo)

    suspend fun deleteVodCollect(id: Int)

    suspend fun deleteVodCollectAll()
}

internal class RoomCollectRepository(
    private val collects: () -> VodCollectDao,
) : CollectRepository {

    override fun currentCid(): String = CurrentSubscription.cid()

    override suspend fun isVodCollect(sourceKey: String?, vodId: String?): Boolean {
        val record = collects().getVodCollect(CurrentSubscription.cid(), sourceKey, vodId)
        return record != null
    }

    override suspend fun allVodCollect(): List<VodCollect> = collects().getAll()

    override fun observeAll(): Flow<List<VodCollect>> = collects().observeAll()

    override suspend fun insertVodCollect(sourceKey: String?, vodInfo: VodInfo) {
        val cid = CurrentSubscription.cid()
        val dao = collects()
        if (dao.getVodCollect(cid, sourceKey, vodInfo.id) != null) {
            return
        }
        val record = VodCollect()
        record.cid = cid
        record.sourceKey = sourceKey
        record.vodId = vodInfo.id
        record.updateTime = System.currentTimeMillis()
        record.name = vodInfo.name
        record.pic = vodInfo.pic
        dao.insert(record)
        SyncHooks.onCollectUpsert?.invoke(sourceKey ?: "", vodInfo.id ?: "", vodInfo.name, vodInfo.pic, record.updateTime)
    }

    override suspend fun deleteVodCollect(id: Int) {
        val existing = collects().getVodCollect(id)
        collects().delete(id)
        if (existing != null) {
            SyncHooks.onCollectDelete?.invoke(existing.sourceKey ?: "", existing.vodId ?: "")
        }
    }

    override suspend fun deleteVodCollect(sourceKey: String?, vodInfo: VodInfo) {
        val dao = collects()
        val record = dao.getVodCollect(CurrentSubscription.cid(), sourceKey, vodInfo.id)
        if (record != null) {
            dao.delete(record)
            SyncHooks.onCollectDelete?.invoke(sourceKey ?: "", vodInfo.id ?: "")
        }
    }

    override suspend fun deleteVodCollectAll() {
        collects().deleteAll()
        SyncHooks.onCollectClear?.invoke()
    }
}
