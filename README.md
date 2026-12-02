# Street Frame Fighter

Jogo de luta 2D em Java/FXGL, desenvolvido como proposta de Percurso C para a UFCD 0816.
O alvo mecânico do lutador é **Ryu de Street Fighter 6**, com golpes direcionais
e anti-air nos Lutadores 01 e 02,
mantendo a personagem e as fotografias próprias. O objetivo é reproduzir o feeling
de movimento e combate, não apenas a inspiração visual. A implementação ainda não
é uma reprodução integral: ver [perfil, fontes e diferenças conhecidas](PERFIL_RYU.md).

## Executar

1. Abrir a pasta que contém o `pom.xml` no IntelliJ IDEA.
2. Definir o Project SDK e Language level para **JDK 21**.
3. Esperar pela sincronização Maven.
4. Executar `StreetFrameApp.main()` ou correr:

   ```text
   mvn compile exec:java
   ```

   No Windows, também pode fazer duplo clique em `run.bat` na pasta do projeto.

Não criar `module-info.java`: o projeto usa o classpath do FXGL 21.1.
O jogo arranca em **ecrã inteiro**. Pode mudar para janela em Opções → Vídeo;
`Esc` abre a pausa sem sair do ecrã inteiro.
Em **Opções → Vídeo**, a janela 1440p usa 2560 × 1440 píxeis quando o ecrã
tem espaço para essa área. Em ecrã inteiro, o jogo acompanha a resolução do
monitor. A imagem mantém a proporção da arena.

O seletor e o combate usam os PNG de `assets/textures/fighters/poses-diretas`
nos recursos do jogo. Cada ação dos três lutadores tem 60 amostras RGBA,
com uma tela de 512 × 448 por pose. O `atlas.csv` repõe a posição de cada
recorte na tela. O jogo escolhe o fotograma visual pelo relógio de combate.

Para recompilar os atlas a partir das poses HD e visualizar o resultado
antes de o instalar nos recursos do jogo:

```powershell
python -B tools/compilar_animacoes_hd.py target/atlas-hd
```

O compilador usa as poses disponíveis de cada lutador e cria poses de
ligação por interpolação de movimento. As janelas de impacto são alinhadas
com os dados partilhados do combate.

Para refazer também os sprites de origem do Sintra com os recortes completos
de `assets/sintra-poses`, executa
`python -B tools/preparar_sintra_hd.py target/sintra-hd`. A saída inclui
as poses HD e as spritesheets para os recursos do jogo.
Para gerar só os golpes com folhas próprias de corpo inteiro, acrescenta
`--so-golpes-dedicados` no Sintra ou `--lutador-01` para o Lutador 01.
Ao instalar um lote parcial, atualiza apenas as linhas correspondentes no
`atlas.csv` do lutador.

## Validar e reprocessar sprites HD

A partir da raiz do projeto, com as bibliotecas do pipeline já disponíveis:

```powershell
python -B tools/validate_sprites.py --reprocessar --modelo-pose "C:/caminho/pose_landmarker.task"
```

O comando reprocessa as fontes disponíveis, aplica o acabamento de
`tools/sprite_spec.json` e valida o resultado. Trabalha numa pasta nova
em `target/sprites-validacao/`, sem publicar o lote no jogo. O CSV
`resultado.csv` tem PASS ou FAIL e os motivos por frame. `contact-sheet.html`
mostra os dois lutadores com guias do pivô, baseline e altura de idle. Um
lote com falhas gera os relatórios e termina com código 1.
Ao reprocessar as fontes, o validador assinala também as mudanças de máscara
que exigem rever as caixas herdadas do combate.

Para reprocessar a partir de recortes HD anteriores ao acabamento, usa
`--reprocessar --origem PASTA_HD` em vez de `--modelo-pose`. Para verificar
os sprites que o jogo carrega, executa `python -B tools/validate_sprites.py`.
A opção `--referencia PASTA_HD` nesta verificação compara cor e máscara
com os recortes anteriores ao acabamento. Os packs devem conter o
`combate.csv` para verificar a correspondência entre poses e imagens.

