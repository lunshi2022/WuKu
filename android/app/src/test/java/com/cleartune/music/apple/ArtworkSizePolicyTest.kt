package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtworkSizePolicyTest {
    @Test
    fun smallSurfacesUseThe150VariantOnKnownCoverPaths() {
        assertEquals(150, KugouArtworkSizePolicy.targetVariant(163))
        assertEquals(150, KugouArtworkSizePolicy.targetVariant(200))
        assertEquals(400, KugouArtworkSizePolicy.targetVariant(201))
        assertNull(KugouArtworkSizePolicy.targetVariant(0))

        assertEquals(
            "https://imge.kugou.com/stdmusic/150/20250101/cover.jpg",
            KugouArtworkSizePolicy.rewrite("https://imge.kugou.com/stdmusic/400/20250101/cover.jpg", 163),
        )
        assertEquals(
            "https://imge.kugou.com/soft/collection/150/20250101/list.jpg",
            KugouArtworkSizePolicy.rewrite("https://imge.kugou.com/soft/collection/400/20250101/list.jpg", 150),
        )
        assertEquals(
            "https://imge.kugou.com/mcommon/150/20220112/banner.png",
            KugouArtworkSizePolicy.rewrite("https://imge.kugou.com/mcommon/320/20220112/banner.png", 120),
        )
        assertEquals(
            "https://c1.kgimg.com/custom/150/20250101/custom.jpg",
            KugouArtworkSizePolicy.rewrite("https://c1.kgimg.com/custom/320/20250101/custom.jpg", 160),
        )
        assertEquals(
            "https://singerimg.kugou.com/uploadpic/softhead/150/20250101/avatar.jpg",
            KugouArtworkSizePolicy.rewrite("https://singerimg.kugou.com/uploadpic/softhead/400/20250101/avatar.jpg", 140),
        )
    }

    @Test
    fun largeSurfacesStayOnThe400BaselineAndOnlyDowngradeOversizedVariants() {
        assertNull(
            KugouArtworkSizePolicy.rewrite("https://imge.kugou.com/stdmusic/400/20250101/cover.jpg", 600),
        )
        assertEquals(
            "https://imge.kugou.com/stdmusic/400/20250101/cover.jpg",
            KugouArtworkSizePolicy.rewrite("https://imge.kugou.com/stdmusic/640/20250101/cover.jpg", 600),
        )
        assertNull(
            KugouArtworkSizePolicy.rewrite("https://imge.kugou.com/stdmusic/150/20250101/cover.jpg", 600),
        )
    }

    @Test
    fun queryStringsArePreservedAndSignedOrUnknownUrlsAreLeftAlone() {
        assertEquals(
            "https://imge.kugou.com/stdmusic/150/20250101/cover.jpg?imageView2/1",
            KugouArtworkSizePolicy.rewrite("https://imge.kugou.com/stdmusic/400/20250101/cover.jpg?imageView2/1", 150),
        )
        assertNull(
            KugouArtworkSizePolicy.rewrite(
                "https://imge.kugou.com/stdmusic/400/20250101/cover.jpg?x-amz-signature=abc",
                150,
            ),
        )
        assertNull(KugouArtworkSizePolicy.rewrite("https://example.invalid/stdmusic/400/cover.jpg", 150))
        assertNull(KugouArtworkSizePolicy.rewrite("https://imge.kugou.com/kugouicon/165/icon.jpg", 150))
        assertNull(KugouArtworkSizePolicy.rewrite("https://imge.kugou.com/stdmusic/{size}/cover.jpg", 150))
        // Comment image CDNs never match cover-size rewrite rules.
        assertNull(
            KugouArtworkSizePolicy.rewrite("https://cmtimgbssdl.cloud.kugou.com/0b021e/photo.jpg", 150),
        )
        assertNull(
            KugouArtworkSizePolicy.rewrite("https://ugcportraitbssdl.tx.kugou.com/photo.jpg", 150),
        )
        assertNull(
            KugouArtworkSizePolicy.rewrite("https://webimg.bssdl.kugou.com/photo.jpg", 150),
        )
    }
}
