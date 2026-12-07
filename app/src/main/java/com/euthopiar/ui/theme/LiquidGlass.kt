package com.euthopiar.ui.theme

import android.graphics.BlurMaskFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.euthopiar.data.preferences.GlassStyle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlin.math.ceil

/**
 * Active user-selected glass material style (Frosted Glass vs Apple Liquid Glass).
 */
val LocalGlassStyle = staticCompositionLocalOf { GlassStyle.FROSTED }

/**
 * Coordinates GPU backdrop capture between underlying screen content and floating Liquid Glass chrome.
 * Recording on [layer] automatically bypasses zero-cost pass-through whenever no observers are attached
 * (e.g., while floating chrome is hidden on scroll or on fullscreen routes like Details/Player).
 */
class LiquidBackdropController(
    val layer: GraphicsLayer
) {
    var backdropCoordinates: LayoutCoordinates? = null
    var hasRecordedFrame: Boolean = false
        internal set

    private var sourceNode: DrawModifierNode? = null
    private val observers = LinkedHashSet<DrawModifierNode>()

    internal fun registerSource(node: DrawModifierNode) {
        sourceNode = node
    }

    internal fun updateSourceCoordinates(node: DrawModifierNode, coordinates: LayoutCoordinates) {
        if (sourceNode == null || sourceNode === node) {
            backdropCoordinates = coordinates
        }
    }

    internal fun unregisterSource(node: DrawModifierNode) {
        if (sourceNode === node) {
            sourceNode = null
            hasRecordedFrame = false
            backdropCoordinates = null
        }
    }

    fun hasActiveObservers(): Boolean = observers.isNotEmpty()

    fun registerObserver(node: DrawModifierNode) {
        val wasEmpty = observers.isEmpty()
        observers.add(node)
        if (wasEmpty) {
            sourceNode?.invalidateDraw()
        }
    }

    fun unregisterObserver(node: DrawModifierNode) {
        observers.remove(node)
        if (observers.isEmpty()) {
            hasRecordedFrame = false
        }
    }

    fun notifyBackdropUpdated() {
        observers.forEach { it.invalidateDraw() }
    }
}

val LocalLiquidBackdropController = staticCompositionLocalOf<LiquidBackdropController?> { null }

@Composable
fun rememberLiquidBackdropController(): LiquidBackdropController {
    val graphicsLayer = rememberGraphicsLayer()
    return remember(graphicsLayer) { LiquidBackdropController(graphicsLayer) }
}

/**
 * Returns true when optical AGSL Liquid Glass header/chrome capture is enabled on this device
 * (`GlassStyle.LIQUID`, UI blur enabled, non-low-end hardware, Android 13+ Tiramisu).
 */
@Composable
fun isLiquidGlassCaptureSupported(): Boolean {
    val context = LocalContext.current
    val uiBlurEnabled = LocalUiBlurEnabled.current
    val glassStyle = LocalGlassStyle.current
    val isLowEnd = remember(context) { context.isLowEndHardware() }
    return uiBlurEnabled &&
        glassStyle == GlassStyle.LIQUID &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !isLowEnd
}

/**
 * Resolves an active non-nested [LiquidBackdropController] for screens with sticky headers
 * (returning `null` when AGSL Liquid Glass capture is inactive).
 */
@Composable
fun rememberActiveScreenLiquidBackdropController(
    sharedOverride: LiquidBackdropController? = null
): LiquidBackdropController? {
    val isSupported = isLiquidGlassCaptureSupported()
    val localController = rememberLiquidBackdropController()
    return if (isSupported) (sharedOverride ?: localController) else null
}

private data class LiquidBackdropSourceElement(
    val controller: LiquidBackdropController
) : ModifierNodeElement<LiquidBackdropSourceNode>() {
    override fun create(): LiquidBackdropSourceNode = LiquidBackdropSourceNode(controller)

    override fun update(node: LiquidBackdropSourceNode) {
        node.updateController(controller)
    }
}

private var activeBackdropRecordingDepth: Int = 0

