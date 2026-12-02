package pt.aepombal.tpi.ruinas.componentes;

import com.almasb.fxgl.entity.component.Component;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Dificuldade;
import pt.aepombal.tpi.ruinas.modelo.FaseAtaque;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Observa a luta a 60 Hz e delega a pressão em neutro a cada estilo. */
public abstract class ComportamentoOponente extends Component {

    private static final int TICKS_MEMORIA = 90;
    private static final double DISTANCIA_REACAO = 245;
    private static final int JANELA_ANTI_AIR = 22;
    private static final int ATRASO_ANTI_AIR = 6;
    private static final int ATRASO_PUNICAO = 2;
    private static final int BONUS_DEFESA_REPETICAO = 18;
    private static final int ANTECIPACAO_REPETICAO = 2;
    private static final List<AcaoCombate> GOLPES_PUNICAO = List.of(
            AcaoCombate.LP, AcaoCombate.MP, AcaoCombate.MK, AcaoCombate.CROUCH_LK,
            AcaoCombate.CROUCH_MP, AcaoCombate.CROUCH_MK);
    private static final List<AcaoCombate> GOLPES_ANTI_AIR = List.of(
            AcaoCombate.HP, AcaoCombate.HK, AcaoCombate.CROUCH_HP);

    protected final GestorCombate gestor;
    private final Dificuldade dificuldade;
    private int ticksAteDecisao;
    private AcaoCombate ultimoAtaque;
    private AcaoCombate acaoObservada;
    private AcaoCombate ultimoAtaqueObservado;
    private int ticksObservados;
    private int ticksDaAcaoObservada;
    private int ticksSemAtaque;
    private int ticksNoAr;
    private int ticksEmRecuperacao;
    private boolean ataqueRepetido;
    private boolean vaiDefender;
    private boolean defesaReativa;
    private boolean respondeuAoGolpe;
    private boolean respondeuAoSalto;

    protected ComportamentoOponente(GestorCombate gestor, Dificuldade dificuldade) {
        this.gestor = gestor;
        this.dificuldade = dificuldade;
    }

    public final int nivel() { return dificuldade.nivel(); }

    public final void atualizarPasso() {
        var cpu = lutador();
        var alvo = gestor.oponenteDe(cpu);
        if (alvo == null) return;
        observar(alvo);
        if (!cpu.podeAgirNoChao() || reagir(cpu, alvo)) return;
        if (alvo.estaNoAr()) {
            cpu.parar();
            return;
        }
        if (ticksAteDecisao == 0) {
            decidir(alvo);
            ticksAteDecisao = dificuldade.ticksDecisao();
        }
        ticksAteDecisao--;
    }

    private void observar(ComponenteLutador alvo) {
        AcaoCombate acao = alvo.acao();
        int ticksDaAcao = alvo.ticksNaAcao();
        if (acao != acaoObservada || ticksDaAcao < ticksDaAcaoObservada) {
            acaoObservada = acao;
            ticksObservados = 0;
            if (acao.eAtaque()) {
                ataqueRepetido = dificuldade.leRepeticoes() && acao == ultimoAtaqueObservado;
                ultimoAtaqueObservado = acao;
                respondeuAoGolpe = false;
                int chanceDefesa = dificuldade.chanceDefesa()
                        + (ataqueRepetido ? BONUS_DEFESA_REPETICAO : 0);
                vaiDefender = ThreadLocalRandom.current().nextInt(100) < chanceDefesa;
            }
        }
        ticksDaAcaoObservada = ticksDaAcao;
        ticksObservados++;
        ticksEmRecuperacao = alvo.emRecuperacaoVulneravel() ? ticksEmRecuperacao + 1 : 0;
        if (acao.eAtaque()) {
            ticksSemAtaque = 0;
        } else if (ultimoAtaqueObservado != null && ++ticksSemAtaque >= TICKS_MEMORIA) {
            ultimoAtaqueObservado = null;
        }
        if (alvo.estaNoAr()) {
            ticksNoAr++;
        } else {
            ticksNoAr = 0;
            respondeuAoSalto = false;
        }
    }

