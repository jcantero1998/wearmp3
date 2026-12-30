package com.wearmp3.shared.transfer

data class ByteRange(
    val start: Long,
    val endInclusive: Long,
) {
    val length: Long get() = endInclusive - start + 1L
}

sealed interface RangeParseResult {
    data object Full : RangeParseResult
    data class Partial(val range: ByteRange) : RangeParseResult
    data object Unsatisfiable : RangeParseResult
}

/**
 * RFC 9110 single-range parser supporting `bytes=X-`, `bytes=X-Y`, and suffix ranges `bytes=-N`.
 */
object HttpRangeParser {
    private const val BYTES_PREFIX = "bytes="

    fun parse(rangeHeader: String?, contentLength: Long): RangeParseResult {
        if (rangeHeader.isNullOrBlank()) return RangeParseResult.Full
        if (contentLength <= 0L) return RangeParseResult.Unsatisfiable

        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith(BYTES_PREFIX, ignoreCase = true)) {
            return RangeParseResult.Unsatisfiable
        }

        val spec = trimmed.substring(BYTES_PREFIX.length).trim()
        // Reject multi-range requests cleanly for simple streaming semantics.
        if (spec.isEmpty() || spec.contains(',')) return RangeParseResult.Unsatisfiable

        val dashIndex = spec.indexOf('-')
        if (dashIndex < 0) return RangeParseResult.Unsatisfiable

        val startPart = spec.substring(0, dashIndex).trim()
        val endPart = spec.substring(dashIndex + 1).trim()

        return when {
            startPart.isEmpty() && endPart.isEmpty() -> RangeParseResult.Unsatisfiable
            // Suffix range: bytes=-N (last N bytes)
            startPart.isEmpty() -> {
                val suffixLength = endPart.toLongOrNull() ?: return RangeParseResult.Unsatisfiable
                if (suffixLength <= 0L) return RangeParseResult.Unsatisfiable
                val start = (contentLength - suffixLength).coerceAtLeast(0L)
                RangeParseResult.Partial(ByteRange(start, contentLength - 1L))
            }
            // Open-ended range: bytes=X-
            endPart.isEmpty() -> {
                val start = startPart.toLongOrNull() ?: return RangeParseResult.Unsatisfiable
                if (start < 0L || start >= contentLength) return RangeParseResult.Unsatisfiable
                RangeParseResult.Partial(ByteRange(start, contentLength - 1L))
            }
            // Closed range: bytes=X-Y
            else -> {
                val start = startPart.toLongOrNull() ?: return RangeParseResult.Unsatisfiable
                val end = endPart.toLongOrNull() ?: return RangeParseResult.Unsatisfiable
                if (start < 0L || end < start || start >= contentLength) {
                    return RangeParseResult.Unsatisfiable
                }
                RangeParseResult.Partial(
                    ByteRange(start, end.coerceAtMost(contentLength - 1L)),
                )
            }
        }
    }
}
