package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.ExportManager
import com.example.domain.TrackerCalculationResult
import com.example.ui.theme.NumericFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private sealed interface PdfViewerState {
    data object Loading : PdfViewerState
    data class Ready(val file: File, val pageCount: Int) : PdfViewerState
    data class Error(val message: String) : PdfViewerState
}

/**
 * Built-in offline PDF Reader dialog styled to match CycleDialogCard.
 * Uses Android's native [PdfRenderer] to render all report pages with smooth
 * scrolling, page jump controls, zoom, and pinned Share / Save PDF buttons.
 */
@Composable
fun PdfReaderDialog(
    result: TrackerCalculationResult,
    onDismiss: () -> Unit,
    onSavePdf: () -> Unit,
    onSharePdf: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var viewerState by remember { mutableStateOf<PdfViewerState>(PdfViewerState.Loading) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var rendererHolder by remember { mutableStateOf<Pair<ParcelFileDescriptor, PdfRenderer>?>(null) }
    val renderMutex = remember { Mutex() }
    val renderedPages = remember { mutableStateMapOf<Int, ImageBitmap>() }

    LaunchedEffect(result, reloadNonce) {
        viewerState = PdfViewerState.Loading
        renderedPages.clear()
        rendererHolder?.let { (pfd, renderer) ->
            runCatching { renderer.close() }
            runCatching { pfd.close() }
            rendererHolder = null
        }

        val openResult = withContext(Dispatchers.IO) {
            runCatching {
                val pdfFile = ExportManager.generatePreviewPdfFile(context, result).getOrThrow()
                val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                Triple(pdfFile, pfd, renderer)
            }
        }

        openResult.onSuccess { (pdfFile, pfd, renderer) ->
            rendererHolder = pfd to renderer
            viewerState = PdfViewerState.Ready(
                file = pdfFile,
                pageCount = renderer.pageCount
            )
        }.onFailure { err ->
            viewerState = PdfViewerState.Error(
                err.localizedMessage ?: "Could not render PDF preview."
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            rendererHolder?.let { (pfd, renderer) ->
                runCatching { renderer.close() }
                runCatching { pfd.close() }
            }
            rendererHolder = null
        }
    }

    val pageCount = (viewerState as? PdfViewerState.Ready)?.pageCount ?: 0
    val currentPageIndex by remember(pageCount) {
        derivedStateOf {
            if (pageCount == 0) 0
            else listState.firstVisibleItemIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .fillMaxHeight(0.90f)
                .testTag("pdf_reader_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 18.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 1. Unified Tinted Header Band with Circular Close Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(start = 18.dp, end = 14.dp, top = 16.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureAsPdf,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(9.dp)
                                .size(20.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.pdf_reader_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when (val st = viewerState) {
                                is PdfViewerState.Loading -> stringResource(R.string.pdf_reader_generating)
                                is PdfViewerState.Error -> stringResource(R.string.pdf_reader_error)
                                is PdfViewerState.Ready -> "Page ${currentPageIndex + 1} of ${st.pageCount} · ${result.config.name}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = NumericFontFamily,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss)
                            .testTag("pdf_reader_close_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.cd_close_pdf),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // 2. Page Navigation & Zoom Strip
                if (viewerState is PdfViewerState.Ready && pageCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    if (currentPageIndex > 0) {
                                        scope.launch {
                                            listState.animateScrollToItem(currentPageIndex - 1)
                                        }
                                    }
                                },
                                enabled = currentPageIndex > 0,
                                modifier = Modifier.testTag("pdf_reader_prev_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowLeft,
                                    contentDescription = stringResource(R.string.cd_prev_page)
                                )
                            }
                            Text(
                                text = "${currentPageIndex + 1} / $pageCount",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = NumericFontFamily,
                                    fontFeatureSettings = "tnum",
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(
                                onClick = {
                                    if (currentPageIndex < pageCount - 1) {
                                        scope.launch {
                                            listState.animateScrollToItem(currentPageIndex + 1)
                                        }
                                    }
                                },
                                enabled = currentPageIndex < pageCount - 1,
                                modifier = Modifier.testTag("pdf_reader_next_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.cd_next_page)
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { zoomScale = (zoomScale - 0.25f).coerceAtLeast(1f) },
                                enabled = zoomScale > 1.01f,
                                modifier = Modifier.testTag("pdf_reader_zoom_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ZoomOut,
                                    contentDescription = stringResource(R.string.cd_zoom_out)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.background,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { zoomScale = 1f }
                                    .testTag("pdf_reader_zoom_reset_button")
                            ) {
                                Text(
                                    text = "${(zoomScale * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = NumericFontFamily,
                                        fontFeatureSettings = "tnum",
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                            IconButton(
                                onClick = { zoomScale = (zoomScale + 0.25f).coerceAtMost(2.5f) },
                                enabled = zoomScale < 2.49f,
                                modifier = Modifier.testTag("pdf_reader_zoom_in_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ZoomIn,
                                    contentDescription = stringResource(R.string.cd_zoom_in)
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                // 3. Document Viewport
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    when (val state = viewerState) {
                        is PdfViewerState.Loading -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = stringResource(R.string.pdf_reader_generating),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        is PdfViewerState.Error -> {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Button(
                                    onClick = { reloadNonce++ },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("pdf_reader_retry_button")
                                ) {
                                    Text(stringResource(R.string.action_retry))
                                }
                            }
                        }

                        is PdfViewerState.Ready -> {
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val basePageWidth = (maxWidth - 24.dp).coerceAtLeast(240.dp)
                                val scaledPageWidth = basePageWidth * zoomScale

                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(vertical = 14.dp, horizontal = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    items(
                                        count = state.pageCount,
                                        key = { pageIdx -> "pdf_page_$pageIdx" }
                                    ) { pageIdx ->
                                        val cachedBitmap = renderedPages[pageIdx]
                                        val activeRenderer = rendererHolder?.second
                                        val pageHScrollState = rememberScrollState()

                                        LaunchedEffect(pageIdx, activeRenderer) {
                                            if (renderedPages[pageIdx] == null && activeRenderer != null) {
                                                val bmp = withContext(Dispatchers.IO) {
                                                    renderMutex.withLock {
                                                        runCatching {
                                                            activeRenderer.openPage(pageIdx).use { page ->
                                                                val scale = 2.0f
                                                                val bmpW = (page.width * scale).roundToInt().coerceIn(595, 1600)
                                                                val bmpH = (page.height * scale).roundToInt().coerceIn(842, 2260)
                                                                val bitmap = Bitmap.createBitmap(
                                                                    bmpW,
                                                                    bmpH,
                                                                    Bitmap.Config.ARGB_8888
                                                                )
                                                                val canvas = Canvas(bitmap)
                                                                canvas.drawColor(AndroidColor.WHITE)
                                                                page.render(
                                                                    bitmap,
                                                                    null,
                                                                    null,
                                                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                                                )
                                                                bitmap.asImageBitmap()
                                                            }
                                                        }.getOrNull()
                                                    }
                                                }
                                                if (bmp != null) {
                                                    renderedPages[pageIdx] = bmp
                                                }
                                            }
                                        }

                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(pageHScrollState, enabled = zoomScale > 1.01f),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Surface(
                                                    modifier = Modifier
                                                        .width(scaledPageWidth)
                                                        .aspectRatio(595f / 842f)
                                                        .pointerInput(Unit) {
                                                            detectTapGestures(
                                                                onDoubleTap = {
                                                                    zoomScale = if (zoomScale > 1.1f) 1f else 1.75f
                                                                }
                                                            )
                                                        },
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = Color.White,
                                                    shadowElevation = 4.dp,
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                                ) {
                                                    if (cachedBitmap != null) {
                                                        Image(
                                                            bitmap = cachedBitmap,
                                                            contentDescription = "PDF report page ${pageIdx + 1} of ${state.pageCount}",
                                                            contentScale = ContentScale.Fit,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    } else {
                                                        Box(
                                                            modifier = Modifier.fillMaxSize(),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            CircularProgressIndicator(
                                                                modifier = Modifier.size(28.dp),
                                                                strokeWidth = 2.5.dp,
                                                                color = MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            Text(
                                                text = "Page ${pageIdx + 1} of ${state.pageCount}",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = NumericFontFamily,
                                                    fontFeatureSettings = "tnum"
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Unified Pinned Dual-Button Footer (Share + Save PDF)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onSharePdf,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("pdf_reader_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_share),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Button(
                        onClick = onSavePdf,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1.15f)
                            .height(50.dp)
                            .testTag("pdf_reader_save_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_save_pdf),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
