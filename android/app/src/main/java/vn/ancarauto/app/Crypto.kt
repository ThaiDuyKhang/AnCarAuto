package vn.ancarauto.app

import android.util.Base64
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Mật khẩu không rời khỏi máy. Từ mật khẩu tính ra khoá gốc, rồi tách hai khoá:
 *  - auth: gửi máy chủ để đăng nhập (admin.js tính y hệt)
 *  - enc:  mã hoá nguồn phát trước khi đồng bộ; máy chủ không có khoá này nên không đọc được
 */
object Crypto {
    class Keys(val auth: String, val enc: ByteArray)

    fun derive(email: String, password: String): Keys {
        val salt = ("ancarauto:v1:" + email.trim().lowercase()).toByteArray()
        val chars = Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray()
        val master = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(chars, salt, 600_000, 256)).encoded
        return Keys(hex(hmac(master, "auth")), hmac(master, "enc"))
    }

    private fun hmac(key: ByteArray, msg: String): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(msg.toByteArray()) }

    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    fun randomHex(n: Int) = hex(ByteArray(n).also { SecureRandom().nextBytes(it) })

    fun seal(key: ByteArray, text: String): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }
        return Base64.encodeToString(iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    fun open(key: ByteArray, sealed: String): String? = runCatching {
        val b = Base64.decode(sealed, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, b, 0, 12)) }
        String(c.doFinal(b, 12, b.size - 12))
    }.getOrNull()
}
