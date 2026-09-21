package com.hades.safepath.map.offline

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.modules.OfflineTileProvider
import org.osmdroid.tileprovider.tilesource.FileBasedTileSource
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Prepares OsmDroid for offline rendering:
 * - Copies bundled archives from assets/tiles → filesDir/osmdroid/archives
 * - Configures memory + disk caches for zoom 8–16 (OOM-safe rapid pan/zoom)
 * - Builds an [OfflineTileProvider] when a .mbtiles / OsmDroid .zip is present
 *
 * Never opens an HTTP tile connection — disaster-safe by design.
 */
@Singleton
class OfflineTileRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    data class TileSetup(
        val hasLocalArchive: Boolean,
        val offlineProvider: OfflineTileProvider?,
        val tileSource: ITileSource,
        val archiveNames: List<String>,
        val message: String
    )

    private val baseDir: File
        get() = File(context.filesDir, "osmdroid").also { it.mkdirs() }

    private val archiveDir: File
        get() = File(baseDir, "archives").also { it.mkdirs() }

    private val cacheDir: File
        get() = File(baseDir, "tiles").also { it.mkdirs() }

    suspend fun prepare(): TileSetup = withContext(Dispatchers.IO) {
        configureCaches()
        copyBundledArchives()
        val archives = discoverArchives()
        if (archives.isEmpty()) {
            Log.w(TAG, "No offline tile archives found under ${archiveDir.absolutePath}")
            return@withContext TileSetup(
                hasLocalArchive = false,
                offlineProvider = null,
                tileSource = TileSourceFactory.DEFAULT_TILE_SOURCE,
                archiveNames = emptyList(),
                message = "No .mbtiles/.zip found — showing vector overlays only (fully offline)."
            )
        }

        val provider = runCatching {
            OfflineTileProvider(
                SimpleRegisterReceiver(context),
                archives.toTypedArray()
            )
        }.getOrElse {
            Log.w(TAG, "Failed to create OfflineTileProvider: ${it.message}")
            return@withContext TileSetup(
                hasLocalArchive = false,
                offlineProvider = null,
                tileSource = TileSourceFactory.DEFAULT_TILE_SOURCE,
                archiveNames = archives.map { f -> f.name },
                message = "Archives present but unreadable — overlays-only mode."
            )
        }

        val source = runCatching {
            FileBasedTileSource.getSource(archives.first().name)
        }.getOrNull() ?: TileSourceFactory.DEFAULT_TILE_SOURCE

        TileSetup(
            hasLocalArchive = true,
            offlineProvider = provider,
            tileSource = source,
            archiveNames = archives.map { it.name },
            message = "Offline basemap: ${archives.joinToString { it.name }}"
        )
    }

    /**
     * Bounds memory + disk tile caches so rapid pan/zoom across z8–16
     * cannot OOM mid-evacuation.
     */
    fun configureCaches() {
        val cfg = Configuration.getInstance()
        cfg.osmdroidBasePath = baseDir
        cfg.osmdroidTileCache = cacheDir
        cfg.userAgentValue = context.packageName

        cfg.tileFileSystemCacheMaxBytes = DISK_CACHE_MAX_BYTES
        cfg.tileFileSystemCacheTrimBytes = DISK_CACHE_TRIM_BYTES
        cfg.tileDownloadThreads = 2
        cfg.tileFileSystemThreads = 2
        cfg.cacheMapTileCount = MEMORY_TILE_COUNT
        cfg.expirationOverrideDuration = 365L * 24 * 60 * 60 * 1000
        cfg.isMapTileDownloaderFollowRedirects = false
    }

    private fun copyBundledArchives() {
        val assetNames = runCatching {
            context.assets.list(ASSETS_TILES_DIR)?.toList().orEmpty()
        }.getOrDefault(emptyList())

        assetNames
            .filter { name ->
                name.endsWith(".mbtiles", ignoreCase = true) ||
                    name.endsWith(".zip", ignoreCase = true) ||
                    name.endsWith(".sqlite", ignoreCase = true)
            }
            .forEach { name ->
                val out = File(archiveDir, name)
                if (out.exists() && out.length() > 0L) return@forEach
                runCatching {
                    context.assets.open("$ASSETS_TILES_DIR/$name").use { input ->
                        FileOutputStream(out).use { output -> input.copyTo(output) }
                    }
                    Log.d(TAG, "Copied asset tile archive → ${out.absolutePath}")
                }.onFailure {
                    Log.w(TAG, "Could not copy $name: ${it.message}")
                }
            }
    }

    private fun discoverArchives(): List<File> {
        val files = archiveDir.listFiles().orEmpty().toList() +
            baseDir.listFiles().orEmpty().toList()
        return files
            .filter { it.isFile }
            .filter {
                it.extension.equals("mbtiles", true) ||
                    it.extension.equals("zip", true) ||
                    it.extension.equals("sqlite", true)
            }
            .distinctBy { it.absolutePath }
            .sortedBy { it.name }
    }

    companion object {
        private const val TAG = "OfflineTileRepository"
        const val ASSETS_TILES_DIR = "tiles"
        const val ZOOM_MIN = 8
        const val ZOOM_MAX = 16
        private const val MEMORY_TILE_COUNT: Short = 81
        private const val DISK_CACHE_MAX_BYTES = 512L * 1024L * 1024L
        private const val DISK_CACHE_TRIM_BYTES = 384L * 1024L * 1024L
    }
}
