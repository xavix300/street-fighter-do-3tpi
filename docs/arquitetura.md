# Visão geral e ciclo do jogo

## Que aplicação é esta?

Street Frame Fighter é um jogo de luta 2D feito em Java com FXGL/JavaFX. O FXGL
fornece o ciclo da aplicação, cenas, entidades e integração gráfica; o código
do projeto implementa menus, comandos, estado dos lutadores, regras de combate,
IA simples, leitura de dados e apresentação de resultados.

O objetivo mecânico declarado é aproximar-se dos normais e movimento do Ryu de
Street Fighter 6 sem especiais nem supers. Não é uma reprodução integral do
SF6: caixa de guarda, imagens, deslocamentos, certas reações e algumas regras
são adaptações do protótipo. O
[`PERFIL_RYU.md`](../PERFIL_RYU.md) separa o que foi implementado do que ainda
difere.

## Mapa de pastas

```text
pom.xml                         versões, dependências e ponto de entrada
run.bat                         atalho para compilar e arrancar no Windows
src/main/java/.../ruinas/       aplicação, cenas, menus, controlos e HUD
src/main/java/.../componentes/  estado/animação dos lutadores e IA
src/main/java/.../logica/       relógio da ronda, colisões, efeitos e som
src/main/java/.../modelo/       tipos e regras/dados independentes da interface
src/main/resources/assets/      imagens, som e tabelas empacotadas como recursos
dados/                          CSVs editáveis e ficheiro de recordes
src/test/java/                  verificações e integrações executáveis
tools/                          scripts de preparação e validação de sprites
assets/                         fontes e material de produção
output/                         lotes gerados, revisões e documentação por lote
```

O pacote Java principal é `pt.aepombal.tpi.ruinas`. A organização é por
responsabilidade, não por uma arquitetura MVC estrita: cenas e vistas vivem
lado a lado com controladores de input no pacote principal; estado individual
está em componentes; o gestor coordena a partida; tipos de domínio ficam em
`modelo`.

## Da execução ao primeiro combate

1. Maven compila o projeto e chama
   `pt.aepombal.tpi.ruinas.StreetFrameApp`.
2. `StreetFrameApp` configura o FXGL, regista valores partilhados e listeners
   de teclado/comando, e cria o menu inicial.
3. O jogador navega pelas cenas/painéis para escolher modo, arena, personagens,
   comandos e opções. As escolhas temporárias são guardadas na configuração
   corrente da partida.
4. Ao iniciar, a fábrica cria entidades FXGL para a arena e os lutadores. Cada
   entidade de lutador junta um componente de estado/lógica com uma vista
   gráfica.
5. O gestor de combate cria a ronda e usa os recursos/imagens e dados de combate.
6. Ao terminar a ronda, o jogo apresenta vitória/empate; no modo de um jogador
   pode atualizar progressão e recordes.

Os nomes e métodos específicos de arranque/menu estão em
[Aplicação, menus e controlos](java-aplicacao.md).

## Uma frame do combate

Há dois ritmos que não se devem confundir:

- **Desenho**: o JavaFX/FXGL mostra a janela à frequência que o computador
  consegue produzir.
- **Simulação**: as regras de luta avançam em passos fixos de 1/60 segundo.

O relógio comum impede que startup, frames ativos e recuperação dependam
diretamente do FPS do monitor. Em cada passo, o gestor atualiza os lutadores,
consulta as caixas do frame atual e recolhe os contactos dos dois lados antes
de resolver impactos. Só depois avança as poses lógicas. Assim, janelas ativas
não são saltadas e ataques simultâneos podem trocar acertos.

O papel detalhado do gestor e do componente está em
[Lutadores e regras da partida](java-componentes-e-logica.md).

## Separação entre aparência e regras

O desenho de um lutador é uma vista JavaFX que seleciona/corta recursos de
imagem. A lógica mantém a ação e o frame de combate; o CSV associa esses frames
a hitboxes, hurtboxes e pushboxes. A arte pode ter uma sequência visual mais
longa/curta sem significar que os tempos de ataque mudaram.

Consequências práticas:

- trocar um PNG muda a aparência, não o dano;
- ajustar caixas em `dados/frames.csv` pode alterar contactos sem recompilar;
- os tempos de referência do Ryu também estão definidos em `TemposRyu.java`;
- um atlas visual em falta não deve ser interpretado como uma regra de combate.

Os formatos e locais de dados estão explicados em
[Dados, recursos e ferramentas](dados-e-ferramentas.md).

## Dependências e arranque

O projeto define Java release 21, FXGL 21.1 e JNA 5.17.0 no `pom.xml`. FXGL
inclui JavaFX como dependência. JNA permite falar com APIs de comandos do
Windows. O executável de arranque Maven é
`mvn clean compile exec:java`; `run.bat` chama esse comando a partir da pasta
do projeto.

Para os passos operacionais, consulta a secção Executar do
[`README.md`](../README.md). O `.bat` verifica que `mvn` está no `PATH`; o
ambiente também tem de usar um JDK compatível com a versão Java do projeto.
