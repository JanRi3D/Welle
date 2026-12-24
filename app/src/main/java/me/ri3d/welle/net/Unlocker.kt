package me.ri3d.welle.net

import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Opens a file that is locked with AES-128, piece by piece as it comes. */
internal class Unlocker(key: ByteArray, start: ByteArray) {
    private val cipher = Cipher.getInstance("AES/CBC/NoPadding").apply {
        init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(start))
    }

    /** The last block is filled up with bytes that do not belong to the file, so it stays here until [end]. */
    private var last = ByteArray(0)

    fun open(data: ByteArray, count: Int): ByteArray {
        val plain = last + (cipher.update(data, 0, count) ?: return ByteArray(0))
        val sure = maxOf(0, plain.size - BLOCK)
        last = plain.copyOfRange(sure, plain.size)
        return plain.copyOf(sure)
    }

    fun end(): ByteArray {
        val rest = try {
            last + (cipher.doFinal() ?: ByteArray(0))
        } catch (e: GeneralSecurityException) {
            last // it was cut off within a block
        }
        val filling = rest.lastOrNull()?.toInt() ?: 0
        return if (filling in 1..minOf(BLOCK, rest.size)) rest.copyOf(rest.size - filling) else rest
    }

    private companion object {
        const val BLOCK = 16
    }
}
