package com.example.speakingcoach

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SpeakingCoachScreen()
        }
    }
}

@Composable
fun SpeakingCoachScreen() {
    val context = LocalContext.current

    var statusText by remember { mutableStateOf("Idle") }
    var transcriptText by remember { mutableStateOf("") }
    var feedbackText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Replace with your key or wire this to a TextField later
    val apiKey = "YOUR_API_KEY"

    val voiceLoopManager = remember {
        VoiceLoopManager(
            context = context,
            apiKey = apiKey,
            onStateChange = { state -> statusText = state.toString() },
            onTranscript = { transcript -> transcriptText = transcript },
            onFeedback = { feedback -> feedbackText = feedback.toString() },
            onError = { error -> errorMessage = error }
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            errorMessage = null
            voiceLoopManager.startLoop()
        } else {
            errorMessage = "Microphone permission is required."
        }
    }

    Column(modifier = Modifier.padding(16.dp)) {
        Button(onClick = {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

            if (hasPermission) {
                errorMessage = null
                voiceLoopManager.startLoop()
            } else {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }) {
            Text("Start Speaking")
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(text = "Status: $statusText")

        if (transcriptText.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "You said: $transcriptText")
        }

        if (feedbackText.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "Feedback: $feedbackText")
        }

        errorMessage?.let { message ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "Error: $message")
        }
    }
}
