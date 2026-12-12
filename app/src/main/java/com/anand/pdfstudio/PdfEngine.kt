package com.anand.pdfstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object PdfEngine {

    fun init(context: Context) {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    /** 1. COMPRESS PDF: Supports "compact", "balanced", and "target" (exact KB limit) */
    suspend fun compressPdf(
        context: Context,
        inputUri: Uri,
        outputUri: Uri,
        mode: String = "balanced",
        jpegQuality: Int = 65,
        maxDimension: Int = 1400,
        grayscale: Boolean = false,
        targetSizeKb: Int = 500
    ): Pair<Long, Long> = withContext(Dispatchers.IO) {
        val tempIn = copyUriToTemp(context, inputUri, "in_comp.pdf")
        val tempOut = File(context.cacheDir, "out_comp.pdf")
        val beforeBytes = tempIn.length()

        try {
            when (mode) {
                "target" -> {
                    val targetBytes = (targetSizeKb.coerceAtLeast(20) * 1024L)
                    if (beforeBytes <= targetBytes) {
                        tempIn.copyTo(tempOut, overwrite = true)
                    } else {
                        compressToTargetBytes(context, tempIn, tempOut, targetBytes, grayscale)
                    }
                }
                "compact" -> {
                    renderCompressedPdfToFile(
                        tempIn = tempIn,
                        outFile = tempOut,
                        maxDim = maxDimension.coerceAtMost(1050),
                        jpegQuality = jpegQuality.coerceAtMost(45),
                        grayscale = grayscale
                    )
                }
                else -> {
                    downsampleEmbeddedImages(tempIn, tempOut, jpegQuality, maxDimension, grayscale)
                    if (!tempOut.exists() || tempOut.length() >= (beforeBytes * 0.92).toLong()) {
                        renderCompressedPdfToFile(tempIn, tempOut, maxDimension, jpegQuality, grayscale)
                    }
                }
            }

            val finalBytes = tempOut.length()
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                tempOut.inputStream().use { it.copyTo(out) }
            }
            Pair(beforeBytes, finalBytes)
        } finally {
            tempIn.delete()
            tempOut.delete()
        }
    }

    private fun downsampleEmbeddedImages(
        tempIn: File,
        tempOut: File,
        jpegQuality: Int,
        maxDimension: Int,
        grayscale: Boolean
    ) {
        PDDocument.load(tempIn, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            doc.documentInformation = PDDocumentInformation()
            for (page in doc.pages) {
                val resources = page.resources ?: continue
                for (name in resources.xObjectNames) {
                    try {
                        val xObj = resources.getXObject(name)
                        if (xObj is PDImageXObject) {
                            val largestSide = maxOf(xObj.width, xObj.height)
                            val subsampling = maxOf(1, largestSide / maxDimension)
                            val bmp = xObj.getImage(null, subsampling) ?: continue
                            val scaled = scaleBitmap(bmp, maxDimension)
                            val processed = if (grayscale) toGrayscale(scaled) else scaled
                            val compressed = JPEGFactory.createFromImage(doc, processed, jpegQuality / 100f)
                            resources.put(name, compressed)
                            if (processed !== scaled) processed.recycle()
                            if (scaled !== bmp) scaled.recycle()
                            bmp.recycle()
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
            doc.save(tempOut)
        }
    }

    private fun renderCompressedPdfToFile(
        tempIn: File,
        outFile: File,
        maxDim: Int,
        jpegQuality: Int,
        grayscale: Boolean
    ) {
        val safeQuality = (jpegQuality.coerceIn(4, 95)) / 100f
        ParcelFileDescriptor.open(tempIn, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val origW = page.width.coerceAtLeast(1)
                            val origH = page.height.coerceAtLeast(1)
                            val scale = maxDim.toFloat() / maxOf(origW, origH).toFloat()
                            val bmpW = (origW * scale).toInt().coerceAtLeast(60)
                            val bmpH = (origH * scale).toInt().coerceAtLeast(60)

                            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val finalBmp = if (grayscale) toGrayscale(bmp) else bmp
                            val pdPage = PDPage(PDRectangle(origW.toFloat(), origH.toFloat()))
                            outDoc.addPage(pdPage)

                            val pdImage = JPEGFactory.createFromImage(outDoc, finalBmp, safeQuality)
                            PDPageContentStream(outDoc, pdPage).use { cs ->
                                cs.drawImage(pdImage, 0f, 0f, origW.toFloat(), origH.toFloat())
                            }
                            if (finalBmp !== bmp) finalBmp.recycle()
                            bmp.recycle()
                        }
                    }
                    outDoc.save(outFile)
                }
            }
        }
    }

    private data class CompressionTier(val maxDim: Int, val quality: Int, val forceGray: Boolean)

    private fun compressToTargetBytes(
        context: Context,
        tempIn: File,
        outFile: File,
        targetBytes: Long,
        userGrayscale: Boolean
    ) {
        val tiers = listOf(
            CompressionTier(1600, 82, false),
            CompressionTier(1400, 72, false),
            CompressionTier(1200, 62, false),
            CompressionTier(1050, 52, false),
            CompressionTier(900, 42, false),
            CompressionTier(800, 34, false),
            CompressionTier(700, 26, false),
            CompressionTier(600, 20, false),
            CompressionTier(500, 16, true),
            CompressionTier(400, 12, true),
            CompressionTier(320, 10, true),
            CompressionTier(240, 8, true),
            CompressionTier(180, 6, true),
            CompressionTier(120, 5, true),
            CompressionTier(85, 4, true)
        )

        val probeFile = File(context.cacheDir, "probe_comp.pdf")
        var low = 0
        var high = tiers.lastIndex
        var foundFit = false

        try {
            while (low <= high) {
                val mid = (low + high) / 2
                val t = tiers[mid]
                renderCompressedPdfToFile(
                    tempIn = tempIn,
                    outFile = probeFile,
                    maxDim = t.maxDim,
                    jpegQuality = t.quality,
                    grayscale = userGrayscale || t.forceGray
                )
                if (probeFile.length() <= targetBytes) {
                    probeFile.copyTo(outFile, overwrite = true)
                    foundFit = true
                    high = mid - 1
                } else {
                    low = mid + 1
                }
            }

            if (!foundFit) {
                probeFile.copyTo(outFile, overwrite = true)
            }
        } finally {
            probeFile.delete()
        }
    }

    /** 2. SPLIT / EXTRACT PAGE RANGES */
    suspend fun extractPageRange(
        context: Context,
        inputUri: Uri,
        outputUri: Uri,
        rangeSpec: String
    ): Int = withContext(Dispatchers.IO) {
        val tempIn = copyUriToTemp(context, inputUri, "in_split.pdf")
        var exportedCount = 0
        PDDocument.load(tempIn, MemoryUsageSetting.setupTempFileOnly()).use { srcDoc ->
            val total = srcDoc.numberOfPages
            val indices = parsePageIndices(rangeSpec, total)
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                for (idx in indices) {
                    if (idx in 0 until total) {
                        outDoc.importPage(srcDoc.getPage(idx))
                        exportedCount++
                    }
                }
                context.contentResolver.openOutputStream(outputUri)?.use { outDoc.save(it) }
            }
        }
        tempIn.delete()
        exportedCount
    }

    fun parsePageIndices(spec: String, totalPages: Int): List<Int> {
        val clean = spec.trim().lowercase()
        if (clean == "odd") return (0 until totalPages step 2).toList()
        if (clean == "even") return (1 until totalPages step 2).toList()
        if (clean == "reverse") return (totalPages - 1 downTo 0).toList()

        val result = mutableListOf<Int>()
        for (part in clean.split(",")) {
            val token = part.trim()
            if (token.isEmpty()) continue
            if ("-" in token) {
                val bounds = token.split("-")
                val start = bounds.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
                val end = bounds.getOrNull(1)?.trim()?.toIntOrNull() ?: continue
                val range = if (start <= end) (start..end) else (start downTo end)
                for (p in range) {
                    if (p in 1..totalPages) result.add(p - 1)
                }
            } else {
                val p = token.toIntOrNull()
                if (p != null && p in 1..totalPages) result.add(p - 1)
            }
        }
        return result.ifEmpty { (0 until totalPages).toList() }
    }

    /** 3. WATERMARK STAMP */
    suspend fun addTextWatermark(
        context: Context,
        inputUri: Uri,
        outputUri: Uri,
        watermarkText: String
    ) = withContext(Dispatchers.IO) {
        val tempIn = copyUriToTemp(context, inputUri, "in_wm.pdf")
        val safeText = watermarkText.replace(Regex("[^\\x20-\\x7E]"), " ").ifBlank { "CONFIDENTIAL" }
        PDDocument.load(tempIn, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.22f }
            for (page in doc.pages) {
                val rect = page.mediaBox
                val cx = rect.width / 2f
                val cy = rect.height / 2f
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setGraphicsStateParameters(gs)
                    cs.setNonStrokingColor(180, 30, 30)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 44f)
                    val matrix = Matrix.getRotateInstance(Math.toRadians(38.0), cx - 120f, cy - 40f)
                    cs.setTextMatrix(matrix)
                    cs.showText(safeText)
                    cs.endText()
                }
            }
            context.contentResolver.openOutputStream(outputUri)?.use { doc.save(it) }
        }
        tempIn.delete()
    }

    /** 4A. SAVE SCANNED / IMPORTED FILES AS PDF WITHOUT AUTOMATIC OCR */
    suspend fun createPdfFromFilesWithoutOcr(
        context: Context,
        inputUris: List<Uri>,
        outputUri: Uri
    ): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val tempOut = File(context.cacheDir, "scan_plain_out.pdf")
        var pageCounter = 0

        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            for (uri in inputUris) {
                val mime = context.contentResolver.getType(uri) ?: ""
                val isPdf = mime.contains("pdf", ignoreCase = true) ||
                    uri.toString().lowercase().endsWith(".pdf")

                if (isPdf) {
                    val tempPdf = copyUriToTemp(context, uri, "scan_src_$pageCounter.pdf")
                    try {
                        PDDocument.load(tempPdf, MemoryUsageSetting.setupTempFileOnly()).use { srcDoc ->
                            for (i in 0 until srcDoc.numberOfPages) {
                                doc.importPage(srcDoc.getPage(i))
                                pageCounter++
                            }
                        }
                    } finally {
                        tempPdf.delete()
                    }
                } else {
                    val rawBmp = decodeSampledBitmap(context, uri, 2000) ?: continue
                    pageCounter++
                    val w = rawBmp.width.toFloat()
                    val h = rawBmp.height.toFloat()
                    val page = PDPage(PDRectangle(w, h))
                    doc.addPage(page)
                    val pdImage = JPEGFactory.createFromImage(doc, rawBmp, 0.85f)
                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImage, 0f, 0f, w, h)
                    }
                    rawBmp.recycle()
                }
            }
            doc.save(tempOut)
        }

        val finalBytes = tempOut.length()
        context.contentResolver.openOutputStream(outputUri)?.use { out ->
            tempOut.inputStream().use { it.copyTo(out) }
        }
        tempOut.delete()
        Pair(pageCounter, finalBytes)
    }

    /** 4B. ON-DEMAND OCR FOR BOTH PDFs AND IMAGES -> SEARCHABLE PDF + RAW TEXT */
    suspend fun runOcrOnFiles(
        context: Context,
        inputUris: List<Uri>,
        outputUri: Uri?
    ): Pair<String, Long> = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val fullExtractedText = StringBuilder()
        val tempOut = File(context.cacheDir, "ocr_out.pdf")
        var pageCounter = 0

        val doc = if (outputUri != null) PDDocument(MemoryUsageSetting.setupTempFileOnly()) else null
        try {
            for (uri in inputUris) {
                val mime = context.contentResolver.getType(uri) ?: ""
                val isPdf = mime.contains("pdf", ignoreCase = true) ||
                    uri.toString().lowercase().endsWith(".pdf")

                if (isPdf) {
                    val tempPdf = copyUriToTemp(context, uri, "ocr_src_$pageCounter.pdf")
                    try {
                        ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            PdfRenderer(pfd).use { renderer ->
                                for (i in 0 until renderer.pageCount) {
                                    renderer.openPage(i).use { page ->
                                        val scale = 1600f / maxOf(page.width, page.height).coerceAtLeast(1)
                                        val w = (page.width * scale).toInt().coerceAtLeast(100)
                                        val h = (page.height * scale).toInt().coerceAtLeast(100)
                                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                        bmp.eraseColor(Color.WHITE)
                                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                        pageCounter++
                                        processBitmapForOcr(bmp, pageCounter, recognizer, doc, fullExtractedText)
                                        bmp.recycle()
                                    }
                                }
                            }
                        }
                    } finally {
                        tempPdf.delete()
                    }
                } else {
                    val rawBmp = decodeSampledBitmap(context, uri, 1800) ?: continue
                    pageCounter++
                    processBitmapForOcr(rawBmp, pageCounter, recognizer, doc, fullExtractedText)
                    rawBmp.recycle()
                }
            }

            var finalBytes = 0L
            if (doc != null && outputUri != null) {
                doc.save(tempOut)
                finalBytes = tempOut.length()
                context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    tempOut.inputStream().use { it.copyTo(out) }
                }
            }
            Pair(fullExtractedText.toString().trim(), finalBytes)
        } finally {
            doc?.close()
            recognizer.close()
            tempOut.delete()
        }
    }

    private suspend fun processBitmapForOcr(
        rawBmp: Bitmap,
        pageNumber: Int,
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        doc: PDDocument?,
        fullText: StringBuilder
    ) {
        val visionText = recognizer.process(InputImage.fromBitmap(rawBmp, 0)).await()
        if (visionText.text.isNotBlank()) {
            fullText.append("--- Page $pageNumber ---\n")
            fullText.append(visionText.text).append("\n\n")
        }

        if (doc != null) {
            val w = rawBmp.width.toFloat()
            val h = rawBmp.height.toFloat()
            val page = PDPage(PDRectangle(w, h))
            doc.addPage(page)

            val pdImage = JPEGFactory.createFromImage(doc, rawBmp, 0.82f)
            PDPageContentStream(doc, page).use { cs ->
                cs.drawImage(pdImage, 0f, 0f, w, h)
                cs.setRenderingMode(RenderingMode.NEITHER)
                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        val box = line.boundingBox ?: continue
                        val fontSize = (box.height() * 0.85f).coerceAtLeast(8f)
                        val pdfY = h - box.bottom.toFloat()
                        val safe = line.text.replace(Regex("[^\\x20-\\x7E]"), " ")
                        if (safe.isNotBlank()) {
                            cs.beginText()
                            cs.setFont(PDType1Font.HELVETICA, fontSize)
                            cs.newLineAtOffset(box.left.toFloat(), pdfY)
                            cs.showText(safe)
                            cs.endText()
                        }
                    }
                }
            }
        }
    }

    /** 5. MERGE MULTIPLE PDFs & IMAGES */
    suspend fun mergeFiles(context: Context, uris: List<Uri>, outputUri: Uri): Long = withContext(Dispatchers.IO) {
        val merger = PDFMergerUtility()
        val tempFiles = mutableListOf<File>()

        uris.forEachIndexed { idx, uri ->
            val mime = context.contentResolver.getType(uri) ?: ""
            if (mime.startsWith("image/")) {
                val imgPdf = File(context.cacheDir, "merge_img_$idx.pdf")
                val bmp = decodeSampledBitmap(context, uri, 2000)
                if (bmp != null) {
                    PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { singleDoc ->
                        val page = PDPage(PDRectangle(bmp.width.toFloat(), bmp.height.toFloat()))
                        singleDoc.addPage(page)
                        val pdImg = JPEGFactory.createFromImage(singleDoc, bmp, 0.88f)
                        PDPageContentStream(singleDoc, page).use { it.drawImage(pdImg, 0f, 0f) }
                        singleDoc.save(imgPdf)
                    }
                    bmp.recycle()
                    tempFiles.add(imgPdf)
                    merger.addSource(imgPdf)
                }
            } else {
                val f = copyUriToTemp(context, uri, "merge_pdf_$idx.pdf")
                tempFiles.add(f)
                merger.addSource(f)
            }
        }

        val mergedOut = File(context.cacheDir, "merged_result.pdf")
        merger.destinationFileName = mergedOut.absolutePath
        merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())

        val finalSize = mergedOut.length()
        context.contentResolver.openOutputStream(outputUri)?.use { out ->
            mergedOut.inputStream().use { it.copyTo(out) }
        }
        tempFiles.forEach { it.delete() }
        mergedOut.delete()
        finalSize
    }

    /** 6. PAGE THUMBNAILS + HIGH-RES PREVIEW + ORGANIZE */
    suspend fun renderPageThumbnails(context: Context, inputUri: Uri): List<Bitmap> =
        withContext(Dispatchers.IO) {
            val temp = copyUriToTemp(context, inputUri, "thumb_src.pdf")
            val bitmaps = mutableListOf<Bitmap>()
            ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val w = 240
                            val h = (240f * page.height / page.width).toInt().coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmaps.add(bmp)
                        }
                    }
                }
            }
            temp.delete()
            bitmaps
        }

    suspend fun renderSingleFullPage(context: Context, inputUri: Uri, pageIndex: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            val temp = copyUriToTemp(context, inputUri, "full_page_src.pdf")
            var result: Bitmap? = null
            try {
                ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (pageIndex in 0 until renderer.pageCount) {
                            renderer.openPage(pageIndex).use { page ->
                                val scale = 1400f / maxOf(page.width, page.height).coerceAtLeast(1)
                                val w = (page.width * scale).toInt().coerceAtLeast(120)
                                val h = (page.height * scale).toInt().coerceAtLeast(120)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                result = bmp
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                temp.delete()
            }
            result
        }

    data class PageTransform(val originalIndex: Int, val rotationDegrees: Int)

    suspend fun saveOrganizedPages(
        context: Context,
        inputUri: Uri,
        outputUri: Uri,
        plan: List<PageTransform>
    ) = withContext(Dispatchers.IO) {
        val temp = copyUriToTemp(context, inputUri, "org_src.pdf")
        PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly()).use { srcDoc ->
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                for (item in plan) {
                    val page = srcDoc.getPage(item.originalIndex)
                    val imported = outDoc.importPage(page)
                    imported.rotation = (page.rotation + item.rotationDegrees) % 360
                }
                context.contentResolver.openOutputStream(outputUri)?.use { outDoc.save(it) }
            }
        }
        temp.delete()
    }

    /** 7. PASSWORD LOCK & UNLOCK */
    suspend fun protectPdf(
        context: Context,
        inputUri: Uri,
        outputUri: Uri,
        userPassword: String,
        ownerPassword: String,
        allowPrint: Boolean,
        allowCopy: Boolean
    ) = withContext(Dispatchers.IO) {
        val temp = copyUriToTemp(context, inputUri, "lock_src.pdf")
        PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val ap = AccessPermission().apply {
                setCanPrint(allowPrint)
                setCanExtractContent(allowCopy)
                setCanModify(false)
                setCanAssembleDocument(false)
            }
            val spp = StandardProtectionPolicy(ownerPassword, userPassword, ap).apply {
                encryptionKeyLength = 128
                permissions = ap
            }
            doc.protect(spp)
            context.contentResolver.openOutputStream(outputUri)?.use { doc.save(it) }
        }
        temp.delete()
    }

    suspend fun unlockPdf(
        context: Context,
        inputUri: Uri,
        outputUri: Uri,
        password: String
    ) = withContext(Dispatchers.IO) {
        val temp = copyUriToTemp(context, inputUri, "unlock_src.pdf")
        PDDocument.load(temp, password, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            context.contentResolver.openOutputStream(outputUri)?.use { doc.save(it) }
        }
        temp.delete()
    }

    /** 8. PDF INSPECTOR */
    suspend fun inspectPdf(context: Context, inputUri: Uri): String = withContext(Dispatchers.IO) {
        val temp = copyUriToTemp(context, inputUri, "inspect_src.pdf")
        val sizeKb = temp.length() / 1024
        val report = try {
            PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val p1 = if (doc.numberOfPages > 0) doc.getPage(0).mediaBox else null
                val dim = if (p1 != null) "${p1.width.toInt()} × ${p1.height.toInt()} pt" else "Unknown"
                val info = doc.documentInformation
                """
                • File Size: $sizeKb KB
                • Page Count: ${doc.numberOfPages} pages
                • Page 1 Size: $dim
                • Encrypted: ${if (doc.isEncrypted) "Yes" else "No"}
                • Title: ${info.title ?: "None"}
                • Producer: ${info.producer ?: "None"}
                """.trimIndent()
            }
        } catch (e: Exception) {
            "• File Size: $sizeKb KB\n• Status: Password-protected or unreadable (${e.message})"
        }
        temp.delete()
        report
    }

    // --- Helpers ---
    private fun copyUriToTemp(context: Context, uri: Uri, name: String): File {
        val file = File(context.cacheDir, name)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(file).use { output -> input.copyTo(output) }
        }
        return file
    }

    private fun scaleBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(src.width, src.height)
        if (maxSide <= maxDim) return src
        val ratio = maxDim.toFloat() / maxSide
        return Bitmap.createScaledBitmap(
            src,
            (src.width * ratio).toInt().coerceAtLeast(1),
            (src.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun toGrayscale(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun decodeSampledBitmap(context: Context, uri: Uri, reqMax: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var inSample = 1
        while (opts.outWidth / inSample > reqMax || opts.outHeight / inSample > reqMax) {
            inSample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = inSample }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    }
}
