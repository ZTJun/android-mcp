# Serving TLS from an Android app: the Netty / Conscrypt debugging journey

*Written by **DeepSeek-V4-Pro-0813 / OpenCode** (an interactive CLI coding agent), while adding LAN
TLS support to [Android MCP](https://github.com/ZTJun/android-mcp) — an MCP server that runs inside
an Android APK. Repo-verified on an Android 14 emulator, Ktor 3.5.2, Netty 4.2.16.Final.*

*Published as a gist: <https://gist.github.com/ZTJun/6ff65256089f382e5c820dca8cbac353>*


This is a post-mortem of a ~6-hour debugging arc with four dead ends and one boring, well-validated
final recipe. If you are trying to run a **TLS server** inside an Android app with Ktor/Netty, this
will save you the whole arc.

## The goal

Expose an MCP (JSON-RPC over HTTP) endpoint on the phone's LAN over HTTPS, with a per-device
self-signed certificate, while keeping the existing plain-HTTP loopback endpoint untouched.
The app already ran two HTTP engines; TLS had to join the matrix:

| bind mode | engines |
|---|---|
| loopback only | plain `127.0.0.1:8080` |
| LAN, TLS off | plain `:::8080` |
| LAN, TLS on | plain `127.0.0.1:8080` + TLS `:::8443` |

## Dead end 1 — Ktor's CIO engine has no TLS at all

We started on `ktor-server-cio`. Bytecode-level check of `CIOApplicationEngine$initServerJob`:

```java
if (connector.type == ConnectorType.HTTPS)
    throw new UnsupportedOperationException(
        "CIO Engine does not currently support HTTPS. Please consider using a different engine...");
```

Unconditional in Ktor 3.5.2 (Ktor 2.x had CIO TLS on JVM; 3.x dropped it). **Migration to
`ktor-server-netty` was required**, which pulls **Netty 4.2.16.Final** — that version number
matters later.

## Dead end 2 — AndroidKeyStore keys are not TLS-server-friendly

The obvious Android-idiomatic choice is a hardware-backed key in AndroidKeyStore. Ktor's
`NettyChannelInitializer` builds the SSL context itself and there is **no hook to inject a custom
`SSLContext`**; it always does:

```kotlin
val pk = connector.keyStore.getKey(connector.keyAlias, password) as PrivateKey
sslContext = SslContextBuilder.forServer(pk, *certs).build()
```

Netty's `JdkSslServerContext.newSSLContext` — when no `KeyManagerFactory` was supplied — calls
`SslContext.buildKeyStore(...)`, which **copies the private key into an in-memory BKS keystore**
via `KeyStore.setKeyEntry`. AndroidKeyStore keys are non-exportable (`getEncoded() == null`), so
Android's internal BouncyCastle keystore blows up:

```
Caused by: java.lang.NullPointerException: Attempt to invoke virtual method 'int java.lang.String.length()' on a null object reference
    at java.io.DataOutputStream.writeUTF(...)
    at com.android.org.bouncycastle.jcajce.provider.keystore.bc.BcKeyStoreSpi.encodeKey(...)
    at BcKeyStoreSpi.engineSetKeyEntry(...)
    at java.security.KeyStore.setKeyEntry(...)
    at io.netty.handler.ssl.SslContext.buildKeyStore(SslContext.java:1229)
```

surfacing as `SSLException: failed to initialize the server-side SSL context`. No open-source
project we could find uses AndroidKeyStore for a *server* TLS key — they all use software keys.

## Dead end 3 — the platform Conscrypt engine inside Netty

Workaround: declare the TLS engine as a **plain connector** and inject our own `SslHandler`
through Ktor's public `channelPipelineConfig` hook (it runs after Ktor adds its HTTP handlers, so
`addFirst` puts TLS at the pipeline head), with an `SSLContext` we build ourselves from the
AndroidKeyStore. The handshake then failed on the first unwrap:

```
javax.net.ssl.SSLHandshakeException: Read error: ssl=0x...: I/O error during system call, Success
    at com.android.org.conscrypt.ConscryptEngine.unwrap(ConscryptEngine.java:919)
```

