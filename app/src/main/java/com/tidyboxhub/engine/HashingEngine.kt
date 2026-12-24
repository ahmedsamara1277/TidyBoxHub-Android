package com.tidyboxhub.engine

import java.io.InputStream
import java.security.MessageDigest

/**
 * Hashing utilities matching the desktop Python logic:
 * - Partial hash (size + first 8 KB) for fast candidate filtering
 * - Full content hash (SHA-256) for exact duplicate detection
 * - dHash (difference hash) for visual image similarity
 */
object HashingEngine {

    private const val PARTIAL_BYTES = 8192

    /** Fast fingerprint: file size + first 8 KB → hex string */
    fun partialHash(stream: InputStream, sizeBytes: Long): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(sizeBytes.toString().toByteArray())
        val buf = ByteArray(PARTIAL_BYTES)
        val read = stream.read(buf)
        if (read > 0) {
            digest.update(buf, 0, read)
        }
        return digest.digest().toHex()
    }

    /**
     * Full content hash (SHA-256).
     * Desktop uses BLAKE2b; on Android we use SHA-256 which is equally collision-resistant
     * for practical duplicate detection and is available on all API levels.
     */
    fun fullContentHash(stream: InputStream, isCancelled: () -> Boolean = { false }): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) {
            if (isCancelled()) return null
            val n = stream.read(buf)
            if (n <= 0) break
            digest.update(buf, 0, n)
        }
        return digest.digest().toHex()
    }

    /** Short stable hash of a path (6 hex chars) – useful for logging / display */
    fun shortPathHash(path: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(path.toByteArray(Charsets.UTF_8))
        return digest.digest().toHex().take(6)
    }

    // ------------------------------------------------------------------
    // Perceptual dHash (difference hash) – 9×8 grayscale → 64-bit
    // ------------------------------------------------------------------

    /**
     * Compute a 64-bit dHash from a 9×8 = 72 luminance values (row-major).
     * Each bit is 1 when luminance[i] > luminance[i+1] inside the same row.
     */
    fun computeDHashFromLuminance(luminance: IntArray): Long {
        require(luminance.size >= 72) { "Need at least 72 luminance values (9×8)" }
        var hash = 0L
        var bit = 0
        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val left = luminance[row * 9 + col]
                val right = luminance[row * 9 + col + 1]
                if (left > right) {
                    hash = hash or (1L shl bit)
                }
                bit++
            }
        }
        return hash
    }

    /** Hamming distance between two 64-bit hashes */
    fun hammingDistance(a: Long, b: Long): Int {
        return java.lang.Long.bitCount(a xor b)
    }

    /** Similarity percentage (100 = identical, 0 = completely different) */
    fun similarityPercent(a: Long, b: Long): Int {
        val dist = hammingDistance(a, b)
        return ((64 - dist) * 100) / 64
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private fun ByteArray.toHex(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }
}
