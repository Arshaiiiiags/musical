package app.dayora

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity
data class Task(@PrimaryKey(autoGenerate = true) val id: Long = 0, val day: Long, val title: String, val done: Boolean = false)

@Dao
interface TaskDao {
    @Query("SELECT * FROM Task ORDER BY done, id") fun all(): Flow<List<Task>>
    @Upsert suspend fun save(task: Task)
    @Delete suspend fun delete(task: Task)
}

@Database(entities = [Task::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun tasks(): TaskDao
    companion object {
        @Volatile private var instance: Db? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, Db::class.java, "dayora.db").build().also { instance = it }
        }
    }
}
