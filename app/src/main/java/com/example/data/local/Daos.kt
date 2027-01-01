package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class NotebookWithCounts(
    val id: String,
    val title: String,
    val description: String,
    val accentIndex: Int,
    val summary: String?,
    val summaryTakeawaysJson: String,
    val suggestedQuestionsJson: String,
    val summaryIsPreview: Boolean,
    val remoteId: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceCount: Int,
    val messageCount: Int
)

@Dao
interface NotebookDao {
    @Query(
        """
        SELECT n.*,
               (SELECT COUNT(*) FROM sources s WHERE s.notebookId = n.id) AS sourceCount,
               (SELECT COUNT(*) FROM chat_messages m WHERE m.notebookId = n.id) AS messageCount
        FROM notebooks n
        ORDER BY n.updatedAt DESC
        """
    )
    fun observeAllWithCounts(): Flow<List<NotebookWithCounts>>

    @Query(
        """
        SELECT n.*,
               (SELECT COUNT(*) FROM sources s WHERE s.notebookId = n.id) AS sourceCount,
               (SELECT COUNT(*) FROM chat_messages m WHERE m.notebookId = n.id) AS messageCount
        FROM notebooks n
        WHERE n.id = :id
        """
    )
    fun observeById(id: String): Flow<NotebookWithCounts?>

    @Query("SELECT * FROM notebooks WHERE id = :id")
    suspend fun getById(id: String): NotebookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NotebookEntity)

    @Query("UPDATE notebooks SET title = :title, description = :description, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateMetadata(id: String, title: String, description: String, updatedAt: Long)

    @Query(
        """
        UPDATE notebooks
        SET summary = :summary,
            summaryTakeawaysJson = :takeawaysJson,
            suggestedQuestionsJson = :questionsJson,
            summaryIsPreview = :isPreview,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateSummary(
        id: String,
        summary: String,
        takeawaysJson: String,
        questionsJson: String,
        isPreview: Boolean,
        updatedAt: Long
    )

    @Query("UPDATE notebooks SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touch(id: String, updatedAt: Long)

    @Query("DELETE FROM notebooks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM notebooks")
    suspend fun getAll(): List<NotebookEntity>
}

@Dao
interface SourceDao {
    @Query("SELECT * FROM sources WHERE notebookId = :notebookId ORDER BY importedAt DESC")
    fun observeByNotebook(notebookId: String): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources WHERE notebookId = :notebookId ORDER BY importedAt DESC")
    suspend fun getByNotebook(notebookId: String): List<SourceEntity>

    @Query("SELECT * FROM sources WHERE id = :sourceId")
    suspend fun getById(sourceId: String): SourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SourceEntity)

    @Query("UPDATE sources SET isSelectedForChat = :selected WHERE id = :sourceId")
    suspend fun setSelected(sourceId: String, selected: Boolean)

    @Query("UPDATE sources SET syncStatus = :syncStatus, extractionNote = COALESCE(:note, extractionNote) WHERE id = :sourceId")
    suspend fun updateSyncStatus(sourceId: String, syncStatus: String, note: String? = null)

    @Query("DELETE FROM sources WHERE id = :sourceId")
    suspend fun deleteById(sourceId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPages(pages: List<SourcePageEntity>)

    @Query("SELECT * FROM source_pages WHERE sourceId = :sourceId ORDER BY pageNumber ASC")
    fun observePages(sourceId: String): Flow<List<SourcePageEntity>>

    @Query("SELECT * FROM source_pages WHERE sourceId = :sourceId ORDER BY pageNumber ASC")
    suspend fun getPages(sourceId: String): List<SourcePageEntity>

    @Query("SELECT * FROM source_pages WHERE sourceId IN (:sourceIds) ORDER BY sourceId, pageNumber ASC")
    suspend fun getPagesForSources(sourceIds: List<String>): List<SourcePageEntity>
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE notebookId = :notebookId ORDER BY createdAt ASC")
    fun observeMessages(notebookId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE notebookId = :notebookId ORDER BY createdAt ASC")
    suspend fun getMessages(notebookId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ChatMessageEntity)

    @Query("DELETE FROM chat_messages WHERE notebookId = :notebookId")
    suspend fun clearNotebookChat(notebookId: String)
}
