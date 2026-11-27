# Lutadores, IA e regras da partida

Este capítulo descreve os dois pacotes que fazem a ação do jogo acontecer:
`componentes` mantém cada lutador e a sua animação lógica; `logica` coordena os
dois lutadores, verifica contactos e termina a ronda.

## Como ler o fluxo de um combate

1. `GestorCombate` cria o mundo e guarda referências aos dois componentes.
2. Entradas de teclado/comando chegam ao gestor, que as encaminha para o
   `ComponenteLutador` apropriado.
3. A cada passo de simulação, o gestor avança a IA (quando existe) e atualiza
   os componentes dos dois lutadores.
4. Antes de avançar a pose lógica, o gestor recolhe todos os contactos válidos.
   Só depois aplica danos e stun. Esta ordem permite que dois golpes simultâneos
   resultem num *trade*.
5. Os componentes fornecem ao gestor as caixas mundiais `HIT`, `HURT` e `PUSH`.
   O gestor compara-as, resolve defesa/dano, separa os lutadores e verifica se
   alguém foi derrotado.
6. O gestor informa o HUD, efeitos e som; quando termina a ronda atualiza
   progresso/recordes nos modos que os usam.

Assim, o componente individual é responsável pelo estado de um lutador; o
gestor é responsável pela interação entre lutadores e pelo estado da ronda.

## `componentes/ComponenteLutador.java`

É o núcleo do estado individual do jogador ou CPU. Guarda a vida, barra de
guarda, ação atual, posição, orientação, frame lógico, stun, hitstop, salto,
comandos mantidos, buffer de ataque e registos dos golpes que já acertaram.
O construtor liga esses dados ao lado (`P1`/`P2`), gestor e vista gráfica.

### Comandos e ações

- Métodos como `moverParaFrente()`, `moverParaTras()`, `moverHorizontal()`,
  `definirBaixo()` e `parar()` registam o estado das direções; o componente
  transforma esse estado em andar, agachar, guarda ou idle.
- `saltar()`, `atacar()`, `provocar()` e `celebrarVitoria()` pedem transições
  para ações específicas, sujeitas às regras do estado atual.
- `atacar()` escolhe a variante em pé/agachada ou aérea consoante direção,
  baixo e salto. Uma ordem aceite pode ficar guardada por alguns frames para
  buffer ou cancelamento; comandos inválidos e ataques aéreos já gastos são
  ignorados.
- `trocarPersonagem()` substitui as definições/animações visuais sem recriar a
  entidade e tenta manter o progresso relativo da ação em curso.

