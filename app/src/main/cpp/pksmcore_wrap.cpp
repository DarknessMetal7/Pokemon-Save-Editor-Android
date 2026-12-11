/* Shim reaproveitado do Editor V2 3DS sem mudanca de logica
 * (ver nota no topo de pksmcore_wrap.h). */
/* Shim fino sobre o PKSM-Core. Traduz as chamadas C do nosso editor
 * para as classes do core (pksm::Sav / pksm::PKX). Nenhum offset de
 * save, criptografia de PKM ou checksum aparece aqui: o core e a
 * fonte da verdade para tudo isso.
 *
 * Geracoes cobertas: 1-7 (Gen 1/2 Virtual Console, Gen 3 GBA VC
 * inject, Gen 4/5 DS, Gen 6/7 3DS). A deteccao do save e por
 * CONTEUDO (Sav::getSave): o tamanho do arquivo e o nome da pasta
 * do Checkpoint sao so dicas — ver docs/deteccao-multigeracao.md.
 * Adaptado do shim multi-geracao do Pokemon Cloner (que cobre
 * Gen 1/2/4/5) + ramo NOVO de Gen 3 (PK3/Sav3).
 *
 * Fluxo (verificado no codigo do core):
 *  - pksmcore_open: o buffer do C e referenciado por um shared_ptr
 *    de deleter vazio (o C continua dono do buffer); Sav::getSave
 *    compartilha esse buffer, entao o Sav edita o buffer do C em
 *    place. Depois de finishEditing(), o buffer ja contem o save
 *    re-assinado e o C o grava no disco como antes.
 *  - Cada edicao termina com Sav::finishEditing() (resign: re-cripto-
 *    grafa as caixas, recalcula os checksums dos blocos e, em Gen 7,
 *    re-assina com memecrypto) + Sav::checksumsValid() como
 *    auto-verificacao. Se a verificacao falhar, a funcao retorna
 *    erro e o app restaura o .bak (mesmo fluxo da V1).
 *  - Leitura de PKM: Sav::pkm(slot) / pkm(box, slot) devolve um PKX
 *    descriptografado (o construtor PK6/PK7 descriptografa sozinho);
 *    escrita: Sav::pkm(pk, ...) criptografa o PKM antes de copiar.
 *  - Clone: PKX::getPKM(gen, nullptr, len) cria um PKM zerado do
 *    tamanho da geracao; os campos sao preenchidos na ordem que o
 *    core exige (shiny() precisa de especie, TID/SID, versao,
 *    nature, genero, forma e abilityNumber ja definidos, pois usa
 *    getRandomPID). O construtor e UM POR GERACAO — nunca conversao
 *    entre geracoes (transfer() destroi a build).
 *  - O core e praticamente livre de excecoes (README do core: so
 *    a descriptografia de Gen 8 pode lancar, e nunca a usamos);
 *    mesmo assim cada funcao extern "C" e protegida por try/catch
 *    para nenhuma excecao atravessar para o C.
 *
 * Regras de construcao por geracao (docs/deteccao-multigeracao.md §5):
 *  - Gen 1: sem habilidade/nature/PID/SID/Ball/item/met. IVs viram DVs
 *    (0-15, mapeamento IV*15/31); EVs viram stat exp (EV>0 -> 65535,
 *    senao 0). Shiny e nature NAO sao aplicados (o jogo nao os usa).
 *    Item descartado (em Gen 1 o byte e o catchRate).
 *  - Gen 2: sem habilidade/PID/SID/Ball. Nature = EXP % 25: a EXP e
 *    calculada direto (base do nivel + delta) e o nivel e verificado
 *    depois; se a nature for impossivel naquele nivel, o gate recusa.
 *    Shiny = DVs fixos (o setter do core os forca). Item convertido
 *    nacional -> Gen 2 (ItemConverter::nationalToG2); sem equivalente,
 *    vitrine. Met level truncado em 6 bits pelo proprio core.
 *  - Gen 3: formato moderno reduzido (PK3, 80 bytes): nature OK,
 *    ability slot 0/1 apenas (oculta NAO existe em Gen 3 -> vitrine),
 *    item via nationalToG3 (128 = sem equivalente -> vitrine), ball
 *    Poke, EVs <=252/total <=510, gender/forma antes de ability/shiny.
 *    SEM metDate (metYear/metMonth/metDay sao no-ops no core),
 *    SEM cast PK6/PK7, SEM country/region.
 *  - Gen 4: como Gen 6/7, mas sem country/region e com habilidade
 *    oculta (slot 2) RECUSADA (A CONFIRMAR — ver doc §5.4).
 *  - Gen 5: como Gen 6/7, sem country/region; oculta OK.
 *  - Gen 6/7: igual ao V2 original (OT/TID/SID/idioma/pais herdados
 *    do save) + registro na Pokedex (sav->dex), que o V2 nao fazia.
 *
 * invalidTransferReason(): o core verifica especie/golpes/forma/
 * habilidade/item/bola. Duas excecoes documentadas, tratadas aqui
 * (iguais as do Cloner):
 *  (a) Gen 1: a checagem de item le PK1::heldItem2(), que em Gen 1 e
 *      o catchRate, nao um item segurado — QUALQUER motivo do core
 *      e ignorado em Gen 1 (o gate proprio ja validou
 *      especie/golpes/forma antes de construir).
 *  (b) Item "nenhum" (ID 0): se o conjunto de itens do core nao
 *      contiver o 0, o motivo ITEM com build sem item e ignorado.
 * O gate proprio (conjuntos do core) roda ANTES e cobre todas as
 * dimensoes; o invalidTransferReason() e a segunda confirmacao.
 * Detalhe Gen 3: o pre-gate NAO checa o item pelo ID nacional —
 * availableItems() de Gen 3 esta na numeracao Gen 3 (e o que o
 * proprio invalidTransferReason() confirma: ele compara heldItem3
 * com availableItems()). Em Gen 3 o item so e validado DEPOIS da
 * conversao nacionalToG3, no ramo + na segunda confirmacao.
 */

