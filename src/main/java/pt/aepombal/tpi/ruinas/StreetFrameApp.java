package pt.aepombal.tpi.ruinas;

import com.almasb.fxgl.app.GameApplication;
import com.almasb.fxgl.app.GameSettings;
import com.almasb.fxgl.audio.Music;
import com.almasb.fxgl.dsl.FXGL;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.Pane;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.componentes.VistaLutador;
import pt.aepombal.tpi.ruinas.logica.GestorCombate;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.ProgressoCombate;
import pt.aepombal.tpi.ruinas.modelo.LadoLutador;

import java.nio.file.Path;
import java.util.Map;

import static com.almasb.fxgl.dsl.FXGL.addUINode;
import static com.almasb.fxgl.dsl.FXGL.getGameWorld;
import static com.almasb.fxgl.dsl.FXGL.getInput;

// [IA] Classe de arranque: só configura FXGL, liga controlos e delega regras no GestorCombate.
/** Aplicação FXGL do jogo de luta baseado em frames. */
public final class StreetFrameApp extends GameApplication {

    private GestorCombate gestor;
    private final ProgressoCombate progresso = new ProgressoCombate();
    private static StreetFrameApp instancia;
    private final EntradasPartida entradas = new EntradasPartida();
    private final int[] comandosAnteriores = new int[2];
    private boolean sincronizar = true;
    private Music musicaCombate;

    public StreetFrameApp() { instancia = this; }
    static StreetFrameApp instancia() { return instancia; }

    void prepararPartida() {
        progresso.reiniciar(ConfiguracaoPartida.ATUAL.dificuldadeCpu());
    }

    void aplicarPersonagens() {
        if (gestor == null) return;
        prepararSpritesDaPartida();
        gestor.trocarPersonagem(LadoLutador.JOGADOR, ConfiguracaoPartida.ATUAL.personagem(0));
        gestor.trocarPersonagem(LadoLutador.OPONENTE, ConfiguracaoPartida.ATUAL.personagem(1));
    }

    @Override
    protected void initSettings(GameSettings settings) {
        settings.setTitle("TPI Fighter");
        settings.setVersion("0.1");
        settings.setWidth(ResolucaoJanela.LARGURA_LOGICA);
        settings.setHeight(ResolucaoJanela.ALTURA_LOGICA);
        settings.setScaleAffectedOnResize(true);
        settings.setPreserveResizeRatio(true);
        settings.setMainMenuEnabled(true);
        settings.setCloseConfirmation(false);
        settings.setFullScreenAllowed(true);
        settings.setFullScreenFromStart(DefinicoesJogo.ATUAIS.ecraInteiro);
        settings.addEngineService(ServicoControlos.class);
        settings.setSceneFactory(new com.almasb.fxgl.app.scene.SceneFactory() {
            @Override
            public com.almasb.fxgl.app.scene.FXGLMenu newMainMenu() {
                return new MenuPrincipal();
            }

            @Override
            public com.almasb.fxgl.app.scene.FXGLMenu newGameMenu() {
                return new MenuPausa();
            }

            @Override
            public com.almasb.fxgl.app.scene.LoadingScene newLoadingScene() {
                return new CarregamentoTpi();
            }
        });
    }

    @Override
    protected void onPreInit() {
        var definicoes = DefinicoesJogo.ATUAIS;
        FXGL.getSettings().setGlobalMusicVolume(definicoes.musica);
        FXGL.getSettings().setGlobalSoundVolume(definicoes.som);
    }

    @Override
    protected void initGameVars(Map<String, Object> vars) {
        vars.put("vidaJogador", ComponenteLutador.VIDA_MAXIMA);
        vars.put("vidaOponente", ComponenteLutador.VIDA_MAXIMA);
        vars.put("guardaJogador", 100);
        vars.put("guardaOponente", 100);
        vars.put("pontos", 0);
        vars.put("acaoJogador", "EM GUARDA");
        vars.put("acaoOponente", "EM GUARDA");
        vars.put("dificuldade", "NÍVEL " + progresso.dificuldade().nivel());
        vars.put("frameData", "FRAME ADVANTAGE  —");
        vars.put("tipoAcerto", "");
        vars.put("comboJogador", "");
        vars.put("comboOponente", "");
        vars.put("tempoRonda", GestorCombate.DURACAO_RONDA);
        vars.put(LadoLutador.JOGADOR.variavelPersonagem(), ConfiguracaoPartida.ATUAL.personagem(0));
        vars.put(LadoLutador.OPONENTE.variavelPersonagem(), ConfiguracaoPartida.ATUAL.personagem(1));
    }

