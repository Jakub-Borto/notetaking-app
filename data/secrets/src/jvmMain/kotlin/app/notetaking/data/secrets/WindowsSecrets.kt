package app.notetaking.data.secrets

import app.notetaking.application.Secrets
import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.Win32Exception
import com.sun.jna.platform.win32.WinCrypt
import java.io.File

/** Windows DPAPI: only this Windows user on this computer can read the files. */
fun windowsSecrets(folder: File): Secrets {
    // The name is part of the protection, so that one secret cannot be put in the place of another.
    fun extra(name: String) = "notetaking-$name".encodeToByteArray()
    return EncryptedFiles(folder, { n, v -> Crypt32Util.cryptProtectData(v, extra(n), WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, "", null) }, { n, v ->
        try { Crypt32Util.cryptUnprotectData(v, extra(n), WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, null) } catch (e: Win32Exception) { null }
    })
}
