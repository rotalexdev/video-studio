package com.rotalex.videostudio.androidapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface

/**
 * Android entry point. Backend coordinates arrive as intent
 * extras (`api_url`, `token`); the default URL targets the
 * emulator's host loopback (10.0.2.2), where `video-studio serve`
 * is expected to run during development.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val baseUrl = intent?.getStringExtra("api_url") ?: "http://10.0.2.2:8080"
        val token = intent?.getStringExtra("token")
        setContent {
            MaterialTheme {
                Surface {
                    AndroidStudioApp(baseUrl = baseUrl, token = token)
                }
            }
        }
    }
}