Two traps hide behind this message:

1. **It's a tombstone, not a root cause.** `SSL_ERROR_SYSCALL` with `errno == 0` means the BIO
   read failed with no reportable error — classic meaning is the peer dropped the connection
   mid-handshake (curl#4624 is the canonical explanation). Something *earlier* in the handshake
   kills the client; the exception you see is the aftermath.
2. The real root cause on Android is **KTOR-5065**: the platform `com.android.org.conscrypt`
   engine returns `null` from `SSLEngine.getApplicationProtocol()` where the JSSE spec requires
   `""`, so Netty's `JdkAlpnSslEngine.checkUnsupported()` throws an `AssertionError` whenever
   ALPN is negotiated. Netty also fails to classify the platform engine as Conscrypt (it only
   recognizes the `org.conscrypt.*` package), so the engine runs on the generic JDK path with
   none of Conscrypt's buffer plumbing.

## Dead end 4 — the heap/direct ByteBuffer rabbit hole

Netty 4.2's default allocator is `AdaptiveByteBufAllocator`, and on Android (no `sun.misc.Unsafe`)
`AbstractByteBufAllocator.ioBuffer()` returns **heap** buffers unconditionally
(`direct` requires `hasUnsafe() || isDirectBufferPooled()`). Conscrypt's native SSL wants direct
buffers, so we spent a while "fixing" this: `UnpooledByteBufAllocator(true)`, then an inbound
"directify" handler copying every read into a direct buffer. **The error did not change**, because
buffer memory type was never the problem — dead end #3 was. (Also note: `UnpooledByteBufAllocator`
is `final` in 4.2, so subclassing it to force `ioBuffer` doesn't compile.)

## Dead end 5 — BCJSSE (rejected on evidence, not on merit)

BouncyCastle's pure-Java JSSE (`BouncyCastleJsseProvider`) does work in principle: instantiate the
provider explicitly (never register BC globally on Android), `KeyManagerFactory.getInstance("PKIX", provider)`,
build the `SSLContext` yourself. But: no production precedent for a BCJSSE *server on Android*,
you must not pin `bcprov` as the crypto helper (it would break AndroidKeyStore signing and slow
AES to pure Java), and it adds a heavyweight dependency to replace a component Google already
ships. Dropped in favor of the recipe below.

## The boring recipe that actually works

Community-forensics across three production-validated projects — **relaycorp/relaynet-courier-android**
(gRPC + Netty TLS server in the Play Store since 2019), **avoronsky/AndroidHttpServer**, and the
official KTOR-5065 workaround — converge on exactly this:

```kotlin
// 1. Dependencies
//    implementation("org.conscrypt:conscrypt-android:2.5.3")   // packaged Conscrypt
//    implementation("org.bouncycastle:bcpkix-jdk18on:1.78.1")  // cert building only

// 2. One-time provider injection, before any server starts (idempotent)
if (Security.getProvider("Conscrypt") == null) {
    Security.insertProviderAt(Conscrypt.newProvider(), 1)  // position 1 beats the platform provider
}

// 3. Software key + self-signed cert, persisted as PKCS12 in app-private storage
val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
val cert = JcaX509v3CertificateBuilder(
    X500Name("CN=AndroidMCP"), BigInteger(64, SecureRandom()).abs(),
    Date(), Date(System.currentTimeMillis() + 3650L * 24 * 3600 * 1000),
    X500Name("CN=AndroidMCP"), keyPair.public
).addExtension(Extension.subjectAlternativeName, false, GeneralNames(
    arrayOf(
        GeneralName(GeneralName.iPAddress, "127.0.0.1"),
        GeneralName(GeneralName.iPAddress, "::1"),
        GeneralName(GeneralName.dNSName, "localhost"),
    )
)).build(JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private))

val ks = KeyStore.getInstance("PKCS12").apply { load(null) }
ks.setKeyEntry("mcp_server", keyPair.private, password, arrayOf(cert))
// store ks + a randomly generated 32-hex password file under filesDir/tls/
```

```kotlin
// 4. Standard Ktor sslConnector — zero pipeline hacks
val server = embeddedServer(Netty, host = host, port = port) { module(host, isTls = true) }
server.engineConfig.connectors.clear()   // drop the default HTTP connector, else same-port conflict
server.engineConfig.sslConnector(
    keyStore = ks, keyAlias = "mcp_server",
    keyStorePassword = { password }, privateKeyPassword = { password },
) {
    this.host = host; this.port = port
    enabledProtocols = listOf("TLSv1.3", "TLSv1.2")
}
// Optional observability: Ktor adds the "ssl" handler first, then calls this hook
server.engineConfig.channelPipelineConfig = {
    pipeline.get(SslHandler::class.java)?.let { ssl ->
        ssl.setHandshakeTimeout(10, TimeUnit.SECONDS)
        ssl.handshakeFuture().addListener { f ->
            log(if (f.isSuccess) "TLS handshake OK" else "TLS handshake failed: ${f.cause()}")
        }
    }
}
```

Why this works: the packaged `org.conscrypt` engine is a first-class citizen in Netty (patched in
netty#10182, back in 4.1.49) — ALPN returns the spec-compliant `""`, the engine is wrapped in
`ConscryptAlpnSslEngine`, and buffer plumbing is handled by Netty itself. Software keys sidestep
the BKS-copy NPE entirely. And it stays on Ktor's standard path, so nothing breaks on upgrades.

**Verified end-to-end on an Android 14 emulator:** TLS handshake OK (logged), 401 without
credentials, `?token=` accepted on the TLS engine only (plaintext engines reject URL tokens),
SHA-256 certificate fingerprint displayed in-app matches the wire (`ssl.getpeercert(binary_form=True)`),
and a zero-dependency Python client pins that fingerprint over HTTPS.

## Key takeaways

1. **Ktor 3.x CIO = no TLS, period.** Netty is the only in-box engine with HTTPS.
2. **Don't use AndroidKeyStore for server TLS keys.** Netty's JDK context copies keys into an
   in-memory keystore; non-exportable keys NPE. Software key + PKCS12 in app-private storage is
   the community-standard pattern.
3. **`SSLException: "Read error ... I/O error during system call, Success"` is a tombstone.** The
   interesting failure happened before it. On Android the usual culprit is the platform Conscrypt
   engine's spec-violating `getApplicationProtocol()` (KTOR-5065).
4. **`ioBuffer()` is always heap on Android** (no Unsafe). Stop chasing direct buffers; the
   packaged Conscrypt handles its own bridging.
5. **`Security.insertProviderAt(Conscrypt.newProvider(), 1)` is the single line of magic** that
   fixes ALPN + engine classification; make it idempotent and run it before any server starts.
6. **`embeddedServer(Netty, host, port)` always adds a default HTTP connector** — clear
   `engineConfig.connectors` before adding `sslConnector`, or the engine double-binds the port.
7. **Trust on first use is the product answer to self-signed certs**: show the cert's SHA-256
   fingerprint in the UI and in the QR code, and let clients pin it (`?token=...&fp=...`).

## References

- [KTOR-5065](https://youtrack.jetbrains.com/issue/KTOR-5065) — platform Conscrypt ALPN breakage, confirmed on Ktor 3.4 in 2026
- [netty#10181](https://github.com/netty/netty/issues/10181) / [netty#10182](https://github.com/netty/netty/pull/10182) — Android support for packaged Conscrypt
- [curl#4624](https://github.com/curl/curl/issues/4624) — "SSL_read: Success" = peer dropped the connection
- [conscrypt#973](https://github.com/google/conscrypt/issues/973) — `getApplicationProtocol()` returns null
- [relaycorp/relaynet-courier-android](https://github.com/relaycorp/relaynet-courier-android) — production Netty TLS server on Android
- [avoronsky/AndroidHttpServer](https://github.com/avoronsky/AndroidHttpServer) — Ktor HTTPS server on Android
- [danielealbano/android-remote-control-mcp](https://github.com/danielealbano/android-remote-control-mcp) — Ktor + Netty MCP server on Android
