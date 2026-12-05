package fi.vladi.mynest.security
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object DatabaseKey {
    private const val alias = "mynest.database.wrap.v1"
    @Synchronized fun loadOrCreate(context: Context): ByteArray {
        val file = AtomicFile(File(context.noBackupFilesDir, "db-key-v1"))
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val hasWrapped = file.baseFile.exists()
        if (!hasWrapped && context.getDatabasePath("mynest.db").exists()) error("Missing database key")
        val key = (store.getKey(alias, null) as? SecretKey) ?: run {
            check(!hasWrapped) { "Missing Keystore key" }
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            }.generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        if (hasWrapped) {
            val encoded = file.readFully()
            require(encoded.size == 60)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, encoded.copyOfRange(0, 12)))
            return cipher.doFinal(encoded.copyOfRange(12, encoded.size))
        }
        val secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == 12)
        val output = file.startWrite()
        try { output.write(cipher.iv + cipher.doFinal(secret)); file.finishWrite(output) }
        catch (e: Exception) { file.failWrite(output); secret.fill(0); throw e }
        return secret
    }
}
