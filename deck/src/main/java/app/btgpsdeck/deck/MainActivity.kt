package app.btgpsdeck.deck

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Color.TRANSPARENT
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.btgpsdeck.core.Light
import app.btgpsdeck.core.SignalState
import app.btgpsdeck.deck.apps.AppsScreen
import app.btgpsdeck.deck.apps.InstalledApp
import app.btgpsdeck.deck.apps.installedApps
import app.btgpsdeck.deck.apps.start
import app.btgpsdeck.deck.link.PhoneChoice
import app.btgpsdeck.deck.link.PositionSource
import app.btgpsdeck.deck.music.Levels
import app.btgpsdeck.deck.music.MusicAccess
import app.btgpsdeck.deck.music.PlayerScreen
import app.btgpsdeck.deck.music.Reach
import app.btgpsdeck.deck.music.SoundRemote
import app.btgpsdeck.deck.music.Source
import app.btgpsdeck.deck.music.Station
import app.btgpsdeck.deck.music.nameOfApp
import app.btgpsdeck.deck.music.playerPackages
import app.btgpsdeck.deck.places.OrganicMaps
import app.btgpsdeck.deck.places.PlacesScreen
import app.btgpsdeck.deck.places.SavedPlaces
import app.btgpsdeck.deck.setup.SetupScreen
import app.btgpsdeck.deck.setup.hasVoice
import app.btgpsdeck.deck.setup.missingSettings
import app.btgpsdeck.deck.setup.settingsPage
import app.btgpsdeck.deck.ui.Bars
import app.btgpsdeck.deck.ui.BigButton
import app.btgpsdeck.deck.ui.DAY
import app.btgpsdeck.deck.ui.DeckActions
import app.btgpsdeck.deck.ui.DeckScreen
import app.btgpsdeck.deck.ui.EverythingScreen
import app.btgpsdeck.deck.ui.Label
import app.btgpsdeck.deck.ui.LocalDeckColors
import app.btgpsdeck.deck.ui.MusicScreen
import app.btgpsdeck.deck.ui.NIGHT
import app.btgpsdeck.deck.ui.Now
import app.btgpsdeck.deck.ui.ParkingScreen
import app.btgpsdeck.deck.ui.RadioActions
import app.btgpsdeck.deck.ui.RadioScreen
import app.btgpsdeck.deck.ui.areaOf
import app.btgpsdeck.deck.ui.rememberNow
import app.btgpsdeck.deck.ui.rememberOutlook
import app.btgpsdeck.deck.ui.speedText
import app.btgpsdeck.deck.ui.withoutMovement
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Longer than a healthy phone needs to answer at the start of a drive. */
private const val SCREEN_WAITS_MS = 2 * 60_000L

/** The deck screen, and the screens around it that prepare a drive. */
class MainActivity : ComponentActivity() {
    private val choice by lazy { PhoneChoice(this) }
    private val map: MapLauncher by lazy { OrganicMaps(this) }
    private val store: PlaceStore by lazy { SavedPlaces(this, background) }
    private val sound by lazy { SoundRemote(this, lifecycleScope) }
    private val remote get() = sound.music
    private val levels by lazy { Levels(this) }
    private var startingMusic: Job? = null

    /** The chosen phone, asked for once in [connectOrAsk] and not again by everything that wants to know. */
    private var chosenSource: PositionSource? = null
    private var isSourceKnown = false

