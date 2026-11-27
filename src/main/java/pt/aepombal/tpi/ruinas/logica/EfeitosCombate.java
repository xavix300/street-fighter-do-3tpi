package pt.aepombal.tpi.ruinas.logica;

import javafx.geometry.Point2D;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import pt.aepombal.tpi.ruinas.modelo.ResultadoImpacto;

import java.util.ArrayList;
import java.util.List;

/** Faíscas desenhadas no local onde as caixas de combate se cruzam. */
final class EfeitosCombate extends Canvas {
    private static final int DURACAO = 16;
    private final List<Impacto> impactos = new ArrayList<>();
    private boolean temDesenho;

    EfeitosCombate(double largura, double altura) {
        super(largura, altura);
        setMouseTransparent(true);
        setId("efeitos-combate");
        visibleProperty().addListener((o, antes, ativo) -> {
            if (!ativo) {
                impactos.clear();
                desenhar();
            }
        });
    }

    void impacto(Point2D ponto, int direcao, int forca, ResultadoImpacto resultado) {
        if (!isVisible()) return;
        Color cor = resultado.quebraGuarda() ? Color.web("#FF7667")
                : resultado.bloqueado() ? Color.web("#68C8FF") : Color.web("#FFB85F");
        impactos.add(new Impacto(ponto, direcao, forca, cor));
    }

    void passo() {
        impactos.removeIf(impacto -> impacto.idade == DURACAO);
        impactos.forEach(impacto -> impacto.idade++);
    }

    void desenhar() {
        if (impactos.isEmpty() && !temDesenho) return;
        GraphicsContext g = getGraphicsContext2D();
        g.clearRect(0, 0, getWidth(), getHeight());
        temDesenho = !impactos.isEmpty();
        for (Impacto impacto : impactos) {
            double t = impacto.idade / (double) DURACAO;
            double alcance = 23 + 8 * impacto.forca;
            double x = impacto.ponto.getX();
            double y = impacto.ponto.getY();
            double raio = 7 + alcance * t;
            g.setStroke(impacto.cor);
            g.setGlobalAlpha(.7 * (1 - t));
            g.setLineWidth(2);
            g.strokeOval(x - raio, y - raio, 2 * raio, 2 * raio);
            int quantidade = 4 + 2 * impacto.forca;
            for (int i = 0; i < quantidade; i++) {
                double angulo = i * Math.PI * 2 / quantidade;
                double dx = Math.cos(angulo) * alcance + impacto.direcao * 14;
                double dy = Math.sin(angulo) * alcance * .75;
                g.setStroke(i % 2 == 0 ? impacto.cor : Color.web("#FFF4DD"));
                g.strokeLine(x + dx * t, y + dy * t, x + dx * (t + .27), y + dy * (t + .27));
            }
            g.setGlobalAlpha(Math.max(0, .9 - 3 * t));
            g.setFill(Color.web("#FFF9E9"));
            g.fillOval(x - 4, y - 4, 8, 8);
        }
        g.setGlobalAlpha(1);
    }

    private static final class Impacto {
        final Point2D ponto;
        final int direcao;
        final int forca;
        final Color cor;
        int idade;

        Impacto(Point2D ponto, int direcao, int forca, Color cor) {
            this.ponto = ponto;
            this.direcao = direcao;
            this.forca = forca;
            this.cor = cor;
        }
    }
}
