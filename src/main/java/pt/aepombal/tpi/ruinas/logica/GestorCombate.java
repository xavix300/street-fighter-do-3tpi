package pt.aepombal.tpi.ruinas.logica;

import com.almasb.fxgl.entity.Entity;
import com.almasb.fxgl.entity.SpawnData;
import javafx.scene.Group;
import javafx.animation.PauseTransition;
import javafx.beans.value.ObservableBooleanValue;
import javafx.geometry.Point2D;
import javafx.util.Duration;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import pt.aepombal.tpi.ruinas.FabricaEntidades;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.componentes.ComportamentoOponente;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Arena;
import pt.aepombal.tpi.ruinas.modelo.Caixa;
import pt.aepombal.tpi.ruinas.modelo.CaixaFrame;
import pt.aepombal.tpi.ruinas.modelo.Dificuldade;
import pt.aepombal.tpi.ruinas.modelo.LadoLutador;
import pt.aepombal.tpi.ruinas.modelo.Pontuacao;
import pt.aepombal.tpi.ruinas.modelo.ProgressoCombate;
import pt.aepombal.tpi.ruinas.modelo.RecordesException;
import pt.aepombal.tpi.ruinas.modelo.RepositorioRecordes;
import pt.aepombal.tpi.ruinas.modelo.ResultadoImpacto;
import pt.aepombal.tpi.ruinas.modelo.TipoCaixa;
import pt.aepombal.tpi.ruinas.modelo.TipoAcerto;
import pt.aepombal.tpi.ruinas.modelo.RelogioCombate;
import pt.aepombal.tpi.ruinas.modelo.Personagem;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;

import static com.almasb.fxgl.dsl.FXGL.getGameController;
import static com.almasb.fxgl.dsl.FXGL.addUINode;
import static com.almasb.fxgl.dsl.FXGL.inc;
import static com.almasb.fxgl.dsl.FXGL.set;
import static com.almasb.fxgl.dsl.FXGL.showMessage;
import static com.almasb.fxgl.dsl.FXGL.spawn;

// [IA] Serviço que contém as regras de ronda e mantém a GameApplication livre de lógica de combate.
/** Coordena uma ronda, as hitboxes, a dificuldade e a persistência de recordes. */
public final class GestorCombate {
    public static final int DURACAO_RONDA = 99;
    private static final int TICKS_POR_SEGUNDO = (int) Math.round(1 / RelogioCombate.PASSO);

    private final Map<LadoLutador, ComponenteLutador> lutadores = new EnumMap<>(LadoLutador.class);
    private final RepositorioRecordes recordes;
    private final ProgressoCombate progresso;
    private final Arena arena;
    private final boolean doisJogadores;
    private final Group camadaDepuracao = new Group();
    private final EnumMap<LadoLutador, Combo> combos = new EnumMap<>(LadoLutador.class);
    private ObservableBooleanValue efeitosVisuais;
    private EfeitosCombate efeitos;
    private boolean inicioRondaPendente;
    private boolean rondaTerminada;
    private boolean mostrarCaixas;
    private ComportamentoOponente oponenteAutomatico;
    private AvisoArena avisoArena;
    private final RelogioCombate relogio = new RelogioCombate();
    private int ticksRonda = DURACAO_RONDA * TICKS_POR_SEGUNDO;

    public void atualizar(double segundos) {
        relogio.atualizar(segundos, this::passoCombate);
        atualizarDepuracao();
        if (efeitos != null) efeitos.desenhar(0);
    }

    public void atualizarAte(long agora) {
        relogio.atualizarAte(agora, this::passoCombate);
        double progresso = relogio.progressoEntrePassos();
        lutadores.values().forEach(lutador -> lutador.apresentarPosicao(progresso, mostrarCaixas));
        atualizarDepuracao();
        if (efeitos != null) efeitos.desenhar(progresso);
    }

    public void reiniciarRelogio() {
        relogio.reiniciar();
        lutadores.values().forEach(ComponenteLutador::sincronizarPosicao);
    }

