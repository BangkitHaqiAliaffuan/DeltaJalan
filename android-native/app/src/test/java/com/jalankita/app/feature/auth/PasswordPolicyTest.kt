package com.jalankita.app.feature.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Kontrak klien untuk kebijakan kata sandi (cermin App\Rules\PasswordPolicy).
 * Murni JVM — tidak butuh emulator maupun jaringan.
 */
class PasswordPolicyTest {

    @Test
    fun `kata sandi kuat diterima`() {
        assertNull(PasswordPolicy.evaluate("Kucing#Oren2026"))
    }

    @Test
    fun `minimal 12 karakter`() {
        assertNotNull(PasswordPolicy.evaluate("Kucing#2026"))
        assertNull(PasswordPolicy.evaluate("Kucing#Oren26"))
    }

    @Test
    fun `maksimal 72 byte`() {
        val panjang = "Aa#1".repeat(20) // 80 byte
        val pesan = PasswordPolicy.evaluate(panjang)
        assertNotNull(pesan)
        assertEquals(true, pesan!!.contains("72 byte"))
    }

    @Test
    fun `setiap kelas karakter wajib ada`() {
        assertNotNull(PasswordPolicy.evaluate("kucing#oren2026")) // tanpa huruf besar
        assertNotNull(PasswordPolicy.evaluate("KUCING#OREN2026")) // tanpa huruf kecil
        assertNotNull(PasswordPolicy.evaluate("KucingOrenTebal")) // tanpa angka & simbol
        assertNotNull(PasswordPolicy.evaluate("KucingOren2026")) // tanpa simbol
    }

    @Test
    fun `spasi di tepi dan karakter kontrol ditolak`() {
        assertNotNull(PasswordPolicy.evaluate(" Kucing#Oren2026"))
        assertNotNull(PasswordPolicy.evaluate("Kucing#Oren2026 "))
        assertNotNull(PasswordPolicy.evaluate("Kucing#Oren\t2026"))
    }

    @Test
    fun `tidak boleh memuat nama atau email`() {
        assertNotNull(PasswordPolicy.evaluate("Budi#Santoso2026", email = "budi.santoso@example.com"))
        assertNotNull(PasswordPolicy.evaluate("Kucing#Oren2026", email = "kucing.oren@example.com"))
        assertNotNull(PasswordPolicy.evaluate("Oren#Kucing2026", name = "Oren Wijaya"))
        assertNull(PasswordPolicy.evaluate("Kucing#Oren2026", email = "a@b.c", name = "Al"))
    }

    @Test
    fun `kata sandi umum ditolak`() {
        assertNotNull(PasswordPolicy.evaluate("Deltajalan123"))
        assertNotNull(PasswordPolicy.evaluate("password1234"))
    }
}
