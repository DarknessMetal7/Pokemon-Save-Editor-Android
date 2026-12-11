/* NOTA ANDROID: este shim e o MESMO do Editor V2 3DS
 * (pokemon-save-editor-pksmcore/source/pksmcore_wrap.h/.cpp),
 * reaproveitado sem mudanca de logica: ele nao tinha nenhuma
 * dependencia de 3DS (sem 3ds.h/romfs/ctru). Quem fala com ele no
 * Android e jni_bridge.cpp; a configuracao de pastas do core e
 * cpp/include/PKSMCORE_CONFIG.h (personal/ relativo ao filesDir).
 */
#pragma once

/* Shim fino em C++ (source/pksmcore_wrap.cpp) sobre o PKSM-Core.
 * Este header e C puro: nosso codigo C (savefile.c) chama estas
 * funcoes e o shim traduz para as classes do core (pksm::Sav,
 * pksm::PKX). Nada aqui conhece offsets de save, criptografia de
 * PKM ou checksums — isso tudo e responsabilidade do core.
 *
 * Geracoes cobertas: 1-7 (Gen 1/2 Virtual Console, Gen 3 GBA VC
 * inject, Gen 4/5 DS, Gen 6/7 3DS). O save e reconhecido pelo
 * conteudo (Sav::getSave), nao pelo tamanho do arquivo nem pelo
 * nome da pasta do Checkpoint — ver docs/deteccao-multigeracao.md.
 *
 * Modelo de memoria: o buffer do save continua sendo um malloc do
 * lado C (o mesmo da V1). O shim o referencia com um shared_ptr
 * de deleter vazio (nao e dono do buffer): o pksm::Sav edita o
 * buffer do C em place, e o C continua gravando o buffer no disco
 * como antes. A sessao do shim DEVE ser fechada (pksmcore_close)
 * antes de liberar o buffer.
 *
 * Assinaturas do core usadas (pin 05f1be33c86d98ab379b7f0ae3db455e7782e50f,
 * verificadas nos headers raw do GitHub em 2026-12-05):
 *   pksm::Sav::getSave(const std::shared_ptr<u8[]>&, size_t)
 *     -> std::unique_ptr<Sav>  (include/sav/Sav.hpp)
 *   Sav::money()/money(u32), partyCount(), pkm(slot), pkm(box, slot),
 *   pkm(const PKX&, slot), pkm(const PKX&, box, slot, bool),
 *   maxBoxes(), maxSlot(), generation(), version(), TID(), SID(),
 *   otName(), gender(), language(), country(), subRegion(),
 *   consoleRegion(), finishEditing(), beginEditing(), checksumsValid(),
 *   dex(const PKX&), emptyPkm(), availableSpecies/Moves/Items/
 *   Abilities/Balls(), formCount(Species), invalidTransferReason(),
 *   maxSpecies(), maxMove()  (include/sav/Sav.hpp)
 *   Sav::BadTransferReason::{OKAY,MOVE,SPECIES,FORM,ABILITY,ITEM,BALL}
 *     (include/sav/Sav.hpp)
 *   Sav3: generation() = Generation::THREE, maxBoxes() = 14,
 *   isValid(), getVersion(), resign() (= finishEditing),
 *   checksumsValid(), validItems3(), dex(), pkm nas 4 formas,
 *   cryptBoxData; country/subRegion/consoleRegion retornam 0 e os
 *   setters sao no-ops  (include/sav/Sav3.hpp;
 *   source/sav/Sav3.cpp: Sav(dt, 0x20000), version() devolve S p/
 *   RS, E p/ E, FR p/ FRLG — o core NAO distingue Ruby/Sapphire
 *   nem FireRed/LeafGreen; pkm(slot) NAO ajusta partyCount)
 *   pksm::PKX::getPKM(Generation, u8*, size_t, bool)
 *     (include/pkx/PKX.hpp)
 *   PKX::species(), TID(), SID(), version(), nature(), gender(),
 *   alternativeForm(), setAbility(u8), abilities(u8), ability(),
 *   shiny(bool), level(u8), experience(u32), move(u8, Move), healPP(u8),
 *   PPUp(u8, u8), iv(Stat, u8), ev(Stat, u16), heldItem(u16),
 *   ball(Ball), metDate(Date), metLevel(u8), metLocation(u16),
 *   otName(string_view), otGender(Gender), otFriendship(u8),
 *   baseFriendship(), language(Language), currentHandler(PKXHandler),
 *   partyLevel(u8), updatePartyData(), encryptionConstant(u32),
 *   maxIV(), maxEV(), maxEVTotal()
 *     (include/pkx/PKX.hpp, PK1.hpp, PK2.hpp, PK3.hpp, PK4.hpp,
 *      PK5.hpp, PK6.hpp, PK7.hpp)
 *   pksm::PK1::BOX_LENGTH 33 / PARTY_LENGTH 44,
 *   JP_LENGTH_WITH_NAMES 59 / INT_LENGTH_WITH_NAMES 69,
 *   maxIV 0xF, maxEV 0xFFFF; heldItem2(u8)
 *     (include/pkx/PK1.hpp)
 *   pksm::PK2::BOX_LENGTH 32 / PARTY_LENGTH 48,
 *   JP_LENGTH_WITH_NAMES 63 / INT_LENGTH_WITH_NAMES 73,
 *   maxIV 0xF, maxEV 0xFFFF; heldItem2(u8); baseFriendship() = 70
 *     (include/pkx/PK2.hpp)
 *   pksm::PK3::BOX_LENGTH 80 / PARTY_LENGTH 100,
 *   FORMAT_SPECIES_LIMIT = Deoxys (386); metYear/metMonth/metDay
 *   sao NO-OPS (1900/1/1); currentHandler sempre OT; hiddenAbility()
 *   existe; heldItem3(u16); maxIV 31, maxEV 252, maxEVTotal 510;
 *   baseFriendship() via PersonalRSFRLGE
 *     (include/pkx/PK3.hpp)
 *   pksm::PK4::BOX_LENGTH 136 / PARTY_LENGTH 236
 *   pksm::PK5::BOX_LENGTH 136 / PARTY_LENGTH 220
 *   PK6/PK7: BOX 232 / PARTY 260
 *   pksm::PK6/PK7 (SO nas subclasses, NAO na base PKX):
 *   country(u8), region(u8), consoleRegion(u8)
 *     (include/pkx/PK6.hpp, include/pkx/PK7.hpp)
 *   pksm::ItemConverter::nationalToG2(u16) -> u8,
 *   nationalToG3(u16) -> u16, ITEM_NOT_CONVERTIBLE = 128
 *     (include/utils/ValueConverter.hpp)
 *   pksm::seedRand(u32), pksm::randomNumber(u32, u32)
 *     (include/utils/random.hpp)
 *   Date(u8 dia, u8 mes, u32 ano)  (include/utils/DateTime.hpp)
 *   Enums: Species/None, Nature, Gender (Male 0/Female 1/Genderless 2),
 *   Ball::Poke (= 4), Stat (HP, ATK, DEF, SPD, SPATK, SPDEF),
 *   PKXHandler::OT, Generation::ONE/TWO/THREE/FOUR/FIVE/SIX/SEVEN,
 *   GameVersion (S 1, R 2, E 3, FR 4, LG 5, HG 7, SS 8, D 10, P 11,
 *   Pt 12, W 20, B 21, W2 22, B2 23, X 24, Y 25, AS 26, OR 27,
 *   SN 30, MN 31, US 32, UM 33, RD 35, GN 36, BU 37, YW 38, GD 39,
 *   SV 40, C 41), Language::JPN (= 1).
 */

