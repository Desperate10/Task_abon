package ua.POE.Task_abon.presentation

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.setupWithNavController
import com.google.android.material.appbar.AppBarLayout
import dagger.hilt.android.AndroidEntryPoint
import ua.POE.Task_abon.R
import ua.POE.Task_abon.databinding.ActivityMainBinding
import ua.POE.Task_abon.update.AppUpdater
import ua.POE.Task_abon.update.UpdatePrompt
import javax.inject.Inject
import ua.POE.Task_abon.utils.UniversalInsetsHelper

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var updater: AppUpdater

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        val binding : ActivityMainBinding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val navHostFragment: NavHostFragment =
                supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment

        val navController: NavController = navHostFragment.navController

        val appBar = findViewById<AppBarLayout>(R.id.appBarLayout)
        UniversalInsetsHelper.applyTopInsets(appBar)

        WindowCompat.setDecorFitsSystemWindows(window, false)

        val appBarConfiguration = AppBarConfiguration(setOf(R.id.tasksFragment))
        binding.toolbar.setupWithNavController(navController, appBarConfiguration)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowHomeEnabled(true)

        // the home screen (design D1) draws its own header
        navController.addOnDestinationChangedListener { _, destination, _ ->
            appBar.visibility = if (destination.id == R.id.tasksFragment) View.GONE else View.VISIBLE
        }

        // the APK build offers new versions from the task server; the Play build offers nothing
        UpdatePrompt(this, updater).attach(this)
    }

}
