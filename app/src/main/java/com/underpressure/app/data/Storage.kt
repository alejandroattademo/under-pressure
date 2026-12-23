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
    SQLiteOpenHelper(ctx, "underpressure.db", null, 3) {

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
        createMedTables(db)
        createWeightTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createMedTables(db)
        if (oldVersion < 3) createWeightTable(db)
    }

    private fun createWeightTable(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS weights (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                kg REAL NOT NULL,
                note TEXT NOT NULL DEFAULT ''
            )""",
        )
    }

    // ---------- Peso ----------

    fun saveWeight(e: WeightEntry): Long {
        val v = ContentValues().apply {
            put("ts", e.timestamp)
            put("kg", e.kg)
            put("note", e.note)
        }
        return if (e.id == 0L) writableDatabase.insert("weights", null, v)
        else {
            writableDatabase.update("weights", v, "id=?", arrayOf(e.id.toString()))
            e.id
        }
    }

    fun deleteWeight(id: Long) {
        writableDatabase.delete("weights", "id=?", arrayOf(id.toString()))
    }

    fun weights(): List<WeightEntry> {
        val out = ArrayList<WeightEntry>()
        readableDatabase.query("weights", null, null, null, null, null, "ts DESC").use { c ->
            while (c.moveToNext()) {
                out += WeightEntry(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    timestamp = c.getLong(c.getColumnIndexOrThrow("ts")),
                    kg = c.getDouble(c.getColumnIndexOrThrow("kg")),
                    note = c.getString(c.getColumnIndexOrThrow("note")) ?: "",
                )
            }
        }
        return out
    }

    private fun createMedTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS meds (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                dose TEXT NOT NULL DEFAULT '',
                times TEXT NOT NULL DEFAULT '',
                remind INTEGER NOT NULL DEFAULT 1,
                active INTEGER NOT NULL DEFAULT 1,
                notes TEXT NOT NULL DEFAULT '',
                created_on TEXT NOT NULL
            )""",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS dose_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                med_id INTEGER NOT NULL,
                day TEXT NOT NULL,
                time TEXT NOT NULL,
                status TEXT NOT NULL,
                logged_at INTEGER NOT NULL,
                UNIQUE(med_id, day, time)
            )""",
        )
    }

    // ---------- Medicamentos ----------

    private fun Medication.values() = ContentValues().apply {
        put("name", name)
        put("dose", dose)
        put("times", times.distinct().sorted().joinToString(",") { it.toString() })
        put("remind", if (remind) 1 else 0)
        put("active", if (active) 1 else 0)
        put("notes", notes)
        put("created_on", createdOn.toString())
    }

    fun saveMed(m: Medication): Long =
        if (m.id == 0L) writableDatabase.insert("meds", null, m.values())
        else {
            writableDatabase.update("meds", m.values(), "id=?", arrayOf(m.id.toString()))
            m.id
        }

    fun deleteMed(id: Long) {
        writableDatabase.delete("meds", "id=?", arrayOf(id.toString()))
        writableDatabase.delete("dose_log", "med_id=?", arrayOf(id.toString()))
    }

    fun meds(): List<Medication> {
        val out = ArrayList<Medication>()
        readableDatabase.query("meds", null, null, null, null, null, "name COLLATE NOCASE").use { c ->
            while (c.moveToNext()) {
                out += Medication(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    name = c.getString(c.getColumnIndexOrThrow("name")),
                    dose = c.getString(c.getColumnIndexOrThrow("dose")) ?: "",
                    times = (c.getString(c.getColumnIndexOrThrow("times")) ?: "")
                        .split(',').filter { it.isNotBlank() }
                        .mapNotNull { runCatching { java.time.LocalTime.parse(it.trim()) }.getOrNull() },
                    remind = c.getInt(c.getColumnIndexOrThrow("remind")) == 1,
                    active = c.getInt(c.getColumnIndexOrThrow("active")) == 1,
                    notes = c.getString(c.getColumnIndexOrThrow("notes")) ?: "",
                    createdOn = runCatching { LocalDate.parse(c.getString(c.getColumnIndexOrThrow("created_on"))) }
                        .getOrDefault(LocalDate.now()),
                )
            }
        }
        return out
    }

    fun med(id: Long): Medication? = meds().firstOrNull { it.id == id }

    fun setDose(medId: Long, day: LocalDate, time: java.time.LocalTime, status: DoseStatus?) {
        val db = writableDatabase
        db.delete("dose_log", "med_id=? AND day=? AND time=?", arrayOf(medId.toString(), day.toString(), time.toString()))
        if (status != null) {
            db.insert("dose_log", null, ContentValues().apply {
                put("med_id", medId)
                put("day", day.toString())
                put("time", time.toString())
                put("status", status.name)
                put("logged_at", System.currentTimeMillis())
            })
        }
    }

    fun doseLogs(from: LocalDate, to: LocalDate): List<DoseLog> {
        val out = ArrayList<DoseLog>()
        readableDatabase.query(
            "dose_log", null, "day >= ? AND day <= ?", arrayOf(from.toString(), to.toString()), null, null, "day, time",
        ).use { c ->
            while (c.moveToNext()) {
                out += DoseLog(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    medId = c.getLong(c.getColumnIndexOrThrow("med_id")),
                    date = LocalDate.parse(c.getString(c.getColumnIndexOrThrow("day"))),
                    time = java.time.LocalTime.parse(c.getString(c.getColumnIndexOrThrow("time"))),
                    status = runCatching { DoseStatus.valueOf(c.getString(c.getColumnIndexOrThrow("status"))) }.getOrDefault(DoseStatus.TAKEN),
                    loggedAt = c.getLong(c.getColumnIndexOrThrow("logged_at")),
                )
            }
        }
        return out
    }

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

    /** Altura en cm (0 = sin cargar), para el IMC. */
    var heightCm: Int
        get() = sp.getInt("height_cm", 0)
        set(v) = sp.edit().putInt("height_cm", v).apply()

    /** Ya vio la bienvenida (donde se pide el nombre). */
    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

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

    /** Última toma nueva guardada (para el festejo). */
    val lastAdded = MutableStateFlow<Reading?>(null)

    fun refresh(ctx: Context) {
        _readings.value = ReadingDb.get(ctx).all()
    }

    fun add(ctx: Context, r: Reading) {
        val id = ReadingDb.get(ctx).insert(r)
        refresh(ctx)
        lastAdded.value = r.copy(id = id)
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

object MedRepo {
    private val _meds = MutableStateFlow<List<Medication>>(emptyList())
    val meds: StateFlow<List<Medication>> = _meds.asStateFlow()
    private val _logs = MutableStateFlow<List<DoseLog>>(emptyList())

    /** Registros de tomas de los últimos ~13 meses. */
    val logs: StateFlow<List<DoseLog>> = _logs.asStateFlow()

    fun refresh(ctx: Context) {
        val db = ReadingDb.get(ctx)
        _meds.value = db.meds()
        _logs.value = db.doseLogs(LocalDate.now().minusDays(400), LocalDate.now().plusDays(1))
    }

    fun save(ctx: Context, m: Medication): Long {
        val id = ReadingDb.get(ctx).saveMed(m)
        refresh(ctx)
        com.underpressure.app.alarm.MedScheduler.schedule(ctx, m.copy(id = id))
        return id
    }

    fun delete(ctx: Context, m: Medication) {
        com.underpressure.app.alarm.MedScheduler.cancel(ctx, m.id)
        ReadingDb.get(ctx).deleteMed(m.id)
        refresh(ctx)
    }

    fun setTaken(ctx: Context, medId: Long, day: LocalDate, time: java.time.LocalTime, taken: Boolean) =
        setStatus(ctx, medId, day, time, if (taken) DoseStatus.TAKEN else null)

    /** Marca una toma como tomada, no tomada o sin marcar (null), de cualquier día. */
    fun setStatus(ctx: Context, medId: Long, day: LocalDate, time: java.time.LocalTime, status: DoseStatus?) {
        ReadingDb.get(ctx).setDose(medId, day, time, status)
        if (status != null && day == LocalDate.now()) {
            Notifications.cancelMed(ctx, medId, time)
            com.underpressure.app.alarm.MedScheduler.cancelRemind(ctx, medId, time)
        }
        refresh(ctx)
    }

    fun isTaken(ctx: Context, medId: Long, day: LocalDate, time: java.time.LocalTime): Boolean =
        ReadingDb.get(ctx).doseLogs(day, day).any { it.medId == medId && it.time == time && it.status == DoseStatus.TAKEN }
}

/** Nombre de la persona que usa la app (saludo, PDF y nombre del archivo). */
object UserProfile {
    private val _name = MutableStateFlow("")
    val name: StateFlow<String> = _name.asStateFlow()

    fun load(ctx: Context) {
        _name.value = Prefs(ctx).reportName
    }

    fun set(ctx: Context, value: String) {
        val clean = value.trim().take(40)
        Prefs(ctx).reportName = clean
        _name.value = clean
    }
}

object WeightRepo {
    private val _entries = MutableStateFlow<List<WeightEntry>>(emptyList())
    val entries: StateFlow<List<WeightEntry>> = _entries.asStateFlow()

    fun refresh(ctx: Context) {
        _entries.value = ReadingDb.get(ctx).weights()
    }

    fun save(ctx: Context, e: WeightEntry) {
        ReadingDb.get(ctx).saveWeight(e)
        refresh(ctx)
    }

    fun delete(ctx: Context, id: Long) {
        ReadingDb.get(ctx).deleteWeight(id)
        refresh(ctx)
    }

    fun forMonth(ctx: Context, month: YearMonth): List<WeightEntry> =
        ReadingDb.get(ctx).weights().filter { it.month == month }
}

/** Altura observable (para el IMC). */
object HeightProfile {
    private val _cm = MutableStateFlow(0)
    val cm: StateFlow<Int> = _cm.asStateFlow()
    fun load(ctx: Context) {
        _cm.value = Prefs(ctx).heightCm
    }
    fun set(ctx: Context, value: Int) {
        val v = if (value in 100..230) value else 0
        Prefs(ctx).heightCm = v
        _cm.value = v
    }
}