#include "pksmcore_wrap.h"

#include "enums/Ball.hpp"
#include "enums/GameVersion.hpp"
#include "enums/Gender.hpp"
#include "enums/Generation.hpp"
#include "enums/Language.hpp"
#include "enums/PKXHandler.hpp"
#include "enums/Stat.hpp"
#include "pkx/PK1.hpp"
#include "pkx/PK2.hpp"
#include "pkx/PK3.hpp"
#include "pkx/PK4.hpp"
#include "pkx/PK5.hpp"
#include "pkx/PK6.hpp"
#include "pkx/PK7.hpp"
#include "pkx/PKX.hpp"
#include "sav/Sav.hpp"
#include "utils/DateTime.hpp"
#include "utils/ValueConverter.hpp"
#include "utils/random.hpp"

#include <cstdio>
#include <cstring>
#include <memory>
#include <string>

namespace
{

std::shared_ptr<u8[]> g_buf; /* deleter vazio: aponta p/ o buffer do C */
std::unique_ptr<pksm::Sav> g_sav;
int g_openChecksumsOk = -1;

/* Finaliza a edicao e verifica: 1 ok, 0 falhou. */
int finishAndVerify(void)
{
    if (!g_sav)
    {
        return 0;
    }
    g_sav->finishEditing();
    return g_sav->checksumsValid() ? 1 : 0;
}

/* Ordem dos IVs/EVs do core: HP, Atk, Def, Spe, SpA, SpD — a mesma
 * das nossas listas (ver listas.h). */
const pksm::Stat STATS[6] = {pksm::Stat::HP, pksm::Stat::ATK, pksm::Stat::DEF,
                             pksm::Stat::SPD, pksm::Stat::SPATK, pksm::Stat::SPDEF};

/* Geracao do save aberto como int (1-7), 0 sem sessao ou sem
 * suporte neste app. */
int generationInt(void)
{
    if (!g_sav)
    {
        return 0;
    }
    pksm::Generation gen = g_sav->generation();
    if (gen == pksm::Generation::ONE)
    {
        return 1;
    }
    if (gen == pksm::Generation::TWO)
    {
        return 2;
    }
    if (gen == pksm::Generation::THREE)
    {
        return 3;
    }
    if (gen == pksm::Generation::FOUR)
    {
        return 4;
    }
    if (gen == pksm::Generation::FIVE)
    {
        return 5;
    }
    if (gen == pksm::Generation::SIX)
    {
        return 6;
    }
    if (gen == pksm::Generation::SEVEN)
    {
        return 7;
    }
    return 0;
}

/* Limite de especies por geracao (FORMAT_SPECIES_LIMIT do core). */
int speciesLimit(pksm::Generation gen)
{
    if (gen == pksm::Generation::ONE)
    {
        return 151;
    }
    if (gen == pksm::Generation::TWO)
    {
        return 251;
    }
    if (gen == pksm::Generation::THREE)
    {
        return 386;
    }
    if (gen == pksm::Generation::FOUR)
    {
        return 493;
    }
    if (gen == pksm::Generation::FIVE)
    {
        return 649;
    }
    if (gen == pksm::Generation::SIX)
    {
        return 721;
    }
    if (gen == pksm::Generation::SEVEN)
    {
        return 807;
    }
    return 0;
}

/* Comprimento do PKX de caixa (getPKM) por geracao. Gen 1/2 dependem
 * do idioma do save (JP 59/63, INT 69/73). */
size_t boxLength(pksm::Generation gen, bool japanese)
{
    if (gen == pksm::Generation::ONE)
    {
        return japanese ? pksm::PK1::JP_LENGTH_WITH_NAMES
                        : pksm::PK1::INT_LENGTH_WITH_NAMES;
    }
    if (gen == pksm::Generation::TWO)
    {
        return japanese ? pksm::PK2::JP_LENGTH_WITH_NAMES
                        : pksm::PK2::INT_LENGTH_WITH_NAMES;
    }
    if (gen == pksm::Generation::THREE)
    {
        return pksm::PK3::BOX_LENGTH;
    }
    if (gen == pksm::Generation::FOUR)
    {
        return pksm::PK4::BOX_LENGTH;
    }
    if (gen == pksm::Generation::FIVE)
    {
        return pksm::PK5::BOX_LENGTH;
    }
    return 232; /* PK6/PK7 */
}

/* Slots por caixa: 30 nas Gens 3-7; 20 INT / 30 JPN em Gen 1/2
 * (Sav::maxSlot() = maxBoxes() * maxPkmInBox em Gen 1/2). */
int slotsPerBox(void)
{
    int boxes;
    if (!g_sav)
    {
        return 0;
    }
    boxes = g_sav->maxBoxes();
    if (boxes <= 0)
    {
        return 0;
    }
    return g_sav->maxSlot() / boxes;
}

/* Resolve a habilidade pelo slot da build (semantica do V2:
 * ability_slot 0/1/2, sendo 2 = oculta). setAbility(slot) resolve
 * a habilidade pela tabela Personal da especie/forma; confere se
 * a habilidade resultante e o ID da build. Se a build nao traz ID
 * de habilidade (ability == 0), aceita o que o slot resolver.
 * Divergiu -> VITRINE_HABILIDADE (ex.: Gengar Levitate em Gen 7,
 * onde o slot 0 e Cursed Body). */
int applyAbility(pksm::PKX* pk, const PksmBuild* b)
{
    pk->setAbility(b->ability_slot);
    if (b->ability != 0 && pk->ability() != pksm::Ability(b->ability))
    {
        return CLONE_VITRINE_HABILIDADE;
    }
    return CLONE_OK;
}

/* Constroi o PKX nativo da geracao do save a partir da build.
 * Nao escreve nada no save. Retorna nullptr + *reason em caso de
 * recusa/erro. O PKX devolvido pertence ao chamador. */
std::unique_ptr<pksm::PKX> buildPkx(const PksmBuild* b, uint32_t seed, int* reason)
{
    std::unique_ptr<pksm::PKX> pk;
    pksm::Generation gen;
    bool japanese = false;
    int limit;
    int r;

    *reason = CLONE_OK;
    if (!b || !g_sav)
    {
        *reason = CLONE_ERRO_ARGS;
        return nullptr;
    }
    gen = g_sav->generation();
    limit = speciesLimit(gen);
    if (limit == 0)
    {
        *reason = CLONE_ERRO_GERACAO;
        return nullptr;
    }
    if (b->species == 0 || b->species > limit || b->level == 0 || b->level > 100 ||
        b->nature > 24 || b->ability_slot > 2 || b->gender > 2)
    {
        *reason = CLONE_ERRO_ARGS;
        return nullptr;
    }
    /* IVs das listas sao 0-31 em todas as geracoes (em Gen 1/2 eles
     * sao mapeados para DVs 0-15 dentro do ramo). Valor maior que
     * 31 seria truncado em silencio pelo core — recusar. */
    for (int i = 0; i < 6; i++)
    {
        if (b->ivs[i] > 31)
        {
            *reason = CLONE_ERRO_ARGS;
            return nullptr;
        }
    }
    /* Gen 4: habilidade oculta (slot 2) recusada ate confirmar o que
     * PersonalDPPtHGSS::ability(esp, 2) devolve (doc §5.4). */
    if (gen == pksm::Generation::FOUR && b->ability_slot == 2)
    {
        *reason = CLONE_VITRINE_OCULTA_GEN4;
        return nullptr;
    }
    /* Gen 3: habilidade oculta NAO existe no jogo (PK3 tem
     * hiddenAbility() mas o slot 2 nao corresponde a nada obtivel
     * legitimamente em R/S/E/FR/LG) -> vitrine. */
    if (gen == pksm::Generation::THREE && b->ability_slot == 2)
    {
        *reason = CLONE_VITRINE_HABILIDADE;
        return nullptr;
    }
    /* Gate proprio, antes de construir: especie e golpes precisam
     * existir no jogo carregado (conjuntos do core). */
    if (g_sav->availableSpecies().count(pksm::Species(b->species)) == 0)
    {
        *reason = CLONE_VITRINE_ESPECIE;
        return nullptr;
    }
    for (int i = 0; i < 4; i++)
    {
        if (b->moves[i] != 0 &&
            g_sav->availableMoves().count(pksm::Move(b->moves[i])) == 0)
        {
            *reason = CLONE_VITRINE_GOLPE;
            return nullptr;
        }
    }
    if (b->form >= g_sav->formCount(pksm::Species(b->species)))
    {
        *reason = CLONE_VITRINE_FORMA;
        return nullptr;
    }
    if (gen != pksm::Generation::ONE && gen != pksm::Generation::TWO &&
        gen != pksm::Generation::THREE)
    {
        /* Item nacional: a numeracao do item segurado e a nacional
         * em Gen 4+. Em Gen 3 a numeracao e outra (ver comentario
         * no topo do arquivo): o item Gen 3 e validado no ramo,
         * depois da conversao nacionalToG3. */
        if (b->item != 0 &&
            g_sav->availableItems().count((int)b->item) == 0)
        {
            *reason = CLONE_VITRINE_ITEM;
            return nullptr;
        }
    }
    if (gen != pksm::Generation::ONE && gen != pksm::Generation::TWO)
    {
        if (g_sav->availableBalls().count(pksm::Ball::Poke) == 0)
        {
            *reason = CLONE_VITRINE_BOLA;
            return nullptr;
        }
    }

    pksm::seedRand(seed ? seed : 0x12345678u);
    japanese = (g_sav->language() == pksm::Language::JPN);
    pk = pksm::PKX::getPKM(gen, nullptr, boxLength(gen, japanese));
    if (!pk)
    {
        /* Provavel falta da tabela Personal da geracao. */
        *reason = CLONE_ERRO_PERSONAL;
        return nullptr;
    }

    pk->species(pksm::Species(b->species));
    pk->TID(g_sav->TID());
    pk->version(g_sav->version());
    /* Genero e forma: em Gen 3+ vao aqui (antes de ability/shiny, que
     * usam gender/forma no PID). Em Gen 1/2 sao derivados dos DVs e
     * sao definidos DEPOIS dos DVs, dentro do ramo abaixo. */
    if (gen != pksm::Generation::ONE && gen != pksm::Generation::TWO)
    {
        pk->gender(pksm::Gender(b->gender));
        pk->alternativeForm(b->form);
    }

    if (gen == pksm::Generation::ONE || gen == pksm::Generation::TWO)
    {
        /* ---- Gen 1/2: formato reduzido (doc §5.1-5.2) ---- */
        for (int i = 0; i < 4; i++)
        {
            pk->move((u8)i, pksm::Move(b->moves[i]));
            pk->healPP((u8)i);
            pk->PPUp((u8)i, 0);
        }
        for (int i = 0; i < 6; i++)
        {
            /* IV 0-31 -> DV 0-15 (IV*15/31); EV>0 -> stat exp maxima. */
            pk->iv(STATS[i], (u8)((b->ivs[i] * 15) / 31));
            pk->ev(STATS[i], b->evs[i] > 0 ? (u16)0xFFFF : (u16)0);
        }
        /* Forma (Unown) e genero DEPOIS dos DVs: ambos sao derivados
         * dos DVs em Gen 1/2 e os setters os ajustam. */
        pk->alternativeForm(b->form);
        pk->gender(pksm::Gender(b->gender));
        if (gen == pksm::Generation::TWO)
        {
            /* Shiny DEPOIS dos DVs/genero: o setter reescreve os DVs
             * (DEF/SPD/SPATK=10, ATK=7 se shiny; ATK=8 se nao). */
            pk->shiny(b->shiny != 0);
            /* Item: converte nacional -> Gen 2; sem equivalente, vitrine. */
            if (b->item != 0)
            {
                u16 g2 = pksm::ItemConverter::nationalToG2(b->item);
                if (g2 == pksm::ItemConverter::ITEM_NOT_CONVERTIBLE)
                {
                    *reason = CLONE_VITRINE_ITEM;
                    return nullptr;
                }
                auto pk2 = static_cast<pksm::PK2*>(pk.get());
                pk2->heldItem2((u8)g2);
                if (g_sav->availableItems().count((int)g2) == 0)
                {
                    *reason = CLONE_VITRINE_ITEM;
                    return nullptr;
                }
            }
            /* Nature = EXP % 25: calcula a EXP final direto e verifica
             * o nivel. Ordem correta: level() primeiro (EXP base), depois
             * experience() com o delta; nunca nature() depois de level(). */
            pk->level(b->level);
            {
                u32 baseExp = pk->experience();
                u32 delta = (u32)(((int)b->nature - (int)(baseExp % 25)) % 25 + 25) % 25;
                pk->experience(baseExp + delta);
                if (pk->level() != b->level)
                {
                    *reason = CLONE_VITRINE_NATURE_GEN2;
                    return nullptr;
                }
            }
            pk->metLocation(0);
            pk->metLevel(b->level); /* o core trunca em 6 bits (& 0x3F) */
            pk->otGender(g_sav->gender());
        }
        else
        {
            /* Gen 1: sem shiny, sem nature, sem item (o byte seria o
             * catchRate). So especie, nivel, golpes, DVs e stat exp. */
            pk->level(b->level);
        }
        pk->otName(g_sav->otName());
        pk->otFriendship(pk->baseFriendship());
        pk->language(g_sav->language());
        /* currentHandler e sempre OT em Gen 1/2 (setter vazio no core). */
    }
    else if (gen == pksm::Generation::THREE)
    {
        /* ---- Gen 3: formato moderno reduzido (PK3, doc §5.3) ---- */
        int evTotal = 0;
        for (int i = 0; i < 6; i++)
        {
            if (b->evs[i] > 252)
            {
                *reason = CLONE_ERRO_ARGS;
                return nullptr;
            }
            evTotal += b->evs[i];
        }
        if (evTotal > 510)
        {
            *reason = CLONE_ERRO_ARGS;
            return nullptr;
        }
        pk->encryptionConstant(pksm::randomNumber(1, 0xFFFFFFFFu));
        pk->SID(g_sav->SID());
        pk->nature(pksm::Nature(b->nature));
        r = applyAbility(pk.get(), b);
        if (r != CLONE_OK)
        {
            *reason = r;
            return nullptr;
        }
        /* Habilidade resolvida: confere se ela existe neste jogo. */
        if (g_sav->availableAbilities().count(pk->ability()) == 0)
        {
            *reason = CLONE_VITRINE_HABILIDADE;
            return nullptr;
        }
        /* shiny() so depois de especie, TID/SID, versao, nature,
         * genero, forma e abilityNumber (getRandomPID). */
        pk->shiny(b->shiny != 0);
        pk->level(b->level);
        for (int i = 0; i < 4; i++)
        {
            pk->move((u8)i, pksm::Move(b->moves[i]));
            pk->healPP((u8)i);
            pk->PPUp((u8)i, 0);
        }
        for (int i = 0; i < 6; i++)
        {
            pk->iv(STATS[i], b->ivs[i]);
            pk->ev(STATS[i], b->evs[i]);
        }
        /* Item: converte nacional -> Gen 3; sem equivalente, vitrine.
         * A pertinencia do ID Gen 3 ao jogo e confirmada abaixo pelo
         * invalidTransferReason() (availableItems() Gen 3). */
        if (b->item != 0)
        {
            u16 g3 = pksm::ItemConverter::nationalToG3(b->item);
            if (g3 == pksm::ItemConverter::ITEM_NOT_CONVERTIBLE)
            {
                *reason = CLONE_VITRINE_ITEM;
                return nullptr;
            }
            auto pk3 = static_cast<pksm::PK3*>(pk.get());
            pk3->heldItem3(g3);
        }
        pk->ball(pksm::Ball::Poke);
        /* SEM metDate: metYear/metMonth/metDay sao no-ops em PK3
         * (sempre 1900/1/1) — a data de encontro nao existe em Gen 3.
         * SEM country/region/consoleRegion: nao existem em PK3 nem
         * em Sav3 (retornam 0, setters no-ops). */
        pk->metLevel(b->level);
        pk->metLocation(0);
        pk->otName(g_sav->otName());
        pk->otGender(g_sav->gender());
        pk->otFriendship(pk->baseFriendship());
        pk->language(g_sav->language());
        pk->currentHandler(pksm::PKXHandler::OT); /* no-op em PK3 */
    }
    else
    {
        /* ---- Gen 4/5/6/7: formato moderno ---- */
        int evTotal = 0;
        for (int i = 0; i < 6; i++)
        {
            if (b->evs[i] > 252)
            {
                *reason = CLONE_ERRO_ARGS;
                return nullptr;
            }
            evTotal += b->evs[i];
        }
        if (evTotal > 510)
        {
            *reason = CLONE_ERRO_ARGS;
            return nullptr;
        }
        pk->encryptionConstant(pksm::randomNumber(1, 0xFFFFFFFFu));
        pk->SID(g_sav->SID());
        pk->nature(pksm::Nature(b->nature));
        r = applyAbility(pk.get(), b);
        if (r != CLONE_OK)
        {
            *reason = r;
            return nullptr;
        }
        /* Habilidade resolvida: confere se ela existe neste jogo. */
        if (g_sav->availableAbilities().count(pk->ability()) == 0)
        {
            *reason = CLONE_VITRINE_HABILIDADE;
            return nullptr;
        }
        /* shiny() so depois de especie, TID/SID, versao, nature,
         * genero, forma e abilityNumber (getRandomPID). */
        pk->shiny(b->shiny != 0);
        pk->level(b->level);
        for (int i = 0; i < 4; i++)
        {
            pk->move((u8)i, pksm::Move(b->moves[i]));
            pk->healPP((u8)i);
            pk->PPUp((u8)i, 0);
        }
        for (int i = 0; i < 6; i++)
        {
            pk->iv(STATS[i], b->ivs[i]);
            pk->ev(STATS[i], b->evs[i]);
        }
        pk->heldItem(b->item);
        pk->ball(pksm::Ball::Poke);
        pk->metDate(Date((u8)1, (u8)1, (u32)2026)); /* corrigido pelo chamador */
        pk->metLevel(b->level);
        pk->metLocation(0);
        pk->otName(g_sav->otName());
        pk->otGender(g_sav->gender());
        pk->otFriendship(pk->baseFriendship());
        pk->language(g_sav->language());
        /* country/region/consoleRegion SO existem em PK6/PK7. */
        if (gen == pksm::Generation::SIX)
        {
            auto pk6 = static_cast<pksm::PK6*>(pk.get());
            pk6->country(g_sav->country());
            pk6->region(g_sav->subRegion());
            pk6->consoleRegion(g_sav->consoleRegion());
        }
        else if (gen == pksm::Generation::SEVEN)
        {
            auto pk7 = static_cast<pksm::PK7*>(pk.get());
            pk7->country(g_sav->country());
            pk7->region(g_sav->subRegion());
            pk7->consoleRegion(g_sav->consoleRegion());
        }
        pk->currentHandler(pksm::PKXHandler::OT);
    }

    /* Segunda confirmacao: invalidTransferReason() do core sobre o PKX
     * ja construido. Excecoes documentadas no cabecalho do arquivo. */
    {
        pksm::Sav::BadTransferReason bad = g_sav->invalidTransferReason(*pk);
        if (bad != pksm::Sav::BadTransferReason::OKAY)
        {
            if (gen == pksm::Generation::ONE)
            {
                /* Quirk (a): em Gen 1 o item lido e o catchRate. Ignora. */
            }
            else if (bad == pksm::Sav::BadTransferReason::ITEM && b->item == 0)
            {
                /* Quirk (b): build sem item. Ignora. */
            }
            else
            {
                switch (bad)
                {
                    case pksm::Sav::BadTransferReason::MOVE:
                        *reason = CLONE_VITRINE_GOLPE;
                        break;
                    case pksm::Sav::BadTransferReason::SPECIES:
                        *reason = CLONE_VITRINE_ESPECIE;
                        break;
                    case pksm::Sav::BadTransferReason::FORM:
                        *reason = CLONE_VITRINE_FORMA;
                        break;
                    case pksm::Sav::BadTransferReason::ABILITY:
                        *reason = CLONE_VITRINE_HABILIDADE;
                        break;
                    case pksm::Sav::BadTransferReason::ITEM:
                        *reason = CLONE_VITRINE_ITEM;
                        break;
                    case pksm::Sav::BadTransferReason::BALL:
                        *reason = CLONE_VITRINE_BOLA;
                        break;
                    default:
                        *reason = CLONE_ERRO_ARGS;
                        break;
                }
                return nullptr;
            }
        }
    }

    *reason = CLONE_OK;
    return pk;
}

void fillPkm(const pksm::PKX* pk, PksmPartyPkm* out)
{
    std::string ot;
    memset(out, 0, sizeof(*out));
    out->species = (uint16_t)pk->species();
    out->level   = pk->level();
    out->shiny   = pk->shiny() ? 1 : 0;
    out->nature  = static_cast<uint8_t>(pk->nature());
    for (int i = 0; i < 4; i++)
    {
        out->moves[i] = (uint16_t)pk->move((u8)i);
    }
    out->tid = pk->TID();
    out->sid = pk->SID();
    ot       = pk->otName();
    size_t n = ot.size() < 15 ? ot.size() : 15;
    memcpy(out->ot_name, ot.c_str(), n);
    out->ot_name[n] = '\0';
    out->empty      = 0;
}

} // namespace

