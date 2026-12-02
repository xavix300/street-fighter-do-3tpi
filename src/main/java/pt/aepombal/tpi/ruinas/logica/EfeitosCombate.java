package pt.aepombal.tpi.ruinas.logica;

import javafx.geometry.Point2D;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import pt.aepombal.tpi.ruinas.modelo.Caixa;
import pt.aepombal.tpi.ruinas.modelo.ResultadoImpacto;
import pt.aepombal.tpi.ruinas.modelo.TipoAcerto;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** Efeitos temporários, sincronizados com os ticks do combate. */
final class EfeitosCombate extends Canvas {
    private static final Color GOLPE = Color.web("#FFC26D");
    private static final Color CONTRA_ATAQUE = Color.web("#FFE785");
    private static final Color BLOQUEIO = Color.web("#68C8FF");
    private static final Color QUEBRA_GUARDA = Color.web("#FF7667");
    private static final Color NUCLEO = Color.web("#FFF7E9");
    private static final Color RASTO = Color.web("#CFDFE1");
    private static final Color FUNDO_AVISO = Color.web("#071B30", .88);
    private static final RadialGradient BRILHO_POEIRA = brilho(Color.web("#C2AB94"));
    private static final Font FONTE_AVISO = Font.font("Segoe UI", FontWeight.EXTRA_BOLD, FontPosture.ITALIC, 46);
    private static final Font FONTE_AVISO_LONGO = Font.font("Segoe UI", FontWeight.EXTRA_BOLD, FontPosture.ITALIC, 28);
    private static final Font FONTE_DETALHE = Font.font("Segoe UI", FontWeight.BOLD, 13);

    private final List<Efeito> ativos = new ArrayList<>();
    private int tick;
    private boolean temDesenho;

    private record Efeito(int inicio, int duracao, BiConsumer<GraphicsContext, Double> pintura) { }

    EfeitosCombate(double largura, double altura) {
        super(largura, altura);
        setMouseTransparent(true);
        setId("efeitos-combate");
        visibleProperty().addListener((o, antes, ativo) -> {
            if (!ativo) {
                ativos.clear();
                desenhar(0);
            }
        });
    }

    void impacto(Point2D ponto, int direcao, int forca, ResultadoImpacto resultado) {
        if (!isVisible()) return;
        boolean contraAtaque = resultado.tipoAcerto() != TipoAcerto.NORMAL;
        Color cor = resultado.quebraGuarda() ? QUEBRA_GUARDA
                : resultado.bloqueado() ? BLOQUEIO : contraAtaque ? CONTRA_ATAQUE : GOLPE;
        var halo = brilho(cor);
        int duracao = resultado.quebraGuarda() ? 26 : 15 + forca * 3;
        adicionar(duracao, (g, t) -> {
            g.translate(ponto.getX(), ponto.getY());
            double alcance = 22 + 10 * forca + (contraAtaque ? 10 : 0);
            double raio = 12 + alcance * expandir(t);
            g.setFill(halo);
            g.setGlobalAlpha(.68 * (1 - t) * (1 - t));
            g.fillOval(-raio * 1.25, -raio, raio * 2.5, raio * 2);

            if (resultado.bloqueado() || resultado.quebraGuarda()) {
                desenharGuarda(g, direcao, cor, resultado.quebraGuarda(), t);
            } else {
                desenharOnda(g, raio, cor, t);
            }
            desenharFaiscas(g, direcao, forca, cor, alcance, t);
            desenharNucleo(g, direcao, forca, t);
        });
    }

    void golpe(Caixa caixa, int direcao, int forca) {
        double rx = Math.clamp(caixa.largura() * .8, 24, 58);
        double ry = Math.clamp(caixa.altura() * .62, 18, 48);
        double x = caixa.x() + caixa.largura() / 2;
        double y = caixa.y() + caixa.altura() / 2;
        adicionar(7 + forca, (g, t) -> {
            g.translate(x, y);
            g.scale(direcao, 1);
            double deslocamento = -rx * .58 + (9 + 3 * forca) * expandir(t);
            double alpha = (1 - t) * (1 - t);
            g.setLineCap(StrokeLineCap.ROUND);
            g.setStroke(RASTO);
            g.setGlobalAlpha((.28 + .07 * forca) * alpha);
            g.setLineWidth(4 + forca);
            g.strokeArc(deslocamento - rx, -ry, 2 * rx, 2 * ry, -65, 110, ArcType.OPEN);
            g.setStroke(Color.WHITE);
            g.setGlobalAlpha(.58 * alpha);
            g.setLineWidth(1.7);
            g.strokeArc(deslocamento - rx, -ry, 2 * rx, 2 * ry, -43, 76, ArcType.OPEN);
        });
    }

