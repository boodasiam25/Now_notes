package com.example.notespdf

import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.notespdf.data.NotesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var repo: NotesRepository
    private lateinit var statusText: TextView
    private lateinit var outputText: TextView

    private val pickFileLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        uploadSelectedUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = NotesRepository(this)

        val emailInput = EditText(this).apply {
            hint = "Email"
            setText("test1@example.com")
        }
        val passwordInput = EditText(this).apply {
            hint = "Password"
            setText("Password123!")
        }
        val titleInput = EditText(this).apply {
            hint = "عنوان الملاحظة"
        }
        val contentInput = EditText(this).apply {
            hint = "محتوى الملاحظة"
        }

        statusText = TextView(this).apply {
            text = if (repo.hasToken()) "الحالة: مسجل دخول (JWT محفوظ)" else "الحالة: غير مسجل"
            setPadding(0, 16, 0, 16)
        }

        val loginBtn = Button(this).apply { text = "تسجيل دخول" }
        val registerBtn = Button(this).apply { text = "حساب جديد" }
        val addNoteBtn = Button(this).apply { text = "حفظ ملاحظة" }
        val refreshBtn = Button(this).apply { text = "تحديث الملاحظات والمرفقات" }
        val pickFileBtn = Button(this).apply { text = "اختيار ورفع ملف (PDF/TXT)" }
        val logoutBtn = Button(this).apply { text = "خروج" }

        outputText = TextView(this).apply {
            text = ""
            setPadding(0, 24, 0, 24)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
            addView(statusText)
            addView(emailInput)
            addView(passwordInput)
            addView(loginBtn)
            addView(registerBtn)
            addView(titleInput)
            addView(contentInput)
            addView(addNoteBtn)
            addView(refreshBtn)
            addView(pickFileBtn)
            addView(logoutBtn)
            addView(outputText)
        }

        setContentView(ScrollView(this).apply { addView(layout) })

        loginBtn.setOnClickListener {
            runIo(
                action = {
                    val ok = repo.login(
                        emailInput.text.toString().trim(),
                        passwordInput.text.toString()
                    )
                    if (!ok) error("لم يتم استلام JWT")
                    "تم تسجيل الدخول"
                },
                onSuccess = { msg ->
                    statusText.text = "الحالة: مسجل دخول (JWT محفوظ)"
                    toast(msg)
                    loadNotesAndAttachments()
                }
            )
        }

        registerBtn.setOnClickListener {
            runIo(
                action = {
                    val email = emailInput.text.toString().trim()
                    val ok = repo.register(
                        email = email,
                        password = passwordInput.text.toString(),
                        displayName = email.substringBefore("@").ifBlank { "User" }
                    )
                    if (!ok) error("فشل إنشاء الحساب")
                    "تم إنشاء الحساب وتسجيل الدخول"
                },
                onSuccess = { msg ->
                    statusText.text = "الحالة: مسجل دخول (JWT محفوظ)"
                    toast(msg)
                    loadNotesAndAttachments()
                }
            )
        }

        addNoteBtn.setOnClickListener {
            val title = titleInput.text.toString().trim()
            val content = contentInput.text.toString().trim()
            if (title.isEmpty()) {
                toast("اكتب عنوان الملاحظة أولًا")
                return@setOnClickListener
            }
            runIo(
                action = {
                    repo.addNote(title, content)
                    "تم حفظ الملاحظة"
                },
                onSuccess = { msg ->
                    titleInput.text.clear()
                    contentInput.text.clear()
                    toast(msg)
                    loadNotesAndAttachments()
                }
            )
        }

        refreshBtn.setOnClickListener { loadNotesAndAttachments() }

        pickFileBtn.setOnClickListener {
            pickFileLauncher.launch("*/*")
        }

        logoutBtn.setOnClickListener {
            repo.logout()
            statusText.text = "الحالة: غير مسجل"
            outputText.text = ""
            toast("تم تسجيل الخروج")
        }

        if (repo.hasToken()) {
            loadNotesAndAttachments()
        }
    }

    private fun uploadSelectedUri(uri: Uri) {
        runIo(
            action = {
                val ok = repo.uploadUri(uri)
                if (!ok) error("تعذر قراءة الملف المختار")
                "تم رفع الملف إلى Backblaze B2"
            },
            onSuccess = { msg ->
                toast(msg)
                loadNotesAndAttachments()
            }
        )
    }

    private fun loadNotesAndAttachments() {
        runIo(
            action = {
                val notes = repo.fetchNotes()
                val attachments = repo.fetchAttachments()
                buildString {
                    appendLine("=== الملاحظات (${notes.size}) ===")
                    notes.forEach { n ->
                        appendLine("- ${n.title.orEmpty()}: ${n.content.orEmpty()}")
                    }
                    appendLine()
                    appendLine("=== المرفقات (${attachments.size}) ===")
                    attachments.forEach { a ->
                        appendLine("- ${a.file_name.orEmpty()} (${a.size_bytes ?: 0} bytes)")
                    }
                }
            },
            onSuccess = { summary -> outputText.text = summary }
        )
    }

    private fun <T> runIo(action: suspend () -> T, onSuccess: (T) -> Unit) {
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { action() }
                onSuccess(result)
            } catch (e: Exception) {
                toast("خطأ: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
