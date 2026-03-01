package com.tararumpum.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.fragment.app.FragmentActivity
import com.tararumpum.mobile.repo.AppContainer
import com.tararumpum.mobile.ui.TaraRumPumNativeApp
import com.tararumpum.mobile.ui.theme.TaraRumPumTheme
import org.osmdroid.config.Configuration

class MainActivity : FragmentActivity() {
    private lateinit var container: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(applicationContext, getSharedPreferences("osmdroid", MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = BuildConfig.APP_USER_AGENT
        container = AppContainer(applicationContext)
        setContent {
            var darkTheme by rememberSaveable { mutableStateOf(true) }
            TaraRumPumTheme(darkTheme = darkTheme) {
                Surface {
                    TaraRumPumNativeApp(
                        container = container,
                        darkTheme = darkTheme,
                        onThemeChange = { darkTheme = it },
                    )
                }
            }
        }
    }

    @Deprecated("Facebook SDK activity result bridge")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (::container.isInitialized && container.providerAuthManager.onActivityResult(requestCode, resultCode, data)) {
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }
}
