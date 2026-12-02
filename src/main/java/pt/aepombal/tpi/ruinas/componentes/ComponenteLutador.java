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
import pt.aepombal.tpi.ruinas.modelo.MovimentoRyu;
import pt.aepombal.tpi.ruinas.modelo.Personagem;
import pt.aepombal.tpi.ruinas.modelo.RepositorioFrames;

import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

import static com.almasb.fxgl.dsl.FXGL.getAppWidth;

// [IA] Componente de luta que aplica os frames, movimento, bloqueio e dano de um lutador.
/**
 * Estado e comportamento comum a qualquer lutador.
 * O relógio de combate seleciona as caixas e sincroniza a imagem do lutador.
 */
public final class ComponenteLutador extends Component {

    // Altura visual de cerca de 250 px, proporcional à oficina de 960 × 560.
    public static final double ESCALA = 2.5;
    public static final int VIDA_MAXIMA = 10_000;
    public static final double LARGURA = 64 * ESCALA;
    public static final double ALTURA = 108 * ESCALA;
    public static final double CHAO_Y = 502 - ALTURA;
    private static final double GUARDA_MAXIMA = 100;
    private static final double RECUPERACAO_GUARDA_POR_SEGUNDO = 18;
    private static final double ATRASO_RECUPERACAO_GUARDA = 1.25;
    private static final double MULTIPLICADOR_DANO_GUARDA = 1.7;
    private static final int STUN_QUEBRA_GUARDA = 54;
    private static final int JANELA_BUFFER_ATAQUE = 4;
    private static final int JANELA_CANCELAMENTO_LEVE = 4;
    private static final int RECUPERACAO_POR_NIVEL_DE_FORCA = 2;
    private static final int RECUPERACAO_ADICIONAL_AO_FALHAR = 2;

    private final LadoLutador lado;
    private final GestorCombate gestor;
    private Map<AcaoCombate, DefinicaoAnimacao> animacoes;
    private final VistaLutador vista;

    private int vida = VIDA_MAXIMA;
    private double guarda = GUARDA_MAXIMA;
    private int guardaPublicada = (int) GUARDA_MAXIMA;
    private AcaoCombate acao = AcaoCombate.IDLE;
    private int indiceFrame;
    private int framesNaPose;
    private int ticksNaAcao;
    private int framesStun;
    private int framesHitstop;
    private double atrasoRecuperacaoGuarda;
    private double tempoRecuo;
    private double velocidadeRecuo;
    private int framesBufferAtaque;
    private int framesCancelamento;
    private int framesRecuperacaoExtra;
    private boolean recuperacaoExtraSemContacto;
    private final SaltoLutador salto = new SaltoLutador();
    private int movimento;
    private int movimentoRelativo;
    private int orientacaoAtual;
    private boolean movimentoRelativoAoOponente;
    private boolean baixoPremido;
    private boolean acertoRegistado;
    private boolean acertoLimpoRegistado;
    private boolean efeitoGolpeEmitido;
    private boolean cancelamentoLeveUsado;
    private final Set<String> golpesRegistados = new HashSet<>();
    private boolean ataqueAereoTeveContacto;
    private AcaoCombate ataquePendente;
    private boolean passoAtivo;
    private double xAnterior, yAnterior;

    public ComponenteLutador(LadoLutador lado, GestorCombate gestor,
                              Map<AcaoCombate, DefinicaoAnimacao> animacoes, VistaLutador vista) {
        this.lado = lado;
        this.gestor = gestor;
        this.animacoes = animacoes;
        this.vista = vista;
        this.orientacaoAtual = lado.orientacao();
    }

    public Personagem personagem() { return vista.personagem(); }

    @Override
    public void onRemoved() {
        gestor.desregistar(lado, this);
    }

