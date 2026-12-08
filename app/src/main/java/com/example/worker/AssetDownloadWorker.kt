package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.web.LocalAssetServer
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Hintergrund-Worker zum Herunterladen, Verifizieren und Entpacken von 5etools-Bildpaketen
 * (`img/`) oder Webseiten-Updates (`/`) als ZIP-Archiv.
 *
 * Löscht das heruntergeladene ZIP-Archiv zwingend nach erfolgreichem, verifiziertem Entpacken
 * sowie bei Fehlern oder Abbruch im `finally`-Block.
 */
class AssetDownloadWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val UNIQUE_WORK_NAME = "five_tools_asset_download"

    const val KEY_DOWNLOAD_URL = "download_url"
    const val KEY_TARGET_MODE = "target_mode"

    const val MODE_IMAGES = "images"
    const val MODE_SITE_UPDATE = "site_update"

    const val KEY_PHASE = "phase"
    const val KEY_PROGRESS_PERCENT = "progress_percent"
    const val KEY_BYTES_READ = "bytes_read"
    const val KEY_TOTAL_BYTES = "total_bytes"
    const val KEY_EXTRACTED_FILES = "extracted_files"
    const val KEY_ERROR_MESSAGE = "error_message"

    const val PHASE_DOWNLOADING = "downloading"
    const val PHASE_VERIFYING = "verifying"
    const val PHASE_EXTRACTING = "extracting"
    const val PHASE_DONE = "done"

    private const val BUFFER_SIZE = 32 * 1024
    private val KNOWN_SITE_ROOT_FOLDERS = setOf("css", "js", "data", "img", "fonts", "font", "audio")
  }

  private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(25, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()
  }

  override suspend fun doWork(): Result =
    withContext(Dispatchers.IO) {
      val downloadUrl = inputData.getString(KEY_DOWNLOAD_URL)?.trim().orEmpty()
      val targetMode = inputData.getString(KEY_TARGET_MODE) ?: MODE_IMAGES

      if (downloadUrl.isBlank() || (!downloadUrl.startsWith("http://") && !downloadUrl.startsWith("https://"))) {
        return@withContext Result.failure(
          workDataOf(KEY_ERROR_MESSAGE to "Ungültige Download-URL. Bitte http:// oder https:// verwenden.")
        )
      }

      val server = LocalAssetServer(applicationContext)
      val targetRootDir =
        if (targetMode == MODE_IMAGES) {
          server.imgDir.apply { mkdirs() }
        } else {
          server.siteDir.apply { mkdirs() }
        }

      // Temporäres Arbeitsverzeichnis in cacheDir; wird im finally-Block immer bereinigt
      val tempDir = File(applicationContext.cacheDir, "downloads_${UUID.randomUUID()}").apply { mkdirs() }
      val tempZipFile = File(tempDir, "package.zip")

      try {
        // 1. Download mit Fortschritts-Updates
        downloadZipWithProgress(downloadUrl, tempZipFile)

        // 2. Archiv-Verifikation (Integrität + Entry-Anzahl prüfen)
        setProgress(
          workDataOf(
            KEY_PHASE to PHASE_VERIFYING,
            KEY_PROGRESS_PERCENT to 0,
          )
        )
        val extractedCount = verifyAndExtractZip(tempZipFile, targetRootDir, targetMode)

        // 3. Erfolgreiches Entpacken verifiziert -> ZIP sofort löschen
        if (tempZipFile.exists()) {
          val deleted = tempZipFile.delete()
          if (!deleted) {
            tempZipFile.deleteOnExit()
          }
        }

        Result.success(
          workDataOf(
            KEY_PHASE to PHASE_DONE,
            KEY_PROGRESS_PERCENT to 100,
            KEY_EXTRACTED_FILES to extractedCount,
            KEY_TARGET_MODE to targetMode,
          )
        )
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        Result.failure(
          workDataOf(
            KEY_ERROR_MESSAGE to (e.localizedMessage ?: "Download oder Entpacken fehlgeschlagen.")
          )
        )
      } finally {
        // Speicherbereinigung auch bei Fehlern oder Abbruch garantieren
        if (tempZipFile.exists()) {
          tempZipFile.delete()
        }
        tempDir.deleteRecursively()
      }
    }

  private suspend fun downloadZipWithProgress(url: String, destination: File) {
    val request = Request.Builder().url(url).build()
    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        throw IOException("HTTP-Fehler ${response.code}: ${response.message}")
      }
      val body = response.body ?: throw IOException("Leere Server-Antwort.")
      val totalBytes = body.contentLength()
      var bytesReadTotal = 0L
      var lastReportedTime = 0L

      setProgress(
        workDataOf(
          KEY_PHASE to PHASE_DOWNLOADING,
          KEY_PROGRESS_PERCENT to 0,
          KEY_BYTES_READ to 0L,
          KEY_TOTAL_BYTES to totalBytes,
        )
      )

      BufferedInputStream(body.byteStream(), BUFFER_SIZE).use { input ->
        BufferedOutputStream(FileOutputStream(destination), BUFFER_SIZE).use { output ->
          val buffer = ByteArray(BUFFER_SIZE)
          var read: Int
          while (input.read(buffer).also { read = it } != -1) {
            if (isStopped) throw CancellationException("Download vom Nutzer abgebrochen.")
            output.write(buffer, 0, read)
            bytesReadTotal += read

            val now = System.currentTimeMillis()
            if (now - lastReportedTime >= 200L) {
              lastReportedTime = now
              val percent =
                if (totalBytes > 0L) {
                  ((bytesReadTotal * 100L) / totalBytes).toInt().coerceIn(0, 100)
                } else {
                  0
                }
              setProgress(
                workDataOf(
                  KEY_PHASE to PHASE_DOWNLOADING,
                  KEY_PROGRESS_PERCENT to percent,
                  KEY_BYTES_READ to bytesReadTotal,
                  KEY_TOTAL_BYTES to totalBytes,
                )
              )
            }
          }
        }
      }

      if (!destination.exists() || destination.length() == 0L) {
        throw IOException("Heruntergeladene ZIP-Datei ist leer.")
      }

      setProgress(
        workDataOf(
          KEY_PHASE to PHASE_DOWNLOADING,
          KEY_PROGRESS_PERCENT to 100,
          KEY_BYTES_READ to bytesReadTotal,
          KEY_TOTAL_BYTES to if (totalBytes > 0L) totalBytes else bytesReadTotal,
        )
      )
    }
  }

  private suspend fun verifyAndExtractZip(
    zipFile: File,
    targetRootDir: File,
    targetMode: String,
  ): Int {
    ZipFile(zipFile).use { zip ->
      val entries = zip.entries().asSequence().toList()
      val fileEntries = entries.filter { !it.isDirectory }
      if (fileEntries.isEmpty()) {
        throw IOException("Das ZIP-Archiv enthält keine gültigen Dateien.")
      }

      // Prüfen, ob alle Einträge in einem einzigen GitHub-Wrapper-Ordner liegen (z. B. "5etools-img-main/")
      val wrapperPrefix = detectCommonRootPrefix(fileEntries, targetMode)
      val targetCanonical = targetRootDir.canonicalPath
      val buffer = ByteArray(BUFFER_SIZE)
      var extractedCount = 0
      var lastReportedTime = 0L

      for ((index, entry) in fileEntries.withIndex()) {
        if (isStopped) throw CancellationException("Entpacken abgebrochen.")

        val relativePath = normalizeEntryPath(entry.name, wrapperPrefix, targetMode)
        if (relativePath.isBlank()) continue

        val outFile = File(targetRootDir, relativePath)
        val outCanonical = outFile.canonicalPath
        if (
          outCanonical != targetCanonical &&
            !outCanonical.startsWith(targetCanonical + File.separator)
        ) {
          throw SecurityException("Unsicherer Pfad im ZIP-Archiv: ${entry.name}")
        }

        outFile.parentFile?.mkdirs()
        zip.getInputStream(entry).use { input ->
          BufferedOutputStream(FileOutputStream(outFile), BUFFER_SIZE).use { output ->
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
              output.write(buffer, 0, read)
            }
          }
        }
        extractedCount++

        val now = System.currentTimeMillis()
        if (now - lastReportedTime >= 150L || index == fileEntries.lastIndex) {
          lastReportedTime = now
          val percent = (((index + 1) * 100f) / fileEntries.size).toInt().coerceIn(0, 100)
          setProgress(
            workDataOf(
              KEY_PHASE to PHASE_EXTRACTING,
              KEY_PROGRESS_PERCENT to percent,
              KEY_EXTRACTED_FILES to extractedCount,
            )
          )
        }
      }

      if (extractedCount == 0) {
        throw IOException("Es konnten keine Dateien aus dem Archiv extrahiert werden.")
      }
      return extractedCount
    }
  }

  private fun detectCommonRootPrefix(entries: List<ZipEntry>, targetMode: String): String? {
    val firstSegments =
      entries.mapNotNull { entry ->
        val clean = entry.name.trimStart('/')
        val slash = clean.indexOf('/')
        if (slash > 0) clean.substring(0, slash) else null
      }
    if (firstSegments.size != entries.size) return null
    val uniqueRoots = firstSegments.toSet()
    if (uniqueRoots.size != 1) return null

    val candidate = uniqueRoots.first()
    // Bei Webseiten-Updates echte Inhaltsordner wie "css/" oder "data/" nicht strippen
    if (targetMode == MODE_SITE_UPDATE && candidate.lowercase() in KNOWN_SITE_ROOT_FOLDERS) {
      return null
    }
    return "$candidate/"
  }

  private fun normalizeEntryPath(rawName: String, wrapperPrefix: String?, targetMode: String): String {
    var path = rawName.trimStart('/')
    if (wrapperPrefix != null && path.startsWith(wrapperPrefix)) {
      path = path.removePrefix(wrapperPrefix)
    }
    // Doppeltes "img/img/" verhindern, falls ein Bildpaket bereits mit "img/" beginnt
    if (targetMode == MODE_IMAGES && path.startsWith("img/")) {
      path = path.removePrefix("img/")
    }
    return path
  }
}
