package com.solforge.wallet.crypto

import android.content.Context
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject
import org.web3j.crypto.Bip32ECKeyPair
import org.web3j.crypto.Credentials
import org.web3j.crypto.ECKeyPair
import org.web3j.crypto.Keys
import org.web3j.crypto.MnemonicUtils
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class StoredWallet(
    val address: String,
    val publicKey: String,
    val mnemonic: String?,
    val privateKey: String?,
    val derivationPath: String,
    val encrypted: Boolean,
    val ciphertext: String? = null,
    val iv: String? = null,
    val salt: String? = null,
    val createdAt: Long,
    val label: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("address", address)
        put("publicKey", publicKey)
        put("derivationPath", derivationPath)
        put("encrypted", encrypted)
        put("createdAt", createdAt)
        put("label", label)
        if (!encrypted) {
            put("privateKey", privateKey ?: "")
            if (!mnemonic.isNullOrBlank()) put("mnemonic", mnemonic)
        } else {
            put("ciphertext", ciphertext ?: "")
            put("iv", iv ?: "")
            put("salt", salt ?: "")
        }
    }

    companion object {
        fun fromJson(json: JSONObject): StoredWallet = StoredWallet(
            address = json.getString("address"),
            publicKey = json.optString("publicKey", ""),
            mnemonic = json.optString("mnemonic").ifBlank { null },
            privateKey = json.optString("privateKey").ifBlank { null },
            derivationPath = json.optString("derivationPath", "m/44'/60'/0'/0/0"),
            encrypted = json.optBoolean("encrypted", false),
            ciphertext = json.optString("ciphertext").ifBlank { null },
            iv = json.optString("iv").ifBlank { null },
            salt = json.optString("salt").ifBlank { null },
            createdAt = json.optLong("createdAt", System.currentTimeMillis()),
            label = json.optString("label", "Android Wallet")
        )
    }
}

/**
 * Exact cryptographic parity with SolForge Web Wallet:
 * - BIP-39 12-word mnemonic generation with BIP-44 m/44'/60'/0'/0/0 derivation
 * - Import from 12/24-word mnemonic, 0x private key, or Web JSON backup
 * - PBKDF2WithHmacSHA256 (120,000 iterations) + AES-256-GCM encryption
 * - Android Keystore backed EncryptedSharedPreferences persistence
 */
object WalletCryptoEngine {
    private const val PBKDF2_ITERATIONS = 120_000
    private const val AES_KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    fun createWallet(label: String = "Studio Mobile Wallet"): StoredWallet {
        val entropy = ByteArray(16) // 128-bit = 12 BIP-39 words
        SecureRandom().nextBytes(entropy)
        val mnemonic = MnemonicUtils.generateMnemonic(entropy)
        return deriveFromMnemonic(mnemonic, label.ifBlank { "Studio Mobile Wallet" })
    }

    fun importFromSecret(rawInput: String, label: String = "Imported Wallet"): StoredWallet {
        val cleaned = rawInput.trim()
        require(cleaned.isNotEmpty()) {
            "Enter a 12/24-word mnemonic phrase, 0x private key, or SolForge JSON backup."
        }

        if (cleaned.startsWith("{")) {
            val json = JSONObject(cleaned)
            return StoredWallet.fromJson(json)
        }

        val words = cleaned.split(Regex("\\s+"))
        if (words.size >= 12) {
            return deriveFromMnemonic(cleaned, label.ifBlank { "Imported Wallet" })
        }

        val hex = if (cleaned.startsWith("0x")) cleaned.substring(2) else cleaned
        require(hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            "Invalid private key hex format."
        }
        val keyPair = ECKeyPair.create(hex.toBigInteger(16))
        val credentials = Credentials.create(keyPair)
        return StoredWallet(
            address = Keys.toChecksumAddress(credentials.address),
            publicKey = "0x" + keyPair.publicKey.toString(16).padStart(128, '0'),
            mnemonic = null,
            privateKey = "0x" + hex.lowercase(),
            derivationPath = "Direct private key import",
            encrypted = false,
            createdAt = System.currentTimeMillis(),
            label = label.ifBlank { "Imported Wallet" }
        )
    }