A escala, o pivô e a orientação são verificados contra um `geometria.json`
em cada pack HD. O ficheiro associa cada frame a um recorte RGBA registado
no espaço da origem. O mesmo registo é usado em todas as poses da captura,
incluindo as aéreas. O validador projeta a máscara no canvas final com o
fator fixo da personagem e compara-a com o PNG. O campo `corte` deve ser
confirmado ao inspecionar a origem. Um frame sem estes dados recebe
`GEOMETRIA_SEM_ORIGEM`.

```json
{
  "schema_version": 1,
  "registos": {
    "captura_idle": {
      "canvas_origem": [464, 848],
      "pivo_origem": [232, 803]
    }
  },
  "frames": {
    "idle/idle_001.png": {
      "registo": "captura_idle",
      "recorte": "_origem/idle_001.png",
      "orientacao": "right",
      "corte": false
    }
  }
}
```

## Personagens

No menu **Personagens**, escolhe primeiro **P1** ou **P2/CPU** e confirma o
lutador com clique, Enter ou A/Cruz. A escolha aplica-se ao próximo combate.
Durante uma partida, **Esc / Start / Options → Personagens** permite trocar
imediatamente sem reiniciar a vida, a posição ou o estado da ronda.

O **Lutador 02** usa 10 folhas independentes do lote 01 para idle, guarda,
caminhadas, agachar, bloqueios, saltos e LP. O lote 02 acrescenta folhas próprias
para HP, LK, MK, crouch LP e crouch LK. Os restantes 23 movimentos importados
ainda usam previews de detalhe reduzido. MP usa a guarda própria como recurso;
stance usa o idle. As regras de combate mantêm-se e nunca usa imagens do Lutador 01.
Ver `output/fighter-02-lote-01/README.md`, `output/fighter-02-lote-02/README.md`
e `output/fighter-02-pack/README.md`
para as fontes, limitações e ordem de importação.
As escolhas são mantidas durante a execução do jogo, não guardadas em disco.

### Ligações entre ataques

As poses intermédias ocupam dois ticks de preparação já existentes. As
ligações são carregadas antes da ronda e usam a pose de saída, incluindo
cancelamentos leves ou a pose de salto na entrada de um ataque aéreo.
Para refazer as tiras após mudar a arte ou os tempos, gera um lote novo:

```powershell
python -B tools/preparar_transicoes_ataque.py target/transicoes
```

O jogo lê o lote em `assets/textures/fighters/transicoes` dentro dos recursos.

## Controlos

| Tecla | Ação |
| --- | --- |
| A / D | Mover sempre para a esquerda / direita |
| W | Salto vertical |
| A + W / D + W | Salto diagonal para a esquerda / direita |
| Recuar (A ou D) | Bloqueio alto |
| S + recuar (A ou D) | Bloqueio baixo |
| T | Provocação (taunt) |
| U / I / O | LP / MP / HP |
| J / K / L | LK / MK / HK |
| S + U / I / O | LP / MP / HP agachados |
| S + J / K / L | LK / MK / HK agachados |
| W, depois U / I / O | LP / MP / HP no ar |
| W, depois J / K / L | LK / MK / HK no ar |
| A + W / D + W, depois ataque | Soco ou pontapé durante o salto lateral |
| F3 ou H | Mostrar ou ocultar pushboxes, hurtboxes e hitboxes |
| Esc | Pausa / menu do FXGL |

A/D indicam esquerda/direita. No chão, os seis botões mantêm o golpe normal
quando se pressiona frente ou trás. Baixo escolhe a variante agachada. No ar,
os seis botões escolhem os normais aéreos.

### Comando Xbox (Windows)

Suporte nativo através do XInput do Windows e JNA, sem PowerShell nem programas de
remapeamento. Basta ligar o comando por USB, Bluetooth ou adaptador Xbox e iniciar
o combate. Também pode ser ligado ou desligado durante o jogo; o teclado continua disponível.

| Comando | Ação |
| --- | --- |
| Direcional / analógico esquerdo | Mover, saltar (cima), agachar (baixo) e defender (recuar) |
| X / Y / RB | LP / MP / HP (socos) |
| A / B / LB | LK / MK / HK (pontapés) |
| View / Back | Provocação |

