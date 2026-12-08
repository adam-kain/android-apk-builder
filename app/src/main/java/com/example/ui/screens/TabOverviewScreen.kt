package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.state.TabState
import com.example.web.LocalAssetServer

@Composable
fun TabOverviewScreen(
  tabs: List<TabState>,
  activeTabId: String?,
  onSelectTab: (String) -> Unit,
  onCloseTab: (String) -> Unit,
  onNewTab: () -> Unit,
  onMoveTab: (fromIndex: Int, toIndex: Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val gridState = rememberLazyGridState()
  val currentTabs by rememberUpdatedState(tabs)
  var draggingTabId by remember { mutableStateOf<String?>(null) }
  var dragOffset by remember { mutableStateOf(Offset.Zero) }
  var pointerPosition by remember { mutableStateOf(Offset.Zero) }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .statusBarsPadding()
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Kompakte Kopfzeile
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column {
          Text(
            text = "Tabs (${tabs.size})",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = "Gedrückt halten & ziehen zum Sortieren",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = onNewTab,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("header_new_tab_button"),
        ) {
          Icon(
            imageVector = Icons.Default.Add,
            contentDescription = "Neuer Tab",
            tint = MaterialTheme.colorScheme.primary,
          )
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      if (tabs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Layers,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(52.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
              text = "Keine offenen Tabs",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
              onClick = onNewTab,
              modifier = Modifier.testTag("empty_new_tab_button"),
            ) {
              Icon(Icons.Default.Add, contentDescription = null)
              Spacer(modifier = Modifier.width(8.dp))
              Text("Neuen Tab öffnen")
            }
          }
        }
      } else {
        LazyVerticalGrid(
          state = gridState,
          columns = GridCells.Adaptive(minSize = 164.dp),
          contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 88.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          modifier =
            Modifier.fillMaxSize().pointerInput(Unit) {
              detectDragGesturesAfterLongPress(
                onDragStart = { startPos ->
                  val hitItem =
                    gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                      startPos.x >= item.offset.x &&
                        startPos.x <= item.offset.x + item.size.width &&
                        startPos.y >= item.offset.y &&
                        startPos.y <= item.offset.y + item.size.height
                    }
                  if (hitItem != null) {
                    draggingTabId = hitItem.key as? String
                    dragOffset = Offset.Zero
                    pointerPosition = startPos
                  }
                },
                onDrag = { change, dragAmount ->
                  val activeDragId = draggingTabId ?: return@detectDragGesturesAfterLongPress
                  change.consume()
                  dragOffset += dragAmount
                  pointerPosition += dragAmount

                  val targetItem =
                    gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                      val key = item.key as? String
                      key != activeDragId &&
                        pointerPosition.x >= item.offset.x &&
                        pointerPosition.x <= item.offset.x + item.size.width &&
                        pointerPosition.y >= item.offset.y &&
                        pointerPosition.y <= item.offset.y + item.size.height
                    }

                  if (targetItem != null) {
                    val targetKey = targetItem.key as? String
                    val list = currentTabs
                    val fromIdx = list.indexOfFirst { it.id == activeDragId }
                    val toIdx = list.indexOfFirst { it.id == targetKey }
                    val draggedItemInfo =
                      gridState.layoutInfo.visibleItemsInfo.firstOrNull {
                        it.key == activeDragId
                      }
                    if (fromIdx != -1 && toIdx != -1 && fromIdx != toIdx) {
                      if (draggedItemInfo != null) {
                        val jumpX = (targetItem.offset.x - draggedItemInfo.offset.x).toFloat()
                        val jumpY = (targetItem.offset.y - draggedItemInfo.offset.y).toFloat()
                        dragOffset -= Offset(jumpX, jumpY)
                      }
                      onMoveTab(fromIdx, toIdx)
                    }
                  }
                },
                onDragEnd = {
                  draggingTabId = null
                  dragOffset = Offset.Zero
                },
                onDragCancel = {
                  draggingTabId = null
                  dragOffset = Offset.Zero
                },
              )
            },
        ) {
          itemsIndexed(items = tabs, key = { _, tab -> tab.id }) { _, tab ->
            val isDragging = draggingTabId == tab.id
            val isActive = tab.id == activeTabId

            TabGridCard(
              tab = tab,
              isActive = isActive,
              isDragging = isDragging,
              dragTranslation = if (isDragging) dragOffset else Offset.Zero,
              onSelect = { onSelectTab(tab.id) },
              onClose = { onCloseTab(tab.id) },
            )
          }
        }
      }
    }

    FloatingActionButton(
      onClick = onNewTab,
      containerColor = MaterialTheme.colorScheme.primary,
      contentColor = MaterialTheme.colorScheme.onPrimary,
      modifier =
        Modifier.align(Alignment.BottomEnd)
          .padding(16.dp)
          .testTag("fab_new_tab"),
    ) {
      Icon(Icons.Default.Add, contentDescription = "Neuen Tab öffnen")
    }
  }
}

@Composable
private fun TabGridCard(
  tab: TabState,
  isActive: Boolean,
  isDragging: Boolean,
  dragTranslation: Offset,
  onSelect: () -> Unit,
  onClose: () -> Unit,
) {
  val borderColor =
    when {
      isDragging -> MaterialTheme.colorScheme.primary
      isActive -> MaterialTheme.colorScheme.primary
      else -> MaterialTheme.colorScheme.outlineVariant
    }

  Surface(
    shape = MaterialTheme.shapes.medium,
    color =
      if (isActive) MaterialTheme.colorScheme.surfaceContainerHigh
      else MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(if (isActive || isDragging) 2.dp else 1.dp, borderColor),
    tonalElevation = if (isDragging) 8.dp else 1.dp,
    modifier =
      Modifier.fillMaxWidth()
        .zIndex(if (isDragging) 1f else 0f)
        .graphicsLayer {
          translationX = dragTranslation.x
          translationY = dragTranslation.y
          val scale = if (isDragging) 1.03f else 1f
          scaleX = scale
          scaleY = scale
        }
        .clip(MaterialTheme.shapes.medium)
        .clickable(onClick = onSelect)
        .testTag("tab_card_${tab.id}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      // Tab-Kopfzeile mit Titel und Schließen-Button
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Default.DragIndicator,
          contentDescription = "Verschieben",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = tab.title,
          style = MaterialTheme.typography.titleSmall,
          color =
            if (isActive) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        IconButton(
          onClick = onClose,
          modifier = Modifier.size(48.dp).testTag("close_tab_${tab.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Tab schließen",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      // Vorschau / Thumbnail
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 8.dp)
            .aspectRatio(0.85f)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        contentAlignment = Alignment.Center,
      ) {
        val thumb = tab.thumbnail
        if (thumb != null) {
          Image(
            bitmap = thumb.asImageBitmap(),
            contentDescription = "Vorschau ${tab.title}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
              imageVector = Icons.Outlined.Public,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
              modifier = Modifier.size(32.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = formatShortPath(tab.url),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 8.dp),
            )
          }
        }
      }

      // Fußzeile mit Pfad
      Text(
        text = formatShortPath(tab.url),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      )
    }
  }
}

private fun formatShortPath(url: String): String {
  if (url.isBlank()) return "/index.html"
  return "/" + url.removePrefix(LocalAssetServer.BASE_URL).ifBlank { "index.html" }
}