    /** Captura ambos os contactos antes de aplicar qualquer reação. */
    private void passoCombate() {
        if (efeitos != null) efeitos.passo();
        if (inicioRondaPendente) {
            inicioRondaPendente = false;
            efeitos.aviso("LUTA!", "", false);
            SomCombate.INICIO_RONDA.tocar();
        }
        atualizarCombos();
        if (oponenteAutomatico != null && !rondaTerminada) oponenteAutomatico.atualizarPasso();
        lutadores.values().forEach(l -> l.atualizarPasso(RelogioCombate.PASSO));
        List<Contacto> contactos = new ArrayList<>();
        if (!rondaTerminada) {
            for (var atacante : lutadores.values()) {
                var alvo = oponenteDe(atacante);
                if (alvo == null || !atacante.passoAtivo()
                        || !atacante.acao().eAtaque() || alvo.vida() == 0) continue;
                var contacto = encontrarContacto(atacante, alvo);
                if (contacto != null) contactos.add(contacto);
            }
            // Registar antes de receber impacto: um trade pode interromper os dois golpes.
            contactos.forEach(c -> c.atacante().registarAcerto(c.golpe(), c.bloqueado()));
            contactos.forEach(this::resolverContacto);
            var jogador = lutadores.get(LadoLutador.JOGADOR);
            if (jogador != null) processarEmpurrao(jogador);
            if (lutadores.size() == 2 && lutadores.values().stream().allMatch(l -> l.vida() == 0)) {
                terminarEmpate("DUPLO K.O.", "DOUBLE K.O. — EMPATE");
            } else {
                lutadores.values().stream().filter(l -> l.vida() == 0).findFirst()
                        .ifPresent(this::lutadorDerrotado);
            }
            if (!rondaTerminada && lutadores.size() == 2) atualizarTempoRonda();
        }
        lutadores.values().forEach(ComponenteLutador::terminarPasso);
    }

    private record Contacto(ComponenteLutador atacante, ComponenteLutador alvo,
                            CaixaFrame golpe, Point2D ponto, boolean bloqueado, TipoAcerto tipo,
                            int recuperacao, boolean continuaCombo, int forca) { }

    private record Combo(int golpes, int dano, int ticksVisivel) { }

    public GestorCombate(Path ficheiroRecordes,
                         ProgressoCombate progresso) {
        this(ficheiroRecordes, progresso, false);
    }

    public GestorCombate(Path ficheiroRecordes,
                         ProgressoCombate progresso, boolean doisJogadores) {
        this(ficheiroRecordes, progresso, doisJogadores, Arena.OFICINA);
    }

    public GestorCombate(Path ficheiroRecordes,
                         ProgressoCombate progresso, boolean doisJogadores, Arena arena) {
        this.recordes = new RepositorioRecordes(ficheiroRecordes);
        this.progresso = progresso;
        this.doisJogadores = doisJogadores;
        this.arena = arena;
    }

    public boolean doisJogadores() { return doisJogadores; }
    public Arena arena() { return arena; }
    public AvisoArena avisoArena() { return avisoArena; }

    public void efeitosVisuais(ObservableBooleanValue ativos) { efeitosVisuais = ativos; }

    public record AvisoArena(String titulo, String detalhe, boolean destaque) { }

    public void registarOponenteAutomatico(ComportamentoOponente comportamento) {
        oponenteAutomatico = comportamento;
    }

    public void trocarPersonagem(LadoLutador lado, Personagem personagem) {
        var lutador = lutadores.get(lado);
        if (lutador != null) {
            lutador.trocarPersonagem(personagem);
            set(lado.variavelPersonagem(), lutador.personagem());
        }
    }

    /** Cria o chão e os dois lutadores da primeira ronda. */
    public void criarMundo() {
        set("tempoRonda", DURACAO_RONDA);
        SomCombate.preparar();
        set("dificuldade", doisJogadores ? "VERSUS LOCAL" : "NÍVEL " + progresso.dificuldade().nivel());
        spawn("arena", 0, 0);
        criarLutador(LadoLutador.JOGADOR, 150);
        criarLutador(LadoLutador.OPONENTE, 680);
        efeitos = new EfeitosCombate(960, 560);
        if (efeitosVisuais != null) efeitos.visibleProperty().bind(efeitosVisuais);
        addUINode(efeitos);
        camadaDepuracao.setMouseTransparent(true);
        addUINode(camadaDepuracao);
        inicioRondaPendente = true;
    }

