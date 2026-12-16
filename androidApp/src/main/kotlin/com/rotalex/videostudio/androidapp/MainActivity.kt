package com.rotalex.videostudio.androidapp
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.rotalex.videostudio.shared.StudioDarkColorScheme
import com.rotalex.videostudio.shared.StudioLightColorScheme


/**
 * Android entry point.
 *
 * Backend coordinates come from secure in-app storage (URL in
 * private preferences, token encrypted in [SecureTokenStore]). The
 * historical intent extras (`api_url`/`token`) are honored only in
 * debuggable builds, where they also seed the stored configuration;
 * release builds ignore extras entirely and, without stored
 * configuration, show [EndpointConfigScreen] instead of connecting
 * anywhere (in particular, never to the emulator-host default).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isDebuggable =
            (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val tokenStore = SecureTokenStore(this)
        val intentUrl = intent?.getStringExtra("api_url")
        val intentToken = intent?.getStringExtra("token")

        fun resolve() =
            StudioEndpointResolver.resolve(
                isDebuggable = isDebuggable,
                storedBaseUrl = prefs.getString(KEY_BASE_URL, null),
                storedToken = tokenStore.load(),
                intentBaseUrl = intentUrl,
                intentToken = intentToken,
            )

        // Debug migration path: extras supplied once via adb are
        // persisted so later launches use stored configuration.
        val initial = resolve()
        if (
            shouldPersistIntentEndpoint(
                isDebuggable = isDebuggable,
                resolution = initial,
                storedBaseUrl = prefs.getString(KEY_BASE_URL, null),
                intentUrl = intentUrl,
                intentToken = intentToken,
            )
        ) {
            val configured = initial as EndpointResolution.Configured
            prefs.edit().putString(KEY_BASE_URL, configured.config.baseUrl).apply()
            tokenStore.save(configured.config.token)
        }

        var resolution by mutableStateOf(initial)
        setContent {
            val dark = isSystemInDarkTheme()
            val scheme =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val context = this@MainActivity
                    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                } else if (dark) {
                    StudioDarkColorScheme
                } else {
                    StudioLightColorScheme
                }
            MaterialTheme(colorScheme = scheme) {
                Surface {
                    when (val current = resolution) {
                        is EndpointResolution.Configured ->
                            AndroidStudioApp(
                                baseUrl = current.config.baseUrl,
                                token = current.config.token,
                            )
                        EndpointResolution.Missing ->
                            EndpointConfigScreen(
                                onSave = { baseUrl, token ->
                                    prefs.edit().putString(KEY_BASE_URL, baseUrl).apply()
                                    tokenStore.save(token)
                                    resolution = resolve()
                                },
                            )
                    }
                }
            }
        }
    }

    private companion object {
        const val PREFS_NAME = "studio-endpoint"
        const val KEY_BASE_URL = "base_url"
    }
}

/**
 * Shown when no endpoint is configured (the release-build state on
 * first launch). Saving persists the URL in private preferences and
 * the token encrypted via [SecureTokenStore]; neither value is ever
 * written to logs, and the token never enters a URL.
 */
@Composable
private fun EndpointConfigScreen(onSave: (baseUrl: String, token: String?) -> Unit) {
    var baseUrl by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(16.dp),
    ) {
        Text("Video Studio", style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "No studio endpoint is configured on this device. Enter the " +
                "address of a running studio backend (for example " +
                "\"https://studio.example.com\") and its access token. " +
                "Both are stored only on this device.",
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Studio URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("Access token") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let { message ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(message, color = MaterialTheme.colorScheme.error)
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = {
                when (val validation = validateEndpointInput(baseUrl, token)) {
                    is EndpointInputValidation.Invalid ->
                        error = validation.message
                    is EndpointInputValidation.Valid -> {
                        error = null
                        onSave(validation.baseUrl, validation.token)
                    }
                }
            },
        ) { Text("Save configuration") }
    }
}