    void poeira(double x, double y, int direcao, boolean aterragem) {
        adicionar(aterragem ? 22 : 15, (g, t) -> {
            g.translate(x, y - 2);
            double expansao = expandir(t);
            double largura = aterragem ? 62 + 92 * expansao : 34 + 48 * expansao;
            g.setStroke(RASTO);
            g.setGlobalAlpha((aterragem ? .57 : .42) * (1 - t) * (1 - t));
            g.setLineWidth(1.8);
            g.strokeOval(-largura / 2, -4, largura, 8);

            double alpha = (1 - t) * (1 - t);
            int quantidade = aterragem ? 8 : 5;
            for (int i = 0; i < quantidade; i++) {
                int lado = i % 2 == 0 ? 1 : -1;
                double dx = lado * (10 + i * (3 + 5 * expansao)) - direcao * 13 * expansao;
                double dy = 1 - (i % 3 + 1) * (2 + 5 * expansao);
                double raio = 6 + i % 3 + 9 * expansao;
                g.setFill(BRILHO_POEIRA);
                g.setGlobalAlpha((aterragem ? .74 : .55) * alpha);
                g.fillOval(dx - raio, dy - raio * .55, 2 * raio, raio * 1.1);
                g.setFill(NUCLEO);
                g.setGlobalAlpha(.46 * alpha);
                g.fillOval(dx + lado * 3, dy - 2, 2 + i % 2, 2);
            }
        });
    }

    void aviso(String titulo, String detalhe, boolean fim) {
        adicionar(fim ? 62 : 43, (g, t) -> {
            g.translate(getWidth() / 2, 202 - 9 * (1 - expandir(t)));
            double escala = .88 + .12 * Math.min(1, t * 9);
            g.scale(escala, escala);
            g.setGlobalAlpha(Math.min(1, Math.min(.38 + t * 7, (1 - t) * 4)));
            double[] xs = {-148, -128, 148, 128};
            double[] ys = {34, -34, -34, 34};
            Color cor = fim ? GOLPE : BLOQUEIO;
            g.setFill(FUNDO_AVISO);
            g.fillPolygon(xs, ys, xs.length);
            g.setStroke(cor);
            g.setLineWidth(2);
            g.strokePolygon(xs, ys, xs.length);
            g.setLineWidth(4);
            g.strokeLine(-130, -34, -92, -34);
            g.strokeLine(92, 34, 130, 34);
            g.setTextAlign(TextAlignment.CENTER);
            g.setTextBaseline(VPos.CENTER);
            g.setFont(titulo.length() > 10 ? FONTE_AVISO_LONGO : FONTE_AVISO);
            g.setFill(NUCLEO);
            g.fillText(titulo, 0, fim ? -8 : 0, 248);
            if (fim) {
                g.setFont(FONTE_DETALHE);
                g.setFill(cor);
                g.fillText(detalhe, 0, 21, 248);
            }
        });
    }

    private void adicionar(int duracao, BiConsumer<GraphicsContext, Double> pintura) {
        if (isVisible()) ativos.add(new Efeito(tick, duracao, pintura));
    }

    void passo() {
        tick++;
        ativos.removeIf(efeito -> tick - efeito.inicio() >= efeito.duracao());
    }

    void desenhar(double parcial) {
        if (ativos.isEmpty() && !temDesenho) return;
        GraphicsContext g = getGraphicsContext2D();
        g.clearRect(0, 0, getWidth(), getHeight());
        temDesenho = !ativos.isEmpty();
        for (Efeito efeito : ativos) {
            double t = (tick - efeito.inicio() + parcial) / efeito.duracao();
            g.save();
            efeito.pintura().accept(g, t);
            g.restore();
        }
    }

