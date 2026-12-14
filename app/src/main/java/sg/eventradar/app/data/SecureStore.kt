package sg.eventradar.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts private data (profile, email logins) with a key that lives in the phone's hardware-backed
 * Android Keystore. The key never leaves the device, so the files are unreadable anywhere else.
 */
object SecureStore {
    private const val ALIAS = "eventradar_private_data"
    private const val TRANSFORM = "AES/GCM/NoPadding"

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(): SecretKey {
        (keyStore().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    fun write(file: File, text: String) {
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val iv = c.iv
        val body = c.doFinal(text.toByteArray(Charsets.UTF_8))
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(byteArrayOf(iv.size.toByte()) + iv + body)
        tmp.renameTo(file)
    }

    fun read(file: File): String? = runCatching {
        if (!file.exists()) return null
        val bytes = file.readBytes()
        val n = bytes[0].toInt()
        val c = Cipher.getInstance(TRANSFORM).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(1, 1 + n)))
        }
        String(c.doFinal(bytes.copyOfRange(1 + n, bytes.size)), Charsets.UTF_8)
    }.getOrNull()

    /** Destroys the key, which makes every encrypted file permanently unreadable. */
    fun destroyKey() {
        runCatching { keyStore().deleteEntry(ALIAS) }
    }
}
