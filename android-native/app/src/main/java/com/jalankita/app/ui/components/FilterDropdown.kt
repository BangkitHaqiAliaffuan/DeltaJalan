package com.jalankita.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jalankita.app.ui.theme.BrandBlue
import com.jalankita.app.ui.theme.TextDark
import com.jalankita.app.ui.theme.TextMuted

/** Satu opsi filter. [count] opsional → ditampilkan di kanan label. */
data class FilterOption(val key: String, val label: String, val count: Int? = null)

/**
 * Filter berbentuk **dropdown** (bukan deretan chip).
 *
 * Dipakai halaman supervisor: deretan chip sebelumnya harus digeser di layar
 * 360 dp dan tidak memuat opsi "Selesai". Satu tombol selebar layar lebih
 * ringkas, label aktif selalu terbaca, dan jumlah per opsi tetap terlihat.
 *
 * Pola implementasi mengikuti `feature/lapor/components/KecamatanDropdown.kt`:
 * `DropdownMenu` Material 3 dan **tanpa** LazyColumn di dalamnya (menu M3 sudah
 * bisa digulir sendiri; lazy bersarang membuat tinggi tak terhingga → crash).
 */
@Composable
fun FilterDropdown(
    judul: String,
    opsi: List<FilterOption>,
    terpilih: String,
    onPilih: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var terbuka by remember { mutableStateOf(false) }
    val aktif = opsi.firstOrNull { it.key == terpilih } ?: opsi.firstOrNull()
    val teksAktif = aktif?.let { opsi ->
        if (opsi.count != null) "${opsi.label} (${opsi.count})" else opsi.label
    } ?: "-"
    val shape = RoundedCornerShape(10.dp)

    Box(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(Color.White)
                .border(1.dp, Color(0xFFE2E8F0), shape)
                .clickable(role = Role.Button) { terbuka = true }
                .semantics { contentDescription = "$judul: $teksAktif" }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = judul,
                color = TextMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = teksAktif,
                color = TextDark,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                AppIcon.ChevronDown,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(18.dp),
            )
        }

        DropdownMenu(
            expanded = terbuka,
            onDismissRequest = { terbuka = false },
            modifier = Modifier.heightIn(max = 320.dp).background(Color.White),
        ) {
            opsi.forEach { item ->
                val dipilih = item.key == terpilih
                DropdownMenuItem(
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = item.label,
                                color = if (dipilih) BrandBlue else TextDark,
                                fontSize = 13.sp,
                                fontWeight = if (dipilih) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.count != null) {
                                Text(
                                    text = item.count.toString(),
                                    color = TextMuted,
                                    fontSize = 12.sp,
                                )
                            }
                            if (dipilih) {
                                Icon(
                                    AppIcon.CheckCircle,
                                    contentDescription = "Dipilih",
                                    tint = BrandBlue,
                                    modifier = Modifier.size(16.dp),
                                )
                            } else {
                                Spacer(Modifier.size(16.dp))
                            }
                        }
                    },
                    onClick = {
                        terbuka = false
                        onPilih(item.key)
                    },
                )
            }
        }
    }
}
