package com.jalankita.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jalankita.app.core.data.CaptchaChallenge
import com.jalankita.app.ui.theme.BrandBlue
import com.jalankita.app.ui.theme.DeltaJalanTypography
import com.jalankita.app.ui.theme.DividerLine
import com.jalankita.app.ui.theme.ErrorRed
import com.jalankita.app.ui.theme.TextDark
import com.jalankita.app.ui.theme.TextMuted

/**
 * Kartu Simple Captcha: gambar soal (PNG dari backend), input jawaban numerik,
 * dan tombol muat soal baru.
 *
 * Pengganti Google reCAPTCHA v3 — tidak butuh WebView/script pihak ketiga,
 * jalan offline-siap, dan cukup diketik 1–2 digit di lapangan.
 *
 * Stateless: seluruh state (challenge, jawaban, loading) dipegang ViewModel
 * layar, sehingga bisa diuji tanpa emulator.
 */
@Composable
fun SimpleCaptchaCard(
    challenge: CaptchaChallenge?,
    answer: String,
    onAnswerChange: (String) -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    error: String? = null,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, DividerLine, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Verifikasi keamanan",
                style = DeltaJalanTypography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextDark,
            )
            TextButton(
                onClick = onReload,
                enabled = enabled && !loading,
            ) {
                Text(
                    text = if (loading) "Memuat…" else "Soal baru",
                    style = DeltaJalanTypography.labelSmall,
                    color = if (enabled && !loading) BrandBlue else TextMuted,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 196.dp, height = 56.dp)
                    .border(1.dp, DividerLine, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = remember(challenge?.token) {
                    challenge?.pngBytes()?.let { bytes ->
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }
                }
                when {
                    loading -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = BrandBlue,
                    )
                    bitmap != null -> Image(
                        bitmap = bitmap,
                        contentDescription = "Soal verifikasi keamanan",
                        modifier = Modifier.padding(4.dp),
                    )
                    else -> TextButton(onClick = onReload, enabled = enabled) {
                        Text(
                            text = "Muat soal",
                            style = DeltaJalanTypography.labelSmall,
                            color = BrandBlue,
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            BrandTextField(
                value = answer,
                onValueChange = { raw ->
                    // Hanya digit (dan tanda minus) — server juga menolak format
                    // lain sebagai jawaban salah, jadi saring di sini.
                    onAnswerChange(raw.filter { it.isDigit() || it == '-' }.take(4))
                },
                placeholder = "Jawaban",
                modifier = Modifier.width(96.dp),
                enabled = enabled && !loading && challenge != null,
                isError = error != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = error ?: "Ketik hasil hitungan pada gambar. Berlaku sekali pakai.",
            style = DeltaJalanTypography.labelSmall,
            color = if (error != null) ErrorRed else TextMuted,
            textAlign = TextAlign.Start,
        )
    }
}

/** Placeholder kartu saat soal belum tersedia (mis. gagal memuat). */
@Composable
fun SimpleCaptchaPlaceholder(
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
    message: String = "Verifikasi keamanan tidak dapat dimuat.",
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, DividerLine, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Text(
            text = message,
            style = DeltaJalanTypography.labelSmall,
            color = ErrorRed,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onReload) {
            Text(
                text = "Muat ulang soal",
                style = DeltaJalanTypography.labelSmall,
                color = BrandBlue,
            )
        }
    }
}
