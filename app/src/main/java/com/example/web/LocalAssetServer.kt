package com.example.web

import android.content.Context
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * Verwaltet das lokale Verzeichnis in `context.filesDir`, stellt den `WebViewAssetLoader`
 * über die virtuelle HTTPS-Domain `https://androidplatform.net` bereit und entpackt
 * die mitgelieferte Version von 5etools aus `assets/web_bundle.zip`.
 */
class LocalAssetServer(private val context: Context) {

  companion object {
    const val VIRTUAL_HOST = "androidplatform.net"
    const val BASE_URL = "https://$VIRTUAL_HOST/"
    const val HOME_URL = "${BASE_URL}index.html"
    const val SITE_DIR_NAME = "5etools"
    const val IMG_DIR_NAME = "img"
    const val BUNDLE_ASSET_NAME = "web_bundle.zip"
    private const val VERSION_MARKER_FILE = ".bundle_version"
    private const val BUNDLE_VERSION = 2
    private const val BUFFER_SIZE = 64 * 1024
  }

  val siteDir: File by lazy { File(context.filesDir, SITE_DIR_NAME).apply { mkdirs() } }
  val imgDir: File by lazy { File(siteDir, IMG_DIR_NAME).apply { mkdirs() } }

  /**
   * AssetLoader mit InternalStoragePathHandler:
   * Erlaubt JavaScript `fetch()`, ES-Modulen (.js/.mjs) und AJAX ohne file:// CORS-Restriktionen.
   */
  val assetLoader: WebViewAssetLoader by lazy {
    val internalHandler = WebViewAssetLoader.InternalStoragePathHandler(context, siteDir)
    val indexAwareHandler = DirectoryIndexPathHandler(siteDir, internalHandler)

    WebViewAssetLoader.Builder()
      .setDomain(VIRTUAL_HOST)
      .setHttpAllowed(false)
      .addPathHandler("/", indexAwareHandler)
      .build()
  }

  fun isBundleInstalled(): Boolean {
    val indexFile = File(siteDir, "index.html")
    val markerFile = File(siteDir, VERSION_MARKER_FILE)
    if (!indexFile.exists() || !markerFile.exists()) return false
    val installedVersion = markerFile.readText().trim().toIntOrNull() ?: 0
    return installedVersion >= BUNDLE_VERSION
  }

