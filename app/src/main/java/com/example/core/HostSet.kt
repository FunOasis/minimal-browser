package com.example.core

/**
 * Compact immutable set of hashed reversed hostnames using 64-bit FNV-1a hashes
 * stored in a sorted LongArray for O(log n) unsigned binary-search matching.
 */
class HostSet private constructor(private val hashes: LongArray) {

    val size: Int get() = hashes.size

    fun matches(host: String): Boolean {
        val n = host.length
        if (hashes.isEmpty() || n == 0) return false

        val lower = host.lowercase()
        var h = FNV_OFFSET
        var labelEnd = n
        var firstLabel = true

        while (labelEnd > 0) {
            var labelStart = labelEnd
            while (labelStart > 0 && lower[labelStart - 1] != '.') {
                labelStart--
            }

            if (!firstLabel) {
                h = (h xor DOT_CODE) * FNV_PRIME
            }

            for (i in labelStart until labelEnd) {
                h = (h xor lower[i].code.toLong()) * FNV_PRIME
            }

            if (containsHash(h)) return true

            firstLabel = false
            labelEnd = labelStart - 1
        }
        return false
    }

    private fun containsHash(target: Long): Boolean {
        var lo = 0
        var hi = hashes.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val cmp = java.lang.Long.compareUnsigned(hashes[mid], target)
            when {
                cmp == 0 -> return true
                cmp < 0 -> lo = mid + 1
                else -> hi = mid - 1
            }
        }
        return false
    }

    companion object {
        private const val FNV_OFFSET: Long = -0x340d631b7bdddcdbL // 0xcbf29ce484222325UL
        private const val FNV_PRIME: Long = 0x100000001b3L
        private const val DOT_CODE: Long = '.'.code.toLong()

        val EMPTY = HostSet(LongArray(0))

        private fun fnv1a64(s: String): Long {
            var h = FNV_OFFSET
            for (i in 0 until s.length) {
                h = (h xor s[i].code.toLong()) * FNV_PRIME
            }
            return h
        }

        private fun reverseHost(host: String): String {
            if (host.isEmpty()) return host
            val parts = host.split('.')
            if (parts.size == 1) return parts[0]
            val sb = StringBuilder(host.length)
            for (i in parts.indices.reversed()) {
                if (i != parts.lastIndex) sb.append('.')
                sb.append(parts[i])
            }
            return sb.toString()
        }

        fun from(hosts: Iterable<String>): HostSet {
            val list = ArrayList<Long>()
            for (host in hosts) {
                val cleaned = host.trim().lowercase()
                if (cleaned.isNotEmpty()) {
                    list.add(fnv1a64(reverseHost(cleaned)))
                }
            }
            if (list.isEmpty()) return EMPTY

            val arr = LongArray(list.size) { list[it] }
            // Sort by unsigned 64-bit value by flipping the sign bit (preserves unsigned order).
            for (i in arr.indices) arr[i] = arr[i] xor Long.MIN_VALUE
            arr.sort()
            var write = 0
            for (read in arr.indices) {
                val v = arr[read] xor Long.MIN_VALUE
                if (read == 0 || arr[read] != arr[read - 1]) {
                    arr[write++] = v
                }
            }
            return HostSet(if (write == arr.size) arr else arr.copyOf(write))
        }
    }
}
