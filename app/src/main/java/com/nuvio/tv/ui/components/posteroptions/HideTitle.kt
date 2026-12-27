package com.nuvio.tv.ui.components.posteroptions

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.data.local.hiddenTitlesOrNull
import com.nuvio.tv.data.local.rememberHiddenTitles
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.ArcNotice
import kotlinx.coroutines.launch

/** The menu line that hides a title, or brings back one that was found by its name in Search. */
class HideTitleAction internal constructor(val isHidden: Boolean, val run: () -> Unit)

private const val FRAMES_FOR_THE_MENU_TO_CLOSE = 6
private const val FRAMES_FOR_FOCUS_TO_MOVE = 2

/** Null where there is nowhere to keep the list. [alsoKnownAs] are other ids of the same title. */
@Composable
internal fun rememberHideTitle(item: MetaPreview?, alsoKnownAs: List<String?>, closeMenu: () -> Unit): HideTitleAction? {
    val context = LocalContext.current
    val store = remember(context) { hiddenTitlesOrNull(context) } ?: return null
    val hidden = rememberHiddenTitles()
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    if (item == null) return null
    val entry = hidden?.entryFor(item)
    return HideTitleAction(isHidden = entry != null) {
        closeMenu()
        if (entry != null) {
            store.show(entry)
        } else {
            scope.launch {
                // The menu is a window of its own. Once the page has the keys again, focus steps to the poster beside
                // this one, and only then does this one go: focus on a poster that vanishes would jump elsewhere.
                repeat(FRAMES_FOR_THE_MENU_TO_CLOSE) { withFrameNanos { } }
                moveToNeighbour(focus::moveFocus)
                repeat(FRAMES_FOR_FOCUS_TO_MOVE) { withFrameNanos { } }
                store.hide(item, alsoKnownAs)
                val words = context.withAppLocale().getString(R.string.poster_hidden_notice, item.name)
                ArcNotice.makeText(context, words, Toast.LENGTH_LONG).show()
            }
        }
    }
}

/** To the right, which is the one that takes its place; else the one before it; else another row. */
internal fun moveToNeighbour(move: (FocusDirection) -> Boolean): Boolean =
    listOf(FocusDirection.Right, FocusDirection.Left, FocusDirection.Down, FocusDirection.Up).any(move)
