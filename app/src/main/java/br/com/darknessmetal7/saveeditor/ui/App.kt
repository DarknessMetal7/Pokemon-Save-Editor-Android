package br.com.darknessmetal7.saveeditor.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.darknessmetal7.saveeditor.R
import br.com.darknessmetal7.saveeditor.data.GameData
import br.com.darknessmetal7.saveeditor.data.Legality
import br.com.darknessmetal7.saveeditor.model.Build
import br.com.darknessmetal7.saveeditor.model.CloneDestination
import br.com.darknessmetal7.saveeditor.model.SaveInfo
import br.com.darknessmetal7.saveeditor.nativo.NativeEngine
import br.com.darknessmetal7.saveeditor.nativo.NativeInit
import br.com.darknessmetal7.saveeditor.storage.BackupRecord
import br.com.darknessmetal7.saveeditor.storage.EditApplier
import br.com.darknessmetal7.saveeditor.storage.FileBackupStore
import br.com.darknessmetal7.saveeditor.storage.SafSaveRepository
import br.com.darknessmetal7.saveeditor.storage.SaveTransaction
import br.com.darknessmetal7.saveeditor.storage.TransactionOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { INICIO, SAVE, CLONAR, EDITAR, SOBRE }

data class ConfirmRequest(
    val title: String,
    val body: String,
    val label: String,
    val applier: EditApplier,
)

