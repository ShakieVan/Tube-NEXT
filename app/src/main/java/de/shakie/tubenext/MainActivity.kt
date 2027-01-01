package de.shakie.tubenext

import android.Manifest
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ActivityNotFoundException
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.getSystemService
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.core.view.WindowCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import de.shakie.tubenext.audio.AndroidBackgroundAudioCoordinator
import de.shakie.tubenext.audio.BackgroundAudioCoordinatorViewModel
import de.shakie.tubenext.browser.LinkInterceptor
import de.shakie.tubenext.browser.LinkInteractionPolicy
import de.shakie.tubenext.browser.LinkMenuAction
import de.shakie.tubenext.browser.LinkMenuActionCallbacks
import de.shakie.tubenext.browser.YouTubeNavigationPolicy
import de.shakie.tubenext.browser.YouTubeLinkAssociation
import de.shakie.tubenext.browser.YouTubeLinkAssociationState
import de.shakie.tubenext.browser.YouTubeLinkOnboardingPolicy
import de.shakie.tubenext.diagnostics.ProgressLayoutDiagnosticExporter
import de.shakie.tubenext.diagnostics.ProgressLayoutDiagnosticStore
import de.shakie.tubenext.engine.BrowserEngine
import de.shakie.tubenext.engine.EngineCallbacks
import de.shakie.tubenext.engine.EngineHomeFeedSettings
import de.shakie.tubenext.engine.EngineTab
import de.shakie.tubenext.engine.EngineType
import de.shakie.tubenext.engine.EngineWatchProgress
import de.shakie.tubenext.engine.gecko.GeckoBrowserEngine
import de.shakie.tubenext.tabs.AppTab
import de.shakie.tubenext.tabs.BlankTabRecoveryPolicy
import de.shakie.tubenext.tabs.CanonicalTabHistory
import de.shakie.tubenext.tabs.NewTabOpeningMode
import de.shakie.tubenext.tabs.TabManager
import de.shakie.tubenext.tabs.TabPersistence
import de.shakie.tubenext.tabs.TabPreviewStore
import de.shakie.tubenext.tabs.TabSession
import de.shakie.tubenext.tabs.WatchProgress
import de.shakie.tubenext.tabs.YouTubePreviewArtworkLoader
import de.shakie.tubenext.update.GitHubReleaseClient
import de.shakie.tubenext.update.UpdateAsset
import de.shakie.tubenext.update.UpdateCheckResult
import de.shakie.tubenext.update.UpdateCheckStatus
import de.shakie.tubenext.update.UpdateDownloader
import de.shakie.tubenext.update.UpdateInstallHelper
import de.shakie.tubenext.update.UpdateNotifier
import de.shakie.tubenext.update.UpdatePreferences
import de.shakie.tubenext.update.UpdateRelease
import de.shakie.tubenext.update.VersionNames
import de.shakie.tubenext.ui.TabOverviewAdapter
import de.shakie.tubenext.ui.TabOverviewItem
import org.mozilla.geckoview.GeckoView
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private val backgroundAudioCoordinatorViewModel by viewModels<BackgroundAudioCoordinatorViewModel>()
    private lateinit var toolbar: MaterialToolbar
    private lateinit var tabLayout: TabLayout
    private lateinit var urlTextView: TextView
    private lateinit var backButton: ImageButton
    private lateinit var forwardButton: ImageButton
    private lateinit var reloadButton: ImageButton
    private lateinit var privacyShareButton: ImageButton
    private lateinit var tabSwitcherButton: FrameLayout
    private lateinit var homeFeedMenuButton: ImageButton
    private lateinit var tabCountBadge: TextView
    private lateinit var loadingOverlay: FrameLayout
    private lateinit var loadingProgress: ProgressBar
    private lateinit var loadingLabel: TextView
    private lateinit var webViewContainer: FrameLayout
    private lateinit var fullscreenContainer: FrameLayout
    private lateinit var browserEngine: BrowserEngine
    private lateinit var tabManager: TabManager
    private lateinit var tabPreviewStore: TabPreviewStore
    private lateinit var backgroundAudioCoordinator: AndroidBackgroundAudioCoordinator
    private lateinit var preferences: SharedPreferences
    private lateinit var updatePreferences: UpdatePreferences
    private lateinit var progressLayoutDiagnosticExporter: ProgressLayoutDiagnosticExporter
    private lateinit var progressLayoutDiagnosticStore: ProgressLayoutDiagnosticStore
    private val tabPreviewArtworkLoader = YouTubePreviewArtworkLoader()
    private val tabPreviewArtworkExecutor = Executors.newFixedThreadPool(2)
    private val progressDiagnosticScreenshotExecutor = Executors.newSingleThreadExecutor()

    private val browserTabs = linkedMapOf<String, AppTab>()
    private var selectedTabId: String? = null
    private var tabSelectionUpdateInProgress = false
    private var updateCheckInProgress = false
    private var latestUpdateResult: UpdateCheckResult? = null
    private var updateDownloadHandle: UpdateDownloader.DownloadHandle? = null
    private var settingsDialog: androidx.appcompat.app.AlertDialog? = null
    private var linkMenuDialog: androidx.appcompat.app.AlertDialog? = null
    private var watchShareDialog: androidx.appcompat.app.AlertDialog? = null
    private var watchPositionRequestPending = false
    private var youtubeLinkAssociationStatusTextView: TextView? = null
    private var activeTabOverviewAdapter: TabOverviewAdapter? = null
    private var batteryOptimizationDialogVisible = false
    private var pendingUpdateNotificationRelease: UpdateRelease? = null
    private var updatePermissionDialogVisible = false
    private var youtubeLinkOnboardingVisible = false
    private var awaitingYouTubeLinkSettingsResult = false
    private var landscapeVideoModeActive = false
    private var landscapeVideoScale = 1f
    private var landscapeVideoTranslationX = 0f
    private var landscapeVideoTranslationY = 0f
    private var geckoRenderHealthGeneration = 0L
    private var lastGeckoSurfaceRecoveryAtMs = 0L
    private var lastGeckoSurfaceRecoveryTabId: String? = null
    private val lastGeckoFreshLoadAtMs = mutableMapOf<String, Long>()
    private val loggedProcessExitKeys = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Debug builds only: lets an agent operate a locked test phone over the lock screen
        // without unlocking it (adb shell setprop log.tag.TubeNextTestLock DEBUG). Always set
        // the property back to INFO after the test; release builds never read it.
        if (BuildConfig.DEBUG && Log.isLoggable(TEST_LOCK_LOG_TAG, Log.DEBUG)) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        setContentView(R.layout.activity_main)

        toolbar = findViewById(R.id.toolbar)
        tabLayout = findViewById(R.id.tabLayout)
        urlTextView = findViewById(R.id.urlText)
        backButton = findViewById(R.id.backButton)
        forwardButton = findViewById(R.id.forwardButton)
        reloadButton = findViewById(R.id.reloadButton)
        privacyShareButton = findViewById(R.id.privacyShareButton)
        tabSwitcherButton = findViewById(R.id.tabSwitcherButton)
        homeFeedMenuButton = findViewById(R.id.homeFeedMenuButton)
        tabCountBadge = findViewById(R.id.tabCountBadge)
        loadingOverlay = findViewById(R.id.loadingOverlay)
        loadingProgress = findViewById(R.id.loadingProgress)
        loadingLabel = findViewById(R.id.loadingLabel)
        webViewContainer = findViewById(R.id.webViewContainer)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)
        browserEngine = GeckoBrowserEngine(
            activity = this,
            shouldUseDesktopMode = ::shouldUseDesktopMode
        )
        tabManager = TabManager(TabPersistence(this))
        tabPreviewStore = TabPreviewStore(this)
        backgroundAudioCoordinator = backgroundAudioCoordinatorViewModel.coordinator
        preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
        updatePreferences = UpdatePreferences(this)
        progressLayoutDiagnosticExporter = ProgressLayoutDiagnosticExporter(this)
        progressLayoutDiagnosticStore = ProgressLayoutDiagnosticStore(this)

        setupToolbar()
        setupTabs()
        setupBackNavigation()
        restoreOrCreateInitialTab()
        handleIncomingIntent(intent)
        if (!maybeShowPostInstallPermissionReminder() &&
            !maybeShowYouTubeLinkOnboarding()
        ) {
            maybeShowBatteryOptimizationHint()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (::backgroundAudioCoordinator.isInitialized) {
            backgroundAudioCoordinator.onUserInteraction()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != UPDATE_NOTIFICATION_PERMISSION_REQUEST_CODE) return
        val release = pendingUpdateNotificationRelease ?: return
        pendingUpdateNotificationRelease = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            UpdateNotifier.showUpdateAvailable(this, release)
        } else {
            Snackbar.make(webViewContainer, R.string.update_notification_permission_denied, Snackbar.LENGTH_LONG)
                .setAction(R.string.update_action_open_manager) {
                    showUpdateManager(UpdateCheckResult(UpdateCheckStatus.UPDATE_AVAILABLE, release))
                }
                .show()
        }
    }

    override fun onPause() {
        geckoRenderHealthGeneration += 1
        currentTab()?.engineTab?.onPause()
        super.onPause()
        tabManager.persist()
    }

    override fun onResume() {
        super.onResume()
        currentTab()?.let { tab ->
            ensureTabAwake(tab.id, "activity-resume")
        }?.engineTab?.let { engineTab ->
            engineTab.onResume()
            if (::backgroundAudioCoordinator.isInitialized &&
                backgroundAudioCoordinator.consumeForegroundRecoveryPending()
            ) {
                engineTab.recoverFromAudioRouteChange()
            }
        }
        logRecentProcessExitInfo("activity-resume")
        scheduleGeckoRenderHealthCheck("activity-resume")
        refreshYouTubeLinkAssociationStatus()
        if (awaitingYouTubeLinkSettingsResult) {
            awaitingYouTubeLinkSettingsResult = false
            webViewContainer.postDelayed(::showYouTubeLinkSettingsResult, 350L)
        }
    }

    override fun onStart() {
        super.onStart()
        if (::backgroundAudioCoordinator.isInitialized) {
            backgroundAudioCoordinator.onAppForegrounded()
        }
        checkForUpdates(showDialog = false, force = false)
    }

    override fun onStop() {
        if (::backgroundAudioCoordinator.isInitialized) {
            prepareBackgroundAudioArtwork()
            backgroundAudioCoordinator.onAppBackgrounded()
        }
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::browserEngine.isInitialized || !::tabManager.isInitialized) return
        Log.i("TUBENEXT_MEMORY", "onTrimMemory level=$level tabs=${browserTabs.size}")
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            prepareHiddenUiMemoryTrim("trim-memory-$level")
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            hibernateExpendableBackgroundTabs("trim-memory-$level")
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            enterLandscapeVideoModeIfNeeded()
        } else if (newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) {
            currentTab()?.engineTab?.exitFullscreenIfNeeded()
            disableLandscapeVideoMode()
        }
        updateBrowserChromeVisibility()
    }

    override fun onDestroy() {
        activeTabOverviewAdapter = null
        updateDownloadHandle?.cancel()
        val keepBrowserSessions = isChangingConfigurations
        browserTabs.values.forEach { tab ->
            webViewContainer.removeView(tab.engineTab.view)
            if (keepBrowserSessions) {
                tab.engineTab.detach()
            } else {
                tab.engineTab.stopLoading()
                tab.engineTab.destroy()
            }
        }
        browserTabs.clear()
        if (!keepBrowserSessions && ::backgroundAudioCoordinator.isInitialized) {
            backgroundAudioCoordinator.shutdown()
        }
        if (!keepBrowserSessions) {
            browserEngine.shutdown()
        }
        tabPreviewArtworkExecutor.shutdownNow()
        progressDiagnosticScreenshotExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun setupToolbar() {
        toolbar.title = null
        toolbar.subtitle = null
        backButton.setOnClickListener {
            currentTab()?.let(::navigateBackForTab)
        }
        forwardButton.setOnClickListener {
            currentTab()?.let(::navigateForwardForTab)
        }
        reloadButton.setOnClickListener {
            reloadCurrentTab()
        }
        privacyShareButton.setOnClickListener {
            shareCurrentWatchPage()
        }
        tabSwitcherButton.setOnClickListener {
            showTabOverview()
        }
        homeFeedMenuButton.setOnClickListener {
            showSettingsPage()
        }
        urlTextView.setOnClickListener {
            currentTab()?.url?.takeIf { it.isNotBlank() }?.let(::copyToClipboard)
        }
        urlTextView.setOnLongClickListener {
            promptForUrlEdit()
            true
        }
    }

    private fun setupTabs() {
        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                if (tabSelectionUpdateInProgress) return
                val tabId = tab.tag as? String ?: return
                selectTab(tabId)
            }

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit

            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val current = currentTab()
                if (current?.engineTab?.isInCustomView() == true) {
                    current.engineTab.exitFullscreenIfNeeded()
                    return
                }
                if (landscapeVideoModeActive) {
                    disableLandscapeVideoMode()
                    return
                }
                if (current == null || !navigateBackForTab(current)) {
                    finish()
                }
            }
        })
    }

    private fun restoreOrCreateInitialTab() {
        val restored = tabManager.restore()
        tabPreviewStore.prune(restored.map { it.id }.toSet())
        if (restored.isEmpty()) {
            createAndSelectTab(DEFAULT_URL)
            return
        }
        val selectedId = tabManager.selectedTabId() ?: restored.first().id
        restored.forEach { session ->
            createBrowserTab(session, loadInitialUrl = session.id == selectedId)
        }
        syncTabLayout()
        selectTab(selectedId, persistSelection = false)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_SHOW_UPDATE_MANAGER, false) == true) {
            showUpdateManager()
        }
        val data = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        if (!LinkInterceptor.isYouTubeUri(data)) return
        val url = data.toString()
        val current = currentTab()
        if (current == null) {
            createAndSelectTab(url)
            return
        }
        createAndSelectTab(url)
    }

    private fun createAndSelectTab(url: String): AppTab {
        val normalizedUrl = normalizeStartUrl(url)
        val targetUrl = normalizedUrl
        val session = tabManager.create(targetUrl, "")
        val browserTab = createBrowserTab(session)
        syncTabLayout()
        selectTab(browserTab.id, persistSelection = false)
        return browserTab
    }

    /** Links opened "in a new tab" from inside a YouTube page; follows the user's setting. */
    private fun openLinkInNewTab(url: String) {
        if (currentNewTabOpeningMode().opensInBackground(hasSelectedTab = currentTab() != null)) {
            createBackgroundTab(url)
        } else {
            createAndSelectTab(url)
        }
    }

    /**
     * Appends a tab without selecting it. Like a restored tab it stays unloaded until it is
     * first shown, so a background watch page cannot start audio or cost Gecko memory early.
     */
    private fun createBackgroundTab(url: String) {
        val session = tabManager.create(normalizeStartUrl(url), "", select = false)
        val browserTab = createBrowserTab(session, loadInitialUrl = false)
        syncTabLayout()
        // Gives a background watch link its thumbnail in the tab overview without loading it.
        requestWatchArtworkPreview(browserTab.id, session.url)
        showBackgroundTabSnackbar(browserTab.id)
    }

    /**
     * LENGTH_LONG (2.75 s) vanished before "Anzeigen" could be reached. The message now stays
     * fully visible for a while and then fades out slowly; the action stays usable meanwhile.
     */
    private fun showBackgroundTabSnackbar(tabId: String) {
        val snackbar = Snackbar.make(
            webViewContainer,
            R.string.tab_opened_in_background,
            Snackbar.LENGTH_INDEFINITE
        ).setAction(R.string.tab_opened_in_background_show) {
            if (browserTabs.containsKey(tabId) && selectedTabId != tabId) {
                selectTab(tabId)
            }
        }
        val fadeOut = Runnable {
            snackbar.view.animate()
                .alpha(0f)
                .setDuration(BACKGROUND_TAB_SNACKBAR_FADE_MS)
                .withEndAction { snackbar.dismiss() }
                .start()
        }
        snackbar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                // Replaced by another message, action tapped or swiped away.
                webViewContainer.removeCallbacks(fadeOut)
                snackbar.view.animate().cancel()
            }
        })
        snackbar.show()
        // Respects a longer reading time set in Android's accessibility settings.
        val visibleMs = getSystemService(AccessibilityManager::class.java)
            ?.getRecommendedTimeoutMillis(
                BACKGROUND_TAB_SNACKBAR_VISIBLE_MS,
                AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
            )
            ?: BACKGROUND_TAB_SNACKBAR_VISIBLE_MS
        webViewContainer.postDelayed(fadeOut, visibleMs.toLong())
    }

    private fun createBrowserTab(session: TabSession, loadInitialUrl: Boolean = true): AppTab {
        val engineTab = browserEngine.createTab(
            tabId = session.id,
            initialUrl = session.restoreUrl(),
            title = session.title,
            loadInitialUrl = loadInitialUrl,
            callbacks = createEngineCallbacks()
        )

        val browserTab = AppTab(
            id = session.id,
            engineTab = engineTab,
            isDesktopMode = shouldUseDesktopMode(session.url),
            title = session.title,
            url = session.url,
            hasLoadedInitialUrl = loadInitialUrl,
            lastActivatedAtMs = SystemClock.uptimeMillis()
        )
        browserTab.engineTab.setDesktopMode(browserTab.isDesktopMode)
        browserTab.engineTab.setHomeFeedSettings(currentHomeFeedSettings())
        browserTab.engineTab.view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        browserTab.engineTab.view.visibility = View.GONE
        if (!loadInitialUrl) {
            browserTab.engineTab.onPause()
        }
        configureLongPressMenu(browserTab)
        browserTabs[session.id] = browserTab
        return browserTab
    }

    private fun reloadCurrentTab() {
        val tab = currentTab() ?: return
        // A fresh load like re-opening the URL: session.reload() stays in a page process that no
        // longer answers after a long background phase, and the tab would stay black. Only an
        // explicit reload uses the watch checkpoint; a healthy resumed session is left running.
        val target = BlankTabRecoveryPolicy.freshLoadUrl(
            tabUrl = tab.url,
            engineLocationUrl = tab.engineLocationUrl,
            restoreUrl = tabManager.restoreUrl(tab.id)
        )
        Log.i("TUBENEXT_RENDER", "manual reload tab=${tab.id} fresh=${target != null}")
        if (target != null) {
            tab.engineTab.loadUrl(target)
        } else {
            tab.engineTab.reload()
        }
    }

    private fun createEngineCallbacks(): EngineCallbacks {
        return EngineCallbacks(
            onOpenExternalUrl = ::openExternalUrl,
            onMainNavigationStarted = { tabId, url ->
                browserTabs[tabId]?.let { tab ->
                    tab.engineLocationUrl = url
                    tab.navigationHistory.recordNavigationStart(url)
                }
                onTabMainNavigationStarted(tabId)
                requestWatchArtworkPreview(tabId, url)
                if (selectedTabId == tabId) updateToolbarState()
            },
            onMainUrlUpdated = { tabId, url ->
                browserTabs[tabId]?.let { tab ->
                    tab.engineLocationUrl = url
                    tab.rawHistoryNavigationPending = false
                }
                updateTabState(tabId, newUrl = url)
                requestWatchArtworkPreview(tabId, url)
            },
            onMainTitleUpdated = { tabId, title ->
                updateTabState(tabId, newTitle = title)
            },
            onMainPageFinished = { tabId, url ->
                browserTabs[tabId]?.navigationHistory?.cancelPendingNavigation()
                browserTabs[tabId]?.rawHistoryNavigationPending = false
                if (selectedTabId == tabId) updateToolbarState()
                scheduleWatchViewportStabilization(tabId, url)
            },
            onPageReadyForPreview = ::onPageReadyForPreview,
            onProgressLayoutDiagnostic = { tabId, payload ->
                if (BuildConfig.PROGRESS_DIAGNOSTICS_ENABLED) {
                    recordProgressLayoutDiagnostic(tabId, payload)
                }
            },
            onProgressChanged = { tabId, progress ->
                updateToolbarState()
                onTabProgress(tabId, progress)
            },
            onNewTabRequest = ::openLinkInNewTab,
            onLinkMenuRequest = ::showLinkMenu,
            onHistoryAvailabilityChanged = { tabId, _, _ ->
                if (selectedTabId == tabId) updateToolbarState()
            },
            onFullscreenChanged = { _, isFullscreen ->
                if (isFullscreen) {
                    disableLandscapeVideoMode()
                    hideLoadingOverlay()
                }
                updateBrowserChromeVisibility()
            },
            onLoadError = { tabId ->
                browserTabs[tabId]?.navigationHistory?.cancelPendingNavigation()
                browserTabs[tabId]?.rawHistoryNavigationPending = false
                completeTabLoading(tabId, browserTabs[tabId]?.pageLoadGeneration)
                Snackbar.make(webViewContainer, R.string.page_load_error, Snackbar.LENGTH_SHORT).show()
            },
            onPlaybackStateChanged = { tabId, state ->
                backgroundAudioCoordinator.onForegroundPlaybackState(tabId, state)
            },
            onWatchProgress = { tabId, sample ->
                if (browserTabs[tabId]?.isHibernated == false) {
                    WatchProgress.fromSample(
                        sample.url, sample.positionSeconds, sample.durationSeconds, sample.ended
                    )?.let { tabManager.recordWatchProgress(tabId, it) }
                }
            },
            onMediaControlsChanged = { tabId, controls ->
                backgroundAudioCoordinator.onMediaControlsChanged(tabId, controls)
            },
            onMediaArtworkChanged = ::onMediaArtworkChanged,
            onEngineProcessGone = { tabId, reason ->
                recoverEngineTabAfterProcessExit(tabId, reason)
            }
        )
    }

    private fun prepareHiddenUiMemoryTrim(reason: String) {
        currentTab()?.takeIf { !it.isHibernated }?.let(::captureAndStoreTabPreview)
        browserTabs.values
            .filter { it.id != selectedTabId && !it.isHibernated }
            .forEach { tab ->
                runCatching {
                    tab.engineTab.onPause()
                }.onFailure { error ->
                    Log.w("TUBENEXT_MEMORY", "pause background tab failed tab=${tab.id} reason=$reason", error)
                }
            }
    }

    private fun hibernateExpendableBackgroundTabs(reason: String) {
        val liveTabs = browserTabs.values.filterNot { it.isHibernated }
        if (liveTabs.size <= TARGET_LIVE_GECKO_TABS_AFTER_TRIM) return

        var liveCount = liveTabs.size
        var hibernatedCount = 0
        liveTabs
            .filter(::canHibernateForMemoryPressure)
            .sortedBy { it.lastActivatedAtMs }
            .forEach { tab ->
                if (liveCount <= TARGET_LIVE_GECKO_TABS_AFTER_TRIM) return@forEach
                if (hibernateTabForMemoryPressure(tab, reason)) {
                    liveCount -= 1
                    hibernatedCount += 1
                }
            }

        if (hibernatedCount > 0) {
            Log.w(
                "TUBENEXT_MEMORY",
                "hibernated Gecko tabs count=$hibernatedCount reason=$reason liveRemaining=$liveCount"
            )
        }
    }

    private fun canHibernateForMemoryPressure(tab: AppTab): Boolean {
        if (tab.id == selectedTabId) return false
        if (tab.isHibernated) return false
        if (tab.engineTab.isInCustomView()) return false
        if (::backgroundAudioCoordinator.isInitialized &&
            backgroundAudioCoordinator.isPlaybackActiveForTab(tab.id)
        ) {
            return false
        }
        if (isContextPreservingYouTubePage(tab.url)) return false
        return isWatchYouTubeUrl(tab.url)
    }

    private fun isContextPreservingYouTubePage(url: String): Boolean {
        return YouTubeNavigationPolicy.isSupportedYouTubeUrl(url) && !isWatchYouTubeUrl(url)
    }

    private fun hibernateTabForMemoryPressure(tab: AppTab, reason: String): Boolean {
        val oldEngineTab = tab.engineTab
        if (oldEngineTab is HibernatedEngineTab) return false

        Log.w("TUBENEXT_MEMORY", "hibernate Gecko tab tab=${tab.id} reason=$reason url=${tab.url}")
        if (::backgroundAudioCoordinator.isInitialized) {
            backgroundAudioCoordinator.onTabSuspended(tab.id)
        }
        (oldEngineTab.view.parent as? ViewGroup)?.removeView(oldEngineTab.view)
        runCatching {
            oldEngineTab.stopLoading()
        }.onFailure { error ->
            Log.w("TUBENEXT_MEMORY", "stop hibernating tab failed tab=${tab.id}", error)
        }
        runCatching {
            oldEngineTab.destroy()
        }.onFailure { error ->
            Log.w("TUBENEXT_MEMORY", "destroy hibernating tab failed tab=${tab.id}", error)
        }

        tab.engineTab = HibernatedEngineTab(this, tab.id, tab.title, tab.url).apply {
            view.layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            view.visibility = View.GONE
        }
        tab.isHibernated = true
        tab.hibernatedReason = reason
        tab.hasLoadedInitialUrl = false
        tab.loadingOverlayVisible = false
        tab.loadingProgress = 0
        tab.watchStabilizationGeneration += 1
        return true
    }

    private fun ensureTabAwake(tabId: String, reason: String): AppTab? {
        val tab = browserTabs[tabId] ?: return null
        if (!tab.isHibernated) return tab

        val url = tabManager.restoreUrl(tabId) ?: tab.url.ifBlank { DEFAULT_URL }
        val title = tab.title
        Log.i(
            "TUBENEXT_MEMORY",
            "wake hibernated Gecko tab tab=$tabId reason=$reason hibernatedReason=${tab.hibernatedReason} url=$url"
        )
        (tab.engineTab.view.parent as? ViewGroup)?.removeView(tab.engineTab.view)

        val engineTab = browserEngine.createTab(
            tabId = tab.id,
            initialUrl = url,
            title = title,
            loadInitialUrl = true,
            callbacks = createEngineCallbacks()
        )
        tab.engineTab = engineTab
        tab.isDesktopMode = shouldUseDesktopMode(url)
        tab.isHibernated = false
        tab.hibernatedReason = ""
        tab.hasLoadedInitialUrl = true
        tab.loadingOverlayVisible = true
        tab.loadingProgress = 8
        tab.pageLoadGeneration += 1
        tab.watchStabilizationGeneration += 1
        engineTab.setDesktopMode(tab.isDesktopMode)
        engineTab.setHomeFeedSettings(currentHomeFeedSettings())
        engineTab.view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        engineTab.view.visibility = View.GONE
        configureLongPressMenu(tab)
        return tab
    }

    private fun updateTabState(tabId: String, newUrl: String? = null, newTitle: String? = null) {
        val tab = browserTabs[tabId] ?: return
        val updatedUrl = newUrl
            ?.takeIf(YouTubeNavigationPolicy::isUserVisibleUrl)
            ?: tab.url
        val updatedTitle = normalizeTabTitle(newTitle ?: tab.title)
        if (updatedUrl == tab.url && updatedTitle == tab.title) return

        tab.navigationHistory.record(updatedUrl)
        tab.url = updatedUrl
        tab.title = updatedTitle
        tabManager.update(tabId, updatedUrl, updatedTitle)
        syncTabLayout()
        if (selectedTabId == tabId) {
            if (!updatedUrl.contains("/watch")) {
                disableLandscapeVideoMode()
            } else if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                enterLandscapeVideoModeIfNeeded()
            }
            updateToolbarState()
            updateBrowserChromeVisibility()
        }
    }

    private fun selectTab(
        tabId: String,
        persistSelection: Boolean = true,
        capturePreviousPreview: Boolean = true
    ) {
        if (!browserTabs.containsKey(tabId)) return
        val previousTab = currentTab()?.takeIf { it.id != tabId }
        if (capturePreviousPreview) {
            previousTab?.let(::captureAndStoreTabPreview)
        }
        previousTab?.engineTab?.onPause()
        ensureTabAwake(tabId, "tab-selected") ?: return
        selectedTabId = tabId
        attachOnlySelectedTabView(tabId)
        currentTab()?.let { tab ->
            tab.lastActivatedAtMs = SystemClock.uptimeMillis()
            tab.engineTab.onResume()
            if (!tab.hasLoadedInitialUrl) {
                tab.hasLoadedInitialUrl = true
                tab.engineTab.loadUrl(tabManager.restoreUrl(tabId) ?: tab.url.ifBlank { DEFAULT_URL })
            }
            schedulePendingPreviewCapture(tab)
        }
        updateToolbarState()
        if (persistSelection) {
            tabManager.select(tabId)
        }
        refreshLoadingOverlayForSelectedTab()
        if (!isCurrentTabWatchPage()) {
            disableLandscapeVideoMode()
        } else if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            enterLandscapeVideoModeIfNeeded()
        }
        updateBrowserChromeVisibility()
        syncTabLayout()
        scheduleGeckoRenderHealthCheck("tab-selected")
    }

    private fun attachOnlySelectedTabView(tabId: String) {
        browserTabs.forEach { (id, tab) ->
            val view = tab.engineTab.view
            if (id == tabId) {
                val parent = view.parent as? ViewGroup
                if (parent != webViewContainer) {
                    parent?.removeView(view)
                    webViewContainer.addView(view)
                }
                view.visibility = View.VISIBLE
                view.requestLayout()
            } else {
                if (view.parent == webViewContainer) {
                    webViewContainer.removeView(view)
                }
                view.visibility = View.GONE
            }
        }
    }

    private fun recoverEngineTabAfterProcessExit(tabId: String, reason: String) {
        webViewContainer.post {
            val oldTab = browserTabs[tabId] ?: return@post
            val wasSelected = selectedTabId == tabId
            val url = oldTab.url.ifBlank { DEFAULT_URL }
            val title = oldTab.title
            val history = oldTab.navigationHistory.snapshot()
            Log.w("TUBENEXT_RENDER", "recreate Gecko tab tab=$tabId reason=$reason selected=$wasSelected url=$url")

            geckoRenderHealthGeneration += 1
            browserTabs.remove(tabId)
            (oldTab.engineTab.view.parent as? ViewGroup)?.removeView(oldTab.engineTab.view)
            runCatching {
                oldTab.engineTab.stopLoading()
            }.onFailure { error ->
                Log.w("TUBENEXT_RENDER", "stop crashed Gecko tab failed tab=$tabId", error)
            }
            runCatching {
                oldTab.engineTab.destroy()
            }.onFailure { error ->
                Log.w("TUBENEXT_RENDER", "destroy crashed Gecko tab failed tab=$tabId", error)
            }

            val replacement = createBrowserTab(
                tabManager.all().firstOrNull { it.id == tabId }
                    ?: TabSession(id = tabId, url = url, title = title),
                loadInitialUrl = wasSelected
            )
            replacement.navigationHistory.restore(history)
            replacement.title = title
            replacement.url = url
            tabManager.update(tabId, url, title)

            if (wasSelected) {
                selectedTabId = tabId
                attachOnlySelectedTabView(tabId)
                replacement.engineTab.onResume()
                updateToolbarState()
                refreshLoadingOverlayForSelectedTab()
                syncTabLayout()
                scheduleGeckoRenderHealthCheck("engine-$reason-recovered", delayMs = 1_500L)
            } else {
                syncTabLayout()
            }
        }
    }

    private fun scheduleGeckoRenderHealthCheck(
        reason: String,
        delayMs: Long = GECKO_RENDER_HEALTH_CHECK_DELAY_MS
    ) {
        if (browserEngine.type != EngineType.GECKO) return
        val tabId = selectedTabId ?: return
        val generation = ++geckoRenderHealthGeneration
        webViewContainer.postDelayed({
            checkGeckoRenderHealth(tabId, generation, reason, attempt = 1)
        }, delayMs)
    }

    private fun scheduleGeckoRenderHealthRetry(
        tabId: String,
        generation: Long,
        reason: String,
        attempt: Int
    ) {
        webViewContainer.postDelayed({
            checkGeckoRenderHealth(tabId, generation, reason, attempt)
        }, GECKO_RENDER_HEALTH_RECHECK_DELAY_MS)
    }

    private fun checkGeckoRenderHealth(
        tabId: String,
        generation: Long,
        reason: String,
        attempt: Int
    ) {
        val tab = healthCheckedGeckoTab(tabId, generation) ?: return
        val geckoView = tab.engineTab.view as? GeckoView ?: return
        if (tab.loadingOverlayVisible) {
            if (attempt < GECKO_RENDER_HEALTH_MAX_ATTEMPTS) {
                scheduleGeckoRenderHealthRetry(tabId, generation, reason, attempt + 1)
            } else {
                Log.i("TUBENEXT_RENDER", "render health skipped while loading tab=$tabId reason=$reason")
            }
            return
        }
        if (geckoView.width <= 0 || geckoView.height <= 0 || geckoView.parent != webViewContainer) {
            handleGeckoRenderHealthFailure(
                tabId = tabId,
                generation = generation,
                reason = "$reason:no-visible-frame",
                attempt = attempt,
                error = null
            )
            return
        }

        // A compositor that waits on an unresponsive page process may never answer the capture;
        // the timeout turns that silence into a failed attempt instead of ending the check.
        var settled = false
        val captureTimeout = Runnable {
            if (settled) return@Runnable
            settled = true
            handleGeckoRenderHealthFailure(tabId, generation, "$reason:capture-timeout", attempt, null)
        }
        webViewContainer.postDelayed(captureTimeout, GECKO_RENDER_HEALTH_CAPTURE_TIMEOUT_MS)
        runCatching {
            geckoView.capturePixels().accept(
                { captured ->
                    runOnUiThread {
                        webViewContainer.removeCallbacks(captureTimeout)
                        if (settled) {
                            captured?.recycle()
                            return@runOnUiThread
                        }
                        settled = true
                        handleGeckoRenderHealthCapture(tabId, generation, reason, attempt, captured)
                    }
                },
                { error ->
                    runOnUiThread {
                        webViewContainer.removeCallbacks(captureTimeout)
                        if (settled) return@runOnUiThread
                        settled = true
                        handleGeckoRenderHealthFailure(tabId, generation, reason, attempt, error)
                    }
                }
            )
        }.onFailure { error ->
            webViewContainer.removeCallbacks(captureTimeout)
            if (!settled) {
                settled = true
                handleGeckoRenderHealthFailure(tabId, generation, reason, attempt, error)
            }
        }
    }

    private fun handleGeckoRenderHealthCapture(
        tabId: String,
        generation: Long,
        reason: String,
        attempt: Int,
        captured: Bitmap?
    ) {
        healthCheckedGeckoTab(tabId, generation) ?: return
        if (captured == null) {
            handleGeckoRenderHealthFailure(tabId, generation, "$reason:null-capture", attempt, null)
            return
        }
        val isBlank = runCatching {
            isEffectivelyBlankPreview(captured)
        }.getOrDefault(false)
        captured.recycle()
        if (!isBlank) {
            Log.i("TUBENEXT_RENDER", "render health ok tab=$tabId attempt=$attempt reason=$reason")
            return
        }

        if (attempt < GECKO_RENDER_HEALTH_MAX_ATTEMPTS) {
            Log.w("TUBENEXT_RENDER", "blank Gecko capture tab=$tabId attempt=$attempt reason=$reason")
            scheduleGeckoRenderHealthRetry(tabId, generation, "$reason:blank", attempt + 1)
            return
        }
        recoverVisibleGeckoSurface(tabId, "$reason:blank-capture")
    }

    private fun handleGeckoRenderHealthFailure(
        tabId: String,
        generation: Long,
        reason: String,
        attempt: Int,
        error: Throwable?
    ) {
        healthCheckedGeckoTab(tabId, generation) ?: return
        if (attempt < GECKO_RENDER_HEALTH_MAX_ATTEMPTS) {
            Log.w("TUBENEXT_RENDER", "Gecko capture failed tab=$tabId attempt=$attempt reason=$reason", error)
            scheduleGeckoRenderHealthRetry(tabId, generation, "$reason:capture-failed", attempt + 1)
            return
        }
        logRecentProcessExitInfo("render-health-failure:$reason")
        recoverVisibleGeckoSurface(tabId, "$reason:capture-failed")
    }

    private fun logRecentProcessExitInfo(reason: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val activityManager = getSystemService<ActivityManager>() ?: return
        val exits = runCatching {
            activityManager.getHistoricalProcessExitReasons(packageName, 0, RECENT_EXIT_INFO_LIMIT)
        }.getOrElse { error ->
            Log.w("TUBENEXT_EXIT", "read process exit info failed reason=$reason", error)
            return
        }
        exits.forEach { exit ->
            val processName = exit.processName.orEmpty()
            if (!processName.startsWith(packageName)) return@forEach
            val key = "${exit.timestamp}:${exit.pid}:$processName:${exit.reason}:${exit.status}"
            if (!loggedProcessExitKeys.add(key)) return@forEach
            Log.w(
                "TUBENEXT_EXIT",
                "recent process exit trigger=$reason process=$processName pid=${exit.pid} " +
                    "reason=${exit.reason} status=${exit.status} " +
                    "importance=${exit.importance} pss=${exit.pss} rss=${exit.rss} " +
                    "description=${exit.description.orEmpty()}"
            )
        }
    }

    private fun recoverVisibleGeckoSurface(tabId: String, reason: String) {
        val tab = healthCheckedGeckoTab(tabId, geckoRenderHealthGeneration) ?: return
        val view = tab.engineTab.view as? GeckoView ?: return
        val now = SystemClock.uptimeMillis()
        val msSinceReattach = lastGeckoSurfaceRecoveryTabId?.let { now - lastGeckoSurfaceRecoveryAtMs }
        val action = BlankTabRecoveryPolicy.decide(
            afterSurfaceReattach = reason.startsWith(POST_SURFACE_RECOVERY_REASON),
            msSinceTabReattach = msSinceReattach?.takeIf { lastGeckoSurfaceRecoveryTabId == tabId },
            msSinceAnyReattach = msSinceReattach,
            msSinceTabFreshLoad = lastGeckoFreshLoadAtMs[tabId]?.let { now - it },
            videoMayFillFrame = isVideoFillingGeckoFrame(tabId)
        )
        when (action) {
            BlankTabRecoveryPolicy.Action.REATTACH_SURFACE -> Unit
            BlankTabRecoveryPolicy.Action.FRESH_LOAD -> {
                freshLoadBlankGeckoTab(tab, reason, now)
                return
            }
            BlankTabRecoveryPolicy.Action.SKIP_THROTTLED,
            BlankTabRecoveryPolicy.Action.SKIP_VIDEO -> {
                Log.w("TUBENEXT_RENDER", "skip Gecko render recovery action=$action tab=$tabId reason=$reason")
                return
            }
        }
        lastGeckoSurfaceRecoveryAtMs = now
        lastGeckoSurfaceRecoveryTabId = tabId
        Log.w("TUBENEXT_RENDER", "recover Gecko surface tab=$tabId reason=$reason url=${tab.url}")

        (view.parent as? ViewGroup)?.removeView(view)
        view.visibility = View.VISIBLE
        webViewContainer.post {
            val currentTab = healthCheckedGeckoTab(tabId, geckoRenderHealthGeneration) ?: return@post
            val currentView = currentTab.engineTab.view
            if (currentView.parent != webViewContainer) {
                (currentView.parent as? ViewGroup)?.removeView(currentView)
                webViewContainer.addView(currentView)
            }
            currentView.visibility = View.VISIBLE
            currentView.requestLayout()
            currentTab.engineTab.onResume()
            scheduleGeckoRenderHealthCheck(POST_SURFACE_RECOVERY_REASON)
        }
    }

    /**
     * Second repair step, after a re-attach left the frame blank: a fresh load like re-opening the
     * URL lets Gecko leave an unresponsive page process. Limited by [BlankTabRecoveryPolicy].
     */
    private fun freshLoadBlankGeckoTab(tab: AppTab, reason: String, now: Long) {
        val target = BlankTabRecoveryPolicy.freshLoadUrl(
            tabUrl = tab.url,
            engineLocationUrl = tab.engineLocationUrl,
            restoreUrl = tabManager.restoreUrl(tab.id)
        )
        if (target == null) {
            Log.w(
                "TUBENEXT_RENDER",
                "skip fresh load of blank Gecko tab without tab URL tab=${tab.id} reason=$reason"
            )
            return
        }
        lastGeckoFreshLoadAtMs[tab.id] = now
        logRecentProcessExitInfo("fresh-load:$reason")
        Log.w("TUBENEXT_RENDER", "fresh load blank Gecko tab tab=${tab.id} reason=$reason url=$target")
        tab.engineTab.loadUrl(target)
        scheduleGeckoRenderHealthCheck("post-fresh-load", delayMs = GECKO_POST_FRESH_LOAD_CHECK_DELAY_MS)
    }

    private fun isVideoFillingGeckoFrame(tabId: String): Boolean {
        val playing = ::backgroundAudioCoordinator.isInitialized &&
            backgroundAudioCoordinator.isPlaybackActiveForTab(tabId)
        val landscapeWatch = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            isCurrentTabWatchPage()
        return playing || landscapeVideoModeActive || landscapeWatch
    }

    private fun healthCheckedGeckoTab(tabId: String, generation: Long): AppTab? {
        if (generation != geckoRenderHealthGeneration) return null
        if (selectedTabId != tabId) return null
        if (isFinishing || isDestroyed) return null
        return browserTabs[tabId]?.takeIf { tab ->
            tab.engineTab.view is GeckoView &&
                tab.engineTab.view.visibility == View.VISIBLE &&
                tab.hasLoadedInitialUrl
        }
    }

    private fun showSettingsPage() {
        settingsDialog?.dismiss()
        youtubeLinkAssociationStatusTextView = null
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(4))
        }
        container.addView(settingsSectionTitle(R.string.settings_section_home_feed))
        container.addView(settingsCheckBox(KEY_SHOW_SHORTS, R.string.home_feed_show_shorts, true))
        container.addView(
            settingsCheckBox(
                KEY_SHOW_COMMUNITY_POSTS,
                R.string.home_feed_show_community,
                true
            )
        )
        container.addView(
            settingsCheckBox(
                KEY_SHOW_WATCH_HISTORY,
                R.string.home_feed_show_history,
                true
            )
        )
        container.addView(settingsDivider())
        container.addView(settingsSectionTitle(R.string.settings_section_watch_page))
        container.addView(
            settingsCheckBox(
                KEY_HIDE_WATCH_BRANDING,
                R.string.watch_page_hide_branding,
                false
            )
        )
        container.addView(watchDislikesCheckBox())
        container.addView(settingsDivider())
        container.addView(settingsSectionTitle(R.string.settings_section_tabs))
        addNewTabOpeningModeSetting(container)
        if (BuildConfig.PROGRESS_DIAGNOSTICS_ENABLED) {
            addProgressDiagnosticSettings(container)
        }
        if (BuildConfig.YOUTUBE_LINK_HANDLING_ENABLED) {
            container.addView(settingsDivider())
            container.addView(settingsSectionTitle(R.string.settings_section_youtube_links))
            youtubeLinkAssociationStatusTextView = updateTextView()
            container.addView(youtubeLinkAssociationStatusTextView)
            container.addView(updateButton(R.string.youtube_links_open_settings).apply {
                setOnClickListener {
                    openYouTubeLinkSettings()
                }
            })
            refreshYouTubeLinkAssociationStatus()
        }
        container.addView(settingsDivider())
        container.addView(settingsSectionTitle(R.string.settings_section_updates))
        container.addView(updateStatusTextView())
        container.addView(updateButton(R.string.settings_open_update_manager).apply {
            setOnClickListener {
                showUpdateManager()
            }
        })
        container.addView(updateButton(R.string.update_open_install_settings).apply {
            setOnClickListener {
                openInstallSettings()
            }
        })
        container.addView(settingsDivider())
        container.addView(settingsSectionTitle(R.string.settings_section_background_playback))
        container.addView(batteryOptimizationStatusTextView())
        container.addView(batteryOptimizationHintCheckBox())
        container.addView(updateButton(R.string.battery_optimization_open_settings).apply {
            setOnClickListener {
                showBatteryOptimizationSettingsGuide()
            }
        })

        val scrollView = ScrollView(this).apply {
            addView(container)
        }
        settingsDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_title)
            .setView(scrollView)
            .setPositiveButton(android.R.string.ok, null)
            .create()
        settingsDialog?.setOnDismissListener {
            settingsDialog = null
            youtubeLinkAssociationStatusTextView = null
        }
        settingsDialog?.show()
    }

    private fun addNewTabOpeningModeSetting(container: LinearLayout) {
        container.addView(updateTextView().apply {
            text = getString(R.string.new_tab_mode_label)
        })
        val currentMode = currentNewTabOpeningMode()
        val group = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        listOf(
            NewTabOpeningMode.FOREGROUND to R.string.new_tab_mode_foreground,
            NewTabOpeningMode.BACKGROUND to R.string.new_tab_mode_background
        ).forEach { (mode, labelResId) ->
            group.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = getString(labelResId)
                tag = mode
                isChecked = mode == currentMode
            })
        }
        // Registered after the initial check so only real user choices are written.
        group.setOnCheckedChangeListener { radioGroup, checkedId ->
            val mode = radioGroup.findViewById<RadioButton>(checkedId)?.tag as? NewTabOpeningMode
                ?: return@setOnCheckedChangeListener
            preferences.edit()
                .putString(KEY_NEW_TAB_OPENING_MODE, mode.preferenceValue)
                .apply()
        }
        container.addView(group)
    }

    private fun currentNewTabOpeningMode(): NewTabOpeningMode {
        return NewTabOpeningMode.fromPreference(
            preferences.getString(KEY_NEW_TAB_OPENING_MODE, null)
        )
    }

    private fun addProgressDiagnosticSettings(container: LinearLayout) {
        container.addView(settingsDivider())
        container.addView(settingsSectionTitle(R.string.settings_section_progress_diagnostics))
        val status = updateTextView()
        val saveButton = updateButton(R.string.progress_diagnostics_save)
        val shareButton = updateButton(R.string.progress_diagnostics_share)
        val deleteButton = updateButton(R.string.progress_diagnostics_delete)
        val refresh = {
            val count = progressLayoutDiagnosticStore.count()
            status.text = getString(R.string.progress_diagnostics_count, count)
            saveButton.isEnabled = count > 0
            shareButton.isEnabled = count > 0
            deleteButton.isEnabled = count > 0
        }
        saveButton.setOnClickListener { saveProgressDiagnostics() }
        shareButton.setOnClickListener { shareProgressDiagnostics() }
        deleteButton.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.progress_diagnostics_delete_title)
                .setMessage(R.string.progress_diagnostics_delete_message)
                .setPositiveButton(R.string.progress_diagnostics_delete) { _, _ ->
                    if (progressLayoutDiagnosticStore.clear()) {
                        refresh()
                        Snackbar.make(
                            webViewContainer,
                            R.string.progress_diagnostics_deleted,
                            Snackbar.LENGTH_SHORT
                        ).show()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
        container.addView(status)
        container.addView(saveButton)
        container.addView(shareButton)
        container.addView(deleteButton)
        refresh()
    }

    private fun refreshYouTubeLinkAssociationStatus() {
        val statusView = youtubeLinkAssociationStatusTextView ?: return
        statusView.text = youtubeLinkAssociationStatusText(
            YouTubeLinkAssociation.inspect(this)
        )
    }

    private fun youtubeLinkAssociationStatus(state: YouTubeLinkAssociationState): Int {
        return when {
            !state.inspectionAvailable -> R.string.youtube_links_status_check_settings
            state.allHostsEnabled -> R.string.youtube_links_status_enabled
            state.enabledHostCount > 0 -> R.string.youtube_links_status_partial
            else -> R.string.youtube_links_status_disabled
        }
    }

    private fun youtubeLinkAssociationStatusText(state: YouTubeLinkAssociationState): String {
        return if (youtubeLinkAssociationStatus(state) == R.string.youtube_links_status_partial) {
            getString(
                R.string.youtube_links_status_partial,
                state.enabledHostCount,
                state.supportedHostCount
            )
        } else {
            getString(youtubeLinkAssociationStatus(state))
        }
    }

    private fun settingsCheckBox(
        preferenceKey: String,
        labelResId: Int,
        defaultValue: Boolean
    ): CheckBox {
        return CheckBox(this).apply {
            text = getString(labelResId)
            isChecked = preferences.getBoolean(preferenceKey, defaultValue)
            setOnCheckedChangeListener { _, checked ->
                setHomeFeedPreference(preferenceKey, checked)
            }
        }
    }

    private fun watchDislikesCheckBox(): CheckBox {
        return CheckBox(this).apply {
            text = getString(R.string.watch_page_show_dislikes)
            isChecked = preferences.getBoolean(KEY_SHOW_WATCH_DISLIKES, false)
            setOnCheckedChangeListener { button, checked ->
                if (!checked) {
                    setHomeFeedPreference(KEY_SHOW_WATCH_DISLIKES, false)
                    return@setOnCheckedChangeListener
                }
                val consentVersion = preferences.getInt(KEY_RYD_CONSENT_VERSION, 0)
                if (consentVersion >= RYD_CONSENT_VERSION) {
                    setHomeFeedPreference(KEY_SHOW_WATCH_DISLIKES, true)
                    return@setOnCheckedChangeListener
                }
                showRydConsentDialog(
                    onAccepted = {
                        preferences.edit()
                            .putInt(KEY_RYD_CONSENT_VERSION, RYD_CONSENT_VERSION)
                            .putBoolean(KEY_SHOW_WATCH_DISLIKES, true)
                            .apply()
                        applyHomeFeedSettingsToTabs()
                    },
                    onDeclined = {
                        button.isChecked = false
                    }
                )
            }
        }
    }

    private fun showRydConsentDialog(onAccepted: () -> Unit, onDeclined: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ryd_consent_title)
            .setMessage(R.string.ryd_consent_message)
            .setPositiveButton(R.string.ryd_consent_accept) { _, _ -> onAccepted() }
            .setNegativeButton(android.R.string.cancel) { _, _ -> onDeclined() }
            .setNeutralButton(R.string.ryd_consent_more) { _, _ ->
                onDeclined()
                openExternalUrl(Uri.parse(RYD_PRIVACY_URL))
            }
            .setOnCancelListener { onDeclined() }
            .show()
    }

    private fun updateStatusTextView(): TextView {
        val permissionStatus = if (UpdateInstallHelper.canRequestPackageInstalls(this)) {
            getString(R.string.settings_install_permission_active)
        } else {
            getString(R.string.settings_install_permission_inactive)
        }
        return updateTextView().apply {
            text = permissionStatus
        }
    }

    private fun batteryOptimizationStatusTextView(): TextView {
        val status = if (isIgnoringBatteryOptimizations()) {
            getString(R.string.battery_optimization_status_unrestricted)
        } else {
            getString(R.string.battery_optimization_status_optimized)
        }
        return updateTextView().apply {
            text = status
        }
    }

    private fun batteryOptimizationHintCheckBox(): CheckBox {
        return CheckBox(this).apply {
            text = getString(R.string.battery_optimization_hint_enabled)
            isChecked = !preferences.getBoolean(KEY_BATTERY_OPTIMIZATION_HINT_DISABLED, false)
            setOnCheckedChangeListener { _, checked ->
                preferences.edit()
                    .putBoolean(KEY_BATTERY_OPTIMIZATION_HINT_DISABLED, !checked)
                    .remove(KEY_BATTERY_OPTIMIZATION_HINT_VERSION_CODE)
                    .apply()
            }
        }
    }

    private fun settingsSectionTitle(labelResId: Int): TextView {
        return TextView(this).apply {
            text = getString(labelResId)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(12), 0, dp(4))
        }
    }

    private fun settingsDivider(): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                topMargin = dp(12)
                bottomMargin = dp(4)
            }
            setBackgroundColor(Color.argb(80, 255, 255, 255))
        }
    }

    private fun currentHomeFeedSettings(): EngineHomeFeedSettings {
        return EngineHomeFeedSettings(
            showShorts = preferences.getBoolean(KEY_SHOW_SHORTS, true),
            showCommunityPosts = preferences.getBoolean(KEY_SHOW_COMMUNITY_POSTS, true),
            showWatchHistory = preferences.getBoolean(KEY_SHOW_WATCH_HISTORY, true),
            hideWatchBranding = preferences.getBoolean(KEY_HIDE_WATCH_BRANDING, false),
            showWatchDislikes = preferences.getBoolean(KEY_SHOW_WATCH_DISLIKES, false)
        )
    }

    private fun setHomeFeedPreference(key: String, enabled: Boolean) {
        preferences.edit().putBoolean(key, enabled).apply()
        applyHomeFeedSettingsToTabs()
    }

    private fun applyHomeFeedSettingsToTabs() {
        val settings = currentHomeFeedSettings()
        browserTabs.values.forEach { tab ->
            tab.engineTab.setHomeFeedSettings(settings)
        }
    }

    private fun loadInCurrentTab(url: String) {
        val tab = currentTab()?.let { ensureTabAwake(it.id, "load-current-tab") }
            ?: createAndSelectTab(url)
        val normalizedUrl = normalizeStartUrl(url)
        val targetUrl = normalizedUrl
        tab.engineTab.loadUrl(targetUrl)
    }

    private fun syncTabLayout() {
        val sessions = tabManager.all()
        tabCountBadge.text = sessions.size.coerceAtMost(99).toString()
        tabSelectionUpdateInProgress = true
        tabLayout.removeAllTabs()
        sessions.forEach { session ->
            val title = session.title.ifBlank {
                if (session.url.isBlank() || session.url == DEFAULT_URL) {
                    getString(R.string.default_tab_title)
                } else {
                    Uri.parse(session.url).host ?: getString(R.string.default_tab_title)
                }
            }.let(::normalizeTabTitle)
            tabLayout.addTab(
                tabLayout.newTab()
                    .setText(title.take(MAX_TAB_LABEL_LENGTH))
                    .setTag(session.id),
                false
            )
        }
        val activeId = selectedTabId ?: tabManager.selectedTabId()
        val index = sessions.indexOfFirst { it.id == activeId }
        if (index >= 0) {
            tabLayout.getTabAt(index)?.select()
        }
        tabSelectionUpdateInProgress = false
    }

    private fun currentTab(): AppTab? {
        return selectedTabId?.let { browserTabs[it] }
    }

    private fun navigateBackForTab(tab: AppTab): Boolean {
        val activeTab = ensureTabAwake(tab.id, "history-back") ?: return false
        if (activeTab.navigationHistory.isNavigationPending || activeTab.rawHistoryNavigationPending) {
            return true
        }
        if (CanonicalTabHistory.shouldUseEngineHistory(activeTab.engineLocationUrl)) {
            if (!activeTab.engineTab.canGoBack()) return false
            activeTab.rawHistoryNavigationPending = true
            updateToolbarState()
            activeTab.engineTab.goBack()
            return true
        }
        val target = activeTab.navigationHistory.backTarget(activeTab.url)
        if (target != null) {
            updateToolbarState()
            activeTab.engineTab.loadUrl(target)
            return true
        }
        return false
    }

    private fun navigateForwardForTab(tab: AppTab): Boolean {
        val activeTab = ensureTabAwake(tab.id, "history-forward") ?: return false
        if (activeTab.navigationHistory.isNavigationPending || activeTab.rawHistoryNavigationPending) {
            return true
        }
        if (CanonicalTabHistory.shouldUseEngineHistory(activeTab.engineLocationUrl)) {
            if (!activeTab.engineTab.canGoForward()) return false
            activeTab.rawHistoryNavigationPending = true
            updateToolbarState()
            activeTab.engineTab.goForward()
            return true
        }
        val target = activeTab.navigationHistory.forwardTarget(activeTab.url)
        if (target != null) {
            updateToolbarState()
            activeTab.engineTab.loadUrl(target)
            return true
        }
        return false
    }

    private fun updateToolbarState() {
        val current = currentTab()
        urlTextView.text = current?.url?.takeIf { it.isNotBlank() }?.let(::formatToolbarUrl).orEmpty()
        val navigationPending = current?.let { tab ->
            tab.navigationHistory.isNavigationPending || tab.rawHistoryNavigationPending
        } == true
        privacyShareButton.visibility = if (
            !navigationPending &&
            current?.url?.let(YouTubeNavigationPolicy::privacyShareUrlForUrl) != null
        ) {
            View.VISIBLE
        } else {
            View.GONE
        }
        backButton.isEnabled = !navigationPending && current?.let { tab ->
            tab.navigationHistory.canGoBack(tab.url) ||
                (CanonicalTabHistory.shouldUseEngineHistory(tab.engineLocationUrl) &&
                    tab.engineTab.canGoBack())
        } == true
        forwardButton.isEnabled = !navigationPending && current?.let { tab ->
            tab.navigationHistory.canGoForward(tab.url) ||
                (CanonicalTabHistory.shouldUseEngineHistory(tab.engineLocationUrl) &&
                    tab.engineTab.canGoForward())
        } == true
        backButton.alpha = if (backButton.isEnabled) 1f else 0.38f
        forwardButton.alpha = if (forwardButton.isEnabled) 1f else 0.38f
    }

    private fun closeTabById(tabId: String, showMessage: Boolean = true) {
        val tab = browserTabs.remove(tabId) ?: return
        backgroundAudioCoordinator.onTabClosing(tabId)
        webViewContainer.removeView(tab.engineTab.view)
        tab.engineTab.stopLoading()
        tab.engineTab.destroy()
        tabPreviewStore.delete(tabId)

        val nextTabId = tabManager.close(tabId)
        if (browserTabs.isEmpty()) {
            createAndSelectTab(DEFAULT_URL)
            return
        }
        syncTabLayout()
        if (nextTabId != null) {
            selectTab(nextTabId, persistSelection = false)
        }
        if (showMessage) {
            Snackbar.make(webViewContainer, R.string.tab_closed_message, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun duplicateTabById(tabId: String) {
        val duplicatedSession = tabManager.duplicate(tabId) ?: return
        createBrowserTab(duplicatedSession)
        syncTabLayout()
        selectTab(duplicatedSession.id, persistSelection = false)
    }

    private fun showTabOverview() {
        val dialog = BottomSheetDialog(this)
        val content = layoutInflater.inflate(R.layout.dialog_tab_overview, null)
        val recyclerView = content.findViewById<RecyclerView>(R.id.tabOverviewList)
        val title = content.findViewById<TextView>(R.id.tabOverviewTitle)
        val newTabButton = content.findViewById<ImageButton>(R.id.tabOverviewNewTab)
        val duplicateCurrentButton = content.findViewById<ImageButton>(R.id.tabOverviewDuplicateCurrent)
        val closeOthersButton = content.findViewById<ImageButton>(R.id.tabOverviewCloseOthers)
        val closeButton = content.findViewById<ImageButton>(R.id.tabOverviewClose)

        lateinit var adapter: TabOverviewAdapter
        adapter = TabOverviewAdapter(
            onTabClick = { tabId ->
                selectTab(tabId, capturePreviousPreview = false)
                dialog.dismiss()
            },
            onTabClose = { tabId ->
                closeTabById(tabId)
                refreshTabOverview(adapter, title)
            }
        )
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter
        activeTabOverviewAdapter = adapter
        attachTabOverviewDrag(recyclerView, adapter)

        closeButton.setOnClickListener { dialog.dismiss() }
        newTabButton.setOnClickListener {
            createAndSelectTab(DEFAULT_URL)
            refreshTabOverview(adapter, title)
        }
        duplicateCurrentButton.setOnClickListener {
            currentTab()?.id?.let(::duplicateTabById)
            refreshTabOverview(adapter, title)
        }
        closeOthersButton.setOnClickListener {
            val keepId = selectedTabId ?: return@setOnClickListener
            tabManager.all()
                .map { it.id }
                .filter { it != keepId }
                .forEach { closeTabById(it, showMessage = false) }
            refreshTabOverview(adapter, title)
        }

        dialog.setContentView(content)
        refreshTabOverview(adapter, title)
        currentTab()?.let(::captureAndStoreTabPreview)
        dialog.setOnDismissListener {
            if (activeTabOverviewAdapter === adapter) {
                activeTabOverviewAdapter = null
            }
        }
        dialog.show()
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.setBackgroundColor(Color.TRANSPARENT)
    }

    private fun attachTabOverviewDrag(
        recyclerView: RecyclerView,
        adapter: TabOverviewAdapter
    ) {
        var orderChanged = false
        val touchHelper = ItemTouchHelper(
            object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
                override fun isLongPressDragEnabled(): Boolean = true

                override fun isItemViewSwipeEnabled(): Boolean = false

                override fun onMove(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                    target: RecyclerView.ViewHolder
                ): Boolean {
                    val from = viewHolder.bindingAdapterPosition
                    val to = target.bindingAdapterPosition
                    if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) {
                        return false
                    }
                    val moved = adapter.moveItem(from, to) && tabManager.move(from, to)
                    orderChanged = orderChanged || moved
                    return moved
                }

                override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

                override fun clearView(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder
                ) {
                    super.clearView(recyclerView, viewHolder)
                    if (!orderChanged) return
                    orderChanged = false
                    syncTabLayout()
                }
            }
        )
        touchHelper.attachToRecyclerView(recyclerView)
    }

    private fun refreshTabOverview(adapter: TabOverviewAdapter, titleView: TextView) {
        val sessions = tabManager.all()
        titleView.text = getString(R.string.tab_switcher_title, sessions.size)
        val items = sessions.map { session ->
            val tab = browserTabs[session.id]
            val displayTitle = session.title.ifBlank {
                session.url.takeIf { it.isNotBlank() }?.let(::formatToolbarUrl)
                    ?: getString(R.string.default_tab_title)
            }.let(::normalizeTabTitle)
            val previewBitmap = tabPreviewStore.load(session.id)
                ?: tab?.takeIf {
                    !it.loadingOverlayVisible &&
                        it.engineTab.view !is GeckoView &&
                        it.engineTab.view.visibility == View.VISIBLE
                }
                    ?.let(::captureTabPreviewFallback)
            TabOverviewItem(
                id = session.id,
                title = displayTitle,
                preview = previewBitmap,
                isActive = session.id == selectedTabId
            )
        }
        adapter.submitList(items)
    }

    private fun captureAndStoreTabPreview(
        tab: AppTab,
        onPreview: ((Bitmap) -> Unit)? = null
    ): Boolean {
        return runCatching {
            val contentView = tab.engineTab.view
            if (tab.loadingOverlayVisible) {
                tab.previewCapturePending = true
                return@runCatching false
            }
            if (contentView.width <= 0 || contentView.height <= 0) return@runCatching false
            if (contentView is GeckoView) {
                if (contentView.visibility != View.VISIBLE || contentView.parent != webViewContainer) {
                    return@runCatching false
                }
                val captureGeneration = tab.pageLoadGeneration
                contentView.capturePixels().accept(
                    { captured ->
                        if (captured == null) return@accept
                        val preview = createTabPreviewBitmap(captured)
                        if (isEffectivelyBlankPreview(preview)) return@accept
                        if (browserTabs[tab.id] !== tab ||
                            tab.pageLoadGeneration != captureGeneration
                        ) return@accept
                        tab.pagePreviewCapturedGeneration = captureGeneration
                        tabPreviewStore.save(tab.id, preview)
                        publishTabPreview(tab.id, preview, onPreview)
                    },
                    { error ->
                        Log.w("TUBENEXT_STATE", "tab preview capture failed tab=${tab.id}", error)
                    }
                )
                return@runCatching true
            }
            val preview = captureTabPreviewFallback(tab) ?: return@runCatching false
            publishTabPreview(tab.id, preview, onPreview)
            true
        }.onFailure { error ->
            Log.w("TUBENEXT_STATE", "tab preview capture skipped tab=${tab.id}", error)
        }.getOrDefault(false)
    }

    private fun publishTabPreview(
        tabId: String,
        bitmap: Bitmap,
        onPreview: ((Bitmap) -> Unit)?
    ) {
        runOnUiThread {
            activeTabOverviewAdapter?.updatePreview(tabId, bitmap)
            onPreview?.invoke(bitmap)
        }
    }

    private fun onPageReadyForPreview(tabId: String) {
        webViewContainer.post {
            val tab = browserTabs[tabId] ?: return@post
            tab.previewCapturePending = true
            capturePendingPreviewIfVisible(tab)
        }
    }

    private fun onMediaArtworkChanged(tabId: String, sourceUrl: String, artwork: Bitmap) {
        webViewContainer.post {
            val tab = browserTabs[tabId] ?: return@post
            if (!YouTubeNavigationPolicy.urlsReferToSameVideo(sourceUrl, tab.url) &&
                !YouTubeNavigationPolicy.urlsReferToSameVideo(sourceUrl, tab.engineLocationUrl)
            ) return@post
            if (tab.pagePreviewCapturedGeneration == tab.pageLoadGeneration) return@post

            val preview = createTabPreviewBitmap(artwork)
            if (isEffectivelyBlankPreview(preview)) return@post
            tabPreviewStore.save(tab.id, preview)
            publishTabPreview(tab.id, preview, null)
            if (selectedTabId == tab.id && ::backgroundAudioCoordinator.isInitialized) {
                backgroundAudioCoordinator.setArtwork(preview)
            }
        }
    }

    private fun requestWatchArtworkPreview(tabId: String, sourceUrl: String) {
        // A transient about:/account URL is not the tab's page. Without this guard the
        // about:blank that a not yet loaded background tab reports would discard the thumbnail
        // just requested for its watch link.
        if (!YouTubeNavigationPolicy.isUserVisibleUrl(sourceUrl)) return
        val tab = browserTabs[tabId] ?: return
        val videoId = YouTubeNavigationPolicy.videoIdForUrl(sourceUrl)
        if (videoId == null) {
            tab.previewArtworkVideoId = ""
            return
        }
        if (tab.previewArtworkVideoId == videoId) return
        tab.previewArtworkVideoId = videoId

        val artworkTask = Runnable {
            val artwork = tabPreviewArtworkLoader.load(videoId) ?: return@Runnable
            webViewContainer.post {
                val currentTab = browserTabs[tabId] ?: return@post
                if (currentTab.previewArtworkVideoId != videoId) return@post
                val currentVideoId = YouTubeNavigationPolicy.videoIdForUrl(currentTab.url)
                    ?: YouTubeNavigationPolicy.videoIdForUrl(currentTab.engineLocationUrl)
                if (currentVideoId != videoId) return@post
                if (currentTab.pagePreviewCapturedGeneration == currentTab.pageLoadGeneration) {
                    return@post
                }

                val preview = createTabPreviewBitmap(artwork)
                if (isEffectivelyBlankPreview(preview)) return@post
                tabPreviewStore.save(currentTab.id, preview)
                publishTabPreview(currentTab.id, preview, null)
            }
        }
        runCatching {
            tabPreviewArtworkExecutor.execute(artworkTask)
        }.onFailure { error ->
            Log.w("TUBENEXT_STATE", "watch artwork request skipped tab=$tabId", error)
        }
    }

    private fun capturePendingPreviewIfVisible(tab: AppTab) {
        if (!tab.previewCapturePending || selectedTabId != tab.id) return
        if (captureAndStoreTabPreview(tab)) {
            tab.previewCapturePending = false
        }
    }

    private fun schedulePendingPreviewCapture(tab: AppTab) {
        if (!tab.previewCapturePending) return
        tab.engineTab.view.postDelayed({
            capturePendingPreviewIfVisible(tab)
        }, TAB_PREVIEW_REATTACH_DELAY_MS)
    }

    private fun prepareBackgroundAudioArtwork() {
        val tab = currentTab() ?: return
        tabPreviewStore.load(tab.id)?.let { savedPreview ->
            backgroundAudioCoordinator.setArtwork(savedPreview)
        }
        captureAndStoreTabPreview(tab) { bitmap ->
            backgroundAudioCoordinator.setArtwork(bitmap)
        }
    }

    private fun captureTabPreviewFallback(tab: AppTab): Bitmap? {
        return runCatching {
            val contentView = tab.engineTab.view
            val width = contentView.width.takeIf { it > 0 } ?: return null
            val height = contentView.height.takeIf { it > 0 } ?: return null
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            contentView.draw(canvas)
            val preview = createTabPreviewBitmap(bitmap)
            if (isEffectivelyBlankPreview(preview)) return null
            tabPreviewStore.save(tab.id, preview)
            preview
        }.onFailure { error ->
            Log.w("TUBENEXT_STATE", "fallback preview capture failed tab=${tab.id}", error)
        }.getOrNull()
    }

    private fun createTabPreviewBitmap(source: Bitmap): Bitmap {
        val previewWidth = 192
        val previewHeight = 120
        val bitmap = Bitmap.createBitmap(previewWidth, previewHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val targetRatio = previewWidth / previewHeight.toFloat()
        val sourceRatio = source.width / source.height.toFloat()
        val cropWidth: Int
        val cropHeight: Int
        val cropX: Int
        val cropY: Int
        val preferredTopOffset = (source.height * TAB_PREVIEW_TOP_OFFSET_RATIO).toInt()

        if (sourceRatio > targetRatio) {
            cropHeight = source.height
            cropWidth = (cropHeight * targetRatio).toInt().coerceAtMost(source.width)
            cropX = ((source.width - cropWidth) / 2).coerceAtLeast(0)
            cropY = preferredTopOffset.coerceIn(0, (source.height - cropHeight).coerceAtLeast(0))
        } else {
            cropWidth = source.width
            cropHeight = (cropWidth / targetRatio).toInt().coerceAtMost(source.height)
            cropX = 0
            cropY = preferredTopOffset.coerceIn(0, (source.height - cropHeight).coerceAtLeast(0))
        }

        val sourceRect = android.graphics.Rect(cropX, cropY, cropX + cropWidth, cropY + cropHeight)
        val targetRect = android.graphics.Rect(0, 0, previewWidth, previewHeight)
        canvas.drawBitmap(source, sourceRect, targetRect, null)
        return bitmap
    }

    private fun isEffectivelyBlankPreview(bitmap: Bitmap): Boolean {
        val stepX = (bitmap.width / 16).coerceAtLeast(1)
        val stepY = (bitmap.height / 10).coerceAtLeast(1)
        var samples = 0
        var darkSamples = 0
        var lightSamples = 0
        var transparentSamples = 0
        var minLuminance = 255
        var maxLuminance = 0

        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val alpha = Color.alpha(pixel)
                val luminance = (
                    Color.red(pixel) * 0.299f +
                        Color.green(pixel) * 0.587f +
                        Color.blue(pixel) * 0.114f
                    ).toInt()
                samples += 1
                if (alpha < 8) transparentSamples += 1
                if (alpha >= 8) {
                    if (luminance <= 6) darkSamples += 1
                    if (luminance >= 248) lightSamples += 1
                    minLuminance = minOf(minLuminance, luminance)
                    maxLuminance = maxOf(maxLuminance, luminance)
                }
                x += stepX
            }
            y += stepY
        }

        if (samples == 0) return true
        val darkOrTransparentSamples = darkSamples + transparentSamples
        val lightOrTransparentSamples = lightSamples + transparentSamples
        val nearlySingleTone = transparentSamples == 0 && maxLuminance - minLuminance <= 4
        return darkOrTransparentSamples >= samples * 98 / 100 ||
            lightOrTransparentSamples >= samples * 98 / 100 ||
            nearlySingleTone
    }

    private fun formatToolbarUrl(url: String): String {
        val uri = Uri.parse(url)
        val host = uri.host.orEmpty().removePrefix("www.")
        val path = uri.encodedPath.orEmpty().ifBlank { "/" }
        return buildString {
            append(host)
            append(path)
            if (!uri.encodedQuery.isNullOrBlank()) {
                append("?")
                append(uri.encodedQuery)
            }
        }
    }

    private fun promptForUrlEdit() {
        val currentUrl = currentTab()?.url.orEmpty()
        val input = EditText(this).apply {
            hint = getString(R.string.url_edit_hint)
            setText(currentUrl)
            setSelection(text.length)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.url_edit_title)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.action_open) { _, _ ->
                val enteredUrl = input.text?.toString().orEmpty().trim()
                if (enteredUrl.isNotBlank()) {
                    loadInCurrentTab(enteredUrl)
                }
            }
            .show()
    }

    private fun configureLongPressMenu(tab: AppTab) {
        // Link long-press is handled inside the Gecko WebExtension because GeckoView
        // does not expose WebView-like hit test metadata.
        tab.engineTab.view.setOnLongClickListener { false }
    }

    private fun showLinkMenu(tabId: String, url: String) {
        if (selectedTabId != tabId || !LinkInteractionPolicy.isYouTubeHttpUrl(url)) return
        if (linkMenuDialog?.isShowing == true) return

        val actions = LinkMenuAction.entries
        val labels = arrayOf(
            getString(R.string.link_open_current),
            getString(R.string.link_open_new),
            getString(R.string.link_open_external),
            getString(R.string.link_copy),
            getString(R.string.link_share)
        )
        linkMenuDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.link_open_title)
            .setItems(labels) { _, index ->
                actions.getOrNull(index)?.let { action ->
                    dispatchLinkMenuAction(tabId, url, action)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .also { dialog ->
                dialog.setOnDismissListener {
                    if (linkMenuDialog === dialog) {
                        linkMenuDialog = null
                    }
                }
                dialog.show()
            }
    }

    private fun dispatchLinkMenuAction(tabId: String, url: String, action: LinkMenuAction) {
        LinkInteractionPolicy.dispatch(
            action = action,
            url = url,
            callbacks = LinkMenuActionCallbacks(
                openCurrent = { target ->
                    if (selectedTabId == tabId) loadInCurrentTab(target)
                },
                openNew = ::openLinkInNewTab,
                openExternal = ::openYouTubeLinkExternally,
                copy = ::copyToClipboard,
                share = ::shareLink
            )
        )
    }

    private fun enterLandscapeVideoModeIfNeeded() {
        val tab = currentTab() ?: return
        if (!isCurrentTabWatchPage()) return
        if (tab.engineTab.isInCustomView()) return
        enableLandscapeVideoMode()
    }

    private fun enableLandscapeVideoMode() {
        val tab = currentTab() ?: return
        if (supportsLegacyWatchTweaks()) {
            tab.engineTab.evaluateJavascript(
                """
            (function() {
              const player = document.querySelector('video');
              if (!player) return false;
              const styleId = 'yt_next_landscape_mode';
              const scriptId = 'yt_next_landscape_script';
              let style = document.getElementById(styleId);
              if (!style) {
                style = document.createElement('style');
                style.id = styleId;
                style.textContent = `
                  html, body {
                    margin: 0 !important;
                    padding: 0 !important;
                    width: 100vw !important;
                    height: 100vh !important;
                    overflow: hidden !important;
                    background: #000 !important;
                  }
                  ytd-app, ytd-page-manager, ytd-watch-flexy, #content, #primary {
                    width: 100vw !important;
                    max-width: none !important;
                  }
                  ytd-watch-flexy #below,
                  ytd-watch-flexy #secondary,
                  ytd-watch-flexy #comments,
                  ytd-watch-flexy #related,
                  ytd-watch-flexy #meta,
                  ytd-watch-flexy #chat,
                  ytd-watch-flexy #panels,
                  #masthead-container,
                  ytd-mini-guide-renderer,
                  tp-yt-app-drawer,
                  ytd-popup-container {
                    display: none !important;
                  }
                  #player-full-bleed-container,
                  #player-container-outer,
                  #player-container-inner,
                  #player {
                    position: fixed !important;
                    inset: 0 !important;
                    width: 100vw !important;
                    height: 100vh !important;
                    max-width: none !important;
                    max-height: none !important;
                    background: #000 !important;
                    z-index: 2147483646 !important;
                  }
                  .ytp-fullscreen-button {
                    opacity: 0.35 !important;
                  }
                  .ytp-settings-menu,
                  .ytp-panel-menu,
                  .ytp-popup {
                    max-height: 70vh !important;
                    overflow-y: auto !important;
                    -webkit-overflow-scrolling: touch !important;
                    touch-action: pan-y !important;
                  }
                `;
                document.documentElement.appendChild(style);
              }

              if (!document.getElementById(scriptId)) {
                const script = document.createElement('script');
                script.id = scriptId;
                script.type = 'text/javascript';
                script.text = `
                  (function() {
                    const isFullscreenControl = (target) => {
                      if (!target || !target.closest) return false;
                      if (target.closest('.ytp-fullscreen-button')) return true;
                      const button = target.closest('button');
                      if (!button) return false;
                      const candidates = [
                        button.getAttribute('aria-label') || '',
                        button.getAttribute('title') || '',
                        button.getAttribute('aria-keyshortcuts') || '',
                        button.className || ''
                      ].join(' ').toLowerCase();
                      return candidates.includes('fullscreen') ||
                        candidates.includes('full screen') ||
                        candidates.includes('vollbild') ||
                        candidates.includes('bildschirm');
                    };
                    const blockNativeFs = (event) => {
                      const target = event && event.target;
                      const isDoubleClick = event && event.type === 'dblclick';
                      const isShortcut = event && event.type === 'keydown' &&
                        ((event.key || '').toLowerCase() === 'f');
                      if (isFullscreenControl(target) || isDoubleClick || isShortcut) {
                        event.preventDefault();
                        event.stopPropagation();
                        event.stopImmediatePropagation();
                        return false;
                      }
                      return true;
                    };
                    const onFsChange = () => {
                      if (document.fullscreenElement && document.exitFullscreen) {
                        document.exitFullscreen().catch(() => {});
                      }
                    };
                    document.addEventListener('click', blockNativeFs, true);
                    document.addEventListener('dblclick', blockNativeFs, true);
                    document.addEventListener('keydown', blockNativeFs, true);
                    document.addEventListener('fullscreenchange', onFsChange, true);
                    window.__ytNextR2fHandlers = { blockNativeFs, onFsChange };
                  })();
                `;
                document.documentElement.appendChild(script);
              }
              window.scrollTo(0, 0);
              return true;
            })();
            """.trimIndent(),
                null
            )
        }
        landscapeVideoModeActive = true
        enableSystemImmersiveMode()
        tab.engineTab.setVideoTransform(1f, 0f, 0f)
        attachLandscapePinchToEngineView(tab.engineTab)
        updateBrowserChromeVisibility()
    }

    private fun disableLandscapeVideoMode() {
        val wasActive = landscapeVideoModeActive
        val tab = currentTab()
        landscapeVideoModeActive = false
        landscapeVideoScale = 1f
        landscapeVideoTranslationX = 0f
        landscapeVideoTranslationY = 0f
        browserTabs.values.forEach { browserTab ->
            browserTab.engineTab.view.setOnTouchListener(null)
            browserTab.engineTab.view.scaleX = 1f
            browserTab.engineTab.view.scaleY = 1f
            browserTab.engineTab.view.translationX = 0f
            browserTab.engineTab.view.translationY = 0f
            browserTab.engineTab.setVideoTransform(1f, 0f, 0f)
        }
        if (supportsLegacyWatchTweaks()) {
            tab?.engineTab?.evaluateJavascript(
                """
                (function() {
                  const styleNode = document.getElementById('yt_next_landscape_mode');
                  if (styleNode) styleNode.remove();
                  const scriptNode = document.getElementById('yt_next_landscape_script');
                  if (scriptNode) scriptNode.remove();
                  if (window.__ytNextR2fHandlers) {
                    document.removeEventListener('click', window.__ytNextR2fHandlers.blockNativeFs, true);
                    document.removeEventListener('dblclick', window.__ytNextR2fHandlers.blockNativeFs, true);
                    document.removeEventListener('keydown', window.__ytNextR2fHandlers.blockNativeFs, true);
                    document.removeEventListener('fullscreenchange', window.__ytNextR2fHandlers.onFsChange, true);
                    window.__ytNextR2fHandlers = null;
                  }
                  document.documentElement.style.removeProperty('overflow');
                  document.body.style.removeProperty('overflow');
                  return true;
                })();
                """.trimIndent(),
                null
            )
        }
        if (wasActive) {
            disableSystemImmersiveMode()
        }
        updateBrowserChromeVisibility()
    }

    private fun updateBrowserChromeVisibility() {
        val tab = currentTab()
        val isCustomFullscreen = tab?.engineTab?.isInCustomView() == true
        val isLandscapeWatch = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            isCurrentTabWatchPage()
        val hideChrome = isCustomFullscreen || landscapeVideoModeActive || isLandscapeWatch
        toolbar.visibility = if (hideChrome) View.GONE else View.VISIBLE
        tabLayout.visibility = View.GONE
    }

    private fun isCurrentTabWatchPage(): Boolean {
        val tab = currentTab() ?: return false
        val url = tab.url
        return isWatchYouTubeUrl(url)
    }

    private fun isWatchYouTubeUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        if (!host.contains("youtube.com") && host != "youtu.be") return false
        return host == "youtu.be" || uri.path.orEmpty().startsWith("/watch")
    }

    private fun scheduleWatchViewportStabilization(tabId: String, finishedUrl: String) {
        val tab = browserTabs[tabId] ?: return
        tab.watchStabilizationGeneration += 1
        val generation = tab.watchStabilizationGeneration
        val pageLoadGeneration = tab.pageLoadGeneration
        if (!isWatchYouTubeUrl(finishedUrl)) {
            completeTabLoading(tabId, pageLoadGeneration)
            return
        }

        tab.engineTab.view.postDelayed({
            val currentTab = browserTabs[tabId] ?: return@postDelayed
            if (currentTab.watchStabilizationGeneration != generation) return@postDelayed
            val currentUrl = currentTab.url
            if (!isWatchYouTubeUrl(currentUrl)) return@postDelayed
            stabilizeYouTubeViewport(tabId, currentUrl)
            completeTabLoading(tabId, pageLoadGeneration)
        }, WATCH_VIEWPORT_STABILIZE_DELAY_MS)
    }

    private fun onTabMainNavigationStarted(tabId: String) {
        val tab = browserTabs[tabId] ?: return
        tab.pageLoadGeneration += 1
        tab.loadingOverlayVisible = true
        tab.loadingProgress = 8
        if (selectedTabId == tabId) {
            showLoadingOverlay(tab.loadingProgress)
        }
    }

    private fun onTabProgress(tabId: String, progress: Int) {
        val tab = browserTabs[tabId] ?: return
        if (progress in 1..99) {
            tab.loadingOverlayVisible = true
            tab.loadingProgress = progress.coerceAtLeast(8)
            if (selectedTabId == tabId) {
                showLoadingOverlay(tab.loadingProgress)
            }
            return
        }
        if (progress >= 100) {
            tab.loadingProgress = 100
            if (selectedTabId == tabId && tab.loadingOverlayVisible) {
                showLoadingOverlay(tab.loadingProgress)
            }
            if (!supportsLegacyWatchTweaks() || !isWatchYouTubeUrl(tab.url)) {
                completeTabLoading(tabId, tab.pageLoadGeneration)
            }
        }
    }

    private fun normalizeTabTitle(rawTitle: String): String {
        val cleaned = rawTitle.replace(LEADING_COUNT_PREFIX_REGEX, "").trim()
        return if (cleaned.isBlank()) rawTitle.trim() else cleaned
    }

    private fun completeTabLoading(tabId: String, generation: Long?) {
        val tab = browserTabs[tabId] ?: return
        val targetGeneration = generation ?: tab.pageLoadGeneration
        if (tab.pageLoadGeneration != targetGeneration) return
        tab.loadingOverlayVisible = false
        if (selectedTabId == tabId) {
            loadingOverlay.postDelayed({
                val currentTab = browserTabs[tabId] ?: return@postDelayed
                if (currentTab.pageLoadGeneration != targetGeneration) return@postDelayed
                if (currentTab.loadingOverlayVisible) return@postDelayed
                hideLoadingOverlay()
                captureAndStoreTabPreview(currentTab) { bitmap ->
                    if (selectedTabId == currentTab.id && ::backgroundAudioCoordinator.isInitialized) {
                        backgroundAudioCoordinator.setArtwork(bitmap)
                    }
                }
            }, OVERLAY_HIDE_DELAY_MS)
        }
    }

    private fun refreshLoadingOverlayForSelectedTab() {
        val tab = currentTab()
        if (tab?.loadingOverlayVisible == true) {
            showLoadingOverlay(tab.loadingProgress.coerceAtLeast(8))
        } else {
            hideLoadingOverlay()
        }
    }

    private fun showLoadingOverlay(progress: Int) {
        if (currentTab()?.engineTab?.isInCustomView() == true) return
        loadingOverlay.bringToFront()
        loadingOverlay.visibility = View.VISIBLE
        loadingProgress.progress = progress.coerceIn(8, 100)
        loadingLabel.text = getString(R.string.loading_page)
    }

    private fun hideLoadingOverlay() {
        loadingOverlay.visibility = View.GONE
    }

    private fun stabilizeYouTubeViewport(tabId: String, url: String) {
        if (!supportsLegacyWatchTweaks()) return
        val tab = browserTabs[tabId] ?: return
        val parsed = Uri.parse(url)
        val host = parsed.host?.lowercase().orEmpty()
        if (!host.contains("youtube.com")) return
        val isWatch = parsed.path?.startsWith("/watch") == true
        if (!isWatch) return
        val shouldNormalizeWatchPlayer = isWatch &&
            !landscapeVideoModeActive &&
            resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        tab.engineTab.evaluateJavascript(
            """
            (function() {
              if (document.documentElement) {
                document.documentElement.style.zoom = '1';
                document.documentElement.style.width = '100%';
              }
              if (document.body) {
                document.body.style.zoom = '1';
                document.body.style.width = '100%';
              }
              const isWatch = ${if (isWatch) "true" else "false"};
              const normalizeWatchPlayer = ${if (shouldNormalizeWatchPlayer) "true" else "false"};
                if (isWatch) {
                if (document.documentElement) {
                  document.documentElement.style.overflowX = 'hidden';
                }
                if (document.body) {
                  document.body.style.overflowX = 'hidden';
                  document.body.style.maxWidth = '100vw';
                }
                const app = document.querySelector('ytd-app');
                if (app) {
                  app.style.maxWidth = '100vw';
                  app.style.minWidth = '0';
                  app.style.overflowX = 'hidden';
                }
                const primary = document.querySelector('#primary');
                if (primary) {
                  primary.style.maxWidth = '100vw';
                  primary.style.minWidth = '0';
                }
                const player = document.querySelector('#player');
                if (player) {
                  player.style.maxWidth = '100vw';
                  player.style.marginLeft = 'auto';
                  player.style.marginRight = 'auto';
                }
                const flexy = document.querySelector('ytd-watch-flexy');
                if (flexy) {
                  flexy.style.maxWidth = '100vw';
                }
                if (normalizeWatchPlayer) {
                  const moviePlayer = document.querySelector('#movie_player');
                  if (moviePlayer) {
                    moviePlayer.style.setProperty('transform', 'none', 'important');
                    moviePlayer.style.setProperty('left', '0px', 'important');
                    moviePlayer.style.setProperty('right', 'auto', 'important');
                    moviePlayer.style.setProperty('margin-left', '0px', 'important');
                    moviePlayer.style.setProperty('margin-right', '0px', 'important');
                    moviePlayer.style.setProperty('width', '100vw', 'important');
                    moviePlayer.style.setProperty('max-width', '100vw', 'important');
                  }
                  const html5Player = document.querySelector('.html5-video-player');
                  if (html5Player) {
                    html5Player.style.setProperty('transform', 'none', 'important');
                    html5Player.style.setProperty('left', '0px', 'important');
                    html5Player.style.setProperty('right', 'auto', 'important');
                    html5Player.style.setProperty('margin-left', '0px', 'important');
                    html5Player.style.setProperty('margin-right', '0px', 'important');
                    html5Player.style.setProperty('width', '100vw', 'important');
                    html5Player.style.setProperty('max-width', '100vw', 'important');
                  }
                  const html5Container = document.querySelector('.html5-video-container');
                  if (html5Container) {
                    html5Container.style.setProperty('transform', 'none', 'important');
                    html5Container.style.setProperty('left', '0px', 'important');
                    html5Container.style.setProperty('right', 'auto', 'important');
                    html5Container.style.setProperty('margin-left', '0px', 'important');
                    html5Container.style.setProperty('margin-right', '0px', 'important');
                    html5Container.style.setProperty('width', '100vw', 'important');
                    html5Container.style.setProperty('max-width', '100vw', 'important');
                  }
                  const video = document.querySelector('video');
                  if (video) {
                    video.style.setProperty('transform', 'none', 'important');
                    video.style.setProperty('left', '0px', 'important');
                    video.style.setProperty('right', 'auto', 'important');
                    video.style.setProperty('margin-left', '0px', 'important');
                    video.style.setProperty('margin-right', '0px', 'important');
                    video.style.setProperty('width', '100vw', 'important');
                    video.style.setProperty('max-width', '100vw', 'important');
                    video.style.setProperty('object-fit', 'contain', 'important');
                  }
                }
              }
              window.scrollTo(0, 0);
              return true;
            })();
            """.trimIndent(),
            null
        )
        if (shouldNormalizeWatchPlayer) {
            tab.engineTab.view.postDelayed({
                tab.engineTab.evaluateJavascript(
                    """
                    (function() {
                      const enforce = function() {
                        const moviePlayer = document.querySelector('#movie_player');
                        const html5Player = document.querySelector('.html5-video-player');
                        const html5Container = document.querySelector('.html5-video-container');
                        const video = document.querySelector('video');
                        if (!moviePlayer) return false;
                        const force = function(node) {
                          if (!node) return;
                          node.style.setProperty('transform', 'none', 'important');
                          node.style.setProperty('left', '0px', 'important');
                          node.style.setProperty('right', 'auto', 'important');
                          node.style.setProperty('margin-left', '0px', 'important');
                          node.style.setProperty('margin-right', '0px', 'important');
                          node.style.setProperty('width', '100vw', 'important');
                          node.style.setProperty('max-width', '100vw', 'important');
                        };
                        force(moviePlayer);
                        force(html5Player);
                        force(html5Container);
                        if (video) {
                          force(video);
                          video.style.setProperty('object-fit', 'contain', 'important');
                        }
                        return true;
                      };
                      enforce();
                      window.requestAnimationFrame(function() {
                        enforce();
                        window.requestAnimationFrame(enforce);
                      });
                      window.setTimeout(enforce, 200);
                      window.setTimeout(enforce, 800);
                      return true;
                    })();
                    """.trimIndent(),
                    null
                )
            }, 120L)
        }
        if (isWatch && !landscapeVideoModeActive) {
            tab.engineTab.view.post {
                tab.engineTab.view.translationX = 0f
                tab.engineTab.view.translationY = 0f
                tab.engineTab.view.scaleX = 1f
                tab.engineTab.view.scaleY = 1f
            }
        }
        if (shouldNormalizeWatchPlayer) {
            tab.engineTab.view.postDelayed({
                tab.engineTab.evaluateJavascript(
                    """
                    (function() {
                      const moviePlayer = document.querySelector('#movie_player');
                      if (!moviePlayer) return 'no-player';
                      const rect = moviePlayer.getBoundingClientRect();
                      return JSON.stringify({ x: rect.x, y: rect.y, width: rect.width, height: rect.height });
                    })();
                    """.trimIndent()
                ) { rectJson ->
                    if (BuildConfig.DEBUG) {
                        Log.i("TUBENEXT_WATCH_FIX", "post-fix moviePlayerRect=$rectJson")
                    }
                }
            }, 950L)
        }
        if (shouldNormalizeWatchPlayer) {
            tab.engineTab.view.postDelayed({
                tab.engineTab.evaluateJavascript(
                    """
                    (function() {
                      const moviePlayer = document.querySelector('#movie_player');
                      const video = document.querySelector('video');
                      if (!moviePlayer) return false;
                      const rect = moviePlayer.getBoundingClientRect();
                      if (!rect || Math.abs(rect.x) < 1) return false;
                      const offset = -rect.x;
                      moviePlayer.style.setProperty('transform', 'translateX(' + offset + 'px)', 'important');
                      if (video) {
                        video.style.setProperty('transform', 'translateX(' + offset + 'px)', 'important');
                      }
                      return true;
                    })();
                    """.trimIndent(),
                    null
                )
            }, 1100L)
        }
    }

    private fun shouldUseDesktopMode(url: String): Boolean {
        return YouTubeNavigationPolicy.shouldUseDesktopMode(url)
    }

    private fun normalizeStartUrl(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return DEFAULT_URL
        val uri = Uri.parse(rawUrl)
        return if (uri.scheme.isNullOrBlank()) {
            "https://$rawUrl"
        } else {
            rawUrl
        }
    }

    private fun attachLandscapePinchToEngineView(engineTab: EngineTab) {
        val contentView = engineTab.view
        var downX = 0f
        var downY = 0f
        var startTranslationX = 0f
        var startTranslationY = 0f
        var isPanning = false
        var gestureCaptured = false
        var cancelSent = false
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()

        val detector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(scaleDetector: ScaleGestureDetector): Boolean {
                    landscapeVideoScale = (landscapeVideoScale * scaleDetector.scaleFactor)
                        .coerceIn(1f, 3f)
                    val maxX = ((landscapeVideoScale - 1f) * contentView.width) / 2f
                    val maxY = ((landscapeVideoScale - 1f) * contentView.height) / 2f
                    landscapeVideoTranslationX = landscapeVideoTranslationX.coerceIn(-maxX, maxX)
                    landscapeVideoTranslationY = landscapeVideoTranslationY.coerceIn(-maxY, maxY)
                    publishLandscapeVideoTransform(engineTab, contentView)
                    return true
                }
            }
        )
        contentView.setOnTouchListener { _, event ->
            if (!landscapeVideoModeActive) return@setOnTouchListener false
            detector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startTranslationX = landscapeVideoTranslationX
                    startTranslationY = landscapeVideoTranslationY
                    isPanning = false
                    gestureCaptured = false
                    cancelSent = false
                    false
                }

                MotionEvent.ACTION_MOVE -> {
                    if (event.pointerCount > 1 || detector.isInProgress) {
                        if (!cancelSent) {
                            MotionEvent.obtain(event).also { cancelEvent ->
                                cancelEvent.action = MotionEvent.ACTION_CANCEL
                                contentView.onTouchEvent(cancelEvent)
                                cancelEvent.recycle()
                            }
                            cancelSent = true
                        }
                        gestureCaptured = true
                        return@setOnTouchListener true
                    }
                    if (landscapeVideoScale <= 1.01f) {
                        return@setOnTouchListener false
                    }
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!isPanning) {
                        if (kotlin.math.abs(dx) < touchSlop && kotlin.math.abs(dy) < touchSlop) {
                            return@setOnTouchListener false
                        }
                        isPanning = true
                    }
                    if (!cancelSent) {
                        MotionEvent.obtain(event).also { cancelEvent ->
                            cancelEvent.action = MotionEvent.ACTION_CANCEL
                            contentView.onTouchEvent(cancelEvent)
                            cancelEvent.recycle()
                        }
                        cancelSent = true
                    }
                    gestureCaptured = true
                    val maxX = ((landscapeVideoScale - 1f) * contentView.width) / 2f
                    val maxY = ((landscapeVideoScale - 1f) * contentView.height) / 2f
                    landscapeVideoTranslationX = (startTranslationX + dx).coerceIn(-maxX, maxX)
                    landscapeVideoTranslationY = (startTranslationY + dy).coerceIn(-maxY, maxY)
                    publishLandscapeVideoTransform(engineTab, contentView)
                    true
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (!cancelSent) {
                        MotionEvent.obtain(event).also { cancelEvent ->
                            cancelEvent.action = MotionEvent.ACTION_CANCEL
                            contentView.onTouchEvent(cancelEvent)
                            cancelEvent.recycle()
                        }
                        cancelSent = true
                    }
                    gestureCaptured = true
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (landscapeVideoScale < 1.02f) {
                        landscapeVideoScale = 1f
                        landscapeVideoTranslationX = 0f
                        landscapeVideoTranslationY = 0f
                    }
                    publishLandscapeVideoTransform(engineTab, contentView)
                    val consumed = isPanning || gestureCaptured
                    isPanning = false
                    gestureCaptured = false
                    cancelSent = false
                    consumed
                }

                else -> gestureCaptured || event.pointerCount > 1
            }
        }
    }

    private fun publishLandscapeVideoTransform(engineTab: EngineTab, contentView: View) {
        val width = contentView.width.takeIf { it > 0 } ?: 1
        val height = contentView.height.takeIf { it > 0 } ?: 1
        engineTab.setVideoTransform(
            landscapeVideoScale,
            landscapeVideoTranslationX / width.toFloat(),
            landscapeVideoTranslationY / height.toFloat()
        )
    }

    private fun enableSystemImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.systemBarsBehavior =
                android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            window.insetsController?.hide(
                android.view.WindowInsets.Type.statusBars() or
                    android.view.WindowInsets.Type.navigationBars()
            )
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    private fun disableSystemImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.show(
                android.view.WindowInsets.Type.statusBars() or
                    android.view.WindowInsets.Type.navigationBars()
            )
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    private fun shareCurrentWatchPage() {
        val tab = currentTab() ?: return
        if (watchPositionRequestPending || watchShareDialog?.isShowing == true) return
        watchPositionRequestPending = true
        tab.engineTab.requestWatchPosition { sample ->
            watchPositionRequestPending = false
            if (isDestroyed || selectedTabId != tab.id) return@requestWatchPosition
            val live = sample?.let {
                WatchProgress.fromSample(it.url, it.positionSeconds, it.durationSeconds, it.ended)
            }
            val positionSeconds = WatchProgress.shareableSeconds(
                tab.url, live, tabManager.watchProgress(tab.id)
            )
            if (positionSeconds == null) {
                YouTubeNavigationPolicy.privacyShareUrlForUrl(tab.url)?.let(::shareLink)
            } else {
                showWatchShareDialog(tab.url, positionSeconds)
            }
        }
    }

    private fun showWatchShareDialog(url: String, positionSeconds: Long) {
        val labels = arrayOf(
            getString(R.string.watch_share_at_position, WatchProgress.clockLabel(positionSeconds)),
            getString(R.string.watch_share_from_start)
        )
        watchShareDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.watch_share_title)
            .setItems(labels) { _, index ->
                YouTubeNavigationPolicy.privacyShareUrlAtPosition(
                    url,
                    if (index == 0) positionSeconds else 0
                )?.let(::shareLink)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun shareLink(url: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(shareIntent, null))
    }

    private fun shareProgressDiagnostics() {
        val file = progressLayoutDiagnosticStore.archiveForSharing()
        if (file == null) {
            Snackbar.make(
                webViewContainer,
                R.string.progress_diagnostics_empty,
                Snackbar.LENGTH_SHORT
            ).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(
            Intent.createChooser(
                shareIntent,
                getString(R.string.progress_diagnostics_share_chooser)
            )
        )
    }

    private fun saveProgressDiagnostics() {
        val file = progressLayoutDiagnosticStore.archiveForSharing()
        if (file == null) {
            Snackbar.make(
                webViewContainer,
                R.string.progress_diagnostics_empty,
                Snackbar.LENGTH_SHORT
            ).show()
            return
        }
        progressLayoutDiagnosticExporter.saveToDownloads(file).fold(
            onSuccess = { exportedFile ->
                Snackbar.make(
                    webViewContainer,
                    getString(
                        R.string.progress_diagnostics_saved,
                        exportedFile.relativePath
                    ),
                    Snackbar.LENGTH_LONG
                ).show()
            },
            onFailure = {
                Snackbar.make(
                    webViewContainer,
                    R.string.progress_diagnostics_save_failed,
                    Snackbar.LENGTH_LONG
                ).show()
            }
        )
    }

    private fun recordProgressLayoutDiagnostic(tabId: String, payload: String) {
        val entry = progressLayoutDiagnosticStore.appendWithScreenshot(tabId, payload) ?: return
        runOnUiThread {
            val tab = browserTabs[tabId] ?: return@runOnUiThread
            val geckoView = tab.engineTab.view as? GeckoView ?: return@runOnUiThread
            if (selectedTabId != tabId || geckoView.visibility != View.VISIBLE ||
                geckoView.parent != webViewContainer || geckoView.width <= 0 || geckoView.height <= 0
            ) {
                return@runOnUiThread
            }
            runCatching {
                geckoView.capturePixels().accept(
                    { captured ->
                        if (captured == null) return@accept
                        runCatching {
                            progressDiagnosticScreenshotExecutor.execute {
                                try {
                                    progressLayoutDiagnosticStore.saveScreenshot(entry) { output ->
                                        captured.compress(
                                            Bitmap.CompressFormat.JPEG,
                                            PROGRESS_DIAGNOSTIC_SCREENSHOT_QUALITY,
                                            output
                                        )
                                    }
                                } finally {
                                    if (!captured.isRecycled) captured.recycle()
                                }
                            }
                        }.onFailure { error ->
                            if (!captured.isRecycled) captured.recycle()
                            Log.w(
                                "TUBENEXT_DIAGNOSTICS",
                                "progress screenshot could not be queued",
                                error
                            )
                        }
                    },
                    { error ->
                        Log.w("TUBENEXT_DIAGNOSTICS", "progress screenshot capture failed", error)
                    }
                )
            }.onFailure { error ->
                Log.w("TUBENEXT_DIAGNOSTICS", "progress screenshot capture skipped", error)
            }
        }
    }

    private fun copyToClipboard(url: String) {
        val clipboard = getSystemService<ClipboardManager>() ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("url", url))
        Snackbar.make(webViewContainer, R.string.url_copied, Snackbar.LENGTH_SHORT).show()
    }

    private fun openYouTubeLinkExternally(url: String) {
        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        val chooser = Intent.createChooser(viewIntent, null).apply {
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(componentName))
        }
        try {
            startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Snackbar.make(webViewContainer, url, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun openExternalUrl(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Snackbar.make(webViewContainer, uri.toString(), Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun showUpdateManager(initialResult: UpdateCheckResult? = latestUpdateResult) {
        var activeResult = initialResult
        var activeRelease = activeResult?.release ?: latestUpdateResult?.release
        var isDownloading = false

        val titleView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(12), dp(8), 0)
        }
        val titleText = TextView(this).apply {
            text = getString(R.string.update_manager_title)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(
                MaterialColors.getColor(
                    this,
                    com.google.android.material.R.attr.colorOnSurface,
                    Color.WHITE
                )
            )
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        }
        val updateReloadButton = ImageButton(this).apply {
            contentDescription = getString(R.string.menu_reload)
            setImageResource(android.R.drawable.ic_popup_sync)
            val selectableBackground = TypedValue()
            theme.resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless,
                selectableBackground,
                true
            )
            setBackgroundResource(selectableBackground.resourceId)
            imageTintList = ColorStateList.valueOf(
                MaterialColors.getColor(
                    this,
                    com.google.android.material.R.attr.colorOnSurface,
                    Color.WHITE
                )
            )
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }
        titleView.addView(titleText)
        titleView.addView(updateReloadButton)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(4))
        }
        val statusText = updateTextView()
        val currentText = updateTextView()
        val latestText = updateTextView()
        val assetText = updateTextView()
        val downloadStatusText = updateTextView()
        val notificationsCheck = CheckBox(this).apply {
            text = getString(R.string.update_notifications_enabled)
            isChecked = updatePreferences.notificationsEnabled
            setOnCheckedChangeListener { _, checked ->
                updatePreferences.notificationsEnabled = checked
            }
        }
        val postInstallReminderCheck = CheckBox(this).apply {
            text = getString(R.string.update_post_install_reminder_enabled)
            isChecked = !updatePreferences.postInstallReminderPermanentlyHidden
            setOnCheckedChangeListener { _, checked ->
                updatePreferences.postInstallReminderPermanentlyHidden = !checked
                if (checked) {
                    updatePreferences.postInstallReminderDismissedVersionName = null
                }
            }
        }
        val releaseNotesButton = updateButton(R.string.update_open_release_notes)
        val downloadButton = updateButton(R.string.update_download)
        val cancelDownloadButton = updateButton(R.string.update_cancel_download)
        val installButton = updateButton(R.string.update_install)
        val deleteButton = updateButton(R.string.update_delete_file)
        val settingsButton = updateButton(R.string.update_open_install_settings)

        listOf(
            statusText,
            currentText,
            latestText,
            assetText,
            downloadStatusText,
            downloadButton,
            installButton,
            cancelDownloadButton,
            releaseNotesButton,
            deleteButton,
            settingsButton,
            notificationsCheck,
            postInstallReminderCheck
        ).forEach(container::addView)

        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(container)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setCustomTitle(titleView)
            .setView(scrollView)
            .setPositiveButton(android.R.string.ok, null)
            .create()

        fun downloadedFile(): File? = activeRelease?.let(updatePreferences::downloadedApkFor)

        fun render() {
            val release = activeRelease
            currentText.text = getString(R.string.update_current_version, BuildConfig.VERSION_NAME)
            latestText.visibility = if (release == null) View.GONE else View.VISIBLE
            latestText.text = release?.let {
                getString(R.string.update_latest_version, it.versionName)
            }.orEmpty()
            assetText.visibility = if (release?.compatibleAsset == null) View.GONE else View.VISIBLE
            assetText.text = release?.compatibleAsset?.let { asset ->
                "${asset.name} (${formatBytes(asset.sizeBytes)})"
            }.orEmpty()

            statusText.text = when (activeResult?.status) {
                UpdateCheckStatus.UPDATE_AVAILABLE -> getString(R.string.update_available)
                UpdateCheckStatus.UP_TO_DATE -> getString(R.string.update_up_to_date)
                UpdateCheckStatus.NO_COMPATIBLE_ASSET -> getString(R.string.update_no_compatible_asset)
                UpdateCheckStatus.CHECK_FAILED -> getString(
                    R.string.update_check_failed,
                    activeResult?.message.orEmpty()
                )
                null -> getString(R.string.update_checking)
            }

            val file = downloadedFile()
            downloadStatusText.visibility = if (isDownloading || file != null) View.VISIBLE else View.GONE
            if (file != null && !isDownloading) {
                downloadStatusText.text = getString(
                    R.string.update_downloaded_status,
                    formatBytes(file.length())
                )
            }

            val updateAvailable = activeResult?.status == UpdateCheckStatus.UPDATE_AVAILABLE
            releaseNotesButton.visibility = if (release?.htmlUrl.isNullOrBlank()) View.GONE else View.VISIBLE
            downloadButton.visibility = if (updateAvailable && file == null && !isDownloading) {
                View.VISIBLE
            } else {
                View.GONE
            }
            installButton.visibility = if (file != null && !isDownloading) View.VISIBLE else View.GONE
            deleteButton.visibility = if (file != null && !isDownloading) View.VISIBLE else View.GONE
            cancelDownloadButton.visibility = if (isDownloading) View.VISIBLE else View.GONE
            updateReloadButton.isEnabled = !updateCheckInProgress && !isDownloading
            settingsButton.visibility = View.VISIBLE
        }

        fun runDialogCheck() {
            activeResult = null
            activeRelease = null
            render()
            requestUpdateCheck(force = true) { result ->
                activeResult = result
                activeRelease = result.release
                render()
            }
        }

        fun startDownload(release: UpdateRelease, asset: UpdateAsset) {
            isDownloading = true
            downloadStatusText.visibility = View.VISIBLE
            downloadStatusText.text = getString(R.string.update_downloading_status, 0)
            render()
            updateDownloadHandle = UpdateDownloader(this, updatePreferences).download(
                release = release,
                asset = asset,
                listener = object : UpdateDownloader.Listener {
                    override fun onProgress(downloadedBytes: Long, totalBytes: Long) {
                        val percent = if (totalBytes > 0L) {
                            ((downloadedBytes * 100L) / totalBytes).coerceIn(0L, 100L).toInt()
                        } else {
                            0
                        }
                        downloadStatusText.text = getString(R.string.update_downloading_status, percent)
                    }

                    override fun onCompleted(file: File) {
                        isDownloading = false
                        updateDownloadHandle = null
                        downloadStatusText.text = getString(R.string.update_download_completed)
                        Snackbar.make(webViewContainer, R.string.update_download_completed, Snackbar.LENGTH_SHORT)
                            .show()
                        render()
                    }

                    override fun onCancelled() {
                        isDownloading = false
                        updateDownloadHandle = null
                        downloadStatusText.text = getString(R.string.update_download_cancelled)
                        render()
                    }

                    override fun onError(message: String) {
                        isDownloading = false
                        updateDownloadHandle = null
                        downloadStatusText.text = getString(R.string.update_download_failed, message)
                        render()
                    }
                }
            )
        }

        updateReloadButton.setOnClickListener {
            runDialogCheck()
        }
        releaseNotesButton.setOnClickListener {
            activeRelease?.htmlUrl?.takeIf { it.isNotBlank() }?.let { url ->
                settingsDialog?.dismiss()
                openExternalUrl(Uri.parse(url))
                dialog.dismiss()
            }
        }
        downloadButton.setOnClickListener {
            val release = activeRelease ?: return@setOnClickListener
            val asset = release.compatibleAsset ?: return@setOnClickListener
            if (UpdateInstallHelper.canRequestPackageInstalls(this)) {
                startDownload(release, asset)
            } else {
                showInstallPermissionBeforeDownloadDialog {
                    startDownload(release, asset)
                }
            }
        }
        installButton.setOnClickListener {
            val release = activeRelease ?: return@setOnClickListener
            val file = downloadedFile() ?: return@setOnClickListener
            installDownloadedUpdate(release, file)
        }
        cancelDownloadButton.setOnClickListener {
            updateDownloadHandle?.cancel()
        }
        deleteButton.setOnClickListener {
            activeRelease?.let { release ->
                UpdateDownloader(this, updatePreferences).deleteDownloadedApk(release)
                render()
            }
        }
        settingsButton.setOnClickListener {
            openInstallSettings()
        }
        dialog.setOnShowListener {
            render()
            if (activeResult == null && !updateCheckInProgress) {
                runDialogCheck()
            }
        }
        dialog.setOnDismissListener {
            updateDownloadHandle?.cancel()
            updateDownloadHandle = null
        }
        dialog.show()
    }

    private fun checkForUpdates(showDialog: Boolean, force: Boolean) {
        if (!force && !isUpdateCheckDue()) return
        requestUpdateCheck(force = force) { result ->
            if (showDialog) {
                showUpdateManager(result)
            }
        }
    }

    private fun requestUpdateCheck(
        force: Boolean,
        callback: ((UpdateCheckResult) -> Unit)? = null
    ) {
        if (updateCheckInProgress) return
        if (!force && !isUpdateCheckDue()) return
        updateCheckInProgress = true
        Thread {
            val result = GitHubReleaseClient().checkLatestRelease()
            runOnUiThread {
                updateCheckInProgress = false
                updatePreferences.lastCheckAtMillis = System.currentTimeMillis()
                latestUpdateResult = result
                if (result.status == UpdateCheckStatus.UPDATE_AVAILABLE) {
                    result.release?.let { release ->
                        handleAvailableUpdate(release)
                    }
                }
                callback?.invoke(result)
            }
        }.start()
    }

    private fun handleAvailableUpdate(release: UpdateRelease) {
        if (!updatePreferences.notificationsEnabled) return
        if (updatePreferences.ignoredReleaseTag == release.tagName) return
        if (UpdateNotifier.canPostNotifications(this)) {
            UpdateNotifier.showUpdateAvailable(this, release)
            return
        }
        showUpdateNotificationPermissionDialog(release)
    }

    private fun showUpdateNotificationPermissionDialog(release: UpdateRelease) {
        if (updatePermissionDialogVisible) return
        updatePermissionDialogVisible = true
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.update_notification_permission_title)
            .setMessage(
                getString(
                    R.string.update_notification_permission_message,
                    release.versionName
                )
            )
            .setPositiveButton(R.string.update_notification_permission_allow) { _, _ ->
                pendingUpdateNotificationRelease = release
                requestUpdateNotificationPermission()
            }
            .setNeutralButton(R.string.update_action_open_manager) { _, _ ->
                showUpdateManager(UpdateCheckResult(UpdateCheckStatus.UPDATE_AVAILABLE, release))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener {
                updatePermissionDialogVisible = false
            }
            .show()
    }

    private fun requestUpdateNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            UPDATE_NOTIFICATION_PERMISSION_REQUEST_CODE
        )
    }

    private fun showInstallPermissionBeforeDownloadDialog(onDownloadAnyway: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.update_install_permission_needed_title)
            .setMessage(R.string.update_install_permission_needed_before_download)
            .setPositiveButton(R.string.update_open_install_settings) { _, _ ->
                openInstallSettings()
            }
            .setNeutralButton(R.string.update_download_anyway) { _, _ ->
                onDownloadAnyway()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun installDownloadedUpdate(release: UpdateRelease, apkFile: File) {
        if (!UpdateInstallHelper.canRequestPackageInstalls(this)) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.update_install_permission_needed_title)
                .setMessage(R.string.update_install_permission_needed_before_install)
                .setPositiveButton(R.string.update_open_install_settings) { _, _ ->
                    openInstallSettings()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            return
        }
        try {
            updatePreferences.markInstallAttempt(release)
            startActivity(UpdateInstallHelper.installIntent(this, apkFile))
        } catch (_: ActivityNotFoundException) {
            Snackbar.make(webViewContainer, apkFile.absolutePath, Snackbar.LENGTH_LONG).show()
        }
    }

    private fun maybeShowPostInstallPermissionReminder(): Boolean {
        if (!UpdateInstallHelper.canRequestPackageInstalls(this)) return false
        if (updatePreferences.postInstallReminderPermanentlyHidden) return false
        val attemptedVersion = updatePreferences.lastInstallAttemptVersionName ?: return false
        val currentVersion = VersionNames.normalize(BuildConfig.VERSION_NAME)
        if (VersionNames.compare(currentVersion, attemptedVersion) < 0) return false
        if (updatePreferences.postInstallReminderDismissedVersionName == currentVersion) return false

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.update_post_install_reminder_title)
            .setMessage(R.string.update_post_install_reminder_text)
            .setPositiveButton(R.string.update_open_install_settings) { _, _ ->
                openInstallSettings()
            }
            .setNeutralButton(R.string.update_hide_forever) { _, _ ->
                updatePreferences.postInstallReminderPermanentlyHidden = true
            }
            .setNegativeButton(R.string.update_hide_once) { _, _ ->
                updatePreferences.postInstallReminderDismissedVersionName = currentVersion
            }
            .show()
        return true
    }

    private fun openInstallSettings() {
        try {
            startActivity(UpdateInstallHelper.installSettingsIntent(this))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
        }
    }

    private fun maybeShowYouTubeLinkOnboarding(): Boolean {
        if (!BuildConfig.YOUTUBE_LINK_HANDLING_ENABLED) return false
        if (youtubeLinkOnboardingVisible) return true
        val association = YouTubeLinkAssociation.inspect(this)
        val lastPromptAt = preferences.getLong(KEY_YOUTUBE_LINK_ONBOARDING_LAST_PROMPT_AT, 0L)
        if (!YouTubeLinkOnboardingPolicy.shouldPrompt(
                association = association,
                permanentlyDisabled = preferences.getBoolean(
                    KEY_YOUTUBE_LINK_ONBOARDING_DISABLED,
                    false
                ),
                legacyPromptShown = preferences.getBoolean(
                    KEY_YOUTUBE_LINK_ONBOARDING_LEGACY_SHOWN,
                    false
                ),
                lastPromptAt = lastPromptAt,
                now = System.currentTimeMillis()
            )
        ) {
            return false
        }

        preferences.edit()
            .putLong(KEY_YOUTUBE_LINK_ONBOARDING_LAST_PROMPT_AT, System.currentTimeMillis())
            .putBoolean(
                KEY_YOUTUBE_LINK_ONBOARDING_LEGACY_SHOWN,
                !association.inspectionAvailable
            )
            .apply()
        youtubeLinkOnboardingVisible = true
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.youtube_links_onboarding_title)
            .setMessage(R.string.youtube_links_onboarding_message)
            .setPositiveButton(R.string.youtube_links_onboarding_configure) { _, _ ->
                openYouTubeLinkSettings()
            }
            .setNeutralButton(R.string.youtube_links_onboarding_never) { _, _ ->
                preferences.edit()
                    .putBoolean(KEY_YOUTUBE_LINK_ONBOARDING_DISABLED, true)
                    .apply()
            }
            .setNegativeButton(R.string.youtube_links_onboarding_later, null)
            .setOnDismissListener {
                youtubeLinkOnboardingVisible = false
            }
            .show()
        return true
    }

    private fun openYouTubeLinkSettings() {
        awaitingYouTubeLinkSettingsResult = true
        try {
            startActivity(YouTubeLinkAssociation.settingsIntent(this))
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", packageName, null)
                    }
                )
            } catch (_: ActivityNotFoundException) {
                awaitingYouTubeLinkSettingsResult = false
                startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
            }
        }
    }

    private fun showYouTubeLinkSettingsResult() {
        if (isFinishing || isDestroyed) return
        val association = YouTubeLinkAssociation.inspect(this)
        refreshYouTubeLinkAssociationStatus()
        val message = when {
            association.allHostsEnabled -> R.string.youtube_links_result_enabled
            association.inspectionAvailable && association.enabledHostCount > 0 ->
                R.string.youtube_links_result_partial
            association.inspectionAvailable -> R.string.youtube_links_result_not_enabled
            else -> R.string.youtube_links_result_check_settings
        }
        Snackbar.make(webViewContainer, message, Snackbar.LENGTH_LONG).show()
    }

    private fun isUpdateCheckDue(): Boolean {
        return System.currentTimeMillis() - updatePreferences.lastCheckAtMillis >=
            UPDATE_CHECK_INTERVAL_MS
    }

    private fun maybeShowBatteryOptimizationHint() {
        if (batteryOptimizationDialogVisible) return
        if (preferences.getBoolean(KEY_BATTERY_OPTIMIZATION_HINT_DISABLED, false)) return
        if (isIgnoringBatteryOptimizations()) return
        batteryOptimizationDialogVisible = true
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.battery_optimization_hint_title)
            .setMessage(R.string.battery_optimization_hint_message)
            .setPositiveButton(R.string.battery_optimization_open_settings) { _, _ ->
                showBatteryOptimizationSettingsGuide()
            }
            .setNegativeButton(R.string.battery_optimization_later, null)
            .setNeutralButton(R.string.battery_optimization_never_show_again) { _, _ ->
                preferences.edit()
                    .putBoolean(KEY_BATTERY_OPTIMIZATION_HINT_DISABLED, true)
                    .apply()
            }
            .setOnDismissListener {
                batteryOptimizationDialogVisible = false
            }
            .show()
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val powerManager = getSystemService<PowerManager>() ?: return false
        return powerManager.isIgnoringBatteryOptimizations(packageName)
    }

    private fun showBatteryOptimizationSettingsGuide() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.battery_optimization_settings_guide_title)
            .setMessage(R.string.battery_optimization_settings_guide_message)
            .setPositiveButton(R.string.battery_optimization_open_settings) { _, _ ->
                openBatteryOptimizationSettings()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openBatteryOptimizationSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
            )
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    private fun updateTextView(): TextView {
        return TextView(this).apply {
            setPadding(0, dp(6), 0, dp(6))
            textSize = 15f
        }
    }

    private fun updateButton(labelResId: Int): Button {
        return Button(this).apply {
            text = getString(labelResId)
            isAllCaps = false
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return getString(R.string.update_unknown_size)
        val mib = bytes / (1024.0 * 1024.0)
        return String.format("%.1f MB", mib)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private class HibernatedEngineTab(
        context: Context,
        override val id: String,
        override var title: String,
        override var url: String
    ) : EngineTab {
        override val view: View = FrameLayout(context)

        override fun loadUrl(url: String) {
            this.url = url
        }

        override fun reload() = Unit

        override fun canGoBack(): Boolean = false

        override fun goBack() = Unit

        override fun canGoForward(): Boolean = false

        override fun goForward() = Unit

        override fun stopLoading() = Unit

        override fun detach() = Unit

        override fun destroy() = Unit

        override fun setDesktopMode(enabled: Boolean) = Unit

        override fun isInCustomView(): Boolean = false

        override fun exitFullscreenIfNeeded() = Unit

        override fun evaluateJavascript(script: String, callback: ((String?) -> Unit)?) {
            callback?.invoke(null)
        }

        override fun setHomeFeedSettings(settings: EngineHomeFeedSettings) = Unit

        override fun setVideoTransform(
            scale: Float,
            translationXFraction: Float,
            translationYFraction: Float
        ) = Unit

        override fun requestWatchPosition(callback: (EngineWatchProgress?) -> Unit) {
            callback(null)
        }

        override fun onPause() = Unit

        override fun onResume() = Unit

        override fun recoverFromAudioRouteChange() = Unit
    }

    companion object {
        const val EXTRA_SHOW_UPDATE_MANAGER = "de.shakie.tubenext.SHOW_UPDATE_MANAGER"
        private const val UPDATE_NOTIFICATION_PERMISSION_REQUEST_CODE = 73
        private const val DEFAULT_URL = "https://www.youtube.com/"
        private const val TEST_LOCK_LOG_TAG = "TubeNextTestLock"
        private const val BACKGROUND_TAB_SNACKBAR_VISIBLE_MS = 3_000
        private const val BACKGROUND_TAB_SNACKBAR_FADE_MS = 2_000L
        private const val MAX_TAB_LABEL_LENGTH = 24
        private const val WATCH_VIEWPORT_STABILIZE_DELAY_MS = 1000L
        private const val OVERLAY_HIDE_DELAY_MS = 2000L
        private const val GECKO_RENDER_HEALTH_CHECK_DELAY_MS = 900L
        private const val GECKO_RENDER_HEALTH_RECHECK_DELAY_MS = 650L
        private const val GECKO_RENDER_HEALTH_MAX_ATTEMPTS = 2
        private const val GECKO_RENDER_HEALTH_CAPTURE_TIMEOUT_MS = 2_500L
        private const val GECKO_POST_FRESH_LOAD_CHECK_DELAY_MS = 5_000L
        private const val POST_SURFACE_RECOVERY_REASON = "post-recovery"
        private const val RECENT_EXIT_INFO_LIMIT = 16
        private const val TARGET_LIVE_GECKO_TABS_AFTER_TRIM = 2
        private const val UPDATE_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
        private const val TAB_PREVIEW_TOP_OFFSET_RATIO = 0.12f
        private const val TAB_PREVIEW_REATTACH_DELAY_MS = 300L
        private const val PROGRESS_DIAGNOSTIC_SCREENSHOT_QUALITY = 88
        private const val PREFERENCES_NAME = "tube_next_preferences"
        private const val KEY_SHOW_SHORTS = "home_feed_show_shorts"
        private const val KEY_SHOW_COMMUNITY_POSTS = "home_feed_show_community_posts"
        private const val KEY_SHOW_WATCH_HISTORY = "home_feed_show_watch_history"
        private const val KEY_HIDE_WATCH_BRANDING = "watch_page_hide_branding"
        private const val KEY_SHOW_WATCH_DISLIKES = "watch_page_show_dislikes"
        private const val KEY_RYD_CONSENT_VERSION = "ryd_consent_version"
        private const val KEY_NEW_TAB_OPENING_MODE = "link_new_tab_opening_mode"
        private const val RYD_CONSENT_VERSION = 1
        private const val RYD_PRIVACY_URL = "https://returnyoutubedislike.com"
        private const val KEY_YOUTUBE_LINK_ONBOARDING_DISABLED =
            "youtube_link_onboarding_disabled"
        private const val KEY_YOUTUBE_LINK_ONBOARDING_LAST_PROMPT_AT =
            "youtube_link_onboarding_last_prompt_at"
        private const val KEY_YOUTUBE_LINK_ONBOARDING_LEGACY_SHOWN =
            "youtube_link_onboarding_legacy_shown"
        private const val KEY_BATTERY_OPTIMIZATION_HINT_VERSION_CODE =
            "battery_optimization_hint_version_code"
        private const val KEY_BATTERY_OPTIMIZATION_HINT_DISABLED =
            "battery_optimization_hint_disabled"
        private const val MENU_SHOW_SHORTS = 20_001
        private const val MENU_SHOW_COMMUNITY = 20_002
        private const val MENU_SHOW_HISTORY = 20_003
        private const val MENU_HIDE_WATCH_BRANDING = 20_004
        private const val MENU_SECTION_HOME_FEED = 20_101
        private const val MENU_SECTION_WATCH_PAGE = 20_102
        private val LEADING_COUNT_PREFIX_REGEX = Regex("^\\(\\d+\\)\\s*")
    }

    private fun supportsLegacyWatchTweaks(): Boolean {
        return browserEngine.type == EngineType.WEBVIEW
    }
}
