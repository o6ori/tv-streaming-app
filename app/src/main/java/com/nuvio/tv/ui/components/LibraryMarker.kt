package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.LibraryMembershipLookup
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.accentBrush

val LocalLibraryMembershipLookup = staticCompositionLocalOf<State<LibraryMembershipLookup>> {
    mutableStateOf(LibraryMembershipLookup { _, _ -> false })
}

/** Set where hidden titles can still turn up, which is Search, so their posters carry a mark. */
val LocalHiddenTitles = androidx.compose.runtime.staticCompositionLocalOf<com.nuvio.tv.domain.model.HiddenTitles?> { null }

@Composable
private fun HiddenMarker(modifier: Modifier) {
    val palette = NuvioTheme.palette
    Icon(
        imageVector = Icons.Default.VisibilityOff,
        tint = palette.onSecondary.copy(alpha = 0.8f),
        contentDescription = stringResource(R.string.cd_hidden_title),
        modifier = modifier
            .size(21.dp)
            .shadow(10.dp, shape = CircleShape, spotColor = Color.Transparent)
            .background(palette.accentBrush(), CircleShape)
            .padding(3.5.dp)
    )
}

@Composable
fun PosterCornerMarker(
    isWatched: Boolean,
    itemId: String?,
    itemType: String?,
    modifier: Modifier = Modifier,
    isInLibrary: Boolean? = null,
    watchedMarker: @Composable (Modifier) -> Unit = { WatchedMarker(modifier = it) },
    libraryMarker: @Composable (Modifier) -> Unit = { LibraryMarker(modifier = it) }
) {
    val hidden = LocalHiddenTitles.current
    when {
        hidden != null && itemId != null && itemType != null && hidden.hides(itemId, itemType) -> HiddenMarker(modifier)
        isWatched -> watchedMarker(modifier)
        isInLibrary != null -> if (isInLibrary) libraryMarker(modifier)
        itemId != null && itemType != null -> if (rememberPosterInLibrary(itemId, itemType)) libraryMarker(modifier)
    }
}

@Composable
fun rememberPosterInLibrary(itemId: String, itemType: String): Boolean {
    val lookup = LocalLibraryMembershipLookup.current
    val inLibrary by remember(lookup, itemId, itemType) {
        derivedStateOf { lookup.value.contains(itemId, itemType) }
    }
    return inLibrary
}

@Composable
fun LibraryMarker(
    modifier: Modifier = Modifier,
    size: Dp = 21.dp,
    iconSize: Dp = 14.dp
) {
    val palette = NuvioTheme.palette
    val iconPadding = ((size - iconSize) / 2f).coerceAtLeast(0.dp)

    Icon(
        imageVector = Icons.Default.Bookmark,
        tint = palette.onSecondary.copy(alpha = 0.8f),
        contentDescription = stringResource(R.string.cd_in_library),
        modifier = modifier
            .size(size)
            .shadow(10.dp, shape = CircleShape, spotColor = Color.Transparent)
            .background(palette.accentBrush(), CircleShape)
            .padding(iconPadding)
    )
}
