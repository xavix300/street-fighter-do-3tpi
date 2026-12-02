package pt.aepombal.tpi.ruinas;

import javafx.geometry.Dimension2D;
import javafx.stage.Screen;
import javafx.stage.Stage;

final class ResolucaoJanela {
    static final int LARGURA_LOGICA = 960;
    static final int ALTURA_LOGICA = 560;
    static final int LARGURA_1440P = 2560;
    static final int ALTURA_1440P = 1440;

    private ResolucaoJanela() { }

    static void aplicar(Stage janela, boolean qhd) {
        var cena = janela.getScene();
        if (janela.isFullScreen() || cena == null || !janela.isShowing()) return;
        var ecras = Screen.getScreensForRectangle(janela.getX(), janela.getY(),
                janela.getWidth(), janela.getHeight());
        var ecra = ecras.isEmpty() ? Screen.getPrimary() : ecras.getFirst();
        var area = ecra.getVisualBounds();
        double molduraX = Math.max(0, janela.getWidth() - cena.getWidth());
        double molduraY = Math.max(0, janela.getHeight() - cena.getHeight());
        Dimension2D conteudo = ajustar(qhd, janela.getOutputScaleX(), janela.getOutputScaleY(),
                area.getWidth() - molduraX, area.getHeight() - molduraY);
        janela.setMaximized(false);
        janela.setWidth(conteudo.getWidth() + molduraX);
        janela.setHeight(conteudo.getHeight() + molduraY);
        janela.setX(area.getMinX() + (area.getWidth() - janela.getWidth()) / 2);
        janela.setY(area.getMinY() + (area.getHeight() - janela.getHeight()) / 2);
    }

    static Dimension2D ajustar(boolean qhd, double dpiX, double dpiY, double larguraUtil, double alturaUtil) {
        double largura = qhd ? LARGURA_1440P / dpiX : LARGURA_LOGICA;
        double altura = qhd ? ALTURA_1440P / dpiY : ALTURA_LOGICA;
        double escala = Math.min(1, Math.min(larguraUtil / largura, alturaUtil / altura));
        return new Dimension2D(Math.floor(largura * escala), Math.floor(altura * escala));
    }
}
