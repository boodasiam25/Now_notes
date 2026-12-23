package com.example.notespdf.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream

object ImagePdfConverter {

    fun createPdfFromImages(
        context: Context,
        imageUris: List<Uri>,
        accountId: String
    ): Uri {
        val safeId = accountId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outDir = File(context.cacheDir, "account_pdfs/$safeId").apply { mkdirs() }
        val outFile = File(outDir, "${safeId}_${System.currentTimeMillis()}.pdf")

        val doc = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        imageUris.forEachIndexed { index, uri ->
            context.contentResolver.openInputStream(uri)?.use { input ->
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                val bmp: Bitmap? = BitmapFactory.decodeStream(input, null, opts)
                if (bmp != null) {
                    val pageWidth = 595
                    val pageHeight = 842
                    val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
                    val page = doc.startPage(pageInfo)
                    val canvas: Canvas = page.canvas

                    val scale = minOf(
                        (pageWidth - 48f) / bmp.width,
                        (pageHeight - 48f) / bmp.height
                    )
                    val drawW = (bmp.width * scale).toInt()
                    val drawH = (bmp.height * scale).toInt()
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
        return Uri.fromFile(outFile)
    }

    fun renderFirstPagePreview(context: Context, pdfUri: Uri): Bitmap? {
        val file = File(pdfUri.path ?: return null)
        if (!file.exists()) return null
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return pfd.use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (renderer.pageCount == 0) return null
                renderer.openPage(0).use { page ->
                    val bmp = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }
}
