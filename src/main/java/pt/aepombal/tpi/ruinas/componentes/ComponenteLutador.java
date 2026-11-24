package pt.aepombal.tpi.ruinas.componentes;

import com.almasb.fxgl.entity.component.Component;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Caixa;
import pt.aepombal.tpi.ruinas.modelo.CaixaFrame;
import pt.aepombal.tpi.ruinas.modelo.DefinicaoAnimacao;
import pt.aepombal.tpi.ruinas.modelo.FrameCombate;
import pt.aepombal.tpi.ruinas.modelo.FaseAtaque;
import pt.aepombal.tpi.ruinas.modelo.TipoAcerto;
import pt.aepombal.tpi.ruinas.modelo.LadoLutador;
import pt.aepombal.tpi.ruinas.modelo.ResultadoImpacto;
import pt.aepombal.tpi.ruinas.modelo.RegraDefesa;
import pt.aepombal.tpi.ruinas.modelo.SaltoLutador;
import pt.aepombal.tpi.ruinas.modelo.TipoCaixa;
import pt.aepombal.tpi.ruinas.modelo.TemposRyu;
import pt.aepombal.tpi.ruinas.modelo.MovimentoRyu;
import pt.aepombal.tpi.ruinas.modelo.Personagem;

import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

import static com.almasb.fxgl.dsl.FXGL.getAppWidth;

// [IA] Componente de luta que aplica os frames, movimento, bloqueio e dano de um lutador.
/**
 * Estado e comportamento comum a qualquer lutador.
 * As caixas usadas em cada atualização vêm sempre do frame lógico atual.
 */
public final class ComponenteLutador extends Component {

    // Altura visual de cerca de 250 px, proporcional à oficina de 960 × 560.
    public static final double ESCALA = 2.5;
    public static final int VIDA_MAXIMA = 10_000;
    public static final double LARGURA = 64 * ESCALA;
    public static final double ALTURA = 108 * ESCALA;
    public static final double CHAO_Y = 502 - ALTURA;
    // A apresentação, as hitboxes e a recuperação partilham o mesmo relógio.
    private static final int ESCALA_TEMPO_ATAQUE = 3;
    private static final double GUARDA_MAXIMA = 100;
    private static final double RECUPERACAO_GUARDA_POR_SEGUNDO = 18;
    private static final double ATRASO_RECUPERACAO_GUARDA = 1.25;
    private static final int STUN_QUEBRA_GUARDA = 54;
    private static final double JANELA_BUFFER_ATAQUE = 7.0 / 60.0;

    private final LadoLutador lado;
    private final GestorCombate gestor;
    private final Map<AcaoCombate, DefinicaoAnimacao> animacoes;
    private final VistaLutador vista;

    private int vida = VIDA_MAXIMA;
    private double guarda = GUARDA_MAXIMA;
    private int guardaPublicada = (int) GUARDA_MAXIMA;
    private AcaoCombate acao = AcaoCombate.IDLE;
    private int indiceFrame;
    private double tempoNoFrame;
    private double tempoVisualFrames;
    private double tempoStun;
    private double tempoHitstop;
    private double atrasoRecuperacaoGuarda;
    private double tempoRecuo;
    private double velocidadeRecuo;
    private double tempoBufferAtaque;
    private int framesRecuperacaoExtra;
    private boolean recuperacaoExtraSemContacto;
    private final SaltoLutador salto = new SaltoLutador();
    private int movimento;
    private int movimentoRelativo;
    private int orientacaoAtual;
    private boolean movimentoRelativoAoOponente;
    private boolean baixoPremido;
    private boolean acertoRegistado;
    private final Set<String> golpesRegistados = new HashSet<>();
    private boolean ataqueAereoTeveContacto;
    private AcaoCombate ataquePendente;
    private boolean passoAtivo;

    public ComponenteLutador(LadoLutador lado, GestorCombate gestor,
                              Map<AcaoCombate, DefinicaoAnimacao> animacoes, VistaLutador vista) {
        this.lado = lado;
        this.gestor = gestor;
        this.animacoes = animacoes;
        this.vista = vista;
        this.orientacaoAtual = lado.orientacao();
    }

    public Personagem personagem() { return vista.personagem(); }

