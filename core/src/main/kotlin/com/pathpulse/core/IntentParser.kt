package com.pathpulse.core

/**
 * Turns recognised speech into an [Intent] with ordered pattern rules.
 * It is deterministic and works offline, so every phrase can be unit tested.
 */
object IntentParser {

    private val fillers = Regex(
        "\\b(please|hey|hello|hi|path pulse|i would like you to|for me|now)\\b"
    )
    private val leadingRequest = Regex("^(can you|could you|would you|will you) ")
    private val band = "(?:wristband|wrist band|band|bracelet)"

    private val rules: List<Pair<Regex, (MatchResult) -> Intent>> = listOf(
        r("^(yes|yeah|yep|ok|okay|sure|correct|that's right|yes i am|i am ready)$") { Intent.Yes },
        r("^(no|nope|no thanks|not yet|cancel)$") { Intent.No },
        r("^(?:the )?(?:number |option |result )?(first|second|third|one|two|three|1|2|3)(?: one| result| option)?$") {
            Intent.PickOption(ordinal(it.groupValues[1]))
        },
        r("another option|something else|other results") { Intent.AnotherOption },
        r("^help$|what can you do|what can i say") { Intent.Help },
        r("where am i|what's my location|what is my location|my current location") { Intent.WhereAmI },
        r("is my $band connected|$band status") { Intent.WristbandStatus },
        r("disconnect") { Intent.DisconnectWristband },
        r("(connect|pair).*$band") { Intent.ConnectWristband },
        r("test.*left") { Intent.TestLeft },
        r("test.*right") { Intent.TestRight },
        r("next checkpoint|checkpoint reached|i'm here|i am here|i have arrived at the checkpoint") { Intent.NextCheckpoint },
        r("(stop|end|close|exit) school") { Intent.StopSchool },
        r("school") { Intent.OpenSchool },
        r("check (my |the )?connections?|open connectivity|^connectivity$") { Intent.CheckConnections },
        r("stop listening") { Intent.StopListening },
        r("(how far|distance).*next turn") { Intent.DistanceToNextTurn },
        r("how far|how many (metres|meters|steps)|distance to") { Intent.DistanceToDestination },
        r("how long|when will i arrive|what time will i arrive") { Intent.TimeToDestination },
        r("(start|begin) (the )?navigation|^start$|^let's go$|^begin$") { Intent.StartNavigation },
        r("^pause") { Intent.PauseNavigation },
        r("^resume|continue (the )?navigation") { Intent.ResumeNavigation },
        r("(stop|end|cancel) (the )?navigation|^stop$") { Intent.StopNavigation },
        r("repeat|say that again|what did you say") { Intent.Repeat },
        r("guidance off|turn off (the )?(voice )?guidance|^mute") { Intent.VoiceGuidanceOff },
        r("guidance on|turn on (the )?(voice )?guidance|^unmute") { Intent.VoiceGuidanceOn },
        r("louder|turn up|volume up") { Intent.SpeakLouder },
        r("quieter|more quietly|turn down|volume down") { Intent.SpeakQuieter },
        r("slower|slow down") { Intent.SpeakSlower },
        r("faster|speed up|quicker") { Intent.SpeakFaster },
        r("find a destination|open (the )?(navigation|map)") { Intent.OpenNavigation },
        r("^(go|open|back to) (to )?(the )?home( screen)?$|^home$|main screen") { Intent.GoHome },
        r("^(open |go to )?(the )?settings$") { Intent.OpenSettings },
        r("(?:nearest|closest) (.+)$") { Intent.FindNearest(it.groupValues[1].trim()) },
        r(
            "^(?:take me to|i want to go to|i need to go to|i'd like to go to|navigate to|go to|" +
                "directions to|find|where is|where's|bring me to|guide me to) (?:the |a |an |my )?(.+)$"
        ) { Intent.NavigateTo(it.groupValues[1].trim()) },
    )

    fun parse(spoken: String): Intent {
        val text = normalise(spoken)
        if (text.isEmpty()) {
            return if (spoken.isBlank()) Intent.Unknown else Intent.Greeting
        }
        for ((pattern, build) in rules) {
            val match = pattern.find(text) ?: continue
            return build(match)
        }
        return Intent.Unknown
    }

    internal fun normalise(spoken: String): String =
        spoken.lowercase()
            .replace('’', '\'')
            .replace(Regex("[^a-z0-9' ]"), " ")
            .replace(fillers, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .replace(leadingRequest, "")

    private fun r(pattern: String, build: (MatchResult) -> Intent) = Regex(pattern) to build

    private fun ordinal(word: String): Int = when (word) {
        "first", "one", "1" -> 0
        "second", "two", "2" -> 1
        else -> 2
    }
}
