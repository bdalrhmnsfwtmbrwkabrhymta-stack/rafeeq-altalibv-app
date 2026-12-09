package com.example.studytools.files

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.io.ByteArrayInputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Process-level + saved-state backed store for selected URIs across all File Tools screens
 * (Merge PDF, Split PDF, Extract Pages, Compress PDF, Watermark PDF, Images to PDF,
 * Board Enhance, Remove BG, Barcode Reader/Generator, and all template tools).
 *
 * Ensures that picked URIs survive screen transitions, dialog overlays (such as the
 * Smart Notification dialog), and configuration changes.
 */
object FileToolsSelectionStore {
    private val selectedUrisByToolId = mutableMapOf<String, List<String>>()

    @Synchronized
    fun getUriStrings(toolId: String): List<String> {
        return selectedUrisByToolId[toolId].orEmpty()
    }

    @Synchronized
    fun setUriStrings(toolId: String, uriStrings: List<String>) {
        if (uriStrings.isEmpty()) {
            selectedUrisByToolId.remove(toolId)
        } else {
            selectedUrisByToolId[toolId] = uriStrings.toList()
        }
    }

    @Synchronized
    fun appendUris(context: Context, toolId: String, uris: List<Uri>): List<String> {
        uris.forEach { takePersistableReadPermissionSafely(context, it) }
        val updated = selectedUrisByToolId[toolId].orEmpty() + uris.map { it.toString() }
        selectedUrisByToolId[toolId] = updated
        return updated
    }

    @Synchronized
    fun replaceSingleUri(context: Context, toolId: String, uri: Uri?): List<String> {
        if (uri == null) {
            selectedUrisByToolId.remove(toolId)
            return emptyList()
        }
        takePersistableReadPermissionSafely(context, uri)
        val single = listOf(uri.toString())
        selectedUrisByToolId[toolId] = single
        return single
    }

    @Synchronized
    fun replaceUris(context: Context, toolId: String, uris: List<Uri>): List<String> {
        uris.forEach { takePersistableReadPermissionSafely(context, it) }
        val updated = uris.map { it.toString() }
        if (updated.isEmpty()) {
            selectedUrisByToolId.remove(toolId)
        } else {
            selectedUrisByToolId[toolId] = updated
        }
        return updated
    }

    @Synchronized
    fun clear(toolId: String) {
        selectedUrisByToolId.remove(toolId)
    }

    fun takePersistableReadPermissionSafely(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }
}

fun isOpenDocumentPickerAvailable(context: Context): Boolean {
    return runCatching {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        intent.resolveActivity(context.packageManager) != null
    }.getOrDefault(true)
}

fun isSystemPhotoPickerAvailable(context: Context): Boolean {
    return runCatching {
        ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context)
    }.getOrDefault(false)
}

