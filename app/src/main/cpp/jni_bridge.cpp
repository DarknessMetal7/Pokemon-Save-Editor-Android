/* Ponte JNI entre o Kotlin (nativo/NativeBridge.kt) e o shim
 * pksmcore_wrap (mesmo shim do Editor V2 3DS, sem dependencias 3DS).
 *
 * Modelo de memoria (seguranca do save):
 *  - O buffer do save vive AQUI, numa copia std::vector<uint8_t>
 *    feita dos bytes que o Kotlin leu via SAF. O arquivo original
 *    nunca e tocado pelo nativo.
 *  - nativeOpen copia os bytes e abre a sessao do shim sobre a
 *    copia; edicoes mexem so na copia; nativeExport devolve uma
 *    copia nova dos bytes modificados para o Kotlin verificar e,
 *    so depois de backup+verificacao, gravar.
 *  - O vector nunca e realocado com a sessao aberta (o shim guarda
 *    ponteiro para ele): fechar antes de trocar de buffer.
 *  - Toda funcao JNI captura excecoes C++: nada atravessa a
 *    fronteira para a JVM.
 *  - O Kotlin serializa todas as chamadas (synchronized): a sessao
 *    do shim e global, como no 3DS.
 */
#include <jni.h>

#include <cstdio>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

#include <dirent.h>
#include <unistd.h>

#include "pksmcore_wrap.h"

namespace
{

std::vector<uint8_t> g_bytes;
bool g_open = false;

void closeSession()
{
    if (g_open)
    {
        pksmcore_close();
        g_open = false;
    }
    g_bytes.clear();
    g_bytes.shrink_to_fit();
}

/* UTF-8 valido ou '?' no lugar: NewStringUTF nao aceita bytes
 * invalidos (ex.: nome de OT em codificacao antiga do save). */
std::string sanitizeUtf8(const char* s)
{
    std::string out;
    const unsigned char* p = reinterpret_cast<const unsigned char*>(s);
    while (*p)
    {
        unsigned char c = *p;
        if (c < 0x80)
        {
            out += (c < 0x20 || c == '|') ? '?' : static_cast<char>(c);
            p++;
        }
        else
        {
            int extra = (c >= 0xF0) ? 3 : (c >= 0xE0) ? 2 : (c >= 0xC0) ? 1 : -1;
            bool ok = extra > 0;
            for (int i = 1; ok && i <= extra; i++)
            {
                ok = (p[i] & 0xC0) == 0x80;
            }
            if (ok)
            {
                out.append(reinterpret_cast<const char*>(p), extra + 1);
                p += extra + 1;
            }
            else
            {
                out += '?';
                p++;
            }
        }
    }
    return out;
}

jstring toJString(JNIEnv* env, const std::string& s)
{
    return env->NewStringUTF(s.c_str());
}

/* Codifica um PksmPartyPkm como texto simples para o Kotlin:
 * especie|nivel|shiny|nature|tid|sid|m1,m2,m3,m4|ot
 * (o OT vai por ultimo e '|' nele vira '?', entao o parse e seguro). */
jstring encodePkm(JNIEnv* env, const PksmPartyPkm& p)
{
    char head[128];
    std::snprintf(head, sizeof(head), "%u|%u|%u|%u|%u|%u|%u,%u,%u,%u|",
                  p.species, p.level, p.shiny, p.nature, p.tid, p.sid,
                  p.moves[0], p.moves[1], p.moves[2], p.moves[3]);
    return toJString(env, std::string(head) + sanitizeUtf8(p.ot_name));
}

/* Build vinda do Kotlin: IntArray de 25 posicoes
 * [especie, forma, nivel, nature, habilidade, slotHab, item,
 *  golpe0..3, iv0..5, ev0..5, shiny, genero].
 * Valida faixas antes de qualquer cast: fora da faixa = erro. */
bool decodeBuild(JNIEnv* env, jintArray arr, PksmBuild* out)
{
    if (!arr || env->GetArrayLength(arr) != 25)
    {
        return false;
    }
    jint v[25];
    env->GetIntArrayRegion(arr, 0, 25, v);
    auto inRange = [](jint x, jint lo, jint hi) { return x >= lo && x <= hi; };
    if (!inRange(v[0], 1, 1025) || !inRange(v[1], 0, 255) ||
        !inRange(v[2], 1, 100) || !inRange(v[3], 0, 24) ||
        !inRange(v[4], 0, 65535) || !inRange(v[5], 0, 2) ||
        !inRange(v[6], 0, 65535) || !inRange(v[23], 0, 1) ||
        !inRange(v[24], 0, 2))
    {
        return false;
    }
    for (int i = 0; i < 4; i++)
    {
        if (!inRange(v[7 + i], 0, 65535))
        {
            return false;
        }
    }
    for (int i = 0; i < 6; i++)
    {
        if (!inRange(v[11 + i], 0, 31) || !inRange(v[17 + i], 0, 255))
        {
            return false;
        }
    }
    std::memset(out, 0, sizeof(*out));
    out->species = static_cast<uint16_t>(v[0]);
    out->form = static_cast<uint8_t>(v[1]);
    out->level = static_cast<uint8_t>(v[2]);
    out->nature = static_cast<uint8_t>(v[3]);
    out->ability = static_cast<uint16_t>(v[4]);
    out->ability_slot = static_cast<uint8_t>(v[5]);
    out->item = static_cast<uint16_t>(v[6]);
    for (int i = 0; i < 4; i++)
    {
        out->moves[i] = static_cast<uint16_t>(v[7 + i]);
    }
    for (int i = 0; i < 6; i++)
    {
        out->ivs[i] = static_cast<uint8_t>(v[11 + i]);
        out->evs[i] = static_cast<uint8_t>(v[17 + i]);
    }
    out->shiny = static_cast<uint8_t>(v[23]);
    out->gender = static_cast<uint8_t>(v[24]);
    return true;
}

bool personalPresent()
{
    DIR* d = opendir("personal");
    if (!d)
    {
        return false;
    }
    int count = 0;
    while (dirent* e = readdir(d))
    {
        if (std::strncmp(e->d_name, "personal", 8) == 0)
        {
            count++;
        }
    }
    closedir(d);
    return count >= 12;
}

} // namespace