extern "C" const char* pksmcore_reason_text(int reason)
{
    try
    {
        switch (reason)
        {
            case CLONE_OK:
                return "OK";
            case CLONE_VITRINE_ESPECIE:
                return "Especie nao existe neste jogo";
            case CLONE_VITRINE_GOLPE:
                return "Golpe nao existe neste jogo";
            case CLONE_VITRINE_FORMA:
                return "Forma nao existe neste jogo";
            case CLONE_VITRINE_HABILIDADE:
                return "Habilidade nao existe neste jogo";
            case CLONE_VITRINE_ITEM:
                return "Item nao existe neste jogo";
            case CLONE_VITRINE_BOLA:
                return "Bola nao existe neste jogo";
            case CLONE_VITRINE_OCULTA_GEN4:
                return "Habilidade oculta nao confirmada em Gen 4";
            case CLONE_VITRINE_NATURE_GEN2:
                return "Nature impossivel neste nivel (Gen 2)";
            case CLONE_ERRO_ARGS:
                return "Build invalida";
            case CLONE_ERRO_FINALIZAR:
                return "Falha ao finalizar o save";
            case CLONE_ERRO_PERSONAL:
                return "Falta a tabela Personal desta geracao";
            case CLONE_ERRO_GERACAO:
                return "Geracao nao suportada";
            default:
                return "Erro desconhecido";
        }
    }
    catch (...)
    {
        return "Erro desconhecido";
    }
}

