#!/usr/bin/env python3
"""Converte os dados do Editor V2 (3DS) para o asset JSON do app Android.

Fontes (somente leitura, nada e alterado nos projetos de origem):
  ../pokemon-save-editor-pksmcore/source/listas_full.c
      1025 especies com builds competitivo/historia semi-prontos,
      289 formas, learnsets Gen 1-7 (+ vitrine LGPE/Gen 8+),
      itens editaveis, primeira geracao de cada habilidade,
      formas com indice confirmado e learnset proprio de forma.
  ../pokemon-save-editor-pksmcore/source/database.c
      nomes oficiais de golpes (1-621), natures 0-24 com descricao
      pt-BR, nomes de habilidades e de itens.

Saida: app/src/main/assets/dados.json (compacto, chaves curtas).
O formato e documentado em data/GameData.kt (parser) e no README.

Uso:  python3 tools/converter_dados.py
O script valida contagens e amostras e falha (exit != 0) se algo
divergir do esperado; ele NAO inventa dados que nao estejam nas
fontes.
"""

import json
import re
import sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
FONTE = RAIZ.parent / "pokemon-save-editor-pksmcore" / "source"
SAIDA = RAIZ / "app" / "src" / "main" / "assets" / "dados.json"


def erro(msg):
    print(f"ERRO: {msg}", file=sys.stderr)
    sys.exit(1)


# ------------------------------------------------------------------
# Parser minimo de inicializadores C: numeros, strings e chaves.
# ------------------------------------------------------------------

TOKEN_RE = re.compile(
    r"""
    \s*(?:
        (?P<str>"(?:[^"\\]|\\.)*")
      | (?P<num>-?\d+)
      | (?P<pont>[{},=;])
      | (?P<ident>[A-Za-z_][A-Za-z0-9_]*)
    )
    """,
    re.VERBOSE,
)


def tokenizar(texto):
    """Gerador preguiçoso: para no fim do inicializador, sem varrer
    o resto do arquivo C (que tem colchetes, operadores etc.)."""
    pos = 0
    while pos < len(texto):
        if texto[pos].isspace():
            pos += 1
            continue
        m = TOKEN_RE.match(texto, pos)
        if not m:
            erro(f"token nao reconhecido em: {texto[pos:pos + 40]!r}")
        pos = m.end()
        if m.group("str") is not None:
            yield ("str", json.loads(m.group("str")))
        elif m.group("num") is not None:
            yield ("num", int(m.group("num")))
        elif m.group("pont") is not None:
            yield (m.group("pont"), m.group("pont"))
        else:
            yield ("ident", m.group("ident"))


class Parser:
    def __init__(self, tokens):
        self.iterador = iter(tokens)
        self.atual = next(self.iterador, (None, None))

    def espiar(self):
        return self.atual

    def consumir(self, esperado=None):
        tipo, valor = self.atual
        if esperado is not None and tipo != esperado:
            erro(f"esperava {esperado!r}, achei {tipo!r} ({valor!r})")
        self.atual = next(self.iterador, (None, None))
        return valor

    def valor(self):
        tipo, valor = self.espiar()
        if tipo == "{":
            self.consumir("{")
            itens = []
            while self.espiar()[0] != "}":
                itens.append(self.valor())
                if self.espiar()[0] == ",":
                    self.consumir(",")
            self.consumir("}")
            return itens
        if tipo in ("num", "str"):
            return self.consumir()
        if tipo == "ident":
            # NULL / 0 nas tabelas de nomes.
            nome = self.consumir()
            if nome in ("NULL",):
                return None
            erro(f"identificador inesperado no inicializador: {nome}")
        erro(f"valor inesperado: {tipo!r}")


def extrair_array(texto, declaracao_regex, nome):
    """Acha `declaracao = { ... };` e devolve a lista Python."""
    m = re.search(declaracao_regex, texto)
    if not m:
        erro(f"declaracao nao encontrada: {nome}")
    resto = texto[m.end():]
    if not resto.lstrip().startswith("{"):
        erro(f"inicializador de {nome} nao comeca com chave")
    parser = Parser(tokenizar(resto))
    return parser.valor()


def sem_comentarios(texto):
    texto = re.sub(r"/\*.*?\*/", " ", texto, flags=re.S)
    texto = re.sub(r"//[^\n]*", " ", texto)
    return texto


# ------------------------------------------------------------------
# Leitura das fontes
# ------------------------------------------------------------------

def ler_build(bruto, contexto):
    # BuildPokemon: species, form, level, nature, ability, ability_slot,
    # item, moves[4], ivs[6], evs[6], shiny, gender, name, desc
    if len(bruto) != 14:
        erro(f"build com {len(bruto)} campos em {contexto}: {bruto!r}")
    (species, form, level, nature, ability, slot, item,
     moves, ivs, evs, shiny, gender, nome, desc) = bruto
    if len(moves) != 4 or len(ivs) != 6 or len(evs) != 6:
        erro(f"build com vetores errados em {contexto}")
    return {
        "sp": species, "fo": form, "lv": level, "na": nature,
        "ab": ability, "as": slot, "it": item, "mv": moves,
        "iv": ivs, "ev": evs, "sh": shiny, "ge": gender,
        "no": nome, "de": desc,
    }


