package com.pathpulse.app

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.AndroidViewModel
import com.pathpulse.core.IntentParser
import com.pathpulse.core.SchoolLocation
import com.pathpulse.core.SchoolMap
import com.pathpulse.core.SchoolRouter
import com.pathpulse.core.SchoolSession
import com.pathpulse.core.Turn
import com.pathpulse.core.VibrationCommand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.concurrent.Executors
import com.pathpulse.core.Intent as Ask

enum class Screen { ACTIVATE, HOME, NAVIGATE, SCHOOL, WRISTBAND, SETTINGS, CONNECTIVITY }

enum class Phase(val label: String, val hint: String) {
    IDLE("Ready", "Tap the microphone and say a command, for example: Take me to the library."),
    LISTENING("Listening", "Listening. Say a command now."),
    PROCESSING("Processing", "Working out what you asked for."),
    SPEAKING("Speaking", "Reading the answer aloud. Say Repeat that to hear it again."),
}

enum class ConnAction(val label: String) {
    CONNECT_BAND("Connect"), DISCONNECT_BAND("Disconnect"), BLUETOOTH_SETTINGS("Turn on"),
    LOCATION_PERMISSION("Allow"), LOCATION_SETTINGS("Turn on"), MIC_PERMISSION("Allow"), BLUETOOTH_PERMISSION("Allow"),
    VOICE_SETTINGS("Fix"), MAP_HELP("Help"),
}

data class ConnItem(val title: String, val state: String, val ok: Boolean, val action: ConnAction? = null)

data class SchoolUi(
    val destination: String,
    val checkpoints: List<String>,
    val confirmed: Int,
    val instruction: String,
    val turn: Turn,
    val arrived: Boolean,
)

data class UiState(
    val screen: Screen,
    val phase: Phase = Phase.IDLE,
    val recognised: String = "",
    val reply: String = "",
    val band: BandState = BandState.DISCONNECTED,
    val settings: AppSettings = AppSettings(),
    val school: SchoolUi? = null,
    val schoolStart: String = "",
    val schoolMapName: String = "",
    val schoolPlaces: List<SchoolLocation> = emptyList(),
    val conn: List<ConnItem> = emptyList(),
    val found: List<FoundDevice> = emptyList(),
    val savedBands: List<SavedBand> = emptyList(),
    val bandNote: String = "",
    val mapConfigured: Boolean = false,
)

class AssistantViewModel(app: Application) : AndroidViewModel(app) {

    private sealed interface Pending {
        data class SchoolTo(val place: SchoolLocation) : Pending
        data object ResetSettings : Pending
        data class PickBand(val choices: List<FoundDevice>) : Pending
    }

    private val ctx: Context = app.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val background = Executors.newSingleThreadExecutor()
    private val store = SettingsStore(ctx)

    private val schoolMap: SchoolMap = loadSchoolMap()
    private val router = SchoolRouter(schoolMap)
    private var session: SchoolSession? = null
    private var schoolStartId: String = store.schoolStart?.takeIf { id -> schoolMap.locations.any { it.id == id } }
        ?: (schoolMap.locations.firstOrNull { it.type == "entrance" } ?: schoolMap.locations.first()).id

    private var pending: Pending? = null
    private var lastReply = ""
    private var relistenAfterSpeech = false
    private var triedOnline = false
    private var reconnecting = false
    private var reconnectTries = 0
    private var triedSaved = false
    private var matchSeen = false

    /** Set by the activity. Asks Android for permissions and reports whether all were granted. */
    var permissionRequester: ((Array<String>, (Boolean) -> Unit) -> Unit)? = null

    /** Set by the activity. Opens a system settings screen by its action name. */
    var systemSettingsOpener: ((String) -> Unit)? = null

    private val _ui = MutableStateFlow(
        UiState(
            screen = if (store.onboarded) Screen.HOME else Screen.ACTIVATE,
            settings = store.load(),
            schoolStart = placeName(schoolStartId),
            schoolMapName = schoolMap.name,
            schoolPlaces = schoolMap.locations.filter { it.type != "hallway" && it.type != "checkpoint" },
            mapConfigured = BuildConfig.MAPBOX_ACCESS_TOKEN.isNotBlank(),
            savedBands = store.bands,
            reply = "Welcome to Path Pulse. What would you like to do?",
        )
    )
    val ui: StateFlow<UiState> = _ui

    private val speaker = Speaker(ctx, onStart = { setPhase(Phase.SPEAKING) }, onDone = { onSpeechDone() })
    private val listener = Listener(ctx, onResult = { onHeard(it) }, onError = { onListenError(it) })
    private val band = WristbandManager(
        ctx,
        onState = { s -> _ui.update { it.copy(band = s) }; refreshConnectivity() },
        onEvent = { onBandEvent(it) },
        onDevices = { list -> onDevicesFound(list) },
    )

    private val settings: AppSettings get() = _ui.value.settings

    // ---------- Screens ----------

    fun open(screen: Screen) {
        _ui.update { it.copy(screen = screen) }
        if (screen == Screen.CONNECTIVITY) refreshConnectivity()
    }

