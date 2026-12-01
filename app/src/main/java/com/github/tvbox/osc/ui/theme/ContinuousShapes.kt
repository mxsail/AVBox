package com.github.tvbox.osc.ui.theme

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousRoundedRectangle

internal val ContinuousSheetTop = ContinuousRoundedRectangle(
    topStart = CornerSize(28.dp),
    topEnd = CornerSize(28.dp),
    bottomEnd = CornerSize(0.dp),
    bottomStart = CornerSize(0.dp),
)

internal val ContinuousSheetStart = ContinuousRoundedRectangle(
    topStart = CornerSize(28.dp),
    topEnd = CornerSize(0.dp),
    bottomEnd = CornerSize(0.dp),
    bottomStart = CornerSize(28.dp),
)

internal val ContinuousDialog = ContinuousRoundedRectangle(24.dp)

internal val ContinuousMenuContainer = ContinuousRoundedRectangle(16.dp)

internal val ContinuousMenuItem = ContinuousRoundedRectangle(12.dp)

internal val ContinuousPlayerPanel = ContinuousRoundedRectangle(24.dp)
