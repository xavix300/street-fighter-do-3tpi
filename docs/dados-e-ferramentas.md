# Dados, recursos e ferramentas

Este documento explica o que o jogo lê de ficheiros, onde estão os recursos
visuais/sonoros e para que servem os programas auxiliares de preparação.

## Ficheiros de dados do combate

Os CSV de dados de combate versionados estão em `dados/`. São ficheiros de
texto que também podem ser lidos por ferramentas e testes. O jogo inclui ainda
CSV específicos de cada personagem nos recursos: confirma qual o caminho de
carregamento antes de alterar um CSV e esperar que a mudança apareça durante o
jogo. As linhas de comentário começam por `#`; os campos são separados por
ponto e vírgula (`;`).

### `dados/frames.csv`

É o catálogo de animações e de caixas de colisão. Cada linha descreve uma caixa
num frame lógico de uma animação. O cabeçalho documentado no próprio ficheiro é:

```text
animation;frame;duration;kind;id;x;y;width;height;damage;hitStun;blockStun
```

- `animation` identifica a ação (por exemplo, `IDLE` ou `HP`).
- `frame` é o número do frame da animação.
- `duration` diz quantos passos lógicos essa pose permanece ativa.
- `kind` identifica o papel da caixa: `PUSH` (separação física), `HURT`
  (zona vulnerável) ou `HIT` (zona ofensiva).
- `id` distingue caixas quando há várias do mesmo tipo no mesmo frame.
- `x`, `y`, `width` e `height` definem o retângulo no referencial do sprite.
- `damage`, `hitStun` e `blockStun` fornecem os dados de contacto quando a
  caixa é do tipo `HIT`.

