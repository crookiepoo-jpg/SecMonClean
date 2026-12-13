package com.example.secmon.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Clean Vault: AES-256-GCM, hardware-Keystore-bound key (alias secmon_clean_v1).
 * Format is NEW vs old SecMon — export old Vault before installing over it.
 * Key does not survive factory reset/transfer; export is the backup.
 */
class Vault(ctx: Context) {
    private val dir = File(ctx.filesDir, "vault").apply { mkdirs() }
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry("secmon_clean_v1", null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder("secmon_clean_v1",
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return gen.generateKey()
    }
    fun put(name: String, text: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val blob = cipher.iv + cipher.doFinal(text.toByteArray())
        File(dir, name.replace(Regex("[^A-Za-z0-9._-]"), "_")).writeBytes(blob)
    }
    fun get(name: String): String? = runCatching {
        val blob = File(dir, name).readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        String(cipher.doFinal(blob.copyOfRange(12, blob.size)))
    }.getOrNull()
    fun list(): List<String> = dir.listFiles()?.map { it.name }?.sorted() ?: emptyList()
    fun delete(name: String) { File(dir, name).delete() }
    /** Export all entries as base64 lines (name:blob). Import reverses it. */
    fun exportAll(): String = list().joinToString("\n") { n ->
        "$n:" + Base64.encodeToString(File(dir, n).readBytes(), Base64.NO_WRAP)
    }
    fun importAll(data: String): Int {
        var n = 0
        data.lines().forEach { line ->
            val i = line.indexOf(':'); if (i > 0) runCatching {
                File(dir, line.take(i)).writeBytes(Base64.decode(line.substring(i + 1), Base64.NO_WRAP)); n++
            }
        }
        return n
    }
}
