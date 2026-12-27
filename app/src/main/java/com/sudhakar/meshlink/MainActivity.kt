package com.sudhakar.meshlink

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sudhakar.meshlink.ui.MeshPeersRoute
import com.sudhakar.meshlink.ui.theme.MeshLinkTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MeshLinkTheme {
                MeshPeersRoute()
            }
        }
    }
}
