package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.SettingsRepository
import com.example.ui.state.DownloadTargetMode
import com.example.ui.state.DownloadUiState
import com.example.web.LocalAssetServer
import com.example.web.StorageStats
import com.example.worker.AssetDownloadWorker
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  storageStats: StorageStats,
  downloadState: DownloadUiState,
  savedImagePackUrl: String,
  savedSiteUpdateUrl: String,
  lastSyncInfo: String?,
  onStartDownload: (url: String, mode: DownloadTargetMode) -> Unit,
  onCancelDownload: () -> Unit,
  onClearCache: () -> Unit,
  onResetBaseBundle: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedMode by remember { mutableStateOf(DownloadTargetMode.IMAGES) }
  var urlInput by remember { mutableStateOf(savedImagePackUrl) }
  var showResetDialog by remember { mutableStateOf(false) }

  LaunchedEffect(selectedMode, savedImagePackUrl, savedSiteUpdateUrl) {
    urlInput =
      if (selectedMode == DownloadTargetMode.IMAGES) savedImagePackUrl else savedSiteUpdateUrl
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .statusBarsPadding(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 640.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text = "Einstellungen",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )

      // 1. Asset-Downloader für Bildpakete & Updates
      SettingsSectionCard(
        title = "Asset-Downloader (ZIP)",
        icon = Icons.Outlined.CloudDownload,
      ) {
        Text(
          text =
            "Lädt Bildpakete oder vollständige Webseiten-Updates im Hintergrund herunter, entpackt sie direkt in den App-Speicher und löscht das ZIP-Archiv anschließend automatisch.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(12.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          DownloadTargetMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
              selected = selectedMode == mode,
              onClick = { if (!downloadState.isRunning) selectedMode = mode },
              shape = SegmentedButtonDefaults.itemShape(index, DownloadTargetMode.entries.size),
              enabled = !downloadState.isRunning,
              modifier = Modifier.testTag("mode_segment_${mode.workerValue}"),
            ) {
              Text(mode.label, maxLines = 1)
            }
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
          value = urlInput,
          onValueChange = { urlInput = it },
          label = {
            Text(
              if (selectedMode == DownloadTargetMode.IMAGES) "Bildpaket-ZIP URL"
              else "Webseiten-ZIP URL"
            )
          },
          placeholder = { Text("https://...") },
          singleLine = true,
          enabled = !downloadState.isRunning,
          textStyle = MaterialTheme.typography.labelSmall,
          modifier = Modifier.fillMaxWidth().testTag("download_url_input"),
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TextButton(
            onClick = {
              urlInput =
                if (selectedMode == DownloadTargetMode.IMAGES) {
                  SettingsRepository.DEFAULT_IMAGE_PACK_URL
                } else {
                  SettingsRepository.DEFAULT_SITE_UPDATE_URL
                }
            },
            enabled = !downloadState.isRunning,
          ) {
            Text("Standard-URL")
          }
          TextButton(
            onClick = { urlInput = "" },
            enabled = !downloadState.isRunning && urlInput.isNotEmpty(),
          ) {
            Text("Leeren")
          }
        }

        if (downloadState.isRunning) {
          Spacer(modifier = Modifier.height(8.dp))
          DownloadProgressPanel(downloadState = downloadState)
          Spacer(modifier = Modifier.height(12.dp))
          OutlinedButton(
            onClick = onCancelDownload,
            modifier = Modifier.fillMaxWidth().testTag("cancel_download_button"),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
          ) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Download abbrechen & bereinigen")
          }
        } else {
          Spacer(modifier = Modifier.height(8.dp))
          Button(
            onClick = { onStartDownload(urlInput, selectedMode) },
            enabled = urlInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth().testTag("start_download_button"),
          ) {
            Icon(Icons.Outlined.FolderZip, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Download & Entpacken starten")
          }
        }

        downloadState.successMessage?.let { msg ->
          Spacer(modifier = Modifier.height(10.dp))
          StatusNoticeRow(
            icon = Icons.Outlined.CheckCircle,
            text = msg,
            tint = MaterialTheme.colorScheme.tertiary,
          )
        }

        downloadState.errorMessage?.let { err ->
          Spacer(modifier = Modifier.height(10.dp))
          StatusNoticeRow(
            icon = Icons.Outlined.ErrorOutline,
            text = err,
            tint = MaterialTheme.colorScheme.error,
          )
        }
      }

      // 2. Speicher-Info & Reset
      SettingsSectionCard(
        title = "Lokaler Speicher",
        icon = Icons.Outlined.Storage,
      ) {
        StorageRow(label = "Gesamtbelegung", value = formatBytes(storageStats.totalBytes))
        Spacer(modifier = Modifier.height(6.dp))
        StorageRow(label = "Bildpaket (img/)", value = formatBytes(storageStats.imageBytes))
        Spacer(modifier = Modifier.height(6.dp))
        StorageRow(label = "Extrahierte Dateien", value = "${storageStats.fileCount}")
        if (!lastSyncInfo.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(6.dp))
          StorageRow(label = "Letztes Paket", value = lastSyncInfo)
        }

        HorizontalDivider(
          modifier = Modifier.padding(vertical = 12.dp),
          color = MaterialTheme.colorScheme.outlineVariant,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = onClearCache,
            modifier = Modifier.weight(1f).testTag("clear_cache_button"),
          ) {
            Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Cache leeren", maxLines = 1)
          }
          OutlinedButton(
            onClick = { showResetDialog = true },
            enabled = !downloadState.isRunning,
            colors =
              ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.weight(1f).testTag("reset_bundle_button"),
          ) {
            Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Zurücksetzen", maxLines = 1)
          }
        }
      }

      // 3. Host-Informationen
      SettingsSectionCard(
        title = "Lokaler WebView-Host",
        icon = Icons.Outlined.FolderZip,
      ) {
        StorageRow(label = "Virtuelle Origin", value = LocalAssetServer.BASE_URL)
        Spacer(modifier = Modifier.height(6.dp))
        StorageRow(label = "AssetLoader", value = "InternalStoragePathHandler")
        Spacer(modifier = Modifier.height(6.dp))
        StorageRow(label = "CORS / Fetch", value = "Aktiviert (HTTPS)")
      }

      Spacer(modifier = Modifier.height(8.dp))
    }
  }

  if (showResetDialog) {
    AlertDialog(
      onDismissRequest = { showResetDialog = false },
      title = { Text("Auf Basis-Version zurücksetzen?") },
      text = {
        Text(
          "Alle heruntergeladenen Updates und Bildpakete in filesDir/5etools werden entfernt und die mitgelieferte Basis-Version wird neu entpackt."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showResetDialog = false
            onResetBaseBundle()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_reset_button"),
        ) {
          Text("Zurücksetzen")
        }
      },
      dismissButton = {
        TextButton(onClick = { showResetDialog = false }) { Text("Abbrechen") }
      },
      modifier = Modifier.testTag("confirm_reset_dialog"),
    )
  }
}