private class LiquidBackdropSourceNode(
    private var controller: LiquidBackdropController
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {

    override fun onAttach() {
        controller.registerSource(this)
    }

    override fun onDetach() {
        controller.unregisterSource(this)
    }

    fun updateController(next: LiquidBackdropController) {
        if (controller !== next) {
            controller.unregisterSource(this)
            controller = next
            if (isAttached) controller.registerSource(this)
        }
        invalidateDraw()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        controller.updateSourceCoordinates(this, coordinates)
    }

    override fun ContentDrawScope.draw() {
        if (activeBackdropRecordingDepth > 0 || !controller.hasActiveObservers()) {
            if (activeBackdropRecordingDepth == 0) {
                controller.hasRecordedFrame = false
            }
            drawContent()
            return
        }
        activeBackdropRecordingDepth++
        try {
            controller.layer.record {
                this@draw.drawContent()
            }
        } finally {
            activeBackdropRecordingDepth--
        }
        controller.hasRecordedFrame = true
        drawLayer(controller.layer)
        controller.notifyBackdropUpdated()
    }
}

/**
 * Records the content subtree into [controller.layer] whenever [active] is true AND at least one
 * floating Liquid Glass surface is actively attached & visible; bypasses recording completely otherwise.
 */
fun Modifier.liquidBackdropSource(
    controller: LiquidBackdropController?,
    active: Boolean
): Modifier {
    if (!active || controller == null) return this
    return this then LiquidBackdropSourceElement(controller)
}

private const val ROUNDED_RECT_SDF_AGSL = """
    float radiusAt(float2 centeredCoord, float4 radii) {
        if (centeredCoord.x >= 0.0) {
            if (centeredCoord.y <= 0.0) return radii.y;
            else return radii.z;
        } else {
            if (centeredCoord.y <= 0.0) return radii.x;
            else return radii.w;
        }
    }

    float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
        float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
        float outside = length(max(cornerCoord, 0.0)) - radius;
        float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
        return outside + inside;
    }

    float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
        float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
        if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
            float2 clamped = max(cornerCoord, float2(0.0001));
            return sign(coord) * normalize(clamped);
        } else {
            float gradX = step(cornerCoord.y, cornerCoord.x);
            return sign(coord) * float2(gradX, 1.0 - gradX);
        }
    }
"""

/**
 * Non-linear Apple Liquid Glass optical refraction shader:
 * - Pre-softened hardware Gaussian blur (`2.2..3.0dp`) keeps glass crystal clear without sparse dot
 *   patterns or Frosted Haze fog.
 * - Full-radius bounded-slope spherical Snell meniscus (`snellCurve`, maxSlope <= 0.82 < 1.0 -> zero
 *   fold-back AND zero edge-compression barcode squishing!) bends smoothly into the outer bevel.
 * - Asymmetric macro surface-tension curvature, smooth 2D tangential/elliptical dome bending, and
 *   selected-tab droplet lens coupling (`lensCenter`) warp background edges organically & unevenly
 *   around the curved glass rather than sliding in a uniform linear band.
 */
private const val LIQUID_REFRACTION_AGSL = """
    uniform shader content;
    uniform float2 size;
    uniform float2 offset;
    uniform float4 cornerRadii;
    uniform float refractionHeight;
    uniform float refractionAmount;
    uniform float depthEffect;
    uniform float chromaticAberration;
    uniform float2 lensCenter;
    uniform float isHeader;
    uniform float interiorBlurPx;

    $ROUNDED_RECT_SDF_AGSL

    float2 gradSdSmooth(float2 coord, float2 halfSize, float radius) {
        float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
        if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
            float2 clamped = max(cornerCoord, float2(0.0001));
            return sign(coord) * normalize(clamped);
        }
        float blendBand = max(radius * 0.45, 6.0);
        float gradX = smoothstep(-blendBand, blendBand, cornerCoord.x - cornerCoord.y);
        float2 s = float2(coord.x >= 0.0 ? 1.0 : -1.0, coord.y >= 0.0 ? 1.0 : -1.0);
        return normalize(max(float2(0.0001), float2(gradX, 1.0 - gradX))) * s;
    }

    half4 main(float2 coord) {
        float2 safeSize = max(size, float2(2.0));
        float2 halfSize = safeSize * 0.5;
        float2 localPos = coord + offset;
        float2 centeredCoord = localPos - halfSize;
        float rawRadius = radiusAt(centeredCoord, cornerRadii);
        float radius = clamp(rawRadius, 0.0, min(halfSize.x, halfSize.y));

        float sd = sdRoundedRect(centeredCoord, halfSize, radius);
        if (sd > 0.0) {
            return content.eval(coord);
        }

        float depth = -sd;
        float minHalf = min(halfSize.x, halfSize.y);
        float rHeight = min(max(refractionHeight, minHalf * 0.94), minHalf);
        float rHeaderHeight = max(refractionHeight, 1.0);
        float pillBevelT = clamp(1.0 - (depth / max(rHeight, 1.0)), 0.0, 1.0);

        float2 normPos = centeredCoord / max(halfSize, float2(1.0));
        float2 pillGrad = gradSdSmooth(centeredCoord, halfSize, radius);
        float2 pillTangent = float2(-pillGrad.y, pillGrad.x);

        // Broad low-frequency asymmetric surface-tension field across normalized pill coords
        // (wavelength ~ full pill width -> organic uneven lens bending without ripple patterns)
        float macroWaveA = sin(normPos.x * 2.55 + normPos.y * 1.10 + 0.35);
        float macroWaveB = cos(normPos.x * 4.10 - normPos.y * 1.55 - 0.70);
        float unevenWeight = clamp(1.0 + 0.26 * macroWaveA + 0.16 * macroWaveB, 0.58, 1.28);

        // Bounded non-linear spherical-arc Snell meniscus (k=0.865 -> C1 at center, accelerates to rim,
        // derivative at u=1 is ~2.99 so normal pull <= 0.275 * rHeight keeps Jacobian >= 0.18 > 0)
        float k = 0.865;
        float kDenom = 1.0 - sqrt(1.0 - k * k);
        float snellCurve = (1.0 - sqrt(max(0.0, 1.0 - (k * k) * (pillBevelT * pillBevelT)))) / kDenom;
        float baseNormalPull = min(refractionAmount * 0.36, rHeight * 0.215);
        float pillMaxPull = min(baseNormalPull * unevenWeight, rHeight * 0.275);
        float2 pillBevelOffset = -pillGrad * (snellCurve * pillMaxPull);

        // 2D dome convexity + tangential lateral curve so vertical poster edges bow unevenly
        float bodyMask = 1.0 - smoothstep(0.72, 0.99, pillBevelT);
        float meniscusMidBand = smoothstep(0.08, 0.72, pillBevelT) * (1.0 - smoothstep(0.84, 1.0, pillBevelT));
        float2 pillDomeOffset = -centeredCoord * float2(
            depthEffect * 0.16 * (1.0 - normPos.y * normPos.y * 0.35),
            depthEffect * 0.22 * (1.0 - normPos.x * normPos.x * 0.25)
        ) * bodyMask;
        float lateralSwirl = (macroWaveA * 0.55 + macroWaveB * 0.45) * 0.22 + normPos.x * normPos.y * 0.18;
        float2 pillLateralOffset = -pillTangent * (minHalf * lateralSwirl * meniscusMidBand);

        // Active selected-tab droplet optical bulge following lensCenter
        float2 lensCenterPx = lensCenter * safeSize;
        float2 deltaLens = localPos - lensCenterPx;
        float lensRadius = max(minHalf * 1.65, 24.0);
        float lensDistSq = dot(deltaLens, deltaLens) / (lensRadius * lensRadius);
        float lensFalloff = exp(-lensDistSq * 2.0);
        float2 dropletOffset = -deltaLens * (0.22 * lensFalloff * smoothstep(0.96, 0.22, pillBevelT));

        float2 pillTotalOffset = pillBevelOffset + pillDomeOffset + pillLateralOffset + dropletOffset;

        // Top-header mode: non-linear uneven bottom-meniscus lip without disturbing status icons/title
        float distFromBottom = max(0.0, safeSize.y - localPos.y);
        float headerBottomT = clamp(1.0 - (distFromBottom / rHeaderHeight), 0.0, 1.0);
        float hK = 0.82;
        float headerSnell = (1.0 - sqrt(max(0.0, 1.0 - (hK * hK) * (headerBottomT * headerBottomT)))) / (1.0 - sqrt(1.0 - hK * hK));
        float headerWave = clamp(1.0 + 0.24 * sin(normPos.x * 2.9 + 0.55) + 0.12 * cos(normPos.x * 4.4 - 0.9), 0.62, 1.32);
        float headerMaxPull = min(min(refractionAmount * 0.36, rHeaderHeight * 0.24) * headerWave, rHeaderHeight * 0.34);
        float2 headerDir = normalize(float2((normPos.x * 0.34 + 0.18 * cos(normPos.x * 2.9 + 0.55)) * headerBottomT, 1.0));
        float2 headerTotalOffset = -headerDir * (headerSnell * headerMaxPull);

        float2 totalOffset = mix(pillTotalOffset, headerTotalOffset, isHeader);
        float activeBevel = mix(pillBevelT, headerBottomT, isHeader);
        float2 refractedCoord = coord + totalOffset;

        half4 sampleColor;
        if (chromaticAberration <= 0.001) {
            sampleColor = content.eval(refractedCoord);
        } else {
            float chromaMask = smoothstep(0.32, 0.96, activeBevel);
            float2 disp = totalOffset * (chromaticAberration * chromaMask);
            half4 baseColor = content.eval(refractedCoord);
            half r = content.eval(refractedCoord + disp).r;
            half b = content.eval(refractedCoord - disp).b;
            sampleColor = half4(r, baseColor.g, b, baseColor.a);
        }

        // Crisp subtle bezel edge contrast right inside the specular perimeter rim
        float tirDist = (activeBevel - 0.92) / 0.075;
        float tirBand = exp(-tirDist * tirDist);
        half tirScale = half(1.0 - 0.10 * tirBand);
        return half4(sampleColor.rgb * tirScale, sampleColor.a);
    }
"""

/**
 * 360-degree dual-caustic SDF perimeter highlight shader:
 * - Capsules/pills: primary key light (~10:30), opposite counter TIR bounce (~4:30), plus subtle
 *   perimeter ambient so the entire curved glass boundary stays sculpted and cohesive.
 * - Top headers: [counterScale] = 0 and [ambientRim] = 0 with bottom light `(0, +1)` so top edges stay clean.
 */
private const val SINGLE_DIRECTION_HIGHLIGHT_AGSL = """
    uniform float2 size;
    uniform float4 cornerRadii;
    layout(color) uniform half4 color;
    uniform float2 lightDir;
    uniform float falloff;
    uniform float counterScale;
    uniform float counterFalloff;
    uniform float ambientRim;
    uniform float alphaScale;

    $ROUNDED_RECT_SDF_AGSL

    half4 main(float2 coord) {
        float2 halfSize = max(size * 0.5, float2(1.0));
        float2 centeredCoord = coord - halfSize;
        float radius = radiusAt(centeredCoord, cornerRadii);
        float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
        float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);

        float primary = pow(max(0.0, dot(grad, lightDir)), falloff);
        float counter = pow(max(0.0, dot(grad, -lightDir)), max(counterFalloff, 0.5)) * counterScale;
        float rimWeight = max(ambientRim, max(primary, counter));
        float intensity = rimWeight * alphaScale;
        half hIntensity = half(intensity);
        return half4(color.rgb * hIntensity, hIntensity);
    }
"""

@RequiresApi(Build.VERSION_CODES.S)
private var cachedVibrancyEffect: RenderEffect? = null

@RequiresApi(Build.VERSION_CODES.S)
private fun getVibrancyEffect(): RenderEffect {
    return cachedVibrancyEffect ?: run {
        val sat = EuthopiarLiquidGlassTokens.VibrancySaturation
        val contrast = EuthopiarLiquidGlassTokens.VibrancyContrast
        val brightness = EuthopiarLiquidGlassTokens.VibrancyBrightness
        val invSat = 1f - sat
        val r = 0.213f * invSat
        val g = 0.715f * invSat
        val b = 0.072f * invSat
        val t = (0.5f - contrast * 0.5f) * 255f + brightness
        val cr = contrast * r
        val cg = contrast * g
        val cb = contrast * b
        val cs = contrast * sat
        val matrix = ColorMatrix(
            floatArrayOf(
                cr + cs, cg, cb, 0f, t,
                cr, cg + cs, cb, 0f, t,
                cr, cg, cb + cs, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix)).also {
            cachedVibrancyEffect = it
        }
    }
}

private fun resolveCornerRadiiPx(
    shape: Shape,
    size: Size,
    density: Density,
    layoutDirection: LayoutDirection,
    fallbackCornerPx: Float
): FloatArray {
    val maxCorner = minOf(size.width, size.height) * 0.5f
    if (shape is CornerBasedShape) {
        val tlRaw = shape.topStart.toPx(size, density).coerceIn(0f, maxCorner)
        val trRaw = shape.topEnd.toPx(size, density).coerceIn(0f, maxCorner)
        val brRaw = shape.bottomEnd.toPx(size, density).coerceIn(0f, maxCorner)
        val blRaw = shape.bottomStart.toPx(size, density).coerceIn(0f, maxCorner)
        return if (layoutDirection == LayoutDirection.Rtl) {
            floatArrayOf(trRaw, tlRaw, blRaw, brRaw)
        } else {
            floatArrayOf(tlRaw, trRaw, brRaw, blRaw)
        }
    }
    val r = fallbackCornerPx.coerceIn(0f, maxCorner)
    return floatArrayOf(r, r, r, r)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildLiquidBackdropRenderEffect(
    refractionShader: RuntimeShader,
    widthPx: Float,
    heightPx: Float,
    paddingPx: Float,
    cornerRadiiTlTrBrBl: FloatArray,
    refractionHeightPx: Float,
    refractionAmountPx: Float,
    preBlurPx: Float,
    interiorBlurPx: Float,
    depthEffect: Float,
    chromaticAberration: Float,
    lensCenter: Offset,
    isHeaderBar: Boolean
): RenderEffect {
    refractionShader.setFloatUniform("size", widthPx, heightPx)
    refractionShader.setFloatUniform("offset", -paddingPx, -paddingPx)
    refractionShader.setFloatUniform(
        "cornerRadii",
        cornerRadiiTlTrBrBl[0],
        cornerRadiiTlTrBrBl[1],
        cornerRadiiTlTrBrBl[2],
        cornerRadiiTlTrBrBl[3]
    )
    refractionShader.setFloatUniform("refractionHeight", refractionHeightPx)
    refractionShader.setFloatUniform("refractionAmount", refractionAmountPx)
    refractionShader.setFloatUniform("depthEffect", depthEffect)
    refractionShader.setFloatUniform("chromaticAberration", chromaticAberration)
    refractionShader.setFloatUniform("lensCenter", lensCenter.x, lensCenter.y)
    refractionShader.setFloatUniform("isHeader", if (isHeaderBar) 1f else 0f)
    refractionShader.setFloatUniform("interiorBlurPx", interiorBlurPx)

    val vibrancy = getVibrancyEffect()
    val softenedBackdrop = if (preBlurPx >= 0.5f) {
        val blurEffect = RenderEffect.createBlurEffect(preBlurPx, preBlurPx, Shader.TileMode.CLAMP)
        RenderEffect.createChainEffect(blurEffect, vibrancy)
    } else {
        vibrancy
    }
    val lensEffect = RenderEffect.createRuntimeShaderEffect(refractionShader, "content")
    return RenderEffect.createChainEffect(lensEffect, softenedBackdrop)
}

private data class PaddedLiquidBackdropElement(
    val controller: LiquidBackdropController,
    val shape: Shape,
    val cornerRadiusPx: Float,
    val paddingPx: Float,
    val refractionHeightPx: Float,
    val refractionAmountPx: Float,
    val preBlurPx: Float,
    val interiorBlurPx: Float,
    val chromaticAberration: Float,
    val depthEffect: Float,
    val lensCenter: Offset,
    val surfaceTint: Color,
    val highlightAlpha: Float,
    val strokeWidthPx: Float,
    val strokeBlurPx: Float,
    val backgroundFill: Color,
    val isHeaderBar: Boolean = false,
    val headerRimColor: Color = EuthopiarHeaderLiquidTokens.RimColor
) : ModifierNodeElement<PaddedLiquidBackdropNode>() {
    override fun create(): PaddedLiquidBackdropNode = PaddedLiquidBackdropNode(
        controller = controller,
        shape = shape,
        cornerRadiusPx = cornerRadiusPx,
        paddingPx = paddingPx,
        refractionHeightPx = refractionHeightPx,
        refractionAmountPx = refractionAmountPx,
        preBlurPx = preBlurPx,
        interiorBlurPx = interiorBlurPx,
        chromaticAberration = chromaticAberration,
        depthEffect = depthEffect,
        lensCenter = lensCenter,
        surfaceTint = surfaceTint,
        highlightAlpha = highlightAlpha,
        strokeWidthPx = strokeWidthPx,
        strokeBlurPx = strokeBlurPx,
        backgroundFill = backgroundFill,
        isHeaderBar = isHeaderBar,
        headerRimColor = headerRimColor
    )

    override fun update(node: PaddedLiquidBackdropNode) {
        node.updateParams(
            nextController = controller,
            nextShape = shape,
            nextCornerRadiusPx = cornerRadiusPx,
            nextPaddingPx = paddingPx,
            nextRefractionHeightPx = refractionHeightPx,
            nextRefractionAmountPx = refractionAmountPx,
            nextPreBlurPx = preBlurPx,
            nextInteriorBlurPx = interiorBlurPx,
            nextChromaticAberration = chromaticAberration,
            nextDepthEffect = depthEffect,
            nextLensCenter = lensCenter,
            nextSurfaceTint = surfaceTint,
            nextHighlightAlpha = highlightAlpha,
            nextStrokeWidthPx = strokeWidthPx,
            nextStrokeBlurPx = strokeBlurPx,
            nextBackgroundFill = backgroundFill,
            nextIsHeaderBar = isHeaderBar,
            nextHeaderRimColor = headerRimColor
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class PaddedLiquidBackdropNode(
    private var controller: LiquidBackdropController,
    private var shape: Shape,
    private var cornerRadiusPx: Float,
    private var paddingPx: Float,
    private var refractionHeightPx: Float,
    private var refractionAmountPx: Float,
    private var preBlurPx: Float,
    private var interiorBlurPx: Float,
    private var chromaticAberration: Float,
    private var depthEffect: Float,
    private var lensCenter: Offset,
    private var surfaceTint: Color,
    private var highlightAlpha: Float,
    private var strokeWidthPx: Float,
    private var strokeBlurPx: Float,
    private var backgroundFill: Color,
    private var isHeaderBar: Boolean,
    private var headerRimColor: Color
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {

    private var selfCoords: LayoutCoordinates? = null
    private var backdropLayer: GraphicsLayer? = null

    // Shader compilation can throw on some GPUs / OS builds; fall back to a plain draw instead of crashing.
    private val refractionShader: RuntimeShader? = runCatching { RuntimeShader(LIQUID_REFRACTION_AGSL) }.getOrNull()
    private val highlightShader: RuntimeShader? = runCatching { RuntimeShader(SINGLE_DIRECTION_HIGHLIGHT_AGSL) }.getOrNull()
    private val highlightPaint = Paint().apply {
        style = PaintingStyle.Stroke
        color = Color.White
        blendMode = BlendMode.Plus
    }
    private val clipPath = Path()

    // Cached RenderEffect & BlurMaskFilter keys so steady-state scrolling allocates zero GPU pipeline objects
    private var cachedWidth = -1f
    private var cachedHeight = -1f
    private var cachedPad = -1f
    private var cachedCornerTL = -1f
    private var cachedCornerTR = -1f
    private var cachedCornerBR = -1f
    private var cachedCornerBL = -1f
    private var cachedRefractionHeight = -1f
    private var cachedRefractionAmount = -1f
    private var cachedPreBlurPx = -1f
    private var cachedInteriorBlurPx = -1f
    private var cachedDispersion = -1f
    private var cachedDepthEffect = -1f
    private var cachedLensX = -1f
    private var cachedLensY = -1f
    private var cachedIsHeader = -1f
    private var cachedStrokeBlurPx = -1f
    private val innerBevelPaint = Paint().apply {
        style = PaintingStyle.Stroke
        color = Color.White
        blendMode = BlendMode.Plus
    }
    private var cachedInnerStrokeBlurPx = -1f

    override fun onAttach() {
        backdropLayer = requireGraphicsContext().createGraphicsLayer()
        cachedWidth = -1f
        cachedInnerStrokeBlurPx = -1f
        updateHighlightPaintMask()
        controller.registerObserver(this)
    }

    override fun onDetach() {
        controller.unregisterObserver(this)
        backdropLayer?.let { layer ->
            requireGraphicsContext().releaseGraphicsLayer(layer)
            backdropLayer = null
        }
        cachedWidth = -1f
    }

    private fun updateHighlightPaintMask() {
        highlightPaint.strokeWidth = strokeWidthPx * 2f
        if (cachedStrokeBlurPx != strokeBlurPx) {
            cachedStrokeBlurPx = strokeBlurPx
            highlightPaint.asFrameworkPaint().apply {
                shader = highlightShader
                maskFilter = if (strokeBlurPx >= 0.4f) {
                    BlurMaskFilter(strokeBlurPx, BlurMaskFilter.Blur.NORMAL)
                } else {
                    null
                }
            }
        }
        val innerBevelBlur = (strokeBlurPx * 2.2f).coerceAtLeast(0.8f)
        innerBevelPaint.strokeWidth = strokeWidthPx * 2.8f
        if (cachedInnerStrokeBlurPx != innerBevelBlur) {
            cachedInnerStrokeBlurPx = innerBevelBlur
            innerBevelPaint.asFrameworkPaint().apply {
                shader = highlightShader
                maskFilter = BlurMaskFilter(innerBevelBlur, BlurMaskFilter.Blur.NORMAL)
            }
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        selfCoords = coordinates
        invalidateDraw()
    }

    fun updateParams(
        nextController: LiquidBackdropController,
        nextShape: Shape,
        nextCornerRadiusPx: Float,
        nextPaddingPx: Float,
        nextRefractionHeightPx: Float,
        nextRefractionAmountPx: Float,
        nextPreBlurPx: Float,
        nextInteriorBlurPx: Float,
        nextChromaticAberration: Float,
        nextDepthEffect: Float,
        nextLensCenter: Offset,
        nextSurfaceTint: Color,
        nextHighlightAlpha: Float,
        nextStrokeWidthPx: Float,
        nextStrokeBlurPx: Float,
        nextBackgroundFill: Color,
        nextIsHeaderBar: Boolean,
        nextHeaderRimColor: Color
    ) {
        if (controller !== nextController) {
            controller.unregisterObserver(this)
            controller = nextController
            if (isAttached) controller.registerObserver(this)
        }
        shape = nextShape
        cornerRadiusPx = nextCornerRadiusPx
        paddingPx = nextPaddingPx
        refractionHeightPx = nextRefractionHeightPx
        refractionAmountPx = nextRefractionAmountPx
        preBlurPx = nextPreBlurPx
        interiorBlurPx = nextInteriorBlurPx
        chromaticAberration = nextChromaticAberration
        depthEffect = nextDepthEffect
        lensCenter = nextLensCenter
        surfaceTint = nextSurfaceTint
        highlightAlpha = nextHighlightAlpha
        strokeWidthPx = nextStrokeWidthPx
        strokeBlurPx = nextStrokeBlurPx
        backgroundFill = nextBackgroundFill
        isHeaderBar = nextIsHeaderBar
        headerRimColor = nextHeaderRimColor
        updateHighlightPaintMask()
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val w = size.width
        val h = size.height
        val layer = backdropLayer
        val refShader = refractionShader
        val hlShader = highlightShader
        if (w < 2f || h < 2f || layer == null || activeBackdropRecordingDepth > 0 || refShader == null || hlShader == null) {
            drawContent()
            return
        }

        val pad = ceil(paddingPx).toInt().coerceIn(1, 256)
        val padF = pad.toFloat()

        val nextHeaderFlag = if (isHeaderBar) 1f else 0f
        val cornerRadii = resolveCornerRadiiPx(shape, size, this, layoutDirection, cornerRadiusPx)
        if (cachedWidth != w ||
            cachedHeight != h ||
            cachedPad != padF ||
            cachedCornerTL != cornerRadii[0] ||
            cachedCornerTR != cornerRadii[1] ||
            cachedCornerBR != cornerRadii[2] ||
            cachedCornerBL != cornerRadii[3] ||
            cachedRefractionHeight != refractionHeightPx ||
            cachedRefractionAmount != refractionAmountPx ||
            cachedPreBlurPx != preBlurPx ||
            cachedInteriorBlurPx != interiorBlurPx ||
            cachedDispersion != chromaticAberration ||
            cachedDepthEffect != depthEffect ||
            kotlin.math.abs(cachedLensX - lensCenter.x) > 0.002f ||
            kotlin.math.abs(cachedLensY - lensCenter.y) > 0.002f ||
            cachedIsHeader != nextHeaderFlag
        ) {
            cachedWidth = w
            cachedHeight = h
            cachedPad = padF
            cachedCornerTL = cornerRadii[0]
            cachedCornerTR = cornerRadii[1]
            cachedCornerBR = cornerRadii[2]
            cachedCornerBL = cornerRadii[3]
            cachedRefractionHeight = refractionHeightPx
            cachedRefractionAmount = refractionAmountPx
            cachedPreBlurPx = preBlurPx
            cachedInteriorBlurPx = interiorBlurPx
            cachedDispersion = chromaticAberration
            cachedDepthEffect = depthEffect
            cachedLensX = lensCenter.x
            cachedLensY = lensCenter.y
            cachedIsHeader = nextHeaderFlag

            layer.renderEffect = runCatching { buildLiquidBackdropRenderEffect(
                refractionShader = refShader,
                widthPx = w,
                heightPx = h,
                paddingPx = padF,
                cornerRadiiTlTrBrBl = cornerRadii,
                refractionHeightPx = refractionHeightPx,
                refractionAmountPx = refractionAmountPx,
                preBlurPx = preBlurPx,
                interiorBlurPx = interiorBlurPx,
                depthEffect = depthEffect,
                chromaticAberration = chromaticAberration,
                lensCenter = lensCenter,
                isHeaderBar = isHeaderBar
            ).asComposeRenderEffect() }.getOrNull()
        }

        val paddedSize = IntSize(
            width = ceil(w).toInt() + pad * 2,
            height = ceil(h).toInt() + pad * 2
        )
        activeBackdropRecordingDepth++
        try {
            layer.record(size = paddedSize) {
                drawRect(backgroundFill)
                val bgCoords = controller.backdropCoordinates
                val coords = selfCoords
                if (controller.hasRecordedFrame && bgCoords != null && coords != null && bgCoords.isAttached && coords.isAttached) {
                    var cursor: LayoutCoordinates? = coords
                    var isInsideSource = false
                    while (cursor != null) {
                        if (cursor === bgCoords || cursor == bgCoords) {
                            isInsideSource = true
                            break
                        }
                        cursor = cursor.parentLayoutCoordinates
                    }
                    if (!isInsideSource) {
                        val rel = bgCoords.localPositionOf(coords, Offset.Zero)
                        translate(left = padF - rel.x, top = padF - rel.y) {
                            drawLayer(controller.layer)
                        }
                    }
                }
            }
        } finally {
            activeBackdropRecordingDepth--
        }

        val outline: Outline = shape.createOutline(size, layoutDirection, this)
        clipPath.reset()
        clipPath.addOutline(outline)

        clipPath(clipPath) {
            // 1. Live optically refracted + brightened background
            translate(left = -padF, top = -padF) {
                drawLayer(layer)
            }

            // 2. Translucent crystal tint + bottom optical lip sheen (zero top-edge white glow)
            if (isHeaderBar) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to surfaceTint,
                        0.78f to surfaceTint.copy(alpha = surfaceTint.alpha * 0.84f),
                        1.0f to surfaceTint.copy(alpha = surfaceTint.alpha * 0.34f)
                    )
                )
                val bottomH = (h * 0.24f).coerceAtLeast(1f)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            EuthopiarHeaderLiquidTokens.BottomSheenColor
                        ),
                        startY = (h - bottomH).coerceAtLeast(0f),
                        endY = h
                    )
                )
            } else {
                drawRect(color = surfaceTint)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = EuthopiarLiquidGlassTokens.SheenTopAlpha),
                            Color.White.copy(alpha = EuthopiarLiquidGlassTokens.SheenMidAlpha),
                            Color.Transparent
                        ),
                        start = Offset(w * 0.10f, 0f),
                        end = Offset(w * 0.65f, h * 0.90f)
                    )
                )
            }

            // 3. Perimeter specular catchlights (360° dual-caustic for pills/navbar; bottom-only grey for top header)
            hlShader.setFloatUniform("size", w, h)
            hlShader.setFloatUniform(
                "cornerRadii",
                cornerRadii[0],
                cornerRadii[1],
                cornerRadii[2],
                cornerRadii[3]
            )
            if (isHeaderBar) {
                hlShader.setColorUniform("color", headerRimColor.toArgb())
                hlShader.setFloatUniform("lightDir", 0.0f, 1.0f)
                hlShader.setFloatUniform("falloff", EuthopiarHeaderLiquidTokens.BottomRimFalloff)
                hlShader.setFloatUniform("counterScale", 0.0f)
                hlShader.setFloatUniform("counterFalloff", 2.0f)
                hlShader.setFloatUniform("ambientRim", 0.0f)
                hlShader.setFloatUniform("alphaScale", highlightAlpha * 0.18f)
                drawIntoCanvas { canvas ->
                    canvas.drawOutline(outline, innerBevelPaint)
                }
                hlShader.setFloatUniform("alphaScale", highlightAlpha)
                drawIntoCanvas { canvas ->
                    canvas.drawOutline(outline, highlightPaint)
                }
            } else {
                hlShader.setColorUniform("color", Color.White.toArgb())
                hlShader.setFloatUniform(
                    "lightDir",
                    EuthopiarLiquidGlassTokens.KeyLightDirX,
                    EuthopiarLiquidGlassTokens.KeyLightDirY
                )
                hlShader.setFloatUniform("falloff", EuthopiarLiquidGlassTokens.KeyLightFalloff)
                hlShader.setFloatUniform("counterScale", EuthopiarLiquidGlassTokens.CounterLightScale)
                hlShader.setFloatUniform("counterFalloff", EuthopiarLiquidGlassTokens.CounterLightFalloff)
                hlShader.setFloatUniform("ambientRim", EuthopiarLiquidGlassTokens.AmbientPerimeterRim)

                // Soft interior curved bevel thickness glow + crisp 360° outer crystal rim
                hlShader.setFloatUniform("alphaScale", highlightAlpha * 0.14f)
                drawIntoCanvas { canvas ->
                    canvas.drawOutline(outline, innerBevelPaint)
                }
                hlShader.setFloatUniform("alphaScale", highlightAlpha)
                drawIntoCanvas { canvas ->
                    canvas.drawOutline(outline, highlightPaint)
                }
            }
        }

        drawContent()
    }
}