    /** Troca só o aspeto: preserva vida, ação, stun, posição e relógio da ronda. */
    public void trocarPersonagem(Personagem personagem) {
        vista.definirPersonagem(personagem);
        atualizarVista();
    }

    /** Começa a andar na direção do adversário. */
    public void moverParaFrente() {
        iniciarMovimento(1);
    }

    /** Começa a andar na direção oposta ao adversário. */
    public void moverParaTras() {
        iniciarMovimento(-1);
    }

    /** Move numa direção fixa do ecrã: -1 para a esquerda, +1 para a direita. */
    public void moverHorizontal(int direcaoMundo) {
        movimentoRelativoAoOponente = false;
        movimento = Integer.signum(direcaoMundo);
        movimentoRelativo = movimento * orientacaoAtual;
        resolverComandosMantidos();
    }

    /** Pára o movimento horizontal quando não está em ataque ou stun. */
    public void parar() {
        movimento = 0;
        movimentoRelativo = 0;
        resolverComandosMantidos();
    }

    /** Inicia um salto neutro ou diagonal se o lutador estiver no chão e livre para agir. */
    public void saltar(int direcaoHorizontal) {
        if (podeControlar() && salto.noChao()) {
            salto.iniciar(direcaoHorizontal);
            mudarAcao(salto.acao());
        }
    }

    /** Baixo só defende quando combinado com a direção oposta ao adversário. */
    public void definirBaixo(boolean premido) {
        baixoPremido = premido;
        resolverComandosMantidos();
    }

    public void provocar() {
        if (podeControlar() && salto.noChao()) mudarAcao(AcaoCombate.TAUNT);
    }

    public void celebrarVitoria() {
        tempoHitstop = 0;
        tempoStun = 0;
        mudarAcao(AcaoCombate.VICTORY);
    }

    /** Guarda o ataque durante sete frames e executa-o assim que ficar permitido. */
    public void atacar(AcaoCombate novoAtaque) {
        if (novoAtaque.eAtaque() && vida > 0) {
            if (!salto.noChao() && salto.ataqueUsado()) return;
            ataquePendente = salto.noChao()
                    ? novoAtaque.selecionarAtaque(baixoPremido, movimentoRelativo)
                    : novoAtaque.aereo();
            tempoBufferAtaque = JANELA_BUFFER_ATAQUE;
            tentarExecutarAtaquePendente();
        }
    }

    /** Devolve o lado deste lutador. */
    public LadoLutador lado() {
        return lado;
    }

    /** Devolve a vida restante. */
    public int vida() {
        return vida;
    }

    /** Devolve a resistência de guarda visível, entre 0 e 100. */
    public int guarda() {
        return (int) Math.ceil(guarda);
    }

    /** Devolve a ação que está a ser apresentada neste instante. */
    public AcaoCombate acao() {
        return acao;
    }

    /** Devolve o frame lógico que está ativo neste momento. */
    public FrameCombate frameAtual() {
        return animacaoAtual().frame(indiceFrame);
    }

    /** Indica se uma hitbox ofensiva desta ação já acertou no adversário. */
    public boolean acertoRegistado() {
        return acertoRegistado;
    }

    /** Impede que a mesma animação de ataque cause dano mais do que uma vez. */
    public void registarAcerto() {
        acertoRegistado = true;
        if (acao.eAtaqueAereo()) ataqueAereoTeveContacto = true;
    }

    /** Grupos temporais distintos permitem dois impactos sem repetir cada hitbox por frame. */
    public boolean podeAcertar(CaixaFrame caixa) {
        return acao == AcaoCombate.AXE_KICK
                ? !golpesRegistados.contains(caixa.identificador()) : !acertoRegistado;
    }

    public void registarAcerto(CaixaFrame caixa) {
        golpesRegistados.add(caixa.identificador());
        registarAcerto();
    }

    /** Converte as caixas relativas deste frame para coordenadas do mundo. */
    public List<CaixaFrame> caixasNoMundo(TipoCaixa tipo) {
        return frameAtual().caixasDoTipo(tipo).stream().map(this::transformar).toList();
    }

    /** Testa se o bloqueio atual defende corretamente o golpe recebido. */
    public boolean bloqueia(AcaoCombate ataque) {
        return framesRecuperacaoExtra == 0 && RegraDefesa.bloqueia(acao, ataque, movimentoRelativo < 0,
                baixoPremido, salto.noChao(), guarda > 0);
    }

