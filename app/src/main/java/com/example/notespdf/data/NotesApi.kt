package com.example.notespdf.data

import okhttp3.MultipartBody
import retrofit2.http.*

data class AuthRequest(
    val email: String,
    val password: String,
    val display_name: String? = null
)

data class AuthResponse(val token: String?)

data class NoteItem(
    val id: String?,
    val title: String?,
    val content: String?,
    val page_number: Int?
)

data class NotesResponse(val notes: List<NoteItem> = emptyList())

data class CreateNoteRequest(
    val title: String,
    val content: String,
    val page_number: Int = 1
)

data class AttachmentItem(
    val id: String?,
    val file_name: String?,
    val mime_type: String?,
    val size_bytes: Long?
)

data class AttachmentsResponse(val attachments: List<AttachmentItem> = emptyList())

interface NotesApi {
    @POST("auth/register")
    suspend fun register(@Body body: AuthRequest): AuthResponse

    @POST("auth/login")
    suspend fun login(@Body body: AuthRequest): AuthResponse

    @GET("notes")
    suspend fun getNotes(): NotesResponse

    @POST("notes")
    suspend fun createNote(@Body body: CreateNoteRequest): Map<String, Any>

    @GET("attachments")
    suspend fun getAttachments(): AttachmentsResponse

    @Multipart
    @POST("attachments/upload")
    suspend fun uploadAttachment(@Part file: MultipartBody.Part): Map<String, Any>
}
