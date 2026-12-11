package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.ai.configureAppCheck
import com.example.ui.DristyAppRoot
import com.example.ui.viewmodel.DristyMainViewModel
import com.example.ui.viewmodel.DristyViewModelFactory
import com.example.ui.viewmodel.OperationsViewModel
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private lateinit var mainViewModel: DristyMainViewModel
    private lateinit var opsViewModel: OperationsViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE ViewModels or Compose UI
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val appContainer = (application as DristyApplication).container
        val factory = DristyViewModelFactory(appContainer)
        mainViewModel = ViewModelProvider(this, factory)[DristyMainViewModel::class.java]
        opsViewModel = ViewModelProvider(this, factory)[OperationsViewModel::class.java]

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

            DristyAppRoot(
                mainViewModel = mainViewModel,
                opsViewModel = opsViewModel,
                activity = this
            )
        }
    }
}
