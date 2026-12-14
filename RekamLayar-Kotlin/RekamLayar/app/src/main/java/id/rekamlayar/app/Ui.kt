package id.rekamlayar.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Cardy(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .shadow(2.dp, RoundedCornerShape(24.dp), clip = false)
            .clip(RoundedCornerShape(24.dp))
            .background(pal.card),
        content = content,
    )
}

@Composable
fun RoundIcon(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(pal.gray).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, Modifier.size(22.dp), tint = pal.fg) }
}

@Composable
fun RadioDot(on: Boolean) {
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .then(if (on) Modifier.background(Accent) else Modifier.border(2.dp, pal.mut.copy(alpha = 0.5f), CircleShape)),
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = Color.White) }
}

@Composable
fun MiniSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier
            .size(44.dp, 26.dp)
            .clip(CircleShape)
            .background(if (on) Accent else pal.mut.copy(alpha = 0.4f))
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .align(if (on) Alignment.CenterEnd else Alignment.CenterStart)
                .size(20.dp).clip(CircleShape).background(Color.White),
        )
    }
}

/** Baris di kartu "Kualitas / Rekam Audio" pada tab Rekam. */
@Composable
fun OptRow(icon: ImageVector, title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(30.dp), tint = pal.mut)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = pal.fg)
            Text(value, fontSize = 14.sp, color = pal.mut)
        }
        Icon(Icons.Filled.ArrowDropDown, null, tint = pal.fg)
    }
}

/** Baris di tab Pengaturan. Tanpa onClick = hanya judul (tanpa panah). */
@Composable
fun SetRow(icon: ImageVector, title: String, value: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 4.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(28.dp), tint = pal.fg)
        Spacer(Modifier.width(18.dp))
        Text(title, Modifier.weight(1f), fontSize = 17.sp, color = pal.fg)
        if (value != null) Text(value, fontSize = 15.sp, color = pal.mut)
        if (onClick != null) Icon(Icons.Filled.ChevronRight, null, tint = pal.mut)
    }
}

@Composable
fun NavBar(tab: Int, onTab: (Int) -> Unit) {
    val items = listOf(
        Triple("Koleksi", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
        Triple("Rekam", Icons.Filled.Videocam, Icons.Outlined.Videocam),
        Triple("Pengaturan", Icons.Filled.Settings, Icons.Outlined.Settings),
    )
    Row(
        Modifier.fillMaxWidth().background(pal.bg).navigationBarsPadding().padding(top = 8.dp, bottom = 6.dp),
    ) {
        items.forEachIndexed { i, (label, on, off) ->
            val sel = i == tab
            Column(
                Modifier
                    .weight(1f)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onTab(i) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(if (sel) on else off, label, Modifier.size(26.dp), tint = if (sel) pal.fg else pal.mut)
                Spacer(Modifier.height(4.dp))
                Text(
                    label, fontSize = 12.5.sp,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                    color = if (sel) pal.fg else pal.mut,
                )
            }
        }
    }
}
