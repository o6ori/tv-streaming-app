package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.privacy.isOn
import com.nuvio.tv.core.privacy.rememberPrivateViewing
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.v2.components.SurfaceKind
import com.nuvio.tv.ui.v2.components.arcSurface

/** Says that private viewing is on, so nobody leaves it on without knowing. Nothing while it is off. */
@Composable
fun PrivateViewingMark(modifier: Modifier = Modifier) {
    val on by rememberPrivateViewing().isOn()
    if (!on) return
    Row(
        modifier
            .arcSurface(SurfaceKind.PLAIN, RoundedCornerShape(percent = 50), NuvioTheme.colors.BackgroundElevated.copy(alpha = 0.86f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.VisibilityOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
        Text(
            stringResource(R.string.private_viewing_mark),
            Modifier.padding(start = 6.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1
        )
    }
}
