package pt.aepombal.tpi.ruinas;

import com.almasb.fxgl.entity.component.Component;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.ImageView;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import javafx.scene.transform.Scale;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;

import static com.almasb.fxgl.dsl.FXGL.geti;

/** Transmissão desenhada dentro do ecrã que já existe na fotografia do Átrio. */
final class PainelAtrio extends Component {
    private static final int LARGURA = 320;
    private static final int ALTURA = 219;
    private static final double INTERVALO = 1.0 / 24;
    private static final double DURACAO_AVISO = 2.2;
    private static final Font TITULO = Font.font("Arial", FontWeight.BOLD, 28);
    private static final Font LEGENDA = Font.font("Arial", FontWeight.BOLD, 15);
    private static final Font RODAPE = Font.font("Arial", FontWeight.BOLD, 12);
    private static final Color FUNDO = Color.web("#071626");
    private static final Color FAIXA = Color.web("#10293D");
    private static final Color CLARO = Color.web("#EAF7FF");
    private static final Color AZUL = Color.web("#5BCFF3");
    private static final Color AMBAR = Color.web("#FFB359");
    private static final String RODAGEM = "TPI FIGHTER     •     CAMPUS EM DIRETO";

    private final GestorCombate gestor;
    private final Canvas canvas = new Canvas(LARGURA, ALTURA);
    private GestorCombate.AvisoArena avisoAnterior;
    private double idadeAviso;
    private double decorrido;
    private double ateRedesenhar;

    PainelAtrio(GestorCombate gestor, ImageView fundo) {
        this.gestor = gestor;
        var recorte = fundo.getViewport();
        double escala = fundo.getFitWidth() / recorte.getWidth();
        // Limites interiores do monitor, em píxeis da fotografia original.
        canvas.setLayoutX((615 - recorte.getMinX()) * escala);
        canvas.setLayoutY((203 - recorte.getMinY()) * escala);
        canvas.getTransforms().add(new Scale(250 * escala / LARGURA, 171 * escala / ALTURA, 0, 0));
        canvas.setId("painel-atrio");
        canvas.setAccessibleText("Átrio · Em direto");
        canvas.setMouseTransparent(true);
    }

    Canvas vista() { return canvas; }

    @Override
    public void onUpdate(double tpf) {
        decorrido += tpf;
        var aviso = gestor.avisoArena();
        if (aviso != avisoAnterior) {
            avisoAnterior = aviso;
            idadeAviso = 0;
            ateRedesenhar = 0;
        } else {
            idadeAviso += tpf;
        }
        ateRedesenhar -= tpf;
        if (ateRedesenhar > 0) return;
        ateRedesenhar = INTERVALO;
        desenhar(aviso != null && (idadeAviso <= DURACAO_AVISO || !gestor.rondaAtiva()) ? aviso : null);
    }

    private void desenhar(GestorCombate.AvisoArena aviso) {
        GraphicsContext g = canvas.getGraphicsContext2D();
        Color acento = aviso != null && aviso.destaque() ? AMBAR : AZUL;
        g.setFill(FUNDO);
        g.fillRect(0, 0, LARGURA, ALTURA);
        g.setFill(FAIXA);
        g.fillRect(0, 0, LARGURA, 37);
        g.fillRect(0, 189, LARGURA, ALTURA - 189);

        g.setFill(acento.deriveColor(0, 1, 1, 0.76 + 0.24 * Math.sin(decorrido * 4)));
        g.fillOval(16, 15, 8, 8);
        texto(g, "EM DIRETO", LEGENDA, CLARO, 32, 24, TextAlignment.LEFT);
        texto(g, "ÁTRIO", LEGENDA, AZUL, 304, 24, TextAlignment.RIGHT);

        String titulo = aviso == null ? "TPI FIGHTER" : aviso.titulo();
        String detalhe = aviso == null ? "PARTIDA EM CURSO" : aviso.detalhe();
        texto(g, titulo, TITULO, CLARO, LARGURA / 2.0, 89, TextAlignment.CENTER);
        texto(g, detalhe, LEGENDA, acento, LARGURA / 2.0, 117, TextAlignment.CENTER);
        g.setFill(acento);
        g.fillRect(24, 130, aviso == null || !gestor.rondaAtiva() ? 272
                : 272 * Math.max(0, 1 - idadeAviso / DURACAO_AVISO), 2);

        barra(g, "P1", geti("vidaJogador"), AZUL, 16);
        barra(g, gestor.doisJogadores() ? "P2" : "CPU", geti("vidaOponente"), AMBAR, 166);
        double x = 16 - (decorrido * 63 % LARGURA);
        texto(g, RODAGEM, RODAPE, CLARO, x, 209, TextAlignment.LEFT);
        texto(g, RODAGEM, RODAPE, CLARO, x + LARGURA, 209, TextAlignment.LEFT);
        String descricao = "Átrio · Em direto · " + titulo + " · " + detalhe;
        if (!descricao.equals(canvas.getAccessibleText())) canvas.setAccessibleText(descricao);
    }

    private static void barra(GraphicsContext g, String nome, int vida, Color cor, double x) {
        texto(g, nome, RODAPE, CLARO, x, 156, TextAlignment.LEFT);
        g.setFill(FAIXA);
        g.fillRect(x, 163, 138, 7);
        g.setFill(cor);
        g.fillRect(x, 163, 138.0 * vida / ComponenteLutador.VIDA_MAXIMA, 7);
    }

    private static void texto(GraphicsContext g, String texto, Font fonte, Color cor,
                             double x, double y, TextAlignment alinhamento) {
        g.setTextAlign(alinhamento);
        g.setFont(fonte);
        g.setFill(cor);
        g.fillText(texto, x, y);
    }
}
