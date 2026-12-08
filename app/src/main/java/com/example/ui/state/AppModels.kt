package com.example.ui.state

import android.graphics.Bitmap

enum class AppDestination {
  WEB_VIEW,
  TAB_OVERVIEW,
  SETTINGS,
}

enum class DownloadTargetMode(val workerValue: String, val label: String) {
  IMAGES("images", "Bildpaket (img/)"),
  SITE_UPDATE("site_update", "Webseiten-Update (/)"),
}

data class TabState(
  val id: String,
  val title: String = "5etools",
  val url: String = "",
  val isLoading: Boolean = true,
  val progress: Int = 0,
  val canGoBack: Boolean = false,
  val thumbnail: Bitmap? = null,
  val rendererVersion: Int = 0,
)

data class LinkContextMenuRequest(
  val url: String,
  val title: String?,
)

data class DownloadUiState(
  val isRunning: Boolean = false,
  val phase: String = "",
  val progressPercent: Int = 0,
  val bytesRead: Long = 0L,
  val totalBytes: Long = -1L,
  val extractedFiles: Int = 0,
  val errorMessage: String? = null,
  val successMessage: String? = null,
)
