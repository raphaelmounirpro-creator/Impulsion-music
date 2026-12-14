package be.raph.pulse

import android.Manifest
import android.app.Activity
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import be.raph.pulse.core.designsystem.PulseTheme
import be.raph.pulse.data.source.LocalDeleteResult
import be.raph.pulse.feature.MusicViewModel
import be.raph.pulse.feature.common.LibraryAccess
import be.raph.pulse.feature.settings.SettingsViewModel
import be.raph.pulse.navigation.PulseNavigation

class MainActivity : ComponentActivity() {
    private var playbackRequest by mutableStateOf<Intent?>(null)
    private val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receiveIntent(intent)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            PulseTheme {
                val model: MusicViewModel = viewModel()
                val settings: SettingsViewModel = viewModel()
                val deleteConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
                    model.onDeleteResult(result.resultCode == Activity.RESULT_OK)
                }
                val deletePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), model::onDeleteResult)
                val deleteRequest by model.deleteRequest.collectAsState()
                LaunchedEffect(deleteRequest) {
                    try {
                        when (val request = model.takeDeleteRequest()) {
                            is LocalDeleteResult.NeedsConsent -> deleteConsent.launch(IntentSenderRequest.Builder(request.sender).build())
                            LocalDeleteResult.NeedsStoragePermission -> deletePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            LocalDeleteResult.Deleted, null -> Unit
                        }
                    } catch (failure: IllegalStateException) {
                        model.onDeleteLaunchFailed(failure)
                    }
                }
                var allowed by remember { mutableStateOf(granted()) }
                LaunchedEffect(playbackRequest) {
                    val request = playbackRequest ?: return@LaunchedEffect
                    playbackRequest = null
                    if (granted()) model.playFromSearch(request.getStringExtra(SearchManager.QUERY).orEmpty().trim().take(256))
                    else model.error.value = "Autorisez l’accès à la musique avant de relancer la recherche."
                }
                // Once Android stops showing the request, only the app settings can grant access.
                var deniedPermanently by rememberSaveable { mutableStateOf(false) }
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result ->
                    allowed = result
                    deniedPermanently = !result && !shouldShowRequestPermissionRationale(permission)
                    if (result) model.refresh()
                }
                val owner = LocalLifecycleOwner.current
                DisposableEffect(owner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            allowed = granted()
                            if (allowed) deniedPermanently = false
                        }
                    }
                    owner.lifecycle.addObserver(observer)
                    onDispose { owner.lifecycle.removeObserver(observer) }
                }
                LaunchedEffect(owner, allowed) {
                    if (allowed) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        model.watchLibrary()
                    }
                }
                PulseNavigation(model, settings, LibraryAccess(allowed, deniedPermanently, { launcher.launch(permission) }, ::openAppSettings))
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveIntent(intent)
    }

    private fun receiveIntent(intent: Intent?) {
        if (intent?.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) playbackRequest = intent
        if (intent?.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT)?.let { (application as PulseApplication).sharedLink.value = it }
    }

    private fun granted() = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
}
