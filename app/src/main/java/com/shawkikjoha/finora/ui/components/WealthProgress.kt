package com.shawkikjoha.finora.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun WealthProgress(label: String, ratio: Double, ink: Color = MaterialTheme.colorScheme.primary) {
    val fraction = ratio.coerceIn(0.0, 1.0).toFloat()
    val shape = RoundedCornerShape(50)
    Box(Modifier.fillMaxWidth().height(6.dp).semantics { contentDescription = label }
        .progressSemantics(fraction).background(MaterialTheme.colorScheme.surfaceContainerHighest, shape)) {
        if (fraction > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(ink, shape))
    }
}
