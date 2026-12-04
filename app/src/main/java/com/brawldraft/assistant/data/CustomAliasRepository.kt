package com.brawldraft.assistant.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * 自定义英雄别名的本地仓库。
 *
 * 偏好键 `custom_brawler_aliases_json` 存一个 JSON 对象：
 * `{ "英雄ID": ["别名1", "别名2"] }`，缺键或坏数据一律读作空对象。
 * 读取走 Flow，写入全部是挂起操作；按英雄增删在 `edit` 事务里完成，不会互相覆盖。
 */
class CustomAliasRepository(private val dataStore: DataStore<Preferences>) {

    /** 英雄 ID → 别名列表。 */
    val aliases: Flow<Map<Int, List<String>>> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { preferences -> decodeAliases(preferences[KEY_CUSTOM_ALIASES]) }

    /** 一次性读取当前快照。 */
    suspend fun getAliases(): Map<Int, List<String>> = aliases.first()

    /** 整体覆盖保存；空表直接删键，不留一个空对象在偏好里。 */
    suspend fun saveAll(next: Map<Int, List<String>>) {
        val normalized = normalize(next)
        dataStore.edit { preferences ->
            if (normalized.isEmpty()) {
                preferences.remove(KEY_CUSTOM_ALIASES)
            } else {
                preferences[KEY_CUSTOM_ALIASES] = encodeAliases(normalized)
            }
        }
    }

    /** 给某个英雄追加别名；空别名与重复别名忽略。 */
    suspend fun addAlias(brawlerId: Int, alias: String) {
        val value = alias.trim()
        if (brawlerId <= 0 || value.isEmpty()) return
        dataStore.edit { preferences ->
            val current = decodeAliases(preferences[KEY_CUSTOM_ALIASES]).toMutableMap()
            val values = current[brawlerId].orEmpty()
            if (value !in values) {
                current[brawlerId] = values + value
                preferences[KEY_CUSTOM_ALIASES] = encodeAliases(current)
            }
        }
    }

    /** 删除某个英雄的一条别名；该英雄最后一条删掉后移除整个键。 */
    suspend fun removeAlias(brawlerId: Int, alias: String) {
        dataStore.edit { preferences ->
            val current = decodeAliases(preferences[KEY_CUSTOM_ALIASES]).toMutableMap()
            val remaining = current[brawlerId].orEmpty().filterNot { it == alias }
            if (remaining.isEmpty()) {
                current.remove(brawlerId)
            } else {
                current[brawlerId] = remaining
            }
            if (current.isEmpty()) {
                preferences.remove(KEY_CUSTOM_ALIASES)
            } else {
                preferences[KEY_CUSTOM_ALIASES] = encodeAliases(current)
            }
        }
    }

    companion object {
        fun create(context: Context): CustomAliasRepository =
            CustomAliasRepository(context.applicationContext.settingsDataStore)
    }
}

private val KEY_CUSTOM_ALIASES = stringPreferencesKey("custom_brawler_aliases_json")

/** 只保留正整数 ID 与非空别名，去重后写入。 */
private fun normalize(values: Map<Int, List<String>>): Map<Int, List<String>> =
    buildMap {
        values.forEach { (id, names) ->
            val cleaned = names.map(String::trim).filter { it.isNotEmpty() }.distinct()
            if (id > 0 && cleaned.isNotEmpty()) put(id, cleaned)
        }
    }

/** 坏 JSON、非数组值、非正整数键一律跳过，坏数据最多等于「少几条别名」。 */
internal fun decodeAliases(raw: String?): Map<Int, List<String>> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val obj = JSONObject(raw)
        buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val id = key.toIntOrNull()?.takeIf { it > 0 } ?: continue
                val array = obj.optJSONArray(key) ?: continue
                val values = buildList {
                    for (i in 0 until array.length()) {
                        array.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }.distinct()
                if (values.isNotEmpty()) put(id, values)
            }
        }
    }.getOrDefault(emptyMap())
}

internal fun encodeAliases(values: Map<Int, List<String>>): String =
    JSONObject().apply {
        values.forEach { (id, names) ->
            put(
                id.toString(),
                JSONArray().apply { names.forEach(::put) },
            )
        }
    }.toString()
