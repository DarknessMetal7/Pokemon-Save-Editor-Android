# Pokémon Save Editor Android

**By DarknessMetal7**

Editor de saves de Pokémon **Gen 1 a 7** para Android, feito para os
saves dos emuladores no celular. Interface em português brasileiro,
tema escuro preto+roxo, sprites e dados **embutidos no APK** (sem
internet, sem download, sem permissão `INTERNET`).

> ⚠️ **Ainda não testado no Redmi 13C nem em saves reais do dono.**
> O APK é gerado pelo CI (GitHub Actions) com assinatura *debug*,
> para teste. Teste primeiro num **save descartável/cópia**, com o
> emulador fechado, e guarde o backup que o app cria.

## O que ele faz

- Escolher o arquivo de save pelo seletor do Android (**SAF** —
  Storage Access Framework). O app não assume pasta de emulador
  nenhuma e não pede permissão ampla de armazenamento: só o arquivo
  que você escolher pode ser lido/gravado.
- Reconhecer o jogo **pelo conteúdo** (motor PKSM-Core), mostrando
  jogo, geração, checksum inicial, dinheiro e o time (sprite, nível,
  shiny, nature, golpes, OT/TID).
- **Dinheiro**: definir valor dentro do limite do jogo ou o máximo.
- **Time**: nível 100 e alternar shiny (shiny é recusado na Gen 1,
  onde não existe).
- **Clonar builds semi-prontas** das 1.025 espécies (competitivo e
  história), com busca e filtro **“Só do jogo”** (padrão) ou
  **“Ver todos”**. O que não existe no jogo carregado fica **só de
  vitrine**: visível, marcado em vermelho, **nunca injetado**. O
  mesmo vale para as 289 formas (quase todas vitrine; só forma com
  build e índice confirmado pode clonar).
- **Tela de edição** da build antes de clonar: 4 golpes (só os que o
  Pokémon aprende de verdade naquela geração), habilidade possível,
  nature, item legal ou sem item, nível, shiny, IVs e EVs. Opções
  incompatíveis aparecem em vermelho como vitrine e não são
  selecionáveis. Gênero não é editável nesta versão (sem dados de
  proporção de gênero por espécie).
- Destino do clone: **primeiro espaço livre da caixa** ou um **slot
  ocupado do time** (substituição explícita).

## Segurança do save (o mais importante)

1. O save é aberto **somente leitura** primeiro. Formato
   desconhecido, Gen 8/9 ou Let's Go: **recusa sem escrever nada**.
2. Nada é gravado ao abrir ou ao editar campos. Só no botão final,
   depois da sua **confirmação explícita**.
3. Antes de gravar: **backup com timestamp** dos bytes originais no
   armazenamento privado do app, verificado por hash (SHA-256). Você
   pode **exportar o backup** via SAF para onde quiser.
4. A edição acontece numa **cópia em memória**. O motor reabre a
   cópia editada e verifica **checksum e destino** (dinheiro, nível,
   shiny ou espécie/golpes do clone) antes de tocar no arquivo.
5. Só então grava no arquivo original (se houver permissão de
   escrita), **relê e confere o hash**. Qualquer falha tenta
   **restaurar os bytes originais** e avisa o que aconteceu.
6. Se o arquivo não for gravável pelo SAF, o app oferece
   **“Salvar cópia editada”** (você escolhe onde) para substituir
   manualmente — ele nunca finge que gravou no original.
7. O app **nunca escreve fora do arquivo escolhido** e não inventa
   offsets/checksums: quem edita é o PKSM-Core.

Antes de gravar: **feche o emulador** (senão ele pode sobrescrever o
save ao fechar/salvar) e teste num save descartável.

## Gerações pretendidas (a confirmar em teste real)

O escopo é o do PKSM-Core para Gen 1–7, com os saves típicos de
emuladores Android — por exemplo (sem garantia, depende do emulador
e do formato que ele grava):

- **Gen 1/2** (GB/GBC): arquivos `.sav` de emuladores de Game Boy.
- **Gen 3** (GBA): `.sav` de emuladores de GBA (128 KB).
- **Gen 4/5** (DS): `.sav`/`.dsv` de emuladores de DS
  (ex.: DraStic, melonDS).
