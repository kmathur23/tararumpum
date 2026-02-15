package com.tararumpum.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import com.tararumpum.mobile.repo.AppContainer
import com.tararumpum.mobile.ui.TaraRumPumNativeApp
import com.tararumpum.mobile.ui.theme.TaraRumPumTheme
import org.osmdroid.config.Configuration

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(applicationContext, getSharedPreferences("osmdroid", MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = BuildConfig.APP_USER_AGENT
        val container = AppContainer(applicationContext)
        setContent {
            TaraRumPumTheme {
                Surface {
                    TaraRumPumNativeApp(container)
                }
            }
        }
    }
}
