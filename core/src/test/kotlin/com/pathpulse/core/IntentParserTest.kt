package com.pathpulse.core

import kotlin.test.Test
import kotlin.test.assertEquals

class IntentParserTest {

    private fun check(expected: Intent, vararg phrases: String) {
        for (p in phrases) assertEquals(expected, IntentParser.parse(p), "Phrase: \"$p\"")
    }

    @Test fun `different ways of asking for a destination`() = check(
        Intent.NavigateTo("reception"),
        "Take me to reception.", "I want to go to reception", "Navigate to reception", "Find reception",
        "Hey Path Pulse, please take me to the reception", "Where is reception?", "Can you take me to reception",
    )

    @Test fun `destination keeps its full name`() {
        check(Intent.NavigateTo("library"), "Take me to the library.", "Find the library")
        check(Intent.NavigateTo("classroom 204"), "Where is classroom 204?")
        check(Intent.NavigateTo("central train station"), "Directions to the central train station")
    }

    @Test fun `nearest place`() {
        check(Intent.FindNearest("entrance"), "Find the nearest entrance.", "Take me to the nearest entrance")
        check(Intent.FindNearest("supermarket"), "Take me to the nearest supermarket", "closest supermarket")
    }

    @Test fun `navigation controls`() {
        check(Intent.WhereAmI, "Where am I?", "Where am I now?", "What's my location")
        check(Intent.OpenNavigation, "Open navigation.", "Find a destination.")
        check(Intent.StartNavigation, "Start navigation.", "Start")
        check(Intent.PauseNavigation, "Pause navigation.", "Pause")
        check(Intent.ResumeNavigation, "Resume navigation.", "Resume")
        check(Intent.StopNavigation, "Stop navigation.", "Stop")
        check(Intent.Repeat, "Repeat that.", "Repeat the directions.", "Repeat the last direction.", "Repeat the next direction.", "Say that again")
        check(Intent.DistanceToDestination, "How far away is my destination?", "How far is my destination?")
        check(Intent.DistanceToNextTurn, "How far is the next turn?")
        check(Intent.TimeToDestination, "How long will it take?")
    }

    @Test fun `wristband commands`() {
        check(Intent.ConnectWristband, "Connect my wristband.", "Pair the band")
        check(Intent.DisconnectWristband, "Disconnect my wristband.")
        check(Intent.WristbandStatus, "Is my wristband connected?")
        check(Intent.TestLeft, "Test the left vibration.")
        check(Intent.TestRight, "Test the right vibration.")
    }

    @Test fun `voice commands`() {
        check(Intent.SpeakLouder, "Speak louder.", "Turn up the voice.")
        check(Intent.SpeakSlower, "Speak slower.")
        check(Intent.VoiceGuidanceOff, "Turn voice guidance off.")
        check(Intent.VoiceGuidanceOn, "Turn voice guidance on.")
    }

    @Test fun `school commands`() {
        check(Intent.OpenSchool, "Open school navigation.")
        check(Intent.StopSchool, "Stop school navigation.")
        check(Intent.NextCheckpoint, "Next checkpoint.")
    }

    @Test fun `general commands`() {
        check(Intent.GoHome, "Go home.")
        check(Intent.OpenSettings, "Open settings.")
        check(Intent.Help, "Help.", "What can you do?")
        check(Intent.CheckConnections, "Check my connections")
        check(Intent.StopListening, "Stop listening")
        check(Intent.Greeting, "Hello Path Pulse.")
    }

    @Test fun `answers to assistant questions`() {
        check(Intent.Yes, "Yes.", "Okay")
        check(Intent.No, "No")
        check(Intent.PickOption(0), "The first one", "Number one", "first result")
        check(Intent.PickOption(1), "the second one", "two")
        check(Intent.AnotherOption, "Another option")
    }

    @Test fun `unknown speech is not guessed`() = check(
        Intent.Unknown, "The weather is nice today", "purple elephant", "",
    )
}
