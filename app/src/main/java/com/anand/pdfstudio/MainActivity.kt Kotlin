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
        PdfEngine.init(this)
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
    var showAllToolsSheet by remember { mutableStateOf(false) }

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
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(30)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options)
            .getStartScanIntent(context as Activity)
            .addOnSuccessListener { intentSender ->
                scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener {
                Toast.makeText(context, "Scanner unavailable: ${it.message}", Toast.LENGTH_SHORT).show()
            }
    }

    fun triggerTool(id: String, preselectedUris: List<Uri>? = null) {
        showAllToolsSheet = false
        val firstUri = preselectedUris?.firstOrNull()
        when (id) {
            "compress" -> if (firstUri != null) { pickedSingleUri = firstUri; activeDialog = "compress" }
                else pickForCompress.launch(arrayOf("application/pdf"))
            "split" -> if (firstUri != null) { pickedSingleUri = firstUri; activeDialog = "split" }
                else pickForSplit.launch(arrayOf("application/pdf"))
            "watermark" -> if (firstUri != null) { pickedSingleUri = firstUri; activeDialog = "watermark" }
                else pickForWatermark.launch(arrayOf("application/pdf"))
            "protect" -> if (firstUri != null) { pickedSingleUri = firstUri; userPwd = ""; ownerPwd = ""; activeDialog = "protect" }
                else pickForLock.launch(arrayOf("application/pdf"))
            "unlock" -> if (firstUri != null) { pickedSingleUri = firstUri; unlockPwd = ""; activeDialog = "unlock" }
                else pickForUnlock.launch(arrayOf("application/pdf"))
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
                pendingSaveAction = { outUri ->
                    scope.launch {
                        isBusy = true
                        PdfEngine.mergeFiles(context, preselectedUris, outUri)
                        val sz = PdfEngine.getUriSize(context, outUri) / 1024
                        statusBanner = "Merged ${preselectedUris.size} files (${sz} KB)"
                        isBusy = false
                    }
                }
                saveFileLauncher.launch("Merged_Shared.pdf")
            } else pickFilesForMerge.launch(arrayOf("application/pdf", "image/*"))
            "ocr_img" -> if (!preselectedUris.isNullOrEmpty()) {
                pendingSaveAction = { outUri ->
                    scope.launch {
                        isBusy = true
                        val text = PdfEngine.createSearchablePdfAndText(context, preselectedUris, outUri)
                        isBusy = false
                        if (text.isNotBlank()) { extractedOcrText = text; activeDialog = "ocr_text" }
                    }
                }
                saveFileLauncher.launch("OCR_Shared.pdf")
            } else pickImagesForOcr.launch(arrayOf("image/*"))
            "scan" -> launchCameraScanner()
        }
    }

    LaunchedEffect(sharedUris.size) {
        if (sharedUris.isNotEmpty()) {
            activeDialog = "incoming_share"
        }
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
                    TextButton(onClick = { showAllToolsSheet = true }) {
                        Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("${allTools.size}", style = MaterialTheme.typography.labelMedium)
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
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        statusBanner?.let { msg ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E3A8A)),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                            ) {
                                Text(
                                    msg,
                                    modifier = Modifier.padding(12.dp),
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        if (recentLogs.isNotEmpty() && !isEditingPins) {
                            Text(
                                "RECENT",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF8E96A4)
                            )
                            Spacer(Modifier.height(6.dp))
                            LazyColumn(modifier = Modifier.weight(1f, fill = false).heightIn(max = 148.dp)) {
                                items(recentLogs.size) { idx ->
                                    val item = recentLogs[idx]
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF12151A)),
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Rounded.PictureAsPdf, null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(item.name, style = MaterialTheme.typography.titleMedium)
                                                Text(item.detail, style = MaterialTheme.typography.labelSmall, color = Color(0xFF8E96A4))
                                            }
                                            IconButton(onClick = {
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "application/pdf"
                                                    putExtra(Intent.EXTRA_STREAM, item.uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(shareIntent, "Share PDF"))
                                            }) {
                                                Icon(Icons.Rounded.Share, "Share", tint = Color(0xFF93C5FD))
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isEditingPins) "ARRANGE PINS (${pinnedTools.size}/6)" else "PINNED TOOLS",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isEditingPins) Color(0xFF93C5FD) else Color(0xFF8E96A4)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isEditingPins) {
                                    TextButton(onClick = { showAllToolsSheet = true }) {
                                        Text("+ Pin", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                TextButton(onClick = { isEditingPins = !isEditingPins }) {
                                    Icon(
                                        if (isEditingPins) Icons.Rounded.Check else Icons.Rounded.Tune,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        if (isEditingPins) "Done" else "Arrange",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(bottom = 14.dp)
                        ) {
                            itemsIndexed(pinnedTools, key = { _, item -> item.id }) { idx, tool ->
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    border = if (isEditingPins) BorderStroke(1.dp, Color(0xFF93C5FD).copy(alpha = 0.55f)) else null,
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFF12151A)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (isEditingPins) 122.dp else 98.dp)
                                        .clickable(enabled = !isEditingPins) { triggerTool(tool.id) }
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(12.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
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
                                            if (isEditingPins) {
                                                Text("0${idx + 1}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8E96A4))
                                            }
                                        }

                                        Column {
                                            Text(tool.title, style = MaterialTheme.typography.titleMedium)
                                            Text(tool.subtitle, style = MaterialTheme.typography.labelSmall, color = Color(0xFF8E96A4))
                                        }

                                        if (isEditingPins) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                IconButton(
                                                    modifier = Modifier.size(26.dp),
                                                    enabled = idx > 0,
                                                    onClick = {
                                                        val updated = pinnedIds.toMutableList().apply {
                                                            val item = removeAt(idx)
                                                            add(idx - 1, item)
                                                        }
                                                        pinnedIds = updated
                                                        savePinnedIds(context, updated)
                                                    }
                                                ) { Icon(Icons.Rounded.ArrowBack, "Move Left", modifier = Modifier.size(15.dp)) }

                                                IconButton(
                                                    modifier = Modifier.size(26.dp),
                                                    enabled = idx < pinnedIds.lastIndex,
                                                    onClick = {
                                                        val updated = pinnedIds.toMutableList().apply {
                                                            val item = removeAt(idx)
                                                            add(idx + 1, item)
                                                        }
                                                        pinnedIds = updated
                                                        savePinnedIds(context, updated)
                                                    }
                                                ) { Icon(Icons.Rounded.ArrowForward, "Move Right", modifier = Modifier.size(15.dp)) }

                                                IconButton(
                                                    modifier = Modifier.size(26.dp),
                                                    enabled = pinnedIds.size > 1,
                                                    onClick = {
                                                        val updated = pinnedIds.toMutableList().apply { removeAt(idx) }
                                                        pinnedIds = updated
                                                        savePinnedIds(context, updated)
                                                    }
                                                ) { Icon(Icons.Rounded.Close, "Unpin", tint = Color(0xFFFCA5A5), modifier = Modifier.size(15.dp)) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(onClick = { pickForOrganize.launch(arrayOf("application/pdf")) }) {
                                Text("Load PDF", style = MaterialTheme.typography.labelMedium)
                            }
                            if (pagePlan.isNotEmpty() && pickedSingleUri != null) {
                                Button(onClick = {
                                    val src = pickedSingleUri!!
                                    pendingSaveAction = { outUri ->
                                        scope.launch {
                                            isBusy = true
                                            PdfEngine.saveOrganizedPages(context, src, outUri, pagePlan)
                                            statusBanner = "Saved ${pagePlan.size} pages"
                                            isBusy = false
                                            selectedTab = 0
                                        }
                                    }
                                    saveFileLauncher.launch("Organized_Document.pdf")
                                }) {
                                    Text("Save (${pagePlan.size}p)", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        if (pagePlan.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    "Load a PDF to rotate, reorder, or remove pages",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFF8E96A4)
                                )
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(pagePlan.size) { idx ->
                                    val item = pagePlan[idx]
                                    val bmp = pageThumbs.getOrNull(item.originalIndex)
                                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF12151A))) {
                                        Column(
                                            modifier = Modifier.padding(8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            if (bmp != null) {
                                                Image(
                                                    bitmap = bmp.asImageBitmap(),
                                                    contentDescription = null,
                                                    modifier = Modifier.height(140.dp).rotate(item.rotationDegrees.toFloat())
                                                )
                                            }
                                            Text("Page ${item.originalIndex + 1}", style = MaterialTheme.typography.labelSmall)
                                            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                                                IconButton(onClick = {
                                                    pagePlan = pagePlan.toMutableList().apply {
                                                        this[idx] = item.copy(rotationDegrees = (item.rotationDegrees + 90) % 360)
                                                    }
                                                }) { Icon(Icons.Rounded.RotateRight, "Rotate") }

                                                IconButton(onClick = {
                                                    if (idx > 0) {
                                                        pagePlan = pagePlan.toMutableList().apply {
                                                            val moved = removeAt(idx)
                                                            add(idx - 1, moved)
                                                        }
                                                    }
                                                }) { Icon(Icons.Rounded.ArrowUpward, "Move Up") }

                                                IconButton(onClick = {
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

    if (showAllToolsSheet) {
        ModalBottomSheet(onDismissRequest = { showAllToolsSheet = false }) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("All Tools", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Tap to run · Pin up to 6 for Thumb-Zone",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF8E96A4)
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(allTools.size) { idx ->
                        val tool = allTools[idx]
                        val isPinned = tool.id in pinnedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { triggerTool(tool.id) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(tool.icon, null, tint = tool.accent, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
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
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (activeDialog == "compress" && pickedSingleUri != null) {
        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Compress PDF", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = compressQuality == 40f, onClick = { compressQuality = 40f; compressMaxDim = 1000f }, label = { Text("Compact") })
                        FilterChip(selected = compressQuality == 65f, onClick = { compressQuality = 65f; compressMaxDim = 1400f }, label = { Text("Balanced") })
                        FilterChip(selected = compressQuality == 85f, onClick = { compressQuality = 85f; compressMaxDim = 2000f }, label = { Text("Print") })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("JPEG Quality: ${compressQuality.toInt()}%", style = MaterialTheme.typography.bodyMedium)
                    Slider(value = compressQuality, onValueChange = { compressQuality = it }, valueRange = 25f..95f)
                    Text("Max Resolution: ${compressMaxDim.toInt()} px", style = MaterialTheme.typography.bodyMedium)
                    Slider(value = compressMaxDim, onValueChange = { compressMaxDim = it }, valueRange = 800f..2400f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = compressGrayscale, onCheckedChange = { compressGrayscale = it })
                        Text("Grayscale", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val src = pickedSingleUri!!
                    activeDialog = null
                    pendingSaveAction = { outUri ->
                        scope.launch {
                            isBusy = true
                            val (before, after) = PdfEngine.compressPdf(
                                context, src, outUri, compressQuality.toInt(), compressMaxDim.toInt(), compressGrayscale
                            )
                            val bKb = before / 1024; val aKb = after / 1024
                            recentLogs = listOf(RecentActionLog("Compressed.pdf", "$bKb KB → $aKb KB", outUri)) + recentLogs
                            statusBanner = "$bKb KB → $aKb KB"
                            isBusy = false
                        }
                    }
                    saveFileLauncher.launch("Compressed_Document.pdf")
                }) { Text("Save") }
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
                    val spec = splitRangeInput
                    activeDialog = null
                    pendingSaveAction = { outUri ->
                        scope.launch {
                            isBusy = true
                            val count = PdfEngine.extractPageRange(context, src, outUri, spec)
                            recentLogs = listOf(RecentActionLog("Extracted_${count}p.pdf", spec, outUri)) + recentLogs
                            statusBanner = "Extracted $count pages"
                            isBusy = false
                        }
                    }
                    saveFileLauncher.launch("Extracted_Pages.pdf")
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
                    val text = watermarkInput
                    activeDialog = null
                    pendingSaveAction = { outUri ->
                        scope.launch {
                            isBusy = true
                            PdfEngine.addTextWatermark(context, src, outUri, text)
                            recentLogs = listOf(RecentActionLog("Watermarked.pdf", text, outUri)) + recentLogs
                            statusBanner = "Watermark applied"
                            isBusy = false
                        }
                    }
                    saveFileLauncher.launch("Watermarked_Document.pdf")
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
                    val uPass = userPwd; val oPass = ownerPwd.ifBlank { userPwd }
                    activeDialog = null
                    pendingSaveAction = { outUri ->
                        scope.launch {
                            isBusy = true
                            PdfEngine.protectPdf(context, src, outUri, uPass, oPass, allowPrint, allowCopy)
                            recentLogs = listOf(RecentActionLog("Protected_Locked.pdf", "128-bit", outUri)) + recentLogs
                            statusBanner = "PDF locked"
                            isBusy = false
                        }
                    }
                    saveFileLauncher.launch("Protected_Document.pdf")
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
                    val src = pickedSingleUri!!; val pwd = unlockPwd
                    activeDialog = null
                    pendingSaveAction = { outUri ->
                        scope.launch {
                            try {
                                isBusy = true
                                PdfEngine.unlockPdf(context, src, outUri, pwd)
                                recentLogs = listOf(RecentActionLog("Unlocked.pdf", "Unlocked", outUri)) + recentLogs
                                statusBanner = "PDF unlocked"
                            } catch (e: Exception) {
                                Toast.makeText(context, "Invalid password: ${e.message}", Toast.LENGTH_LONG).show()
                            } finally { isBusy = false }
                        }
                    }
                    saveFileLauncher.launch("Unlocked_Document.pdf")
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
