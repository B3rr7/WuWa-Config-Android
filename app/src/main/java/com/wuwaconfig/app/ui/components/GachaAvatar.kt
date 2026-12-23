package com.wuwaconfig.app.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import coil3.compose.SubcomposeAsyncImage
import com.wuwaconfig.app.config.gameProfile

/** Scheme Coil resolves bundled assets through. */
private const val ASSET_URI_PREFIX = "file:///android_asset/"

/**
 * Character and weapon portraits for the gacha views.
 *
 * Portraits are read from bundled assets: `gacha_avatars/{slug}.webp` for characters
 * and `gacha_avatars/weapon_{slug}.webp` for weapons. Those files come from
 * `tools/download_gacha_avatars.py`, which discovers the roster from the wiki rather
 * than hardcoding it — so a new character is picked up by re-running the script, not
 * by editing code.
 *
 * The filename is derived from the name and the record's `resourceType`, so there is
 * no per-character entry anywhere in the app. That derivation is the whole point:
 * the roster is data, not code.
 *
 * When a portrait is missing locally the GitHub raw fallback is tried, then the
 * guide's official art when available. If none resolves, the grid shows a coloured
 * initial instead: most rows on a global account are 3★ materials whose wiki file
 * name does not match the name the gacha endpoint returns, so they resolve to
 * nothing, and a grid of broken-image icons would be worse than a grid of distinct,
 * legible initials.
 */
object GachaAvatar {
    internal const val ASSET_DIR = "gacha_avatars"

    /**
     * The filenames present in the asset directory, cached after the first read.
     *
     * Listing assets is a filesystem walk, so it happens once per process rather
     * than once per avatar. A failed listing yields an empty set, which degrades
     * every avatar to the initial rather than crashing the grid.
     */
    @Volatile
    private var officialArt: Map<String, String> = emptyMap()

    /** Publishes official art. Replaces the previous map wholesale. */
    fun setOfficialArt(map: Map<String, String>) {
        officialArt = map.filterValues { it.isNotBlank() }
    }

    /**
     * Official Kuro art for [name], or null when the guide has none for it.
     *
     * Official art only covers characters — the guide exposes no weapon data — so a
     * weapon always falls through to the bundled bundle even when the fetch
     * succeeded.
     */
    fun officialArtFor(
        name: String,
        resourceType: String,
    ): String? {
        if (resourceType.equals("Weapon", ignoreCase = true)) return null
        return officialArt[name]
    }

    @Volatile
    private var cachedAssets: Set<String>? = null

    private fun availableAssets(context: Context): Set<String> {
        cachedAssets?.let { return it }
        return synchronized(this) {
            cachedAssets
                ?: runCatching { context.assets.list(ASSET_DIR)?.toSet() ?: emptySet() }
                    .getOrDefault(emptySet())
                    .also { cachedAssets = it }
        }
    }

    /**
     * The bundled asset filename for [name], or null when it is not present.
     *
     * [resourceType] picks the prefix: the record endpoint labels characters
     * `Resonator` and weapons `Weapon`, and the script names the files to match.
     * Anything else is treated as a character, which is the common case.
     *
     * A leading `Weapon ` is stripped before slugifying. The gacha endpoint names
     * the base 3★ weapons `Weapon Broadblade41` while the wiki file is
     * `Broadblade41`, so without this the slug would carry a doubled `weapon_`
     * prefix and never match. Stripping is a no-op for a name that has no prefix,
     * so it is safe either way.
     */
    fun assetFile(
        context: Context,
        name: String,
        resourceType: String,
    ): String? = assetFilename(name, resourceType).takeIf { it in availableAssets(context) }

    /**
     * The filename the downloader would write for [name], whether or not this APK
     * bundles it. Used to build the GitHub raw fallback URL.
     */
    internal fun assetFilename(
        name: String,
        resourceType: String,
    ): String {
        val base = name.removePrefix("Weapon ").removePrefix("weapon ")
        val slug = base.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        return if (resourceType.equals("Weapon", ignoreCase = true)) {
            "weapon_$slug.webp"
        } else {
            "$slug.webp"
        }
    }

    /** GitHub raw fallback for [name], or null when remote asset loading is off. */
    internal fun remoteAssetUrl(
        baseUrl: String,
        name: String,
        resourceType: String,
    ): String? = RemoteAssetUrls.portrait(baseUrl, assetFilename(name, resourceType))
}