    /** A saída do golpe é assinalada no primeiro tick com uma hitbox. */
    public void apresentarGolpe(ComponenteLutador lutador, int direcao) {
        if (efeitos == null) return;
        int forca = lutador.acao().nivelForca();
        SomCombate.golpe(forca);
        if (efeitos.isVisible()) {
            Caixa caixa = lutador.caixasNoMundo(TipoCaixa.HIT).getFirst().caixa();
            efeitos.golpe(caixa, direcao, forca);
        }
    }

    /** Os efeitos no chão acompanham a saída e a aterragem da trajetória. */
    public void apresentarSalto(ComponenteLutador lutador, int direcao, boolean aterragem) {
        if (efeitos == null) return;
        SomCombate som = aterragem ? SomCombate.ATERRAGEM : SomCombate.SALTO;
        som.tocar();
        efeitos.poeira(lutador.getEntity().getX() + ComponenteLutador.LARGURA / 2,
                ComponenteLutador.CHAO_Y + ComponenteLutador.ALTURA, direcao, aterragem);
    }

    /** Regista o componente quando a fábrica constrói um lutador. */
    public void registar(LadoLutador lado, ComponenteLutador lutador) {
        lutadores.put(lado, lutador);
        set(lado.variavelVida(), lutador.vida());
        set(lado.variavelGuarda(), lutador.guarda());
        set(lado.variavelAcao(), rotuloAcao(lutador.acao()));
        set(lado.variavelPersonagem(), lutador.personagem());
    }

    /** Esquece apenas a instância removida durante a limpeza da cena do FXGL. */
    public void desregistar(LadoLutador lado, ComponenteLutador lutador) {
        lutadores.remove(lado, lutador);
        if (lado == LadoLutador.OPONENTE) oponenteAutomatico = null;
    }

    /** Move o jogador para a direita do ecrã, sem trocar os controlos. */
    public void moverJogadorParaDireita() {
        lutadorJogador().moverHorizontal(1);
    }

    /** Move o jogador para a esquerda do ecrã, sem trocar os controlos. */
    public void moverJogadorParaEsquerda() {
        lutadorJogador().moverHorizontal(-1);
    }

    /** Pára o movimento do jogador humano. */
    public void pararJogador() {
        lutadorJogador().parar();
    }

    /** Faz o jogador humano saltar, opcionalmente para a esquerda ou direita. */
    public void saltarJogador(int direcaoHorizontal) {
        lutadorJogador().saltar(direcaoHorizontal);
    }

    public void baixoJogador(boolean premido) {
        lutadorJogador().definirBaixo(premido);
    }

    /** Executa um dos seis ataques do jogador. */
    public void atacarJogador(AcaoCombate ataque) {
        lutadorJogador().atacar(ataque);
    }

    public void provocarJogador() {
        lutadorJogador().provocar();
    }

    private ComponenteLutador humano(LadoLutador lado) {
        return rondaTerminada || (lado == LadoLutador.OPONENTE && !doisJogadores)
                ? null : lutadores.get(lado);
    }

    public void direcaoHumano(LadoLutador lado, int direcao, boolean baixo) {
        var lutador = humano(lado);
        if (lutador != null) lutador.definirDirecao(direcao, baixo);
    }

    public void saltarHumano(LadoLutador lado, int direcao) {
        var lutador = humano(lado);
        if (lutador != null) lutador.saltar(direcao);
    }

    public void atacarHumano(LadoLutador lado, AcaoCombate ataque) {
        var lutador = humano(lado);
        if (lutador != null) lutador.atacar(ataque);
    }

    public void provocarHumano(LadoLutador lado) {
        var lutador = humano(lado);
        if (lutador != null) lutador.provocar();
    }

    /** Ativa ou oculta o modo de depuração das hitboxes, hurtboxes e pushboxes. */
    public void alternarDepuracao() {
        mostrarCaixas = !mostrarCaixas;
        atualizarDepuracao();
    }