extern "C"
{

/* Inicializa: chdir(filesDir) para o core achar personal/ e
 * strings/ relativos. Retorna 0 ok; 1 chdir falhou; 2 tabelas
 * Personal ausentes/incompletas em filesDir/personal. */
JNIEXPORT jint JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeInit(
    JNIEnv* env, jobject, jstring filesDir)
{
    try
    {
        closeSession();
        const char* dir = env->GetStringUTFChars(filesDir, nullptr);
        if (!dir)
        {
            return 1;
        }
        int rc = chdir(dir);
        env->ReleaseStringUTFChars(filesDir, dir);
        if (rc != 0)
        {
            return 1;
        }
        return personalPresent() ? 0 : 2;
    }
    catch (...)
    {
        return 1;
    }
}

/* Abre uma COPIA dos bytes. 0 ok; -1 save nao reconhecido pelo core
 * (formato desconhecido/Gen 8/9/LGPE: recusar sem escrever);
 * -2 erro. */
JNIEXPORT jint JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeOpen(
    JNIEnv* env, jobject, jbyteArray bytes)
{
    try
    {
        closeSession();
        if (!bytes)
        {
            return -2;
        }
        jsize len = env->GetArrayLength(bytes);
        if (len <= 0)
        {
            return -1;
        }
        g_bytes.resize(static_cast<size_t>(len));
        env->GetByteArrayRegion(bytes, 0, len,
                                reinterpret_cast<jbyte*>(g_bytes.data()));
        int rc = pksmcore_open(g_bytes.data(), static_cast<uint32_t>(len));
        if (rc != 0)
        {
            g_bytes.clear();
            g_bytes.shrink_to_fit();
            return -1;
        }
        g_open = true;
        return 0;
    }
    catch (...)
    {
        closeSession();
        return -2;
    }
}

JNIEXPORT void JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeClose(
    JNIEnv*, jobject)
{
    try
    {
        closeSession();
    }
    catch (...)
    {
    }
}

JNIEXPORT jint JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeGeneration(
    JNIEnv*, jobject)
{
    try
    {
        return g_open ? pksmcore_generation() : 0;
    }
    catch (...)
    {
        return 0;
    }
}

JNIEXPORT jstring JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeGameName(
    JNIEnv* env, jobject)
{
    try
    {
        char buf[96] = {0};
        if (!g_open || pksmcore_game_name(buf, sizeof(buf)) != 0)
        {
            return toJString(env, "");
        }
        return toJString(env, sanitizeUtf8(buf));
    }
    catch (...)
    {
        return toJString(env, "");
    }
}

/* 1 checksums validos na abertura; 0 invalidos; -1 sem sessao. */
JNIEXPORT jint JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeChecksumsOk(
    JNIEnv*, jobject)
{
    try
    {
        return g_open ? pksmcore_open_checksums_ok() : -1;
    }
    catch (...)
    {
        return -1;
    }
}

JNIEXPORT jlong JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeMoney(
    JNIEnv*, jobject)
{
    try
    {
        return g_open ? static_cast<jlong>(pksmcore_money()) : 0;
    }
    catch (...)
    {
        return 0;
    }
}

JNIEXPORT jlong JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeMoneyMax(
    JNIEnv*, jobject)
{
    try
    {
        return g_open ? static_cast<jlong>(pksmcore_money_max()) : 0;
    }
    catch (...)
    {
        return 0;
    }
}

JNIEXPORT jboolean JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeSetMoney(
    JNIEnv*, jobject, jlong value)
{
    try
    {
        if (!g_open || value < 0 || value > 9999999)
        {
            return JNI_FALSE;
        }
        return pksmcore_set_money(static_cast<uint32_t>(value)) == 0
                   ? JNI_TRUE
                   : JNI_FALSE;
    }
    catch (...)
    {
        return JNI_FALSE;
    }
}

JNIEXPORT jint JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativePartyCount(
    JNIEnv*, jobject)
{
    try
    {
        return g_open ? pksmcore_party_count() : 0;
    }
    catch (...)
    {
        return 0;
    }
}

/* null se slot vazio/invalido. */
JNIEXPORT jstring JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeReadParty(
    JNIEnv* env, jobject, jint slot)
{
    try
    {
        PksmPartyPkm p;
        if (!g_open || slot < 0 || slot > 5 ||
            pksmcore_read_party(slot, &p) != 0)
        {
            return nullptr;
        }
        return encodePkm(env, p);
    }
    catch (...)
    {
        return nullptr;
    }
}

/* 0 ok; -1 slot vazio; -2 erro. */
JNIEXPORT jint JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeSetLevel100(
    JNIEnv*, jobject, jint slot)
{
    try
    {
        if (!g_open || slot < 0 || slot > 5)
        {
            return -2;
        }
        return pksmcore_set_level100(slot);
    }
    catch (...)
    {
        return -2;
    }
}

/* 1 ficou shiny; 2 ficou normal; -1 slot vazio; -2 erro (inclui
 * Gen 1, onde shiny nao existe: o shim recusa sem tocar). */
JNIEXPORT jint JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeToggleShiny(
    JNIEnv*, jobject, jint slot)
{
    try
    {
        if (!g_open || slot < 0 || slot > 5)
        {
            return -2;
        }
        return pksmcore_toggle_shiny(slot);
    }
    catch (...)
    {
        return -2;
    }
}

/* [caixa, slot] do primeiro espaco livre; null se caixa cheia/erro. */
JNIEXPORT jintArray JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeFindFreeBox(
    JNIEnv* env, jobject)
{
    try
    {
        int box = -1, slot = -1;
        if (!g_open || pksmcore_find_free_box(&box, &slot) != 0)
        {
            return nullptr;
        }
        jintArray out = env->NewIntArray(2);
        jint v[2] = {box, slot};
        env->SetIntArrayRegion(out, 0, 2, v);
        return out;
    }
    catch (...)
    {
        return nullptr;
    }
}

JNIEXPORT jstring JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeReadBox(
    JNIEnv* env, jobject, jint box, jint slot)
{
    try
    {
        PksmPartyPkm p;
        if (!g_open || box < 0 || slot < 0 ||
            pksmcore_read_box(box, slot, &p) != 0)
        {
            return nullptr;
        }
        return encodePkm(env, p);
    }
    catch (...)
    {
        return nullptr;
    }
}

/* Gate de vitrine (dry-run, nao escreve nada): 0 = pode clonar;
 * outro valor = motivo (ver CLONE_* em pksmcore_wrap.h). */
JNIEXPORT jint JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeGateBuild(
    JNIEnv* env, jobject, jintArray build, jint seed)
{
    try
    {
        PksmBuild b;
        if (!g_open || !decodeBuild(env, build, &b))
        {
            return CLONE_ERRO_ARGS;
        }
        return pksmcore_gate_build(&b, static_cast<uint32_t>(seed));
    }
    catch (...)
    {
        return CLONE_ERRO_FINALIZAR;
    }
}

/* Clona para destino: dest 0 = time (slot), 1 = caixa (box/boxSlot).
 * O shim refaz o gate por dentro e termina com finishEditing +
 * checksumsValid. Retorna 0 ok ou motivo CLONE_*. */
JNIEXPORT jint JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeCloneBuild(
    JNIEnv* env, jobject, jintArray build, jint seed, jint metYear,
    jint metMonth, jint metDay, jint dest, jint slot, jint box,
    jint boxSlot)
{
    try
    {
        PksmBuild b;
        if (!g_open || !decodeBuild(env, build, &b))
        {
            return CLONE_ERRO_ARGS;
        }
        return pksmcore_clone_build(&b, static_cast<uint32_t>(seed),
                                    metYear, metMonth, metDay, dest,
                                    slot, box, boxSlot);
    }
    catch (...)
    {
        return CLONE_ERRO_FINALIZAR;
    }
}

/* Copia dos bytes atuais do buffer (modificados ou nao). */
JNIEXPORT jbyteArray JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeExport(
    JNIEnv* env, jobject)
{
    try
    {
        if (!g_open)
        {
            return nullptr;
        }
        jbyteArray out =
            env->NewByteArray(static_cast<jsize>(g_bytes.size()));
        if (!out)
        {
            return nullptr;
        }
        env->SetByteArrayRegion(
            out, 0, static_cast<jsize>(g_bytes.size()),
            reinterpret_cast<const jbyte*>(g_bytes.data()));
        return out;
    }
    catch (...)
    {
        return nullptr;
    }
}

JNIEXPORT jstring JNICALL
Java_br_com_darknessmetal7_saveeditor_nativo_NativeBridge_nativeReasonText(
    JNIEnv* env, jobject, jint reason)
{
    try
    {
        return toJString(env, sanitizeUtf8(pksmcore_reason_text(reason)));
    }
    catch (...)
    {
        return toJString(env, "erro desconhecido");
    }
}

} // extern "C"
