package pt.aepombal.tpi.ruinas.componentes;

import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Dificuldade;

/** Alterna pressão com pausas, deixando espaço para o jogador responder. */
public final class OponenteEquilibrado extends ComportamentoOponente {

    private boolean descansar;

    public OponenteEquilibrado(GestorCombate gestor, Dificuldade dificuldade) {
        super(gestor, dificuldade);
    }

    @Override
    protected void decidir(ComponenteLutador alvo) {
        if (descansar) {
            lutador().parar();
            descansar = false;
        } else if (atacarAoAlcance(alvo, AcaoCombate.LP, AcaoCombate.MP, AcaoCombate.HP,
                AcaoCombate.LK, AcaoCombate.MK, AcaoCombate.HK)) {
            descansar = true;
        } else {
            lutador().moverParaFrente();
        }
    }
}