@Composable
private fun DownloadProgressPanel(downloadState: DownloadUiState) {
  val phaseLabel =
    when (downloadState.phase) {
      AssetDownloadWorker.PHASE_DOWNLOADING -> "ZIP-Archiv wird heruntergeladen..."
      AssetDownloadWorker.PHASE_VERIFYING -> "Archiv-Integrität wird geprüft..."
      AssetDownloadWorker.PHASE_EXTRACTING -> "Dateien werden entpackt..."
      else -> "Verarbeitung läuft..."
    }

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .clip(MaterialTheme.shapes.small)
        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        .padding(12.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = phaseLabel,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = "${downloadState.progressPercent} %",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
      )
    }

    Spacer(modifier = Modifier.height(8.dp))

    if (
      downloadState.phase == AssetDownloadWorker.PHASE_VERIFYING ||
        (downloadState.phase == AssetDownloadWorker.PHASE_DOWNLOADING &&
          downloadState.totalBytes <= 0L)
    ) {
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.small)
      )
    } else {
      LinearProgressIndicator(
        progress = { (downloadState.progressPercent / 100f).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.small),
      )
    }

    Spacer(modifier = Modifier.height(6.dp))

    val detailText =
      when (downloadState.phase) {
        AssetDownloadWorker.PHASE_DOWNLOADING -> {
          val readMb = formatMb(downloadState.bytesRead)
          if (downloadState.totalBytes > 0L) {
            "$readMb / ${formatMb(downloadState.totalBytes)}"
          } else {
            "$readMb geladen"
          }
        }
        AssetDownloadWorker.PHASE_EXTRACTING -> "${downloadState.extractedFiles} Dateien extrahiert"
        else -> "Bitte warten..."
      }

    Text(
      text = detailText,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun SettingsSectionCard(
  title: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  content: @Composable () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Spacer(modifier = Modifier.height(12.dp))
      content()
    }
  }
}

@Composable
private fun StorageRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
private fun StatusNoticeRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  text: String,
  tint: androidx.compose.ui.graphics.Color,
) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(18.dp),
    )
    Spacer(modifier = Modifier.width(8.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall,
      color = tint,
    )
  }
}

private fun formatBytes(bytes: Long): String {
  if (bytes < 1024L) return "$bytes B"
  val kb = bytes / 1024.0
  if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
  val mb = kb / 1024.0
  if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
  val gb = mb / 1024.0
  return String.format(Locale.US, "%.2f GB", gb)
}

private fun formatMb(bytes: Long): String {
  val mb = bytes / (1024.0 * 1024.0)
  return String.format(Locale.US, "%.1f MB", mb)
}
