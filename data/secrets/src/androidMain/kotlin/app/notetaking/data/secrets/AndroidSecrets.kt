package app.notetaking.data.secrets

import android.content.Context
import app.notetaking.application.Secrets
import com.google.crypto.tink.integration.android.AndroidKeystore
import java.io.File
import java.security.GeneralSecurityException

/** The key lives in the Android Keystore and never leaves the tablet. Tink does the encryption. */
fun androidSecrets(context: Context): Secrets {
    val alias = "notetaking-secrets"
    if (!AndroidKeystore.hasKey(alias)) AndroidKeystore.generateNewAes256GcmKey(alias)
    val aead = AndroidKeystore.getAead(alias)
    return EncryptedFiles(File(context.filesDir, "secrets"), { n, v -> aead.encrypt(v, n.encodeToByteArray()) }, { n, v -> try { aead.decrypt(v, n.encodeToByteArray()) } catch (e: GeneralSecurityException) { null } })
}
