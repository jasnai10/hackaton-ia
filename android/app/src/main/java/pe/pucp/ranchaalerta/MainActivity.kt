package pe.pucp.ranchaalerta

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import pe.pucp.ranchaalerta.ui.AppViewModel
import pe.pucp.ranchaalerta.ui.RanchaApp

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RanchaApp(vm) }
    }
}
