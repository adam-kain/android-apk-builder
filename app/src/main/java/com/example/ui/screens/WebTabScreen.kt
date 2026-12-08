package com.example.ui.screens

import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.state.LinkContextMenuRequest
import com.example.ui.state.TabState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebTabScreen(
  activeTab: TabState?,
  provideWebView: (tabId: String, initialUrl: String) -> WebView,
  pendingLinkMenu: LinkContextMenuRequest?,
  onOpenHomeTab: () -> Unit,
  onDismissLinkMenu: () -> Unit,
  onOpenLinkInNewTab: (String) -> Unit,
  onOpenLinkInCurrentTab: (String) -> Unit,
  onCopyLink: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .statusBarsPadding()
  ) {
    if (activeTab == null) {
      EmptyWebTabState(onOpenHomeTab = onOpenHomeTab)
    } else {
      val webView = provideWebView(activeTab.id, activeTab.url)

      AndroidView(
        modifier = Modifier.fillMaxSize().testTag("active_webview_container"),
        factory = { context ->
          FrameLayout(context).apply {
            layoutParams =
              ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )
          }
        },
        update = { container ->
          if (container.childCount != 1 || container.getChildAt(0) !== webView) {
            (webView.parent as? ViewGroup)?.removeView(webView)
            container.removeAllViews()
            container.addView(
              webView,
              ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              ),
            )
          }
        },
        onRelease = { container ->
          // Nur aus dem Container lösen — die WebView-Instanz bleibt im Pool lebendig!
          container.removeAllViews()
        },
      )

      if (activeTab.isLoading && activeTab.progress in 1..99) {
        LinearProgressIndicator(
          progress = { activeTab.progress / 100f },
          modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
          color = MaterialTheme.colorScheme.primary,
          trackColor = MaterialTheme.colorScheme.surfaceContainer,
        )
      }
    }

    if (pendingLinkMenu != null) {
      ModalBottomSheet(
        onDismissRequest = onDismissLinkMenu,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("link_context_sheet"),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
          Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            if (!pendingLinkMenu.title.isNullOrBlank()) {
              Text(
                text = pendingLinkMenu.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(modifier = Modifier.height(2.dp))
            }
            Text(
              text = pendingLinkMenu.url,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }

          HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
          )

          ContextMenuActionRow(
            icon = Icons.AutoMirrored.Outlined.OpenInNew,
            label = "In neuem Tab öffnen",
            onClick = { onOpenLinkInNewTab(pendingLinkMenu.url) },
            modifier = Modifier.testTag("context_open_new_tab"),
          )
          ContextMenuActionRow(
            icon = Icons.Outlined.Tab,
            label = "Im aktuellen Tab öffnen",
            onClick = { onOpenLinkInCurrentTab(pendingLinkMenu.url) },
            modifier = Modifier.testTag("context_open_current_tab"),
          )
          ContextMenuActionRow(
            icon = Icons.Outlined.ContentCopy,
            label = "Link-Adresse kopieren",
            onClick = { onCopyLink(pendingLinkMenu.url) },
            modifier = Modifier.testTag("context_copy_link"),
          )
        }
      }
    }
  }
}

@Composable
private fun ContextMenuActionRow(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clickable(onClick = onClick)
        .padding(horizontal = 20.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(22.dp),
    )
    Spacer(modifier = Modifier.width(16.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
private fun EmptyWebTabState(onOpenHomeTab: () -> Unit) {
  Column(
    modifier = Modifier.fillMaxSize().padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Icon(
      imageVector = Icons.Outlined.Explore,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(56.dp),
    )
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      text = "Kein Tab geöffnet",
      style = MaterialTheme.typography.titleLarge,
      color = MaterialTheme.colorScheme.onBackground,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = "Öffne die lokale 5etools-Startseite oder wähle einen Tab in der Übersicht.",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(20.dp))
    Button(
      onClick = onOpenHomeTab,
      modifier = Modifier.testTag("open_home_tab_button"),
    ) {
      Text("Startseite öffnen")
    }
  }
}
