package com.euthopiar.data.vpn

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts with a key that never leaves the device's secure storage. */
internal interface SecretBox {
    fun seal(plain: ByteArray): ByteArray
    fun open(sealed: ByteArray): ByteArray
}

internal class KeystoreBox : SecretBox {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    override fun seal(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return cipher.iv + cipher.doFinal(plain)
    }

    override fun open(sealed: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(MODE)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, IV_BYTES))
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "2pcttv_vpn"
        const val MODE = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}

/** The VPN file, which holds a private key, and its settings. Kept out of Android's backups. */
internal class VpnStore(context: Context, private val box: SecretBox = KeystoreBox()) {
    private val file = File(context.noBackupFilesDir, "vpn.bin")
    private val prefs = context.getSharedPreferences("vpn", Context.MODE_PRIVATE)

    /** Quick enough to ask while the app starts. */
    val hasConfig: Boolean get() = file.exists()

    var name: String
        get() = prefs.getString("name", null) ?: "WireGuard"
        set(value) = prefs.edit().putString("name", value).apply()
    var autoStart: Boolean
        get() = prefs.getBoolean("auto_start", true)
        set(value) = prefs.edit().putBoolean("auto_start", value).apply()
    var blockWithoutVpn: Boolean
        get() = prefs.getBoolean("block", false)
        set(value) = prefs.edit().putBoolean("block", value).apply()

    fun save(config: String) {
        val next = File(file.path + ".new")
        next.writeBytes(box.seal(config.toByteArray()))
        if (!next.renameTo(file)) throw VpnException("The VPN file could not be saved.")
    }

    fun load(): String = try {
        String(box.open(file.readBytes()))
    } catch (_: Exception) {
        throw VpnException("The saved VPN file can't be read any more. Import it again.")
    }

    fun clear() {
        file.delete()
        prefs.edit().clear().apply()
    }
}
