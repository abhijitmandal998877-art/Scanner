package com.example.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

object ImageUtils {

    /**
     * Combines front and back bitmaps vertically into a single "page" canvas.
     */
    fun combineFrontAndBack(front: Bitmap, back: Bitmap): Bitmap {
        // We will create an elegant A4-proportioned vertical page.
        // Page width of 1200px, height of 1697px (roughly standard 1:1.414 aspect ratio).
        val pageWidth = 1200
        val pageHeight = 1697
        
        val combinedBitmap = Bitmap.createBitmap(pageWidth, pageHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(combinedBitmap)
        
        // Paint background white (clean page)
        canvas.drawColor(Color.WHITE)
        
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        
        // Let's draw some faint border or text to make it extremely premium
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.LTGRAY
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        
        // Draw elegant page outline
        canvas.drawRect(10f, 10f, pageWidth - 10f, pageHeight - 10f, borderPaint)
        
        // Calculate card dimensions:
        // Card width: 1000px, height: scaled relative to original card aspect ratio (around 630px).
        val cardWidth = 960
        val cardHeight = 600
        
        // Front Side Rect (Top half)
        val frontLeft = ((pageWidth - cardWidth) / 2).toFloat()
        val frontTop = 150f
        
        // Back Side Rect (Bottom half)
        val backLeft = frontLeft
        val backTop = 850f
        
        // Resize of individual front/back bitmaps to draw them beautifully
        val scaledFront = Bitmap.createScaledBitmap(front, cardWidth, cardHeight, true)
        val scaledBack = Bitmap.createScaledBitmap(back, cardWidth, cardHeight, true)
        
        // Draw shadow of card (subtle grey border) for extreme polish
        val shadowPaint = Paint().apply {
            color = Color.parseColor("#E0E0E0")
            style = Paint.Style.FILL
        }
        
        canvas.drawRoundRect(frontLeft - 8, frontTop - 8, frontLeft + cardWidth + 8, frontTop + cardHeight + 8, 16f, 16f, shadowPaint)
        canvas.drawRoundRect(backLeft - 8, backTop - 8, backLeft + cardWidth + 8, backTop + cardHeight + 8, 16f, 16f, shadowPaint)
        
        // Draw Front & Back
        canvas.drawBitmap(scaledFront, frontLeft, frontTop, paint)
        canvas.drawBitmap(scaledBack, backLeft, backTop, paint)
        
        // Draw Labels helping visual categorization
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 28f
            textAlign = Paint.Align.CENTER
        }
        
        canvas.drawText("CARD FRONT SIDE", (pageWidth / 2).toFloat(), frontTop - 30, labelPaint)
        canvas.drawText("CARD BACK SIDE", (pageWidth / 2).toFloat(), backTop - 30, labelPaint)
        
        // Footer tag
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Scanned & Compressed with Document & Card Scanner", (pageWidth / 2).toFloat(), pageHeight - 60f, footerPaint)
        
        // Recycle scaled copies to free memory
        if (scaledFront != front) scaledFront.recycle()
        if (scaledBack != back) scaledBack.recycle()
        
        return combinedBitmap
    }

