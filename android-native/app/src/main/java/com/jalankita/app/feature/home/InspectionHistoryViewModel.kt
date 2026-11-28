package com.jalankita.app.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jalankita.app.core.data.DashboardResult
import com.jalankita.app.core.data.InspectionRepository
import com.jalankita.app.core.data.UnauthorizedException
import com.jalankita.app.core.network.InspectionAssignmentDto
import com.jalankita.app.core.network.InspectionTaskPage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * Riwayat inspeksi petugas — daftar tugas yang SUDAH dikirim.
 *
 * Dipisah dari [InspectionViewModel] karena sumbernya beda lingkup
 * (`status=submitted`) dan punya paginasi sendiri: menggabungkannya ke
 * [InspectionViewModel] membuat daftar tugas aktif dan riwayat saling menimpa.
 *
 * Detail hasil inspeksi diambil lewat endpoint assignment yang sama
 * (`GET /inspection-tasks/{id}`) — server sudah mengizinkan petugas membuka
 * assignment berstatus `submitted` selama satu tim.
 */
@HiltViewModel
class InspectionHistoryViewModel @Inject constructor(
    private val repository: InspectionRepository,
) : ViewModel() {
    var items by mutableStateOf<List<InspectionAssignmentDto>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var sessionExpired by mutableStateOf(false)
        private set

    /** Halaman terakhir yang sudah dimuat; 0 = belum ada. */
    var page by mutableStateOf(0)
        private set
    var lastPage by mutableStateOf(1)
        private set
    var total by mutableStateOf(0)
        private set

    val kosong: Boolean get() = items.isEmpty() && !loading && error == null
    val bisaMuatLagi: Boolean get() = page < lastPage && !loading && !loadingMore

    fun refresh() = muat(halaman = 1, tambah = false)

    fun muatLagi() {
        if (!bisaMuatLagi) return
        muat(halaman = page + 1, tambah = true)
    }

    private fun muat(halaman: Int, tambah: Boolean) {
        viewModelScope.launch {
            if (tambah) loadingMore = true else loading = true
            error = null
            try {
                when (val hasil = repository.getTasks(status = "submitted", page = halaman)) {
                    is DashboardResult.Success -> {
                        val data: InspectionTaskPage = hasil.data
                        // Saringan klien sebagai pengaman versi lama: bila server
                        // belum mengenal `status=submitted`, ia mengembalikan tugas
                        // AKTIF. Tanpa saringan ini, tugas yang belum diinspeksi
                        // akan tampil sebagai "riwayat".
                        val masuk = data.data.orEmpty().filter { it.status == "submitted" }
                        items = if (tambah) items + masuk else masuk
                        page = data.currentPage
                        lastPage = data.lastPage.coerceAtLeast(1)
                        total = data.total
                    }
                    is DashboardResult.Error -> error = hasil.message
                }
            } catch (_: UnauthorizedException) {
                sessionExpired = true
            } catch (e: Exception) {
                error = e.message ?: "Gagal memuat riwayat inspeksi."
            } finally {
                loading = false
                loadingMore = false
            }
        }
    }
}

/**
 * Detail satu hasil inspeksi untuk dibaca ulang (mode baca saja).
 *
 * Sengaja memakai model yang sama dengan form: server mengirim `result`
 * beserta `result.photos`, jadi angka ukur dan foto bukti yang dulu dikirim
 * petugas bisa ditampilkan apa adanya.
 */
@HiltViewModel
class InspectionHistoryDetailViewModel @Inject constructor(
    private val repository: InspectionRepository,
) : ViewModel() {
    var detail by mutableStateOf<InspectionAssignmentDto?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var sessionExpired by mutableStateOf(false)
        private set

    private var dimuat: String? = null

    fun load(assignmentId: String, force: Boolean = false) {
        if (!force && dimuat == assignmentId) return
        viewModelScope.launch {
            loading = true
            error = null
            try {
                when (val hasil = repository.getTask(assignmentId)) {
                    is DashboardResult.Success -> {
                        detail = hasil.data
                        dimuat = assignmentId
                    }
                    is DashboardResult.Error -> error = hasil.message
                }
            } catch (_: UnauthorizedException) {
                sessionExpired = true
            } catch (e: Exception) {
                error = e.message ?: "Gagal memuat hasil inspeksi."
            } finally {
                loading = false
            }
        }
    }
}
