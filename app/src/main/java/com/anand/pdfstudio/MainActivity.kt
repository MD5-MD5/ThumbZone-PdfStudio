package com.anand.pdfstudio

import android.app.Activity
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {

    private val sharedUrisState = mutableStateListOf<Uri>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        try {
            PdfEngine.init(this)
        } catch (_: Throwable) {
        }
        handleIncomingShareIntent(intent)

        setContent {
            val oledColors = darkColorScheme(
                primary = Color(0xFF93C5FD),
                onPrimary = Color(0xFF0A192F),
                primaryContainer = Color(0xFF1E3A8A),
                background = Color(0xFF000000),
                surface = Color(0xFF0A0C0F),
                surfaceContainer = Color(0xFF12151A),
                onBackground = Color(0xFFF4F6F8),
                onSurface = Color(0xFFF4F6F8)
            )
            val minimalistTypography = Typography(
                titleLarge = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    letterSpacing = (-0.3).sp
                ),
                titleMedium = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    letterSpacing = (-0.15).sp
                ),
                bodyMedium = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    letterSpacing = 0.sp
                ),
                labelMedium = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 0.4.sp
                ),
                labelSmall = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.sp,
                    letterSpacing = 0.2.sp
                )
            )
            MaterialTheme(colorScheme = oledColors, typography = minimalistTypography) {
                ThumbZonePdfStudioApp(sharedUris = sharedUrisState)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (uri != null) {
                    sharedUrisState.clear()
                    sharedUrisState.add(uri)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (!uris.isNullOrEmpty()) {
                    sharedUrisState.clear()
                    sharedUrisState.addAll(uris)
                }
            }
        }
    }
}

data class ToolCatalogItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color
)

data class HistoryRecord(
    val name: String,
    val detail: String,
    val uriString: String,
    val locationHint: String
)

private const val PREFS_NAME = "thumbzone_prefs"
private const val KEY_PINNED_TOOLS = "pinned_tool_ids"
private const val KEY_HISTORY_JSON = "history_records_v1"
private const val MAX_HISTORY_COUNT = 50

private fun loadPinnedIds(context: Context): List<String> {
    val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_PINNED_TOOLS, null)
    return if (saved.isNullOrBlank()) {
        listOf("compress", "split", "merge", "organize", "ocr_img", "protect")
    } else {
        saved.split(",").filter { it.isNotBlank() }
    }
}

private fun savePinnedIds(context: Context, ids: List<String>) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_PINNED_TOOLS, ids.joinToString(","))
        .apply()
}

private fun loadHistory(context: Context): List<HistoryRecord> {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_HISTORY_JSON, null) ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val obj = arr.getJSONObject(i)
            HistoryRecord(
                name = obj.optString("name", "Document.pdf"),
                detail = obj.optString("detail", ""),
                uriString = obj.optString("uri", ""),
                locationHint = obj.optString("loc", "Device Storage")
            )
        }
    } catch (_: Throwable) {
        emptyList()
    }
}

private fun saveHistory(context: Context, items: List<HistoryRecord>) {
    val arr = JSONArray()
    items.take(MAX_HISTORY_COUNT).forEach { rec ->
        arr.put(
            JSONObject().apply {
                put("name", rec.name)
                put("detail", rec.detail)
                put("uri", rec.uriString)
                put("loc", rec.locationHint)
            }
        )
    }
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_HISTORY_JSON, arr.toString())
        .apply()
}

private fun resolveDisplayName(context: Context, uri: Uri, fallback: String): String {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: fallback
    } catch (_: Throwable) {
        fallback
    }
}

private fun resolveBaseName(context: Context, uri: Uri, fallbackBase: String = "Document"): String {
    val fullName = resolveDisplayName(context, uri, fallbackBase)
    val dotIdx = fullName.lastIndexOf('.')
    val rawBase = if (dotIdx > 0) fullName.substring(0, dotIdx) else fullName
    val cleaned = rawBase.replace(Regex("[^A-Za-z0-9._\\- ]"), "_").trim()
    return cleaned.ifBlank { fallbackBase }
}

private fun buildActionFileName(baseName: String, actionTag: String): String {
    return "${baseName}_${actionTag}.pdf"
}

private fun resolveFolderHint(context: Context, uri: Uri): String {
    return try {
        if (DocumentsContract.isDocumentUri(context, uri)) {
            val docId = DocumentsContract.getDocumentId(uri)
            val clean = docId.replace("primary:", "Internal Storage/")
            val lastSlash = clean.lastIndexOf('/')
            if (lastSlash > 0) clean.substring(0, lastSlash) else clean
        } else {
            "Downloads / Files"
        }
    } catch (_: Throwable) {
        "Downloads / Files"
    }
}

private fun openPdfFile(context: Context, uri: Uri) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open PDF"))
    } catch (_: Throwable) {
        Toast.makeText(context, "Could not open file directly. Try Locate.", Toast.LENGTH_SHORT).show()
    }
}

private fun openContainingFolder(context: Context, uri: Uri, locationHint: String) {
    Toast.makeText(context, "Folder: $locationHint", Toast.LENGTH_LONG).show()
    try {
        if (DocumentsContract.isDocumentUri(context, uri) &&
            uri.authority == "com.android.externalstorage.documents"
        ) {
            val docId = DocumentsContract.getDocumentId(uri)
            val lastSlash = docId.lastIndexOf('/')
            if (lastSlash > 0) {
                val parentDocId = docId.substring(0, lastSlash)
                val parentUri = DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    parentDocId
                )
                val folderIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(parentUri, DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(folderIntent)
                return
            }
        }
    } catch (_: Throwable) {
    }
    try {
        context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
    } catch (_: Throwable) {
    }
}

