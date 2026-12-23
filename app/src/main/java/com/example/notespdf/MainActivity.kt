package com.example.notespdf

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.Gravity
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.notespdf.pdf.PdfEngine
import com.example.notespdf.pdf.PdfSession
import java.io.File

class MainActivity : AppCompatActivity() {

    private var accountId: String = "LOCAL_DOC"
    private var accountName: String = "مستند محلي"
    private var targetFolder: String = "local"

    private val stagedImages = mutableListOf<Uri>()
    private var currentSession: PdfSession? = null
    private var currentPageIndex: Int = 0
    private var currentZoom: Float = 1.0f
    private var currentRotation: Int = 0
    private var currentPreviewBitmap: Bitmap? = null

    private lateinit var tvHeader: TextView
    private lateinit var tvPageInfo: TextView
    private lateinit var ivViewer: ImageView

    private val imagePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                pickImagesLauncher.launch("image/*")
            } else {
                Toast.makeText(this, "يلزم إذن الصور فقط لتحويل صور الحساب إلى PDF", Toast.LENGTH_SHORT).show()
            }
        }

    private val pickImagesLauncher =
        registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            if (uris.isEmpty()) return@registerForActivityResult
            stagedImages.clear()
            stagedImages.addAll(uris)
            generateAndOpenPdf(stagedImages, "${accountId}_pdf")
        }

    private val openPdfLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri ?: return@registerForActivityResult
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val copied = PdfEngine.copyPickedPdfToCache(this, uri, accountId)
            if (copied != null) {
                openPdfFile(copied)
            } else {
                Toast.makeText(this, "تعذر فتح ملف PDF", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        intent?.let { incoming ->
            incoming.getStringExtra("EXTRA_ACCOUNT_ID")?.let { accountId = it }
            incoming.getStringExtra("EXTRA_ACCOUNT_NAME")?.let { accountName = it }
            incoming.getStringExtra("EXTRA_TARGET_FOLDER")?.let { targetFolder = it }
        }

        tvHeader = TextView(this).apply {
            text = "Now Notes PDF • $accountName ($accountId)\nالمسار: $targetFolder"
            textSize = 15f
            setPadding(0, 0, 0, 16)
        }

        tvPageInfo = TextView(this).apply {
            text = "لا يوجد ملف مفتوح"
            gravity = Gravity.CENTER
            textSize = 14f
            setPadding(0, 12, 0, 12)
        }

        val btnPickImages = Button(this).apply {
            text = "صور → PDF (إذن الصور فقط)"
            setOnClickListener { requestImagesPermissionAndPick() }
        }

        val btnOpenPdf = Button(this).apply {
            text = "فتح PDF من الجهاز"
            setOnClickListener { openPdfLauncher.launch(arrayOf("application/pdf")) }
        }

        val btnRecent = Button(this).apply {
            text = "الملفات الأخيرة / دمج"
            setOnClickListener { showRecentPdfsDialog() }
        }

        val btnManageImages = Button(this).apply {
            text = "ترتيب/حذف الصور (${stagedImages.size})"
            setOnClickListener { showStagedImagesDialog() }
        }

        val topActionsRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(btnPickImages)
            addView(btnOpenPdf)
        }

        val topActionsRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(btnRecent)
            addView(btnManageImages)
        }

        val btnPrev = Button(this).apply {
            text = "السابق"
            setOnClickListener {
                if (currentPageIndex > 0) {
                    currentPageIndex--
                    renderCurrentPage()
                }
            }
        }

        val btnNext = Button(this).apply {
            text = "التالي"
            setOnClickListener {
                val maxPage = (currentSession?.pageCount ?: 1) - 1
                if (currentPageIndex < maxPage) {
                    currentPageIndex++
                    renderCurrentPage()
                }
            }
        }

        val btnZoomIn = Button(this).apply {
            text = "تكبير +"
            setOnClickListener {
                currentZoom = (currentZoom + 0.35f).coerceAtMost(3.2f)
                renderCurrentPage()
            }
        }

        val btnZoomOut = Button(this).apply {
            text = "تصغير -"
            setOnClickListener {
                currentZoom = (currentZoom - 0.35f).coerceAtLeast(0.8f)
                renderCurrentPage()
            }
        }

        val btnRotate = Button(this).apply {
            text = "تدوير 90°"
            setOnClickListener {
                currentRotation = (currentRotation + 90) % 360
                renderCurrentPage()
            }
        }

        val controlsBar = HorizontalScrollView(this).apply {
            addView(
                LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(btnPrev)
                    addView(btnNext)
                    addView(btnZoomOut)
                    addView(btnZoomIn)
                    addView(btnRotate)
                }
            )
        }

        val btnShare = Button(this).apply {
            text = "مشاركة PDF"
            setOnClickListener { shareCurrentPdf() }
        }

        val btnPrint = Button(this).apply {
            text = "طباعة"
            setOnClickListener { printCurrentPdf() }
        }

        val btnReturnToAdmin = Button(this).apply {
            text = "إرسال لتطبيق الإدارة"
            setOnClickListener { returnPdfToAdminApp() }
        }

        val bottomActions = HorizontalScrollView(this).apply {
            addView(
                LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(btnReturnToAdmin)
                    addView(btnShare)
                    addView(btnPrint)
                }
            )
        }

        ivViewer = ImageView(this).apply {
            adjustViewBounds = true
            setBackgroundColor(0xFF1A1C1E.toInt())
        }

        val viewerScroll = ScrollView(this).apply {
            addView(
                HorizontalScrollView(this@MainActivity).apply {
                    addView(ivViewer)
                }
            )
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 64, 24, 24)
            addView(tvHeader)
            addView(topActionsRow1)
            addView(topActionsRow2)
            addView(controlsBar)
            addView(tvPageInfo)
            addView(bottomActions)
            addView(viewerScroll, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ))
        }

        setContentView(root)

        PdfEngine.listRecentPdfs(this).firstOrNull()?.let { openPdfFile(it) }
    }

    private fun requestImagesPermissionAndPick() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) {
            pickImagesLauncher.launch("image/*")
        } else {
            imagePermissionLauncher.launch(perm)
        }
    }

    private fun generateAndOpenPdf(images: List<Uri>, title: String) {
        val file = PdfEngine.createPdfFromImages(this, images, accountId, title)
        openPdfFile(file)
        Toast.makeText(this, "تم إنشاء ${file.name}", Toast.LENGTH_SHORT).show()
    }

    private fun openPdfFile(file: File) {
        currentSession?.close()
        val session = PdfEngine.openSession(file) ?: return
        currentSession = session
        currentPageIndex = 0
        currentZoom = 1.0f
        currentRotation = 0
        renderCurrentPage()
    }

    private fun renderCurrentPage() {
        val session = currentSession ?: return
        currentPreviewBitmap?.recycle()
        val bmp = session.renderPage(currentPageIndex, currentZoom, currentRotation)
        currentPreviewBitmap = bmp
        ivViewer.setImageBitmap(bmp)
        tvPageInfo.text = "${session.file.name} • صفحة ${currentPageIndex + 1} / ${session.pageCount} • ${(currentZoom * 100).toInt()}%"
    }

    private fun showStagedImagesDialog() {
        if (stagedImages.isEmpty()) {
            Toast.makeText(this, "لا توجد صور مضافة حاليًا", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = stagedImages.mapIndexed { idx, uri -> "صورة ${idx + 1}: ${uri.lastPathSegment ?: uri}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("إدارة صور التحويل (اضغط لحذف صورة)")
            .setItems(labels) { _, which ->
                stagedImages.removeAt(which)
                if (stagedImages.isNotEmpty()) {
                    generateAndOpenPdf(stagedImages, "${accountId}_pdf")
                } else {
                    Toast.makeText(this, "تم تفريغ قائمة الصور", Toast.LENGTH_SHORT).show()
                }
            }
            .setPositiveButton("إعادة توليد PDF") { _, _ ->
                generateAndOpenPdf(stagedImages, "${accountId}_pdf")
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun showRecentPdfsDialog() {
        val files = PdfEngine.listRecentPdfs(this)
        if (files.isEmpty()) {
            Toast.makeText(this, "لا توجد ملفات PDF محفوظة", Toast.LENGTH_SHORT).show()
            return
        }
        val names = files.map { "${it.name} (${(it.length() / 1024).coerceAtLeast(1)} KB)" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("الملفات الأخيرة (فتح أو دمج أول ملفين)")
            .setItems(names) { _, which -> openPdfFile(files[which]) }
            .setPositiveButton("دمج أحدث ملفين") { _, _ ->
                if (files.size < 2) {
                    Toast.makeText(this, "يلزم ملفان على الأقل للدمج", Toast.LENGTH_SHORT).show()
                } else {
                    PdfEngine.mergePdfs(this, files.take(2), accountId)?.let { openPdfFile(it) }
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun shareCurrentPdf() {
        val file = currentSession?.file ?: run {
            Toast.makeText(this, "افتح ملف PDF أولًا", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = PdfEngine.shareUri(this, file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, "مشاركة ملف PDF"))
    }

    private fun printCurrentPdf() {
        val file = currentSession?.file ?: run {
            Toast.makeText(this, "افتح ملف PDF أولًا", Toast.LENGTH_SHORT).show()
            return
        }
        val printManager = getSystemService(PRINT_SERVICE) as PrintManager
        val adapter = object : android.print.PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: android.os.CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = android.print.PrintDocumentInfo.Builder(file.name)
                    .setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(android.print.PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out android.print.PageRange>?,
                destination: android.os.ParcelFileDescriptor?,
                cancellationSignal: android.os.CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("تعذر الوصول لوجهة الطباعة")
                    return
                }
                runCatching {
                    file.inputStream().use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output -> input.copyTo(output) }
                    }
                    callback?.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
                }.onFailure {
                    callback?.onWriteFailed(it.message)
                }
            }
        }
        printManager.print(file.name, adapter, PrintAttributes.Builder().build())
    }

    private fun returnPdfToAdminApp() {
        val file = currentSession?.file ?: run {
            Toast.makeText(this, "أنشئ أو افتح ملف PDF أولًا", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = PdfEngine.shareUri(this, file)
        val resultIntent = Intent().apply {
            data = uri
            putExtra("EXTRA_ACCOUNT_ID", accountId)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }

    override fun onDestroy() {
        currentPreviewBitmap?.recycle()
        currentSession?.close()
        super.onDestroy()
    }
}