data class InfoDialog(
    val title: String,
    val body: String,
    val showSaveCopy: Boolean = false,
    val showExportBackup: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { SafSaveRepository(context) }
    val backupStore = remember { FileBackupStore(context) }
    val transaction = remember { SaveTransaction(backupStore) }

    var data by remember { mutableStateOf<GameData?>(null) }
    var legality by remember { mutableStateOf<Legality?>(null) }
    var initError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var screen by remember { mutableStateOf(Screen.INICIO) }

    var picked by remember { mutableStateOf<SafSaveRepository.PickedSave?>(null) }
    var saveBytes by remember { mutableStateOf<ByteArray?>(null) }
    var saveInfo by remember { mutableStateOf<SaveInfo?>(null) }
    var unknownMessage by remember { mutableStateOf<String?>(null) }

    var confirm by remember { mutableStateOf<ConfirmRequest?>(null) }
    var dialog by remember { mutableStateOf<InfoDialog?>(null) }
    var lastBackup by remember { mutableStateOf<BackupRecord?>(null) }
    var pendingCopy by remember { mutableStateOf<ByteArray?>(null) }
    var pendingExport by remember { mutableStateOf<ByteArray?>(null) }

    var editBuild by remember { mutableStateOf<Build?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var destination by remember {
        mutableStateOf<CloneDestination>(CloneDestination.FirstFreeBox)
    }
    var freeBox by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            try {
                val json = context.assets.open("dados.json")
                    .bufferedReader().use { it.readText() }
                val parsed = GameData.parse(json)
                Sprites.ensureLoaded(context)
                val error = NativeInit.ensure(context)
                withContext(Dispatchers.Main) {
                    data = parsed
                    legality = Legality(parsed)
                    initError = error
                    loading = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    initError = "Falha ao carregar os dados embutidos: ${e.message}"
                    loading = false
                }
            }
        }
    }

    fun showOutcome(outcome: TransactionOutcome) {
        outcome.backup?.let { lastBackup = it }
        when (outcome) {
            is TransactionOutcome.Written -> {
                saveBytes = outcome.modified
                scope.launch {
                    val info = withContext(Dispatchers.IO) {
                        NativeEngine.inspect(outcome.modified)
                    }
                    if (info != null) saveInfo = info
                }
                dialog = InfoDialog(
                    "Pronto!",
                    outcome.summary + "\n\nGravado no arquivo original e " +
                        "verificado por releitura. Backup criado: " +
                        "${outcome.backup.id} (você pode exportar).",
                    showExportBackup = true,
                )
                if (screen == Screen.EDITAR) screen = Screen.SAVE
            }
            is TransactionOutcome.CopyReady -> {
                pendingCopy = outcome.modified
                dialog = InfoDialog(
                    "Cópia editada pronta",
                    outcome.summary + "\n\nEste arquivo não pôde ser gravado " +
                        "diretamente (sem permissão de escrita). Salve a " +
                        "cópia editada e substitua o save manualmente, com " +
                        "o emulador fechado. Backup criado: ${outcome.backup.id}.",
                    showSaveCopy = true,
                    showExportBackup = true,
                )
            }
            is TransactionOutcome.Refused -> {
                dialog = InfoDialog(
                    "Não foi feito",
                    outcome.reason,
                    showExportBackup = outcome.backup != null,
                )
            }
            is TransactionOutcome.FailedRestored -> {
                dialog = InfoDialog(
                    "Falha — original restaurado",
                    outcome.reason,
                    showExportBackup = true,
                )
            }
            is TransactionOutcome.FailedRestoreFailed -> {
                dialog = InfoDialog(
                    "Atenção",
                    outcome.reason + "\n\nBackup: ${outcome.backup.id}. " +
                        "Exporte o backup e restaure manualmente.",
                    showExportBackup = true,
                )
            }
        }
    }

    fun runTransaction(request: ConfirmRequest) {
        val original = saveBytes ?: return
        val current = picked ?: return
        busy = true
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                transaction.execute(
                    original = original,
                    label = request.label,
                    applier = request.applier,
                    writer = if (current.writable) {
                        repository.writerFor(current.uri)
                    } else {
                        null
                    },
                )
            }
            busy = false
            showOutcome(outcome)
        }
    }

    val openSaveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        unknownMessage = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val reg = repository.registerPicked(uri)
                    val bytes = repository.readAll(uri)
                    val info = NativeEngine.inspect(bytes)
                    Triple(reg, bytes, info)
                }
                picked = result.first
                if (result.third == null) {
                    saveBytes = null
                    saveInfo = null
                    unknownMessage = "O arquivo \"${result.first.displayName}\" " +
                        "(${result.first.size} bytes) não foi reconhecido como " +
                        "save de Pokémon Gen 1 a 7 pelo motor (PKSM-Core). " +
                        "Pode ser Gen 8/9, Let's Go, outro jogo ou arquivo " +
                        "errado. Nada foi escrito."
                    screen = Screen.INICIO
                } else {
                    saveBytes = result.second
                    saveInfo = result.third
                    screen = Screen.SAVE
                }
            } catch (e: Exception) {
                unknownMessage = "Não consegui ler o arquivo: ${e.message}. " +
                    "Nada foi escrito."
            } finally {
                busy = false
            }
        }
    }

    val saveCopyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        val bytes = pendingCopy
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { repository.writeCopyAndVerify(uri, bytes) }
                    .getOrDefault(false)
            }
            busy = false
            if (ok) {
                pendingCopy = null
                dialog = InfoDialog(
                    "Cópia salva",
                    "A cópia editada foi salva e verificada. Substitua o " +
                        "save do emulador por ela com o emulador fechado, e " +
                        "guarde o backup do original.",
                )
                if (screen == Screen.EDITAR) screen = Screen.SAVE
            } else {
                dialog = InfoDialog(
                    "Falha ao salvar a cópia",
                    "Não consegui gravar/verificar a cópia no destino " +
                        "escolhido. Tente outro local.",
                    showSaveCopy = true,
                )
            }
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        val bytes = pendingExport
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { repository.writeCopyAndVerify(uri, bytes) }
                    .getOrDefault(false)
            }
            busy = false
            pendingExport = null
            dialog = InfoDialog(
                if (ok) "Backup exportado" else "Falha ao exportar",
                if (ok) {
                    "Backup salvo e verificado no local escolhido."
                } else {
                    "Não consegui gravar o backup no destino escolhido."
                },
            )
        }
    }

    fun exportLastBackup() {
        val backup = lastBackup ?: return
        scope.launch {
            pendingExport = withContext(Dispatchers.IO) {
                runCatching { backupStore.readBackup(backup.id) }.getOrNull()
            }
            if (pendingExport != null) {
                exportBackupLauncher.launch(backup.id)
            } else {
                dialog = InfoDialog("Backup não encontrado", "O arquivo de backup sumiu do app.")
            }
        }
    }

    BackHandler(enabled = screen != Screen.INICIO) {
        screen = when (screen) {
            Screen.EDITAR -> Screen.CLONAR
            Screen.CLONAR -> Screen.SAVE
            Screen.SOBRE -> if (saveInfo != null) Screen.SAVE else Screen.INICIO
            else -> Screen.INICIO
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pokémon Save Editor") },
                actions = {
                    TextButton(onClick = { screen = Screen.SOBRE }) {
                        Text("Sobre")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Superficie,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (loading || busy) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.width(12.dp))
                    Text(if (loading) "Carregando dados e motor..." else "Trabalhando com segurança...")
                }
            }

            val gameData = data
            val leg = legality
            when {
                gameData == null || leg == null -> {
                    if (!loading) {
                        Text(
                            initError ?: "Dados não carregados.",
                            color = VermelhoVitrine,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                screen == Screen.SOBRE -> AboutScreen()
                screen == Screen.INICIO -> HomeScreen(
                    initError = initError,
                    unknownMessage = unknownMessage,
                    busy = busy,
                    onChoose = { openSaveLauncher.launch(arrayOf("*/*")) },
                )
                screen == Screen.SAVE && saveInfo != null && picked != null -> {
                    SaveScreen(
                        data = gameData,
                        picked = picked!!,
                        info = saveInfo!!,
                        busy = busy,
                        hasBackup = lastBackup != null,
                        onConfirm = { confirm = it },
                        onClone = { screen = Screen.CLONAR },
                        onChooseAnother = { openSaveLauncher.launch(arrayOf("*/*")) },
                        onExportBackup = { exportLastBackup() },
                    )
                }
                screen == Screen.CLONAR && saveInfo != null -> {
                    CloneListScreen(
                        data = gameData,
                        legality = leg,
                        generation = saveInfo!!.generation,
                        onBack = { screen = Screen.SAVE },
                        onSelect = { title, build ->
                            editTitle = title
                            editBuild = build
                            destination = CloneDestination.FirstFreeBox
                            freeBox = null
                            val bytes = saveBytes
                            if (bytes != null) {
                                scope.launch {
                                    freeBox = withContext(Dispatchers.IO) {
                                        NativeEngine.findFreeBox(bytes)
                                    }
                                }
                            }
                            screen = Screen.EDITAR
                        },
                    )
                }
                screen == Screen.EDITAR && saveInfo != null && editBuild != null -> {
                    EditBuildScreen(
                        data = gameData,
                        legality = leg,
                        generation = saveInfo!!.generation,
                        title = editTitle,
                        build = editBuild!!,
                        party = saveInfo!!.party,
                        freeBox = freeBox,
                        destination = destination,
                        busy = busy,
                        onBuildChange = { editBuild = it },
                        onDestinationChange = { destination = it },
                        onBack = { screen = Screen.CLONAR },
                        onClonePressed = { build, dest ->
                            val bytes = saveBytes ?: return@EditBuildScreen
                            busy = true
                            scope.launch {
                                // Gate nativo ANTES da confirmacao.
                                val reason = withContext(Dispatchers.IO) {
                                    NativeEngine.gateReason(bytes, build)
                                }
                                busy = false
                                if (reason != null) {
                                    dialog = InfoDialog(
                                        "Não injeta neste jogo",
                                        "O motor recusou esta build para este " +
                                            "jogo: $reason\n\nNada foi escrito.",
                                    )
                                } else {
                                    val destText = when (dest) {
                                        is CloneDestination.FirstFreeBox ->
                                            "primeiro espaço livre da caixa" +
                                                (freeBox?.let {
                                                    " (caixa ${it.first + 1}, " +
                                                        "espaço ${it.second + 1})"
                                                } ?: "")
                                        is CloneDestination.PartySlot ->
                                            "slot ${dest.slot + 1} do time " +
                                                "(substituindo quem está lá)"
                                    }
                                    confirm = ConfirmRequest(
                                        title = "Clonar ${gameData.speciesName(build.species)}?",
                                        body = "Destino: $destText.\n\n" +
                                            "Será criado um backup verificado " +
                                            "antes de gravar, a edição será feita " +
                                            "numa cópia e verificada (checksum + " +
                                            "destino) antes de tocar no arquivo.",
                                        label = "clone-${build.species}",
                                        applier = NativeEngine.cloneApplier(build, dest),
                                    )
                                }
                            }
                        },
                    )
                }
                else -> HomeScreen(
                    initError = initError,
                    unknownMessage = unknownMessage,
                    busy = busy,
                    onChoose = { openSaveLauncher.launch(arrayOf("*/*")) },
                )
            }
        }
    }

    confirm?.let { request ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(request.title) },
            text = {
                Text(
                    request.body + "\n\nFeche o emulador antes de gravar e " +
                        "teste primeiro num save descartável.",
                )
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    onClick = {
                        confirm = null
                        runTransaction(request)
                    },
                ) { Text("Gravar com backup") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("Cancelar") }
            },
        )
    }

    dialog?.let { info ->
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(info.title) },
            text = { Text(info.body) },
            confirmButton = {
                Row {
                    if (info.showSaveCopy && pendingCopy != null) {
                        Button(onClick = {
                            dialog = null
                            saveCopyLauncher.launch(
                                "save-editado-" +
                                    (picked?.displayName ?: "pokemon.bin"),
                            )
                        }) { Text("Salvar cópia editada") }
                        Spacer(Modifier.width(8.dp))
                    }
                    if (info.showExportBackup && lastBackup != null) {
                        OutlinedButton(onClick = {
                            dialog = null
                            exportLastBackup()
                        }) { Text("Exportar backup") }
                        Spacer(Modifier.width(8.dp))
                    }
                    TextButton(onClick = { dialog = null }) { Text("OK") }
                }
            },
        )
    }
}

