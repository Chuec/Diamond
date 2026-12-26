package dev.galeria.core.designsystem

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.files.renamed

@Composable
fun RenameDialog(item: MediaEntry, onRename: (String) -> Unit, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(item.name.substringBeforeLast('.')) }
    val extension = item.name.substringAfterLast('.', "")
    val valid = renamed(item.name, name) != null
    AlertDialog(
        onClose, title = { Text("Renombrar") },
        confirmButton = { TextButton({ onRename(name) }, enabled = valid) { Text("Guardar") } }, dismissButton = { TextButton(onClose) { Text("Cancelar") } },
        text = {
            OutlinedTextField(
                name, { name = it }, singleLine = true, isError = !valid, label = { Text("Nombre") },
                suffix = { if (extension.isNotEmpty()) Text(".$extension") }, supportingText = { if (!valid) Text("Ese nombre no es válido") },
            )
        },
    )
}