O analógico tem uma zona morta para evitar movimentos involuntários. O jogo procura
nas quatro posições XInput e mantém cada comando selecionado até ser desligado.
São suportados até dois comandos, com atribuições independentes.
O script antigo `comando-xinput.ps1` já não é necessário para executar o jogo.
Outros sistemas não são suportados diretamente.

### Comando PS5 DualSense (Windows)

Ligar por USB ou emparelhar por Bluetooth nas definições do Windows. O jogo lê o
DualSense através do WinMM/JNA, sem precisar de DS4Windows. O comando tem de estar
visível ao Windows como dispositivo de jogo (ver `joy.cpl`); ferramentas que ocultam
o dispositivo físico podem impedir a deteção. A deteção usa os identificadores Sony
do DualSense/DualSense Edge ou o nome «DualSense» / «Wireless Controller».

| Comando PS5 | Ação |
| --- | --- |
| Direcional / analógico esquerdo | Mover, saltar, agachar e defender |
| Quadrado / Triângulo / R1 | LP / MP / HP (socos) |
| Cruz / Círculo / L1 | LK / MK / HK (pontapés) |
| Create | Provocação |

Pode ligar/desligar o comando durante o combate (deteção até cerca de um segundo).
O analógico tem zona morta. Na deteção inicial, os dispositivos XInput têm prioridade;
os restantes lugares podem usar DualSense. Um comando já atribuído não troca de lugar
só porque se liga outro. Desativar a emulação XInput no Steam Input/DS4Windows para
evitar que um DualSense apareça também como um segundo comando virtual.
Vibração, touchpad e gatilhos
adaptativos não estão implementados.

### Menus com comando

| Comando Xbox / PS5 | Ação |
| --- | --- |
| Direcional / analógico esquerdo | Navegar (manter a direção repete) |
| A / Cruz | Confirmar, ativar botões e opções |
| B / Círculo | Voltar / fechar painel |
| Start / Options | Abrir pausa no combate; retomar no menu de pausa |
| Esquerda / direita sobre o volume | Ajustar áudio |

Qualquer um dos dois comandos pode navegar no menu principal, definições,
confirmações e pausa. Teclado: setas, `Enter` / espaço e `Esc`.

### Dois jogadores — versus local

Em **Jogar**, mudar **MODO** para **2 JOGADORES** e selecionar as fontes de
**P1** e **P2** antes de iniciar. São permitidas todas as combinações de fontes
distintas: dois comandos (Xbox, PS5 ou um de cada), teclado + comando, ou dois
esquemas de teclado. O menu impede iniciar com um comando escolhido mas desligado.

| Fonte | Movimento | Socos LP / MP / HP | Pontapés LK / MK / HK | Provocação |
| --- | --- | --- | --- | --- |
| Teclado 1 | W A S D | U I O | J K L | T |
| Teclado 2 | Setas | Num 7 / 8 / 9 | Num 4 / 5 / 6 | Num 0 |

Ativar **Num Lock** para o teclado 2. Pode usar um teclado partilhado ou dois
teclados físicos: o Windows junta as teclas de ambos, pelo que cada jogador tem
de usar o respetivo esquema. Alguns teclados limitam quantas teclas simultâneas
conseguem detetar (ghosting); comandos evitam essa limitação.

No versus, ambos controlam um lutador completo, sem IA. O HUD identifica P1/P2 e
os controlos escolhidos. Os resultados locais não alteram a dificuldade nem os
recordes do modo contra CPU. Depois do K.O., confirmar inicia uma nova partida
com os mesmos controlos; a pausa permite regressar ao menu.
No modo **1 JOGADOR**, escolhe o nível inicial da CPU de **0 a 8** no menu
**Jogar**. O nível atual aparece no HUD e sobe um ponto por vitória, até 8.
Os níveis mais altos reagem mais depressa, punem falhas e antecipam saltos.
Os controlos são teclado 1 + comando 1.

### Golpes especiais e anti-air dos Lutadores 01 e 02

