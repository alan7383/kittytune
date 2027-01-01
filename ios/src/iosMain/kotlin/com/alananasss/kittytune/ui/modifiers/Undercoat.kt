package com.alananasss.kittytune.ui.modifiers

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/** What a picture with rounded corners stands on. It ends just inside the picture, whose soft edge would let it through. */
internal fun undercoat(color: Color, corner: Dp): Modifier = Modifier.drawBehind {
    val inside = 1.5f
    drawRoundRect(color, Offset(inside, inside), Size(size.width - 2 * inside, size.height - 2 * inside), CornerRadius(corner.toPx() - inside))
}
