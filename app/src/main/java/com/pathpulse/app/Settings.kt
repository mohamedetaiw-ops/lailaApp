package com.pathpulse.app

import android.content.Context

/** On and off settings. Every one of these changes real behaviour in the app. */
enum class Toggle(val key: String, val group: String, val label: String, val description: String, val default: Boolean) {
    VOICE_GUIDANCE("voice_guidance", "Voice", "Voice guidance", "Speak route directions aloud", true),
    HANDS_FREE("hands_free", "Voice", "Hands-free listening", "Listen again after each reply", false),
    SHOW_RECOGNISED("show_recognised", "Voice", "Show recognised words", "Display what the assistant heard", true),
    BAND_SIGNALS("band_signals", "Vibration", "Wristband signals", "Send turn signals to the wristband", true),
    PHONE_VIBRATION("phone_vibration", "Vibration", "Phone vibration fallback", "Use the phone when no wristband is connected", false),
    AUTO_RECONNECT("auto_reconnect", "Vibration", "Reconnect wristband", "Try to reconnect if the link drops", true),
    STEP_FREE("step_free", "School navigation", "Step-free routes", "Prefer lifts and avoid stairs", false),
    SOUND_CUES("sound_cues", "Accessibility", "Sound cues", "Short tone when listening starts", true),
    LARGE_TEXT("large_text", "Accessibility", "Extra large text", "Bigger text on every screen", false),
    KEEP_SCREEN_ON("keep_screen_on", "Accessibility", "Keep screen on", "Stay awake while the app is open", false),
    ON_DEVICE_SPEECH("on_device_speech", "Privacy", "On-device speech", "Audio stays on the phone when supported", true),
}

data class AppSettings(
    val volume: Float = 0.8f,
    val rate: Float = 0.9f,
    val toggles: Map<Toggle, Boolean> = Toggle.entries.associateWith { it.default },
) {
    fun on(t: Toggle): Boolean = toggles[t] ?: t.default
}

data class SavedBand(val address: String, val name: String)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("path_pulse", Context.MODE_PRIVATE)

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) = prefs.edit().putBoolean("onboarded", v).apply()

    var schoolStart: String?
        get() = prefs.getString("school_start", null)
        set(v) = prefs.edit().putString("school_start", v).apply()

    /** Saved wristbands, most recently used first. */
    var bands: List<SavedBand>
        get() = prefs.getString("bands", "").orEmpty().split("\n")
            .mapNotNull { line -> line.split("\t").takeIf { it.size == 2 && it[0].isNotBlank() }?.let { SavedBand(it[0], it[1]) } }
        set(v) = prefs.edit().putString("bands", v.joinToString("\n") { it.address + "\t" + it.name.replace("\t", " ").replace("\n", " ") }).apply()

    fun load(): AppSettings = AppSettings(
        volume = prefs.getFloat("volume", 0.8f),
        rate = prefs.getFloat("rate", 0.9f),
        toggles = Toggle.entries.associateWith { prefs.getBoolean(it.key, it.default) },
    )

    fun save(s: AppSettings) {
        val e = prefs.edit().putFloat("volume", s.volume).putFloat("rate", s.rate)
        for ((t, v) in s.toggles) e.putBoolean(t.key, v)
        e.apply()
    }
}