No chão, mantém a direção indicada e prime o botão de ataque. Frente aponta
para o adversário e trás aponta na direção contrária. Os comandos funcionam
nos dois lados da arena, no modo contra CPU e no versus local.

| Comando | Golpe | Primeiro ativo | Dano base |
| --- | --- | ---: | ---: |
| Frente + MP | Collarbone Breaker | 21 | 420 |
| Frente + HP | Solar Plexus (Pulso) | 20 | 620 |
| Frente + HK | Whirlwind Kick | 18 | 580 |
| Trás + HP | Short Uppercut | 17 | 560 |
| Trás + HK | Axe Kick | 17 | 300 + 340 |
| Trás + MP | Anti-air em pé | 17 | 420 |
| Baixo + trás + MP | Anti-air agachado | 13 | 380 |

## Sistema de frames e caixas

Cada lutador começa com **10 000 de vida**. Os normais do jogo HD têm estes
danos base, com variações de acordo com o alcance e os tempos de cada lutador.

| Ataque | Em pé | Agachado |
| --- | ---: | ---: |
| LP | 180 | 180 |
| MP | 360–420 | 340–400 |
| HP | 480–510 | 480–520 |
| LK | 180 | 130–160 |
| MK | 420 | 300–350 |
| HK | 540–560 | 480–560 |

São danos base por acerto; os counters aplicam os bónus descritos abaixo.
O protótipo ainda não aplica redução de dano por combo. A barra de guarda mantém a escala 0–100.

Nos saltos, LP/LK causam 180, MP 350–380, MK 330–350, HP 480–500 e HK 480 de dano base.
Cada salto permite um ataque aéreo;
o golpe conserva a trajetória e termina ao aterrar. Os ataques aéreos exigem
defesa em pé. A animação do salto acompanha a trajetória física na subida,
no topo e na queda, incluindo no regresso depois de um ataque no ar.

As caixas e os danos do jogo estão nos `combate-hd.csv` empacotados em
`src/main/resources/assets/textures/fighters/<personagem>/`. Os ataques
normais e as posturas baixas usam o mesmo fotograma no desenho e na colisão.
Cada linha do CSV descreve **uma caixa de um frame visual**.

```text
animation;frame;duration;kind;id;x;y;width;height;damage;hitStun;blockStun
HP;7;3;HIT;attack_1;52;22;45;24;35;16;11
```

- `PUSH`: impede que os dois lutadores se atravessem.
- `HURT`: zona vulnerável do corpo.
- `HIT`: zona que aplica dano, hit-stun e block-stun.

Os lutadores viram-se automaticamente para o adversário, mas os controlos nunca
trocam: `A` é sempre esquerda e `D` é sempre direita. A direção que estiver a afastar
o jogador do adversário conta como recuo e bloqueia golpes altos e médios.
Golpes baixos continuam a exigir `S`. Cada bloqueio consome entre 4 e 12 pontos
da barra `BLOCK`, de acordo com o dano do golpe. A barra recupera quando o
lutador deixa de defender. Se chegar a zero
ocorre `GUARD BREAK`. O bloqueio baixo exige `S` e a direção contrária ao adversário; `S` sozinho não defende.
Os seis ataques em pé são golpes médios, defendidos tanto em pé como em baixo.
Os seis ataques agachados normais usam S com o botão de ataque; os pontapés agachados
exigem bloqueio baixo. S sozinho agacha, mas não defende.

Depois de cada contacto, o centro do HUD apresenta o **frame advantage** do atacante.
Por exemplo, `P1 +5 ON HIT` significa que o jogador recupera cinco frames antes do
oponente; `CPU -11 ON BLOCK` significa que a CPU fica vulnerável durante onze frames.
O valor é calculado a partir do hit-stun/block-stun do CSV menos os frames
que faltam até o atacante poder agir. Num ataque aéreo, o cálculo
inclui o voo restante e a recuperação da aterragem.

O jogo HD carrega as caixas, os danos e as durações de `combate-hd.csv` no
pack de cada lutador. O modo F3 permite conferir as caixas sobre as poses.

### Frames dos ataques no jogo HD

Os normais usam estes tempos a 60 passos por segundo. «Primeiro ativo» é
o primeiro frame em que o golpe pode acertar. A recuperação começa depois do
último frame ativo. As caixas acompanham as poses de cada lutador.

