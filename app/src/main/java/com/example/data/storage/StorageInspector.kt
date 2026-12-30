package com.example.data.storage

import android.content.Context
import android.os.StatFs
import com.example.data.local.AppDatabase
import com.example.domain.model.StorageBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Safely computes disk usage across Personal AI's app-private directories and provides
 * temporary-cache cleanup that never removes saved user data, images, documents, or models.
 */
object StorageInspector {

  private const val MODELS_DIR = "models"
  private const val IMAGES_DIR = "attachments"
  private const val IMAGE_THUMBS_DIR = "image_thumbs"
  private const val VISION_CACHE_DIR = "vision_cache"
  private const val DOCUMENTS_DIR = "documents"
  private const val EMAIL_ATTACHMENTS_DIR = "email_attachments"
  private const val CAMERA_CACHE_DIR = "camera_captures"
  private const val LEGACY_ENGINE_CACHE_DIR = "litertlm_cache"

  private val ENGINE_CACHE_FILE_SUFFIXES = listOf(
    ".xnnpack_cache",
    "_mldrift_weight_cache.bin",
    "_mldrift_program_cache.bin",
    ".program_cache",
    ".mdwc",
    ".clcache",
  )

  fun inspect(
    context: Context,
    downloadedModelCount: Int = 0,
    conversationCount: Int = 0,
    messageCount: Int = 0,
    memoryCount: Int = 0,
    imageCount: Int = 0,
    documentCount: Int = 0,
    savedToolResultCount: Int = 0,
    emailDraftCount: Int = 0,
  ): StorageBreakdown {
    val modelsBytes = dirSizeBytes(File(context.filesDir, MODELS_DIR))
    val dbBytes = databaseSizeBytes(context)
    val imageBytes = dirSizeBytes(File(context.filesDir, IMAGES_DIR)) +
      dirSizeBytes(File(context.filesDir, IMAGE_THUMBS_DIR))
    val documentBytes = dirSizeBytes(File(context.filesDir, DOCUMENTS_DIR))
    val emailAttBytes = dirSizeBytes(File(context.filesDir, EMAIL_ATTACHMENTS_DIR))
    val tempCacheBytes = temporaryCacheSizeBytes(context)

    val (availBytes, totalBytes) = readDeviceStorage(context.filesDir)

    return StorageBreakdown(
      modelsBytes = modelsBytes,
      downloadedModelCount = downloadedModelCount,
      databaseBytes = dbBytes,
      imageFilesBytes = imageBytes,
      imageCount = imageCount,
      documentFilesBytes = documentBytes,
      documentCount = documentCount,
      emailAttachmentsBytes = emailAttBytes,
      tempCacheBytes = tempCacheBytes,
      conversationCount = conversationCount,
      messageCount = messageCount,
      memoryCount = memoryCount,
      savedToolResultCount = savedToolResultCount,
      emailDraftCount = emailDraftCount,
      deviceAvailableBytes = availBytes,
      deviceTotalBytes = totalBytes,
    )
  }

  fun temporaryCacheSizeBytes(context: Context): Long {
    val visionCache = File(context.filesDir, VISION_CACHE_DIR)
    val cacheDir = context.cacheDir
    return dirSizeBytes(visionCache) + dirSizeBytes(cacheDir)
  }

  /**
   * Deletes ONLY temporary processing caches (`cacheDir`, `camera_captures`, and `vision_cache`).
   * Preserves downloaded models, Room database, saved conversations, original images,
   * thumbnails, documents, and email attachments.
   */
  suspend fun clearTemporaryCachesOnly(context: Context): Long = withContext(Dispatchers.IO) {
    val before = temporaryCacheSizeBytes(context)
    runCatching {
      clearDirectoryContents(File(context.filesDir, VISION_CACHE_DIR))
      clearDirectoryContents(File(context.cacheDir, CAMERA_CACHE_DIR))
      clearDirectoryContents(context.cacheDir)
    }
    val after = temporaryCacheSizeBytes(context)
    (before - after).coerceAtLeast(0L)
  }

  /**
   * Deletes unreferenced files inside `attachments`, `image_thumbs`, `vision_cache`,
   * and `documents` that are no longer tracked by any Room row. Never touches models,
   * database files, or email attachments.
   */
  suspend fun pruneOrphanedFiles(
    context: Context,
    validCanonicalPaths: Set<String>,
  ): Pair<Int, Long> = withContext(Dispatchers.IO) {
    var deletedCount = 0
    var freedBytes = 0L
    val managedDirs = listOf(
      File(context.filesDir, IMAGES_DIR),
      File(context.filesDir, IMAGE_THUMBS_DIR),
      File(context.filesDir, VISION_CACHE_DIR),
      File(context.filesDir, DOCUMENTS_DIR),
    )
    managedDirs.forEach { dir ->
      if (!dir.exists()) return@forEach
      dir.walkTopDown().filter { it.isFile }.forEach { file ->
        val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        if (canonical !in validCanonicalPaths && file.absolutePath !in validCanonicalPaths) {
          val size = file.length()
          if (runCatching { file.delete() }.getOrDefault(false)) {
            deletedCount++
            freedBytes += size
          }
        }
      }
    }
    deletedCount to freedBytes
  }

