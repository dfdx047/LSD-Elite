package com.dfdx047.lsdelite.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Pasta de projeto: agrupa conversas e dá a elas instruções em comum. */
@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Instruções do projeto, somadas ao system prompt de toda conversa da pasta. */
    val instructions: String,
    val createdAt: Long,
)

@Entity(tableName = "conversations", indices = [Index("folderId")])
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    /** Nome de [com.dfdx047.lsdelite.model.ChatMode]. */
    val mode: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** null = fora de qualquer pasta. Sem FK de propósito: apagar a pasta só solta as conversas. */
    val folderId: Long? = null,
    /** Último modelo usado nesta conversa (id do catálogo). */
    val modelId: String? = null,
    /** Resumo da conversa para auto-compactação do histórico. */
    val summary: String? = null,
    /** ID da última mensagem incluída no resumo (antes dela o histórico original é mantido). */
    val summarizedThroughMessageId: Long? = null,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    /** Nome de [com.dfdx047.lsdelite.model.Role]. */
    val role: String,
    val content: String,
    val attachmentUri: String? = null,
    val attachmentMime: String? = null,
    val attachmentName: String? = null,
    val createdAt: Long,
)

@Dao
interface ChatDao {
    // ---------- Conversas ----------
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observeConversation(id: Long): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun conversation(id: Long): ConversationEntity?

    @Insert
    suspend fun insertConversation(entity: ConversationEntity): Long

    @Query("UPDATE conversations SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touch(id: Long, updatedAt: Long)

    @Query("UPDATE conversations SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("UPDATE conversations SET folderId = :folderId WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?)

    @Query("UPDATE conversations SET modelId = :modelId, mode = :mode WHERE id = :id")
    suspend fun setModel(id: Long, modelId: String, mode: String)

    @Query("UPDATE conversations SET summary = :summary, summarizedThroughMessageId = :throughId WHERE id = :id")
    suspend fun setSummary(id: Long, summary: String, throughId: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: Long)

    // ---------- Mensagens ----------
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    suspend fun messages(conversationId: Long): List<MessageEntity>

    @Insert
    suspend fun insertMessage(entity: MessageEntity): Long

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    /** Editar mensagem: apaga ela e tudo que veio depois na mesma conversa. */
    @Query("DELETE FROM messages WHERE conversationId = :conversationId AND id >= :fromId")
    suspend fun deleteMessagesFrom(conversationId: Long, fromId: Long)

    // ---------- Pastas ----------
    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE ASC")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun folder(id: Long): FolderEntity?

    @Insert
    suspend fun insertFolder(entity: FolderEntity): Long

    @Query("UPDATE folders SET name = :name, instructions = :instructions WHERE id = :id")
    suspend fun updateFolder(id: Long, name: String, instructions: String)

    @Query("UPDATE conversations SET folderId = NULL WHERE folderId = :folderId")
    suspend fun releaseFolderConversations(folderId: Long)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteFolder(id: Long)
}

@Database(
    entities = [ConversationEntity::class, MessageEntity::class, FolderEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        /** v1 → v2: pastas de projeto + pasta/modelo por conversa. Mantém o histórico existente. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `folders` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `instructions` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
                db.execSQL("ALTER TABLE `conversations` ADD COLUMN `folderId` INTEGER")
                db.execSQL("ALTER TABLE `conversations` ADD COLUMN `modelId` TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_conversations_folderId` ON `conversations` (`folderId`)")
            }
        }

        /** v2 → v3: resumo automático de conversa (auto-compact). Mantém o histórico existente. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN summary TEXT")
                db.execSQL("ALTER TABLE conversations ADD COLUMN summarizedThroughMessageId INTEGER")
            }
        }
    }
}