/**
 * The Coil models to try, in order, or an empty list to draw the coloured initial.
 *
 * A bundled asset is always preferred: it loads instantly and works offline. When
 * it is absent, the GitHub raw URL published by the scheduled workflow is next,
 * then Kuro's official art (when the guide has it) as a final fallback. The
 * composable walks this list on load errors, so a 404 for a not-yet-published
 * asset does not strand the avatar on a broken image.
 *
 * Pure and Context-free so the ordering is unit-testable. Deriving the asset
 * filename needs a `Context` (it lists `assets/`), which under
 * `unitTests.isReturnDefaultValues = true` would silently return an empty list and
 * make every assertion pass for the wrong reason.
 */
internal fun portraitModels(
    bundledAsset: String?,
    officialUrl: String?,
    remoteUrl: String? = null,
): List<String> =
    listOfNotNull(
        bundledAsset?.let { "$ASSET_URI_PREFIX${GachaAvatar.ASSET_DIR}/$it" },
        remoteUrl,
        officialUrl,
    ).filter(::isCoilLoadable).distinct()

/**
 * The first model Coil should load, or null to draw the coloured initial.
 *
 * Kept as the single-model accessor for callers/tests that only need the winning
 * source; the composable uses [portraitModels] so load failures can advance to
 * the next source.
 */
internal fun portraitModel(
    bundledAsset: String?,
    officialUrl: String?,
    remoteUrl: String? = null,
): String? = portraitModels(bundledAsset, officialUrl, remoteUrl).firstOrNull()

/**
 * Whether [model] is something Coil can resolve.
 *
 * Bundled assets use the `file:///android_asset/` fetcher and remote art uses
 * `coil-network-okhttp`. Anything else (for example a `content://` URI we have
 * not opted into) is rejected so it cannot render an empty circle with the
 * initial suppressed.
 */
internal fun isCoilLoadable(model: String?): Boolean = model != null && (model.startsWith(ASSET_URI_PREFIX) || model.startsWith("https://") || model.startsWith("http://"))

/** The model Coil should load, or a coloured initial when none resolves. */
@Composable
fun GachaAvatar(
    name: String,
    resourceType: String,
    size: Dp,
    modifier: Modifier = Modifier,
    /**
     * Whether to fall back to Kuro's CDN art (a network request) when no bundled
     * portrait exists. Enabled here because Kuro's guide is an allowed source for
     * the My Character and Pity Tracker features; bundled art is still preferred.
     */
    allowRemote: Boolean = true,
) {
    val context = LocalContext.current
    val official =
        remember(name, resourceType, allowRemote) {
            if (allowRemote) GachaAvatar.officialArtFor(name, resourceType) else null
        }
    val bundled = remember(name, resourceType) { GachaAvatar.assetFile(context, name, resourceType) }
    val remote =
        remember(name, resourceType, allowRemote) {
            if (allowRemote) {
                GachaAvatar.remoteAssetUrl(gameProfile().remoteAssetBaseUrl, name, resourceType)
            } else {
                null
            }
        }
    val models = remember(name, resourceType, bundled, remote, official) { portraitModels(bundled, official, remote) }
    if (models.isEmpty()) {
        AvatarInitial(name, size)
        return
    }
    var attempt by remember(models) { mutableIntStateOf(0) }
    val index = attempt.coerceIn(0, models.lastIndex)
    SubcomposeAsyncImage(
        model = models[index],
        contentDescription = name,
        modifier = modifier.size(size).clip(CircleShape),
        contentScale = ContentScale.Crop,
        loading = { AvatarInitial(name, size) },
        error = {
            if (index < models.lastIndex) {
                LaunchedEffect(models, index) { attempt = index + 1 }
            }
            AvatarInitial(name, size)
        },
    )
}

/** The coloured-initial fallback. */
@Composable
private fun AvatarInitial(
    name: String,
    size: Dp,
) {
    Box(
        Modifier.size(size).clip(CircleShape).background(avatarColor(name)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.trim().firstOrNull()?.uppercase() ?: "?",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * A stable colour for [name].
 *
 * Derived from the name rather than the pull count or position, so re-sorting the
 * grid does not recolour every row. Spread across a palette dark enough for a
 * white initial to stay legible.
 */
private fun avatarColor(name: String): Color {
    val palette =
        listOf(
            Color(0xFF5C6BC0),
            Color(0xFF26A69A),
            Color(0xFFEF5350),
            Color(0xFFAB47BC),
            Color(0xFF42A5F5),
            Color(0xFFFFA726),
            Color(0xFF66BB6A),
            Color(0xFFEC407A),
        )
    val index = (name.hashCode() and Int.MAX_VALUE) % palette.size
    return palette[index]
}
