package com.pathpulse.core

/** What the user asked for, after their spoken or typed words have been understood. */
sealed interface Intent {
    data class NavigateTo(val destination: String) : Intent
    data class FindNearest(val category: String) : Intent
    data class PickOption(val index: Int) : Intent

    data object WhereAmI : Intent
    data object OpenNavigation : Intent
    data object StartNavigation : Intent
    data object PauseNavigation : Intent
    data object ResumeNavigation : Intent
    data object StopNavigation : Intent
    data object Repeat : Intent
    data object DistanceToDestination : Intent
    data object DistanceToNextTurn : Intent
    data object TimeToDestination : Intent

    data object ConnectWristband : Intent
    data object DisconnectWristband : Intent
    data object WristbandStatus : Intent
    data object TestLeft : Intent
    data object TestRight : Intent

    data object SpeakLouder : Intent
    data object SpeakQuieter : Intent
    data object SpeakSlower : Intent
    data object SpeakFaster : Intent
    data object VoiceGuidanceOn : Intent
    data object VoiceGuidanceOff : Intent

    data object OpenSchool : Intent
    data object StopSchool : Intent
    data object NextCheckpoint : Intent

    data object GoHome : Intent
    data object OpenSettings : Intent
    data object CheckConnections : Intent
    data object Help : Intent
    data object StopListening : Intent
    data object Greeting : Intent

    data object Yes : Intent
    data object No : Intent
    data object AnotherOption : Intent

    data object Unknown : Intent
}