    /** Classifica o estado antes de receber dano, pois o impacto muda a ação para HIT. */
    public TipoAcerto tipoAcertoRecebido(boolean bloqueado) {
        if (framesRecuperacaoExtra > 0 && tempoStun == 0) {
            return TipoAcerto.classificar(FaseAtaque.RECUPERACAO, bloqueado,
                    recuperacaoExtraSemContacto);
        }
        return TipoAcerto.classificar(animacaoAtual().faseAtaque(indiceFrame),
                bloqueado, !acertoRegistado);
    }

    /** Aplica um impacto, usando stun de bloqueio quando a defesa foi correta. */
    public ResultadoImpacto receberImpacto(CaixaFrame hitbox, boolean bloqueado,
                                            TipoAcerto tipoAcerto) {
        salto.interromperPreparacao();
        framesRecuperacaoExtra = 0;
        recuperacaoExtraSemContacto = false;
        if (bloqueado) {
            // Guarda continua em 0–100, independentemente da escala da vida/dano.
            double danoNaEscalaDaGuarda = hitbox.dano() * 100.0 / VIDA_MAXIMA;
            guarda = Math.max(0, guarda - Math.max(8, danoNaEscalaDaGuarda * 0.6));
            atrasoRecuperacaoGuarda = ATRASO_RECUPERACAO_GUARDA;
            publicarGuarda();

            if (guarda == 0) {
                tempoStun = STUN_QUEBRA_GUARDA / 60.0;
                atrasoRecuperacaoGuarda = 2.0;
                mudarAcao(AcaoCombate.HIT);
                return new ResultadoImpacto(false, true, STUN_QUEBRA_GUARDA, 0, TipoAcerto.NORMAL);
            }

            int blockStun = hitbox.blockStun();
            tempoStun = blockStun / 60.0;
            mudarAcao(acao == AcaoCombate.LOW_BLOCK ? AcaoCombate.LOW_BLOCK : AcaoCombate.BLOCK);
            return new ResultadoImpacto(true, false, blockStun, 0, TipoAcerto.NORMAL);
        }

        int hitStun = tipoAcerto.stun(hitbox.hitStun());
        tempoStun = hitStun / 60.0;
        atrasoRecuperacaoGuarda = Math.max(atrasoRecuperacaoGuarda, 0.6);
        int danoEfetivo = tipoAcerto.dano(hitbox.dano());
        int vidaAnterior = vida;
        vida = Math.max(0, vida - danoEfetivo);
        danoEfetivo = vidaAnterior - vida;
        mudarAcao(vida == 0 ? AcaoCombate.KNOCKOUT : AcaoCombate.HIT);
        gestor.atualizarVida(this);
        return new ResultadoImpacto(false, false, hitStun, danoEfetivo, tipoAcerto);
    }

    /** Frames que faltam até o atacante recuperar e voltar a poder agir. */
    public int framesRecuperacaoRestantes() {
        if (!acao.eAtaque()) {
            return 0;
        }
        double restantes = Math.max(0, duracaoAtualFrames() - tempoNoFrame * 60.0);
        for (int i = indiceFrame + 1; i < animacaoAtual().frames().size(); i++) {
            restantes += animacaoAtual().frames().get(i).duracaoFrames() * ESCALA_TEMPO_ATAQUE;
        }
        // A vantagem oficial conta a partir do fim do frame em que ocorre o contacto.
        return Math.max(0, (int) Math.ceil(restantes - 1e-8) - 1);
    }

    /** Indica se um novo golpe pode continuar o combo atual. */
    public boolean estaEmHitstun() {
        return tempoStun > 0 && acao == AcaoCombate.HIT;
    }

    /** Congela animação, movimento e stun durante o impacto. */
    public void aplicarHitstop(int frames) {
        tempoHitstop = Math.max(tempoHitstop, frames / 60.0);
    }

    /** Aplica deslocamento residual depois de um acerto ou bloqueio. */
    public void aplicarRecuo(double velocidade, int frames) {
        velocidadeRecuo += velocidade;
        tempoRecuo = Math.max(tempoRecuo, frames / 60.0);
    }

