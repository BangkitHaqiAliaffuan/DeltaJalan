package com.jalankita.app.feature.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import com.jalankita.app.ui.components.BrandBackground
import com.jalankita.app.ui.components.BrandCard
import com.jalankita.app.ui.components.BrandFooter
import com.jalankita.app.ui.components.BrandPrimaryButton
import com.jalankita.app.ui.components.BrandTextField
import com.jalankita.app.ui.components.CardHeader
import com.jalankita.app.ui.components.ErrorBox
import com.jalankita.app.ui.components.FieldLabel
import com.jalankita.app.ui.components.InfoBox
import com.jalankita.app.ui.components.SuccessBox
import com.jalankita.app.ui.theme.BrandBlue
import com.jalankita.app.ui.theme.DeltaJalanTypography
import com.jalankita.app.ui.theme.TextMuted

/**
 * Layar "Lupa kata sandi" warga — reset lewat kode 6 digit yang dikirim ke email.
 *
 * Tiga langkah dalam satu layar (tanpa route terpisah): EMAIL → CODE → DONE.
 * Kode tidak pernah disimpan di sisi klien setelah berhasil; state rahasia
 * dibersihkan oleh `AuthViewModel.submitPasswordReset()`.
 *
 * Kontrak server: `POST /api/auth/password/forgot` selalu membalas generik
 * (tidak membocorkan apakah email terdaftar) dan `POST /api/auth/password/reset`
 * mencabut seluruh token lama setelah kata sandi diganti.
 */
@Composable
fun ForgotPasswordScreen(
    vm: AuthViewModel,
    onBackToLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val anim by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(durationMillis = 600),
        label = "forgotAnim",
    )

    BrandBackground(modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(16.dp)
                .graphicsLayer {
                    alpha = anim
                    translationY = (1f - anim) * 24.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BrandCard {
                CardHeader(
                    title = "Lupa Kata Sandi",
                    subtitle = "Akun warga DeltaJalan",
                )

                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 32.dp, end = 32.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    vm.forgotError?.let { ErrorBox(it) }

                    when (vm.forgotStage) {
                        ForgotStage.EMAIL -> EmailStep(vm)
                        ForgotStage.CODE -> CodeStep(vm)
                        ForgotStage.DONE -> {
                            vm.forgotInfo?.let { SuccessBox(it) }
                            BrandPrimaryButton(
                                text = "Kembali ke Login",
                                onClick = {
                                    vm.resetForgotState()
                                    onBackToLogin()
                                },
                            )
                        }
                    }
                }

                Box(
                    Modifier.fillMaxWidth().padding(bottom = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val label = if (vm.forgotStage == ForgotStage.EMAIL) {
                        "Ingat kata sandi? Masuk"
                    } else {
                        "Kembali ke Login"
                    }
                    androidx.compose.material3.Text(
                        text = label,
                        color = BrandBlue,
                        style = DeltaJalanTypography.labelSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .widthIn(max = 280.dp)
                            .clickable {
                                vm.resetForgotState()
                                onBackToLogin()
                            },
                    )
                }
            }

            BrandFooter()
        }
    }
}

@Composable
private fun EmailStep(vm: AuthViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel("Email terdaftar")
        BrandTextField(
            value = vm.forgotEmail,
            onValueChange = vm::onForgotEmailChange,
            placeholder = "nama@email.com",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            enabled = !vm.forgotBusy,
        )
    }

    androidx.compose.material3.Text(
        "Kami akan mengirim kode 6 digit ke email ini. Kode berlaku 15 menit.",
        color = TextMuted,
        style = DeltaJalanTypography.labelSmall,
    )

    BrandPrimaryButton(
        text = "Kirim Kode",
        onClick = vm::requestResetCode,
        loading = vm.forgotBusy,
        loadingText = "Mengirim...",
    )
}

@Composable
private fun CodeStep(vm: AuthViewModel) {
    vm.forgotInfo?.let { InfoBox(it) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel("Kode 6 digit")
        BrandTextField(
            value = vm.forgotCode,
            onValueChange = vm::onForgotCodeChange,
            placeholder = "______",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            enabled = !vm.forgotBusy,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel("Kata sandi baru")
        BrandTextField(
            value = vm.forgotPassword,
            onValueChange = vm::onForgotPasswordChange,
            placeholder = "Min. 12: huruf besar, kecil, angka, simbol",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            enabled = !vm.forgotBusy,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel("Ulangi kata sandi baru")
        BrandTextField(
            value = vm.forgotPasswordConfirmation,
            onValueChange = vm::onForgotPasswordConfirmChange,
            placeholder = "Ulangi kata sandi",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            enabled = !vm.forgotBusy,
        )
    }

    BrandPrimaryButton(
        text = "Simpan Kata Sandi",
        onClick = vm::submitPasswordReset,
        loading = vm.forgotBusy,
        loadingText = "Menyimpan...",
    )

    val cooldown = vm.forgotCooldown
    androidx.compose.material3.Text(
        text = if (cooldown > 0) "Minta kode lagi dalam ${cooldown} detik" else "Tidak menerima kode? Minta lagi",
        color = if (cooldown > 0) TextMuted else BrandBlue,
        style = DeltaJalanTypography.labelSmall,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = cooldown == 0 && !vm.forgotBusy) { vm.requestResetCode() },
    )
}
