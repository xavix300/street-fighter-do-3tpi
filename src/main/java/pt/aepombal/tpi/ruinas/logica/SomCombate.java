package pt.aepombal.tpi.ruinas.logica;

import com.almasb.fxgl.dsl.FXGL;
import pt.aepombal.tpi.ruinas.modelo.ResultadoImpacto;

/** Efeitos com o mesmo volume global usado nas definições do FXGL. */
final class SomCombate {
    private SomCombate() { }

    static void impacto(int forca, ResultadoImpacto resultado) {
        String ficheiro = resultado.quebraGuarda() ? "quebra-guarda.wav"
                : resultado.bloqueado() ? "bloqueio.wav" : switch (forca) {
                    case 1 -> "impacto-leve.wav";
                    case 2 -> "impacto-medio.wav";
                    default -> "impacto-forte.wav";
                };
        FXGL.play(ficheiro);
    }
}
