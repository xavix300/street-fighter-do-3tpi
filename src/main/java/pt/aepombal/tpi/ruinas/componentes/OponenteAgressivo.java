package pt.aepombal.tpi.ruinas.componentes;

import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Dificuldade;

/** IA que avança constantemente e prefere ataques pesados. */
public final class OponenteAgressivo extends ComportamentoOponente {

    public OponenteAgressivo(GestorCombate gestor, Dificuldade dificuldade) {
        super(gestor, dificuldade);
    }

    @Override
    protected void decidir(ComponenteLutador alvo) {
        if (!atacarAoAlcance(alvo, AcaoCombate.HP, AcaoCombate.HK, AcaoCombate.MP, AcaoCombate.MK,
                AcaoCombate.SOLAR_PLEXUS, AcaoCombate.CROUCH_MK)) {
            lutador().moverParaFrente();
        }
    }
}