    /** Atualiza a camada de caixas de depuração para o frame que está ativo. */
    public void atualizarDepuracao() {
        if (!mostrarCaixas) {
            if (!camadaDepuracao.getChildren().isEmpty()) camadaDepuracao.getChildren().clear();
            return;
        }
        camadaDepuracao.getChildren().setAll(criarRetangulosDepuracao());
    }

    /** Calcula a distância horizontal entre a IA e o jogador. */
    public double distanciaAteJogador(ComponenteLutador origem) {
        return Math.abs(origem.getEntity().getX() - lutadorJogador().getEntity().getX());
    }

    /** Separa os corpos quando as pushboxes se sobrepõem. */
    public void processarEmpurrao(ComponenteLutador origem) {
        if (origem.lado() != LadoLutador.JOGADOR || rondaTerminada) {
            return;
        }
        ComponenteLutador alvo = lutadores.get(LadoLutador.OPONENTE);
        if (alvo == null) return;
        var esquerda = origem.getEntity().getX() <= alvo.getEntity().getX() ? origem : alvo;
        var direita = esquerda == origem ? alvo : origem;
        double sobreposicao = 0;
        var caixasDireita = direita.caixasNoMundo(TipoCaixa.PUSH);
        for (var e : esquerda.caixasNoMundo(TipoCaixa.PUSH)) {
            for (var d : caixasDireita) {
                if (e.caixa().interceta(d.caixa())) {
                    sobreposicao = Math.max(sobreposicao, e.caixa().x() + e.caixa().largura() - d.caixa().x());
                }
            }
        }
        if (sobreposicao <= 0) return;
        double xEsquerda = esquerda.getEntity().getX();
        double xDireita = direita.getEntity().getX();
        esquerda.empurrar(-sobreposicao / 2);
        double falta = sobreposicao - (xEsquerda - esquerda.getEntity().getX());
        direita.empurrar(falta);
        // Junto à parede, o lutador livre absorve a distância que falta.
        esquerda.empurrar(-Math.max(0, falta - (direita.getEntity().getX() - xDireita)));
    }

    /** Atualiza a variável usada pelo marcador de vida. */
    public void atualizarVida(ComponenteLutador lutador) {
        set(lutador.lado().variavelVida(), lutador.vida());
    }

    /** Atualiza a barra de resistência da guarda. */
    public void atualizarGuarda(ComponenteLutador lutador) {
        set(lutador.lado().variavelGuarda(), lutador.guarda());
    }

    /** Atualiza o indicador visual da ação atual de um lutador. */
    public void atualizarAcao(ComponenteLutador lutador, String rotulo) {
        set(lutador.lado().variavelAcao(), rotulo);
    }

    /** Traduz os estados internos para texto curto e legível no HUD. */
    public String rotuloAcao(AcaoCombate acao) {
        return switch (acao) {
            case IDLE, STANCE -> "EM GUARDA";
            case GUARD, BLOCK -> "BLOQUEIO ALTO";
            case LOW_BLOCK -> "BLOQUEIO BAIXO";
            case CROUCH -> "AGACHADO";
            case WALK_FORWARD -> "AVANÇA";
            case WALK_BACKWARD -> "RECUA";
            case JUMP -> "SALTO";
            case JUMP_SIDE -> "SALTO LATERAL";
            case AIR_LP -> "SOCO LEVE NO AR";
            case AIR_MP -> "SOCO MÉDIO NO AR";
            case AIR_HP -> "SOCO FORTE NO AR";
            case AIR_LK -> "PONTAPÉ LEVE NO AR";
            case AIR_MK -> "PONTAPÉ MÉDIO NO AR";
            case AIR_HK -> "PONTAPÉ FORTE NO AR";
            case LP -> "SOCO LEVE";
            case MP -> "SOCO MÉDIO";
            case HP -> "SOCO FORTE";
            case LK -> "PONTAPÉ LEVE";
            case MK -> "PONTAPÉ MÉDIO";
            case HK -> "PONTAPÉ FORTE";
            case CROUCH_LP -> "SOCO LEVE AGACHADO";
            case CROUCH_MP -> "SOCO MÉDIO AGACHADO";
            case CROUCH_HP -> "SOCO FORTE AGACHADO";
            case CROUCH_LK -> "PONTAPÉ LEVE AGACHADO";
            case CROUCH_MK -> "PONTAPÉ MÉDIO AGACHADO";
            case CROUCH_HK -> "PONTAPÉ FORTE AGACHADO";
            case ANTI_AIR_MP -> "ANTI-AIR EM PÉ";
            case ANTI_AIR_CROUCH_MP -> "ANTI-AIR AGACHADO";
            case COLLARBONE_BREAKER -> "COLLARBONE BREAKER";
            case SOLAR_PLEXUS -> "PULSO";
            case SHORT_UPPERCUT -> "UPPERCUT ASCENDENTE";
            case AXE_KICK -> "AXE KICK";
            case WHIRLWIND_KICK -> "WHIRLWIND KICK";
            case HIT -> "ATINGIDO";
            case KNOCKOUT -> "K.O.";
            case TAUNT -> "PROVOCAÇÃO";
            case VICTORY, CELEBRATION -> "VITÓRIA";
        };
    }

