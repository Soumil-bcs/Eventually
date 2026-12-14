package sg.eventradar.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import sg.eventradar.core.Profile
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Keeps a copy of the user's data in a folder they pick on the phone (e.g. Documents/Eventually),
 * so it survives uninstalling and reinstalling. The copy is encrypted with a password only the user knows.
 * The Gmail app password is never put in the backup.
 */
object Backup {
    const val FILE_NAME = "eventually-backup.bin"
    private const val MAGIC = "EVTL1"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    @Serializable
    data class Payload(val user: UserState, val profile: Profile, val savedAtMs: Long)

    /** What is needed to write backups without asking for the password again; kept encrypted by the phone's keystore. */
    @Serializable
    data class Config(val treeUri: String, val salt: String, val key: String, val lastWriteMs: Long = 0, val lastError: String? = null)

    private fun b64(b: ByteArray) = android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP)
    private fun unb64(s: String) = android.util.Base64.decode(s, android.util.Base64.NO_WRAP)

    private fun derive(password: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, 120_000, 256)).encoded

    private fun configFile(dir: File) = File(dir, "backup.bin")

    fun config(dir: File): Config? = SecureStore.read(configFile(dir))?.let { runCatching { json.decodeFromString<Config>(it) }.getOrNull() }

    private fun saveConfig(dir: File, c: Config) = SecureStore.write(configFile(dir), json.encodeToString(Config.serializer(), c))

    /** Starts backing up to [tree] with a key made from [password]. */
    fun enable(context: Context, tree: Uri, password: String) {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        saveConfig(context.filesDir, Config(tree.toString(), b64(salt), b64(derive(password, salt))))
    }

    fun disable(context: Context, deleteFile: Boolean = false) {
        config(context.filesDir)?.let { c ->
            if (deleteFile) runCatching { DocumentFile.fromTreeUri(context, Uri.parse(c.treeUri))?.findFile(FILE_NAME)?.delete() }
            runCatching {
                context.contentResolver.releasePersistableUriPermission(Uri.parse(c.treeUri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        }
        configFile(context.filesDir).delete()
    }

    /** Writes the current data to the backup folder, if one is set. */
    fun write(context: Context, user: UserState, profile: Profile) {
        val c = config(context.filesDir) ?: return
        val result = runCatching {
            val dirDoc = DocumentFile.fromTreeUri(context, Uri.parse(c.treeUri)) ?: error("Folder not found")
            val doc = dirDoc.findFile(FILE_NAME) ?: dirDoc.createFile("application/octet-stream", FILE_NAME) ?: error("Can't create the file")
            val plain = json.encodeToString(Payload.serializer(), Payload(user, profile, System.currentTimeMillis())).toByteArray()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(unb64(c.key), "AES")) }
            val salt = unb64(c.salt)
            val out = MAGIC.toByteArray() + salt + cipher.iv + cipher.doFinal(plain)
            context.contentResolver.openOutputStream(doc.uri, "wt")?.use { it.write(out) } ?: error("Can't write the file")
        }
        saveConfig(context.filesDir, c.copy(lastWriteMs = if (result.isSuccess) System.currentTimeMillis() else c.lastWriteMs,
            lastError = result.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }))
    }

    /** Reads a backup from [tree]. Returns the data, or throws with a message the user can read. */
    fun read(context: Context, tree: Uri, password: String): Payload {
        val dirDoc = DocumentFile.fromTreeUri(context, tree) ?: error("Folder not found")
        val doc = dirDoc.findFile(FILE_NAME) ?: error("No Eventually backup in that folder")
        val bytes = context.contentResolver.openInputStream(doc.uri)?.use { it.readBytes() } ?: error("Can't read the backup")
        if (bytes.size < 34 || String(bytes, 0, 5) != MAGIC) error("That file isn't an Eventually backup")
        val salt = bytes.copyOfRange(5, 21)
        val iv = bytes.copyOfRange(21, 33)
        val key = derive(password, salt)
        val plain = runCatching {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }
                .doFinal(bytes.copyOfRange(33, bytes.size))
        }.getOrElse { error("Wrong password") }
        return json.decodeFromString(Payload.serializer(), String(plain))
    }
}
