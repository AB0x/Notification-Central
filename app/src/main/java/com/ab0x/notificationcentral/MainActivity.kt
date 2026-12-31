package com.ab0x.notificationcentral

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ab0x.notificationcentral.ui.Root
import com.ab0x.notificationcentral.ui.NcTheme

class NcApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { NcTheme { Root() } }
    }

    override fun onResume() {
        super.onResume()
        Access.rebind(this)
        Repo.refresh()
    }

    override fun onPause() {
        super.onPause()
        Sounds.stop()
    }
}