#include <stdint.h>
#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

/* Parametros de uma build para clonar (mesmos campos de dados de
 * BuildPokemon em listas.h, sem nome/descricao, que sao so UI).
 * ivs/evs na ordem: HP, Atk, Def, Spe, SpA, SpD. ability_slot:
 * 0, 1 ou 2 (2 = habilidade oculta). gender: 0 macho, 1 femea,
 * 2 sem genero. */
typedef struct {
    uint16_t species;
    uint8_t form;
    uint8_t level;
    uint8_t nature;
    uint16_t ability;      /* ID de referencia (o core deriva a
                              habilidade do slot via setAbility) */
    uint8_t ability_slot;
    uint16_t item;
    uint16_t moves[4];
    uint8_t ivs[6];
    uint8_t evs[6];
    uint8_t shiny;
    uint8_t gender;
} PksmBuild;

/* Info lida de um slot do time (mesmo layout de PartyPkm). */
typedef struct {
    uint16_t species;
    uint8_t level;
    uint8_t shiny;
    uint8_t nature;
    uint16_t moves[4];
    uint16_t tid, sid;
    char ot_name[16];
    int empty;
} PksmPartyPkm;

/* Motivos de recusa do gate (vitrine). 0 = pode clonar.
 * Mesmos valores do Pokemon Cloner (source/pksmcore_wrap.h),
 * para a UI tratar os dois apps do mesmo jeito. */
