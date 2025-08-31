package com.example.fieldhub

import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Entity(
    indices = [
        Index(value = ["personId"]),
        Index(value = ["tsUtc"]),
        Index(value = ["nonce"], unique = true) // enforce uniqueness properly
    ]
)
data class Measurement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: String,
    val tsUtc: Long,
    val sys: Double,
    val dia: Double,
    val pulse: Double,
    val source: String,
    val nonce: String
)

@Entity
data class Derived(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val measurementId: Long,
    val metric: String,
    val value: Double,
    val unit: String
)

@Dao
interface VitalsDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertMeasurement(m: Measurement): Long

    @Insert
    fun insertDerived(all: List<Derived>)

    @Query("SELECT * FROM Measurement WHERE personId=:p ORDER BY tsUtc DESC LIMIT :n")
    fun latestFor(p: String, n: Int): List<Measurement>
}

@Database(entities = [Measurement::class, Derived::class], version = 1)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): VitalsDao
}
