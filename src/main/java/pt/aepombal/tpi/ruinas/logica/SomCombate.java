package pt.aepombal.tpi.ruinas.logica;

import com.almasb.fxgl.dsl.FXGL;
import pt.aepombal.tpi.ruinas.modelo.ResultadoImpacto;

/** Sons pré-carregados que usam o volume de efeitos do FXGL. */
enum SomCombate {
    GOLPE_LEVE("golpe-leve.wav"),
    GOLPE_MEDIO("golpe-medio.wav"),
    GOLPE_FORTE("golpe-forte.wav"),
    IMPACTO_LEVE("impacto-leve.wav"),
    IMPACTO_MEDIO("impacto-medio.wav"),
    IMPACTO_FORTE("impacto-forte.wav"),
    BLOQUEIO("bloqueio.wav"),
    QUEBRA_GUARDA("quebra-guarda.wav"),
    SALTO("salto.wav"),
    ATERRAGEM("aterragem.wav"),
    INICIO_RONDA("inicio-ronda.wav"),
    FIM_RONDA("fim-ronda.wav");

    private final String ficheiro;

    SomCombate(String ficheiro) {
        this.ficheiro = ficheiro;
    }

    static void preparar() {
        var assets = FXGL.getAssetLoader();
        for (SomCombate som : values()) assets.loadSound(som.ficheiro);
    }

    void tocar() {
        FXGL.play(ficheiro);
    }

    static void golpe(int forca) {
        SomCombate som = switch (forca) {
            case 1 -> GOLPE_LEVE;
            case 2 -> GOLPE_MEDIO;
            default -> GOLPE_FORTE;
        };
        som.tocar();
    }

    static void impacto(int forca, ResultadoImpacto resultado) {
        SomCombate som = resultado.quebraGuarda() ? QUEBRA_GUARDA
                : resultado.bloqueado() ? BLOQUEIO : switch (forca) {
                    case 1 -> IMPACTO_LEVE;
                    case 2 -> IMPACTO_MEDIO;
                    default -> IMPACTO_FORTE;
                };
        som.tocar();
    }
}
