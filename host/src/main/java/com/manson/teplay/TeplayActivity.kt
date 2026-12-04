// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.manson.teplay.settings.SettingsActions
import com.manson.teplay.settings.SettingsCategory
import com.manson.teplay.settings.SettingsCommand
import com.manson.teplay.settings.SettingsDialogHost
import com.manson.teplay.settings.SettingsEffect
import com.manson.teplay.settings.SettingsRuntime
import com.manson.teplay.settings.SettingsViewModel
import com.manson.teplay.ui.AddressUi
import com.manson.teplay.ui.ConnectionUi
import com.manson.teplay.ui.TeplayAction
import com.manson.teplay.ui.TeplayDialogs
import com.manson.teplay.ui.TeplayScreen
import com.manson.teplay.ui.TeplayTab
import com.manson.teplay.ui.TeplayUiState
import com.shilapi.xcertplay.CarPlayLocalPreviewActivity
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.i18n.UiText
import com.shilapi.xcertplay.i18n.userMessage
import com.shilapi.xcertplay.network.CarPlayVpnService
import com.shilapi.xcertplay.network.TeslaHttpMode
import com.shilapi.xcertplay.orchestration.WirelessHotspotMode
import com.shilapi.xcertplay.projection.ProjectionSourceIds
import com.shilapi.xcertplay.projection.message
import com.shilapi.xcertplay.projection.projectionFailure
import com.shilapi.xcertplay.projection.projectionSessions
import com.shilapi.xcertplay.shared.R as UiR
import com.shilapi.xcertplay.web.BrowserExperienceLink
import com.shilapi.xcertplay.web.LanTls
import com.shilapi.xcertplay.web.RootAccess
import com.shilapi.xcertplay.web.TeslaHttpCompatibility
import com.shilapi.xcertplay.web.WebSession
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * teplay console: one LAN endpoint, one iPhone, one CarPlay session.
 *
 * Everything that used to choose between projection backends is gone; the activity only owns the
 * CarPlay transport, the browser endpoint that relays it to the Tesla screen, and the settings that
 * shape that relay.
 */
