package com.pathpulse.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pathpulse.core.VibrationCommand
import kotlin.math.roundToInt

// ---------- First run ----------

@Composable
fun ActivateScreen(vm: AssistantViewModel) {
    ScreenColumn {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LogoMark(52.dp, background = Pp.Cream, line = Pp.Navy)
            Column {
                Text("Path Pulse", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Pp.Cream)
                Text("Feel the direction. Find your way.", fontSize = 15.sp, color = Pp.Powder)
            }
        }
        ScreenTitle("Welcome. Let's turn on your voice assistant.", color = Pp.Cream)
        Text(
            "Path Pulse will now ask Android for three permissions. You can change any of them later in the Connectivity screen.",
            fontSize = 17.sp, color = Pp.Powder,
        )
        PpCard(color = Pp.Navy2, contentColor = Pp.Cream, border = null) {
            Text("Microphone. Used only while the assistant is listening. Nothing is recorded or stored.", fontSize = 17.sp)
            Spacer(Modifier.height(10.dp))
            Text("Location. Used to tell you where you are. Older Android versions also need it to search for Bluetooth devices.", fontSize = 17.sp)
            Spacer(Modifier.height(10.dp))
            Text("Nearby devices. Used to connect your wristband over Bluetooth.", fontSize = 17.sp)
        }
        PpButton(
            "Activate Voice", { vm.activateVoice() }, Modifier.fillMaxWidth(),
            container = Pp.Turquoise, content = Pp.Navy, minHeight = 76.dp, fontSize = 24.sp,
        )
        PpButton(
            "Continue without voice", { vm.continueWithoutVoice() }, Modifier.fillMaxWidth(),
            container = Pp.Navy, content = Pp.Cream, outlined = true,
        )
        Text(AssistantViewModel.SAFETY, fontSize = 14.sp, color = Pp.Powder)
    }
}

// ---------- Home ----------

