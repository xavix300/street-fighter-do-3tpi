package pt.aepombal.tpi.ruinas;

import com.almasb.fxgl.dsl.FXGL;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import pt.aepombal.tpi.ruinas.modelo.Arena;
import pt.aepombal.tpi.ruinas.modelo.Dificuldade;

import java.io.IOException;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/** Painéis do menu com a mesma paleta azul e navegação por teclado. */
final class PainelMenu extends StackPane {
    private final VBox corpo = new VBox(14);
    private final Runnable aoFechar;
    private static final String CSS_BOTAO = "-fx-shape: 'M 20 0 L 320 0 L 300 64 L 0 64 Z'; "
            + "-fx-scale-shape: true; -fx-background-radius: 0; -fx-border-width: 1.5; "
            + "-fx-background-insets: 0; -fx-border-insets: 0; "
            + "-fx-text-fill: white; -fx-font-family: 'Arial'; -fx-font-size: 16px; "
            + "-fx-font-weight: 900; -fx-padding: 13 25; -fx-graphic-text-gap: 13; "
            + "-fx-alignment: center-left; -fx-cursor: hand; ";

    private PainelMenu(String titulo, Runnable aoFechar) {
        this.aoFechar = aoFechar;
        setPrefSize(960, 560);
        setMinSize(960, 560);
        setMaxSize(960, 560);
        setStyle("-fx-background-color: rgba(3, 19, 35, 0.58); -fx-font-family: 'Segoe UI'; "
                + "-fx-accent: #FF8A24; -fx-focus-color: #FFB66D; -fx-faint-focus-color: transparent;");
        VBox cartao = new VBox(18);
        cartao.setPadding(new Insets(24, 48, 22, 48));
        cartao.setMaxSize(820, 480);
        cartao.setStyle("-fx-shape: 'M 28 0 L 820 0 L 792 480 L 0 480 Z'; "
                + "-fx-background-color: linear-gradient(to bottom right, rgba(8,33,58,0.96), rgba(4,18,33,0.94)); "
                + "-fx-border-color: linear-gradient(to bottom right, #0784FF, #BBDFFF, #FF8A24); "
                + "-fx-border-width: 2; -fx-effect: dropshadow(gaussian, #0084FF66, 22, 0.15, 0, 0);");
        Label marca = label("TPI FIGHTER  /  CAMPUS", 11, EstiloTpi.LARANJA);
        Label cabecalho = label(titulo, 28, "white");
        cabecalho.setStyle("-fx-text-fill: white; -fx-font-family: 'Arial'; -fx-font-size: 30px; "
                + "-fx-font-weight: 900; -fx-font-style: italic;");
        javafx.scene.shape.Polygon sublinhado = new javafx.scene.shape.Polygon(0, 0, 315, 0, 303, 4, 0, 4);
        sublinhado.setFill(new javafx.scene.paint.LinearGradient(0, 0, 1, 0, true, javafx.scene.paint.CycleMethod.NO_CYCLE,
                new javafx.scene.paint.Stop(0, javafx.scene.paint.Color.web(EstiloTpi.AZUL)),
                new javafx.scene.paint.Stop(1, javafx.scene.paint.Color.web(EstiloTpi.LARANJA))));
        corpo.setFillWidth(true);
        VBox.setVgrow(corpo, Priority.ALWAYS);
        Button voltar = botao("‹  VOLTAR", this::fechar);
        cartao.getChildren().addAll(marca, cabecalho, sublinhado, corpo, voltar);
        getChildren().addAll(cartao, EstiloTpi.cantos());
        addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, evento -> {
            if (evento.getCode() == KeyCode.ESCAPE) {
                fechar();
                evento.consume();
            } else if (NavegacaoMenu.tecla(this, evento.getCode())) {
                evento.consume();
            }
        });
        Platform.runLater(voltar::requestFocus);
    }

    static void mensagem(Pane destino, String titulo, String mensagem) {
        PainelMenu painel = new PainelMenu(titulo, () -> destino.requestFocus());
        painel.corpo.getChildren().add(label(mensagem, 17, "#D9F4FF"));
        destino.getChildren().add(painel);
    }

    static void personagens(Pane destino) {
        personagens(destino, () -> { });
    }

    static void personagens(Pane destino, Runnable aoAlterar) {
        PainelMenu painel = new PainelMenu("PERSONAGENS", () -> destino.requestFocus());
        VBox cartao = (VBox) painel.getChildren().getFirst();
        cartao.setSpacing(6);
        cartao.setPadding(new Insets(12, 36, 12, 36));
        cartao.setMaxSize(860, 520);
        SeletorPersonagens seletor = new SeletorPersonagens(ConfiguracaoPartida.ATUAL, aoAlterar);
        painel.corpo.getChildren().add(seletor);
        destino.getChildren().add(painel);
        Platform.runLater(seletor::focarPrimeiro);
    }

    static void arenas(Pane destino) {
        PainelMenu painel = new PainelMenu("ARENAS", () -> destino.requestFocus());
        var config = ConfiguracaoPartida.ATUAL;
        var selecao = new ToggleGroup();
        HBox lista = new HBox(12);
        lista.setAlignment(Pos.CENTER);
        Label escolhida = label("Arena selecionada · " + config.arena().nome(), 14, "#D9F4FF");
        for (Arena arena : Arena.values()) {
            ToggleButton opcao = new ToggleButton(arena.nome(), VistaArena.criar(arena, 204, 119));
            opcao.setContentDisplay(ContentDisplay.TOP);
            opcao.setGraphicTextGap(8);
            opcao.setToggleGroup(selecao);
            opcao.setSelected(arena == config.arena());
            opcao.selectedProperty().addListener((o, anterior, atual) -> pintarArena(opcao));
            opcao.focusedProperty().addListener((o, anterior, atual) -> pintarArena(opcao));
            opcao.setOnAction(e -> {
                opcao.setSelected(true);
                config.selecionarArena(arena);
                escolhida.setText("Arena selecionada · " + arena.nome());
            });
            pintarArena(opcao);
            lista.getChildren().add(opcao);
        }
        painel.corpo.getChildren().addAll(lista, escolhida);
        destino.getChildren().add(painel);
        ToggleButton atual = (ToggleButton) selecao.getSelectedToggle();
        Platform.runLater(atual::requestFocus);
    }

    private static void pintarArena(ToggleButton opcao) {
        String borda = opcao.isSelected() ? EstiloTpi.LARANJA : opcao.isFocused() ? "#BBDFFF" : "#356184";
        String fundo = opcao.isSelected() ? "#233C55" : "#091C2E";
        opcao.setStyle("-fx-padding: 9 10; -fx-cursor: hand; -fx-font-size: 15px; -fx-font-weight: bold; "
                + "-fx-text-fill: white; -fx-background-radius: 5; -fx-border-radius: 5; -fx-border-width: 2; "
                + "-fx-background-color: " + fundo + "; -fx-border-color: " + borda + ";");
    }

    static void confirmar(Pane destino, String titulo, String mensagem, Runnable acao) {
        PainelMenu painel = new PainelMenu(titulo, () -> destino.requestFocus());
        painel.corpo.getChildren().addAll(label(mensagem, 17, "#D9F4FF"),
                botao("CONFIRMAR", () -> { painel.fechar(); acao.run(); }));
        destino.getChildren().add(painel);
    }

    static void definicoes(Pane destino) {
        PainelMenu painel = new PainelMenu("DEFINIÇÕES", () -> destino.requestFocus());
        HBox separadores = new HBox(10);
        VBox conteudo = new VBox(12);
        Label estado = label("", 13, "#FFB66D");
        estado.setId("estado-definicoes");
        estado.visibleProperty().bind(estado.textProperty().isNotEmpty());
        estado.managedProperty().bind(estado.visibleProperty());
        Runnable guardar = () -> {
            try {
                DefinicoesJogo.ATUAIS.guardar();
                estado.setText("");
            } catch (IOException erro) {
                estado.setText("Não foi possível guardar as definições para a próxima vez.");
            }
        };
        Button[] tabs = new Button[3];
        String[] nomes = {"CONTROLOS", "VÍDEO", "ÁUDIO"};
        for (int i = 0; i < tabs.length; i++) {
            final int indice = i;
            tabs[i] = botao(nomes[i], () -> painel.selecionar(indice, tabs, conteudo, guardar));
            tabs[i].setPrefWidth(220);
            separadores.getChildren().add(tabs[i]);
        }
        painel.corpo.getChildren().addAll(separadores, conteudo, estado);
        destino.getChildren().add(painel);
        painel.selecionar(0, tabs, conteudo, guardar);
    }

    static void escolherPartida(Pane destino, Runnable iniciar) {
        PainelMenu painel = new PainelMenu("JOGAR", () -> destino.requestFocus());
        VBox cartao = (VBox) painel.getChildren().getFirst();
        cartao.setSpacing(8);
        cartao.setPadding(new Insets(16, 36, 16, 36));
        cartao.setMaxSize(860, 520);
        ConfiguracaoPartida config = ConfiguracaoPartida.ATUAL;
        Button modo = botao("", () -> { });
        modo.setId("modo-partida");
        Button p1 = botao("", () -> { });
        Button p2 = botao("", () -> { });
        Slider nivel = new Slider(0, Dificuldade.NIVEL_8.nivel(), config.dificuldadeCpu().nivel());
        nivel.setId("nivel-cpu");
        nivel.setAccessibleText("Nível inicial da CPU");
        nivel.setBlockIncrement(1);
        nivel.setMajorTickUnit(1);
        nivel.setMinorTickCount(0);
        nivel.setSnapToTicks(true);
        nivel.setShowTickMarks(true);
        nivel.setPrefWidth(400);
        nivel.valueProperty().addListener((o, anterior, atual) ->
                config.selecionarNivelCpu((int) Math.round(atual.doubleValue())));
        Label nivelTexto = label("", 16, "white");
        nivelTexto.textProperty().bind(nivel.valueProperty().asString("NÍVEL %.0f / 8"));
        HBox escolhaCpu = new HBox(18, nivelTexto, nivel);
        escolhaCpu.setAlignment(Pos.CENTER_LEFT);
        Label arena = label("Arena · " + config.arena().nome(), 14, "#D9F4FF");
        Label ajuda = label("", 13, "#9DC8EC");
        Runnable atualizar = () -> {
            modo.setText(config.versus() ? "MODO: 2 JOGADORES — VERSUS LOCAL" : "MODO: 1 JOGADOR — CONTRA CPU");
            p1.setText("P1: " + config.descricao(0));
            p2.setText("P2: " + (config.versus() ? config.descricao(1) : "CPU"));
            p1.setDisable(!config.versus());
            p2.setVisible(config.versus());
            p2.setManaged(config.versus());
            escolhaCpu.setVisible(!config.versus());
            escolhaCpu.setManaged(!config.versus());
            ajuda.setText(config.versus()
                    ? "Seleciona cada linha para mudar a fonte. Teclado 2: setas, Num 789 / 456 e Num 0.\n"
                        + "Dois teclados usam teclas diferentes. Ativa Num Lock. Comandos: A/Cruz confirma, B/Círculo volta."
                    : "Escolhe o nível inicial da CPU. A dificuldade sobe a cada vitória, até ao nível 8.\n"
                        + "WASD + UIO / JKL ou Comando 1. Start/Options abre a pausa.");
        };
        modo.setOnAction(e -> { config.alternarModo(); atualizar.run(); });
        p1.setOnAction(e -> { config.seguinteFonte(0); atualizar.run(); });
        p2.setOnAction(e -> { config.seguinteFonte(1); atualizar.run(); });
        Button jogar = botao("INICIAR COMBATE", () -> {
            if (config.versus()) {
                ServicoControlos comandos = FXGL.getService(ServicoControlos.class);
                for (int i = 0; i < 2; i++) {
                    var fonte = config.fonte(i);
                    int indice = fonte == ConfiguracaoPartida.Fonte.COMANDO_1 ? 0 : 1;
                    if ((fonte == ConfiguracaoPartida.Fonte.COMANDO_1
                            || fonte == ConfiguracaoPartida.Fonte.COMANDO_2) && !comandos.ligado(indice)) {
                        ajuda.setText("Liga o " + fonte.nome + " ou escolhe um teclado antes de iniciar.");
                        return;
                    }
                }
            }
            painel.fechar();
            iniciar.run();
        });
        for (Button botao : new Button[]{modo, p1, p2, jogar}) {
            botao.getStyleClass().add("botao-compacto");
            botao.setMinHeight(40);
            botao.setPrefHeight(40);
            botao.setMaxHeight(40);
            pintarBotao(botao);
        }
        painel.corpo.setSpacing(8);
        painel.corpo.getChildren().addAll(modo, p1, p2, escolhaCpu, arena, ajuda, jogar);
        atualizar.run();
        destino.getChildren().add(painel);
        modo.requestFocus();
        Platform.runLater(modo::requestFocus);
    }

    private void selecionar(int indice, Button[] tabs, VBox conteudo, Runnable guardar) {
        var definicoes = DefinicoesJogo.ATUAIS;
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setUserData(i == indice);
            pintarBotao(tabs[i]);
        }
        conteudo.getChildren().clear();
        switch (indice) {
            case 0 -> {
                conteudo.getChildren().addAll(
                        linha("A / D", "Mover · recuar para defender"),
                        linha("W  /  S", "Saltar / agachar · S + recuar: defesa baixa"),
                        linha("U I O  /  J K L", "Socos / pontapés (leve, médio, forte)"),
                        linha("T  /  F3 ou H  /  ESC", "Provocação / caixas de combate / pausa"),
                        label("P2 no teclado: setas, Num 7/8/9 e Num 4/5/6. Provocação: Num 0.", 12, "#9DC8EC"),
                        label("Xbox: X/Y/RB e A/B/LB  ·  PS5: Quadrado/Triângulo/R1 e Cruz/Círculo/L1.", 12, "#9DC8EC"),
                        label("Lutadores 01 e 02 · Frente + MP/HP/HK: Collarbone Breaker / Pulso / Whirlwind Kick\n"
                                + "Trás + HP/HK: Uppercut / Axe Kick · Trás + MP: anti-air · Baixo + trás + MP: anti-air agachado",
                                11, "#9DC8EC"),
                        opcao("Mostrar a ajuda dos controlos durante o combate", definicoes.ajudaDosControlos.get(),
                                definicoes.ajudaDosControlos::set, guardar));
            }
            case 1 -> {
                Stage janela = getScene() != null && getScene().getWindow() instanceof Stage stage ? stage : null;
                CheckBox ecra = opcao("Ecrã inteiro", definicoes.ecraInteiro, ativo -> {
                    definicoes.ecraInteiro = ativo;
                    if (janela != null) janela.setFullScreen(ativo);
                }, guardar);
                if (janela != null) ecra.setSelected(janela.isFullScreen());
                conteudo.getChildren().addAll(ecra,
                        opcao("Janela 1440p (2560 × 1440)", definicoes.janela1440p, ativo -> {
                            definicoes.janela1440p = ativo;
                            if (janela != null) ResolucaoJanela.aplicar(janela, ativo);
                        }, guardar),
                        opcao("Efeitos visuais de combate", definicoes.efeitosVisuais.get(),
                                definicoes.efeitosVisuais::set, guardar),
                        opcao("Mostrar dados de combate (vantagem em frames)", definicoes.dadosDeCombate.get(),
                                definicoes.dadosDeCombate::set, guardar));
            }
            case 2 -> {
                var settings = FXGL.getSettings();
                conteudo.getChildren().addAll(
                        volume("Música de combate", definicoes.musica, valor -> {
                            definicoes.musica = valor;
                            settings.setGlobalMusicVolume(valor);
                        }, guardar),
                        volume("Efeitos sonoros", definicoes.som, valor -> {
                            definicoes.som = valor;
                            settings.setGlobalSoundVolume(valor);
                        }, guardar),
                        botao("TESTAR EFEITO", () -> FXGL.play("impacto-medio.wav")));
            }
            default -> throw new IllegalArgumentException("Separador desconhecido");
        }
    }

    private static CheckBox opcao(String nome, boolean inicial, Consumer<Boolean> alterar, Runnable guardar) {
        CheckBox caixa = new CheckBox(nome);
        caixa.setStyle("-fx-text-fill: white; -fx-font-size: 15px; -fx-cursor: hand;");
        caixa.setSelected(inicial);
        caixa.setOnAction(e -> {
            alterar.accept(caixa.isSelected());
            guardar.run();
        });
        return caixa;
    }

    private static Node volume(String nome, double inicial, DoubleConsumer alterar, Runnable guardar) {
        Slider slider = new Slider(0, 1, inicial);
        slider.setAccessibleText(nome);
        slider.setBlockIncrement(.05);
        slider.setPrefWidth(460);
        Label valor = label("", 15, "white");
        valor.textProperty().bind(slider.valueProperty().multiply(100).asString("%.0f %%"));
        slider.valueProperty().addListener((o, antes, depois) -> {
            alterar.accept(depois.doubleValue());
            if (!slider.isValueChanging()) guardar.run();
        });
        slider.valueChangingProperty().addListener((o, antes, aArrastar) -> {
            if (!aArrastar) guardar.run();
        });
        HBox barra = new HBox(18, slider, valor);
        barra.setAlignment(Pos.CENTER_LEFT);
        return new VBox(8, label(nome, 16, "#D9F4FF"), barra);
    }

    private static Node linha(String teclas, String descricao) {
        Label chave = label(teclas, 13, "#8CCFFF");
        chave.setMinWidth(190);
        return new HBox(12, chave, label(descricao, 14, "#D9F4FF"));
    }

    private static Label label(String texto, int tamanho, String cor) {
        Label label = new Label(texto);
        label.setWrapText(true);
        label.setStyle("-fx-text-fill: " + cor + "; -fx-font-size: " + tamanho + "px;");
        return label;
    }

    static Button botao(String texto, Runnable acao) {
        Button botao = new Button(texto);
        String simbolo = texto.contains("CONTROLOS") ? "✥" : texto.contains("VÍDEO") ? "▣"
                : texto.contains("ÁUDIO") ? "♫" : texto.contains("VOLTAR") ? "◀" : "▶";
        Label icone = label(simbolo, 20, "white");
        icone.setMinWidth(22);
        botao.setGraphic(icone);
        botao.setMinHeight(48);
        botao.setMinWidth(200);
        pintarBotao(botao);
        botao.hoverProperty().addListener((o, a, b) -> pintarBotao(botao));
        botao.focusedProperty().addListener((o, a, b) -> pintarBotao(botao));
        botao.setOnAction(e -> acao.run());
        return botao;
    }

    private static void pintarBotao(Button botao) {
        boolean ativo = Boolean.TRUE.equals(botao.getUserData()) || botao.isHover() || botao.isFocused();
        // O padding inline prevalece sobre setPadding: manter a variante compacta
        // também quando foco/hover voltam a aplicar o estilo.
        String compacto = botao.getStyleClass().contains("botao-compacto") ? "-fx-padding: 6 20; " : "";
        botao.setStyle(CSS_BOTAO + compacto + (ativo
                ? "-fx-background-color: linear-gradient(to bottom, #F6943B, #B94A0B, #DC6314); "
                    + "-fx-border-color: #FFD1A1; -fx-border-width: 2; "
                    + "-fx-effect: dropshadow(gaussian, #FF8A2499, 13, 0.25, 0, 0);"
                : "-fx-background-color: linear-gradient(to bottom, rgba(18,43,65,0.96), rgba(3,19,34,0.92)); "
                    + "-fx-border-color: #9EB6C9; -fx-effect: dropshadow(gaussian, #00132588, 5, 0, 0, 2);"));
    }

    static boolean aberto(Pane destino) {
        return destino.getChildren().stream().anyMatch(PainelMenu.class::isInstance);
    }

    static void fecharAtual(Pane destino) {
        destino.getChildren().stream().filter(PainelMenu.class::isInstance)
                .map(PainelMenu.class::cast).findFirst().ifPresent(PainelMenu::fechar);
    }

    static boolean comandoAtual(Pane destino, int botoes) {
        var painel = destino.getChildren().stream().filter(PainelMenu.class::isInstance)
                .map(PainelMenu.class::cast).findFirst();
        painel.ifPresent(p -> NavegacaoMenu.comando(p, botoes, p::fechar));
        return painel.isPresent();
    }

    private void fechar() {
        if (getParent() instanceof Pane pai) pai.getChildren().remove(this);
        aoFechar.run();
    }
}
