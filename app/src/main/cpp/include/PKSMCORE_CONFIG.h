#pragma once

/* Configuracao do PKSM-Core para Android.
 *
 * O core procura este arquivo no include path (ver README do core,
 * "Usage in another project"). Diferente do 3DS (romfs:/...), aqui
 * as pastas sao RELATIVAS: na inicializacao, a ponte JNI faz
 * chdir(filesDir) e o app extrai assets/personal/* para
 * filesDir/personal/ antes de abrir qualquer save. Assim o core
 * encontra "personal/personal6" etc. sem caminho absoluto embutido.
 *
 * A pasta personal e OBRIGATORIA: sem as tabelas, readPersonal()
 * lanca std::runtime_error e clone/nivel 100 falham (o shim captura
 * e retorna erro; nada e escrito). O app confere a extracao e avisa
 * antes de abrir save se faltar arquivo.
 *
 * Strings do core (i18n) nao sao usadas: nomes vem dos dados
 * embutidos do app (assets/dados.json). A pasta strings/ pode ficar
 * vazia/inexistente.
 *
 * _PKSMCORE_GETLINE_FUNC: NAO definido de proposito. No 3DS ele era
 * "__getline" (simbolo interno da newlib); no Android (bionic) a
 * getline padrao existe em <stdio.h> com _GNU_SOURCE (definido no
 * CMakeLists), entao o padrao do core ("getline") e o correto aqui.
 * Definir "__getline" no Android quebraria o link. */
#define _PKSMCORE_LANG_FOLDER "strings/"
#define _PKSMCORE_PERSONAL_FOLDER "personal/"