O mapa completo de ações é o enum
[`AcaoCombate`](java-modelo.md#acao-animacao-e-tempo).

### Relógio, animação e estados temporários

`atualizarPasso()` avança um passo de simulação. Trata orientação, stun,
recuperação, guarda, salto, buffers, movimento e recuo, respeitando hitstop.
`terminarPasso()` avança a pose lógica depois da janela de contacto daquele
passo. Esta divisão é importante: primeiro é testado o frame que está ativo,
depois o frame progride.

`mudarAcao()` inicia a nova animação, limpa contactos/cancelamentos que já não
se aplicam, atualiza a `VistaLutador` e avisa o gestor. Não se pode controlar o
lutador durante estados como hitstop, stun, prejump ou recuperação vulnerável.

### Colisão, defesa e impacto

- `caixasNoMundo()` converte as caixas relativas ao sprite para coordenadas da
  arena, incluindo escala e espelhamento pela orientação.
- `podeAcertar()` e `registarAcerto()` impedem que o mesmo ataque aplique dano
  repetido. O Axe Kick é especial: os seus grupos de hitbox são contactos
  separados.
- `bloqueia()` consulta `RegraDefesa`, usando ação, postura, direção e estado
  de guarda.
- A fase do ataque do defensor é classificada antes de mudar a sua ação; isso
  permite distinguir acerto normal, Counter Hit e Punish Counter.
- `receberImpacto()` aplica bloqueio, dano, stun, quebra de guarda ou K.O. e
  devolve ao gestor o resultado através de `ResultadoImpacto`.
- `framesRecuperacaoRestantes()` e `preverContacto()` fornecem à CPU e ao HUD
  informação sobre vulnerabilidade e contacto provável.

## Desenho do lutador

### `componentes/VistaLutador.java`

É a representação gráfica JavaFX, não o modelo das regras. Mostra o sprite,
espelha-o quando muda a direção e apresenta efeitos visuais. Recebe do
`ComponenteLutador` a ação e o progresso para escolher a imagem. As caixas de
combate são mantidas pelo componente/modelo e não são calculadas pela vista.

Os atlas visuais podem ter mais poses do que a animação lógica. A vista mantém
o sprite atual enquanto um atlas é preparado/carregado; a disponibilidade de
uma pose visual, portanto, não determina se uma caixa pode acertar.

### `componentes/AtlasLutador.java`

Carrega uma folha de sprites, recorta uma pose e traduz o progresso da pose
lógica para o índice visual. Mantém uma cache LRU limitada para evitar guardar
indefinidamente todos os atlas das personagens e ações. Uma imagem/atlas
indisponível é tratada no caminho de carregamento, não deve ser confundida com
uma animação ou hitbox diferente.

## Inteligência artificial

### `componentes/ComportamentoOponente.java`

Classe abstrata que fornece o comportamento comum à CPU. Observa o outro
lutador, acompanha ações repetidas e saltos, tenta reações defensivas/ofensivas
e, quando chega a uma decisão neutra, pede à subclasse que escolha a estratégia.
Usa o gestor e os dados/previsões do `ComponenteLutador`; não simula uma segunda
física independente.

`atacarAoAlcance()` filtra golpes cuja previsão de contacto é compatível com a
distância/estado atual. A dificuldade controla quando a CPU decide/reage.

### Estratégias concretas

- **`OponenteAgressivo`**: favorece pressão e ataques mais fortes; aproxima-se
  se não encontrar um golpe ao alcance.
- **`OponenteEquilibrado`**: intercala decisões de ataque e pequenas pausas;
  escolhe entre golpes de forças diferentes e aproxima-se se necessário.
- **`OponenteDefensivo`**: considera a própria guarda e distância, recua sob
  pressão e procura responder a determinadas posturas defensivas do jogador.

As subclasses implementam a decisão neutra; regras comuns de observação e
reação continuam na classe-base.

## Orquestração do combate

### `logica/GestorCombate.java`

É o coordenador de uma ronda. `criarMundo()` cria arena e lutadores, regista os
componentes e prepara camadas de interface/depuração. `atualizar()` usa o
relógio de combate, efeitos e dados visuais; `atualizarAte()` permite
interpolar posições entre passos fixos.

Dentro de cada passo:

1. atualiza efeitos/temporizadores e IA;
2. avança os componentes;
3. se a ronda ainda está ativa, recolhe os contactos dos dois lados;
4. resolve os contactos já recolhidos;
5. separa pushboxes e verifica derrota/empate;
6. termina o passo lógico dos componentes.

A deteção compara caixas de ataque do atacante com caixas vulneráveis do alvo.
O primeiro contacto aplicável é avaliado com as regras de defesa; o componente
aplica o impacto. O gestor acrescenta hitstop/recuo, combos, frame advantage,
efeito visual, som, HUD e pontuação. Métodos públicos encaminham comandos da
interface para os lutadores. A visualização de depuração desenha pushboxes,
hurtboxes e hitboxes.

Quando a vida de um lutador chega a zero, o gestor fecha a ronda uma única vez,
mostra o resultado e atualiza progressão/recordes quando aplicável. Empate é
tratado separadamente.

### `logica/ReacaoContacto.java`

Calcula a resposta curta ao contacto: hitstop e recuo do defensor. O recuo tem
direção para longe do atacante e intensidade diferente para bloqueio e acerto.
É uma regra comum aplicada pelo gestor, não uma decisão da vista.

### `logica/EfeitosCombate.java`

Camada `Canvas` JavaFX transparente aos cliques. Desenha faíscas de curta
duração no ponto de contacto, com aparência diferente para bloqueio, impacto e
quebra de guarda. A cada atualização, envelhece e remove efeitos expirados.

### `logica/SomCombate.java`

Escolhe o efeito sonoro de acordo com o resultado: bloqueio, quebra de guarda
ou impacto leve/médio/forte. A reprodução é feita através do FXGL e dos
recursos de áudio incluídos no jogo.

## Valores e locais para alterar regras

| O que queres mudar | Onde começar |
| --- | --- |
| Movimento, estado, buffer/cancelamento e salto do lutador | `ComponenteLutador.java` e tipos em `modelo/` |
| Política de guarda | `modelo/RegraDefesa.java` e chamada no componente |
| Combinações de hitboxes | `GestorCombate.java` e dados em `dados/frames.csv` |
| Dano e resultado do impacto | componente, `modelo/ResultadoImpacto.java` e `GestorCombate.java` |
| Reação visual/sonora | `ReacaoContacto`, `EfeitosCombate` e `SomCombate` |
| Estilo da CPU | subclasse de `ComportamentoOponente` |
| Aparência e atlas | `VistaLutador`, `AtlasLutador` e packs em `src/main/resources/` |

Antes de mudar uma regra, verifica se o mesmo valor é também representado em
`TemposRyu`, nos CSVs ou nos testes: alguns aspetos do protótipo têm dados
complementares em mais de um local.
