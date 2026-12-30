package com.euthopiar.ui.components

import androidx.compose.foundation.layout.Column
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.euthopiar.data.preferences.GlassStyle
import com.euthopiar.ui.theme.ApplyWindowBlurEffect
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.EuthopiarGlassTokens
import com.euthopiar.ui.theme.EuthopiarLiquidGlassTokens
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalGlassStyle
import com.euthopiar.ui.theme.LocalUiBlurEnabled
import com.euthopiar.ui.theme.OverlayScrim
import com.euthopiar.ui.theme.ShapeL
import com.euthopiar.ui.theme.TextSecondary
import com.euthopiar.ui.theme.isLowEndHardware

/**
 * Standard Modal Bottom Sheet wrapping Material3 ModalBottomSheet with frosted/liquid glass window blur.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(onBack = onDismissRequest)
    val context = LocalContext.current
    val isAmoled = LocalAmoledMode.current
    val uiBlurEnabled = LocalUiBlurEnabled.current
    val isLiquidGlass = LocalGlassStyle.current == GlassStyle.LIQUID
    val isLowEnd = remember(context) { context.isLowEndHardware() }
    val effectiveBlur = uiBlurEnabled && !isLowEnd
    val containerColor = if (isLiquidGlass && effectiveBlur) {
        if (isAmoled) EuthopiarLiquidGlassTokens.GlazeAmoled.copy(alpha = 0.56f)
        else EuthopiarLiquidGlassTokens.GlazeDark.copy(alpha = 0.48f)
    } else {
        EuthopiarGlassTokens.sheetWindowFill(isAmoled = isAmoled, blurEnabled = effectiveBlur)
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        sheetMaxWidth = Dimens.maxSheetWidth,
        shape = ShapeL,
        containerColor = containerColor,
        tonalElevation = 0.dp,
        scrimColor = if (isLiquidGlass) Color.Black.copy(alpha = 0.44f) else OverlayScrim,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = if (isLiquidGlass) EuthopiarColors.TextWhite72 else TextSecondary.copy(alpha = 0.4f)
            )
        },
        content = {
            ApplyWindowBlurEffect(enabled = effectiveBlur)
            Column(Modifier.tvPopup()) { content() }
        }
    )
}
