package pt.aepombal.tpi.ruinas.componentes;

import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Personagem;

import java.util.LinkedHashMap;

/** A amostragem visual é independente das poses que contêm as caixas do combate. */
final class AtlasLutador {
    static final int POSES = 60;
    static final int LARGURA = 256;
    static final int ALTURA = 224;
    private static final int COLUNAS = 10;
    private static final int MAX_CACHE = 12;
    private static final Rectangle2D[] AREAS = new Rectangle2D[POSES];
    private static final LinkedHashMap<Chave, AtlasLutador> CACHE = new LinkedHashMap<>(16, .75f, true);

    static {
        for (int i = 0; i < AREAS.length; i++) {
            AREAS[i] = new Rectangle2D(i % COLUNAS * LARGURA, i / COLUNAS * ALTURA, LARGURA, ALTURA);
        }
    }

    private record Chave(Personagem personagem, AcaoCombate acao) { }

    private final Image imagem;

    private AtlasLutador(Image imagem) {
        this.imagem = imagem;
    }

    static synchronized AtlasLutador preCarregado(Personagem personagem, AcaoCombate acao) {
        var atlas = CACHE.get(new Chave(personagem, acao));
        return atlas != null && atlas.disponivel() ? atlas : null;
    }

    static synchronized AtlasLutador abrir(Personagem personagem, AcaoCombate acao, boolean emFundo) {
        var chave = new Chave(personagem, acao);
        var atlas = CACHE.get(chave);
        if (atlas != null && (emFundo || atlas.imagem == null || atlas.imagem.getProgress() == 1)) return atlas;
        var recurso = AtlasLutador.class.getResource(personagem.caminhoAtlas(acao));
        var novo = new AtlasLutador(recurso == null ? null : new Image(recurso.toExternalForm(), emFundo));
        CACHE.put(chave, novo);
        if (CACHE.size() > MAX_CACHE) CACHE.pollFirstEntry();
        return novo;
    }

    boolean disponivel() {
        return imagem != null && !imagem.isError() && imagem.getWidth() == LARGURA * COLUNAS
                && imagem.getHeight() == ALTURA * (POSES / COLUNAS);
    }

    Image imagem() { return imagem; }
    static Rectangle2D area(int pose) { return AREAS[pose]; }

    static int indice(int pose, int quantidade, double progresso) {
        int inicio = pose * POSES / quantidade;
        int fim = (pose + 1) * POSES / quantidade;
        return Math.min(POSES - 1, inicio + Math.min(fim - inicio - 1,
                (int) (Math.clamp(progresso, 0, 1) * (fim - inicio))));
    }
}
