package com.wuwaconfig.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pins the GitHub raw fallback URL shape used for missing bundled art.
 */
class RemoteAssetUrlsTest {
    private val base = "https://raw.githubusercontent.com/B3rr7/WuWa-Config-Android/main/app/src/main/assets"

    @Test
    fun `portrait url points at the gacha_avatars directory`() {
        assertEquals(
            "$base/gacha_avatars/lullaby.webp",
            RemoteAssetUrls.portrait(base, "lullaby.webp"),
        )
    }

    @Test
    fun `material url points at the material_icons directory`() {
        assertEquals(
            "$base/material_icons/shell_credit.webp",
            RemoteAssetUrls.materialIcon(base, "shell_credit.webp"),
        )
    }

    @Test
    fun `trailing slashes on the base are tolerated`() {
        assertEquals(
            "$base/gacha_avatars/lullaby.webp",
            RemoteAssetUrls.portrait("$base/", "/lullaby.webp"),
        )
    }

    @Test
    fun `blank base or filename disables the fallback`() {
        assertNull(RemoteAssetUrls.portrait(" ", "lullaby.webp"))
        assertNull(RemoteAssetUrls.materialIcon(base, " "))
    }
}
