# ===== 数据模型与 JSON 解析 =====
# 项目没有 Gson / kotlinx.serialization：所有 JSON 都由 org.json 手工解析成 data class，
# 且设置项通过 enumValues<T>() / MatchResult.valueOf() 按名字取枚举，必须保留枚举常量名。
-keep class com.brawldraft.assistant.data.model.** { *; }
-keepclassmembers class com.brawldraft.assistant.data.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static final ** Companion;
}
-keepnames class com.brawldraft.assistant.data.engine.MetaParser
-keepnames class com.brawldraft.assistant.data.history.HistoryCodec
-keepnames class com.brawldraft.assistant.data.backup.BackupStore
-keepnames class com.brawldraft.assistant.data.update.UpdateChecker
-dontwarn org.json.**

# ===== Kotlin 协程 =====
-dontwarn kotlinx.coroutines.**
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# ===== 网络层（HttpURLConnection） =====
-dontwarn java.net.**
-keepnames class com.brawldraft.assistant.data.meta.Http
-keepnames class com.brawldraft.assistant.data.meta.MetaRemote

# ===== Compose / DataStore 消费者规则兜底 =====
-dontwarn androidx.compose.**
-dontwarn androidx.datastore.**
