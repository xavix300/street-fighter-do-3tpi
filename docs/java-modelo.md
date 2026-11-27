# Modelo de combate

O pacote `modelo` reúne tipos de domínio e regras que não desenham a interface.
É útil lê-lo quando queres perceber o que significa um código de ação, como se
representa uma caixa ou como os CSV são convertidos em frames de combate.

## Ação, animação e tempo

### Ações e fases

- **[`AcaoCombate`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/AcaoCombate.java:10)**:
  enum central das ações do lutador: idle, andar, saltar, defender, atacar,
  receber impactos e celebrar. Cada valor associa um código e uma ação a
  propriedades visuais/de combate. Métodos de consulta classificam ataque,
  agachamento e direção; conversores escolhem a variante agachada/aérea ou a
  ação visual de base. A seleção dá prioridade ao baixo; frente/trás pode
  escolher golpes direcionais. Códigos desconhecidos lançam erro explícito.
- **[`FaseAtaque`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/FaseAtaque.java:4)**:
  as fases `NEUTRA`, `PREPARACAO`, `ATIVA` e `RECUPERACAO`.
- **[`DefinicaoAnimacao`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/DefinicaoAnimacao.java:7)**:
  associa uma ação a uma sequência ordenada de frames lógicos. A lista é
  copiada e não pode estar vazia. A fase de ataque é inferida pelos frames com
  HIT: antes do primeiro é preparação, do primeiro ao último é ativo, depois é
  recuperação.
- **[`FrameCombate`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/FrameCombate.java:7)**:
  uma pose lógica, a sua duração em passos de combate e as caixas que estão
  presentes durante essa duração.
- **[`PlanoVisualAtaque`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/PlanoVisualAtaque.java:4)**:
  quantas poses visuais mostrar na preparação, fase ativa e recuperação.
  Distribui imagens; não muda duração lógica nem hitboxes.

Uma animação visual pode conter mais imagens do que frames lógicos. A vista
usa esse progresso visual para desenhar o sprite; o relógio de combate usa as
durações dos frames lógicos.

## Caixas, defesa e contactos

- **[`Caixa`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/Caixa.java:8)**:
  retângulo relativo ao sprite. Rejeita dimensões não positivas, consegue
  testar interseção, espelhar-se na horizontal e converter-se para coordenadas
  do mundo. Caixas que apenas se tocam na borda não contam como colisão.
- **[`CaixaFrame`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/CaixaFrame.java:5)**:
  associa à caixa o seu tipo, identificador e dados de impacto. É ofensiva
  apenas quando o tipo é HIT.
- **[`TipoCaixa`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/TipoCaixa.java:5)**:
  `PUSH` separa corpos, `HURT` pode ser atingida, `HIT` atinge.
- **[`RegraDefesa`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/RegraDefesa.java:4)**:
  função de regra que decide se a ação/postura atual pode defender o golpe.
  Guarda indisponível, estar no ar ou não estar num estado defensivo impede o
  bloqueio; golpes baixos e overheads têm requisitos diferentes.
- **[`TipoGolpe`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/TipoGolpe.java:4)**:
  categoria de defesa do golpe (`HIGH`, `MID`, `LOW`, `OVERHEAD`).
- **[`TipoAcerto`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/TipoAcerto.java:4)**:
  classifica o contacto como normal, Counter Hit, Punish Counter ou Whiff
  Punish. Os últimos recebem multiplicador de dano 1,2 e frames adicionais de
  stun, definidos pela própria categoria.
- **[`TipoCounter`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/TipoCounter.java:4)**:
  enum simples de categorias normal/counter/punish-counter.
- **[`ResultadoImpacto`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/ResultadoImpacto.java:4)**:
  resultado imutável que o componente devolve ao gestor: bloqueio, quebra de
  guarda, stun, dano efetivo e tipo de acerto.

## Personagens, lados e movimento

- **[`Personagem`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/Personagem.java:4)**:
  identifica Lutador 01, Lutador 02 e Sintra, o nome mostrado e a pasta de
  sprites; não define as regras de luta.
- **[`LadoLutador`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/LadoLutador.java:5)**:
  identifica P1/P2, a orientação horizontal e os nomes das variáveis de HUD;
  sabe indicar o lado adversário.
- **[`Arena`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/Arena.java:5)**:
  enum das arenas, nome de interface e caminho do respetivo recurso visual.
- **[`MovimentoRyu`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/MovimentoRyu.java:4)**:
  constantes/conversões de movimento a 60 FPS. Converte avanço 4,7 e recuo 3,2
  unidades para 235 e 160 píxeis/s usando 5/6 píxel por unidade. Também define
  os parâmetros adaptados de prejump, duração/distância/altura do salto e
  recuperação aérea.
- **[`SaltoLutador`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/SaltoLutador.java:4)**:
  estado do salto: tempo, altura, direção, deslocamento e uso de ataque aéreo.
  O salto só começa no chão; a direção é fixada ao saltar. A trajetória vertical
  usa uma parábola: sobe, atinge a altura máxima a meio e desce. Um salto
  permite um único ataque aéreo; prejump pode ser interrompido antes da saída.