  /**
   * Entpackt `assets/web_bundle.zip` in `filesDir/5etools`, sofern noch nicht vorhanden
   * oder ein Reset angefordert wurde. Emittiert gedrosselte Fortschritts-Updates für die UI.
   */
  fun ensureBundleExtracted(forceReset: Boolean = false): Flow<BundleExtractionState> =
    flow {
      if (!forceReset && isBundleInstalled()) {
        emit(BundleExtractionState.Ready)
        return@flow
      }

      emit(BundleExtractionState.Extracting(progress = 0f, currentFile = "Vorbereitung..."))

      try {
        if (forceReset && siteDir.exists()) {
          siteDir.deleteRecursively()
        }
        siteDir.mkdirs()
        imgDir.mkdirs()

        // 1. Pass: Einträge zählen für eine exakte Fortschrittsanzeige
        val totalEntries = countZipEntries()
        if (totalEntries <= 0) {
          emit(BundleExtractionState.Error("Das mitgelieferte 5etools-Archiv ist leer oder beschädigt."))
          return@flow
        }

        // 2. Pass: Schnelles Streaming-Entpacken mit Zip-Slip-Schutz
        val rootCanonical = siteDir.canonicalPath
        val buffer = ByteArray(BUFFER_SIZE)
        var processed = 0
        var lastEmitTime = 0L

        context.assets.open(BUNDLE_ASSET_NAME).use { rawStream ->
          ZipInputStream(BufferedInputStream(rawStream, BUFFER_SIZE)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
              val entryName = entry.name.trimStart('/')
              val targetFile = File(siteDir, entryName)
              val targetCanonical = targetFile.canonicalPath

              // Zip-Slip Path Traversal verhindern
              if (
                targetCanonical != rootCanonical &&
                  !targetCanonical.startsWith(rootCanonical + File.separator)
              ) {
                throw SecurityException("Unsicherer ZIP-Pfad erkannt: $entryName")
              }

              if (entry.isDirectory) {
                targetFile.mkdirs()
              } else {
                targetFile.parentFile?.mkdirs()
                BufferedOutputStream(FileOutputStream(targetFile), BUFFER_SIZE).use { out ->
                  var bytesRead: Int
                  while (zis.read(buffer).also { bytesRead = it } != -1) {
                    out.write(buffer, 0, bytesRead)
                  }
                }
              }

              zis.closeEntry()
              processed++

              val now = System.currentTimeMillis()
              if (now - lastEmitTime >= 80L || processed == totalEntries) {
                lastEmitTime = now
                val progress = (processed.toFloat() / totalEntries.toFloat()).coerceIn(0f, 1f)
                emit(
                  BundleExtractionState.Extracting(
                    progress = progress,
                    currentFile = entryName.ifEmpty { "index.html" },
                  )
                )
              }
              entry = zis.nextEntry
            }
          }
        }

        File(siteDir, VERSION_MARKER_FILE).writeText(BUNDLE_VERSION.toString())
        emit(BundleExtractionState.Ready)
      } catch (e: Exception) {
        emit(
          BundleExtractionState.Error(
            e.localizedMessage ?: "Unbekannter Fehler beim Entpacken von 5etools."
          )
        )
      }
    }.flowOn(Dispatchers.IO)

  private fun countZipEntries(): Int {
    var count = 0
    context.assets.open(BUNDLE_ASSET_NAME).use { rawStream ->
      ZipInputStream(BufferedInputStream(rawStream, BUFFER_SIZE)).use { zis ->
        while (zis.nextEntry != null) {
          count++
          zis.closeEntry()
        }
      }
    }
    return count
  }

  /** Berechnet den aktuell belegten Speicherplatz in `filesDir/5etools` und `img/`. */
  suspend fun calculateStorageStats(): StorageStats =
    withContext(Dispatchers.IO) {
      if (!siteDir.exists()) return@withContext StorageStats()

      var totalBytes = 0L
      var imageBytes = 0L
      var fileCount = 0
      val imgCanonical = imgDir.canonicalPath

      siteDir.walkTopDown().forEach { file ->
        if (file.isFile && file.name != VERSION_MARKER_FILE && file.name != ".keep") {
          val len = file.length()
          totalBytes += len
          fileCount++
          if (file.canonicalPath.startsWith(imgCanonical + File.separator)) {
            imageBytes += len
          }
        }
      }

      StorageStats(
        totalBytes = totalBytes,
        imageBytes = imageBytes,
        fileCount = fileCount,
      )
    }

  /**
   * PathHandler-Wrapper, der:
   * 1. Verzeichnis-Pfade ("" oder "bestiary/") auf `index.html` abbildet
   * 2. Korrekte MIME-Typen (u. a. für `.mjs`, `.js`, `.json`, `.woff2`, `.svg`, `.webmanifest`)
   *    sicherstellt, damit ES-Module und Fonts in Chromium WebView fehlerfrei laden.
   */
  private class DirectoryIndexPathHandler(
    private val siteDir: File,
    private val delegate: WebViewAssetLoader.InternalStoragePathHandler,
  ) : WebViewAssetLoader.PathHandler {

    override fun handle(path: String): WebResourceResponse? {
      val cleanPath = path.trimStart('/')
      val resolvedPath =
        when {
          cleanPath.isEmpty() || cleanPath.endsWith("/") -> "${cleanPath}index.html"
          else -> {
            val candidateDir = File(siteDir, cleanPath)
            if (candidateDir.isDirectory && File(candidateDir, "index.html").exists()) {
              "$cleanPath/index.html"
            } else {
              cleanPath
            }
          }
        }

      val rootCanonical = siteDir.canonicalPath
      val targetFile = File(siteDir, resolvedPath)
      val targetCanonical = targetFile.canonicalPath
      if (
        targetCanonical != rootCanonical &&
          !targetCanonical.startsWith(rootCanonical + File.separator)
      ) {
        return emptyResponse(403, "Forbidden", "text/plain")
      }

      if (!targetFile.isFile) {
        // sw-injector.js ist im Release-Bundle nicht enthalten -> leeres JS zurückgeben
        if (resolvedPath == "sw-injector.js") {
          return emptyResponse(200, "OK", "application/javascript")
        }
        // Fehlende Dateien (z. B. optionale Bilder in img/) direkt mit 404 beantworten,
        // damit InternalStoragePathHandler keine FileNotFoundException ins Log schreibt.
        return emptyResponse(404, "Not Found", "text/plain")
      }

      val response = delegate.handle(resolvedPath)
      val ext = resolvedPath.substringAfterLast('.', "").lowercase()
      val explicitMime = MIME_OVERRIDES[ext]
      if (explicitMime != null) {
        response.mimeType = explicitMime
        if (
          explicitMime.startsWith("text/") ||
            explicitMime == "application/javascript" ||
            explicitMime == "application/json" ||
            explicitMime == "application/manifest+json"
        ) {
          response.encoding = "utf-8"
        }
      }
      val headers = (response.responseHeaders ?: emptyMap()).toMutableMap()
      headers.putIfAbsent("Access-Control-Allow-Origin", "*")
      response.responseHeaders = headers
      return response
    }

    private fun emptyResponse(
      statusCode: Int,
      reasonPhrase: String,
      mimeType: String,
    ): WebResourceResponse {
      return WebResourceResponse(
        mimeType,
        "utf-8",
        statusCode,
        reasonPhrase,
        mapOf("Access-Control-Allow-Origin" to "*"),
        java.io.ByteArrayInputStream(ByteArray(0)),
      )
    }

    companion object {
      private val MIME_OVERRIDES =
        mapOf(
          "html" to "text/html",
          "htm" to "text/html",
          "js" to "application/javascript",
          "mjs" to "application/javascript",
          "css" to "text/css",
          "json" to "application/json",
          "webmanifest" to "application/manifest+json",
          "svg" to "image/svg+xml",
          "png" to "image/png",
          "jpg" to "image/jpeg",
          "jpeg" to "image/jpeg",
          "webp" to "image/webp",
          "gif" to "image/gif",
          "ico" to "image/x-icon",
          "woff2" to "font/woff2",
          "woff" to "font/woff",
          "ttf" to "font/ttf",
          "otf" to "font/otf",
          "opus" to "audio/ogg",
          "xml" to "application/xml",
          "hbs" to "text/plain",
          "txt" to "text/plain",
          "md" to "text/markdown",
        )
    }
  }
}

sealed interface BundleExtractionState {
  data object Idle : BundleExtractionState

  data class Extracting(val progress: Float, val currentFile: String) : BundleExtractionState

  data object Ready : BundleExtractionState

  data class Error(val message: String) : BundleExtractionState
}

data class StorageStats(
  val totalBytes: Long = 0L,
  val imageBytes: Long = 0L,
  val fileCount: Int = 0,
)