    /** Transfere o progresso da ação para a sequência do novo personagem. */
    public void trocarPersonagem(Personagem personagem) {
        if (personagem == personagem()) return;
        var anterior = animacaoAtual();
        animacoes = RepositorioFrames.combate(personagem);
        vista.definirPersonagem(personagem);
        var nova = animacaoAtual();
        if (acao.eAtaque() && anterior.frames().size() == nova.frames().size()
                && anterior.faseAtaque(indiceFrame) == nova.faseAtaque(indiceFrame)) {
            // Atlas com as mesmas fases pode dar durações diferentes à mesma pose.
            int duracaoAnterior = anterior.frame(indiceFrame).duracaoFrames();
            framesNaPose = framesNaPose * frameAtual().duracaoFrames() / duracaoAnterior;
            atualizarVista();
            return;
        }
        int decorrido = framesNaPose;
        for (int i = 0; i < indiceFrame; i++) decorrido += anterior.frame(i).duracaoFrames();
        int duracaoAnterior = anterior.frames().stream().mapToInt(FrameCombate::duracaoFrames).sum();
        int duracaoNova = nova.frames().stream().mapToInt(FrameCombate::duracaoFrames).sum();
        int ticks = (int) ((long) decorrido * duracaoNova / duracaoAnterior);
        indiceFrame = 0;
        while (indiceFrame + 1 < nova.frames().size() && ticks >= nova.frame(indiceFrame).duracaoFrames()) {
            ticks -= nova.frame(indiceFrame++).duracaoFrames();
        }
        framesNaPose = Math.min(ticks, nova.frame(indiceFrame).duracaoFrames() - 1);
        if (acao.eSalto()) indiceFrame = salto.indiceFrame(nova.frames().size());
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
        definirDirecao(direcaoMundo, baixoPremido);
    }

    /** Aplica a direção horizontal e vertical no mesmo instante. */
    public void definirDirecao(int direcaoMundo, boolean baixo) {
        baixoPremido = baixo;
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
        framesHitstop = 0;
        framesStun = 0;
        mudarAcao(AcaoCombate.VICTORY);
    }

    /** Aceita uma ordem nova quando o lutador está livre ou perto de poder executá-la. */
    public void atacar(AcaoCombate novoAtaque) {
        if (!personagem().permiteAtaque(novoAtaque) || vida <= 0 || !gestor.rondaAtiva()
                || ataquePendente != null || (!salto.noChao() && salto.ataqueUsado())) return;
        AcaoCombate ataque = salto.noChao()
                ? personagem().selecionarAtaque(novoAtaque, baixoPremido, movimentoRelativo)
                : novoAtaque.aereo();
        if (!podeGuardarAtaque(ataque)) return;
        ataquePendente = ataque;
        framesBufferAtaque = JANELA_BUFFER_ATAQUE;
        tentarExecutarAtaquePendente(false);
    }