extern "C" int pksmcore_open(uint8_t* buf, uint32_t size)
{
    try
    {
        if (!buf || size == 0)
        {
            return -1;
        }
        pksmcore_close();
        /* shared_ptr com deleter vazio: compartilha o ponteiro sem
         * assumir a posse (o buffer e malloc do C e liberado pelo C). */
        g_buf = std::shared_ptr<u8[]>(buf, [](u8*) {});
        g_sav = pksm::Sav::getSave(g_buf, size);
        if (!g_sav)
        {
            g_buf.reset();
            return -1;
        }
        g_openChecksumsOk = g_sav->checksumsValid() ? 1 : 0;
        g_sav->beginEditing();
        return 0;
    }
    catch (...)
    {
        pksmcore_close();
        return -1;
    }
}

extern "C" void pksmcore_close(void)
{
    try
    {
        g_sav.reset();
        g_buf.reset();
        g_openChecksumsOk = -1;
    }
    catch (...)
    {
    }
}

extern "C" int pksmcore_open_checksums_ok(void)
{
    try
    {
        return g_openChecksumsOk;
    }
    catch (...)
    {
        return -1;
    }
}

extern "C" int pksmcore_generation(void)
{
    try
    {
        return generationInt();
    }
    catch (...)
    {
        return 0;
    }
}

