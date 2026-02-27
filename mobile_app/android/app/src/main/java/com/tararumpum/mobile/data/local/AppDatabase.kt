package com.tararumpum.mobile.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.tararumpum.mobile.BuildConfig
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fullName: String,
    val email: String,
    val passwordHash: String,
    val salt: String,
    val age: Int? = null,
    val phoneNumber: String? = null,
    val authProvider: String = "email",
    val createdAt: String,
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val searchKey: String,
    val source: String,
    val destination: String,
    val startDateIso: String,
    val days: Int,
    val viaJson: String,
    val itineraryJson: String? = null,
    val createdAt: String,
)

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE lower(email) = lower(:email) LIMIT 1")
    suspend fun findByEmail(email: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): UserEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: UserEntity): Long

    @Query("UPDATE users SET passwordHash = :passwordHash, salt = :salt WHERE id = :userId")
    suspend fun updatePasswordHash(userId: Long, passwordHash: String, salt: String)

    @Query(
        "UPDATE users SET fullName = :fullName, age = :age, phoneNumber = :phoneNumber WHERE id = :userId",
    )
    suspend fun updateProfile(userId: Long, fullName: String, age: Int?, phoneNumber: String?)
}

@Dao
interface SearchHistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: SearchHistoryEntity): Long

    @Query(
        "SELECT * FROM search_history WHERE userId = :userId " +
            "ORDER BY createdAt DESC LIMIT :limit",
    )
    fun recentForUser(userId: Long, limit: Int = 5): Flow<List<SearchHistoryEntity>>

    @Query(
        "SELECT * FROM search_history WHERE userId = :userId AND searchKey = :searchKey " +
            "ORDER BY createdAt DESC LIMIT 1",
    )
    suspend fun latestBySearchKey(userId: Long, searchKey: String): SearchHistoryEntity?

    @Query(
        "DELETE FROM search_history WHERE userId = :userId AND id NOT IN (" +
            "SELECT id FROM search_history WHERE userId = :userId ORDER BY createdAt DESC LIMIT :keep" +
            ")",
    )
    suspend fun trimToLatest(userId: Long, keep: Int = 5)
}

@Database(
    entities = [UserEntity::class, SearchHistoryEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun historyDao(): SearchHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase {
            val cached = INSTANCE
            if (cached != null) {
                return cached
            }
            return synchronized(this) {
                val appContext = context.applicationContext
                val db = if (BuildConfig.IN_MEMORY_DB) {
                    Room.inMemoryDatabaseBuilder(
                        appContext,
                        AppDatabase::class.java,
                    )
                } else {
                    Room.databaseBuilder(
                        appContext,
                        AppDatabase::class.java,
                        "tararumpum_native.db",
                    )
                }.fallbackToDestructiveMigration().build()
                INSTANCE = db
                db
            }
        }
    }
}