    /** Move o lutador uma pequena distância sem ultrapassar os limites da arena. */
    public void empurrar(double distancia) {
        double novoX = Math.clamp(entity.getX() + distancia, 12, getAppWidth() - LARGURA - 12);
        entity.setX(novoX);
    }

    /** Chamado apenas pelo relógio comum do gestor, nunca pelo update independente da entidade. */
    public void atualizarPasso(double tpf) {
        passoAtivo = false;
        if (!gestor.rondaAtiva()) {
            if (acao == AcaoCombate.VICTORY) atualizarFrame(tpf);
            return;
        }
        atualizarOrientacao();
        if (tempoHitstop > 0) {
            tempoHitstop = Math.max(0, tempoHitstop - tpf);
            return;
        }
        passoAtivo = true;
        atualizarStun(tpf);
        framesRecuperacaoExtra = Math.max(0, framesRecuperacaoExtra - 1);
        atualizarGuarda(tpf);
        atualizarSalto(tpf);
        atualizarBufferAtaque(tpf);
        resolverComandosMantidos();
        atualizarRecuo(tpf);
        atualizarMovimento(tpf);
    }

    public boolean passoAtivo() { return passoAtivo; }

    /** Conta o frame só depois do teste de contacto, para um LP 4f não acertar no frame 3. */
    public void terminarPasso(double tpf) {
        if (passoAtivo && tempoHitstop == 0) atualizarFrame(tpf);
    }

    private void iniciarMovimento(int direcaoRelativa) {
        movimentoRelativoAoOponente = true;
        movimentoRelativo = Integer.signum(direcaoRelativa);
        movimento = movimentoRelativo * orientacaoAtual;
        resolverComandosMantidos();
    }

    private void atualizarStun(double tpf) {
        if (tempoStun > 0) {
            tempoStun = Math.max(0, tempoStun - tpf);
            if (tempoStun == 0 && vida > 0 && acao == AcaoCombate.HIT) {
                mudarAcao(acaoParaMovimento());
            } else if (tempoStun == 0 && movimentoRelativoAoOponente) {
                movimento = movimentoRelativo * orientacaoAtual;
            }
            if (tempoStun == 0 && acao == AcaoCombate.LOW_BLOCK) atualizarVista();
        }
    }

    private void atualizarBufferAtaque(double tpf) {
        if (ataquePendente == null) {
            return;
        }
        tentarExecutarAtaquePendente();
        if (ataquePendente != null) {
            tempoBufferAtaque = Math.max(0, tempoBufferAtaque - tpf);
            if (tempoBufferAtaque == 0) {
                ataquePendente = null;
            }
        }
    }

    private void tentarExecutarAtaquePendente() {
        if (ataquePendente == null || tempoHitstop > 0) {
            return;
        }
        if (salto.noChao() && ataquePendente.eAtaqueAereo()) {
            ataquePendente = null;
            return;
        }
        if (!salto.noChao()) {
            if (salto.aPreparar()) return;
            if (salto.ataqueUsado()) return;
            ataquePendente = ataquePendente.aereo();
        }
        boolean ataqueNormal = podeControlar();
        boolean cancelamento = podeCancelarPara(ataquePendente);
        if (ataqueNormal || cancelamento) {
            if (!salto.noChao() && !salto.consumirAtaque()) return;
            AcaoCombate ataque = ataquePendente;
            ataquePendente = null;
            tempoBufferAtaque = 0;
            mudarAcao(ataque);
        }
    }

    private boolean podeCancelarPara(AcaoCombate proximoAtaque) {
        // SF6 não permite a cadeia universal leve -> médio -> forte do protótipo.
        boolean rapidCancel = acao == AcaoCombate.LP || acao == AcaoCombate.CROUCH_LP
                || acao == AcaoCombate.CROUCH_LK;
        return salto.noChao() && rapidCancel && acertoRegistado
                && proximoAtaque.nivelForca() == 1;
    }

    private void resolverComandosMantidos() {
        if (!podeControlar() || !salto.noChao()) {
            return;
        }
        AcaoCombate pretendida = acaoParaMovimento();
        if (acao != pretendida) {
            mudarAcao(pretendida);
        }
    }