@Composable
private fun HomeScreen(
    initError: String?,
    unknownMessage: String?,
    busy: Boolean,
    onChoose: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.banner),
            contentDescription = "Banner Pokémon Save Editor",
            modifier = Modifier.fillMaxWidth().height(140.dp),
        )
        Text(
            "Editor de saves de Pokémon Gen 1 a 7 (emuladores)",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Escolha o arquivo de save do seu emulador. O app reconhece o " +
                "jogo pelo conteúdo (motor PKSM-Core), mostra seu time e só " +
                "grava depois de backup verificado, edição numa cópia e " +
                "verificação de checksum. Conteúdo que não existe no jogo " +
                "carregado fica só para ver: visível, mas nunca injetado.",
        )
        Card(colors = CardDefaults.cardColors(containerColor = Superficie2)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Antes de usar", fontWeight = FontWeight.Bold, color = AmareloAviso)
                Text("• Feche o emulador antes de gravar (senão ele pode sobrescrever o save).")
                Text("• Teste primeiro num save descartável/cópia, nunca direto no seu save principal.")
                Text("• Este app ainda não foi testado no Redmi 13C nem em saves reais.")
                Text("• Gen 8/9 e Let's Go não são suportados e são recusados sem escrever.")
            }
        }
        if (initError != null) {
            Text(initError, color = VermelhoVitrine)
        }
        if (unknownMessage != null) {
            Text(unknownMessage, color = VermelhoVitrine)
        }
        Button(
            onClick = onChoose,
            enabled = !busy && initError == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Escolher arquivo de save")
        }
        Text(
            "Sem internet e sem permissão ampla de armazenamento: você " +
                "escolhe o arquivo pelo seletor do Android (SAF) e só ele " +
                "pode ser lido/gravado.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SaveScreen(
    data: GameData,
    picked: SafSaveRepository.PickedSave,
    info: SaveInfo,
    busy: Boolean,
    hasBackup: Boolean,
    onConfirm: (ConfirmRequest) -> Unit,
    onClone: () -> Unit,
    onChooseAnother: () -> Unit,
    onExportBackup: () -> Unit,
) {
    var moneyText by remember(info.money) { mutableStateOf(info.money.toString()) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(info.gameName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "Arquivo: ${picked.displayName} (${picked.size} bytes)\n" +
                "Geração: ${info.generation} • " +
                "Checksum inicial: ${if (info.checksumsOk) "válido" else "INVÁLIDO (aviso)"}\n" +
                "Escrita direta: ${if (picked.writable) "permitida" else "não permitida (usará cópia editada)"}",
        )
        if (!info.checksumsOk) {
            Text(
                "Aviso: o checksum do save já estava inválido ao abrir. " +
                    "Editar re-assina o save, mas teste num save descartável " +
                    "e guarde o backup.",
                color = AmareloAviso,
            )
        }

        Card(colors = CardDefaults.cardColors(containerColor = Superficie)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Dinheiro: ${info.money} (máximo ${info.moneyMax})", fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = moneyText,
                        onValueChange = { moneyText = it.filter { c -> c.isDigit() }.take(7) },
                        label = { Text("Novo valor") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { moneyText = info.moneyMax.toString() }) {
                        Text("Máximo")
                    }
                }
                val value = moneyText.toLongOrNull()
                Button(
                    enabled = !busy && value != null && value in 0..info.moneyMax &&
                        value != info.money,
                    onClick = {
                        if (value != null) {
                            onConfirm(
                                ConfirmRequest(
                                    "Definir dinheiro para $value?",
                                    "O valor atual é ${info.money}.",
                                    "dinheiro",
                                    NativeEngine.moneyApplier(value),
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Gravar dinheiro (com backup)") }
            }
        }

        Text("Seu time", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        info.party.forEachIndexed { slot, pkm ->
            Card(colors = CardDefaults.cardColors(containerColor = Superficie)) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (pkm == null) {
                        Text("Slot ${slot + 1}: vazio")
                    } else {
                        SpriteImage(pkm.species, 64.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${data.speciesName(pkm.species)} " +
                                    "Nv. ${pkm.level}" +
                                    if (pkm.shiny) " ★ shiny" else "",
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                (if (info.generation >= 3) {
                                    "Nature ${data.natureName(pkm.nature)} • "
                                } else {
                                    ""
                                }) + "OT ${pkm.otName} • TID ${pkm.tid}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                pkm.moves.filter { it != 0 }
                                    .joinToString(", ") { data.moveName(it) },
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    enabled = !busy && pkm.level < 100,
                                    onClick = {
                                        onConfirm(
                                            ConfirmRequest(
                                                "Nível 100 no slot ${slot + 1}?",
                                                "${data.speciesName(pkm.species)} " +
                                                    "sairá do nível ${pkm.level} para 100.",
                                                "nivel100-slot${slot + 1}",
                                                NativeEngine.level100Applier(slot),
                                            ),
                                        )
                                    },
                                ) { Text("Nível 100") }
                                OutlinedButton(
                                    enabled = !busy && info.generation > 1,
                                    onClick = {
                                        onConfirm(
                                            ConfirmRequest(
                                                if (pkm.shiny) {
                                                    "Tirar o shiny do slot ${slot + 1}?"
                                                } else {
                                                    "Deixar shiny o slot ${slot + 1}?"
                                                },
                                                if (info.generation == 2) {
                                                    "Na Gen 2, shiny muda os DVs do Pokémon."
                                                } else {
                                                    "Um novo PID válido será gerado pelo motor."
                                                },
                                                "shiny-slot${slot + 1}",
                                                NativeEngine.toggleShinyApplier(
                                                    slot, info.generation,
                                                ),
                                            ),
                                        )
                                    },
                                ) {
                                    Text(
                                        when {
                                            info.generation == 1 -> "Shiny (não existe na Gen 1)"
                                            pkm.shiny -> "Tirar shiny"
                                            else -> "Deixar shiny"
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Button(onClick = onClone, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("Clonar Pokémon (builds semi-prontas)")
        }
        if (hasBackup) {
            OutlinedButton(
                onClick = onExportBackup,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Exportar último backup") }
        }
        OutlinedButton(
            onClick = onChooseAnother,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Escolher outro save") }
    }
}

@Composable
private fun AboutScreen() {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.banner),
            contentDescription = "Banner Pokémon Save Editor",
            modifier = Modifier.fillMaxWidth().height(140.dp),
        )
        Text(
            "Pokémon Save Editor Android",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Text("By DarknessMetal7", color = RoxoClaro, fontWeight = FontWeight.Bold)
        Text(
            "Editor de saves de Pokémon Gen 1 a 7 para emuladores Android, " +
                "com builds semi-prontas (competitivo e história), edição " +
                "somente com conteúdo legítimo do jogo carregado e o resto " +
                "só para ver, sem injetar.",
        )
        Text("Motor de save", fontWeight = FontWeight.Bold)
        Text(
            "PKSM-Core, do projeto PKSM da FlagBrew " +
                "(github.com/FlagBrew/PKSM-Core), com o mesmo shim do " +
                "Pokémon Save Editor V2 de 3DS. Checksums, criptografia e " +
                "detecção do jogo são do core; este app nunca inventa " +
                "offsets nem escreve fora do arquivo escolhido.",
        )
        Text("Licença", fontWeight = FontWeight.Bold)
        Text(
            "Software livre sob a GNU General Public License v3.0 " +
                "(arquivo LICENSE no código-fonte). O código-fonte completo " +
                "deste app acompanha a distribuição; o PKSM-Core é clonado " +
                "no CI no commit fixado e também é GPL-3.0.",
        )
        Text("Limitações honestas", fontWeight = FontWeight.Bold)
        Text(
            "• Ainda não testado no Redmi 13C nem em saves reais: teste " +
                "num save descartável primeiro.\n" +
                "• Gen 8/9 e Let's Go: recusados sem escrever.\n" +
                "• Formas sem índice confirmado ficam só para ver.\n" +
                "• Habilidade oculta na Gen 4 é recusada (a confirmar).\n" +
                "• Gênero da build não é editável (sem dados de proporção " +
                "de gênero por espécie nesta versão).\n" +
                "• Sem internet: sprites e dados são embutidos no APK.",
        )
        Text("Versão 0.2.0-debug (assinatura debug, para teste).")
    }
}
