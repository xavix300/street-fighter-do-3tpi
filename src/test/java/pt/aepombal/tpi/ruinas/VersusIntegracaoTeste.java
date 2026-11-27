package pt.aepombal.tpi.ruinas;

import com.almasb.fxgl.app.GameApplication;
import com.almasb.fxgl.app.GameSettings;
import com.almasb.fxgl.core.EngineService;
import com.almasb.fxgl.dsl.FXGL;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.shape.Polygon;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import pt.aepombal.tpi.ruinas.componentes.ComponenteLutador;
import pt.aepombal.tpi.ruinas.componentes.ComportamentoOponente;
import pt.aepombal.tpi.ruinas.modelo.AcaoCombate;
import pt.aepombal.tpi.ruinas.modelo.Arena;
import pt.aepombal.tpi.ruinas.modelo.LadoLutador;
import java.util.Map;

/** Abre brevemente o jogo real e testa ecrã inteiro, menu, versus e pausa. */
public final class VersusIntegracaoTeste extends GameApplication {
    private final StreetFrameApp jogo = new StreetFrameApp();

    protected void initSettings(GameSettings s) {
        jogo.initSettings(s);
        s.setTitle("Verificação fullscreen / versus");
        s.addEngineService(Verificacao.class);
    }
    protected void initGameVars(Map<String, Object> vars) { jogo.initGameVars(vars); }
    protected void initInput() { jogo.initInput(); }
    protected void initGame() { jogo.initGame(); }
    protected void initUI() { jogo.initUI(); }
    protected void onUpdate(double tpf) { jogo.onUpdate(tpf); }

    public static final class Verificacao extends EngineService {
        private int fase;
        private double tempo;
        private double total;
        private ComponenteLutador p1, p2;
        private double x1, x2;
        private boolean dialogoConfirmado;

