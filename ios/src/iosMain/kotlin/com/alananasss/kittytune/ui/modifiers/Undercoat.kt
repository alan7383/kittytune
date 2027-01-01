package com.alananasss.kittytune.ui.modifiers

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** What a picture with rounded corners stands on. It ends just inside the picture, whose soft edge would let it through. */
internal fun undercoat(color: Color, corner: Dp): Modifier = Modifier.drawBehind {
    val inside = 1.5f
    drawRoundRect(color, Offset(inside, inside), Size(size.width - 2 * inside, size.height - 2 * inside), CornerRadius(corner.toPx() - inside))
}

/** The same for what shows while a cover loads, and stays under it. */
internal val insideCorners: Modifier = Modifier.padding(1.dp).clip(RoundedCornerShape(20.dp))
