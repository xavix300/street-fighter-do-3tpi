package pt.aepombal.tpi.ruinas;

import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.binding.Bindings;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Group;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.componentes.VistaLutador;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Arena;
import pt.aepombal.tpi.ruinas.modelo.LadoLutador;
import pt.aepombal.tpi.ruinas.modelo.Personagem;

import java.util.Locale;

import static com.almasb.fxgl.dsl.FXGL.getip;
import static com.almasb.fxgl.dsl.FXGL.getop;
import static com.almasb.fxgl.dsl.FXGL.getsp;

/** Apresentação do combate, sem alterar as regras ou os valores dos lutadores. */
final class HudCombate {
    private HudCombate() { }

    static Pane criar(Arena arena) {
        boolean atrio = arena == Arena.ATRIO;
        Pane hud = new Pane();
        hud.setPrefSize(960, 120);
        hud.setMouseTransparent(true);
        Rectangle sombra = new Rectangle(960, 146);
        sombra.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#071B30", .96)),
                new Stop(.65, Color.web("#071B30", .8)), new Stop(1, Color.TRANSPARENT)));
        if (atrio) {
            // O centro da fotografia contém o monitor. A sombra continua por trás das barras laterais.
            sombra.setClip(Shape.subtract(new Rectangle(960, 146), new Rectangle(407, 53, 167, 120)));
        }
        double larguraBarra = atrio ? 282 : 324;
        hud.getChildren().addAll(sombra,
                lado(LadoLutador.JOGADOR, 104, larguraBarra),
                lado(LadoLutador.OPONENTE, atrio ? 574 : 532, larguraBarra));

        Text nomeArena = texto("TPI FIGHTER  /  " + arena.nomeNoEcra(), 330, 15, 300, 9,
                "#ACB6C2", TextAlignment.CENTER);
        nomeArena.setId("nome-arena");
        hud.getChildren().addAll(nomeArena, cronometro(atrio));
        TextAlignment alinhamento = atrio ? TextAlignment.LEFT : TextAlignment.CENTER;
        Text frames = texto("", atrio ? 32 : 365, 115, 230, 9, "#BBC9D5", alinhamento);
        frames.textProperty().bind(getsp("frameData"));
        frames.visibleProperty().bind(DefinicoesJogo.ATUAIS.dadosDeCombate);
        Text tipoAcerto = texto("", atrio ? 32 : 230, 134, atrio ? 370 : 500, 12, EstiloTpi.LARANJA, alinhamento);
        tipoAcerto.textProperty().bind(getsp("tipoAcerto"));
        hud.getChildren().addAll(frames, tipoAcerto, combo(false), combo(true), EstiloTpi.cantos());
        return hud;
    }

    private static Group cronometro(boolean compacto) {
        double base = compacto ? 51 : 93;
        Polygon placa = new Polygon(443, 22, 517, 22, 526, 31, 526, base - 9,
                517, base, 443, base, 434, base - 9, 434, 31);
        placa.setFill(Color.web("#091D30"));
        placa.setStroke(Color.web("#6D879D"));
        IntegerProperty tempo = getip("tempoRonda");
        Text numero = texto("", 438, compacto ? 46 : 77, 84, compacto ? 26 : 40,
                "#F4F2EC", TextAlignment.CENTER);
        numero.setId("tempo-ronda");
        numero.setFont(Font.font("Consolas", FontWeight.BOLD, compacto ? 26 : 40));
        numero.textProperty().bind(tempo.asString("%02d"));
        numero.accessibleTextProperty().bind(tempo.asString("%d segundos restantes"));
        numero.fillProperty().bind(Bindings.createObjectBinding(
                () -> Color.web(tempo.get() <= 10 ? "#FF9A5C" : "#F2F6FB"), tempo));
        Line acentoAzul = new Line(451, base - 3, 478, base - 3);
        acentoAzul.setStroke(Color.web(EstiloTpi.AZUL));
        Line acentoLaranja = new Line(482, base - 3, 509, base - 3);
        acentoLaranja.setStroke(Color.web(EstiloTpi.LARANJA));
        Group relogio = new Group(placa, numero, acentoAzul, acentoLaranja);
        if (!compacto) relogio.getChildren().add(
                texto("TEMPO", 438, 43, 84, 9, "#AFC5D8", TextAlignment.CENTER));
        return relogio;
    }

    private static Group combo(boolean oponente) {
        double x = oponente ? 728 : 32;
        String cor = oponente ? EstiloTpi.LARANJA : "#59BCFF";
        Polygon fundo = new Polygon(7, 0, 200, 0, 193, 29, 0, 29);
        fundo.setFill(Color.web("#071B30", .92));
        fundo.setStroke(Color.web(cor, .85));
        Text total = texto("", 10, 19, 180, 12, "#F4F2EC", TextAlignment.CENTER);
        total.textProperty().bind(getsp(oponente ? "comboOponente" : "comboJogador"));
        Group grupo = new Group(fundo, total);
        grupo.setTranslateX(x);
        grupo.setTranslateY(147);
        grupo.visibleProperty().bind(total.textProperty().isNotEmpty());
        return grupo;
    }

    private static Group lado(LadoLutador lado, double x, double largura) {
        boolean direita = lado == LadoLutador.OPONENTE;
        String cor = direita ? EstiloTpi.LARANJA : EstiloTpi.AZUL;
        TextAlignment alinhamento = direita ? TextAlignment.RIGHT : TextAlignment.LEFT;
        boolean versus = ConfiguracaoPartida.ATUAL.versus();
        String sigla = direita ? (versus ? "P2" : "CPU") : "P1";
        ObjectProperty<Personagem> personagem = getop(lado.variavelPersonagem());
        Text nome = texto("", x, 36, largura, 19, "#F4F2EC", alinhamento);
        nome.textProperty().bind(Bindings.createStringBinding(
                () -> personagem.get().nome().toUpperCase(Locale.ROOT), personagem));
        Text detalhe = texto("", x, 19, largura, 9, "#A8B4C1", alinhamento);
        if (versus) detalhe.setText(sigla + "  /  " + ConfiguracaoPartida.ATUAL.descricao(direita ? 1 : 0).toUpperCase(Locale.ROOT));
        else if (direita) detalhe.textProperty().bind(Bindings.concat("CPU  /  ", getsp("dificuldade")));
        else detalhe.textProperty().bind(getip("pontos").asString("P1  /  SCORE %06d"));
        IntegerProperty vida = getip(lado.variavelVida());
        Group barra = barraVida(vida, x, largura, direita, cor);
        Rectangle trilho = new Rectangle(x, 79, largura, 4);
        trilho.setFill(Color.web("#24303D"));
        Rectangle guarda = new Rectangle(x, 79, largura, 4);
        guarda.setFill(Color.web(cor));
        guarda.widthProperty().bind(getip(lado.variavelGuarda()).multiply(largura / 100));
        if (direita) guarda.xProperty().bind(Bindings.subtract(x + largura, guarda.widthProperty()));
        Text estado = texto("", x, 101, largura, 10, "#CDD5DF", alinhamento);
        estado.textProperty().bind(getsp(lado.variavelAcao()));
        Text valor = texto("", direita ? x : x + largura - 134, 74, 134, 9, "#DCE4EB",
                direita ? TextAlignment.LEFT : TextAlignment.RIGHT);
        valor.textProperty().bind(vida.asString("%d / " + ComponenteLutador.VIDA_MAXIMA));
        return new Group(retrato(personagem, direita, cor), nome, detalhe, barra, trilho, guarda, estado, valor);
    }

    private static Group retrato(ObjectProperty<Personagem> personagem, boolean direita, String cor) {
        Rectangle placa = new Rectangle(72, 72);
        placa.setArcWidth(10);
        placa.setArcHeight(10);
        placa.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#254259")), new Stop(1, Color.web("#0A1928"))));
        placa.setStroke(Color.web(cor, .8));
        ImageView foto = new ImageView();
        foto.setId(direita ? "retrato-p2" : "retrato-p1");
        foto.setX(4);
        foto.setY(3);
        foto.setFitWidth(64);
        foto.setFitHeight(60);
        foto.setSmooth(true);
        if (direita) foto.setScaleX(-1);
        foto.imageProperty().bind(Bindings.createObjectBinding(
                () -> VistaLutador.imagem(personagem.get(), AcaoCombate.IDLE, 0), personagem));
        foto.viewportProperty().bind(Bindings.createObjectBinding(() -> switch (personagem.get()) {
            case LUTADOR_01 -> new Rectangle2D(205, 18, 128, 120);
            case LUTADOR_02 -> new Rectangle2D(189, 19, 128, 120);
            case SINTRA -> new Rectangle2D(169, 10, 128, 120);
        }, personagem));
        foto.accessibleTextProperty().bind(Bindings.createStringBinding(
                () -> personagem.get().nome(), personagem));
        Rectangle acento = new Rectangle(9, 66, 54, 2);
        acento.setFill(Color.web(cor));
        Group quadro = new Group(placa, foto, acento);
        quadro.setTranslateX(direita ? 864 : 24);
        quadro.setTranslateY(27);
        return quadro;
    }

    private static Group barraVida(IntegerProperty vida, double x, double largura, boolean inversa, String cor) {
        Rectangle moldura = new Rectangle(x - 2, 43, largura + 4, 23);
        moldura.setFill(Color.web("#0A1019"));
        moldura.setStroke(Color.web("#9ACAF0"));
        Rectangle vazio = new Rectangle(x, 45, largura, 19);
        vazio.setFill(Color.web("#35262C"));
        DoubleProperty vidaAnterior = new SimpleDoubleProperty(vida.get());
        Rectangle dano = new Rectangle(x, 45, largura, 19);
        dano.setFill(Color.web("#E8B675"));
        dano.widthProperty().bind(vidaAnterior.multiply(largura / ComponenteLutador.VIDA_MAXIMA));
        Timeline atraso = new Timeline();
        vida.addListener((obs, antes, depois) -> {
            atraso.stop();
            if (depois.intValue() >= antes.intValue()) {
                vidaAnterior.set(depois.doubleValue());
            } else {
                atraso.getKeyFrames().setAll(
                        new KeyFrame(Duration.millis(280), new KeyValue(vidaAnterior, vidaAnterior.get())),
                        new KeyFrame(Duration.millis(850), new KeyValue(vidaAnterior, depois.doubleValue())));
                atraso.playFromStart();
            }
        });
        Rectangle atual = new Rectangle(x, 45, largura, 19);
        atual.widthProperty().bind(vida.multiply(largura / ComponenteLutador.VIDA_MAXIMA));
        atual.fillProperty().bind(Bindings.createObjectBinding(() ->
                new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                        new Stop(0, Color.web(vida.get() <= ComponenteLutador.VIDA_MAXIMA * .25 ? "#FF9279" : cor)),
                        new Stop(1, Color.web(vida.get() <= ComponenteLutador.VIDA_MAXIMA * .25 ? "#B33538" : inversa ? "#A9460C" : "#0046A8"))), vida));
        if (inversa) {
            atual.xProperty().bind(Bindings.subtract(x + largura, atual.widthProperty()));
            dano.xProperty().bind(Bindings.subtract(x + largura, dano.widthProperty()));
        }
        Group grupo = new Group(moldura, vazio, dano, atual);
        for (int i = 1; i < 4; i++) {
            Line marca = new Line(x + i * largura / 4, 46, x + i * largura / 4, 63);
            marca.setStroke(Color.web("#0A1019", .35));
            grupo.getChildren().add(marca);
        }
        return grupo;
    }

    static Pane ajuda() {
        Pane ajuda = new Pane();
        ajuda.visibleProperty().bind(DefinicoesJogo.ATUAIS.ajudaDosControlos);
        ajuda.setMouseTransparent(true);
        ajuda.setTranslateY(528);
        Rectangle fundo = new Rectangle(960, 32, Color.web("#071B30", .86));
        String textoAjuda = ConfiguracaoPartida.ATUAL.versus()
                ? "VERSUS LOCAL     P1: " + ConfiguracaoPartida.ATUAL.descricao(0)
                    + "     P2: " + ConfiguracaoPartida.ATUAL.descricao(1) + "     ESC / START / OPTIONS: PAUSA"
                : "A / D  MOVER     W  SALTAR     S + TRÁS  DEFENDER     U I O  SOCOS     J K L  PONTAPÉS     ESC / START / OPTIONS  PAUSA";
        Text controlos = texto(textoAjuda,
                24, 20, 912, 10, "#B5C0CC", TextAlignment.CENTER);
        Line linha = new Line(0, 0, 960, 0);
        linha.setStroke(new LinearGradient(0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web(EstiloTpi.AZUL)), new Stop(1, Color.web(EstiloTpi.LARANJA))));
        linha.setStrokeWidth(2);
        ajuda.getChildren().addAll(fundo, linha, controlos);
        return ajuda;
    }

    private static Text texto(String valor, double x, double y, double largura,
                              double tamanho, String cor, TextAlignment alinhamento) {
        Text texto = new Text(x, y, valor);
        texto.setWrappingWidth(largura);
        texto.setTextAlignment(alinhamento);
        texto.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, tamanho));
        texto.setFill(Color.web(cor));
        return texto;
    }
}
