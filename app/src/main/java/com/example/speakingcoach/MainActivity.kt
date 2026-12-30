package com.example.speakingcoach

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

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
    val scope = rememberCoroutineScope()
    val authManager = remember { OpenRouterAuthManager() }
    val prefs = remember {
        context.getSharedPreferences("speaking_coach_prefs", Context.MODE_PRIVATE)
    }

    var savedApiKey by remember {
        mutableStateOf(prefs.getString("openrouter_api_key", "")?.trim().orEmpty())
    }
    var isConnecting by remember { mutableStateOf(false) }

    var loopState by remember { mutableStateOf(LoopState.IDLE) }
    var transcriptText by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<CoachResponse?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val voiceLoopManager = remember(savedApiKey) {
        VoiceLoopManager(
            context = context,
            apiKey = savedApiKey,
            onStateChange = { state -> loopState = state },
            onTranscript = { transcript -> transcriptText = transcript },
            onFeedback = { response ->
                errorMessage = null
                feedback = response
            },
            onError = { error -> errorMessage = error }
        )
    }

    DisposableEffect(voiceLoopManager) {
        onDispose {
            voiceLoopManager.release()
        }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        if (savedApiKey.isBlank()) {
            Button(
                onClick = {
                    isConnecting = true
                    errorMessage = null
                    scope.launch {
                        authManager.authenticate(context)
                            .onSuccess { key ->
                                prefs.edit().putString("openrouter_api_key", key).apply()
                                savedApiKey = key
                                isConnecting = false
                            }
                            .onFailure { err ->
                                errorMessage = err.message ?: "Connection failed."
                                isConnecting = false
                            }
                    }
                },
                enabled = !isConnecting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isConnecting) "Waiting for OpenRouter..." else "Connect with OpenRouter")
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "OpenRouter: Connected", fontWeight = FontWeight.Medium)
                OutlinedButton(
                    onClick = {
                        voiceLoopManager.stopLoop()
                        prefs.edit().remove("openrouter_api_key").apply()
                        savedApiKey = ""
                    }
                ) {
                    Text("Disconnect")
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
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
                },
                enabled = savedApiKey.isNotBlank() && loopState == LoopState.IDLE
            ) {
                Text("Start Speaking")
            }

            OutlinedButton(
                onClick = { voiceLoopManager.stopLoop() },
                enabled = loopState != LoopState.IDLE
            ) {
                Text("Stop")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(text = "Status: ${loopState.name}", fontWeight = FontWeight.Bold)

        if (transcriptText.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = "You said: $transcriptText")
        }

        feedback?.let { fb ->
            Spacer(modifier = Modifier.height(12.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(text = "Coach: ${fb.reply}", fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = "Better phrasing: ${fb.correctedSentence}")
                    if (fb.tip.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = "Tip: ${fb.tip}")
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = "Filler words: ${fb.fillerCount}")
                }
            }
        }

        errorMessage?.let { message ->
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = "Error: $message")
        }
    }
}
