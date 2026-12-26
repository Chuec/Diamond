package dev.galeria.feature.files

import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.galeria.core.designsystem.EmptyState
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.files.Pin
import dev.galeria.media.library.toEntry

@Composable
fun VaultScreen(viewModel: FilesViewModel, onOpen: (MediaEntry) -> Unit, onBack: () -> Unit) {
    val state by viewModel.vault.collectAsState()
    val changing = state.choosingPin && state.hasPin
    BackHandler(changing) { viewModel.cancelNewPin() }
    Scaffold(topBar = {
        Bar("Zona segura", { if (changing) viewModel.cancelNewPin() else onBack() }) {
            if (state.unlocked && !changing) IconButton(viewModel::chooseNewPin) { Icon(Symbols.Key, "Cambiar PIN") }
        }
    }) { padding ->
        when {
            !state.hasPin || state.choosingPin -> NewPin(Modifier.padding(padding), viewModel::savePin)
            !state.unlocked -> EnterPin(state.error, viewModel, Modifier.padding(padding))
            state.items.isEmpty() -> EmptyState(Symbols.ShieldLock, "Aquí no hay nada todavía", "Mantén pulsada una foto y toca «Ocultar», o ábrela y busca en los tres puntos «Mover a la zona segura».", Modifier.padding(padding))
            else -> HeldGrid(state.items, padding) { it.toEntry()?.let(onOpen) }
        }
    }
}

@Composable
private fun PinField(value: String, label: String, error: String? = null, onDone: () -> Unit = {}, onChange: (String) -> Unit) = OutlinedTextField(
    value, { onChange(it.filter(Char::isDigit).take(12)) }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
    isError = error != null, supportingText = error?.let { { Text(it) } }, visualTransformation = PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { onDone() },
)

@Composable
private fun EnterPin(error: String?, viewModel: FilesViewModel, modifier: Modifier) {
    var pin by remember { mutableStateOf("") }
    val keyguard = LocalContext.current.getSystemService(KeyguardManager::class.java)
    val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) viewModel.chooseNewPin()
    }
    val submit = { if (Pin.isValid(pin)) { viewModel.unlock(pin); pin = "" } }
    Form(modifier) {
        PinField(pin, "PIN", error, submit) { pin = it }
        Button(submit, Modifier.fillMaxWidth(), enabled = Pin.isValid(pin)) { Text("Abrir") }
        if (viewModel.phoneRecovery) TextButton({
            @Suppress("DEPRECATION") // la alternativa moderna exige otra biblioteca para lo mismo
            keyguard.createConfirmDeviceCredentialIntent("Zona segura", "Confirma que eres tú para elegir un PIN nuevo")?.let(confirm::launch)
        }) { Text("Olvidé mi PIN") }
    }
}

@Composable
private fun NewPin(modifier: Modifier, onSave: (String, Boolean) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val hasPhoneLock = LocalContext.current.getSystemService(KeyguardManager::class.java).isDeviceSecure
    var recovery by remember { mutableStateOf(hasPhoneLock) }
    val different = again.length >= pin.length && again.isNotEmpty() && again != pin
    Form(modifier) {
        Text("Elige un PIN de ${Pin.MIN_LENGTH} a 12 números. Las fotos que guardes aquí desaparecerán de la galería y de las demás apps.")
        PinField(pin, "PIN nuevo") { pin = it }
        PinField(again, "Repite el PIN", if (different) "No coinciden" else null) { again = it }
        if (hasPhoneLock) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Si olvido el PIN, poder cambiarlo con el bloqueo del teléfono", Modifier.weight(1f))
            Switch(recovery, { recovery = it })
        }
        if (!recovery) Text("Si olvidas el PIN no habrá forma de recuperar estas fotos.", color = MaterialTheme.colorScheme.error)
        Text(
            "Importante: las fotos de la zona segura viven dentro de esta app. Sácalas antes de desinstalarla o de borrar sus datos, o se perderán.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button({ onSave(pin, recovery) }, Modifier.fillMaxWidth(), enabled = Pin.isValid(pin) && pin == again) { Text("Guardar PIN") }
    }
}

@Composable
private fun Form(modifier: Modifier, content: @Composable () -> Unit) = Column(
    modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).wrapContentWidth().widthIn(max = 460.dp).padding(24.dp), Arrangement.spacedBy(16.dp),
) {
    Box(Modifier.align(Alignment.CenterHorizontally).size(72.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), Alignment.Center) {
        Icon(Symbols.ShieldLockFill, null, Modifier.size(34.dp), MaterialTheme.colorScheme.primary)
    }
    content()
}
