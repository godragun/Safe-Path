package com.hades.safepath.data.repository

import com.hades.safepath.data.model.ChatMessage
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import io.github.jan.supabase.storage.storage
import io.github.jan.supabase.gotrue.auth
import javax.inject.Inject

class ChatRepository @Inject constructor() {
    private val db = com.hades.safepath.data.remote.SupabaseClient.client.postgrest
    private val realtime = com.hades.safepath.data.remote.SupabaseClient.client.realtime

    @kotlinx.serialization.Serializable
    private data class ChatMessageInsert(
        @kotlinx.serialization.SerialName("room_id") val roomId: String,
        @kotlinx.serialization.SerialName("user_id") val userId: String,
        @kotlinx.serialization.SerialName("sender_name") val senderName: String,
        @kotlinx.serialization.SerialName("is_anonymous") val isAnonymous: Boolean,
        val message: String,
        @kotlinx.serialization.SerialName("image_url") val imageUrl: String? = null
    )

    suspend fun sendMessage(roomId: String, message: String,
                            senderName: String, isAnonymous: Boolean, imageUrl: String? = null): Result<Unit> {
        return try {
            val auth = com.hades.safepath.data.remote.SupabaseClient.client.auth
            val currentUser = auth.currentSessionOrNull()?.user
            val finalUserId = currentUser?.id ?: "anon-${System.currentTimeMillis()}"
            
            val insertModel = ChatMessageInsert(
                roomId = roomId,
                userId = finalUserId,
                senderName = if (isAnonymous) "Anonymous" else senderName,
                isAnonymous = isAnonymous,
                message = message,
                imageUrl = imageUrl
            )
            db["chat_messages"].insert(insertModel)
            Result.success(Unit)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }

    suspend fun uploadImage(byteArray: ByteArray): Result<String> {
        return try {
            val auth = com.hades.safepath.data.remote.SupabaseClient.client.auth
            val userId = auth.currentSessionOrNull()?.user?.id ?: "anon"
            val timestamp = System.currentTimeMillis()
            val path = "$userId/$timestamp.jpg"
            
            val bucket = com.hades.safepath.data.remote.SupabaseClient.client.storage["chat-images"]
            bucket.upload(path, byteArray, upsert = true)
            
            val publicUrl = bucket.publicUrl(path)
            Result.success(publicUrl)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }

    suspend fun getMessages(roomId: String): List<ChatMessage> {
        return try {
            db["chat_messages"].select {
                filter { eq("room_id", roomId) }
                order("created_at", io.github.jan.supabase.postgrest.query.Order.ASCENDING)
                limit(100)
            }.decodeList<ChatMessage>()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun observeMessages(roomId: String): Flow<List<ChatMessage>> = callbackFlow {
        // Initial load
        trySend(getMessages(roomId))

        // Real-time updates
        val channel = realtime.channel("chat-$roomId")
        val job = launch {
            channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
                table = "chat_messages"
                filter = "room_id=eq.$roomId"
            }.collect { _ ->
                trySend(getMessages(roomId))
            }
        }
        
        launch {
            channel.subscribe()
        }
        
        awaitClose {
            job.cancel()
            kotlinx.coroutines.GlobalScope.launch {
                channel.unsubscribe()
            }
        }
    }
}
