package br.com.darknessmetal7.saveeditor.nativo

import br.com.darknessmetal7.saveeditor.model.Build
import br.com.darknessmetal7.saveeditor.model.CloneDestination
import br.com.darknessmetal7.saveeditor.model.PartyPkm
import br.com.darknessmetal7.saveeditor.model.parsePartyPkm
import br.com.darknessmetal7.saveeditor.model.SaveInfo
import br.com.darknessmetal7.saveeditor.storage.EditApplier
import br.com.darknessmetal7.saveeditor.storage.EditResult
import java.util.Calendar
import kotlin.random.Random

/**
 * Motor de save sobre a ponte JNI. Todas as operacoes sao
 * sincronizadas (sessao nativa global unica) e trabalham numa
 * COPIA dos bytes: o arquivo original so e tocado pela
 * SaveTransaction, depois de backup + verificacao.
 *
 * Cada edicao: abre a copia -> aplica -> exporta -> REABRE a copia
 * exportada -> confere checksum e o resultado esperado -> so entao
 * devolve os bytes. Qualquer divergencia = recusa sem escrita.
 */
object NativeEngine {

    private val lock = Any()

    /** Le o save sem alterar nada. null = nao reconhecido/suportado. */
    fun inspect(bytes: ByteArray): SaveInfo? = synchronized(lock) {
        if (NativeBridge.nativeOpen(bytes) != 0) return null
        try {
            val gen = NativeBridge.nativeGeneration()
            if (gen !in 1..7) return null
            SaveInfo(
                gameName = NativeBridge.nativeGameName(),
                generation = gen,
                checksumsOk = NativeBridge.nativeChecksumsOk() == 1,
                money = NativeBridge.nativeMoney(),
                moneyMax = NativeBridge.nativeMoneyMax(),
                party = (0..5).map { parsePartyPkm(NativeBridge.nativeReadParty(it)) },
            )
        } finally {
            NativeBridge.nativeClose()
        }
    }

    /** Gate de vitrine (dry-run). null = pode clonar; senao o motivo. */
    fun gateReason(bytes: ByteArray, build: Build): String? = synchronized(lock) {
        if (NativeBridge.nativeOpen(bytes) != 0) {
            return "Save não reconhecido pelo motor."
        }
        try {
            val reason = NativeBridge.nativeGateBuild(
                build.toNativeArray(), Random.nextInt(),
            )
            if (reason == 0) null else NativeBridge.nativeReasonText(reason)
        } finally {
            NativeBridge.nativeClose()
        }
    }

    /** Primeiro espaco livre da caixa (caixa, slot) base 0, ou null. */
    fun findFreeBox(bytes: ByteArray): Pair<Int, Int>? = synchronized(lock) {
        if (NativeBridge.nativeOpen(bytes) != 0) return null
        try {
            NativeBridge.nativeFindFreeBox()?.let { it[0] to it[1] }
        } finally {
            NativeBridge.nativeClose()
        }
    }

    fun moneyApplier(value: Long): EditApplier = EditApplier { original ->
        edit(original,
            mutate = {
                if (value < 0 || value > NativeBridge.nativeMoneyMax()) {
                    "Valor fora do limite do jogo (máximo ${NativeBridge.nativeMoneyMax()})."
                } else if (!NativeBridge.nativeSetMoney(value)) {
                    "O motor recusou definir o dinheiro."
                } else {
                    null
                }
            },
            verify = { NativeBridge.nativeMoney() == value },
            summary = { "Dinheiro definido para $value." },
        )
    }

    fun level100Applier(slot: Int): EditApplier = EditApplier { original ->
        edit(original,
            mutate = {
                when (NativeBridge.nativeSetLevel100(slot)) {
                    0 -> null
                    -1 -> "Esse slot do time está vazio."
                    else -> "O motor recusou o nível 100."
                }
            },
            verify = {
                parsePartyPkm(NativeBridge.nativeReadParty(slot))?.level == 100
            },
            summary = { "Pokémon do slot ${slot + 1} agora está no nível 100." },
        )
    }

    fun toggleShinyApplier(slot: Int, generation: Int): EditApplier =
        EditApplier { original ->
            if (generation == 1) {
                return@EditApplier EditResult.Refused(
                    "Shiny não existe na Gen 1: nada foi alterado.",
                )
            }
            var before: PartyPkm? = null
            edit(original,
                mutate = {
                    before = parsePartyPkm(NativeBridge.nativeReadParty(slot))
                    when (NativeBridge.nativeToggleShiny(slot)) {
                        1, 2 -> null
                        -1 -> "Esse slot do time está vazio."
                        else -> "O motor recusou alternar o shiny."
                    }
                },
                verify = {
                    val after = parsePartyPkm(NativeBridge.nativeReadParty(slot))
                    after != null && before != null && after.shiny != before!!.shiny &&
                        after.species == before!!.species
                },
                summary = {
                    val after = parsePartyPkm(NativeBridge.nativeReadParty(slot))
                    if (after?.shiny == true) {
                        "Pokémon do slot ${slot + 1} ficou shiny."
                    } else {
                        "Pokémon do slot ${slot + 1} deixou de ser shiny."
                    }
                },
            )
        }