    // ---------- Speaking and listening ----------

    private fun setPhase(p: Phase) = _ui.update { it.copy(phase = p) }

    /** Shows and speaks a reply. Route guidance respects the voice guidance setting; answers are always spoken. */
    private fun say(text: String, guidance: Boolean = false) {
        lastReply = text
        _ui.update { it.copy(reply = text) }
        if (guidance && !settings.on(Toggle.VOICE_GUIDANCE)) {
            setPhase(Phase.IDLE)
            return
        }
        speaker.speak(text, settings.volume, settings.rate)
    }

    private fun onSpeechDone() {
        setPhase(Phase.IDLE)
        if (relistenAfterSpeech && settings.on(Toggle.HANDS_FREE) && has(Manifest.permission.RECORD_AUDIO)) {
            relistenAfterSpeech = false
            beginListening()
        }
    }

    fun micTapped() {
        if (_ui.value.phase == Phase.LISTENING) {
            listener.stop()
            setPhase(Phase.IDLE)
            return
        }
        startListening()
    }

    private fun startListening() {
        if (!listener.available) {
            say("Voice recognition is not available on this phone. You can type a command or use the buttons.")
            return
        }
        withPermissions(arrayOf(Manifest.permission.RECORD_AUDIO)) { granted ->
            if (granted) beginListening()
            else say("I can't hear you because microphone permission is off. You can allow it in the Connectivity screen.")
        }
    }

    private fun beginListening() {
        speaker.stop()
        triedOnline = !settings.on(Toggle.ON_DEVICE_SPEECH)
        if (settings.on(Toggle.SOUND_CUES)) playCue()
        setPhase(Phase.LISTENING)
        listener.start(preferOffline = settings.on(Toggle.ON_DEVICE_SPEECH))
    }

