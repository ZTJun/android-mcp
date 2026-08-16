package io.androidmcp.core.mcp

import android.content.Context
import io.androidmcp.core.log.AppLogger
import java.io.File
import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Security
import java.security.cert.X509Certificate
import java.util.Date
import org.bouncycastle.asn1.DEROctetString
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.conscrypt.Conscrypt

/** TLS 服务器材料管理：RSA-2048 软件密钥 + 自签证书（bcpkix 构建，JCA 默认 provider 签名，
 * 勿注册 BC 全局），PKCS12 存 app 私有目录（filesDir/tls/server.p12，随机 32 hex 口令存 p12.key）；
 * 幂等：已存在则加载；线程安全（synchronized + @Volatile 缓存）；失败 runCatching 记 ERROR 返回 null。
 * 私钥可导出（软件密钥），满足 Netty 的 keystore 拷贝路径。 */
class TlsCertManager(context: Context) {

    companion object {
        const val KEY_ALIAS = "mcp_server"
        private const val DIR = "tls"
        private const val P12 = "server.p12"
        private const val PW = "p12.key"

        /** 打包 Conscrypt 需抢在平台 provider 前（修 KTOR-5065 ALPN 断言 + Netty 直缓冲路径）；幂等 */
        fun ensureConscryptProvider() {
            if (Security.getProvider("Conscrypt") == null) {
                runCatching { Security.insertProviderAt(Conscrypt.newProvider(), 1) }
                    .onFailure { e ->
                        AppLogger.log("ERROR", "Tls", "conscrypt provider insert failed: ${e.message}")
                    }
            }
        }
    }

    data class TlsMaterial(val keyStore: KeyStore, val alias: String, val password: CharArray) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as TlsMaterial
            if (keyStore != other.keyStore) return false
            if (alias != other.alias) return false
            return password.contentEquals(other.password)
        }

        override fun hashCode(): Int {
            var result = keyStore.hashCode()
            result = 31 * result + alias.hashCode()
            result = 31 * result + password.contentHashCode()
            return result
        }
    }

    private val appContext = context.applicationContext

    private val lock = Any()

    @Volatile
    private var cachedMaterial: TlsMaterial? = null

    @Volatile
    private var cachedFingerprint: String? = null

    fun tlsMaterial(): TlsMaterial? {
        cachedMaterial?.let { return it }
        synchronized(lock) {
            cachedMaterial?.let { return it }
            val material = runCatching {
                val dir = File(appContext.filesDir, DIR)
                val p12File = File(dir, P12)
                val pwFile = File(dir, PW)
                val password = if (p12File.isFile && pwFile.isFile) {
                    pwFile.readText().trim().toCharArray()
                } else {
                    // 口令或证书文件缺失：重建材料（避免旧 p12 配新口令永远加载失败）
                    p12File.delete()
                    buildString {
                        val random = SecureRandom()
                        val hex = "0123456789abcdef"
                        repeat(32) { append(hex[random.nextInt(hex.length)]) }
                    }.also { text ->
                        dir.mkdirs()
                        pwFile.writeText(text)
                    }.toCharArray()
                }
                val ks = KeyStore.getInstance("PKCS12")
                if (p12File.isFile) {
                    p12File.inputStream().use { ks.load(it, password) }
                } else {
                    ks.load(null, null)
                }
                if (!ks.containsAlias(KEY_ALIAS)) {
                    generate(ks, p12File, password)
                }
                TlsMaterial(ks, KEY_ALIAS, password)
            }.onFailure { e ->
                AppLogger.log("ERROR", "Tls", "tls material init failed: ${e.message}")
            }.getOrNull()
            cachedMaterial = material
            return material
        }
    }

    fun fingerprint(): String? {
        cachedFingerprint?.let { return it }
        synchronized(lock) {
            cachedFingerprint?.let { return it }
            val fingerprint = runCatching {
                val material = tlsMaterial() ?: return@runCatching null
                val cert = material.keyStore.getCertificate(material.alias) ?: return@runCatching null
                AccessAuth.sha256Fingerprint(cert.encoded)
            }.onFailure { e ->
                AppLogger.log("ERROR", "Tls", "TLS fingerprint failed: ${e.message}")
            }.getOrNull()
            if (fingerprint != null) cachedFingerprint = fingerprint
            return fingerprint
        }
    }

    /** 生成软件密钥 + 自签证书并写入 PKCS12；证书 CN=AndroidMCP，
     * SAN = iPAddress 127.0.0.1 / ::1、DNS localhost，SHA256withRSA，有效期 10 年 */
    private fun generate(ks: KeyStore, p12File: File, password: CharArray) {
        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val subject = X500Name("CN=AndroidMCP")
        val now = System.currentTimeMillis()
        val tenYearsMillis = 3650L * 24 * 3600 * 1000
        val builder = JcaX509v3CertificateBuilder(
            subject,
            BigInteger(64, SecureRandom()).abs(),
            Date(now),
            Date(now + tenYearsMillis),
            subject,
            keyPair.public,
        )
        val san = GeneralNames(
            arrayOf(
                GeneralName(GeneralName.iPAddress, DEROctetString(InetAddress.getByName("127.0.0.1").address)),
                GeneralName(GeneralName.iPAddress, DEROctetString(InetAddress.getByName("::1").address)),
                GeneralName(GeneralName.dNSName, "localhost"),
            ),
        )
        builder.addExtension(Extension.subjectAlternativeName, false, san)
        val holder = builder.build(JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private))
        val cert = JcaX509CertificateConverter().getCertificate(holder)
        ks.setKeyEntry(KEY_ALIAS, keyPair.private, password, arrayOf<X509Certificate>(cert))
        p12File.parentFile?.mkdirs()
        p12File.outputStream().use { ks.store(it, password) }
        AppLogger.log("INFO", "Tls", "TLS material generated (alias=$KEY_ALIAS, sha256=${AccessAuth.sha256Fingerprint(cert.encoded)})")
    }
}