    private void atualizarRecuo(double tpf) {
        if (tempoRecuo <= 0) {
            velocidadeRecuo = 0;
            return;
        }
        empurrar(velocidadeRecuo * tpf);
        velocidadeRecuo *= Math.pow(0.08, tpf);
        tempoRecuo = Math.max(0, tempoRecuo - tpf);
    }

    private void atualizarOrientacao() {
        // O salto e o golpe já iniciados não mudam de lado a meio de um cross-up.
        if (!salto.noChao() || acao.eAtaque()) return;
        ComponenteLutador oponente = gestor.oponenteDe(this);
        if (oponente == null) {
            return;
        }
        double centro = entity.getX() + LARGURA / 2;
        double centroOponente = oponente.getEntity().getX() + LARGURA / 2;
        int novaOrientacao = centroOponente >= centro ? 1 : -1;
        if (novaOrientacao != orientacaoAtual) {
            orientacaoAtual = novaOrientacao;
            if (movimentoRelativoAoOponente) {
                movimento = movimentoRelativo * orientacaoAtual;
            } else {
                movimentoRelativo = movimento * orientacaoAtual;
            }
            vista.olharPara(orientacaoAtual);
            atualizarVista();
            if (salto.noChao() && tempoStun == 0
                    && (acao == AcaoCombate.WALK_FORWARD || acao == AcaoCombate.WALK_BACKWARD)) {
                AcaoCombate novaAcao = acaoParaMovimento();
                if (novaAcao != acao) {
                    mudarAcao(novaAcao);
                }
            }
        }
    }

    private void atualizarGuarda(double tpf) {
        if (atrasoRecuperacaoGuarda > 0) {
            atrasoRecuperacaoGuarda = Math.max(0, atrasoRecuperacaoGuarda - tpf);
            return;
        }
        if (guarda < GUARDA_MAXIMA && tempoStun == 0 && !estaADefender()) {
            guarda = Math.min(GUARDA_MAXIMA, guarda + RECUPERACAO_GUARDA_POR_SEGUNDO * tpf);
            publicarGuarda();
        }
    }

    private void publicarGuarda() {
        int valor = guarda();
        if (valor != guardaPublicada) {
            guardaPublicada = valor;
            gestor.atualizarGuarda(this);
        }
    }

    private boolean estaADefender() {
        return acao == AcaoCombate.BLOCK || acao == AcaoCombate.LOW_BLOCK
                || acao == AcaoCombate.WALK_BACKWARD;
    }

    private void atualizarSalto(double tpf) {
        if (!salto.noChao()) {
            salto.atualizar(tpf);
            if (salto.deslocamentoHorizontal() != 0) empurrar(salto.deslocamentoHorizontal());
            entity.setY(CHAO_Y + salto.altura());
            if (salto.noChao()) {
                if (salto.ataqueUsado()) {
                     framesRecuperacaoExtra = MovimentoRyu.RECUPERACAO_AEREO;
                    recuperacaoExtraSemContacto = !ataqueAereoTeveContacto;
                }
                if (ataquePendente != null && ataquePendente.eAtaqueAereo()) ataquePendente = null;
                if (acao.eSalto() || acao.eAtaqueAereo()) {
                    mudarAcao(acaoParaMovimento());
                }
            }
        }
    }

    private void atualizarMovimento(double tpf) {
        if (salto.noChao() && movimento != 0 && podeControlar()
                && (acao == AcaoCombate.WALK_FORWARD || acao == AcaoCombate.WALK_BACKWARD)) {
            empurrar(movimento * MovimentoRyu.velocidadeAndar(movimentoRelativo > 0) * tpf);
        }
    }

    private void atualizarFrame(double tpf) {
        tempoVisualFrames += tpf * 60;
        if (acao.eSalto()) {
            indiceFrame = salto.indiceFrame(animacaoAtual().frames().size());
            atualizarVista();
            return;
        }
        tempoNoFrame += tpf;
        double duracao = duracaoAtualFrames() / 60.0;
        while (tempoNoFrame >= duracao) {
            tempoNoFrame -= duracao;
            avancarFrame();
            duracao = duracaoAtualFrames() / 60.0;
        }
        // As poses intermédias avançam mesmo quando o frame lógico ainda não mudou.
        atualizarVista();
    }

    private int duracaoAtualFrames() {
        return frameAtual().duracaoFrames() * (acao.eAtaque() ? ESCALA_TEMPO_ATAQUE : 1);
    }

