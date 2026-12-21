package pw.kmr.sonnet.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import pw.kmr.sonnet.R

@Composable
fun CollectionCover(
    name: String,
    customCoverUrl: String? = null,
    previewCoverUrls: List<String> = emptyList(),
    shape: Shape = RoundedCornerShape(10.dp),
    modifier: Modifier = Modifier
) {
    val normalizedCustomUrl = customCoverUrl?.takeIf { it.isNotBlank() }
    val normalizedPreviews = remember(previewCoverUrls) {
        previewCoverUrls.filter { it.isNotBlank() }.take(4)
    }
    val contentDescription = if (name.isNotBlank()) {
        stringResource(R.string.collection_cover_named_cd, name)
    } else {
        stringResource(R.string.collection_cover_generic_cd)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        when {
            normalizedCustomUrl != null -> {
                CollectionCoverTile(
                    url = normalizedCustomUrl,
                    cacheKey = stableImageCacheKey(normalizedCustomUrl),
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize()
                )
            }

            normalizedPreviews.size == 1 -> {
                CollectionCoverTile(
                    url = normalizedPreviews[0],
                    cacheKey = stableImageCacheKey(normalizedPreviews[0]),
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize()
                )
            }

            normalizedPreviews.size > 1 -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(1.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        MosaicSlot(
                            url = normalizedPreviews.getOrNull(0),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        MosaicSlot(
                            url = normalizedPreviews.getOrNull(1),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        MosaicSlot(
                            url = normalizedPreviews.getOrNull(2),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        MosaicSlot(
                            url = normalizedPreviews.getOrNull(3),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }

            else -> {
                Icon(
                    imageVector = Icons.Filled.CollectionsBookmark,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MosaicSlot(
    url: String?,
    modifier: Modifier = Modifier
) {
    val tileShape = RoundedCornerShape(2.dp)
    if (url != null) {
        CollectionCoverTile(
            url = url,
            cacheKey = stableImageCacheKey(url),
            contentDescription = null,
            modifier = modifier.clip(tileShape)
        )
    } else {
        Box(
            modifier = modifier
                .clip(tileShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        )
    }
}

/**
 * Strips rotating presigned URL parameters (such as AWS S3 / GCS signatures) while preserving
 * non-presign query parameters (such as cache-busting `?v=...`) and object paths.
 */
internal fun stableImageCacheKey(url: String): String {
    val withoutFragment = url.substringBefore('#')
    val base = withoutFragment.substringBefore('?')
    val query = withoutFragment.substringAfter('?', missingDelimiterValue = "")
    if (query.isBlank()) return "sonnet-image:$base"

    val retainedParams = query
        .split('&')
        .filter { param ->
            val key = param.substringBefore('=').lowercase()
            key.isNotBlank() &&
                !key.startsWith("x-amz-") &&
                !key.startsWith("x-goog-") &&
                key !in PRESIGN_QUERY_KEYS
        }
        .sorted()

    return if (retainedParams.isEmpty()) {
        "sonnet-image:$base"
    } else {
        "sonnet-image:$base?${retainedParams.joinToString("&")}"
    }
}

private val PRESIGN_QUERY_KEYS = setOf(
    "awsaccesskeyid",
    "signature",
    "expires",
    "googleaccessid",
    "security-token"
)

@Composable
private fun CollectionCoverTile(
    url: String,
    cacheKey: String,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val request = remember(context, url, cacheKey) {
        ImageRequest.Builder(context)
            .data(url)
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .crossfade(true)
            .build()
    }
    var loadFailed by remember(request) { mutableStateOf(false) }

    if (loadFailed) {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.CollectionsBookmark,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            onError = { loadFailed = true },
            modifier = modifier
        )
    }
}
