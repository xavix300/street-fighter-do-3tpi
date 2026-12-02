package pt.aepombal.tpi.ruinas.modelo;

import pt.aepombal.tpi.ruinas.componentes.ComportamentoOponente;
import pt.aepombal.tpi.ruinas.componentes.OponenteAgressivo;
import pt.aepombal.tpi.ruinas.componentes.OponenteDefensivo;
import pt.aepombal.tpi.ruinas.componentes.OponenteEquilibrado;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;

import java.util.function.BiFunction;

/** Níveis da CPU, com tempos em ticks de combate e uma probabilidade por ataque observado. */
public enum Dificuldade {
    NIVEL_0(34, 50,  0, OponenteEquilibrado::new),
    NIVEL_1(25, 42, 10, OponenteEquilibrado::new),
    NIVEL_2(20, 35, 20, OponenteEquilibrado::new),
    NIVEL_3(16, 29, 30, OponenteAgressivo::new),
    NIVEL_4(13, 24, 42, OponenteAgressivo::new),
    NIVEL_5(12, 20, 48, OponenteAgressivo::new),
    NIVEL_6(12, 16, 53, OponenteDefensivo::new),
    NIVEL_7(11, 14, 59, OponenteDefensivo::new),
    NIVEL_8(10, 11, 65, OponenteDefensivo::new);

    public static final Dificuldade INICIAL = NIVEL_4;
    private static final Dificuldade[] NIVEIS = values();

    private final int ticksReacao;
    private final int ticksDecisao;
    private final int chanceDefesa;
    private final BiFunction<GestorCombate, Dificuldade, ComportamentoOponente> criador;

    Dificuldade(int ticksReacao, int ticksDecisao, int chanceDefesa,
                BiFunction<GestorCombate, Dificuldade, ComportamentoOponente> criador) {
        this.ticksReacao = ticksReacao;
        this.ticksDecisao = ticksDecisao;
        this.chanceDefesa = chanceDefesa;
        this.criador = criador;
    }

    public ComportamentoOponente criarComportamento(GestorCombate gestor) {
        return criador.apply(gestor, this);
    }

    public static Dificuldade deNivel(int nivel) { return NIVEIS[nivel]; }
    public int nivel() { return ordinal(); }
    public int ticksReacao() { return ticksReacao; }
    public int ticksDecisao() { return ticksDecisao; }
    public int chanceDefesa() { return chanceDefesa; }
    public boolean leRepeticoes() { return nivel() >= 2; }
    public boolean puneGolpesIsolados() { return nivel() >= 4; }
    public boolean usaAntiAir() { return nivel() >= 5; }

    /** Aumenta a dificuldade após uma vitória do jogador. */
    public Dificuldade seguinte() {
        return deNivel(Math.min(nivel() + 1, NIVEL_8.nivel()));
    }
}
