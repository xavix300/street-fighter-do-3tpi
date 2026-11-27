# Aplicação, menus e controlos

Este capítulo cobre as 20 classes que estão diretamente no pacote
`pt.aepombal.tpi.ruinas`. A maior parte cola serviços FXGL, ecrãs, comandos e
gestor de combate. A lógica de cada lutador está em
[Lutadores e regras da partida](java-componentes-e-logica.md).

## Arranque e caminho de uma partida

O `pom.xml` aponta para
[`StreetFrameApp`](../src/main/java/pt/aepombal/tpi/ruinas/StreetFrameApp.java:25)
como classe principal. O FXGL chama os métodos de ciclo de vida da aplicação:
configuração da janela/serviços, inicialização dos dados e listeners, criação
do mundo e montagem da interface. Quando se inicia uma partida, a aplicação
prepara `ProgressoCombate`, transfere a configuração escolhida para a criação
do mundo e passa a encaminhar inputs para `GestorCombate`.

```text
main / FXGL
  -> StreetFrameApp: configura janela, serviços, dados e listeners
  -> MenuPrincipal: abre um painel de opção
  -> PainelMenu: configura partida/personagens/arena
  -> iniciar
  -> FabricaEntidades + GestorCombate: arena e dois lutadores
  -> EntradasPartida / Serviço de comandos -> GestorCombate
  -> HUD e cenas mostram o estado da partida
```

### `StreetFrameApp`

Ponto de entrada e conector entre FXGL e o resto da aplicação. Configura
janela, cenas e serviço de comandos; prepara os dados e entidades; instancia o
gestor de combate; mantém o estado de teclado e o relógio de atualização.
Durante a partida traduz estado de teclas/comandos em movimento, salto, ataque,
provocação e pausa. Também instala HUD/ajuda e controla música. F3/H alterna
visualização de caixas de depuração.

### `CarregamentoTpi`

Ecrã de carregamento do projeto. Mostra ilustração e arena selecionada, e
atualiza o nome à medida que o FXGL associa a tarefa de carregamento. Não
implementa as regras do combate.

## Menu e navegação

### `MenuPrincipal`

Desenha o menu e as áreas interativas para jogar, personagens, arenas, opções
ou sair. Os alvos podem ser acionados com rato, teclado ou comando. A escolha
de jogar abre configuração e, ao confirmar, prepara a partida.

### `PainelMenu`

Constrói painéis reutilizáveis sobre o menu: configuração da partida, escolha
de personagens, seleção de arena, opções, confirmação e mensagens. O painel
de partida controla modo versus/CPU, nível da CPU, origem dos controlos e
valida que um comando selecionado está ligado antes de começar. Delega seleção
de personagem para `SeletorPersonagens`, navegação para `NavegacaoMenu` e
pré-visualizações de arena para `VistaArena`.

### `NavegacaoMenu`

Traduz botões de comando e teclas de navegação em foco, ativação ou retorno.
Constrói a lista de controlos visíveis e ativos no painel atual; esquerda/
direita ajusta sliders, Enter/confirmar ativa um botão. O próprio painel
fornece a ação para voltar/fechar.

### `MenuPausa`

Menu FXGL mostrado durante o combate. Permite continuar, mudar personagens
sem reiniciar a ronda, abrir opções, voltar ao menu principal ou sair. As
alterações de personagem durante a pausa são aplicadas às entidades ativas.

## Configuração da partida e controlos

### `ConfiguracaoPartida`

Estado temporário da escolha atual: arena, CPU/versus, dificuldade, personagem
de cada lado e fonte de input. A configuração vive em memória; não é a mesma
coisa que preferências guardadas. No modo de um jogador, P1 usa o primeiro
esquema de teclado e oponente é CPU; no versus os jogadores selecionam fontes
distintas.

### `EntradasPartida`

Regista teclas pressionadas e eventos breves de tecla nova para evitar que um
golpe seja disparado continuamente só por manter a tecla premida. Combina o
teclado ou máscara do comando escolhido para cada jogador e fornece a
interpretação de direções, salto e ataques à aplicação.

Esquemas documentados:

- P1: WASD, U/I/O para LP/MP/HP, J/K/L para LK/MK/HK e T para provocação.
- P2: setas, numpad 7/8/9 e 4/5/6, numpad 0 para provocação.