#define CLONE_OK 0
#define CLONE_VITRINE_ESPECIE 1
#define CLONE_VITRINE_GOLPE 2
#define CLONE_VITRINE_FORMA 3
#define CLONE_VITRINE_HABILIDADE 4
#define CLONE_VITRINE_ITEM 5
#define CLONE_VITRINE_BOLA 6
#define CLONE_VITRINE_OCULTA_GEN4 7 /* habilidade oculta em Gen 4: A CONFIRMAR */
#define CLONE_VITRINE_NATURE_GEN2 8 /* nature impossivel naquele nivel (Gen 2) */
#define CLONE_ERRO_ARGS 9
#define CLONE_ERRO_FINALIZAR 10
#define CLONE_ERRO_PERSONAL 11
#define CLONE_ERRO_GERACAO 12

/* Texto curto do motivo (para a UI). Nunca retorna NULL. */
const char* pksmcore_reason_text(int reason);

/* Abre o save que ja esta no buffer (buf/size). O buffer precisa
 * continuar vivo ate pksmcore_close(). Retorna 0 se ok;
 * -1 se o save nao foi reconhecido pelo core (Sav::getSave nulo). */
int pksmcore_open(uint8_t* buf, uint32_t size);
/* Fecha a sessao (destroi o Sav). Chamar antes de liberar o buffer. */
void pksmcore_close(void);
/* 1 se os checksums do save estavam validos na abertura, 0 se
 * invalidos, -1 sem sessao. So informativo (o resign corrige os
 * checksums ao editar). Em Gen 1/2 o checksumsValid verifica pouco
 * (ver docs/deteccao-multigeracao.md) — por isso o V2 so AVISA e
 * nao recusa, diferente do Cloner. */
int pksmcore_open_checksums_ok(void);

/* Geracao do save aberto: 1-7; 0 = sem sessao ou geracao nao
 * suportada por este app (Gen 8/9, LGPE). */
int pksmcore_generation(void);
/* Nome do jogo para exibir ("Pokemon Ultra Sun", "Pokemon Gold",
 * "Pokemon Ruby/Sapphire", ...). 0 ok, -1 erro. A fonte e o Sav
 * (Sav::version), nao o nome da pasta do Checkpoint. Em Gen 1 e
 * Gen 3 o core nao distingue os jogos gemeos (Red/Blue/Yellow e
 * Ruby/Sapphire, FireRed/LeafGreen): o nome sai combinado. */
int pksmcore_game_name(char* out, size_t n);
/* Cap de dinheiro do save aberto: 999999 em Gen 1-5, 9999999 em
 * Gen 6/7. 0 sem sessao. */
