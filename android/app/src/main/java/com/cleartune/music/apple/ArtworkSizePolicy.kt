package com.cleartune.music.apple

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.size.Dimension

/**
 * Chooses the CDN thumbnail variant from the pixels a surface actually asked
 * for. KuGou's public image hosts expose 150px and 400px variants for the
 * cover/avatar paths we use; keeping small rows on 150 cuts bytes and decode
 * cost, while heroes and player art stay on the 400px baseline. Signed URLs
 * and unknown paths are never rewritten.
 */
internal object KugouArtworkSizePolicy {
    const val SMALL_VARIANT_PX = 150
    const val LARGE_VARIANT_PX = 400
    private const val SMALL_REQUEST_MAX_PX = 200

    private val sizedPaths = listOf(
        Regex("""^(https?://imge\.kugou\.com/(?:stdmusic|soft/collection|mcommon))/(\d{2,4})(/.*)$"""),
        Regex("""^(https?://c1\.kgimg\.com/custom)/(\d{2,4})(/.*)$"""),
        Regex("""^(https?://singerimg\.kugou\.com/uploadpic/softhead)/(\d{2,4})(/.*)$"""),
    )
    private val signedQuery = Regex(
        """(?:^|&)(?:sign|signature|auth|auth_key|token|expires|expire|x-amz-signature|x-oss-signature)=[^&]+""",
    )

    fun targetVariant(requestedPx: Int): Int? = when {
        requestedPx <= 0 -> null
        requestedPx <= SMALL_REQUEST_MAX_PX -> SMALL_VARIANT_PX
        else -> LARGE_VARIANT_PX
    }

    fun rewrite(url: String, requestedPx: Int): String? {
        if (url.contains('{') || url.contains('}')) return null
        val query = url.substringAfter('?', "")
        if (query.isNotEmpty() && signedQuery.containsMatchIn(query.lowercase())) return null
        val target = targetVariant(requestedPx) ?: return null
        for (pattern in sizedPaths) {
            val match = pattern.matchEntire(url) ?: continue
            val current = match.groupValues[2].toIntOrNull() ?: return null
            if (current <= target) return null
            return "${match.groupValues[1]}/$target${match.groupValues[3]}"
        }
        return null
    }
}

internal class KugouArtworkSizeInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val originalUrl = chain.request.data as? String
        if (originalUrl != null) {
            val requested = maxOf(
                (chain.size.width as? Dimension.Pixels)?.px ?: 0,
                (chain.size.height as? Dimension.Pixels)?.px ?: 0,
            )
            val rewritten = KugouArtworkSizePolicy.rewrite(originalUrl, requested)
            if (rewritten != null && rewritten != originalUrl) {
                val result = chain.withRequest(chain.request.newBuilder().data(rewritten).build()).proceed()
                if (result !is ErrorResult) return result
            }
        }
        return chain.proceed()
    }
}