class TeplayActivity : AppCompatActivity() {
    private class CertificateDocument : ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: android.content.Context, input: Array<String>): Intent =
            super.createIntent(context, input).addCategory(Intent.CATEGORY_OPENABLE)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val settingsModel by lazy { ViewModelProvider(this)[SettingsViewModel::class.java] }
    private val settingsDialogs = SettingsDialogHost()
    private val dialogs = TeplayDialogs()
    private val snackbar = SnackbarHostState()

    private var tab by mutableStateOf(TeplayTab.CARPLAY)
    private var uiState by mutableStateOf(TeplayUiState())

    private var webBusy = false
    private var awaitingTeslaVpnConsent = false
    private var setupError: String? = null
    private var pendingWireless = false
    private var pendingBluetoothCheck: Boolean? = null
    private var initialLaunch = true
    private var notificationTransport = true
    private var exportInProgress = false
    private var pendingPemCertificate: ByteArray? = null
    private var importingSigningCa = false

    private val tick = object : Runnable {
        override fun run() {
            refreshUiState()
            refreshSettingsRuntime()
            maybeAutoOpenPhoneDisplay()
            handler.postDelayed(this, 1000)
        }
    }

    private val teslaVpnConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val requested = awaitingTeslaVpnConsent
        awaitingTeslaVpnConsent = false
        if (requested && TeslaHttpCompatibility.config(this).mode == TeslaHttpMode.VPN) {
            applyTeslaHttpEnabled(result.resultCode == RESULT_OK)
            if (result.resultCode != RESULT_OK) toast(getString(UiR.string.ui_vpn_permission_canceled_rootless_mode_remains_disabled))
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        connect(notificationTransport)
    }

    private val bluetoothPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val retryWireless = pendingBluetoothCheck
        pendingBluetoothCheck = null
        if (!granted) {
            permissionHelp(getString(UiR.string.ui_nearby_devices), getString(UiR.string.ui_allow_access_to_nearby_devices_to_connect_to_a))
            return@registerForActivityResult
        }
        if (retryWireless != null) connect(retryWireless) else choosePhone()
    }

    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) exportDiagnostics(uri)
    }

    private val oemImagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            oemImageCrop.launch(Intent(this, ImageCropActivity::class.java)
                .setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { toast(getString(UiR.string.ui_could_not_open_the_icon_editor_try_again)) }
    }

    private val oemImageCrop = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            render()
            toast(getString(UiR.string.ui_vehicle_icon_saved_applies_on_the_next_iphone_connection))
        }
    }

    private val pemCertificatePicker = registerForActivityResult(CertificateDocument()) { uri ->
        if (uri != null) {
            webBusy = true
            Thread({
                val result = runCatching { readCertificateFile(uri) }
                runOnUiThread {
                    webBusy = false
                    if (isFinishing || isDestroyed) { result.getOrNull()?.fill(0); return@runOnUiThread }
                    result.onSuccess { pendingPemCertificate = it; pemKeyPicker.launch(arrayOf("*/*")) }
                        .onFailure { toast(getString(UiR.string.error_certificate_read, it.userMessage(this))) }
                }
            }, "https-certificate-read").start()
        }
    }

    private val pemKeyPicker = registerForActivityResult(CertificateDocument()) { uri ->
        val certificate = pendingPemCertificate
        val signingCa = importingSigningCa
        importingSigningCa = false
        pendingPemCertificate = null
        if (uri == null || certificate == null) certificate?.fill(0)
        else textInput(getString(UiR.string.ui_pem_private_key_password_leave_blank_if_unencrypted), "", true, onCancel = { certificate.fill(0) }) { value ->
            val password = value.toCharArray()
            configureWeb(getString(UiR.string.ui_https_certificate_imported_reconnect_your_browser)) {
                try {
                    val key = readCertificateFile(uri)
                    try {
                        if (signingCa) WebSession.installSigningCa(this, certificate, key, password)
                        else LanTls.preparePem(certificate, key, password).use { WebSession.installCertificate(this, it) }
                    } finally { key.fill(0) }
                } finally { certificate.fill(0); password.fill('\u0000') }
            }
        }
    }

    private val pkcs12Picker = registerForActivityResult(CertificateDocument()) { uri ->
        if (uri != null) textInput(getString(UiR.string.ui_pkcs_12_file_password_optional), "", true) { value ->
            choosePkcs12Identity(uri, value.toCharArray())
        }
    }

    private val authenticationImport by lazy {
        ViewModelProvider(this, ViewModelProvider.AndroidViewModelFactory(application))[AuthenticationImportModel::class.java]
    }
    private var selectedPrivateKey: Uri? = null
    private val selectAuthenticationKey = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedPrivateKey = uri
            launchAuthenticationPicker { selectAuthenticationCertificate.launch(arrayOf("*/*")) }
        }
    }
    private val selectAuthenticationCertificate = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val key = selectedPrivateKey
        selectedPrivateKey = null
        if (uri != null && key != null) authenticationImport.import(key = key, certificate = uri)
    }
    private val selectAuthenticationApk = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) authenticationImport.import(apk = uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (TeslaHttpCompatibility.config(this).let { it.enabled && it.mode == TeslaHttpMode.ROOT }) RootAccess.checkOnStartup()
        applyKeepScreenOn()
        ServerWindow.showSystemBars(window)
        refreshAuthentication()
        selectedPrivateKey = savedInstanceState?.getString("selectedPrivateKey")?.let(Uri::parse)
        awaitingTeslaVpnConsent = savedInstanceState?.getBoolean("awaitingTeslaVpnConsent") ?: false
        tab = savedInstanceState?.getString("tab")?.let { id -> TeplayTab.entries.firstOrNull { it.id == id } }
            ?: TeplayTab.CARPLAY
        if (savedInstanceState == null && setupError != null) {
            // Authentication is missing on first launch: open its settings page instead of a dead console.
            tab = TeplayTab.SETTINGS
            settingsModel.open(SettingsCategory.AUTHENTICATION)
        }
        createComposeContent()
        startWebServiceIfReady()
        handleWirelessRecovery()
        authenticationImport.state.observe(this) { state ->
            refreshAuthentication()
            render()
            state.result?.let {
                startWebServiceIfReady()
                toast(it); authenticationImport.consumeResult()
            }
        }
        if (savedInstanceState == null) handleUsbConnectionIntent(intent)
        if (savedInstanceState == null) handleAuthenticationIntent(intent)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    tab == TeplayTab.SETTINGS && settingsModel.state.value.category != null -> settingsModel.open(null)
                    tab != TeplayTab.CARPLAY -> selectTab(TeplayTab.CARPLAY)
                    else -> moveTaskToBack(true)
                }
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent)
        if (!handleUsbConnectionIntent(intent)) handleAuthenticationIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("tab", tab.id)
        outState.putString("selectedPrivateKey", selectedPrivateKey?.toString())
        outState.putBoolean("awaitingTeslaVpnConsent", awaitingTeslaVpnConsent)
        super.onSaveInstanceState(outState)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        render()
    }

    override fun onResume() {
        super.onResume()
        refreshAuthentication(); applyKeepScreenOn(); render()
        ServerWindow.showSystemBars(window)
        handler.removeCallbacks(tick); handler.post(tick)
        // A paired head-unit page may ask the host to start CarPlay by itself.
        WebSession.sourceControl.foreground { connect(AirPlayPersistence.loadWirelessEnabled(this)) }
        WebSession.sourceControl.foregroundReconnect { id ->
            if (id == ProjectionSourceIds.CARPLAY) connect(AirPlayPersistence.loadWirelessEnabled(this))
        }
        if (initialLaunch) {
            initialLaunch = false
            if (setupError == null && !TeplayBootstrap.importing && selectedPrivateKey == null &&
                intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_VIEW &&
                !projectionSessions.hasSession() && TeplayPreferences.autoConnect(this) &&
                intent.getStringExtra("page") == null) {
                handler.post { connect(AirPlayPersistence.loadWirelessEnabled(this)) }
            }
        }
    }

    override fun onPause() {
        WebSession.sourceControl.foregroundReconnect(null)
        WebSession.sourceControl.foreground(null)
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        dialogs.cancel(); settingsDialogs.cancel()
        pendingPemCertificate?.fill(0); pendingPemCertificate = null
        super.onDestroy()
    }

    private fun createComposeContent() {
        refreshUiState()
        refreshSettings()
        setContent {
            TeplayScreen(
                state = uiState,
                settings = settingsModel,
                settingsActions = settingsActions,
                settingsDialogs = settingsDialogs,
                dialogs = dialogs,
                snackbar = snackbar,
                dispatch = ::dispatch,
                onTab = { target -> selectTab(target) },
            )
        }
    }

    /** Tab switches must publish a new snapshot: the console reads its tab from [uiState]. */
    private fun selectTab(target: TeplayTab) {
        if (tab == target) return
        tab = target
        refreshUiState()
    }

    private fun dispatch(action: TeplayAction) {
        when (action) {
            TeplayAction.OPEN_BROWSER -> openLocalBrowserExperience()
            TeplayAction.CONNECT_WIRELESS -> connect(true)
            TeplayAction.CONNECT_USB -> connect(false)
            TeplayAction.STOP_CARPLAY -> CarPlayBackgroundSession.stop {
                runOnUiThread {
                    startWebServiceIfReady()
                    WebSession.setStage(UiText(UiR.string.ui_iphone_disconnected))
                    refreshUiState()
                }
            }
            TeplayAction.CHOOSE_PHONE -> choosePhone()
            TeplayAction.SHOW_PHONE_DISPLAY -> if (CarPlayBackgroundSession.active) {
                startActivity(Intent(this, CarPlayLocalPreviewActivity::class.java))
            }
            TeplayAction.OPEN_HOTSPOT_SETTINGS -> openCarWifiSettings()
            TeplayAction.OPEN_AUTHENTICATION -> {
                selectTab(TeplayTab.SETTINGS)
                settingsModel.open(SettingsCategory.AUTHENTICATION)
            }
            TeplayAction.STOP_SERVICE -> {
                startService(Intent(this, TeplaySessionService::class.java).setAction(TeplaySessionService.ACTION_STOP))
                finishAndRemoveTask()
            }
        }
        refreshUiState()
    }

    /** Read backend state on the main thread; composition only consumes this immutable snapshot. */
    private fun refreshUiState() {
        val running = CarPlayBackgroundSession.hasSession()
        val streaming = CarPlayBackgroundSession.isStreaming()
        WebSession.sourceControl.select(
            com.shilapi.xcertplay.web.BrowserSourceControl.Selection(
                ProjectionSourceIds.CARPLAY,
                "CarPlay",
                "connect",
                null,
            )
        )
        val addresses = if (WebSession.running && WebSession.error == null) WebSession.addresses(this) else emptyList()
        val primary = addresses.firstOrNull()
        val phoneAddress = TeplayPreferences.phoneAddress(this)
        uiState = TeplayUiState(
            tab = tab,
            address = WebSession.error ?: if (WebSession.running) primary?.url
                ?: getString(UiR.string.ui_no_local_network_address_found_connect_to_wi_fi)
            else getString(UiR.string.ui_starting_service),
            addressDetail = primary?.let { entry ->
                entry.description(this) + if (entry.hostname.isNotEmpty()) getString(UiR.string.address_direct_ip, entry.ipUrl) else ""
            }.orEmpty(),
            otherAddresses = addresses.drop(1).map { AddressUi(it.description(this), it.url) },
            serverRunning = WebSession.running,
            browserCanOpen = WebSession.running && BrowserExperienceLink.local(WebSession.code, WebSession.httpPort) != null,
            authenticationError = setupError,
            connection = ConnectionUi(
                running = running,
                connecting = running && !streaming,
                streaming = streaming,
                statusText = when {
                    streaming -> WebSession.stage(this)
                    running -> getString(UiR.string.ui_connecting_to_iphone)
                    else -> ""
                },
                viewerConnected = WebSession.hasViewer,
                hasPhone = phoneAddress != null,
                phoneName = if (phoneAddress != null) TeplayPreferences.phoneName(this) else "",
                wirelessPreferred = AirPlayPersistence.loadWirelessEnabled(this),
                hotspotHint = if (carHotspotOff()) getString(UiR.string.hotspot_disabled_hint, AirPlayPersistence.loadManualHotspotSsid(this)) else null,
                canConnect = setupError == null && !TeplayBootstrap.importing,
                phoneDisplayAvailable = CarPlayBackgroundSession.snapshot() != null,
                phoneDisplayActive = CarPlayBackgroundSession.active,
            ),
        )
    }

    private fun render() {
        refreshUiState()
        refreshSettings()
    }

    private fun refreshSettings() {
        settingsModel.reload()
        refreshSettingsRuntime()
    }

    private fun refreshSettingsRuntime() {
        val session = CarPlayBackgroundSession.snapshot()
        val audioStatus = when {
            session == null -> getString(UiR.string.ui_current_no_iphone_connected)
            AirPlayPersistence.loadBrowserAudioPlayback(this) && WebSession.audio.playbackReady && session.sink.isRemoteMediaAvailable() -> getString(UiR.string.ui_current_output_head_unit_browser)
            AirPlayPersistence.loadBrowserAudioPlayback(this) -> getString(UiR.string.ui_current_output_android_browser_not_ready_or_offline)
            else -> getString(UiR.string.ui_current_output_android)
        }
        val source = AirPlayPersistence.loadMicrophoneSource(this)
        val microphoneStatus = when {
            source == CarPlayMicrophoneSource.DISABLED -> getString(UiR.string.ui_current_microphone_disabled)
            session == null -> getString(UiR.string.ui_current_no_iphone_connected)
            source == CarPlayMicrophoneSource.BROWSER && WebSession.audio.microphoneReady -> getString(UiR.string.ui_input_browser_captured_on_demand)
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> getString(UiR.string.ui_android_microphone_permission_is_missing_voice_input_is_unavailable)
            source == CarPlayMicrophoneSource.BROWSER -> getString(UiR.string.ui_input_android_browser_microphone_not_ready)
            else -> getString(UiR.string.ui_input_android_captured_on_demand)
        }
        val compatibility = TeslaHttpCompatibility.status
        val teslaConfig = TeslaHttpCompatibility.config(this)
        val teslaMessage = if (!teslaConfig.enabled) getString(UiR.string.ui_disabled)
            else if (!WebSession.running && setupError != null) getString(UiR.string.ui_starts_after_authentication_resources_are_imported)
            else compatibility.error ?: compatibility.address?.let {
                if (compatibility.mode == TeslaHttpMode.VPN) getString(UiR.string.status_rootless_address_configured, it)
                else getString(UiR.string.status_root_routing_enabled, it, compatibility.downstreams.joinToString())
            } ?: getString(UiR.string.status_preparing_mode, getString(teslaConfig.mode.labelRes))
        settingsModel.updateRuntime(SettingsRuntime(
            authenticationError = setupError, importing = TeplayBootstrap.importing, webBusy = webBusy,
            awaitingVpnConsent = awaitingTeslaVpnConsent, exporting = exportInProgress,
            rootGranted = RootAccess.granted, rootChecking = RootAccess.checking, rootStatus = RootAccess.status.resolve(this),
            teslaStatus = teslaMessage, audioStatus = audioStatus, microphoneStatus = microphoneStatus,
            version = version(), fingerprint = WebSession.tls?.fingerprint,
        ))
    }

    private val settingsActions by lazy {
        SettingsActions(
            choice = { setting, index -> changeSettings { applySettingsEffect(settingsModel.choose(setting, index)) }?.let(::toast) },
            toggle = { setting, checked -> changeSettings { applySettingsEffect(settingsModel.toggle(setting, checked)) }?.let(::toast) },
            text = { setting, value -> changeSettings { applySettingsEffect(settingsModel.edit(setting, value)) } },
            credentials = { ssid, password -> changeSettings { settingsModel.saveCredentials(ssid, password) } },
            margins = { slot, margins -> changeSettings { applySettingsEffect(settingsModel.saveMargins(slot, margins)) }?.let(::toast) },
            physicalWidth = { mm -> changeSettings { applySettingsEffect(settingsModel.setPhysicalWidth(mm)) }?.let(::toast) },
            resetBranding = { includeName -> changeSettings { settingsModel.resetBranding(includeName) }?.let(::toast) },
            command = { command -> changeSettings { settingsCommand(command) }?.let(::toast) },
            renameBrowser = { id, name -> changeSettings { settingsModel.renameBrowser(id, name) }?.let(::toast) },
            removeBrowser = { id -> changeSettings { settingsModel.removeBrowser(id) }?.let(::toast) },
            selectScreen = { key -> changeSettings { settingsModel.selectScreen(key) }?.let(::toast) },
            removeScreen = { key -> changeSettings { settingsModel.removeScreen(key) }?.let(::toast) },
        )
    }

    private fun changeSettings(action: () -> Unit): String? = runCatching {
        action(); refreshSettings(); refreshUiState()
    }.exceptionOrNull()?.let { it.userMessage(this) }

    private fun applySettingsEffect(effect: SettingsEffect) {
        when (effect) {
            SettingsEffect.None -> Unit
            is SettingsEffect.Reconnect -> if (CarPlayBackgroundSession.hasSession()) {
                val wireless = effect.wireless ?: AirPlayPersistence.loadWirelessEnabled(this)
                if (effect.stopBeforeConnect) {
                    // Release the old backend before checking the new hotspot: its P2P group
                    // can prevent the user from enabling the system hotspot.
                    CarPlayBackgroundSession.stop { runOnUiThread { connect(wireless) } }
                } else connect(wireless)
            }
            is SettingsEffect.WebUpdate -> configureWeb(effect.message, effect.operation)
            is SettingsEffect.TeslaEnabled -> setTeslaHttpEnabled(effect.enabled)
            is SettingsEffect.KeepScreenOnEnabled -> {
                applyKeepScreenOn(effect.enabled)
                if (effect.enabled) startWebServiceIfReady()
            }
        }
    }

    /** Keeps the interface awake so the system does not suspend while the app is shown. */
    private fun applyKeepScreenOn(enabled: Boolean = TeplayPreferences.keepScreenOn(this)) {
        val flag = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (enabled) window.addFlags(flag) else window.clearFlags(flag)
    }

    /**
     * When the default view is the on-phone display, open it once CarPlay video is live. The shared
     * one-shot gate prevents an exit → browser → fullscreen loop.
     */
    private fun maybeAutoOpenPhoneDisplay() {
        if (!CarPlayBackgroundSession.active || !WebSession.videoActive) return
        if (CarPlayBackgroundSession.phoneDisplayConsumed || WebSession.localDisplayActive) return
        if (AirPlayPersistence.loadDefaultView(this) != CarPlayDefaultView.PHONE_DISPLAY) return
        CarPlayBackgroundSession.phoneDisplayConsumed = true
        startActivity(Intent(this, CarPlayLocalPreviewActivity::class.java))
    }

    private fun settingsCommand(command: SettingsCommand) {
        when (command) {
            SettingsCommand.SELECT_PHONE -> choosePhone()
            SettingsCommand.HOTSPOT_SETTINGS -> openCarWifiSettings()
            SettingsCommand.REQUEST_ROOT -> configureWeb(getString(UiR.string.ui_root_access_granted)) { RootAccess.request()?.resolve(this).also { TeslaHttpCompatibility.retry() } }
            SettingsCommand.RETRY_ROOT -> TeslaHttpCompatibility.retry()
            SettingsCommand.ENABLE_VPN -> setTeslaHttpEnabled(true)
            SettingsCommand.SELECT_ICON -> oemImagePicker.launch("image/*")
            SettingsCommand.IMPORT_APK -> if (canImportAuthentication()) launchAuthenticationPicker { selectAuthenticationApk.launch(arrayOf("*/*")) }
            SettingsCommand.IMPORT_FILES -> if (canImportAuthentication()) launchAuthenticationPicker { selectAuthenticationKey.launch(arrayOf("*/*")) }
            SettingsCommand.SELECT_PEM, SettingsCommand.SELECT_SIGNING_CA -> {
                importingSigningCa = command == SettingsCommand.SELECT_SIGNING_CA
                pemCertificatePicker.launch(arrayOf("*/*"))
            }
            SettingsCommand.SELECT_PKCS12 -> pkcs12Picker.launch(arrayOf("*/*"))
            SettingsCommand.APP_PERMISSIONS -> openSystem(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            SettingsCommand.BLUETOOTH_SETTINGS -> openSystem(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            SettingsCommand.WIRELESS_HELP -> wirelessHelp()
            SettingsCommand.EXPORT_REPORT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) exportDiagnostics() else chooseReportDestination()
            SettingsCommand.SOURCE -> openSystem(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/manson/teplay")))
            SettingsCommand.UPSTREAM_PROJECT, SettingsCommand.DOWNLOAD -> Unit
        }
    }

    private fun openLocalBrowserExperience() {
        val url = BrowserExperienceLink.local(WebSession.code, WebSession.httpPort)
        if (!WebSession.running || url == null) {
            toast(getString(UiR.string.ui_wait_for_the_web_service_to_start_before_opening))
            return
        }
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { toast(getString(UiR.string.ui_no_browser_available_to_open_this_page)) }
    }

    private fun refreshAuthentication() {
        setupError = if (TeplayBootstrap.importing) getString(UiR.string.ui_importing_authentication_resources_please_wait)
        else runCatching { TeplayBootstrap.ensure(this) }.exceptionOrNull()?.let {
            getString(UiR.string.ui_authentication_resources_are_not_ready_import_files_or_a_2)
        }
    }

    private fun startWebServiceIfReady() {
        startForegroundService(Intent(this, TeplaySessionService::class.java))
    }

    private fun canImportAuthentication(): Boolean {
        if (TeplayBootstrap.importing) { toast(getString(UiR.string.ui_importing_authentication_resources_please_wait)); return false }
        if (CarPlayBackgroundSession.hasSession()) { toast(getString(UiR.string.ui_disconnect_the_iphone_before_importing_authentication_resources)); return false }
        return true
    }

    private fun launchAuthenticationPicker(launch: () -> Unit) {
        runCatching(launch).onFailure {
            selectedPrivateKey = null
            toast(getString(UiR.string.ui_could_not_open_the_file_picker_enable_the_system))
        }
    }

    private fun handleAuthenticationIntent(incoming: Intent): Boolean {
        if (incoming.action != Intent.ACTION_SEND && incoming.action != Intent.ACTION_VIEW) return false
        selectTab(TeplayTab.SETTINGS)
        settingsModel.open(SettingsCategory.AUTHENTICATION)
        val uri = AuthenticationImportIntents.apk(incoming)
        if (uri == null) { toast(getString(UiR.string.ui_could_not_read_apk_import_it_using_the_file)); return true }
        if (!canImportAuthentication()) return true
        settingsDialogs.confirm(getString(UiR.string.ui_import_authentication_resources_from_this_apk), getString(UiR.string.ui_teplay_reads_only_the_two_authentication_resources_from_the)) {
            authenticationImport.import(apk = uri)
        }
        return true
    }

    private fun setTeslaHttpEnabled(enabled: Boolean) {
        if (enabled && TeslaHttpCompatibility.config(this).mode == TeslaHttpMode.VPN) {
            if (awaitingTeslaVpnConsent) return
            try {
                val consent = CarPlayVpnService.prepare(this)
                if (consent != null) {
                    awaitingTeslaVpnConsent = true
                    teslaVpnConsent.launch(consent)
                    render()
                    return
                }
            } catch (error: Exception) {
                awaitingTeslaVpnConsent = false
                toast(getString(UiR.string.error_vpn_permission_request, error.userMessage(this)))
                render()
                return
            }
        }
        applyTeslaHttpEnabled(enabled)
    }

    private fun applyTeslaHttpEnabled(enabled: Boolean) {
        TeslaHttpCompatibility.save(this, TeslaHttpCompatibility.config(this).copy(enabled = enabled))
        if (!WebSession.running) startWebServiceIfReady()
        handler.post { render() }
    }

    // The car hotspot link needs the hotspot on; teplay only checks it (turning it on needs ADB-only permission).
    private fun carHotspotOff(): Boolean =
        AirPlayPersistence.loadWirelessHotspotMode(this) == WirelessHotspotMode.MANUAL &&
            com.shilapi.xcertplay.network.CarHotspotStatus.isEnabled(this) == false

    private fun carHotspotOffDialog() {
        dialogs.message(
            getString(UiR.string.ui_hotspot_is_off),
            getString(UiR.string.hotspot_enable_message, AirPlayPersistence.loadManualHotspotSsid(this)),
            listOf(
                TeplayDialogs.Action(getString(UiR.string.ui_open_system_settings), ::openCarWifiSettings),
                TeplayDialogs.Action(getString(UiR.string.ui_connect)) { connect(true) },
            ),
        )
    }

    private fun bluetoothOffDialog() {
        dialogs.message(
            getString(UiR.string.ui_turn_on_bluetooth),
            getString(UiR.string.ui_turn_on_bluetooth_on_this_android_device_and_pair),
            listOf(
                TeplayDialogs.Action(getString(UiR.string.ui_open_bluetooth_settings)) {
                    openSystem(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                },
                TeplayDialogs.Action(getString(UiR.string.ui_connect)) { connect(true) },
            ),
        )
    }

    private fun openCarWifiSettings() {
        val hotspot = Intent("com.android.settings.WIFI_TETHER_SETTINGS")
        val target = packageManager.resolveActivity(hotspot, 0)?.activityInfo?.packageName
        if (target == null) {
            openSystem(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            return
        }
        if (target == "com.byd.carsettings") {
            runCatching { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) }
        }
        if (runCatching { startActivity(hotspot) }.isSuccess) return
        openSystem(Intent(Settings.ACTION_WIRELESS_SETTINGS))
    }

    private fun readCertificateFile(uri: Uri): ByteArray = contentResolver.openInputStream(uri)?.use(LanTls::readImport)
        ?: error(getString(UiR.string.ui_could_not_open_the_selected_file))

    private fun configureWeb(success: String, action: () -> String?) {
        if (webBusy) { toast(getString(UiR.string.ui_updating_settings_please_wait)); return }
        webBusy = true
        render()
        Thread({
            val failure = runCatching(action).getOrElse { getString(UiR.string.error_web_settings_update, it.userMessage(this)) }
            runOnUiThread {
                webBusy = false
                if (!isFinishing && !isDestroyed) { toast(failure ?: success); render() }
            }
        }, "web-configure").start()
    }

    private fun choosePkcs12Identity(uri: Uri, password: CharArray) {
        if (webBusy) { password.fill('\u0000'); toast(getString(UiR.string.ui_updating_https_please_wait)); return }
        webBusy = true
        Thread({
            var bytes: ByteArray? = null
            val result = runCatching {
                readCertificateFile(uri).also { bytes = it }.let { LanTls.pkcs12Aliases(it, password) }
            }
            runOnUiThread {
                webBusy = false
                fun clear() { bytes?.fill(0); password.fill('\u0000') }
                if (isFinishing || isDestroyed) { clear(); return@runOnUiThread }
                result.onFailure { clear(); toast(getString(UiR.string.ui_could_not_read_pkcs_12_check_the_file_and)) }
                    .onSuccess { aliases ->
                        val choose = { alias: String ->
                            textInput(getString(UiR.string.ui_private_key_password_leave_blank_to_use_file_password), "", true, onCancel = ::clear) { value ->
                                val keyPassword = if (value.isEmpty()) password.copyOf() else value.toCharArray()
                                configureWeb(getString(UiR.string.ui_pkcs_12_certificate_imported_reconnect_your_browser)) {
                                    try { LanTls.preparePkcs12(bytes!!, password, alias, keyPassword).use { WebSession.installCertificate(this, it) } }
                                    finally { clear(); keyPassword.fill('\u0000') }
                                }
                            }
                        }
                        if (aliases.size == 1) choose(aliases.single())
                        else settingsDialogs.select(getString(UiR.string.ui_choose_a_pkcs_12_private_key_entry), aliases, ::clear) { index -> choose(aliases[index]) }
                    }
            }
        }, "https-pkcs12-read").start()
    }

    private fun textInput(title: String, current: String, secret: Boolean, preserveWhitespace: Boolean = false,
        onCancel: () -> Unit = {}, save: (String) -> Unit) {
        settingsDialogs.input(title, current, secret, preserveWhitespace, onCancel, save)
    }

    private fun connect(wireless: Boolean) {
        refreshUiState()
        refreshAuthentication()
        if (setupError != null) { toast(setupError!!); return }
        if (wireless && carHotspotOff()) { carHotspotOffDialog(); return }
        if (wireless) {
            when (TeplayBluetooth.isEnabled(this)) {
                false -> { bluetoothOffDialog(); return }
                null -> {
                    pendingBluetoothCheck = wireless
                    bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    return
                }
                true -> Unit
            }
        }
        if (wireless && TeplayPreferences.phoneAddress(this) == null) {
            pendingWireless = true; choosePhone(); return
        }
        val preferences = getSharedPreferences("teplay", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !preferences.getBoolean("notification_asked", false)) {
            preferences.edit().putBoolean("notification_asked", true).apply()
            notificationTransport = wireless
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        val open = {
            AirPlayPersistence.saveWirelessEnabled(this, wireless)
            openProjection()
        }
        if (projectionSessions.hasSession()) projectionSessions.stop().whenComplete { _, failure -> runOnUiThread {
            if (failure == null) open()
            else toast(getString(UiR.string.projection_failed, projectionFailure(failure).message(this@TeplayActivity)))
        } } else open()
    }

    private fun handleUsbConnectionIntent(launch: Intent): Boolean {
        if (launch.action != "android.hardware.usb.action.USB_DEVICE_ATTACHED") return false
        // Route USB attachment through the console so the dialog always has a real backdrop,
        // and carry the page so onResume's optional auto-connect does not start a second session.
        launch.action = null
        launch.putExtra("page", tab.id)
        refreshAuthentication()
        if (setupError != null) {
            selectTab(TeplayTab.SETTINGS)
            settingsModel.open(SettingsCategory.AUTHENTICATION)
        } else if (!CarPlayBackgroundSession.hasSession() || AirPlayPersistence.loadWirelessEnabled(this)) {
            connect(false)
        }
        return true
    }

    private fun openProjection() {
        // A user-initiated (re)connection re-arms the one-shot auto-open gate.
        CarPlayBackgroundSession.phoneDisplayConsumed = false
        startActivity(Intent(this, CarPlayHostActivity::class.java)
            .putExtra("return_page", tab.id)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        overridePendingTransition(0, 0)
    }

    private fun choosePhone() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT); return
        }
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        val settings = TeplayDialogs.Action(getString(UiR.string.ui_open_bluetooth_settings)) { openSystem(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        if (adapter == null || !adapter.isEnabled) {
            dialogs.message(getString(UiR.string.ui_turn_on_bluetooth), getString(UiR.string.ui_turn_on_bluetooth_on_this_android_device_and_pair), listOf(settings)); return
        }
        val devices = try {
            adapter.bondedDevices.map { it.address to (it.name ?: getString(UiR.string.ui_paired_device)) }
                .sortedBy { it.second }
        } catch (_: SecurityException) {
            dialogs.message(getString(UiR.string.ui_open_bluetooth_settings), getString(UiR.string.ui_pair_this_android_device_in_settings_bluetooth_on_your), listOf(settings)); return
        }
        if (devices.isEmpty()) {
            dialogs.message(getString(UiR.string.ui_pair_your_iphone_first), getString(UiR.string.ui_pair_this_android_device_in_settings_bluetooth_on_your), listOf(settings)); return
        }
        dialogs.choices(getString(UiR.string.ui_choose_iphone), devices.map { device ->
            val name = device.second
            if (devices.count { it.second == name } > 1) "$name · ${device.first.takeLast(5)}" else name
        }, extra = TeplayDialogs.Action(getString(UiR.string.ui_pair_another_device), settings.run), onCancel = { pendingWireless = false }) { index ->
            val device = devices[index]
            TeplayPreferences.savePhone(this, device.first, device.second)
            val start = pendingWireless; pendingWireless = false
            render()
            if (start) connect(true)
        }
    }

    private fun wirelessHelp() {
        dialogs.message(getString(UiR.string.ui_wireless_connection_help), getString(UiR.string.ui_pair_the_iphone_with_this_device_over_bluetooth_keep), listOf(
            TeplayDialogs.Action(getString(UiR.string.ui_ok)) {},
            TeplayDialogs.Action(getString(UiR.string.ui_reset_carplay_wi_fi), ::confirmWirelessReset),
        ))
    }

    private fun handleWirelessRecovery() {
        if (intent.getStringExtra("page") != "wireless-recovery") return
        intent.removeExtra("page")
        selectTab(TeplayTab.CARPLAY)
        confirmWirelessReset()
    }

    private fun confirmWirelessReset() {
        dialogs.message(getString(UiR.string.ui_reset_carplay_wi_fi_2), getString(UiR.string.ui_this_ends_the_current_wi_fi_direct_connection_including), listOf(
            TeplayDialogs.Action(getString(UiR.string.ui_reset_and_connect)) { CarPlayBackgroundSession.stop { runOnUiThread { resetWirelessGroup() } } },
        ))
    }

    private fun resetWirelessGroup() {
        val manager = getSystemService(android.net.wifi.p2p.WifiP2pManager::class.java)
        if (manager == null) { toast(getString(UiR.string.ui_this_device_does_not_support_wi_fi_direct)); return }
        val channel = manager.initialize(this, mainLooper, null)
        try {
            manager.requestGroupInfo(channel) { group ->
                if (group == null) { channel.close(); connect(true); return@requestGroupInfo }
                manager.removeGroup(channel, object : android.net.wifi.p2p.WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        val deadline = android.os.SystemClock.elapsedRealtime() + 4000
                        fun waitUntilRemoved() {
                            manager.requestGroupInfo(channel) { remaining ->
                                when {
                                    remaining == null -> { channel.close(); if (!isFinishing && !isDestroyed) connect(true) }
                                    android.os.SystemClock.elapsedRealtime() >= deadline -> {
                                        channel.close(); toast(getString(UiR.string.ui_wi_fi_direct_is_still_in_use_close_other))
                                    }
                                    else -> handler.postDelayed({ waitUntilRemoved() }, 200)
                                }
                            }
                        }
                        waitUntilRemoved()
                    }
                    override fun onFailure(reason: Int) { channel.close(); toast(getString(UiR.string.ui_could_not_reset_wi_fi_direct_close_other_casting)) }
                })
            }
        } catch (_: SecurityException) {
            channel.close(); permissionHelp(getString(UiR.string.ui_wireless_connection_permissions), getString(UiR.string.ui_allow_nearby_devices_permission_first_older_android_versions_also))
        }
    }

    private fun reportFileName() = "Teplay-${SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())}.txt"

    private fun chooseReportDestination() {
        runCatching { export.launch(reportFileName()) }.onFailure {
            toast(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                getString(UiR.string.ui_could_not_open_the_save_location_try_saving_to)
                else getString(UiR.string.ui_no_file_picker_is_available_on_this_device))
        }
    }

    private fun exportDiagnostics(uri: Uri? = null) {
        if (exportInProgress) return
        exportInProgress = true
        refreshSettingsRuntime()
        val appContext = applicationContext
        val fileName = reportFileName()
        Thread({
            val result = runCatching {
                val report = buildString {
                    appendLine("teplay ${version()} · CarPlay relay diagnostic report")
                    appendLine("Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                    appendLine("Connection: ${if (AirPlayPersistence.loadWirelessEnabled(appContext)) "wireless" else "USB"}")
                    appendLine("Authentication: local CarPlay identity; no remote fallback")
                    appendLine("Saved video preference (may differ from active session): ${if (AirPlayPersistence.loadHevcEnabled(appContext)) "HEVC" else "H.264"}; ${AirPlayPersistence.loadFps(appContext)} fps")
                    appendLine("CarPlay size: ${com.shilapi.xcertplay.airplay.CarPlaySize.fromWidthMillimeters(AirPlayPersistence.loadWidthPhysicalMm(appContext)).name}")
                    appendLine("Tesla compatibility: enabled=${TeslaHttpCompatibility.config(appContext).enabled}; mode=${TeslaHttpCompatibility.config(appContext).mode}; addressConfigured=${TeslaHttpCompatibility.status.address != null}; downstreams=${TeslaHttpCompatibility.status.downstreams.joinToString()}")
                    TeslaHttpCompatibility.status.error?.let { appendLine("Tesla compatibility status: $it") }
                    appendLine("Session: ${if (CarPlayBackgroundSession.active) "active" else if (CarPlayBackgroundSession.hasSession()) "connecting" else "stopped"}")
                    appendLine("Web listener: running=${WebSession.running}; http=${WebSession.httpPort}; https=${WebSession.httpsPort}; viewer=${WebSession.hasViewer}")
                    appendLine("Board: ${Build.BOARD}; hardware: ${Build.HARDWARE}; build: ${Build.DISPLAY}")
                    appendLine()
                    appendLine("--- Last display negotiation (timestamps distinguish it from current settings) ---")
                    appendLine(DisplayDiagnosticSnapshot.report(appContext))
                    appendLine()
                    for (name in SessionLogFile.REPORT_NAMES) {
                        val file = File(appContext.filesDir, "logs/$name")
                        if (file.isFile) {
                            appendLine("--- $name ---")
                            file.useLines { lines -> lines.forEach { line -> DiagnosticRedactor.redact(line)?.let { appendLine(it) } } }
                        }
                    }
                }
                if (uri != null) DiagnosticExportStore.write(appContext.contentResolver, uri, report)
                else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    DiagnosticExportStore.saveToDownloads(appContext.contentResolver, fileName, report)
                } else error("A save location is required")
            }
            runOnUiThread {
                exportInProgress = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                refreshSettingsRuntime()
                if (result.isSuccess) {
                    dialogs.message(getString(UiR.string.ui_diagnostic_report_saved),
                        if (uri == null) "Downloads/Teplay/$fileName" else getString(UiR.string.ui_report_saved_to_the_selected_location),
                        listOf(TeplayDialogs.Action(getString(UiR.string.ui_done)) {}))
                } else {
                    dialogs.message(getString(UiR.string.ui_could_not_save_report), getString(UiR.string.ui_check_storage_space_or_choose_another_save_location),
                        listOf(TeplayDialogs.Action(getString(UiR.string.ui_choose_location), ::chooseReportDestination)))
                }
            }
        }, "teplay-export").start()
    }

    private fun permissionHelp(title: String, body: String) {
        dialogs.message(title, body, listOf(TeplayDialogs.Action(getString(UiR.string.ui_app_settings)) {
            openSystem(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }))
    }

    private fun openSystem(intent: Intent) {
        runCatching { startActivity(intent) }.onFailure { toast(getString(UiR.string.ui_open_this_option_in_the_device_s_system_settings)) }
    }

    private fun toast(message: String) { lifecycleScope.launch { snackbar.showSnackbar(message) } }
    private fun version() = packageManager.getPackageInfo(packageName, 0).versionName ?: "0.1.0"
}
