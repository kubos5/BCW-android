package com.bcw.classeviva.wear.platform

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bcw.classeviva.platform.Notifier

/** Il permesso delle notifiche (da Wear OS 4). */
class NotificationPermission(private val context: Context, private val activity: Activity?) {
    var isGranted by mutableStateOf(Notifier.canNotify(context))
        internal set
    internal var launch: () -> Unit = {}
    private var opensSettings = false

    /** Chiede il permesso, se manca. */
    fun ask() {
        if (!isGranted && Build.VERSION.SDK_INT >= 33) launch()
    }

    /** Come `ask`, ma se Wear OS non lo chiede più apre le impostazioni dell'app. */
    fun request() {
        opensSettings = true
        ask()
    }

    internal fun answered(granted: Boolean) {
        isGranted = granted
        val refusedForever = !granted && Build.VERSION.SDK_INT >= 33 && activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == false
        if (refusedForever && opensSettings) runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        opensSettings = false
    }
}

@Composable
fun rememberNotificationPermission(): NotificationPermission {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val permission = remember(context) { NotificationPermission(context, activity) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), permission::answered)
    permission.launch = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    // Tornando dalle impostazioni di Wear OS.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permission.isGranted = Notifier.canNotify(context) }
    return permission
}
