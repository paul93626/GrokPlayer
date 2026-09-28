package com.grokplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.grokplayer.ui.theme.AccentSoft
import com.grokplayer.ui.theme.AccentTint
import com.grokplayer.ui.theme.GrokShapes
import com.grokplayer.ui.theme.MinTouch
import com.grokplayer.ui.theme.Space
import com.grokplayer.ui.theme.TextPrimary

/**
 * The single choice chip used by Settings and the player's panels (Material 3 filter-chip
 * look): 8dp corners, 32dp visual height inside a 48dp touch target, accent tint when selected.
 * Use [Role.Button] for one-shot actions (e.g. "Set A") that are never "selected".
 */
@Composable
fun GrokChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.RadioButton,
) {
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = MinTouch, minHeight = MinTouch)
            .selectable(selected = selected, role = role, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 56.dp, minHeight = 32.dp)
                .clip(GrokShapes.chip)
                .background(if (selected) AccentTint else Color.Transparent)
                .then(
                    if (selected) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), GrokShapes.chip),
                )
                .padding(horizontal = Space.m, vertical = Space.xs),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = if (selected) AccentSoft else TextPrimary,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
