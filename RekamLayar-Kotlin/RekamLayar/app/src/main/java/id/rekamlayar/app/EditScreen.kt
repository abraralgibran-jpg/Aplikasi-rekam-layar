package id.rekamlayar.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tab Edit: cukup pilih video. Alat edit ada di dalam editor (EditorScreen), bukan di sini.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun EditScreen(refresh: Int, toast: (String) -> Unit, onEdit: (Item) -> Unit) {
    val ctx = LocalContext.current
    var vids by remember { mutableStateOf(emptyList<Item>()) }
    LaunchedEffect(refresh) {
        vids = withContext(Dispatchers.IO) { MediaRepo.list(ctx, Kind.VIDEO) }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            "Edit", Modifier.padding(top = 20.dp, bottom = 16.dp),
            fontSize = 28.sp, fontWeight = FontWeight.Bold, color = pal.fg,
        )
        if (vids.isEmpty()) {
            Text(
                "Belum ada video. Tekan tombol + untuk merekam.",
                Modifier.fillMaxWidth().padding(vertical = 24.dp), color = pal.mut,
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = LocalNavInset.current),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                gridItems(vids, key = { it.uri.toString() }) { m -> VideoCell(m) { onEdit(m) } }
            }
        }
    }
}
