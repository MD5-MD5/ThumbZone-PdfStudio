package com.anand.pdfstudio

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.launch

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

data class RecentActionLog(
    val name: String,
    val detail: String,
    val uri: Uri
)

private const val PREFS_NAME = "thumbzone_prefs"
private const val KEY_PINNED_TOOLS = "pinned_tool_ids"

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThumbZonePdfStudioApp(sharedUris: MutableList<Uri>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val allTools = remember {
        listOf(
            ToolCatalogItem("compress", "Compress", "Size & grayscale", Icons.Rounded.Compress, Color(0xFF93C5FD)),
            ToolCatalogItem("split", "Split / Extract", "Ranges & parity", Icons.Rounded.CallSplit, Color(0xFFFDE68A)),
            ToolCatalogItem("merge", "Merge", "PDFs & images", Icons.Rounded.MergeType, Color(0xFF86EFAC)),
            ToolCatalogItem("organize", "Pages", "Rotate & reorder", Icons.Rounded.GridView, Color(0xFFFDBA74)),
            ToolCatalogItem("ocr_img", "OCR Scan", "Searchable & text", Icons.Rounded.DocumentScanner, Color(0xFFD8B4FE)),
            ToolCatalogItem("protect", "Lock PDF", "128-bit password", Icons.Rounded.Lock, Color(0xFFFCA5A5)),
            ToolCatalogItem("watermark", "Watermark", "Diagonal label", Icons.Rounded.BrandingWatermark, Color(0xFF67E8F9)),
            ToolCatalogItem("unlock", "Unlock", "Remove password", Icons.Rounded.LockOpen, Color(0xFFA7F3D0)),
            ToolCatalogItem("inspect", "Inspector", "Metadata & pages", Icons.Rounded.Info, Color(0xFFBAE6FD)),
            ToolCatalogItem("scan", "Camera", "Auto-crop OCR", Icons.Rounded.CameraAlt, Color(0xFF99F6E4))
        )
    }
    val toolMap = remember(allTools) { allTools.associateBy { it.id } }

    var pinnedIds by remember { mutableStateOf(loadPinnedIds(context)) }
    var isEditingPins by remember { mutableStateOf(false) }
    var showAllToolsDialog by remember { mutableStateOf(false) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var isBusy by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var recentLogs by remember { mutableStateOf(listOf<RecentActionLog>()) }

    var activeDialog by remember { mutableStateOf<String?>(null) }
    var pickedSingleUri by remember { mutableStateOf<Uri?>(null) }

    var compressQuality by remember { mutableFloatStateOf(65f) }
    var compressMaxDim by remember { mutableFloatStateOf(1400f) }
    var compressGrayscale by remember { mutableStateOf(false) }

    var splitRangeInput by remember { mutableStateOf("1-3") }
    var watermarkInput by remember { mutableStateOf("CONFIDENTIAL") }
    var extractedOcrText by remember { mutableStateOf("") }
    var inspectorReport by remember { mutableStateOf("") }

    var userPwd by remember { mutableStateOf("") }
    var ownerPwd by remember { mutableStateOf("") }
    var unlockPwd by remember { mutableStateOf("") }
    var allowPrint by remember { mutableStateOf(true) }
    var allowCopy by remember { mutableStateOf(false) }

    var pageThumbs by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var pagePlan by remember { mutableStateOf<List<PdfEngine.PageTransform>>(emptyList()) }

    var pendingSaveAction by remember { mutableStateOf<((Uri) -> Unit)?>(null) }

    val saveFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { outUri ->
        if (outUri != null) pendingSaveAction?.invoke(outUri)
    }

    val pickForCompress = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pickedSingleUri = uri; activeDialog = "compress" }
    }
    val pickForSplit = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pickedSingleUri = uri; activeDialog = "split" }
    }
    val pickForWatermark = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pickedSingleUri = uri; activeDialog = "watermark" }
    }
    val pickForLock = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pickedSingleUri = uri; userPwd = ""; ownerPwd = ""; activeDialog = "protect" }
    }
    val pickForUnlock = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pickedSingleUri = uri; unlockPwd = ""; activeDialog = "unlock" }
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
            pendingSaveAction = { outUri ->
                scope.launch {
                    isBusy = true
                    PdfEngine.mergeFiles(context, uris, outUri)
                    val sz = PdfEngine.getUriSize(context, outUri) / 1024
                    recentLogs = listOf(RecentActionLog("Merged_${uris.size}_files.pdf", "${sz} KB", outUri)) + recentLogs
                    statusBanner = "Merged ${uris.size} files (${sz} KB)"
                    isBusy = false
                }
            }
            saveFileLauncher.launch("Merged_Document.pdf")
        }
    }
    val pickImagesForOcr = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            pendingSaveAction = { outUri ->
                scope.launch {
                    isBusy = true
                    val text = PdfEngine.createSearchablePdfAndText(context, uris, outUri)
                    val sz = PdfEngine.getUriSize(context, outUri) / 1024
                    recentLogs = listOf(RecentActionLog("OCR_Searchable_${uris.size}p.pdf", "${sz} KB · OCR", outUri)) + recentLogs
                    statusBanner = "Searchable OCR PDF created (${sz} KB)"
                    isBusy = false
                    if (text.isNotBlank()) {
                        extractedOcrText = text
                        activeDialog = "ocr_text"
                    }
                }
            }
            saveFileLauncher.launch("OCR_Searchable.pdf")
        }
    }

    val scannerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pageUris = scanResult?.pages?.map { it.imageUri } ?: emptyList()
            if (pageUris.isNotEmpty()) {
                pendingSaveAction = { outUri ->
                    scope.launch {
                        isBusy = true
                        val text = PdfEngine.createSearchablePdfAndText(context, pageUris, outUri)
                        val sz = PdfEngine.getUriSize(context, outUri) / 1024
                        recentLogs = listOf(RecentActionLog("Camera_OCR_${pageUris.size}p.pdf", "${sz} KB · OCR", outUri)) + recentLogs
                        statusBanner = "Scanned & OCR indexed (${sz} KB)"
                        isBusy = false
                        if (text.isNotBlank()) {
                            extractedOcrText = text
                            activeDialog = "ocr_text"
                        }
                    }
                }
                saveFileLauncher.launch("Scanned_OCR_Doc.pdf")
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
                Toast.makeText
