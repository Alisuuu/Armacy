package com.rk.activities.settings

import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import com.rk.components.compose.preferences.base.ProvideIsExpandedScreen
import com.rk.file.FileManager
import com.rk.resources.drawables
import com.rk.resources.strings
import com.rk.settings.Settings
import com.rk.theme.XedTheme
import com.rk.theme.currentTheme
import com.rk.utils.AppDialogHost
import com.rk.utils.toast
import java.io.File
import java.lang.ref.WeakReference

var snackbarHostStateRef: WeakReference<SnackbarHostState?> = WeakReference(null)

class SettingsActivity : AppCompatActivity() {
    val fileManager = FileManager(this)

    companion object {
        private var activityRef = WeakReference<SettingsActivity?>(null)
        var instance: SettingsActivity?
            get() = activityRef.get()
            private set(value) {
                activityRef = WeakReference(value)
            }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instance = this
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            window.attributes =
                window.attributes.apply {
                    layoutInDisplayCutoutMode =
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        } else {
                            android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        }
                }
        }
        setContent {
            XedTheme {
                AppDialogHost()

                val activeTheme = currentTheme.value
                val activeWallpaperPath =
                    Settings.theme_wallpaper.takeIf { it.isNotBlank() && File(it).isFile }
                        ?: activeTheme.backgrounds.firstOrNull { File(it).isFile }
                val wallpaperBitmap =
                    remember(activeWallpaperPath) {
                        activeWallpaperPath?.let { path ->
                            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
                        }
                    }
                val blurMod =
                    if (Settings.terminal_bg_blur > 0) {
                        Modifier.fillMaxSize().blur(Settings.terminal_bg_blur.dp)
                    } else {
                        Modifier.fillMaxSize()
                    }

                Box(modifier = Modifier.fillMaxSize()) {
                    if (wallpaperBitmap != null) {
                        Image(
                            bitmap = wallpaperBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = blurMod,
                        )
                    } else {
                        Image(
                            painter = painterResource(activeTheme.defaultWallpaperRes ?: drawables.armacy_wallpaper),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = blurMod,
                        )
                    }

                    Surface(color = Color.Transparent, modifier = Modifier.fillMaxSize()) {
                        ProvideIsExpandedScreen {
                        val navController = rememberNavController()
                        SettingsNavHost(activity = this@SettingsActivity, navController = navController)

                        val snackbarHostState = remember { SnackbarHostState() }
                        LaunchedEffect(snackbarHostState) { snackbarHostStateRef = WeakReference(snackbarHostState) }

                        LaunchedEffect(intent) {
                            if (intent.hasExtra("route")) {
                                val route = intent.getStringExtra("route")
                                if (route != null) {
                                    navController.navigate(route)
                                } else {
                                    toast(strings.unknown_err)
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}