private fun sharePdfFile(context: Context, uri: Uri) {
    try {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share PDF"))
    } catch (_: Throwable) {
        Toast.makeText(context, "Unable to share this file", Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ThumbZonePdfStudioApp(sharedUris: MutableList<Uri>) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val allTools = remember {
        listOf(
            ToolCatalogItem("compress", "Compress", "Compact & target KB", Icons.Rounded.Compress, Color(0xFF93C5FD)),
            ToolCatalogItem("split", "Split / Extract", "Ranges & parity", Icons.Rounded.CallSplit, Color(0xFFFDE68A)),
            ToolCatalogItem("merge", "Merge", "PDFs & images", Icons.Rounded.MergeType, Color(0xFF86EFAC)),
            ToolCatalogItem("organize", "Pages", "Bulk & drag reorder", Icons.Rounded.GridView, Color(0xFFFDBA74)),
            ToolCatalogItem("ocr_img", "OCR Scan", "On-demand OCR", Icons.Rounded.DocumentScanner, Color(0xFFD8B4FE)),
            ToolCatalogItem("protect", "Lock PDF", "128-bit password", Icons.Rounded.Lock, Color(0xFFFCA5A5)),
            ToolCatalogItem("watermark", "Watermark", "Diagonal label", Icons.Rounded.BrandingWatermark, Color(0xFF67E8F9)),
            ToolCatalogItem("unlock", "Unlock", "Remove password", Icons.Rounded.LockOpen, Color(0xFFA7F3D0)),
            ToolCatalogItem("inspect", "Inspector", "Metadata & pages", Icons.Rounded.Info, Color(0xFFBAE6FD)),
            ToolCatalogItem("scan", "Camera", "Scan first, OCR later", Icons.Rounded.CameraAlt, Color(0xFF99F6E4))
        )
    }
    val toolMap = remember(allTools) { allTools.associateBy { it.id } }

    var pinnedIds by remember { mutableStateOf(loadPinnedIds(context)) }
    var historyList by remember { mutableStateOf(loadHistory(context)) }
    var showAllToolsDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var isBusy by remember { mutableStateOf(false) }
    var lastCompletedRecord by remember { mutableStateOf<HistoryRecord?>(null) }

    var activeDialog by remember { mutableStateOf<String?>(null) }
    var pickedSingleUri by remember { mutableStateOf<Uri?>(null) }
    var pickedSingleBaseName by remember { mutableStateOf("Document") }
    var activeScanUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var activeScanBaseName by remember { mutableStateOf("Scanned_Doc") }

    // Compression controls
    var compressMode by remember { mutableStateOf("balanced") }
    var compressQuality by remember { mutableFloatStateOf(65f) }
    var compressMaxDim by remember { mutableFloatStateOf(1400f) }
    var compressGrayscale by remember { mutableStateOf(false) }
    var targetSizeKbInput by remember { mutableStateOf("500") }

    var splitRangeInput by remember { mutableStateOf("1-3") }
    var watermarkInput by remember { mutableStateOf("CONFIDENTIAL") }
    var extractedOcrText by remember { mutableStateOf("") }
    var inspectorReport by remember { mutableStateOf("") }

    var userPwd by remember { mutableStateOf("") }
    var ownerPwd by remember { mutableStateOf("") }
    var unlockPwd by remember { mutableStateOf("") }
    var allowPrint by remember { mutableStateOf(true) }
    var allowCopy by remember { mutableStateOf(false) }

    // Pages organizer + bulk selection + full preview state
    var pageThumbs by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var pagePlan by remember { mutableStateOf<List<PdfEngine.PageTransform>>(emptyList()) }
    var selectedOriginalIndices by remember { mutableStateOf(setOf<Int>()) }
    var previewOriginalIndex by remember { mutableStateOf<Int?>(null) }
    var fullPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoadingPreview by remember { mutableStateOf(false) }

    // Single-slot move & bulk move/reorder dialogs
    var movePageIndexTarget by remember { mutableStateOf<Int?>(null) }
    var movePagePosInput by remember { mutableStateOf("") }
    var showBulkMoveDialog by remember { mutableStateOf(false) }
    var bulkMovePosInput by remember { mutableStateOf("1") }
    var showBatchOrderDialog by remember { mutableStateOf(false) }
    var batchOrderInput by remember { mutableStateOf("") }

    var pendingSaveAction by remember { mutableStateOf<((Uri) -> Unit)?>(null) }

    fun recordOutput(outUri: Uri, fallbackName: String, detail: String) {
        try {
            context.contentResolver.takePersistableUriPermission(
                outUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Throwable) {
        }
        val rec = HistoryRecord(
            name = resolveDisplayName(context, outUri, fallbackName),
            detail = detail,
            uriString = outUri.toString(),
            locationHint = resolveFolderHint(context, outUri)
        )
        val updated = (listOf(rec) + historyList).take(MAX_HISTORY_COUNT)
        historyList = updated
        saveHistory(context, updated)
        lastCompletedRecord = rec
    }

    val saveFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { outUri ->
        if (outUri != null) pendingSaveAction?.invoke(outUri)
    }

    val pickForCompress = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pickedSingleUri = uri
            pickedSingleBaseName = resolveBaseName(context, uri, "Document")
            activeDialog = "compress"
        }
    }
    val pickForSplit = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pickedSingleUri = uri
            pickedSingleBaseName = resolveBaseName(context, uri, "Document")
            activeDialog = "split"
        }
    }
    val pickForWatermark = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pickedSingleUri = uri
            pickedSingleBaseName = resolveBaseName(context, uri, "Document")
            activeDialog = "watermark"
        }
    }
    val pickForLock = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pickedSingleUri = uri
            pickedSingleBaseName = resolveBaseName(context, uri, "Document")
            userPwd = ""
            ownerPwd = ""
            activeDialog = "protect"
        }
    }
    val pickForUnlock = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pickedSingleUri = uri
            pickedSingleBaseName = resolveBaseName(context, uri, "Document")
            unlockPwd = ""
            activeDialog = "unlock"
        }
    }
    val pickForInspect = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                isBusy = true
                inspectorReport = PdfEngine.inspectPdf(context, uri)
                isBusy = false
                activeDialog = "inspect"
            }
        }
    }
    val pickForOrganize = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pickedSingleUri = uri
            pickedSingleBaseName = resolveBaseName(context, uri, "Document")
            selectedOriginalIndices = emptySet()
            scope.launch {
                isBusy = true
                val thumbs = PdfEngine.renderPageThumbnails(context, uri)
                pageThumbs = thumbs
                pagePlan = thumbs.indices.map { PdfEngine.PageTransform(it, 0) }
                isBusy = false
                selectedTab = 2
            }
        }
    }
    val pickFilesForMerge = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val base = resolveBaseName(context, uris.first(), "Merged")
            val outName = buildActionFileName(base, "Merged")
            pendingSaveAction = { outUri ->
                scope.launch {
                    isBusy = true
                    val sz = PdfEngine.mergeFiles(context, uris, outUri) / 1024
                    recordOutput(outUri, outName, "Merged ${uris.size} files · ${sz} KB")
                    isBusy = false
                }
            }
            saveFileLauncher.launch(outName)
        }
    }
    // Scans / imports first WITHOUT automatic OCR; offers explicit Run OCR button afterward
    val pickFilesForScanOrOcr = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val base = resolveBaseName(context, uris.first(), "Scanned_Doc")
            val outName = buildActionFileName(base, "Scanned")
            activeScanUris = uris
            activeScanBaseName = base
            pendingSaveAction = { outUri ->
                scope.launch {
                    isBusy = true
                    val (pages, bytes) = PdfEngine.createPdfFromFilesWithoutOcr(context, uris, outUri)
                    recordOutput(outUri, outName, "$pages pages · ${bytes / 1024} KB (No OCR)")
                    isBusy = false
                    activeDialog = "scan_ready_prompt_ocr"
                }
            }
            saveFileLauncher.launch(outName)
        }
    }

    val scannerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pageUris = scanResult?.pages?.map { it.imageUri } ?: emptyList()
            if (pageUris.isNotEmpty()) {
                val base = "Camera_Scan"
                val outName = buildActionFileName(base, "Scanned")
                activeScanUris = pageUris
                activeScanBaseName = base
                pendingSaveAction = { outUri ->
                    scope.launch {
                        isBusy = true
                        val (pages, bytes) = PdfEngine.createPdfFromFilesWithoutOcr(context, pageUris, outUri)
                        recordOutput(outUri, outName, "$pages pages · ${bytes / 1024} KB (No OCR)")
                        isBusy = false
                        activeDialog = "scan_ready_prompt_ocr"
                    }
                }
                saveFileLauncher.launch(outName)
            }
        }
    }

    fun launchCameraScanner() {
        val activity = context as? Activity ?: return
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(30)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options)
            .getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener {
                Toast.makeText(context, "Scanner unavailable: ${it.message}", Toast.LENGTH_SHORT).show()
            }
    }

    fun triggerOcrOnDemand(uris: List<Uri>, baseName: String) {
        if (uris.isEmpty()) return
        val outName = buildActionFileName(baseName, "OCR")
        pendingSaveAction = { outUri ->
            scope.launch {
                isBusy = true
                val (text, bytes) = PdfEngine.runOcrOnFiles(context, uris, outUri)
                recordOutput(outUri, outName, "${bytes / 1024} KB · Searchable OCR")
                isBusy = false
                if (text.isNotBlank()) {
                    extractedOcrText = text
                    activeDialog = "ocr_text"
                } else {
                    Toast.makeText(context, "Searchable OCR PDF saved", Toast.LENGTH_SHORT).show()
                }
            }
        }
        saveFileLauncher.launch(outName)
    }

    fun triggerTool(id: String, preselectedUris: List<Uri>? = null) {
        showAllToolsDialog = false
        val firstUri = preselectedUris?.firstOrNull()
        when (id) {
            "compress" -> if (firstUri != null) {
                pickedSingleUri = firstUri
                pickedSingleBaseName = resolveBaseName(context, firstUri, "Document")
                activeDialog = "compress"
            } else pickForCompress.launch(arrayOf("application/pdf"))

            "split" -> if (firstUri != null) {
                pickedSingleUri = firstUri
                pickedSingleBaseName = resolveBaseName(context, firstUri, "Document")
                activeDialog = "split"
            } else pickForSplit.launch(arrayOf("application/pdf"))

            "watermark" -> if (firstUri != null) {
                pickedSingleUri = firstUri
                pickedSingleBaseName = resolveBaseName(context, firstUri, "Document")
                activeDialog = "watermark"
            } else pickForWatermark.launch(arrayOf("application/pdf"))

            "protect" -> if (firstUri != null) {
                pickedSingleUri = firstUri
                pickedSingleBaseName = resolveBaseName(context, firstUri, "Document")
                userPwd = ""; ownerPwd = ""; activeDialog = "protect"
            } else pickForLock.launch(arrayOf("application/pdf"))

            "unlock" -> if (firstUri != null) {
                pickedSingleUri = firstUri
                pickedSingleBaseName = resolveBaseName(context, firstUri, "Document")
                unlockPwd = ""; activeDialog = "unlock"
            } else pickForUnlock.launch(arrayOf("application/pdf"))

            "inspect" -> if (firstUri != null) {
                scope.launch {
                    isBusy = true
                    inspectorReport = PdfEngine.inspectPdf(context, firstUri)
                    isBusy = false
                    activeDialog = "inspect"
                }
            } else pickForInspect.launch(arrayOf("application/pdf"))

            "organize" -> if (firstUri != null) {
                pickedSingleUri = firstUri
                pickedSingleBaseName = resolveBaseName(context, firstUri, "Document")
                selectedOriginalIndices = emptySet()
                scope.launch {
                    isBusy = true
                    val thumbs = PdfEngine.renderPageThumbnails(context, firstUri)
                    pageThumbs = thumbs
                    pagePlan = thumbs.indices.map { PdfEngine.PageTransform(it, 0) }
                    isBusy = false
                    selectedTab = 2
                }
            } else pickForOrganize.launch(arrayOf("application/pdf"))

            "merge" -> if (!preselectedUris.isNullOrEmpty()) {
                val base = resolveBaseName(context, preselectedUris.first(), "Merged")
                val outName = buildActionFileName(base, "Merged")
                pendingSaveAction = { outUri ->
                    scope.launch {
                        isBusy = true
                        val sz = PdfEngine.mergeFiles(context, preselectedUris, outUri) / 1024
                        recordOutput(outUri, outName, "Merged ${preselectedUris.size} files · ${sz} KB")
                        isBusy = false
                    }
                }
                saveFileLauncher.launch(outName)
            } else pickFilesForMerge.launch(arrayOf("application/pdf", "image/*"))

            "ocr_img" -> if (!preselectedUris.isNullOrEmpty()) {
                val base = resolveBaseName(context, preselectedUris.first(), "Document")
                triggerOcrOnDemand(preselectedUris, base)
            } else pickFilesForScanOrOcr.launch(arrayOf("application/pdf", "image/*"))

            "scan" -> launchCameraScanner()
        }
    }

    LaunchedEffect(sharedUris.size) {
        if (sharedUris.isNotEmpty()) activeDialog = "incoming_share"
    }

    val pinnedTools = remember(pinnedIds, toolMap) {
        pinnedIds.mapNotNull { toolMap[it] }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("PDF Studio", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Offline · Ad-Free",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF8E96A4)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showHistoryDialog = true }) {
                        Icon(Icons.Rounded.History, contentDescription = "History")
                    }
                    TextButton(onClick = { showAllToolsDialog = true }) {
                        Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("All", style = MaterialTheme.typography.labelMedium)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF0A0C0F)) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Dashboard, contentDescription = "Tools") },
                    label = { Text("Thumb-Zone", style = MaterialTheme.typography.labelSmall) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { launchCameraScanner() },
                    icon = { Icon(Icons.Rounded.DocumentScanner, contentDescription = "Scan") },
                    label = { Text("Scan", style = MaterialTheme.typography.labelSmall) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.AutoAwesomeMotion, contentDescription = "Pages") },
                    label = { Text("Pages", style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }

            when (selectedTab) {
                0 -> {
                    val thumbGridState = rememberLazyGridState()
                    val latestPinnedIds by rememberUpdatedState(pinnedIds)
                    var draggedPinKey by remember { mutableStateOf<Any?>(null) }
                    var pinDragDelta by remember { mutableStateOf(Offset.Zero) }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        lastCompletedRecord?.let { done ->
                            val doneUri = remember(done.uriString) { Uri.parse(done.uriString) }
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF14213D)),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF86EFAC), modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(done.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${done.detail} · ${done.locationHint}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB6C2D9), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        IconButton(modifier = Modifier.size(24.dp), onClick = { lastCompletedRecord = null }) {
                                            Icon(Icons.Rounded.Close, "Dismiss", tint = Color(0xFF8E96A4), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(
                                            onClick = { openPdfFile(context, doneUri) },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Open", style = MaterialTheme.typography.labelMedium)
                                        }
                                        FilledTonalButton(
                                            onClick = { openContainingFolder(context, doneUri, done.locationHint) },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Locate", style = MaterialTheme.typography.labelMedium)
                                        }
                                        FilledTonalButton(
                                            onClick = { sharePdfFile(context, doneUri) },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Share", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "HOLD & DRAG CARDS TO REORDER",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF8E96A4)
                            )
                            TextButton(onClick = { showAllToolsDialog = true }) {
                                Text("Manage Pins", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        LazyVerticalGrid(
                            state = thumbGridState,
                            columns = GridCells.Fixed(2),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .padding(bottom = 14.dp)
                                .pointerInput(Unit) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { startOffset ->
                                            val hit = thumbGridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                                startOffset.x >= item.offset.x &&
                                                    startOffset.x <= item.offset.x + item.size.width &&
                                                    startOffset.y >= item.offset.y &&
                                                    startOffset.y <= item.offset.y + item.size.height
                                            }
                                            if (hit != null) {
                                                draggedPinKey = hit.key
                                                pinDragDelta = Offset.Zero
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        },
                                        onDragEnd = {
                                            if (draggedPinKey != null) {
                                                savePinnedIds(context, latestPinnedIds)
                                            }
                                            draggedPinKey = null
                                            pinDragDelta = Offset.Zero
                                        },
                                        onDragCancel = {
                                            draggedPinKey = null
                                            pinDragDelta = Offset.Zero
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val activeKey = draggedPinKey ?: return@detectDragGesturesAfterLongPress
                                            pinDragDelta += dragAmount

                                            val currentItem = thumbGridState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.key == activeKey }
                                                ?: return@detectDragGesturesAfterLongPress

                                            val centerX = currentItem.offset.x + pinDragDelta.x + currentItem.size.width / 2f
                                            val centerY = currentItem.offset.y + pinDragDelta.y + currentItem.size.height / 2f

                                            val targetItem = thumbGridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                                item.key != activeKey &&
                                                    centerX >= item.offset.x && centerX <= item.offset.x + item.size.width &&
                                                    centerY >= item.offset.y && centerY <= item.offset.y + item.size.height
                                            }

                                            if (targetItem != null) {
                                                val fromIdx = currentItem.index
                                                val toIdx = targetItem.index
                                                val updated = latestPinnedIds.toMutableList()
                                                if (fromIdx in updated.indices && toIdx in updated.indices) {
                                                    val moved = updated.removeAt(fromIdx)
                                                    updated.add(toIdx, moved)
                                                    pinDragDelta = Offset(
                                                        x = pinDragDelta.x - (targetItem.offset.x - currentItem.offset.x),
                                                        y = pinDragDelta.y - (targetItem.offset.y - currentItem.offset.y)
                                                    )
                                                    pinnedIds = updated
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            }
                                        }
                                    )
                                }
                        ) {
                            itemsIndexed(pinnedTools, key = { _, item -> item.id }) { _, tool ->
                                val isDragging = draggedPinKey == tool.id
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    border = if (isDragging) BorderStroke(1.5.dp, Color(0xFF93C5FD)) else null,
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isDragging) Color(0xFF1A202C) else Color(0xFF12151A)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(98.dp)
                                        .then(if (isDragging) Modifier else Modifier.animateItem())
                                        .zIndex(if (isDragging) 10f else 0f)
                                        .graphicsLayer {
                                            if (isDragging) {
                                                translationX = pinDragDelta.x
                                                translationY = pinDragDelta.y
                                                scaleX = 1.04f
                                                scaleY = 1.04f
                                            }
                                        }
                                        .clickable(enabled = draggedPinKey == null) { triggerTool(tool.id) }
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(12.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(tool.accent.copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(tool.icon, null, tint = tool.accent, modifier = Modifier.size(17.dp))
                                        }
                                        Column {
                                            Text(tool.title, style = MaterialTheme.typography.titleMedium)
                                            Text(tool.subtitle, style = MaterialTheme.typography.labelSmall, color = Color(0xFF8E96A4))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    val pageGridState = rememberLazyGridState()
                    val latestPagePlan by rememberUpdatedState(pagePlan)
                    var draggedPageKey by remember { mutableStateOf<Any?>(null) }
                    var pageDragDelta by remember { mutableStateOf(Offset.Zero) }

                    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(onClick = { pickForOrganize.launch(arrayOf("application/pdf")) }) {
                                Text("Load PDF", style = MaterialTheme.typography.labelMedium)
                            }
                            if (pagePlan.isNotEmpty() && pickedSingleUri != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        onClick = {
                                            selectedOriginalIndices = if (selectedOriginalIndices.size == pagePlan.size) {
                                                emptySet()
                                            } else {
                                                pagePlan.map { it.originalIndex }.toSet()
                                            }
                                        }
                                    ) {
                                        Text(
                                            if (selectedOriginalIndices.size == pagePlan.size) "None" else "All (${pagePlan.size})",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                    OutlinedButton(
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        onClick = {
                                            batchOrderInput = pagePlan.indices.joinToString(", ") { "${it + 1}" }
                                            showBatchOrderDialog = true
                                        }
                                    ) {
                                        Text("Order", style = MaterialTheme.typography.labelMedium)
                                    }
                                    Button(
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        onClick = {
                                            val src = pickedSingleUri!!
                                            val outName = buildActionFileName(pickedSingleBaseName, "Organized")
                                            pendingSaveAction = { outUri ->
                                                scope.launch {
                                                    isBusy = true
                                                    PdfEngine.saveOrganizedPages(context, src, outUri, pagePlan)
                                                    recordOutput(outUri, outName, "${pagePlan.size} pages organized")
                                                    isBusy = false
                                                    selectedTab = 0
                                                }
                                            }
                                            saveFileLauncher.launch(outName)
                                        }
                                    ) {
                                        Text("Save (${pagePlan.size}p)", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }

                        // Bulk actions toolbar when pages are checked
                        if (selectedOriginalIndices.isNotEmpty() && pickedSingleUri != null) {
                            Spacer(Modifier.height(8.dp))
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF172554)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(
                                        "${selectedOriginalIndices.size} selected",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color(0xFF93C5FD)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilledTonalButton(
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(30.dp),
                                            onClick = {
                                                pagePlan = pagePlan.map { item ->
                                                    if (item.originalIndex in selectedOriginalIndices) {
                                                        item.copy(rotationDegrees = (item.rotationDegrees + 90) % 360)
                                                    } else item
                                                }
                                            }
                                        ) { Text("Rotate", style = MaterialTheme.typography.labelSmall) }

                                        FilledTonalButton(
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(30.dp),
                                            onClick = {
                                                bulkMovePosInput = "1"
                                                showBulkMoveDialog = true
                                            }
                                        ) { Text("Move", style = MaterialTheme.typography.labelSmall) }

                                        FilledTonalButton(
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(30.dp),
                                            onClick = {
                                                val src = pickedSingleUri!!
                                                val extractedPlan = pagePlan.filter { it.originalIndex in selectedOriginalIndices }
                                                val outName = buildActionFileName(pickedSingleBaseName, "Extracted")
                                                pendingSaveAction = { outUri ->
                                                    scope.launch {
                                                        isBusy = true
                                                        PdfEngine.saveOrganizedPages(context, src, outUri, extractedPlan)
                                                        recordOutput(outUri, outName, "Extracted ${extractedPlan.size} pages")
                                                        isBusy = false
                                                        selectedTab = 0
                                                    }
                                                }
                                                saveFileLauncher.launch(outName)
                                            }
                                        ) { Text("Extract", style = MaterialTheme.typography.labelSmall) }

                                        FilledTonalButton(
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(30.dp),
                                            onClick = {
                                                val removed = selectedOriginalIndices
                                                pagePlan = pagePlan.filterNot { it.originalIndex in removed }
                                                selectedOriginalIndices = emptySet()
                                            }
                                        ) { Text("Delete", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFCA5A5)) }
                                    }
                                }
                            }
                        }

                        if (pagePlan.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Hold & drag to move · Long-press preview for full view · Tap # to set slot",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF8E96A4)
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        if (pagePlan.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    "Load a PDF to select, preview, drag, or order pages",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFF8E96A4)
                                )
                            }
                        } else {
                            LazyVerticalGrid(
                                state = pageGridState,
                                columns = GridCells.Fixed(2),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { startOffset ->
                                                val hit = pageGridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                                    startOffset.x >= item.offset.x &&
                                                        startOffset.x <= item.offset.x + item.size.width &&
                                                        startOffset.y >= item.offset.y &&
                                                        startOffset.y <= item.offset.y + item.size.height
                                                }
                                                if (hit != null) {
                                                    draggedPageKey = hit.key
                                                    pageDragDelta = Offset.Zero
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                }
                                            },
                                            onDragEnd = {
                                                draggedPageKey = null
                                                pageDragDelta = Offset.Zero
                                            },
                                            onDragCancel = {
                                                draggedPageKey = null
                                                pageDragDelta = Offset.Zero
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val activeKey = draggedPageKey ?: return@detectDragGesturesAfterLongPress
                                                pageDragDelta += dragAmount

                                                val currentItem = pageGridState.layoutInfo.visibleItemsInfo
                                                    .firstOrNull { it.key == activeKey }
                                                    ?: return@detectDragGesturesAfterLongPress

                                                val centerX = currentItem.offset.x + pageDragDelta.x + currentItem.size.width / 2f
                                                val centerY = currentItem.offset.y + pageDragDelta.y + currentItem.size.height / 2f

                                                val targetItem = pageGridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                                    item.key != activeKey &&
                                                        centerX >= item.offset.x && centerX <= item.offset.x + item.size.width &&
                                                        centerY >= item.offset.y && centerY <= item.offset.y + item.size.height
                                                }

                                                if (targetItem != null) {
                                                    val fromIdx = currentItem.index
                                                    val toIdx = targetItem.index
                                                    val updated = latestPagePlan.toMutableList()
                                                    if (fromIdx in updated.indices && toIdx in updated.indices) {
                                                        val moved = updated.removeAt(fromIdx)
                                                        updated.add(toIdx, moved)
                                                        pageDragDelta = Offset(
                                                            x = pageDragDelta.x - (targetItem.offset.x - currentItem.offset.x),
                                                            y = pageDragDelta.y - (targetItem.offset.y - currentItem.offset.y)
                                                        )
                                                        pagePlan = updated
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                }
                                            }
                                        )
                                    }
                            ) {
                                itemsIndexed(pagePlan, key = { _, item -> item.originalIndex }) { idx, item ->
                                    val bmp = pageThumbs.getOrNull(item.originalIndex)
                                    val isDragging = draggedPageKey == item.originalIndex
                                    val isChecked = item.originalIndex in selectedOriginalIndices

                                    Card(
                                        border = BorderStroke(
                                            width = if (isDragging || isChecked) 1.5.dp else 0.dp,
                                            color = if (isDragging) Color(0xFF93C5FD) else if (isChecked) Color(0xFF60A5FA) else Color.Transparent
                                        ),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF12151A)),
                                        modifier = Modifier
                                            .then(if (isDragging) Modifier else Modifier.animateItem())
                                            .zIndex(if (isDragging) 10f else 0f)
                                            .graphicsLayer {
                                                if (isDragging) {
                                                    translationX = pageDragDelta.x
                                                    translationY = pageDragDelta.y
                                                    scaleX = 1.04f
                                                    scaleY = 1.04f
                                                }
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = isChecked,
                                                    onCheckedChange = { checked ->
                                                        selectedOriginalIndices = if (checked) {
                                                            selectedOriginalIndices + item.originalIndex
                                                        } else {
                                                            selectedOriginalIndices - item.originalIndex
                                                        }
                                                    },
                                                    modifier = Modifier.size(28.dp)
                                                )

                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = Color(0xFF1E3A8A),
                                                    modifier = Modifier.clickable {
                                                        movePageIndexTarget = idx
                                                        movePagePosInput = "${idx + 1}"
                                                    }
                                                ) {
                                                    Text(
                                                        "#${idx + 1}",
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = Color.White
                                                    )
                                                }

                                                Text(
                                                    "P${item.originalIndex + 1}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color(0xFF8E96A4)
                                                )
                                            }

                                            Spacer(Modifier.height(6.dp))

                                            if (bmp != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .height(132.dp)
                                                        .fillMaxWidth()
                                                        .combinedClickable(
                                                            onClick = {
                                                                selectedOriginalIndices = if (isChecked) {
                                                                    selectedOriginalIndices - item.originalIndex
                                                                } else {
                                                                    selectedOriginalIndices + item.originalIndex
                                                                }
                                                            },
                                                            onLongClick = {
                                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                previewOriginalIndex = item.originalIndex
                                                                fullPreviewBitmap = null
                                                                isLoadingPreview = true
                                                                val srcUri = pickedSingleUri
                                                                if (srcUri != null) {
                                                                    scope.launch {
                                                                        fullPreviewBitmap = PdfEngine.renderSingleFullPage(
                                                                            context,
                                                                            srcUri,
                                                                            item.originalIndex
                                                                        )
                                                                        isLoadingPreview = false
                                                                    }
                                                                }
                                                            }
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Image(
                                                        bitmap = bmp.asImageBitmap(),
                                                        contentDescription = null,
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .rotate(item.rotationDegrees.toFloat())
                                                    )
                                                }
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.SpaceEvenly,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                IconButton(onClick = {
                                                    pagePlan = pagePlan.toMutableList().apply {
                                                        this[idx] = item.copy(rotationDegrees = (item.rotationDegrees + 90) % 360)
                                                    }
                                                }) { Icon(Icons.Rounded.RotateRight, "Rotate") }

                                                IconButton(onClick = {
                                                    selectedOriginalIndices = selectedOriginalIndices - item.originalIndex
                                                    pagePlan = pagePlan.toMutableList().apply { removeAt(idx) }
                                                }) { Icon(Icons.Rounded.DeleteOutline, "Delete", tint = Color(0xFFFCA5A5)) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Full-page preview modal on tap-and-hold in Pages tab
    if (previewOriginalIndex != null) {
        val pIdx = previewOriginalIndex!!
        val fallbackBmp = pageThumbs.getOrNull(pIdx)
        val displayBmp = fullPreviewBitmap ?: fallbackBmp
        val rotDeg = pagePlan.firstOrNull { it.originalIndex == pIdx }?.rotationDegrees ?: 0

        AlertDialog(
            onDismissRequest = {
                previewOriginalIndex = null
                fullPreviewBitmap = null
            },
            title = { Text("Page ${pIdx + 1} Preview", style = MaterialTheme.typography.titleLarge) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 260.dp, max = 460.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (displayBmp != null) {
                        Image(
                            bitmap = displayBmp.asImageBitmap(),
                            contentDescription = "Full Page Preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .rotate(rotDeg.toFloat())
                        )
                    }
                    if (isLoadingPreview) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.TopEnd).size(24.dp))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    previewOriginalIndex = null
                    fullPreviewBitmap = null
                }) { Text("Close") }
            }
        )
    }

    // Move single page by typing its new slot number
    if (movePageIndexTarget != null) {
        val currentIdx = movePageIndexTarget!!
        AlertDialog(
            onDismissRequest = { movePageIndexTarget = null },
            title = { Text("Move Page #${currentIdx + 1}", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = movePagePosInput,
                    onValueChange = { movePagePosInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text("New position (1 to ${pagePlan.size})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val targetPos = (movePagePosInput.toIntOrNull() ?: (currentIdx + 1))
                        .coerceIn(1, pagePlan.size) - 1
                    if (currentIdx in pagePlan.indices && targetPos != currentIdx) {
                        val updated = pagePlan.toMutableList()
                        val moved = updated.removeAt(currentIdx)
                        updated.add(targetPos, moved)
                        pagePlan = updated
                    }
                    movePageIndexTarget = null
                }) { Text("Move") }
            },
            dismissButton = { TextButton(onClick = { movePageIndexTarget = null }) { Text("Cancel") } }
        )
    }

    // Bulk move checked pages together to a chosen position
    if (showBulkMoveDialog) {
        AlertDialog(
            onDismissRequest = { showBulkMoveDialog = false },
            title = { Text("Move ${selectedOriginalIndices.size} Selected Pages", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = bulkMovePosInput,
                    onValueChange = { bulkMovePosInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Insert at position (1 to ${pagePlan.size})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val movingItems = pagePlan.filter { it.originalIndex in selectedOriginalIndices }
                    val remainingItems = pagePlan.filterNot { it.originalIndex in selectedOriginalIndices }
                    val insertPos = ((bulkMovePosInput.toIntOrNull() ?: 1) - 1).coerceIn(0, remainingItems.size)
                    val combined = remainingItems.toMutableList().apply {
                        addAll(insertPos, movingItems)
                    }
                    pagePlan = combined
                    showBulkMoveDialog = false
                }) { Text("Move") }
            },
            dismissButton = { TextButton(onClick = { showBulkMoveDialog = false }) { Text("Cancel") } }
        )
    }

    // Type full page sequence directly (e.g. 3, 1, 2, 4)
    if (showBatchOrderDialog) {
        AlertDialog(
            onDismissRequest = { showBatchOrderDialog = false },
            title = { Text("Set Page Order", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(
                        "Type current page numbers in order (e.g., 3, 1, 2, 4)",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF8E96A4)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = batchOrderInput,
                        onValueChange = { batchOrderInput = it },
                        label = { Text("Order") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val requested = batchOrderInput.split(",")
                        .mapNotNull { it.trim().toIntOrNull() }
                        .map { it - 1 }
                        .filter { it in pagePlan.indices }
                        .distinct()
                    if (requested.isNotEmpty()) {
                        val remaining = pagePlan.indices.filter { it !in requested }
                        pagePlan = (requested + remaining).map { pagePlan[it] }
                    }
                    showBatchOrderDialog = false
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { showBatchOrderDialog = false }) { Text("Cancel") } }
        )
    }

    // Prompt for optional on-demand OCR after saving a scan/image PDF
    if (activeDialog == "scan_ready_prompt_ocr") {
        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Scan Saved", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Saved without OCR. Run OCR now to extract text and create a searchable PDF?",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    val urisCopy = activeScanUris
                    val baseCopy = activeScanBaseName
                    activeDialog = null
                    triggerOcrOnDemand(urisCopy, baseCopy)
                }) { Text("Run OCR") }
            },
            dismissButton = {
                TextButton(onClick = { activeDialog = null }) { Text("Keep As-Is") }
            }
        )
    }

    // Top-bar History Dialog (Up to 50 files)
    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("History (${historyList.size}/50)", style = MaterialTheme.typography.titleLarge)
                    if (historyList.isNotEmpty()) {
                        TextButton(onClick = {
                            historyList = emptyList()
                            saveHistory(context, emptyList())
                        }) { Text("Clear", color = Color(0xFFFCA5A5)) }
                    }
                }
            },
            text = {
                if (historyList.isEmpty()) {
                    Text("No recent PDFs yet.", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF8E96A4))
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(historyList.size) { idx ->
                            val item = historyList[idx]
                            val uri = Uri.parse(item.uriString)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF12151A)),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.detail} · ${item.locationHint}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8E96A4), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            onClick = { openPdfFile(context, uri) }
                                        ) {
                                            Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Open", style = MaterialTheme.typography.labelMedium)
                                        }
                                        TextButton(
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            onClick = { openContainingFolder(context, uri, item.locationHint) }
                                        ) {
                                            Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Locate", style = MaterialTheme.typography.labelMedium)
                                        }
                                        TextButton(
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            onClick = { sharePdfFile(context, uri) }
                                        ) {
                                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Share", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false }) { Text("Close") }
            }
        )
    }

    if (showAllToolsDialog) {
        AlertDialog(
            onDismissRequest = { showAllToolsDialog = false },
            title = { Text("All Tools", style = MaterialTheme.typography.titleLarge) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    items(allTools.size) { idx ->
                        val tool = allTools[idx]
                        val isPinned = tool.id in pinnedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { triggerTool(tool.id) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(tool.icon, null, tint = tool.accent, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tool.title, style = MaterialTheme.typography.titleMedium)
                                Text(tool.subtitle, style = MaterialTheme.typography.labelSmall, color = Color(0xFF8E96A4))
                            }
                            IconButton(onClick = {
                                val updated = if (isPinned) {
                                    if (pinnedIds.size > 1) pinnedIds - tool.id else pinnedIds
                                } else {
                                    if (pinnedIds.size < 6) pinnedIds + tool.id else {
                                        Toast.makeText(context, "Max 6 pins allowed", Toast.LENGTH_SHORT).show()
                                        pinnedIds
                                    }
                                }
                                pinnedIds = updated
                                savePinnedIds(context, updated)
                            }) {
                                Icon(
                                    if (isPinned) Icons.Rounded.PushPin else Icons.Rounded.AddCircleOutline,
                                    contentDescription = "Pin toggle",
                                    tint = if (isPinned) Color(0xFF93C5FD) else Color(0xFF8E96A4)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAllToolsDialog = false }) { Text("Done") }
            }
        )
    }

    if (activeDialog == "compress" && pickedSingleUri != null) {
        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Compress PDF", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = compressMode == "compact",
                            onClick = { compressMode = "compact"; compressQuality = 38f; compressMaxDim = 950f },
                            label = { Text("Compact") }
                        )
                        FilterChip(
                            selected = compressMode == "balanced",
                            onClick = { compressMode = "balanced"; compressQuality = 65f; compressMaxDim = 1400f },
                            label = { Text("Balanced") }
                        )
                        FilterChip(
                            selected = compressMode == "target",
                            onClick = { compressMode = "target" },
                            label = { Text("Custom KB") }
                        )
                    }
                    Spacer(Modifier.height(10.dp))

                    if (compressMode == "target") {
                        OutlinedTextField(
                            value = targetSizeKbInput,
                            onValueChange = { targetSizeKbInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Target file size (KB)") },
                            placeholder = { Text("e.g. 500") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Compresses automatically to fit at or under this exact size.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF8E96A4)
                        )
                    } else {
                        Text("JPEG Quality: ${compressQuality.toInt()}%", style = MaterialTheme.typography.bodyMedium)
                        Slider(value = compressQuality, onValueChange = { compressQuality = it }, valueRange = 20f..90f)
                        Text("Max Resolution: ${compressMaxDim.toInt()} px", style = MaterialTheme.typography.bodyMedium)
                        Slider(value = compressMaxDim, onValueChange = { compressMaxDim = it }, valueRange = 600f..2200f)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = compressGrayscale, onCheckedChange = { compressGrayscale = it })
                        Text("Grayscale", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                val targetKb = targetSizeKbInput.toIntOrNull() ?: 500
                Button(
                    enabled = compressMode != "target" || targetKb >= 20,
                    onClick = {
                        val src = pickedSingleUri!!
                        val outName = buildActionFileName(pickedSingleBaseName, "Compressed")
                        val chosenMode = compressMode
                        val q = compressQuality.toInt()
                        val d = compressMaxDim.toInt()
                        val g = compressGrayscale
                        activeDialog = null
                        pendingSaveAction = { outUri ->
                            scope.launch {
                                isBusy = true
                                val (before, after) = PdfEngine.compressPdf(
                                    context = context,
                                    inputUri = src,
                                    outputUri = outUri,
                                    mode = chosenMode,
                                    jpegQuality = q,
                                    maxDimension = d,
                                    grayscale = g,
                                    targetSizeKb = targetKb
                                )
                                val bKb = before / 1024
                                val aKb = after / 1024
                                recordOutput(outUri, outName, "$bKb KB → $aKb KB")
                                isBusy = false
                            }
                        }
                        saveFileLauncher.launch(outName)
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel") } }
        )
    }

    if (activeDialog == "split" && pickedSingleUri != null) {
        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Split / Extract", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text("Ranges like 1-3, 5, 8-10 or odd / even / reverse", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8E96A4))
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = splitRangeInput,
                        onValueChange = { splitRangeInput = it },
                        label = { Text("Pages") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = { splitRangeInput = "odd" }, label = { Text("Odd") })
                        AssistChip(onClick = { splitRangeInput = "even" }, label = { Text("Even") })
                        AssistChip(onClick = { splitRangeInput = "reverse" }, label = { Text("Reverse") })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val src = pickedSingleUri!!
                    val outName = buildActionFileName(pickedSingleBaseName, "Extracted")
                    val spec = splitRangeInput
                    activeDialog = null
                    pendingSaveAction = { outUri ->
                        scope.launch {
                            isBusy = true
                            val count = PdfEngine.extractPageRange(context, src, outUri, spec)
                            recordOutput(outUri, outName, "$count pages ($spec)")
                            isBusy = false
                        }
                    }
                    saveFileLauncher.launch(outName)
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel") } }
        )
    }

    if (activeDialog == "watermark" && pickedSingleUri != null) {
        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Watermark", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = watermarkInput,
                    onValueChange = { watermarkInput = it },
                    label = { Text("Label") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val src = pickedSingleUri!!
                    val outName = buildActionFileName(pickedSingleBaseName, "Watermarked")
                    val text = watermarkInput
                    activeDialog = null
                    pendingSaveAction = { outUri ->
                        scope.launch {
                            isBusy = true
                            PdfEngine.addTextWatermark(context, src, outUri, text)
                            recordOutput(outUri, outName, "Watermark: $text")
                            isBusy = false
                        }
                    }
                    saveFileLauncher.launch(outName)
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel") } }
        )
    }

    if (activeDialog == "protect" && pickedSingleUri != null) {
        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Lock PDF", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    OutlinedTextField(
                        value = userPwd, onValueChange = { userPwd = it },
                        label = { Text("Open password") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = ownerPwd, onValueChange = { ownerPwd = it },
                        label = { Text("Owner password") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowPrint, onCheckedChange = { allowPrint = it })
                        Text("Allow print", style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowCopy, onCheckedChange = { allowCopy = it })
                        Text("Allow copy", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(enabled = userPwd.isNotBlank() || ownerPwd.isNotBlank(), onClick = {
                    val src = pickedSingleUri!!
                    val outName = buildActionFileName(pickedSingleBaseName, "Locked")
                    val uPass = userPwd; val oPass = ownerPwd.ifBlank { userPwd }
                    activeDialog = null
                    pendingSaveAction = { outUri ->
                        scope.launch {
                            isBusy = true
                            PdfEngine.protectPdf(context, src, outUri, uPass, oPass, allowPrint, allowCopy)
                            recordOutput(outUri, outName, "128-bit Locked")
                            isBusy = false
                        }
                    }
                    saveFileLauncher.launch(outName)
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel") } }
        )
    }

    if (activeDialog == "unlock" && pickedSingleUri != null) {
        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Unlock PDF", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = unlockPwd, onValueChange = { unlockPwd = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true
                )
            },
            confirmButton = {
                Button(enabled = unlockPwd.isNotBlank(), onClick = {
                    val src = pickedSingleUri!!
                    val outName = buildActionFileName(pickedSingleBaseName, "Unlocked")
                    val pwd = unlockPwd
                    activeDialog = null
                    pendingSaveAction = { outUri ->
                        scope.launch {
                            try {
                                isBusy = true
                                PdfEngine.unlockPdf(context, src, outUri, pwd)
                                recordOutput(outUri, outName, "Password removed")
                            } catch (e: Exception) {
                                Toast.makeText(context, "Invalid password: ${e.message}", Toast.LENGTH_LONG).show()
                            } finally { isBusy = false }
                        }
                    }
                    saveFileLauncher.launch(outName)
                }) { Text("Unlock") }
            },
            dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Cancel") } }
        )
    }

    if (activeDialog == "inspect") {
        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Inspector", style = MaterialTheme.typography.titleLarge) },
            text = { Text(inspectorReport, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { Button(onClick = { activeDialog = null }) { Text("Close") } }
        )
    }

    if (activeDialog == "ocr_text") {
        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("OCR Text", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = extractedOcrText,
                    onValueChange = { extractedOcrText = it },
                    modifier = Modifier.heightIn(max = 260.dp)
                )
            },
            confirmButton = {
                Button(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("OCR Text", extractedOcrText))
                    Toast.makeText(context, "Copied text", Toast.LENGTH_SHORT).show()
                    activeDialog = null
                }) { Text("Copy") }
            },
            dismissButton = { TextButton(onClick = { activeDialog = null }) { Text("Close") } }
        )
    }

    if (activeDialog == "incoming_share" && sharedUris.isNotEmpty()) {
        val urisCopy = sharedUris.toList()
        AlertDialog(
            onDismissRequest = { sharedUris.clear(); activeDialog = null },
            title = { Text("Shared (${urisCopy.size})", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(modifier = Modifier.fillMaxWidth(), onClick = { sharedUris.clear(); activeDialog = null; triggerTool("compress", urisCopy) }) { Text("Compress") }
                    Button(modifier = Modifier.fillMaxWidth(), onClick = { sharedUris.clear(); activeDialog = null; triggerTool("split", urisCopy) }) { Text("Split / Extract") }
                    Button(modifier = Modifier.fillMaxWidth(), onClick = { sharedUris.clear(); activeDialog = null; triggerTool("merge", urisCopy) }) { Text("Merge") }
                    Button(modifier = Modifier.fillMaxWidth(), onClick = { sharedUris.clear(); activeDialog = null; triggerTool("ocr_img", urisCopy) }) { Text("OCR Scan") }
                    Button(modifier = Modifier.fillMaxWidth(), onClick = { sharedUris.clear(); activeDialog = null; triggerTool("protect", urisCopy) }) { Text("Lock PDF") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { sharedUris.clear(); activeDialog = null }) { Text("Cancel") } }
        )
    }
}