        @Override
        public void onUpdate(double tpf) {
            try {
                tempo += tpf;
                total += tpf;
                verificar(total < 25, "Timeout na fase " + fase);
                var cena = FXGL.getSceneService().getCurrentScene();
                if (tempo < .15) return;
                switch (fase) {
                    case 0 -> {
                        if (!(cena instanceof MenuPrincipal menu)) return;
                        verificar(((Stage) cena.getRoot().getScene().getWindow()).isFullScreen(), "Arranque em fullscreen");
                        verificar(ConfiguracaoPartida.ATUAL.arena() == Arena.OFICINA, "Oficina por defeito");
                        escolherArenaSeguinte(menu, Arena.CORREDOR_PRINCIPAL);
                        abrirPainel(menu, "Jogar");
                        verificar(PainelMenu.aberto(menu.getContentRoot()), "Abre configuração");
                        proxima();
                    }
                    case 1 -> {
                        MenuPrincipal menu = (MenuPrincipal) cena;
                        if (!focoNoModo(menu)) return;
                        menu.comando(0x1000); // O foco inicial está em MODO.
                        verificar(ConfiguracaoPartida.ATUAL.versus(), "Comando escolhe versus");
                        menu.comando(2); // P1.
                        menu.comando(2); // P2.
                        menu.comando(2); // Iniciar.
                        menu.comando(0x1000);
                        proxima();
                    }
                    case 2 -> {
                        if (cena != FXGL.getSceneService().getGameScene()) return;
                        Stage janela = (Stage) cena.getRoot().getScene().getWindow();
                        if (!janela.isFocused()) {
                            janela.toFront();
                            janela.requestFocus();
                            return;
                        }
                        verificarArenaEmCombate(Arena.CORREDOR_PRINCIPAL);
                        var entidades = FXGL.getGameWorld().getEntitiesByComponent(ComponenteLutador.class);
                        verificar(entidades.size() == 2, "Dois lutadores");
                        for (var entidade : entidades) {
                            verificar(entidade.getComponents().stream().noneMatch(ComportamentoOponente.class::isInstance),
                                    "Sem IA no versus");
                            var lutador = entidade.getComponent(ComponenteLutador.class);
                            if (lutador.lado() == LadoLutador.JOGADOR) p1 = lutador;
                            else p2 = lutador;
                        }
                        x1 = p1.getEntity().getX();
                        x2 = p2.getEntity().getX();
                        premir(KeyCode.D);
                        premir(KeyCode.LEFT);
                        proxima();
                    }
                    case 3 -> {
                        verificar(p1.getEntity().getX() > x1, "P1 move com D");
                        verificar(p2.getEntity().getX() < x2, "P2 move com seta");
                        libertar(KeyCode.D);
                        libertar(KeyCode.LEFT);
                        premir(KeyCode.U);
                        libertar(KeyCode.U);
                        premir(KeyCode.NUMPAD7);
                        libertar(KeyCode.NUMPAD7);
                        proxima();
                    }
                    case 4 -> {
                        verificar(p1.acao() == AcaoCombate.LP && p2.acao() == AcaoCombate.LP,
                                "Um toque rápido deve sair nos dois teclados");
                        FXGL.getGameController().gotoGameMenu();
                        proxima();
                    }
                    case 5 -> {
                        verificar(cena instanceof MenuPausa, "Menu de pausa");
                        verificar(((Stage) cena.getRoot().getScene().getWindow()).isFullScreen(), "Pausa mantém fullscreen");
                        ((MenuPausa) cena).comando(0x1000); // Continuar.
                        proxima();
                    }
                    case 6 -> {
                        verificar(cena == FXGL.getSceneService().getGameScene(), "Comando retoma combate");
                        FXGL.getGameController().gotoMainMenu();
                        proxima();
                    }
                    case 7 -> {
                        if (!(cena instanceof MenuPrincipal menu)) return;
                        abrirPainel(menu, "Opções");
                        verificar(PainelMenu.aberto(menu.getContentRoot()), "Abre opções");
                        proxima();
                    }
                    case 8 -> {
                        MenuPrincipal menu = (MenuPrincipal) cena;
                        menu.comando(2); // Do Voltar para Controlos.
                        menu.comando(8); // Vídeo.
                        menu.comando(0x1000);
                        menu.comando(2); // Áudio.
                        menu.comando(2); // Ecrã inteiro.
                        proxima(); // A mudança de fullscreen pode provocar um pulse aninhado.
                        menu.comando(0x1000);
                    }
                    case 9 -> {
                        verificar(!((Stage) cena.getRoot().getScene().getWindow()).isFullScreen(), "Comando muda opção de vídeo");
                        proxima();
                        MenuPrincipal menu = (MenuPrincipal) cena;
                        menu.comando(0x1000);
                    }
                    case 10 -> {
                        verificar(((Stage) cena.getRoot().getScene().getWindow()).isFullScreen(), "Comando repõe fullscreen");
                        MenuPrincipal menu = (MenuPrincipal) cena;
                        menu.comando(1); // Áudio.
                        menu.comando(0x1000);
                        menu.comando(2); // Slider da música.
                        double antes = FXGL.getSettings().getGlobalMusicVolume();
                        menu.comando(4);
                        verificar(FXGL.getSettings().getGlobalMusicVolume() < antes, "Comando ajusta áudio");
                        menu.comando(0x2000);
                        verificar(!PainelMenu.aberto(menu.getContentRoot()), "Círculo / B fecha painel");
                        proxima();
                        FXGL.showMessage("Verificação de confirmação com comando", () -> dialogoConfirmado = true);
                    }
                    case 11 -> {
                        verificar(!(cena instanceof MenuPrincipal), "Diálogo é a cena ativa");
                        NavegacaoMenu.comando(cena.getContentRoot(), 0x1000, () -> { });
                        // Se ainda não tinha foco, a primeira confirmação só seleciona.
                        if (!dialogoConfirmado) NavegacaoMenu.comando(cena.getContentRoot(), 0x1000, () -> { });
                        verificar(dialogoConfirmado, "Comando confirma diálogo de fim de ronda");
                        proxima();
                    }
                    case 12 -> {
                        if (!(cena instanceof MenuPrincipal menu)) return;
                        escolherArenaSeguinte(menu, Arena.ATRIO);
                        abrirPainel(menu, "Jogar");
                        proxima();
                    }
                    case 13 -> {
                        MenuPrincipal menu = (MenuPrincipal) cena;
                        if (!focoNoModo(menu)) return;
                        menu.comando(0x1000); // 1P.
                        menu.comando(2); // Nível da CPU.
                        for (int i = 0; i < 8; i++) menu.comando(8);
                        verificar(ConfiguracaoPartida.ATUAL.dificuldadeCpu().nivel() == 8,
                                "Comando escolhe o nível 8");
                        menu.comando(2); // Iniciar.
                        menu.comando(0x1000);
                        proxima();
                    }
                    case 14 -> {
                        if (cena != FXGL.getSceneService().getGameScene()) return;
                        verificarArenaEmCombate(Arena.ATRIO);
                        var oponente = FXGL.getGameWorld().getEntitiesByType(TipoEntidade.OPONENTE).getFirst();
                        var cpu = oponente.getComponents().stream()
                                .filter(ComportamentoOponente.class::isInstance).map(ComportamentoOponente.class::cast)
                                .findFirst().orElseThrow();
                        verificar(cpu.nivel() == 8, "CPU criada no nível selecionado");
                        verificar(FXGL.gets("dificuldade").equals("NÍVEL 8"), "Nível aparece no HUD");
                        System.out.println("REAL FXGL PASS: arenas, versus, opções, diálogos e seleção do nível da CPU");
                        System.exit(0);
                    }
                    default -> throw new AssertionError("Fase inválida");
                }
            } catch (Throwable erro) {
                erro.printStackTrace();
                System.exit(1);
            }
        }