    private boolean reagir(ComponenteLutador cpu, ComponenteLutador alvo) {
        if (distancia() <= DISTANCIA_REACAO) {
            if (dificuldade.usaAntiAir() && !respondeuAoSalto
                    && ticksNoAr >= dificuldade.ticksReacao() + ATRASO_ANTI_AIR
                    && atacarMaisRapido(cpu, alvo, GOLPES_ANTI_AIR, JANELA_ANTI_AIR)) {
                respondeuAoSalto = true;
                return true;
            }
            FaseAtaque fase = alvo.faseAtaqueAtual();
            int reacaoDefesa = dificuldade.ticksReacao() - (ataqueRepetido ? ANTECIPACAO_REPETICAO : 0);
            if (vaiDefender && ticksObservados >= reacaoDefesa
                    && (fase == FaseAtaque.PREPARACAO || fase == FaseAtaque.ATIVA)) {
                defesaReativa = true;
                cpu.definirBaixo(alvo.acao().exigeBloqueioBaixo());
                cpu.moverParaTras();
                return true;
            }
            terminarDefesaReativa();
            if (!respondeuAoGolpe && (ataqueRepetido || dificuldade.puneGolpesIsolados())
                    && ticksEmRecuperacao >= dificuldade.ticksReacao() / 2 + ATRASO_PUNICAO
                    && atacarMaisRapido(cpu, alvo, GOLPES_PUNICAO, alvo.framesRecuperacaoRestantes() + 1)) {
                respondeuAoGolpe = true;
                return true;
            }
        } else {
            terminarDefesaReativa();
        }
        return false;
    }

    private boolean atacarMaisRapido(ComponenteLutador cpu, ComponenteLutador alvo,
                                     List<AcaoCombate> candidatos, int janela) {
        AcaoCombate golpe = null;
        for (AcaoCombate candidato : candidatos) {
            int inicio = cpu.preverContacto(candidato, alvo, janela);
            if (inicio <= janela) {
                golpe = candidato;
                janela = inicio - 1;
            }
        }
        if (golpe == null) return false;
        atacar(golpe);
        return true;
    }

    private void atacar(AcaoCombate golpe) {
        defesaReativa = false;
        ultimoAtaque = golpe;
        var cpu = lutador();
        cpu.parar();
        cpu.definirBaixo(golpe.eAgachado());
        cpu.atacar(golpe);
        cpu.definirBaixo(false);
    }

    private void terminarDefesaReativa() {
        if (!defesaReativa) return;
        defesaReativa = false;
        lutador().parar();
        lutador().definirBaixo(false);
    }

    /** Executa a decisão em neutro específica deste estilo. */
    protected abstract void decidir(ComponenteLutador alvo);

    /** Varia os golpes que podem chegar ao alvo na sua posição atual. */
    protected boolean atacarAoAlcance(ComponenteLutador alvo, AcaoCombate... opcoes) {
        if (distancia() > DISTANCIA_REACAO) return false;
        var cpu = lutador();
        var candidatos = new ArrayList<AcaoCombate>();
        for (AcaoCombate golpe : opcoes) {
            if (cpu.preverContacto(golpe, alvo, Integer.MAX_VALUE) < Integer.MAX_VALUE) candidatos.add(golpe);
        }
        if (candidatos.isEmpty()) return false;
        if (candidatos.size() > 1) candidatos.remove(ultimoAtaque);
        atacar(candidatos.get(ThreadLocalRandom.current().nextInt(candidatos.size())));
        return true;
    }

    protected double distancia() { return gestor.distanciaAteJogador(lutador()); }

    /** Devolve o componente do lutador que tem esta IA. */
    protected ComponenteLutador lutador() {
        return entity.getComponent(ComponenteLutador.class);
    }
}