    /** Termina a ronda, atualiza pontos e grava o top 10. */
    public void lutadorDerrotado(ComponenteLutador derrotado) {
        if (!rondaTerminada) terminarVitoria(derrotado.lado().adversario(), false);
    }

    private void atualizarTempoRonda() {
        if (--ticksRonda % TICKS_POR_SEGUNDO == 0) set("tempoRonda", ticksRonda / TICKS_POR_SEGUNDO);
        if (ticksRonda != 0) return;
        int vidaJogador = lutadores.get(LadoLutador.JOGADOR).vida();
        int vidaOponente = lutadores.get(LadoLutador.OPONENTE).vida();
        if (vidaJogador == vidaOponente) {
            terminarEmpate("TEMPO ESGOTADO", "TEMPO ESGOTADO — EMPATE");
        } else {
            terminarVitoria(vidaJogador > vidaOponente ? LadoLutador.JOGADOR : LadoLutador.OPONENTE, true);
        }
    }

    private void terminarVitoria(LadoLutador vencedor, boolean porTempo) {
        rondaTerminada = true;
        apresentarFim(porTempo ? "TEMPO ESGOTADO" : "K.O.", nomeCurto(vencedor) + " VENCEU");
        if (!doisJogadores && vencedor == LadoLutador.JOGADOR) {
            inc("pontos", 100);
            progresso.registarVitoria();
        }
        String mensagem = doisJogadores ? "Venceu o JOGADOR " + (vencedor == LadoLutador.JOGADOR ? "1" : "2") + "!"
                : "Venceu " + vencedor.name() + ". Pontos: " + comPontos();
        ComponenteLutador lutadorVencedor = lutadores.get(vencedor);
        lutadorVencedor.celebrarVitoria();
        double duracao = lutadorVencedor.duracaoSegundos(AcaoCombate.VICTORY);
        PauseTransition espera = new PauseTransition(Duration.seconds(duracao + 0.5));
        espera.setOnFinished(evento -> mostrarFim(porTempo ? "TEMPO ESGOTADO\n" + mensagem : mensagem));
        espera.play();
    }

    private void terminarEmpate(String titulo, String mensagem) {
        rondaTerminada = true;
        apresentarFim(titulo, "PARTIDA EMPATADA");
        PauseTransition espera = new PauseTransition(Duration.seconds(1));
        espera.setOnFinished(evento -> showMessage(mensagem,
                () -> getGameController().startNewGame()));
        espera.play();
    }

    private void apresentarFim(String titulo, String detalhe) {
        publicarAvisoArena(titulo, detalhe, true);
        if (efeitos == null) return;
        efeitos.aviso(titulo, detalhe, true);
        SomCombate.FIM_RONDA.tocar();
    }

    /** Devolve o componente do adversário de um lutador. */
    public ComponenteLutador oponenteDe(ComponenteLutador lutador) {
        return lutadores.get(lutador.lado().adversario());
    }

    /** Devolve a dificuldade usada pela fábrica para construir a IA. */
    public Dificuldade dificuldade() {
        return progresso.dificuldade();
    }

    /** Indica se os lutadores ainda podem agir nesta ronda. */
    public boolean rondaAtiva() {
        return !rondaTerminada;
    }

