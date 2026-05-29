package com.example.data.database

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

// --- Server Entity ---
@Entity(tableName = "servers")
data class Server(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val host: String,
    val port: Int = 22,
    val username: String = "root",
    val authType: String = "PASSWORD", // "PASSWORD" or "KEY"
    val passwordOrKey: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

// --- Shortcut Script Entity ---
@Entity(tableName = "shortcut_scripts")
data class ShortcutScript(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val script: String,
    val createdAt: Long = System.currentTimeMillis()
)

// --- Server DAO ---
@Dao
interface ServerDao {
    @Query("SELECT * FROM servers ORDER BY createdAt DESC")
    fun getAllServers(): Flow<List<Server>>

    @Query("SELECT * FROM servers WHERE id = :id LIMIT 1")
    suspend fun getServerById(id: Int): Server?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertServer(server: Server): Long

    @Update
    suspend fun updateServer(server: Server)

    @Delete
    suspend fun deleteServer(server: Server)
}

// --- Shortcut Script DAO ---
@Dao
interface ShortcutScriptDao {
    @Query("SELECT * FROM shortcut_scripts ORDER BY createdAt DESC")
    fun getAllScripts(): Flow<List<ShortcutScript>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScript(script: ShortcutScript): Long

    @Update
    suspend fun updateScript(script: ShortcutScript)

    @Delete
    suspend fun deleteScript(script: ShortcutScript)
}

// --- Database Client ---
@Database(entities = [Server::class, ShortcutScript::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun shortcutScriptDao(): ShortcutScriptDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "liquid_ssh_database"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}

// --- Repositories ---
class ServerRepository(private val serverDao: ServerDao) {
    val allServers: Flow<List<Server>> = serverDao.getAllServers()

    suspend fun getServerById(id: Int): Server? = serverDao.getServerById(id)

    suspend fun insert(server: Server) = serverDao.insertServer(server)

    suspend fun update(server: Server) = serverDao.updateServer(server)

    suspend fun delete(server: Server) = serverDao.deleteServer(server)
}

class ShortcutScriptRepository(private val shortcutScriptDao: ShortcutScriptDao) {
    val allScripts: Flow<List<ShortcutScript>> = shortcutScriptDao.getAllScripts()

    suspend fun insert(script: ShortcutScript) = shortcutScriptDao.insertScript(script)

    suspend fun update(script: ShortcutScript) = shortcutScriptDao.updateScript(script)

    suspend fun delete(script: ShortcutScript) = shortcutScriptDao.deleteScript(script)
}
