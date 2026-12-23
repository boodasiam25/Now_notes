package com.example.notespdf.data

import android.content.Context
import android.net.Uri

class NotesRepository(context: Context) {
    private val appContext = context.applicationContext
    private val tokenStore = TokenStore(appContext)
    private val api = ApiClient.create(tokenStore)

    fun hasToken(): Boolean = !tokenStore.getToken().isNullOrBlank()

    suspend fun login(email: String, password: String): Boolean {
        val token = api.login(AuthRequest(email = email, password = password)).token
        if (token.isNullOrBlank()) return false
        tokenStore.saveToken(token)
        return true
    }

    suspend fun register(email: String, password: String, displayName: String): Boolean {
        val token = api.register(
            AuthRequest(email = email, password = password, display_name = displayName)
        ).token
        if (token.isNullOrBlank()) return false
        tokenStore.saveToken(token)
        return true
    }

    suspend fun fetchNotes(): List<NoteItem> = api.getNotes().notes

    suspend fun addNote(title: String, content: String, pageNumber: Int = 1) {
        api.createNote(CreateNoteRequest(title = title, content = content, page_number = pageNumber))
    }

    suspend fun fetchAttachments(): List<AttachmentItem> = api.getAttachments().attachments

    suspend fun uploadUri(uri: Uri): Boolean {
        val part = FileUploader.uriToMultipart(appContext, uri) ?: return false
        api.uploadAttachment(part)
        return true
    }

    fun logout() = tokenStore.clear()
}