extern "C" int pksmcore_game_name(char* out, size_t n)
{
    try
    {
        const char* name = "?";
        if (!g_sav || !out || n == 0)
        {
            return -1;
        }
        pksm::GameVersion v = g_sav->version();
        if (v == pksm::GameVersion::X)
        {
            name = "Pokemon X";
        }
        else if (v == pksm::GameVersion::Y)
        {
            name = "Pokemon Y";
        }
        else if (v == pksm::GameVersion::OR)
        {
            name = "Pokemon Omega Ruby";
        }
        else if (v == pksm::GameVersion::AS)
        {
            name = "Pokemon Alpha Sapphire";
        }
        else if (v == pksm::GameVersion::SN)
        {
            name = "Pokemon Sun";
        }
        else if (v == pksm::GameVersion::MN)
        {
            name = "Pokemon Moon";
        }
        else if (v == pksm::GameVersion::US)
        {
            name = "Pokemon Ultra Sun";
        }
        else if (v == pksm::GameVersion::UM)
        {
            name = "Pokemon Ultra Moon";
        }
        else if (v == pksm::GameVersion::D)
        {
            name = "Pokemon Diamond";
        }
        else if (v == pksm::GameVersion::P)
        {
            name = "Pokemon Pearl";
        }
        else if (v == pksm::GameVersion::Pt)
        {
            name = "Pokemon Platinum";
        }
        else if (v == pksm::GameVersion::HG)
        {
            name = "Pokemon HeartGold";
        }
        else if (v == pksm::GameVersion::SS)
        {
            name = "Pokemon SoulSilver";
        }
        else if (v == pksm::GameVersion::B)
        {
            name = "Pokemon Black";
        }
        else if (v == pksm::GameVersion::W)
        {
            name = "Pokemon White";
        }
        else if (v == pksm::GameVersion::B2)
        {
            name = "Pokemon Black 2";
        }
        else if (v == pksm::GameVersion::W2)
        {
            name = "Pokemon White 2";
        }
        else if (v == pksm::GameVersion::RD)
        {
            name = "Pokemon Red";
        }
        else if (v == pksm::GameVersion::GN)
        {
            name = "Pokemon Green/Blue";
        }
        else if (v == pksm::GameVersion::BU)
        {
            name = "Pokemon Blue (JP)";
        }
        else if (v == pksm::GameVersion::YW)
        {
            name = "Pokemon Yellow";
        }
        else if (v == pksm::GameVersion::GD)
        {
            name = "Pokemon Gold";
        }
        else if (v == pksm::GameVersion::SV)
        {
            name = "Pokemon Silver";
        }
        else if (v == pksm::GameVersion::C)
        {
            name = "Pokemon Crystal";
        }
        else if (v == pksm::GameVersion::S)
        {
            /* O core nao distingue Ruby de Sapphire: version()
             * devolve S para os dois (Sav3::version). */
            name = "Pokemon Ruby/Sapphire";
        }
        else if (v == pksm::GameVersion::R)
        {
            name = "Pokemon Ruby";
        }
        else if (v == pksm::GameVersion::E)
        {
            name = "Pokemon Emerald";
        }
        else if (v == pksm::GameVersion::FR)
        {
            /* O core nao distingue FireRed de LeafGreen: version()
             * devolve FR para os dois (Sav3::version). */
            name = "Pokemon FireRed/LeafGreen";
        }
        else if (v == pksm::GameVersion::LG)
        {
            name = "Pokemon LeafGreen";
        }
        snprintf(out, n, "%s", name);
        return 0;
    }
    catch (...)
    {
        return -1;
    }
}

