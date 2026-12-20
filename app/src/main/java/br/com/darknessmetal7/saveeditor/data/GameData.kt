package br.com.darknessmetal7.saveeditor.data

import br.com.darknessmetal7.saveeditor.model.Build
import br.com.darknessmetal7.saveeditor.model.FormEntry
import br.com.darknessmetal7.saveeditor.model.ItemEntry
import br.com.darknessmetal7.saveeditor.model.NatureEntry
import br.com.darknessmetal7.saveeditor.model.Species
import org.json.JSONArray
import org.json.JSONObject

/**
 * Dados embutidos do app (assets/dados.json), gerados por
 * tools/converter_dados.py a partir de listas_full.c/database.c do
 * Editor V2. Nenhum dado e baixado: sem internet, sem download.
 *
 * Chaves curtas do JSON (documentadas no conversor):
 * especies: dex, jo(jogos), cc/ch(curado), t1/t2, fc/fh(forma),
 * hab/habGen, no(nome), comp/hist(builds).
 * build: sp, fo, lv, na, ab, as(slot), it, mv, iv, ev, sh, ge, no, de.
 */
class GameData internal constructor(
    val tipos: List<String>,
    val especies: List<Species>,
    val formas: List<FormEntry>,
    /** Learnset por dex (indice dex-1): pares (golpe, flags). */
    val learn: List<List<Pair<Int, Int>>>,
    val itens: List<ItemEntry>,
    val nomesGolpes: Map<Int, String>,
    val nomesHabilidades: Map<Int, String>,
    val natures: List<NatureEntry>,
    /** Primeira geracao de cada habilidade (indice = id; 0 = vitrine). */
    val habFirstGen: List<Int>,
    /** Formas com indice confirmado: (dex, forma, jogos). */
    val formGen: List<Triple<Int, Int, Int>>,
    /** Learnset proprio de forma: (dex, forma, golpe, flags). */
    val formLearn: List<List<Int>>,
) {
    fun species(dex: Int): Species? = especies.getOrNull(dex - 1)

    fun speciesName(dex: Int): String = species(dex)?.nome ?: "Pokémon #$dex"

    fun moveName(id: Int): String = when {
        id == 0 -> "—"
        else -> nomesGolpes[id] ?: "Golpe #$id"
    }

    fun abilityName(id: Int): String = when {
        id == 0 -> "Sem habilidade"
        else -> nomesHabilidades[id] ?: "Habilidade #$id"
    }

    fun natureName(id: Int): String = natures.getOrNull(id)?.nome ?: "Nature #$id"

    fun itemName(id: Int): String = when {
        id == 0 -> "Sem item"
        else -> itens.firstOrNull { it.id == id }?.nome ?: "Item #$id"
    }

    fun typeName(index: Int): String = tipos.getOrNull(index) ?: ""

    companion object {
        fun parse(json: String): GameData {
            val root = JSONObject(json)
            require(root.optInt("versao") == 1) { "dados.json: versao nao suportada" }

            val tipos = root.getJSONArray("tipos").toStringList()
            val especies = root.getJSONArray("especies").mapObjects { parseSpecies(it) }
            require(especies.size == 1025) { "dados.json: especies != 1025" }
            especies.forEachIndexed { i, e ->
                require(e.dex == i + 1) { "dados.json: dex fora de ordem em ${i + 1}" }
            }

            var indiceForma = 0
            val formas = root.getJSONArray("formas").mapObjects { o ->
                FormEntry(
                    dex = o.getInt("dex"),
                    jogos = o.getInt("jo"),
                    clonavel = o.getInt("cl") == 1,
                    nome = o.getString("no"),
                    jogosTxt = o.getString("jt"),
                    build = if (o.isNull("build")) null else parseBuild(o.getJSONObject("build")),
                    indice = indiceForma++,
                )
            }
            require(formas.size == 289) { "dados.json: formas != 289" }

            val learnArr = root.getJSONArray("learn")
            require(learnArr.length() == 1025) { "dados.json: learn != 1025" }
            val learn = (0 until learnArr.length()).map { i ->
                val pares = learnArr.getJSONArray(i)
                (0 until pares.length()).map { j ->
                    val par = pares.getJSONArray(j)
                    par.getInt(0) to par.getInt(1)
                }
            }

            val itens = root.getJSONArray("itens").mapObjects { o ->
                ItemEntry(
                    id = o.getInt("id"),
                    jogos = o.getInt("jo"),
                    nome = o.getString("no"),
                    desc = if (o.has("de")) o.getString("de") else null,
                )
            }

            val natures = root.getJSONArray("natures").mapObjects { o ->
                NatureEntry(o.getString("no"), o.getString("de"))
            }
            require(natures.size == 25) { "dados.json: natures != 25" }

            return GameData(
                tipos = tipos,
                especies = especies,
                formas = formas,
                learn = learn,
                itens = itens,
                nomesGolpes = root.getJSONObject("golpes").toIntStringMap(),
                nomesHabilidades = root.getJSONObject("habilidades").toIntStringMap(),
                natures = natures,
                habFirstGen = root.getJSONArray("habFirstGen").toIntList(),
                formGen = root.getJSONArray("formGen").mapArrays { a ->
                    Triple(a.getInt(0), a.getInt(1), a.getInt(2))
                },
                formLearn = root.getJSONArray("formLearn").mapArrays { it.toIntList() },
            )
        }

        private fun parseSpecies(o: JSONObject): Species = Species(
            dex = o.getInt("dex"),
            jogos = o.getInt("jo"),
            curadoComp = o.getInt("cc") == 1,
            curadoHist = o.getInt("ch") == 1,
            tipo1 = o.getInt("t1"),
            tipo2 = o.getInt("t2"),
            formaComp = o.getInt("fc"),
            formaHist = o.getInt("fh"),
            habilidades = o.getJSONArray("hab").toIntList(),
            habilidadesGen = o.getJSONArray("habGen").toIntList(),
            nome = o.getString("no"),
            comp = parseBuild(o.getJSONObject("comp")),
            hist = parseBuild(o.getJSONObject("hist")),
        )

        private fun parseBuild(o: JSONObject): Build {
            val moves = o.getJSONArray("mv").toIntList()
            val ivs = o.getJSONArray("iv").toIntList()
            val evs = o.getJSONArray("ev").toIntList()
            require(moves.size == 4 && ivs.size == 6 && evs.size == 6) {
                "dados.json: build com vetores invalidos"
            }
            return Build(
                species = o.getInt("sp"),
                form = o.getInt("fo"),
                level = o.getInt("lv"),
                nature = o.getInt("na"),
                ability = o.getInt("ab"),
                abilitySlot = o.getInt("as"),
                item = o.getInt("it"),
                moves = moves,
                ivs = ivs,
                evs = evs,
                shiny = o.getInt("sh") == 1,
                gender = o.getInt("ge"),
                name = o.optString("no"),
                desc = o.optString("de"),
            )
        }
    }
}

private fun JSONArray.toIntList(): List<Int> = (0 until length()).map { getInt(it) }

private fun JSONArray.toStringList(): List<String> = (0 until length()).map { getString(it) }

private fun <T> JSONArray.mapObjects(f: (JSONObject) -> T): List<T> =
    (0 until length()).map { f(getJSONObject(it)) }

private fun <T> JSONArray.mapArrays(f: (JSONArray) -> T): List<T> =
    (0 until length()).map { f(getJSONArray(it)) }

private fun JSONObject.toIntStringMap(): Map<Int, String> {
    val out = HashMap<Int, String>()
    val keys = keys()
    while (keys.hasNext()) {
        val k = keys.next()
        out[k.toInt()] = getString(k)
    }
    return out
}
