# Guia de leitura do código

Este guia foi escrito para explicar como o jogo funciona e onde encontrar cada
parte da implementação. Começa pela visão geral e depois segue o caminho desde
o arranque até ao contacto entre dois lutadores.

## Ordem recomendada

1. [Visão geral e ciclo do jogo](arquitetura.md) — como as peças se ligam e o
   que acontece numa partida.
2. [Aplicação, menus e controlos](java-aplicacao.md) — arranque FXGL, ecrãs,
   configuração, entrada de teclado/comandos e HUD.
3. [Lutadores e combate](java-componentes-e-logica.md) — estado do lutador, IA,
   colisões, defesa, dano, reações e fim de ronda.
4. [Modelo Java](java-modelo.md) — significado dos tipos, tempos, ações, caixas,
   leitura dos CSVs e recordes.
5. [Dados, recursos, ferramentas e testes](dados-e-ferramentas.md) — formato
   dos ficheiros editáveis, imagens/sons, scripts de produção e limites dos
   testes.

## O que está coberto

O foco é as 61 classes de produção em `src/main/java/`, os CSVs em `dados/`,
o `pom.xml`, o lançador Windows `run.bat`, os testes Java e os oito programas
Python em `tools/`. Os milhares de PNGs são recursos/conteúdo, não código:
explicamos a sua organização e o seu papel, não fazemos uma legenda imagem a
imagem. `output/` contém lotes e resultados de trabalho; não é necessário
percorrê-lo para compreender o ciclo normal do programa.

Os documentos explicam responsabilidades e interações, não substituem a
leitura do código ao alterar regras. Quando uma regra é fonte de verdade em
mais de um sítio — por exemplo, tempos em Java e caixas em CSV — o guia chama
essa duplicação à atenção. Também identifica ficheiros de dados que parecem
ativos mas não são carregados pelo caminho de execução atual.

## Vocabulário mínimo

- **Ação**: estado lógico do lutador, como idle, andar, ataque ou stun.
- **Frame lógico**: unidade discreta que determina quando uma pose/caixa/ataque
  começa e termina. O combate é simulado a 60 passos por segundo.
- **Pose visual**: imagem desenhada para representar a ação. Pode haver mais
  imagens do que frames lógicos; imagem e colisão não são a mesma coisa.
- **Hitbox (`HIT`)**: retângulo ofensivo do ataque.
- **Hurtbox (`HURT`)**: retângulo que pode receber o ataque.
- **Pushbox (`PUSH`)**: retângulo usado para manter os dois lutadores separados.
- **Componente**: objeto FXGL que mantém estado/lógica de uma entidade do jogo.
- **Cena**: ecrã FXGL, como menu, seleção de personagens ou combate.

## Ligação ao README principal

Para instalação e execução rápida, controlos, conteúdo do protótipo e tabelas de
frames, consulta também o [`README.md`](../README.md). Para o perfil de
fidelidade ao Ryu e limitações conhecidas, lê
[`PERFIL_RYU.md`](../PERFIL_RYU.md).