O que é “frente” e “trás” depende do adversário ao interpretar combate; A/D
continuam a ser esquerda/direita no teclado. Ver a secção Controlos no
[`README.md`](../README.md) para a tabela completa.

### `ServicoControlos`

Serviço FXGL que gere a leitura contínua de até dois comandos, identifica
botões novos e encaminha navegação para os menus/pausa. Também considera foco
da janela e mudanças de cena; evita continuar input mantido após transição e
trata música ao regressar ao menu. A tecla Escape está reservada à navegação/
pausa, não ao atalho nativo para sair do ecrã inteiro.

### `ComandoWindows`

Integração de comandos no Windows através de XInput. Aplica zona morta ao
analógico e evita atribuir o mesmo dispositivo a dois jogadores. Faz também
ponte para a implementação de deteção DualSense. Se o sistema/API não estiver
disponível, a utilização de teclado continua possível.

### `ComandoDualSense`

Lê comandos Sony compatíveis através de WinMM/JNA: procura dispositivos,
identifica modelos suportados e converte eixos, direcional e botões para a
mesma máscara de comandos usada pelo resto do jogo. A deteção é periódica e,
ao fechar, liberta/reserva corretamente os recursos nativos.

### `DefinicoesJogo`

Preferências que são distintas da configuração de uma partida: ecrã inteiro,
volume de música/efeitos, efeitos visuais, dados de combate e ajuda de
controlos. Carrega `dados/definicoes.properties`, verifica valores e usa
valores por omissão quando a leitura/configuração não é válida. Ao gravar,
escreve primeiro um temporário e substitui o ficheiro existente.

### `SeletorPersonagens`

Mostra cartões dos lutadores e permite escolher se se está a editar P1 ou
P2/CPU. Atualiza `ConfiguracaoPartida`; carrega uma pose idle e anima a
pré-visualização. O painel pode ser usado antes do combate ou na pausa para
trocar a personagem ativa.

## Fábrica, arena e HUD

### `FabricaEntidades`

Fábrica de entidades FXGL para cenário e lutadores. Cria o fundo conforme
`Arena`, acrescenta o painel especial do Átrio quando necessário e constrói
cada lutador com vista e `ComponenteLutador`. No modo contra CPU adiciona a
estratégia de IA escolhida pelo gestor.

### `VistaArena`

Carrega uma imagem de arena e recorta para preencher a área sem deformar a
imagem. É usada tanto no mundo de jogo como nas pré-visualizações da seleção.
Recurso ausente ou imagem inválida gera erro, em vez de um fundo de sucesso
falso.

### `TipoEntidade`

Enum dos tipos FXGL usados para identificar arena, jogador e oponente. Permite
pesquisar/identificar entidades sem depender do texto visível.

### `HudCombate`

Cria a interface em cima do combate: nomes, barras de vida e guarda, ações,
combos, vantagem em frames/dados opcionais e ajuda de controlos. A maior parte
dos números lê variáveis do FXGL publicadas pelo gestor. Preferências controlam
se certos painéis aparecem.

### `PainelAtrio`

Painel gráfico colocado sobre o monitor fotografado da arena Átrio. Consulta
vida e alertas de combate, mostra mensagens e deixa-as desaparecer gradualmente.
Só é adicionado pela fábrica nessa arena.

## Aparência partilhada

### `EstiloTpi`

Constantes comuns de paleta e elementos decorativos usados por menus,
carregamento e combate. Mudar a paleta central evita estilos ligeiramente
diferentes em cada cena.

### `BrilhoTitulo`

Desenha curvas luminosas sobre o logótipo do menu e anima a opacidade para criar
um pulso. `MenuPrincipal` chama a atualização a cada frame gráfico.

## Estado persistente versus estado temporário

| Tipo de valor | Classe | Fica guardado? |
| --- | --- | --- |
| Personagem, arena, modo, CPU e fontes dos jogadores | `ConfiguracaoPartida` | Não; escolhas em memória |
| Preferências de apresentação/áudio/ajuda | `DefinicoesJogo` | Sim, em propriedades |
| Vida, guarda, combo, stun e ação | `ComponenteLutador` | Não; estado da ronda |
| Progresso CPU / recorde | `ProgressoCombate`, `RepositorioRecordes` | Progresso entre rondas; recordes em CSV |

Para entender a atualização fixa e a resolução de impactos depois de o input
chegar ao gestor, segue para
[Lutadores e regras da partida](java-componentes-e-logica.md).
