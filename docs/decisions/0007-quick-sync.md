# 7. How quick sync works

**Decision.**
- The tablet listens on port 27816 and the laptop connects, so Windows does not ask for firewall rights. The ports are below the range that systems give out at random.
- Finding: the laptop sends a small signed packet to everybody in the network. Only the paired tablet can tell that it is meant, and answers directly. At the same time the last address, a typed address and the first address of the network (a tablet or phone as hotspot) are tried. The first way that works wins.
- A plain connection instead of a WebSocket as in ARCHITECTURE.md: there is no web server in between, so it would only add a dependency.
- Pairing: a code of 24 letters and digits (120 random bits), as a QR code or typed. HKDF makes the key from it. The tablet reads the QR code from a normal photo with ZXing, so the app needs no camera permission of its own.
- Every connection has new keys (HKDF over the pairing key and 32 random bytes from each side) and uses AES-256-GCM with a message number, all from Google's Tink. A repeated, changed or missing message ends the connection. There is no forward secrecy: someone who records the traffic and later gets the pairing key out of a device could read it. Removing the device and pairing again makes a new key.
- It sends the same operations as OneDrive sync and only those that belong to a note both devices have. Arriving twice changes nothing.
- OneDrive only slows down to every 5 minutes while quick sync is really connected, not when it is just switched on.