    fun cloneApplier(build: Build, destination: CloneDestination): EditApplier =
        EditApplier { original ->
            var box = -1
            var boxSlot = -1
            var partySlot = -1
            edit(original,
                mutate = {
                    // Gate nativo de novo, dentro da transacao.
                    val gate = NativeBridge.nativeGateBuild(
                        build.toNativeArray(), Random.nextInt(),
                    )
                    if (gate != 0) {
                        return@edit "Não dá para injetar: " +
                            NativeBridge.nativeReasonText(gate)
                    }
                    val dest: Int
                    when (destination) {
                        is CloneDestination.FirstFreeBox -> {
                            val free = NativeBridge.nativeFindFreeBox()
                                ?: return@edit "Caixas cheias: nenhum espaço livre."
                            box = free[0]
                            boxSlot = free[1]
                            dest = 1
                        }
                        is CloneDestination.PartySlot -> {
                            partySlot = destination.slot
                            dest = 0
                        }
                    }
                    val now = Calendar.getInstance()
                    val rc = NativeBridge.nativeCloneBuild(
                        build.toNativeArray(),
                        Random.nextInt(),
                        now.get(Calendar.YEAR),
                        now.get(Calendar.MONTH) + 1,
                        now.get(Calendar.DAY_OF_MONTH),
                        dest,
                        if (partySlot >= 0) partySlot else 0,
                        if (box >= 0) box else 0,
                        if (boxSlot >= 0) boxSlot else 0,
                    )
                    if (rc != 0) {
                        "Clone recusado pelo motor: " +
                            NativeBridge.nativeReasonText(rc)
                    } else {
                        null
                    }
                },
                verify = {
                    val placed = if (partySlot >= 0) {
                        parsePartyPkm(NativeBridge.nativeReadParty(partySlot))
                    } else {
                        parsePartyPkm(NativeBridge.nativeReadBox(box, boxSlot))
                    }
                    placed != null && placed.species == build.species &&
                        placed.level == build.level &&
                        placed.moves == build.moves
                },
                summary = {
                    if (partySlot >= 0) {
                        "Clone gravado no slot ${partySlot + 1} do time."
                    } else {
                        "Clone gravado na caixa ${box + 1}, espaço ${boxSlot + 1}."
                    }
                },
            )
        }

    /**
     * Esqueleto comum de edicao verificada. [mutate] retorna null em
     * sucesso ou a mensagem de recusa; [verify] roda com a copia
     * exportada REABERTA no motor (checksum + resultado).
     */
    private fun edit(
        original: ByteArray,
        mutate: () -> String?,
        verify: () -> Boolean,
        summary: () -> String,
    ): EditResult = synchronized(lock) {
        if (NativeBridge.nativeOpen(original) != 0) {
            return EditResult.Refused(
                "Save não reconhecido pelo motor (formato desconhecido " +
                    "ou geração não suportada). Nada foi escrito.",
            )
        }
        val modified: ByteArray
        val summaryText: String
        try {
            val problem = mutate()
            if (problem != null) return EditResult.Refused(problem)
            modified = NativeBridge.nativeExport()
                ?: return EditResult.Refused("O motor não devolveu a cópia editada.")
            summaryText = summary()
        } finally {
            NativeBridge.nativeClose()
        }
        if (modified.size != original.size) {
            return EditResult.Refused(
                "A cópia editada mudou de tamanho; por segurança, nada foi escrito.",
            )
        }
        // Reabre a copia editada: precisa ser reconhecida, com
        // checksums validos e o resultado esperado no destino.
        if (NativeBridge.nativeOpen(modified) != 0) {
            return EditResult.Refused(
                "A cópia editada não foi reconhecida ao reabrir. Nada foi escrito.",
            )
        }
        try {
            if (NativeBridge.nativeChecksumsOk() != 1) {
                return EditResult.Refused(
                    "Checksum da cópia editada não validou. Nada foi escrito.",
                )
            }
            if (!verify()) {
                return EditResult.Refused(
                    "A verificação do resultado não confere. Nada foi escrito.",
                )
            }
        } finally {
            NativeBridge.nativeClose()
        }
        EditResult.Success(modified, summaryText)
    }
}
