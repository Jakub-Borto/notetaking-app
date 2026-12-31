package app.notetaking.application

/** The few things that must stay secret: the client ID, the OneDrive sign-in, the pairing key. Encrypted on the device (SET-2). */
interface Secrets {
    fun get(name: String): ByteArray?
    /** Null removes it. */
    fun set(name: String, value: ByteArray?)
}
fun Secrets.text(name: String): String? = get(name)?.decodeToString()
fun Secrets.setText(name: String, value: String?) = set(name, value?.encodeToByteArray())

object SecretNames { const val CLIENT_ID = "client-id"; const val SIGN_IN = "sign-in"; const val PAIRING = "pairing" ; const val UPLOADS = "uploads"; /** Only on this device, and only ever sent to Anthropic (GRADE-2). */ const val HAIKU = "haiku" }

/** Only the end of a secret is ever shown again. */
fun masked(value: String?): String = if (value.isNullOrEmpty()) "" else "••••" + value.takeLast(4)

/** For tests. */
class MemorySecrets : Secrets { private val m = HashMap<String, ByteArray>(); override fun get(name: String) = m[name]; override fun set(name: String, value: ByteArray?) { if (value == null) m.remove(name) else m[name] = value } }
