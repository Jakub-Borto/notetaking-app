package app.notetaking.application

/** Small files that can be made again at any time, such as page previews. Losing them never matters. */
interface Cache {
    suspend fun get(name: String): ByteArray?
    suspend fun put(name: String, bytes: ByteArray)
    /** Removes everything whose name begins with [prefix]. */
    suspend fun remove(prefix: String)
}
object NoCache : Cache { override suspend fun get(name: String): ByteArray? = null; override suspend fun put(name: String, bytes: ByteArray) = Unit; override suspend fun remove(prefix: String) = Unit }
