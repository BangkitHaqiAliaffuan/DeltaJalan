package com.jalankita.app.feature.warga

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jalankita.app.feature.auth.AuthViewModel
import com.jalankita.app.ui.components.AppIcon
import com.jalankita.app.ui.components.BrandTextField
import com.jalankita.app.ui.components.ErrorBox
import com.jalankita.app.ui.components.FieldErrorDetail
import com.jalankita.app.ui.components.FieldLabel
import com.jalankita.app.ui.components.JkDialog
import com.jalankita.app.ui.components.JkDialogSpacing
import com.jalankita.app.ui.theme.BrandBlue
import com.jalankita.app.ui.theme.TextDark
import com.jalankita.app.ui.theme.TextMuted
import com.jalankita.app.ui.theme.WarningAmber

/**
 * Dialog pelengkap nomor telepon untuk akun warga yang masuk lewat Google
 * (akun dibuat saat login tanpa nomor).
 *
 * Alasan dialog, bukan layar penuh: nomor bukan syarat login — ia hanya syarat
 * mengirim laporan (`ensure.warga.phone` di backend). Warga boleh melewatinya
 * dan mengisi kapan saja dari tab Profil.
 *
 * Sukses = `AuthViewModel.completePhone()` memperbarui sesi (`needs_phone`
 * jadi false); pemanggil menutup dialog lewat `LaunchedEffect(user.needsPhone)`.
 */
@Composable
fun PhoneCompletionDialog(
    vm: AuthViewModel,
    onDismiss: () -> Unit,
) {
    val busy = vm.onboardingBusy

    JkDialog(
        title = "Lengkapi Nomor Telepon",
        subtitle = "Dipakai petugas untuk menghubungi Anda soal laporan.",
        icon = AppIcon.Phone,
        onDismissRequest = { if (!busy) onDismiss() },
        primaryLabel = if (busy) "Menyimpan…" else "Simpan",
        primaryEnabled = !busy,
        onPrimary = vm::completePhone,
        secondaryLabel = "Nanti saja",
        onSecondary = { if (!busy) onDismiss() },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = JkDialogSpacing) {
            vm.onboardingError?.let { ErrorBox(it) }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel("No. Telepon")
                BrandTextField(
                    value = vm.onboardingPhone,
                    onValueChange = vm::onOnboardingPhoneChange,
                    placeholder = "08xxxxxxxxxx",
                    leadingIcon = AppIcon.Phone,
                    isError = vm.onboardingPhoneError != null,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { vm.completePhone() }),
                    modifier = Modifier.onFocusChanged {
                        if (!it.isFocused) vm.validateOnboardingPhoneOnBlur()
                    },
                )
                vm.onboardingPhoneError?.let { FieldErrorDetail(it, AppIcon.Error) }
            }

            Text(
                "Hanya nomor Indonesia, contoh 081234567890.",
                color = TextMuted,
                fontSize = 11.sp,
            )
        }
    }
}

/**
 * Penanda halus di Beranda: nomor telepon belum ada, jadi laporan belum bisa
 * dikirim. Dapat ditutup — login tidak boleh terasa dipaksa.
 */
@Composable
fun PhoneReminderBanner(
    onLengkapi: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFFFFFBEB))
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            AppIcon.Phone,
            contentDescription = null,
            tint = WarningAmber,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Nomor telepon belum diisi",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextDark,
            )
            Text(
                "Laporan belum bisa dikirim tanpa nomor.",
                fontSize = 11.sp,
                color = TextMuted,
            )
        }
        TextButton(onClick = onLengkapi) {
            Text("Isi", color = BrandBlue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        TextButton(onClick = onDismiss) {
            Text("Tutup", color = TextMuted, fontSize = 12.sp)
        }
    }
}
