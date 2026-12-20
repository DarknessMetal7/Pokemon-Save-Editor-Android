package br.com.darknessmetal7.saveeditor.model

/**
 * Modelos do app. Os dados vem de assets/dados.json, gerado por
 * tools/converter_dados.py a partir das listas do Editor V2 (3DS).
 * "jogos" e um bitmask de geracoes: bit (gen-1) ligado = existe
 * naquela geracao (Gen 1 = bit 0 ... Gen 7 = bit 6). 0 = so de
 * vitrine em qualquer save Gen 1-7.
 */

/** Build semi-pronta (competitivo/historia) ou build editada. */
data class Build(
    val species: Int,
    val form: Int,
    val level: Int,
    val nature: Int,
    val ability: Int,
    val abilitySlot: Int, // 0, 1 ou 2 (2 = oculta)
    val item: Int, // 0 = sem item
    val moves: List<Int>, // sempre 4 (0 = slot vazio)
    val ivs: List<Int>, // HP, Atk, Def, Spe, SpA, SpD
    val evs: List<Int>,
    val shiny: Boolean,
    val gender: Int, // 0 macho, 1 femea, 2 sem genero
    val name: String = "",
    val desc: String = "",
) {
    /** Codificacao para a ponte JNI (ver jni_bridge.cpp decodeBuild). */
    fun toNativeArray(): IntArray = intArrayOf(
        species, form, level, nature, ability, abilitySlot, item,
        moves[0], moves[1], moves[2], moves[3],
        ivs[0], ivs[1], ivs[2], ivs[3], ivs[4], ivs[5],
        evs[0], evs[1], evs[2], evs[3], evs[4], evs[5],
        if (shiny) 1 else 0, gender,
    )
}

data class Species(
    val dex: Int,
    val jogos: Int,
    val curadoComp: Boolean,
    val curadoHist: Boolean,
    val tipo1: Int,
    val tipo2: Int, // 255 = sem segundo tipo
    val formaComp: Int,
    val formaHist: Int,
    val habilidades: List<Int>, // [slot0, slot1, oculta]; 0 = nao tem
    val habilidadesGen: List<Int>, // primeira geracao de cada uma
    val nome: String,
    val comp: Build,
    val hist: Build,
)

data class FormEntry(
    val dex: Int,
    val jogos: Int,
    val clonavel: Boolean,
    val nome: String,
    val jogosTxt: String,
    val build: Build?,
    /** Posição na lista de formas (0–288), p/ o sprite da forma. */
    val indice: Int = -1,
)

data class ItemEntry(
    val id: Int,
    val jogos: Int,
    val nome: String,
    val desc: String?,
)

data class NatureEntry(val nome: String, val desc: String)

/** Pokemon lido do save (time ou caixa) pelo motor nativo. */
data class PartyPkm(
    val species: Int,
    val level: Int,
    val shiny: Boolean,
    val nature: Int,
    val tid: Int,
    val sid: Int,
    val moves: List<Int>,
    val otName: String,
)

/** Resumo do save aberto (somente leitura). */
data class SaveInfo(
    val gameName: String,
    val generation: Int, // 1-7
    val checksumsOk: Boolean,
    val money: Long,
    val moneyMax: Long,
    val party: List<PartyPkm?>, // 6 slots, null = vazio
)

/** Destino de um clone. */
sealed interface CloneDestination {
    /** Primeiro espaco livre da caixa (resolvido na hora de gravar). */
    data object FirstFreeBox : CloneDestination

    /** Slot do time ja ocupado (substituicao explicita). */
    data class PartySlot(val slot: Int) : CloneDestination
}

fun generationBit(gen: Int): Int = if (gen in 1..7) 1 shl (gen - 1) else 0

fun Int.existsInGen(gen: Int): Boolean = gen in 1..7 && (this and generationBit(gen)) != 0

/**
 * Parse do formato texto da ponte JNI:
 * especie|nivel|shiny|nature|tid|sid|m1,m2,m3,m4|ot
 * (funcao pura, testavel na JVM sem a lib nativa).
 */
fun parsePartyPkm(encoded: String?): PartyPkm? {
    if (encoded.isNullOrEmpty()) return null
    val parts = encoded.split("|", limit = 8)
    if (parts.size < 8) return null
    val moves = parts[6].split(",").map { it.toIntOrNull() ?: return null }
    if (moves.size != 4) return null
    return PartyPkm(
        species = parts[0].toIntOrNull() ?: return null,
        level = parts[1].toIntOrNull() ?: return null,
        shiny = parts[2] == "1",
        nature = parts[3].toIntOrNull() ?: return null,
        tid = parts[4].toIntOrNull() ?: return null,
        sid = parts[5].toIntOrNull() ?: return null,
        moves = moves,
        otName = parts[7],
    )
}