uint32_t pksmcore_money_max(void);

/* Dinheiro atual do treinador (Sav::money). 0 sem sessao. */
uint32_t pksmcore_money(void);
/* Dinheiro para v (limitado ao cap da geracao); faz finishEditing
 * + verifica checksums. 0 ok, -1 erro. */
int pksmcore_set_money(uint32_t v);

/* Quantidade de Pokemon no time (Sav::partyCount). 0 sem sessao. */
int pksmcore_party_count(void);
/* 1 se o slot do time esta vazio, 0 se ocupado, -1 erro. */
int pksmcore_party_slot_empty(int slot);
/* Le um slot do time para out. 0 ok, -1 vazio/invalido. */
int pksmcore_read_party(int slot, PksmPartyPkm* out);

/* Nivel 100 no slot do time (PKX::level(100) calcula o EXP pela
 * taxa de crescimento do core; partyLevel + updatePartyData
 * atualizam os stats do time). Vale para todas as geracoes.
 * 0 ok; -1 slot vazio; -2 erro. */
int pksmcore_set_level100(int slot);
/* Alterna shiny no slot do time (PKX::shiny(!shiny) gera um PID
 * valido via getRandomPID). Em Gen 1 nao existe shiny no jogo:
 * recusa com -2 sem tocar no save. Retorna 1 se ficou shiny,
 * 2 se ficou normal; -1 slot vazio; -2 erro. */
int pksmcore_toggle_shiny(int slot);

/* Primeiro espaco vazio da caixa (Sav::maxBoxes x slots por caixa:
 * 30 nas Gens 3-7; 20 INT / 30 JPN em Gen 1/2).
 * 0 ok (box/slot saidos); -1 caixa cheia; -2 erro. */
int pksmcore_find_free_box(int* out_box, int* out_slot);
/* Especie no slot da caixa (para verificar o clone). 0 se vazio,
 * -1 erro. */
int pksmcore_box_species(int box, int slot);
/* Le um slot da caixa para out (mesmo layout de PksmPartyPkm:
 * especie, nivel, shiny, etc.). 0 ok, -1 vazio/invalido.
 * Usado pela verificacao pos-clone da caixa (M3). */
int pksmcore_read_box(int box, int slot, PksmPartyPkm* out);

/* Gate de vitrine: constroi o PKX em memoria (dry-run, sem escrever
 * nada no save) e valida especie/golpes/forma/habilidade/item/bola
 * com as funcoes do proprio core + invalidTransferReason().
 * Retorna CLONE_OK (0) ou um dos motivos CLONE_VITRINE_* /
 * CLONE_ERRO_*. seed alimenta o RNG do core (PID/shiny). */
int pksmcore_gate_build(const PksmBuild* b, uint32_t seed);

/* Constroi um PKM a partir da build com o core e o grava no
 * destino (dest: 0 = time/slot, 1 = caixa/box, box_slot).
 * Faz o gate de novo por dentro (nunca escreve uma build vitrine),
 * injeta, registra na Pokedex (sav->dex), termina com
 * finishEditing() + checksumsValid().
 * seed alimenta o RNG do core (PID, encryption constant);
 * met_year e o ano completo (ex.: 2026), met_month 1-12,
 * met_day 1-31. TID/SID/OT/versao/idioma/pais/regiao sao lidos
 * do proprio save (Sav), nao dos parametros.
 * Retorna CLONE_OK (0) ou um motivo CLONE_VITRINE_* / CLONE_ERRO_*.
 * Em caso de erro, NADA foi gravado em disco pelo shim (o buffer em
 * memoria pode estar sujo — o app restaura o .bak e recarrega).
 * Regras por geracao em docs/deteccao-multigeracao.md §5. */
int pksmcore_clone_build(const PksmBuild* b, uint32_t seed,
                         int met_year, int met_month, int met_day,
                         int dest, int slot, int box, int box_slot);

#ifdef __cplusplus
}
#endif