    /** The apps are looked up once for all visits to their screen, until a package changes or the deck is left. */
    private var installed: List<InstalledApp>? = null
    private var packages by mutableIntStateOf(0)
    private val onPackages = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            installed = null
            packages++
        }
    }
    private var startingRadio: Job? = null
    private var screen by mutableStateOf(Screen.STATUS)

    /** Goes up whenever the user comes back from another screen. */
    private var visit by mutableIntStateOf(0)

    /** Goes up even after a dialog or the notification shade, where settings can change too. */
    private var look by mutableIntStateOf(0)

    /** The bridge ends when the car is parked. If the deck is still on the screen, the next drive needs no tap. */
    private val onPower = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (mayUseBluetooth() && isPhoneChosen()) DeckLinkService.start(context)
        }
    }

    private val askForPermissions = registerForActivityResult(RequestMultiplePermissions()) { connectOrAsk() }

    private enum class Screen(val isForDriving: Boolean = false) {
        STATUS(isForDriving = true), EVERYTHING(isForDriving = true), APPS(isForDriving = true), MUSIC(isForDriving = true),
        RADIO(isForDriving = true),
        NEEDS_PERMISSION, SETUP, CHOOSE_PHONE, CHOOSE_PLAYER, CHOOSE_RADIO, PLACES,
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openSetupIfAsked(intent)
        logTablet()
        val initial = DeckLinkService.state.value
        val initialState = initial.withoutMovement()
        val initialArea = initial.lastFix?.let(::areaOf)
        val initialSpeed = speedOf(initial)
        setContent {
            // Out here, so that no screen starts with an empty list and fills up a moment later.
            val places by store.places.collectAsStateWithLifecycle(emptyList())
            // A position comes every second. Nothing in here is composed again for it: what the screens show of it comes
            // by [speed] and where it is read, and the rest of the state is the same from one position to the next.
            val state by remember { DeckLinkService.state.map { it.withoutMovement() }.distinctUntilChanged() }
                .collectAsStateWithLifecycle(initialState)
            val area by remember { DeckLinkService.state.map { it.lastFix?.let(::areaOf) }.distinctUntilChanged() }
                .collectAsStateWithLifecycle(initialArea)
            val speedState = remember { DeckLinkService.state.map(::speedOf).distinctUntilChanged() }
                .collectAsStateWithLifecycle(initialSpeed)
            val speed = remember(speedState) { { speedState.value } }
            val now = rememberNow(area)
            val colors = if (now.sun.light == Light.NIGHT) NIGHT else DAY
            // After every look too, as a dialog can bring the bars back.
            LaunchedEffect(colors, screen.isForDriving, look) { arrangeBars(colors.dark, hidden = screen.isForDriving) }
            CompositionLocalProvider(LocalDeckColors provides colors) { Content(state, now, places, speed) }
        }
    }

    private fun speedOf(state: DeckState) = state.lastFix?.let(::speedText) ?: "--"

    /** What the design could not know about the tablet: see "Not proven until tried" there. */
    private fun logTablet() {
        val display = resources.displayMetrics
        val lowMemory = getSystemService(ActivityManager::class.java).isLowRamDevice
        val font = resources.configuration.fontScale
        val screen = "${display.widthPixels}x${display.heightPixels}, ${display.densityDpi} dpi, font $font"
        log("tablet: $screen, low memory: $lowMemory, over other apps: ${Settings.canDrawOverlays(this)}")
    }

    /** The driver gets the whole screen. Android's bars come back for a moment with a swipe from the edge. */
    private fun arrangeBars(dark: Boolean, hidden: Boolean) {
        val style = if (dark) SystemBarStyle.dark(TRANSPARENT) else SystemBarStyle.light(TRANSPARENT, TRANSPARENT)
        enableEdgeToEdge(style, style)
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hidden) bars.hide(systemBars()) else bars.show(systemBars())
    }

    /** Also runs when the user comes back from pairing or from the developer options. */
    override fun onStart() {
        super.onStart()
        DeckLinkService.deckVisible.value = true
        connectOrAsk()
        registerReceiver(onPower, IntentFilter(Intent.ACTION_POWER_CONNECTED))
        val packageChanges = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerReceiver(onPackages, packageChanges)
        sound.start()
        leaveRadioIfGone()
        levels.start()
    }

    override fun onStop() {
        unregisterReceiver(onPower)
        unregisterReceiver(onPackages)
        // Packages may change while another app is in front, and nobody tells.
        installed = null
        startingMusic?.cancel()
        startingRadio?.cancel()
        sound.stop()
        levels.stop()
        DeckLinkService.deckVisible.value = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openSetupIfAsked(intent)
        // The home button of Android, while the deck is the home app, or the one over the map.
        val home = intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == ACTION_HOME
        if (home && mayUseBluetooth() && isPhoneChosen()) screen = Screen.STATUS
    }

    /** Without an answer the driver has to open a player first, unless they went on to something else meanwhile. */
    private fun toggleMusic() {
        if (remote.music.value.starting) return
        val from = screen
        startingMusic = lifecycleScope.launch {
            if (sound.toggleMusic() || screen != from) return@launch
            val player = remote.chosen
            val page = player?.let(packageManager::getLaunchIntentForPackage)
            val text = if (page != null) {
                getString(R.string.music_not_started, nameOfApp(player))
            } else {
                screen = Screen.APPS
                getString(R.string.music_nothing)
            }
            Toast.makeText(this@MainActivity, text, Toast.LENGTH_LONG).show()
            if (page != null) open(page, R.string.cannot_open_app)
        }
    }

    private fun toggleRadio() = commandRadio { sound.toggleRadio() }

    /** An app that does not answer is opened, like a player. One that takes no keys is opened at once. */
    private fun commandRadio(command: suspend () -> Boolean) {
        val radio = sound.radio.radio.value
        if (radio == null || radio.starting) return
        if (radio.reach == Reach.OPEN) return openRadio()
        val from = screen
        startingRadio = lifecycleScope.launch {
            if (command() || leaveRadioIfGone() || screen != from) return@launch
            Toast.makeText(this@MainActivity, getString(R.string.radio_not_started, radio.name), Toast.LENGTH_LONG).show()
            openRadio()
        }
    }

    /** The screen itself says when it did not work, as the other stations are still there to be tried. */
    private fun playStation(station: Station) {
        startingRadio?.cancel()
        startingRadio = lifecycleScope.launch { if (!sound.play(station)) leaveRadioIfGone() }
    }

    private fun openRadio() {
        val page = sound.radio.chosen?.let(packageManager::getLaunchIntentForPackage)
        if (page == null) {
            if (!leaveRadioIfGone()) Toast.makeText(this, R.string.cannot_open_app, Toast.LENGTH_LONG).show()
            return
        }
        // Nobody will tell whether it is started there.
        if (sound.radio.radio.value?.playing == null) sound.openedRadio()
        open(page, R.string.cannot_open_app)
    }

    /** True: the app was removed. */
    private fun leaveRadioIfGone(): Boolean {
        if (sound.radio.radio.value != null) return false
        if (screen == Screen.RADIO) {
            screen = Screen.STATUS
            Toast.makeText(this, R.string.radio_removed, Toast.LENGTH_LONG).show()
        }
        return true
    }

    private fun openSetupIfAsked(intent: Intent) {
        if (intent.action == ACTION_SETUP) screen = Screen.SETUP
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) look++
    }

    private fun connectOrAsk() {
        when {
            !mayUseBluetooth() -> screen = Screen.NEEDS_PERMISSION
            !refreshSource() -> if (screen != Screen.CHOOSE_PHONE) screen = Screen.SETUP
            else -> {
                DeckLinkService.start(this)
                if (screen == Screen.NEEDS_PERMISSION) screen = Screen.STATUS
            }
        }
        // After the phone was asked for, as what depends on the visit reads it.
        visit++
    }

    /** Asks for the service's own source, so that a replay counts as chosen. */
    private fun isPhoneChosen() = DeckLinkService.findSource(this) != null

    /** Asks once for all that follows. True: a phone is chosen. */
    private fun refreshSource(): Boolean {
        chosenSource = DeckLinkService.findSource(this)
        isSourceKnown = true
        return chosenSource != null
    }

    private fun mayUseBluetooth() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || checkSelfPermission(BLUETOOTH_CONNECT) == PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // Only called when mayUseBluetooth.
    private fun pairedPhones(): List<BluetoothDevice> =
        getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().sortedBy { it.name }

    @Composable
    private fun Content(state: DeckState, now: Now, places: List<Place>, speed: () -> String) {
        // The service hears about Bluetooth and the mock location app while this screen is open. It asks Android a lot,
        // so not here: the last answer stays until the next one is there.
        val known by produceState<Set<SetupItem>?>(null, visit, look, state.bluetoothOff, state.sink) {
            val knownSource = isSourceKnown
            val source = chosenSource
            value = withContext(background) {
                missingSettings(this@MainActivity, if (knownSource) source else DeckLinkService.findSource(this@MainActivity))
            }
        }
        val missing = known ?: emptySet()
        val phoneChosen = SetupItem.PHONE_CHOSEN !in missing
        val back = when {
            screen == Screen.APPS -> Screen.EVERYTHING
            screen == Screen.CHOOSE_PLAYER || screen == Screen.CHOOSE_RADIO || !phoneChosen -> Screen.SETUP
            else -> Screen.STATUS
        }
        BackHandler(screen != Screen.NEEDS_PERMISSION && screen != back) { screen = back }
        // There is nothing behind the home app. Without this, Android would close it and start it again.
        BackHandler(screen == back && intent.hasCategory(Intent.CATEGORY_HOME)) {}

        if (screen.isForDriving) {
            Driving(state, now, places, missing, speed)
            return
        }
        // Not the setup with everything in order, for the moment until it is known what is not.
        if (known == null) {
            Box(Modifier.fillMaxSize().background(LocalDeckColors.current.ground))
            return
        }
        Box(Modifier.fillMaxSize().background(LocalDeckColors.current.ground).safeDrawingPadding()) {
            // Each screen starts at its top.
            key(screen) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 720.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Form(state, places, missing, done = { screen = Screen.STATUS }.takeIf { phoneChosen })
                }
            }
        }
    }

    @Composable
    private fun Driving(state: DeckState, now: Now, places: List<Place>, missing: Set<SetupItem>, speed: () -> String) {
        val tablet by DeckLinkService.tablet.collectAsStateWithLifecycle()
        // On battery the screen may sleep, and that then ends the bridge. At home on the charger nobody answers, so the
        // screen waits for the phone only for a while. Once it is dark, a phone that answers does not light it again.
        val noLink = state.signal == SignalState.NO_LINK
        val patient by produceState(true, noLink, tablet.plugged) {
            value = true
            delay(SCREEN_WAITS_MS)
            value = false
        }
        val driving = tablet.plugged && (!noLink || patient)
        val view = LocalView.current
        DisposableEffect(driving || tablet.parkSeconds != null) {
            view.keepScreenOn = driving || tablet.parkSeconds != null
            onDispose { view.keepScreenOn = false }
        }
        val actions = remember {
            DeckActions(
                openMap = { if (!map.openMap()) screen = Screen.SETUP },
                openPlace = { if (!map.openPlace(it)) screen = Screen.SETUP },
                editPlaces = { screen = Screen.PLACES },
                connect = ::connectOrAsk,
                home = { screen = Screen.STATUS },
                everything = { screen = Screen.EVERYTHING },
                apps = { screen = Screen.APPS },
                setup = { screen = Screen.SETUP },
                tabletSettings = { open(Intent(Settings.ACTION_SETTINGS)) },
                music = { screen = Screen.MUSIC },
                toggleMusic = ::toggleMusic,
                nextSong = remote::next,
                previousSong = remote::previous,
                seekSong = remote::seekTo,
                radio = RadioActions(
                    show = { screen = Screen.RADIO },
                    toggle = ::toggleRadio,
                    play = { commandRadio { sound.playRadio() } },
                    pause = sound.radio::pause,
                    next = sound.radio::next,
                    previous = sound.radio::previous,
                    tune = ::playStation,
                    open = ::openRadio,
                ),
            )
        }
        val openApp = remember { { app: InstalledApp -> open(app.start(), R.string.cannot_open_app) } }
        val keepOn = remember { { DeckLinkService.keepOn(this) } }
        val outlook = rememberOutlook(state, speed)
        val music by remote.music.collectAsStateWithLifecycle()
        val radio by sound.radio.radio.collectAsStateWithLifecycle()
        val source by sound.source.collectAsStateWithLifecycle()
        val light = now.sun.light
        val parkSeconds = tablet.parkSeconds
        when {
            parkSeconds != null -> ParkingScreen(parkSeconds, light, keepOn)
            screen == Screen.EVERYTHING -> EverythingScreen(outlook, light, places, missing, radio != null, actions)
            screen == Screen.APPS -> {
                val apps by produceState(installed, packages, visit) {
                    value = installed ?: installedApps(this@MainActivity, background).also { installed = it }
                }
                AppsScreen(apps, outlook, light, openApp, actions.home)
            }
            screen == Screen.MUSIC -> {
                val volume = levels.volume
                val brightness = levels.brightness
                val bars = remember(volume, brightness) { Bars(volume, brightness, levels::changeVolume, levels::changeBrightness) }
                MusicScreen(music, bars, outlook, light, actions)
            }
            screen == Screen.RADIO && radio != null -> {
                LaunchedEffect(visit) { sound.radio.browse() }
                radio?.let { RadioScreen(it, outlook, light, actions) }
            }
            else -> DeckScreen(outlook, tablet, now, places, music, missing.size, actions, radio.takeIf { source == Source.RADIO })
        }
    }

    /** Everything that is done while standing still. */
    @Composable
    private fun Form(state: DeckState, places: List<Place>, missing: Set<SetupItem>, done: (() -> Unit)?) {
        when (screen) {
            Screen.STATUS, Screen.EVERYTHING, Screen.APPS, Screen.MUSIC, Screen.RADIO -> Unit // For driving.
            Screen.NEEDS_PERMISSION -> {
                Label(stringResource(R.string.bluetooth_permission))
                BigButton(stringResource(R.string.allow)) {
                    askForPermissions.launch(arrayOf(BLUETOOTH_CONNECT, POST_NOTIFICATIONS))
                }
            }
            Screen.SETUP -> {
                val voice by produceState<Boolean?>(null, visit) {
                    // Loading the speech engine takes a while, so not after every look.
                    value = null
                    value = hasVoice(this@MainActivity)
                }
                val tablet by DeckLinkService.tablet.collectAsStateWithLifecycle()
                SetupScreen(
                    missing, voice,
                    phone = (if (isSourceKnown) chosenSource else DeckLinkService.findSource(this))?.name,
                    degrees = tablet.temperatureTenths?.let { Math.floorDiv(it, 10) },
                    mayNameSongs = remember(visit, look) { MusicAccess.isGranted(this) },
                    maySetBrightness = levels.brightness != null,
                    mayCoverMap = remember(visit, look) { Settings.canDrawOverlays(this) },
                    player = remote.chosen?.let(::nameOfApp),
                    radio = sound.radio.chosen?.let(::nameOfApp),
                    open = { open(it) },
                    choosePhone = { screen = Screen.CHOOSE_PHONE },
                    choosePlayer = { screen = Screen.CHOOSE_PLAYER },
                    chooseRadio = { screen = Screen.CHOOSE_RADIO },
                    shareLog = ::shareLog,
                    done = done,
                )
            }
            Screen.CHOOSE_PHONE -> ChoosePhone(remember(visit, look, state.bluetoothOff) { pairedPhones() })
            Screen.CHOOSE_PLAYER -> ChooseApp(R.string.player, R.string.player_help, R.string.player_automatic, remote.chosen) {
                sound.chooseMusic(it)
            }
            Screen.CHOOSE_RADIO -> ChooseApp(R.string.radio_app, R.string.radio_app_help, R.string.radio_none, sound.radio.chosen) {
                sound.chooseRadio(it)
            }
            Screen.PLACES -> PlacesScreen(
                places, hasFix = state.lastFix != null, here = { DeckLinkService.state.value.lastFix },
                save = { lifecycleScope.launch { store.save(it) } },
                remove = { lifecycleScope.launch { store.remove(it) } },
                back = { screen = Screen.STATUS },
            )
        }
    }

    @Composable
    private fun ChooseApp(title: Int, help: Int, none: Int, chosen: String?, choose: (String?) -> Unit) {
        // Both asked at once, and shown together: the list of the players is of no use without the apps.
        val choices by produceState<Pair<List<InstalledApp>, Set<String>>?>(null, visit) {
            value = withContext(background) { this@MainActivity.playerPackages() }.let { players -> installedApps(this@MainActivity, background) to players }
        }
        PlayerScreen(title, help, none, choices?.first, choices?.second.orEmpty(), chosen) {
            choose(it)
            screen = Screen.SETUP
        }
    }

    @SuppressLint("MissingPermission") // Only shown when mayUseBluetooth.
    @Composable
    private fun ChoosePhone(phones: List<BluetoothDevice>) {
        Label(stringResource(R.string.choose_phone), size = 32.sp)
        if (phones.isEmpty()) {
            Label(stringResource(R.string.no_paired_phone))
            BigButton(stringResource(R.string.setup_bluetooth_button)) {
                settingsPage(SetupItem.BLUETOOTH, this)?.let { open(it) }
            }
        }
        for (phone in phones) {
            val name = phone.name ?: phone.address
            BigButton(name) {
                choice.save(phone.address, name)
                screen = if (missingSettings(this).isEmpty()) Screen.STATUS else Screen.SETUP
                connectOrAsk()
            }
        }
    }

    /** A manufacturer may leave a settings page out, or keep it for its own apps. An app may just have been removed. */
    private fun open(page: Intent, problem: Int = R.string.cannot_open) {
        try {
            startActivity(page)
            return
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
        Toast.makeText(this, problem, Toast.LENGTH_LONG).show()
    }

    private fun shareLog() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, eventLog().read())
        startActivity(Intent.createChooser(send, null))
    }

    companion object {
        /** Opens the setup, whatever was on the screen before. */
        internal const val ACTION_SETUP = "app.btgpsdeck.deck.SETUP"

        /** Opens the home screen, whatever was on the screen before. */
        internal const val ACTION_HOME = "app.btgpsdeck.deck.HOME"

        /** Where Android is asked for what takes long. Tests run it in place. */
        internal var background: CoroutineDispatcher = Dispatchers.IO
    }
}
