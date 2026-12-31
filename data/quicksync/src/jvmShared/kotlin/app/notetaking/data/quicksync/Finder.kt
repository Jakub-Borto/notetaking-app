package app.notetaking.data.quicksync

import com.google.crypto.tink.subtle.Random
import java.io.IOException
import java.net.*
import java.nio.ByteBuffer

/**
 * Finding the tablet in the same network. The laptop sends one small packet to everybody, and only the paired tablet
 * can see from its signature that it is meant. The answer comes back to the same port, which Windows allows without
 * asking for firewall rights.
 */
object Finder {
    /** Below the range from which Android and Windows give ports to other connections. The next one is for the connection itself. */
    const val PORT = 27_815
    private val ASK = "NQF1".encodeToByteArray(); private val HERE = "NQH1".encodeToByteArray()

    private fun networks(): List<InterfaceAddress> = NetworkInterface.getNetworkInterfaces().toList().filter { try { it.isUp && !it.isLoopback && !it.isPointToPoint } catch (e: SocketException) { false } }.flatMap { it.interfaceAddresses }.filter { it.address is Inet4Address }
    fun ownAddresses(): List<String> = networks().map { it.address.hostAddress.orEmpty() }.distinct()

    /** Address and port of the tablet, or null after [waitMs]. */
    fun find(key: ByteArray, waitMs: Int, targets: List<InetSocketAddress> = networks().mapNotNull { it.broadcast }.plus(InetAddress.getByName("255.255.255.255")).distinct().map { InetSocketAddress(it, PORT) }): InetSocketAddress? = DatagramSocket().use { s ->
        s.broadcast = true; val nonce = Random.randBytes(16); val ask = ASK + nonce + tag(key, "find".encodeToByteArray(), nonce)
        val end = System.nanoTime() + waitMs * 1_000_000L; val b = ByteArray(200)
        while (true) {
            for (t in targets) try { s.send(DatagramPacket(ask, ask.size, t)) } catch (e: IOException) { /* Some networks do not allow this. The other ways are tried then. */ continue }
            val left = (end - System.nanoTime()) / 1_000_000; if (left <= 0) return null
            s.soTimeout = minOf(left, 400).toInt().coerceAtLeast(1)
            try { while (true) { val p = DatagramPacket(b, b.size); s.receive(p); val d = b.copyOf(p.length); if (d.size != 40 || !d.copyOf(4).contentEquals(HERE)) continue; val port = d.copyOfRange(4, 8); if (same(d.copyOfRange(8, 40), tag(key, "here".encodeToByteArray(), nonce, port))) return InetSocketAddress(p.address, ByteBuffer.wrap(port).int) } } catch (e: SocketTimeoutException) { /* Ask again. */ continue }
        }
        @Suppress("UNREACHABLE_CODE") null
    }

    /** The tablet's side. Runs until the socket is closed. */
    fun answer(s: DatagramSocket, port: Int, peers: () -> List<Peer>) {
        val b = ByteArray(200)
        while (!s.isClosed) {
            val p = DatagramPacket(b, b.size); try { s.receive(p) } catch (e: SocketException) { if (s.isClosed) return; throw e }
            val d = b.copyOf(p.length); if (d.size != 52 || !d.copyOf(4).contentEquals(ASK)) continue
            val nonce = d.copyOfRange(4, 20); val peer = peers().firstOrNull { same(d.copyOfRange(20, 52), tag(it.key, "find".encodeToByteArray(), nonce)) } ?: continue
            val at = ByteBuffer.allocate(4).putInt(port).array(); val out = HERE + at + tag(peer.key, "here".encodeToByteArray(), nonce, at)
            try { s.send(DatagramPacket(out, out.size, p.socketAddress)) } catch (e: IOException) { /* Quick sync just stopped, or the Wi-Fi is changing. The laptop asks again by itself. */ if (s.isClosed) return }
        }
    }

    /** When a device is itself the hotspot, it usually has the first address of the network. */
    fun guesses(): List<String> = networks().filter { it.networkPrefixLength >= 20 }.map { val a = it.address.address; a[3] = 1; InetAddress.getByAddress(a).hostAddress.orEmpty() }.filter { it !in ownAddresses() }.distinct()
}