    @Override
    protected void initInput() {
        getInput().addEventHandler(javafx.scene.input.KeyEvent.KEY_PRESSED, evento -> {
            if (entradas.premir(evento.getCode()) && gestor != null
                    && (evento.getCode() == KeyCode.F3 || evento.getCode() == KeyCode.H)) {
                gestor.alternarDepuracao();
            }
        });
        getInput().addEventFilter(javafx.scene.input.KeyEvent.KEY_RELEASED, evento -> {
            entradas.libertar(evento.getCode());
        });
    }

    @Override
    protected void initGame() {
        VistaLutador.prepararCombate();
        prepararSpritesDaPartida();
        gestor = criarGestor();
        getGameWorld().addEntityFactory(new FabricaEntidades(gestor));
        gestor.criarMundo();
        limparTeclado();
    }

    private void prepararSpritesDaPartida() {
        VistaLutador.prepararPartida(ConfiguracaoPartida.ATUAL.personagem(0), ConfiguracaoPartida.ATUAL.personagem(1));
    }

    @Override
    protected void onUpdate(double tpf) {
        if (gestor == null) return;
        if (musicaCombate == null) musicaCombate = FXGL.loopBGM("ritmo-do-campus.wav");
        long agora = System.nanoTime();
        var comandos = com.almasb.fxgl.dsl.FXGL.getService(ServicoControlos.class);
        var config = ConfiguracaoPartida.ATUAL;
        int comando1 = comandos.botoes(0), comando2 = comandos.botoes(1);
        for (int i = 0; i < (gestor.doisJogadores() ? 2 : 1); i++) {
            int comando = entradas.botoesComando(config, i, comando1, comando2);
            int novos = sincronizar ? 0 : comando & ~comandosAnteriores[i];
            comandosAnteriores[i] = comando;
            if ((novos & 0x10) != 0) {
                com.almasb.fxgl.dsl.FXGL.getGameController().gotoGameMenu();
                return;
            }
            var lado = i == 0 ? LadoLutador.JOGADOR : LadoLutador.OPONENTE;
            int teclado = entradas.fonteTeclado(config, i);
            if (teclado >= 0) {
                for (var pressao = entradas.proximaPressao(teclado); pressao != null;
                     pressao = entradas.proximaPressao(teclado)) {
                    int estado = pressao.botoes() | comando;
                    aplicarDirecao(lado, estado);
                    if (pressao.novo() == 1 && EntradasPartida.saltar(estado)) {
                        gestor.saltarHumano(lado, EntradasPartida.direcao(estado));
                    }
                    aplicarBotoes(lado, pressao.novo());
                }
            }
            int atual = entradas.botoes(config, i, comando1, comando2);
            aplicarDirecao(lado, atual);
            if (EntradasPartida.saltar(atual)) gestor.saltarHumano(lado, EntradasPartida.direcao(atual));
            aplicarBotoes(lado, novos);
        }
        entradas.limparPressoes();
        sincronizar = false;
        gestor.atualizarAte(agora);
    }

    private void aplicarDirecao(LadoLutador lado, int botoes) {
        gestor.direcaoHumano(lado, EntradasPartida.direcao(botoes), (botoes & 2) != 0);
    }

    private void aplicarBotoes(LadoLutador lado, int novos) {
        if ((novos & 0x0100) != 0) gestor.atacarHumano(lado, AcaoCombate.HK);
        else if ((novos & 0x0200) != 0) gestor.atacarHumano(lado, AcaoCombate.HP);
        else if ((novos & 0x2000) != 0) gestor.atacarHumano(lado, AcaoCombate.MK);
        else if ((novos & 0x8000) != 0) gestor.atacarHumano(lado, AcaoCombate.MP);
        else if ((novos & 0x1000) != 0) gestor.atacarHumano(lado, AcaoCombate.LK);
        else if ((novos & 0x4000) != 0) gestor.atacarHumano(lado, AcaoCombate.LP);
        else if ((novos & 0x0020) != 0) gestor.provocarHumano(lado);
    }

    void limparTeclado() {
        entradas.limpar();
        sincronizar = true;
        if (gestor != null) gestor.reiniciarRelogio();
    }

    void pararMusica() {
        if (musicaCombate == null) return;
        FXGL.getAudioPlayer().stopMusic(musicaCombate);
        musicaCombate = null;
    }

    @Override
    protected void initUI() {
        addUINode(criarHudArcade());
        addUINode(criarAjudaControlos());
    }

    private GestorCombate criarGestor() {
        var config = ConfiguracaoPartida.ATUAL;
        var combate = new GestorCombate(Path.of("dados", "recordes.csv"), progresso, config.versus(), config.arena());
        combate.efeitosVisuais(DefinicoesJogo.ATUAIS.efeitosVisuais);
        return combate;
    }

    private Pane criarHudArcade() {
        return HudCombate.criar(gestor.arena());
    }

    private Pane criarAjudaControlos() {
        return HudCombate.ajuda();
    }

    /** Ponto de entrada para executar pelo Maven ou pelo IntelliJ. */
    public static void main(String[] args) {
        launch(args);
    }
}
