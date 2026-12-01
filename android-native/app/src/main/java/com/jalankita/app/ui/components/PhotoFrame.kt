package com.jalankita.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter

/**
 * Bingkai foto yang **mengikuti rasio asli foto**, bukan tinggi tetap.
 *
 * Kenapa ada: layar review supervisor dulu memaksa foto ke `height(140.dp)`
 * dengan `ContentScale.Crop`. Foto potret (3:4) jadi hanya menampilkan potongan
 * tengah yang terlihat "dipendekkan/terdistorsi", sementara foto lanskap
 * kehilangan sisi kiri-kanannya. Tinggi container sekarang dihitung dari
 * `intrinsicSize` foto, sehingga:
 *
 *  - tidak ada peregangan (tidak memakai `ContentScale.FillBounds`);
 *  - tidak ada pemotongan (Crop hanya dipakai saat tinggi dipangkas batas);
 *  - `maxTinggi` menjaga foto potret sangat panjang tidak mendominasi layar —
 *    dalam kasus itu foto di-`Fit` (letterbox di latar), tetap utuh.
 *
 * Selama gambar dimuat/gagal rasio default 4:3 dipakai agar tata letak tidak
 * melompat; latar `latar` menutupi area kosong.
 *
 * @param model URL/path foto (boleh hasil `ImageUrl.resolve`).
 * @param minTinggi tinggi minimum agar foto "pendek" tetap nyaman dilihat.
 * @param maxTinggi batas atas tinggi; lebih dari itu foto di-Fit, bukan dipotong.
 * @param onClick aksi ketuk (mis. buka penampil layar penuh).
 */
@Composable
fun PhotoFrame(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    latar: Color = Color(0xFFE8F0FA),
    minTinggi: Dp = 120.dp,
    maxTinggi: Dp = 320.dp,
    onClick: (() -> Unit)? = null,
) {
    val painter = rememberAsyncImagePainter(model)

    // Rasio asli dari ukuran intrinsik; fallback 4:3 selama memuat/gagal.
    val intrinsik = painter.intrinsicSize
    val rasioMentah = if (intrinsik.isSpecified && intrinsik.height > 0f) {
        intrinsik.width / intrinsik.height
    } else {
        DefaultRatio
    }
    val rasio = rasioMentah.takeIf { it.isFinite() && it > 0f }?.coerceIn(MinRatio, MaxRatio) ?: DefaultRatio

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // maxWidth berasal dari constraint; rasio menentukan tinggi wajar.
        val tinggi = (maxWidth / rasio).coerceIn(minTinggi, maxTinggi)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(tinggi)
                .clip(shape)
                .background(latar)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painter,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Rasio cadangan saat ukuran foto belum diketahui. */
private const val DefaultRatio = 4f / 3f

/** Batas bawah rasio (foto potret sangat tinggi) dan batas atas (panorama). */
private const val MinRatio = 0.5f
private const val MaxRatio = 3.5f
