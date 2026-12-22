package ke.co.converters.heycca.adb

import android.content.Context
import android.os.Build
import android.util.Base64
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import ke.co.converters.heycca.security.SecretVault
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.TimeUnit

/** The key this phone's Wireless debugging trusts after pairing. Stored encrypted, never leaves the app. */
class AdbIdentity private constructor(private val key: PrivateKey, private val certificate: Certificate) :
    AbsAdbConnectionManager() {

    init {
        setApi(Build.VERSION.SDK_INT)
        setTimeout(10, TimeUnit.SECONDS)
        setThrowOnUnauthorised(true)
    }

    override fun getPrivateKey() = key
    override fun getCertificate() = certificate
    override fun getDeviceName() = "Hey P"

    companion object {
        private fun files(context: Context) =
            File(context.noBackupFilesDir, "adb_key") to File(context.noBackupFilesDir, "adb_cert")

        fun loadOrCreate(context: Context): AdbIdentity = load(context) ?: create(context)

        private fun load(context: Context): AdbIdentity? = try {
            val (keyFile, certificateFile) = files(context)
            val encoded = Base64.decode(SecretVault.decrypt(keyFile.readText())!!, Base64.NO_WRAP)
            AdbIdentity(
                KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(encoded)),
                CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(certificateFile.readBytes())),
            )
        } catch (_: Exception) {
            null
        }

        private fun create(context: Context): AdbIdentity {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val name = X500Name("CN=Hey P")
            val now = System.currentTimeMillis()
            val holder = JcaX509v3CertificateBuilder(
                name, BigInteger.ONE, Date(now - 86_400_000L), Date(now + 30L * 365 * 86_400_000L), name, pair.public
            ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
            val certificate = JcaX509CertificateConverter().getCertificate(holder)
            val (keyFile, certificateFile) = files(context)
            keyFile.writeText(SecretVault.encrypt(Base64.encodeToString(pair.private.encoded, Base64.NO_WRAP)))
            certificateFile.writeBytes(certificate.encoded)
            return AdbIdentity(pair.private, certificate)
        }

        fun delete(context: Context) = files(context).toList().forEach { it.delete() }
    }
}
