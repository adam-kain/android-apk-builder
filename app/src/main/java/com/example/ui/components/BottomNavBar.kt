package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.state.AppDestination

@Composable
fun BottomNavBar(
  currentDestination: AppDestination,
  tabCount: Int,
  onHomeClick: () -> Unit,
  onTabsClick: () -> Unit,
  onSettingsClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
    NavigationBar(
      containerColor = MaterialTheme.colorScheme.surface,
      contentColor = MaterialTheme.colorScheme.onSurface,
      tonalElevation = 0.dp,
    ) {
      val itemColors =
        NavigationBarItemDefaults.colors(
          selectedIconColor = MaterialTheme.colorScheme.primary,
          selectedTextColor = MaterialTheme.colorScheme.primary,
          indicatorColor = MaterialTheme.colorScheme.primaryContainer,
          unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
          unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )

      NavigationBarItem(
        selected = currentDestination == AppDestination.WEB_VIEW,
        onClick = onHomeClick,
        icon = {
          Icon(
            imageVector =
              if (currentDestination == AppDestination.WEB_VIEW) Icons.Filled.Home
              else Icons.Outlined.Home,
            contentDescription = stringResource(R.string.nav_home),
          )
        },
        label = { Text(stringResource(R.string.nav_home)) },
        colors = itemColors,
        modifier = Modifier.testTag("nav_home_button"),
      )

      NavigationBarItem(
        selected = currentDestination == AppDestination.TAB_OVERVIEW,
        onClick = onTabsClick,
        icon = {
          BadgedBox(
            badge = {
              if (tabCount > 0) {
                Badge(
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                  Text(tabCount.toString())
                }
              }
            }
          ) {
            Icon(
              imageVector =
                if (currentDestination == AppDestination.TAB_OVERVIEW) Icons.Filled.Layers
                else Icons.Outlined.Layers,
              contentDescription = stringResource(R.string.nav_tabs),
            )
          }
        },
        label = { Text(stringResource(R.string.nav_tabs)) },
        colors = itemColors,
        modifier = Modifier.testTag("nav_tabs_button"),
      )

      NavigationBarItem(
        selected = currentDestination == AppDestination.SETTINGS,
        onClick = onSettingsClick,
        icon = {
          Icon(
            imageVector =
              if (currentDestination == AppDestination.SETTINGS) Icons.Filled.Settings
              else Icons.Outlined.Settings,
            contentDescription = stringResource(R.string.nav_settings),
          )
        },
        label = { Text(stringResource(R.string.nav_settings)) },
        colors = itemColors,
        modifier = Modifier.testTag("nav_settings_button"),
      )
    }
  }
}
