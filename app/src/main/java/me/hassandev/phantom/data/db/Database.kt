package me.hassandev.phantom.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import me.hassandev.phantom.data.AppJson
import me.hassandev.phantom.data.ConflictReason
import me.hassandev.phantom.data.edit.CellChange
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.sheet.Cells

/**
 * One sheet row as last read. Cells are kept by header name rather than as columns, so new sheet
 * columns need no migration. [id] stays with the row across syncs. An idea added on this phone keeps
 * the negative id it had while waiting (see [EditEntity]).
 */
@Entity(tableName = "sheet_rows", indices = [Index("tab", "position")])
data class RowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tab: SheetTab,
    val position: Int,
    val cells: Cells,
)

enum class EditState {
    Queued,
    /** Being sent, or left that way by a dead process or a lost connection. It may be in the sheet already, so it's never changed any more. */
    Sending,
    Conflict,
}

/** An edit waiting to be sent, or stopped by a conflict. Sent in [id] order, then deleted. */
@Entity(tableName = "edits", indices = [Index("rowId")])
data class EditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tab: SheetTab,
    /** The [RowEntity] it changes. 0 for a new row, which screens see under the id -[id]. */
    val rowId: Long,
    /** The row's key columns as the sheet has them. */
    val key: Cells,
    /** Other values the user saw, to tell duplicate rows apart. */
    val prefer: Cells = emptyMap(),
    /** For a new row: every cell to fill, with empty expected values. */
    val changes: List<CellChange>,
    val label: String,
    val state: EditState = EditState.Queued,
    val reason: ConflictReason? = null,
    val current: Cells = emptyMap(),
    val message: String? = null,
    val createdAt: Long,
) {
    val isNewRow: Boolean get() = rowId == 0L
}

class Converters {
    @TypeConverter fun cellsToText(v: Cells): String = AppJson.encodeToString(v)
    @TypeConverter fun textToCells(v: String): Cells = AppJson.decodeFromString(v)
    @TypeConverter fun changesToText(v: List<CellChange>): String = AppJson.encodeToString(v)
    @TypeConverter fun textToChanges(v: String): List<CellChange> = AppJson.decodeFromString(v)
}

@Dao
interface RowDao {
    @Query("SELECT * FROM sheet_rows WHERE tab = :tab ORDER BY position, id")
    fun observe(tab: SheetTab): Flow<List<RowEntity>>

    @Query("SELECT * FROM sheet_rows WHERE tab = :tab ORDER BY position, id")
    suspend fun all(tab: SheetTab): List<RowEntity>

    @Query("SELECT * FROM sheet_rows WHERE id = :id")
    suspend fun get(id: Long): RowEntity?

    @Insert suspend fun insert(rows: List<RowEntity>): List<Long>
    @Update suspend fun update(row: RowEntity)
    @Query("DELETE FROM sheet_rows WHERE tab = :tab") suspend fun clear(tab: SheetTab)
    @Query("DELETE FROM sheet_rows") suspend fun clearAll()
}

@Dao
interface EditDao {
    @Query("SELECT * FROM edits ORDER BY id") fun observe(): Flow<List<EditEntity>>
    @Query("SELECT * FROM edits ORDER BY id") suspend fun all(): List<EditEntity>
    @Query("SELECT * FROM edits WHERE id = :id") suspend fun get(id: Long): EditEntity?
    @Query("SELECT * FROM edits WHERE rowId = :rowId ORDER BY id") suspend fun forRow(rowId: Long): List<EditEntity>
    @Query("SELECT * FROM edits WHERE state != 'Conflict' ORDER BY id LIMIT 1") suspend fun nextToSend(): EditEntity?
    @Insert suspend fun insert(edit: EditEntity): Long
    @Update suspend fun update(edit: EditEntity)
    @Query("DELETE FROM edits WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM edits") suspend fun clearAll()
}

/**
 * The cache and the edit queue. The queue holds the user's unsent work, so every schema change needs
 * a migration: never fall back to a destructive one.
 */
@Database(entities = [RowEntity::class, EditEntity::class], version = 1)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun rows(): RowDao
    abstract fun edits(): EditDao

    suspend fun <T> transaction(block: suspend () -> T): T = withTransaction { block() }

    companion object {
        fun create(context: Context): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, "phantom.db").build()
    }
}
