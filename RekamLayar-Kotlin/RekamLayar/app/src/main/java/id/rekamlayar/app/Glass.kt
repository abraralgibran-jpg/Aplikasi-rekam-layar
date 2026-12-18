package id.rekamlayar.app

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Lapisan yang berisi isi layar; dipakai kaca untuk mengambil gambar latar yang diburamkan. */
val LocalBackdrop = compositionLocalOf<GraphicsLayer?> { null }

/** Tinggi ruang di bawah yang tertutup navbar kaca (supaya daftar bisa digulir di bawahnya tanpa terpotong). */
val LocalNavInset = compositionLocalOf { 96.dp }

/** Rekam isi composable ke [layer] lalu gambar seperti biasa. Taruh SEBELUM background agar latar ikut terekam. */
fun Modifier.recordBackdrop(layer: GraphicsLayer): Modifier = this.drawWithContent {
    layer.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
        this@drawWithContent.drawContent()
    }
    drawLayer(layer)
}

/** Mengecil sedikit saat ditekan (pegas), memberi kesan "cairan". */
@Composable
fun Modifier.pressScale(src: MutableInteractionSource, to: Float = 0.9f): Modifier {
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(
        if (pressed) to else 1f,
        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    return this.graphicsLayer {
        scaleX = s
        scaleY = s
    }
}

private val blurSupported: Boolean get() = Build.VERSION.SDK_INT >= 31

/**
 * Efek "liquid glass": isi di dekat tepi kaca dibengkokkan seperti lensa (refraksi) dengan sedikit
 * pemisahan warna, lalu diburamkan ringan dan dibuat lebih hidup warnanya.
 * Refraksi (AGSL) butuh Android 13+; Android 12 hanya blur + warna; di bawahnya blur biasa / warna pekat.
 */
private object LiquidFx {
    private const val AGSL = """
uniform shader content;
uniform float2 uSize;
uniform float uRadius;
uniform float uBand;
uniform float uStrength;

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
}

half4 main(float2 coord) {
    float2 b = uSize * 0.5;
    float2 p = coord - b;
    float d = sdRoundRect(p, b, uRadius);
    float t = clamp(-d / uBand, 0.0, 1.0);
    float k = uStrength * pow(1.0 - t, 2.0);
    float2 g = float2(
        sdRoundRect(p + float2(1.0, 0.0), b, uRadius) - sdRoundRect(p - float2(1.0, 0.0), b, uRadius),
        sdRoundRect(p + float2(0.0, 1.0), b, uRadius) - sdRoundRect(p - float2(0.0, 1.0), b, uRadius)
    );
    float l = length(g);
    float2 n = l > 0.0001 ? g / l : float2(0.0);
    float2 lo = float2(0.5);
    float2 hi = uSize - float2(0.5);
    half4 cr = content.eval(clamp(coord - n * k, lo, hi));
    half4 cg = content.eval(clamp(coord - n * k * 0.92, lo, hi));
    half4 cb = content.eval(clamp(coord - n * k * 0.84, lo, hi));
    return half4(cr.r, cg.g, cb.b, 1.0);
}
"""

    fun newShader(): Any? = runCatching { android.graphics.RuntimeShader(AGSL) }.getOrNull()

    fun effect(
        shader: Any, w: Float, h: Float, corner: Float, band: Float, strength: Float, blurPx: Float,
    ): androidx.compose.ui.graphics.RenderEffect {
        val s = shader as android.graphics.RuntimeShader
        s.setFloatUniform("uSize", w, h)
        s.setFloatUniform("uRadius", corner)
        s.setFloatUniform("uBand", band)
        s.setFloatUniform("uStrength", strength)
        val refr = android.graphics.RenderEffect.createRuntimeShaderEffect(s, "content")
        return vivid(android.graphics.RenderEffect.createChainEffect(blurFx(blurPx), refr)).asComposeRenderEffect()
    }

    fun soft(blurPx: Float): androidx.compose.ui.graphics.RenderEffect =
        vivid(blurFx(blurPx)).asComposeRenderEffect()

    private fun blurFx(r: Float) =
        android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP)

    private fun vivid(inner: android.graphics.RenderEffect): android.graphics.RenderEffect {
        val cm = android.graphics.ColorMatrix().apply { setSaturation(1.5f) }
        return android.graphics.RenderEffect.createChainEffect(
            android.graphics.RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(cm)),
            inner,
        )
    }
}

