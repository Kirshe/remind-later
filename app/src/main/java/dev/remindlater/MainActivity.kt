package dev.remindlater

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.remindlater.ui.RemindLaterScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { RemindLaterScreen(viewModel()) }
        val monitoring = (application as ReminderApp).wifiMonitoring
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                monitoring.armedArrivals.collect { if (it) monitoring.start() }
            }
        }
    }
}
