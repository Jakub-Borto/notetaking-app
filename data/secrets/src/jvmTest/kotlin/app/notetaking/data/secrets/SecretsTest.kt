package app.notetaking.data.secrets

import app.notetaking.application.*
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class SecretsTest {
    private val folder = Files.createTempDirectory("secrets").toFile()
    @AfterTest fun clean() { folder.deleteRecursively() }

    @Test fun `SET-2 secrets are encrypted on the disk and can be read back`() {
        if (!System.getProperty("os.name").startsWith("Windows")) return
        val s = windowsSecrets(folder); val id = "11111111-2222-3333-4444-555555555555"; s.setText("client-id", id)
        assertEquals(id, windowsSecrets(folder).text("client-id")); assertFalse(String(File(folder, "client-id.sealed").readBytes(), Charsets.ISO_8859_1).contains(id.take(8)))
        // A file that was swapped or damaged is not accepted.
        File(folder, "client-id.sealed").copyTo(File(folder, "sign-in.sealed")); assertNull(s.get("sign-in"))
        s.set("client-id", null); assertNull(s.get("client-id"))
    }

    @Test fun `SET-2 only the last four characters are shown again`() { assertEquals("••••4f2a", masked("0000-000000004f2a")); assertEquals("", masked(null)) }
}