- **Gen 6/7** (3DS): arquivo `main` de emuladores de 3DS
  (ex.: Citra/Lime3DS), exportado/copiado para um local que o
  seletor de arquivos alcance.

Regras por geração herdadas do Editor V2 (shim do PKSM-Core):
Gen 1 sem shiny/nature/habilidade/item; Gen 2 nature via
experiência e shiny mudando os DVs; habilidade oculta recusada nas
Gens 3 e 4 (Gen 4 “a confirmar”); itens Gen 2/3 só com equivalente
confirmado.

## Instalação do APK debug

1. Baixe `Pokemon-Save-Editor-Android-debug.apk` do artefato do
   GitHub Actions (workflow **Build APK debug**).
2. No Android, permita instalar de fontes desconhecidas para o app
   que você usar para abrir o APK (configuração do sistema) e
   instale. É assinatura *debug*: serve para teste no seu aparelho,
   não é versão de loja.
3. Abra o app, toque em **“Escolher arquivo de save”** e selecione
   uma **cópia descartável** do save primeiro.

## Como testar com segurança

1. Faça uma cópia do save no gerenciador de arquivos (nome tipo
   `save-teste.sav`) e feche o emulador.
2. Abra a cópia no app: confira jogo/geração/time.
3. Faça uma edição simples (dinheiro), confirme, exporte o backup.
4. Reabra a cópia no app e confira o valor; depois teste no
   emulador apontando para a cópia (ou substituindo com o emulador
   fechado, guardando o original).
5. Só depois de validar, use no save de verdade — sempre com backup.

## Como o projeto é construído (CI)

- Kotlin + Jetpack Compose, módulo único, `minSdk 26`,
  `compile/targetSdk 35`, JVM 17.
  Pacote: `br.com.darknessmetal7.saveeditor`.
- Sem wrapper jar commitado: o CI usa **Gradle 8.9**
  (`gradle/actions/setup-gradle`), **AGP 8.7.3**, **Kotlin 2.0.21**
  (+ plugin Compose), **Compose BOM 2024.12.01**,
  `activity-compose 1.9.3`, **NDK 27.2.12479018** e
  **CMake 3.22.1** (instalados via `sdkmanager` no workflow).
- ABIs: `arm64-v8a`, `armeabi-v7a`, `x86_64`. C++20 com
  exceções/RTTI ligados.
- O **PKSM-Core não é commitado aqui**: o CI clona
  `FlagBrew/PKSM-Core` com `--recursive` para
  `app/src/main/cpp/core`, no commit fixado
  `05f1be33c86d98ab379b7f0ae3db455e7782e50f` (o mesmo pin do Editor
  V2 de 3DS), copia `core/personals/*` para
  `app/src/main/assets/personal/` e roda
  `gradle testDebugUnitTest assembleDebug`.
- O shim `pksmcore_wrap.cpp/.h` é o mesmo do Editor V2 (sem
  dependência de 3DS); a ponte Android é
  `app/src/main/cpp/jni_bridge.cpp`. O core lê as tabelas Personal
  de `personal/` relativo ao `filesDir` do app (extraídas dos
  assets na primeira abertura); ver
  `app/src/main/cpp/include/PKSMCORE_CONFIG.h`.
- Dados (`assets/dados.json`: 1.025 espécies, builds, 289 formas,
  learnsets Gen 1–7, itens) são gerados por
  `tools/converter_dados.py` a partir de `listas_full.c` /
  `database.c` do Editor V2. Sprites: `assets/sprites.zip`
  (1.025 PNGs embutidos).

Estrutura do código Kotlin: `model/` (modelos), `data/` (dados +
legalidade/vitrine), `nativo/` (ponte JNI + motor), `storage/`
(SAF, backup, transação segura), `ui/` (Compose).

## Licença e créditos

- **GPL-3.0** (arquivo `LICENSE`). O código-fonte completo deste app
  acompanha a distribuição.
- Motor de save: **PKSM-Core**, do projeto **PKSM** da **FlagBrew**
  (https://github.com/FlagBrew/PKSM-Core), também GPL-3.0, clonado
  no CI no commit fixado acima.
- Builds, listas de legalidade e sprites reaproveitados do
  **Pokémon Save Editor V2** (3DS) do mesmo autor.
- Pokémon é marca da Nintendo/Game Freak/Creatures Inc. Este é um
  projeto de fã, sem afiliação.
