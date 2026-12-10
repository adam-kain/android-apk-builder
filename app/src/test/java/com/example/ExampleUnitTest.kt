package com.example

import com.example.data.SettingsRepository
import com.example.ui.state.DownloadTargetMode
import com.example.web.LocalAssetServer
import com.example.worker.AssetDownloadWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun virtualHostUsesHttpsWithoutFileScheme() {
    assertTrue(LocalAssetServer.BASE_URL.startsWith("https://"))
    assertEquals("https://androidplatform.net/index.html", LocalAssetServer.HOME_URL)
  }

  @Test
  fun downloadModesMatchWorkerConstants() {
    assertEquals(AssetDownloadWorker.MODE_IMAGES, DownloadTargetMode.IMAGES.workerValue)
    assertEquals(AssetDownloadWorker.MODE_SITE_UPDATE, DownloadTargetMode.SITE_UPDATE.workerValue)
    assertTrue(SettingsRepository.DEFAULT_IMAGE_PACK_URL.endsWith(".zip"))
    assertTrue(SettingsRepository.DEFAULT_SITE_UPDATE_URL.endsWith(".zip"))
  }
}