    private fun deriveFromMnemonic(mnemonic: String, label: String): StoredWallet {
        val seed = MnemonicUtils.generateSeed(mnemonic, "")
        val master = Bip32ECKeyPair.generateKeyPair(seed)
        val path = intArrayOf(
            44 or Bip32ECKeyPair.HARDENED_BIT,
            60 or Bip32ECKeyPair.HARDENED_BIT,
            0 or Bip32ECKeyPair.HARDENED_BIT,
            0,
            0
        )
        val derived = Bip32ECKeyPair.deriveKeyPair(master, path)
        val credentials = Credentials.create(derived)
        val pkHex = "0x" + derived.privateKey.toString(16).padStart(64, '0')
        val pubHex = "0x" + derived.publicKey.toString(16).padStart(128, '0')
        return StoredWallet(
            address = Keys.toChecksumAddress(credentials.address),
            publicKey = pubHex,
            mnemonic = mnemonic,
            privateKey = pkHex,
            derivationPath = "m/44'/60'/0'/0/0",
            encrypted = false,
            createdAt = System.currentTimeMillis(),
            label = label
        )
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, AES_KEY_BITS)
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun encryptWallet(
        wallet: StoredWallet,
        activePrivateKey: String?,
        activeMnemonic: String?,
        passphrase: String
    ): StoredWallet {
        require(passphrase.length >= 6) { "Passphrase must be at least 6 characters." }
        val pk = activePrivateKey ?: wallet.privateKey
        require(!pk.isNullOrBlank()) { "Wallet is already encrypted or missing key material." }

        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val key = deriveAesKey(passphrase, salt)

        val secretPayload = JSONObject().apply {
            put("privateKey", pk)
            put("mnemonic", activeMnemonic ?: wallet.mnemonic ?: "")
        }.toString().toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(secretPayload)

        return wallet.copy(
            mnemonic = null,
            privateKey = null,
            encrypted = true,
            ciphertext = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
            salt = Base64.encodeToString(salt, Base64.NO_WRAP)
        )
    }

    fun decryptWallet(wallet: StoredWallet, passphrase: String): Pair<String, String?> {
        if (!wallet.encrypted || wallet.ciphertext.isNullOrBlank() || wallet.iv.isNullOrBlank() || wallet.salt.isNullOrBlank()) {
            return (wallet.privateKey ?: "") to wallet.mnemonic
        }
        return try {
            val salt = Base64.decode(wallet.salt, Base64.NO_WRAP)
            val iv = Base64.decode(wallet.iv, Base64.NO_WRAP)
            val ciphertext = Base64.decode(wallet.ciphertext, Base64.NO_WRAP)
            val key = deriveAesKey(passphrase, salt)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
            val json = JSONObject(plain)
            val pk = json.getString("privateKey")
            val mn = json.optString("mnemonic").ifBlank { null }
            pk to mn
        } catch (_: Exception) {
            throw IllegalArgumentException("Incorrect passphrase. Unable to unlock wallet.")
        }
    }
}

class WalletVaultStorage(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "solforge_secure_wallet_vault",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveWallet(wallet: StoredWallet?) {
        prefs.edit().apply {
            if (wallet == null) remove(KEY_WALLET_JSON)
            else putString(KEY_WALLET_JSON, wallet.toJson().toString())
        }.apply()
    }

    fun loadWallet(): StoredWallet? {
        val raw = prefs.getString(KEY_WALLET_JSON, null) ?: return null
        return runCatching { StoredWallet.fromJson(JSONObject(raw)) }.getOrNull()
    }

    companion object {
        private const val KEY_WALLET_JSON = "stored_wallet_v1"
    }
}