| Posição | Golpe | Primeiro ativo | Frames ativos | Recuperação base |
| --- | --- | ---: | --- | ---: |
| Em pé | LP | 9 | 9–11 | 9 |
| Em pé | LK | 10 | 10–12 | 10 |
| Em pé | MP | 11 | 11–14 | 11 |
| Em pé | MP do Lutador 02 | 15 | 15–20 | 14 |
| Em pé | MK | 12 | 12–15 | 13 |
| Em pé | HP | 17 | 17–21 | 24 |
| Em pé | HK | 18 | 18–23 | 22 |
| Agachado | LP | 9 | 9–11 | 9 |
| Agachado | LK | 10 | 10–12 | 9 |
| Agachado | MP | 11 | 11–14 | 11 |
| Agachado | MK | 12 | 12–15 | 13 |
| Agachado | MK do Sintra | 12 | 12–15 | 16 |
| Agachado | HP | 15 | 15–19 | 20 |
| Agachado | HK | 17 | 17–22 | 23 |
| Agachado | HK do Sintra | 17 | 17–22 | 25 |
| Aéreo | LP | 9 | 9–11 | 9* |
| Aéreo | LK | 10 | 10–12 | 9* |
| Aéreo | MP | 11 | 11–14 | 11* |
| Aéreo | MK | 12 | 12–15 | 13* |
| Aéreo | HP | 15 | 15–19 | 14* |
| Aéreo | HK | 17 | 17–22 | 16* |

\* Nos golpes aéreos, a aterragem pode cortar a sequência e tem 3 frames de
recuperação próprios. Os valores da tabela excluem o hitstop e a penalização
extra de recuperação no chão ao falhar ou ao bater na guarda.

### Tempos de referência dos dados clássicos — Ryu de Street Fighter 6

