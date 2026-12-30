import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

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
    val hasPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    if (hasPermission) {
        voiceLoop.startLoop()
    } else {
        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
}) {
    Text("Start Speaking")
}
