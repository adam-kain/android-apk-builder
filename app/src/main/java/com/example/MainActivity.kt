package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.BottomNavBar
import com.example.ui.components.ExtractionSplashScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TabOverviewScreen
import com.example.ui.screens.WebTabScreen
import com.example.ui.state.AppDestination
import com.example.ui.state.MainViewModel
import com.example.ui.theme.FiveToolsTheme
import com.example.web.BundleExtractionState
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
    )

    setContent {
      FiveToolsTheme {
        FiveToolsApp()
      }
    }
  }
}

@Composable
private fun FiveToolsApp(viewModel: MainViewModel = viewModel()) {
  val extractionState by viewModel.extractionState.collectAsStateWithLifecycle()
  val currentDestination by viewModel.currentDestination.collectAsStateWithLifecycle()
  val tabs by viewModel.tabs.collectAsStateWithLifecycle()
  val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
  val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
  val pendingLinkMenu by viewModel.pendingLinkMenu.collectAsStateWithLifecycle()
  val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
  val savedImagePackUrl by viewModel.imagePackUrl.collectAsStateWithLifecycle()
  val savedSiteUpdateUrl by viewModel.siteUpdateUrl.collectAsStateWithLifecycle()
  val lastSyncInfo by viewModel.lastSyncInfo.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val lifecycleOwner = LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_PAUSE -> viewModel.onAppPause()
        Lifecycle.Event.ON_RESUME -> viewModel.onAppResume()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  if (extractionState !is BundleExtractionState.Ready) {
    ExtractionSplashScreen(
      state = extractionState,
      onRetry = { viewModel.resetToBundledBaseVersion() },
    )
    return
  }

  val activeTab = tabs.firstOrNull { it.id == activeTabId }
  val shouldInterceptBack =
    pendingLinkMenu != null ||
      currentDestination != AppDestination.WEB_VIEW ||
      (activeTab?.canGoBack == true)

  BackHandler(enabled = shouldInterceptBack) {
    viewModel.handleSystemBack()
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    bottomBar = {
      BottomNavBar(
        currentDestination = currentDestination,
        tabCount = tabs.size,
        onHomeClick = { viewModel.onHomeButtonClicked() },
        onTabsClick = { viewModel.navigateTo(AppDestination.TAB_OVERVIEW) },
        onSettingsClick = { viewModel.navigateTo(AppDestination.SETTINGS) },
      )
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      when (currentDestination) {
        AppDestination.WEB_VIEW -> {
          WebTabScreen(
            activeTab = activeTab,
            provideWebView = { tabId, initialUrl ->
              viewModel.getOrCreateWebViewForTab(tabId, initialUrl)
            },
            pendingLinkMenu = pendingLinkMenu,
            onOpenHomeTab = { viewModel.navigateHomeInCurrentTab() },
            onDismissLinkMenu = { viewModel.dismissLinkContextMenu() },
            onOpenLinkInNewTab = { url -> viewModel.openContextLinkInNewTab(url) },
            onOpenLinkInCurrentTab = { url -> viewModel.openContextLinkInCurrentTab(url) },
            onCopyLink = { url ->
              viewModel.copyContextLink(url)
              scope.launch { snackbarHostState.showSnackbar("Link kopiert") }
            },
          )
        }

        AppDestination.TAB_OVERVIEW -> {
          TabOverviewScreen(
            tabs = tabs,
            activeTabId = activeTabId,
            onSelectTab = { tabId -> viewModel.selectTab(tabId) },
            onCloseTab = { tabId -> viewModel.closeTab(tabId) },
            onNewTab = { viewModel.openNewTab() },
            onMoveTab = { from, to -> viewModel.moveTab(from, to) },
          )
        }

        AppDestination.SETTINGS -> {
          SettingsScreen(
            storageStats = storageStats,
            downloadState = downloadState,
            savedImagePackUrl = savedImagePackUrl,
            savedSiteUpdateUrl = savedSiteUpdateUrl,
            lastSyncInfo = lastSyncInfo,
            onStartDownload = { url, mode -> viewModel.startAssetDownload(url, mode) },
            onCancelDownload = { viewModel.cancelAssetDownload() },
            onClearCache = {
              viewModel.clearWebViewCache()
              scope.launch { snackbarHostState.showSnackbar("WebView-Cache geleert") }
            },
            onResetBaseBundle = { viewModel.resetToBundledBaseVersion() },
          )
        }
      }
    }
  }
}