def main():
    listas = sem_comentarios((FONTE / "listas_full.c").read_text(encoding="utf-8"))
    database = sem_comentarios((FONTE / "database.c").read_text(encoding="utf-8"))

    tipos = extrair_array(listas, r"TIPO_NOMES\[18\]\s*=", "TIPO_NOMES")
    if len(tipos) != 18:
        erro(f"TIPO_NOMES com {len(tipos)} entradas")

    especies_brutas = extrair_array(
        listas, r"ESPECIES_FULL\[1025\]\s*=", "ESPECIES_FULL")
    if len(especies_brutas) != 1025:
        erro(f"ESPECIES_FULL com {len(especies_brutas)} entradas (esperado 1025)")

    especies = []
    for idx, e in enumerate(especies_brutas, start=1):
        # dex, jogos, curado_comp, curado_hist, tipo1, tipo2,
        # forma_comp, forma_hist, hab1, hab2, hab_oculta,
        # hab1_gen, hab2_gen, hab_oculta_gen, nome, comp, hist
        if len(e) != 17:
            erro(f"especie #{idx} com {len(e)} campos")
        (dex, jogos, cc, ch, t1, t2, fc, fh, h1, h2, ho,
         h1g, h2g, hog, nome, comp, hist) = e
        if dex != idx:
            erro(f"dex fora de ordem: posicao {idx}, dex {dex}")
        bcomp = ler_build(comp, f"comp de {nome}")
        bhist = ler_build(hist, f"hist de {nome}")
        if bcomp["sp"] != dex or bhist["sp"] != dex:
            erro(f"build de {nome} com especie divergente")
        especies.append({
            "dex": dex, "jo": jogos, "cc": cc, "ch": ch,
            "t1": t1, "t2": t2, "fc": fc, "fh": fh,
            "hab": [h1, h2, ho], "habGen": [h1g, h2g, hog],
            "no": nome, "comp": bcomp, "hist": bhist,
        })

    formas_brutas = extrair_array(listas, r"FORMAS_FULL\[\]\s*=", "FORMAS_FULL")
    if len(formas_brutas) != 289:
        erro(f"FORMAS_FULL com {len(formas_brutas)} entradas (esperado 289)")
    formas = []
    for f in formas_brutas:
        # dex, jogos, clonavel, nome, jogos_txt, build
        if len(f) != 6:
            erro(f"forma com {len(f)} campos: {f!r}")
        dex, jogos, clonavel, nome, jogos_txt, build = f
        formas.append({
            "dex": dex, "jo": jogos, "cl": clonavel, "no": nome,
            "jt": jogos_txt,
            "build": ler_build(build, f"forma {nome}") if clonavel else None,
        })

    learn_offset = extrair_array(listas, r"LEARN_OFFSET\[1027\]\s*=", "LEARN_OFFSET")
    learn_moves = extrair_array(listas, r"LEARN_MOVES\[\]\s*=", "LEARN_MOVES")
    m_total = re.search(r"LEARN_TOTAL\s*=\s*(\d+)", listas)
    if not m_total:
        erro("LEARN_TOTAL nao encontrado")
    learn_total = int(m_total.group(1))
    if len(learn_moves) != learn_total:
        erro(f"LEARN_MOVES com {len(learn_moves)} entradas, LEARN_TOTAL={learn_total}")
    if len(learn_offset) != 1027:
        erro(f"LEARN_OFFSET com {len(learn_offset)} entradas (esperado 1027)")
    if learn_offset[0] != 0 or learn_offset[1025] != learn_total:
        erro("LEARN_OFFSET nao cobre [0, LEARN_TOTAL) nas 1025 especies")
    if any(b < a for a, b in zip(learn_offset, learn_offset[1:])):
        erro("LEARN_OFFSET nao e monotonico")

    # Learnset por especie: pares [golpe, flags]. flags: bit (gen-1)
    # para Gen 1-7 legal; 0x80 = so LGPE/Gen 8+ (vitrine).
    learn = []
    for dex in range(1, 1026):
        ini, fim = learn_offset[dex - 1], learn_offset[dex]
        pares = []
        for entrada in learn_moves[ini:fim]:
            golpe = entrada & 0x1FFF
            flags = (entrada >> 13) & 0xFF
            if golpe == 0 or flags == 0:
                erro(f"learnset invalido dex {dex}: entrada {entrada}")
            pares.append([golpe, flags])
        learn.append(pares)
    if sum(len(p) for p in learn) != learn_total:
        erro("soma dos learnsets diverge de LEARN_TOTAL")

    itens_brutos = extrair_array(listas, r"ITENS_EDIT\[\]\s*=", "ITENS_EDIT")
    itens = []
    for it in itens_brutos:
        if len(it) != 3:
            erro(f"item com {len(it)} campos: {it!r}")
        itens.append({"id": it[0], "jo": it[1], "no": it[2]})
    if not itens:
        erro("ITENS_EDIT vazio")

    hab_first_gen = extrair_array(
        listas, r"HAB_FIRST_GEN\[\d*\]\s*=", "HAB_FIRST_GEN")
    if not hab_first_gen or hab_first_gen[0] != 0:
        erro("HAB_FIRST_GEN inesperado")

    form_gen_bruto = extrair_array(listas, r"FORM_GEN\[\]\s*=", "FORM_GEN")
    form_gen = [[f[0], f[1], f[2]] for f in form_gen_bruto]

    form_learn_bruto = extrair_array(listas, r"FORM_LEARN\[\]\s*=", "FORM_LEARN")
    form_learn = [[f[0], f[1], f[2], f[3]] for f in form_learn_bruto]

    # Nomes de golpes: database.c (1-621) + MOVE_NOME_EXTRA (622+).
    move_names_db = extrair_array(
        database, r"MOVE_NAMES\[MAX_MOVES \+ 1\]\s*=", "MOVE_NAMES")
    golpes = {}
    for i, nome in enumerate(move_names_db):
        if nome:
            golpes[str(i)] = nome
    extra = extrair_array(listas, r"MOVE_NOME_EXTRA\[\]\s*=", "MOVE_NOME_EXTRA")
    for i, nome in enumerate(extra):
        if nome:
            golpes[str(622 + i)] = nome

    nature_names = extrair_array(database, r"NATURE_NAMES\[25\]\s*=", "NATURE_NAMES")
    nature_descs = extrair_array(database, r"NATURE_DESCS\[25\]\s*=", "NATURE_DESCS")
    if len(nature_names) != 25 or len(nature_descs) != 25:
        erro("natures != 25")
    natures = [{"no": n, "de": d} for n, d in zip(nature_names, nature_descs)]

    # Habilidades: ABILITY_TABLE (database.c) + HAB_EXTRA (listas_full.c).
    habilidades = {}
    hab_table = extrair_array(database, r"ABILITY_TABLE\[\]\s*=", "ABILITY_TABLE")
    for linha in hab_table:
        habilidades[str(linha[0])] = linha[1]
    hab_extra = extrair_array(listas, r"HAB_EXTRA\[\]\s*=", "HAB_EXTRA")
    for linha in hab_extra:
        habilidades.setdefault(str(linha[0]), linha[1])

    # Itens: nome do ITENS_EDIT manda; ITEM_TABLE completa descricoes.
    item_descs = {}
    item_table = extrair_array(database, r"ITEM_TABLE\[\]\s*=", "ITEM_TABLE")
    for linha in item_table:
        item_descs[str(linha[0])] = linha[2]
    for it in itens:
        if str(it["id"]) in item_descs:
            it["de"] = item_descs[str(it["id"])]

    dados = {
        "versao": 1,
        "tipos": tipos,
        "especies": especies,
        "formas": formas,
        "learn": learn,
        "itens": itens,
        "golpes": golpes,
        "habilidades": habilidades,
        "natures": natures,
        "habFirstGen": hab_first_gen,
        "formGen": form_gen,
        "formLearn": form_learn,
    }

    # Amostras de sanidade (valores conhecidos das fontes).
    bulbasaur = especies[0]
    if bulbasaur["no"] != "Bulbasaur" or bulbasaur["jo"] != 127:
        erro("amostra Bulbasaur divergiu")
    umbreon = especies[196]
    if umbreon["no"] != "Umbreon":
        erro(f"amostra #197 divergiu: {umbreon['no']}")
    if especies[1024]["no"] != "Pecharunt" or especies[1024]["jo"] != 0:
        erro("amostra Pecharunt (vitrine) divergiu")
    if golpes.get("33") != "Tackle":
        erro(f"golpe 33 divergiu: {golpes.get('33')}")
    if natures[3]["no"] != "Adamant":
        erro("nature 3 divergiu")

    SAIDA.parent.mkdir(parents=True, exist_ok=True)
    SAIDA.write_text(
        json.dumps(dados, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )

    clonaveis = sum(1 for f in formas if f["cl"])
    vitrine = sum(1 for e in especies if e["jo"] == 0)
    print(f"especies: {len(especies)} (vitrine em todas as gens: {vitrine})")
    print(f"formas: {len(formas)} (clonaveis: {clonaveis})")
    print(f"learnset: {learn_total} entradas em {len(learn)} especies")
    print(f"itens editaveis: {len(itens)}")
    print(f"nomes de golpes: {len(golpes)}; habilidades: {len(habilidades)}")
    print(f"habFirstGen: {len(hab_first_gen)} posicoes")
    print(f"formGen: {len(form_gen)}; formLearn: {len(form_learn)}")
    print(f"saida: {SAIDA} ({SAIDA.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