@Composable
fun HomeScreen(vm: AssistantViewModel, state: UiState) {
    ScreenColumn {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LogoMark(40.dp)
                ScreenTitle("Path Pulse")
            }
            val bandOn = state.band == BandState.CONNECTED
            Surface(
                onClick = { vm.open(Screen.WRISTBAND) },
                shape = RoundedCornerShape(24.dp), color = Pp.White, contentColor = Pp.Navy, border = BorderStroke(2.dp, Pp.Navy),
                modifier = Modifier.heightIn(min = 48.dp).semantics {
                    contentDescription = if (bandOn) "Wristband connected. Open wristband screen" else "Wristband not connected. Open wristband screen"
                },
            ) {
                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BandIcon(20.dp)
                    Text(if (bandOn) "Band on" else "Band off", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        PpCard(color = Pp.Navy, contentColor = Pp.Cream, border = null) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = RoundedCornerShape(16.dp), color = Pp.Yellow, contentColor = Pp.Navy) {
                    Text(
                        state.phase.label, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Surface(
                    onClick = { vm.micTapped() },
                    modifier = Modifier.size(132.dp).semantics {
                        contentDescription = if (state.phase == Phase.LISTENING) "Stop listening" else "Speak a command"
                    },
                    shape = CircleShape,
                    color = Pp.Turquoise,
                    border = BorderStroke(6.dp, if (state.phase == Phase.LISTENING) Pp.Yellow else Pp.Powder),
                ) {
                    Box(contentAlignment = Alignment.Center) { MicIcon(64.dp) }
                }
                Text(state.phase.hint, fontSize = 17.sp, color = Pp.Powder, textAlign = TextAlign.Center)
            }
        }

        if (state.settings.on(Toggle.SHOW_RECOGNISED)) {
            PpCard {
                Label("Recognised request")
                Text(state.recognised.ifBlank { "Nothing yet" }, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        PpCard(color = Pp.Powder, border = null) {
            Label("Path Pulse Assistant", color = Pp.Navy)
            Text(state.reply, fontSize = 18.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }

        var typed by remember { mutableStateOf("") }
        val send = {
            vm.handleText(typed)
            typed = ""
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                label = { Text("Or type a command") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f),
            )
            PpButton("Send", { send() }, container = Pp.Turquoise, content = Pp.Navy)
        }

        Label("Or tap a shortcut")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PpButton("Where am I?", { vm.handleText("Where am I?") }, Modifier.weight(1f))
            PpButton("School mode", { vm.handleText("Open school navigation") }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PpButton("Connect band", { vm.handleText("Connect my wristband") }, Modifier.weight(1f), container = Pp.White, content = Pp.Navy, outlined = true)
            PpButton("Help", { vm.handleText("Help") }, Modifier.weight(1f), container = Pp.White, content = Pp.Navy, outlined = true)
        }
    }
}

// ---------- Outdoor navigation ----------

@Composable
fun NavigateScreen(vm: AssistantViewModel, state: UiState) {
    ScreenColumn {
        ScreenTitle("Navigate")
        PpCard(color = Pp.Navy, contentColor = Pp.Cream, border = null) {
            Text("Outdoor map is not available yet", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                if (state.mapConfigured) "A map token is present, but outdoor search and routes are not built yet in this version."
                else "The map service is not configured. A Mapbox access token is needed before the app can show a map, search for places or calculate walking routes.",
                fontSize = 17.sp, color = Pp.Powder,
            )
        }
        Text("Path Pulse never invents a route, a distance or an arrival time. Until the map service is ready, these features work:", fontSize = 16.sp)
        PpButton("Where am I?", { vm.handleText("Where am I?") }, Modifier.fillMaxWidth(), minHeight = 64.dp, fontSize = 20.sp)
        PpButton("Open School Navigation", { vm.handleText("Open school navigation") }, Modifier.fillMaxWidth(), container = Pp.Turquoise, content = Pp.Navy, minHeight = 64.dp, fontSize = 20.sp)
        PpCard(color = Pp.Powder, border = null) {
            Label("Path Pulse Assistant", color = Pp.Navy)
            Text(state.reply, fontSize = 18.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        MicRow(vm, state)
    }
}

@Composable
fun MicRow(vm: AssistantViewModel, state: UiState) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
            onClick = { vm.micTapped() },
            modifier = Modifier.size(68.dp).semantics {
                contentDescription = if (state.phase == Phase.LISTENING) "Stop listening" else "Speak a command"
            },
            shape = CircleShape, color = Pp.Turquoise,
            border = BorderStroke(4.dp, if (state.phase == Phase.LISTENING) Pp.Yellow else Pp.Navy),
        ) {
            Box(contentAlignment = Alignment.Center) { MicIcon(34.dp) }
        }
        Text(state.phase.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

// ---------- School navigation ----------

@Composable
fun SchoolScreen(vm: AssistantViewModel, state: UiState) {
    val school = state.school
    ScreenColumn {
        ScreenTitle("School Navigation")
        Surface(shape = RoundedCornerShape(14.dp), color = Pp.Yellow, contentColor = Pp.Navy) {
            Text(state.schoolMapName, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
        if (school == null) {
            PpCard(color = Pp.Navy, contentColor = Pp.Cream, border = null) {
                Text("Where would you like to go?", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("You are starting from ${state.schoolStart}. Say \"Take me to the library\" or choose a place.", fontSize = 17.sp, color = Pp.Powder)
            }
            MicRow(vm, state)
            Label("Places")
            for (place in state.schoolPlaces) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PpButton(place.name, { vm.schoolGoTo(place.id) }, Modifier.weight(1f), container = Pp.White, content = Pp.Navy, outlined = true)
                    Surface(
                        onClick = { vm.setSchoolStart(place.id) },
                        modifier = Modifier.heightIn(min = 56.dp).semantics { contentDescription = "I am at ${place.name}. Set as starting point" },
                        shape = RoundedCornerShape(28.dp), color = Pp.Powder, contentColor = Pp.Navy,
                    ) {
                        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                            Text("I'm here", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            PpCard(color = Pp.Navy, contentColor = Pp.Cream, border = null) {
                Label(
                    if (school.arrived) "Arrived" else "Next direction, step ${school.confirmed + 1} of ${school.checkpoints.size - 1}",
                    color = Pp.Powder,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Surface(Modifier.size(56.dp), shape = RoundedCornerShape(18.dp), color = Pp.Turquoise) {
                        Box(contentAlignment = Alignment.Center) { TurnIcon(school.turn, 34.dp) }
                    }
                    Text(
                        school.instruction, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            PpCard {
                school.checkpoints.forEachIndexed { i, name ->
                    val status = when {
                        school.arrived && i == school.checkpoints.lastIndex -> "You are here"
                        i < school.confirmed -> "Confirmed"
                        i == school.confirmed -> "Last confirmed checkpoint"
                        i == school.confirmed + 1 -> if (i == school.checkpoints.lastIndex) "Destination, next checkpoint" else "Next checkpoint"
                        i == school.checkpoints.lastIndex -> "Destination"
                        else -> "Later"
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 60.dp).semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        val done = i <= school.confirmed
                        Surface(Modifier.size(30.dp), shape = CircleShape, color = if (done) Pp.Navy else Pp.White, border = BorderStroke(3.dp, Pp.Navy)) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("${i + 1}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (done) Pp.Cream else Pp.Navy)
                            }
                        }
                        Column {
                            Text(name, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            Text(status, fontSize = 14.sp, color = Pp.Slate)
                        }
                    }
                    if (i < school.checkpoints.lastIndex) Box(Modifier.fillMaxWidth().height(2.dp).background(Pp.Line))
                }
            }
            if (school.arrived) {
                PpButton("Choose another destination", { vm.clearSchoolRoute() }, Modifier.fillMaxWidth(), container = Pp.Turquoise, content = Pp.Navy, minHeight = 72.dp, fontSize = 20.sp)
            } else {
                PpButton(
                    "I'm at the ${school.checkpoints[school.confirmed + 1].lowercase()}", { vm.nextCheckpoint() }, Modifier.fillMaxWidth(),
                    container = Pp.Turquoise, content = Pp.Navy, minHeight = 72.dp, fontSize = 21.sp,
                )
                Text(
                    "Or say \"Next checkpoint\". You confirm each checkpoint yourself. The app does not track your position indoors.",
                    fontSize = 16.sp, textAlign = TextAlign.Center,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PpButton("Repeat direction", { vm.repeatSchool() }, Modifier.weight(1f), container = Pp.White, content = Pp.Navy, outlined = true)
                PpButton("Stop", { vm.stopSchool() }, Modifier.weight(1f))
            }
            MicRow(vm, state)
        }
    }
}

// ---------- Wristband ----------

@Composable
fun WristbandScreen(vm: AssistantViewModel, state: UiState) {
    val connected = state.band == BandState.CONNECTED
    ScreenColumn {
        ScreenTitle("Wristband")
        PpCard(color = Pp.Navy, contentColor = Pp.Cream, border = null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Surface(Modifier.size(72.dp), shape = CircleShape, color = Pp.Turquoise) {
                    Box(contentAlignment = Alignment.Center) { BandIcon(40.dp) }
                }
                Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(
                        when (state.band) {
                            BandState.CONNECTED -> "Connected"
                            BandState.SCANNING -> "Searching"
                            BandState.CONNECTING -> "Connecting"
                            BandState.DISCONNECTED -> "Not connected"
                        },
                        fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        when (state.band) {
                            BandState.CONNECTED -> "PATH PULSE is linked and ready for signals."
                            BandState.SCANNING -> "Looking for PATH PULSE nearby."
                            BandState.CONNECTING -> "Found it. Setting up the link."
                            BandState.DISCONNECTED -> "Turn the wristband on, then connect."
                        },
                        fontSize = 16.sp, color = Pp.Powder,
                    )
                }
            }
        }
        if (state.bandNote.isNotBlank()) {
            Text(state.bandNote, fontSize = 16.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        when {
            connected -> PpButton("Disconnect wristband", { vm.disconnectBand() }, Modifier.fillMaxWidth(), container = Pp.White, content = Pp.Navy, outlined = true, minHeight = 64.dp, fontSize = 20.sp)
            state.band == BandState.SCANNING || state.band == BandState.CONNECTING ->
                PpButton("Cancel", { vm.disconnectBand() }, Modifier.fillMaxWidth(), container = Pp.White, content = Pp.Navy, outlined = true, minHeight = 64.dp, fontSize = 20.sp)
            else -> PpButton(
                if (state.savedBands.isEmpty()) "Search for wristbands" else "Search for a new wristband",
                { vm.searchBands() }, Modifier.fillMaxWidth(),
                container = if (state.savedBands.isEmpty()) Pp.Turquoise else Pp.White, content = Pp.Navy,
                outlined = state.savedBands.isNotEmpty(), minHeight = 64.dp, fontSize = 20.sp,
            )
        }
        if (state.savedBands.isNotEmpty()) {
            Label("Saved wristbands")
            for (saved in state.savedBands) SavedBandCard(vm, saved, canConnect = state.band == BandState.DISCONNECTED)
        }
        if (!connected && state.found.isNotEmpty()) {
            Label("Devices found nearby")
            for (device in state.found.take(25)) {
                val title = device.name.ifEmpty { "Unnamed device" }
                val detail = (if (device.isPathPulse) "Path Pulse wristband. " else "") + device.signal + ". " + device.address
                Surface(
                    onClick = { vm.pickDevice(device.address) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp).semantics { contentDescription = "Connect to $title. $detail" },
                    shape = RoundedCornerShape(22.dp),
                    color = if (device.isPathPulse) Pp.Yellow else Pp.White,
                    contentColor = Pp.Navy,
                    border = BorderStroke(2.dp, if (device.isPathPulse) Pp.Navy else Pp.Powder),
                ) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.Center) {
                        Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(detail, fontSize = 14.sp, color = Pp.Slate)
                    }
                }
            }
        }
        Label("Test the signals")
        TestButton("Test left", "2 short pulses") { vm.testSignal(VibrationCommand.LEFT) }
        TestButton("Test right", "3 short pulses") { vm.testSignal(VibrationCommand.RIGHT) }
        TestButton("Test arrival", "1 long pulse") { vm.testSignal(VibrationCommand.ARRIVED) }
        PpButton("Stop the motor", { vm.testSignal(VibrationCommand.STOP) }, Modifier.fillMaxWidth(), minHeight = 60.dp, fontSize = 20.sp)
        Text("Say \"Connect my wristband\" or \"Test the left vibration\". The status above always shows the real Bluetooth link. Connect the wristband here, not in Android's Bluetooth settings.", fontSize = 15.sp)
        PpCard(color = Pp.Powder, border = null) {
            Label("Path Pulse Assistant", color = Pp.Navy)
            Text(state.reply, fontSize = 18.sp)
        }
    }
}

@Composable
private fun SavedBandCard(vm: AssistantViewModel, saved: SavedBand, canConnect: Boolean) {
    var renaming by remember(saved.address) { mutableStateOf(false) }
    var newName by remember(saved.address, saved.name) { mutableStateOf(saved.name) }
    PpCard {
        Text(saved.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(saved.address, fontSize = 14.sp, color = Pp.Slate)
        Spacer(Modifier.height(10.dp))
        if (renaming) {
            OutlinedTextField(
                value = newName, onValueChange = { newName = it.take(30) }, singleLine = true,
                label = { Text("New name") }, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PpButton("Save name", { vm.renameBand(saved.address, newName); renaming = false }, Modifier.weight(1f), container = Pp.Turquoise, content = Pp.Navy)
                PpButton("Cancel", { renaming = false; newName = saved.name }, Modifier.weight(1f), container = Pp.White, content = Pp.Navy, outlined = true)
            }
        } else {
            if (canConnect) {
                PpButton("Connect to ${saved.name}", { vm.connectSaved(saved.address) }, Modifier.fillMaxWidth(), container = Pp.Turquoise, content = Pp.Navy, minHeight = 60.dp, fontSize = 19.sp)
                Spacer(Modifier.height(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PpButton("Rename", { renaming = true }, Modifier.weight(1f), container = Pp.White, content = Pp.Navy, outlined = true)
                PpButton("Forget", { vm.forgetBand(saved.address) }, Modifier.weight(1f), container = Pp.White, content = Pp.Navy, outlined = true)
            }
        }
    }
}

@Composable
private fun TestButton(title: String, pattern: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        shape = RoundedCornerShape(22.dp), color = Pp.White, contentColor = Pp.Navy, border = BorderStroke(2.dp, Pp.Powder),
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(pattern, fontSize = 15.sp, color = Pp.Slate)
        }
    }
}

// ---------- Settings ----------

@Composable
fun SettingsScreen(vm: AssistantViewModel, state: UiState) {
    val s = state.settings
    ScreenColumn {
        ScreenTitle("Settings")
        Text("Every setting is saved on this phone. Voice settings also work by voice, for example \"Speak slower\".", fontSize = 16.sp)
        PpCard(color = Pp.Navy, contentColor = Pp.Cream, border = null) {
            val sliderColors = SliderDefaults.colors(thumbColor = Pp.Turquoise, activeTrackColor = Pp.Turquoise, inactiveTrackColor = Pp.Navy2)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Voice volume", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("${(s.volume * 100).roundToInt()}%", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = s.volume, onValueChange = { vm.setVolume(it) }, valueRange = 0f..1f, colors = sliderColors,
                modifier = Modifier.semantics { contentDescription = "Voice volume" },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Speaking speed", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(if (s.rate < 0.87f) "Slow" else if (s.rate < 1.05f) "Normal" else "Fast", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = s.rate, onValueChange = { vm.setRate(it) }, valueRange = 0.6f..1.2f, colors = sliderColors,
                modifier = Modifier.semantics { contentDescription = "Speaking speed" },
            )
        }
        for (group in Toggle.entries.map { it.group }.distinct()) {
            Label(group)
            PpCard {
                val items = Toggle.entries.filter { it.group == group }
                items.forEachIndexed { i, t ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(t.description, fontSize = 14.sp, color = Pp.Slate)
                        }
                        OnOffSwitch(t.label, s.on(t)) { vm.setToggle(t, it) }
                    }
                    if (i < items.lastIndex) Box(Modifier.fillMaxWidth().height(2.dp).background(Pp.Line))
                }
            }
        }
        Text("Path Pulse never stores audio and has no account.", fontSize = 14.sp)
        PpButton("Connectivity and permissions", { vm.open(Screen.CONNECTIVITY) }, Modifier.fillMaxWidth(), container = Pp.Powder, content = Pp.Navy, minHeight = 68.dp, fontSize = 19.sp)
        PpButton("Replay the welcome and safety message", { vm.replayWelcome() }, Modifier.fillMaxWidth(), container = Pp.White, content = Pp.Navy, outlined = true, minHeight = 60.dp)
        PpButton(
            if (vm.resetWaiting) "Tap again to reset all settings" else "Reset all settings",
            { if (vm.resetWaiting) vm.resetSettings() else vm.askResetSettings() },
            Modifier.fillMaxWidth(), container = Pp.White, content = Pp.Navy, outlined = true, minHeight = 60.dp,
        )
    }
}

// ---------- Connectivity ----------

@Composable
fun ConnectivityScreen(vm: AssistantViewModel, state: UiState) {
    val bad = state.conn.count { !it.ok }
    ScreenColumn {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PpButton("Back", { vm.open(Screen.SETTINGS) }, container = Pp.White, content = Pp.Navy, outlined = true, minHeight = 48.dp, fontSize = 16.sp)
            ScreenTitle("Connectivity")
        }
        PpCard(color = Pp.Navy, contentColor = Pp.Cream, border = null) {
            Text(
                when (bad) {
                    0 -> "Everything is working"
                    1 -> "1 thing needs attention"
                    else -> "$bad things need attention"
                },
                fontSize = 21.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text("Say \"Check my connections\" to hear this list read aloud.", fontSize = 15.sp, color = Pp.Powder)
        }
        PpCard {
            state.conn.forEachIndexed { i, item ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StatusBadge(item.ok)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(item.state, fontSize = 14.sp, color = Pp.Slate)
                    }
                    item.action?.let { action ->
                        Surface(
                            onClick = { vm.connAction(action) },
                            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "${action.label} ${item.title}" },
                            shape = RoundedCornerShape(24.dp), color = Pp.Turquoise, contentColor = Pp.Navy,
                        ) {
                            Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                Text(action.label, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                if (i < state.conn.lastIndex) Box(Modifier.fillMaxWidth().height(2.dp).background(Pp.Line))
            }
        }
        PpButton("Read the list aloud", { vm.readConnections() }, Modifier.fillMaxWidth(), container = Pp.White, content = Pp.Navy, outlined = true)
        PpButton("Check again", { vm.refreshConnectivity() }, Modifier.fillMaxWidth(), container = Pp.White, content = Pp.Navy, outlined = true)
    }
}
