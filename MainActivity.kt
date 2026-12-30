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
