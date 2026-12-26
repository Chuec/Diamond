package dev.galeria.core.model.files

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Nunca se guarda el PIN, solo un resumen lento de calcular. */
object Pin {
    const val MIN_LENGTH = 4
    private const val ITERATIONS = 120_000

    fun isValid(pin: String) = pin.length in MIN_LENGTH..12 && pin.all { it in '0'..'9' }

    fun hash(pin: String): String {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        return listOf(ITERATIONS.toString(), encode(salt), encode(derive(pin, salt, ITERATIONS))).joinToString("$")
    }

    fun matches(pin: String, stored: String): Boolean {
        val (iterations, salt, hash) = stored.split('$').takeIf { it.size == 3 } ?: return false
        return MessageDigest.isEqual(derive(pin, Base64.getDecoder().decode(salt), iterations.toInt()), Base64.getDecoder().decode(hash))
    }

    /** Espera tras fallar: nada los 4 primeros intentos, luego 30 s que se duplican hasta 15 min. */
    fun waitSeconds(failures: Int): Long = if (failures < 5) 0 else minOf(30L shl minOf(failures - 5, 5), 900L)

    private fun encode(bytes: ByteArray) = Base64.getEncoder().withoutPadding().encodeToString(bytes)
    private fun derive(pin: String, salt: ByteArray, iterations: Int) =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, iterations, 256)).encoded
}
