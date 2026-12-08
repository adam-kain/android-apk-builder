package com.example.ui.state

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.SettingsRepository
import com.example.web.BundleExtractionState
import com.example.web.LocalAssetServer
import com.example.web.StorageStats
import com.example.web.WebViewPoolManager
import com.example.worker.AssetDownloadWorker
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val assetServer = LocalAssetServer(application)
  private val settingsRepository = SettingsRepository(application)
  private val workManager = WorkManager.getInstance(application)

  private val _extractionState =
    MutableStateFlow<BundleExtractionState>(BundleExtractionState.Idle)
  val extractionState: StateFlow<BundleExtractionState> = _extractionState.asStateFlow()

  private val _currentDestination = MutableStateFlow(AppDestination.WEB_VIEW)
  val currentDestination: StateFlow<AppDestination> = _currentDestination.asStateFlow()

  private val _tabs = MutableStateFlow<List<TabState>>(emptyList())
  val tabs: StateFlow<List<TabState>> = _tabs.asStateFlow()

  private val _activeTabId = MutableStateFlow<String?>(null)
  val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

  private val _storageStats = MutableStateFlow(StorageStats())
  val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

  private val _pendingLinkMenu = MutableStateFlow<LinkContextMenuRequest?>(null)
  val pendingLinkMenu: StateFlow<LinkContextMenuRequest?> = _pendingLinkMenu.asStateFlow()

  private val _downloadState = MutableStateFlow(DownloadUiState())
  val downloadState: StateFlow<DownloadUiState> = _downloadState.asStateFlow()

  val imagePackUrl: StateFlow<String> =
    settingsRepository.imagePackUrl.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = SettingsRepository.DEFAULT_IMAGE_PACK_URL,
    )

  val siteUpdateUrl: StateFlow<String> =
    settingsRepository.siteUpdateUrl.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = SettingsRepository.DEFAULT_SITE_UPDATE_URL,
    )

  val lastSyncInfo: StateFlow<String?> =
    settingsRepository.lastSyncInfo.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = null,
    )

  private var handledCompletedWorkId: UUID? = null

  private val webViewPool =
    WebViewPoolManager(
      appContext = application,
      localAssetServer = assetServer,
      callbacks =
        object : WebViewPoolManager.TabWebViewCallbacks {
          override fun onPageStateChanged(
            tabId: String,
            url: String?,
            title: String?,
            isLoading: Boolean,
            progress: Int,
            canGoBack: Boolean,
          ) {
            _tabs.update { currentTabs ->
              currentTabs.map { tab ->
                if (tab.id == tabId) {
                  tab.copy(
                    url = url ?: tab.url,
                    title = title?.takeIf { it.isNotBlank() } ?: tab.title,
                    isLoading = isLoading,
                    progress = progress,
                    canGoBack = canGoBack,
                  )
                } else {
                  tab
                }
              }
            }
          }

          override fun onThumbnailCaptured(tabId: String, bitmap: Bitmap) {
            _tabs.update { currentTabs ->
              currentTabs.map { tab ->
                if (tab.id == tabId) tab.copy(thumbnail = bitmap) else tab
              }
            }
          }

          override fun onLinkLongPressed(url: String, title: String?) {
            _pendingLinkMenu.value = LinkContextMenuRequest(url = url, title = title)
          }

          override fun onRendererRecovered(tabId: String) {
            _tabs.update { currentTabs ->
              currentTabs.map { tab ->
                if (tab.id == tabId) tab.copy(rendererVersion = tab.rendererVersion + 1) else tab
              }
            }
          }
        },
    )

  init {
    runBundleExtraction(forceReset = false)
    observeAssetDownloadWork()
  }

  private fun runBundleExtraction(forceReset: Boolean) {
    viewModelScope.launch {
      assetServer.ensureBundleExtracted(forceReset = forceReset).collect { state ->
        _extractionState.value = state
        if (state is BundleExtractionState.Ready) {
          refreshStorageStats()
          if (forceReset) {
            webViewPool.reloadAll()
          } else if (_tabs.value.isEmpty()) {
            openNewTab(url = LocalAssetServer.HOME_URL, switchToTab = true)
          }
        }
      }
    }
  }

  private fun observeAssetDownloadWork() {
    viewModelScope.launch {
      workManager.getWorkInfosForUniqueWorkFlow(AssetDownloadWorker.UNIQUE_WORK_NAME).collect { infos ->
        val info = infos.firstOrNull() ?: return@collect
        when (info.state) {
          WorkInfo.State.ENQUEUED,
          WorkInfo.State.BLOCKED -> {
            _downloadState.value =
              DownloadUiState(
                isRunning = true,
                phase = AssetDownloadWorker.PHASE_DOWNLOADING,
                progressPercent = 0,
              )
          }
          WorkInfo.State.RUNNING -> {
            val data = info.progress
            _downloadState.value =
              DownloadUiState(
                isRunning = true,
                phase = data.getString(AssetDownloadWorker.KEY_PHASE) ?: AssetDownloadWorker.PHASE_DOWNLOADING,
                progressPercent = data.getInt(AssetDownloadWorker.KEY_PROGRESS_PERCENT, 0),
                bytesRead = data.getLong(AssetDownloadWorker.KEY_BYTES_READ, 0L),
                totalBytes = data.getLong(AssetDownloadWorker.KEY_TOTAL_BYTES, -1L),
                extractedFiles = data.getInt(AssetDownloadWorker.KEY_EXTRACTED_FILES, 0),
              )
          }
          WorkInfo.State.SUCCEEDED -> {
            val extracted = info.outputData.getInt(AssetDownloadWorker.KEY_EXTRACTED_FILES, 0)
            val mode = info.outputData.getString(AssetDownloadWorker.KEY_TARGET_MODE)
            if (handledCompletedWorkId != info.id) {
              handledCompletedWorkId = info.id
              refreshStorageStats()
              val timestamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
              val modeText =
                if (mode == AssetDownloadWorker.MODE_SITE_UPDATE) "Webseiten-Update" else "Bildpaket"
              settingsRepository.saveLastSyncInfo("$modeText ($extracted Dateien) • $timestamp")
              if (mode == AssetDownloadWorker.MODE_SITE_UPDATE) {
                webViewPool.reloadAll()
              }
            }
            _downloadState.value =
              DownloadUiState(
                isRunning = false,
                phase = AssetDownloadWorker.PHASE_DONE,
                progressPercent = 100,
                extractedFiles = extracted,
                successMessage = "$extracted Dateien entpackt. ZIP-Archiv automatisch gelöscht.",
              )
          }
          WorkInfo.State.FAILED -> {
            val err =
              info.outputData.getString(AssetDownloadWorker.KEY_ERROR_MESSAGE)
                ?: "Download oder Entpacken fehlgeschlagen."
            _downloadState.value =
              DownloadUiState(
                isRunning = false,
                phase = "error",
                errorMessage = err,
              )
          }
          WorkInfo.State.CANCELLED -> {
            _downloadState.value =
              DownloadUiState(
                isRunning = false,
                phase = "",
                errorMessage = "Download abgebrochen. Temporäre Dateien wurden bereinigt.",
              )
          }
        }
      }
    }
  }

  fun getOrCreateWebViewForTab(tabId: String, initialUrl: String): WebView {
    return webViewPool.getOrCreateWebView(tabId, initialUrl)
  }

  fun openNewTab(url: String = LocalAssetServer.HOME_URL, switchToTab: Boolean = true) {
    _activeTabId.value?.let { webViewPool.captureThumbnail(it) }

    val newId = UUID.randomUUID().toString()
    val newTab =
      TabState(
        id = newId,
        title = "5etools",
        url = url,
        isLoading = true,
        progress = 0,
      )
    _tabs.update { it + newTab }
    webViewPool.getOrCreateWebView(newId, url)

    if (switchToTab) {
      _activeTabId.value = newId
      _currentDestination.value = AppDestination.WEB_VIEW
      webViewPool.setActiveTab(newId)
    }
  }

  fun selectTab(tabId: String) {
    if (_tabs.value.none { it.id == tabId }) return
    _activeTabId.value?.let { currentId ->
      if (currentId != tabId) webViewPool.captureThumbnail(currentId)
    }
    _activeTabId.value = tabId
    _currentDestination.value = AppDestination.WEB_VIEW
    webViewPool.setActiveTab(tabId)
  }

  fun closeTab(tabId: String) {
    val currentList = _tabs.value
    val removeIndex = currentList.indexOfFirst { it.id == tabId }
    if (removeIndex == -1) return

    val updatedList = currentList.toMutableList().apply { removeAt(removeIndex) }
    _tabs.value = updatedList
    webViewPool.destroyTab(tabId)

    if (_activeTabId.value == tabId) {
      val nextTab = updatedList.getOrNull(removeIndex.coerceAtMost(updatedList.lastIndex))
      _activeTabId.value = nextTab?.id
      if (_currentDestination.value == AppDestination.WEB_VIEW) {
        webViewPool.setActiveTab(nextTab?.id)
      }
    }
  }

  /** Verschiebt einen Tab per Drag-and-Drop ohne Neuladen des WebViews. */
  fun moveTab(fromIndex: Int, toIndex: Int) {
    val current = _tabs.value
    if (fromIndex == toIndex) return
    if (fromIndex !in current.indices || toIndex !in current.indices) return

    val mutable = current.toMutableList()
    val item = mutable.removeAt(fromIndex)
    mutable.add(toIndex, item)
    _tabs.value = mutable
  }

  fun onHomeButtonClicked() {
    if (_currentDestination.value != AppDestination.WEB_VIEW) {
      if (_tabs.value.isNotEmpty()) {
        if (_activeTabId.value == null || _tabs.value.none { it.id == _activeTabId.value }) {
          _activeTabId.value = _tabs.value.first().id
        }
        navigateTo(AppDestination.WEB_VIEW)
      } else {
        openNewTab(url = LocalAssetServer.HOME_URL, switchToTab = true)
      }
      return
    }
    navigateHomeInCurrentTab()
  }

  fun navigateHomeInCurrentTab() {
    val activeId = _activeTabId.value
    if (activeId != null && _tabs.value.any { it.id == activeId }) {
      webViewPool.getExistingWebView(activeId)?.loadUrl(LocalAssetServer.HOME_URL)
      _currentDestination.value = AppDestination.WEB_VIEW
      webViewPool.setActiveTab(activeId)
    } else if (_tabs.value.isNotEmpty()) {
      val firstId = _tabs.value.first().id
      _activeTabId.value = firstId
      webViewPool.getExistingWebView(firstId)?.loadUrl(LocalAssetServer.HOME_URL)
      _currentDestination.value = AppDestination.WEB_VIEW
      webViewPool.setActiveTab(firstId)
    } else {
      openNewTab(url = LocalAssetServer.HOME_URL, switchToTab = true)
    }
  }

  fun navigateTo(destination: AppDestination) {
    val previous = _currentDestination.value
    if (previous == destination) return

    if (previous == AppDestination.WEB_VIEW) {
      _activeTabId.value?.let { webViewPool.captureThumbnail(it) }
      webViewPool.setActiveTab(null)
    }

    _currentDestination.value = destination

    if (destination == AppDestination.WEB_VIEW) {
      webViewPool.setActiveTab(_activeTabId.value)
    } else if (destination == AppDestination.SETTINGS) {
      refreshStorageStats()
    }
  }

  fun handleSystemBack(): Boolean {
    if (_pendingLinkMenu.value != null) {
      _pendingLinkMenu.value = null
      return true
    }
    if (_currentDestination.value != AppDestination.WEB_VIEW) {
      navigateTo(AppDestination.WEB_VIEW)
      return true
    }
    val activeId = _activeTabId.value ?: return false
    val activeWebView = webViewPool.getExistingWebView(activeId) ?: return false
    if (activeWebView.canGoBack()) {
      activeWebView.goBack()
      return true
    }
    return false
  }

  fun dismissLinkContextMenu() {
    _pendingLinkMenu.value = null
  }

  fun openContextLinkInNewTab(url: String) {
    _pendingLinkMenu.value = null
    openNewTab(url = url, switchToTab = true)
  }

  fun openContextLinkInCurrentTab(url: String) {
    _pendingLinkMenu.value = null
    val activeId = _activeTabId.value
    if (activeId != null) {
      webViewPool.getExistingWebView(activeId)?.loadUrl(url)
    } else {
      openNewTab(url = url, switchToTab = true)
    }
  }

  fun copyContextLink(url: String) {
    _pendingLinkMenu.value = null
    val clipboard =
      getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("5etools Link", url))
  }

  fun startAssetDownload(url: String, mode: DownloadTargetMode) {
    val trimmed = url.trim()
    viewModelScope.launch {
      if (mode == DownloadTargetMode.IMAGES) {
        settingsRepository.saveImagePackUrl(trimmed)
      } else {
        settingsRepository.saveSiteUpdateUrl(trimmed)
      }
    }

    val constraints =
      Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    val request =
      OneTimeWorkRequestBuilder<AssetDownloadWorker>()
        .setConstraints(constraints)
        .setInputData(
          workDataOf(
            AssetDownloadWorker.KEY_DOWNLOAD_URL to trimmed,
            AssetDownloadWorker.KEY_TARGET_MODE to mode.workerValue,
          )
        )
        .build()

    handledCompletedWorkId = null
    workManager.enqueueUniqueWork(
      AssetDownloadWorker.UNIQUE_WORK_NAME,
      ExistingWorkPolicy.REPLACE,
      request,
    )
  }

  fun cancelAssetDownload() {
    workManager.cancelUniqueWork(AssetDownloadWorker.UNIQUE_WORK_NAME)
  }

  fun resetToBundledBaseVersion() {
    runBundleExtraction(forceReset = true)
  }

  fun clearWebViewCache() {
    webViewPool.clearAllCaches()
  }

  fun refreshStorageStats() {
    viewModelScope.launch {
      _storageStats.value = assetServer.calculateStorageStats()
    }
  }

  fun onAppPause() {
    webViewPool.setActiveTab(null)
  }

  fun onAppResume() {
    if (_currentDestination.value == AppDestination.WEB_VIEW) {
      webViewPool.setActiveTab(_activeTabId.value)
    }
  }

  override fun onCleared() {
    super.onCleared()
    webViewPool.destroyAll()
  }
}