    /** Devolve todas as definições de frames carregadas do ficheiro externo. */
    private void criarLutador(LadoLutador lado, double x) {
        spawn("lutador", new SpawnData(x, ComponenteLutador.CHAO_Y)
                .put("lado", lado)
                .put("gestor", this));
    }

    private Contacto encontrarContacto(ComponenteLutador atacante, ComponenteLutador alvo) {
        List<CaixaFrame> zonasVulneraveis = alvo.caixasNoMundo(TipoCaixa.HURT);
        for (CaixaFrame golpe : atacante.caixasNoMundo(TipoCaixa.HIT)) {
            if (!atacante.podeAcertar(golpe)) continue;
            Caixa ataque = golpe.caixa();
            for (CaixaFrame zona : zonasVulneraveis) {
                Caixa defesa = zona.caixa();
                if (!ataque.interceta(defesa)) continue;
                double x = (Math.max(ataque.x(), defesa.x())
                        + Math.min(ataque.x() + ataque.largura(), defesa.x() + defesa.largura())) / 2;
                double y = (Math.max(ataque.y(), defesa.y())
                        + Math.min(ataque.y() + ataque.altura(), defesa.y() + defesa.altura())) / 2;
                boolean bloqueado = alvo.bloqueia(atacante.acao());
                return new Contacto(atacante, alvo, golpe, new Point2D(x, y), bloqueado,
                        alvo.tipoAcertoRecebido(bloqueado), atacante.framesRecuperacaoAposContacto(bloqueado),
                        alvo.estaEmHitstun(), atacante.acao().nivelForca());
            }
        }
        return null;
    }

    /** Resolve apenas o primeiro contacto válido de cada ataque. */
    private void resolverContacto(Contacto contacto) {
        var atacante = contacto.atacante();
        var alvo = contacto.alvo();
        ResultadoImpacto resultado = alvo.receberImpacto(contacto.golpe(), contacto.bloqueado(), contacto.tipo());
        ReacaoContacto reacao = ReacaoContacto.calcular(resultado.bloqueado(), contacto.forca(),
                atacante.getEntity().getX(), alvo.getEntity().getX());
        List.of(atacante, alvo).forEach(lutador -> lutador.aplicarHitstop(reacao.pausaFrames()));
        alvo.aplicarRecuo(reacao.velocidadeRecuo(), reacao.recuoFrames());

        registarCombo(atacante.lado(), contacto.continuaCombo(), resultado.danoAplicado());
        if (efeitos != null) {
            efeitos.impacto(contacto.ponto(), reacao.velocidadeRecuo() > 0 ? 1 : -1, contacto.forca(), resultado);
            SomCombate.impacto(contacto.forca(), resultado);
        }
        mostrarFrameAdvantage(atacante, resultado, contacto.recuperacao());
        mostrarImpactoNaArena(atacante.lado(), resultado);
        if (!doisJogadores && atacante.lado() == LadoLutador.JOGADOR) {
            inc("pontos", resultado.bloqueado() ? 5 : resultado.danoAplicado());
        }
    }

    private void registarCombo(LadoLutador lado, boolean continua, int dano) {
        Combo anterior = continua ? combos.get(lado) : null;
        if (dano == 0) {
            if (combos.remove(lado) != null) set(variavelCombo(lado), "");
            return;
        }
        Combo atual = anterior == null ? new Combo(1, dano, 54)
                : new Combo(anterior.golpes() + 1, anterior.dano() + dano, 54);
        combos.put(lado, atual);
        set(variavelCombo(lado), atual.golpes() >= 2
                ? "%d ACERTOS   /   %d DE DANO".formatted(atual.golpes(), atual.dano()) : "");
    }

    private void atualizarCombos() {
        for (var entrada : combos.entrySet()) {
            Combo combo = entrada.getValue();
            if (combo.ticksVisivel() == 0) continue;
            entrada.setValue(new Combo(combo.golpes(), combo.dano(), combo.ticksVisivel() - 1));
            if (combo.ticksVisivel() == 1) set(variavelCombo(entrada.getKey()), "");
        }
    }

    private static String variavelCombo(LadoLutador lado) {
        return lado == LadoLutador.JOGADOR ? "comboJogador" : "comboOponente";
    }

