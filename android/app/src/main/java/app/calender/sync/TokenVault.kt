package app.calender.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 토큰을 기기 밖으로 꺼낼 수 없는 키로 암호화해 둔다. */
class TokenVault(context: Context) {
    private val prefs = context.getSharedPreferences("token", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
            )
        }.generateKey()
    }

    fun save(token: String) {
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(token.toByteArray())
        prefs.edit().putString("sealed", Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }

    /** 다른 기기로 복원되면 키가 없어 풀리지 않는다. 그때는 토큰을 다시 받는다. */
    fun load(): String? = runCatching {
        val sealed = Base64.decode(prefs.getString("sealed", null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12)) }
        String(cipher.doFinal(sealed, 12, sealed.size - 12))
    }.getOrNull()

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "github-token"
        const val MODE = "AES/GCM/NoPadding"
    }
}
