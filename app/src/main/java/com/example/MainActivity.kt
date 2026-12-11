package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.ai.configureAppCheck
import com.example.ui.DristyAppRoot
import com.example.ui.LocalSafDocumentController
import com.example.ui.SafDocumentController
import com.example.ui.formatPickerLaunchError
import com.example.ui.viewmodel.DristyMainViewModel
import com.example.ui.viewmodel.DristyViewModelFactory
import com.example.ui.viewmodel.OperationsViewModel
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private lateinit var mainViewModel: DristyMainViewModel
    private lateinit var opsViewModel: OperationsViewModel

    private val openKeyDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            mainViewModel.onKeyFilePicked(applicationContext, uri)
        } else {
            mainViewModel.onKeyPickerCancelled()
        }
    }

    private val openSftpUploadLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            opsViewModel.uploadFromUris(applicationContext, uris)
        }
    }

    private val createSftpDownloadLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        opsViewModel.completePendingDownload(uri)
    }

    private val importConfigLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            mainViewModel.importConfigFromUri(applicationContext, uri)
        }
    }

    private val exportConfigLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            mainViewModel.exportConfigToUri(applicationContext, uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE ViewModels or Compose UI
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val appContainer = (application as DristyApplication).container
        val factory = DristyViewModelFactory(appContainer)
        mainViewModel = ViewModelProvider(this, factory)[DristyMainViewModel::class.java]
        opsViewModel = ViewModelProvider(this, factory)[OperationsViewModel::class.java]

        val safDocumentController = object : SafDocumentController {
            override fun pickKeyFile() {
                appContainer.biometricLockManager.suppressNextBackgroundLock()
                runCatching {
                    openKeyDocumentLauncher.launch(arrayOf("*/*"))
                }.onFailure { err ->
                    appContainer.biometricLockManager.clearBackgroundLockSuppression()
                    mainViewModel.onKeyPickerError(formatPickerLaunchError(err))
                }
            }

            override fun pickSftpUploadFiles() {
                appContainer.biometricLockManager.suppressNextBackgroundLock()
                runCatching {
                    openSftpUploadLauncher.launch(arrayOf("*/*"))
                }.onFailure { err ->
                    appContainer.biometricLockManager.clearBackgroundLockSuppression()
                    opsViewModel.reportSftpPickerError(formatPickerLaunchError(err))
                }
            }

            override fun createSftpDownloadFile(suggestedName: String) {
                appContainer.biometricLockManager.suppressNextBackgroundLock()
                runCatching {
                    createSftpDownloadLauncher.launch(suggestedName.ifBlank { "download.bin" })
                }.onFailure { err ->
                    appContainer.biometricLockManager.clearBackgroundLockSuppression()
                    opsViewModel.clearPendingDownload()
                    opsViewModel.reportSftpPickerError(formatPickerLaunchError(err))
                }
            }

            override fun importServerConfigJson() {
                appContainer.biometricLockManager.suppressNextBackgroundLock()
                runCatching {
                    importConfigLauncher.launch(arrayOf("*/*"))
                }.onFailure { err ->
                    appContainer.biometricLockManager.clearBackgroundLockSuppression()
                    mainViewModel.reportStatusMessage(formatPickerLaunchError(err))
                }
            }

            override fun exportServerConfigJson(suggestedName: String) {
                appContainer.biometricLockManager.suppressNextBackgroundLock()
                runCatching {
                    exportConfigLauncher.launch(suggestedName.ifBlank { "dristy-config.json" })
                }.onFailure { err ->
                    appContainer.biometricLockManager.clearBackgroundLockSuppression()
                    mainViewModel.reportStatusMessage(formatPickerLaunchError(err))
                }
            }
        }

        // Lifecycle observer for Biometric Auto-Lock timeout & KeepScreenOn
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                appContainer.biometricLockManager.onBackgrounded()
            }

            override fun onStart(owner: LifecycleOwner) {
                lifecycleScope.launch {
                    val settings = appContainer.repository.getSettingsSnapshot()
                    appContainer.biometricLockManager.onForegrounded(
                        biometricLockEnabled = settings.biometricLockEnabled,
                        autoLockTimeoutSec = settings.autoLockTimeoutSec
                    )
                }
            }
        })

        setContent {
            val settings = mainViewModel.settings.collectAsStateWithLifecycle().value
            if (settings.keepScreenOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            CompositionLocalProvider(LocalSafDocumentController provides safDocumentController) {
                DristyAppRoot(
                    mainViewModel = mainViewModel,
                    opsViewModel = opsViewModel,
                    activity = this
                )
            }
        }
    }
}