        private void proxima() { fase++; tempo = 0; }

        private static void escolherArenaSeguinte(MenuPrincipal menu, Arena esperada) {
            abrirPainel(menu, "Arenas");
            var botoes = menu.getContentRoot().lookupAll(".toggle-button").stream()
                    .map(ToggleButton.class::cast).toList();
            verificar(botoes.size() == Arena.values().length, "Há uma pré-visualização por arena");
            for (var opcao : botoes) {
                var imagem = (ImageView) opcao.getGraphic();
                verificar(!imagem.getImage().isError()
                        && imagem.getFitWidth() / imagem.getFitHeight() == 960.0 / 560,
                        "Pré-visualização com enquadramento de jogo");
            }
            botoes.stream().filter(ToggleButton::isSelected).findFirst().orElseThrow().requestFocus();
            menu.comando(8);
            menu.comando(0x1000);
            verificar(ConfiguracaoPartida.ATUAL.arena() == esperada, "Seleção de " + esperada.nome());
            menu.comando(0x2000); // Voltar ao menu sem perder a escolha.
        }

        private static void verificarArenaEmCombate(Arena esperada) {
            var entidade = FXGL.getGameWorld().getEntitiesByType(TipoEntidade.ARENA).getFirst();
            var fundo = (ImageView) entidade.getViewComponent().getChildren().getFirst();
            verificar(fundo.getImage().getUrl().endsWith(esperada.recurso()), "Fundo correto no combate");
            verificar(fundo.getBoundsInLocal().getWidth() == 960 && fundo.getBoundsInLocal().getHeight() == 560,
                    "O fundo preenche o ecrã");
            var nome = (Text) FXGL.getGameScene().getRoot().lookup("#nome-arena");
            verificar(nome != null && nome.getText().endsWith(esperada.nomeNoEcra()), "Nome da arena no HUD");
            var painel = FXGL.getGameScene().getRoot().lookup("#painel-atrio");
            verificar((painel != null) == (esperada == Arena.ATRIO), "Monitor interativo apenas no Átrio");
            if (painel != null) {
                var limite = painel.getBoundsInParent();
                verificar(limite.getMinX() >= 407 && limite.getMaxX() <= 574
                        && limite.getMinY() >= 53 && limite.getMaxY() <= 173,
                        "A transmissão fica dentro do monitor da fotografia");
            }
        }

        private static void abrirPainel(MenuPrincipal menu, String nome) {
            var botao = menu.getContentRoot().lookupAll("*").stream()
                    .filter(Polygon.class::isInstance)
                    .filter(n -> nome.equals(n.getAccessibleText()))
                    .findFirst().orElseThrow();
            botao.getOnMouseClicked().handle(null);
        }

        private static boolean focoNoModo(MenuPrincipal menu) {
            var modo = menu.getContentRoot().lookup("#modo-partida");
            verificar(modo != null, "Painel Jogar está aberto");
            if (modo.getScene().getFocusOwner() == modo) return true;
            modo.requestFocus();
            return false;
        }
        private static void premir(KeyCode tecla) {
            FXGL.getInput().fireEventViaHandlers(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", tecla, false, false, false, false));
        }
        private static void libertar(KeyCode tecla) {
            FXGL.getInput().fireEventViaFilters(new KeyEvent(KeyEvent.KEY_RELEASED, "", "", tecla, false, false, false, false));
        }
        private static void verificar(boolean condicao, String mensagem) {
            if (!condicao) throw new AssertionError(mensagem);
        }
    }

    public static void main(String[] args) { launch(args); }
}