    private static RadialGradient brilho(Color cor) {
        return new RadialGradient(0, 0, .5, .5, .5, true, CycleMethod.NO_CYCLE,
                new Stop(0, cor.interpolate(Color.WHITE, .52)),
                new Stop(.32, cor), new Stop(1, Color.TRANSPARENT));
    }

    private static double expandir(double t) {
        return 1 - (1 - t) * (1 - t);
    }

    private static void desenharOnda(GraphicsContext g, double raio, Color cor, double t) {
        g.setStroke(cor);
        g.setGlobalAlpha(.76 * (1 - t) * (1 - t));
        g.setLineWidth(2.5);
        g.strokeOval(-raio, -raio * .76, 2 * raio, 1.52 * raio);
        g.setGlobalAlpha(.32 * (1 - t));
        g.setLineWidth(1.5);
        g.strokeArc(-raio * 1.24, -raio * .94, 2.48 * raio, 1.88 * raio, 20, 200, ArcType.OPEN);
    }

    private static void desenharFaiscas(GraphicsContext g, int direcao, int forca, Color cor,
                                        double alcance, double t) {
        g.setLineCap(StrokeLineCap.ROUND);
        g.setGlobalAlpha(.94 * (1 - t) * (1 - t));
        int quantidade = 6 + 2 * forca;
        double distancia = .18 + .82 * expandir(t);
        double cauda = .18 * (1 - t);
        double queda = 20 * t * t;
        for (int i = 0; i < quantidade; i++) {
            double angulo = .12 + i * Math.PI * 2 / quantidade;
            double velocidade = alcance * (.65 + (i * 3 % 7) * .09);
            double dx = Math.cos(angulo) * velocidade + direcao * 19;
            double dy = Math.sin(angulo) * velocidade * .78;
            g.setStroke(i % 3 == 0 ? NUCLEO : cor);
            g.setLineWidth(i % 3 == 0 ? 2.8 : 1.6);
            g.strokeLine(dx * (distancia - cauda), dy * (distancia - cauda) + queda,
                    dx * (distancia + .13), dy * (distancia + .13) + queda);
        }
    }

    private static void desenharNucleo(GraphicsContext g, int direcao, int forca, double t) {
        if (t >= .24) return;
        double r = (9 + 3 * forca) * (1 - 2 * t);
        double rx = r * direcao;
        g.setGlobalAlpha(1 - t / .24);
        g.setFill(NUCLEO);
        g.fillPolygon(new double[]{-rx, -rx * .26, rx * .27, rx * .31, rx * 1.26,
                        rx * .32, -rx * .13, -rx * .26},
                new double[]{0, -r * .16, -r * .78, -r * .2, 0, r * .17, r * .63, r * .15}, 8);
    }

    private static void desenharGuarda(GraphicsContext g, int direcao, Color cor, boolean quebrada, double t) {
        double x = direcao * 26;
        double raioX = 29 + 10 * t;
        double raioY = 44 + 12 * t;
        double inicio = direcao > 0 ? 90 : -90;
        double opacidade = Math.min(1, (1 - t) * 1.5);
        g.setStroke(cor);
        g.setGlobalAlpha(.35 * opacidade);
        g.setLineWidth(9);
        arco(g, x, raioX, raioY, inicio, quebrada);
        g.setStroke(cor.interpolate(Color.WHITE, .48));
        g.setGlobalAlpha(opacidade);
        g.setLineWidth(3.5);
        arco(g, x, raioX, raioY, inicio, quebrada);
        if (quebrada) {
            g.setStroke(NUCLEO);
            g.setGlobalAlpha((1 - t) * (1 - t));
            g.setLineWidth(2);
            g.strokePolyline(new double[]{x - direcao * 12, x - direcao * 22, x - direcao * 15, x - direcao * 30},
                    new double[]{-32, -9, 6, 27}, 4);
        }
    }

    private static void arco(GraphicsContext g, double x, double rx, double ry, double inicio, boolean quebrada) {
        g.strokeArc(x - rx, -ry, 2 * rx, 2 * ry, inicio, quebrada ? 76 : 180, ArcType.OPEN);
        if (quebrada) {
            g.strokeArc(x - rx, -ry, 2 * rx, 2 * ry, inicio + 104, 76, ArcType.OPEN);
        }
    }
}