`modelo/TemposRyu.java` fixa os tempos segundo a [tabela oficial da Capcom](https://www.streetfighter.com/6/character/ryu/frame),
consultada em 04/11/2026. O combate avança em passos de **1/60 s**, independentemente
do FPS de desenho. Não se aplica o antigo multiplicador de 1,5 aos ataques.
Arranque indica o primeiro frame ativo: um golpe de 4f tem 3f de preparação.

| Normal | Arranque | Ativos | Recuperação |
| --- | ---: | ---: | ---: |
| LP / LK | 4 / 5 | 3 / 3 | 7 / 11 |
| MP / MK | 6 / 9 | 4 / 3 | 11 / 18 |
| HP / HK | 10 / 12 | 5 / 4 | 18 / 20 |
| Agachado LP / LK | 4 / 5 | 2 / 2 | 9 / 10 |
| Agachado MP / MK | 6 / 8 | 4 / 3 | 13 / 19 |
| Agachado HP / HK | 9 / 9 | 6 / 3 | 22 / 23 |
| Aéreo LP / LK | 4 / 6 | 10 / 10 | Até aterrar + 3f |
| Aéreo MP / MK | 8 / 7 | 5 / 6 | Até aterrar + 3f |
| Aéreo HP / HK | 9 / 10 | 6 / 8 | Até aterrar + 3f |

MP em pé e agachado recuperam mais 2f quando falham. As poses existentes são
redistribuídas pelas fases; ter 40 fotografias não significa que o golpe dure 40f.
As vantagens de hit/block dos normais de chão também ajustam o stun, sem o antigo
mínimo artificial de block-stun. A cadeia universal leve → médio → forte foi retirada;
mantém-se rapid cancel dos leves compatíveis.

O movimento distingue avanço (235 px/s) e recuo (160 px/s), conservando a proporção
4,7:3,2 da referência e uma conversão espacial explícita para esta arena.
O salto tem 4f de preparação, 39f no ar em neutro ou 38f na diagonal. Altura e
geometria são adaptações às fotografias, não medidas exatas do SF6.
Nos níveis mais altos, a CPU pode responder a saltos com um normal ao alcance.

O tratamento de contacto é implementado em Java no próprio projeto:
`GestorCombate` usa um relógio comum de 60 Hz para ambos os lutadores e captura os
contactos antes das reações, permitindo trades. Durante os frames ativos, cada
normal cobre o braço ou a perna que executa o golpe com caixas junto à silhueta.
As caixas do mesmo normal contam como um só acerto.
`ReacaoContacto`
aplica 3 frames de pausa aos leves, 4 aos médios e 7 aos fortes em acerto limpo.
Na guarda, cada pausa perde 1 frame. O recuo do defensor dura 9 frames.

Ver `PERFIL_RYU.md` para os direcionais, limites de fidelidade e testes executáveis.

### Animação visual do MP

O MP usa agora 20 poses da spritesheet fornecida pelo utilizador: 5 de preparação,
4 ativas e 11 de recuperação. A animação normal ocupa 20 frames a 60 passos/s,
sem alterar o dano, as hitboxes ou os frames extra ao falhar.
O hitstop continua a congelar ambos os lutadores no contacto.
Os PNGs e `animacao.properties` estão em
`src/main/resources/assets/textures/fighter/attacks/mp/`.
Cada golpe pode definir a sua própria quantidade de poses por fase, sem exigir
40 imagens. Os golpes ainda não convertidos mantêm as sequências anteriores.
O original, o script de recorte e a imagem de revisão estão em `output/mp-fluid/`.

### Counter Hit, Punish Counter e Whiff Punish

Não exigem botões especiais: dependem do estado do defensor no momento do contacto.
As mesmas regras aplicam-se ao jogador e à CPU.

| Situação do defensor | Resultado | Dano | Hit-stun |
| --- | --- | --- | --- |
| Livre ou já em hit-stun | Acerto normal | Base | Base |
| Preparação ou fase ativa de um ataque | COUNTER HIT | Base × 1,2 | Base + 2f |
| Recuperação de um ataque que acertou ou foi bloqueado | PUNISH COUNTER | Base × 1,2 | Base + 4f |
| Recuperação de um ataque que não tocou no adversário | WHIFF PUNISH / PUNISH COUNTER | Base × 1,2 | Base + 4f |

O whiff punish é um Punish Counter identificado como punição de um golpe falhado;
os dois bónus não acumulam. Antes de terminar a fase ativa, um golpe ainda pode
acertar e não é considerado whiff. Os frames extra de recuperação de MP/cr.MP
falhados e de aterragem após ataque também impedem defesa e podem ser punidos.
O HUD mostra o tipo de acerto até ao contacto seguinte e a vantagem usa o stun efetivo.
Bloqueios e guard break não recebem os bónus de counter.

São regras comuns inspiradas no SF6, não uma reprodução integral: ainda não há
reações específicas por golpe (crumple, launch ou knockdown de Punish Counter),
Drive, throws ou scaling de combos.

## Estrutura principal

Para uma explicação completa do fluxo de execução, das classes Java, dos dados,
dos recursos, das ferramentas e dos testes, consulta o
[Guia de leitura do código](docs/README.md).

```text
src/main/java/pt/aepombal/tpi/ruinas/
├── StreetFrameApp.java       configuração, UI e controlos
├── FabricaEntidades.java     criação da arena e lutadores
├── logica/GestorCombate.java regras de ronda, hitboxes e recordes
├── componentes/              lutador e três comportamentos de IA
└── modelo/                   frames, caixas, enum, record e repositórios
dados/frames.csv              dados de animação e combate por frame
dados/recordes.csv            criado pelo jogo com o top 10
```

## Estado do protótipo

Já há movimento e orientação dinâmica, salto vertical e diagonal, back-to-block, barra de guarda com guard break, frame advantage, bloqueio alto/baixo, seis ataques, vida, hit-stun, block-stun, pushboxes, CPU com três estilos polimórficos, persistência do top 10 e uma camada de depuração das caixas. O protótipo usa sprites fotográficos com recorte automático; as silhuetas vetoriais servem de alternativa se os ficheiros faltarem.

Os recortes e o alinhamento são provisórios, e as caixas ainda precisam de ser afinadas com F3. Alguns golpes têm apenas uma fotografia e não uma sequência de animação completa.
