package com.example.web

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.util.concurrent.ConcurrentHashMap

/**
 * Verwaltet persistente `WebView`-Instanzen pro Tab-ID, sodass Tabs beim Wechseln ihren
 * kompletten Zustand (DOM, Scroll-Position, JS-State) im Hintergrund behalten.
 */
class WebViewPoolManager(
  private val appContext: Context,
  private val localAssetServer: LocalAssetServer,
  private val callbacks: TabWebViewCallbacks,
) {

  interface TabWebViewCallbacks {
    fun onPageStateChanged(
      tabId: String,
      url: String?,
      title: String?,
      isLoading: Boolean,
      progress: Int,
      canGoBack: Boolean,
    )

    fun onThumbnailCaptured(tabId: String, bitmap: Bitmap)

    fun onLinkLongPressed(url: String, title: String?)

    fun onRendererRecovered(tabId: String)
  }

  private val pool = ConcurrentHashMap<String, WebView>()
  private val lastUrls = ConcurrentHashMap<String, String>()

  init {
    configureServiceWorkerInterception()
  }

  private fun configureServiceWorkerInterception() {
    if (
      WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE) &&
        WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)
    ) {
      try {
        ServiceWorkerControllerCompat.getInstance()
          .setServiceWorkerClient(
            object : ServiceWorkerClientCompat() {
              override fun shouldInterceptRequest(
                request: WebResourceRequest
              ): WebResourceResponse? {
                if (request.url.host == LocalAssetServer.VIRTUAL_HOST) {
                  return localAssetServer.assetLoader.shouldInterceptRequest(request.url)
                }
                return null
              }
            }
          )
      } catch (_: Throwable) {
        // Ignorieren auf Geräten ohne unterstützten ServiceWorker-Controller
      }
    }
  }

  fun getOrCreateWebView(tabId: String, initialUrl: String): WebView {
    pool[tabId]?.let { return it }

    val targetUrl = initialUrl.ifBlank { LocalAssetServer.HOME_URL }
    lastUrls[tabId] = targetUrl
    val webView = createConfiguredWebView(tabId)
    pool[tabId] = webView
    webView.loadUrl(targetUrl)
    return webView
  }

  fun getExistingWebView(tabId: String): WebView? = pool[tabId]

  /**
   * Pausiert alle inaktiven WebViews zur Akku- und RAM-Schonung und aktiviert
   * ausschließlich den aktuell sichtbaren Tab.
   */
  fun setActiveTab(activeTabId: String?) {
    pool.forEach { (id, webView) ->
      if (id == activeTabId) {
        webView.onResume()
        webView.resumeTimers()
      } else {
        webView.onPause()
      }
    }
  }

  fun captureThumbnail(tabId: String) {
    val webView = pool[tabId] ?: return
    if (!webView.isAttachedToWindow || webView.width <= 0 || webView.height <= 0) return

    try {
      val targetWidth = 240
      val scale = targetWidth.toFloat() / webView.width.toFloat()
      val targetHeight = (webView.height * scale).toInt().coerceIn(160, 380)
      val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.RGB_565)
      val canvas = Canvas(bitmap)
      canvas.scale(scale, scale)
      canvas.translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
      webView.draw(canvas)
      callbacks.onThumbnailCaptured(tabId, bitmap)
    } catch (_: Throwable) {
      // Ignorieren falls View gerade nicht gerendert werden kann
    }
  }

  fun reloadAll() {
    pool.values.forEach { it.reload() }
  }

  fun clearAllCaches() {
    pool.values.forEach { it.clearCache(true) }
  }

  /** Zerstört eine einzelne WebView-Instanz sauber, um Memory Leaks auszuschließen. */
  fun destroyTab(tabId: String) {
    lastUrls.remove(tabId)
    val webView = pool.remove(tabId) ?: return
    disposeWebView(webView)
  }

  fun destroyAll() {
    lastUrls.clear()
    val items = pool.values.toList()
    pool.clear()
    items.forEach(::disposeWebView)
  }

  private fun disposeWebView(webView: WebView) {
    (webView.parent as? ViewGroup)?.removeView(webView)
    webView.stopLoading()
    webView.onPause()
    webView.clearHistory()
    webView.removeAllViews()
    webView.destroy()
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun createConfiguredWebView(tabId: String): WebView {
    return WebView(appContext).apply {
      layoutParams =
        ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
      setBackgroundColor(0xFF111317.toInt())
      // Kein explizites LAYER_TYPE_HARDWARE setzen: WebView nutzt bereits nativ
      // Hardware-Compositing; eine zusätzliche FBO-Ebene überlastet Emulator-VRAM.
      isFocusable = true
      isFocusableInTouchMode = true
      overScrollMode = View.OVER_SCROLL_NEVER

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
      }

      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        cacheMode = WebSettings.LOAD_DEFAULT
        useWideViewPort = true
        loadWithOverviewMode = true
        builtInZoomControls = true
        displayZoomControls = false
        setSupportZoom(true)
        // Keine file:// Zugriffe nötig — alles läuft sicher über WebViewAssetLoader
        allowFileAccess = false
        allowContentAccess = false
        mediaPlaybackRequiresUserGesture = false

        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
          WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, false)
        }
      }

      webViewClient =
        object : WebViewClient() {
          override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
          ): WebResourceResponse? {
            if (request.url.host == LocalAssetServer.VIRTUAL_HOST) {
              return localAssetServer.assetLoader.shouldInterceptRequest(request.url)
            }
            return super.shouldInterceptRequest(view, request)
          }

          override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
          ): Boolean {
            val uri = request.url
            if (uri.host == LocalAssetServer.VIRTUAL_HOST) {
              return false // Interne Links bleiben in der App
            }
            openExternalInBrowser(uri)
            return true
          }

          override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            if (!url.isNullOrBlank()) {
              lastUrls[tabId] = url
            }
            callbacks.onPageStateChanged(
              tabId = tabId,
              url = url,
              title = view.title,
              isLoading = true,
              progress = view.progress,
              canGoBack = view.canGoBack(),
            )
          }

          override fun onPageFinished(view: WebView, url: String?) {
            if (!url.isNullOrBlank()) {
              lastUrls[tabId] = url
            }
            callbacks.onPageStateChanged(
              tabId = tabId,
              url = url,
              title = view.title,
              isLoading = false,
              progress = 100,
              canGoBack = view.canGoBack(),
            )
          }

          override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail,
          ): Boolean {
            // Absturz des Chromium-Renderers sauber abfangen und Tab neu aufbauen
            val currentUrl = view.url ?: lastUrls[tabId] ?: LocalAssetServer.HOME_URL
            pool.remove(tabId)
            disposeWebView(view)

            val replacement = createConfiguredWebView(tabId)
            pool[tabId] = replacement
            replacement.loadUrl(currentUrl)
            callbacks.onRendererRecovered(tabId)
            return true
          }
        }

      webChromeClient =
        object : WebChromeClient() {
          override fun onProgressChanged(view: WebView, newProgress: Int) {
            callbacks.onPageStateChanged(
              tabId = tabId,
              url = view.url,
              title = view.title,
              isLoading = newProgress < 100,
              progress = newProgress,
              canGoBack = view.canGoBack(),
            )
          }

          override fun onReceivedTitle(view: WebView, title: String?) {
            callbacks.onPageStateChanged(
              tabId = tabId,
              url = view.url,
              title = title,
              isLoading = view.progress < 100,
              progress = view.progress,
              canGoBack = view.canGoBack(),
            )
          }
        }

      // Long-Press auf Links innerhalb der Webseite -> Kontextmenü "In neuem Tab öffnen"
      setOnLongClickListener { view ->
        val wv = view as WebView
        val hitResult = wv.hitTestResult
        when (hitResult.type) {
          WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
            val href = hitResult.extra
            if (!href.isNullOrBlank()) {
              callbacks.onLinkLongPressed(url = href, title = null)
              true
            } else {
              false
            }
          }
          WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
            val hrefHandler =
              Handler(Looper.getMainLooper()) { msg ->
                val href = msg.data.getString("url")
                val linkTitle = msg.data.getString("title")
                if (!href.isNullOrBlank()) {
                  callbacks.onLinkLongPressed(url = href, title = linkTitle)
                }
                true
              }
            wv.requestFocusNodeHref(Message.obtain(hrefHandler))
            true
          }
          else -> false
        }
      }
    }
  }

  private fun openExternalInBrowser(uri: Uri) {
    try {
      val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      appContext.startActivity(intent)
    } catch (_: Throwable) {
      // Kein externer Browser installiert oder ungültiges URI-Schema
    }
  }
}
