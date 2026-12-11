package br.com.darknessmetal7.saveeditor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.darknessmetal7.saveeditor.data.GameData
import br.com.darknessmetal7.saveeditor.data.Legality
import br.com.darknessmetal7.saveeditor.model.Build
import br.com.darknessmetal7.saveeditor.model.CloneDestination
import br.com.darknessmetal7.saveeditor.model.PartyPkm
import br.com.darknessmetal7.saveeditor.model.existsInGen
import kotlin.math.roundToInt

/**
 * Lista de clones (especies + formas) com busca e filtro
 * "so do jogo" (padrao) / "ver todos" (vitrine em vermelho,
 * desabilitada). Depois, a tela de edicao da build semi-pronta:
 * so opcoes legais sao selecionaveis; o resto aparece como
 * vitrine em vermelho.
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloneListScreen(
    data: GameData,
    legality: Legality,
    generation: Int,
    onBack: () -> Unit,
    onSelect: (String, Build) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var onlyGame by remember { mutableStateOf(true) }
    var showForms by remember { mutableStateOf(false) }

    val speciesRows = remember(query, onlyGame, generation) {
        data.especies.filter { sp ->
            (!onlyGame || legality.speciesInGame(sp, generation)) &&
                (query.isBlank() ||
                    sp.nome.contains(query, ignoreCase = true) ||
                    sp.dex.toString() == query.trim())
        }
    }
    val formRows = remember(query, onlyGame, generation) {
        data.formas.filter { form ->
            (!onlyGame || form.jogos.existsInGen(generation)) &&
                (query.isBlank() ||
                    form.nome.contains(query, ignoreCase = true) ||
                    form.dex.toString() == query.trim())
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Voltar") }
            Text(
                "Clonar para a Gen $generation",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Buscar por nome ou número da Pokédex") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = onlyGame,
                onClick = { onlyGame = true },
                label = { Text("Só do jogo") },
            )
            FilterChip(
                selected = !onlyGame,
                onClick = { onlyGame = false },
                label = { Text("Ver todos (vitrine)") },
            )
            FilterChip(
                selected = !showForms,
                onClick = { showForms = false },
                label = { Text("Espécies") },
            )
            FilterChip(
                selected = showForms,
                onClick = { showForms = true },
                label = { Text("Formas") },
            )
        }
        Text(
            if (showForms) {
                "${formRows.size} formas. Quase todas são só de vitrine " +
                    "(sem build/índice confirmado); só forma clonável e " +
                    "legal neste jogo pode ser editada."
            } else {
                "${speciesRows.size} espécies. Em vermelho: só de vitrine " +
                    "neste jogo (não dá para clonar)."
            },
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))

        if (!showForms) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(speciesRows, key = { it.dex }) { sp ->
                    val inGame = legality.speciesInGame(sp, generation)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Superficie),
                        border = if (inGame) null else BorderStroke(1.dp, VermelhoVitrine),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SpriteImage(sp.dex, 56.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "#${sp.dex} ${sp.nome}",
                                    fontWeight = FontWeight.Bold,
                                    color = if (inGame) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        VermelhoVitrine
                                    },
                                )
                                Text(
                                    data.typeName(sp.tipo1) +
                                        if (sp.tipo2 != 255) {
                                            " / " + data.typeName(sp.tipo2)
                                        } else {
                                            ""
                                        },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (!inGame) {
                                    Text(
                                        "Só de vitrine: não existe na Gen $generation.",
                                        color = VermelhoVitrine,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                } else {
                                    val compOk = legality.buildLegalInGen(sp.comp, generation)
                                    val histOk = legality.buildLegalInGen(sp.hist, generation)
                                    if (!compOk || !histOk) {
                                        Text(
                                            "Build semi-pronta precisa de ajuste " +
                                                "na edição para esta geração.",
                                            color = AmareloAviso,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        enabled = inGame,
                                        onClick = {
                                            onSelect(
                                                "${sp.nome} — competitivo",
                                                sp.comp,
                                            )
                                        },
                                    ) { Text("Competitivo") }
                                    OutlinedButton(
                                        enabled = inGame,
                                        onClick = {
                                            onSelect(
                                                "${sp.nome} — história",
                                                sp.hist,
                                            )
                                        },
                                    ) { Text("História") }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(formRows, key = { "${it.dex}-${it.nome}" }) { form ->
                    val build = form.build
                    val usable = form.clonavel && build != null &&
                        form.jogos.existsInGen(generation) &&
                        legality.buildLegalInGen(build, generation)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Superficie),
                        border = if (usable) null else BorderStroke(1.dp, VermelhoVitrine),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SpriteImage(form.dex, 56.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    form.nome,
                                    fontWeight = FontWeight.Bold,
                                    color = if (usable) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        VermelhoVitrine
                                    },
                                )
                                Text(form.jogosTxt, style = MaterialTheme.typography.bodySmall)
                                if (!usable) {
                                    Text(
                                        "Só de vitrine neste jogo.",
                                        color = VermelhoVitrine,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                OutlinedButton(
                                    enabled = usable,
                                    onClick = {
                                        if (build != null) {
                                            onSelect("${form.nome} — forma", build)
                                        }
                                    },
                                ) { Text("Editar e clonar") }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class Picker { NONE, MOVE, ABILITY, NATURE, ITEM }

@Composable
fun EditBuildScreen(
    data: GameData,
    legality: Legality,
    generation: Int,
    title: String,
    build: Build,
    party: List<PartyPkm?>,
    freeBox: Pair<Int, Int>?,
    destination: CloneDestination,
    busy: Boolean,
    onBuildChange: (Build) -> Unit,
    onDestinationChange: (CloneDestination) -> Unit,
    onBack: () -> Unit,
    onClonePressed: (Build, CloneDestination) -> Unit,
) {
    var picker by remember { mutableStateOf(Picker.NONE) }
    var moveSlot by remember { mutableStateOf(0) }
    val species = data.species(build.species)
    val problems = remember(build, generation) {
        legality.buildProblems(build, generation)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Voltar") }
            SpriteImage(build.species, 56.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (build.desc.isNotBlank()) {
                    Text(build.desc, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Gen $generation • forma ${build.form} • gênero " +
                        when (build.gender) {
                            0 -> "macho"
                            1 -> "fêmea"
                            else -> "sem gênero"
                        } + " (não editável nesta versão)",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (problems.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Superficie2),
                border = BorderStroke(1.dp, VermelhoVitrine),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        "Ajuste antes de clonar (só de vitrine até corrigir):",
                        color = VermelhoVitrine,
                        fontWeight = FontWeight.Bold,
                    )
                    problems.forEach { Text("• $it", color = VermelhoVitrine) }
                }
            }
        }

        Text("Golpes (só os que ele aprende na Gen $generation)", fontWeight = FontWeight.Bold)
        build.moves.forEachIndexed { index, move ->
            val legal = legality.moveLegalInGen(build.species, move, generation, build.form)
            OutlinedButton(
                onClick = {
                    moveSlot = index
                    picker = Picker.MOVE
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Golpe ${index + 1}: ${data.moveName(move)}" +
                        if (!legal) " — só de vitrine, troque" else "",
                    color = if (legal) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        VermelhoVitrine
                    },
                )
            }
        }

        if (generation >= 3 && species != null) {
            OutlinedButton(
                onClick = { picker = Picker.ABILITY },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Habilidade: ${data.abilityName(build.ability)}" +
                        if (build.abilitySlot == 2) " (oculta)" else "",
                )
            }
            OutlinedButton(
                onClick = { picker = Picker.NATURE },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Nature: ${data.natureName(build.nature)} — " +
                        (data.natures.getOrNull(build.nature)?.desc ?: ""),
                )
            }
            if (generation == 2) {
                Text(
                    "Na Gen 2 a nature vem da experiência: o motor pode " +
                        "recusar combinações impossíveis neste nível.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmareloAviso,
                )
            }
        } else {
            Text(
                "Gen $generation não tem habilidade" +
                    if (generation == 1) ", nature nem item segurado." else ".",
                style = MaterialTheme.typography.bodySmall,
            )
            if (generation == 2) {
                OutlinedButton(
                    onClick = { picker = Picker.NATURE },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Nature (Gen 2, via EXP): ${data.natureName(build.nature)}")
                }
            }
        }

        if (generation >= 2) {
            val itemLegal = legality.itemLegalInGen(build.item, generation)
            OutlinedButton(
                onClick = { picker = Picker.ITEM },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Item: ${data.itemName(build.item)}" +
                        if (!itemLegal) " — só de vitrine, troque" else "",
                    color = if (itemLegal) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        VermelhoVitrine
                    },
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Nível ${build.level}", Modifier.width(90.dp))
            Slider(
                value = build.level.toFloat(),
                onValueChange = {
                    onBuildChange(build.copy(level = it.roundToInt().coerceIn(1, 100)))
                },
                valueRange = 1f..100f,
                modifier = Modifier.weight(1f),
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (generation == 1) "Shiny (não existe na Gen 1)" else "Shiny",
                Modifier.weight(1f),
            )
            Switch(
                checked = build.shiny,
                enabled = generation > 1,
                onCheckedChange = { onBuildChange(build.copy(shiny = it)) },
            )
        }

        Text("IVs (0 a 31) — HP, Atk, Def, Spe, SpA, SpD", fontWeight = FontWeight.Bold)
        NumberRow(
            values = build.ivs,
            max = 31,
            onChange = { onBuildChange(build.copy(ivs = it)) },
        )
        Text(
            "EVs (0 a 252, total até 510${if (generation < 3) "; Gen 1/2 vira stat exp" else ""})" +
                " — total atual ${build.evs.sum()}",
            fontWeight = FontWeight.Bold,
        )
        NumberRow(
            values = build.evs,
            max = 252,
            onChange = { onBuildChange(build.copy(evs = it)) },
        )

        Text("Destino", fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = destination is CloneDestination.FirstFreeBox,
                onClick = { onDestinationChange(CloneDestination.FirstFreeBox) },
            )
            Text(
                "Primeiro espaço livre da caixa" +
                    (freeBox?.let { " (caixa ${it.first + 1}, espaço ${it.second + 1})" }
                        ?: " (verificando...)"),
            )
        }
        party.forEachIndexed { slot, pkm ->
            if (pkm != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = destination == CloneDestination.PartySlot(slot),
                        onClick = { onDestinationChange(CloneDestination.PartySlot(slot)) },
                    )
                    Text(
                        "Slot ${slot + 1} do time — substituir " +
                            "${data.speciesName(pkm.species)} Nv. ${pkm.level}",
                    )
                }
            }
        }

        Button(
            enabled = !busy && problems.isEmpty(),
            onClick = { onClonePressed(build, destination) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Verificar no motor e clonar")
        }
        Text(
            "Nada é gravado ao editar os campos: só no botão acima, após " +
                "o gate do motor, sua confirmação e o backup verificado.",
            style = MaterialTheme.typography.bodySmall,
        )
    }

    when (picker) {
        Picker.NONE -> Unit
        Picker.MOVE -> {
            val options = remember(build.species, generation, build.form) {
                legality.learnsetWithLegality(build.species, generation, build.form)
            }
            OptionPickerDialog(
                title = "Golpe ${moveSlot + 1} — ${data.speciesName(build.species)}",
                options = listOf(
                    PickerOption(0, "Slot vazio", true),
                ) + options.map { (move, legal) ->
                    PickerOption(
                        move,
                        data.moveName(move) +
                            (if (legal) "" else " — só de vitrine") +
                            if (move in build.moves) " (já escolhido)" else "",
                        legal && move !in build.moves,
                        vitrine = !legal,
                    )
                },
                onDismiss = { picker = Picker.NONE },
                onPick = { move ->
                    val moves = build.moves.toMutableList()
                    moves[moveSlot] = move
                    onBuildChange(build.copy(moves = moves))
                    picker = Picker.NONE
                },
            )
        }
        Picker.ABILITY -> {
            val options = if (species != null) {
                legality.abilityOptions(species, build, generation)
            } else {
                emptyList()
            }
            OptionPickerDialog(
                title = "Habilidade possível",
                options = options.map { (ability, slot, legal) ->
                    PickerOption(
                        ability * 10 + slot,
                        data.abilityName(ability) +
                            (if (slot == 2) " (oculta)" else "") +
                            if (legal) "" else " — só de vitrine",
                        legal,
                        vitrine = !legal,
                    )
                },
                onDismiss = { picker = Picker.NONE },
                onPick = { encoded ->
                    onBuildChange(
                        build.copy(
                            ability = encoded / 10,
                            abilitySlot = encoded % 10,
                        ),
                    )
                    picker = Picker.NONE
                },
            )
        }
        Picker.NATURE -> {
            OptionPickerDialog(
                title = "Nature",
                options = data.natures.mapIndexed { index, nature ->
                    PickerOption(index, "${nature.nome} — ${nature.desc}", true)
                },
                onDismiss = { picker = Picker.NONE },
                onPick = { nature ->
                    onBuildChange(build.copy(nature = nature))
                    picker = Picker.NONE
                },
            )
        }
        Picker.ITEM -> {
            val sorted = data.itens.sortedBy { it.nome }
            OptionPickerDialog(
                title = "Item segurado (Gen $generation)",
                options = listOf(PickerOption(0, "Sem item", true)) +
                    sorted.map { item ->
                        val legal = legality.itemLegalInGen(item.id, generation)
                        PickerOption(
                            item.id,
                            item.nome + if (legal) "" else " — só de vitrine",
                            legal,
                            vitrine = !legal,
                        )
                    },
                onDismiss = { picker = Picker.NONE },
                onPick = { item ->
                    onBuildChange(build.copy(item = item))
                    picker = Picker.NONE
                },
            )
        }
    }
}

private data class PickerOption(
    val value: Int,
    val label: String,
    val enabled: Boolean,
    val vitrine: Boolean = false,
)

@Composable
private fun OptionPickerDialog(
    title: String,
    options: List<PickerOption>,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, options) {
        if (query.isBlank()) {
            options
        } else {
            options.filter { it.label.contains(query, ignoreCase = true) }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Buscar") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(filtered, key = { it.value.toString() + it.label }) { option ->
                        TextButton(
                            enabled = option.enabled,
                            onClick = { onPick(option.value) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                option.label,
                                color = if (option.vitrine) {
                                    VermelhoVitrine
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        },
    )
}

@Composable
private fun NumberRow(
    values: List<Int>,
    max: Int,
    onChange: (List<Int>) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEachIndexed { index, value ->
            var text by remember(index, value) { mutableStateOf(value.toString()) }
            OutlinedTextField(
                value = text,
                onValueChange = { input ->
                    val digits = input.filter { it.isDigit() }.take(3)
                    text = digits
                    val parsed = digits.toIntOrNull()
                    if (parsed != null) {
                        val updated = values.toMutableList()
                        updated[index] = parsed.coerceIn(0, max)
                        onChange(updated)
                    }
                },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
