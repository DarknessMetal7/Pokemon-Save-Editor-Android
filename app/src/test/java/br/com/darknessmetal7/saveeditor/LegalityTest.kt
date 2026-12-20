package br.com.darknessmetal7.saveeditor

import br.com.darknessmetal7.saveeditor.data.GameData
import br.com.darknessmetal7.saveeditor.data.Legality
import br.com.darknessmetal7.saveeditor.model.Build
import br.com.darknessmetal7.saveeditor.model.ItemEntry
import br.com.darknessmetal7.saveeditor.model.NatureEntry
import br.com.darknessmetal7.saveeditor.model.Species
import br.com.darknessmetal7.saveeditor.model.parsePartyPkm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Legalidade/vitrine e parsing com dados sinteticos pequenos. */
class LegalityTest {

    private fun build(
        species: Int = 1,
        form: Int = 0,
        ability: Int = 65,
        slot: Int = 0,
        item: Int = 0,
        moves: List<Int> = listOf(33, 0, 0, 0),
        shiny: Boolean = false,
    ) = Build(
        species = species, form = form, level = 100, nature = 3,
        ability = ability, abilitySlot = slot, item = item,
        moves = moves, ivs = List(6) { 31 },
        evs = listOf(252, 252, 4, 0, 0, 0),
        shiny = shiny, gender = 0,
    )

    private fun species(dex: Int, jogos: Int) = Species(
        dex = dex, jogos = jogos, curadoComp = false, curadoHist = false,
        tipo1 = 0, tipo2 = 255, formaComp = 0, formaHist = 0,
        habilidades = listOf(65, 0, 34), habilidadesGen = listOf(3, 0, 3),
        nome = "Teste$dex", comp = build(species = dex), hist = build(species = dex),
    )

    private fun data(): GameData {
        val especies = (1..1025).map { dex ->
            when (dex) {
                1 -> species(1, jogos = 127) // todas as gens
                1025 -> species(1025, jogos = 0) // vitrine sempre
                else -> species(dex, jogos = 127)
            }
        }
        // Learnset da especie 1: golpe 33 legal Gen1-7 (127),
        // golpe 999 so depois (0x80 = vitrine), golpe 50 so Gen 6/7.
        val learn = (1..1025).map { dex ->
            if (dex == 1) {
                listOf(33 to 127, 999 to 0x80, 50 to 0b1100000)
            } else {
                emptyList()
            }
        }
        return GameData(
            tipos = List(18) { "Tipo$it" },
            especies = especies,
            formas = emptyList(),
            learn = learn,
            itens = listOf(
                ItemEntry(211, jogos = 0b1111100, nome = "Leftovers", desc = null),
                ItemEntry(716, jogos = 0b1100000, nome = "Absolite", desc = null),
            ),
            nomesGolpes = mapOf(33 to "Tackle", 50 to "Golpe50", 999 to "GolpeFuturo"),
            nomesHabilidades = mapOf(65 to "Overgrow", 34 to "Chlorophyll"),
            natures = List(25) { NatureEntry("Nature$it", "") },
            habFirstGen = List(100) { if (it == 65 || it == 34) 3 else 0 },
            formGen = listOf(Triple(479, 2, 120)),
            formLearn = emptyList(),
        )
    }

    @Test
    fun `especie de vitrine nao clona em nenhuma gen`() {
        val legality = Legality(data())
        assertFalse(legality.buildLegalInGen(build(species = 1025), gen = 7))
        assertTrue(
            legality.buildProblems(build(species = 1025), gen = 7)
                .any { it.contains("não dá para injetar") },
        )
    }

    @Test
    fun `golpe legal, golpe futuro e golpe de outra gen`() {
        val legality = Legality(data())
        assertTrue(legality.moveLegalInGen(1, 33, gen = 1))
        assertFalse(legality.moveLegalInGen(1, 999, gen = 7))
        assertFalse(legality.moveLegalInGen(1, 50, gen = 5))
        assertTrue(legality.moveLegalInGen(1, 50, gen = 6))
        assertFalse(
            legality.buildLegalInGen(build(moves = listOf(999, 0, 0, 0)), gen = 7),
        )
    }