    private fun playCue() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 50)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            main.postDelayed({ tone.release() }, 400)
        } catch (_: Exception) {
        }
    }

    private fun onHeard(text: String) {
        relistenAfterSpeech = true
        handleText(text)
    }

    private fun onListenError(code: Int) {
        relistenAfterSpeech = false
        val soft = code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        if (!soft && !triedOnline && code != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            // On-device recognition is not available for this language on some phones. Try once more online.
            triedOnline = true
            listener.start(preferOffline = false)
            return
        }
        setPhase(Phase.IDLE)
        when {
            soft -> say("Sorry, I didn't catch that. Tap the microphone to try again.")
            code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                say("I can't hear you because microphone permission is off.")
            code == SpeechRecognizer.ERROR_NETWORK || code == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                say("Voice recognition needs an internet connection on this phone, and I could not reach it.")
            else -> say("Voice recognition had a problem. Please try again.")
        }
    }

    /** Entry point for typed commands and shortcut buttons. */
    fun handleText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        _ui.update { it.copy(recognised = trimmed, phase = Phase.PROCESSING) }
        handle(IntentParser.parse(trimmed))
    }

    // ---------- First run ----------

    private fun setupPermissions(withMic: Boolean): Array<String> {
        val list = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (withMic) list.add(0, Manifest.permission.RECORD_AUDIO)
        list.addAll(bluetoothPermissions())
        return list.distinct().toTypedArray()
    }

    /** After the permission prompts: says what is still missing and asks Android to turn Bluetooth on. */
    private fun setupNotes(withMic: Boolean): String {
        val notes = StringBuilder()
        if (withMic && !has(Manifest.permission.RECORD_AUDIO)) {
            notes.append(" Microphone permission is off, so I cannot hear you yet. Tap the microphone when you want to allow it.")
        }
        val locationAllowed = has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (!locationAllowed) notes.append(" Location permission is off, so I cannot tell you where you are.")
        else if (!LocationManagerCompat.isLocationEnabled(lm)) notes.append(" Location is turned off on this phone. You can turn it on from the Connectivity screen.")
        val adapter = band.adapter
        if (!has(bluetoothPermissions())) notes.append(" Bluetooth permission is off, so I cannot connect a wristband yet.")
        else if (adapter != null && !adapter.isEnabled) {
            systemSettingsOpener?.invoke(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)
            notes.append(" Bluetooth is turned off. I have asked Android to turn it on.")
        }
        return notes.toString()
    }

    fun activateVoice() {
        withPermissions(setupPermissions(withMic = true)) {
            store.onboarded = true
            open(Screen.HOME)
            say(WELCOME + setupNotes(withMic = true))
        }
    }

    fun continueWithoutVoice() {
        withPermissions(setupPermissions(withMic = false)) {
            store.onboarded = true
            open(Screen.HOME)
            say("Welcome to Path Pulse. Voice commands are off for now. Tap the microphone at any time to turn them on." + setupNotes(withMic = false))
        }
    }

    fun replayWelcome() = say("$WELCOME $SAFETY")

    // ---------- Commands ----------

    private fun handle(ask: Ask) {
        val waiting = pending
        if (ask != Ask.Yes && ask != Ask.No) pending = null
        when (ask) {
            is Ask.NavigateTo -> navigateTo(ask.destination)
            is Ask.FindNearest -> say(outdoorUnavailable())
            is Ask.PickOption -> {
                val choice = (waiting as? Pending.PickBand)?.choices?.getOrNull(ask.index)
                if (choice != null) pickDevice(choice.address) else say("There is no list to choose from at the moment.")
            }
            Ask.AnotherOption -> say("There is no list to choose from at the moment.")
            Ask.Yes -> {
                pending = null
                when (waiting) {
                    is Pending.SchoolTo -> startSchoolRoute(waiting.place)
                    Pending.ResetSettings -> resetSettings()
                    is Pending.PickBand -> waiting.choices.firstOrNull()?.let { pickDevice(it.address) }
                    null -> say("Okay. What would you like to do?")
                }
            }
            Ask.No -> {
                pending = null
                say("Okay.")
            }
            Ask.WhereAmI -> whereAmI()
            Ask.OpenNavigation -> {
                open(Screen.NAVIGATE)
                say("Navigation is open. " + outdoorUnavailable())
            }
            Ask.StartNavigation, Ask.ResumeNavigation, Ask.Repeat -> {
                val step = session?.currentStep
                when {
                    ask == Ask.Repeat && step == null -> say(lastReply.ifBlank { "There is nothing to repeat yet." })
                    step != null -> say(step.instruction, guidance = ask != Ask.Repeat)
                    session?.arrived == true -> say("You have already arrived at ${session?.route?.destination?.name}.")
                    else -> say("There is no route yet. Tell me where you want to go.")
                }
            }
            Ask.PauseNavigation -> say(
                if (session != null) "School navigation waits for you. Say next checkpoint when you are ready."
                else "There is no active route to pause."
            )
            Ask.StopNavigation, Ask.StopSchool -> stopSchool()
            Ask.DistanceToDestination, Ask.DistanceToNextTurn -> distance(ask == Ask.DistanceToNextTurn)
            Ask.TimeToDestination -> say(
                if (session != null) "I can't estimate time indoors. " + remainingText()
                else "There is no active route."
            )
            Ask.ConnectWristband -> {
                open(Screen.WRISTBAND)
                connectBand()
            }
            Ask.DisconnectWristband -> disconnectBand()
            Ask.WristbandStatus -> say(
                when (band.state) {
                    BandState.CONNECTED -> "Yes, your wristband is connected."
                    BandState.SCANNING, BandState.CONNECTING -> "I am still trying to connect to your wristband."
                    BandState.DISCONNECTED -> "No, your wristband is not connected."
                }
            )
            Ask.TestLeft -> testSignal(VibrationCommand.LEFT)
            Ask.TestRight -> testSignal(VibrationCommand.RIGHT)
            Ask.SpeakLouder -> changeVolume(0.2f)
            Ask.SpeakQuieter -> changeVolume(-0.2f)
            Ask.SpeakSlower -> changeRate(-0.15f)
            Ask.SpeakFaster -> changeRate(0.15f)
            Ask.VoiceGuidanceOff -> {
                setToggle(Toggle.VOICE_GUIDANCE, false, announce = false)
                say("Voice guidance is off. I will still answer your questions.")
            }
            Ask.VoiceGuidanceOn -> {
                setToggle(Toggle.VOICE_GUIDANCE, true, announce = false)
                say("Voice guidance is on.")
            }
            Ask.OpenSchool -> openSchool()
            Ask.NextCheckpoint -> nextCheckpoint()
            Ask.GoHome -> {
                open(Screen.HOME)
                say("You are on the home screen.")
            }
            Ask.OpenSettings -> {
                open(Screen.SETTINGS)
                say("Settings are open.")
            }
            Ask.CheckConnections -> {
                open(Screen.CONNECTIVITY)
                readConnections()
            }
            Ask.Help -> say(
                "I can guide you inside the school, connect and test your wristband, tell you where you are, " +
                    "and change voice settings. Try saying: open school navigation, take me to the library, " +
                    "connect my wristband, or speak slower. $SAFETY"
            )
            Ask.StopListening -> {
                relistenAfterSpeech = false
                listener.stop()
                _ui.update { it.copy(reply = "Listening is off. Tap the microphone when you need me.", phase = Phase.IDLE) }
            }
            Ask.Greeting -> say("Hello. What would you like to do?")
            Ask.Unknown -> say("Sorry, I didn't understand that. Could you please say it again?")
        }
    }

    private fun outdoorUnavailable(): String =
        if (!_ui.value.mapConfigured) {
            "Outdoor maps and routes are not available yet because the map service is not configured. " +
                "A Mapbox access token is needed. School navigation works now."
        } else {
            "Outdoor search and routes are not built yet in this version. School navigation works now."
        }

    private fun navigateTo(destination: String) {
        val place = router.findLocation(destination)
        val inSchool = _ui.value.screen == Screen.SCHOOL || session != null
        when {
            place != null && inSchool -> startSchoolRoute(place)
            place != null -> {
                pending = Pending.SchoolTo(place)
                say("I found ${place.name} on the school map. Would you like school navigation there?")
            }
            inSchool -> say("I couldn't find $destination on the school map. Please say the name again.")
            else -> say("I couldn't find $destination on the school map. " + outdoorUnavailable())
        }
    }

    // ---------- Where am I ----------

    private fun whereAmI() {
        val s = session
        if (s != null || _ui.value.screen == Screen.SCHOOL) {
            say("Your last confirmed checkpoint is ${s?.lastConfirmed?.name ?: placeName(schoolStartId)}. " +
                "Indoors I only know the checkpoints you confirm.")
            return
        }
        withPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), needAll = false) { granted ->
            if (!granted) {
                say("I can't check your location because location permission is off.")
                return@withPermissions
            }
            locate()
        }
    }

    @Suppress("MissingPermission")
    private fun locate() {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (!LocationManagerCompat.isLocationEnabled(lm)) {
            say("I can't check your location because location is turned off on this phone.")
            return
        }
        val provider = when {
            has(Manifest.permission.ACCESS_FINE_LOCATION) && lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> LocationManager.GPS_PROVIDER
        }
        say("I will check your current location.")
        var answered = false
        val timeout = Runnable {
            if (!answered) {
                answered = true
                say("I couldn't get a location fix. Please try again where the sky is more open.")
            }
        }
        main.postDelayed(timeout, 20_000)
        try {
            LocationManagerCompat.getCurrentLocation(lm, provider, null as android.os.CancellationSignal?, ContextCompat.getMainExecutor(ctx)) { location ->
                if (answered) return@getCurrentLocation
                answered = true
                main.removeCallbacks(timeout)
                if (location == null) {
                    say("I couldn't get a location fix. Please try again where the sky is more open.")
                    return@getCurrentLocation
                }
                background.execute {
                    val name = try {
                        @Suppress("DEPRECATION")
                        Geocoder(ctx, Locale.getDefault()).getFromLocation(location.latitude, location.longitude, 1)
                            ?.firstOrNull()
                            ?.let { a -> listOfNotNull(a.thoroughfare ?: a.featureName, a.subLocality ?: a.locality).distinct().joinToString(", ") }
                    } catch (_: Exception) {
                        null
                    }
                    val accuracy = if (location.hasAccuracy()) " The position is accurate to about ${location.accuracy.toInt()} metres." else ""
                    main.post {
                        if (name.isNullOrBlank()) say("I have your position, but I could not find a street name for it.$accuracy")
                        else say("You are near $name.$accuracy")
                    }
                }
            }
        } catch (_: Exception) {
            answered = true
            main.removeCallbacks(timeout)
            say("I couldn't check your location on this phone.")
        }
    }

    // ---------- School navigation ----------

    private fun openSchool() {
        open(Screen.SCHOOL)
        val step = session?.currentStep
        if (step != null) say("School navigation is open. ${step.instruction}", guidance = true)
        else say("School navigation is open. You are starting from ${placeName(schoolStartId)}. Where would you like to go?")
    }

    fun schoolGoTo(id: String) {
        schoolMap.locations.firstOrNull { it.id == id }?.let { startSchoolRoute(it) }
    }

    fun setSchoolStart(id: String) {
        if (schoolMap.locations.none { it.id == id }) return
        schoolStartId = id
        store.schoolStart = id
        session = null
        publishSchool()
        say("Starting point set to ${placeName(id)}.")
    }

    private fun startSchoolRoute(place: SchoolLocation) {
        open(Screen.SCHOOL)
        val route = router.route(schoolStartId, place.id, stepFree = settings.on(Toggle.STEP_FREE))
        if (route == null) {
            say("I couldn't find a route from ${placeName(schoolStartId)} to ${place.name} on the school map.")
            return
        }
        if (route.steps.isEmpty()) {
            say("You are already at ${place.name}.")
            return
        }
        val s = SchoolSession(route)
        session = s
        publishSchool()
        val first = route.steps.first()
        signalTurn(first.turn)
        val count = route.steps.size
        say(
            "Route to ${place.name}, with $count ${if (count == 1) "checkpoint" else "checkpoints"}. " +
                "${first.instruction} Say next checkpoint when you reach ${first.to.name}.",
            guidance = true,
        )
    }

    fun nextCheckpoint() {
        val s = session
        if (s == null) {
            say("There is no school route yet. Tell me where you want to go.")
            return
        }
        if (s.arrived) {
            say("You have already arrived at ${s.route.destination.name}.")
            return
        }
        val next = s.confirmCheckpoint()
        schoolStartId = s.lastConfirmed.id
        store.schoolStart = schoolStartId
        publishSchool()
        if (next == null) {
            signal(VibrationCommand.ARRIVED)
            say("You have arrived at ${s.route.destination.name}.", guidance = true)
        } else {
            signalTurn(next.turn)
            say("${s.lastConfirmed.name} confirmed. ${next.instruction}", guidance = true)
        }
    }

    fun repeatSchool() {
        val step = session?.currentStep
        say(step?.instruction ?: lastReply.ifBlank { "There is nothing to repeat yet." })
    }

    fun stopSchool() {
        if (session == null) {
            say("There is no active route.")
            return
        }
        session = null
        publishSchool()
        signal(VibrationCommand.STOP)
        say("Navigation has stopped. Your wristband is no longer receiving turn instructions.")
    }

    fun clearSchoolRoute() {
        session = null
        publishSchool()
    }

    private fun remainingText(): String {
        val s = session ?: return ""
        val left = s.route.steps.drop(s.confirmed)
        if (left.isEmpty()) return "You have arrived."
        return "There ${if (left.size == 1) "is 1 checkpoint" else "are ${left.size} checkpoints"} left, about ${left.sumOf { it.steps }} steps."
    }

    private fun distance(nextTurn: Boolean) {
        val s = session
        val step = s?.currentStep
        when {
            s == null -> say("There is no active route.")
            step == null -> say("You have arrived.")
            nextTurn -> say("The next checkpoint, ${step.to.name}, is about ${step.steps} steps away. Step counts come from the school map and are approximate.")
            else -> say(remainingText() + " Step counts come from the school map and are approximate.")
        }
    }

    private fun publishSchool() {
        val s = session
        val school = s?.let {
            val step = it.currentStep
            SchoolUi(
                destination = it.route.destination.name,
                checkpoints = listOf(it.route.start.name) + it.route.steps.map { st -> st.to.name },
                confirmed = it.confirmed,
                instruction = step?.instruction ?: "You have arrived at ${it.route.destination.name}.",
                turn = step?.turn ?: Turn.STRAIGHT,
                arrived = it.arrived,
            )
        }
        _ui.update { it.copy(school = school, schoolStart = placeName(schoolStartId)) }
    }

    private fun placeName(id: String): String = schoolMap.locations.firstOrNull { it.id == id }?.name ?: id

    private fun loadSchoolMap(): SchoolMap {
        // A map imported by staff replaces the demonstration map.
        val custom = java.io.File(ctx.filesDir, "school_map.json")
        if (custom.exists()) {
            try {
                val map = SchoolMap.fromJson(custom.readText())
                if (map.locations.isNotEmpty() && map.problems().isEmpty()) return map
            } catch (_: Exception) {
            }
        }
        return SchoolMap.fromJson(ctx.assets.open("demo_school_map.json").bufferedReader().use { it.readText() })
    }

    // ---------- Wristband ----------

    private fun note(text: String) = _ui.update { it.copy(bandNote = text) }

    /** Checks everything a Bluetooth search needs, asking Android for what is missing. */
    private fun whenBluetoothReady(then: () -> Unit) {
        val adapter = band.adapter
        if (adapter == null) {
            note("This phone has no Bluetooth.")
            say("This phone does not support Bluetooth, so I cannot connect a wristband.")
            return
        }
        withPermissions(bluetoothPermissions()) { granted ->
            when {
                !granted -> {
                    note("Bluetooth permission is not allowed. Allow Nearby devices for Path Pulse in the phone's app settings.")
                    systemSettingsOpener?.invoke(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    say("I can't search for your wristband because the Bluetooth permission is off. I have opened the app settings. Choose Permissions, allow Nearby devices, then come back and try again.")
                }
                !adapter.isEnabled -> {
                    note("Bluetooth is turned off.")
                    systemSettingsOpener?.invoke(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)
                    say("Bluetooth is turned off. I have asked Android to turn it on. When it is on, say connect my wristband again.")
                }
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
                    !LocationManagerCompat.isLocationEnabled(ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager) -> {
                    note("Location is turned off. This Android version needs it on to search for Bluetooth devices.")
                    systemSettingsOpener?.invoke(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    say("On this Android version, location must be turned on before I can search for Bluetooth devices. Please turn it on, then try again.")
                }
                else -> then()
            }
        }
    }

    /** Connects to the saved wristband, or searches for one if none is saved or it cannot be reached. */
    fun connectBand() {
        if (band.state == BandState.CONNECTED) {
            say("Your wristband is already connected.")
            return
        }
        if (band.state != BandState.DISCONNECTED) return
        val saved = store.bands.firstOrNull()
        if (saved == null) searchBands() else connectSaved(saved.address)
    }

    /** Connects to one of the saved wristbands. */
    fun connectSaved(address: String) {
        if (band.state != BandState.DISCONNECTED) return
        val saved = store.bands.firstOrNull { it.address == address } ?: return
        whenBluetoothReady {
            reconnecting = false
            triedSaved = true
            note("Connecting to ${saved.name}.")
            say("Connecting to ${saved.name}.")
            if (!band.connectTo(saved.address, saved.name)) onBandEvent(BandEvent.CONNECT_FAILED)
        }
    }

    fun renameBand(address: String, newName: String) {
        val name = newName.trim().take(30)
        if (name.isEmpty()) return
        store.bands = store.bands.map { if (it.address == address) it.copy(name = name) else it }
        _ui.update { it.copy(savedBands = store.bands) }
        say("The wristband is now called $name.")
    }

    private fun rememberBand(address: String, name: String): SavedBand {
        val old = store.bands
        val entry = old.firstOrNull { it.address == address } ?: SavedBand(address, name)
        store.bands = listOf(entry) + old.filter { it.address != address }
        _ui.update { it.copy(savedBands = store.bands, found = emptyList()) }
        return entry
    }

    /** Searches for all nearby Bluetooth Low Energy devices and lists them. */
    fun searchBands() {
        if (band.state == BandState.CONNECTED) {
            say("Your wristband is already connected. Disconnect it first to search for another one.")
            return
        }
        if (band.state != BandState.DISCONNECTED) return
        whenBluetoothReady {
            reconnecting = false
            triedSaved = false
            matchSeen = false
            if (band.startScan()) {
                note("Searching for Bluetooth devices nearby.")
                say("Searching for your Path Pulse wristband.")
            } else {
                note("The Bluetooth search could not start.")
                say("I couldn't start the Bluetooth search. Please check that Bluetooth is on.")
            }
        }
    }

    private fun onDevicesFound(list: List<FoundDevice>) {
        _ui.update { it.copy(found = list) }
        if (band.state == BandState.SCANNING) {
            note("Searching. ${list.size} ${if (list.size == 1) "device" else "devices"} found so far.")
            // Once a Path Pulse wristband is seen, wait a moment for any others, then stop searching.
            if (!matchSeen && list.any { it.isPathPulse }) {
                matchSeen = true
                main.postDelayed({ band.finishScan() }, 2500)
            }
        }
    }

    private fun onScanDone() {
        val all = _ui.value.found
        val bands = all.filter { it.isPathPulse }
        when {
            bands.size == 1 -> {
                say("I found your Path Pulse wristband. Connecting.")
                pickDevice(bands.first().address, announce = false)
            }
            bands.size > 1 -> {
                pending = Pending.PickBand(bands)
                note("${bands.size} Path Pulse wristbands found. Choose one.")
                say("I found ${bands.size} Path Pulse wristbands. Say the first one or the second one, or choose one on the screen.")
            }
            else -> {
                val others = if (all.isEmpty()) "No Bluetooth devices were found nearby."
                else "${all.size} other Bluetooth ${if (all.size == 1) "device was" else "devices were"} found. They are listed on the screen in case your wristband uses a different name."
                note("No Path Pulse wristband found. $others")
                say("I couldn't find your Path Pulse wristband. Please check that it is powered on and Bluetooth is enabled. $others")
            }
        }
    }

    /** Connects to a device chosen from the list. The link is only accepted if it offers the Path Pulse service. */
    fun pickDevice(address: String, announce: Boolean = true) {
        if (band.state == BandState.CONNECTED || band.state == BandState.CONNECTING) return
        val device = _ui.value.found.firstOrNull { it.address == address }
        val name = device?.name.orEmpty()
        whenBluetoothReady {
            triedSaved = false
            reconnecting = false
            note("Connecting to ${name.ifEmpty { "the selected device" }}.")
            if (announce) say("Connecting to ${name.ifEmpty { "the selected device" }}.")
            if (!band.connectTo(address, name)) onBandEvent(BandEvent.CONNECT_FAILED)
        }
    }

    fun forgetBand(address: String) {
        val entry = store.bands.firstOrNull { it.address == address } ?: return
        if (band.state != BandState.DISCONNECTED && band.deviceAddress == address) band.disconnect()
        store.bands = store.bands.filter { it.address != address }
        _ui.update { it.copy(savedBands = store.bands) }
        note("${entry.name} is no longer saved.")
        say("I have forgotten ${entry.name}.")
    }

    fun disconnectBand() {
        if (band.state == BandState.DISCONNECTED) {
            say("Your wristband is not connected.")
            return
        }
        reconnecting = false
        band.disconnect()
        note("Disconnected.")
        say("Your wristband is disconnected.")
    }

    fun testSignal(command: VibrationCommand) {
        if (band.state != BandState.CONNECTED) {
            say("Your wristband is not connected. Say connect my wristband first.")
            return
        }
        band.send(command)
        say(if (command == VibrationCommand.STOP) "The motor has stopped." else "Sending the signal for ${command.spokenName}.")
    }

    private fun onBandEvent(event: BandEvent) {
        when (event) {
            BandEvent.CONNECTED -> {
                val entry = rememberBand(band.deviceAddress, band.deviceName)
                note("Connected to ${entry.name}. It is saved, so next time it connects without a search.")
                band.send(VibrationCommand.CONFIRM)
                say(if (reconnecting) "Your wristband has reconnected." else "Your wristband is connected and saved.")
                reconnecting = false
            }
            BandEvent.SCAN_DONE -> onScanDone()
            BandEvent.SCAN_FAILED -> {
                note("Android stopped the Bluetooth search. Turn Bluetooth off and on, then try again.")
                say("The Bluetooth search failed on this phone. Please turn Bluetooth off and on, then try again.")
            }
            BandEvent.SERVICE_MISSING -> {
                note("That device does not offer the Path Pulse service, so it was not connected.")
                say("That device is not a Path Pulse wristband, so I did not connect to it.")
            }
            BandEvent.CONNECT_FAILED ->
                if (reconnecting && reconnectTries > 0) {
                    reconnectTries--
                    if (!band.connectTo(band.deviceAddress, band.deviceName)) {
                        reconnecting = false
                        say("I could not reconnect your wristband, so I have stopped trying. I will keep speaking directions.")
                    }
                } else if (reconnecting) {
                    reconnecting = false
                    note("Could not reconnect.")
                    say("I could not reconnect your wristband, so I have stopped trying. I will keep speaking directions.")
                } else if (triedSaved) {
                    // The saved wristband did not answer. It may be off, or it may be a different one now.
                    triedSaved = false
                    matchSeen = false
                    if (band.startScan()) {
                        note("The saved wristband did not answer. Searching nearby.")
                        say("I couldn't reach your saved wristband. I am searching for wristbands nearby.")
                    } else {
                        say("I couldn't connect to your wristband. Please check that it is powered on and close by.")
                    }
                } else {
                    note("The connection failed. Keep the wristband close and powered on.")
                    say("I couldn't connect to your wristband. Please check that it is powered on and close by.")
                }
            BandEvent.LOST ->
                if (settings.on(Toggle.AUTO_RECONNECT) && has(bluetoothPermissions()) && band.adapter?.isEnabled == true) {
                    reconnecting = true
                    reconnectTries = 2
                    note("The wristband disconnected. Trying to reconnect.")
                    say("Your wristband has disconnected. I am trying to reconnect.")
                    band.connectTo(band.deviceAddress, band.deviceName)
                } else {
                    note("The wristband disconnected.")
                    say("Your wristband has disconnected.")
                }
            BandEvent.WRITE_FAILED -> say("The wristband did not receive the last signal.")
        }
    }

    private fun signalTurn(turn: Turn) {
        VibrationCommand.forTurn(turn)?.let { signal(it) }
    }

    /** Sends a signal to the wristband, or to the phone's own vibration when that fallback is on. */
    private fun signal(command: VibrationCommand) {
        if (settings.on(Toggle.BAND_SIGNALS) && band.send(command)) return
        if (!settings.on(Toggle.PHONE_VIBRATION) || band.state == BandState.CONNECTED) return
        val vibrator = ctx.getSystemService(Vibrator::class.java) ?: return
        if (command.phonePattern.isEmpty()) vibrator.cancel()
        else vibrator.vibrate(VibrationEffect.createWaveform(command.phonePattern, -1))
    }

    private fun bluetoothPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    // ---------- Settings ----------

    private fun updateSettings(change: (AppSettings) -> AppSettings) {
        val next = change(settings)
        _ui.update { it.copy(settings = next) }
        store.save(next)
    }

    fun setVolume(v: Float) = updateSettings { it.copy(volume = v.coerceIn(0f, 1f)) }

    fun setRate(r: Float) = updateSettings { it.copy(rate = r.coerceIn(0.6f, 1.2f)) }

    fun setToggle(t: Toggle, on: Boolean, announce: Boolean = true) {
        updateSettings { it.copy(toggles = it.toggles + (t to on)) }
        if (announce) say("${t.label} is ${if (on) "on" else "off"}.")
    }

    private fun changeVolume(delta: Float) {
        if (delta > 0 && settings.volume >= 0.99f) {
            say("I am already at full volume. Use the phone's volume buttons to go louder.")
            return
        }
        setVolume(settings.volume + delta)
        say(if (delta > 0) "I will speak louder." else "I will speak more quietly.")
    }

    private fun changeRate(delta: Float) {
        setRate(settings.rate + delta)
        say(if (delta < 0) "I will speak slower." else "I will speak faster.")
    }

    fun askResetSettings() {
        pending = Pending.ResetSettings
        say("Do you want to reset all settings to their defaults? Say yes or tap the button again.")
    }

    fun resetSettings() {
        pending = null
        updateSettings { AppSettings() }
        say("All settings are back to their defaults.")
    }

    val resetWaiting: Boolean get() = pending == Pending.ResetSettings

    // ---------- Connectivity ----------

    fun refreshConnectivity() {
        val items = mutableListOf<ConnItem>()
        val adapter = band.adapter
        items += when (band.state) {
            BandState.CONNECTED -> ConnItem("Wristband", "Connected", true, ConnAction.DISCONNECT_BAND)
            BandState.SCANNING -> ConnItem("Wristband", "Searching", false)
            BandState.CONNECTING -> ConnItem("Wristband", "Connecting", false)
            BandState.DISCONNECTED -> ConnItem("Wristband", "Not connected", false, ConnAction.CONNECT_BAND)
        }
        if (adapter != null) {
            items += if (has(bluetoothPermissions())) ConnItem("Bluetooth permission", "Allowed", true)
            else ConnItem("Bluetooth permission", "Not allowed", false, ConnAction.BLUETOOTH_PERMISSION)
        }
        items += when {
            adapter == null -> ConnItem("Bluetooth", "Not supported on this phone", false)
            adapter.isEnabled -> ConnItem("Bluetooth", "On", true)
            else -> ConnItem("Bluetooth", "Off", false, ConnAction.BLUETOOTH_SETTINGS)
        }
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val locationAllowed = has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)
        items += when {
            !locationAllowed -> ConnItem("Location", "Not allowed", false, ConnAction.LOCATION_PERMISSION)
            !LocationManagerCompat.isLocationEnabled(lm) -> ConnItem("Location", "Turned off", false, ConnAction.LOCATION_SETTINGS)
            has(Manifest.permission.ACCESS_FINE_LOCATION) -> ConnItem("Location", "On, precise", true)
            else -> ConnItem("Location", "On, approximate only", true)
        }
        items += internetItem()
        items += if (_ui.value.mapConfigured) {
            ConnItem("Map service", "Token added. Outdoor map is not built yet", false, ConnAction.MAP_HELP)
        } else {
            ConnItem("Map service", "Not configured, token missing", false, ConnAction.MAP_HELP)
        }
        items += if (has(Manifest.permission.RECORD_AUDIO)) ConnItem("Microphone", "Allowed", true)
        else ConnItem("Microphone", "Not allowed", false, ConnAction.MIC_PERMISSION)
        items += if (listener.available) ConnItem("Voice recognition", "Available", true)
        else ConnItem("Voice recognition", "Not available on this phone", false)
        items += when {
            speaker.ready -> ConnItem("Speech voice", "Ready", true)
            speaker.failed -> ConnItem("Speech voice", "No speech engine found", false, ConnAction.VOICE_SETTINGS)
            else -> ConnItem("Speech voice", "Starting", false)
        }
        _ui.update { it.copy(conn = items) }
    }

    private fun internetItem(): ConnItem {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val online = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return when {
            !online -> ConnItem("Internet", "Offline. School navigation and the wristband still work", false)
            caps!!.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> ConnItem("Internet", "Online over Wi-Fi", true)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> ConnItem("Internet", "Online over mobile data", true)
            else -> ConnItem("Internet", "Online", true)
        }
    }

    fun readConnections() {
        refreshConnectivity()
        val bad = _ui.value.conn.filter { !it.ok }
        val text = if (bad.isEmpty()) "Everything is working."
        else {
            val count = if (bad.size == 1) "One thing needs" else "${bad.size} things need"
            "$count attention. " + bad.joinToString(" ") { "${it.title}: ${it.state}." }
        }
        say(text)
    }

    fun connAction(action: ConnAction) {
        when (action) {
            ConnAction.CONNECT_BAND -> connectBand()
            ConnAction.DISCONNECT_BAND -> disconnectBand()
            ConnAction.BLUETOOTH_SETTINGS ->
                if (has(bluetoothPermissions())) systemSettingsOpener?.invoke(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)
                else systemSettingsOpener?.invoke(Settings.ACTION_BLUETOOTH_SETTINGS)
            ConnAction.BLUETOOTH_PERMISSION ->
                withPermissions(bluetoothPermissions()) { ok ->
                    if (ok) say("Bluetooth is allowed.") else {
                        systemSettingsOpener?.invoke(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        say("Bluetooth is still not allowed. I have opened the app settings. Choose Permissions and allow Nearby devices.")
                    }
                }
            ConnAction.LOCATION_SETTINGS -> systemSettingsOpener?.invoke(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            ConnAction.VOICE_SETTINGS -> systemSettingsOpener?.invoke("com.android.settings.TTS_SETTINGS")
            ConnAction.LOCATION_PERMISSION ->
                withPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), needAll = false) { ok ->
                    if (ok) say("Location is allowed.") else {
                        systemSettingsOpener?.invoke(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        say("Location is still not allowed. I have opened the app settings. Choose Permissions and allow Location.")
                    }
                }
            ConnAction.MIC_PERMISSION ->
                withPermissions(arrayOf(Manifest.permission.RECORD_AUDIO)) { ok ->
                    if (ok) say("The microphone is allowed.") else {
                        systemSettingsOpener?.invoke(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        say("The microphone is still not allowed. I have opened the app settings. Choose Permissions and allow Microphone.")
                    }
                }
            ConnAction.MAP_HELP -> say(outdoorUnavailable())
        }
    }

    // ---------- Permissions ----------

    private fun has(permission: String): Boolean =
        ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED

    private fun has(permissions: Array<String>): Boolean = permissions.all { has(it) }

    private fun withPermissions(permissions: Array<String>, needAll: Boolean = true, then: (Boolean) -> Unit) {
        val check = { if (needAll) permissions.all { has(it) } else permissions.any { has(it) } }
        if (check()) {
            then(true)
            return
        }
        val requester = permissionRequester
        if (requester == null) {
            then(false)
            return
        }
        requester(permissions) {
            refreshConnectivity()
            then(check())
        }
    }

    override fun onCleared() {
        listener.stop()
        speaker.shutdown()
        band.close()
        background.shutdown()
    }

    companion object {
        const val WELCOME = "Welcome to Path Pulse. Your voice-controlled navigation assistant. I can help you find " +
            "destinations, follow routes, connect your wristband and control your navigation settings. " +
            "What would you like to do?"
        const val SAFETY = "Path Pulse is an additional navigation aid. It does not replace a white cane or guide dog, " +
            "and it cannot detect obstacles, traffic or stairs."
    }
}