/**
 * Floating Optical Liquid Glass surface for navigation capsules, rails, and non-nested headers.
 */
@Composable
fun LiquidGlassBackdropLayer(
    shape: Shape,
    cornerRadius: Dp,
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    lensCenterNormalized: Offset = Offset(0.5f, 0.5f),
    pressProgress: Float = 0f,
    preset: LiquidGlassPreset = LiquidGlassPreset.FLOATING_CHROME,
    opticalBlurRadius: Dp = EuthopiarLiquidGlassTokens.specFor(preset).opticalBlurRadius,
    backdropControllerOverride: LiquidBackdropController? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val uiBlurEnabled = LocalUiBlurEnabled.current
    val isAmoled = LocalAmoledMode.current
    val reduceMotion = LocalReduceMotion.current
    val backdropController = backdropControllerOverride ?: LocalLiquidBackdropController.current
    val isLowEnd = remember(context) { context.isLowEndHardware() }
    val spec = remember(preset) { EuthopiarLiquidGlassTokens.specFor(preset) }
    val isHeaderBar = preset == LiquidGlassPreset.HEADER_BAR

    val canUseAgslLiquid = uiBlurEnabled &&
        !isLowEnd &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        backdropController != null

    val fallbackColor = GlassDefaults.navbarFallback(isAmoled)

    if (canUseAgslLiquid) {
        val activePress = if (reduceMotion) 0f else pressProgress.coerceIn(0f, 1f)
        val refractionHeightPx = with(density) { spec.refractionHeight.toPx() }
        val refractionAmountPx = with(density) { (spec.refractionAmount + spec.pressRefractionBoost * activePress).toPx() }
        val preBlurPx = with(density) { spec.hardwarePreBlurRadius.toPx() }
        val interiorBlurPx = with(density) { opticalBlurRadius.toPx() }
        val paddingPx = maxOf(interiorBlurPx, refractionHeightPx, refractionAmountPx) + preBlurPx + with(density) { 6.dp.toPx() }
        val cornerPx = with(density) { cornerRadius.toPx() }
        val dispersion = if (reduceMotion) 0f else spec.dispersion
        val surfaceTint = if (isHeaderBar) {
            EuthopiarHeaderLiquidTokens.glazeFill(isAmoled)
        } else {
            EuthopiarLiquidGlassTokens.glazeFill(isAmoled)
        }
        val highlightAlpha = if (isHeaderBar) {
            EuthopiarHeaderLiquidTokens.rimAlpha(isAmoled)
        } else {
            EuthopiarLiquidGlassTokens.highlightAlpha(isAmoled, activePress)
        }
        val strokeWidthPx = with(density) { spec.strokeWidth.toPx() }
        val strokeBlurPx = with(density) { spec.strokeBlurRadius.toPx() }
        val backgroundFill = if (isHeaderBar) {
            EuthopiarHeaderLiquidTokens.backdropBaseFill(isAmoled)
        } else {
            EuthopiarLiquidGlassTokens.backdropBaseFill(isAmoled)
        }

        Box(
            modifier = modifier
                .clip(shape)
                .then(
                    PaddedLiquidBackdropElement(
                        controller = backdropController!!,
                        shape = shape,
                        cornerRadiusPx = cornerPx,
                        paddingPx = paddingPx,
                        refractionHeightPx = refractionHeightPx,
                        refractionAmountPx = refractionAmountPx,
                        preBlurPx = preBlurPx,
                        interiorBlurPx = interiorBlurPx,
                        chromaticAberration = dispersion,
                        depthEffect = spec.depthEffect,
                        lensCenter = lensCenterNormalized,
                        surfaceTint = surfaceTint,
                        highlightAlpha = highlightAlpha,
                        strokeWidthPx = strokeWidthPx,
                        strokeBlurPx = strokeBlurPx,
                        backgroundFill = backgroundFill,
                        isHeaderBar = isHeaderBar
                    )
                )
        )
    } else {
        val canHaze = uiBlurEnabled && !isLowEnd && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hazeState != null
        Box(
            modifier = modifier
                .clip(shape)
                .then(
                    if (canHaze) {
                        Modifier.hazeEffect(state = hazeState!!) {
                            backgroundColor = EuthopiarGlassTokens.backdropBaseColor(isAmoled)
                            blurRadius = if (isHeaderBar) {
                                EuthopiarLiquidGlassTokens.CrystalBlurRadius
                            } else {
                                EuthopiarLiquidGlassTokens.OverlayCrystalBlurRadius
                            }
                            tints = if (isHeaderBar) {
                                listOf(HazeTint(EuthopiarHeaderLiquidTokens.glazeFill(isAmoled)))
                            } else {
                                EuthopiarLiquidGlassTokens.crystalHazeTints(
                                    isAmoled = isAmoled,
                                    variant = LiquidGlassVariant.DARK_CRYSTAL
                                )
                            }
                            noiseFactor = EuthopiarLiquidGlassTokens.CrystalNoiseFactor
                            fallbackTint = HazeTint(fallbackColor)
                        }
                    } else {
                        Modifier.background(fallbackColor, shape)
                    }
                )
                .then(
                    if (isHeaderBar) {
                        Modifier.headerBottomEdgeIllumination(
                            glowColor = EuthopiarHeaderHazeTokens.BottomGlowColor,
                            glowAlpha = EuthopiarHeaderHazeTokens.BottomGlowAlpha,
                            glowHeight = EuthopiarHeaderHazeTokens.BottomGlowHeight,
                            rimBrush = EuthopiarHeaderHazeTokens.bottomRimBrush(isAmoled),
                            rimWidth = EuthopiarHeaderHazeTokens.BottomRimWidth
                        )
                    } else {
                        Modifier.liquidGlassButtonEdgeOverlay(
                            shape = shape,
                            isAmoled = isAmoled
                        )
                    }
                )
        )
    }
}

