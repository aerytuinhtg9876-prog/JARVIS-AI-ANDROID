package com.hisaab.app.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "people", indices = [Index(value = ["name"])])
data class Person(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val phone: String? = null, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "entries", foreignKeys = [ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE)], indices = [Index("personId"), Index("timestamp")])
data class LedgerEntry(@PrimaryKey(autoGenerate = true) val id: Long = 0, val personId: Long, val type: EntryType, val amount: Double, val note: String? = null, val timestamp: Long = System.currentTimeMillis())

enum class EntryType { CREDIT, PAYMENT }

@Entity(tableName = "reminder_schedules")
data class ReminderSchedule(@PrimaryKey(autoGenerate = true) val id: Long = 0, val personId: Long? = null, val allPeople: Boolean = false, val frequency: String, val days: Int? = null, val timeOfDay: String, val lastSentAt: Long? = null, val active: Boolean = true)

@Entity(tableName = "reminder_history")
data class ReminderHistory(@PrimaryKey(autoGenerate = true) val id: Long = 0, val personName: String, val status: String, val message: String, val timestamp: Long = System.currentTimeMillis())

data class PersonBalance(@Embedded val person: Person, val pending: Double)

@Dao
interface LedgerDao {
    @Query("SELECT * FROM people ORDER BY name COLLATE NOCASE") fun people(): Flow<List<Person>>
    @Query("SELECT * FROM people WHERE id = :id") suspend fun person(id: Long): Person?
    @Query("SELECT * FROM people WHERE name = :name COLLATE NOCASE ORDER BY id LIMIT 1") suspend fun findPersonByName(name: String): Person?
    @Query("SELECT COALESCE(SUM(CASE WHEN type='CREDIT' THEN amount ELSE -amount END),0) FROM entries WHERE personId=:personId") suspend fun balanceNow(personId: Long): Double
    @Query("SELECT p.*, COALESCE(SUM(CASE WHEN e.type='CREDIT' THEN e.amount ELSE -e.amount END),0) AS pending FROM people p LEFT JOIN entries e ON e.personId=p.id GROUP BY p.id ORDER BY pending DESC") suspend fun allBalancesNow(): List<PersonBalance>
    @Insert suspend fun insertPerson(person: Person): Long
    @Update suspend fun updatePerson(person: Person)
    @Insert suspend fun insertEntry(entry: LedgerEntry): Long
    @Query("SELECT COALESCE(SUM(CASE WHEN type='CREDIT' THEN amount ELSE -amount END),0) FROM entries WHERE personId=:personId") fun balance(personId: Long): Flow<Double>
    @Query("SELECT COALESCE(SUM(CASE WHEN type='CREDIT' THEN amount ELSE -amount END),0) FROM entries") fun grandTotal(): Flow<Double>
    @Query("SELECT * FROM entries WHERE personId=:personId ORDER BY timestamp DESC LIMIT 5") fun recentEntries(personId: Long): Flow<List<LedgerEntry>>
    @Query("SELECT p.*, COALESCE(SUM(CASE WHEN e.type='CREDIT' THEN e.amount ELSE -e.amount END),0) AS pending FROM people p LEFT JOIN entries e ON e.personId=p.id GROUP BY p.id ORDER BY pending DESC") fun balances(): Flow<List<PersonBalance>>
    @Query("SELECT * FROM reminder_schedules ORDER BY id DESC") fun schedules(): Flow<List<ReminderSchedule>>
    @Insert suspend fun addSchedule(schedule: ReminderSchedule): Long
    @Insert suspend fun addHistory(history: ReminderHistory): Long
    @Query("SELECT * FROM reminder_history ORDER BY timestamp DESC LIMIT 100") fun history(): Flow<List<ReminderHistory>>
}

@Database(entities = [Person::class, LedgerEntry::class, ReminderSchedule::class, ReminderHistory::class], version = 1, exportSchema = true)
@TypeConverters(LedgerConverters::class)
abstract class HisaabDatabase : RoomDatabase() {
    abstract fun ledgerDao(): LedgerDao
    companion object {
        @Volatile private var INSTANCE: HisaabDatabase? = null
        fun get(context: android.content.Context): HisaabDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, HisaabDatabase::class.java, "hisaab.db").build().also { INSTANCE = it }
        }
    }
}
class LedgerConverters {
    @TypeConverter fun fromType(value: EntryType): String = value.name
    @TypeConverter fun toType(value: String): EntryType = EntryType.valueOf(value)
}
