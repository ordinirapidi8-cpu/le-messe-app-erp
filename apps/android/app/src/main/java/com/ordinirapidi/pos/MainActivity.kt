package com.ordinirapidi.pos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.ordinirapidi.pos.ui.nav.AppNav
import com.ordinirapidi.pos.ui.theme.RestaurantPOSTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RestaurantPOSTheme {
                AppNav()
            }
        }
    }
}
