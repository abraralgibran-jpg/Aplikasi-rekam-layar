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
 * Permukaan "liquid glass": latar belakang diburamkan (Android 12+), diberi warna tipis,
 * kilau di sisi atas, dan tepi bergradasi terang. Di Android 10-11 (tanpa blur) memakai warna lebih pekat.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(32.dp),
    blur: Dp = 14.dp, // lebih ringan di GPU = gulir lebih mulus
    content: @Composable BoxScope.() -> Unit,
) {
    val layer = LocalBackdrop.current
    val dark = pal.bg.luminance() < 0.5f
    val blurred = layer != null && blurSupported
    var origin by remember { mutableStateOf(Offset.Zero) }
    val tint = when {
        blurred && dark -> Color(0xFF2B2726).copy(alpha = 0.52f)
        blurred -> Color.White.copy(alpha = 0.52f)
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
                        renderEffect = BlurEffect(r, r, TileMode.Clamp)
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
        GlassSurface(Modifier.fillMaxWidth().height(70.dp), RoundedCornerShape(35.dp)) {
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
                                    if (sel) s.on else s.off, s.label, Modifier.size(25.dp),
                                    tint = if (sel) Accent else pal.mut,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    s.label, fontSize = 11.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (sel) Accent else pal.mut,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