    private void mostrarImpactoNaArena(LadoLutador lado, ResultadoImpacto resultado) {
        if (arena != Arena.ATRIO) return;
        if (resultado.quebraGuarda()) {
            publicarAvisoArena("GUARDA QUEBRADA", nomeCurto(lado) + " ABRIU A DEFESA", true);
        } else if (resultado.bloqueado()) {
            publicarAvisoArena("BLOQUEIO", nomeCurto(lado.adversario()) + " DEFENDEU", false);
        } else {
            String titulo = switch (resultado.tipoAcerto()) {
                case NORMAL -> "ACERTO";
                case COUNTER_HIT -> "CONTRA-ATAQUE";
                case PUNISH_COUNTER, WHIFF_PUNISH -> "PUNIÇÃO";
            };
            publicarAvisoArena(titulo, "%s  ·  %d DE DANO".formatted(nomeCurto(lado), resultado.danoAplicado()),
                    resultado.tipoAcerto() != TipoAcerto.NORMAL);
        }
    }

    private void publicarAvisoArena(String titulo, String detalhe, boolean destaque) {
        if (arena == Arena.ATRIO) avisoArena = new AvisoArena(titulo, detalhe, destaque);
    }

    private String nomeCurto(LadoLutador lado) {
        return lado == LadoLutador.JOGADOR ? "P1" : doisJogadores ? "P2" : "CPU";
    }

    private void mostrarFrameAdvantage(ComponenteLutador atacante, ResultadoImpacto impacto, int recuperacao) {
        int vantagem = impacto.stunFrames() - recuperacao;
        String sinal = vantagem >= 0 ? "+" : "";
        String origem = nomeCurto(atacante.lado());
        String resultado = impacto.quebraGuarda()
                ? "GUARD BREAK"
                : impacto.bloqueado() ? "ON BLOCK" : "ON HIT";
        set("frameData", "%s  %s%d  %s".formatted(origem, sinal, vantagem, resultado));
        set("tipoAcerto", impacto.bloqueado() || impacto.quebraGuarda()
                || impacto.tipoAcerto() == TipoAcerto.NORMAL
                ? "" : origem + "  " + impacto.tipoAcerto().rotulo());
    }

    private ComponenteLutador lutadorJogador() {
        ComponenteLutador jogador = lutadores.get(LadoLutador.JOGADOR);
        if (jogador == null) {
            throw new IllegalStateException("O jogador ainda não foi criado.");
        }
        return jogador;
    }

    private int comPontos() {
        return com.almasb.fxgl.dsl.FXGL.geti("pontos");
    }

    private void mostrarFim(String mensagem) {
        if (doisJogadores) {
            showMessage(mensagem + "\nNova partida com os mesmos controlos.",
                    () -> getGameController().startNewGame());
            return;
        }
        try {
            List<Pontuacao> top = recordes.acrescentar(new Pontuacao("Jogador", comPontos(), LocalDate.now()));
            showMessage(mensagem + "\nTop 1: " + top.getFirst().nome(),
                    () -> getGameController().startNewGame());
        } catch (RecordesException e) {
            showMessage(mensagem + "\nNão foi possível gravar os recordes.",
                    () -> getGameController().startNewGame());
        }
    }

    private List<Rectangle> criarRetangulosDepuracao() {
        return lutadores.values().stream()
                .flatMap(lutador -> List.of(TipoCaixa.PUSH, TipoCaixa.HURT, TipoCaixa.HIT).stream()
                        .flatMap(tipo -> lutador.caixasNoMundo(tipo).stream())
                        .map(this::retanguloDepuracao))
                .toList();
    }

    private Rectangle retanguloDepuracao(CaixaFrame caixaFrame) {
        Caixa caixa = caixaFrame.caixa();
        Rectangle retangulo = new Rectangle(caixa.x(), caixa.y(), caixa.largura(), caixa.altura());
        retangulo.setFill(Color.TRANSPARENT);
        retangulo.setStroke(Color.web(caixaFrame.tipo().corHexadecimal()));
        retangulo.setStrokeWidth(2);
        return retangulo;
    }

}