/**
 * Safe non-nested Apple Liquid Glass / Frosted Glass surface modifier for buttons and pills inside screens
 * (such as Hero Play/Details/Watchlist & Header circular actions). Uses Haze backdrop without nested
 * `GraphicsLayer.record` calls, paired with crisp Liquid Glass or Apple Frosted edge lighting and
 * white-tinted button feedback.
 */
@Composable
fun Modifier.adaptiveGlassSurface(
    shape: Shape,
    cornerRadius: Dp,
    hazeState: HazeState?,
    appleHazeMaterial: EuthopiarGlassTokens.AppleHazeMaterial = EuthopiarGlassTokens.AppleHazeMaterial.THIN,
    pressProgress: Float = 0f,
    isAmoled: Boolean = LocalAmoledMode.current,
    variant: LiquidGlassVariant = LiquidGlassVariant.DARK_CRYSTAL,
    touchPointNormalized: Offset = Offset(0.5f, 0.5f)
): Modifier {
    val glassStyle = LocalGlassStyle.current
    val context = LocalContext.current
    val uiBlurEnabled = LocalUiBlurEnabled.current
    val isLowEnd = remember(context) { context.isLowEndHardware() }
    val canBlur = uiBlurEnabled && !isLowEnd && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hazeState != null
    val activePress = pressProgress.coerceIn(0f, 1f)

    val fallbackColor = when (variant) {
        LiquidGlassVariant.PROMINENT_LIGHT -> Color.White.copy(alpha = 0.88f + 0.10f * activePress)
        LiquidGlassVariant.DARK_CRYSTAL -> GlassDefaults.navbarFallback(isAmoled)
    }

    if (glassStyle == GlassStyle.LIQUID) {
        return this
            .clip(shape)
            .then(
                if (canBlur) {
                    Modifier.hazeEffect(state = hazeState!!) {
                        backgroundColor = EuthopiarGlassTokens.backdropBaseColor(isAmoled)
                        blurRadius = EuthopiarLiquidGlassTokens.CrystalBlurRadius
                        tints = EuthopiarLiquidGlassTokens.crystalHazeTints(
                            isAmoled = isAmoled,
                            variant = variant,
                            pressProgress = activePress
                        )
                        noiseFactor = EuthopiarLiquidGlassTokens.CrystalNoiseFactor
                        fallbackTint = HazeTint(fallbackColor)
                    }
                } else {
                    Modifier.background(fallbackColor, shape)
                }
            )
            .liquidGlassButtonEdgeOverlay(
                shape = shape,
                isAmoled = isAmoled,
                variant = variant,
                pressProgress = activePress,
                touchNormalized = touchPointNormalized
            )
    }

    return this
        .clip(shape)
        .then(
            if (canBlur) {
                Modifier.hazeEffect(state = hazeState!!) {
                    backgroundColor = EuthopiarGlassTokens.backdropBaseColor(isAmoled)
                    blurRadius = EuthopiarGlassTokens.AppleFrostBlurRadius
                    tints = when (variant) {
                        LiquidGlassVariant.PROMINENT_LIGHT -> listOf(
                            HazeTint(Color.White.copy(alpha = 0.88f + 0.10f * activePress))
                        )
                        LiquidGlassVariant.DARK_CRYSTAL -> EuthopiarGlassTokens.appleDarkTints(appleHazeMaterial, isAmoled)
                    }
                    noiseFactor = EuthopiarGlassTokens.AppleFrostNoiseFactor
                    fallbackTint = HazeTint(fallbackColor)
                }
            } else {
                Modifier.background(fallbackColor, shape)
            }
        )
        .appleFrostedEdgeIllumination(
            shape = shape,
            isAmoled = isAmoled,
            borderWidth = 0.85.dp,
            showBodySheen = false,
            showInnerTopGlow = canBlur,
            pressProgress = activePress,
            touchNormalized = touchPointNormalized
        )
}
