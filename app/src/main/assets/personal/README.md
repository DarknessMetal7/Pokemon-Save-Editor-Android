# Tabelas Personal do PKSM-Core

Esta pasta fica **vazia no repositório** de propósito. No CI
(`.github/workflows/build.yml`), depois de clonar o PKSM-Core no
commit fixado, os arquivos `core/personals/*` são copiados para cá
antes do build, e assim entram no APK como assets.

Na primeira abertura, o app extrai esses arquivos para
`filesDir/personal/` (pasta privada do app) e o motor nativo
(PKSM-Core) lê as tabelas de lá. Sem essas tabelas o core não
consegue clonar nem ajustar nível — por isso o app avisa e recusa
abrir saves se elas estiverem faltando, em vez de tentar editar
sem o motor completo.
