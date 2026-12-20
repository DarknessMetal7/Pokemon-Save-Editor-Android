package br.com.darknessmetal7.saveeditor.data

import br.com.darknessmetal7.saveeditor.model.Build
import br.com.darknessmetal7.saveeditor.model.Species
import br.com.darknessmetal7.saveeditor.model.existsInGen
import br.com.darknessmetal7.saveeditor.model.generationBit

/**
 * Regras de legalidade/vitrine — espelho fiel de build_legal_em_gen()
 * e habilidade_legal_em_gen() de listas_full.c (Editor V2):
 * so conteudo que existe de verdade no jogo carregado pode ser
 * clonado; o resto fica "so de vitrine" (visivel, marcado, nunca
 * injetavel). Alem desta checagem em Kotlin, o motor nativo faz o
 * gate proprio do PKSM-Core antes de gravar (defesa em dobro).
 */
class Legality(private val data: GameData) {

    /** Indice dex -> (golpe -> flags) para consulta rapida. */
    private val learnIndex: List<Map<Int, Int>> =
        data.learn.map { pares -> pares.toMap() }

    fun speciesInGame(species: Species, gen: Int): Boolean = species.jogos.existsInGen(gen)

    /** Flags do learnset (bit gen-1 = legal na gen; 0x80 = so depois). */
    fun learnFlags(dex: Int, move: Int, form: Int = 0): Int {
        if (dex !in 1..1025 || move == 0) return 0
        val flags = learnIndex[dex - 1][move]
        if (flags != null) return flags
        if (form != 0) {
            val formEntry = data.formLearn.firstOrNull {
                it[0] == dex && it[1] == form && it[2] == move
            }
            if (formEntry != null) return formEntry[3]
        }
        return 0
    }

    fun moveLegalInGen(dex: Int, move: Int, gen: Int, form: Int = 0): Boolean {
        if (move == 0) return true // slot vazio
        return (learnFlags(dex, move, form) and generationBit(gen)) != 0
    }

    /** Golpes do learnset com a marca de legal/vitrine na geracao. */
    fun learnsetWithLegality(dex: Int, gen: Int, form: Int = 0): List<Pair<Int, Boolean>> {
        if (dex !in 1..1025) return emptyList()
        val base = data.learn[dex - 1].map { (move, flags) ->
            move to ((flags and generationBit(gen)) != 0)
        }
        if (form == 0) return base
        val known = base.map { it.first }.toSet()
        val extra = data.formLearn
            .filter { it[0] == dex && it[1] == form && it[2] !in known }
            .map { it[2] to ((it[3] and generationBit(gen)) != 0) }
        return (base + extra).sortedBy { data.moveName(it.first) }
    }

    fun abilityLegalInGen(ability: Int, gen: Int): Boolean {
        if (gen !in 1..7) return false
        if (ability == 0) return true
        val first = data.habFirstGen.getOrNull(ability) ?: return false
        if (first == 0) return false
        return first <= gen
    }

    fun formLegalInGen(dex: Int, form: Int, gen: Int): Boolean {
        if (form == 0) return true
        // So formas com indice numerico confirmado (Rotom 1-5,
        // Therian 1); qualquer outra = vitrine, como no V2.
        val entry = data.formGen.firstOrNull { it.first == dex && it.second == form }
            ?: return false
        return entry.third.existsInGen(gen)
    }

    fun itemLegalInGen(item: Int, gen: Int): Boolean {
        if (item == 0) return true
        if (gen == 1) return false // Gen 1 nao tem item segurado
        val entry = data.itens.firstOrNull { it.id == item } ?: return false
        return entry.jogos.existsInGen(gen)
    }

    /**
     * Motivos (pt-BR) pelos quais a build NAO pode ir para um save
     * da geracao dada. Lista vazia = legal (ainda passa pelo gate
     * nativo antes de gravar).
     */
    fun buildProblems(build: Build, gen: Int): List<String> {
        val problems = mutableListOf<String>()
        if (gen !in 1..7) return listOf("Geração não suportada (só Gen 1 a 7).")
        val species = data.species(build.species)
            ?: return listOf("Espécie desconhecida: não dá para injetar.")
        if (!speciesInGame(species, gen)) {
            problems += "${species.nome} não existe na Gen $gen: não dá para injetar."
        }
        if (!formLegalInGen(build.species, build.form, gen)) {
            problems += "Esta forma não é confirmada/legal na Gen $gen: não dá para injetar."
        }
        build.moves.forEach { move ->
            if (move != 0 && !moveLegalInGen(build.species, move, gen, build.form)) {
                problems += "Golpe ${data.moveName(move)} não é aprendido " +
                    "por ${species.nome} na Gen $gen: não dá para injetar."
            }
        }
        if (build.moves.all { it == 0 }) {
            problems += "Escolha pelo menos um golpe."
        }
        if (build.moves.filter { it != 0 }.distinct().size !=
            build.moves.count { it != 0 }
        ) {
            problems += "Golpes repetidos não são permitidos."
        }
        if (gen >= 3) {
            if (build.ability != 0 && !abilityLegalInGen(build.ability, gen)) {
                problems += "Habilidade ${data.abilityName(build.ability)} " +
                    "não existe na Gen $gen: não dá para injetar."
            }
            if (build.abilitySlot == 2 && gen < 5) {
                problems += "Habilidade oculta não existe na Gen $gen: não dá para injetar."
            }
        }
        if (!itemLegalInGen(build.item, gen)) {
            problems += if (gen == 1) {
                "Na Gen 1 não existe item segurado: deixe sem item."
            } else {
                "Item ${data.itemName(build.item)} não existe/sem " +
                    "equivalente na Gen $gen: não dá para injetar."
            }
        }
        if (build.level !in 1..100) problems += "Nível fora de 1 a 100."
        if (build.nature !in 0..24) problems += "Nature inválida."
        if (build.shiny && gen == 1) {
            problems += "Shiny não existe na Gen 1."
        }
        if (build.ivs.any { it !in 0..31 }) problems += "IV fora de 0 a 31."
        if (build.evs.any { it !in 0..252 }) problems += "EV fora de 0 a 252 por status."
        if (gen >= 3 && build.evs.sum() > 510) {
            problems += "EVs somam ${build.evs.sum()} (máximo 510)."
        }
        return problems
    }

    fun buildLegalInGen(build: Build, gen: Int): Boolean =
        buildProblems(build, gen).isEmpty()

    /**
     * Opcoes de habilidade da especie para a tela de edicao:
     * (id, slot, legalNaGen). Inclui a habilidade da build atual
     * quando ela difere da especie base (formas). Gen 1/2 nao tem
     * habilidade: retorna vazio (a UI esconde o campo).
     */
    fun abilityOptions(
        species: Species,
        current: Build,
        gen: Int,
    ): List<Triple<Int, Int, Boolean>> {
        if (gen < 3) return emptyList()
        val options = mutableListOf<Triple<Int, Int, Boolean>>()
        species.habilidades.forEachIndexed { slot, ability ->
            if (ability != 0) {
                val legal = abilityLegalInGen(ability, gen) &&
                    !(slot == 2 && gen < 5)
                options += Triple(ability, slot, legal)
            }
        }
        if (current.ability != 0 &&
            options.none { it.first == current.ability && it.second == current.abilitySlot }
        ) {
            val legal = abilityLegalInGen(current.ability, gen) &&
                !(current.abilitySlot == 2 && gen < 5)
            options += Triple(current.ability, current.abilitySlot, legal)
        }
        return options
    }
}
