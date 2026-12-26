package dev.galeria.feature.files

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** Ejecuta la acción si ya hay permiso para mover archivos; si no, lo pide y la ejecuta al volver. */
@Composable
fun rememberFileAccess(canManage: () -> Boolean): (() -> Unit) -> Unit {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var explaining by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val finish = { val action = pending; pending = null; if (canManage()) action?.invoke() }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { finish() }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { finish() }

    if (explaining) AlertDialog(
        { explaining = false; pending = null }, title = { Text("Falta un permiso") },
        text = {
            Text(
                "Para borrar, renombrar o esconder fotos hechas con otras apps, Android pide el permiso «Acceso a todos los archivos». " +
                    "Se activa una sola vez. La app no tiene acceso a internet: nada sale de tu teléfono."
            )
        },
        dismissButton = { TextButton({ explaining = false; pending = null }) { Text("Ahora no") } },
        confirmButton = {
            TextButton({
                explaining = false
                if (Build.VERSION.SDK_INT >= 30) try {
                    settings.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", context.packageName, null)))
                } catch (_: ActivityNotFoundException) {
                    settings.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } else legacy.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
            }) { Text("Abrir ajustes") }
        },
    )
    return { action -> if (canManage()) action() else { pending = action; explaining = true } }
}
