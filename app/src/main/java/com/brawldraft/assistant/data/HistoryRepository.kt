package com.brawldraft.assistant.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.brawldraft.assistant.data.history.HistoryCodec
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.MatchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.io.IOException

private val HistoryKey = stringPreferencesKey("match_history_json")

/**
 * 战绩本地仓库。
 *
 * 整份历史以 JSON 数组存在 DataStore 的一个键里：记录量小（上限 200 条），
 * 这样读一次就能拿到全量，省掉多次文件 IO。写入全部走 `dataStore.edit`，
 * 天然串行，不会出现并发覆盖。
 *
 * 编解码细节见 [HistoryCodec]（备份导入导出共用同一份归一化逻辑）。
 * JSON 损坏时降级为空列表，绝不让历史数据把界面卡死。
 */
class HistoryRepository(private val dataStore: DataStore<Preferences>) {

    val records: Flow<List<MatchRecord>> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { preferences -> HistoryCodec.decode(preferences[HistoryKey]) }
        .flowOn(Dispatchers.Default)

    /**
     * 按 [MatchRecord.id] 幂等写入：同 id 已存在时用新内容覆盖，但**不会**把用户
     * 已经补录过的比分与战绩抹掉——BP 界面在改动选人后会重发一条待补录记录，
     * 那种自动写入只更新阵容，不碰赛后数据。
     */
    suspend fun save(record: MatchRecord) {
        dataStore.edit { preferences ->
            val current = HistoryCodec.decode(preferences[HistoryKey])
            val existing = current.firstOrNull { it.id == record.id }
            val merged = merge(existing, record)
            val updated = (listOf(merged) + current.filterNot { it.id == record.id })
                .take(HistoryCodec.HISTORY_LIMIT)
            preferences[HistoryKey] = HistoryCodec.encode(updated)
        }
    }

    /** 兼容旧调用点：语义等同 [save]。 */
    suspend fun add(record: MatchRecord) = save(record)

    suspend fun delete(id: String) {
        dataStore.edit { preferences ->
            val current = HistoryCodec.decode(preferences[HistoryKey])
            preferences[HistoryKey] = HistoryCodec.encode(current.filterNot { it.id == id })
        }
    }

    suspend fun clear() {
        dataStore.edit { preferences -> preferences.remove(HistoryKey) }
    }

    /** 备份导入：整份覆盖。 */
    suspend fun replaceAll(records: List<MatchRecord>) {
        dataStore.edit { preferences ->
            preferences[HistoryKey] = HistoryCodec.encode(records.take(HistoryCodec.HISTORY_LIMIT))
        }
    }

    /** 备份导入：按 id 合并，同 id 取 `updatedAt` 较新的那条。 */
    suspend fun mergeAll(records: List<MatchRecord>) {
        dataStore.edit { preferences ->
            val current = HistoryCodec.decode(preferences[HistoryKey])
            val byId = LinkedHashMap<String, MatchRecord>(current.size + records.size)
            current.forEach { byId[it.id] = it }
            records.forEach { incoming ->
                val existing = byId[incoming.id]
                byId[incoming.id] = if (existing == null || incoming.updatedAt >= existing.updatedAt) {
                    incoming
                } else {
                    existing
                }
            }
            val merged = byId.values
                .sortedByDescending { it.timestamp }
                .take(HistoryCodec.HISTORY_LIMIT)
            preferences[HistoryKey] = HistoryCodec.encode(merged)
        }
    }

    /**
     * 自动记录（无比分、无战绩、结果为待补录）只允许更新阵容相关字段，
     * 其余情况以新记录为准（用户在抽屉里点保存就是一次完整覆盖）。
     */
    private fun merge(existing: MatchRecord?, incoming: MatchRecord): MatchRecord {
        if (existing == null) return incoming
        val autoRecord = incoming.score == null &&
            incoming.result == MatchResult.Pending &&
            !incoming.hasAnyStat
        if (!autoRecord) return incoming

        return existing.copy(
            mapName = incoming.mapName,
            mode = incoming.mode,
            allyFirst = incoming.allyFirst,
            bans = incoming.bans,
            allyPicks = incoming.allyPicks,
            enemyPicks = incoming.enemyPicks,
            allyPickOrders = incoming.allyPickOrders,
            enemyPickOrders = incoming.enemyPickOrders,
            pickScores = incoming.pickScores,
            gradeScore = incoming.gradeScore,
            updatedAt = incoming.updatedAt,
        )
    }

    companion object {
        fun create(context: Context): HistoryRepository =
            HistoryRepository(context.applicationContext.settingsDataStore)
    }
}
