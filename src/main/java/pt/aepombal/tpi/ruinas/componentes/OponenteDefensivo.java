package pt.aepombal.tpi.ruinas.componentes;

import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Dificuldade;

/** Controla a distância e procura abrir a guarda com baixos e overheads. */
public final class OponenteDefensivo extends ComportamentoOponente {
    private static final int GUARDA_EM_RISCO = 25;
    private static final double DISTANCIA_RECUO = 100;

    public OponenteDefensivo(GestorCombate gestor, Dificuldade dificuldade) {
        super(gestor, dificuldade);
    }

    @Override
    protected void decidir(ComponenteLutador alvo) {
        if (lutador().guarda() <= GUARDA_EM_RISCO && distancia() < DISTANCIA_RECUO
                && lutador().acao() != AcaoCombate.WALK_BACKWARD) {
            lutador().moverParaTras();
            return;
        }
        if (alvo.acao() == AcaoCombate.LOW_BLOCK
                && atacarAoAlcance(alvo, AcaoCombate.COLLARBONE_BREAKER)) return;
        if ((alvo.acao() == AcaoCombate.BLOCK || alvo.acao() == AcaoCombate.WALK_BACKWARD)
                && atacarAoAlcance(alvo, AcaoCombate.CROUCH_LK, AcaoCombate.CROUCH_MK)) return;
        if (!atacarAoAlcance(alvo, AcaoCombate.LP, AcaoCombate.MP, AcaoCombate.MK, AcaoCombate.CROUCH_MK)) {
            lutador().moverParaFrente();
        }
    }
}