/**
 * Permukaan "liquid glass": latar belakang diburamkan (Android 12+), diberi warna tipis,
 * kilau di sisi atas, dan tepi bergradasi terang. Di Android 10-11 (tanpa blur) memakai warna lebih pekat.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(32.dp),
    blur: Dp = 14.dp, // lebih ringan di GPU = gulir lebih mulus
    liquid: Boolean = false, // refraksi tepi ala liquid glass (navbar)
    corner: Dp = 32.dp, // radius sudut, dipakai efek refraksi
    content: @Composable BoxScope.() -> Unit,
) {
    val layer = LocalBackdrop.current
    val dark = pal.bg.luminance() < 0.5f
    val blurred = layer != null && blurSupported
    var origin by remember { mutableStateOf(Offset.Zero) }
    val agsl = remember(liquid) { if (liquid && Build.VERSION.SDK_INT >= 33) LiquidFx.newShader() else null }
    val ta = if (liquid) 0.40f else 0.52f // kaca cair lebih bening supaya bengkokan isi terlihat
    val tint = when {
        blurred && dark -> Color(0xFF2B2726).copy(alpha = ta)
        blurred -> Color.White.copy(alpha = ta)
        dark -> Color(0xFF2B2726).copy(alpha = 0.95f)
        else -> Color.White.copy(alpha = 0.94f)
    }
    Box(
        modifier
            .onGloballyPositioned { origin = it.positionInRoot() }
            .shadow(
                18.dp, shape, clip = false,
                ambientColor = Color.Black.copy(alpha = 0.20f), spotColor = Color.Black.copy(alpha = 0.32f),
            )
            .clip(shape),
    ) {
        if (blurred && layer != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val r = blur.toPx()
                        val fx: androidx.compose.ui.graphics.RenderEffect? = when {
                            liquid && Build.VERSION.SDK_INT >= 33 && agsl != null -> runCatching {
                                LiquidFx.effect(agsl, size.width, size.height, corner.toPx(), 24.dp.toPx(), 16.dp.toPx(), r)
                            }.getOrNull()
                            liquid && Build.VERSION.SDK_INT >= 31 -> runCatching { LiquidFx.soft(r) }.getOrNull()
                            else -> null
                        }
                        renderEffect = fx ?: BlurEffect(r, r, TileMode.Clamp)
                        clip = true
                    }
                    .drawBehind {
                        translate(-origin.x, -origin.y) { drawLayer(layer) }
                    },
            )
        }
        Box(Modifier.matchParentSize().background(tint))
        // kilau dari atas, seperti cahaya yang jatuh di permukaan kaca
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color.White.copy(alpha = if (dark) 0.10f else 0.35f),
                        0.55f to Color.Transparent,
                    ),
                ),
            ),
        )
        Box(
            Modifier.matchParentSize()
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.40f else 0.95f),
                            Color.White.copy(alpha = 0.06f),
                            Color.White.copy(alpha = if (dark) 0.22f else 0.60f),
                        ),
                    ),
                    shape,
                ),
        )
        content()
    }
}

private class NavSlot(val label: String, val off: androidx.compose.ui.graphics.vector.ImageVector, val on: androidx.compose.ui.graphics.vector.ImageVector)

/**
 * Navbar kaca 5 slot: Video, Edit, (+) Rekam, Profil, Setting.
 * Indeks tab: 0 Video, 1 Edit, 2 (+) tombol aksi (bukan tab), 3 Profil, 4 Setting.
 */
@Composable
fun GlassNavBar(
    tab: Int,
    recording: Boolean,
    menuOpen: Boolean,
    onTab: (Int) -> Unit,
    onPlus: () -> Unit,
) {
    val slots = listOf(
        NavSlot("Video", Icons.Outlined.VideoLibrary, Icons.Filled.VideoLibrary),
        NavSlot("Edit", Icons.Outlined.Edit, Icons.Filled.Edit),
        NavSlot("", Icons.Outlined.Edit, Icons.Filled.Edit), // slot tengah dipakai tombol (+)
        NavSlot("Profil", Icons.Outlined.Person, Icons.Filled.Person),
        NavSlot("Setting", Icons.Outlined.Settings, Icons.Filled.Settings),
    )
    val dark = pal.bg.luminance() < 0.5f
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 10.dp)) {
        GlassSurface(Modifier.fillMaxWidth().height(70.dp), RoundedCornerShape(35.dp), blur = 9.dp, liquid = true, corner = 35.dp) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
                val slotW = maxWidth / 5
                val lensX by animateDpAsState(
                    slotW * tab,
                    spring(dampingRatio = 0.62f, stiffness = 380f),
                    label = "lens",
                )
                // "lensa" kaca yang meluncur ke tab terpilih
                if (tab != 2) {
                    Box(
                        Modifier
                            .offset(x = lensX)
                            .width(slotW)
                            .fillMaxHeight()
                            .padding(horizontal = 3.dp, vertical = 7.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(if (dark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.07f))
                            .border(
                                1.dp,
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = if (dark) 0.35f else 0.9f), Color.White.copy(alpha = 0.05f)),
                                ),
                                RoundedCornerShape(26.dp),
                            ),
                    )
                }
                Row(Modifier.fillMaxSize()) {
                    slots.forEachIndexed { i, s ->
                        val src = remember { MutableInteractionSource() }
                        if (i == 2) {
                            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                val rot by animateFloatAsState(
                                    if (menuOpen && !recording) 45f else 0f,
                                    spring(dampingRatio = 0.6f, stiffness = 300f),
                                    label = "plus",
                                )
                                Box(
                                    Modifier
                                        .size(54.dp)
                                        .pressScale(src, 0.88f)
                                        .shadow(10.dp, CircleShape, ambientColor = Accent, spotColor = Accent)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color(0xFFFF8A63), Accent, Color(0xFFD63A14)),
                                            ),
                                        )
                                        .border(
                                            1.dp,
                                            Brush.linearGradient(
                                                listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.10f)),
                                            ),
                                            CircleShape,
                                        )
                                        .clickable(interactionSource = src, indication = null, onClick = onPlus),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (recording) Icons.Filled.Stop else Icons.Filled.Add,
                                        if (recording) "Perekaman" else "Rekam",
                                        Modifier.size(30.dp).rotate(rot),
                                        tint = Color.White,
                                    )
                                }
                            }
                        } else {
                            val sel = i == tab
                            Column(
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .pressScale(src, 0.9f)
                                    .clickable(interactionSource = src, indication = null) { onTab(i) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                            ) {
                                Icon(
                                    if (sel) s.on else s.off, s.label, Modifier.size(28.dp),
                                    tint = if (sel) Accent else pal.mut,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
