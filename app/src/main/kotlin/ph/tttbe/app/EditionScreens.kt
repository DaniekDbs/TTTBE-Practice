package ph.tttbe.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable fun UpdatesScreen(host: MainActivity) {
    val updates=host.app.updates; val status by updates.state.collectAsState(); val release=status.release
    Title("Updates")
    Text("Practice ${updates.installedName}",style=MaterialTheme.typography.headlineMedium)
    HorizontalDivider(); Line("Latest stable edition",release?.name ?: "Not yet verified")
    Line("Last successful check",if(status.checked>0) DateFormat.getDateTimeInstance().format(Date(status.checked)) else "Not checked yet")
    if(status.message.isNotBlank()) Copy(if(release!=null && release.code<=updates.installedCode && status.message=="A new edition is available.") "You’re up to date." else status.message)
    if(release!=null && release.code>updates.installedCode) {
        Primary(if(status.ready) "Install verified update" else "Update to ${release.name}",!status.busy){host.installUpdate()}
        Secondary("Check now",!status.busy){updates.check(true)}
    } else Primary("Check now",!status.busy){updates.check(true)}
    Section("Update checks")
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=status.automatic,role=Role.Switch,onValueChange=updates::automatic),verticalAlignment=Alignment.CenterVertically) {
        Text("Automatically check GitHub",Modifier.weight(1f)); Switch(status.automatic,null)
    }
    Copy("Once a day when you open Practice. Only release information is requested. Your questions and answers stay on this device.")
    Copy("Downloads start only when you choose Update. Android asks before installing.")
}

@Composable fun EditionNotice(host: MainActivity) {
    val updates=host.app.updates;val status by updates.state.collectAsState(); val release=status.release ?: return
    val alarm by host.app.occurrence.collectAsState();if(release.code<=updates.installedCode || alarm!=null || !host.quietForUpdate())return
    val show=remember(release.code){!updates.announced(release.code)}
    if(show){HorizontalDivider();Section("Practice ${release.name} is available");Secondary("View update"){host.page=Page.Updates};LaunchedEffect(release.code){updates.markAnnounced(release.code)}}
}

@Composable fun ReminderAccess(host: MainActivity) {
    val app=host.app; val access=host.accessRevision
    Title("Set up reminders"); Copy("You can study without these permissions. Choose what you want Practice to do outside the app.")
    key(access) {
        val notices=app.noticesAllowed(); Line("Bedtime and morning notifications",if(notices) "Allowed" else "Off · check in by opening Practice")
        if(!notices) Secondary("Allow notifications"){if(Build.VERSION.SDK_INT>=33 && host.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) host.askOne(Manifest.permission.POST_NOTIFICATIONS) else host.notifyPermission()}
        if(host.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            HorizontalDivider();Line("Quiet during phone calls",if(app.phoneAllowed()) "Allowed" else "Allow call-state access so the wake sound yields to a call. No contacts or call history are requested.")
            if(!app.phoneAllowed())Secondary("Allow call-state access"){host.askOne(Manifest.permission.READ_PHONE_STATE)}
        }
        if(Build.VERSION.SDK_INT>=31){HorizontalDivider();Line("Alarms & reminders",if(app.exactAllowed()) "Precise timing is allowed" else "Android controls whether the morning alarm can run on time.");if(!app.exactAllowed())Secondary("Open alarm access"){host.exactAccess()}}
    }
    Copy("Permissions alone never arm continuous sound. Android asks about installing updates only if you choose to download one.")
    if(app.started) Primary("Done"){host.back()} else {
        Primary("Continue to alarm setup"){host.page=Page.Enroll}
        Secondary("Continue to Practice without setup",!host.busy){host.startWithoutAlarm()}
    }
}