    private void avancarFrame() {
        if (indiceFrame + 1 < animacaoAtual().frames().size()) {
            indiceFrame++;
            atualizarVista();
        } else if (acao.repete()) {
            indiceFrame = 0;
            atualizarVista();
        } else if (acao.eSalto()) {
            indiceFrame = animacaoAtual().frames().size() - 1;
        } else if (acao != AcaoCombate.KNOCKOUT && acao != AcaoCombate.HIT
                 && acao != AcaoCombate.VICTORY) {
            if (acao.eAtaque() && !acao.eAtaqueAereo() && !acertoRegistado) {
                framesRecuperacaoExtra = TemposRyu.de(acao).extraFalha();
                recuperacaoExtraSemContacto = framesRecuperacaoExtra > 0;
            }
            mudarAcao(acaoParaMovimento());
        }
    }

    private boolean podeControlar() {
        return gestor.rondaAtiva() && vida > 0 && tempoStun == 0 && tempoHitstop == 0
                && !salto.aPreparar()
                && framesRecuperacaoExtra == 0
                && !acao.eAtaque()
                && acao != AcaoCombate.HIT && acao != AcaoCombate.KNOCKOUT
                && acao != AcaoCombate.TAUNT;
    }

    private void mudarAcao(AcaoCombate novaAcao) {
        if (!animacoes.containsKey(novaAcao)) {
            throw new IllegalStateException("Faltam frames para " + novaAcao);
        }
        if (novaAcao.eAtaqueAereo()) ataqueAereoTeveContacto = false;
        // As sequências de postura começam de pé. Quem já está em baixo entra na pose sustentada.
        boolean manterAgachado = acao.eAgachado()
                && (novaAcao == AcaoCombate.CROUCH || novaAcao == AcaoCombate.LOW_BLOCK);
        acao = novaAcao;
        indiceFrame = novaAcao.eSalto() ? salto.indiceFrame(animacoes.get(novaAcao).frames().size()) : 0;
        tempoNoFrame = 0;
        tempoVisualFrames = manterAgachado
                ? animacaoAtual().frames().stream().mapToInt(FrameCombate::duracaoFrames).sum() : 0;
        acertoRegistado = false;
        golpesRegistados.clear();
        String rotulo = gestor.rotuloAcao(novaAcao);
        atualizarVista();
        gestor.atualizarAcao(this, rotulo);
    }

    private void atualizarVista() {
        if (acao.eAtaque()) {
            vista.mostrarAtaque(animacaoAtual(), indiceFrame,
                    tempoNoFrame * 60.0 / ESCALA_TEMPO_ATAQUE);
        } else {
            vista.mostrarMovimento(animacaoAtual(), indiceFrame, tempoVisualFrames);
        }
        vista.inclinarSalto(acao == AcaoCombate.JUMP_SIDE ? -8 * salto.direcao() : 0);
    }

    private AcaoCombate acaoParaMovimento() {
        if (!salto.noChao()) return salto.acao();
        if (baixoPremido) {
            return movimentoRelativo < 0 ? AcaoCombate.LOW_BLOCK : AcaoCombate.CROUCH;
        }
        if (movimentoRelativo == 0) {
            return AcaoCombate.IDLE;
        }
        return movimentoRelativo > 0
                ? AcaoCombate.WALK_FORWARD : AcaoCombate.WALK_BACKWARD;
    }

    private DefinicaoAnimacao animacaoAtual() {
        DefinicaoAnimacao animacao = animacoes.get(acao);
        if (animacao == null) {
            throw new IllegalStateException("Ação sem definição: " + acao);
        }
        return animacao;
    }

    private CaixaFrame transformar(CaixaFrame caixaFrame) {
        Caixa original = caixaFrame.caixa();
        Caixa ampliada = new Caixa(original.x() * ESCALA, original.y() * ESCALA,
                original.largura() * ESCALA, original.altura() * ESCALA);
        Caixa local = orientacaoAtual == 1 ? ampliada : ampliada.espelhada(LARGURA);
        return new CaixaFrame(caixaFrame.tipo(), caixaFrame.identificador(),
                local.noMundo(entity.getX(), entity.getY()), caixaFrame.dano(),
                caixaFrame.hitStun(), caixaFrame.blockStun());
    }
}
