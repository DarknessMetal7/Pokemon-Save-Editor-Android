package br.com.darknessmetal7.saveeditor.nativo

/**
 * Ponte JNI para o PKSM-Core (via shim pksmcore_wrap, o mesmo do
 * Editor V2 3DS). Ver app/src/main/cpp/jni_bridge.cpp.
 *
 * A sessao nativa e GLOBAL e unica (como no 3DS): todas as chamadas
 * devem ser serializadas. Quem garante isso e o NativeEngine, que
 * sincroniza neste objeto. Nunca chame daqui direto da UI.
 */
object NativeBridge {
    init {
        System.loadLibrary("pksmbridge")
    }

    /** 0 ok; 1 chdir falhou; 2 tabelas Personal ausentes. */
    external fun nativeInit(filesDir: String): Int

    /** 0 ok; -1 nao reconhecido (recusar sem escrever); -2 erro. */
    external fun nativeOpen(bytes: ByteArray): Int
    external fun nativeClose()
    external fun nativeGeneration(): Int
    external fun nativeGameName(): String
    external fun nativeChecksumsOk(): Int
    external fun nativeMoney(): Long
    external fun nativeMoneyMax(): Long
    external fun nativeSetMoney(value: Long): Boolean
    external fun nativePartyCount(): Int
    external fun nativeReadParty(slot: Int): String?
    external fun nativeSetLevel100(slot: Int): Int
    external fun nativeToggleShiny(slot: Int): Int
    external fun nativeFindFreeBox(): IntArray?
    external fun nativeReadBox(box: Int, slot: Int): String?
    external fun nativeGateBuild(build: IntArray, seed: Int): Int
    external fun nativeCloneBuild(
        build: IntArray,
        seed: Int,
        metYear: Int,
        metMonth: Int,
        metDay: Int,
        dest: Int,
        slot: Int,
        box: Int,
        boxSlot: Int,
    ): Int

    external fun nativeExport(): ByteArray?
    external fun nativeReasonText(reason: Int): String

}