extern "C" uint32_t pksmcore_money_max(void)
{
    try
    {
        if (!g_sav)
        {
            return 0;
        }
        pksm::Generation gen = g_sav->generation();
        if (gen == pksm::Generation::SIX || gen == pksm::Generation::SEVEN)
        {
            return 9999999;
        }
        /* Gen 1-5: o teto do jogo e 999999. Para geracoes fora do
         * escopo (LGPE/Gen 8/9), o valor conservador e o mesmo. */
        return 999999;
    }
    catch (...)
    {
        return 0;
    }
}

extern "C" uint32_t pksmcore_money(void)
{
    try
    {
        if (!g_sav)
        {
            return 0;
        }
        return g_sav->money();
    }
    catch (...)
    {
        return 0;
    }
}

extern "C" int pksmcore_set_money(uint32_t v)
{
    try
    {
        uint32_t cap;
        if (!g_sav)
        {
            return -1;
        }
        /* Respeita o cap da geracao (Gen 1-5: 999999; Gen 6/7:
         * 9999999): nunca escreve um valor que o jogo nao aceita. */
        cap = pksmcore_money_max();
        if (cap > 0 && v > cap)
        {
            v = cap;
        }
        g_sav->money(v);
        return finishAndVerify() ? 0 : -1;
    }
    catch (...)
    {
        return -1;
    }
}

