package com.underpressure.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.underpressure.app.alarm.Notifications
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

class ReadingDb private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx, "underpressure.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE readings (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                sys INTEGER NOT NULL,
                dia INTEGER NOT NULL,
                pulse INTEGER,
                slot TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL DEFAULT 'manual'
            )""",
        )
        db.execSQL("CREATE INDEX idx_readings_ts ON readings(ts)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun Reading.values() = ContentValues().apply {
        put("ts", timestamp)
        put("sys", sys)
        put("dia", dia)
        if (pulse != null) put("pulse", pulse) else putNull("pulse")
        put("slot", slot.name)
        put("note", note)
        put("source", source)
    }

    fun insert(r: Reading): Long = writableDatabase.insert("readings", null, r.values())

    fun update(r: Reading) {
        writableDatabase.update("readings", r.values(), "id=?", arrayOf(r.id.toString()))
    }

    fun delete(id: Long) {
        writableDatabase.delete("readings", "id=?", arrayOf(id.toString()))
    }

    fun all(): List<Reading> = query(null, null)

    fun between(fromMillis: Long, toMillis: Long): List<Reading> =
        query("ts >= ? AND ts < ?", arrayOf(fromMillis.toString(), toMillis.toString()))

    private fun query(selection: String?, args: Array<String>?): List<Reading> {
        val out = ArrayList<Reading>()
        readableDatabase.query("readings", null, selection, args, null, null, "ts DESC").use { c ->
            val iId = c.getColumnIndexOrThrow("id")
            val iTs = c.getColumnIndexOrThrow("ts")
            val iSys = c.getColumnIndexOrThrow("sys")
            val iDia = c.getColumnIndexOrThrow("dia")
            val iPulse = c.getColumnIndexOrThrow("pulse")
            val iSlot = c.getColumnIndexOrThrow("slot")
            val iNote = c.getColumnIndexOrThrow("note")
            val iSource = c.getColumnIndexOrThrow("source")
            while (c.moveToNext()) {
                out += Reading(
                    id = c.getLong(iId),
                    timestamp = c.getLong(iTs),
                    sys = c.getInt(iSys),
                    dia = c.getInt(iDia),
                    pulse = if (c.isNull(iPulse)) null else c.getInt(iPulse),
                    slot = Slot.fromKey(c.getString(iSlot)),
                    note = c.getString(iNote) ?: "",
                    source = c.getString(iSource) ?: "manual",
                )
            }
        }
        return out
    }

    companion object {
        @Volatile private var instance: ReadingDb? = null
        fun get(ctx: Context): ReadingDb =
            instance ?: synchronized(this) {
                instance ?: ReadingDb(ctx.applicationContext).also { instance = it }
            }
    }
}

data class AlarmSetting(val enabled: Boolean, val hour: Int, val minute: Int) {
    val label: String get() = String.format(Locale.ROOT, "%02d:%02d", hour, minute)
    val time: LocalTime get() = LocalTime.of(hour, minute)
}

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("under_pressure", Context.MODE_PRIVATE)

    fun alarm(slot: Slot): AlarmSetting {
        val k = slot.name.lowercase(Locale.ROOT)
        val (dh, dm) = if (slot == Slot.MORNING) 8 to 0 else 21 to 0
        return AlarmSetting(sp.getBoolean("${k}_on", true), sp.getInt("${k}_h", dh), sp.getInt("${k}_m", dm))
    }

    fun setAlarm(slot: Slot, s: AlarmSetting) {
        val k = slot.name.lowercase(Locale.ROOT)
        sp.edit().putBoolean("${k}_on", s.enabled).putInt("${k}_h", s.hour).putInt("${k}_m", s.minute).apply()
    }

    var snoozeMinutes: Int
        get() = sp.getInt("snooze", 10)
        set(v) = sp.edit().putInt("snooze", v).apply()

    var skipIfMeasured: Boolean
        get() = sp.getBoolean("skip_if_measured", true)
        set(v) = sp.edit().putBoolean("skip_if_measured", v).apply()

    var monthlyReminder: Boolean
        get() = sp.getBoolean("monthly_reminder", true)
        set(v) = sp.edit().putBoolean("monthly_reminder", v).apply()

    var reportName: String
        get() = sp.getString("report_name", "") ?: ""
        set(v) = sp.edit().putString("report_name", v).apply()

    /** Elige el turno cuya alarma está más cerca de la hora indicada. */
    fun guessSlot(time: LocalTime = LocalTime.now()): Slot {
        val active = Slot.entries.filter { alarm(it).enabled }
        if (active.isEmpty()) return Slot.forHour(time.hour)
        val now = time.hour * 60 + time.minute
        return active.minBy { s ->
            val a = alarm(s).let { it.hour * 60 + it.minute }
            val d = abs(a - now)
            min(d, 1440 - d)
        }
    }
}

object Repo {
    private val _readings = MutableStateFlow<List<Reading>>(emptyList())
    val readings: StateFlow<List<Reading>> = _readings.asStateFlow()

    fun refresh(ctx: Context) {
        _readings.value = ReadingDb.get(ctx).all()
    }

    fun add(ctx: Context, r: Reading) {
        ReadingDb.get(ctx).insert(r)
        refresh(ctx)
        if (r.date == LocalDate.now()) Notifications.cancelAlarm(ctx, r.slot)
    }

    fun update(ctx: Context, r: Reading) {
        ReadingDb.get(ctx).update(r)
        refresh(ctx)
    }

    fun delete(ctx: Context, id: Long) {
        ReadingDb.get(ctx).delete(id)
        refresh(ctx)
    }

    fun forMonth(ctx: Context, month: YearMonth): List<Reading> {
        val zone = ZoneId.systemDefault()
        val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return ReadingDb.get(ctx).between(from, to)
    }

    fun measuredToday(ctx: Context, slot: Slot): Boolean {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return ReadingDb.get(ctx).between(from, to).any { it.slot == slot }
    }
}
