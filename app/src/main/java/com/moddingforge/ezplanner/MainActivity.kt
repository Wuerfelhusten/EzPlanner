package com.moddingforge.ezplanner

import android.graphics.Color
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider

import androidx.compose.ui.platform.LocalConfiguration

import com.moddingforge.ezplanner.ui.i18n.RegionFormats
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.moddingforge.ezplanner.ui.EzApp
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.LocalUpdater
import com.moddingforge.ezplanner.ui.theme.EzTheme

/** AppCompatActivity so the per-app language is applied (and the activity recreated on change). */
class MainActivity : AppCompatActivity() {
    private val app get() = application as EzPlannerApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Transparent bars; EzTheme switches the icon color between light and dark.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            val settings by app.repository.settings.collectAsState(initial = null)
            // Wait for the stored look to avoid a flash of the default colors.
            val s = settings ?: return@setContent
            val locale = LocalConfiguration.current.locales[0]
            // Before the first frame, so every amount and date is shown in the right format right away.
            RegionFormats.apply(locale, s.datePattern, s.numberLocale, s.baseCurrency)

            EzTheme(s) {
                CompositionLocalProvider(
                    LocalRepository provides app.repository,
                    LocalUpdater provides app.updater,
                ) {
                    EzApp()
                }
            }
        }
        app.updater.checkOnStart()
        app.updater.checkWhatsNew()
    }

    override fun onResume() {
        super.onResume()
        // Also covers the app staying open over midnight: due orders are booked on return.
        app.bookDueStandingOrders()
    }
}