extern "C" int pksmcore_party_count(void)
{
    try
    {
        if (!g_sav)
        {
            return 0;
        }
        return (int)g_sav->partyCount();
    }
    catch (...)
    {
        return 0;
    }
}

extern "C" int pksmcore_party_slot_empty(int slot)
{
    try
    {
        std::unique_ptr<pksm::PKX> pk;
        if (!g_sav || slot < 0 || slot >= 6)
        {
            return -1;
        }
        pk = g_sav->pkm((u8)slot);
        if (!pk)
        {
            return -1;
        }
        return pk->species() == pksm::Species::None ? 1 : 0;
    }
    catch (...)
    {
        return -1;
    }
}

extern "C" int pksmcore_read_party(int slot, PksmPartyPkm* out)
{
    try
    {
        std::unique_ptr<pksm::PKX> pk;
        if (!g_sav || !out || slot < 0 || slot >= 6)
        {
            return -1;
        }
        pk = g_sav->pkm((u8)slot);
        if (!pk || pk->species() == pksm::Species::None)
        {
            if (out)
            {
                memset(out, 0, sizeof(*out));
                out->empty = 1;
            }
            return -1;
        }
        fillPkm(pk.get(), out);
        return 0;
    }
    catch (...)
    {
        return -1;
    }
}

extern "C" int pksmcore_set_level100(int slot)
{
    try
    {
        std::unique_ptr<pksm::PKX> pk;
        if (!g_sav || slot < 0 || slot >= 6)
        {
            return -2;
        }
        pk = g_sav->pkm((u8)slot);
        if (!pk || pk->species() == pksm::Species::None)
        {
            return -1;
        }
        /* level() ajusta o EXP pela taxa de crescimento do core
         * (Personal*); partyLevel() ajusta o nivel do time e
         * updatePartyData() recalcula HP/stats de batalha. Os tres
         * existem na base PKX em todas as geracoes (PK1/PK2/PK3
         * incluidos). */
        pk->level(100);
        pk->partyLevel(100);
        pk->updatePartyData();
        g_sav->pkm(*pk, (u8)slot);
        return finishAndVerify() ? 0 : -2;
    }
    catch (...)
    {
        return -2;
    }
}

extern "C" int pksmcore_toggle_shiny(int slot)
{
    try
    {
        std::unique_ptr<pksm::PKX> pk;
        bool wasShiny;
        if (!g_sav || slot < 0 || slot >= 6)
        {
            return -2;
        }
        /* Gen 1: nao existe shiny no jogo — recusa sem tocar no
         * save (um toggle aqui prometeria algo que o jogo nao
         * mostra). */
        if (g_sav->generation() == pksm::Generation::ONE)
        {
            return -2;
        }
        pk = g_sav->pkm((u8)slot);
        if (!pk || pk->species() == pksm::Species::None)
        {
            return -1;
        }
        /* shiny() gera um PID valido (getRandomPID) com o mesmo
         * genero/nature/forma/habilidade e o estado shiny pedido.
         * Em Gen 2 ele reescreve os DVs (regra dos DVs shiny). */
        wasShiny = pk->shiny();
        pk->shiny(!wasShiny);
        g_sav->pkm(*pk, (u8)slot);
        if (!finishAndVerify())
        {
            return -2;
        }
        return wasShiny ? 2 : 1;
    }
    catch (...)
    {
        return -2;
    }
}