    /**
     * Compresses a bitmap so that its final JPEG byte size falls within a target range (minKB - maxKB).
     * If the compressed file is bigger than max, scale down dimensions and drop jpeg quality.
     * If the compressed file is smaller than min, pad with trailing bytes to reach target.
     */
    fun compressBitmapToSize(originalBitmap: Bitmap, minSizeKB: Double, maxSizeKB: Double): ByteArray {
        val minBytes = (minSizeKB * 1024).toInt()
        val maxBytes = (maxSizeKB * 1024).toInt()
        
        var quality = 100
        var scale = 1.0f
        var workingBitmap = originalBitmap
        var compressedBytes: ByteArray
        
        // Loop down scale and quality to fit target Max Size
        var attempts = 0
        while (attempts < 15) {
            val bos = ByteArrayOutputStream()
            workingBitmap.compress(Bitmap.CompressFormat.JPEG, quality, bos)
            compressedBytes = bos.toByteArray()
            
            val currentSize = compressedBytes.size
            if (currentSize <= maxBytes) {
                // Perfect, fits the max size! 
                // Now let's check if it meets the Min Size.
                if (currentSize >= minBytes) {
                    if (workingBitmap != originalBitmap) {
                        workingBitmap.recycle()
                    }
                    return compressedBytes
                } else {
                    // It's too small. This is common for clean, document images.
                    // We can pad with trailing neutral byte values after the normal EOI (FF D9) marker!
                    val paddingRequired = minBytes - currentSize
                    if (paddingRequired > 0) {
                        val paddedBytes = ByteArray(minBytes)
                        System.arraycopy(compressedBytes, 0, paddedBytes, 0, currentSize)
                        // Fill remaining with zeroes or neutral characters
                        for (i in currentSize until minBytes) {
                            paddedBytes[i] = 0x20.toByte() // Space / zero pad
                        }
                        if (workingBitmap != originalBitmap) {
                            workingBitmap.recycle()
                        }
                        return paddedBytes
                    }
                    return compressedBytes
                }
            }
            
            // If it exceeded max size:
            if (quality > 30) {
                quality -= 10 // Try lowering quality
            } else {
                // Lower quality is not enough, scale down image size
                scale *= 0.8f
                if (workingBitmap != originalBitmap) {
                    workingBitmap.recycle()
                }
                
                val width = (originalBitmap.width * scale).toInt().coerceAtLeast(100)
                val height = (originalBitmap.height * scale).toInt().coerceAtLeast(100)
                workingBitmap = Bitmap.createScaledBitmap(originalBitmap, width, height, true)
                quality = 90 // Reset quality on smaller layout scale
            }
            attempts++
        }
        
        // Fallback if loop ends: do a best-effort compression at quality 15
        val bos = ByteArrayOutputStream()
        workingBitmap.compress(Bitmap.CompressFormat.JPEG, 15, bos)
        compressedBytes = bos.toByteArray()
        if (workingBitmap != originalBitmap) {
            workingBitmap.recycle()
        }
        return compressedBytes
    }

    /**
     * Saves raw bytes to a file in the app private cache/file storage directory.
     */
    fun saveByteArrayToInternalFile(context: Context, bytes: ByteArray, fileName: String): File {
        val storageDir = File(context.filesDir, "scanned_docs")
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        val file = File(storageDir, fileName)
        FileOutputStream(file).use { fos ->
            fos.write(bytes)
        }
        return file
    }

    /**
     * Compiles an image byte array to a PDF single page PDF document.
     */
    fun saveCombinedPdf(context: Context, imageBytes: ByteArray, pdfFileName: String): File? {
        val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size) ?: return null
        val pdfDocument = PdfDocument()
        
        // Standard A4 dimensions in postscript points is 595 x 842
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        
        val canvas = page.canvas
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        
        // Calculate scaling to fit the A4 page margins nicely
        val margin = 30f
        val printableWidth = 595f - (2 * margin)
        val printableHeight = 842f - (2 * margin)
        
        var dWidth = bitmap.width.toFloat()
        var dHeight = bitmap.height.toFloat()
        val scaleX = printableWidth / dWidth
        val scaleY = printableHeight / dHeight
        val scale = minOf(scaleX, scaleY)
        
        val finalWidth = dWidth * scale
        val finalHeight = dHeight * scale
        val xOffset = margin + (printableWidth - finalWidth) / 2
        val yOffset = margin + (printableHeight - finalHeight) / 2
        
        val scaledBitmap = Bitmap.createScaledBitmap(bitmap, finalWidth.toInt(), finalHeight.toInt(), true)
        canvas.drawBitmap(scaledBitmap, xOffset, yOffset, paint)
        
        pdfDocument.finishPage(page)
        
        val storageDir = File(context.filesDir, "scanned_docs")
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        val pdfFile = File(storageDir, pdfFileName)
        
        return try {
            FileOutputStream(pdfFile).use { fos ->
                pdfDocument.writeTo(fos)
            }
            pdfDocument.close()
            scaledBitmap.recycle()
            bitmap.recycle()
            pdfFile
        } catch (e: IOException) {
            e.printStackTrace()
            pdfDocument.close()
            null
        }
    }
}
