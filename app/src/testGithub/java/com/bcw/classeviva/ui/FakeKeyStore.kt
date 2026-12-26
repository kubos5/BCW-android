package com.bcw.classeviva.ui

import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Un Android Keystore finto, con una chiave sola: Robolectric non ne ha uno, quindi `SecureStore` non salva
 * niente. Serve alle prove che rileggono gli account salvati.
 */
internal class FakeKeyStore : Provider("AndroidKeyStore", 1.0, "Per le prove") {
    init {
        put("KeyStore.AndroidKeyStore", Store::class.java.name)
        put("KeyGenerator.AES", Generator::class.java.name)
    }

    fun install() = Security.addProvider(this)
    fun remove() = Security.removeProvider(name)

    class Generator : KeyGeneratorSpi() {
        override fun engineInit(random: SecureRandom?) = Unit
        override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) = Unit
        override fun engineInit(keysize: Int, random: SecureRandom?) = Unit
        override fun engineGenerateKey(): SecretKey = key
    }

    class Store : KeyStoreSpi() {
        override fun engineGetEntry(alias: String, protParam: KeyStore.ProtectionParameter?) = KeyStore.SecretKeyEntry(key)
        override fun engineGetKey(alias: String, password: CharArray?): Key = key
        override fun engineIsKeyEntry(alias: String) = true
        override fun engineContainsAlias(alias: String) = true
        override fun engineSize() = 1
        override fun engineAliases(): Enumeration<String> = Collections.emptyEnumeration()
        override fun engineIsCertificateEntry(alias: String) = false
        override fun engineGetCertificate(alias: String): Certificate? = null
        override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
        override fun engineGetCertificateAlias(cert: Certificate): String? = null
        override fun engineGetCreationDate(alias: String): Date? = null
        override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) = Unit
        override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = Unit
        override fun engineSetCertificateEntry(alias: String, cert: Certificate) = Unit
        override fun engineDeleteEntry(alias: String) = Unit
        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
        override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
    }

    private companion object {
        val key: SecretKey = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    }
}
