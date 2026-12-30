package com.example.speakingcoach

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val savedOpenRouterKey = "" // Load from DataStore or settings

            var loopState by remember { mutableStateOf(LoopState.IDLE) }
            var userText by remember { mutableStateOf("") }
            var latestFeedback by remember { mutableStateOf<CoachResponse?>(null) }
            var errorMessage by remember { mutableStateOf<String?>(null) }

            val voiceLoop = remember {
                VoiceLoopManager(
                    context = context,
                    apiKey = savedOpenRouterKey,
                    onStateChange = { state -> loopState = state },
                    onTranscript = { text -> userText = text },
                    onFeedback = { feedback -> latestFeedback = feedback },
                    onError = { msg -> errorMessage = msg }
                )
            }

            DisposableEffect(Unit) {
                onDispose { voiceLoop.release() }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("State: $loopState")
                if (userText.isNotBlank()) Text("You: $userText")
                latestFeedback?.let {
                    Text("Coach: ${it.reply}")
                    Text("Better: ${it.correctedSentence}")
                }
                errorMessage?.let { Text("Error: $it") }

                Button(onClick = { voiceLoop.startLoop() }) {
                    Text("Start Speaking")
                }
                Button(onClick = { voiceLoop.stopLoop() }) {
                    Text("Stop")
                }
            }
        }
    }
}
