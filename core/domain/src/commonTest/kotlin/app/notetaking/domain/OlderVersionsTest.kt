package app.notetaking.domain

import app.notetaking.domain.model.*
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.test.*

@OptIn(ExperimentalSerializationApi::class)
class OlderVersionsTest {
    /** As version 3.0.0 knows a deletion. */
    @Serializable private data class OldBin(@ProtoNumber(1) val binned: Boolean, @ProtoNumber(2) val atMs: Long, @ProtoNumber(3) val quiet: Boolean = false)

    @Test fun `SYNC3-9 DATA-4 an older version understands a deletion that says what the device knew, and the other way round`() {
        val new = Change.Bin(true, 5, seen = Seen(mapOf("tablet" to Ranges(longArrayOf(1, 9)))))
        assertEquals(OldBin(true, 5), ProtoBuf.decodeFromByteArray(OldBin.serializer(), Change.encode(new)))
        val kind = Change.kindOf(new); val back = Change.decode(kind, Change.encode(new)) as Change.Bin; assertEquals(new.seen!!.devices, back.seen!!.devices); assertEquals(5, back.atMs)
        assertEquals(Change.Bin(true, 5), Change.decode(kind, ProtoBuf.encodeToByteArray(OldBin.serializer(), OldBin(true, 5))))
    }
}
