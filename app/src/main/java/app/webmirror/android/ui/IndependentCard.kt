package app.webmirror.android.ui

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.webmirror.android.MirrorService
import app.webmirror.android.independent.LaunchableApps
import rikka.shizuku.Shizuku

@Composable
internal fun IndependentCard(second: Boolean, onSelectMode: (Boolean) -> Unit, onStart: () -> Unit) {
    val context=LocalContext.current
    val service by MirrorService.state.collectAsState()
    var helper by remember { mutableStateOf("Checking Shizuku…") }
    var granted by remember { mutableStateOf(false) }
    fun refresh() {
        granted=try { Shizuku.pingBinder() && Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED } catch(_:Exception) { false }
        helper=if(granted) "Authorized • ready to bind" else "Needs Shizuku running and explicit permission"
    }
    DisposableEffect(Unit) {
        val received=Shizuku.OnBinderReceivedListener { refresh() }
        val dead=Shizuku.OnBinderDeadListener { refresh() }
        val permission=Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }
        Shizuku.addBinderReceivedListenerSticky(received)
        Shizuku.addBinderDeadListener(dead)
        Shizuku.addRequestPermissionResultListener(permission)
        refresh()
        onDispose { Shizuku.removeBinderReceivedListener(received); Shizuku.removeBinderDeadListener(dead); Shizuku.removeRequestPermissionResultListener(permission) }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("WebMirror Seeker • display mode", style=MaterialTheme.typography.titleMedium)
            Row { FilterChip(selected=second,onClick={ if(!service.running && !service.paused) onSelectMode(true) },label={ Text("Second display") });
                Spacer(Modifier.width(8.dp)); FilterChip(selected=!second,onClick={ if(!service.running && !service.paused) onSelectMode(false) },label={ Text("Mirror phone") }) }
            if(second) {
                Text(helper)
                Text("Android 14+: pair wireless debugging once in Shizuku, start Shizuku after reboot, then authorize this fork. No root. No fallback to mirroring.")
                Text("Browser audio is disabled. Touch supports up to ten pointers. Text uses Android virtual keyboard mapping; some Unicode and OEM IMEs are unsupported.")
                if(!granted) Button(onClick={
                    try { if(Shizuku.pingBinder()) Shizuku.requestPermission(701) else helper="Open Shizuku and start it with wireless debugging first." }
                    catch(e:Exception) { helper=e.message ?: "Shizuku unavailable" }
                }) { Text("Authorize Shizuku") }
                Button(enabled=granted && !service.running,onClick=onStart) { Text("Start second display") }
                service.encoder?.let { Text(it) }
                if(service.running && service.video?.independent==true) {
                    val apps=remember { LaunchableApps.list(context) }
                    var expanded by remember { mutableStateOf(false) }
                    Button(onClick={ expanded=!expanded }) { Text("Launch non-sensitive app on second display") }
                    if(expanded) apps.forEach { app ->
                        TextButton(onClick={ MirrorService.launchIndependent(context,app.component); expanded=false }) { Text(app.label) }
                    }
                    Text("The filter is conservative, not a guarantee. Never launch a wallet, banking, password or other sensitive app.")
                }
            } else Text("Mirror mode shares the physical phone screen and uses Android's capture consent.")
        }
    }
}
