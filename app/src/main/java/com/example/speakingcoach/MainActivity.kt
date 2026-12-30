val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
) { isGranted ->
    if (isGranted) {
        voiceLoop.startLoop()
    } else {
        errorMessage = "Microphone permission is required."
    }
}

Button(onClick = {
    val hasMic = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
    if (hasMic) {
        voiceLoop.startLoop()
    } else {
        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
}) {
    Text("Start Speaking")
}