    private boolean podeGuardarAtaque(AcaoCombate ataque) {
        if (framesRecuperacaoExtra > 0) {
            return salto.noChao() && framesRecuperacaoExtra <= JANELA_BUFFER_ATAQUE;
        }
        if (acao.eAtaque()) {
            return podeCancelarPara(ataque) || salto.noChao()
                    && faseAtaqueAtual() == FaseAtaque.RECUPERACAO
                    && framesRecuperacaoRestantes() < JANELA_BUFFER_ATAQUE;
        }
        return podeControlar() || (framesStun > 0 && framesStun <= JANELA_BUFFER_ATAQUE)
                || salto.aPreparar();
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

    int ticksNaAcao() { return ticksNaAcao; }

    /** Devolve o frame lógico que está ativo neste momento. */
    public FrameCombate frameAtual() {
        return animacaoAtual().frame(indiceFrame);
    }

    /** Indica se uma hitbox ofensiva desta ação já acertou no adversário. */
    public boolean acertoRegistado() {
        return acertoRegistado;
    }

    /** Grupos temporais distintos permitem dois impactos sem repetir cada hitbox por frame. */
    public boolean podeAcertar(CaixaFrame caixa) {
        return acao == AcaoCombate.AXE_KICK
                ? !golpesRegistados.contains(caixa.identificador()) : !acertoRegistado;
    }

    public void registarAcerto(CaixaFrame caixa) {
        registarAcerto(caixa, false);
    }

    public void registarAcerto(CaixaFrame caixa, boolean bloqueado) {
        golpesRegistados.add(caixa.identificador());
        acertoRegistado = true;
        if (!bloqueado) {
            acertoLimpoRegistado = true;
            framesCancelamento = JANELA_CANCELAMENTO_LEVE;
        }
        if (acao.eAtaqueAereo()) ataqueAereoTeveContacto = true;
    }

    /** Converte as caixas relativas deste frame para coordenadas do mundo. */
    public List<CaixaFrame> caixasNoMundo(TipoCaixa tipo) {
        if (tipo == TipoCaixa.HIT && framesRecuperacaoExtra > 0) return List.of();
        return frameAtual().caixasDoTipo(tipo).stream().map(this::transformar).toList();
    }

    /** Testa se o bloqueio atual defende corretamente o golpe recebido. */
    public boolean bloqueia(AcaoCombate ataque) {
        return framesRecuperacaoExtra == 0 && RegraDefesa.bloqueia(acao, ataque, movimentoRelativo < 0,
                baixoPremido, salto.noChao(), guarda > 0);
    }

    /** Classifica o estado antes de receber dano, pois o impacto muda a ação para HIT. */
    public TipoAcerto tipoAcertoRecebido(boolean bloqueado) {
        if (framesRecuperacaoExtra > 0 && framesStun == 0) {
            return TipoAcerto.classificar(FaseAtaque.RECUPERACAO, bloqueado,
                    recuperacaoExtraSemContacto);
        }
        return TipoAcerto.classificar(faseAtaqueAtual(), bloqueado, !acertoRegistado);
    }

    public FaseAtaque faseAtaqueAtual() {
        return acao.eAtaque() && framesRecuperacaoExtra > 0
                ? FaseAtaque.RECUPERACAO : animacaoAtual().faseAtaque(indiceFrame);
    }

    /** Aplica um impacto, usando stun de bloqueio quando a defesa foi correta. */
    public ResultadoImpacto receberImpacto(CaixaFrame hitbox, boolean bloqueado,
                                            TipoAcerto tipoAcerto) {
        salto.interromperPreparacao();
        framesRecuperacaoExtra = 0;
        recuperacaoExtraSemContacto = false;
        limparAtaquePendente();
        if (bloqueado) {
            // Guarda continua em 0–100, independentemente da escala da vida/dano.
            double danoNaEscalaDaGuarda = hitbox.dano() * 100.0 / VIDA_MAXIMA;
            double desgaste = Math.clamp(danoNaEscalaDaGuarda * MULTIPLICADOR_DANO_GUARDA, 4, 12);
            guarda = Math.max(0, guarda - desgaste);
            atrasoRecuperacaoGuarda = ATRASO_RECUPERACAO_GUARDA;
            publicarGuarda();

            if (guarda == 0) {
                framesStun = STUN_QUEBRA_GUARDA;
                atrasoRecuperacaoGuarda = 2.0;
                mudarAcao(AcaoCombate.HIT);
                return new ResultadoImpacto(false, true, STUN_QUEBRA_GUARDA, 0, TipoAcerto.NORMAL);
            }

            int blockStun = hitbox.blockStun();
            framesStun = blockStun;
            mudarAcao(acao == AcaoCombate.LOW_BLOCK ? AcaoCombate.LOW_BLOCK : AcaoCombate.BLOCK);
            return new ResultadoImpacto(true, false, blockStun, 0, TipoAcerto.NORMAL);
        }

        int hitStun = tipoAcerto.stun(hitbox.hitStun());
        framesStun = hitStun;
        atrasoRecuperacaoGuarda = Math.max(atrasoRecuperacaoGuarda, 0.6);
        int danoEfetivo = tipoAcerto.dano(hitbox.dano());
        int vidaAnterior = vida;
        vida = Math.max(0, vida - danoEfetivo);
        danoEfetivo = vidaAnterior - vida;
        mudarAcao(vida == 0 ? AcaoCombate.KNOCKOUT : AcaoCombate.HIT);
        gestor.atualizarVida(this);
        return new ResultadoImpacto(false, false, hitStun, danoEfetivo, tipoAcerto);
    }

    /** Frames de recuperação restantes depois do tick em curso. */
    public int framesRecuperacaoRestantes() {
        if (framesRecuperacaoExtra > 0) return framesRecuperacaoExtra - 1;
        if (!acao.eAtaque()) {
            return 0;
        }
        int restantes = frameAtual().duracaoFrames() - framesNaPose;
        for (int i = indiceFrame + 1; i < animacaoAtual().frames().size(); i++) {
            restantes += animacaoAtual().frame(i).duracaoFrames();
        }
        // A vantagem oficial conta a partir do fim do frame em que ocorre o contacto.
        return Math.max(0, restantes - 1)
                + (emRecuperacaoVulneravel() ? penalizacaoDeRecuperacao() : 0);
    }

    public int framesRecuperacaoAposContacto(boolean bloqueado) {
        if (acao.eAtaqueAereo()) {
            return salto.ticksAteAterrar() + MovimentoRyu.RECUPERACAO_AEREO;
        }
        return framesRecuperacaoRestantes()
                + (bloqueado && !acertoLimpoRegistado ? penalizacaoDeGuarda() : 0);
    }

    private int penalizacaoDeGuarda() {
        return acao.eAtaqueAereo() ? 0 : RECUPERACAO_POR_NIVEL_DE_FORCA * acao.nivelForca();
    }

    private int penalizacaoDeRecuperacao() {
        return penalizacaoDeGuarda() + (acertoRegistado ? 0 : RECUPERACAO_ADICIONAL_AO_FALHAR);
    }

    public boolean emRecuperacaoVulneravel() {
        return acao.eAtaque() && !acao.eAtaqueAereo() && !acertoLimpoRegistado
                && faseAtaqueAtual() == FaseAtaque.RECUPERACAO;
    }

    public boolean podeAgirNoChao() {
        return salto.noChao() && podeControlar();
    }

    public boolean estaNoAr() { return salto.noAr(); }

    /** Estima o primeiro contacto a partir da pose do alvo e da trajetória de salto em curso. */
    int preverContacto(AcaoCombate ataque, ComponenteLutador alvo, int limiteTicks) {
        var vulneraveis = alvo.caixasNoMundo(TipoCaixa.HURT);
        int ticks = 1;
        for (var pose : animacoes.get(ataque).frames()) {
            if (ticks > limiteTicks) break;
            if (pose.temHitbox()) {
                var ofensivas = pose.caixasDoTipo(TipoCaixa.HIT).stream().map(this::transformar).toList();
                for (int t = ticks; t <= limiteTicks && t < ticks + pose.duracaoFrames(); t++) {
                    double dx = alvo.salto.deslocamentoHorizontalEm(t);
                    double dy = alvo.salto.deslocamentoVerticalEm(t);
                    for (var zona : vulneraveis) {
                        Caixa prevista = zona.caixa().noMundo(dx, dy);
                        if (ofensivas.stream().anyMatch(golpe -> golpe.caixa().interceta(prevista))) return t;
                    }
                    // No chão, a posição prevista é constante durante a pose.
                    if (alvo.salto.noChao()) break;
                }
            }
            ticks += pose.duracaoFrames();
        }
        return Integer.MAX_VALUE;
    }

    /** Indica se um novo golpe pode continuar o combo atual. */
    public boolean estaEmHitstun() {
        return framesStun > 0 && acao == AcaoCombate.HIT;
    }

    /** Congela animação, movimento e stun durante o impacto. */
    public void aplicarHitstop(int frames) {
        framesHitstop = Math.max(framesHitstop, frames);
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

    public void sincronizarPosicao() {
        xAnterior = entity.getX();
        yAnterior = entity.getY();
    }

    public void apresentarPosicao(double progresso, boolean mostrarCaixas) {
        double atraso = mostrarCaixas || framesHitstop > 0 ? 0 : 1 - progresso;
        vista.setTranslateX((xAnterior - entity.getX()) * atraso);
        vista.setTranslateY((yAnterior - entity.getY()) * atraso);
        double parcial = mostrarCaixas || framesHitstop > 0 ? 0 : progresso;
        int quantidade = animacaoAtual().frames().size();
        double fracao = (framesNaPose + parcial) / frameAtual().duracaoFrames();
        if (quantidade == 1) {
            // As posturas antigas de uma pose lógica podem ter uma entrada e reação visuais.
            fracao = switch (acao) {
                case GUARD -> (ticksNaAcao % 36 + parcial) / 36;
                case BLOCK, LOW_BLOCK, HIT -> (ticksNaAcao + parcial) / 12;
                case KNOCKOUT -> (ticksNaAcao + parcial) / 34;
                default -> fracao;
            };
        }
        vista.apresentarAnimacao(animacaoAtual(), indiceFrame, fracao);
    }

    /** Chamado apenas pelo relógio comum do gestor, nunca pelo update independente da entidade. */
    public void atualizarPasso(double tpf) {
        sincronizarPosicao();
        passoAtivo = false;
        if (!gestor.rondaAtiva()) {
            if (acao == AcaoCombate.VICTORY || acao == AcaoCombate.KNOCKOUT) atualizarFrame();
            return;
        }
        if (framesHitstop > 0) {
            framesHitstop--;
            return;
        }
        passoAtivo = true;
        atualizarOrientacao();
        atualizarStun();
        if (!acao.eAtaque() && framesRecuperacaoExtra > 0) framesRecuperacaoExtra--;
        atualizarGuarda(tpf);
        atualizarSalto(tpf);
        tentarExecutarAtaquePendente(false);
        resolverComandosMantidos();
        atualizarRecuo(tpf);
        atualizarMovimento(tpf);
        if (acao.eAtaque() && !efeitoGolpeEmitido && framesRecuperacaoExtra == 0 && frameAtual().temHitbox()) {
            efeitoGolpeEmitido = true;
            gestor.apresentarGolpe(this, orientacaoAtual);
        }
    }

    public boolean passoAtivo() { return passoAtivo; }

    /** Avança a pose depois do teste de contacto para que a pose tenha os seus ticks completos. */
    public void terminarPasso() {
        if (!passoAtivo || framesHitstop > 0) return;
        if (acao.eAtaque() && framesRecuperacaoExtra > 0) {
            if (--framesRecuperacaoExtra == 0 && !tentarExecutarAtaquePendente(true)) {
                mudarAcao(acaoParaMovimento());
            }
        } else {
            atualizarFrame();
        }
        if (framesBufferAtaque > 0 && --framesBufferAtaque == 0) limparAtaquePendente();
        if (framesCancelamento > 0) framesCancelamento--;
    }

    private void iniciarMovimento(int direcaoRelativa) {
        movimentoRelativoAoOponente = true;
        movimentoRelativo = Integer.signum(direcaoRelativa);
        movimento = movimentoRelativo * orientacaoAtual;
        resolverComandosMantidos();
    }

    private void atualizarStun() {
        if (framesStun > 0) {
            framesStun--;
            if (framesStun == 0 && vida > 0 && acao == AcaoCombate.HIT) {
                mudarAcao(acaoParaMovimento());
            } else if (framesStun == 0 && movimentoRelativoAoOponente) {
                movimento = movimentoRelativo * orientacaoAtual;
            }
            if (framesStun == 0 && acao == AcaoCombate.LOW_BLOCK) atualizarVista();
        }
    }

    private boolean tentarExecutarAtaquePendente(boolean terminouAcao) {
        if (ataquePendente == null || framesHitstop > 0 || !gestor.rondaAtiva() || vida <= 0) return false;
        if (salto.noChao() && ataquePendente.eAtaqueAereo()) {
            limparAtaquePendente();
            return false;
        }
        if (!salto.noChao()) {
            if (salto.aPreparar() || salto.ataqueUsado()) return false;
            ataquePendente = ataquePendente.aereo();
        }
        boolean livre = podeControlar(terminouAcao);
        if (!livre && !podeCancelarPara(ataquePendente)) return false;
        if (!salto.noChao() && !salto.consumirAtaque()) return false;
        AcaoCombate ataque = ataquePendente;
        limparAtaquePendente();
        cancelamentoLeveUsado = !livre;
        mudarAcao(ataque);
        return true;
    }

    private boolean podeCancelarPara(AcaoCombate proximoAtaque) {
        boolean rapidCancel = acao == AcaoCombate.LP || acao == AcaoCombate.CROUCH_LP
                || acao == AcaoCombate.CROUCH_LK;
        return salto.noChao() && rapidCancel && framesCancelamento > 0 && !cancelamentoLeveUsado
                && acao != proximoAtaque && proximoAtaque.nivelForca() == 1;
    }

    private void limparAtaquePendente() {
        ataquePendente = null;
        framesBufferAtaque = 0;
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
            if (salto.noChao() && framesStun == 0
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
        if (guarda < GUARDA_MAXIMA && framesStun == 0 && !estaADefender()) {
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
            boolean preparavaSalto = salto.aPreparar();
            int direcaoSalto = salto.direcao();
            salto.atualizar(tpf);
            if (salto.deslocamentoHorizontal() != 0) empurrar(salto.deslocamentoHorizontal());
            entity.setY(CHAO_Y + salto.altura());
            if (preparavaSalto && salto.noAr()) gestor.apresentarSalto(this, direcaoSalto, false);
            if (salto.noChao()) {
                gestor.apresentarSalto(this, direcaoSalto, true);
                if (salto.ataqueUsado()) {
                     framesRecuperacaoExtra = MovimentoRyu.RECUPERACAO_AEREO;
                    recuperacaoExtraSemContacto = !ataqueAereoTeveContacto;
                }
                if (ataquePendente != null && ataquePendente.eAtaqueAereo()) limparAtaquePendente();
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

    private void atualizarFrame() {
        ticksNaAcao++;
        if (acao.eSalto()) {
            indiceFrame = salto.indiceFrame(animacaoAtual().frames().size());
            atualizarVista();
            return;
        }
        if (++framesNaPose >= frameAtual().duracaoFrames()) {
            framesNaPose = 0;
            avancarFrame();
        }
        atualizarVista();
    }

    private void avancarFrame() {
        if (indiceFrame + 1 < animacaoAtual().frames().size()) {
            indiceFrame++;
        } else if (acao == AcaoCombate.CROUCH || acao == AcaoCombate.LOW_BLOCK || acao == AcaoCombate.BLOCK) {
            // A última pose mantém a postura enquanto a direção estiver premida.
            framesNaPose = frameAtual().duracaoFrames() - 1;
            return;
        } else if (acao.repete()) {
            indiceFrame = 0;
        } else if (acao.eSalto()) {
            indiceFrame = animacaoAtual().frames().size() - 1;
        } else if (acao != AcaoCombate.KNOCKOUT && acao != AcaoCombate.HIT
                 && acao != AcaoCombate.VICTORY) {
            if (acao.eAtaque() && !acao.eAtaqueAereo() && !acertoLimpoRegistado) {
                recuperacaoExtraSemContacto = !acertoRegistado;
                framesRecuperacaoExtra = penalizacaoDeRecuperacao();
            } else if (!tentarExecutarAtaquePendente(true)) {
                mudarAcao(acaoParaMovimento());
            }
        }
    }

    private boolean podeControlar() {
        return podeControlar(false);
    }

    private boolean podeControlar(boolean terminouAcao) {
        return gestor.rondaAtiva() && vida > 0 && framesStun == 0 && framesHitstop == 0
                && !salto.aPreparar()
                && framesRecuperacaoExtra == 0
                && (terminouAcao || !acao.eAtaque() && acao != AcaoCombate.TAUNT)
                && acao != AcaoCombate.HIT && acao != AcaoCombate.KNOCKOUT;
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
        int poses = animacaoAtual().frames().size();
        indiceFrame = novaAcao.eSalto() ? salto.indiceFrame(poses)
                : manterAgachado ? poses - 1 : 0;
        framesNaPose = 0;
        ticksNaAcao = 0;
        framesCancelamento = 0;
        acertoRegistado = false;
        acertoLimpoRegistado = false;
        efeitoGolpeEmitido = false;
        golpesRegistados.clear();
        atualizarVista();
        gestor.atualizarAcao(this, gestor.rotuloAcao(novaAcao));
    }

    private void atualizarVista() {
        vista.mostrar(animacaoAtual(), indiceFrame, framesNaPose);
    }

    public double duracaoSegundos(AcaoCombate movimento) {
        return animacoes.get(movimento).frames().stream().mapToInt(FrameCombate::duracaoFrames).sum() / 60.0;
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
