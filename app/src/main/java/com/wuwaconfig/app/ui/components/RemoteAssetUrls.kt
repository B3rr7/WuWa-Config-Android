package com.wuwaconfig.app.ui.components

/**
 * Builds GitHub raw URLs for the asset directories the scheduled workflow
 * publishes.
 *
 * Bundled assets stay the first choice so the UI is instant and works offline.
 * These URLs are only used when a filename is missing from the bundle; Coil
 * downloads and caches them, and a 404 leaves the caller's placeholder visible.
 *
 * Pure string logic so the URL shape is testable without a Context or network.
 */
object RemoteAssetUrls {
    private const val GACHA_AVATAR_DIR = "gacha_avatars"
    private const val MATERIAL_ICON_DIR = "material_icons"

    fun portrait(
        baseUrl: String,
        filename: String,
    ): String? = assetUrl(baseUrl, GACHA_AVATAR_DIR, filename)

    fun materialIcon(
        baseUrl: String,
        filename: String,
    ): String? = assetUrl(baseUrl, MATERIAL_ICON_DIR, filename)

    private fun assetUrl(
        baseUrl: String,
        directory: String,
        filename: String,
    ): String? {
        val root = baseUrl.trim().trimEnd('/')
        val file = filename.trim().removePrefix("/")
        if (root.isEmpty() || file.isEmpty()) return null
        return "$root/$directory/$file"
    }
}
