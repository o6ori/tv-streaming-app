package com.nuvio.tv.ui.screens.search

import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.v2.components.arcControlFocusContent
import com.nuvio.tv.ui.v2.components.arcControlSurface

internal const val SEARCH_LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
internal const val SEARCH_KEY_COLUMNS = 6
internal const val SEARCH_KEY_SPACE = 36
internal const val SEARCH_KEY_DELETE = 37

private val KeySize = 38.dp
private val KeyAcross = 44.5.dp
private val KeyDown = 46.dp
private val KeyShape = RoundedCornerShape(4.5.dp)
private const val HOLD_MS = 500L

/** What was typed once a key is pressed: a capital only at the start, as people write a title they look for. */
internal fun typedAfter(typed: String, key: Int): String = when (key) {
    SEARCH_KEY_DELETE -> typed.dropLast(1)
    // A search starts with a letter, and two spaces in a row find nothing more than one.
    SEARCH_KEY_SPACE -> if (typed.isEmpty() || typed.endsWith(' ')) typed else "$typed "
    else -> typed + SEARCH_LETTERS[key].let { if (typed.isEmpty()) it else it.lowercaseChar() }
}

internal fun isLastKeyColumn(key: Int): Boolean = key == SEARCH_KEY_DELETE || (key < SEARCH_KEY_SPACE && key % SEARCH_KEY_COLUMNS == SEARCH_KEY_COLUMNS - 1)

/** Letters, digits, Space and Delete. Every key has its place in [focus]; [onLeave] is Right from the last column. */
@Composable
internal fun SearchKeys(
    focus: List<FocusRequester>,
    onKey: (Int) -> Unit,
    onClear: () -> Unit,
    onFocused: (Int) -> Unit,
    onLeave: () -> Unit,
    endKey: Int,
    modifier: Modifier = Modifier
) {
    var at by remember { mutableIntStateOf(0) }
    Column(
        modifier
            .focusGroup()
            .onPreviewKeyEvent {
                val event = it.nativeKeyEvent
                if (event.keyCode != endKey || !isLastKeyColumn(at)) return@onPreviewKeyEvent false
                if (event.action == KeyEvent.ACTION_DOWN) onLeave()
                true
            },
        verticalArrangement = Arrangement.spacedBy(KeyDown - KeySize)
    ) {
        val focused: (Int) -> Unit = { at = it; onFocused(it) }
        SEARCH_LETTERS.indices.chunked(SEARCH_KEY_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(KeyAcross - KeySize)) {
                row.forEach { key -> SearchKey(SEARCH_LETTERS[key].toString(), KeySize, focus[key], { onKey(key) }, null) { focused(key) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(KeyAcross - KeySize)) {
            SearchKey(stringResource(R.string.search_keys_space), KeyAcross * 3 + KeySize, focus[SEARCH_KEY_SPACE], { onKey(SEARCH_KEY_SPACE) }, null) { focused(SEARCH_KEY_SPACE) }
            SearchKey(stringResource(R.string.search_keys_delete), KeyAcross + KeySize, focus[SEARCH_KEY_DELETE], { onKey(SEARCH_KEY_DELETE) }, onClear) { focused(SEARCH_KEY_DELETE) }
        }
    }
}

@Composable
private fun SearchKey(name: String, width: Dp, focus: FocusRequester, onPress: () -> Unit, onHold: (() -> Unit)?, onFocused: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    Box(
        Modifier
            .width(width)
            .height(KeySize)
            .then(if (focused) Modifier else Modifier.border(1.dp, NuvioTheme.colors.TextPrimary.copy(alpha = 0.18f), KeyShape))
            .then(if (focused) Modifier.arcControlSurface(true, KeyShape, NuvioTheme.colors.FocusBackground) else Modifier)
            .focusRequester(focus)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            // On the way down, as a key should: waiting for the button to come up feels slow while typing.
            .onPreviewKeyEvent {
                val event = it.nativeKeyEvent
                if (!event.isSelect()) return@onPreviewKeyEvent false
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (event.repeatCount == 0) {
                        held = false
                        onPress()
                    } else if (onHold != null && !held && event.eventTime - event.downTime >= HOLD_MS) {
                        held = true
                        onHold()
                    }
                }
                true
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onPress),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (name.length == 1) 16.sp else 13.sp),
            color = if (focused) arcControlFocusContent(Color.White) else NuvioTheme.colors.TextPrimary,
            maxLines = 1
        )
    }
}

internal fun KeyEvent.isSelect(): Boolean =
    keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