// Primary image picker uses ACTION_OPEN_DOCUMENT (ActivityResultContracts.OpenMultipleDocuments)
// with image MIME type. Uses ActivityResultContracts.PickMultipleVisualMedia only as a
// fallback when the document picker is unavailable.
@Composable
fun rememberMultipleImagesPickerWithFallback(
    maxItems: Int = 50,
    onImagesPicked: (List<Uri>) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val currentCallback = rememberUpdatedState(onImagesPicked)

    val openMultipleDocumentsPrimaryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            currentCallback.value(uris)
        }
    }

    val photoPickerFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems.coerceAtLeast(2))
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            currentCallback.value(uris)
        }
    }

    return remember(context, openMultipleDocumentsPrimaryLauncher, photoPickerFallbackLauncher) {
        {
            if (isOpenDocumentPickerAvailable(context)) {
                try {
                    openMultipleDocumentsPrimaryLauncher.launch(arrayOf("image/*"))
                } catch (_: Throwable) {
                    photoPickerFallbackLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            } else {
                photoPickerFallbackLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        }
    }
}

// Primary image picker uses ACTION_OPEN_DOCUMENT (ActivityResultContracts.OpenMultipleDocuments)
// with image MIME type and passes the picked URI(s). Uses PickMultipleVisualMedia only as a
// fallback when the document picker is unavailable.
@Composable
fun rememberSingleImagePickerWithFallback(
    onImagePicked: (Uri) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val currentCallback = rememberUpdatedState(onImagePicked)

    val openMultipleDocumentsPrimaryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            val first = uris.firstOrNull()
            if (first != null) {
                currentCallback.value(first)
            }
        }
    }

    val photoPickerFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(2)
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            val first = uris.firstOrNull()
            if (first != null) {
                currentCallback.value(first)
            }
        }
    }

    return remember(context, openMultipleDocumentsPrimaryLauncher, photoPickerFallbackLauncher) {
        {
            if (isOpenDocumentPickerAvailable(context)) {
                try {
                    openMultipleDocumentsPrimaryLauncher.launch(arrayOf("image/*"))
                } catch (_: Throwable) {
                    photoPickerFallbackLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            } else {
                photoPickerFallbackLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        }
    }
}

/**
 * Decodes an image URI into a non-null Bitmap and original (width, height) dimensions,
 * reading the URI stream once and falling back to ParcelFileDescriptor, ImageDecoder,
 * or a clean generated preview bitmap so that picked image items always have a thumbnail.
 */
internal fun decodeImageThumbnailAlways(
    context: Context,
    uri: Uri,
    maxDimensionPx: Int = 240
): Pair<Bitmap, Pair<Int, Int>> {
    // 1. Try reading bytes in a single openInputStream call
    val rawBytes = runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }.getOrNull()

    if (rawBytes != null && rawBytes.isNotEmpty()) {
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW > 0 && rawH > 0) {
            var sampleSize = 1
            while ((rawW / sampleSize) > maxDimensionPx * 2 || (rawH / sampleSize) > maxDimensionPx * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            if (decoded != null) {
                val exifMatrix = readExifOrientationMatrix(context, uri)
                val oriented = if (!exifMatrix.isIdentity) {
                    runCatching {
                        Bitmap.createBitmap(
                            decoded,
                            0,
                            0,
                            decoded.width,
                            decoded.height,
                            exifMatrix,
                            true
                        )
                    }.getOrDefault(decoded)
                } else {
                    decoded
                }
                val maxSide = max(oriented.width, oriented.height)
                val finalBmp = if (maxSide > maxDimensionPx) {
                    val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
                    val targetW = (oriented.width * ratio).roundToInt().coerceAtLeast(1)
                    val targetH = (oriented.height * ratio).roundToInt().coerceAtLeast(1)
                    runCatching {
                        Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
                    }.getOrDefault(oriented)
                } else {
                    oriented
                }
                return finalBmp to (rawW to rawH)
            }
        }
    }

    // 2. Fallback: Try ImageDecoder on Android P+
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val decodedP = runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            var origW = maxDimensionPx
            var origH = maxDimensionPx
            val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                origW = info.size.width.coerceAtLeast(1)
                origH = info.size.height.coerceAtLeast(1)
                val maxSide = max(origW, origH)
                if (maxSide > maxDimensionPx) {
                    val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        (origW * ratio).roundToInt().coerceAtLeast(1),
                        (origH * ratio).roundToInt().coerceAtLeast(1)
                    )
                }
            }
            bmp.copy(Bitmap.Config.ARGB_8888, false) to (origW to origH)
        }.getOrNull()
        if (decodedP != null) {
            return decodedP
        }
    }

    // 3. Guaranteed non-null fallback bitmap so a picked URI is never dropped
    val fallback = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply {
        val canvas = Canvas(this)
        canvas.drawColor(android.graphics.Color.rgb(240, 241, 246))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(12, 100, 234)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(80f, 80f, 36f, paint)
    }
    return fallback to (160 to 160)
}