    @Test
    fun `habilidade oculta recusada antes da gen 5`() {
        val legality = Legality(data())
        assertFalse(legality.buildLegalInGen(build(ability = 34, slot = 2), gen = 4))
        assertTrue(legality.buildLegalInGen(build(ability = 34, slot = 2), gen = 5))
    }

    @Test
    fun `item na gen 1 e item de outra gen sao vitrine`() {
        val legality = Legality(data())
        assertFalse(legality.itemLegalInGen(211, gen = 1))
        assertFalse(legality.buildLegalInGen(build(item = 211), gen = 1))
        assertFalse(legality.itemLegalInGen(716, gen = 5))
        assertTrue(legality.itemLegalInGen(716, gen = 6))
        assertTrue(legality.itemLegalInGen(0, gen = 1))
    }

    @Test
    fun `forma nao confirmada e vitrine e shiny gen1 recusado`() {
        val legality = Legality(data())
        assertFalse(legality.formLegalInGen(1, form = 3, gen = 7))
        assertTrue(legality.formLegalInGen(479, form = 2, gen = 5))
        assertFalse(legality.buildLegalInGen(build(shiny = true), gen = 1))
    }

    @Test
    fun `build legal completa passa`() {
        val legality = Legality(data())
        assertTrue(legality.buildLegalInGen(build(item = 211), gen = 7))
        assertEquals(emptyList<String>(), legality.buildProblems(build(), gen = 3))
    }

    @Test
    fun `parse do pokemon da ponte`() {
        val pkm = parsePartyPkm("197|100|1|3|12345|54321|492,44,416,387|Guigo")
        assertNotNull(pkm)
        assertEquals(197, pkm!!.species)
        assertTrue(pkm.shiny)
        assertEquals(listOf(492, 44, 416, 387), pkm.moves)
        assertEquals("Guigo", pkm.otName)
        assertNull(parsePartyPkm(""))
        assertNull(parsePartyPkm("lixo"))
        assertNull(parsePartyPkm(null))
    }

    @Test
    fun `parse do dados json sintetico completo`() {
        val speciesJson = (1..1025).joinToString(",") { dex ->
            val buildJson = """{"sp":$dex,"fo":0,"lv":100,"na":3,"ab":65,"as":0,""" +
                """"it":0,"mv":[33,0,0,0],"iv":[31,31,31,31,31,31],""" +
                """"ev":[252,252,4,0,0,0],"sh":0,"ge":0,"no":"T$dex","de":""}"""
            """{"dex":$dex,"jo":127,"cc":0,"ch":0,"t1":0,"t2":255,"fc":0,"fh":0,""" +
                """"hab":[65,0,34],"habGen":[3,0,3],"no":"T$dex",""" +
                """"comp":$buildJson,"hist":$buildJson}"""
        }
        val formsJson = (1..289).joinToString(",") {
            """{"dex":1,"jo":0,"cl":0,"no":"Forma$it","jt":"-","build":null}"""
        }
        val learnJson = (1..1025).joinToString(",") { dex ->
            if (dex == 1) "[[33,127]]" else "[]"
        }
        val naturesJson = (0..24).joinToString(",") { """{"no":"N$it","de":""}""" }
        val json = """{"versao":1,"tipos":[${List(18) { "\"T$it\"" }.joinToString(",")}],""" +
            """"especies":[$speciesJson],"formas":[$formsJson],"learn":[$learnJson],""" +
            """"itens":[],"golpes":{"33":"Tackle"},"habilidades":{"65":"Overgrow"},""" +
            """"natures":[$naturesJson],"habFirstGen":[0,3],"formGen":[],"formLearn":[]}"""
        val parsed = GameData.parse(json)
        assertEquals(1025, parsed.especies.size)
        assertEquals(289, parsed.formas.size)
        assertEquals("Tackle", parsed.moveName(33))
        assertEquals(127, parsed.learn[0][0].second)
    }
}
