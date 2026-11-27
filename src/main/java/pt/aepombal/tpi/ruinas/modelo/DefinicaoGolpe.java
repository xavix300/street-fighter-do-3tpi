package pt.aepombal.tpi.ruinas.modelo;

/** Dados independentes da animação que determinam o comportamento de um golpe. */
public record DefinicaoGolpe(
        AcaoCombate acao,
        int startup,
        int active,
        int recovery,
        int hitstop,
        double pushHit,
        double pushBlock,
        TipoGolpe tipo,
        boolean knockdown,
        double launchY,
        boolean cancelHit,
        boolean cancelBlock,
        int custoDrive) {

    public DefinicaoGolpe {
        if (acao == null || !acao.eAtaque() || startup < 0 || active <= 0 || recovery < 0
                || hitstop < 0 || pushHit < 0 || pushBlock < 0 || tipo == null
                || custoDrive < 0 || custoDrive > 100) {
            throw new IllegalArgumentException("Definição de golpe inválida para " + acao);
        }
    }

    public int totalFrames() {
        return startup + active + recovery;
    }

    public FaseAtaque fase(double frame) {
        if (frame < startup) {
            return FaseAtaque.PREPARACAO;
        }
        if (frame < startup + active) {
            return FaseAtaque.ATIVA;
        }
        return frame < totalFrames() ? FaseAtaque.RECUPERACAO : FaseAtaque.NEUTRA;
    }
}