extern "C" int pksmcore_find_free_box(int* out_box, int* out_slot)
{
    try
    {
        int boxes, slots;
        if (!g_sav || !out_box || !out_slot)
        {
            return -2;
        }
        boxes = g_sav->maxBoxes();
        slots = slotsPerBox();
        if (boxes <= 0 || slots <= 0)
        {
            return -2;
        }
        for (int box = 0; box < boxes; box++)
        {
            for (int slot = 0; slot < slots; slot++)
            {
                std::unique_ptr<pksm::PKX> pk = g_sav->pkm((u8)box, (u8)slot);
                if (pk && pk->species() == pksm::Species::None)
                {
                    *out_box  = box;
                    *out_slot = slot;
                    return 0;
                }
            }
        }
        return -1;
    }
    catch (...)
    {
        return -2;
    }
}

extern "C" int pksmcore_box_species(int box, int slot)
{
    try
    {
        std::unique_ptr<pksm::PKX> pk;
        if (!g_sav || box < 0 || box >= g_sav->maxBoxes() || slot < 0 ||
            slot >= slotsPerBox())
        {
            return -1;
        }
        pk = g_sav->pkm((u8)box, (u8)slot);
        if (!pk)
        {
            return -1;
        }
        return (int)(uint16_t)pk->species();
    }
    catch (...)
    {
        return -1;
    }
}

extern "C" int pksmcore_read_box(int box, int slot, PksmPartyPkm* out)
{
    try
    {
        std::unique_ptr<pksm::PKX> pk;
        if (!g_sav || !out || box < 0 || box >= g_sav->maxBoxes() || slot < 0 ||
            slot >= slotsPerBox())
        {
            return -1;
        }
        pk = g_sav->pkm((u8)box, (u8)slot);
        if (!pk || pk->species() == pksm::Species::None)
        {
            if (out)
            {
                memset(out, 0, sizeof(*out));
                out->empty = 1;
            }
            return -1;
        }
        fillPkm(pk.get(), out);
        return 0;
    }
    catch (...)
    {
        return -1;
    }
}

extern "C" int pksmcore_gate_build(const PksmBuild* b, uint32_t seed)
{
    try
    {
        int reason = CLONE_OK;
        std::unique_ptr<pksm::PKX> pk = buildPkx(b, seed, &reason);
        /* O PKX e descartado: o gate nao escreve nada no save. */
        return reason;
    }
    catch (...)
    {
        return CLONE_ERRO_PERSONAL;
    }
}

extern "C" int pksmcore_clone_build(const PksmBuild* b, uint32_t seed,
                                    int met_year, int met_month, int met_day,
                                    int dest, int slot, int box, int box_slot)
{
    try
    {
        std::unique_ptr<pksm::PKX> pk;
        pksm::Generation gen;
        int reason = CLONE_OK;
        if (!b || !g_sav)
        {
            return CLONE_ERRO_ARGS;
        }
        if (dest != 0 && dest != 1)
        {
            return CLONE_ERRO_ARGS;
        }
        if (met_year < 2000 || met_year > 2099 || met_month < 1 || met_month > 12 ||
            met_day < 1 || met_day > 31)
        {
            return CLONE_ERRO_ARGS;
        }
        /* Gate de novo por dentro: nunca escreve uma build vitrine. */
        pk = buildPkx(b, seed, &reason);
        if (!pk)
        {
            return reason;
        }
        gen = g_sav->generation();
        /* Data de encontro (metDate) com a data de hoje — o buildPkx
         * usou 01/01/2026 como placeholder. Gen 1/2 nao tem metDate
         * e em Gen 3 os setters sao no-ops (sempre 1900/1/1). */
        if (gen != pksm::Generation::ONE && gen != pksm::Generation::TWO &&
            gen != pksm::Generation::THREE)
        {
            pk->metDate(Date((u8)met_day, (u8)met_month, (u32)met_year));
        }

        if (dest == 0)
        {
            if (slot < 0 || slot >= 6)
            {
                return CLONE_ERRO_ARGS;
            }
            /* O setter do time nao atualiza a contagem em Gen 3-7:
             * ajustar. Em Gen 1/2 o setter ja faz isso sozinho
             * (Sav1/Sav2::pkm preenche e ajusta partyCount). */
            if (gen != pksm::Generation::ONE && gen != pksm::Generation::TWO &&
                slot + 1 > (int)g_sav->partyCount())
            {
                g_sav->partyCount((u8)(slot + 1));
            }
            g_sav->pkm(*pk, (u8)slot);
        }
        else
        {
            int slots = slotsPerBox();
            if (box < 0 || box >= g_sav->maxBoxes() || box_slot < 0 || box_slot >= slots)
            {
                return CLONE_ERRO_ARGS;
            }
            g_sav->pkm(*pk, (u8)box, (u8)box_slot, false);
        }
        /* Registra na Pokedex do save (visto + capturado). O V2
         * original nao fazia isso; o PKSM original faz em
         * sav_inject_pkx(). dex() ignora especies indisponiveis
         * e ovos. */
        g_sav->dex(*pk);
        return finishAndVerify() ? CLONE_OK : CLONE_ERRO_FINALIZAR;
    }
    catch (...)
    {
        return CLONE_ERRO_FINALIZAR;
    }
}