Uma animação pode ter várias linhas para o mesmo frame: por exemplo, uma caixa
de `PUSH`, várias caixas `HURT` e uma ou mais caixas `HIT`. A classe que lê o
CSV valida e agrupa essas linhas; a explicação da leitura está em
[Camada de modelo](java-modelo.md#dados-e-repositorios).

Este CSV de raiz é lido quando alguém chama explicitamente
`RepositorioFrames.carregar(Path)`, como fazem testes e ferramentas. A partida
usa `RepositorioFrames.combate(personagem)`, que carrega os `combate.csv`
empacotados em `src/main/resources/assets/textures/fighters/`. A aplicação não
substitui automaticamente esses recursos pelo ficheiro `dados/frames.csv`;
alterar apenas o CSV de raiz não muda as caixas carregadas no jogo.

### `dados/golpes.csv`

É a tabela complementar dos golpes. Cada linha associa uma ação a valores de
startup, frames ativos, recuperação, hitstop e deslocamentos de contacto,
entre outros campos. O cabeçalho atual é:

```text
acao;startup;active;recovery;hitstop;pushHit;pushBlock;tipo;knockdown;launchY;cancelHit;cancelBlock;custoDrive
```

O significado e as regras efetivas de cada valor dependem também das classes
`AcaoCombate`, `DefinicaoGolpe` e `TemposRyu`. Em especial, os tempos de Ryu
definidos em Java são uma referência explícita: mudar apenas este CSV não
altera automaticamente todas as regras de frame do jogo. O parser do formato
está em `RepositorioGolpes`; verifica o fluxo de carregamento em uso antes de
assumir que esta tabela é lida em cada partida. No caminho de execução
inspecionado, não há chamador Java que carregue `dados/golpes.csv`; os tempos
usados no combate estão em `TemposRyu`.

### `dados/recordes.csv`

Guarda as pontuações locais. Cada linha contém o nome, o valor e a data,
separados por `;`. É um ficheiro mutável: jogar pode acrescentar/substituir
entradas para manter a tabela de recordes. Não o confundir com dados de
animação, que são fontes do projeto e não resultados do jogador.

### `dados/definicoes.properties`

Ficheiro de preferências da aplicação, lido/escrito por `DefinicoesJogo`.
Guarda opções como ecrã inteiro, volumes, efeitos e ajuda de controlos. Não
guarda personagem, modo ou arena da última partida: essas escolhas vivem na
configuração temporária da sessão.

## Recursos do jogo

Os recursos carregados pelo FXGL são empacotados a partir de
`src/main/resources/assets/`. As imagens de arena, sprites, som e música têm
papéis diferentes:

- `textures/arena/`: fundos das arenas.
- `textures/fighters/`: packs de imagens dos lutadores, metadados visuais,
  tabelas de combate por personagem (`combate.csv`) e transições de ataques.
- `sounds/` contém os efeitos de combate, movimento e ronda.
  As amostras e respetivos autores constam dos
  [créditos de áudio](../src/main/resources/assets/sounds/CREDITOS.md).
- `music/`: música ambiente.

O diretório de raiz `assets/` contém material de origem e documentação de
produção; não é a mesma coisa que `src/main/resources/assets/`, que é o
conjunto de recursos disponível à aplicação em execução. `output/` guarda
lotes de trabalho, imagens de revisão, scripts auxiliares e resultados de
geração; não se deve assumir que tudo o que aí está é carregado pelo jogo.

## Ferramentas de preparação de sprites

Os scripts em `tools/` são ferramentas de desenvolvimento, não são necessários
para iniciar uma partida. Alteram ou validam ficheiros de imagem/dados apenas
quando executados explicitamente.

| Script | Entradas → saída | Dependências principais |
| --- | --- | --- |
| `tools/preparar_sprites_lutador_01.py` | Fotografias/modelo de pose → recortes por ação num pack HD; aceita modo e destino alternativos. | MediaPipe, modelo Pose Landmarker local, OpenCV, NumPy, Pillow |
| `tools/normalizar_poses.py` | Poses HD e manifestos → PNGs normalizados e manifests nos packs de destino. | NumPy, Pillow e `preparar_ataques_30.py` |
| `tools/preparar_ataques_30.py` | Pasta de poses originais + destino, opcionalmente ações → sequências de 30 poses HD/SD com fases distribuídas. | NumPy, Pillow, `opencv-python-headless` |
| `tools/preparar_dados_combate.py` | Sprites HD nos packs → `combate.csv` por lutador; usa caminhos definidos no próprio script. | NumPy, Pillow |
| `tools/estender_hitboxes_hd.py` | Atlas e tabelas de combate → caixas ajustadas ao membro atacante. A opção `--especiais` refaz os anti-airs e golpes direcionais. | NumPy, Pillow, OpenCV |
| `tools/preparar_transicoes_ataque.py` | Pasta destino, opcionalmente pack de origem e workers → imagens intermediárias para ligações entre ataques. | OpenCV, NumPy, Pillow |
| `tools/normalizar_aparencia.py` | Pasta origem com packs `fighter_01_hd` e `fighter_02_hd` + nova pasta destino → packs com acabamento de `sprite_spec.json`. | Pillow, NumPy |
| `tools/compilar_animacoes_visuais.py` | Fontes de poses, packs selecionados e destino → atlas visuais que mantêm poses entre capturas. | Pillow, NumPy, OpenCV |
| `tools/validate_sprites.py` | Packs do jogo ou origem/referência → CSV de resultados, resumo JSON e folha de contacto HTML; pode reprocessar. | NumPy, Pillow, `normalizar_aparencia.py`; pipeline de pose se reprocessar fotos |

Alguns destes fluxos precisam de dependências Python adicionais (por exemplo,
Pillow, NumPy, OpenCV e, para o recorte do Lutador 01, MediaPipe). As instruções
e as limitações de cada lote também estão nos READMEs dentro de `output/` e em
`README.md`.

O script antigo `comando-xinput.ps1` não é necessário para jogar: a leitura dos
comandos suportados é feita pela aplicação Java.

## Verificações automatizadas

Os testes Java estão em `src/test/java/`. São classes executáveis com métodos
`main`, não testes JUnit descobertos automaticamente pelo Surefire. Por isso:

- `mvn test-compile` compila testes, mas não significa que os tenha executado;
- muitos testes podem ser iniciados individualmente pelo IntelliJ;
- testes de integração FXGL abrem uma aplicação gráfica e devem ser executados
  num processo próprio, como indicado em `PERFIL_RYU.md`;
- alguns testes históricos são conhecidos por depender de imagens/layouts de
  animação que já mudaram.

### Testes do pacote principal

- **Controlos/configuração/menus:** [`ComandoDualSenseTeste`](../src/test/java/pt/aepombal/tpi/ruinas/ComandoDualSenseTeste.java),
  [`ComandoWindowsTeste`](../src/test/java/pt/aepombal/tpi/ruinas/ComandoWindowsTeste.java),
  [`DefinicoesJogoTeste`](../src/test/java/pt/aepombal/tpi/ruinas/DefinicoesJogoTeste.java),
  [`DoisComandosTeste`](../src/test/java/pt/aepombal/tpi/ruinas/DoisComandosTeste.java),
  [`EntradasPartidaTeste`](../src/test/java/pt/aepombal/tpi/ruinas/EntradasPartidaTeste.java),
  [`PainelMenuTeste`](../src/test/java/pt/aepombal/tpi/ruinas/PainelMenuTeste.java) e
  [`SeletorPersonagensTeste`](../src/test/java/pt/aepombal/tpi/ruinas/SeletorPersonagensTeste.java).
- **Combate e integrações FXGL:** [`PunicoesLutadorTeste`](../src/test/java/pt/aepombal/tpi/ruinas/PunicoesLutadorTeste.java)
  verifica punições; [`PersonagensCombateTeste`](../src/test/java/pt/aepombal/tpi/ruinas/PersonagensCombateTeste.java),
  [`RyuIntegracaoTeste`](../src/test/java/pt/aepombal/tpi/ruinas/RyuIntegracaoTeste.java),
  [`SintraIntegracaoTeste`](../src/test/java/pt/aepombal/tpi/ruinas/SintraIntegracaoTeste.java) e
  [`VersusIntegracaoTeste`](../src/test/java/pt/aepombal/tpi/ruinas/VersusIntegracaoTeste.java)
  abrem a aplicação FXGL para verificar caminhos de integração.

### Testes de `modelo/` e `logica/`

- **Dados, ações e combate:** [`DirecionaisRyuTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/DirecionaisRyuTeste.java),
  [`RegraDefesaTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/RegraDefesaTeste.java),
  [`TemposRyuTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/TemposRyuTeste.java),
  [`TipoAcertoTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/TipoAcertoTeste.java) e
  [`SaltoTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/SaltoTeste.java).
- **Sprites/animação:** [`AnimacoesTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/AnimacoesTeste.java),
  [`Ataques40Teste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/Ataques40Teste.java),
  [`IdleSpritesTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/IdleSpritesTeste.java),
  [`LotePrimeiroSpritesTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/LotePrimeiroSpritesTeste.java),
  [`LoteSegundoSpritesTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/LoteSegundoSpritesTeste.java),
  [`MovimentoSpritesTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/MovimentoSpritesTeste.java),
  [`NovoLutadorSpritesTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/NovoLutadorSpritesTeste.java),
  [`PackSegundoLutadorTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/PackSegundoLutadorTeste.java) e
  [`PlanoVisualAtaqueTeste`](../src/test/java/pt/aepombal/tpi/ruinas/modelo/PlanoVisualAtaqueTeste.java).
- **Reação de contacto:** [`ReacaoContactoTeste`](../src/test/java/pt/aepombal/tpi/ruinas/logica/ReacaoContactoTeste.java).

O comando documentado para compilar estes programas é
`mvn.cmd -B -ntp test-compile`; depois é preciso executar explicitamente o
`main` pretendido, por exemplo pelo IntelliJ. A documentação regista duas
falhas pré-existentes: `AnimacoesTeste` espera um PNG JUMP em falta e
`Ataques40Teste` espera 40 poses de MP, enquanto o MP usa um layout visual de
20 poses. Consulta a secção de testes de [`PERFIL_RYU.md`](../PERFIL_RYU.md)
para comandos/classpath e detalhes das verificações.
