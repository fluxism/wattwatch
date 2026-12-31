package io.github.fluxism.wattwatch.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import io.github.fluxism.wattwatch.data.model.ForensicsBaselineSnapshot
import io.github.fluxism.wattwatch.data.model.QuarantineLevel
import io.github.fluxism.wattwatch.data.model.QuarantineRecord
import org.json.JSONObject

/**
 * Lightweight, zero-overhead SQLite database storing:
 *  1. `quarantine_records` — active throttled/quarantined apps + their pre-quarantine original policy for safe rollback
 *  2. `baseline_snapshots` — persisted BatteryStats baselines (manual or automatic screen-off/on) for drain deltas
 */
class WattWatchDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE quarantine_records (
                package_name TEXT PRIMARY KEY,
                uid INTEGER NOT NULL,
                user_id INTEGER NOT NULL,
                level INTEGER NOT NULL,
                applied_at_ms INTEGER NOT NULL,
                reason TEXT NOT NULL,
                orig_standby_bucket INTEGER NOT NULL,
                orig_run_any_mode INTEGER NOT NULL,
                orig_wake_lock_mode INTEGER NOT NULL,
                orig_user_whitelisted INTEGER NOT NULL,
                orig_suspended INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE baseline_snapshots (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                label TEXT NOT NULL,
                timestamp_ms INTEGER NOT NULL,
                battery_level_pct INTEGER NOT NULL,
                battery_realtime_ms INTEGER NOT NULL,
                screen_off_realtime_ms INTEGER NOT NULL,
                screen_off_uptime_ms INTEGER NOT NULL,
                total_discharge_mah INTEGER NOT NULL,
                screen_off_discharge_mah INTEGER NOT NULL,
                total_partial_wl_ms INTEGER NOT NULL,
                uid_wl_json TEXT NOT NULL,
                uid_energy_json TEXT NOT NULL,
                uid_alarms_json TEXT NOT NULL,
                stats_start_ms INTEGER NOT NULL DEFAULT 0,
                plugged_time_ms INTEGER NOT NULL DEFAULT -1
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE baseline_snapshots ADD COLUMN stats_start_ms INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE baseline_snapshots ADD COLUMN plugged_time_ms INTEGER NOT NULL DEFAULT -1")
        }
    }

    fun getAllQuarantineRecords(): List<QuarantineRecord> {
        val list = mutableListOf<QuarantineRecord>()
        readableDatabase.query(
            "quarantine_records",
            null,
            null,
            null,
            null,
            null,
            "applied_at_ms DESC"
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    QuarantineRecord(
                        packageName = c.getString(c.getColumnIndexOrThrow("package_name")),
                        uid = c.getInt(c.getColumnIndexOrThrow("uid")),
                        userId = c.getInt(c.getColumnIndexOrThrow("user_id")),
                        level = QuarantineLevel.fromCode(c.getInt(c.getColumnIndexOrThrow("level"))),
                        appliedAtMs = c.getLong(c.getColumnIndexOrThrow("applied_at_ms")),
                        reason = c.getString(c.getColumnIndexOrThrow("reason")),
                        origStandbyBucket = c.getInt(c.getColumnIndexOrThrow("orig_standby_bucket")),
                        origRunAnyMode = c.getInt(c.getColumnIndexOrThrow("orig_run_any_mode")),
                        origWakeLockMode = c.getInt(c.getColumnIndexOrThrow("orig_wake_lock_mode")),
                        origUserWhitelisted = c.getInt(c.getColumnIndexOrThrow("orig_user_whitelisted")) != 0,
                        origSuspended = c.getInt(c.getColumnIndexOrThrow("orig_suspended")) != 0,
                    )
                )
            }
        }
        return list
    }

    fun getQuarantineRecord(packageName: String): QuarantineRecord? {
        readableDatabase.query(
            "quarantine_records",
            null,
            "package_name = ?",
            arrayOf(packageName),
            null,
            null,
            null,
            "1"
        ).use { c ->
            if (!c.moveToFirst()) return null
            return QuarantineRecord(
                packageName = c.getString(c.getColumnIndexOrThrow("package_name")),
                uid = c.getInt(c.getColumnIndexOrThrow("uid")),
                userId = c.getInt(c.getColumnIndexOrThrow("user_id")),
                level = QuarantineLevel.fromCode(c.getInt(c.getColumnIndexOrThrow("level"))),
                appliedAtMs = c.getLong(c.getColumnIndexOrThrow("applied_at_ms")),
                reason = c.getString(c.getColumnIndexOrThrow("reason")),
                origStandbyBucket = c.getInt(c.getColumnIndexOrThrow("orig_standby_bucket")),
                origRunAnyMode = c.getInt(c.getColumnIndexOrThrow("orig_run_any_mode")),
                origWakeLockMode = c.getInt(c.getColumnIndexOrThrow("orig_wake_lock_mode")),
                origUserWhitelisted = c.getInt(c.getColumnIndexOrThrow("orig_user_whitelisted")) != 0,
                origSuspended = c.getInt(c.getColumnIndexOrThrow("orig_suspended")) != 0,
            )
        }
    }

    fun upsertQuarantineRecord(record: QuarantineRecord) {
        val cv = ContentValues().apply {
            put("package_name", record.packageName)
            put("uid", record.uid)
            put("user_id", record.userId)
            put("level", record.level.code)
            put("applied_at_ms", record.appliedAtMs)
            put("reason", record.reason)
            put("orig_standby_bucket", record.origStandbyBucket)
            put("orig_run_any_mode", record.origRunAnyMode)
            put("orig_wake_lock_mode", record.origWakeLockMode)
            put("orig_user_whitelisted", if (record.origUserWhitelisted) 1 else 0)
            put("orig_suspended", if (record.origSuspended) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("quarantine_records", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteQuarantineRecord(packageName: String) {
        writableDatabase.delete("quarantine_records", "package_name = ?", arrayOf(packageName))
    }

    private fun snapshotValues(snapshot: ForensicsBaselineSnapshot) =
        ContentValues().apply {
            put("stats_start_ms", snapshot.statsStartMs)
            put("plugged_time_ms", snapshot.pluggedTimeMs)
            put("label", snapshot.label)
            put("timestamp_ms", snapshot.timestampMs)
            put("battery_level_pct", snapshot.batteryLevelPct)
            put("battery_realtime_ms", snapshot.batteryRealtimeMs)
            put("screen_off_realtime_ms", snapshot.screenOffRealtimeMs)
            put("screen_off_uptime_ms", snapshot.screenOffUptimeMs)
            put("total_discharge_mah", snapshot.totalDischargeMah)
            put("screen_off_discharge_mah", snapshot.screenOffDischargeMah)
            put("total_partial_wl_ms", snapshot.totalPartialWakeLockMs)
            put("uid_wl_json", encodeLongMap(snapshot.uidWakeLockMs))
            put("uid_energy_json", encodeDoubleMap(snapshot.uidEnergyMah))
            put("uid_alarms_json", encodeIntMap(snapshot.uidAlarmWakeups))
        }

    // One reserved row outside the rotating, user-deletable checkpoint history.
    fun saveUnplug(snapshot: ForensicsBaselineSnapshot, checkpoint: Boolean): Long? =
        writableDatabase.transaction {
            val values = snapshotValues(snapshot).apply { put("id", UNPLUG_ID) }
            replaceOrThrow("baseline_snapshots", null, values)
            if (checkpoint) insertSnapshot(snapshot) else null
        }

    fun getUnplug(): ForensicsBaselineSnapshot? = readSnapshots("id = $UNPLUG_ID", 1).firstOrNull()

    fun clearUnplug() {
        writableDatabase.delete("baseline_snapshots", "id = $UNPLUG_ID", null)
    }

    fun insertSnapshot(snapshot: ForensicsBaselineSnapshot): Long {
        val id = writableDatabase.insertOrThrow("baseline_snapshots", null, snapshotValues(snapshot))
        // Keep the latest 25 snapshots so storage stays tiny
        writableDatabase.execSQL(
            """
            DELETE FROM baseline_snapshots WHERE id > 0 AND id NOT IN (
                SELECT id FROM baseline_snapshots WHERE id > 0 ORDER BY timestamp_ms DESC LIMIT 25
            )
            """.trimIndent()
        )
        return id
    }

    fun getRecentSnapshots(limit: Int = 20) = readSnapshots("id > 0", limit)

    private fun readSnapshots(selection: String, limit: Int): List<ForensicsBaselineSnapshot> {
        val list = mutableListOf<ForensicsBaselineSnapshot>()
        readableDatabase.query(
            "baseline_snapshots",
            null,
            selection,
            null,
            null,
            null,
            "timestamp_ms DESC",
            limit.toString()
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ForensicsBaselineSnapshot(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        label = c.getString(c.getColumnIndexOrThrow("label")),
                        timestampMs = c.getLong(c.getColumnIndexOrThrow("timestamp_ms")),
                        batteryLevelPct = c.getInt(c.getColumnIndexOrThrow("battery_level_pct")),
                        statsStartMs = c.getLong(c.getColumnIndexOrThrow("stats_start_ms")),
                        pluggedTimeMs = c.getLong(c.getColumnIndexOrThrow("plugged_time_ms")),
                        batteryRealtimeMs = c.getLong(c.getColumnIndexOrThrow("battery_realtime_ms")),
                        screenOffRealtimeMs = c.getLong(c.getColumnIndexOrThrow("screen_off_realtime_ms")),
                        screenOffUptimeMs = c.getLong(c.getColumnIndexOrThrow("screen_off_uptime_ms")),
                        totalDischargeMah = c.getInt(c.getColumnIndexOrThrow("total_discharge_mah")),
                        screenOffDischargeMah = c.getInt(c.getColumnIndexOrThrow("screen_off_discharge_mah")),
                        totalPartialWakeLockMs = c.getLong(c.getColumnIndexOrThrow("total_partial_wl_ms")),
                        uidWakeLockMs = decodeLongMap(c.getString(c.getColumnIndexOrThrow("uid_wl_json"))),
                        uidEnergyMah = decodeDoubleMap(c.getString(c.getColumnIndexOrThrow("uid_energy_json"))),
                        uidAlarmWakeups = decodeIntMap(c.getString(c.getColumnIndexOrThrow("uid_alarms_json"))),
                    )
                )
            }
        }
        return list
    }

    fun deleteSnapshot(id: Long) {
        writableDatabase.delete("baseline_snapshots", "id = ?", arrayOf(id.toString()))
    }

    private fun encodeLongMap(map: Map<String, Long>): String =
        JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }.toString()

    private fun encodeDoubleMap(map: Map<String, Double>): String =
        JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }.toString()

    private fun encodeIntMap(map: Map<String, Int>): String =
        JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }.toString()

    private fun decodeLongMap(json: String): Map<String, Long> = runCatching {
        val obj = JSONObject(json)
        buildMap {
            obj.keys().forEach { k -> put(k, obj.optLong(k, 0L)) }
        }
    }.getOrDefault(emptyMap())

    private fun decodeDoubleMap(json: String): Map<String, Double> = runCatching {
        val obj = JSONObject(json)
        buildMap {
            obj.keys().forEach { k -> put(k, obj.optDouble(k, 0.0)) }
        }
    }.getOrDefault(emptyMap())

    private fun decodeIntMap(json: String): Map<String, Int> = runCatching {
        val obj = JSONObject(json)
        buildMap {
            obj.keys().forEach { k -> put(k, obj.optInt(k, 0)) }
        }
    }.getOrDefault(emptyMap())

    companion object {
        private const val DB_NAME = "wattwatch.db"
        private const val DB_VERSION = 2
        private const val UNPLUG_ID = -1L
    }
}