  /**
   * Deletes any legacy LiteRT-LM weight/shader caches (`cacheDir/litertlm_cache` or stray
   * `.xnnpack_cache` / `_mldrift_*` files in `cacheDir` or `files/models/`). Never deletes
   * `.litertlm` model weights or `.part` resume downloads.
   */
  fun clearLegacyEngineCache(context: Context): Long {
    var freed = 0L
    val legacyDir = File(context.cacheDir, LEGACY_ENGINE_CACHE_DIR)
    if (legacyDir.exists()) {
      freed += dirSizeBytes(legacyDir)
      runCatching { legacyDir.deleteRecursively() }
    }
    listOf(context.cacheDir, File(context.filesDir, MODELS_DIR)).forEach { dir ->
      if (!dir.exists()) return@forEach
      dir.listFiles()?.forEach { file ->
        if (file.isFile && isEngineDiskCacheArtifact(file.name)) {
          val size = file.length()
          if (runCatching { file.delete() }.getOrDefault(false)) {
            freed += size
          }
        }
      }
    }
    return freed
  }

  internal fun isEngineDiskCacheArtifact(fileName: String): Boolean {
    if (fileName.endsWith(".litertlm", ignoreCase = true) ||
      fileName.endsWith(".part", ignoreCase = true)
    ) {
      return false
    }
    return ENGINE_CACHE_FILE_SUFFIXES.any { suffix ->
      fileName.endsWith(suffix, ignoreCase = true)
    }
  }

  /**
   * Deletes temporary cache files (camera captures, vision previews, cacheDir files)
   * older than [maxAgeMs], plus any legacy LiteRT-LM weight/program disk caches.
   * Preserves active recent files and downloaded AI models.
   */
  suspend fun clearExpiredTempFiles(
    context: Context,
    maxAgeMs: Long = 24L * 60L * 60L * 1000L,
    nowMs: Long = System.currentTimeMillis(),
  ): Long = withContext(Dispatchers.IO) {
    val cutoff = nowMs - maxAgeMs
    var freed = clearLegacyEngineCache(context)
    listOf(
      File(context.filesDir, VISION_CACHE_DIR),
      File(context.cacheDir, CAMERA_CACHE_DIR),
      context.cacheDir,
    ).forEach { dir ->
      if (!dir.exists()) return@forEach
      dir.walkTopDown().filter { file ->
        file.isFile && file.lastModified() < cutoff
      }.forEach { file ->
        val size = file.length()
        if (runCatching { file.delete() }.getOrDefault(false)) {
          freed += size
        }
      }
    }
    freed
  }

  /**
   * Shrinks the local SQLite database file and WAL log after bulk deletions.
   */
  suspend fun compactDatabase(context: Context): Unit = withContext(Dispatchers.IO) {
    runCatching {
      val db = AppDatabase.getInstance(context).openHelper.writableDatabase
      db.query("PRAGMA wal_checkpoint(TRUNCATE)").close()
      db.execSQL("VACUUM")
    }
    Unit
  }

  private fun databaseSizeBytes(context: Context): Long {
    val dbFile = context.getDatabasePath(AppDatabase.DB_NAME)
    val dbWal = context.getDatabasePath("${AppDatabase.DB_NAME}-wal")
    val dbShm = context.getDatabasePath("${AppDatabase.DB_NAME}-shm")
    return listOf(dbFile, dbWal, dbShm)
      .sumOf { file -> runCatching { if (file.exists()) file.length() else 0L }.getOrDefault(0L) }
  }

  private fun dirSizeBytes(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    return runCatching {
      dir.walkTopDown()
        .filter { it.isFile }
        .sumOf { it.length() }
    }.getOrDefault(0L)
  }

  private fun clearDirectoryContents(dir: File?) {
    if (dir == null || !dir.exists()) return
    dir.listFiles()?.forEach { child ->
      runCatching {
        if (child.isDirectory) {
          child.deleteRecursively()
        } else {
          child.delete()
        }
      }
    }
  }

  private fun readDeviceStorage(path: File): Pair<Long, Long> =
    runCatching {
      if (!path.exists()) path.mkdirs()
      val stat = StatFs(path.absolutePath)
      stat.availableBytes to stat.totalBytes
    }.getOrDefault(0L to 0L)
}
