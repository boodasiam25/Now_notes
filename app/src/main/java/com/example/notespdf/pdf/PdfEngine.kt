package com.example.notespdf.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

data class PdfSession(
    val file: File,
    val pfd: ParcelFileDescriptor,
    val renderer: PdfRenderer
) {
    val pageCount: Int get() = renderer.pageCount

    fun renderPage(index: Int, zoom: Float = 1f, rotationDeg: Int = 0): Bitmap? {
        if (index !in 0 until pageCount) return null
        renderer.openPage(index).use { page ->
            val scale = (1.5f * zoom).coerceIn(0.75f, 3.5f)
            val rawW = (page.width * scale).toInt().coerceAtLeast(1)
            val rawH = (page.height * scale).toInt().coerceAtLeast(1)
            val rawBitmap = Bitmap.createBitmap(rawW, rawH, Bitmap.Config.ARGB_8888)
            page.render(rawBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

            if (rotationDeg % 360 == 0) return rawBitmap
            val matrix = Matrix().apply { postRotate((rotationDeg % 360).toFloat()) }
            val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
            rawBitmap.recycle()
            return rotated
        }
    }

    fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

object PdfEngine {

    fun createPdfFromImages(
        context: Context,
        imageUris: List<Uri>,
        accountId: String,
        customTitle: String? = null
    ): File {
        val safeId = accountId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outDir = File(context.cacheDir, "account_pdfs/$safeId").apply { mkdirs() }
        val baseName = customTitle?.takeIf { it.isNotBlank() }
            ?.replace(Regex("[^A-Za-z0-9_\\-\u0600-\u06FF ]"), "_")
            ?: "${safeId}_${System.currentTimeMillis()}"
        val outFile = File(outDir, "$baseName.pdf")

        val doc = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        imageUris.forEachIndexed { index, uri ->
            context.contentResolver.openInputStream(uri)?.use { input ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, bounds)

                val maxDim = 1800
                var sample = 1
                while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                    sample *= 2
                }

                context.contentResolver.openInputStream(uri)?.use { decodeStream ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    val bmp = BitmapFactory.decodeStream(decodeStream, null, opts) ?: return@use
                    val pageWidth = 595
                    val pageHeight = 842
                    val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
                    val page = doc.startPage(pageInfo)
                    val canvas: Canvas = page.canvas

                    val margin = 36f
                    val scale = minOf(
                        (pageWidth - margin * 2) / bmp.width.coerceAtLeast(1),
                        (pageHeight - margin * 2) / bmp.height.coerceAtLeast(1)
                    )
                    val drawW = (bmp.width * scale).toInt().coerceAtLeast(1)
                    val drawH = (bmp.height * scale).toInt().coerceAtLeast(1)
                    val left = (pageWidth - drawW) / 2
                    val top = (pageHeight - drawH) / 2
                    canvas.drawBitmap(bmp, null, Rect(left, top, left + drawW, top + drawH), paint)

                    doc.finishPage(page)
                    bmp.recycle()
                }
            }
        }

        FileOutputStream(outFile).use { fos -> doc.writeTo(fos) }
        doc.close()
        return outFile
    }

    fun copyPickedPdfToCache(context: Context, sourceUri: Uri, accountId: String): File? {
        val safeId = accountId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outDir = File(context.cacheDir, "account_pdfs/$safeId").apply { mkdirs() }
        val outFile = File(outDir, "imported_${System.currentTimeMillis()}.pdf")
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(outFile).use { output -> input.copyTo(output) }
            return outFile
        }
        return null
    }

    fun mergePdfs(context: Context, pdfFiles: List<File>, accountId: String): File? {
        if (pdfFiles.isEmpty()) return null
        val safeId = accountId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outDir = File(context.cacheDir, "account_pdfs/$safeId").apply { mkdirs() }
        val outFile = File(outDir, "merged_${System.currentTimeMillis()}.pdf")

        val doc = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        var pageNumber = 1

        pdfFiles.forEach { file ->
            if (!file.exists()) return@forEach
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            pfd.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val bmp = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            val info = PdfDocument.PageInfo.Builder(page.width, page.height, pageNumber++).create()
                            val pdfPage = doc.startPage(info)
                            pdfPage.canvas.drawBitmap(bmp, null, Rect(0, 0, page.width, page.height), paint)
                            doc.finishPage(pdfPage)
                            bmp.recycle()
                        }
                    }
                }
            }
        }

        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    fun openSession(file: File): PdfSession? {
        if (!file.exists()) return null
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        return PdfSession(file, pfd, renderer)
    }

    fun listRecentPdfs(context: Context): List<File> {
        val root = File(context.cacheDir, "account_pdfs")
        if (!root.exists()) return emptyList()
        return root.walkTopDown()
            .filter { it.isFile && it.extension.equals("pdf", ignoreCase = true) }
            .sortedByDescending { it.lastModified() }
            .toList()
    }

    fun shareUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
