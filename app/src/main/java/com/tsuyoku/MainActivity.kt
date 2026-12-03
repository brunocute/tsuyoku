package com.tsuyoku

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.tsuyoku.ui.AppNav
import com.tsuyoku.ui.theme.TsuyokuTheme

class MainActivity : ComponentActivity() {
    companion object {
        /** Route to open on launch, e.g. from the water widget. */
        const val EXTRA_ROUTE = "route"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TsuyokuTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppNav(startRoute = intent?.getStringExtra(EXTRA_ROUTE))
                }
            }
        }
    }
}