- **[`NormaisDirecionaisRyu`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/NormaisDirecionaisRyu.java:6)**:
  cria as cinco animações direcionais a partir de caixas visuais existentes,
  mas usa os seus próprios tempos e danos. O Axe Kick contém duas janelas de
  impacto separadas.

## Dados de golpes e CPU

- **[`DefinicaoGolpe`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/DefinicaoGolpe.java:4)**:
  pacote de parâmetros de um golpe: startup, ativos, recuperação, hitstop,
  empurrões, categoria, knockdown, lançamento e cancelamentos. Valida que a
  ação é um ataque e que durações/valores permitidos não são negativos.
- **[`TemposRyu`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/TemposRyu.java:10)**:
  tabela Java de startup, frames ativos, recuperação, vantagens de hit/block e
  extras de falha. Startup inclui o primeiro frame ativo: por exemplo, startup
  4 significa três frames anteriores sem HIT. `aplicar()` ajusta a duração das
  poses às fases definidas sem alterar a ordem das imagens.
- **[`Dificuldade`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/Dificuldade.java:11)**:
  nove níveis de CPU, os seus intervalos de decisão/reação e probabilidades de
  defesa, além da fábrica para escolher o comportamento concreto. A progressão
  começa no nível definido como inicial e sobe até ao limite.
- **[`ProgressoCombate`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/ProgressoCombate.java:5)**:
  conserva a dificuldade entre partidas do modo contra CPU e avança-a após
  vitórias.
- **[`RelogioCombate`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/RelogioCombate.java:4)**:
  relógio fixo de 1/60 s. Acumula tempo decorrido e chama a simulação uma vez
  por passo completo; dá também a fração entre passos para interpolar desenho.
  Rejeita tempo inválido e limita quanto tempo uma atualização atrasada pode
  acrescentar.

## Dados e repositórios

### Frames de combate

**[`RepositorioFrames`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/RepositorioFrames.java:18)**
faz duas coisas relacionadas:

1. `carregar(Path)` lê um CSV UTF-8 com 12 colunas por linha, acumula várias
   caixas no mesmo frame e ordena frames. Linhas vazias e `#` são ignoradas.
   Colunas e valores inválidos tornam-se `DadosCombateException`. A leitura
   externa não garante, por si só, que não há lacunas nos números dos frames.
2. `poses(personagem)` e `combate(personagem)` carregam os dados empacotados
   como recursos da aplicação. Este caminho exige todas as ações e uma
   sequência de frames sem lacunas. Para personagens que não sejam Sintra, o
   código adapta a origem da geometria ofensiva sem substituir as caixas não
   ofensivas/visuais próprias.

O CSV `dados/frames.csv` pode servir para leitura/edição/testes, enquanto o
carregamento por personagem usa os recursos em
`src/main/resources/assets/textures/fighters/`. Verifica qual caminho está a
ser usado antes de editar um ficheiro e esperar que a alteração apareça no
jogo.

### Tabela de golpes

**[`RepositorioGolpes`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/RepositorioGolpes.java:11)**
lê 13 campos separados por `;` e devolve um mapa imutável de `DefinicaoGolpe`.
Dados inválidos ou ações repetidas provocam `DadosCombateException`. Um
detalhe importante: `Boolean.parseBoolean()` converte textos diferentes de
`true` em `false`, em vez de acusar erro de formato.

### Recordes e erros de dados

- **[`Pontuacao`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/Pontuacao.java:7)**:
  entrada imutável de nome, pontos e data, com validação do nome e valores.
- **[`RepositorioRecordes`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/RepositorioRecordes.java:15)**:
  lê/escreve UTF-8, ordena pontos de forma decrescente e conserva os dez
  melhores. Ficheiro inexistente significa lista vazia. A gravação escreve um
  ficheiro temporário antes de substituir o destino.
- **[`DadosCombateException`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/DadosCombateException.java:5)**:
  exceção checked para erros ao ler dados de combate.
- **[`RecordesException`](../src/main/java/pt/aepombal/tpi/ruinas/modelo/RecordesException.java:5)**:
  exceção checked para erros ao ler/gravar recordes.

## Onde procurar primeiro

| Dúvida | Começa aqui |
| --- | --- |
| “Que ação é esta e que variante escolhe?” | `AcaoCombate` |
| “Em que frame o golpe pode acertar?” | `TemposRyu` + `DefinicaoAnimacao` |
| “Porque é que as caixas não se tocaram?” | `Caixa.interceta()` + CSV de combate |
| “Porque é que este ataque foi bloqueado?” | `RegraDefesa` + tipo da ação/golpe |
| “Quem muda a dificuldade da CPU?” | `ProgressoCombate` + `Dificuldade` |
| “Onde é que o score foi escrito?” | `RepositorioRecordes` |

Para as colunas completas dos CSV e o papel dos recursos, lê
[Dados, recursos e ferramentas](dados-e-ferramentas.md).
